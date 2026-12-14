package com.example.reviewreminder;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * A row of small true-circle dots that shows where a task sits in its spaced-repetition plan:
 * filled = rounds done, ring = the round that is next, faint = rounds still ahead.
 * Also used (with total 5) to show a word's mastery.
 *
 * Page-control rule (DESIGN.md §5): dot rows are readable up to {@link #MAX_DOTS} (10). Callers
 * with >10 rounds should use {@link WordUi#stageProgress}; if StageDots is still constructed with
 * >10 rounds, it clamps to a compact 10-dot summary plus a numeric counter so it never overflows.
 */
final class StageDots extends View {
    static final int MAX_DOTS=10;

    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint;
    private final String overflowLabel;
    private final int total,done,visibleDots,filledDots;
    private final boolean alert,clamped;
    private boolean ringNext=true;
    private final float dot,gap,stroke,labelGap;
    private int onColor=Theme.PRIMARY,offColor=Theme.HAIRLINE;

    StageDots(Context c,int total,int done,boolean alert){
        super(c);
        this.total=Math.max(1,total);
        this.done=Math.max(0,Math.min(done,this.total));
        this.alert=alert;
        this.clamped=this.total>MAX_DOTS;
        this.visibleDots=clamped?MAX_DOTS:this.total;
        if(clamped){
            int mapped=Math.round(this.done*(float)MAX_DOTS/this.total);
            if(this.done>0&&mapped==0)mapped=1;
            if(this.done<this.total&&mapped>=MAX_DOTS)mapped=MAX_DOTS-1;
            this.filledDots=mapped;
        }else{
            this.filledDots=this.done;
        }
        float d=c.getResources().getDisplayMetrics().density;
        float sd=c.getResources().getDisplayMetrics().scaledDensity;
        dot=6*d;gap=5*d;stroke=1.4f*d;labelGap=8*d;
        if(clamped){
            textPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
            textPaint.setTypeface(Theme.MEDIUM);
            textPaint.setFontFeatureSettings("tnum");
            textPaint.setTextSize(Theme.CAPTION_SIZE*sd);
            textPaint.setColor(alert?Theme.DANGER:Theme.INK_2);
            overflowLabel=this.done+"/"+this.total;
        }else{
            textPaint=null;
            overflowLabel=null;
        }
        setContentDescription("进度 "+this.done+" / "+this.total);
    }
    StageDots ringNext(boolean on){ringNext=on;invalidate();return this;}
    StageDots color(int c){onColor=c;invalidate();return this;}
    StageDots offColor(int c){offColor=c;invalidate();return this;}

    @Override protected void onMeasure(int w,int h){
        float dotsW=visibleDots*dot+(visibleDots-1)*gap;
        float extraW=clamped?(labelGap+textPaint.measureText(overflowLabel)):0f;
        float contentH=dot;
        if(clamped){
            Paint.FontMetrics fm=textPaint.getFontMetrics();
            contentH=Math.max(contentH,fm.descent-fm.ascent);
        }
        int width=(int)Math.ceil(dotsW+extraW+getPaddingLeft()+getPaddingRight()+2);
        int height=(int)Math.ceil(contentH+getPaddingTop()+getPaddingBottom()+2);
        setMeasuredDimension(resolveSize(width,w),resolveSize(height,h));
    }

    @Override protected void onDraw(Canvas c){
        float r=dot/2,y=getHeight()/2f,x=getPaddingLeft()+r+1;
        for(int i=0;i<visibleDots;i++){
            if(i<filledDots){paint.setStyle(Paint.Style.FILL);paint.setColor(onColor);c.drawCircle(x,y,r,paint);}
            else if(i==filledDots&&ringNext&&done<total){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);paint.setColor(alert?Theme.DANGER:onColor);c.drawCircle(x,y,r-stroke/2,paint);}
            else {paint.setStyle(Paint.Style.FILL);paint.setColor(offColor);c.drawCircle(x,y,r,paint);}
            x+=dot+gap;
        }
        if(clamped){
            Paint.FontMetrics fm=textPaint.getFontMetrics();
            float tx=x-gap-r+labelGap;
            c.drawText(overflowLabel,tx,y-(fm.ascent+fm.descent)/2f,textPaint);
        }
    }
}
