package ml.docilealligator.infinityforreddit.utils;

import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import ml.docilealligator.infinityforreddit.post.Post;

/**
 * Persists Reels-specific user preferences: blocked subreddits, local anonymous bookmarks,
 * and Gooning/Mixtape mode presets.
 */
public class ReelsPreferencesManager {

    public static final String PREF_REELS_BLOCKED_SUBREDDITS = "pref_reels_blocked_subreddits";
    public static final String PREF_REELS_LOCAL_BOOKMARKS = "pref_reels_local_bookmarks";

    public static final String PREF_GOONING_PACE = "pref_reels_gooning_pace";
    public static final String PREF_GOONING_USE_MIXTAPE = "pref_reels_gooning_use_mixtape";
    public static final String PREF_GOONING_MIXTAPE_CATEGORIES = "pref_reels_gooning_mixtape_cats";
    public static final String PREF_GOONING_PRIVACY_SHIELD = "pref_reels_gooning_privacy_shield";
    public static final String PREF_GOONING_HAPTICS = "pref_reels_gooning_haptics";
    public static final String PREF_GOONING_FORCE_UNMUTE = "pref_reels_gooning_force_unmute";
    public static final String PREF_GOONING_FLAVOR_CUMSHOTS = "pref_reels_gooning_flavor_cumshots";
    public static final String PREF_GOONING_FLAVOR_ANAL = "pref_reels_gooning_flavor_anal";
    public static final String PREF_GOONING_FLAVOR_LESBIAN = "pref_reels_gooning_flavor_lesbian";
    public static final String PREF_GOONING_FLAVOR_GROUP = "pref_reels_gooning_flavor_group";
    public static final String PREF_GOONING_FLAVOR_ROUGH = "pref_reels_gooning_flavor_rough";

    // ─── Blocked Subreddits ──────────────────────────────────────────────

