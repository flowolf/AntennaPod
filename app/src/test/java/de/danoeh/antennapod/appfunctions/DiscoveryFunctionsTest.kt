package de.danoeh.antennapod.appfunctions

import android.content.Context
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import de.danoeh.antennapod.model.feed.Feed
import de.danoeh.antennapod.model.feed.FeedItem
import de.danoeh.antennapod.model.feed.FeedMedia
import de.danoeh.antennapod.net.download.serviceinterface.FeedUpdateManager
import de.danoeh.antennapod.net.download.serviceinterface.FeedUpdateManagerStub
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueue
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueueStub
import de.danoeh.antennapod.storage.database.DBReader
import de.danoeh.antennapod.storage.database.DBWriter
import de.danoeh.antennapod.storage.database.FeedDatabaseWriter
import de.danoeh.antennapod.storage.database.PodDBAdapter
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences
import de.danoeh.antennapod.storage.preferences.UserPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.Date

@RunWith(RobolectricTestRunner::class)
class DiscoveryFunctionsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        UserPreferences.init(context)
        PlaybackPreferences.init(context)
        PodDBAdapter.init(context)
        PodDBAdapter.deleteDatabase()
        SynchronizationQueue.setInstance(SynchronizationQueueStub())
        FeedUpdateManager.setInstance(FeedUpdateManagerStub())

        val radiolab = Feed("http://example.com/radiolab", null, "Radiolab")
        radiolab.items = ArrayList()
        addItem(radiolab, "radiolab-1", "Black holes", 1, true)
        addItem(radiolab, "radiolab-2", "Space Special", 2, false)
        FeedDatabaseWriter.updateFeed(context, radiolab, false)

        val lage = Feed("http://example.com/lage", null, "Die Lage der Nation")
        lage.items = ArrayList()
        addItem(lage, "lage-1", "Space politics", 1, false)
        FeedDatabaseWriter.updateFeed(context, lage, false)
    }

    @After
    fun tearDown() {
        PodDBAdapter.tearDownTests()
    }

    @Test
    fun testSearchMyEpisodes() {
        val results = DiscoveryFunctions.searchMyEpisodes("space", null)
        assertEquals(listOf("Space Special", "Space politics"), results.map { it.title })
        assertEquals("Radiolab", results[0].podcastTitle)
        assertEquals(300, results[0].durationSeconds)
        assertFalse(results[0].isPlayed)
        assertFalse(results[0].isInQueue)

        val item = DBReader.getFeedItem(results[1].episodeId)!!
        DBWriter.addQueueItem(context, item).get()
        assertTrue(DiscoveryFunctions.searchMyEpisodes("space", null)[1].isInQueue)
    }

    @Test
    fun testSearchMyEpisodesInPodcast() {
        val results = DiscoveryFunctions.searchMyEpisodes("Space", "lage der nation")
        assertEquals(listOf("Space politics"), results.map { it.title })
        assertTrue(DiscoveryFunctions.searchMyEpisodes("Black holes", "Radiolab")[0].isPlayed)
    }

    @Test(expected = AppFunctionElementNotFoundException::class)
    fun testSearchMyEpisodesUnknownPodcast() {
        DiscoveryFunctions.searchMyEpisodes("Space", "Unrelated")
    }

    @Test(expected = AppFunctionInvalidArgumentException::class)
    fun testSearchMyEpisodesEmptyQuery() {
        DiscoveryFunctions.searchMyEpisodes(" ", null)
    }

    @Test
    fun testParseAndSubscribe() {
        val url = "http://example.com/new-feed"
        val file = File.createTempFile("feed", ".xml")
        file.writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0"><channel>
            <title>New Podcast</title><link>http://example.com</link><description>Desc</description>
            <item><title>Episode 1</title><guid>e1</guid><pubDate>Mon, 01 Jan 2024 00:00:00 GMT</pubDate>
            <enclosure url="http://example.com/e1.mp3" length="1" type="audio/mpeg"/></item>
            <item><title>Episode 2</title><guid>e2</guid><pubDate>Tue, 02 Jan 2024 00:00:00 GMT</pubDate>
            <enclosure url="http://example.com/e2.mp3" length="1" type="audio/mpeg"/></item>
            </channel></rss>
            """.trimIndent(),
        )
        val parsed = DiscoveryFunctions.parseFeedFile(url, file)
        file.delete()
        val feed = DiscoveryFunctions.storeAndSubscribe(context, parsed)

        val fromDb = DBReader.getFeed(feed.id, false, 0, Int.MAX_VALUE)!!
        assertEquals("New Podcast", fromDb.title)
        assertEquals(Feed.STATE_SUBSCRIBED, fromDb.state)
        assertTrue(fromDb.preferences!!.keepUpdated)
        assertEquals(2, fromDb.items.size)

        val result = DiscoveryFunctions.subscribeToPodcast(context, url, null)
        assertTrue(result.wasAlreadySubscribed)
        assertEquals(feed.id, result.podcastId)
        assertEquals(2, result.episodeCount)
    }

    @Test
    fun testSubscribeAlreadySubscribed() {
        val result = DiscoveryFunctions.subscribeToPodcast(context, "http://example.com/radiolab", null)
        assertTrue(result.wasAlreadySubscribed)
        assertEquals("Radiolab", result.title)
    }

    @Test
    fun testUnsubscribeAndRestore() {
        val info = DiscoveryFunctions.unsubscribeFromPodcast(context, "radiolab", null)
        assertEquals("Radiolab", info.title)
        assertEquals(Feed.STATE_ARCHIVED, DBReader.getFeed(info.podcastId, false, 0, 0)!!.state)

        val result = DiscoveryFunctions.subscribeToPodcast(context, "http://example.com/radiolab", null)
        assertFalse(result.wasAlreadySubscribed)
        assertEquals(Feed.STATE_SUBSCRIBED, DBReader.getFeed(info.podcastId, false, 0, 0)!!.state)
    }

    @Test
    fun testUnsubscribeById() {
        val id = DBReader.getFeedList().first { it.title == "Die Lage der Nation" }.id
        assertEquals("Die Lage der Nation", DiscoveryFunctions.unsubscribeFromPodcast(context, null, id).title)
    }

    @Test(expected = AppFunctionElementNotFoundException::class)
    fun testUnsubscribeUnknown() {
        DiscoveryFunctions.unsubscribeFromPodcast(context, "Unrelated", null)
    }

    @Test(expected = AppFunctionInvalidArgumentException::class)
    fun testSubscribeWithoutArguments() {
        DiscoveryFunctions.subscribeToPodcast(context, null, " ")
    }

    private fun addItem(feed: Feed, identifier: String, title: String, pubDate: Long, played: Boolean) {
        val item = FeedItem()
        item.itemIdentifier = identifier
        item.title = title
        item.pubDate = Date(pubDate * 1000)
        item.setPlayed(played)
        val media = FeedMedia(item, "http://example.com/$identifier.mp3", 2, "audio/mpeg")
        media.setDuration(300000)
        item.setMedia(media)
        item.feed = feed
        feed.items.add(item)
    }
}
