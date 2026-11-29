package com.jack.tvpinball;

import java.util.Random;

/**
 * 弹珠台物理的纯逻辑测试（不打包进 apk）：
 *   javac -d /tmp/pt tvpinball/src/com/jack/tvpinball/Table.java tvpinball/test/TableTest.java && java -cp /tmp/pt com.jack.tvpinball.TableTest
 */
public class TableTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static void run(Table t, float sec) { for (float x = 0; x < sec; x += 1 / 60f) t.step(1 / 60f); }

    public static void main(String[] a) {
        // 1. 高速球打薄墙不穿透：从左往右 2600/s 打右外墙
        {
            Table t = new Table();
            t.gravity = 0;
            Table.Ball b = t.addBall(400, 600, 2600, 0);   // 往右飞，会撞内墙 x=540
            boolean crossed = false;
            float back = 0;
            for (int i = 0; i < 12; i++) { t.step(1 / 30f); if (b.x > 540) crossed = true; if (back == 0 && b.vx < 0) back = b.vx; }
            check(!crossed, "2600/s 的球撞薄墙（厚 3）不会穿过去");
            check(back < 0, "撞墙后反弹回来");
            check(Math.abs(back) < 2600, "反弹后速度变小（有能量损失）");
        }
        // 2. 掉在弹跳柱上会被加速弹开
        {
            Table t = new Table();
            t.gravity = 0;
            Table.Ball b = t.addBall(280, 345 - 100, 0, 300);
            final float[] hit = {0};
            t.listener = (type, id, ball, s) -> { if (type == Table.E_BUMPER && hit[0] == 0) { hit[0]++; hit[0] += 0; } };
            float up = 0;
            for (int i = 0; i < 30; i++) { t.step(1 / 60f); up = Math.min(up, b.vy); }
            check(hit[0] >= 1, "撞到弹跳柱会触发事件");
            check(up < -300, "弹跳柱把球踢得比来时更快（vy=" + (int) up + "）");
        }
        // 3. 挡板：球停在左挡板上方，按下挡板会被打飞
        {
            Table t = new Table();
            Table.Ball b = t.addBall(222, 860, 0, 0);
            t.left.held = true;
            run(t, 0.12f);
            check(b.vy < -700, "按左挡板会把球往上打飞（vy=" + (int) b.vy + "）");
        }
        // 4. 挡板举着时，球落在上面不会穿过去
        {
            Table t = new Table();
            t.left.held = true;
            run(t, 0.2f);
            Table.Ball b = t.addBall(225, 700, 0, 0);
            float maxY = 0;
            for (int i = 0; i < 60; i++) {
                t.step(1 / 60f);
                // 只看挡板正上方的区域
                if (b.x > 190 && b.x < 250) {
                    float fy = t.left.py + (b.x - t.left.px) * (float) Math.tan(t.left.ang);
                    maxY = Math.max(maxY, b.y - fy);
                }
            }
            check(maxY < 1, "球不会穿过举着的挡板（最深 " + maxY + "）");
        }
        // 5. 单向门：从发射道往上能出去，从上面掉下来会被挡住
        {
            Table t = new Table();
            t.gravity = 0;
            Table.Ball up = t.addBall(560, 340, 0, -800);
            run(t, 0.2f);
            check(up.y < 250, "发射道里往上的球能穿过单向门");
            Table t2 = new Table();
            t2.gravity = 0;
            Table.Ball down = t2.addBall(566, 200, 0, 800);
            run(t2, 0.3f);
            check(!(down.x > 540 && down.y > 320), "从上面掉下来的球进不了发射道");
        }
        // 6. 发射：最小力量也能出发射道进到台面，最大力量能绕过顶上到左半边
        {
            for (int p = 0; p <= 1; p++) {
                Table t = new Table();
                Table.Ball b = t.addLaneBall();
                b.vy = -(1300 + 600 * p);
                float minX = 999;
                boolean inPlay = false;
                for (int i = 0; i < 240; i++) { t.step(1 / 60f); minX = Math.min(minX, b.x); if (b.x < 530) inPlay = true; }
                check(inPlay, (p == 0 ? "最小" : "最大") + "力量发射后球进到台面");
                if (p == 1) check(minX < 200, "最大力量能绕到台面左半边（最左 x=" + (int) minX + "）");
            }
        }
        // 7. 中间挡柱：打开时球不会从中间漏下去
        {
            Table t = new Table();
            t.post.on = true;
            Table.Ball b = t.addBall(280, 780, 0, 0);
            final int[] drains = {0};
            t.listener = (type, id, ball, s) -> { if (type == Table.E_DRAIN) drains[0]++; };
            run(t, 0.8f);
            check(drains[0] == 0 && b.live, "宝宝挡柱开着时，中间掉下来的球不会漏掉");
            Table t2 = new Table();
            Table.Ball b2 = t2.addBall(280, 780, 0, 0);
            run(t2, 1.5f);
            check(!b2.live, "挡柱关着时，中间掉下来的球会漏掉");
        }
        // 8. 随机压力测试：几百个随机球 + 乱按挡板 + 多球互撞，球永远不跑出台面
        {
            Random r = new Random(7);
            int escaped = 0, total = 0;
            for (int g = 0; g < 120; g++) {
                Table t = new Table();
                t.post.on = r.nextBoolean();
                for (int k = 0; k < 3; k++) t.addBall(60 + r.nextFloat() * 460, 200 + r.nextFloat() * 500,
                        (r.nextFloat() - 0.5f) * 5000, (r.nextFloat() - 0.5f) * 5000);
                for (int i = 0; i < 600; i++) {
                    if (i % 20 == 0) { t.left.held = r.nextBoolean(); t.right.held = r.nextBoolean(); }
                    t.step(1 / (30f + r.nextInt(31)));
                    for (Table.Ball b : t.balls) {
                        if (!b.live) continue;
                        total++;
                        boolean out = b.x < 20 || b.x > 580 || b.y < 25;
                        if (!out && b.y < 230) {   // 拱顶里面
                            float ex = (b.x - 300) / 280f, ey = (b.y - 230) / 200f;
                            out = ex * ex + ey * ey > 1.02f;
                        }
                        if (out) { escaped++; if (escaped < 10) System.out.println("  跑出: g=" + g + " i=" + i + " x=" + b.x + " y=" + b.y); }
                    }
                }
            }
            check(escaped == 0, "随机 360 个球、" + total + " 个采样点没有一次跑出台面（跑出 " + escaped + "）");
        }
        System.out.println(fails == 0 ? "全部通过" : fails + " 项失败");
        if (fails > 0) System.exit(1);
    }
}
