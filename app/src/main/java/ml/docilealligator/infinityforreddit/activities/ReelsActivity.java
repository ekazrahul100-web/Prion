package ml.docilealligator.infinityforreddit.activities;

import android.Manifest;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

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
import ml.docilealligator.infinityforreddit.adapters.CategoryAdapter;
import ml.docilealligator.infinityforreddit.adapters.ReelsAdapter;
import ml.docilealligator.infinityforreddit.apis.RedditAPI;
import ml.docilealligator.infinityforreddit.apis.StreamableAPI;
import ml.docilealligator.infinityforreddit.bottomsheetfragments.PostTypeBottomSheetFragment;
import ml.docilealligator.infinityforreddit.bottomsheetfragments.ShareBottomSheetFragment;
import ml.docilealligator.infinityforreddit.customtheme.CustomThemeWrapper;
import ml.docilealligator.infinityforreddit.events.PostUpdateEventToPostList;
import ml.docilealligator.infinityforreddit.events.ShowThumbnailOnTheLeftInCompactLayoutEvent;
import ml.docilealligator.infinityforreddit.post.ParsePost;
import ml.docilealligator.infinityforreddit.post.Post;
import ml.docilealligator.infinityforreddit.post.PostPagingSource;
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
import ml.docilealligator.infinityforreddit.utils.NsfwCategoryManager;
import ml.docilealligator.infinityforreddit.utils.ReelsEscalationManager;
import ml.docilealligator.infinityforreddit.utils.ReelsPreferencesManager;
import ml.docilealligator.infinityforreddit.utils.SeenPostsManager;
import ml.docilealligator.infinityforreddit.utils.SharedPreferencesUtils;
import okhttp3.OkHttpClient;
import retrofit2.Retrofit;

public class ReelsActivity extends BaseActivity {

    public static final String EXTRA_SUBREDDIT_NAME = "reels_subreddit_name";

    private static final String PREF_HIDE_SEEN_REELS = ReelsSettingsActivity.PREF_HIDE_SEEN_REELS;
    private static final String REELS_NAMESPACE = "reels";
    private static final int DWELL_TIME_MS = 5000;
    private static final long HUD_AUTO_HIDE_DELAY_MS = 3000L;
    private static final long PANIC_VOLUME_WINDOW_MS = 450L;

    private static final int MODE_SFW = 0;
    private static final int MODE_SUBSCRIBED = 1;
    private static final int MODE_NSFW = 2;
    private static final int MODE_GOONING = 3;
    private static final int MODE_BOOKMARKS = 4;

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
    private View topOverlayContainer;
    private View reelsTopScrim;
    private LinearLayout modeSelectorContainer;
    private LinearLayout sortSelectorContainer;
    private TextView currentModeTextView;
    private TextView sortTypeTextView;
    private ImageView immersiveToggleButton;
    private ImageView gooningModeButton;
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

    // Minimal HUD & Muted Undo
    private View minimalHudContainer;
    private View minimalTopBar;
    private TextView gooningStageBadge;
    private TextView minimalExitPill;
    private View minimalBottomActions;
    private TextView minimalLoopButton;
    private ImageView minimalBookmarkButton;
    private LinearLayout muteSubUndoBar;
    private TextView muteSubUndoText;
    private TextView muteSubBlockForeverBtn;

    // Bottom floating 5-slot dock
    private View bottomNavCard;
    private ImageView navOption1;
    private ImageView navOption2;
    private ImageView navCenterHome;
    private ImageView navOption3;
    private ImageView navOption4;

    private int lastInsetTop = 0;
    private int lastInsetLeft = 0;
    private int lastInsetRight = 0;
    private int lastInsetBottom = 0;
    private static final int PERMISSION_REQUEST_WRITE_EXTERNAL_STORAGE = 2001;
    @Nullable private Post pendingDownloadPost = null;

    // ── Adapters ──────────────────────────────────────────────────────────
    private ReelsAdapter sfwAdapter;
    private ReelsAdapter nsfwAdapter;
    private ReelsAdapter subscribedAdapter;
    private ReelsAdapter gooningAdapter;
    private ReelsAdapter bookmarksAdapter;

    // ── Feed State ────────────────────────────────────────────────────────
    private int currentMode = MODE_SFW;
    private int preGooningMode = MODE_SFW;
    private int preBookmarksMode = MODE_SFW;

    @Nullable private String sfwAfter = null;
    @Nullable private String nsfwAfter = null;
    @Nullable private String subscribedAfter = null;
    @Nullable private String gooningAfter = null;

    private int sfwPosition = 0;
    private int nsfwPosition = 0;
    private int subscribedPosition = 0;
    private int gooningPosition = 0;
    private int bookmarksPosition = 0;

    private final boolean[] modeLoading = new boolean[5];
    private final int[] fetchGeneration = new int[5];
    private final int[] emptyPageStreak = new int[5];
    private static final int MAX_EMPTY_PAGE_FETCHES = 5;

    private final Set<String> sfwPostIds = new HashSet<>();
    private final Set<String> nsfwPostIds = new HashSet<>();
    private final Set<String> subscribedPostIds = new HashSet<>();
    private final Set<String> gooningPostIds = new HashSet<>();
    private final Map<String, int[]> detectedVideoDimensions = new HashMap<>();

    private final Handler landscapeHandler = new Handler(Looper.getMainLooper());
    @Nullable private Runnable landscapeRunnable;
    @Nullable private Runnable touchUnlockRunnable;

    @NonNull private SortType.Type currentSortType = SortType.Type.HOT;
    @Nullable private SortType.Time currentSortTime = null;
    @Nullable private String lockedSubreddit = null;

    private int landscapeMode = ReelsSettingsActivity.LANDSCAPE_AUTOROTATE;
    private boolean preferHd = true;
    private boolean autoAdvance = false;
    private boolean autoHideStandardControls = false;
    private boolean showBottomAppBar = false;

    // ── Immersive / Gooning Mode State ────────────────────────────────────
    private boolean isImmersiveMode = false;
    private boolean standardControlsHidden = false;
    private boolean isMinimalHudVisible = false;
    private boolean gooningUseMixtape = false;
    private boolean gooningPrivacyShield = true;
    private boolean gooningHaptics = true;
    private boolean gooningForceUnmute = false;
    private boolean wasMutedBeforeGooning = false;
    private int gooningFrontierPosition = 0;
    private boolean gooningProgrammaticAdvance = false;
    private int sessionBookmarksCount = 0;
    private long lastVolumeDownTimeMs = 0L;

    private final ReelsEscalationManager escalationManager = new ReelsEscalationManager();

    private final Handler hudHandler = new Handler(Looper.getMainLooper());
    @Nullable private Runnable hudAutoHideRunnable;
    @Nullable private Runnable muteUndoHideRunnable;
    @Nullable private String lastMutedSubreddit = null;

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

    private final List<String> currentCategoryDeck = new ArrayList<>();
    private final LinkedHashSet<String> categoryCooldownSet = new LinkedHashSet<>();
    @Nullable private String activeCategoryKey = null;

    private final List<String> sfwDeck = new ArrayList<>();
    private final LinkedHashSet<String> sfwCooldownSet = new LinkedHashSet<>();

