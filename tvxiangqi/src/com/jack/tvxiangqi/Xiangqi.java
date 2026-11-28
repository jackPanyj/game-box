package com.jack.tvxiangqi;

import java.util.Random;

/**
 * 中国象棋的规则和电脑 AI，纯 Java，不依赖 Android，方便单独测试。
 * 棋盘 9 列 × 10 行，格子编号 r * 9 + c，第 0 行在上（黑方），第 9 行在下（红方）。
 * 棋子用带符号的整数：正数红、负数黑；1 帅/将 2 仕/士 3 相/象 4 马 5 车 6 炮 7 兵/卒。
 * 规则：九宫、河界、蹩马腿、塞象眼、炮隔一子吃、兵过河能横走、将帅不能照面，
 * 不能走完以后让自己的将被将军。轮到的一方无棋可走就输（将死或困毙）。120 步没有吃子判和。
 * AI：负极大值 alpha-beta + 迭代加深 + 时间限制 + 吃子静态搜索，走法按“先吃大子”排序。
 */
final class Xiangqi {
    static final int COLS = 9, ROWS = 10, SIZE = 90;
    static final int RED = 1, BLACK = -1;
    static final int K = 1, A = 2, B = 3, N = 4, R = 5, C = 6, P = 7;
    static final int BABY = 0, EASY = 1, NORMAL = 2, HARD = 3;
    static final int MATE = 100000;
    static final int DRAW_PLIES = 120;

    private static final int[] VALUE = {0, 0, 200, 200, 420, 900, 450, 100};

    final int[] b = new int[SIZE];
    int side = RED;
    // 历史：每一步 from | to << 8 | (captured + 8) << 16，以及走之前的“无吃子步数”
    final int[] hist = new int[1024];
    final int[] histQuiet = new int[1024];
    int moves;
    int quiet;   // 连续没有吃子的步数

    Xiangqi() { reset(); }

    void reset() {
        java.util.Arrays.fill(b, 0);
        int[] back = {R, N, B, A, K, A, B, N, R};
        for (int c = 0; c < 9; c++) { b[c] = -back[c]; b[81 + c] = back[c]; }
        b[2 * 9 + 1] = -C; b[2 * 9 + 7] = -C;
        b[7 * 9 + 1] = C; b[7 * 9 + 7] = C;
        for (int c = 0; c < 9; c += 2) { b[3 * 9 + c] = -P; b[6 * 9 + c] = P; }
        side = RED; moves = 0; quiet = 0;
    }

    Xiangqi copy() {
        Xiangqi x = new Xiangqi();
        System.arraycopy(b, 0, x.b, 0, SIZE);
        System.arraycopy(hist, 0, x.hist, 0, moves);
        System.arraycopy(histQuiet, 0, x.histQuiet, 0, moves);
        x.side = side; x.moves = moves; x.quiet = quiet;
        return x;
    }

    static int from(int m) { return m & 0xFF; }
    static int to(int m) { return (m >> 8) & 0xFF; }
    static int mv(int f, int t) { return f | (t << 8); }
    static int sideOf(int piece) { return piece > 0 ? RED : piece < 0 ? BLACK : 0; }
    static int type(int piece) { return Math.abs(piece); }

    private static boolean inPalace(int r, int c, int s) {
        return c >= 3 && c <= 5 && (s == RED ? r >= 7 && r <= 9 : r >= 0 && r <= 2);
    }

    private static boolean ownHalf(int r, int s) { return s == RED ? r >= 5 : r <= 4; }

    // ------------------------------------------------------------------ 走一步 / 退一步

    /** 走一步（不检查合法性），返回被吃的子。 */
    int make(int m) {
        int f = from(m), t = to(m), cap = b[t];
        hist[moves] = m | ((cap + 8) << 16);
        histQuiet[moves] = quiet;
        moves++;
        quiet = cap != 0 ? 0 : quiet + 1;
        b[t] = b[f]; b[f] = 0;
        side = -side;
        return cap;
    }

    void unmake() {
        moves--;
        int h = hist[moves], f = h & 0xFF, t = (h >> 8) & 0xFF, cap = ((h >> 16) & 0xFF) - 8;
        b[f] = b[t]; b[t] = cap;
        quiet = histQuiet[moves];
        side = -side;
    }

    int lastMove() { return moves == 0 ? -1 : hist[moves - 1] & 0xFFFF; }
    int lastCaptured() { return moves == 0 ? 0 : ((hist[moves - 1] >> 16) & 0xFF) - 8; }

    // ------------------------------------------------------------------ 走法生成

