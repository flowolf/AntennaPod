package de.danoeh.antennapod.playback.service.internal;

import android.content.Context;
import android.os.Bundle;
import android.provider.MediaStore;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueue;
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueueStub;
import de.danoeh.antennapod.storage.database.FeedDatabaseWriter;
import de.danoeh.antennapod.storage.database.PodDBAdapter;
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
public class VoiceSearchResolverTest {
    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        UserPreferences.init(context);
        PlaybackPreferences.init(context);
        PodDBAdapter.init(context);
        PodDBAdapter.deleteDatabase();
        SynchronizationQueue.setInstance(new SynchronizationQueueStub());

        Feed radiolab = new Feed("http://example.com/radiolab", null, "Radiolab");
        radiolab.setItems(new ArrayList<>());
        addItem(radiolab, "radiolab-1", "Oldest played", 1, true, 0);
        addItem(radiolab, "radiolab-2", "In progress", 2, false, 1000);
        addItem(radiolab, "radiolab-3", "Unplayed", 3, false, 0);
        addItem(radiolab, "radiolab-4", "Space Special", 4, false, 0);
        FeedDatabaseWriter.updateFeed(context, radiolab, false);

        Feed lage = new Feed("http://example.com/lage", null, "Die Lage der Nation");
        lage.setItems(new ArrayList<>());
        addItem(lage, "lage-1", "Folge 1", 1, true, 0);
        addItem(lage, "lage-2", "Folge 2", 2, false, 0);
        addItem(lage, "lage-3", "Folge 3", 3, true, 0);
        FeedDatabaseWriter.updateFeed(context, lage, false);
    }

    @After
    public void tearDown() {
        PodDBAdapter.tearDownTests();
    }

    @Test
    public void testLatest() {
        assertResolved("Space Special", "play the latest episode of Radiolab");
        assertResolved("Folge 3", "Spiele die neueste Folge von Lage der Nation");
    }

    @Test
    public void testNextUnplayed() {
        assertResolved("In progress", "play the next unplayed episode of radiolab");
        assertResolved("Folge 2", "nächste Folge von Lage der Nation");
    }

    @Test
    public void testResume() {
        assertResolved("In progress", "resume Radiolab");
        assertResolved("Folge 2", "Lage der Nation fortsetzen");
    }

    @Test
    public void testPlayPodcast() {
        assertResolved("In progress", "play the podcast Radiolab on AntennaPod");
        assertResolved("Folge 2", "Lage der Nation");
    }

    @Test
    public void testEpisodeOfPodcast() {
        assertResolved("Space Special", "play episode Space of Radiolab");
        assertResolved("Folge 1", "Folge 1 von Lage der Nation");
    }

    @Test
    public void testExtras() {
        Bundle extras = new Bundle();
        extras.putString(MediaStore.EXTRA_MEDIA_ARTIST, "Radiolab");
        extras.putString(MediaStore.EXTRA_MEDIA_TITLE, "Space");
        assertEquals("Space Special", VoiceSearchResolver.resolve("something", extras).getItem().getTitle());
    }

    @Test
    public void testFallbackToSearch() {
        assertResolved("Oldest played", "Oldest played");
        assertResolved("Space Special", "latest episode of Space Special");
    }

    @Test
    public void testNoMatch() {
        assertNull(VoiceSearchResolver.resolve("Unrelated", null));
        assertNull(VoiceSearchResolver.resolve("latest episode of Unrelated", null));
    }

    private void assertResolved(String expectedTitle, String query) {
        FeedMedia media = VoiceSearchResolver.resolve(query, null);
        assertEquals(expectedTitle, media.getItem().getTitle());
    }

    private static void addItem(Feed feed, String identifier, String title, long pubDate,
                                boolean played, int position) {
        FeedItem item = new FeedItem();
        item.setItemIdentifier(identifier);
        item.setTitle(title);
        item.setPubDate(new Date(pubDate * 1000));
        item.setPlayed(played);
        FeedMedia media = new FeedMedia(item, "http://example.com/" + identifier + ".mp3", 2, "audio/mpeg");
        media.setPosition(position);
        item.setMedia(media);
        item.setFeed(feed);
        feed.getItems().add(item);
    }
}
