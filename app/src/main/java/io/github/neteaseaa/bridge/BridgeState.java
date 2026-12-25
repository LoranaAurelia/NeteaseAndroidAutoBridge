package io.github.neteaseaa.bridge;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.session.PlaybackState;
import android.os.SystemClock;

/** Process-local cache; the service may be created after the first status broadcast. */
public final class BridgeState {
    private static final String PREFERENCES = "bridge_state";
    private static final String KEY_TITLE = "title";
    private static final String KEY_ARTIST = "artist";
    private static final String KEY_ALBUM = "album";
    private static final String KEY_MEDIA_ID = "media_id";
    private static final String KEY_DURATION = "duration";
    private static final String KEY_POSITION = "position";
    private static final String KEY_SPEED = "speed";
    private static final String KEY_PLAYBACK_STATE = "playback_state";
    private static final String KEY_LYRIC = "lyric";
    private static final String KEY_RAW_LYRIC = "raw_lyric";
    private static final String KEY_TRANSLATION_LYRIC = "translation_lyric";
    private BridgeState() {}

    public static volatile String title = "打开网易云音乐后开始播放";
    public static volatile String artist = "网易云 Android Auto 桥接";
    public static volatile String album = "";
    public static volatile String mediaId = "netease-aa-now-playing";
    public static volatile long duration = 0L;
    public static volatile long position = 0L;
    public static volatile float speed = 1f;
    public static volatile int playbackState = PlaybackState.STATE_NONE;
    public static volatile long positionUpdateElapsed = 0L;
    public static volatile String lyric = "";
    public static volatile String rawLyric = "";
    public static volatile String translationLyric = "";
    public static volatile NeteaseMediaBrowserService service;

    static boolean canStar, heart;

    static void update(Context context, Intent intent) {
        String incomingMediaId = intent.getStringExtra(Protocol.EXTRA_MEDIA_ID);
        if (incomingMediaId != null && !incomingMediaId.isEmpty()
                && !incomingMediaId.equals(mediaId)) {
            canStar = heart = false;
            lyric = "";
            rawLyric = "";
            translationLyric = "";
        }
        canStar = intent.getBooleanExtra(Protocol.EXTRA_CAN_STAR, canStar);
        heart = intent.getBooleanExtra(Protocol.EXTRA_HEART, heart);
        title = value(intent, Protocol.EXTRA_TITLE, title);
        artist = value(intent, Protocol.EXTRA_ARTIST, artist);
        album = value(intent, Protocol.EXTRA_ALBUM, album);
        mediaId = value(intent, Protocol.EXTRA_MEDIA_ID, mediaId);
        duration = intent.getLongExtra(Protocol.EXTRA_DURATION, duration);
        position = intent.getLongExtra(Protocol.EXTRA_POSITION, position);
        speed = intent.getFloatExtra(Protocol.EXTRA_SPEED, speed);
        playbackState = intent.getIntExtra(Protocol.EXTRA_STATE, playbackState);
        positionUpdateElapsed = intent.getLongExtra(
                Protocol.EXTRA_UPDATE_TIME, SystemClock.elapsedRealtime());
        persist(context);
        notifyChanged();
        sendGearheadSnapshot(context);
    }

    static void updateLyrics(Context context, Intent intent) {
        String eventType = intent.getStringExtra("eventType");
        String incomingMediaId = intent.getStringExtra("mediaId");
        if ("lyricReady".equals(eventType) && !mediaId.equals(incomingMediaId)) return;
        if ("trackChanged".equals(eventType)
                && incomingMediaId != null
                && !incomingMediaId.equals(mediaId)) {
            lyric = "";
            rawLyric = "";
            translationLyric = "";
        }
        if (incomingMediaId != null && !incomingMediaId.isEmpty()) mediaId = incomingMediaId;
        title = value(intent, "songName", title);
        artist = value(intent, "artist", artist);
        duration = intent.getLongExtra("duration", duration);
        if ("lyricReady".equals(eventType)) {
            lyric = value(intent, "lyric", lyric);
            rawLyric = value(intent, "rawLyric", rawLyric);
            translationLyric = value(intent, "translationLyric", translationLyric);
        } else if ("playbackState".equals(eventType)) {
            playbackState = intent.getIntExtra("playbackState", playbackState);
            position = intent.getLongExtra("playbackPosition", position);
            speed = intent.getFloatExtra("playbackSpeed", speed);
            positionUpdateElapsed = intent.getLongExtra(
                    "playbackLastPositionUpdateTime", SystemClock.elapsedRealtime());
        }
        persist(context);
        notifyChanged();
        sendGearheadSnapshot(context);
    }

