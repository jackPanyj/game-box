package com.jack.tvcompare;

import java.util.Random;

/** 比一比的题库和出题规则（纯 Java，不依赖 Android，方便单独测试）。 */
final class CompareData {
    static final int SIZE = 0, COUNT = 1, LEN = 2, HEIGHT = 3, WEIGHT = 4, DIST = 5, POS = 6, NUM = 7;
    /** 章节 → 题型；8 是大挑战（随机混合）。 */
    static final int MIXED = 8;

    // 大小：同一种东西的两个大小（emoji 都是 Android 9 就有的老 emoji）
    static final String[] SIZE_ITEMS = {"🍎", "🍉", "🏠", "🌳", "⚽", "🐱", "🐻", "🚗", "🎈", "🍓", "🍊", "🐶"};
    // 多少：数得清的小东西
    static final String[] COUNT_ITEMS = {"🍎", "🐥", "⭐", "🎈", "🐟", "🌸", "🍓", "🐞", "🍊", "🐝"};

    // 轻重：{emoji, 中文名, 大约的质量（千克）}。两两比的时候至少差 6 倍，一看就知道谁重。
    static final String[] W_EMOJI = {"🐘", "🐴", "🐄", "🐷", "🐶", "🐱", "🐰", "🐭", "🐤", "🍉", "🍎", "🍓", "🎈", "🚗", "🐻", "🏀", "📖"};
    static final String[] W_NAME = {"大象", "小马", "奶牛", "小猪", "小狗", "小猫", "小兔", "小老鼠", "小鸡", "西瓜", "苹果", "草莓", "气球", "汽车", "大熊", "篮球", "书"};
    static final float[] W_KG = {4000, 400, 600, 100, 15, 4, 2, 0.03f, 0.05f, 5, 0.2f, 0.02f, 0.003f, 1500, 250, 0.6f, 0.5f};

    // 远近：同一种东西摆在不同远近
    static final String[] DIST_ITEMS = {"🌳", "🏠", "🚗", "⛺", "🌻"};

    // 前后左右：八种小动物
    static final String[] A_NAME = {"小猫", "小熊", "小兔", "小狗", "小狐狸", "小老鼠", "小鸡", "青蛙"};

    /** 题型对应的“更…”：{大的字, 小的字}。 */
    static final String[][] ADJ = {
            {"大", "小"}, {"多", "少"}, {"长", "短"}, {"高", "矮"}, {"重", "轻"}, {"远", "近"}};

    static int rnd(Random r, int lo, int hi) { return lo + r.nextInt(hi - lo + 1); }

    /** 这一章这一题是什么题型。 */
    static int typeFor(Random r, int level, boolean baby) {
        if (baby) return level == 0 ? SIZE : level == 1 ? COUNT : LEN;
        switch (level) {
            case 0: return SIZE;
            case 1: return COUNT;
            case 2: return LEN;
            case 3: return HEIGHT;
            case 4: return WEIGHT;
            case 5: return DIST;
            case 6: return POS;
            case 7: return NUM;
            default: return r.nextInt(8);
        }
    }

    /** 轻重题：随机挑两样，质量至少差 minRatio 倍，返回 {i, j}（i 在左，j 在右）。 */
    static int[] weightPair(Random r, float minRatio) {
        for (int t = 0; t < 500; t++) {
            int i = r.nextInt(W_KG.length), j = r.nextInt(W_KG.length);
            if (i == j) continue;
            float hi = Math.max(W_KG[i], W_KG[j]), lo = Math.min(W_KG[i], W_KG[j]);
            if (hi / lo >= minRatio) return new int[]{i, j};
        }
        return new int[]{0, 7};   // 大象和老鼠，永远成立
    }

    /** 数字比大小：返回 {左, 右}。maxN 是最大的数；约 20% 的题两边一样大。 */
    static int[] numPair(Random r, int maxN) {
        int a = rnd(r, 1, maxN);
        int b = r.nextInt(5) == 0 ? a : rnd(r, 1, maxN);
        return new int[]{a, b};
    }

    /** 符号：0 是 <，1 是 =，2 是 >。 */
    static int symbol(int a, int b) { return a < b ? 0 : a == b ? 1 : 2; }
}
