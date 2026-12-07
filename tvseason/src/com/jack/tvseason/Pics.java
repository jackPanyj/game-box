package com.jack.tvseason;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;

/**
 * 手绘插画素材（assets/tvseason/art/）：同一棵大树、同一片草地的春夏秋冬四张背景，和小米（小朋友）。
 * 四张背景是按同一张布局草图、再以春天那张为参考图生成的，构图一致，转季节时直接交叉淡入淡出。
 * 缺图、或者盒子里画面风格选了简笔卡通（KidCare.art() 为 false）时返回 false，调用方退回原来的代码画法。
 */
final class Pics {
    static final String[] BG = {"bg_spring.jpg", "bg_summer.jpg", "bg_autumn.jpg", "bg_winter.jpg"};
    static final String KID = "kid.webp";
    private static final String[] ALL = {BG[0], BG[1], BG[2], BG[3], KID};

    private final AssetManager am;
    private final HashMap<String, Bitmap> map = new HashMap<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    /** 一团边缘完全虚化的白色圆斑（中心不透明，向外渐隐），拼云朵、太阳光晕用，比硬边圆更像水彩。 */
    private Bitmap soft;
    private final Paint softP = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final PorterDuffColorFilter sunTint = new PorterDuffColorFilter(0xFFFFE9A6, PorterDuff.Mode.MULTIPLY);
    private final PorterDuffColorFilter shadowTint = new PorterDuffColorFilter(0xFFC9D3E0, PorterDuff.Mode.MULTIPLY);

    Pics(Context c) {
        am = c.getAssets();
        if (KidCare.art()) for (String n : ALL) get(n);
    }

