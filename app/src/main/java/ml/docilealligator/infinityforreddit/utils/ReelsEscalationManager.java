package ml.docilealligator.infinityforreddit.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
 * Drives Gooning Mode's curated 5-phase Escalation Journey with optional intensity/kink
 * flavor filters, custom multi-category Mixtapes, and anti-clumping video interleaving.
 */
public class ReelsEscalationManager {

    public static final int PACE_QUICK = 0;
    public static final int PACE_STANDARD = 1;
    public static final int PACE_SLOW_BURN = 2;

    // Expanding phase durations (Phases 1 -> 4 expand longer & deeper; Phase 5 focuses climax -> afterglow)
    private static final long[][] STAGE_DURATIONS_MS = {
            // QUICK (~16.5 min)
            {120_000L, 180_000L, 240_000L, 330_000L, 120_000L},
            // STANDARD (~33 min)
            {240_000L, 360_000L, 480_000L, 660_000L, 240_000L},
            // SLOW BURN (~55 min)
            {420_000L, 600_000L, 840_000L, 1_080_000L, 360_000L}
    };

    private static final int[] MIN_CLIPS_PER_STAGE = {4, 5, 6, 7, 3};

    // Mood-pure Phase 1: Tease, striptease, bikinis, try-ons, sheer & lingerie — zero explicit sex leaks
    private static final List<String> PHASE_1_TEASE = Arrays.asList(
            "OnOff", "BikiniOnOff", "BikiniStrip", "GifsOfRemoval", "UndressingGirls",
            "UndressingForFun", "Nsfw_TryOnHaul", "Striptease", "TakeItOffTryItOn",
            "DressedAndUndressed", "LingerieGW", "NSFWLingerie", "girlsgonelingerie",
            "YogaPants", "seethruyogapants", "WtSSTaDaMiT", "pokies",
            "FishnetsGoneWild", "TittyDrop", "boobbounce"
    );

    // Mood-pure Phase 2: Reveal, solo pleasure, wet/oiled, amateur OC videos
    private static final List<String> PHASE_2_SOLO = Arrays.asList(
            "MasturbationGoneWild", "masturbation", "gettingherselfoff", "jilling",
            "jilling_under_panties", "GirlsWithToys", "selfservice", "gwpublic",
            "PublicFlashing", "FlashingGirls", "RealGirls", "PetiteGoneWild",
            "gonewildvideos", "Gonewild_GIFS", "Oilporn", "oily",
            "freshfromtheshower", "GirlsWatchingPorn", "Orgasms", "Womenorgasm"
    );

    // Mood-pure Phase 3: Genuine passionate couples, sensual rhythm & enthusiastic oral buildup
    private static final List<String> PHASE_3_INTIMACY = Arrays.asList(
            "chickflixxx", "PassionSex", "passionx", "LoveToWatchYouLeave",
            "sensualporn", "couplesgonewild", "gonewildcouples", "SexInLingerie",
            "ifeelmyself", "AmateurAllure", "Blowjobs", "BlowjobGifs",
            "BlowjobEyeContact", "OralSex", "cunnilingus", "facesitting",
            "squirting", "GushingGirls", "grool", "grinding"
    );

    // Mood-pure Phase 4: High-energy riding, bouncing, POV & intense hardcore coupling
    private static final List<String> PHASE_4_PEAK = Arrays.asList(
            "PawgRiding", "riding_queens", "ridingxxx", "BigTitsRiding",
            "Riding_cock", "SheFucksHim", "RidingTitsFace", "CowgirlRiders",
            "CowgirlsGoneWild", "RidingCowgirlxxx", "ReverseCowgirlPlowCam", "Riding_bitches",
            "bouncingonit", "Pounding", "pronebone", "doggy",
            "facedownassup", "POVPornVids", "HardcoreSex", "nsfwhardcore",
            "holdthemoan", "sweatysex"
    );

    // Mood-pure Phase 5: Intense orgasms / peak finishes before tapering to Afterglow
    private static final List<String> PHASE_5_CLIMAX_CORE = Arrays.asList(
            "Orgasms", "Womenorgasm", "cripplingorgasm", "squirting",
            "GushingGirls", "holdthemoan", "bouncingonit", "Pounding"
    );

    private static final List<String> AFTERGLOW_POOL = Arrays.asList(
            "chickflixxx", "PassionSex", "passionx", "LoveToWatchYouLeave",
            "sensualporn", "couplesgonewild", "gonewildcouples", "SexInLingerie",
            "ifeelmyself", "Striptease", "OnOff"
    );

