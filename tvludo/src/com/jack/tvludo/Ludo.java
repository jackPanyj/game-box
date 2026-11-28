package com.jack.tvludo;

import java.util.Random;

/**
 * 飞行棋的规则和电脑 AI，纯 Java，不依赖 Android，方便单独测试。
 * 棋盘是 15 × 15 的十字形，外圈 52 格，按 红 黄 蓝 绿 轮流上色（格子 i 的颜色 = i % 4）。
 * 每个玩家 4 架飞机；玩家 p 的起点是外圈第 13p 格。飞机位置用“相对步数”：
 *   -1 机库；0..50 外圈（相对自己的起点）；51..55 自己颜色的回家跑道；56 到家。
 * 规则（公共领域的飞行棋 / Ludo 玩法）：
 *   掷到 6 才能起飞（宝宝模式掷几都能起飞）；掷到 6 再掷一次。
 *   停在自己颜色的格子上，往前跳到下一个自己颜色的格子（跳 4 格）；
 *   停在第 16 格（自己颜色的“飞行格”）沿虚线飞到第 28 格；跳到飞行格上也接着飞。
 *   停下的格子上有别人的飞机，把它们送回机库（宝宝模式不吃）。
 *   到家要正好走到，多出来的步数往回退（宝宝模式多了也算到家）。
 *   4 架飞机都到家就赢。
 */
final class Ludo {
    static final int TRACK = 52, HOME_ENTRY = 50, FINISH = 56, HANGAR = -1;
    static final int FLY_FROM = 16, FLY_TO = 28, JUMP = 4;
    static final int STEP = 0, LAUNCH = 1, HOPJUMP = 2, FLIGHT = 3;

    final boolean[] active = new boolean[4];
    final int[][] pos = new int[4][4];
    final boolean baby;
    int turn;

    Ludo(boolean[] seats, boolean baby) {
        this.baby = baby;
        for (int p = 0; p < 4; p++) {
            active[p] = seats[p];
            for (int k = 0; k < 4; k++) pos[p][k] = HANGAR;
        }
        turn = 0;
        while (!active[turn]) turn++;
    }

    Ludo copy() {
        Ludo l = new Ludo(active, baby);
        for (int p = 0; p < 4; p++) System.arraycopy(pos[p], 0, l.pos[p], 0, 4);
        l.turn = turn;
        return l;
    }

    /** 相对步数 → 外圈绝对格（只对 0..50 有效）。 */
    static int abs(int p, int rel) { return (13 * p + rel) % TRACK; }
    static int color(int absSq) { return absSq % 4; }

    boolean canMove(int p, int k, int roll) {
        int r = pos[p][k];
        if (r == FINISH) return false;
        if (r == HANGAR) return roll == 6 || baby;
        return true;
    }

    boolean anyMove(int p, int roll) {
        for (int k = 0; k < 4; k++) if (canMove(p, k, roll)) return true;
        return false;
    }

    /** 一次移动的过程：一串落点，每个落点有类型，最后一段之后的“停留点”才会吃子。 */
    static final class Plan {
        final int[] rel = new int[16];
        final int[] kind = new int[16];
        int n;
        // 被吃掉的飞机：玩家、编号、在第几个落点被吃
        final int[] capP = new int[16], capK = new int[16], capAt = new int[16];
        int caps;
        int end;
        void add(int r, int k) { rel[n] = r; kind[n] = k; n++; }
    }

