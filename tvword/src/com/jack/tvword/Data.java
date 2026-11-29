package com.jack.tvword;

import java.util.Random;

/** 单词乐园的题库和出题逻辑（纯 Java，不依赖安卓，方便单独测试）。 */
final class Data {
    private Data() { }

    static final String[] CH_NAME = {"动物", "水果", "颜色", "数字", "身体", "家里"};
    static final String[][] WORDS = {
            {"cat", "dog", "rabbit", "bear", "fish", "bird", "duck", "pig", "cow", "sheep", "horse", "elephant"},
            {"apple", "banana", "orange", "grape", "strawberry", "watermelon", "pear", "cherry", "lemon", "peach", "pineapple"},
            {"red", "blue", "yellow", "green", "orange", "purple", "pink", "brown", "black", "white", "gray"},
            {"one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"},
            {"eye", "ear", "nose", "mouth", "hand", "foot", "head", "hair", "tooth", "leg", "arm"},
            {"bed", "chair", "table", "door", "window", "lamp", "cup", "book", "clock", "sofa", "bowl", "key"}};
    /** 每个词配的小图：动物 / 东西用 id，颜色用色值，数字用 1～10。 */
    static final int[][] ART = {
            {Beasts.CAT, Beasts.DOG, Beasts.RABBIT, Beasts.BEAR, Beasts.FISH, Beasts.BIRD, Beasts.DUCK, Beasts.PIG, Beasts.COW, Beasts.SHEEP, Beasts.HORSE, Beasts.ELEPHANT},
            {Things.APPLE, Things.BANANA, Things.ORANGE, Things.GRAPE, Things.STRAW, Things.MELON, Things.PEAR, Things.CHERRY, Things.LEMON, Things.PEACH, Things.PINEAPPLE},
            {0xFFEF5350, 0xFF42A5F5, 0xFFFFEB3B, 0xFF66BB6A, 0xFFFF9800, 0xFFAB47BC, 0xFFF48FB1, 0xFF8D6E63, 0xFF263238, 0xFFFFFFFF, 0xFF9E9E9E},
            {1, 2, 3, 4, 5, 6, 7, 8, 9, 10},
            {Things.EYE, Things.EAR, Things.NOSE, Things.MOUTH, Things.HAND, Things.FOOT, Things.HEAD, Things.HAIR, Things.TOOTH, Things.LEG, Things.ARM},
            {Things.BED, Things.CHAIR, Things.TABLE, Things.DOOR, Things.WINDOW, Things.LAMP, Things.CUP, Things.BOOK, Things.CLOCK, Things.SOFA, Things.BOWL, Things.KEY}};

    /** 整章的词洗牌，第一个不是 avoidFirst。 */
    static int[] bag(int ch, int avoidFirst, Random r) {
        int n = WORDS[ch].length;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) b[i] = i;
        for (int i = n - 1; i > 0; i--) { int j = r.nextInt(i + 1); int t = b[i]; b[i] = b[j]; b[j] = t; }
        if (b[0] == avoidFirst && n > 1) { int t = b[0]; b[0] = b[n - 1]; b[n - 1] = t; }
        return b;
    }

    /** 气球上的词：对的 cur 一个 + 其余互不相同的别的词，位置随机。 */
    static void balloons(int ch, int cur, int nBal, Random r, int[] out) {
        int n = WORDS[ch].length;
        out[0] = cur;
        for (int i = 1; i < nBal; i++) {
            int w;
            boolean dup;
            do {
                w = r.nextInt(n);
                dup = false;
                for (int j = 0; j < i; j++) if (out[j] == w) dup = true;
            } while (dup);
            out[i] = w;
        }
        for (int i = nBal - 1; i > 0; i--) { int j = r.nextInt(i + 1); int t = out[i]; out[i] = out[j]; out[j] = t; }
    }
}
