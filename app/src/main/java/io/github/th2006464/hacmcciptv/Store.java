package io.github.th2006464.hacmcciptv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** 订阅的加载与本地缓存：在线更新成功后在本地保存最近一份有效列表，失败时回退到缓存。 */
final class Store {
    interface Callback {
        void done(Playlist playlist, boolean cached, String message);
    }

    private static final int LIMIT = 4 * 1024 * 1024;

    static volatile Playlist loaded = Playlist.EMPTY;
    static volatile boolean cached;
    static volatile String message = "";
    static volatile boolean running;

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Thread worker;
    private static Callback waiting;
    private static Context application;
    private static String address = "";

    private Store() {}

    /** 同一时刻只跑一个请求；加载中再次调用会改为通知最后一次传入的回调。 */
    static void load(Context context, String url, Callback callback) {
        synchronized (Store.class) {
            application = context.getApplicationContext();
            address = url;
            waiting = callback;
            running = true;
            if (worker != null && worker.isAlive()) return;
            worker = new Thread(Store::fetch, "iptv-subscription");
            worker.start();
        }
    }

    /** 丢弃内存里的列表并删除缓存文件，下次启动重新下载。 */
    static void clear(Context context) {
        synchronized (Store.class) {
            loaded = Playlist.EMPTY;
            cached = false;
            message = "";
        }
        context.getApplicationContext().deleteFile(Playlist.CACHE);
    }

    private static void fetch() {
        Playlist result = Playlist.EMPTY;
        boolean fromCache = false;
        String text;
        Context context;
        String url;
        synchronized (Store.class) {
            context = application;
            url = address;
        }
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
            byte[] data;
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int size; (size = input.read(buffer)) != -1;) {
                    if (output.size() + size > LIMIT) throw new IOException("Subscription too large");
                    output.write(buffer, 0, size);
                }
                data = output.toByteArray();
            }
            result = Playlist.read(new InputStreamReader(new ByteArrayInputStream(data), StandardCharsets.UTF_8));
            if (result.channels.isEmpty()) throw new IOException("Empty subscription");
            try (OutputStream output = context.openFileOutput(Playlist.CACHE, Context.MODE_PRIVATE)) {
                output.write(data);
            } catch (IOException ignored) {
                // Keep the updated channels usable even if local storage is unavailable.
            }
            text = "已加载频道 · " + result.channels.size() + " 台";
        } catch (IOException | RuntimeException error) {
            try (Reader input = new InputStreamReader(context.openFileInput(Playlist.CACHE), StandardCharsets.UTF_8)) {
                result = Playlist.read(input);
            } catch (IOException | RuntimeException ignored) {
                // First launch has no cached playlist.
            }
            fromCache = !result.channels.isEmpty();
            text = fromCache ? "缓存频道 · " + result.channels.size() + " 台" : "频道订阅加载失败 · 请检查网络后刷新订阅";
        } finally {
            if (connection != null) connection.disconnect();
        }
        final Playlist playlist = result;
        final boolean offline = fromCache;
        final String message = text;
        Callback callback;
        synchronized (Store.class) {
            loaded = playlist;
            cached = offline;
            Store.message = message;
            running = false;
            callback = waiting;
            waiting = null;
        }
        handler.post(() -> {
            if (callback != null) callback.done(playlist, offline, message);
        });
    }
}
