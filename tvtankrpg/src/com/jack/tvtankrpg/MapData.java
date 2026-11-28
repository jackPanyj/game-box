package com.jack.tvtankrpg;

/**
 * 地图数据（纯 Java，不依赖 Android，test/Sim.java 也用它检查地图是不是都走得通）。
 * 大地图 48×36：西南草原（晨光村）→ 咕嘟山洞 → 西北森林（河边镇）→ 大桥 → 东北沙漠（沙沙镇）
 * → 雷雷山洞 → 东南荒原（齿轮城）→ 乱糟糟城堡。悬赏怪站在必经的路口上。
 * 地块：. 草地  f 森林（坦克进不去）  d 沙漠  w 荒原  r 小路  ~ 水  = 桥  ^ 山  T 村镇  C 山洞  F 城堡
 * 村镇：, 地面  p 石板路  b 花  t 树  h 房子  H 小店墙  k 柜台  : 店里  ~ 喷泉  B 悬赏板  E 出口
 * 山洞 / 城堡：# 墙  : 地面  N S E 出口
 */
final class MapData {
    static final int OVER = 0, TOWN1 = 1, TOWN2 = 2, TOWN3 = 3, TOWN4 = 4, CAVE1 = 5, CAVE2 = 6, FORT = 7;
    static final String[] MAP_NAME = {"大地图", "晨光村", "河边镇", "沙沙镇", "齿轮城", "咕嘟山洞", "雷雷山洞", "乱糟糟城堡"};

    static final String[] OVERWORLD = {
            "~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~",
            "~~~~f~f~~~~ff~~~~f^.~ff~~..~~~...d~dd~~d~~~~ff~~",
            "~~.....fffff^^^^......f~~dddddddd~~ddddd..fffff~",
            "~~........f^^^^^^......~~dddddddd~dddddd..ffff~~",
            "~.........ff^^^^.......~~ddddddddddddddd..fffff~",
            "~~........ffff......ff.~~dd^ddddddddTddd.dfffff~",
            "~...f...T..fff.....f^^f~~dd^^^rrrrrrrdddddddddd~",
            "~..ffff.rrrrr......ffff~~dddddrdddddrddddddddd~~",
            "~.fffff.r^..rrrrrrrrrrr==rrrrrrdddd.r.ddddddddd~",
            "~^^^fff.r^........^ffff~~ddddd^^ddddrdddddddddd~",
            "~.fffff.r^.........ffff~~dddddddddddrrrrrddddd~~",
            "~~fffff.r..........fff.~~dddddddddddddd^rdddddd~",
            "~.fffff.rrr.f......fff.~~dd^ddddddddd^^^rdddd^~~",
            "~~fffff...r.f......fff.~~dddddddddddddd^r^dddd~~",
            "~.fffff...rfff....fffff~~dddddddddddddd^r^ddddd~",
            "~~.ff^^^^^rfffff.fff^^f~~ddddd^^ddddddd^r^dddd~~",
            "~..ffff..^rffffffffffff~~..dddddddddddd^r^ddddd~",
            "~^^^^^^^^^C^^^^^^^^^^^^~~^^^^^^^^^^^^^^^C^^^^^^~",
            "~^^^^^^^^^^^^^C^^^^^^^^~~^^^^^^^C^^^^^^^^^^^^^^~",
            "~fffff........r....ffff~~.wwwwwwrwwwwww.......~~",
            "~~ffff........r....ffff~~.wwwwwwrwwwwww........~",
            "~fffff........r....ffff~~wwwwwwwrwwwwww^^^^....~",
            "~fffff........r........~~wwwwwwwrwwwwwwwwwwwwww~",
            "~fffff.ff.....rfff.....~~wwwwwwwrwwwwwwwwwwwwww~",
            "~~....rrrrrrrrr^^f.....~~w^^^^rrrwwwwwwwwwwwwww~",
            "~~....rff......fff.....~~w^^wwrw.wwwwwwwwwwwww~~",
            "~~.fffr................~~wwwwwrwwwwwwwwwwwwwwww~",
            "~..fffr..............^^~~wwwwwrww^wwwwwwwwwwww~~",
            "~..fffT..............^^~~wwwwwTwwwwwwwwwww^^^^^~",
            "~~.fff.................~~wwwwwrwwwwwwwwwww^rrr^~",
            "~.ffff.........^.......~~wwwwwrrrrrrrrrrrrrrFr^~",
            "~fffffffff.....^.......~~fffffwwwww....^..^rrr^~",
            "~fffffffff.....^.......~~fffffwwwww.......^^^^^~",
            "~fffffffff.....^.......~~ff^ffwwwww..........w~~",
            "~~f..~~~.~~.~~....~~~~~~~f~~~~w~w~~...ww~w~w~w~~",
            "~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~"
    };

