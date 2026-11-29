package com.jack.tvtankrpg;

/**
 * 存档里的全部状态（纯 Java）。能力值都由等级 / 车库等级算出来，存档只存最少的数字。
 * 存档格式：逗号分隔的一串整数，第一个是版本号。
 */
final class GameState {
    static final int F_FINAL = 1 << 5, F_DOG = 1 << 6, F_FRIEND = 1 << 7, F_CLEAR = 1 << 9;
    static final int VERSION = 1;

    int map, x, y, dir = 0;          // dir：0 上 1 右 2 下 3 左
    boolean inTank;
    int tankMap, tankX, tankY;
    int lv = 1, exp, gold;
    int heroHp, friendHp, dogHp, tankHp, shells;
    int cannon = 1, armor = 1, engine = 1;
    final int[] items = new int[4];
    int flags, chests, innTown = 1, playSec;

    static GameState fresh() {
        GameState g = new GameState();
        g.map = MapData.TOWN1; g.x = 9; g.y = 7; g.dir = 2;
        g.tankMap = MapData.OVER; g.tankX = MapData.TOWN_GATE_X[1]; g.tankY = MapData.TOWN_GATE_Y[1];
        g.gold = 60; g.shells = 12;
        g.items[Data.IT_REPAIR] = 2; g.items[Data.IT_RICE] = 2;
        g.heroHp = g.heroMax(); g.friendHp = g.friendMax(); g.dogHp = g.dogMax(); g.tankHp = g.tankMax();
        return g;
    }

    boolean has(int f) { return (flags & f) != 0; }
    boolean bossDone(int i) { return (flags & (1 << i)) != 0; }
    int bossesDone() { int n = 0; for (int i = 0; i < 6; i++) if (bossDone(i)) n++; return n; }

    // ---------------------------------------------------------------- 能力值
    int heroMax() { return 34 + 9 * lv; }
    int heroAtk() { return 7 + 3 * lv; }
    int heroDef() { return 2 + lv * 3 / 2; }
    int friendMax() { return 28 + 8 * lv; }
    int friendAtk() { return 5 + 3 * lv; }
    int friendDef() { return 2 + lv; }
    int dogMax() { return 24 + 7 * lv; }
    int dogAtk() { return 6 + 3 * lv; }
    int dogDef() { return 1 + lv; }
    int tankMax() { return 100 + 70 * (armor - 1); }
    int tankDef() { return 3 + 4 * (armor - 1); }
    int cannonPow() { return 34 + 24 * (cannon - 1); }
    int gunPow() { return 6 + 4 * cannon + heroAtk() / 2; }
    int engineSpd() { return 4 + 3 * (engine - 1); }
    float fleeChance() { return Math.min(0.95f, 0.5f + 0.06f * engine); }
    float tankDodge() { return 0.03f + 0.02f * engine; }
    int shellMax() { return 99; }

    /** 升到 lv 级一共要多少经验。 */
    static int expFor(int lv) { return lv <= 1 ? 0 : 6 * (lv - 1) * (lv - 1) * (lv + 2) / 2 + 10 * (lv - 1); }
    int expNext() { return expFor(lv + 1); }
    static final int MAX_LV = 30;

    void healHumans() { heroHp = heroMax(); friendHp = friendMax(); dogHp = dogMax(); }

    // ---------------------------------------------------------------- 存档
    String save() {
        int[] v = {VERSION, map, x, y, dir, inTank ? 1 : 0, tankMap, tankX, tankY, lv, exp, gold,
                heroHp, friendHp, dogHp, tankHp, shells, cannon, armor, engine,
                items[0], items[1], items[2], items[3], flags, chests, innTown, playSec};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length; i++) { if (i > 0) sb.append(','); sb.append(v[i]); }
        return sb.toString();
    }

    static GameState load(String s) {
        if (s == null || s.length() == 0) return null;
        try {
            String[] p = s.split(",");
            if (p.length < 28 || Integer.parseInt(p[0]) != VERSION) return null;
            int[] v = new int[p.length];
            for (int i = 0; i < p.length; i++) v[i] = Integer.parseInt(p[i].trim());
            GameState g = new GameState();
            int k = 1;
            g.map = v[k++]; g.x = v[k++]; g.y = v[k++]; g.dir = v[k++]; g.inTank = v[k++] != 0;
            g.tankMap = v[k++]; g.tankX = v[k++]; g.tankY = v[k++];
            g.lv = v[k++]; g.exp = v[k++]; g.gold = v[k++];
            g.heroHp = v[k++]; g.friendHp = v[k++]; g.dogHp = v[k++]; g.tankHp = v[k++]; g.shells = v[k++];
            g.cannon = v[k++]; g.armor = v[k++]; g.engine = v[k++];
            for (int i = 0; i < 4; i++) g.items[i] = v[k++];
            g.flags = v[k++]; g.chests = v[k++]; g.innTown = v[k++]; g.playSec = v[k];
            if (g.map < 0 || g.map > MapData.FORT || g.tankMap < 0 || g.tankMap > MapData.FORT) return null;
            if (g.x < 0 || g.y < 0 || g.x >= MapData.w(g.map) || g.y >= MapData.h(g.map)) return null;
            if (g.lv < 1 || g.lv > MAX_LV || g.cannon < 1 || g.cannon > Data.MAX_LV || g.armor < 1 || g.armor > Data.MAX_LV
                    || g.engine < 1 || g.engine > Data.MAX_LV || g.innTown < 1 || g.innTown > 4) return null;
            if (g.tankX < 0 || g.tankY < 0 || g.tankX >= MapData.w(g.tankMap) || g.tankY >= MapData.h(g.tankMap)) {
                g.tankMap = MapData.OVER; g.tankX = MapData.TOWN_GATE_X[g.innTown]; g.tankY = MapData.TOWN_GATE_Y[g.innTown]; g.inTank = false;
            }
            g.heroHp = clamp(g.heroHp, 0, g.heroMax()); g.friendHp = clamp(g.friendHp, 0, g.friendMax());
            g.dogHp = clamp(g.dogHp, 0, g.dogMax()); g.tankHp = clamp(g.tankHp, 0, g.tankMax());
            return g;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
