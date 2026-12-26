package de.danoeh.antennapod.appfunctions

import android.content.Context
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.appfunctions.AppFunctionAppUnknownException
import androidx.appfunctions.AppFunctionDeniedException
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import de.danoeh.antennapod.model.download.DownloadError
import de.danoeh.antennapod.model.feed.Feed
import de.danoeh.antennapod.model.feed.FeedItemFilter
import de.danoeh.antennapod.net.common.UrlChecker
import de.danoeh.antennapod.net.discovery.CombinedSearcher
import de.danoeh.antennapod.net.discovery.FeedUrlNotFoundException
import de.danoeh.antennapod.net.discovery.PodcastSearchResult
import de.danoeh.antennapod.net.discovery.PodcastSearcherRegistry
import de.danoeh.antennapod.net.download.service.feed.remote.HttpDownloader
import de.danoeh.antennapod.net.download.serviceinterface.DownloadRequestCreator
import de.danoeh.antennapod.parser.feed.FeedHandler
import de.danoeh.antennapod.parser.feed.UnsupportedFeedtypeException
import de.danoeh.antennapod.storage.database.DBReader
import de.danoeh.antennapod.storage.database.DBWriter
import de.danoeh.antennapod.storage.database.FeedDatabaseWriter
import de.danoeh.antennapod.storage.preferences.UserPreferences
import de.danoeh.antennapod.ui.screen.onlinefeedview.FeedDiscoverer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ExecutionException

object DiscoveryFunctions {
    private const val TAG = "DiscoveryFunctions"
    private const val DEFAULT_PODCAST_RESULTS = 5
    private const val MAX_PODCAST_RESULTS = 20
    private const val MAX_EPISODE_RESULTS = 10

    @WorkerThread
    fun searchPodcastDirectory(query: String, maxResults: Int?): List<DirectoryPodcast> {
        if (query.isBlank()) {
            throw AppFunctionInvalidArgumentException("The search query must not be empty")
        }
        val limit = if (maxResults == null || maxResults <= 0) {
            DEFAULT_PODCAST_RESULTS
        } else {
            maxResults.coerceAtMost(MAX_PODCAST_RESULTS)
        }
        val subscribedUrls = DBReader.getFeedListDownloadUrls(true).toSet()
        return searchDirectory(query)
            .take(limit)
            .map { result ->
                val feedUrl = result.feedUrl.orEmpty()
                DirectoryPodcast(
                    title = result.title,
                    author = result.author,
                    feedUrl = feedUrl,
                    isSubscribed = feedUrl in subscribedUrls || UrlChecker.prepareUrl(feedUrl) in subscribedUrls,
                )
            }
    }

    @WorkerThread
    fun subscribeToPodcast(context: Context, feedUrl: String?, podcastName: String?): SubscribeResult {
        if (UserPreferences.isParentalControlPasswordSet() && UserPreferences.isParentalControlRequireSubscribeSet()) {
            throw AppFunctionDeniedException("Parental control requires a password to subscribe. Use the app.")
        }
        val url = if (!feedUrl.isNullOrBlank()) {
            feedUrl.trim()
        } else if (!podcastName.isNullOrBlank()) {
            searchDirectory(podcastName).firstOrNull()?.feedUrl
                ?: throw AppFunctionElementNotFoundException("No podcast found for \"$podcastName\"")
        } else {
            throw AppFunctionInvalidArgumentException("Either a feed URL or a podcast name is required")
        }
        val resolvedUrl = lookupFeedUrl(UrlChecker.prepareUrl(url))
        val preparedUrl = UrlChecker.prepareUrl(resolvedUrl)
        val existing = DBReader.getFeedList()
            .firstOrNull { it.downloadUrl == resolvedUrl || it.downloadUrl == preparedUrl }
        if (existing != null && existing.state == Feed.STATE_SUBSCRIBED) {
            return toSubscribeResult(existing, true)
        }
        val feed = if (existing != null) {
            setSubscribed(context, existing)
        } else {
            storeAndSubscribe(context, downloadFeed(preparedUrl))
        }
        return toSubscribeResult(feed, false)
    }

    @WorkerThread
    fun unsubscribeFromPodcast(context: Context, podcastName: String?, podcastId: Long?): PodcastInfo {
        val feed = if (podcastId != null && podcastId > 0) {
            DBReader.getFeed(podcastId, false, 0, 0)?.takeIf { it.state == Feed.STATE_SUBSCRIBED }
        } else if (!podcastName.isNullOrBlank()) {
            EpisodeLookup.findSubscribedFeed(podcastName)
        } else {
            throw AppFunctionInvalidArgumentException("Either a podcast name or a podcast ID is required")
        }
        if (feed == null) {
            throw AppFunctionElementNotFoundException("No subscribed podcast found for \"${podcastName ?: podcastId}\"")
        }
        DBWriter.setFeedState(context, feed, Feed.STATE_ARCHIVED).get()
        return PodcastInfo(
            podcastId = feed.id,
            title = feed.title.orEmpty(),
            author = feed.author,
            episodeCount = DBReader.getFeedEpisodeCount(feed.id, FeedItemFilter.unfiltered()),
            unplayedEpisodeCount = DBReader.getFeedEpisodeCount(feed.id, FeedItemFilter(FeedItemFilter.UNPLAYED)),
        )
    }