    static void restore(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        title = preferences.getString(KEY_TITLE, title);
        artist = preferences.getString(KEY_ARTIST, artist);
        album = preferences.getString(KEY_ALBUM, album);
        mediaId = preferences.getString(KEY_MEDIA_ID, mediaId);
        duration = preferences.getLong(KEY_DURATION, duration);
        position = preferences.getLong(KEY_POSITION, position);
        speed = preferences.getFloat(KEY_SPEED, speed);
        playbackState = preferences.getInt(KEY_PLAYBACK_STATE, playbackState);
        lyric = preferences.getString(KEY_LYRIC, lyric);
        rawLyric = preferences.getString(KEY_RAW_LYRIC, rawLyric);
        translationLyric = preferences.getString(KEY_TRANSLATION_LYRIC, translationLyric);
        positionUpdateElapsed = SystemClock.elapsedRealtime();
    }

    private static void persist(Context context) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
                .putString(KEY_TITLE, title)
                .putString(KEY_ARTIST, artist)
                .putString(KEY_ALBUM, album)
                .putString(KEY_MEDIA_ID, mediaId)
                .putLong(KEY_DURATION, duration)
                .putLong(KEY_POSITION, position)
                .putFloat(KEY_SPEED, speed)
                .putInt(KEY_PLAYBACK_STATE, playbackState)
                .putString(KEY_LYRIC, lyric)
                .putString(KEY_RAW_LYRIC, rawLyric)
                .putString(KEY_TRANSLATION_LYRIC, translationLyric)
                .apply();
    }

    static void sendGearheadSnapshot(Context context) {
        Intent snapshot = new Intent(Protocol.ACTION_GEARHEAD_SNAPSHOT)
                .setPackage(Protocol.GEARHEAD_PACKAGE)
                .putExtra(Protocol.EXTRA_MEDIA_ID, mediaId)
                .putExtra(Protocol.EXTRA_TITLE, title)
                .putExtra(Protocol.EXTRA_ARTIST, artist)
                .putExtra(Protocol.EXTRA_ALBUM, album)
                .putExtra(Protocol.EXTRA_DURATION, duration)
                .putExtra(Protocol.EXTRA_POSITION, position)
                .putExtra(Protocol.EXTRA_SPEED, speed)
                .putExtra(Protocol.EXTRA_UPDATE_TIME, positionUpdateElapsed)
                .putExtra(Protocol.EXTRA_STATE, playbackState)
                .putExtra("lyric", lyric)
                .putExtra("rawLyric", rawLyric)
                .putExtra("translationLyric", translationLyric);
        context.sendBroadcast(snapshot);
    }

    static long estimatedPosition() {
        long base = Math.max(0L, position);
        if (playbackState != PlaybackState.STATE_PLAYING || speed <= 0f) return base;
        long updated = positionUpdateElapsed;
        if (updated <= 0L) return base;
        long elapsed = Math.max(0L, SystemClock.elapsedRealtime() - updated);
        long estimated = base + (long) (elapsed * speed);
        return duration > 0L ? Math.min(estimated, duration) : estimated;
    }

    private static String value(Intent intent, String key, String fallback) {
        String value = intent.getStringExtra(key);
        return value == null || value.isEmpty() ? fallback : value;
    }

    static void notifyChanged() {
        NeteaseMediaBrowserService current = service;
        if (current != null) current.publishState();
    }
}
