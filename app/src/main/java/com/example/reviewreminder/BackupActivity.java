package com.example.reviewreminder;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local JSON backup UI; no keys are exported and restore is validated before commit. */
public final class BackupActivity extends ScreenActivity {
    private static final int CREATE=30,OPEN=31;
    /**
     * Shared single-thread executor: leaving the page must NOT interrupt an in-flight JSON write
     * or SQLite restore, and consecutive requests stay strictly serialized.
     */
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private WordUi ui;
    private CheckBox images,audio;
    private Button export,restore,loadingBtn;
    private TextView status;
    private BackupManager.Backup loaded;
    private boolean busy;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ui=new WordUi(this);
        ui.start("数据备份与恢复");
        TextView intro=ui.type("导出版本化 JSON 备份，可在另一台设备或重装后恢复。备份不会包含任何 API Key。词汇关系会一并导出；参考音频默认不导出，旧的附带图片可单独选择。",Theme.T_CALLOUT);
        ui.body.addView(intro,WordUi.lp());
        ui.gap(ui.body,Theme.SPACE_16);

        LinearLayout card=ui.card();
        card.addView(ui.type("包含内容",Theme.T_HEADLINE));
        ui.gap(card,Theme.SPACE_4);
        TextView scope=ui.type("计划与单词、复习进度、拼写历史、错题本、词汇关系、训练选词、AI 翻译记录、全局主题与卡片外观、音色配置。",Theme.T_CAPTION);
        scope.setTextColor(Theme.INK_2);
        card.addView(scope);
        ui.gap(card,Theme.SPACE_12);
        images=ui.check("包含单词卡旧图片与卡片外观图片",true);
        card.addView(images,WordUi.lp());
        audio=ui.check("包含参考音频（可能包含你的声音，体积较大）",false);
        card.addView(audio,WordUi.lp());
        ui.body.addView(card,WordUi.lp());
        ui.gap(ui.body,Theme.SPACE_20);

        export=ui.primaryButton("导出备份文件",v->chooseExport());
        ui.body.addView(export,WordUi.lp());
        ui.gap(ui.body,Theme.SPACE_12);
        restore=ui.secondaryButton("从文件恢复",v->chooseImport());
        ui.body.addView(restore,WordUi.lp());
        ui.gap(ui.body,Theme.SPACE_16);

