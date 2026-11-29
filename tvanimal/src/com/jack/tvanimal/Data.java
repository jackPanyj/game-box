package com.jack.tvanimal;

import java.util.Random;

/** 动物朋友的题库和出题逻辑（纯 Java，不依赖安卓，方便单独测试）。 */
final class Data {
    private Data() { }

    static final int Z_POND = 0, Z_SKY = 1, Z_FOREST = 2, Z_FARM = 3, Z_GROUND = 4, Z_GRASS = 5, Z_MEAT = 6;
    static final String[] LV_NAME = {"水里·天上", "四个家", "会飞吗", "吃什么", "谁的影子", "影子大挑战"};
    static final int[] LV_ICON = {Beasts.FISH, Beasts.PIG, Beasts.BIRD, Beasts.ELEPHANT, Beasts.OWL, Beasts.GIRAFFE};
    static final int[] BABY_LEVELS = {0, 2, 4};
    /** 每关的家。 */
    static final int[][] HOMES = {{Z_POND, Z_SKY}, {Z_FOREST, Z_SKY, Z_POND, Z_FARM}, {Z_SKY, Z_GROUND}, {Z_GRASS, Z_MEAT}};
    /** 每关每个家里住的动物（出题就从这里抽，所以答案一定对）。 */
    static final int[][][] WHO = {
            {{Beasts.FISH, Beasts.WHALE, Beasts.FROG, Beasts.TURTLE}, {Beasts.BIRD, Beasts.BUTTERFLY, Beasts.BEE, Beasts.OWL}},
            {{Beasts.BEAR, Beasts.FOX, Beasts.MONKEY, Beasts.SNAKE}, {Beasts.BIRD, Beasts.BUTTERFLY, Beasts.BEE, Beasts.OWL},
                    {Beasts.FISH, Beasts.WHALE, Beasts.FROG, Beasts.TURTLE}, {Beasts.COW, Beasts.PIG, Beasts.SHEEP, Beasts.HORSE, Beasts.CHICK, Beasts.DUCK}},
            {{Beasts.BIRD, Beasts.BUTTERFLY, Beasts.BEE, Beasts.OWL},
                    {Beasts.CAT, Beasts.DOG, Beasts.RABBIT, Beasts.PIG, Beasts.COW, Beasts.HORSE, Beasts.ELEPHANT, Beasts.GIRAFFE, Beasts.PENGUIN, Beasts.LION, Beasts.MONKEY, Beasts.FISH}},
            {{Beasts.RABBIT, Beasts.COW, Beasts.SHEEP, Beasts.HORSE, Beasts.ELEPHANT, Beasts.GIRAFFE}, {Beasts.LION, Beasts.CAT, Beasts.SNAKE, Beasts.OWL}}};
    static final String[] ZONE_NAME = {"水里", "天上", "森林", "农场", "地上", "吃草", "吃肉"};
    static final String[] ZONE_SENT = {"住在水里", "在天上飞", "住在森林里", "住在农场里", "不会飞", "吃草", "吃肉"};


    /**
     * 「送回家」关：每个家轮流抽一只，一关内不重复，再洗牌。
     * outA 是动物，outZ 是它该去的家（在 HOMES[lv] 里的序号）。返回实际题数。
     */
    static int pickZoned(int lv, int n, Random r, int[] outA, int[] outZ) {
        int nH = HOMES[lv].length;
        int[][] sh = new int[nH][];
        for (int h = 0; h < nH; h++) {
            sh[h] = WHO[lv][h].clone();
            for (int i = sh[h].length - 1; i > 0; i--) { int j = r.nextInt(i + 1); int t = sh[h][i]; sh[h][i] = sh[h][j]; sh[h][j] = t; }
        }
        int cnt = 0, round = 0;
        int[] a = new int[32], z = new int[32];
        while (cnt < n && round < 16) {
            for (int h = 0; h < nH && cnt < n; h++) {
                if (round < sh[h].length) { a[cnt] = sh[h][round]; z[cnt] = h; cnt++; }
            }
            round++;
        }
        for (int i = cnt - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
            t = z[i]; z[i] = z[j]; z[j] = t;
        }
        System.arraycopy(a, 0, outA, 0, cnt);
        System.arraycopy(z, 0, outZ, 0, cnt);
        return cnt;
    }

    /** 「谁的影子」关：n 个互不相同的动物。 */
    static void shadowList(int n, Random r, int[] out) {
        int[] all = new int[Beasts.N];
        for (int i = 0; i < all.length; i++) all[i] = i;
        for (int i = all.length - 1; i > 0; i--) { int j = r.nextInt(i + 1); int t = all[i]; all[i] = all[j]; all[j] = t; }
        System.arraycopy(all, 0, out, 0, n);
    }

    /** 选项：cur 一个 + 别的动物（互不相同），随机排列。返回 cur 的位置。 */
    static int options(int cur, int nOpt, Random r, int[] opt) {
        opt[0] = cur;
        for (int i = 1; i < nOpt; i++) {
            int w;
            boolean dup;
            do {
                w = r.nextInt(Beasts.N);
                dup = false;
                for (int j = 0; j < i; j++) if (opt[j] == w) dup = true;
            } while (dup);
            opt[i] = w;
        }
        for (int i = nOpt - 1; i > 0; i--) { int j = r.nextInt(i + 1); int t = opt[i]; opt[i] = opt[j]; opt[j] = t; }
        for (int i = 0; i < nOpt; i++) if (opt[i] == cur) return i;
        return 0;
    }
}
