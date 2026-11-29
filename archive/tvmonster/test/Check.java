package com.jack.tvmonster;

import java.util.*;

/**
 * 纯 Java 自测（不进 APK）：属性环、数据一致、地图连通、伤害平衡、模拟比赛、存档往返。
 * 在仓库根目录运行：
 *   mkdir -p /tmp/mcheck && javac -d /tmp/mcheck tvmonster/src/com/jack/tvmonster/{Dex,Mon,Battle,World,Save}.java tvmonster/test/Check.java \
 *     && java -cp /tmp/mcheck com.jack.tvmonster.Check
 */
public class Check {
    static int fails = 0;
    static void ok(boolean c, String what) { if (!c) { fails++; System.out.println("FAIL: " + what); } }

    public static void main(String[] a) {
        data(); chart(); maps(); balance(); progression(); save();
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }

    static void data() {
        int n = Dex.N;
        int[][] arrs = {Dex.ELEM, Dex.SHAPE, Dex.STAGE, Dex.COLOR, Dex.BELLY, Dex.B_HP, Dex.B_ATK, Dex.B_DEF, Dex.B_SPD, Dex.EVO_TO, Dex.EVO_LV};
        for (int[] x : arrs) ok(x.length == n, "species array length " + x.length);
        ok(Dex.NAME.length == n && Dex.DESC.length == n && Dex.MOVES.length == n, "name/desc/moves length");
        int m = Dex.MOVE_NAME.length;
        ok(Dex.MOVE_ELEM.length == m && Dex.MOVE_POW.length == m && Dex.MOVE_ACC.length == m && Dex.MOVE_FX.length == m && Dex.MOVE_FX_CHANCE.length == m, "move arrays " + m);
        Set<String> names = new HashSet<>(Arrays.asList(Dex.NAME));
        ok(names.size() == n, "unique names");
        int[] perElem = new int[5];
        for (int i = 0; i < n; i++) {
            perElem[Dex.ELEM[i]]++;
            ok(Dex.MOVES[i].length == 4, "4 moves " + i);
            Set<Integer> s = new HashSet<>();
            boolean hasDmg = false;
            for (int mv : Dex.MOVES[i]) { ok(mv >= 0 && mv < m, "move id"); s.add(mv); if (Dex.MOVE_POW[mv] > 0) hasDmg = true; }
            ok(s.size() == 4, "distinct moves " + Dex.NAME[i]);
            ok(hasDmg, "has damaging move " + Dex.NAME[i]);
            int e = Dex.EVO_TO[i];
            if (e >= 0) {
                ok(Dex.ELEM[e] == Dex.ELEM[i], "evo same elem " + i);
                ok(Dex.STAGE[e] == Dex.STAGE[i] + 1, "evo stage " + i);
                ok(Dex.EVO_LV[i] > 1, "evo lv " + i);
            }
        }
        for (int k = 0; k < 5; k++) ok(perElem[k] >= 4, "elem count " + k + "=" + perElem[k]);
        System.out.println("species per element 花水火风石 = " + Arrays.toString(perElem));
    }

