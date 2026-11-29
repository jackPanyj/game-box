package com.jack.tvtimes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/** 乘法口诀的数据和出题（纯 Java，不依赖 Android，方便单独测试）。 */
final class TimesData {
    static final String D = "一二三四五六七八九";

    /** 1~99 的中文数字，口诀里怎么读就怎么写：十二、二十、二十四…… */
    static String cnNum(int n) {
        if (n < 10) return String.valueOf(D.charAt(n - 1));
        if (n < 20) return "十" + (n > 10 ? String.valueOf(D.charAt(n - 11)) : "");
        return D.charAt(n / 10 - 1) + "十" + (n % 10 != 0 ? String.valueOf(D.charAt(n % 10 - 1)) : "");
    }

    /** 口诀里积的读法：10 读作“一十”（二五一十），其余照常。 */
    static String productWord(int p) { return p == 10 ? "一十" : cnNum(p); }

    /** 口诀整句，小的数在前：二三得六、三四十二、九九八十一。 */
    static String kou(int a, int b) {
        if (a > b) { int t = a; a = b; b = t; }
        int p = a * b;
        return D.charAt(a - 1) + "" + D.charAt(b - 1) + (p < 10 ? "得" + D.charAt(p - 1) : productWord(p));
    }

    /** 选项：n 个互不相同的数，其中一个是 a*b。rhyme 时干扰项和答案同“长短”（一位数配一位数）。 */
    static int[] options(Random r, int a, int b, int n, boolean rhyme) {
        int ans = a * b;
        ArrayList<Integer> cand = new ArrayList<>();
        if (rhyme) {
            ArrayList<Integer> all = new ArrayList<>();
            for (int i = 2; i <= 9; i++) for (int j = i; j <= 9; j++) {
                int p = i * j;
                if (p != ans && (p < 10) == (ans < 10) && !all.contains(p)) all.add(p);
            }
            final int fa = ans;
            Collections.shuffle(all, r);
            Collections.sort(all, new java.util.Comparator<Integer>() {
                public int compare(Integer x, Integer y) { return Math.abs(x - fa) - Math.abs(y - fa); }
            });
            // 在最近的 6 个里随机挑
            ArrayList<Integer> near = new ArrayList<>(all.subList(0, Math.min(all.size(), Math.max(n + 2, 6))));
            Collections.shuffle(near, r);
            cand = near;
        } else {
            int[] ds = {1, -1, 2, -2, a, -a, b, -b, a + b - ans, 10, -10, 3, -3};
            for (int d : ds) {
                int v = ans + d;
                if (v > 0 && v != ans && v <= 90 && !cand.contains(v)) cand.add(v);
            }
            Collections.shuffle(cand, r);
        }
        ArrayList<Integer> out = new ArrayList<>();
        out.add(ans);
        for (int v : cand) { if (out.size() >= n) break; if (!out.contains(v)) out.add(v); }
        int extra = ans + 4;
        while (out.size() < n) { if (!out.contains(extra)) out.add(extra); extra++; }
        Collections.shuffle(out, r);
        int[] res = new int[n];
        for (int i = 0; i < n; i++) res[i] = out.get(i);
        return res;
    }
}