    @WorkerThread
    fun searchMyEpisodes(query: String, podcastName: String?): List<EpisodeSearchResult> {
        if (query.isBlank()) {
            throw AppFunctionInvalidArgumentException("The search query must not be empty")
        }
        val feedId = if (podcastName.isNullOrBlank()) {
            0L
        } else {
            EpisodeLookup.findSubscribedFeed(podcastName)?.id
                ?: throw AppFunctionElementNotFoundException("No subscribed podcast found for \"$podcastName\"")
        }
        val queue = DBReader.getQueueIDList()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return DBReader.searchFeedItems(feedId, query.trim(), FeedItemFilter.unfiltered())
            .take(MAX_EPISODE_RESULTS)
            .map { item ->
                EpisodeSearchResult(
                    episodeId = item.id,
                    title = item.title.orEmpty(),
                    podcastId = item.feedId,
                    podcastTitle = item.feed?.title.orEmpty(),
                    publishDate = item.pubDate?.let { dateFormat.format(it) },
                    durationSeconds = (item.media?.duration ?: 0) / 1000,
                    isPlayed = item.isPlayed,
                    isDownloaded = item.isDownloaded,
                    isInQueue = queue.contains(item.id),
                )
            }
    }

    @WorkerThread
    fun parseFeedFile(url: String, file: File): Feed {
        val feed = Feed(url, null)
        feed.localFileUrl = file.absolutePath
        return FeedHandler().parseFeed(feed).feed
    }

    @WorkerThread
    fun storeAndSubscribe(context: Context, parsedFeed: Feed): Feed {
        parsedFeed.state = Feed.STATE_NOT_SUBSCRIBED
        parsedFeed.lastRefreshAttempt = System.currentTimeMillis()
        val saved = FeedDatabaseWriter.updateFeed(context, parsedFeed, false)
        val feedFromDb = DBReader.getFeed(saved.id, false, 0, Int.MAX_VALUE)
            ?: throw AppFunctionAppUnknownException("Could not save the podcast")
        if (feedFromDb.state == Feed.STATE_SUBSCRIBED) {
            return feedFromDb
        }
        return setSubscribed(context, feedFromDb)
    }

    private fun setSubscribed(context: Context, feed: Feed): Feed {
        try {
            DBWriter.setFeedState(context, feed, Feed.STATE_SUBSCRIBED).get()
        } catch (e: ExecutionException) {
            Log.e(TAG, Log.getStackTraceString(e))
        }
        val feedFromDb = DBReader.getFeed(feed.id, false, 0, 0)
        if (feedFromDb == null || feedFromDb.state != Feed.STATE_SUBSCRIBED) {
            throw AppFunctionAppUnknownException("Could not subscribe to the podcast")
        }
        return feedFromDb
    }

    private fun searchDirectory(query: String): List<PodcastSearchResult> {
        val results = try {
            CombinedSearcher().search(query.trim()).blockingGet()
        } catch (e: RuntimeException) {
            Log.e(TAG, Log.getStackTraceString(e))
            throw AppFunctionAppUnknownException("Podcast directory search failed: ${e.message}")
        }
        return results.filter { !it.feedUrl.isNullOrBlank() }
    }

    private fun lookupFeedUrl(url: String): String {
        try {
            return PodcastSearcherRegistry.lookupUrl(url).blockingGet()
        } catch (e: RuntimeException) {
            val cause = e.cause
            if (cause !is FeedUrlNotFoundException) {
                throw AppFunctionElementNotFoundException("Could not find a podcast feed at $url")
            }
            return searchDirectory(cause.trackName + " " + cause.artistName)
                .firstOrNull {
                    it.author.equals(cause.artistName, ignoreCase = true)
                        && it.title.equals(cause.trackName, ignoreCase = true)
                }
                ?.feedUrl
                ?: throw AppFunctionElementNotFoundException("Could not find a podcast feed at $url")
        }
    }

    private fun downloadFeed(url: String, allowDiscovery: Boolean = true): Feed {
        val request = DownloadRequestCreator.create(Feed(url, null))
            .withInitiatedByUser(true)
            .build()
        val downloader = HttpDownloader(request)
        downloader.call()
        val result = downloader.result
        if (!result.isSuccessful) {
            File(request.destination).delete()
            if (result.reason == DownloadError.ERROR_UNAUTHORIZED) {
                throw AppFunctionDeniedException("The podcast requires a login. Subscribe in the app.")
            }
            throw AppFunctionAppUnknownException("Could not download the podcast feed: ${result.reasonDetailed}")
        }
        val file = File(request.destination)
        try {
            return parseFeedFile(url, file)
        } catch (e: UnsupportedFeedtypeException) {
            val discoveredUrl = if (allowDiscovery && "html".equals(e.rootElement, ignoreCase = true)) {
                runCatching { FeedDiscoverer().findLinks(file, url) }.getOrNull()?.keys?.firstOrNull()
            } else {
                null
            }
            if (discoveredUrl == null) {
                throw AppFunctionAppUnknownException("The URL is not a supported podcast feed: $url")
            }
            return downloadFeed(discoveredUrl, false)
        } catch (e: Exception) {
            Log.e(TAG, Log.getStackTraceString(e))
            throw AppFunctionAppUnknownException("Could not read the podcast feed: ${e.message}")
        } finally {
            file.delete()
        }
    }

    private fun toSubscribeResult(feed: Feed, wasAlreadySubscribed: Boolean) = SubscribeResult(
        podcastId = feed.id,
        title = feed.title.orEmpty(),
        author = feed.author,
        feedUrl = feed.downloadUrl.orEmpty(),
        wasAlreadySubscribed = wasAlreadySubscribed,
        episodeCount = DBReader.getFeedEpisodeCount(feed.id, FeedItemFilter.unfiltered()),
    )
}
