package com.jagica.pioneerremote;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Simple line icons drawn on a 24 x 24 grid. */
final class Icons {

    private Icons() {
    }

    /** Icon type for an input code. */
    static String forInput(String code) {
        switch (code) {
            case "25": case "04": case "01": return "disc";
            case "06": return "dish";
            case "15": return "rec";
            case "05": return "tv";
            case "02": return "radio";
            case "17": return "usb";
            case "33": return "bt";
            case "38": return "globe";
            case "44": return "server";
            case "45": return "star";
            default: return "hdmi";
        }
    }

    /** Draw icon "type" centred at (cx, cy), "size" pixels wide. */
    static void draw(Canvas c, String type, float cx, float cy, float size, Paint p) {
        float u = size / 24f;
        c.save();
        c.translate(cx - 12 * u, cy - 12 * u);
        c.scale(u, u);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.8f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        switch (type) {
            case "power":
                c.drawArc(new RectF(4, 4.5f, 20, 20.5f), -60, 300, false, p);
                c.drawLine(12, 2.5f, 12, 11, p);
                break;
            case "mute":
                speaker(c, p);
                c.drawLine(16, 9, 21, 15, p);
                c.drawLine(21, 9, 16, 15, p);
                break;
            case "plus":
                c.drawLine(12, 5, 12, 19, p);
                c.drawLine(5, 12, 19, 12, p);
                break;
            case "minus":
                c.drawLine(5, 12, 19, 12, p);
                break;
            case "disc":
                c.drawCircle(12, 12, 9.5f, p);
                c.drawCircle(12, 12, 3, p);
                c.drawArc(new RectF(5.5f, 5.5f, 18.5f, 18.5f), 200, 50, false, p);
                break;
            case "dish":
                c.drawArc(new RectF(2, 2, 20, 20), 45, 180, false, p);
                c.drawLine(4.6f, 17.4f, 17.4f, 4.6f, p);
                c.drawLine(11, 11, 17, 7, p);
                c.drawCircle(17.5f, 6.5f, 1.2f, p);
                c.drawLine(9, 15, 7, 22, p);
                c.drawLine(5, 22, 13, 22, p);
                break;
            case "rec":
                c.drawRoundRect(new RectF(2, 6, 22, 18), 2, 2, p);
                c.drawCircle(7.5f, 12, 2.5f, p);
                c.drawLine(13, 10, 19, 10, p);
                c.drawLine(13, 14, 17, 14, p);
                break;
            case "hdmi":
                path.moveTo(3, 8);
                path.lineTo(21, 8);
                path.lineTo(21, 13);
                path.lineTo(18, 16);
                path.lineTo(6, 16);
                path.lineTo(3, 13);
                path.close();
                c.drawPath(path, p);
                c.drawLine(7, 11.5f, 17, 11.5f, p);
                break;
            case "tv":
                c.drawRoundRect(new RectF(2, 4, 22, 17), 2, 2, p);
                c.drawLine(8, 21, 16, 21, p);
                c.drawLine(12, 17, 12, 21, p);
                break;
            case "radio":
                c.drawRoundRect(new RectF(2, 8, 22, 21), 2, 2, p);
                c.drawCircle(8, 14.5f, 3, p);
                c.drawLine(14, 12.5f, 19, 12.5f, p);
                c.drawLine(14, 16.5f, 19, 16.5f, p);
                c.drawLine(6, 8, 17, 3, p);
                break;
            case "usb":
                c.drawLine(12, 3, 12, 18, p);
                c.drawCircle(12, 20, 2, p);
                path.moveTo(12, 3);
                path.lineTo(10, 6);
                path.moveTo(12, 3);
                path.lineTo(14, 6);
                c.drawPath(path, p);
                c.drawLine(12, 13, 7, 10, p);
                c.drawLine(7, 10, 7, 7.5f, p);
                c.drawCircle(7, 6.5f, 1.2f, p);
                c.drawLine(12, 15, 17, 12, p);
                c.drawRect(16, 8.5f, 18.5f, 11, p);
                break;
            case "bt":
                path.moveTo(7, 7.5f);
                path.lineTo(17, 16.5f);
                path.lineTo(12, 21);
                path.lineTo(12, 3);
                path.lineTo(17, 7.5f);
                path.lineTo(7, 16.5f);
                c.drawPath(path, p);
                break;
            case "globe":
                c.drawCircle(12, 12, 9.5f, p);
                c.drawOval(new RectF(8, 2.5f, 16, 21.5f), p);
                c.drawLine(2.5f, 12, 21.5f, 12, p);
                c.drawLine(4, 7, 20, 7, p);
                c.drawLine(4, 17, 20, 17, p);
                break;
            case "server":
                c.drawRoundRect(new RectF(3, 3, 21, 10.5f), 2, 2, p);
                c.drawRoundRect(new RectF(3, 13.5f, 21, 21), 2, 2, p);
                c.drawCircle(7, 6.75f, 0.8f, p);
                c.drawCircle(7, 17.25f, 0.8f, p);
                c.drawLine(12, 6.75f, 17, 6.75f, p);
                c.drawLine(12, 17.25f, 17, 17.25f, p);
                break;
            case "star":
                for (int i = 0; i < 10; i++) {
                    double a = Math.toRadians(-90 + i * 36);
                    float r = i % 2 == 0 ? 10 : 4.2f;
                    float x = 12 + (float) Math.cos(a) * r, y = 13 + (float) Math.sin(a) * r;
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                c.drawPath(path, p);
                break;
            case "home":
                path.moveTo(3, 11);
                path.lineTo(12, 3);
                path.lineTo(21, 11);
                path.moveTo(5.5f, 9);
                path.lineTo(5.5f, 21);
                path.lineTo(18.5f, 21);
                path.lineTo(18.5f, 9);
                c.drawPath(path, p);
                c.drawRect(10, 14, 14, 21, p);
                break;
            case "input":
                c.drawRoundRect(new RectF(9, 3, 21, 21), 2, 2, p);
                c.drawLine(2, 12, 14, 12, p);
                c.drawLine(10, 8, 14, 12, p);
                c.drawLine(10, 16, 14, 12, p);
                break;
            case "mode":
                c.drawCircle(12, 12, 2, p);
                c.drawArc(new RectF(6, 6, 18, 18), -45, 90, false, p);
                c.drawArc(new RectF(6, 6, 18, 18), 135, 90, false, p);
                c.drawArc(new RectF(2, 2, 22, 22), -45, 90, false, p);
                c.drawArc(new RectF(2, 2, 22, 22), 135, 90, false, p);
                break;
            case "sound":
                float[] xs = {6, 12, 18}, ks = {15, 8, 13};
                for (int i = 0; i < 3; i++) {
                    c.drawLine(xs[i], 3, xs[i], 21, p);
                    c.drawLine(xs[i] - 2.5f, ks[i], xs[i] + 2.5f, ks[i], p);
                }
                break;
            case "backup":
                path.moveTo(4, 3);
                path.lineTo(17, 3);
                path.lineTo(21, 7);
                path.lineTo(21, 21);
                path.lineTo(3, 21);
                path.lineTo(3, 3);
                c.drawPath(path, p);
                c.drawRect(7, 3, 15, 8, p);
                c.drawRect(6, 13, 18, 21, p);
                break;
            case "setup":
                c.drawCircle(12, 12, 3.2f, p);
                c.drawCircle(12, 12, 7, p);
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45);
                    c.drawLine(12 + (float) Math.cos(a) * 7, 12 + (float) Math.sin(a) * 7,
                            12 + (float) Math.cos(a) * 10, 12 + (float) Math.sin(a) * 10, p);
                }
                break;
            default:
                c.drawCircle(12, 12, 8, p);
        }
        c.restore();
    }

    private static void speaker(Canvas c, Paint p) {
        Path s = new Path();
        s.moveTo(3, 9);
        s.lineTo(7, 9);
        s.lineTo(12, 4.5f);
        s.lineTo(12, 19.5f);
        s.lineTo(7, 15);
        s.lineTo(3, 15);
        s.close();
        c.drawPath(s, p);
    }
}
