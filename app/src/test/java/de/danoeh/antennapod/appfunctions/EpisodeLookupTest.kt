package de.danoeh.antennapod.appfunctions

import android.content.Context
import de.danoeh.antennapod.model.feed.Feed
import de.danoeh.antennapod.model.feed.FeedItem
import de.danoeh.antennapod.model.feed.FeedMedia
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueue
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueueStub
import de.danoeh.antennapod.storage.database.FeedDatabaseWriter
import de.danoeh.antennapod.storage.database.PodDBAdapter
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences
import de.danoeh.antennapod.storage.preferences.UserPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Date

@RunWith(RobolectricTestRunner::class)
class EpisodeLookupTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        UserPreferences.init(context)
        PlaybackPreferences.init(context)
        PodDBAdapter.init(context)
        PodDBAdapter.deleteDatabase()
        SynchronizationQueue.setInstance(SynchronizationQueueStub())

        val radiolab = Feed("http://example.com/radiolab", null, "Radiolab")
        radiolab.items = ArrayList()
        addItem(radiolab, "radiolab-1", "Oldest played", 1, true, 0)
        addItem(radiolab, "radiolab-2", "In progress", 2, false, 1000)
        addItem(radiolab, "radiolab-3", "Unplayed", 3, false, 0)
        addItem(radiolab, "radiolab-4", "Space Special", 4, false, 0)
        FeedDatabaseWriter.updateFeed(context, radiolab, false)

        val lage = Feed("http://example.com/lage", null, "Die Lage der Nation")
        lage.items = ArrayList()
        addItem(lage, "lage-1", "Folge 1", 1, true, 0)
        addItem(lage, "lage-2", "Folge 2", 2, false, 0)
        FeedDatabaseWriter.updateFeed(context, lage, false)
    }

    @After
    fun tearDown() {
        PodDBAdapter.tearDownTests()
    }

    @Test
    fun testFindSubscribedFeed() {
        assertEquals("Radiolab", EpisodeLookup.findSubscribedFeed("radiolab")?.title)
        assertEquals("Die Lage der Nation", EpisodeLookup.findSubscribedFeed("Lage der Nation")?.title)
        assertNull(EpisodeLookup.findSubscribedFeed("Unrelated"))
    }

    @Test
    fun testFindEpisode() {
        assertEquals("Space Special", EpisodeLookup.findEpisode("Radiolab", EpisodeSelector.LATEST, null)?.title)
        assertEquals("In progress", EpisodeLookup.findEpisode("Radiolab", EpisodeSelector.NEXT_UNPLAYED, null)?.title)
        assertEquals("In progress", EpisodeLookup.findEpisode("Radiolab", EpisodeSelector.RESUME, null)?.title)
        assertEquals("Space Special", EpisodeLookup.findEpisode("Radiolab", EpisodeSelector.BY_TITLE, "Space")?.title)
        assertEquals("Folge 2", EpisodeLookup.findEpisode("Lage der Nation", EpisodeSelector.LATEST, null)?.title)
    }

    @Test
    fun testFindEpisodeNoMatch() {
        assertNull(EpisodeLookup.findEpisode("Unrelated", EpisodeSelector.LATEST, null))
        assertNull(EpisodeLookup.findEpisode("Radiolab", EpisodeSelector.BY_TITLE, null))
        assertNull(EpisodeLookup.findEpisode("Radiolab", EpisodeSelector.BY_TITLE, "Unrelated"))
    }

    @Test
    fun testFindEpisodeById() {
        val item = EpisodeLookup.findEpisode("Radiolab", EpisodeSelector.LATEST, null)!!
        assertEquals("Space Special", EpisodeLookup.findEpisodeById(item.id)?.title)
        assertNull(EpisodeLookup.findEpisodeById(-1))
    }

    @Test
    fun testListSubscriptions() {
        val podcasts = AppInfoFunctions.listSubscriptions().sortedBy { it.title }
        assertEquals(listOf("Die Lage der Nation", "Radiolab"), podcasts.map { it.title })
        assertEquals(4, podcasts[1].episodeCount)
        assertEquals(3, podcasts[1].unplayedEpisodeCount)
    }

    private fun addItem(feed: Feed, identifier: String, title: String, pubDate: Long, played: Boolean, position: Int) {
        val item = FeedItem()
        item.itemIdentifier = identifier
        item.title = title
        item.pubDate = Date(pubDate * 1000)
        item.setPlayed(played)
        val media = FeedMedia(item, "http://example.com/$identifier.mp3", 2, "audio/mpeg")
        media.setPosition(position)
        item.setMedia(media)
        item.feed = feed
        feed.items.add(item)
    }
}
