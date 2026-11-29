package com.jack.tvbowling;

/**
 * 一个人的保龄球记分（10 格，标准的全中 / 补中算法）。纯 Java，方便单独测试。
 * 1～9 格：第一球全中就结束这一格；否则打两球。
 * 第 10 格：全中或补中可以多打，最多 3 球。
 * 全中 = 10 + 后面两球，补中 = 10 + 后面一球。
 */
final class Score {
    final int[] rolls = new int[21];
    int n;              // 已经打了几球
    int frame;          // 当前第几格（0 起，打完是 10）
    int ball;           // 这一格的第几球（0 起）
    int standing = 10;  // 下一球前还站着几个瓶
    boolean over;

    void reset() { n = 0; frame = 0; ball = 0; standing = 10; over = false; }

    /** 记一球，返回这一球是不是让这一格结束了。 */
    boolean add(int pins) {
        if (over) return true;
        pins = Math.max(0, Math.min(standing, pins));
        rolls[n++] = pins;
        if (frame < 9) {
            if (ball == 0 && pins == 10) { frame++; ball = 0; standing = 10; return true; }
            if (ball == 0) { ball = 1; standing = 10 - pins; return false; }
            frame++; ball = 0; standing = 10; return true;
        }
        // 第 10 格
        if (ball == 0) {
            ball = 1; standing = pins == 10 ? 10 : 10 - pins;
            return false;
        }
        if (ball == 1) {
            int first = rolls[n - 2];
            if (first == 10 || first + pins == 10) {
                ball = 2;
                standing = (first == 10 && pins != 10) ? 10 - pins : 10;
                return false;
            }
            over = true; frame = 10; return true;
        }
        over = true; frame = 10; return true;
    }

    /** 下一球之前要不要摆满 10 个瓶。 */
    boolean freshRack() { return standing == 10; }

    /** 每一格开始那一球在 rolls 里的位置。 */
    int frameStart(int f) {
        int i = 0;
        for (int k = 0; k < f && i < n; k++) i += rolls[i] == 10 ? 1 : 2;
        return i;
    }

    /** 每格的累计分；还算不出来（等后面的球）的格子是 -1。 */
    int[] totals() {
        int[] t = new int[10];
        int sum = 0, i = 0;
        for (int f = 0; f < 10; f++) {
            if (i >= n) { t[f] = -1; continue; }
            int v;
            if (rolls[i] == 10) {
                if (i + 2 >= n) { fill(t, f); return t; }
                v = 10 + rolls[i + 1] + rolls[i + 2];
                i += 1;
            } else {
                if (i + 1 >= n) { fill(t, f); return t; }
                if (rolls[i] + rolls[i + 1] == 10) {
                    if (i + 2 >= n) { fill(t, f); return t; }
                    v = 10 + rolls[i + 2];
                } else v = rolls[i] + rolls[i + 1];
                i += 2;
            }
            sum += v;
            t[f] = sum;
        }
        return t;
    }

    private static void fill(int[] t, int from) { for (int f = from; f < 10; f++) t[f] = -1; }

    /** 目前能确定的总分。 */
    int total() {
        int[] t = totals();
        int best = 0;
        for (int v : t) if (v >= 0) best = v;
        return best;
    }

    /** 记分格里显示的符号：X 全中，/ 补中，- 零分，空格表示还没打。r 是这一格的第几球。 */
    String mark(int f, int r) {
        int s = frameStart(f);
        if (f < 9) {
            if (s >= n) return "";
            if (rolls[s] == 10) return r == 0 ? "X" : "";
            if (r == 0) return sym(rolls[s]);
            if (s + 1 >= n) return "";
            return rolls[s] + rolls[s + 1] == 10 ? "/" : sym(rolls[s + 1]);
        }
        int i = s + r;
        if (i >= n) return "";
        int v = rolls[i];
        if (r == 0) return v == 10 ? "X" : sym(v);
        int prev = rolls[i - 1];
        boolean freshBefore = r == 1 ? prev == 10 : (prev == 10 || rolls[i - 2] + prev == 10) && !(rolls[i - 2] == 10 && prev != 10);
        if (r == 2 && rolls[i - 2] == 10 && prev != 10) freshBefore = false;
        if (freshBefore) return v == 10 ? "X" : sym(v);
        return prev + v == 10 ? "/" : sym(v);
    }

    private static String sym(int v) { return v == 0 ? "-" : String.valueOf(v); }
}
