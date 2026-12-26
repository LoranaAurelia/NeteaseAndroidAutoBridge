package io.github.neteaseaa.bridge;

import android.app.BroadcastOptions;
import android.content.*;
import android.os.Build;

/** Only style presets and last observed hook state travel over this channel. */
public final class PanelLink extends BroadcastReceiver {
    private static final String STYLE=Protocol.BRIDGE_PACKAGE+".APPEARANCE";
    private static final String CACHE="neteaseaa_appearance";
    private static final int STYLE_MASK=2047;
    private static final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private static final Runnable retry=()->{
        log("AA 主题同步未确认，重新请求");
        sendReport(PanelLink.host,"mounted");
    };
    static volatile int style;
    private static volatile Context host;
    private static volatile boolean logging;
    static void log(String event){
        if(!logging||host==null)return;
        try{
            send(host,new Intent().setClassName(Protocol.BRIDGE_PACKAGE,Protocol.BRIDGE_PACKAGE+".PanelLink")
                    .putExtra("event",event.substring(0,Math.min(event.length(),160))));
        }catch(RuntimeException ignored){}
    }
    static void record(Context c,String event){
        SharedPreferences p=prefs(c);
        if(!p.getBoolean("log",false))return;
        String time=new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.ROOT).format(new java.util.Date());
        String all=time+"  "+event+"\n"+p.getString("events","");
        p.edit().putString("events",all.substring(0,Math.min(16384,all.length()))).apply();
    }
    private static volatile String state="scan";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("panel",0);}
    private static void send(Context c,Intent i){
        if(Build.VERSION.SDK_INT>=34)c.sendBroadcast(i.addFlags(Intent.FLAG_RECEIVER_FOREGROUND),null,BroadcastOptions.makeBasic()
                .setShareIdentityEnabled(true).toBundle());
    }
    static void listen(Context c,boolean aa){
        if(Build.VERSION.SDK_INT<34)return;
        host=c;
        if(aa)style=c.getSharedPreferences(CACHE,0).getInt("style",0)&STYLE_MASK;
        c.registerReceiver(new BroadcastReceiver(){
            @Override public void onReceive(Context ctx,Intent i){
                if(!Protocol.BRIDGE_PACKAGE.equals(getSentFromPackage()))return;
                logging=i.getBooleanExtra("log",false);
                if(aa && i.hasExtra("style")){
                    boolean reconnect=main.hasCallbacks(retry);
                    main.removeCallbacks(retry);
                    int next=i.getIntExtra("style",0)&STYLE_MASK;
                    boolean changed=next!=style;
                    if(changed){
                        style=next;
                        c.getSharedPreferences(CACHE,0).edit().putInt("style",style).apply();
                    }
                    if(changed || reconnect || i.getBooleanExtra("query",false)){
                        GearheadHook.style(next);
                        log("AA 主题已同步 style="+next);
                    }
                }
                if(i.getBooleanExtra("query",false)){
                    android.os.ResultReceiver callback=i.getParcelableExtra("reply",android.os.ResultReceiver.class);
                    if(callback!=null){
                        android.os.Bundle response=new android.os.Bundle();
                        response.putString("state",state);
                        response.putString("version",BuildConfig.VERSION_NAME);
                        callback.send(1,response);
                    }
                }
            }
        },new IntentFilter(STYLE),Context.RECEIVER_EXPORTED);
    }
    static void sync(Context c,boolean query){
        for(String pkg:new String[]{Protocol.GEARHEAD_PACKAGE,Protocol.NETEASE_PACKAGE}){
            boolean aa=pkg.equals(Protocol.GEARHEAD_PACKAGE);

            Intent i=new Intent(STYLE).setPackage(pkg).putExtra("query",query)
                    .putExtra("log",prefs(c).getBoolean("log",false))
                    .putExtra("style",prefs(c).getInt("style",0));
            if(query)i.putExtra("reply",new android.os.ResultReceiver(new android.os.Handler(android.os.Looper.getMainLooper())){
                @Override protected void onReceiveResult(int code,android.os.Bundle b){
                    if(code==1&&b!=null)save(c,aa,b.getString("state"),b.getString("version"));
                }
            });
            send(c,i);
        }
    }
    static void report(Context c,String value){
        state=value;
        if(Build.VERSION.SDK_INT<34)return;
        main.removeCallbacks(retry);
        if("mounted".equals(value))main.postDelayed(retry,2500);
        sendReport(c,value);
    }
    private static void sendReport(Context c,String value){
        send(c,new Intent().setClassName(Protocol.BRIDGE_PACKAGE,Protocol.BRIDGE_PACKAGE+".PanelLink")
                .putExtra("state",value).putExtra("version",BuildConfig.VERSION_NAME));
    }
    @Override public void onReceive(Context c,Intent i){
        if(Build.VERSION.SDK_INT<34)return;
        String sender=getSentFromPackage();
        boolean aa=Protocol.GEARHEAD_PACKAGE.equals(sender);
        if(!aa&&!Protocol.NETEASE_PACKAGE.equals(sender)){
            aa=matches(c,Protocol.GEARHEAD_PACKAGE);
            if(!aa&&!matches(c,Protocol.NETEASE_PACKAGE))return;
        }
        if(i.hasExtra("event")){record(c,i.getStringExtra("event"));return;}
        save(c,aa,i.getStringExtra("state"),i.getStringExtra("version"));
        sync(c,false);
    }
    private boolean matches(Context c,String pkg){
        try{return c.getPackageManager().getPackageUid(pkg,0)==getSentFromUid();}
        catch(Exception ignored){return false;}
    }
    private static void save(Context c,boolean aa,String status,String version){
        String key=aa?"auto":"cloud";
        record(c,(aa?"AA":"网易云")+" · "+status);
        prefs(c).edit().putString(key,status)
                .putString(key+"Version",version)
                .putLong(key+"Time",System.currentTimeMillis()).apply();
    }
}
