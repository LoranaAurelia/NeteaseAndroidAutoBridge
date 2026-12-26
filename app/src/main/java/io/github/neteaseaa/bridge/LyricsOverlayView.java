package io.github.neteaseaa.bridge;

import android.content.*;
import android.graphics.*;
import android.media.MediaMetadata;
import android.media.Rating;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;
import de.robv.android.xposed.XposedBridge;

/** One AndroidView per Compose page. The horizontal gesture remains with AA. */
final class LyricsOverlayView extends LinearLayout {
    private boolean lyrics;
    private final boolean preview;
    static final int[] ACCENTS={0xffffdc74,0xffff929f,0xff78e3cf,0xff91caff,0xffcab1ff,0xfff5f6ff};
    static final String[] FONTS={"sans-serif","sans-serif-medium","serif","monospace"};
    private static final Typeface[] loaded=new Typeface[4];
    static Typeface fontChoice(int index){
        if(index==0)return Typeface.DEFAULT;
        if(loaded[index]!=null)return loaded[index];
        String file=index==1?"NotoSansCJK-Regular.ttc":index==2?"NotoSerifCJK-Regular.ttc":"DroidSansMono.ttf";
        Typeface result=null;
        try{
            result=new Typeface.Builder("/system/fonts/"+file).setTtcIndex(index==3?0:2).build();
        }catch(RuntimeException ignored){}
        if(result==null)result=Typeface.create(FONTS[index],Typeface.NORMAL);
        return loaded[index]=result;
    }
    private int accent=ACCENTS[0];
    private Typeface face=Typeface.DEFAULT, bold=Typeface.DEFAULT_BOLD;
    private int appearance;
    void style(int value){
        if(!preview)mode.configure(value);
        appearance=value;
        accent=ACCENTS[Math.min(ACCENTS.length-1,(value>>4)&7)];
        int index=(value>>7)&3;
        face=fontChoice(index);
        bold=index==0?Typeface.DEFAULT_BOLD:face;
        for(TextView v:new TextView[]{heading,title,caption,before,after,beforeTr,afterTr,elapsed,total}){
            boolean focused=v==heading||v==title||v==caption;
            v.setTypeface(focused?bold:face);
            v.getPaint().setFakeBoldText(index!=0 && (focused||index==1));
            v.setLetterSpacing(index==3?.055f:0f);
            v.invalidate();
        }
        for(TextView v:new TextView[]{before,after,beforeTr,afterTr})v.setTextColor(0xffaba9b9);
        ((android.graphics.drawable.GradientDrawable)play.getBackground()).setColor(accent);
        previous.setTextColor(accent);
        next.setTextColor(accent);
        progress.accent=accent;
        progress.invalidate();
        int[] colors=(value&1)==0?new int[]{0xff493647,0xff27263b,0xff171922}
                :new int[]{0xff1a3642,0xff112430,0xff07111b};
        setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,colors));
        requestLayout();
    }
    private int font(float size){return dp(size*((appearance&2)==0?1f:1.12f));}

    private static final CardMode mode=new CardMode();
    private boolean available;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static int attached;
    private static final Runnable reset = () -> { if (attached==0) mode.reset(); };
    private final TextView heading, before, beforeTr, title, caption, after, afterTr, elapsed, total;
    private final LinearLayout body;
    private boolean bilingual, dense;
    private final ImageView cover;
    private final Button play, heart, previous, next;
    private final HoldSeek progress;
    private final MediaSessionManager manager;
    private final ComponentName listener=new ComponentName(Protocol.GEARHEAD_PACKAGE,
            "com.google.android.gearhead.notifications.SharedNotificationListenerManager$ListenerService");
    private final HeartState heartState=new HeartState();
    private boolean listening, visible, missingStar, retryPending;
    private int retries;
    private long lastReconnect;
    private static long nextHeartTap;
    private final Runnable retrySession=()->{retryPending=false;readSessions();};
    private final Runnable verifyHeart=this::checkHeart;
    private void checkHeart(){
        readSessions();
        PanelLink.log("AA 红心复查 enabled="+heart.isEnabled()+" state="+heart.getContentDescription());
    }
    private final Runnable expireRating=this::refresh;
    private MediaController controller;
    private GearheadHook.Snapshot snapshot = new GearheadHook.Snapshot();
    private List<LyricParser.Line> lines = Collections.emptyList();
    private String lastText="", lastTranslation="";
    private int displayed = Integer.MIN_VALUE;
    private final Runnable clock = this::tick;
    private final MediaController.Callback events = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { refresh(); }
        @Override public void onPlaybackStateChanged(PlaybackState p) { refresh(); }
        @Override public void onSessionDestroyed() {
            if(!isAttachedToWindow())return;
            controller=null;
            retries=0;
            PanelLink.log("AA 网易云会话已销毁，重新查找");
            readSessions();
        }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions=this::bind;

    LyricsOverlayView(Context context) {this(context,false);}
    LyricsOverlayView(Context context,boolean preview) {
        super(context);
        this.preview=preview;
        lyrics=preview;
        manager=context.getSystemService(MediaSessionManager.class);
        setOrientation(VERTICAL);
        setPadding(dp(12),dp(8),dp(12),dp(4));
        setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{0xff493647,0xff27263b,0xff171922}));
        heading=label(this,19,0xffeee3ea,2);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        body=new LinearLayout(context);
        body.setOrientation(VERTICAL);
        body.setGravity(Gravity.CENTER);
        addView(body,new LayoutParams(-1,0,1));
        cover=new ImageView(context);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setTranslationY(-dp(10));
        cover.setClipToOutline(true);
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(9));
            }
        });
        cover.setVisibility(lyrics?GONE:VISIBLE);
        body.addView(cover,new LayoutParams(dp(96),dp(96)));
        before=label(body,15,0xffc2b9ca,2);
        beforeTr=label(body,17,0xffd8cfdc,2);
        title=label(body,21,Color.WHITE,2);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        caption=label(body,15,0xffe2d8e2,1);
        after=label(body,15,0xffc2b9ca,2);
        afterTr=label(body,17,0xffd8cfdc,2);
        body.setOnClickListener(v -> {
            if(preview){
                switchPage(!lyrics);
                refresh();
            }else{
                mode.choose(!lyrics);
                GearheadHook.refreshPages();
            }
            if(!preview) PanelLink.log("NeteaseAA: mode lyrics="+lyrics+" lines="+lines.size());
        });
        LinearLayout times=new LinearLayout(context);
        addView(times,new LayoutParams(-1,-2));
        elapsed=label(times,18,0xffded9e5,1);
        total=label(times,18,0xffded9e5,1);
        for(TextView v:new TextView[]{elapsed,total}) v.setLayoutParams(new LayoutParams(0,-2,1));
        elapsed.setGravity(Gravity.START);
        total.setGravity(Gravity.END);
        progress=new HoldSeek(context,new HoldSeek.Listener(){
            public void preview(long pos){elapsed.setText(LyricParser.formatTime(pos));}
            public void release(long pos){
                if(controller!=null) {
                    controller.getTransportControls().seekTo(pos);
                    PanelLink.log("NeteaseAA: hold seek ms="+pos);
                }
            }
        });
        addView(progress,new LayoutParams(-1,dp(40)));
        LinearLayout bar=new LinearLayout(context);
        bar.setGravity(Gravity.CENTER);
        addView(bar,new LayoutParams(-1,dp(70)));
        play=button(bar,"播放或暂停",0);
        previous=button(bar,"上一首",1);
        next=button(bar,"下一首",2);
        heart=button(bar,"红心",3);
        android.graphics.drawable.GradientDrawable pill=new android.graphics.drawable.GradientDrawable();
        pill.setColor(0xffffdc74);
        pill.setCornerRadius(dp(34));
        play.setBackground(pill);
        play.setTextColor(0xff28211c);
    }

    private void switchPage(boolean showLyrics){
        if(lyrics==showLyrics)return;
        lyrics=showLyrics;
        displayed=Integer.MIN_VALUE;
        updateMode();
        if((appearance&8)==0 && isLaidOut() && isShown())reveal(9);
    }
    void refreshPage(){
        switchPage(mode.showLyrics(available));
        refresh();
    }
    private void reveal(int offset){
        body.animate().cancel();
        body.setAlpha(.48f);
        body.setTranslationY(dp(offset));
        body.animate().alpha(1f).translationY(0).setDuration(190)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    private void updateMode(){
        beforeTr.setVisibility(GONE);
        afterTr.setVisibility(GONE);
        cover.setVisibility(lyrics?GONE:VISIBLE);
        before.setVisibility(lyrics?VISIBLE:GONE);
        after.setVisibility(lyrics?VISIBLE:GONE);
        ((View)cover.getParent()).setContentDescription(lyrics?"返回专辑封面":"显示歌词");
        requestLayout();
    }

    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(LinearLayout parent,int size,int color,int count){
        TextView v=new TextView(getContext());
        v.setGravity(Gravity.CENTER);
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setMaxLines(count);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setTextSize(0,dp(size));
        parent.addView(v,new LayoutParams(-1,-2));
        return v;
    }
    private Button button(LinearLayout row,String description,int command) {
        Button v=new Button(getContext()){
            final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
            final Path shape=new Path();
            @Override protected void onDraw(Canvas canvas){
                canvas.save();
                canvas.translate(getWidth()/2f,getHeight()/2f);
                float scale=dp(command==0?34:29)/24f;
                canvas.scale(scale,scale);
                brush.setColor(getCurrentTextColor());
                brush.setStyle(Paint.Style.FILL);
                shape.rewind();
                if(command==3){
                    shape.moveTo(0,9);
                    shape.cubicTo(-19,-4,-7,-14,0,-6);
                    shape.cubicTo(7,-14,19,-4,0,9);
                    shape.close();
                    if(!isSelected()) {
                        brush.setStyle(Paint.Style.STROKE);
                        brush.setStrokeWidth(1.9f);
                    }
                    canvas.drawPath(shape,brush);
                } else if(command==0 && isSelected()){
                    canvas.drawRoundRect(-7,-9,-2,9,1,1,brush);
                    canvas.drawRoundRect(2,-9,7,9,1,1,brush);
                } else {
                    if(command==1)canvas.scale(-1,1);
                    if(command!=0)canvas.drawRoundRect(6,-8,9,8,1,1,brush);
                    float offset=command==0?2:0;
                    shape.moveTo(-7+offset,-9);
                    shape.lineTo(6+offset,0);
                    shape.lineTo(-7+offset,9);
                    shape.close();
                    canvas.drawPath(shape,brush);
                }
                canvas.restore();
            }
        };
        v.setAllCaps(false);
        v.setPadding(0,0,0,0);
        v.setMinimumWidth(0);
        v.setMinimumHeight(0);
        v.setBackgroundColor(Color.TRANSPARENT);
        v.setTextColor(Color.WHITE);
        v.setTextSize(0,dp(command==3?27:18));

        v.setContentDescription(description);
        v.setOnClickListener(b->control(command));
        row.addView(v,new LayoutParams(0,dp(60),command==0?1.32f:1f));
        return v;
    }

    @Override protected void onMeasure(int width,int height) {
        int available=MeasureSpec.getSize(height);
        boolean compact=available<dp(294);
        int px=Math.max(dp(36),Math.min(MeasureSpec.getSize(width)*3/5,available-dp(compact?215:248)));
        cover.getLayoutParams().height=cover.getLayoutParams().width=px;
        boolean paired=lyrics && bilingual;
        boolean tight=available<dp((appearance&2)!=0?425:390);
        boolean small=dense||MeasureSpec.getSize(width)<dp(320);
        int gap=dp((tight?6:small?11:16)+((appearance&4)!=0&&!tight?6:0));
        beforeTr.setPadding(0,0,0,0);
        title.setPadding(0,lyrics?gap:0,0,0);
        after.setPadding(0,gap,0,0);
        title.setMaxLines(compact?1:2);
        heading.setMaxLines(lyrics&&!tight?2:1);

        int activeInk=lyrics && !lines.isEmpty() && (appearance&512)==0 ? accent : Color.WHITE;
        title.setTextColor(activeInk);
        caption.setTextColor(paired?activeInk:0xffe2d8e2);
        title.setTextSize(0,font(paired?(tight?14:small?16:18):(compact?17:22)));
        caption.setTextSize(0,font(paired?(tight?18:small?21:24):(compact?13:16)));
        caption.setMaxLines(lyrics&&!compact?2:1);
        for(TextView v:new TextView[]{before,after,beforeTr,afterTr}){
            boolean tr=v==beforeTr||v==afterTr;
            v.setTextSize(0,font((tr||!paired)?(tight?14:small?16:18):(tight?12:small?13:15)));
            v.setMaxLines(tight?1:2);
        }
        super.onMeasure(width,height);
    }

    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(preview){
            snapshot.title="Silver Lines";
            snapshot.artist="North Pier";
            snapshot.duration=228000;
            snapshot.position=84000;
            snapshot.lyric="[00:10]The river holds the light\n[01:22]A quiet sky unfolds\n[01:30]We follow silver lines";
            snapshot.translationLyric="[00:10]河面留住了光\n[01:22]暮色正缓缓铺开\n[01:30]我们沿着银色的线前行";
            updateMode();
            setSnapshot(snapshot);
            return;
        }
        main.removeCallbacks(reset);
        attached++;
        mode.configure(PanelLink.style);
        lyrics=mode.showLyrics(available);
        displayed=Integer.MIN_VALUE;
        updateMode();
        GearheadHook.attach(this);
        lastReconnect=SystemClock.elapsedRealtime();
        retries=0;
        readSessions();
        PanelLink.log("NeteaseAA: mounted "+(lyrics?"lyrics":"cover"));
    }

    @Override protected void onDetachedFromWindow(){
        if(preview){super.onDetachedFromWindow();return;}
        GearheadHook.detach(this);
        if(--attached==0) main.postDelayed(reset,30000);
        removeCallbacks(clock);
        main.removeCallbacks(retrySession);retryPending=false;
        removeCallbacks(verifyHeart);
        removeCallbacks(expireRating);
        visible=false;
        if(controller!=null) controller.unregisterCallback(events);
        controller=null;
        try {manager.removeOnActiveSessionsChangedListener(sessions);}catch(RuntimeException ignored){}
        listening=false;
        super.onDetachedFromWindow();
    }

    @Override public void onVisibilityAggregated(boolean shown){
        super.onVisibilityAggregated(shown);
        if(preview || !isAttachedToWindow() || visible==shown)return;
        visible=shown;
        if(!shown){
            main.removeCallbacks(retrySession);retryPending=false;
            removeCallbacks(clock);
            return;
        }
        long now=SystemClock.elapsedRealtime();
        if(now-lastReconnect>1000){
            lastReconnect=now;
            style(PanelLink.style);
            GearheadHook.reconnect(this);
            PanelLink.log("AA 卡片重新可见，恢复主题和会话");
        }
        retries=0;
        readSessions();
    }

    private void readSessions(){
        if(preview || !isAttachedToWindow())return;
        if(!listening)try{
            manager.addOnActiveSessionsChangedListener(sessions,listener,main);
            listening=true;
        }catch(RuntimeException ignored){}
        try{bind(manager.getActiveSessions(listener));}
        catch(RuntimeException e){
            PanelLink.log("AA 无法读取会话 "+e.getClass().getSimpleName());
            refresh();
        }
    }

    private void bind(List<MediaController> active){
        if(!isAttachedToWindow())return;
        MediaController choice=null;
        int best=-1;
        if(active!=null) for(MediaController c:active){
            if(!Protocol.NETEASE_PACKAGE.equals(c.getPackageName())) continue;
            PlaybackState state=c.getPlaybackState();
            if(state==null || state.getState()==PlaybackState.STATE_NONE) continue;
            int score=HeartState.priority(state.getState()==PlaybackState.STATE_PLAYING,
                    state.getState()==PlaybackState.STATE_PAUSED,star(state)!=null);
            if(score>best){choice=c;best=score;}
        }
        if(controller!=null && choice!=null && controller.getSessionToken().equals(choice.getSessionToken())){
            refresh();
            return;
        }
        if(controller!=null) controller.unregisterCallback(events);
        controller=choice;
        if(controller!=null) controller.registerCallback(events,main);
        refresh();
    }

    private PlaybackState.CustomAction star(PlaybackState state){
        if(state!=null) for(PlaybackState.CustomAction action:state.getCustomActions())
            if(Protocol.STAR.equals(action.getAction())) return action;
        return null;
    }

    private void control(int action){
        if(controller==null) return;
        PlaybackState state=controller.getPlaybackState();
        if(state==null) return;
        MediaController.TransportControls controls=controller.getTransportControls();
        switch(action){
            case 0: if(state.getState()==PlaybackState.STATE_PLAYING) controls.pause(); else controls.play();break;
            case 1: controls.skipToPrevious(); break;
            case 2: controls.skipToNext(); break;
            case 3:
                PlaybackState.CustomAction button=star(state);
                long now=SystemClock.elapsedRealtime();
                if(button==null || now<nextHeartTap)return;
                nextHeartTap=now+1000;
                try{
                    controls.sendCustomAction(button,button.getExtras());
                    PanelLink.log("AA 红心已发送，等待网易云回报");
                }catch(RuntimeException e){PanelLink.log("AA 红心发送异常 "+e.getClass().getSimpleName());}
                removeCallbacks(verifyHeart);
                postDelayed(verifyHeart,1200);
                break;
        }
    }

    void setSnapshot(GearheadHook.Snapshot next){
        if(!snapshot.mediaId.equals(next.mediaId)) progress.cancelDrag();
        snapshot=next;
        if(!lastText.equals(next.lyric)||!lastTranslation.equals(next.translationLyric)){
            lastText=next.lyric;
            lastTranslation=next.translationLyric;
            lines=LyricParser.parse(lastText,lastTranslation);
            available=LyricParser.hasLyrics(lines);
            bilingual=false;
            int longCount=0;
            for(LyricParser.Line line:lines){
                if(!line.translation.isEmpty())bilingual=true;
                if(line.text.length()>19 || line.translation.length()>15)longCount++;
            }
            dense=longCount*4>lines.size();
            requestLayout();
            displayed=Integer.MIN_VALUE;
        }
        if(preview)refresh();
        else{
            mode.track(next.mediaId.isEmpty()?next.title:next.mediaId);
            refreshPage();
        }
    }

    private void refresh(){
        MediaMetadata m=controller==null?null:controller.getMetadata();
        PlaybackState p=controller==null?null:controller.getPlaybackState();
        boolean playing=(p==null?snapshot.playbackState:p.getState())==PlaybackState.STATE_PLAYING;
        progress.setEnabled(p!=null && (p.getActions()&PlaybackState.ACTION_SEEK_TO)!=0);
        play.setSelected(playing);
        play.invalidate();
        play.setEnabled(p!=null);
        previous.setEnabled(p!=null && (p.getActions()&PlaybackState.ACTION_SKIP_TO_PREVIOUS)!=0);
        next.setEnabled(p!=null && (p.getActions()&PlaybackState.ACTION_SKIP_TO_NEXT)!=0);
        boolean missing=star(p)==null;
        heart.setEnabled(!missing);
        if(!preview && isAttachedToWindow()){
            if(missingStar!=missing){
                missingStar=missing;
                PanelLink.log("AA 红心动作="+!missing+" 会话="+(controller!=null));
            }
            if(!missing){
                retries=0;
                main.removeCallbacks(retrySession);retryPending=false;
            }else if(visible && retries<3 && !retryPending){
                retryPending=true;
                main.postDelayed(retrySession,600L<<retries++);
            }
        }
        Rating rating=m==null?null:m.getRating(MediaMetadata.METADATA_KEY_USER_RATING);
        Boolean rated=rating!=null && rating.isRated() && rating.getRatingStyle()==Rating.RATING_HEART
                ?rating.hasHeart():null;
        String id=m==null?null:m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        String track=TextUtils.isEmpty(id)?snapshot.mediaId:id;
        String name=m==null?null:m.getString(MediaMetadata.METADATA_KEY_TITLE);
        if(!track.isEmpty())track+=":"+(TextUtils.isEmpty(name)?snapshot.title:name);
        Boolean known=heartState.update(track,rated,SystemClock.elapsedRealtime());
        if(rated!=null || known==null)removeCallbacks(expireRating);
        else{
            removeCallbacks(expireRating);
            postDelayed(expireRating,heartState.remaining(SystemClock.elapsedRealtime()));
        }
        boolean liked=Boolean.TRUE.equals(known);
        heart.setSelected(liked);
        heart.invalidate();
        heart.setTextColor(liked?0xffff6174:known==null&&!preview?0xffaba9b9:Color.WHITE);
        heart.setContentDescription(liked?"取消红心":known==null&&!preview?"红心状态未知":"红心");
        for(Button b:new Button[]{play,previous,next,heart}) b.setAlpha(preview||b.isEnabled()?1f:.36f);
        String song=m==null?null:m.getString(MediaMetadata.METADATA_KEY_TITLE);
        String singer=m==null?null:m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if(TextUtils.isEmpty(song)) song=snapshot.title;
        if(TextUtils.isEmpty(singer)) singer=snapshot.artist;
        heading.setText(lyrics?"‹  "+song:"网易云音乐");
        heading.setPadding(0,0,dp(72),0);
        if(!lyrics || lines.isEmpty())caption.setVisibility(VISIBLE);
        if(!lyrics){
            Bitmap art=null;
            if(m!=null) for(String key:new String[]{MediaMetadata.METADATA_KEY_ALBUM_ART,
                    MediaMetadata.METADATA_KEY_ART,MediaMetadata.METADATA_KEY_DISPLAY_ICON}){
                art=m.getBitmap(key);
                if(art!=null && !art.isRecycled()) break;
                art=null;
            }
            if(art!=null) cover.setImageBitmap(art);
            else cover.setImageResource(preview?R.drawable.ic_netease:android.R.drawable.ic_media_play);
            title.setText(song);
            caption.setText(singer);
        }else if(lines.isEmpty()){
            title.setText(song);
            caption.setText(TextUtils.isEmpty(singer)?"暂无歌词":singer+" · 暂无歌词");
            beforeTr.setVisibility(GONE);
            afterTr.setVisibility(GONE);
            before.setText("");
            after.setText("");
        }
        tick();
    }

    // Move each original/translation pair from its previous measured position.
    private void slideRows(int direction){
        TextView[] rows={before,beforeTr,title,caption,after,afterTr};
        float[] y=new float[6];
        for(int n=0;n<6;n++){
            rows[n].animate().cancel();
            y[n]=rows[n].getY();
            rows[n].setTranslationY(0);
            rows[n].setAlpha(1f);
        }
        body.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            @Override public boolean onPreDraw(){
                body.getViewTreeObserver().removeOnPreDrawListener(this);
                if(!lyrics)return true;
                for(int n=0;n<6;n++){
                    TextView row=rows[n];
                    if(row.getVisibility()!=VISIBLE)continue;
                    int old=n+2*direction;
                    boolean incoming=old<0||old>=6;
                    float distance=incoming?direction*dp(38):y[old]-row.getTop();
                    row.setTranslationY(distance);
                    row.setAlpha(incoming?0f:.73f);
                    row.animate().translationY(0).alpha(1f).setDuration(310)
                            .setInterpolator(new android.view.animation.PathInterpolator(.2f,.7f,.25f,1f)).start();
                }
                return true;
            }
        });
    }

    private void tick(){
        removeCallbacks(clock);
        if(!isAttachedToWindow()||!isShown()) return;
        long pos=Math.max(0,snapshot.estimatedPosition());
        long duration=snapshot.duration;
        if(!progress.previewing()) elapsed.setText(LyricParser.formatTime(pos));
        total.setText(LyricParser.formatTime(duration));
        progress.update(pos,duration);
        long wait=500;
        if(lyrics && !lines.isEmpty()){
            int i=LyricParser.currentIndex(lines,pos);
            if(i!=displayed){
                if((appearance&8)==0 && displayed!=Integer.MIN_VALUE && Math.abs(i-displayed)==1) slideRows(i>displayed?1:-1);
                displayed=i;
                beforeTr.setText(i>0?lines.get(i-1).translation:"");
                afterTr.setText(i+1<lines.size()?lines.get(i+1).translation:"");
                beforeTr.setVisibility(beforeTr.length()>0?VISIBLE:GONE);
                afterTr.setVisibility(afterTr.length()>0?VISIBLE:GONE);
                caption.setVisibility(lines.get(i).translation.isEmpty()?GONE:VISIBLE);
                before.setText(i>0?lines.get(i-1).text:"");
                title.setText(lines.get(i).text);
                caption.setText(lines.get(i).translation);
                after.setText(i+1<lines.size()?lines.get(i+1).text:"");
            }
            if(i+1<lines.size()) wait=Math.min(wait,Math.max(40,lines.get(i+1).startMs-pos));
        }
        if(snapshot.playbackState==PlaybackState.STATE_PLAYING) postDelayed(clock,wait);
    }

    @Override protected void onVisibilityChanged(View changed,int visibility){
        super.onVisibilityChanged(changed,visibility);
        if(clock!=null && visibility==VISIBLE && isAttachedToWindow()) post(clock);
    }
}
