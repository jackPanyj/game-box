package com.jack.tvfood;

import java.util.Random;

/** 健康小餐桌的题库和出题逻辑（纯 Java，不依赖安卓，方便单独测试）。 */
final class Data {
    private Data() { }

    static final String[] CN = {"苹果", "香蕉", "橙子", "葡萄", "草莓", "西瓜", "梨", "樱桃", "柠檬", "桃子", "菠萝",
            "胡萝卜", "西兰花", "黄瓜", "茄子", "南瓜", "蘑菇", "白菜", "洋葱",
            "鸡蛋", "牛奶", "奶酪", "鱼", "鸡腿", "牛排", "虾", "酸奶",
            "米饭", "面条", "面包", "饺子", "馒头", "玉米",
            "糖果", "棒棒糖", "蛋糕", "冰淇淋", "甜甜圈", "巧克力", "饼干", "汽水", "薯片"};
    static final String[] EN = {"apple", "banana", "orange", "grape", "strawberry", "watermelon", "pear", "cherry", "lemon", "peach", "pineapple",
            "carrot", "broccoli", "cucumber", "eggplant", "pumpkin", "mushroom", "cabbage", "onion",
            "egg", "milk", "cheese", "fish", "chicken leg", "steak", "shrimp", "yogurt",
            "rice", "noodles", "bread", "dumpling", "steamed bun", "corn",
            "candy", "lollipop", "cake", "ice cream", "donut", "chocolate", "cookie", "soda", "chips"};
    static final int FOODS = 42;
    static final int[] CAT_FROM = {0, 11, 19, 27, 33}, CAT_TO = {10, 18, 26, 32, 41};
    static final String[] CAT_NAME = {"水果", "蔬菜", "肉蛋奶", "主食", "零食"};
    static final int[] CAT_COLOR = {0xFFEF5350, 0xFF66BB6A, 0xFFFFA726, 0xFFD7A86E, 0xFFAB47BC};
    static final int[] CAT_ICON = {Things.APPLE, Things.CARROT, Things.EGG, Things.BREAD, Things.CANDY};
    static final int BEAR = 5;   // 「小熊的嘴」：收所有健康食物
    static final int[][] LV_BASKETS = {{0, 1}, {2, 3}, {BEAR, 4}, {0, 1, 2, 3}, {0, 1, 2, 3, 4}};
    static final int[][] LV_POOL = {{0, 1}, {2, 3}, {0, 1, 2, 3, 4}, {0, 1, 2, 3}, {0, 1, 2, 3, 4}};
    static final String[] LV_NAME = {"水果·蔬菜", "肉蛋奶·主食", "吃什么好", "四大类", "全部分类"};
    static final int[] LV_ICON = {Things.APPLE, Things.EGG, Things.LOLLI, Things.CARROT, Things.CAKE};
    static final int[] BABY_LEVELS = {0, 2, 1};


    static int catOf(int id) {
        for (int c = 4; c >= 0; c--) if (id >= CAT_FROM[c]) return c;
        return 0;
    }

    /** 篮子 kind 收不收 cat 类的食物：小熊的嘴收所有健康食物（除零食）。 */
    static boolean accepts(int kind, int cat) { return kind == BEAR ? cat != 4 : kind == cat; }

    /** 一关 n 个食物：按关的食物类别随机抽，一关内不重复；「吃什么好」关里零食占大约一半。 */
    static void pick(int lv, int n, Random r, int[] out) {
        int[] pool = LV_POOL[lv];
        for (int i = 0; i < n; i++) {
            int id, guard = 0;
            boolean dup;
            do {
                int cat;
                if (lv == 2) cat = r.nextFloat() < 0.45f ? 4 : r.nextInt(4);
                else cat = pool[r.nextInt(pool.length)];
                id = CAT_FROM[cat] + r.nextInt(CAT_TO[cat] - CAT_FROM[cat] + 1);
                dup = false;
                for (int j = 0; j < i; j++) if (out[j] == id) dup = true;
            } while (dup && ++guard < 200);
            out[i] = id;
        }
    }
}
