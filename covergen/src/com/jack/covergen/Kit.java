package com.jack.covergen;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 画封面用的小工具箱。坐标一律是 1600×900 虚拟坐标（ui.X / ui.Y 换算成像素），
 * 风格和共享角色库一致：暖棕描边 Toon.OUTLINE、平涂加左上光的阴影、白色高光。
 */
final class Kit {
    final Canvas c;
    final Ui ui;
    final float s;                 // 每个虚拟单位多少像素
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();

    Kit(Canvas c, Ui ui, float s) { this.c = c; this.ui = ui; this.s = s; }

    float X(float x) { return ui.X(x); }
    float Y(float y) { return ui.Y(y); }

    // ───────── 角色 ─────────

    /** 让角色的动画先跑一会儿（走路、跑步停在好看的相位），再画。 */
    static void warm(Toon k, float seconds) { k.snapFace(); for (float t = 0; t < seconds; t += 1 / 60f) k.update(1 / 60f); }
    static void warm(Critter k, float seconds) { for (float t = 0; t < seconds; t += 1 / 60f) k.update(1 / 60f); }

    /** 画小人：脚底在 (x, y)，身高 h，都是虚拟坐标。 */
    void toon(Toon k, float x, float y, float h) { k.draw(c, X(x), Y(y), h * s); }
    void critter(Critter k, float x, float y, float h) { k.draw(c, X(x), Y(y), h * s); }

    // ───────── 背景 ─────────

    /** 上下渐变的天空（或任意背景色）。 */
    void bg(int top, int bottom) {
        p.setShader(new LinearGradient(0, 0, 0, c.getHeight(), top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, c.getWidth(), c.getHeight(), p);
        p.setShader(null);
    }

    /** 背景上的大色块圆（柔和装饰）。 */
    void blob(float x, float y, float rad, int color) {
        p.setStyle(Paint.Style.FILL); p.setColor(color);
        c.drawCircle(X(x), Y(y), rad * s, p);
    }

    /** 起伏的地面：从 y 往下填满，wave 是起伏幅度。 */
    void ground(float y, float wave, int color) {
        path.reset();
        path.moveTo(X(-20), Y(y));
        for (int i = 0; i <= 8; i++) {
            float x0 = -20 + i * 205, x1 = x0 + 102, x2 = x0 + 205;
            path.quadTo(X(x1), Y(y - wave * ((i % 2 == 0) ? 1 : -0.6f)), X(x2), Y(y));
        }
        path.lineTo(X(1620), Y(920)); path.lineTo(X(-20), Y(920)); path.close();
        p.setStyle(Paint.Style.FILL); p.setColor(color);
        c.drawPath(path, p);
    }

    void cloud(float x, float y, float w) { ui.cloud(c, X(x), Y(y), w * s, 235); }

    /** 四角闪光。 */
    void spark(float x, float y, float size, int color) {
        float a = size * s, b = a * 0.2f, cx = X(x), cy = Y(y);
        path.reset();
        path.moveTo(cx, cy - a); path.quadTo(cx + b, cy - b, cx + a, cy); path.quadTo(cx + b, cy + b, cx, cy + a);
        path.quadTo(cx - b, cy + b, cx - a, cy); path.quadTo(cx - b, cy - b, cx, cy - a); path.close();
        p.setStyle(Paint.Style.FILL); p.setColor(color);
        c.drawPath(path, p);
    }

    /** 星星（实心，带描边）。 */
    void star(float x, float y, float size, int color) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(-90 + i * 36);
            float rr = (i % 2 == 0 ? size : size * 0.48f) * s;
            float px = X(x) + rr * (float) Math.cos(a), py = Y(y) + rr * (float) Math.sin(a);
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        path.close();
        shape(path, color);
    }

    // ───────── 统一风格的物件 ─────────

    /** 用角色库的风格画一个形状：暖棕描边 + 填色 + 左上光阴影。路径是像素坐标。 */
    void shape(Path pt, int fill) {
        p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(5 * s); p.setColor(Toon.OUTLINE);
        c.drawPath(pt, p);
        p.setStyle(Paint.Style.FILL); p.setColor(fill);
        c.drawPath(pt, p);
        pt.computeBounds(r, true);
        p.setShader(Toon.shading(r.left, r.top, r.right, r.bottom));
        c.drawPath(pt, p);
        p.setShader(null);
    }

    /** 圆角矩形物件（虚拟坐标）。 */
    void box(float l, float t, float rr, float b, float rad, int fill) {
        path.reset();
        r.set(X(l), Y(t), X(rr), Y(b));
        path.addRoundRect(r, rad * s, rad * s, Path.Direction.CW);
        shape(path, fill);
    }

    /** 圆形物件（虚拟坐标）。 */
    void ball(float x, float y, float rad, int fill) {
        path.reset();
        path.addCircle(X(x), Y(y), rad * s, Path.Direction.CW);
        shape(path, fill);
        highlight(x - rad * 0.35f, y - rad * 0.4f, rad * 0.32f);
    }

    /** 白色小高光（短弧）。 */
    void highlight(float x, float y, float len) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(4.5f * s);
        p.setColor(Color.argb(190, 255, 255, 255));
        r.set(X(x - len), Y(y - len), X(x + len), Y(y + len));
        c.drawArc(r, 200, 70, false, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** 半透明的椭圆影子。 */
    void shadow(float x, float y, float w, float h) {
        p.setStyle(Paint.Style.FILL); p.setColor(Color.argb(45, 40, 25, 20));
        r.set(X(x - w), Y(y - h), X(x + w), Y(y + h));
        c.drawOval(r, p);
    }

    /** 速度线（从 x0 往左画几道）。 */
    void speed(float x, float y, int n, int color) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(7 * s); p.setColor(color);
        for (int i = 0; i < n; i++) c.drawLine(X(x - i * 18), Y(y + i * 34), X(x - 90 - i * 30), Y(y + i * 34), p);
        p.setStyle(Paint.Style.FILL);
    }
}
