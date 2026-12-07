package com.jagica.pioneerremote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Round volume knob with a glowing arc, drawn in the style of the old Pioneer app. */
final class VolumeDial extends View {

    interface OnChange {
        /** Called while dragging (final = false) and on release (final = true). */
        void onChange(int value, boolean done);
    }

    private static final float START = 135f;   // degrees, 0 = 3 o'clock
    private static final float SWEEP = 270f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    private int max = 185;
    private int value = 0;
    private String label = "---";
    private String unit = "dB";
    private String caption = "MAIN";
    private boolean muted = false;
    private boolean enabledLook = true;
    private boolean dragging = false;
    private OnChange onChange;

    VolumeDial(Context c) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setStrokeWidth(10 * d);
        track.setColor(0xFF23262B);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setStrokeWidth(10 * d);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
        glow.setStrokeWidth(22 * d);
        tick.setStrokeWidth(2 * d);
        tick.setColor(0xFF5A606A);
        big.setColor(Ui.TEXT);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        small.setColor(Ui.DIM);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        small.setLetterSpacing(0.15f);
    }

    void setOnChange(OnChange l) {
        onChange = l;
    }

    void setMax(int m) {
        max = m;
        invalidate();
    }

    boolean isDragging() {
        return dragging;
    }

    void setValue(int v, String text) {
        if (dragging) return;
        value = Math.max(0, Math.min(max, v));
        label = text;
        invalidate();
    }

    void setPreview(int v, String text) {
        value = v;
        label = text;
        invalidate();
    }

    void setCaption(String c, String u) {
        caption = c;
        unit = u;
        invalidate();
    }

    void setMuted(boolean m) {
        muted = m;
        invalidate();
    }

    void setActive(boolean on) {
        enabledLook = on;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int size = MeasureSpec.getSize(w);
        int s = Math.min(size, (int) (300 * getResources().getDisplayMetrics().density));
        setMeasuredDimension(size, s);
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(getWidth(), getHeight()) / 2f - 18 * d;
        box.set(cx - r, cy - r, cx + r, cy + r);

        // ticks
        for (int i = 0; i <= 27; i++) {
            double a = Math.toRadians(START + SWEEP * i / 27f);
            float r1 = r + 9 * d, r2 = r + (i % 9 == 0 ? 16 : 12) * d;
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, tick);
        }

        c.drawArc(box, START, SWEEP, false, track);
        int col = !enabledLook ? 0xFF4A4F57 : muted ? 0xFFE0533D : Ui.ACCENT;
        float sweep = max > 0 ? SWEEP * value / max : 0;
        if (sweep > 0.5f) {
            glow.setColor((col & 0x00FFFFFF) | 0x33000000);
            c.drawArc(box, START, sweep, false, glow);
            arc.setColor(col);
            c.drawArc(box, START, sweep, false, arc);
        }

        // knob
        float kr = r - 26 * d;
        knob.setShader(new RadialGradient(cx, cy - kr * 0.4f, kr * 1.4f,
                0xFF3A3E45, 0xFF15171A, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, kr, knob);
        knob.setShader(null);

        // pointer dot
        double a = Math.toRadians(START + sweep);
        float pr = kr - 14 * d;
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(col);
        c.drawCircle(cx + (float) Math.cos(a) * pr, cy + (float) Math.sin(a) * pr, 5 * d, dot);

        // text
        small.setTextSize(12 * d);
        c.drawText(caption, cx, cy - kr * 0.42f, small);
        big.setTextSize(48 * d);
        big.setColor(enabledLook ? Ui.TEXT : Ui.DIM);
        c.drawText(muted ? "MUTE" : label, cx, cy + 16 * d, big);
        small.setTextSize(13 * d);
        c.drawText(muted ? label + " " + unit : unit, cx, cy + kr * 0.45f, small);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        double ang = Math.toDegrees(Math.atan2(e.getY() - cy, e.getX() - cx));
        if (ang < 0) ang += 360;
        double rel = ang - START;
        if (rel < 0) rel += 360;
        if (rel > SWEEP) rel = rel > SWEEP + (360 - SWEEP) / 2 ? 0 : SWEEP;
        int v = (int) Math.round(rel / SWEEP * max);

        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE:
                // avoid jumping from min to max across the gap
                if (Math.abs(v - value) > max / 2 && e.getAction() == MotionEvent.ACTION_MOVE) return true;
                value = v;
                if (onChange != null) onChange.onChange(v, false);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (onChange != null) onChange.onChange(value, true);
                return true;
            default:
                return true;
        }
    }

    static int dimColor() {
        return Color.GRAY;
    }
}
