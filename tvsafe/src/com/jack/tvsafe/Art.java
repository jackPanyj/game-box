package com.jack.tvsafe;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;

/**
 * 手绘插画素材（assets/tvsafe/art/）：街道背景、安安的各个动作、小汽车、红绿灯。
 * 图是 AI 按同一张角色设定图生成的；缺图、或者盒子里画面风格选了简笔卡通（KidCare.art() 为 false）时
 * 返回 false / null，调用方退回原来的代码画法。
 */
final class Art {
    static final String[] ALL = {"street.jpg", "kid_idle.webp", "kid_walkf.webp", "kid_walkb.webp", "kid_happy.webp",
            "kid_sad.webp", "kid_think.webp", "kid_side.webp", "car_red.webp", "car_blue.webp", "car_yellow.webp",
            "pole.webp", "lampbox.webp"};

    /** 红绿灯图（pole.webp，81×520）里三盏灯的圆心和半径，按图的宽高归一化；灯箱图（lampbox.webp）是从 y=40 裁到 y=270。 */
    static final float LAMP_X = 36f / 81, LAMP_R = 21f / 520;
    static final float[] LAMP_Y = {94f / 520, 154f / 520, 215f / 520};
    static final float BOX_TOP = 40f / 520, BOX_BOTTOM = 270f / 520;

    private final AssetManager am;
    private final HashMap<String, Bitmap> map = new HashMap<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF dst = new RectF();

    Art(Context c) {
        am = c.getAssets();
        if (KidCare.art()) for (String n : ALL) get(n);
    }

    Bitmap get(String name) {
        if (!KidCare.art()) return null;
        if (map.containsKey(name)) return map.get(name);
        Bitmap b = null;
        InputStream in = null;
        try {
            in = am.open("tvsafe/art/" + name);
            b = BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            b = null;
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { }
        }
        map.put(name, b);
        return b;
    }

    boolean has(String name) { return get(name) != null; }

    /** 铺满一个矩形（屏幕像素）。 */
    boolean fill(Canvas c, String name, float l, float t, float r, float b) {
        Bitmap bm = get(name);
        if (bm == null) return false;
        dst.set(l, t, r, b);
        paint.setAlpha(255);
        c.drawBitmap(bm, null, dst, paint);
        return true;
    }

    /** 底边中点放在 (x, bottom)，高 h（屏幕像素）；flip 左右翻转。 */
    boolean bottom(Canvas c, String name, float x, float bottom, float h, boolean flip, int alpha) {
        Bitmap bm = get(name);
        if (bm == null) return false;
        float w = h * bm.getWidth() / bm.getHeight();
        paint.setAlpha(alpha);
        if (flip) {
            c.save();
            c.scale(-1, 1, x, bottom);
        }
        dst.set(x - w / 2, bottom - h, x + w / 2, bottom);
        c.drawBitmap(bm, null, dst, paint);
        if (flip) c.restore();
        paint.setAlpha(255);
        return true;
    }

    /** 图的宽高比（宽 / 高）；没有图时返回 0。 */
    float aspect(String name) {
        Bitmap bm = get(name);
        return bm == null ? 0 : (float) bm.getWidth() / bm.getHeight();
    }
}
