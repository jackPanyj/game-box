package com.jack.tvcarrot;

import java.util.Random;

/**
 * 拔萝卜的纯逻辑（不依赖 Android，方便用纯 Java 自测）。
 * 每按一下萝卜往上冒一点（按得快，每下冒得更多一点）；萝卜偶尔「卡住」：
 * 这时要停手一小会儿（quietNeed 秒）才会松开，卡住时再按会往回滑一点。
 * Bot 是电脑对手：速度温和，落后会稍微加速、领先会放慢，看到卡住要反应一下才停手。
 */
final class Race {
    static final int PULL = 0, SLID = 1, IGNORED = 2;
    static final int EV_NONE = 0, EV_STUCK = 1, EV_FREE = 2;

    static final class Puller {
        float p, rate, quiet, stuckAge;
        boolean stuck, done, extraUsed;
        float step, floor;
        final float[] marks = new float[3];
        int nMarks, nextMark, presses, slides, stucks;
        boolean bonus;
    }

    static final class Bot {
        float next, react, wait, mood = 1;
        boolean sawStuck;
    }

    final boolean baby;
    final Random rnd;
    final float quietNeed, slideSteps;

    Race(boolean baby, long seed) {
        this.baby = baby;
        rnd = new Random(seed);
        quietNeed = baby ? 0.35f : 0.5f;
        slideSteps = baby ? 0.6f : 1.5f;
    }

    /** 对战用：presses 下拔出来；卡住点随机放在中段（宝宝模式只卡一次）。 */
    void resetVs(Puller u, int presses) {
        clear(u, presses, true);
        u.marks[0] = 0.22f + rnd.nextFloat() * 0.2f;
        u.nMarks = 1;
        if (!baby) { u.marks[1] = 0.58f + rnd.nextFloat() * 0.2f; u.nMarks = 2; }
    }

    /** 合作用：一个大萝卜，卡住点固定，关越后越多一次。 */
    void resetCoop(Puller u, int presses, int level) {
        clear(u, presses, false);
        u.marks[0] = 0.3f; u.marks[1] = 0.62f; u.nMarks = 2;
        if (level >= 3 && !baby) { u.marks[2] = 0.86f; u.nMarks = 3; }
    }

    private void clear(Puller u, int presses, boolean bonus) {
        u.p = 0; u.rate = 0; u.quiet = 0; u.stuckAge = 0;
        u.stuck = u.done = u.extraUsed = false;
        u.step = 1f / presses; u.floor = 0;
        u.nMarks = 0; u.nextMark = 0; u.presses = u.slides = u.stucks = 0;
        u.bonus = bonus;
    }

    /** 按一下。 */
    int press(Puller u) {
        if (u.done) return IGNORED;
        u.presses++;
        if (u.stuck) {
            u.p = Math.max(u.floor, u.p - u.step * slideSteps);
            u.quiet = 0;
            u.slides++;
            return SLID;
        }
        u.rate += 1;   // rate ≈ 每秒按几下（时间常数 1 秒）
        float m = 1;
        if (u.bonus) m = 1 + 0.35f * clamp((u.rate - 3) / 4f);
        u.p = Math.min(1, u.p + u.step * m);
        if (u.p >= 1) { u.done = true; return PULL; }
        if (u.nextMark < u.nMarks && u.p >= u.marks[u.nextMark]) { u.nextMark++; stick(u); }
        return PULL;
    }

    /** 让萝卜卡住（比赛里领先太多也会额外卡一次）。 */
    void stick(Puller u) {
        if (u.stuck || u.done) return;
        u.stuck = true; u.quiet = 0; u.stuckAge = 0; u.stucks++;
        u.floor = Math.max(0, u.p - 0.12f);   // 最多滑回这么多，不会一下子前功尽弃
    }

    int update(Puller u, float dt) {
        u.rate *= (float) Math.exp(-dt);
        if (!u.stuck) return EV_NONE;
        u.stuckAge += dt;
        u.quiet += dt;
        if (u.quiet >= quietNeed && u.stuckAge >= 0.45f) { u.stuck = false; return EV_FREE; }
        return EV_NONE;
    }

    /** 领先太多的一方额外卡一次，让落后的有机会追上。 */
    boolean catchUp(Puller lead, Puller other) {
        if (lead.extraUsed || lead.stuck || lead.done) return false;
        if (lead.p - other.p > (baby ? 0.16f : 0.22f) && lead.p > 0.2f && lead.p < 0.85f) {
            lead.extraUsed = true;
            stick(lead);
            return true;
        }
        return false;
    }

    void resetBot(Bot b) {
        b.next = 0.3f + rnd.nextFloat() * 0.3f; b.react = 0; b.wait = 0; b.sawStuck = false;
        b.mood = 0.9f + rnd.nextFloat() * 0.2f;
    }

    /** 电脑这一帧要不要按。 */
    boolean botTick(Bot b, Puller me, Puller other, float dt) {
        if (me.done) return false;
        float rate = (baby ? 2.2f : 3.4f) * b.mood;
        float diff = me.p - other.p;
        if (diff > 0.1f) rate *= 0.7f;
        else if (diff < -0.2f) rate *= 1.15f;
        if (me.stuck) {
            if (!b.sawStuck) {
                b.sawStuck = true;
                b.react = baby ? 0.3f + rnd.nextFloat() * 0.4f : 0.1f + rnd.nextFloat() * 0.35f;
            }
            if (b.react <= 0) return false;
            b.react -= dt;
        } else if (b.sawStuck) {
            b.sawStuck = false;
            b.wait = 0.15f + rnd.nextFloat() * 0.25f;
        }
        if (b.wait > 0) { b.wait -= dt; return false; }
        b.next -= dt;
        if (b.next > 0) return false;
        b.next = (1f / rate) * (0.6f + 0.8f * rnd.nextFloat());
        return true;
    }

    static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
}
