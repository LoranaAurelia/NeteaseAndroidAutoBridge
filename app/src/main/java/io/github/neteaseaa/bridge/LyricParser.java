package io.github.neteaseaa.bridge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small, dependency-free LRC parser for Android Auto browse rows. */
final class LyricParser {
    private static final Pattern TIME = Pattern.compile(
            "\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern WORD_TIME = Pattern.compile(
            "<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>");

    static final class Line {
        final long startMs;
        final String text;
        final String translation;

        Line(long startMs, String text, String translation) {
            this.startMs = startMs;
            this.text = text;
            this.translation = translation;
        }
    }

    private LyricParser() {}

    static List<Line> parse(String lrc, String translationLrc) {
        List<TimedText> main = parseTimedText(lrc);
        Map<Long, String> translations = new HashMap<>();
        for (TimedText item : parseTimedText(translationLrc)) {
            if (!item.text.isEmpty()) translations.put(item.startMs, item.text);
        }
        List<Line> result = new ArrayList<>();
        for (TimedText item : main) {
            if (item.text.isEmpty()) continue;
            result.add(new Line(item.startMs, item.text,
                    closestTranslation(translations, item.startMs)));
        }
        return result;
    }

    static boolean hasLyrics(List<Line> lines) {
        for(Line line:lines){
            String text=line.text.replaceAll("[\\s\\p{P}　♪♫]+","").toLowerCase(java.util.Locale.ROOT);
            if(!text.isEmpty() && !text.matches("纯音乐(请欣赏)?|暂无歌词|暂无滚动歌词|无歌词|instrumental|nolyrics"))return true;
        }
        return false;
    }

    static int currentIndex(List<Line> lines, long positionMs) {
        if (lines.isEmpty()) return -1;
        int current = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startMs > positionMs) break;
            current = i;
        }
        return current;
    }

    static String formatTime(long valueMs) {
        long totalSeconds = Math.max(0L, valueMs) / 1000L;
        return String.format(java.util.Locale.US, "%d:%02d",
                totalSeconds / 60L, totalSeconds % 60L);
    }

    private static List<TimedText> parseTimedText(String source) {
        if (source == null || source.trim().isEmpty()) return Collections.emptyList();
        List<TimedText> result = new ArrayList<>();
        for (String rawLine : source.split("\\r?\\n")) {
            Matcher matcher = TIME.matcher(rawLine);
            List<Long> times = new ArrayList<>();
            int contentStart = 0;
            while (matcher.find()) {
                long minutes = Long.parseLong(matcher.group(1));
                long seconds = Long.parseLong(matcher.group(2));
                String fractionText = matcher.group(3);
                long fraction = 0L;
                if (fractionText != null) {
                    long raw = Long.parseLong(fractionText);
                    fraction = fractionText.length() == 1 ? raw * 100L
                            : fractionText.length() == 2 ? raw * 10L : raw;
                }
                times.add(minutes * 60_000L + seconds * 1000L + fraction);
                contentStart = matcher.end();
            }
            if (times.isEmpty()) continue;
            String text = WORD_TIME.matcher(rawLine.substring(contentStart))
                    .replaceAll("").trim();
            for (Long time : times) result.add(new TimedText(time, text));
        }
        result.sort(Comparator.comparingLong(item -> item.startMs));
        return result;
    }

    private static String closestTranslation(Map<Long, String> translations, long startMs) {
        String exact = translations.get(startMs);
        if (exact != null) return exact;
        long bestDistance = 121L;
        String best = "";
        for (Map.Entry<Long, String> entry : translations.entrySet()) {
            long distance = Math.abs(entry.getKey() - startMs);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entry.getValue();
            }
        }
        return best;
    }

    private static final class TimedText {
        final long startMs;
        final String text;

        TimedText(long startMs, String text) {
            this.startMs = startMs;
            this.text = text;
        }
    }
}
