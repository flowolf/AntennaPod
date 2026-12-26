package de.danoeh.antennapod.appfunctions

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.appfunctions.AppFunctionAppUnknownException
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionPermissionRequiredException
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import de.danoeh.antennapod.event.playback.SleepTimerUpdatedEvent
import de.danoeh.antennapod.model.feed.FeedItemFilter
import de.danoeh.antennapod.model.feed.FeedMedia
import de.danoeh.antennapod.playback.base.MediaItemAdapter
import de.danoeh.antennapod.playback.service.Media3PlaybackService
import de.danoeh.antennapod.playback.service.PlaybackServiceStarter
import de.danoeh.antennapod.playback.service.internal.MediaLibrarySessionCallback
import de.danoeh.antennapod.storage.database.DBReader
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences
import de.danoeh.antennapod.storage.preferences.SleepTimerPreferences
import de.danoeh.antennapod.storage.preferences.SleepTimerType
import de.danoeh.antennapod.storage.preferences.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.greenrobot.eventbus.EventBus
import java.util.Locale
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object PlaybackFunctions {
    private const val TAG = "AppFunctionsPlayback"
    private const val START_TIMEOUT_MS = 8000L
    private const val SKIP_TIMEOUT_MS = 5000L
    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 4.0f

    @WorkerThread
    fun resolveEpisode(
        podcastName: String?,
        episodeSelection: String?,
        episodeTitle: String?,
        episodeId: Long?,
    ): FeedMedia {
        if (episodeId != null && episodeId > 0) {
            return EpisodeLookup.findEpisodeById(episodeId)?.media
                ?: throw AppFunctionElementNotFoundException("No episode with ID $episodeId found.")
        }
        val title = episodeTitle?.takeIf { it.isNotBlank() }
        if (podcastName.isNullOrBlank()) {
            if (title == null) {
                throw AppFunctionInvalidArgumentException(
                    "Provide podcastName, episodeTitle or episodeId. To continue the last episode, use resumePlayback.",
                )
            }
            return DBReader.searchFeedItems(0, title, FeedItemFilter(FeedItemFilter.HAS_MEDIA))
                .firstNotNullOfOrNull { it.media }
                ?: throw AppFunctionElementNotFoundException("No episode matching \"$title\" found.")
        }
        val selector = parseEpisodeSelection(episodeSelection, title)
        val media = EpisodeLookup.findEpisode(podcastName, selector, title)?.media
        if (media != null) {
            return media
        }
        if (EpisodeLookup.findSubscribedFeed(podcastName) == null) {
            throw AppFunctionElementNotFoundException(
                "No subscribed podcast matches \"$podcastName\". Call listSubscriptions to get the exact titles.",
            )
        }
        throw AppFunctionElementNotFoundException("No matching episode found in podcast \"$podcastName\".")
    }

    fun parseEpisodeSelection(episodeSelection: String?, episodeTitle: String?): EpisodeSelector {
        val normalized = episodeSelection?.trim()?.lowercase(Locale.ROOT)?.replace(Regex("[\\s-]+"), "_")
        val selector = when (normalized) {
            null, "" -> if (episodeTitle.isNullOrBlank()) EpisodeSelector.LATEST else EpisodeSelector.BY_TITLE
            "latest", "newest", "last", "most_recent" -> EpisodeSelector.LATEST
            "next_unplayed", "oldest_unplayed", "next", "unplayed", "oldest" -> EpisodeSelector.NEXT_UNPLAYED
            "resume", "continue", "in_progress" -> EpisodeSelector.RESUME
            "by_title", "title" -> EpisodeSelector.BY_TITLE
            else -> throw AppFunctionInvalidArgumentException(
                "Unknown episodeSelection \"$episodeSelection\". Use latest, next_unplayed, resume or by_title.",
            )
        }
        if (selector == EpisodeSelector.BY_TITLE && episodeTitle.isNullOrBlank()) {
            throw AppFunctionInvalidArgumentException("episodeTitle is required when episodeSelection is by_title.")
        }
        return selector
    }

    @WorkerThread
    fun resolveResumeMedia(): FeedMedia = DBReader.getFeedMedia(PlaybackPreferences.getCurrentlyPlayingFeedMediaId())
        ?: DBReader.getPausedQueue(1).firstNotNullOfOrNull { it.media }
        ?: throw AppFunctionElementNotFoundException("There is no episode to resume. Use playEpisode instead.")

    fun validatePlaybackSpeed(speed: Float): Float {
        if (speed.isNaN() || speed < MIN_SPEED || speed > MAX_SPEED) {
            throw AppFunctionInvalidArgumentException("The playback speed must be between $MIN_SPEED and $MAX_SPEED.")
        }
        return speed
    }

    fun toNowPlayingInfo(
        media: FeedMedia,
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        speed: Float,
    ): NowPlayingInfo {
        val item = media.item
        val duration = if (durationMs > 0 && durationMs != C.TIME_UNSET) durationMs else media.duration.toLong()
        return NowPlayingInfo(
            episodeId = item?.id ?: 0,
            episodeTitle = item?.title.orEmpty(),
            podcastId = item?.feedId ?: 0,
            podcastTitle = item?.feed?.title.orEmpty(),
            positionSeconds = (positionMs.coerceAtLeast(0) / 1000).toInt(),
            durationSeconds = (duration.coerceAtLeast(0) / 1000).toInt(),
            isPlaying = isPlaying,
            playbackSpeed = speed,
        )
    }

    suspend fun playEpisode(
        context: Context,
        podcastName: String?,
        episodeSelection: String?,
        episodeTitle: String?,
        episodeId: Long?,
    ): NowPlayingInfo {
        Log.d(TAG, "playEpisode podcast=$podcastName selection=$episodeSelection title=$episodeTitle id=$episodeId")
        val media = withContext(Dispatchers.IO) {
            resolveEpisode(podcastName, episodeSelection, episodeTitle, episodeId)
        }
        return startMedia(context, media)
    }

    suspend fun resumePlayback(context: Context): NowPlayingInfo = withController(context) { controller ->
        if (isLoaded(controller)) {
            controller.play()
            awaitCondition(controller, START_TIMEOUT_MS) { it.isPlaying || it.playerError != null }
            checkStarted(controller)
            return@withController nowPlaying(controller)
        }
        val media = withContext(Dispatchers.IO) { resolveResumeMedia() }
        startMedia(context, media)
    }

    suspend fun pausePlayback(context: Context): NowPlayingInfo = withLoadedController(context) { controller ->
        controller.pause()
        nowPlaying(controller)
    }

    suspend fun skipForward(context: Context, seconds: Int?): NowPlayingInfo =
        withLoadedController(context) { controller ->
            val amount = seconds?.takeIf { it > 0 } ?: UserPreferences.getFastForwardSecs()
            var target = controller.currentPosition + amount * 1000L
            if (controller.duration != C.TIME_UNSET && controller.duration > 0) {
                target = target.coerceAtMost(controller.duration)
            }
            controller.seekTo(target)
            nowPlaying(controller)
        }

    suspend fun skipBackward(context: Context, seconds: Int?): NowPlayingInfo =
        withLoadedController(context) { controller ->
            val amount = seconds?.takeIf { it > 0 } ?: UserPreferences.getRewindSecs()
            controller.seekTo((controller.currentPosition - amount * 1000L).coerceAtLeast(0))
            nowPlaying(controller)
        }

    suspend fun skipToNextEpisode(context: Context): NowPlayingInfo = withLoadedController(context) { controller ->
        val previousId = controller.currentMediaItem?.mediaId
        controller.seekToNextMediaItem()
        awaitCondition(controller, SKIP_TIMEOUT_MS) {
            it.currentMediaItem == null || it.currentMediaItem?.mediaId != previousId
        }
        if (!isLoaded(controller) || controller.currentMediaItem?.mediaId == previousId) {
            throw AppFunctionElementNotFoundException("There is no next episode in the queue.")
        }
        nowPlaying(controller)
    }

    suspend fun setPlaybackSpeed(context: Context, speed: Float): NowPlayingInfo {
        val validSpeed = validatePlaybackSpeed(speed)
        return withLoadedController(context) { controller ->
            controller.setPlaybackSpeed(validSpeed)
            nowPlaying(controller)
        }
    }

    suspend fun setSleepTimer(context: Context, minutes: Int?, episodes: Int?): SleepTimerInfo {
        val validMinutes = minutes?.takeIf { it > 0 }
        val validEpisodes = episodes?.takeIf { it > 0 }
        if ((validMinutes == null) == (validEpisodes == null)) {
            throw AppFunctionInvalidArgumentException("Provide either minutes or episodes as a positive number.")
        }
        return withLoadedController(context) { controller ->
            if (!controller.playWhenReady) {
                throw AppFunctionElementNotFoundException("Nothing is playing. A sleep timer needs a playing episode.")
            }
            if (validMinutes != null) {
                SleepTimerPreferences.setSleepTimerType(SleepTimerType.CLOCK)
                SleepTimerPreferences.setLastTimer(validMinutes.toString())
            } else {
                SleepTimerPreferences.setSleepTimerType(SleepTimerType.EPISODES)
                SleepTimerPreferences.setLastTimer(validEpisodes.toString())
            }
            await(
                context,
                controller.sendCustomCommand(MediaLibrarySessionCallback.SESSION_COMMAND_SET_SLEEP_TIMER, Bundle.EMPTY),
            )
            SleepTimerInfo(minutes = validMinutes ?: 0, episodes = validEpisodes ?: 0)
        }
    }

    suspend fun cancelSleepTimer(context: Context): Boolean {
        val event = EventBus.getDefault().getStickyEvent(SleepTimerUpdatedEvent::class.java)
        val wasActive = event != null && !event.isCancelled && !event.isOver
        withController(context) { controller ->
            await(
                context,
                controller.sendCustomCommand(
                    MediaLibrarySessionCallback.SESSION_COMMAND_DISABLE_SLEEP_TIMER,
                    Bundle.EMPTY,
                ),
            )
        }
        return wasActive
    }

    suspend fun getNowPlaying(context: Context): NowPlayingInfo = withController(context) { controller ->
        if (isLoaded(controller)) {
            return@withController nowPlaying(controller)
        }
        val media = withContext(Dispatchers.IO) {
            DBReader.getFeedMedia(PlaybackPreferences.getCurrentlyPlayingFeedMediaId())
        } ?: throw AppFunctionElementNotFoundException("Nothing is loaded in the player.")
        toNowPlayingInfo(media, media.position.toLong(), media.duration.toLong(), false, 1.0f)
    }

    private suspend fun startMedia(context: Context, media: FeedMedia): NowPlayingInfo =
        withController(context) { controller ->
            val mediaId = media.id.toString()
            Log.d(TAG, "Starting playback of media $mediaId (${media.item?.title})")
            PlaybackServiceStarter(context, media).start()
            awaitCondition(controller, START_TIMEOUT_MS) {
                it.playerError != null ||
                    it.currentMediaItem?.mediaId == MediaItemAdapter.MEDIA_ID_CONFIRM_STREAMING ||
                    (it.currentMediaItem?.mediaId == mediaId && it.isPlaying)
            }
            checkStarted(controller)
            Log.d(TAG, "Now playing ${controller.currentMediaItem?.mediaId}, isPlaying=${controller.isPlaying}")
            nowPlaying(controller)
        }

    private fun checkStarted(controller: MediaController) {
        if (controller.currentMediaItem?.mediaId == MediaItemAdapter.MEDIA_ID_CONFIRM_STREAMING) {
            throw AppFunctionPermissionRequiredException(
                "Streaming over mobile data needs confirmation. Ask the user to confirm in the player notification " +
                    "or the app, or to download the episode first.",
            )
        }
        controller.playerError?.let {
            Log.e(TAG, "Playback failed", it)
            throw AppFunctionAppUnknownException("Playback failed: ${it.message}")
        }
    }

    private fun isLoaded(controller: MediaController): Boolean {
        val mediaId = controller.currentMediaItem?.mediaId
        return mediaId != null && mediaId.toLongOrNull() != null
    }

    private suspend fun nowPlaying(controller: MediaController): NowPlayingInfo {
        val mediaId = controller.currentMediaItem?.mediaId?.toLongOrNull()
            ?: throw AppFunctionElementNotFoundException("Nothing is loaded in the player.")
        val positionMs = controller.currentPosition
        val durationMs = controller.duration
        val isPlaying = controller.playWhenReady && controller.playbackState != Player.STATE_ENDED &&
            controller.playbackState != Player.STATE_IDLE
        val speed = controller.playbackParameters.speed
        val media = withContext(Dispatchers.IO) { DBReader.getFeedMedia(mediaId) }
            ?: throw AppFunctionElementNotFoundException("The episode in the player no longer exists.")
        return toNowPlayingInfo(media, positionMs, durationMs, isPlaying, speed)
    }

    private suspend fun <T> withLoadedController(context: Context, block: suspend (MediaController) -> T): T =
        withController(context) { controller ->
            if (!isLoaded(controller)) {
                throw AppFunctionElementNotFoundException(
                    "Nothing is loaded in the player. Use playEpisode or resumePlayback first.",
                )
            }
            block(controller)
        }

    private suspend fun <T> withController(context: Context, block: suspend (MediaController) -> T): T =
        withContext(Dispatchers.Main) {
            val token = SessionToken(context, ComponentName(context, Media3PlaybackService::class.java))
            val controller = await(context, MediaController.Builder(context, token).buildAsync())
            try {
                block(controller)
            } finally {
                controller.release()
            }
        }

    private suspend fun awaitCondition(
        controller: MediaController,
        timeoutMs: Long,
        condition: (MediaController) -> Boolean,
    ) {
        var onChange: (() -> Unit)? = null
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                onChange?.invoke()
            }
        }
        controller.addListener(listener)
        try {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { continuation ->
                    onChange = {
                        if (condition(controller) && continuation.isActive) {
                            continuation.resume(Unit)
                        }
                    }
                    onChange?.invoke()
                }
            }
        } finally {
            controller.removeListener(listener)
        }
    }

    private suspend fun <T> await(context: Context, future: ListenableFuture<T>): T =
        suspendCancellableCoroutine { continuation ->
            future.addListener({
                try {
                    continuation.resume(future.get())
                } catch (e: ExecutionException) {
                    continuation.resumeWithException(e.cause ?: e)
                }
            }, ContextCompat.getMainExecutor(context))
            continuation.invokeOnCancellation { future.cancel(false) }
        }
}
