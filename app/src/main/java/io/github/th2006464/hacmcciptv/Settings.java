package io.github.th2006464.hacmcciptv;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;

/** 设置项，键名沿用原 APK 的 SharedPreferences 命名（live.xml）。 */
final class Settings {
    private final SharedPreferences prefs;

    Settings(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("live", Context.MODE_PRIVATE);
    }

    String subscription() {
        String value = prefs.getString("subscription", Playlist.DEFAULT_URL).trim();
        return value.isEmpty() ? Playlist.DEFAULT_URL : value;
    }

    void subscription(String value) {
        prefs.edit().putString("subscription", value.trim()).apply();
    }

    /** 节目单地址，留空时使用订阅 #EXTM3U 里的 url-tvg。 */
    String epg() {
        return prefs.getString("epgApi", "").trim();
    }

    void epg(String value) {
        prefs.edit().putString("epgApi", value.trim()).apply();
    }

    /** 超时跳转的秒数：起播或缓冲卡住这么久就换台（原 APK 存毫秒 bufferTimeOut，5~30 秒，默认 10 秒，不能关闭）。 */
    int timeout() {
        int millis = prefs.getInt("bufferTimeOut", 10000);
        return millis >= 5000 && millis <= 30000 && millis % 5000 == 0 ? millis / 1000 : 10;
    }

    void timeout(int seconds) {
        prefs.edit().putInt("bufferTimeOut", seconds * 1000).apply();
    }

    /** 断流控制：0 关闭，1~9 依次是 30k、50k、70k 以下各 5、10、15 秒。 */
    int replay() {
        int index = prefs.getInt("i_ezreplay", 0);
        return index >= 0 && index <= 9 ? index : 0;
    }

    void replay(int index) {
        prefs.edit().putInt("i_ezreplay", index).apply();
    }

    /** 断流控制的网速阈值（KB/s），关闭时为 0。 */
    int replaySpeed() {
        return replay() == 0 ? 0 : 30 + (replay() - 1) / 3 * 20;
    }

    int replaySeconds() {
        return replay() == 0 ? 0 : ((replay() - 1) % 3 + 1) * 5;
    }

    boolean reverse() {
        return prefs.getBoolean("reverseUD", false);
    }

    void reverse(boolean value) {
        prefs.edit().putBoolean("reverseUD", value).apply();
    }

    boolean cross() {
        return prefs.getBoolean("crossClassify", false);
    }

    void cross(boolean value) {
        prefs.edit().putBoolean("crossClassify", value).apply();
    }

    /** 开机自启：机器开机后自动进入本应用（原 AutoStartReceiver）。 */
    boolean autoStart() {
        return prefs.getBoolean("autoStart", false);
    }

    void autoStart(boolean value) {
        prefs.edit().putBoolean("autoStart", value).apply();
    }

    /** 换台后底部节目条停留的毫秒数（原 APK 的 HideEpgBottomTime），默认 3 秒。 */
    long barTime() {
        long millis = prefs.getInt("HideEpgBottomTime", 3000);
        return millis < 1000 || millis > 60000 ? 3000 : millis;
    }

    void barTime(int seconds) {
        prefs.edit().putInt("HideEpgBottomTime", seconds * 1000).apply();
    }

    /** 请求头和用户代理，每行一个“名: 值”，留空用系统默认。 */
    String agent() {
        return prefs.getString("headAgent", "").trim();
    }

    void agent(String value) {
        prefs.edit().putString("headAgent", value.trim()).apply();
    }

    /** 右上角时钟常驻显示，默认开（原 APK 的 b_ezclock 默认 true）。 */
    boolean clock() {
        return prefs.getBoolean("b_ezclock", true);
    }

    void clock(boolean value) {
        prefs.edit().putBoolean("b_ezclock", value).apply();
    }

    /** 右下角显示网速，默认开（原 APK 的 showNet 默认 true）。 */
    boolean netSpeed() {
        return prefs.getBoolean("showNet", true);
    }

    void netSpeed(boolean value) {
        prefs.edit().putBoolean("showNet", value).apply();
    }

    /** 屏幕比例：0 全屏，1 原始，2 4:3，3 16:9。 */
    int screen() {
        return prefs.getInt("screenScale", 0);
    }

    void screen(int value) {
        prefs.edit().putInt("screenScale", value).apply();
    }

    private Set<String> favorites() {
        return prefs.getStringSet("favorites", Collections.<String>emptySet());
    }

    boolean favorite(Playlist.Channel channel) {
        return favorites().contains(channel.group + "\n" + channel.name);
    }

    void toggleFavorite(Playlist.Channel channel) {
        Set<String> set = new HashSet<>(favorites());
        if (!set.remove(channel.group + "\n" + channel.name)) set.add(channel.group + "\n" + channel.name);
        prefs.edit().putStringSet("favorites", set).apply();
    }

    boolean hidden(String group) {
        return prefs.getStringSet("hidden", Collections.<String>emptySet()).contains(group);
    }

    void toggleHidden(String group) {
        Set<String> set = new HashSet<>(prefs.getStringSet("hidden", Collections.<String>emptySet()));
        if (!set.remove(group)) set.add(group);
        prefs.edit().putStringSet("hidden", set).apply();
    }

    String lastGroup() {
        return prefs.getString("lastGroup", "");
    }

    String lastName() {
        return prefs.getString("lastName", "");
    }

    int lastRoute() {
        return prefs.getInt("lastRoute", 0);
    }

    void remember(Playlist.Channel channel, int route) {
        prefs.edit().putString("lastGroup", channel.group).putString("lastName", channel.name).putInt("lastRoute", route).apply();
    }
}
