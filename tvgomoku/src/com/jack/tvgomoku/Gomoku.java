package com.jack.tvgomoku;

import java.util.Random;

/**
 * 五子棋的规则和电脑 AI，纯 Java，不依赖 Android，方便单独测试。
 * 15×15，格子编号 r * 15 + c；0 空，1 黑，2 白。黑先，横竖斜连成 5 个（或更多）就赢，不设禁手。
 * AI：给每个空位按“下在这里能连成什么形状”打分（进攻分 + 防守分），
 * 简单 = 防守弱还带随机；普通 = 进攻防守都看；困难 = 再往后看一步（考虑对手最好的回应）。
 */
final class Gomoku {
    static final int N = 15, EMPTY = 0, BLACK = 1, WHITE = 2;
    static final int EASY = 0, NORMAL = 1, HARD = 2, BABY = 3;
    private static final int[] DR = {0, 1, 1, 1}, DC = {1, 0, 1, -1};

    final int[] b = new int[N * N];
    final int[] hist = new int[N * N];
    int moves;

    static int other(int p) { return 3 - p; }

    void reset() { java.util.Arrays.fill(b, 0); moves = 0; }

    Gomoku copy() {
        Gomoku g = new Gomoku();
        System.arraycopy(b, 0, g.b, 0, b.length);
        System.arraycopy(hist, 0, g.hist, 0, hist.length);
        g.moves = moves;
        return g;
    }

    int turn() { return moves % 2 == 0 ? BLACK : WHITE; }

    boolean place(int i) {
        if (i < 0 || i >= N * N || b[i] != EMPTY) return false;
        b[i] = turn();
        hist[moves++] = i;
        return true;
    }

    int undo() {
        if (moves == 0) return -1;
        int i = hist[--moves];
        b[i] = EMPTY;
        return i;
    }

    int last() { return moves == 0 ? -1 : hist[moves - 1]; }

    boolean full() { return moves >= N * N; }

    private boolean on(int r, int c) { return r >= 0 && r < N && c >= 0 && c < N; }

    /** 刚下的 i 有没有连成五个：有就返回连成的那五个（从一头到另一头），没有返回 null。 */
    int[] winLine(int i) {
        int p = b[i];
        if (p == EMPTY) return null;
        int r0 = i / N, c0 = i % N;
        for (int d = 0; d < 4; d++) {
            int back = 0, fwd = 0;
            while (on(r0 - DR[d] * (back + 1), c0 - DC[d] * (back + 1)) && b[(r0 - DR[d] * (back + 1)) * N + c0 - DC[d] * (back + 1)] == p) back++;
            while (on(r0 + DR[d] * (fwd + 1), c0 + DC[d] * (fwd + 1)) && b[(r0 + DR[d] * (fwd + 1)) * N + c0 + DC[d] * (fwd + 1)] == p) fwd++;
            if (back + fwd + 1 >= 5) {
                int[] line = new int[5];
                for (int k = 0; k < 5; k++) {
                    int off = -back + k;
                    line[k] = (r0 + DR[d] * off) * N + c0 + DC[d] * off;
                }
                return line;
            }
        }
        return null;
    }

    // ------------------------------------------------------------ 打分

    static final int FIVE = 1000000, OPEN4 = 100000, FOUR = 12000, OPEN3 = 6000;

    /** 假设 p 下在空位 i 上，这一手的形状分。 */
    int shape(int i, int p) {
        int r0 = i / N, c0 = i % N;
        int fives = 0, open4 = 0, four = 0, open3 = 0, rest = 0;
        int[] line = new int[9];
        for (int d = 0; d < 4; d++) {
            for (int k = -4; k <= 4; k++) {
                int r = r0 + DR[d] * k, c = c0 + DC[d] * k;
                line[k + 4] = k == 0 ? p : on(r, c) ? b[r * N + c] : -1;
            }
            // 所有包含中心的 5 格窗口：里面没有对手的子 / 墙，数自己有几个
            int w4 = 0, w3 = 0, sum = 0;
            boolean five = false;
            for (int s = 0; s <= 4; s++) {
                int cnt = 0;
                boolean ok = true;
                for (int k = s; k < s + 5; k++) {
                    int v = line[k];
                    if (v == p) cnt++;
                    else if (v != EMPTY) { ok = false; break; }
                }
                if (!ok) continue;
                if (cnt == 5) five = true;
                else if (cnt == 4) w4++;
                else if (cnt == 3) w3++;
                sum += cnt == 2 ? 12 : cnt == 1 ? 2 : 0;
            }
            if (five) fives++;
            else if (w4 >= 2 && openFour(line, p)) open4++;
            else if (w4 >= 1) four++;
            else if (w3 >= 2 && openThree(line, p)) open3++;
            else rest += w3 * 120 + sum;
        }
        if (fives > 0) return FIVE;
        if (open4 > 0 || four >= 2) return OPEN4;
        if (four > 0 && open3 > 0) return OPEN4 - 10000;
        if (open3 >= 2) return 50000;
        return four * FOUR + open3 * OPEN3 + rest;
    }

