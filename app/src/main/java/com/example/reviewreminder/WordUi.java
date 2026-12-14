package com.example.reviewreminder;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

/**
 * Shared component kit for the "Paper & Ink" language. Every screen builds from these parts so
 * spacing, type, colour and press feedback stay identical everywhere.
 *
 * Page anatomy (from {@link #start}):
 *   top bar (back · title · optional trailing icon)
 *   scrolling {@link #body}
 *   optional pinned {@link #footer} for the page's primary action
 */
final class WordUi {
    final Activity a;
    /** Scrolling page content. */
    LinearLayout body;
    /** Pinned bottom action area; hidden until something is added. */
    LinearLayout footer;
    /** Top bar title (may be updated in place). */
    TextView barTitle;
    LinearLayout bar;
    ScrollView scroll;
    FrameLayout frame;

    WordUi(Activity a){this.a=a;}
    int dp(float n){return Theme.dp(a,n);}
    Drawable bg(int color,int r){return Theme.shape(a,color,r);}

    // ── Text ──────────────────────────────────────────────────────────────────
    TextView text(String value,int size,int color){TextView t=new TextView(a);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Theme.REGULAR);t.setLineSpacing(0,1.2f);return t;}
    /** Text with a named role from {@link Theme#style}: Theme.T_TITLE, T_BODY, T_CAPTION … */
    TextView type(String value,int role){TextView t=new TextView(a);t.setText(value);return Theme.style(t,role);}
    LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void gap(LinearLayout l,int n){l.addView(new View(a),new LinearLayout.LayoutParams(1,dp(n)));}
    static LinearLayout.LayoutParams lp(){return new LinearLayout.LayoutParams(-1,-2);}
    static LinearLayout.LayoutParams weight(){return new LinearLayout.LayoutParams(0,-2,1);}
    LinearLayout.LayoutParams lpMargin(int top,int bottom){LinearLayout.LayoutParams p=lp();p.topMargin=dp(top);p.bottomMargin=dp(bottom);return p;}

    // ── Page ──────────────────────────────────────────────────────────────────
    void start(String title){start(title,R.drawable.ic_arrow_left,"返回",0,null,null);}
    /** Back-arrow page with a trailing icon action (e.g. ⋯ more). */
    void start(String title,int trailingIcon,String trailingDescription,View.OnClickListener trailing){start(title,R.drawable.ic_arrow_left,"返回",trailingIcon,trailingDescription,trailing);}
    /** Immersive study flow page (review, spelling, quiz, writing): shared modal chrome & body inset. */
    void startModal(String title){startModal(title,0,null,null);}
    void startModal(String title,int trailingIcon,String trailingDescription,View.OnClickListener trailing){
        start(title,0,null,trailingIcon,trailingDescription,trailing);
        if(barTitle!=null){
            barTitle.setTextSize(Theme.CALLOUT_SIZE);
            barTitle.setTypeface(Theme.MEDIUM);
            barTitle.setTextColor(Theme.INK_2);
            Theme.tnum(barTitle);
        }
        if(body!=null)body.setPadding(dp(Theme.PAGE_PAD),dp(Theme.SPACE_2),dp(Theme.PAGE_PAD),dp(Theme.SPACE_24));
    }

    void start(String title,int leadingIcon,String leadingDescription,int trailingIcon,String trailingDescription,View.OnClickListener trailing){
        LinearLayout screen=col();screen.setBackgroundColor(Theme.BG);
        bar=pageChrome(title,leadingIcon,leadingDescription,trailingIcon,trailingDescription,trailing);
        screen.addView(bar);
        scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        body=new Column(a);body.setPadding(dp(Theme.PAGE_PAD),dp(Theme.SPACE_8),dp(Theme.PAGE_PAD),dp(Theme.SPACE_32));
        scroll.addView(body);
        // Hairline under the bar appears only once content scrolls beneath it.
        View shadow=new View(a);shadow.setBackgroundColor(Theme.HAIRLINE);shadow.setAlpha(0);
        frame=new FrameLayout(a);frame.addView(scroll,new FrameLayout.LayoutParams(-1,-1));frame.addView(shadow,new FrameLayout.LayoutParams(-1,Math.max(1,dp(.75f))));
        scroll.getViewTreeObserver().addOnScrollChangedListener(()->shadow.setAlpha(Math.min(1f,scroll.getScrollY()/(float)dp(12))));
        screen.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        footer=new Column(a);footer.setPadding(dp(Theme.PAGE_PAD),dp(Theme.SPACE_12),dp(Theme.PAGE_PAD),dp(Theme.SPACE_16));footer.setBackgroundColor(Theme.BG);footer.setVisibility(View.GONE);
        screen.addView(footer,lp());
        a.setContentView(screen);
        systemBars(a);
    }

    /** Pins views to the bottom of the page (primary actions stay reachable while content scrolls). */
    void pin(View... views){
        footer.removeAllViews();
        for(int i=0;i<views.length;i++){if(i>0)gap(footer,Theme.SPACE_8);footer.addView(views[i],lp());}
        footer.setVisibility(views.length==0?View.GONE:View.VISIBLE);
        Notice.setBottomOffset(a,views.length==0?0:Theme.BUTTON_HEIGHT+Theme.SPACE_32);
        armFooter();
    }
    /** Two actions side by side in the footer: secondary left, primary right. */
    void pinPair(View secondary,View primary){
        footer.removeAllViews();LinearLayout r=row();
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,-2,1);l.rightMargin=dp(Theme.SPACE_8);r.addView(secondary,l);
        r.addView(primary,new LinearLayout.LayoutParams(0,-2,1.4f));footer.addView(r,lp());footer.setVisibility(View.VISIBLE);
        Notice.setBottomOffset(a,Theme.BUTTON_HEIGHT+Theme.SPACE_32);
        armFooter();
    }
    /**
     * Freshly swapped footer actions ignore touches for one enter beat, so a quick double tap on
     * “显示答案” / “检查拼写” / “跳过” cannot land on the next step's buttons (and grade a card the
     * user never saw). Applies even with motion off — it guards data, not animation.
     */
    private void armFooter(){if(footer instanceof Column)((Column)footer).arm(Theme.ENTER_MS+40);}

    void systemBars(){systemBars(a);}

    static void systemBars(Activity a){
        android.view.Window w=a.getWindow();
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Theme.BG);
        w.setNavigationBarColor(Theme.BG);
        int flags=Theme.DARK?0:(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(android.os.Build.VERSION.SDK_INT>=26?0x10:0));
        View decor=w.getDecorView();
        decor.setSystemUiVisibility(flags);
        // Keep our own curated light & dark palettes from being double-inverted by OEM force-dark.
        if(android.os.Build.VERSION.SDK_INT>=29)decor.setForceDarkAllowed(false);
    }

    /** Edge-to-edge transparent system bars with icon contrast matched to the underlying surface. */
    static void edgeToEdgeSystemBars(Activity a,boolean darkSurface){
        android.view.Window w=a.getWindow();
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if(android.os.Build.VERSION.SDK_INT>=29){
            w.setNavigationBarContrastEnforced(false);
        }
        int flags=View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            |View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            |View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if(!darkSurface){
            flags|=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if(android.os.Build.VERSION.SDK_INT>=26)flags|=0x10;
        }
        View decor=w.getDecorView();
        decor.setSystemUiVisibility(flags);
        if(android.os.Build.VERSION.SDK_INT>=29)decor.setForceDarkAllowed(false);
    }

    LinearLayout pageChrome(String title){return pageChrome(title,R.drawable.ic_arrow_left,"返回",0,null,null);}
    LinearLayout pageChrome(String title,int leadingIcon,String leadingDescription,int trailingIcon,String trailingDescription,View.OnClickListener trailing){
        LinearLayout header=row();header.setMinimumHeight(dp(Theme.TOP_BAR));
        header.setPadding(dp(leadingIcon==0?Theme.PAGE_PAD:Theme.SPACE_4),dp(Theme.SPACE_4),dp(Theme.SPACE_4),dp(Theme.SPACE_4));
        if(leadingIcon!=0){
            header.addView(iconButton(leadingIcon,leadingDescription,v->a.onBackPressed()),new LinearLayout.LayoutParams(dp(Theme.TOUCH),dp(Theme.TOUCH)));
        }
        barTitle=type(title==null?"":title,Theme.T_HEADLINE);barTitle.setSingleLine(true);barTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams heading=new LinearLayout.LayoutParams(0,-2,1);
        heading.leftMargin=dp(leadingIcon==0?0:Theme.SPACE_4);
        header.addView(barTitle,heading);
        if(trailingIcon!=0)header.addView(iconButton(trailingIcon,trailingDescription,trailing),new LinearLayout.LayoutParams(dp(Theme.TOUCH),dp(Theme.TOUCH)));
        else header.addView(new View(a),new LinearLayout.LayoutParams(dp(Theme.SPACE_12),1));
        return header;
    }

    /** Large page title shown at the top of a page body (for root-level pages). */
    TextView largeTitle(LinearLayout parent,String title,String subtitle){
        if(subtitle!=null&&!subtitle.isEmpty()){TextView s=type(subtitle,Theme.T_CAPTION);s.setTextColor(Theme.INK_2);parent.addView(s);gap(parent,Theme.SPACE_4);}
        TextView t=type(title,Theme.T_DISPLAY);parent.addView(t);return t;
    }

    // ── Sections & surfaces ──────────────────────────────────────────────────
    /** Small section heading above a group; optional trailing caption on the right. */
    LinearLayout section(LinearLayout parent,String label,String trailing){
        LinearLayout r=row();r.setPadding(dp(Theme.SPACE_4),dp(Theme.SPACE_24),dp(Theme.SPACE_4),dp(Theme.SPACE_8));
        TextView t=Theme.tnum(type(label,Theme.T_LABEL));t.setTextSize(Theme.CALLOUT_SIZE);t.setTextColor(Theme.INK_2);r.addView(t,weight());
        if(trailing!=null&&!trailing.isEmpty()){TextView tr=Theme.tnum(type(trailing,Theme.T_CAPTION));tr.setTextColor(Theme.INK_2);r.addView(tr);}
        parent.addView(r,lp());return r;
    }

    TextView sectionLabel(String label){TextView t=type(label,Theme.T_LABEL);t.setTextSize(Theme.CALLOUT_SIZE);t.setTextColor(Theme.INK_2);return t;}

    /** Footnote under a group — explains, never shouts. */
    TextView note(LinearLayout parent,String value){TextView t=type(value,Theme.T_CAPTION);t.setPadding(dp(Theme.SPACE_4),dp(Theme.SPACE_8),dp(Theme.SPACE_4),0);parent.addView(t,lp());return t;}

    /** White surface with soft corners and no border/shadow; content padded. */
    LinearLayout card(){
        LinearLayout card=col();
        card.setPadding(dp(Theme.SPACE_20),dp(Theme.SPACE_20),dp(Theme.SPACE_20),dp(Theme.SPACE_20));
        card.setBackground(Theme.shape(a,Theme.SURFACE,Theme.RADIUS_CARD));
        card.setElevation(0);
        return card;
    }

    /** Inset grouped list container (rows added with {@link #item} get hairline dividers automatically). */
    LinearLayout group(){LinearLayout g=col();g.setBackground(Theme.shape(a,Theme.SURFACE,Theme.RADIUS_GROUP));g.setClipToOutline(true);return g;}

    /** Adds a hairline divider if the group already has rows; inset to align with the text column. */
    void divide(LinearLayout group,int insetDp){
        if(group.getChildCount()==0)return;
        View d=new View(a);d.setBackgroundColor(Theme.HAIRLINE);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,Math.max(1,dp(.75f)));p.leftMargin=dp(insetDp);group.addView(d,p);
    }

    /**
     * A list row: [icon] title / subtitle … trailing [›]. Clickable rows get ripple + press.
     * Returns the row so callers can add extra trailing views.
     */
    LinearLayout item(LinearLayout group,int icon,String title,String subtitle,String trailing,boolean chevron,View.OnClickListener click){
        divide(group,icon!=0?Theme.ROW_PAD+Theme.ICON+Theme.SPACE_16:Theme.ROW_PAD);
        LinearLayout r=row();r.setMinimumHeight(dp(Theme.ROW_HEIGHT));r.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_12),dp(chevron?Theme.SPACE_12:Theme.ROW_PAD),dp(Theme.SPACE_12));
        if(icon!=0){ImageView i=icon(icon,Theme.INK_2);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(Theme.ICON),dp(Theme.ICON));ip.rightMargin=dp(Theme.SPACE_16);r.addView(i,ip);}
        LinearLayout copy=col();TextView t=type(title,Theme.T_BODY);t.setTypeface(Theme.MEDIUM);t.setMaxLines(2);t.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(t);
        if(subtitle!=null&&!subtitle.isEmpty()){TextView s=Theme.tnum(type(subtitle,Theme.T_CAPTION));s.setTextColor(Theme.INK_2);LinearLayout.LayoutParams sp=lp();sp.topMargin=dp(2);copy.addView(s,sp);}
        r.addView(copy,weight());
        if(trailing!=null&&!trailing.isEmpty()){TextView tr=Theme.tnum(type(trailing,Theme.T_CALLOUT));tr.setTextColor(Theme.INK_2);tr.setMaxLines(1);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-2,-2);tp.leftMargin=dp(Theme.SPACE_12);r.addView(tr,tp);}
        if(chevron){ImageView c=icon(R.drawable.ic_chevron_right,Theme.INK_3);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(Theme.ICON_SMALL),dp(Theme.ICON_SMALL));cp.leftMargin=dp(Theme.SPACE_4);r.addView(c,cp);}
        if(click!=null){r.setClickable(true);r.setFocusable(true);r.setOnClickListener(click);Theme.applyRipple(r,null,Theme.RIPPLE_LIGHT);Motion.press(r,.985f);}
        group.addView(r,lp());return r;
    }

    /**
     * A switch row inside a group. The Switch itself carries the label (and an optional smaller
     * second line) so it stays one accessible, tappable target.
     */
    Switch switchRow(LinearLayout group,String label,String detail,boolean checked){
        divide(group,Theme.ROW_PAD);
        Switch s=new Switch(a);
        boolean hasDetail=detail!=null&&!detail.isEmpty();
        // Row titles are medium everywhere (same as item()); the optional detail stays regular caption.
        SpannableString text=new SpannableString(hasDetail?label+"\n"+detail:label);
        text.setSpan(new android.text.style.TypefaceSpan("sans-serif-medium"),0,label.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if(hasDetail){
            int st=label.length()+1;
            text.setSpan(new AbsoluteSizeSpan(Theme.CAPTION_SIZE,true),st,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new ForegroundColorSpan(Theme.INK_2),st,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        s.setText(text);s.setTextSize(Theme.BODY_SIZE);s.setTextColor(Theme.INK);s.setTypeface(Theme.REGULAR);s.setLineSpacing(dp(2),1f);
        s.setMinHeight(dp(Theme.ROW_HEIGHT));s.setMinimumHeight(dp(Theme.ROW_HEIGHT));s.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_12),dp(Theme.ROW_PAD),dp(Theme.SPACE_12));
        s.setSwitchPadding(dp(Theme.SPACE_16));s.setChecked(checked);
        Theme.applyRipple(s,null,Theme.RIPPLE_LIGHT);
        s.setOnCheckedChangeListener((b,on)->Feedback.tick(b));
        s.setOnTouchListener(Feedback::touch);
        group.addView(s,lp());return s;
    }

    /** Switch row outside a group (wraps itself in a one-row group). */
    Switch switchRow(String label,String detail,boolean checked){LinearLayout g=group();Switch s=switchRow(g,label,detail,checked);body.addView(g,lp());gap(body,Theme.SPACE_8);return s;}

    // ── Selection controls ──────────────────────────────────────────────────
    /**
     * Roomy single-choice row for a {@link RadioGroup}: white with a hairline, pine-tinted with a
     * filled check when chosen. Optional {@code detail} becomes a smaller second line.
     */
    RadioButton choice(String label,String detail,int id){
        RadioButton r=new RadioButton(a);
        r.setId(id);
        boolean hasDetail=detail!=null&&!detail.isEmpty();
        if(hasDetail){
            SpannableString text=new SpannableString(label+"\n"+detail);int st=label.length()+1;
            text.setSpan(new AbsoluteSizeSpan(Theme.CAPTION_SIZE,true),st,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new ForegroundColorSpan(Theme.INK_2),st,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            r.setText(text);r.setLineSpacing(dp(2),1f);
        }else r.setText(label);
        r.setTextSize(16);
        r.setTypeface(Theme.REGULAR);
        r.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{Theme.ACCENT_TEXT,Theme.INK}));
        r.setButtonDrawable(null);
        r.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        int minHeight=dp(hasDetail?64:Theme.ROW_HEIGHT);r.setMinHeight(minHeight);r.setMinimumHeight(minHeight);
        r.setPadding(dp(Theme.ROW_PAD),dp(Theme.SPACE_12),dp(Theme.ROW_PAD),dp(Theme.SPACE_12));

        int size=dp(20);
        GradientDrawable ring=Theme.oval(Color.TRANSPARENT);
        ring.setStroke(Math.max(1,dp(1.5f)),Theme.alpha(Theme.INK_3,.7f));
        Drawable tick=a.getDrawable(R.drawable.ic_check).mutate();tick.setTint(Theme.ON_PRIMARY);
        LayerDrawable filled=new LayerDrawable(new Drawable[]{Theme.oval(Theme.PRIMARY),tick});
        int inset=dp(4);filled.setLayerInset(1,inset,inset,inset,inset);
        StateListDrawable mark=new StateListDrawable();
        mark.addState(new int[]{android.R.attr.state_checked},filled);
        mark.addState(new int[]{},ring);
        mark.setBounds(0,0,size,size);
        r.setCompoundDrawablesRelative(null,null,mark,null);
        r.setCompoundDrawablePadding(dp(Theme.SPACE_12));

        StateListDrawable bg=new StateListDrawable();
        bg.setEnterFadeDuration(Theme.PRESS_MS);bg.setExitFadeDuration(Theme.PRESS_MS);
        bg.addState(new int[]{android.R.attr.state_checked},Theme.shape(a,Theme.PRIMARY_SOFT,Theme.RADIUS_BUTTON));
        bg.addState(new int[]{},Theme.shape(a,Theme.SURFACE,Theme.RADIUS_BUTTON,Theme.HAIRLINE,1));
        Theme.applyRipple(r,bg,Theme.RIPPLE_ACCENT);
        // The chosen row reads medium. RadioGroup tracks checks through a hidden widget listener,
        // so this public listener does not interfere with it.
        r.setOnCheckedChangeListener((b,on)->b.setTypeface(on?Theme.MEDIUM:Theme.REGULAR));
        Motion.press(r,.985f);
        return r;
    }

    /** Quiet checkbox: a small rounded square on the content edge, pine with a white check when on. */
    CheckBox check(String label,boolean checked){
        CheckBox c=new CheckBox(a);
        c.setText(label);
        c.setButtonDrawable(null);
        int size=dp(20);
        Drawable box=Theme.shape(a,Color.TRANSPARENT,5,Theme.alpha(Theme.INK_3,.7f),1.5f);
        Drawable tick=a.getDrawable(R.drawable.ic_check).mutate();tick.setTint(Theme.ON_PRIMARY);
        LayerDrawable filled=new LayerDrawable(new Drawable[]{Theme.shape(a,Theme.PRIMARY,5),tick});
        int inset=dp(3);filled.setLayerInset(1,inset,inset,inset,inset);
        StateListDrawable mark=new StateListDrawable();
        mark.setEnterFadeDuration(Theme.PRESS_MS/2);mark.setExitFadeDuration(Theme.PRESS_MS/2);
        mark.addState(new int[]{android.R.attr.state_checked},filled);
        mark.addState(new int[]{},box);
        mark.setBounds(0,0,size,size);
        c.setCompoundDrawablesRelative(mark,null,null,null);
        c.setCompoundDrawablePadding(dp(Theme.SPACE_12));
        c.setPadding(0,0,0,0);
        c.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        c.setTextSize(Theme.CALLOUT_SIZE);c.setTextColor(Theme.INK_2);c.setTypeface(Theme.REGULAR);
        c.setMinHeight(dp(Theme.TOUCH));c.setMinimumHeight(dp(Theme.TOUCH));
        c.setChecked(checked);
        c.setOnCheckedChangeListener((b,on)->Feedback.tick(b));
        Theme.applyRipple(c,null,Theme.RIPPLE_LIGHT);
        Motion.press(c,.985f);
        return c;
    }

    // ── Buttons (4-tier unified hierarchy; all interactive targets ≥48dp) ────
    // Tier 1: primaryButton / dangerButton — filled accent or terracotta (at most 1 primary per screen)
    // Tier 2: tonalButton / actionPill     — soft accent fill + high-contrast accent ink
    // Tier 3: secondaryButton / ghostButton / quietActionPill — neutral sunk or hairline surface
    // Tier 4: textButton / dangerTextButton — transparent 48dp text action
    /** Backward-compatible: primary=true → filled; false → quiet secondary. */
    Button button(String title,boolean primary,View.OnClickListener action){return primary?primaryButton(title,action):secondaryButton(title,action);}

    Button primaryButton(String title,View.OnClickListener action){return styled(title,Theme.PRIMARY,Theme.ON_PRIMARY,Theme.RIPPLE_DARK,0,action);}
    Button primaryButton(String title,int icon,View.OnClickListener action){return styled(title,Theme.PRIMARY,Theme.ON_PRIMARY,Theme.RIPPLE_DARK,icon,action);}
    /** Quiet filled button on paper (sunk fill, ink text). */
    Button secondaryButton(String title,View.OnClickListener action){return styled(title,Theme.SUNK,Theme.INK,Theme.RIPPLE_LIGHT,0,action);}
    Button secondaryButton(String title,int icon,View.OnClickListener action){return styled(title,Theme.SUNK,Theme.INK,Theme.RIPPLE_LIGHT,icon,action);}
    /** Accent-tinted button for positive secondary actions. */
    Button tonalButton(String title,View.OnClickListener action){return tonalButton(title,0,action);}
    Button tonalButton(String title,int icon,View.OnClickListener action){return styled(title,Theme.PRIMARY_SOFT,Theme.ACCENT_TEXT,Theme.RIPPLE_ACCENT,icon,action);}
    /** Outline button for use on card surfaces. */
    Button ghostButton(String title,View.OnClickListener action){
        Button b=styled(title,Theme.SURFACE,Theme.INK,Theme.RIPPLE_LIGHT,0,action);
        Theme.applyRipple(b,Theme.shape(a,Theme.SURFACE,Theme.RADIUS_BUTTON,Theme.HAIRLINE,1),Theme.RIPPLE_LIGHT);
        return b;
    }
    /** Destructive confirmation (filled terracotta). */
    Button dangerButton(String title,View.OnClickListener action){return styled(title,Theme.DANGER,Theme.ON_PRIMARY,Theme.RIPPLE_DARK,0,action);}

    Button textButton(String title,View.OnClickListener action){
        Button b=new Btn(a);
        b.setText(title);b.setAllCaps(false);b.setTextSize(Theme.BODY_SIZE);b.setTextColor(Theme.ACCENT_TEXT);b.setTypeface(Theme.MEDIUM);
        b.setMinHeight(dp(Theme.TOUCH));b.setMinimumHeight(dp(Theme.TOUCH));b.setMinWidth(dp(Theme.TOUCH));b.setMinimumWidth(dp(Theme.TOUCH));
        b.setPadding(dp(Theme.SPACE_12),0,dp(Theme.SPACE_12),0);
        b.setBackground(Theme.shape(a,Color.TRANSPARENT,Theme.RADIUS_CHIP));Theme.applyRipple(b,b.getBackground(),Theme.RIPPLE_ACCENT);
        b.setStateListAnimator(null);b.setElevation(0);
        b.setOnClickListener(action);Motion.press(b,.96f);return b;
    }
    Button dangerTextButton(String title,View.OnClickListener action){Button b=textButton(title,action);b.setTextColor(Theme.DANGER);Theme.applyRipple(b,Theme.shape(a,Color.TRANSPARENT,Theme.RADIUS_CHIP),Theme.RIPPLE_DANGER);return b;}

    /** Compact tonal pill (36dp visual surface inside a full 48dp touch target). */
    Button pill(String title,int icon,View.OnClickListener action){return actionPill(title,icon,action);}
    /** Neutral pill (36dp visual surface inside a full 48dp touch target). */
    Button quietPill(String title,int icon,View.OnClickListener action){return quietActionPill(title,icon,action);}
    /**
     * Compact 36dp visual tonal pill with a full 48dp touch height (via vertical background inset).
     * Use WRAP_CONTENT height in layout params so the 48dp touch target stays intact.
     */
    Button actionPill(String title,int icon,View.OnClickListener action){
        Button b=styled(title,Theme.PRIMARY_SOFT,Theme.ACCENT_TEXT,Theme.RIPPLE_ACCENT,icon,action);
        b.setTextSize(Theme.CALLOUT_SIZE);
        b.setMinHeight(dp(Theme.TOUCH));b.setMinimumHeight(dp(Theme.TOUCH));
        b.setPadding(dp(Theme.SPACE_12),0,dp(icon==0?Theme.SPACE_12:Theme.SPACE_16),0);
        int inset=dp((Theme.TOUCH-Theme.BUTTON_SMALL)/2f);
        Theme.applyInsetRipple(b,Theme.shape(a,Theme.PRIMARY_SOFT,Theme.BUTTON_SMALL/2f),Theme.RIPPLE_ACCENT,0,inset);
        if(icon!=0)setIcon(b,icon,Theme.ACCENT_TEXT,16);
        return b;
    }
    /** Compact 36dp visual neutral pill with a full 48dp touch height (via vertical background inset). */
    Button quietActionPill(String title,int icon,View.OnClickListener action){
        Button b=actionPill(title,icon,action);
        b.setTextColor(Theme.INK);
        int inset=dp((Theme.TOUCH-Theme.BUTTON_SMALL)/2f);
        Theme.applyInsetRipple(b,Theme.shape(a,Theme.SUNK,Theme.BUTTON_SMALL/2f),Theme.RIPPLE_LIGHT,0,inset);
        if(icon!=0)setIcon(b,icon,Theme.INK_2,16);
        return b;
    }

    /**
     * Interactive filter chip with a full 48dp touch height and sleek 34dp visual pill (7dp vertical
     * background inset), preventing sub-48dp hit targets in horizontal filter bars.
     */
    TextView touchChip(String value,boolean selected,int fill,int fg,int strokeColor){
        TextView t=Theme.tnum(type(value,Theme.T_CAPTION));
        t.setTextColor(fg);
        t.setTypeface(Theme.MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(Theme.TOUCH));
        t.setMinimumHeight(dp(Theme.TOUCH));
        t.setPadding(dp(12),0,dp(12),0);
        t.setClickable(true);
        t.setFocusable(true);
        Drawable bg=strokeColor!=0?Theme.shape(a,fill,Theme.RADIUS_CHIP,strokeColor,1):Theme.shape(a,fill,Theme.RADIUS_CHIP);
        Theme.applyInsetRipple(t,bg,selected?Theme.RIPPLE_DARK:Theme.RIPPLE_LIGHT,0,dp(7));
        Motion.press(t,.95f);
        return t;
    }

    private Button styled(String title,int fill,int fg,int ripple,int icon,View.OnClickListener action){
        Button b=new Btn(a);
        b.setText(title);b.setAllCaps(false);b.setTextSize(16);b.setTextColor(fg);b.setTypeface(Theme.MEDIUM);
        b.setGravity(Gravity.CENTER);b.setMaxLines(1);b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setPadding(dp(Theme.SPACE_20),0,dp(Theme.SPACE_20),0);
        b.setMinHeight(dp(Theme.BUTTON_HEIGHT));b.setMinimumHeight(dp(Theme.BUTTON_HEIGHT));b.setMinWidth(0);b.setMinimumWidth(0);
        Theme.applyRipple(b,Theme.shape(a,fill,Theme.RADIUS_BUTTON),ripple);
        b.setStateListAnimator(null);b.setElevation(0);
        b.setOnClickListener(action);
        if(icon!=0)setIcon(b,icon,fg,Theme.ICON_SMALL);
        Motion.press(b);
        return b;
    }

    /** Adds a leading icon; {@link Btn} keeps icon+label centred as one unit. */
    void setIcon(TextView b,int icon,int color,int sizeDp){
        Drawable d=a.getDrawable(icon).mutate();d.setTint(color);int size=dp(sizeDp);d.setBounds(0,0,size,size);
        b.setCompoundDrawables(d,null,null,null);b.setCompoundDrawablePadding(dp(Theme.SPACE_8));
    }

    /** Disabled controls fade back instead of changing colour; resets any mid-press scale cleanly. */
    static void enable(View v,boolean on){
        if(!on){v.animate().cancel();v.setScaleX(1f);v.setScaleY(1f);}
        v.setEnabled(on);
        v.setAlpha(on?1f:.38f);
    }

    /**
     * Unified async button loading state: disables immediately to prevent duplicate submissions,
     * shows legible working alpha (0.62), resets any mid-press scale, and saves/restores the
     * original label and leading icon across updates (e.g. batch progress "批改中 (2/5)…").
     */
    static void setLoading(Button b,boolean loading){setLoading(b,loading,null,null);}
    static void setLoading(Button b,boolean loading,String loadingLabel){setLoading(b,loading,loadingLabel,null);}
    static void setLoading(Button b,boolean loading,String loadingLabel,String idleOverride){
        if(b==null)return;
        if(loading){
            if(!Boolean.TRUE.equals(b.getTag(R.id.btn_loading))){
                b.setTag(R.id.btn_idle_label,b.getText());
                Drawable[] ds=b.getCompoundDrawables();
                b.setTag(R.id.btn_idle_icon,ds[0]);
                b.setTag(R.id.btn_loading,Boolean.TRUE);
            }
            if(loadingLabel!=null)b.setText(loadingLabel);
            b.animate().cancel();
            b.setScaleX(1f);
            b.setScaleY(1f);
            b.setEnabled(false);
            b.setAlpha(.62f);
        }else{
            boolean wasLoading=Boolean.TRUE.equals(b.getTag(R.id.btn_loading));
            b.setTag(R.id.btn_loading,Boolean.FALSE);
            if(idleOverride!=null){
                b.setText(idleOverride);
            }else if(wasLoading){
                Object saved=b.getTag(R.id.btn_idle_label);
                if(saved instanceof CharSequence)b.setText((CharSequence)saved);
            }
            if(wasLoading){
                Object savedIcon=b.getTag(R.id.btn_idle_icon);
                Drawable[] ds=b.getCompoundDrawables();
                b.setCompoundDrawables(savedIcon instanceof Drawable?(Drawable)savedIcon:null,ds[1],ds[2],ds[3]);
            }
            enable(b,true);
        }
    }

    /**
     * Delays revealing a loading skeleton by {@link Theme#SKELETON_DELAY_MS} (200ms) so fast
     * responses or immediate errors (<200ms) never flash a placeholder frame.
     *
     * Invariants:
     * - {@link #cancel()} is idempotent and prevents the scheduled runnable from firing even if
     *   the Looper already dequeued it; call on result, error, user cancel, or onDestroy.
     * - {@link #shown()} tells callers whether the skeleton actually became visible so fast paths
     *   can skip redundant layout transitions.
     */
    static final class DelayedShow {
        private static final android.os.Handler MAIN=new android.os.Handler(android.os.Looper.getMainLooper());
        private Runnable pending;
        private boolean shown;

        void schedule(Runnable show){schedule(Theme.SKELETON_DELAY_MS,show);}
        void schedule(long delayMs,Runnable show){
            cancel();
            if(delayMs<=0L){
                shown=true;
                show.run();
                return;
            }
            Runnable task=new Runnable(){
                @Override public void run(){
                    if(pending!=this)return;
                    pending=null;
                    shown=true;
                    show.run();
                }
            };
            pending=task;
            MAIN.postDelayed(task,delayMs);
        }
        void cancel(){
            if(pending!=null){MAIN.removeCallbacks(pending);pending=null;}
            shown=false;
        }
        boolean shown(){return shown;}
    }

    /** Container + live-updatable stage text for static AI skeleton placeholders. */
    static final class SkeletonView {
        final View root;
        final TextView stage;
        SkeletonView(View root,TextView stage){this.root=root;this.stage=stage;}
    }

    /** Static proportional skeleton bar (no shimmer; reduced-motion identical). */
    View skeletonBar(float widthFraction,int heightDp,boolean strong){
        LinearLayout line=row();
        line.setWeightSum(1f);
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        View bar=new View(a);
        bar.setBackground(Theme.shape(a,strong?Theme.SKELETON_STRONG:Theme.SKELETON,Theme.RADIUS_SKELETON));
        float clamped=Math.max(.1f,Math.min(1f,widthFraction));
        line.addView(bar,new LinearLayout.LayoutParams(0,dp(heightDp),clamped));
        return line;
    }

    /** Fixed-dp static skeleton pill (verdict chip / badge placeholder). */
    View skeletonPill(int widthDp,int heightDp,int radiusDp,boolean strong){
        View v=new View(a);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.setBackground(Theme.shape(a,strong?Theme.SKELETON_STRONG:Theme.SKELETON,radiusDp));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(widthDp),dp(heightDp)));
        return v;
    }

    /**
     * Static word-card skeleton rows matching the final proofread / list group layout.
     * Used by photo recognition, AI text organise, translation batch generation, and AI mind-map.
     */
    LinearLayout skeletonWordCardGroup(int count){
        LinearLayout g=group();
        g.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        float[] heads={.42f,.34f,.48f,.38f};
        float[] meanings={.84f,.72f,.88f,.76f};
        float[] subs={.58f,.66f,.52f,.60f};
        int rows=Math.max(1,count);
        for(int i=0;i<rows;i++){
            divide(g,Theme.ROW_PAD);
            LinearLayout r=col();
            r.setPadding(dp(Theme.ROW_PAD),dp(14),dp(Theme.ROW_PAD),dp(14));
            LinearLayout top=row();
            top.addView(skeletonBar(heads[i%heads.length],17,true),weight());
            View chip=skeletonPill(44,18,9,false);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(44),dp(18));
            cp.leftMargin=dp(Theme.SPACE_12);
            top.addView(chip,cp);
            r.addView(top,lp());
            r.addView(skeletonBar(meanings[i%meanings.length],13,false),lpMargin(Theme.SPACE_8,0));
            r.addView(skeletonBar(subs[i%subs.length],11,false),lpMargin(Theme.SPACE_6,0));
            g.addView(r,lp());
        }
        return g;
    }

    /**
     * Static grading-result skeleton card matching CreateActivity / TranslationActivity feedback
     * card dimensions so arriving AI feedback swaps in without layout shift.
     */
    SkeletonView skeletonGradeCard(String stageText,Runnable onCancel){
        LinearLayout c=card();
        LinearLayout top=row();
        TextView stage=type(stageText,Theme.T_CAPTION);
        stage.setTextColor(Theme.INK_2);
        stage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        top.addView(stage,weight());
        if(onCancel!=null){
            Button cancel=textButton("取消",v->onCancel.run());
            cancel.setTextColor(Theme.INK_2);
            Theme.applyRipple(cancel,cancel.getBackground(),Theme.RIPPLE_LIGHT);
            cancel.setMinHeight(dp(Theme.TOUCH));cancel.setMinimumHeight(dp(Theme.TOUCH));
            top.addView(cancel,new LinearLayout.LayoutParams(-2,-2));
        }
        c.addView(top,lp());
        c.addView(skeletonPill(56,22,11,true),lpMargin(Theme.SPACE_8,0));
        c.addView(skeletonBar(.96f,14,false),lpMargin(Theme.SPACE_12,0));
        c.addView(skeletonBar(.76f,14,false),lpMargin(Theme.SPACE_8,0));
        c.addView(skeletonPill(56,10,5,true),lpMargin(Theme.SPACE_20,0));
        c.addView(skeletonBar(.92f,16,false),lpMargin(Theme.SPACE_8,0));
        c.addView(skeletonBar(.64f,16,false),lpMargin(Theme.SPACE_8,0));
        c.addView(skeletonPill(42,10,5,true),lpMargin(Theme.SPACE_20,0));
        c.addView(skeletonBar(.82f,13,false),lpMargin(Theme.SPACE_8,0));
        return new SkeletonView(c,stage);
    }

    /**
     * Static Sheet skeleton matching AI analysis/roots/summary blocks or scenario essay paragraphs.
     */
    SkeletonView skeletonSheetContent(String stageText,int blocks,boolean essayStyle){
        LinearLayout box=col();
        box.setPadding(0,dp(Theme.SPACE_4),0,dp(Theme.SPACE_8));
        TextView stage=type(stageText,Theme.T_CALLOUT);
        stage.setTextColor(Theme.INK_2);
        stage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(stage,lp());
        if(essayStyle){
            box.addView(skeletonBar(.56f,18,true),lpMargin(Theme.SPACE_16,0));
            float[] lines={1f,.94f,.98f,.90f,.68f};
            for(int i=0;i<lines.length;i++){
                box.addView(skeletonBar(lines[i],14,false),lpMargin(i==0?Theme.SPACE_12:Theme.SPACE_8,0));
            }
        }else{
            int[] heads={56,48,44};
            float[] first={.96f,.90f,.94f};
            float[] second={.74f,.66f,.78f};
            int n=Math.max(1,blocks);
            for(int i=0;i<n;i++){
                box.addView(skeletonPill(heads[i%heads.length],10,5,true),lpMargin(Theme.SPACE_16,0));
                box.addView(skeletonBar(first[i%first.length],14,false),lpMargin(Theme.SPACE_8,0));
                box.addView(skeletonBar(second[i%second.length],14,false),lpMargin(Theme.SPACE_6,0));
            }
        }
        return new SkeletonView(box,stage);
    }

    /** Static overlay matching a 3-line sentence input so ExampleActivity AI fill never shifts layout. */
    SkeletonView skeletonExampleOverlay(String stageText){
        LinearLayout box=col();
        box.setPadding(dp(Theme.SPACE_16),dp(14),dp(Theme.SPACE_16),dp(14));
        box.setBackground(Theme.shape(a,Theme.SURFACE,Theme.RADIUS_FIELD,Theme.HAIRLINE,1));
        TextView stage=type(stageText,Theme.T_CAPTION);
        stage.setTextColor(Theme.INK_2);
        stage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(stage,lp());
        box.addView(skeletonBar(.92f,15,false),lpMargin(Theme.SPACE_12,0));
        box.addView(skeletonBar(.64f,15,false),lpMargin(Theme.SPACE_8,0));
        return new SkeletonView(box,stage);
    }

    /** 48dp borderless icon button with circular ripple. */
    ImageButton iconButton(int icon,String description,View.OnClickListener click){
        ImageButton b=new ImageButton(a);b.setImageResource(icon);b.setContentDescription(description);
        b.setImageTintList(ColorStateList.valueOf(Theme.INK));b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        b.setPadding(dp(13),dp(13),dp(13),dp(13));Theme.applyBorderlessRipple(b,Theme.RIPPLE_LIGHT);
        b.setOnClickListener(click);Motion.press(b,.92f);return b;
    }

    ImageView icon(int res,int color){ImageView i=new ImageView(a);i.setImageResource(res);i.setImageTintList(ColorStateList.valueOf(color));return i;}

    // ── Small parts ──────────────────────────────────────────────────────────
    ProgressBar progress(int percent){
        ProgressBar bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        int value=Math.max(0,Math.min(100,percent));
        bar.setProgressTintList(ColorStateList.valueOf(Theme.PRIMARY));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Theme.SUNK));
        bar.setProgress(value);
        bar.setContentDescription("学习进度 "+value+"%");
        return bar;
    }

    /** Status chip: compact, quiet label (e.g. “第 2 轮”, “已到期”). */
    TextView chip(String value,int fill,int fg){
        TextView t=Theme.tnum(type(value,Theme.T_CAPTION));t.setTextColor(fg);t.setTypeface(Theme.MEDIUM);
        t.setPadding(dp(Theme.SPACE_8),dp(3),dp(Theme.SPACE_8),dp(3));t.setBackground(Theme.shape(a,fill,Theme.RADIUS_CHIP));return t;
    }

    /** Inline banner for state the user should act on (warning) or know about (info). */
    LinearLayout banner(int icon,String message,boolean warning,View.OnClickListener click){
        LinearLayout b=row();b.setMinimumHeight(dp(Theme.TOUCH));b.setPadding(dp(Theme.SPACE_16),dp(Theme.SPACE_12),dp(Theme.SPACE_12),dp(Theme.SPACE_12));
        int fill=warning?Theme.WARN_SOFT:Theme.PRIMARY_SOFT,fg=warning?Theme.WARN:Theme.ACCENT_TEXT;
        b.setBackground(Theme.shape(a,fill,Theme.RADIUS_GROUP));
        if(icon!=0){ImageView i=icon(icon,fg);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(Theme.ICON_SMALL),dp(Theme.ICON_SMALL));ip.rightMargin=dp(Theme.SPACE_12);b.addView(i,ip);}
        TextView t=Theme.tnum(type(message,Theme.T_CALLOUT));t.setTextColor(fg);b.addView(t,weight());
        if(click!=null){ImageView c=icon(R.drawable.ic_chevron_right,fg);b.addView(c,new LinearLayout.LayoutParams(dp(Theme.ICON_SMALL),dp(Theme.ICON_SMALL)));b.setClickable(true);b.setOnClickListener(click);Theme.applyRipple(b,b.getBackground(),Theme.alpha(fg,.14f));Motion.press(b,.985f);}
        return b;
    }

    /** Calm empty state: icon in a soft circle, one line, one helper line, optional action. */
    LinearLayout empty(int icon,String title,String detail,String action,View.OnClickListener run){
        LinearLayout box=col();box.setGravity(Gravity.CENTER_HORIZONTAL);box.setPadding(dp(Theme.SPACE_24),dp(Theme.SPACE_32),dp(Theme.SPACE_24),dp(Theme.SPACE_24));
        box.setBackground(Theme.shape(a,Theme.SURFACE,Theme.RADIUS_CARD));
        if(icon!=0){FrameLayout halo=new FrameLayout(a);halo.setBackground(Theme.oval(Theme.PRIMARY_SOFT));ImageView i=icon(icon,Theme.ACCENT_TEXT);FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER);halo.addView(i,ip);box.addView(halo,new LinearLayout.LayoutParams(dp(52),dp(52)));gap(box,Theme.SPACE_16);}
        TextView h=type(title,Theme.T_HEADLINE);h.setGravity(Gravity.CENTER);box.addView(h);gap(box,Theme.SPACE_6);
        TextView d=type(detail,Theme.T_CALLOUT);d.setGravity(Gravity.CENTER);d.setTextColor(Theme.INK_2);box.addView(d);
        if(action!=null){
            gap(box,Theme.SPACE_16);
            Button btn=tonalButton(action,0,run);
            btn.setTextSize(Theme.CALLOUT_SIZE);
            btn.setMinHeight(dp(Theme.TOUCH));btn.setMinimumHeight(dp(Theme.TOUCH));
            btn.setPadding(dp(Theme.SPACE_20),0,dp(Theme.SPACE_20),0);
            Theme.applyRipple(btn,Theme.shape(a,Theme.PRIMARY_SOFT,Theme.TOUCH/2f),Theme.RIPPLE_ACCENT);
            box.addView(btn,new LinearLayout.LayoutParams(-2,-2));
        }
        return box;
    }

    /** Segmented control for 2–5 short, mutually exclusive options. */
    Segmented segmented(String[] labels,int selected,Segmented.OnPick change){Segmented s=new Segmented(a,labels,selected);s.setOnPick(change);return s;}

    /**
     * Task round progress indicator (DESIGN.md §5): uses StageDots for ≤10 rounds and switches to
     * ProgressLine + “第 X / N 轮” when custom schedules exceed 10 rounds so rows never overflow.
     */
    View stageProgress(int total,int done,boolean alert){
        int safeTotal=Math.max(1,total);
        int safeDone=Math.max(0,Math.min(done,safeTotal));
        if(safeTotal<=StageDots.MAX_DOTS)return new StageDots(a,safeTotal,safeDone,alert);
        LinearLayout bar=row();
        ProgressLine line=new ProgressLine(a);
        line.setMinimumWidth(dp(48));
        if(alert)line.color(Theme.DANGER);
        line.set(safeDone/(float)safeTotal,false);
        bar.addView(line,new LinearLayout.LayoutParams(0,-2,1));
        String label=safeDone>=safeTotal?("已完成 "+safeDone+" / "+safeTotal+" 轮"):("第 "+(safeDone+1)+" / "+safeTotal+" 轮");
        TextView count=Theme.tnum(type(label,Theme.T_CAPTION));
        count.setTextColor(alert?Theme.DANGER:Theme.INK_2);
        count.setTypeface(Theme.MEDIUM);
        count.setSingleLine(true);
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2);
        cp.leftMargin=dp(Theme.SPACE_12);
        bar.addView(count,cp);
        bar.setContentDescription("进度 "+safeDone+" / "+safeTotal);
        return bar;
    }

    /**
     * Canonical relative time copy shared across Home, Calendar, Plans and task Sheets:
     * 今天 22:00 · 明天 08:00 · 后天 09:00 · 昨天 21:00 · 周五 09:00 · 11月20日 · 2027年1月3日.
     */
    static String relativeTime(long time){
        java.util.Calendar todayCal=java.util.Calendar.getInstance();
        todayCal.set(java.util.Calendar.HOUR_OF_DAY,0);todayCal.set(java.util.Calendar.MINUTE,0);
        todayCal.set(java.util.Calendar.SECOND,0);todayCal.set(java.util.Calendar.MILLISECOND,0);
        java.util.Calendar targetCal=java.util.Calendar.getInstance();
        targetCal.setTimeInMillis(time);
        java.util.Calendar targetDay=(java.util.Calendar)targetCal.clone();
        targetDay.set(java.util.Calendar.HOUR_OF_DAY,0);targetDay.set(java.util.Calendar.MINUTE,0);
        targetDay.set(java.util.Calendar.SECOND,0);targetDay.set(java.util.Calendar.MILLISECOND,0);
        long diff=Math.round((targetDay.getTimeInMillis()-todayCal.getTimeInMillis())/86400000.0);
        String hm=new java.text.SimpleDateFormat("HH:mm",java.util.Locale.CHINA).format(new java.util.Date(time));
        if(diff==0)return "今天 "+hm;
        if(diff==1)return "明天 "+hm;
        if(diff==2)return "后天 "+hm;
        if(diff==-1)return "昨天 "+hm;
        if(diff>2&&diff<7){
            String[] weekdays={"周日","周一","周二","周三","周四","周五","周六"};
            return weekdays[targetCal.get(java.util.Calendar.DAY_OF_WEEK)-1]+" "+hm;
        }
        String pat=todayCal.get(java.util.Calendar.YEAR)==targetCal.get(java.util.Calendar.YEAR)?"M月d日":"yyyy年M月d日";
        return new java.text.SimpleDateFormat(pat,java.util.Locale.CHINA).format(new java.util.Date(time));
    }

    // ── Fields ────────────────────────────────────────────────────────────────
    /** Labelled field appended to {@link #body}. */
    EditText field(String label,String value,int lines){
        TextView l=type(label,Theme.T_CALLOUT);l.setTypeface(Theme.MEDIUM);l.setTextColor(Theme.INK_2);l.setPadding(dp(Theme.SPACE_4),0,0,0);
        body.addView(l);gap(body,Theme.SPACE_6);
        EditText e=input("",value);e.setMinLines(lines);e.setMaxLines(Math.max(4,lines));
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setGravity(lines>1?Gravity.TOP|Gravity.START:Gravity.CENTER_VERTICAL|Gravity.START);
        body.addView(e,lp());gap(body,Theme.SPACE_20);return e;
    }
    /** Standalone styled input (white fill, hairline, pine focus ring). */
    EditText input(String hint,String value){return input(a,hint,value);}
    static EditText input(Context c,String hint,String value){
        EditText e=new EditText(c);e.setText(value);e.setHint(hint);e.setTextSize(16);e.setTextColor(Theme.INK);e.setHintTextColor(Theme.INK_3);e.setTypeface(Theme.REGULAR);
        int p=Theme.dp(c,14);e.setPadding(p,Theme.dp(c,12),p,Theme.dp(c,12));e.setMinHeight(Theme.dp(c,Theme.BUTTON_HEIGHT));e.setMinimumHeight(Theme.dp(c,Theme.BUTTON_HEIGHT));
        e.setBackground(Theme.fieldBackground(c,Theme.SURFACE));e.setLineSpacing(0,1.2f);
        return e;
    }

    /** Inline field error caption placed beneath an input (hidden until validation fails). */
    static TextView fieldErrorView(Context c){
        TextView t=new TextView(c);
        Theme.style(t,Theme.T_CAPTION);
        t.setTextColor(Theme.DANGER);
        t.setPadding(Theme.dp(c,Theme.SPACE_4),Theme.dp(c,Theme.SPACE_6),Theme.dp(c,Theme.SPACE_4),0);
        t.setVisibility(View.GONE);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return t;
    }

    /**
     * Toggles inline error styling on a field (terracotta outline + caption + optional single shake).
     * Preserves field padding across background swaps so the input never shifts height.
     */
    static void setFieldError(EditText field,TextView errorView,String message,boolean shake){
        if(field==null)return;
        boolean err=message!=null&&!message.trim().isEmpty();
        int pl=field.getPaddingLeft(),pt=field.getPaddingTop(),pr=field.getPaddingRight(),pb=field.getPaddingBottom();
        field.setBackground(err?Theme.fieldErrorBackground(field.getContext(),Theme.SURFACE):Theme.fieldBackground(field.getContext(),Theme.SURFACE));
        field.setPadding(pl,pt,pr,pb);
        if(errorView!=null){
            if(err){
                errorView.setText(message);
                if(errorView.getVisibility()!=View.VISIBLE){
                    errorView.setVisibility(View.VISIBLE);
                    Motion.enter(errorView);
                }
            }else{
                errorView.setText("");
                errorView.setVisibility(View.GONE);
            }
        }
        if(err&&shake){
            Motion.shake(field);
            Feedback.tick(field);
        }
    }

    // ── Messages ──────────────────────────────────────────────────────────────
    void toast(String message){Notice.show(a,message);}
    void error(String message){Notice.error(a,message);}

    /**
     * Button whose leading compound icon stays centred together with its label, instead of the
     * platform default that pins the icon to the far edge.
     */
    static final class Btn extends Button {
        Btn(Context c){super(c);}
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            super.onLayout(changed,l,t,r,b);
            Drawable d=getCompoundDrawables()[0];if(d==null)return;
            int base=(int)(getResources().getDisplayMetrics().density*12);
            float tw=getPaint().measureText(getText().toString());
            int content=(int)(d.getBounds().width()+getCompoundDrawablePadding()+tw+.5f);
            int pad=Math.max(base,(getWidth()-content)/2-(int)(getResources().getDisplayMetrics().density*2));
            if(Math.abs(pad-getPaddingLeft())>1)setPadding(pad,getPaddingTop(),pad,getPaddingBottom());
        }
    }

    /**
     * Vertical column that keeps a comfortable reading width (≤ 600dp) on tablets and in
     * landscape by growing its side padding; on phones it behaves like a plain LinearLayout.
     */
    static final class Column extends LinearLayout {
        private int baseLeft,baseRight;private boolean based;
        Column(Context c){super(c);setOrientation(VERTICAL);}
        @Override public void setPadding(int l,int t,int r,int b){baseLeft=l;baseRight=r;based=true;super.setPadding(l,t,r,b);}
        /** Until this uptime, touches on the column and its children are swallowed (see {@link WordUi#pin}). */
        private long armedUntil;
        void arm(int ms){armedUntil=android.os.SystemClock.uptimeMillis()+ms;}
        private boolean armed(){return android.os.SystemClock.uptimeMillis()<armedUntil;}
        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e){return armed()||super.onInterceptTouchEvent(e);}
        @Override public boolean onTouchEvent(android.view.MotionEvent e){if(armed())return true;return super.onTouchEvent(e);}
        @Override protected void onMeasure(int w,int h){
            if(based&&MeasureSpec.getMode(w)!=MeasureSpec.UNSPECIFIED){
                int max=(int)(600*getResources().getDisplayMetrics().density);
                int extra=Math.max(0,(MeasureSpec.getSize(w)-baseLeft-baseRight-max)/2);
                super.setPadding(baseLeft+extra,getPaddingTop(),baseRight+extra,getPaddingBottom());
            }
            super.onMeasure(w,h);
        }
    }

    static ViewGroup.LayoutParams wrap(){return new ViewGroup.LayoutParams(-2,-2);}
}
