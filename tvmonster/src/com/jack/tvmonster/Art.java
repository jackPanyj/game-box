package com.jack.tvmonster;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 用代码画 24 只小怪物：身体形状 + 属性小装饰 + 脸。
 * 坐标：原点在小怪物的脚下中间，身体大约在 x -50..50、y -100..0 之间，按 size/100 缩放。
 */
final class Art {
    static final int FACE_NORMAL = 0, FACE_SLEEP = 1, FACE_DIZZY = 2, FACE_OUCH = 3, FACE_HAPPY = 4;

    private final Paint p;
    private final RectF r = new RectF();
    private final Path path = new Path();

    Art(Paint p) { this.p = p; }

    /** 画一只。flip = 朝右；t = 时间（用来让火苗、翅膀动起来）；alpha 0..255；dark = 只画剪影（图鉴里没见过的）。 */
    void draw(Canvas c, int sp, float x, float y, float size, boolean flip, float t, int face, int alpha, boolean dark) {
        c.save();
        c.translate(x, y);
        float k = size / 100f;
        c.scale(flip ? -k : k, k);
        this.alpha = alpha;
        this.dark = dark;
        int shape = Dex.SHAPE[sp], stage = Dex.STAGE[sp], elem = Dex.ELEM[sp];
        int col = Dex.COLOR[sp], belly = Dex.BELLY[sp];
        float lift = shape == Dex.FISH || shape == Dex.CLOUD || shape == Dex.STAR ? 10 + 4 * (float) Math.sin(t * 3) : 0;
        // 影子
        col(0x33000000);
        r.set(-42, -8, 42, 8);
        c.drawOval(r, p);
        c.translate(0, -lift);
        float top;   // 头顶的高度，放属性装饰
        float faceY;
        switch (shape) {
            case Dex.CAT: top = cat(c, col, belly, stage, elem); faceY = -48; break;
            case Dex.BIRD: top = bird(c, col, belly, stage, t); faceY = -54; break;
            case Dex.TURTLE: top = turtle(c, col, belly, stage, elem, sp); faceY = -54; break;
            case Dex.FISH: top = fish(c, col, belly, stage, t); faceY = -44; break;
            case Dex.BEAN: top = bean(c, col, belly); faceY = -58; break;
            case Dex.BUNNY: top = bunny(c, col, belly, stage, elem); faceY = -44; break;
            case Dex.CLOUD: top = cloud(c, col, belly, sp, t); faceY = -46; break;
            case Dex.STAR: top = star(c, col, belly, t); faceY = -44; break;
            case Dex.SHROOM: top = shroom(c, col, belly, stage); faceY = -30; break;
            default: top = blob(c, col, belly, stage); faceY = -40; break;
        }
        float fx = shape == Dex.TURTLE ? -46 : 0;
        if (shape != Dex.TURTLE) deco(c, elem, stage, fx, top, t, sp);
        face(c, fx, faceY, face, stage, shape == Dex.TURTLE ? 0.8f : 1f);
        c.restore();
    }

    private int alpha = 255;
    private boolean dark;

    private void col(int argb) {
        if (dark) argb = (argb & 0xFF000000) | 0x37474F;
        int a = ((argb >>> 24) * alpha) / 255;
        p.setColor((argb & 0x00FFFFFF) | (a << 24));
    }

    private static int shade(int c, float f) {
        int rr = (int) (((c >> 16) & 255) * f), gg = (int) (((c >> 8) & 255) * f), bb = (int) ((c & 255) * f);
        return 0xFF000000 | (Math.min(255, rr) << 16) | (Math.min(255, gg) << 8) | Math.min(255, bb);
    }

    // ------------------------------------------------------------ 身体

    private void feet(Canvas c, int col, float spread) {
        col(shade(col, 0.82f));
        r.set(-spread - 13, -12, -spread + 13, 2); c.drawOval(r, p);
        r.set(spread - 13, -12, spread + 13, 2); c.drawOval(r, p);
    }

    private float blob(Canvas c, int col, int belly, int stage) {
        feet(c, col, 22);
        col(col);
        r.set(-44, -82, 44, -4); c.drawOval(r, p);
        col(belly);
        r.set(-28, -50, 28, -8); c.drawOval(r, p);
        hand(c, col, -44, -40); hand(c, col, 44, -40);
        return -80;
    }

