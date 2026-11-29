package com.jack.tvpipe;

import java.util.ArrayDeque;
import java.util.Random;

/**
 * 接水管的关卡生成和判定（纯 Java，方便单独测试）。
 * 每格一节水管，用 4 位表示开口：上 1、右 2、下 4、左 8。水龙头在棋盘左边第 sy 行外面，小花在右边第 ty 行外面。
 * 生成：先用随机深度优先在整个棋盘上长出一棵生成树，取树上从起点到终点的那条路当作答案水管，
 * 其余格子放随机的干扰水管；最后把每节水管随机转几下打乱（保证打乱后没有直接接通）。
 * 同一个关卡号每次生成的都一样（种子固定）。
 */
final class PipeGen {
    static final int N = 1, E = 2, S = 4, W = 8;
    static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
    static final int[] BIT = {N, E, S, W};

    final int w, h, sy, ty;
    final int[] sol;       // 答案方向下每格的开口
    final int[] base;      // 每格水管原本的形状（转 0 次时的开口）
    final int[] turns;     // 每格已经顺时针转了几次（只增不减，取模 4 用）
    final boolean[] onPath;
    final int[] path;      // 答案水管从起点到终点的格子顺序

    static int rot(int m) { return ((m << 1) | (m >> 3)) & 15; }

    static int rotN(int m, int k) {
        k &= 3;
        for (int i = 0; i < k; i++) m = rot(m);
        return m;
    }

    static int opp(int d) { return (d + 2) & 3; }

    int mask(int i) { return rotN(base[i], turns[i]); }

    // ------------------------------------------------------------ 关卡表

    static final int LEVELS = 36, BABY_LEVELS = 12;

    /** 普通：4×4 → 8×6，36 关。宝宝：3×3、4×4，12 关。 */
    static int[] size(int level, boolean baby) {
        if (baby) return level < 6 ? new int[]{3, 3} : new int[]{4, 4};
        if (level < 6) return new int[]{4, 4};
        if (level < 14) return new int[]{5, 5};
        if (level < 22) return new int[]{6, 5};
        if (level < 30) return new int[]{7, 6};
        return new int[]{8, 6};
    }

    /** 本关在同尺寸里排第几（0..1），越往后路越长、干扰越多。 */
    private static float progress(int level, boolean baby) {
        int[][] bands = baby ? new int[][]{{0, 6}, {6, 12}} : new int[][]{{0, 6}, {6, 14}, {14, 22}, {22, 30}, {30, 36}};
        for (int[] b : bands) if (level >= b[0] && level < b[1]) return (level - b[0]) / (float) Math.max(1, b[1] - b[0] - 1);
        return 1;
    }

    static PipeGen level(int level, boolean baby) {
        int[] sz = size(level, baby);
        Random rnd = new Random(baby ? 777_000L + level * 131L : 20_241_128L + level * 7919L);
        float p = progress(level, baby);
        int bandIdx = baby ? (level < 6 ? 0 : 1) : level < 6 ? 0 : level < 14 ? 1 : level < 22 ? 2 : level < 30 ? 3 : 4;
        float teeChance = baby ? 0 : new float[]{0, 0.12f, 0.2f, 0.25f, 0.3f}[bandIdx];
        return new PipeGen(sz[0], sz[1], p, teeChance, baby, rnd);
    }

    PipeGen(int w, int h, float progress, float teeChance, boolean baby, Random rnd) {
        this.w = w; this.h = h;
        int cells = w * h;
        sol = new int[cells]; base = new int[cells]; turns = new int[cells]; onPath = new boolean[cells];
        sy = rnd.nextInt(h);
        ty = rnd.nextInt(h);
        int start = sy * w, end = ty * w + w - 1;
        // 路的目标长度：从最短到大约七成的格子，越往后越长
        int minLen = (w - 1) + Math.abs(sy - ty) + 1;
        int maxLen = Math.max(minLen, (int) (cells * (baby ? 0.6f : 0.72f)));
        int want = minLen + Math.round((maxLen - minLen) * (0.25f + 0.65f * progress));
        int[] best = null;
        for (int tries = 0; tries < 24; tries++) {
            int[] pth = treePath(start, end, rnd);
            if (best == null || Math.abs(pth.length - want) < Math.abs(best.length - want)) best = pth;
            if (Math.abs(best.length - want) <= 1) break;
        }
        path = best;
        for (int k = 0; k < path.length; k++) {
            int i = path[k];
            onPath[i] = true;
            int m = 0;
            m |= k == 0 ? W : dirBit(i, path[k - 1]);
            m |= k == path.length - 1 ? E : dirBit(i, path[k + 1]);
            sol[i] = m;
        }
        // 干扰水管：直管、弯管，后面的关有少量三通
        for (int i = 0; i < cells; i++) {
            if (onPath[i]) continue;
            float r = rnd.nextFloat();
            int m = r < teeChance ? (N | E | S) : r < teeChance + (1 - teeChance) * 0.45f ? (N | S) : (N | E);
            sol[i] = rotN(m, rnd.nextInt(4));
        }
        // 打乱：base 取答案形状，turns 随机，答案需要再转 (4 - turns) % 4 次
        for (int i = 0; i < cells; i++) base[i] = sol[i];
        for (int attempt = 0; attempt < 200; attempt++) {
            int wrong = 0;
            for (int i = 0; i < cells; i++) {
                int k = rnd.nextInt(4);
                if (onPath[i] && baby && rnd.nextFloat() < 0.35f) k = 0;   // 宝宝模式：一部分已经是对的
                turns[i] = k;
                if (onPath[i] && mask(i) != sol[i]) wrong++;
            }
            int needWrong = Math.max(2, Math.min(path.length, baby ? path.length / 2 : (int) (path.length * 0.6f)));
            if (wrong >= needWrong && !solved()) break;
        }
        par = minTurns();
    }

