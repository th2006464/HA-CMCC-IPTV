package io.github.th2006464.hacmcciptv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** 加载框里旋转的圆环（原 ez_loading 的 LoadingView）。 */
final class LoadingRing extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private ValueAnimator animator;
    private boolean running;

    LoadingRing(Context context) {
        super(context);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Ui.LIGHT_BLUE);
        paint.setStrokeWidth(Ui.px(6));
        setFocusable(false);
    }

    void spinning(boolean value) {
        if (value) {
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 360f);
                animator.setDuration(900L);
                animator.setInterpolator(new LinearInterpolator());
                animator.setRepeatCount(ValueAnimator.INFINITE);
                animator.addUpdateListener(animation -> setRotation((Float) animation.getAnimatedValue()));
            }
            if (!animator.isStarted()) animator.start();
            running = true;
        } else {
            running = false;
            if (animator != null && animator.isStarted()) animator.cancel();
        }
    }

    boolean spinning() {
        return running;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float inset = paint.getStrokeWidth() / 2f;
        oval.set(inset, inset, getWidth() - inset, getHeight() - inset);
        canvas.drawArc(oval, 0f, 270f, false, paint);
    }
}
