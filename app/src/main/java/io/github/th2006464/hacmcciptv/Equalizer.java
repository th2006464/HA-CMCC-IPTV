package io.github.th2006464.hacmcciptv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** 节目单里“正在播放”的跳动指示（原 epg_playing 的 Lottie 动画）。 */
final class Equalizer extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator animator;

    Equalizer(Context context) {
        super(context);
        paint.setColor(Ui.LIGHT_WHITE);
        setFocusable(false);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        sync();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        sync();
    }

    private void sync() {
        boolean wanted = isShown();
        if (wanted && animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(900L);
            animator.setInterpolator(new LinearInterpolator());
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.addUpdateListener(animation -> invalidate());
        }
        if (animator == null) return;
        if (wanted && !animator.isStarted()) animator.start();
        else if (!wanted && animator.isStarted()) animator.end();
    }

    private void stop() {
        if (animator != null && animator.isStarted()) animator.end();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (animator == null || !animator.isStarted()) return;
        float phase = animator.getAnimatedFraction();
        float width = Ui.px(6);
        float gap = Ui.px(5);
        float total = width * 4 + gap * 3;
        float left = (getWidth() - total) / 2f;
        float height = getHeight();
        for (int index = 0; index < 4; index++) {
            float wave = Math.abs((float) Math.sin((phase * 2 + index * 0.2) * Math.PI));
            float length = height * (0.3f + 0.7f * wave);
            canvas.drawRect(left + index * (width + gap), (height - length) / 2f, left + index * (width + gap) + width, (height + length) / 2f, paint);
        }
    }
}
