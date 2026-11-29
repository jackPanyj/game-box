package com.jack.tvanimal;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 画小图用的基础笔：统一风格 —— 深色描边 + 淡淡的下暗上亮 + 一小块白色高光。
 * 坐标是 200×200 的“小图空间”，中心为 (0,0)，y 向下；先 begin() 再画，最后 end()。
 */
final class Art {
    static final int INK = Toon.OUTLINE;
    static final Paint F = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Paint O = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Paint SH = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final RectF R = new RectF();
    static final Path P = new Path();
    static final float OL = 5;

    static {
        O.setColor(INK);
        O.setStyle(Paint.Style.FILL_AND_STROKE);
        O.setStrokeWidth(OL);
        O.setStrokeJoin(Paint.Join.ROUND);
        O.setStrokeCap(Paint.Cap.ROUND);
    }

    private Art() { }

    static void begin(Canvas c, float cx, float cy, float size) {
        c.save();
        c.translate(cx, cy);
        float k = size / 200f;
        c.scale(k, k);
    }

    static void end(Canvas c) { c.restore(); }

    static int dk(int col, float k) { return Toon.dark(col, k); }
    static int lt(int col, float k) { return Toon.light(col, k); }

    // ---- 带描边的实心形状 ----
    static void oval(Canvas c, float l, float t, float r, float b, int col) {
        R.set(l, t, r, b);
        c.drawOval(R, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawOval(R, F);
        float w = r - l, h = b - t;
        if (w > 22 && h > 22) {
            SH.setStyle(Paint.Style.FILL);
            SH.setColor(Color.argb(38, 20, 10, 30));
            R.set(l + 1, t + 1, r - 1, b - 1);
            c.drawArc(R, 22, 136, false, SH);
            SH.setColor(Color.argb(95, 255, 255, 255));
            R.set(l + w * 0.2f, t + h * 0.14f, l + w * 0.45f, t + h * 0.3f);
            c.drawOval(R, SH);
        }
    }

    static void circ(Canvas c, float x, float y, float r, int col) { oval(c, x - r, y - r, x + r, y + r, col); }

    static void rr(Canvas c, float l, float t, float r, float b, float rad, int col) {
        R.set(l, t, r, b);
        c.drawRoundRect(R, rad, rad, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawRoundRect(R, rad, rad, F);
        float w = r - l, h = b - t;
        if (w > 22 && h > 22) {
            SH.setStyle(Paint.Style.FILL);
            SH.setColor(Color.argb(34, 20, 10, 30));
            R.set(l + 2, t + h * 0.62f, r - 2, b - 2);
            c.drawRoundRect(R, rad * 0.7f, rad * 0.7f, SH);
            SH.setColor(Color.argb(90, 255, 255, 255));
            R.set(l + w * 0.14f, t + h * 0.1f, l + w * 0.4f, t + h * 0.2f);
            c.drawRoundRect(R, 4, 4, SH);
        }
    }

    static void tri(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, int col) {
        P.reset();
        P.moveTo(x1, y1); P.lineTo(x2, y2); P.lineTo(x3, y3); P.close();
        fillP(c, col);
    }

    static void quad(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int col) {
        P.reset();
        P.moveTo(x1, y1); P.lineTo(x2, y2); P.lineTo(x3, y3); P.lineTo(x4, y4); P.close();
        fillP(c, col);
    }

    /** 把 P 里的路径描边 + 填色。 */
    static void fillP(Canvas c, int col) {
        c.drawPath(P, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawPath(P, F);
    }

    /** 粗线（圆头，带描边）。 */
    static void ln(Canvas c, float x1, float y1, float x2, float y2, float w, int col) {
        O.setStyle(Paint.Style.STROKE);
        O.setStrokeWidth(w + OL * 1.4f);
        c.drawLine(x1, y1, x2, y2, O);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeCap(Paint.Cap.ROUND);
        F.setStrokeWidth(w);
        F.setColor(col);
        c.drawLine(x1, y1, x2, y2, F);
        F.setStyle(Paint.Style.FILL);
        O.setStyle(Paint.Style.FILL_AND_STROKE);
        O.setStrokeWidth(OL);
    }

    /** 把 P 里的路径当作粗线画（带描边）。 */
    static void strokeP(Canvas c, float w, int col) {
        O.setStyle(Paint.Style.STROKE);
        O.setStrokeWidth(w + OL * 1.4f);
        c.drawPath(P, O);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeCap(Paint.Cap.ROUND);
        F.setStrokeJoin(Paint.Join.ROUND);
        F.setStrokeWidth(w);
        F.setColor(col);
        c.drawPath(P, F);
        F.setStyle(Paint.Style.FILL);
        O.setStyle(Paint.Style.FILL_AND_STROKE);
        O.setStrokeWidth(OL);
    }

    // ---- 不带描边的小细节 ----
    static void fo(Canvas c, float l, float t, float r, float b, int col) {
        R.set(l, t, r, b);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawOval(R, F);
    }

    static void fc(Canvas c, float x, float y, float r, int col) { fo(c, x - r, y - r, x + r, y + r, col); }

    static void fr(Canvas c, float l, float t, float r, float b, float rad, int col) {
        R.set(l, t, r, b);
        F.setStyle(Paint.Style.FILL);
        F.setColor(col);
        c.drawRoundRect(R, rad, rad, F);
    }

    /** 细线（不描边）。 */
    static void thin(Canvas c, float x1, float y1, float x2, float y2, float w, int col) {
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeCap(Paint.Cap.ROUND);
        F.setStrokeWidth(w);
        F.setColor(col);
        c.drawLine(x1, y1, x2, y2, F);
        F.setStyle(Paint.Style.FILL);
    }

    /** 圆弧细线，如笑脸。 */
    static void arc(Canvas c, float l, float t, float r, float b, float from, float sweep, float w, int col) {
        R.set(l, t, r, b);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeCap(Paint.Cap.ROUND);
        F.setStrokeWidth(w);
        F.setColor(col);
        c.drawArc(R, from, sweep, false, F);
        F.setStyle(Paint.Style.FILL);
    }

    static void eye(Canvas c, float x, float y, float r) {
        circ(c, x, y, r, Color.WHITE);
        fc(c, x + r * 0.12f, y + r * 0.05f, r * 0.62f, INK);
        fc(c, x + r * 0.3f, y - r * 0.2f, r * 0.22f, Color.WHITE);
    }

    static void dot(Canvas c, float x, float y, float r) { fc(c, x, y, r, INK); }

    static void smile(Canvas c, float cx, float cy, float w) {
        arc(c, cx - w / 2, cy - w * 0.35f, cx + w / 2, cy + w * 0.35f, 20, 140, 4, INK);
    }

    static void cheek(Canvas c, float x, float y, float r) { fo(c, x - r, y - r * 0.7f, x + r, y + r * 0.7f, Color.argb(120, 255, 120, 140)); }

    /** 叶子：从 (x1,y1) 到 (x2,y2)，w 是最宽处。 */
    static void leaf(Canvas c, float x1, float y1, float x2, float y2, float w, int col) {
        float mx = (x1 + x2) / 2, my = (y1 + y2) / 2, dx = x2 - x1, dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1) return;
        float nx = -dy / len * w, ny = dx / len * w;
        P.reset();
        P.moveTo(x1, y1);
        P.quadTo(mx + nx, my + ny, x2, y2);
        P.quadTo(mx - nx, my - ny, x1, y1);
        P.close();
        fillP(c, col);
    }

    static void star(Canvas c, float x, float y, float r, int col) {
        P.reset();
        for (int k = 0; k < 10; k++) {
            double a = Math.PI * k / 5 - Math.PI / 2;
            float rad = k % 2 == 0 ? r : r * 0.48f;
            float px = x + (float) Math.cos(a) * rad, py = y + (float) Math.sin(a) * rad;
            if (k == 0) P.moveTo(px, py); else P.lineTo(px, py);
        }
        P.close();
        fillP(c, col);
    }
}
