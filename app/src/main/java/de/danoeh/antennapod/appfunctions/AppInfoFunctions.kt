package de.danoeh.antennapod.appfunctions

import androidx.annotation.WorkerThread
import de.danoeh.antennapod.model.feed.Feed
import de.danoeh.antennapod.model.feed.FeedItemFilter
import de.danoeh.antennapod.storage.database.DBReader

object AppInfoFunctions {
    @WorkerThread
    fun listSubscriptions(): List<PodcastInfo> = DBReader.getFeedList()
        .filter { it.state == Feed.STATE_SUBSCRIBED }
        .map { feed ->
            PodcastInfo(
                podcastId = feed.id,
                title = feed.title.orEmpty(),
                author = feed.author,
                episodeCount = DBReader.getFeedEpisodeCount(feed.id, FeedItemFilter.unfiltered()),
                unplayedEpisodeCount = DBReader.getFeedEpisodeCount(feed.id, FeedItemFilter(FeedItemFilter.UNPLAYED)),
            )
        }
}
