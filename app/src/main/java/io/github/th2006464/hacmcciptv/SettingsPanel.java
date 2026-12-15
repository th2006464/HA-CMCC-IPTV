package io.github.th2006464.hacmcciptv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.SparseIntArray;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.Animation;
import android.view.animation.TranslateAnimation;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

/**
 * 设置浮层（原 fragment_setting_list）：左列是当前分类的设置项（300），右列是分类（245），
 * 从右侧滑到左侧的停驻位置，45 秒无操作自动收起。
 */
final class SettingsPanel extends FrameLayout {
    static final class Item {
        final String title;
        /** 当前选中的值。 */
        final boolean chosen;
        /** 打开的开关。 */
        final boolean on;
        /** 被屏蔽的分类。 */
        final boolean strike;
        final Runnable action;

        Item(String title, boolean chosen, boolean on, boolean strike, Runnable action) {
            this.title = title;
            this.chosen = chosen;
            this.on = on;
            this.strike = strike;
            this.action = action;
        }
    }

    static final class Category {
        final String title;
        final ArrayList<Item> items = new ArrayList<>();

        Category(String title) {
            this.title = title;
        }
    }

    private static final int DEFAULT = 0x8871b4ca;

    private final PlayerActivity player;
    private final ArrayList<Category> categories = new ArrayList<>();
    private final SparseIntArray memory = new SparseIntArray();
    private final TvList categoryList;
    private final TvList itemList;
    private final LinearLayout panel;
    private final Runnable hider = () -> setVisibility(GONE);
    private boolean shown;
    private boolean fromExit;
    private boolean onItems;
    private int shownCategory = -1;

    SettingsPanel(PlayerActivity activity) {
        super(activity);
        player = activity;
        Context context = getContext();
        setVisibility(GONE);
        setFocusable(false);
        setOnClickListener(view -> close(true));

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.HORIZONTAL);
        panel.setClickable(true);
        addView(panel, Ui.frame(-2, -1, Gravity.LEFT));

        itemList = new TvList(context, new RowBinder(false));
        itemList.setListener(new TvList.Listener() {
            @Override
            public void onSelected(int position) {
            }

            @Override
            public void onActivated(int position) {
                activate();
            }
        });
        panel.addView(column(context, itemList), Ui.line(Ui.px(300), -1));
        View divider = new View(context);
        divider.setBackgroundColor(Ui.DIVIDER);
        panel.addView(divider, Ui.line(Ui.px(2), -1));

