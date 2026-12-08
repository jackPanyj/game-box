package com.jack.tvfirework;

import android.app.Activity;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.lang.ref.SoftReference;
import java.util.HashMap;
import java.util.HashSet;

/**
 * 手绘角色（每个游戏里都有一份一样的，由 common/ChrArt.java.tmpl 生成，别手改）。
 *
 * Toon（小朋友）和 Critter（小动物）画风选“手绘插画”时，改用合集包 assets/chr/ 里的手绘图：
 * 每种外观（颜色、发型、耳朵……算出一个 key）有 5 张：0 站着、1 开心、2 难过、3 侧面、4 睡觉。
 * assets/chr/index.txt 每行“名字 左 上 右 下”，是这张图在角色自己坐标里（脚底为原点）该占的框，
 * 和代码画法的轮廓对齐，所以换成手绘图后位置、大小都不变。没有图的外观照旧用代码画。
 *
 * 做图：游戏启动时带 --ez dump_chr true，每种外观第一次出现时把代码画法的 5 个姿势存成 PNG
 * （外部存储 files/chr/，index.txt 记着缩放和脚底位置），拿去转成手绘图后放进 common/chr/。
 */
final class ChrArt {
    static final int CALM = 0, JOY = 1, SAD = 2, SIDE = 3, SLEEP = 4, GROUPS = 5;
    /** 导出图的画布和角色脚底位置（像素）。 */
    static final int DW = 512, DH = 640, DX = 256, DY = 600;

    private static AssetManager am;
    private static boolean on, dump;
    private static File dir;
    private static final HashMap<String, float[]> INDEX = new HashMap<>();
    private static final HashMap<String, SoftReference<Bitmap>> CACHE = new HashMap<>();
    private static final HashSet<String> MISS = new HashSet<>(), DUMPED = new HashSet<>();
    private static boolean loaded;
    private static final Paint BP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final RectF R = new RectF();

    private ChrArt() { }

    static void init(Activity a, boolean art) {
        am = a.getAssets();
        dump = a.getIntent().getBooleanExtra("dump_chr", false);
        on = art && !dump;
        if (dump) {
            File ext = a.getExternalFilesDir(null);
            dir = ext != null ? new File(ext, "chr") : null;
            if (dir != null) dir.mkdirs();
        }
        if (!loaded) {
            loaded = true;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(am.open("chr/index.txt")))) {
                String ln;
                while ((ln = r.readLine()) != null) {
                    String[] p = ln.trim().split(" ");
                    if (p.length < 5) continue;
                    INDEX.put(p[0], new float[]{Float.parseFloat(p[1]), Float.parseFloat(p[2]),
                            Float.parseFloat(p[3]), Float.parseFloat(p[4])});
                }
            } catch (Exception e) {
                // 单独装的游戏没有手绘角色
            }
        }
    }

    /** 这种外观有手绘图、并且画风是手绘插画。 */
    static boolean has(String key) { return on && INDEX.containsKey(key + "_" + CALM); }

    /**
     * 在当前坐标系（脚底为原点、单位是角色自己的设计单位）里画一张手绘图，没有这张就退回 CALM / SIDE。
     * 返回 false 表示连退回的图都没有。
     */
    static boolean draw(Canvas c, String key, int g, int alpha) {
        String name = key + "_" + g;
        float[] r = INDEX.get(name);
        if (r == null) { name = key + "_" + (g == SIDE ? SIDE : CALM); r = INDEX.get(name); }
        if (r == null) return false;
        Bitmap b = bmp(name);
        if (b == null) return false;
        R.set(r[0], r[1], r[2], r[3]);
        BP.setAlpha(alpha);
        c.drawBitmap(b, null, R, BP);
        return true;
    }

    private static Bitmap bmp(String name) {
        SoftReference<Bitmap> ref = CACHE.get(name);
        Bitmap b = ref != null ? ref.get() : null;
        if (b != null || MISS.contains(name)) return b;
        try (java.io.InputStream in = am.open("chr/" + name + ".webp")) {
            b = BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            b = null;
        }
        if (b == null) MISS.add(name);
        else CACHE.put(name, new SoftReference<>(b));
        return b;
    }

    /** 导出模式下，这种外观还没导出过：返回 true，调用方去画 5 个姿势。 */
    static boolean claim(String key) { return dump && dir != null && DUMPED.add(key); }

    static boolean dumping() { return dump; }

    /** 存一张代码画法的姿势图；k = 设计单位到像素的缩放（脚底在 DX, DY）。 */
    static void save(String name, Bitmap b, float k) {
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (Exception e) {
            return;
        }
        try (FileWriter w = new FileWriter(new File(dir, "index.txt"), true)) {
            w.write(name + " " + k + "\n");
        } catch (Exception ignored) {
        }
    }

    static String hex(String s) {
        int h = 0x811C9DC5;
        for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 0x01000193; }
        return String.format("%08x", h);
    }
}
