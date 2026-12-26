package de.danoeh.antennapod.appfunctions

import androidx.appfunctions.AppFunctionSerializable

/** The outcome of a download related request for a single episode. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class EpisodeDownloadResult(
    /** The unique ID of the episode in the app. Can be used to refer to this episode in later calls. */
    val episodeId: Long,
    /** The title of the episode. */
    val episodeTitle: String,
    /** The title of the podcast the episode belongs to. */
    val podcastTitle: String,
    /**
     * What happened to the episode. One of "started" (download started), "waiting_for_wifi" (download
     * queued, it starts once an unmetered network is available because the user does not allow episode
     * downloads over mobile data), "already_downloaded", "already_downloading", "no_media" (the episode has
     * no audio or video file), "not_downloadable" (episode of a local folder), "cancelled", "deleted" or
     * "not_downloaded".
     */
    val status: String,
)

/** An episode that is currently being downloaded or waiting to be downloaded. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class ActiveDownloadInfo(
    /** The unique ID of the episode in the app. */
    val episodeId: Long,
    /** The title of the episode. */
    val episodeTitle: String,
    /** The title of the podcast the episode belongs to. */
    val podcastTitle: String,
    /** Either "downloading" or "queued". */
    val state: String,
    /** The download progress in percent (0-100), or 0 if the download has not started yet. */
    val progressPercent: Int,
)

/** An overview of the downloads in the podcast app. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class DownloadStatusInfo(
    /** The episodes that are currently being downloaded or are waiting to be downloaded. */
    val activeDownloads: List<ActiveDownloadInfo>,
    /** The total number of episodes that are already downloaded and available offline. */
    val downloadedEpisodeCount: Int,
)
