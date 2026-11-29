package com.jack.tvbowling;

import java.util.Random;

/** 电脑上跑的测试：记分规则的单元测试 + 球道物理的统计。 */
public class BowlingTest {
    static int fails;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "  通过 " : "  失败 ") + name);
        if (!ok) fails++;
    }

    static Score play(int... rolls) {
        Score s = new Score();
        for (int r : rolls) s.add(r);
        return s;
    }

    static void eq(String name, int got, int want) { check(name + "（得到 " + got + "，应该 " + want + "）", got == want); }

    public static void main(String[] a) {
        System.out.println("== 记分");
        Score s = play(10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10);
        eq("满分 300", s.total(), 300); check("满分打完", s.over); eq("满分一共 12 球", s.n, 12);
        s = play(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        eq("全沟 0 分", s.total(), 0); check("20 球打完", s.over);
        int[] spares = new int[21]; java.util.Arrays.fill(spares, 5);
        s = play(spares); eq("全是 5/ 补中 150", s.total(), 150); check("21 球打完", s.over);
        s = play(9, 0, 9, 0, 9, 0, 9, 0, 9, 0, 9, 0, 9, 0, 9, 0, 9, 0, 9, 0);
        eq("每格 9 分 90", s.total(), 90);
        s = play(10, 3, 4); eq("全中后 3、4：第一格 17", s.totals()[0], 17); eq("第二格累计 24", s.totals()[1], 24);
        s = play(7, 3, 4, 2); eq("补中后 4：第一格 14", s.totals()[0], 14); eq("累计 20", s.totals()[1], 20);
        s = play(10, 10); eq("两个全中：第一格还算不出", s.totals()[0], -1);
        s = play(10, 10, 10); eq("三个全中：第一格 30", s.totals()[0], 30);
        s = play(7, 3); eq("补中等下一球：还算不出", s.totals()[0], -1);
        s = play(10, 7, 3, 9, 0, 10, 0, 8, 8, 2, 0, 6, 10, 10, 10, 8, 1);
        eq("经典例子 167", s.total(), 167);
        // 第 10 格
        s = play(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 3);
        check("第 10 格全中后还能打第 3 球", !s.over); eq("全中后打 3：剩 7 个瓶", s.standing, 7);
        s.add(7); check("第 3 球后结束", s.over); eq("X 3 / = 20", s.total(), 20);
        check("第 10 格符号 X", s.mark(9, 0).equals("X")); check("第 10 格符号 3", s.mark(9, 1).equals("3")); check("第 10 格符号 /", s.mark(9, 2).equals("/"));
        s = play(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 4, 6);
        check("第 10 格补中能打第 3 球", !s.over); eq("补中后摆满", s.standing, 10);
        s.add(10); eq("4 / X = 20", s.total(), 20); check("符号 X", s.mark(9, 2).equals("X"));
        s = play(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 4, 5);
        check("第 10 格 4 5 直接结束", s.over);
        s = play(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 10);
        eq("X X 后摆满", s.standing, 10); s.add(10); check("XXX 符号", s.mark(9, 0).equals("X") && s.mark(9, 1).equals("X") && s.mark(9, 2).equals("X"));
        s = play(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 0, 10);
        check("X - / 符号", s.mark(9, 0).equals("X") && s.mark(9, 1).equals("-") && s.mark(9, 2).equals("/")); eq("X 0 10 = 20", s.total(), 20);
        s = play(10, 0, 10, 3);
        check("格子符号", s.mark(0, 0).equals("X") && s.mark(1, 0).equals("-") && s.mark(1, 1).equals("/") && s.mark(2, 0).equals("3"));
        s = play(3); eq("打倒 3 个后剩 7 个", s.standing, 7); s.add(9); eq("多报的瓶会被截到 7", s.rolls[1], 7);

        System.out.println("== 球道物理统计");
        for (int mode = 0; mode < 2; mode++) {
            boolean baby = mode == 1;
            Random rnd = new Random(1);
            int throwsN = 0, strikes = 0, gutters = 0, sum = 0; int[] hist = new int[11];
            int pocketStrikes = 0, pocketN = 0;
            for (int xi = -4; xi <= 4; xi++) for (int ai = -6; ai <= 6; ai++) for (int si = -2; si <= 2; si++) for (int pi = 0; pi < 3; pi++) {
                Lane L = new Lane(rnd); L.baby = baby; L.bumpers = baby;
                float x = xi * 0.1f, ang = (float) Math.toRadians(ai * 0.36), spin = si * 0.5f, sp = 5.5f + 1.75f * pi;
                L.throwBall(x, ang, sp, spin);
                float t = 0; boolean gut = false;
                while (!L.settled() && t < 12) { L.step(1 / 60f); t += 1 / 60f; gut |= L.gutter; }
                int k = L.knocked();
                throwsN++; sum += k; hist[k]++; if (k == 10) strikes++; if (gut) gutters++;
                for (Lane.Pin p : L.pins) if (Float.isNaN(p.x) || Float.isNaN(p.z)) { System.out.println("NaN!"); fails++; }
            }
            // 打中"口袋"（1、3 号瓶之间）的球
            for (int i = 0; i < 300; i++) {
                Lane L = new Lane(rnd); L.baby = baby; L.bumpers = baby;
                float target = 0.06f + rnd.nextFloat() * 0.06f;   // 到瓶时的位置
                float ang = (float) Math.atan2(target, Lane.HEAD_Z);
                L.throwBall(0, ang, 7.5f, 0);
                float t = 0;
                while (!L.settled() && t < 12) { L.step(1 / 60f); t += 1 / 60f; }
                pocketN++; if (L.knocked() == 10) pocketStrikes++;
            }
            System.out.printf("%s：%d 球，平均 %.2f 个，全中 %.1f%%，进沟 %.1f%%，打中口袋的全中率 %.1f%%%n", baby ? "宝宝模式" : "普通模式",
                    throwsN, sum / (float) throwsN, strikes * 100f / throwsN, gutters * 100f / throwsN, pocketStrikes * 100f / pocketN);
            StringBuilder sb = new StringBuilder("  打倒个数分布：");
            for (int i = 0; i <= 10; i++) sb.append(i).append(":").append(hist[i]).append(" ");
            System.out.println(sb);
        }
        System.out.println(fails == 0 ? "全部通过" : ("失败 " + fails + " 项"));
        if (fails > 0) System.exit(1);
    }
}
