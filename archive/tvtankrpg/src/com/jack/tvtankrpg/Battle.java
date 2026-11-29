package com.jack.tvtankrpg;

import java.util.ArrayList;
import java.util.Random;

/**
 * 回合制战斗的规则（纯 Java，test/Sim.java 用它模拟平衡）。
 * 玩家只给小星下命令（攻击 / 主炮 / 道具 / 逃跑），小美和豆豆自动行动；然后怪物行动。
 * 坐在坦克里时怪物只能打坦克，坦克被打坏（冒烟）后才会打到人。全员晕倒算输（回旅馆休息，不叫“失败”）。
 * round() 立刻结算，并返回一串事件给画面按顺序播放。
 */
final class Battle {
    static final int HERO = 0, FRIEND = 1, DOG = 2, TANK = 3, ENEMY = 10;
    static final int C_ATTACK = 0, C_CANNON = 1, C_ITEM = 2, C_FLEE = 3;
    static final int EV_MSG = 0, EV_GUN = 1, EV_CANNON = 2, EV_MELEE = 3, EV_ENEMY = 4, EV_MISS = 5, EV_KO = 6,
            EV_FAINT = 7, EV_TANKDOWN = 8, EV_HEAL = 9, EV_SHELLS = 10, EV_FLEE = 11, EV_WIN = 12, EV_LOSE = 13,
            EV_LEVEL = 14, EV_SPLASH = 15, EV_BIG = 16;

    static final class Ev {
        final int type, src, dst, val; final String msg;
        Ev(int type, int src, int dst, int val, String msg) { this.type = type; this.src = src; this.dst = dst; this.val = val; this.msg = msg; }
    }

    static final class Enemy {
        int id, hp, max, atk, def, exp, gold, kind;
        boolean alive = true;
        String name;
    }

    final GameState g;
    final Enemy[] en;
    final boolean boss, baby;
    final int bossIdx;
    final Random rnd;
    int outcome, rounds, gainExp, gainGold, friendFix = -9;

