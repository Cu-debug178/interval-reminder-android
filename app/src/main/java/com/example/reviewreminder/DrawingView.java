package com.example.reviewreminder;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight freehand canvas used for optional connection sketches.
 *
 * Uses midpoint quadratic Bezier smoothing across both batched historical samples and live move
 * events (with constant pen width, round caps/joins, and single-pointer stroke tracking) so curves
 * stay smooth without polygonal corners.
 */
final class DrawingView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Path> strokes=new ArrayList<>();
    private final List<Integer> colors=new ArrayList<>();
    private Path current;
    private int ink=Theme.INK;
    private int activePointerId=MotionEvent.INVALID_POINTER_ID;
    private float lastX,lastY;
    private boolean moved;

    DrawingView(Context context){
        super(context);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(Theme.dp(context,5));
        paint.setColor(ink);
        setBackgroundColor(Color.WHITE);
        setContentDescription("连接图手绘区域");
    }
    void setInk(int color){ink=color;paint.setColor(color);}
    boolean hasStrokes(){return !strokes.isEmpty()||current!=null;}
    void undo(){if(strokes.isEmpty())return;strokes.remove(strokes.size()-1);colors.remove(colors.size()-1);invalidate();}
    void clear(){strokes.clear();colors.clear();current=null;activePointerId=MotionEvent.INVALID_POINTER_ID;invalidate();}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        for(int i=0;i<strokes.size();i++){paint.setColor(colors.get(i));canvas.drawPath(strokes.get(i),paint);}
        if(current!=null){paint.setColor(ink);canvas.drawPath(current,paint);}
    }

    /** Appends one sample using the previous point as control point and the midpoint as anchor. */
    private void appendSample(float x,float y){
        float dx=x-lastX,dy=y-lastY;
        if(dx*dx+dy*dy<1f)return;
        float midX=(lastX+x)*0.5f,midY=(lastY+y)*0.5f;
        current.quadTo(lastX,lastY,midX,midY);
        lastX=x;
        lastY=y;
        moved=true;
    }

    private void finishStroke(boolean click){
        if(current==null)return;
        if(!moved)current.lineTo(lastX+0.1f,lastY+0.1f);
        else current.lineTo(lastX,lastY);
        strokes.add(current);
        colors.add(ink);
        current=null;
        activePointerId=MotionEvent.INVALID_POINTER_ID;
        if(click)performClick();
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event){
        if(!isEnabled())return false;
        int action=event.getActionMasked();
        switch(action){
            case MotionEvent.ACTION_DOWN:
                activePointerId=event.getPointerId(0);
                lastX=event.getX();
                lastY=event.getY();
                moved=false;
                current=new Path();
                current.moveTo(lastX,lastY);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if(current==null||activePointerId==MotionEvent.INVALID_POINTER_ID)return true;
                int idx=event.findPointerIndex(activePointerId);
                if(idx<0)return true;
                // Consume batched high-rate touch samples before the latest point for silkier curves.
                for(int h=0,n=event.getHistorySize();h<n;h++){
                    appendSample(event.getHistoricalX(idx,h),event.getHistoricalY(idx,h));
                }
                appendSample(event.getX(idx),event.getY(idx));
                invalidate();
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                int lifted=event.getPointerId(event.getActionIndex());
                if(lifted==activePointerId)finishStroke(false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                finishStroke(action==MotionEvent.ACTION_UP);
                return true;
            default:return super.onTouchEvent(event);
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}
    Bitmap export(){
        int width=Math.max(1,getWidth()),height=Math.max(1,getHeight());Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(Color.WHITE);for(int i=0;i<strokes.size();i++){paint.setColor(colors.get(i));canvas.drawPath(strokes.get(i),paint);}return bitmap;
    }
}
