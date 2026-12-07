package com.jack.tvanimal;

import java.util.Random;

/** 动物朋友的题库和出题逻辑（纯 Java，不依赖安卓，方便单独测试）。 */
final class Data {
    private Data() { }

    static final int Z_POND = 0, Z_SKY = 1, Z_FOREST = 2, Z_FARM = 3, Z_GROUND = 4, Z_GRASS = 5, Z_MEAT = 6;
    /** 关卡玩法：送回家 / 动物影子 / 物品影子 / 找影子（彩色找黑影）/ 躲猫猫。 */
    static final int K_HOME = 0, K_SHADOW = 1, K_THING = 2, K_FIND = 3, K_PEEK = 4;
    static final String[] LV_NAME = {"水里·天上", "四个家", "会飞吗", "吃什么", "谁的影子", "影子大挑战",
            "水果蔬菜影子", "家里东西影子", "找影子", "躲猫猫"};
    static final int[] LV_KIND = {K_HOME, K_HOME, K_HOME, K_HOME, K_SHADOW, K_SHADOW, K_THING, K_THING, K_FIND, K_PEEK};
    /** 关卡图标：K_THING 关是 Things 的 id，其余是 Beasts 的 id。 */
    static final int[] LV_ICON = {Beasts.FISH, Beasts.PIG, Beasts.BIRD, Beasts.ELEPHANT, Beasts.OWL, Beasts.GIRAFFE,
            Things.APPLE, Things.LAMP, Beasts.PANDA, Beasts.TIGER};
    static final int[] BABY_LEVELS = {0, 2, 4, 6, 9};

    // ---------- 影子类关卡的题库

    static final int[] ALL_BEASTS = range(0, Beasts.N - 1);
    /** 水果 0～10 + 蔬菜 11～18。 */
    static final int[] FRUIT_VEG = range(Things.APPLE, Things.ONION);
    /** 家里的东西 53～64。 */
    static final int[] HOME_THINGS = range(Things.BED, Things.KEY);

    /**
     * 动物的“轮廓类别”：同一类的剪影长得像（比如马和斑马、猪和河马），
     * 出选项时尽量不把同类放在一起，保证影子一眼能分出来。
     */
    static final int[] BEAST_SHAPE = {
            0, 0, 1, 2, 0, 2, 3, 4,          // 猫 狗 兔 熊 狐狸 老鼠 小鸡 青蛙
            5, 3, 3, 6, 7, 6, 7, 8,          // 鱼 鸟 鸭 猪 牛 羊 马 大象
            9, 10, 11, 12, 13, 14, 14, 5,    // 长颈鹿 猴 狮子 乌龟 蛇 蝴蝶 蜜蜂 鲸鱼
            15, 15,                          // 企鹅 猫头鹰
            6, 16, 7, 6, 17, 18};            // 熊猫 老虎 斑马 河马 鳄鱼 刺猬
    /** 物品的轮廓类别（只有水果蔬菜和家里东西会出影子题，其余给各自独立的类）。 */
    static final int[] THING_SHAPE = thingShapes();

    /** 躲猫猫露哪儿：P_TOP 草丛上露出头顶 / P_HEAD 树后探出脑袋 / P_TAIL 树后露出尾巴。 */
    static final int P_TOP = 1, P_HEAD = 2, P_TAIL = 4;
    static final int[] PEEK_MASK = {
            3, 3, 3, 3, 3, 3, 3, 3,          // Critter 都是正脸：头顶或半张脸
            6, 7, 7, 7, 7, 3, 7, 3,          // 鱼 鸟 鸭 猪 牛 羊 马 大象
            3, 3, 7, 6, 2, 1, 3, 7,          // 长颈鹿 猴 狮子 乌龟 蛇 蝴蝶 蜜蜂 鲸鱼
            3, 3,                            // 企鹅 猫头鹰
            3, 7, 7, 3, 6, 3};               // 熊猫 老虎 斑马 河马 鳄鱼 刺猬

    static int[] range(int a, int b) {
        int[] r = new int[b - a + 1];
        for (int i = 0; i < r.length; i++) r[i] = a + i;
        return r;
    }

    private static int[] thingShapes() {
        int[] k = new int[Things.N];
        for (int i = 0; i < k.length; i++) k[i] = 100 + i;
        // 圆滚滚的放一类
        int[] round = {Things.APPLE, Things.ORANGE, Things.LEMON, Things.PEACH, Things.PUMPKIN, Things.CABBAGE, Things.ONION};
        for (int id : round) k[id] = 0;
        k[Things.BANANA] = 1; k[Things.CUCUMBER] = 1;
        k[Things.PEAR] = 2; k[Things.EGGPLANT] = 2;
        k[Things.BROCCOLI] = 3; k[Things.MUSHROOM] = 3;
        k[Things.CABBAGE] = 3;   // 插画里的白菜是竖着的大白菜（上面一蓬叶子），影子和西兰花、蘑菇像，别放一起
        k[Things.STRAW] = 4; k[Things.CARROT] = 4;
        k[Things.BED] = 20; k[Things.SOFA] = 20;
        k[Things.DOOR] = 21; k[Things.WINDOW] = 21; k[Things.BOOK] = 21;
        k[Things.CHAIR] = 22; k[Things.TABLE] = 22;
        k[Things.CUP] = 23; k[Things.BOWL] = 23;
        return k;
    }

