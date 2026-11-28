package com.jack.tvwho;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Random;

/**
 * 小动物住哪里：一排 n 座颜色不同的房子（颜色看得见），每座住一只小动物（cats = 2 时每家还有一样爱吃的东西）。
 * 用线索推出谁住哪儿。生成时随机一个答案，挑一组线索，用穷举求解器确认答案唯一，再把多余的线索删掉。
 * 纯 Java，不依赖 Android，可以在电脑上单独跑测试。
 */
final class Puzzle {
    /** 线索种类：X 住在某座房子 / X 不住某座房子 / X 和 Y 是邻居 / X 就在 Y 左边 / 小动物 X 爱吃 F / X 不爱吃 F */
    static final int IN = 0, NOT_IN = 1, NEXT = 2, LEFT = 3, SAME = 4, NOT_SAME = 5;
    static final int M_IN = 1, M_NOT = 2, M_NEXT = 4, M_LEFT = 8, M_SAME = 16, M_NSAME = 32;

    final int n, cats;
    final int[] color;        // color[house] = 颜色编号（0..4）
    final int[][] sol;        // sol[cat][house] = 物件编号
    final int[][] solPos;     // solPos[cat][item] = 房子
    final ArrayList<int[]> clues = new ArrayList<>();   // {type, catA, itemA, catB, itemB}；IN / NOT_IN 时 catB = -1，itemB = 房子

    private Puzzle(int n, int cats) {
        this.n = n; this.cats = cats;
        color = new int[n];
        sol = new int[cats][n];
        solPos = new int[cats][n];
    }

    // ------------------------------------------------------------ 判断

    /** 1 = 成立，0 = 不成立，-1 = 还没放全、说不准。pos[cat][item] = 房子，-1 = 没放。 */
    static int eval(int[] cl, int[][] pos) {
        int a = pos[cl[1]][cl[2]];
        if (a < 0) return -1;
        if (cl[0] == IN) return a == cl[4] ? 1 : 0;
        if (cl[0] == NOT_IN) return a != cl[4] ? 1 : 0;
        int b = pos[cl[3]][cl[4]];
        if (b < 0) return -1;
        switch (cl[0]) {
            case NEXT: return Math.abs(a - b) == 1 ? 1 : 0;
            case LEFT: return b == a + 1 ? 1 : 0;
            case SAME: return a == b ? 1 : 0;
            default: return a != b ? 1 : 0;
        }
    }

    private static final int[][][] PERMS = new int[6][][];

    static int[][] perms(int n) {
        if (PERMS[n] != null) return PERMS[n];
        ArrayList<int[]> out = new ArrayList<>();
        permute(new int[n], new boolean[n], 0, out);
        PERMS[n] = out.toArray(new int[0][]);
        return PERMS[n];
    }

    private static void permute(int[] cur, boolean[] used, int k, ArrayList<int[]> out) {
        if (k == cur.length) { out.add(cur.clone()); return; }
        for (int i = 0; i < cur.length; i++) {
            if (used[i]) continue;
            used[i] = true; cur[k] = i;
            permute(cur, used, k + 1, out);
            used[i] = false;
        }
    }

    /** 数一数满足所有线索的答案有几个（数到 limit 就停）。 */
    static int countSolutions(int n, int cats, ArrayList<int[]> clues, int limit) {
        int[][] ps = perms(n);
        int[][] pos = new int[cats][];
        ArrayList<int[]> first = new ArrayList<>(), rest = new ArrayList<>();
        for (int[] cl : clues) {
            boolean only0 = cl[1] == 0 && (cl[0] == IN || cl[0] == NOT_IN || cl[3] == 0);
            if (only0) first.add(cl); else rest.add(cl);
        }
        int count = 0;
        for (int[] p0 : ps) {
            pos[0] = p0;
            boolean ok = true;
            for (int[] cl : first) if (eval(cl, pos) != 1) { ok = false; break; }
            if (!ok) continue;
            if (cats == 1) { if (++count >= limit) return count; continue; }
            for (int[] p1 : ps) {
                pos[1] = p1;
                boolean ok2 = true;
                for (int[] cl : rest) if (eval(cl, pos) != 1) { ok2 = false; break; }
                if (ok2 && ++count >= limit) return count;
            }
        }
        return count;
    }

    // ------------------------------------------------------------ 生成

    /** 每一关的设置：房子数、类别数、允许的线索、最多几条“直接告诉你住哪”的线索、线索总数上限。 */
    static int[] config(int level, boolean baby) {
        if (baby) return new int[]{3, 1, M_IN, 3, 3};
        final int A = M_IN | M_NOT | M_NEXT, B = A | M_LEFT, F = M_IN | M_NOT | M_NEXT | M_SAME | M_NSAME, G = F | M_LEFT;
        int[][] t = {
                {3, 1, A, 1, 5}, {3, 1, B, 1, 5}, {3, 1, B, 0, 5},
                {4, 1, A, 2, 7}, {4, 1, B, 1, 7}, {4, 1, B, 1, 7},
                {3, 2, F, 2, 8}, {3, 2, G, 1, 8}, {3, 2, G, 1, 8},
                {4, 2, G, 2, 10}, {4, 2, G, 1, 10}, {4, 2, G, 1, 10},
                {5, 1, B, 2, 9}, {5, 2, G, 2, 12}, {5, 2, G, 1, 12}};
        return t[Math.max(0, Math.min(t.length - 1, level))];
    }

