package ml.docilealligator.infinityforreddit.adapters;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.transition.TransitionManager;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.core.content.ContextCompat;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.request.RequestOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Executor;

import javax.inject.Provider;

import jp.wasabeef.glide.transformations.BlurTransformation;
import ml.docilealligator.infinityforreddit.FetchVideoLinkListener;
import ml.docilealligator.infinityforreddit.R;
import ml.docilealligator.infinityforreddit.activities.ReelsSettingsActivity;
import ml.docilealligator.infinityforreddit.apis.StreamableAPI;
import ml.docilealligator.infinityforreddit.post.FetchStreamableVideo;
import ml.docilealligator.infinityforreddit.post.Post;
import ml.docilealligator.infinityforreddit.thing.FetchRedgifsVideoLinks;
import ml.docilealligator.infinityforreddit.thing.StreamableVideo;
import ml.docilealligator.infinityforreddit.utils.APIUtils;
import ml.docilealligator.infinityforreddit.utils.Utils;
import okhttp3.OkHttpClient;
import retrofit2.Retrofit;

public class ReelsAdapter extends RecyclerView.Adapter<ReelsAdapter.ReelViewHolder> {

    public interface InteractionListener {
        void onUpvote(Post post, int position, int previousVoteType);
        void onDownvote(Post post, int position, int previousVoteType);
        void onComments(Post post);
        void onSave(Post post, int position, boolean previousSaved);
        void onShare(Post post);
        default void onDownload(Post post, int position) {}
        /** Called when the user taps "Open full post" or swipes left in Standard Mode. */
        void onOpenPost(Post post);
        void onSubredditClick(String subredditName);
        boolean isLoggedIn();
        void onLoginRequired();
        default void onVideoSizeDetected(int position, int width, int height) {}
        default void onVideoPlaybackFailed(Post post, int position) {}
        default void onMoreClick(Post post, int position) {}
        default void onGooningBookmark(Post post, int position) {}
        default void onSkipAndMuteSubreddit(Post post, int position) {}
        default void onMinimalHudToggleRequested() {}
        default void onTwoFingerTap() {}
        default void onActiveWatchTick(long deltaMs, boolean clipCompleted) {}
        default void onSavorLockChanged(boolean savorLocked) {}
    }

    public static final String PAYLOAD_VOTE_SAVE = "payload_vote_save";
    public static final String PAYLOAD_RESIZE_MODE = "payload_resize_mode";
    public static final String PAYLOAD_LAYOUT_METRICS = "payload_layout_metrics";
    public static final String PAYLOAD_SETTINGS = "payload_settings";
    public static final String PAYLOAD_QUALITY = "payload_quality";
    public static final String PAYLOAD_PLAYER_ATTACHED = "payload_player_attached";
    public static final String PAYLOAD_MUTE = "payload_mute";
    public static final String PAYLOAD_PLAYER_STATE = "payload_player_state";
    public static final String PAYLOAD_CHROME_MODE = "payload_chrome_mode";
    public static final String PAYLOAD_FIRST_FRAME = "payload_first_frame";

    private static final int COLOR_UPVOTED = 0xFFFF8B60;
    private static final int COLOR_DOWNVOTED = 0xFF9494FF;
    private static final int COLOR_SAVED = 0xFFFFEB3B;
    private static final int COLOR_DEFAULT = 0xFFFFFFFF;

    private static final int SWIPE_VELOCITY_THRESHOLD = 500;
    private static final int SWIPE_DISTANCE_THRESHOLD = 80;
    private static final long SHORT_CLIP_THRESHOLD_MS = 5000L;

    private final Context context;
    private final InteractionListener listener;
    private final List<Post> posts = new ArrayList<>();
    private final Map<String, Long> stableIds = new HashMap<>();
    private final Random random = new Random();
    private long nextStableId = 1L;
    private boolean showBottomNav = false;
    private int insetLeft = 0;
    private int insetRight = 0;
    private int insetBottom = 0;

    private boolean isImmersiveMode = false;
    private boolean isGooningMode = false;
    private boolean controlsHidden = false;
    private boolean isSavorLocked = false;

    private int currentPlayingPosition = -1;
    private boolean userPaused = false;
    private final Map<Integer, ExoPlayer> players = new HashMap<>();
    private final Map<Integer, String> playerUrls = new HashMap<>();
    private final Set<Integer> resolvingPositions = new HashSet<>();
    private final Set<Integer> bufferingPositions = new HashSet<>();
    private final Set<Integer> failedPositions = new HashSet<>();
    private final Set<Integer> triedFallbackPositions = new HashSet<>();
    private final Set<Integer> renderedFirstFramePositions = new HashSet<>();
    private final Map<Integer, Integer> shortClipLoopsDone = new HashMap<>();
    private boolean isMuted = false;

    @Nullable private DataSource.Factory cachedDataSourceFactory;
    @Nullable private Retrofit redgifsRetrofit;
    @Nullable private Provider<StreamableAPI> streamableApiProvider;
    @Nullable private Executor executor;
    @Nullable private SharedPreferences currentAccountSharedPreferences;

    private final Map<Integer, Integer> resizeModes = new HashMap<>();
    private final Map<Integer, Runnable> autoAdvanceListeners = new HashMap<>();

    public ReelsAdapter(Context context, InteractionListener listener) {
        this.context = context;
        this.listener = listener;
        setHasStableIds(true);
    }

    @OptIn(markerClass = UnstableApi.class)
    public void configureMediaDependencies(@Nullable SimpleCache simpleCache,
                                           @Nullable OkHttpClient media3OkHttpClient,
                                           @Nullable Retrofit redgifsRetrofit,
                                           @Nullable Provider<StreamableAPI> streamableApiProvider,
                                           @Nullable Executor executor,
                                           @Nullable SharedPreferences currentAccountSharedPreferences) {
        this.redgifsRetrofit = redgifsRetrofit;
        this.streamableApiProvider = streamableApiProvider;
        this.executor = executor;
        this.currentAccountSharedPreferences = currentAccountSharedPreferences;
        if (media3OkHttpClient != null) {
            DataSource.Factory upstream = new OkHttpDataSource.Factory(media3OkHttpClient)
                    .setUserAgent(APIUtils.USER_AGENT);
            if (simpleCache != null) {
                this.cachedDataSourceFactory = new CacheDataSource.Factory()
                        .setCache(simpleCache)
                        .setUpstreamDataSourceFactory(upstream);
            } else {
                this.cachedDataSourceFactory = upstream;
            }
        }
    }

    @Override
    public long getItemId(int position) {
        if (position < 0 || position >= posts.size()) return RecyclerView.NO_ID;
        String id = posts.get(position).getId();
        Long stableId = stableIds.get(id);
        if (stableId == null) {
            stableId = nextStableId++;
            stableIds.put(id, stableId);
        }
        return stableId;
    }

    public boolean isMuted() {
        return isMuted;
    }

    public void setMuted(boolean muted) {
        if (this.isMuted != muted) {
            this.isMuted = muted;
            for (ExoPlayer p : players.values()) {
                if (p != null) p.setVolume(muted ? 0f : 1f);
            }
            if (!posts.isEmpty()) {
                notifyItemRangeChanged(0, posts.size(), PAYLOAD_MUTE);
            }
        }
    }

    public void setChromeModes(boolean immersiveMode, boolean gooningMode, boolean controlsHidden) {
        this.isImmersiveMode = immersiveMode;
        this.isGooningMode = gooningMode;
        this.controlsHidden = controlsHidden;
        if (!gooningMode) {
            this.isSavorLocked = false;
        }
        if (!posts.isEmpty()) {
            notifyItemRangeChanged(0, posts.size(), PAYLOAD_CHROME_MODE);
        }
    }

