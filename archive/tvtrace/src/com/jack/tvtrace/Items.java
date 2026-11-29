package com.jack.tvtrace;

import java.util.ArrayList;

/**
 * 要描的东西：形状、数字、汉字、小图画。坐标在 0..100 的方格里（y 朝下），每一笔是一串点，按笔顺排列。
 * 建好以后每一笔都重新均匀采样（相邻点约 1.2 格），描线进度按点数算。
 */
final class Items {
    static final String[] CAT_NAMES = {"形状", "数字", "汉字", "图画"};
    static final String[][] NAMES = {
            {"横线", "圆圈", "正方形", "三角形", "星星", "爱心", "闪电线", "蜗牛圈"},
            {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9"},
            {"一", "二", "三", "十", "人", "大", "口", "山", "日", "月", "火", "木", "水", "上", "小", "中"},
            {"小鱼", "房子", "苹果", "太阳", "小船", "花朵", "云朵", "小汽车"}};
    /** ITEMS[类][序号][笔] = {x0, y0, x1, y1, ...} */
    static final float[][][][] ITEMS = new float[4][][][];
    static final float STEP = 1.2f;

    private static final ArrayList<float[]> strokes = new ArrayList<>();
    private static final ArrayList<Float> cur = new ArrayList<>();

    static {
        // ---------- 形状
        ArrayList<float[][]> shapes = new ArrayList<>();
        shapes.add(item(new Runnable() { public void run() { L(15, 50, 85, 50); end(); } }));
        shapes.add(item(new Runnable() { public void run() { arc(50, 50, 35, 35, -90, 270); end(); } }));
        shapes.add(item(new Runnable() { public void run() { L(20, 20, 80, 20, 80, 80, 20, 80, 20, 20); end(); } }));
        shapes.add(item(new Runnable() { public void run() { L(50, 15, 85, 80, 15, 80, 50, 15); end(); } }));
        shapes.add(item(new Runnable() { public void run() {
            for (int k = 0; k <= 5; k++) {
                double a = Math.toRadians(-90 + 144 * k);
                pt(50 + 38 * (float) Math.cos(a), 54 + 38 * (float) Math.sin(a));
            }
            end();
        } }));
        shapes.add(item(new Runnable() { public void run() {
            arc(33, 36, 17, 17, -10, -200); pt(50, 85); arc(67, 36, 17, 17, 20, -190); end();
        } }));
        shapes.add(item(new Runnable() { public void run() { L(10, 62, 25, 36, 40, 62, 55, 36, 70, 62, 85, 36); end(); } }));
        shapes.add(item(new Runnable() { public void run() {
            for (int i = 0; i <= 160; i++) {
                double t = i / 160.0, a = -Math.PI / 2 + t * Math.PI * 2 * 2.25, r = 4 + 32 * t;
                pt(50 + (float) (Math.cos(a) * r), 50 + (float) (Math.sin(a) * r));
            }
            end();
        } }));
        ITEMS[0] = shapes.toArray(new float[0][][]);

        // ---------- 数字（按小朋友常见的写法）
        ArrayList<float[][]> nums = new ArrayList<>();
        nums.add(item(new Runnable() { public void run() { arc(50, 50, 24, 36, -90, -450); end(); } }));
        nums.add(item(new Runnable() { public void run() { L(36, 28, 52, 14, 52, 86); end(); } }));
        nums.add(item(new Runnable() { public void run() { arc(50, 36, 22, 21, -160, 10); pt(28, 85); pt(76, 85); end(); } }));
        nums.add(item(new Runnable() { public void run() { arc(48, 33, 20, 18, -150, 90); arc(48, 68, 22, 17, -90, 150); end(); } }));
        nums.add(item(new Runnable() { public void run() { L(58, 14, 22, 62, 80, 62); end(); L(62, 14, 62, 88); end(); } }));
        nums.add(item(new Runnable() { public void run() { L(34, 16, 32, 46); arc(48, 64, 22, 20, -125, 150); end(); L(34, 16, 72, 16); end(); } }));
        nums.add(item(new Runnable() { public void run() { quad(66, 15, 30, 28, 28, 66); arc(50, 66, 22, 19, 180, -180); end(); } }));
        nums.add(item(new Runnable() { public void run() { L(25, 18, 75, 18, 42, 86); end(); } }));
        nums.add(item(new Runnable() { public void run() {
            for (int i = 0; i <= 160; i++) {
                double th = i / 160.0 * Math.PI * 2;
                pt(50 - 20 * (float) Math.sin(2 * th), 50 - 34 * (float) Math.cos(th));
            }
            end();
        } }));
        nums.add(item(new Runnable() { public void run() { arc(50, 34, 20, 18, 0, -360); pt(66, 86); end(); } }));
        ITEMS[1] = nums.toArray(new float[0][][]);

        // ---------- 汉字（标准笔顺）
        ArrayList<float[][]> han = new ArrayList<>();
        han.add(item(new Runnable() { public void run() { L(15, 50, 85, 50); end(); } }));                                          // 一
        han.add(item(new Runnable() { public void run() { L(28, 32, 72, 32); end(); L(15, 70, 85, 70); end(); } }));                 // 二
        han.add(item(new Runnable() { public void run() { L(28, 22, 72, 22); end(); L(32, 50, 68, 50); end(); L(15, 80, 85, 80); end(); } })); // 三
        han.add(item(new Runnable() { public void run() { L(15, 48, 85, 48); end(); L(50, 12, 50, 90); end(); } }));                 // 十
        han.add(item(new Runnable() { public void run() { quad(52, 12, 48, 55, 15, 88); end(); quad(50, 42, 62, 72, 88, 88); end(); } })); // 人
        han.add(item(new Runnable() { public void run() {                                                                            // 大
            L(15, 40, 85, 40); end(); quad(50, 12, 48, 60, 15, 88); end(); quad(52, 46, 64, 72, 88, 88); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 口
            L(25, 25, 25, 80); end(); L(25, 25, 75, 25, 75, 80); end(); L(25, 80, 75, 80); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 山
            L(50, 12, 50, 82); end(); L(20, 38, 20, 82, 80, 82); end(); L(80, 38, 80, 82); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 日
            L(28, 15, 28, 88); end(); L(28, 15, 72, 15, 72, 88); end(); L(28, 51, 72, 51); end(); L(28, 88, 72, 88); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 月
            quad(30, 15, 30, 70, 18, 88); end(); L(30, 15, 72, 15, 72, 84, 62, 88); end(); L(30, 40, 72, 40); end(); L(30, 62, 72, 62); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 火
            L(28, 32, 36, 48); end(); L(74, 30, 64, 48); end(); quad(50, 12, 50, 60, 18, 88); end(); quad(52, 55, 64, 75, 86, 88); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 木
            L(15, 35, 85, 35); end(); L(50, 12, 50, 90); end(); L(50, 38, 18, 75); end(); L(50, 38, 84, 75); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 水
            L(50, 12, 50, 86, 42, 80); end(); L(18, 38, 40, 38, 18, 72); end(); L(78, 28, 56, 50); end(); quad(54, 48, 66, 72, 86, 86); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 上
            L(45, 15, 45, 82); end(); L(45, 48, 72, 48); end(); L(15, 82, 85, 82); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 小
            L(50, 12, 50, 86, 42, 80); end(); L(32, 40, 22, 66); end(); L(68, 40, 80, 66); end(); } }));
        han.add(item(new Runnable() { public void run() {                                                                            // 中
            L(22, 32, 22, 66); end(); L(22, 32, 78, 32, 78, 66); end(); L(22, 66, 78, 66); end(); L(50, 10, 50, 92); end(); } }));
        ITEMS[2] = han.toArray(new float[0][][]);

        // ---------- 小图画
        ArrayList<float[][]> pics = new ArrayList<>();
        pics.add(item(new Runnable() { public void run() {                                                                           // 小鱼
            quad(18, 50, 44, 20, 70, 50); quad(70, 50, 44, 80, 18, 50); end(); L(70, 50, 88, 34, 88, 66, 70, 50); end(); arc(34, 45, 3.5f, 3.5f, -90, 270); end(); } }));
        pics.add(item(new Runnable() { public void run() {                                                                           // 房子
            L(15, 45, 50, 15, 85, 45); end(); L(22, 45, 22, 85, 78, 85, 78, 45); end(); L(42, 85, 42, 62, 58, 62, 58, 85); end(); } }));
        pics.add(item(new Runnable() { public void run() {                                                                           // 苹果
            arc(50, 60, 30, 28, -84, 264); end(); L(50, 33, 52, 14); end(); quad(52, 24, 64, 10, 74, 18); quad(74, 18, 64, 30, 52, 24); end(); } }));
        pics.add(item(new Runnable() { public void run() {                                                                           // 太阳
            arc(50, 50, 18, 18, -90, 270); end(); L(50, 10, 50, 24); end(); L(90, 50, 76, 50); end(); L(50, 90, 50, 76); end(); L(10, 50, 24, 50); end(); } }));
        pics.add(item(new Runnable() { public void run() {                                                                           // 小船
            L(15, 62, 85, 62, 72, 82, 28, 82, 15, 62); end(); L(50, 62, 50, 14); end(); L(50, 18, 78, 52, 50, 52); end(); } }));
        pics.add(item(new Runnable() { public void run() {                                                                           // 花朵
            for (int i = 0; i <= 180; i++) {
                double th = -Math.PI / 2 + i / 180.0 * Math.PI * 2, r = 14 + 12 * Math.abs(Math.cos(2.5 * (th + Math.PI / 2)));
                pt(50 + (float) (Math.cos(th) * r), 38 + (float) (Math.sin(th) * r));
            }
            end(); L(50, 64, 50, 92); end(); quad(50, 82, 64, 66, 76, 72); end(); } }));
        pics.add(item(new Runnable() { public void run() {                                                                           // 云朵
            pt(30, 66); pt(76, 66); arc(76, 54, 12, 12, 90, -90); arc(56, 40, 16, 16, -10, -170); arc(32, 52, 14, 14, -60, -270); end(); } }));
        pics.add(item(new Runnable() { public void run() {                                                                           // 小汽车
            L(12, 66, 12, 52, 28, 52, 36, 36, 64, 36, 74, 52, 88, 52, 88, 66, 12, 66); end();
            arc(30, 68, 8, 8, -90, 270); end(); arc(70, 68, 8, 8, -90, 270); end(); } }));
        ITEMS[3] = pics.toArray(new float[0][][]);
    }

    private Items() { }

    private static float[][] item(Runnable r) {
        strokes.clear();
        r.run();
        return strokes.toArray(new float[0][]);
    }

    private static void pt(float x, float y) { cur.add(x); cur.add(y); }

    private static void L(float... xy) { for (int i = 0; i + 1 < xy.length; i += 2) pt(xy[i], xy[i + 1]); }

    /** 椭圆弧，角度单位是度，0 = 右边，90 = 下面；a1 < a0 时逆时针走。 */
    private static void arc(float cx, float cy, float rx, float ry, float a0, float a1) {
        int n = Math.max(8, (int) (Math.abs(a1 - a0) / 4));
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(a0 + (a1 - a0) * i / (double) n);
            pt(cx + rx * (float) Math.cos(a), cy + ry * (float) Math.sin(a));
        }
    }

