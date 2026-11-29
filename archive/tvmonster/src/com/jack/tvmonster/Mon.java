package com.jack.tvmonster;

/** 一只小怪物（纯 Java）。hp = 0 表示累得睡着了。 */
final class Mon {
    static final int MAX_LV = 50;
    static final int ST_NONE = 0, ST_SLEEPY = 1, ST_DIZZY = 2;

    int sp, lv, exp, hp;
    // 战斗里临时用的，不存档
    int status, statusTurns, atkUp, defUp, rest;

    Mon(int sp, int lv) {
        this.sp = sp;
        this.lv = Math.max(1, Math.min(MAX_LV, lv));
        hp = maxHp();
    }

    int maxHp() { return 10 + lv + Dex.B_HP[sp] * lv / 25; }
    int atk() { return 5 + Dex.B_ATK[sp] * lv / 25; }
    int def() { return 5 + Dex.B_DEF[sp] * lv / 25; }
    int spd() { return 5 + Dex.B_SPD[sp] * lv / 25; }
    int elem() { return Dex.ELEM[sp]; }
    String name() { return Dex.NAME[sp]; }

    /** 升到下一级要的经验。 */
    static int need(int lv) { return 8 + lv * 4; }

    /** 打赢一只 lv 级的对手得到的经验。 */
    static int expFor(int foeLv, boolean trainer) {
        int e = 6 + foeLv * 3;
        return trainer ? e * 3 / 2 : e;
    }

    /** 加经验，返回升了几级。升级时加上多出来的血量。 */
    int gainExp(int e) {
        if (lv >= MAX_LV) return 0;
        exp += e;
        int ups = 0;
        while (lv < MAX_LV && exp >= need(lv)) {
            exp -= need(lv);
            int oldMax = maxHp();
            lv++;
            ups++;
            if (hp > 0) hp = Math.min(maxHp(), hp + maxHp() - oldMax);
        }
        if (lv >= MAX_LV) exp = 0;
        return ups;
    }

    boolean canEvolve() { return Dex.EVO_TO[sp] >= 0 && lv >= Dex.EVO_LV[sp]; }

    void evolve() {
        if (!canEvolve()) return;
        int oldMax = maxHp();
        sp = Dex.EVO_TO[sp];
        if (hp > 0) hp = Math.min(maxHp(), hp + maxHp() - oldMax);
    }

    void healAll() { hp = maxHp(); clearBattle(); }

    void clearBattle() { status = ST_NONE; statusTurns = 0; atkUp = 0; defUp = 0; rest = 0; }

    boolean ready() { return hp > 0 && rest == 0; }

    String encode() { return sp + "." + lv + "." + exp + "." + hp; }

    static Mon decode(String s) {
        String[] p = s.split("\\.");
        if (p.length != 4) throw new IllegalArgumentException(s);
        int sp = Integer.parseInt(p[0]);
        if (sp < 0 || sp >= Dex.N) throw new IllegalArgumentException(s);
        Mon m = new Mon(sp, Integer.parseInt(p[1]));
        m.exp = Math.max(0, Integer.parseInt(p[2]));
        m.hp = Math.max(0, Math.min(m.maxHp(), Integer.parseInt(p[3])));
        return m;
    }
}
