package com.jack.tvtankrpg;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/**
 * 所有画面元素都用代码画：地块、小星、坦克、村民、怪物、HUD 胶囊和面板。
 * 坐标：1600×900 虚拟画布按屏幕等比缩放（X()/Y()/s）。人物和怪物在局部坐标里画，调用前先 translate + scale。
 */
final class Art {
    static final float W = 1600, H = 900;
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF rect = new RectF();
    final Path path = new Path();
    float s = 1, ox, oy, time;

    Art() {
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setFontFeatureSettings("tnum");   // 等宽数字，数字变化时不晃
        text.setTextAlign(Paint.Align.CENTER);
    }

    float X(float x) { return ox + x * s; }
    float Y(float y) { return oy + y * s; }

    // ---------------------------------------------------------------- 缓动
    static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
    static float easeOutCubic(float t) { t = clamp01(t); float u = 1 - t; return 1 - u * u * u; }
    static float easeInCubic(float t) { t = clamp01(t); return t * t * t; }
    static float easeInOutCubic(float t) { t = clamp01(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
    static float easeOutBack(float t) { t = clamp01(t); float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
    static float easeOutBounce(float t) {
        t = clamp01(t);
        float n = 7.5625f, d = 2.75f;
        if (t < 1 / d) return n * t * t;
        if (t < 2 / d) { t -= 1.5f / d; return n * t * t + 0.75f; }
        if (t < 2.5 / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
        t -= 2.625f / d; return n * t * t + 0.984375f;
    }

    int col(int c) { return c; }

    static int dark(int c, float k) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) * k), (int) (Color.green(c) * k), (int) (Color.blue(c) * k));
    }

