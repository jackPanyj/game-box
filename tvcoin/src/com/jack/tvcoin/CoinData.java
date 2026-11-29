package com.jack.tvcoin;

import java.util.Random;

/** 钱币数据表和出题用的小函数（纯 Java，不依赖 Android，方便单独自测）。金额一律用“分”做单位。 */
final class CoinData {
    private CoinData() { }

    /** 面值（分）：1分 1角 5角 1元 5元 10元 20元 50元 100元。 */
    static final int[] DV = {1, 10, 50, 100, 500, 1000, 2000, 5000, 10000};
    static final String[] DNUM = {"1", "1", "5", "1", "5", "10", "20", "50", "100"};
    static final String[] DUNIT = {"分", "角", "角", "元", "元", "元", "元", "元", "元"};
    /** 前四种画成圆圆的硬币，后面的画成长方形的纸币。 */
    static final boolean[] DCOIN = {true, true, true, true, false, false, false, false, false};
    /** 自己设计的配色（不模仿真钱）。 */
    static final int[] DCOL = {0xFFD9965F, 0xFFB9C7D6, 0xFFF2C14E, 0xFFA8D5C2, 0xFFB89CE3, 0xFF6FB7F0, 0xFFF5A25D, 0xFF4FC3A1, 0xFFF27C8D};

    /** 认钱每一关能出现的面值（下标指向上面的表）。 */
    static final int[][] POOL = {{0, 1, 2, 3}, {4, 5, 6}, {5, 6, 7, 8}, {0, 1, 2, 3, 4, 5, 6, 7, 8}};
    static final int[][] BABY_POOL = {{1, 2, 3}, {4, 5}};

    /** 换一换：from 能换成几个 to。 */
    static final int[] EXF = {3, 1, 2, 3, 4, 5, 5, 6, 6, 7, 8, 8};
    static final int[] EXT = {1, 0, 1, 2, 3, 4, 3, 5, 4, 5, 7, 6};

    static final String[] GOODS = {"🍎", "🍌", "🍓", "🍬", "🍪", "🍦", "🎈", "🍉", "🍇", "🍩", "🚗", "🎀"};

    static String name(int d) { return DNUM[d] + DUNIT[d]; }

    static String fmt(int fen) {
        if (fen % 100 == 0) return (fen / 100) + "元";
        if (fen >= 100) return (fen / 100) + "元" + (fen % 100 / 10) + "角";
        if (fen % 10 == 0) return (fen / 10) + "角";
        return fen + "分";
    }

    static int exCount(int i) { return DV[EXF[i]] / DV[EXT[i]]; }

    static String unitWord(int d) { return DCOIN[d] ? "枚" : "张"; }

    /** 三个选项（从小到大），一定包含正确答案 c，其余是常见的错法。 */
    static int[] exOptions(int c, Random r) {
        int[] cand = {c + 1, c - 1, c + 2, c * 2, c - 2, c + 5, c / 2, c + 3};
        int[] out = new int[3];
        out[0] = c;
        int n = 1, guard = 0;
        while (n < 3 && guard++ < 200) {
            int v = cand[r.nextInt(cand.length)];
            if (v < 1 || v > 20) continue;
            boolean dup = false;
            for (int i = 0; i < n; i++) if (out[i] == v) dup = true;
            if (!dup) out[n++] = v;
        }
        if (n < 3) for (int v = 1; n < 3; v++) { boolean dup = false; for (int i = 0; i < n; i++) if (out[i] == v) dup = true; if (!dup) out[n++] = v; }
        java.util.Arrays.sort(out);
        return out;
    }

    /** 自测：数据表有没有错。返回 null 表示没问题。 */
    static String verify() {
        if (DV.length != 9 || DNUM.length != 9 || DUNIT.length != 9 || DCOIN.length != 9 || DCOL.length != 9) return "表长度不一致";
        for (int i = 1; i < 9; i++) if (DV[i] <= DV[i - 1]) return "面值没有从小到大";
        java.util.HashSet<String> names = new java.util.HashSet<>();
        for (int i = 0; i < 9; i++) {
            if (!names.add(name(i))) return "名字重复 " + name(i);
            int expect = DUNIT[i].equals("分") ? Integer.parseInt(DNUM[i]) : DUNIT[i].equals("角") ? Integer.parseInt(DNUM[i]) * 10 : Integer.parseInt(DNUM[i]) * 100;
            if (expect != DV[i]) return "面值和名字对不上 " + name(i);
            if (DCOIN[i] != (DV[i] <= 100)) return "硬币纸币分类不对 " + name(i);
        }
        int[][][] all = {POOL, BABY_POOL};
        for (int[][] pools : all) for (int[] p : pools) {
            java.util.HashSet<Integer> seen = new java.util.HashSet<>();
            for (int d : p) { if (d < 0 || d > 8 || !seen.add(d)) return "题库面值有重复或越界"; }
            if (p.length < 2) return "题库面值太少";
        }
        if (EXF.length != EXT.length) return "换算表长度不一致";
        java.util.HashSet<Integer> pairs = new java.util.HashSet<>();
        for (int i = 0; i < EXF.length; i++) {
            if (DV[EXF[i]] % DV[EXT[i]] != 0 || DV[EXF[i]] <= DV[EXT[i]]) return "换算不是整数倍 " + i;
            if (!pairs.add(EXF[i] * 10 + EXT[i])) return "换算重复 " + i;
            int c = exCount(i);
            if (c < 2 || c > 10) return "换算个数超范围 " + i;
            Random r = new Random(i);
            for (int t = 0; t < 300; t++) {
                int[] o = exOptions(c, r);
                boolean has = false;
                for (int k = 0; k < 3; k++) { if (o[k] == c) has = true; if (o[k] < 1) return "选项不是正数"; if (k > 0 && o[k] == o[k - 1]) return "选项重复"; }
                if (!has) return "选项里没有答案 " + i;
            }
        }
        String[] want = {"1分", "1角", "5角", "1元", "5元", "10元", "20元", "50元", "100元"};
        for (int i = 0; i < 9; i++) if (!name(i).equals(want[i])) return "名字不对 " + name(i);
        if (!fmt(700).equals("7元") || !fmt(150).equals("1元5角") || !fmt(60).equals("6角") || !fmt(3).equals("3分") || !fmt(1900).equals("19元")) return "金额文字不对";
        return null;
    }
}
