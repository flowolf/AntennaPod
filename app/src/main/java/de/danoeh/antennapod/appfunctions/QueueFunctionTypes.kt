package de.danoeh.antennapod.appfunctions

import androidx.appfunctions.AppFunctionSerializable

/** An episode in the playback queue of the podcast app. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class QueueItemInfo(
    /** The 1-based position of the episode in the queue. 1 is the episode that plays first. */
    val position: Int,
    /** The unique ID of the episode in the app. */
    val episodeId: Long,
    /** The title of the episode. */
    val title: String,
    /** The title of the podcast the episode belongs to, if known. */
    val podcastTitle: String?,
    /** The duration of the episode in seconds, or 0 if unknown. */
    val durationSeconds: Int,
    /** Whether the episode is downloaded and can be played offline. */
    val downloaded: Boolean,
    /** Whether this is the episode that is currently playing or paused in the player. */
    val currentlyPlaying: Boolean,
)

/** The playback queue of the podcast app. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class QueueInfo(
    /** The total number of episodes in the queue, which can be more than the number of returned items. */
    val totalCount: Int,
    /** Whether the queue is kept sorted automatically. If true, episodes cannot be moved manually. */
    val keepSorted: Boolean,
    /** The episodes in the queue, in playback order. */
    val items: List<QueueItemInfo>,
)

/** The result of adding an episode to the playback queue. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class AddToQueueResult(
    /** The episode with its new position in the queue. */
    val episode: QueueItemInfo,
    /** Whether the episode was already in the queue before, in which case it was moved instead of added. */
    val wasAlreadyQueued: Boolean,
    /** The total number of episodes in the queue after the change. */
    val queueSize: Int,
)
