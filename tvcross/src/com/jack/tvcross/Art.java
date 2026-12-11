package com.jack.tvcross;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * 插画风格素材（assets/tvcross/art/）：整屏背景、六种颜色的小汽车和货车、三截拼起来的木头、荷叶、鸭窝（前后两层）、小鸭子。
 * 源文件是 covergen/svg/tvcross-art/*.svg，用 sh covergen/svg/render-art.sh tvcross 导出。
 * 小鸭子拆成了几层（两只脚、身子、几种表情的头、两只翅膀），层的转轴记在 art/layers.txt，由 DuckRig 让它扑翅膀、收脚、眨眼。
 * 缺图、或者盒子里画面风格选了简笔卡通（KidCare.art() 为 false）时返回 null / false，调用方退回原来的代码画法。
 */
final class Art {
    static final String[] COLORS = {"red", "blue", "yellow", "purple", "orange", "teal"};
    static final String[] ALL = {"bg.jpg", "log_l.webp", "log_m.webp", "log_r.webp", "pad.webp", "pad_flower.webp",
            "nest_back.webp", "nest_front.webp", "duck.webp",
            "car_red.webp", "car_blue.webp", "car_yellow.webp", "car_purple.webp", "car_orange.webp", "car_teal.webp",
            "truck_red.webp", "truck_blue.webp", "truck_yellow.webp", "truck_purple.webp", "truck_orange.webp", "truck_teal.webp"};

    private final AssetManager am;
    private final HashMap<String, Bitmap> map = new HashMap<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF dst = new RectF();
    private final HashMap<String, ArrayList<Layer>> layers = new HashMap<>();

    /** 一层：名字（wl / wr / eyes / blink）、转轴（画布像素）、前后（-1 在身体后面，0 中间，1 在身体前面）。 */
    static final class Layer {
        String name;
        float px, py;
        int z;
    }

    Art(Context c) {
        am = c.getAssets();
        if (!KidCare.art()) return;
        for (String n : ALL) get(n);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(am.open("tvcross/art/layers.txt")))) {
            String ln;
            while ((ln = r.readLine()) != null) {
                String[] a = ln.trim().split("\\s+");
                if (a.length < 5) continue;
                Layer l = new Layer();
                l.name = a[1];
                l.px = Float.parseFloat(a[2]);
                l.py = Float.parseFloat(a[3]);
                l.z = a[4].equals("back") ? -1 : a[4].equals("front") ? 1 : 0;
                ArrayList<Layer> list = layers.get(a[0]);
                if (list == null) layers.put(a[0], list = new ArrayList<>());
                list.add(l);
                get(a[0] + "_" + l.name + ".webp");
            }
            for (String k : layers.keySet()) get(k + "_base.webp");
        } catch (IOException | NumberFormatException e) {
            layers.clear();
        }
    }

    /** 这张图拆好的层；没有分层，或者缺底图时返回 null。 */
    ArrayList<Layer> layers(String key) {
        if (!KidCare.art() || !has(key + "_base.webp")) return null;
        return layers.get(key);
    }

    /** 画进矩形 d，先绕 (pivX, pivY) 转 angle 度。 */
    boolean drawRot(Canvas c, String name, RectF d, float angle, float pivX, float pivY, int alpha) {
        Bitmap bm = get(name);
        if (bm == null) return false;
        c.save();
        if (angle != 0) c.rotate(angle, pivX, pivY);
        paint.setAlpha(alpha);
        c.drawBitmap(bm, null, d, paint);
        paint.setAlpha(255);
        c.restore();
        return true;
    }

    Bitmap get(String name) {
        if (!KidCare.art()) return null;
        if (map.containsKey(name)) return map.get(name);
        Bitmap b;
        InputStream in = null;
        try {
            in = am.open("tvcross/art/" + name);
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

    /** 铺满一个矩形。 */
    boolean fill(Canvas c, String name, float l, float t, float r, float b, int alpha) {
        Bitmap bm = get(name);
        if (bm == null) return false;
        dst.set(l, t, r, b);
        paint.setAlpha(alpha);
        c.drawBitmap(bm, null, dst, paint);
        paint.setAlpha(255);
        return true;
    }

    boolean fill(Canvas c, String name, float l, float t, float r, float b) { return fill(c, name, l, t, r, b, 255); }

    /** 宽 w，按图的比例定高，中心放在 (x, y)；flip 左右翻转。 */
    boolean center(Canvas c, String name, float x, float y, float w, boolean flip, int alpha) {
        Bitmap bm = get(name);
        if (bm == null) return false;
        float h = w * bm.getHeight() / bm.getWidth();
        if (flip) { c.save(); c.scale(-1, 1, x, y); }
        fill(c, name, x - w / 2, y - h / 2, x + w / 2, y + h / 2, alpha);
        if (flip) c.restore();
        return true;
    }

    /** 底边中点放在 (x, bottom)，高 h；flip 左右翻转。 */
    boolean bottom(Canvas c, String name, float x, float bottom, float h, boolean flip, int alpha) {
        Bitmap bm = get(name);
        if (bm == null) return false;
        float w = h * bm.getWidth() / bm.getHeight();
        if (flip) { c.save(); c.scale(-1, 1, x, bottom); }
        fill(c, name, x - w / 2, bottom - h, x + w / 2, bottom, alpha);
        if (flip) c.restore();
        return true;
    }
}
