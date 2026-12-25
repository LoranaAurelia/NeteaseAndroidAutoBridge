package io.github.neteaseaa.bridge;

import android.app.BroadcastOptions;
import android.content.*;
import android.os.Build;

/** Only style presets and last observed hook state travel over this channel. */
public final class PanelLink extends BroadcastReceiver {
    private static final String STYLE=Protocol.BRIDGE_PACKAGE+".APPEARANCE";
    static volatile int style;
    private static volatile String state="scan";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("panel",0);}
    private static void send(Context c,Intent i){
        if(Build.VERSION.SDK_INT>=34)c.sendBroadcast(i,null,BroadcastOptions.makeBasic()
                .setShareIdentityEnabled(true).toBundle());
    }
    static void listen(Context c,boolean aa){
        if(Build.VERSION.SDK_INT<34)return;
        c.registerReceiver(new BroadcastReceiver(){
            @Override public void onReceive(Context ctx,Intent i){
                if(!Protocol.BRIDGE_PACKAGE.equals(getSentFromPackage()))return;
                if(aa){
                    style=i.getIntExtra("style",0)&15;
                    GearheadHook.style(style);
                }
                if(i.getBooleanExtra("query",false))report(ctx,state);
            }
        },new IntentFilter(STYLE),Context.RECEIVER_EXPORTED);
    }
    static void sync(Context c,boolean query){
        for(String pkg:new String[]{Protocol.GEARHEAD_PACKAGE,Protocol.NETEASE_PACKAGE})
            send(c,new Intent(STYLE).setPackage(pkg).putExtra("query",query)
                    .putExtra("style",prefs(c).getInt("style",0)));
    }
    static void report(Context c,String value){
        state=value;
        send(c,new Intent().setClassName(Protocol.BRIDGE_PACKAGE,Protocol.BRIDGE_PACKAGE+".PanelLink")
                .putExtra("state",value).putExtra("version",BuildConfig.VERSION_NAME));
    }
    @Override public void onReceive(Context c,Intent i){
        if(Build.VERSION.SDK_INT<34)return;
        String sender=getSentFromPackage();
        boolean aa=Protocol.GEARHEAD_PACKAGE.equals(sender);
        if(!aa&&!Protocol.NETEASE_PACKAGE.equals(sender))return;
        String key=aa?"auto":"cloud";
        prefs(c).edit().putString(key,i.getStringExtra("state"))
                .putString(key+"Version",i.getStringExtra("version"))
                .putLong(key+"Time",System.currentTimeMillis()).apply();
        if(aa)sync(c,false);
    }
}
