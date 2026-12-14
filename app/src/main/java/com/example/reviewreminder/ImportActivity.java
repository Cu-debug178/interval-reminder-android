package com.example.reviewreminder;

import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * 录词 — bring new words in: photos (camera / gallery, recognised in the cloud), a pasted word
 * list (AI organise or local parse) or manual entry. Every path ends in a draft that the user
 * proofreads in {@link WordEditorActivity} before it becomes a review task.
 *
 * Screen states:
 *   landing  — lead copy, optional "continue draft" banner, photo tiles, paste field
 *   +photos  — the same page with a thumbnail strip and a pinned "开始云端识别" primary
 *   working  — calm centred progress while photos are read / recognised or text is organised
 */
public final class ImportActivity extends ScreenActivity {
    private static final int REQUEST_GALLERY=10;
    private static final int REQUEST_CAMERA=11;
    private static final int THUMB_DP=84;

    private WordUi ui;
    private EditText source;
    private Future<?> pending;
    private boolean busy;
    /** Bumped on every new job or cancel so superseded worker / AI callbacks are ignored. */
    private int workGen;
    private final WordUi.DelayedShow skeletonDelay=new WordUi.DelayedShow();
    private String activeHeadline="",activeDetail="";
    private TextView waitingHeadline,waitingDetail;
    private File cameraPhoto;
    private final List<File> pendingPhotos=new ArrayList<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    /** Thumbnails decode off the main thread so a dozen large photos never stall the page. */
    private final ExecutorService thumbWorker=Executors.newSingleThreadExecutor();
    private final Map<String,Bitmap> thumbs=new HashMap<>();

    /** Pasted text survives re-renders (adding photos, failed AI calls) until it is imported. */
    private String sourceText="";

    // Live parts of the landing page, updated in place.
    private LinearLayout draftSlot;
    private LinearLayout photoStrip;
    private TextView photoCount;
    private Button recognizeButton;
    private Button organiseButton;
    private TextView lineCount;

