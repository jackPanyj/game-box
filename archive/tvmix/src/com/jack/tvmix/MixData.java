package com.jack.tvmix;

/**
 * 颜色魔法的题库和调色规则（纯 Java，不依赖 Android，方便单独测试）。
 * 按颜料（美术课）的方式混色，不是光的混色：
 * 红+黄=橙，黄+蓝=绿，红+蓝=紫，红+白=粉，蓝+白=浅蓝，黄+白=浅黄，黑+白=灰，红+黄+蓝=棕（三种颜料都混进去会变得暗暗的）。
 */
final class MixData {
    private MixData() {}

    // 颜料：红 黄 蓝 白 黑，位掩码 1 2 4 8 16
    static final int R = 1, Y = 2, B = 4, W = 8, K = 16;
    static final String[] BOTTLE_NAME = {"红", "黄", "蓝", "白", "黑"};
    static final int[] BOTTLE_COLOR = {0xFFE53935, 0xFFFDD835, 0xFF1E88E5, 0xFFF5F5F5, 0xFF37474F};

    /** 目标颜色：名字、颜色、配方（颜料掩码）。 */
    static final String[] T_NAME = {"红色", "黄色", "蓝色", "橙色", "绿色", "紫色", "粉色", "浅蓝色", "浅黄色", "灰色", "棕色"};
    static final int[] T_COLOR = {0xFFE53935, 0xFFFDD835, 0xFF1E88E5, 0xFFFB8C00, 0xFF43A047, 0xFF8E24AA,
            0xFFF48FB1, 0xFF81D4FA, 0xFFFFF59D, 0xFF9E9E9E, 0xFF795548};
    static final int[] T_MASK = {R, Y, B, R | Y, Y | B, R | B, R | W, B | W, Y | W, K | W, R | Y | B};

    /** 每个章节的目标池（下标指向上面的表）和用到的颜料。 */
    static final int[][] CH_TARGETS = {{0, 1, 2}, {3, 4, 5}, {6, 7, 8, 3, 4}, {9, 10, 6, 7, 5}};
    static final int[] CH_BOTTLES = {R | Y | B, R | Y | B, R | Y | B | W, R | Y | B | W | K};
    static final int[] CH_ROUND = {6, 6, 8, 8};

    /** 冷暖色：名字、颜色、是不是暖色。（紫色、棕色算中性，不出题） */
    static final String[] WC_NAME = {"红色", "橙色", "黄色", "粉色", "蓝色", "绿色", "浅蓝色", "青色"};
    static final int[] WC_COLOR = {0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFFF48FB1, 0xFF1E88E5, 0xFF43A047, 0xFF81D4FA, 0xFF00ACC1};
    static final boolean[] WC_WARM = {true, true, true, true, false, false, false, false};

    /** 彩虹七色，从外到内：红橙黄绿青蓝紫。 */
    static final String[] RB_NAME = {"红", "橙", "黄", "绿", "青", "蓝", "紫"};
    static final int[] RB_COLOR = {0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA};

    /** 混出来的液体是什么颜色：认识的配方用标准色，别的就按各颜料平均着色（颜色看起来就是“脏脏的”）。 */
    static int colorOf(int mask) {
        for (int i = 0; i < T_MASK.length; i++) if (T_MASK[i] == mask) return T_COLOR[i];
        int r = 0, g = 0, b = 0, n = 0;
        for (int i = 0; i < 5; i++) if ((mask & (1 << i)) != 0) {
            int c = BOTTLE_COLOR[i];
            r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; n++;
        }
        if (n == 0) return 0xFFB3E5FC;
        return 0xFF000000 | (r / n << 16) | (g / n << 8) | (b / n);
    }

    static int bits(int mask) { return Integer.bitCount(mask); }

    /** 从池子里抽 n 道题：一轮一轮洗牌，相邻两题不一样。 */
    static int[] sequence(int[] pool, int n, java.util.Random rnd, int avoidFirst) {
        int[] out = new int[n];
        int[] bag = new int[pool.length];
        int cnt = 0, prev = avoidFirst;
        for (int i = 0; i < n; i++) {
            if (cnt == 0) {
                System.arraycopy(pool, 0, bag, 0, pool.length);
                for (int k = bag.length - 1; k > 0; k--) { int j = rnd.nextInt(k + 1); int t = bag[k]; bag[k] = bag[j]; bag[j] = t; }
                cnt = bag.length;
                if (cnt > 1 && bag[cnt - 1] == prev) { int t = bag[0]; bag[0] = bag[cnt - 1]; bag[cnt - 1] = t; }
            }
            out[i] = bag[--cnt];
            prev = out[i];
        }
        return out;
    }
}
