package com.jack.tvhoop;

/**
 * 投篮物理的纯逻辑测试（不打包进 apk）：
 *   javac -d /tmp/ht tvhoop/src/com/jack/tvhoop/Court.java tvhoop/test/CourtTest.java && java -cp /tmp/ht com.jack.tvhoop.CourtTest
 */
public class CourtTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static int width(int[] z) { int n = 0; for (int v : z) if (v > 0) n++; return n; }

    public static void main(String[] a) {
        Court.Ball tmp = new Court.Ball();
        int[] z = new int[96];
        for (int mode = 0; mode < 2; mode++) {
            Court c = new Court(mode == 1);
            String m = mode == 1 ? "宝宝" : "普通";
            for (int lv = 0; lv < Court.LEVELS; lv++) {
                c.level = lv;
                int minW = 999, maxW = 0;
                for (float t = 0; t < 6; t += 0.37f) {
                    c.zone(t, z, tmp);
                    int wd = width(z);
                    minW = Math.min(minW, wd); maxW = Math.max(maxW, wd);
                }
                check(minW >= 2, m + "第 " + (lv + 1) + " 关任何时候都有好球区（最窄 " + minW + "/96，最宽 " + maxW + "/96）");
                check(maxW < 70, m + "第 " + (lv + 1) + " 关好球区不会大到乱按都进");
            }
            c.level = 0;
            c.zone(0, z, tmp);
            check(z[0] == 0 && z[z.length - 1] == 0, m + "力量太小或太大都投不进");
        }
        // 宝宝模式的好球区比普通的宽
        Court n = new Court(false), b = new Court(true);
        int[] zn = new int[96], zb = new int[96];
        n.zone(0, zn, tmp); b.zone(0, zb, tmp);
        check(width(zb) > width(zn) * 1.3f, "宝宝模式第 1 关好球区更宽（" + width(zb) + " vs " + width(zn) + "）");
        // 模拟和真正推进一致：同样的出手，逐步推进得到的结果和 simulate 一样
        Court c = new Court(false);
        c.level = 3;
        int same = 0;
        for (int i = 0; i < 40; i++) {
            float nn = i / 39f, t0 = i * 0.21f;
            int r = c.simulate(nn, t0, tmp);
            Court.Ball ball = new Court.Ball();
            c.launch(ball, c.speedFor(nn, t0));
            float t = t0;
            int got = 0;
            for (int k = 0; k < 700; k++) {
                c.step(ball, t); t += Court.STEP;
                if (ball.scored) { got = ball.touched == 0 ? 2 : 1; break; }
                if (ball.vy > 0 && ball.y > 700) break;
            }
            if (got == r) same++;
        }
        check(same == 40, "预测的好球区和真正投出去的结果一致（" + same + "/40）");
        System.out.println(fails == 0 ? "全部通过" : fails + " 项失败");
        if (fails > 0) System.exit(1);
    }
}
