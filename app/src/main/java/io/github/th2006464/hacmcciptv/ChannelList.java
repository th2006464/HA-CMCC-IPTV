package io.github.th2006464.hacmcciptv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.Animation;
import android.view.animation.TranslateAnimation;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Collections;
import java.util.List;

/**
 * 频道列表浮层（原 fragment_channel_list）：分类 | 频道 | 节目单三列，从左侧滑入，10 秒无操作自动收起。
 * 右侧一列收起时是「节目信息」提示条，在频道上按右键展开成当天的节目单。
 */
final class ChannelList extends FrameLayout {
    private static final int GROUPS = 0;
    private static final int CHANNELS = 1;
    private static final int PROGRAMMES = 2;

    private final PlayerActivity player;
    private final LinearLayout panel;
    private final TvList groupList;
    private final TvList channelList;
    private final TvList programmeList;
    private final FrameLayout hintStrip;
    private final FrameLayout programmeColumn;
    private final LoadingRing programmeRing;
    private final TextView programmeDescription;
    private final Runnable hider = () -> setVisibility(GONE);
    private List<Epg.Programme> programmes = Collections.emptyList();
    private int focus = CHANNELS;
    private int groupShown = -1;
    private boolean shown;
    private boolean expanded;

    ChannelList(PlayerActivity activity) {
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

        groupList = new TvList(context, new GroupBinder());
        groupList.setListener(new TvList.Listener() {
            @Override
            public void onSelected(int position) {
                showGroup(position);
            }

            @Override
            public void onActivated(int position) {
                if (channelList.count() > 0) moveFocus(CHANNELS);
            }
        });
        panel.addView(column(0xbb000000, 0xaa000000, groupList), Ui.line(Ui.px(380), -1));
        panel.addView(divider(context), Ui.line(Ui.px(2), -1));

        channelList = new TvList(context, new ChannelBinder());
        channelList.setListener(new TvList.Listener() {
            @Override
            public void onSelected(int position) {
                collapse();
            }

            @Override
            public void onActivated(int position) {
                confirm();
            }
        });
        panel.addView(column(0xaa000000, 0x88000000, channelList), Ui.line(Ui.px(530), -1));
        panel.addView(divider(context), Ui.line(Ui.px(2), -1));

        // 右侧：收起时是“节目信息”提示条，展开后是节目单。
        FrameLayout slot = new FrameLayout(context);
        panel.addView(slot, Ui.line(Ui.px(390), -1));
        hintStrip = new FrameLayout(context);
        hintStrip.setBackground(Ui.gradient(0x88100f0b, 0x00000000));
        hintStrip.setClickable(true);
        hintStrip.setOnClickListener(view -> right());
        slot.addView(hintStrip, Ui.frame(-1, -1, 0));
        FrameLayout.LayoutParams arrowParams = Ui.frame(Ui.px(30), Ui.px(56), Gravity.LEFT | Gravity.CENTER_VERTICAL);
        arrowParams.leftMargin = Ui.px(60);
        hintStrip.addView(new Chevron(context), arrowParams);
        TextView label = Ui.text(context, 35, Ui.WHITE);
        label.setText("节\n目\n信\n息");
        label.setGravity(Gravity.CENTER);
        label.setLineSpacing(Ui.px(6), 1f);
        hintStrip.addView(label, Ui.frame(-1, -1, 0));

        programmeColumn = new FrameLayout(context);
        programmeColumn.setBackground(Ui.gradient(0x88000000, 0x77000000));
        programmeColumn.setVisibility(INVISIBLE);
        slot.addView(programmeColumn, Ui.frame(-1, -1, 0));
        programmeList = new TvList(context, new ProgrammeBinder());
        programmeColumn.addView(programmeList, Ui.frame(-1, -1, 0));
        programmeRing = new LoadingRing(context);
        programmeDescription = Ui.text(context, 35, Ui.WHITE);
        programmeDescription.setGravity(Gravity.CENTER);
        LinearLayout waiting = new LinearLayout(context);
        waiting.setOrientation(LinearLayout.VERTICAL);
        waiting.setGravity(Gravity.CENTER_HORIZONTAL);
        waiting.addView(programmeRing, Ui.line(Ui.px(100), Ui.px(100)));
        LinearLayout.LayoutParams descriptionParams = Ui.line(-2, -2);
        descriptionParams.topMargin = Ui.px(50);
        waiting.addView(programmeDescription, descriptionParams);
        programmeColumn.addView(waiting, Ui.frame(-2, -2, Gravity.CENTER));
    }

