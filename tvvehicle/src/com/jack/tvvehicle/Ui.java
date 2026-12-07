package com.jack.tvvehicle;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.ArrayList;

/**
 * 共享界面库（由 common/Ui.java.tmpl 生成，别手改；改模板后跑 sh common/sync-kit.sh）。
 *
 * 所有坐标都是 1600×900 虚拟画布，跟游戏里的 X()/Y()/s 一致：
 *   ui.frame(s, ox, oy, w, h);            // onSizeChanged / 每帧开头调一次
 *   ui.sky(c, top, bottom);               // 渐变背景
 *   ui.pill(c, x, y, w, "⭐", "得分 " + n, color, bump);   // 固定宽度 HUD 胶囊
 *   float k = ui.beginCard(c, cardT, 900, 520, accent);    // 卡片：遮罩淡入 + 升起 + 回弹放大
 *       ui.title(c, "小恐龙快跑", 800, 330, 72, accent);    // 在卡片里照常按虚拟坐标画
 *   ui.endCard(c);
 *   ui.fx.burst(x, y, color, 14); ui.fx.text(x, y, "+10", color);  ui.fx.update(dt); ui.fx.draw(c);
 */
final class Ui {
    static final float W = 1600, H = 900;
    static final int INK = 0xFF3B2A2F;

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF rf = new RectF();
    private final Rect inkRect = new Rect();
    final Path path = new Path();
    final Fx fx = new Fx(this);
    float s = 1, ox, oy;
    int sw, shh;
    private Shader sky;
    private int skyTop, skyBottom;

