package de.danoeh.antennapod.appfunctions

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.annotation.WorkerThread
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionNotSupportedException
import androidx.work.WorkInfo
import androidx.work.WorkManager
import de.danoeh.antennapod.model.download.DownloadStatus
import de.danoeh.antennapod.model.feed.FeedItem
import de.danoeh.antennapod.model.feed.FeedItemFilter
import de.danoeh.antennapod.model.feed.SortOrder
import de.danoeh.antennapod.net.common.NetworkUtils
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterface
import de.danoeh.antennapod.storage.database.DBReader
import de.danoeh.antennapod.storage.database.DBWriter
import java.util.Locale

object DownloadFunctions {
    const val STATUS_STARTED = "started"
    const val STATUS_WAITING_FOR_WIFI = "waiting_for_wifi"
    const val STATUS_ALREADY_DOWNLOADED = "already_downloaded"
    const val STATUS_ALREADY_DOWNLOADING = "already_downloading"
    const val STATUS_NO_MEDIA = "no_media"
    const val STATUS_NOT_DOWNLOADABLE = "not_downloadable"
    const val STATUS_CANCELLED = "cancelled"
    const val STATUS_DELETED = "deleted"
    const val STATUS_NOT_DOWNLOADED = "not_downloaded"
    const val MAX_DOWNLOAD_COUNT = 10

    @VisibleForTesting
    var activeDownloadsProvider: (Context) -> Map<String, DownloadStatus> = ::queryActiveDownloads

    @WorkerThread
    fun downloadEpisodes(
        context: Context,
        podcastName: String?,
        episodeSelector: String?,
        count: Int?,
        episodeTitle: String?,
        episodeId: Long?,
    ): List<EpisodeDownloadResult> {
        val items = findEpisodesToDownload(podcastName, episodeSelector, count, episodeTitle, episodeId)
        val activeDownloads = activeDownloadsProvider(context)
        return items.map { item -> toResult(item, startDownload(context, item, activeDownloads)) }
    }

    @WorkerThread
    fun getDownloadStatus(context: Context): DownloadStatusInfo {
        val activeDownloads = activeDownloadsProvider(context)
        val items = loadItemsWithUrls(activeDownloads.keys)
        return DownloadStatusInfo(
            activeDownloads = items.map { item ->
                val status = activeDownloads[item.media!!.downloadUrl]!!
                ActiveDownloadInfo(
                    episodeId = item.id,
                    episodeTitle = item.title.orEmpty(),
                    podcastTitle = item.feed?.title.orEmpty(),
                    state = if (status.state == DownloadStatus.STATE_RUNNING) "downloading" else "queued",
                    progressPercent = status.progress.coerceAtLeast(0),
                )
            },
            downloadedEpisodeCount = DBReader.getTotalEpisodeCount(FeedItemFilter(FeedItemFilter.DOWNLOADED)),
        )
    }

    @WorkerThread
    fun cancelDownloads(
        context: Context,
        podcastName: String?,
        episodeTitle: String?,
        episodeId: Long?,
        cancelAll: Boolean?,
    ): List<EpisodeDownloadResult> {
        val items = loadItemsWithUrls(activeDownloadsProvider(context).keys)
        if (cancelAll == true) {
            DownloadServiceInterface.get().cancelAll(context)
            return items.map { toResult(it, STATUS_CANCELLED) }
        }
        if (podcastName.isNullOrBlank() && episodeTitle.isNullOrBlank() && (episodeId == null || episodeId == 0L)) {
            throw AppFunctionInvalidArgumentException(
                "Specify a podcast name, an episode title or an episode ID, or set cancelAll",
            )
        }
        var matches = items
        if (episodeId != null && episodeId != 0L) {
            matches = matches.filter { it.id == episodeId }
        }
        if (!podcastName.isNullOrBlank()) {
            val feed = EpisodeLookup.findSubscribedFeed(podcastName)
                ?: throw AppFunctionElementNotFoundException("No subscribed podcast matches \"$podcastName\"")
            matches = matches.filter { it.feedId == feed.id }
        }
        if (!episodeTitle.isNullOrBlank()) {
            matches = matches.filter { it.title.orEmpty().contains(episodeTitle.trim(), ignoreCase = true) }
        }
        if (matches.isEmpty()) {
            throw AppFunctionElementNotFoundException("No active download matches the request")
        }
        for (item in matches) {
            DownloadServiceInterface.get().cancel(context, item.media)
        }
        return matches.map { toResult(it, STATUS_CANCELLED) }
    }

    @WorkerThread
    fun deleteDownloadedEpisode(
        context: Context,
        podcastName: String?,
        episodeTitle: String?,
        episodeId: Long?,
    ): EpisodeDownloadResult {
        val item = if (episodeId != null && episodeId != 0L) {
            EpisodeLookup.findEpisodeById(episodeId)
                ?: throw AppFunctionElementNotFoundException("No episode with ID $episodeId")
        } else {
            if (podcastName.isNullOrBlank() || episodeTitle.isNullOrBlank()) {
                throw AppFunctionInvalidArgumentException("Specify an episode ID, or a podcast name and episode title")
            }
            val feed = EpisodeLookup.findSubscribedFeed(podcastName)
                ?: throw AppFunctionElementNotFoundException("No subscribed podcast matches \"$podcastName\"")
            DBReader.searchFeedItems(feed.id, episodeTitle, FeedItemFilter(FeedItemFilter.DOWNLOADED))
                .firstOrNull { it.media != null }
                ?: EpisodeLookup.findEpisode(podcastName, EpisodeSelector.BY_TITLE, episodeTitle)
                ?: throw AppFunctionElementNotFoundException(
                    "No episode of \"${feed.title}\" matches \"$episodeTitle\"",
                )
        }
        val media = item.media
        if (item.feed?.isLocalFeed == true) {
            throw AppFunctionNotSupportedException("Episodes of local folders cannot be deleted")
        }
        if (media == null || !media.isDownloaded) {
            return toResult(item, STATUS_NOT_DOWNLOADED)
        }
        DBWriter.deleteFeedMediaOfItem(context, media).get()
        return toResult(item, STATUS_DELETED)
    }

