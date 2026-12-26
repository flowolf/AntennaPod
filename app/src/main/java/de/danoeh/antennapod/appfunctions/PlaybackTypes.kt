package de.danoeh.antennapod.appfunctions

import androidx.appfunctions.AppFunctionSerializable

/** The episode that is currently loaded in the podcast player and the state of the player. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class NowPlayingInfo(
    /** The unique ID of the episode. Can be passed as episodeId to other functions. */
    val episodeId: Long,
    /** The title of the episode. */
    val episodeTitle: String,
    /** The unique ID of the podcast the episode belongs to. */
    val podcastId: Long,
    /** The title of the podcast the episode belongs to. */
    val podcastTitle: String,
    /** The current playback position in seconds. */
    val positionSeconds: Int,
    /** The total duration of the episode in seconds, or 0 if unknown. */
    val durationSeconds: Int,
    /** True if the episode is playing (or buffering to play), false if it is paused. */
    val isPlaying: Boolean,
    /** The current playback speed, where 1.0 is normal speed. */
    val playbackSpeed: Float,
)

/** A sleep timer that was started in the podcast player. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SleepTimerInfo(
    /** The number of minutes after which playback stops, or 0 if the timer counts episodes. */
    val minutes: Int,
    /** The number of episodes after which playback stops, or 0 if the timer counts minutes. */
    val episodes: Int,
)
