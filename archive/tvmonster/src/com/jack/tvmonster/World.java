package com.jack.tvmonster;

/**
 * 地图、出入口、小朋友们和野生小怪物的分布（纯 Java）。
 *
 * 图块：. 空地  , 高草丛（会遇到野生小怪物）  = 小路  f 小花  T 树  # 石头  ~ 水  H 房子
 *       Y 治愈大树  P 节日舞台  w 出入口  1/2/3 栅栏（要先拿到这么多枚徽章才能通过）
 */
final class World {
    private World() { }

    static final int TOWN = 0, MEADOW = 1, LAKE = 2, VALLEY = 3, FESTIVAL = 4;
    static final String[] AREA_NAME = {"暖阳镇", "花草小径", "清水湖边", "石头山谷", "节日广场"};

    static final String[][] MAPS = {
            {   // 0 暖阳镇
                    "TTTTTTTTTTTwTTTTTTTTTTTT",
                    "TfffT.....T3T.....TfffTT",
                    "T.....HH..T=T..HH......T",
                    "T.....HH...=...HH......T",
                    "T..........=...........T",
                    "T...f......=......f....T",
                    "T......=========.......T",
                    "T......=..Y....=.......T",
                    "T......=.......=.......w",
                    "T......=========.......T",
                    "T..ff......=......~~~..T",
                    "T..........=.....~~~~..T",
                    "T....HH....=......~~...T",
                    "T....HH..f.=...........T",
                    "TTTTTTTTTTTTTTTTTTTTTTTT",
            },
            {   // 1 花草小径
                    "TTTTTTTTTTTTTTTTTwTTTTTT",
                    "T,,,,,..TTT.....T1T,,,,T",
                    "T,,,,,..TTT......=..,,,T",
                    "T,,,,.........,,,=,,,,,T",
                    "T...=============,,,,,,T",
                    "T...=......,,,,...~~...T",
                    "T...=..ff..,,,,..~~~~..T",
                    "T...=.........TT..~~...T",
                    "w====.....,,,,TT.......T",
                    "T.........,,,,,,....TT.T",
                    "T..TT.....,,,,,,.......T",
                    "T..TT..,,,,,......,,,,.T",
                    "T......,,,,,....f.,,,,.T",
                    "T..ff............f.....T",
                    "TTTTTTTTTTTTTTTTTTTTTTTT",
            },
            {   // 2 清水湖边
                    "TTTTTTwTTTTTTTTTTTTTTTTT",
                    "T,,,,T2T,,,,,,,..,,,,,,T",
                    "T,,,,.=.,,,,,,,..,,,,,,T",
                    "T,,,,.=...........,,,,,T",
                    "T.....============....fT",
                    "T.,,..=~~~~~~~~~~=..,,.T",
                    "T.,,..=~~~~~~~~~~=..,,.T",
                    "T.,,..=~~~~~~~~~~=..,,.T",
                    "Tf....=~~~~~~~~~~=.....T",
                    "T,,,..=~~~~~~~~~~=.,,,.T",
                    "T,,,..============.,,,.T",
                    "T,,,,......=......,,,,.T",
                    "TTT,,,.....=.....,,,TTTT",
                    "TTTT.......=.......TTTTT",
                    "TTTTTTTTTTTwTTTTTTTTTTTT",
            },
            {   // 3 石头山谷
                    "########################",
                    "#,,,,##.......##,,,,,,,#",
                    "#,,,,##..#..#.##,,,,,,,#",
                    "#,,,,.....###.....,,,,,#",
                    "#..====.........====...#",
                    "#..=..=..,,,,,..=..=...#",
                    "#..=..=..,,,,,..=..=...#",
                    "#..=..====...====..=,,,#",
                    "#..=.......#.......=,,,#",
                    "#,,=,,,...###...,,,=,,,#",
                    "#,,=,,,...###...,,,=..##",
                    "#..=================...#",
                    "###...=.......,,,,...###",
                    "####..=.......,,,,..####",
                    "######w#################",
            },
            {   // 4 节日广场
                    "TTTTTTTTTTTTTTTTTTTTTTTT",
                    "T.f.f.f.f.PPPP.f.f.f.f.T",
                    "T.........PPPP.........T",
                    "T......................T",
                    "T..f....==========..f..T",
                    "T.......=........=.....T",
                    "T..f....=..f..f..=..f..T",
                    "T.......=........=.....T",
                    "T.......====.=====.....T",
                    "T..........=...........T",
                    "T..f.......=........f..T",
                    "T..........=...........T",
                    "TTTT.......=.......TTTTT",
                    "TTTTT......=......TTTTTT",
                    "TTTTTTTTTTTwTTTTTTTTTTTT",
            },
    };