        categoryList = new TvList(context, new RowBinder(true));
        categoryList.setListener(new TvList.Listener() {
            @Override
            public void onSelected(int position) {
                showCategory(position);
            }

            @Override
            public void onActivated(int position) {
                if (itemList.count() > 0) {
                    onItems = true;
                    highlight();
                }
            }
        });
        panel.addView(column(context, categoryList), Ui.line(Ui.px(245), -1));
    }

    private static FrameLayout column(Context context, TvList list) {
        FrameLayout column = new FrameLayout(context);
        column.setBackgroundColor(Ui.PANEL);
        column.addView(list, Ui.frame(-1, -1, 0));
        return column;
    }

    boolean shown() {
        return shown;
    }

    /** returnToExit：从退出确认里进来时，关掉设置后回到退出确认。 */
    void open(boolean returnToExit) {
        shown = true;
        fromExit = returnToExit;
        panel.removeCallbacks(hider);
        player.buildSettings(categories);
        shownCategory = -1;
        categoryList.setItems(categories.size());
        categoryList.select(0, true);
        showCategory(0);
        onItems = false;
        highlight();
        setVisibility(VISIBLE);
        panel.startAnimation(slide(true));
        player.resetAutoHide();
    }

    void close(boolean animated) {
        if (!shown) return;
        shown = false;
        player.cancelAutoHide();
        if (animated) {
            panel.startAnimation(slide(false));
            panel.postDelayed(hider, 220L);
        } else {
            setVisibility(GONE);
        }
        if (fromExit) {
            fromExit = false;
            player.openExit();
        }
        player.syncTouchControls();
    }

    void hide() {
        shown = false;
        fromExit = false;
        panel.removeCallbacks(hider);
        setVisibility(GONE);
        player.syncTouchControls();
    }

    private static Animation slide(boolean enter) {
        TranslateAnimation animation = new TranslateAnimation(Animation.RELATIVE_TO_SELF, enter ? 1f : 0f,
                Animation.RELATIVE_TO_SELF, enter ? 0f : 1f, Animation.ABSOLUTE, 0f, Animation.ABSOLUTE, 0f);
        animation.setDuration(200L);
        animation.setInterpolator(new AccelerateInterpolator());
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
                    player.resetAutoHide();
                    (onItems ? itemList : categoryList).move(code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                }
                return true;
            // 左列是设置项，右列是分类：左键到设置项，右键回分类。
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (action == KeyEvent.ACTION_UP) {
                    player.resetAutoHide();
                    if (itemList.count() > 0) {
                        onItems = true;
                        highlight();
                    }
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (action == KeyEvent.ACTION_UP) {
                    player.resetAutoHide();
                    onItems = false;
                    highlight();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (action == KeyEvent.ACTION_UP) {
                    player.resetAutoHide();
                    if (onItems) activate();
                    else if (itemList.count() > 0) {
                        onItems = true;
                        highlight();
                    }
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_MENU:
                if (action == KeyEvent.ACTION_UP) close(true);
                return true;
            default:
                return false;
        }
    }

    private void highlight() {
        categoryList.setHighlight(!onItems);
        itemList.setHighlight(onItems);
    }

    private void showCategory(int position) {
        if (position < 0 || position >= categories.size()) return;
        ArrayList<Item> items = categories.get(position).items;
        if (shownCategory == position && itemList.count() == items.size()) return;
        shownCategory = position;
        itemList.setItems(items.size());
        int saved = memory.get(position, -1);
        itemList.select(saved >= 0 && saved < items.size() ? saved : 0, true);
        // 分类行的蓝字和粉条跟着 shownCategory 走，而选中回调发生在这一行绑定之后，要再绑一次。
        categoryList.rebind();
    }

    /** 执行设置项，然后按最新状态重建列表。 */
    private void activate() {
        int position = itemList.selected();
        if (shownCategory < 0 || shownCategory >= categories.size()) return;
        ArrayList<Item> items = categories.get(shownCategory).items;
        if (position < 0 || position >= items.size()) return;
        memory.put(shownCategory, position);
        Item item = items.get(position);
        if (item.action != null) item.action.run();
        if (!shown) return;
        player.buildSettings(categories);
        categoryList.rebind();
        int keep = Math.min(shownCategory, categories.size() - 1);
        shownCategory = -1;
        showCategory(keep);
    }

    /** 输入框关掉后按最新状态重画设置项（比如 Head-Agent 改回默认），选中位置不变。 */
    void refresh() {
        if (!shown) return;
        player.buildSettings(categories);
        categoryList.rebind();
        int keep = shownCategory;
        shownCategory = -1;
        showCategory(keep >= 0 ? keep : 0);
    }

    private static final class Row {
        final TextView name;
        final View bar;

        Row(TextView name, View bar) {
            this.name = name;
            this.bar = bar;
        }
    }

    private final class RowBinder implements TvList.Binder {
        private final boolean category;

        RowBinder(boolean category) {
            this.category = category;
        }

        @Override
        public View create() {
            Context context = getContext();
            FrameLayout row = new FrameLayout(context);
            row.setMinimumHeight(Ui.px(120));
            TextView name = Ui.text(context, 46, Ui.C_WHITE);
            name.setGravity(Gravity.CENTER);
            // 原 APK 的设置行没有左右内边距：300 宽正好放下「关闭断流重载」这类六字项。
            row.addView(name, Ui.frame(-1, -2, Gravity.CENTER));
            View bar = new View(context);
            bar.setBackgroundColor(Ui.PINK);
            FrameLayout.LayoutParams params = Ui.frame(Ui.px(6), -1, Gravity.RIGHT);
            params.rightMargin = Ui.px(10);
            row.addView(bar, params);
            row.setTag(new Row(name, bar));
            return row;
        }

        @Override
        public void bind(View view, int position, boolean selected) {
            Row row = (Row) view.getTag();
            if (category) {
                if (position >= categories.size()) return;
                row.name.setText(categories.get(position).title);
                row.name.setTextColor(position == shownCategory ? Ui.LIGHT_BLUE : Ui.C_WHITE);
                row.bar.setVisibility(position == shownCategory ? VISIBLE : INVISIBLE);
            } else {
                if (shownCategory < 0 || shownCategory >= categories.size()) return;
                ArrayList<Item> items = categories.get(shownCategory).items;
                if (position >= items.size()) return;
                Item item = items.get(position);
                row.name.setText(item.title);
                row.name.setTextColor(item.chosen ? Ui.DEEP_BLUE : item.on ? Ui.LIGHT_BLUE : item.strike ? Ui.C_PINK : Ui.C_WHITE);
                row.name.setPaintFlags(item.strike
                        ? row.name.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
                        : row.name.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
                row.bar.setVisibility(INVISIBLE);
            }
            view.setBackgroundColor(selected ? Ui.C_SETTING : Color.TRANSPARENT);
            Ui.marquee(row.name, selected);
            Ui.zoom(view, selected);
        }
    }
}
