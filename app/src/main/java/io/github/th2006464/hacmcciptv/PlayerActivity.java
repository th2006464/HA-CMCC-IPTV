package io.github.th2006464.hacmcciptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.TrafficStats;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 全屏播放页，对应原 APK 的 PlayerActivity。
 * 视频之上叠着：右上角的加载框、台号和时钟，底部的节目条，以及频道列表、设置、退出确认三个浮层。
 */
public final class PlayerActivity extends Activity {
    static final String FAVORITES = "我的收藏";
    private static final long LIST_HIDE = 10000L;
    private static final long SETTING_HIDE = 45000L;

    interface TextSave {
        void save(String value);
    }

    interface IntSave {
        void save(int value);
    }

    /** 分类：0 为「我的收藏」，其余按订阅里 group-title 的出现顺序。 */
    static final class Group {
        final String name;
        final boolean favorites;
        final ArrayList<Integer> channels = new ArrayList<>();

        Group(String name, boolean favorites) {
            this.name = name;
            this.favorites = favorites;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    final ArrayList<Group> groups = new ArrayList<>();
    private final StringBuilder typed = new StringBuilder();
    /** 每秒统计一次整机下载速度：显示网速、断流控制都从这里取数（原 APK 的 B()）。 */
    private final Runnable speedTick = new Runnable() {
        @Override
        public void run() {
            long rx = TrafficStats.getTotalRxBytes();
            if (rx < 0) return;
            long kilo = lastRx < 0 ? 0 : (rx - lastRx) / 1024;
            lastRx = rx;
            String text;
            if (kilo >= 1024) text = String.format(Locale.US, "%.1fMB/s", kilo / 1024f);
            else if (kilo < 1) text = "0KB/s";
            else text = kilo + "KB/s";
            speedView.setText(text);
            if (loadingRing.spinning() && prefs.netSpeed()) loadingTip.setText(text);
            lowSpeed(kilo);
            handler.postDelayed(this, 1000L);
        }
    };
    private final Epg.Listener epgListener = new Epg.Listener() {
        @Override
        public void updated(boolean ok) {
            channelList.refresh();
            updateProgrammes();
            if (!ok && epgRequested) toast("节目单更新失败，请稍后再试");
            epgRequested = false;
        }
    };

    Settings prefs;
    Epg epg;
    Playlist playlist = Playlist.EMPTY;
    int current = -1;
    int currentGroup = -1;
    private int route;
    /** 这一轮自动换线路的起点，绕回它就说明线路都试过了。 */
    private int firstLine;
    private int generation;
    private boolean playRequested;
    private boolean active;
    private boolean started;
    private boolean television;
    private boolean epgRequested;
    /** 当前线路已经起播；之后的失败算播放中途断流，重载本线路。 */
    private boolean prepared;
    /** 同一条线路连续起播失败的次数，起播成功时清零。 */
    private int retries;
    /** 镜像只在这次运行里有效，原 APK 也不保存。 */
    private boolean mirrorX;
    private boolean mirrorY;
    /** 去系统页授权悬浮窗了，回到本应用时再看结果决定要不要打开开机自启。 */
    private boolean overlayPending;
    private int lowSpeed;
    private float videoAspect = 16f / 9f;
    private long lastRx = -1;

    private FrameLayout root;
    private Playback video;
    private LinearLayout loadingBox;
    private LoadingRing loadingRing;
    private TextView loadingName;
    private TextView loadingTip;
    private TextView numberView;
    private TextClock clock;
    private TextView speedView;
    private LinearLayout bottomBar;
    private TextView barNumber;
    private TextView barName;
    private TextView barLine;
    private TextView barNow;
    private TextView barNext;
    private TextView toastView;
    private LinearLayout touchControls;
    private ChannelList channelList;
    private SettingsPanel settingsPanel;
    private ExitDialog exitDialog;
    // 放在字段之后声明：字段初始化里的 lambda 不能前向引用后面才声明的字段。
    private final Runnable autoHideTask = () -> closeOverlays();
    private final Runnable startTask = () -> startStream();
    private final Runnable timeoutTask = () -> { if (active) onTimeout(); };
    private final Runnable jumpTask = () -> jump();
    private final Runnable retryTask = () -> {
        if (active && playRequested && current >= 0) {
            loading(true, lineLabel(), null, true);
            startStream();
        }
    };
    private final Runnable barTask = () -> bottomBar.setVisibility(View.GONE);
    private final Runnable tipTask = () -> loadingBox.setVisibility(View.GONE);
    private final Runnable toastTask = () -> toastView.setVisibility(View.GONE);
    private final Runnable numberTask = () -> jumpToTyped();

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.measure(getResources().getDisplayMetrics());
        prefs = new Settings(this);
        epg = new Epg(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        television = Ui.television(this);
        if (television) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        buildRoot();
        setContentView(root);
        if (television) Ui.hideSystemBars(this);
        interfaceChanged();
        if (Store.loaded.channels.isEmpty()) {
            loading(true, "河南移动 IPTV", "正在加载频道列表", Store.running);
            Store.load(this, prefs.subscription(), this::applyPlaylist);
        } else {
            applyPlaylist(Store.loaded, Store.cached, Store.message);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        active = true;
        if (!started) {
            started = true;
            startUp();
        } else if (playRequested && current >= 0 && current < playlist.channels.size()) {
            play(current, route);
        }
        handler.removeCallbacks(speedTick);
        lastRx = -1;
        handler.post(speedTick);
    }

    @Override
    protected void onStop() {
        active = false;
        stopPlayback();
        handler.removeCallbacks(speedTick);
        handler.removeCallbacks(autoHideTask);
        channelList.hide();
        settingsPanel.hide();
        exitDialog.hide();
        super.onStop();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && television) Ui.hideSystemBars(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!overlayPending) return;
        overlayPending = false;
        if (android.provider.Settings.canDrawOverlays(this)) {
            prefs.autoStart(true);
            toast("允许自启动！");
        }
    }

    @Override
    public void onBackPressed() {
        if (exitDialog.shown()) exitDialog.close(true);
        else if (settingsPanel.shown()) settingsPanel.close(true);
        else if (channelList.shown()) channelList.close(true);
        else openExit();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        // 数字键任何状态下都先用来选台（设置和退出确认打开时除外）。
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9 && !settingsPanel.shown() && !exitDialog.shown()) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) typeDigit(code - KeyEvent.KEYCODE_0);
            return true;
        }
        if (exitDialog.shown()) return exitDialog.dispatch(event) || super.dispatchKeyEvent(event);
        if (settingsPanel.shown()) return settingsPanel.dispatch(event) || super.dispatchKeyEvent(event);
        if (channelList.shown()) return channelList.dispatch(event) || super.dispatchKeyEvent(event);
        return fullscreen(event);
    }

    /** 全屏状态下的遥控器按键：上下换台，左右换线路，确认开列表，菜单进设置，返回开退出确认。 */
    private boolean fullscreen(KeyEvent event) {
        int code = event.getKeyCode();
        int action = event.getAction();
        boolean up = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_CHANNEL_UP;
        boolean down = code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_CHANNEL_DOWN;
        boolean repeat = event.getRepeatCount() > 0;
        if (up || down) {
            if (action == KeyEvent.ACTION_DOWN && (event.getFlags() & KeyEvent.FLAG_CANCELED_LONG_PRESS) == 0) {
                int step = up ? -1 : 1;
                if (prefs.reverse()) step = -step;
                changeChannel(step, repeat);
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (action == KeyEvent.ACTION_DOWN) changeLine(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1, repeat);
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            if (action == KeyEvent.ACTION_UP) openChannelList();
            return true;
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            if (action == KeyEvent.ACTION_UP) openSettings(false);
            return true;
        }
        if (code == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_UP) openExit();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void buildRoot() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        video = new Playback.SystemVideo(this);
        video.view().setFocusable(false);
        root.addView(video.view(), Ui.frame(-1, -1, Gravity.CENTER));

        // 右上角依次是加载框（ez_loading）、台号（tv_shownum）、时钟（ez_time）。
        LinearLayout corner = new LinearLayout(this);
        corner.setOrientation(LinearLayout.VERTICAL);
        corner.setGravity(Gravity.RIGHT);
        FrameLayout.LayoutParams params = Ui.frame(-2, -2, Gravity.TOP | Gravity.RIGHT);
        params.rightMargin = Ui.px(50);
        root.addView(corner, params);

        loadingBox = new LinearLayout(this);
        loadingBox.setOrientation(LinearLayout.HORIZONTAL);
        loadingBox.setGravity(Gravity.CENTER_VERTICAL);
        loadingBox.setBackground(Ui.box(0xcc181e28, Ui.px(60), 0, 0));
        loadingBox.setMinimumWidth(Ui.px(270));
        Ui.padding(loadingBox, 20, 0, 40, 0);
        loadingBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams box = Ui.line(-2, Ui.px(120));
        box.topMargin = Ui.px(40);
        corner.addView(loadingBox, box);
        loadingRing = new LoadingRing(this);
        LinearLayout.LayoutParams ring = Ui.line(Ui.px(70), Ui.px(70));
        ring.rightMargin = Ui.px(16);
        loadingBox.addView(loadingRing, ring);
        loadingName = Ui.text(this, 36, 0xfffcffff);
        loadingName.setSingleLine(true);
        loadingName.setEllipsize(TextUtils.TruncateAt.END);
        loadingBox.addView(loadingName, Ui.line(Ui.px(400), -2));
        loadingTip = Ui.text(this, 24, Ui.LIGHT_WHITE);
        LinearLayout.LayoutParams tip = Ui.line(-2, -2);
        tip.leftMargin = Ui.px(16);
        loadingBox.addView(loadingTip, tip);

        numberView = Ui.text(this, 66, Ui.LIGHT_BLUE);
        numberView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        numberView.setVisibility(View.GONE);
        LinearLayout.LayoutParams number = Ui.line(-2, -2);
        number.topMargin = Ui.px(25);
        corner.addView(numberView, number);

        clock = new TextClock(this);
        clock.setTypeface(Typeface.MONOSPACE);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.font(55));
        clock.setTextColor(Ui.LIGHT_WHITE);
        clock.setFormat12Hour("HH:mm EE");
        clock.setFormat24Hour("HH:mm EE");
        clock.setVisibility(View.GONE);
        LinearLayout.LayoutParams time = Ui.line(-2, -2);
        time.topMargin = Ui.px(15);
        corner.addView(clock, time);

        speedView = Ui.text(this, 36, Ui.LIGHT_WHITE);
        speedView.setVisibility(View.GONE);
        params = Ui.frame(-2, -2, Gravity.BOTTOM | Gravity.RIGHT);
        // 手机上避开底部的触屏按键条。
        params.setMargins(0, 0, Ui.px(50), television ? Ui.px(40) : Ui.dp(66));
        root.addView(speedView, params);

        // 底部节目条（BottomEPG）：台号 | 频道名、当前节目、下一节目 | 线路。
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackground(Ui.box(0xaa181e28, Ui.dp(5), Ui.px(3), Ui.DARK_WHITE));
        bottomBar.setVisibility(View.GONE);
        params = Ui.frame(Ui.px(1480), Ui.px(180), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = television ? Ui.px(30) : Ui.dp(66);
        root.addView(bottomBar, params);
        barNumber = Ui.text(this, 150, Ui.LIGHT_WHITE);
        barNumber.setGravity(Gravity.CENTER);
        barNumber.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        barNumber.setShadowLayer(Ui.px(8), 0, 0, 0xcc000000);
        bottomBar.addView(barNumber, Ui.line(Ui.px(370), -2));
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setGravity(Gravity.CENTER_VERTICAL);
        Ui.padding(details, 10, 8, 30, 8);
        bottomBar.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout title = new LinearLayout(this);
        title.setOrientation(LinearLayout.HORIZONTAL);
        title.setGravity(Gravity.CENTER_VERTICAL);
        details.addView(title, Ui.line(-1, -2));
        barName = Ui.text(this, 48, Ui.LIGHT_WHITE);
        barName.setSingleLine(true);
        barName.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        barName.setMarqueeRepeatLimit(-1);
        barName.setSelected(true);
        title.addView(barName, new LinearLayout.LayoutParams(0, -2, 1f));
        barLine = Ui.text(this, 32, Color.WHITE);
        title.addView(barLine, Ui.line(-2, -2));
        barNow = Ui.text(this, 32, Color.WHITE);
        barNow.setSingleLine(true);
        barNow.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(barNow, Ui.line(-1, -2));
        View rule = new View(this);
        rule.setBackgroundColor(Ui.DARK_WHITE);
        LinearLayout.LayoutParams ruleParams = Ui.line(Ui.px(850), Ui.px(5));
        ruleParams.topMargin = Ui.px(2);
        ruleParams.bottomMargin = Ui.px(2);
        details.addView(rule, ruleParams);
        barNext = Ui.text(this, 32, Color.WHITE);
        barNext.setSingleLine(true);
        barNext.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(barNext, Ui.line(-1, -2));

        toastView = Ui.text(this, 32, Color.WHITE);
        toastView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        toastView.setGravity(Gravity.CENTER);
        toastView.setBackground(Ui.box(0xff555555, Ui.dp(8), 0, 0));
        toastView.setPadding(Ui.dp(18), Ui.dp(10), Ui.dp(18), Ui.dp(10));
        toastView.setVisibility(View.GONE);
        root.addView(toastView, Ui.frame(-2, -2, Gravity.CENTER));

        channelList = new ChannelList(this);
        settingsPanel = new SettingsPanel(this);
        exitDialog = new ExitDialog(this);
        root.addView(channelList, Ui.frame(-1, -1, 0));
        root.addView(settingsPanel, Ui.frame(-1, -1, 0));
        root.addView(exitDialog, Ui.frame(-1, -1, 0));

        if (!television) {
            setupTouchControls();
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                int left;
                int top;
                int right;
                int bottom;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    left = bars.left;
                    top = bars.top;
                    right = bars.right;
                    bottom = bars.bottom;
                } else {
                    left = insets.getSystemWindowInsetLeft();
                    top = insets.getSystemWindowInsetTop();
                    right = insets.getSystemWindowInsetRight();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                view.setPadding(left, top, right, bottom);
                return insets;
            });
        }
    }

    /** 手机上的触屏按键：频道、上一台、下一台、换线路、设置。 */
    private void setupTouchControls() {
        touchControls = new LinearLayout(this);
        touchControls.setOrientation(LinearLayout.HORIZONTAL);
        touchControls.setGravity(Gravity.CENTER);
        touchControls.setBackgroundColor(0xf5101c31);
        touchControls.setPadding(Ui.dp(8), Ui.dp(5), Ui.dp(8), Ui.dp(5));
        touchControls.addView(button("频道", this::openChannelList));
        touchControls.addView(button("上一台", () -> changeChannel(-1, false)));
        touchControls.addView(button("下一台", () -> changeChannel(1, false)));
        touchControls.addView(button("换线路", () -> changeLine(1, false)));
        touchControls.addView(button("设置", () -> openSettings(false)));
        root.addView(touchControls, Ui.frame(-1, Ui.dp(58), Gravity.BOTTOM));
    }

    private Button button(String text, Runnable action) {
        Button view = new Button(this);
        view.setText(text);
        view.setTextColor(Color.WHITE);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        view.setAllCaps(false);
        view.setMinWidth(Ui.dp(56));
        view.setMinimumWidth(Ui.dp(56));
        view.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        view.setFocusable(true);
        view.setBackground(rounded());
        view.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
        view.setOnClickListener(target -> action.run());
        return view;
    }

    private GradientDrawable rounded() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(0x66ffffff);
        drawable.setCornerRadius(Ui.dp(8));
        drawable.setStroke(Ui.dp(1), 0x80ffffff);
        return drawable;
    }

    private void startUp() {
        if (playlist.channels.isEmpty()) {
            loading(true, "河南移动 IPTV", Store.message.isEmpty() ? "正在加载频道列表" : Store.message, Store.running);
            openChannelList();
            return;
        }
        int restore = playlist.indexOf(prefs.lastGroup(), prefs.lastName());
        if (restore >= 0) {
            Playlist.Channel saved = playlist.channels.get(restore);
            play(restore, Math.max(0, Math.min(prefs.lastRoute(), saved.urls.size() - 1)));
        } else {
            // 第一次打开停在频道列表，选台后才开始请求视频流。
            loading(false);
            openChannelList();
            if (playlist.channels.isEmpty()) toast(Store.message.isEmpty() ? "频道列表是空的，请在设置的订阅设置里检查订阅地址" : Store.message);
        }
        if (Store.cached && !Store.message.isEmpty()) toast(Store.message);
    }

    /** 订阅加载完成（或刷新成功）后重建分类，正在播放的频道按「分类+频道名」对回新列表。 */
    private void applyPlaylist(Playlist result, boolean cached, String message) {
        if (isFinishing() || isDestroyed()) return;
        Playlist.Channel before = channel();
        String beforeUrl = before != null && route < before.urls.size() ? before.urls.get(route) : null;
        playlist = result;
        rebuildGroups();
        current = -1;
        currentGroup = -1;
        route = 0;
        if (before != null) {
            int index = playlist.indexOf(before.group, before.name);
            if (index >= 0) {
                current = index;
                route = Math.max(0, playlist.channels.get(index).urls.indexOf(beforeUrl));
                currentGroup = groupOf(index);
            }
        }
        String address = epgAddress();
        if (!address.isEmpty()) epg.ensure(address, playlist, epgListener, false);
        if (!active || !started) return;
        if (current >= 0 && playRequested) {
            Playlist.Channel playing = playlist.channels.get(current);
            if (playing.urls.isEmpty()) {
                failed("这个频道没有可用线路", false);
            } else if (playing.urls.get(route).equals(beforeUrl)) {
                if (message != null && !message.isEmpty()) toast(message);
            } else {
                play(current, route);
            }
        } else {
            startUp();
            return;
        }
        if (channelList.shown()) channelList.refresh();
    }

    private void rebuildGroups() {
        groups.clear();
        Group favorites = new Group(FAVORITES, true);
        groups.add(favorites);
        for (int index = 0; index < playlist.channels.size(); index++) {
            Playlist.Channel channel = playlist.channels.get(index);
            if (prefs.favorite(channel)) favorites.channels.add(index);
            if (prefs.hidden(channel.group)) continue;
            Group group = null;
            for (int candidate = 1; candidate < groups.size(); candidate++) {
                if (groups.get(candidate).name.equals(channel.group)) {
                    group = groups.get(candidate);
                    break;
                }
            }
            if (group == null) {
                group = new Group(channel.group, false);
                groups.add(group);
            }
            group.channels.add(index);
        }
        currentGroup = current >= 0 ? groupOf(current) : -1;
    }

    /** 频道所属的分类（不含「我的收藏」），分类被屏蔽时返回 -1。 */
    private int groupOf(int index) {
        if (index < 0 || index >= playlist.channels.size()) return -1;
        String name = playlist.channels.get(index).group;
        for (int candidate = 1; candidate < groups.size(); candidate++) {
            if (groups.get(candidate).name.equals(name)) return candidate;
        }
        return -1;
    }

    private Playlist.Channel channel() {
        return current >= 0 && current < playlist.channels.size() ? playlist.channels.get(current) : null;
    }

    private void play(int index, int line) {
        currentGroup = groupOf(index);
        playIn(index, line, false, false);
    }

    void playFromList(int index, int group) {
        currentGroup = group;
        playIn(index, route, false, false);
    }

    /** delayed：长按连发时稍等再起播，避免每来一次按键都开关一次播放器；auto：自动换线路时不算新的起点。 */
    private void playIn(int index, int line, boolean delayed, boolean auto) {
        if (index < 0 || index >= playlist.channels.size()) return;
        Playlist.Channel channel = playlist.channels.get(index);
        if (channel.urls.isEmpty()) {
            toast("这个频道没有可用线路");
            return;
        }
        int count = channel.urls.size();
        if (index != current || !auto) firstLine = ((line % count) + count) % count;
        current = index;
        route = ((line % count) + count) % count;
        playRequested = true;
        lowSpeed = 0;
        retries = 0;
        prefs.remember(channel, route);
        handler.removeCallbacks(startTask);
        handler.removeCallbacks(timeoutTask);
        handler.removeCallbacks(jumpTask);
        handler.removeCallbacks(retryTask);
        handler.removeCallbacks(barTask);
        loading(true, channel.name + " [线路" + (route + 1) + "/" + count + "]", null, true);
        showBar(channel);
        applyVideoSize();
        handler.postDelayed(startTask, delayed ? 200L : 0L);
    }

    private void startStream() {
        final Playlist.Channel channel = channel();
        if (channel == null || !playRequested || route >= channel.urls.size()) return;
        stopPlayback();
        prepared = false;
        final int token = generation;
        final String label = lineLabel();
        // 缓冲开始就重新计时，缓冲结束取消；系统播放器遇到打不开的地址可能一直重试而不报错，全靠这个计时换台。
        video.listen(media -> {
            if (token != generation) return;
            prepared = true;
            retries = 0;
            handler.removeCallbacks(timeoutTask);
            if (media.getVideoWidth() > 0 && media.getVideoHeight() > 0) {
                videoAspect = media.getVideoWidth() / (float) media.getVideoHeight();
                if (prefs.screen() == 1) applyVideoSize();
            }
            loading(false);
            hideBarLater();
        }, (media, what, extra) -> {
            if (token != generation) return false;
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                handler.removeCallbacks(timeoutTask);
                handler.postDelayed(timeoutTask, prefs.timeout() * 1000L);
                loading(true, label, null, true);
            } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                handler.removeCallbacks(timeoutTask);
                loading(false);
            }
            return true;
        }, (media, what, extra) -> {
            if (token == generation) error("播放失败");
            return true;
        }, media -> {
            if (token == generation) error("直播已结束");
        });
        String url = channel.urls.get(route);
        Map<String, String> headers = headers();
        video.uri(Uri.parse(url), headers.isEmpty() ? null : headers);
        video.start();
        handler.removeCallbacks(timeoutTask);
        handler.postDelayed(timeoutTask, prefs.timeout() * 1000L);
    }

    /** 加载框里的「频道名 [线路r/N]」。 */
    private String lineLabel() {
        Playlist.Channel channel = channel();
        return channel == null || route >= channel.urls.size() ? ""
                : channel.name + " [线路" + (route + 1) + "/" + channel.urls.size() + "]";
    }

    /** 设置里的 Head-Agent：每行一个“名: 值”，没有冒号的一行当作 User-Agent。 */
    private Map<String, String> headers() {
        Map<String, String> headers = new HashMap<>();
        for (String line : prefs.agent().split("\n")) {
            String entry = line.trim();
            if (entry.isEmpty()) continue;
            int colon = entry.indexOf(':');
            if (colon < 1) headers.put("User-Agent", entry);
            else headers.put(entry.substring(0, colon).trim(), entry.substring(colon + 1).trim());
        }
        return headers;
    }

    private void stopPlayback() {
        generation++;
        prepared = false;
        handler.removeCallbacks(startTask);
        handler.removeCallbacks(timeoutTask);
        handler.removeCallbacks(jumpTask);
        handler.removeCallbacks(retryTask);
        video.stop();
    }

    private boolean overlaysShown() {
        return channelList.shown() || settingsPanel.shown() || exitDialog.shown();
    }

    /** 起播或缓冲超时：浮层开着时先不换台，等关掉再换。 */
    private void onTimeout() {
        if (!playRequested) return;
        if (overlaysShown()) {
            handler.postDelayed(timeoutTask, 1500L);
            return;
        }
        prepared = false;
        failed("连接超时", false);
    }

    /** 播放报错或直播结束：按原 APK 等 5 秒重载本线路；起播成功过就只算断流，连续三次起不来才换。 */
    private void error(String reason) {
        prepared = false;
        final boolean again = ++retries <= 2;
        failed(reason, again);
        if (!again) retries = 0;
    }

    /**
     * 起播失败：加载框停在提示上，retry 时稍后重载本线路，否则稍后换线路或换台。
     * 原 APK 不提示、直接换；内网没接上时全靠这行字知道发生了什么。
     */
    private void failed(String reason, boolean retry) {
        handler.removeCallbacks(timeoutTask);
        handler.removeCallbacks(jumpTask);
        handler.removeCallbacks(retryTask);
        loadingRing.spinning(false);
        loadingName.setText(channel() == null ? "" : channel().name);
        loadingTip.setText(reason + (retry ? "，5秒后重试" : "，正在切换…"));
        loadingBox.setVisibility(View.VISIBLE);
        handler.removeCallbacks(tipTask);
        handler.postDelayed(tipTask, 6000L);
        hideBarLater();
        handler.postDelayed(retry ? retryTask : jumpTask, retry ? 5000L : 1500L);
    }

    private void hideBarLater() {
        handler.removeCallbacks(barTask);
        handler.postDelayed(barTask, prefs.barTime());
    }

    /**
     * 起播失败或超时后换台（原 APK 的 bQ）：直播源或只有一条线路时直接换下一个频道，否则换本频道的下一条线路。
     * 绕回起点说明这个频道的线路都试过了，也换下一个频道（原 APK 会一直在线路里循环）。
     */
    private void jump() {
        Playlist.Channel channel = channel();
        if (channel == null || route >= channel.urls.size()) return;
        if (overlaysShown()) {
            handler.postDelayed(jumpTask, 1500L);
            return;
        }
        String url = channel.urls.get(route).toLowerCase(Locale.US);
        boolean live = url.contains("pltv") || url.startsWith("rtsp");
        int next = (route + 1) % channel.urls.size();
        if (live || next == firstLine) changeChannel(1, false);
        else playIn(current, next, false, true);
    }

    /**
     * 断流控制（原 APK 的 B()）：整机下载速度连续低于阈值达到设定秒数时重新加载当前频道。
     * 原 APK 不分起播前后，这里起播前交给超时跳转，免得和加载抢着重来。
     */
    private void lowSpeed(long kilo) {
        int limit = prefs.replaySpeed();
        if (limit <= 0 || !prepared || kilo >= limit) {
            lowSpeed = 0;
            return;
        }
        if (++lowSpeed > prefs.replaySeconds()) {
            lowSpeed = 0;
            playIn(current, route, false, true);
        }
    }

    /** 在当前分类里换台，到头绕回；开了「换台跨类」则跳到相邻分类，跨过「我的收藏」。 */
    private void changeChannel(int step, boolean delayed) {
        if (playlist.channels.isEmpty()) {
            openChannelList();
            return;
        }
        Group group = currentGroup >= 0 && currentGroup < groups.size() ? groups.get(currentGroup) : null;
        if (group == null || group.channels.isEmpty()) {
            if (groups.size() > 1 && !groups.get(1).channels.isEmpty()) playIn(groups.get(1).channels.get(0), route, delayed, false);
            return;
        }
        int at = group.channels.indexOf(Integer.valueOf(current));
        if (at < 0) at = 0;
        int next = at + step;
        if (next < 0 || next >= group.channels.size()) {
            if (prefs.cross() && !group.favorites) {
                Group neighbor = neighborGroup(currentGroup, step);
                if (neighbor.channels.isEmpty()) return;
                currentGroup = groups.indexOf(neighbor);
                playIn(neighbor.channels.get(step > 0 ? 0 : neighbor.channels.size() - 1), route, delayed, false);
                return;
            }
            next = (next + group.channels.size()) % group.channels.size();
        }
        playIn(group.channels.get(next), route, delayed, false);
    }

    private Group neighborGroup(int from, int step) {
        int span = groups.size() - 1;
        for (int offset = 1; offset <= span; offset++) {
            int index = ((from - 1 + step * offset) % span + span) % span + 1;
            if (!groups.get(index).channels.isEmpty()) return groups.get(index);
        }
        return groups.get(from);
    }

    private void changeLine(int step, boolean delayed) {
        if (channel() == null || channel().urls.isEmpty()) return;
        playIn(current, route + step, delayed, false);
    }

    /** 屏幕比例：0 铺满，1 按视频原始比例，2 4:3，3 16:9，后三种居中留黑边；镜像只翻画面本身。 */
    private void applyVideoSize() {
        int mode = prefs.screen();
        View surface = video.view();
        surface.setScaleX(mirrorX ? -1f : 1f);
        surface.setScaleY(mirrorY ? -1f : 1f);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (mode == 0) {
            params.width = -1;
            params.height = -1;
        } else if (root.getWidth() > 0 && root.getHeight() > 0) {
            int width = root.getWidth() - root.getPaddingLeft() - root.getPaddingRight();
            int height = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom();
            float ratio = mode == 1 ? videoAspect : mode == 2 ? 4f / 3f : 16f / 9f;
            if (width / (float) height > ratio) {
                params.height = height;
                params.width = Math.round(height * ratio);
            } else {
                params.width = width;
                params.height = Math.round(width / ratio);
            }
        }
        surface.setLayoutParams(params);
    }

    /** 开了镜像就换成 TextureView 版播放视图，都关了换回 VideoView；视图一换画面就没了，要重新起播。 */
    private void installPlayback() {
        boolean texture = mirrorX || mirrorY;
        if (texture == video.view() instanceof Playback.Mirrored) return;
        boolean resume = playRequested && current >= 0;
        video.stop();
        View old = video.view();
        int index = Math.max(0, root.indexOfChild(old));
        root.removeView(old);
        video = texture ? new Playback.Mirrored(this) : new Playback.SystemVideo(this);
        video.view().setFocusable(false);
        root.addView(video.view(), index, Ui.frame(-1, -1, Gravity.CENTER));
        applyVideoSize();
        if (resume) startStream();
    }

    private void loading(boolean show, String name, String tip, boolean spin) {
        handler.removeCallbacks(tipTask);
        loadingBox.setVisibility(show ? View.VISIBLE : View.GONE);
        loadingRing.spinning(show && spin);
        if (!show) return;
        loadingName.setText(name);
        loadingTip.setText(tip != null ? tip : prefs.netSpeed() ? speedView.getText() : "加载中");
    }

    private void loading(boolean show) {
        loading(show, "", null, true);
    }

    private void showBar(Playlist.Channel channel) {
        barNumber.setText(String.valueOf(channel.number));
        barName.setText(channel.name);
        barLine.setText("线路" + (route + 1) + "/" + channel.urls.size());
        updateProgrammes();
        // 浮层开着的时候不出节目条：重试也会走到这里，字会透过列表面板压在频道行上。
        bottomBar.setVisibility(channelList.shown() || settingsPanel.shown() || exitDialog.shown() ? View.GONE : View.VISIBLE);
        handler.removeCallbacks(barTask);
    }

    private void updateProgrammes() {
        Playlist.Channel channel = channel();
        if (channel == null) return;
        barNow.setText(programme("当前节目：", epg.now(channel)));
        barNext.setText(programme("下一节目：", epg.next(channel)));
    }

    private static CharSequence programme(String label, Epg.Programme programme) {
        SpannableStringBuilder text = new SpannableStringBuilder(label);
        text.setSpan(new ForegroundColorSpan(Ui.EPG), 0, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.append(programme == null ? "暂无节目" : Epg.clock(programme.start) + " " + programme.title);
        return text;
    }

    void toast(String text) {
        toastView.setText(text);
        toastView.setVisibility(View.VISIBLE);
        toastView.bringToFront();
        handler.removeCallbacks(toastTask);
        handler.postDelayed(toastTask, 2200L);
    }

    private void typeDigit(int digit) {
        if (typed.length() >= 5) typed.setLength(0);
        typed.append((char) ('0' + digit));
        numberView.setText(numberLabel(typed));
        numberView.setVisibility(View.VISIBLE);
        handler.removeCallbacks(numberTask);
        int value = Integer.parseInt(typed.toString());
        // 再输一位也凑不出更大的台号时立即跳转，否则等满 2 秒（原 APK 固定等 2 秒）。
        boolean last = playlist.channels.isEmpty() || value * 10 > playlist.channels.get(playlist.channels.size() - 1).number;
        handler.postDelayed(numberTask, last ? 300L : 2000L);
    }

    /** 没输到的位显示成“-”，至少三位。 */
    private static String numberLabel(CharSequence digits) {
        int slots = Math.max(3, digits.length());
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < slots; index++) {
            if (index > 0) text.append(' ');
            int at = index - (slots - digits.length());
            text.append(at < 0 ? '-' : digits.charAt(at));
        }
        return text.toString();
    }

    private void jumpToTyped() {
        if (typed.length() == 0) return;
        int value = Integer.parseInt(typed.toString());
        typed.setLength(0);
        numberView.setVisibility(View.GONE);
        Playlist.Channel target = playlist.byNumber(value);
        if (target == null) {
            toast("没有 " + value + " 频道");
            return;
        }
        channelList.hide();
        play(playlist.channels.indexOf(target), route);
    }

    void toggleFavorite(int index) {
        if (index < 0 || index >= playlist.channels.size()) return;
        Playlist.Channel channel = playlist.channels.get(index);
        boolean added = !prefs.favorite(channel);
        prefs.toggleFavorite(channel);
        rebuildGroups();
        channelList.refresh();
        toast(added ? "已经为你收藏啦！" : "取消收藏！");
    }

    void openChannelList() {
        hideBar();
        settingsPanel.hide();
        exitDialog.hide();
        channelList.open();
    }

    void openSettings(boolean fromExit) {
        hideBar();
        channelList.hide();
        exitDialog.hide();
        settingsPanel.open(fromExit);
    }

    void openExit() {
        hideBar();
        channelList.hide();
        settingsPanel.hide();
        exitDialog.open();
    }

    /** 打开浮层时收起底部节目条：列表面板是半透明的，条上的字会透出来压在频道行上。 */
    private void hideBar() {
        handler.removeCallbacks(barTask);
        bottomBar.setVisibility(View.GONE);
    }

    void closeOverlays() {
        if (exitDialog.shown()) exitDialog.close(true);
        else if (settingsPanel.shown()) settingsPanel.close(true);
        else channelList.close(true);
    }

    /** 立即收起全部浮层，不触发“回到退出确认”之类的后续动作。 */
    private void dismissOverlays() {
        channelList.hide();
        settingsPanel.hide();
        exitDialog.hide();
    }

    void resetAutoHide() {
        handler.removeCallbacks(autoHideTask);
        if (settingsPanel.shown()) handler.postDelayed(autoHideTask, SETTING_HIDE);
        // 还没选台时列表不自动收起：收起后只剩黑屏，第一次用的人不知道按确认键能再叫出来。
        else if (channelList.shown() && playRequested) handler.postDelayed(autoHideTask, LIST_HIDE);
        syncTouchControls();
    }

    void cancelAutoHide() {
        handler.removeCallbacks(autoHideTask);
    }

    void syncTouchControls() {
        if (touchControls == null) return;
        touchControls.setVisibility(channelList.shown() || settingsPanel.shown() || exitDialog.shown()
                ? View.GONE : View.VISIBLE);
    }

    private void interfaceChanged() {
        clock.setVisibility(prefs.clock() ? View.VISIBLE : View.GONE);
        speedView.setVisibility(prefs.netSpeed() ? View.VISIBLE : View.GONE);
        handler.removeCallbacks(speedTick);
        lastRx = -1;
        // 每秒都要统计一次：断流控制也从这里取数，和「显示网速」开不开无关。
        if (active) handler.post(speedTick);
    }

    private String epgAddress() {
        String custom = prefs.epg();
        return !custom.isEmpty() ? custom : playlist.epgUrl;
    }

    String version() {
        try {
            String name = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return name == null ? "" : name;
        } catch (PackageManager.NameNotFoundException error) {
            return "";
        }
    }

    void exit() {
        finishAndRemoveTask();
    }

    void refreshSubscription() {
        toast("正在更新节目列表");
        Store.load(this, prefs.subscription(), this::applyPlaylist);
    }

    /** 弹出输入框改一个地址；弹框期间浮层不自动收起。 */
    void editValue(String title, String value, TextSave save) {
        EditText input = new ReplaceEditText(this);
        input.setText(value);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        cancelAutoHide();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("确定", (dialog2, which) -> save.save(input.getText().toString().trim()))
                .setNegativeButton("取消", null)
                .setOnDismissListener(dialog2 -> {
                    settingsPanel.refresh();
                    resetAutoHide();
                })
                .show();
        enterConfirms(input, dialog);
    }

    /** 输入框里的回车、键盘上的对勾都等于「确定」，遥控器输完不用再挪到按钮上。 */
    private static void enterConfirms(EditText input, AlertDialog dialog) {
        input.setOnEditorActionListener((view, action, event) -> {
            // 回车按下时不算，等松开。
            if (event != null && event.getAction() != KeyEvent.ACTION_UP) return true;
            // 键盘上的对勾报 IME_ACTION_DONE，遥控器回车报 IME_NULL。
            if (action != EditorInfo.IME_ACTION_DONE && action != EditorInfo.IME_NULL) return false;
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
    }

    /** 弹出数字输入框改一个秒数（原 APK 改台号时长的 k()），超出范围的值夹到范围内。 */
    void editNumber(String title, int value, int min, int max, IntSave save) {
        EditText input = new ReplaceEditText(this);
        input.setText(String.valueOf(value));
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        cancelAutoHide();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("确定", (dialog2, which) -> {
                    int parsed;
                    try {
                        parsed = Integer.parseInt(input.getText().toString().trim());
                    } catch (NumberFormatException error) {
                        parsed = value;
                    }
                    save.save(Math.max(min, Math.min(max, parsed)));
                })
                .setNegativeButton("取消", null)
                .setOnDismissListener(dialog2 -> {
                    settingsPanel.refresh();
                    resetAutoHide();
                })
                .show();
        enterConfirms(input, dialog);
    }

    /**
     * 打开就整段选中原内容的输入框：遥控器没法一个个删，直接输入就是替换整段。
     * EditText 拿到焦点时会把光标挪到末尾，电视上的 Gboard 接管输入时还会把整段选中收成末尾的光标
     * （实测，焦点稳定之后再选就保得住），所以收回去时再选回来；用户一旦碰过输入框就不再管。
     */
    private static final class ReplaceEditText extends EditText {
        private boolean armed;
        private int fixes;

        ReplaceEditText(Context context) {
            super(context);
        }

        @Override
        protected void onFocusChanged(boolean focused, int direction, Rect previouslyFocusedRect) {
            super.onFocusChanged(focused, direction, previouslyFocusedRect);
            if (focused) {
                armed = true;
                fixes = 0;
                selectAll();
            }
        }

        @Override
        protected void onSelectionChanged(int start, int end) {
            super.onSelectionChanged(start, end);
            // fixes 只防着有的输入法来回拉扯；正常的输入法一次就够了。
            if (armed && isFocused() && start == end && start == length() && length() > 0 && fixes++ < 3) selectAll();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            armed = false;
            return super.onTouchEvent(event);
        }

        @Override
        public boolean onKeyDown(int keyCode, KeyEvent event) {
            armed = false;
            return super.onKeyDown(keyCode, event);
        }
    }

    /** 请求头和用户代理（原 APK 的 head_agent_dialog）：多行输入，「保存」「关闭」「设为默认」。 */
    void editAgent() {
        EditText input = new EditText(this);
        input.setText(prefs.agent());
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(4);
        input.setMaxLines(8);
        input.setVerticalScrollBarEnabled(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // 手机横屏时输入法会占满整屏盖住弹框（全屏编辑模式），这里只要底部键盘。
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setSelection(input.length());
        cancelAutoHide();
        new AlertDialog.Builder(this)
                .setTitle("设置请求头和用户代理 重要(回车结束)")
                .setView(input)
                .setPositiveButton("保存", (dialog, which) -> prefs.agent(input.getText().toString()))
                .setNegativeButton("关闭", null)
                .setNeutralButton("设为默认", (dialog, which) -> {
                    prefs.agent("");
                    toast("把 Head User-Agent 设为默认了。");
                })
                .setOnDismissListener(dialog -> {
                    settingsPanel.refresh();
                    resetAutoHide();
                })
                .show();
    }

    /**
     * Android 10 起系统不允许应用在开机广播里直接打开界面，有悬浮窗权限的才放行（实测日志
     * Background activity launch blocked）。没有权限时先去系统页授权，回来再打开开关。
     */
    private void toggleAutoStart() {
        boolean on = !prefs.autoStart();
        if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !android.provider.Settings.canDrawOverlays(this)) {
            cancelAutoHide();
            AlertDialog request = new AlertDialog.Builder(this)
                    .setTitle("开机自启")
                    .setMessage("Android 10 及以上的系统需要「显示在其他应用上层」权限，才允许开机时自动打开本应用。")
                    .setPositiveButton("去授权", (dialog, which) -> {
                        overlayPending = true;
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (ActivityNotFoundException missing) {
                            overlayPending = false;
                            toast("系统的授权页面打不开，开机自启可能被系统拦截。");
                        }
                    })
                    .setNegativeButton("取消", null)
                    .setOnDismissListener(dialog -> {
                        settingsPanel.refresh();
                        resetAutoHide();
                    })
                    .show();
            // 只有文字和按钮的弹框默认焦点在「取消」上，触屏状态下更是没有焦点（手机接着用遥控器时），
            // 遥控器按确认键就没了反应。所以焦点先放到「去授权」，第一个方向键到达时再按方向领一次，
            // 之后交给系统在两个按钮间移动；确认键松开时由拿到焦点的「去授权」响应。
            request.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
            request.setOnKeyListener(new DialogInterface.OnKeyListener() {
                boolean first = true;

                @Override
                public boolean onKey(DialogInterface dialog, int code, KeyEvent event) {
                    if (!first || event.getAction() != KeyEvent.ACTION_DOWN) return false;
                    boolean cancel = code == KeyEvent.KEYCODE_DPAD_LEFT;
                    if (!cancel && code != KeyEvent.KEYCODE_DPAD_RIGHT && code != KeyEvent.KEYCODE_DPAD_CENTER
                            && code != KeyEvent.KEYCODE_ENTER && code != KeyEvent.KEYCODE_DPAD_UP
                            && code != KeyEvent.KEYCODE_DPAD_DOWN) {
                        return false;
                    }
                    first = false;
                    Button target = request.getButton(cancel ? AlertDialog.BUTTON_NEGATIVE : AlertDialog.BUTTON_POSITIVE);
                    if (!target.requestFocus()) target.requestFocusFromTouch();
                    return false;
                }
            });
            return;
        }
        prefs.autoStart(on);
        toast(on ? "允许自启动！" : "禁止自启动！");
    }

    /** 按原 APK 的设置页组织：左列设置项，右列分类。 */
    void buildSettings(ArrayList<SettingsPanel.Category> out) {
        out.clear();

        SettingsPanel.Category lines = new SettingsPanel.Category("线路切换");
        Playlist.Channel playing = channel();
        int count = playing == null ? 0 : playing.urls.size();
        for (int line = 0; line < count; line++) {
            final int choice = line;
            lines.items.add(new SettingsPanel.Item("线路" + (line + 1), line == route, false, false, () -> {
                dismissOverlays();
                play(current, choice);
            }));
        }
        if (count == 0) lines.items.add(new SettingsPanel.Item("暂无正在播放的频道", false, false, false, null));
        out.add(lines);

        SettingsPanel.Category replay = new SettingsPanel.Category("断流控制");
        replay.items.add(new SettingsPanel.Item("关闭断流重载", prefs.replay() == 0, false, false, () -> prefs.replay(0)));
        int[] speeds = {30, 30, 30, 50, 50, 50, 70, 70, 70};
        int[] waits = {5, 10, 15, 5, 10, 15, 5, 10, 15};
        for (int index = 0; index < speeds.length; index++) {
            final int choice = index + 1;
            replay.items.add(new SettingsPanel.Item(speeds[index] + "k以下" + (waits[index] < 10 ? " " : "") + waits[index] + "秒",
                    prefs.replay() == choice, false, false, () -> prefs.replay(choice)));
        }
        out.add(replay);

        SettingsPanel.Category screen = new SettingsPanel.Category("屏幕比例");
        String[] ratios = {"全屏", "原始", "4 : 3", "16 : 9"};
        for (int value = 0; value < ratios.length; value++) {
            final int choice = value;
            screen.items.add(new SettingsPanel.Item(ratios[value], value == prefs.screen(), false, false, () -> {
                prefs.screen(choice);
                applyVideoSize();
            }));
        }
        // 原 APK 是每按一次翻转一次（j(0) 左右、j(1) 上下），这里做成两个开关。
        screen.items.add(new SettingsPanel.Item("垂直镜像", false, mirrorY, false, () -> {
            mirrorY = !mirrorY;
            installPlayback();
        }));
        screen.items.add(new SettingsPanel.Item("水平镜像", false, mirrorX, false, () -> {
            mirrorX = !mirrorX;
            installPlayback();
        }));
        out.add(screen);

        SettingsPanel.Category timeout = new SettingsPanel.Category("超时跳转");
        for (int value = 5; value <= 30; value += 5) {
            final int choice = value;
            timeout.items.add(new SettingsPanel.Item((value < 10 ? " " : "") + value + "秒", value == prefs.timeout(), false, false,
                    () -> prefs.timeout(choice)));
        }
        out.add(timeout);

        SettingsPanel.Category app = new SettingsPanel.Category("应用设置");
        app.items.add(new SettingsPanel.Item("开机自启", false, prefs.autoStart(), false, this::toggleAutoStart));
        app.items.add(new SettingsPanel.Item("显示网速", false, prefs.netSpeed(), false, () -> {
            prefs.netSpeed(!prefs.netSpeed());
            interfaceChanged();
            toast(prefs.netSpeed() ? "显示网速！" : "不显示啦！");
        }));
        app.items.add(new SettingsPanel.Item("时钟长显", false, prefs.clock(), false, () -> {
            prefs.clock(!prefs.clock());
            interfaceChanged();
            toast(prefs.clock() ? "设置为长显！" : "设置为点显！");
        }));
        app.items.add(new SettingsPanel.Item("换台反转", false, prefs.reverse(), false, () -> {
            prefs.reverse(!prefs.reverse());
            toast("换台反转设置完成！");
        }));
        app.items.add(new SettingsPanel.Item("换台跨类", false, prefs.cross(), false, () -> {
            prefs.cross(!prefs.cross());
            toast("跨分类功能切换完成！");
        }));
        // 原 APK 叫「台号时长」，实际是换台后底部节目条停留的时间。
        app.items.add(new SettingsPanel.Item("台号时长 " + (prefs.barTime() / 1000) + "秒", false, false, false,
                () -> editNumber("台号时长（换台后底部节目条停留的秒数）", (int) (prefs.barTime() / 1000), 1, 60,
                        value -> prefs.barTime(value))));
        app.items.add(new SettingsPanel.Item("Head-Agent", false, !prefs.agent().isEmpty(), false, this::editAgent));
        app.items.add(new SettingsPanel.Item("EPG接口", false, false, false, () -> editValue("EPG接口", epgAddress(), value -> {
            prefs.epg(value);
            epgRequested = true;
            epg.ensure(epgAddress(), playlist, epgListener, true);
        })));
        app.items.add(new SettingsPanel.Item("更新节目单", false, false, false, () -> {
            if (epgAddress().isEmpty()) {
                toast("订阅里没有节目单地址，请先设置 EPG接口");
                return;
            }
            epgRequested = true;
            toast("正在更新节目单");
            epg.ensure(epgAddress(), playlist, epgListener, true);
        }));
        out.add(app);

        SettingsPanel.Category source = new SettingsPanel.Category("订阅设置");
        source.items.add(new SettingsPanel.Item("订阅地址", false, false, false, () -> editValue("订阅地址", prefs.subscription(), value -> {
            prefs.subscription(value);
            refreshSubscription();
        })));
        source.items.add(new SettingsPanel.Item("更新节目列表", false, false, false, this::refreshSubscription));
        source.items.add(new SettingsPanel.Item("清空缓存", false, false, false, () -> {
            Store.clear(this);
            epg.forget();
            toast("已清空缓存");
        }));
        out.add(source);

        SettingsPanel.Category hidden = new SettingsPanel.Category("屏蔽分类");
        for (String name : playlist.groups) {
            hidden.items.add(new SettingsPanel.Item(name, false, false, prefs.hidden(name), () -> {
                prefs.toggleHidden(name);
                rebuildGroups();
                channelList.refresh();
            }));
        }
        out.add(hidden);

        SettingsPanel.Category about = new SettingsPanel.Category("关于");
        about.items.add(new SettingsPanel.Item("版本 " + version(), true, false, false, null));
        about.items.add(new SettingsPanel.Item("使用帮助", false, false, false, () -> {
            dismissOverlays();
            exitDialog.openHelp();
        }));
        out.add(about);
    }
}