    /** 出入口：{所在地图, x, y, 去的地图, x, y, 到达后朝向(0上1右2下3左)} */
    static final int[][] WARPS = {
            {TOWN, 11, 0, FESTIVAL, 11, 13, 0},
            {FESTIVAL, 11, 14, TOWN, 11, 2, 2},
            {TOWN, 23, 8, MEADOW, 1, 8, 1},
            {MEADOW, 0, 8, TOWN, 22, 8, 3},
            {MEADOW, 17, 0, LAKE, 11, 13, 0},
            {LAKE, 11, 14, MEADOW, 17, 2, 2},
            {LAKE, 6, 0, VALLEY, 6, 13, 0},
            {VALLEY, 6, 14, LAKE, 6, 2, 2},
    };

    static final int START_MAP = TOWN, START_X = 10, START_Y = 8, START_DIR = 0;
    /** 治愈大树：在哪张图的哪一格（输了回到这里，站在大树下面）。 */
    static final int TREE_MAP = TOWN, TREE_X = 10, TREE_Y = 7;

    // ---------------------------------------------------------------- 人物
    static final int NPC_TALK = 0, NPC_TRAINER = 1;

    static final class Npc {
        final int map, x, y, dir, kind, trainer, color, hat;
        final String name;
        final String[] lines;
        Npc(int map, int x, int y, int dir, int kind, int trainer, int color, int hat, String name, String... lines) {
            this.map = map; this.x = x; this.y = y; this.dir = dir; this.kind = kind; this.trainer = trainer;
            this.color = color; this.hat = hat; this.name = name; this.lines = lines;
        }
    }

    static final Npc[] NPCS = {
            new Npc(TOWN, 7, 4, 2, NPC_TALK, -1, 0xFFF06292, 0, "妈妈",
                    "宝贝，出发前去大树那里看看哦！", "累了就回大树下休息，大家马上又精神啦。"),
            new Npc(TOWN, 12, 3, 3, NPC_TALK, -1, 0xFF7E57C2, 1, "广场叔叔",
                    "北边是节日广场！", "集齐 3 枚徽章，就能参加节日大会啦！"),
            new Npc(TOWN, 16, 11, 3, NPC_TALK, -1, 0xFF4DB6AC, 2, "小胖",
                    "在高高的草丛里走一走，就能遇到小怪物！", "喂它吃果果 🍓，它就会想和你做朋友～"),
            new Npc(MEADOW, 6, 9, 1, NPC_TALK, -1, 0xFFFFB300, 2, "小美",
                    "水能浇灭火，火能烧到花，花的根能顶开石头，", "石头能挡住风，风能吹干水！记住这个圈圈哦。"),
            new Npc(MEADOW, 16, 5, 2, NPC_TRAINER, 0, 0xFF66BB6A, 3, "花花姐姐"),
            new Npc(LAKE, 4, 8, 1, NPC_TALK, -1, 0xFF29B6F6, 1, "钓鱼爷爷",
                    "湖里住着好多水里的小怪物。", "伙伴累了的话，按返回键可以看看大家哦。"),
            new Npc(LAKE, 19, 8, 3, NPC_TRAINER, 1, 0xFF1E88E5, 3, "浪浪哥哥"),
            new Npc(VALLEY, 21, 4, 3, NPC_TALK, -1, 0xFFFF7043, 2, "登山阿姨",
                    "山谷里的小怪物都很强壮！", "听说这里偶尔会出现会发光的小星星…"),
            new Npc(VALLEY, 11, 4, 2, NPC_TRAINER, 2, 0xFF8D6E63, 3, "石头爷爷"),
            new Npc(FESTIVAL, 11, 3, 2, NPC_TRAINER, 3, 0xFFAB47BC, 4, "彩虹队长"),
            new Npc(FESTIVAL, 5, 9, 1, NPC_TALK, -1, 0xFFEC407A, 0, "气球姐姐",
                    "欢迎来到节日大会！", "舞台前面的彩虹队长，是最厉害的小怪物伙伴！"),
            new Npc(FESTIVAL, 18, 10, 3, NPC_TALK, -1, 0xFF26A69A, 2, "小鼓手",
                    "咚咚咚！大家都在等你上台呢！"),
    };

