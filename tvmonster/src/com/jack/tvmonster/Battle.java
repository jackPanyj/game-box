package com.jack.tvmonster;

import java.util.ArrayList;
import java.util.Random;

/**
 * 回合制对战的规则（纯 Java，不画东西）。每个回合把要演出来的事情按顺序放进 evs，界面一条条播放。
 * 模型数据（血量、状态、经验）在这里立刻改好，事件里带着播放时要显示的数值。
 */
final class Battle {
    static final int EV_MSG = 0, EV_ATTACK = 1, EV_HIT = 2, EV_STATUS = 3, EV_FAINT = 4, EV_SWITCH = 5,
            EV_BERRY = 6, EV_FRIEND = 7, EV_LEVEL = 8, EV_HEAL = 9, EV_WOBBLE = 10, EV_SNOOZE = 11, EV_STATUP = 12, EV_MISS = 13;
    static final int NONE = 0, WIN = 1, LOSE = 2, RUN = 3, FRIEND = 4;

    static final class Ev {
        int type, side, a, b; String text;
        Ev(int type, int side, int a, int b, String text) { this.type = type; this.side = side; this.a = a; this.b = b; this.text = text; }
    }

    final Mon[] party;     // 自己的队伍（最多 4 只，可能有 null）
    final Mon[] foes;
    final boolean wild, baby;
    final Random rnd;
    int me, foe, result = NONE, turns;
    boolean needSwitch;
    int expGot;
    final ArrayList<Ev> evs = new ArrayList<>();

    Battle(Mon[] party, Mon[] foes, boolean wild, boolean baby, Random rnd) {
        this.party = party; this.foes = foes; this.wild = wild; this.baby = baby; this.rnd = rnd;
        for (Mon m : party) if (m != null) { int hp = m.hp; m.clearBattle(); m.hp = hp; }
        for (Mon m : foes) m.clearBattle();
        me = firstReady();
        if (me < 0) me = 0;
        foe = 0;
    }

    Mon mine() { return party[me]; }
    Mon theirs() { return foes[foe]; }

    int firstReady() {
        for (int i = 0; i < party.length; i++) if (party[i] != null && party[i].ready()) return i;
        return -1;
    }

    private void ev(int type, int side, int a, int b, String text) { evs.add(new Ev(type, side, a, b, text)); }
    private void msg(String s) { ev(EV_MSG, 0, 0, 0, s); }

    // ------------------------------------------------------------ 玩家的选择

    void doMove(int mi) {
        evs.clear();
        turns++;
        int fm = foeChoice();
        Mon a = mine(), b = theirs();
        // 宝宝模式：自己的伙伴总是先出手（休息回来也能先打一下）
        boolean meFirst = baby || a.spd() > b.spd() || (a.spd() == b.spd() && rnd.nextBoolean());
        if (meFirst) { act(0, mi); if (going()) act(1, fm); }
        else { act(1, fm); if (going()) act(0, mi); }
        endTurn();
    }

    /** 宝宝模式：自己的伙伴都在休息时，跳过这一回合。 */
    void doWait() {
        evs.clear();
        turns++;
        msg(mine().name() + " 在旁边休息，等一等…");
        endTurn();
    }

    /** 喂果果交朋友（只能对野生的）。 */
    void doBerry() {
        evs.clear();
        turns++;
        Mon b = theirs();
        ev(EV_BERRY, 1, 0, 0, null);
        msg(b.name() + " 闻了闻果果，吃了一口…");
        if (rnd.nextFloat() < berryChance()) {
            ev(EV_FRIEND, 1, 0, 0, null);
            msg(b.name() + " 想和你做朋友！");
            result = FRIEND;
            return;
        }
        msg(b.name() + " 还有点害羞，再试试吧！");
        act(1, foeChoice());
        endTurn();
    }

    float berryChance() {
        if (baby) return 1f;
        Mon b = theirs();
        float c = 0.3f + 0.5f * (1 - b.hp / (float) b.maxHp());
        if (b.status != Mon.ST_NONE) c += 0.15f;
        c -= Math.max(0, b.lv - mine().lv) * 0.03f;
        return Math.max(0.15f, Math.min(0.95f, c));
    }

    /** 换伙伴。forced = 上一只累倒了必须换，对手这回合不出手。 */
    void doSwitch(int idx) {
        evs.clear();
        boolean forced = needSwitch;
        needSwitch = false;
        Mon old = mine();
        old.atkUp = 0; old.defUp = 0;
        me = idx;
        ev(EV_SWITCH, 0, idx, 0, null);
        msg((forced ? "加油，" : "回来吧 " + old.name() + "！上吧，") + mine().name() + "！");
        if (!forced) { turns++; act(1, foeChoice()); endTurn(); }
    }

    void doRun() {
        evs.clear();
        if (!wild) { msg("这是比赛，要坚持到底哦！"); return; }
        msg("悄悄地离开了，下次再来玩吧～");
        result = RUN;
    }

