package io.github.th2006464.hacmcciptv;

import java.io.*;
import java.util.*;
import java.util.regex.*;

/** M3U 订阅：按 group-title 分组，同一分组下同名频道的多条地址合并为线路，并按出现顺序分配台号。 */
final class Playlist {
    static final String DEFAULT_URL = "https://elykia093.github.io/HA-CMCC-IPTV/index.m3u";
    static final String CACHE = "playlist.m3u";
    static final String OTHER = "其他";
    static final Playlist EMPTY = new Playlist();

    private static final Pattern GROUP = Pattern.compile("group-title=\"([^\"]*)\"");
    private static final Pattern ATTRIBUTE = Pattern.compile("([\\w-]+)=\"([^\"]*)\"");

    static final class Channel {
        final String name;
        final String group;
        String tvgId = "";
        String tvgName = "";
        int number;
        final ArrayList<String> urls = new ArrayList<>();

        Channel(String name, String group) {
            this.name = name;
            this.group = group;
        }
    }

    final ArrayList<Channel> channels = new ArrayList<>();
    final ArrayList<String> groups = new ArrayList<>();
    String epgUrl = "";

    private Playlist() {}

    Channel byNumber(int number) {
        for (Playlist.Channel channel : channels) if (channel.number == number) return channel;
        return null;
    }

    int indexOf(String group, String name) {
        for (int index = 0; index < channels.size(); index++) {
            Playlist.Channel channel = channels.get(index);
            if (channel.group.equals(group) && channel.name.equals(name)) return index;
        }
        return -1;
    }

    static Playlist read(Reader input) throws IOException {
        Playlist playlist = new Playlist();
        Map<String, Playlist.Channel> merged = new LinkedHashMap<>();
        BufferedReader reader = new BufferedReader(input);
        String name = null;
        String group = OTHER;
        String tvgId = "";
        String tvgName = "";
        for (String row; (row = reader.readLine()) != null;) {
            String line = row.trim();
            if (line.startsWith("#EXTM3U")) {
                Matcher header = ATTRIBUTE.matcher(line);
                while (header.find()) {
                    String value = header.group(2).split(",")[0].trim();
                    if ((header.group(1).equals("url-tvg") || header.group(1).equals("x-tvg-url")) && !value.isEmpty()) {
                        playlist.epgUrl = value;
                        break;
                    }
                }
                name = null;
            } else if (line.startsWith("#EXTINF:")) {
                boolean quoted = false;
                int comma = 0;
                for (; comma < line.length(); comma++) {
                    char character = line.charAt(comma);
                    if (character == '"') quoted = !quoted;
                    if (character == ',' && !quoted) break;
                }
                name = comma < line.length() ? line.substring(comma + 1).trim() : null;
                String attributes = line.substring(0, comma);
                Matcher matcher = GROUP.matcher(attributes);
                group = matcher.find() && !matcher.group(1).trim().isEmpty() ? matcher.group(1).trim() : OTHER;
                tvgId = "";
                tvgName = "";
                matcher = ATTRIBUTE.matcher(attributes);
                while (matcher.find()) {
                    if (matcher.group(1).equals("tvg-id")) tvgId = matcher.group(2).trim();
                    else if (matcher.group(1).equals("tvg-name")) tvgName = matcher.group(2).trim();
                }
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                if (name != null && !name.isEmpty() && (line.startsWith("http://") || line.startsWith("https://"))) {
                    String key = group + "\n" + name;
                    Playlist.Channel channel = merged.get(key);
                    if (channel == null) {
                        channel = new Playlist.Channel(name, group);
                        channel.tvgId = tvgId;
                        channel.tvgName = tvgName;
                        merged.put(key, channel);
                    }
                    if (!channel.urls.contains(line)) channel.urls.add(line);
                }
                name = null;
            }
        }
        int number = 1;
        for (Playlist.Channel channel : merged.values()) {
            channel.number = number++;
            if (!playlist.groups.contains(channel.group)) playlist.groups.add(channel.group);
            playlist.channels.add(channel);
        }
        return playlist;
    }
}
