package com.jagica.pioneerremote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** A drawn icon, optionally on a round glossy button. */
final class IconView extends View {

    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String type;
    private int color = Ui.TEXT;
    private int ringColor = Ui.BORDER;
    private boolean round;
    private boolean glow;
    private boolean pressed;
    private float iconScale = 0.5f;

    IconView(Context c, String type, boolean round) {
        super(c);
        this.type = type;
        this.round = round;
        ring.setStyle(Paint.Style.STROKE);
        setClickable(round);
    }

    void setType(String t) {
        type = t;
        invalidate();
    }

    void setColor(int c) {
        color = c;
        invalidate();
    }

    /** Ring colour and glow for round buttons. */
    void setRing(int c, boolean glowOn) {
        ringColor = c;
        glow = glowOn;
        invalidate();
    }

    void setIconScale(float s) {
        iconScale = s;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (round) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) pressed = true;
            if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) pressed = false;
            invalidate();
        }
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(getWidth(), getHeight()) / 2f - 4 * d;
        if (round) {
            if (glow) {
                fill.setShader(new RadialGradient(cx, cy, r + 4 * d,
                        (ringColor & 0x00FFFFFF) | 0x55000000, 0x00000000, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, r + 4 * d, fill);
            }
            fill.setShader(new RadialGradient(cx, cy - r * 0.5f, r * 1.6f,
                    pressed ? 0xFF4A505A : 0xFF353940, 0xFF111316, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, fill);
            fill.setShader(null);
            ring.setStrokeWidth(2 * d);
            ring.setColor(ringColor);
            c.drawCircle(cx, cy, r, ring);
        }
        icon.setColor(color);
        Icons.draw(c, type, cx, cy, Math.min(getWidth(), getHeight()) * iconScale, icon);
    }
}
