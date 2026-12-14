package io.github.th2006464.hacmcciptv;

import java.io.*;
import java.util.*;
import java.util.regex.*;

final class Playlist {
    private static final Pattern GROUP = Pattern.compile("group-title=\"([^\"]*)\"");

    static final class Channel {
        final String name;
        final String group;
        final List<String> urls = new ArrayList<>();

        Channel(String name, String group) {
            this.name = name;
            this.group = group;
        }
    }

    static List<Channel> read(Reader input) throws IOException {
        Map<String, Channel> channels = new LinkedHashMap<>();
        BufferedReader reader = new BufferedReader(input);
        String name = null;
        String group = "";
        for (String row; (row = reader.readLine()) != null;) {
            String line = row.trim();
            if (line.startsWith("#EXTINF:")) {
                boolean quoted = false;
                int comma = 0;
                for (; comma < line.length(); comma++) {
                    char character = line.charAt(comma);
                    if (character == '"') quoted = !quoted;
                    if (character == ',' && !quoted) break;
                }
                name = comma < line.length() ? line.substring(comma + 1).trim() : null;
                Matcher matcher = GROUP.matcher(line.substring(0, comma));
                group = matcher.find() ? matcher.group(1) : "其他";
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                if (name != null && !name.isEmpty() && (line.startsWith("http://") || line.startsWith("https://"))) {
                    String key = group + "\n" + name;
                    Channel channel = channels.get(key);
                    if (channel == null) {
                        channel = new Channel(name, group);
                        channels.put(key, channel);
                    }
                    if (!channel.urls.contains(line)) channel.urls.add(line);
                }
                name = null;
            }
        }
        return new ArrayList<>(channels.values());
    }
}