    public static Set<String> getBlockedSubreddits(SharedPreferences prefs) {
        Set<String> blocked = new LinkedHashSet<>();
        try {
            String jsonStr = prefs.getString(PREF_REELS_BLOCKED_SUBREDDITS, "[]");
            JSONArray arr = new JSONArray(jsonStr != null ? jsonStr : "[]");
            for (int i = 0; i < arr.length(); i++) {
                String clean = NsfwCategoryManager.sanitizeSubreddit(arr.optString(i, ""));
                if (!clean.isEmpty()) {
                    blocked.add(clean.toLowerCase(Locale.US));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return blocked;
    }

    public static List<String> getBlockedSubredditsDisplayList(SharedPreferences prefs) {
        List<String> list = new ArrayList<>();
        try {
            String jsonStr = prefs.getString(PREF_REELS_BLOCKED_SUBREDDITS, "[]");
            JSONArray arr = new JSONArray(jsonStr != null ? jsonStr : "[]");
            for (int i = 0; i < arr.length(); i++) {
                String clean = NsfwCategoryManager.sanitizeSubreddit(arr.optString(i, ""));
                if (!clean.isEmpty() && !containsIgnoreCase(list, clean)) {
                    list.add(clean);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        Collections.sort(list, String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    public static boolean isSubredditBlocked(SharedPreferences prefs, @Nullable String subredditName) {
        if (subredditName == null || subredditName.isEmpty()) return false;
        String clean = NsfwCategoryManager.sanitizeSubreddit(subredditName).toLowerCase(Locale.US);
        return getBlockedSubreddits(prefs).contains(clean);
    }

    public static void blockSubreddit(SharedPreferences prefs, @Nullable String subredditName) {
        if (subredditName == null) return;
        String clean = NsfwCategoryManager.sanitizeSubreddit(subredditName);
        if (clean.isEmpty()) return;
        List<String> list = getBlockedSubredditsDisplayList(prefs);
        if (!containsIgnoreCase(list, clean)) {
            list.add(clean);
            saveBlockedSubreddits(prefs, list);
        }
    }

    public static void unblockSubreddit(SharedPreferences prefs, @Nullable String subredditName) {
        if (subredditName == null) return;
        String clean = NsfwCategoryManager.sanitizeSubreddit(subredditName);
        List<String> list = getBlockedSubredditsDisplayList(prefs);
        list.removeIf(item -> item.equalsIgnoreCase(clean));
        saveBlockedSubreddits(prefs, list);
    }

    public static void clearBlockedSubreddits(SharedPreferences prefs) {
        prefs.edit().putString(PREF_REELS_BLOCKED_SUBREDDITS, "[]").apply();
    }

    private static void saveBlockedSubreddits(SharedPreferences prefs, List<String> list) {
        JSONArray arr = new JSONArray();
        for (String sub : list) {
            arr.put(sub);
        }
        prefs.edit().putString(PREF_REELS_BLOCKED_SUBREDDITS, arr.toString()).apply();
    }

    private static boolean containsIgnoreCase(List<String> list, String target) {
        for (String s : list) {
            if (s.equalsIgnoreCase(target)) return true;
        }
        return false;
    }

    // ─── Mixtape Categories ──────────────────────────────────────────────

    public static Set<String> getMixtapeCategories(SharedPreferences prefs) {
        Set<String> result = new LinkedHashSet<>();
        try {
            String raw = prefs.getString(PREF_GOONING_MIXTAPE_CATEGORIES, "[]");
            JSONArray arr = new JSONArray(raw != null ? raw : "[]");
            for (int i = 0; i < arr.length(); i++) {
                String val = arr.optString(i, "").trim();
                if (!val.isEmpty()) result.add(val);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return result;
    }

    public static void saveMixtapeCategories(SharedPreferences prefs, Set<String> categories) {
        JSONArray arr = new JSONArray();
        for (String cat : categories) {
            arr.put(cat);
        }
        prefs.edit().putString(PREF_GOONING_MIXTAPE_CATEGORIES, arr.toString()).apply();
    }

    // ─── Local Bookmarks (Anonymous / Offline-friendly fallback) ─────────

    public static Set<String> getLocalBookmarkIds(SharedPreferences prefs) {
        Set<String> ids = new HashSet<>();
        try {
            String raw = prefs.getString(PREF_REELS_LOCAL_BOOKMARKS, "[]");
            JSONArray arr = new JSONArray(raw != null ? raw : "[]");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) {
                    String id = obj.optString("id", "");
                    if (!id.isEmpty()) ids.add(id);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return ids;
    }

    public static boolean isLocallyBookmarked(SharedPreferences prefs, @Nullable String postId) {
        if (postId == null || postId.isEmpty()) return false;
        return getLocalBookmarkIds(prefs).contains(postId);
    }

    public static void toggleLocalBookmark(SharedPreferences prefs, Post post, boolean save) {
        try {
            String raw = prefs.getString(PREF_REELS_LOCAL_BOOKMARKS, "[]");
            JSONArray arr = new JSONArray(raw != null ? raw : "[]");
            JSONArray updated = new JSONArray();

            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null && !post.getId().equals(obj.optString("id", ""))) {
                    updated.put(obj);
                }
            }

            if (save) {
                JSONObject item = new JSONObject();
                item.put("id", post.getId());
                item.put("fullName", post.getFullName());
                item.put("subredditName", post.getSubredditName());
                item.put("subredditNamePrefixed", post.getSubredditNamePrefixed());
                item.put("author", post.getAuthor());
                item.put("title", post.getTitle());
                item.put("permalink", post.getPermalink());
                item.put("postType", post.getPostType());
                item.put("score", post.getScore());
                item.put("nComments", post.getNComments());
                item.put("nsfw", post.isNSFW());
                item.put("videoUrl", post.getVideoUrl() != null ? post.getVideoUrl() : "");
                item.put("videoDownloadUrl", post.getVideoDownloadUrl() != null ? post.getVideoDownloadUrl() : "");
                item.put("mp4Variant", post.getMp4Variant() != null ? post.getMp4Variant() : "");
                item.put("url", post.getUrl() != null ? post.getUrl() : "");
                item.put("isRedgifs", post.isRedgifs());
                item.put("redgifsId", post.getRedgifsId() != null ? post.getRedgifsId() : "");
                item.put("isStreamable", post.isStreamable());
                item.put("streamableShortCode", post.getStreamableShortCode() != null ? post.getStreamableShortCode() : "");
                item.put("isImgur", post.isImgur());
                item.put("thumbnailUrl", post.getThumbnailUrl() != null ? post.getThumbnailUrl() : "");
                item.put("subredditIconUrl", post.getSubredditIconUrl() != null ? post.getSubredditIconUrl() : "");
                ArrayList<Post.Preview> previews = post.getPreviews();
                if (previews != null && !previews.isEmpty()) {
                    Post.Preview p0 = previews.get(0);
                    item.put("previewUrl", p0.getPreviewUrl());
                    item.put("previewWidth", p0.getPreviewWidth());
                    item.put("previewHeight", p0.getPreviewHeight());
                }
                item.put("savedAt", System.currentTimeMillis());
                updated.put(item);
            }

            prefs.edit().putString(PREF_REELS_LOCAL_BOOKMARKS, updated.toString()).apply();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static List<Post> getLocalBookmarkedPosts(SharedPreferences prefs) {
        List<Post> result = new ArrayList<>();
        try {
            String raw = prefs.getString(PREF_REELS_LOCAL_BOOKMARKS, "[]");
            JSONArray arr = new JSONArray(raw != null ? raw : "[]");
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String id = obj.optString("id", "");
                if (id.isEmpty()) continue;

                String fullName = obj.optString("fullName", "t3_" + id);
                String sub = obj.optString("subredditName", "videos");
                String subPrefixed = obj.optString("subredditNamePrefixed", "r/" + sub);
                String author = obj.optString("author", "unknown");
                String title = obj.optString("title", "");
                String rawPermalink = obj.optString("permalink", "");
                // Post constructor prepends APIUtils.API_BASE_URI if relative; strip if already full
                String relativePermalink = rawPermalink.startsWith(APIUtils.API_BASE_URI)
                        ? rawPermalink.substring(APIUtils.API_BASE_URI.length())
                        : rawPermalink;
                int postType = obj.optInt("postType", Post.VIDEO_TYPE);
                int score = obj.optInt("score", 0);
                int nComments = obj.optInt("nComments", 0);
                boolean nsfw = obj.optBoolean("nsfw", false);

                Post post = new Post(id, fullName, sub, subPrefixed, author, "", "",
                        obj.optLong("savedAt", 0L), title, relativePermalink, score, postType, 0,
                        nComments, 100, "", false, false, nsfw, false, false, false, true, false,
                        false, false, false, 0L, null, false, false, "", null);

                String vUrl = obj.optString("videoUrl", "");
                if (!vUrl.isEmpty()) post.setVideoUrl(vUrl);
                String dlUrl = obj.optString("videoDownloadUrl", "");
                if (!dlUrl.isEmpty()) post.setVideoDownloadUrl(dlUrl);
                String mp4Var = obj.optString("mp4Variant", "");
                if (!mp4Var.isEmpty()) post.setMp4Variant(mp4Var);
                String url = obj.optString("url", "");
                if (!url.isEmpty()) post.setUrl(url);
                post.setIsRedgifs(obj.optBoolean("isRedgifs", false));
                String redId = obj.optString("redgifsId", "");
                if (!redId.isEmpty()) post.setRedgifsId(redId);
                post.setIsStreamable(obj.optBoolean("isStreamable", false));
                String sc = obj.optString("streamableShortCode", "");
                if (!sc.isEmpty()) post.setStreamableShortCode(sc);
                post.setIsImgur(obj.optBoolean("isImgur", false));
                String thumb = obj.optString("thumbnailUrl", "");
                if (!thumb.isEmpty()) post.setThumbnailUrl(thumb);
                String icon = obj.optString("subredditIconUrl", "");
                if (!icon.isEmpty()) post.setSubredditIconUrl(icon);

                String pUrl = obj.optString("previewUrl", "");
                if (!pUrl.isEmpty()) {
                    ArrayList<Post.Preview> previews = new ArrayList<>();
                    previews.add(new Post.Preview(pUrl, obj.optInt("previewWidth", 0), obj.optInt("previewHeight", 0), "", ""));
                    post.setPreviews(previews);
                }
                result.add(post);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return result;
    }
}