    static final int LEVELS = 15;

    static Puzzle generate(int level, boolean baby, Random rnd) {
        int[] cf = config(level, baby);
        Puzzle best = null;
        for (int attempt = 0; attempt < 400; attempt++) {
            Puzzle p = tryGenerate(cf[0], cf[1], cf[2], cf[3], rnd);
            if (p == null) continue;
            if (p.clues.size() <= cf[4]) return p;
            if (best == null || p.clues.size() < best.clues.size()) best = p;
        }
        return best;
    }

    private static Puzzle tryGenerate(int n, int cats, int mask, int maxDirect, Random rnd) {
        Puzzle p = new Puzzle(n, cats);
        int[] cols = {0, 1, 2, 3, 4};
        for (int i = 4; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = cols[i]; cols[i] = cols[j]; cols[j] = t; }
        System.arraycopy(cols, 0, p.color, 0, n);
        for (int c = 0; c < cats; c++) {
            int[] perm = perms(n)[rnd.nextInt(perms(n).length)];
            for (int h = 0; h < n; h++) { p.sol[c][h] = perm[h]; p.solPos[c][perm[h]] = h; }
        }
        // 所有成立的线索
        ArrayList<int[]> pool = new ArrayList<>();
        for (int c = 0; c < cats; c++) for (int i = 0; i < n; i++) {
            int h = p.solPos[c][i];
            if ((mask & M_IN) != 0) pool.add(new int[]{IN, c, i, -1, h});
            if ((mask & M_NOT) != 0) for (int o = 0; o < n; o++) if (o != h) pool.add(new int[]{NOT_IN, c, i, -1, o});
        }
        for (int c1 = 0; c1 < cats; c1++) for (int i = 0; i < n; i++) for (int c2 = 0; c2 < cats; c2++) for (int j = 0; j < n; j++) {
            if (c1 == c2 && i == j) continue;
            int a = p.solPos[c1][i], b = p.solPos[c2][j];
            if ((mask & M_NEXT) != 0 && Math.abs(a - b) == 1 && (c1 < c2 || (c1 == c2 && i < j))) pool.add(new int[]{NEXT, c1, i, c2, j});
            if ((mask & M_LEFT) != 0 && b == a + 1) pool.add(new int[]{LEFT, c1, i, c2, j});
            if (c1 == 0 && c2 == 1) {
                if ((mask & M_SAME) != 0 && a == b) pool.add(new int[]{SAME, 0, i, 1, j});
                if ((mask & M_NSAME) != 0 && a != b) pool.add(new int[]{NOT_SAME, 0, i, 1, j});
            }
        }
        // 打乱，偏向更有意思的线索（邻居、左右、爱吃）；“不住”这种弱线索往后放
        final float[] bias = {0.35f, 0.75f, 0f, 0.1f, 0.15f, 0.6f};
        final float[] key = new float[pool.size()];
        ArrayList<Integer> idx = new ArrayList<>();
        for (int i = 0; i < pool.size(); i++) { idx.add(i); key[i] = rnd.nextFloat() + bias[pool.get(i)[0]]; }
        Collections.sort(idx, new Comparator<Integer>() {
            @Override public int compare(Integer a, Integer b) { return Float.compare(key[a], key[b]); }
        });
        ArrayList<int[]> chosen = new ArrayList<>();
        int direct = 0;
        for (int k : idx) {
            int[] cl = pool.get(k);
            if (cl[0] == IN && direct >= maxDirect) continue;
            chosen.add(cl);
            if (countSolutions(n, cats, chosen, 2) == 1) break;
            if (countSolutions(n, cats, chosen, 1) == 0) return null;   // 不会发生：线索都是真的
            if (cl[0] == IN) direct++;
        }
        if (countSolutions(n, cats, chosen, 2) != 1) return null;
        // 删掉多余的线索
        Collections.shuffle(chosen, rnd);
        for (int i = chosen.size() - 1; i >= 0; i--) {
            int[] cl = chosen.remove(i);
            if (countSolutions(n, cats, chosen, 2) != 1) chosen.add(i, cl);
        }
        // 显示顺序：直接的在前，难的在后
        Collections.sort(chosen, new Comparator<int[]>() {
            final int[] order = {0, 1, 4, 5, 2, 3};
            @Override public int compare(int[] a, int[] b) { return order[a[0]] - order[b[0]]; }
        });
        p.clues.addAll(chosen);
        return p;
    }
}
