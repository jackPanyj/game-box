package com.jack.tvmonster;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;

/**
 * 24 只小怪物：用共享角色库 Critter 画（不同 shape / 耳朵 / 尾巴 / 颜色区分物种，进化后换耳朵、加尾巴），
 * 头顶再加一个属性小装饰（嫩芽、水滴、火苗、风、石块）。
 * 坐标：原点在小怪物的脚下中间，size 约等于身体高度（和以前一样）。
 */
final class Art {
    static final int FACE_NORMAL = 0, FACE_SLEEP = 1, FACE_DIZZY = 2, FACE_OUCH = 3, FACE_HAPPY = 4;

    private final Paint p;
    private final RectF r = new RectF();
    private final Path path = new Path();
    private final Critter[] crit = new Critter[Dex.N];
    private final float[] lastT = new float[Dex.N];
    private final int[] lastFace = new int[Dex.N];
    private final Paint darkLayer = new Paint();

    Art(Paint p) {
        this.p = p;
        darkLayer.setColorFilter(new PorterDuffColorFilter(0xFF37474F, PorterDuff.Mode.SRC_IN));
    }

    /** 按图鉴数据搭出一只小怪物的样子。 */
    private Critter build(int sp) {
        Critter k = new Critter();
        int stage = Dex.STAGE[sp];
        k.body = Dex.COLOR[sp];
        k.belly = Dex.BELLY[sp];
        k.inner = Toon.light(k.body, 0.45f);
        k.tail = Critter.TAIL_NONE;
        switch (Dex.SHAPE[sp]) {
            case Dex.CAT:
                k.shape = Critter.SHAPE_TWO; k.snout = true; k.whiskers = true;
                k.ears = stage >= 3 ? Critter.EAR_FOX : Critter.EAR_CAT;
                k.tail = stage >= 3 ? Critter.TAIL_FOX : Critter.TAIL_CAT;
                k.inner = 0xFFFF9AA2;
                break;
            case Dex.BIRD:
                k.shape = Critter.SHAPE_BLOB; k.beak = true; k.wings = true; k.accent = 0xFFFFA726;
                k.ears = stage >= 3 ? Critter.EAR_HORNS : Critter.EAR_TUFT;
                break;
            case Dex.TURTLE:
                k.shape = Critter.SHAPE_TWO; k.snout = true; k.tail = Critter.TAIL_BALL;
                k.ears = stage >= 3 ? Critter.EAR_HORNS : stage == 2 ? Critter.EAR_BEAR : Critter.EAR_NONE;
                break;
            case Dex.FISH:
                k.shape = Critter.SHAPE_BLOB; k.legs = 0; k.wings = true;   // 两片小鳍
                k.ears = stage >= 2 ? Critter.EAR_FROG : Critter.EAR_TUFT;
                break;
            case Dex.BEAN:   // 小蜡烛豆：触角顶上一朵火苗色的小球
                k.shape = Critter.SHAPE_BLOB; k.ears = Critter.EAR_ANTENNA;
                k.accent = stage >= 2 ? 0xFFFFCA28 : 0xFFFF7043;
                break;
            case Dex.BUNNY:
                k.shape = Critter.SHAPE_TWO; k.ears = Critter.EAR_BUNNY;
                k.tail = stage >= 2 ? Critter.TAIL_FOX : Critter.TAIL_BALL;
                k.inner = 0xFFFF9AA2;
                break;
            case Dex.CLOUD:
                k.shape = Critter.SHAPE_BLOB; k.legs = 0; k.ears = Critter.EAR_NONE; k.wings = stage >= 2;
                break;
            case Dex.STAR:
                k.shape = Critter.SHAPE_BLOB; k.legs = 0; k.ears = Critter.EAR_HORNS; k.accent = 0xFFFFEB3B;
                break;
            case Dex.SHROOM:
                k.shape = Critter.SHAPE_BLOB; k.ears = stage >= 2 ? Critter.EAR_BEAR : Critter.EAR_MOUSE; k.inner = 0xFFFFFFFF;
                break;
            default:   // BLOB
                k.shape = Critter.SHAPE_BLOB;
                k.ears = stage >= 3 ? Critter.EAR_HORNS : stage == 2 ? Critter.EAR_TUFT : Critter.EAR_NONE;
                break;
        }
        k.rebuild();
        return k;
    }

    /** 画一只。flip = 朝右；t = 时间（推动画）；alpha 0..255；dark = 只画剪影（图鉴里没见过的）。 */
    void draw(Canvas c, int sp, float x, float y, float size, boolean flip, float t, int face, int alpha, boolean dark) {
        Critter k = crit[sp];
        if (k == null) { k = crit[sp] = build(sp); lastT[sp] = t; k.face = flip ? 1 : -1; }
        float dt = t - lastT[sp];
        if (dt < 0 || dt > 0.1f) dt = 0.016f;
        lastT[sp] = t;
        if (face == FACE_OUCH && lastFace[sp] != FACE_OUCH) k.hurt();
        if (face == FACE_HAPPY && lastFace[sp] != FACE_HAPPY) k.poke();
        lastFace[sp] = face;
        k.pose = face == FACE_SLEEP ? Toon.SLEEP : face == FACE_OUCH ? Toon.HURT : face == FACE_HAPPY ? Toon.HAPPY : Toon.IDLE;
        k.mood = face == FACE_DIZZY ? Toon.WOW : Toon.MOOD_AUTO;
        k.face = flip ? 1 : -1;
        k.alpha = dark ? 1 : alpha / 255f;
        k.shadow = !dark;
        if (dt > 0) k.update(dt);
        int shape = Dex.SHAPE[sp];
        float lift = shape == Dex.FISH || shape == Dex.CLOUD || shape == Dex.STAR ? (10 + 4 * (float) Math.sin(t * 3)) * size / 100f : 0;
        float hgt = size * 1.25f;
        if (dark) {
            darkLayer.setAlpha(alpha);
            c.saveLayer(x - size * 1.1f, y - size * 1.6f, x + size * 1.1f, y + size * 0.2f, darkLayer);
        }
        if (lift > 0) {   // 飘着的：地上留一个影子
            p.setColor(((alpha * 0x33 / 255) << 24));
            r.set(x - size * 0.4f, y - size * 0.07f, x + size * 0.4f, y + size * 0.07f);
            c.drawOval(r, p);
        }
        k.draw(c, x, y - lift, hgt);
        // 属性小装饰：放在头顶（Critter 本地单位里身高 200）
        float headTop = k.shape == Critter.SHAPE_BLOB ? -146 : -160;
        if (shape != Dex.BEAN) {
            this.alpha = dark ? 255 : alpha;
            c.save();
            c.translate(x, y - lift);
            float sc = hgt / 200f;
            c.scale(flip ? -sc : sc, sc);
            c.translate(0, headTop);
            c.scale(1.35f, 1.35f);
            deco(c, Dex.ELEM[sp], Dex.STAGE[sp], 0, 0, t, sp);
            c.restore();
        }
        if (dark) c.restore();
    }

    private int alpha = 255;

    private void col(int argb) {
        int a = ((argb >>> 24) * alpha) / 255;
        p.setColor((argb & 0x00FFFFFF) | (a << 24));
    }

    // ------------------------------------------------------------ 属性装饰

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
}