    private static FrameLayout column(int start, int end, TvList list) {
        FrameLayout column = new FrameLayout(list.getContext());
        column.setBackground(Ui.gradient(start, end));
        column.addView(list, Ui.frame(-1, -1, 0));
        return column;
    }

    private static View divider(Context context) {
        View divider = new View(context);
        divider.setBackgroundColor(Ui.DIVIDER);
        return divider;
    }

    private static Drawable heart() {
        Path path = new Path();
        path.moveTo(12f, 21.35f);
        path.lineTo(10.55f, 20.03f);
        path.cubicTo(5.4f, 15.36f, 2f, 12.28f, 2f, 8.5f);
        path.cubicTo(2f, 5.42f, 4.42f, 3f, 7.5f, 3f);
        path.cubicTo(9.17f, 3f, 10.76f, 3.77f, 11.74f, 5.03f);
        path.lineTo(12f, 5.35f);
        path.lineTo(12.26f, 5.03f);
        path.cubicTo(13.24f, 3.77f, 14.83f, 3f, 16.5f, 3f);
        path.cubicTo(19.58f, 3f, 22f, 5.42f, 22f, 8.5f);
        path.cubicTo(22f, 12.28f, 18.6f, 15.36f, 13.45f, 20.03f);
        path.close();
        ShapeDrawable drawable = new ShapeDrawable(new PathShape(path, 24f, 24f));
        drawable.getPaint().setColor(Ui.PINK);
        drawable.getPaint().setAntiAlias(true);
        return drawable;
    }

    boolean shown() {
        return shown;
    }

    void open() {
        shown = true;
        panel.removeCallbacks(hider);
        rebuild();
        setVisibility(VISIBLE);
        panel.startAnimation(slide(true));
        player.resetAutoHide();
    }

