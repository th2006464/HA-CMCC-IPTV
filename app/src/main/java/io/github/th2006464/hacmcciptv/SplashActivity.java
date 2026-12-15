package io.github.th2006464.hacmcciptv;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 启动页（原 SplashActivity）：显示应用名并加载订阅，随后进入播放页。 */
public final class SplashActivity extends Activity {
    private static final long MINIMUM = 1500L;
    private static final long MAXIMUM = 9000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long shownAt = System.currentTimeMillis();
    private boolean left;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.measure(getResources().getDisplayMetrics());
        if (Ui.television(this)) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        root.addView(center, Ui.frame(-1, -1, 0));
        TextView title = Ui.text(this, 110, Color.WHITE);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setText("河南移动 IPTV");
        center.addView(title, Ui.line(-2, -2));
        TextView subtitle = Ui.text(this, 40, Ui.LIGHT_WHITE);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setText("电视直播");
        LinearLayout.LayoutParams params = Ui.line(-2, -2);
        params.topMargin = Ui.px(10);
        center.addView(subtitle, params);

        LinearLayout waiting = new LinearLayout(this);
        waiting.setGravity(Gravity.CENTER_VERTICAL);
        params = Ui.line(-2, -2);
        params.topMargin = Ui.px(80);
        center.addView(waiting, params);
        LoadingRing ring = new LoadingRing(this);
        waiting.addView(ring, Ui.line(Ui.px(56), Ui.px(56)));
        TextView status = Ui.text(this, 36, Ui.EPG);
        status.setText("正在加载频道列表…");
        LinearLayout.LayoutParams statusParams = Ui.line(-2, -2);
        statusParams.leftMargin = Ui.px(24);
        waiting.addView(status, statusParams);
        ring.spinning(true);
        setContentView(root);
        if (Ui.television(this)) Ui.hideSystemBars(this);

        Store.load(this, new Settings(this).subscription(), (playlist, cached, message) -> {
            ring.spinning(false);
            status.setText(message);
            leave();
        });
        handler.postDelayed(this::leave, MAXIMUM);
    }

    /** 至少停留 MINIMUM，最多等到 MAXIMUM，然后进入播放页。 */
    private void leave() {
        if (left) return;
        long wait = MINIMUM - (System.currentTimeMillis() - shownAt);
        if (wait > 0) {
            handler.postDelayed(this::leave, wait);
            return;
        }
        left = true;
        handler.removeCallbacksAndMessages(null);
        startActivity(new Intent(this, PlayerActivity.class));
        overridePendingTransition(0, 0);
        finish();
    }

    @Override
    public void onBackPressed() {
        // 启动页不响应返回键。
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && Ui.television(this)) Ui.hideSystemBars(this);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
