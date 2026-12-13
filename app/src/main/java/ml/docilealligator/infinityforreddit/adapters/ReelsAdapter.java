package ml.docilealligator.infinityforreddit.adapters;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.transition.TransitionManager;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.SeekBar;
import android.os.Handler;
import android.os.Looper;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import jp.wasabeef.glide.transformations.BlurTransformation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.preference.PreferenceManager;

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
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

import javax.inject.Provider;

import ml.docilealligator.infinityforreddit.FetchVideoLinkListener;
import ml.docilealligator.infinityforreddit.R;
import ml.docilealligator.infinityforreddit.activities.ReelsSettingsActivity;
import ml.docilealligator.infinityforreddit.apis.RedgifsAPI;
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
        /** Called when the user taps "View post" or swipes left. */
        void onOpenPost(Post post);
        void onSubredditClick(String subredditName);
        boolean isLoggedIn();
        void onLoginRequired();
        default void onVideoSizeDetected(int position, int width, int height) {}
        default void onVideoPlaybackFailed(Post post, int position) {}
    }

    public static final String PAYLOAD_VOTE_SAVE = "payload_vote_save";
    public static final String PAYLOAD_RESIZE_MODE = "payload_resize_mode";
    public static final String PAYLOAD_LAYOUT_METRICS = "payload_layout_metrics";
    public static final String PAYLOAD_SETTINGS = "payload_settings";
    public static final String PAYLOAD_QUALITY = "payload_quality";
    public static final String PAYLOAD_PLAYER_ATTACHED = "payload_player_attached";
    public static final String PAYLOAD_MUTE = "payload_mute";
    public static final String PAYLOAD_PLAYER_STATE = "payload_player_state";

    private static final int COLOR_UPVOTED   = 0xFFFF8B60;
    private static final int COLOR_DOWNVOTED  = 0xFF9494FF;
    private static final int COLOR_SAVED      = 0xFFFFEB3B;
    private static final int COLOR_DEFAULT    = 0xFFFFFFFF;

    /** Minimum horizontal swipe velocity (px/s) to trigger open-post. */
    private static final int SWIPE_VELOCITY_THRESHOLD = 500;
    /** Minimum horizontal distance (px) to be considered a swipe. */
    private static final int SWIPE_DISTANCE_THRESHOLD = 80;

    private final Context context;
    private final InteractionListener listener;
    private final List<Post> posts = new ArrayList<>();
    private final Map<String, Long> stableIds = new HashMap<>();
    private long nextStableId = 1L;
    private boolean showBottomNav = false;
    private int insetLeft = 0;
    private int insetRight = 0;
    private int insetBottom = 0;

    private int currentPlayingPosition = -1;
    private boolean userPaused = false;
    private final Map<Integer, ExoPlayer> players = new HashMap<>();
    private final Map<Integer, String> playerUrls = new HashMap<>();
    private final Set<Integer> resolvingPositions = new HashSet<>();
    private final Set<Integer> bufferingPositions = new HashSet<>();
    private final Set<Integer> failedPositions = new HashSet<>();
    private final Set<Integer> triedFallbackPositions = new HashSet<>();
    private boolean isMuted = false;

    @Nullable private DataSource.Factory cachedDataSourceFactory;
    @Nullable private Retrofit redgifsRetrofit;
    @Nullable private Provider<StreamableAPI> streamableApiProvider;
    @Nullable private Executor executor;
    @Nullable private SharedPreferences currentAccountSharedPreferences;

    /** Per-position resize mode (AspectRatioFrameLayout.RESIZE_MODE_*). Default: FIXED_WIDTH. */
    private final Map<Integer, Integer> resizeModes = new HashMap<>();
    /** Per-position auto-advance callbacks (called when video ends). */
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

    /**
     * Apply a resize mode to the PlayerView at [position] immediately.
     * The mode is stored so it survives rebinds.
     */
    public void setResizeMode(int resizeMode, int position) {
        Integer prev = resizeModes.get(position);
        if (prev != null && prev == resizeMode) return;
        resizeModes.put(position, resizeMode);
        if (position >= 0 && position < posts.size()) {
            notifyItemChanged(position, PAYLOAD_RESIZE_MODE);
        }
    }

    /**
     * Register a callback that fires when the video at [position] finishes playing.
     * Used for auto-advance.
     */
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
    }

    public void clear() {
        releasePlayers();
        posts.clear();
        stableIds.clear();
        resizeModes.clear();
        autoAdvanceListeners.clear();
        currentPlayingPosition = -1;
        userPaused = false;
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
                updateSaveUI(holder, post);
                holder.commentsCountText.setText(Utils.getNVotes(false, post.getNComments()));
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
                updatePlayerStateUI(holder, position, existingPlayer);
                syncSeekBarToPlayer(holder, existingPlayer);
            } else if (PAYLOAD_PLAYER_STATE.equals(payload)) {
                updatePlayerStateUI(holder, position, players.get(position));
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

        loadAmbientBackdrop(holder, post);
        updateVoteUI(holder, post);
        updateSaveUI(holder, post);

        ExoPlayer existingPlayer = players.get(position);
        holder.playerView.setPlayer(existingPlayer);

        // Apply stored resize mode (set by ReelsActivity based on landscape mode setting)
        Integer storedResize = resizeModes.get(position);
        int resizeMode = storedResize != null
                ? storedResize
                : AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH;
        holder.playerView.setResizeMode(resizeMode);

        boolean showPause = (position == currentPlayingPosition) && userPaused;
        holder.pauseIndicator.setVisibility(showPause ? View.VISIBLE : View.GONE);
        holder.speedUpPill.setVisibility(View.GONE);
        holder.scrubTimePill.setVisibility(View.GONE);
        holder.muteButton.setImageResource(isMuted ? R.drawable.ic_mute_24dp : R.drawable.ic_unmute_24dp);

        updatePlayerStateUI(holder, position, existingPlayer);
        applySettingsUI(holder);
        applyLayoutMetrics(holder);
        syncSeekBarToPlayer(holder, existingPlayer);
    }

    private void loadAmbientBackdrop(@NonNull ReelViewHolder holder, @NonNull Post post) {
        if (holder.ambientBackdropImage == null) return;
        String previewUrl = null;
        ArrayList<Post.Preview> previews = post.getPreviews();
        if (previews != null && !previews.isEmpty()) {
            // Pick a smaller resolution when available for fast blurred backdrop rendering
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

    private void updatePlayerStateUI(@NonNull ReelViewHolder holder, int position, @Nullable ExoPlayer player) {
        boolean isFailed = failedPositions.contains(position);
        boolean isBuffering = !isFailed && (resolvingPositions.contains(position)
                || bufferingPositions.contains(position)
                || (player != null && player.getPlaybackState() == Player.STATE_BUFFERING));
        holder.videoErrorContainer.setVisibility(isFailed ? View.VISIBLE : View.GONE);
        holder.bufferingProgressBar.setVisibility(isBuffering ? View.VISIBLE : View.GONE);
    }

    private void syncSeekBarToPlayer(@NonNull ReelViewHolder holder, @Nullable ExoPlayer player) {
        if (holder.seekBar == null) return;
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
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        boolean isHd = sp.getBoolean(ReelsSettingsActivity.PREF_QUALITY_HD, true);
        if (holder.qualityButton != null) {
            holder.qualityButton.setText(isHd ? "HD" : "SD");
        }
        boolean showSeekbar = sp.getBoolean(ReelsSettingsActivity.PREF_SHOW_SEEKBAR, true);
        if (holder.seekBar != null) {
            holder.seekBar.setVisibility(showSeekbar ? View.VISIBLE : View.GONE);
        }
    }

    private void applyLayoutMetrics(@NonNull ReelViewHolder holder) {
        boolean isLandscape = context.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        boolean isNavVisible = showBottomNav && !isLandscape;
        float density = context.getResources().getDisplayMetrics().density;
        int navOffsetPx = isNavVisible ? (int) (64 * density) : 0;

        if (holder.seekBar != null && holder.seekBar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) holder.seekBar.getLayoutParams();
            int targetBottom = (int) (6 * density) + navOffsetPx + insetBottom;
            int targetStart = (int) (14 * density) + insetLeft;
            int targetEnd = (int) (14 * density) + insetRight;
            if (p.bottomMargin != targetBottom || p.getMarginStart() != targetStart || p.getMarginEnd() != targetEnd) {
                p.bottomMargin = targetBottom;
                p.setMarginStart(targetStart);
                p.setMarginEnd(targetEnd);
                holder.seekBar.setLayoutParams(p);
            }
        }
        if (holder.infoContainer != null && holder.infoContainer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) holder.infoContainer.getLayoutParams();
            int targetBottom = (int) (28 * density) + navOffsetPx + insetBottom;
            int targetStart = (int) (16 * density) + insetLeft;
            if (p.bottomMargin != targetBottom || p.getMarginStart() != targetStart) {
                p.bottomMargin = targetBottom;
                p.setMarginStart(targetStart);
                holder.infoContainer.setLayoutParams(p);
            }
        }
        if (holder.actionsContainer != null && holder.actionsContainer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) holder.actionsContainer.getLayoutParams();
            int targetBottom = (int) ((isLandscape ? 8 : 28) * density) + navOffsetPx + insetBottom;
            int targetEnd = (int) (14 * density) + insetRight;
            if (p.bottomMargin != targetBottom || p.getMarginEnd() != targetEnd) {
                p.bottomMargin = targetBottom;
                p.setMarginEnd(targetEnd);
                holder.actionsContainer.setLayoutParams(p);
            }

            int iconSizePx = (int) ((isLandscape ? 30 : 40) * density);
            int iconPadPx = (int) ((isLandscape ? 5 : 8) * density);
            int muteSizePx = (int) ((isLandscape ? 30 : 38) * density);
            ImageView[] actionIcons = new ImageView[]{
                holder.upvoteButton, holder.downvoteButton, holder.commentsButton,
                holder.saveButton, holder.shareButton, holder.downloadButton
            };
            for (ImageView iv : actionIcons) {
                if (iv != null) {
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
            }
            if (holder.muteButton != null) {
                ViewGroup.LayoutParams lp = holder.muteButton.getLayoutParams();
                if (lp.width != muteSizePx || lp.height != muteSizePx) {
                    lp.width = muteSizePx;
                    lp.height = muteSizePx;
                    holder.muteButton.setLayoutParams(lp);
                }
                if (holder.muteButton.getPaddingTop() != iconPadPx) {
                    holder.muteButton.setPadding(iconPadPx, iconPadPx, iconPadPx, iconPadPx);
                }
            }

            int actionChildMarginPx = (int) ((isLandscape ? 3 : 10) * density);
            View[] actionViewsWithMargin = new View[]{
                holder.scoreText, holder.downvoteButton, holder.commentsCountText,
                holder.saveButton, holder.shareButton, holder.downloadButton, holder.qualityButton
            };
            for (View v : actionViewsWithMargin) {
                if (v != null && v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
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

    private void updateSaveUI(ReelViewHolder holder, Post post) {
        holder.saveButton.setImageResource(post.isSaved() ? R.drawable.ic_bookmark_grey_24dp : R.drawable.ic_bookmark_border_grey_24dp);
        holder.saveButton.setColorFilter(post.isSaved() ? COLOR_SAVED : COLOR_DEFAULT,
                android.graphics.PorterDuff.Mode.SRC_IN);
    }

    @Override
    public void onViewRecycled(@NonNull ReelViewHolder holder) {
        super.onViewRecycled(holder);
        holder.stopUpdatingProgress();
        holder.playerView.setPlayer(null);
        if (holder.ambientBackdropImage != null) {
            Glide.with(holder.ambientBackdropImage).clear(holder.ambientBackdropImage);
        }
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
        }
        currentPlayingPosition = position;

        // Release players outside the [-1, +1] window
        List<Integer> toRemove = new ArrayList<>();
        for (Integer pos : players.keySet()) {
            if (pos < position - 1 || pos > position + 1) {
                toRemove.add(pos);
            }
        }
        for (Integer pos : toRemove) {
            ExoPlayer p = players.remove(pos);
            playerUrls.remove(pos);
            bufferingPositions.remove(pos);
            failedPositions.remove(pos);
            triedFallbackPositions.remove(pos);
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

        // GIF posts store their playable MP4 in mp4Variant; raw .gif URLs cannot play in ExoPlayer
        if (post.getPostType() == Post.GIF_TYPE) {
            String mp4Variant = post.getMp4Variant();
            if (mp4Variant != null && !mp4Variant.isEmpty()) {
                createAndAttachPlayer(i, post, mp4Variant);
            } else {
                listener.onVideoPlaybackFailed(post, i);
            }
            return;
        }

        // Resolve Streamable webpage URL to actual MP4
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

        // Resolve Redgifs via authenticated Redgifs API if available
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
        ImageView ambientBackdropImage;
        PlayerView playerView;
        TextView titleText;
        TextView subredditText;
        TextView authorText;
        TextView scoreText;
        TextView commentsCountText;
        ImageView likeAnimation;
        ImageView upvoteButton;
        ImageView downvoteButton;
        ImageView commentsButton;
        ImageView saveButton;
        ImageView shareButton;
        ImageView downloadButton;
        ImageView pauseIndicator;
        TextView qualityButton;
        ImageView muteButton;
        LinearLayout openPostHint;
        SeekBar seekBar;
        TextView scrubTimePill;
        TextView speedUpPill;
        ProgressBar bufferingProgressBar;
        View videoErrorContainer;
        TextView videoRetryButton;
        View infoContainer;
        View actionsContainer;
        boolean isTitleExpanded = false;


        private boolean isUserScrubbing = false;
        private long lastSeekTimeMs = 0L;
        private GestureDetector gestureDetector;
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
            if (speedUpPill != null) {
                speedUpPill.setVisibility(View.GONE);
            }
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
            playerView    = itemView.findViewById(R.id.player_view);
            titleText     = itemView.findViewById(R.id.title_text);
            subredditText = itemView.findViewById(R.id.subreddit_text);
            authorText    = itemView.findViewById(R.id.author_text);
            scoreText     = itemView.findViewById(R.id.score_text);
            commentsCountText = itemView.findViewById(R.id.comments_count_text);
            likeAnimation = itemView.findViewById(R.id.like_animation);
            upvoteButton  = itemView.findViewById(R.id.upvote_button);
            downvoteButton = itemView.findViewById(R.id.downvote_button);
            commentsButton = itemView.findViewById(R.id.comments_button);
            saveButton     = itemView.findViewById(R.id.save_button);
            shareButton    = itemView.findViewById(R.id.share_button);
            downloadButton = itemView.findViewById(R.id.download_button);
            pauseIndicator = itemView.findViewById(R.id.pause_indicator);
            qualityButton  = itemView.findViewById(R.id.quality_button);
            muteButton     = itemView.findViewById(R.id.mute_button);
            openPostHint   = itemView.findViewById(R.id.open_post_hint);
            seekBar        = itemView.findViewById(R.id.seek_bar);
            scrubTimePill  = itemView.findViewById(R.id.scrub_time_pill);
            speedUpPill    = itemView.findViewById(R.id.speed_up_pill);
            bufferingProgressBar = itemView.findViewById(R.id.buffering_progress_bar);
            videoErrorContainer  = itemView.findViewById(R.id.video_error_container);
            videoRetryButton     = itemView.findViewById(R.id.video_retry_button);
            infoContainer  = itemView.findViewById(R.id.info_container);
            actionsContainer = itemView.findViewById(R.id.actions_container);

            applyLayoutMetrics(this);

            titleText.setOnClickListener(v -> {
                TransitionManager.beginDelayedTransition((ViewGroup) itemView);
                isTitleExpanded = !isTitleExpanded;
                titleText.setMaxLines(isTitleExpanded ? 12 : 2);
            });

            if (videoRetryButton != null) {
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
            }

            subredditText.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                    listener.onSubredditClick(posts.get(pos).getSubredditName());
                }
            });

            // ── Quality toggle ────────────────────────────────
            if (qualityButton != null) {
                qualityButton.setOnClickListener(v -> {
                    SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
                    boolean isHd = sp.getBoolean(ReelsSettingsActivity.PREF_QUALITY_HD, true);
                    boolean newHd = !isHd;
                    sp.edit().putBoolean(ReelsSettingsActivity.PREF_QUALITY_HD, newHd).apply();

                    for (Map.Entry<Integer, ExoPlayer> entry : players.entrySet()) {
                        ExoPlayer p = entry.getValue();
                        if (p == null) continue;
                        applyQualityToPlayer(p, newHd);
                        int pPos = entry.getKey();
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
                });
            }

            // ── Mute toggle ──────────────────────────────────
            muteButton.setOnClickListener(v -> setMuted(!isMuted));

            // ── Seek bar ─────────────────────────────────────
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        if (scrubTimePill != null) {
                            scrubTimePill.setText(formatTimeMs(progress) + " / " + formatTimeMs(seekBar.getMax()));
                        }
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
                public void onStartTrackingTouch(SeekBar seekBar) {
                    isUserScrubbing = true;
                    if (scrubTimePill != null) {
                        scrubTimePill.setText(formatTimeMs(seekBar.getProgress()) + " / " + formatTimeMs(seekBar.getMax()));
                        scrubTimePill.setVisibility(View.VISIBLE);
                    }
                }
                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    isUserScrubbing = false;
                    if (scrubTimePill != null) {
                        scrubTimePill.setVisibility(View.GONE);
                    }
                    int pos = getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        ExoPlayer player = players.get(pos);
                        if (player != null) player.seekTo(seekBar.getProgress());
                    }
                }
            });

            // ── Vote buttons ─────────────────────────────────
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

            saveButton.setOnClickListener(v -> {
                if (!listener.isLoggedIn()) {
                    listener.onLoginRequired();
                    return;
                }
                int pos = getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION || pos >= posts.size()) return;
                Post post = posts.get(pos);
                boolean prevSaved = post.isSaved();
                post.setSaved(!prevSaved);
                updateSaveUI(this, post);
                listener.onSave(post, pos, prevSaved);
            });

            shareButton.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                    listener.onShare(posts.get(pos));
                }
            });

            if (downloadButton != null) {
                downloadButton.setOnClickListener(v -> {
                    int pos = getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                        listener.onDownload(posts.get(pos), pos);
                    }
                });
            }

            // ── "View post" tap target ────────────────────────
            openPostHint.setOnClickListener(v -> openCurrentPost());

            // ── Gesture detector: double-tap to like, single-tap to pause/play,
            //    swipe-left to open post ────────────────────────────────────────
            gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {

                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    int pos = getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION || pos >= posts.size()) return true;
                    showLikeAnimation();
                    if (!listener.isLoggedIn()) {
                        listener.onLoginRequired();
                        return true;
                    }
                    Post post = posts.get(pos);
                    int prevVote = post.getVoteType();
                    if (prevVote != 1) {
                        post.setVoteType(1);
                        updateVoteUI(ReelViewHolder.this, post);
                        listener.onUpvote(post, pos, prevVote);
                    }
                    return true;
                }

                @Override
                public boolean onSingleTapConfirmed(MotionEvent e) {
                    int pos = getBindingAdapterPosition();
                    ExoPlayer player = players.get(pos);
                    if (player != null && pos == currentPlayingPosition) {
                        if (player.isPlaying()) {
                            userPaused = true;
                            player.pause();
                            pauseIndicator.setVisibility(View.VISIBLE);
                        } else {
                            userPaused = false;
                            player.play();
                            pauseIndicator.setVisibility(View.GONE);
                        }
                    }
                    return true;
                }

                /**
                 * Swipe LEFT (negative velocityX, larger than threshold) → open post.
                 * The ViewPager2 only consumes VERTICAL flings, so horizontal flings
                 * reach us here.
                 */
                @Override
                public boolean onFling(@Nullable MotionEvent e1, @NonNull MotionEvent e2,
                                       float velocityX, float velocityY) {
                    if (e1 == null) return false;
                    float deltaX = e2.getX() - e1.getX();
                    float deltaY = e2.getY() - e1.getY();
                    // Must be more horizontal than vertical, fast enough, and left-ward
                    if (Math.abs(deltaX) > Math.abs(deltaY)
                            && Math.abs(velocityX) > SWIPE_VELOCITY_THRESHOLD
                            && deltaX < -SWIPE_DISTANCE_THRESHOLD) {
                        openCurrentPost();
                        return true;
                    }
                    return false;
                }
            });

            playerView.setOnTouchListener((v, event) -> {
                gestureDetector.onTouchEvent(event);
                
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    uiHandler.postDelayed(speedUpRunnable, 500);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    cancelSpeedUp();
                }
                return true;
            });
        }
        
        private boolean isSpedUp = false;
        private final Runnable speedUpRunnable = new Runnable() {
            @Override
            public void run() {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos == currentPlayingPosition) {
                    ExoPlayer player = players.get(pos);
                    if (player != null && player.isPlaying()) {
                        isSpedUp = true;
                        itemView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS, android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
                        String speedStr = sp.getString(ReelsSettingsActivity.PREF_SPEED_UP_MULTIPLIER, "2.0");
                        float speed = 2.0f;
                        try {
                            speed = Float.parseFloat(speedStr);
                        } catch (Exception ignored) {}
                        if (speedUpPill != null) {
                            speedUpPill.setText(speedStr + "x ▶▶");
                            speedUpPill.setVisibility(View.VISIBLE);
                        }
                        player.setPlaybackParameters(new PlaybackParameters(speed));
                    }
                }
            }
        };

        private void openCurrentPost() {
            int pos = getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && pos < posts.size()) {
                listener.onOpenPost(posts.get(pos));
            }
        }

        private void showLikeAnimation() {
            likeAnimation.setVisibility(View.VISIBLE);
            likeAnimation.setScaleX(0f);
            likeAnimation.setScaleY(0f);
            likeAnimation.animate()
                    .scaleX(2f).scaleY(2f)
                    .alpha(0f)
                    .setDuration(500)
                    .withEndAction(() -> {
                        likeAnimation.setVisibility(View.GONE);
                        likeAnimation.setAlpha(1f);
                        likeAnimation.setScaleX(1f);
                        likeAnimation.setScaleY(1f);
                    })
                    .start();
        }
    }
}
