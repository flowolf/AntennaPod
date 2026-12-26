package de.danoeh.antennapod.playback.service.internal;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class VoiceSearchQueryTest {

    @Test
    public void testLatest() {
        assertQuery("play the latest episode of Radiolab", VoiceSearchQuery.Type.LATEST, "Radiolab", null);
        assertQuery("newest episode from Radiolab", VoiceSearchQuery.Type.LATEST, "Radiolab", null);
        assertQuery("most recent episode of Radiolab", VoiceSearchQuery.Type.LATEST, "Radiolab", null);
        assertQuery("Play the last episode of the podcast Radiolab on AntennaPod",
                VoiceSearchQuery.Type.LATEST, "Radiolab", null);
        assertQuery("new episode of Radiolab", VoiceSearchQuery.Type.LATEST, "Radiolab", null);
        assertQuery("Radiolab's latest episode", VoiceSearchQuery.Type.LATEST, "Radiolab", null);
        assertQuery("Radiolab latest episode", VoiceSearchQuery.Type.LATEST, "Radiolab", null);
    }

    @Test
    public void testLatestGerman() {
        assertQuery("Spiele die neueste Folge von Lage der Nation", VoiceSearchQuery.Type.LATEST,
                "Lage der Nation", null);
        assertQuery("spiel die aktuellste Episode von Lage der Nation auf AntennaPod ab",
                VoiceSearchQuery.Type.LATEST, "Lage der Nation", null);
        assertQuery("die letzte Folge vom Podcast Lage der Nation abspielen", VoiceSearchQuery.Type.LATEST,
                "Lage der Nation", null);
    }

    @Test
    public void testNextUnplayed() {
        assertQuery("play the next unplayed episode of Radiolab", VoiceSearchQuery.Type.NEXT_UNPLAYED,
                "Radiolab", null);
        assertQuery("next episode from Radiolab", VoiceSearchQuery.Type.NEXT_UNPLAYED, "Radiolab", null);
        assertQuery("oldest unplayed episode of Radiolab", VoiceSearchQuery.Type.NEXT_UNPLAYED, "Radiolab", null);
        assertQuery("first unplayed episode of Radiolab", VoiceSearchQuery.Type.NEXT_UNPLAYED, "Radiolab", null);
    }

    @Test
    public void testNextUnplayedGerman() {
        assertQuery("Spiele die nächste ungehörte Folge von Lage der Nation", VoiceSearchQuery.Type.NEXT_UNPLAYED,
                "Lage der Nation", null);
        assertQuery("nächste Folge von Lage der Nation", VoiceSearchQuery.Type.NEXT_UNPLAYED,
                "Lage der Nation", null);
        assertQuery("die älteste ungespielte Episode von Lage der Nation", VoiceSearchQuery.Type.NEXT_UNPLAYED,
                "Lage der Nation", null);
    }

    @Test
    public void testResume() {
        assertQuery("resume Radiolab", VoiceSearchQuery.Type.RESUME, "Radiolab", null);
        assertQuery("continue the podcast Radiolab in AntennaPod", VoiceSearchQuery.Type.RESUME, "Radiolab", null);
        assertQuery("continue listening to Radiolab", VoiceSearchQuery.Type.RESUME, "Radiolab", null);
    }

    @Test
    public void testResumeGerman() {
        assertQuery("Lage der Nation fortsetzen", VoiceSearchQuery.Type.RESUME, "Lage der Nation", null);
        assertQuery("Setze Lage der Nation fort", VoiceSearchQuery.Type.RESUME, "Lage der Nation", null);
    }

    @Test
    public void testEpisode() {
        assertQuery("play episode Space of Radiolab", VoiceSearchQuery.Type.EPISODE, "Radiolab", "Space");
        assertQuery("episode 42 from the podcast Radiolab", VoiceSearchQuery.Type.EPISODE, "Radiolab", "42");
    }

    @Test
    public void testEpisodeGerman() {
        assertQuery("Spiele Folge Bundestag von Lage der Nation", VoiceSearchQuery.Type.EPISODE,
                "Lage der Nation", "Bundestag");
        assertQuery("Episode 300 von Lage der Nation", VoiceSearchQuery.Type.EPISODE, "Lage der Nation", "300");
    }

    @Test
    public void testUnspecified() {
        assertQuery("Radiolab", VoiceSearchQuery.Type.UNSPECIFIED, "Radiolab", null);
        assertQuery("play the podcast Radiolab on AntennaPod", VoiceSearchQuery.Type.UNSPECIFIED, "Radiolab", null);
        assertQuery("listen to Radiolab podcast", VoiceSearchQuery.Type.UNSPECIFIED, "Radiolab", null);
        assertQuery("Spiele Lage der Nation auf AntennaPod", VoiceSearchQuery.Type.UNSPECIFIED,
                "Lage der Nation", null);
        assertQuery("Lage der Nation abspielen", VoiceSearchQuery.Type.UNSPECIFIED, "Lage der Nation", null);
        assertQuery("", VoiceSearchQuery.Type.UNSPECIFIED, null, null);
    }

    private static void assertQuery(String query, VoiceSearchQuery.Type type, String podcastName,
                                    String episodeTitle) {
        VoiceSearchQuery parsed = VoiceSearchQuery.parse(query);
        assertEquals(type, parsed.getType());
        assertEquals(podcastName, parsed.getPodcastName());
        assertEquals(episodeTitle, parsed.getEpisodeTitle());
    }
}