    private final List<String> mixtapeDeck = new ArrayList<>();
    private final LinkedHashSet<String> mixtapeCooldownSet = new LinkedHashSet<>();
    @Nullable private String activeMixtapeKey = null;

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        int modeToSave = (currentMode == MODE_GOONING || currentMode == MODE_BOOKMARKS) ? MODE_SFW : currentMode;
        outState.putInt("currentMode", modeToSave);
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
        viewPager.setAdapter(currentAdapter);
        int pos = getCurrentPosition();
        if (pos >= 0 && pos < currentAdapter.getItemCount()) {
            viewPager.setCurrentItem(pos, false);
        }
        if (currentAdapter.getItemCount() == 0) {
            fetchVideos();
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ((Infinity) getApplication()).getAppComponent().inject(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reels);
        EventBus.getDefault().register(this);

        getWindow().setStatusBarColor(android.graphics.Color.BLACK);
        getWindow().setNavigationBarColor(android.graphics.Color.BLACK);

        WindowInsetsControllerCompat windowInsetsController =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        windowInsetsController.setAppearanceLightStatusBars(false);
        windowInsetsController.setAppearanceLightNavigationBars(false);

        // Bind views
        viewPager = findViewById(R.id.view_pager_reels);
        progressBar = findViewById(R.id.reels_progress_bar);
        topOverlayContainer = findViewById(R.id.top_overlay_container);
        reelsTopScrim = findViewById(R.id.reels_top_scrim);
        modeSelectorContainer = findViewById(R.id.mode_selector_container);
        sortSelectorContainer = findViewById(R.id.sort_selector_container);
        currentModeTextView = findViewById(R.id.current_mode_text_view);
        sortTypeTextView = findViewById(R.id.sort_type_text_view);
        immersiveToggleButton = findViewById(R.id.immersive_toggle_button);
        gooningModeButton = findViewById(R.id.gooning_mode_button);
        refreshButton = findViewById(R.id.refresh_button);
        reelsSettingsButton = findViewById(R.id.reels_settings_button);
        categorySelectorContainer = findViewById(R.id.category_selector_container);
        categoryTextView = findViewById(R.id.category_text_view);
        lockedBackButton = findViewById(R.id.locked_back_button);
        lockedSubredditText = findViewById(R.id.locked_subreddit_text);
        emptyStateContainer = findViewById(R.id.reels_empty_state_container);
        emptyTitleText = findViewById(R.id.reels_empty_title_text);
        emptySubtitleText = findViewById(R.id.reels_empty_subtitle_text);
        emptyRetryButton = findViewById(R.id.reels_empty_retry_button);

        minimalHudContainer = findViewById(R.id.minimal_hud_container);
        minimalTopBar = findViewById(R.id.minimal_top_bar);
        gooningStageBadge = findViewById(R.id.gooning_stage_badge);
        minimalExitPill = findViewById(R.id.minimal_exit_pill);
        minimalBottomActions = findViewById(R.id.minimal_bottom_actions);
        minimalLoopButton = findViewById(R.id.minimal_loop_button);
        minimalBookmarkButton = findViewById(R.id.minimal_bookmark_button);

        muteSubUndoBar = findViewById(R.id.mute_sub_undo_bar);
        muteSubUndoText = findViewById(R.id.mute_sub_undo_text);
        muteSubBlockForeverBtn = findViewById(R.id.mute_sub_block_forever_btn);

        bottomNavCard = findViewById(R.id.reels_bottom_nav_card);
        navOption1 = findViewById(R.id.reels_nav_option_1);
        navOption2 = findViewById(R.id.reels_nav_option_2);
        navCenterHome = findViewById(R.id.reels_nav_center_home);
        navOption3 = findViewById(R.id.reels_nav_option_3);
        navOption4 = findViewById(R.id.reels_nav_option_4);

        emptyRetryButton.setOnClickListener(v -> {
            hideEmptyState();
            clearCurrentAdapter();
            fetchVideos();
        });

        updateTopOverlayPadding(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE);

        categorySelectorContainer.setOnClickListener(v -> showCategoryPopup());
        immersiveToggleButton.setOnClickListener(v -> toggleImmersiveMode(!isImmersiveMode));
        gooningModeButton.setOnClickListener(v -> showGooningSetupSheet());

        minimalExitPill.setOnClickListener(v -> {
            if (currentMode == MODE_GOONING) {
                exitGooningMode(true);
            } else if (isImmersiveMode) {
                toggleImmersiveMode(false);
            }
        });

        minimalLoopButton.setOnClickListener(v -> {
            if (currentMode != MODE_GOONING) return;
            boolean nextLocked = !gooningAdapter.isSavorLocked();
            gooningAdapter.setSavorLocked(nextLocked);
            updateMinimalLoopButtonUI(nextLocked);
            scheduleHudAutoHide();
        });

        minimalBookmarkButton.setOnClickListener(v -> {
            if (currentMode != MODE_GOONING) return;
            int pos = getCurrentPosition();
            Post p = gooningAdapter.getPostAt(pos);
            if (p != null) {
                handleGooningBookmark(p, pos);
                scheduleHudAutoHide();
            }
        });

        muteSubBlockForeverBtn.setOnClickListener(v -> {
            String sub = lastMutedSubreddit;
            if (sub != null && !sub.isEmpty()) {
                ReelsPreferencesManager.blockSubreddit(mSharedPreferences, sub);
                muteSubUndoText.setText("Blocked r/" + sub + " permanently");
                muteSubBlockForeverBtn.setVisibility(View.GONE);
            }
        });

        applySettingsFromPrefs();

        lockedSubreddit = getIntent().getStringExtra(EXTRA_SUBREDDIT_NAME);
        if (lockedSubreddit != null) {
            modeSelectorContainer.setVisibility(View.GONE);
            lockedBackButton.setVisibility(View.VISIBLE);
            lockedSubredditText.setVisibility(View.VISIBLE);
            lockedSubredditText.setText("r/" + lockedSubreddit);
            lockedBackButton.setOnClickListener(v -> onLockedOrBookmarksBack());
            sortSelectorContainer.setVisibility(View.VISIBLE);
        }

        refreshButton.setOnClickListener(v -> {
            clearCurrentAdapter();
            fetchVideos();
        });

        reelsSettingsButton.setOnClickListener(v ->
                startActivity(new Intent(this, ReelsSettingsActivity.class)));

        ReelsAdapter.InteractionListener listener = buildInteractionListener();

        sfwAdapter = new ReelsAdapter(this, listener);
        nsfwAdapter = new ReelsAdapter(this, listener);
        subscribedAdapter = new ReelsAdapter(this, listener);
        gooningAdapter = new ReelsAdapter(this, listener);
        bookmarksAdapter = new ReelsAdapter(this, listener);

        ReelsAdapter[] allAdapters = {sfwAdapter, nsfwAdapter, subscribedAdapter, gooningAdapter, bookmarksAdapter};
        for (ReelsAdapter a : allAdapters) {
            a.configureMediaDependencies(mSimpleCache, mMedia3OkHttpClient, mRedgifsRetrofit,
                    mStreamableApiProvider, mExecutor, mCurrentAccountSharedPreferences);
        }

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

                if (bottomNavCard.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) bottomNavCard.getLayoutParams();
                    int desiredBottom = (int) (12 * getResources().getDisplayMetrics().density) + lastInsetBottom;
                    if (lp.bottomMargin != desiredBottom) {
                        lp.bottomMargin = desiredBottom;
                        bottomNavCard.setLayoutParams(lp);
                    }
                }

