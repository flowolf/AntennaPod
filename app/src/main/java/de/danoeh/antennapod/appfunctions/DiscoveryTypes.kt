package de.danoeh.antennapod.appfunctions

import androidx.appfunctions.AppFunctionSerializable

/** A podcast found in an online podcast directory. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class DirectoryPodcast(
    /** The title of the podcast. */
    val title: String,
    /** The author of the podcast, if known. */
    val author: String?,
    /** The feed URL of the podcast. Pass it to subscribeToPodcast to subscribe to exactly this podcast. */
    val feedUrl: String,
    /** Whether the user is already subscribed to this podcast. */
    val isSubscribed: Boolean,
)

/** The result of subscribing to a podcast. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SubscribeResult(
    /** The unique ID of the podcast in the app. */
    val podcastId: Long,
    /** The title of the podcast that the user is now subscribed to. */
    val title: String,
    /** The author of the podcast, if known. */
    val author: String?,
    /** The feed URL of the podcast. */
    val feedUrl: String,
    /** True if the user was already subscribed to this podcast before, so nothing was changed. */
    val wasAlreadySubscribed: Boolean,
    /** The number of episodes of the podcast that are currently known to the app. */
    val episodeCount: Int,
)

/** An episode from the user's podcast library. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class EpisodeSearchResult(
    /** The unique ID of the episode in the app. Use it to play, download or queue exactly this episode. */
    val episodeId: Long,
    /** The title of the episode. */
    val title: String,
    /** The unique ID of the podcast the episode belongs to. */
    val podcastId: Long,
    /** The title of the podcast the episode belongs to. */
    val podcastTitle: String,
    /** The publication date of the episode in ISO-8601 format (yyyy-MM-dd), if known. */
    val publishDate: String?,
    /** The duration of the episode in seconds, or 0 if unknown. */
    val durationSeconds: Int,
    /** Whether the user has already played the episode. */
    val isPlayed: Boolean,
    /** Whether the episode is downloaded to the device. */
    val isDownloaded: Boolean,
    /** Whether the episode is in the playback queue. */
    val isInQueue: Boolean,
)
