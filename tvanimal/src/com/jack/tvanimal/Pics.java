package com.jack.tvanimal;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;

/**
 * 手绘插画素材（assets/tvanimal/art/）：32 只小动物（都是侧身朝右，和代码画的一样）、
 * 草地蓝天的大背景（bg_meadow）、7 个家的画（home_*，在圆角面板里居中裁切）、
 * 两个物品影子关用到的 31 样东西（thing_*：19 种水果蔬菜 + 12 样家里的东西，其余 Things 仍是代码画）。
 * 包里已经有个 Art 类（代码画小图的基础笔），所以这个叫 Pics。
 * 缺图、或者盒子里画面风格选了简笔卡通（KidCare.art() 为 false）时返回 false，调用方退回原来的代码画法。
 */
final class Pics {
    /** 文件名按 Beasts 的 id 排。 */
    static final String[] BEAST = {"cat", "dog", "rabbit", "bear", "fox", "mouse", "chick", "frog", "fish", "bird",
            "duck", "pig", "cow", "sheep", "horse", "elephant", "giraffe", "monkey", "lion",
            "turtle", "snake", "butterfly", "bee", "whale", "penguin", "owl",
            "panda", "tiger", "zebra", "hippo", "croc", "hedgehog"};

    /** 家的画，按 Data.Z_POND … Z_MEAT 排。 */
    static final String[] HOME = {"home_pond", "home_sky", "home_forest", "home_farm", "home_ground", "home_grass", "home_meat"};
    /** 面板比图扁时，竖着从哪儿裁（0 顶、0.5 中、1 底）：池塘、草地往下看水面草丛，天空稍靠上。 */
    private static final float[] HOME_ANCHOR = {0.6f, 0.45f, 0.5f, 0.6f, 0.6f, 0.6f, 0.65f};

    /** 物品插画，下标是 Things 的 id；null 表示这样东西没有插画、一直用代码画。 */
    private static final String[] THING = new String[Things.N];
    static {
        String[] fv = {"apple", "banana", "orange", "grape", "straw", "melon", "pear", "cherry", "lemon", "peach", "pineapple",
                "carrot", "broccoli", "cucumber", "eggplant", "pumpkin", "mushroom", "cabbage", "onion"};
        for (int i = 0; i < fv.length; i++) THING[Things.APPLE + i] = "thing_" + fv[i];
        String[] home = {"bed", "chair", "table", "door", "window", "lamp", "cup", "book", "clock", "sofa", "bowl", "key"};
        for (int i = 0; i < home.length; i++) THING[Things.BED + i] = "thing_" + home[i];
    }

    private static AssetManager am;
    private static final Bitmap[] things = new Bitmap[Things.N];
    private static final boolean[] thingTried = new boolean[Things.N];
    private static Bitmap meadow;
    private static boolean meadowTried;
    private static final Bitmap[] homes = new Bitmap[HOME.length];
    private static final boolean[] homeTried = new boolean[HOME.length];
    private static final Path clip = new Path();
    private static final Rect src = new Rect();
    private static final Bitmap[] beasts = new Bitmap[BEAST.length];
    private static final boolean[] tried = new boolean[BEAST.length];
    private static final int[] pose = new int[BEAST.length];
    private static final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private static final RectF dst = new RectF();

    private Pics() { }

    static void init(Context c) {
        am = c.getAssets();
        if (KidCare.art()) {
            for (int i = 0; i < BEAST.length; i++) beast(i);
            meadow();
            for (int i = 0; i < HOME.length; i++) home(i);
        }
    }

    static Bitmap meadow() {
        if (!KidCare.art()) return null;
        if (!meadowTried) { meadowTried = true; meadow = load("bg_meadow.webp"); }
        return meadow;
    }

    static Bitmap home(int kind) {
        if (!KidCare.art() || kind < 0 || kind >= HOME.length) return null;
        if (!homeTried[kind]) { homeTried[kind] = true; homes[kind] = load(HOME[kind] + ".webp"); }
        return homes[kind];
    }

    /** 大背景铺满 (l,t)-(r,b)（屏幕像素，传虚拟画布 1600×900 换算后的矩形）。 */
    static boolean bg(Canvas c, float l, float t, float r, float b) {
        Bitmap bm = meadow();
        if (bm == null) return false;
        dst.set(l, t, r, b);
        c.drawBitmap(bm, null, dst, paint);
        return true;
    }

    /** 家的画：按比例铺满圆角矩形（屏幕像素），多出来的部分居中裁掉。 */
    static boolean home(Canvas c, int kind, float l, float t, float r, float b, float rad) {
        Bitmap bm = home(kind);
        if (bm == null) return false;
        float w = r - l, h = b - t, bw = bm.getWidth(), bh = bm.getHeight();
        if (bw / bh > w / h) {   // 图更宽：左右裁
            int sw = Math.round(bh * w / h), x0 = Math.round((bw - sw) / 2);
            src.set(x0, 0, x0 + sw, (int) bh);
        } else {                 // 图更高：上下裁
            int sh = Math.round(bw * h / w), y0 = Math.round((bh - sh) * HOME_ANCHOR[kind]);
            src.set(0, y0, (int) bw, y0 + sh);
        }
        c.save();
        clip.reset();
        dst.set(l, t, r, b);
        clip.addRoundRect(dst, rad, rad, Path.Direction.CW);
        c.clipPath(clip);
        c.drawBitmap(bm, src, dst, paint);
        c.restore();
        return true;
    }

