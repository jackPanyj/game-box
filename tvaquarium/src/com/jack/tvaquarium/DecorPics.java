package com.jack.tvaquarium;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import java.io.IOException;
import java.io.InputStream;

/**
 * 手绘插画的水草和装饰（assets/tvaquarium/art/decor_0 … decor_11.webp，下标就是装饰的种类），
 * 还有右边三个泡泡按钮的图标（btn_fish / btn_plant / btn_moon.webp）。
 * 水草、珊瑚、海带、海葵用 drawBitmapMesh 越往上越晃；宝箱和珍珠蚌把图在接缝处切开，上半截绕后边的合页掀开。
 * 缺图、或者画面风格选了简笔卡通（KidCare.art() 为 false）时 draw 返回 false，调用方用原来的代码画法。
 */
final class DecorPics {
    static final int N = 12;
    private static final int SEAWEED = 0, CORAL = 1, KELP = 2, CHEST = 7, CLAM = 8, ANEMONE = 11;
    /** 每种装饰最多占多宽、多高（装饰自己的坐标，原点在底部中间），和代码画法差不多大。 */
    private static final float[] MAX_W = {150, 170, 100, 120, 160, 225, 95, 140, 125, 165, 215, 175};
    private static final float[] MAX_H = {265, 185, 375, 85, 125, 295, 80, 105, 80, 200, 210, 125};
    /** 往上晃多少（顶上的位移）；0 是不晃。 */
    private static final float[] SWAY = {26, 4, 30, 0, 0, 0, 0, 0, 0, 0, 0, 9};
    /** 宝箱、珍珠蚌的盖子从图的哪一行切开（占图高的比例）。 */
    private static final float CHEST_SEAM = 0.47f, CLAM_SEAM = 0.665f;
    private static final int MW = 4, MH = 10;

    private static AssetManager am;
    private static final Bitmap[] pic = new Bitmap[N];
    private static final boolean[] tried = new boolean[N];
    private static final float[] verts = new float[(MW + 1) * (MH + 1) * 2];
    private static final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private static final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Rect src = new Rect();
    private static final RectF dst = new RectF();

    private DecorPics() { }

    static void init(Context c) {
        am = c.getAssets();
        if (KidCare.art()) for (int i = 0; i < N; i++) get(i);
    }

    private static Bitmap get(int type) {
        if (!KidCare.art() || type < 0 || type >= N) return null;
        if (!tried[type]) {
            tried[type] = true;
            pic[type] = load("tvaquarium/art/decor_" + type + ".webp");
        }
        return pic[type];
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

    private static final String[] ICON = {"btn_fish", "btn_plant", "btn_moon"};
    private static final Bitmap[] icon = new Bitmap[ICON.length];
    private static final boolean[] iconTried = new boolean[ICON.length];

    /** 右边泡泡按钮和商店标题的手绘图标（0 鱼、1 水草、2 月亮），最长边 box、中心在 (cx, cy)，都是屏幕像素；没有图时返回 false。 */
    static boolean drawIcon(Canvas c, int i, float cx, float cy, float box, int al) {
        if (!KidCare.art() || i < 0 || i >= ICON.length) return false;
        if (!iconTried[i]) {
            iconTried[i] = true;
            icon[i] = load("tvaquarium/art/" + ICON[i] + ".webp");
        }
        Bitmap bm = icon[i];
        if (bm == null) return false;
        float k = box / Math.max(bm.getWidth(), bm.getHeight()), w = bm.getWidth() * k, h = bm.getHeight() * k;
        dst.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        paint.setAlpha(al);
        c.drawBitmap(bm, null, dst, paint);
        return true;
    }

    /** 商店格子里：缩放到正好放进 boxW × boxH（装饰坐标里画出来的真实大小）；没有图时返回 -1。 */
    static float fit(int type, float boxW, float boxH) {
        Bitmap bm = get(type);
        if (bm == null) return -1;
        float k = Math.min(MAX_W[type] / bm.getWidth(), MAX_H[type] / bm.getHeight());
        return Math.min(boxW / (bm.getWidth() * k), boxH / (bm.getHeight() * k));
    }

    /** 在装饰自己的坐标里画（原点在底部中间）。time 是秒，x 让每棵水草晃得不一样，open 是盖子掀开多少，al 是透明度 0…255。 */
    static boolean draw(Canvas c, int type, float time, float x, float open, int al) {
        Bitmap bm = get(type);
        if (bm == null) return false;
        int bw = bm.getWidth(), bh = bm.getHeight();
        float k = Math.min(MAX_W[type] / bw, MAX_H[type] / bh);
        float w = bw * k, h = bh * k, top = 6 - h;   // 底边往沙子里埋一点
        paint.setAlpha(al);
        if (SWAY[type] > 0) {
            float ph = time * (type == KELP ? 1.2f : 1.3f) + x * 0.01f;
            for (int j = 0; j <= MH; j++) {
                float up = 1 - j / (float) MH;                       // 0 在根上，1 在顶上
                float dx = SWAY[type] * (float) Math.pow(up, 1.5) * (float) Math.sin(ph + up * 1.4f);
                for (int i = 0; i <= MW; i++) {
                    int o = (j * (MW + 1) + i) * 2;
                    verts[o] = -w / 2 + w * i / MW + dx;
                    verts[o + 1] = top + h * j / MH;
                }
            }
            c.drawBitmapMesh(bm, MW, MH, verts, 0, null, 0, paint);
            return true;
        }
        if ((type == CHEST || type == CLAM) && open > 0.01f) {
            float seamF = type == CHEST ? CHEST_SEAM : CLAM_SEAM;
            int sy = Math.round(bh * seamF);
            float seam = top + h * seamF;
            src.set(0, sy, bw, bh);
            dst.set(-w / 2, seam, w / 2, top + h);
            c.drawBitmap(bm, src, dst, paint);
            if (type == CHEST) {   // 里面闪闪的金子
                glow.setColor(Color.argb(al, 255, 213, 79));
                dst.set(-w * 0.4f, seam - h * 0.16f, w * 0.4f, seam + h * 0.1f);
                c.drawOval(dst, glow);
                glow.setColor(Color.argb(al * 3 / 4, 255, 248, 200));
                dst.set(-w * 0.2f, seam - h * 0.12f, w * 0.05f, seam - h * 0.02f);
                c.drawOval(dst, glow);
            } else {               // 一颗珍珠
                float r = h * 0.2f;
                glow.setColor(Color.argb(al, 250, 245, 255));
                c.drawCircle(0, seam - r * 0.6f, r, glow);
                glow.setColor(Color.argb(al, 255, 255, 255));
                c.drawCircle(-r * 0.3f, seam - r, r * 0.35f, glow);
            }
            c.save();
            c.rotate((type == CHEST ? -55 : -50) * open, -w / 2 + w * 0.08f, seam);
            src.set(0, 0, bw, sy);
            dst.set(-w / 2, top, w / 2, seam);
            c.drawBitmap(bm, src, dst, paint);
            c.restore();
            return true;
        }
        dst.set(-w / 2, top, w / 2, top + h);
        c.drawBitmap(bm, null, dst, paint);
        return true;
    }
}
