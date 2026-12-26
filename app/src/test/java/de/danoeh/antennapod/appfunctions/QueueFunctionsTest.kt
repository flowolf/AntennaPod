package de.danoeh.antennapod.appfunctions

import android.content.Context
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionNotSupportedException
import de.danoeh.antennapod.model.feed.Feed
import de.danoeh.antennapod.model.feed.FeedItem
import de.danoeh.antennapod.model.feed.FeedItemFilter
import de.danoeh.antennapod.model.feed.FeedMedia
import de.danoeh.antennapod.net.download.serviceinterface.AutoDownloadManager
import de.danoeh.antennapod.net.download.serviceinterface.AutoDownloadManagerStub
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterface
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterfaceStub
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
import java.util.Date

@RunWith(RobolectricTestRunner::class)
class QueueFunctionsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        UserPreferences.init(context)
        PlaybackPreferences.init(context)
        PodDBAdapter.init(context)
        PodDBAdapter.deleteDatabase()
        SynchronizationQueue.setInstance(SynchronizationQueueStub())
        DownloadServiceInterface.setImpl(DownloadServiceInterfaceStub())
        AutoDownloadManager.setInstance(AutoDownloadManagerStub())
        UserPreferences.setQueueKeepSorted(false)

        val radiolab = Feed("http://example.com/radiolab", null, "Radiolab")
        radiolab.items = ArrayList()
        addItem(radiolab, "radiolab-1", "Space Special", 1)
        addItem(radiolab, "radiolab-2", "Ocean Stories", 2)
        FeedDatabaseWriter.updateFeed(context, radiolab, false)

        val lage = Feed("http://example.com/lage", null, "Die Lage der Nation")
        lage.items = ArrayList()
        addItem(lage, "lage-1", "Folge 1", 1)
        addItem(lage, "lage-2", "Folge 2", 2)
        FeedDatabaseWriter.updateFeed(context, lage, false)

        DBWriter.addQueueItem(context, episode("Space Special"), episode("Folge 1")).get()
    }

    @After
    fun tearDown() {
        PodDBAdapter.tearDownTests()
    }

    @Test
    fun testGetQueue() {
        PlaybackPreferences.writeMediaPlaying(episode("Folge 1").media)
        val queue = QueueFunctions.getQueue(null)
        assertEquals(2, queue.totalCount)
        assertEquals(listOf("Space Special", "Folge 1"), queue.items.map { it.title })
        assertEquals(listOf(1, 2), queue.items.map { it.position })
        assertEquals("Radiolab", queue.items[0].podcastTitle)
        assertEquals(listOf(false, true), queue.items.map { it.currentlyPlaying })
        assertEquals(1, QueueFunctions.getQueue(1).items.size)
    }

    @Test
    fun testAddToQueueEnd() {
        val result = QueueFunctions.addToQueue(context, "radiolab", null, null, null, null)
        assertEquals("Ocean Stories", result.episode.title)
        assertEquals(3, result.episode.position)
        assertFalse(result.wasAlreadyQueued)
        assertEquals(listOf("Space Special", "Folge 1", "Ocean Stories"), queueTitles())
    }

    @Test
    fun testAddToQueueFront() {
        val result = QueueFunctions.addToQueue(context, "Lage der Nation", null, null, null, "front")
        assertEquals("Folge 2", result.episode.title)
        assertEquals(1, result.episode.position)
        assertEquals(listOf("Folge 2", "Space Special", "Folge 1"), queueTitles())
    }

    @Test
    fun testAddToQueueNext() {
        PlaybackPreferences.writeMediaPlaying(episode("Space Special").media)
        val result = QueueFunctions.addToQueue(context, "Lage", "latest", null, null, "next")
        assertEquals(2, result.episode.position)
        assertEquals(listOf("Space Special", "Folge 2", "Folge 1"), queueTitles())
    }

    @Test
    fun testAddToQueueByTitleAndId() {
        QueueFunctions.addToQueue(context, "Radiolab", null, "ocean", null, "2")
        assertEquals(listOf("Space Special", "Ocean Stories", "Folge 1"), queueTitles())
        val id = episode("Folge 2").id
        val result = QueueFunctions.addToQueue(context, null, null, null, id, null)
        assertEquals(4, result.episode.position)
    }

    @Test
    fun testAddToQueueAlreadyQueuedMoves() {
        val result = QueueFunctions.addToQueue(context, "Radiolab", null, "Space", null, "end")
        assertTrue(result.wasAlreadyQueued)
        assertEquals(2, result.episode.position)
        assertEquals(2, result.queueSize)
        assertEquals(listOf("Folge 1", "Space Special"), queueTitles())
    }

    @Test(expected = AppFunctionElementNotFoundException::class)
    fun testAddToQueueUnknownPodcast() {
        QueueFunctions.addToQueue(context, "Unrelated", null, null, null, null)
    }

    @Test
    fun testMoveQueueItem() {
        QueueFunctions.addToQueue(context, "Radiolab", null, "Ocean", null, null)
        val moved = QueueFunctions.moveQueueItem(null, "ocean stories", null, "1")
        assertEquals(1, moved.position)
        assertEquals(listOf("Ocean Stories", "Space Special", "Folge 1"), queueTitles())
        QueueFunctions.moveQueueItem("Lage der Nation", null, null, "front")
        assertEquals(listOf("Folge 1", "Ocean Stories", "Space Special"), queueTitles())
        QueueFunctions.moveQueueItem(null, null, episode("Folge 1").id, "end")
        assertEquals(listOf("Ocean Stories", "Space Special", "Folge 1"), queueTitles())
    }

    @Test(expected = AppFunctionElementNotFoundException::class)
    fun testMoveQueueItemNotQueued() {
        QueueFunctions.moveQueueItem("Radiolab", "Ocean", null, "1")
    }

    @Test(expected = AppFunctionNotSupportedException::class)
    fun testMoveQueueItemKeepSorted() {
        UserPreferences.setQueueKeepSorted(true)
        QueueFunctions.moveQueueItem("Radiolab", null, null, "end")
    }

    @Test
    fun testRemoveFromQueue() {
        val removed = QueueFunctions.removeFromQueue(context, "Lage der Nation", null, null)
        assertEquals("Folge 1", removed.title)
        assertEquals(2, removed.position)
        assertEquals(listOf("Space Special"), queueTitles())
    }

    @Test
    fun testClearQueue() {
        assertEquals(2, QueueFunctions.clearQueue())
        assertTrue(DBReader.getQueue().isEmpty())
    }

    private fun queueTitles(): List<String> = DBReader.getQueue().map { it.title }

    private fun episode(title: String): FeedItem =
        DBReader.searchFeedItems(0, title, FeedItemFilter.unfiltered()).first { it.title == title }

    private fun addItem(feed: Feed, identifier: String, title: String, pubDate: Long) {
        val item = FeedItem()
        item.itemIdentifier = identifier
        item.title = title
        item.pubDate = Date(pubDate * 1000)
        val media = FeedMedia(item, "http://example.com/$identifier.mp3", 2, "audio/mpeg")
        item.setMedia(media)
        item.feed = feed
        feed.items.add(item)
    }
}
