package com.jagica.pioneerremote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Vertical sliders for bass and treble, -6..+6 dB.
 * Receiver value: 00 = +6 dB, 06 = 0 dB, 12 = -6 dB.
 */
final class EqualizerView extends View {

    interface OnChange {
        void onChange(int band, int value);
    }

    private static final String[] LABELS = {"BASS", "TREBLE"};

    private final int[] values = {6, 6};
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int dragBand = -1;
    private boolean active = true;
    private OnChange onChange;

    EqualizerView(Context c) {
        super(c);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        grid.setColor(0xFF2A2E34);
    }

    void setOnChange(OnChange l) {
        onChange = l;
    }

    void setValues(int bass, int treble) {
        if (dragBand >= 0) return;
        values[0] = bass;
        values[1] = treble;
        invalidate();
    }

    void setActive(boolean on) {
        active = on;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (int) (260 * getResources().getDisplayMetrics().density));
    }

    private float top() {
        return 34 * getResources().getDisplayMetrics().density;
    }

    private float bottom() {
        return getHeight() - 40 * getResources().getDisplayMetrics().density;
    }

    private float yFor(int v) {
        return top() + (bottom() - top()) * v / 12f;
    }

    private float xFor(int band) {
        float left = 60 * getResources().getDisplayMetrics().density;
        float span = getWidth() - left - 20 * getResources().getDisplayMetrics().density;
        return left + span * (band + 0.5f) / 2f;
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        int accent = active ? Ui.ACCENT : 0xFF4A4F57;

        // scale
        text.setTextSize(11 * d);
        text.setTextAlign(Paint.Align.RIGHT);
        for (int v = 0; v <= 12; v += 3) {
            float y = yFor(v);
            c.drawLine(50 * d, y, getWidth() - 16 * d, y, grid);
            int db = 6 - v;
            text.setColor(Ui.DIM);
            c.drawText((db > 0 ? "+" : "") + db + " dB", 46 * d, y + 4 * d, text);
        }

        text.setTextAlign(Paint.Align.CENTER);
        for (int b = 0; b < 2; b++) {
            float x = xFor(b);
            track.setColor(0xFF1E2126);
            c.drawRoundRect(new RectF(x - 7 * d, top(), x + 7 * d, bottom()), 7 * d, 7 * d, track);
            float y0 = yFor(6), y = yFor(values[b]);
            bar.setColor(accent);
            c.drawRoundRect(new RectF(x - 5 * d, Math.min(y0, y), x + 5 * d, Math.max(y0, y)), 5 * d, 5 * d, bar);
            knob.setColor(0xFF2E3238);
            c.drawCircle(x, y, 14 * d, knob);
            knob.setColor(accent);
            c.drawCircle(x, y, 6 * d, knob);

            int db = 6 - values[b];
            text.setColor(active ? Ui.TEXT : Ui.DIM);
            text.setTextSize(16 * d);
            c.drawText((db > 0 ? "+" : "") + db + " dB", x, top() - 12 * d, text);
            text.setColor(Ui.DIM);
            text.setTextSize(12 * d);
            c.drawText(LABELS[b], x, bottom() + 28 * d, text);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float y = e.getY();
        int v = Math.round((y - top()) / (bottom() - top()) * 12f);
        v = Math.max(0, Math.min(12, v));
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                dragBand = e.getX() < (xFor(0) + xFor(1)) / 2 ? 0 : 1;
                getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE:
                if (dragBand >= 0) {
                    values[dragBand] = v;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragBand >= 0 && onChange != null) onChange.onChange(dragBand, values[dragBand]);
                dragBand = -1;
                return true;
            default:
                return true;
        }
    }
}