    private boolean alive(){return !isFinishing()&&!isDestroyed();}

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ui=new WordUi(this);
        if(state!=null){
            String camera=state.getString("camera");
            if(camera!=null)cameraPhoto=new File(camera);
            ArrayList<String> paths=state.getStringArrayList("pendingPhotos");
            if(paths!=null)for(String path:paths)pendingPhotos.add(new File(path));
            String text=state.getString("sourceText");
            if(text!=null)sourceText=text;
        }
        home();
    }

    @Override public void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        if(cameraPhoto!=null)out.putString("camera",cameraPhoto.getAbsolutePath());
        ArrayList<String> paths=new ArrayList<>();
        for(File photo:pendingPhotos)paths.add(photo.getAbsolutePath());
        out.putStringArrayList("pendingPhotos",paths);
        keepSource();
        out.putString("sourceText",sourceText);
    }

    @Override protected void onRestart(){
        super.onRestart();
        // Coming back from the editor: the draft may have been committed or changed.
        if(!busy)renderDraft(true);
    }

    @Override protected void onDestroy(){
        workGen++;
        skeletonDelay.cancel();
        AiClient.cancel(pending);
        worker.shutdownNow();
        thumbWorker.shutdownNow();
        super.onDestroy();
    }

    // ── Landing ──────────────────────────────────────────────────────────────

    private void keepSource(){if(source!=null)sourceText=source.getText().toString();}

    private void home(){
        keepSource();
        skeletonDelay.cancel();
        busy=false;
        source=null;
        draftSlot=null;
        photoStrip=null;
        photoCount=null;
        recognizeButton=null;
        organiseButton=null;
        lineCount=null;
        waitingHeadline=null;
        waitingDetail=null;
        ui.start("录词");
        LinearLayout body=ui.body;
        boolean hasPhotos=!pendingPhotos.isEmpty();
        boolean aiReady=AiSettings.ready(this);

        // Lead: what this page does, in one calm sentence.
        TextView title=ui.type("收录新单词",Theme.T_TITLE);
        body.addView(title,ui.lpMargin(Theme.SPACE_8,0));
        TextView lead=ui.type("拍下课本词表或词汇关系思维导图，或粘贴词表/关系文本。AI 会自动提取单词卡、类别与词汇关系，校对确认后排进复习计划。",Theme.T_CALLOUT);
        body.addView(lead,ui.lpMargin(Theme.SPACE_8,0));

        // Pick up where you left off.
        draftSlot=ui.col();
        body.addView(draftSlot,ui.lpMargin(Theme.SPACE_20,0));
        renderDraft(false);

        // Selected photos waiting for recognition.
        if(hasPhotos)photoSection(body);

        // Photo entry tiles (recommended path, without introducing a second filled primary button).
        ui.section(body,hasPhotos?"继续添加":"拍照识词 · 自动识别词汇关系",hasPhotos?null:"推荐");
        body.addView(tile(R.drawable.ic_camera,"拍摄单词或关系图照片","支持词表页与教材思维导图，可连拍多张",!hasPhotos,v->camera()),ui.lp());
        ui.gap(body,Theme.SPACE_12);
        body.addView(tile(R.drawable.ic_images,"从相册选择（可多选）","一次最多 12 张",false,v->gallery()),ui.lp());
        if(aiReady){
            ui.note(body,"多图识词建议使用小米 MiMo 模型。");
        }else{
            ui.gap(body,Theme.SPACE_12);
            body.addView(ui.banner(R.drawable.ic_sparkles,"照片识词与 AI 整理需先在「我的 › AI」中开启 · 去设置",true,v->
                Motion.open(this,new Intent(this,MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("openSettingsCategory",4))),ui.lp());
        }

        // Paste a word list.
        pasteSection(body,hasPhotos);

        // Path 3: Direct manual entry (equal first-class visibility alongside photo & paste, offline-ready).
        ui.section(body,"手动录入","无需联网");
        body.addView(tile(R.drawable.ic_pen_line,"手动添加单词卡","逐张填写英文、释义、例句与相关词",false,v->openManualEditor()),ui.lp());

        if(hasPhotos){
            recognizeButton=ui.primaryButton(recognizeLabel(),v->cloudRecognizeAll());
            ui.pin(recognizeButton);
            Notice.setBottomOffset(this,84);
        }else{
            Notice.setBottomOffset(this,0);
        }
        Motion.stagger(body);
    }

    /** Draft banner: shown only while a draft with at least one English card exists. */
    private void renderDraft(boolean animate){
        if(draftSlot==null||!alive())return;
        boolean has=Words.hasDraft(this);
        if(animate)Motion.layout(draftSlot);
        draftSlot.removeAllViews();
        draftSlot.setVisibility(has?View.VISIBLE:View.GONE);
        LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)draftSlot.getLayoutParams();
        p.topMargin=has?ui.dp(Theme.SPACE_20):0;
        draftSlot.setLayoutParams(p);
        if(has)draftSlot.addView(draftBanner(),ui.lp());
    }

    private View draftBanner(){
        String name="";
        int count=0,relGroups=0,relLinks=0;
        try{
            JSONObject draft=Words.draft(this);
            name=draft.optString("title","").trim();
            JSONArray words=draft.optJSONArray("words");
            if(words!=null)for(int i=0;i<words.length();i++){
                JSONObject w=words.optJSONObject(i);
                if(w!=null&&!w.optString("english","").trim().isEmpty())count++;
            }
            JSONArray dg=draft.optJSONArray("draftGroups");
            JSONArray dl=draft.optJSONArray("draftLinks");
            relGroups=dg==null?0:dg.length();
            relLinks=dl==null?0:dl.length();
        }catch(Exception ignored){}
        String detail=(name.isEmpty()?"未命名词组":name)+(count>0?" · "+count+" 个词":"")+(relGroups>0||relLinks>0?" · 含关联图":"");

        LinearLayout row=ui.row();
        row.setMinimumHeight(ui.dp(76));
        row.setPadding(ui.dp(Theme.SPACE_16),ui.dp(Theme.SPACE_16),ui.dp(Theme.SPACE_12),ui.dp(Theme.SPACE_16));
        row.setBackground(Theme.shape(this,Theme.PRIMARY_SOFT,Theme.RADIUS_CARD));
        row.addView(halo(R.drawable.ic_list_checks,Color.WHITE,Theme.PRIMARY),iconParams());

        LinearLayout copy=ui.col();
        TextView label=ui.type("继续校对草稿",Theme.T_HEADLINE);
        label.setTextColor(Theme.ACCENT_TEXT);
        copy.addView(label);
        TextView sub=Theme.tnum(ui.type(detail,Theme.T_CALLOUT));
        sub.setMaxLines(2);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sp=ui.lp();
        sp.topMargin=ui.dp(2);
        copy.addView(sub,sp);
        row.addView(copy,WordUi.weight());

        ImageView chevron=ui.icon(R.drawable.ic_chevron_right,Theme.ACCENT_TEXT);
        row.addView(chevron,new LinearLayout.LayoutParams(ui.dp(Theme.ICON_SMALL),ui.dp(Theme.ICON_SMALL)));
        clickable(row,Theme.RIPPLE_ACCENT,v->edit(true));
        return row;
    }

    /** Large entry tile: icon in a soft pine circle, headline label, one caption line, optional "推荐" chip. */
    private View tile(int icon,String label,String caption,boolean recommended,View.OnClickListener click){
        LinearLayout row=ui.row();
        row.setMinimumHeight(ui.dp(80));
        row.setPadding(ui.dp(Theme.SPACE_16),ui.dp(Theme.SPACE_16),ui.dp(Theme.SPACE_16),ui.dp(Theme.SPACE_16));
        row.setBackground(Theme.shape(this,Theme.SURFACE,Theme.RADIUS_CARD));
        row.addView(halo(icon,Theme.PRIMARY_SOFT,Theme.ACCENT_TEXT),iconParams());

        LinearLayout copy=ui.col();
        LinearLayout head=ui.row();
        TextView t=ui.type(label,Theme.T_HEADLINE);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(t,WordUi.weight());
        if(recommended){
            TextView badge=ui.chip("推荐",Theme.PRIMARY_SOFT,Theme.ACCENT_TEXT);
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);
            bp.leftMargin=ui.dp(Theme.SPACE_8);
            head.addView(badge,bp);
        }
        copy.addView(head,WordUi.lp());
        TextView c=ui.type(caption,Theme.T_CAPTION);
        c.setTextColor(Theme.INK_2);
        LinearLayout.LayoutParams cp=ui.lp();
        cp.topMargin=ui.dp(3);
        copy.addView(c,cp);
        row.addView(copy,WordUi.weight());

        clickable(row,Theme.RIPPLE_LIGHT,click);
        return row;
    }

    private FrameLayout halo(int icon,int fill,int tint){
        FrameLayout halo=new FrameLayout(this);
        halo.setBackground(Theme.oval(fill));
        ImageView i=ui.icon(icon,tint);
        halo.addView(i,new FrameLayout.LayoutParams(ui.dp(Theme.ICON),ui.dp(Theme.ICON),Gravity.CENTER));
        return halo;
    }

    private LinearLayout.LayoutParams iconParams(){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ui.dp(44),ui.dp(44));
        p.rightMargin=ui.dp(Theme.SPACE_16);
        return p;
    }

    /** Hand-built clickable surface: ripple on its own shape plus the shared press squeeze. */
    private void clickable(View v,int ripple,View.OnClickListener click){
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(click);
        Theme.applyRipple(v,v.getBackground(),ripple);
        Motion.press(v,.985f);
    }

    // ── Pending photos ───────────────────────────────────────────────────────

    private void photoSection(LinearLayout body){
        LinearLayout head=ui.row();
        head.setPadding(ui.dp(Theme.SPACE_4),ui.dp(Theme.SPACE_16),0,ui.dp(Theme.SPACE_4));
        TextView label=ui.sectionLabel("已选照片");
        head.addView(label);
        photoCount=Theme.tnum(ui.type("",Theme.T_CAPTION));
        photoCount.setTextColor(Theme.INK_2);
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);
        cp.leftMargin=ui.dp(Theme.SPACE_8);
        head.addView(photoCount,cp);
        Button clear=ui.textButton("清空照片",v->{
            int n=pendingPhotos.size();
            pendingPhotos.clear();
            thumbs.clear();
            home();
            ui.toast("已清空 "+n+" 张照片");
        });
        clear.setTextColor(Theme.INK_2);
        Theme.applyRipple(clear,clear.getBackground(),Theme.RIPPLE_LIGHT);
        head.addView(clear);
        body.addView(head,ui.lp());

        HorizontalScrollView scroller=new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroller.setClipToPadding(false);
        photoStrip=ui.row();
        photoStrip.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        for(int i=0;i<pendingPhotos.size();i++)photoStrip.addView(thumb(pendingPhotos.get(i)),thumbParams(i));
        scroller.addView(photoStrip);
        body.addView(scroller,ui.lp());
        ui.note(body,"识别完成后会生成草稿，进入校对。");
        updatePhotoCount();
    }

    private LinearLayout.LayoutParams thumbParams(int index){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ui.dp(THUMB_DP),ui.dp(THUMB_DP));
        if(index>0)p.leftMargin=ui.dp(Theme.SPACE_8);
        return p;
    }

    private View thumb(File photo){
        FrameLayout frame=new FrameLayout(this);
        frame.setTag(photo);

        ImageView image=new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(Theme.shape(this,Theme.SUNK,Theme.RADIUS_FIELD));
        image.setClipToOutline(true);
        image.setContentDescription("单词照片");
        frame.addView(image,new FrameLayout.LayoutParams(-1,-1));
        loadThumb(photo,image);

        // Remove affordance: a small ink disc in the corner, with a comfortable touch area.
        FrameLayout remove=new FrameLayout(this);
        remove.setContentDescription("移除这张照片");
        View disc=new View(this);
        disc.setBackground(Theme.oval(Theme.BADGE_SCRIM));
        FrameLayout.LayoutParams discLp=new FrameLayout.LayoutParams(ui.dp(22),ui.dp(22),Gravity.TOP|Gravity.END);
        discLp.topMargin=ui.dp(6);
        discLp.rightMargin=ui.dp(6);
        remove.addView(disc,discLp);
        ImageView x=ui.icon(R.drawable.ic_x,Color.WHITE);
        FrameLayout.LayoutParams xLp=new FrameLayout.LayoutParams(ui.dp(12),ui.dp(12),Gravity.TOP|Gravity.END);
        xLp.topMargin=ui.dp(11);
        xLp.rightMargin=ui.dp(11);
        remove.addView(x,xLp);
        remove.setClickable(true);
        remove.setFocusable(true);
        Theme.applyBorderlessRipple(remove,Theme.RIPPLE_DARK);
        remove.setOnClickListener(v->removePhoto(photo,frame));
        Motion.press(remove,.9f);
        frame.addView(remove,new FrameLayout.LayoutParams(ui.dp(Theme.TOUCH),ui.dp(Theme.TOUCH),Gravity.TOP|Gravity.END));
        return frame;
    }

    private void removePhoto(File photo,View tile){
        if(busy)return;
        pendingPhotos.remove(photo);
        thumbs.remove(photo.getAbsolutePath());
        Feedback.tick(tile);
        if(pendingPhotos.isEmpty()||photoStrip==null){
            home();
            ui.toast("已移除照片");
            return;
        }
        Motion.layout(photoStrip);
        photoStrip.removeView(tile);
        for(int i=0;i<photoStrip.getChildCount();i++)photoStrip.getChildAt(i).setLayoutParams(thumbParams(i));
        updatePhotoCount();
    }

    private void updatePhotoCount(){
        if(photoCount!=null)photoCount.setText(pendingPhotos.size()+" 张");
        if(recognizeButton!=null)recognizeButton.setText(recognizeLabel());
    }

    private String recognizeLabel(){return "开始云端识别 · "+pendingPhotos.size()+" 张";}

    private void loadThumb(File photo,ImageView target){
        String key=photo.getAbsolutePath();
        Bitmap cached=thumbs.get(key);
        if(cached!=null){target.setImageBitmap(cached);return;}
        int size=ui.dp(THUMB_DP);
        try{
            thumbWorker.execute(()->{
                Bitmap bitmap=decodeThumb(photo,size);
                if(bitmap==null)return;
                runOnUiThread(()->{
                    if(!alive())return;
                    thumbs.put(key,bitmap);
                    if(target.getParent()==null)return;
                    target.setImageBitmap(bitmap);
                    Motion.fadeIn(target);
                });
            });
        }catch(Exception ignored){}
    }

    private static Bitmap decodeThumb(File photo,int size){
        try{
            BitmapFactory.Options bounds=new BitmapFactory.Options();
            bounds.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(photo.getAbsolutePath(),bounds);
            int min=Math.min(bounds.outWidth,bounds.outHeight);
            if(min<=0)return null;
            int sample=1;
            while(min/(sample*2)>=size)sample*=2;
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inSampleSize=sample;
            return BitmapFactory.decodeFile(photo.getAbsolutePath(),opts);
        }catch(Throwable e){return null;}
    }

    // ── Paste a list ─────────────────────────────────────────────────────────

    private void pasteSection(LinearLayout body,boolean hasPhotos){
        LinearLayout head=ui.section(body,"粘贴词表",null);
        lineCount=Theme.tnum(ui.type("",Theme.T_CAPTION));
        lineCount.setTextColor(Theme.INK_2);
        head.addView(lineCount);

        source=ui.input("例如普通词表：\nambition n. 野心\n\n或关联图格式：\n# “优秀的”相关\neminent adj. 杰出的\n  -扩> eminence n. 卓越\n  -近义> prominent adj. 显著的",sourceText);
        source.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        source.setMinLines(5);
        source.setMaxLines(12);
        source.setGravity(Gravity.TOP|Gravity.START);
        source.setTextSize(Theme.BODY_SIZE);
        source.setPadding(ui.dp(Theme.SPACE_16),ui.dp(14),ui.dp(Theme.SPACE_16),ui.dp(14));
        source.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
            @Override public void afterTextChanged(Editable s){updateLineCount();}
        });
        body.addView(source,ui.lp());
        updateLineCount();
        ui.note(body,"任意词表格式都可以；用“# 主题”和缩进“-扩> / -近义> / -同根>”可离线直接生成关联图。");
        ui.gap(body,Theme.SPACE_16);

        // With photos waiting, recognition is the page's primary; text organising steps back.
        organiseButton=hasPhotos
            ?ui.tonalButton("AI 整理成单词卡",0,v->aiImport())
            :ui.primaryButton("AI 整理成单词卡",v->aiImport());
        body.addView(organiseButton,ui.lp());
        ui.gap(body,Theme.SPACE_4);
        Button more=ui.textButton("更多录入方式",v->moreImportOptions());
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-2,-2);
        mp.gravity=Gravity.CENTER_HORIZONTAL;
        body.addView(more,mp);
    }

    private void updateLineCount(){
        if(lineCount==null||source==null)return;
        int lines=0;
        for(String line:source.getText().toString().split("\n"))if(!line.trim().isEmpty())lines++;
        lineCount.setText(lines==0?"":lines+" 行");
    }

    private void moreImportOptions(){
        new Sheet(this)
            .title("更多录入方式")
            .item(R.drawable.ic_file_text,"本地解析并校对","按行识别上方词表，不经过 AI",this::localImport)
            .item(R.drawable.ic_pen_line,"手动添加一组单词","逐张填写英文与释义",this::edit)
            .secondary("取消",null)
            .show();
    }

    private void openManualEditor(){
        if(Words.hasDraft(this)){edit(true);return;}
        Motion.open(this,new Intent(this,WordEditorActivity.class).putExtra("quickReview",false));
    }

    private void edit(){edit(false);}
    private void edit(boolean allowDiscard){
        Sheet sheet=new Sheet(this)
            .title("选择校对方式")
            .item(R.drawable.ic_list_checks,"快速确认（推荐）","逐张翻看，有问题再修改",
                ()->Motion.open(this,new Intent(this,WordEditorActivity.class).putExtra("quickReview",true)))
            .item(R.drawable.ic_pen_line,"逐项编辑","逐张修改英文、释义和例句",
                ()->Motion.open(this,new Intent(this,WordEditorActivity.class).putExtra("quickReview",false)));
        if(allowDiscard&&Words.hasDraft(this)){
            sheet.dangerItem(R.drawable.ic_trash_2,"清空当前草稿",()->Sheet.confirm(this,"清空当前草稿？","未提交的草稿词卡将被清除，不影响已创建的计划。","保留","清空",true,()->{
                Words.clearDraft(this);
                renderDraft(true);
                ui.toast("已清空草稿");
            }));
        }
        sheet.secondary("取消",null).show();
    }

    // ── Capture ──────────────────────────────────────────────────────────────

    private File newPhoto(String prefix) throws IOException {
        File folder=new File(getFilesDir(),"photos");
        if(!folder.exists()&&!folder.mkdirs())throw new IOException("无法保存照片");
        return new File(folder,prefix+UUID.randomUUID()+".jpg");
    }

    private void camera(){
        if(busy)return;
        if(!AiSettings.ready(this)){ui.error(AiSettings.notReadyMessage(this));return;}
        try{
            cameraPhoto=newPhoto("capture-");
            Uri uri=PhotoProvider.uri(this,cameraPhoto);
            Intent capture=new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                .putExtra(MediaStore.EXTRA_OUTPUT,uri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
            capture.setClipData(ClipData.newRawUri("照片",uri));
            startActivityForResult(capture,REQUEST_CAMERA);
        }catch(Exception e){ui.toast("无法打开相机，可从相册选图："+e.getMessage());}
    }

    private void gallery(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        try{startActivityForResult(i,REQUEST_GALLERY);}
        catch(Exception e){ui.toast("没有可用的图片选择器");}
    }

    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK)return;
        if(request==REQUEST_CAMERA){
            if(cameraPhoto!=null&&cameraPhoto.length()>0){
                pendingPhotos.add(cameraPhoto);
                cameraPhoto=null;
                home();
                Feedback.tick(ui.body);
                ui.toast("已加入照片，共 "+pendingPhotos.size()+" 张");
            }else ui.toast("没有收到拍摄照片");
        }else if(request==REQUEST_GALLERY&&data!=null){
            if(!AiSettings.ready(this)){ui.error(AiSettings.notReadyMessage(this));return;}
            List<Uri> uris=new ArrayList<>();
            if(data.getClipData()!=null){
                ClipData clip=data.getClipData();
                for(int i=0;i<clip.getItemCount();i++)uris.add(clip.getItemAt(i).getUri());
            }else if(data.getData()!=null)uris.add(data.getData());
            if(uris.isEmpty()){ui.toast("没有选中照片");return;}
            if(uris.size()>12){ui.toast("一次最多 12 张，请分批选择");return;}
            final int gen=beginWork(null,null,"正在读取 "+uris.size()+" 张照片…","照片只保存在本机，稍后用于识别",3);
            worker.execute(()->{
                try{
                    List<File> copied=new ArrayList<>();
                    for(Uri uri:uris){
                        if(workGen!=gen)return;
                        File local=newPhoto("photo-");
                        try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(local)){
                            if(in==null)throw new IOException("无法读取照片");
                            byte[] b=new byte[65536];
                            int n;
                            long size=0;
                            while((n=in.read(b))!=-1){
                                size+=n;
                                if(size>40*1024*1024)throw new IOException("请选取小于 40 MB 的照片");
                                out.write(b,0,n);
                            }
                        }
                        copied.add(local);
                    }
                    runOnUiThread(()->{
                        if(!alive()||workGen!=gen)return;
                        endWork(false);
                        pendingPhotos.addAll(copied);
                        home();
                        Feedback.tick(ui.body);
                        ui.toast("已加入 "+copied.size()+" 张，共 "+pendingPhotos.size()+" 张");
                    });
                }catch(Exception e){
                    runOnUiThread(()->{
                        if(!alive()||workGen!=gen)return;
                        boolean wasSkeleton=endWork(true);
                        if(wasSkeleton)home();
                        ui.error("读取照片失败："+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));
                    });
                }
            });
        }
    }

    // ── Working state (200ms-delayed static word-card skeleton) ──────────────

    /**
     * Marks an async import job busy, immediately locks triggering buttons against double taps,
     * and schedules the static word-card skeleton after {@link Theme#SKELETON_DELAY_MS} (200ms).
     * Requests that finish or fail within 200ms cancel the gate and never flash a skeleton page.
     */
    private int beginWork(Button trigger,String loadingLabel,String headline,String detail,int cardRows){
        int gen=++workGen;
        busy=true;
        activeHeadline=headline;
        activeDetail=detail;
        if(trigger!=null)WordUi.setLoading(trigger,true,loadingLabel);
        if(recognizeButton!=null&&recognizeButton!=trigger)WordUi.enable(recognizeButton,false);
        if(organiseButton!=null&&organiseButton!=trigger)WordUi.enable(organiseButton,false);
        skeletonDelay.schedule(()->{
            if(!alive()||!busy||workGen!=gen)return;
            renderSkeletonWaiting(cardRows);
        });
        return gen;
    }

    private void updateStage(int gen,String headline,String detail){
        if(!alive()||!busy||workGen!=gen)return;
        activeHeadline=headline;
        if(detail!=null)activeDetail=detail;
        if(waitingHeadline!=null)waitingHeadline.setText(headline);
        if(waitingDetail!=null&&detail!=null)waitingDetail.setText(detail);
    }

    /** Clears busy state and delayed skeleton gate; returns true if the skeleton page had appeared. */
    private boolean endWork(boolean restoreLandingButtons){
        boolean shown=skeletonDelay.shown();
        skeletonDelay.cancel();
        busy=false;
        waitingHeadline=null;
        waitingDetail=null;
        if(restoreLandingButtons&&!shown){
            if(recognizeButton!=null)WordUi.setLoading(recognizeButton,false);
            if(organiseButton!=null)WordUi.setLoading(organiseButton,false);
        }
        return shown;
    }

    /** Replaces the page with final-layout static word-card skeleton rows + stage copy + cancel path. */
    private void renderSkeletonWaiting(int cardRows){
        keepSource();
        source=null;
        draftSlot=null;
        photoStrip=null;
        photoCount=null;
        recognizeButton=null;
        organiseButton=null;
        lineCount=null;
        ui.start("录词");
        Notice.setBottomOffset(this,76);
        LinearLayout body=ui.body;

        waitingHeadline=ui.type(activeHeadline,Theme.T_HEADLINE);
        waitingHeadline.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(waitingHeadline,ui.lpMargin(Theme.SPACE_8,0));

        waitingDetail=ui.type(activeDetail,Theme.T_CALLOUT);
        waitingDetail.setTextColor(Theme.INK_2);
        body.addView(waitingDetail,ui.lpMargin(Theme.SPACE_6,Theme.SPACE_20));

        LinearLayout skeleton=ui.skeletonWordCardGroup(cardRows);
        body.addView(skeleton,ui.lp());
        ui.note(body,"识别完成后会自动生成词卡草稿并进入校对。");

        ui.pin(ui.secondaryButton("取消并返回",v->cancelWork()));
        Motion.enter(skeleton);
    }

    private void cancelWork(){
        if(!busy)return;
        workGen++;
        AiClient.cancel(pending);
        pending=null;
        boolean wasSkeleton=endWork(true);
        if(wasSkeleton)home();
        ui.toast("已取消处理，照片和词表已保留");
    }

    // ── Recognise / organise ─────────────────────────────────────────────────

    private void cloudRecognizeAll(){
        if(!alive()||busy||pendingPhotos.isEmpty())return;
        if(!AiSettings.ready(this)){ui.error(AiSettings.notReadyMessage(this));return;}
        final List<File> photos=new ArrayList<>(pendingPhotos);
        final int gen=beginWork(recognizeButton,"准备识别…","正在准备 "+photos.size()+" 张照片…","通常需要十几秒，请留在此页面",4);
        worker.execute(()->{
            try{
                List<String> encoded=new ArrayList<>();
                for(File photo:photos){
                    if(workGen!=gen)return;
                    encoded.add(encodeJpegBase64(photo));
                }
                String[] images=encoded.toArray(new String[0]);
                JSONArray paths=new JSONArray();
                for(File photo:photos)paths.put(photo.getAbsolutePath());
                runOnUiThread(()->{
                    if(!alive()||workGen!=gen)return;
                    if(recognizeButton!=null)WordUi.setLoading(recognizeButton,true,"正在识别…");
                    updateStage(gen,"正在识别 "+photos.size()+" 张照片…","通常需要十几秒，请留在此页面");
                    pending=AiClient.chatVisionJson(this,AiPrompts.systemPhotoImport(),AiPrompts.userPhotoImportMany(photos.size()),"image/jpeg",images,new AiClient.Callback(){
                        @Override public void onResult(JSONObject json){
                            if(!alive()||workGen!=gen)return;
                            boolean wasSkeleton=endWork(true);
                            try{
                                JSONArray cleaned=cleanAiWords(json);
                                JSONArray groups=json.optJSONArray("groups");
                                JSONArray links=json.optJSONArray("links");
                                String suggestedTitle=json.optString("title","").trim();
                                saveDraft(cleaned,paths,"云端识图草稿，待校对",suggestedTitle,groups,links);
                                pendingPhotos.clear();
                                thumbs.clear();
                                drafted(cleaned.length(),groups==null?0:groups.length(),links==null?0:links.length());
                            }catch(Exception e){
                                if(wasSkeleton)home();
                                ui.error("识别失败："+e.getMessage());
                            }
                        }
                        @Override public void onError(String message){
                            if(!alive()||workGen!=gen)return;
                            boolean wasSkeleton=endWork(true);
                            if(wasSkeleton)home();
                            ui.error(message);
                        }
                    });
                });
            }catch(Exception e){
                runOnUiThread(()->{
                    if(!alive()||workGen!=gen)return;
                    boolean wasSkeleton=endWork(true);
                    if(wasSkeleton)home();
                    ui.error("照片处理失败："+e.getMessage());
                });
            }
        });
    }

    private static String encodeJpegBase64(File photo)throws IOException{
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(photo.getAbsolutePath(),bounds);
        int max=Math.max(bounds.outWidth,bounds.outHeight);
        int sample=1;
        while(max/sample>1600)sample*=2;
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inSampleSize=Math.max(1,sample);
        Bitmap bitmap=BitmapFactory.decodeFile(photo.getAbsolutePath(),opts);
        if(bitmap==null)throw new IOException("无法解码照片");
        Bitmap scaled=null;
        try{
            int w=bitmap.getWidth(),h=bitmap.getHeight(),side=Math.max(w,h);
            scaled=bitmap;
            if(side>1600){
                float scale=1600f/side;
                scaled=Bitmap.createScaledBitmap(bitmap,Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)),true);
            }
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(!scaled.compress(Bitmap.CompressFormat.JPEG,78,out))throw new IOException("照片压缩失败");
            return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
        }finally{
            if(scaled!=null&&scaled!=bitmap)scaled.recycle();
            bitmap.recycle();
        }
    }

    private void localImport(){
        try{
            keepSource();
            String raw=source==null?"":source.getText().toString();
            JSONObject map=WordGraph.parseMindMapText(raw);
            if(map!=null){
                JSONArray found=map.getJSONArray("words");
                JSONArray groups=map.optJSONArray("groups");
                JSONArray links=map.optJSONArray("links");
                String suggested=map.optString("title","");
                saveDraft(found,new JSONArray(),"本地关联图解析草稿，待校对",suggested,groups,links);
                renderDraft(true);
                int g=groups==null?0:groups.length(),l=links==null?0:links.length();
                ui.toast("已解析 "+found.length()+" 个单词"+(g>0||l>0?" · "+g+" 组关联图（"+l+" 条连线）":""));
                edit();
                return;
            }
            JSONArray found=Words.array(WordParser.parse(raw));
            if(found.length()==0){ui.error("未解析出单词，可改用 AI 整理或手动添加");return;}
            saveDraft(found,new JSONArray(),"本地解析草稿，待校对","",null,null);
            renderDraft(true);
            ui.toast("已解析 "+found.length()+" 个单词");
            edit();
        }catch(Exception e){ui.error("解析失败："+e.getMessage());}
    }

    private void aiImport(){
        if(busy)return;
        if(!AiSettings.ready(this)){ui.error(AiSettings.notReadyMessage(this));return;}
        String raw=source==null?"":source.getText().toString().trim();
        if(raw.isEmpty()){
            ui.toast("请先粘贴或输入词表");
            if(source!=null){Motion.shake(source);source.requestFocus();}
            return;
        }
        final int gen=beginWork(organiseButton,"正在整理…","正在整理单词卡…","AI 会补全释义、例句与关联关系，请留在此页面",4);
        pending=AiClient.chatJson(this,AiPrompts.systemImport(),AiPrompts.userImport(raw),new AiClient.Callback(){
            @Override public void onResult(JSONObject json){
                if(!alive()||workGen!=gen)return;
                boolean wasSkeleton=endWork(true);
                try{
                    JSONArray cleaned=cleanAiWords(json);
                    JSONArray groups=json.optJSONArray("groups");
                    JSONArray links=json.optJSONArray("links");
                    String suggestedTitle=json.optString("title","").trim();
                    saveDraft(cleaned,new JSONArray(),"AI 整理草稿，待校对",suggestedTitle,groups,links);
                    sourceText="";
                    drafted(cleaned.length(),groups==null?0:groups.length(),links==null?0:links.length());
                }catch(Exception e){
                    if(wasSkeleton)home();
                    ui.error("整理失败："+e.getMessage());
                }
            }
            @Override public void onError(String message){
                if(!alive()||workGen!=gen)return;
                boolean wasSkeleton=endWork(true);
                if(wasSkeleton)home();
                ui.error(message);
            }
        });
    }

    /** Validates and normalises the model's cards; throws when nothing usable came back. */
    private JSONArray cleanAiWords(JSONObject json)throws Exception{
        JSONArray words=json.optJSONArray("words");
        if(words==null||words.length()==0)throw new Exception("模型没有返回单词卡");
        Map<String,String> groupCategory=new HashMap<>();
        JSONArray groups=json.optJSONArray("groups");
        if(groups!=null){
            for(int i=0;i<groups.length();i++){
                JSONObject g=groups.optJSONObject(i);
                if(g==null)continue;
                String gname=g.optString("name","").trim();
                if(gname.isEmpty())continue;
                JSONArray roots=g.optJSONArray("roots");
                for(int j=0;roots!=null&&j<roots.length();j++){
                    String key=WordGraph.letters(roots.optString(j));
                    if(!key.isEmpty()&&!groupCategory.containsKey(key))groupCategory.put(key,gname);
                }
                JSONArray members=g.optJSONArray("members");
                for(int j=0;members!=null&&j<members.length();j++){
                    String key=WordGraph.letters(members.optString(j));
                    if(!key.isEmpty()&&!groupCategory.containsKey(key))groupCategory.put(key,gname);
                }
            }
        }
        JSONArray cleaned=new JSONArray();
        for(int i=0;i<words.length();i++){
            JSONObject w=words.optJSONObject(i);
            if(w==null)continue;
            String en=w.optString("english","").trim();
            if(en.isEmpty())continue;
            JSONObject card=new JSONObject()
                .put("english",en)
                .put("chinese",w.optString("chinese","").trim())
                .put("example",w.optString("example","").trim());
            String cat=w.optString("category","").trim();
            if(cat.isEmpty())cat=groupCategory.getOrDefault(WordGraph.letters(en),"");
            if(!cat.isEmpty())card.put("category",cat);
            Words.stableId(card);
            JSONArray senses=w.optJSONArray("senses");
            if(senses!=null&&senses.length()>0)card.put("senses",senses);
            else{try{Senses.ensure(card);}catch(Exception ignored){}}
            cleaned.put(card);
        }
        if(cleaned.length()==0)throw new Exception("模型返回的卡片无效");
        return cleaned;
    }

    private void applyAiWords(JSONObject json,JSONArray photoPaths,String sourceLabel)throws Exception{
        JSONArray cleaned=cleanAiWords(json);
        JSONArray groups=json.optJSONArray("groups");
        JSONArray links=json.optJSONArray("links");
        saveDraft(cleaned,photoPaths==null?new JSONArray():photoPaths,sourceLabel,json.optString("title","").trim(),groups,links);
        drafted(cleaned.length(),groups==null?0:groups.length(),links==null?0:links.length());
    }

    private void applyAiWords(JSONObject json,String photoPath,String sourceLabel)throws Exception{
        JSONArray photos=new JSONArray();
        if(photoPath!=null&&!photoPath.isEmpty())photos.put(photoPath);
        applyAiWords(json,photos,sourceLabel);
    }

    /** Draft saved: back to the landing (now showing the draft), confirm, then choose how to proofread. */
    private void drafted(int count,int groupCount,int linkCount){
        home();
        Feedback.tick(ui.body);
        String msg="已生成 "+count+" 张单词卡";
        if(groupCount>0||linkCount>0)msg+=" · 识别 "+groupCount+" 组关联图（"+linkCount+" 条连线）";
        ui.toast(msg);
        edit();
    }

    private void saveDraft(JSONArray words,JSONArray photos,String sourceLabel,String suggestedTitle,JSONArray draftGroups,JSONArray draftLinks)throws Exception{
        JSONObject draft=Words.draft(this);
        draft.put("words",words).put("rawOcr","").put("source",sourceLabel).put("photos",photos==null?new JSONArray():photos);
        if(suggestedTitle!=null&&!suggestedTitle.trim().isEmpty())draft.put("title",suggestedTitle.trim());
        else if(draft.optString("title","").trim().isEmpty())draft.put("title","");
        draft.put("draftGroups",draftGroups==null?new JSONArray():draftGroups);
        draft.put("draftLinks",draftLinks==null?new JSONArray():draftLinks);
        Words.writeDraft(this,draft);
    }

    @Override public void onBackPressed(){
        if(busy){
            if(skeletonDelay.shown()){
                Sheet.confirm(this,"取消正在进行的处理？","离开后会中断本次处理，已选照片和词表会保留。","留在此页","取消并返回",false,this::cancelWork);
            }else{
                cancelWork();
            }
            return;
        }
        super.onBackPressed();
    }
}
