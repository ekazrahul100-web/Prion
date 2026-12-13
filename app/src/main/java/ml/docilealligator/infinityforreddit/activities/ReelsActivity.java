package ml.docilealligator.infinityforreddit.activities;

import java.util.Map;

import android.content.Intent;

import ml.docilealligator.infinityforreddit.customviews.NavigationWrapper;
import ml.docilealligator.infinityforreddit.events.PostUpdateEventToPostList;
import ml.docilealligator.infinityforreddit.events.ShowThumbnailOnTheLeftInCompactLayoutEvent;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import ml.docilealligator.infinityforreddit.post.PostPagingSource;

import android.Manifest;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.viewpager2.widget.ViewPager2;
import android.widget.ImageView;
import android.widget.EditText;
import android.text.Editable;
import android.text.TextWatcher;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import ml.docilealligator.infinityforreddit.adapters.CategoryAdapter;
import ml.docilealligator.infinityforreddit.apis.StreamableAPI;
import ml.docilealligator.infinityforreddit.bottomsheetfragments.PostTypeBottomSheetFragment;
import ml.docilealligator.infinityforreddit.bottomsheetfragments.ShareBottomSheetFragment;
import ml.docilealligator.infinityforreddit.utils.NsfwCategoryManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;

import ml.docilealligator.infinityforreddit.Infinity;
import ml.docilealligator.infinityforreddit.R;
import ml.docilealligator.infinityforreddit.RedditDataRoomDatabase;
import ml.docilealligator.infinityforreddit.account.Account;
import ml.docilealligator.infinityforreddit.adapters.ReelsAdapter;
import ml.docilealligator.infinityforreddit.apis.RedditAPI;
import ml.docilealligator.infinityforreddit.customtheme.CustomThemeWrapper;
import ml.docilealligator.infinityforreddit.post.ParsePost;
import ml.docilealligator.infinityforreddit.post.Post;
import ml.docilealligator.infinityforreddit.postfilter.PostFilter;
import ml.docilealligator.infinityforreddit.readpost.NullReadPostsList;
import ml.docilealligator.infinityforreddit.readpost.ReadPostsListInterface;
import ml.docilealligator.infinityforreddit.services.DownloadMediaService;
import ml.docilealligator.infinityforreddit.services.DownloadRedditVideoService;
import ml.docilealligator.infinityforreddit.thing.SaveThing;
import ml.docilealligator.infinityforreddit.thing.SortType;
import ml.docilealligator.infinityforreddit.thing.VoteThing;
import ml.docilealligator.infinityforreddit.utils.APIUtils;
import ml.docilealligator.infinityforreddit.utils.MediaFileNameUtils;
import ml.docilealligator.infinityforreddit.utils.SeenPostsManager;
import ml.docilealligator.infinityforreddit.utils.SharedPreferencesUtils;

import androidx.media3.ui.AspectRatioFrameLayout;
import okhttp3.OkHttpClient;
import retrofit2.Retrofit;

public class ReelsActivity extends BaseActivity {

    // ── Intent extras ──────────────────────────────────────────────────────
    /** Optional: pass a subreddit name to lock Reels to that subreddit only. */
    public static final String EXTRA_SUBREDDIT_NAME = "reels_subreddit_name";

    // ── SharedPreferences keys (delegated to ReelsSettingsActivity) ─────
    private static final String PREF_HIDE_SEEN_REELS = ReelsSettingsActivity.PREF_HIDE_SEEN_REELS;
    private static final String REELS_NAMESPACE = "reels";

    // ── Dwell time to mark a video as "seen" (ms) ────────────────────────
    private static final int DWELL_TIME_MS = 5000;


    // ── Modes ─────────────────────────────────────────────────────────────
    private static final int MODE_SFW        = 0;
    private static final int MODE_SUBSCRIBED = 1;
    private static final int MODE_NSFW       = 2;

    // ── Injected dependencies ─────────────────────────────────────────────
    @Inject @Named("default")
    SharedPreferences mSharedPreferences;

    @Inject @Named("current_account")
    SharedPreferences mCurrentAccountSharedPreferences;

    @Inject @Named("bottom_app_bar")
    SharedPreferences mBottomAppBarSharedPreferences;

    @Inject
    CustomThemeWrapper mCustomThemeWrapper;

    @Inject @Named("oauth")
    Retrofit mOauthRetrofit;

    @Inject @Named("no_oauth")
    Retrofit mRetrofit;

    @Inject @Named("redgifs")
    Retrofit mRedgifsRetrofit;

    @Inject
    Provider<StreamableAPI> mStreamableApiProvider;

    @Inject @Named("media3")
    OkHttpClient mMedia3OkHttpClient;

    @Inject
    SimpleCache mSimpleCache;

    @Inject
    Executor mExecutor;

    @Inject
    RedditDataRoomDatabase mRedditDataRoomDatabase;

    // ── Views ─────────────────────────────────────────────────────────────
    private ViewPager2 viewPager;
    private ProgressBar progressBar;
    private LinearLayout modeSelectorContainer;
    private LinearLayout sortSelectorContainer;
    private TextView currentModeTextView;
    private TextView sortTypeTextView;
    private ImageView refreshButton;
    private ImageView reelsSettingsButton;
    private LinearLayout categorySelectorContainer;
    private TextView categoryTextView;
    private ImageView lockedBackButton;
    private TextView lockedSubredditText;
    private View emptyStateContainer;
    private TextView emptyTitleText;
    private TextView emptySubtitleText;
    private View emptyRetryButton;
    private int lastInsetTop = 0;
    private int lastInsetLeft = 0;
    private int lastInsetRight = 0;
    private int lastInsetBottom = 0;
    private static final int PERMISSION_REQUEST_WRITE_EXTERNAL_STORAGE = 2001;
    @Nullable private Post pendingDownloadPost = null;


    public static final String PREF_NSFW_CATEGORY = "pref_reels_nsfw_category";



    // ── Adapters ──────────────────────────────────────────────────────────

    private ReelsAdapter sfwAdapter;
    private ReelsAdapter nsfwAdapter;
    private ReelsAdapter subscribedAdapter;

    // ── State ─────────────────────────────────────────────────────────────
    private int currentMode = MODE_SFW;

    @Nullable private String sfwAfter        = null;
    @Nullable private String nsfwAfter       = null;
    @Nullable private String subscribedAfter = null;
    private int sfwPosition        = 0;
    private int nsfwPosition       = 0;
    private int subscribedPosition = 0;
    private final boolean[] modeLoading = new boolean[3];
    private final int[] fetchGeneration = new int[3];
    private final int[] emptyPageStreak = new int[3];
    private static final int MAX_EMPTY_PAGE_FETCHES = 5;

    private final Set<String> sfwPostIds        = new HashSet<>();
    private final Set<String> nsfwPostIds       = new HashSet<>();
    private final Set<String> subscribedPostIds = new HashSet<>();
    private final Map<String, int[]> detectedVideoDimensions = new HashMap<>();

    private final Handler landscapeHandler = new Handler(Looper.getMainLooper());
    @Nullable private Runnable landscapeRunnable;
    @Nullable private Runnable touchUnlockRunnable;

    /** Current sort type. Default: HOT. */
    @NonNull private SortType.Type currentSortType = SortType.Type.HOT;
    /** Current time filter (only relevant for TOP and CONTROVERSIAL). */
    @Nullable private SortType.Time currentSortTime = null;

    /** If non-null, Reels is locked to this single subreddit (subreddit immersive mode). */
    @Nullable private String lockedSubreddit = null;

    /** Current landscape mode — one of ReelsSettingsActivity.LANDSCAPE_* constants. */
    private int landscapeMode = ReelsSettingsActivity.LANDSCAPE_AUTOROTATE;
    /** Whether HD quality is preferred (affects track selector cap). */
    private boolean preferHd = true;
    /** Whether to auto-advance to the next video when current ends. */
    private boolean autoAdvance = false;

    // ── Dwell tracking ────────────────────────────────────────────────────
    private final Handler dwellHandler = new Handler(Looper.getMainLooper());
    @Nullable private Runnable dwellRunnable;
    private int currentPosition = -1;