    private static final HashMap<String, Bitmap> props = new HashMap<>();

    /** 布景插画（躲猫猫的草丛、大树）：用到时才解码；简笔卡通或缺图返回 null。 */
    static Bitmap prop(String name) {
        if (!KidCare.art()) return null;
        if (!props.containsKey(name)) props.put(name, load(name));
        return props.get(name);
    }

    /** 底边中点在 (cx, bottom)、宽 w 的布景插画（屏幕像素，高按比例）。缺图返回 false。 */
    static boolean drawProp(Canvas c, String name, float cx, float bottom, float w) {
        Bitmap bm = prop(name);
        if (bm == null) return false;
        float h = w * bm.getHeight() / bm.getWidth();
        dst.set(cx - w / 2, bottom - h, cx + w / 2, bottom);
        c.drawBitmap(bm, null, dst, paint);
        return true;
    }

    private static Bitmap load(String name) {
        if (am == null) return null;
        InputStream in = null;
        try {
            in = am.open("tvanimal/art/" + name);
            return BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { }
        }
    }

    static Bitmap beast(int id) {
        if (!KidCare.art() || id < 0 || id >= BEAST.length) return null;
        if (!tried[id]) { tried[id] = true; beasts[id] = load(BEAST[id] + ".webp"); }
        return beasts[id];
    }

    /** 物品插画（只有两个物品影子关那 31 样有；用到时才解码，每张最长边 320px）。 */
    static Bitmap thing(int id) {
        if (!KidCare.art() || id < 0 || id >= THING.length || THING[id] == null) return null;
        if (!thingTried[id]) { thingTried[id] = true; things[id] = load(THING[id] + ".webp"); }
        return things[id];
    }

    /**
     * 画一样插画物品，参数和 Things.draw 一样：cx,cy 是小图中心，size 是小图边长（屏幕像素）。
     * 图按比例缩进 0.9 × size 的方框、居中（代码画的东西也大致占 ±90/200），所以影子、选项卡片、关卡图标的位置大小都不变。
     * 画影子时 Game 把它画进离屏小图再用滤色画笔着色，插画的透明底正好变成影子的轮廓。
     */
    static boolean drawThing(Canvas c, int id, float cx, float cy, float size) {
        Bitmap bm = thing(id);
        if (bm == null) return false;
        float box = size * 0.9f, bw = bm.getWidth(), bh = bm.getHeight();
        float k = Math.min(box / bw, box / bh);
        float w = bw * k, h = bh * k;
        dst.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        c.drawBitmap(bm, null, dst, paint);
        return true;
    }

    static void pose(int id, int p) { if (id >= 0 && id < pose.length) pose[id] = p; }

    /** 在水里游、在天上飞的：画在小图正中间，上下飘；其余的脚踩在小图底边附近。 */
    private static boolean floats(int id) {
        return id == Beasts.FISH || id == Beasts.WHALE || id == Beasts.BUTTERFLY || id == Beasts.BEE;
    }

    /**
     * 画一只插画小动物，参数和 Beasts.draw 一样：cx,cy 是小图中心，size 是小图边长（屏幕像素），t 是时间。
     * 图按比例缩进 0.9 × size 的方框；动作：站着轻轻呼吸，走路左右摇摆、一颠一颠，开心时蹦跳带挤压回弹，飞的上下飘。
     * t 为 0（画影子用）时不带任何动作。
     */
    static boolean drawBeast(Canvas c, int id, float cx, float cy, float size, float t) {
        Bitmap bm = beast(id);
        if (bm == null) return false;
        float box = size * 0.9f, bw = bm.getWidth(), bh = bm.getHeight();
        float k = Math.min(box / bw, box / bh);
        float w = bw * k, h = bh * k;
        boolean fl = floats(id);
        float bottom = fl ? cy + h / 2 : cy + size * 0.45f;
        float live = t == 0 ? 0 : 1, ph = id * 0.7f;
        float sx = 1, sy = 1, rot = 0, lift = 0;
        int p = pose[id];
        if (fl) {
            lift = live * (float) Math.sin(t * 3 + ph) * size * 0.025f;
            if (id == Beasts.BUTTERFLY) sx = 1 - live * 0.14f * Math.abs((float) Math.sin(t * 7));
            else rot = live * (float) Math.sin(t * 4 + ph) * 4;
        } else if (p == Toon.WALK || p == Toon.RUN) {
            float u = t * 11;
            rot = live * (float) Math.sin(u) * 5;
            lift = live * Math.abs((float) Math.sin(u)) * size * 0.04f;
        } else if (p == Toon.HAPPY) {
            float u = (float) Math.sin(t * 7);
            lift = live * Math.abs(u) * size * 0.07f;
            float sq = live * (1 - Math.abs(u));   // 落地那一下压扁
            sx = 1 + 0.07f * sq; sy = 1 - 0.07f * sq;
        } else {
            float u = (float) Math.sin(t * 2.6f + ph);
            sy = 1 + live * 0.02f * u; sx = 1 - live * 0.01f * u;
        }
        c.save();
        c.translate(cx, bottom - lift);
        c.rotate(rot);
        c.scale(sx, sy);
        dst.set(-w / 2, -h, w / 2, 0);
        c.drawBitmap(bm, null, dst, paint);
        c.restore();
        return true;
    }
}