        status=Theme.tnum(ui.type("尚未选择备份文件。",Theme.T_CALLOUT));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.body.addView(status,WordUi.lp());
        ui.note(ui.body,"恢复会先完整读取并校验文件，再一次性写入；失败时不会先清空现有数据。替换模式仍需二次确认。");
    }

    private void chooseExport(){
        if(busy)return;
        String stamp=new SimpleDateFormat("yyyyMMdd-HHmm",Locale.CHINA).format(new Date());
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"interval-reminder-backup-"+stamp+".json");
        try{startActivityForResult(intent,CREATE);}catch(Exception e){ui.error("没有可用的文件保存器");}
    }

    private void chooseImport(){
        if(busy)return;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try{startActivityForResult(intent,OPEN);}catch(Exception e){ui.error("没有可用的文件选择器");}
    }

    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(request==CREATE)write(uri);
        else if(request==OPEN)read(uri);
    }

    private void write(Uri uri){
        final boolean includeAudio=audio.isChecked(),includeImages=images.isChecked();
        final Context app=getApplicationContext();
        setBusy(true,export,"正在导出…","正在生成备份…",false);
        WORKER.execute(()->{
            try{
                JSONObject json=BackupManager.exportData(app,includeAudio,includeImages);
                String text=json.toString(2);
                try(OutputStream out=app.getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IllegalStateException("无法写入目标文件");
                    out.write(text.getBytes("UTF-8"));
                    out.flush();
                }
                final String detail="备份已导出："+summary(json)+"\n未包含 API Key"+(includeAudio?"，包含参考音频":"，未包含参考音频")+(includeImages?"，包含图片":"，未包含图片");
                final String brief="备份已导出（"+shortCount(json)+"）";
                // Always deliver outcome via Notice: falls back to system Toast if the user left the screen.
                MAIN.post(()->{
                    if(!isFinishing()&&!isDestroyed())setBusy(false,null,null,detail,false);
                    Notice.show(BackupActivity.this,brief);
                });
            }catch(Exception e){
                final String err=message(e);
                MAIN.post(()->{
                    if(!isFinishing()&&!isDestroyed())setBusy(false,null,null,"导出失败："+err,true);
                    Notice.error(BackupActivity.this,"备份导出失败："+err);
                });
            }
        });
    }

    private void read(Uri uri){
        final Context app=getApplicationContext();
        setBusy(true,restore,"正在校验…","正在读取并校验备份…",false);
        WORKER.execute(()->{
            try{
                String json=BackupManager.readJson(open(app,uri));
                BackupManager.Backup backup=BackupManager.inspect(json);
                MAIN.post(()->{
                    if(isFinishing()||isDestroyed()){
                        Notice.show(BackupActivity.this,"备份已校验，请重新打开备份页选择合并或替换");
                        return;
                    }
                    loaded=backup;
                    setBusy(false,null,null,"已校验，可恢复："+summary(backup)+"\n请选择合并或替换。",false);
                    askMode(backup);
                });
            }catch(Exception e){
                final String err=message(e);
                MAIN.post(()->{
                    if(!isFinishing()&&!isDestroyed())setBusy(false,null,null,"无法恢复："+err,true);
                    Notice.error(BackupActivity.this,"备份文件无法恢复："+err);
                });
            }
        });
    }

    private InputStream open(Context app,Uri uri)throws Exception{
        InputStream in=app.getContentResolver().openInputStream(uri);
        if(in==null)throw new IllegalStateException("无法读取备份文件");
        return in;
    }

    private void askMode(BackupManager.Backup backup){
        new Sheet(this).title("恢复这份备份？").message(summary(backup)+"\n\n合并会保留现有数据并按稳定 ID 合并历史。替换会用备份覆盖当前计划、复习进度、错题本、翻译记录和音色配置。")
            .item(R.drawable.ic_layers,"合并到现有数据",()->apply(backup,false))
            .dangerItem(R.drawable.ic_rotate_cw,"替换全部数据",()->confirmReplace(backup))
            .secondary("取消",null).show();
    }

    private void confirmReplace(BackupManager.Backup backup){
        Sheet.confirm(this,"确认替换全部数据？","当前设备上的计划、复习进度、错词历史、拼写进度、翻译题和音色配置将被备份内容替换。API Key、语音服务地址和提醒时段不会改动。此操作不能撤销。","取消","确认替换",true,()->apply(backup,true));
    }

    private void apply(BackupManager.Backup backup,boolean replace){
        if(busy)return;
        final Context app=getApplicationContext();
        setBusy(true,restore,replace?"正在替换…":"正在合并…",replace?"正在替换数据…":"正在合并数据…",false);
        WORKER.execute(()->{
            try{
                BackupManager.Result result=BackupManager.apply(app,backup,replace);
                final boolean hasWarn=result.warning!=null&&!result.warning.isEmpty();
                final String detail=result.summary()+" "+result.tasksAdded+" 个新计划，"+result.wordsAdded+" 个新单词，"+result.wrongStates+" 条错词记录，"+result.relations+" 条词汇关系，"+result.exercises+" 道翻译练习，"+result.profiles+" 个音色，"+result.images+" 张图片。\n已重新安排未完成计划的提醒。"+(hasWarn?"\n"+result.warning:"");
                MAIN.post(()->{
                    if(!isFinishing()&&!isDestroyed()){
                        loaded=null;
                        setBusy(false,null,null,detail,hasWarn);
                    }
                    if(hasWarn)Notice.error(BackupActivity.this,"备份已恢复，但有部分内容需要检查");
                    else Notice.show(BackupActivity.this,"备份恢复完成");
                });
            }catch(Exception e){
                final String err=message(e);
                MAIN.post(()->{
                    if(!isFinishing()&&!isDestroyed())setBusy(false,null,null,"恢复失败，原有数据未被清空："+err,true);
                    Notice.error(BackupActivity.this,"恢复失败，原有数据未改动："+err);
                });
            }
        });
    }

    private void setBusy(boolean value,Button active,String buttonLabel,String message,boolean isError){
        busy=value;
        if(value){
            loadingBtn=active;
            if(active!=null)WordUi.setLoading(active,true,buttonLabel);
            if(export!=null&&export!=active)WordUi.enable(export,false);
            if(restore!=null&&restore!=active)WordUi.enable(restore,false);
        }else{
            if(loadingBtn!=null){WordUi.setLoading(loadingBtn,false);loadingBtn=null;}
            if(export!=null)WordUi.enable(export,true);
            if(restore!=null)WordUi.enable(restore,true);
        }
        if(images!=null)WordUi.enable(images,!value);
        if(audio!=null)WordUi.enable(audio,!value);
        if(status!=null&&message!=null){
            status.setText(message);
            status.setTextColor(isError?Theme.DANGER:(value?Theme.INK:Theme.INK_2));
        }
    }

    private String shortCount(JSONObject json){
        JSONArray array=json.optJSONArray("tasks");
        int tasks=array==null?0:array.length();
        return tasks+" 个计划、"+countWords(array)+" 个单词";
    }

    private String summary(JSONObject json){
        JSONArray array=json.optJSONArray("tasks");
        int tasks=array==null?0:array.length();
        return tasks+" 个计划、"+countWords(array)+" 个单词、"+json.optJSONArray("translationExercises").length()+" 道翻译练习、"+json.optJSONObject("wrongStates").length()+" 条错词状态。";
    }

    private String summary(BackupManager.Backup backup){
        return backup.tasks.length()+" 个计划、"+countWords(backup.tasks)+" 个单词、"+backup.translationExercises.length()+" 道翻译练习、"+backup.wrongStates.length()+" 条错词状态。";
    }

    private int countWords(JSONArray tasks){
        int words=0;
        for(int i=0;tasks!=null&&i<tasks.length();i++){
            JSONObject task=tasks.optJSONObject(i);
            if(task!=null&&task.optJSONArray("words")!=null)words+=task.optJSONArray("words").length();
        }
        return words;
    }

    private String message(Exception e){
        String value=e.getMessage();
        return value==null||value.trim().isEmpty()?e.getClass().getSimpleName():value;
    }
}