    static final String[] TOWN = {
            "tttttttttttttttttttt",
            "t,,,,,,,,,,,,,,,,,,t",
            "t,HHHH,,hhhh,,HHHH,t",
            "t,H::H,,hhhh,,H::H,t",
            "t,HkkH,,,,,,,,HkkH,t",
            "t,,,,,,,,pp,,,,,,,,t",
            "t,pppppppppppppppp,t",
            "t,,,,,,,,pp,,,,,,,,t",
            "t,HHHH,,~~~~,,hhh,,t",
            "t,H::H,,~~~~,,hhh,,t",
            "t,HkkH,,,pp,,,,,,B,t",
            "t,,,,,,,,pp,,,,,,,,t",
            "t,,b,,,,,pp,,,,,b,,t",
            "tttttttttEEttttttttt",
    };

    static final String[] CAVE_1 = {
            "######################",
            "####N#################",
            "####::::::####::::####",
            "#####:::::::::::::####",
            "###:::###::::####:::##",
            "###:::###:::::::::::##",
            "######:::::###::::####",
            "##########:###########",
            "###::::::::::::::#####",
            "###::###::::####::####",
            "#:::::###::##::::::###",
            "#:#####:::::::###::::#",
            "#:::::::##:::::::::###",
            "#####:#####::#########",
            "#####:################",
            "#####E################",
    };

    static final String[] CAVE_2 = {
            "########################",
            "##########N#############",
            "########::::::::########",
            "###:::::::####:::::#####",
            "###:::#::::##::::#::####",
            "#:::::#:::::::##:::::###",
            "#:#####::####::::##::::#",
            "#:::::::::::::::::##:::#",
            "###############:########",
            "####::::::::::::::::####",
            "####:####:::##:::::#:###",
            "##:::::::::::::###:::::#",
            "##:##:::##:::::::::##:##",
            "##::::##:::::::::###::##",
            "########:###############",
            "########S###############",
    };

    static final String[] FORTRESS = {
            "########################",
            "#######::::::::::#######",
            "#######::::::::::#######",
            "#######::::::::::#######",
            "###########::###########",
            "#::::::::::::::::::::::#",
            "#:####:#####::#####:##:#",
            "#:#:::::#::::::::#::#::#",
            "#:####:#:#######:#:##::#",
            "#::::::::#:::::#:::::::#",
            "######:###:###:#####:###",
            "#::::::::::#:#:::::::::#",
            "#:####::####:####::###:#",
            "#::::::::::::::::::::::#",
            "##########::############",
            "##########::############",
            "##########::############",
            "##########EE############",
    };

    static String[] rows(int map) {
        switch (map) {
            case OVER: return OVERWORLD;
            case CAVE1: return CAVE_1;
            case CAVE2: return CAVE_2;
            case FORT: return FORTRESS;
            default: return TOWN;
        }
    }

    static int w(int map) { return rows(map)[0].length(); }
    static int h(int map) { return rows(map).length; }
    static boolean isTown(int map) { return map >= TOWN1 && map <= TOWN4; }
    static boolean isCave(int map) { return map == CAVE1 || map == CAVE2 || map == FORT; }

    static char tile(int map, int x, int y) {
        String[] r = rows(map);
        if (y < 0 || y >= r.length || x < 0 || x >= r[0].length()) return map == OVER ? '~' : isTown(map) ? 't' : '#';
        return r[y].charAt(x);
    }

