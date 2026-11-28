package com.jack.tvmonster;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.ArrayList;

/** 画面共用的东西：1600×900 虚拟画布的缩放、画笔、缓动函数、胶囊、面板、卡片、文字换行。 */
final class Ui {
    static final float W = 1600, H = 900;

    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF rect = new RectF();
    final Path path = new Path();
    final Art art = new Art(paint);
    float s = 1, ox, oy;

    Ui() {
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setFontFeatureSettings("tnum");   // 等宽数字，HUD 数字变化时不晃
        text.setTextAlign(Paint.Align.CENTER);
    }

    void layout(int w, int h) {
        s = Math.min(w / W, h / H);
        ox = (w - W * s) / 2;
        oy = (h - H * s) / 2;
    }

    float X(float x) { return ox + x * s; }
    float Y(float y) { return oy + y * s; }

    // ------------------------------------------------------------ 缓动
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
        if (t < 2.5f / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
        t -= 2.625f / d; return n * t * t + 0.984375f;
    }
    /** 压扁回弹：t 从 0 到 1，返回横向缩放的增量（纵向用相反数）。 */
    static float squash(float t) { t = clamp01(t); return (float) Math.sin(t * Math.PI * 2.5f) * (1 - t) * 0.2f; }

    static int alpha(int color, float a) {
        int al = (int) (((color >>> 24) & 255) * clamp01(a));
        return (color & 0x00FFFFFF) | (al << 24);
    }

    // ------------------------------------------------------------ 文字
    /** 以虚拟坐标画文字。align：-1 左，0 中，1 右。 */
    void txt(Canvas c, String str, float x, float y, float size, int color, int align) {
        text.setTextSize(size * s);
        text.setTextAlign(align < 0 ? Paint.Align.LEFT : align > 0 ? Paint.Align.RIGHT : Paint.Align.CENTER);
        text.setColor(color);
        c.drawText(str, X(x), Y(y), text);
        text.setTextAlign(Paint.Align.CENTER);
    }

    /** 带一点阴影的文字，字在亮背景上也看得清。 */
    void txtShadow(Canvas c, String str, float x, float y, float size, int color, int align) {
        txt(c, str, x + 3, y + 3, size, alpha(0x80000000, ((color >>> 24) & 255) / 255f), align);
        txt(c, str, x, y, size, color, align);
    }

    float measure(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s; }

    private final ArrayList<String> lines = new ArrayList<>();

    /** 按宽度把中文句子切成几行（逐字量宽度）。返回的列表会被下次调用复用。 */
    ArrayList<String> wrap(String str, float size, float maxW) {
        lines.clear();
        text.setTextSize(size * s);
        int start = 0;
        for (int i = 1; i <= str.length(); i++) {
            if (text.measureText(str, start, i) / s > maxW && i - 1 > start) {
                lines.add(str.substring(start, i - 1));
                start = i - 1;
            }
        }
        if (start < str.length()) lines.add(str.substring(start));
        return lines;
    }

    // ------------------------------------------------------------ 胶囊、面板
    float pw(String str, float size) { return measure(str, size) + size * 1.4f; }

    /** HUD 胶囊。fixedW > 0 时宽度固定、文字靠左，数字变了胶囊也不动。k = 弹一下的缩放。 */
    void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float fixedW) {
        float pw = fixedW > 0 ? fixedW : pw(str, size), ph = size * 1.7f;
        c.save();
        c.scale(k, k, X(cx), Y(cy));
        paint.setColor(0x66000000);
        rect.set(X(cx - pw / 2), Y(cy - ph / 2), X(cx + pw / 2), Y(cy + ph / 2));
        c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
        if (fixedW > 0) txt(c, str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, size, fg, -1);
        else txt(c, str, cx, cy + size * 0.36f, size, fg, 0);
        c.restore();
    }

    void panel(Canvas c, float l, float t, float r, float b, int color, float rad) {
        paint.setColor(color);
        rect.set(X(l), Y(t), X(r), Y(b));
        c.drawRoundRect(rect, rad * s, rad * s, paint);
    }

    void frame(Canvas c, float l, float t, float r, float b, int color, float rad, float stroke) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke * s);
        paint.setColor(color);
        rect.set(X(l), Y(t), X(r), Y(b));
        c.drawRoundRect(rect, rad * s, rad * s, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** 血条：从左往右，颜色随剩余变化。 */
    void bar(Canvas c, float l, float t, float w, float h, float frac, int color) {
        panel(c, l, t, l + w, t + h, 0x55000000, h / 2);
        frac = clamp01(frac);
        if (frac > 0.001f) panel(c, l, t, l + Math.max(h, w * frac), t + h, color, h / 2);
    }

    static int hpColor(float f) { return f > 0.5f ? Color.rgb(102, 187, 106) : f > 0.2f ? Color.rgb(255, 202, 40) : Color.rgb(255, 112, 67); }

    /** 卡片出现：遮罩淡入，卡片从下面升上来，同时 0.6 → 1 倍 easeOutBack 放大。调用后要 c.restore()。 */
    void cardBegin(Canvas c, float t, float cx, float cy, int w, int h) {
        t = clamp01(t);
        paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
        c.drawRect(0, 0, w, h, paint);
        float e = easeOutBack(t);
        c.save();
        c.translate(0, (1 - e) * 110 * s);
        c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
    }

    /** ◀ 选项 ▶ 一排可选的小按钮，sel 高亮，带一点呼吸。 */
    void choices(Canvas c, String[] items, int sel, float cx, float cy, float size, float time) {
        float gap = size * 1.2f, total = 0;
        float[] ws = new float[items.length];
        for (int i = 0; i < items.length; i++) { ws[i] = pw(items[i], size) + size; total += ws[i]; }
        total += gap * (items.length - 1);
        float x = cx - total / 2;
        for (int i = 0; i < items.length; i++) {
            float bx = x + ws[i] / 2;
            boolean on = i == sel;
            float k = on ? 1.06f + 0.02f * (float) Math.sin(time * 5) : 1f;
            c.save();
            c.scale(k, k, X(bx), Y(cy));
            panel(c, x, cy - size * 0.95f, x + ws[i], cy + size * 0.95f, on ? 0xFFFFCA28 : 0x33FFFFFF, size * 0.95f);
            txt(c, items[i], bx, cy + size * 0.36f, size, on ? 0xFF4E342E : 0xDDFFFFFF, 0);
            c.restore();
            x += ws[i] + gap;
        }
    }
}
