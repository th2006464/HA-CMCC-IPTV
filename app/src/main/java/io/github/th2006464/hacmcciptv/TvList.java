package io.github.th2006464.hacmcciptv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.ArrayList;

/**
 * 电视列表：代替原 APK 的 Leanback VerticalGridView。
 * 选中项由代码维护而不是依赖控件焦点，选中项贴着列表顶部，到末尾时最后一项贴底。
 */
final class TvList extends ScrollView {
    interface Binder {
        View create();

        void bind(View row, int position, boolean selected);
    }

    interface Listener {
        void onSelected(int position);

        void onActivated(int position);
    }

    private final LinearLayout column;
    private final Binder binder;
    private final ArrayList<View> rows = new ArrayList<>();
    private Listener listener;
    private int count;
    private int selected = -1;
    private boolean highlight = true;
    private boolean pendingScroll;
    /** 刚加进来的行还没布局，位置都是 0，这时的滚动目标算不出来。 */
    private boolean unlaid;
    private ValueAnimator scrolling;

    TvList(Context context, Binder binder) {
        super(context);
        this.binder = binder;
        setFocusable(false);
        setFocusableInTouchMode(false);
        setVerticalScrollBarEnabled(false);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        addView(column, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void setListener(Listener value) {
        listener = value;
    }

    int count() {
        return count;
    }

    int selected() {
        return selected;
    }

    /** 只有获得按键焦点的列才整行高亮，其余列只保留各自的选中位置。 */
    void setHighlight(boolean value) {
        if (highlight == value) return;
        highlight = value;
        rebind();
    }

    void setItems(int total) {
        count = total;
        if (rows.size() != count) unlaid = true;
        while (rows.size() > count) column.removeView(rows.remove(rows.size() - 1));
        while (rows.size() < count) {
            View row = binder.create();
            row.setOnClickListener(view -> activate(view));
            rows.add(row);
            column.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        rebind();
        // 行数变了，等下一次布局后直接定位到选中项，不做滚动动画。
        pendingScroll = true;
        if (selected >= count) select(count - 1, true);
    }

    void rebind() {
        for (int index = 0; index < rows.size(); index++) binder.bind(rows.get(index), index, highlight && index == selected);
    }

    void select(int position, boolean scroll) {
        position = count == 0 ? -1 : Math.max(0, Math.min(position, count - 1));
        int previous = selected;
        selected = position;
        if (previous >= 0 && previous < rows.size()) binder.bind(rows.get(previous), previous, false);
        if (position >= 0) binder.bind(rows.get(position), position, highlight);
        if (scroll) scrollSelection();
        if (previous != position && listener != null) listener.onSelected(position);
    }

    /** 上下移动，到头后绕到另一端。 */
    void move(int step) {
        if (count == 0) return;
        int position = (selected + step) % count;
        if (position < 0) position += count;
        select(position, true);
    }

    private void activate(View row) {
        int position = rows.indexOf(row);
        if (position < 0) return;
        select(position, true);
        if (listener != null) listener.onActivated(position);
    }

    private void scrollSelection() {
        if (selected < 0) {
            scrollTo(0, 0);
            return;
        }
        if (unlaid || getHeight() == 0 || getWidth() == 0) {
            // 浮层还没布局，或者新行还没量过：等 onLayout 后直接定位，不做动画。
            // 这时算出来的目标是 0，再滚过去会把 onLayout 的定位冲掉。
            pendingScroll = true;
            return;
        }
        smooth(target());
    }

    /** 滚动动画自己驱动，行数变了的时候能停下来，不挡 onLayout 的定位。 */
    private void smooth(int target) {
        if (scrolling != null) scrolling.cancel();
        if (getScrollY() == target) return;
        scrolling = ValueAnimator.ofInt(getScrollY(), target);
        scrolling.setDuration(250L);
        scrolling.setInterpolator(new DecelerateInterpolator());
        scrolling.addUpdateListener(animation -> scrollTo(0, (Integer) animation.getAnimatedValue()));
        scrolling.start();
    }

    private int target() {
        View row = rows.get(selected);
        int top = row.getTop();
        int content = column.getHeight();
        int limit = Math.max(0, content - getHeight());
        if (content - top < getHeight()) return limit;
        return Math.min(top, limit);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        unlaid = false;
        if (pendingScroll && selected >= 0 && selected < rows.size()) {
            pendingScroll = false;
            if (scrolling != null) {
                scrolling.cancel();
                scrolling = null;
            }
            scrollTo(0, target());
        }
    }
}
