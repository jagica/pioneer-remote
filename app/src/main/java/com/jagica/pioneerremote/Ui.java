package com.jagica.pioneerremote;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Dark theme helpers, close to the old iControlAV look. */
final class Ui {

    static final int BG = 0xFF0C0D0F;
    static final int PANEL = 0xFF17191C;
    static final int BTN = 0xFF26292E;
    static final int BTN_PRESSED = 0xFF3A3F47;
    static final int BORDER = 0xFF33373D;
    static final int ACCENT = 0xFF1E9BFF;
    static final int ACCENT_DARK = 0xFF0B3E66;
    static final int TEXT = 0xFFE9EAEC;
    static final int DIM = 0xFF8A9099;
    static final int RED = 0xFFE0533D;
    static final int GREEN = 0xFF3CCB6E;

    private final Context c;
    private final float density;

    Ui(Context c) {
        this.c = c;
        density = c.getResources().getDisplayMetrics().density;
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    GradientDrawable shape(int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    Drawable buttonBg(boolean selected) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, shape(BTN_PRESSED, ACCENT, 8));
        s.addState(new int[]{}, selected ? shape(ACCENT_DARK, ACCENT, 8) : shape(BTN, BORDER, 8));
        return s;
    }

    TextView text(String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    TextView header(String s) {
        TextView t = text(s, 12, ACCENT);
        t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        t.setLetterSpacing(0.12f);
        t.setPadding(dp(4), dp(18), 0, dp(6));
        return t;
    }

    /** A flat dark button. */
    TextView button(String label, View.OnClickListener l) {
        TextView b = text(label, 14, TEXT);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));
        b.setPadding(dp(6), dp(6), dp(6), dp(6));
        b.setBackground(buttonBg(false));
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    void select(TextView b, boolean on) {
        b.setBackground(buttonBg(on));
        b.setTextColor(on ? 0xFFFFFFFF : TEXT);
        b.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    LinearLayout.LayoutParams weight(float w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        return lp;
    }

    LinearLayout row(View... views) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : views) r.addView(v, weight(1f));
        return r;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    GridLayout grid(int cols) {
        GridLayout g = new GridLayout(c);
        g.setColumnCount(cols);
        return g;
    }

    GridLayout.LayoutParams cell() {
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f));
        lp.width = 0;
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        return lp;
    }

    /** A rounded dark panel holding a column of views. */
    LinearLayout panel() {
        LinearLayout p = column();
        p.setBackground(shape(PANEL, BORDER, 12));
        p.setPadding(dp(8), dp(8), dp(8), dp(8));
        return p;
    }

    LinearLayout.LayoutParams fullWidth() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        return lp;
    }
}
