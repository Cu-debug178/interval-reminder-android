package com.example.reviewreminder;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 混合训练 — Multi-plan word selection with scope filtering, shuffle option, and Paper & Ink UI.
 */
public final class PracticeSetupActivity extends ScreenActivity {
    /** Training forms offered here; the page keeps exactly one primary action, so the form is a choice, not four buttons. */
    private static final String[] MODES={"review","spelling","wrong","translation"};
    private static final String[] MODE_LABELS={"卡片复习","全量拼写","错词强化","AI 翻译训练"};
    private static final int[] MODE_ICONS={R.drawable.ic_book_open,R.drawable.ic_spell_check,R.drawable.ic_target,R.drawable.ic_sparkles};
    private static final String[] MODE_HINTS={
        "看词卡回忆释义，记得 / 忘记分别计入熟练度与错题本",
        "看释义拼出单词，提示、揭晓与跳过不计为独立答对",
        "只练错题本里尚未连续答对两次的单词",
        "在语境里练习中英文转换，需要开启 AI"
    };

    private WordUi ui;
    private int scopeIndex;
    private int modeIndex;
    private Switch random;
    private TextView count;
    private Button startButton;
    private final LinkedHashMap<Long,CheckBox> checks=new LinkedHashMap<>();
    private boolean translationOnly;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ui=new WordUi(this);
        translationOnly=getIntent().getBooleanExtra("translationOnly",false);
        if(translationOnly)modeIndex=3;
        if(state!=null){
            scopeIndex=state.getInt("scopeIndex",0);
            if(!translationOnly)modeIndex=Math.max(0,Math.min(MODES.length-1,state.getInt("modeIndex",0)));
        }
        show();
    }

    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        out.putInt("scopeIndex",scopeIndex);
        out.putInt("modeIndex",modeIndex);
    }

    private void show(){
        ui.start(translationOnly?"AI 翻译训练":"混合训练");
        ui.body.addView(ui.type(translationOnly
            ?"选择一个或多个词组，再按难度生成翻译练习。合并后按稳定 ID 去重，不修改原计划。"
            :"多选两组及以上即可混合训练。按稳定 ID 去重，不修改原计划与提醒节奏。",Theme.T_CALLOUT),WordUi.lp());

        JSONArray tasks=Store.tasks(this);
        checks.clear();
        List<JSONObject> valid=new ArrayList<>();
        for(int i=0;i<tasks.length();i++){
            JSONObject task=tasks.optJSONObject(i);
            if(task!=null&&task.optJSONArray("words")!=null&&task.optJSONArray("words").length()>0)valid.add(task);
        }
        if(valid.isEmpty()){
            ui.gap(ui.body,Theme.SPACE_20);
            ui.body.addView(ui.empty(R.drawable.ic_book_open,"还没有词组","请先录词并创建学习计划，再开启混合训练。","去录词",
                v->Motion.open(this,new Intent(this,ImportActivity.class))),WordUi.lp());
            return;
        }

        LinearLayout head=ui.section(ui.body,"选择词组",valid.size()+" 组");
        Button allBtn=ui.textButton("全选",v->{for(CheckBox c:checks.values())c.setChecked(true);updateCount();});
        Button noneBtn=ui.textButton("清空",v->{for(CheckBox c:checks.values())c.setChecked(false);updateCount();});
        noneBtn.setTextColor(Theme.INK_2);
        head.addView(allBtn);
        head.addView(noneBtn);

        LinearLayout group=ui.group();
        for(JSONObject task:valid){
            ui.divide(group,Theme.ROW_PAD);
            String label=String.format(Locale.CHINA,"%s · %d 词",task.optString("title"),task.optJSONArray("words").length());
            CheckBox check=ui.check(label,false);
            Theme.tnum(check);
            check.setPadding(ui.dp(Theme.ROW_PAD),ui.dp(Theme.SPACE_8),ui.dp(Theme.ROW_PAD),ui.dp(Theme.SPACE_8));
            // setOnCheckedChangeListener replaces ui.check's own tick listener, so the haptic tick
            // has to be repeated here or selecting a word group would go silent.
            check.setOnCheckedChangeListener((b,checked)->{Feedback.tick(b);updateCount();});
            checks.put(task.optLong("id"),check);
            group.addView(check,WordUi.lp());
        }
        ui.body.addView(group,WordUi.lp());

        ui.section(ui.body,"筛选范围",null);
        Segmented scope=ui.segmented(new String[]{"全部单词","仅错词","仅未掌握"},scopeIndex,idx->{
            scopeIndex=idx;
            updateCount();
        });
        ui.body.addView(scope,WordUi.lp());
        ui.note(ui.body,"仅错词与仅未掌握按错题本判断；「错词强化」固定只练尚未连续答对两次的错词，不受这里影响。");

        ui.gap(ui.body,Theme.SPACE_12);
        LinearLayout opts=ui.group();
        random=ui.switchRow(opts,"随机打乱顺序","只改变出题顺序，不影响必练范围与完成条件",false);
        ui.body.addView(opts,WordUi.lp());

        if(!translationOnly){
            ui.section(ui.body,"训练形式",null);
            LinearLayout modes=ui.group();
            for(int i=0;i<MODES.length;i++){
                final int index=i;
                LinearLayout row=ui.item(modes,MODE_ICONS[i],MODE_LABELS[i],MODE_HINTS[i],null,false,v->{
                    modeIndex=index;
                    updateCount();
                });
                row.setMinimumHeight(dp(64));
                row.setContentDescription(modeDescription(i, i == modeIndex));
                // Trailing check is the non-colour half of the selected state; it is created once per
                // row and only toggled, so choosing a form never rebuilds the list.
                ImageView mark=ui.icon(R.drawable.ic_check,Theme.ACCENT_TEXT);
                mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams markLp=new LinearLayout.LayoutParams(dp(Theme.ICON_SMALL),dp(Theme.ICON_SMALL));
                markLp.leftMargin=dp(Theme.SPACE_12);
                row.addView(mark,markLp);
                modeMarks[i]=mark;
                modeRows[i]=row;
            }
            ui.body.addView(modes,WordUi.lp());
        }

        count=Theme.tnum(ui.type("已合并 0 个单词",Theme.T_LABEL));
        count.setTextColor(Theme.ACCENT_TEXT);
        count.setPadding(ui.dp(Theme.SPACE_4),ui.dp(Theme.SPACE_16),0,ui.dp(Theme.SPACE_8));
        ui.body.addView(count,WordUi.lp());

        startButton=ui.primaryButton("",v->launch(MODES[modeIndex]));
        ui.pin(startButton);
        updateCount();
    }

    private final LinearLayout[] modeRows=new LinearLayout[MODES.length];
    private final ImageView[] modeMarks=new ImageView[MODES.length];

    private int dp(float n){return Theme.dp(this,n);}

    /**
     * One announcement per row: a row carrying a contentDescription is a single accessibility node,
     * so screen readers stop at it and never reach the visible hint below the title. Name, rule and
     * selected state therefore all go into the description.
     */
    private String modeDescription(int index,boolean on){
        return MODE_LABELS[index]+"，"+MODE_HINTS[index]+(on?"，已选中":"");
    }

    /**
     * Keeps the pinned action and the count in step with the current selection: the label names the
     * chosen form and its word count, so there is one obvious thing to do and no second guess about
     * which mode it will start. Selected form is marked by accent text plus a check, not colour alone.
     */
    private void updateCount(){
        if(count==null)return;
        String mode=MODES[modeIndex];
        int words=0;
        try{words=build(mode).length();}
        catch(Exception e){
            count.setText("无法计算选词数量");
            WordUi.enable(startButton,false);
            return;
        }
        count.setText(String.format(Locale.CHINA,"%s · 已合并 %d 个去重单词",MODE_LABELS[modeIndex],words));
        startButton.setText(String.format(Locale.CHINA,words==0?"没有可练的单词":"开始%s（%d 词）",MODE_LABELS[modeIndex],words));
        WordUi.enable(startButton,words>0);
        for(int i=0;i<modeRows.length;i++){
            LinearLayout row=modeRows[i];
            if(row==null)continue;
            boolean on=i==modeIndex;
            row.setSelected(on);
            row.setContentDescription(modeDescription(i,on));
            if(modeMarks[i]!=null)modeMarks[i].setVisibility(on?View.VISIBLE:View.INVISIBLE);
            // ui.item lays the row out as [icon][copy][check]; find the copy by type instead of
            // position so a future trailing view cannot shift the title out of reach.
            for(int c=0;c<row.getChildCount();c++){
                View child=row.getChildAt(c);
                if(!(child instanceof LinearLayout)||((LinearLayout)child).getChildCount()==0)continue;
                View title=((LinearLayout)child).getChildAt(0);
                if(title instanceof TextView){
                    ((TextView)title).setTextColor(on?Theme.ACCENT_TEXT:Theme.INK);
                    ((TextView)title).setTypeface(on?Theme.MEDIUM:Theme.REGULAR);
                }
                break;
            }
        }
    }

    private JSONArray build(String mode)throws Exception{
        List<JSONObject> list=new ArrayList<>();
        LinkedHashMap<String,Boolean> seen=new LinkedHashMap<>();
        JSONArray tasks=Store.tasks(this);
        for(int i=0;i<tasks.length();i++){
            JSONObject task=tasks.optJSONObject(i);if(task==null)continue;
            CheckBox check=checks.get(task.optLong("id"));if(check==null||!check.isChecked())continue;
            JSONArray words=task.optJSONArray("words");if(words==null)continue;
            for(int j=0;j<words.length();j++){
                JSONObject word=words.optJSONObject(j);if(word==null)continue;
                JSONObject state=WrongBook.stateForWord(this,word);
                boolean inBook=WrongBook.inBook(state);
                if("wrong".equals(mode)&&(!inBook||state.optInt("streak",0)>=2))continue;
                else if(!"wrong".equals(mode)&&scopeIndex==1&&!inBook)continue;
                else if(!"wrong".equals(mode)&&scopeIndex==2&&(!inBook||state.optInt("streak",0)>=2))continue;
                String id=Words.stableId(word);
                if(seen.containsKey(id))continue;
                seen.put(id,true);
                JSONObject copy=new JSONObject(word.toString());
                copy.put("_taskId",task.optLong("id")).put("_wordIndex",j).put("wordId",id);
                list.add(copy);
            }
        }
        if(random!=null&&random.isChecked())Collections.shuffle(list);
        JSONArray out=new JSONArray();
        for(JSONObject word:list)out.put(word);
        return out;
    }

    private void launch(String mode){
        try{
            JSONArray words=build(mode);
            if(words.length()==0){ui.toast("当前选择与筛选没有可练单词");return;}
            String selection=TrainingStore.createSelection(this,words);
            Intent intent;
            if("review".equals(mode))intent=new Intent(this,ReviewActivity.class);
            else if("translation".equals(mode))intent=new Intent(this,TranslationActivity.class);
            else intent=new Intent(this,SpellingActivity.class).putExtra("wrongMode","wrong".equals(mode)).putExtra("sessionId",UUID.randomUUID().toString()).putExtra("attemptId",UUID.randomUUID().toString());
            intent.putExtra("selectionId",selection).putExtra("practice",true);
            Motion.open(this,intent);
        }catch(Exception e){ui.error(e.getMessage());}
    }
}