    private boolean going() { return result == NONE && !needSwitch && mine().ready() && theirs().hp > 0; }

    // ------------------------------------------------------------ 出手

    private void act(int side, int mi) {
        Mon u = side == 0 ? mine() : theirs();
        Mon t = side == 0 ? theirs() : mine();
        if (!u.ready()) return;
        if (side == 1 && !t.ready()) { msg(u.name() + " 等着你的伙伴回来。"); return; }
        if (u.status == Mon.ST_SLEEPY) {
            if (u.statusTurns > 0) {
                u.statusTurns--;
                ev(EV_SNOOZE, side, 0, 0, null);
                msg(u.name() + " 困困的，打了个哈欠…💤");
                return;
            }
            u.status = Mon.ST_NONE;
            ev(EV_STATUS, side, Mon.ST_NONE, 0, null);
            msg(u.name() + " 醒过来啦！");
        }
        if (u.status == Mon.ST_DIZZY) {
            u.statusTurns--;
            boolean wobble = rnd.nextFloat() < 0.35f;
            if (u.statusTurns <= 0) { u.status = Mon.ST_NONE; ev(EV_STATUS, side, Mon.ST_NONE, 0, null); }
            if (wobble) {
                ev(EV_WOBBLE, side, 0, 0, null);
                msg(u.name() + " 晕乎乎地转了个圈～");
                return;
            }
        }
        int mv = Dex.moves(u.sp)[mi];
        msg(u.name() + " 使出了「" + Dex.MOVE_NAME[mv] + "」！");
        ev(EV_ATTACK, side, mv, 0, null);
        int fx = Dex.MOVE_FX[mv], pow = Dex.MOVE_POW[mv];
        boolean selfFx = fx == Dex.FX_HEAL || fx == Dex.FX_GUARD || fx == Dex.FX_POWER;
        if (!(pow == 0 && selfFx) && rnd.nextInt(100) >= Dex.MOVE_ACC[mv]) {
            ev(EV_MISS, 1 - side, 0, 0, null);
            msg("没碰到，差一点点！");
            return;
        }
        if (pow > 0) {
            float m = Dex.mult(Dex.MOVE_ELEM[mv], t.elem());
            int dmg = damage(u, t, mv, side);
            t.hp = Math.max(0, t.hp - dmg);
            ev(EV_HIT, 1 - side, t.hp, m > 1 ? 1 : m < 1 ? -1 : 0, null);
            if (m > 1) msg("效果超好！");
            else if (m < 1) msg("效果一般般…");
            if (t.hp <= 0) { faint(1 - side); return; }
            if (fx != Dex.FX_NONE && rnd.nextInt(100) < Dex.MOVE_FX_CHANCE[mv]) effect(u, t, fx, side);
        } else effect(u, t, fx, side);
    }

    private void effect(Mon u, Mon t, int fx, int side) {
        switch (fx) {
            case Dex.FX_SLEEPY:
            case Dex.FX_DIZZY:
                if (t.status != Mon.ST_NONE || t.hp <= 0) { msg(t.name() + " 没有受到影响。"); return; }
                t.status = fx == Dex.FX_SLEEPY ? Mon.ST_SLEEPY : Mon.ST_DIZZY;
                t.statusTurns = fx == Dex.FX_SLEEPY ? 1 + rnd.nextInt(2) : 2 + rnd.nextInt(2);
                ev(EV_STATUS, 1 - side, t.status, 0, null);
                msg(t.name() + (fx == Dex.FX_SLEEPY ? " 变得困困的 💤" : " 变得晕乎乎 💫"));
                return;
            case Dex.FX_HEAL: {
                int add = Math.max(1, u.maxHp() * 40 / 100);
                if (u.hp >= u.maxHp()) { msg(u.name() + " 已经精神满满啦。"); return; }
                u.hp = Math.min(u.maxHp(), u.hp + add);
                ev(EV_HEAL, side, u.hp, 0, null);
                msg(u.name() + " 恢复了精神！");
                return;
            }
            case Dex.FX_GUARD:
            case Dex.FX_POWER: {
                boolean g = fx == Dex.FX_GUARD;
                if ((g ? u.defUp : u.atkUp) >= 2) { msg(u.name() + " 已经很厉害啦。"); return; }
                if (g) u.defUp++; else u.atkUp++;
                ev(EV_STATUP, side, g ? 1 : 0, 0, null);
                msg(u.name() + (g ? " 变得更结实了！" : " 浑身充满力气！"));
                return;
            }
        }
    }