    /** 关闭；animated 为 false 时立即消失，用于切换到别的浮层。 */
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
        player.syncTouchControls();
    }

    void hide() {
        shown = false;
        panel.removeCallbacks(hider);
        collapse();
        setVisibility(GONE);
        player.syncTouchControls();
    }

    private static Animation slide(boolean enter) {
        TranslateAnimation animation = new TranslateAnimation(Animation.RELATIVE_TO_SELF, enter ? -1f : 0f,
                Animation.RELATIVE_TO_SELF, enter ? 0f : -1f, Animation.ABSOLUTE, 0f, Animation.ABSOLUTE, 0f);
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
                if (action == KeyEvent.ACTION_DOWN) move(code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (action == KeyEvent.ACTION_UP) left();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (action == KeyEvent.ACTION_UP) right();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (action == KeyEvent.ACTION_UP) confirm();
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (action == KeyEvent.ACTION_UP) player.closeOverlays();
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (action == KeyEvent.ACTION_UP) menu();
                return true;
            default:
                return false;
        }
    }

    /** 收藏、节目单、订阅等数据变化后刷新已经显示的内容。 */
    void refresh() {
        if (!shown) return;
        int group = Math.max(0, groupShown);
        int keep = channelList.selected();
        if (groupList.count() != player.groups.size()) groupList.setItems(player.groups.size());
        else groupList.rebind();
        groupShown = -1;
        groupList.select(group, true);
        showGroup(group);
        channelList.select(keep, true);
        if (expanded && groupShown >= 0 && groupShown < player.groups.size()) renderProgrammes();
        else collapse();
    }

    private void rebuild() {
        collapse();
        if (player.groups.isEmpty()) {
            groupList.setItems(0);
            channelList.setItems(0);
            moveFocus(GROUPS);
            return;
        }
        groupList.setItems(player.groups.size());
        int group = player.currentGroup >= 0 && player.currentGroup < player.groups.size()
                ? player.currentGroup : Math.min(1, player.groups.size() - 1);
        groupShown = -1;
        groupList.select(group, true);
        showGroup(group);
        moveFocus(channelList.count() > 0 ? CHANNELS : GROUPS);
    }

    private void showGroup(int position) {
        if (position < 0 || position >= player.groups.size()) return;
        PlayerActivity.Group group = player.groups.get(position);
        if (groupShown == position && channelList.count() == group.channels.size()) return;
        groupShown = position;
        channelList.setItems(group.channels.size());
        int at = group.channels.indexOf(Integer.valueOf(player.current));
        channelList.select(at >= 0 ? at : 0, true);
        collapse();
    }

    /** 只有获得按键焦点的列整行高亮，其余列只保留各自的选中位置。 */
    private void moveFocus(int target) {
        focus = target;
        groupList.setHighlight(target == GROUPS);
        channelList.setHighlight(target == CHANNELS);
        programmeList.setHighlight(target == PROGRAMMES);
    }

    private void move(int step) {
        player.resetAutoHide();
        if (focus == GROUPS) groupList.move(step);
        else if (focus == CHANNELS) channelList.move(step);
        else programmeList.move(step);
    }

    private void left() {
        player.resetAutoHide();
        if (focus == PROGRAMMES) {
            collapse();
            moveFocus(CHANNELS);
        } else if (focus == CHANNELS) {
            moveFocus(GROUPS);
        }
    }

    private void right() {
        player.resetAutoHide();
        if (focus == GROUPS) {
            if (channelList.count() > 0) moveFocus(CHANNELS);
        } else if (focus == CHANNELS) {
            expanded = true;
            hintStrip.setVisibility(GONE);
            programmeColumn.setVisibility(VISIBLE);
            renderProgrammes();
            moveFocus(PROGRAMMES);
        }
    }

    private void collapse() {
        if (!expanded) return;
        expanded = false;
        programmeRing.spinning(false);
        programmeColumn.setVisibility(INVISIBLE);
        hintStrip.setVisibility(VISIBLE);
    }

    private void confirm() {
        player.resetAutoHide();
        if (focus == GROUPS) {
            right();
            return;
        }
        if (focus != CHANNELS) return;
        int position = channelList.selected();
        PlayerActivity.Group group = player.groups.get(groupShown);
        if (position < 0 || position >= group.channels.size()) return;
        int index = group.channels.get(position);
        close(true);
        player.playFromList(index, groupShown);
    }

    /** 频道上按菜单键收藏或取消收藏，其余位置收起列表。 */
    private void menu() {
        player.resetAutoHide();
        int position = channelList.selected();
        PlayerActivity.Group group = groupShown >= 0 && groupShown < player.groups.size() ? player.groups.get(groupShown) : null;
        if (focus != CHANNELS || group == null || position < 0 || position >= group.channels.size()) {
            close(true);
            return;
        }
        player.toggleFavorite(group.channels.get(position));
    }

    private void renderProgrammes() {
        if (groupShown < 0 || groupShown >= player.groups.size()) return;
        PlayerActivity.Group group = player.groups.get(groupShown);
        int position = channelList.selected();
        Playlist.Channel channel = null;
        if (position >= 0 && position < group.channels.size()) {
            channel = player.playlist.channels.get(group.channels.get(position));
        }
        programmes = channel == null ? Collections.<Epg.Programme>emptyList() : player.epg.day(channel);
        boolean waiting = programmes.isEmpty() && player.epg.loading();
        programmeList.setItems(programmes.size());
        programmeRing.setVisibility(waiting ? VISIBLE : GONE);
        programmeRing.spinning(waiting);
        programmeDescription.setVisibility(programmes.isEmpty() ? VISIBLE : GONE);
        programmeDescription.setText(waiting ? "加载中，请稍候……" : "暂无节目信息");
        long now = System.currentTimeMillis();
        for (int index = 0; index < programmes.size(); index++) {
            if (programmes.get(index).stop > now) {
                programmeList.select(index, true);
                break;
            }
        }
    }

    private static final class GroupRow {
        final TextView name;
        final TextView count;
        final View bar;

        GroupRow(TextView name, TextView count, View bar) {
            this.name = name;
            this.count = count;
            this.bar = bar;
        }
    }

    private final class GroupBinder implements TvList.Binder {
        @Override
        public View create() {
            Context context = getContext();
            FrameLayout row = new FrameLayout(context);
            row.setMinimumHeight(Ui.px(120));
            TextView name = Ui.text(context, 46, Ui.EPG);
            name.setGravity(Gravity.CENTER);
            name.setPadding(Ui.px(16), 0, Ui.px(16), 0);
            row.addView(name, Ui.frame(-1, -2, Gravity.CENTER));
            TextView count = Ui.text(context, 26, Ui.LIGHT_WHITE);
            count.setGravity(Gravity.CENTER);
            count.setVisibility(GONE);
            FrameLayout.LayoutParams params = Ui.frame(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            params.topMargin = Ui.px(84);
            row.addView(count, params);
            View bar = new View(context);
            bar.setBackgroundColor(Ui.PINK);
            params = Ui.frame(Ui.px(6), -1, Gravity.RIGHT);
            params.rightMargin = Ui.px(10);
            row.addView(bar, params);
            row.setTag(new GroupRow(name, count, bar));
            return row;
        }

        @Override
        public void bind(View view, int position, boolean selected) {
            if (position >= player.groups.size()) return;
            GroupRow row = (GroupRow) view.getTag();
            PlayerActivity.Group group = player.groups.get(position);
            boolean playing = position == player.currentGroup;
            row.name.setText(group.name);
            row.name.setTextColor(selected ? Ui.LIGHT_WHITE : playing ? Ui.LIGHT_BLUE : Ui.WHITE);
            row.count.setText("频道数：" + group.channels.size());
            row.count.setVisibility(selected ? VISIBLE : GONE);
            row.bar.setVisibility(playing ? VISIBLE : INVISIBLE);
            Ui.marquee(row.name, selected);
            Ui.zoom(view, selected);
        }
    }

    private static final class ChannelRow {
        final TextView number;
        final TextView name;
        final TextView programme;
        final ImageView favorite;
        final View bar;

        ChannelRow(TextView number, TextView name, TextView programme, ImageView favorite, View bar) {
            this.number = number;
            this.name = name;
            this.programme = programme;
            this.favorite = favorite;
            this.bar = bar;
        }
    }

    private final class ChannelBinder implements TvList.Binder {
        @Override
        public View create() {
            Context context = getContext();
            FrameLayout row = new FrameLayout(context);
            row.setMinimumHeight(Ui.px(120));
            TextView number = Ui.text(context, 36, Ui.EPG);
            number.setGravity(Gravity.CENTER);
            number.setMinWidth(Ui.px(80));
            number.setPadding(Ui.px(8), 0, Ui.px(8), 0);
            FrameLayout.LayoutParams params = Ui.frame(-2, -2, Gravity.LEFT | Gravity.CENTER_VERTICAL);
            params.leftMargin = Ui.px(35);
            row.addView(number, params);
            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);
            TextView name = Ui.text(context, 40, Ui.EPG);
            TextView programme = Ui.text(context, 26, Ui.EPG);
            programme.setVisibility(GONE);
            labels.addView(name, Ui.line(-2, -2));
            labels.addView(programme, Ui.line(-2, -2));
            params = Ui.frame(Ui.px(360), -2, Gravity.LEFT | Gravity.CENTER_VERTICAL);
            params.leftMargin = Ui.px(155);
            row.addView(labels, params);
            ImageView favorite = new ImageView(context);
            favorite.setImageDrawable(heart());
            favorite.setScaleType(ImageView.ScaleType.FIT_CENTER);
            favorite.setPadding(Ui.px(12), Ui.px(30), Ui.px(12), Ui.px(30));
            params = Ui.frame(Ui.px(50), -1, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            params.rightMargin = Ui.px(20);
            row.addView(favorite, params);
            View bar = new View(context);
            bar.setBackgroundColor(Ui.PINK);
            params = Ui.frame(Ui.px(6), -1, Gravity.RIGHT);
            params.rightMargin = Ui.px(10);
            row.addView(bar, params);
            row.setTag(new ChannelRow(number, name, programme, favorite, bar));
            return row;
        }

        @Override
        public void bind(View view, int position, boolean selected) {
            if (groupShown < 0 || groupShown >= player.groups.size()) return;
            PlayerActivity.Group group = player.groups.get(groupShown);
            if (position >= group.channels.size()) return;
            ChannelRow row = (ChannelRow) view.getTag();
            int index = group.channels.get(position);
            Playlist.Channel channel = player.playlist.channels.get(index);
            boolean playing = index == player.current;
            row.number.setText(" " + channel.number + " ");
            row.number.setTextColor(selected ? Ui.LIGHT_WHITE : Ui.EPG);
            row.number.setBackground(Ui.box(0, Ui.px(5), Ui.dp(0.5f), selected ? Ui.LIGHT_WHITE : Ui.EPG));
            row.name.setText(channel.name);
            row.name.setTextColor(selected ? Ui.LIGHT_WHITE : playing ? Ui.LIGHT_BLUE : Ui.EPG);
            Epg.Programme now = player.epg.now(channel);
            row.programme.setVisibility(now == null ? GONE : VISIBLE);
            if (now != null) row.programme.setText(now.title);
            row.favorite.setVisibility(player.prefs.favorite(channel) ? VISIBLE : INVISIBLE);
            row.bar.setVisibility(playing ? VISIBLE : INVISIBLE);
            Ui.marquee(row.name, selected);
            Ui.zoom(view, selected);
        }
    }

    private static final class ProgrammeRow {
        final TextView time;
        final TextView name;
        final Equalizer playing;

        ProgrammeRow(TextView time, TextView name, Equalizer playing) {
            this.time = time;
            this.name = name;
            this.playing = playing;
        }
    }

    private final class ProgrammeBinder implements TvList.Binder {
        @Override
        public View create() {
            Context context = getContext();
            FrameLayout row = new FrameLayout(context);
            row.setMinimumHeight(Ui.px(154));
            TextView time = Ui.text(context, 36, Ui.EPG);
            time.setGravity(Gravity.CENTER);
            time.setPadding(Ui.px(20), 0, Ui.px(20), 0);
            FrameLayout.LayoutParams params = Ui.frame(-2, Ui.px(60), Gravity.TOP | Gravity.LEFT);
            params.topMargin = Ui.px(15);
            row.addView(time, params);
            Equalizer playing = new Equalizer(context);
            params = Ui.frame(Ui.px(40), Ui.px(40), Gravity.TOP | Gravity.LEFT);
            params.leftMargin = Ui.px(170);
            params.topMargin = Ui.px(25);
            row.addView(playing, params);
            TextView name = Ui.text(context, 36, Ui.EPG);
            params = Ui.frame(-1, Ui.px(60), Gravity.TOP | Gravity.LEFT);
            params.setMargins(Ui.px(20), Ui.px(75), Ui.px(40), 0);
            row.addView(name, params);
            row.setTag(new ProgrammeRow(time, name, playing));
            return row;
        }

        @Override
        public void bind(View view, int position, boolean selected) {
            if (position >= programmes.size()) return;
            ProgrammeRow row = (ProgrammeRow) view.getTag();
            Epg.Programme programme = programmes.get(position);
            long now = System.currentTimeMillis();
            boolean current = now >= programme.start && now < programme.stop;
            row.time.setText(Epg.clock(programme.start));
            row.time.setTextColor(selected || current ? Ui.LIGHT_WHITE : Ui.EPG);
            row.name.setText(programme.title);
            row.name.setTextColor(selected ? Ui.LIGHT_WHITE : Ui.EPG);
            row.playing.setVisibility(current ? VISIBLE : GONE);
            Ui.marquee(row.name, selected);
            Ui.zoom(view, selected);
        }
    }

    /** 提示条左侧的右箭头（原 lb_ic_actions_right_arrow）。 */
    private static final class Chevron extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Chevron(Context context) {
            super(context);
            paint.setColor(Ui.WHITE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.px(5));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            setFocusable(false);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float width = getWidth();
            float height = getHeight();
            path.reset();
            path.moveTo(width * 0.25f, height * 0.15f);
            path.lineTo(width * 0.75f, height * 0.5f);
            path.lineTo(width * 0.25f, height * 0.85f);
            canvas.drawPath(path, paint);
        }
    }
}