    /** 地块本身能不能走（不算人物、宝箱、悬赏怪）。坦克进不去森林。 */
    static boolean passable(int map, char t, boolean tank) {
        if (map == OVER) {
            switch (t) {
                case '.': case 'r': case 'd': case 'w': case '=': case 'T': case 'C': case 'F': return true;
                case 'f': return !tank;
                default: return false;
            }
        }
        if (isTown(map)) return t == ',' || t == 'p' || t == 'b' || t == ':' || t == 'E';
        return t == ':' || t == 'N' || t == 'S' || t == 'E';
    }

    // ---------------------------------------------------------------- 传送：{从地图, x, y, 到地图, x, y}
    static final int[] TOWN_GATE_X = {0, 6, 8, 36, 30}, TOWN_GATE_Y = {0, 28, 6, 5, 28};
    static final int TOWN_START_X = 9, TOWN_START_Y = 12;

    static final int[][] WARPS = {
            {OVER, 6, 28, TOWN1, 9, 12}, {OVER, 8, 6, TOWN2, 9, 12}, {OVER, 36, 5, TOWN3, 9, 12}, {OVER, 30, 28, TOWN4, 9, 12},
            {OVER, 14, 18, CAVE1, 5, 14}, {OVER, 10, 17, CAVE1, 4, 2},
            {CAVE1, 5, 15, OVER, 14, 19}, {CAVE1, 4, 1, OVER, 10, 16},
            {OVER, 40, 17, CAVE2, 10, 2}, {OVER, 32, 18, CAVE2, 8, 14},
            {CAVE2, 10, 1, OVER, 40, 16}, {CAVE2, 8, 15, OVER, 32, 19},
            {OVER, 44, 30, FORT, 10, 16},
            {FORT, 10, 17, OVER, 44, 31}, {FORT, 11, 17, OVER, 44, 31},
    };

    /** 走到这一格要传送到哪里；没有返回 null。村镇的出口都回到大地图上村镇那一格。 */
    static int[] warpAt(int map, int x, int y) {
        if (isTown(map)) {
            if (tile(map, x, y) == 'E') return new int[]{map, x, y, OVER, TOWN_GATE_X[map], TOWN_GATE_Y[map]};
            return null;
        }
        for (int[] wp : WARPS) if (wp[0] == map && wp[1] == x && wp[2] == y) return wp;
        return null;
    }

    // ---------------------------------------------------------------- 遇敌
    /** 遇怪区域：0 草原  2 咕嘟山洞  3 森林  4 沙漠  5 雷雷山洞  6 荒原  7 城堡；-1 不遇怪。 */
    static int area(int map, int x, int y) {
        switch (map) {
            case OVER:
                if (x < 23) return y > 18 ? 0 : 3;
                return y < 17 ? 4 : 6;
            case CAVE1: return 2;
            case CAVE2: return 5;
            case FORT: return 7;
            default: return -1;
        }
    }

    /** 每走一格遇怪的概率（分母）；0 = 不遇怪。 */
    static int encounterOdds(int map, char t) {
        if (map == OVER) {
            switch (t) {
                case '.': return 20;
                case 'f': return 12;
                case 'd': case 'w': return 16;
                default: return 0;
            }
        }
        if (isCave(map)) return t == ':' ? 14 : 0;
        return 0;
    }

    // ---------------------------------------------------------------- 人物：{地图, x, y, 外形, 角色, 对话}
    static final int R_TALK = 0, R_INN = 1, R_SHOP = 2, R_GARAGE = 3, R_FRIEND = 5, R_DOCTOR = 6;
    static final int L_GRANNY = 0, L_KID = 1, L_GIRL = 2, L_KEEPER = 3, L_MECH = 4, L_INNKEEP = 5, L_MEI = 6,
            L_ROBOT = 7, L_OLD = 8, L_FISHER = 9, L_DOCTOR = 10;

