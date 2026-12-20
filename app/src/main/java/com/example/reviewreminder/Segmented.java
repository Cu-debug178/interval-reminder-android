package com.example.reviewreminder;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Segmented control: a sunk track with a white thumb that glides to the selected option.
 * Each option is a clickable TextView, so labels remain findable and accessible.
 * Total height is 48dp (42dp label row + 3dp top/bottom track padding) to meet the ≥48dp touch standard.
 */
final class Segmented extends FrameLayout {
    interface OnPick { void pick(int index); }
    private static final int TRACK_PAD_DP=3;
    private static final int LABEL_HEIGHT_DP=42;

    private final View thumb;
    private final LinearLayout labels;
    private final TextView[] items;
    private int selected;
    private OnPick onPick;

    Segmented(Context c,String[] options,int initial){
        super(c);
        int pad=Theme.dp(c,TRACK_PAD_DP);
        setPadding(pad,pad,pad,pad);
        setMinimumHeight(Theme.dp(c,Theme.TOUCH));
        setBackground(Theme.shape(c,Theme.SUNK,Theme.RADIUS_FIELD));
        // Concentric inner corner radius: outer RADIUS_FIELD (14dp) − track padding (3dp) = 11dp.
        // The thumb is a plain View with no intrinsic size, so a MATCH_PARENT height would make it take
        // whatever bound the parent hands down (View.getDefaultSize returns the AT_MOST size): on a page
        // shorter than the viewport, fillViewport re-measures the body with an exact height and the whole
        // control stretches to fill the screen, pushing everything after it out of view. Fixed height keeps
        // the track at its designed 48dp (42dp row + 3dp padding each side) on every screen size.
        thumb=new View(c);thumb.setBackground(Theme.shape(c,Theme.SURFACE,Theme.RADIUS_FIELD-TRACK_PAD_DP));thumb.setElevation(Theme.dp(c,1));
        addView(thumb,new FrameLayout.LayoutParams(0,Theme.dp(c,LABEL_HEIGHT_DP)));
        labels=new LinearLayout(c);labels.setOrientation(LinearLayout.HORIZONTAL);
        addView(labels,new FrameLayout.LayoutParams(-1,Theme.dp(c,LABEL_HEIGHT_DP)));
        labels.setElevation(Theme.dp(c,2)); // labels must draw above the elevated thumb
        items=new TextView[options.length];
        selected=Math.max(0,Math.min(options.length-1,initial));
        // Tighter side padding on 5-segment controls prevents 3-char Chinese labels from clipping at 360dp @ 1.3x.
        int sidePad=Theme.dp(c,options.length>=5?2:6);
        for(int i=0;i<options.length;i++){
            final int index=i;TextView t=new TextView(c);t.setText(options[i]);t.setGravity(Gravity.CENTER);t.setTextSize(Theme.CALLOUT_SIZE);t.setMaxLines(1);
            Theme.tnum(t);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);t.setPadding(sidePad,0,sidePad,0);
            t.setClickable(true);t.setFocusable(true);t.setOnTouchListener((view,event)->{
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){if(index!=selected)Feedback.press(view);}
                else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)Feedback.releasePress(view);
                return false;
            });
            t.setOnClickListener(v->{if(index!=selected){setSelected(index,true);Feedback.tick(v);if(onPick!=null)onPick.pick(index);}});
            items[i]=t;labels.addView(t,new LinearLayout.LayoutParams(0,-1,1));
        }
        paint();
    }

    void setOnPick(OnPick p){onPick=p;}
    int getSelected(){return selected;}
    /** Spinner-compatible alias. */
    int getSelectedItemPosition(){return selected;}

    void setSelected(int index,boolean animate){
        selected=Math.max(0,Math.min(items.length-1,index));paint();
        int w=labels.getWidth()/items.length;
        if(w==0)return;
        Motion.slideX(thumb,w*selected,animate);
    }

    private void paint(){
        for(int i=0;i<items.length;i++){boolean on=i==selected;items[i].setTextColor(on?Theme.INK:Theme.INK_2);items[i].setTypeface(on?Theme.MEDIUM:Theme.REGULAR);items[i].setSelected(on);}
    }

    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        super.onLayout(changed,l,t,r,b);
        int w=labels.getWidth()/Math.max(1,items.length);
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)thumb.getLayoutParams();
        if(p.width!=w){p.width=w;thumb.setLayoutParams(p);post(()->thumb.setTranslationX(w*selected));}
    }
}
