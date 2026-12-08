package com.jack.tvvehicle;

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
import java.util.HashMap;

/**
 * 手绘插画素材（assets/tvvehicle/art/）：三张背景、19 种交通工具、调度车、小司机和小姑娘。
 * 交通工具一律画成正侧面、车头朝右（代码里要朝左就翻转）。
 * 缺图、或者盒子里画面风格选了简笔卡通（KidCare.art() 为 false）时返回 false，调用方退回原来的代码画法。
 */
final class Pics {
    /** 按 Quiz 里的交通工具编号排。 */
    static final String[] VEH = {"car", "ambulance", "fire", "police", "excavator", "tractor", "bus", "bike",
            "train", "metro", "truck", "plane", "heli", "rocket", "balloon", "ship", "sailboat", "sub", "boat"};

    /**
     * 每种交通工具在 Veh 本地坐标（宽约 200，地面 y = +62）里的摆放：{最大宽, 最大高, 参考 y, 0 = 底边对齐参考 y / 1 = 中心对齐}。
     * 图按比例缩进这个框里，水平居中。
     */
    private static final float[][] BOX = {
            {196, 116, 63, 0},   // 小汽车
            {200, 124, 63, 0},   // 救护车
            {204, 132, 63, 0},   // 消防车
            {198, 118, 63, 0},   // 警车
            {196, 134, 64, 0},   // 挖掘机
            {196, 132, 63, 0},   // 拖拉机
            {204, 124, 63, 0},   // 公交车
            {190, 120, 62, 0},   // 自行车
            {210, 110, 62, 0},   // 高铁
            {206, 116, 62, 0},   // 地铁
            {206, 128, 63, 0},   // 卡车
            {206, 118, 0, 1},    // 飞机
            {204, 124, 0, 1},    // 直升机
            {120, 176, 0, 1},    // 火箭
            {120, 156, 0, 1},    // 热气球
            {206, 128, 58, 0},   // 轮船
            {190, 150, 60, 0},   // 帆船
            {206, 112, 4, 1},    // 潜水艇
            {190, 100, 60, 0},   // 小船
    };

    /** 警灯位置（图宽高的比例，没有就是 null）：警车、救护车的警灯会一闪一闪。 */
    private static final float[][] LIGHTS = new float[Quiz.NV][];
    static {
        LIGHTS[Quiz.POLICE] = new float[]{0.37f, 0.07f, 0.53f, 0.07f};
        LIGHTS[Quiz.AMBULANCE] = new float[]{0.575f, 0.058f};
    }

    private final AssetManager am;
    private final HashMap<String, Bitmap> map = new HashMap<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();

    Pics(Context c) {
        am = c.getAssets();
        if (KidCare.art()) {
            for (String n : VEH) get(n + ".webp");
            for (String n : new String[]{"sort.jpg", "meadow.jpg", "seaside.jpg", "tow.webp"}) get(n);
        }
    }

