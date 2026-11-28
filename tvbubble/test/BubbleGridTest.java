package com.jack.tvbubble;

/**
 * 纯逻辑测试（不打包进 apk）：
 *   javac -d /tmp/bt tvbubble/src/com/jack/tvbubble/BubbleGrid.java tvbubble/test/BubbleGridTest.java && java -cp /tmp/bt com.jack.tvbubble.BubbleGridTest
 */
public class BubbleGridTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        BubbleGrid g = new BubbleGrid(12, 15);
        int[] out = new int[12 * 15], nb = new int[6];

        // 邻居：偶数行中间 6 个，奇数行中间 6 个，角上少
        check(g.neighbors(2, 5, nb) == 6, "偶数行中间有 6 个邻居");
        check(g.neighbors(1, 5, nb) == 6, "奇数行中间有 6 个邻居");
        check(g.neighbors(0, 0, nb) == 2, "左上角 2 个邻居");
        check(g.neighbors(1, 10, nb) == 5, "奇数行最右 5 个邻居");
        // 邻居关系要对称
        boolean sym = true;
        for (int r = 0; r < 15; r++) for (int c = 0; c < g.width(r); c++) {
            int n = g.neighbors(r, c, nb);
            for (int i = 0; i < n; i++) {
                int[] back = new int[6];
                int m = g.neighbors(nb[i] / 12, nb[i] % 12, back);
                boolean f = false;
                for (int j = 0; j < m; j++) if (back[j] == r * 12 + c) f = true;
                if (!f) sym = false;
            }
        }
        check(sym, "邻居关系对称");
        // 邻居中心距离都是 1 个直径
        boolean dist = true;
        for (int r = 0; r < 15; r++) for (int c = 0; c < g.width(r); c++) {
            int n = g.neighbors(r, c, nb);
            for (int i = 0; i < n; i++) {
                int rr = nb[i] / 12, cc = nb[i] % 12;
                double dx = g.colX(rr, cc) - g.colX(r, c), dy = (rr - r) * Math.sqrt(3) / 2;
                if (Math.abs(Math.hypot(dx, dy) - 1) > 1e-6) dist = false;
            }
        }
        check(dist, "邻居中心间距都是 1 个直径");

        // 同色连通
        g.clear();
        g.set(0, 0, 1); g.set(0, 1, 1); g.set(1, 0, 1); g.set(1, 1, 2); g.set(2, 2, 1);
        check(g.flood(0, 0, out) == 3, "同色一团 3 个（(2,2) 隔着别的颜色不算）");
        check(out[0] == 0, "BFS 第一个是起点");

        // 悬空：切断 (1,0) 后 (2,0)(2,1) 掉下去
        g.clear();
        g.set(0, 0, 0); g.set(1, 0, 1); g.set(2, 0, 2); g.set(2, 1, 2); g.set(0, 5, 3);
        check(g.floating(out) == 0, "全都挂着");
        g.set(1, 0, BubbleGrid.EMPTY);
        int n = g.floating(out);
        check(n == 2 && out[0] == 24 && out[1] == 25, "断开后下面 2 个悬空");
        check(g.count() == 4 && g.colorMask() == (1 | 4 | 8), "计数和颜色掩码");
        check(g.lowestRow() == 2, "最低一行");

        // 每关：都能摆出来、都挂着、颜色在范围内、至少 20 个泡泡
        for (int baby = 0; baby < 2; baby++) {
            for (int lv = 0; lv < BubbleGrid.LEVELS; lv++) {
                g.fillLevel(lv, baby == 1);
                int nc = BubbleGrid.colors(lv, baby == 1);
                boolean okColor = (g.colorMask() & ~((1 << nc) - 1)) == 0;
                check(g.floating(out) == 0 && okColor && g.count() >= 20,
                        (baby == 1 ? "宝宝 " : "普通 ") + "第 " + (lv + 1) + " 关：" + g.count() + " 个，" + Integer.bitCount(g.colorMask()) + " 色");
                if (baby == 0) print(g);
            }
        }
        System.out.println(fails == 0 ? "全部通过" : fails + " 项失败");
        if (fails > 0) System.exit(1);
    }

    static void print(BubbleGrid g) {
        String sym = "RYBGPO";
        for (int r = 0; r <= g.lowestRow(); r++) {
            StringBuilder sb = new StringBuilder((r & 1) == 1 ? " " : "");
            for (int c = 0; c < g.width(r); c++) {
                int v = g.get(r, c);
                sb.append(v < 0 ? '.' : sym.charAt(v)).append(' ');
            }
            System.out.println("     " + sb);
        }
    }
}