    // Optional flavor add-ons
    private static final List<String> FLAVOR_CUMSHOTS_SUBS = Arrays.asList(
            "cumshots", "cumshotgifs", "cumplay_gifs", "creampie",
            "creampiegifs", "creampies", "Breeding", "facialcumshots",
            "Facials", "FacialFun", "GirlsFinishingTheJob", "CumSwallowing",
            "gwcumsluts", "amateurcumsluts", "pulsatingcumshots", "after_the_shot"
    );

    private static final List<String> FLAVOR_ANAL_PHASE4_SUBS = Arrays.asList(
            "anal", "anal_gifs", "AnalGW", "AnalRidingGw",
            "Tushy", "buttsex", "AnalOrgasms"
    );

    private static final List<String> FLAVOR_ANAL_PHASE5_SUBS = Arrays.asList(
            "CumFromAnal", "anal_gifs", "AnalOrgasms"
    );

    private static final List<String> FLAVOR_LESBIAN_SUBS = Arrays.asList(
            "lesbians", "Lesbian_gifs", "amateurlesbians", "sapphicgifs",
            "scissoring", "StraightGirlsPlaying", "GirlPlay"
    );

    private static final List<String> FLAVOR_GROUP_PHASE4_SUBS = Arrays.asList(
            "RealThreesomes", "Threesome", "groupsex", "blowjobsandwich",
            "Xsome", "SpitRoasted"
    );

    private static final List<String> FLAVOR_GROUP_PHASE5_SUBS = Arrays.asList(
            "dp_porn", "doublepenetration", "gangbang", "blowbang"
    );

    private static final List<String> FLAVOR_ROUGH_PHASE4_SUBS = Arrays.asList(
            "SheLikesItRough", "choking", "forcedorgasms", "deepthroat",
            "FaceFuck", "BDSMvideo"
    );

    private static final List<String> FLAVOR_ROUGH_PHASE5_SUBS = Arrays.asList(
            "Roughanal", "RuinedOrgasms", "DeepThroatTears", "Throatfucking"
    );

    private int pace = PACE_STANDARD;
    private int currentStage = 0; // 0..4
    private long stageActiveElapsedMs = 0L;
    private int stageClipsWatched = 0;
    private boolean inAfterglow = false;

    private boolean flavorCumshots = true;
    private boolean flavorAnal = false;
    private boolean flavorLesbian = false;
    private boolean flavorGroup = false;
    private boolean flavorRough = false;

    private final Set<String> sessionMutedSubreddits = new HashSet<>();
    private final Set<String> sessionBoostedSubreddits = new HashSet<>();
    private final Set<String> recentBatchSubreddits = new LinkedHashSet<>();
    private final Random random = new Random();

    public void resetSession(int pace) {
        resetSession(pace, true, false, false, false, false);
    }

