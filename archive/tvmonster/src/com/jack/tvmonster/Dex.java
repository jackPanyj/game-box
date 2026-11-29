package com.jack.tvmonster;

/**
 * 图鉴数据（纯 Java，不依赖 Android，方便单独测试）：24 只原创小怪物、30 个招式、5 种属性的克制环。
 *
 * 属性克制是一个圈，每种属性只克一种、只怕一种，其余都是普通效果：
 *   水 浇灭 火 → 火 烧到 花 → 花 的根 顶开 石 → 石 挡住 风 → 风 吹干 水
 * 克制 ×1.5，被克 ×0.67（小朋友友好，不会一下打得太狠）。
 */
final class Dex {
    private Dex() { }

    // ---------------------------------------------------------------- 属性
    static final int FLOWER = 0, WATER = 1, FIRE = 2, WIND = 3, STONE = 4, PLAIN = -1;
    static final String[] ELEM_NAME = {"花", "水", "火", "风", "石"};
    static final int[] ELEM_COLOR = {0xFF66BB6A, 0xFF42A5F5, 0xFFFF7043, 0xFF4DD0E1, 0xFFA1887F};
    /** BEATS[a] = a 克制的属性。 */
    static final int[] BEATS = {STONE, FIRE, FLOWER, WATER, WIND};

    static float mult(int atkElem, int defElem) {
        if (atkElem < 0 || defElem < 0) return 1f;
        if (BEATS[atkElem] == defElem) return 1.5f;
        if (BEATS[defElem] == atkElem) return 0.67f;
        return 1f;
    }

    // ---------------------------------------------------------------- 招式
    static final int FX_NONE = 0, FX_SLEEPY = 1, FX_DIZZY = 2, FX_HEAL = 3, FX_GUARD = 4, FX_POWER = 5;

