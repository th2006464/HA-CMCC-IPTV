package io.github.th2006464.hacmcciptv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.GZIPInputStream;

/**
 * XMLTV 节目单：地址来自订阅 #EXTM3U 的 url-tvg，可在设置里覆盖。
 * 只保留本订阅频道、且最近 6 小时内没有结束的节目；解析结果缓存在 epg.bin，6 小时内不重复下载。
 */
final class Epg {
    static final class Programme {
        final long start;
        final long stop;
        final String title;
        final String desc;

        Programme(long start, long stop, String title, String desc) {
            this.start = start;
            this.stop = stop;
            this.title = title;
            this.desc = desc;
        }
    }

    interface Listener {
        void updated(boolean ok);
    }

    private static final class Snapshot {
        final String url;
        final long time;
        final Map<String, List<Programme>> table;

        Snapshot(String url, long time, Map<String, List<Programme>> table) {
            this.url = url;
            this.time = time;
            this.table = table;
        }
    }

    /** 超过上限就停止读取，已经解析到的部分照样可用。 */
    private static final class Bounded extends FilterInputStream {
        private final int limit;
        private int count;

        Bounded(InputStream input, int limit) {
            super(input);
            this.limit = limit;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value >= 0) count++;
            check();
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int size = super.read(buffer, offset, length);
            if (size > 0) count += size;
            check();
            return size;
        }

