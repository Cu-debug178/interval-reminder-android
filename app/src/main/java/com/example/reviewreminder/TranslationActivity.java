package com.example.reviewreminder;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.concurrent.Future;

/**
 * AI 翻译训练 — Paper & Ink dual-mode translation practice (节省模式 / AI 批改模式) with English
 * click-to-speak audio, single or batch AI grading, and persistent history in SQLite.
 */
public final class TranslationActivity extends ScreenActivity {
    private static final int[] COUNTS={3,5,8,10};
    private static final String[] DIFFICULTIES={"简单","适中","挑战"};
    private WordUi ui;
    private String selectionId;
    private JSONArray words,current=new JSONArray();
    private int position,gradingMode,directionIndex,countIndex=1,difficultyIndex=1;
    private Future<?> pending;
    private boolean generating,grading,active=true;
    /** Bumped on cancel / screen switch so late callbacks from superseded AI jobs are ignored. */
    private int aiGen;
    private final WordUi.DelayedShow skeletonDelay=new WordUi.DelayedShow();
    private EditText answer,note;
    private TextView answerErr,batchStage;
    private LinearLayout genSkeletonHost,feedbackHost;
    private Button generateBtn,gradeSingleBtn,gradeAllBtn;
    private SpeechManager speech;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ui=new WordUi(this);
        speech=new SpeechManager(this);
        selectionId=getIntent().getStringExtra("selectionId");
        try{
            JSONObject selection=TrainingStore.selection(this,selectionId);
            if(selection==null)throw new IllegalStateException("训练选词已失效");
            words=selection.getJSONArray("words");
            if(state!=null){
                current=new JSONArray(state.getString("current","[]"));
                position=state.getInt("position",0);
            }
            if(current.length()>0)showExercise();
            else showSetup();
        }catch(Exception e){ui.error(e.getMessage());finish();}
    }

    @Override protected void onSaveInstanceState(Bundle out){
        saveCurrent();
        out.putString("current",current.toString());
        out.putInt("position",position);
        super.onSaveInstanceState(out);
    }

    private void resetPendingAi(){
        aiGen++;
        skeletonDelay.cancel();
        AiClient.cancel(pending);
        pending=null;
        generating=false;
        grading=false;
        batchStage=null;
    }

    private void showSetup(){
        saveCurrent();
        resetPendingAi();
        answer=null;note=null;answerErr=null;feedbackHost=null;gradeSingleBtn=null;gradeAllBtn=null;
        ui.start("AI 翻译训练");
        ui.body.addView(ui.type("已选 "+words.length()+" 个单词。题目生成后保存在本机 SQLite，节省模式可离线反复练习。",Theme.T_CALLOUT),WordUi.lp());

        ui.section(ui.body,"出题设置",null);
        LinearLayout box=ui.card();
        box.addView(ui.type("翻译方向",Theme.T_CAPTION),WordUi.lp());
        box.addView(ui.segmented(new String[]{"英译中（默认）","中译英"},directionIndex,i->directionIndex=i),ui.lpMargin(Theme.SPACE_6,Theme.SPACE_16));

        box.addView(ui.type("题目数量",Theme.T_CAPTION),WordUi.lp());
        box.addView(ui.segmented(new String[]{"3 题","5 题","8 题","10 题"},countIndex,i->countIndex=i),ui.lpMargin(Theme.SPACE_6,Theme.SPACE_16));

        box.addView(ui.type("难度",Theme.T_CAPTION),WordUi.lp());
        box.addView(ui.segmented(DIFFICULTIES,difficultyIndex,i->difficultyIndex=i),ui.lpMargin(Theme.SPACE_6,Theme.SPACE_16));

        box.addView(ui.type("批改模式",Theme.T_CAPTION),WordUi.lp());
        box.addView(ui.segmented(new String[]{"节省模式（自评）","AI 问答批改"},gradingMode,i->gradingMode=i),ui.lpMargin(Theme.SPACE_6,0));
        ui.body.addView(box,WordUi.lp());

        generateBtn=ui.primaryButton("生成小批量题目",v->startGenerate());
        ui.body.addView(generateBtn,ui.lpMargin(Theme.SPACE_16,0));

        genSkeletonHost=ui.col();
        genSkeletonHost.setVisibility(View.GONE);
        ui.body.addView(genSkeletonHost,ui.lpMargin(Theme.SPACE_16,0));

        ui.section(ui.body,"历史题目","点击查看或再练");
        JSONArray all=TranslationStore.all(this);
        if(all.length()==0){
            ui.body.addView(ui.empty(R.drawable.ic_file_text,"还没有翻译练习记录","在上方选好方向与难度后生成题目，题目会保存在本机以便反复练习。","生成小批量题目",v->startGenerate()),WordUi.lp());
        }else{
            LinearLayout list=ui.group();
            for(int i=all.length()-1;i>=0&&i>=all.length()-15;i--){
                JSONObject exercise=all.optJSONObject(i);
                if(exercise==null)continue;
                String dir="en_zh".equals(exercise.optString("direction"))?"英译中":"中译英";
                String state=!exercise.optString("aiFeedback").isEmpty()?"AI 已批改":(exercise.optString("selfRating").isEmpty()?"未完成":exercise.optString("selfRating"));
                ui.item(list,0,exercise.optString("prompt"),dir+" · "+exercise.optString("difficulty","")+" · "+state,null,true,v->{
                    current=new JSONArray().put(exercise);position=0;showExercise();
                });
            }
            ui.body.addView(list,WordUi.lp());
        }
    }

    private void startGenerate(){
        if(generating)return;
        if(!AiSettings.ready(this)){ui.error(AiSettings.notReadyMessage(this));return;}
        generating=true;
        final int gen=++aiGen;
        final int amount=COUNTS[countIndex];
        WordUi.setLoading(generateBtn,true,"正在生成…");
        // Show final-layout static word/exercise skeleton rows only if generation exceeds 200ms.
        skeletonDelay.schedule(()->{
            if(gen!=aiGen||!generating||isFinishing()||!active||genSkeletonHost==null)return;
            Motion.layout(ui.body);
            genSkeletonHost.removeAllViews();
            LinearLayout head=ui.row();
            TextView stage=ui.type("正在生成 "+amount+" 道翻译练习…",Theme.T_CALLOUT);
            stage.setTextColor(Theme.INK_2);
            stage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            head.addView(stage,WordUi.weight());
            Button cancel=ui.textButton("取消",v->cancelGenerate());
            cancel.setTextColor(Theme.INK_2);
            cancel.setMinHeight(ui.dp(Theme.TOUCH));cancel.setMinimumHeight(ui.dp(Theme.TOUCH));
            Theme.applyRipple(cancel,cancel.getBackground(),Theme.RIPPLE_LIGHT);
            head.addView(cancel,new LinearLayout.LayoutParams(-2,-2));
            genSkeletonHost.addView(head,WordUi.lp());
            genSkeletonHost.addView(ui.skeletonWordCardGroup(Math.min(3,amount)),ui.lpMargin(Theme.SPACE_8,0));
            genSkeletonHost.setVisibility(View.VISIBLE);
            Motion.enter(genSkeletonHost);
        });
        generate(gen,amount);
    }

    private void cancelGenerate(){
        if(!generating)return;
        boolean wasShown=skeletonDelay.shown();
        resetPendingAi();
        if(wasShown&&genSkeletonHost!=null){
            Motion.layout(ui.body);
            genSkeletonHost.removeAllViews();
            genSkeletonHost.setVisibility(View.GONE);
        }
        WordUi.setLoading(generateBtn,false,null,"生成小批量题目");
        ui.toast("已取消生成");
    }

    private void generate(int gen,int amount){
        try{
            JSONArray targets=new JSONArray();
            int limit=Math.min(words.length(),20);
            for(int i=0;i<limit;i++){
                JSONObject w=words.optJSONObject(i);
                if(w!=null)targets.put(new JSONObject().put("english",w.optString("english")).put("chinese",w.optString("chinese")));
            }
            String dir=directionIndex==0?"en_zh":"zh_en";
            String diff=DIFFICULTIES[difficultyIndex];
            final int chosenMode=gradingMode;
            pending=AiClient.chatJson(this,AiPrompts.systemTranslation(),AiPrompts.userTranslation(targets.toString(),amount,dir,diff),new AiClient.Callback(){
                @Override public void onResult(JSONObject json){
                    if(gen!=aiGen||isFinishing()||!active)return;
                    boolean wasShown=skeletonDelay.shown();
                    skeletonDelay.cancel();
                    generating=false;
                    pending=null;
                    if(wasShown&&genSkeletonHost!=null){
                        genSkeletonHost.removeAllViews();
                        genSkeletonHost.setVisibility(View.GONE);
                    }
                    WordUi.setLoading(generateBtn,false,null,"生成小批量题目");
                    try{
                        JSONArray items=json.optJSONArray("items");
                        if(items==null||items.length()==0)throw new IllegalStateException("模型没有返回有效题目");
                        current=new JSONArray();
                        for(int i=0;i<items.length();i++){
                            JSONObject item=items.optJSONObject(i);
                            if(item==null||item.optString("prompt").trim().isEmpty()||item.optString("reference").trim().isEmpty())continue;
                            JSONObject created=TranslationStore.create(item,selectionId,dir,diff,chosenMode);
                            TranslationStore.add(TranslationActivity.this,created);
                            current.put(created);
                        }
                        if(current.length()==0)throw new IllegalStateException("题目字段不完整，请重试");
                        position=0;
                        showExercise();
                    }catch(Exception e){ui.error(e.getMessage());}
                }
                @Override public void onError(String message){
                    if(gen!=aiGen||isFinishing()||!active)return;
                    boolean wasShown=skeletonDelay.shown();
                    skeletonDelay.cancel();
                    generating=false;
                    pending=null;
                    if(wasShown&&genSkeletonHost!=null){
                        Motion.layout(ui.body);
                        genSkeletonHost.removeAllViews();
                        genSkeletonHost.setVisibility(View.GONE);
                    }
                    WordUi.setLoading(generateBtn,false,null,"重试生成");
                    ui.error(message+"；已有题目和答案未改动");
                }
            });
        }catch(Exception e){
            skeletonDelay.cancel();
            generating=false;
            pending=null;
            WordUi.setLoading(generateBtn,false,null,"生成小批量题目");
            ui.error(e.getMessage());
        }
    }

    private void showExercise(){
        if(current.length()==0){showSetup();return;}
        resetPendingAi();
        genSkeletonHost=null;generateBtn=null;
        position=Math.max(0,Math.min(position,current.length()-1));
        note=null;
        JSONObject exercise=current.optJSONObject(position);
        gradingMode=exercise.optInt("gradingMode",0);
        boolean enToZh="en_zh".equals(exercise.optString("direction"));
        String diff=exercise.optString("difficulty","");
        ui.startModal((position+1)+" / "+current.length()+" · "+(enToZh?"英译中":"中译英")+(diff.isEmpty()?"":" · "+diff));
        ui.barTitle.setTextSize(Theme.CALLOUT_SIZE);
        ui.barTitle.setTypeface(Theme.MEDIUM);
        ui.barTitle.setTextColor(Theme.INK_2);
        ui.barTitle.setFontFeatureSettings("tnum");
        ui.body.setPadding(ui.dp(Theme.PAGE_PAD),ui.dp(Theme.SPACE_2),ui.dp(Theme.PAGE_PAD),ui.dp(Theme.SPACE_24));

        ProgressLine bar=new ProgressLine(this);
        bar.set((position+1)/(float)Math.max(1,current.length()),false);
        ui.body.addView(bar,ui.lpMargin(0,Theme.SPACE_16));

        // Prompt card with visible speaker icon for English text (PRD VO-04).
        LinearLayout card=ui.card();
        LinearLayout promptRow=ui.row();
        promptRow.setGravity(Gravity.TOP);
        TextView prompt=ui.type(exercise.optString("prompt"),Theme.T_HEADLINE);
        prompt.setTextSize(20);
        if(enToZh)prompt.setTypeface(Theme.SERIF);
        promptRow.addView(prompt,WordUi.weight());
        final String englishText=enToZh?exercise.optString("prompt"):exercise.optString("reference");
        if(enToZh){
            ImageButton speakBtn=ui.iconButton(R.drawable.ic_volume_2,"朗读题目英文",v->speech.speak(englishText,"translation"));
            promptRow.addView(speakBtn,new LinearLayout.LayoutParams(ui.dp(44),ui.dp(44)));
            prompt.setClickable(true);prompt.setFocusable(true);
            Theme.applyRipple(prompt,null,Theme.RIPPLE_LIGHT);
            prompt.setOnClickListener(v->speech.speak(englishText,"translation"));
        }
        card.addView(promptRow,WordUi.lp());
        ui.body.addView(card,ui.lpMargin(0,Theme.SPACE_16));

        TextView ansLabel=ui.type("你的翻译",Theme.T_CALLOUT);
        ansLabel.setTypeface(Theme.MEDIUM);
        ansLabel.setTextColor(Theme.INK_2);
        ansLabel.setPadding(ui.dp(Theme.SPACE_4),0,0,0);
        ui.body.addView(ansLabel);
        ui.gap(ui.body,Theme.SPACE_6);
        answer=ui.input("",exercise.optString("userAnswer"));
        answer.setMinLines(4);
        answer.setMaxLines(6);
        answer.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        answer.setGravity(Gravity.TOP|Gravity.START);
        ui.body.addView(answer,WordUi.lp());
        answerErr=WordUi.fieldErrorView(this);
        ui.body.addView(answerErr,WordUi.lp());
        answer.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){
                if(answerErr!=null&&answerErr.getVisibility()==View.VISIBLE&&s.toString().trim().length()>0){
                    WordUi.setFieldError(answer,answerErr,null,false);
                }
            }
            public void afterTextChanged(Editable e){}
        });
        ui.gap(ui.body,Theme.SPACE_16);

        gradeSingleBtn=ui.primaryButton(gradingMode==0?"保存并查看参考答案":"保存并 AI 批改本题",v->{
            saveCurrent();
            if(gradingMode==0)showReference(exercise);
            else gradeSingle(exercise,englishText);
        });
        ui.body.addView(gradeSingleBtn,WordUi.lp());

        gradeAllBtn=null;
        if(gradingMode==1&&current.length()>1){
            gradeAllBtn=ui.tonalButton("一键 AI 批改全部已答题目",R.drawable.ic_sparkles,v->{
                saveCurrent();
                gradeAllAnswered(exercise,englishText);
            });
            ui.body.addView(gradeAllBtn,ui.lpMargin(Theme.SPACE_8,0));
        }

        // Dedicated feedback container so skeleton card swaps into final feedback card without jump.
        feedbackHost=ui.col();
        ui.body.addView(feedbackHost,ui.lpMargin(Theme.SPACE_12,0));
        renderFeedbackCard(exercise,englishText);

        if(gradingMode==0){
            ui.gap(ui.body,Theme.SPACE_12);
            note=ui.field("备注（可选）",exercise.optString("note"),2);
            LinearLayout ratings=ui.row();
            String[] labels={"正确","部分正确","错误"};
            for(int i=0;i<labels.length;i++){
                final String label=labels[i];
                boolean chosen=label.equals(exercise.optString("selfRating"));
                Button b=chosen?ui.primaryButton(label,v->rateSelf(exercise,label)):ui.secondaryButton(label,v->rateSelf(exercise,label));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ui.dp(46),1);
                if(i>0)lp.leftMargin=ui.dp(6);
                ratings.addView(b,lp);
            }
            ui.body.addView(ratings,WordUi.lp());
        }

        LinearLayout nav=ui.row();
        nav.addView(ui.ghostButton("上一题",v->{saveCurrent();if(position>0){position--;showExercise();}else ui.toast("已经是第一题");}),new LinearLayout.LayoutParams(0,ui.dp(48),1));
        LinearLayout.LayoutParams nextLp=new LinearLayout.LayoutParams(0,ui.dp(48),1);
        nextLp.leftMargin=ui.dp(8);
        nav.addView(ui.ghostButton(position+1<current.length()?"下一题":"完成并返回",v->{saveCurrent();if(position+1<current.length()){position++;showExercise();}else showSetup();}),nextLp);
        ui.body.addView(nav,ui.lpMargin(Theme.SPACE_16,0));

        LinearLayout tools=ui.row();
        tools.setGravity(Gravity.CENTER);
        tools.addView(ui.textButton("加入目标词到错题本",v->addWrong(exercise)));
        tools.addView(ui.textButton("以此题再练一次",v->{
            try{
                saveCurrent();
                JSONObject copy=TranslationStore.copyForRetry(exercise);
                TranslationStore.add(this,copy);
                current=new JSONArray().put(copy);position=0;showExercise();
            }catch(Exception e){ui.error(e.getMessage());}
        }));
        ui.body.addView(tools,ui.lpMargin(Theme.SPACE_8,0));
    }

    private void rateSelf(JSONObject exercise,String label){
        saveCurrent();
        try{
            exercise.put("selfRating",label);
            TranslationStore.update(this,exercise);
            ui.toast("已记录："+label);
            showExercise();
        }catch(Exception e){ui.error(e.getMessage());}
    }

    private void showReference(JSONObject exercise){
        try{exercise.put("referenceViewed",true);TranslationStore.update(this,exercise);}catch(Exception e){ui.error(e.getMessage());}
        showExercise();
    }

    private String referenceText(JSONObject exercise){
        return "参考答案："+exercise.optString("reference")+(exercise.optString("explanation").isEmpty()?"":"\n"+exercise.optString("explanation"));
    }

    private void renderFeedbackCard(JSONObject exercise,String englishText){
        if(feedbackHost==null)return;
        feedbackHost.removeAllViews();
        boolean showRef=!exercise.optString("aiFeedback").isEmpty()||exercise.optBoolean("referenceViewed")||!exercise.optString("selfRating").isEmpty();
        if(!showRef){feedbackHost.setVisibility(View.GONE);return;}
        LinearLayout refCard=ui.card();
        LinearLayout refHead=ui.row();
        refHead.addView(ui.type(!exercise.optString("aiFeedback").isEmpty()?"AI 批改反馈":"参考译文",Theme.T_OVERLINE),WordUi.weight());
        ImageButton refSpeak=ui.iconButton(R.drawable.ic_volume_2,"朗读参考英文",v->speech.speak(englishText,"translation_answer"));
        refHead.addView(refSpeak,new LinearLayout.LayoutParams(ui.dp(40),ui.dp(40)));
        refCard.addView(refHead,WordUi.lp());
        String content=!exercise.optString("aiFeedback").isEmpty()
            ?exercise.optString("aiFeedback")+"\n\n"+referenceText(exercise)
            :referenceText(exercise);
        TextView refBody=ui.type(content,Theme.T_BODY);
        refBody.setTextIsSelectable(true);
        refCard.addView(refBody,ui.lpMargin(Theme.SPACE_6,0));
        feedbackHost.addView(refCard,WordUi.lp());
        feedbackHost.setVisibility(View.VISIBLE);
    }

    private void restoreGradeButtons(){
        WordUi.setLoading(gradeSingleBtn,false);
        WordUi.setLoading(gradeAllBtn,false);
        if(gradeSingleBtn!=null)WordUi.enable(gradeSingleBtn,true);
        if(gradeAllBtn!=null)WordUi.enable(gradeAllBtn,true);
    }

    private void cancelGrading(JSONObject exercise,String englishText){
        if(!grading)return;
        boolean wasShown=skeletonDelay.shown();
        resetPendingAi();
        restoreGradeButtons();
        if(wasShown&&feedbackHost!=null){
            Motion.layout(ui.body);
            renderFeedbackCard(exercise,englishText);
        }
        ui.toast("已取消批改，你的答案已保留");
    }

    private void gradeSingle(JSONObject exercise,String englishText){
        String value=answer.getText().toString().trim();
        if(value.isEmpty()){
            Motion.layout(ui.body);
            WordUi.setFieldError(answer,answerErr,"请先写下你的翻译",true);
            answer.requestFocus();
            return;
        }
        if(grading)return;
        if(!AiSettings.ready(this)){ui.error(AiSettings.notReadyMessage(this));return;}
        grading=true;
        final int gen=++aiGen;
        WordUi.setLoading(gradeSingleBtn,true,"批改中…");
        if(gradeAllBtn!=null)WordUi.enable(gradeAllBtn,false);
        skeletonDelay.schedule(()->{
            if(gen!=aiGen||!grading||!active||isFinishing()||feedbackHost==null)return;
            Motion.layout(ui.body);
            feedbackHost.removeAllViews();
            WordUi.SkeletonView sk=ui.skeletonGradeCard("AI 正在批改本题…",()->cancelGrading(exercise,englishText));
            feedbackHost.addView(sk.root,WordUi.lp());
            feedbackHost.setVisibility(View.VISIBLE);
            Motion.enter(sk.root);
        });
        pending=AiClient.chatJson(this,AiPrompts.systemTranslationGrade(),AiPrompts.userTranslationGrade(exercise.optString("direction"),exercise.optString("prompt"),exercise.optString("reference"),value),new AiClient.Callback(){
            @Override public void onResult(JSONObject json){
                if(gen!=aiGen||!active||isFinishing())return;
                skeletonDelay.cancel();
                grading=false;
                pending=null;
                restoreGradeButtons();
                try{
                    String text=formatGrade(json);
                    exercise.put("aiFeedback",text);
                    TranslationStore.update(TranslationActivity.this,exercise);
                    if(current.optJSONObject(position)==exercise)showExercise();
                }catch(Exception e){ui.error(e.getMessage());}
            }
            @Override public void onError(String message){
                if(gen!=aiGen||!active||isFinishing())return;
                boolean wasShown=skeletonDelay.shown();
                skeletonDelay.cancel();
                grading=false;
                pending=null;
                restoreGradeButtons();
                if(wasShown&&feedbackHost!=null){
                    Motion.layout(ui.body);
                    renderFeedbackCard(exercise,englishText);
                }
                ui.error(message+"；你的答案已保留，可重试");
            }
        });
    }

    /** Sequential on-demand batch grading of all answered but ungraded questions (PRD AI-02). */
    private void gradeAllAnswered(JSONObject exercise,String englishText){
        if(grading)return;
        if(!AiSettings.ready(this)){ui.error(AiSettings.notReadyMessage(this));return;}
        java.util.ArrayList<JSONObject> todo=new java.util.ArrayList<>();
        for(int i=0;i<current.length();i++){
            JSONObject ex=current.optJSONObject(i);
            if(ex!=null&&!ex.optString("userAnswer").trim().isEmpty()&&ex.optString("aiFeedback").trim().isEmpty())todo.add(ex);
        }
        if(todo.isEmpty()){ui.toast("没有待批改的已答题目");return;}
        grading=true;
        final int gen=++aiGen;
        final String[] liveStage={"正在逐题 AI 批改（第 1 / "+todo.size()+" 题）…"};
        WordUi.setLoading(gradeAllBtn,true,"批改中 (1/"+todo.size()+")…");
        if(gradeSingleBtn!=null)WordUi.enable(gradeSingleBtn,false);
        skeletonDelay.schedule(()->{
            if(gen!=aiGen||!grading||!active||isFinishing()||feedbackHost==null)return;
            Motion.layout(ui.body);
            feedbackHost.removeAllViews();
            WordUi.SkeletonView sk=ui.skeletonGradeCard(liveStage[0],()->cancelGrading(exercise,englishText));
            batchStage=sk.stage;
            feedbackHost.addView(sk.root,WordUi.lp());
            feedbackHost.setVisibility(View.VISIBLE);
            Motion.enter(sk.root);
        });
        gradeNextInBatch(gen,todo,0,0,liveStage,exercise,englishText);
    }

    private void gradeNextInBatch(int gen,java.util.List<JSONObject> todo,int idx,int doneCount,String[] liveStage,JSONObject currentExercise,String englishText){
        if(gen!=aiGen||!active||isFinishing()){grading=false;return;}
        if(idx>=todo.size()){
            skeletonDelay.cancel();
            grading=false;
            pending=null;
            batchStage=null;
            restoreGradeButtons();
            ui.toast("批量批改完成（"+doneCount+"/"+todo.size()+" 题）");
            showExercise();
            return;
        }
        String stageText="正在逐题 AI 批改（第 "+(idx+1)+" / "+todo.size()+" 题）…";
        liveStage[0]=stageText;
        if(gradeAllBtn!=null)WordUi.setLoading(gradeAllBtn,true,"批改中 ("+(idx+1)+"/"+todo.size()+")…");
        if(batchStage!=null)batchStage.setText(stageText);
        JSONObject ex=todo.get(idx);
        pending=AiClient.chatJson(this,AiPrompts.systemTranslationGrade(),AiPrompts.userTranslationGrade(ex.optString("direction"),ex.optString("prompt"),ex.optString("reference"),ex.optString("userAnswer").trim()),new AiClient.Callback(){
            @Override public void onResult(JSONObject json){
                if(gen!=aiGen||!active||isFinishing()){grading=false;return;}
                try{
                    ex.put("aiFeedback",formatGrade(json));
                    TranslationStore.update(TranslationActivity.this,ex);
                    gradeNextInBatch(gen,todo,idx+1,doneCount+1,liveStage,currentExercise,englishText);
                }catch(Exception e){
                    skeletonDelay.cancel();
                    grading=false;
                    pending=null;
                    batchStage=null;
                    restoreGradeButtons();
                    ui.error(e.getMessage());
                    showExercise();
                }
            }
            @Override public void onError(String message){
                if(gen!=aiGen||!active||isFinishing())return;
                boolean wasShown=skeletonDelay.shown();
                skeletonDelay.cancel();
                grading=false;
                pending=null;
                batchStage=null;
                restoreGradeButtons();
                if(doneCount>0){
                    ui.error("第 "+(idx+1)+" 题批改失败："+message+"；已完成 "+doneCount+" 题，其余答案已保留");
                    showExercise();
                }else{
                    if(wasShown&&feedbackHost!=null){
                        Motion.layout(ui.body);
                        renderFeedbackCard(currentExercise,englishText);
                    }
                    ui.error("第 "+(idx+1)+" 题批改失败："+message+"；其余答案已保留");
                }
            }
        });
    }

    private static String formatGrade(JSONObject json){
        String verdict=json.optString("verdict");
        String verdictLabel="correct".equals(verdict)?"正确":"partial".equals(verdict)?"部分正确":"需改进";
        return "判定："+verdictLabel+"\n"+json.optString("feedback")+(json.optString("improved").isEmpty()?"":"\n改进译文："+json.optString("improved"));
    }

    private void addWrong(JSONObject exercise){
        try{
            JSONArray targets=exercise.optJSONArray("targets");int added=0;
            for(int i=0;i<words.length();i++){
                JSONObject word=words.optJSONObject(i);if(word==null)continue;
                boolean match=targets==null||targets.length()==0?words.length()==1:false;
                for(int j=0;targets!=null&&j<targets.length();j++)if(word.optString("english").equalsIgnoreCase(targets.optString(j)))match=true;
                if(match&&WrongBook.manualAdd(this,word.optLong("_taskId"),word.optInt("_wordIndex"),Words.stableId(word)))added++;
            }
            ui.toast(added==0?"未找到可加入的目标词":"已加入 "+added+" 个目标词；不影响拼写连续正确次数");
        }catch(Exception e){ui.error(e.getMessage());}
    }

    private void saveCurrent(){
        if(answer==null||current==null||current.length()==0||position>=current.length())return;
        JSONObject exercise=current.optJSONObject(position);
        try{
            exercise.put("userAnswer",answer.getText().toString());
            if(note!=null)exercise.put("note",note.getText().toString());
            TranslationStore.update(this,exercise);
        }catch(Exception e){ui.error("答案暂未保存："+e.getMessage());}
    }

    @Override public void onBackPressed(){
        saveCurrent();
        if(ui.body!=null&&current.length()>0){current=new JSONArray();showSetup();}
        else super.onBackPressed();
    }
    @Override protected void onPause(){saveCurrent();speech.stop();super.onPause();}
    @Override protected void onDestroy(){active=false;resetPendingAi();speech.shutdown();super.onDestroy();}
}