    static int light(int c, float k) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return Color.argb(Color.alpha(c), (int) (r + (255 - r) * k), (int) (g + (255 - g) * k), (int) (b + (255 - b) * k));
    }

    static int alpha(int c, float a) { return (c & 0x00FFFFFF) | ((int) (255 * clamp01(a)) << 24); }

    void fill(int c) { paint.setStyle(Paint.Style.FILL); paint.setColor(col(c)); }

    void oval(Canvas c, float l, float t, float r, float b, int color) { fill(color); rect.set(l, t, r, b); c.drawOval(rect, paint); }

    void rrect(Canvas c, float l, float t, float r, float b, float rad, int color) { fill(color); rect.set(l, t, r, b); c.drawRoundRect(rect, rad, rad, paint); }

    void circle(Canvas c, float x, float y, float r, int color) { fill(color); c.drawCircle(x, y, r, paint); }

    /** 统一画风：先画一圈深色描边（Toon.OUTLINE），再填色。o 是描边宽度（局部单位）。 */
    void orrect(Canvas c, float l, float t, float r, float b, float rad, int color, float o) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Toon.OUTLINE);
        rect.set(l - o, t - o, r + o, b + o); c.drawRoundRect(rect, rad + o, rad + o, paint);
        rrect(c, l, t, r, b, rad, color);
    }

    void ocircle(Canvas c, float x, float y, float rr, int color, float o) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Toon.OUTLINE);
        c.drawCircle(x, y, rr + o, paint);
        circle(c, x, y, rr, color);
    }

    void line(Canvas c, float x0, float y0, float x1, float y1, float w, int color) {
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(w); paint.setColor(col(color));
        c.drawLine(x0, y0, x1, y1, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    void arc(Canvas c, float l, float t, float r, float b, float start, float sweep, float w, int color) {
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(w); paint.setColor(col(color));
        rect.set(l, t, r, b); c.drawArc(rect, start, sweep, false, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    // ---------------------------------------------------------------- HUD
    /** 胶囊：pwFixed > 0 时固定宽度、文字靠左（数字变化时不晃）。cx, cy 是屏幕坐标。 */
    void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed, int bg) {
        text.setTextSize(size);
        float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
        c.save();
        c.scale(k, k, cx, cy);
        paint.setColor(bg);
        rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
        c.drawRoundRect(rect, ph / 2, ph / 2, paint);
        text.setColor(fg);
        if (pwFixed > 0) {
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
        } else c.drawText(str, cx, cy + size * 0.36f, text);
        c.restore();
    }

    float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

    /** 面板（屏幕坐标）。 */
    void panel(Canvas c, float l, float t, float r, float b, int bg) {
        float rad = Math.min(b - t, r - l) * 0.12f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(70, 0, 0, 0));
        rect.set(l + 6 * s, t + 8 * s, r + 6 * s, b + 8 * s);
        c.drawRoundRect(rect, rad, rad, paint);
        paint.setColor(bg);
        rect.set(l, t, r, b);
        c.drawRoundRect(rect, rad, rad, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4 * s);
        paint.setColor(Color.argb(120, 255, 255, 255));
        rect.set(l + 5 * s, t + 5 * s, r - 5 * s, b - 5 * s);
        c.drawRoundRect(rect, rad * 0.8f, rad * 0.8f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** 进度条（屏幕坐标），v 是 0~1，已经缓动过的值。 */
    void bar(Canvas c, float l, float t, float w, float h, float v, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(110, 0, 0, 0));
        rect.set(l, t, l + w, t + h);
        c.drawRoundRect(rect, h / 2, h / 2, paint);
        if (v > 0.002f) {
            paint.setColor(color);
            rect.set(l, t, l + Math.max(h, w * clamp01(v)), t + h);
            c.drawRoundRect(rect, h / 2, h / 2, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(l + h * 0.3f, t + h * 0.15f, l + Math.max(h, w * clamp01(v)) - h * 0.3f, t + h * 0.42f);
            c.drawRoundRect(rect, h / 4, h / 4, paint);
        }
    }

    // ---------------------------------------------------------------- 地块（屏幕坐标：l, t 左上角，z 一格的边长）
    static int hash(int x, int y) {
        int v = x * 73856093 ^ y * 19349663;
        v ^= v >>> 13; v *= 1274126177; v ^= v >>> 16;
        return v & 0x7fffffff;
    }

    void tile(Canvas c, int map, char t, int tx, int ty, float l, float tp, float z) {
        int hsh = hash(tx, ty);
        float r = l + z, b = tp + z;
        paint.setStyle(Paint.Style.FILL);
        if (map == MapData.OVER) overTile(c, t, hsh, tx, ty, l, tp, r, b, z);
        else if (MapData.isTown(map)) townTile(c, map, t, hsh, l, tp, r, b, z);
        else caveTile(c, map, t, hsh, l, tp, r, b, z);
    }

    private void ground(Canvas c, int color, int hsh, float l, float t, float r, float b) {
        paint.setColor(color);
        c.drawRect(l, t, r + 1, b + 1, paint);
    }

    private void overTile(Canvas c, char t, int hsh, int tx, int ty, float l, float tp, float r, float b, float z) {
        int grass = (hsh & 1) == 0 ? Color.rgb(124, 194, 92) : Color.rgb(118, 188, 88);
        switch (t) {
            case '~': {
                ground(c, Color.rgb(79, 171, 230), hsh, l, tp, r, b);
                float ph = time * 1.6f + (tx + ty) * 0.7f;
                paint.setColor(Color.argb(110, 255, 255, 255));
                float wy = tp + z * (0.35f + 0.1f * (float) Math.sin(ph));
                rect.set(l + z * 0.15f, wy, l + z * 0.45f, wy + z * 0.06f);
                c.drawRoundRect(rect, z * 0.03f, z * 0.03f, paint);
                wy = tp + z * (0.7f + 0.08f * (float) Math.cos(ph));
                rect.set(l + z * 0.55f, wy, l + z * 0.85f, wy + z * 0.06f);
                c.drawRoundRect(rect, z * 0.03f, z * 0.03f, paint);
                return;
            }
            case '=': {
                ground(c, Color.rgb(79, 171, 230), hsh, l, tp, r, b);
                paint.setColor(Color.rgb(161, 110, 70));
                c.drawRect(l, tp + z * 0.15f, r + 1, b - z * 0.15f, paint);
                paint.setColor(Color.rgb(121, 80, 50));
                for (int i = 0; i < 4; i++) c.drawRect(l + z * (0.05f + i * 0.25f), tp + z * 0.15f, l + z * (0.08f + i * 0.25f), b - z * 0.15f, paint);
                paint.setColor(Color.rgb(93, 64, 55));
                c.drawRect(l, tp + z * 0.1f, r + 1, tp + z * 0.17f, paint);
                c.drawRect(l, b - z * 0.17f, r + 1, b - z * 0.1f, paint);
                return;
            }
            case 'd': {
                ground(c, (hsh & 1) == 0 ? Color.rgb(240, 214, 140) : Color.rgb(236, 208, 132), hsh, l, tp, r, b);
                paint.setColor(Color.rgb(214, 182, 106));
                c.drawCircle(l + z * (0.2f + (hsh % 7) * 0.08f), tp + z * (0.3f + (hsh % 5) * 0.1f), z * 0.04f, paint);
                if (hsh % 11 == 0) cactusSmall(c, l + z * 0.5f, tp + z * 0.8f, z);
                return;
            }
            case 'w': {
                ground(c, (hsh & 1) == 0 ? Color.rgb(176, 160, 140) : Color.rgb(170, 154, 134), hsh, l, tp, r, b);
                paint.setColor(Color.rgb(140, 126, 110));
                c.drawCircle(l + z * (0.25f + (hsh % 5) * 0.1f), tp + z * (0.3f + (hsh % 7) * 0.08f), z * 0.05f, paint);
                if (hsh % 9 == 0) {   // 小齿轮
                    paint.setColor(Color.rgb(150, 150, 160));
                    c.drawCircle(l + z * 0.65f, tp + z * 0.6f, z * 0.12f, paint);
                    paint.setColor(Color.rgb(176, 160, 140));
                    c.drawCircle(l + z * 0.65f, tp + z * 0.6f, z * 0.05f, paint);
                }
                return;
            }
            case 'r': {
                ground(c, grass, hsh, l, tp, r, b);
                paint.setColor(Color.rgb(222, 196, 150));
                rect.set(l + z * 0.04f, tp + z * 0.04f, r - z * 0.04f, b - z * 0.04f);
                c.drawRoundRect(rect, z * 0.25f, z * 0.25f, paint);
                paint.setColor(Color.rgb(205, 178, 132));
                c.drawCircle(l + z * (0.3f + (hsh % 4) * 0.12f), tp + z * 0.5f, z * 0.05f, paint);
                return;
            }
            case 'f': {
                ground(c, Color.rgb(96, 168, 76), hsh, l, tp, r, b);
                tree(c, l + z * 0.3f, tp + z * 0.45f, z * 0.32f, hsh);
                tree(c, l + z * 0.72f, tp + z * 0.7f, z * 0.3f, hsh >> 3);
                return;
            }
            case '^': {
                ground(c, grass, hsh, l, tp, r, b);
                mountain(c, l, tp, z, hsh);
                return;
            }
            case 'T': {
                ground(c, grass, hsh, l, tp, r, b);
                house(c, l + z * 0.08f, tp + z * 0.42f, z * 0.42f, Color.rgb(229, 115, 115));
                house(c, l + z * 0.5f, tp + z * 0.3f, z * 0.42f, Color.rgb(100, 181, 246));
                house(c, l + z * 0.32f, tp + z * 0.6f, z * 0.38f, Color.rgb(255, 202, 40));
                return;
            }
            case 'C': {
                ground(c, grass, hsh, l, tp, r, b);
                mountain(c, l, tp, z, hsh);
                paint.setColor(Color.rgb(45, 35, 40));
                rect.set(l + z * 0.28f, tp + z * 0.45f, r - z * 0.28f, b + z * 0.2f);
                c.drawArc(rect, 180, 180, true, paint);
                c.drawRect(l + z * 0.28f, tp + z * 0.74f, r - z * 0.28f, b, paint);
                return;
            }
            case 'F': {
                ground(c, Color.rgb(222, 196, 150), hsh, l, tp, r, b);
                paint.setColor(Color.rgb(149, 117, 205));
                c.drawRect(l + z * 0.12f, tp + z * 0.3f, r - z * 0.12f, b - z * 0.05f, paint);
                for (int i = 0; i < 3; i++) c.drawRect(l + z * (0.12f + i * 0.29f), tp + z * 0.12f, l + z * (0.3f + i * 0.29f), tp + z * 0.32f, paint);
                paint.setColor(Color.rgb(69, 39, 160));
                rect.set(l + z * 0.38f, tp + z * 0.52f, r - z * 0.38f, b - z * 0.05f + z * 0.1f);
                c.drawRoundRect(rect, z * 0.12f, z * 0.12f, paint);
                paint.setColor(Color.rgb(255, 213, 79));
                c.drawCircle(l + z * 0.5f, tp + z * 0.08f + z * 0.03f * (float) Math.sin(time * 3), z * 0.06f, paint);
                return;
            }
            default: {
                ground(c, grass, hsh, l, tp, r, b);
                if (hsh % 7 == 0) {   // 小花
                    paint.setColor(hsh % 2 == 0 ? Color.rgb(255, 245, 157) : Color.WHITE);
                    float fx = l + z * (0.25f + (hsh % 5) * 0.1f), fy = tp + z * (0.3f + (hsh % 3) * 0.2f);
                    for (int p = 0; p < 4; p++) c.drawCircle(fx + (p % 2 == 0 ? (p == 0 ? -1 : 1) * z * 0.05f : 0), fy + (p % 2 == 1 ? (p == 1 ? -1 : 1) * z * 0.05f : 0), z * 0.04f, paint);
                    paint.setColor(Color.rgb(255, 160, 0));
                    c.drawCircle(fx, fy, z * 0.03f, paint);
                } else if (hsh % 5 == 0) {
                    paint.setColor(Color.rgb(98, 170, 74));
                    c.drawRect(l + z * 0.6f, tp + z * 0.5f, l + z * 0.63f, tp + z * 0.62f, paint);
                    c.drawRect(l + z * 0.68f, tp + z * 0.47f, l + z * 0.71f, tp + z * 0.62f, paint);
                }
            }
        }
    }

    private void tree(Canvas c, float x, float y, float r, int hsh) {
        paint.setColor(Color.rgb(121, 85, 72));
        c.drawRect(x - r * 0.15f, y, x + r * 0.15f, y + r * 0.8f, paint);
        paint.setColor((hsh & 1) == 0 ? Color.rgb(46, 125, 50) : Color.rgb(56, 142, 60));
        c.drawCircle(x, y, r, paint);
        paint.setColor(Color.argb(70, 255, 255, 255));
        c.drawCircle(x - r * 0.3f, y - r * 0.3f, r * 0.35f, paint);
    }

    private void mountain(Canvas c, float l, float t, float z, int hsh) {
        path.reset();
        path.moveTo(l - z * 0.05f, t + z);
        path.lineTo(l + z * 0.5f, t + z * 0.02f);
        path.lineTo(l + z * 1.05f, t + z);
        path.close();
        paint.setColor((hsh & 1) == 0 ? Color.rgb(141, 110, 99) : Color.rgb(131, 102, 92));
        c.drawPath(path, paint);
        path.reset();
        path.moveTo(l + z * 0.5f, t + z * 0.02f);
        path.lineTo(l + z * 1.05f, t + z);
        path.lineTo(l + z * 0.5f, t + z);
        path.close();
        paint.setColor(Color.argb(40, 0, 0, 0));
        c.drawPath(path, paint);
        path.reset();
        path.moveTo(l + z * 0.32f, t + z * 0.34f);
        path.lineTo(l + z * 0.5f, t + z * 0.02f);
        path.lineTo(l + z * 0.68f, t + z * 0.34f);
        path.lineTo(l + z * 0.58f, t + z * 0.3f);
        path.lineTo(l + z * 0.5f, t + z * 0.38f);
        path.lineTo(l + z * 0.42f, t + z * 0.3f);
        path.close();
        paint.setColor(Color.WHITE);
        c.drawPath(path, paint);
    }

    private void house(Canvas c, float l, float t, float w, int roof) {
        paint.setColor(Color.rgb(255, 243, 224));
        c.drawRect(l, t + w * 0.35f, l + w, t + w * 0.9f, paint);
        path.reset();
        path.moveTo(l - w * 0.1f, t + w * 0.4f);
        path.lineTo(l + w * 0.5f, t);
        path.lineTo(l + w * 1.1f, t + w * 0.4f);
        path.close();
        paint.setColor(roof);
        c.drawPath(path, paint);
        paint.setColor(Color.rgb(121, 85, 72));
        c.drawRect(l + w * 0.38f, t + w * 0.58f, l + w * 0.62f, t + w * 0.9f, paint);
    }

    private void cactusSmall(Canvas c, float x, float b, float z) {
        paint.setColor(Color.rgb(102, 187, 106));
        rect.set(x - z * 0.07f, b - z * 0.4f, x + z * 0.07f, b);
        c.drawRoundRect(rect, z * 0.07f, z * 0.07f, paint);
        rect.set(x - z * 0.2f, b - z * 0.3f, x - z * 0.1f, b - z * 0.15f);
        c.drawRoundRect(rect, z * 0.05f, z * 0.05f, paint);
        c.drawRect(x - z * 0.15f, b - z * 0.2f, x, b - z * 0.15f, paint);
    }

    private void townTile(Canvas c, int map, char t, int hsh, float l, float tp, float r, float b, float z) {
        int base;
        switch (map) {
            case MapData.TOWN3: base = (hsh & 1) == 0 ? Color.rgb(244, 220, 160) : Color.rgb(240, 214, 152); break;
            case MapData.TOWN4: base = (hsh & 1) == 0 ? Color.rgb(176, 190, 197) : Color.rgb(168, 182, 190); break;
            case MapData.TOWN2: base = (hsh & 1) == 0 ? Color.rgb(129, 199, 132) : Color.rgb(122, 192, 125); break;
            default: base = (hsh & 1) == 0 ? Color.rgb(139, 205, 100) : Color.rgb(133, 199, 95);
        }
        ground(c, base, hsh, l, tp, r, b);
        switch (t) {
            case 'p': case 'E':
                paint.setColor(map == MapData.TOWN4 ? Color.rgb(144, 164, 174) : Color.rgb(224, 210, 190));
                rect.set(l + z * 0.04f, tp + z * 0.04f, r - z * 0.04f, b - z * 0.04f);
                c.drawRoundRect(rect, z * 0.12f, z * 0.12f, paint);
                if (t == 'E') {
                    paint.setColor(Color.argb((int) (90 + 60 * Math.sin(time * 4)), 255, 255, 255));
                    path.reset();
                    path.moveTo(l + z * 0.3f, tp + z * 0.35f); path.lineTo(l + z * 0.7f, tp + z * 0.35f); path.lineTo(l + z * 0.5f, tp + z * 0.7f); path.close();
                    c.drawPath(path, paint);
                }
                return;
            case 'b':
                for (int i = 0; i < 3; i++) {
                    paint.setColor(i == 0 ? Color.rgb(244, 143, 177) : i == 1 ? Color.rgb(255, 241, 118) : Color.rgb(179, 157, 219));
                    c.drawCircle(l + z * (0.25f + i * 0.25f), tp + z * (0.4f + (i % 2) * 0.25f), z * 0.09f, paint);
                }
                return;
            case 't':
                if (map == MapData.TOWN3) cactusSmall(c, l + z * 0.5f, b - z * 0.1f, z * 1.6f);
                else if (map == MapData.TOWN4) {
                    paint.setColor(Color.rgb(120, 130, 140));
                    c.drawRect(l + z * 0.1f, tp + z * 0.1f, r - z * 0.1f, b - z * 0.1f, paint);
                    paint.setColor(Color.rgb(160, 170, 180));
                    c.drawCircle(l + z * 0.25f, tp + z * 0.25f, z * 0.05f, paint);
                    c.drawCircle(r - z * 0.25f, b - z * 0.25f, z * 0.05f, paint);
                } else tree(c, l + z * 0.5f, tp + z * 0.42f, z * 0.38f, hsh);
                return;
            case '~':
                paint.setColor(Color.rgb(120, 144, 156));
                c.drawRect(l, tp, r + 1, b + 1, paint);
                paint.setColor(Color.rgb(100, 181, 246));
                c.drawRect(l + z * 0.1f, tp + z * 0.1f, r - z * 0.1f, b - z * 0.1f, paint);
                paint.setColor(Color.argb(150, 255, 255, 255));
                c.drawCircle(l + z * 0.5f, tp + z * (0.4f + 0.1f * (float) Math.sin(time * 3 + hsh)), z * 0.07f, paint);
                return;
            case 'h':
                paint.setColor(Color.rgb(255, 236, 210));
                c.drawRect(l, tp, r + 1, b + 1, paint);
                paint.setColor(Color.rgb(239, 154, 154));
                c.drawRect(l, tp, r + 1, tp + z * 0.45f, paint);
                paint.setColor(Color.rgb(229, 115, 115));
                for (int i = 0; i < 3; i++) c.drawRect(l, tp + z * (0.1f + i * 0.13f), r + 1, tp + z * (0.14f + i * 0.13f), paint);
                paint.setColor(Color.rgb(144, 202, 249));
                c.drawRect(l + z * 0.3f, tp + z * 0.58f, r - z * 0.3f, tp + z * 0.82f, paint);
                return;
            case 'H':
                paint.setColor(Color.rgb(188, 143, 108));
                c.drawRect(l, tp, r + 1, b + 1, paint);
                paint.setColor(Color.rgb(161, 120, 88));
                c.drawRect(l, tp + z * 0.45f, r + 1, tp + z * 0.5f, paint);
                return;
            case ':':
                paint.setColor(Color.rgb(215, 180, 140));
                c.drawRect(l, tp, r + 1, b + 1, paint);
                return;
            case 'k':
                paint.setColor(Color.rgb(141, 103, 70));
                c.drawRect(l, tp + z * 0.25f, r + 1, b + 1, paint);
                paint.setColor(Color.rgb(188, 143, 98));
                c.drawRect(l, tp + z * 0.15f, r + 1, tp + z * 0.35f, paint);
                return;
            case 'B':
                paint.setColor(Color.rgb(121, 85, 72));
                c.drawRect(l + z * 0.2f, tp + z * 0.5f, l + z * 0.28f, b, paint);
                c.drawRect(r - z * 0.28f, tp + z * 0.5f, r - z * 0.2f, b, paint);
                paint.setColor(Color.rgb(161, 120, 88));
                rect.set(l + z * 0.08f, tp + z * 0.08f, r - z * 0.08f, tp + z * 0.62f);
                c.drawRoundRect(rect, z * 0.06f, z * 0.06f, paint);
                paint.setColor(Color.rgb(255, 248, 225));
                c.drawRect(l + z * 0.18f, tp + z * 0.16f, l + z * 0.46f, tp + z * 0.5f, paint);
                c.drawRect(l + z * 0.54f, tp + z * 0.16f, r - z * 0.18f, tp + z * 0.5f, paint);
                paint.setColor(Color.rgb(229, 57, 53));
                c.drawCircle(l + z * 0.32f, tp + z * 0.3f, z * 0.06f, paint);
                c.drawCircle(r - z * 0.32f, tp + z * 0.3f, z * 0.06f, paint);
                return;
            default:
        }
    }

    private void caveTile(Canvas c, int map, char t, int hsh, float l, float tp, float r, float b, float z) {
        boolean fort = map == MapData.FORT;
        if (t == '#') {
            ground(c, fort ? Color.rgb(81, 45, 168) : map == MapData.CAVE2 ? Color.rgb(93, 64, 55) : Color.rgb(78, 70, 90), hsh, l, tp, r, b);
            paint.setColor(fort ? Color.rgb(103, 58, 183) : Color.argb(60, 255, 255, 255));
            if (fort) {
                c.drawRect(l + z * 0.04f, tp + z * 0.04f, l + z * 0.48f, tp + z * 0.46f, paint);
                c.drawRect(l + z * 0.52f, tp + z * 0.54f, r - z * 0.04f, b - z * 0.04f, paint);
            } else c.drawCircle(l + z * (0.3f + (hsh % 5) * 0.1f), tp + z * (0.3f + (hsh % 3) * 0.2f), z * 0.12f, paint);
            return;
        }
        ground(c, fort ? ((hsh & 1) == 0 ? Color.rgb(197, 202, 233) : Color.rgb(190, 196, 228))
                : map == MapData.CAVE2 ? Color.rgb(188, 160, 130) : Color.rgb(150, 140, 160), hsh, l, tp, r, b);
        if (fort) {
            paint.setColor(Color.argb(40, 0, 0, 60));
            c.drawRect(l, tp, r + 1, tp + z * 0.04f, paint);
            c.drawRect(l, tp, l + z * 0.04f, b + 1, paint);
        } else if (hsh % 6 == 0) {
            paint.setColor(map == MapData.CAVE2 ? Color.rgb(129, 212, 250) : Color.rgb(206, 147, 216));   // 小水晶
            path.reset();
            float x = l + z * 0.6f, y = tp + z * 0.7f;
            path.moveTo(x, y - z * 0.18f); path.lineTo(x + z * 0.07f, y); path.lineTo(x - z * 0.07f, y); path.close();
            c.drawPath(path, paint);
        }
        if (t == 'N' || t == 'S' || t == 'E') {
            paint.setColor(Color.argb((int) (120 + 60 * Math.sin(time * 4)), 255, 248, 200));
            c.drawCircle(l + z * 0.5f, tp + z * 0.5f, z * 0.32f, paint);
        }
    }

    // ---------------------------------------------------------------- 宝箱（局部坐标，一格 = 100）
    void chest(Canvas c, boolean open) {
        orrect(c, -34, -10, 34, 34, 8, Color.rgb(161, 110, 70), 3);
        rrect(c, -30, 20, 30, 30, 5, Color.argb(50, 40, 20, 10));   // 下半边暗一点
        if (open) {
            orrect(c, -34, -34, 34, -14, 8, Color.rgb(121, 80, 50), 3);
            circle(c, 0, -14, 10, Color.argb(160, 255, 235, 59));
        } else {
            orrect(c, -36, -28, 36, -2, 10, Color.rgb(188, 130, 80), 3);
            rrect(c, -28, -25, 10, -19, 3, Color.argb(110, 255, 255, 255));   // 小高光
            orrect(c, -6, -10, 6, 8, 3, Color.rgb(255, 213, 79), 2);
        }
        line(c, -34, 6, 34, 6, 4, Color.rgb(121, 80, 50));
    }

    // ---------------------------------------------------------------- 角色库：小人用 Toon，小动物 / 怪物用 Critter
    // 调用前画布已经 translate + scale 到局部坐标（原点在脚下中间），这里直接按局部单位画。
    final Toon heroT = makeHero();
    private final Toon[] npcT = new Toon[11];
    final Critter dogC = makeDog();
    private final Critter[] monC = new Critter[20];

    /** 每帧推进所有角色的动画（关节缓动、眨眼、挤压回弹）。 */
    void tick(float dt) {
        heroT.update(dt);
        dogC.update(dt);
        for (Toon t : npcT) if (t != null) t.update(dt);
        for (Critter k : monC) if (k != null) k.update(dt);
    }

    private static Toon makeHero() {   // 小星：红帽子、蓝衣服
        Toon t = new Toon();
        t.hat = Toon.HAT_CAP; t.hatColor = Color.rgb(229, 57, 53);
        t.shirt = Color.rgb(66, 165, 245); t.pants = Color.rgb(66, 66, 110); t.shoes = Color.rgb(255, 202, 40);
        t.rebuild();
        return t;
    }

    private static Critter makeDog() {   // 豆豆
        Critter k = Critter.dog();
        k.body = Color.rgb(255, 204, 128); k.belly = Color.rgb(255, 243, 224); k.inner = Color.rgb(141, 110, 99);
        k.rebuild();
        k.face = -1;
        return k;
    }

    Toon npcToon(int look) {
        if (npcT[look] != null) return npcT[look];
        Toon t = new Toon();
        switch (look) {
            case MapData.L_GRANNY: t.shirt = Color.rgb(171, 71, 188); t.hair = Color.rgb(238, 238, 238); t.hairStyle = Toon.HAIR_BUN; t.skirt = true; break;
            case MapData.L_KID: t.shirt = Color.rgb(255, 112, 67); t.hair = Color.rgb(93, 64, 55); t.hairStyle = Toon.HAIR_SPIKY; t.shorts = true; break;
            case MapData.L_GIRL: t.shirt = Color.rgb(240, 98, 146); t.hair = Color.rgb(78, 52, 46); t.hairStyle = Toon.HAIR_PIGTAIL; t.skirt = true; break;
            case MapData.L_KEEPER: t.shirt = Color.rgb(102, 187, 106); t.hair = Color.rgb(62, 39, 35); t.pants = Color.rgb(121, 85, 72); break;
            case MapData.L_MECH: t.shirt = Color.rgb(84, 110, 122); t.hair = Color.rgb(33, 33, 33); t.hat = Toon.HAT_HELMET; t.hatColor = Color.rgb(255, 193, 7); break;
            case MapData.L_INNKEEP: t.shirt = Color.rgb(255, 183, 77); t.hair = Color.rgb(121, 85, 72); t.hat = Toon.HAT_CHEF; break;
            case MapData.L_MEI: t.shirt = Color.rgb(255, 138, 101); t.hair = Color.rgb(255, 167, 38); t.hairStyle = Toon.HAIR_BOB; t.pants = Color.rgb(84, 110, 122); break;
            case MapData.L_ROBOT: t.skin = Color.rgb(176, 190, 197); t.shirt = Color.rgb(144, 164, 174); t.pants = Color.rgb(96, 125, 139);
                t.hairStyle = Toon.HAIR_NONE; t.hat = Toon.HAT_HELMET; t.hatColor = Color.rgb(120, 144, 156); t.shoes = Color.rgb(84, 110, 122); break;
            case MapData.L_OLD: t.shirt = Color.rgb(141, 110, 99); t.hair = Color.rgb(224, 224, 224); t.pants = Color.rgb(93, 64, 55); break;
            case MapData.L_FISHER: t.shirt = Color.rgb(77, 182, 172); t.hair = Color.rgb(97, 97, 97); t.hat = Toon.HAT_CAP; t.hatColor = Color.rgb(255, 213, 79); break;
            default: t.shirt = Color.WHITE; t.hair = Color.rgb(250, 250, 250); t.hairStyle = Toon.HAIR_SPIKY; t.pants = Color.rgb(96, 125, 139); break;   // 博士
        }
        t.rebuild();
        npcT[look] = t;
        return t;
    }

    /** 小星（局部坐标，原点在脚下中间，大约 100 高）。dir：0 上 1 右 2 下 3 左。 */
    void hero(Canvas c, int dir, float walk) {
        heroT.pose = walk != 0 ? Toon.WALK : Toon.IDLE;
        if (dir == 1) heroT.face = 1; else if (dir == 3) heroT.face = -1;
        heroT.lookFront = dir == 0 || dir == 2;
        heroT.draw(c, 0, 0, 100);
    }

    // ---------------------------------------------------------------- 坦克（俯视，局部坐标，朝右画，原点在中心，大约 90 长）
    void tankTop(Canvas c, float angle, float tread, boolean heroIn, int armorLv, int cannonLv, boolean broken) {
        oval(c, -50, -8, 50, 44, Color.argb(60, 0, 0, 0));
        c.save();
        c.rotate(angle);
        int body = armorColor(armorLv);
        // 履带
        for (int sd = -1; sd <= 1; sd += 2) {
            orrect(c, -46, sd * 30 - 10, 46, sd * 30 + 10, 10, Color.rgb(66, 66, 66), 3);
            for (int i = 0; i < 6; i++) {
                float x = -40 + ((i * 16 + tread * 16) % 96);
                if (x > 38) continue;
                line(c, x, sd * 30 - 8, x, sd * 30 + 8, 3, Color.rgb(110, 110, 110));
            }
        }
        orrect(c, -40, -26, 40, 26, 16, body, 3);
        rrect(c, -40, -26, 40, -10, 12, light(body, 0.25f));
        rrect(c, -36, 12, 36, 24, 10, Color.argb(45, 40, 20, 40));
        // 炮管
        float len = 34 + cannonLv * 4, th = 6 + cannonLv * 0.8f;
        orrect(c, 8, -th, 8 + len, th, th, dark(body, 0.7f), 3);
        orrect(c, 4 + len, -th - 2, 12 + len, th + 2, 3, dark(body, 0.55f), 3);
        ocircle(c, 0, 0, 20, dark(body, 0.85f), 3);
        circle(c, 0, 0, 15, body);
        circle(c, -6, -6, 5, Color.argb(120, 255, 255, 255));
        c.restore();
        if (heroIn) {   // 舱口探出小星的红帽子
            circle(c, -2, -2, 9, Color.rgb(255, 224, 189));
            oval(c, -10, -12, 8, 0, Color.rgb(229, 57, 53));
        }
        if (broken) {
            for (int i = 0; i < 3; i++) {
                float t = (time * 0.8f + i * 0.33f) % 1f;
                circle(c, -6 + i * 6 + t * 10, -20 - t * 50, 8 + t * 10, Color.argb((int) (150 * (1 - t)), 120, 120, 120));
            }
        }
    }

    static int armorColor(int lv) {
        switch (lv) {
            case 1: case 2: return Color.rgb(255, 167, 38);
            case 3: case 4: return Color.rgb(102, 187, 106);
            case 5: case 6: return Color.rgb(66, 165, 245);
            default: return Color.rgb(171, 71, 188);
        }
    }

    // ---------------------------------------------------------------- 坦克（侧面，战斗用；朝左，原点在履带底部中间，大约 300 宽）
    void tankSide(Canvas c, int cannonLv, int armorLv, int engineLv, float recoil, float tread, boolean heroIn, boolean broken) {
        int body = armorColor(armorLv);
        oval(c, -150, -14, 150, 14, Color.argb(70, 0, 0, 0));
        // 履带
        orrect(c, -140, -60, 140, 0, 30, Color.rgb(66, 66, 66), 5);
        for (int i = 0; i < 6; i++) {
            float x = -110 + i * 44;
            circle(c, x, -30, 20, Color.rgb(120, 120, 120));
            circle(c, x, -30, 8, Color.rgb(80, 80, 80));
            float a = tread * 6 + i;
            line(c, x, -30, x + (float) Math.cos(a) * 16, -30 + (float) Math.sin(a) * 16, 3, Color.rgb(90, 90, 90));
        }
        // 车身
        path.reset();
        path.moveTo(-150, -56); path.lineTo(-120, -110); path.lineTo(130, -110); path.lineTo(150, -56); path.close();
        paint.setColor(Toon.OUTLINE);
        paint.setStyle(Paint.Style.FILL_AND_STROKE); paint.setStrokeWidth(10); paint.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(path, paint);
        fill(body);
        c.drawPath(path, paint);
        rrect(c, -136, -70, 140, -58, 6, Color.argb(45, 40, 20, 40));
        rrect(c, -118, -110, 128, -96, 6, light(body, 0.3f));
        // 装甲板（等级高了多几块铆钉）
        for (int i = 0; i < Math.min(6, armorLv); i++) circle(c, -96 + i * 38, -78, 5, dark(body, 0.7f));
        // 引擎排气管（等级越高越多）
        int pipes = 1 + (engineLv - 1) / 3;
        for (int i = 0; i < pipes; i++) {
            rrect(c, 120 + i * 4, -150 + i * 10, 136 + i * 4, -104, 5, Color.rgb(120, 120, 120));
            float t = (time * 1.5f + i * 0.4f) % 1f;
            circle(c, 128 + i * 4 + t * 20, -156 + i * 10 - t * 40, 6 + t * 10, Color.argb((int) (110 * (1 - t)), 200, 200, 200));
        }
        // 炮管
        float len = 120 + cannonLv * 12, th = 9 + cannonLv * 1.2f;
        float bx = -30 + recoil * 26;
        orrect(c, bx - len, -158 - th, bx, -158 + th, th, dark(body, 0.65f), 5);
        orrect(c, bx - len - 10, -158 - th - 5, bx - len + 14, -158 + th + 5, 5, dark(body, 0.5f), 5);
        if (cannonLv >= 5) line(c, bx - len + 20, -158, bx - 10, -158, 3, Color.argb(160, 255, 255, 255));
        // 炮塔
        rect.set(-85, -215, 95, -95);
        paint.setColor(Toon.OUTLINE);
        c.drawArc(rect, 180, 180, true, paint);
        rect.set(-80, -210, 90, -100);
        fill(dark(body, 0.88f));
        c.drawArc(rect, 180, 180, true, paint);
        oval(c, -50, -196, -10, -176, Color.argb(110, 255, 255, 255));
        rrect(c, -82, -120, 92, -100, 8, dark(body, 0.8f));
        // 名字小牌子
        rrect(c, -30, -150, 40, -128, 6, Color.argb(200, 255, 255, 255));
        if (heroIn && !broken) {   // 小星从舱口探出来
            circle(c, 20, -222, 22, Color.rgb(255, 224, 189));
            oval(c, -4, -250, 44, -222, Color.rgb(229, 57, 53));
            rrect(c, -16, -230, 24, -222, 4, Color.rgb(198, 40, 40));
            circle(c, 10, -216, 4, Color.rgb(40, 40, 50));
            circle(c, 26, -216, 4, Color.rgb(40, 40, 50));
            rrect(c, -10, -206, 50, -196, 5, dark(body, 0.6f));
        }
        if (broken) {
            for (int i = 0; i < 4; i++) {
                float t = (time * 0.7f + i * 0.25f) % 1f;
                circle(c, -20 + i * 20 + t * 30, -200 - t * 120, 16 + t * 24, Color.argb((int) (150 * (1 - t)), 110, 110, 110));
            }
        }
    }

    // ---------------------------------------------------------------- 村民（局部坐标，原点在脚下中间）
    void npc(Canvas c, int look, float t) { npc(c, look, t, Toon.IDLE); }

    void npc(Canvas c, int look, float t, int pose) {
        Toon n = npcToon(look);
        n.pose = pose;
        n.lookFront = true;
        n.draw(c, 0, 0, 100);
    }

    // ---------------------------------------------------------------- 豆豆（局部坐标，原点在脚下中间，朝左）
    void dog(Canvas c, int pose) {
        dogC.pose = pose;
        dogC.face = -1;
        dogC.draw(c, 0, 0, 92);
    }

    /** 站着的人（战斗里下车时用）：小星 / 小美。原点在脚下，朝左。 */
    void person(Canvas c, boolean mei, int pose) {
        Toon p = mei ? npcToon(MapData.L_MEI) : heroT;
        p.pose = pose;
        p.face = -1;
        p.lookFront = false;
        p.draw(c, 0, 0, 100);
    }

    // ---------------------------------------------------------------- 怪物（局部坐标，原点在脚下中间，面朝右边的玩家）
    /** 各种怪物都用 Critter：靠形状、耳朵和颜色区分。 */
    static Critter makeMonster(int kind) {
        Critter k;
        switch (kind) {
            case Data.K_GOO: k = Critter.slime(); k.ears = Critter.EAR_NONE; break;
            case Data.K_BUG: k = Critter.slime(); k.legs = 2; k.ears = Critter.EAR_ANTENNA; break;
            case Data.K_SHROOM: k = Critter.monster(); k.ears = Critter.EAR_TUFT; break;
            case Data.K_BAT: k = Critter.monster(); k.ears = Critter.EAR_CAT; k.wings = true; break;
            case Data.K_ROCK: k = Critter.bear(); k.ears = Critter.EAR_NONE; k.tail = Critter.TAIL_NONE; k.snout = false; break;
            case Data.K_BIRD: k = Critter.chick(); break;
            case Data.K_STUMP: k = Critter.bear(); k.ears = Critter.EAR_TUFT; k.tail = Critter.TAIL_NONE; break;
            case Data.K_WORM: k = Critter.frog(); k.ears = Critter.EAR_NONE; break;
            case Data.K_CACTUS: k = Critter.frog(); k.ears = Critter.EAR_TUFT; k.accent = Color.rgb(244, 143, 177); break;
            case Data.K_SOLAR: k = Critter.mouse(); k.ears = Critter.EAR_ANTENNA; k.whiskers = false; k.tail = Critter.TAIL_NONE; break;
            case Data.K_DRILL: k = Critter.mouse(); k.snout = true; break;
            case Data.K_DOGBOT: k = Critter.dog(); k.ears = Critter.EAR_ANTENNA; break;
            case Data.K_DUCK: k = Critter.chick(); k.ears = Critter.EAR_NONE; break;
            case Data.K_BOX: k = Critter.bear(); k.ears = Critter.EAR_NONE; k.tail = Critter.TAIL_NONE; break;
            case Data.K_GUARD: k = Critter.bear(); k.ears = Critter.EAR_HORNS; k.tail = Critter.TAIL_NONE; k.snout = false; break;
            case Data.K_UFO: k = Critter.slime(); break;
            case Data.K_BEAR: k = Critter.bear(); break;
            case Data.K_BLIMP: k = Critter.monster(); k.ears = Critter.EAR_NONE; k.wings = true; break;
            case Data.K_CRAB: k = Critter.monster(); k.ears = Critter.EAR_ANTENNA; break;
            default: k = Critter.monster(); break;   // 咕噜巨像
        }
        k.rebuild();
        return k;
    }

    static float monsterSize(int kind) {
        switch (kind) {
            case Data.K_GIANT: return 360;
            case Data.K_BEAR: return 200;
            case Data.K_BLIMP: case Data.K_CRAB: return 200;
            default: return 160;
        }
    }

    void monster(Canvas c, int kind, int color, float t) {
        if (monC[kind] == null) monC[kind] = makeMonster(kind);
        monster(c, monC[kind], kind, color);
    }

    /** 画一只指定的怪物（战斗里每个位置有自己的一份，受伤闪白各管各的）。 */
    void monster(Canvas c, Critter k, int kind, int color) {
        if (k.body != color) {
            k.body = color;
            k.belly = light(color, 0.6f);
            if (kind == Data.K_BEAR || kind == Data.K_DOGBOT) k.inner = light(color, 0.6f);
            k.rebuild();
        }
        k.draw(c, 0, 0, monsterSize(kind));
    }

}