                for (ReelsAdapter a : allAdapters) {
                    a.setSystemInsets(lastInsetLeft, lastInsetRight, lastInsetBottom);
                }
                return insets;
            });
        }

        viewPager.setOrientation(ViewPager2.ORIENTATION_VERTICAL);
        viewPager.setOffscreenPageLimit(1);
        viewPager.setPageTransformer((page, position) -> {
            float absPos = Math.min(1f, Math.abs(position));
            page.setAlpha(1f - (absPos * 0.22f));
        });
        viewPager.setAdapter(sfwAdapter);
        attachForwardSwipeGuard();

        modeSelectorContainer.setOnClickListener(v -> showModePopup());
        sortSelectorContainer.setOnClickListener(v -> showSortPopup());

        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);

                if (currentMode == MODE_GOONING && !gooningProgrammaticAdvance && position > gooningFrontierPosition) {
                    viewPager.post(() -> viewPager.setCurrentItem(gooningFrontierPosition, true));
                    return;
                }
                gooningProgrammaticAdvance = false;

                ReelsAdapter currentAdapter = getCurrentAdapter();

                if (currentMode == MODE_NSFW) nsfwPosition = position;
                else if (currentMode == MODE_SUBSCRIBED) subscribedPosition = position;
                else if (currentMode == MODE_GOONING) gooningPosition = position;
                else if (currentMode == MODE_BOOKMARKS) bookmarksPosition = position;
                else sfwPosition = position;

                currentAdapter.playVideoAt(position);
                detectAndApplyLandscapeMode(currentAdapter, position);
                attachAutoAdvanceListenerIfNeeded(currentAdapter, position);

                if (currentMode == MODE_GOONING) {
                    if (position > gooningFrontierPosition) {
                        gooningFrontierPosition = position;
                    }
                    updateMinimalBookmarkIcon(currentAdapter.getPostAt(position));
                }

                if (currentMode != MODE_BOOKMARKS
                        && position >= currentAdapter.getItemCount() - 5
                        && !modeLoading[currentMode]) {
                    fetchVideos();
                }

                if (autoHideStandardControls && currentMode != MODE_GOONING && !isImmersiveMode) {
                    standardControlsHidden = false;
                    applyWindowAndChromeState();
                    scheduleHudAutoHide();
                }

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

        setupFloatingBottomDock(allAdapters);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (currentMode == MODE_GOONING) {
                    exitGooningMode(true);
                } else if (currentMode == MODE_BOOKMARKS) {
                    exitBookmarksViewer();
                } else if (isImmersiveMode) {
                    toggleImmersiveMode(false);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        if (savedInstanceState == null) {
            fetchVideos();
        }
    }

    private void onLockedOrBookmarksBack() {
        if (currentMode == MODE_BOOKMARKS) {
            exitBookmarksViewer();
        } else {
            finish();
        }
    }

    private void setupFloatingBottomDock(ReelsAdapter[] allAdapters) {
        showBottomAppBar = mSharedPreferences.getBoolean(SharedPreferencesUtils.BOTTOM_APP_BAR_KEY, false);
        if (!showBottomAppBar) {
            bottomNavCard.setVisibility(View.GONE);
            return;
        }

        bottomNavCard.setVisibility(View.VISIBLE);
        for (ReelsAdapter a : allAdapters) {
            a.setShowBottomNav(true);
        }

        String prefsPrefix = Account.ANONYMOUS_ACCOUNT.equals(accountName) ? Account.ANONYMOUS_ACCOUNT : "";
        int optionCount = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_COUNT, 4);
        int option1 = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_1, SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_SUBSCRIPTIONS);
        int option2 = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_2, SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REELS);

        if (optionCount == 2) {
            navOption1.setVisibility(View.GONE);
            navOption3.setVisibility(View.GONE);
            bindDockSlot(navOption2, option1);
            bindDockSlot(navOption4, option2);
        } else {
            int option3 = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_3,
                    Account.ANONYMOUS_ACCOUNT.equals(accountName) ? SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_REFRESH : SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_INBOX);
            int option4 = mBottomAppBarSharedPreferences.getInt(prefsPrefix + SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_4,
                    Account.ANONYMOUS_ACCOUNT.equals(accountName) ? SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_CHANGE_SORT_TYPE : SharedPreferencesUtils.MAIN_ACTIVITY_BOTTOM_APP_BAR_OPTION_PROFILE);

            navOption1.setVisibility(View.VISIBLE);
            navOption2.setVisibility(View.VISIBLE);
            navOption3.setVisibility(View.VISIBLE);
            navOption4.setVisibility(View.VISIBLE);

            bindDockSlot(navOption1, option1);
            bindDockSlot(navOption2, option2);
            bindDockSlot(navOption3, option3);
            bindDockSlot(navOption4, option4);
        }

        navCenterHome.setOnClickListener(v -> {
            Intent intent = new Intent(ReelsActivity.this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
        });
    }

    private void bindDockSlot(ImageView slot, int option) {
        slot.setImageResource(getBottomAppBarOptionDrawableResource(option));
        setBottomAppBarContentDescription(slot, option);
        slot.setOnClickListener(v -> bottomAppBarOptionAction(option));
    }

    /**
     * Prevents manual upward drag beyond [gooningFrontierPosition] in Gooning Mode
     * while preserving backward rewind (drag down) and horizontal Swipe Left (skip & mute).
     */
    private void attachForwardSwipeGuard() {
        View child = viewPager.getChildAt(0);
        if (!(child instanceof RecyclerView)) return;
        RecyclerView rv = (RecyclerView) child;
        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();

        rv.addOnItemTouchListener(new RecyclerView.OnItemTouchListener() {
            private float downX = 0f;
            private float downY = 0f;
            private boolean blockingForward = false;

            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView recyclerView, @NonNull MotionEvent e) {
                if (currentMode != MODE_GOONING) {
                    blockingForward = false;
                    return false;
                }
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    downX = e.getX();
                    downY = e.getY();
                    blockingForward = false;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    float dx = e.getX() - downX;
                    float dy = e.getY() - downY;
                    if (dy < -touchSlop
                            && Math.abs(dy) > Math.abs(dx) * 1.15f
                            && gooningPosition >= gooningFrontierPosition) {
                        blockingForward = true;
                        return true;
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    blockingForward = false;
                }
                return blockingForward;
            }

            @Override
            public void onTouchEvent(@NonNull RecyclerView recyclerView, @NonNull MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    blockingForward = false;
                }
            }

            @Override
            public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {}
        });
    }

    // ─────────────────────────────────────────────────────────────────────
    // Settings & Immersive / Gooning Chrome
    // ─────────────────────────────────────────────────────────────────────

    private void applySettingsFromPrefs() {
        landscapeMode = mSharedPreferences.getInt(
                ReelsSettingsActivity.PREF_LANDSCAPE_MODE,
                ReelsSettingsActivity.LANDSCAPE_AUTOROTATE);
        preferHd = mSharedPreferences.getBoolean(ReelsSettingsActivity.PREF_QUALITY_HD, true);
        autoAdvance = mSharedPreferences.getBoolean(ReelsSettingsActivity.PREF_AUTO_ADVANCE, false);
        autoHideStandardControls = mSharedPreferences.getBoolean(ReelsSettingsActivity.PREF_AUTO_HIDE_CONTROLS, false);
        if (!autoHideStandardControls) {
            standardControlsHidden = false;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applySettingsFromPrefs();
        if (currentMode == MODE_NSFW) {
            activeCategoryKey = null;
        }
        applyWindowAndChromeState();
        ReelsAdapter currentAdapter = getCurrentAdapter();
        int pos = getCurrentPosition();
        currentAdapter.refreshSettingsUI();
        if (currentAdapter.getItemCount() > 0) {
            detectAndApplyLandscapeMode(currentAdapter, pos);
            attachAutoAdvanceListenerIfNeeded(currentAdapter, pos);
        }
        currentAdapter.resumeCurrentPlayer();
        if (autoHideStandardControls && currentMode != MODE_GOONING && !isImmersiveMode) {
            scheduleHudAutoHide();
        }
    }

    private void toggleImmersiveMode(boolean enable) {
        if (currentMode == MODE_GOONING) return;
        isImmersiveMode = enable;
        if (enable) {
            standardControlsHidden = false;
            isMinimalHudVisible = true;
            scheduleHudAutoHide();
        } else {
            cancelHudAutoHide();
            isMinimalHudVisible = false;
        }
        applyWindowAndChromeState();
    }

    private void scheduleHudAutoHide() {
        cancelHudAutoHide();
        hudAutoHideRunnable = () -> {
            if (isFinishing() || isDestroyed()) return;
            if (currentMode == MODE_GOONING || isImmersiveMode) {
                isMinimalHudVisible = false;
                minimalHudContainer.animate().alpha(0f).setDuration(220)
                        .withEndAction(() -> {
                            if (!isMinimalHudVisible) {
                                minimalHudContainer.setVisibility(View.GONE);
                            }
                        }).start();
            } else if (autoHideStandardControls) {
                standardControlsHidden = true;
                applyWindowAndChromeState();
            }
        };
        hudHandler.postDelayed(hudAutoHideRunnable, HUD_AUTO_HIDE_DELAY_MS);
    }

    private void cancelHudAutoHide() {
        if (hudAutoHideRunnable != null) {
            hudHandler.removeCallbacks(hudAutoHideRunnable);
            hudAutoHideRunnable = null;
        }
    }

    private void revealMinimalHudTemporarily() {
        if (currentMode == MODE_GOONING || isImmersiveMode) {
            if (currentMode == MODE_GOONING && !gooningUseMixtape) {
                int pct = Math.round(escalationManager.getStageProgressFraction() * 100f);
                String phaseLabel = escalationManager.getCurrentPhaseTitle();
                gooningStageBadge.setText(escalationManager.isInAfterglow() ? phaseLabel : phaseLabel + " · " + pct + "%");
            }
            isMinimalHudVisible = true;
            minimalHudContainer.animate().cancel();
            minimalHudContainer.setAlpha(1f);
            minimalHudContainer.setVisibility(View.VISIBLE);
            scheduleHudAutoHide();
        } else if (autoHideStandardControls) {
            standardControlsHidden = false;
            applyWindowAndChromeState();
            scheduleHudAutoHide();
        }
    }

    private void applyWindowAndChromeState() {
        boolean isGooning = (currentMode == MODE_GOONING);
        boolean isLandscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (isGooning || isImmersiveMode) {
            controller.hide(WindowInsetsCompat.Type.systemBars());
            controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars());
        }

        boolean hideTopChrome = isGooning || isImmersiveMode || standardControlsHidden;
        topOverlayContainer.setVisibility(hideTopChrome ? View.GONE : View.VISIBLE);
        reelsTopScrim.setVisibility(hideTopChrome ? View.GONE : View.VISIBLE);

        boolean showDock = showBottomAppBar && !isLandscape && !isGooning && !isImmersiveMode && !standardControlsHidden;
        bottomNavCard.setVisibility(showDock ? View.VISIBLE : View.GONE);

        if (isGooning || isImmersiveMode) {
            minimalExitPill.setText(isGooning ? "Exit" : "Exit Immersive");
            gooningStageBadge.setVisibility(isGooning ? View.VISIBLE : View.GONE);
            minimalBottomActions.setVisibility(isGooning ? View.VISIBLE : View.GONE);
            if (isGooning) {
                updateMinimalLoopButtonUI(gooningAdapter.isSavorLocked());
            }
            minimalHudContainer.setVisibility(isMinimalHudVisible ? View.VISIBLE : View.GONE);
            minimalHudContainer.setAlpha(isMinimalHudVisible ? 1f : 0f);
        } else {
            minimalHudContainer.setVisibility(View.GONE);
        }

        ReelsAdapter adapter = getCurrentAdapter();
        adapter.setChromeModes(isImmersiveMode, isGooning, isGooning || isImmersiveMode || standardControlsHidden);
    }

    private void updateMinimalLoopButtonUI(boolean locked) {
        minimalLoopButton.setText(locked ? "Looping ∞" : "Loop");
        minimalLoopButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                locked ? 0xFFFF8B60 : 0x55000000));
        minimalLoopButton.setTextColor(locked ? 0xFF111111 : 0xFFFFFFFF);
    }

    private void updateMinimalBookmarkIcon(@Nullable Post post) {
        if (post == null) return;
        boolean saved = post.isSaved() || ReelsPreferencesManager.isLocallyBookmarked(mSharedPreferences, post.getId());
        minimalBookmarkButton.setImageResource(saved
                ? R.drawable.ic_bookmark_grey_24dp
                : R.drawable.ic_bookmark_border_grey_24dp);
        minimalBookmarkButton.setColorFilter(saved ? 0xFFFFEB3B : 0xFFFFFFFF,
                android.graphics.PorterDuff.Mode.SRC_IN);
    }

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
                ArrayList<Post.Preview> previews = post.getPreviews();
                if (previews != null && !previews.isEmpty()) {
                    width = previews.get(0).getPreviewWidth();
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
        topOverlayContainer.setPadding(baseSide + lastInsetLeft, topPadding, baseSide + lastInsetRight, topOverlayContainer.getPaddingBottom());
        minimalTopBar.setPadding(baseSide + lastInsetLeft, Math.max((int) (20 * density), lastInsetTop + (int) (8 * density)), baseSide + lastInsetRight, 0);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        boolean isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE;
        updateTopOverlayPadding(isLandscape);
        applyWindowAndChromeState();
        getCurrentAdapter().refreshLayoutMetrics();
    }

    private void rotateToOrientation(boolean landscape) {
        applyWindowAndChromeState();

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

    private void attachAutoAdvanceListenerIfNeeded(ReelsAdapter adapter, int position) {
        if (currentMode == MODE_GOONING) {
            adapter.setAutoAdvanceListener(position, () -> programmaticAdvanceGooningFrom(position));
        } else if (autoAdvance) {
            adapter.setAutoAdvanceListener(position, () -> {
                if (position + 1 < adapter.getItemCount()) {
                    viewPager.setCurrentItem(position + 1, true);
                }
            });
        } else {
            adapter.setAutoAdvanceListener(position, null);
        }
    }

    private void programmaticAdvanceGooningFrom(int fromPosition) {
        if (currentMode != MODE_GOONING || isFinishing() || isDestroyed()) return;
        int nextPos = fromPosition + 1;
        if (nextPos < gooningAdapter.getItemCount()) {
            gooningFrontierPosition = Math.max(gooningFrontierPosition, nextPos);
            gooningProgrammaticAdvance = true;
            viewPager.setCurrentItem(nextPos, true);
        } else if (!modeLoading[MODE_GOONING]) {
            fetchVideos();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Mode / Category / Sort / More / Gooning Bottom Sheets
    // ─────────────────────────────────────────────────────────────────────

    private void showModePopup() {
        Context wrapper = new androidx.appcompat.view.ContextThemeWrapper(this, androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark);
        PopupMenu popup = new PopupMenu(wrapper, modeSelectorContainer);
        popup.getMenu().add(0, MODE_SFW, 0, "SFW");
        popup.getMenu().add(0, MODE_SUBSCRIBED, 1, "Subscribed");
        popup.getMenu().add(0, MODE_NSFW, 2, "NSFW");
        popup.getMenu().add(0, MODE_BOOKMARKS, 3, "Bookmarks (" + ReelsPreferencesManager.getLocalBookmarkedPosts(mSharedPreferences).size() + ")");
        popup.setOnMenuItemClickListener(item -> {
            int newMode = item.getItemId();
            if (newMode == MODE_BOOKMARKS) {
                enterBookmarksViewer();
                return true;
            }
            if (currentMode == newMode) return true;
            switchStandardMode(newMode);
            return true;
        });
        popup.show();
    }

    private void switchStandardMode(int newMode) {
        ReelsAdapter oldAdapter = getCurrentAdapter();
        boolean wasMuted = oldAdapter.isMuted();
        oldAdapter.releasePlayers();
        currentMode = newMode;
        updateModeUI();
        currentSortType = SortType.Type.HOT;
        currentSortTime = null;
        updateSortUI();

        ReelsAdapter newAdapter = getCurrentAdapter();
        newAdapter.setMuted(wasMuted);
        int newPos = getCurrentPosition();
        viewPager.setAdapter(newAdapter);
        viewPager.setCurrentItem(newPos, false);
        applyWindowAndChromeState();

        if (newAdapter.getItemCount() == 0) {
            hideEmptyState();
            rotateToOrientation(false);
            fetchVideos();
        } else {
            hideEmptyState();
            newAdapter.playVideoAt(newPos);
            detectAndApplyLandscapeMode(newAdapter, newPos);
            attachAutoAdvanceListenerIfNeeded(newAdapter, newPos);
        }
    }

    private void enterBookmarksViewer() {
        if (currentMode != MODE_BOOKMARKS && currentMode != MODE_GOONING) {
            preBookmarksMode = currentMode;
        }
        List<Post> saved = ReelsPreferencesManager.getLocalBookmarkedPosts(mSharedPreferences);
        ReelsAdapter oldAdapter = getCurrentAdapter();
        boolean wasMuted = oldAdapter.isMuted();
        oldAdapter.releasePlayers();

        currentMode = MODE_BOOKMARKS;
        bookmarksAdapter.clear();
        bookmarksAdapter.setMuted(wasMuted);
        bookmarksAdapter.addPosts(saved);
        bookmarksPosition = 0;

        modeSelectorContainer.setVisibility(View.GONE);
        categorySelectorContainer.setVisibility(View.GONE);
        sortSelectorContainer.setVisibility(View.GONE);
        lockedBackButton.setVisibility(View.VISIBLE);
        lockedSubredditText.setVisibility(View.VISIBLE);
        lockedSubredditText.setText("Bookmarks (" + saved.size() + ")");
        lockedBackButton.setOnClickListener(v -> exitBookmarksViewer());

        viewPager.setAdapter(bookmarksAdapter);
        viewPager.setCurrentItem(0, false);
        applyWindowAndChromeState();

        if (saved.isEmpty()) {
            showEmptyState("No saved bookmarks yet", "Double-tap in Gooning Mode or tap Save in More menu");
        } else {
            hideEmptyState();
            bookmarksAdapter.playVideoAt(0);
            detectAndApplyLandscapeMode(bookmarksAdapter, 0);
        }
    }

    private void exitBookmarksViewer() {
        bookmarksAdapter.releasePlayers();
        lockedBackButton.setVisibility(lockedSubreddit != null ? View.VISIBLE : View.GONE);
        lockedSubredditText.setVisibility(lockedSubreddit != null ? View.VISIBLE : View.GONE);
        if (lockedSubreddit != null) {
            lockedSubredditText.setText("r/" + lockedSubreddit);
            lockedBackButton.setOnClickListener(v -> finish());
        } else {
            modeSelectorContainer.setVisibility(View.VISIBLE);
        }
        sortSelectorContainer.setVisibility(View.VISIBLE);
        switchStandardMode(preBookmarksMode == MODE_BOOKMARKS || preBookmarksMode == MODE_GOONING ? MODE_SFW : preBookmarksMode);
    }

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
                case 0: applySortType(SortType.Type.HOT, null); return true;
                case 1: applySortType(SortType.Type.NEW, null); return true;
                case 2: applySortType(SortType.Type.RISING, null); return true;
                case 3: showTimePopup(SortType.Type.TOP); return true;
                case 4: showTimePopup(SortType.Type.CONTROVERSIAL); return true;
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
                case 0: time = SortType.Time.HOUR; break;
                case 1: time = SortType.Time.DAY; break;
                case 2: time = SortType.Time.WEEK; break;
                case 3: time = SortType.Time.MONTH; break;
                case 4: time = SortType.Time.YEAR; break;
                default: time = SortType.Time.ALL; break;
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
        clearCurrentAdapter();
        fetchVideos();
    }

    private void showCategoryPopup() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_category_picker, null);
        dialog.setContentView(dialogView);

        EditText searchEditText = dialogView.findViewById(R.id.search_category_edit_text);
        RecyclerView recyclerView = dialogView.findViewById(R.id.categories_recycler_view);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        Map<String, List<String>> map = NsfwCategoryManager.loadCategories(this, mSharedPreferences);
        Map<String, List<String>> liveAction = new java.util.LinkedHashMap<>(map);
        liveAction.remove("Hentai & Animated");
        List<CategoryAdapter.CategoryItem> items = new ArrayList<>();
        items.add(new CategoryAdapter.CategoryItem("All NSFW", NsfwCategoryManager.getAllSubreddits(liveAction).size()));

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

    private void showMoreBottomSheet(Post post, int position) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = getLayoutInflater().inflate(R.layout.dialog_reels_more_sheet, null);
        dialog.setContentView(sheetView);

        TextView subText = sheetView.findViewById(R.id.more_sheet_subreddit);
        TextView titleText = sheetView.findViewById(R.id.more_sheet_title);
        View saveTile = sheetView.findViewById(R.id.more_tile_save);
        ImageView saveIcon = sheetView.findViewById(R.id.more_tile_save_icon);
        TextView saveLabel = sheetView.findViewById(R.id.more_tile_save_text);
        View downloadTile = sheetView.findViewById(R.id.more_tile_download);
        View qualityTile = sheetView.findViewById(R.id.more_tile_quality);
        TextView qualityBadge = sheetView.findViewById(R.id.more_tile_quality_badge);
        View muteTile = sheetView.findViewById(R.id.more_tile_mute);
        ImageView muteIcon = sheetView.findViewById(R.id.more_tile_mute_icon);
        TextView muteLabel = sheetView.findViewById(R.id.more_tile_mute_text);

        View openPostRow = sheetView.findViewById(R.id.more_row_open_post);
        View bookmarksRow = sheetView.findViewById(R.id.more_row_bookmarks);
        TextView bookmarksRowText = sheetView.findViewById(R.id.more_row_bookmarks_text);
        View immersiveRow = sheetView.findViewById(R.id.more_row_immersive);
        View gooningRow = sheetView.findViewById(R.id.more_row_gooning);
        View hideSubRow = sheetView.findViewById(R.id.more_row_hide_subreddit);
        TextView hideSubText = sheetView.findViewById(R.id.more_row_hide_sub_text);

        String subName = post.getSubredditName() != null ? post.getSubredditName() : "reddit";
        subText.setText("r/" + subName);
        titleText.setText(post.getTitle());

        boolean isBookmarkedNow = post.isSaved() || ReelsPreferencesManager.isLocallyBookmarked(mSharedPreferences, post.getId());
        updateSheetSaveTile(saveIcon, saveLabel, isBookmarkedNow);

        boolean isHd = mSharedPreferences.getBoolean(ReelsSettingsActivity.PREF_QUALITY_HD, true);
        qualityBadge.setText(isHd ? "HD" : "SD");

        ReelsAdapter adapter = getCurrentAdapter();
        boolean isMutedNow = adapter.isMuted();
        muteIcon.setImageResource(isMutedNow ? R.drawable.ic_mute_24dp : R.drawable.ic_unmute_24dp);
        muteLabel.setText(isMutedNow ? "Unmute" : "Mute");

        int bmCount = ReelsPreferencesManager.getLocalBookmarkedPosts(mSharedPreferences).size();
        bookmarksRowText.setText("Local Reels bookmarks (" + bmCount + ")");
        hideSubText.setText("Hide r/" + subName);

        saveTile.setOnClickListener(v -> {
            boolean wasSaved = post.isSaved() || ReelsPreferencesManager.isLocallyBookmarked(mSharedPreferences, post.getId());
            boolean nextSaved = !wasSaved;
            ReelsPreferencesManager.toggleLocalBookmark(mSharedPreferences, post, nextSaved);
            post.setSaved(nextSaved);
            updateSheetSaveTile(saveIcon, saveLabel, nextSaved);

            String token = mCurrentAccountSharedPreferences.getString(SharedPreferencesUtils.ACCESS_TOKEN, null);
            if (token != null && !Account.ANONYMOUS_ACCOUNT.equals(accountName)) {
                syncSaveToReddit(post, position, wasSaved, adapter);
            } else {
                Toast.makeText(this, nextSaved ? "Saved locally to Bookmarks" : "Removed from Bookmarks", Toast.LENGTH_SHORT).show();
            }
        });

        downloadTile.setOnClickListener(v -> {
            dialog.dismiss();
            SeenPostsManager.markSeen(mSharedPreferences, post.getId(), REELS_NAMESPACE);
            requestPermissionAndDownload(post);
        });

        qualityTile.setOnClickListener(v -> {
            boolean newHd = adapter.toggleQuality();
            qualityBadge.setText(newHd ? "HD" : "SD");
        });

        muteTile.setOnClickListener(v -> {
            boolean newMuted = !adapter.isMuted();
            adapter.setMuted(newMuted);
            muteIcon.setImageResource(newMuted ? R.drawable.ic_mute_24dp : R.drawable.ic_unmute_24dp);
            muteLabel.setText(newMuted ? "Unmute" : "Mute");
        });

        openPostRow.setOnClickListener(v -> {
            dialog.dismiss();
            SeenPostsManager.markSeen(mSharedPreferences, post.getId(), REELS_NAMESPACE);
            openPostDetail(post);
        });

        bookmarksRow.setOnClickListener(v -> {
            dialog.dismiss();
            enterBookmarksViewer();
        });

        immersiveRow.setOnClickListener(v -> {
            dialog.dismiss();
            toggleImmersiveMode(true);
        });

        gooningRow.setOnClickListener(v -> {
            dialog.dismiss();
            showGooningSetupSheet();
        });

        hideSubRow.setOnClickListener(v -> {
            dialog.dismiss();
            ReelsPreferencesManager.blockSubreddit(mSharedPreferences, subName);
            escalationManager.muteSubredditForSession(subName);
            adapter.removeSubredditPostsAfter(position, subName);
            Toast.makeText(this, "Blocked r/" + subName, Toast.LENGTH_SHORT).show();
            if (position + 1 < adapter.getItemCount()) {
                viewPager.setCurrentItem(position + 1, true);
            } else if (currentMode != MODE_BOOKMARKS && !modeLoading[currentMode]) {
                fetchVideos();
            }
        });

        dialog.show();
    }

    private void updateSheetSaveTile(ImageView icon, TextView label, boolean saved) {
        icon.setImageResource(saved ? R.drawable.ic_bookmark_grey_24dp : R.drawable.ic_bookmark_border_grey_24dp);
        icon.setColorFilter(saved ? 0xFFFFEB3B : 0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN);
        label.setText(saved ? "Saved" : "Save");
    }

    private void showGooningSetupSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = getLayoutInflater().inflate(R.layout.dialog_gooning_setup, null);
        dialog.setContentView(sheetView);

        RadioGroup sourceGroup = sheetView.findViewById(R.id.gooning_source_radio_group);
        RadioButton escalationRadio = sheetView.findViewById(R.id.gooning_radio_escalation);
        RadioButton mixtapeRadio = sheetView.findViewById(R.id.gooning_radio_mixtape);
        View paceContainer = sheetView.findViewById(R.id.gooning_pace_container);
        TextView paceQuick = sheetView.findViewById(R.id.gooning_pace_quick);
        TextView paceStandard = sheetView.findViewById(R.id.gooning_pace_standard);
        TextView paceSlow = sheetView.findViewById(R.id.gooning_pace_slow);
        TextView flavorCumshots = sheetView.findViewById(R.id.gooning_flavor_cumshots);
        TextView flavorAnal = sheetView.findViewById(R.id.gooning_flavor_anal);
        TextView flavorLesbian = sheetView.findViewById(R.id.gooning_flavor_lesbian);
        TextView flavorGroup = sheetView.findViewById(R.id.gooning_flavor_group);
        TextView flavorRough = sheetView.findViewById(R.id.gooning_flavor_rough);
        View mixtapePickerBtn = sheetView.findViewById(R.id.gooning_mixtape_picker_btn);
        TextView mixtapeSummary = sheetView.findViewById(R.id.gooning_mixtape_summary);
        SwitchCompat privacySwitch = sheetView.findViewById(R.id.gooning_privacy_switch);
        SwitchCompat hapticsSwitch = sheetView.findViewById(R.id.gooning_haptics_switch);
        SwitchCompat unmuteSwitch = sheetView.findViewById(R.id.gooning_unmute_switch);
        View startButton = sheetView.findViewById(R.id.gooning_start_button);

        boolean savedUseMixtape = mSharedPreferences.getBoolean(ReelsPreferencesManager.PREF_GOONING_USE_MIXTAPE, false);
        final int[] selectedPace = {mSharedPreferences.getInt(ReelsPreferencesManager.PREF_GOONING_PACE, ReelsEscalationManager.PACE_STANDARD)};
        final boolean[] flavors = {
                mSharedPreferences.getBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_CUMSHOTS, true),
                mSharedPreferences.getBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_ANAL, false),
                mSharedPreferences.getBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_LESBIAN, false),
                mSharedPreferences.getBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_GROUP, false),
                mSharedPreferences.getBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_ROUGH, false)
        };
        privacySwitch.setChecked(mSharedPreferences.getBoolean(ReelsPreferencesManager.PREF_GOONING_PRIVACY_SHIELD, true));
        hapticsSwitch.setChecked(mSharedPreferences.getBoolean(ReelsPreferencesManager.PREF_GOONING_HAPTICS, true));
        unmuteSwitch.setChecked(mSharedPreferences.getBoolean(ReelsPreferencesManager.PREF_GOONING_FORCE_UNMUTE, false));

        TextView[] flavorPills = {flavorCumshots, flavorAnal, flavorLesbian, flavorGroup, flavorRough};
        for (int i = 0; i < flavorPills.length; i++) {
            final int idx = i;
            updateFlavorPill(flavorPills[idx], flavors[idx]);
            flavorPills[idx].setOnClickListener(v -> {
                flavors[idx] = !flavors[idx];
                updateFlavorPill(flavorPills[idx], flavors[idx]);
            });
        }

        if (savedUseMixtape) {
            mixtapeRadio.setChecked(true);
            paceContainer.setVisibility(View.GONE);
            mixtapePickerBtn.setVisibility(View.VISIBLE);
        } else {
            escalationRadio.setChecked(true);
            paceContainer.setVisibility(View.VISIBLE);
            mixtapePickerBtn.setVisibility(View.GONE);
        }

        updatePacePillSelection(paceQuick, paceStandard, paceSlow, selectedPace[0]);
        updateMixtapeSummaryText(mixtapeSummary);

        sourceGroup.setOnCheckedChangeListener((group, checkedId) -> {
            boolean useMixtape = checkedId == R.id.gooning_radio_mixtape;
            paceContainer.setVisibility(useMixtape ? View.GONE : View.VISIBLE);
            mixtapePickerBtn.setVisibility(useMixtape ? View.VISIBLE : View.GONE);
        });

        paceQuick.setOnClickListener(v -> {
            selectedPace[0] = ReelsEscalationManager.PACE_QUICK;
            updatePacePillSelection(paceQuick, paceStandard, paceSlow, selectedPace[0]);
        });
        paceStandard.setOnClickListener(v -> {
            selectedPace[0] = ReelsEscalationManager.PACE_STANDARD;
            updatePacePillSelection(paceQuick, paceStandard, paceSlow, selectedPace[0]);
        });
        paceSlow.setOnClickListener(v -> {
            selectedPace[0] = ReelsEscalationManager.PACE_SLOW_BURN;
            updatePacePillSelection(paceQuick, paceStandard, paceSlow, selectedPace[0]);
        });

        mixtapePickerBtn.setOnClickListener(v -> showMixtapeCategoryPickerDialog(mixtapeSummary));

        startButton.setOnClickListener(v -> {
            boolean useMixtape = mixtapeRadio.isChecked();
            boolean privacy = privacySwitch.isChecked();
            boolean haptics = hapticsSwitch.isChecked();
            boolean forceUnmute = unmuteSwitch.isChecked();

            mSharedPreferences.edit()
                    .putBoolean(ReelsPreferencesManager.PREF_GOONING_USE_MIXTAPE, useMixtape)
                    .putInt(ReelsPreferencesManager.PREF_GOONING_PACE, selectedPace[0])
                    .putBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_CUMSHOTS, flavors[0])
                    .putBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_ANAL, flavors[1])
                    .putBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_LESBIAN, flavors[2])
                    .putBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_GROUP, flavors[3])
                    .putBoolean(ReelsPreferencesManager.PREF_GOONING_FLAVOR_ROUGH, flavors[4])
                    .putBoolean(ReelsPreferencesManager.PREF_GOONING_PRIVACY_SHIELD, privacy)
                    .putBoolean(ReelsPreferencesManager.PREF_GOONING_HAPTICS, haptics)
                    .putBoolean(ReelsPreferencesManager.PREF_GOONING_FORCE_UNMUTE, forceUnmute)
                    .apply();

            dialog.dismiss();
            startGooningSession(useMixtape, selectedPace[0],
                    flavors[0], flavors[1], flavors[2], flavors[3], flavors[4],
                    privacy, haptics, forceUnmute);
        });

        dialog.show();
    }

    private void updateFlavorPill(TextView pill, boolean active) {
        pill.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                active ? 0xFFFF8B60 : 0x26FFFFFF));
        pill.setTextColor(active ? 0xFF111111 : 0xCCFFFFFF);
    }

    private void updatePacePillSelection(TextView quick, TextView standard, TextView slow, int selectedPace) {
        TextView[] pills = {quick, standard, slow};
        for (int i = 0; i < pills.length; i++) {
            boolean active = (i == selectedPace);
            pills[i].setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    active ? 0xFFFF8B60 : 0x33FFFFFF));
            pills[i].setTextColor(active ? 0xFF111111 : 0xFFFFFFFF);
        }
    }

    private void updateMixtapeSummaryText(TextView summaryView) {
        Set<String> chosen = ReelsPreferencesManager.getMixtapeCategories(mSharedPreferences);
        if (chosen.isEmpty()) {
            summaryView.setText("All NSFW Categories (tap to customize)");
        } else if (chosen.size() == 1) {
            summaryView.setText("1 Category: " + chosen.iterator().next());
        } else {
            summaryView.setText(chosen.size() + " Categories selected");
        }
    }

    private void showMixtapeCategoryPickerDialog(TextView summaryView) {
        Map<String, List<String>> map = NsfwCategoryManager.loadCategories(this, mSharedPreferences);
        List<String> allCats = new ArrayList<>(map.keySet());
        if (allCats.isEmpty()) return;

        Set<String> saved = ReelsPreferencesManager.getMixtapeCategories(mSharedPreferences);
        String[] names = allCats.toArray(new String[0]);
        boolean[] checked = new boolean[names.length];
        for (int i = 0; i < names.length; i++) {
            checked[i] = saved.contains(names[i]);
        }

        new MaterialAlertDialogBuilder(this, R.style.MaterialAlertDialogTheme)
                .setTitle("Custom Mixtape Categories")
                .setMultiChoiceItems(names, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Done", (d, w) -> {
                    Set<String> updated = new HashSet<>();
                    for (int i = 0; i < names.length; i++) {
                        if (checked[i]) updated.add(names[i]);
                    }
                    ReelsPreferencesManager.saveMixtapeCategories(mSharedPreferences, updated);
                    updateMixtapeSummaryText(summaryView);
                })
                .setNeutralButton("Clear", (d, w) -> {
                    ReelsPreferencesManager.saveMixtapeCategories(mSharedPreferences, new HashSet<>());
                    updateMixtapeSummaryText(summaryView);
                })
                .show();
    }

    private void startGooningSession(boolean useMixtape, int pace,
                                     boolean flavorCumshots, boolean flavorAnal, boolean flavorLesbian,
                                     boolean flavorGroup, boolean flavorRough,
                                     boolean privacyShield, boolean haptics, boolean forceUnmute) {
        ReelsAdapter oldAdapter = getCurrentAdapter();
        wasMutedBeforeGooning = oldAdapter.isMuted();
        oldAdapter.releasePlayers();

        if (currentMode != MODE_GOONING && currentMode != MODE_BOOKMARKS) {
            preGooningMode = currentMode;
        }

        gooningUseMixtape = useMixtape;
        gooningPrivacyShield = privacyShield;
        gooningHaptics = haptics;
        gooningForceUnmute = forceUnmute;
        sessionBookmarksCount = 0;
        gooningFrontierPosition = 0;
        gooningProgrammaticAdvance = false;
        isImmersiveMode = false;
        standardControlsHidden = false;
        escalationManager.resetSession(pace, flavorCumshots, flavorAnal, flavorLesbian, flavorGroup, flavorRough);
        activeMixtapeKey = null;

        if (privacyShield) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }

        currentMode = MODE_GOONING;
        clearCurrentAdapter();
        gooningAdapter.setMuted(forceUnmute ? false : wasMutedBeforeGooning);
        viewPager.setAdapter(gooningAdapter);

        gooningStageBadge.setText(useMixtape ? "Mixtape" : escalationManager.getCurrentPhaseTitle());
        isMinimalHudVisible = true;
        applyWindowAndChromeState();
        scheduleHudAutoHide();
        fetchVideos();
    }

    private void exitGooningMode(boolean showSummary) {
        if (currentMode != MODE_GOONING) return;
        cancelHudAutoHide();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        gooningAdapter.releasePlayers();
        gooningAdapter.clear();
        isMinimalHudVisible = false;
        muteSubUndoBar.setVisibility(View.GONE);

        if (showSummary && sessionBookmarksCount > 0) {
            Toast.makeText(this, "Session complete • " + sessionBookmarksCount + " bookmarks saved", Toast.LENGTH_SHORT).show();
        }

        switchStandardMode(preGooningMode == MODE_GOONING || preGooningMode == MODE_BOOKMARKS ? MODE_NSFW : preGooningMode);
    }

    private void triggerPanicExit() {
        cancelHudAutoHide();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ReelsAdapter[] all = {sfwAdapter, nsfwAdapter, subscribedAdapter, gooningAdapter, bookmarksAdapter};
        for (ReelsAdapter a : all) {
            a.setMuted(true);
            a.pauseCurrentPlayer();
            a.releasePlayers();
        }
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && currentMode == MODE_GOONING) {
            long now = SystemClock.elapsedRealtime();
            if (now - lastVolumeDownTimeMs <= PANIC_VOLUME_WINDOW_MS) {
                triggerPanicExit();
                return true;
            }
            lastVolumeDownTimeMs = now;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void updateModeUI() {
        if (currentMode == MODE_NSFW) {
            currentModeTextView.setText("NSFW");
            if (lockedSubreddit == null) {
                categorySelectorContainer.setVisibility(View.VISIBLE);
                String selectedCategory = mSharedPreferences.getString(NsfwCategoryManager.PREF_SELECTED_CATEGORY_NAME, "All NSFW");
                categoryTextView.setText(selectedCategory != null ? selectedCategory : "All NSFW");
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
        if (currentMode == MODE_NSFW) return nsfwAdapter;
        if (currentMode == MODE_SUBSCRIBED) return subscribedAdapter;
        if (currentMode == MODE_GOONING) return gooningAdapter;
        if (currentMode == MODE_BOOKMARKS) return bookmarksAdapter;
        return sfwAdapter;
    }

    private int getCurrentPosition() {
        if (currentMode == MODE_NSFW) return nsfwPosition;
        if (currentMode == MODE_SUBSCRIBED) return subscribedPosition;
        if (currentMode == MODE_GOONING) return gooningPosition;
        if (currentMode == MODE_BOOKMARKS) return bookmarksPosition;
        return sfwPosition;
    }

    private Set<String> getPostIdSetForMode(int mode) {
        if (mode == MODE_NSFW) return nsfwPostIds;
        if (mode == MODE_SUBSCRIBED) return subscribedPostIds;
        if (mode == MODE_GOONING) return gooningPostIds;
        return sfwPostIds;
    }

    private ReelsAdapter getAdapterForMode(int mode) {
        if (mode == MODE_NSFW) return nsfwAdapter;
        if (mode == MODE_SUBSCRIBED) return subscribedAdapter;
        if (mode == MODE_GOONING) return gooningAdapter;
        if (mode == MODE_BOOKMARKS) return bookmarksAdapter;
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
        } else if (currentMode == MODE_GOONING) {
            gooningAfter = null;
            gooningPosition = 0;
            gooningFrontierPosition = 0;
        } else if (currentMode == MODE_BOOKMARKS) {
            bookmarksPosition = 0;
        } else {
            sfwAfter = null;
            sfwPosition = 0;
        }
        viewPager.setCurrentItem(0, false);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Interaction Listener
    // ─────────────────────────────────────────────────────────────────────

    private void handleGooningBookmark(Post post, int position) {
        boolean alreadyLocal = ReelsPreferencesManager.isLocallyBookmarked(mSharedPreferences, post.getId());
        if (!alreadyLocal) {
            sessionBookmarksCount++;
        }
        ReelsPreferencesManager.toggleLocalBookmark(mSharedPreferences, post, true);
        post.setSaved(true);
        escalationManager.onClipBookmarked(post.getSubredditName());
        updateMinimalBookmarkIcon(post);

        String token = mCurrentAccountSharedPreferences.getString(SharedPreferencesUtils.ACCESS_TOKEN, null);
        if (token != null && !Account.ANONYMOUS_ACCOUNT.equals(accountName)) {
            syncSaveToReddit(post, position, false, gooningAdapter);
        }
    }

    private void syncSaveToReddit(Post post, int position, boolean previousSaved, ReelsAdapter targetAdapter) {
        String token = mCurrentAccountSharedPreferences.getString(SharedPreferencesUtils.ACCESS_TOKEN, null);
        if (token == null) return;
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
                String token = mCurrentAccountSharedPreferences.getString(SharedPreferencesUtils.ACCESS_TOKEN, null);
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
                String token = mCurrentAccountSharedPreferences.getString(SharedPreferencesUtils.ACCESS_TOKEN, null);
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
                ReelsPreferencesManager.toggleLocalBookmark(mSharedPreferences, post, post.isSaved());
                syncSaveToReddit(post, position, previousSaved, getCurrentAdapter());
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
            public void onMoreClick(Post post, int position) {
                showMoreBottomSheet(post, position);
            }

            @Override
            public void onGooningBookmark(Post post, int position) {
                handleGooningBookmark(post, position);
            }

            @Override
            public void onSkipAndMuteSubreddit(Post post, int position) {
                String sub = post.getSubredditName();
                escalationManager.muteSubredditForSession(sub);
                gooningAdapter.removeSubredditPostsAfter(position, sub);

                if (sub != null && !sub.isEmpty()) {
                    lastMutedSubreddit = sub;
                    muteSubUndoText.setText("Muted r/" + sub);
                    muteSubBlockForeverBtn.setVisibility(View.VISIBLE);
                    muteSubUndoBar.setVisibility(View.VISIBLE);
                    if (muteUndoHideRunnable != null) hudHandler.removeCallbacks(muteUndoHideRunnable);
                    muteUndoHideRunnable = () -> muteSubUndoBar.setVisibility(View.GONE);
                    hudHandler.postDelayed(muteUndoHideRunnable, 2800L);
                }

                programmaticAdvanceGooningFrom(position);
            }

            @Override
            public void onMinimalHudToggleRequested() {
                revealMinimalHudTemporarily();
            }

            @Override
            public void onTwoFingerTap() {
                if (currentMode == MODE_GOONING) {
                    exitGooningMode(true);
                } else if (isImmersiveMode) {
                    toggleImmersiveMode(false);
                }
            }

            @Override
            public void onActiveWatchTick(long deltaMs, boolean clipCompleted) {
                if (currentMode != MODE_GOONING || gooningUseMixtape) return;
                boolean stageAdvanced = escalationManager.recordActiveWatch(deltaMs, clipCompleted);
                if (stageAdvanced) {
                    gooningStageBadge.setText(escalationManager.getCurrentPhaseTitle());
                    if (gooningHaptics) {
                        View root = findViewById(R.id.reels_root_container);
                        if (root != null) {
                            root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                        }
                    }
                    revealMinimalHudTemporarily();
                }
            }

            @Override
            public void onSavorLockChanged(boolean savorLocked) {
                if (currentMode == MODE_GOONING) {
                    updateMinimalLoopButtonUI(savorLocked);
                    if (savorLocked) {
                        escalationManager.onClipSavorLocked();
                    }
                }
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
                if (currentMode == MODE_GOONING && position == getCurrentPosition()) {
                    hudHandler.postDelayed(() -> {
                        if (currentMode == MODE_GOONING && getCurrentPosition() == position) {
                            programmaticAdvanceGooningFrom(position);
                        }
                    }, 250L);
                    return;
                }
                if (position == getCurrentPosition()) {
                    Toast.makeText(ReelsActivity.this, "Unable to play this video", Toast.LENGTH_SHORT).show();
                }
            }
        };
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onPostUpdateEvent(PostUpdateEventToPostList event) {
        if (event != null && event.post != null) {
            sfwAdapter.syncUpdatedPost(event.post);
            nsfwAdapter.syncUpdatedPost(event.post);
            subscribedAdapter.syncUpdatedPost(event.post);
            gooningAdapter.syncUpdatedPost(event.post);
            bookmarksAdapter.syncUpdatedPost(event.post);
        }
    }

    private void openPostDetail(Post post) {
        Intent intent = new Intent(this, ViewPostDetailActivity.class);
        intent.putExtra(ViewPostDetailActivity.EXTRA_POST_DATA, post);
        startActivity(intent);
        overridePendingTransition(R.anim.enter_from_right, R.anim.exit_to_left);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Empty State / Downloads
    // ─────────────────────────────────────────────────────────────────────

    private void showEmptyState(String title, String subtitle) {
        emptyTitleText.setText(title);
        emptySubtitleText.setText(subtitle);
        emptyStateContainer.setVisibility(View.VISIBLE);
    }

    private void hideEmptyState() {
        emptyStateContainer.setVisibility(View.GONE);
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

    // ─────────────────────────────────────────────────────────────────────
    // Anti-Clumping Diversity Feed Engine
    // ─────────────────────────────────────────────────────────────────────

    private List<String> drawBatchFromDeck(List<String> sourceSubs,
                                           List<String> deck,
                                           LinkedHashSet<String> cooldownSet,
                                           Set<String> blockedSubs,
                                           int batchSize) {
        if (deck.isEmpty()) {
            for (String s : sourceSubs) {
                if (s != null && !s.isEmpty() && !blockedSubs.contains(s.toLowerCase())) {
                    deck.add(s);
                }
            }
            Collections.shuffle(deck);
        }
        List<String> available = new ArrayList<>();
        for (String sub : deck) {
            if (!blockedSubs.contains(sub.toLowerCase()) && !cooldownSet.contains(sub)) {
                available.add(sub);
            }
        }
        if (available.size() < batchSize && deck.size() >= batchSize) {
            cooldownSet.clear();
            available.clear();
            for (String sub : deck) {
                if (!blockedSubs.contains(sub.toLowerCase())) {
                    available.add(sub);
                }
            }
            Collections.shuffle(available);
        } else if (available.isEmpty()) {
            cooldownSet.clear();
            for (String sub : deck) {
                if (!blockedSubs.contains(sub.toLowerCase())) {
                    available.add(sub);
                }
            }
            Collections.shuffle(available);
        }

        int count = Math.min(batchSize, available.size());
        List<String> chosen = new ArrayList<>(available.subList(0, count));
        cooldownSet.addAll(chosen);
        return chosen;
    }

    private void fetchVideos() {
        final int capturedMode = currentMode;
        if (capturedMode == MODE_BOOKMARKS) return;
        if (modeLoading[capturedMode]) return;
        modeLoading[capturedMode] = true;
        final int requestGen = fetchGeneration[capturedMode];
        if (capturedMode == currentMode) {
            hideEmptyState();
            progressBar.setVisibility(View.VISIBLE);
        }

        final Set<String> blockedSubs = ReelsPreferencesManager.getBlockedSubreddits(mSharedPreferences);
        final boolean fetchSubscribed = (capturedMode == MODE_SUBSCRIBED);
        final String subreddit;

        if (lockedSubreddit != null) {
            subreddit = lockedSubreddit;
        } else if (capturedMode == MODE_GOONING) {
            List<String> chosen;
            if (gooningUseMixtape) {
                Map<String, List<String>> categoriesMap = NsfwCategoryManager.loadCategories(this, mSharedPreferences);
                Set<String> mixCats = ReelsPreferencesManager.getMixtapeCategories(mSharedPreferences);
                String key = mixCats.toString();
                if (!key.equals(activeMixtapeKey) || mixtapeDeck.isEmpty()) {
                    activeMixtapeKey = key;
                    mixtapeDeck.clear();
                    mixtapeCooldownSet.clear();
                    List<String> rawSubs = new ArrayList<>();
                    if (mixCats.isEmpty()) {
                        rawSubs.addAll(NsfwCategoryManager.getAllSubreddits(categoriesMap));
                    } else {
                        for (String c : mixCats) {
                            List<String> cSubs = categoriesMap.get(c);
                            if (cSubs != null) rawSubs.addAll(cSubs);
                        }
                        if (rawSubs.isEmpty()) {
                            rawSubs.addAll(NsfwCategoryManager.getAllSubreddits(categoriesMap));
                        }
                    }
                    List<String> unmuted = new ArrayList<>();
                    for (String s : rawSubs) {
                        if (!escalationManager.isSubredditMutedInSession(s)) {
                            unmuted.add(s);
                        }
                    }
                    chosen = drawBatchFromDeck(unmuted, mixtapeDeck, mixtapeCooldownSet, blockedSubs, 16);
                } else {
                    List<String> filteredDeck = new ArrayList<>();
                    for (String s : mixtapeDeck) {
                        if (!escalationManager.isSubredditMutedInSession(s)) {
                            filteredDeck.add(s);
                        }
                    }
                    chosen = drawBatchFromDeck(filteredDeck, mixtapeDeck, mixtapeCooldownSet, blockedSubs, 16);
                }
            } else {
                chosen = escalationManager.buildEscalationBatch(this, mSharedPreferences, 15);
            }
            if (chosen.isEmpty()) {
                Collections.addAll(chosen, NSFW_POOL);
            }
            subreddit = joinSubreddits(chosen);
        } else if (!fetchSubscribed) {
            List<String> chosenBatch;
            if (capturedMode == MODE_NSFW) {
                Map<String, List<String>> categoriesMap = NsfwCategoryManager.loadCategories(this, mSharedPreferences);
                String selectedCategory = mSharedPreferences.getString(NsfwCategoryManager.PREF_SELECTED_CATEGORY_NAME, "All NSFW");
                if (selectedCategory == null) selectedCategory = "All NSFW";

                if (!selectedCategory.equals(activeCategoryKey) || currentCategoryDeck.isEmpty()) {
                    activeCategoryKey = selectedCategory;
                    currentCategoryDeck.clear();
                    categoryCooldownSet.clear();

                    List<String> subs;
                    if (selectedCategory.equals("All NSFW") || !categoriesMap.containsKey(selectedCategory)) {
                        Map<String, List<String>> liveActionOnly = new java.util.LinkedHashMap<>(categoriesMap);
                        liveActionOnly.remove("Hentai & Animated");
                        subs = NsfwCategoryManager.getAllSubreddits(liveActionOnly);
                    } else {
                        subs = categoriesMap.get(selectedCategory);
                    }
                    List<String> source = new ArrayList<>();
                    if (subs != null && !subs.isEmpty()) {
                        source.addAll(subs);
                    } else {
                        Collections.addAll(source, NSFW_POOL);
                    }
                    chosenBatch = drawBatchFromDeck(source, currentCategoryDeck, categoryCooldownSet, blockedSubs, 18);
                } else {
                    chosenBatch = drawBatchFromDeck(new ArrayList<>(), currentCategoryDeck, categoryCooldownSet, blockedSubs, 18);
                }
            } else {
                List<String> sfwSource = new ArrayList<>();
                Collections.addAll(sfwSource, SFW_POOL);
                chosenBatch = drawBatchFromDeck(sfwSource, sfwDeck, sfwCooldownSet, blockedSubs, 13);
            }
            if (chosenBatch.isEmpty()) {
                chosenBatch.add(capturedMode == MODE_NSFW ? "nsfw_gif" : "videos");
            }
            subreddit = joinSubreddits(chosenBatch);
        } else {
            subreddit = "popular";
        }

        String currentAfter = capturedMode == MODE_NSFW ? nsfwAfter
                : (capturedMode == MODE_SUBSCRIBED ? subscribedAfter
                : (capturedMode == MODE_GOONING ? gooningAfter : sfwAfter));

        String acctName = mCurrentAccountSharedPreferences.getString(
                SharedPreferencesUtils.ACCOUNT_NAME, Account.ANONYMOUS_ACCOUNT);
        if (acctName == null) acctName = Account.ANONYMOUS_ACCOUNT;

        RedditAPI api = Account.ANONYMOUS_ACCOUNT.equals(acctName)
                ? mRetrofit.create(RedditAPI.class)
                : mOauthRetrofit.create(RedditAPI.class);

        final String finalAccountName = acctName;
        final String finalSubreddit = subreddit;
        final boolean hideSeenEnabled = mSharedPreferences.getBoolean(PREF_HIDE_SEEN_REELS, false);
        final SortType.Type sortType = capturedMode == MODE_GOONING ? SortType.Type.HOT : currentSortType;
        final SortType.Time sortTime = capturedMode == MODE_GOONING ? null : currentSortTime;
        final ReelsAdapter targetAdapter = getAdapterForMode(capturedMode);
        final Set<String> seenIdsSet = getPostIdSetForMode(capturedMode);
        final int countBeforeAdd = targetAdapter.getItemCount();
        final List<String> recentTailSubs = targetAdapter.getTailSubreddits(5);

        Handler mainHandler = new Handler(Looper.getMainLooper());
        mExecutor.execute(() -> {
            try {
                retrofit2.Response<String> response;
                String token = mCurrentAccountSharedPreferences.getString(SharedPreferencesUtils.ACCESS_TOKEN, null);
                Map<String, String> oauthHeaders = APIUtils.getOAuthHeader(token);

                if (fetchSubscribed && !Account.ANONYMOUS_ACCOUNT.equals(finalAccountName)) {
                    response = api.getBestPostsListenableFuture(
                            sortType, sortTime, currentAfter, oauthHeaders).get();
                } else if (!Account.ANONYMOUS_ACCOUNT.equals(finalAccountName)) {
                    response = api.getSubredditBestPostsOauthListenableFuture(
                            finalSubreddit, sortType, sortTime, currentAfter, 100, oauthHeaders).get();
                } else {
                    response = api.getSubredditBestPostsListenableFuture(
                            finalSubreddit, sortType, sortTime, currentAfter, 100).get();
                }

                if (response != null && response.isSuccessful() && response.body() != null) {
                    PostFilter filter = new PostFilter();
                    filter.allowNSFW = true;
                    filter.containVideoType = true;
                    filter.containGifType = true;
                    filter.containTextType = false;
                    filter.containImageType = false;
                    filter.containLinkType = false;
                    filter.containGalleryType = false;

                    ReadPostsListInterface readList = NullReadPostsList.getInstance();
                    LinkedHashSet<Post> posts = ParsePost.parsePostsSync(response.body(), -1, filter, readList);
                    String newAfter = ParsePost.getLastItem(response.body());

                    List<Post> finalVideos = new ArrayList<>();
                    if (posts != null) {
                        Map<String, Integer> subCounts = new HashMap<>();
                        List<Post> validVideos = new ArrayList<>();
                        int maxPerSub = (lockedSubreddit != null) ? Integer.MAX_VALUE
                                : (capturedMode == MODE_SUBSCRIBED ? 3 : 2);

                        for (Post p : posts) {
                            if (p.getPostType() != Post.VIDEO_TYPE && p.getPostType() != Post.GIF_TYPE) continue;
                            if (p.getPostType() == Post.GIF_TYPE && (p.getMp4Variant() == null || p.getMp4Variant().isEmpty())) continue;

                            String postSub = p.getSubredditName() != null ? p.getSubredditName().toLowerCase() : "unknown";
                            if (blockedSubs.contains(postSub)) continue;
                            if (capturedMode == MODE_GOONING && escalationManager.isSubredditMutedInSession(postSub)) continue;

                            if (lockedSubreddit == null) {
                                if ((capturedMode == MODE_NSFW || capturedMode == MODE_GOONING) && !p.isNSFW()) continue;
                                if (capturedMode == MODE_SFW && p.isNSFW()) continue;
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

                            if (hideSeenEnabled && SeenPostsManager.hasSeen(mSharedPreferences, p.getId(), REELS_NAMESPACE)) {
                                continue;
                            }
                            if (!seenIdsSet.add(p.getId())) continue;

                            Integer existingCount = subCounts.get(postSub);
                            int count = existingCount != null ? existingCount : 0;
                            if (count < maxPerSub) {
                                subCounts.put(postSub, count + 1);
                                validVideos.add(p);
                            }
                        }

                        if (lockedSubreddit == null) {
                            finalVideos.addAll(ReelsEscalationManager.interleaveDiverseVideos(validVideos, recentTailSubs, 4));
                        } else {
                            finalVideos.addAll(validVideos);
                        }
                    }

                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed() || requestGen != fetchGeneration[capturedMode]) {
                            return;
                        }
                        if (capturedMode == MODE_NSFW) nsfwAfter = newAfter;
                        else if (capturedMode == MODE_SUBSCRIBED) subscribedAfter = newAfter;
                        else if (capturedMode == MODE_GOONING) gooningAfter = newAfter;
                        else sfwAfter = newAfter;

                        targetAdapter.addPosts(finalVideos);
                        modeLoading[capturedMode] = false;
                        if (capturedMode == currentMode) {
                            progressBar.setVisibility(View.GONE);
                        }

                        if (finalVideos.isEmpty()) {
                            emptyPageStreak[capturedMode]++;
                            if ((newAfter != null || capturedMode == MODE_GOONING)
                                    && emptyPageStreak[capturedMode] < MAX_EMPTY_PAGE_FETCHES) {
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
                                attachAutoAdvanceListenerIfNeeded(targetAdapter, 0);
                                if (capturedMode == MODE_GOONING) {
                                    updateMinimalBookmarkIcon(targetAdapter.getPostAt(0));
                                }
                            }
                        }
                    });
                } else {
                    mainHandler.post(() -> handleFetchFailure(capturedMode, requestGen, targetAdapter));
                }
            } catch (Exception e) {
                e.printStackTrace();
                mainHandler.post(() -> handleFetchFailure(capturedMode, requestGen, targetAdapter));
            }
        });
    }

    private void handleFetchFailure(int capturedMode, int requestGen, ReelsAdapter targetAdapter) {
        if (requestGen == fetchGeneration[capturedMode]) {
            modeLoading[capturedMode] = false;
            if (capturedMode == currentMode) {
                progressBar.setVisibility(View.GONE);
                if (targetAdapter.getItemCount() == 0) {
                    showEmptyState("Couldn't load videos", "Check your connection and tap retry");
                }
            }
        }
    }

    private static String joinSubreddits(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            sb.append(list.get(i));
            if (i < list.size() - 1) sb.append("+");
        }
        return sb.toString();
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
        cancelHudAutoHide();
        getCurrentAdapter().pauseCurrentPlayer();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        EventBus.getDefault().unregister(this);
        if (dwellRunnable != null) dwellHandler.removeCallbacks(dwellRunnable);
        if (landscapeRunnable != null) landscapeHandler.removeCallbacks(landscapeRunnable);
        if (touchUnlockRunnable != null) landscapeHandler.removeCallbacks(touchUnlockRunnable);
        cancelHudAutoHide();
        if (muteUndoHideRunnable != null) hudHandler.removeCallbacks(muteUndoHideRunnable);
        sfwAdapter.releasePlayers();
        subscribedAdapter.releasePlayers();
        nsfwAdapter.releasePlayers();
        gooningAdapter.releasePlayers();
        bookmarksAdapter.releasePlayers();
    }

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
        // Fullscreen black dark-mode UI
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
                startActivity(new Intent(this, SubscribedThingListingActivity.class));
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
