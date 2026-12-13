package com.example.reviewreminder;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/**
 * Immersive flashcard session.
 *
 * Anatomy: modal top bar (✕ · title · 🔊 · ⋯), a thin progress line with a quiet counter, and one
 * full-stage white card with zero buttons.
 *
 * Interactions:
 *   - First tap on card: reveal answer
 *   - Second tap on card (after reveal): “记得” (glides right)
 *   - Swipe down on card (before or after reveal): “忘记” (glides down with live indicator & haptic)
 *   - Long-press on card: edit word card
 *   - Tap example sentence (when revealed): speak example sentence
 *   - Tap inline relation summary (when revealed): open interactive word-relation mind map
 */
public final class ReviewActivity extends ScreenActivity {
    private WordUi ui;
    private long id,seed;
    private int expectedStage,mode,forceMode=-1,lastAutoSpoken=-1;
    private JSONArray words;
    private ReviewSession session;
    private boolean revealed,completed,changing,active=true,practice,taskDone,aiBusy;
    private String selectionId;
    private SpeechManager speech;
    /** The word group's own name, so the session reads as this task rather than a generic drill. */
    private String taskTitle="复习";
    private final Feedback interaction=new Feedback();
    private StringBuilder answers=new StringBuilder();
    private View cardView;
    /** Pending card-advance transition during leave animations; cleared & run immediately if interrupted. */
    private Runnable pendingTransition;
    private java.util.concurrent.Future<?> pendingAi;
    private int aiSummaryGen;
    private final WordUi.DelayedShow aiSkeletonDelay=new WordUi.DelayedShow();

    // Session chrome (kept while cards change; rebuilt after the summary).
    private boolean sessionChrome;
    private ProgressLine progress;
    private TextView counter,forgetCue;
    private ImageButton speakTop;
    private FrameLayout deck;
    /** Horizontal side the next card enters from: -1 left, 1 right, 0 rises in place. */
    private int enterFrom;

