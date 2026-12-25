package io.github.neteaseaa.bridge;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/** MediaSession bridge with cached, structurally matched NetEase callbacks. */
public final class NeteaseHook implements IXposedHookLoadPackage {
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static volatile MediaSession activeSession;
    private static volatile MediaMetadata lastMetadata;
    private static volatile PlaybackState lastPlaybackState;
    private static volatile NeteaseMetadata fallbackMetadata;

    @Override
    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if (Protocol.GEARHEAD_PACKAGE.equals(lpparam.packageName)) {
            GearheadHook.install(lpparam.classLoader);
            return;
        }
        if (!Protocol.NETEASE_PACKAGE.equals(lpparam.packageName)
                || !Protocol.NETEASE_PACKAGE.equals(lpparam.processName)) return;

        XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (!INITIALIZED.compareAndSet(false, true)) return;
                Context context = (Context) param.args[0];
                // MediaSession can publish while the hooks are being installed.
                // Capture the application context before any hook is registered.
                // At Application.attach time ContextImpl has not necessarily
                // been associated with its Application yet, so
                // getApplicationContext() can still return null on Android 16.
                // The attached base Context itself is safe for explicit sends.
                HookContextHolder.context = context;
                PanelLink.log("NeteaseAA: application context captured");
                installHooks(lpparam.classLoader);
                PanelLink.listen(context,false);
                discover(context,lpparam.classLoader);
                installLyricBridgeHook();

