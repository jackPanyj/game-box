package com.jack.tvpop;

import java.util.Arrays;
import java.util.Random;

/**
 * 10×10 方块格子，纯逻辑，不依赖 Android，可以单独测试（见 tvpop/test）。
 * 编号 id = r * N + c，r = 0 是最上面一行。
 * 消掉一团后：先往下落，再把空出来的列往左并。collapse() 会记下每个方块是从哪里来的（fromR/fromC），给动画用。
 */
final class PopGrid {
    static final int N = 10, EMPTY = -1;

    final int[] cell = new int[N * N];
    final int[] fromR = new int[N * N], fromC = new int[N * N];
    private final int[] tmp = new int[N * N], tmpR = new int[N * N], tmpC = new int[N * N];
    private final boolean[] mark = new boolean[N * N];

    int get(int r, int c) { return r < 0 || r >= N || c < 0 || c >= N ? EMPTY : cell[r * N + c]; }

    void fill(Random rnd, int colors) {
        for (int i = 0; i < N * N; i++) { cell[i] = rnd.nextInt(colors); fromR[i] = i / N; fromC[i] = i % N; }
    }

    /** (r,c) 所在的同色一团（上下左右相连），按离起点由近到远写进 out，返回个数。 */
    int group(int r, int c, int[] out) {
        int color = get(r, c);
        if (color == EMPTY) return 0;
        Arrays.fill(mark, false);
        int head = 0, tail = 0;
        out[tail++] = r * N + c;
        mark[r * N + c] = true;
        while (head < tail) {
            int id = out[head++], rr = id / N, cc = id % N;
            for (int d = 0; d < 4; d++) {
                int nr = rr + (d == 0 ? -1 : d == 1 ? 1 : 0), nc = cc + (d == 2 ? -1 : d == 3 ? 1 : 0);
                if (get(nr, nc) == color && !mark[nr * N + nc]) { mark[nr * N + nc] = true; out[tail++] = nr * N + nc; }
            }
        }
        return tail;
    }

    void remove(int[] ids, int n) { for (int i = 0; i < n; i++) cell[ids[i]] = EMPTY; }

    /** 往下落、空列往左并；记录每个格子的方块原来在哪。返回是否有方块移动。 */
    boolean collapse() {
        boolean moved = false;
        // 先往下落
        for (int i = 0; i < N * N; i++) { tmp[i] = EMPTY; tmpR[i] = i / N; tmpC[i] = i % N; }
        for (int c = 0; c < N; c++) {
            int w = N - 1;
            for (int r = N - 1; r >= 0; r--) {
                int v = cell[r * N + c];
                if (v == EMPTY) continue;
                tmp[w * N + c] = v; tmpR[w * N + c] = r; tmpC[w * N + c] = c;
                if (w != r) moved = true;
                w--;
            }
        }
        // 再把空列往左并（一列最下面空着 = 整列空）
        for (int i = 0; i < N * N; i++) { cell[i] = EMPTY; fromR[i] = i / N; fromC[i] = i % N; }
        int wc = 0;
        for (int c = 0; c < N; c++) {
            if (tmp[(N - 1) * N + c] == EMPTY) continue;
            for (int r = 0; r < N; r++) {
                int src = r * N + c, dst = r * N + wc;
                cell[dst] = tmp[src];
                fromR[dst] = tmpR[src]; fromC[dst] = tmpC[src];
            }
            if (wc != c) moved = true;
            wc++;
        }
        return moved;
    }

    boolean hasMoves() {
        for (int r = 0; r < N; r++)
            for (int c = 0; c < N; c++) {
                int v = cell[r * N + c];
                if (v == EMPTY) continue;
                if (get(r, c + 1) == v || get(r + 1, c) == v) return true;
            }
        return false;
    }

    int count() {
        int n = 0;
        for (int v : cell) if (v != EMPTY) n++;
        return n;
    }

    static int points(int n) { return n * n * 5; }

    /** 一盘结束时剩得少有奖励：一个不剩 2000，剩 10 个以上没有。 */
    static int bonus(int left) { return Math.max(0, 2000 - left * left * 20); }

    /** 要达到的累计分数（第 lv 关，从 1 开始）。 */
    static int target(int lv, boolean baby) {
        int t = 0;
        for (int l = 1; l <= lv; l++) t += baby ? 1000 + (l - 1) * 600 : l <= 2 ? 1000 + (l - 1) * 300 : 1200 + (l - 3) * 200;
        return t;
    }

    static int colors(int lv, boolean baby) { return baby ? 3 : lv <= 2 ? 4 : 5; }
}
