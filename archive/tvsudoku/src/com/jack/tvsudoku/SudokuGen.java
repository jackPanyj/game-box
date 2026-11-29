package com.jack.tvsudoku;

import java.util.Random;

/**
 * 数独出题和解题（纯 Java，不依赖 Android，方便单独测试）。
 * 支持 4×4（2×2 宫）、6×6（2 行 × 3 列的宫）、9×9（3×3 宫）。格子按行优先编号，0 表示空。
 * 出题：先随机填满一个合法终盘，再按随机顺序挖空，每挖一格都用解题器确认仍然只有唯一解。
 */
final class SudokuGen {
    final int n, br, bc;   // 边长、宫的行数、宫的列数
    private final int full;

    SudokuGen(int n) {
        this.n = n;
        if (n == 4) { br = 2; bc = 2; }
        else if (n == 6) { br = 2; bc = 3; }
        else { br = 3; bc = 3; }
        full = (1 << n) - 1;
    }

    int box(int r, int c) { return (r / br) * (n / bc) + c / bc; }

    /** 两个格子是不是同行、同列或同宫（不含自己）。 */
    boolean peers(int a, int b) {
        if (a == b) return false;
        int ra = a / n, ca = a % n, rb = b / n, cb = b % n;
        return ra == rb || ca == cb || box(ra, ca) == box(rb, cb);
    }

    /** 统计解的个数，数到 limit 就停；out 不为空时写入找到的第一个解。盘面本身有冲突返回 0。 */
    int count(int[] grid, int limit, int[] out) {
        int[] g = grid.clone();
        int[] rm = new int[n], cm = new int[n], bm = new int[n];
        for (int i = 0; i < n * n; i++) {
            int v = g[i];
            if (v == 0) continue;
            int r = i / n, c = i % n, b = box(r, c), bit = 1 << (v - 1);
            if ((rm[r] & bit) != 0 || (cm[c] & bit) != 0 || (bm[b] & bit) != 0) return 0;
            rm[r] |= bit; cm[c] |= bit; bm[b] |= bit;
        }
        found = 0;
        this.out = out;
        search(g, rm, cm, bm, limit, null);
        this.out = null;
        return found;
    }

    private int found;
    private int[] out;

    private boolean search(int[] g, int[] rm, int[] cm, int[] bm, int limit, Random rnd) {
        // 选候选最少的空格（MRV），这样 9×9 也很快
        int best = -1, bestCnt = 99, bestMask = 0;
        for (int i = 0; i < n * n; i++) {
            if (g[i] != 0) continue;
            int r = i / n, c = i % n;
            int m = full & ~(rm[r] | cm[c] | bm[box(r, c)]);
            int cnt = Integer.bitCount(m);
            if (cnt < bestCnt) { best = i; bestCnt = cnt; bestMask = m; if (cnt <= 1) break; }
        }
        if (best < 0) {   // 填满了：找到一个解
            if (found == 0 && out != null) System.arraycopy(g, 0, out, 0, g.length);
            found++;
            return found >= limit;
        }
        if (bestCnt == 0) return false;
        int r = best / n, c = best % n, b = box(r, c);
        int[] cand = new int[bestCnt];
        int k = 0;
        for (int v = 1; v <= n; v++) if ((bestMask & (1 << (v - 1))) != 0) cand[k++] = v;
        if (rnd != null) for (int i = k - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = cand[i]; cand[i] = cand[j]; cand[j] = t; }
        for (int i = 0; i < k; i++) {
            int v = cand[i], bit = 1 << (v - 1);
            g[best] = v; rm[r] |= bit; cm[c] |= bit; bm[b] |= bit;
            boolean stop = search(g, rm, cm, bm, limit, rnd);
            g[best] = 0; rm[r] &= ~bit; cm[c] &= ~bit; bm[b] &= ~bit;
            if (stop) return true;
        }
        return false;
    }

    /** 随机终盘。 */
    int[] solved(Random rnd) {
        int[] g = new int[n * n];
        int[] res = new int[n * n];
        found = 0;
        out = res;
        search(g, new int[n], new int[n], new int[n], 1, rnd);
        out = null;
        return res;
    }

    /**
     * 出一道题：返回 {题面, 答案}。givens 是希望留下的提示数，挖不动（再挖就不唯一）时会多留一些。
     */
    int[][] generate(int givens, Random rnd) {
        int[] sol = solved(rnd);
        int[] puz = sol.clone();
        int cells = n * n;
        int[] order = new int[cells];
        for (int i = 0; i < cells; i++) order[i] = i;
        for (int i = cells - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = order[i]; order[i] = order[j]; order[j] = t; }
        int filled = cells;
        for (int idx : order) {
            if (filled <= givens) break;
            int v = puz[idx];
            puz[idx] = 0;
            if (count(puz, 2, null) != 1) puz[idx] = v;
            else filled--;
        }
        return new int[][]{puz, sol};
    }

    /** 盘面是否填满且没有冲突。 */
    boolean complete(int[] g) {
        for (int v : g) if (v == 0) return false;
        return count(g, 1, null) == 1;
    }
}