                registerCommandReceiver(context);
            }
        });
    }

    private static void installHooks(ClassLoader classLoader) {
        try {
            XposedBridge.hookAllConstructors(MediaSession.class, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    activeSession = (MediaSession) param.thisObject;
                }
            });
            XposedBridge.hookAllMethods(MediaSession.class, "setMetadata", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    activeSession = (MediaSession) param.thisObject;
                    lastMetadata = (MediaMetadata) param.args[0];
                    publish();
                }
            });
            XposedBridge.hookAllMethods(MediaSession.class, "setPlaybackState", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    activeSession = (MediaSession) param.thisObject;
                    lastPlaybackState = (PlaybackState) param.args[0];
                    publish();
                }
            });
        } catch (Throwable failure) {
            PanelLink.log("NeteaseAA: MediaSession hooks unavailable: " + failure);
        }
    }

    /**
     * Adapted from Andrea-lyz/LyricProvider's Apache-2.0 163-music adapter.
     * 网易云 9.x sometimes omits a useful MEDIA_ID from MediaSession metadata;
     * PlayService's stable BizMusicMeta callback supplies a private but richer
     * fallback without binding this module to an obfuscated model class.
     */
    private static void discover(Context context,ClassLoader loader) {
        android.content.pm.ApplicationInfo app=context.getApplicationInfo();
        String key=app.sourceDir+"@"+new java.io.File(app.sourceDir).lastModified();
        android.content.SharedPreferences cache=context.getSharedPreferences("neteaseaa_dex_v1",0);
        if(key.equals(cache.getString("apk",null))) {
            installResolved(loader,new String[]{cache.getString("service",""),cache.getString("lyrics","")});
            return;
        }
        Thread worker=new Thread(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try {
                java.util.List<String> paths=new java.util.ArrayList<>();
                paths.add(app.sourceDir);
                if(app.splitSourceDirs!=null)java.util.Collections.addAll(paths,app.splitSourceDirs);
                String[] result;
                try { result=CloudDex.resolve(paths.toArray(new String[0])); }
                catch(Exception ex) {
                    PanelLink.log("NeteaseAA: DEX parse failed "+ex);
                    result=new String[]{"",""};
                }
                boolean complete=installResolved(loader,result);
                boolean persisted=cache.edit().putString("apk",key).putString("service",result[0])
                        .putString("lyrics",result[1]).commit();
                if(complete && persisted) restartAfterScan(context);
            } catch(Throwable error){PanelLink.log("NeteaseAA: dex scan "+error);}
        },"CloudMusic-Dex");
        worker.start();
    }
    // A visible trampoline acknowledges the restart before the old process exits.
    // If background launches are blocked the existing session remains usable.
    private static void restartAfterScan(Context context) {
        if(Build.VERSION.SDK_INT<35) return;
        android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
        handler.post(()->{
            Intent intent=new Intent().setClassName(Protocol.BRIDGE_PACKAGE,
                    Protocol.BRIDGE_PACKAGE+".ReloadActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    .putExtra("restart",new android.os.ResultReceiver(handler){
                        @Override protected void onReceiveResult(int code,android.os.Bundle data){
                            if(code==1) android.os.Process.killProcess(android.os.Process.myPid());
                        }
                    });
            try {context.startActivity(intent,android.app.ActivityOptions.makeBasic()
                        .setShareIdentityEnabled(true).toBundle());}
            catch(RuntimeException e){PanelLink.log("NeteaseAA: reload deferred "+e);}
        });
    }

    private static final boolean[] hooked=new boolean[2];
    private static synchronized boolean installResolved(ClassLoader loader,String[] result){
        for(int i=0;i<2;i++){
            if(hooked[i] || result[i].isEmpty())continue;
            try{
                String[] parts=result[i].split("[|]");
                Method method=Class.forName(parts[0],false,loader).getDeclaredMethod(
                        parts[1],Class.forName(parts[2],false,loader));
                if(method.getReturnType()!=void.class) continue;
                if(i==0) installMetadata(method); else installNativeLyrics(method);
                hooked[i]=true;
            }catch(Throwable error){PanelLink.log("NeteaseAA: dex target "+error);}
        }
        PanelLink.report(HookContextHolder.context,hooked[0]&&hooked[1]?"ready":"failed");
        PanelLink.log("NeteaseAA: dex metadata="+hooked[0]+" lyrics="+hooked[1]);
        return hooked[0]&&hooked[1];
    }
    private static void installMetadata(Method method) {
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        NeteaseMetadata candidate = NeteaseMetadata.from(param.args[0]);
                        if (candidate == null) return;
                        fallbackMetadata = candidate;
                        PanelLink.log("Playback metadata changed");
                        publish();
                    }
                });
    }

    private static void installNativeLyrics(Method method) {
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    Object raw = p.args[0];
                    if (raw == null || p.hasThrowable()) return;
                    Long id = NeteaseMetadata.firstLong(p.thisObject, raw, "getMusicId");
                    if (id == null || id <= 0) return;
                    String lrc = (String) NeteaseMetadata.invoke(raw, "getLrc");
                    String translation = (String) NeteaseMetadata.invoke(raw, "getLrcTranslateLyric");
                    NeteaseLyricDownloader.nativeLyrics(HookContextHolder.context, id.toString(), lrc, translation);
                }
            });

    }

    private static void registerCommandReceiver(final Context context) {
        IntentFilter filter = new IntentFilter(Protocol.ACTION_COMMAND);
        filter.addAction(Protocol.ACTION_GEARHEAD_REQUEST);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ignored, Intent intent) {
                if (Protocol.ACTION_GEARHEAD_REQUEST.equals(intent.getAction())) {
                    publish();
                    NeteaseLyricDownloader.sendCachedToGearhead(context);
                    return;
                }
                String command = intent.getStringExtra(Protocol.EXTRA_COMMAND);
                long seekPosition = intent.getLongExtra(Protocol.EXTRA_SEEK_POSITION, -1L);
                String customAction = intent.getStringExtra(Protocol.EXTRA_CUSTOM_ACTION);
                if (Protocol.COMMAND_CUSTOM.equals(command)) {
                    if (Build.VERSION.SDK_INT >= 34 && !Protocol.BRIDGE_PACKAGE.equals(getSentFromPackage())) return;
                    String expected = intent.getStringExtra(Protocol.EXTRA_MEDIA_ID);
                    if (expected == null || !expected.equals(currentId())) return;
                }
                dispatch(command, seekPosition, customAction);
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
    }

    private static void dispatch(String command, long seekPosition, String customAction) {
        MediaSession current = activeSession;
        if (current == null || command == null) return;
        try {
            MediaController.TransportControls controls =
                    current.getController().getTransportControls();
            switch (command) {
                case Protocol.COMMAND_PLAY: controls.play(); break;
                case Protocol.COMMAND_PAUSE: controls.pause(); break;
                case Protocol.COMMAND_NEXT: controls.skipToNext(); break;
                case Protocol.COMMAND_PREVIOUS: controls.skipToPrevious(); break;
                case Protocol.COMMAND_SEEK:
                    if (seekPosition >= 0L) controls.seekTo(seekPosition);
                    break;
                case Protocol.COMMAND_CUSTOM:
                    if (!Protocol.STAR.equals(customAction) || !current.isActive()) return;
                    PlaybackState state = current.getController().getPlaybackState();
                    if (state == null) return;
                    for (PlaybackState.CustomAction a : state.getCustomActions()) {
                        if (Protocol.STAR.equals(a.getAction())) {
                            controls.sendCustomAction(a, a.getExtras());
                            return;
                        }
                    }
                    break;
                default: return;
            }
        } catch (Throwable failure) {
            PanelLink.log("NeteaseAA: command failed: " + failure);
        }
    }

    private static String currentId() {
        NeteaseMetadata track = fallbackMetadata;
        if (track != null) return Long.toString(track.id);
        MediaMetadata meta = lastMetadata;
        return meta == null ? null : meta.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
    }

    static void sendSnapshot(Context context, Intent intent) {
        if (Build.VERSION.SDK_INT >= 34) {
            context.sendBroadcast(intent, null, android.app.BroadcastOptions.makeBasic()
                    .setShareIdentityEnabled(true).toBundle());
        } else context.sendBroadcast(intent);
    }

    private static long nextReport;
    private static void publish() {
        Context context = HookContextHolder.context;
        if (context == null) {
            PanelLink.log("NeteaseAA: drop status; application context unavailable");
            return;
        }
        if(android.os.SystemClock.elapsedRealtime()>nextReport && hooked[0] && hooked[1]){
            nextReport=android.os.SystemClock.elapsedRealtime()+30000;
            PanelLink.report(context,"ready");
        }
        MediaMetadata metadata = lastMetadata;
        PlaybackState playback = lastPlaybackState;
        NeteaseMetadata fallback = fallbackMetadata;
        Intent status = new Intent(Protocol.ACTION_STATUS)
                .setPackage(Protocol.BRIDGE_PACKAGE);
        if (fallback != null) {
            status.putExtra(Protocol.EXTRA_MEDIA_ID, Long.toString(fallback.id));
            status.putExtra(Protocol.EXTRA_TITLE, fallback.title);
            status.putExtra(Protocol.EXTRA_ARTIST, fallback.artist);
            status.putExtra(Protocol.EXTRA_DURATION, fallback.duration);
        }
        if (metadata != null) {
            String mediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
            if (fallback == null && mediaId != null) status.putExtra(Protocol.EXTRA_MEDIA_ID, mediaId);
            android.media.Rating rating = metadata.getRating(MediaMetadata.METADATA_KEY_USER_RATING);
            if (rating != null && rating.isRated() && rating.getRatingStyle() == android.media.Rating.RATING_HEART)
                status.putExtra(Protocol.EXTRA_HEART, rating.hasHeart());
            String title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE);
            String artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (title != null) status.putExtra(Protocol.EXTRA_TITLE, title);
            if (artist != null) status.putExtra(Protocol.EXTRA_ARTIST, artist);
            status.putExtra(Protocol.EXTRA_ALBUM, metadata.getString(MediaMetadata.METADATA_KEY_ALBUM));
            long duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
            if (duration > 0L) status.putExtra(Protocol.EXTRA_DURATION, duration);
        }
        if (playback != null) {
            boolean canStar = false;
            for (PlaybackState.CustomAction a : playback.getCustomActions())
                if (Protocol.STAR.equals(a.getAction())) canStar = true;
            status.putExtra(Protocol.EXTRA_CAN_STAR, canStar);
            status.putExtra(Protocol.EXTRA_STATE, playback.getState());
            status.putExtra(Protocol.EXTRA_POSITION, playback.getPosition());
            status.putExtra(Protocol.EXTRA_SPEED, playback.getPlaybackSpeed());
            status.putExtra(Protocol.EXTRA_UPDATE_TIME, playback.getLastPositionUpdateTime());
        }

        context.sendBroadcast(status);
        sendSnapshot(context, new Intent(status).setAction(Protocol.ACTION_GEARHEAD_SNAPSHOT)
                .setPackage(Protocol.GEARHEAD_PACKAGE));
        NeteaseLyricDownloader.request(
                context,
                status.getStringExtra(Protocol.EXTRA_MEDIA_ID),
                status.getStringExtra(Protocol.EXTRA_TITLE),
                status.getStringExtra(Protocol.EXTRA_ARTIST),
                status.getLongExtra(Protocol.EXTRA_DURATION, 0L));

    }

    /**
     * Reuses Andrea-lyz/LyricProvider's already-generated v4 payload. The
     * original explicit broadcast still goes to SystemUI; a cloned payload is
     * additionally routed to this Android Auto bridge.
     */
    private static void installLyricBridgeHook() {
        try {
            Class<?> contextImpl = XposedHelpers.findClass("android.app.ContextImpl", null);
            XposedBridge.hookAllMethods(contextImpl, "sendBroadcast", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args.length == 0 || !(param.args[0] instanceof Intent)) return;
                    Intent original = (Intent) param.args[0];
                    if (!Protocol.UPSTREAM_LYRIC_ACTION.equals(original.getAction())) return;
                    Intent copy = new Intent(original)
                            .setAction(Protocol.ACTION_LYRIC_STATUS)
                            .setPackage(Protocol.BRIDGE_PACKAGE);
                    ((Context) param.thisObject).sendBroadcast(copy);
                    sendSnapshot((Context) param.thisObject, new Intent(original)
                            .setAction(Protocol.ACTION_GEARHEAD_SNAPSHOT)
                            .setPackage(Protocol.GEARHEAD_PACKAGE));
                    PanelLink.log("NeteaseAA: forwarded lyric event="
                            + copy.getStringExtra("eventType"));
                }
            });
            PanelLink.log("NeteaseAA: installed LyricProvider v4 relay");
        } catch (Throwable failure) {
            PanelLink.log("NeteaseAA: lyric relay unavailable: " + failure);
        }
    }

    private static final class NeteaseMetadata {
        final long id;
        final String title;
        final String artist;
        final long duration;

        NeteaseMetadata(long id, String title, String artist, long duration) {
            this.id = id;
            this.title = title;
            this.artist = artist;
            this.duration = duration;
        }

        static NeteaseMetadata from(Object value) {
            if (value == null) return null;
            Object outer = invoke(value, "getOuterData");
            if (outer == null) outer = value;
            Long id = firstLong(value, outer, "getFilterMusicId", "getMatchedMusicId", "getMusicId", "getId");
            if (id == null || id <= 0L) return null;
            String title = firstString(value, outer, "getMusicName", "getTitle", "getName");
            String artist = firstString(value, outer, "getArtistsName", "getArtist");
            Long duration = firstLong(value, outer, "getDuration");
            return new NeteaseMetadata(id, title, artist, duration == null ? 0L : duration);
        }

        private static Object invoke(Object value, String name) {
            if (value == null) return null;
            try {
                for (Method method : value.getClass().getMethods()) {
                    if (name.equals(method.getName()) && method.getParameterTypes().length == 0) {
                        return method.invoke(value);
                    }
                }
            } catch (Throwable ignored) { }
            return null;
        }

        private static Long firstLong(Object primary, Object secondary, String... names) {
            for (String name : names) {
                for (Object value : new Object[] { primary, secondary }) {
                    Object result = invoke(value, name);
                    if (result instanceof Number) return ((Number) result).longValue();
                    if (result instanceof String) {
                        try { return Long.parseLong((String) result); }
                        catch (NumberFormatException ignored) { }
                    }
                }
            }
            return null;
        }

        private static String firstString(Object primary, Object secondary, String... names) {
            for (String name : names) {
                for (Object value : new Object[] { primary, secondary }) {
                    Object result = invoke(value, name);
                    if (result != null && !result.toString().trim().isEmpty()) {
                        return result.toString().trim();
                    }
                }
            }
            return null;
        }
    }

    private static final class HookContextHolder {
        private static volatile Context context;
    }
}