    private static final int[] OD = {-9, 9, -1, 1};
    private static final int[] ODR = {-1, 1, 0, 0}, ODC = {0, 0, -1, 1};
    private static final int[] HDR = {-2, -2, 2, 2, -1, 1, -1, 1}, HDC = {-1, 1, -1, 1, -2, -2, 2, 2};

    private int add(int[] out, int n, int f, int t, boolean capsOnly) {
        if (capsOnly && b[t] == 0) return n;
        out[n] = mv(f, t);
        return n + 1;
    }

    /** 生成 side 的伪合法走法（不考虑自己被将军），返回个数。 */
    int pseudo(int s, int[] out, boolean capsOnly) {
        int n = 0;
        for (int f = 0; f < SIZE; f++) {
            int p = b[f];
            if (p == 0 || sideOf(p) != s) continue;
            n = genFrom(f, out, n, capsOnly);
        }
        return n;
    }

    private int genFrom(int f, int[] out, int n, boolean capsOnly) {
        int p = b[f], s = sideOf(p), r = f / 9, c = f % 9;
        switch (type(p)) {
            case K:
                for (int d = 0; d < 4; d++) {
                    int rr = r + ODR[d], cc = c + ODC[d];
                    if (!inPalace(rr, cc, s)) continue;
                    int t = rr * 9 + cc;
                    if (sideOf(b[t]) != s) n = add(out, n, f, t, capsOnly);
                }
                break;
            case A:
                for (int dr = -1; dr <= 1; dr += 2) for (int dc = -1; dc <= 1; dc += 2) {
                    int rr = r + dr, cc = c + dc;
                    if (!inPalace(rr, cc, s)) continue;
                    int t = rr * 9 + cc;
                    if (sideOf(b[t]) != s) n = add(out, n, f, t, capsOnly);
                }
                break;
            case B:
                for (int dr = -2; dr <= 2; dr += 4) for (int dc = -2; dc <= 2; dc += 4) {
                    int rr = r + dr, cc = c + dc;
                    if (rr < 0 || rr >= ROWS || cc < 0 || cc >= COLS || !ownHalf(rr, s)) continue;
                    if (b[(r + dr / 2) * 9 + c + dc / 2] != 0) continue;   // 塞象眼
                    int t = rr * 9 + cc;
                    if (sideOf(b[t]) != s) n = add(out, n, f, t, capsOnly);
                }
                break;
            case N:
                for (int k = 0; k < 8; k++) {
                    int rr = r + HDR[k], cc = c + HDC[k];
                    if (rr < 0 || rr >= ROWS || cc < 0 || cc >= COLS) continue;
                    int leg = Math.abs(HDR[k]) == 2 ? (r + HDR[k] / 2) * 9 + c : r * 9 + c + HDC[k] / 2;
                    if (b[leg] != 0) continue;   // 蹩马腿
                    int t = rr * 9 + cc;
                    if (sideOf(b[t]) != s) n = add(out, n, f, t, capsOnly);
                }
                break;
            case R:
                for (int d = 0; d < 4; d++) {
                    int rr = r + ODR[d], cc = c + ODC[d];
                    while (rr >= 0 && rr < ROWS && cc >= 0 && cc < COLS) {
                        int t = rr * 9 + cc;
                        if (b[t] == 0) { if (!capsOnly) out[n++] = mv(f, t); }
                        else { if (sideOf(b[t]) != s) out[n++] = mv(f, t); break; }
                        rr += ODR[d]; cc += ODC[d];
                    }
                }
                break;
            case C:
                for (int d = 0; d < 4; d++) {
                    int rr = r + ODR[d], cc = c + ODC[d];
                    boolean screen = false;
                    while (rr >= 0 && rr < ROWS && cc >= 0 && cc < COLS) {
                        int t = rr * 9 + cc;
                        if (!screen) {
                            if (b[t] == 0) { if (!capsOnly) out[n++] = mv(f, t); }
                            else screen = true;
                        } else if (b[t] != 0) {
                            if (sideOf(b[t]) != s) out[n++] = mv(f, t);
                            break;
                        }
                        rr += ODR[d]; cc += ODC[d];
                    }
                }
                break;
            case P: {
                int fr = r + (s == RED ? -1 : 1);
                if (fr >= 0 && fr < ROWS) {
                    int t = fr * 9 + c;
                    if (sideOf(b[t]) != s) n = add(out, n, f, t, capsOnly);
                }
                if (!ownHalf(r, s)) {   // 过了河可以横走
                    for (int dc = -1; dc <= 1; dc += 2) {
                        int cc = c + dc;
                        if (cc < 0 || cc >= COLS) continue;
                        int t = r * 9 + cc;
                        if (sideOf(b[t]) != s) n = add(out, n, f, t, capsOnly);
                    }
                }
                break;
            }
        }
        return n;
    }

