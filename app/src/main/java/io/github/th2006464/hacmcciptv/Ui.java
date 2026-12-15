package io.github.th2006464.hacmcciptv;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 设计尺寸与配色。原电视直播 APK 以 1920×1080 的物理像素书写界面，并为每种分辨率准备一套 dimens；
 * 这里按屏幕等比换算（宽 / 1480 与 高 / 1080 取较小值），颜色取自原 APK 的 colors.xml。
 */
final class Ui {
    static final int EPG = 0xffa7abac;
    static final int WHITE = 0xffffffff;
    static final int LIGHT_WHITE = 0xe6ffffff;
    static final int DARK_WHITE = 0xff999999;
    static final int LIGHT_BLUE = 0xfa0099ff;
    static final int DEEP_BLUE = 0xff0099ff;
    static final int PINK = 0xed0099ff;
    static final int C_PINK = 0xe9dd5a86;
    static final int C_WHITE = 0xd0f5f1f1;
    static final int C_SETTING = 0x320099ff;
    static final int DIVIDER = 0xff4f4f4f;
    static final int PANEL = 0x9a000000;

    private static float scale = 1f;
    private static float density = 1f;
    private static float minText = 30f;

    private Ui() {}

    static void measure(DisplayMetrics metrics) {
        scale = Math.max(0.4f, Math.min(metrics.widthPixels / 1480f, metrics.heightPixels / 1080f));
        density = metrics.density;
        minText = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, metrics);
    }

    /** 设计稿像素换算成屏幕像素。 */
    static int px(float design) {
        return Math.max(1, Math.round(design * scale));
    }

    /** 设计稿字号换算成屏幕像素，手机上不小于 11sp。 */
    static float font(float design) {
        return Math.max(design * scale, minText);
    }

    static int dp(float value) {
        return Math.round(value * density);
    }

    /** 原 APK 的主题是 monospace，中文回落到系统字体，数字和字母为等宽。 */
    static TextView text(Context context, float design, int color) {
        TextView view = new TextView(context);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, font(design));
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    /** drawable/bg_gradient_*：从左到右的渐变。 */
    static GradientDrawable gradient(int start, int end) {
        return new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{start, end});
    }

    static GradientDrawable box(int color, float radius, float stroke, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(Math.max(0f, radius));
        if (stroke > 0) drawable.setStroke(Math.max(1, Math.round(stroke)), strokeColor);
        return drawable;
    }

    static FrameLayout.LayoutParams frame(int width, int height, int gravity) {
        return new FrameLayout.LayoutParams(width, height, gravity);
    }

    static LinearLayout.LayoutParams line(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    static void padding(View view, float left, float top, float right, float bottom) {
        view.setPadding(px(left), px(top), px(right), px(bottom));
    }

    /** 焦点项放大 1.05 倍，和原 APK 的分类、频道、设置项一致。 */
    static void zoom(View view, boolean selected) {
        float target = selected ? 1.05f : 1f;
        view.animate().scaleX(target).scaleY(target).setDuration(120L).start();
    }

    /** 未聚焦时末尾省略，聚焦后跑马灯。原 APK 这些行都是 singleLine，不折行。 */
    static void marquee(TextView view, boolean on) {
        view.setSingleLine(true);
        if (on) {
            view.setEllipsize(TextUtils.TruncateAt.MARQUEE);
            view.setMarqueeRepeatLimit(-1);
            view.setSelected(true);
        } else {
            view.setSelected(false);
            view.setEllipsize(TextUtils.TruncateAt.END);
        }
    }

    static boolean television(Activity activity) {
        UiModeManager manager = (UiModeManager) activity.getSystemService(Activity.UI_MODE_SERVICE);
        return manager != null && manager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION
                || activity.getPackageManager().hasSystemFeature("android.software.leanback");
    }

    /**
     * 电视上隐藏系统栏。Android 11 起改用 WindowInsetsController，它挂在窗口的 DecorView 上：
     * 还没 setContentView 就调用会拿不到 DecorView（电视上实测直接闪退），所以先让窗口把 DecorView 建出来。
     */
    static void hideSystemBars(Activity activity) {
        Window window = activity.getWindow();
        window.getDecorView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                return;
            }
        }
        window.getDecorView().setSystemUiVisibility(5894);
    }
}
