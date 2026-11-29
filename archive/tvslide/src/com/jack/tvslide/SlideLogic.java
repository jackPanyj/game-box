package com.jack.tvslide;

import java.util.Random;

/**
 * 数字华容道的规则（纯 Java，方便单独测试）。
 * t[位置] = 那里的方块编号（1..n*n-1），0 是空格。还原状态：1,2,3,...,n*n-1,0。
 * 打乱只用「从还原状态出发随机走合法的步子」，所以一定能拼回去。
 */
final class SlideLogic {
    static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};   // 上 右 下 左

    final int n;
    final int[] t;
    int blank;

    SlideLogic(int n) {
        this.n = n;
        t = new int[n * n];
        reset();
    }

    void reset() {
        for (int i = 0; i < n * n - 1; i++) t[i] = i + 1;
        t[n * n - 1] = 0;
        blank = n * n - 1;
    }

    boolean solved() {
        for (int i = 0; i < n * n - 1; i++) if (t[i] != i + 1) return false;
        return true;
    }

    /** 方向 d 上能推进空格的方块位置（方块往 d 方向挪一格进空格）；没有返回 -1。 */
    int tileFor(int d) {
        int bx = blank % n, by = blank / n;
        int x = bx - DX[d], y = by - DY[d];
        if (x < 0 || y < 0 || x >= n || y >= n) return -1;
        return y * n + x;
    }

    /** 让方块往 d 方向滑进空格；返回方块原来的位置，滑不动返回 -1。 */
    int slide(int d) {
        int from = tileFor(d);
        if (from < 0) return -1;
        t[blank] = t[from];
        t[from] = 0;
        blank = from;
        return from;
    }

    /** 不在正确位置上的方块数。 */
    int misplaced() {
        int m = 0;
        for (int i = 0; i < n * n - 1; i++) if (t[i] != i + 1) m++;
        return m;
    }

    /** 从还原状态随机走 steps 步（不立刻走回头路）；打乱程度不够就继续走。 */
    void shuffle(int steps, int minMisplaced, Random rnd) {
        reset();
        int last = -1, done = 0;
        int need = Math.min(minMisplaced, n * n - 1);
        while (done < steps || misplaced() < need || solved()) {
            int d = rnd.nextInt(4);
            if (last >= 0 && d == (last + 2) % 4) continue;
            if (slide(d) < 0) continue;
            last = d;
            done++;
            if (done > steps * 20) break;   // 保险，不会发生
        }
    }

    /** 按逆序数判断能不能拼回去（测试用）。 */
    static boolean solvable(int[] t, int n) {
        int inv = 0, blankRow = 0;
        for (int i = 0; i < t.length; i++) {
            if (t[i] == 0) { blankRow = i / n; continue; }
            for (int j = i + 1; j < t.length; j++) if (t[j] != 0 && t[j] < t[i]) inv++;
        }
        if (n % 2 == 1) return inv % 2 == 0;
        return (inv + (n - 1 - blankRow)) % 2 == 0;
    }
}
