package com.jack.tvtangram;

import java.util.Arrays;

/**
 * 七巧板的几何（纯 Java，游戏和离线校验共用）。
 * 单位：七块拼成的大正方形边长 4。块：0、1 大三角，2 中三角，3、4 小三角，5 正方形，6 平行四边形。
 * 每块的姿势 = 中心点 (cx, cy) + 旋转 k×45°（顺时针）+ 是否翻面 f。
 * 每个剪影都是由一组真实的七巧板摆法（7 个"槽位"）拼出来的，所以一定拼得出来；
 * 同类的块（两块大三角、两块小三角）可以互换槽位。
 */
final class TangramLogic {
    static final int LARGE = 0, MEDIUM = 1, SMALL = 2, SQUARE = 3, PARA = 4;
    static final int[] PIECE_TYPE = {LARGE, LARGE, MEDIUM, SMALL, SMALL, SQUARE, PARA};
    /** 小朋友先拼哪几块（简单的关卡只拼前几块，剩下的事先摆好）。 */
    static final int[] EASY_ORDER = {0, 1, 2, 5, 3, 4, 6};

    /** 每种块在 k=0、不翻面时的形状（顶点）。 */
    static final double[][][] BASE = {
            {{0, 0}, {4, 0}, {2, 2}},
            {{0, 0}, {2, 0}, {0, 2}},
            {{0, 0}, {2, 0}, {1, 1}},
            {{1, 0}, {2, 1}, {1, 2}, {0, 1}},
            {{0, 0}, {2, 0}, {3, 1}, {1, 1}},
    };

    /** 以中心为原点的局部顶点。 */
    static double[][] local(int type) {
        double[][] b = BASE[type];
        double cx = 0, cy = 0;
        for (double[] v : b) { cx += v[0]; cy += v[1]; }
        cx /= b.length; cy /= b.length;
        double[][] r = new double[b.length][2];
        for (int i = 0; i < b.length; i++) { r[i][0] = b[i][0] - cx; r[i][1] = b[i][1] - cy; }
        return r;
    }

    /** 局部顶点经过翻面、旋转后的样子（还没平移）。 */
    static double[][] posed(int type, int k, int f) {
        double[][] l = local(type);
        double a = Math.toRadians(k * 45), c = Math.cos(a), s = Math.sin(a);
        double[][] r = new double[l.length][2];
        for (int i = 0; i < l.length; i++) {
            double x = f == 1 ? -l[i][0] : l[i][0], y = l[i][1];
            r[i][0] = x * c - y * s;
            r[i][1] = x * s + y * c;
        }
        return r;
    }