    /** _XXXX_：中心所在的连续四个两头都空。 */
    private static boolean openFour(int[] line, int p) {
        int l = 4, r = 4;
        while (l - 1 >= 0 && line[l - 1] == p) l--;
        while (r + 1 <= 8 && line[r + 1] == p) r++;
        return r - l + 1 == 4 && l - 1 >= 0 && r + 1 <= 8 && line[l - 1] == EMPTY && line[r + 1] == EMPTY;
    }

    /** 活三：再补一个子能变成两头空的四（_XXX_ 两边至少还有一格空，或者 _XX_X_ 这种跳三）。 */
    private static boolean openThree(int[] line, int p) {
        for (int k = 0; k <= 8; k++) {
            if (line[k] != EMPTY || k == 4) continue;
            line[k] = p;
            boolean ok = false;
            int l = Math.min(k, 4), r = Math.max(k, 4);
            // 看包含 k 和中心的那段连续子
            int a = k, z = k;
            while (a - 1 >= 0 && line[a - 1] == p) a--;
            while (z + 1 <= 8 && line[z + 1] == p) z++;
            if (a <= l && z >= r && z - a + 1 == 4 && a - 1 >= 0 && z + 1 <= 8 && line[a - 1] == EMPTY && line[z + 1] == EMPTY) ok = true;
            line[k] = EMPTY;
            if (ok) return true;
        }
        return false;
    }

    private boolean nearStone(int i, int dist) {
        int r0 = i / N, c0 = i % N;
        for (int r = Math.max(0, r0 - dist); r <= Math.min(N - 1, r0 + dist); r++)
            for (int c = Math.max(0, c0 - dist); c <= Math.min(N - 1, c0 + dist); c++)
                if (b[r * N + c] != EMPTY) return true;
        return false;
    }

    /** 一个空位对 p 来说的总价值：自己的进攻 + 堵对手。 */
    int value(int i, int p, float defense) {
        int atk = shape(i, p), def = shape(i, other(p));
        // 自己能连五最优先；对手能连五必须堵
        if (atk >= FIVE) return 2 * FIVE;
        if (def >= FIVE) return FIVE + 1;
        return atk + (int) (def * defense);
    }