    public void setSavorLocked(boolean locked) {
        if (this.isSavorLocked != locked) {
            this.isSavorLocked = locked;
            listener.onSavorLockChanged(locked);
            if (!posts.isEmpty() && currentPlayingPosition >= 0 && currentPlayingPosition < posts.size()) {
                notifyItemChanged(currentPlayingPosition, PAYLOAD_CHROME_MODE);
            }
        }
    }

    public boolean isSavorLocked() {
        return isSavorLocked;
    }

    public boolean toggleQuality() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        boolean isHd = sp.getBoolean(ReelsSettingsActivity.PREF_QUALITY_HD, true);
        boolean newHd = !isHd;
        sp.edit().putBoolean(ReelsSettingsActivity.PREF_QUALITY_HD, newHd).apply();

        for (Map.Entry<Integer, ExoPlayer> entry : players.entrySet()) {
            ExoPlayer p = entry.getValue();
            if (p == null) continue;
            applyQualityToPlayer(p, newHd);
            Integer pPosObj = entry.getKey();
            if (pPosObj == null) continue;
            int pPos = pPosObj;
            String curUrl = playerUrls.get(pPos);
            if (curUrl != null && !curUrl.contains(".m3u8")) {
                String newUrl = getQualityAdjustedUrl(curUrl, newHd);
                if (newUrl != null && !newUrl.equals(curUrl)) {
                    long resumePos = p.getCurrentPosition();
                    boolean wasPlaying = p.getPlayWhenReady();
                    playerUrls.put(pPos, newUrl);
                    p.setMediaSource(buildMediaSource(newUrl));
                    p.prepare();
                    p.seekTo(resumePos);
                    p.setPlayWhenReady(wasPlaying);
                }
            }
        }
        if (!posts.isEmpty()) {
            notifyItemRangeChanged(0, posts.size(), PAYLOAD_QUALITY);
        }
        return newHd;
    }

    public void setSystemInsets(int left, int right, int bottom) {
        if (this.insetLeft != left || this.insetRight != right || this.insetBottom != bottom) {
            this.insetLeft = left;
            this.insetRight = right;
            this.insetBottom = bottom;
            refreshLayoutMetrics();
        }
    }

    public void setShowBottomNav(boolean show) {
        if (this.showBottomNav != show) {
            this.showBottomNav = show;
            if (!posts.isEmpty()) {
                notifyItemRangeChanged(0, posts.size(), PAYLOAD_LAYOUT_METRICS);
            }
        }
    }

    public void refreshLayoutMetrics() {
        if (!posts.isEmpty()) {
            notifyItemRangeChanged(0, posts.size(), PAYLOAD_LAYOUT_METRICS);
        }
    }

    public void refreshSettingsUI() {
        if (!posts.isEmpty()) {
            notifyItemRangeChanged(0, posts.size(), PAYLOAD_SETTINGS);
        }
    }

    public void revertVote(int position, int previousVoteType) {
        if (position >= 0 && position < posts.size()) {
            posts.get(position).setVoteType(previousVoteType);
            notifyItemChanged(position, PAYLOAD_VOTE_SAVE);
        }
    }

    public void revertSave(int position, boolean previousSaved) {
        if (position >= 0 && position < posts.size()) {
            posts.get(position).setSaved(previousSaved);
            notifyItemChanged(position, PAYLOAD_VOTE_SAVE);
        }
    }

    public void syncUpdatedPost(Post updatedPost) {
        for (int i = 0; i < posts.size(); i++) {
            if (posts.get(i).getId().equals(updatedPost.getId())) {
                Post existing = posts.get(i);
                existing.setVoteType(updatedPost.getVoteType());
                existing.setScore(updatedPost.getScore());
                existing.setSaved(updatedPost.isSaved());
                existing.setNComments(updatedPost.getNComments());
                notifyItemChanged(i, PAYLOAD_VOTE_SAVE);
                break;
            }
        }
    }

    public void setResizeMode(int resizeMode, int position) {
        Integer prev = resizeModes.get(position);
        if (prev != null && prev == resizeMode) return;
        resizeModes.put(position, resizeMode);
        if (position >= 0 && position < posts.size()) {
            notifyItemChanged(position, PAYLOAD_RESIZE_MODE);
        }
    }

    public void setAutoAdvanceListener(int position, @Nullable Runnable callback) {
        if (callback == null) {
            autoAdvanceListeners.remove(position);
        } else {
            autoAdvanceListeners.put(position, callback);
        }
    }

    public void addPosts(List<Post> newPosts) {
        int start = posts.size();
        posts.addAll(newPosts);
        notifyItemRangeInserted(start, newPosts.size());
    }

    public List<String> getTailSubreddits(int count) {
        List<String> tail = new ArrayList<>();
        if (posts.isEmpty() || count <= 0) return tail;
        int start = Math.max(0, posts.size() - count);
        for (int i = start; i < posts.size(); i++) {
            String sub = posts.get(i).getSubredditName();
            if (sub != null && !sub.isEmpty()) {
                tail.add(sub);
            }
        }
        return tail;
    }

    /**
     * Purges any upcoming posts strictly after [afterPosition] belonging to [subredditName],
     * releasing preloaded players strictly past [afterPosition] so queue indices stay consistent.
     */
    public int removeSubredditPostsAfter(int afterPosition, @Nullable String subredditName) {
        if (subredditName == null || subredditName.trim().isEmpty()) return 0;
        String target = subredditName.trim().toLowerCase();

        // Release any preloaded players past afterPosition so shifted indices rebind cleanly
        Iterator<Map.Entry<Integer, ExoPlayer>> it = players.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, ExoPlayer> entry = it.next();
            Integer pos = entry.getKey();
            if (pos != null && pos > afterPosition) {
                ExoPlayer p = entry.getValue();
                if (p != null) {
                    p.stop();
                    p.release();
                }
                playerUrls.remove(pos);
                resolvingPositions.remove(pos);
                bufferingPositions.remove(pos);
                failedPositions.remove(pos);
                triedFallbackPositions.remove(pos);
                renderedFirstFramePositions.remove(pos);
                shortClipLoopsDone.remove(pos);
                autoAdvanceListeners.remove(pos);
                it.remove();
            }
        }

        int removed = 0;
        for (int i = posts.size() - 1; i > afterPosition; i--) {
            String sub = posts.get(i).getSubredditName();
            if (sub != null && sub.trim().equalsIgnoreCase(target)) {
                posts.remove(i);
                resizeModes.remove(i);
                removed++;
            }
        }
        if (removed > 0) {
            notifyDataSetChanged();
        }
        return removed;
    }

    @Nullable
    public Post getPostAt(int position) {
        if (position >= 0 && position < posts.size()) {
            return posts.get(position);
        }
        return null;
    }

    public void releasePlayers() {
        for (ExoPlayer player : players.values()) {
            if (player != null) {
                player.stop();
                player.release();
            }
        }
        players.clear();
        playerUrls.clear();
        resolvingPositions.clear();
        bufferingPositions.clear();
        failedPositions.clear();
        triedFallbackPositions.clear();
        renderedFirstFramePositions.clear();
        shortClipLoopsDone.clear();
    }

    public void clear() {
        releasePlayers();
        posts.clear();
        stableIds.clear();
        resizeModes.clear();
        autoAdvanceListeners.clear();
        currentPlayingPosition = -1;
        userPaused = false;
        isSavorLocked = false;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ReelViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_reel, parent, false);
        return new ReelViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ReelViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position);
            return;
        }
        Post post = posts.get(position);
        for (Object payload : payloads) {
            if (PAYLOAD_VOTE_SAVE.equals(payload)) {
                updateVoteUI(holder, post);
            } else if (PAYLOAD_RESIZE_MODE.equals(payload)) {
                Integer storedResize = resizeModes.get(position);
                int resizeMode = storedResize != null
                        ? storedResize
                        : AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH;
                holder.playerView.setResizeMode(resizeMode);
            } else if (PAYLOAD_LAYOUT_METRICS.equals(payload)) {
                applyLayoutMetrics(holder);
            } else if (PAYLOAD_SETTINGS.equals(payload) || PAYLOAD_QUALITY.equals(payload)) {
                applySettingsUI(holder);
            } else if (PAYLOAD_MUTE.equals(payload)) {
                holder.muteButton.setImageResource(isMuted ? R.drawable.ic_mute_24dp : R.drawable.ic_unmute_24dp);
            } else if (PAYLOAD_PLAYER_ATTACHED.equals(payload)) {
                ExoPlayer existingPlayer = players.get(position);
                if (holder.playerView.getPlayer() != existingPlayer) {
                    holder.playerView.setPlayer(existingPlayer);
                }
                syncPlayerFadeAlpha(holder, position, existingPlayer);
                updatePlayerStateUI(holder, position, existingPlayer);
                syncSeekBarToPlayer(holder, existingPlayer);
            } else if (PAYLOAD_PLAYER_STATE.equals(payload)) {
                updatePlayerStateUI(holder, position, players.get(position));
            } else if (PAYLOAD_CHROME_MODE.equals(payload)) {
                applyChromeVisibility(holder, position, true);
            } else if (PAYLOAD_FIRST_FRAME.equals(payload)) {
                holder.playerView.animate().cancel();
                holder.playerView.animate().alpha(1f).setDuration(150).start();
            }
        }
    }

    @Override
    public void onBindViewHolder(@NonNull ReelViewHolder holder, int position) {
        Post post = posts.get(position);

        holder.isTitleExpanded = false;
        holder.titleText.setMaxLines(2);
        holder.titleText.setText(post.getTitle());
        holder.subredditText.setText("r/" + post.getSubredditName());
        holder.authorText.setText("u/" + post.getAuthor());
        holder.commentsCountText.setText(Utils.getNVotes(false, post.getNComments()));

        loadSubredditIcon(holder, post);
        loadAmbientBackdrop(holder, post);
        updateVoteUI(holder, post);

        ExoPlayer existingPlayer = players.get(position);
        holder.playerView.setPlayer(existingPlayer);
        syncPlayerFadeAlpha(holder, position, existingPlayer);

        Integer storedResize = resizeModes.get(position);
        int resizeMode = storedResize != null
                ? storedResize
                : AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH;
        holder.playerView.setResizeMode(resizeMode);

        boolean showPause = (position == currentPlayingPosition) && userPaused;
        holder.pauseIndicator.setVisibility(showPause ? View.VISIBLE : View.GONE);
        holder.pauseIndicator.setAlpha(showPause ? 1f : 0f);
        holder.speedUpPill.setVisibility(View.GONE);
        holder.scrubTimePill.setVisibility(View.GONE);
        holder.muteButton.setImageResource(isMuted ? R.drawable.ic_mute_24dp : R.drawable.ic_unmute_24dp);

        updatePlayerStateUI(holder, position, existingPlayer);
        applySettingsUI(holder);
        applyLayoutMetrics(holder);
        applyChromeVisibility(holder, position, false);
        syncSeekBarToPlayer(holder, existingPlayer);
    }

    private void syncPlayerFadeAlpha(@NonNull ReelViewHolder holder, int position, @Nullable ExoPlayer player) {
        holder.playerView.animate().cancel();
        boolean ready = renderedFirstFramePositions.contains(position)
                || (player != null && player.getPlaybackState() == Player.STATE_READY && player.getVideoSize().width > 0);
        holder.playerView.setAlpha(ready ? 1f : 0f);
    }

    private void loadSubredditIcon(@NonNull ReelViewHolder holder, @NonNull Post post) {
        String iconUrl = post.getSubredditIconUrl();
        if (iconUrl != null && !iconUrl.isEmpty() && iconUrl.startsWith("http")) {
            Glide.with(holder.subredditIconImage)
                    .load(iconUrl)
                    .apply(RequestOptions.circleCropTransform())
                    .placeholder(R.drawable.subreddit_default_icon)
                    .error(R.drawable.subreddit_default_icon)
                    .into(holder.subredditIconImage);
        } else {
            Glide.with(holder.subredditIconImage).clear(holder.subredditIconImage);
            holder.subredditIconImage.setImageResource(R.drawable.subreddit_default_icon);
        }
    }

    private void loadAmbientBackdrop(@NonNull ReelViewHolder holder, @NonNull Post post) {
        String previewUrl = null;
        ArrayList<Post.Preview> previews = post.getPreviews();
        if (previews != null && !previews.isEmpty()) {
            int idx = Math.min(2, previews.size() - 1);
            previewUrl = previews.get(idx).getPreviewUrl();
            if (previewUrl == null || previewUrl.isEmpty()) {
                previewUrl = previews.get(0).getPreviewUrl();
            }
        }
        if ((previewUrl == null || previewUrl.isEmpty())
                && post.getThumbnailUrl() != null
                && post.getThumbnailUrl().startsWith("http")) {
            previewUrl = post.getThumbnailUrl();
        }
        if (previewUrl != null && !previewUrl.isEmpty()) {
            Glide.with(holder.ambientBackdropImage)
                    .load(previewUrl)
                    .override(240, 240)
                    .transform(new BlurTransformation(25, 4))
                    .transition(DrawableTransitionOptions.withCrossFade(200))
                    .into(holder.ambientBackdropImage);
        } else {
            Glide.with(holder.ambientBackdropImage).clear(holder.ambientBackdropImage);
            holder.ambientBackdropImage.setImageDrawable(null);
        }
    }

    private void applyChromeVisibility(@NonNull ReelViewHolder holder, int position, boolean animate) {
        boolean hideOverlays = isGooningMode || isImmersiveMode || controlsHidden;
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        boolean showSeekPref = sp.getBoolean(ReelsSettingsActivity.PREF_SHOW_SEEKBAR, true);

        boolean showBottomUi = !hideOverlays;
        boolean showSeek = !isGooningMode && !isImmersiveMode && !controlsHidden && showSeekPref;

        setViewVisibilityAnimated(holder.infoContainer, showBottomUi, animate);
        setViewVisibilityAnimated(holder.actionsContainer, showBottomUi, animate);
        setViewVisibilityAnimated(holder.bottomScrim, showBottomUi, animate);
        setViewVisibilityAnimated(holder.seekBar, showSeek, animate);

        boolean showSavorPill = isGooningMode && isSavorLocked && position == currentPlayingPosition;
        if (holder.savorLockPill != null) {
            holder.savorLockPill.setVisibility(showSavorPill ? View.VISIBLE : View.GONE);
        }
    }

    private void setViewVisibilityAnimated(@Nullable View v, boolean visible, boolean animate) {
        if (v == null) return;
        v.animate().cancel();
        if (visible) {
            if (v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.99f) {
                v.setVisibility(View.VISIBLE);
                if (animate) {
                    v.animate().alpha(1f).setDuration(200).start();
                } else {
                    v.setAlpha(1f);
                }
            }
        } else {
            if (v.getVisibility() == View.VISIBLE) {
                if (animate) {
                    v.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                        if (v.getAlpha() <= 0.05f) {
                            v.setVisibility(View.GONE);
                        }
                    }).start();
                } else {
                    v.setAlpha(0f);
                    v.setVisibility(View.GONE);
                }
            }
        }
    }

    private void updatePlayerStateUI(@NonNull ReelViewHolder holder, int position, @Nullable ExoPlayer player) {
        boolean isFailed = failedPositions.contains(position);
        boolean isBuffering = !isFailed && (resolvingPositions.contains(position)
                || bufferingPositions.contains(position)
                || (player != null && player.getPlaybackState() == Player.STATE_BUFFERING));
        holder.videoErrorContainer.setVisibility(isFailed ? View.VISIBLE : View.GONE);
        holder.bufferingProgressBar.setVisibility(isBuffering ? View.VISIBLE : View.GONE);
    }

    private void syncSeekBarToPlayer(@NonNull ReelViewHolder holder, @Nullable ExoPlayer player) {
        if (player != null) {
            long duration = player.getDuration();
            if (duration > 0) {
                holder.seekBar.setMax((int) duration);
                holder.seekBar.setProgress((int) Math.max(0L, player.getCurrentPosition()));
                return;
            }
        }
        holder.seekBar.setMax(100);
        holder.seekBar.setProgress(0);
    }

    private void applySettingsUI(@NonNull ReelViewHolder holder) {
        if (isGooningMode || isImmersiveMode || controlsHidden) {
            holder.seekBar.setVisibility(View.GONE);
            return;
        }
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        boolean showSeekbar = sp.getBoolean(ReelsSettingsActivity.PREF_SHOW_SEEKBAR, true);
        holder.seekBar.setVisibility(showSeekbar ? View.VISIBLE : View.GONE);
    }

    private void applyLayoutMetrics(@NonNull ReelViewHolder holder) {
        boolean isLandscape = context.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        boolean isNavVisible = showBottomNav && !isLandscape;
        float density = context.getResources().getDisplayMetrics().density;
        int navOffsetPx = isNavVisible ? (int) (70 * density) : 0;

        if (holder.seekBar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) holder.seekBar.getLayoutParams();
            int targetBottom = (int) (8 * density) + navOffsetPx + insetBottom;
            int targetStart = (int) (14 * density) + insetLeft;
            int targetEnd = (int) (14 * density) + insetRight;
            if (p.bottomMargin != targetBottom || p.getMarginStart() != targetStart || p.getMarginEnd() != targetEnd) {
                p.bottomMargin = targetBottom;
                p.setMarginStart(targetStart);
                p.setMarginEnd(targetEnd);
                holder.seekBar.setLayoutParams(p);
            }
        }
        if (holder.infoContainer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) holder.infoContainer.getLayoutParams();
            int targetBottom = (int) (30 * density) + navOffsetPx + insetBottom;
            int targetStart = (int) (16 * density) + insetLeft;
            if (p.bottomMargin != targetBottom || p.getMarginStart() != targetStart) {
                p.bottomMargin = targetBottom;
                p.setMarginStart(targetStart);
                holder.infoContainer.setLayoutParams(p);
            }
        }
        if (holder.actionsContainer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) holder.actionsContainer.getLayoutParams();
            int targetBottom = (int) ((isLandscape ? 10 : 30) * density) + navOffsetPx + insetBottom;
            int targetEnd = (int) (14 * density) + insetRight;
            if (p.bottomMargin != targetBottom || p.getMarginEnd() != targetEnd) {
                p.bottomMargin = targetBottom;
                p.setMarginEnd(targetEnd);
                holder.actionsContainer.setLayoutParams(p);
            }

            int iconSizePx = (int) ((isLandscape ? 32 : 40) * density);
            int iconPadPx = (int) ((isLandscape ? 6 : 8) * density);
            int muteSizePx = (int) ((isLandscape ? 32 : 36) * density);
            ImageView[] actionIcons = new ImageView[]{
                    holder.upvoteButton, holder.downvoteButton, holder.commentsButton,
                    holder.shareButton, holder.moreButton
            };
            for (ImageView iv : actionIcons) {
                ViewGroup.LayoutParams lp = iv.getLayoutParams();
                if (lp.width != iconSizePx || lp.height != iconSizePx) {
                    lp.width = iconSizePx;
                    lp.height = iconSizePx;
                    iv.setLayoutParams(lp);
                }
                if (iv.getPaddingTop() != iconPadPx) {
                    iv.setPadding(iconPadPx, iconPadPx, iconPadPx, iconPadPx);
                }
            }
            ViewGroup.LayoutParams muteLp = holder.muteButton.getLayoutParams();
            if (muteLp.width != muteSizePx || muteLp.height != muteSizePx) {
                muteLp.width = muteSizePx;
                muteLp.height = muteSizePx;
                holder.muteButton.setLayoutParams(muteLp);
            }
            if (holder.muteButton.getPaddingTop() != iconPadPx) {
                holder.muteButton.setPadding(iconPadPx, iconPadPx, iconPadPx, iconPadPx);
            }

            int actionChildMarginPx = (int) ((isLandscape ? 4 : 10) * density);
            View[] actionViewsWithMargin = new View[]{
                    holder.scoreText, holder.downvoteButton, holder.commentsCountText,
                    holder.shareButton, holder.moreButton
            };
            for (View v : actionViewsWithMargin) {
                if (v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams mp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
                    if (mp.bottomMargin != actionChildMarginPx) {
                        mp.bottomMargin = actionChildMarginPx;
                        v.setLayoutParams(mp);
                    }
                }
            }
        }
    }

    public static void applyQualityToPlayer(@Nullable ExoPlayer player, boolean preferHd) {
        if (player == null) return;
        if (preferHd) {
            player.setTrackSelectionParameters(
                    player.getTrackSelectionParameters().buildUpon()
                            .setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE)
                            .setMaxVideoBitrate(Integer.MAX_VALUE)
                            .build());
        } else {
            player.setTrackSelectionParameters(
                    player.getTrackSelectionParameters().buildUpon()
                            .setMaxVideoSize(854, 480)
                            .setMaxVideoBitrate(1_200_000)
                            .build());
        }
    }

    private void updateVoteUI(ReelViewHolder holder, Post post) {
        int voteType = post.getVoteType();
        int displayScore = post.getScore() + voteType;
        holder.scoreText.setText(Utils.getNVotes(false, displayScore));
        holder.upvoteButton.setImageResource(voteType == 1 ? R.drawable.ic_upvote_filled_24dp : R.drawable.ic_upvote_24dp);
        holder.downvoteButton.setImageResource(voteType == -1 ? R.drawable.ic_downvote_filled_24dp : R.drawable.ic_downvote_24dp);
        holder.upvoteButton.setColorFilter(voteType == 1 ? COLOR_UPVOTED : COLOR_DEFAULT,
                android.graphics.PorterDuff.Mode.SRC_IN);
        holder.downvoteButton.setColorFilter(voteType == -1 ? COLOR_DOWNVOTED : COLOR_DEFAULT,
                android.graphics.PorterDuff.Mode.SRC_IN);
        holder.scoreText.setTextColor(voteType == 1 ? COLOR_UPVOTED
                : (voteType == -1 ? COLOR_DOWNVOTED : COLOR_DEFAULT));
    }

    @Override
    public void onViewRecycled(@NonNull ReelViewHolder holder) {
        super.onViewRecycled(holder);
        holder.stopUpdatingProgress();
        holder.playerView.setPlayer(null);
        Glide.with(holder.ambientBackdropImage).clear(holder.ambientBackdropImage);
        Glide.with(holder.subredditIconImage).clear(holder.subredditIconImage);
    }

    @Override
    public void onViewAttachedToWindow(@NonNull ReelViewHolder holder) {
        super.onViewAttachedToWindow(holder);
        holder.startUpdatingProgress();
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull ReelViewHolder holder) {
        super.onViewDetachedFromWindow(holder);
        holder.stopUpdatingProgress();
        holder.cancelSpeedUp();
    }

    @Override
    public int getItemCount() {
        return posts.size();
    }

    @OptIn(markerClass = UnstableApi.class)
    private MediaSource buildMediaSource(String url) {
        DataSource.Factory dataSourceFactory = cachedDataSourceFactory != null
                ? cachedDataSourceFactory
                : new DefaultDataSource.Factory(context);
        if (url.contains(".m3u8")) {
            return new HlsMediaSource.Factory(dataSourceFactory)
                    .createMediaSource(MediaItem.fromUri(Uri.parse(url)));
        }
        return new ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(Uri.parse(url)));
    }

    @OptIn(markerClass = UnstableApi.class)
    public void playVideoAt(int position) {
        if (position != currentPlayingPosition) {
            userPaused = false;
            if (isSavorLocked) {
                setSavorLocked(false);
            }
            shortClipLoopsDone.remove(position);
        }
        currentPlayingPosition = position;

        // Release players outside the [-1, +1] window
        List<Integer> toRemove = new ArrayList<>();
        for (Integer pos : players.keySet()) {
            if (pos != null && (pos < position - 1 || pos > position + 1)) {
                toRemove.add(pos);
            }
        }
        for (Integer pos : toRemove) {
            ExoPlayer p = players.remove(pos);
            playerUrls.remove(pos);
            bufferingPositions.remove(pos);
            failedPositions.remove(pos);
            triedFallbackPositions.remove(pos);
            renderedFirstFramePositions.remove(pos);
            shortClipLoopsDone.remove(pos);
            if (p != null) {
                p.stop();
                p.release();
            }
        }

        // Create or update players for [position-1, position, position+1]
        for (int i = position - 1; i <= position + 1; i++) {
            if (i < 0 || i >= posts.size()) continue;
            ExoPlayer existing = players.get(i);
            if (existing == null) {
                preparePlayerForPosition(i);
            } else {
                existing.setVolume(isMuted ? 0f : 1f);
                if (i != position) {
                    existing.setPlaybackParameters(PlaybackParameters.DEFAULT);
                    existing.setPlayWhenReady(false);
                } else {
                    if (existing.getPlaybackState() == Player.STATE_ENDED) {
                        existing.seekTo(0);
                    }
                    existing.setPlayWhenReady(!userPaused);
                }
            }
        }
    }

    @OptIn(markerClass = UnstableApi.class)
    private void preparePlayerForPosition(int i) {
        if (i < 0 || i >= posts.size() || players.containsKey(i)) return;
        Post post = posts.get(i);

        if (post.getPostType() == Post.GIF_TYPE) {
            String mp4Variant = post.getMp4Variant();
            if (mp4Variant != null && !mp4Variant.isEmpty()) {
                createAndAttachPlayer(i, post, mp4Variant);
            } else {
                listener.onVideoPlaybackFailed(post, i);
            }
            return;
        }

        if (post.isStreamable() && !post.isLoadedStreamableVideoAlready()
                && streamableApiProvider != null && executor != null) {
            String shortCode = post.getStreamableShortCode();
            if (shortCode != null && !shortCode.isEmpty() && resolvingPositions.add(i)) {
                notifyItemChanged(i, PAYLOAD_PLAYER_STATE);
                FetchStreamableVideo.fetchStreamableVideoInRecyclerViewAdapter(
                        executor,
                        new Handler(Looper.getMainLooper()),
                        streamableApiProvider.get().getStreamableData(shortCode),
                        new FetchVideoLinkListener() {
                            @Override
                            public void onFetchStreamableVideoLinkSuccess(StreamableVideo streamableVideo) {
                                resolvingPositions.remove(i);
                                StreamableVideo.Media media = streamableVideo.mp4 != null ? streamableVideo.mp4 : streamableVideo.mp4Mobile;
                                if (media != null && media.url != null && !media.url.isEmpty()) {
                                    post.setVideoUrl(media.url);
                                    post.setVideoDownloadUrl(media.url);
                                    post.setLoadedStreamableVideoAlready(true);
                                    if (i >= currentPlayingPosition - 1 && i <= currentPlayingPosition + 1 && i < posts.size() && posts.get(i) == post) {
                                        createAndAttachPlayer(i, post, media.url);
                                    }
                                } else {
                                    failedPositions.add(i);
                                    notifyItemChanged(i, PAYLOAD_PLAYER_STATE);
                                    listener.onVideoPlaybackFailed(post, i);
                                }
                            }

                            @Override
                            public void failed(@Nullable Integer messageRes) {
                                resolvingPositions.remove(i);
                                String fallback = post.getVideoFallBackDirectUrl();
                                if (fallback != null && !fallback.isEmpty() && i >= currentPlayingPosition - 1 && i <= currentPlayingPosition + 1) {
                                    createAndAttachPlayer(i, post, fallback);
                                } else {
                                    failedPositions.add(i);
                                    notifyItemChanged(i, PAYLOAD_PLAYER_STATE);
                                    listener.onVideoPlaybackFailed(post, i);
                                }
                            }
                        });
                return;
            }
        }

        if (post.isRedgifs() && !post.isLoadedStreamableVideoAlready()
                && redgifsRetrofit != null && executor != null && currentAccountSharedPreferences != null) {
            String redgifsId = post.getRedgifsId();
            if (redgifsId != null && !redgifsId.isEmpty() && resolvingPositions.add(i)) {
                notifyItemChanged(i, PAYLOAD_PLAYER_STATE);
                if (redgifsId.contains("-")) {
                    redgifsId = redgifsId.substring(0, redgifsId.indexOf('-'));
                }
                FetchRedgifsVideoLinks.fetchRedgifsVideoLinks(
                        executor,
                        new Handler(Looper.getMainLooper()),
                        redgifsRetrofit,
                        currentAccountSharedPreferences,
                        redgifsId,
                        new FetchVideoLinkListener() {
                            @Override
                            public void onFetchRedgifsVideoLinkSuccess(String webm, String mp4) {
                                resolvingPositions.remove(i);
                                if (mp4 != null && !mp4.isEmpty()) {
                                    post.setVideoUrl(mp4);
                                    post.setVideoDownloadUrl(mp4);
                                    post.setLoadedStreamableVideoAlready(true);
                                    if (i >= currentPlayingPosition - 1 && i <= currentPlayingPosition + 1 && i < posts.size() && posts.get(i) == post) {
                                        createAndAttachPlayer(i, post, mp4);
                                    }
                                } else {
                                    fallbackAfterRedgifsResolve(i, post);
                                }
                            }

                            @Override
                            public void failed(@Nullable Integer messageRes) {
                                resolvingPositions.remove(i);
                                fallbackAfterRedgifsResolve(i, post);
                            }
                        });
                return;
            }
        }

        String rawUrl = post.getVideoUrl();
        if (rawUrl == null || rawUrl.isEmpty()) {
            rawUrl = post.getUrl();
        }
        if (rawUrl == null || rawUrl.isEmpty()) {
            failedPositions.add(i);
            notifyItemChanged(i, PAYLOAD_PLAYER_STATE);
            listener.onVideoPlaybackFailed(post, i);
            return;
        }
        createAndAttachPlayer(i, post, rawUrl);
    }

    private void fallbackAfterRedgifsResolve(int i, Post post) {
        if (i < currentPlayingPosition - 1 || i > currentPlayingPosition + 1 || i >= posts.size() || posts.get(i) != post) {
            return;
        }
        String rawUrl = post.getVideoUrl();
        if (rawUrl == null || rawUrl.isEmpty()) rawUrl = post.getVideoFallBackDirectUrl();
        if (rawUrl != null && !rawUrl.isEmpty()) {
            createAndAttachPlayer(i, post, rawUrl);
        } else {
            failedPositions.add(i);
            notifyItemChanged(i, PAYLOAD_PLAYER_STATE);
            listener.onVideoPlaybackFailed(post, i);
        }
    }

    @OptIn(markerClass = UnstableApi.class)
    private void createAndAttachPlayer(int i, Post post, String rawUrl) {
        if (players.containsKey(i)) return;
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        boolean preferHd = sp.getBoolean(ReelsSettingsActivity.PREF_QUALITY_HD, true);
        String adjustedUrl = getQualityAdjustedUrl(rawUrl, preferHd);
        final String url = adjustedUrl != null ? adjustedUrl : rawUrl;

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build();

        ExoPlayer player = new ExoPlayer.Builder(context)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                .build();
        player.setRepeatMode(Player.REPEAT_MODE_OFF);

        final int itemPos = i;
        failedPositions.remove(itemPos);
        bufferingPositions.add(itemPos);
        player.addListener(new Player.Listener() {
            @Override
            public void onRenderedFirstFrame() {
                renderedFirstFramePositions.add(itemPos);
                notifyItemChanged(itemPos, PAYLOAD_FIRST_FRAME);
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_BUFFERING) {
                    bufferingPositions.add(itemPos);
                    notifyItemChanged(itemPos, PAYLOAD_PLAYER_STATE);
                } else if (playbackState == Player.STATE_READY) {
                    bufferingPositions.remove(itemPos);
                    failedPositions.remove(itemPos);
                    notifyItemChanged(itemPos, PAYLOAD_PLAYER_STATE);
                } else if (playbackState == Player.STATE_ENDED) {
                    bufferingPositions.remove(itemPos);
                    if (isGooningMode) {
                        if (isSavorLocked && itemPos == currentPlayingPosition) {
                            player.seekTo(0);
                            player.play();
                            return;
                        }
                        long duration = player.getDuration();
                        Integer doneObj = shortClipLoopsDone.get(itemPos);
                        int loopsDone = doneObj != null ? doneObj : 0;
                        if (duration > 0 && duration < SHORT_CLIP_THRESHOLD_MS && loopsDone < 1) {
                            shortClipLoopsDone.put(itemPos, loopsDone + 1);
                            player.seekTo(0);
                            player.play();
                            return;
                        }
                        listener.onActiveWatchTick(0L, true);
                        Runnable advanceListener = autoAdvanceListeners.get(itemPos);
                        if (advanceListener != null) {
                            advanceListener.run();
                        }
                        return;
                    }

                    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
                    boolean autoAdv = prefs.getBoolean(ReelsSettingsActivity.PREF_AUTO_ADVANCE, false);
                    if (autoAdv) {
                        Runnable advanceListener = autoAdvanceListeners.get(itemPos);
                        if (advanceListener != null) {
                            advanceListener.run();
                        }
                    } else {
                        player.seekTo(0);
                        player.play();
                    }
                }
            }

            @Override
            public void onTracksChanged(@NonNull Tracks tracks) {
                if (post.isNormalVideo()) {
                    for (Tracks.Group trackGroup : tracks.getGroups()) {
                        if (trackGroup.getType() == C.TRACK_TYPE_AUDIO && trackGroup.length > 1) {
                            player.setTrackSelectionParameters(
                                    player.getTrackSelectionParameters().buildUpon()
                                            .setOverrideForType(new TrackSelectionOverride(trackGroup.getMediaTrackGroup(), 1))
                                            .build());
                            break;
                        }
                    }
                }
            }

            @Override
            public void onVideoSizeChanged(@NonNull VideoSize videoSize) {
                if (videoSize.width > 0 && videoSize.height > 0 && itemPos == currentPlayingPosition) {
                    listener.onVideoSizeDetected(itemPos, videoSize.width, videoSize.height);
                }
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                bufferingPositions.remove(itemPos);
                String fallback = post.getVideoFallBackDirectUrl();
                String currentUrl = playerUrls.get(itemPos);
                if (!triedFallbackPositions.contains(itemPos) && fallback != null && !fallback.isEmpty() && !fallback.equals(currentUrl)) {
                    triedFallbackPositions.add(itemPos);
                    playerUrls.put(itemPos, fallback);
                    player.setMediaSource(buildMediaSource(fallback));
                    player.prepare();
                    player.setPlayWhenReady(itemPos == currentPlayingPosition && !userPaused);
                } else {
                    failedPositions.add(itemPos);
                    notifyItemChanged(itemPos, PAYLOAD_PLAYER_STATE);
                    listener.onVideoPlaybackFailed(post, itemPos);
                }
            }
        });

        player.setMediaSource(buildMediaSource(url));
        player.prepare();

        applyQualityToPlayer(player, preferHd);
        player.setVolume(isMuted ? 0f : 1f);
        player.setPlayWhenReady(i == currentPlayingPosition && !userPaused);
        players.put(i, player);
        playerUrls.put(i, url);
        notifyItemChanged(i, PAYLOAD_PLAYER_ATTACHED);
    }

    public void pauseCurrentPlayer() {
        if (currentPlayingPosition != -1) {
            ExoPlayer p = players.get(currentPlayingPosition);
            if (p != null && p.isPlaying()) {
                p.pause();
            }
        }
    }

    public void resumeCurrentPlayer() {
        if (currentPlayingPosition != -1 && !userPaused) {
            ExoPlayer p = players.get(currentPlayingPosition);
            if (p != null && !p.isPlaying() && p.getPlaybackState() != Player.STATE_ENDED) {
                p.play();
            }
        }
    }

    @Nullable
    public static String getQualityAdjustedUrl(@Nullable String url, boolean preferHd) {
        if (url == null) return null;
        if (!preferHd) {
            if (url.contains("-hd.mp4")) {
                return url.replace("-hd.mp4", "-mobile.mp4");
            }
            if (url.contains("v.redd.it") || url.contains("DASH_")) {
                url = url.replaceAll("DASH_1080\\.mp4", "DASH_360.mp4")
                        .replaceAll("DASH_720\\.mp4", "DASH_360.mp4")
                        .replaceAll("DASH_960\\.mp4", "DASH_360.mp4")
                        .replaceAll("DASH_480\\.mp4", "DASH_360.mp4");
            }
        } else {
            if (url.contains("-mobile.mp4")) {
                return url.replace("-mobile.mp4", "-hd.mp4");
            }
        }
        return url;
    }

    // ─────────────────────────────────────────────────────────
    // ViewHolder
    // ─────────────────────────────────────────────────────────

    class ReelViewHolder extends RecyclerView.ViewHolder {
        final ImageView ambientBackdropImage;
        final PlayerView playerView;
        final View bottomScrim;
        final ImageView subredditIconImage;
        final TextView titleText;
        final TextView subredditText;
        final TextView authorText;
        final TextView scoreText;
        final TextView commentsCountText;
        final ImageView likeAnimation;
        final ImageView upvoteButton;
        final ImageView downvoteButton;
        final ImageView commentsButton;
        final ImageView shareButton;
        final ImageView moreButton;
        final ImageView pauseIndicator;
        final ImageView muteButton;
        final SeekBar seekBar;
        final TextView scrubTimePill;
        final TextView speedUpPill;
        final TextView savorLockPill;
        final ProgressBar bufferingProgressBar;
        final View videoErrorContainer;
        final TextView videoRetryButton;
        final View infoContainer;
        final View actionsContainer;
        boolean isTitleExpanded = false;

        private boolean isUserScrubbing = false;
        private long lastSeekTimeMs = 0L;
        private boolean twoFingerPending = false;
        private long twoFingerDownTime = 0L;
        private boolean isSpedUp = false;
        private final GestureDetector gestureDetector;
        private final Handler uiHandler = new Handler(Looper.getMainLooper());

        private final Runnable updateProgressAction = new Runnable() {
            @Override
            public void run() {
                if (!isUserScrubbing) {
                    int pos = getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        ExoPlayer player = players.get(pos);
                        if (player != null && player.isPlaying()) {
                            long duration = player.getDuration();
                            if (duration > 0) {
                                seekBar.setMax((int) duration);
                                seekBar.setProgress((int) Math.max(0L, player.getCurrentPosition()));
                            }
                            if (isGooningMode && pos == currentPlayingPosition && !userPaused) {
                                listener.onActiveWatchTick(100L, false);
                            }
                        }
                    }
                }
                uiHandler.postDelayed(this, 100);
            }
        };

        public void startUpdatingProgress() {
            uiHandler.removeCallbacks(updateProgressAction);
            uiHandler.post(updateProgressAction);
        }

        public void stopUpdatingProgress() {
            uiHandler.removeCallbacks(updateProgressAction);
        }

        public void cancelSpeedUp() {
            uiHandler.removeCallbacks(speedUpRunnable);
            speedUpPill.setVisibility(View.GONE);
            if (isSpedUp) {
                isSpedUp = false;
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    ExoPlayer player = players.get(pos);
                    if (player != null) {
                        player.setPlaybackParameters(PlaybackParameters.DEFAULT);
                    }
                }
            }
        }

        private String formatTimeMs(long ms) {
            if (ms <= 0) return "0:00";
            long totalSec = ms / 1000L;
            long min = totalSec / 60L;
            long sec = totalSec % 60L;
            return min + ":" + (sec < 10 ? "0" + sec : String.valueOf(sec));
        }

        public ReelViewHolder(@NonNull View itemView) {
            super(itemView);
            ambientBackdropImage = itemView.findViewById(R.id.ambient_backdrop_image);
            playerView = itemView.findViewById(R.id.player_view);
            bottomScrim = itemView.findViewById(R.id.item_bottom_scrim);
            subredditIconImage = itemView.findViewById(R.id.subreddit_icon_image);
            titleText = itemView.findViewById(R.id.title_text);
            subredditText = itemView.findViewById(R.id.subreddit_text);
            authorText = itemView.findViewById(R.id.author_text);
            scoreText = itemView.findViewById(R.id.score_text);
            commentsCountText = itemView.findViewById(R.id.comments_count_text);
            likeAnimation = itemView.findViewById(R.id.like_animation);
            upvoteButton = itemView.findViewById(R.id.upvote_button);
            downvoteButton = itemView.findViewById(R.id.downvote_button);
            commentsButton = itemView.findViewById(R.id.comments_button);
            shareButton = itemView.findViewById(R.id.share_button);
            moreButton = itemView.findViewById(R.id.more_button);
            pauseIndicator = itemView.findViewById(R.id.pause_indicator);
            muteButton = itemView.findViewById(R.id.mute_button);
            seekBar = itemView.findViewById(R.id.seek_bar);
            scrubTimePill = itemView.findViewById(R.id.scrub_time_pill);
            speedUpPill = itemView.findViewById(R.id.speed_up_pill);
            savorLockPill = itemView.findViewById(R.id.savor_lock_pill);
            bufferingProgressBar = itemView.findViewById(R.id.buffering_progress_bar);
            videoErrorContainer = itemView.findViewById(R.id.video_error_container);
            videoRetryButton = itemView.findViewById(R.id.video_retry_button);
            infoContainer = itemView.findViewById(R.id.info_container);
            actionsContainer = itemView.findViewById(R.id.actions_container);

            applyLayoutMetrics(this);

            titleText.setOnClickListener(v -> {
                TransitionManager.beginDelayedTransition((ViewGroup) itemView);
                isTitleExpanded = !isTitleExpanded;
                titleText.setMaxLines(isTitleExpanded ? 12 : 2);
            });

            videoRetryButton.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                    failedPositions.remove(pos);
                    triedFallbackPositions.remove(pos);
                    ExoPlayer old = players.remove(pos);
                    playerUrls.remove(pos);
                    if (old != null) {
                        old.stop();
                        old.release();
                    }
                    notifyItemChanged(pos, PAYLOAD_PLAYER_STATE);
                    playVideoAt(pos);
                }
            });

            View.OnClickListener subClick = v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                    listener.onSubredditClick(posts.get(pos).getSubredditName());
                }
            };
            subredditText.setOnClickListener(subClick);
            subredditIconImage.setOnClickListener(subClick);

            muteButton.setOnClickListener(v -> setMuted(!isMuted));

            moreButton.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                    listener.onMoreClick(posts.get(pos), pos);
                }
            });

            // Hairline SeekBar that expands cleanly on touch & dims surrounding UI
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (fromUser) {
                        scrubTimePill.setText(formatTimeMs(progress) + " / " + formatTimeMs(sb.getMax()));
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (now - lastSeekTimeMs >= 120) {
                            lastSeekTimeMs = now;
                            int pos = getBindingAdapterPosition();
                            if (pos != RecyclerView.NO_POSITION) {
                                ExoPlayer player = players.get(pos);
                                if (player != null) player.seekTo(progress);
                            }
                        }
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar sb) {
                    isUserScrubbing = true;
                    Drawable expandedTrack = ContextCompat.getDrawable(context, R.drawable.reels_seekbar_expanded);
                    Drawable visibleThumb = ContextCompat.getDrawable(context, R.drawable.reels_seekbar_thumb);
                    if (expandedTrack != null) sb.setProgressDrawable(expandedTrack);
                    if (visibleThumb != null) sb.setThumb(visibleThumb);

                    infoContainer.animate().alpha(0.25f).setDuration(150).start();
                    actionsContainer.animate().alpha(0.25f).setDuration(150).start();

                    scrubTimePill.setText(formatTimeMs(sb.getProgress()) + " / " + formatTimeMs(sb.getMax()));
                    scrubTimePill.setVisibility(View.VISIBLE);
                }

                @Override
                public void onStopTrackingTouch(SeekBar sb) {
                    isUserScrubbing = false;
                    Drawable hairlineTrack = ContextCompat.getDrawable(context, R.drawable.reels_seekbar_hairline);
                    Drawable hiddenThumb = ContextCompat.getDrawable(context, R.drawable.reels_seekbar_thumb_hidden);
                    if (hairlineTrack != null) sb.setProgressDrawable(hairlineTrack);
                    if (hiddenThumb != null) sb.setThumb(hiddenThumb);

                    if (!isGooningMode && !isImmersiveMode && !controlsHidden) {
                        infoContainer.animate().alpha(1f).setDuration(150).start();
                        actionsContainer.animate().alpha(1f).setDuration(150).start();
                    }

                    scrubTimePill.setVisibility(View.GONE);
                    int pos = getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        ExoPlayer player = players.get(pos);
                        if (player != null) player.seekTo(sb.getProgress());
                    }
                }
            });

            upvoteButton.setOnClickListener(v -> {
                if (!listener.isLoggedIn()) {
                    listener.onLoginRequired();
                    return;
                }
                int pos = getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION || pos >= posts.size()) return;
                Post post = posts.get(pos);
                int prevVote = post.getVoteType();
                post.setVoteType(prevVote == 1 ? 0 : 1);
                updateVoteUI(this, post);
                listener.onUpvote(post, pos, prevVote);
            });

            downvoteButton.setOnClickListener(v -> {
                if (!listener.isLoggedIn()) {
                    listener.onLoginRequired();
                    return;
                }
                int pos = getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION || pos >= posts.size()) return;
                Post post = posts.get(pos);
                int prevVote = post.getVoteType();
                post.setVoteType(prevVote == -1 ? 0 : -1);
                updateVoteUI(this, post);
                listener.onDownvote(post, pos, prevVote);
            });

            commentsButton.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                    listener.onComments(posts.get(pos));
                }
            });

            shareButton.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                    listener.onShare(posts.get(pos));
                }
            });

            gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDoubleTap(@NonNull MotionEvent e) {
                    int pos = getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION || pos >= posts.size()) return true;
                    Post post = posts.get(pos);

                    if (isGooningMode) {
                        showBurstAnimation(e.getX(), e.getY(), true);
                        listener.onGooningBookmark(post, pos);
                        return true;
                    }

                    showBurstAnimation(e.getX(), e.getY(), false);
                    if (!listener.isLoggedIn()) {
                        listener.onLoginRequired();
                        return true;
                    }
                    int prevVote = post.getVoteType();
                    if (prevVote != 1) {
                        post.setVoteType(1);
                        updateVoteUI(ReelViewHolder.this, post);
                        listener.onUpvote(post, pos, prevVote);
                    }
                    return true;
                }

                @Override
                public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                    int pos = getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION) return true;

                    ExoPlayer player = players.get(pos);
                    if (player != null && pos == currentPlayingPosition) {
                        if (player.isPlaying()) {
                            userPaused = true;
                            player.pause();
                            showPausePulse(true);
                        } else {
                            userPaused = false;
                            player.play();
                            showPausePulse(false);
                        }
                    }
                    listener.onMinimalHudToggleRequested();
                    return true;
                }

                @Override
                public boolean onFling(@Nullable MotionEvent e1, @NonNull MotionEvent e2,
                                       float velocityX, float velocityY) {
                    if (e1 == null) return false;
                    float deltaX = e2.getX() - e1.getX();
                    float deltaY = e2.getY() - e1.getY();
                    if (Math.abs(deltaX) > Math.abs(deltaY)
                            && Math.abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {
                        int pos = getBindingAdapterPosition();
                        if (deltaX < -SWIPE_DISTANCE_THRESHOLD && pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                            if (isGooningMode) {
                                itemView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK,
                                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                                listener.onSkipAndMuteSubreddit(posts.get(pos), pos);
                            } else {
                                listener.onOpenPost(posts.get(pos));
                            }
                            return true;
                        } else if (isGooningMode
                                && deltaX > SWIPE_DISTANCE_THRESHOLD
                                && pos != RecyclerView.NO_POSITION
                                && pos == currentPlayingPosition) {
                            itemView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                            setSavorLocked(!isSavorLocked);
                            listener.onMinimalHudToggleRequested();
                            return true;
                        }
                    }
                    return false;
                }
            });

            playerView.setOnTouchListener((v, event) -> {
                int action = event.getActionMasked();
                int pointers = event.getPointerCount();
                if (pointers > 1) {
                    cancelSpeedUp();
                }

                if (action == MotionEvent.ACTION_POINTER_DOWN && pointers == 2) {
                    twoFingerPending = true;
                    twoFingerDownTime = android.os.SystemClock.elapsedRealtime();
                } else if (action == MotionEvent.ACTION_POINTER_UP && twoFingerPending) {
                    long dt = android.os.SystemClock.elapsedRealtime() - twoFingerDownTime;
                    twoFingerPending = false;
                    if (dt < 380L && (isGooningMode || isImmersiveMode)) {
                        listener.onTwoFingerTap();
                        return true;
                    }
                } else if (action == MotionEvent.ACTION_CANCEL) {
                    twoFingerPending = false;
                }

                gestureDetector.onTouchEvent(event);

                if (action == MotionEvent.ACTION_DOWN && pointers == 1) {
                    uiHandler.postDelayed(speedUpRunnable, 500);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    twoFingerPending = false;
                    cancelSpeedUp();
                }
                return true;
            });
        }

        private void showPausePulse(boolean paused) {
            pauseIndicator.animate().cancel();
            if (paused) {
                pauseIndicator.setVisibility(View.VISIBLE);
                pauseIndicator.setScaleX(0.7f);
                pauseIndicator.setScaleY(0.7f);
                pauseIndicator.setAlpha(0f);
                pauseIndicator.animate()
                        .alpha(1f).scaleX(1f).scaleY(1f)
                        .setInterpolator(new OvershootInterpolator(1.4f))
                        .setDuration(180)
                        .start();
            } else {
                pauseIndicator.animate()
                        .alpha(0f).scaleX(1.15f).scaleY(1.15f)
                        .setDuration(160)
                        .withEndAction(() -> pauseIndicator.setVisibility(View.GONE))
                        .start();
            }
        }

        private final Runnable speedUpRunnable = new Runnable() {
            @Override
            public void run() {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos == currentPlayingPosition) {
                    ExoPlayer player = players.get(pos);
                    if (player != null && player.isPlaying()) {
                        isSpedUp = true;
                        itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
                        String speedStr = sp.getString(ReelsSettingsActivity.PREF_SPEED_UP_MULTIPLIER, "2.0");
                        float speed = 2.0f;
                        try {
                            if (speedStr != null) speed = Float.parseFloat(speedStr);
                        } catch (Exception ignored) {}
                        speedUpPill.setText((speedStr != null ? speedStr : "2.0") + "x ▶▶");
                        speedUpPill.setVisibility(View.VISIBLE);
                        player.setPlaybackParameters(new PlaybackParameters(speed));
                    }
                }
            }
        };

        private void showBurstAnimation(float tapX, float tapY, boolean isBookmark) {
            itemView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);

            likeAnimation.animate().cancel();
            likeAnimation.setImageResource(isBookmark
                    ? R.drawable.ic_bookmark_grey_24dp
                    : R.drawable.ic_upvote_filled_24dp);
            likeAnimation.setColorFilter(isBookmark ? COLOR_SAVED : COLOR_UPVOTED,
                    android.graphics.PorterDuff.Mode.SRC_IN);

            float halfSize = 43f * context.getResources().getDisplayMetrics().density;
            float maxX = Math.max(0f, itemView.getWidth() - halfSize * 2f);
            float maxY = Math.max(0f, itemView.getHeight() - halfSize * 2f);
            float clampedX = Math.max(0f, Math.min(maxX, tapX - halfSize));
            float clampedY = Math.max(0f, Math.min(maxY, tapY - halfSize));

            likeAnimation.setTranslationX(clampedX);
            likeAnimation.setTranslationY(clampedY);
            likeAnimation.setRotation((random.nextFloat() - 0.5f) * 28f);
            likeAnimation.setVisibility(View.VISIBLE);
            likeAnimation.setScaleX(0.3f);
            likeAnimation.setScaleY(0.3f);
            likeAnimation.setAlpha(1f);

            likeAnimation.animate()
                    .scaleX(1.35f).scaleY(1.35f)
                    .setInterpolator(new OvershootInterpolator(1.6f))
                    .setDuration(220)
                    .withEndAction(() -> likeAnimation.animate()
                            .scaleX(1.75f).scaleY(1.75f)
                            .alpha(0f)
                            .translationY(clampedY - 32f)
                            .setDuration(280)
                            .withEndAction(() -> {
                                likeAnimation.setVisibility(View.GONE);
                                likeAnimation.setAlpha(1f);
                                likeAnimation.setScaleX(1f);
                                likeAnimation.setScaleY(1f);
                            })
                            .start())
                    .start();
        }
    }
}
