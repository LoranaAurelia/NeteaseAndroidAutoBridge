package io.github.neteaseaa.bridge;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

/**
 * Registers a live status endpoint whenever the bridge process exists.
 * OPlus blocks a manifest receiver started from a background music app, but
 * delivers the same explicit broadcast to an already-running receiver.
 */
public final class BridgeApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter filter = new IntentFilter(Protocol.ACTION_STATUS);
        filter.addAction(Protocol.ACTION_LYRIC_STATUS);
        filter.addAction(Protocol.ACTION_GEARHEAD_REQUEST);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (Protocol.ACTION_GEARHEAD_REQUEST.equals(intent.getAction())) {
                    BridgeState.sendGearheadSnapshot(context);
                } else if (Protocol.ACTION_LYRIC_STATUS.equals(intent.getAction())) {
                    BridgeState.updateLyrics(context, intent);
                } else {
                    BridgeState.update(context, intent);
                }
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(receiver, filter);
        }
    }
}
