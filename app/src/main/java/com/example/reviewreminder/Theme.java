package com.example.reviewreminder;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.TextView;

/**
 * Centralized design tokens for the app's visual language.
 *
 * Colour tokens default to Paper & Ink (light) and are updated atomically by {@link #apply(Context)}
 * from {@link AppThemeStore} so every screen, card, sheet, button, icon, skeleton, Notice, and
 * system bar stays in sync across all curated visual styles and true application-level light/dark modes.
 */
final class Theme {
    // ── Colour (dynamically resolved per active AppTheme + light/dark mode) ───
    static boolean DARK=false;
    static int BG=0xFFF6F5F1;           // paper
    static int SURFACE=0xFFFFFFFF;      // raised sheet / grouped list
    static int SUNK=0xFFEFEEE9;         // inset fills: secondary buttons, segmented track, fields on paper
    static int HAIRLINE=0xFFE6E4DE;     // dividers, field outlines
    static int INK=0xFF1B2220;          // primary text
    static int INK_2=0xFF525B57;        // secondary text
    static int INK_3=0xFF6A726E;        // tertiary text, placeholders, inactive icons
    static int PRIMARY=0xFF1F5A4C;      // pine — primary accent
    static int PRIMARY_PRESSED=0xFF184A3E;
    static int PRIMARY_SOFT=0xFFE4EEE9; // tonal fills, selected states
    static int PRIMARY_TINT=0xFF6E9C8F; // heatmap mid, progress track hints
    static int ACCENT_TEXT=0xFF1F5A4C;  // high-contrast accent ink for tonal pills, links, and text buttons
    static int ON_PRIMARY=0xFFFFFFFF;   // text/icons on PRIMARY or DANGER fills
    static int DANGER=0xFFA6442E;       // terracotta
    static int DANGER_SOFT=0xFFF6E8E3;
    static int WARN=0xFF8A5F17;
    static int WARN_SOFT=0xFFF7EEDB;
    static int SCRIM=0x66141A18;
    static int BADGE_SCRIM=0xB31B2220;  // dark disc behind thumbnail close icon
    static int SKELETON=0xFFECEAE4;     // static placeholder block for body lines
    static int SKELETON_STRONG=0xFFE2DFD8; // static placeholder block for headwords/chips

    // Notice capsule colours (dark ink on light paper; elevated slate ink on dark surfaces).
    static int NOTICE_BG=0xF21B2220;
    static int NOTICE_FG=0xFFF6F5F1;
    static int NOTICE_OK_ICON=0xFF9FD3BF;
    static int NOTICE_ERR_ICON=0xFFF2A28F;

    // Single-layer liquid glass tokens for the floating bottom tab bar (operation layer only).
    static int GLASS_BG=0xDBFFFFFF;
    static int GLASS_SHEEN_TOP=0x8FFFFFFF;
    static int GLASS_HIGHLIGHT=0xE6FFFFFF;
    static int GLASS_BORDER=0x171B2220;
    static int GLASS_SHADOW=0x2E1B2220;
    static int GLASS_LENS_BG=0xEBE4EEE9;
    static int GLASS_LENS_SHEEN=0x8CFFFFFF;
    static int GLASS_LENS_STROKE=0x241F5A4C;

    // Content visualization palettes (registered here rather than scattered in Views; not UI accents).
    /** Mind-map branch palette: Pine, Slate Blue, Terracotta, Ochre, Plum. */
    static int[] BRANCH_INK={PRIMARY,0xFF33648B,DANGER,WARN,0xFF6B4E71};
    static int[] BRANCH_SOFT={PRIMARY_SOFT,0xFFE5EEF5,DANGER_SOFT,WARN_SOFT,0xFFF0EBF2};
    static int MAP_SHADOW=0x121B2220;
    /** Drawing sketch pen colours (purple retained as a content pen ink). */
    static final int DRAW_PURPLE=0xFF7A5DA8;
    static int[] DRAW_PALETTE={INK,PRIMARY,DANGER,DRAW_PURPLE};

    /** Ripple colours: ink wash on light surfaces, light wash on dark/filled surfaces. */
    static int RIPPLE_LIGHT=0x161B2220, RIPPLE_DARK=0x38FFFFFF, RIPPLE_ACCENT=0x241F5A4C, RIPPLE_DANGER=0x22A6442E;

    /** @deprecated aliases kept for older call sites. */
    static int MUTED=INK_3, BORDER=HAIRLINE;