    private void hand(Canvas c, int col, float x, float y) {
        col(shade(col, 0.9f));
        r.set(x - 9, y - 9, x + 9, y + 9); c.drawOval(r, p);
    }

    private float cat(Canvas c, int col, int belly, int stage, int elem) {
        feet(c, col, 24);
        float big = stage >= 3 ? 6 : 0;
        // 叶子耳朵（花属性）或尖耳朵
        for (int sd = -1; sd <= 1; sd += 2) {
            c.save();
            c.rotate(sd * 24, sd * 26, -78);
            if (elem == Dex.FLOWER) {
                col(shade(col, 0.85f));
                r.set(sd * 26 - 12, -112 - big, sd * 26 + 12, -66); c.drawOval(r, p);
                col(shade(col, 1.2f));
                c.drawRect(sd * 26 - 1.5f, -108 - big, sd * 26 + 1.5f, -70, p);
            } else {
                col(col);
                path.reset(); path.moveTo(sd * 26 - 14, -70); path.lineTo(sd * 26, -104 - big); path.lineTo(sd * 26 + 14, -70); path.close();
                c.drawPath(path, p);
            }
            c.restore();
        }
        col(col);
        r.set(-46 - big, -90 - big, 46 + big, -4); c.drawOval(r, p);
        col(belly);
        r.set(-26, -44, 26, -8); c.drawOval(r, p);
        // 尾巴
        col(shade(col, 0.9f));
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(10); p.setStrokeCap(Paint.Cap.ROUND);
        r.set(30, -60, 70, -16); c.drawArc(r, 90, -200, false, p);
        p.setStyle(Paint.Style.FILL); p.setStrokeCap(Paint.Cap.BUTT);
        return -92 - big;
    }

    private float bird(Canvas c, int col, int belly, int stage, float t) {
        feet(c, 0xFFFFB74D, 14);
        float flap = (float) Math.sin(t * (stage >= 3 ? 9 : 6)) * 14;
        float wing = 18 + stage * 6;
        for (int sd = -1; sd <= 1; sd += 2) {
            c.save();
            c.rotate(sd * (20 + flap), sd * 36, -54);
            col(shade(col, 0.85f));
            r.set(sd * 36 - (sd < 0 ? wing * 1.4f : 0) - 4, -66, sd * 36 + (sd > 0 ? wing * 1.4f : 0) + 4, -38);
            c.drawOval(r, p);
            c.restore();
        }
        col(col);
        r.set(-40, -92, 40, -6); c.drawOval(r, p);
        col(belly);
        r.set(-24, -52, 24, -10); c.drawOval(r, p);
        // 嘴
        col(0xFFFFA726);
        path.reset(); path.moveTo(-7, -46); path.lineTo(7, -46); path.lineTo(0, -36); path.close();
        c.drawPath(path, p);
        // 头顶小羽毛
        col(shade(col, 0.8f));
        for (int i = -1; i <= 1; i++) {
            c.save(); c.rotate(i * 22, 0, -90);
            r.set(-5, -112 - (stage - 1) * 6, 5, -86); c.drawOval(r, p);
            c.restore();
        }
        return -96;
    }

