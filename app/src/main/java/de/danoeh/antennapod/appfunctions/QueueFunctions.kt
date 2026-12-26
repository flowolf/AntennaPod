package de.danoeh.antennapod.appfunctions

import android.content.Context
import androidx.annotation.WorkerThread
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionNotSupportedException
import de.danoeh.antennapod.model.feed.FeedItem
import de.danoeh.antennapod.storage.database.DBReader
import de.danoeh.antennapod.storage.database.DBWriter
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences
import de.danoeh.antennapod.storage.preferences.UserPreferences
import java.util.Locale

object QueueFunctions {
    private const val DEFAULT_MAX_ITEMS = 50

    @WorkerThread
    fun getQueue(maxItems: Int?): QueueInfo {
        val queue = DBReader.getQueue()
        val limit = if (maxItems == null || maxItems <= 0) DEFAULT_MAX_ITEMS else maxItems
        val currentItemId = currentlyPlayingItemId()
        return QueueInfo(
            totalCount = queue.size,
            keepSorted = UserPreferences.isQueueKeepSorted(),
            items = queue.take(limit).mapIndexed { index, item -> toInfo(item, index, currentItemId) },
        )
    }

    @WorkerThread
    fun addToQueue(
        context: Context,
        podcastName: String?,
        episodeSelector: String?,
        episodeTitle: String?,
        episodeId: Long?,
        position: String?,
    ): AddToQueueResult {
        val item = resolveEpisode(podcastName, episodeSelector, episodeTitle, episodeId)
        if (!item.hasMedia()) {
            throw AppFunctionInvalidArgumentException("The episode \"${item.title}\" has no media file to play.")
        }
        val queue = DBReader.getQueue()
        val currentIndex = indexOf(queue, item.id)
        val wasAlreadyQueued = currentIndex >= 0
        if (UserPreferences.isQueueKeepSorted()) {
            if (!wasAlreadyQueued) {
                DBWriter.addQueueItem(context, item).get()
            }
        } else {
            val others = queue.filter { it.id != item.id }
            val target = parsePosition(position, others)
            if (!wasAlreadyQueued) {
                DBWriter.addQueueItemAt(context, item.id, target).get()
            } else if (target != currentIndex) {
                DBWriter.moveQueueItem(currentIndex, target, true).get()
            }
        }
        val newQueue = DBReader.getQueue()
        return AddToQueueResult(
            episode = queuedInfo(newQueue, item.id),
            wasAlreadyQueued = wasAlreadyQueued,
            queueSize = newQueue.size,
        )
    }

    @WorkerThread
    fun moveQueueItem(
        podcastName: String?,
        episodeTitle: String?,
        episodeId: Long?,
        toPosition: String?,
    ): QueueItemInfo {
        if (UserPreferences.isQueueKeepSorted()) {
            throw AppFunctionNotSupportedException(
                "The queue is set to keep sorted automatically, so episodes cannot be moved manually. "
                    + "The user can disable 'Keep sorted' in the queue screen of the app.",
            )
        }
        if (toPosition.isNullOrBlank()) {
            throw AppFunctionInvalidArgumentException("A target position is required.")
        }
        val queue = DBReader.getQueue()
        val item = findQueuedItem(queue, podcastName, episodeTitle, episodeId)
        val from = indexOf(queue, item.id)
        val target = parsePosition(toPosition, queue.filter { it.id != item.id })
        if (target != from) {
            DBWriter.moveQueueItem(from, target, true).get()
        }
        return queuedInfo(DBReader.getQueue(), item.id)
    }

    @WorkerThread
    fun removeFromQueue(
        context: Context,
        podcastName: String?,
        episodeTitle: String?,
        episodeId: Long?,
    ): QueueItemInfo {
        val queue = DBReader.getQueue()
        val item = findQueuedItem(queue, podcastName, episodeTitle, episodeId)
        val info = toInfo(item, indexOf(queue, item.id), currentlyPlayingItemId())
        DBWriter.removeQueueItem(context, true, item).get()
        return info
    }

    @WorkerThread
    fun clearQueue(): Int {
        val size = DBReader.getQueue().size
        DBWriter.clearQueue().get()
        return size
    }

    private fun resolveEpisode(
        podcastName: String?,
        episodeSelector: String?,
        episodeTitle: String?,
        episodeId: Long?,
    ): FeedItem {
        if (episodeId != null && episodeId > 0) {
            return EpisodeLookup.findEpisodeById(episodeId)
                ?: throw AppFunctionElementNotFoundException("No episode with ID $episodeId found.")
        }
        if (podcastName.isNullOrBlank()) {
            throw AppFunctionInvalidArgumentException("Either a podcast name or an episode ID is required.")
        }
        if (EpisodeLookup.findSubscribedFeed(podcastName) == null) {
            throw AppFunctionElementNotFoundException("No subscribed podcast matching \"$podcastName\" found.")
        }
        val selector = parseSelector(episodeSelector, episodeTitle)
        return EpisodeLookup.findEpisode(podcastName, selector, episodeTitle)
            ?: throw AppFunctionElementNotFoundException("No matching episode of \"$podcastName\" found.")
    }