    static void apply(Context c){
        AppTheme theme=AppThemeStore.load(c);
        boolean systemNight=AppThemeStore.isSystemNight(c);
        applyPalette(theme.palette(systemNight));
        applyGlassMode(theme.glassMode,theme.resolveDark(systemNight));
    }

    /**
     * Resolves the navigation glass tokens for the user's chosen mode.
     *
     * adaptive keeps the translucent shell (content scrolling underneath stays visible, icons stay
     * legible through the fill); frosted raises the fill toward opaque so only a hint of the content
     * shows; solid is the opaque fallback for anyone who finds any translucency distracting. Android
     * exposes no public "reduce transparency" switch, so this is an in-app choice rather than a
     * system mirror; the capsule stays a single glass layer in every mode.
     */
    static void applyGlassMode(String mode,boolean darkSurface){
        if(AppTheme.GLASS_SOLID.equals(mode)){
            GLASS_BG=SURFACE;
            GLASS_SHEEN_TOP=0;
            GLASS_HIGHLIGHT=darkSurface?alpha(0xFFFFFFFF,0.10f):alpha(0xFFFFFFFF,0.60f);
            GLASS_BORDER=HAIRLINE;
            GLASS_SHADOW=darkSurface?0x8C000000:alpha(INK,0.18f);
            GLASS_LENS_BG=PRIMARY_SOFT;
            GLASS_LENS_SHEEN=0;
            GLASS_LENS_STROKE=alpha(PRIMARY,darkSurface?0.30f:0.14f);
        }else if(AppTheme.GLASS_FROSTED.equals(mode)){
            GLASS_BG=darkSurface?alpha(SURFACE,0.94f):alpha(SURFACE,0.95f);
            GLASS_SHEEN_TOP=alpha(0xFFFFFFFF,darkSurface?0.06f:0.36f);
            GLASS_HIGHLIGHT=alpha(0xFFFFFFFF,darkSurface?0.16f:0.70f);
            GLASS_BORDER=darkSurface?alpha(0xFFFFFFFF,0.13f):alpha(INK,0.09f);
            GLASS_SHADOW=darkSurface?0x8C000000:alpha(INK,0.18f);
            GLASS_LENS_BG=darkSurface?alpha(PRIMARY_SOFT,0.98f):alpha(PRIMARY_SOFT,0.97f);
            GLASS_LENS_SHEEN=alpha(0xFFFFFFFF,darkSurface?0.06f:0.36f);
            GLASS_LENS_STROKE=alpha(PRIMARY,darkSurface?0.30f:0.14f);
        }
    }