        private void check() throws IOException {
            if (count > limit) throw new IOException("EPG too large");
        }
    }

    private static final String CACHE = "epg.bin";
    private static final String TAG = "HA-EPG";
    private static final int MAGIC = 0x48414551;
    private static final int LIMIT = 160 * 1024 * 1024;
    private static final long FRESH = 6 * 60 * 60 * 1000L;
    private static final long RETRY = 10 * 60 * 1000L;
    private static final long KEEP = 6 * 60 * 60 * 1000L;
    private static final long DEADLINE = 45 * 1000L;

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile Map<String, List<Programme>> table = Collections.emptyMap();
    private volatile String address = "";
    private volatile long loadedAt;
    private volatile boolean loading;
    private volatile Listener listener;
    private int session;

    Epg(Context context) {
        this.context = context.getApplicationContext();
    }

    boolean loading() {
        return loading;
    }

    Programme now(Playlist.Channel channel) {
        long time = System.currentTimeMillis();
        for (Programme programme : lookup(channel)) {
            if (time >= programme.start && time < programme.stop) return programme;
        }
        return null;
    }

    Programme next(Playlist.Channel channel) {
        long time = System.currentTimeMillis();
        for (Programme programme : lookup(channel)) {
            if (programme.start > time) return programme;
        }
        return null;
    }

    /** 今天的节目单，供频道列表右侧一列使用。 */
    List<Programme> day(Playlist.Channel channel) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        long day = calendar.getTimeInMillis();
        ArrayList<Programme> result = new ArrayList<>();
        for (Programme programme : lookup(channel)) {
            if (programme.stop > day && programme.start < day + 24 * 60 * 60 * 1000L) result.add(programme);
        }
        return result;
    }

    static String clock(long time) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(time));
    }

    /** 需要时在后台加载节目单，完成后回到主线程通知 listener。 */
    void ensure(String url, Playlist playlist, Listener callback, boolean force) {
        if (callback != null) listener = callback;
        if (url.isEmpty()) return;
        long age = System.currentTimeMillis() - loadedAt;
        if (address.equals(url) && !force && age < (table.isEmpty() ? RETRY : FRESH)) return;
        if (loading) return;
        loading = true;
        final int id = ++session;
        new Thread(() -> run(id, url, playlist, force), "iptv-epg").start();
    }

    void forget() {
        session++;
        loading = false;
        table = Collections.emptyMap();
        address = "";
        loadedAt = 0;
        context.deleteFile(CACHE);
    }

    private List<Programme> lookup(Playlist.Channel channel) {
        Map<String, List<Programme>> snapshot = table;
        String[] keys = {channel.tvgId, channel.tvgName, channel.name};
        for (String key : keys) {
            List<Programme> list = snapshot.get(norm(key));
            if (list != null && !list.isEmpty()) return list;
        }
        return Collections.emptyList();
    }

    private void adopt(String url, long time, Map<String, List<Programme>> result) {
        address = url;
        loadedAt = time;
        table = result;
    }

    private void run(int id, String url, Playlist playlist, boolean force) {
        Snapshot cached = address.equals(url) ? null : readCache(url);
        if (cached != null) handler.post(() -> {
            if (id != session) return;
            adopt(cached.url, cached.time, cached.table);
            Listener notify = listener;
            if (notify != null) notify.updated(true);
        });
        boolean fresh = cached != null && !force && System.currentTimeMillis() - cached.time < FRESH;
        if (fresh) {
            handler.post(() -> { if (id == session) loading = false; });
            return;
        }
        Map<String, List<Programme>> result = download(url, playlist);
        handler.post(() -> {
            if (id != session) return;
            loading = false;
            if (result != null) adopt(url, System.currentTimeMillis(), result);
            else if (!address.equals(url)) {
                address = url;
                loadedAt = System.currentTimeMillis();
            }
            Listener notify = listener;
            if (notify != null) notify.updated(result != null);
        });
    }

    private Map<String, List<Programme>> download(String url, Playlist playlist) {
        Map<String, List<Programme>> result = new HashMap<>();
        HttpURLConnection connection = null;
        long begun = System.currentTimeMillis();
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) HA-CMCC-IPTV");
            if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
            InputStream stream = connection.getInputStream();
            PushbackInputStream peek = new PushbackInputStream(stream, 2);
            int first = peek.read();
            int second = peek.read();
            if (first == 0x1f && second == 0x8b) {
                stream = new GZIPInputStream(peek);
            } else {
                // 压回去的字节在 peek 里，后面必须读 peek，否则文件开头的 <? 就丢了。
                if (second >= 0) peek.unread(second);
                if (first >= 0) peek.unread(first);
                stream = peek;
            }
            Map<String, List<Programme>> parsed = parse(new Bounded(stream, LIMIT), playlist,
                    System.currentTimeMillis() + DEADLINE, result);
            if (parsed.isEmpty()) {
                Log.w(TAG, "节目单里没有这个订阅的节目");
                return null;
            }
            Log.i(TAG, "节目单 " + parsed.size() + " 个频道，用时 " + (System.currentTimeMillis() - begun) + " 毫秒");
            writeCache(url, parsed);
            return parsed;
        } catch (IOException | XmlPullParserException | RuntimeException error) {
            // 超出大小或时间时保留已经解析到的部分。
            Log.w(TAG, "节目单加载不完整", error);
            if (result.isEmpty()) return null;
            try {
                writeCache(url, result);
            } catch (IOException | RuntimeException ignored) {
                // 缓存写不进去不影响本次使用。
            }
            return result;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String norm(String text) {
        if (text == null) return "";
        StringBuilder key = new StringBuilder();
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (Character.isLetterOrDigit(character)) key.append(Character.toLowerCase(character));
        }
        return key.toString();
    }

    /** 先按 tvg-id、tvg-name 精确匹配，再按频道名。 */
    private static void addKey(ArrayList<String> keys, String key, ArrayList<String> wanted,
                               HashSet<String> wantedSet, HashSet<String> matched) {
        if (key.isEmpty() || keys.contains(key)) return;
        if (wantedSet.contains(key)) {
            keys.add(key);
            matched.add(key);
            return;
        }
        // 兜底：XMLTV 里的名称以订阅的 tvg-id 开头，例如 CCTV1综合 对应 CCTV1。
        for (String candidate : wanted) {
            if (candidate.length() < 3 || matched.contains(candidate)) continue;
            if (key.startsWith(candidate) && !Character.isDigit(key.charAt(candidate.length()))) keys.add(candidate);
        }
    }

    private static String innerText(XmlPullParser parser) throws XmlPullParserException, IOException {
        StringBuilder text = new StringBuilder();
        for (int depth = 1, event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (event == XmlPullParser.START_TAG) depth++;
            else if (event == XmlPullParser.END_TAG) {
                if (--depth == 0) break;
            } else if (event == XmlPullParser.TEXT) text.append(parser.getText());
        }
        return text.toString().trim();
    }

    private static long time(String value) {
        if (value == null || value.length() < 14) return 0;
        String zone = value.substring(14).trim();
        try {
            return new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
                    .parse(value.substring(0, 14) + " " + (zone.isEmpty() ? "+0800" : zone)).getTime();
        } catch (ParseException | NumberFormatException error) {
            return 0;
        }
    }

    private Map<String, List<Programme>> parse(InputStream stream, Playlist playlist, long deadline,
                                               Map<String, List<Programme>> target) throws XmlPullParserException, IOException {
        ArrayList<String> wanted = new ArrayList<>();
        HashSet<String> wantedSet = new HashSet<>();
        HashSet<String> matched = new HashSet<>();
        for (Playlist.Channel channel : playlist.channels) {
            for (String key : new String[]{channel.tvgId, channel.tvgName, channel.name}) {
                if (wantedSet.add(norm(key))) wanted.add(norm(key));
            }
        }
        HashMap<String, ArrayList<String>> kept = new HashMap<>();
        HashMap<String, List<Programme>> lists = new HashMap<>();
        long keepAfter = System.currentTimeMillis() - KEEP;
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        parser.setInput(stream, null);
        for (int event = parser.getEventType(), seen = 0; event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (++seen % 512 == 0 && System.currentTimeMillis() > deadline) throw new IOException("EPG timeout");
            if (event != XmlPullParser.START_TAG) continue;
            String tag = parser.getName();
            boolean channel = tag.equals("channel");
            if (!channel && !tag.equals("programme")) continue;
            String id = parser.getAttributeValue(null, channel ? "id" : "channel");
            ArrayList<String> keys = kept.get(id);
            if (channel) {
                ArrayList<String> names = new ArrayList<>();
                for (int inner = parser.next(); inner != XmlPullParser.END_DOCUMENT; inner = parser.next()) {
                    if (inner == XmlPullParser.END_TAG && parser.getName().equals("channel")) break;
                    if (inner == XmlPullParser.START_TAG && parser.getName().equals("display-name")) names.add(innerText(parser));
                }
                keys = new ArrayList<>();
                addKey(keys, norm(id), wanted, wantedSet, matched);
                for (String name : names) addKey(keys, norm(name), wanted, wantedSet, matched);
                if (!keys.isEmpty()) kept.put(id, keys);
                continue;
            }
            long stop = time(parser.getAttributeValue(null, "stop"));
            if (keys == null || stop < keepAfter) continue;
            long start = time(parser.getAttributeValue(null, "start"));
            String title = "";
            String desc = "";
            for (int inner = parser.next(); inner != XmlPullParser.END_DOCUMENT; inner = parser.next()) {
                if (inner == XmlPullParser.END_TAG && parser.getName().equals("programme")) break;
                if (inner != XmlPullParser.START_TAG) continue;
                if (parser.getName().equals("title")) title = innerText(parser);
                else if (parser.getName().equals("desc") && desc.isEmpty()) desc = innerText(parser);
            }
            List<Programme> list = lists.get(id);
            if (list == null) {
                list = new ArrayList<>();
                lists.put(id, list);
                for (String key : keys) {
                    // 精确匹配优先；兜底匹配到的键不覆盖已有的节目列表。
                    if (matched.contains(key) || !target.containsKey(key)) target.put(key, list);
                }
            }
            list.add(new Programme(start, stop, title, desc.length() > 2000 ? desc.substring(0, 2000) : desc));
        }
        Comparator<Programme> order = (first, second) -> Long.compare(first.start, second.start);
        for (List<Programme> list : lists.values()) {
            Collections.sort(list, order);
            // 有的节目单会把同一条节目连着写两遍，重复的不留，否则“下一节目”会和当前节目同名。
            for (int index = list.size() - 1; index > 0; index--) {
                Programme programme = list.get(index);
                Programme previous = list.get(index - 1);
                if (programme.start == previous.start && programme.stop == previous.stop && programme.title.equals(previous.title)) {
                    list.remove(index);
                }
            }
        }
        return target;
    }

    private void writeCache(String url, Map<String, List<Programme>> result) throws IOException {
        File file = context.getFileStreamPath(CACHE);
        File temp = new File(file.getPath() + ".tmp");
        ArrayList<List<Programme>> lists = new ArrayList<>(new LinkedHashSet<>(result.values()));
        HashMap<List<Programme>, Integer> index = new HashMap<>();
        for (int position = 0; position < lists.size(); position++) index.put(lists.get(position), position);
        try (DataOutputStream output = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))) {
            output.writeInt(MAGIC);
            output.writeUTF(url);
            output.writeLong(System.currentTimeMillis());
            output.writeInt(lists.size());
            for (List<Programme> list : lists) {
                output.writeInt(list.size());
                for (Programme programme : list) {
                    output.writeLong(programme.start);
                    output.writeLong(programme.stop);
                    output.writeUTF(programme.title);
                    output.writeUTF(programme.desc);
                }
            }
            output.writeInt(result.size());
            for (Map.Entry<String, List<Programme>> entry : result.entrySet()) {
                output.writeUTF(entry.getKey());
                output.writeInt(index.get(entry.getValue()));
            }
        }
        if (!temp.renameTo(file)) temp.delete();
    }

    private Snapshot readCache(String url) {
        File file = context.getFileStreamPath(CACHE);
        if (!file.isFile()) return null;
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (input.readInt() != MAGIC) throw new IOException("bad cache");
            String cached = input.readUTF();
            long time = input.readLong();
            int total = input.readInt();
            if (total < 0 || total > 20000) throw new IOException("bad cache");
            ArrayList<List<Programme>> lists = new ArrayList<>();
            for (int index = 0; index < total; index++) {
                int size = input.readInt();
                if (size < 0 || size > 200000) throw new IOException("bad cache");
                ArrayList<Programme> list = new ArrayList<>(size);
                for (int item = 0; item < size; item++) {
                    long start = input.readLong();
                    long stop = input.readLong();
                    list.add(new Programme(start, stop, input.readUTF(), input.readUTF()));
                }
                lists.add(list);
            }
            int keys = input.readInt();
            if (keys < 0 || keys > 20000) throw new IOException("bad cache");
            HashMap<String, List<Programme>> table = new HashMap<>();
            for (int index = 0; index < keys; index++) {
                String key = input.readUTF();
                int target = input.readInt();
                if (target < 0 || target >= lists.size()) throw new IOException("bad cache");
                table.put(key, lists.get(target));
            }
            if (!url.equals(cached) || table.isEmpty()) return null;
            return new Snapshot(cached, time, table);
        } catch (IOException | RuntimeException error) {
            file.delete();
            return null;
        }
    }
}