    private static void quad(float x0, float y0, float qx, float qy, float x1, float y1) {
        for (int i = 0; i <= 24; i++) {
            float t = i / 24f, u = 1 - t;
            pt(u * u * x0 + 2 * u * t * qx + t * t * x1, u * u * y0 + 2 * u * t * qy + t * t * y1);
        }
    }

    /** 一笔结束：去掉重复点，按 STEP 均匀重采样。 */
    private static void end() {
        int n = cur.size() / 2;
        float[] raw = new float[n * 2];
        for (int i = 0; i < raw.length; i++) raw[i] = cur.get(i);
        cur.clear();
        ArrayList<Float> out = new ArrayList<>();
        out.add(raw[0]); out.add(raw[1]);
        float carry = 0;
        float px = raw[0], py = raw[1];
        for (int i = 1; i < n; i++) {
            float x1 = raw[2 * i], y1 = raw[2 * i + 1];
            float dx = x1 - px, dy = y1 - py, len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 1e-4f) continue;
            float d = STEP - carry;
            while (d <= len) {
                out.add(px + dx * d / len); out.add(py + dy * d / len);
                d += STEP;
            }
            carry = len - (d - STEP);
            px = x1; py = y1;
        }
        float lx = out.get(out.size() - 2), ly = out.get(out.size() - 1);
        if (Math.abs(lx - px) + Math.abs(ly - py) > 0.3f) { out.add(px); out.add(py); }
        float[] r = new float[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        strokes.add(r);
    }
}