    private Bitmap soft() {
        if (soft == null) {
            soft = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new RadialGradient(64, 64, 64, new int[]{0xFFFFFFFF, 0xF0FFFFFF, 0x80FFFFFF, 0x00FFFFFF},
                    new float[]{0, 0.45f, 0.75f, 1}, Shader.TileMode.CLAMP));
            new Canvas(soft).drawCircle(64, 64, 64, p);
        }
        return soft;
    }

    private void blob(Canvas c, float x, float y, float rx, float ry, int alpha) {
        dst.set(x - rx, y - ry, x + rx, y + ry);
        softP.setAlpha(Math.max(0, Math.min(255, alpha)));
        c.drawBitmap(soft(), null, dst, softP);
    }

    /** 柔边云朵（屏幕像素，w 是宽度，和 Ui.cloud 的大小差不多）：底下一层淡淡的蓝灰影子，上面几团白。 */
    void cloud(Canvas c, float x, float y, float w, int alpha) {
        float k = w / 200f;
        softP.setColorFilter(shadowTint);
        blob(c, x + 4 * k, y + 30 * k, 105 * k, 34 * k, alpha);
        softP.setColorFilter(null);
        blob(c, x - 55 * k, y + 12 * k, 55 * k, 44 * k, alpha);
        blob(c, x - 2 * k, y - 10 * k, 72 * k, 62 * k, alpha);
        blob(c, x + 58 * k, y + 8 * k, 58 * k, 46 * k, alpha);
        blob(c, x + 2 * k, y + 22 * k, 100 * k, 32 * k, alpha);
    }

    /** 一条柔边的雾带（屏幕像素，中心 (x,y)，半宽 rx、半高 ry）。 */
    void mist(Canvas c, float x, float y, float rx, float ry, int alpha) {
        softP.setColorFilter(null);
        blob(c, x, y, rx, ry, alpha);
    }

    // 两个渐变缓存（雨天压暗、雾各用一个），只在屏幕尺寸或颜色变了时重建；浓淡用画笔的 alpha 调
    private final LinearGradient[] fadeG = new LinearGradient[2];
    private final float[] fadeKey = new float[4];
    private final int[] fadeRgb = new int[2];

    /**
     * 纵向渐变的一层颜色，从 top 到 bottom（屏幕像素），宽 w。slot 0：上面是 color、往下渐隐；
     * slot 1：上面透明、往下变成 color。color 的 alpha 是整层的浓淡。
     */
    void fade(Canvas c, int slot, float top, float w, float bottom, int color) {
        int rgb = color | 0xFF000000;
        if (fadeG[slot] == null || fadeKey[slot * 2] != top || fadeKey[slot * 2 + 1] != bottom || fadeRgb[slot] != rgb) {
            int clear = rgb & 0x00FFFFFF;
            fadeG[slot] = new LinearGradient(0, top, 0, bottom, slot == 1 ? clear : rgb, slot == 1 ? rgb : clear, Shader.TileMode.CLAMP);
            fadeKey[slot * 2] = top; fadeKey[slot * 2 + 1] = bottom; fadeRgb[slot] = rgb;
        }
        shade.setShader(fadeG[slot]);
        shade.setColor(0xFFFFFFFF);
        shade.setAlpha(Color.alpha(color));
        c.drawRect(0, top, w, bottom, shade);
        shade.setShader(null);
        shade.setAlpha(255);
    }

    /** 柔和的太阳：一圈暖黄光晕 + 边缘微微虚化的圆盘（屏幕像素，r 是圆盘半径）。glow 是光晕的强度。 */
    void sun(Canvas c, float x, float y, float r, int alpha, float glow) {
        softP.setColorFilter(sunTint);
        blob(c, x, y, r * 3.4f, r * 3.4f, (int) (alpha * 0.55f * glow));
        blob(c, x, y, r * 1.9f, r * 1.9f, (int) (alpha * 0.8f));
        softP.setColorFilter(null);
        shade.setColor(Color.argb(alpha, 255, 226, 120));
        c.drawCircle(x, y, r, shade);
        shade.setColor(Color.argb((int) (alpha * 0.85f), 255, 246, 200));
        c.drawCircle(x - r * 0.12f, y - r * 0.12f, r * 0.72f, shade);
    }

    Bitmap get(String name) {
        if (!KidCare.art()) return null;
        if (map.containsKey(name)) return map.get(name);
        Bitmap b = null;
        InputStream in = null;
        try {
            in = am.open("tvseason/art/" + name);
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

    /** 四张季节背景都在才用插画背景。 */
    boolean hasWorld() {
        for (String n : BG) if (!has(n)) return false;
        return true;
    }

    /**
     * 画一张背景：虚拟画布 (l,t)-(r,b) 是 1600×900 区域在屏幕上的位置；屏幕比 16:9 更宽或更高时按“铺满”放大，
     * 中心不变，这样树和地面线跟虚拟坐标仍然对得上。
     */
    void world(Canvas c, String name, float l, float t, float r, float b, int viewW, int viewH, int alpha) {
        Bitmap bm = get(name);
        if (bm == null) return;
        float cx = (l + r) / 2, cy = (t + b) / 2;
        float k = Math.max(1, Math.max(viewW / (r - l), viewH / (b - t)));
        float hw = (r - l) / 2 * k, hh = (b - t) / 2 * k;
        dst.set(cx - hw, cy - hh, cx + hw, cy + hh);
        paint.setAlpha(alpha);
        c.drawBitmap(bm, null, dst, paint);
        paint.setAlpha(255);
    }

    /**
     * 小米：脚底中点在 (x, feet)，从发顶到脚底高 h（屏幕像素）。
     * sq 是 Toon 的挤压回弹量（和代码画的小人一样：横向 1+0.4sq，纵向 1-0.4sq，以脚底为原点），
     * breathe 是待机时轻微的呼吸起伏。
     */
    boolean kid(Canvas c, float x, float feet, float h, float sq, float breathe) {
        Bitmap bm = get(KID);
        if (bm == null) return false;
        float w = h * bm.getWidth() / bm.getHeight();
        // 脚下的影子（同 Toon：深棕色半透明椭圆）
        shade.setColor(0x342C241E);
        float sw = h * 0.21f * (1 + sq * 0.3f);
        dst.set(x - sw, feet - h * 0.022f, x + sw, feet + h * 0.028f);
        c.drawOval(dst, shade);
        c.save();
        c.scale(1 + sq * 0.4f - breathe * 0.5f, 1 - sq * 0.4f + breathe, x, feet);
        dst.set(x - w / 2, feet - h, x + w / 2, feet);
        paint.setAlpha(255);
        c.drawBitmap(bm, null, dst, paint);
        c.restore();
        return true;
    }
}
