package com.example.reviewreminder;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

/**
 * Bottom sheet that replaces stock AlertDialogs everywhere: menus, confirmations, pickers and
 * small forms share one shape, one type scale and one motion.
 *
 * <pre>
 * new Sheet(activity).title("删除任务？").message("…")
 *     .secondary("保留",null).danger("删除",()->delete(id)).show();
 * new Sheet(activity).title("更多").item(R.drawable.ic_pencil,"编辑这张卡",()->edit()).show();
 * </pre>
 */
final class Sheet {
    interface Check { boolean ok(); }
    interface OnPick { void pick(int index); }

    final Activity a;
    final Dialog dialog;
    final LinearLayout panel;
    /** Custom content goes here (between the header and the buttons). */
    final LinearLayout body;
    private final LinearLayout header,list,buttons;
    private final ScrollView scroll;
    private final MaxHeight sheetView;
    private final Scrim root;
    private TextView titleView,messageView;
    private Button primary,secondary;
    private boolean stacked;
    /** Sheets currently on screen; a sheet opened over another one skips the second dim layer. */
    private static final java.util.Map<Sheet,Boolean> open=new java.util.WeakHashMap<>();
    private Runnable userDismiss;
    /** Mirrors the platform's cancelable / close-on-touch-outside pair (the window is full screen, so
     *  Dialog itself never sees an "outside" touch; the scrim below handles it). */
    private boolean cancelable=true,closeOnTouchOutside;
    private static float defaultDim(){return Theme.DARK?.54f:.32f;}
    private float baseDim=defaultDim(),lastDim=defaultDim();
    private ValueAnimator dragAnim;
    private boolean dismissing;

