package com.jack.tvsort;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;

/**
 * 颜色排排队的纯逻辑（不依赖 Android，可以在电脑上单独测）：
 * 试管、合法走法、深度优先求解器、保证有解的出题。
 * 规则：一次拿起试管最上面连在一起的同色小球，放到「空试管」或「最上面颜色相同且还有空位」的试管里，能放几个放几个。
 */
final class SortLogic {
    static final int MAX_TUBES = 14;
    final int cap;
    int n;
    final int[][] t = new int[MAX_TUBES][];
    final int[] len = new int[MAX_TUBES];

    SortLogic(int cap, int n) {
        this.cap = cap;
        this.n = n;
        for (int i = 0; i < MAX_TUBES; i++) t[i] = new int[cap];
    }

    SortLogic copy() {
        SortLogic c = new SortLogic(cap, n);
        for (int i = 0; i < n; i++) { System.arraycopy(t[i], 0, c.t[i], 0, cap); c.len[i] = len[i]; }
        return c;
    }

    int top(int i) { return len[i] == 0 ? -1 : t[i][len[i] - 1]; }

    /** 最上面连在一起的同色球有几个。 */
    int run(int i) {
        if (len[i] == 0) return 0;
        int c = t[i][len[i] - 1], k = 1;
        while (k < len[i] && t[i][len[i] - 1 - k] == c) k++;
        return k;
    }

    boolean uniform(int i) { return len[i] > 0 && run(i) == len[i]; }

    boolean complete(int i) { return len[i] == cap && uniform(i); }

    boolean canMove(int i, int j) {
        if (i == j || len[i] == 0 || len[j] >= cap || complete(i)) return false;
        return len[j] == 0 || t[j][len[j] - 1] == t[i][len[i] - 1];
    }

    /** 真的移动，返回移动了几个球（调用前先 canMove）。 */
    int move(int i, int j) {
        int k = Math.min(run(i), cap - len[j]);
        for (int m = 0; m < k; m++) t[j][len[j]++] = t[i][--len[i]];
        return k;
    }

    /** 撤销：把 j 最上面 k 个球原样搬回 i（不检查规则）。 */
    void unmove(int i, int j, int k) {
        for (int m = 0; m < k; m++) t[i][len[i]++] = t[j][--len[j]];
    }

    boolean solved() {
        for (int i = 0; i < n; i++) if (len[i] != 0 && !complete(i)) return false;
        return true;
    }

    boolean anyMove() {
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) if (canMove(i, j)) return true;
        return false;
    }

    private final StringBuilder kb = new StringBuilder();
    private final String[] parts = new String[MAX_TUBES];

    /** 局面的 key：每根试管写成一串，排序后拼起来（试管顺序无关）。 */
    String key() {
        for (int i = 0; i < n; i++) {
            kb.setLength(0);
            for (int k = 0; k < len[i]; k++) kb.append((char) ('a' + t[i][k]));
            parts[i] = kb.toString();
        }
        Arrays.sort(parts, 0, n);
        kb.setLength(0);
        for (int i = 0; i < n; i++) kb.append(parts[i]).append('|');
        return kb.toString();
    }

    // ------------------------------------------------------------ 求解

    /** 深度优先找一条解（不一定最短）。找到返回走法列表 {from, to}，超出预算或无解返回 null。 */
    static ArrayList<int[]> solve(SortLogic start, int budget) {
        SortLogic s = start.copy();
        ArrayList<int[]> path = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        seen.add(s.key());
        int[] b = {budget};
        return dfs(s, seen, path, b) ? path : null;
    }

    private static boolean dfs(SortLogic s, HashSet<String> seen, ArrayList<int[]> path, int[] budget) {
        if (s.solved()) return true;
        if (--budget[0] < 0 || path.size() >= 160) return false;   // 限制深度，免得递归太深
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < s.n; i++) {
                if (s.len[i] == 0 || s.complete(i)) continue;
                boolean firstEmptyDone = false;
                for (int j = 0; j < s.n; j++) {
                    if (!s.canMove(i, j)) continue;
                    boolean empty = s.len[j] == 0;
                    if ((pass == 0) == empty) continue;          // 第一轮只放到同色上，第二轮才用空试管
                    if (empty) {
                        if (firstEmptyDone) continue;            // 空试管都一样，只试一根
                        firstEmptyDone = true;
                        if (s.uniform(i)) continue;              // 整管同色搬到空管：白费
                    }
                    int k = s.move(i, j);
                    if (seen.add(s.key())) {
                        path.add(new int[]{i, j});
                        if (dfs(s, seen, path, budget)) return true;
                        path.remove(path.size() - 1);
                    }
                    s.unmove(i, j, k);
                    if (budget[0] < 0) return false;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------ 出题

    /** 随机发球，用求解器确认有解；out[0] 写入参考步数。同一个 seed 出同一道题。 */
    static SortLogic generate(int colors, int empties, int cap, long seed, int[] out) {
        Random r = new Random(seed);
        int n = colors + empties;
        int[] balls = new int[colors * cap];
        for (int a = 0; a < 200; a++) {
            for (int i = 0; i < balls.length; i++) balls[i] = i / cap;
            for (int i = balls.length - 1; i > 0; i--) { int j = r.nextInt(i + 1); int x = balls[i]; balls[i] = balls[j]; balls[j] = x; }
            SortLogic g = new SortLogic(cap, n);
            for (int i = 0; i < colors; i++) { for (int k = 0; k < cap; k++) g.t[i][k] = balls[i * cap + k]; g.len[i] = cap; }
            boolean bad = false;
            for (int i = 0; i < colors; i++) if (g.run(i) >= cap - (cap > 3 ? 1 : 0)) bad = true;   // 太整齐的不要
            if (bad) continue;
            ArrayList<int[]> p = solve(g, 40000);
            if (p == null) continue;
            if (p.size() < colors) continue;   // 太简单
            out[0] = p.size();
            return g;
        }
        // 兜底：从排好的状态倒着打乱，再用求解器确认
        SortLogic last = null;
        for (int a = 0; a < 400; a++) {
            int steps = 8 + r.nextInt(40);
            SortLogic g = new SortLogic(cap, n);
            for (int i = 0; i < colors; i++) { for (int k = 0; k < cap; k++) g.t[i][k] = i; g.len[i] = cap; }
            for (int st = 0, done = 0; st < steps * 20 && done < steps; st++) {
                int j = r.nextInt(n), i = r.nextInt(n);
                if (i == j || g.len[j] == 0 || g.len[i] >= g.cap) continue;
                if (g.len[j] > 1 && g.t[j][g.len[j] - 2] != g.t[j][g.len[j] - 1]) continue;
                g.t[i][g.len[i]++] = g.t[j][--g.len[j]];
                done++;
            }
            if (g.solved()) continue;
            last = g;
            ArrayList<int[]> p = solve(g, 40000);
            if (p != null) { out[0] = p.size(); return g; }
        }
        out[0] = colors * 3;
        return last;
    }
}
