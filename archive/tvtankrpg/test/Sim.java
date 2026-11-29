package com.jack.tvtankrpg;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Random;

/**
 * 自测（纯 Java，不进 APK）：sh tvtankrpg/test/run.sh
 * 1. 地图：每张图的行一样长；步行能走遍所有地块、碰到所有人物 / 宝箱 / 悬赏怪；坦克（不进森林）能到达所有村镇、山洞、悬赏怪和城堡；
 *    悬赏怪真的挡住了路（没打倒前到不了下一个区域）。
 * 2. 存档：存了再读，字符串一模一样。
 * 3. 平衡：模拟一个“普通小朋友”的打法（自动战斗 + 有钱就去车库升级 + 买道具），统计每段要打多少场、悬赏怪的胜率、大概玩多久。
 */
public class Sim {
    static int fails = 0;

    static void check(boolean ok, String msg) {
        if (!ok) { fails++; System.out.println("  ✗ " + msg); }
    }

    public static void main(String[] a) {
        maps();
        saves();
        balance(false);
        balance(true);
        System.out.println(fails == 0 ? "\n全部通过 ✓" : "\n失败 " + fails + " 项 ✗");
        if (fails > 0) System.exit(1);
    }

    // ================================================================ 地图
    static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};

    static boolean[][][] bfs(int startMap, int sx, int sy, boolean tank, int flags) {
        boolean[][][] seen = new boolean[8][][];
        for (int m = 0; m < 8; m++) seen[m] = new boolean[MapData.h(m)][MapData.w(m)];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        seen[startMap][sy][sx] = true;
        q.add(new int[]{startMap, sx, sy});
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int d = 0; d < 4; d++) {
                int m = c[0], x = c[1] + DX[d], y = c[2] + DY[d];
                // 坦克进不了村镇：村镇入口当作坦克能停的地方，但不进去
                if (!MapData.canEnter(m, x, y, tank, flags)) continue;
                if (seen[m][y][x]) continue;
                seen[m][y][x] = true;
                int[] w = MapData.warpAt(m, x, y);
                if (w != null && !(tank && MapData.isTown(w[3]))) {
                    if (!seen[w[3]][w[5]][w[4]]) { seen[w[3]][w[5]][w[4]] = true; q.add(new int[]{w[3], w[4], w[5]}); }
                } else q.add(new int[]{m, x, y});
            }
        }
        return seen;
    }

    static boolean touch(boolean[][][] s, int m, int x, int y) {
        for (int d = 0; d < 4; d++) {
            int nx = x + DX[d], ny = y + DY[d];
            if (ny >= 0 && ny < s[m].length && nx >= 0 && nx < s[m][0].length && s[m][ny][nx]) return true;
            // 隔着柜台说话
            if (MapData.tile(m, nx, ny) == 'k') {
                for (int e = -1; e <= 1; e++) {
                    int px = nx + e, py = ny + 1;
                    if (py >= 0 && py < s[m].length && px >= 0 && px < s[m][0].length && s[m][py][px]) return true;
                }
            }
        }
        return false;
    }

    static void maps() {
        System.out.println("== 地图检查");
        for (int m = 0; m < 8; m++) {
            String[] r = MapData.rows(m);
            for (String row : r) check(row.length() == r[0].length(), "地图 " + m + " 行长度不一致");
        }
        int all = 0x3F;
        boolean[][][] foot = bfs(MapData.TOWN1, 9, 12, false, all);
        int total = 0, miss = 0;
        for (int m = 0; m < 8; m++) {
            for (int y = 0; y < MapData.h(m); y++) for (int x = 0; x < MapData.w(m); x++) {
                char t = MapData.tile(m, x, y);
                if (!MapData.canEnter(m, x, y, false, all)) continue;
                if (MapData.isTown(m) && t == ':') continue;   // 店里（柜台后面）本来就进不去
                total++;
                if (!foot[m][y][x]) { miss++; if (miss < 12) System.out.println("  走不到：" + MapData.MAP_NAME[m] + " (" + x + "," + y + ") '" + t + "'"); }
            }
        }
        check(miss == 0, "有 " + miss + " 格走不到");
        System.out.println("  步行可达 " + (total - miss) + "/" + total + " 格（全部悬赏怪打倒后）");
        for (int[] n : MapData.NPCS) check(touch(foot, n[0], n[1], n[2]), "碰不到人物 " + n[0] + "(" + n[1] + "," + n[2] + ")");
        for (int[] c : MapData.CHESTS) check(touch(foot, c[0], c[1], c[2]), "碰不到宝箱 " + c[0] + "(" + c[1] + "," + c[2] + ")");
        for (int m = 1; m <= 4; m++) {
            boolean board = false;
            for (int y = 0; y < MapData.h(m); y++) for (int x = 0; x < MapData.w(m); x++)
                if (MapData.tile(m, x, y) == 'B' && touch(foot, m, x, y)) board = true;
            check(board, "村镇 " + m + " 的悬赏板碰不到");
        }
        // 悬赏怪：在它没被打倒时要碰得到
        for (int i = 0; i < MapData.BOSSES.length; i++) {
            int[] b = MapData.BOSSES[i];
            int before = (1 << b[3]) - 1;   // 前面的都打倒了
            boolean[][][] s = bfs(MapData.TOWN1, 9, 12, false, before);
            check(touch(s, b[0], b[1], b[2]), "悬赏怪 " + i + " 碰不到");
            boolean[][][] st = bfs(MapData.OVER, 6, 28, true, before);
            check(touch(st, b[0], b[1], b[2]), "坦克到不了悬赏怪 " + i);
        }
        // 关卡顺序：没打倒第 i 只，就到不了下一个区域的村镇 / 城堡
        int[][] gates = {{MapData.TOWN2}, {MapData.TOWN3}, {-1}, {MapData.TOWN4}, {MapData.FORT}};
        for (int i = 0; i < 5; i++) {
            int before = (1 << i) - 1;
            boolean[][][] s = bfs(MapData.TOWN1, 9, 12, false, before);
            int target = gates[i][0];
            if (target < 0) {   // 大嘴虫挡着雷雷山洞
                check(!s[MapData.CAVE2][2][10], "没打大嘴虫就进了雷雷山洞");
            } else {
                boolean any = false;
                for (boolean[] row : s[target]) for (boolean v : row) any |= v;
                check(!any, "没打悬赏怪 " + i + " 就到了 " + MapData.MAP_NAME[target]);
            }
        }
        // 坦克路线：从晨光村口能开到每个村口、山洞口和城堡
        boolean[][][] tk = bfs(MapData.OVER, 6, 28, true, all);
        for (int t = 1; t <= 4; t++) check(tk[0][MapData.TOWN_GATE_Y[t]][MapData.TOWN_GATE_X[t]], "坦克到不了村镇 " + t);
        check(tk[MapData.FORT][16][10], "坦克进不了城堡");
        check(tk[MapData.CAVE1][2][4] && tk[MapData.CAVE2][14][8], "坦克穿不过山洞");
        System.out.println("  人物 " + MapData.NPCS.length + " 个、宝箱 " + MapData.CHESTS.length + " 个、悬赏怪 " + MapData.BOSSES.length + " 只都检查过");
    }

    static void saves() {
        System.out.println("== 存档检查");
        GameState g = GameState.fresh();
        g.flags = 0x2C5; g.gold = 12345; g.items[3] = 7; g.playSec = 4321; g.inTank = true;
        String s = g.save();
        GameState h = GameState.load(s);
        check(h != null && s.equals(h.save()), "存档读回来不一样");
        check(GameState.load("garbage") == null && GameState.load("1,2,3") == null, "坏存档没被拒绝");
        System.out.println("  " + s.length() + " 个字符：" + s);
    }

    // ================================================================ 平衡
    static final int[][] PHASE_AREAS = {{0, 0, 0, 0, 0, 0, 0, 2, 2, 2, 2, 2}, {3, 3, 3, 3, 3, 3, 3, 3, 3, 3}, {4, 4, 4, 4, 4, 4, 4, 4, 4, 4},
            {5, 5, 5, 5, 5, 5}, {6, 6, 6, 6, 6, 6, 6, 6, 6, 6}, {7, 7, 7, 7, 7, 7}};
    static final int[] PHASE_TOWN = {1, 2, 3, 3, 4, 4};
    static final String[] PHASE_NAME = {"草原+咕嘟山洞", "森林", "沙漠", "雷雷山洞", "荒原", "城堡"};

    static GameState copy(GameState g) { return GameState.load(g.save()); }

    static void town(GameState g, int town, boolean baby) {
        g.healHumans();
        int missing = g.tankMax() - g.tankHp;
        int cost = baby ? 0 : (missing + 1) / 2;
        if (g.gold >= cost) { g.gold -= cost; g.tankHp = g.tankMax(); }
        if (baby) g.shells = Math.max(g.shells, 30);
        int cap = Data.TOWN_CAP[town];
        // 升级：主炮、装甲轮流，引擎排最后
        boolean bought = true;
        while (bought) {
            bought = false;
            int[] lv = {g.cannon, g.armor, g.engine};
            int pickI = -1, pickC = Integer.MAX_VALUE;
            for (int i = 0; i < 3; i++) {
                if (lv[i] >= cap) continue;
                int c = Data.upPrice(lv[i]) * (i == 2 ? 2 : 1);   // 引擎不那么急
                if (c < pickC) { pickC = c; pickI = i; }
            }
            if (pickI >= 0 && g.gold >= Data.upPrice(lv[pickI]) + 60) {
                g.gold -= Data.upPrice(lv[pickI]);
                if (pickI == 0) g.cannon++; else if (pickI == 1) { g.armor++; g.tankHp = g.tankMax(); } else g.engine++;
                bought = true;
            }
        }
        int[] want = {3, 3, baby ? 0 : 2, town >= 3 ? 1 : 0};
        for (int it = 0; it < 4; it++) while (g.items[it] < want[it] && g.gold >= Data.ITEM_PRICE[it]) { g.gold -= Data.ITEM_PRICE[it]; g.items[it]++; }
        if (!baby) while (g.shells < 20 && g.items[2] > 0) { g.items[2]--; g.shells += 10; }
    }

    /** 打一场，返回结果（1 赢 2 输 3 跑），顺便累计回合数。 */
    static int fight(GameState g, int[] ids, boolean baby, Random rnd, int[] roundsOut) {
        Battle b = new Battle(g, ids, baby, rnd);
        int guard = 0;
        while (b.outcome == 0 && guard++ < 200) {
            int[] c = b.ai();
            b.round(c[0], c[1], c[2]);
        }
        roundsOut[0] += b.rounds;
        return b.outcome;
    }

    static void afterBattle(GameState g) {
        // 路上：坦克快坏了就用修理包，人累了吃饭团
        if (g.inTank && g.tankHp < g.tankMax() * 35 / 100 && g.items[0] > 0) { g.items[0]--; g.tankHp = Math.min(g.tankMax(), g.tankHp + Math.max(60, g.tankMax() / 2)); }
        if (g.heroHp < g.heroMax() / 3 && g.items[1] > 0) { g.items[1]--; g.healHumans(); }
    }

    static void balance(boolean baby) {
        System.out.println("\n== 平衡模拟（" + (baby ? "宝宝模式" : "普通模式") + "）");
        Random rnd = new Random(7);
        GameState g = GameState.fresh();
        g.inTank = true;
        int totalBattles = 0, totalRounds = 0, losses = 0;
        int[] rr = new int[1];
        for (int p = 0; p < 6; p++) {
            if (p == 1) { g.flags |= GameState.F_FRIEND; g.friendHp = g.friendMax(); }
            town(g, PHASE_TOWN[p], baby);
            int battles = 0;
            for (int area : PHASE_AREAS[p]) {
                int res = fight(g, Battle.rollGroup(area, rnd, baby), baby, rnd, rr);
                battles++;
                if (res == 2) { losses++; g.gold -= baby ? 0 : g.gold / 4; town(g, PHASE_TOWN[p], baby); }
                afterBattle(g);
            }
            // 打悬赏怪前回村补给；胜率不够就多练几场（像小朋友在附近多转转）
            int extra = 0;
            float win;
            int bossId = Data.BOSS_FIRST + p;
            while (true) {
                town(g, PHASE_TOWN[p], baby);
                int wins = 0, n = 200, br = 0;
                for (int t = 0; t < n; t++) {
                    GameState c = copy(g);
                    int[] r2 = new int[1];
                    if (fight(c, new int[]{bossId}, baby, new Random(t * 31 + p), r2) == 1) wins++;
                    br += r2[0];
                }
                win = wins / (float) n;
                if (win >= 0.8f || extra >= 60) {
                    System.out.printf("  %-10s 路上 %2d 场 + 多练 %2d 场 → Lv %2d  炮%d 甲%d 引擎%d  金币 %5d  打%s 胜率 %3.0f%%（平均 %.1f 回合）%n",
                            PHASE_NAME[p], battles, extra, g.lv, g.cannon, g.armor, g.engine, g.gold, Data.M_NAME[bossId], win * 100, br / (float) n);
                    break;
                }
                int area = PHASE_AREAS[p][PHASE_AREAS[p].length - 1];
                for (int k = 0; k < 3; k++) {
                    int res = fight(g, Battle.rollGroup(area, rnd, baby), baby, rnd, rr);
                    extra++;
                    if (res == 2) { losses++; town(g, PHASE_TOWN[p], baby); }
                    afterBattle(g);
                }
            }
            check(extra < 60, PHASE_NAME[p] + " 练了 60 场还打不过悬赏怪");
            // 真打一场（输了就回村再来）
            int tries = 0;
            while (true) {
                tries++;
                int res = fight(g, new int[]{bossId}, baby, rnd, rr);
                if (res == 1) break;
                losses++;
                town(g, PHASE_TOWN[p], baby);
                if (tries > 20) break;
            }
            g.flags |= 1 << p;
            if (p == 0) { g.flags |= GameState.F_DOG; g.dogHp = g.dogMax(); }
            totalBattles += battles + extra + tries;
        }
        totalRounds += rr[0];
        // 估时：每回合约 6 秒，每场另加 6 秒进出场；走路、买东西、对话约 35 分钟
        float min = (totalRounds * 6 + totalBattles * 6) / 60f + 35;
        System.out.printf("  一共 %d 场战斗、%d 回合、晕倒回村 %d 次 → 估计 %.0f 分钟通关%n", totalBattles, totalRounds, losses, min);
        if (!baby) check(min >= 50 && min <= 130, "通关时间不在 1~2 小时左右");
    }
}