    public void resetSession(int pace,
                             boolean flavorCumshots,
                             boolean flavorAnal,
                             boolean flavorLesbian,
                             boolean flavorGroup,
                             boolean flavorRough) {
        this.pace = (pace >= PACE_QUICK && pace <= PACE_SLOW_BURN) ? pace : PACE_STANDARD;
        this.flavorCumshots = flavorCumshots;
        this.flavorAnal = flavorAnal;
        this.flavorLesbian = flavorLesbian;
        this.flavorGroup = flavorGroup;
        this.flavorRough = flavorRough;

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

    public String getCurrentPhaseTitle() {
        if (inAfterglow) return "Afterglow • Wind-down";
        switch (currentStage) {
            case 0: return "Phase 1 • Tease & Striptease";
            case 1: return "Phase 2 • Reveal & Solo";
            case 2: return "Phase 3 • Sensual & Oral";
            case 3: return "Phase 4 • Peak Action";
            case 4:
            default: return "Phase 5 • Climax";
        }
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
        stageActiveElapsedMs = Math.max(0L, stageActiveElapsedMs - 20_000L);
    }

    public void onClipSavorLocked() {
        stageActiveElapsedMs = Math.max(0L, stageActiveElapsedMs - 15_000L);
    }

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
     * Builds a balanced subreddit query batch tailored strictly to the active mood phase
     * and selected flavors, softly blending 25% of the next phase during the closing 25%.
     */
    public List<String> buildEscalationBatch(Context context, SharedPreferences prefs, int maxCount) {
        Set<String> permanentlyBlocked = ReelsPreferencesManager.getBlockedSubreddits(prefs);

        List<String> primaryPool = new ArrayList<>();
        List<String> nextPool = new ArrayList<>();

        float progress = getStageProgressFraction();
        if (inAfterglow) {
            appendFiltered(AFTERGLOW_POOL, primaryPool, permanentlyBlocked);
        } else if (currentStage == 4) {
            List<String> peakSubs = getPoolForStage(4);
            if (progress < 0.65f) {
                appendFiltered(peakSubs, primaryPool, permanentlyBlocked);
                appendFiltered(AFTERGLOW_POOL, nextPool, permanentlyBlocked);
            } else {
                appendFiltered(AFTERGLOW_POOL, primaryPool, permanentlyBlocked);
                appendFiltered(peakSubs, nextPool, permanentlyBlocked);
            }
        } else {
            appendFiltered(getPoolForStage(currentStage), primaryPool, permanentlyBlocked);
            appendFiltered(getPoolForStage(currentStage + 1), nextPool, permanentlyBlocked);
        }

        if (primaryPool.isEmpty()) {
            Map<String, List<String>> allCats = NsfwCategoryManager.loadCategories(context, prefs);
            for (String s : NsfwCategoryManager.getAllSubreddits(allCats)) {
                String lower = s.toLowerCase(Locale.US);
                if (!permanentlyBlocked.contains(lower) && !sessionMutedSubreddits.contains(lower)) {
                    primaryPool.add(s);
                }
            }
        }

        Collections.shuffle(primaryPool, random);
        Collections.shuffle(nextPool, random);

        List<String> freshPrimary = prioritizeNotRecentlyUsed(primaryPool);
        List<String> freshNext = prioritizeNotRecentlyUsed(nextPool);

        int nextShare = 0;
        if (!freshNext.isEmpty()) {
            if (currentStage == 4 && progress >= 0.45f) {
                nextShare = Math.max(4, maxCount / 3);
            } else if (progress >= 0.75f) {
                nextShare = Math.max(3, maxCount / 4);
            } else if (progress >= 0.50f) {
                nextShare = 2;
            }
        }

        Set<String> chosen = new LinkedHashSet<>();

        if (!sessionBoostedSubreddits.isEmpty()) {
            List<String> boosted = new ArrayList<>(sessionBoostedSubreddits);
            Collections.shuffle(boosted, random);
            for (int i = 0; i < Math.min(2, boosted.size()) && chosen.size() < maxCount; i++) {
                String b = boosted.get(i);
                if (!permanentlyBlocked.contains(b) && !sessionMutedSubreddits.contains(b)) {
                    chosen.add(b);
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

        if (recentBatchSubreddits.size() > 60) {
            recentBatchSubreddits.clear();
        }
        for (String sub : chosen) {
            recentBatchSubreddits.add(sub.toLowerCase(Locale.US));
        }
        return new ArrayList<>(chosen);
    }

    private List<String> getPoolForStage(int stage) {
        List<String> pool = new ArrayList<>();
        switch (stage) {
            case 0:
                pool.addAll(PHASE_1_TEASE);
                break;
            case 1:
                pool.addAll(PHASE_2_SOLO);
                break;
            case 2:
                pool.addAll(PHASE_3_INTIMACY);
                if (flavorLesbian) pool.addAll(FLAVOR_LESBIAN_SUBS);
                break;
            case 3:
                pool.addAll(PHASE_4_PEAK);
                if (flavorAnal) pool.addAll(FLAVOR_ANAL_PHASE4_SUBS);
                if (flavorLesbian) pool.addAll(FLAVOR_LESBIAN_SUBS);
                if (flavorGroup) pool.addAll(FLAVOR_GROUP_PHASE4_SUBS);
                if (flavorRough) pool.addAll(FLAVOR_ROUGH_PHASE4_SUBS);
                break;
            case 4:
            default:
                pool.addAll(PHASE_5_CLIMAX_CORE);
                if (flavorCumshots) pool.addAll(FLAVOR_CUMSHOTS_SUBS);
                if (flavorAnal) pool.addAll(FLAVOR_ANAL_PHASE5_SUBS);
                if (flavorGroup) pool.addAll(FLAVOR_GROUP_PHASE5_SUBS);
                if (flavorRough) pool.addAll(FLAVOR_ROUGH_PHASE5_SUBS);
                break;
        }
        return pool;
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

    private void appendFiltered(List<String> source, List<String> out, Set<String> permanentlyBlocked) {
        Set<String> seen = new HashSet<>();
        for (String s : out) {
            seen.add(s.toLowerCase(Locale.US));
        }
        for (String raw : source) {
            String clean = NsfwCategoryManager.sanitizeSubreddit(raw);
            String lower = clean.toLowerCase(Locale.US);
            if (!clean.isEmpty()
                    && !permanentlyBlocked.contains(lower)
                    && !sessionMutedSubreddits.contains(lower)
                    && seen.add(lower)) {
                out.add(clean);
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