    private float turtle(Canvas c, int col, int belly, int stage, int elem, int sp) {
        boolean shell = sp == 20;   // 贝贝：粉色扇贝壳
        // 两只小短脚
        col(shade(belly, 0.9f));
        r.set(-40, -22, -14, 0); c.drawOval(r, p);
        r.set(22, -22, 48, 0); c.drawOval(r, p);
        // 小尾巴
        r.set(46, -34, 62, -22); c.drawOval(r, p);
        // 圆圆的壳 + 下沿
        col(col);
        r.set(-40, -92, 54, -12); c.drawOval(r, p);
        col(shade(col, 0.8f));
        r.set(-40, -30, 54, -10); c.drawRoundRect(r, 10, 10, p);
        if (shell) {
            col(0xFFFFFFFF);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = -2; i <= 2; i++) c.drawLine(7, -28, 7 + i * 17, -84 + Math.abs(i) * 12, p);
            p.setStyle(Paint.Style.FILL); p.setStrokeCap(Paint.Cap.BUTT);
        } else {
            col(shade(col, 0.88f));   // 壳上的花纹
            r.set(-6, -74, 22, -52); c.drawRoundRect(r, 9, 9, p);
            r.set(-26, -56, 0, -36); c.drawRoundRect(r, 8, 8, p);
            r.set(24, -56, 46, -36); c.drawRoundRect(r, 8, 8, p);
        }
        // 石属性：壳上长出石块 / 水晶
        if (elem == Dex.STONE) {
            for (int i = 0; i < stage; i++) {
                float cx = 6 + (i - (stage - 1) / 2f) * 22, h = 14 + stage * 6, base = -84 + Math.abs(i - (stage - 1) / 2f) * 6;
                col(stage >= 3 ? 0xFFB39DDB : shade(col, 0.7f));
                path.reset(); path.moveTo(cx - 10, base + 4); path.lineTo(cx, base - h); path.lineTo(cx + 10, base + 4); path.close();
                c.drawPath(path, p);
                if (stage >= 3) { col(0x88FFFFFF); c.drawRect(cx - 2, base - h * 0.6f, cx + 1, base, p); }
            }
        }
        // 头（在前面）
        col(belly);
        c.drawCircle(-46, -52, 26, p);
        return -92;
    }

    private float fish(Canvas c, int col, int belly, int stage, float t) {
        float wag = (float) Math.sin(t * 7) * 8;
        col(shade(col, 0.85f));
        path.reset();
        path.moveTo(34, -44); path.lineTo(70, -66 + wag); path.lineTo(62, -44); path.lineTo(70, -22 + wag); path.close();
        c.drawPath(path, p);
        // 背鳍
        path.reset(); path.moveTo(-10, -80); path.quadTo(8, -110 - stage * 6, 26, -78); path.close();
        c.drawPath(path, p);
        col(col);
        r.set(-46, -84, 46, -6); c.drawOval(r, p);
        col(belly);
        r.set(-30, -42, 30, -10); c.drawOval(r, p);
        // 鳞片
        col(shade(col, 1.15f));
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3);
        for (int i = 0; i < 2 + stage; i++) { r.set(4 + i * 9, -70, 22 + i * 9, -52); c.drawArc(r, 90, 180, false, p); }
        p.setStyle(Paint.Style.FILL);
        // 小水泡
        col(0x99E1F5FE);
        float b = (t * 30) % 60;
        c.drawCircle(-40, -90 - b, 5 + b / 20, p);
        return -84;
    }

    private float bean(Canvas c, int col, int belly) {
        feet(c, col, 18);
        col(col);
        r.set(-34, -100, 34, -4); c.drawRoundRect(r, 34, 34, p);
        col(belly);
        r.set(-22, -50, 22, -10); c.drawRoundRect(r, 22, 22, p);
        hand(c, col, -34, -42); hand(c, col, 34, -42);
        return -98;
    }

    private float bunny(Canvas c, int col, int belly, int stage, int elem) {
        feet(c, col, 22);
        for (int sd = -1; sd <= 1; sd += 2) {
            c.save();
            c.rotate(sd * 12, sd * 18, -78);
            col(col);
            r.set(sd * 18 - 12, -138 - stage * 4, sd * 18 + 12, -68); c.drawRoundRect(r, 12, 12, p);
            col(elem == Dex.STONE ? shade(col, 0.8f) : 0xFFF8BBD0);
            r.set(sd * 18 - 6, -128 - stage * 4, sd * 18 + 6, -74); c.drawRoundRect(r, 6, 6, p);
            c.restore();
        }
        col(col);
        r.set(-42, -86, 42, -4); c.drawOval(r, p);
        col(belly);
        r.set(-26, -46, 26, -8); c.drawOval(r, p);
        // 小尾巴
        col(elem == Dex.FIRE ? 0xFFFF7043 : belly);
        c.drawCircle(40, -22, 11, p);
        if (elem == Dex.FIRE) { col(0xFFFFEB3B); c.drawCircle(42, -24, 5, p); }
        return -84;
    }

    private float cloud(Canvas c, int col, int belly, int sp, float t) {
        col(shade(col, 0.92f));
        c.drawCircle(-30, -40, 26, p);
        c.drawCircle(30, -40, 26, p);
        col(col);
        c.drawCircle(-16, -62, 28, p);
        c.drawCircle(18, -66, 30, p);
        r.set(-50, -60, 50, -16); c.drawRoundRect(r, 22, 22, p);
        if (sp == 16) {   // 雨雨：下小雨
            col(0xCC42A5F5);
            for (int i = 0; i < 3; i++) {
                float dy = (t * 50 + i * 17) % 34;
                r.set(-24 + i * 22 - 3, -10 + dy, -24 + i * 22 + 3, -2 + dy); c.drawOval(r, p);
            }
        } else {          // 风铃铃：挂着小铃铛
            col(0xFFFFCA28);
            float sw = (float) Math.sin(t * 5) * 6;
            c.drawLine(0, -18, sw, -2, p);
            c.drawCircle(sw, 2, 8, p);
        }
        return -94;
    }

    private float star(Canvas c, int col, int belly, float t) {
        // 一圈柔光
        col(0x44FFF59D);
        c.drawCircle(0, -48, 56 + 4 * (float) Math.sin(t * 4), p);
        col(col);
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rad = i % 2 == 0 ? 52 : 28;
            float px = (float) Math.cos(a) * rad, py = -46 + (float) Math.sin(a) * rad;
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        path.close();
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(10);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        return -96;
    }

    private float shroom(Canvas c, int col, int belly, int stage) {
        feet(c, belly, 18);
        col(belly);
        r.set(-28, -56, 28, -4); c.drawRoundRect(r, 24, 24, p);
        float w = 56 + stage * 6;
        col(col);
        r.set(-w, -100 - stage * 6, w, -36); c.drawArc(r, 180, 180, true, p);
        r.set(-w, -70, w, -50); c.drawRoundRect(r, 10, 10, p);
        col(0xFFFFFFFF);
        c.drawCircle(-w * 0.5f, -76, 8, p);
        c.drawCircle(w * 0.15f, -88 - stage * 3, 10, p);
        c.drawCircle(w * 0.62f, -70, 7, p);
        hand(c, belly, -28, -26); hand(c, belly, 28, -26);
        return -104;
    }

    // ------------------------------------------------------------ 属性装饰 & 脸

    private void deco(Canvas c, int elem, int stage, float x, float top, float t, int sp) {
        int shape = Dex.SHAPE[sp];
        if (shape == Dex.SHROOM || shape == Dex.STAR || shape == Dex.CLOUD) return;
        switch (elem) {
            case Dex.FLOWER:
                if (shape == Dex.CAT && stage >= 3) {   // 花冠
                    for (int i = 0; i < 5; i++) {
                        float px = x - 32 + i * 16, py = top + 6 - (i == 2 ? 8 : i % 2 == 1 ? 4 : 0);
                        col(i % 2 == 0 ? 0xFFF48FB1 : 0xFFFFF176);
                        for (int k = 0; k < 5; k++) {
                            double a = k * Math.PI * 2 / 5;
                            c.drawCircle(px + (float) Math.cos(a) * 6, py + (float) Math.sin(a) * 6, 5, p);
                        }
                        col(0xFFFFA000); c.drawCircle(px, py, 3.5f, p);
                    }
                } else if (shape != Dex.CAT) {   // 小嫩芽
                    col(0xFF558B2F);
                    c.drawRect(x - 2, top - 16, x + 2, top + 4, p);
                    col(0xFF8BC34A);
                    c.save(); c.rotate(-30, x, top - 14); r.set(x - 22, top - 22, x, top - 8); c.drawOval(r, p); c.restore();
                    c.save(); c.rotate(30, x, top - 14); r.set(x, top - 22, x + 22, top - 8); c.drawOval(r, p); c.restore();
                }
                break;
            case Dex.WATER:
                if (shape == Dex.FISH) break;
                col(0xFF4FC3F7);
                path.reset(); path.moveTo(x, top - 26); path.quadTo(x + 14, top - 6, x, top + 4); path.quadTo(x - 14, top - 6, x, top - 26); path.close();
                c.drawPath(path, p);
                col(0xAAFFFFFF); c.drawCircle(x - 3, top - 6, 3, p);
                break;
            case Dex.FIRE: {
                if (shape == Dex.BUNNY && stage < 2) break;
                float fl = (float) Math.sin(t * 11) * 3, sz = 1 + stage * 0.25f;
                col(0xFFFF7043);
                flame(c, x, top + 6, 18 * sz, 34 * sz + fl);
                col(0xFFFFCA28);
                flame(c, x, top + 6, 11 * sz, 22 * sz - fl);
                col(0xFFFFF9C4);
                flame(c, x, top + 6, 5 * sz, 11 * sz);
                break;
            }
            case Dex.WIND:
                if (shape == Dex.BIRD) break;
                col(0xFF80DEEA);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5); p.setStrokeCap(Paint.Cap.ROUND);
                r.set(x - 12, top - 24, x + 12, top); c.drawArc(r, 200, 280, false, p);
                p.setStyle(Paint.Style.FILL); p.setStrokeCap(Paint.Cap.BUTT);
                break;
            case Dex.STONE:
                if (shape == Dex.TURTLE) break;
                col(0xFF90A4AE);
                for (int i = -1; i <= 1; i += 2) {
                    path.reset(); path.moveTo(x + i * 14 - 8, top + 6); path.lineTo(x + i * 14, top - 14); path.lineTo(x + i * 14 + 8, top + 6); path.close();
                    c.drawPath(path, p);
                }
                break;
        }
    }

    private void flame(Canvas c, float x, float base, float w, float h) {
        path.reset();
        path.moveTo(x, base - h);
        path.quadTo(x + w, base - h * 0.4f, x + w * 0.6f, base);
        path.lineTo(x - w * 0.6f, base);
        path.quadTo(x - w, base - h * 0.4f, x, base - h);
        path.close();
        c.drawPath(path, p);
    }

    private void face(Canvas c, float x, float y, int face, int stage, float k) {
        if (dark) return;
        float ex = 15 * k, er = 8 * k;
        int ink = 0xFF263238;
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int sd = -1; sd <= 1; sd += 2) {
            float cx = x + sd * ex;
            if (face == FACE_SLEEP || face == FACE_HAPPY) {
                col(ink);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.5f * k);
                r.set(cx - er, y - er * 0.6f, cx + er, y + er * 0.8f);
                if (face == FACE_SLEEP) c.drawArc(r, 20, 140, false, p); else c.drawArc(r, 200, 140, false, p);
                p.setStyle(Paint.Style.FILL);
            } else if (face == FACE_DIZZY) {
                col(ink);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * k);
                c.drawCircle(cx, y, er * 0.9f, p);
                c.drawCircle(cx, y, er * 0.4f, p);
                p.setStyle(Paint.Style.FILL);
            } else if (face == FACE_OUCH) {
                col(ink);
                p.setStrokeWidth(3.5f * k);
                float bx = cx + sd * er, tip = cx - sd * er * 0.6f;   // 左眼画 >，右眼画 <
                c.drawLine(bx, y - er * 0.6f, tip, y, p);
                c.drawLine(tip, y, bx, y + er * 0.6f, p);
            } else {
                col(0xFFFFFFFF);
                c.drawCircle(cx, y, er + 2.5f * k, p);
                col(ink);
                c.drawCircle(cx + 1 * k, y + 1 * k, er, p);
                col(0xFFFFFFFF);
                c.drawCircle(cx + 3.5f * k, y - 2.5f * k, er * 0.38f, p);
            }
        }
        if (stage >= 3 && face == FACE_NORMAL) {   // 长大了：小眉毛
            col(0xFF37474F);
            p.setStrokeWidth(3 * k);
            c.drawLine(x - ex - 7 * k, y - 15 * k, x - ex + 5 * k, y - 13 * k, p);
            c.drawLine(x + ex + 7 * k, y - 15 * k, x + ex - 5 * k, y - 13 * k, p);
        }
        // 腮红
        col(0x66FF8A80);
        c.drawCircle(x - ex - 9 * k, y + 11 * k, 6 * k, p);
        c.drawCircle(x + ex + 9 * k, y + 11 * k, 6 * k, p);
        // 嘴
        col(ink);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * k);
        if (face == FACE_SLEEP) { r.set(x - 4 * k, y + 12 * k, x + 4 * k, y + 18 * k); c.drawOval(r, p); }
        else if (face == FACE_OUCH || face == FACE_DIZZY) { c.drawLine(x - 6 * k, y + 15 * k, x + 6 * k, y + 15 * k, p); }
        else {
            r.set(x - 8 * k, y + 6 * k, x, y + 16 * k); c.drawArc(r, 0, 180, false, p);
            r.set(x, y + 6 * k, x + 8 * k, y + 16 * k); c.drawArc(r, 0, 180, false, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeCap(Paint.Cap.BUTT);
    }
}
