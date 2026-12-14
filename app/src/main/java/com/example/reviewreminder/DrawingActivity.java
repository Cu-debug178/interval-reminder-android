package com.example.reviewreminder;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Full-screen sketch editor; returns a private relative path in RESULT_OK. */
public final class DrawingActivity extends ScreenActivity {
    private WordUi ui;
    private DrawingView canvas;
    private int ink=Theme.INK;
    private final Button[] swatches=new Button[Theme.DRAW_PALETTE.length];
    private static final String[] PALETTE_NAMES={"黑色画笔","绿色画笔","陶红画笔","紫色画笔"};

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ui=new WordUi(this);
        LinearLayout root=ui.col();
        root.setBackgroundColor(Theme.BG);
        root.addView(ui.pageChrome("手绘连接图"));
        FrameLayout holder=new FrameLayout(this);
        holder.setPadding(ui.dp(Theme.PAGE_PAD),ui.dp(Theme.SPACE_8),ui.dp(Theme.PAGE_PAD),ui.dp(Theme.SPACE_8));
        canvas=new DrawingView(this);
        canvas.setBackground(Theme.shape(this,Theme.SURFACE,Theme.RADIUS_CARD,Theme.BORDER,1));
        holder.addView(canvas,new FrameLayout.LayoutParams(-1,-1));
        root.addView(holder,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout tools=ui.col();
        tools.setPadding(ui.dp(Theme.PAGE_PAD),ui.dp(Theme.SPACE_8),ui.dp(Theme.PAGE_PAD),ui.dp(Theme.SPACE_16));
        TextView hint=ui.type("用手指在白色区域绘制；保存后仅在复习卡需要时显示。",Theme.T_CAPTION);
        hint.setTextColor(Theme.INK_2);
        tools.addView(hint);
        ui.gap(tools,Theme.SPACE_8);

        LinearLayout colors=ui.row();
        int[] palette=Theme.DRAW_PALETTE;
        for(int i=0;i<palette.length;i++){
            final int color=palette[i];
            Button swatch=new Button(this);
            swatch.setText("");
            swatch.setMinWidth(ui.dp(Theme.TOUCH));
            swatch.setMinHeight(ui.dp(Theme.TOUCH));
            swatch.setStateListAnimator(null);
            swatch.setElevation(0);
            swatch.setOnClickListener(v->{
                ink=color;
                canvas.setInk(ink);
                Feedback.tick(v);
                refreshSwatches();
            });
            Motion.press(swatch,.92f);
            swatches[i]=swatch;
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(ui.dp(Theme.TOUCH),ui.dp(Theme.TOUCH));
            lp.rightMargin=ui.dp(Theme.SPACE_8);
            colors.addView(swatch,lp);
        }
        refreshSwatches();
        tools.addView(colors);
        ui.gap(tools,Theme.SPACE_8);

        LinearLayout actions=ui.row();
        actions.addView(ui.ghostButton("撤销",v->{Feedback.tick(v);canvas.undo();}),new LinearLayout.LayoutParams(0,ui.dp(Theme.TOUCH),1));
        LinearLayout.LayoutParams clearLp=new LinearLayout.LayoutParams(0,ui.dp(Theme.TOUCH),1);
        clearLp.leftMargin=ui.dp(Theme.SPACE_8);
        actions.addView(ui.ghostButton("清空",v->{
            if(!canvas.hasStrokes()){ui.toast("画布已经是空的");return;}
            Sheet.confirm(this,"清空手绘？","已画的线条会被清掉。","取消","清空",true,()->canvas.clear());
        }),clearLp);
        tools.addView(actions);
        ui.gap(tools,Theme.SPACE_12);
        tools.addView(ui.primaryButton("保存连接图",v->save()));
        root.addView(tools);
        setContentView(root);
        ui.systemBars();
        Motion.enter(holder);
        Motion.enter(tools);
    }

    private void refreshSwatches(){
        int[] palette=Theme.DRAW_PALETTE;
        for(int i=0;i<swatches.length;i++){
            Button s=swatches[i];
            if(s==null)continue;
            boolean active=palette[i]==ink;
            s.setSelected(active);
            s.setContentDescription(PALETTE_NAMES[i]+(active?"（当前）":""));
            // Redundant selection encoding: active swatch shows an outer ring + 4dp inner dot inset.
            if(active){
                android.graphics.drawable.Drawable outer=Theme.shape(this,Theme.SURFACE,Theme.RADIUS_CHIP,palette[i],2.5f);
                android.graphics.drawable.Drawable inner=Theme.shape(this,palette[i],Theme.RADIUS_CHIP-4);
                android.graphics.drawable.LayerDrawable ring=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{outer,inner});
                int inset=ui.dp(6);
                ring.setLayerInset(1,inset,inset,inset,inset);
                Theme.applyInsetRipple(s,ring,Theme.RIPPLE_LIGHT,ui.dp(2),ui.dp(2));
            }else{
                android.graphics.drawable.Drawable dot=Theme.shape(this,palette[i],Theme.RADIUS_CHIP);
                Theme.applyInsetRipple(s,dot,Theme.RIPPLE_LIGHT,ui.dp(4),ui.dp(4));
            }
        }
    }

    private void save(){
        if(!canvas.hasStrokes()){ui.toast("请先绘制内容");return;}
        Bitmap bitmap=null;
        try{
            bitmap=canvas.export();
            String path=ConnectionImages.saveBitmap(this,bitmap);
            Intent result=new Intent().putExtra("path",path);
            setResult(RESULT_OK,result);
            ui.toast("连接图已保存");
            finish();
        }catch(Exception e){
            ui.error("保存失败："+e.getMessage());
        }finally{
            if(bitmap!=null)bitmap.recycle();
        }
    }

    @Override public void onBackPressed(){
        if(!canvas.hasStrokes()){super.onBackPressed();return;}
        Sheet.confirm(this,"放弃手绘？","未保存的线条会丢失。","继续绘制","放弃",true,()->DrawingActivity.super.onBackPressed());
    }
}
