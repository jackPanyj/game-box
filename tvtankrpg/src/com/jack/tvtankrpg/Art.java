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
    /** 被打中时怪物闪白（0~1）。 */
    float flash;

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

    /** 颜色：闪白时往白色混。 */
    int col(int c) {
        if (flash <= 0) return c;
        float f = Math.min(1, flash);
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return Color.argb(Color.alpha(c), (int) (r + (255 - r) * f), (int) (g + (255 - g) * f), (int) (b + (255 - b) * f));
    }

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

    /** 一双圆眼睛（会眨眼）。 */
    void eyes(Canvas c, float x, float y, float r, float gap, float seed) {
        boolean blink = ((time + seed) % 3.4f) < 0.12f;
        for (int sd = -1; sd <= 1; sd += 2) {
            float ex = x + sd * gap / 2;
            if (blink) { line(c, ex - r, y, ex + r, y, r * 0.35f, Color.rgb(40, 40, 40)); continue; }
            circle(c, ex, y, r, Color.WHITE);
            circle(c, ex + r * 0.15f, y + r * 0.1f, r * 0.62f, Color.rgb(40, 40, 50));
            circle(c, ex + r * 0.35f, y - r * 0.25f, r * 0.24f, Color.WHITE);
        }
    }

    void smile(Canvas c, float x, float y, float w) { arc(c, x - w, y - w * 0.6f, x + w, y + w * 0.6f, 20, 140, w * 0.28f, Color.rgb(60, 40, 40)); }

    void cheeks(Canvas c, float x, float y, float gap, float r) {
        circle(c, x - gap / 2, y, r, Color.argb(120, 255, 138, 128));
        circle(c, x + gap / 2, y, r, Color.argb(120, 255, 138, 128));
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
        rrect(c, -34, -10, 34, 34, 8, Color.rgb(161, 110, 70));
        if (open) {
            rrect(c, -34, -34, 34, -14, 8, Color.rgb(121, 80, 50));
            circle(c, 0, -14, 10, Color.argb(160, 255, 235, 59));
        } else {
            rrect(c, -36, -28, 36, -2, 10, Color.rgb(188, 130, 80));
            rrect(c, -6, -10, 6, 8, 3, Color.rgb(255, 213, 79));
        }
        line(c, -34, 6, 34, 6, 4, Color.rgb(121, 80, 50));
    }

    // ---------------------------------------------------------------- 小星（局部坐标，原点在脚下中间，大约 90 高）
    void hero(Canvas c, int dir, float walk) {
        float bob = (float) Math.abs(Math.sin(walk * Math.PI)) * -5;
        oval(c, -22, -6, 22, 6, Color.argb(60, 0, 0, 0));
        // 腿
        float lg = (float) Math.sin(walk * Math.PI) * 6;
        rrect(c, -13, -26 + bob, -3, -2 + (dir == 1 || dir == 3 ? lg : 0), 4, Color.rgb(66, 66, 110));
        rrect(c, 3, -26 + bob, 13, -2 - (dir == 1 || dir == 3 ? lg : 0), 4, Color.rgb(66, 66, 110));
        // 身体
        rrect(c, -18, -52 + bob, 18, -22 + bob, 10, Color.rgb(66, 165, 245));
        rrect(c, -18, -34 + bob, 18, -22 + bob, 6, Color.rgb(255, 202, 40));   // 腰带
        // 头
        circle(c, 0, -70 + bob, 22, Color.rgb(255, 224, 189));
        if (dir == 0) {   // 背面：帽子盖住
            oval(c, -24, -96 + bob, 24, -64 + bob, Color.rgb(229, 57, 53));
            return;
        }
        oval(c, -24, -96 + bob, 24, -70 + bob, Color.rgb(229, 57, 53));
        if (dir == 2) {
            rrect(c, -24, -76 + bob, 24, -68 + bob, 4, Color.rgb(198, 40, 40));
            eyes(c, 0, -62 + bob, 4.5f, 18, 0.3f);
            cheeks(c, 0, -55 + bob, 28, 4);
        } else {
            float sd = dir == 1 ? 1 : -1;
            rrect(c, sd > 0 ? 0 : -34, -76 + bob, sd > 0 ? 34 : 0, -68 + bob, 4, Color.rgb(198, 40, 40));
            circle(c, sd * 9, -63 + bob, 4, Color.rgb(40, 40, 50));
            circle(c, sd * 12, -55 + bob, 4, Color.argb(120, 255, 138, 128));
        }
    }

    // ---------------------------------------------------------------- 坦克（俯视，局部坐标，朝右画，原点在中心，大约 90 长）
    void tankTop(Canvas c, float angle, float tread, boolean heroIn, int armorLv, int cannonLv, boolean broken) {
        oval(c, -50, -8, 50, 44, Color.argb(60, 0, 0, 0));
        c.save();
        c.rotate(angle);
        int body = armorColor(armorLv);
        // 履带
        for (int sd = -1; sd <= 1; sd += 2) {
            rrect(c, -46, sd * 30 - 10, 46, sd * 30 + 10, 10, Color.rgb(66, 66, 66));
            for (int i = 0; i < 6; i++) {
                float x = -40 + ((i * 16 + tread * 16) % 96);
                if (x > 38) continue;
                line(c, x, sd * 30 - 8, x, sd * 30 + 8, 3, Color.rgb(110, 110, 110));
            }
        }
        rrect(c, -40, -26, 40, 26, 16, body);
        rrect(c, -40, -26, 40, -10, 12, light(body, 0.25f));
        // 炮管
        float len = 34 + cannonLv * 4, th = 6 + cannonLv * 0.8f;
        rrect(c, 8, -th, 8 + len, th, th, dark(body, 0.7f));
        rrect(c, 4 + len, -th - 2, 12 + len, th + 2, 3, dark(body, 0.55f));
        circle(c, 0, 0, 20, dark(body, 0.85f));
        circle(c, 0, 0, 15, body);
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
        rrect(c, -140, -60, 140, 0, 30, Color.rgb(66, 66, 66));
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
        fill(body);
        c.drawPath(path, paint);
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
        rrect(c, bx - len, -158 - th, bx, -158 + th, th, dark(body, 0.65f));
        rrect(c, bx - len - 10, -158 - th - 5, bx - len + 14, -158 + th + 5, 5, dark(body, 0.5f));
        if (cannonLv >= 5) line(c, bx - len + 20, -158, bx - 10, -158, 3, Color.argb(160, 255, 255, 255));
        // 炮塔
        rect.set(-80, -210, 90, -100);
        fill(dark(body, 0.88f));
        c.drawArc(rect, 180, 180, true, paint);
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
    void npc(Canvas c, int look, float t) {
        float bob = (float) Math.sin(t * 2.4f) * 2;
        oval(c, -22, -6, 22, 6, Color.argb(60, 0, 0, 0));
        if (look == MapData.L_ROBOT) {
            rrect(c, -22, -60 + bob, 22, -4, 10, Color.rgb(144, 164, 174));
            rrect(c, -20, -98 + bob, 20, -62 + bob, 10, Color.rgb(176, 190, 197));
            line(c, 0, -98 + bob, 0, -112 + bob, 3, Color.rgb(120, 120, 120));
            circle(c, 0, -114 + bob, 5, Color.rgb(255, 82, 82));
            rrect(c, -14, -88 + bob, 14, -72 + bob, 6, Color.rgb(38, 50, 56));
            circle(c, -6, -80 + bob, 3.5f, Color.rgb(128, 222, 234));
            circle(c, 6, -80 + bob, 3.5f, Color.rgb(128, 222, 234));
            return;
        }
        int shirt, hair, skin = Color.rgb(255, 224, 189);
        switch (look) {
            case MapData.L_GRANNY: shirt = Color.rgb(171, 71, 188); hair = Color.rgb(238, 238, 238); break;
            case MapData.L_KID: shirt = Color.rgb(255, 112, 67); hair = Color.rgb(93, 64, 55); break;
            case MapData.L_GIRL: shirt = Color.rgb(240, 98, 146); hair = Color.rgb(78, 52, 46); break;
            case MapData.L_KEEPER: shirt = Color.rgb(102, 187, 106); hair = Color.rgb(62, 39, 35); break;
            case MapData.L_MECH: shirt = Color.rgb(84, 110, 122); hair = Color.rgb(33, 33, 33); break;
            case MapData.L_INNKEEP: shirt = Color.rgb(255, 183, 77); hair = Color.rgb(121, 85, 72); break;
            case MapData.L_MEI: shirt = Color.rgb(255, 138, 101); hair = Color.rgb(255, 167, 38); break;
            case MapData.L_OLD: shirt = Color.rgb(141, 110, 99); hair = Color.rgb(224, 224, 224); break;
            case MapData.L_FISHER: shirt = Color.rgb(77, 182, 172); hair = Color.rgb(97, 97, 97); break;
            default: shirt = Color.WHITE; hair = Color.rgb(250, 250, 250); break;   // 博士：白大褂、乱头发
        }
        rrect(c, -18, -54 + bob, 18, -4, 12, shirt);
        if (look == MapData.L_KEEPER || look == MapData.L_INNKEEP) rrect(c, -12, -44 + bob, 12, -6, 6, Color.WHITE);   // 围裙
        circle(c, 0, -72 + bob, 21, skin);
        switch (look) {
            case MapData.L_GRANNY: circle(c, 0, -96 + bob, 11, hair); oval(c, -22, -94 + bob, 22, -72 + bob, hair); break;
            case MapData.L_GIRL: oval(c, -22, -94 + bob, 22, -74 + bob, hair); circle(c, -24, -74 + bob, 8, hair); circle(c, 24, -74 + bob, 8, hair); break;
            case MapData.L_MECH: oval(c, -23, -96 + bob, 23, -74 + bob, Color.rgb(255, 193, 7)); rrect(c, -4, -98 + bob, 4, -90 + bob, 2, Color.rgb(255, 160, 0)); break;
            case MapData.L_MEI:
                oval(c, -22, -95 + bob, 22, -74 + bob, hair); circle(c, 22, -80 + bob, 9, hair);
                rrect(c, -20, -90 + bob, 20, -82 + bob, 4, Color.rgb(84, 110, 122));
                circle(c, -8, -86 + bob, 6, Color.rgb(129, 212, 250)); circle(c, 8, -86 + bob, 6, Color.rgb(129, 212, 250));
                break;
            case MapData.L_OLD: oval(c, -20, -92 + bob, 20, -80 + bob, hair); oval(c, -12, -62 + bob, 12, -46 + bob, hair); break;
            case MapData.L_FISHER: oval(c, -30, -90 + bob, 30, -80 + bob, Color.rgb(255, 213, 79)); oval(c, -16, -102 + bob, 16, -84 + bob, Color.rgb(255, 213, 79)); break;
            case MapData.L_DOCTOR:
                for (int i = 0; i < 6; i++) circle(c, -20 + i * 8, -92 + bob - (i % 2) * 6, 9, hair);
                circle(c, -8, -74 + bob, 7, Color.rgb(179, 229, 252)); circle(c, 8, -74 + bob, 7, Color.rgb(179, 229, 252));
                break;
            default: oval(c, -22, -94 + bob, 22, -76 + bob, hair);
        }
        if (look != MapData.L_DOCTOR) eyes(c, 0, -70 + bob, 4, 16, look * 0.7f);
        else { circle(c, -8, -74 + bob, 3, Color.rgb(40, 40, 50)); circle(c, 8, -74 + bob, 3, Color.rgb(40, 40, 50)); }
        if (look != MapData.L_OLD) smile(c, 0, -60 + bob, 6);
        cheeks(c, 0, -62 + bob, 28, 4);
    }

    // ---------------------------------------------------------------- 豆豆（局部坐标，原点在脚下中间，朝左）
    void dog(Canvas c, float t, boolean jump) {
        float hop = jump ? -Math.abs((float) Math.sin(t * 9)) * 20 : 0;
        oval(c, -34, -6, 34, 6, Color.argb(60, 0, 0, 0));
        int fur = Color.rgb(255, 204, 128);
        rrect(c, -30, -44 + hop, 30, -12 + hop, 16, fur);
        for (int i = 0; i < 4; i++) rrect(c, -26 + i * 15, -18 + hop, -18 + i * 15, 0 + hop, 4, dark(fur, 0.85f));
        float wag = (float) Math.sin(t * 12) * 12;
        line(c, 28, -36 + hop, 40, -54 + hop + wag * 0.3f, 7, fur);
        circle(c, -30, -52 + hop, 20, fur);
        oval(c, -50, -70 + hop, -36, -40 + hop, Color.rgb(141, 110, 99));
        oval(c, -24, -72 + hop, -10, -44 + hop, Color.rgb(141, 110, 99));
        circle(c, -38, -54 + hop, 3.5f, Color.rgb(40, 40, 50));
        circle(c, -24, -54 + hop, 3.5f, Color.rgb(40, 40, 50));
        circle(c, -44, -44 + hop, 4.5f, Color.rgb(40, 40, 50));
        rrect(c, -40, -36 + hop, -18, -30 + hop, 3, Color.rgb(229, 57, 53));   // 红项圈
    }

    /** 站着的人（战斗里下车时用）：小星 / 小美。原点在脚下，朝左。 */
    void person(Canvas c, boolean mei, float t) {
        if (mei) { npc(c, MapData.L_MEI, t); return; }
        hero(c, 3, 0);
    }

    // ---------------------------------------------------------------- 怪物（局部坐标，原点在脚下中间，大约 160 宽 150 高，面朝右边的玩家）
    void monster(Canvas c, int kind, int color, float t) {
        float br = (float) Math.sin(t * 3) * 0.04f;
        oval(c, -70, -10, 70, 10, Color.argb(60, 0, 0, 0));
        switch (kind) {
            case Data.K_GOO: {
                c.save(); c.scale(1 + br, 1 - br, 0, 0);
                path.reset();
                path.moveTo(-72, 0);
                path.cubicTo(-80, -70, -40, -120, 0, -120);
                path.cubicTo(40, -120, 80, -70, 72, 0);
                path.close();
                fill(color); c.drawPath(path, paint);
                oval(c, -40, -104, -10, -80, Color.argb(120, 255, 255, 255));
                eyes(c, 10, -62, 12, 40, 0.2f);
                smile(c, 10, -38, 12);
                cheeks(c, 10, -44, 64, 7);
                c.restore();
                return;
            }
            case Data.K_BUG: {
                for (int i = -1; i <= 1; i++) {
                    float lg = (float) Math.sin(t * 10 + i) * 4;
                    line(c, i * 24, -30, i * 30 - 10, -4 + lg, 5, dark(color, 0.6f));
                    line(c, i * 24, -30, i * 30 + 10, -4 - lg, 5, dark(color, 0.6f));
                }
                oval(c, -56, -80, 56, -24, color);
                oval(c, -40, -74, 10, -50, Color.argb(90, 255, 255, 255));
                line(c, 30, -76, 44, -110, 4, dark(color, 0.6f));
                circle(c, 44, -112, 8, Color.rgb(255, 213, 79));
                rrect(c, 4, -70, 54, -40, 12, Color.rgb(38, 50, 56));
                circle(c, 18, -55, 6, Color.rgb(128, 222, 234));
                circle(c, 40, -55, 6, Color.rgb(128, 222, 234));
                return;
            }
            case Data.K_SHROOM: {
                c.save(); c.scale(1 - br, 1 + br, 0, 0);
                rrect(c, -34, -70, 34, 0, 20, Color.rgb(255, 236, 179));
                path.reset(); rect.set(-80, -150, 80, -40); path.addArc(rect, 180, 180); path.close();
                fill(color); c.drawPath(path, paint);
                circle(c, -40, -110, 12, Color.WHITE); circle(c, 10, -128, 10, Color.WHITE); circle(c, 44, -100, 13, Color.WHITE);
                eyes(c, 6, -44, 8, 26, 1.1f);
                smile(c, 6, -26, 8);
                c.restore();
                return;
            }
            case Data.K_BAT: {
                float fl = (float) Math.sin(t * 12) * 26, hv = (float) Math.sin(t * 3) * 8;
                for (int sd = -1; sd <= 1; sd += 2) {
                    path.reset();
                    path.moveTo(sd * 30, -90 + hv); path.lineTo(sd * 96, -120 + hv - fl); path.lineTo(sd * 80, -70 + hv); path.lineTo(sd * 56, -84 + hv); path.close();
                    fill(Color.rgb(121, 85, 72)); c.drawPath(path, paint);
                }
                rrect(c, -12, -140 + hv, 12, -126 + hv, 4, Color.rgb(93, 64, 55));
                circle(c, 0, -90 + hv, 40, color);
                circle(c, 0, -90 + hv, 26, Color.argb(130, 255, 255, 200));
                eyes(c, 6, -92 + hv, 8, 28, 0.6f);
                return;
            }
            case Data.K_ROCK: {
                path.reset();
                path.moveTo(-70, 0); path.lineTo(-76, -50); path.lineTo(-40, -96); path.lineTo(20, -104); path.lineTo(66, -70); path.lineTo(72, 0); path.close();
                fill(color); c.drawPath(path, paint);
                circle(c, -34, -70, 10, light(color, 0.3f));
                arc(c, -4, -60, 16, -50, 0, 180, 4, Color.rgb(60, 40, 40));
                arc(c, 26, -60, 46, -50, 0, 180, 4, Color.rgb(60, 40, 40));
                smile(c, 22, -34, 8);
                return;
            }
            case Data.K_BIRD: {
                float hop = -Math.abs((float) Math.sin(t * 4)) * 10;
                line(c, -14, -30 + hop, -18, 0, 5, Color.rgb(255, 160, 0));
                line(c, 14, -30 + hop, 18, 0, 5, Color.rgb(255, 160, 0));
                rrect(c, -46, -120 + hop, 46, -28 + hop, 20, color);
                for (int i = 0; i < 3; i++) line(c, -46, -100 + i * 26 + hop, 46, -100 + i * 26 + hop, 3, dark(color, 0.8f));
                path.reset(); path.moveTo(44, -88 + hop); path.lineTo(76, -78 + hop); path.lineTo(44, -68 + hop); path.close();
                fill(Color.rgb(255, 167, 38)); c.drawPath(path, paint);
                oval(c, -64, -90 + hop + (float) Math.sin(t * 10) * 6, -36, -56 + hop, dark(color, 0.85f));
                eyes(c, 16, -96 + hop, 9, 30, 0.9f);
                return;
            }
            case Data.K_STUMP: {
                rrect(c, -60, -110, 60, 0, 24, color);
                oval(c, -60, -126, 60, -96, light(color, 0.35f));
                arc(c, -40, -120, 40, -102, 0, 360, 3, color);
                line(c, 30, -118, 44, -150, 5, Color.rgb(104, 159, 56));
                oval(c, 40, -166, 70, -146, Color.rgb(139, 195, 74));
                eyes(c, 6, -66, 10, 34, 1.7f);
                smile(c, 6, -42, 10);
                return;
            }
            case Data.K_WORM: {
                oval(c, -86, -26, 86, 8, Color.rgb(215, 180, 110));
                for (int i = 3; i >= 0; i--) {
                    float a = (float) (Math.PI * (0.15 + i * 0.22)), wob = (float) Math.sin(t * 3 + i) * 4;
                    float x = -60 + i * 34, y = -30 - (float) Math.sin(a) * 70 + wob;
                    circle(c, x, y, 30 - i * 1.5f, i % 2 == 0 ? color : dark(color, 0.9f));
                }
                circle(c, 46, -116, 36, color);
                eyes(c, 54, -124, 10, 32, 2.1f);
                smile(c, 56, -100, 10);
                cheeks(c, 56, -106, 52, 6);
                return;
            }
            case Data.K_CACTUS: {
                float roll = (float) Math.sin(t * 2) * 6;
                c.save(); c.rotate(roll, 0, -60);
                for (int i = 0; i < 12; i++) {
                    double a = i * Math.PI / 6;
                    line(c, (float) Math.cos(a) * 54, -60 + (float) Math.sin(a) * 54, (float) Math.cos(a) * 70, -60 + (float) Math.sin(a) * 70, 4, Color.rgb(255, 245, 157));
                }
                circle(c, 0, -60, 58, color);
                for (int i = 0; i < 5; i++) circle(c, (float) Math.cos(i * 1.26) * 10, -122 + (float) Math.sin(i * 1.26) * 10, 9, Color.rgb(244, 143, 177));
                circle(c, 0, -122, 6, Color.rgb(255, 235, 59));
                eyes(c, 8, -64, 9, 30, 2.6f);
                smile(c, 8, -42, 8);
                c.restore();
                return;
            }
            case Data.K_SOLAR: {
                rrect(c, -44, -96, 44, -10, 14, color);
                rrect(c, -34, -10, -14, 0, 4, dark(color, 0.6f)); rrect(c, 14, -10, 34, 0, 4, dark(color, 0.6f));
                c.save(); c.rotate((float) Math.sin(t * 2) * 8, 0, -100);
                rrect(c, -64, -132, 64, -104, 4, Color.rgb(48, 63, 159));
                for (int i = 1; i < 4; i++) line(c, -64 + i * 32, -132, -64 + i * 32, -104, 2, Color.rgb(121, 134, 203));
                c.restore();
                line(c, 0, -104, 0, -96, 6, Color.GRAY);
                rrect(c, -24, -80, 36, -50, 10, Color.rgb(38, 50, 56));
                circle(c, -6, -65, 6, Color.rgb(255, 241, 118)); circle(c, 18, -65, 6, Color.rgb(255, 241, 118));
                line(c, -44, -60, -66, -40 + (float) Math.sin(t * 5) * 8, 7, dark(color, 0.7f));
                return;
            }
            case Data.K_DRILL: {
                oval(c, -66, -110, 40, -6, color);
                path.reset(); path.moveTo(30, -84); path.lineTo(96, -58); path.lineTo(30, -32); path.close();
                fill(Color.rgb(176, 190, 197)); c.drawPath(path, paint);
                float sp = (t * 8) % 1f;
                for (int i = 0; i < 3; i++) { float x = 36 + ((i / 3f + sp) % 1f) * 56; line(c, x, -80 + (x - 30) * 0.4f, x + 6, -36 - (x - 30) * 0.4f, 3, Color.rgb(120, 144, 156)); }
                eyes(c, 2, -72, 9, 30, 3.1f);
                circle(c, 26, -50, 6, Color.rgb(240, 98, 146));
                oval(c, -50, -20, -24, 0, dark(color, 0.8f)); oval(c, -4, -20, 22, 0, dark(color, 0.8f));
                return;
            }
            case Data.K_DOGBOT: {
                rrect(c, -60, -76, 36, -24, 18, color);
                for (int i = 0; i < 4; i++) rrect(c, -54 + i * 24, -30, -42 + i * 24, 0, 4, dark(color, 0.7f));
                rrect(c, 14, -112, 74, -56, 16, color);
                oval(c, 16, -124, 34, -96, dark(color, 0.75f)); oval(c, 54, -124, 72, -96, dark(color, 0.75f));
                circle(c, 70, -76, 6, Color.rgb(40, 40, 50));
                eyes(c, 46, -88, 7, 22, 3.3f);
                c.save(); c.rotate(t * 200, -64, -70);
                rrect(c, -90, -76, -64, -64, 4, Color.rgb(255, 213, 79)); rrect(c, -82, -96, -72, -44, 4, Color.rgb(255, 213, 79));
                c.restore();
                return;
            }
            case Data.K_DUCK: {
                oval(c, -66, -84, 50, -10, color);
                circle(c, 36, -100, 32, color);
                path.reset(); path.moveTo(62, -100); path.lineTo(96, -92); path.lineTo(62, -84); path.close();
                fill(Color.rgb(255, 152, 0)); c.drawPath(path, paint);
                for (int i = 0; i < 4; i++) circle(c, -40 + i * 22, -50, 4, dark(color, 0.7f));
                oval(c, -40, -70, 0, -40, dark(color, 0.9f));
                eyes(c, 40, -106, 8, 22, 3.7f);
                rrect(c, -10, -10, 2, 0, 3, Color.rgb(255, 152, 0)); rrect(c, 14, -10, 26, 0, 3, Color.rgb(255, 152, 0));
                return;
            }
            case Data.K_BOX: {
                float sq = (float) Math.abs(Math.sin(t * 4)), up = sq * -24;
                for (int i = 0; i < 4; i++) line(c, -20, -6 - i * (8 + sq * 6), 20, -10 - i * (8 + sq * 6), 6, Color.rgb(158, 158, 158));
                rrect(c, -60, -140 + up, 60, -40 + up, 14, color);
                rrect(c, -64, -148 + up, 64, -128 + up, 8, dark(color, 0.8f));
                line(c, 0, -128 + up, 0, -40 + up, 4, Color.rgb(255, 213, 79));
                eyes(c, 6, -94 + up, 10, 40, 4.1f);
                smile(c, 6, -66 + up, 10);
                return;
            }
            case Data.K_GUARD: {
                rrect(c, -46, -150, 46, -20, 22, color);
                rrect(c, -40, -20, -14, 0, 6, dark(color, 0.6f)); rrect(c, 14, -20, 40, 0, 6, dark(color, 0.6f));
                rrect(c, -34, -134, 40, -100, 16, Color.rgb(38, 50, 56));
                float sweep = (float) Math.sin(t * 2) * 18;
                circle(c, 4 + sweep, -117, 9, Color.rgb(128, 222, 234));
                line(c, -46, -90, -72, -60 + (float) Math.sin(t * 4) * 10, 9, dark(color, 0.75f));
                line(c, 46, -90, 72, -60 - (float) Math.sin(t * 4) * 10, 9, dark(color, 0.75f));
                circle(c, 0, -60, 12, Color.rgb(255, 213, 79));
                return;
            }
            case Data.K_UFO: {
                float hv = (float) Math.sin(t * 3) * 10;
                oval(c, -40, -150 + hv, 40, -86 + hv, Color.argb(170, 178, 235, 242));
                eyes(c, 0, -112 + hv, 8, 24, 4.5f);
                oval(c, -84, -100 + hv, 84, -60 + hv, color);
                for (int i = 0; i < 5; i++) circle(c, -56 + i * 28, -80 + hv, 6, ((int) (t * 4) + i) % 2 == 0 ? Color.rgb(255, 241, 118) : Color.WHITE);
                return;
            }
            case Data.K_BEAR: {
                circle(c, -50, -170, 24, dark(color, 0.85f)); circle(c, 50, -170, 24, dark(color, 0.85f));
                rrect(c, -80, -150, 80, 0, 60, color);
                oval(c, -50, -100, 50, -10, light(color, 0.35f));
                circle(c, 0, -110, 26, light(color, 0.5f));
                circle(c, 0, -118, 9, Color.rgb(60, 60, 70));
                boolean sleepy = ((int) (t / 2)) % 2 == 0;
                if (sleepy) { arc(c, -40, -140, -18, -128, 0, 180, 4, Color.rgb(40, 40, 50)); arc(c, 18, -140, 40, -128, 0, 180, 4, Color.rgb(40, 40, 50)); }
                else eyes(c, 0, -134, 8, 58, 5.1f);
                for (int i = 0; i < 4; i++) circle(c, -60 + i * 40, -20, 6, dark(color, 0.6f));
                return;
            }
            case Data.K_BLIMP: {
                float hv = (float) Math.sin(t * 2) * 10;
                path.reset(); path.moveTo(-110, -150 + hv); path.lineTo(-150, -190 + hv); path.lineTo(-150, -110 + hv); path.close();
                fill(dark(color, 0.8f)); c.drawPath(path, paint);
                oval(c, -130, -200 + hv, 120, -100 + hv, color);
                oval(c, -90, -190 + hv, 40, -164 + hv, Color.argb(90, 255, 255, 255));
                path.reset(); path.moveTo(-10, -180 + hv); path.lineTo(-30, -146 + hv); path.lineTo(-10, -148 + hv); path.lineTo(-24, -116 + hv); path.lineTo(14, -156 + hv); path.lineTo(-4, -154 + hv); path.close();
                fill(Color.rgb(255, 235, 59)); c.drawPath(path, paint);
                rrect(c, -40, -100 + hv, 40, -70 + hv, 10, Color.rgb(121, 85, 72));
                eyes(c, 70, -156 + hv, 12, 36, 5.5f);
                smile(c, 72, -128 + hv, 12);
                return;
            }
            case Data.K_CRAB: {
                for (int i = 0; i < 3; i++) for (int sd = -1; sd <= 1; sd += 2)
                    line(c, sd * (30 + i * 20), -40, sd * (60 + i * 26), (float) Math.sin(t * 8 + i) * 4, 7, dark(color, 0.75f));
                oval(c, -100, -120, 100, -20, color);
                oval(c, -70, -110, 10, -80, Color.argb(80, 255, 255, 255));
                float snip = (float) Math.abs(Math.sin(t * 3)) * 18;
                for (int sd = -1; sd <= 1; sd += 2) {
                    line(c, sd * 90, -90, sd * 130, -140, 12, dark(color, 0.85f));
                    c.save(); c.rotate(sd * snip, sd * 130, -150);
                    oval(c, sd * 130 - 36, -200, sd * 130 + 36, -140, color);
                    c.restore();
                    fill(Color.argb(0, 0, 0, 0));
                }
                line(c, -20, -116, -26, -150, 6, dark(color, 0.8f)); line(c, 20, -116, 26, -150, 6, dark(color, 0.8f));
                eyes(c, 0, -158, 12, 52, 6.1f);
                smile(c, 0, -70, 14);
                return;
            }
            default: {   // 咕噜巨像
                float hv = (float) Math.sin(t * 1.5f) * 6;
                rrect(c, -70, -60, -26, 0, 12, dark(color, 0.6f)); rrect(c, 26, -60, 70, 0, 12, dark(color, 0.6f));
                rrect(c, -100, -230 + hv, 100, -50, 40, color);
                line(c, -100, -190 + hv, -150, -100 + (float) Math.sin(t * 2) * 20, 26, dark(color, 0.75f));
                line(c, 100, -190 + hv, 150, -100 - (float) Math.sin(t * 2) * 20, 26, dark(color, 0.75f));
                circle(c, -150, -96, 24, light(color, 0.2f)); circle(c, 150, -96, 24, light(color, 0.2f));
                rrect(c, -70, -320 + hv, 70, -220 + hv, 30, light(color, 0.15f));
                line(c, 0, -320 + hv, 0, -350 + hv, 6, Color.GRAY);
                circle(c, 0, -356 + hv, 10, Color.rgb(255, 82, 82));
                eyes(c, 0, -276 + hv, 18, 64, 6.7f);
                smile(c, 0, -246 + hv, 16);
                float glow = 0.6f + 0.4f * (float) Math.sin(t * 4);
                circle(c, 0, -150 + hv, 34, Color.argb((int) (255 * glow), 255, 213, 79));
                circle(c, 0, -150 + hv, 18, Color.WHITE);
            }
        }
    }
}
