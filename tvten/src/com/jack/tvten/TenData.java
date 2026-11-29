package com.jack.tvten;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/** 凑十和加减的出题（纯 Java，不依赖 Android，方便单独测试）。 */
final class TenData {
    static final int SEE = 0, ADD = 1, SUB = 2;

    /** SEE：a 个苹果，凑到 target 还差 ans 个；ADD：a + b = ans；SUB：a - b = ans。 */
    static final class Q {
        int type, a, b, target, ans;
        int key() { return type * 10000 + a * 100 + b * 3 + target; }
    }

    private static int rnd(Random r, int lo, int hi) { return lo + r.nextInt(hi - lo + 1); }

    /** level 0..6（宝宝模式 0..2）。 */
    static Q make(Random r, int level, boolean baby) {
        Q q = new Q();
        if (baby) {
            if (level == 0) { q.type = SEE; q.target = 5; q.a = rnd(r, 1, 4); }
            else if (level == 1) { q.type = SEE; q.target = 10; q.a = rnd(r, 5, 9); }
            else { q.type = ADD; q.a = rnd(r, 1, 3); q.b = rnd(r, 1, Math.min(3, 5 - q.a)); }
            finish(q);
            return q;
        }
        int lv = level;
        if (lv == 6) lv = rnd(r, 2, 5);
        switch (lv) {
            case 0: q.type = SEE; q.target = 5; q.a = rnd(r, 1, 4); break;
            case 1: q.type = SEE; q.target = 10; q.a = rnd(r, 1, 9); break;
            case 2: q.type = ADD; q.a = rnd(r, 1, 8); q.b = rnd(r, Math.max(1, 3 - q.a), 10 - q.a); break;
            case 3: q.type = SUB; q.a = rnd(r, 3, 10); q.b = rnd(r, 1, q.a - 1); break;
            case 4: {
                q.type = ADD;
                int x = rnd(r, 3, 9), y = rnd(r, Math.max(2, 11 - x), 20 - x);
                if (r.nextBoolean()) { q.a = x; q.b = y; } else { q.a = y; q.b = x; }
                break;
            }
            default: q.type = SUB; q.a = rnd(r, 11, 20); q.b = rnd(r, 2, 9); break;
        }
        finish(q);
        return q;
    }

    private static void finish(Q q) {
        if (q.type == SEE) q.ans = q.target - q.a;
        else if (q.type == ADD) q.ans = q.a + q.b;
        else q.ans = q.a - q.b;
    }

    /** n 个互不相同的正整数选项，其中一个是 ans；干扰项尽量靠近答案（差 1、2、3）。 */
    static int[] options(Random r, int ans, int n, int hi) {
        ArrayList<Integer> cand = new ArrayList<>();
        int[] ds = {1, -1, 2, -2, 3, -3};
        for (int d : ds) {
            int v = ans + d;
            if (v >= 1 && v <= Math.max(hi, ans + 3) && !cand.contains(v)) cand.add(v);
        }
        Collections.shuffle(cand, r);
        // 近的优先：先放差 1 的，再放差 2、3 的（各自内部随机）
        ArrayList<Integer> out = new ArrayList<>();
        out.add(ans);
        for (int d = 1; d <= 3 && out.size() < n; d++)
            for (int v : cand) if (Math.abs(v - ans) == d && out.size() < n && !out.contains(v)) out.add(v);
        int extra = ans + 4;
        while (out.size() < n) { if (!out.contains(extra)) out.add(extra); extra++; }
        Collections.shuffle(out, r);
        int[] res = new int[n];
        for (int i = 0; i < n; i++) res[i] = out.get(i);
        return res;
    }
}