    int kingSq(int s) {
        int k = s * K;
        if (s == RED) { for (int r = 7; r <= 9; r++) for (int c = 3; c <= 5; c++) if (b[r * 9 + c] == k) return r * 9 + c; }
        else { for (int r = 0; r <= 2; r++) for (int c = 3; c <= 5; c++) if (b[r * 9 + c] == k) return r * 9 + c; }
        return -1;
    }

    /** sq 这一格是否被 by 方攻击（包括将帅照面）。 */
    boolean attacked(int sq, int by) {
        int r = sq / 9, c = sq % 9;
        // 直线：车、炮、对面的将
        for (int d = 0; d < 4; d++) {
            int rr = r + ODR[d], cc = c + ODC[d];
            boolean screen = false;
            while (rr >= 0 && rr < ROWS && cc >= 0 && cc < COLS) {
                int p = b[rr * 9 + cc];
                if (p != 0) {
                    if (!screen) {
                        if (sideOf(p) == by && (type(p) == R || (type(p) == K && ODC[d] == 0))) return true;
                        if (sideOf(p) == by && type(p) == P && rr == r + ODR[d] && cc == c + ODC[d] && pawnHits(rr, cc, by, r, c)) return true;
                        screen = true;
                    } else {
                        if (sideOf(p) == by && type(p) == C) return true;
                        break;
                    }
                }
                rr += ODR[d]; cc += ODC[d];
            }
        }
        // 马：马在 h，走 (dr, dc) 到 sq，马腿在 h 旁边
        for (int k = 0; k < 8; k++) {
            int hr = r - HDR[k], hc = c - HDC[k];
            if (hr < 0 || hr >= ROWS || hc < 0 || hc >= COLS) continue;
            int p = b[hr * 9 + hc];
            if (p != by * N) continue;
            int leg = Math.abs(HDR[k]) == 2 ? (hr + HDR[k] / 2) * 9 + hc : hr * 9 + hc + HDC[k] / 2;
            if (b[leg] == 0) return true;
        }
        return false;
    }

    /** 在 (pr, pc) 的 by 方兵能不能吃到 (r, c)。 */
    private static boolean pawnHits(int pr, int pc, int by, int r, int c) {
        int fwd = by == RED ? -1 : 1;
        if (pr + fwd == r && pc == c) return true;
        boolean crossed = by == RED ? pr <= 4 : pr >= 5;
        return crossed && pr == r && Math.abs(pc - c) == 1;
    }

    boolean inCheck(int s) {
        int k = kingSq(s);
        return k < 0 || attacked(k, -s);
    }

    /** 所有合法走法。 */
    int legal(int[] out) {
        int[] tmp = new int[128];
        int n = pseudo(side, tmp, false), m = 0;
        int s = side;
        for (int i = 0; i < n; i++) {
            make(tmp[i]);
            if (!inCheck(s)) out[m++] = tmp[i];
            unmake();
        }
        return m;
    }

    /** 某一格上的子的合法落点（给界面高亮用）。 */
    int legalFrom(int f, int[] outTargets) {
        int[] all = new int[128];
        int n = legal(all), m = 0;
        for (int i = 0; i < n; i++) if (from(all[i]) == f) outTargets[m++] = to(all[i]);
        return m;
    }

    boolean isLegal(int m) {
        int[] all = new int[128];
        int n = legal(all);
        for (int i = 0; i < n; i++) if (all[i] == (m & 0xFFFF)) return true;
        return false;
    }

    /** 0 = 还在下；RED / BLACK = 这一方赢了；2 = 和棋。 */
    int result() {
        int[] all = new int[128];
        if (legal(all) == 0) return -side;
        if (quiet >= DRAW_PLIES) return 2;
        return 0;
    }

    // ------------------------------------------------------------------ 估值