    Sheet(Activity a){
        this.a=a;
        dialog=new Dialog(a,Theme.DARK?R.style.SheetDialog_Dark:R.style.SheetDialog){
            @Override public void setCancelable(boolean c){super.setCancelable(c);cancelable=c;}
            // Same rule as Dialog: asking to close on outside touch also makes the dialog cancelable.
            @Override public void setCanceledOnTouchOutside(boolean c){super.setCanceledOnTouchOutside(c);closeOnTouchOutside=c;if(c)cancelable=true;}
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Theme.topRounded(a,Theme.SURFACE,Theme.RADIUS_SHEET));
        final int baseBottomPad=dp(12);
        panel.setPadding(0,dp(8),0,baseBottomPad);
        View handle=new View(a);handle.setBackground(Theme.shape(a,Theme.HAIRLINE,2));
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(36),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;hp.bottomMargin=dp(8);panel.addView(handle,hp);
        header=col();header.setPadding(dp(24),dp(12),dp(24),dp(4));header.setVisibility(View.GONE);panel.addView(header);
        scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout inner=col();
        body=col();body.setPadding(dp(24),dp(8),dp(24),0);body.setVisibility(View.GONE);inner.addView(body);
        list=col();list.setPadding(dp(8),dp(4),dp(8),0);list.setVisibility(View.GONE);inner.addView(list);
        scroll.addView(inner);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        buttons=new LinearLayout(a);buttons.setOrientation(LinearLayout.HORIZONTAL);buttons.setPadding(dp(24),dp(16),dp(24),dp(4));buttons.setVisibility(View.GONE);panel.addView(buttons);
        // Full-screen, non-floating window: the panel sits flush on the navigation bar (painted the
        // sheet's white) instead of stopping above it, and is capped at a readable width on tablets.
        // Weighted scroll would collapse in WRAP_CONTENT; a max-height wrapper keeps long sheets scrollable.
        sheetView=new MaxHeight(a,panel);
        root=new Scrim(a,sheetView);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            int bottomInset=insets.getSystemWindowInsetBottom();
            panel.setPadding(0,dp(8),0,baseBottomPad+bottomInset);
            return insets;
        });
        float widthDp=a.getResources().getDisplayMetrics().widthPixels/a.getResources().getDisplayMetrics().density;
        root.addView(sheetView,new FrameLayout.LayoutParams(widthDp>600?dp(600):ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL));
        dialog.setContentView(root);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d->{
            cancelDragAnim();
            root.recycleTracker();
            dismissing=false;
            open.remove(this);
            if(userDismiss!=null)userDismiss.run();
        });
        Window w=dialog.getWindow();
        if(w!=null){
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);
            w.setGravity(Gravity.BOTTOM);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(defaultDim());
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            if(!Motion.enabled(a))w.setWindowAnimations(0);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.TRANSPARENT);
            if(android.os.Build.VERSION.SDK_INT>=26)w.setNavigationBarColor(Theme.SURFACE);
            int flags=Theme.DARK?0:(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(android.os.Build.VERSION.SDK_INT>=26?0x10:0));
            w.getDecorView().setSystemUiVisibility(flags);
            if(android.os.Build.VERSION.SDK_INT>=29)w.getDecorView().setForceDarkAllowed(false);
        }
    }

    private void cancelDragAnim(){
        if(dragAnim!=null){dragAnim.cancel();dragAnim=null;}
    }

    /** Updates window dim in sync with panel drag; throttles sub-percent updates to avoid binder churn. */
    private void updateDim(float factor){
        if(baseDim<=0f)return;
        float clamped=Math.max(0f,Math.min(1f,factor));
        float target=baseDim*clamped;
        if(Math.abs(target-lastDim)<0.004f&&clamped>0f&&clamped<1f)return;
        lastDim=target;
        Window w=dialog.getWindow();
        if(w!=null&&dialog.isShowing())w.setDimAmount(target);
    }

    private void applyDragOffset(float transY){
        boolean hadApron=sheetView.getTranslationY()<0f;
        sheetView.setTranslationY(transY);
        if(transY<0f||hadApron)root.invalidate();
        float panelH=Math.max(dp(120),sheetView.getHeight());
        float progress=Math.max(0f,Math.min(1f,transY/panelH));
        updateDim(1f-progress);
    }

    private static boolean hasInput(View v){
        if(v==null||v.getVisibility()!=View.VISIBLE)return false;
        if(v instanceof EditText||v instanceof SeekBar||v instanceof NumberPicker)return true;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)if(hasInput(g.getChildAt(i)))return true;
        }
        return false;
    }

    private boolean isScrollable(){return scroll.canScrollVertically(-1)||scroll.canScrollVertically(1);}

    /** Top drag hot zone: at least 48dp touch target, expanding to cover visible header copy. */
    private int topDragZoneHeight(){
        int floor=dp(Theme.TOUCH);
        int headerBottom=header.getVisibility()==View.VISIBLE?header.getBottom():0;
        return Math.max(floor,headerBottom);
    }

    private void hideKeyboard(){
        View focus=dialog.getCurrentFocus();
        if(focus==null)focus=panel;
        InputMethodManager imm=(InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if(imm!=null&&focus.getWindowToken()!=null)imm.hideSoftInputFromWindow(focus.getWindowToken(),0);
    }

    /**
     * Full-window stationary layer around the panel. Handles two gestures in stationary coordinates
     * (so VelocityTracker never suffers feedback drift while {@code sheetView} translates):
     *   1. Outside tap cancels the sheet when allowed.
     *   2. Vertical drag on the sheet translates 1:1 downward (fading scrim in sync), rubber-bands
     *      upward with a seamless white bottom apron, and dismisses by >1/3 height or downward flick.
     * Sheets containing inputs or scrollable overflow restrict drag start to the top handle/header
     * zone so dragging never fights text editing or scrolling. Deliberately not "clickable", so it
     * adds no accessibility node and no ripple.
     */
    private final class Scrim extends FrameLayout {
        private final View sheetView;
        private final int slop;
        private final float flingVelocity,upRubberMax;
        private final Paint apronPaint=new Paint();
        private boolean downOutside,canDragFromDown,dragging,crossedThreshold;
        private int activePointerId=MotionEvent.INVALID_POINTER_ID;
        private float downX,downY,dragOriginY,startTransY;
        private VelocityTracker tracker;

        Scrim(Activity a,View sheetView){
            super(a);
            this.sheetView=sheetView;
            slop=ViewConfiguration.get(a).getScaledTouchSlop();
            flingVelocity=dp(650);
            upRubberMax=dp(28);
            apronPaint.setColor(Theme.SURFACE);
            apronPaint.setStyle(Paint.Style.FILL);
        }

        private boolean outside(MotionEvent e){
            float top=sheetView.getTop()+sheetView.getTranslationY();
            return e.getY()<top||e.getX()<sheetView.getLeft()||e.getX()>=sheetView.getRight();
        }

        void recycleTracker(){
            if(tracker!=null){tracker.recycle();tracker=null;}
        }

        private void beginGesture(MotionEvent e){
            downOutside=outside(e);
            dragging=false;
            crossedThreshold=false;
            canDragFromDown=false;
            activePointerId=MotionEvent.INVALID_POINTER_ID;
            recycleTracker();
            if(downOutside)return;
            // Interrupt any in-flight spring-back or dismiss settle so the user catches the sheet at its current Y.
            if(dragAnim!=null&&dragAnim.isRunning()){
                cancelDragAnim();
                dismissing=false;
            }
            activePointerId=e.getPointerId(0);
            downX=e.getX();
            downY=e.getY();
            startTransY=sheetView.getTranslationY();
            float localY=downY-(sheetView.getTop()+startTransY);
            boolean restricted=hasInput(panel)||isScrollable();
            canDragFromDown=cancelable&&(!restricted||localY<=topDragZoneHeight()||startTransY>1f);
            if(canDragFromDown){
                tracker=VelocityTracker.obtain();
                tracker.addMovement(e);
            }
            if(canDragFromDown&&startTransY>1f){
                dragging=true;
                dragOriginY=downY;
                float panelH=Math.max(dp(120),sheetView.getHeight());
                crossedThreshold=startTransY>panelH/3f;
            }
        }

        private boolean tryStartDrag(MotionEvent e){
            if(downOutside||!canDragFromDown||activePointerId==MotionEvent.INVALID_POINTER_ID)return false;
            int idx=e.findPointerIndex(activePointerId);
            if(idx<0)return false;
            if(tracker!=null)tracker.addMovement(e);
            float dx=e.getX(idx)-downX,dy=e.getY(idx)-downY;
            // Let horizontal child controls (chips scroller, Segmented) win when motion is predominantly horizontal.
            if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)){canDragFromDown=false;return false;}
            if(Math.abs(dy)>slop&&Math.abs(dy)>Math.abs(dx)*1.2f){
                dragging=true;
                dragOriginY=e.getY(idx);
                return true;
            }
            return false;
        }

        private void springBack(float vy){
            dragging=false;
            crossedThreshold=false;
            activePointerId=MotionEvent.INVALID_POINTER_ID;
            recycleTracker();
            float cur=sheetView.getTranslationY();
            if(Math.abs(cur)<0.5f){applyDragOffset(0f);return;}
            float towardZero=cur*vy<0f?Math.abs(vy):0f;
            int dur=Motion.settleDuration(Math.abs(cur),towardZero,140,Theme.SPRING_BACK_MS);
            dragAnim=Motion.animateFloat(a,cur,0f,dur,Motion.EASE_OUT,Sheet.this::applyDragOffset,()->dragAnim=null);
        }

        private void finishDrag(boolean up){
            float vy=0f;
            if(tracker!=null&&activePointerId!=MotionEvent.INVALID_POINTER_ID){
                tracker.computeCurrentVelocity(1000);
                vy=tracker.getYVelocity(activePointerId);
            }
            recycleTracker();
            dragging=false;
            crossedThreshold=false;
            activePointerId=MotionEvent.INVALID_POINTER_ID;
            float transY=sheetView.getTranslationY();
            float panelH=Math.max(dp(120),sheetView.getHeight());
            boolean flingDown=vy>=flingVelocity&&transY>dp(12);
            boolean flungUp=vy<=-flingVelocity;
            boolean shouldDismiss=up&&cancelable&&!flungUp&&(transY>panelH/3f||flingDown);
            if(shouldDismiss){
                hideKeyboard();
                dismissing=true;
                int dur=Motion.settleDuration(Math.max(0f,panelH-transY),Math.max(0f,vy),110,220);
                dragAnim=Motion.animateFloat(a,transY,panelH,dur,Motion.EASE_OUT,Sheet.this::applyDragOffset,()->{
                    dragAnim=null;
                    if(!dismissing)return;
                    // Clear dialog window exit anim so dialog.cancel() does not replay sheet_out after drag-out.
                    Window w=dialog.getWindow();
                    if(w!=null)w.setWindowAnimations(0);
                    dialog.cancel();
                });
            }else{
                springBack(vy);
            }
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                beginGesture(e);
                return dragging;
            }
            if(action==MotionEvent.ACTION_POINTER_DOWN){
                canDragFromDown=false;
                if(dragging)springBack(0f);
                return false;
            }
            if(action==MotionEvent.ACTION_MOVE){
                return dragging||tryStartDrag(e);
            }
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                recycleTracker();
                activePointerId=MotionEvent.INVALID_POINTER_ID;
                canDragFromDown=false;
                return false;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                // beginGesture already ran in onInterceptTouchEvent when down started inside or outside.
                return true;
            }
            if(action==MotionEvent.ACTION_POINTER_DOWN){
                canDragFromDown=false;
                if(dragging)springBack(0f);
                return true;
            }
            if(action==MotionEvent.ACTION_MOVE){
                if(downOutside)return true;
                boolean tracked=false;
                if(!dragging){
                    if(!tryStartDrag(e))return true;
                    tracked=true;
                }
                int idx=e.findPointerIndex(activePointerId);
                if(idx<0){springBack(0f);return true;}
                if(!tracked&&tracker!=null)tracker.addMovement(e);
                float rawY=startTransY+(e.getY(idx)-dragOriginY);
                float transY=rawY>=0f?rawY:-Motion.rubberBand(-rawY,upRubberMax,.35f);
                applyDragOffset(transY);
                float panelH=Math.max(dp(120),sheetView.getHeight());
                boolean nowOver=transY>panelH/3f;
                if(nowOver!=crossedThreshold){
                    crossedThreshold=nowOver;
                    if(nowOver)Feedback.tick(sheetView);
                }
                return true;
            }
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                if(dragging){
                    finishDrag(action==MotionEvent.ACTION_UP);
                    return true;
                }
                recycleTracker();
                activePointerId=MotionEvent.INVALID_POINTER_ID;
                if(action==MotionEvent.ACTION_UP&&downOutside&&outside(e)&&cancelable&&closeOnTouchOutside){
                    dialog.cancel();
                }
                downOutside=false;
                canDragFromDown=false;
                return true;
            }
            return true;
        }

        @Override protected void dispatchDraw(Canvas canvas){
            super.dispatchDraw(canvas);
            // Seamless white bottom apron while rubber-banding upward so no dark slit peeks under the sheet.
            float ty=sheetView.getTranslationY();
            if(ty<0f){
                float top=sheetView.getBottom()+ty-1f;
                canvas.drawRect(sheetView.getLeft(),top,sheetView.getRight(),getHeight(),apronPaint);
            }
        }
    }

    private int dp(float n){return Theme.dp(a,n);}
    private LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}

    Sheet title(String value){
        if(titleView==null){titleView=new TextView(a);Theme.style(titleView,Theme.T_HEADLINE);titleView.setTextSize(19);header.addView(titleView,0);}
        titleView.setText(value);header.setVisibility(View.VISIBLE);return this;
    }
    Sheet message(String value){
        if(messageView==null){messageView=new TextView(a);Theme.style(messageView,Theme.T_CALLOUT);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(6);header.addView(messageView,p);}
        messageView.setText(value);header.setVisibility(View.VISIBLE);return this;
    }
    TextView titleView(){return titleView;}

    /** Custom content (forms, pickers). */
    Sheet content(View v){body.addView(v,new LinearLayout.LayoutParams(-1,-2));body.setVisibility(View.VISIBLE);return this;}
    Sheet clearContent(){body.removeAllViews();return this;}

    /** Menu row; tapping dismisses the sheet, then runs the action. */
    Sheet item(int icon,String label,Runnable action){return addItem(icon,label,null,false,false,action);}
    Sheet item(String label,Runnable action){return addItem(0,label,null,false,false,action);}
    Sheet item(int icon,String label,String detail,Runnable action){return addItem(icon,label,detail,false,false,action);}
    Sheet dangerItem(int icon,String label,Runnable action){return addItem(icon,label,null,true,false,action);}

    private Sheet addItem(int icon,String label,String detail,boolean danger,boolean checked,Runnable action){
        LinearLayout r=new LinearLayout(a);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(52));r.setPadding(dp(16),dp(10),dp(16),dp(10));
        int fg=danger?Theme.DANGER:Theme.INK;
        if(icon!=0){ImageView i=new ImageView(a);i.setImageResource(icon);i.setImageTintList(android.content.res.ColorStateList.valueOf(danger?Theme.DANGER:Theme.INK_2));LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(22),dp(22));ip.rightMargin=dp(16);r.addView(i,ip);}
        LinearLayout copy=col();TextView t=new TextView(a);t.setText(label);Theme.style(t,Theme.T_BODY);t.setTextSize(16);t.setTextColor(fg);copy.addView(t);
        if(detail!=null&&!detail.isEmpty()){TextView d=new TextView(a);d.setText(detail);Theme.style(d,Theme.T_CAPTION);d.setTextColor(Theme.INK_2);copy.addView(d);}
        r.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        if(checked){ImageView c=new ImageView(a);c.setImageResource(R.drawable.ic_check);c.setImageTintList(android.content.res.ColorStateList.valueOf(Theme.ACCENT_TEXT));r.addView(c,new LinearLayout.LayoutParams(dp(20),dp(20)));t.setTextColor(Theme.ACCENT_TEXT);t.setTypeface(Theme.MEDIUM);}
        r.setClickable(true);r.setFocusable(true);
        r.setBackground(Theme.shape(a,Color.TRANSPARENT,Theme.RADIUS_FIELD));Theme.applyRipple(r,r.getBackground(),Theme.RIPPLE_LIGHT);Motion.press(r,.985f);
        r.setOnClickListener(v->{dialog.dismiss();if(action!=null)action.run();});
        list.addView(r,new LinearLayout.LayoutParams(-1,-2));list.setVisibility(View.VISIBLE);return this;
    }

    /** Single-choice list with a check on the current option. */
    Sheet choices(String[] options,int selected,OnPick pick){
        for(int i=0;i<options.length;i++){final int index=i;addItem(0,options[i],null,false,i==selected,()->pick.pick(index));}
        return this;
    }

    /** Filled primary action; dismisses then runs. */
    Sheet primary(String label,Runnable action){return primaryIf(label,()->{if(action!=null)action.run();return true;});}
    /** Filled primary action that stays open when {@code check} returns false (validation). */
    Sheet primaryIf(String label,Check check){primary=addButton(label,Theme.PRIMARY,Theme.ON_PRIMARY,Theme.RIPPLE_DARK,check,true);return this;}
    /** Destructive filled action. */
    Sheet danger(String label,Runnable action){primary=addButton(label,Theme.DANGER,Theme.ON_PRIMARY,Theme.RIPPLE_DARK,()->{if(action!=null)action.run();return true;},true);return this;}
    /** Quiet action (cancel / keep / back); null action simply closes. */
    Sheet secondary(String label,Runnable action){return secondaryIf(label,()->{if(action!=null)action.run();return true;});}
    Sheet secondaryIf(String label,Check check){secondary=addButton(label,Theme.SUNK,Theme.INK,Theme.RIPPLE_LIGHT,check,false);return this;}
    /** Stack buttons vertically (long labels). Call before adding buttons. */
    Sheet stacked(){stacked=true;buttons.setOrientation(LinearLayout.VERTICAL);return this;}

    Button primaryButton(){return primary;}
    Button secondaryButton(){return secondary;}

    private Button addButton(String label,int fill,int fg,int ripple,Check check,boolean isPrimary){
        WordUi.Btn b=new WordUi.Btn(a);b.setText(label);b.setAllCaps(false);b.setTextSize(16);b.setTypeface(Theme.MEDIUM);b.setTextColor(fg);b.setGravity(Gravity.CENTER);b.setMaxLines(1);b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setMinHeight(dp(Theme.BUTTON_HEIGHT));b.setMinimumHeight(dp(Theme.BUTTON_HEIGHT));b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(12),0,dp(12),0);b.setStateListAnimator(null);b.setElevation(0);
        Theme.applyRipple(b,Theme.shape(a,fill,Theme.RADIUS_BUTTON),ripple);
        b.setOnClickListener(v->{if(check==null||check.ok())dialog.dismiss();});
        Motion.press(b);
        LinearLayout.LayoutParams p=stacked?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1);
        if(stacked){if(buttons.getChildCount()>0)p.topMargin=dp(8);}
        else if(buttons.getChildCount()>0)p.leftMargin=dp(10);
        // Secondary sits left (or below when stacked), primary right (or on top).
        if(!stacked&&!isPrimary){buttons.addView(b,0,p);if(buttons.getChildCount()>1){((LinearLayout.LayoutParams)buttons.getChildAt(1).getLayoutParams()).leftMargin=dp(10);p.leftMargin=0;}}
        else if(stacked&&isPrimary){buttons.addView(b,0,p);if(buttons.getChildCount()>1){((LinearLayout.LayoutParams)buttons.getChildAt(1).getLayoutParams()).topMargin=dp(8);p.topMargin=0;}}
        else buttons.addView(b,p);
        buttons.setVisibility(View.VISIBLE);return b;
    }

    Sheet cancelable(boolean on){dialog.setCancelable(on);dialog.setCanceledOnTouchOutside(on);return this;}
    Sheet onDismiss(Runnable r){userDismiss=r;return this;}
    Sheet show(){
        if(a.isFinishing()||a.isDestroyed())return this;
        if(!dialog.isShowing()){
            cancelDragAnim();
            dismissing=false;
            sheetView.setTranslationY(0f);
            boolean nested=false;
            for(Sheet s:open.keySet())if(s!=this&&s.a==a&&s.isShowing()){nested=true;break;}
            baseDim=nested?0f:defaultDim();
            lastDim=baseDim;
            Window w=dialog.getWindow();
            if(w!=null){
                w.setDimAmount(baseDim);
                w.setWindowAnimations(Motion.enabled(a)?R.style.SheetAnimation:0);
            }
            dialog.show();
            if(dialog.isShowing())open.put(this,Boolean.TRUE);
        }else dialog.show();
        return this;
    }
    void dismiss(){try{if(dialog.isShowing())dialog.dismiss();}catch(Exception ignored){}open.remove(this);}
    boolean isShowing(){return dialog.isShowing();}

    /** Safely dismisses any open sheets belonging to {@code a} so theme/config changes never leak windows. */
    static void dismissAllFor(Activity a){
        if(a==null)return;
        java.util.List<Sheet> targets=new java.util.ArrayList<>();
        for(Sheet s:open.keySet())if(s!=null&&s.a==a)targets.add(s);
        for(Sheet s:targets)s.dismiss();
    }

    /** Convenience: single-choice picker. */
    static Sheet pick(Activity a,String title,String[] options,int selected,OnPick pick){return new Sheet(a).title(title).choices(options,selected,pick).show();}
    /** Convenience: confirmation with a quiet cancel and a primary (or destructive) action. */
    static Sheet confirm(Activity a,String title,String message,String cancel,String ok,boolean destructive,Runnable action){
        Sheet s=new Sheet(a).title(title);if(message!=null&&!message.isEmpty())s.message(message);
        s.secondary(cancel,null);if(destructive)s.danger(ok,action);else s.primary(ok,action);return s.show();
    }

    /**
     * Limits the sheet to 88% of the screen so long content scrolls inside it.
     * The panel is wrap-content, so a plain AT_MOST pass lets the weighted scroller
     * measure itself as tall as the whole cap and pushes the action row below it.
     * A sheet that fills the cap is measured again at exactly that height, which
     * gives the scroller only the space left after the header and the buttons.
     */
    private static final class MaxHeight extends FrameLayout {
        private final View panel;
        MaxHeight(Activity a,View child){super(a);panel=child;addView(child,new FrameLayout.LayoutParams(-1,-2));}
        @Override protected void onMeasure(int widthMeasureSpec,int heightMeasureSpec){
            int max=(int)(getResources().getDisplayMetrics().heightPixels*.88f);
            int mode=MeasureSpec.getMode(heightMeasureSpec),size=MeasureSpec.getSize(heightMeasureSpec);
            int limit=mode==MeasureSpec.UNSPECIFIED?max:Math.min(max,size);
            int padX=getPaddingLeft()+getPaddingRight(),padY=getPaddingTop()+getPaddingBottom();
            int widthMode=MeasureSpec.getMode(widthMeasureSpec);
            int childWidth=MeasureSpec.makeMeasureSpec(Math.max(0,MeasureSpec.getSize(widthMeasureSpec)-padX),widthMode==MeasureSpec.UNSPECIFIED?MeasureSpec.UNSPECIFIED:MeasureSpec.EXACTLY);
            int cap=Math.max(0,limit-padY);
            panel.measure(childWidth,MeasureSpec.makeMeasureSpec(cap,MeasureSpec.AT_MOST));
            int panelHeight=panel.getMeasuredHeight();
            if(cap>0&&panelHeight>=cap){
                panel.measure(childWidth,MeasureSpec.makeMeasureSpec(cap,MeasureSpec.EXACTLY));
                panelHeight=panel.getMeasuredHeight();
            }
            setMeasuredDimension(resolveSize(panel.getMeasuredWidth()+padX,widthMeasureSpec),resolveSize(panelHeight+padY,heightMeasureSpec));
        }
    }
}
