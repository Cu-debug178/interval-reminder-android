package com.example.reviewreminder;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The daily home of the app: Home (today's reviews), Calendar, and 我的 (statistics, practice
 * entries and settings categories), plus the first-run wizard and every task sheet.
 *
 * Layout: a persistent shell — scrolling {@link #content} above a paper bottom bar. Pages are
 * rebuilt into {@link #content}; tab switches slide in the direction of travel, in-place
 * refreshes keep the scroll position and never re-animate.
 */
public class MainActivity extends ScreenActivity {
    private static final long DAY=86400000L;
    private static final String[] NAV_NAMES={"主页","日历","我的"};
    private static final int[] NAV_ICONS={R.drawable.ic_house,R.drawable.ic_calendar_days,R.drawable.ic_user_round};

    private WordUi ui;
    private LinearLayout root, content, categoryBar;
    private TextView categoryTitle;
    private View categoryShadow;
    private ScrollView scroll;
    /**
     * Bottom padding the scroll content needs so its last row clears the floating nav capsule.
     * Written once by the shell (and again when window insets change); every re-render must reuse
     * it rather than recompute a smaller one, or the last row of a long page ends up under the glass.
     */
    private int contentBottomPad;
    private final LinearLayout[] navItems=new LinearLayout[3];
    private final ImageView[] navIcons=new ImageView[3];
    private final TextView[] navLabels=new TextView[3];
    private View navLens;
    private Motion.SpringLens navSpring;
    private int navSlotWidth, navTargetPage;

    private int currentPage=0;
    private int settingsCategory=-1;
    private int completedFilter=0;
    private boolean completedExpanded=true;
    private long calendarDate=System.currentTimeMillis();
    private final Feedback interaction=new Feedback();
    private boolean changingPage, resumedOnce, animateNumbers;
    /** Plays profile statistics count-up only on the first visit; tab switches and refreshes stay static. */
    private boolean statsCountPlayed;
    private int profileScrollY;
    /**
     * Scroll offset per top-level tab. Apple tab bars keep each tab's scroll position when you
     * switch away and back, so a tab switch must not jump to the top; re-tapping the current tab
     * still scrolls to top (see goPage). Settings-category push/pop keeps using profileScrollY.
     */
    private final int[] tabScrollY=new int[3];
    /** Scroll offset of the open settings category, kept across the rebuild a theme change causes. */
    private int categoryScrollY;

    private interface Check { boolean get(); }
    private interface Draft { String value(); }
    private Check saveSettings;
    private Draft settingsDraft;
    private String settingsDraftStart;
    private int aiUiToken,aiProbeGen;
    private java.util.concurrent.Future<?> aiJob;
    private Sheet aiEditor;
    /** Page-level “测试连接” button disabled for the current retest. */
    private Button aiPageTestButton;
    /** Guards against overlapping connection checks triggered from page or sheet menu. */
    private boolean aiPageTesting;
    /** A list retest finished while the editor was open; refresh after the sheet closes. */
    private boolean aiListDirty;

    private boolean exactStateKnown,lastExactAllowed,setupRuleChosen;
    private Dialog setupDialog,permissionDialog;
    private Sheet setupSheet;
    private LinearLayout setupContainer;
    private ProgressLine setupProgress;
    private TextView setupStepLabel,setupError,cardStyleSummary;
    private int setupStep;
    private String setupWindows="";
    private boolean setupRespectWindows;
    private TimeWindowPicker setupPicker;
    private RadioGroup setupRule;
    private TextView setupNotificationStatus,setupExactStatus,permissionStatus;
    private TextView permissionExactStatus,settingsNotificationStatus,settingsExactStatus;
    private CheckBox setupDontRemind;
    private boolean setupDontShow;

    // Home: completed section body (rebuilt in place on toggle / filter).
    private LinearLayout completedBody;
    // Calendar parts (rebuilt in place on month/day change).
    private LinearLayout calendarGrid, calendarAgenda;
    private TextView monthTitle;
    private Button calendarToday;
    /** In-month day numbers of the visible grid, keyed by day start; lets a tap repaint two cells instead of 42. */
    private final Map<Long,TextView> dayNums=new HashMap<>();

    private int dp(float n) { return Theme.dp(this,n); }

    // ══ Lifecycle ═════════════════════════════════════════════════════════════
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if(b!=null){
            currentPage=Math.max(0,Math.min(2,b.getInt("page",0)));
            settingsCategory=b.getInt("settingsCategory",-1);
            if(settingsCategory>=settingNames().length)settingsCategory=-1;
            completedFilter=Math.max(0,Math.min(3,b.getInt("completedFilter",0)));
            completedExpanded=b.getBoolean("completedExpanded",true);
            calendarDate=b.getLong("calendarDate",System.currentTimeMillis());
            profileScrollY=b.getInt("profileScrollY",0);
            tabScrollY[0]=b.getInt("tabScrollY0",0);
            tabScrollY[1]=b.getInt("tabScrollY1",0);
            tabScrollY[2]=b.getInt("tabScrollY2",0);
            categoryScrollY=b.getInt("categoryScrollY",0);
            statsCountPlayed=b.getBoolean("statsCountPlayed",false);
        }else{
            int targetCat=getIntent().getIntExtra("openSettingsCategory",-1);
            if(targetCat>=0&&targetCat<settingNames().length){currentPage=2;settingsCategory=targetCat;}
        }
        interaction.prepare(this);
        ui=new WordUi(this);
        buildShell();
        WordUi.systemBars(this);
        Notice.setBottomOffset(this,92);
        renderPage(b==null);
        if(b==null)Motion.stagger(content);
        // A settings category has its own offset: picking a style, accent or glass mode recreates the
        // activity, and without this the long appearance page would jump back to the top after every tap.
        else if(settingsCategory>=0)restoreScroll(categoryScrollY);
        else restoreTabScroll();
        lastExactAllowed=Notifications.exactAllowed(this);
        exactStateKnown=true;
        if(!Store.prefs(this).getBoolean("setupComplete",false))getWindow().getDecorView().post(this::showSetupWizard);
    }

    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        // The visible page is captured now, not only when it is left: after a rotation the view tree
        // is rebuilt at the top, and the last-left offset may be older than where the user is now.
        // Inside a settings category the visible scroll is the category's, so the profile tab keeps
        // the directory offset already stored in profileScrollY.
        if(currentPage==2&&settingsCategory>=0)categoryScrollY=scroll.getScrollY();
        else tabScrollY[currentPage]=scroll.getScrollY();
        out.putInt("page",currentPage);
        out.putInt("categoryScrollY",categoryScrollY);
        out.putInt("settingsCategory",settingsCategory);
        out.putInt("completedFilter",completedFilter);
        out.putBoolean("completedExpanded",completedExpanded);
        out.putLong("calendarDate",calendarDate);
        out.putInt("profileScrollY",profileScrollY);
        out.putInt("tabScrollY0",tabScrollY[0]);
        out.putInt("tabScrollY1",tabScrollY[1]);
        out.putInt("tabScrollY2",tabScrollY[2]);
        out.putBoolean("statsCountPlayed",statsCountPlayed);
    }

    @Override protected void onResume(){
        super.onResume();
        boolean exact=Notifications.exactAllowed(this);
        if(exactStateKnown&&!lastExactAllowed&&exact)RestoreReceiver.restore(this);
        lastExactAllowed=exact;
        exactStateKnown=true;
        if(setupNotificationStatus!=null)setupNotificationStatus.setText(notificationStatus());
        if(setupExactStatus!=null)setupExactStatus.setText(exactStatus());
        if(permissionStatus!=null)permissionStatus.setText(notificationStatus());
        if(permissionExactStatus!=null)permissionExactStatus.setText(exactStatus());
        if(settingsNotificationStatus!=null)settingsNotificationStatus.setText(notificationShort());
        if(settingsExactStatus!=null)settingsExactStatus.setText(exactShort());
        if(cardStyleSummary!=null)cardStyleSummary.setText(CardStyleStore.load(this).summary());
        // The first resume follows onCreate's render; re-rendering would only cancel the entrance.
        if(!resumedOnce){resumedOnce=true;return;}
        // Never rebuild a settings category with edits in progress; permission and appearance pages have none.
        if(root!=null&&(currentPage!=2||settingsCategory<0||settingsCategory==5||settingsCategory==6))renderAtScroll();
    }

    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        if(currentPage==2&&settingsCategory>=0)commitSettings();
        int targetCat=intent==null?-1:intent.getIntExtra("openSettingsCategory",-1);
        if(targetCat>=0&&targetCat<settingNames().length){
            currentPage=2;
            settingsCategory=targetCat;
            paintNav(2,false);
        }else{
            currentPage=0;
            settingsCategory=-1;
            paintNav(0,false);
        }
        render();
    }

    @Override public void onBackPressed(){
        if(currentPage==2&&settingsCategory>=0){leaveSettingsCategory();return;}
        if(currentPage!=0){goPage(0);return;}
        super.onBackPressed();
    }

    @Override protected void onDestroy(){
        if(navSpring!=null)navSpring.cancel();
        if(setupSheet!=null){setupSheet.dismiss();setupSheet=null;}
        if(setupDialog!=null){try{if(setupDialog.isShowing())setupDialog.dismiss();}catch(Exception ignored){}setupDialog=null;}
        if(permissionDialog!=null){try{if(permissionDialog.isShowing())permissionDialog.dismiss();}catch(Exception ignored){}permissionDialog=null;}
        AiClient.cancel(aiJob);
        interaction.release();
        super.onDestroy();
    }

    // ══ Shell & navigation ════════════════════════════════════════════════════
    private void buildShell(){
        root=ui.col();
        root.setBackgroundColor(Theme.BG);
        categoryBar=ui.row();
        categoryBar.setMinimumHeight(dp(Theme.TOP_BAR));
        categoryBar.setPadding(dp(Theme.SPACE_4),dp(Theme.SPACE_4),dp(Theme.SPACE_4),dp(Theme.SPACE_4));
        categoryBar.addView(ui.iconButton(R.drawable.ic_arrow_left,"返回设置目录",v->leaveSettingsCategory()),new LinearLayout.LayoutParams(dp(Theme.TOUCH),dp(Theme.TOUCH)));
        categoryTitle=ui.type("",Theme.T_HEADLINE);
        categoryTitle.setSingleLine(true);
        categoryTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(0,-2,1);
        titleLp.leftMargin=dp(Theme.SPACE_4);
        categoryBar.addView(categoryTitle,titleLp);
        categoryBar.addView(new View(this),new LinearLayout.LayoutParams(dp(Theme.SPACE_12),1));
        categoryBar.setVisibility(View.GONE);
        root.addView(categoryBar,WordUi.lp());

        scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        content=new WordUi.Column(this);
        final int baseBottomPad=dp(120);
        contentBottomPad=baseBottomPad;
        content.setPadding(dp(Theme.PAGE_PAD),dp(Theme.SPACE_12),dp(Theme.PAGE_PAD),contentBottomPad);
        scroll.addView(content);
        categoryShadow=new View(this);
        categoryShadow.setBackgroundColor(Theme.HAIRLINE);
        categoryShadow.setAlpha(0f);

        // Stage overlays the floating liquid-glass tab capsule above scrolling content.
        FrameLayout stage=new FrameLayout(this);
        stage.setClipChildren(false);
        stage.setClipToPadding(false);
        stage.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        stage.addView(categoryShadow,new FrameLayout.LayoutParams(-1,Math.max(1,dp(.75f))));
        scroll.getViewTreeObserver().addOnScrollChangedListener(()->{
            boolean inCategory=categoryBar!=null&&categoryBar.getVisibility()==View.VISIBLE;
            categoryShadow.setAlpha(inCategory?Math.min(1f,scroll.getScrollY()/(float)dp(12)):0f);
        });

        View navCapsule=buildNav();
        final int baseNavMargin=dp(14);
        final FrameLayout.LayoutParams navLp=new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,FrameLayout.LayoutParams.WRAP_CONTENT,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        navLp.setMargins(dp(Theme.PAGE_PAD),0,dp(Theme.PAGE_PAD),baseNavMargin);
        stage.addView(navCapsule,navLp);

        stage.setOnApplyWindowInsetsListener((v,insets)->{
            int bottomInset=insets.getSystemWindowInsetBottom();
            contentBottomPad=baseBottomPad+bottomInset;
            content.setPadding(dp(Theme.PAGE_PAD),dp(Theme.SPACE_12),dp(Theme.PAGE_PAD),contentBottomPad);
            navLp.bottomMargin=baseNavMargin+bottomInset;
            navCapsule.setLayoutParams(navLp);
            return insets;
        });

        root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        paintNav(currentPage,false);
    }

    /**
     * Apple-style floating single-layer liquid glass navigation capsule:
     * translucent glass shell + top specular rim + soft elevation shadow, with a single
     * spring-physics sliding glass lens that stretches with velocity and rebounds organically.
     */
    private View buildNav(){
        GlassNavTrack capsule=new GlassNavTrack(this);
        int inset=dp(Theme.NAV_INSET);
        capsule.setPadding(inset,inset,inset,inset);
        capsule.setClipChildren(false);
        capsule.setClipToPadding(false);
        capsule.setBackground(Theme.glassCapsule(
            this,Theme.GLASS_BG,Theme.GLASS_SHEEN_TOP,Theme.GLASS_BORDER,Theme.GLASS_HIGHLIGHT,Theme.RADIUS_NAV));
        capsule.setElevation(dp(12));
        if(android.os.Build.VERSION.SDK_INT>=28){
            capsule.setOutlineAmbientShadowColor(Theme.GLASS_SHADOW);
            capsule.setOutlineSpotShadowColor(Theme.GLASS_SHADOW);
        }

        // Single sliding refractive lens pill inside the same single glass operation layer.
        navLens=new View(this);
        navLens.setBackground(Theme.glassCapsule(
            this,Theme.GLASS_LENS_BG,Theme.GLASS_LENS_SHEEN,Theme.GLASS_LENS_STROKE,Theme.GLASS_HIGHLIGHT,Theme.RADIUS_NAV-Theme.NAV_INSET));
        navSpring=new Motion.SpringLens(navLens);
        capsule.addView(navLens,new FrameLayout.LayoutParams(0,dp(54),Gravity.START|Gravity.CENTER_VERTICAL));

        LinearLayout bar=ui.row();
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        for(int i=0;i<3;i++){
            final int page=i;
            LinearLayout item=ui.col();
            item.setGravity(Gravity.CENTER);
            item.setClickable(true);
            item.setFocusable(true);
            item.setContentDescription(NAV_NAMES[i]);
            item.setMinimumHeight(dp(54));
            item.setPadding(0,dp(6),0,dp(6));

            ImageView icon=ui.icon(NAV_ICONS[i],Theme.INK_3);
            item.addView(icon,new LinearLayout.LayoutParams(dp(Theme.ICON),dp(Theme.ICON)));
            TextView label=ui.type(NAV_NAMES[i],Theme.T_CAPTION);
            LinearLayout.LayoutParams labelLp=new LinearLayout.LayoutParams(-2,-2);
            labelLp.topMargin=dp(2);
            item.addView(label,labelLp);

            Theme.applyRipple(item,Theme.shape(this,Color.TRANSPARENT,Theme.RADIUS_NAV-Theme.NAV_INSET),Theme.RIPPLE_LIGHT);
            item.setOnTouchListener((view,event)->{
                if(!view.isEnabled())return false;
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    Feedback.press(view);
                    Motion.pressDown(view,.95f);
                    if(page==navTargetPage&&navSpring!=null)navSpring.setPressed(true);
                }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                    Feedback.releasePress(view);
                    Motion.pressUp(view);
                    if(navSpring!=null)navSpring.setPressed(false);
                }
                return false;
            });
            item.setOnClickListener(v->goPage(page));
            navItems[i]=item;navIcons[i]=icon;navLabels[i]=label;
            bar.addView(item,new LinearLayout.LayoutParams(0,dp(54),1));
        }
        capsule.attach(bar);
        capsule.addView(bar,new FrameLayout.LayoutParams(-1,dp(54)));
        return capsule;
    }

    /** Updates icon tints & label weights (also called live while scrubbing across the glass capsule). */
    private void paintNavLabels(int page){
        for(int i=0;i<3;i++){
            boolean on=i==page;
            navItems[i].setSelected(on);
            // Selection is carried by the lens, colour and weight, so screen readers need it spelled out too.
            navItems[i].setContentDescription(on?NAV_NAMES[i]+"，已选中":NAV_NAMES[i]);
            navIcons[i].setImageTintList(ColorStateList.valueOf(on?Theme.ACCENT_TEXT:Theme.INK_3));
            navLabels[i].setTextColor(on?Theme.INK:Theme.INK_3);
            navLabels[i].setTypeface(on?Theme.MEDIUM:Theme.REGULAR);
        }
    }

    /** Selected tab: updates tints and glides the liquid-glass lens via spring physics. */
    private void paintNav(int page,boolean animate){
        navTargetPage=page;
        paintNavLabels(page);
        if(navSpring!=null&&navSlotWidth>0){
            navSpring.animateTo(navSlotWidth*page,animate);
        }
    }

    /**
     * Floating glass capsule container: sizes the sliding lens cleanly during onMeasure (zero
     * post-layout jump) and supports smooth horizontal scrub gestures with velocity handoff.
     */
    private final class GlassNavTrack extends FrameLayout {
        private LinearLayout bar;
        private final int slop;
        private int activePointer=MotionEvent.INVALID_POINTER_ID;
        private float downX,downY,dragStartX;
        private boolean dragging,multiCanceled;
        private int hoveredPage;
        private VelocityTracker tracker;

        GlassNavTrack(Context c){
            super(c);
            slop=ViewConfiguration.get(c).getScaledTouchSlop();
        }

        void attach(LinearLayout bar){this.bar=bar;}

        @Override protected void onMeasure(int wSpec,int hSpec){
            int maxW=dp(400);
            if(MeasureSpec.getMode(wSpec)!=MeasureSpec.UNSPECIFIED&&MeasureSpec.getSize(wSpec)>maxW){
                wSpec=MeasureSpec.makeMeasureSpec(maxW,MeasureSpec.EXACTLY);
            }
            super.onMeasure(wSpec,hSpec);
            if(bar==null||navLens==null)return;
            int innerW=Math.max(0,getMeasuredWidth()-getPaddingLeft()-getPaddingRight());
            int slotW=innerW/3;
            int barH=bar.getMeasuredHeight();
            if(slotW>0&&barH>0){
                navLens.measure(MeasureSpec.makeMeasureSpec(slotW,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(barH,MeasureSpec.EXACTLY));
                if(slotW!=navSlotWidth){
                    navSlotWidth=slotW;
                    if(!dragging&&navSpring!=null)navSpring.snapTo(slotW*navTargetPage);
                }
            }
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                activePointer=e.getPointerId(0);
                downX=e.getX();downY=e.getY();
                dragging=false;multiCanceled=false;
                hoveredPage=navTargetPage;
                resetTracker();
                tracker=VelocityTracker.obtain();
                tracker.addMovement(e);
                return false;
            }
            if(action==MotionEvent.ACTION_POINTER_DOWN){
                multiCanceled=true;
                return false;
            }
            if(action==MotionEvent.ACTION_MOVE&&!multiCanceled&&!changingPage&&navSlotWidth>0){
                int idx=e.findPointerIndex(activePointer);
                if(idx<0)return false;
                if(tracker!=null)tracker.addMovement(e);
                float dx=e.getX(idx)-downX,dy=e.getY(idx)-downY;
                if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.15f){
                    dragging=true;
                    dragStartX=navSpring!=null?navSpring.currentX():navSlotWidth*navTargetPage;
                    hoveredPage=navTargetPage;
                    if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                    for(LinearLayout item:navItems)if(item!=null)Motion.pressUp(item);
                    return true;
                }
            }
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                resetTracker();
                activePointer=MotionEvent.INVALID_POINTER_ID;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_POINTER_DOWN){
                cancelDrag();
                return true;
            }
            if(action==MotionEvent.ACTION_MOVE&&dragging&&navSlotWidth>0){
                int idx=e.findPointerIndex(activePointer);
                if(idx<0)return true;
                if(tracker!=null){tracker.addMovement(e);tracker.computeCurrentVelocity(1000);}
                float vx=tracker!=null?tracker.getXVelocity(activePointer):0f;
                float raw=dragStartX+(e.getX(idx)-downX);
                float max=navSlotWidth*2f;
                float damped;
                if(raw<0f)damped=-Motion.rubberBand(-raw,dp(14),0.42f);
                else if(raw>max)damped=max+Motion.rubberBand(raw-max,dp(14),0.42f);
                else damped=raw;
                if(navSpring!=null)navSpring.dragTo(damped,vx);
                int nextHover=Math.max(0,Math.min(2,Math.round(damped/(float)navSlotWidth)));
                if(nextHover!=hoveredPage){
                    hoveredPage=nextHover;
                    paintNavLabels(nextHover);
                    Feedback.tick(this);
                }
                return true;
            }
            if(action==MotionEvent.ACTION_UP&&dragging){
                float vx=0f;
                if(tracker!=null){tracker.addMovement(e);tracker.computeCurrentVelocity(1000);vx=tracker.getXVelocity(activePointer);}
                finishDrag(true,vx);
                return true;
            }
            if(action==MotionEvent.ACTION_CANCEL&&dragging){
                finishDrag(false,0f);
                return true;
            }
            return super.onTouchEvent(e);
        }

        private void cancelDrag(){
            if(!dragging)return;
            finishDrag(false,0f);
        }

        private void finishDrag(boolean commit,float vx){
            dragging=false;
            activePointer=MotionEvent.INVALID_POINTER_ID;
            resetTracker();
            int target=commit?hoveredPage:currentPage;
            if(commit&&target!=currentPage&&!changingPage){
                if(!rememberOutgoingTab()){
                    paintNavLabels(currentPage);
                    if(navSpring!=null&&navSlotWidth>0)navSpring.flingTo(navSlotWidth*currentPage,vx);
                    return;
                }
                navigateWithVelocity(target,vx);
            }else{
                navTargetPage=currentPage;
                paintNavLabels(currentPage);
                if(navSpring!=null&&navSlotWidth>0)navSpring.flingTo(navSlotWidth*currentPage,vx);
            }
        }

        private void resetTracker(){
            if(tracker!=null){tracker.recycle();tracker=null;}
        }

        @Override protected void onDetachedFromWindow(){
            resetTracker();
            if(navSpring!=null)navSpring.cancel();
            super.onDetachedFromWindow();
        }
    }

    private void goPage(int page){
        if(changingPage)return;
        if(page==currentPage){
            if(page==2&&settingsCategory>=0)leaveSettingsCategory();
            else{tabScrollY[currentPage]=0;scroll.smoothScrollTo(0,0);}
            return;
        }
        if(!rememberOutgoingTab())return;
        navigate(page);
    }

    /**
     * Captures what the outgoing tab should look like when it is shown again, before any content
     * swap. Inside a settings category the visible scroll belongs to the category page, so the
     * profile tab's remembered position is the settings directory's ({@code profileScrollY}) — and
     * the category has to commit its draft first. Returns false when that commit is refused, which
     * cancels the tab switch.
     */
    private boolean rememberOutgoingTab(){
        if(currentPage==2&&settingsCategory>=0){
            categoryScrollY=0;
            if(!commitSettings())return false;
            tabScrollY[2]=profileScrollY;
            settingsCategory=-1;
        }else{
            tabScrollY[currentPage]=scroll.getScrollY();
        }
        return true;
    }

    private void navigate(int page){
        int direction=page>currentPage?1:-1;
        changingPage=true;
        paintNav(page,true);
        Motion.leave(content,direction,()->{
            if(isFinishing()||isDestroyed())return;
            switchToPage(page);
            Motion.enter(content,direction);
            changingPage=false;
        });
    }

    private void navigateWithVelocity(int page,float velocityXPx){
        int direction=page>currentPage?1:-1;
        changingPage=true;
        navTargetPage=page;
        paintNavLabels(page);
        if(navSpring!=null&&navSlotWidth>0)navSpring.flingTo(navSlotWidth*page,velocityXPx);
        Motion.leave(content,direction,()->{
            if(isFinishing()||isDestroyed())return;
            switchToPage(page);
            Motion.enter(content,direction);
            changingPage=false;
        });
    }

    /**
     * Swaps to another top-level tab: fresh render, then that tab's own remembered scroll offset.
     * The outgoing tab was already captured by {@link #rememberOutgoingTab()} before the swap.
     */
    private void switchToPage(int page){
        currentPage=page;
        if(page!=2)settingsCategory=-1;
        renderPage(true);
        restoreTabScroll();
    }

    /** Fresh render (new page or newly opened settings category): scroll to top, count-ups may play. */
    private void render(){renderPage(true);scroll.scrollTo(0,0);}

    private void restoreTabScroll(){restoreScroll(tabScrollY[currentPage]);}

    /**
     * Content height is only known after the new page is measured, so the offset is re-applied
     * post-layout; without this the ScrollView clamps the first attempt back to 0.
     */
    private void restoreScroll(int y){
        if(y<=0){scroll.scrollTo(0,0);return;}
        scroll.scrollTo(0,y);
        scroll.post(()->scroll.scrollTo(0,y));
    }

    /** In-place refresh after data changes: keeps scroll, no entrance motion. */
    private void renderAtScroll(){
        int y=scroll.getScrollY();
        renderPage(false);
        scroll.post(()->scroll.scrollTo(0,y));
    }

    private void renderPage(boolean fresh){
        aiUiToken++;
        aiProbeGen++;
        AiClient.cancel(aiJob);
        aiPageTestButton=null;
        aiPageTesting=false;
        if(aiEditor!=null&&aiEditor.isShowing())aiEditor.dismiss();
        animateNumbers=fresh;
        saveSettings=null;
        settingsDraft=null;
        settingsDraftStart=null;
        settingsNotificationStatus=null;
        cardStyleSummary=null;
        settingsExactStatus=null;
        completedBody=null;
        calendarGrid=null;
        calendarAgenda=null;
        syncCategoryBar();
        content.removeAllViews();
        if(currentPage==0)homePage();
        else if(currentPage==1)calendarPage();
        else profilePage();
    }

    private void syncCategoryBar(){
        if(categoryBar==null)return;
        boolean inCategory=currentPage==2&&settingsCategory>=0&&settingsCategory<settingNames().length;
        categoryBar.setVisibility(inCategory?View.VISIBLE:View.GONE);
        // The bottom padding is the shell's, not this page's: the nav capsule floats over every tab
        // and every settings category alike, so a category's last control needs the same clearance.
        // (A fixed 40dp here left the last ~28dp under the glass — the capsule alone takes 68dp.)
        if(inCategory){
            categoryTitle.setText(settingNames()[settingsCategory]);
            content.setPadding(dp(Theme.PAGE_PAD),dp(Theme.SPACE_4),dp(Theme.PAGE_PAD),contentBottomPad);
        }else{
            categoryShadow.setAlpha(0f);
            content.setPadding(dp(Theme.PAGE_PAD),dp(Theme.SPACE_12),dp(Theme.PAGE_PAD),contentBottomPad);
        }
    }

    // ══ Shared helpers ════════════════════════════════════════════════════════
    private void toast(String message){ui.toast(message);}
    private void error(String message){ui.error(message);}

    private long dayStart(long time){
        Calendar c=Calendar.getInstance();
        c.setTimeInMillis(time);
        c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);
        return c.getTimeInMillis();
    }
    private long shiftDay(long time,int days){
        Calendar c=Calendar.getInstance();
        c.setTimeInMillis(dayStart(time));
        c.add(Calendar.DAY_OF_YEAR,days);
        return c.getTimeInMillis();
    }
    private static String format(String pattern,long time){return new SimpleDateFormat(pattern,Locale.CHINA).format(new Date(time));}
    private String date(long time){return format("M月d日 HH:mm",time);}
    private String clock(long time){return format("HH:mm",time);}
    private String todayLabel(){return format("M月d日 EEEE",System.currentTimeMillis());}

    /** Human relative time shared across Home, Calendar, Plans and Sheets. */
    private String when(long time){return WordUi.relativeTime(time);}

    private String greeting(){
        int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if(hour>=5&&hour<12)return "早上好";
        if(hour>=12&&hour<18)return "下午好";
        return "晚上好";
    }

    private static int wordCount(JSONObject task){JSONArray w=task.optJSONArray("words");return w==null?0:w.length();}
    private static int totalRounds(JSONObject task){JSONArray i=task.optJSONArray("intervals");return i==null?7:i.length();}

    private void gap(LinearLayout parent,int h){ui.gap(parent,h);}

    private LinearLayout.LayoutParams margins(int w,int h,int left,int top,int right,int bottom){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h);
        p.leftMargin=dp(left);p.topMargin=dp(top);p.rightMargin=dp(right);p.bottomMargin=dp(bottom);
        return p;
    }

    /** Makes a hand-built surface clickable with ripple + press (AGENTS.md). */
    private void clickable(View v,View.OnClickListener click,float scale){
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(click);
        Theme.applyRipple(v,v.getBackground(),Theme.RIPPLE_LIGHT);
        Motion.press(v,scale);
    }

    private TextView fieldLabel(LinearLayout parent,String label,int top){
        TextView t=ui.type(label,Theme.T_CALLOUT);
        t.setTypeface(Theme.MEDIUM);
        t.setTextColor(Theme.INK_2);
        t.setPadding(dp(Theme.SPACE_4),0,0,0);
        parent.addView(t,margins(-1,-2,0,top,0,Theme.SPACE_6));
        return t;
    }

    private CheckBox checkBox(String label){return ui.check(label,false);}

    private TextView inlineError(){
        TextView t=ui.type("",Theme.T_CALLOUT);
        t.setTextColor(Theme.DANGER);
        t.setVisibility(View.GONE);
        return t;
    }
    private void showInline(TextView t,String message){
        t.setText(message);
        if(t.getVisibility()!=View.VISIBLE){t.setVisibility(View.VISIBLE);Motion.enter(t);}
        Feedback.tick(t);
    }

    private EditText numberInput(String value){
        EditText e=ui.input("",value);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setSingleLine(true);
        e.setGravity(Gravity.CENTER);
        e.setPadding(dp(6),0,dp(6),0);
        e.setMinHeight(dp(Theme.TOUCH));
        e.setMinimumHeight(dp(Theme.TOUCH));
        e.setSelectAllOnFocus(true);
        e.setFontFeatureSettings("tnum");
        return e;
    }

    private void onText(EditText e,Runnable changed){
        e.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            @Override public void onTextChanged(CharSequence s,int a,int b,int c){}
            @Override public void afterTextChanged(Editable s){changed.run();}
        });
    }

    private void openReview(long id,boolean practice){
        Intent intent=new Intent(this,ReviewActivity.class).putExtra("taskId",id);
        if(practice)intent.putExtra("practice",true);
        Motion.open(this,intent);
    }

    // ══ First-run setup (Sheet) ═══════════════════════════════════════════════
    private String notificationStatus(){return Notifications.enabled(this)?"通知权限：已开启":"通知权限：未开启，到期时不会显示系统通知";}
    private String exactStatus(){
        if(!Notifications.exactPermissionNeeded(this))return "精确提醒：当前应用版本无需额外授权";
        return Notifications.exactAllowed(this)?"精确提醒权限：已开启":"精确提醒权限：未开启，系统可能延迟提醒";
    }
    private String notificationShort(){return Notifications.enabled(this)?"已开启":"未开启，到期时不会显示通知";}
    private String exactShort(){
        if(!Notifications.exactPermissionNeeded(this))return "当前系统无需额外授权";
        return Notifications.exactAllowed(this)?"已开启":"未开启，系统可能延迟提醒";
    }

    private void showSetupWizard(){
        if(isFinishing()||setupDialog!=null&&setupDialog.isShowing()||Store.prefs(this).getBoolean("dontShowSetup",false))return;
        setupStep=0;
        setupRuleChosen=false;
        setupDontShow=false;
        setupWindows=Store.prefs(this).getString("windows","");
        setupRespectWindows=ReminderWindows.restricted(this);

        Sheet sheet=new Sheet(this);
        sheet.dialog.setCanceledOnTouchOutside(false);
        LinearLayout wrap=ui.col();
        setupProgress=new ProgressLine(this);
        wrap.addView(setupProgress,new LinearLayout.LayoutParams(-1,dp(3)));
        setupStepLabel=Theme.tnum(ui.type("",Theme.T_CAPTION));
        setupStepLabel.setTextColor(Theme.INK_2);
        wrap.addView(setupStepLabel,margins(-1,-2,0,Theme.SPACE_8,0,0));
        setupError=inlineError();
        wrap.addView(setupError,margins(-1,-2,0,Theme.SPACE_8,0,0));
        setupContainer=ui.col();
        wrap.addView(setupContainer,margins(-1,-2,0,Theme.SPACE_16,0,0));
        sheet.content(wrap);
        sheet.secondaryIf("稍后设置",()->{setupBack();return false;});
        sheet.primaryIf("下一步",()->{advanceSetup();return false;});
        setupSheet=sheet;
        setupDialog=sheet.dialog;
        replaceSetupPage(0);
        sheet.show();
    }

    private void setupBack(){
        if(setupStep==0){skipSetup();return;}
        setupStep--;
        replaceSetupPage(-1);
    }

    private void replaceSetupPage(){replaceSetupPage(0);}
    private void replaceSetupPage(int direction){
        setupContainer.removeAllViews();
        setupContainer.addView(setupPage(),WordUi.lp());
        setupStepLabel.setText("设置提醒时间 · 第 "+(setupStep+1)+" 步，共 3 步");
        setupProgress.set((setupStep+1)/3f,direction!=0);
        setupError.setVisibility(View.GONE);
        if(setupSheet!=null){
            if(setupSheet.primaryButton()!=null)setupSheet.primaryButton().setText(setupStep==2?"完成设置":"下一步");
            if(setupSheet.secondaryButton()!=null)setupSheet.secondaryButton().setText(setupStep==0?"稍后设置":"上一步");
        }
        if(direction!=0)Motion.enter(setupContainer,direction);
    }

    private TextView setupQuestion(LinearLayout page,String question,String detail){
        TextView q=ui.type(question,Theme.T_HEADLINE);
        q.setTextSize(19);
        page.addView(q);
        if(detail!=null){
            TextView d=ui.type(detail,Theme.T_CALLOUT);
            page.addView(d,margins(-1,-2,0,Theme.SPACE_6,0,0));
        }
        return q;
    }

    private View setupPage(){
        LinearLayout page=ui.col();
        if(setupStep==0){
            setupQuestion(page,"你每天什么时候方便复习？","可以添加多个时段。点击开始和结束时间，用系统时间选择器设置。");
            setupPicker=new TimeWindowPicker(this,setupWindows,()->{}).onSurface();
            page.addView(setupPicker.view(),margins(-1,-2,0,Theme.SPACE_16,0,0));
            ui.note(page,"不添加时段表示全天都可以提醒。跨午夜时段也可以设置。");
            setupDontRemind=checkBox("不再显示首次设置引导");
            setupDontRemind.setChecked(setupDontShow);
            setupDontRemind.setOnCheckedChangeListener((button,checked)->{setupDontShow=checked;Feedback.tick(button);});
            page.addView(setupDontRemind,margins(-1,-2,0,Theme.SPACE_8,0,0));
        }else if(setupStep==1){
            setupQuestion(page,"如果复习到期时不在你选择的时段内，怎么办？",null);
            setupRule=new RadioGroup(this);
            setupRule.setOrientation(RadioGroup.VERTICAL);
            RadioButton wait=choiceRow(1,"等到下一个可用时段再提醒","到期任务顺延到你选择的时段");
            RadioButton anytime=choiceRow(2,"全天都可提醒，不等待时段","到期即提醒，时段仅作参考");
            setupRule.addView(wait,margins(-1,-2,0,0,0,Theme.SPACE_8));
            setupRule.addView(anytime,margins(-1,-2,0,0,0,0));
            setupRule.check(setupRespectWindows?1:2);
            setupRule.setOnCheckedChangeListener((group,id)->{setupRuleChosen=true;Feedback.tick(group);});
            page.addView(setupRule,margins(-1,-2,0,Theme.SPACE_16,0,0));
            ui.note(page,"这项选择只影响之后新建的任务，不会改动已有任务。");
        }else{
            setupQuestion(page,"检查提醒权限","到期后需要通知权限才能显示提醒。精确提醒权限是否需要，由 Android 版本和应用版本决定。");
            setupNotificationStatus=ui.type(notificationStatus(),Theme.T_BODY);
            page.addView(setupNotificationStatus,margins(-1,-2,0,Theme.SPACE_20,0,0));
            if(!Notifications.enabled(this))page.addView(ui.tonalButton("打开通知权限设置",R.drawable.ic_bell,v->Notifications.openNotifications(this)),margins(-1,-2,0,Theme.SPACE_8,0,0));
            setupExactStatus=ui.type(exactStatus(),Theme.T_BODY);
            page.addView(setupExactStatus,margins(-1,-2,0,Theme.SPACE_16,0,0));
            if(Notifications.exactPermissionNeeded(this)&&!Notifications.exactAllowed(this))page.addView(ui.tonalButton("开启精确提醒权限",R.drawable.ic_clock,v->Notifications.openExactAlarmSettings(this)),margins(-1,-2,0,Theme.SPACE_8,0,0));
            ui.note(page,"拍照和选图使用系统相机、图片选择器及临时文件授权，不要求开放整部相册权限。");
        }
        return page;
    }

    /** Roomy radio option: outlined card that turns pine-tinted when checked. */
    private RadioButton choiceRow(int id,String label,String detail){return ui.choice(label,detail,id);}

    private void showSetupError(String message){if(setupError!=null)showInline(setupError,message);else error(message);}

    private void advanceSetup(){
        try{
            if(setupStep==0){
                setupWindows=setupPicker.value();
                if(!setupRuleChosen)setupRespectWindows=!setupWindows.isEmpty();
                setupStep=1;
                replaceSetupPage(1);
            }else if(setupStep==1){
                setupRespectWindows=setupRule.getCheckedRadioButtonId()==1;
                setupRuleChosen=true;
                if(setupRespectWindows&&setupWindows.isEmpty()){
                    setupStep=0;
                    replaceSetupPage(-1);
                    showSetupError("请先添加至少一个提醒时段，或选择全天都可提醒");
                    return;
                }
                setupStep=2;
                replaceSetupPage(1);
            }else{
                saveSetup(true);
            }
        }catch(Exception e){showSetupError("时间设置无效："+e.getMessage());}
    }

    private void saveSetup(boolean complete){
        if(!Store.prefs(this).edit().putString("windows",setupWindows).putBoolean("respectWindows",setupRespectWindows).putBoolean("setupComplete",complete).putBoolean("dontShowSetup",setupDontShow).commit()){
            showSetupError("设置未能保存，请重试");
            return;
        }
        if(setupDialog!=null)setupDialog.dismiss();
        setupNotificationStatus=null;
        setupExactStatus=null;
        renderAtScroll();
        toast(complete?"设置完成，提醒会按你的时段送达":"可以随时在「我的」中修改提醒时段");
    }

    private void skipSetup(){
        setupWindows=Store.prefs(this).getString("windows","");
        setupRespectWindows=ReminderWindows.restricted(this);
        setupDontShow=setupDontRemind!=null&&setupDontRemind.isChecked();
        saveSetup(setupDontShow);
    }

    // ══ Permission guide (Sheet) ══════════════════════════════════════════════
    private void showPermissionGuide(){showPermissionGuide(false);}

    /**
     * @param force true when the user explicitly asked (home banner tap). Intentional change from the
     *              old design: the "不再显示此权限说明" preference only suppresses the automatic guide,
     *              so a deliberate tap on the banner is never a dead no-op.
     */
    private void showPermissionGuide(boolean force){
        if(!force&&Store.prefs(this).getBoolean("dontShowPermissionGuide",false))return;
        if(permissionDialog!=null&&permissionDialog.isShowing())return;
        LinearLayout body=ui.col();
        permissionStatus=ui.type(notificationStatus(),Theme.T_BODY);
        body.addView(permissionStatus);
        body.addView(ui.tonalButton("打开通知权限设置",R.drawable.ic_bell,v->Notifications.openNotifications(this)),margins(-1,-2,0,Theme.SPACE_8,0,0));
        permissionExactStatus=ui.type(exactStatus(),Theme.T_BODY);
        body.addView(permissionExactStatus,margins(-1,-2,0,Theme.SPACE_20,0,0));
        if(Notifications.exactPermissionNeeded(this)&&!Notifications.exactAllowed(this))
            body.addView(ui.tonalButton("打开精确提醒设置",R.drawable.ic_clock,v->Notifications.openExactAlarmSettings(this)),margins(-1,-2,0,Theme.SPACE_8,0,0));
        CheckBox dontRemind=checkBox("不再显示此权限说明");
        body.addView(dontRemind,margins(-1,-2,0,Theme.SPACE_12,0,0));
        Sheet sheet=new Sheet(this).title("提醒权限").message("开启后，复习到期时会准时出现在通知栏。").content(body);
        sheet.primary("完成",()->{if(dontRemind.isChecked())Store.prefs(this).edit().putBoolean("dontShowPermissionGuide",true).apply();});
        sheet.onDismiss(()->{permissionStatus=null;permissionExactStatus=null;permissionDialog=null;});
        sheet.show();
        permissionDialog=sheet.dialog;
    }

    // ══ Home ══════════════════════════════════════════════════════════════════
    private List<JSONObject> taskList(boolean completed){
        JSONArray all=Store.tasks(this);
        List<JSONObject> list=new ArrayList<>();
        for(int i=0;i<all.length();i++){
            JSONObject t=all.optJSONObject(i);
            if(t!=null&&!t.optBoolean("archived")&&t.optBoolean("done")==completed)list.add(t);
        }
        Collections.sort(list,new Comparator<JSONObject>(){
            @Override public int compare(JSONObject a,JSONObject b){
                long x=completed?lastCompleted(a):a.optLong("due"),y=completed?lastCompleted(b):b.optLong("due");
                return Long.compare(completed?-x:x,completed?-y:y);
            }
        });
        return list;
    }

    private long lastCompleted(JSONObject t){
        JSONArray h=t.optJSONArray("history");
        return h==null||h.length()==0?t.optLong("created"):h.optJSONObject(h.length()-1).optLong("at");
    }

    private JSONObject findTaskByTitle(String title){
        JSONArray all=Store.tasks(this);
        for(int i=0;i<all.length();i++){
            JSONObject t=all.optJSONObject(i);
            if(t!=null&&title.equals(t.optString("title")))return t;
        }
        return null;
    }

    private void homePage(){
        List<JSONObject> active=taskList(false);
        long end=shiftDay(dayStart(System.currentTimeMillis()),1);
        List<JSONObject> due=new ArrayList<>(),later=new ArrayList<>();
        int words=0;
        for(JSONObject t:active){
            if(t.optLong("due")<end){due.add(t);words+=wordCount(t);}
            else later.add(t);
        }

        homeHeader(due.size(),words);

        if(!Notifications.enabled(this)){
            gap(content,Theme.SPACE_20);
            content.addView(ui.banner(R.drawable.ic_bell,"通知未开启，到期时不会提醒你 · 去开启",true,v->Notifications.openNotifications(this)),WordUi.lp());
        }else if(Notifications.exactPermissionNeeded(this)&&!Notifications.exactAllowed(this)){
            gap(content,Theme.SPACE_20);
            content.addView(ui.banner(R.drawable.ic_clock,"精确提醒未开启，到期提醒可能延迟 · 去开启",true,v->Notifications.openExactAlarmSettings(this)),WordUi.lp());
        }

        // Resumable unfinished spelling session persisted in SQLite (PRD SP-01).
        JSONObject pendingSpell=TrainingStore.latestSpelling(this);
        if(pendingSpell!=null&&!pendingSpell.optString("sessionId").isEmpty()){
            try{
                SpellingSession ss=SpellingSession.restore(pendingSpell.optString("snapshot"));
                if(!ss.ended()){
                    int remain=Math.max(1,ss.initialTotal()-ss.finishedCount());
                    gap(content,Theme.SPACE_16);
                    String label=(pendingSpell.optBoolean("wrongMode")?"继续错词强化":"继续未完成的拼写")+" · 还剩 "+remain+" 个词";
                    final String sid=pendingSpell.optString("sessionId");
                    content.addView(ui.banner(R.drawable.ic_spell_check,label,false,v->
                        Motion.open(this,new Intent(this,SpellingActivity.class).putExtra("sessionId",sid))),WordUi.lp());
                }
            }catch(Exception ignored){}
        }

        if(active.isEmpty()){
            gap(content,Theme.SPACE_24);
            View.OnClickListener capture=v->Motion.open(this,new Intent(this,ImportActivity.class));
            if(!taskList(true).isEmpty())content.addView(ui.empty(R.drawable.ic_circle_check,"全部复习完成","可在下方回顾已完成的词组，或录入新词。","去录词",capture),WordUi.lp());
            else content.addView(ui.empty(R.drawable.ic_book_open,"暂时没有复习任务","录词或打开课程后创建计划，也可随时练习已有词卡。","去录词",capture),WordUi.lp());
        }else{
            ui.section(content,"待复习",due.isEmpty()?null:due.size()+" 组");
            if(due.isEmpty())restCard(later.get(0));
            else{
                focusCard(due.get(0));
                if(due.size()>1){
                    LinearLayout group=ui.group();
                    for(int i=1;i<due.size();i++)dueRow(group,due.get(i));
                    content.addView(group,margins(-1,-2,0,Theme.SPACE_8,0,0));
                }
            }
            if(!later.isEmpty()){
                ui.section(content,"之后安排",later.size()+" 组");
                LinearLayout group=ui.group();
                // Keep home short: the next few plans, then a link to the full calendar.
                for(int i=0;i<Math.min(5,later.size());i++){
                    JSONObject t=later.get(i);
                    long id=t.optLong("id");
                    ui.item(group,0,t.optString("title"),"第 "+(t.optInt("stage")+1)+" / "+totalRounds(t)+" 轮",when(t.optLong("due")),false,v->details(id));
                }
                if(later.size()>5)ui.item(group,0,"查看全部 "+later.size()+" 组",null,null,true,v->Motion.open(this,new Intent(this,PlansActivity.class)));
                content.addView(group,WordUi.lp());
            }
        }

        ui.section(content,"学习",null);
        LinearLayout learn=ui.group();
        ui.item(learn,R.drawable.ic_book_open,"全部计划书架","按书架浏览进行中、未开始、已完成与归档计划",null,true,v->Motion.open(this,new Intent(this,PlansActivity.class)));
        ui.item(learn,R.drawable.ic_layers,"词汇关系","用思维导图整理近义、扩、同根、反义词群",null,true,v->Motion.open(this,new Intent(this,RelationActivity.class)));
        ui.item(learn,R.drawable.ic_repeat,"混合训练","跨词组随机复习、拼写、错词强化与 AI 翻译",null,true,v->Motion.open(this,new Intent(this,PracticeSetupActivity.class)));
        content.addView(learn,WordUi.lp());

        completedSection();
    }

    private void homeHeader(int dueCount,int words){
        LinearLayout top=ui.row();
        TextView date=Theme.tnum(ui.type(todayLabel(),Theme.T_CAPTION));
        date.setTextColor(Theme.INK_2);
        top.addView(date,WordUi.weight());
        Button capture=ui.quietActionPill("录词",R.drawable.ic_camera,v->Motion.open(this,new Intent(this,ImportActivity.class)));
        top.addView(capture,new LinearLayout.LayoutParams(-2,-2));
        ImageButton add=ui.iconButton(R.drawable.ic_plus,"新建",v->create());
        int inset=dp((Theme.TOUCH-Theme.BUTTON_SMALL)/2f);
        Theme.applyInsetRipple(add,Theme.oval(Theme.SUNK),Theme.RIPPLE_LIGHT,inset,inset);
        top.addView(add,margins(dp2(Theme.TOUCH),dp2(Theme.TOUCH),Theme.SPACE_2,0,-Theme.SPACE_6,0));
        content.addView(top,WordUi.lp());

        TextView title=ui.type(greeting(),Theme.T_DISPLAY);
        content.addView(title,margins(-1,-2,0,Theme.SPACE_8,0,0));

        CharSequence status;
        if(dueCount==0)status="今天没有待复习";
        else{
            String head="今天 "+dueCount+" 组";
            SpannableString s=new SpannableString(head+(words>0?" · "+words+" 个单词":""));
            s.setSpan(new ForegroundColorSpan(Theme.ACCENT_TEXT),0,head.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new TypefaceSpan("sans-serif-medium"),0,head.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            status=s;
        }
        TextView line=Theme.tnum(ui.type("",Theme.T_CALLOUT));
        line.setTextSize(Theme.BODY_SIZE);
        line.setText(status);
        content.addView(line,margins(-1,-2,0,Theme.SPACE_4,0,0));
    }

    /** Due wording that matches the header: “3 天前到期” for earlier days, “已到期” for earlier today, “22:00 到期” later today. */
    private String dueLabel(long due){
        long now=System.currentTimeMillis();
        if(due>now)return clock(due)+" 到期";
        long today=dayStart(now),day=dayStart(due);
        if(day<today)return Math.round((today-day)/(double)DAY)+" 天前到期";
        return "已到期";
    }

    /** dp() for LayoutParams helpers that take raw sizes. */
    private int dp2(int n){return dp(n);}

    /** The one task to do now: generous card with the page's single filled action. */
    private void focusCard(JSONObject task){
        long id=task.optLong("id");
        int stage=task.optInt("stage"),total=totalRounds(task);
        long due=task.optLong("due");
        boolean overdue=due<=System.currentTimeMillis();
        boolean hasWords=wordCount(task)>0;

        LinearLayout card=ui.card();
        card.setPadding(dp(Theme.SPACE_20),dp(Theme.SPACE_20),dp(Theme.SPACE_20),dp(Theme.SPACE_12));

        LinearLayout top=ui.row();
        TextView round=Theme.tnum(ui.type("第 "+(stage+1)+" 轮",Theme.T_OVERLINE));
        round.setTextColor(Theme.INK_2);
        round.setMaxLines(1);
        round.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(round,WordUi.weight());
        top.addView(ui.chip(dueLabel(due),overdue?Theme.DANGER_SOFT:Theme.PRIMARY_SOFT,overdue?Theme.DANGER:Theme.ACCENT_TEXT),margins(-2,-2,Theme.SPACE_8,0,0,0));
        card.addView(top,WordUi.lp());

        TextView title=ui.type(task.optString("title"),Theme.T_TITLE);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title,margins(-1,-2,0,Theme.SPACE_8,0,0));

        String meta;
        if(hasWords)meta=wordCount(task)+" 个单词 · 掌握 "+String.format(Locale.CHINA,"%.1f",Mastery.average(task.optJSONArray("words")))+"/5";
        else meta=task.optString("description").isEmpty()?"无单词任务 · 完成后进入下一轮":task.optString("description");
        TextView metaLine=Theme.tnum(ui.type(meta,Theme.T_CALLOUT));
        metaLine.setMaxLines(2);
        metaLine.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(metaLine,margins(-1,-2,0,Theme.SPACE_4,0,0));

        card.addView(ui.stageProgress(total,Math.min(stage,total),overdue),margins(-1,-2,0,Theme.SPACE_16,0,0));

        Button primary=ui.primaryButton(hasWords?"开始复习":"完成复习",v->{if(hasWords)openReview(id,false);else confirmComplete(id);});
        card.addView(primary,margins(-1,-2,0,Theme.SPACE_20,0,0));
        LinearLayout secondary=ui.row();
        secondary.setGravity(Gravity.CENTER);
        secondary.addView(hasWords?ui.textButton("任意复习",v->openReview(id,true)):ui.textButton("稍后",v->snooze(id)));
        card.addView(secondary,margins(-1,-2,0,Theme.SPACE_4,0,0));

        clickable(card,v->details(id),.99f);
        content.addView(card,WordUi.lp());
    }

    private void dueRow(LinearLayout group,JSONObject task){
        long id=task.optLong("id");
        boolean hasWords=wordCount(task)>0;
        String subtitle="第 "+(task.optInt("stage")+1)+" / "+totalRounds(task)+" 轮 · "+dueLabel(task.optLong("due"));
        LinearLayout row=ui.item(group,0,task.optString("title"),subtitle,null,false,v->details(id));
        row.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_8),dp(Theme.SPACE_12),dp(Theme.SPACE_8));
        Button pill=hasWords?ui.actionPill("开始",0,v->openReview(id,false)):ui.actionPill("完成",0,v->confirmComplete(id));
        row.addView(pill,margins(-2,-2,Theme.SPACE_12,0,0,0));
    }

    /** Nothing due today: say so calmly and point at what comes next. */
    private void restCard(JSONObject next){
        long id=next.optLong("id");
        LinearLayout card=ui.card();
        card.setPadding(dp(Theme.SPACE_20),dp(Theme.SPACE_20),dp(Theme.SPACE_20),dp(wordCount(next)>0?Theme.SPACE_8:Theme.SPACE_20));
        card.addView(ui.type("下一组",Theme.T_HEADLINE));
        TextView detail=Theme.tnum(ui.type("「"+next.optString("title")+"」"+when(next.optLong("due"))+" 开始",Theme.T_CALLOUT));
        card.addView(detail,margins(-1,-2,0,Theme.SPACE_4,0,0));
        if(wordCount(next)>0){
            Button practice=ui.textButton("任意复习",v->openReview(id,true));
            card.addView(practice,margins(-2,-2,-Theme.SPACE_12,Theme.SPACE_8,0,0));
        }
        clickable(card,v->details(id),.99f);
        content.addView(card,WordUi.lp());
    }

    private void lessonCard(){
        LinearLayout card=ui.card();
        card.setPadding(dp(Theme.SPACE_16),dp(Theme.SPACE_16),dp(Theme.SPACE_12),dp(Theme.SPACE_12));
        LinearLayout top=ui.row();
        FrameLayout halo=new FrameLayout(this);
        halo.setBackground(Theme.oval(Theme.PRIMARY_SOFT));
        halo.addView(ui.icon(R.drawable.ic_book_open,Theme.ACCENT_TEXT),new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));
        top.addView(halo,margins(dp2(40),dp2(40),0,0,Theme.SPACE_12,0));
        LinearLayout copy=ui.col();
        TextView title=ui.type("Lesson 1",Theme.T_HEADLINE);
        copy.addView(title);
        copy.addView(ui.type("42 张内置单词卡",Theme.T_CAPTION));
        top.addView(copy,WordUi.weight());
        card.addView(top,WordUi.lp());

        LinearLayout actions=ui.row();
        actions.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        actions.addView(ui.textButton("打开校对",v->Sheet.confirm(this,"打开 Lesson 1？","将用内置 42 张卡替换当前草稿，不影响已创建的任务。","取消","打开",false,()->{
            try{
                Words.lesson(this);
                Motion.open(this,new Intent(this,WordEditorActivity.class).putExtra("quickReview",true));
            }catch(Exception e){error(e.getMessage()==null?"打开失败":e.getMessage());}
        })));
        JSONObject lessonTask=findTaskByTitle("Lesson 1");
        // Only offer free practice here when the lesson is not already on today's list above.
        boolean lessonListed=lessonTask!=null&&!lessonTask.optBoolean("done")&&lessonTask.optLong("due")<shiftDay(dayStart(System.currentTimeMillis()),1);
        if(lessonTask!=null&&wordCount(lessonTask)>0&&!lessonListed){
            long lessonId=lessonTask.optLong("id");
            actions.addView(ui.actionPill("任意复习",0,v->openReview(lessonId,true)),margins(-2,-2,Theme.SPACE_4,0,0,0));
        }
        card.addView(actions,margins(-1,-2,0,Theme.SPACE_8,0,0));
        content.addView(card,WordUi.lp());
    }

    private void completedSection(){
        List<JSONObject> done=taskList(true);
        // Dedicated small subtree so Motion.layout only animates this section (never the whole page)
        // and rapid expand/collapse taps interrupt cleanly.
        LinearLayout completedWrap=ui.col();
        LinearLayout header=ui.row();
        header.setPadding(dp(Theme.SPACE_4),dp(Theme.SPACE_12),dp(Theme.SPACE_4),dp(Theme.SPACE_12));
        header.setMinimumHeight(dp(Theme.TOUCH));
        header.setBackground(Theme.shape(this,Color.TRANSPARENT,Theme.RADIUS_CHIP));
        TextView label=ui.sectionLabel("已完成");
        header.addView(label);
        TextView count=Theme.tnum(ui.type(String.valueOf(done.size()),Theme.T_CAPTION));
        count.setTextColor(Theme.INK_2);
        header.addView(count,margins(-2,-2,Theme.SPACE_8,0,0,0));
        header.addView(new View(this),WordUi.weight());
        ImageView chevron=ui.icon(R.drawable.ic_chevron_down,Theme.INK_3);
        chevron.setRotation(completedExpanded?180:0);
        header.addView(chevron,new LinearLayout.LayoutParams(dp(Theme.ICON_SMALL),dp(Theme.ICON_SMALL)));
        clickable(header,v->{
            completedExpanded=!completedExpanded;
            header.setContentDescription(completedExpanded?"收起已完成":"展开已完成");
            Motion.rotate(chevron,completedExpanded?180:0);
            Motion.layout(completedWrap);
            fillCompleted(done);
        },.985f);
        header.setContentDescription(completedExpanded?"收起已完成":"展开已完成");
        completedWrap.addView(header,WordUi.lp());
        completedBody=ui.col();
        completedWrap.addView(completedBody,WordUi.lp());
        content.addView(completedWrap,margins(-1,-2,0,Theme.SPACE_12,0,0));
        fillCompleted(done);
    }

    private void fillCompleted(List<JSONObject> done){
        if(completedBody==null)return;
        completedBody.removeAllViews();
        if(!completedExpanded)return;
        LinearLayout rows=ui.col();
        Segmented filter=ui.segmented(new String[]{"今天完成","近 7 天","近 14 天","更早"},completedFilter,index->{
            completedFilter=index;
            Motion.layout(completedBody);
            fillCompletedRows(rows,done);
        });
        completedBody.addView(filter,WordUi.lp());
        completedBody.addView(rows,margins(-1,-2,0,Theme.SPACE_12,0,0));
        fillCompletedRows(rows,done);
    }

    private void fillCompletedRows(LinearLayout rows,List<JSONObject> done){
        rows.removeAllViews();
        long today=dayStart(System.currentTimeMillis());
        long start=completedFilter==0?today:shiftDay(today,completedFilter==1?-6:-13),end=shiftDay(today,1);
        LinearLayout group=ui.group();
        for(JSONObject t:done){
            JSONArray h=t.optJSONArray("history");
            if(h==null||h.length()==0)continue;
            long at=lastCompleted(t);
            boolean match=completedFilter==3?at<start:at>=start&&at<end;
            if(!match)continue;
            long id=t.optLong("id");
            ui.item(group,0,t.optString("title"),"完成于 "+when(at)+" · 共 "+totalRounds(t)+" 轮",null,true,v->details(id));
        }
        if(group.getChildCount()==0){
            if(done.isEmpty()){
                rows.addView(ui.empty(R.drawable.ic_circle_check,"还没有已完成的任务","完成全部轮次的任务会显示在这里。",null,null),WordUi.lp());
            }else{
                rows.addView(ui.empty(R.drawable.ic_calendar_days,"此时间范围没有已完成的任务","可切换到其他时间段，或在计划书架中查看全部记录。","查看全部计划",
                    v->Motion.open(this,new Intent(this,PlansActivity.class))),WordUi.lp());
            }
        }else rows.addView(group,WordUi.lp());
    }

    // ══ Calendar ══════════════════════════════════════════════════════════════
    private void calendarPage(){
        ui.largeTitle(content,"日历",null);
        LinearLayout card=ui.card();
        card.setClipToOutline(true);
        card.setPadding(dp(Theme.SPACE_8),dp(Theme.SPACE_8),dp(Theme.SPACE_8),dp(Theme.SPACE_12));

        LinearLayout head=ui.row();
        head.setPadding(dp(Theme.SPACE_12),0,0,0);
        monthTitle=Theme.tnum(ui.type("",Theme.T_HEADLINE));
        monthTitle.setMaxLines(1);
        monthTitle.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(monthTitle,WordUi.weight());
        calendarToday=ui.quietActionPill("今天",0,v->jumpToToday());
        head.addView(calendarToday,margins(-2,-2,Theme.SPACE_4,0,0,0));
        head.addView(ui.iconButton(R.drawable.ic_chevron_left,"上个月",v->shiftMonth(-1)),new LinearLayout.LayoutParams(dp(Theme.TOUCH),dp(Theme.TOUCH)));
        head.addView(ui.iconButton(R.drawable.ic_chevron_right,"下个月",v->shiftMonth(1)),new LinearLayout.LayoutParams(dp(Theme.TOUCH),dp(Theme.TOUCH)));
        card.addView(head,WordUi.lp());

        LinearLayout weekdays=ui.row();
        for(String label:new String[]{"一","二","三","四","五","六","日"}){
            TextView t=ui.type(label,Theme.T_CAPTION);
            t.setTextColor(Theme.INK_2);
            t.setGravity(Gravity.CENTER);
            weekdays.addView(t,new LinearLayout.LayoutParams(0,dp(28),1));
        }
        card.addView(weekdays,margins(-1,-2,0,Theme.SPACE_4,0,0));

        calendarGrid=new SwipeGrid(this);
        calendarGrid.setOrientation(LinearLayout.VERTICAL);
        card.addView(calendarGrid,WordUi.lp());
        card.addView(calendarLegend(),margins(-1,-2,0,Theme.SPACE_8,0,0));
        content.addView(card,margins(-1,-2,0,Theme.SPACE_20,0,0));

        calendarAgenda=ui.col();
        content.addView(calendarAgenda,WordUi.lp());
        fillMonth(0);
        fillAgenda(false);
    }

    /** Compact shape-and-colour key below the grid: today (ring), pending plan (solid dot), done history (hollow dot). */
    private LinearLayout calendarLegend(){
        LinearLayout bar=ui.row();
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(Theme.SPACE_8),dp(Theme.SPACE_4),dp(Theme.SPACE_8),0);
        GradientDrawable todayRing=Theme.oval(Color.TRANSPARENT);
        todayRing.setStroke(Math.max(1,dp(1.5f)),Theme.PRIMARY);
        addLegendItem(bar,todayRing,10,"今天",0);
        addLegendItem(bar,Theme.oval(Theme.PRIMARY),6,"待复习",Theme.SPACE_16);
        addLegendItem(bar,hollowDotDrawable(),6,"已完成",Theme.SPACE_16);
        return bar;
    }

    private void addLegendItem(LinearLayout bar,Drawable symbol,int sizeDp,String label,int leftMarginDp){
        View mark=new View(this);
        mark.setBackground(symbol);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bar.addView(mark,margins(dp2(sizeDp),dp2(sizeDp),leftMarginDp,0,Theme.SPACE_4,0));
        TextView t=ui.type(label,Theme.T_CAPTION);
        t.setTextColor(Theme.INK_2);
        bar.addView(t);
    }

    private GradientDrawable hollowDotDrawable(){
        GradientDrawable ring=Theme.oval(Color.TRANSPARENT);
        ring.setStroke(Math.max(1,dp(1.25f)),Theme.INK_2);
        return ring;
    }

    private void jumpToToday(){
        long now=System.currentTimeMillis();
        int direction=Long.compare(dayStart(now),dayStart(calendarDate));
        calendarDate=now;
        fillMonth(direction);
        fillAgenda(true);
    }

    private void shiftMonth(int delta){
        Calendar c=Calendar.getInstance();
        c.setTimeInMillis(calendarDate);
        c.set(Calendar.DAY_OF_MONTH,1);
        c.add(Calendar.MONTH,delta);
        calendarDate=c.getTimeInMillis();
        fillMonth(delta);
        fillAgenda(true);
    }

    /** Day → 2 when a pending plan falls on it, 1 when it only has completed history. */
    private Map<Long,Integer> monthMarks(long from,long to){
        Map<Long,Integer> marks=new HashMap<>();
        JSONArray all=Store.tasks(this);
        for(int i=0;i<all.length();i++){
            JSONObject task=all.optJSONObject(i);
            if(task==null)continue;
            long due=task.optLong("due");
            if(!task.optBoolean("done")&&due>=from&&due<to)marks.put(dayStart(due),2);
            JSONArray history=task.optJSONArray("history");
            if(history==null)continue;
            for(int j=0;j<history.length();j++){
                JSONObject h=history.optJSONObject(j);
                if(h==null)continue;
                long at=h.optLong("at");
                if(at>=from&&at<to&&!marks.containsKey(dayStart(at)))marks.put(dayStart(at),1);
            }
        }
        return marks;
    }

    private void fillMonth(int direction){
        if(calendarGrid==null)return;
        calendarGrid.removeAllViews();
        dayNums.clear();
        Calendar month=Calendar.getInstance();
        month.setTimeInMillis(calendarDate);
        month.set(Calendar.DAY_OF_MONTH,1);
        month.set(Calendar.HOUR_OF_DAY,0);month.set(Calendar.MINUTE,0);month.set(Calendar.SECOND,0);month.set(Calendar.MILLISECOND,0);
        int offset=(month.get(Calendar.DAY_OF_WEEK)+5)%7;
        int days=month.getActualMaximum(Calendar.DAY_OF_MONTH);
        monthTitle.setText(format("yyyy年M月",month.getTimeInMillis()));
        Calendar now=Calendar.getInstance();
        boolean currentMonth=now.get(Calendar.YEAR)==month.get(Calendar.YEAR)&&now.get(Calendar.MONTH)==month.get(Calendar.MONTH);
        calendarToday.setVisibility(currentMonth&&dayStart(calendarDate)==dayStart(now.getTimeInMillis())?View.GONE:View.VISIBLE);

        long first=month.getTimeInMillis();
        long last=shiftDay(first,days);
        Map<Long,Integer> marks=monthMarks(first,last);
        for(int week=0;week<6;week++){
            LinearLayout line=ui.row();
            for(int day=0;day<7;day++){
                int index=week*7+day-offset;
                long value=shiftDay(first,index);
                Calendar c=Calendar.getInstance();
                c.setTimeInMillis(value);
                boolean inMonth=index>=0&&index<days;
                Integer mark=marks.get(value);
                line.addView(dayCell(value,c.get(Calendar.DAY_OF_MONTH),inMonth,mark==null?0:mark),new LinearLayout.LayoutParams(0,dp(Theme.TOUCH),1));
            }
            calendarGrid.addView(line,WordUi.lp());
        }
        if(direction!=0)Motion.enter(calendarGrid,direction>0?1:-1);
        else{calendarGrid.animate().withEndAction(null).cancel();calendarGrid.setTranslationX(0f);calendarGrid.setAlpha(1f);}
    }

    private View dayCell(long value,int number,boolean inMonth,int mark){
        LinearLayout cell=ui.col();
        cell.setGravity(Gravity.CENTER);
        TextView num=Theme.tnum(ui.type(String.valueOf(number),Theme.T_BODY));
        num.setGravity(Gravity.CENTER);
        num.setIncludeFontPadding(false);
        cell.addView(num,new LinearLayout.LayoutParams(dp(36),dp(36)));
        View dot=new View(this);
        cell.addView(dot,margins(dp2(5),dp2(5),0,2,0,0));
        if(!inMonth){
            num.setTextColor(Theme.alpha(Theme.INK_3,.45f));
            return cell;
        }
        dayNums.put(value,num);
        paintDay(num,value);
        // Redundant shape + colour encoding for rounds: solid pine dot = pending plan, hollow ring = completed history.
        if(mark==2){
            dot.setBackground(Theme.oval(Theme.PRIMARY));
            dot.setContentDescription("有计划复习");
        }else if(mark==1){
            dot.setBackground(hollowDotDrawable());
            dot.setContentDescription("有完成记录");
        }else{
            dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        // Keep exact "yyyy年M月d日" contentDescription for TalkBack clarity and NativeSmokeTest compatibility.
        cell.setContentDescription(format("yyyy年M月d日",value));
        cell.setSelected(value==dayStart(calendarDate));
        cell.setClickable(true);
        cell.setFocusable(true);
        Theme.applyBorderlessRipple(cell,Theme.RIPPLE_LIGHT);
        cell.setOnClickListener(v->{
            long previous=dayStart(calendarDate);
            if(previous==value)return;
            calendarDate=value;
            Feedback.tick(v);
            // Repaint only the two affected cells so ripple and press spring finish undisturbed.
            TextView old=dayNums.get(previous);
            if(old!=null){
                paintDay(old,previous);
                if(old.getParent() instanceof View)((View)old.getParent()).setSelected(false);
            }
            paintDay(num,value);
            cell.setSelected(true);
            calendarToday.setVisibility(value==dayStart(System.currentTimeMillis())?View.GONE:View.VISIBLE);
            fillAgenda(true);
        });
        Motion.press(cell,.92f);
        return cell;
    }

    /**
     * Redundant non-colour-only state cues for calendar dates:
     * - Today + Selected: double bullseye (outer pine ring + inset filled pine disc, white medium)
     * - Selected (other day): solid filled pine disc, white medium
     * - Today (unselected): 1.5dp pine outline ring, pine medium
     * - Regular day: unframed ink regular
     */
    private void paintDay(TextView num,long value){
        boolean selected=value==dayStart(calendarDate);
        boolean today=value==dayStart(System.currentTimeMillis());
        if(selected&&today){
            GradientDrawable outer=Theme.oval(Color.TRANSPARENT);
            outer.setStroke(Math.max(1,dp(1.5f)),Theme.PRIMARY);
            LayerDrawable bullseye=new LayerDrawable(new Drawable[]{outer,Theme.oval(Theme.PRIMARY)});
            int inset=dp(3.5f);
            bullseye.setLayerInset(1,inset,inset,inset,inset);
            num.setBackground(bullseye);
            num.setTextColor(Color.WHITE);
            num.setTypeface(Theme.MEDIUM);
        }else if(selected){
            num.setBackground(Theme.oval(Theme.PRIMARY));
            num.setTextColor(Color.WHITE);
            num.setTypeface(Theme.MEDIUM);
        }else if(today){
            GradientDrawable ring=Theme.oval(Color.TRANSPARENT);
            ring.setStroke(Math.max(1,dp(1.5f)),Theme.ACCENT_TEXT);
            num.setBackground(ring);
            num.setTextColor(Theme.ACCENT_TEXT);
            num.setTypeface(Theme.MEDIUM);
        }else{
            num.setBackground(null);
            num.setTextColor(Theme.INK);
            num.setTypeface(Theme.REGULAR);
        }
    }

    private void fillAgenda(boolean animate){
        if(calendarAgenda==null)return;
        calendarAgenda.removeAllViews();
        long start=dayStart(calendarDate),end=shiftDay(start,1);
        final List<Object[]> events=new ArrayList<>();
        JSONArray all=Store.tasks(this);
        for(int i=0;i<all.length();i++){
            JSONObject task=all.optJSONObject(i);
            if(task==null)continue;
            long id=task.optLong("id"),due=task.optLong("due");
            if(!task.optBoolean("done")&&due>=start&&due<end)
                events.add(new Object[]{due,task.optString("title"),"计划复习 · 第 "+(task.optInt("stage")+1)+" 轮",id,true});
            JSONArray history=task.optJSONArray("history");
            if(history==null)continue;
            for(int j=0;j<history.length();j++){
                JSONObject h=history.optJSONObject(j);
                if(h==null)continue;
                long at=h.optLong("at");
                if(at>=start&&at<end)events.add(new Object[]{at,task.optString("title"),"完成第 "+h.optInt("stage")+" 轮",id,false});
            }
        }
        Collections.sort(events,(a,b)->Long.compare((Long)a[0],(Long)b[0]));
        boolean isToday=start==dayStart(System.currentTimeMillis());
        ui.section(calendarAgenda,(isToday?"今天 · ":"")+format("M月d日",start)+" "+format("EEEE",start),events.isEmpty()?null:events.size()+" 项");
        if(events.isEmpty()){
            calendarAgenda.addView(ui.empty(R.drawable.ic_calendar_days,"当天没有计划或完成记录",
                isToday?"今天暂无到期或已完成的复习任务。":"有计划复习或完成记录的日期会在上方日历打点标注。",
                isToday?"去录词":"回到今天",
                isToday?v->Motion.open(this,new Intent(this,ImportActivity.class)):v->jumpToToday()),WordUi.lp());
        }else{
            LinearLayout group=ui.group();
            for(Object[] e:events)agendaRow(group,(Long)e[0],(String)e[1],(String)e[2],(Long)e[3],(Boolean)e[4]);
            calendarAgenda.addView(group,WordUi.lp());
        }
        if(animate)Motion.enter(calendarAgenda);
    }

    private void agendaRow(LinearLayout group,long time,String title,String subtitle,long id,boolean plan){
        ui.divide(group,Theme.ROW_PAD+56);
        LinearLayout row=ui.row();
        row.setMinimumHeight(dp(60));
        row.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_12),dp(Theme.ROW_PAD),dp(Theme.SPACE_12));
        TextView t=Theme.tnum(ui.type(clock(time),Theme.T_CALLOUT));
        t.setTypeface(Theme.MEDIUM);
        t.setSingleLine(true);
        t.setMinWidth(dp(52));
        t.setTextColor(plan?Theme.ACCENT_TEXT:Theme.INK_2);
        row.addView(t,margins(-2,-2,0,0,Theme.SPACE_12,0));
        LinearLayout copy=ui.col();
        TextView name=ui.type(title,Theme.T_BODY);
        name.setTypeface(Theme.MEDIUM);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(name);
        TextView sub=Theme.tnum(ui.type(subtitle,Theme.T_CAPTION));
        sub.setTextColor(Theme.INK_2);
        copy.addView(sub,margins(-1,-2,0,2,0,0));
        row.addView(copy,WordUi.weight());
        clickable(row,v->details(id),.985f);
        group.addView(row,WordUi.lp());
    }

    /**
     * Month grid with 1:1 horizontal follow, velocity-handed month switch or spring-back, vertical
     * scroll direction lock, multi-touch guard, and full interruptibility while leaving taps to
     * individual day cells.
     */
    private final class SwipeGrid extends LinearLayout {
        private final int slop;
        private final float flingVelocity;
        private float downRawX,downRawY,dragOriginX,startTransX;
        private int activePointerId=MotionEvent.INVALID_POINTER_ID;
        private boolean swiping,lockedVertical,returning,committing;
        private int pendingDelta;
        private VelocityTracker tracker;

        SwipeGrid(Context c){
            super(c);
            slop=ViewConfiguration.get(c).getScaledTouchSlop();
            flingVelocity=dp(480);
        }

        private void recycleTracker(){
            if(tracker!=null){tracker.recycle();tracker=null;}
        }

        /** Feeds screen-space coordinates so translating this grid never corrupts velocity readings. */
        private void trackRaw(MotionEvent e){
            if(tracker==null)return;
            MotionEvent copy=MotionEvent.obtain(e);
            copy.setLocation(e.getRawX(),e.getRawY());
            tracker.addMovement(copy);
            copy.recycle();
        }

        private void cancelMultiTouch(){
            recycleTracker();
            activePointerId=MotionEvent.INVALID_POINTER_ID;
            lockedVertical=true;
            if(swiping){
                swiping=false;
                returning=true;
                Motion.springBackX(this,0f);
            }
        }

        private void beginTouch(MotionEvent e){
            if(committing){
                // Interrupt outgoing commit slide immediately so the next month is ready without waiting.
                animate().withEndAction(null).cancel();
                int d=pendingDelta;
                committing=false;
                pendingDelta=0;
                if(d!=0)shiftMonth(d);
            }
            activePointerId=e.getPointerId(0);
            downRawX=e.getRawX();
            downRawY=e.getRawY();
            lockedVertical=false;
            swiping=false;
            recycleTracker();
            tracker=VelocityTracker.obtain();
            trackRaw(e);

            float curX=getTranslationX();
            if(Math.abs(curX)>1f){
                animate().withEndAction(null).cancel();
                if(returning){
                    // Catching a springing-back grid mid-flight: resume 1:1 from its current X.
                    startTransX=curX;
                    dragOriginX=downRawX;
                    swiping=true;
                    if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                }else{
                    // Mid Motion.enter slide: settle immediately so day taps are never blocked.
                    setTranslationX(0f);
                    setAlpha(1f);
                    startTransX=0f;
                }
            }else{
                returning=false;
                startTransX=0f;
            }
        }

        private boolean tryActivateSwipe(MotionEvent e){
            if(lockedVertical||activePointerId==MotionEvent.INVALID_POINTER_ID)return false;
            if(e.findPointerIndex(activePointerId)<0)return false;
            float dx=e.getRawX()-downRawX,dy=e.getRawY()-downRawY;
            // Vertical scroll wins once vertical travel passes touch slop — never hijack page scroll.
            if(Math.abs(dy)>slop&&Math.abs(dy)>Math.abs(dx)){lockedVertical=true;return false;}
            if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.35f){
                swiping=true;
                returning=false;
                dragOriginX=e.getRawX();
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            return false;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e){
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    beginTouch(e);
                    return swiping;
                case MotionEvent.ACTION_POINTER_DOWN:
                    cancelMultiTouch();
                    return false;
                case MotionEvent.ACTION_MOVE:
                    trackRaw(e);
                    return swiping||tryActivateSwipe(e);
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    recycleTracker();
                    activePointerId=MotionEvent.INVALID_POINTER_ID;
                    return false;
                default:
                    return false;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                // beginTouch already initialized state in onInterceptTouchEvent.
                return true;
            }
            if(action==MotionEvent.ACTION_POINTER_DOWN){
                cancelMultiTouch();
                return true;
            }
            if(action==MotionEvent.ACTION_MOVE){
                if(activePointerId==MotionEvent.INVALID_POINTER_ID||e.findPointerIndex(activePointerId)<0)return true;
                trackRaw(e);
                if(!swiping&&!tryActivateSwipe(e))return true;
                float transX=startTransX+(e.getRawX()-dragOriginX);
                setTranslationX(transX);
                float w=Math.max(dp(240),getWidth());
                setAlpha(1f-Math.min(.28f,Math.abs(transX)/w*.45f));
                return true;
            }
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                float vx=0f;
                if(tracker!=null&&activePointerId!=MotionEvent.INVALID_POINTER_ID){
                    tracker.computeCurrentVelocity(1000);
                    vx=tracker.getXVelocity();
                }
                recycleTracker();
                activePointerId=MotionEvent.INVALID_POINTER_ID;
                if(swiping){
                    swiping=false;
                    float transX=getTranslationX();
                    float w=Math.max(dp(240),getWidth());
                    float distThreshold=Math.min(dp(84),w*.28f);
                    boolean flingCommit=Math.abs(vx)>=flingVelocity&&Math.abs(transX)>=dp(20)&&transX*vx>0f;
                    boolean flingCancel=Math.abs(vx)>=flingVelocity&&transX*vx<0f;
                    boolean commit=action==MotionEvent.ACTION_UP&&!flingCancel&&(Math.abs(transX)>=distThreshold||flingCommit);
                    if(commit){
                        final int delta=transX<0f?1:-1;
                        Feedback.tick(this);
                        float targetX=-delta*Math.max(dp(56),w*.24f);
                        committing=true;
                        pendingDelta=delta;
                        returning=false;
                        Motion.swipeOutX(this,targetX,vx,()->{
                            committing=false;
                            pendingDelta=0;
                            shiftMonth(delta);
                        });
                    }else{
                        returning=true;
                        Motion.springBackX(this,vx);
                    }
                }
                return true;
            }
            return true;
        }

        @Override protected void onDetachedFromWindow(){
            recycleTracker();
            animate().withEndAction(null).cancel();
            super.onDetachedFromWindow();
        }
    }

    // ══ 我的: statistics, practice, settings ══════════════════════════════════
    private String[] settingNames(){return new String[]{"复习计划","复习与拼写","声音与触感","提醒时段","AI","权限管理","外观与主题"};}

    private void profilePage(){
        if(settingsCategory>=0){categoryPage();return;}
        ui.largeTitle(content,"我的",null);
        statistics();

        ui.section(content,"练习",null);
        LinearLayout practice=ui.group();
        ui.item(practice,R.drawable.ic_book_x,"错题本","集中复习反复出错的单词",null,true,v->Motion.open(this,new Intent(this,WrongBookActivity.class)));
        ui.item(practice,R.drawable.ic_layers,"词汇关系","近义、词形和归纳，复习时一起出现",null,true,v->Motion.open(this,new Intent(this,RelationActivity.class)));
        ui.item(practice,R.drawable.ic_pen_line,"创造力造句","用学过的词写句子，AI 帮你批改",null,true,v->Motion.open(this,new Intent(this,CreateActivity.class)));
        ui.item(practice,R.drawable.ic_file_text,"AI 翻译训练","在语境里练习中英文转换",null,true,v->Motion.open(this,new Intent(this,PracticeSetupActivity.class).putExtra("translationOnly",true)));
        ui.item(practice,R.drawable.ic_shield_check,"数据备份与恢复","导出或恢复学习资料，不含 API Key",null,true,v->Motion.open(this,new Intent(this,BackupActivity.class)));
        content.addView(practice,WordUi.lp());

        ui.section(content,"设置",null);
        LinearLayout settings=ui.group();
        String[] names=settingNames();
        int[] icons={R.drawable.ic_repeat,R.drawable.ic_spell_check,R.drawable.ic_volume_2,R.drawable.ic_clock,R.drawable.ic_sparkles,R.drawable.ic_shield_check,R.drawable.ic_settings_2};
        String[] notes={"默认间隔与自定义轮次","卡片正面、拼写方式","朗读、音效与触感",windowSummary(),aiSummary(),permissionSummary(),AppThemeStore.load(this).summary()};
        for(int i=0;i<names.length;i++){
            final int category=i;
            ui.item(settings,icons[i],names[i],notes[i],null,true,v->openSettingsCategory(category));
        }
        content.addView(settings,WordUi.lp());
    }

    private String windowSummary(){
        String windows=Store.prefs(this).getString("windows","");
        if(!ReminderWindows.restricted(this)||windows.isEmpty())return "全天可提醒";
        return windows.replace(",","、");
    }
    private String aiSummary(){return AiSettings.summary(this);}
    private String permissionSummary(){
        boolean exactOk=!Notifications.exactPermissionNeeded(this)||Notifications.exactAllowed(this);
        if(Notifications.enabled(this)&&exactOk)return "通知与精确提醒均已开启";
        return "有权限未开启，提醒可能不准时";
    }

    private void statistics(){
        Map<Long,Integer> counts=new HashMap<>();
        int total=0;
        JSONArray all=Store.tasks(this);
        for(int i=0;i<all.length();i++){
            JSONObject task=all.optJSONObject(i);
            if(task==null)continue;
            JSONArray history=task.optJSONArray("history");
            if(history==null)continue;
            for(int j=0;j<history.length();j++){
                JSONObject entry=history.optJSONObject(j);
                if(entry==null||entry.optLong("at")<=0)continue;
                long day=dayStart(entry.optLong("at"));
                Integer old=counts.get(day);
                counts.put(day,old==null?1:old+1);
                total++;
            }
        }
        long today=dayStart(System.currentTimeMillis());
        long cursor=counts.containsKey(today)?today:counts.containsKey(shiftDay(today,-1))?shiftDay(today,-1):-1;
        int streak=0;
        while(cursor>0&&counts.containsKey(cursor)){streak++;cursor=shiftDay(cursor,-1);}

        ui.section(content,"复习统计",null);
        LinearLayout card=ui.card();

        // Count-up plays only on the very first visit to 我的; re-entering the tab or refreshing stays static.
        boolean playCount=animateNumbers&&!statsCountPlayed;
        if(playCount)statsCountPlayed=true;

        LinearLayout stats=ui.row();
        stats.setGravity(Gravity.TOP);
        stat(stats,total,"完成轮次",playCount);
        stat(stats,counts.size(),"活跃天数",playCount);
        stat(stats,streak,"连续天数",playCount);
        card.addView(stats,WordUi.lp());

        // 12 weeks, Monday-first rows, current week last.
        Calendar c=Calendar.getInstance();
        c.setTimeInMillis(today);
        int weekdayIndex=(c.get(Calendar.DAY_OF_WEEK)+5)%7;
        long start=shiftDay(shiftDay(today,-weekdayIndex),-77);
        int recentRounds=0,recentDays=0;
        LinearLayout grid=ui.col();
        for(int row=0;row<7;row++){
            LinearLayout cells=ui.row();
            for(int col=0;col<12;col++){
                long date=shiftDay(start,col*7+row);
                Square cell=new Square(this);
                if(date<=today){
                    Integer value=counts.get(date);
                    int n=value==null?0:value;
                    if(n>0){recentRounds+=n;recentDays++;}
                    cell.setBackground(Theme.shape(this,heat(n),3));
                    cell.setContentDescription(format("M月d日",date)+" 完成 "+n+" 轮");
                }
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
                p.setMargins(dp(1.5f),dp(1.5f),dp(1.5f),dp(1.5f));
                cells.addView(cell,p);
            }
            grid.addView(cells,WordUi.lp());
        }
        card.addView(grid,margins(-1,-2,0,Theme.SPACE_20,0,0));

        // Summary stays on its own full-width line (starting with "完成 N 轮") so 360dp @ 1.3x never crowds the legend.
        TextView caption=Theme.tnum(ui.type("完成 "+recentRounds+" 轮 · 活跃 "+recentDays+" 天",Theme.T_CAPTION));
        caption.setTextColor(Theme.INK_2);
        card.addView(caption,margins(-1,-2,0,Theme.SPACE_12,0,0));

        LinearLayout legend=ui.row();
        legend.setContentDescription("最近 12 周热力图图例，从 0 轮到 4 轮及以上");
        TextView range=Theme.tnum(ui.type("最近 12 周",Theme.T_CAPTION));
        range.setTextColor(Theme.INK_2);
        legend.addView(range,WordUi.weight());
        TextView less=ui.type("少",Theme.T_CAPTION);
        less.setTextColor(Theme.INK_2);
        legend.addView(less,margins(-2,-2,Theme.SPACE_8,0,Theme.SPACE_4,0));
        for(int n:new int[]{0,1,2,4}){
            View swatch=new View(this);
            swatch.setBackground(n==0?Theme.shape(this,heat(n),2,Theme.HAIRLINE,1):Theme.shape(this,heat(n),2));
            swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            legend.addView(swatch,margins(dp2(10),dp2(10),2,0,2,0));
        }
        TextView more=ui.type("多",Theme.T_CAPTION);
        more.setTextColor(Theme.INK_2);
        legend.addView(more,margins(-2,-2,Theme.SPACE_4,0,0,0));
        card.addView(legend,margins(-1,-2,0,Theme.SPACE_4,0,0));
        content.addView(card,WordUi.lp());
    }

    private static int heat(int n){
        if(n==0)return Theme.SUNK;
        if(n==1)return Theme.PRIMARY_SOFT;
        if(Theme.DARK)return n<4?Theme.PRIMARY:Theme.PRIMARY_TINT;
        return n<4?Theme.PRIMARY_TINT:Theme.PRIMARY;
    }

    private void stat(LinearLayout parent,int value,String label,boolean playCount){
        LinearLayout col=ui.col();
        TextView number=Theme.tnum(ui.type("0",Theme.T_TITLE));
        number.setMaxLines(1);
        if(playCount)Motion.count(number,value,"");else number.setText(String.valueOf(value));
        col.addView(number);
        TextView labelView=ui.type(label,Theme.T_CAPTION);
        labelView.setTextColor(Theme.INK_2);
        col.addView(labelView,margins(-2,-2,0,2,0,0));
        parent.addView(col,WordUi.weight());
    }

    /** Square heat-map cell: height follows the weighted width. */
    private static final class Square extends View {
        Square(Context c){super(c);}
        @Override protected void onMeasure(int w,int h){int size=MeasureSpec.getSize(w);setMeasuredDimension(size,size);}
    }

    // ── Settings categories ──────────────────────────────────────────────────
    private void openSettingsCategory(int category){
        if(changingPage)return;
        profileScrollY=scroll.getScrollY();
        settingsCategory=category;
        // A freshly opened category starts at the top; the remembered offset only belongs to the
        // category it was captured in, so it must not leak into this one after a rotation.
        categoryScrollY=0;
        render();
        Motion.enter(content,1);
    }

    private void leaveSettingsCategory(){
        if(changingPage)return;
        if(!commitSettings())return;
        settingsCategory=-1;
        renderPage(false);
        int y=profileScrollY;
        scroll.post(()->scroll.scrollTo(0,y));
        Motion.enter(content,-1);
    }

    /** Auto-save contract: a category saves when left; only real changes announce themselves. */
    private boolean commitSettings(){
        if(saveSettings==null)return true;
        boolean changed=settingsDraft!=null&&settingsDraftStart!=null&&!settingsDraftStart.equals(settingsDraft.value());
        if(!saveSettings.get())return false;
        if(changed&&settingsCategory>=0)toast("已保存「"+settingNames()[settingsCategory]+"」");
        return true;
    }

    private void categoryPage(){
        if(settingsCategory==0)intervalSettings();
        else if(settingsCategory==1)reviewSettings();
        else if(settingsCategory==2)soundSettings();
        else if(settingsCategory==3)windowSettings();
        else if(settingsCategory==4)aiSettings();
        else if(settingsCategory==5)permissionSettings();
        else appearanceSettings();
        settingsDraftStart=settingsDraft==null?null:settingsDraft.value();
    }

    private void appearanceSettings(){
        AppTheme current=AppThemeStore.load(this);
        CardStyle currentCard=CardStyleStore.load(this);
        String activePreset=AppTheme.matchingPreset(current,currentCard);

        ui.section(content,"完整设计预设",activePreset.isEmpty()?"自定义组合":null);
        LinearLayout presetGroup=ui.group();
        for(AppTheme.DesignPreset preset:AppTheme.PRESETS){
            boolean selected=preset.id.equals(activePreset);
            ui.divide(presetGroup,Theme.ROW_PAD);
            LinearLayout row=ui.row();
            row.setMinimumHeight(dp(68));
            row.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_12),dp(Theme.ROW_PAD),dp(Theme.SPACE_12));

            AppTheme.StyleOption styleOpt=AppTheme.findStyle(preset.styleId);
            int bgHex=Theme.DARK?styleOpt.darkPreviewBg:styleOpt.lightPreviewBg;
            int acHex=Theme.DARK?styleOpt.darkPreviewAccent:styleOpt.lightPreviewAccent;
            row.addView(presetGlyph(preset.layoutMode,bgHex,acHex),margins(dp2(38),dp2(38),0,0,Theme.SPACE_12,0));

            LinearLayout copy=ui.col();
            TextView title=ui.type(preset.label,Theme.T_BODY);
            title.setTypeface(Theme.MEDIUM);
            if(selected)title.setTextColor(Theme.ACCENT_TEXT);
            copy.addView(title);
            TextView detail=ui.type(preset.summary,Theme.T_CAPTION);
            detail.setTextColor(Theme.INK_2);
            copy.addView(detail,margins(-1,-2,0,2,0,0));
            row.addView(copy,WordUi.weight());

            if(selected){
                row.addView(ui.icon(R.drawable.ic_check,Theme.ACCENT_TEXT),new LinearLayout.LayoutParams(dp(20),dp(20)));
            }
            clickable(row,v->{
                AppTheme nextTheme=AppThemeStore.load(this).applyPreset(preset.id);
                CardStyle nextCard=AppTheme.applyPresetToCard(CardStyleStore.load(this),preset.id);
                CardStyleStore.save(this,nextCard);
                applyGlobalTheme(nextTheme);
            },.985f);
            presetGroup.addView(row,WordUi.lp());
        }
        content.addView(presetGroup,WordUi.lp());
        ui.note(content,"一键切换完整视觉风格、卡片布局与进度样式；仅更新外观偏好，不会重置学习记录、自定义卡片图片/短句/纹样或语音设置。");

        ui.section(content,"视觉风格",null);
        LinearLayout styleGroup=ui.group();
        for(AppTheme.StyleOption opt:AppTheme.STYLES){
            boolean selected=opt.id.equals(current.style);
            ui.divide(styleGroup,Theme.ROW_PAD);
            LinearLayout row=ui.row();
            row.setMinimumHeight(dp(64));
            row.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_12),dp(Theme.ROW_PAD),dp(Theme.SPACE_12));

            // Dual swatch preview showing surface + primary accent for the active light/dark state.
            FrameLayout swatch=new FrameLayout(this);
            int bgHex=Theme.DARK?opt.darkPreviewBg:opt.lightPreviewBg;
            int acHex=Theme.DARK?opt.darkPreviewAccent:opt.lightPreviewAccent;
            swatch.setBackground(Theme.shape(this,bgHex,Theme.RADIUS_CHIP,Theme.HAIRLINE,1));
            View dot=new View(this);
            dot.setBackground(Theme.oval(acHex));
            swatch.addView(dot,new FrameLayout.LayoutParams(dp(14),dp(14),Gravity.CENTER));
            LinearLayout.LayoutParams swLp=new LinearLayout.LayoutParams(dp(34),dp(34));
            swLp.rightMargin=dp(Theme.SPACE_12);
            row.addView(swatch,swLp);

            LinearLayout copy=ui.col();
            TextView title=ui.type(opt.label,Theme.T_BODY);
            title.setTypeface(Theme.MEDIUM);
            if(selected)title.setTextColor(Theme.ACCENT_TEXT);
            copy.addView(title);
            TextView detail=ui.type(opt.detail,Theme.T_CAPTION);
            detail.setTextColor(Theme.INK_2);
            copy.addView(detail,margins(-1,-2,0,2,0,0));
            row.addView(copy,WordUi.weight());

            if(selected){
                row.addView(ui.icon(R.drawable.ic_check,Theme.ACCENT_TEXT),new LinearLayout.LayoutParams(dp(20),dp(20)));
            }
            clickable(row,v->{
                if(opt.id.equals(AppThemeStore.load(this).style))return;
                applyGlobalTheme(AppThemeStore.load(this).withStyle(opt.id));
            },.985f);
            styleGroup.addView(row,WordUi.lp());
        }
        content.addView(styleGroup,WordUi.lp());

        ui.section(content,"强调色",null);
        LinearLayout accentGroup=ui.group();
        LinearLayout accentBox=ui.col();
        accentBox.setPadding(dp(Theme.ROW_PAD),dp(14),dp(Theme.ROW_PAD),dp(Theme.ROW_PAD));
        TextView accentTitle=ui.type("按钮与选中态的强调色",Theme.T_BODY);
        accentTitle.setTypeface(Theme.MEDIUM);
        accentBox.addView(accentTitle);
        accentBox.addView(accentSwatches(current),margins(-1,-2,0,Theme.SPACE_12,0,0));
        accentGroup.addView(accentBox,WordUi.lp());
        content.addView(accentGroup,WordUi.lp());
        ui.note(content,"「跟随风格」使用当前视觉风格自带的强调色；也可以固定为某一种，颜色会自动适配浅色与深色。");

        ui.section(content,"导航栏外观",null);
        LinearLayout glassGroup=ui.group();
        LinearLayout glassBox=ui.col();
        glassBox.setPadding(dp(Theme.ROW_PAD),dp(14),dp(Theme.ROW_PAD),dp(Theme.ROW_PAD));
        TextView glassTitle=ui.type("底部导航的玻璃效果",Theme.T_BODY);
        glassTitle.setTypeface(Theme.MEDIUM);
        glassBox.addView(glassTitle);
        int glassIdx=AppTheme.GLASS_FROSTED.equals(current.glassMode)?1:(AppTheme.GLASS_SOLID.equals(current.glassMode)?2:0);
        Segmented glassSeg=ui.segmented(new String[]{"自适应","磨砂","不透明"},glassIdx,idx->{
            String next=idx==1?AppTheme.GLASS_FROSTED:(idx==2?AppTheme.GLASS_SOLID:AppTheme.GLASS_ADAPTIVE);
            if(next.equals(AppThemeStore.load(this).glassMode))return;
            applyGlobalTheme(AppThemeStore.load(this).withGlassMode(next));
        });
        glassBox.addView(glassSeg,margins(-1,-2,0,Theme.SPACE_12,0,0));
        glassGroup.addView(glassBox,WordUi.lp());
        content.addView(glassGroup,WordUi.lp());
        ui.note(content,"自适应保留半透明玻璃，内容可从下方穿过；磨砂提高不透明度；不透明完全取消半透明，适合对透明效果敏感或低性能设备。");

        ui.section(content,"明暗模式",null);
        LinearLayout nightGroup=ui.group();
        int nightIdx=AppTheme.NIGHT_LIGHT.equals(current.nightMode)?1:(AppTheme.NIGHT_DARK.equals(current.nightMode)?2:0);
        LinearLayout nightBox=ui.col();
        nightBox.setPadding(dp(Theme.ROW_PAD),dp(14),dp(Theme.ROW_PAD),dp(Theme.ROW_PAD));
        TextView nightTitle=ui.type("应用明暗策略",Theme.T_BODY);
        nightTitle.setTypeface(Theme.MEDIUM);
        nightBox.addView(nightTitle);
        Segmented nightSeg=ui.segmented(new String[]{"跟随系统","始终浅色","始终深色"},nightIdx,idx->{
            String next=idx==1?AppTheme.NIGHT_LIGHT:(idx==2?AppTheme.NIGHT_DARK:AppTheme.NIGHT_SYSTEM);
            if(next.equals(AppThemeStore.load(this).nightMode))return;
            applyGlobalTheme(AppThemeStore.load(this).withNightMode(next));
        });
        nightBox.addView(nightSeg,margins(-1,-2,0,Theme.SPACE_12,0,0));
        nightGroup.addView(nightBox,WordUi.lp());
        content.addView(nightGroup,WordUi.lp());
        ui.note(content,"切换后会同步应用到主页、复习、设置、弹窗、图标及系统状态栏/导航栏。");

        ui.section(content,"复习卡片外观",null);
        LinearLayout cardGroup=ui.group();
        LinearLayout cardRow=ui.item(cardGroup,0,"复习卡片外观",CardStyleStore.load(this).summary(),null,true,v->Motion.open(this,new Intent(this,CardStyleActivity.class)));
        cardStyleSummary=subtitleView(cardRow);
        content.addView(cardGroup,WordUi.lp());
        ui.note(content,"自定义卡片背景（本地图片、渐变、纯色）与底部短句、纹样、图片在切换全局主题后会完整保留；默认纸面随当前风格与明暗自动适配。");

        ui.gap(content,Theme.SPACE_16);
        content.addView(ui.dangerTextButton("恢复默认主题",v->{
            if(AppThemeStore.load(this).isDefault()){toast("当前已是默认主题");return;}
            AppThemeStore.reset(this);
            toast("已恢复默认外观与主题");
            recreate();
        }));
    }

    private void applyGlobalTheme(AppTheme next){
        AppThemeStore.save(this,next);
        recreate();
    }

    /** Compact architectural thumbnail distinguishing classic framed, 3-layer stacked, and full-bleed presets. */
    private View presetGlyph(String layoutMode,int bgHex,int accentHex){
        FrameLayout box=new FrameLayout(this);
        box.setBackground(Theme.shape(this,bgHex,10,Theme.HAIRLINE,1));
        int surfaceHex=Theme.DARK?Theme.SUNK:Theme.SURFACE;
        if(CardStyle.LAYOUT_STACKED.equals(layoutMode)){
            View back=new View(this);
            back.setBackground(Theme.shape(this,Theme.alpha(accentHex,.28f),5));
            FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(dp(20),dp(22),Gravity.CENTER);
            bp.topMargin=dp(4);
            box.addView(back,bp);
            View top=new View(this);
            top.setBackground(Theme.shape(this,surfaceHex,5,accentHex,1.2f));
            FrameLayout.LayoutParams tp=new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER);
            tp.bottomMargin=dp(3);
            box.addView(top,tp);
        }else if(CardStyle.LAYOUT_IMMERSIVE.equals(layoutMode)){
            View full=new View(this);
            full.setBackground(Theme.shape(this,Theme.alpha(accentHex,.24f),8));
            box.addView(full,new FrameLayout.LayoutParams(-1,-1));
            View bar=new View(this);
            bar.setBackground(Theme.oval(accentHex));
            FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(dp(9),dp(9),Gravity.TOP|Gravity.START);
            bp.leftMargin=dp(6);bp.topMargin=dp(6);
            box.addView(bar,bp);
        }else{
            View card=new View(this);
            card.setBackground(Theme.shape(this,surfaceHex,6,Theme.HAIRLINE,1));
            FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER);
            box.addView(card,cp);
            View dot=new View(this);
            dot.setBackground(Theme.oval(accentHex));
            box.addView(dot,new FrameLayout.LayoutParams(dp(8),dp(8),Gravity.CENTER));
        }
        return box;
    }

    /**
     * Accent picker. Each swatch is a 48dp touch target with a true-circle fill (circles stay
     * circular per the shape rule); the active one also carries a check so selection is not colour-only.
     * Six targets are 288dp, which is wider than the group's content on a 320dp phone, and the group
     * clips to its outline — so the row scrolls sideways rather than losing its last swatch.
     */
    private View accentSwatches(AppTheme current){
        LinearLayout row=ui.row();
        row.setGravity(Gravity.START);
        boolean dark=Theme.DARK;
        for(AppTheme.AccentOption option:AppTheme.ACCENTS){
            boolean selected=option.id.equals(current.accent);
            boolean follow=AppTheme.ACCENT_THEME.equals(option.id);
            int fill=follow?(dark?AppTheme.findStyle(current.style).darkPreviewAccent:AppTheme.findStyle(current.style).lightPreviewAccent)
                :(dark?option.darkColor:option.color);

            FrameLayout target=new FrameLayout(this);
            target.setMinimumWidth(dp(Theme.TOUCH));
            target.setMinimumHeight(dp(Theme.TOUCH));
            target.setContentDescription(option.label+(selected?"，已选中":""));
            View disc=new View(this);
            disc.setBackground(Theme.oval(fill));
            disc.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams discLp=new FrameLayout.LayoutParams(dp(30),dp(30),Gravity.CENTER);
            target.addView(disc,discLp);
            if(selected){
                // White check on the disc reads on every accent in both modes; the tint is the one
                // thing that follows the accent, the mark itself always contrasts with the fill.
                ImageView mark=ui.icon(R.drawable.ic_check,Theme.ON_PRIMARY);
                mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                target.addView(mark,new FrameLayout.LayoutParams(dp(16),dp(16),Gravity.CENTER));
            }
            clickable(target,v->{
                if(option.id.equals(AppThemeStore.load(this).accent))return;
                applyGlobalTheme(AppThemeStore.load(this).withAccent(option.id));
            },.9f);
            row.addView(target,new LinearLayout.LayoutParams(dp(Theme.TOUCH),dp(Theme.TOUCH)));
        }
        HorizontalScrollView scroller=new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        // Wrap-content on both axes: inside a horizontal scroller the child is measured with an
        // unspecified width, and a match-parent height would stretch the row to the page height.
        scroller.addView(row,new FrameLayout.LayoutParams(-2,-2));
        return scroller;
    }

    private static TextView subtitleView(LinearLayout row){
        if(row==null)return null;
        for(int i=0;i<row.getChildCount();i++){
            View child=row.getChildAt(i);
            if(child instanceof LinearLayout){
                LinearLayout copy=(LinearLayout)child;
                if(copy.getChildCount()>1&&copy.getChildAt(1) instanceof TextView){
                    return (TextView)copy.getChildAt(1);
                }
            }
        }
        return null;
    }

    private String[] readIntervals(){
        String stored=Store.prefs(this).getString("intervals",Store.DEFAULT_INTERVALS).trim();
        String[] parts=stored.split(",");
        if(parts.length!=8)return Store.DEFAULT_INTERVALS.split(",");
        for(String part:parts){
            try{if(Long.parseLong(part)<1)return Store.DEFAULT_INTERVALS.split(",");}
            catch(Exception e){return Store.DEFAULT_INTERVALS.split(",");}
        }
        return parts;
    }

    private String prettyMinutes(long minutes){
        if(minutes<60)return minutes+" 分钟";
        if(minutes%1440==0)return (minutes/1440)+" 天";
        if(minutes%60==0)return (minutes/60)+" 小时";
        return (minutes/60)+" 小时 "+(minutes%60)+" 分钟";
    }

    /** Live caption under a round: “= 12 小时 · 默认 5 分钟”, or a gentle range hint while invalid. */
    private void describeInterval(TextView hint,EditText field,long fallback){
        long n;
        try{n=Long.parseLong(field.getText().toString().trim());}catch(Exception e){n=-1;}
        if(n<1||n>5256000){hint.setText("请输入 1–5256000 分钟");hint.setTextColor(Theme.DANGER);return;}
        if(n==fallback){hint.setText("默认 "+prettyMinutes(fallback));hint.setTextColor(Theme.INK_2);}
        else{hint.setText("= "+prettyMinutes(n)+" · 默认 "+prettyMinutes(fallback));hint.setTextColor(Theme.ACCENT_TEXT);}
    }

    private void intervalSettings(){
        ui.section(content,"默认复习间隔","分钟");
        String[] defaults=Store.DEFAULT_INTERVALS.split(","),values=readIntervals();
        String[] names={"第 1 轮","第 2 轮","第 3 轮","第 4 轮","第 5 轮","第 6 轮","第 7 轮","第 8 轮（可选）"};
        EditText[] fields=new EditText[8];
        LinearLayout group=ui.group();
        for(int i=0;i<8;i++){
            ui.divide(group,Theme.ROW_PAD);
            LinearLayout line=ui.row();
            line.setMinimumHeight(dp(64));
            line.setPadding(dp(Theme.ROW_PAD),dp(10),dp(Theme.SPACE_12),dp(10));
            LinearLayout label=ui.col();
            TextView stage=Theme.tnum(ui.type(names[i],Theme.T_BODY));
            stage.setTypeface(Theme.MEDIUM);
            label.addView(stage);
            TextView hint=Theme.tnum(ui.type("",Theme.T_CAPTION));
            label.addView(hint,margins(-1,-2,0,2,0,0));
            line.addView(label,WordUi.weight());
            EditText field=numberInput(values[i]);
            fields[i]=field;
            long fallback=Long.parseLong(defaults[i]);
            describeInterval(hint,field,fallback);
            onText(field,()->describeInterval(hint,field,fallback));
            line.addView(field,margins(dp2(88),dp2(Theme.TOUCH),Theme.SPACE_12,0,0,0));
            group.addView(line,WordUi.lp());
        }
        content.addView(group,WordUi.lp());

        LinearLayout optionalGroup=ui.group();
        Switch useLast=ui.switchRow(optionalGroup,"启用第 8 轮","新建任务在第 7 轮之后再复习一次",Store.prefs(this).getBoolean("optional",false));
        content.addView(optionalGroup,margins(-1,-2,0,Theme.SPACE_12,0,0));

        // Custom intervals, appended after the base plan.
        List<EditText> extras=new ArrayList<>();
        List<Long> stored=IntervalPlan.parse(Store.prefs(this).getString("extraIntervals",""));
        LinearLayout extraGroup=ui.group();
        LinearLayout toggle=ui.row();
        toggle.setMinimumHeight(dp(Theme.ROW_HEIGHT));
        toggle.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_12),dp(Theme.SPACE_12),dp(Theme.SPACE_12));
        TextView toggleTitle=ui.type("自定义间隔",Theme.T_BODY);
        toggleTitle.setTypeface(Theme.MEDIUM);
        toggle.addView(toggleTitle,WordUi.weight());
        TextView count=Theme.tnum(ui.type(stored.size()+" 轮",Theme.T_CALLOUT));
        count.setTextColor(Theme.INK_2);
        toggle.addView(count);
        ImageView chevron=ui.icon(R.drawable.ic_chevron_down,Theme.INK_3);
        toggle.addView(chevron,margins(dp2(Theme.ICON_SMALL),dp2(Theme.ICON_SMALL),Theme.SPACE_8,0,0,0));
        extraGroup.addView(toggle,WordUi.lp());

        LinearLayout extraBody=ui.col();
        extraBody.setPadding(dp(Theme.ROW_PAD),0,dp(Theme.SPACE_8),dp(Theme.ROW_PAD));
        extraBody.setVisibility(View.GONE);
        LinearLayout extraList=ui.col();
        extraBody.addView(extraList,WordUi.lp());
        Runnable recount=()->count.setText(extras.size()+" 轮");
        for(long n:stored)addExtra(extraGroup,extraList,extras,n,false,recount);
        extraBody.addView(ui.tonalButton("添加复习间隔",R.drawable.ic_plus,v->addExtra(extraGroup,extraList,extras,20160,true,recount)),margins(-1,-2,0,Theme.SPACE_8,Theme.SPACE_8,0));
        TextView extraNote=ui.type("依次排在第 7（或第 8）轮之后，每行一个间隔。",Theme.T_CAPTION);
        extraBody.addView(extraNote,margins(-1,-2,Theme.SPACE_4,Theme.SPACE_8,0,0));
        extraGroup.addView(extraBody,WordUi.lp());
        toggle.setContentDescription("展开自定义间隔");
        clickable(toggle,v->{
            boolean open=extraBody.getVisibility()!=View.VISIBLE;
            toggle.setContentDescription(open?"收起自定义间隔":"展开自定义间隔");
            Motion.layout(extraGroup);
            extraBody.setVisibility(open?View.VISIBLE:View.GONE);
            Motion.rotate(chevron,open?180:0);
            recount.run();
        },.985f);
        content.addView(extraGroup,margins(-1,-2,0,Theme.SPACE_12,0,0));

        Button reset=ui.textButton("恢复默认间隔",v->{
            String[] defaultsAgain=Store.DEFAULT_INTERVALS.split(",");
            for(int i=0;i<fields.length;i++)fields[i].setText(defaultsAgain[i]);
            Feedback.tick(v);
            toast("已恢复默认间隔，离开本页时保存");
        });
        content.addView(reset,margins(-2,-2,-Theme.SPACE_8,Theme.SPACE_8,0,0));
        ui.note(content,"修改只影响新建任务；已有任务会保留创建时的计划。离开本页时自动保存。");

        settingsDraft=()->intervalDraftValue(fields,extras,useLast);
        saveSettings=()->{
            try{
                StringBuilder packed=new StringBuilder(),extra=new StringBuilder();
                for(int i=0;i<fields.length;i++){
                    long n=Long.parseLong(fields[i].getText().toString().trim());
                    if(n<1||n>5256000)throw new IllegalArgumentException("每个间隔须在 1 到 5256000 分钟之间");
                    if(i>0)packed.append(',');
                    packed.append(n);
                }
                for(EditText field:extras){
                    if(extra.length()>0)extra.append(',');
                    extra.append(extraMinutes(field));
                }
                IntervalPlan.parse(extra.toString());
                boolean ok=Store.prefs(this).edit().putString("intervals",packed.toString()).putString("extraIntervals",extra.toString()).putBoolean("optional",useLast.isChecked()).commit();
                if(!ok)throw new IllegalStateException("设备存储写入失败");
                return true;
            }catch(Exception e){error("未保存："+e.getMessage());return false;}
        };
    }

    private String intervalDraftValue(EditText[] base,List<EditText> extra,Switch optional){
        StringBuilder out=new StringBuilder();
        for(EditText field:base)out.append(field.getText()).append('|');
        out.append('/');
        for(EditText field:extra)out.append(field.getText()).append(':').append(((Segmented)field.getTag()).getSelectedItemPosition()).append('|');
        return out.append('/').append(optional.isChecked()).toString();
    }

    private long extraMinutes(EditText field){
        int unit=((Segmented)field.getTag()).getSelectedItemPosition();
        long factor=unit==2?1440:unit==1?60:1;
        long value=Long.parseLong(field.getText().toString().trim());
        if(value<1||value>5256000/factor)throw new IllegalArgumentException("自定义间隔必须在 1 分钟到 3650 天之间");
        return value*factor;
    }

    private void addExtra(LinearLayout animRoot,LinearLayout container,List<EditText> fields,long minutes,boolean animate,Runnable changed){
        if(fields.size()>=100){error("最多添加 100 个自定义间隔");return;}
        LinearLayout line=ui.row();
        line.setPadding(0,dp(Theme.SPACE_6),0,dp(Theme.SPACE_6));
        int selection=minutes%1440==0?2:minutes%60==0?1:0;
        EditText field=numberInput(String.valueOf(minutes/(selection==2?1440:selection==1?60:1)));
        field.setHint("间隔");
        line.addView(field,new LinearLayout.LayoutParams(dp(68),dp(Theme.TOUCH)));
        Segmented unit=ui.segmented(new String[]{"分钟","小时","天"},selection,null);
        field.setTag(unit);
        line.addView(unit,margins(0,-2,Theme.SPACE_8,0,0,0));
        ((LinearLayout.LayoutParams)unit.getLayoutParams()).weight=1;
        ImageButton remove=ui.iconButton(R.drawable.ic_x,"删除此间隔",null);
        remove.setImageTintList(ColorStateList.valueOf(Theme.INK_3));
        remove.setOnClickListener(v->{
            Motion.layout(animRoot);
            container.removeView(line);
            fields.remove(field);
            changed.run();
        });
        line.addView(remove,margins(dp2(Theme.TOUCH),dp2(Theme.TOUCH),Theme.SPACE_4,0,0,0));
        fields.add(field);
        if(animate)Motion.layout(animRoot);
        container.addView(line,WordUi.lp());
        changed.run();
    }

    /** Group block: label above a segmented control. */
    private Segmented segmentBlock(LinearLayout group,String label,String[] options,int selected){
        ui.divide(group,Theme.ROW_PAD);
        LinearLayout block=ui.col();
        block.setPadding(dp(Theme.ROW_PAD),dp(14),dp(Theme.ROW_PAD),dp(Theme.ROW_PAD));
        TextView l=ui.type(label,Theme.T_BODY);
        l.setTypeface(Theme.MEDIUM);
        block.addView(l);
        Segmented segmented=ui.segmented(options,selected,null);
        block.addView(segmented,margins(-1,-2,0,Theme.SPACE_12,0,0));
        group.addView(block,WordUi.lp());
        return segmented;
    }

    private void reviewSettings(){
        SharedPreferences prefs=Store.prefs(this);
        ui.section(content,"卡片复习",null);
        LinearLayout cards=ui.group();
        Segmented mode=segmentBlock(cards,"卡片正面",new String[]{"先英文","先中文","随机"},Math.max(0,Math.min(2,prefs.getInt("reviewMode",0))));
        Switch shuffle=ui.switchRow(cards,"打乱单词顺序",null,prefs.getBoolean("shuffleWords",false));
        Switch motion=ui.switchRow(cards,"界面动态效果","关闭后页面与列表的过渡立即呈现",prefs.getBoolean("motion",true));
        LinearLayout cardStyleRow=ui.item(cards,0,"复习卡片外观",CardStyleStore.load(this).summary(),null,true,v->Motion.open(this,new Intent(this,CardStyleActivity.class)));
        cardStyleSummary=subtitleView(cardStyleRow);
        content.addView(cards,WordUi.lp());
        ui.note(content,"词性/义项练习可在任务详情里单独开始：正面英文，从多个词性释义中选择。");

        int initialSpelling=Math.max(0,Math.min(2,prefs.getInt("spellingMode",SpellingPlan.NONE)));
        boolean wasConfigured=prefs.getBoolean("spellingConfigured",false);
        ui.section(content,"复习后拼写","默认方式");
        LinearLayout spellingGroup=ui.group();
        Segmented spelling=segmentBlock(spellingGroup,"默认拼写",new String[]{"全部单词","错词","不拼写"},initialSpelling);
        Switch askAgain=ui.switchRow(spellingGroup,"每轮复习后重新询问拼写方式",null,prefs.getBoolean("askSpellingMode",false));
        Switch forgottenSpelling=ui.switchRow(spellingGroup,"额外拼写本轮忘记的单词",null,prefs.getBoolean("spellForgottenWords",false));
        Switch forgottenExamples=ui.switchRow(spellingGroup,"复习后为忘记的词补充例句",null,prefs.getBoolean("addExamplesForForgotten",false));
        content.addView(spellingGroup,WordUi.lp());
        ui.note(content,"“错词”指本词组错题本中的单词。额外拼写即使默认设为不拼写也会生效。补例句只处理本轮忘记且尚无例句的单词，可逐个跳过。离开本页后自动保存。");

        settingsDraft=()->mode.getSelected()+"|"+shuffle.isChecked()+"|"+motion.isChecked()+"|"+spelling.getSelected()+"|"+askAgain.isChecked()+"|"+forgottenSpelling.isChecked()+"|"+forgottenExamples.isChecked();
        saveSettings=()->{
            boolean selectedExplicitly=spelling.getSelectedItemPosition()!=initialSpelling;
            boolean ok=prefs.edit()
                    .putInt("reviewMode",mode.getSelectedItemPosition())
                    .putBoolean("shuffleWords",shuffle.isChecked())
                    .putBoolean("motion",motion.isChecked())
                    .putInt("spellingMode",spelling.getSelectedItemPosition())
                    .putBoolean("spellingConfigured",wasConfigured||selectedExplicitly)
                    .putBoolean("askSpellingMode",askAgain.isChecked())
                    .putBoolean("spellForgottenWords",forgottenSpelling.isChecked())
                    .putBoolean("addExamplesForForgotten",forgottenExamples.isChecked())
                    .commit();
            if(!ok)error("设置未能保存");
            return ok;
        };
    }

    private void soundSettings(){
        SharedPreferences prefs=Store.prefs(this);
        ui.section(content,"朗读",null);
        LinearLayout speech=ui.group();
        Switch autoSpeak=ui.switchRow(speech,"揭晓答案时自动朗读单词和例句",null,prefs.getBoolean("autoSpeak",true));
        ui.item(speech,0,"朗读声音与语速","系统声音、MiMo 预置、设计或克隆音色",null,true,v->Motion.open(this,new Intent(this,VoiceSettingsActivity.class)));
        content.addView(speech,WordUi.lp());

        ui.section(content,"交互反馈",null);
        LinearLayout feedback=ui.group();
        Switch feedbackSound=ui.switchRow(feedback,"复习确认音效","在“记得”“忘记了”和完成本轮时播放",prefs.getBoolean("feedbackSound",true));
        LinearLayout previews=ui.row();
        previews.setPadding(dp(Theme.ROW_PAD),0,dp(Theme.ROW_PAD),dp(Theme.SPACE_12));
        Button knownPreview=ui.quietActionPill("试听：记得",R.drawable.ic_volume_2,v->interaction.preview(this,Feedback.KNOWN));
        knownPreview.setPadding(dp(10),0,dp(10),0);
        LinearLayout.LayoutParams kp=new LinearLayout.LayoutParams(0,-2,1f);
        previews.addView(knownPreview,kp);
        Button retryPreview=ui.quietActionPill("试听：忘记了",R.drawable.ic_volume_2,v->interaction.preview(this,Feedback.RETRY));
        retryPreview.setPadding(dp(10),0,dp(10),0);
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,-2,1.14f);
        rp.leftMargin=dp(Theme.SPACE_8);
        previews.addView(retryPreview,rp);
        feedback.addView(previews,WordUi.lp());
        Switch haptic=ui.switchRow(feedback,"卡片交互触感",null,prefs.getBoolean("haptic",true));
        // The pref is written only when leaving this page. Decide from the switch's current
        // state at finger down: turning it off stays silent, turning it on ticks immediately.
        haptic.setOnTouchListener((v,event)->{
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN)Feedback.pressToggle(v,haptic.isChecked());
            else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)Feedback.releasePress(v);
            return false;
        });
        haptic.setOnCheckedChangeListener((b,on)->Feedback.tickToggle(b,on));
        Switch reminderSound=ui.switchRow(feedback,"到期通知使用声音",null,prefs.getBoolean("reminderSound",true));
        Switch reminderVoice=ui.switchRow(feedback,"到期提醒语音播报","到点时用所选音色朗读提醒；离线或失败时自动回退系统语音",prefs.getBoolean("reminderVoiceSpeak",false));
        content.addView(feedback,WordUi.lp());
        ui.note(content,"到期通知使用系统通知声音，语音播报仍受系统静音与勿扰设置影响。");

        settingsDraft=()->autoSpeak.isChecked()+"|"+feedbackSound.isChecked()+"|"+haptic.isChecked()+"|"+reminderSound.isChecked()+"|"+reminderVoice.isChecked();
        saveSettings=()->{
            boolean ok=prefs.edit()
                    .putBoolean("autoSpeak",autoSpeak.isChecked())
                    .putBoolean("feedbackSound",feedbackSound.isChecked())
                    .putBoolean("haptic",haptic.isChecked())
                    .putBoolean("reminderSound",reminderSound.isChecked())
                    .putBoolean("reminderVoiceSpeak",reminderVoice.isChecked())
                    .commit();
            if(!ok){error("设置未能保存");return false;}
            Notifications.ensureChannel(this);
            return true;
        };
    }

    private void windowSettings(){
        ui.section(content,"每日提醒时段","可添加多个时段");
        TimeWindowPicker windows=new TimeWindowPicker(this,Store.prefs(this).getString("windows",""),()->{});
        content.addView(windows.view(),WordUi.lp());
        LinearLayout group=ui.group();
        Switch respect=ui.switchRow(group,"只在选择的时段内提醒",null,ReminderWindows.restricted(this));
        content.addView(group,margins(-1,-2,0,Theme.SPACE_16,0,0));
        ui.note(content,"关闭后全天可提醒。开启后，不在时段内到期的任务会顺延到下一时段；支持跨午夜。");

        settingsDraft=()->windows.draftValue()+"|"+respect.isChecked();
        saveSettings=()->{
            try{
                String range=windows.value();
                if(respect.isChecked()&&range.isEmpty())throw new IllegalArgumentException("请添加至少一个时段，或关闭时段限制");
                boolean ok=Store.prefs(this).edit().putString("windows",range).putBoolean("respectWindows",respect.isChecked()).commit();
                if(!ok)throw new IllegalStateException("设备存储写入失败");
                return true;
            }catch(Exception e){error("未保存："+e.getMessage());return false;}
        };
    }

    private void aiSettings(){
        LinearLayout switchGroup=ui.group();
        Switch enabled=ui.switchRow(switchGroup,"启用 AI 功能","可选，默认关闭；未开启时仍可离线复习",AiSettings.enabled(this));
        enabled.setOnCheckedChangeListener((b,on)->{
            Feedback.tick(b);
            if(!AiSettings.setEnabled(this,on))error("设置未能保存");
        });
        content.addView(switchGroup,margins(-1,-2,0,Theme.SPACE_16,0,0));

        JSONObject active=AiSettings.active(this);
        ui.section(content,"当前模型",null);
        LinearLayout current=ui.group();
        LinearLayout block=ui.col();
        block.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_16),dp(Theme.ROW_PAD),dp(Theme.SPACE_16));
        if(active==null){
            TextView none=ui.type("尚未选择",Theme.T_HEADLINE);
            block.addView(none);
            TextView hint=ui.type("添加配置并通过连接检测后，这里会显示正在使用的模型。",Theme.T_CAPTION);
            block.addView(hint,margins(-1,-2,0,Theme.SPACE_4,0,0));
        }else{
            TextView model=ui.type(AiSettings.modelOf(active),Theme.T_HEADLINE);
            block.addView(model);
            TextView meta=ui.type(active.optString("name")+" · "+AiSettings.providerLabel(active),Theme.T_CAPTION);
            block.addView(meta,margins(-1,-2,0,Theme.SPACE_4,0,0));
            TextView state=ui.type(AiSettings.statusText(active),Theme.T_CAPTION);
            state.setTextColor(AiSettings.failed(active)?Theme.DANGER:Theme.ACCENT_TEXT);
            block.addView(state,margins(-1,-2,0,2,0,0));
        }
        current.addView(block,WordUi.lp());
        Button test=ui.tonalButton("测试连接",0,v->testAiConfig(AiSettings.active(this),(Button)v));
        aiPageTestButton=test;
        if(aiPageTesting)WordUi.setLoading(test,true,"正在检测连接…");
        current.addView(test,margins(-1,-2,Theme.ROW_PAD,0,Theme.ROW_PAD,Theme.SPACE_16));
        content.addView(current,WordUi.lp());

        JSONArray configs=AiSettings.configs(this);
        ui.section(content,"已添加的配置",configs.length()==0?null:String.valueOf(configs.length()));
        if(configs.length()==0){
            content.addView(ui.empty(R.drawable.ic_sparkles,"还没有检测通过的配置",
                "支持 DeepSeek、小米 MiMo 或任意 OpenAI 兼容地址，连接检测通过后会显示在这里。",
                "添加配置",v->showAiEditor(null)),WordUi.lp());
        }else{
            LinearLayout list=ui.group();
            for(int i=0;i<configs.length();i++){
                JSONObject config=configs.optJSONObject(i);
                if(config!=null)aiConfigRow(list,config);
            }
            content.addView(list,WordUi.lp());
            content.addView(ui.tonalButton("添加配置",R.drawable.ic_plus,v->showAiEditor(null)),margins(-1,-2,0,Theme.SPACE_16,0,0));
        }
        ui.note(content,"可添加多项配置：DeepSeek、小米 MiMo，或任意 OpenAI 兼容地址（可带或不带 /v1）。只有连接检测通过才会列入上方列表，并显示当前模型。Key 经本机密钥库加密，保存后只显示掩码。");

        settingsDraft=()->String.valueOf(enabled.isChecked());
        saveSettings=()->{
            boolean ok=AiSettings.setEnabled(this,enabled.isChecked());
            if(!ok)error("设置未能保存");
            return ok;
        };
    }

    private void aiConfigRow(LinearLayout group,JSONObject config){
        ui.divide(group,Theme.ROW_PAD);
        LinearLayout row=ui.row();
        row.setMinimumHeight(dp(72));
        row.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_12),dp(Theme.SPACE_12),dp(Theme.SPACE_12));
        LinearLayout copy=ui.col();
        TextView name=ui.type(config.optString("name"),Theme.T_BODY);
        name.setTypeface(Theme.MEDIUM);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(name);
        TextView meta=ui.type(AiSettings.describe(config),Theme.T_CAPTION);
        meta.setTextColor(Theme.INK_2);
        meta.setMaxLines(2);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(meta,margins(-1,-2,0,2,0,0));
        boolean fail=AiSettings.failed(config);
        TextView state=ui.type(AiSettings.statusText(config),Theme.T_CAPTION);
        state.setTextColor(fail?Theme.DANGER:Theme.ACCENT_TEXT);
        state.setMaxLines(2);
        copy.addView(state,margins(-1,-2,0,2,0,0));
        row.addView(copy,WordUi.weight());
        if(config.optString("id").equals(AiSettings.activeId(this)))row.addView(ui.chip("使用中",Theme.PRIMARY_SOFT,Theme.ACCENT_TEXT),margins(-2,-2,Theme.SPACE_8,0,Theme.SPACE_4,0));
        row.addView(ui.icon(R.drawable.ic_chevron_right,Theme.INK_3),margins(dp2(Theme.ICON_SMALL),dp2(Theme.ICON_SMALL),Theme.SPACE_4,0,0,0));
        String label=config.optString("name")+"，"+AiSettings.describe(config)+"，"+AiSettings.statusText(config);
        row.setContentDescription(label);
        clickable(row,v->aiConfigMenu(config),.985f);
        group.addView(row,WordUi.lp());
    }

    private void aiConfigMenu(JSONObject config){
        boolean active=config.optString("id").equals(AiSettings.activeId(this));
        Sheet sheet=new Sheet(this).title(config.optString("name")).message(AiSettings.describe(config)+(active?" · 使用中":""));
        if(!active)sheet.item(R.drawable.ic_check,"设为当前使用",()->{
            if(!AiSettings.setActive(this,config.optString("id"))){error("未能切换");return;}
            toast("当前模型："+config.optString("model"));
            Feedback.tick(content);
            renderAtScroll();
        });
        sheet.item(R.drawable.ic_pencil,"编辑",()->showAiEditor(config));
        sheet.item(R.drawable.ic_rotate_cw,"测试连接",()->testAiConfig(config,null));
        sheet.dangerItem(R.drawable.ic_trash_2,"删除",()->Sheet.confirm(this,"删除这项配置？","「"+config.optString("name")+"」会从本机移除，密钥一并清除。","取消","删除",true,()->{
            if(!AiSettings.delete(this,config.optString("id"))){error("未能删除");return;}
            toast("已删除「"+config.optString("name")+"」");
            renderAtScroll();
        }));
        sheet.show();
    }

    private void testAiConfig(JSONObject config,Button button){
        if(aiPageTesting)return;
        if(config==null){error("请先添加一项通过检测的配置");return;}
        String id=config.optString("id");
        String key=AiSecrets.readApiKey(this,id);
        if(key.isEmpty()){error("这项配置缺少 API Key");return;}
        int probe=++aiProbeGen;
        AiClient.cancel(aiJob);
        aiPageTesting=true;
        Button target=button!=null?button:aiPageTestButton;
        if(target!=null&&target.isAttachedToWindow()){
            aiPageTestButton=target;
            WordUi.setLoading(target,true,"正在检测连接…");
        }else{
            toast("正在检测连接…");
        }
        aiJob=AiClient.probe(config.optString("baseUrl"),key,config.optString("model"),(ok,message,models)->{
            if(probe!=aiProbeGen||isFinishing())return;
            aiPageTesting=false;
            if(!AiSettings.markCheck(this,id,ok,ok?"已连接":message)){
                releasePageTestButton();
                error("设置未能保存");
                return;
            }
            if(ok)toast("连接成功 · "+config.optString("model"));
            else error(message);
            // Rebuilding the page dismisses an open editor and drops an in-flight save.
            if(aiEditor!=null&&aiEditor.isShowing()){releasePageTestButton();aiListDirty=true;return;}
            releasePageTestButton();
            renderAtScroll();
        });
    }

    /** Puts the page test button back. A newer editor check supersedes the retest and must not leave it disabled. */
    private void releasePageTestButton(){
        aiPageTesting=false;
        Button button=aiPageTestButton;
        if(button==null||!button.isAttachedToWindow())return;
        WordUi.setLoading(button,false,null,"测试连接");
    }

    private void showAiEditor(JSONObject existing){
        boolean editing=existing!=null;
        String existingId=editing?existing.optString("id"):null;
        LinearLayout form=ui.col();
        fieldLabel(form,"显示名称",0);
        EditText name=ui.input("例如：我的 DeepSeek",editing?existing.optString("name"):AiSettings.defaultName(AiSettings.PROVIDER_DEEPSEEK));
        name.setSingleLine(true);
        form.addView(name,WordUi.lp());
        fieldLabel(form,"服务商",Theme.SPACE_16);
        int initial=editing?existing.optInt("provider",AiSettings.PROVIDER_DEEPSEEK):AiSettings.PROVIDER_DEEPSEEK;
        Segmented provider=ui.segmented(new String[]{"DeepSeek","小米 MiMo","自定义"},initial,null);
        form.addView(provider,margins(-1,-2,0,Theme.SPACE_8,0,0));
        fieldLabel(form,"Base URL",Theme.SPACE_16);
        String initialUrl=editing?existing.optString("baseUrl"):AiSettings.DEEPSEEK_URL;
        EditText base=ui.input("https://",initialUrl);
        base.setSingleLine(true);
        base.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        form.addView(base,WordUi.lp());
        TextView baseErr=WordUi.fieldErrorView(this);
        form.addView(baseErr,WordUi.lp());
        String storedKey=editing?AiSecrets.readApiKey(this,existingId):"";
        fieldLabel(form,"API Key",Theme.SPACE_16);
        EditText key=ui.input(storedKey.isEmpty()?"粘贴 API Key":"留空则保留已保存："+AiSecrets.mask(storedKey),"");
        key.setSingleLine(true);
        key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(key,WordUi.lp());
        TextView keyErr=WordUi.fieldErrorView(this);
        form.addView(keyErr,WordUi.lp());
        fieldLabel(form,"模型",Theme.SPACE_16);
        EditText model=ui.input("模型名，可手动填写",editing?existing.optString("model"):AiSettings.DEEPSEEK_MODEL);
        model.setSingleLine(true);
        form.addView(model,WordUi.lp());
        TextView modelErr=WordUi.fieldErrorView(this);
        form.addView(modelErr,WordUi.lp());
        Button fetch=ui.tonalButton("获取模型",0,null);
        form.addView(fetch,margins(-1,-2,0,Theme.SPACE_12,0,0));
        TextView status=ui.type("",Theme.T_CALLOUT);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        form.addView(status,margins(-1,-2,Theme.SPACE_4,Theme.SPACE_8,0,0));
        if(editing){
            form.addView(ui.dangerTextButton("删除此配置",v->Sheet.confirm(this,"删除这项配置？","「"+existing.optString("name")+"」会从本机移除，密钥一并清除。","取消","删除",true,()->{
                if(!AiSettings.delete(this,existingId)){error("未能删除");return;}
                toast("已删除「"+existing.optString("name")+"」");
                if(aiEditor!=null){Sheet open=aiEditor;aiEditor=null;open.dismiss();}
                renderAtScroll();
            })),margins(-2,-2,-Theme.SPACE_8,Theme.SPACE_4,0,0));
        }
        TextView hint=ui.type("检测通过后才会加入列表。Key 保存后只显示掩码。",Theme.T_CAPTION);
        form.addView(hint,margins(-1,-2,Theme.SPACE_4,Theme.SPACE_8,0,0));

        final boolean[] nameEdited={editing},ignoreName={false},running={false};
        final int[] testedProvider={initial};
        // Tracks the exact value rejected by a remote check so inline errors clear only once fixed/edited.
        final String[] failedBase={null},failedKey={null},failedModel={null};
        onText(name,()->{if(!ignoreName[0])nameEdited[0]=true;});
        onText(base,()->{
            if(status.getVisibility()==View.VISIBLE)status.setVisibility(View.GONE);
            if(baseErr.getVisibility()==View.VISIBLE){
                String cur=base.getText().toString();
                if(AiSettings.validateBase(cur)==null&&(failedBase[0]==null||!cur.trim().equals(failedBase[0]))){
                    failedBase[0]=null;
                    WordUi.setFieldError(base,baseErr,null,false);
                }
            }
        });
        onText(key,()->{
            if(status.getVisibility()==View.VISIBLE)status.setVisibility(View.GONE);
            if(keyErr.getVisibility()==View.VISIBLE){
                String typed=key.getText().toString().trim();
                String eff=typed.isEmpty()?storedKey:typed;
                if(!eff.isEmpty()&&(failedKey[0]==null||!eff.equals(failedKey[0]))){
                    failedKey[0]=null;
                    WordUi.setFieldError(key,keyErr,null,false);
                }
            }
        });
        onText(model,()->{
            if(status.getVisibility()==View.VISIBLE)status.setVisibility(View.GONE);
            if(modelErr.getVisibility()==View.VISIBLE){
                String cur=model.getText().toString().trim();
                if(!cur.isEmpty()&&(failedModel[0]==null||!cur.equals(failedModel[0]))){
                    failedModel[0]=null;
                    WordUi.setFieldError(model,modelErr,null,false);
                }
            }
        });
        provider.setOnPick(position->{
            if(running[0]){provider.setSelected(testedProvider[0],false);return;}
            status.setVisibility(View.GONE);
            if(position==AiSettings.PROVIDER_DEEPSEEK){
                base.setText(AiSettings.DEEPSEEK_URL);
                String current=model.getText().toString().trim();
                if(current.isEmpty()||current.contains("mimo")||current.equals(AiSettings.MIMO_MODEL))model.setText(AiSettings.DEEPSEEK_MODEL);
            }else if(position==AiSettings.PROVIDER_MIMO){
                base.setText(AiSettings.MIMO_URL);
                String current=model.getText().toString().trim();
                if(current.isEmpty()||current.contains("deepseek")||current.equals(AiSettings.DEEPSEEK_MODEL))model.setText(AiSettings.MIMO_MODEL);
            }
            if(!nameEdited[0]){
                ignoreName[0]=true;
                name.setText(AiSettings.defaultName(position));
                ignoreName[0]=false;
            }
        });

        Sheet sheet=new Sheet(this).title(editing?"编辑配置":"添加配置").content(form);
        aiEditor=sheet;
        fetch.setOnClickListener(v->{
            if(running[0])return;
            String typed=key.getText().toString().trim();
            String effective=typed.isEmpty()?storedKey:typed;
            String fetchBase=base.getText().toString();
            String baseError=AiSettings.validateBase(fetchBase);
            String keyError=effective.isEmpty()?"请填写 API Key":null;
            failedBase[0]=null;failedKey[0]=null;
            WordUi.setFieldError(base,baseErr,baseError,baseError!=null);
            WordUi.setFieldError(key,keyErr,keyError,keyError!=null);
            status.setVisibility(View.GONE);
            if(baseError!=null||keyError!=null){
                (baseError!=null?base:key).requestFocus();
                error(baseError!=null&&keyError!=null?"请先填写有效的接口地址和 API Key":(baseError!=null?"请检查接口地址":"请填写 API Key"));
                return;
            }
            int probe=++aiProbeGen;
            AiClient.cancel(aiJob);
            releasePageTestButton();
            running[0]=true;
            testedProvider[0]=provider.getSelectedItemPosition();
            Button save=sheet.primaryButton();
            WordUi.setLoading(fetch,true,"正在获取模型…");
            lockAiForm(true,name,base,key,model,provider,null,save);
            aiJob=AiClient.models(fetchBase,effective,(ok,message,models)->{
                if(probe!=aiProbeGen||isFinishing()||!sheet.isShowing())return;
                running[0]=false;
                WordUi.setLoading(fetch,false,null,"获取模型");
                lockAiForm(false,name,base,key,model,provider,null,save);
                if(!ok){
                    routeAiFormError(message,fetchBase,effective,"",base,baseErr,failedBase,key,keyErr,failedKey,model,modelErr,failedModel,status);
                    return;
                }
                if(models==null||models.isEmpty()){showAiStatus(status,message,false);toast(message);return;}
                status.setVisibility(View.GONE);
                toast(message);
                pickAiModel(model,models);
            });
        });
        sheet.secondary("取消",null);
        sheet.primaryIf("测试并保存",()->{
            if(running[0])return false;
            String typedKey=key.getText().toString().trim();
            String effective=typedKey.isEmpty()?storedKey:typedKey;
            String chosen=model.getText().toString().trim();
            String baseValue=base.getText().toString();
            int providerValue=provider.getSelectedItemPosition();
            String baseError=AiSettings.validateBase(baseValue);
            String keyError=effective.isEmpty()?"请填写 API Key":null;
            String modelError=chosen.isEmpty()?"请填写或选择模型":null;
            failedBase[0]=null;failedKey[0]=null;failedModel[0]=null;
            WordUi.setFieldError(base,baseErr,baseError,baseError!=null);
            WordUi.setFieldError(key,keyErr,keyError,keyError!=null);
            WordUi.setFieldError(model,modelErr,modelError,modelError!=null);
            status.setVisibility(View.GONE);
            int errCount=(baseError!=null?1:0)+(keyError!=null?1:0)+(modelError!=null?1:0);
            if(errCount>0){
                if(baseError!=null)base.requestFocus();
                else if(keyError!=null)key.requestFocus();
                else model.requestFocus();
                if(errCount>1)error("请修正标红的 "+errCount+" 项配置");
                else error(baseError!=null?"请检查接口地址":(keyError!=null?"请填写 API Key":"请填写或选择模型"));
                return false;
            }
            int probe=++aiProbeGen;
            AiClient.cancel(aiJob);
            releasePageTestButton();
            running[0]=true;
            testedProvider[0]=providerValue;
            Button save=sheet.primaryButton();
            WordUi.setLoading(save,true,"正在检测连接…");
            lockAiForm(true,name,base,key,model,provider,fetch,null);
            String displayName=name.getText().toString().trim();
            if(displayName.isEmpty())displayName=AiSettings.defaultName(providerValue);
            final String finalName=displayName;
            aiJob=AiClient.probe(baseValue,effective,chosen,(ok,message,models)->{
                if(probe!=aiProbeGen||isFinishing()||!sheet.isShowing())return;
                running[0]=false;
                WordUi.setLoading(save,false,null,"测试并保存");
                lockAiForm(false,name,base,key,model,provider,fetch,null);
                if(!ok){
                    routeAiFormError(message,baseValue,effective,chosen,base,baseErr,failedBase,key,keyErr,failedKey,model,modelErr,failedModel,status);
                    return;
                }
                boolean makeActive=existing==null&&AiSettings.active(this)==null;
                String detail=message.startsWith("连接成功")?"已连接":message;
                // Persist the endpoint that was actually probed, not a provider switch made during the check.
                if(!AiSettings.commitVerified(this,existingId,finalName,providerValue,baseValue,chosen,typedKey,detail,makeActive)){
                    showAiStatus(status,"设置未能保存",true);
                    error("设置未能保存");
                    return;
                }
                Feedback.tick(save);
                toast((editing?"已保存「":"已添加「")+finalName+"」· "+chosen);
                aiListDirty=false;
                aiEditor=null;
                sheet.dismiss();
                renderAtScroll();
            });
            return false;
        });
        sheet.onDismiss(()->{
            if(running[0]){
                running[0]=false;
                aiProbeGen++;
                AiClient.cancel(aiJob);
            }
            if(aiEditor==sheet)aiEditor=null;
            if(aiListDirty&&settingsCategory==4&&currentPage==2){aiListDirty=false;renderAtScroll();}
        });
        sheet.show();
    }

    /** Routes field-specific AI probe/model errors inline to the owning field; Notice carries a concise summary. */
    private void routeAiFormError(String message,String testedBase,String testedKey,String testedModel,
            EditText base,TextView baseErr,String[] failedBase,
            EditText key,TextView keyErr,String[] failedKey,
            EditText model,TextView modelErr,String[] failedModel,
            TextView status){
        String copy=message==null||message.isEmpty()?"连接失败":message;
        if(copy.startsWith("地址无效")||copy.startsWith("接口地址")){
            failedBase[0]=testedBase==null?"":testedBase.trim();
            WordUi.setFieldError(base,baseErr,copy,true);
            base.requestFocus();
            status.setVisibility(View.GONE);
            error("接口地址无效，请检查表单提示");
        }else if(copy.startsWith("密钥被拒绝")||copy.startsWith("请填写 API Key")){
            failedKey[0]=testedKey==null?"":testedKey;
            WordUi.setFieldError(key,keyErr,copy,true);
            key.requestFocus();
            status.setVisibility(View.GONE);
            error("API Key 被拒绝，请检查表单提示");
        }else if(copy.startsWith("模型")||copy.startsWith("请填写或选择模型")){
            failedModel[0]=testedModel==null?"":testedModel;
            WordUi.setFieldError(model,modelErr,copy,true);
            model.requestFocus();
            status.setVisibility(View.GONE);
            error("模型不可用，请检查表单提示");
        }else{
            showAiStatus(status,copy,true);
            error(copy);
        }
    }

    /** Locks the form while a check is in flight so a later edit cannot be saved as if it were tested. */
    private void lockAiForm(boolean lock,EditText name,EditText base,EditText key,EditText model,Segmented provider,Button fetch,Button save){
        WordUi.enable(name,!lock);
        WordUi.enable(base,!lock);
        WordUi.enable(key,!lock);
        WordUi.enable(model,!lock);
        provider.setAlpha(lock?.38f:1f);
        setEnabledTree(provider,!lock);
        if(fetch!=null)WordUi.enable(fetch,!lock);
        if(save!=null)WordUi.enable(save,!lock);
    }

    private void setEnabledTree(View view,boolean enabled){
        view.setEnabled(enabled);
        if(!(view instanceof android.view.ViewGroup))return;
        android.view.ViewGroup group=(android.view.ViewGroup)view;
        for(int i=0;i<group.getChildCount();i++)setEnabledTree(group.getChildAt(i),enabled);
    }

    private void pickAiModel(EditText target,java.util.List<String> models){
        LinearLayout box=ui.col();
        EditText filter=null;
        if(models.size()>12){
            filter=ui.input("筛选模型","");
            filter.setSingleLine(true);
            box.addView(filter,WordUi.lp());
        }
        LinearLayout list=ui.col();
        box.addView(list,margins(-1,-2,0,filter==null?0:Theme.SPACE_8,0,0));
        Sheet sheet=new Sheet(this).title("选择模型").message("点选后填入。列表里没有的，可以关闭后自己输入。").content(box);
        EditText query=filter;
        Runnable fill=()->{
            list.removeAllViews();
            String q=query==null?"":query.getText().toString().trim().toLowerCase(Locale.ROOT);
            int shown=0,hidden=0;
            String current=target.getText().toString().trim();
            for(String id:models){
                if(!q.isEmpty()&&!id.toLowerCase(Locale.ROOT).contains(q))continue;
                if(shown>=80){hidden++;continue;}
                shown++;
                ui.divide(list,0);
                TextView row=ui.type(id,Theme.T_BODY);
                row.setMinHeight(dp(Theme.ROW_HEIGHT));
                row.setMinimumHeight(dp(Theme.ROW_HEIGHT));
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0,dp(Theme.SPACE_8),0,dp(Theme.SPACE_8));
                if(id.equals(current)){row.setTextColor(Theme.ACCENT_TEXT);row.setTypeface(Theme.MEDIUM);}
                clickable(row,v->{target.setText(id);sheet.dismiss();},.985f);
                list.addView(row,WordUi.lp());
            }
            if(shown==0)list.addView(ui.type("没有匹配的模型，请换个关键词或手动填写。",Theme.T_CAPTION),WordUi.lp());
            else if(hidden>0)list.addView(ui.type("还有 "+hidden+" 个，输入关键词继续筛选。",Theme.T_CAPTION),margins(-1,-2,0,Theme.SPACE_8,0,0));
        };
        if(query!=null)onText(query,fill);
        fill.run();
        sheet.show();
    }

    private void showAiStatus(TextView status,String message,boolean failure){
        status.setText(message);
        status.setTextColor(failure?Theme.DANGER:Theme.INK_2);
        if(status.getVisibility()!=View.VISIBLE){status.setVisibility(View.VISIBLE);Motion.enter(status);}
        if(failure)Feedback.tick(status);
    }

    private void permissionSettings(){
        ui.section(content,"提醒权限",null);
        LinearLayout group=ui.group();
        boolean notifications=Notifications.enabled(this);
        settingsNotificationStatus=permissionRow(group,notifications,"通知",notificationShort(),notifications?"设置":"去开启",v->Notifications.openNotifications(this));
        boolean needed=Notifications.exactPermissionNeeded(this),allowed=Notifications.exactAllowed(this);
        settingsExactStatus=permissionRow(group,!needed||allowed,"精确提醒",exactShort(),needed&&!allowed?"去开启":null,v->Notifications.openExactAlarmSettings(this));
        content.addView(group,WordUi.lp());
        ui.note(content,"通知让到期复习出现在通知栏；精确提醒让它准时送达。拍照和选图使用系统相机与图片选择器，不要求开放整部相册权限。");
        saveSettings=()->true;
    }

    private TextView permissionRow(LinearLayout group,boolean ok,String title,String status,String action,View.OnClickListener click){
        ui.divide(group,Theme.ROW_PAD+Theme.ICON+Theme.SPACE_16);
        LinearLayout row=ui.row();
        row.setMinimumHeight(dp(64));
        row.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_12),dp(Theme.SPACE_12),dp(Theme.SPACE_12));
        row.addView(ui.icon(ok?R.drawable.ic_circle_check:R.drawable.ic_circle_alert,ok?Theme.ACCENT_TEXT:Theme.WARN),margins(dp2(Theme.ICON),dp2(Theme.ICON),0,0,Theme.SPACE_16,0));
        LinearLayout copy=ui.col();
        TextView name=ui.type(title,Theme.T_BODY);
        name.setTypeface(Theme.MEDIUM);
        copy.addView(name);
        TextView state=ui.type(status,Theme.T_CAPTION);
        state.setTextColor(ok?Theme.INK_2:Theme.WARN);
        copy.addView(state,margins(-1,-2,0,2,0,0));
        row.addView(copy,WordUi.weight());
        if(action!=null){
            Button button=ok?ui.quietActionPill(action,0,click):ui.actionPill(action,0,click);
            row.addView(button,margins(-2,-2,Theme.SPACE_12,0,0,0));
        }
        group.addView(row,WordUi.lp());
        return state;
    }

    // ══ Task sheets ═══════════════════════════════════════════════════════════
    private void create(){
        LinearLayout form=ui.col();
        fieldLabel(form,"名称",0);
        EditText title=ui.input("例如：英语第十二课","");
        title.setSingleLine(true);
        form.addView(title,WordUi.lp());
        TextView titleErr=WordUi.fieldErrorView(this);
        form.addView(titleErr,WordUi.lp());
        onText(title,()->{if(titleErr.getVisibility()==View.VISIBLE&&!title.getText().toString().trim().isEmpty())WordUi.setFieldError(title,titleErr,null,false);});
        fieldLabel(form,"备注",Theme.SPACE_16);
        EditText description=ui.input("可选","");
        description.setSingleLine(true);
        form.addView(description,WordUi.lp());
        LinearLayout switchHost=ui.col();
        String[] base=readIntervals();
        Switch optional=ui.switchRow(switchHost,"启用第 8 轮","再隔 "+prettyMinutes(Long.parseLong(base[7]))+" 复习一次，可在设置中修改",Store.prefs(this).getBoolean("optional",false));
        optional.setPadding(dp(Theme.SPACE_4),dp(Theme.SPACE_12),0,dp(Theme.SPACE_12));
        form.addView(switchHost,margins(-1,-2,0,Theme.SPACE_8,0,0));
        TextView hint=ui.type("提醒时段和间隔使用当前默认设置。",Theme.T_CAPTION);
        form.addView(hint,margins(-1,-2,Theme.SPACE_4,0,0,0));
        TextView failure=inlineError();
        form.addView(failure,margins(-1,-2,Theme.SPACE_4,Theme.SPACE_8,0,0));

        Sheet sheet=new Sheet(this).title("新建任务").content(form);
        sheet.secondary("取消",null);
        sheet.primaryIf("创建任务",()->{
            String name=title.getText().toString().trim();
            if(name.isEmpty()){WordUi.setFieldError(title,titleErr,"请输入任务名称",true);title.requestFocus();return false;}
            try{
                List<Long> plan=IntervalPlan.active(Store.prefs(this).getString("intervals",Store.DEFAULT_INTERVALS),optional.isChecked(),Store.prefs(this).getString("extraIntervals",""));
                JSONArray schedule=new JSONArray();
                for(long n:plan)schedule.put(n);
                String windows=ReminderWindows.active(this);
                long now=System.currentTimeMillis();
                long id=Store.prefs(this).getLong("nextId",0)+1;
                JSONObject task=new JSONObject().put("id",id).put("title",name).put("description",description.getText().toString().trim()).put("stage",0).put("intervals",schedule).put("windows",windows).put("created",now).put("due",Schedule.due(now,schedule.getLong(0),Store.windows(windows))).put("history",new JSONArray()).put("snoozes",0).put("done",false);
                LocalStore.inTransaction(this,()->{
                    LocalStore.writeTaskLocked(LocalStore.database(),task,-1);
                    Store.prefs(this).edit().putLong("nextId",id).apply();
                });
                boolean exact=Alarms.schedule(this,task);
                currentPage=0;
                settingsCategory=-1;
                paintNav(0,false);
                render();
                if(!exact)error("精确提醒未获系统授权，系统可能延迟提醒");
                else toast("已创建「"+name+"」· 首次复习 "+when(task.optLong("due")));
                if(!Notifications.enabled(this))showPermissionGuide();
                return true;
            }catch(Exception e){showInline(failure,"创建失败："+e.getMessage());return false;}
        });
        sheet.show();
        title.requestFocus();
        if(sheet.dialog.getWindow()!=null)sheet.dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }

    private void confirmComplete(long id){
        JSONObject task=Store.find(Store.tasks(this),id);
        if(task==null)return;
        if(Store.prefs(this).getBoolean("skipEmptyTaskConfirm",false)){complete(id,task.optInt("stage"));return;}
        String message="下一次复习会从现在重新计算。"+(task.optLong("due")>System.currentTimeMillis()?"\n这次还没到计划时间，仍要标记完成吗？":"");
        CheckBox dontRemind=checkBox("以后直接完成空单词任务，不再询问");
        new Sheet(this).title("完成本次复习？").message(message).content(dontRemind)
                .secondary("继续复习",null)
                .primary("完成",()->{
                    if(dontRemind.isChecked())Store.prefs(this).edit().putBoolean("skipEmptyTaskConfirm",true).apply();
                    complete(id,task.optInt("stage"));
                })
                .show();
    }

    private void complete(long id,int expectedStage){
        try{
            JSONObject task=Store.find(this,id);
            if(task==null||task.optBoolean("done")||task.optInt("stage")!=expectedStage)return;
            long now=System.currentTimeMillis();
            int nextStage=expectedStage+1;
            task.getJSONArray("history").put(new JSONObject().put("stage",nextStage).put("at",now));
            task.put("stage",nextStage).put("snoozes",0);
            Alarms.cancel(this,id);
            if(nextStage>=task.getJSONArray("intervals").length())task.put("done",true);
            else task.put("due",Schedule.due(now,task.getJSONArray("intervals").getLong(nextStage),Store.windows(task.optString("windows"))));
            Store.saveTask(this,task);
            interaction.confirm(root);
            if(!task.optBoolean("done"))Alarms.schedule(this,task);
            renderAtScroll();
            toast(task.optBoolean("done")?"已完成全部 "+nextStage+" 轮":"已完成第 "+nextStage+" 轮 · 下次 "+when(task.optLong("due")));
        }catch(Exception e){error("保存失败："+e.getMessage());}
    }

    /** Same target computation as before; shared by the option preview and the actual snooze. */
    private long snoozeTarget(int which,List<int[]> windows,long now){
        long requested=now+(which==0?15:which==1?30:which==2?60:1)*60000L;
        if(which==3&&!windows.isEmpty()){
            requested=now+60000L;
            while(requested<now+2*86400000L&&Schedule.nextWindow(requested,windows)==requested)requested+=60000L;
        }
        return Schedule.nextWindow(requested,windows);
    }

    private void snooze(long id){
        JSONObject task=Store.find(Store.tasks(this),id);
        if(task==null)return;
        if(task.optInt("snoozes")>=2){toast("本次已延期两次，请完成复习");return;}
        String[] options={"15 分钟后","30 分钟后","1 小时后","下一个允许时间段"};
        List<int[]> windows;
        try{windows=Store.windows(task.optString("windows"));}catch(Exception e){error("延期失败："+e.getMessage());return;}
        long now=System.currentTimeMillis();
        Sheet sheet=new Sheet(this).title("稍后提醒").message("本次还可以延期 "+(2-task.optInt("snoozes"))+" 次");
        for(int i=0;i<options.length;i++){
            final int which=i;
            sheet.item(0,options[i],when(snoozeTarget(which,windows,now)),()->applySnooze(id,which));
        }
        sheet.secondary("取消",null).show();
    }

    private void applySnooze(long id,int which){
        try{
            JSONObject t=Store.find(this,id);
            if(t==null||t.optBoolean("done")||t.optInt("snoozes")>=2)return;
            long now=System.currentTimeMillis();
            List<int[]> windows=Store.windows(t.optString("windows"));
            long next=snoozeTarget(which,windows,now);
            t.put("due",next).put("snoozes",t.optInt("snoozes")+1);
            Store.saveTask(this,t);
            Alarms.cancel(this,id);
            Alarms.schedule(this,t);
            renderAtScroll();
            toast("已安排到 "+when(next));
        }catch(Exception e){error("延期失败："+e.getMessage());}
    }

    private void details(long id){
        JSONObject task=Store.find(this,id);
        if(task==null)return;
        int stage=task.optInt("stage"),total=totalRounds(task);
        boolean done=task.optBoolean("done");
        boolean overdue=!done&&task.optLong("due")<=System.currentTimeMillis();
        String progress=done?"已完成全部 "+total+" 轮":"第 "+(stage+1)+" / "+total+" 轮 · 下次 "+when(task.optLong("due"));

        if(wordCount(task)>0){
            Sheet sheet=new Sheet(this).title(task.optString("title")).message(wordCount(task)+" 个单词 · "+progress);
            LinearLayout dots=ui.col();
            dots.setPadding(0,dp(Theme.SPACE_4),0,dp(Theme.SPACE_8));
            dots.addView(ui.stageProgress(total,Math.min(stage,total),overdue),new LinearLayout.LayoutParams(-1,-2));
            sheet.content(dots);
            sheet.item(R.drawable.ic_book_open,"计划复习",()->openReview(id,false));
            sheet.item(R.drawable.ic_repeat,"任意复习（不计轮次）",()->openReview(id,true));
            sheet.item(R.drawable.ic_list,"打开计划书详情","查看目录、拼写、翻译与历史记录",()->Motion.open(this,new Intent(this,PlanDetailActivity.class).putExtra("taskId",id)));
            sheet.item(R.drawable.ic_layers,"本组词汇关系","查看或 AI 整理思维导图",()->Motion.open(this,new Intent(this,RelationActivity.class).putExtra("taskId",id)));
            sheet.item(R.drawable.ic_list_checks,"词性义项练习",()->Motion.open(this,new Intent(this,SenseQuizActivity.class).putExtra("taskId",id)));
            sheet.item(R.drawable.ic_pen_line,"重命名",()->renameTask(id));
            sheet.item(R.drawable.ic_pencil,"校对单词卡",()->Motion.open(this,new Intent(this,WordEditorActivity.class).putExtra("taskId",id)));
            sheet.item(R.drawable.ic_target,"错词义项练习",()->Motion.open(this,new Intent(this,SenseQuizActivity.class).putExtra("taskId",id).putExtra("wrongOnly",true)));
            if(!done)sheet.item(R.drawable.ic_clock,"稍后提醒",()->snooze(id));
            sheet.item(R.drawable.ic_calendar_days,"查看复习记录",()->history(task));
            sheet.dangerItem(R.drawable.ic_trash_2,"删除任务",()->confirmDelete(id));
            sheet.show();
            return;
        }

        Sheet sheet=new Sheet(this).title(task.optString("title"));
        if(!task.optString("description").isEmpty())sheet.message(task.optString("description"));
        LinearLayout body=ui.col();
        body.addView(ui.stageProgress(total,Math.min(stage,total),overdue),new LinearLayout.LayoutParams(-1,-2));
        infoRow(body,"进度",progress);
        infoRow(body,"创建时间",date(task.optLong("created")));
        infoRow(body,"提醒时段",task.optString("windows").isEmpty()?"全天":task.optString("windows"));
        TextView label=ui.sectionLabel("复习记录");
        body.addView(label,margins(-1,-2,0,Theme.SPACE_20,0,Theme.SPACE_4));
        body.addView(historyList(task.optJSONArray("history"),"暂无记录"),WordUi.lp());
        sheet.content(body);
        // Same rule as before the redesign: only tasks due by the end of today can be completed or snoozed.
        boolean dueToday=task.optLong("due")<shiftDay(dayStart(System.currentTimeMillis()),1);
        sheet.item(R.drawable.ic_pen_line,"重命名",()->renameTask(id));
        if(!done&&dueToday){
            sheet.item(R.drawable.ic_circle_check,"完成本次复习",()->confirmComplete(id));
            sheet.item(R.drawable.ic_clock,"稍后提醒",()->snooze(id));
        }
        sheet.secondary("关闭",null);
        sheet.danger("删除任务",()->Sheet.confirm(this,"删除任务？","删除后无法恢复。到期提醒也会一并取消。","保留","删除",true,()->delete(id)));
        sheet.show();
    }

    private void infoRow(LinearLayout parent,String label,String value){
        LinearLayout row=ui.row();
        row.setMinimumHeight(dp(36));
        TextView l=ui.type(label,Theme.T_CALLOUT);
        l.setTextColor(Theme.INK_2);
        row.addView(l,new LinearLayout.LayoutParams(dp(76),-2));
        TextView v=Theme.tnum(ui.type(value,Theme.T_CALLOUT));
        v.setTextColor(Theme.INK);
        row.addView(v,WordUi.weight());
        parent.addView(row,margins(-1,-2,0,Theme.SPACE_8,0,0));
    }

    private View historyList(JSONArray history,String empty){
        LinearLayout list=ui.col();
        if(history==null||history.length()==0){
            TextView none=ui.type(empty,Theme.T_CALLOUT);
            none.setTextColor(Theme.INK_2);
            none.setPadding(0,dp(Theme.SPACE_8),0,dp(Theme.SPACE_8));
            list.addView(none);
            return list;
        }
        for(int i=0;i<history.length();i++){
            JSONObject item=history.optJSONObject(i);
            if(item==null)continue;
            if(list.getChildCount()>0){
                View line=new View(this);
                line.setBackgroundColor(Theme.HAIRLINE);
                list.addView(line,new LinearLayout.LayoutParams(-1,Math.max(1,dp(.75f))));
            }
            LinearLayout row=ui.row();
            row.setMinimumHeight(dp(44));
            TextView round=Theme.tnum(ui.type("第 "+item.optInt("stage")+" 轮",Theme.T_BODY));
            row.addView(round,WordUi.weight());
            TextView at=Theme.tnum(ui.type(date(item.optLong("at")),Theme.T_CALLOUT));
            row.addView(at);
            list.addView(row,WordUi.lp());
        }
        return list;
    }

    private void renameTask(long id){
        JSONObject task=Store.find(Store.tasks(this),id);
        if(task==null){error("任务已不存在");return;}
        LinearLayout form=ui.col();
        EditText title=ui.input("任务名称",task.optString("title"));
        title.setSingleLine(true);
        title.setSelection(title.getText().length());
        form.addView(title,WordUi.lp());
        TextView titleErr=WordUi.fieldErrorView(this);
        form.addView(titleErr,WordUi.lp());
        onText(title,()->{if(titleErr.getVisibility()==View.VISIBLE&&!title.getText().toString().trim().isEmpty())WordUi.setFieldError(title,titleErr,null,false);});
        TextView failure=inlineError();
        form.addView(failure,margins(-1,-2,Theme.SPACE_4,Theme.SPACE_8,0,0));
        Sheet sheet=new Sheet(this).title("重命名").message("只改名称。单词、复习计划和历史记录都保留。").content(form);
        sheet.secondary("取消",null);
        sheet.primaryIf("保存",()->{
            try{
                JSONObject current=Store.find(this,id);
                if(current==null){error("任务已不存在");return true;}
                String name=TaskTitle.rename(current,title.getText().toString());
                Store.saveTask(this,current);
                renderAtScroll();
                toast("已改名为「"+name+"」");
                return true;
            }catch(IllegalArgumentException e){
                WordUi.setFieldError(title,titleErr,e.getMessage(),true);
                title.requestFocus();
                return false;
            }catch(Exception e){
                showInline(failure,"未能保存："+e.getMessage());
                return false;
            }
        });
        sheet.show();
        title.requestFocus();
    }

    private void confirmDelete(long id){
        Sheet.confirm(this,"删除任务？","单词和复习记录将被删除，不能恢复。","保留","删除",true,()->delete(id));
    }

    private void history(JSONObject task){
        new Sheet(this).title("复习记录").message(task.optString("title"))
                .content(historyList(task.optJSONArray("history"),"暂无复习记录"))
                .secondary("关闭",null)
                .show();
    }

    private void delete(long id){
        JSONObject existing=Store.find(this,id);
        String title=existing==null?"":existing.optString("title");
        try{
            Store.deleteTask(this,id);
        }catch(Exception e){
            error("删除失败："+e.getMessage());
            return;
        }
        Alarms.cancel(this,id);
        renderAtScroll();
        toast(title.isEmpty()?"任务已删除":"已删除「"+title+"」");
    }
}
