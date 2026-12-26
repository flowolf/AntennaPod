package de.danoeh.antennapod.appfunctions

import androidx.appfunctions.AppFunctionSerializable

/** A podcast the user is subscribed to. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class PodcastInfo(
    /** The unique ID of the podcast in the app. */
    val podcastId: Long,
    /** The title of the podcast. */
    val title: String,
    /** The author of the podcast, if known. */
    val author: String?,
    /** The total number of episodes of the podcast. */
    val episodeCount: Int,
    /** The number of episodes the user has not played yet. */
    val unplayedEpisodeCount: Int,
)