    static void chart() {
        for (int x = 0; x < 5; x++) {
            int strong = 0, weak = 0;
            for (int y = 0; y < 5; y++) { float f = Dex.mult(x, y); if (f > 1) strong++; if (f < 1) weak++; }
            ok(strong == 1 && weak == 1, "elem " + x + " strong/weak");
            ok(Dex.mult(x, x) == 1f, "self neutral");
        }
        // 是一个 5 个属性的完整环
        int cur = 0; Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 5; i++) { seen.add(cur); cur = Dex.BEATS[cur]; }
        ok(cur == 0 && seen.size() == 5, "beats forms one 5-cycle");
        StringBuilder sb = new StringBuilder("chart: ");
        cur = Dex.WATER;
        for (int i = 0; i <= 5; i++) { sb.append(Dex.ELEM_NAME[cur]).append(i < 5 ? " > " : ""); cur = Dex.BEATS[cur]; }
        System.out.println(sb);
    }

    static void maps() {
        String valid = ".,=fTH#~YPw123";
        int nm = World.MAPS.length;
        for (int mp = 0; mp < nm; mp++) {
            String[] rows = World.MAPS[mp];
            for (String r : rows) {
                ok(r.length() == rows[0].length(), "map " + mp + " row len: " + r);
                for (char c : r.toCharArray()) ok(valid.indexOf(c) >= 0, "map " + mp + " char " + c);
            }
            // 每个 w 都在出入口表里
            for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++)
                if (rows[y].charAt(x) == 'w') ok(World.warpAt(mp, x, y) != null, "w without warp " + mp + "," + x + "," + y);
        }
        for (int[] w : World.WARPS) {
            ok(World.tile(w[0], w[1], w[2]) == 'w', "warp tile " + Arrays.toString(w));
            ok(World.walkable(w[3], w[4], w[5], 3) && World.warpAt(w[3], w[4], w[5]) == null, "warp dest walkable " + Arrays.toString(w));
            boolean back = false;   // 有一个回来的出入口在目的地附近
            for (int[] v : World.WARPS) if (v[0] == w[3] && v[3] == w[0] && Math.abs(v[1] - w[4]) + Math.abs(v[2] - w[5]) <= 2) back = true;
            ok(back, "warp reciprocal " + Arrays.toString(w));
        }
        ok(World.walkable(World.START_MAP, World.START_X, World.START_Y, 0), "start walkable");
        ok(World.tile(World.TREE_MAP, World.TREE_X, World.TREE_Y) == 'Y', "tree tile");
        for (World.Npc n : World.NPCS) {
            ok(World.walkable(n.map, n.x, n.y, 3), "npc on walkable " + n.name);
            if (n.kind == World.NPC_TRAINER) ok(n.trainer >= 0 && n.trainer < World.TRAINER_TEAM.length, "trainer id");
        }
        // 每个徽章数能到的地方
        for (int b = 0; b <= 3; b++) {
            boolean[][][] r = reach(b);
            int areas = 0;
            for (int mp = 0; mp < nm; mp++) { boolean any = false; for (boolean[] row : r[mp]) for (boolean v : row) any |= v; if (any) areas++; }
            System.out.println("badges=" + b + " reachable maps=" + areas);
            // 有 b 枚徽章时，第 b 个对手能走到他旁边说话
            for (World.Npc n : World.NPCS) {
                if (n.kind != World.NPC_TRAINER || n.trainer != b) continue;
                ok(adjReach(r, n.map, n.x, n.y), "trainer " + b + " reachable with " + b + " badges");
            }
            if (b < 3) {
                for (World.Npc n : World.NPCS) if (n.kind == World.NPC_TRAINER && n.trainer > b)
                    ok(!adjReach(r, n.map, n.x, n.y), "trainer " + n.trainer + " should be locked with " + b + " badges");
            }
            if (b == 0) ok(adjReach(r, World.TREE_MAP, World.TREE_X, World.TREE_Y), "tree reachable");
            if (b == 3) {
                // 3 枚徽章时所有能走的格子都能到（没有死角）
                for (int mp = 0; mp < nm; mp++) for (int y = 0; y < World.h(mp); y++) for (int x = 0; x < World.w(mp); x++)
                    if (World.walkable(mp, x, y, 3) && World.npcAt(mp, x, y) == null)
                        ok(r[mp][y][x], "unreachable tile map " + mp + " (" + x + "," + y + ")");
                for (World.Npc n : World.NPCS) ok(adjReach(r, n.map, n.x, n.y), "npc reachable " + n.name);
            }
        }
        for (int mp = 1; mp <= 3; mp++) {
            int grass = 0;
            for (String row : World.MAPS[mp]) for (char c : row.toCharArray()) if (c == ',') grass++;
            ok(grass >= 20, "grass in map " + mp);
            ok(World.WILD_SP[mp].length == World.WILD_W[mp].length && World.WILD_SP[mp].length > 0, "wild table " + mp);
        }
    }

    static boolean adjReach(boolean[][][] r, int mp, int x, int y) {
        int[][] d = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int[] v : d) { int nx = x + v[0], ny = y + v[1]; if (ny >= 0 && ny < World.h(mp) && nx >= 0 && nx < World.w(mp) && r[mp][ny][nx]) return true; }
        return false;
    }

    static boolean[][][] reach(int badges) {
        int nm = World.MAPS.length;
        boolean[][][] r = new boolean[nm][][];
        for (int mp = 0; mp < nm; mp++) r[mp] = new boolean[World.h(mp)][World.w(mp)];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{World.START_MAP, World.START_X, World.START_Y});
        r[World.START_MAP][World.START_Y][World.START_X] = true;
        int[][] d = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            int[] wp = World.warpAt(c[0], c[1], c[2]);
            if (wp != null && !r[wp[3]][wp[5]][wp[4]]) { r[wp[3]][wp[5]][wp[4]] = true; q.add(new int[]{wp[3], wp[4], wp[5]}); }
            for (int[] v : d) {
                int nx = c[1] + v[0], ny = c[2] + v[1];
                if (!World.walkable(c[0], nx, ny, badges) || World.npcAt(c[0], nx, ny) != null || r[c[0]][ny][nx]) continue;
                r[c[0]][ny][nx] = true;
                q.add(new int[]{c[0], nx, ny});
            }
        }
        return r;
    }

    /** 同等级、普通属性的平均一击伤害，看几下能打倒。 */
    static void balance() {
        Random rnd = new Random(1);
        for (int lv : new int[]{5, 10, 20, 30}) {
            double tot = 0; int cnt = 0, minH = 99, maxH = 0, sameStageMax = 0;
            for (int x = 0; x < Dex.N; x++) for (int y = 0; y < Dex.N; y++) {
                Mon u = new Mon(x, lv), t = new Mon(y, lv);
                Battle b = new Battle(new Mon[]{u}, new Mon[]{t}, true, false, rnd);
                int mv = b.best(u, t), id = Dex.moves(x)[mv];
                if (Dex.MOVE_POW[id] == 0) continue;
                int d = 0; for (int k = 0; k < 20; k++) d += b.damage(u, t, id, 0);
                double avg = d / 20.0;
                int hits = (int) Math.ceil(t.maxHp() / avg);
                if (Dex.STAGE[x] == Dex.STAGE[y]) sameStageMax = Math.max(sameStageMax, hits);
                tot += hits; cnt++; minH = Math.min(minH, hits); maxH = Math.max(maxH, hits);
            }
            double mean = tot / cnt;
            System.out.printf("lv %d: best-move hits to KO avg %.2f (min %d, max %d, same-stage max %d)%n", lv, mean, minH, maxH, sameStageMax);
            ok(sameStageMax <= 10, "same-stage max hits lv " + lv);
            ok(mean >= 2.2 && mean <= 5.5, "avg hits lv " + lv);
            ok(minH >= 1 && maxH <= 16, "hits range lv " + lv);
        }
    }

    /** 模拟：按正常进度的等级去挑战每个对手，看胜率；宝宝模式一定能赢、而且会结束。 */
    static void progression() {
        // 每个对手时的典型队伍：第一个伙伴（3 选 1）的等级 + 两个路上交到的朋友
        int[] starLv = {9, 13, 18, 23};
        int[][] friends = {{21, 6, 15, 6}, {9, 11, 21, 10}, {10, 16, 7, 16}, {10, 21, 12, 20, 14, 20}};
        Random rnd = new Random(7);
        for (int t = 0; t < 4; t++) {
            for (int babyI = 0; babyI < 2; babyI++) {
                boolean baby = babyI == 1;
                int totalWins = 0, N = 300, minRate = 100;
                StringBuilder per = new StringBuilder();
                for (int st = 0; st < 3; st++) {
                    int wins = 0;
                    for (int k = 0; k < N; k++) {
                        Mon[] team = new Mon[4];
                        team[0] = new Mon(Dex.STARTERS[st], starLv[t]);
                        int[] f = friends[t];
                        for (int i = 0; i < f.length / 2; i++) team[i + 1] = new Mon(f[i * 2], f[i * 2 + 1]);
                        for (Mon m : team) if (m != null) while (m.canEvolve()) m.evolve();
                        Mon[] foes = new Mon[World.TRAINER_TEAM[t].length];
                        for (int i = 0; i < foes.length; i++) foes[i] = new Mon(World.TRAINER_TEAM[t][i], World.TRAINER_LV[t][i]);
                        int r = fight(new Battle(team, foes, false, baby, rnd));
                        if (r < 0) { ok(false, "fight did not end t=" + t + " baby=" + baby); break; }
                        if (r == Battle.WIN) wins++;
                    }
                    int rate = wins * 100 / N;
                    minRate = Math.min(minRate, rate);
                    per.append(Dex.NAME[Dex.STARTERS[st]]).append(' ').append(rate).append("% ");
                    totalWins += wins;
                }
                double rate = totalWins * 100.0 / (3 * N);
                System.out.printf("trainer %d (%s) baby=%b: win %.0f%%  [%s]%n", t, World.TRAINER_BADGE[t], baby, rate, per);
                if (baby) ok(totalWins == 3 * N, "baby always wins trainer " + t);
                else { ok(rate >= 40 && rate <= 95, "normal win rate trainer " + t + " = " + rate); ok(minRate >= 20, "each starter can win trainer " + t); }
            }
        }
        // 野生：每个区域同级 1 对 1 的胜率，以及宝宝模式果果一次成功
        for (int mp = 1; mp <= 3; mp++) {
            int wins = 0, N = 600;
            for (int k = 0; k < N; k++) {
                int lv = World.WILD_MIN[mp] + rnd.nextInt(World.WILD_MAX[mp] - World.WILD_MIN[mp] + 1);
                Mon me = new Mon(Dex.STARTERS[k % 3], lv + 1);
                while (me.canEvolve()) me.evolve();
                Mon f = new Mon(World.pickWild(mp, rnd), lv);
                if (fight(new Battle(new Mon[]{me}, new Mon[]{f}, true, false, rnd)) == Battle.WIN) wins++;
            }
            System.out.printf("wild map %d 1v1 starter (+1 lv) win %.0f%%%n", mp, wins * 100.0 / N);
            ok(wins * 100.0 / N >= 55, "wild winnable map " + mp);
        }
        // 宝宝模式：等级差很多（5 级打冠军）也一定能自动打赢、不会僵住
        for (int t = 0; t < 4; t++) for (int k = 0; k < 50; k++) {
            Mon[] foes = new Mon[World.TRAINER_TEAM[t].length];
            for (int i = 0; i < foes.length; i++) foes[i] = new Mon(World.TRAINER_TEAM[t][i], World.TRAINER_LV[t][i] - 2);
            int r = fight(new Battle(new Mon[]{new Mon(Dex.STARTERS[k % 3], 5), null, null, null}, foes, false, true, rnd));
            if (r != Battle.WIN) { ok(false, "baby underleveled vs trainer " + t + " result " + r); break; }
        }
        Battle b = new Battle(new Mon[]{new Mon(0, 3)}, new Mon[]{new Mon(23, 16)}, true, true, rnd);
        b.doBerry();
        ok(b.result == Battle.FRIEND, "baby berry always befriends");
        // 经验：打到冠军前大概要打多少场野生
        int lv = 5, exp = 0, battles = 0;
        int[] areaLv = {3, 8, 14};
        int[] target = {9, 14, 19};
        for (int a = 0; a < 3; a++) while (lv < target[a]) { exp += Mon.expFor(areaLv[a], false); battles++; while (exp >= Mon.need(lv)) { exp -= Mon.need(lv); lv++; } }
        System.out.println("wild battles to reach lv 19 (from 5): " + battles);
        ok(battles >= 15 && battles <= 80, "grind amount");
    }

    /** 两边都用最好的招式打到结束；返回结果，卡住返回 -1。 */
    static int fight(Battle b) {
        for (int turn = 0; turn < 600; turn++) {
            if (b.result != Battle.NONE) return b.result;
            if (b.needSwitch) { b.doSwitch(b.firstReady()); continue; }
            if (!b.mine().ready()) { b.doWait(); continue; }
            b.doMove(b.autoMove());
        }
        return -1;
    }

    static void save() {
        Save g = new Save();
        g.map = 2; g.x = 11; g.y = 11; g.dir = 1; g.badges = 2; g.berries = 7; g.champ = 0;
        g.add(new Mon(0, 9)); g.add(new Mon(9, 12)); g.add(new Mon(23, 20));
        g.team[1].hp = 3; g.team[1].exp = 17;
        g.add(new Mon(3, 4)); g.add(new Mon(6, 5));
        g.see(19);
        String s = g.encode();
        System.out.println("save: " + s + " (" + s.length() + " chars)");
        Save h = Save.decode(s);
        ok(h != null && h.encode().equals(s), "save round trip");
        ok(h != null && h.box.size() == 1 && h.teamSize() == 4, "team/box sizes");
        ok(h != null && h.seen(19) && !h.owned(19) && h.owned(23), "dex bits");
        ok(Save.decode("garbage") == null && Save.decode("m1|x") == null && Save.decode(null) == null, "bad saves rejected");
        // 坏坐标 → 回到大树下
        String bad = s.replaceFirst("m1\\|2\\|11\\|11", "m1|2|7|7");
        Save k = Save.decode(bad);
        ok(k != null && k.map == World.TREE_MAP && k.y == World.TREE_Y + 1, "bad position falls back to tree");
    }
}
