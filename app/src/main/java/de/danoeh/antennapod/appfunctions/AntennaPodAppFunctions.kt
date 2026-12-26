package de.danoeh.antennapod.appfunctions

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@RequiresApi(Build.VERSION_CODES.BAKLAVA)
@AppFunctionServiceEntryPoint(
    serviceName = "AntennaPodAppFunctionService",
    appFunctionXmlFileName = "antennapod_app_functions",
)
abstract class AntennaPodAppFunctions : AppFunctionService() {
    /**
     * Lists all podcasts the user is subscribed to in the podcast app. Use when the user asks which
     * podcasts they follow, or to look up the exact title or ID of a subscribed podcast before
     * playing, downloading or queueing its episodes.
     *
     * @return The subscribed podcasts with their IDs, titles, authors and episode counts.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listSubscriptions(): List<PodcastInfo> = withContext(Dispatchers.IO) {
        AppInfoFunctions.listSubscriptions()
    }

    /**
     * Downloads episodes of a subscribed podcast for offline listening. Use when the user asks to
     * download one or more episodes, e.g. "download the latest episode of XY", "download the last 3
     * episodes of XY", "download the next unplayed episode of XY" or "download the episode about Z of XY".
     * The user may speak podcast names and episode titles imprecisely, pass them as heard; they are
     * matched loosely against the subscriptions. Episodes that are already downloaded or downloading are
     * skipped and reported as such. Downloads respect the user's mobile data setting.
     *
     * @param podcastName The name of the subscribed podcast as spoken by the user. Required unless
     *   episodeId is given.
     * @param episodeSelector Which episodes to download: "latest" (newest episodes, the default),
     *   "next_unplayed" (the oldest unplayed episodes, i.e. the ones to listen to next) or "by_title"
     *   (the episode matching episodeTitle). Defaults to "by_title" if only episodeTitle is given.
     * @param count How many episodes to download for "latest" and "next_unplayed", 1 to 10. Defaults to 1.
     * @param episodeTitle Part of the episode title as spoken by the user, used with "by_title".
     * @param episodeId The ID of a specific episode from an earlier result. Takes precedence over all
     *   other parameters.
     * @return One entry per selected episode with its ID, title, podcast title and download status.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun downloadEpisodes(
        podcastName: String? = null,
        episodeSelector: String? = null,
        count: Int? = null,
        episodeTitle: String? = null,
        episodeId: Long? = null,
    ): List<EpisodeDownloadResult> = withContext(Dispatchers.IO) {
        DownloadFunctions.downloadEpisodes(
            applicationContext,
            podcastName,
            episodeSelector,
            count,
            episodeTitle,
            episodeId,
        )
    }

    /**
     * Gets the current download activity of the podcast app. Use when the user asks what is being
     * downloaded, how far a download is, or whether a download has finished.
     *
     * @return The episodes currently downloading or waiting to download with their progress, and the
     *   number of episodes already downloaded.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getDownloadStatus(): DownloadStatusInfo = withContext(Dispatchers.IO) {
        DownloadFunctions.getDownloadStatus(applicationContext)
    }

    /**
     * Cancels running or waiting episode downloads. Use when the user asks to stop or cancel a
     * download, e.g. "cancel the download of XY" or "stop all downloads". The user may speak names
     * imprecisely; only active downloads matching all given criteria are cancelled.
     *
     * @param podcastName The name of the podcast whose downloads should be cancelled, as spoken by the user.
     * @param episodeTitle Part of the title of the episode whose download should be cancelled.
     * @param episodeId The ID of the episode whose download should be cancelled, from an earlier result.
     * @param cancelAll Set to true to cancel all downloads. The other parameters are ignored then.
     * @return The episodes whose downloads were cancelled.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun cancelDownloads(
        podcastName: String? = null,
        episodeTitle: String? = null,
        episodeId: Long? = null,
        cancelAll: Boolean? = null,
    ): List<EpisodeDownloadResult> = withContext(Dispatchers.IO) {
        DownloadFunctions.cancelDownloads(applicationContext, podcastName, episodeTitle, episodeId, cancelAll)
    }

    /**
     * Deletes the downloaded file of an episode to free up storage. Use when the user asks to delete or
     * remove the download of a specific episode. The episode stays in the podcast and can be streamed
     * or downloaded again. The user may speak names imprecisely, pass them as heard.
     *
     * @param podcastName The name of the subscribed podcast as spoken by the user. Required with episodeTitle.
     * @param episodeTitle Part of the episode title as spoken by the user.
     * @param episodeId The ID of the episode from an earlier result. Takes precedence over the other parameters.
     * @return The episode with status "deleted", or "not_downloaded" if it had no downloaded file.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun deleteDownloadedEpisode(
        podcastName: String? = null,
        episodeTitle: String? = null,
        episodeId: Long? = null,
    ): EpisodeDownloadResult = withContext(Dispatchers.IO) {
        DownloadFunctions.deleteDownloadedEpisode(applicationContext, podcastName, episodeTitle, episodeId)
    }

    /**
     * Shows the playback queue (the "up next" list) of the podcast app in playback order. Use when the user
     * asks what is in their queue, what plays next, or before moving or removing queued episodes to find
     * their exact titles, IDs and positions.
     *
     * @param maxItems The maximum number of queued episodes to return. Leave empty to return the first 50.
     * @return The queue with its total size, whether it is kept sorted automatically, and the episodes with
     *   their 1-based positions, IDs, titles, podcast titles, durations, download state and which one is
     *   currently playing.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getQueue(maxItems: Int? = null): QueueInfo = withContext(Dispatchers.IO) {
        QueueFunctions.getQueue(maxItems)
    }

    /**
     * Adds an episode to the playback queue of the podcast app. Use when the user says things like "add the
     * latest episode of X to my queue", "queue the episode about Y from X" or "play this next" (position
     * "next"). The user may speak podcast and episode names imprecisely; they are matched fuzzily against the
     * subscribed podcasts. If the episode is already in the queue, it is moved to the requested position
     * instead. If the queue is kept sorted automatically, the position is ignored and the sort order decides.
     *
     * @param podcastName The name of a subscribed podcast, as spoken by the user. Required unless episodeId
     *   is given.
     * @param episodeSelector Which episode of the podcast to add: "latest" (default), "next_unplayed" (oldest
     *   unplayed), "resume" (an episode in progress) or "by_title" (default when episodeTitle is given).
     * @param episodeTitle Part of the episode title, as spoken by the user, to pick a specific episode.
     * @param episodeId The ID of the episode, if known from an earlier call. Takes precedence over the names.
     * @param position Where to insert the episode: "end" (default), "front", "next" (right after the
     *   currently playing episode) or a 1-based position number.
     * @return The added episode with its 1-based queue position, whether it was already queued before, and
     *   the new queue size.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun addToQueue(
        podcastName: String? = null,
        episodeSelector: String? = null,
        episodeTitle: String? = null,
        episodeId: Long? = null,
        position: String? = null,
    ): AddToQueueResult = withContext(Dispatchers.IO) {
        QueueFunctions.addToQueue(applicationContext, podcastName, episodeSelector, episodeTitle, episodeId, position)
    }

    /**
     * Moves an episode that is already in the playback queue to another position. Use when the user wants to
     * reorder the queue, e.g. "move the Radiolab episode to the top" or "play the episode about Y next". The
     * episode is matched among the queued episodes by podcast name and/or episode title, which the user may
     * speak imprecisely. Not possible while the queue is kept sorted automatically.
     *
     * @param podcastName The name of the podcast of the queued episode, as spoken by the user. Without an
     *   episode title, the first queued episode of that podcast is moved.
     * @param episodeTitle Part of the title of the queued episode, as spoken by the user.
     * @param episodeId The ID of the queued episode, if known from an earlier call. Takes precedence over the
     *   names.
     * @param toPosition The target position: a 1-based position number, "front", "next" (right after the
     *   currently playing episode) or "end".
     * @return The moved episode with its new 1-based queue position.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun moveQueueItem(
        podcastName: String? = null,
        episodeTitle: String? = null,
        episodeId: Long? = null,
        toPosition: String? = null,
    ): QueueItemInfo = withContext(Dispatchers.IO) {
        QueueFunctions.moveQueueItem(podcastName, episodeTitle, episodeId, toPosition)
    }

    /**
     * Removes an episode from the playback queue. Use when the user says things like "remove the X episode
     * from my queue". The episode is matched among the queued episodes by podcast name and/or episode title,
     * which the user may speak imprecisely. The episode itself is not deleted.
     *
     * @param podcastName The name of the podcast of the queued episode, as spoken by the user. Without an
     *   episode title, the first queued episode of that podcast is removed.
     * @param episodeTitle Part of the title of the queued episode, as spoken by the user.
     * @param episodeId The ID of the queued episode, if known from an earlier call. Takes precedence over the
     *   names.
     * @return The removed episode with the 1-based position it had in the queue.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun removeFromQueue(
        podcastName: String? = null,
        episodeTitle: String? = null,
        episodeId: Long? = null,
    ): QueueItemInfo = withContext(Dispatchers.IO) {
        QueueFunctions.removeFromQueue(applicationContext, podcastName, episodeTitle, episodeId)
    }

    /**
     * Removes all episodes from the playback queue. Use only when the user explicitly asks to clear or empty
     * the whole queue. This cannot be undone, so always confirm with the user before calling it.
     *
     * @return The number of episodes that were removed from the queue.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun clearQueue(): Int = withContext(Dispatchers.IO) {
        QueueFunctions.clearQueue()
    }

    /**
     * Searches online podcast directories for podcasts by name or topic, including podcasts the user
     * is not subscribed to yet. Use when the user wants to find, discover or subscribe to a new
     * podcast, or asks whether a podcast exists. The user may speak podcast names imprecisely, so pass
     * the name as heard and pick the best matching result.
     *
     * @param query The podcast name, author or topic to search for, for example "Inside Austria".
     * @param maxResults The maximum number of podcasts to return. Optional, defaults to 5, at most 20.
     * @return The matching podcasts with title, author, feed URL and whether the user is already
     * subscribed, best match first.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun searchPodcastDirectory(query: String, maxResults: Int? = null): List<DirectoryPodcast> =
        withContext(Dispatchers.IO) {
            DiscoveryFunctions.searchPodcastDirectory(query, maxResults)
        }

    /**
     * Subscribes the user to a podcast so that its new episodes appear in the app. Use when the user
     * asks to subscribe to, follow or add a podcast. Prefer passing the exact feed URL returned by
     * searchPodcastDirectory; if only a name is given, the best match from the online podcast directory
     * is subscribed, and the result tells which podcast that was so it can be confirmed to the user.
     * The user may speak podcast names imprecisely. Subscribing to a podcast the user already follows
     * changes nothing and is reported via wasAlreadySubscribed.
     *
     * @param feedUrl The feed URL of the podcast, for example from searchPodcastDirectory. Optional if
     * podcastName is given.
     * @param podcastName The name of the podcast to search for and subscribe to. Only used if feedUrl
     * is not given.
     * @return The subscribed podcast with its ID, title, author, feed URL and whether the user was
     * already subscribed before.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun subscribeToPodcast(feedUrl: String? = null, podcastName: String? = null): SubscribeResult =
        withContext(Dispatchers.IO) {
            DiscoveryFunctions.subscribeToPodcast(applicationContext, feedUrl, podcastName)
        }

    /**
     * Unsubscribes the user from a podcast by archiving it. Use when the user asks to unsubscribe from,
     * unfollow or stop following a podcast. Archived podcasts are no longer updated and are hidden from
     * the subscription list, but their episodes, downloads and playback history are kept, and the user
     * can restore them in the app. The user may speak podcast names imprecisely.
     *
     * @param podcastName The name of the subscribed podcast. Optional if podcastId is given.
     * @param podcastId The ID of the subscribed podcast, for example from listSubscriptions. Optional if
     * podcastName is given.
     * @return The podcast that was unsubscribed.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun unsubscribeFromPodcast(podcastName: String? = null, podcastId: Long? = null): PodcastInfo =
        withContext(Dispatchers.IO) {
            DiscoveryFunctions.unsubscribeFromPodcast(applicationContext, podcastName, podcastId)
        }

    /**
     * Searches the episodes of the podcasts the user is subscribed to by words in their title or
     * description. Use when the user asks for a specific episode or topic in their library, for example
     * "the episode about black holes", or to find the ID of an episode before playing, downloading or
     * queueing it. The user may speak names and titles imprecisely, so prefer distinctive keywords.
     *
     * @param query The words to search for in episode titles and descriptions.
     * @param podcastName The name of a subscribed podcast to limit the search to. Optional, searches all
     * subscribed podcasts if not given.
     * @return Up to 10 matching episodes, newest first, with episode ID, title, podcast, publication
     * date, duration and whether each is played, downloaded or queued.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun searchMyEpisodes(query: String, podcastName: String? = null): List<EpisodeSearchResult> =
        withContext(Dispatchers.IO) {
            DiscoveryFunctions.searchMyEpisodes(query, podcastName)
        }

    /**
     * Starts playing a podcast episode in the podcast app. Use when the user asks to play a podcast or a
     * specific episode, e.g. "play the latest episode of X", "play X", "play the episode about Y of X",
     * "play the next unplayed episode of X" or "continue X". Playback starts in the background without
     * opening the app. Podcast names and episode titles may be spoken imprecisely or partially; pass them as
     * the user said them, the app matches them against the subscriptions. To continue whatever was playing
     * last without naming a podcast, call resumePlayback instead.
     *
     * @param podcastName The name of the subscribed podcast as spoken by the user, e.g. "inside austria".
     *   Leave empty when the episode is given by episodeId, or to search all podcasts by episodeTitle.
     * @param episodeSelection Which episode of the podcast to play. One of: "latest" (the newest episode,
     *   the default), "next_unplayed" (the oldest episode the user has not played yet, to listen in order),
     *   "resume" (the episode the user started most recently but did not finish), "by_title" (the episode
     *   matching episodeTitle, the default when episodeTitle is given).
     * @param episodeTitle Words from the title of the episode to play, as spoken by the user. Only needed to
     *   play a specific episode.
     * @param episodeId The exact ID of the episode, if known from an earlier function result. Takes priority
     *   over all other parameters.
     * @return The episode that is now playing, with its podcast, position and playback state.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun playEpisode(
        podcastName: String? = null,
        episodeSelection: String? = null,
        episodeTitle: String? = null,
        episodeId: Long? = null,
    ): NowPlayingInfo = PlaybackFunctions.playEpisode(
        applicationContext,
        podcastName,
        episodeSelection,
        episodeTitle,
        episodeId,
    )

    /**
     * Pauses the podcast that is currently playing. Use when the user asks to pause, stop or hold the
     * podcast or episode.
     *
     * @return The episode in the player, now paused.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun pausePlayback(): NowPlayingInfo = PlaybackFunctions.pausePlayback(applicationContext)

    /**
     * Resumes podcast playback. Use when the user asks to resume, continue or unpause the podcast without
     * naming a specific podcast. If nothing is loaded in the player, the episode that was played last is
     * continued.
     *
     * @return The episode that is now playing.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun resumePlayback(): NowPlayingInfo = PlaybackFunctions.resumePlayback(applicationContext)

    /**
     * Skips forward in the episode that is currently playing. Use when the user asks to skip ahead, fast
     * forward or jump forward by some time.
     *
     * @param seconds How many seconds to skip forward. Convert minutes to seconds. Leave empty to use the
     *   skip amount configured by the user.
     * @return The episode in the player with its new position.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun skipForward(seconds: Int? = null): NowPlayingInfo =
        PlaybackFunctions.skipForward(applicationContext, seconds)

    /**
     * Skips backward in the episode that is currently playing. Use when the user asks to rewind, go back or
     * replay the last seconds or minutes.
     *
     * @param seconds How many seconds to skip backward. Convert minutes to seconds. Leave empty to use the
     *   rewind amount configured by the user.
     * @return The episode in the player with its new position.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun skipBackward(seconds: Int? = null): NowPlayingInfo =
        PlaybackFunctions.skipBackward(applicationContext, seconds)

    /**
     * Skips the current episode and plays the next episode in the queue. Use when the user asks to skip this
     * episode or play the next episode.
     *
     * @return The episode that is now playing.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun skipToNextEpisode(): NowPlayingInfo = PlaybackFunctions.skipToNextEpisode(applicationContext)

    /**
     * Changes the playback speed of the podcast player. Use when the user asks to play faster, slower or at a
     * specific speed.
     *
     * @param speed The new playback speed between 0.5 and 4.0, where 1.0 is normal speed, e.g. 1.5 for
     *   "one and a half times".
     * @return The episode in the player with its new playback speed.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setPlaybackSpeed(speed: Float): NowPlayingInfo =
        PlaybackFunctions.setPlaybackSpeed(applicationContext, speed)

    /**
     * Starts a sleep timer that stops podcast playback later. Use when the user asks to stop playing after
     * some time or after a number of episodes, e.g. "stop the podcast in 30 minutes" or "stop after this
     * episode". Requires an episode to be playing. Provide exactly one of minutes or episodes.
     *
     * @param minutes The number of minutes after which playback stops.
     * @param episodes The number of episodes after which playback stops, e.g. 1 for "after this episode".
     * @return The sleep timer that was started.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setSleepTimer(minutes: Int? = null, episodes: Int? = null): SleepTimerInfo =
        PlaybackFunctions.setSleepTimer(applicationContext, minutes, episodes)

    /**
     * Cancels the sleep timer of the podcast player. Use when the user asks to turn off, cancel or disable
     * the sleep timer.
     *
     * @return True if a sleep timer was active and is now cancelled, false if no sleep timer was active.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun cancelSleepTimer(): Boolean = PlaybackFunctions.cancelSleepTimer(applicationContext)

    /**
     * Gets the podcast episode that is loaded in the player. Use when the user asks what is playing, which
     * episode this is, how much of the episode is left, or before controlling playback to confirm the
     * current episode.
     *
     * @return The episode in the player with its podcast, position, duration, playback state and speed.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getNowPlaying(): NowPlayingInfo = PlaybackFunctions.getNowPlaying(applicationContext)
}