    /** 电脑（或者提示）给 p 选一步。 */
    int bestMove(int p, int level, Random rnd) {
        if (moves == 0) return 7 * N + 7;
        boolean baby = level == BABY;   // 宝宝模式：比简单还松，常常不堵、也常常错过自己的五连
        if (baby) level = EASY;
        int[] cand = new int[N * N];
        int[] val = new int[N * N];
        int cn = 0;
        float defense = level == EASY ? 0.45f : 0.9f;
        boolean lazy = level == EASY && rnd.nextFloat() < (baby ? 0.75f : 0.35f);   // 简单：有时候只顾自己，不看对手的活三
        for (int i = 0; i < N * N; i++) {
            if (b[i] != EMPTY || !nearStone(i, 2)) continue;
            int v = value(i, p, defense);
            if (lazy && v < FIVE) v = shape(i, p) + Math.min(shape(i, other(p)), FOUR) / 4;
            if (level == EASY && v < FIVE) v = (int) (v * (0.7f + rnd.nextFloat() * 0.6f));
            // 稍微偏向棋盘中间
            int r = i / N, c = i % N;
            v += 14 - Math.abs(r - 7) - Math.abs(c - 7) + (level != EASY ? rnd.nextInt(4) : 0);
            cand[cn] = i; val[cn] = v; cn++;
        }
        if (cn == 0) {
            for (int i = 0; i < N * N; i++) if (b[i] == EMPTY) return i;
            return -1;
        }
        sort(cand, val, cn);
        if (level == EASY) {
            if (val[0] >= FIVE && !(baby && rnd.nextFloat() < 0.45f)) return cand[0];
            int k = Math.min(cn, 3);
            return cand[rnd.nextInt(k)];
        }
        if (val[0] >= OPEN4 - 10000) return cand[0];
        if (level == NORMAL) {   // 普通：没有紧急情况时，偶尔走第二好的
            if (cn > 1 && val[0] < OPEN3 && val[1] * 10 >= val[0] * 8 && rnd.nextFloat() < 0.4f) return cand[1];
            return cand[0];
        }
        // 困难 1：自己有连续冲四的必胜路线（VCF）就走
        int win = vcf(p, 0);
        if (win >= 0) return win;
        // 困难 2：前几名各试一下：对手接下来有没有必杀（连续冲四 / 双活三），再看自己的后续
        int best = cand[0];
        long bestScore = Long.MIN_VALUE;
        int k = Math.min(cn, 8);
        for (int j = 0; j < k; j++) {
            int i = cand[j];
            b[i] = p; hist[moves++] = i;
            int reply = 0;
            for (int q = 0; q < N * N; q++) {
                if (b[q] != EMPTY || !nearStone(q, 2)) continue;
                int sv = shape(q, other(p));
                if (sv > reply) reply = sv;
            }
            if (reply < OPEN4 - 10000 && vcf(other(p), 0) >= 0) reply = OPEN4;
            moves--; b[i] = EMPTY;
            // 对手的回应能形成必杀就排除；其余按原来的分数排
            long score = reply >= 50000 ? (long) val[j] - 4L * FIVE + (OPEN4 * 2L - reply) : (long) val[j];
            if (score > bestScore) { bestScore = score; best = i; }
        }
        return best;
    }

    /**
     * 连续冲四找必胜（VCF）：p 每一步都下成“四”，逼对手只能堵唯一的那一格，最后连成五或者形成两个“四”。
     * 找到返回第一步，找不到返回 -1。对手眼下已经有“四”（能连五）时不算。
     */
    private int budget;

    private int vcf(int p, int depth) {
        if (depth == 0) budget = 4000;   // 限制计算量，老电视上也不会想太久
        if (depth > 8 || --budget < 0) return -1;
        int o = other(p);
        for (int i = 0; i < N * N; i++) if (b[i] == EMPTY && nearStone(i, 1) && shape(i, o) >= FIVE) return -1;
        for (int i = 0; i < N * N; i++) {
            if (b[i] != EMPTY || !nearStone(i, 1)) continue;
            int sv = shape(i, p);
            if (sv >= FIVE) return i;
            if (sv < FOUR) continue;
            b[i] = p;
            // 现在 p 能连五的格子：两个以上就赢了，一个就是对手必须堵的地方
            int gap = -1, gaps = 0;
            int r0 = i / N, c0 = i % N;
            for (int d = 0; d < 4 && gaps < 2; d++)
                for (int kk = -4; kk <= 4 && gaps < 2; kk++) {
                    int r = r0 + DR[d] * kk, c = c0 + DC[d] * kk;
                    if (kk == 0 || !on(r, c)) continue;
                    int q = r * N + c;
                    if (b[q] == EMPTY && q != gap && shape(q, p) >= FIVE) { gap = gaps == 0 ? q : gap; gaps++; }
                }
            boolean ok = false;
            if (gaps >= 2) ok = true;
            else if (gaps == 1) {
                b[gap] = o;
                ok = vcf(p, depth + 1) >= 0;
                b[gap] = EMPTY;
            }
            b[i] = EMPTY;
            if (ok) return i;
        }
        return -1;
    }

    private static void sort(int[] cand, int[] val, int cn) {
        for (int i = 1; i < cn; i++) {
            int c = cand[i], v = val[i], j = i - 1;
            while (j >= 0 && val[j] < v) { cand[j + 1] = cand[j]; val[j + 1] = val[j]; j--; }
            cand[j + 1] = c; val[j + 1] = v;
        }
    }
}
