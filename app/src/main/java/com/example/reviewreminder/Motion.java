package com.example.reviewreminder;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.provider.Settings;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import java.util.WeakHashMap;

/**
 * Restrained motion vocabulary. Everything is short (≤280 ms), eased with the standard
 * "emphasized decelerate" curve, and fully disabled by the in-app switch or the system
 * animator duration scale.
 */
final class Motion {
    private Motion() {}
    static final PathInterpolator EASE=new PathInterpolator(.2f,0,0,1);
    static final PathInterpolator EASE_OUT=new PathInterpolator(.05f,.7f,.1f,1);
    static final PathInterpolator EASE_IN=new PathInterpolator(.3f,0,.8f,.15f);
    /** Active shake animators keyed weakly by View so rapid retries cancel cleanly without drifting. */
    private static final WeakHashMap<View,ObjectAnimator> shakes=new WeakHashMap<>();

    static boolean enabled(Context c){return Store.prefs(c).getBoolean("motion",true)&&Settings.Global.getFloat(c.getContentResolver(),Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0;}

    /** Fade + small rise (direction 0) or horizontal slide (±1). */
    static void enter(View v){enter(v,0);}
    static void enter(View v,int direction){enter(v,direction,0);}
    static void enter(View v,int direction,int delay){
        v.animate().cancel();v.setAlpha(1);v.setTranslationX(0);v.setTranslationY(0);
        if(!enabled(v.getContext()))return;
        float d=v.getResources().getDisplayMetrics().density;v.setAlpha(0);
        if(direction==0)v.setTranslationY(8*d);else v.setTranslationX(direction*20*d);
        v.animate().alpha(1).translationX(0).translationY(0).setStartDelay(delay).setDuration(Theme.ENTER_MS).setInterpolator(EASE_OUT).withEndAction(null).start();
    }

    /** Children rise in one after another — used once per page render, capped so long pages stay fast. */
    static void stagger(ViewGroup parent){
        if(!enabled(parent.getContext()))return;
        int n=Math.min(parent.getChildCount(),10);
        for(int i=0;i<n;i++){View c=parent.getChildAt(i);if(c.getVisibility()!=View.VISIBLE)continue;enter(c,0,i*28);}
    }

    interface FloatConsumer { void accept(float value); }

    static void leave(View v,int direction,Runnable next){
        v.animate().withEndAction(null).cancel();
        if(!enabled(v.getContext())){next.run();return;}
        float d=v.getResources().getDisplayMetrics().density;
        v.animate().alpha(0).translationX(-direction*16*d).setStartDelay(0).setDuration(Theme.LEAVE_MS).setInterpolator(EASE_IN).withEndAction(next).start();
    }

    /** Downward dismissal used by the immersive flashcard swipe-down "忘记" gesture. */
    static void leaveDown(View v,Runnable next){leaveDown(v,0f,next);}
    /**
     * Downward dismissal with velocity handoff: when released with downward momentum, uses EASE_OUT
     * and scales duration to the remaining flight so the card continues smoothly instead of braking.
     */
    static void leaveDown(View v,float velocityYPx,Runnable next){
        v.animate().withEndAction(null).cancel();
        if(!enabled(v.getContext())){v.setTranslationY(0);v.setScaleX(1);v.setScaleY(1);v.setAlpha(1);next.run();return;}
        float d=v.getResources().getDisplayMetrics().density;
        float targetY=Math.max(v.getTranslationY()+96*d,140*d);
        float remaining=Math.max(0f,targetY-v.getTranslationY());
        boolean flung=velocityYPx>1f;
        int dur=flung?settleDuration(remaining,velocityYPx,100,Theme.LEAVE_MS+40):(Theme.LEAVE_MS+40);
        v.animate().alpha(0).translationY(targetY).scaleX(.95f).scaleY(.95f)
            .setStartDelay(0).setDuration(dur).setInterpolator(flung?EASE_OUT:EASE_IN).withEndAction(next).start();
    }

    /**
     * Asymptotic rubber-band damping (C1-continuous at offset=0 with derivative {@code initialSlope}).
     * Produces progressive resistance past a boundary or commit threshold without a hard wall.
     */
    static float rubberBand(float offset,float maxOffset,float initialSlope){
        if(offset<=0f||maxOffset<=0f||initialSlope<=0f)return 0f;
        float scaled=offset*initialSlope;
        return (maxOffset*scaled)/(maxOffset+scaled);
    }

    /** Exact inverse of {@link #rubberBand} so re-grabbing a mid-flight view resumes with zero jump. */
    static float inverseRubberBand(float damped,float maxOffset,float initialSlope){
        if(damped<=0f||maxOffset<=0f||initialSlope<=0f)return 0f;
        float clamped=Math.min(damped,maxOffset*0.98f);
        return (clamped*maxOffset)/(initialSlope*(maxOffset-clamped));
    }

    /**
     * Velocity-aware settle duration within [minMs, maxMs]. Faster release velocity toward the
     * target shortens flight time proportionally so velocity hands off naturally into EASE_OUT.
     */
    static int settleDuration(float distancePx,float velocityTowardTargetPx,int minMs,int maxMs){
        if(distancePx<=1f)return minMs;
        if(velocityTowardTargetPx<=1f)return maxMs;
        int ms=Math.round((distancePx/velocityTowardTargetPx)*1000f*1.45f);
        return Math.max(minMs,Math.min(maxMs,ms));
    }

    /**
     * Interruptible float animator for coupled multi-property gestures (e.g. Sheet panel + scrim).
     * {@code onEnd} only fires on normal completion, never when cancelled by a re-grab.
     */
    static ValueAnimator animateFloat(Context c,float from,float to,int durationMs,PathInterpolator interp,FloatConsumer onUpdate,Runnable onEnd){
        if(!enabled(c)){
            if(onUpdate!=null)onUpdate.accept(to);
            if(onEnd!=null)onEnd.run();
            return null;
        }
        ValueAnimator anim=ValueAnimator.ofFloat(from,to);
        anim.setDuration(Math.max(1,durationMs));
        anim.setInterpolator(interp==null?EASE_OUT:interp);
        if(onUpdate!=null)anim.addUpdateListener(a->onUpdate.accept((Float)a.getAnimatedValue()));
        if(onEnd!=null){
            final boolean[] canceled={false};
            anim.addListener(new AnimatorListenerAdapter(){
                @Override public void onAnimationCancel(Animator animation){canceled[0]=true;}
                @Override public void onAnimationEnd(Animator animation){if(!canceled[0])onEnd.run();}
            });
        }
        anim.start();
        return anim;
    }

    // ViewPropertyAnimator keeps the last start delay (enter()/stagger() set one), so every later
    // animate() chain below resets it to stay immediate.
    /** Immediate press-down squeeze (90ms) — starts on ACTION_DOWN. */
    static void pressDown(View v,float scale){
        if(v.isEnabled()&&enabled(v.getContext()))
            v.animate().scaleX(scale).scaleY(scale).setStartDelay(0).setDuration(Theme.PRESS_DOWN_MS).setInterpolator(EASE).start();
    }

    /** Release bounce back to 1.0 (210ms EASE_OUT), immediate when reduced motion is active. */
    static void pressUp(View v){
        if(enabled(v.getContext()))
            v.animate().scaleX(1).scaleY(1).setStartDelay(0).setDuration(Theme.PRESS_MS+60).setInterpolator(EASE_OUT).start();
        else{v.animate().cancel();v.setScaleX(1);v.setScaleY(1);}
    }

    /** Pressed state: ripple, a gentle 3% squeeze, and a haptic tick on finger down. */
    static void press(View v){press(v,.97f);}
    static void press(View v,float scale){
        if(!(v.getBackground() instanceof android.graphics.drawable.RippleDrawable))Theme.applyRipple(v,v.getBackground());
        v.setOnTouchListener((view,event)->{
            if(!view.isEnabled())return false;
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                Feedback.press(view);
                pressDown(view,scale);
            }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                Feedback.releasePress(view);
                pressUp(view);
            }
            return false;
        });
    }

    /** Returns a dragged view smoothly to rest (translationY=0, scale=1). */
    static void springBack(View v){springBack(v,0f);}
    static void springBack(View v,float velocityYPx){
        if(v==null)return;
        v.animate().withEndAction(null).cancel();
        if(!enabled(v.getContext())){v.setTranslationY(0);v.setScaleX(1);v.setScaleY(1);return;}
        float towardZero=v.getTranslationY()*velocityYPx<0f?Math.abs(velocityYPx):0f;
        int dur=settleDuration(Math.abs(v.getTranslationY()),towardZero,140,Theme.SPRING_BACK_MS);
        v.animate().translationY(0).scaleX(1).scaleY(1).setStartDelay(0).setDuration(dur).setInterpolator(EASE_OUT).withEndAction(null).start();
    }

    /** Returns a horizontally dragged view smoothly to rest (translationX=0, alpha=1). */
    static void springBackX(View v,float velocityXPx){
        if(v==null)return;
        v.animate().withEndAction(null).cancel();
        if(!enabled(v.getContext())){v.setTranslationX(0);v.setAlpha(1);return;}
        float towardZero=v.getTranslationX()*velocityXPx<0f?Math.abs(velocityXPx):0f;
        int dur=settleDuration(Math.abs(v.getTranslationX()),towardZero,140,Theme.SPRING_BACK_MS);
        v.animate().translationX(0).alpha(1).setStartDelay(0).setDuration(dur).setInterpolator(EASE_OUT).withEndAction(null).start();
    }

    /** Commits a horizontal drag by gliding the view out in the drag direction with velocity handoff. */
    static void swipeOutX(View v,float targetX,float velocityXPx,Runnable next){
        if(v==null)return;
        v.animate().withEndAction(null).cancel();
        if(!enabled(v.getContext())){v.setTranslationX(0);v.setAlpha(1);if(next!=null)next.run();return;}
        float delta=targetX-v.getTranslationX();
        float towardTarget=delta*velocityXPx>0f?Math.abs(velocityXPx):0f;
        int dur=settleDuration(Math.abs(delta),towardTarget,90,150);
        v.animate().translationX(targetX).alpha(0f).setStartDelay(0).setDuration(dur).setInterpolator(EASE_OUT).withEndAction(next).start();
    }

    /**
     * Stacked deck fly-out with velocity handoff: carries release horizontal velocity smoothly
     * off-screen with gentle tilt; falls back to crisp EASE when triggered by fallback buttons.
     */
    static void stackedFlyOut(View v,float targetX,float targetRot,float velocityXPx,Runnable next){
        if(v==null){if(next!=null)next.run();return;}
        v.animate().withEndAction(null).cancel();
        if(!enabled(v.getContext())){
            v.setTranslationX(0f);v.setTranslationY(0f);v.setRotation(0f);v.setAlpha(1f);
            if(next!=null)next.run();
            return;
        }
        float delta=targetX-v.getTranslationX();
        float towardTarget=delta*velocityXPx>0f?Math.abs(velocityXPx):0f;
        boolean flung=towardTarget>1f;
        int dur=flung?settleDuration(Math.abs(delta),towardTarget,110,190):180;
        v.animate().translationX(targetX).rotation(targetRot).alpha(0f)
            .setStartDelay(0).setDuration(dur).setInterpolator(flung?EASE_OUT:EASE)
            .withEndAction(next).start();
    }

    /**
     * Stacked card elastic rebound to rest (0,0,rot=0,scale=1): honors reverse flick velocity via
     * EASE_OUT and uses subtle 1.04f overshoot on gentle release; snaps immediately under reduced motion.
     */
    static void stackedRebound(View v,float velocityXPx){
        if(v==null)return;
        v.animate().withEndAction(null).cancel();
        if(!enabled(v.getContext())){
            v.setTranslationX(0f);v.setTranslationY(0f);v.setRotation(0f);v.setScaleX(1f);v.setScaleY(1f);
            return;
        }
        float curX=v.getTranslationX();
        float towardZero=curX*velocityXPx<0f?Math.abs(velocityXPx):0f;
        boolean flungBack=towardZero>Theme.dp(v.getContext(),240);
        int dur=settleDuration(Math.abs(curX),towardZero,150,220);
        android.animation.TimeInterpolator interp=flungBack?EASE_OUT:new android.view.animation.OvershootInterpolator(1.04f);
        v.animate().translationX(0f).translationY(0f).rotation(0f).scaleX(1f).scaleY(1f)
            .setStartDelay(0).setDuration(dur).setInterpolator(interp).withEndAction(null).start();
    }

    /** Promotes or restores a stacked deck background layer smoothly; snaps under reduced motion. */
    static void stackedLayerTo(View v,float scaleX,float transY,float alpha,int durMs){
        if(v==null)return;
        v.animate().withEndAction(null).cancel();
        if(!enabled(v.getContext())){
            v.setScaleX(scaleX);v.setTranslationY(transY);v.setAlpha(alpha);
            return;
        }
        v.animate().scaleX(scaleX).translationY(transY).alpha(alpha)
            .setStartDelay(0).setDuration(durMs).setInterpolator(EASE_OUT).withEndAction(null).start();
    }

    /** Promotes the newly revealed top card of a stacked deck from layer-1 resting geometry. */
    static void stackedEnter(View v){
        if(v==null)return;
        v.animate().withEndAction(null).cancel();
        if(!enabled(v.getContext())){v.setScaleX(1f);v.setTranslationY(0f);v.setAlpha(1f);return;}
        v.setScaleX(0.94f);
        v.setTranslationY(Theme.dp(v.getContext(),11));
        v.animate().scaleX(1f).translationY(0f).setStartDelay(0).setDuration(180).setInterpolator(EASE_OUT).withEndAction(null).start();
    }

    /** Short asymmetric fade-out with optional vertical drift (e.g. Notice dismiss, swipe cue). */
    static void fadeOut(View v,float offsetYDp,int durationMs,Runnable end){
        if(v==null)return;
        v.animate().cancel();
        if(!enabled(v.getContext())){v.setAlpha(0);if(end!=null)end.run();return;}
        float dy=offsetYDp==0f?0f:Theme.dp(v.getContext(),offsetYDp);
        v.animate().alpha(0f).translationY(dy).setStartDelay(0).setDuration(durationMs).setInterpolator(EASE_IN).withEndAction(end).start();
    }

    /** Gentle opacity fade-in (e.g. async photo thumbnail decode); instant under reduced motion. */
    static void fadeIn(View v){
        if(v==null)return;
        v.animate().cancel();
        if(!enabled(v.getContext())){v.setAlpha(1f);return;}
        v.setAlpha(0f);
        v.animate().alpha(1f).setStartDelay(0).setDuration(Theme.ENTER_MS-60).setInterpolator(EASE_OUT).withEndAction(null).start();
    }

    /** Softens an unselected option row to targetAlpha after an answer is chosen. */
    static void dim(View v,float targetAlpha){
        if(v==null)return;
        v.animate().cancel();
        if(!enabled(v.getContext())){v.setAlpha(targetAlpha);return;}
        v.animate().alpha(targetAlpha).setStartDelay(0).setDuration(Theme.ENTER_MS).setInterpolator(EASE).withEndAction(null).start();
    }

    /** Slides a thumb or indicator horizontally to targetX; jumps immediately under reduced motion. */
    static void slideX(View v,float targetX,boolean animate){
        if(v==null)return;
        if(animate&&enabled(v.getContext()))
            v.animate().translationX(targetX).setStartDelay(0).setDuration(Theme.ENTER_MS).setInterpolator(EASE).withEndAction(null).start();
        else{v.animate().cancel();v.setTranslationX(targetX);}
    }

    /** Gentle horizontal error shake (260ms) used for inline field validation failures. */
    static void shake(View v){
        if(v==null||!enabled(v.getContext()))return;
        ObjectAnimator prev=shakes.remove(v);
        if(prev!=null)prev.cancel();
        v.setTranslationX(0f);
        float d=v.getResources().getDisplayMetrics().density;
        ObjectAnimator anim=ObjectAnimator.ofFloat(v,View.TRANSLATION_X,0f,-6f*d,5f*d,-3f*d,0f);
        anim.setDuration(Theme.SHAKE_MS);
        anim.setInterpolator(EASE);
        shakes.put(v,anim);
        anim.start();
    }

    /**
     * Animated bounds/fade for small-subtree layout changes (expand, collapse, row insert/remove).
     * Never target a full-page scroll container: Android TransitionManager smoothly interrupts
     * an in-flight transition on the same subtree, and reduced-motion calls endTransitions to
     * guarantee zero lingering state.
     */
    static void layout(ViewGroup parent){
        if(parent==null)return;
        if(!enabled(parent.getContext())){TransitionManager.endTransitions(parent);return;}
        TransitionSet t=new TransitionSet().setOrdering(TransitionSet.ORDERING_TOGETHER).addTransition(new ChangeBounds()).addTransition(new Fade());
        t.setDuration(Theme.ENTER_MS-20).setInterpolator(EASE);
        TransitionManager.beginDelayedTransition(parent,t);
    }

    /** Rotates a chevron to show expanded/collapsed state; interrupts cleanly from current angle. */
    static void rotate(View v,float degrees){
        if(v==null)return;
        v.animate().cancel();
        if(enabled(v.getContext()))v.animate().rotation(degrees).setStartDelay(0).setDuration(Theme.ENTER_MS).setInterpolator(EASE).withEndAction(null).start();
        else v.setRotation(degrees);
    }

    /**
     * Bottom navigation selected-pill reveal/hide: starts at scaleX 0.95 (never from 0) with
     * asymmetric timing (enter 240ms EASE_OUT, leave 120ms EASE_IN) and immediate reduced-motion snap.
     */
    static void navPill(View pill,boolean on,boolean animate){
        if(pill==null)return;
        pill.animate().cancel();
        boolean motion=animate&&enabled(pill.getContext());
        if(on){
            if(motion&&pill.getAlpha()<1f){
                pill.setScaleX(.95f);pill.setAlpha(0f);
                pill.animate().alpha(1f).scaleX(1f).setStartDelay(0).setDuration(Theme.ENTER_MS).setInterpolator(EASE_OUT).withEndAction(null).start();
            }else{pill.setAlpha(1f);pill.setScaleX(1f);}
        }else if(motion&&pill.getAlpha()>0f){
            pill.animate().alpha(0f).scaleX(.95f).setStartDelay(0).setDuration(Theme.LEAVE_MS).setInterpolator(EASE_IN).withEndAction(null).start();
        }else{pill.setAlpha(0f);pill.setScaleX(1f);}
    }

    /**
     * Spring-physics driver for the floating liquid-glass tab bar's sliding lens.
     *
     * Integrates a slightly underdamped 2nd-order spring (stiffness 360, damping 25.5, zeta ~0.67)
     * on Choreographer vsync frames so tab switches stretch organically with velocity, gently
     * overshoot, and settle without rigid linear gliding. Interrupting mid-flight keeps live
     * position and velocity; reduced-motion snaps immediately to rest with zero frames.
     */
    static final class SpringLens implements Choreographer.FrameCallback {
        private static final float STIFFNESS=360f;
        private static final float DAMPING=25.5f;
        private static final float MAX_STRETCH=0.15f;
        private static final float PRESS_SWELL=0.045f;

        private final View lens;
        private float x,vx,targetX;
        private float stretch,swell,targetSwell;
        private boolean running,dragging;
        private long lastFrameNanos;

        SpringLens(View lens){this.lens=lens;}

        /** Snaps immediately (used on initial layout, resize, or reduced motion). */
        void snapTo(float px){
            cancel();
            dragging=false;
            x=targetX=px;
            vx=0f;
            stretch=0f;
            swell=targetSwell=0f;
            apply();
        }

        /** Moves the lens to {@code px} via spring physics, preserving live velocity if interrupted. */
        void animateTo(float px,boolean animate){
            dragging=false;
            targetX=px;
            if(!animate||!enabled(lens.getContext())){
                snapTo(px);
                return;
            }
            start();
        }

        /** Releases a horizontal drag into the target slot, handing off finger velocity into the spring. */
        void flingTo(float px,float velocityXPx){
            dragging=false;
            targetX=px;
            targetSwell=0f;
            if(!enabled(lens.getContext())){
                snapTo(px);
                return;
            }
            float maxV=Theme.dp(lens.getContext(),2200);
            vx=Math.max(-maxV,Math.min(maxV,velocityXPx));
            start();
        }

        /** Direct 1:1 follow during an active horizontal scrub across the floating tab bar. */
        void dragTo(float px,float instantVx){
            dragging=true;
            cancel();
            x=targetX=px;
            float density=lens.getResources().getDisplayMetrics().density;
            float speedDp=Math.abs(instantVx)/Math.max(1f,density);
            stretch=Math.min(MAX_STRETCH*0.75f,speedDp/2800f);
            swell=targetSwell=1f;
            apply();
        }

        /** Subtle liquid glass magnification swell on press down; eases back on release. */
        void setPressed(boolean pressed){
            if(dragging)return;
            targetSwell=pressed?1f:0f;
            if(!enabled(lens.getContext())){
                swell=0f;
                apply();
                return;
            }
            start();
        }

        float currentX(){return x;}

        void cancel(){
            if(running){
                Choreographer.getInstance().removeFrameCallback(this);
                running=false;
            }
            lastFrameNanos=0L;
        }

        private void start(){
            if(running)return;
            running=true;
            lastFrameNanos=0L;
            Choreographer.getInstance().postFrameCallback(this);
        }

        @Override public void doFrame(long frameTimeNanos){
            if(!running)return;
            if(!lens.isAttachedToWindow()){
                cancel();
                return;
            }
            float dt=lastFrameNanos==0L?(1f/60f):((frameTimeNanos-lastFrameNanos)/1_000_000_000f);
            lastFrameNanos=frameTimeNanos;
            dt=Math.max(0.001f,Math.min(0.032f,dt));

            // Two semi-implicit Euler sub-steps keep spring integration stable even on 30fps frames.
            float subDt=dt*0.5f;
            for(int s=0;s<2;s++){
                float force=STIFFNESS*(targetX-x)-DAMPING*vx;
                vx+=force*subDt;
                x+=vx*subDt;
            }

            float density=lens.getResources().getDisplayMetrics().density;
            float speedDp=Math.abs(vx)/Math.max(1f,density);
            float desiredStretch=Math.min(MAX_STRETCH,speedDp/2200f);
            float stretchLerp=Math.min(1f,dt*26f);
            stretch+=(desiredStretch-stretch)*stretchLerp;

            float swellLerp=Math.min(1f,dt*22f);
            swell+=(targetSwell-swell)*swellLerp;

            boolean posSettled=Math.abs(targetX-x)<0.25f&&Math.abs(vx)<2.5f;
            boolean scaleSettled=stretch<0.0015f&&Math.abs(targetSwell-swell)<0.003f;
            if(posSettled&&scaleSettled){
                x=targetX;
                vx=0f;
                stretch=0f;
                swell=targetSwell;
                apply();
                cancel();
                return;
            }

            apply();
            Choreographer.getInstance().postFrameCallback(this);
        }

        private void apply(){
            lens.setTranslationX(x);
            float p=swell*PRESS_SWELL;
            lens.setScaleX(1f+stretch+p);
            lens.setScaleY(1f-stretch*0.32f+p*0.85f);
        }
    }

    /** Counts a number up for statistics; enforces tabular figures and respects reduced motion. */
    static void count(android.widget.TextView t,int to,String suffix){
        Theme.tnum(t);
        if(!enabled(t.getContext())||to<=0){t.setText(to+suffix);return;}
        ValueAnimator a=ValueAnimator.ofInt(0,to);a.setDuration(Math.min(700,260+to*12));a.setInterpolator(EASE_OUT);a.addUpdateListener(x->t.setText(x.getAnimatedValue()+suffix));a.start();
    }

    static void open(Activity a,android.content.Intent intent){a.startActivity(intent);if(enabled(a))a.overridePendingTransition(R.anim.page_in,R.anim.page_out);else a.overridePendingTransition(0,0);}
    /**
     * Forward step that replaces the current screen (review → spelling → example). finish() on a
     * ScreenActivity issues the "back" transition, so the forward one is applied after it and wins.
     */
    static void replace(Activity a,android.content.Intent intent){a.startActivity(intent);a.finish();if(enabled(a))a.overridePendingTransition(R.anim.page_in,R.anim.page_out);else a.overridePendingTransition(0,0);}
    static void close(Activity a){if(enabled(a))a.overridePendingTransition(R.anim.page_return,R.anim.page_close);else a.overridePendingTransition(0,0);}
}
