package com.jack.tvaquarium;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.IOException;
import java.io.InputStream;

/**
 * 手绘插画的鱼（assets/tvaquarium/art/fish_0 … fish_13.webp，下标就是鱼的种类）。
 * 侧身的鱼都朝右画；用 drawBitmapMesh 把身后那一截按 wag 上下弯一弯，尾巴就还能摆。
 * 水母的触须左右飘、伞盖一缩一张；海马下半截轻轻晃；圆圆鲀吃东西时照旧鼓起来。
 * 缺图、或者盒子里画面风格选了简笔卡通（KidCare.art() 为 false）时 draw 返回 false，调用方用原来的代码画法。
 */
final class FishPics {
    static final int N = 14;
    private static final int SEAHORSE = 12, JELLY = 13, PUFFER = 9;
    private static final int MW = 12, MH = 6;

    private static AssetManager am;
    private static final Bitmap[] fish = new Bitmap[N];
    private static final boolean[] tried = new boolean[N];
    private static final float[] verts = new float[(MW + 1) * (MH + 1) * 2];
    private static final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private static final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);

    private FishPics() { }

    static void init(Context c) {
        am = c.getAssets();
        star.setTextAlign(Paint.Align.CENTER);
        if (KidCare.art()) for (int i = 0; i < N; i++) get(i);
    }

    private static Bitmap get(int sp) {
        if (!KidCare.art() || sp < 0 || sp >= N) return null;
        if (!tried[sp]) {
            tried[sp] = true;
            fish[sp] = load("tvaquarium/art/fish_" + sp + ".webp");
        }
        return fish[sp];
    }

    private static Bitmap load(String name) {
        if (am == null) return null;
        InputStream in = null;
        try {
            in = am.open(name);
            return BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { }
        }
    }

    /**
     * 这条鱼的图静止时占的范围（鱼自己的坐标，摆尾、飘动的余量也算进去），商店格子用它来缩放和居中；没有图时返回 false。
     */
    static boolean bounds(int sp, float L, int tail, RectF out) {
        Bitmap bm = get(sp);
        if (bm == null) return false;
        float bw = bm.getWidth(), bh = bm.getHeight();
        if (sp == JELLY) {
            float k = Math.min(1.1f * L / bw, 1.1f * L / bh), w = bw * k, h = bh * k;
            out.set(-w / 2 - 0.08f * L, -0.58f * L, w / 2 + 0.08f * L, -0.58f * L + h * 1.06f);
        } else if (sp == SEAHORSE) {
            float k = Math.min(0.9f * L / bw, 1.45f * L / bh), w = bw * k, h = bh * k;
            out.set(-w / 2 - 0.05f * L, -h / 2 - 3, w / 2 + 0.05f * L, h / 2 + 3);
        } else {
            float l, r, maxH;
            if (sp == PUFFER) {
                float rr = L * 0.45f;
                l = -rr * 1.45f; r = rr * 1.1f; maxH = rr * 2.4f;
            } else {
                l = tail == 2 ? -1.02f * L : -0.72f * L; r = 0.52f * L; maxH = 2 * L;
            }
            float k = Math.min((r - l) / bw, maxH / bh), w = bw * k, h = bh * k, wag = L * 0.08f;
            out.set(r - w, -h / 2 - wag, r, h / 2 + wag);
        }
        return true;
    }

    /**
     * 在鱼自己的坐标里画（原点在身体中间、朝右，L 是这种鱼的身长），和代码画的鱼占差不多的地方。
     * tw 是 -1…1 的摆尾，time 是秒，bob 是海马的上下浮动。
     */
    static boolean draw(Canvas c, int sp, float L, float tw, float phase, float eat, float time, float bob,
                        int tail, float bodyH) {
        Bitmap bm = get(sp);
        if (bm == null) return false;
        float bw = bm.getWidth(), bh = bm.getHeight();
        if (sp == JELLY) {
            float p = (float) Math.max(0, Math.sin(time * 2.2f + phase));
            float k = Math.min(1.1f * L / bw, 1.1f * L / bh);   // 上沿 -0.58L、下沿 +0.52L 左右，商店里不压住名字
            float w = bw * k * (1 - 0.1f * p), h = bh * k * (1 + 0.06f * p);
            float top = -0.58f * L;
            for (int j = 0; j <= MH; j++) {
                float v = j / (float) MH;
                float sway = v > 0.42f ? (float) Math.sin(time * 3 + j * 0.9f + phase) * L * 0.08f * (v - 0.42f) / 0.58f : 0;
                for (int i = 0; i <= MW; i++) put(i, j, -w / 2 + w * i / MW + sway, top + h * v);
            }
            paint.setAlpha(225);
        } else if (sp == SEAHORSE) {
            float k = Math.min(0.9f * L / bw, 1.45f * L / bh);
            float w = bw * k, h = bh * k;
            for (int j = 0; j <= MH; j++) {
                float v = j / (float) MH;
                float sway = v > 0.5f ? tw * L * 0.05f * (v - 0.5f) / 0.5f : 0;
                for (int i = 0; i <= MW; i++) put(i, j, -w / 2 + w * i / MW + sway, -h / 2 + h * v + bob);
            }
            paint.setAlpha(255);
        } else {
            float l, r, maxH;
            if (sp == PUFFER) {
                float rr = L * 0.45f * (1 + 0.3f * eat);
                l = -rr * 1.45f; r = rr * 1.1f; maxH = rr * 2.4f;
            } else {
                l = tail == 2 ? -1.02f * L : -0.72f * L; r = 0.52f * L; maxH = 2 * L;
            }
            float k = Math.min((r - l) / bw, maxH / bh);
            float w = bw * k, h = bh * k, x0 = r - w;
            float wag = tw * L * (sp == PUFFER ? 0.04f : 0.08f), from = sp == PUFFER ? 0.3f : 0.42f;
            for (int i = 0; i <= MW; i++) {
                float u = i / (float) MW;
                float d = u < from ? (from - u) / from : 0;
                float dy = wag * d * d;
                for (int j = 0; j <= MH; j++) put(i, j, x0 + w * u, -h / 2 + h * j / MH + dy);
            }
            paint.setAlpha(255);
            if (sp == 3 || sp == 10 || sp == 11) {   // 月光鱼 / 彩虹鱼 / 金冠鱼：一闪一闪
                c.drawBitmapMesh(bm, MW, MH, verts, 0, null, 0, paint);
                float tl = (float) Math.sin(time * 3 + phase);
                if (tl > 0.4f) {
                    star.setTextSize(L * 0.28f);
                    star.setColor(Color.argb((int) (255 * (tl - 0.4f) / 0.6f), 255, 255, 255));
                    Emo.text(c, "★", -L * 0.05f, -Math.min(h, bodyH * 1.6f) * 0.42f, star);
                }
                return true;
            }
        }
        c.drawBitmapMesh(bm, MW, MH, verts, 0, null, 0, paint);
        return true;
    }

    private static void put(int i, int j, float x, float y) {
        int o = (j * (MW + 1) + i) * 2;
        verts[o] = x;
        verts[o + 1] = y;
    }
}
