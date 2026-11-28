package com.jack.tvmatch;

import java.util.Random;

/**
 * 棋盘逻辑（纯 Java，不依赖 Android，可以单独拿出来测试）：
 * 找三连、生成特殊块（闪光 / 彩虹）、特殊块连锁、下落补充、判断还有没有能走的步、洗牌。
 * 格子编号 i = 行 * 8 + 列，第 0 行在最上面。
 */
final class Board {
    static final int N = 8, SIZE = N * N;
    static final int EMPTY = -1, RAINBOW = 6;          // kind：0..5 是水果，6 是彩虹块
    static final int PLAIN = 0, FLASH = 1, BOW = 2;    // spec：普通 / 闪光（清整行整列）/ 彩虹（清同一种水果）

    final int[] kind = new int[SIZE], spec = new int[SIZE];
    final boolean[] clear = new boolean[SIZE];               // 这一步要消掉的格子
    final int[] makeSpec = new int[SIZE], makeKind = new int[SIZE];   // 这一步要在该格生成的特殊块
    final int[] mergeTo = new int[SIZE];                     // 被“吸”进新特殊块的格子 → 目标格（-1 = 没有）
    final int[] fallFrom = new int[SIZE];                    // 下落后每格来自哪一行（负数 = 从棋盘上方新掉下来的）
    final int[] flashFired = new int[SIZE];                  // 这一步触发了的闪光块位置
    final int[] bowFired = new int[SIZE], bowKind = new int[SIZE];   // 这一步触发了的彩虹块位置和它清掉的水果（-1 = 全部）
    final int[] perm = new int[SIZE];                        // 洗牌结果：perm[新位置] = 原位置
    final int[] hint = new int[2];                           // findMove 找到的一步
    int nFlash, nBow, kinds = 6;
    final Random rnd;

    // 临时数组（避免每步 new）
    private final int[] runStart = new int[SIZE], runLen = new int[SIZE];
    private final boolean[] runH = new boolean[SIZE], runUsed = new boolean[SIZE];
    private final int[] hRun = new int[SIZE], vRun = new int[SIZE];
    private final int[] queue = new int[SIZE];
    private final int[] tmpK = new int[SIZE], tmpS = new int[SIZE];
    private final int[] counts = new int[RAINBOW];

    Board(Random rnd) { this.rnd = rnd; }

    static int idx(int r, int c) { return r * N + c; }

    static boolean adjacent(int a, int b) {
        if (a < 0 || b < 0 || a >= SIZE || b >= SIZE) return false;
        int ra = a / N, ca = a % N, rb = b / N, cb = b % N;
        return Math.abs(ra - rb) + Math.abs(ca - cb) == 1;
    }

    /** 发一盘新的：开局没有现成的三连，而且一定有步可走。 */
    void fill() {
        while (true) {
            for (int r = 0; r < N; r++)
                for (int c = 0; c < N; c++) {
                    int k;
                    do { k = rnd.nextInt(kinds); } while (makesLine(r, c, k));
                    kind[idx(r, c)] = k;
                    spec[idx(r, c)] = PLAIN;
                }
            if (findMove()) return;
        }
    }

    /** 把 k 放到 (r,c) 会不会和左边两个或上边两个连成三个。 */
    private boolean makesLine(int r, int c, int k) {
        return (c >= 2 && kind[idx(r, c - 1)] == k && kind[idx(r, c - 2)] == k)
                || (r >= 2 && kind[idx(r - 1, c)] == k && kind[idx(r - 2, c)] == k);
    }

    void swap(int a, int b) {
        int t = kind[a]; kind[a] = kind[b]; kind[b] = t;
        t = spec[a]; spec[a] = spec[b]; spec[b] = t;
    }

    /** i 这一格横着或竖着能不能连成 3 个以上。 */
    boolean lineAt(int i) {
        int k = kind[i];
        if (k < 0 || k >= RAINBOW) return false;
        int r = i / N, c = i % N, n = 1;
        for (int x = c - 1; x >= 0 && kind[idx(r, x)] == k; x--) n++;
        for (int x = c + 1; x < N && kind[idx(r, x)] == k; x++) n++;
        if (n >= 3) return true;
        n = 1;
        for (int y = r - 1; y >= 0 && kind[idx(y, c)] == k; y--) n++;
        for (int y = r + 1; y < N && kind[idx(y, c)] == k; y++) n++;
        return n >= 3;
    }

    boolean anyLine() {
        for (int i = 0; i < SIZE; i++) if (lineAt(i)) return true;
        return false;
    }

    /** 交换 a、b 算不算一步有效操作（彩虹块和谁换都行）。 */
    boolean swapValid(int a, int b) {
        if (!adjacent(a, b) || kind[a] == EMPTY || kind[b] == EMPTY) return false;
        if (kind[a] == RAINBOW || kind[b] == RAINBOW) return true;
        swap(a, b);
        boolean ok = lineAt(a) || lineAt(b);
        swap(a, b);
        return ok;
    }