    // Current card parts.
    private JSONObject currentWord;
    private boolean currentZh;
    private String currentExample="";
    private View hairline,categoryTag,masteryRow,relationsRow;
    private TextView back,sentence;
    private boolean gesturePromptShown;

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        interaction.prepare(this);
        ui=new WordUi(this);
        speech=new SpeechManager(this);
        id=getIntent().getLongExtra("taskId",0);
        selectionId=getIntent().getStringExtra("selectionId");
        practice=getIntent().getBooleanExtra("practice",false)||selectionId!=null||(state!=null&&state.getBoolean("practice"));
        forceMode=getIntent().hasExtra("forceMode")?getIntent().getIntExtra("forceMode",-1):(state==null?-1:state.getInt("forceMode",-1));
        try{
            JSONObject task=id==0?null:Store.find(this,id);
            if(selectionId!=null){
                JSONObject selection=TrainingStore.selection(this,selectionId);
                if(selection==null)throw new Exception("训练选词已失效");
                words=selection.getJSONArray("words");
            }else{
                if(task==null)throw new Exception("任务不存在");
                words=task.getJSONArray("words");
            }
            if(words.length()==0)throw new Exception("词组为空");
            if(task!=null){
                String title=task.optString("title").trim();
                if(!title.isEmpty())taskTitle=title;
                taskDone=task.optBoolean("done");
                expectedStage=state==null?task.optInt("stage"):state.getInt("stage");
            }else{
                taskTitle=practice?"任意复习":"复习";
                expectedStage=0;
            }
            mode=Store.prefs(this).getInt("reviewMode",0);
            seed=state==null?System.nanoTime():state.getLong("seed");
            session=new ReviewSession(words.length(),selectionId==null&&Store.prefs(this).getBoolean("shuffleWords",false),seed);
            String previous=state==null?"":state.getString("answers","");
            for(char answer:previous.toCharArray()){
                if(!session.ended()){
                    session.answer(answer=='1');
                    answers.append(answer);
                }
            }
            if(state!=null){
                revealed=state.getBoolean("revealed");
                lastAutoSpoken=state.getInt("lastAutoSpoken",-1);
            }
            show();
        }catch(Exception e){
            finish();
            ui.toast(e.getMessage());
        }
    }

    @Override protected void onSaveInstanceState(Bundle out){
        out.putLong("seed",seed);
        out.putInt("stage",expectedStage);
        out.putInt("forceMode",forceMode);
        out.putInt("lastAutoSpoken",lastAutoSpoken);
        out.putString("answers",answers.toString());
        out.putBoolean("revealed",revealed);
        out.putBoolean("practice",practice);
        super.onSaveInstanceState(out);
    }

    @Override protected void onResume(){super.onResume();active=true;}

    @Override protected void onPause(){
        active=false;
        if(speech!=null)speech.stop();
        super.onPause();
    }

    @Override protected void onDestroy(){
        pendingTransition=null;
        aiSummaryGen++;
        aiSkeletonDelay.cancel();
        if(cardView!=null)cardView.animate().withEndAction(null).cancel();
        AiClient.cancel(pendingAi);
        if(speech!=null)speech.shutdown();
        interaction.release();
        super.onDestroy();
    }

    @Override public void onBackPressed(){
        if(practice||Store.prefs(this).getBoolean("skipReviewExitPrompt",false)){finish();return;}
        LinearLayout box=ui.col();
        CheckBox dontRemind=checkBox("不再提示",false);
        box.addView(dontRemind,WordUi.lp());
        new Sheet(this)
            .title("退出本轮复习？")
            .message("已答单词的掌握度会保留，但本轮不会记为完成。")
            .content(box)
            .secondary("继续复习",null)
            .primary("退出",()->{
                if(dontRemind.isChecked())Store.prefs(this).edit().putBoolean("skipReviewExitPrompt",true).apply();
                finish();
            })
            .show();
    }

    // ── Direction & speech ────────────────────────────────────────────────────

    private boolean chineseFirst(JSONObject word){
        if(forceMode==0)return false;
        if(forceMode==1)return !word.optString("chinese").isEmpty();
        return !word.optString("chinese").isEmpty()&&(mode==1||(mode==2&&((seed+session.current()*31)&1)==0));
    }

    private boolean sessionChineseBiased(){return forceMode==1||(forceMode<0&&mode==1);}

    private void speak(String value,boolean automatic){
        if(automatic&&lastAutoSpoken==session.answered())return;
        speakWordThenExample(value,null,automatic);
    }

    private void speakWordThenExample(String english,String example,boolean automatic){
        if(automatic&&!Store.prefs(this).getBoolean("autoSpeak",true))return;
        if(english==null||english.trim().isEmpty()||speech==null)return;
        if(automatic)lastAutoSpoken=session.answered();
        String extra=example==null?"":example.trim();
        speech.speak(english.trim()+(extra.isEmpty()?"":". "+extra),"review");
    }

    // ── Session page ──────────────────────────────────────────────────────────

    /** Minimal top strip (counter · 🔊 · ⋯), hairline progress, and a pure full-stage paper card. */
    private void buildSession(){
        ui.startModal("",R.drawable.ic_ellipsis,"更多",v->more());
        counter=ui.barTitle;
        counter.setTextSize(Theme.CALLOUT_SIZE);
        counter.setTypeface(Theme.MEDIUM);
        counter.setTextColor(Theme.INK_2);
        counter.setFontFeatureSettings("tnum");

        // Quiet borderless speaker icon in the top bar — zero buttons on or beneath the card.
        speakTop=ui.iconButton(R.drawable.ic_volume_2,"朗读单词",v->{
            if(currentWord!=null)speak(currentWord.optString("english"),false);
        });
        speakTop.setImageTintList(ColorStateList.valueOf(Theme.INK_2));
        if(ui.bar!=null&&ui.bar.getChildCount()>=2){
            ui.bar.addView(speakTop,ui.bar.getChildCount()-1,new LinearLayout.LayoutParams(ui.dp(Theme.TOUCH),ui.dp(Theme.TOUCH)));
        }

        ui.body.setPadding(ui.dp(Theme.PAGE_PAD),ui.dp(Theme.SPACE_2),ui.dp(Theme.PAGE_PAD),ui.dp(Theme.SPACE_24));
        ui.pin(); // Explicitly hide footer for full-screen immersive card.

        progress=new ProgressLine(this);
        progress.set(0,false);
        ui.body.addView(progress,WordUi.lp());

        // Interrupting touch on the deck finishes any in-flight leave animation immediately so
        // fast reviewers never wait for the outgoing card to finish sliding off-screen.
        deck=new FrameLayout(this){
            @Override public boolean onInterceptTouchEvent(MotionEvent ev){
                if(ev.getActionMasked()==MotionEvent.ACTION_DOWN&&changing)finishPendingTransition();
                return super.onInterceptTouchEvent(ev);
            }
        };
        deck.setClipChildren(false);
        LinearLayout.LayoutParams dp=new LinearLayout.LayoutParams(-1,0,1);
        dp.topMargin=ui.dp(Theme.SPACE_20);
        ui.body.addView(deck,dp);

        forgetCue=ui.type("↓ 下滑标记忘记",Theme.T_CALLOUT);
        forgetCue.setTypeface(Theme.MEDIUM);
        forgetCue.setGravity(Gravity.CENTER);
        forgetCue.setPadding(ui.dp(Theme.SPACE_16),ui.dp(Theme.SPACE_8),ui.dp(Theme.SPACE_16),ui.dp(Theme.SPACE_8));
        forgetCue.setAlpha(0f);

        sessionChrome=true;
        enterFrom=0;
        Notice.setBottomOffset(this,20);
        maybeShowFirstRunGuide();
    }

    /** Shown once on the very first flashcard session so the card itself stays completely text-free. */
    private void maybeShowFirstRunGuide(){
        if(gesturePromptShown||Store.prefs(this).getBoolean("reviewGestureHintSeen",false))return;
        gesturePromptShown=true;
        ui.body.post(()->{
            if(isFinishing()||isDestroyed())return;
            showGestureGuide(true);
        });
    }

    private void showGestureGuide(boolean markSeen){
        LinearLayout list=ui.col();
        guideRow(list,"轻点一次","查看中文释义、例句与相关词");
        guideRow(list,"再次轻点","标记「记得」并进入下一张");
        guideRow(list,"向下滑动","标记「忘记」（翻面前后均可）");
        guideRow(list,"长按卡片","编辑当前单词卡");
        guideRow(list,"手机返回键","退出本轮复习");
        Sheet sheet=new Sheet(this)
            .title("背词手势说明")
            .message("背单词卡片不设按钮，专注看词与手势操作。")
            .content(list)
            .primary("知道了",()->{
                if(markSeen)Store.prefs(this).edit().putBoolean("reviewGestureHintSeen",true).apply();
            });
        sheet.onDismiss(()->{
            if(markSeen)Store.prefs(this).edit().putBoolean("reviewGestureHintSeen",true).apply();
        });
        sheet.show();
    }

    private void guideRow(LinearLayout parent,String gesture,String effect){
        LinearLayout row=ui.row();
        row.setPadding(0,ui.dp(Theme.SPACE_8),0,ui.dp(Theme.SPACE_8));
        TextView g=ui.type(gesture,Theme.T_LABEL);
        g.setTextColor(Theme.PRIMARY);
        row.addView(g,new LinearLayout.LayoutParams(ui.dp(88),-2));
        TextView e=ui.type(effect,Theme.T_CALLOUT);
        e.setTextColor(Theme.INK);
        row.addView(e,WordUi.weight());
        parent.addView(row,WordUi.lp());
    }

    private void show(){
        if(session.ended()){summary();return;}
        boolean fresh=!sessionChrome;
        if(fresh)buildSession();

        JSONObject word=words.optJSONObject(session.current());
        boolean zh=chineseFirst(word);
        currentWord=word;
        currentZh=zh;
        currentExample=word.optString("example");

        counter.setText(counterText());
        progress.set(session.answered()/(float)session.total(),!fresh);
        updateSpeakVisibility();

        View card=buildCard(word,zh);
        deck.removeAllViews();
        resetForgetCue();
        FrameLayout.LayoutParams cueLp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        cueLp.topMargin=ui.dp(Theme.SPACE_12);
        deck.addView(forgetCue,cueLp);
        deck.addView(card,new FrameLayout.LayoutParams(-1,-1));
        cardView=card;

        Motion.enter(card,enterFrom);
        enterFrom=0;

        if(revealed)speakWordThenExample(word.optString("english"),currentExample,true);
        else if(!zh)speak(word.optString("english"),true);
    }

    private void updateSpeakVisibility(){
        if(speakTop==null)return;
        boolean canSpeak=!currentZh||revealed;
        speakTop.setVisibility(canSpeak?View.VISIBLE:View.INVISIBLE);
        speakTop.setEnabled(canSpeak);
    }

    private void resetForgetCue(){
        if(forgetCue==null)return;
        forgetCue.animate().cancel();
        forgetCue.setAlpha(0f);
        forgetCue.setTranslationY(0f);
        forgetCue.setText("↓ 下滑标记忘记");
        forgetCue.setTextColor(Theme.INK_3);
        forgetCue.setBackground(Theme.shape(this,Theme.SUNK,18));
    }

    private String counterText(){return (session.answered()+1)+" / "+session.total();}

    /**
     * Pure immersive paper card with zero buttons and zero permanent hint copy.
     */
    private View buildCard(JSONObject word,boolean zh){
        LinearLayout card=ui.col();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int viewportH=getResources().getDisplayMetrics().heightPixels;
        card.setMinimumHeight(Math.min(ui.dp(420),Math.max(ui.dp(220),(int)(viewportH*0.58f))));
        card.setPadding(ui.dp(Theme.SPACE_24),ui.dp(Theme.SPACE_24),ui.dp(Theme.SPACE_24),ui.dp(Theme.SPACE_24));
        card.setBackground(Theme.shape(this,Theme.SURFACE,Theme.RADIUS_CARD));

        if(session.attemptsForCurrent()>0){
            TextView retryTag=ui.type("再看一次",Theme.T_OVERLINE);
            retryTag.setGravity(Gravity.CENTER);
            card.addView(retryTag,WordUi.lp());
        }

        LinearLayout content=ui.col();
        content.setGravity(Gravity.CENTER);
        content.setPadding(0,ui.dp(Theme.SPACE_16),0,ui.dp(Theme.SPACE_16));

        String frontText=zh?word.optString("chinese",""):word.optString("english","");
        boolean frontEmpty=zh&&frontText.trim().isEmpty();
        TextView front=new TextView(this);
        front.setText(frontEmpty?"暂无中文释义（长按可补充）":frontText);
        front.setGravity(Gravity.CENTER);
        front.setTextColor(frontEmpty?Theme.INK_2:Theme.INK);
        if(zh){
            front.setTypeface(Theme.MEDIUM);
            front.setTextSize(frontEmpty?Theme.HEADLINE_SIZE:(frontText.length()>30?20:frontText.length()>18?22:26));
            front.setLineSpacing(0,1.3f);
        }else{
            front.setTypeface(Theme.SERIF);
            front.setTextSize(Theme.headwordSize(frontText,40));
            front.setLetterSpacing(-0.01f);
            front.setLineSpacing(0,1.1f);
        }
        content.addView(front,WordUi.lp());

        hairline=new View(this);
        hairline.setBackgroundColor(Theme.HAIRLINE);
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(ui.dp(36),Math.max(1,ui.dp(1)));
        hp.topMargin=ui.dp(Theme.SPACE_24);
        hp.bottomMargin=ui.dp(Theme.SPACE_24);
        content.addView(hairline,hp);

        String backText=zh?word.optString("english",""):word.optString("chinese","");
        boolean backEmpty=!zh&&backText.trim().isEmpty();
        back=new TextView(this);
        back.setText(backEmpty?"暂无中文释义（长按可补充）":backText);
        back.setGravity(Gravity.CENTER);
        back.setTextColor(backEmpty?Theme.INK_2:Theme.INK);
        if(zh){
            back.setTypeface(Theme.SERIF);
            back.setTextSize(Theme.headwordSize(backText,32));
            back.setLineSpacing(0,1.1f);
        }else{
            back.setTypeface(Theme.REGULAR);
            back.setTextSize(backEmpty?Theme.HEADLINE_SIZE:21);
            back.setLineSpacing(0,1.35f);
        }
        content.addView(back,WordUi.lp());

        // Example sentence: tap to pronounce without flipping or advancing the card (PRD VO-04).
        sentence=new TextView(this);
        sentence.setText(currentExample);
        sentence.setGravity(Gravity.CENTER);
        sentence.setTypeface(Theme.SERIF_ITALIC);
        sentence.setTextSize(15);
        sentence.setTextColor(Theme.INK_2);
        sentence.setLineSpacing(0,1.35f);
        sentence.setPadding(ui.dp(Theme.SPACE_12),ui.dp(Theme.SPACE_8),ui.dp(Theme.SPACE_12),ui.dp(Theme.SPACE_8));
        sentence.setContentDescription("朗读例句："+currentExample);
        sentence.setClickable(true);
        sentence.setFocusable(true);
        Theme.applyRipple(sentence,Theme.shape(this,Color.TRANSPARENT,Theme.RADIUS_CHIP),Theme.RIPPLE_LIGHT);
        Motion.press(sentence,.98f);
        sentence.setOnClickListener(v->{
            if(!currentExample.isEmpty()&&speech!=null)speech.speak(currentExample,"review_example");
        });
        sentence.setOnLongClickListener(v->true);
        content.addView(sentence,ui.lpMargin(Theme.SPACE_12,0));

        String category=word.optString("category","").trim();
        TextView catBadge=ui.chip(category,Theme.SUNK,Theme.INK_2);
        LinearLayout.LayoutParams catLp=new LinearLayout.LayoutParams(-2,-2);
        catLp.topMargin=ui.dp(Theme.SPACE_12);
        catLp.gravity=Gravity.CENTER_HORIZONTAL;
        catBadge.setVisibility(category.isEmpty()?View.GONE:(revealed?View.VISIBLE:View.INVISIBLE));
        content.addView(catBadge,catLp);
        categoryTag=catBadge;

        int level=Mastery.level(word);
        LinearLayout mastery=ui.row();
        mastery.setGravity(Gravity.CENTER);
        mastery.addView(new StageDots(this,5,level,false).ringNext(false));
        TextView masteryLabel=ui.type(Mastery.label(level),Theme.T_CAPTION);
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-2,-2);
        mp.leftMargin=ui.dp(Theme.SPACE_8);
        mastery.addView(masteryLabel,mp);
        content.addView(mastery,ui.lpMargin(Theme.SPACE_20,0));
        masteryRow=mastery;

        // Quiet inline relation link (no pill button chrome); tap opens interactive mind map.
        String relationLabel="";
        try{relationLabel=WordRelations.studyLabel(this,Words.stableId(word));}catch(Exception ignored){}
        boolean hasRelations=relationLabel!=null&&!relationLabel.isEmpty();
        LinearLayout relStrip=ui.row();
        relStrip.setGravity(Gravity.CENTER);
        relStrip.setPadding(ui.dp(Theme.SPACE_12),ui.dp(Theme.SPACE_8),ui.dp(Theme.SPACE_12),ui.dp(Theme.SPACE_8));
        relStrip.setBackground(Theme.shape(this,Color.TRANSPARENT,Theme.RADIUS_CHIP));
        ImageView relIcon=ui.icon(R.drawable.ic_layers,Theme.PRIMARY);
        LinearLayout.LayoutParams rip=new LinearLayout.LayoutParams(ui.dp(15),ui.dp(15));
        rip.rightMargin=ui.dp(Theme.SPACE_6);
        relStrip.addView(relIcon,rip);
        TextView relText=ui.type(hasRelations?relationLabel:"",Theme.T_CAPTION);
        relText.setTextColor(Theme.PRIMARY);
        relText.setTypeface(Theme.MEDIUM);
        relText.setSingleLine(true);
        relText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        int maxRelWidth=Math.max(ui.dp(160),Math.min(ui.dp(420),getResources().getDisplayMetrics().widthPixels-ui.dp(148)));
        relText.setMaxWidth(maxRelWidth);
        relStrip.addView(relText);
        ImageView relArrow=ui.icon(R.drawable.ic_chevron_right,Theme.PRIMARY);
        LinearLayout.LayoutParams rap=new LinearLayout.LayoutParams(ui.dp(14),ui.dp(14));
        rap.leftMargin=ui.dp(2);
        relStrip.addView(relArrow,rap);
        relStrip.setClickable(true);
        relStrip.setFocusable(true);
        relStrip.setContentDescription("查看相关词关联图："+relationLabel);
        Theme.applyRipple(relStrip,relStrip.getBackground(),Theme.RIPPLE_ACCENT);
        Motion.press(relStrip,.97f);
        relStrip.setOnClickListener(v->openRelations(word));
        relStrip.setOnLongClickListener(v->true);
        relStrip.setVisibility(hasRelations?(revealed?View.VISIBLE:View.INVISIBLE):View.GONE);
        LinearLayout.LayoutParams relationLp=new LinearLayout.LayoutParams(-2,-2);
        relationLp.topMargin=ui.dp(Theme.SPACE_12);
        relationLp.gravity=Gravity.CENTER_HORIZONTAL;
        content.addView(relStrip,relationLp);
        relationsRow=relStrip;

        card.addView(content,new LinearLayout.LayoutParams(-1,0,1));

        int answerState=revealed?View.VISIBLE:View.INVISIBLE;
        hairline.setVisibility(answerState);
        back.setVisibility(answerState);
        sentence.setVisibility(currentExample.isEmpty()?View.GONE:answerState);
        masteryRow.setVisibility(answerState);
        bindCard(card);
        return card;
    }

    /**
     * Card gestures:
     *   - Tap 1 reveals, Tap 2 marks “记得”
     *   - Swipe down marks “忘记” (0.86 follow up to 76dp threshold, C1-continuous progressive rubber-band
     *     damping past threshold, live terracotta cue & haptic, velocity handoff on release)
     *   - Multi-touch guard: tracks active pointer id; a second finger cancels the gesture cleanly
     *   - Full interruptibility: catching a springing-back card resumes seamlessly from current Y;
     *     touching during a leave transition advances to the next card immediately
     *   - Long-press opens word editor
     */
    private void bindCard(View card){
        card.setClickable(true);
        card.setFocusable(true);
        card.setLongClickable(false);
        Theme.applyRipple(card,card.getBackground(),Theme.RIPPLE_LIGHT);
        final int slop=ViewConfiguration.get(this).getScaledTouchSlop();
        final int timeout=ViewConfiguration.getLongPressTimeout();
        final float threshold=ui.dp(76);
        final float linearSlope=0.86f;
        final float rubberMax=ui.dp(68);
        final float flingDistance=ui.dp(42);
        final float flingVelocity=ui.dp(560);
        final float[] down=new float[2];
        final float[] baseDrag={0f};
        final int[] activePointer={MotionEvent.INVALID_POINTER_ID};
        final boolean[] held={false},dragging={false},crossed={false},returning={false},multiCanceled={false};
        final VelocityTracker[] tracker={null};

        final Runnable longPress=()->{
            held[0]=true;
            card.setPressed(false);
            card.animate().withEndAction(null).cancel();
            card.setScaleX(1);
            card.setScaleY(1);
            if(changing||currentWord==null||!card.isAttachedToWindow())return;
            Feedback.longPress(card);
            edit(currentWord);
        };

        card.setOnTouchListener((view,event)->{
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                activePointer[0]=event.getPointerId(0);
                multiCanceled[0]=false;
                held[0]=false;
                dragging[0]=false;
                down[0]=event.getRawX();
                down[1]=event.getRawY();
                if(tracker[0]!=null)tracker[0].recycle();
                tracker[0]=VelocityTracker.obtain();
                trackRaw(tracker[0],event);
                card.removeCallbacks(longPress);

                float curY=view.getTranslationY();
                view.animate().withEndAction(null).cancel();
                if(returning[0]&&curY>1f){
                    // Re-grabbing mid-spring-back: invert the rubber-band curve so follow resumes at curY with zero jump.
                    returning[0]=false;
                    float knee=threshold*linearSlope;
                    baseDrag[0]=curY<=knee?(curY/linearSlope):(threshold+Motion.inverseRubberBand(curY-knee,rubberMax,linearSlope));
                    dragging[0]=true;
                    crossed[0]=baseDrag[0]>=threshold;
                    view.setPressed(false);
                    if(forgetCue!=null){
                        forgetCue.animate().withEndAction(null).cancel();
                        updateForgetCueStyle(crossed[0]);
                        forgetCue.setAlpha(Math.min(1f,baseDrag[0]/(threshold*0.5f)));
                        forgetCue.setTranslationY(Math.min(ui.dp(14),curY*0.16f));
                    }
                    if(view.getParent()!=null)view.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                returning[0]=false;
                baseDrag[0]=0f;
                crossed[0]=false;
                // If caught mid Motion.enter, snap entry offsets so taps/drags start cleanly from rest.
                if(view.getAlpha()<1f||view.getTranslationX()!=0f||curY!=0f){
                    view.setAlpha(1f);
                    view.setTranslationX(0f);
                    view.setTranslationY(0f);
                }
                if(!changing)Feedback.press(view);
                Motion.pressDown(view,.99f);
                card.postDelayed(longPress,timeout);
                return false;
            }

            if(action==MotionEvent.ACTION_POINTER_DOWN){
                // Second finger cancels any active press or drag so multi-touch never flings or mis-triggers the card.
                card.removeCallbacks(longPress);
                view.setPressed(false);
                Feedback.releasePress(view);
                multiCanceled[0]=true;
                activePointer[0]=MotionEvent.INVALID_POINTER_ID;
                if(tracker[0]!=null){tracker[0].recycle();tracker[0]=null;}
                if(dragging[0]){
                    dragging[0]=false;
                    crossed[0]=false;
                    baseDrag[0]=0f;
                    returning[0]=true;
                    Motion.springBack(view,0f);
                    Motion.fadeOut(forgetCue,0,160,this::resetForgetCue);
                    if(view.getParent()!=null)view.getParent().requestDisallowInterceptTouchEvent(false);
                }else{
                    Motion.pressUp(view);
                }
                return true;
            }

            if(action==MotionEvent.ACTION_MOVE){
                if(multiCanceled[0]||activePointer[0]==MotionEvent.INVALID_POINTER_ID||event.findPointerIndex(activePointer[0])<0)return true;
                trackRaw(tracker[0],event);
                float dx=event.getRawX()-down[0];
                float dy=event.getRawY()-down[1];
                if(Math.hypot(dx,dy)>slop)card.removeCallbacks(longPress);
                // Only engage swipe-down forget when the host ScrollView is at top; scrolled long cards scroll back up first.
                boolean atScrollTop=ui.scroll==null||ui.scroll.getScrollY()<=0;
                if(!dragging[0]&&!held[0]&&!changing&&atScrollTop&&dy>slop*1.2f&&dy>Math.abs(dx)*1.2f){
                    dragging[0]=true;
                    view.setPressed(false);
                    Feedback.releasePress(view);
                    view.animate().withEndAction(null).cancel();
                    if(view.getParent()!=null)view.getParent().requestDisallowInterceptTouchEvent(true);
                }
                if(dragging[0]){
                    float dragY=Math.max(0f,baseDrag[0]+dy);
                    float extraDamped=dragY>threshold?Motion.rubberBand(dragY-threshold,rubberMax,linearSlope):0f;
                    float transY=dragY<=threshold?(dragY*linearSlope):(threshold*linearSlope+extraDamped);
                    float progressRatio=Math.min(1f,dragY/threshold);
                    view.setTranslationY(transY);
                    float s=1f-progressRatio*0.025f-(extraDamped/rubberMax)*0.01f;
                    view.setScaleX(s);
                    view.setScaleY(s);
                    boolean nowReady=dragY>=threshold;
                    if(nowReady!=crossed[0]){
                        crossed[0]=nowReady;
                        if(nowReady)Feedback.tick(view);
                        updateForgetCueStyle(nowReady);
                    }
                    if(forgetCue!=null){
                        forgetCue.setAlpha(Math.min(1f,dragY/(threshold*0.5f)));
                        forgetCue.setTranslationY(Math.min(ui.dp(14),transY*0.16f));
                    }
                    return true;
                }
                return false;
            }

            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                card.removeCallbacks(longPress);
                Feedback.releasePress(view);
                if(multiCanceled[0]){
                    multiCanceled[0]=false;
                    activePointer[0]=MotionEvent.INVALID_POINTER_ID;
                    if(tracker[0]!=null){tracker[0].recycle();tracker[0]=null;}
                    view.setPressed(false);
                    return true;
                }
                float dragY=Math.max(0f,baseDrag[0]+(event.getRawY()-down[1]));
                float vy=0f;
                if(tracker[0]!=null){
                    trackRaw(tracker[0],event);
                    tracker[0].computeCurrentVelocity(1000);
                    vy=tracker[0].getYVelocity();
                    tracker[0].recycle();
                    tracker[0]=null;
                }
                activePointer[0]=MotionEvent.INVALID_POINTER_ID;
                if(dragging[0]){
                    dragging[0]=false;
                    baseDrag[0]=0f;
                    boolean flungUp=vy<=-flingVelocity;
                    boolean commit=action==MotionEvent.ACTION_UP&&!changing&&!flungUp
                        &&(dragY>=threshold||(dragY>=flingDistance&&vy>=flingVelocity));
                    if(commit){
                        returning[0]=false;
                        Motion.fadeOut(forgetCue,0,100,null);
                        answer(false,session.answered(),view,true,Math.max(0f,vy));
                    }else{
                        returning[0]=true;
                        Motion.springBack(view,vy);
                        Motion.fadeOut(forgetCue,0,160,this::resetForgetCue);
                    }
                    return true;
                }
                Motion.pressUp(view);
                if(held[0])view.setPressed(false);
                return held[0];
            }
            return false;
        });

        card.setOnClickListener(v->{
            if(changing||currentWord==null)return;
            if(!revealed)revealAnswer(v);
            else answer(true,session.answered(),v,false,0f);
        });
    }

    /** Feeds screen-space coordinates to VelocityTracker so card translationY does not attenuate vy. */
    private static void trackRaw(VelocityTracker vt,MotionEvent e){
        if(vt==null)return;
        MotionEvent copy=MotionEvent.obtain(e);
        copy.setLocation(e.getRawX(),e.getRawY());
        vt.addMovement(copy);
        copy.recycle();
    }

    private void finishPendingTransition(){
        if(!changing||pendingTransition==null)return;
        Runnable next=pendingTransition;
        pendingTransition=null;
        if(cardView!=null)cardView.animate().withEndAction(null).cancel();
        next.run();
    }

    private void updateForgetCueStyle(boolean ready){
        if(forgetCue==null)return;
        if(ready){
            forgetCue.setText("松手标记忘记");
            forgetCue.setTextColor(Theme.DANGER);
            forgetCue.setBackground(Theme.shape(this,Theme.DANGER_SOFT,18));
        }else{
            forgetCue.setText("↓ 下滑标记忘记");
            forgetCue.setTextColor(Theme.INK_3);
            forgetCue.setBackground(Theme.shape(this,Theme.SUNK,18));
        }
    }

    private void revealAnswer(View source){
        if(revealed||changing)return;
        interaction.reveal(source);
        revealed=true;
        updateSpeakVisibility();

        hairline.setVisibility(View.VISIBLE);
        back.setVisibility(View.VISIBLE);
        Motion.enter(hairline,0,0);
        Motion.enter(back,0,30);
        int delay=60;
        if(!currentExample.isEmpty()){
            sentence.setVisibility(View.VISIBLE);
            Motion.enter(sentence,0,delay);
            delay+=30;
        }
        if(categoryTag!=null&&categoryTag.getVisibility()!=View.GONE){
            categoryTag.setVisibility(View.VISIBLE);
            Motion.enter(categoryTag,0,delay);
            delay+=20;
        }
        masteryRow.setVisibility(View.VISIBLE);
        Motion.enter(masteryRow,0,delay);
        if(relationsRow!=null&&relationsRow.getVisibility()!=View.GONE){
            relationsRow.setVisibility(View.VISIBLE);
            Motion.enter(relationsRow,0,delay);
        }
        cardView.setScaleX(1);
        cardView.setScaleY(1);

        lastAutoSpoken=-1;
        speakWordThenExample(currentWord.optString("english"),currentExample,true);
    }

    private void answer(boolean known,int expected,View source,boolean swipeDown,float releaseVy){
        if(changing||session.ended()||session.answered()!=expected)return;
        if(known&&!revealed)return;
        boolean firstAttempt=session.attemptsForCurrent()==0;
        JSONObject word=words.optJSONObject(session.current());
        long sourceTask=word==null?id:word.optLong("_taskId",id);
        int sourceIndex=word!=null&&word.has("_wordIndex")?word.optInt("_wordIndex"):session.current();
        String wordId=word==null?null:Words.stableId(word);
        try{
            if(!known&&sourceTask>0)WrongBook.record(this,sourceTask,sourceIndex,practice?0:expectedStage+1,words,"review:"+seed+":"+expected+":"+wordId,wordId);
            if(!practice&&sourceTask>0)Mastery.applyAnswer(this,sourceTask,sourceIndex,known,firstAttempt,words,wordId);
        }catch(Exception e){
            ui.error("结果保存失败，尚未提交本题："+e.getMessage());
            if(swipeDown&&cardView!=null){
                Motion.springBack(cardView);
                resetForgetCue();
            }
            return;
        }
        interaction.respond(source,known?Feedback.KNOWN:Feedback.RETRY);
        changing=true;
        if(speech!=null)speech.stop();
        session.answer(known);
        answers.append(known?'1':'0');
        revealed=false;

        progress.set(session.answered()/(float)session.total(),true);
        if(!session.ended())counter.setText(counterText());

        Runnable next=()->{
            pendingTransition=null;
            if(isFinishing()||isDestroyed())return;
            changing=false;
            show();
        };
        pendingTransition=next;
        if(swipeDown){
            enterFrom=0;
            Motion.leaveDown(cardView,releaseVy,next);
        }else{
            int toward=known?1:-1;
            enterFrom=-toward;
            Motion.leave(cardView,-toward,next);
        }
    }

    // ── Card menu & edit ──────────────────────────────────────────────────────

    private void more(){
        if(changing||currentWord==null)return;
        JSONObject word=currentWord;
        Sheet sheet=new Sheet(this)
            .item(R.drawable.ic_pen_line,"编辑这张卡","修改英文、中文、类别或例句",()->edit(word))
            .item(R.drawable.ic_layers,"相关词","近义、扩、同根、反义与关系图",()->openRelations(word))
            .item(R.drawable.ic_circle_alert,"手势说明","轻点翻面 / 记得，下滑忘记，长按编辑",()->showGestureGuide(false));
        if(ConnectionImages.exists(this,word.optString("connectionImage")))sheet.item(R.drawable.ic_images,"查看附带图片",()->Motion.open(this,new Intent(this,ConnectionImageActivity.class).putExtra("path",word.optString("connectionImage")).putExtra("english",word.optString("english"))));
        sheet.show();
    }

    private void openRelations(JSONObject word){
        if(word==null)return;
        String wid=Words.stableId(word);
        Motion.open(this,new Intent(this,RelationActivity.class).putExtra("wordId",wid).putExtra("english",word.optString("english")).putExtra("chinese",word.optString("chinese")));
    }

    private void edit(JSONObject word){
        LinearLayout form=ui.col();
        EditText en=formField(form,"英文","",word.optString("english"));
        TextView enErr=WordUi.fieldErrorView(this);
        form.addView(enErr,WordUi.lp());
        en.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){if(enErr.getVisibility()==View.VISIBLE&&s.toString().trim().length()>0)WordUi.setFieldError(en,enErr,null,false);}
            public void afterTextChanged(android.text.Editable e){}
        });
        EditText zh=formField(form,"中文","",word.optString("chinese"));
        EditText cat=formField(form,"所属类别","可留空，如“优秀的”相关",word.optString("category"));
        cat.setSingleLine(true);
        java.util.LinkedHashSet<String> cats=new java.util.LinkedHashSet<>();
        if(words!=null)for(int i=0;i<words.length();i++){
            JSONObject w=words.optJSONObject(i);
            String c=w==null?"":w.optString("category","").trim();
            if(!c.isEmpty())cats.add(c);
        }
        if(!cats.isEmpty()){
            LinearLayout chipRow=ui.row();
            for(String existing:cats){
                TextView chip=ui.chip(existing,Theme.PRIMARY_SOFT,Theme.PRIMARY);
                chip.setPadding(ui.dp(10),ui.dp(5),ui.dp(10),ui.dp(5));
                chip.setClickable(true);chip.setFocusable(true);
                Theme.applyRipple(chip,chip.getBackground(),Theme.RIPPLE_ACCENT);
                Motion.press(chip,.95f);
                chip.setOnClickListener(v->{cat.setText(existing);cat.setSelection(existing.length());Feedback.tick(v);});
                LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2);
                if(chipRow.getChildCount()>0)cp.leftMargin=ui.dp(6);
                chipRow.addView(chip,cp);
            }
            HorizontalScrollView hsv=new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.addView(chipRow);
            form.addView(hsv,ui.lpMargin(Theme.SPACE_8,0));
        }
        EditText ex=formField(form,"例句","可留空",word.optString("example"));
        TextView failure=ui.type("",Theme.T_CALLOUT);
        failure.setTextColor(Theme.DANGER);
        failure.setPadding(ui.dp(Theme.SPACE_4),0,ui.dp(Theme.SPACE_4),0);
        failure.setVisibility(View.GONE);
        form.addView(failure,ui.lpMargin(Theme.SPACE_12,0));
        new Sheet(this)
            .title("编辑单词卡")
            .content(form)
            .secondary("取消",null)
            .primaryIf("保存",()->{
                if(en.getText().toString().trim().isEmpty()){
                    WordUi.setFieldError(en,enErr,"英文不能为空",true);
                    en.requestFocus();
                    return false;
                }
                Object oldEnglish=word.opt("english");
                Object oldChinese=word.opt("chinese");
                Object oldCategory=word.opt("category");
                Object oldExample=word.opt("example");
                try{
                    long targetId=word.optLong("_taskId",id);
                    int hint=word.has("_wordIndex")?word.optInt("_wordIndex"):session.current();
                    String wordId=Words.stableId(word);
                    JSONObject current=Store.find(this,targetId);
                    if(current==null)throw new Exception("任务不存在");
                    JSONArray stored=current.optJSONArray("words");
                    int located=Words.locate(stored,hint,wordId);
                    if(located<0)throw new Exception("单词卡已不存在");
                    JSONObject target=stored.getJSONObject(located);
                    Words.stableId(target);
                    String nextCat=cat.getText().toString().trim();
                    target.put("english",en.getText().toString().trim())
                        .put("chinese",zh.getText().toString().trim())
                        .put("category",nextCat)
                        .put("example",ex.getText().toString().trim());
                    word.put("english",target.optString("english")).put("chinese",target.optString("chinese")).put("category",nextCat).put("example",target.optString("example")).put("wordId",Words.stableId(target));
                    Store.updateCard(this,targetId,located,target);
                    if(selectionId!=null)TrainingStore.updateWord(this,selectionId,word);
                }catch(Exception e){
                    restore(word,"english",oldEnglish);
                    restore(word,"chinese",oldChinese);
                    restore(word,"category",oldCategory);
                    restore(word,"example",oldExample);
                    String reason=e.getMessage();
                    failure.setText("保存失败："+(reason==null||reason.isEmpty()?"请稍后重试":reason));
                    if(failure.getVisibility()!=View.VISIBLE){
                        failure.setVisibility(View.VISIBLE);
                        Motion.enter(failure);
                    }
                    return false;
                }
                show();
                ui.toast("单词卡已保存");
                return true;
            })
            .show();
    }

    private static void restore(JSONObject word,String key,Object value){
        try{
            if(value==null)word.remove(key);
            else word.put(key,value);
        }catch(Exception ignored){}
    }

    private EditText formField(LinearLayout form,String label,String hint,String value){
        TextView l=ui.type(label,Theme.T_CALLOUT);
        l.setTypeface(Theme.MEDIUM);
        l.setTextColor(Theme.INK_2);
        l.setPadding(ui.dp(Theme.SPACE_4),0,0,0);
        form.addView(l,ui.lpMargin(form.getChildCount()==0?Theme.SPACE_4:Theme.SPACE_16,Theme.SPACE_6));
        EditText e=ui.input(hint,value);
        form.addView(e,WordUi.lp());
        return e;
    }

    // ── Summary ───────────────────────────────────────────────────────────────

    private void summary(){
        sessionChrome=false;
        cardView=null;
        speakTop=null;
        ui.startModal(practice?"任意复习":taskTitle);
        LinearLayout body=ui.body;

        JSONObject task=Store.find(this,id);
        boolean eligible=!practice&&task!=null&&!task.optBoolean("done")&&task.optInt("stage")==expectedStage;

        LinearLayout hero=ui.col();
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(0,ui.dp(Theme.SPACE_32),0,0);
        FrameLayout halo=new FrameLayout(this);
        halo.setBackground(Theme.oval(Theme.PRIMARY_SOFT));
        halo.addView(ui.icon(R.drawable.ic_circle_check,Theme.PRIMARY),new FrameLayout.LayoutParams(ui.dp(30),ui.dp(30),Gravity.CENTER));
        hero.addView(halo,new LinearLayout.LayoutParams(ui.dp(68),ui.dp(68)));
        TextView title=ui.type(practice?"这次练习结束了":"本轮已看完",Theme.T_TITLE);
        title.setGravity(Gravity.CENTER);
        hero.addView(title,ui.lpMargin(Theme.SPACE_20,0));
        TextView sentenceLine=Theme.tnum(ui.type("共 "+words.length()+" 个单词，标记“忘记” "+session.repeats()+" 次",Theme.T_CALLOUT));
        sentenceLine.setGravity(Gravity.CENTER);
        hero.addView(sentenceLine,ui.lpMargin(Theme.SPACE_8,0));
        body.addView(hero,WordUi.lp());

        LinearLayout stats=ui.card();
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(ui.dp(Theme.SPACE_8),ui.dp(Theme.SPACE_20),ui.dp(Theme.SPACE_8),ui.dp(Theme.SPACE_20));
        stats.setGravity(Gravity.CENTER_VERTICAL);
        TextView wordCount=statColumn(stats,"单词");
        statDivider(stats);
        TextView forgotCount=statColumn(stats,"忘记");
        statDivider(stats);
        TextView average=statColumn(stats,"平均掌握");
        String avg=String.format(Locale.CHINA,"%.1f",Mastery.average(words));
        SpannableString avgText=new SpannableString(avg+"/5");
        avgText.setSpan(new AbsoluteSizeSpan(Theme.BODY_SIZE,true),avg.length(),avgText.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        avgText.setSpan(new ForegroundColorSpan(Theme.INK_2),avg.length(),avgText.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        average.setText(avgText);
        body.addView(stats,ui.lpMargin(Theme.SPACE_32,0));
        Motion.count(wordCount,words.length(),"");
        Motion.count(forgotCount,session.repeats(),"");

        String hint=summaryHint(task,eligible);
        if(hint!=null){
            TextView note=Theme.tnum(ui.type(hint,Theme.T_CAPTION));
            note.setTextColor(Theme.INK_2);
            note.setGravity(Gravity.CENTER);
            note.setPadding(ui.dp(Theme.SPACE_12),0,ui.dp(Theme.SPACE_12),0);
            body.addView(note,ui.lpMargin(Theme.SPACE_16,0));
        }

        String againLabel=practice?"再练一遍":"再复习一遍";
        View.OnClickListener again=v->{
            seed=System.nanoTime();
            session=new ReviewSession(words.length(),selectionId==null&&Store.prefs(this).getBoolean("shuffleWords",false),seed);
            lastAutoSpoken=-1;
            answers.setLength(0);
            revealed=false;
            show();
        };
        LinearLayout links=ui.row();
        links.setGravity(Gravity.CENTER);
        Button moreOptions=ui.textButton("更多选项",v->summaryMore());
        Button home=ui.textButton("返回主页",v->{if(eligible)onBackPressed();else finish();});
        home.setTextColor(Theme.INK_2);
        links.addView(moreOptions);
        View dot=new View(this);
        dot.setBackground(Theme.oval(Theme.HAIRLINE));
        LinearLayout.LayoutParams dotLp=new LinearLayout.LayoutParams(ui.dp(4),ui.dp(4));
        dotLp.leftMargin=ui.dp(Theme.SPACE_8);
        dotLp.rightMargin=ui.dp(Theme.SPACE_8);
        links.addView(dot,dotLp);
        links.addView(home);

        if(eligible)ui.pin(ui.primaryButton(completeLabel(),v->chooseSpelling()),ui.secondaryButton(againLabel,again),links);
        else ui.pin(ui.primaryButton(againLabel,again),links);

        Motion.stagger(body);
        syncNoticeOffset();
    }

    private String completeLabel(){
        SharedPreferences prefs=Store.prefs(this);
        if(!prefs.getBoolean("spellingConfigured",false)||prefs.getBoolean("askSpellingMode",false))return "完成本轮并选择拼写";
        int saved=prefs.getInt("spellingMode",SpellingPlan.NONE);
        if(saved==SpellingPlan.ALL)return "完成并拼写";
        if(saved==SpellingPlan.WRONG_ONLY)return "完成并拼写错词";
        if(prefs.getBoolean("spellForgottenWords",false)&&session.repeats()>0)return "完成并拼写忘记的词";
        return "完成本轮";
    }

    private String summaryHint(JSONObject task,boolean eligible){
        if(practice)return "任意复习不计入计划轮次，也不会推进提醒。";
        if(task==null)return null;
        if(!eligible)return "这一轮的计划已记录，本次复习不会再推进提醒。";
        try{
            JSONArray intervals=task.getJSONArray("intervals");
            int next=expectedStage+1;
            if(next>=intervals.length())return "这是计划中的最后一轮，完成后这组单词就全部复习完了。";
            long due=Schedule.due(System.currentTimeMillis(),intervals.getLong(next),Store.windows(task.optString("windows")));
            return "完成后记为第 "+next+" 轮，下一次复习约在"+when(due)+"。";
        }catch(Exception e){
            return null;
        }
    }

    private static String when(long at){return WordUi.relativeTime(at);}

    private TextView statColumn(LinearLayout parent,String label){
        LinearLayout column=ui.col();
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView value=Theme.tnum(ui.type("0",Theme.T_TITLE));
        value.setGravity(Gravity.CENTER);
        column.addView(value,WordUi.lp());
        TextView caption=ui.type(label,Theme.T_CAPTION);
        caption.setTextColor(Theme.INK_2);
        caption.setGravity(Gravity.CENTER);
        column.addView(caption,ui.lpMargin(Theme.SPACE_4,0));
        parent.addView(column,WordUi.weight());
        return value;
    }

    private void statDivider(LinearLayout parent){
        View line=new View(this);
        line.setBackgroundColor(Theme.HAIRLINE);
        parent.addView(line,new LinearLayout.LayoutParams(Math.max(1,ui.dp(.75f)),ui.dp(32)));
    }

    private void syncNoticeOffset(){
        ui.footer.post(()->{
            float density=getResources().getDisplayMetrics().density;
            Notice.setBottomOffset(this,(int)(ui.footer.getHeight()/density));
        });
    }

    private void summaryMore(){
        ArrayList<String> labels=new ArrayList<>();
        int flipTo=sessionChineseBiased()?0:1;
        labels.add(flipTo==1?"换向再复习（先中文）":"换向再复习（先英文）");
        if(session.repeats()>0)labels.add("错词义项练习");
        if(!practice)labels.add("AI 本轮复盘");
        Sheet sheet=new Sheet(this).title("更多选项");
        for(String label:labels){
            int icon=label.startsWith("换向")?R.drawable.ic_repeat:label.startsWith("错词")?R.drawable.ic_target:R.drawable.ic_sparkles;
            sheet.item(icon,label,()->{
                if(label.startsWith("换向")){
                    forward(new Intent(this,ReviewActivity.class).putExtra("taskId",id).putExtra("forceMode",flipTo).putExtra("practice",practice));
                }else if(label.startsWith("错词")){
                    forward(new Intent(this,SenseQuizActivity.class).putExtra("taskId",id).putExtra("wrongOnly",true));
                }else aiSummary();
            });
        }
        sheet.secondary("取消",null).show();
    }

    private void aiSummary(){
        if(aiBusy)return;
        if(!AiSettings.ready(this)){ui.error(AiSettings.notReadyMessage(this));return;}
        JSONObject payload;
        try{
            JSONArray weak=new JSONArray();
            int[] missed=session.missedIndices();
            for(int index:missed){
                JSONObject w=words.optJSONObject(index);
                if(w!=null)weak.put(w.optString("english"));
            }
            payload=new JSONObject()
                .put("total",words.length())
                .put("forgotten",session.repeats())
                .put("weakWords",weak)
                .put("avgMastery",Mastery.average(words));
        }catch(Exception e){
            ui.error(e.getMessage());
            return;
        }

        aiBusy=true;
        final int gen=++aiSummaryGen;
        final java.util.concurrent.Future<?>[] req=new java.util.concurrent.Future<?>[1];
        final Sheet[] sheet={null};
        // Delay 200ms before opening the static skeleton sheet so fast completions / immediate errors never flash.
        aiSkeletonDelay.schedule(()->{
            if(gen!=aiSummaryGen||!aiBusy||isFinishing()||isDestroyed())return;
            WordUi.SkeletonView sk=ui.skeletonSheetContent("正在汇总本轮复习表现与薄弱词…",3,false);
            Sheet s=new Sheet(this).title("AI 本轮复盘").content(sk.root).secondary("取消",null);
            s.onDismiss(()->{
                if(gen!=aiSummaryGen)return;
                aiSummaryGen++;
                if(pendingAi==req[0]){AiClient.cancel(pendingAi);pendingAi=null;}
                aiBusy=false;
            });
            sheet[0]=s.show();
        });
        try{
            req[0]=AiClient.chatJson(this,AiPrompts.systemReviewSummary(),AiPrompts.userReviewSummary(payload.toString()),new AiClient.Callback(){
                @Override public void onResult(JSONObject json){
                    if(gen!=aiSummaryGen||isFinishing()||isDestroyed())return;
                    aiSkeletonDelay.cancel();
                    aiBusy=false;
                    pendingAi=null;
                    String body=json.optString("summary","")+"\n\n下一步："+json.optString("next","");
                    JSONArray weakList=json.optJSONArray("weak");
                    if(weakList!=null&&weakList.length()>0){
                        StringBuilder w=new StringBuilder("薄弱词：");
                        for(int i=0;i<weakList.length();i++){
                            if(i>0)w.append("、");
                            w.append(weakList.optString(i));
                        }
                        body=w+"\n\n"+body;
                    }
                    TextView text=ui.type(body.trim(),Theme.T_BODY);
                    text.setTextIsSelectable(true);
                    if(sheet[0]!=null&&sheet[0].isShowing()){
                        sheet[0].onDismiss(null);
                        Motion.layout(sheet[0].body);
                        sheet[0].clearContent().content(text);
                        if(sheet[0].secondaryButton()!=null)sheet[0].secondaryButton().setText("关闭");
                    }else if(sheet[0]==null){
                        new Sheet(ReviewActivity.this).title("AI 本轮复盘").content(text).secondary("关闭",null).show();
                    }
                }
                @Override public void onError(String message){
                    if(gen!=aiSummaryGen||isFinishing()||isDestroyed())return;
                    aiSkeletonDelay.cancel();
                    aiBusy=false;
                    pendingAi=null;
                    String copy=message==null||message.isEmpty()?"AI 请求失败":message;
                    if(sheet[0]!=null&&sheet[0].isShowing()){
                        sheet[0].onDismiss(null);
                        LinearLayout box=ui.col();
                        TextView error=ui.type(copy,Theme.T_CALLOUT);
                        error.setTextColor(Theme.DANGER);
                        box.addView(error,WordUi.lp());
                        box.addView(ui.tonalButton("重试",R.drawable.ic_rotate_cw,v->{sheet[0].dismiss();aiSummary();}),ui.lpMargin(Theme.SPACE_16,0));
                        Motion.layout(sheet[0].body);
                        sheet[0].clearContent().content(box);
                        if(sheet[0].secondaryButton()!=null)sheet[0].secondaryButton().setText("关闭");
                    }else{
                        ui.error(copy);
                    }
                }
            });
            pendingAi=req[0];
        }catch(Exception e){
            aiSkeletonDelay.cancel();
            aiBusy=false;
            if(sheet[0]!=null&&sheet[0].isShowing())sheet[0].dismiss();
            ui.error(e.getMessage());
        }
    }

    // ── Completion ────────────────────────────────────────────────────────────

    private void chooseSpelling(){
        SharedPreferences prefs=Store.prefs(this);
        int saved=prefs.getInt("spellingMode",SpellingPlan.NONE);
        boolean configured=prefs.getBoolean("spellingConfigured",false);
        if(configured&&!prefs.getBoolean("askSpellingMode",false)){complete(saved);return;}

        LinearLayout content=ui.col();
        RadioGroup choices=new RadioGroup(this);
        choices.setOrientation(RadioGroup.VERTICAL);
        String[] labels={"拼写全部单词","拼写本词组错题本中的错词","不拼写"};
        for(int i=0;i<labels.length;i++){
            RadioGroup.LayoutParams p=new RadioGroup.LayoutParams(-1,-2);
            if(i>0)p.topMargin=ui.dp(Theme.SPACE_8);
            choices.addView(choiceRow(labels[i],i),p);
        }
        choices.check(Math.max(0,Math.min(2,saved)));
        paintChoices(choices);
        choices.setOnCheckedChangeListener((group,checked)->{
            paintChoices(group);
            Feedback.tick(group);
        });
        content.addView(choices,ui.lpMargin(Theme.SPACE_4,0));
        CheckBox askAgain=checkBox("以后每轮复习后都重新询问",prefs.getBoolean("askSpellingMode",false));
        content.addView(askAgain,ui.lpMargin(Theme.SPACE_8,0));

        Sheet sheet=new Sheet(this);
        sheet.title(configured?"完成并选择拼写":"设置复习后的拼写")
            .message("会保存为默认方式，可在「我的 › 复习与拼写」修改。")
            .content(content)
            .secondary("取消",null);
        sheet.primaryIf("完成本轮",()->{
            int selected=choices.getCheckedRadioButtonId();
            if(selected<0){ui.toast("请选择一种拼写方式");return false;}
            Store.prefs(this).edit()
                .putInt("spellingMode",selected)
                .putBoolean("spellingConfigured",true)
                .putBoolean("askSpellingMode",askAgain.isChecked())
                .apply();
            sheet.dismiss();
            complete(selected);
            return true;
        });
        sheet.show();
    }

    private RadioButton choiceRow(String label,int id){return ui.choice(label,null,id);}

    private static void paintChoices(RadioGroup group){
        for(int i=0;i<group.getChildCount();i++){
            View child=group.getChildAt(i);
            if(child instanceof RadioButton)((RadioButton)child).setTypeface(((RadioButton)child).isChecked()?Theme.MEDIUM:Theme.REGULAR);
        }
    }

    private CheckBox checkBox(String label,boolean checked){return ui.check(label,checked);}

    private void forward(Intent next){Motion.replace(this,next);}

    private void complete(int spellingMode){
        if(completed)return;
        try{
            JSONObject task=Store.find(this,id);
            if(task==null||task.optBoolean("done")||task.optInt("stage")!=expectedStage){
                finish();
                ui.toast("本轮状态已变化，未重复推进阶段");
                return;
            }
            long now=System.currentTimeMillis();
            int next=expectedStage+1;
            JSONArray history=task.getJSONArray("history");
            history.put(new JSONObject().put("stage",next).put("at",now).put("repeatCount",session.repeats()).put("spellingMode",spellingMode));
            task.put("stage",next).put("snoozes",0);
            if(next>=task.getJSONArray("intervals").length())task.put("done",true);
            else task.put("due",Schedule.due(now,task.getJSONArray("intervals").getLong(next),Store.windows(task.optString("windows"))));
            LocalStore.inTransaction(this,()->{
                LocalStore.writeTaskLocked(LocalStore.database(),task,-1);
                if(!Store.prefs(this).edit().putInt("spellingMode",spellingMode).commit())throw new IllegalStateException("复习结果未能写入设备");
            });
            Alarms.cancel(this,id);
            if(!task.optBoolean("done"))Alarms.schedule(this,task);
            completed=true;
            interaction.confirm(getWindow().getDecorView());

            JSONArray storedWords=task.optJSONArray("words");
            int wordTotal=storedWords==null?words.length():storedWords.length();
            ArrayList<Integer> wrongHits=new ArrayList<>();
            JSONArray wrongSource=storedWords!=null?storedWords:words;
            for(int i=0;i<wrongSource.length();i++){
                JSONObject word=wrongSource.optJSONObject(i);
                if(word!=null&&WrongBook.inBook(WrongBook.stateForWord(this,word)))wrongHits.add(i);
            }
            int[] wrongIndices=new int[wrongHits.size()];
            for(int i=0;i<wrongHits.size();i++)wrongIndices[i]=wrongHits.get(i);
            int[] indices=SpellingPlan.indices(spellingMode,wordTotal,wrongIndices);
            int[] forgotten=session.missedIndices();
            if(Store.prefs(this).getBoolean("spellForgottenWords",false))indices=SpellingPlan.include(indices,forgotten,words.length());
            int[] examples=Store.prefs(this).getBoolean("addExamplesForForgotten",false)?ExampleActivity.missingExampleIndices(storedWords,forgotten):new int[0];

            if(indices.length>0){
                String selection=TrainingStore.forTask(this,id,indices);
                Intent nextStep=new Intent(this,SpellingActivity.class)
                    .putExtra("taskId",id)
                    .putExtra("selectionId",selection)
                    .putExtra("round",next)
                    .putExtra("indices",indices)
                    .putExtra("historyAt",now)
                    .putExtra("exampleIndices",examples)
                    .putExtra("wrongMode",spellingMode==SpellingPlan.WRONG_ONLY)
                    .putExtra("sessionId",UUID.randomUUID().toString())
                    .putExtra("attemptId",UUID.randomUUID().toString());
                forward(nextStep);
            }else if(examples.length>0){
                forward(new Intent(this,ExampleActivity.class).putExtra("taskId",id).putExtra("indices",examples).putExtra("notice","第 "+next+" 轮已记录"));
            }else{
                String msg=task.optBoolean("done")?"已完成全部 "+next+" 轮":"已完成第 "+next+" 轮 · 下次 "+when(task.optLong("due"));
                finish();
                ui.toast(msg);
            }
        }catch(Exception e){
            ui.error("保存失败："+e.getMessage());
        }
    }
}
