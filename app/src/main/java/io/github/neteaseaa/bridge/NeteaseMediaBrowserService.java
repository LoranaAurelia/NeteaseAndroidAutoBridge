package io.github.neteaseaa.bridge;

import android.content.Intent;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.media.MediaBrowserService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The standards-based media service Android Auto binds to. */
public final class NeteaseMediaBrowserService extends MediaBrowserService {
    private static final String ROOT_ID = "netease-aa-root";
    private static final String LYRIC_LINE_PREFIX = "netease-aa-lyric:";
    private static final int MAX_VISIBLE_LYRIC_LINES = 9;
    private MediaSession session;
    private final Handler lyricHandler = new Handler(Looper.getMainLooper());
    private List<LyricParser.Line> lyricLines = Collections.emptyList();
    private String parsedLyric = "";
    private String parsedTranslation = "";
    private int lastLyricIndex = -2;
    private final Runnable lyricTicker = new Runnable() {
        @Override public void run() {
            refreshLyricCache();
            int current = LyricParser.currentIndex(lyricLines, BridgeState.estimatedPosition());
            if (current != lastLyricIndex) {
                lastLyricIndex = current;
                notifyChildrenChanged(ROOT_ID);
            }
            lyricHandler.postDelayed(this, 500L);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        BridgeState.restore(this);
        BridgeState.service = this;
        session = new MediaSession(this, "NeteaseAndroidAutoBridge");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { sendCommand(Protocol.COMMAND_PLAY); }
            @Override public void onPause() { sendCommand(Protocol.COMMAND_PAUSE); }
            @Override public void onSkipToNext() { sendCommand(Protocol.COMMAND_NEXT); }
            @Override public void onSkipToPrevious() { sendCommand(Protocol.COMMAND_PREVIOUS); }
            @Override public void onSeekTo(long pos) { sendSeekCommand(pos); }
            @Override public void onCustomAction(String action, Bundle extras) {
                sendCustomAction(action);
            }
            @Override public void onPlayFromMediaId(String mediaId, Bundle extras) {
                if (mediaId == null || !mediaId.startsWith(LYRIC_LINE_PREFIX)) return;
                try {
                    sendSeekCommand(Long.parseLong(mediaId.substring(LYRIC_LINE_PREFIX.length())));
                } catch (NumberFormatException ignored) { }
            }
        });
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setActive(true);
        setSessionToken(session.getSessionToken());
        publishState();
        lyricHandler.post(lyricTicker);
    }

    @Override
    public BrowserRoot onGetRoot(String clientPackageName, int clientUid, Bundle rootHints) {
        Bundle extras = new Bundle();
        // Android Auto content-style value 1 is a text-prioritised list.
        extras.putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1);
        extras.putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1);
        return new BrowserRoot(ROOT_ID, extras);
    }

    @Override
    public void onLoadChildren(String parentId, Result<List<MediaBrowser.MediaItem>> result) {
        List<MediaBrowser.MediaItem> items = new ArrayList<>();
        if (ROOT_ID.equals(parentId)) {
            refreshLyricCache();
            if (lyricLines.isEmpty()) {
                MediaDescription description = new MediaDescription.Builder()
                        .setMediaId("netease-aa-lyrics-loading")
                        .setTitle("歌词正在载入…")
                        .setSubtitle(BridgeState.title + " · " + BridgeState.artist)
                        .build();
                items.add(new MediaBrowser.MediaItem(
                        description, MediaBrowser.MediaItem.FLAG_PLAYABLE));
            } else {
                int current = Math.max(0, LyricParser.currentIndex(
                        lyricLines, BridgeState.estimatedPosition()));
                int start = Math.max(0, current - 1);
                int end = Math.min(lyricLines.size(), start + MAX_VISIBLE_LYRIC_LINES);
                for (int i = start; i < end; i++) {
                    LyricParser.Line line = lyricLines.get(i);
                    String subtitle = line.translation.isEmpty()
                            ? LyricParser.formatTime(line.startMs) : line.translation;
                    MediaDescription description = new MediaDescription.Builder()
                            .setMediaId(LYRIC_LINE_PREFIX + line.startMs)
                            .setTitle((i == current ? "▶  " : "     ") + line.text)
                            .setSubtitle(subtitle)
                            .build();
                    items.add(new MediaBrowser.MediaItem(
                            description, MediaBrowser.MediaItem.FLAG_PLAYABLE));
                }
            }
        }
        result.sendResult(items);
    }

    void publishState() {
        if (session == null) return;
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, BridgeState.mediaId)
                .putString(MediaMetadata.METADATA_KEY_TITLE, BridgeState.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, BridgeState.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, BridgeState.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, BridgeState.duration)
                .build();
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID;
        PlaybackState.Builder state = new PlaybackState.Builder()
                .setActions(actions)
                .setState(BridgeState.playbackState, BridgeState.position, BridgeState.speed,
                        BridgeState.positionUpdateElapsed);
        if (BridgeState.canStar) {
            state.addCustomAction(new PlaybackState.CustomAction.Builder(Protocol.STAR,
                    BridgeState.heart ? "取消红心" : "红心",
                    BridgeState.heart ? R.drawable.ic_heart : R.drawable.ic_heart_outline).build());
        }
        session.setMetadata(metadata);
        session.setPlaybackState(state.build());
        notifyChildrenChanged(ROOT_ID);
    }

    private void sendCommand(String command) {
        Intent commandIntent = new Intent(Protocol.ACTION_COMMAND)
                .setPackage(Protocol.NETEASE_PACKAGE)
                .putExtra(Protocol.EXTRA_COMMAND, command);
        sendBroadcast(commandIntent);
    }

    private void sendSeekCommand(long position) {
        Intent commandIntent = new Intent(Protocol.ACTION_COMMAND)
                .setPackage(Protocol.NETEASE_PACKAGE)
                .putExtra(Protocol.EXTRA_COMMAND, Protocol.COMMAND_SEEK)
                .putExtra(Protocol.EXTRA_SEEK_POSITION, Math.max(0L, position));
        sendBroadcast(commandIntent);
    }

    private void sendCustomAction(String action) {
        if (!Protocol.STAR.equals(action) || !BridgeState.canStar) return;
        Intent commandIntent = new Intent(Protocol.ACTION_COMMAND)
                .setPackage(Protocol.NETEASE_PACKAGE)
                .putExtra(Protocol.EXTRA_COMMAND, Protocol.COMMAND_CUSTOM)
                .putExtra(Protocol.EXTRA_CUSTOM_ACTION, action)
                .putExtra(Protocol.EXTRA_MEDIA_ID, BridgeState.mediaId);
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            sendBroadcast(commandIntent, null, android.app.BroadcastOptions.makeBasic()
                    .setShareIdentityEnabled(true).toBundle());
        } else sendBroadcast(commandIntent);
    }

    private void refreshLyricCache() {
        String currentLyric = BridgeState.lyric == null ? "" : BridgeState.lyric;
        String currentTranslation = BridgeState.translationLyric == null
                ? "" : BridgeState.translationLyric;
        if (currentLyric.equals(parsedLyric) && currentTranslation.equals(parsedTranslation)) return;
        parsedLyric = currentLyric;
        parsedTranslation = currentTranslation;
        lyricLines = LyricParser.parse(currentLyric, currentTranslation);
        lastLyricIndex = -2;
    }

    @Override
    public void onDestroy() {
        BridgeState.service = null;
        lyricHandler.removeCallbacks(lyricTicker);
        if (session != null) {
            session.release();
            session = null;
        }
        super.onDestroy();
    }
}