    Ui() {
        Typeface tf = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
        text.setTypeface(tf);
        text.setFontFeatureSettings("tnum");
        stroke.setTypeface(tf);
        stroke.setFontFeatureSettings("tnum");
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    void frame(float s, float ox, float oy, int w, int h) {
        if (s != this.s || ox != this.ox || oy != this.oy || w != sw || h != shh) sky = null;
        this.s = s; this.ox = ox; this.oy = oy; this.sw = w; this.shh = h;
    }

    float X(float x) { return ox + x * s; }
    float Y(float y) { return oy + y * s; }

    // ---- 缓动 ----
    static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    static float outCubic(float t) { t = clamp(t); float u = 1 - t; return 1 - u * u * u; }
    static float inCubic(float t) { t = clamp(t); return t * t * t; }
    static float inOutCubic(float t) { t = clamp(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
    static float outBack(float t) { t = clamp(t); float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
    static float outElastic(float t) {
        t = clamp(t);
        if (t == 0 || t == 1) return t;
        return (float) (Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (2 * Math.PI / 3)) + 1);
    }
    static float outBounce(float t) {
        t = clamp(t);
        float n = 7.5625f, d = 2.75f;
        if (t < 1 / d) return n * t * t;
        if (t < 2 / d) { t -= 1.5f / d; return n * t * t + 0.75f; }
        if (t < 2.5f / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
        t -= 2.625f / d; return n * t * t + 0.984375f;
    }
    /** 指数趋近：cur 每帧往 target 靠，rate 越大越快（自带 ease-out）。 */
    static float approach(float cur, float target, float rate, float dt) {
        return cur + (target - cur) * (1 - (float) Math.exp(-rate * dt));
    }

    // ---- 背景 ----
    void sky(Canvas c, int top, int bottom) {
        if (sky == null || top != skyTop || bottom != skyBottom) {
            sky = new LinearGradient(0, 0, 0, shh, top, bottom, Shader.TileMode.CLAMP);
            skyTop = top; skyBottom = bottom;
        }
        p.setColor(Color.WHITE);
        p.setShader(sky);
        c.drawRect(0, 0, sw, shh, p);
        p.setShader(null);
    }

    /** 软软的云朵（虚拟坐标，w 是宽度）。 */
    void cloud(Canvas c, float x, float y, float w, int alpha) {
        p.setColor(Color.argb(alpha, 255, 255, 255));
        float k = w / 200f;
        c.drawCircle(X(x - 50 * k), Y(y + 10 * k), 38 * k * s, p);
        c.drawCircle(X(x), Y(y - 12 * k), 52 * k * s, p);
        c.drawCircle(X(x + 55 * k), Y(y + 8 * k), 40 * k * s, p);
        rf.set(X(x - 85 * k), Y(y + 6 * k), X(x + 92 * k), Y(y + 48 * k));
        c.drawRoundRect(rf, 22 * k * s, 22 * k * s, p);
    }

    // ---- 文字 ----
    /** 粗描边文字（小朋友好认）。align: Paint.Align。 */
    void label(Canvas c, String str, float x, float y, float size, int color, int outline, Paint.Align align) {
        text.setTextSize(size * s);
        text.setTextAlign(align);
        if (align == Paint.Align.CENTER) x += inkDx(text, str) / s;   // 按墨迹居中
        if (outline != 0) {
            stroke.setTextSize(size * s);
            stroke.setTextAlign(align);
            stroke.setStrokeWidth(size * s * 0.16f);
            stroke.setColor(outline);
            c.drawText(str, X(x), Y(y), stroke);
        }
        text.setColor(color);
        c.drawText(str, X(x), Y(y), text);
    }

    /**
     * 居中画字时要加到 x 上的屏幕像素：让"墨迹"而不是"字宽"居中。
     * 全角的 ！？。，右半边是空白，按字宽居中整行会偏左（结算页 72 号的"真不错！"实测偏左 26px@1920 宽）。
     * pt 要先设好字号；返回值对 Align.CENTER 用。
     */
    float inkDx(Paint pt, String str) {
        if (str == null || str.length() == 0) return 0;
        pt.getTextBounds(str, 0, str.length(), inkRect);
        if (inkRect.isEmpty()) return 0;
        return pt.measureText(str) / 2 - (inkRect.left + inkRect.right) / 2f;
    }

    void title(Canvas c, String str, float cx, float y, float size, int color) {
        label(c, str, cx, y, size, color, Color.WHITE, Paint.Align.CENTER);
    }

    void center(Canvas c, String str, float cx, float y, float size, int color) {
        label(c, str, cx, y, size, color, 0, Paint.Align.CENTER);
    }

    // ---- 面板 ----
    /** 圆角面板：底部厚阴影 + 深色描边 + 顶部高光条。 */
    void panel(Canvas c, float l, float t, float r, float b, float rad, int color) {
        float o = 3.5f * s;
        p.setColor(Color.argb(60, 30, 20, 40));
        rf.set(X(l), Y(t + 10), X(r), Y(b + 10));
        c.drawRoundRect(rf, rad * s, rad * s, p);
        p.setColor(INK);
        rf.set(X(l) - o, Y(t) - o, X(r) + o, Y(b) + o);
        c.drawRoundRect(rf, rad * s + o, rad * s + o, p);
        p.setColor(color);
        rf.set(X(l), Y(t), X(r), Y(b));
        c.drawRoundRect(rf, rad * s, rad * s, p);
        p.setColor(Color.argb(70, 255, 255, 255));
        rf.set(X(l + rad * 0.6f), Y(t + 8), X(r - rad * 0.6f), Y(t + 8 + Math.min(18, (b - t) * 0.18f)));
        c.drawRoundRect(rf, 9 * s, 9 * s, p);
    }

    /**
     * HUD 胶囊：宽度固定（按最长的样子给 w），数字等宽、靠左，绝不左右晃。
     * bump 0..1：数字刚变时传入，胶囊轻轻弹一下（≤1.08）。
     */
    void pill(Canvas c, float x, float y, float w, String icon, String str, int color, float bump) {
        float h = 64;
        float k = 1 + 0.08f * (float) Math.sin(Math.PI * clamp(bump));
        c.save();
        c.scale(k, k, X(x + w / 2), Y(y + h / 2));
        panel(c, x, y, x + w, y + h, h / 2, color);
        // 文字在"图标右边到胶囊右端"这段里居中（原来左对齐，数字短时右边空一大块）
        float tl = x + 22, tr = x + w - 22;
        if (icon != null) {
            p.setColor(Color.argb(90, 255, 255, 255));
            c.drawCircle(X(x + h / 2), Y(y + h / 2), 24 * s, p);
            text.setTextSize(34 * s);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            c.drawText(icon, X(x + h / 2), Y(y + h / 2 + 12), text);
            tl = x + h - 8;   // 图标圆的右边
            tr = x + w - 8;
        }
        label(c, str, (tl + tr) / 2, y + h / 2 + 13, 36, Color.WHITE, Toon.dark(color, 0.6f), Paint.Align.CENTER);
        c.restore();
    }

    /** 选项按钮：focus 0..1（调用方自己用 approach 缓动），聚焦时放大并有一圈光。 */
    void button(Canvas c, float cx, float cy, float w, float h, String str, int color, float focus) {
        float k = 1 + 0.08f * outBack(focus);
        c.save();
        c.scale(k, k, X(cx), Y(cy));
        if (focus > 0.01f) {
            p.setColor(Color.argb((int) (120 * focus), 255, 255, 255));
            rf.set(X(cx - w / 2 - 12), Y(cy - h / 2 - 12), X(cx + w / 2 + 12), Y(cy + h / 2 + 12));
            c.drawRoundRect(rf, (h / 2 + 12) * s, (h / 2 + 12) * s, p);
        }
        int col = focus > 0.5f ? color : Toon.light(color, 0.35f);
        panel(c, cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, h / 2, col);
        label(c, str, cx, cy + h * 0.17f, h * 0.48f, Color.WHITE, Toon.dark(color, 0.6f), Paint.Align.CENTER);
        c.restore();
    }

    /** 星星（实心或空心），size 是外半径。 */
    void star(Canvas c, float cx, float cy, float size, boolean got, float rot) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI * i / 5 - Math.PI / 2 + Math.toRadians(rot);
            float r = (i % 2 == 0 ? size : size * 0.48f) * s;
            float px = X(cx) + (float) Math.cos(a) * r, py = Y(cy) + (float) Math.sin(a) * r;
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        path.close();
        stroke.setStrokeWidth(7 * s);
        stroke.setColor(INK);
        c.drawPath(path, stroke);
        p.setColor(got ? 0xFFFFCA28 : 0xFFE0D6CF);
        c.drawPath(path, p);
        if (got) {
            p.setColor(Color.argb(110, 255, 255, 255));
            c.drawCircle(X(cx - size * 0.2f), Y(cy - size * 0.25f), size * 0.18f * s, p);
        }
    }

    /** 结算星星：依次弹出。t 是卡片出现后的秒数。 */
    void stars(Canvas c, float cx, float cy, int got, int total, float t) {
        float gap = 110;
        for (int i = 0; i < total; i++) {
            float x = cx + (i - (total - 1) / 2f) * gap;
            float lt = t - 0.35f - i * 0.18f;
            float k = i < got ? outBack(lt / 0.35f) : 1;
            if (i < got && lt <= 0) { star(c, x, cy, 44, false, 0); continue; }
            star(c, x, cy - (i == total / 2 ? 14 : 0), 44 * Math.max(0.01f, k), i < got, (1 - outCubic(lt / 0.5f)) * 70);
        }
    }

    // ---- 卡片 ----
    private float cardSave;

    /** 卡片开始：画遮罩和卡片底，返回缓动后的进度；之后照常按虚拟坐标画内容，最后调 endCard。 */
    float beginCard(Canvas c, float cardT, float w, float h, int accent) {
        float tIn = clamp(cardT / 0.38f);
        float fade = outCubic(tIn);
        p.setColor(Color.argb((int) (140 * fade), 25, 15, 35));
        c.drawRect(0, 0, sw, shh, p);
        float e = outBack(tIn);
        float k = 0.6f + 0.4f * e;
        float rise = (1 - outCubic(tIn)) * 160;
        c.save();
        c.translate(0, rise * s);
        c.scale(k, k, X(W / 2), Y(H / 2));
        float l = W / 2 - w / 2, t = H / 2 - h / 2;
        panel(c, l, t, l + w, t + h, 48, Color.WHITE);
        // 顶部彩条
        p.setColor(accent);
        rf.set(X(l), Y(t), X(l + w), Y(t + 26));
        c.save();
        c.clipRect(rf);
        rf.set(X(l), Y(t), X(l + w), Y(t + 96));
        c.drawRoundRect(rf, 48 * s, 48 * s, p);
        c.restore();
        cardSave = fade;
        return fade;
    }

    void endCard(Canvas c) { c.restore(); }

    /** 卡片底部的操作提示，一行一组：图标 + 短字。 */
    void hints(Canvas c, float cy, String... items) {
        float total = 0;
        text.setTextSize(30 * s);
        float[] ws = new float[items.length];
        for (int i = 0; i < items.length; i++) { ws[i] = text.measureText(items[i]) / s + 48; total += ws[i] + 16; }
        float x = W / 2 - (total - 16) / 2;
        for (int i = 0; i < items.length; i++) {
            p.setColor(0xFFF3ECE8);
            rf.set(X(x), Y(cy - 26), X(x + ws[i]), Y(cy + 22));
            c.drawRoundRect(rf, 24 * s, 24 * s, p);
            label(c, items[i], x + ws[i] / 2, cy + 10, 30, 0xFF6D5A63, 0, Paint.Align.CENTER);
            x += ws[i] + 16;
        }
    }

    // ---- 粒子 / 飘字 ----
    static final class Fx {
        static final int DOT = 0, STAR = 1, CONFETTI = 2, HEART = 3;
        private final Ui ui;
        private final ArrayList<Bit> bits = new ArrayList<>(), free = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>(), freePops = new ArrayList<>();

        Fx(Ui ui) { this.ui = ui; }

        static final class Bit { float x, y, vx, vy, life, age, size, rot, vr; int color, kind; }
        static final class Pop { float x, y, age, life, size; int color; String str; }

        void burst(float x, float y, int color, int n) { burst(x, y, color, n, STAR); }

        void burst(float x, float y, int color, int n, int kind) {
            for (int i = 0; i < n; i++) {
                Bit b = free.isEmpty() ? new Bit() : free.remove(free.size() - 1);
                double a = Math.random() * Math.PI * 2;
                float sp = 180 + (float) Math.random() * 320;
                b.x = x; b.y = y;
                b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 160;
                b.age = 0; b.life = 0.6f + (float) Math.random() * 0.5f;
                b.size = 10 + (float) Math.random() * 12;
                b.rot = (float) Math.random() * 360; b.vr = ((float) Math.random() - 0.5f) * 720;
                b.color = kind == CONFETTI ? CONF[(int) (Math.random() * CONF.length)] : color;
                b.kind = kind;
                bits.add(b);
            }
        }

        private static final int[] CONF = {0xFFFF5C8A, 0xFFFFCA28, 0xFF4FC3F7, 0xFF81C784, 0xFFBA68C8, 0xFFFF8A3D};

        void text(float x, float y, String str, int color) { text(x, y, str, color, 54); }

        void text(float x, float y, String str, int color, float size) {
            Pop p = freePops.isEmpty() ? new Pop() : freePops.remove(freePops.size() - 1);
            p.x = x; p.y = y; p.str = str; p.color = color; p.age = 0; p.life = 1f; p.size = size;
            pops.add(p);
        }

        void clear() { free.addAll(bits); bits.clear(); freePops.addAll(pops); pops.clear(); }

        void update(float dt) {
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.age += dt;
                if (b.age >= b.life) { free.add(bits.remove(i)); continue; }
                b.vx *= (float) Math.exp(-2.2f * dt);
                b.vy = b.vy * (float) Math.exp(-1.2f * dt) + 700 * dt;
                b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
            }
            for (int i = pops.size() - 1; i >= 0; i--) {
                Pop p = pops.get(i);
                p.age += dt;
                if (p.age >= p.life) freePops.add(pops.remove(i));
            }
        }

        void draw(Canvas c) {
            Paint pt = ui.p;
            for (int i = 0; i < bits.size(); i++) {
                Bit b = bits.get(i);
                float t = b.age / b.life;
                float k = (t < 0.15f ? outBack(t / 0.15f) : 1) * (1 - inCubic(t));
                int a = (int) (255 * (1 - inCubic(t)));
                pt.setColor((b.color & 0x00FFFFFF) | (a << 24));
                if (b.kind == STAR) {
                    ui.starRaw(c, ui.X(b.x), ui.Y(b.y), b.size * k * ui.s, b.rot, pt);
                } else if (b.kind == CONFETTI) {
                    c.save();
                    c.rotate(b.rot, ui.X(b.x), ui.Y(b.y));
                    ui.rf.set(ui.X(b.x - b.size * 0.6f * k), ui.Y(b.y - b.size * 0.3f * k), ui.X(b.x + b.size * 0.6f * k), ui.Y(b.y + b.size * 0.3f * k));
                    c.drawRect(ui.rf, pt);
                    c.restore();
                } else if (b.kind == HEART) {
                    ui.text.setTextSize(b.size * 2 * k * ui.s);
                    ui.text.setTextAlign(Paint.Align.CENTER);
                    ui.text.setColor(pt.getColor());
                    c.drawText("❤", ui.X(b.x), ui.Y(b.y), ui.text);
                } else {
                    c.drawCircle(ui.X(b.x), ui.Y(b.y), b.size * 0.6f * k * ui.s, pt);
                }
            }
            for (int i = 0; i < pops.size(); i++) {
                Pop p = pops.get(i);
                float t = p.age / p.life;
                float k = outBack(Math.min(1, p.age / 0.25f));
                float rise = outCubic(t) * 90;
                int a = (int) (255 * (1 - inCubic(clamp((t - 0.5f) / 0.5f))));
                c.save();
                c.scale(k, k, ui.X(p.x), ui.Y(p.y - rise));
                ui.label(c, p.str, p.x, p.y - rise, p.size, (p.color & 0x00FFFFFF) | (a << 24), Color.argb(a, 255, 255, 255), Paint.Align.CENTER);
                c.restore();
            }
        }
    }

    void starRaw(Canvas c, float cx, float cy, float r, float rot, Paint pt) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI * i / 5 - Math.PI / 2 + Math.toRadians(rot);
            float rr = i % 2 == 0 ? r : r * 0.48f;
            float px = cx + (float) Math.cos(a) * rr, py = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        path.close();
        c.drawPath(path, pt);
    }
}
