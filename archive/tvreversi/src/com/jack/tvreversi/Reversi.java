package com.jack.tvreversi;

import java.util.Random;

/**
 * 黑白棋的规则和电脑 AI，纯 Java，不依赖 Android，方便单独测试。
 * 8×8，格子编号 r * 8 + c；0 空，1 黑，2 白。黑先。
 * 下子必须夹住对方至少一颗（八个方向），夹住的全部翻过来；一方没地方下就跳过，两方都没地方下就结束。
 * AI：简单 = 随便挑（稍微偏爱翻得少的）；普通 = 位置权重表看一步；困难 = 极小极大 + α-β 剪枝，看 4 步。
 */
final class Reversi {
    static final int EMPTY = 0, BLACK = 1, WHITE = 2;
    static final int EASY = 0, NORMAL = 1, HARD = 2;
    private static final int[] DR = {-1, -1, -1, 0, 0, 1, 1, 1}, DC = {-1, 0, 1, -1, 1, -1, 0, 1};
    static final int[] WEIGHT = {
            100, -20, 10, 5, 5, 10, -20, 100,
            -20, -50, -2, -2, -2, -2, -50, -20,
            10, -2, 1, 1, 1, 1, -2, 10,
            5, -2, 1, 0, 0, 1, -2, 5,
            5, -2, 1, 0, 0, 1, -2, 5,
            10, -2, 1, 1, 1, 1, -2, 10,
            -20, -50, -2, -2, -2, -2, -50, -20,
            100, -20, 10, 5, 5, 10, -20, 100,
    };

    final int[] b = new int[64];
    int turn = BLACK;

    static int other(int p) { return 3 - p; }

    void reset() {
        java.util.Arrays.fill(b, 0);
        b[27] = WHITE; b[36] = WHITE; b[28] = BLACK; b[35] = BLACK;
        turn = BLACK;
    }

    Reversi copy() {
        Reversi r = new Reversi();
        System.arraycopy(b, 0, r.b, 0, 64);
        r.turn = turn;
        return r;
    }

    /** p 下在 i 能翻几颗（0 = 不能下）。 */
    int flips(int[] bd, int i, int p) {
        if (bd[i] != EMPTY) return 0;
        int r0 = i / 8, c0 = i % 8, total = 0, o = other(p);
        for (int d = 0; d < 8; d++) {
            int r = r0 + DR[d], c = c0 + DC[d], cnt = 0;
            while (r >= 0 && r < 8 && c >= 0 && c < 8 && bd[r * 8 + c] == o) { r += DR[d]; c += DC[d]; cnt++; }
            if (cnt > 0 && r >= 0 && r < 8 && c >= 0 && c < 8 && bd[r * 8 + c] == p) total += cnt;
        }
        return total;
    }

    boolean legal(int i, int p) { return flips(b, i, p) > 0; }

    boolean hasMove(int[] bd, int p) {
        for (int i = 0; i < 64; i++) if (flips(bd, i, p) > 0) return true;
        return false;
    }

    int countMoves(int[] bd, int p) {
        int n = 0;
        for (int i = 0; i < 64; i++) if (flips(bd, i, p) > 0) n++;
        return n;
    }

    /**
     * 下子并翻转；out 里写入被翻的格子，返回个数（0 = 不合法，什么都不改）。
     * out 可以为 null。
     */
    int play(int[] bd, int i, int p, int[] out) {
        if (bd[i] != EMPTY) return 0;
        int r0 = i / 8, c0 = i % 8, n = 0, o = other(p);
        for (int d = 0; d < 8; d++) {
            int r = r0 + DR[d], c = c0 + DC[d], cnt = 0;
            while (r >= 0 && r < 8 && c >= 0 && c < 8 && bd[r * 8 + c] == o) { r += DR[d]; c += DC[d]; cnt++; }
            if (cnt == 0 || r < 0 || r >= 8 || c < 0 || c >= 8 || bd[r * 8 + c] != p) continue;
            for (int k = 1; k <= cnt; k++) {
                int j = (r0 + DR[d] * k) * 8 + c0 + DC[d] * k;
                bd[j] = p;
                if (out != null) out[n] = j;
                n++;
            }
        }
        if (n > 0) bd[i] = p;
        return n;
    }

    /** 当前一方下子，然后换人（对方没地方下就还是自己）。返回翻转数。 */
    int move(int i, int[] out) {
        int n = play(b, i, turn, out);
        if (n == 0) return 0;
        turn = other(turn);
        return n;
    }

