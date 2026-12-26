package io.github.neteaseaa.bridge;

import android.app.Application;
import android.content.*;
import android.os.Build;
import android.view.View;
import de.robv.android.xposed.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class GearheadHook {
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean();
    private static final Set<LyricsOverlayView> views =
            Collections.newSetFromMap(new WeakHashMap<>());
    static Snapshot snapshot = new Snapshot();

    static void install(ClassLoader loader) {
        XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class,
                new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (!INITIALIZED.compareAndSet(false,true)) return;
                Context context = (Context)p.args[0];
                if (!Application.getProcessName().endsWith(":projection")) return;
                registerSnapshotReceiver(context);
                PanelLink.listen(context,true);
                SharedPreferences cache=context.getSharedPreferences("neteaseaa_auto_v1",0);
                String path=context.getApplicationInfo().sourceDir;
                String key=path+"@"+new java.io.File(path).lastModified();
                if(key.equals(cache.getString("apk",null))){
                    activate(context,loader,cache.getString("map",""));
                    return;
                }
                Thread worker=new Thread(()->{
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                    String encoded="";
                    try { encoded=String.join("|",AutoDex.resolve(path)); }
                    catch(Throwable e){PanelLink.log("NeteaseAA: AA scan "+e);}
                    cache.edit().putString("apk",key).putString("map",encoded).commit();
                    String result=encoded;
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(()->activate(context,loader,result));
                },"AA-Media-Dex");
                worker.start();
            }
        });
    }

    private static void activate(Context context,ClassLoader loader,String encoded){
        try {
            String[] map=encoded.split("[|]");
            if(map.length!=25)throw new IllegalStateException("no match");
            ComposeCards.install(loader,context,map);
            PanelLink.report(context,"ready");
        } catch(Throwable e){
            PanelLink.report(context,"failed");
            PanelLink.log("NeteaseAA: disabled "+e);
        }
    }
    static void style(int style){
        for(LyricsOverlayView v:new ArrayList<>(views)){
            v.style(style);
            v.refreshPage();
        }
    }
    static void refreshPages(){
        for(LyricsOverlayView v:new ArrayList<>(views))v.refreshPage();
    }
    static void attach(LyricsOverlayView view) {
        views.add(view);
        view.style(PanelLink.style);
        view.setSnapshot(snapshot);
        reconnect(view);
    }
    static void reconnect(LyricsOverlayView view){
        PanelLink.report(view.getContext(),"mounted");
        view.getContext().sendBroadcast(new Intent(Protocol.ACTION_GEARHEAD_REQUEST)
                .setPackage(Protocol.NETEASE_PACKAGE).addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
    }
    static void detach(LyricsOverlayView view) { views.remove(view); if(views.isEmpty())PanelLink.report(view.getContext(),"ready"); }

    static String describe(View view) {
        if (view == null) return "null";
        String name = "no-id";
        try {
            if (view.getId() != View.NO_ID) {
                name = view.getResources().getResourceEntryName(view.getId());
            }
        } catch (Throwable ignored) {
            name = "id-" + Integer.toHexString(view.getId());
        }
        return view.getClass().getName() + "#" + name;
    }

    private static void registerSnapshotReceiver(Context context) {
        IntentFilter filter = new IntentFilter(Protocol.ACTION_GEARHEAD_SNAPSHOT);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ignored, Intent intent) {
                if (Build.VERSION.SDK_INT >= 34 && !Protocol.NETEASE_PACKAGE.equals(getSentFromPackage())) return;
                try {
                    snapshot = Snapshot.merge(snapshot, intent);
                    for (LyricsOverlayView v : new ArrayList<>(views)) v.setSnapshot(snapshot);
                } catch (RuntimeException ignoredError) { }
            }
        };
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        else context.registerReceiver(receiver, filter);
    }

    static final class Snapshot {
        String mediaId = "";
        String title = "";
        String artist = "";
        String lyric = "";
        String rawLyric = "";
        String translationLyric = "";
        long position;
        long positionUpdateElapsed;
        long duration;
        float speed = 1f;
        int playbackState;

        static Snapshot merge(Snapshot previous, Intent intent) {
            Snapshot value = new Snapshot();
            value.mediaId = firstString(intent, previous.mediaId,
                    Protocol.EXTRA_MEDIA_ID, "mediaId");
            if ("lyricReady".equals(intent.getStringExtra("eventType"))
                    && !previous.mediaId.equals(value.mediaId)) return previous;
            boolean trackChanged = !value.mediaId.isEmpty()
                    && !previous.mediaId.isEmpty()
                    && !value.mediaId.equals(previous.mediaId);
            value.title = firstString(intent, previous.title,
                    Protocol.EXTRA_TITLE, "songName");
            value.artist = firstString(intent, previous.artist, Protocol.EXTRA_ARTIST, "artist");
            String previousLyric = trackChanged ? "" : previous.lyric;
            String previousRawLyric = trackChanged ? "" : previous.rawLyric;
            String previousTranslation = trackChanged ? "" : previous.translationLyric;
            value.lyric = firstString(intent, previousLyric, "lyric");
            value.rawLyric = firstString(intent, previousRawLyric, "rawLyric");
            value.translationLyric = firstString(
                    intent, previousTranslation, "translationLyric");
            value.position = firstLong(intent, trackChanged ? 0 : previous.position,
                    Protocol.EXTRA_POSITION, "playbackPosition");
            value.positionUpdateElapsed = intent.getLongExtra(
                    Protocol.EXTRA_UPDATE_TIME,
                    intent.getLongExtra("playbackLastPositionUpdateTime",
                            previous.positionUpdateElapsed > 0L
                                    ? previous.positionUpdateElapsed
                                    : android.os.SystemClock.elapsedRealtime()));
            value.duration = firstLong(intent, previous.duration,
                    Protocol.EXTRA_DURATION, "duration");
            value.speed = firstFloat(intent, previous.speed,
                    Protocol.EXTRA_SPEED, "playbackSpeed");
            value.playbackState = firstInt(intent, previous.playbackState,
                    Protocol.EXTRA_STATE, "playbackState");
            return value;
        }

        long estimatedPosition() {
            if (playbackState != android.media.session.PlaybackState.STATE_PLAYING) return position;
            long elapsed = Math.max(0L,
                    android.os.SystemClock.elapsedRealtime() - positionUpdateElapsed);
            long result = position + (long) (elapsed * Math.max(0f, speed));
            return duration > 0L ? Math.min(result, duration) : result;
        }

        private static String firstString(Intent intent, String fallback, String... keys) {
            for (String key : keys) {
                if (!intent.hasExtra(key)) continue;
                String result = intent.getStringExtra(key);
                if (result != null) return result;
            }
            return fallback;
        }

        private static long firstLong(Intent intent, long fallback, String... keys) {
            for (String key : keys) {
                if (intent.hasExtra(key)) return intent.getLongExtra(key, fallback);
            }
            return fallback;
        }

        private static float firstFloat(Intent intent, float fallback, String... keys) {
            for (String key : keys) {
                if (intent.hasExtra(key)) return intent.getFloatExtra(key, fallback);
            }
            return fallback;
        }

        private static int firstInt(Intent intent, int fallback, String... keys) {
            for (String key : keys) {
                if (intent.hasExtra(key)) return intent.getIntExtra(key, fallback);
            }
            return fallback;
        }
    }
}