    private fun findEpisodesToDownload(
        podcastName: String?,
        episodeSelector: String?,
        count: Int?,
        episodeTitle: String?,
        episodeId: Long?,
    ): List<FeedItem> {
        if (episodeId != null && episodeId != 0L) {
            val item = EpisodeLookup.findEpisodeById(episodeId)
                ?: throw AppFunctionElementNotFoundException("No episode with ID $episodeId")
            return listOf(item)
        }
        if (podcastName.isNullOrBlank()) {
            throw AppFunctionInvalidArgumentException("Specify a podcast name or an episode ID")
        }
        val feed = EpisodeLookup.findSubscribedFeed(podcastName)
            ?: throw AppFunctionElementNotFoundException("No subscribed podcast matches \"$podcastName\"")
        val limit = (count ?: 1).coerceIn(1, MAX_DOWNLOAD_COUNT)
        val selector = episodeSelector?.trim()?.lowercase(Locale.ROOT)?.replace(Regex("[ -]"), "_")
        val items = when {
            selector == "by_title" || (selector.isNullOrEmpty() && !episodeTitle.isNullOrBlank()) -> {
                if (episodeTitle.isNullOrBlank()) {
                    throw AppFunctionInvalidArgumentException("episodeTitle is required for selector by_title")
                }
                listOfNotNull(EpisodeLookup.findEpisode(podcastName, EpisodeSelector.BY_TITLE, episodeTitle))
            }
            selector.isNullOrEmpty() || selector == "latest" -> DBReader.getFeedItemList(
                feed,
                FeedItemFilter(FeedItemFilter.HAS_MEDIA),
                SortOrder.DATE_NEW_OLD,
                0,
                limit,
            )
            selector == "next_unplayed" -> DBReader.getFeedItemList(
                feed,
                FeedItemFilter(FeedItemFilter.UNPLAYED, FeedItemFilter.HAS_MEDIA),
                SortOrder.DATE_OLD_NEW,
                0,
                limit,
            )
            else -> throw AppFunctionInvalidArgumentException(
                "Unknown episodeSelector \"$episodeSelector\", use latest, next_unplayed or by_title",
            )
        }
        if (items.isEmpty()) {
            throw AppFunctionElementNotFoundException("No matching episode of \"${feed.title}\" found")
        }
        return items
    }

    private fun startDownload(context: Context, item: FeedItem, activeDownloads: Map<String, DownloadStatus>): String {
        val media = item.media ?: return STATUS_NO_MEDIA
        return when {
            item.feed?.isLocalFeed == true -> STATUS_NOT_DOWNLOADABLE
            media.isDownloaded -> STATUS_ALREADY_DOWNLOADED
            activeDownloads.containsKey(media.downloadUrl) -> STATUS_ALREADY_DOWNLOADING
            else -> {
                DownloadServiceInterface.get().downloadNow(context, item, false)
                if (NetworkUtils.isEpisodeDownloadAllowed()) STATUS_STARTED else STATUS_WAITING_FOR_WIFI
            }
        }
    }

    private fun loadItemsWithUrls(urls: Collection<String>): List<FeedItem> {
        if (urls.isEmpty()) {
            return emptyList()
        }
        return DBReader.getFeedItemsWithUrl(urls.toList())
            .filter { it.media != null && urls.contains(it.media!!.downloadUrl) }
    }

    private fun toResult(item: FeedItem, status: String) = EpisodeDownloadResult(
        episodeId = item.id,
        episodeTitle = item.title.orEmpty(),
        podcastTitle = item.feed?.title.orEmpty(),
        status = status,
    )

    private fun queryActiveDownloads(context: Context): Map<String, DownloadStatus> {
        val result = HashMap<String, DownloadStatus>()
        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosByTag(DownloadServiceInterface.WORK_TAG).get()
        for (workInfo in workInfos) {
            if (workInfo.state.isFinished) {
                continue
            }
            val url = workInfo.tags.firstOrNull { it.startsWith(DownloadServiceInterface.WORK_TAG_EPISODE_URL) }
                ?.substring(DownloadServiceInterface.WORK_TAG_EPISODE_URL.length) ?: continue
            val progress = workInfo.progress.getInt(DownloadServiceInterface.WORK_DATA_PROGRESS, -1)
            val state = if (workInfo.state == WorkInfo.State.RUNNING && progress >= 0) {
                DownloadStatus.STATE_RUNNING
            } else {
                DownloadStatus.STATE_QUEUED
            }
            result[url] = DownloadStatus(state, progress.coerceAtLeast(0))
        }
        return result
    }
}
