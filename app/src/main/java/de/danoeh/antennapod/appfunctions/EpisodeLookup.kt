package de.danoeh.antennapod.appfunctions

import androidx.annotation.WorkerThread
import de.danoeh.antennapod.model.feed.Feed
import de.danoeh.antennapod.model.feed.FeedItem
import de.danoeh.antennapod.playback.service.internal.VoiceSearchQuery
import de.danoeh.antennapod.playback.service.internal.VoiceSearchResolver
import de.danoeh.antennapod.storage.database.DBReader

enum class EpisodeSelector { LATEST, NEXT_UNPLAYED, RESUME, BY_TITLE }

object EpisodeLookup {
    @WorkerThread
    fun findSubscribedFeed(name: String): Feed? = VoiceSearchResolver.findFeed(DBReader.getFeedList(), name)

    @WorkerThread
    fun findEpisode(podcastName: String, selector: EpisodeSelector, episodeTitle: String?): FeedItem? {
        val feed = findSubscribedFeed(podcastName) ?: return null
        val type = when (selector) {
            EpisodeSelector.LATEST -> VoiceSearchQuery.Type.LATEST
            EpisodeSelector.NEXT_UNPLAYED -> VoiceSearchQuery.Type.NEXT_UNPLAYED
            EpisodeSelector.RESUME -> VoiceSearchQuery.Type.RESUME
            EpisodeSelector.BY_TITLE -> VoiceSearchQuery.Type.EPISODE
        }
        return VoiceSearchResolver.selectEpisode(feed, type, episodeTitle)?.item
    }

    @WorkerThread
    fun findEpisodeById(id: Long): FeedItem? = DBReader.getFeedItem(id)
}