    static void applyPalette(AppTheme.Palette p){
        if(p==null)return;
        DARK=p.dark;
        BG=p.bg;
        SURFACE=p.surface;
        SUNK=p.sunk;
        HAIRLINE=p.hairline;
        INK=p.ink;
        INK_2=p.ink2;
        INK_3=p.ink3;
        PRIMARY=p.primary;
        PRIMARY_PRESSED=p.primaryPressed;
        PRIMARY_SOFT=p.primarySoft;
        PRIMARY_TINT=p.primaryTint;
        ACCENT_TEXT=p.dark?p.primaryTint:p.primary;
        ON_PRIMARY=p.onPrimary;
        DANGER=p.danger;
        DANGER_SOFT=p.dangerSoft;
        WARN=p.warn;
        WARN_SOFT=p.warnSoft;
        SCRIM=p.scrim;
        RIPPLE_LIGHT=p.rippleLight;
        RIPPLE_DARK=p.rippleDark;
        RIPPLE_ACCENT=p.rippleAccent;
        RIPPLE_DANGER=alpha(p.danger,p.dark?0.24f:0.14f);
        MUTED=INK_3;
        BORDER=HAIRLINE;

        if(p.dark){
            SKELETON=p.sunk;
            SKELETON_STRONG=p.hairline;
            NOTICE_BG=alpha(p.sunk,0.96f);
            NOTICE_FG=p.ink;
            NOTICE_OK_ICON=p.primaryTint;
            NOTICE_ERR_ICON=0xFFF2A28F;
            GLASS_BG=alpha(p.surface,0.85f);
            GLASS_SHEEN_TOP=alpha(0xFFFFFFFF,0.10f);
            GLASS_HIGHLIGHT=alpha(0xFFFFFFFF,0.22f);
            GLASS_BORDER=alpha(0xFFFFFFFF,0.13f);
            GLASS_SHADOW=0x8C000000;
            GLASS_LENS_BG=alpha(p.primarySoft,0.95f);
            GLASS_LENS_SHEEN=alpha(0xFFFFFFFF,0.10f);
            GLASS_LENS_STROKE=alpha(p.primaryTint,0.30f);
            BRANCH_INK=new int[]{p.primaryTint,0xFF73B2CE,p.danger,p.warn,0xFFB896C4};
            BRANCH_SOFT=new int[]{p.primarySoft,0xFF1E323D,p.dangerSoft,p.warnSoft,0xFF2E2233};
            MAP_SHADOW=0x38000000;
            DRAW_PALETTE=new int[]{p.ink,p.primaryTint,p.danger,0xFFA78BD4};
        }else{
            SKELETON=blend(p.sunk,p.hairline,0.35f);
            SKELETON_STRONG=blend(p.hairline,p.ink,0.04f);
            NOTICE_BG=alpha(p.ink,0.95f);
            NOTICE_FG=p.bg;
            NOTICE_OK_ICON=0xFF9FD3BF;
            NOTICE_ERR_ICON=0xFFF2A28F;
            GLASS_BG=alpha(p.surface,0.86f);
            GLASS_SHEEN_TOP=alpha(0xFFFFFFFF,0.56f);
            GLASS_HIGHLIGHT=alpha(0xFFFFFFFF,0.90f);
            GLASS_BORDER=alpha(p.ink,0.09f);
            GLASS_SHADOW=alpha(p.ink,0.18f);
            GLASS_LENS_BG=alpha(p.primarySoft,0.92f);
            GLASS_LENS_SHEEN=alpha(0xFFFFFFFF,0.56f);
            GLASS_LENS_STROKE=alpha(p.primary,0.14f);
            BRANCH_INK=new int[]{p.primary,0xFF33648B,p.danger,p.warn,0xFF6B4E71};
            BRANCH_SOFT=new int[]{p.primarySoft,0xFFE5EEF5,p.dangerSoft,p.warnSoft,0xFFF0EBF2};
            MAP_SHADOW=0x121B2220;
            DRAW_PALETTE=new int[]{p.ink,p.primary,p.danger,DRAW_PURPLE};
        }
    }

    static String signature(Context c){
        return AppThemeStore.signature(c);
    }

    private static int blend(int a,int b,float ratio){
        float inv=1f-ratio;
        int r=(int)(Color.red(a)*inv+Color.red(b)*ratio+.5f);
        int g=(int)(Color.green(a)*inv+Color.green(b)*ratio+.5f);
        int bl=(int)(Color.blue(a)*inv+Color.blue(b)*ratio+.5f);
        return Color.rgb(Math.max(0,Math.min(255,r)),Math.max(0,Math.min(255,g)),Math.max(0,Math.min(255,bl)));
    }

    // ── Space (dp) ────────────────────────────────────────────────────────────
    static final int SPACE_2=2,SPACE_4=4,SPACE_6=6,SPACE_8=8,SPACE_12=12,SPACE_16=16,SPACE_20=20,SPACE_24=24,SPACE_32=32,SPACE_40=40,SPACE_48=48;
    static final int PAGE_PAD=20;
    static final int ROW_PAD=16;

    // ── Shape (dp) ────────────────────────────────────────────────────────────
    // Stepped up one notch vs circular arcs because continuous-curvature corners read slightly squarer.
    static final int RADIUS_CARD=20,RADIUS_GROUP=18,RADIUS_BUTTON=16,RADIUS_FIELD=14,RADIUS_CHIP=12,RADIUS_SHEET=26,RADIUS_SKELETON=6,RADIUS_NAV=30;
    /** Padding inside the floating glass tab bar; concentric inner lens radius = RADIUS_NAV - NAV_INSET. */
    static final int NAV_INSET=5;

    // ── Size (dp) ─────────────────────────────────────────────────────────────
    static final int BUTTON_HEIGHT=52,BUTTON_SMALL=36,ROW_HEIGHT=56,TOP_BAR=56,ICON=22,ICON_SMALL=18,TOUCH=48;

    // ── Type (sp) ─────────────────────────────────────────────────────────────
    static final int DISPLAY_SIZE=30,TITLE_SIZE=24,HEADLINE_SIZE=17,BODY_SIZE=15,CALLOUT_SIZE=14,CAPTION_SIZE=12;

