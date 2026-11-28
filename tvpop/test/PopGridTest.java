package com.jack.tvpop;

import java.util.Random;

/**
 * 纯逻辑测试（不打包进 apk）：
 *   javac -d /tmp/pt tvpop/src/com/jack/tvpop/PopGrid.java tvpop/test/PopGridTest.java && java -cp /tmp/pt com.jack.tvpop.PopGridTest
 * 最后用“随便点”和“挑最大的一团”两种玩法各模拟 2000 盘，看每盘大概能拿多少分，用来定目标分。
 */
public class PopGridTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static void load(PopGrid g, String... rows) {   // 从上往下，'.' 空，数字是颜色；不足 10 行的放在最下面
        for (int i = 0; i < PopGrid.N * PopGrid.N; i++) g.cell[i] = PopGrid.EMPTY;
        int off = PopGrid.N - rows.length;
        for (int r = 0; r < rows.length; r++)
            for (int c = 0; c < rows[r].length(); c++) {
                char ch = rows[r].charAt(c);
                g.cell[(r + off) * PopGrid.N + c] = ch == '.' ? PopGrid.EMPTY : ch - '0';
            }
    }

    static String row(PopGrid g, int r) {
        StringBuilder sb = new StringBuilder();
        for (int c = 0; c < PopGrid.N; c++) { int v = g.get(r, c); sb.append(v < 0 ? '.' : (char) ('0' + v)); }
        return sb.toString();
    }

    public static void main(String[] a) {
        PopGrid g = new PopGrid();
        int[] out = new int[100];

        load(g, "0012", "0112", "2210");
        check(g.group(7, 0, out) == 3, "左上 0 一团 3 个");
        check(g.group(9, 0, out) == 2, "左下 2 一团 2 个");
        check(g.group(9, 3, out) == 1, "单独一个 0");
        check(g.group(8, 3, out) == 2, "竖着的两个 2");
        check(g.hasMoves(), "有能消的");

        // 消掉 1，上面的落下来
        load(g, "0012", "0112", "2210");
        int n = g.group(8, 1, out);
        g.remove(out, n);
        g.collapse();
        check(row(g, 7).equals("0.2.......") && row(g, 8).equals("002.......") && row(g, 9).equals("220......."),
                "落下：" + row(g, 7) + " / " + row(g, 8) + " / " + row(g, 9));
        check(g.fromR[7 * 10 + 0] == 7 && g.fromC[9 * 10 + 2] == 3 && g.fromR[8 * 10 + 1] == 7, "来源记录：没动的还在原处，右边那列从第 3 列并过来");

        // 消掉整列后往左并
        load(g, "1020", "1020");
        n = g.group(9, 0, out);
        g.remove(out, n);
        g.collapse();
        check(row(g, 9).equals("020.......") && g.fromC[9 * 10 + 0] == 1 && g.fromC[9 * 10 + 1] == 2, "空列往左并：" + row(g, 9));
        n = g.group(9, 1, out);
        check(n == 2, "并过来的 2 还是连着的");

        load(g, "0101", "1010");
        check(!g.hasMoves(), "棋盘格没有能消的");
        check(PopGrid.points(2) == 20 && PopGrid.points(10) == 500, "分数 n²×5");
        check(PopGrid.bonus(0) == 2000 && PopGrid.bonus(10) == 0 && PopGrid.bonus(5) == 1500, "剩得少的奖励");

        // 模拟：每盘能拿多少分（含奖励）
        Random rnd = new Random(7);
        for (int colors = 3; colors <= 5; colors++) {
            long sumRand = 0, sumGreedy = 0;
            int games = 2000;
            for (int k = 0; k < games; k++) {
                long seed = rnd.nextLong();
                sumRand += play(seed, colors, false);
                sumGreedy += play(seed, colors, true);
            }
            System.out.println("     " + colors + " 色：随便点平均 " + sumRand / games + " 分，挑大的平均 " + sumGreedy / games + " 分");
        }
        System.out.print("     目标（普通）：");
        for (int l = 1; l <= 8; l++) System.out.print(PopGrid.target(l, false) + " ");
        System.out.print("\n     目标（宝宝）：");
        for (int l = 1; l <= 8; l++) System.out.print(PopGrid.target(l, true) + " ");
        System.out.println();
        System.out.println(fails == 0 ? "全部通过" : fails + " 项失败");
        if (fails > 0) System.exit(1);
    }

    static int play(long seed, int colors, boolean greedy) {
        Random r = new Random(seed);
        PopGrid g = new PopGrid();
        g.fill(r, colors);
        int[] out = new int[100];
        int score = 0;
        while (g.hasMoves()) {
            int bestId = -1, bestN = 0;
            if (greedy) {
                for (int i = 0; i < 100; i++) {
                    int n = g.group(i / 10, i % 10, out);
                    if (n >= 2 && n > bestN) { bestN = n; bestId = i; }
                }
            } else {
                int tries = 0;
                while (bestId < 0 && tries++ < 1000) {
                    int i = r.nextInt(100), n = g.group(i / 10, i % 10, out);
                    if (n >= 2) { bestId = i; bestN = n; }
                }
                if (bestId < 0) break;
            }
            int n = g.group(bestId / 10, bestId % 10, out);
            g.remove(out, n);
            g.collapse();
            score += PopGrid.points(n);
        }
        return score + PopGrid.bonus(g.count());
    }
}