    // ---------------------------------------------------------------- 比赛对手
    static final String[] TRAINER_BADGE = {"叶子徽章", "水滴徽章", "石头徽章", "节日奖杯"};
    static final String[] TRAINER_ICON = {"🍀", "💧", "💎", "🏆"};
    static final int[][] TRAINER_TEAM = {
            {17, 3, 1},
            {15, 20, 10},
            {21, 22, 7},
            {19, 12, 18, 23},
    };
    static final int[][] TRAINER_LV = {
            {5, 6, 8},
            {10, 11, 12},
            {17, 18, 20},
            {22, 23, 23, 25},
    };
    static final String[] TRAINER_HELLO = {
            "你好呀！我是花花姐姐，我们来比一比吧！",
            "我是浪浪哥哥！我的伙伴可会游泳啦，准备好了吗？",
            "呵呵，小朋友，让石头爷爷看看你的本事！",
            "欢迎上台！我是彩虹队长，用最好玩的比赛庆祝节日吧！",
    };
    static final String[] TRAINER_WIN = {
            "哇，你们配合得真好！这枚叶子徽章送给你！",
            "太厉害啦！水滴徽章是你的了！",
            "好样的！这枚石头徽章，你收好啦。",
            "你就是今年的节日冠军！大家都在为你欢呼！",
    };
    static final String[] TRAINER_AGAIN = {
            "下次再一起玩吧！北边的清水湖边也很好玩哦。",
            "去北边的石头山谷看看吧！",
            "去节日广场吧，彩虹队长在等你！",
            "冠军，想再比一场吗？",
    };

    // ---------------------------------------------------------------- 野生小怪物
    static final int[][] WILD_SP = {
            {},
            {17, 15, 21, 3, 13, 0, 19},
            {9, 15, 20, 11, 13, 6, 3},
            {21, 22, 7, 12, 14, 4, 10, 23},
            {},
    };
    static final int[][] WILD_W = {
            {},
            {24, 22, 20, 18, 8, 4, 4},
            {24, 18, 16, 16, 12, 8, 6},
            {18, 16, 14, 12, 12, 12, 10, 6},
            {},
    };
    static final int[] WILD_MIN = {0, 2, 6, 11, 0}, WILD_MAX = {0, 5, 10, 15, 0};

    static int pickWild(int map, java.util.Random r) {
        int[] sp = WILD_SP[map], w = WILD_W[map];
        int sum = 0;
        for (int x : w) sum += x;
        int k = r.nextInt(sum);
        for (int i = 0; i < sp.length; i++) { k -= w[i]; if (k < 0) return sp[i]; }
        return sp[0];
    }

    // ---------------------------------------------------------------- 查询
    static int w(int map) { return MAPS[map][0].length(); }
    static int h(int map) { return MAPS[map].length; }

    static char tile(int map, int x, int y) {
        if (y < 0 || y >= h(map) || x < 0 || x >= w(map)) return 'T';
        return MAPS[map][y].charAt(x);
    }

    /** 能不能走上去（不算人物）。 */
    static boolean walkable(int map, int x, int y, int badges) {
        char t = tile(map, x, y);
        switch (t) {
            case '.': case ',': case '=': case 'f': case 'w': return true;
            case '1': case '2': case '3': return badges >= t - '0';
            default: return false;
        }
    }

    static int[] warpAt(int map, int x, int y) {
        for (int[] wp : WARPS) if (wp[0] == map && wp[1] == x && wp[2] == y) return wp;
        return null;
    }

    static Npc npcAt(int map, int x, int y) {
        for (Npc n : NPCS) if (n.map == map && n.x == x && n.y == y) return n;
        return null;
    }
}