    static final String[] MOVE_NAME = {
            "藤藤拍", "花瓣雨", "香香粉", "叶子转转", "森林大合唱",     // 0-4 花
            "泡泡吹", "浪花滚", "摇摇泡", "喷泉跳", "大海浪",           // 5-9 水
            "火花跳", "暖暖火球", "热乎乎", "小火圈", "太阳光芒",       // 10-14 火
            "呼呼风", "旋旋风", "摇篮风", "云朵垫", "大风车",           // 15-19 风
            "石子蹦", "滚滚石", "硬壳缩", "沙沙雾", "山谷回声",         // 20-24 石
            "撞一撞", "休息一下",                                     // 25-26 普通
    };
    static final int[] MOVE_ELEM = {
            0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 3, 3, 3, 3, 3, 4, 4, 4, 4, 4, PLAIN, PLAIN};
    static final int[] MOVE_POW = {
            40, 65, 0, 50, 80, 40, 65, 0, 50, 80, 40, 65, 0, 50, 80, 40, 55, 0, 0, 80, 40, 65, 0, 0, 80, 35, 0};
    static final int[] MOVE_ACC = {
            100, 95, 75, 100, 90, 100, 95, 75, 100, 90, 100, 95, 100, 100, 90, 100, 95, 75, 100, 90, 100, 95, 100, 75, 90, 100, 100};
    static final int[] MOVE_FX = {
            0, 0, FX_SLEEPY, FX_DIZZY, 0,
            0, 0, FX_DIZZY, FX_HEAL, 0,
            0, 0, FX_POWER, FX_DIZZY, 0,
            0, FX_DIZZY, FX_SLEEPY, FX_HEAL, 0,
            0, 0, FX_GUARD, FX_DIZZY, 0,
            0, FX_HEAL};
    /** 有伤害的招式附带效果的几率（百分比）；纯效果招式不看这个。 */
    static final int[] MOVE_FX_CHANCE = {
            0, 0, 0, 20, 0, 0, 0, 0, 100, 0, 0, 0, 0, 20, 0, 0, 30, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    // ---------------------------------------------------------------- 小怪物
    static final int BLOB = 0, CAT = 1, BIRD = 2, TURTLE = 3, FISH = 4, BEAN = 5, BUNNY = 6, CLOUD = 7, STAR = 8, SHROOM = 9;
    static final int N = 24;

    static final String[] NAME = {
            "芽芽", "叶叶", "花冠冠",
            "绒绒", "羽羽", "云翼翼",
            "圆石", "岩岩", "晶甲甲",
            "泡泡", "浪浪",
            "小烛", "炉炉",
            "暖暖", "烘烘",
            "露露", "雨雨",
            "菇菇", "大菇菇",
            "风铃铃", "贝贝", "砂砂", "蹦蹦岩", "星火火",
    };
    static final int[] ELEM = {
            0, 0, 0, 3, 3, 3, 4, 4, 4, 1, 1, 2, 2, 2, 2, 1, 1, 0, 0, 3, 1, 4, 4, 2};
    static final int[] SHAPE = {
            BLOB, CAT, CAT, BIRD, BIRD, BIRD, TURTLE, TURTLE, TURTLE, FISH, FISH, BEAN, BEAN,
            BUNNY, BUNNY, BLOB, CLOUD, SHROOM, SHROOM, CLOUD, TURTLE, BLOB, BUNNY, STAR};
    /** 进化阶段 1~3：越大画得越大、装饰越多。 */
    static final int[] STAGE = {
            1, 2, 3, 1, 2, 3, 1, 2, 3, 1, 2, 1, 2, 1, 2, 1, 2, 1, 2, 1, 1, 1, 1, 1};
    static final int[] COLOR = {
            0xFF9CCC65, 0xFF7CB342, 0xFF558B2F,
            0xFFB3E5FC, 0xFF81D4FA, 0xFF4FC3F7,
            0xFFBCAAA4, 0xFFA1887F, 0xFF8D6E63,
            0xFF4DD0E1, 0xFF26A69A,
            0xFFFFB74D, 0xFFFF8A65,
            0xFFFFCC80, 0xFFFFA726,
            0xFF90CAF9, 0xFF64B5F6,
            0xFFE57373, 0xFFEF5350,
            0xFFE1F5FE, 0xFFF8BBD0, 0xFFFFE0B2, 0xFF90A4AE, 0xFFFFD54F,
    };
    static final int[] BELLY = {
            0xFFF1F8E9, 0xFFDCEDC8, 0xFFC5E1A5,
            0xFFFFFFFF, 0xFFE1F5FE, 0xFFE1F5FE,
            0xFFEFEBE9, 0xFFD7CCC8, 0xFFBCAAA4,
            0xFFE0F7FA, 0xFFB2DFDB,
            0xFFFFF3E0, 0xFFFFE0B2,
            0xFFFFF8E1, 0xFFFFE0B2,
            0xFFE3F2FD, 0xFFE3F2FD,
            0xFFFFF8E1, 0xFFFFF3E0,
            0xFFFFFFFF, 0xFFFCE4EC, 0xFFFFF8E1, 0xFFECEFF1, 0xFFFFF9C4,
    };
    static final int[] B_HP = {
            45, 60, 80, 40, 55, 75, 50, 68, 90, 44, 68, 40, 70, 45, 66, 48, 72, 50, 78, 55, 55, 50, 60, 65};
    static final int[] B_ATK = {
            49, 62, 82, 45, 60, 80, 48, 62, 82, 45, 72, 55, 80, 50, 75, 42, 65, 45, 70, 55, 50, 52, 70, 75};
    static final int[] B_DEF = {
            49, 63, 83, 40, 52, 70, 60, 80, 100, 45, 65, 40, 62, 42, 60, 50, 72, 55, 82, 55, 70, 58, 65, 60};
    static final int[] B_SPD = {
            45, 60, 80, 56, 72, 95, 30, 40, 50, 55, 78, 50, 62, 60, 82, 45, 64, 35, 45, 65, 40, 45, 70, 85};
    /** 长大成什么（-1 = 不再长大）和在几级长大。 */
    static final int[] EVO_TO = {
            1, 2, -1, 4, 5, -1, 7, 8, -1, 10, -1, 12, -1, 14, -1, 16, -1, 18, -1, -1, -1, -1, -1, -1};
    static final int[] EVO_LV = {
            9, 17, 0, 9, 17, 0, 9, 17, 0, 13, 0, 13, 0, 13, 0, 13, 0, 13, 0, 0, 0, 0, 0, 0};
    static final int[][] MOVES = {
            {25, 0, 2, 3}, {0, 1, 2, 3}, {1, 2, 3, 4},
            {25, 15, 17, 16}, {15, 16, 17, 18}, {16, 17, 18, 19},
            {25, 20, 22, 23}, {20, 21, 22, 23}, {21, 22, 23, 24},
            {25, 5, 7, 6}, {5, 6, 7, 9},
            {25, 10, 12, 13}, {10, 11, 12, 14},
            {25, 10, 13, 11}, {11, 12, 13, 14},
            {25, 5, 8, 7}, {6, 7, 8, 9},
            {25, 0, 2, 26}, {1, 2, 26, 4},
            {15, 16, 17, 18}, {5, 6, 22, 7}, {25, 20, 23, 21}, {20, 21, 22, 24}, {10, 11, 12, 14},
    };
    static final String[] DESC = {
            "头顶一颗小嫩芽，晒晒太阳就开心。",
            "耳朵是两片叶子，跑起来沙沙响。",
            "戴着花朵王冠，走到哪里哪里开花。",
            "一团软软的绒毛，风一吹就飘起来。",
            "最喜欢在树梢上唱歌。",
            "张开翅膀能带起一阵凉凉的风。",
            "圆滚滚的小石头，喜欢晒背。",
            "背上的石头越长越大，很结实。",
            "背壳上长出了亮晶晶的水晶。",
            "整天吐泡泡，泡泡里有彩虹。",
            "尾巴一甩，就是一朵小浪花。",
            "头上的小火苗暖暖的，不烫手。",
            "肚子像个小火炉，冬天抱着很暖和。",
            "尾巴尖上有一点小火星。",
            "跑得飞快，身后留下一串暖风。",
            "像一颗露珠，早上最有精神。",
            "开心的时候会下一点点小雨。",
            "蘑菇帽子上有白色小点点。",
            "大大的蘑菇伞，下雨天可以躲在下面。",
            "身上挂着小铃铛，叮铃叮铃。",
            "住在粉色贝壳里，害羞时就躲进去。",
            "沙子做的小团子，喜欢打滚。",
            "两只石头耳朵，蹦一下地面就咚一声。",
            "很少见的小星星，晚上会发光。",
    };
    /** 3 只可以选的第一个伙伴。 */
    static final int[] STARTERS = {0, 3, 6};

    /** 这只小怪物在 lv 级时能用的招式（固定 4 个）。 */
    static int[] moves(int sp) { return MOVES[sp]; }
}