    // ── Motion (ms) ───────────────────────────────────────────────────────────
    static final int PRESS_DOWN_MS=90;
    static final int PRESS_MS=150;
    static final int SPRING_BACK_MS=200;
    static final int ENTER_MS=240;
    static final int LEAVE_MS=120;
    static final int SHAKE_MS=260;
    static final int SHEET_MS=280;
    /** Anti-flicker gate: fast requests finishing within 200ms never flash a skeleton placeholder. */
    static final int SKELETON_DELAY_MS=200;

    private Theme(){}

    static int dp(Context c,float n){return (int)(c.getResources().getDisplayMetrics().density*n+.5f);}

    // ── Type faces ────────────────────────────────────────────────────────────
    static final Typeface REGULAR=Typeface.create("sans-serif",Typeface.NORMAL);
    static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    /** English headwords: a serif face gives flashcards a dictionary-like calm. */
    static final Typeface SERIF=Typeface.create(Typeface.SERIF,Typeface.NORMAL);
    static final Typeface SERIF_ITALIC=Typeface.create(Typeface.SERIF,Typeface.ITALIC);

    /** Applies a named text style. Kept as one place so every screen shares the same scale. */
    static TextView style(TextView t,int role){
        switch(role){
            case T_DISPLAY: t.setTextSize(DISPLAY_SIZE);t.setTypeface(MEDIUM);t.setTextColor(INK);t.setLetterSpacing(-0.01f);t.setLineSpacing(0,1.08f);break;
            case T_TITLE: t.setTextSize(TITLE_SIZE);t.setTypeface(MEDIUM);t.setTextColor(INK);t.setLetterSpacing(-0.005f);t.setLineSpacing(0,1.1f);break;
            case T_HEADLINE: t.setTextSize(HEADLINE_SIZE);t.setTypeface(MEDIUM);t.setTextColor(INK);t.setLineSpacing(0,1.15f);break;
            case T_BODY: t.setTextSize(BODY_SIZE);t.setTypeface(REGULAR);t.setTextColor(INK);t.setLineSpacing(0,1.25f);break;
            case T_CALLOUT: t.setTextSize(CALLOUT_SIZE);t.setTypeface(REGULAR);t.setTextColor(INK_2);t.setLineSpacing(0,1.25f);break;
            case T_CAPTION: t.setTextSize(CAPTION_SIZE);t.setTypeface(REGULAR);t.setTextColor(INK_3);t.setLineSpacing(0,1.25f);break;
            case T_OVERLINE: t.setTextSize(CAPTION_SIZE);t.setTypeface(MEDIUM);t.setTextColor(INK_3);t.setLetterSpacing(0.06f);break;
            case T_LABEL: t.setTextSize(BODY_SIZE);t.setTypeface(MEDIUM);t.setTextColor(INK);break;
            default: break;
        }
        return t;
    }
    static final int T_DISPLAY=0,T_TITLE=1,T_HEADLINE=2,T_BODY=3,T_CALLOUT=4,T_CAPTION=5,T_OVERLINE=6,T_LABEL=7;

    /** Enables tabular lining figures so counters, dates and statistics never jitter in width. */
    static TextView tnum(TextView t){t.setFontFeatureSettings("tnum");return t;}

    /**
     * Steps long English headwords down smoothly so even 45-character words stay legible and
     * never clip on 360dp screens or at 1.3× font scale.
     */
    static int headwordSize(String value,int maxSp){
        int n=value==null?0:value.trim().length();
        if(n>32)return Math.max(20,maxSp-16);
        if(n>22)return Math.max(22,maxSp-12);
        if(n>13)return Math.max(24,maxSp-6);
        return maxSp;
    }

    // ── Drawables ─────────────────────────────────────────────────────────────
    /** Single implementation of continuous-curvature rounded surfaces; radii ≤6dp stay plain arcs. */
    static Drawable shape(Context c,int color,float radiusDp){
        return new SquircleDrawable(color,dp(c,radiusDp),0,0,false,radiusDp>6f);
    }

    static Drawable shape(Context c,int color,float radiusDp,int strokeColor,float strokeDp){
        float strokePx=strokeDp>0?Math.max(1,dp(c,strokeDp)):0;
        return new SquircleDrawable(color,dp(c,radiusDp),strokeColor,strokePx,false,radiusDp>6f);
    }