    // 位置分（红方视角，第 0 行在上 = 对方底线）
    private static final int[] PST_P = {
            0, 3, 6, 9, 12, 9, 6, 3, 0,
            18, 36, 56, 80, 120, 80, 56, 36, 18,
            14, 26, 42, 60, 80, 60, 42, 26, 14,
            10, 20, 30, 34, 40, 34, 30, 20, 10,
            6, 12, 18, 18, 20, 18, 18, 12, 6,
            2, 0, 8, 0, 8, 0, 8, 0, 2,
            0, 0, -2, 0, 4, 0, -2, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0,
    };
    private static final int[] PST_N = {
            4, 8, 16, 12, 4, 12, 16, 8, 4,
            4, 10, 28, 16, 8, 16, 28, 10, 4,
            12, 14, 16, 20, 18, 20, 16, 14, 12,
            8, 24, 18, 24, 20, 24, 18, 24, 8,
            6, 16, 14, 18, 16, 18, 14, 16, 6,
            4, 12, 16, 14, 12, 14, 16, 12, 4,
            2, 6, 8, 6, 10, 6, 8, 6, 2,
            4, 2, 8, 8, 4, 8, 8, 2, 4,
            0, 2, 4, 4, -2, 4, 4, 2, 0,
            0, -4, 0, 0, 0, 0, 0, -4, 0,
    };
    private static final int[] PST_R = {
            14, 14, 12, 18, 16, 18, 12, 14, 14,
            16, 20, 18, 24, 26, 24, 18, 20, 16,
            12, 12, 12, 18, 18, 18, 12, 12, 12,
            12, 18, 16, 22, 22, 22, 16, 18, 12,
            12, 14, 12, 18, 18, 18, 12, 14, 12,
            12, 16, 14, 20, 20, 20, 14, 16, 12,
            6, 10, 8, 14, 14, 14, 8, 10, 6,
            4, 8, 6, 14, 12, 14, 6, 8, 4,
            8, 4, 8, 16, 8, 16, 8, 4, 8,
            -2, 10, 6, 14, 12, 14, 6, 10, -2,
    };
    private static final int[] PST_C = {
            6, 4, 0, -10, -12, -10, 0, 4, 6,
            2, 2, 0, -4, -14, -4, 0, 2, 2,
            2, 2, 0, -10, -8, -10, 0, 2, 2,
            0, 0, -2, 4, 10, 4, -2, 0, 0,
            0, 0, 0, 2, 8, 2, 0, 0, 0,
            -2, 0, 4, 2, 6, 2, 4, 0, -2,
            0, 0, 0, 2, 4, 2, 0, 0, 0,
            4, 0, 8, 6, 10, 6, 8, 0, 4,
            0, 2, 4, 6, 6, 6, 4, 2, 0,
            0, 0, 2, 6, 6, 6, 2, 0, 0,
    };

    private static int pst(int t, int sqRedView) {
        switch (t) {
            case P: return PST_P[sqRedView];
            case N: return PST_N[sqRedView];
            case R: return PST_R[sqRedView];
            case C: return PST_C[sqRedView];
            default: return 0;
        }
    }

    /** 当前走棋方视角的估值。 */
    int eval() {
        int score = 0;
        for (int i = 0; i < SIZE; i++) {
            int p = b[i];
            if (p == 0) continue;
            int t = type(p);
            if (p > 0) score += VALUE[t] + pst(t, i);
            else score -= VALUE[t] + pst(t, (9 - i / 9) * 9 + i % 9);
        }
        return side == RED ? score : -score;
    }

    // ------------------------------------------------------------------ 搜索

    private long deadline;
    private boolean stop;
    private int nodes;
    private final int[][] moveBuf = new int[64][128];
    private final int[][] scoreBuf = new int[64][128];
    private final int[][] killers = new int[64][2];
    private int rootBest;
    int lastDepth;   // 上一次搜完整的深度（测试用）

    private int orderScore(int m, int ply, int pvMove) {
        if (m == pvMove) return 1 << 20;
        int cap = b[to(m)];
        if (cap != 0) return 100000 + VALUE[type(cap)] * 16 - VALUE[type(b[from(m)])];
        if (m == killers[ply][0]) return 90000;
        if (m == killers[ply][1]) return 80000;
        return 0;
    }

    private void sort(int[] ms, int[] sc, int n) {
        for (int i = 1; i < n; i++) {
            int m = ms[i], s = sc[i], j = i - 1;
            while (j >= 0 && sc[j] < s) { ms[j + 1] = ms[j]; sc[j + 1] = sc[j]; j--; }
            ms[j + 1] = m; sc[j + 1] = s;
        }
    }

    private boolean timeUp() {
        if ((++nodes & 1023) == 0 && System.nanoTime() > deadline) stop = true;
        return stop;
    }

