package com.luzhoutv.player;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements Player.Listener {

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 12; Tablet) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/120.0.0.0 Safari/537.36";

    private static final int MAX_AUTO_RETRY = 4;
    private static final long RETRY_DELAY_MS = 3000L;

    /** 侧栏打开后自动消失的等待时间 */
    private static final long PANEL_AUTO_HIDE_MS = 10000L;
    /** 侧栏内有操作时，再延长的时间 */
    private static final long PANEL_IDLE_EXTEND_MS = 5000L;
    /** 播放控制器（进度条/暂停键）自动隐藏时间 */
    private static final long CONTROLLER_AUTO_HIDE_MS = 4000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<LinearLayout> channelCards = new ArrayList<>();

    private Channel[] channels = Channel.defaultChannels();
    private ExoPlayer player;
    private PlayerView playerView;
    private LinearLayout panel;
    private View errorLayer;
    private TextView errText;
    private TextView statusView;
    private Button btnAspect;
    private Button btnShowPanel;

    /** 画面比例的偏好键：记住上次选的适应/铺满/拉伸，重开 App 不重置 */
    private static final String PREF = "luzhoutv";
    private static final String KEY_ASPECT = "aspect_index";

    private int currentIndex = 0;
    private int aspectIndex = 0;
    private int autoRetry = 0;
    private boolean playerReleased = false;

    private final Runnable retryRunnable = new Runnable() {
        @Override
        public void run() {
            startPlayback(false);
        }
    };

    private final Runnable panelAutoHideRunnable = new Runnable() {
        @Override
        public void run() {
            hidePanel(true);
        }
    };

    private final Runnable controllerAutoHideRunnable = new Runnable() {
        @Override
        public void run() {
            if (playerView != null) {
                playerView.hideController();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);

        panel = findViewById(R.id.panel);
        playerView = findViewById(R.id.playerView);
        errorLayer = findViewById(R.id.errorLayer);
        errText = findViewById(R.id.errText);
        statusView = findViewById(R.id.status);
        btnAspect = findViewById(R.id.btnAspect);
        btnShowPanel = findViewById(R.id.btnShowPanel);

        findViewById(R.id.btnRetry).setOnClickListener(v -> {
            autoRetry = 0;
            startPlayback(true);
        });
        btnAspect.setOnClickListener(v -> switchAspect());
        findViewById(R.id.btnHidePanel).setOnClickListener(v -> setPanelVisible(false));
        btnShowPanel.setOnClickListener(v -> setPanelVisible(true));

        buildChannelButtons();
        setupPlayer();

        // 恢复上次选的画面比例，避免每次打开都回到「适应」
        aspectIndex = getSharedPreferences(PREF, MODE_PRIVATE).getInt(KEY_ASPECT, 0);
        if (aspectIndex < 0 || aspectIndex > 2) {
            aspectIndex = 0;
        }
        applyAspect();

        startPlayback(true);
        // 启动时侧栏是展开的，同样按 10 秒自动收起
        schedulePanelAutoHide(PANEL_AUTO_HIDE_MS);
        // 后台拉一次远程频道，成功则覆盖内置列表；失败静默忽略，先让内置源正常开播
        loadRemoteChannelsAsync();
    }

    // ---------------------------------------------------------------- 远程频道

    /** 远程频道只覆盖列表，不打断正在播的节目（除非当前频道被删掉了） */
    private void loadRemoteChannelsAsync() {
        Thread t = new Thread(() -> {
            final Channel[] remote = RemoteChannels.fetch();
            if (remote == null || remote.length == 0) {
                return;
            }
            runOnUiThread(() -> applyRemoteChannels(remote));
        }, "remote-channels");
        t.setDaemon(true);
        t.start();
    }

    private void applyRemoteChannels(Channel[] remote) {
        if (playerReleased || sameChannels(remote, channels)) {
            return;
        }
        String playingUrl = channels[currentIndex].url;
        channels = remote;

        int idx = -1;
        for (int i = 0; i < channels.length; i++) {
            if (channels[i].url.equals(playingUrl)) {
                idx = i;
                break;
            }
        }
        currentIndex = Math.max(idx, 0);

        buildChannelButtons();
        refreshCardState();

        if (idx < 0) {
            // 当前频道已不在新列表里，切到第一个
            autoRetry = 0;
            startPlayback(true);
        } else {
            setStatus(getString(R.string.status_live) + " · " + channels[currentIndex].name);
        }
    }

    private boolean sameChannels(Channel[] a, Channel[] b) {
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (!a[i].url.equals(b[i].url) || !a[i].name.equals(b[i].name)) {
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- 频道列表

    private void buildChannelButtons() {
        LinearLayout list = findViewById(R.id.channelList);
        list.removeAllViews();
        channelCards.clear();

        for (int i = 0; i < channels.length; i++) {
            final int index = i;
            Channel ch = channels[i];

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackgroundResource(R.drawable.btn_channel);
            card.setClickable(true);
            card.setFocusable(true);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(10);
            card.setLayoutParams(lp);

            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView title = new TextView(this);
            title.setText(ch.name);
            title.setTextColor(Color.WHITE);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            titleRow.addView(title, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tag = new TextView(this);
            tag.setText(ch.tag);
            tag.setTextColor(Color.parseColor("#FFE53935"));
            tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tag.setTypeface(Typeface.MONOSPACE);
            titleRow.addView(tag);

            TextView desc = new TextView(this);
            desc.setText(ch.desc);
            desc.setTextColor(Color.parseColor("#FF8A90A0"));
            desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            desc.setPadding(0, dp(5), 0, 0);

            card.addView(titleRow);
            card.addView(desc);
            card.setOnClickListener(v -> selectChannel(index));

            list.addView(card);
            channelCards.add(card);
        }
    }

    private void refreshCardState() {
        for (int i = 0; i < channelCards.size(); i++) {
            LinearLayout card = channelCards.get(i);
            boolean active = i == currentIndex;
            card.setSelected(active);
            View titleRow = card.getChildAt(0);
            if (titleRow instanceof LinearLayout) {
                View nameView = ((LinearLayout) titleRow).getChildAt(0);
                if (nameView instanceof TextView) {
                    ((TextView) nameView).setTextColor(
                            active ? Color.WHITE : Color.parseColor("#FFC9CDD8"));
                }
            }
        }
    }

    private void selectChannel(int index) {
        if (index < 0 || index >= channels.length) {
            return;
        }
        currentIndex = index;
        autoRetry = 0;
        refreshCardState();
        startPlayback(true);
    }

    // ---------------------------------------------------------------- 播放器

    private void setupPlayer() {
        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                .setUserAgent(UA)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(15000)
                .setAllowCrossProtocolRedirects(true);

        DataSource.Factory dataSourceFactory = new DefaultDataSource.Factory(this, httpFactory);

        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(1500, 20000, 600, 1200)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();

        player = new ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
                .setSeekBackIncrementMs(10000)
                .setSeekForwardIncrementMs(10000)
                .build();

        player.addListener(this);
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.setHandleAudioBecomingNoisy(true);

        playerView.setPlayer(player);
        playerView.setUseController(true);
        // 关闭 media3 自带的自动隐藏（直播场景下它常因 isPlaying 判断而不生效），改用下面的定时器
        playerView.setControllerShowTimeoutMs(0);
        playerView.setControllerHideOnTouch(true);
        // 单一直播源，上一集/下一集按钮没有意义，去掉免得误触
        playerView.setShowPreviousButton(false);
        playerView.setShowNextButton(false);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        playerView.setKeepContentOnPlayerReset(true);
        playerView.setShutterBackgroundColor(Color.BLACK);

        playerView.setControllerVisibilityListener(
                (PlayerView.ControllerVisibilityListener) visibility -> {
                    if (visibility == View.VISIBLE) {
                        scheduleControllerAutoHide(CONTROLLER_AUTO_HIDE_MS);
                    } else {
                        handler.removeCallbacks(controllerAutoHideRunnable);
                    }
                });
    }

    private void scheduleControllerAutoHide(long delayMs) {
        handler.removeCallbacks(controllerAutoHideRunnable);
        handler.postDelayed(controllerAutoHideRunnable, delayMs);
    }

    private void startPlayback(boolean resetRetry) {
        if (player == null || playerReleased) {
            return;
        }
        handler.removeCallbacks(retryRunnable);
        if (resetRetry) {
            autoRetry = 0;
        }

        Channel ch = channels[currentIndex];
        errorLayer.setVisibility(View.GONE);
        setStatus(getString(R.string.status_connecting) + " · " + ch.name);

        MediaItem item = new MediaItem.Builder()
                .setUri(ch.url)
                .setMediaMetadata(new MediaMetadata.Builder()
                        .setTitle(ch.name)
                        .setArtist("泸州融媒直播")
                        .build())
                // 该直播源窗口较短（约 5 个分片），把起播点贴近直播边缘避免缓冲过深导致追不上
                .setLiveConfiguration(new MediaItem.LiveConfiguration.Builder()
                        .setTargetOffsetMs(6000)
                        .setMinPlaybackSpeed(0.95f)
                        .setMaxPlaybackSpeed(1.05f)
                        .build())
                .build();

        DataSource.Factory dsFactory = new DefaultDataSource.Factory(this,
                new DefaultHttpDataSource.Factory().setUserAgent(UA)
                        .setConnectTimeoutMs(15000).setReadTimeoutMs(15000)
                        .setAllowCrossProtocolRedirects(true));

        try {
            player.setMediaSource(new HlsMediaSource.Factory(dsFactory).createMediaSource(item));
            player.prepare();
            player.setPlayWhenReady(true);
            playerView.showController();
        } catch (Throwable t) {
            showError("初始化播放失败：" + t.getMessage());
        }
    }

    private void scheduleRetry(String reason) {
        if (autoRetry >= MAX_AUTO_RETRY) {
            showError(reason + "\n已自动重试 " + MAX_AUTO_RETRY + " 次，请检查网络后点“重新连接”。");
            return;
        }
        autoRetry++;
        showError(reason + "\n" + (RETRY_DELAY_MS / 1000) + " 秒后自动重连（第 "
                + autoRetry + "/" + MAX_AUTO_RETRY + " 次）…");
        handler.removeCallbacks(retryRunnable);
        handler.postDelayed(retryRunnable, RETRY_DELAY_MS);
    }

    private void showError(String message) {
        errText.setText(message);
        errorLayer.setVisibility(View.VISIBLE);
        setStatus(getString(R.string.err_title));
    }

    private void setStatus(String text) {
        statusView.setText(text);
    }

    private void switchAspect() {
        aspectIndex = (aspectIndex + 1) % 3;
        applyAspect();
        // 记住这次的选择，下次打开直接沿用它
        getSharedPreferences(PREF, MODE_PRIVATE).edit().putInt(KEY_ASPECT, aspectIndex).apply();
    }

    private void applyAspect() {
        if (aspectIndex == 0) {
            playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
            btnAspect.setText(R.string.aspect_fit);
        } else if (aspectIndex == 1) {
            playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
            btnAspect.setText(R.string.aspect_zoom);
        } else {
            playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FILL);
            btnAspect.setText(R.string.aspect_fill);
        }
    }

    // ---------------------------------------------------------------- 侧栏显隐 / 自动收起

    private void setPanelVisible(boolean visible) {
        if (visible) {
            showPanel();
        } else {
            hidePanel(false);
        }
    }

    private void showPanel() {
        handler.removeCallbacks(panelAutoHideRunnable);
        panel.animate().cancel();
        if (panel.getVisibility() != View.VISIBLE) {
            panel.setAlpha(0f);
            panel.setTranslationX(-dp(24));
            panel.setVisibility(View.VISIBLE);
        }
        panel.animate().alpha(1f).translationX(0f).setDuration(140).start();
        btnShowPanel.setVisibility(View.GONE);
        // 展开后默认 10 秒自动收起
        schedulePanelAutoHide(PANEL_AUTO_HIDE_MS);
    }

    private void schedulePanelAutoHide(long delayMs) {
        handler.removeCallbacks(panelAutoHideRunnable);
        if (panel.getVisibility() == View.VISIBLE) {
            handler.postDelayed(panelAutoHideRunnable, delayMs);
        }
    }

    /** 侧栏上有任何操作（点击、滑动、按键）时调用：把自动收起时间再往后延 5 秒 */
    private void extendPanelAutoHide() {
        schedulePanelAutoHide(PANEL_IDLE_EXTEND_MS);
    }

    private void hidePanel(boolean auto) {
        handler.removeCallbacks(panelAutoHideRunnable);
        if (panel.getVisibility() != View.VISIBLE) {
            return;
        }
        panel.animate().cancel();
        panel.animate()
                .alpha(0f)
                .translationX(auto ? -dp(24) : 0f)
                .setDuration(auto ? 180 : 0)
                .withEndAction(() -> {
                    panel.setVisibility(View.GONE);
                    panel.setAlpha(1f);
                    panel.setTranslationX(0f);
                    btnShowPanel.setVisibility(View.VISIBLE);
                })
                .start();
    }

    /** 触摸落在侧栏范围内即视为“有操作”，避免看视频时误续期 */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE)
                && panel.getVisibility() == View.VISIBLE
                && ev.getX() <= panel.getRight()) {
            extendPanelAutoHide();
        }
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE)
                && playerView != null && playerView.isControllerFullyVisible()) {
            // 正在操作播放控制器时（点进度条、暂停键）不要中途消失
            scheduleControllerAutoHide(CONTROLLER_AUTO_HIDE_MS);
        }
        return super.dispatchTouchEvent(ev);
    }

    // ---------------------------------------------------------------- Player.Listener

    @Override
    public void onPlaybackStateChanged(int state) {
        switch (state) {
            case Player.STATE_BUFFERING:
                setStatus(getString(R.string.status_buffering) + " · " + channels[currentIndex].name);
                break;
            case Player.STATE_READY:
                errorLayer.setVisibility(View.GONE);
                autoRetry = 0;
                setStatus(getString(R.string.status_live) + " · " + channels[currentIndex].name);
                break;
            case Player.STATE_ENDED:
                scheduleRetry("直播流已结束。");
                break;
            default:
                break;
        }
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        String reason;
        switch (error.errorCode) {
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED:
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT:
                reason = "网络连接失败，无法连到直播服务器。";
                break;
            case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS:
                reason = "服务器返回异常状态码，直播源可能暂时不可用。";
                break;
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED:
                reason = "直播流解析失败（m3u8 格式异常）。";
                break;
            default:
                reason = "播放出错：" + error.getErrorCodeName();
                break;
        }
        scheduleRetry(reason);
    }

    // ---------------------------------------------------------------- 系统交互

    @SuppressLint("NewApi")
    private void enterImmersive() {
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enterImmersive();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (panel.getVisibility() == View.VISIBLE) {
            extendPanelAutoHide();
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            selectChannel((currentIndex - 1 + channels.length) % channels.length);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            selectChannel((currentIndex + 1) % channels.length);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_H) {
            setPanelVisible(panel.getVisibility() != View.VISIBLE);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (player != null) {
            player.setPlayWhenReady(true);
        }
        // 从后台回到前台时，若侧栏还开着则重新计时
        if (panel != null && panel.getVisibility() == View.VISIBLE) {
            schedulePanelAutoHide(PANEL_AUTO_HIDE_MS);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(retryRunnable);
        handler.removeCallbacks(panelAutoHideRunnable);
        handler.removeCallbacks(controllerAutoHideRunnable);
        if (player != null) {
            player.setPlayWhenReady(false);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        playerReleased = true;
        if (player != null) {
            player.removeListener(this);
            player.release();
            player = null;
        }
        playerView.setPlayer(null);
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }
}