    /** 算出这一步怎么走（不改棋盘）。 */
    Plan plan(int p, int k, int roll) {
        Plan pl = new Plan();
        int r = pos[p][k];
        if (r == HANGAR) {
            pl.add(0, LAUNCH);
            pl.end = 0;
            captureAt(pl, p, 0, pl.n - 1);
            return pl;
        }
        int dir = 1;
        for (int i = 0; i < roll; i++) {
            if (r == FINISH) { if (baby) break; dir = -1; }
            r += dir;
            pl.add(r, STEP);
        }
        captureAt(pl, p, r, pl.n - 1);
        if (r <= HOME_ENTRY) {
            if (r == FLY_FROM) {
                r = FLY_TO; pl.add(r, FLIGHT); captureAt(pl, p, r, pl.n - 1);
            } else if (r % 4 == 0 && r > 0 && r + JUMP <= HOME_ENTRY - 2) {
                r += JUMP; pl.add(r, HOPJUMP); captureAt(pl, p, r, pl.n - 1);
                if (r == FLY_FROM) { r = FLY_TO; pl.add(r, FLIGHT); captureAt(pl, p, r, pl.n - 1); }
            }
        }
        pl.end = r;
        return pl;
    }

    private void captureAt(Plan pl, int p, int rel, int at) {
        if (baby || rel < 0 || rel > HOME_ENTRY) return;
        int sq = abs(p, rel);
        for (int q = 0; q < 4; q++) {
            if (q == p || !active[q]) continue;
            for (int j = 0; j < 4; j++) {
                int r = pos[q][j];
                if (r < 0 || r > HOME_ENTRY || abs(q, r) != sq) continue;
                boolean dup = false;
                for (int c = 0; c < pl.caps; c++) if (pl.capP[c] == q && pl.capK[c] == j) dup = true;
                if (dup) continue;
                pl.capP[pl.caps] = q; pl.capK[pl.caps] = j; pl.capAt[pl.caps] = at; pl.caps++;
            }
        }
    }

    /** 按计划走（改棋盘）。 */
    void apply(int p, int k, Plan pl) {
        pos[p][k] = pl.end;
        for (int c = 0; c < pl.caps; c++) pos[pl.capP[c]][pl.capK[c]] = HANGAR;
    }

    int finished(int p) {
        int n = 0;
        for (int k = 0; k < 4; k++) if (pos[p][k] == FINISH) n++;
        return n;
    }

    boolean won(int p) { return finished(p) == 4; }

    /** 下一个玩家（掷到 6 的话由调用方决定不换人）。 */
    void nextTurn() {
        do { turn = (turn + 1) % 4; } while (!active[turn]);
    }

    // ------------------------------------------------------------------ AI

    /** 有没有对手的飞机在这个外圈格子后面 1~6 格（下一轮可能被吃）。 */
    private boolean danger(int p, int rel) {
        if (baby || rel < 0 || rel > HOME_ENTRY) return false;
        int sq = abs(p, rel);
        for (int q = 0; q < 4; q++) {
            if (q == p || !active[q]) continue;
            for (int j = 0; j < 4; j++) {
                int r = pos[q][j];
                if (r < 0 || r > HOME_ENTRY) continue;
                int d = (sq - abs(q, r) + TRACK) % TRACK;
                if (d >= 1 && d <= 6 && r + d <= HOME_ENTRY) return true;
            }
        }
        return false;
    }

    /** 电脑选哪架飞机走；没得走返回 -1。easy = 宝宝模式里的电脑，更随意。 */
    int choose(int p, int roll, boolean easy, Random rnd) {
        int best = -1;
        double bestV = -1e9;
        for (int k = 0; k < 4; k++) {
            if (!canMove(p, k, roll)) continue;
            Plan pl = plan(p, k, roll);
            int from = pos[p][k];
            double v;
            if (from == HANGAR) v = 55;
            else {
                v = pl.end - from;   // 前进多少
                if (pl.end == FINISH) v += 70;
                else if (pl.end > HOME_ENTRY) v += 25;   // 进了回家跑道就安全了
                if (danger(p, from)) v += 18;            // 赶紧跑
            }
            v += pl.caps * 90;
            for (int i = 0; i < pl.n; i++) if (pl.kind[i] == FLIGHT || pl.kind[i] == HOPJUMP) v += 12;
            if (danger(p, pl.end)) v -= 30;
            v += rnd.nextDouble() * (easy ? 60 : 4);
            if (v > bestV) { bestV = v; best = k; }
        }
        return best;
    }
}
