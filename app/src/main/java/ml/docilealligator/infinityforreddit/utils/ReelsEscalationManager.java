package ml.docilealligator.infinityforreddit.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import ml.docilealligator.infinityforreddit.post.Post;

/**
 * Drives Gooning Mode's progressive 5-stage Escalation Journey, custom multi-category Mixtapes,
 * and the anti-clumping video interleaver used across all Reels feeds.
 */
public class ReelsEscalationManager {

    public static final int PACE_QUICK = 0;
    public static final int PACE_STANDARD = 1;
    public static final int PACE_SLOW_BURN = 2;

    // Expanding stage durations (Stages 1 -> 4 expand longer & deeper; Stage 5 is a focused finish/wind-down)
    private static final long[][] STAGE_DURATIONS_MS = {
            // QUICK (~16.5 min)
            {120_000L, 180_000L, 240_000L, 330_000L, 120_000L},
            // STANDARD (~33 min)
            {240_000L, 360_000L, 480_000L, 660_000L, 240_000L},
            // SLOW BURN (~55 min)
            {420_000L, 600_000L, 840_000L, 1_080_000L, 360_000L}
    };

    private static final int[] MIN_CLIPS_PER_STAGE = {4, 5, 6, 7, 3};

    private static final List<String> STAGE_1_CATEGORIES = Arrays.asList(
            "Clothed / Naked Pair", "Lingerie & Underwear", "Tight Clothing",
            "Sheer & See-Through", "Swimwear & Bikinis", "Undressing & Striptease",
            "Topless & Cleavage", "Expressions & Faces", "Panties", "Bras",
            "Stockings, Pantyhose & Socks"
    );

    private static final List<String> STAGE_2_CATEGORIES = Arrays.asList(
            "GoneWild (Reddit OC)", "Amateur & Homemade", "Masturbation & Solo (Female)",
            "Public & Flashing", "Butts — Large (PAWG & Big Booty)", "Breasts — All Sizes",
            "Breasts — Large & Huge", "Poses & Angles", "Sex — Passionate & Romantic",
            "Bottomless & No Panties"
    );

    private static final List<String> STAGE_3_CATEGORIES = Arrays.asList(
            "Oral Sex — Blowjobs", "Oral Sex — Cunnilingus & Rimming", "Lesbian & Girl-Girl",
            "Sex — Toys & Machines", "Wet & Messy (Oil, Water, Bodypaint)",
            "Female Ejaculation & Squirting", "Thongs & G-Strings"
    );

    private static final List<String> STAGE_4_CATEGORIES = Arrays.asList(
            "Sex — Riding & Cowgirl", "Sex — General & Hardcore", "Sex — Anal",
            "Sex — Interracial", "Sex — Threesomes & Groups",
            "Kink — Bondage & Restraints", "Kink — Cuckold & Hotwife"
    );

    private static final List<String> STAGE_5_PEAK_CATEGORIES = Arrays.asList(
            "Cum Play — Facials & Cumshots", "Sex — Creampie & Breeding",
            "Sex — Gangbang & Bukkake", "Kink — Rough & BDSM",
            "Kink — Femdom & Female Dominance", "Sex — Riding & Cowgirl"
    );

    private static final List<String> AFTERGLOW_CATEGORIES = Arrays.asList(
            "Sex — Passionate & Romantic", "Amateur & Homemade",
            "Undressing & Striptease", "Lingerie & Underwear", "GoneWild (Reddit OC)"
    );

    private int pace = PACE_STANDARD;
    private int currentStage = 0; // 0..4
    private long stageActiveElapsedMs = 0L;
    private int stageClipsWatched = 0;
    private boolean inAfterglow = false;

    private final Set<String> sessionMutedSubreddits = new HashSet<>();
    private final Set<String> sessionBoostedSubreddits = new HashSet<>();
    private final Set<String> recentBatchSubreddits = new LinkedHashSet<>();
    private final Random random = new Random();

    public void resetSession(int pace) {
        this.pace = (pace >= PACE_QUICK && pace <= PACE_SLOW_BURN) ? pace : PACE_STANDARD;
        this.currentStage = 0;
        this.stageActiveElapsedMs = 0L;
        this.stageClipsWatched = 0;
        this.inAfterglow = false;
        this.sessionMutedSubreddits.clear();
        this.sessionBoostedSubreddits.clear();
        this.recentBatchSubreddits.clear();
    }

    public int getCurrentStage() {
        return currentStage;
    }

    public boolean isInAfterglow() {
        return inAfterglow;
    }

    public void muteSubredditForSession(@Nullable String subredditName) {
        if (subredditName == null) return;
        String clean = NsfwCategoryManager.sanitizeSubreddit(subredditName).toLowerCase(Locale.US);
        if (!clean.isEmpty()) {
            sessionMutedSubreddits.add(clean);
            sessionBoostedSubreddits.remove(clean);
        }
    }

    public boolean isSubredditMutedInSession(@Nullable String subredditName) {
        if (subredditName == null) return false;
        String clean = NsfwCategoryManager.sanitizeSubreddit(subredditName).toLowerCase(Locale.US);
        return sessionMutedSubreddits.contains(clean);
    }