    private int quiesce(int alpha, int beta, int ply, int qdepth) {
        if (timeUp()) return 0;
        int stand = eval();
        if (stand >= beta) return stand;
        if (stand > alpha) alpha = stand;
        if (qdepth <= 0 || ply >= 60) return stand;
        int[] ms = moveBuf[ply], sc = scoreBuf[ply];
        int n = pseudo(side, ms, true);
        for (int i = 0; i < n; i++) sc[i] = orderScore(ms[i], ply, -1);
        sort(ms, sc, n);
        int s = side;
        for (int i = 0; i < n; i++) {
            int m = ms[i];
            if (type(b[to(m)]) == K) return MATE - ply;   // 能直接吃将（上一步是送将）
            make(m);
            if (inCheck(s)) { unmake(); continue; }
            int v = -quiesce(-beta, -alpha, ply + 1, qdepth - 1);
            unmake();
            if (stop) return 0;
            if (v >= beta) return v;
            if (v > alpha) alpha = v;
        }
        return alpha;
    }

    private int search(int depth, int alpha, int beta, int ply, int pvMove) {
        if (ply > 0 && timeUp()) return 0;
        if (ply > 0 && quiet >= DRAW_PLIES) return 0;
        boolean check = inCheck(side);
        if (check) depth++;   // 被将军时多看一步
        if (depth <= 0) return quiesce(alpha, beta, ply, 4);
        if (ply >= 60) return eval();
        int[] ms = moveBuf[ply], sc = scoreBuf[ply];
        int n = pseudo(side, ms, false);
        for (int i = 0; i < n; i++) sc[i] = orderScore(ms[i], ply, pvMove);
        sort(ms, sc, n);
        int s = side, best = -MATE - 1, legalCount = 0;
        for (int i = 0; i < n; i++) {
            int m = ms[i];
            boolean isCap = b[to(m)] != 0;
            make(m);
            if (inCheck(s)) { unmake(); continue; }
            legalCount++;
            int v = -search(depth - 1, -beta, -alpha, ply + 1, -1);
            unmake();
            if (stop) return 0;
            if (v > best) {
                best = v;
                if (ply == 0) rootBest = m;
            }
            if (v > alpha) alpha = v;
            if (alpha >= beta) {
                if (!isCap && killers[ply][0] != m) { killers[ply][1] = killers[ply][0]; killers[ply][0] = m; }
                break;
            }
        }
        if (legalCount == 0) return -MATE + ply;   // 将死或困毙：输
        return best;
    }

    /**
     * 电脑选一步（当前 side 走）。没有合法走法时返回 -1。
     * 宝宝：只看一步，加很大的随机；简单：看两步，带一点随机；普通 / 困难：迭代加深，有时间限制。
     */
    int bestMove(int level, Random rnd) {
        int[] all = new int[128];
        int n = legal(all);
        if (n == 0) return -1;
        if (n == 1) return all[0];
        if (level == BABY || level == EASY) {
            int depth = level == BABY ? 1 : 2, noise = level == BABY ? 400 : 70;
            deadline = System.nanoTime() + 2_000_000_000L; stop = false;
            int best = all[0], bestV = Integer.MIN_VALUE;
            for (int i = 0; i < n; i++) {
                make(all[i]);
                int v = -search(depth - 1, -MATE - 1, MATE + 1, 1, -1);
                unmake();
                if (Math.abs(v) < MATE - 1000) v += rnd.nextInt(noise * 2 + 1) - noise;
                if (v > bestV) { bestV = v; best = all[i]; }
            }
            return best;
        }
        long ms = level == NORMAL ? 900 : 2200;
        int maxDepth = level == NORMAL ? 4 : 7;
        long start = System.nanoTime();
        deadline = start + ms * 1_000_000L;
        for (int[] k : killers) { k[0] = 0; k[1] = 0; }
        int best = all[rnd.nextInt(n)], pv = -1;
        for (int d = 1; d <= maxDepth; d++) {
            stop = false; rootBest = -1; nodes = 0;
            int v = search(d, -MATE - 1, MATE + 1, 0, pv);
            if (stop) break;
            if (rootBest >= 0) { best = rootBest; pv = rootBest; }
            lastDepth = d;
            if (Math.abs(v) >= MATE - 100) break;   // 已经找到杀棋（或必输）
            if (System.nanoTime() - start > ms * 1_000_000L * 2 / 5) break;   // 下一层多半来不及，省点时间
        }
        return best;
    }

    /** 中文记谱名（给界面提示用）：帅仕相马车炮兵 / 将士象马车炮卒。 */
    static String name(int piece) {
        String[] red = {"", "帅", "仕", "相", "马", "车", "炮", "兵"};
        String[] blk = {"", "将", "士", "象", "马", "车", "炮", "卒"};
        return piece > 0 ? red[piece] : piece < 0 ? blk[-piece] : "";
    }
}
