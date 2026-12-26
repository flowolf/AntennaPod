package de.danoeh.antennapod.playback.service.internal;

import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Log;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.model.feed.SortOrder;
import de.danoeh.antennapod.storage.database.DBReader;

import java.util.List;
import java.util.Locale;

public class VoiceSearchResolver {
    private static final String TAG = "VoiceSearchResolver";
    private static final int MIN_PARTIAL_MATCH_LENGTH = 3;

    private VoiceSearchResolver() {
    }

    @WorkerThread
    @Nullable
    public static FeedMedia resolve(String query, @Nullable Bundle extras) {
        VoiceSearchQuery parsed = VoiceSearchQuery.parse(query);
        Log.d(TAG, "resolve: query=\"" + query + "\", extras=" + extrasToString(extras)
                + ", type=" + parsed.getType() + ", podcast=" + parsed.getPodcastName()
                + ", episode=" + parsed.getEpisodeTitle());
        List<Feed> feeds = DBReader.getFeedList();
        Feed feed = findFeed(feeds, parsed.getPodcastName());
        if (feed != null) {
            FeedMedia media = selectEpisode(feed, parsed.getType(), parsed.getEpisodeTitle());
            if (media != null) {
                return media;
            }
        } else if (extras != null) {
            feed = findFeed(feeds, extras.getString(MediaStore.EXTRA_MEDIA_ALBUM));
            if (feed == null) {
                feed = findFeed(feeds, extras.getString(MediaStore.EXTRA_MEDIA_ARTIST));
            }
            if (feed != null) {
                FeedMedia media = null;
                if (parsed.getType() == VoiceSearchQuery.Type.UNSPECIFIED) {
                    String title = extras.getString(MediaStore.EXTRA_MEDIA_TITLE, parsed.getPodcastName());
                    media = selectEpisode(feed, VoiceSearchQuery.Type.EPISODE, title);
                }
                if (media == null) {
                    media = selectEpisode(feed, parsed.getType(), parsed.getEpisodeTitle());
                }
                if (media != null) {
                    return media;
                }
            }
        }

        FeedMedia media = searchAll(query);
        if (media == null && parsed.getEpisodeTitle() != null) {
            media = searchAll(parsed.getEpisodeTitle());
        }
        if (media == null && parsed.getPodcastName() != null && !parsed.getPodcastName().equals(query)) {
            media = searchAll(parsed.getPodcastName());
        }
        return media;
    }

    @Nullable
    public static FeedMedia selectEpisode(Feed feed, VoiceSearchQuery.Type type, @Nullable String episodeTitle) {
        switch (type) {
            case LATEST:
                return first(feed, new FeedItemFilter(FeedItemFilter.HAS_MEDIA), SortOrder.DATE_NEW_OLD);
            case NEXT_UNPLAYED:
                return first(feed, new FeedItemFilter(FeedItemFilter.UNPLAYED, FeedItemFilter.HAS_MEDIA),
                        SortOrder.DATE_OLD_NEW);
            case EPISODE:
                if (episodeTitle == null) {
                    return null;
                }
                return firstWithMedia(DBReader.searchFeedItems(feed.getId(), episodeTitle,
                        new FeedItemFilter(FeedItemFilter.HAS_MEDIA)));
            default:
                FeedMedia media = first(feed, new FeedItemFilter(FeedItemFilter.PAUSED, FeedItemFilter.HAS_MEDIA),
                        SortOrder.DATE_NEW_OLD);
                if (media == null) {
                    media = first(feed, new FeedItemFilter(FeedItemFilter.UNPLAYED, FeedItemFilter.HAS_MEDIA),
                            SortOrder.DATE_NEW_OLD);
                }
                if (media == null) {
                    media = first(feed, new FeedItemFilter(FeedItemFilter.HAS_MEDIA), SortOrder.DATE_NEW_OLD);
                }
                return media;
        }
    }

    @Nullable
    private static FeedMedia first(Feed feed, FeedItemFilter filter, SortOrder sortOrder) {
        return firstWithMedia(DBReader.getFeedItemList(feed, filter, sortOrder, 0, 1));
    }

    @Nullable
    private static FeedMedia searchAll(String query) {
        return firstWithMedia(DBReader.searchFeedItems(0, query, FeedItemFilter.unfiltered()));
    }

    @Nullable
    private static FeedMedia firstWithMedia(List<FeedItem> items) {
        for (FeedItem item : items) {
            if (item.getMedia() != null) {
                return item.getMedia();
            }
        }
        return null;
    }

    @Nullable
    public static Feed findFeed(List<Feed> feeds, @Nullable String podcastName) {
        String name = normalize(podcastName);
        if (name.isEmpty()) {
            return null;
        }
        Feed bestMatch = null;
        int bestMatchLength = 0;
        for (Feed feed : feeds) {
            if (feed.getState() != Feed.STATE_SUBSCRIBED) {
                continue;
            }
            for (String title : new String[] {feed.getTitle(), feed.getFeedTitle()}) {
                String normalizedTitle = normalize(title);
                if (normalizedTitle.isEmpty()) {
                    continue;
                }
                if (normalizedTitle.equals(name)) {
                    return feed;
                }
                if (name.length() >= MIN_PARTIAL_MATCH_LENGTH
                        && normalizedTitle.length() >= MIN_PARTIAL_MATCH_LENGTH
                        && normalizedTitle.length() > bestMatchLength
                        && (containsWords(normalizedTitle, name) || containsWords(name, normalizedTitle))) {
                    bestMatch = feed;
                    bestMatchLength = normalizedTitle.length();
                }
            }
        }
        return bestMatch;
    }

    private static boolean containsWords(String text, String words) {
        return (" " + text + " ").contains(" " + words + " ");
    }

    private static String normalize(@Nullable String text) {
        if (text == null) {
            return "";
        }
        String result = text.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
        return result.replaceFirst("^(?:the|der|die|das) ", "");
    }

    private static String extrasToString(@Nullable Bundle extras) {
        if (extras == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("{");
        for (String key : extras.keySet()) {
            sb.append(key).append('=').append(extras.get(key)).append(", ");
        }
        return sb.append('}').toString();
    }
}