    public void onClipBookmarked(@Nullable String subredditName) {
        if (subredditName != null) {
            String clean = NsfwCategoryManager.sanitizeSubreddit(subredditName).toLowerCase(Locale.US);
            if (!clean.isEmpty() && !sessionMutedSubreddits.contains(clean)) {
                sessionBoostedSubreddits.add(clean);
            }
        }
        // User is vibing with current stage — subtly ease pacing slightly
        stageActiveElapsedMs = Math.max(0L, stageActiveElapsedMs - 20_000L);
    }

    public void onClipSavorLocked() {
        // Savoring loops slowly eases progression
        stageActiveElapsedMs = Math.max(0L, stageActiveElapsedMs - 15_000L);
    }

    /**
     * Advances active watch time and checks if we should organically step to the next stage.
     * @return true if the stage changed.
     */
    public boolean recordActiveWatch(long deltaMs, boolean clipCompleted) {
        if (deltaMs > 0) {
            stageActiveElapsedMs += deltaMs;
        }
        if (clipCompleted) {
            stageClipsWatched++;
        }

        long targetDuration = STAGE_DURATIONS_MS[pace][currentStage];
        int minClips = MIN_CLIPS_PER_STAGE[currentStage];
        if (stageActiveElapsedMs >= targetDuration && stageClipsWatched >= minClips) {
            if (currentStage < 4) {
                currentStage++;
                stageActiveElapsedMs = 0L;
                stageClipsWatched = 0;
                return true;
            } else if (!inAfterglow) {
                inAfterglow = true;
                return true;
            }
        }
        return false;
    }

    public float getStageProgressFraction() {
        long target = STAGE_DURATIONS_MS[pace][currentStage];
        if (target <= 0) return 1f;
        return Math.min(1f, (float) stageActiveElapsedMs / (float) target);
    }

    /**
     * Builds a 20-subreddit query pool weighted cleanly for the active escalation stage,
     * smoothly overlapping 25% into the next stage during the final 20% of each stage.
     */
    public List<String> buildEscalationBatch(Context context, SharedPreferences prefs, int maxCount) {
        Map<String, List<String>> allCats = NsfwCategoryManager.loadCategories(context, prefs);
        Set<String> permanentlyBlocked = ReelsPreferencesManager.getBlockedSubreddits(prefs);

        List<String> primaryPool = new ArrayList<>();
        List<String> nextPool = new ArrayList<>();

        float progress = getStageProgressFraction();
        if (inAfterglow) {
            collectSubsForCategories(allCats, AFTERGLOW_CATEGORIES, primaryPool, permanentlyBlocked);
        } else if (currentStage == 4) {
            if (progress < 0.65f) {
                collectSubsForCategories(allCats, STAGE_5_PEAK_CATEGORIES, primaryPool, permanentlyBlocked);
                collectSubsForCategories(allCats, AFTERGLOW_CATEGORIES, nextPool, permanentlyBlocked);
            } else {
                collectSubsForCategories(allCats, AFTERGLOW_CATEGORIES, primaryPool, permanentlyBlocked);
                collectSubsForCategories(allCats, STAGE_5_PEAK_CATEGORIES, nextPool, permanentlyBlocked);
            }
        } else {
            collectSubsForCategories(allCats, getCategoriesForStage(currentStage), primaryPool, permanentlyBlocked);
            collectSubsForCategories(allCats, getCategoriesForStage(currentStage + 1), nextPool, permanentlyBlocked);
        }

        // Fallback if user modified/cleared categories
        if (primaryPool.isEmpty()) {
            for (String s : NsfwCategoryManager.getAllSubreddits(allCats)) {
                String lower = s.toLowerCase(Locale.US);
                if (!permanentlyBlocked.contains(lower) && !sessionMutedSubreddits.contains(lower)) {
                    primaryPool.add(s);
                }
            }
        }

        Collections.shuffle(primaryPool, random);
        Collections.shuffle(nextPool, random);

        // Prefer subreddits not picked in the most recent batch so variety stays high
        List<String> freshPrimary = prioritizeNotRecentlyUsed(primaryPool);
        List<String> freshNext = prioritizeNotRecentlyUsed(nextPool);

        int nextShare = 0;
        if (!freshNext.isEmpty()) {
            if (currentStage == 4 && progress >= 0.45f) {
                nextShare = Math.max(4, maxCount / 3);
            } else if (progress >= 0.78f) {
                nextShare = Math.max(3, maxCount / 4); // Gentle 25% overlap near stage end
            } else if (progress >= 0.50f) {
                nextShare = 2;
            }
        }

        Set<String> chosen = new LinkedHashSet<>();

        // Mix in up to 3 session-boosted (bookmarked) subreddits when relevant
        if (!sessionBoostedSubreddits.isEmpty()) {
            List<String> boosted = new ArrayList<>(sessionBoostedSubreddits);
            Collections.shuffle(boosted, random);
            for (int i = 0; i < Math.min(3, boosted.size()) && chosen.size() < maxCount; i++) {
                if (!permanentlyBlocked.contains(boosted.get(i)) && !sessionMutedSubreddits.contains(boosted.get(i))) {
                    chosen.add(boosted.get(i));
                }
            }
        }

        for (int i = 0; i < freshNext.size() && nextShare > 0 && chosen.size() < maxCount; i++) {
            if (chosen.add(freshNext.get(i))) {
                nextShare--;
            }
        }

        for (int i = 0; i < freshPrimary.size() && chosen.size() < maxCount; i++) {
            chosen.add(freshPrimary.get(i));
        }

        if (recentBatchSubreddits.size() > 80) {
            recentBatchSubreddits.clear();
        }
        for (String sub : chosen) {
            recentBatchSubreddits.add(sub.toLowerCase(Locale.US));
        }
        return new ArrayList<>(chosen);
    }