    private int dirBit(int from, int to) {
        int fx = from % w, fy = from / w, tx = to % w, tyy = to / w;
        if (tx == fx + 1) return E;
        if (tx == fx - 1) return W;
        if (tyy == fy + 1) return S;
        return N;
    }

    /** 随机深度优先生成树，返回树上 start → end 的路径。 */
    private int[] treePath(int start, int end, Random rnd) {
        int cells = w * h;
        int[] parent = new int[cells];
        boolean[] seen = new boolean[cells];
        java.util.Arrays.fill(parent, -1);
        int[] stack = new int[cells];
        int sp = 0;
        stack[sp++] = start;
        seen[start] = true;
        int[] dirs = {0, 1, 2, 3};
        while (sp > 0) {
            int cur = stack[sp - 1];
            int cx = cur % w, cy = cur / w;
            for (int i = 3; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = dirs[i]; dirs[i] = dirs[j]; dirs[j] = t; }
            int next = -1;
            for (int d : dirs) {
                int nx = cx + DX[d], ny = cy + DY[d];
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                int ni = ny * w + nx;
                if (!seen[ni]) { next = ni; break; }
            }
            if (next < 0) { sp--; continue; }
            seen[next] = true;
            parent[next] = cur;
            stack[sp++] = next;
        }
        int len = 0;
        for (int c = end; c != -1; c = parent[c]) len++;
        int[] res = new int[len];
        int k = len - 1;
        for (int c = end; c != -1; c = parent[c]) res[k--] = c;
        return res;
    }

    // ------------------------------------------------------------ 判定

    /**
     * 从水龙头放水：返回每格离水龙头几节（-1 = 没水），entry 写入水从哪一边进来的方向（0..3）。
     */
    int[] flow(int[] entry) {
        int cells = w * h;
        int[] dist = new int[cells];
        java.util.Arrays.fill(dist, -1);
        int start = sy * w;
        if ((mask(start) & W) == 0) return dist;
        ArrayDeque<Integer> q = new ArrayDeque<>();
        dist[start] = 0;
        if (entry != null) entry[start] = 3;
        q.add(start);
        while (!q.isEmpty()) {
            int cur = q.poll();
            int m = mask(cur), cx = cur % w, cy = cur / w;
            for (int d = 0; d < 4; d++) {
                if ((m & BIT[d]) == 0) continue;
                int nx = cx + DX[d], ny = cy + DY[d];
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                int ni = ny * w + nx;
                if (dist[ni] >= 0 || (mask(ni) & BIT[opp(d)]) == 0) continue;
                dist[ni] = dist[cur] + 1;
                if (entry != null) entry[ni] = opp(d);
                q.add(ni);
            }
        }
        return dist;
    }

    boolean solved() {
        int end = ty * w + w - 1;
        int[] d = flow(null);
        return d[end] >= 0 && (mask(end) & E) != 0;
    }

    /** 这格是不是答案水管而且已经转对了（直管转半圈也算对）。 */
    boolean correct(int i) { return onPath[i] && mask(i) == sol[i]; }

    /** 至少还要转几下（只算答案水管）：用来定三颗星的步数。 */
    int minTurns() {
        int sum = 0;
        for (int i = 0; i < w * h; i++) {
            if (!onPath[i]) continue;
            for (int k = 0; k < 4; k++) if (rotN(mask(i), k) == sol[i]) { sum += k; break; }
        }
        return sum;
    }

    /** 关卡刚生成时的最少步数（三星标准）。 */
    int par;
}