    // ── Subreddit pools ───────────────────────────────────────────────────
    private final String[] NSFW_POOL = {
            "nsfw_gif", "gonewild", "RealGirls", "asiansgonewild",
            "latinas", "thick", "petite", "curvy", "collegesluts",
            "nsfw_video", "holdthemoan", "pussy", "boobs", "ass",
            "thong", "milf", "amature", "tits", "nsfw",
            "legalteens", "barelylegal", "BustyPetite", "dirtypenpals",
            "nsfwcosplay", "nsfwoutfits", "PublicFlashing", "FlashingGirls",
            "gwpublic", "BigBoobsGW", "TittyDrop", "TinyTits",
            "PornGifs", "60fpsporn", "highresNSFW", "NSFW_HTML5",
            "gifsgonewild", "JizzToThis", "CumHaters", "FacialFun",
            "AmateurPorn", "Amateur", "AmateurArchives", "HomemadePorn"
    };

    private final String[] SFW_POOL = {
            "videos", "gifs", "TikTokCringe", "funny", "aww", "nextfuckinglevel",
            "PublicFreakout", "IdiotsInCars", "Unexpected", "AbruptChaos",
            "Whatcouldgowrong", "holdmybeer", "CatGifs", "dogpictures",
            "BeAmazed", "interestingasfuck", "nonononoyes", "yesyesyesyesno",
            "MadeMeSmile", "dankvideos", "CrazyFuckingVideos", "woahdude",
            "WatchPeopleDieInside", "AnimalsBeingDerps", "oddlysatisfying"
    };

    // ── Category Deck & Cooldown Memory (Option A) ────────────────────────
    private final List<String> currentCategoryDeck = new ArrayList<>();
    private final LinkedHashSet<String> categoryCooldownSet = new LinkedHashSet<>();
    @Nullable private String activeCategoryKey = null;

    private NavigationWrapper navigationWrapper;
    private boolean showBottomAppBar;

    // ─────────────────────────────────────────────────────────────────────
    // onCreate
    // ─────────────────────────────────────────────────────────────────────

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("currentMode", currentMode);
        outState.putInt("sfwPosition", sfwPosition);
        outState.putInt("nsfwPosition", nsfwPosition);
        outState.putInt("subscribedPosition", subscribedPosition);
        outState.putString("sfwAfter", sfwAfter);
        outState.putString("nsfwAfter", nsfwAfter);
        outState.putString("subscribedAfter", subscribedAfter);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        currentMode = savedInstanceState.getInt("currentMode", MODE_SFW);
        sfwPosition = savedInstanceState.getInt("sfwPosition", 0);
        nsfwPosition = savedInstanceState.getInt("nsfwPosition", 0);
        subscribedPosition = savedInstanceState.getInt("subscribedPosition", 0);
        sfwAfter = savedInstanceState.getString("sfwAfter");
        nsfwAfter = savedInstanceState.getString("nsfwAfter");
        subscribedAfter = savedInstanceState.getString("subscribedAfter");
        
        updateModeUI();
        ReelsAdapter currentAdapter = getCurrentAdapter();
        if (currentAdapter != null) {
            viewPager.setAdapter(currentAdapter);
            int pos = getCurrentPosition();
            if (pos >= 0 && pos < currentAdapter.getItemCount()) {
                viewPager.setCurrentItem(pos, false);
            }
        }
        
