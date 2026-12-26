package de.danoeh.antennapod.appfunctions

import android.content.Context
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import de.danoeh.antennapod.model.download.DownloadStatus
import de.danoeh.antennapod.model.feed.Feed
import de.danoeh.antennapod.model.feed.FeedItem
import de.danoeh.antennapod.model.feed.FeedMedia
import de.danoeh.antennapod.net.common.NetworkUtils
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterface
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterfaceStub
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueue
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueueStub
import de.danoeh.antennapod.storage.database.DBReader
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
class DownloadFunctionsTest {
    private lateinit var context: Context
    private lateinit var downloadService: RecordingDownloadService
    private var activeDownloads: Map<String, DownloadStatus> = emptyMap()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        UserPreferences.init(context)
        UserPreferences.setAllowMobileEpisodeDownload(true)
        PlaybackPreferences.init(context)
        NetworkUtils.init(context)
        PodDBAdapter.init(context)
        PodDBAdapter.deleteDatabase()
        SynchronizationQueue.setInstance(SynchronizationQueueStub())
        downloadService = RecordingDownloadService()
        DownloadServiceInterface.setImpl(downloadService)
        DownloadFunctions.activeDownloadsProvider = { activeDownloads }

        val radiolab = Feed("http://example.com/radiolab", null, "Radiolab")
        radiolab.items = ArrayList()
        addItem(radiolab, "radiolab-1", "Oldest played", 1, true, false)
        addItem(radiolab, "radiolab-2", "Unplayed downloaded", 2, false, true)
        addItem(radiolab, "radiolab-3", "Unplayed", 3, false, false)
        addItem(radiolab, "radiolab-4", "Space Special", 4, false, false)
        FeedDatabaseWriter.updateFeed(context, radiolab, false)
    }

    @After
    fun tearDown() {
        PodDBAdapter.tearDownTests()
    }

    @Test
    fun testDownloadLatest() {
        val results = DownloadFunctions.downloadEpisodes(context, "radiolab", null, null, null, null)
        assertEquals(listOf("Space Special"), results.map { it.episodeTitle })
        assertEquals(DownloadFunctions.STATUS_STARTED, results[0].status)
        assertEquals("Radiolab", results[0].podcastTitle)
        assertEquals(listOf("Space Special"), downloadService.downloaded)
    }

    @Test
    fun testDownloadLatestMultipleSkipsDownloaded() {
        val results = DownloadFunctions.downloadEpisodes(context, "Radiolab", "latest", 3, null, null)
        assertEquals(listOf("Space Special", "Unplayed", "Unplayed downloaded"), results.map { it.episodeTitle })
        assertEquals(DownloadFunctions.STATUS_ALREADY_DOWNLOADED, results[2].status)
        assertEquals(listOf("Space Special", "Unplayed"), downloadService.downloaded)
    }

    @Test
    fun testDownloadNextUnplayed() {
        val results = DownloadFunctions.downloadEpisodes(context, "Radiolab", "next unplayed", 2, null, null)
        assertEquals(listOf("Unplayed downloaded", "Unplayed"), results.map { it.episodeTitle })
        assertEquals(listOf("Unplayed"), downloadService.downloaded)
    }

    @Test
    fun testDownloadByTitle() {
        val results = DownloadFunctions.downloadEpisodes(context, "Radiolab", null, null, "space", null)
        assertEquals(listOf("Space Special"), results.map { it.episodeTitle })
        val byId = DownloadFunctions.downloadEpisodes(context, null, null, null, null, results[0].episodeId)
        assertEquals(DownloadFunctions.STATUS_STARTED, byId[0].status)
        assertEquals(listOf("Space Special", "Space Special"), downloadService.downloaded)
    }

    @Test
    fun testDownloadSkipsRunningDownload() {
        activeDownloads = mapOf(url("radiolab-4") to DownloadStatus(DownloadStatus.STATE_RUNNING, 40))
        val results = DownloadFunctions.downloadEpisodes(context, "Radiolab", null, null, null, null)
        assertEquals(DownloadFunctions.STATUS_ALREADY_DOWNLOADING, results[0].status)
        assertTrue(downloadService.downloaded.isEmpty())
    }

    @Test(expected = AppFunctionElementNotFoundException::class)
    fun testDownloadUnknownPodcast() {
        DownloadFunctions.downloadEpisodes(context, "Unrelated", null, null, null, null)
    }

    @Test(expected = AppFunctionInvalidArgumentException::class)
    fun testDownloadUnknownSelector() {
        DownloadFunctions.downloadEpisodes(context, "Radiolab", "random", null, null, null)
    }

    @Test
    fun testGetDownloadStatus() {
        activeDownloads = mapOf(
            url("radiolab-4") to DownloadStatus(DownloadStatus.STATE_RUNNING, 40),
            url("radiolab-3") to DownloadStatus(DownloadStatus.STATE_QUEUED, 0),
        )
        val status = DownloadFunctions.getDownloadStatus(context)
        assertEquals(1, status.downloadedEpisodeCount)
        val space = status.activeDownloads.single { it.episodeTitle == "Space Special" }
        assertEquals("downloading", space.state)
        assertEquals(40, space.progressPercent)
        assertEquals("queued", status.activeDownloads.single { it.episodeTitle == "Unplayed" }.state)
    }

    @Test
    fun testCancelDownloads() {
        activeDownloads = mapOf(
            url("radiolab-4") to DownloadStatus(DownloadStatus.STATE_RUNNING, 40),
            url("radiolab-3") to DownloadStatus(DownloadStatus.STATE_QUEUED, 0),
        )
        val results = DownloadFunctions.cancelDownloads(context, "Radiolab", "space", null, null)
        assertEquals(listOf("Space Special"), results.map { it.episodeTitle })
        assertEquals(listOf("Space Special"), downloadService.cancelled)

        val all = DownloadFunctions.cancelDownloads(context, null, null, null, true)
        assertEquals(2, all.size)
        assertTrue(downloadService.cancelledAll)
    }

    @Test(expected = AppFunctionElementNotFoundException::class)
    fun testCancelDownloadsNothingActive() {
        DownloadFunctions.cancelDownloads(context, "Radiolab", null, null, null)
    }

    @Test
    fun testDeleteDownloadedEpisode() {
        val notDownloaded = DownloadFunctions.deleteDownloadedEpisode(context, "Radiolab", "space", null)
        assertEquals(DownloadFunctions.STATUS_NOT_DOWNLOADED, notDownloaded.status)

        val deleted = DownloadFunctions.deleteDownloadedEpisode(context, "Radiolab", "unplayed", null)
        assertEquals("Unplayed downloaded", deleted.episodeTitle)
        assertEquals(DownloadFunctions.STATUS_DELETED, deleted.status)
        assertFalse(DBReader.getFeedItem(deleted.episodeId)!!.media!!.isDownloaded)
    }

    private fun url(identifier: String) = "http://example.com/$identifier.mp3"

    private fun addItem(feed: Feed, identifier: String, title: String, pubDate: Long, played: Boolean,
                        downloaded: Boolean) {
        val item = FeedItem()
        item.itemIdentifier = identifier
        item.title = title
        item.pubDate = Date(pubDate * 1000)
        item.setPlayed(played)
        val media = FeedMedia(item, url(identifier), 2, "audio/mpeg")
        if (downloaded) {
            media.setLocalFileUrl("/nonexistent/$identifier.mp3")
            media.setDownloaded(true, 1000)
        }
        item.setMedia(media)
        item.feed = feed
        feed.items.add(item)
    }

    private class RecordingDownloadService : DownloadServiceInterfaceStub() {
        val downloaded = ArrayList<String>()
        val cancelled = ArrayList<String>()
        var cancelledAll = false

        override fun downloadNow(context: Context, item: FeedItem, ignoreConstraints: Boolean) {
            assertFalse(ignoreConstraints)
            downloaded.add(item.title)
        }

        override fun cancel(context: Context, media: FeedMedia) {
            cancelled.add(media.episodeTitle)
        }

        override fun cancelAll(context: Context) {
            cancelledAll = true
        }
    }
}
