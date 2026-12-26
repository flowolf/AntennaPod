package de.danoeh.antennapod.playback.service.internal;

import androidx.annotation.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class VoiceSearchQuery {
    public enum Type { LATEST, NEXT_UNPLAYED, RESUME, EPISODE, UNSPECIFIED }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String EPISODE_WORD = "(?:episode|folge)";
    private static final String OF_WORD = "(?:of|from|von|vom|aus)";

    private static final Pattern PREFIX_PLAY = Pattern.compile(
            "^(?:please\\s+|bitte\\s+)?(?:play|listen\\s+to|spiele?|höre?)\\s+", FLAGS);
    private static final Pattern SUFFIX_APP = Pattern.compile(
            "\\s+(?:on|in|from|with|using|auf|mit|über)\\s+antenna\\s*pod$", FLAGS);
    private static final Pattern SUFFIX_PLAY = Pattern.compile("\\s+(?:abspielen|spielen)$", FLAGS);
    private static final Pattern SUFFIX_AB = Pattern.compile("\\s+ab$", FLAGS);
    private static final Pattern PREFIX_PODCAST = Pattern.compile("^(?:(?:the|den|dem)\\s+)?podcast\\s+", FLAGS);
    private static final Pattern SUFFIX_PODCAST = Pattern.compile("(?:'s)?\\s+podcast$", FLAGS);
    private static final Pattern SUFFIX_POSSESSIVE = Pattern.compile("'s$", FLAGS);

    private static final Pattern[] LATEST = {
        Pattern.compile("^(?:the\\s+)?(?:latest|newest|most\\s+recent|last|new|recent)\\s+(?:episode|show)\\s+"
                + OF_WORD + "\\s+(.+)$", FLAGS),
        Pattern.compile("^(?:die\\s+|der\\s+)?(?:neueste|neuste|aktuellste|letzte|neue)n?\\s+" + EPISODE_WORD
                + "\\s+" + OF_WORD + "\\s+(.+)$", FLAGS),
        Pattern.compile("^(.+?)\\s+(?:latest|newest|most\\s+recent|new|neueste|neuste|aktuellste)\\s+"
                + EPISODE_WORD + "$", FLAGS),
    };
    private static final Pattern[] NEXT_UNPLAYED = {
        Pattern.compile("^(?:the\\s+)?(?:next(?:\\s+(?:unplayed|unheard))?|(?:oldest|first)\\s+(?:unplayed|unheard))"
                + "\\s+episode\\s+" + OF_WORD + "\\s+(.+)$", FLAGS),
        Pattern.compile("^(?:die\\s+|der\\s+)?(?:(?:nächste|naechste)n?(?:\\s+(?:ungehörte|ungespielte)n?)?"
                + "|(?:älteste|aelteste|erste)n?\\s+(?:ungehörte|ungespielte)n?)\\s+" + EPISODE_WORD
                + "\\s+" + OF_WORD + "\\s+(.+)$", FLAGS),
    };
    private static final Pattern[] RESUME = {
        Pattern.compile("^(?:resume|continue)\\s+(?:playing\\s+|listening\\s+to\\s+)?(.+)$", FLAGS),
        Pattern.compile("^(.+?)\\s+(?:fortsetzen|weiterhören|weiter\\s+hören|weiter\\s+abspielen)$", FLAGS),
        Pattern.compile("^setze\\s+(.+?)\\s+fort$", FLAGS),
    };
    private static final Pattern[] EPISODE = {
        Pattern.compile("^(?:the\\s+|die\\s+)?" + EPISODE_WORD + "\\s+(.+?)\\s+" + OF_WORD + "\\s+(.+)$", FLAGS),
    };

    private final Type type;
    private final String podcastName;
    private final String episodeTitle;

    private VoiceSearchQuery(Type type, @Nullable String podcastName, @Nullable String episodeTitle) {
        this.type = type;
        this.podcastName = podcastName;
        this.episodeTitle = episodeTitle;
    }

    public Type getType() {
        return type;
    }

    @Nullable
    public String getPodcastName() {
        return podcastName;
    }

    @Nullable
    public String getEpisodeTitle() {
        return episodeTitle;
    }

    public static VoiceSearchQuery parse(@Nullable String query) {
        String text = query == null ? "" : query.replaceAll("\\s+", " ").trim();
        text = text.replaceAll("[.!?]+$", "").trim();
        Matcher prefix = PREFIX_PLAY.matcher(text);
        boolean hasPlayPrefix = prefix.find();
        if (hasPlayPrefix) {
            text = text.substring(prefix.end());
        }
        String previous;
        do {
            previous = text;
            text = SUFFIX_APP.matcher(text).replaceAll("");
            if (hasPlayPrefix) {
                text = SUFFIX_AB.matcher(text).replaceAll("");
            } else {
                text = SUFFIX_PLAY.matcher(text).replaceAll("");
            }
        } while (!text.equals(previous));

        for (Pattern pattern : EPISODE) {
            Matcher matcher = pattern.matcher(text);
            if (matcher.matches()) {
                return new VoiceSearchQuery(Type.EPISODE, cleanName(matcher.group(2)), matcher.group(1).trim());
            }
        }
        VoiceSearchQuery result = match(LATEST, Type.LATEST, text);
        if (result == null) {
            result = match(NEXT_UNPLAYED, Type.NEXT_UNPLAYED, text);
        }
        if (result == null) {
            result = match(RESUME, Type.RESUME, text);
        }
        if (result == null) {
            result = new VoiceSearchQuery(Type.UNSPECIFIED, cleanName(text), null);
        }
        return result;
    }

    @Nullable
    private static VoiceSearchQuery match(Pattern[] patterns, Type type, String text) {
        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(text);
            if (matcher.matches()) {
                return new VoiceSearchQuery(type, cleanName(matcher.group(1)), null);
            }
        }
        return null;
    }

    @Nullable
    private static String cleanName(String name) {
        String result = PREFIX_PODCAST.matcher(name.trim()).replaceAll("");
        result = SUFFIX_PODCAST.matcher(result).replaceAll("");
        result = SUFFIX_POSSESSIVE.matcher(result).replaceAll("").trim();
        return result.isEmpty() ? null : result;
    }
}
