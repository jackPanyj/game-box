package com.jack.tvbilliards;

import java.util.Random;

/**
 * 台球物理的纯逻辑测试（不打包进 apk）：
 *   mkdir -p /tmp/bt && javac -d /tmp/bt tvbilliards/src/com/jack/tvbilliards/Physics.java tvbilliards/test/PhysicsTest.java && java -cp /tmp/bt com.jack.tvbilliards.PhysicsTest
 */
public class PhysicsTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static Physics empty() {
        Physics p = new Physics();
        for (int i = 0; i < Physics.MAX; i++) p.on[i] = false;
        return p;
    }

    static float px(Physics p) { float s = 0; for (int i = 0; i < p.n; i++) if (p.on[i]) s += p.vx[i]; return s; }
    static float py(Physics p) { float s = 0; for (int i = 0; i < p.n; i++) if (p.on[i]) s += p.vy[i]; return s; }

    public static void main(String[] a) {
        // 1. 正面碰撞：无摩擦、完全弹性 → 动量、能量守恒，白球停下、目标球接过全部速度
        {
            Physics p = empty();
            p.friction = 0; p.damping = 0; p.ballE = 1;
            p.place(0, 500, 485); p.vx[0] = 1500;
            p.place(1, 700, 485);
            float p0 = px(p), e0 = p.energy();
            for (int i = 0; i < 12; i++) p.step(1 / 60f);
            check(Math.abs(px(p) - p0) < 1e-2f * p0, "正碰后 x 方向动量守恒 (" + px(p) + " vs " + p0 + ")");
            check(Math.abs(p.energy() - e0) < 1e-3f * e0, "完全弹性时动能守恒");
            check(Math.abs(p.vx[0]) < 5 && Math.abs(p.vx[1] - 1500) < 5, "白球停下，目标球以 1500 前进");
            check(p.firstHit == 1, "记录到白球先碰 1 号球");
        }
        // 2. 斜碰：动量向量守恒，有恢复系数时能量只减不增，两球分开方向约成 90°
        {
            Physics p = empty();
            p.friction = 0; p.damping = 0; p.ballE = 0.95f;
            p.place(0, 500, 470); p.vx[0] = 1200;
            p.place(2, 700, 485);
            float p0x = px(p), p0y = py(p), e0 = p.energy();
            for (int i = 0; i < 15; i++) p.step(1 / 60f);
            check(Math.abs(px(p) - p0x) < 1 && Math.abs(py(p) - p0y) < 1, "斜碰动量向量守恒");
            check(p.energy() <= e0 + 1e-3f && p.energy() > 0.85f * e0, "斜碰动能不增加，也没丢太多");
            float dot = p.vx[0] * p.vx[2] + p.vy[0] * p.vy[2];
            float n0 = (float) Math.hypot(p.vx[0], p.vy[0]), n2 = (float) Math.hypot(p.vx[2], p.vy[2]);
            check(Math.abs(dot / (n0 * n2)) < 0.12f, "斜碰后两球大致成直角分开");
        }
        // 3. 不穿透：一帧 1/30 秒里走 200 像素（远大于直径）的球，必须撞上前面的球
        {
            Physics p = empty();
            p.place(0, 400, 485); p.vx[0] = 6000;
            p.place(5, 560, 485);
            p.step(1 / 30f);
            check(p.vx[5] > 1000 && p.x[0] < p.x[5], "6000/s 的白球不会穿过目标球");
        }
        // 4. 不穿库：超快的球打库边，永远留在台面里
        {
            Physics p = empty();
            p.place(0, 800, 485); p.vx[0] = 9000; p.vy[0] = 3100;
            boolean inside = true;
            for (int i = 0; i < 300 && p.on[0]; i++) {
                p.step(1 / 30f);
                if (p.on[0] && (p.x[0] < p.left || p.x[0] > p.right || p.y[0] < p.top || p.y[0] > p.bottom)) inside = false;
            }
            check(inside, "9000/s 的球反复撞库也不会跑出台面");
        }
        // 5. 开球随机测试：200 次大力开球，每一步动能不增加、球停下时不重叠、都在台内
        {
            Random r = new Random(7);
            boolean mono = true, sep = true, in = true, stop = true;
            int potted = 0;
            for (int g = 0; g < 200; g++) {
                Physics p = new Physics();
                rack(p);
                double ang = (r.nextDouble() - 0.5) * 0.25;
                float sp = 1800 + r.nextFloat() * 1200;
                p.vx[0] = (float) Math.cos(ang) * sp; p.vy[0] = (float) Math.sin(ang) * sp;
                float e = p.energy();
                int steps = 0;
                while (p.moving() && steps < 60 * 40) {
                    p.step(1 / 60f); steps++;
                    float e2 = p.energy();
                    if (e2 > e + 1e-2f) mono = false;
                    e = e2;
                }
                if (p.moving()) stop = false;
                for (int i = 0; i < p.n; i++) {
                    if (!p.on[i]) { potted++; continue; }
                    if (p.x[i] < p.left || p.x[i] > p.right || p.y[i] < p.top || p.y[i] > p.bottom) in = false;
                    for (int j = i + 1; j < p.n; j++)
                        if (p.on[j] && Math.hypot(p.x[i] - p.x[j], p.y[i] - p.y[j]) < 2 * p.R - 0.6f) sep = false;
                }
            }
            check(mono, "开球过程中每一步动能都不增加");
            check(stop, "40 秒内所有球都会停下");
            check(sep, "停下后没有两个球重叠");
            check(in, "停下后所有球都在台面里");
            check(potted > 0, "大力开球有时会有球进袋（共进 " + potted + " 个）");
        }
        // 6. 袋口：朝角袋直直滚过去的球会进袋
        {
            Physics p = empty();
            p.place(3, 600, 485);
            float dx = p.px[0] - 600, dy = p.py[0] - 485, d = (float) Math.hypot(dx, dy);
            p.vx[3] = dx / d * 1500; p.vy[3] = dy / d * 1500;
            for (int i = 0; i < 300 && p.on[3]; i++) p.step(1 / 60f);
            check(!p.on[3] && p.pocketOf[3] == 0 && p.potCount == 1, "对准左上角袋的球进袋");
        }
        // 7. 瞄准射线：ghost 球位置正好离目标球 2R
        {
            Physics p = empty();
            p.place(0, 500, 485); p.place(4, 800, 495);
            float t = p.cast(1, 0);
            float gx = 500 + t, gy = 485;
            check(p.hitBall == 4 && Math.abs(Math.hypot(gx - 800, gy - 495) - 2 * p.R) < 0.01f, "瞄准线算出的第一颗球和 ghost 球位置正确");
        }
        System.out.println(fails == 0 ? "全部通过" : fails + " 项失败");
        if (fails > 0) System.exit(1);
    }

    static void rack(Physics p) {
        p.place(0, 515, 485);
        float fx = 1085, fy = 485;
        int k = 1;
        for (int row = 0; row < 5; row++)
            for (int j = 0; j <= row; j++)
                p.place(k++, fx + row * (2 * p.R * 0.866f + 0.6f), fy + (j - row / 2f) * (2 * p.R + 0.6f));
    }
}