    /** 当前一方没地方下：跳过。 */
    void pass() { turn = other(turn); }

    boolean over() { return !hasMove(b, BLACK) && !hasMove(b, WHITE); }

    int count(int p) { int n = 0; for (int v : b) if (v == p) n++; return n; }

    // ------------------------------------------------------------ AI

    int bestMove(int p, int level, Random rnd) {
        int[] list = new int[64];
        int ln = 0;
        for (int i = 0; i < 64; i++) if (flips(b, i, p) > 0) list[ln++] = i;
        if (ln == 0) return -1;
        if (level == EASY) {
            // 随便挑：翻得少的稍微更容易被选中，偶尔会占到角
            int best = list[0];
            float bv = -1e9f;
            for (int k = 0; k < ln; k++) {
                float v = rnd.nextFloat() * 10 - flips(b, list[k], p) * 0.6f;
                if (v > bv) { bv = v; best = list[k]; }
            }
            return best;
        }
        if (level == NORMAL) {
            int best = list[0], bv = Integer.MIN_VALUE;
            for (int k = 0; k < ln; k++) {
                int i = list[k];
                int v = WEIGHT[i] * 3 + flips(b, i, p) + rnd.nextInt(3);
                if (v > bv) { bv = v; best = i; }
            }
            return best;
        }
        int depth = 4;
        int empties = 0;
        for (int v : b) if (v == EMPTY) empties++;
        if (empties <= 10) depth = 7;   // 残局看到底附近
        int best = list[0], bv = Integer.MIN_VALUE;
        int[] bd = new int[64];
        for (int k = 0; k < ln; k++) {
            System.arraycopy(b, 0, bd, 0, 64);
            play(bd, list[k], p, null);
            int v = -search(bd, other(p), depth - 1, -1000000, 1000000) + rnd.nextInt(2);
            if (v > bv) { bv = v; best = list[k]; }
        }
        return best;
    }

    /** 站在 p 的角度的评估分。 */
    int eval(int[] bd, int p) {
        int o = other(p), pos = 0, mine = 0, theirs = 0, empties = 0;
        for (int i = 0; i < 64; i++) {
            if (bd[i] == p) { pos += weightAt(bd, i); mine++; }
            else if (bd[i] == o) { pos -= weightAt(bd, i); theirs++; }
            else empties++;
        }
        if (empties == 0 || (!hasMove(bd, p) && !hasMove(bd, o))) {
            return mine > theirs ? 100000 + mine - theirs : mine < theirs ? -100000 + mine - theirs : 0;
        }
        int mob = countMoves(bd, p) - countMoves(bd, o);
        return pos * 2 + mob * 8 + (empties < 16 ? (mine - theirs) * 3 : 0);
    }

    /** 角已经被占了，旁边的格子就不危险了。 */
    private static int weightAt(int[] bd, int i) {
        int w = WEIGHT[i];
        if (w >= 0) return w;
        int r = i / 8, c = i % 8;
        int cr = r < 4 ? 0 : 7, cc = c < 4 ? 0 : 7;
        if (bd[cr * 8 + cc] != EMPTY) return 2;
        return w;
    }

    private int search(int[] bd, int p, int depth, int alpha, int beta) {
        if (depth == 0) return eval(bd, p);
        int[] nb = new int[64];
        boolean any = false;
        for (int i = 0; i < 64; i++) {
            if (bd[i] != EMPTY || flips(bd, i, p) == 0) continue;
            any = true;
            System.arraycopy(bd, 0, nb, 0, 64);
            play(nb, i, p, null);
            int v = -search(nb, other(p), depth - 1, -beta, -alpha);
            if (v > alpha) alpha = v;
            if (alpha >= beta) break;
        }
        if (!any) {
            if (!hasMove(bd, other(p))) return eval(bd, p);
            return -search(bd, other(p), depth - 1, -beta, -alpha);
        }
        return alpha;
    }

    /** 宝宝模式提示：翻得最多、位置也不错的一步。 */
    int hintMove(int p) {
        int best = -1, bv = Integer.MIN_VALUE;
        for (int i = 0; i < 64; i++) {
            int f = flips(b, i, p);
            if (f == 0) continue;
            int v = WEIGHT[i] + f * 4;
            if (v > bv) { bv = v; best = i; }
        }
        return best;
    }
}
