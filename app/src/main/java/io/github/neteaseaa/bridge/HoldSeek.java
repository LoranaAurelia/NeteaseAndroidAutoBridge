package io.github.neteaseaa.bridge;

import android.view.*;
import android.graphics.*;
import android.content.Context;
import android.animation.ValueAnimator;

/** A tap or a hold without horizontal movement cannot commit a seek. */
final class HoldSeek extends View {
    interface Listener { void preview(long position); void release(long position); }
    private final Listener listener;
    private final float density;
    private final int slop;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    int accent=0xffffdc74;
    private long duration,position,target;
    private float down,downY,scale;
    private boolean pending,armed,moved;
    private ValueAnimator anim;
    private final Runnable hold=()->{
        if(!pending)return;
        pending=false;
        armed=true;
        expand(1);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    };
    HoldSeek(Context context,Listener listener){
        super(context);
        this.listener=listener;
        density=getResources().getDisplayMetrics().density;
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        setContentDescription("按住进度条放大后拖动，松开跳转");
    }
    void update(long pos,long len){
        if(duration!=len)cancelDrag();
        duration=len;
        position=pos;
        invalidate();
    }
    boolean previewing(){return armed&&moved;}
    private void expand(float end){
        if(anim!=null)anim.cancel();
        anim=ValueAnimator.ofFloat(scale,end);
        anim.setDuration(130);
        anim.addUpdateListener(a->{scale=(float)a.getAnimatedValue();invalidate();});
        anim.start();
    }
    void cancelDrag(){
        removeCallbacks(hold);
        if(armed)expand(0);
        if(getParent()!=null && (pending||armed))getParent().requestDisallowInterceptTouchEvent(false);
        armed=pending=moved=false;
    }
    @Override protected void onDetachedFromWindow(){
        cancelDrag();
        if(anim!=null)anim.cancel();
        scale=0;
        super.onDetachedFromWindow();
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        float x=event.getX();
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                if(duration<=0 || !isEnabled())return false;
                down=x;downY=event.getY();pending=true;
                getParent().requestDisallowInterceptTouchEvent(true);
                postDelayed(hold,380);
                break;
            case MotionEvent.ACTION_MOVE:
                if(pending && Math.hypot(x-down,event.getY()-downY)>slop)cancelDrag();
                if(armed && (moved || Math.abs(x-down)>slop)){
                    moved=true;
                    float fraction=(x-10*density)/Math.max(1,getWidth()-20*density);
                    target=Math.round(Math.max(0,Math.min(1,fraction))*(double)duration);
                    listener.preview(target);
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_UP:
                boolean commit=previewing();
                cancelDrag();
                if(commit)listener.release(target);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                boolean restore=previewing();
                cancelDrag();
                if(restore)listener.preview(position);
                break;
        }
        return true;
    }
    @Override protected void onDraw(Canvas c){
        float r=density*(3.5f+5*scale),mid=getHeight()/2f;
        float left=10*density,right=getWidth()-left;
        float ratio=duration<=0?0:(float)(previewing()?target:position)/duration;
        float end=left+(right-left)*Math.max(0,Math.min(1,ratio));
        paint.setColor(0x49ffffff);
        c.drawRoundRect(left-r,mid-r,right+r,mid+r,r,r,paint);
        paint.setColor(accent);
        c.drawRoundRect(left-r,mid-r,end+r,mid+r,r,r,paint);
        c.drawCircle(end,mid,r+scale*3*density,paint);
    }
}