    /** 找一步能消的，放进 hint[0] / hint[1]；从随机位置开始找，提示不会总在左上角。 */
    boolean findMove() {
        int start = rnd.nextInt(SIZE);
        for (int j = 0; j < SIZE; j++) {
            int i = (start + j) % SIZE;
            if (i % N < N - 1 && swapValid(i, i + 1)) { hint[0] = i; hint[1] = i + 1; return true; }
            if (i + N < SIZE && swapValid(i, i + N)) { hint[0] = i; hint[1] = i + N; return true; }
        }
        return false;
    }

    private void resetMarks() {
        for (int i = 0; i < SIZE; i++) { clear[i] = false; makeSpec[i] = PLAIN; mergeTo[i] = -1; }
        nFlash = 0; nBow = 0;
    }

    /**
     * 找出所有 3 连以上，标记 clear[]，并决定生成哪些特殊块：
     * 连 4 个 → 闪光；连 5 个以上 → 彩虹；横竖交叉（L / T 形）→ 闪光（其中一条 ≥5 则彩虹）。
     * a、b 是刚交换的两格，新特殊块优先出现在那里（连锁时传 -1）。返回连线条数。
     */
    int findMatches(int a, int b) {
        resetMarks();
        int nRuns = 0;
        for (int i = 0; i < SIZE; i++) { hRun[i] = -1; vRun[i] = -1; }
        for (int r = 0; r < N; r++) {   // 横向
            int c = 0;
            while (c < N) {
                int k = kind[idx(r, c)], e = c + 1;
                boolean fruit = k >= 0 && k < RAINBOW;
                if (fruit) while (e < N && kind[idx(r, e)] == k) e++;
                if (fruit && e - c >= 3) {
                    runStart[nRuns] = idx(r, c); runLen[nRuns] = e - c; runH[nRuns] = true; runUsed[nRuns] = false;
                    for (int x = c; x < e; x++) hRun[idx(r, x)] = nRuns;
                    nRuns++;
                }
                c = e;
            }
        }
        for (int c = 0; c < N; c++) {   // 纵向
            int r = 0;
            while (r < N) {
                int k = kind[idx(r, c)], e = r + 1;
                boolean fruit = k >= 0 && k < RAINBOW;
                if (fruit) while (e < N && kind[idx(e, c)] == k) e++;
                if (fruit && e - r >= 3) {
                    runStart[nRuns] = idx(r, c); runLen[nRuns] = e - r; runH[nRuns] = false; runUsed[nRuns] = false;
                    for (int y = r; y < e; y++) vRun[idx(y, c)] = nRuns;
                    nRuns++;
                }
                r = e;
            }
        }
        for (int i = 0; i < SIZE; i++) if (hRun[i] >= 0 || vRun[i] >= 0) clear[i] = true;
        // 先处理横竖交叉
        for (int i = 0; i < SIZE; i++) {
            int h = hRun[i], v = vRun[i];
            if (h >= 0 && v >= 0 && !runUsed[h] && !runUsed[v]) {
                runUsed[h] = true; runUsed[v] = true;
                make(i, runLen[h] >= 5 || runLen[v] >= 5 ? BOW : FLASH, h, v);
            }
        }
        // 再处理单独的 4 连、5 连
        for (int n = 0; n < nRuns; n++) {
            if (runUsed[n] || runLen[n] < 4) continue;
            int step = runH[n] ? 1 : N, at = -1;
            for (int j = 0; j < runLen[n]; j++) {
                int i = runStart[n] + j * step;
                if ((i == a || i == b) && makeSpec[i] == PLAIN) at = i;
            }
            if (at < 0) {   // 没有交换格：放在中间，被占了就顺着找一个空的
                for (int j = 0; j < runLen[n] && at < 0; j++) {
                    int i = runStart[n] + ((runLen[n] / 2 + j) % runLen[n]) * step;
                    if (makeSpec[i] == PLAIN) at = i;
                }
            }
            if (at >= 0) { runUsed[n] = true; make(at, runLen[n] >= 5 ? BOW : FLASH, n, -1); }
        }
        return nRuns;
    }

    private void make(int at, int sp, int r1, int r2) {
        makeSpec[at] = sp;
        makeKind[at] = sp == BOW ? RAINBOW : kind[at];
        mergeRun(r1, at);
        if (r2 >= 0) mergeRun(r2, at);
    }

    private void mergeRun(int n, int at) {
        int step = runH[n] ? 1 : N;
        for (int j = 0; j < runLen[n]; j++) {
            int i = runStart[n] + j * step;
            if (i != at && makeSpec[i] == PLAIN && mergeTo[i] < 0) mergeTo[i] = at;
        }
    }