    private List<String> prioritizeNotRecentlyUsed(List<String> subs) {
        List<String> fresh = new ArrayList<>();
        List<String> stale = new ArrayList<>();
        for (String s : subs) {
            if (recentBatchSubreddits.contains(s.toLowerCase(Locale.US))) {
                stale.add(s);
            } else {
                fresh.add(s);
            }
        }
        fresh.addAll(stale);
        return fresh;
    }

    private List<String> getCategoriesForStage(int stage) {
        switch (stage) {
            case 0: return STAGE_1_CATEGORIES;
            case 1: return STAGE_2_CATEGORIES;
            case 2: return STAGE_3_CATEGORIES;
            case 3: return STAGE_4_CATEGORIES;
            case 4:
            default: return STAGE_5_PEAK_CATEGORIES;
        }
    }

    private void collectSubsForCategories(Map<String, List<String>> allCats,
                                          List<String> catNames,
                                          List<String> out,
                                          Set<String> permanentlyBlocked) {
        Set<String> seen = new HashSet<>();
        for (String s : out) {
            seen.add(s.toLowerCase(Locale.US));
        }
        for (String cat : catNames) {
            List<String> subs = allCats.get(cat);
            if (subs == null) continue;
            for (String s : subs) {
                String clean = NsfwCategoryManager.sanitizeSubreddit(s);
                String lower = clean.toLowerCase(Locale.US);
                if (!clean.isEmpty()
                        && !permanentlyBlocked.contains(lower)
                        && !sessionMutedSubreddits.contains(lower)
                        && seen.add(lower)) {
                    out.add(clean);
                }
            }
        }
    }

    /**
     * Anti-clumping video interleaver: spreads posts across distinct subreddits round-robin,
     * keeping at least [minGap] videos between any two posts from the same subreddit whenever possible.
     */
    public static List<Post> interleaveDiverseVideos(List<Post> input, List<String> recentTailSubreddits, int minGap) {
        if (input.size() <= 1) return new ArrayList<>(input);

        Map<String, List<Post>> bucketsMap = new LinkedHashMap<>();
        for (Post p : input) {
            String sub = p.getSubredditName() != null
                    ? p.getSubredditName().toLowerCase(Locale.US)
                    : "unknown";
            List<Post> bucket = bucketsMap.get(sub);
            if (bucket == null) {
                bucket = new ArrayList<>();
                bucketsMap.put(sub, bucket);
            }
            bucket.add(p);
        }

        Random rng = new Random();
        List<Map.Entry<String, List<Post>>> buckets = new ArrayList<>(bucketsMap.entrySet());
        for (Map.Entry<String, List<Post>> entry : buckets) {
            Collections.shuffle(entry.getValue(), rng);
        }

        List<String> history = new ArrayList<>();
        for (String tailSub : recentTailSubreddits) {
            if (tailSub != null) {
                history.add(tailSub.toLowerCase(Locale.US));
            }
        }

        List<Post> result = new ArrayList<>(input.size());
        while (!buckets.isEmpty()) {
            Collections.shuffle(buckets, rng);

            int chosenIdx = -1;
            int bestDistance = -1;

            int recentStart = Math.max(0, history.size() - minGap);
            for (int i = 0; i < buckets.size(); i++) {
                String sub = buckets.get(i).getKey();
                int lastIdx = -1;
                for (int h = history.size() - 1; h >= 0; h--) {
                    if (history.get(h).equals(sub)) {
                        lastIdx = h;
                        break;
                    }
                }
                if (lastIdx < recentStart) {
                    chosenIdx = i;
                    break;
                }
                int dist = history.size() - lastIdx;
                if (dist > bestDistance) {
                    bestDistance = dist;
                    chosenIdx = i;
                }
            }

            if (chosenIdx < 0) chosenIdx = 0;
            Map.Entry<String, List<Post>> picked = buckets.get(chosenIdx);
            List<Post> bucketPosts = picked.getValue();
            Post chosenPost = bucketPosts.remove(0);
            result.add(chosenPost);
            history.add(picked.getKey());
            if (bucketPosts.isEmpty()) {
                buckets.remove(chosenIdx);
            }
        }
        return result;
    }
}