    private fun parseSelector(episodeSelector: String?, episodeTitle: String?): EpisodeSelector {
        val selector = normalize(episodeSelector).replace(" ", "_")
        if (selector.isEmpty()) {
            return if (episodeTitle.isNullOrBlank()) EpisodeSelector.LATEST else EpisodeSelector.BY_TITLE
        }
        return EpisodeSelector.entries.firstOrNull { it.name.lowercase(Locale.ROOT) == selector }
            ?: when (selector) {
                "newest", "last", "recent" -> EpisodeSelector.LATEST
                "unplayed", "next", "oldest_unplayed" -> EpisodeSelector.NEXT_UNPLAYED
                "continue", "in_progress" -> EpisodeSelector.RESUME
                "title" -> EpisodeSelector.BY_TITLE
                else -> throw AppFunctionInvalidArgumentException(
                    "Unknown episode selector \"$episodeSelector\". Use latest, next_unplayed, resume or by_title.",
                )
            }
    }

    private fun findQueuedItem(
        queue: List<FeedItem>,
        podcastName: String?,
        episodeTitle: String?,
        episodeId: Long?,
    ): FeedItem {
        if (episodeId != null && episodeId > 0) {
            return queue.firstOrNull { it.id == episodeId }
                ?: throw AppFunctionElementNotFoundException("The episode with ID $episodeId is not in the queue.")
        }
        if (podcastName.isNullOrBlank() && episodeTitle.isNullOrBlank()) {
            throw AppFunctionInvalidArgumentException("A podcast name, episode title or episode ID is required.")
        }
        var candidates = queue
        if (!podcastName.isNullOrBlank()) {
            val feed = EpisodeLookup.findSubscribedFeed(podcastName)
            candidates = candidates.filter {
                (feed != null && it.feedId == feed.id) || matches(it.feed?.title, podcastName)
            }
        }
        if (!episodeTitle.isNullOrBlank()) {
            candidates = candidates.filter { matches(it.title, episodeTitle) }
        }
        candidates.firstOrNull()?.let { return it }
        if (!podcastName.isNullOrBlank() && !episodeTitle.isNullOrBlank()) {
            val item = EpisodeLookup.findEpisode(podcastName, EpisodeSelector.BY_TITLE, episodeTitle)
            if (item != null) {
                queue.firstOrNull { it.id == item.id }?.let { return it }
            }
        }
        throw AppFunctionElementNotFoundException("No matching episode found in the queue.")
    }

    private fun parsePosition(position: String?, others: List<FeedItem>): Int {
        val value = normalize(position)
        val number = value.toIntOrNull()
        if (number != null) {
            if (number < 1) {
                throw AppFunctionInvalidArgumentException("Queue positions start at 1.")
            }
            return (number - 1).coerceAtMost(others.size)
        }
        return when (value) {
            "", "end", "last", "back", "bottom" -> others.size
            "front", "first", "top", "start", "beginning" -> 0
            "next", "play next", "after current" -> indexOf(others, currentlyPlayingItemId()) + 1
            else -> throw AppFunctionInvalidArgumentException(
                "Unknown position \"$position\". Use next, front, end or a 1-based number.",
            )
        }
    }

    private fun queuedInfo(queue: List<FeedItem>, itemId: Long): QueueItemInfo {
        val index = indexOf(queue, itemId)
        if (index < 0) {
            throw AppFunctionElementNotFoundException("The episode could not be found in the queue.")
        }
        return toInfo(queue[index], index, currentlyPlayingItemId())
    }

    private fun toInfo(item: FeedItem, index: Int, currentItemId: Long): QueueItemInfo = QueueItemInfo(
        position = index + 1,
        episodeId = item.id,
        title = item.title.orEmpty(),
        podcastTitle = item.feed?.title,
        durationSeconds = (item.media?.duration ?: 0) / 1000,
        downloaded = item.media?.isDownloaded == true,
        currentlyPlaying = item.id == currentItemId,
    )

    private fun currentlyPlayingItemId(): Long {
        val mediaId = PlaybackPreferences.getCurrentlyPlayingFeedMediaId()
        if (mediaId == PlaybackPreferences.NO_MEDIA_PLAYING) {
            return -1
        }
        return DBReader.getFeedMedia(mediaId)?.itemId ?: -1
    }

    private fun indexOf(queue: List<FeedItem>, itemId: Long): Int = queue.indexOfFirst { it.id == itemId }

    private fun matches(text: String?, query: String): Boolean {
        val normalizedText = normalize(text)
        val normalizedQuery = normalize(query)
        if (normalizedText.isEmpty() || normalizedQuery.isEmpty()) {
            return false
        }
        return normalizedText.contains(normalizedQuery) || normalizedQuery.contains(normalizedText)
    }

    private fun normalize(text: String?): String = text.orEmpty()
        .lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
}
