package io.github.neteaseaa.bridge;

import android.content.Context;
import android.content.Intent;
import de.robv.android.xposed.XposedBridge;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;

/**
 * Small Java adaptation of Andrea-lyz/LyricProvider's Apache-2.0 YrcDownloader.
 * It is used only when the upstream provider fails to emit lyricReady.
 */
final class NeteaseLyricDownloader {
    private static final String ENDPOINT =
            "https://interface.music.163.com/eapi/song/lyric/v1";
    private static final String API_PATH = "/api/song/lyric/v1";
    private static final byte[] EAPI_KEY =
            "e82ckenh8dichen8".getBytes(StandardCharsets.UTF_8);
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "NeteaseAA-Lyric");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private static final android.util.LruCache<String, Payload> CACHE = new android.util.LruCache<>(12);
    private static volatile String current = "";
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();

    private static final Pattern YRC_LINE = Pattern.compile("^\\[(\\d+),(\\d+)\\](.*)$");
    private static final Pattern YRC_WORD = Pattern.compile("\\((\\d+),(\\d+),-?\\d+\\)");

    private NeteaseLyricDownloader() {}

    static synchronized void request(Context context, String id, String title, String artist, long duration) {
        if (id == null || id.isEmpty() || id.equals(current)) return;
        current = id;
        Payload cached = CACHE.get(id);
        if (cached != null) { emit(context, id, cached); return; }
        if (!IN_FLIGHT.add(id)) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> EXECUTOR.execute(() -> {
            try {
                if (!id.equals(current) || CACHE.get(id) != null) return;
                Payload payload = fetch(id);
                synchronized (NeteaseLyricDownloader.class) {
                    if (CACHE.get(id) != null) return;
                    CACHE.put(id, payload);
                    emit(context, id, payload);
                }
            } catch (Throwable e) {
                XposedBridge.log("NeteaseAA: lyric fallback " + e.getClass().getSimpleName());
                synchronized (NeteaseLyricDownloader.class) {
                    if (id.equals(current) && CACHE.get(id) == null) emit(context,id,new Payload("","",""));
                }
            } finally { IN_FLIGHT.remove(id); }
        }), 1300);
    }

    static synchronized void nativeLyrics(Context context, String id, String lrc, String translation) {
        if (lrc == null || lrc.isEmpty()) return;
        Payload previous = CACHE.get(id);
        if (previous != null && (translation == null || translation.isEmpty())) translation = previous.translation;
        Payload next = new Payload(lrc, lrc, translation);
        CACHE.put(id, next);
        emit(context, id, next);
    }

    static synchronized void sendCachedToGearhead(Context context) {
        Payload cached = CACHE.get(current);
        if (cached != null) emit(context, current, cached);
    }

    private static void emit(Context context, String id, Payload data) {
        if (!id.equals(current)) return;
        Intent lyric = new Intent(Protocol.ACTION_LYRIC_STATUS).setPackage(Protocol.BRIDGE_PACKAGE)
                .putExtra("eventType", "lyricReady").putExtra("mediaId", id)
                .putExtra("lyric", data.plain).putExtra("translationLyric", data.translation);
        context.sendBroadcast(lyric);
        NeteaseHook.sendSnapshot(context, new Intent(lyric).setAction(Protocol.ACTION_GEARHEAD_SNAPSHOT)
                .setPackage(Protocol.GEARHEAD_PACKAGE));
    }

    private static Payload fetch(String mediaId) throws Exception {
        String json = "{\"id\":\"" + escapeJson(mediaId)
                + "\",\"cp\":false,\"lv\":0,\"tv\":0,\"rv\":0,"
                + "\"yv\":0,\"ytv\":0,\"yrv\":0}";
        String digest = md5("nobody" + API_PATH + "use" + json + "md5forencrypt");
        String clear = API_PATH + "-36cd479b6b5-" + json
                + "-36cd479b6b5-" + digest;
        String encrypted = aesHex(clear).toUpperCase(Locale.US);
        byte[] body = ("params=" + URLEncoder.encode(encrypted, "UTF-8"))
                .getBytes(StandardCharsets.UTF_8);

        HttpURLConnection connection = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(10000);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        connection.setRequestProperty("Accept-Encoding", "identity");
        connection.setRequestProperty("User-Agent", "NeteaseMusic/9.5.70 Android");
        connection.setFixedLengthStreamingMode(body.length);
        try (OutputStream output = connection.getOutputStream()) {
            output.write(body);
        }
        int status = connection.getResponseCode();
        InputStream stream = status >= 200 && status < 300
                ? connection.getInputStream() : connection.getErrorStream();
        String response = readAll(stream);
        connection.disconnect();
        if (status < 200 || status >= 300) {
            throw new IllegalStateException("HTTP " + status);
        }
        JSONObject root = new JSONObject(response);
        if (root.optInt("code", 0) != 200) {
            throw new IllegalStateException("API code " + root.optInt("code", 0));
        }
        String lrc = lyric(root, "lrc");
        String translated = lyric(root, "ytlrc");
        if (translated.isEmpty()) translated = lyric(root, "tlyric");
        String yrc = lyric(root, "yrc");
        String enhanced = yrcToEnhancedLrc(yrc);
        if (lrc.isEmpty()) lrc = enhanced;
        if (enhanced.isEmpty()) enhanced = lrc;
        return new Payload(lrc, enhanced, translated);
    }

    private static String lyric(JSONObject root, String key) {
        JSONObject value = root.optJSONObject(key);
        return value == null ? "" : value.optString("lyric", "");
    }

    private static String yrcToEnhancedLrc(String yrc) {
        if (yrc == null || yrc.isEmpty()) return "";
        StringBuilder output = new StringBuilder();
        for (String sourceLine : yrc.split("\\r?\\n")) {
            Matcher line = YRC_LINE.matcher(sourceLine);
            if (!line.matches()) continue;
            long lineStart = Long.parseLong(line.group(1));
            long lineDuration = Long.parseLong(line.group(2));
            String words = line.group(3);
            output.append('[').append(formatTime(lineStart)).append(']');
            Matcher token = YRC_WORD.matcher(words);
            int previousEnd = -1;
            long lastStart = lineStart;
            while (token.find()) {
                if (previousEnd >= 0 && token.start() > previousEnd) {
                    output.append(words, previousEnd, token.start());
                }
                long wordStart = Long.parseLong(token.group(1));
                output.append('<').append(formatTime(wordStart)).append('>');
                previousEnd = token.end();
                lastStart = wordStart;
            }
            if (previousEnd >= 0 && previousEnd < words.length()) {
                output.append(words.substring(previousEnd));
            } else if (previousEnd < 0) {
                output.append(words);
            }
            long end = Math.max(lineStart + lineDuration, lastStart + 120L);
            output.append('<').append(formatTime(end)).append('>').append('\n');
        }
        return output.toString();
    }

    private static String formatTime(long millis) {
        long safe = Math.max(0L, millis);
        return String.format(Locale.US, "%02d:%02d.%03d",
                safe / 60_000L, (safe / 1000L) % 60L, safe % 1000L);
    }

    private static String readAll(InputStream stream) throws Exception {
        if (stream == null) return "";
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line);
        }
        return result.toString();
    }

    private static String md5(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("MD5")
                .digest(value.getBytes(StandardCharsets.UTF_8));
        return hex(digest);
    }

    private static String aesHex(String value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(EAPI_KEY, "AES"));
        return hex(cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format(Locale.US, "%02x", value & 0xff));
        return result.toString();
    }

    private static String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static final class Payload {
        final String plain;
        final String raw;
        final String translation;

        Payload(String plain, String raw, String translation) {
            this.plain = plain == null ? "" : plain;
            this.raw = raw == null ? "" : raw;
            this.translation = translation == null ? "" : translation;
        }
    }
}
