package com.nihal.triberdrive;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.os.SystemClock;
import android.view.View;

/** Two mirrored white strokes on the 1280 x 720 reference grid. No SurfaceView or decoder. */
final class RibbonIntro extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trajectory=new Path(), segment=new Path();
    private final PathMeasure path;
    private final float lead,length;
    private final Runnable complete,logo;
    private final long wait;
    private boolean signalled;
    private long start=-1;
    @Override protected void onDetachedFromWindow(){
        removeCallbacks(complete);removeCallbacks(logo);
        super.onDetachedFromWindow();
    }
    RibbonIntro(Context context,long wait,Runnable logo,Runnable complete){
        super(context);
        this.complete=complete;this.logo=logo;this.wait=wait;
        setBackgroundColor(Color.BLACK);
        setContentDescription("Startup animation. Tap to skip.");
        ink.setColor(Color.WHITE);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(16);
        ink.setStrokeJoin(Paint.Join.MITER);
        ink.setStrokeCap(Paint.Cap.BUTT);
        trajectory.moveTo(669,-12);
        trajectory.lineTo(669,48);
        trajectory.cubicTo(669,129,663,179,626,232);
        path=new PathMeasure(trajectory,false);
        lead=path.getLength();
        trajectory.lineTo(537,360);
        trajectory.lineTo(627,488);
        trajectory.lineTo(703,378);
        trajectory.lineTo(647,288);
        path.setPath(trajectory,false);
        length=path.getLength();
    }
    @Override protected void onDraw(Canvas c){
        long now=SystemClock.uptimeMillis();
        if(start<0){
            start=now;
            postDelayed(complete,IntroTiming.DURATION+IntroTiming.extraHold(wait));
        }
        long actual=Math.max(0,now-start);
        long elapsed=IntroTiming.timeline(actual,wait);
        float u=IntroTiming.progress(elapsed);
        float head=42+(length-42)*u;
        float tail=lead*IntroTiming.tail(u);
        segment.rewind();
        path.getSegment(tail,head,segment,true);
        float scale=Math.min(getWidth()/1280f,getHeight()/720f);
        c.save();
        c.translate(getWidth()*.5f-640*scale,getHeight()*.5f-360*scale);
        c.scale(scale,scale);
        c.drawPath(segment,ink);
        c.rotate(180,640,360);
        c.drawPath(segment,ink);
        c.restore();
        if(elapsed>=IntroTiming.DURATION)return;
        if(elapsed>=IntroTiming.ARRIVE && elapsed<IntroTiming.LEAVE){
            if(!signalled){
                signalled=true;
                postDelayed(logo,Math.max(0,IntroTiming.ARRIVE+wait-actual));
            }
            postInvalidateDelayed(IntroTiming.LEAVE+IntroTiming.extraHold(wait)-actual);
        }else postInvalidateOnAnimation();
    }
}