    /** 彩虹块被交换了（a、b 是交换后的两格）：清掉和另一格同种的全部水果；两个彩虹互换则全盘清空。 */
    void activateRainbow(int a, int b) {
        resetMarks();
        if (kind[a] == RAINBOW && kind[b] == RAINBOW) {
            spec[a] = PLAIN; spec[b] = PLAIN;
            bowFired[nBow] = a; bowKind[nBow++] = -1;
            for (int i = 0; i < SIZE; i++) if (kind[i] != EMPTY) clear[i] = true;
            return;
        }
        int rb = kind[a] == RAINBOW ? a : b, other = rb == a ? b : a, k = kind[other];
        spec[rb] = PLAIN;   // 这块彩虹已经用掉了，别在 expand 里再炸一次
        clear[rb] = true;
        bowFired[nBow] = rb; bowKind[nBow++] = k;
        for (int i = 0; i < SIZE; i++) if (kind[i] == k) clear[i] = true;
    }

    /** 被消掉的特殊块会再触发：闪光清整行整列，彩虹清掉场上最多的一种水果。一直连锁到没有新的为止。 */
    void expand() {
        int head = 0, tail = 0;
        for (int i = 0; i < SIZE; i++) if (clear[i] && spec[i] != PLAIN) queue[tail++] = i;
        while (head < tail) {
            int i = queue[head++];
            if (spec[i] == FLASH) {
                flashFired[nFlash++] = i;
                int r = i / N, c = i % N;
                for (int x = 0; x < N; x++) tail = hit(idx(r, x), tail);
                for (int y = 0; y < N; y++) tail = hit(idx(y, c), tail);
            } else if (spec[i] == BOW) {
                int k = mostCommon();
                bowFired[nBow] = i; bowKind[nBow++] = k;
                if (k >= 0) for (int j = 0; j < SIZE; j++) if (kind[j] == k) tail = hit(j, tail);
            }
        }
    }

    private int hit(int j, int tail) {
        if (clear[j] || makeSpec[j] != PLAIN || kind[j] == EMPTY) return tail;   // 新生成的特殊块不受影响
        clear[j] = true;
        if (spec[j] != PLAIN) queue[tail++] = j;
        return tail;
    }

    /** 还没被消的水果里最多的一种。 */
    private int mostCommon() {
        for (int k = 0; k < RAINBOW; k++) counts[k] = 0;
        for (int i = 0; i < SIZE; i++) if (!clear[i] && kind[i] >= 0 && kind[i] < RAINBOW) counts[kind[i]]++;
        int best = -1;
        for (int k = 0; k < RAINBOW; k++) if (counts[k] > 0 && (best < 0 || counts[k] > counts[best])) best = k;
        return best;
    }

    int clearCount() {
        int n = 0;
        for (int i = 0; i < SIZE; i++) if (clear[i]) n++;
        return n;
    }

    /** 真正消掉：清空 clear 的格子，生成新的特殊块。 */
    void applyClear() {
        for (int i = 0; i < SIZE; i++) {
            if (makeSpec[i] != PLAIN) { kind[i] = makeKind[i]; spec[i] = makeSpec[i]; }
            else if (clear[i]) { kind[i] = EMPTY; spec[i] = PLAIN; }
        }
    }

    /** 下落 + 从上面补新的水果。记录 fallFrom：每格的水果原来在哪一行（新水果是负的行号）。 */
    void gravity() {
        for (int c = 0; c < N; c++) {
            int w = N - 1;
            for (int r = N - 1; r >= 0; r--) {
                int i = idx(r, c);
                if (kind[i] == EMPTY) continue;
                int d = idx(w, c);
                kind[d] = kind[i]; spec[d] = spec[i]; fallFrom[d] = r;
                w--;
            }
            int fresh = w + 1;
            for (int r = w; r >= 0; r--) {
                int d = idx(r, c);
                kind[d] = rnd.nextInt(kinds); spec[d] = PLAIN; fallFrom[d] = r - fresh;
            }
        }
    }

    /** 洗牌：只换位置不换水果，perm[新位置] = 原位置。保证洗完没有现成的三连、并且有步可走。 */
    void shuffle() {
        for (int i = 0; i < SIZE; i++) { tmpK[i] = kind[i]; tmpS[i] = spec[i]; perm[i] = i; }
        for (int tries = 0; tries < 400; tries++) {
            for (int i = SIZE - 1; i > 0; i--) { int j = rnd.nextInt(i + 1), t = perm[i]; perm[i] = perm[j]; perm[j] = t; }
            for (int i = 0; i < SIZE; i++) { kind[i] = tmpK[perm[i]]; spec[i] = tmpS[perm[i]]; }
            if (!anyLine() && findMove()) return;
        }
        for (int i = 0; i < SIZE; i++) perm[i] = i;   // 实在洗不出来（几乎不可能）：重新发一盘
        fill();
    }

    /** 一步的得分：每个水果 10 分，乘上连消倍数。 */
    static int points(int cleared, int combo) { return cleared * 10 * combo; }
}
