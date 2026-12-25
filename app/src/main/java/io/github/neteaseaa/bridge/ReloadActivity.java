package io.github.neteaseaa.bridge;

import android.app.Activity;
import android.content.Intent;
import android.os.*;

public final class ReloadActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT<35 || saved!=null ||
                !Protocol.NETEASE_PACKAGE.equals(getLaunchedFromPackage())) { finish(); return; }
        Intent launch=getPackageManager().getLaunchIntentForPackage(Protocol.NETEASE_PACKAGE);
        ResultReceiver receiver=getIntent().getParcelableExtra("restart",ResultReceiver.class);
        if(launch==null || receiver==null){finish();return;}
        receiver.send(1,null);
        new Handler(Looper.getMainLooper()).postDelayed(()->{
            try {startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));}
            finally {finish();}
        },600);
    }
}