    /** 每关的题库。 */
    static int[] pool(int lv) {
        switch (LV_KIND[lv]) {
            case K_THING: return lv == 6 ? FRUIT_VEG : HOME_THINGS;
            default: return ALL_BEASTS;
        }
    }

    static int[] shapes(int lv) { return LV_KIND[lv] == K_THING ? THING_SHAPE : BEAST_SHAPE; }
    /** 每关的家。 */
    static final int[][] HOMES = {{Z_POND, Z_SKY}, {Z_FOREST, Z_SKY, Z_POND, Z_FARM}, {Z_SKY, Z_GROUND}, {Z_GRASS, Z_MEAT}};
    /** 每关每个家里住的动物（出题就从这里抽，所以答案一定对）。 */
    static final int[][][] WHO = {
            {{Beasts.FISH, Beasts.WHALE, Beasts.FROG, Beasts.TURTLE}, {Beasts.BIRD, Beasts.BUTTERFLY, Beasts.BEE, Beasts.OWL}},
            {{Beasts.BEAR, Beasts.FOX, Beasts.MONKEY, Beasts.SNAKE}, {Beasts.BIRD, Beasts.BUTTERFLY, Beasts.BEE, Beasts.OWL},
                    {Beasts.FISH, Beasts.WHALE, Beasts.FROG, Beasts.TURTLE}, {Beasts.COW, Beasts.PIG, Beasts.SHEEP, Beasts.HORSE, Beasts.CHICK, Beasts.DUCK}},
            {{Beasts.BIRD, Beasts.BUTTERFLY, Beasts.BEE, Beasts.OWL},
                    {Beasts.CAT, Beasts.DOG, Beasts.RABBIT, Beasts.PIG, Beasts.COW, Beasts.HORSE, Beasts.ELEPHANT, Beasts.GIRAFFE, Beasts.PENGUIN, Beasts.LION, Beasts.MONKEY, Beasts.FISH}},
            {{Beasts.RABBIT, Beasts.COW, Beasts.SHEEP, Beasts.HORSE, Beasts.ELEPHANT, Beasts.GIRAFFE, Beasts.ZEBRA, Beasts.HIPPO},
                    {Beasts.LION, Beasts.CAT, Beasts.SNAKE, Beasts.OWL, Beasts.TIGER, Beasts.CROC}}};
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

    private static void shuffle(int[] a, int len, Random r) {
        for (int i = len - 1; i > 0; i--) { int j = r.nextInt(i + 1); int t = a[i]; a[i] = a[j]; a[j] = t; }
    }

    /** 影子类关卡：从题库 pool 里抽 n 个互不相同的（题库不够时循环补齐）。 */
    static void shadowList(int[] pool, int n, Random r, int[] out) {
        int[] all = pool.clone();
        shuffle(all, all.length, r);
        for (int i = 0; i < n; i++) out[i] = all[i % all.length];
    }

    /**
     * 选项：cur 一个 + 题库里别的（互不相同），随机排列。返回 cur 的位置。
     * shape 是轮廓类别：先挑和已有选项都不同类的，挑不够再放宽到“和答案不同类”，最后才随便挑。
     */
    static int options(int cur, int[] pool, int[] shape, int nOpt, Random r, int[] opt) {
        int[] sh = pool.clone();
        shuffle(sh, sh.length, r);
        opt[0] = cur;
        int k = 1;
        for (int pass = 0; pass < 3 && k < nOpt; pass++) {
            for (int i = 0; i < sh.length && k < nOpt; i++) {
                int w = sh[i];
                boolean bad = false;
                for (int j = 0; j < k; j++) {
                    if (opt[j] == w) bad = true;
                    else if (pass == 0 && shape[opt[j]] == shape[w]) bad = true;
                }
                if (pass == 1 && shape[w] == shape[cur]) bad = true;
                if (!bad) opt[k++] = w;
            }
        }
        shuffle(opt, nOpt, r);
        for (int i = 0; i < nOpt; i++) if (opt[i] == cur) return i;
        return 0;
    }

    /** 躲猫猫：这只动物这次露哪儿（宝宝模式不考尾巴）。 */
    static int peekVariant(int id, boolean baby, Random r) {
        int m = PEEK_MASK[id];
        if (baby && m != P_TAIL) m &= ~P_TAIL;
        if (m == 0) m = P_HEAD;
        int cnt = Integer.bitCount(m), pick = r.nextInt(cnt);
        for (int b = 1; b <= 4; b <<= 1) {
            if ((m & b) != 0) { if (pick == 0) return b; pick--; }
        }
        return P_HEAD;
    }
}
