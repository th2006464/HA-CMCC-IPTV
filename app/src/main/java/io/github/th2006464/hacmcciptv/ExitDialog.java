package io.github.th2006464.hacmcciptv;

import android.content.Context;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.ScaleAnimation;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;

/**
 * 退出确认（原 ez_exit_dialog）：按返回键弹出，整屏压暗，缩放到 1.0。
 * 左侧是版本、订阅地址、设备和使用提示，右下角是「刷新订阅」「设置」「退出」；《查看帮助》进入帮助页。
 */
final class ExitDialog extends FrameLayout {
    private static final int DEFAULT = 0x8871b4ca;

    private final PlayerActivity player;
    private final LinearLayout content;
    private final ArrayList<TextView> actions = new ArrayList<>();
    private final ArrayList<Runnable> callbacks = new ArrayList<>();
    private final ArrayList<Boolean> framed = new ArrayList<>();
    private final Runnable hider = () -> setVisibility(GONE);
    private boolean shown;
    private boolean help;
    /** 帮助页的正文滚动区，上下键翻页用。 */
    private ScrollView helpScroll;
    private int focus;

    ExitDialog(PlayerActivity activity) {
        super(activity);
        player = activity;
        setVisibility(GONE);
        setFocusable(false);
        setBackgroundColor(Ui.PANEL);
        setOnClickListener(view -> close(true));
        content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setClickable(true);
        Ui.padding(content, 60, 60, 60, 60);
        addView(content, Ui.frame(-1, -1, 0));
        buildMain();
    }

    boolean shown() {
        return shown;
    }

    void open() {
        if (help) buildMain();
        shown = true;
        content.removeCallbacks(hider);
        setVisibility(VISIBLE);
        content.startAnimation(zoom(true));
        focus = actions.size() - 1;
        highlight();
        player.resetAutoHide();
    }

    void openHelp() {
        buildHelp();
        shown = true;
        content.removeCallbacks(hider);
        setVisibility(VISIBLE);
        focus = 0;
        highlight();
        player.resetAutoHide();
    }

    void close(boolean animated) {
        if (!shown) return;
        shown = false;
        player.cancelAutoHide();
        if (animated) {
            content.startAnimation(zoom(false));
            content.postDelayed(hider, 200L);
        } else {
            setVisibility(GONE);
        }
        player.syncTouchControls();
    }

    void hide() {
        shown = false;
        content.removeCallbacks(hider);
        if (help) buildMain();
        setVisibility(GONE);
        player.syncTouchControls();
    }

