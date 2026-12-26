package de.danoeh.antennapod.appfunctions

import android.content.Context
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import de.danoeh.antennapod.model.feed.Feed
import de.danoeh.antennapod.model.feed.FeedItem
import de.danoeh.antennapod.model.feed.FeedItemFilter
import de.danoeh.antennapod.model.feed.FeedMedia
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
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Date

@RunWith(RobolectricTestRunner::class)
class PlaybackFunctionsTest {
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

        val austria = Feed("http://example.com/austria", null, "Inside Austria")
        austria.items = ArrayList()
        addItem(austria, "austria-1", "Die Affäre", 1, false, 0)
        addItem(austria, "austria-2", "Der Kanzler", 2, false, 0)
        FeedDatabaseWriter.updateFeed(context, austria, false)
    }

    @After
    fun tearDown() {
        PodDBAdapter.tearDownTests()
    }

    @Test
    fun testParseEpisodeSelection() {
        assertEquals(EpisodeSelector.LATEST, PlaybackFunctions.parseEpisodeSelection(null, null))
        assertEquals(EpisodeSelector.LATEST, PlaybackFunctions.parseEpisodeSelection("", null))
        assertEquals(EpisodeSelector.BY_TITLE, PlaybackFunctions.parseEpisodeSelection(null, "Space"))
        assertEquals(EpisodeSelector.LATEST, PlaybackFunctions.parseEpisodeSelection("Latest", null))
        assertEquals(EpisodeSelector.NEXT_UNPLAYED, PlaybackFunctions.parseEpisodeSelection("next unplayed", null))
        assertEquals(EpisodeSelector.NEXT_UNPLAYED, PlaybackFunctions.parseEpisodeSelection("NEXT_UNPLAYED", null))
        assertEquals(EpisodeSelector.RESUME, PlaybackFunctions.parseEpisodeSelection("resume", null))
        assertEquals(EpisodeSelector.BY_TITLE, PlaybackFunctions.parseEpisodeSelection("by-title", "Space"))
        assertThrows(AppFunctionInvalidArgumentException::class.java) {
            PlaybackFunctions.parseEpisodeSelection("random", null)
        }
        assertThrows(AppFunctionInvalidArgumentException::class.java) {
            PlaybackFunctions.parseEpisodeSelection("by_title", null)
        }
    }

    @Test
    fun testResolveEpisodeByPodcast() {
        assertEquals("Space Special", resolve("radiolab", null, null, null))
        assertEquals("Der Kanzler", resolve("inside austria", "latest", null, null))
        assertEquals("In progress", resolve("Radiolab", "next_unplayed", null, null))
        assertEquals("In progress", resolve("Radiolab", "resume", null, null))
        assertEquals("Space Special", resolve("Radiolab", null, "space", null))
        assertEquals("Die Affäre", resolve("Inside Austria", "by_title", "Affäre", null))
    }

    @Test
    fun testResolveEpisodeById() {
        val id = DBReader.searchFeedItems(0, "Kanzler", FeedItemFilter.unfiltered()).first().id
        assertEquals("Der Kanzler", resolve("Radiolab", "latest", null, id))
        assertEquals("Der Kanzler", resolve(null, null, null, id))
        assertThrows(AppFunctionElementNotFoundException::class.java) { resolve(null, null, null, 12345) }
    }

    @Test
    fun testResolveEpisodeWithoutPodcast() {
        assertEquals("Space Special", resolve(null, null, "Space Special", null))
        assertEquals("Space Special", resolve("", null, "Space Special", 0))
        assertThrows(AppFunctionInvalidArgumentException::class.java) { resolve(null, null, null, null) }
        assertThrows(AppFunctionElementNotFoundException::class.java) { resolve(null, null, "Unrelated", null) }
    }

    @Test
    fun testResolveEpisodeNoMatch() {
        assertThrows(AppFunctionElementNotFoundException::class.java) { resolve("Unrelated", null, null, null) }
        assertThrows(AppFunctionElementNotFoundException::class.java) { resolve("Radiolab", null, "Unrelated", null) }
    }

    @Test
    fun testResolveResumeMedia() {
        assertThrows(AppFunctionElementNotFoundException::class.java) { PlaybackFunctions.resolveResumeMedia() }
        val media = DBReader.searchFeedItems(0, "Kanzler", FeedItemFilter.unfiltered()).first().media!!
        PlaybackPreferences.writeMediaPlaying(media)
        assertEquals("Der Kanzler", PlaybackFunctions.resolveResumeMedia().item?.title)
    }

    @Test
    fun testValidatePlaybackSpeed() {
        assertEquals(1.5f, PlaybackFunctions.validatePlaybackSpeed(1.5f))
        assertThrows(AppFunctionInvalidArgumentException::class.java) { PlaybackFunctions.validatePlaybackSpeed(0f) }
        assertThrows(AppFunctionInvalidArgumentException::class.java) { PlaybackFunctions.validatePlaybackSpeed(10f) }
        assertThrows(AppFunctionInvalidArgumentException::class.java) {
            PlaybackFunctions.validatePlaybackSpeed(Float.NaN)
        }
    }

    @Test
    fun testToNowPlayingInfo() {
        val media = DBReader.searchFeedItems(0, "Kanzler", FeedItemFilter.unfiltered()).first().media!!
        val info = PlaybackFunctions.toNowPlayingInfo(media, 61_500, 3_600_000, true, 1.25f)
        assertEquals(media.item!!.id, info.episodeId)
        assertEquals("Der Kanzler", info.episodeTitle)
        assertEquals("Inside Austria", info.podcastTitle)
        assertEquals(media.item!!.feedId, info.podcastId)
        assertEquals(61, info.positionSeconds)
        assertEquals(3600, info.durationSeconds)
        assertTrue(info.isPlaying)
        assertEquals(1.25f, info.playbackSpeed)

        val paused = PlaybackFunctions.toNowPlayingInfo(media, -1, -1, false, 1.0f)
        assertEquals(0, paused.positionSeconds)
        assertEquals(0, paused.durationSeconds)
        assertFalse(paused.isPlaying)
    }

    private fun resolve(podcastName: String?, selection: String?, title: String?, id: Long?): String? =
        PlaybackFunctions.resolveEpisode(podcastName, selection, title, id).item?.title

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