    Battle(GameState g, int[] ids, boolean baby, Random rnd) {
        this.g = g; this.baby = baby; this.rnd = rnd;
        en = new Enemy[ids.length];
        boolean b = false;
        int bi = -1;
        int[] seen = new int[32];
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i];
            Enemy e = new Enemy();
            e.id = id; e.kind = Data.M_KIND[id];
            float k = baby ? (Data.isBoss(id) ? 0.55f : 0.6f) : 1f;
            e.max = e.hp = Math.max(1, Math.round(Data.M_HP[id] * k));
            e.atk = Math.max(1, Math.round(Data.M_ATK[id] * (baby ? 0.55f : 1f)));
            e.def = Math.round(Data.M_DEF[id] * (baby ? 0.6f : 1f));
            e.exp = Data.M_EXP[id];
            e.gold = Data.M_GOLD[id] * (baby ? 2 : 1);
            seen[id]++;
            e.name = Data.M_NAME[id] + (countOf(ids, id) > 1 ? String.valueOf((char) ('A' + seen[id] - 1)) : "");
            if (Data.isBoss(id)) { b = true; bi = id - Data.BOSS_FIRST; }
            en[i] = e;
        }
        boss = b; bossIdx = bi;
    }

    /** 按区域随机一组怪（1~3 只，宝宝模式最多 2 只）。 */
    static int[] rollGroup(int area, Random rnd, boolean baby) {
        int[] table = Data.AREA_MON[Math.max(0, Math.min(Data.AREA_MON.length - 1, area))];
        int maxN = Data.AREA_MAXN[Math.max(0, Math.min(Data.AREA_MAXN.length - 1, area))];
        if (baby) maxN = Math.min(2, maxN);
        int n = 1 + rnd.nextInt(maxN);
        if (n == 3 && rnd.nextFloat() < 0.5f) n = 2;   // 三只的少一点
        int[] ids = new int[n];
        for (int i = 0; i < n; i++) ids[i] = table[rnd.nextInt(table.length)];
        return ids;
    }

    private static int countOf(int[] a, int v) { int n = 0; for (int x : a) if (x == v) n++; return n; }

    boolean tankOk() { return g.inTank && g.tankHp > 0; }
    boolean hasFriend() { return g.has(GameState.F_FRIEND); }
    boolean hasDog() { return g.has(GameState.F_DOG); }
    int aliveCount() { int n = 0; for (Enemy e : en) if (e.alive) n++; return n; }

    int firstAlive() { for (int i = 0; i < en.length; i++) if (en[i].alive) return i; return -1; }

    private float r() { return 0.85f + rnd.nextFloat() * 0.3f; }

    private int dmg(float atk, int def) { return Math.max(1, Math.round(atk * r() - def * 0.5f)); }

    // ---------------------------------------------------------------- 一回合
    ArrayList<Ev> round(int cmd, int target, int item) {
        ArrayList<Ev> ev = new ArrayList<>();
        rounds++;
        if (target < 0 || target >= en.length || !en[target].alive) target = firstAlive();
        boolean allyTurns = true;
        if (g.heroHp > 0) {
            switch (cmd) {
                case C_CANNON:
                    if (tankOk() && (g.shells > 0 || baby)) {
                        if (!baby) g.shells--;
                        Enemy e = en[target];
                        int d = dmg(g.cannonPow(), e.def);
                        ev.add(new Ev(EV_CANNON, HERO, ENEMY + target, d, "小星：主炮，发射！"));
                        hit(ev, target, d);
                        // 爆炸波及旁边的怪：三成伤害
                        for (int i = 0; i < en.length; i++) {
                            if (i == target || !en[i].alive) continue;
                            int sd = Math.max(1, d * 3 / 10);
                            ev.add(new Ev(EV_SPLASH, HERO, ENEMY + i, sd, null));
                            hit(ev, i, sd);
                        }
                        break;
                    }
                    // 没炮弹 / 坦克坏了：改成普通攻击
                    ev.add(new Ev(EV_MSG, HERO, 0, 0, tankOk() ? "没有炮弹啦！" : "坦克坏了，用不了主炮！"));
                    // fall through
                case C_ATTACK: {
                    Enemy e = en[target];
                    if (tankOk()) {
                        int d = dmg(g.gunPow(), e.def);
                        ev.add(new Ev(EV_GUN, HERO, ENEMY + target, d, "小星：机关枪，哒哒哒！"));
                        hit(ev, target, d);
                    } else {
                        int d = dmg(g.heroAtk(), e.def);
                        ev.add(new Ev(EV_MELEE, HERO, ENEMY + target, d, "小星：弹弓，啪！"));
                        hit(ev, target, d);
                    }
                    break;
                }
                case C_ITEM:
                    useItem(ev, item, HERO);
                    break;
                case C_FLEE:
                    allyTurns = false;
                    if (boss) {
                        ev.add(new Ev(EV_MSG, HERO, 0, 0, "悬赏怪挡住了路，逃不掉！"));
                    } else if (rnd.nextFloat() < (baby ? 0.95f : g.inTank && g.tankHp > 0 ? g.fleeChance() : 0.55f)) {
                        ev.add(new Ev(EV_FLEE, HERO, 0, 0, "溜啦溜啦～"));
                        outcome = 3;
                        return ev;
                    } else {
                        ev.add(new Ev(EV_MSG, HERO, 0, 0, "没跑掉！"));
                    }
                    break;
            }
            if (checkWin(ev)) return ev;
        } else {
            ev.add(new Ev(EV_MSG, HERO, 0, 0, "小星晕倒了，动不了……"));
        }
        if (allyTurns) {
            if (hasFriend() && g.friendHp > 0) {
                if (tankOk() && g.tankHp < g.tankMax() * 40 / 100 && rounds - friendFix >= 2) {
                    friendFix = rounds;
                    int heal = Math.min(g.tankMax() - g.tankHp, Math.max(15, g.tankMax() * 15 / 100));
                    g.tankHp += heal;
                    ev.add(new Ev(EV_HEAL, FRIEND, TANK, heal, "小美：我来修一修！"));
                } else {
                    int t = pick();
                    Enemy e = en[t];
                    int d = tankOk() ? dmg(4 + g.friendAtk() * 0.8f, e.def) : dmg(g.friendAtk(), e.def);
                    ev.add(new Ev(tankOk() ? EV_GUN : EV_MELEE, FRIEND, ENEMY + t, d, tankOk() ? "小美：副炮，嘭！" : "小美：扳手敲敲！"));
                    hit(ev, t, d);
                }
                if (checkWin(ev)) return ev;
            }
            if (hasDog() && g.dogHp > 0) {
                int t = pick();
                Enemy e = en[t];
                int d = dmg(g.dogAtk(), e.def);
                ev.add(new Ev(EV_MELEE, DOG, ENEMY + t, d, "豆豆：汪！咬一口！"));
                hit(ev, t, d);
                if (checkWin(ev)) return ev;
            }
        }
        // 怪物行动
        for (int i = 0; i < en.length; i++) {
            Enemy e = en[i];
            if (!e.alive) continue;
            int acts = Data.isBoss(e.id) && e.id >= Data.BOSS_FIRST + 2 ? 2 : 1;
            for (int a = 0; a < acts; a++) {
                boolean big = Data.isBoss(e.id) && a == 0 && rounds % 3 == 0;
                float atk = e.atk * (big ? 1.6f : 1f) * (acts == 2 ? 0.7f : 1f);
                String msg = big ? e.name + " 使出了「" + Data.BOSS_MOVE[e.id - Data.BOSS_FIRST] + "」！" : e.name + " " + Data.verb(e.kind);
                if (tankOk()) {
                    if (rnd.nextFloat() < g.tankDodge() && !big) {
                        ev.add(new Ev(EV_MISS, ENEMY + i, TANK, 0, msg));
                        continue;
                    }
                    int d = Math.max(1, Math.round(atk * r() - g.tankDef() * 0.6f));
                    g.tankHp = Math.max(0, g.tankHp - d);
                    ev.add(new Ev(big ? EV_BIG : EV_ENEMY, ENEMY + i, TANK, d, msg));
                    if (g.tankHp == 0) ev.add(new Ev(EV_TANKDOWN, ENEMY + i, TANK, 0, "坦克冒烟了！大家小心！"));
                } else {
                    int who = pickHuman();
                    if (who < 0) break;
                    if (who == DOG && rnd.nextFloat() < 0.2f && !big) {
                        ev.add(new Ev(EV_MISS, ENEMY + i, DOG, 0, msg));
                        continue;
                    }
                    int def = who == HERO ? g.heroDef() : who == FRIEND ? g.friendDef() : g.dogDef();
                    int d = Math.max(1, Math.round(atk * r() - def * 0.6f));
                    int hp = Math.max(0, humanHp(who) - d);
                    setHumanHp(who, hp);
                    ev.add(new Ev(big ? EV_BIG : EV_ENEMY, ENEMY + i, who, d, msg));
                    if (hp == 0) ev.add(new Ev(EV_FAINT, ENEMY + i, who, 0, nameOf(who) + " 晕倒了……"));
                    if (pickHuman() < 0) {
                        outcome = 2;
                        ev.add(new Ev(EV_LOSE, 0, 0, 0, "差一点点！大家累坏了……"));
                        return ev;
                    }
                }
            }
        }
        return ev;
    }

    static String nameOf(int who) { return who == HERO ? "小星" : who == FRIEND ? "小美" : who == DOG ? "豆豆" : "坦克"; }

    int humanHp(int who) { return who == HERO ? g.heroHp : who == FRIEND ? g.friendHp : g.dogHp; }

    void setHumanHp(int who, int hp) {
        if (who == HERO) g.heroHp = hp; else if (who == FRIEND) g.friendHp = hp; else g.dogHp = hp;
    }

    /** 随机挑一个还醒着的人（小星多挨一点）。没有就返回 -1。 */
    private int pickHuman() {
        int[] c = new int[3];
        int n = 0;
        if (g.heroHp > 0) c[n++] = HERO;
        if (hasFriend() && g.friendHp > 0) c[n++] = FRIEND;
        if (hasDog() && g.dogHp > 0) c[n++] = DOG;
        if (n == 0) return -1;
        return c[rnd.nextInt(n)];
    }

    /** 队友挑目标：血最少的怪。 */
    private int pick() {
        int best = -1;
        for (int i = 0; i < en.length; i++) if (en[i].alive && (best < 0 || en[i].hp < en[best].hp)) best = i;
        return best;
    }

    private void hit(ArrayList<Ev> ev, int i, int d) {
        Enemy e = en[i];
        e.hp = Math.max(0, e.hp - d);
        if (e.hp == 0 && e.alive) {
            e.alive = false;
            ev.add(new Ev(EV_KO, HERO, ENEMY + i, 0, e.name + " 变成星星飞走啦！"));
        }
    }

    private boolean checkWin(ArrayList<Ev> ev) {
        if (aliveCount() > 0) return false;
        outcome = 1;
        for (Enemy e : en) { gainExp += e.exp; gainGold += e.gold; }
        g.exp += gainExp; g.gold += gainGold;
        ev.add(new Ev(EV_WIN, 0, 0, 0, "胜利！经验 +" + gainExp + "　金币 +" + gainGold));
        while (g.lv < GameState.MAX_LV && g.exp >= g.expNext()) {
            g.lv++;
            g.healHumans();
            ev.add(new Ev(EV_LEVEL, 0, 0, g.lv, "升级啦！大家升到 Lv " + g.lv + "！"));
        }
        // 晕倒的伙伴打赢后醒过来
        if (g.heroHp == 0) g.heroHp = 1;
        if (g.friendHp == 0) g.friendHp = 1;
        if (g.dogHp == 0) g.dogHp = 1;
        return true;
    }

    /** 用道具。没有这个道具时只给一句话。 */
    void useItem(ArrayList<Ev> ev, int item, int who) {
        if (item < 0 || item >= g.items.length || g.items[item] <= 0) {
            ev.add(new Ev(EV_MSG, who, 0, 0, "没有这个道具啦！"));
            return;
        }
        g.items[item]--;
        String nm = Data.ITEM_NAME[item];
        switch (item) {
            case Data.IT_REPAIR: case Data.IT_BIGREPAIR: {
                int add = item == Data.IT_BIGREPAIR ? g.tankMax() : Math.max(60, g.tankMax() / 2);
                int heal = Math.min(g.tankMax() - g.tankHp, add);
                g.tankHp += heal;
                ev.add(new Ev(EV_HEAL, who, TANK, heal, "用了" + nm + "，坦克修好了！"));
                break;
            }
            case Data.IT_RICE: {
                int a = Math.min(g.heroMax() - g.heroHp, g.heroMax() / 2);
                g.heroHp += a;
                if (hasFriend()) g.friendHp = Math.min(g.friendMax(), g.friendHp + g.friendMax() / 2);
                if (hasDog()) g.dogHp = Math.min(g.dogMax(), g.dogHp + g.dogMax() / 2);
                ev.add(new Ev(EV_HEAL, who, HERO, Math.max(1, a), "大家吃了饭团，精神百倍！"));
                break;
            }
            case Data.IT_SHELLS:
                g.shells = Math.min(g.shellMax(), g.shells + 10);
                ev.add(new Ev(EV_SHELLS, who, TANK, 10, "装上了 10 发炮弹！"));
                break;
        }
    }

    // ---------------------------------------------------------------- 自动战斗（宝宝模式发呆时 / 模拟测试）
    /** 返回 {命令, 目标, 道具}。 */
    int[] ai() {
        int t = firstAlive();
        int strongest = t;
        int totalHp = 0;
        for (int i = 0; i < en.length; i++) {
            if (!en[i].alive) continue;
            totalHp += en[i].hp;
            if (en[i].hp > en[strongest].hp) strongest = i;
        }
        if (g.inTank) {
            if (g.tankHp == 0 && (g.items[Data.IT_REPAIR] > 0 || g.items[Data.IT_BIGREPAIR] > 0))
                return new int[]{C_ITEM, t, g.items[Data.IT_REPAIR] > 0 ? Data.IT_REPAIR : Data.IT_BIGREPAIR};
            if (g.tankHp > 0 && g.tankHp < g.tankMax() * 3 / 10 && !(hasFriend() && g.friendHp > 0)) {
                if (g.items[Data.IT_REPAIR] > 0) return new int[]{C_ITEM, t, Data.IT_REPAIR};
                if (g.items[Data.IT_BIGREPAIR] > 0) return new int[]{C_ITEM, t, Data.IT_BIGREPAIR};
            }
        }
        boolean exposed = !tankOk();
        if (exposed && g.items[Data.IT_RICE] > 0) {
            boolean low = g.heroHp < g.heroMax() * 35 / 100 || (hasFriend() && g.friendHp == 0) || (hasDog() && g.dogHp == 0);
            if (low) return new int[]{C_ITEM, t, Data.IT_RICE};
        }
        if (tankOk()) {
            if (g.shells == 0 && !baby && boss && g.items[Data.IT_SHELLS] > 0) return new int[]{C_ITEM, t, Data.IT_SHELLS};
            int gunGuess = Math.max(1, g.gunPow() - en[t].def / 2);
            if ((g.shells > 0 || baby) && (boss || totalHp > gunGuess * 2 || aliveCount() >= 3)) return new int[]{C_CANNON, strongest, 0};
        }
        // 能一下打倒的先打
        int best = t;
        for (int i = 0; i < en.length; i++) if (en[i].alive && en[i].hp < en[best].hp) best = i;
        return new int[]{C_ATTACK, best, 0};
    }
}