    static final int[][] NPCS = {
            // 每个村镇都有：旅馆、道具店、车库
            {TOWN1, 3, 3, L_INNKEEP, R_INN, 0}, {TOWN1, 15, 3, L_KEEPER, R_SHOP, 0}, {TOWN1, 3, 9, L_MECH, R_GARAGE, 0},
            {TOWN2, 3, 3, L_INNKEEP, R_INN, 0}, {TOWN2, 15, 3, L_KEEPER, R_SHOP, 0}, {TOWN2, 3, 9, L_MECH, R_GARAGE, 0},
            {TOWN3, 3, 3, L_INNKEEP, R_INN, 0}, {TOWN3, 15, 3, L_KEEPER, R_SHOP, 0}, {TOWN3, 3, 9, L_MECH, R_GARAGE, 0},
            {TOWN4, 3, 3, L_INNKEEP, R_INN, 0}, {TOWN4, 15, 3, L_KEEPER, R_SHOP, 0}, {TOWN4, 3, 9, L_MECH, R_GARAGE, 0},
            // 村民
            {TOWN1, 7, 4, L_GRANNY, R_TALK, 0}, {TOWN1, 13, 11, L_KID, R_TALK, 1}, {TOWN1, 5, 12, L_GIRL, R_TALK, 2},
            {TOWN2, 12, 7, L_MEI, R_FRIEND, 3}, {TOWN2, 7, 4, L_FISHER, R_TALK, 4}, {TOWN2, 13, 11, L_KID, R_TALK, 5},
            {TOWN3, 7, 4, L_OLD, R_TALK, 6}, {TOWN3, 13, 11, L_GIRL, R_TALK, 7}, {TOWN3, 5, 12, L_KID, R_TALK, 8},
            {TOWN4, 7, 4, L_ROBOT, R_TALK, 9}, {TOWN4, 13, 11, L_OLD, R_TALK, 10}, {TOWN4, 5, 12, L_GIRL, R_TALK, 11},
            {FORT, 9, 2, L_DOCTOR, R_DOCTOR, 12},
    };

    // ---------------------------------------------------------------- 悬赏怪：{地图, x, y, 第几只}（0~4 悬赏，5 最终）
    static final int[][] BOSSES = {
            {CAVE1, 10, 7, 0}, {OVER, 22, 8, 1}, {OVER, 40, 13, 2}, {CAVE2, 15, 8, 3}, {OVER, 42, 30, 4}, {FORT, 12, 2, 5},
    };

    // ---------------------------------------------------------------- 宝箱：{地图, x, y, 东西（-1 金币，其他是道具编号）, 数量}
    static final int[][] CHESTS = {
            {OVER, 3, 21, 0, 2}, {OVER, 4, 12, -1, 150}, {OVER, 44, 3, 3, 1}, {OVER, 27, 33, -1, 600},
            {CAVE1, 4, 5, 1, 3}, {CAVE1, 1, 11, 2, 1},
            {CAVE2, 3, 3, 3, 1}, {CAVE2, 20, 13, -1, 500},
            {FORT, 3, 7, 0, 3}, {FORT, 12, 11, 1, 3}, {FORT, 22, 13, 3, 2},
    };

    static int npcAt(int map, int x, int y, int flags) {
        for (int i = 0; i < NPCS.length; i++) {
            int[] n = NPCS[i];
            if (n[0] != map || n[1] != x || n[2] != y) continue;
            if (n[4] == R_FRIEND && (flags & GameState.F_FRIEND) != 0) continue;   // 小美已经入队
            return i;
        }
        return -1;
    }

    static int bossAt(int map, int x, int y, int flags) {
        for (int i = 0; i < BOSSES.length; i++) {
            int[] b = BOSSES[i];
            if (b[0] == map && b[1] == x && b[2] == y && (flags & (1 << b[3])) == 0) return i;
        }
        return -1;
    }

    static int chestAt(int map, int x, int y) {
        for (int i = 0; i < CHESTS.length; i++) {
            int[] c = CHESTS[i];
            if (c[0] == map && c[1] == x && c[2] == y) return i;
        }
        return -1;
    }

    /** 这一格现在能不能走进去（地块 + 人物 + 宝箱 + 没打倒的悬赏怪）。 */
    static boolean canEnter(int map, int x, int y, boolean tank, int flags) {
        if (!passable(map, tile(map, x, y), tank)) return false;
        if (npcAt(map, x, y, flags) >= 0) return false;
        if (chestAt(map, x, y) >= 0) return false;
        return bossAt(map, x, y, flags) < 0;
    }
}
