package io.github.neteaseaa.bridge;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public final class StatusActivity extends Activity {
    private LinearLayout column;
    private TextView cloud,auto,logInfo;
    private SharedPreferences prefs;
    private LyricsOverlayView preview;
    private long query;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private final SharedPreferences.OnSharedPreferenceChangeListener changes=(p,k)->refresh();
    private TextView label(String text,int size,int color){
        TextView v=new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setPadding(0,dp(5),0,dp(5));
        column.addView(v);
        return v;
    }
    private void section(String text){
        TextView v=label(text,18,Color.WHITE);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0,dp(22),0,dp(6));
    }
    private void choose(String label,String[] names,int bit,int mask){
        label(label,15,0xffc4bcca);
        RadioGroup group=new RadioGroup(this);
        group.setOrientation(RadioGroup.HORIZONTAL);
        for(int i=0;i<names.length;i++){
            RadioButton b=new RadioButton(this);
            b.setId(View.generateViewId());
            b.setButtonDrawable(null);
            b.setMinWidth(0);
            b.setMinHeight(dp(48));
            b.setPadding(0,0,0,0);
            b.setGravity(Gravity.CENTER);
            b.setTextSize(bit==4?25:14);
            b.setText(names[i]);
            if(bit==4)b.setTextColor(LyricsOverlayView.ACCENTS[i]);
            else b.setTypeface(LyricsOverlayView.fontChoice(i));
            b.setContentDescription(bit==4?new String[]{"暖黄","珊瑚","薄荷","天蓝","淡紫","白色"}[i]:names[i]);
            group.addView(b,new RadioGroup.LayoutParams(0,-2,1));
            b.setOnCheckedChangeListener((v,on)->v.setBackgroundColor(on?0xff3b4053:Color.TRANSPARENT));
            if(((prefs.getInt("style",0)>>bit)&mask)==i)b.setChecked(true);
        }
        group.setOnCheckedChangeListener((g,id)->{
            int index=g.indexOfChild(g.findViewById(id));
            if(index<0)return;
            int style=(prefs.getInt("style",0)&~(mask<<bit))|(index<<bit);
            prefs.edit().putInt("style",style).apply();
            preview.style(style);
            PanelLink.sync(this,false);
            if(bit==7)preview.post(()->{
                android.graphics.Rect area=new android.graphics.Rect(0,0,preview.getWidth(),preview.getHeight());
                preview.requestRectangleOnScreen(area,false);
            });
        });
        column.addView(group);
    }
    private void option(String name,int bit){
        Switch sw=new Switch(this);
        sw.setText(name);
        sw.setTextColor(0xffedeaf3);
        sw.setTextSize(16);
        sw.setMinHeight(dp(50));
        boolean inverse=bit==512;
        sw.setChecked(((prefs.getInt("style",0)&bit)!=0)!=inverse);
        sw.setOnCheckedChangeListener((b,on)->{
            int old=prefs.getInt("style",0);
            int value=(on!=inverse)?old|bit:old&~bit;
            prefs.edit().putInt("style",value).apply();
            preview.style(value);
            PanelLink.sync(this,false);
        });
        column.addView(sw);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=PanelLink.prefs(this);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(0xff111218);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        column=new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(20),dp(14),dp(20),dp(28));
        scroll.addView(column);
        label("网易云音乐 · Android Auto",23,Color.WHITE).setTypeface(Typeface.DEFAULT_BOLD);
        label("模块 "+BuildConfig.VERSION_NAME+"   /   Android "+android.os.Build.VERSION.RELEASE,14,0xffc4bcca);
        section("连接状态");
        auto=label("",14,0xffe8dff0);
        cloud=label("",14,0xffe8dff0);
        Button button=new Button(this);
        button.setText("刷新状态");
        button.setOnClickListener(v->poll());
        column.addView(button);
        section("卡片预览");
        preview=new LyricsOverlayView(this,true);
        preview.style(prefs.getInt("style",0));
        preview.setClipToOutline(true);
        preview.setOutlineProvider(new ViewOutlineProvider(){
            @Override public void getOutline(View v,Outline o){o.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(22));}
        });
        column.addView(preview,new LinearLayout.LayoutParams(-1,dp(442)));
        label("示例数据 · 点击歌词或封面切换，预览不会控制播放",12,0xffc4bcca);
        section("外观");
        choose("按钮与高亮色",new String[]{"●","●","●","●","●","●"},4,7);
        choose("字体",new String[]{"系统默认","黑体","宋体","等宽"},7,3);
        option("当前句彩色高亮（原文和译文）",512);
        option("深海蓝配色",1);
        option("加大歌词字号",2);
        option("加宽句间距",4);
        option("关闭切换与滚动动画",8);
        section("播放卡片");
        option("自动切换歌词与封面",CardMode.AUTO);
        label("有歌词时显示歌词，纯音乐或等待歌词时显示封面。手动切页后，本曲保持你的选择。",13,0xffc4bcca);
        section("诊断日志");
        Switch logging=new Switch(this);
        logging.setText("记录模块日志");
        logging.setChecked(prefs.getBoolean("log",false));
        logging.setMinHeight(dp(48));
        logging.setOnCheckedChangeListener((b,on)->{
            prefs.edit().putBoolean("log",on).apply();
            PanelLink.sync(this,true);
            if(on)PanelLink.record(this,"开始记录");
        });
        column.addView(logging);
        logInfo=label("",13,0xffc4bcca);
        Button clear=new Button(this);
        clear.setText("清空模块日志");
        clear.setOnClickListener(v->new android.app.AlertDialog.Builder(this)
                .setTitle("清空模块诊断日志？").setMessage("仅清除此处记录，保留外观、识别缓存及框架日志。")
                .setPositiveButton("清空",(dialog,which)->prefs.edit().remove("events").apply())
                .setNegativeButton("取消",null).show());
        column.addView(clear);
        section("使用说明");
        label("在 LSPosed 中勾选网易云音乐和 Android Auto，重启两个应用后连接投屏。请停车后调试。未收到回报时请检查作用域和应用进程。",14,0xffc4bcca);
        setContentView(scroll);
    }
    private String version(String pkg){
        try{return getPackageManager().getPackageInfo(pkg,0).versionName;}
        catch(Exception e){return "未安装或不可见";}
    }
    private String report(String key){
        long last=prefs.getLong(key+"Time",0);
        if(last==0)return "等待模块回报";
        String detail;
        switch(prefs.getString(key,"")){
            case "mounted":detail="卡片已挂载";break;
            case "ready":detail="DEX 匹配成功 · Hook 已加载";break;
            case "failed":detail="匹配或加载失败";break;
            default:detail="识别中";
        }
        String time=new SimpleDateFormat("MM-dd HH:mm:ss",Locale.ROOT).format(new Date(last));
        return (last<query?"历史记录 · ":"")+detail+"\n"+time+" · "+prefs.getString(key+"Version","");
    }
    private void refresh(){
        String events=prefs.getString("events","");
        String[] entries=events.split("\\n",7);
        StringBuilder summary=new StringBuilder("日志内容 "+events.getBytes(java.nio.charset.StandardCharsets.UTF_8).length+" B · 最多 16,384 字符");
        for(int i=0;i<Math.min(6,entries.length);i++)summary.append("\n").append(entries[i]);
        logInfo.setText(summary);
        auto.setText("Android Auto  "+version(Protocol.GEARHEAD_PACKAGE)+"\n"+report("auto"));
        cloud.setText("网易云音乐  "+version(Protocol.NETEASE_PACKAGE)+"\n"+report("cloud"));
    }
    private void poll(){query=System.currentTimeMillis();refresh();PanelLink.sync(this,true);}
    @Override protected void onResume(){super.onResume();prefs.registerOnSharedPreferenceChangeListener(changes);poll();}
    @Override protected void onPause(){prefs.unregisterOnSharedPreferenceChangeListener(changes);super.onPause();}
}
