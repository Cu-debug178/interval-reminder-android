package com.example.reviewreminder;

import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.Locale;

/**
 * HSV colour picker shown inside a {@link Sheet} for free card backgrounds.
 *
 * Hue / saturation / value are three sliders rather than a 2D square because a 2D surface has no
 * keyboard or screen-reader path, while every control here is reachable without gestures. A
 * gradient endpoint is shown next to the colour it must live with, and {@link #readable()} reports
 * whether one ink can serve both — the caller disables its confirm action rather than silently
 * altering the chosen colour.
 */
final class ColorPickerPanel {
    /** Called on every slider change with the opaque ARGB colour currently dialled in. */
    interface OnColor { void color(int argb); }

    private final WordUi ui;
    private final float[] hsv = new float[3];
    /** Colour this one must stay readable with; 0 when the pick stands alone (solid background). */
    private final int companion;
    private View swatch;
    private TextView hexLabel, hint;

    ColorPickerPanel(WordUi ui, int initial, int companion) {
        this.ui = ui;
        this.companion = companion;
        Color.colorToHSV(initial, hsv);
    }

    View build(OnColor onColor) {
        LinearLayout box = ui.col();

        LinearLayout previewRow = ui.row();
        if (companion != 0) {
            previewRow.addView(swatchView(companion), withEndMargin(ui.dp(Theme.SPACE_8)));
        }
        swatch = swatchView(current());
        previewRow.addView(swatch, withEndMargin(ui.dp(Theme.SPACE_12)));
        hexLabel = Theme.tnum(ui.type("", Theme.T_BODY));
        hexLabel.setTypeface(Theme.MEDIUM);
        previewRow.addView(hexLabel, WordUi.weight());
        box.addView(previewRow, WordUi.lp());

        box.addView(slider("色相", 360, Math.round(hsv[0]), value -> {
            hsv[0] = value;
            changed(onColor);
        }), ui.lpMargin(Theme.SPACE_16, 0));
        box.addView(slider("饱和度", 100, Math.round(hsv[1] * 100), value -> {
            hsv[1] = value / 100f;
            changed(onColor);
        }), ui.lpMargin(Theme.SPACE_12, 0));
        box.addView(slider("明度", 100, Math.round(hsv[2] * 100), value -> {
            hsv[2] = value / 100f;
            changed(onColor);
        }), ui.lpMargin(Theme.SPACE_12, 0));

        if (companion != 0) {
            hint = ui.type("", Theme.T_CAPTION);
            // The hint carries the reason the confirm action is unavailable, so it must reach screen readers.
            hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            box.addView(hint, ui.lpMargin(Theme.SPACE_12, 0));
        }
        refresh();
        return box;
    }

    /** Opaque ARGB for the current slider state. */
    int current() {
        return 0xFF000000 | (Color.HSVToColor(hsv) & 0x00FFFFFF);
    }

    /**
     * True when the pair can be rendered legibly. A single colour always can: pure black or pure
     * white clears AA on any one surface, so only gradient pairs can fail.
     */
    boolean readable() {
        return companion == 0 || CardInk.readableAtBothEnds(companion, current());
    }

    private void changed(OnColor onColor) {
        refresh();
        onColor.color(current());
    }

    private void refresh() {
        int color = current();
        if (swatch != null) swatch.setBackground(Theme.shape(ui.a, color, Theme.RADIUS_CHIP, Theme.HAIRLINE, 1));
        if (hexLabel != null) hexLabel.setText(String.format(Locale.US, "#%06X", color & 0xFFFFFF));
        if (hint != null) {
            boolean ok = readable();
            hint.setText(ok
                ? "两个颜色上的文字都清晰可读。"
                : "两端的明暗相差太大，没有一种文字颜色能在两端都清晰。请把这一端调得更接近另一端。");
            hint.setTextColor(ok ? Theme.INK_2 : Theme.DANGER);
        }
    }

    private View swatchView(int color) {
        View v = new View(ui.a);
        v.setBackground(Theme.shape(ui.a, color, Theme.RADIUS_CHIP, Theme.HAIRLINE, 1));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    private LinearLayout.LayoutParams withEndMargin(int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
        lp.rightMargin = margin;
        return lp;
    }

    private View slider(String label, int max, int progress, OnValue onValue) {
        LinearLayout box = ui.col();
        TextView caption = ui.type(label, Theme.T_CAPTION);
        caption.setTextColor(Theme.INK_2);
        box.addView(caption);

        SeekBar seek = new SeekBar(ui.a);
        seek.setMax(max);
        seek.setProgress(progress);
        // setMinimumHeight (View, API 16), not ProgressBar.setMinHeight (API 26): this app ships to
        // API 23, where the latter does not exist and would throw NoSuchMethodError on first open.
        seek.setMinimumHeight(ui.dp(Theme.TOUCH));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                onValue.value(value);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) { Feedback.tick(bar); }
        });
        box.addView(seek, WordUi.lp());
        return box;
    }

    private interface OnValue { void value(int v); }
}