    private static Animation zoom(boolean enter) {
        ScaleAnimation animation = new ScaleAnimation(enter ? 0.9f : 1f, enter ? 1f : 0.95f,
                enter ? 0.9f : 1f, enter ? 1f : 0.95f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        animation.setDuration(200L);
        animation.setInterpolator(new DecelerateInterpolator());
        return animation;
    }

    boolean dispatch(KeyEvent event) {
        if (!shown) return false;
        int code = event.getKeyCode();
        int action = event.getAction();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (action == KeyEvent.ACTION_DOWN) {
                    // 帮助页只有「返回」一个按钮，上下键用来翻看正文（遥控器没法滑动）。
                    if (help) scrollHelp(code == KeyEvent.KEYCODE_DPAD_UP);
                    else if (!actions.isEmpty()) {
                        int count = actions.size();
                        focus = (focus + (code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1) + count) % count;
                        highlight();
                    }
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (action == KeyEvent.ACTION_UP && focus >= 0 && focus < actions.size()) callbacks.get(focus).run();
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_MENU:
                if (action == KeyEvent.ACTION_UP) {
                    if (help) {
                        buildMain();
                        focus = actions.size() - 1;
                        highlight();
                    } else {
                        close(true);
                    }
                }
                return true;
            default:
                return false;
        }
    }

    private void buildMain() {
        help = false;
        actions.clear();
        callbacks.clear();
        framed.clear();
        content.removeAllViews();
        Context context = getContext();

        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);
        content.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        left.addView(action("版本：" + player.version() + " 《查看帮助》", 45, Ui.C_PINK, this::buildHelp, true), Ui.line(-1, Ui.px(110)));

        TextView address = Ui.text(context, 40, Ui.WHITE);
        address.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        address.setMaxLines(2);
        address.setText("订阅地址：" + player.prefs.subscription());
        left.addView(address, Ui.line(-1, Ui.px(96)));

        DisplayMetrics metrics = getResources().getDisplayMetrics();
        TextView device = Ui.text(context, 45, Ui.LIGHT_BLUE);
        device.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        device.setText("当前设备：" + Build.MODEL + " · " + metrics.widthPixels + "×" + metrics.heightPixels);
        left.addView(device, Ui.line(-1, Ui.px(110)));

        TextView notice = Ui.text(context, 40, Ui.WHITE);
        notice.setGravity(Gravity.START | Gravity.TOP);
        notice.setLineSpacing(Ui.px(14), 1f);
        notice.setText("上下键换台，左右键换线路\n确认键打开频道列表，菜单键打开设置\n数字键输入台号，频道列表里按菜单键收藏\n线路需要接入河南移动 IPTV 网络后才能播放");
        ScrollView scroll = new ScrollView(context);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(notice);
        left.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout right = new LinearLayout(context);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.BOTTOM);
        content.addView(right, Ui.line(Ui.px(560), -1));
        addButton(right, action("刷新订阅", 40, Ui.WHITE, player::refreshSubscription, false));
        addButton(right, action("设置", 40, Ui.WHITE, () -> player.openSettings(true), false));
        addButton(right, action("退出", 40, Ui.WHITE, player::exit, false));
        focus = actions.size() - 1;
        highlight();
    }

    private void buildHelp() {
        help = true;
        actions.clear();
        callbacks.clear();
        framed.clear();
        content.removeAllViews();
        Context context = getContext();

        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        content.addView(page, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        TextView title = Ui.text(context, 60, Ui.WHITE);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setText("使用帮助");
        page.addView(title, Ui.line(-1, Ui.px(130)));
        TextView body = Ui.text(context, 40, Ui.C_WHITE);
        body.setGravity(Gravity.START | Gravity.TOP);
        body.setLineSpacing(Ui.px(14), 1f);
        body.setText("遥控器\n· 上下键换台，左右键切换线路\n· 确认键打开频道列表，菜单键打开设置\n· 数字键输入台号，稍候直接跳转\n· 返回键打开本菜单\n\n频道列表\n· 左右键在分类、频道、节目单之间移动，上下键滚动\n· 频道上按菜单键收藏或取消收藏\n\n设置\n· 线路切换、屏幕比例：选当前频道的线路和画面比例，可以开镜像\n· 断流控制：网速持续低于设定值时自动重载\n· 超时跳转：起播或缓冲等多久没画面就换线路，直播源直接换台\n· 应用设置：开机自启（Android 10 及以上要先授权悬浮窗）、网速、时钟、换台反转、跨分类、台号时长、Head-Agent、EPG接口\n· 订阅设置、屏蔽分类：改订阅地址、更新列表、清空缓存、隐藏分类\n\n手机\n· 底部按钮换台、换线路和打开设置，返回键打开本菜单\n\n网络\n· 频道列表可以从普通网络加载\n· 播放需要接入河南移动 IPTV 网络");
        ScrollView scroll = new ScrollView(context);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        helpScroll = scroll;

        LinearLayout right = new LinearLayout(context);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.BOTTOM);
        content.addView(right, Ui.line(Ui.px(560), -1));
        addButton(right, action("返回", 40, Ui.WHITE, this::buildMain, false));
        focus = 0;
        highlight();
    }

    private TextView action(String text, int design, int color, Runnable callback, boolean frame) {
        TextView view = Ui.text(getContext(), design, color);
        view.setText(text);
        view.setGravity(frame ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER);
        view.setPadding(frame ? Ui.px(20) : 0, 0, frame ? Ui.px(20) : 0, 0);
        view.setClickable(true);
        final int index = actions.size();
        actions.add(view);
        callbacks.add(callback);
        framed.add(frame);
        view.setOnClickListener(target -> {
            focus = index;
            highlight();
            callback.run();
        });
        return view;
    }

    private static void addButton(LinearLayout column, TextView view) {
        LinearLayout.LayoutParams params = Ui.line(-1, Ui.px(80));
        params.topMargin = Ui.px(16);
        column.addView(view, params);
    }

    /** 帮助正文一次翻大半屏，上下键都按得到底。 */
    private void scrollHelp(boolean up) {
        if (helpScroll == null) return;
        int step = Math.max(1, helpScroll.getHeight() - Ui.px(200));
        helpScroll.smoothScrollBy(0, up ? -step : step);
    }

    private void highlight() {
        for (int index = 0; index < actions.size(); index++) {
            TextView view = actions.get(index);
            boolean on = index == focus;
            if (framed.get(index)) {
                view.setBackground(Ui.box(0, Ui.dp(5), on ? Ui.px(6) : 0, Ui.C_PINK));
            } else {
                view.setBackground(Ui.box(on ? Ui.LIGHT_BLUE : DEFAULT, Ui.dp(3), 0, 0));
            }
        }
    }
}
