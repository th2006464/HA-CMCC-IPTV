package io.github.th2006464.hacmcciptv;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class MainActivity extends Activity {
    private static final String SUBSCRIPTION = "https://elykia093.github.io/HA-CMCC-IPTV/index.m3u";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> showStatus("连接超时 · 按右键切换线路，或检查 IPTV 网络");
    private List<Playlist.Channel> channels = Collections.emptyList();
    private int channelIndex;
    private int routeIndex;
    private int playGeneration;
    private int handledKey = KeyEvent.KEYCODE_UNKNOWN;
    private boolean loading;
    private boolean active;
    private boolean playRequested;
    private boolean television;
    private LinearLayout touchControls;
    private TextView listStatus;
    private VideoView video;
    private LinearLayout panel;
    private LinearLayout list;
    private TextView heading;
    private TextView status;
    private Button refresh;
    private View selectedRow;
    private String message = "正在加载频道订阅";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        UiModeManager uiMode = (UiModeManager) getSystemService(UI_MODE_SERVICE);
        television = uiMode.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION
                || getPackageManager().hasSystemFeature("android.software.leanback");
        if (television) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            getWindow().getDecorView().setSystemUiVisibility(5894);
        }
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.BLACK);
        video = new VideoView(this);
        video.setFocusable(false);
        screen.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        status = label(19, 0xffedf6ff);
        status.setPadding(dp(20), dp(12), dp(20), dp(12));
        status.setBackgroundColor(0xda101c31);
        FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        if (!television) bottom.bottomMargin = dp(58);
        screen.addView(status, bottom);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22), dp(20), dp(22), dp(18));
        panel.setBackgroundColor(0xf5101c31);
        int width = Math.min(dp(380), getResources().getDisplayMetrics().widthPixels * 2 / 3);
        screen.addView(panel, new FrameLayout.LayoutParams(television ? width : -1, -1, Gravity.LEFT));
        heading = label(25, Color.WHITE);
        heading.setTypeface(null, Typeface.BOLD);
        panel.addView(heading);
        if (!television) {
            listStatus = label(14, 0xffa6bdd4);
            panel.addView(listStatus);
        }
        refresh = button("刷新订阅");
        refresh.setOnClickListener(view -> load());
        panel.addView(refresh, new LinearLayout.LayoutParams(-1, dp(50)));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView help = label(14, 0xffa6bdd4);
        help.setText("确认选台 · 返回关闭列表\n全屏时上下换台，左右换线路");
        if (television) {
            panel.addView(help);
        } else {
            setupTouchControls(screen);
            screen.setOnApplyWindowInsetsListener((view, insets) -> {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                return insets;
            });
        }
        setContentView(screen);
        heading.setText("河南移动 IPTV");
        showStatus(message);
        refresh.requestFocus();
        load();
    }

    private void load() {
        if (loading) return;
        loading = true;
        heading.setText("正在更新频道…");
        new Thread(() -> {
            List<Playlist.Channel> loaded = Collections.emptyList();
            boolean fromCache = false;
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(SUBSCRIPTION).openConnection();
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);
                if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
                byte[] data;
                try (InputStream input = connection.getInputStream()) {
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int limit = 2 * 1024 * 1024;
                    for (int size; (size = input.read(buffer)) != -1;) {
                        if (output.size() + size > limit) throw new IOException("Subscription too large");
                        output.write(buffer, 0, size);
                    }
                    data = output.toByteArray();
                }
                loaded = Playlist.read(new InputStreamReader(new ByteArrayInputStream(data), StandardCharsets.UTF_8));
                if (loaded.isEmpty()) throw new IOException("Empty subscription");
                try (OutputStream output = openFileOutput("playlist.m3u", MODE_PRIVATE)) {
                    output.write(data);
                } catch (IOException ignored) {
                    // Keep the updated channels usable even if local storage is unavailable.
                }
            } catch (IOException error) {
                try (Reader input = new InputStreamReader(openFileInput("playlist.m3u"), StandardCharsets.UTF_8)) {
                    loaded = Playlist.read(input);
                    fromCache = !loaded.isEmpty();
                } catch (IOException ignored) {
                    // First launch has no cached playlist.
                }
            } finally {
                if (connection != null) connection.disconnect();
            }
            List<Playlist.Channel> result = loaded;
            boolean offline = fromCache;
            runOnUiThread(() -> applyPlaylist(result, offline));
        }, "iptv-subscription").start();
    }

    private void applyPlaylist(List<Playlist.Channel> result, boolean cached) {
        if (isFinishing() || isDestroyed()) return;
        loading = false;
        heading.setText("河南移动 IPTV");
        if (result.isEmpty()) {
            showStatus("频道订阅加载失败 · 请检查网络后刷新");
            return;
        }
        String currentUrl = playRequested ? channels.get(channelIndex).urls.get(routeIndex) : null;
        Playlist.Channel current = channels.isEmpty() ? null : channels.get(channelIndex);
        channels = result;
        channelIndex = 0;
        routeIndex = 0;
        if (current != null) {
            for (int index = 0; index < result.size(); index++) {
                Playlist.Channel candidate = result.get(index);
                if (candidate.name.equals(current.name) && candidate.group.equals(current.group)) {
                    channelIndex = index;
                    routeIndex = Math.max(0, candidate.urls.indexOf(currentUrl));
                    break;
                }
            }
        }
        renderChannels();
        if (playRequested && active && !channels.get(channelIndex).urls.get(routeIndex).equals(currentUrl)) {
            play();
        } else {
            showStatus((cached ? "缓存频道" : "已加载频道") + " · " + channels.size() + " 台");
        }
    }

    private void renderChannels() {
        list.removeAllViews();
        String group = null;
        for (int index = 0; index < channels.size(); index++) {
            Playlist.Channel channel = channels.get(index);
            if (!channel.group.equals(group)) {
                group = channel.group;
                TextView section = label(16, 0xff7dd3fc);
                section.setPadding(dp(8), dp(12), 0, dp(5));
                section.setText(group);
                list.addView(section);
            }
            final int position = index;
            Button row = button(channel.name + "    " + channel.urls.size() + " 条线路");
            row.setOnClickListener(view -> {
                channelIndex = position;
                routeIndex = 0;
                selectedRow = row;
                setListVisible(false);
                playRequested = true;
                play();
            });
            if (index == channelIndex) selectedRow = row;
            list.addView(row, new LinearLayout.LayoutParams(-1, dp(48)));
        }
        if (panel.getVisibility() == View.VISIBLE && selectedRow != null) selectedRow.requestFocus();
    }

    private void play() {
        Playlist.Channel channel = channels.get(channelIndex);
        stopPlayback();
        int generation = playGeneration;
        showStatus(channel.name + routeLabel(channel) + " · 正在连接");
        video.setOnPreparedListener(player -> {
            if (generation == playGeneration) {
                handler.removeCallbacks(timeout);
                showStatus(channel.name + routeLabel(channel));
                handler.postDelayed(() -> {
                    if (generation == playGeneration && panel.getVisibility() != View.VISIBLE) {
                        status.setVisibility(View.GONE);
                    }
                }, 3000);
            }
        });
        video.setOnErrorListener((player, what, extra) -> {
            if (generation == playGeneration) {
                handler.removeCallbacks(timeout);
                showStatus(channel.name + routeLabel(channel) + " · 播放失败，按右键换线路");
            }
            return true;
        });
        video.setOnCompletionListener(player -> {
            if (generation == playGeneration) showStatus("直播已结束 · 按确认选择频道");
        });
        video.setVideoURI(Uri.parse(channel.urls.get(routeIndex)));
        video.start();
        handler.postDelayed(timeout, 15000);
    }

    private String routeLabel(Playlist.Channel channel) {
        return " · 线路 " + (routeIndex + 1) + "/" + channel.urls.size();
    }

    private void stopPlayback() {
        playGeneration++;
        handler.removeCallbacks(timeout);
        video.stopPlayback();
    }

    @Override protected void onStart() {
        super.onStart();
        active = true;
        if (playRequested && !channels.isEmpty()) play();
    }

    @Override protected void onStop() {
        active = false;
        stopPlayback();
        super.onStop();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == handledKey) {
            if (event.getAction() == KeyEvent.ACTION_UP) handledKey = KeyEvent.KEYCODE_UNKNOWN;
            return true;
        }
        if (panel == null || panel.getVisibility() == View.VISIBLE) return super.dispatchKeyEvent(event);
        boolean select = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER
                || key == KeyEvent.KEYCODE_MENU || key == KeyEvent.KEYCODE_BACK;
        boolean channelKey = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_CHANNEL_UP || key == KeyEvent.KEYCODE_CHANNEL_DOWN;
        boolean routeKey = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (!select && !channelKey && !routeKey) return super.dispatchKeyEvent(event);
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            handledKey = key;
            if (select || channels.isEmpty()) {
                openChannels();
            } else {
                int step = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_CHANNEL_UP
                        || key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                changePlayback(channelKey, step);
            }
        }
        return true;
    }

    @Override public void onBackPressed() {
        if (panel.getVisibility() == View.VISIBLE && playRequested) {
            setListVisible(false);
        } else {
            super.onBackPressed();
        }
    }

    private void setupTouchControls(FrameLayout screen) {
        touchControls = new LinearLayout(this);
        touchControls.setBackgroundColor(0xf5101c31);
        touchControls.setPadding(dp(8), dp(5), dp(8), dp(5));
        addTouchControl("频道", this::openChannels);
        addTouchControl("上一台", () -> changePlayback(true, -1));
        addTouchControl("下一台", () -> changePlayback(true, 1));
        addTouchControl("换线路", () -> changePlayback(false, 1));
        screen.addView(touchControls, new FrameLayout.LayoutParams(-1, dp(58), Gravity.BOTTOM));
        touchControls.setVisibility(View.GONE);
    }

    private void addTouchControl(String title, Runnable action) {
        Button control = button(title);
        control.setTextSize(14);
        control.setGravity(Gravity.CENTER);
        control.setPadding(0, 0, 0, 0);
        control.setOnClickListener(view -> action.run());
        touchControls.addView(control, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void setListVisible(boolean visible) {
        panel.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (touchControls != null) touchControls.setVisibility(visible ? View.GONE : View.VISIBLE);
        showStatus(message);
    }

    private void openChannels() {
        setListVisible(true);
        renderChannels();
        if (selectedRow == null) refresh.requestFocus();
    }

    private void changePlayback(boolean changeChannel, int step) {
        if (channels.isEmpty()) return;
        if (changeChannel) {
            channelIndex = (channelIndex + step + channels.size()) % channels.size();
            routeIndex = 0;
        } else {
            int count = channels.get(channelIndex).urls.size();
            routeIndex = (routeIndex + step + count) % count;
        }
        playRequested = true;
        play();
    }

    private void showStatus(String text) {
        message = text;
        status.setText(text);
        if (listStatus != null) listStatus.setText(text);
        FrameLayout.LayoutParams position = (FrameLayout.LayoutParams) status.getLayoutParams();
        position.leftMargin = television && panel.getVisibility() == View.VISIBLE ? panel.getLayoutParams().width : 0;
        status.setLayoutParams(position);
        status.setVisibility(television || panel.getVisibility() != View.VISIBLE ? View.VISIBLE : View.GONE);
    }

    private Button button(String title) {
        Button button = new Button(this);
        button.setText(title);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xff071425, 0xffe4efff}));
        StateListDrawable colors = new StateListDrawable();
        colors.addState(new int[]{android.R.attr.state_focused}, rounded(0xff7dd3fc));
        colors.addState(new int[]{}, rounded(0xff172942));
        button.setBackground(colors);
        return button;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(8));
        return background;
    }

    private TextView label(int size, int color) {
        TextView view = new TextView(this);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }
}