    /** 顶点集合（不计顺序）一样就算方向对上了。 */
    static boolean sameShape(double[][] a, double[][] b) {
        if (a.length != b.length) return false;
        boolean[] used = new boolean[b.length];
        for (double[] p : a) {
            boolean ok = false;
            for (int j = 0; j < b.length; j++) {
                if (used[j]) continue;
                if (Math.abs(p[0] - b[j][0]) < 1e-3 && Math.abs(p[1] - b[j][1]) < 1e-3) { used[j] = true; ok = true; break; }
            }
            if (!ok) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ 剪影

    static final class Slot {
        int type;
        double cx, cy;
        double[][] poly;      // 绝对坐标（剪影自己的坐标系）
        double[][] rel;       // 相对中心
        boolean[] fits = new boolean[16];   // k + 8f 这种姿势能不能放进来
    }

    static final class Shape {
        final String name, emoji;
        final Slot[] slots = new Slot[7];
        double minX, minY, maxX, maxY;
        Shape(String name, String emoji, String code) {
            this.name = name; this.emoji = emoji;
            String[] items = code.trim().split("\\s+");
            minX = minY = 1e9; maxX = maxY = -1e9;
            for (int i = 0; i < 7; i++) {
                String it = items[i];
                int p = 0;
                while (!Character.isDigit(it.charAt(p)) && it.charAt(p) != '-') p++;
                String c = it.substring(0, p);
                String[] xy = it.substring(p).split(",");
                double ax = Double.parseDouble(xy[0]), ay = Double.parseDouble(xy[1]);
                double[][] g = glyph(c);
                Slot s = new Slot();
                s.type = "LMSQP".indexOf(c.charAt(0));
                s.poly = new double[g.length][2];
                for (int j = 0; j < g.length; j++) {
                    s.poly[j][0] = g[j][0] + ax; s.poly[j][1] = g[j][1] + ay;
                    s.cx += s.poly[j][0]; s.cy += s.poly[j][1];
                    minX = Math.min(minX, s.poly[j][0]); maxX = Math.max(maxX, s.poly[j][0]);
                    minY = Math.min(minY, s.poly[j][1]); maxY = Math.max(maxY, s.poly[j][1]);
                }
                s.cx /= g.length; s.cy /= g.length;
                s.rel = new double[g.length][2];
                for (int j = 0; j < g.length; j++) { s.rel[j][0] = s.poly[j][0] - s.cx; s.rel[j][1] = s.poly[j][1] - s.cy; }
                for (int f = 0; f < 2; f++) for (int k = 0; k < 8; k++) s.fits[k + 8 * f] = sameShape(posed(s.type, k, f), s.rel);
                slots[i] = s;
            }
        }
    }

    /** 摆法代号（包围盒左上角为锚点）→ 顶点。 */
    static double[][] glyph(String c) {
        switch (c) {
            case "Ld": return new double[][]{{0, 0}, {4, 0}, {2, 2}};
            case "Lu": return new double[][]{{0, 2}, {4, 2}, {2, 0}};
            case "Lr": return new double[][]{{0, 0}, {0, 4}, {2, 2}};
            case "Ll": return new double[][]{{2, 0}, {2, 4}, {0, 2}};
            case "Ma": return new double[][]{{0, 0}, {2, 0}, {0, 2}};
            case "Mb": return new double[][]{{0, 0}, {2, 0}, {2, 2}};
            case "Mc": return new double[][]{{2, 0}, {2, 2}, {0, 2}};
            case "Md": return new double[][]{{0, 0}, {0, 2}, {2, 2}};
            case "Sd": return new double[][]{{0, 0}, {2, 0}, {1, 1}};
            case "Su": return new double[][]{{0, 1}, {2, 1}, {1, 0}};
            case "Sr": return new double[][]{{0, 0}, {0, 2}, {1, 1}};
            case "Sl": return new double[][]{{1, 0}, {1, 2}, {0, 1}};
            case "Q": return new double[][]{{1, 0}, {2, 1}, {1, 2}, {0, 1}};
            case "Ph": return new double[][]{{0, 0}, {2, 0}, {3, 1}, {1, 1}};
            case "Pg": return new double[][]{{1, 0}, {3, 0}, {2, 1}, {0, 1}};
            case "Pv": return new double[][]{{0, 0}, {0, 2}, {1, 3}, {1, 1}};
            case "Pw": return new double[][]{{1, 0}, {1, 2}, {0, 3}, {0, 1}};
        }
        throw new IllegalArgumentException(c);
    }

    /**
     * 这块（类型、姿势、中心）能吸进哪个空槽位？返回槽位下标，没有返回 -1。
     * filled 标记已经放好的槽位，tol 是中心点的距离容差。
     */
    static int match(Shape sh, boolean[] filled, int type, int k, int f, double cx, double cy, double tol) {
        int best = -1;
        double bd = tol;
        for (int i = 0; i < 7; i++) {
            Slot s = sh.slots[i];
            if (filled[i] || s.type != type || !s.fits[(k & 7) + 8 * f]) continue;
            double d = Math.hypot(s.cx - cx, s.cy - cy);
            if (d <= bd) { bd = d; best = i; }
        }
        return best;
    }

    /** 宝宝模式和提示用：这块该去的最近空槽位（不管方向）。 */
    static int nearestSlot(Shape sh, boolean[] filled, int type, double cx, double cy) {
        int best = -1;
        double bd = 1e9;
        for (int i = 0; i < 7; i++) {
            Slot s = sh.slots[i];
            if (filled[i] || s.type != type) continue;
            double d = Math.hypot(s.cx - cx, s.cy - cy);
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    /** 槽位需要的姿势里离当前 k 最近的一个（转最少的步数），返回 k + 8f。 */
    static int targetPose(Slot s, int k, int f) {
        int best = -1, bestCost = 99;
        for (int ff = 0; ff < 2; ff++) for (int kk = 0; kk < 8; kk++) {
            if (!s.fits[kk + 8 * ff]) continue;
            int dk = ((kk - k) % 8 + 8) % 8;
            int cost = Math.min(dk, 8 - dk) + (ff != f ? 3 : 0);
            if (cost < bestCost) { bestCost = cost; best = kk + 8 * ff; }
        }
        return best;
    }

    // ------------------------------------------------------------------ 30 个剪影（从易到难）

    static final Shape[] SHAPES = {
            new Shape("小房子", "🏠", "Lu0,0 Ld0,2 Md0,2 Sl3,2 Su2,3 Pv3,-1 Q-2,2"),
            new Shape("小船", "⛵", "Mc2,0 Sr4,0 Q4,1 Ld0,2 Lu2,2 Pg5,2 Sd5,3"),
            new Shape("小鱼", "🐟", "Su2,0 Lr0,1 Mb2,1 Lr4,1 Q2,2 Sl3,3 Pw5,3"),
            new Shape("火箭", "🚀", "Q0,0 Lr0,2 Mb0,2 Sl1,4 Su0,5 Ll-2,4 Pv2,4"),
            new Shape("圣诞树", "🎄", "Q2,-2 Lu1,0 Lu1,2 Ma2,4 Sl3,4 Su2,5 Ph1,6"),
            new Shape("小猫", "🐱", "Lr0,0 Lu0,2 Q-1,-2 Sr-1,-3 Sl0,-3 Pv2,0 Mc-2,0"),
            new Shape("兔子", "🐰", "Q-1,0 Lr0,2 Lu0,4 Pv-1,-3 Sr0,-2 Sd1,3 Mc-2,4"),
            new Shape("箭头", "➡️", "Lr4,0 Lu0,1 Ma0,1 Sd2,1 Sl3,1 Q-2,1 Ph-3,0"),
            new Shape("雪人", "⛄", "Lu0,2 Ld0,4 Ma1,0 Sl2,0 Su1,1 Q1,-2 Pg-1,2"),
            new Shape("小鸟", "🐦", "Ld0,2 Lu1,0 Q4,0 Sr6,0 Ph-2,1 Mb1,4 Su4,-1"),
            new Shape("企鹅", "🐧", "Q0,0 Lr0,2 Mb0,2 Sl1,4 Su0,5 Ll-2,2 Pv2,2"),
            new Shape("蜡烛", "🕯", "Lr0,0 Mb0,0 Sl1,2 Su0,3 Q0,-2 Ld-1,4 Ph2,3"),
            new Shape("小女孩", "👧", "Q1,0 Ld0,2 Lu0,4 Sl-1,2 Sr4,2 Md0,6 Pv2,6"),
            new Shape("风筝", "🎏", "Lu0,0 Ld0,2 Q1,4 Pv2,6 Sl1,7 Sr3,7 Ma3,9"),
            new Shape("天鹅", "🕊", "Ld0,3 Lu1,1 Pw0,0 Q-1,-1 Sl-2,-1 Sr5,2 Mc-2,3"),
            new Shape("小鸭子", "🦆", "Ld0,2 Lu0,0 Q-1,0 Sl-2,0 Sr4,1 Ph1,4 Mc-1,3"),
            new Shape("飞机", "✈️", "Q2,0 Ma2,2 Sl3,2 Su2,3 Ll0,2 Lr4,2 Pv2,4"),
            new Shape("小狐狸", "🦊", "Lu0,0 Ma0,0 Sd2,0 Sl3,0 Ld0,2 Q0,-2 Pw3,-3"),
            new Shape("小教堂", "⛪", "Lu0,0 Lu0,2 Ma0,2 Sd2,2 Sl3,2 Q1,-2 Pv1,-5"),
            new Shape("鲸鱼", "🐳", "Lu0,2 Ma0,2 Sd2,2 Sl3,2 Lr4,1 Q-1,0 Pv2,-1"),
            new Shape("乌龟", "🐢", "Lu0,1 Ld0,3 Sr0,3 Sl3,3 Q4,2 Mc-2,2 Pg-1,1"),
            new Shape("蝴蝶", "🦋", "Ll0,0 Pv2,0 Lr3,0 Q0,3 Mc3,2 Sl1,-2 Sr3,-2"),
            new Shape("小狗", "🐶", "Ll0,0 Lu2,2 Ma2,2 Sd4,2 Sl5,2 Q1,-2 Pw6,0"),
            new Shape("雪山", "🏔", "Lu0,1 Lu4,1 Sd2,1 Sd4,1 Q3,1 Mc3,-1 Pg1,0"),
            new Shape("大树", "🌳", "Lu0,0 Ld0,2 Ma1,4 Sl2,4 Su1,5 Ph0,6 Q4,1"),
            new Shape("帆船", "⛵", "Ll0,0 Lr2,0 Sd0,4 Sd2,4 Q1,4 Md2,-2 Pg3,3"),
            new Shape("大三角形", "🔺", "Ll2,0 Sr4,0 Q4,1 Lu0,2 Md4,2 Su5,2 Ph5,3"),
            new Shape("宝石", "💎", "Ll1,0 Mb3,0 Lr3,0 Sr5,0 Q5,1 Su4,2 Pg3,3"),
            new Shape("爱心", "❤️", "Ll0,0 Lr2,0 Sl3,0 Md4,0 Pg3,2 Q2,3 Sd3,3"),
            new Shape("正方形", "🔶", "Ld0,0 Lr0,0 Mc2,2 Q2,1 Sl3,0 Su1,2 Pg0,3"),
    };

    /** 每关要小朋友自己拼几块（其余事先摆好）。 */
    static final int[] TO_PLACE = {2, 2, 2, 3, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7};

    static String debug(double[][] p) { return Arrays.deepToString(p); }
}