    Bitmap get(String name) {
        if (!KidCare.art()) return null;
        if (map.containsKey(name)) return map.get(name);
        Bitmap b;
        InputStream in = null;
        try {
            in = am.open("tvvehicle/art/" + name);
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

    /**
     * 铺满一个矩形（屏幕像素）。屏幕不是 16:9 时（比如下面多一条导航栏），虚拟画面两边会留黑边，
     * 这时以矩形中心等比放大到盖住整个画布；16:9 时 k = 1，和原来完全一样。
     */
    boolean fill(Canvas c, String name, float l, float t, float r, float b) {
        Bitmap bm = get(name);
        if (bm == null) return false;
        float k = Math.max(1, Math.max(c.getWidth() / (r - l), c.getHeight() / (b - t)));
        float cx = (l + r) / 2, cy = (t + b) / 2, hw = (r - l) / 2 * k, hh = (b - t) / 2 * k;
        dst.set(cx - hw, cy - hh, cx + hw, cy + hh);
        paint.setAlpha(255);
        c.drawBitmap(bm, null, dst, paint);
        return true;
    }

    /** 底边中点放在 (x, bottom)，高 h；sx / sy 是以脚底为中心的挤压回弹缩放。 */
    /** 把图等比缩进以 (cx, cy) 为中心、边长 size 的方框里（屏幕坐标）。没有图返回 false。 */
    boolean icon(Canvas c, String name, float cx, float cy, float size) {
        Bitmap bm = get(name);
        if (bm == null) return false;
        float k = size / Math.max(bm.getWidth(), bm.getHeight());
        float w = bm.getWidth() * k, h = bm.getHeight() * k;
        dst.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        paint.setAlpha(255);
        c.drawBitmap(bm, null, dst, paint);
        return true;
    }

    boolean bottom(Canvas c, String name, float x, float bottom, float h, float sx, float sy, boolean flip) {
        Bitmap bm = get(name);
        if (bm == null) return false;
        float w = h * bm.getWidth() / bm.getHeight();
        c.save();
        c.scale(flip ? -sx : sx, sy, x, bottom);
        dst.set(x - w / 2, bottom - h, x + w / 2, bottom);
        paint.setAlpha(255);
        c.drawBitmap(bm, null, dst, paint);
        c.restore();
        return true;
    }

    /**
     * 在 Veh 的本地坐标里画第 id 种交通工具（已经 translate/scale 好）；t 是动画秒数。
     * 原来代码里的小动作照旧：船轻轻摇、直升机上下浮、热气球晃、火箭抖、车子开起来一颠一颠，警灯闪。
     */
    /**
     * 放在调度车车斗上时要往下挪多少（本地单位）：船类插画的底边比地面 62 高一点（浮在水上），
     * 放到车斗上就悬空了，补回来。没有插画时代码画的车本来就贴地，返回 0。
     */
    float bedSink(int id) {
        float[] b = BOX[id];
        if (b[3] != 0 || get(VEH[id] + ".webp") == null) return 0;
        return Math.max(0, 62 - b[2]);
    }

    boolean vehicle(Canvas c, int id, float t) {
        Bitmap bm = get(VEH[id] + ".webp");
        if (bm == null) return false;
        float[] b = BOX[id];
        float a = (float) bm.getWidth() / bm.getHeight();
        float w = b[0], h = w / a;
        if (h > b[1]) { h = b[1]; w = h * a; }
        float top = b[3] == 0 ? b[2] - h : b[2] - h / 2;
        float dx = 0, dy = 0, rot = 0, px = 0, py = 50;
        switch (id) {
            case Quiz.SHIP: dy = (float) Math.sin(t * 3) * 1.5f; break;
            case Quiz.SUB: dy = (float) Math.sin(t * 2.2f) * 2; break;
            case Quiz.SAILBOAT: rot = (float) Math.sin(t * 2.4f) * 2; break;
            case Quiz.BOAT: rot = (float) Math.sin(t * 2.8f) * 2.5f; break;
            case Quiz.HELI: dy = (float) Math.sin(t * 6) * 1.2f; break;
            case Quiz.BALLOON: rot = 2 * (float) Math.sin(t * 2); py = 40; break;
            case Quiz.ROCKET: dx = (float) Math.sin(t * 26) * 0.8f; break;
            case Quiz.PLANE: dy = (float) Math.sin(t * 1.5f) * 1.2f; break;
            default: dy = -Math.abs((float) Math.sin(t * 4)) * 1.6f; break;   // 陆地：开起来一颠一颠
        }
        c.save();
        if (rot != 0) c.rotate(rot, px, py);
        c.translate(dx, dy);
        dst.set(-w / 2, top, w / 2, top + h);
        paint.setAlpha(255);
        c.drawBitmap(bm, null, dst, paint);
        float[] L = LIGHTS[id];
        if (L != null && ((int) (t * 5)) % 2 == 0) {
            for (int i = 0; i + 1 < L.length; i += 2) {
                float lx = -w / 2 + L[i] * w, ly = top + L[i + 1] * h;
                glow.setColor(Color.argb(110, 255, 240, 200));
                c.drawCircle(lx, ly, 13, glow);
                glow.setColor(Color.argb(170, 255, 255, 240));
                c.drawCircle(lx, ly, 6, glow);
            }
        }
        c.restore();
        return true;
    }

    // ---------------------------------------------------------------- 调度车

    /**
     * 调度车图（tow.webp，车头朝右，驾驶室里画着小司机）在 Veh.truckBody 的本地坐标里的位置：
     * 图的左右边、顶边对应的本地 x / y（底边 = 轮子着地 = 0）。车斗的面正好在 y = -66。
     */
    static float TRUCK_L = -150, TRUCK_R = 150, TRUCK_T = -121;   // 车斗上沿（含描边）≈ -69，和原来代码画的一样

    boolean truck(Canvas c, float wob) {
        Bitmap bm = get("tow.webp");
        if (bm == null) return false;
        dst.set(TRUCK_L, TRUCK_T + wob, TRUCK_R, wob);
        paint.setAlpha(255);
        c.drawBitmap(bm, null, dst, paint);
        return true;
    }
}