    int damage(Mon u, Mon t, int mv, int side) {
        float a = u.atk() * (1 + 0.25f * u.atkUp), d = t.def() * (1 + 0.25f * t.defUp);
        float base = ((2f * u.lv / 5 + 2) * Dex.MOVE_POW[mv] * a / d) / 30f + 2;
        float m = Dex.mult(Dex.MOVE_ELEM[mv], t.elem());
        if (Dex.MOVE_ELEM[mv] == u.elem()) m *= 1.2f;   // 自己属性的招式更顺手
        if (baby) m *= side == 0 ? 1.25f : 0.6f;
        int dmg = Math.max(1, Math.round(base * m * (0.85f + 0.15f * rnd.nextFloat())));
        // 宝宝模式：等级差很多也能慢慢打赢（每下至少打掉 8%），不会僵住
        if (baby && side == 0) dmg = Math.max(dmg, (int) Math.ceil(t.maxHp() * 0.08f));
        // 宝宝模式：对手一下最多打掉 40%，伙伴至少能撑两下
        if (baby && side == 1) dmg = Math.min(dmg, Math.max(1, t.maxHp() * 2 / 5));
        return dmg;
    }

    private void faint(int side) {
        if (side == 1) {
            Mon b = theirs();
            ev(EV_FAINT, 1, 0, 0, null);
            msg(b.name() + " 累得睡着了 Zzz");
            int e = Mon.expFor(b.lv, !wild);
            expGot += e;
            msg("大家一起得到了 " + e + " 点经验！");
            for (int i = 0; i < party.length; i++) {
                Mon m = party[i];
                if (m == null || m.hp <= 0) continue;
                int ups = m.gainExp(e);
                if (ups > 0) { ev(EV_LEVEL, 0, i, m.lv, null); msg(m.name() + " 升到了 " + m.lv + " 级！"); }
            }
            if (!wild && foe + 1 < foes.length) {
                foe++;
                ev(EV_SWITCH, 1, foe, 0, null);
                msg("对手派出了 " + theirs().name() + "！");
            } else result = WIN;
            return;
        }
        Mon a = mine();
        if (baby) {
            a.rest = 2; a.status = Mon.ST_NONE;
            ev(EV_FAINT, 0, 1, 0, null);
            msg(a.name() + " 累了，先去休息一下～");
            int n = firstReady();
            if (n >= 0) {
                me = n;
                ev(EV_SWITCH, 0, n, 0, null);
                msg("加油，" + mine().name() + "！");
            }
            return;
        }
        ev(EV_FAINT, 0, 0, 0, null);
        msg(a.name() + " 累得睡着了 Zzz");
        if (firstReady() >= 0) needSwitch = true;
        else { result = LOSE; msg("大家都累了，回大树那里休息一下吧！"); }
    }

    private void endTurn() {
        if (result != NONE || !baby) return;
        for (int i = 0; i < party.length; i++) {
            Mon m = party[i];
            if (m == null || m.rest <= 0) continue;
            if (--m.rest == 0) {
                m.hp = Math.max(1, m.maxHp() / 2);
                msg(m.name() + " 休息好啦，又精神了！");
                if (!mine().ready()) {
                    me = i;
                    ev(EV_SWITCH, 0, i, 0, null);
                } else if (i == me) ev(EV_HEAL, 0, m.hp, 0, null);
            }
        }
    }

    // ------------------------------------------------------------ 选招式

    /** 估计一个招式的价值，用来给对手和宝宝模式的自动出招选招。 */
    float value(Mon u, Mon t, int mi) {
        int mv = Dex.moves(u.sp)[mi];
        int pow = Dex.MOVE_POW[mv], fx = Dex.MOVE_FX[mv];
        if (pow > 0) {
            float m = Dex.mult(Dex.MOVE_ELEM[mv], t.elem());
            if (Dex.MOVE_ELEM[mv] == u.elem()) m *= 1.2f;
            return pow * m * Dex.MOVE_ACC[mv] / 100f;
        }
        switch (fx) {
            case Dex.FX_SLEEPY: case Dex.FX_DIZZY: return t.status == Mon.ST_NONE ? 38 : 0;
            case Dex.FX_HEAL: return baby && u == theirs() ? 0 : u.hp < u.maxHp() / 2 ? 55 : 0;   // 宝宝模式里对手不回血
            case Dex.FX_GUARD: return u.defUp < 1 ? 30 : 0;
            case Dex.FX_POWER: return u.atkUp < 1 ? 32 : 0;
        }
        return 0;
    }

    int best(Mon u, Mon t) {
        int bi = 0; float bv = -1;
        for (int i = 0; i < 4; i++) { float v = value(u, t, i); if (v > bv) { bv = v; bi = i; } }
        return bi;
    }

    int foeChoice() {
        Mon u = theirs(), t = mine();
        float smart = wild ? 0.45f : 0.75f;
        if (rnd.nextFloat() < smart) return best(u, t);
        for (int tries = 0; tries < 6; tries++) {
            int i = rnd.nextInt(4);
            if (value(u, t, i) > 0) return i;
        }
        return best(u, t);
    }

    /** 宝宝模式里没人按键时帮忙出招。 */
    int autoMove() { return best(mine(), theirs()); }
}
