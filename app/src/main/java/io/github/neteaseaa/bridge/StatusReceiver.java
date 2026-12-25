package io.github.neteaseaa.bridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Receives explicit, display-only status broadcasts from the injected 网易云 process. */
public final class StatusReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Protocol.ACTION_STATUS.equals(intent.getAction())) {
            BridgeState.update(context, intent);
        } else if (Protocol.ACTION_LYRIC_STATUS.equals(intent.getAction())) {
            BridgeState.updateLyrics(context, intent);
        }
    }
}