    /** True circle (exempt from squircle — dots, circular icon halos, borderless ripples). */
    static GradientDrawable oval(int color){GradientDrawable d=new GradientDrawable();d.setShape(GradientDrawable.OVAL);d.setColor(color);return d;}

    /** Continuous-curvature rounded top corners only (sheets). */
    static Drawable topRounded(Context c,int color,float radiusDp){
        return new SquircleDrawable(color,dp(c,radiusDp),0,0,true,radiusDp>6f);
    }

    /**
     * Single-layer liquid glass surface (translucent fill + top specular sheen + crisp rim +
     * subtle outer edge) built on the shared G2 squircle contour. Operation layer only; never used
     * on content cards. All shaders and paths are prepared in {@code onBoundsChange} so drawing
     * allocates nothing and stays crisp in both hardware and software rendering.
     */
    static Drawable glassCapsule(Context c,int fillColor,int sheenTop,int borderColor,int topHighlight,float radiusDp){
        return new GlassDrawable(fillColor,sheenTop,borderColor,topHighlight,dp(c,radiusDp),Math.max(1,dp(c,1f)));
    }

    /** Field background: hairline at rest, pine outline when focused. */
    static Drawable fieldBackground(Context c,int fill){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},shape(c,fill,RADIUS_FIELD,PRIMARY,1.5f));
        s.addState(new int[]{},shape(c,fill,RADIUS_FIELD,HAIRLINE,1));
        return s;
    }

    /** Field background in inline-error state: terracotta border at rest and when focused. */
    static Drawable fieldErrorBackground(Context c,int fill){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},shape(c,fill,RADIUS_FIELD,DANGER,1.5f));
        s.addState(new int[]{},shape(c,fill,RADIUS_FIELD,DANGER,1.25f));
        return s;
    }

    static void applyRipple(View v,Drawable background){applyRipple(v,background,RIPPLE_LIGHT);}

    static void applyRipple(View v,Drawable background,int rippleColor){
        if(background instanceof RippleDrawable){((RippleDrawable)background).setColor(ColorStateList.valueOf(rippleColor));return;}
        if(background==null||background instanceof ColorDrawable&&((ColorDrawable)background).getColor()==Color.TRANSPARENT){
            v.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor),null,null));
            return;
        }
        Drawable mask;
        if(background instanceof SquircleDrawable){
            // Use the exact same squircle contour filled solid white so even transparent surfaces clip ripples accurately.
            mask=((SquircleDrawable)background).asMask();
        }else{
            mask=background.getConstantState()==null?new ColorDrawable(Color.WHITE):background.getConstantState().newDrawable().mutate();
            mask.setTint(Color.WHITE);
        }
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor),background,mask));
    }

    /**
     * Ripple whose visual surface and mask are inset inside a larger touch box (e.g. a 36dp
     * visual pill or circular button inside a 48dp hit target). Keeps the outer background a
     * RippleDrawable so {@link Motion#press} does not re-wrap it.
     */
    static void applyInsetRipple(View v,Drawable background,int rippleColor,int insetH,int insetV){
        Drawable mask;
        if(background instanceof SquircleDrawable){
            mask=((SquircleDrawable)background).asMask();
        }else if(background!=null&&background.getConstantState()!=null){
            mask=background.getConstantState().newDrawable().mutate();
            mask.setTint(Color.WHITE);
        }else{
            mask=new ColorDrawable(Color.WHITE);
        }
        Drawable content=background==null?null:new InsetDrawable(background,insetH,insetV,insetH,insetV);
        Drawable insetMask=new InsetDrawable(mask,insetH,insetV,insetH,insetV);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor),content,insetMask));
    }

    /** Borderless circular ripple for icon buttons. */
    static void applyBorderlessRipple(View v,int rippleColor){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor),null,oval(Color.WHITE)));
    }

    static int alpha(int color,float a){return (color&0x00FFFFFF)|(((int)(a*255)&0xFF)<<24);}

    /** Builds the shared G2 continuous-curvature squircle path into {@code path} for custom Views (e.g. CardSurfaceView). */
    static void buildSquirclePath(Path path,float l,float t,float r,float b,float radiusPx,boolean topOnly,boolean smooth,RectF scratchArc){
        SquircleDrawable.buildPath(path,l,t,r,b,radiusPx,topOnly,smooth,scratchArc);
    }

    /**
     * Single-layer liquid glass capsule drawable using the shared G2 continuous-curvature path.
     * Simulates translucent glass depth via Android colour/gradient tokens (no live blur):
     * translucent base fill, gentle top-down specular wash, outer hairline border for light-on-light
     * legibility, and an inner top specular rim catch-light.
     */
    static final class GlassDrawable extends Drawable {
        private final int fillColor,sheenTop,borderColor,topHighlight;
        private final float radiusPx,strokePx;
        private final Paint fillPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint highlightPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path fillPath=new Path();
        private final Path borderPath=new Path();
        private final Path highlightPath=new Path();
        private final RectF arcRect=new RectF();
        private int alpha=255;

        GlassDrawable(int fillColor,int sheenTop,int borderColor,int topHighlight,float radiusPx,float strokePx){
            this.fillColor=fillColor;
            this.sheenTop=sheenTop;
            this.borderColor=borderColor;
            this.topHighlight=topHighlight;
            this.radiusPx=Math.max(0f,radiusPx);
            this.strokePx=Math.max(1f,strokePx);
            fillPaint.setStyle(Paint.Style.FILL);
            sheenPaint.setStyle(Paint.Style.FILL);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(this.strokePx);
            highlightPaint.setStyle(Paint.Style.STROKE);
            highlightPaint.setStrokeWidth(this.strokePx);
        }

        @Override protected void onBoundsChange(Rect b){
            super.onBoundsChange(b);
            if(b.isEmpty())return;
            SquircleDrawable.buildPath(fillPath,b.left,b.top,b.right,b.bottom,radiusPx,false,true,arcRect);
            float outerInset=strokePx*0.5f;
            SquircleDrawable.buildPath(borderPath,b.left+outerInset,b.top+outerInset,b.right-outerInset,b.bottom-outerInset,Math.max(0f,radiusPx-outerInset),false,true,arcRect);
            float innerInset=strokePx*1.35f;
            SquircleDrawable.buildPath(highlightPath,b.left+innerInset,b.top+innerInset,b.right-innerInset,b.bottom-innerInset,Math.max(0f,radiusPx-innerInset),false,true,arcRect);
            float h=Math.max(1f,b.height());
            sheenPaint.setShader(new android.graphics.LinearGradient(
                0f,b.top,0f,b.top+h*0.48f,
                sheenTop,Color.TRANSPARENT,android.graphics.Shader.TileMode.CLAMP));
            highlightPaint.setShader(new android.graphics.LinearGradient(
                0f,b.top,0f,b.top+h*0.55f,
                topHighlight,Color.TRANSPARENT,android.graphics.Shader.TileMode.CLAMP));
        }

        @Override public void draw(Canvas canvas){
            if(getBounds().isEmpty())return;
            fillPaint.setColor(fillColor);
            fillPaint.setAlpha((Color.alpha(fillColor)*alpha)/255);
            canvas.drawPath(fillPath,fillPaint);
            if(Color.alpha(sheenTop)>0){
                sheenPaint.setAlpha(alpha);
                canvas.drawPath(fillPath,sheenPaint);
            }
            if(Color.alpha(borderColor)>0){
                borderPaint.setColor(borderColor);
                borderPaint.setAlpha((Color.alpha(borderColor)*alpha)/255);
                canvas.drawPath(borderPath,borderPaint);
            }
            if(Color.alpha(topHighlight)>0){
                highlightPaint.setAlpha(alpha);
                canvas.drawPath(highlightPath,highlightPaint);
            }
        }

        @Override public void setAlpha(int alpha){this.alpha=Math.max(0,Math.min(255,alpha));invalidateSelf();}
        @Override public void setColorFilter(ColorFilter colorFilter){
            fillPaint.setColorFilter(colorFilter);
            sheenPaint.setColorFilter(colorFilter);
            borderPaint.setColorFilter(colorFilter);
            highlightPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}

        @Override public void getOutline(Outline outline){
            Rect b=getBounds();
            if(b.isEmpty())return;
            float r=Math.min(radiusPx,Math.min(b.width()*0.5f,b.height()*0.5f));
            outline.setRoundRect(b,r);
            // Solid shadow alpha keeps hardware elevation shadow soft and evenly distributed.
            outline.setAlpha(0.92f*(alpha/255f));
        }
    }

    /**
     * Continuous-curvature (squircle) rounded rectangle drawable with ~60% corner smoothing.
     *
     * Each corner ramps smoothly from curvature 0 at the straight edge into a central circular arc
     * (exact G2 continuity at both joins) via two symmetric cubic Beziers plus a short arc, clamping
     * smoothing gracefully toward a semicircle on tight capsules/pills. Paths are rebuilt only in
     * {@link #onBoundsChange} so {@link #draw} allocates nothing.
     */
    static final class SquircleDrawable extends Drawable {
        private static final float SMOOTHING=0.6f;

        private final int fillColor,strokeColor;
        private final float radiusPx,strokeWidthPx;
        private final boolean topOnly,smooth;
        private final Paint fillPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint;
        private final Path fillPath=new Path();
        private final Path strokePath;
        private final RectF arcRect=new RectF();

        private int alpha=255;
        private ColorFilter colorFilter;
        private ColorStateList tintList;
        private PorterDuff.Mode tintMode=PorterDuff.Mode.SRC_IN;
        private PorterDuffColorFilter tintFilter;

        SquircleDrawable(int fillColor,float radiusPx,int strokeColor,float strokeWidthPx,boolean topOnly,boolean smooth){
            this.fillColor=fillColor;
            this.radiusPx=Math.max(0f,radiusPx);
            this.strokeColor=strokeColor;
            this.strokeWidthPx=Math.max(0f,strokeWidthPx);
            this.topOnly=topOnly;
            this.smooth=smooth;
            fillPaint.setStyle(Paint.Style.FILL);
            if(this.strokeWidthPx>0f){
                strokePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setStrokeWidth(this.strokeWidthPx);
                strokePath=new Path();
            }else{
                strokePaint=null;
                strokePath=null;
            }
        }

        /** Solid white copy of this contour for RippleDrawable masks. */
        SquircleDrawable asMask(){
            return new SquircleDrawable(Color.WHITE,radiusPx,0,0,topOnly,smooth);
        }

        @Override protected void onBoundsChange(Rect b){
            super.onBoundsChange(b);
            buildPath(fillPath,b.left,b.top,b.right,b.bottom,radiusPx,topOnly,smooth,arcRect);
            if(strokePath!=null){
                float inset=strokeWidthPx*0.5f;
                buildPath(strokePath,b.left+inset,b.top+inset,b.right-inset,b.bottom-inset,Math.max(0f,radiusPx-inset),topOnly,smooth,arcRect);
            }
        }

        @Override public void draw(Canvas canvas){
            if(getBounds().isEmpty())return;
            ColorFilter cf=colorFilter!=null?colorFilter:tintFilter;
            if(tintList!=null&&Color.alpha(fillColor)==0){
                // Supports StateListDrawable ripple masks whose resting state has a transparent fill.
                int tintColor=tintList.getColorForState(getState(),tintList.getDefaultColor());
                fillPaint.setColor(tintColor);
                fillPaint.setAlpha((Color.alpha(tintColor)*alpha)/255);
                fillPaint.setColorFilter(colorFilter);
                canvas.drawPath(fillPath,fillPaint);
                return;
            }
            if(Color.alpha(fillColor)>0){
                fillPaint.setColor(fillColor);
                fillPaint.setAlpha((Color.alpha(fillColor)*alpha)/255);
                fillPaint.setColorFilter(cf);
                canvas.drawPath(fillPath,fillPaint);
            }
            if(strokePaint!=null&&strokePath!=null&&Color.alpha(strokeColor)>0){
                strokePaint.setColor(strokeColor);
                strokePaint.setAlpha((Color.alpha(strokeColor)*alpha)/255);
                strokePaint.setColorFilter(cf);
                canvas.drawPath(strokePath,strokePaint);
            }
        }

        @Override public void setAlpha(int alpha){this.alpha=Math.max(0,Math.min(255,alpha));invalidateSelf();}
        @Override public void setColorFilter(ColorFilter colorFilter){this.colorFilter=colorFilter;invalidateSelf();}
        @Override public void setTintList(ColorStateList tint){
            this.tintList=tint;
            updateTintFilter();
            invalidateSelf();
        }
        @Override public void setTintMode(PorterDuff.Mode tintMode){
            this.tintMode=tintMode==null?PorterDuff.Mode.SRC_IN:tintMode;
            updateTintFilter();
            invalidateSelf();
        }
        @Override protected boolean onStateChange(int[] state){
            if(tintList!=null){updateTintFilter();invalidateSelf();return true;}
            return false;
        }
        @Override public boolean isStateful(){return tintList!=null&&tintList.isStateful();}
        private void updateTintFilter(){
            if(tintList==null){tintFilter=null;return;}
            tintFilter=new PorterDuffColorFilter(tintList.getColorForState(getState(),tintList.getDefaultColor()),tintMode);
        }

        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}

        /**
         * Round-rect outline keeps View.setClipToOutline(true) hardware-clippable across API 23–35
         * (custom convex Path outlines report canClip()==false on older Android versions).
         */
        @Override public void getOutline(Outline outline){
            Rect b=getBounds();
            if(b.isEmpty())return;
            float maxR=Math.min(b.width()*0.5f,topOnly?b.height():b.height()*0.5f);
            float r=Math.min(radiusPx,maxR);
            if(topOnly)outline.setRoundRect(b.left,b.top,b.right,b.bottom+(int)Math.ceil(r),r);
            else outline.setRoundRect(b,r);
            outline.setAlpha((Color.alpha(fillColor)/255f)*(alpha/255f));
        }

        @Override public ConstantState getConstantState(){
            return new ConstantState(){
                @Override public Drawable newDrawable(){return new SquircleDrawable(fillColor,radiusPx,strokeColor,strokeWidthPx,topOnly,smooth);}
                @Override public int getChangingConfigurations(){return 0;}
            };
        }

        private static void buildPath(Path path,float l,float t,float r,float b,float radius,boolean topOnly,boolean smooth,RectF arc){
            path.reset();
            float w=r-l,h=b-t;
            if(w<=0f||h<=0f)return;
            if(radius<=0.5f){path.addRect(l,t,r,b,Path.Direction.CW);return;}

            float maxY=topOnly?h:(h*0.5f);
            float m=Math.min(w*0.5f,maxY);
            float cr=Math.min(radius,m);
            float s=smooth?Math.min(SMOOTHING,Math.max(0f,(m/cr)-1f)):0f;

            if(s<=0.01f){
                arc.set(l,t,r,b);
                if(topOnly)path.addRoundRect(arc,new float[]{cr,cr,cr,cr,0,0,0,0},Path.Direction.CW);
                else path.addRoundRect(arc,cr,cr,Path.Direction.CW);
                return;
            }

            // Exact G2 corner transition: straight edge (kappa=0) -> cubic lead-in -> circular arc (kappa=1/cr) -> cubic lead-out.
            double beta=Math.toRadians(45.0*s);
            float sinB=(float)Math.sin(beta);
            float cosB=(float)Math.cos(beta);
            float x1=cr*(1f-sinB);
            float y1=cr*(1f-cosB);
            float l2=y1/sinB;
            float x2=x1+l2*cosB;
            float d12=1.5f*l2*l2/(cr*sinB);
            float xP1=x2+d12;
            float p=(1f+s)*cr;
            float arcOffset=45f*s;
            float sweep=90f*(1f-s);

            // Top edge -> Top-Right corner
            path.moveTo(l+p,t);
            path.lineTo(r-p,t);
            path.cubicTo(r-xP1,t,r-x2,t,r-x1,t+y1);
            arc.set(r-2f*cr,t,r,t+2f*cr);
            path.arcTo(arc,-90f+arcOffset,sweep,false);
            path.cubicTo(r,t+x2,r,t+xP1,r,t+p);

            // Right edge -> Bottom-Right corner -> Bottom edge -> Bottom-Left corner
            if(topOnly){
                path.lineTo(r,b);
                path.lineTo(l,b);
            }else{
                path.lineTo(r,b-p);
                path.cubicTo(r,b-xP1,r,b-x2,r-y1,b-x1);
                arc.set(r-2f*cr,b-2f*cr,r,b);
                path.arcTo(arc,arcOffset,sweep,false);
                path.cubicTo(r-x2,b,r-xP1,b,r-p,b);

                path.lineTo(l+p,b);
                path.cubicTo(l+xP1,b,l+x2,b,l+x1,b-y1);
                arc.set(l,b-2f*cr,l+2f*cr,b);
                path.arcTo(arc,90f+arcOffset,sweep,false);
                path.cubicTo(l,b-x2,l,b-xP1,l,b-p);
            }

            // Left edge -> Top-Left corner
            path.lineTo(l,t+p);
            path.cubicTo(l,t+xP1,l,t+x2,l+y1,t+x1);
            arc.set(l,t,l+2f*cr,t+2f*cr);
            path.arcTo(arc,180f+arcOffset,sweep,false);
            path.cubicTo(l+x2,t,l+xP1,t,l+p,t);
            path.close();
        }
    }
}