        // If the activity was killed, the adapter will be empty. Fetch videos again.
        if (currentAdapter != null && currentAdapter.getItemCount() == 0) {
            fetchVideos();
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ((Infinity) getApplication()).getAppComponent().inject(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reels);
        EventBus.getDefault().register(this);

        // Force status and navigation bars to black since Reels is inherently a dark mode experience
        getWindow().setStatusBarColor(android.graphics.Color.BLACK);
        getWindow().setNavigationBarColor(android.graphics.Color.BLACK);
        
        // Ensure status bar icons are light (since background is now black)
        androidx.core.view.WindowInsetsControllerCompat windowInsetsController =
                androidx.core.view.WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (windowInsetsController != null) {
            windowInsetsController.setAppearanceLightStatusBars(false);
            windowInsetsController.setAppearanceLightNavigationBars(false);
        }

        // Bind views
        viewPager               = findViewById(R.id.view_pager_reels);
        progressBar             = findViewById(R.id.reels_progress_bar);
        modeSelectorContainer   = findViewById(R.id.mode_selector_container);
        sortSelectorContainer   = findViewById(R.id.sort_selector_container);
        currentModeTextView     = findViewById(R.id.current_mode_text_view);
        sortTypeTextView        = findViewById(R.id.sort_type_text_view);
        refreshButton           = findViewById(R.id.refresh_button);
        reelsSettingsButton     = findViewById(R.id.reels_settings_button);
        categorySelectorContainer = findViewById(R.id.category_selector_container);
        categoryTextView          = findViewById(R.id.category_text_view);
        lockedBackButton          = findViewById(R.id.locked_back_button);
        lockedSubredditText       = findViewById(R.id.locked_subreddit_text);
        emptyStateContainer       = findViewById(R.id.reels_empty_state_container);
        emptyTitleText            = findViewById(R.id.reels_empty_title_text);
        emptySubtitleText         = findViewById(R.id.reels_empty_subtitle_text);
        emptyRetryButton          = findViewById(R.id.reels_empty_retry_button);

        emptyRetryButton.setOnClickListener(v -> {
            hideEmptyState();
            clearCurrentAdapter();
            fetchVideos();
        });

        updateTopOverlayPadding(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE);

        categorySelectorContainer.setOnClickListener(v -> showCategoryPopup());

        // Read settings from ReelsSettingsActivity prefs
        applySettingsFromPrefs();

        // Subreddit-locked mode from Intent
        lockedSubreddit = getIntent().getStringExtra(EXTRA_SUBREDDIT_NAME);
        if (lockedSubreddit != null) {
            modeSelectorContainer.setVisibility(View.GONE);
            lockedBackButton.setVisibility(View.VISIBLE);
            lockedSubredditText.setVisibility(View.VISIBLE);
            lockedSubredditText.setText("r/" + lockedSubreddit);
            lockedBackButton.setOnClickListener(v -> finish());
            sortSelectorContainer.setVisibility(View.VISIBLE);
        }

        // Refresh button
        refreshButton.setOnClickListener(v -> {
            clearCurrentAdapter();
            fetchVideos();
        });

        // Settings button → ReelsSettingsActivity
        reelsSettingsButton.setOnClickListener(v ->
                startActivity(new Intent(this, ReelsSettingsActivity.class)));

        // Build the shared InteractionListener
        ReelsAdapter.InteractionListener listener = buildInteractionListener();

        sfwAdapter        = new ReelsAdapter(this, listener);
        nsfwAdapter       = new ReelsAdapter(this, listener);
        subscribedAdapter = new ReelsAdapter(this, listener);

        sfwAdapter.configureMediaDependencies(mSimpleCache, mMedia3OkHttpClient, mRedgifsRetrofit,
                mStreamableApiProvider, mExecutor, mCurrentAccountSharedPreferences);
        nsfwAdapter.configureMediaDependencies(mSimpleCache, mMedia3OkHttpClient, mRedgifsRetrofit,
                mStreamableApiProvider, mExecutor, mCurrentAccountSharedPreferences);
        subscribedAdapter.configureMediaDependencies(mSimpleCache, mMedia3OkHttpClient, mRedgifsRetrofit,
                mStreamableApiProvider, mExecutor, mCurrentAccountSharedPreferences);

        View rootView = findViewById(R.id.reels_root_container);
        if (rootView != null) {
            ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                lastInsetTop = bars.top;
                lastInsetLeft = bars.left;
                lastInsetRight = bars.right;
                lastInsetBottom = bars.bottom;

                boolean isLand = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
                updateTopOverlayPadding(isLand);

                View navCard = findViewById(R.id.reels_bottom_nav_card);
                if (navCard != null && navCard.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) navCard.getLayoutParams();
                    int desiredBottom = (int) (12 * getResources().getDisplayMetrics().density) + lastInsetBottom;
                    if (lp.bottomMargin != desiredBottom) {
                        lp.bottomMargin = desiredBottom;
                        navCard.setLayoutParams(lp);
                    }
                }

                sfwAdapter.setSystemInsets(lastInsetLeft, lastInsetRight, lastInsetBottom);
                nsfwAdapter.setSystemInsets(lastInsetLeft, lastInsetRight, lastInsetBottom);
                subscribedAdapter.setSystemInsets(lastInsetLeft, lastInsetRight, lastInsetBottom);
                return insets;
            });
        }

        viewPager.setOrientation(ViewPager2.ORIENTATION_VERTICAL);
        viewPager.setAdapter(sfwAdapter);

        // Mode selector dropdown
        modeSelectorContainer.setOnClickListener(v -> showModePopup());

        // Sort selector bottom sheet
        sortSelectorContainer.setOnClickListener(v -> showSortPopup());

        // Page-change callback
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                ReelsAdapter currentAdapter = getCurrentAdapter();

                if (currentMode == MODE_NSFW)             nsfwPosition = position;
                else if (currentMode == MODE_SUBSCRIBED)  subscribedPosition = position;
                else                                       sfwPosition = position;

                currentAdapter.playVideoAt(position);

                // Apply landscape mode for current video
                detectAndApplyLandscapeMode(currentAdapter, position);

                // Auto-advance: attach listener to jump when video ends
                if (autoAdvance) attachAutoAdvanceListener(currentAdapter, position);

                if (position >= currentAdapter.getItemCount() - 5 && !modeLoading[currentMode]) {
                    fetchVideos();
                }

                // Dwell timer → mark as seen
                if (dwellRunnable != null) dwellHandler.removeCallbacks(dwellRunnable);
                currentPosition = position;
                dwellRunnable = () -> {
                    if (currentPosition == position) {
                        Post p = currentAdapter.getPostAt(position);
                        if (p != null) {
                            SeenPostsManager.markSeen(mSharedPreferences, p.getId(), REELS_NAMESPACE);
                        }
                    }
                };
                dwellHandler.postDelayed(dwellRunnable, DWELL_TIME_MS);
            }
        });

        // Initialize bottom app bar
        showBottomAppBar = mSharedPreferences.getBoolean(SharedPreferencesUtils.BOTTOM_APP_BAR_KEY, false);
        navigationWrapper = new NavigationWrapper(findViewById(R.id.bottom_app_bar_bottom_app_bar), findViewById(R.id.linear_layout_bottom_app_bar),
                findViewById(R.id.option_1_bottom_app_bar), findViewById(R.id.option_2_bottom_app_bar),
                findViewById(R.id.option_3_bottom_app_bar), findViewById(R.id.option_4_bottom_app_bar),
                findViewById(R.id.fab_main_activity), findViewById(R.id.navigation_rail), mCustomThemeWrapper, showBottomAppBar);

        if (showBottomAppBar) {
            View navCard = findViewById(R.id.reels_bottom_nav_card);
            if (navCard != null) navCard.setVisibility(View.VISIBLE);

            if (navigationWrapper.bottomAppBar != null) {
                navigationWrapper.bottomAppBar.setBackgroundTint(android.content.res.ColorStateList.valueOf(android.graphics.Color.BLACK));
            }

            sfwAdapter.setShowBottomNav(true);
            nsfwAdapter.setShowBottomNav(true);
            subscribedAdapter.setShowBottomNav(true);

            String prefsPrefix = Account.ANONYMOUS_ACCOUNT.equals(accountName) ? Account.ANONYMOUS_ACCOUNT : "";
            int optionCount = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_COUNT, 4);
            int option1 = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_1, SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SUBSCRIPTIONS);
            int option2 = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_2, SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REELS);

            if (optionCount == 2) {
                navigationWrapper.bindOptionDrawableResource(getBottomAppBarOptionDrawableResource(option1), getBottomAppBarOptionDrawableResource(option2));
                navigationWrapper.bindOptions(option1, option2);
                navigationWrapper.option2BottomAppBar.setOnClickListener(view -> bottomAppBarOptionAction(option1));
                navigationWrapper.option4BottomAppBar.setOnClickListener(view -> bottomAppBarOptionAction(option2));
                setBottomAppBarContentDescription(navigationWrapper.option2BottomAppBar, option1);
                setBottomAppBarContentDescription(navigationWrapper.option4BottomAppBar, option2);
            } else {
                int option3 = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_3, Account.ANONYMOUS_ACCOUNT.equals(accountName) ? SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REFRESH : SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_INBOX);
                int option4 = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_4, Account.ANONYMOUS_ACCOUNT.equals(accountName) ? SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_CHANGE_SORT_TYPE : SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_PROFILE);

                navigationWrapper.bindOptionDrawableResource(getBottomAppBarOptionDrawableResource(option1),
                        getBottomAppBarOptionDrawableResource(option2), getBottomAppBarOptionDrawableResource(option3),
                        getBottomAppBarOptionDrawableResource(option4));
                navigationWrapper.bindOptions(option1, option2, option3, option4);

                navigationWrapper.option1BottomAppBar.setOnClickListener(view -> bottomAppBarOptionAction(option1));
                navigationWrapper.option2BottomAppBar.setOnClickListener(view -> bottomAppBarOptionAction(option2));
                navigationWrapper.option3BottomAppBar.setOnClickListener(view -> bottomAppBarOptionAction(option3));
                navigationWrapper.option4BottomAppBar.setOnClickListener(view -> bottomAppBarOptionAction(option4));

                setBottomAppBarContentDescription(navigationWrapper.option1BottomAppBar, option1);
                setBottomAppBarContentDescription(navigationWrapper.option2BottomAppBar, option2);
                setBottomAppBarContentDescription(navigationWrapper.option3BottomAppBar, option3);
                setBottomAppBarContentDescription(navigationWrapper.option4BottomAppBar, option4);
            }

            ImageView optionCenter = findViewById(R.id.option_center_bottom_app_bar);
            if (optionCenter != null) {
                optionCenter.setVisibility(View.VISIBLE);
                optionCenter.setImageResource(R.drawable.ic_home_day_night_24dp);
                optionCenter.setColorFilter(android.graphics.Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
                optionCenter.setContentDescription(getString(R.string.content_description_home));
                optionCenter.setOnClickListener(v -> {
                    Intent intent = new Intent(ReelsActivity.this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                    finish();
                });
            }
        }

        if (savedInstanceState == null) {
            fetchVideos();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Settings helpers
    // ─────────────────────────────────────────────────────────────────────

    private void applySettingsFromPrefs() {
        landscapeMode = mSharedPreferences.getInt(
                ReelsSettingsActivity.PREF_LANDSCAPE_MODE,
                ReelsSettingsActivity.LANDSCAPE_AUTOROTATE);
        preferHd    = mSharedPreferences.getBoolean(ReelsSettingsActivity.PREF_QUALITY_HD, true);
        autoAdvance = mSharedPreferences.getBoolean(ReelsSettingsActivity.PREF_AUTO_ADVANCE, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Re-read settings in case the user changed them in ReelsSettingsActivity
        applySettingsFromPrefs();
        // Rebuild NSFW category deck on next fetch in case categories were edited in settings
        if (currentMode == MODE_NSFW) {
            activeCategoryKey = null;
        }
        // Re-apply landscape mode and live settings UI to the currently visible video
        ReelsAdapter currentAdapter = getCurrentAdapter();
        int pos = getCurrentPosition();
        if (currentAdapter != null) {
            currentAdapter.refreshSettingsUI();
            if (currentAdapter.getItemCount() > 0) {
                detectAndApplyLandscapeMode(currentAdapter, pos);
            }
            currentAdapter.resumeCurrentPlayer();
        }
    }

    /**
     * Called whenever a new video page is shown. Applies the user's chosen
     * landscape mode: Default (nothing), Autorotate (seamless rotation),
     * or Fill (zoom-crop in portrait).
     */
    private void detectAndApplyLandscapeMode(ReelsAdapter adapter, int position) {
        if (landscapeRunnable != null) {
            landscapeHandler.removeCallbacks(landscapeRunnable);
        }
        final int targetMode = currentMode;
        landscapeRunnable = () -> {
            if (isFinishing() || isDestroyed() || currentMode != targetMode) return;
            Post post = adapter.getPostAt(position);
            if (post == null) return;

            int width = 0, height = 0;
            int[] detected = detectedVideoDimensions.get(post.getId());
            if (detected != null && detected[0] > 0 && detected[1] > 0) {
                width = detected[0];
                height = detected[1];
            } else {
                java.util.ArrayList<Post.Preview> previews = post.getPreviews();
                if (previews != null && !previews.isEmpty()) {
                    width  = previews.get(0).getPreviewWidth();
                    height = previews.get(0).getPreviewHeight();
                }
            }
            boolean isLandscapeVideo = (width > 0 && height > 0 && width > height);

            switch (landscapeMode) {
                case ReelsSettingsActivity.LANDSCAPE_AUTOROTATE:
                    adapter.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT, position);
                    rotateToOrientation(isLandscapeVideo);
                    break;

                case ReelsSettingsActivity.LANDSCAPE_FILLIN:
                    rotateToOrientation(false);
                    adapter.setResizeMode(
                            isLandscapeVideo
                                    ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    : AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
                            position);
                    break;

                case ReelsSettingsActivity.LANDSCAPE_DEFAULT:
                default:
                    rotateToOrientation(false);
                    adapter.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH, position);
                    break;
            }
        };
        landscapeHandler.postDelayed(landscapeRunnable, 150);
    }

    private void updateTopOverlayPadding(boolean isLandscape) {
        View topOverlay = findViewById(R.id.top_overlay_container);
        if (topOverlay != null) {
            float density = getResources().getDisplayMetrics().density;
            int topPadding;
            if (isLandscape) {
                topPadding = Math.max(lastInsetTop, (int) (24 * density));
            } else {
                int statusBarHeight = lastInsetTop;
                if (statusBarHeight <= 0) {
                    int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
                    if (resourceId > 0) {
                        statusBarHeight = getResources().getDimensionPixelSize(resourceId);
                    } else {
                        statusBarHeight = (int) (32 * density);
                    }
                }
                topPadding = statusBarHeight + (int) (6 * density);
            }
            int baseSide = (int) (16 * density);
            topOverlay.setPadding(baseSide + lastInsetLeft, topPadding, baseSide + lastInsetRight, topOverlay.getPaddingBottom());
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        boolean isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE;
        updateTopOverlayPadding(isLandscape);
        View navCard = findViewById(R.id.reels_bottom_nav_card);
        if (navCard != null) {
            navCard.setVisibility((isLandscape || !showBottomAppBar) ? View.GONE : View.VISIBLE);
        } else if (navigationWrapper != null && navigationWrapper.bottomAppBar != null) {
            navigationWrapper.bottomAppBar.setVisibility((isLandscape || !showBottomAppBar) ? View.GONE : View.VISIBLE);
        }
        ReelsAdapter currentAdapter = getCurrentAdapter();
        if (currentAdapter != null) {
            currentAdapter.refreshLayoutMetrics();
        }
    }

    /**
     * Rotates the screen to the given orientation.
     */
    private void rotateToOrientation(boolean landscape) {
        View navCard = findViewById(R.id.reels_bottom_nav_card);
        if (navCard != null) {
            navCard.setVisibility((landscape || !showBottomAppBar) ? View.GONE : View.VISIBLE);
        } else if (navigationWrapper != null && navigationWrapper.bottomAppBar != null) {
            navigationWrapper.bottomAppBar.setVisibility((landscape || !showBottomAppBar) ? View.GONE : View.VISIBLE);
        }

        int target = landscape
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;

        int currentOrientation = getResources().getConfiguration().orientation;
        boolean alreadyLandscape = (currentOrientation == Configuration.ORIENTATION_LANDSCAPE);
        if (landscape == alreadyLandscape) return;

        getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        setRequestedOrientation(target);

        if (touchUnlockRunnable != null) {
            landscapeHandler.removeCallbacks(touchUnlockRunnable);
        }
        touchUnlockRunnable = () -> {
            if (!isFinishing() && !isDestroyed()) {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            }
        };
        landscapeHandler.postDelayed(touchUnlockRunnable, 250);
    }

    /**
     * Attach an auto-advance listener: when the video at [position] ends,
     * smoothly scroll to the next page.
     */
    private void attachAutoAdvanceListener(ReelsAdapter adapter, int position) {
        adapter.setAutoAdvanceListener(position, () -> {
            if (position + 1 < adapter.getItemCount()) {
                viewPager.setCurrentItem(position + 1, true);
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────
    // Mode selector popup
    // ─────────────────────────────────────────────────────────────────────

    private void showModePopup() {
        Context wrapper = new androidx.appcompat.view.ContextThemeWrapper(this, androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark);
        PopupMenu popup = new PopupMenu(wrapper, modeSelectorContainer);
        popup.getMenu().add(0, MODE_SFW,        0, "SFW");
        popup.getMenu().add(0, MODE_SUBSCRIBED, 1, "Subscribed");
        popup.getMenu().add(0, MODE_NSFW,       2, "NSFW");
        popup.setOnMenuItemClickListener(item -> {
            int newMode = item.getItemId();
            if (currentMode == newMode) return true;
            ReelsAdapter oldAdapter = getCurrentAdapter();
            boolean wasMuted = oldAdapter.isMuted();
            oldAdapter.releasePlayers();
            currentMode = newMode;
            updateModeUI();
            // Reset sort to HOT when switching modes (keeps it simple)
            currentSortType = SortType.Type.HOT;
            currentSortTime = null;
            updateSortUI();
            ReelsAdapter newAdapter = getCurrentAdapter();
            newAdapter.setMuted(wasMuted);
            int newPos = getCurrentPosition();
            viewPager.setAdapter(newAdapter);
            viewPager.setCurrentItem(newPos, false);
            if (newAdapter.getItemCount() == 0) {
                hideEmptyState();
                rotateToOrientation(false);
                fetchVideos();
            } else {
                hideEmptyState();
                newAdapter.playVideoAt(newPos);
                detectAndApplyLandscapeMode(newAdapter, newPos);
            }
            return true;
        });
        popup.show();
    }

    // ─────────────────────────────────────────────────────────────────────
    // Sort selector popup (two-step: type → time if needed)
    // ─────────────────────────────────────────────────────────────────────

    private void showSortPopup() {
        Context wrapper = new androidx.appcompat.view.ContextThemeWrapper(this, androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark);
        PopupMenu popup = new PopupMenu(wrapper, sortSelectorContainer);
        popup.getMenu().add(0, 0, 0, "Hot");
        popup.getMenu().add(0, 1, 1, "New");
        popup.getMenu().add(0, 2, 2, "Rising");
        popup.getMenu().add(0, 3, 3, "Top…");
        popup.getMenu().add(0, 4, 4, "Controversial…");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: applySortType(SortType.Type.HOT,          null);         return true;
                case 1: applySortType(SortType.Type.NEW,          null);         return true;
                case 2: applySortType(SortType.Type.RISING,       null);         return true;
                case 3: showTimePopup(SortType.Type.TOP);                        return true;
                case 4: showTimePopup(SortType.Type.CONTROVERSIAL);              return true;
                default: return false;
            }
        });
        popup.show();
    }

    private void showTimePopup(SortType.Type sortType) {
        Context wrapper = new androidx.appcompat.view.ContextThemeWrapper(this, androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark);
        PopupMenu popup = new PopupMenu(wrapper, sortSelectorContainer);
        popup.getMenu().add(0, 0, 0, "Past hour");
        popup.getMenu().add(0, 1, 1, "Past 24 hours");
        popup.getMenu().add(0, 2, 2, "Past week");
        popup.getMenu().add(0, 3, 3, "Past month");
        popup.getMenu().add(0, 4, 4, "Past year");
        popup.getMenu().add(0, 5, 5, "All time");
        popup.setOnMenuItemClickListener(item -> {
            SortType.Time time;
            switch (item.getItemId()) {
                case 0:  time = SortType.Time.HOUR;  break;
                case 1:  time = SortType.Time.DAY;   break;
                case 2:  time = SortType.Time.WEEK;  break;
                case 3:  time = SortType.Time.MONTH; break;
                case 4:  time = SortType.Time.YEAR;  break;
                default: time = SortType.Time.ALL;   break;
            }
            applySortType(sortType, time);
            return true;
        });
        popup.show();
    }

    private void applySortType(SortType.Type type, @Nullable SortType.Time time) {
        currentSortType = type;
        currentSortTime = time;
        updateSortUI();
        // Clear current adapter and re-fetch with new sort
        clearCurrentAdapter();
        fetchVideos();
    }

    // ─────────────────────────────────────────────────────────────────────
    // UI helpers
    // ─────────────────────────────────────────────────────────────────────

    private void showCategoryPopup() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_category_picker, null);
        dialog.setContentView(dialogView);

        EditText searchEditText = dialogView.findViewById(R.id.search_category_edit_text);
        RecyclerView recyclerView = dialogView.findViewById(R.id.categories_recycler_view);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        Map<String, List<String>> map = NsfwCategoryManager.loadCategories(this, mSharedPreferences);
        List<CategoryAdapter.CategoryItem> items = new ArrayList<>();
        items.add(new CategoryAdapter.CategoryItem("All NSFW", NsfwCategoryManager.getAllSubreddits(map).size()));

        for (Map.Entry<String, List<String>> entry : map.entrySet()) {
            items.add(new CategoryAdapter.CategoryItem(entry.getKey(), entry.getValue().size()));
        }

        CategoryAdapter adapter = new CategoryAdapter(items, categoryName -> {
            dialog.dismiss();
            mSharedPreferences.edit().putString(NsfwCategoryManager.PREF_SELECTED_CATEGORY_NAME, categoryName).apply();
            updateModeUI();
            clearCurrentAdapter();
            fetchVideos();
        });

        recyclerView.setAdapter(adapter);

        searchEditText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                adapter.filter(s != null ? s.toString() : "");
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        dialog.show();
    }

    private void updateModeUI() {
        if (currentMode == MODE_NSFW) {
            currentModeTextView.setText("NSFW");
            if (lockedSubreddit == null) {
                categorySelectorContainer.setVisibility(View.VISIBLE);
                String selectedCategory = mSharedPreferences.getString(NsfwCategoryManager.PREF_SELECTED_CATEGORY_NAME, "All NSFW");
                categoryTextView.setText(selectedCategory);
            }
        } else {
            if (currentMode == MODE_SUBSCRIBED) currentModeTextView.setText("Subscribed");
            else currentModeTextView.setText("SFW");
            categorySelectorContainer.setVisibility(View.GONE);
        }
    }



    private void updateSortUI() {
        String label = currentSortType.fullName;
        if (currentSortTime != null) label += " · " + currentSortTime.fullName;
        sortTypeTextView.setText(label);
    }

    private ReelsAdapter getCurrentAdapter() {
        if (currentMode == MODE_NSFW)            return nsfwAdapter;
        if (currentMode == MODE_SUBSCRIBED)      return subscribedAdapter;
        return sfwAdapter;
    }

    private int getCurrentPosition() {
        if (currentMode == MODE_NSFW)            return nsfwPosition;
        if (currentMode == MODE_SUBSCRIBED)      return subscribedPosition;
        return sfwPosition;
    }

    private Set<String> getPostIdSetForMode(int mode) {
        if (mode == MODE_NSFW) return nsfwPostIds;
        if (mode == MODE_SUBSCRIBED) return subscribedPostIds;
        return sfwPostIds;
    }

    private ReelsAdapter getAdapterForMode(int mode) {
        if (mode == MODE_NSFW) return nsfwAdapter;
        if (mode == MODE_SUBSCRIBED) return subscribedAdapter;
        return sfwAdapter;
    }

    private void clearCurrentAdapter() {
        fetchGeneration[currentMode]++;
        modeLoading[currentMode] = false;
        emptyPageStreak[currentMode] = 0;
        getPostIdSetForMode(currentMode).clear();
        getCurrentAdapter().clear();
        if (currentMode == MODE_NSFW) {
            nsfwAfter = null;
            nsfwPosition = 0;
        } else if (currentMode == MODE_SUBSCRIBED) {
            subscribedAfter = null;
            subscribedPosition = 0;
        } else {
            sfwAfter = null;
            sfwPosition = 0;
        }
        viewPager.setCurrentItem(0, false);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Interaction listener
    // ─────────────────────────────────────────────────────────────────────

    private ReelsAdapter.InteractionListener buildInteractionListener() {
        return new ReelsAdapter.InteractionListener() {
            @Override
            public boolean isLoggedIn() {
                String token = mCurrentAccountSharedPreferences.getString(SharedPreferencesUtils.ACCESS_TOKEN, null);
                return token != null && !Account.ANONYMOUS_ACCOUNT.equals(accountName);
            }

            @Override
            public void onLoginRequired() {
                Toast.makeText(ReelsActivity.this, R.string.login_first, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onUpvote(Post post, int position, int previousVoteType) {
                String token = mCurrentAccountSharedPreferences.getString(
                        SharedPreferencesUtils.ACCESS_TOKEN, null);
                if (token == null) return;
                final ReelsAdapter targetAdapter = getCurrentAdapter();
                SeenPostsManager.markSeen(mSharedPreferences, post.getId(), REELS_NAMESPACE);
                String dir = post.getVoteType() == 1 ? APIUtils.DIR_UPVOTE : APIUtils.DIR_UNVOTE;
                VoteThing.voteThing(ReelsActivity.this, mOauthRetrofit, token,
                        new VoteThing.VoteThingListener() {
                            @Override public void onVoteThingSuccess(int p) {}
                            @Override public void onVoteThingFail(int p) {
                                targetAdapter.revertVote(p, previousVoteType);
                            }
                        }, post.getFullName(), dir, position);
            }

            @Override
            public void onDownvote(Post post, int position, int previousVoteType) {
                String token = mCurrentAccountSharedPreferences.getString(
                        SharedPreferencesUtils.ACCESS_TOKEN, null);
                if (token == null) return;
                final ReelsAdapter targetAdapter = getCurrentAdapter();
                SeenPostsManager.markSeen(mSharedPreferences, post.getId(), REELS_NAMESPACE);
                String dir = post.getVoteType() == -1 ? APIUtils.DIR_DOWNVOTE : APIUtils.DIR_UNVOTE;
                VoteThing.voteThing(ReelsActivity.this, mOauthRetrofit, token,
                        new VoteThing.VoteThingListener() {
                            @Override public void onVoteThingSuccess(int p) {}
                            @Override public void onVoteThingFail(int p) {
                                targetAdapter.revertVote(p, previousVoteType);
                            }
                        }, post.getFullName(), dir, position);
            }

            @Override
            public void onComments(Post post) {
                openPostDetail(post);
            }

            @Override
            public void onSave(Post post, int position, boolean previousSaved) {
                String token = mCurrentAccountSharedPreferences.getString(
                        SharedPreferencesUtils.ACCESS_TOKEN, null);
                if (token == null) return;
                final ReelsAdapter targetAdapter = getCurrentAdapter();
                SeenPostsManager.markSeen(mSharedPreferences, post.getId(), REELS_NAMESPACE);
                SaveThing.SaveThingListener saveListener = new SaveThing.SaveThingListener() {
                    @Override public void success() {}
                    @Override public void failed() {
                        targetAdapter.revertSave(position, previousSaved);
                    }
                };
                if (post.isSaved()) {
                    SaveThing.saveThing(mOauthRetrofit, token, post.getFullName(), saveListener);
                } else {
                    SaveThing.unsaveThing(mOauthRetrofit, token, post.getFullName(), saveListener);
                }
            }

            @Override
            public void onShare(Post post) {
                SeenPostsManager.markSeen(mSharedPreferences, post.getId(), REELS_NAMESPACE);
                Bundle bundle = new Bundle();
                bundle.putString(ShareBottomSheetFragment.EXTRA_POST_LINK, post.getPermalink());
                bundle.putInt(ShareBottomSheetFragment.EXTRA_MEDIA_TYPE, post.getPostType());
                if (post.getPostType() == Post.VIDEO_TYPE) {
                    String mediaLink = post.getVideoDownloadUrl() != null ? post.getVideoDownloadUrl() : post.getVideoUrl();
                    if (mediaLink != null) {
                        bundle.putString(ShareBottomSheetFragment.EXTRA_MEDIA_LINK, mediaLink);
                    }
                } else if (post.getPostType() == Post.GIF_TYPE) {
                    String mediaLink = post.getMp4Variant() != null ? post.getMp4Variant() : post.getUrl();
                    if (mediaLink != null) {
                        bundle.putString(ShareBottomSheetFragment.EXTRA_MEDIA_LINK, mediaLink);
                    }
                }
                bundle.putParcelable(ShareBottomSheetFragment.EXTRA_POST, post);
                ShareBottomSheetFragment shareBottomSheetFragment = new ShareBottomSheetFragment();
                shareBottomSheetFragment.setArguments(bundle);
                shareBottomSheetFragment.show(getSupportFragmentManager(), shareBottomSheetFragment.getTag());
            }

            @Override
            public void onDownload(Post post, int position) {
                SeenPostsManager.markSeen(mSharedPreferences, post.getId(), REELS_NAMESPACE);
                requestPermissionAndDownload(post);
            }

            @Override
            public void onOpenPost(Post post) {
                SeenPostsManager.markSeen(mSharedPreferences, post.getId(), REELS_NAMESPACE);
                openPostDetail(post);
            }

            @Override
            public void onSubredditClick(String subredditName) {
                Intent intent = new Intent(ReelsActivity.this, ViewSubredditDetailActivity.class);
                intent.putExtra(ViewSubredditDetailActivity.EXTRA_SUBREDDIT_NAME_KEY, subredditName);
                startActivity(intent);
            }

            @Override
            public void onVideoSizeDetected(int position, int width, int height) {
                ReelsAdapter adapter = getCurrentAdapter();
                Post post = adapter.getPostAt(position);
                if (post != null) {
                    detectedVideoDimensions.put(post.getId(), new int[]{width, height});
                    if (position == getCurrentPosition()) {
                        detectAndApplyLandscapeMode(adapter, position);
                    }
                }
            }

            @Override
            public void onVideoPlaybackFailed(Post post, int position) {
                if (position == getCurrentPosition()) {
                    Toast.makeText(ReelsActivity.this, "Unable to play this video", Toast.LENGTH_SHORT).show();
                }
            }
        };
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onPostUpdateEvent(PostUpdateEventToPostList event) {
        if (event != null && event.post != null) {
            if (sfwAdapter != null) sfwAdapter.syncUpdatedPost(event.post);
            if (nsfwAdapter != null) nsfwAdapter.syncUpdatedPost(event.post);
            if (subscribedAdapter != null) subscribedAdapter.syncUpdatedPost(event.post);
        }
    }

    private void openPostDetail(Post post) {
        Intent intent = new Intent(this, ViewPostDetailActivity.class);
        intent.putExtra(ViewPostDetailActivity.EXTRA_POST_DATA, post);
        startActivity(intent);
        // Slide in from the right — natural "swipe left → open post" feel
        overridePendingTransition(R.anim.enter_from_right, R.anim.exit_to_left);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Fetch videos
    // ─────────────────────────────────────────────────────────────────────

    private void showEmptyState(String title, String subtitle) {
        if (emptyStateContainer != null) {
            if (emptyTitleText != null) emptyTitleText.setText(title);
            if (emptySubtitleText != null) emptySubtitleText.setText(subtitle);
            emptyStateContainer.setVisibility(View.VISIBLE);
        }
    }

    private void hideEmptyState() {
        if (emptyStateContainer != null) {
            emptyStateContainer.setVisibility(View.GONE);
        }
    }

    private void requestPermissionAndDownload(Post post) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                pendingDownloadPost = post;
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                        PERMISSION_REQUEST_WRITE_EXTERNAL_STORAGE);
                return;
            }
        }
        downloadPost(post);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_WRITE_EXTERNAL_STORAGE && grantResults.length > 0) {
            if (grantResults[0] == PackageManager.PERMISSION_GRANTED && pendingDownloadPost != null) {
                downloadPost(pendingDownloadPost);
            } else if (grantResults[0] == PackageManager.PERMISSION_DENIED) {
                Toast.makeText(this, R.string.no_storage_permission, Toast.LENGTH_SHORT).show();
            }
            pendingDownloadPost = null;
        }
    }

    private void downloadPost(Post post) {
        String downloadLocation;
        if (post.isNSFW() && mSharedPreferences.getBoolean(SharedPreferencesUtils.SAVE_NSFW_MEDIA_IN_DIFFERENT_FOLDER, false)) {
            downloadLocation = mSharedPreferences.getString(SharedPreferencesUtils.NSFW_DOWNLOAD_LOCATION, "");
        } else {
            downloadLocation = mSharedPreferences.getString(SharedPreferencesUtils.VIDEO_DOWNLOAD_LOCATION, "");
        }

        if (downloadLocation == null || downloadLocation.isEmpty()) {
            Toast.makeText(this, R.string.download_location_not_set, Toast.LENGTH_SHORT).show();
            return;
        }

        String fileName = MediaFileNameUtils.getDownloadFileName(post, 0);

        if (!post.isNormalVideo() || post.isTumblr()) {
            JobInfo jobInfo = DownloadMediaService.constructJobInfo(this, 5000000, post, 0);
            JobScheduler scheduler = (JobScheduler) getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler != null) scheduler.schedule(jobInfo);
        } else {
            PersistableBundle extras = new PersistableBundle();
            String dlUrl = post.getVideoDownloadUrl() != null ? post.getVideoDownloadUrl() : post.getVideoUrl();
            extras.putString(DownloadRedditVideoService.EXTRA_VIDEO_URL, dlUrl != null ? dlUrl : "");
            extras.putString(DownloadRedditVideoService.EXTRA_POST_ID, post.getId());
            extras.putString(DownloadRedditVideoService.EXTRA_SUBREDDIT, post.getSubredditName());
            extras.putInt(DownloadRedditVideoService.EXTRA_IS_NSFW, post.isNSFW() ? 1 : 0);
            extras.putString(DownloadRedditVideoService.EXTRA_FILE_NAME, fileName);

            JobInfo jobInfo = DownloadRedditVideoService.constructJobInfo(this, 5000000, extras);
            JobScheduler scheduler = (JobScheduler) getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler != null) scheduler.schedule(jobInfo);
        }
        Toast.makeText(this, R.string.download_started, Toast.LENGTH_SHORT).show();
    }

    private void fetchVideos() {
        final int capturedMode = currentMode;
        if (modeLoading[capturedMode]) return;
        modeLoading[capturedMode] = true;
        final int requestGen = fetchGeneration[capturedMode];
        if (capturedMode == currentMode) {
            hideEmptyState();
            progressBar.setVisibility(View.VISIBLE);
        }

        final boolean fetchSubscribed = (capturedMode == MODE_SUBSCRIBED);
        final String subreddit;

        if (lockedSubreddit != null) {
            subreddit = lockedSubreddit;
        } else if (!fetchSubscribed) {
            List<String> pool = new ArrayList<>();
            if (capturedMode == MODE_NSFW) {
                Map<String, List<String>> categoriesMap = NsfwCategoryManager.loadCategories(this, mSharedPreferences);
                String selectedCategory = mSharedPreferences.getString(NsfwCategoryManager.PREF_SELECTED_CATEGORY_NAME, "All NSFW");
                if (selectedCategory == null) selectedCategory = "All NSFW";

                // Re-initialize category deck if category changed or deck is empty
                if (!selectedCategory.equals(activeCategoryKey) || currentCategoryDeck.isEmpty()) {
                    activeCategoryKey = selectedCategory;
                    currentCategoryDeck.clear();
                    categoryCooldownSet.clear();

                    List<String> subs;
                    if (selectedCategory.equals("All NSFW") || !categoriesMap.containsKey(selectedCategory)) {
                        subs = NsfwCategoryManager.getAllSubreddits(categoriesMap);
                    } else {
                        subs = categoriesMap.get(selectedCategory);
                    }
                    if (subs != null && !subs.isEmpty()) {
                        currentCategoryDeck.addAll(subs);
                    } else {
                        Collections.addAll(currentCategoryDeck, NSFW_POOL);
                    }
                    Collections.shuffle(currentCategoryDeck);
                }

                // Pick subreddits not in cooldown
                List<String> available = new ArrayList<>();
                for (String sub : currentCategoryDeck) {
                    if (!categoryCooldownSet.contains(sub)) {
                        available.add(sub);
                    }
                }

                // If cooldown set has consumed most subreddits, reset cooldown for a new round
                if (available.size() < 20 && currentCategoryDeck.size() >= 20) {
                    categoryCooldownSet.clear();
                    available.clear();
                    available.addAll(currentCategoryDeck);
                    Collections.shuffle(available);
                } else if (available.isEmpty()) {
                    categoryCooldownSet.clear();
                    available.addAll(currentCategoryDeck);
                    Collections.shuffle(available);
                }

                int batchSize = Math.min(20, available.size());
                List<String> chosenBatch = available.subList(0, batchSize);
                categoryCooldownSet.addAll(chosenBatch);
                pool.addAll(chosenBatch);
            } else {
                Collections.addAll(pool, SFW_POOL);
                Collections.shuffle(pool);
            }

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < pool.size(); i++) {
                sb.append(pool.get(i));
                if (i < pool.size() - 1) sb.append("+");
            }
            subreddit = sb.toString();
        } else {
            subreddit = "popular"; // Fallback for anonymous subscribed feed
        }

        String currentAfter = capturedMode == MODE_NSFW ? nsfwAfter
                : (capturedMode == MODE_SUBSCRIBED ? subscribedAfter : sfwAfter);

        String acctName = mCurrentAccountSharedPreferences.getString(
                SharedPreferencesUtils.ACCOUNT_NAME, Account.ANONYMOUS_ACCOUNT);
        if (acctName == null) acctName = Account.ANONYMOUS_ACCOUNT;

        RedditAPI api = Account.ANONYMOUS_ACCOUNT.equals(acctName)
                ? mRetrofit.create(RedditAPI.class)
                : mOauthRetrofit.create(RedditAPI.class);

        final String finalAccountName  = acctName;
        final String finalSubreddit    = subreddit;
        final boolean hideSeenEnabled  = mSharedPreferences.getBoolean(PREF_HIDE_SEEN_REELS, false);
        final SortType.Type sortType   = currentSortType;
        final SortType.Time sortTime   = currentSortTime;
        final ReelsAdapter targetAdapter = getAdapterForMode(capturedMode);
        final Set<String> seenIdsSet   = getPostIdSetForMode(capturedMode);
        final int countBeforeAdd       = targetAdapter.getItemCount();

        Handler mainHandler = new Handler(Looper.getMainLooper());
        mExecutor.execute(() -> {
            try {
                retrofit2.Response<String> response;

                String token = mCurrentAccountSharedPreferences.getString(
                        SharedPreferencesUtils.ACCESS_TOKEN, null);
                Map<String, String> oauthHeaders = APIUtils.getOAuthHeader(token);

                if (fetchSubscribed && !Account.ANONYMOUS_ACCOUNT.equals(finalAccountName)) {
                    response = api.getBestPostsListenableFuture(
                            sortType, sortTime, currentAfter, oauthHeaders).get();
                } else if (!Account.ANONYMOUS_ACCOUNT.equals(finalAccountName)) {
                    response = api.getSubredditBestPostsOauthListenableFuture(
                            finalSubreddit, sortType, sortTime, currentAfter, 100,
                            APIUtils.getOAuthHeader(token)).get();
                } else {
                    response = api.getSubredditBestPostsListenableFuture(
                            finalSubreddit, sortType, sortTime, currentAfter, 100).get();
                }

                if (response != null && response.isSuccessful() && response.body() != null) {
                    PostFilter filter = new PostFilter();
                    filter.allowNSFW        = true;
                    filter.containVideoType = true;
                    filter.containGifType   = true;
                    filter.containTextType  = false;
                    filter.containImageType = false;
                    filter.containLinkType  = false;
                    filter.containGalleryType = false;

                    ReadPostsListInterface readList = NullReadPostsList.getInstance();
                    LinkedHashSet<Post> posts = ParsePost.parsePostsSync(response.body(), -1, filter, readList);
                    String newAfter = ParsePost.getLastItem(response.body());

                    List<Post> finalVideos = new ArrayList<>();
                    if (posts != null) {
                        Map<String, Integer> subCounts = new HashMap<>();
                        List<Post> validVideos = new ArrayList<>();
                        for (Post p : posts) {
                            if (p.getPostType() != Post.VIDEO_TYPE && p.getPostType() != Post.GIF_TYPE) continue;
                            if (p.getPostType() == Post.GIF_TYPE && (p.getMp4Variant() == null || p.getMp4Variant().isEmpty())) continue;

                            // In subreddit-locked (immersive) mode, skip the SFW/NSFW filter
                            if (lockedSubreddit == null) {
                                // NSFW mode: only NSFW posts
                                if (capturedMode == MODE_NSFW && !p.isNSFW()) continue;
                                // SFW mode: no NSFW posts
                                if (capturedMode == MODE_SFW && p.isNSFW()) continue;
                                // Subscribed mode: respect per-account NSFW setting
                                if (capturedMode == MODE_SUBSCRIBED && p.isNSFW()) {
                                    SharedPreferences nsfwPrefs = getSharedPreferences(
                                            SharedPreferencesUtils.NSFW_AND_SPOILER_SHARED_PREFERENCES_FILE,
                                            MODE_PRIVATE);
                                    String nsfwKey = (Account.ANONYMOUS_ACCOUNT.equals(finalAccountName) ? "" : finalAccountName)
                                            + SharedPreferencesUtils.NSFW_BASE;
                                    boolean nsfwAllowed = nsfwPrefs.getBoolean(nsfwKey, false);
                                    if (!nsfwAllowed) continue;
                                }
                            }

                            // Hide-seen filter
                            if (hideSeenEnabled &&
                                    SeenPostsManager.hasSeen(mSharedPreferences, p.getId(), REELS_NAMESPACE)) continue;

                            // Deduplicate within current mode session
                            if (!seenIdsSet.add(p.getId())) continue;

                            // Subreddit dominance limiter
                            String sub = p.getSubredditName() != null ? p.getSubredditName().toLowerCase() : "unknown";
                            Integer existingCount = subCounts.get(sub);
                            int count = existingCount != null ? existingCount : 0;
                            if (count < 5) {
                                subCounts.put(sub, count + 1);
                                validVideos.add(p);
                            }
                        }

                        // TRUE RANDOM SHUFFLE
                        Collections.shuffle(validVideos);
                        finalVideos.addAll(validVideos);
                    }

                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed() || requestGen != fetchGeneration[capturedMode]) {
                            return;
                        }
                        // Store pagination cursor only for matching generation
                        if (capturedMode == MODE_NSFW)            nsfwAfter = newAfter;
                        else if (capturedMode == MODE_SUBSCRIBED) subscribedAfter = newAfter;
                        else                                       sfwAfter = newAfter;

                        targetAdapter.addPosts(finalVideos);
                        modeLoading[capturedMode] = false;
                        if (capturedMode == currentMode) {
                            progressBar.setVisibility(View.GONE);
                        }

                        if (finalVideos.isEmpty()) {
                            emptyPageStreak[capturedMode]++;
                            if (newAfter != null && emptyPageStreak[capturedMode] < MAX_EMPTY_PAGE_FETCHES) {
                                fetchVideos();
                            } else if (targetAdapter.getItemCount() == 0 && capturedMode == currentMode) {
                                showEmptyState("No videos found", "Try switching modes, changing sort, or tapping retry");
                            }
                        } else {
                            emptyPageStreak[capturedMode] = 0;
                            if (capturedMode == currentMode) {
                                hideEmptyState();
                            }
                            if (countBeforeAdd == 0 && capturedMode == currentMode) {
                                targetAdapter.playVideoAt(0);
                                detectAndApplyLandscapeMode(targetAdapter, 0);
                            }
                        }
                    });

                } else {
                    mainHandler.post(() -> {
                        if (requestGen == fetchGeneration[capturedMode]) {
                            modeLoading[capturedMode] = false;
                            if (capturedMode == currentMode) {
                                progressBar.setVisibility(View.GONE);
                                if (targetAdapter.getItemCount() == 0) {
                                    showEmptyState("Couldn't load videos", "Check your connection and tap retry");
                                }
                            }
                        }
                    });
                }
            } catch (Exception e) {
                e.printStackTrace();
                mainHandler.post(() -> {
                    if (requestGen == fetchGeneration[capturedMode]) {
                        modeLoading[capturedMode] = false;
                        if (capturedMode == currentMode) {
                            progressBar.setVisibility(View.GONE);
                            if (targetAdapter.getItemCount() == 0) {
                                showEmptyState("Couldn't load videos", "Check your connection and tap retry");
                            }
                        }
                    }
                });
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ─────────────────────────────────────────────────────────────────────

    @Override
    protected void onPause() {
        super.onPause();
        if (landscapeRunnable != null) landscapeHandler.removeCallbacks(landscapeRunnable);
        if (touchUnlockRunnable != null) {
            landscapeHandler.removeCallbacks(touchUnlockRunnable);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        }
        ReelsAdapter current = getCurrentAdapter();
        if (current != null) current.pauseCurrentPlayer();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        EventBus.getDefault().unregister(this);
        if (dwellRunnable != null) dwellHandler.removeCallbacks(dwellRunnable);
        if (landscapeRunnable != null) landscapeHandler.removeCallbacks(landscapeRunnable);
        if (touchUnlockRunnable != null) landscapeHandler.removeCallbacks(touchUnlockRunnable);
        if (sfwAdapter        != null) sfwAdapter.releasePlayers();
        if (subscribedAdapter != null) subscribedAdapter.releasePlayers();
        if (nsfwAdapter       != null) nsfwAdapter.releasePlayers();
    }

    // ─────────────────────────────────────────────────────────────────────
    // BaseActivity abstract implementations
    // ─────────────────────────────────────────────────────────────────────

    @Override
    public SharedPreferences getDefaultSharedPreferences() {
        return mSharedPreferences;
    }

    @Override
    public SharedPreferences getCurrentAccountSharedPreferences() {
        return mCurrentAccountSharedPreferences;
    }

    @Override
    public CustomThemeWrapper getCustomThemeWrapper() {
        return mCustomThemeWrapper;
    }

    @Override
    protected void applyCustomTheme() {
        // Fullscreen immersive — no theme chrome needed
    }
    private int getBottomAppBarOptionDrawableResource(int option) {
        switch (option) {
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SUBSCRIPTIONS: return R.drawable.ic_subscriptions_bottom_app_bar_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_MULTIREDDITS: return R.drawable.ic_multi_reddit_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REELS: return R.drawable.ic_video_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_INBOX: return R.drawable.ic_inbox_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_PROFILE: return R.drawable.ic_account_circle_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SUBMIT_POSTS: return R.drawable.ic_add_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REFRESH: return R.drawable.ic_refresh_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_CHANGE_SORT_TYPE: return R.drawable.ic_sort_toolbar_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_CHANGE_POST_LAYOUT: return R.drawable.ic_post_layout_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SEARCH: return R.drawable.ic_search_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_GO_TO_SUBREDDIT: return R.drawable.ic_subreddit_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_GO_TO_USER: return R.drawable.ic_user_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_HIDE_READ_POSTS: return R.drawable.ic_hide_read_posts_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_FILTER_POSTS: return R.drawable.ic_filter_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_UPVOTED: return R.drawable.ic_arrow_upward_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_DOWNVOTED: return R.drawable.ic_arrow_downward_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_HIDDEN: return R.drawable.ic_lock_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SAVED: return R.drawable.ic_bookmarks_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SHOW_THUMBNAIL_ON_THE_LEFT: return R.drawable.ic_thumbnail_left_day_night_24dp;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_GO_TO_TOP:
            default: return R.drawable.ic_keyboard_double_arrow_up_day_night_24dp;
        }
    }

    private void setBottomAppBarContentDescription(View view, int option) {
        switch (option) {
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SUBSCRIPTIONS:
                view.setContentDescription(getString(R.string.content_description_subscriptions));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_INBOX:
                view.setContentDescription(getString(R.string.content_description_inbox));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_PROFILE:
                view.setContentDescription(getString(R.string.content_description_profile));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_MULTIREDDITS:
                view.setContentDescription(getString(R.string.content_description_multireddits));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REELS:
                view.setContentDescription(getString(R.string.reels));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SUBMIT_POSTS:
                view.setContentDescription(getString(R.string.content_description_submit_post));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REFRESH:
                view.setContentDescription(getString(R.string.content_description_refresh));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_CHANGE_SORT_TYPE:
                view.setContentDescription(getString(R.string.content_description_change_sort_type));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_CHANGE_POST_LAYOUT:
                view.setContentDescription(getString(R.string.content_description_change_post_layout));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SEARCH:
                view.setContentDescription(getString(R.string.content_description_search));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_GO_TO_SUBREDDIT:
                view.setContentDescription(getString(R.string.content_description_go_to_subreddit));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_GO_TO_USER:
                view.setContentDescription(getString(R.string.content_description_go_to_user));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_HIDE_READ_POSTS:
                view.setContentDescription(getString(R.string.content_description_hide_read_posts));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_FILTER_POSTS:
                view.setContentDescription(getString(R.string.content_description_filter_posts));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_UPVOTED:
                view.setContentDescription(getString(R.string.content_description_upvoted));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_DOWNVOTED:
                view.setContentDescription(getString(R.string.content_description_downvoted));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_HIDDEN:
                view.setContentDescription(getString(R.string.content_description_hidden));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SAVED:
                view.setContentDescription(getString(R.string.content_description_saved));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SHOW_THUMBNAIL_ON_THE_LEFT:
                view.setContentDescription(getString(R.string.bottom_app_bar_option_toggle_thumbnail_side));
                break;
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_GO_TO_TOP:
            default:
                view.setContentDescription(getString(R.string.content_description_go_to_top));
                break;
        }
    }

    private void bottomAppBarOptionAction(int option) {
        boolean isAnonymous = Account.ANONYMOUS_ACCOUNT.equals(accountName);
        switch (option) {
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SUBSCRIPTIONS: {
                Intent intent = new Intent(this, SubscribedThingListingActivity.class);
                startActivity(intent);
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_MULTIREDDITS: {
                Intent intent = new Intent(this, SubscribedThingListingActivity.class);
                intent.putExtra(SubscribedThingListingActivity.EXTRA_SHOW_MULTIREDDITS, true);
                startActivity(intent);
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REELS: {
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_INBOX: {
                if (isAnonymous) {
                    Toast.makeText(this, R.string.login_first, Toast.LENGTH_SHORT).show();
                    break;
                }
                startActivity(new Intent(this, InboxActivity.class));
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_PROFILE: {
                if (isAnonymous) {
                    Toast.makeText(this, R.string.login_first, Toast.LENGTH_SHORT).show();
                    break;
                }
                Intent intent = new Intent(this, ViewUserDetailActivity.class);
                intent.putExtra(ViewUserDetailActivity.EXTRA_USER_NAME_KEY, accountName);
                startActivity(intent);
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SUBMIT_POSTS: {
                if (isAnonymous) {
                    Toast.makeText(this, R.string.login_first, Toast.LENGTH_SHORT).show();
                    break;
                }
                PostTypeBottomSheetFragment postTypeBottomSheetFragment = new PostTypeBottomSheetFragment();
                postTypeBottomSheetFragment.show(getSupportFragmentManager(), postTypeBottomSheetFragment.getTag());
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REFRESH: {
                clearCurrentAdapter();
                fetchVideos();
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_CHANGE_SORT_TYPE: {
                showSortPopup();
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SEARCH:
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_GO_TO_SUBREDDIT:
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_GO_TO_USER: {
                startActivity(new Intent(this, SearchActivity.class));
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_UPVOTED: {
                if (isAnonymous) {
                    Toast.makeText(this, R.string.login_first, Toast.LENGTH_SHORT).show();
                    break;
                }
                Intent intent = new Intent(this, AccountPostsActivity.class);
                intent.putExtra(AccountPostsActivity.EXTRA_USER_WHERE, PostPagingSource.USER_WHERE_UPVOTED);
                startActivity(intent);
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_DOWNVOTED: {
                if (isAnonymous) {
                    Toast.makeText(this, R.string.login_first, Toast.LENGTH_SHORT).show();
                    break;
                }
                Intent intent = new Intent(this, AccountPostsActivity.class);
                intent.putExtra(AccountPostsActivity.EXTRA_USER_WHERE, PostPagingSource.USER_WHERE_DOWNVOTED);
                startActivity(intent);
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_HIDDEN: {
                if (isAnonymous) {
                    Toast.makeText(this, R.string.login_first, Toast.LENGTH_SHORT).show();
                    break;
                }
                Intent intent = new Intent(this, AccountPostsActivity.class);
                intent.putExtra(AccountPostsActivity.EXTRA_USER_WHERE, PostPagingSource.USER_WHERE_HIDDEN);
                startActivity(intent);
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SAVED: {
                if (isAnonymous) {
                    Toast.makeText(this, R.string.login_first, Toast.LENGTH_SHORT).show();
                    break;
                }
                startActivity(new Intent(ReelsActivity.this, AccountSavedThingActivity.class));
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SHOW_THUMBNAIL_ON_THE_LEFT: {
                boolean newValue = !mSharedPreferences.getBoolean(SharedPreferencesUtils.SHOW_THUMBNAIL_ON_THE_LEFT_IN_COMPACT_LAYOUT, false);
                mSharedPreferences.edit().putBoolean(SharedPreferencesUtils.SHOW_THUMBNAIL_ON_THE_LEFT_IN_COMPACT_LAYOUT, newValue).apply();
                EventBus.getDefault().post(new ShowThumbnailOnTheLeftInCompactLayoutEvent(newValue));
                break;
            }
            case SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_GO_TO_TOP:
            default: {
                if (getCurrentAdapter().getItemCount() > 0) {
                    viewPager.setCurrentItem(0, true);
                }
                break;
            }
        }
    }

}
