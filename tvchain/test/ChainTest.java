package com.jack.tvchain;

/**
 * 纯逻辑测试（不打包进 apk）：
 *   javac -d /tmp/ct tvchain/src/com/jack/tvchain/Chain.java tvchain/test/ChainTest.java && java -cp /tmp/ct com.jack.tvchain.ChainTest
 */
public class ChainTest {
    static int fails = 0;
    static int maxCombo = 0, popCount = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static Chain make(String s) {   // 从前往后，一个字母一颗
        Chain c = new Chain();
        c.listener = new Chain.Listener() {
            public void popped(int first, int count, int combo) { popCount += count; maxCombo = Math.max(maxCombo, combo); }
            public void contact(int index) { }
        };
        for (int i = 0; i < s.length(); i++) c.append("RGBYP".indexOf(s.charAt(i)), 1000 - i * Chain.D);
        return c;
    }

    static String str(Chain c) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < c.n; i++) {
            if (i > 0 && !c.touching(i - 1)) sb.append(' ');
            sb.append("RGBYP".charAt(c.color[i]));
        }
        return sb.toString();
    }

    static void run(Chain c, float sec, float push) { for (int i = 0; i < sec * 60; i++) c.update(1 / 60f, push); }

    static boolean noOverlap(Chain c) {
        for (int i = 0; i < c.n - 1; i++) if (c.pos[i] - c.pos[i + 1] < c.spacing(i) - 0.01f) return false;
        return true;
    }

    public static void main(String[] a) {
        // 插两颗凑成三颗才消
        Chain c = make("RRGBB");
        c.insert(3, 1, 0, 0, true);   // RRG|G|BB
        run(c, 1, 0);
        check(str(c).equals("RRGGBB") && popCount == 0, "两颗同色不消：" + str(c));
        check(noOverlap(c), "插入后珠子不重叠");
        c.insert(3, 1, 0, 0, false);
        run(c, 1, 0);
        check(str(c).equals("RR BB") && popCount == 3, "三颗绿的消掉，两边颜色不同，留下断口：" + str(c));

        // 连锁：消掉 GGG 后两边的 R 吸到一起再消，然后 B 吸到一起（只有两颗，不消）
        popCount = 0; maxCombo = 0;
        c = make("BRRGGRB");
        float tailBefore = c.pos[c.n - 1];
        c.insert(3, 1, 0, 0, true);
        run(c, 3, 0);
        check(str(c).equals("BB"), "连锁之后剩 BB：" + str(c));
        check(maxCombo == 2 && popCount == 6, "连锁 2 次，共消 6 颗（combo=" + maxCombo + "，消了 " + popCount + "）");
        check(Math.abs(c.pos[c.n - 1] - tailBefore) < 0.01f, "没有推力时最后一颗不动，前面的被吸回来");

        // 推着走：最后一颗以 push 速度前进，整串跟着走
        c = make("RGBRGB");
        float head = c.pos[0];
        run(c, 1, 30);
        check(Math.abs(c.pos[0] - head - 30) < 0.5f, "整串以推力速度前进 " + (c.pos[0] - head));

        // 断开的前段不会被推着走，后段追上来以后才一起走
        c = make("RGBRGB");
        for (int i = 0; i < 3; i++) c.pos[i] += 200;
        head = c.pos[0];
        run(c, 2, 50);
        check(Math.abs(c.pos[0] - head) < 0.01f, "前段在后段追上之前不动");
        run(c, 6, 50);
        check(c.pos[0] > head + 10 && str(c).equals("RGBRGB"), "追上之后一起走：" + str(c));

        // 插在最前面和最后面
        c = make("RG");
        c.insert(0, 2, 0, 0, false);
        c.insert(c.n, 3, 0, 0, true);
        run(c, 1, 0);
        check(str(c).equals("BRGY") && noOverlap(c), "首尾插入：" + str(c));

        // 打中断口前面那段的最后一颗，插在它后面：新珠子要贴着它，不能跑进断口
        c = make("RGBRGB");
        for (int i = 0; i < 3; i++) c.pos[i] += 300;
        float hitPos = c.pos[2];
        c.insert(3, 4, 0, 0, true);
        check(Math.abs(c.pos[3] - (hitPos - Chain.D / 2)) < 0.01f, "断口边插入贴着被打中的那颗");
        run(c, 0.5f, 0);
        check(str(c).equals("RGBP RGB") && noOverlap(c), "插入后断口还在：" + str(c));

        // 颜色掩码
        check(make("RRY").colorMask() == (1 | 8), "颜色掩码");

        // 轨道：不自己交叉/贴太近、离发射器够远、都在画面里
        for (int k = 0; k < Track.SHAPES; k++) {
            Track t = Track.build(k);
            float minGap = 1e9f, minCenter = 1e9f;
            boolean inside = true;
            for (int i = 0; i < t.n; i++) {
                if (t.cum[i] < 200) continue;   // 入口那一小段在画面外
                if (t.x[i] < 30 || t.x[i] > 1570 || t.y[i] < 130 || t.y[i] > 870) inside = false;
                minCenter = Math.min(minCenter, (float) Math.hypot(t.x[i] - Track.CX, t.y[i] - Track.CY));
                for (int j = i + 1; j < t.n; j++) {
                    if (t.cum[j] - t.cum[i] < 140) continue;
                    minGap = Math.min(minGap, (float) Math.hypot(t.x[i] - t.x[j], t.y[i] - t.y[j]));
                }
            }
            check(minGap >= 58 && minCenter >= 120 && inside, "轨道 " + k + " " + Track.NAMES[k] + "：长 " + (int) t.len
                    + "，最近两段 " + (int) minGap + "，离发射器 " + (int) minCenter + (inside ? "" : "，出界了"));
            float[] o = new float[4];
            t.at(t.len / 2, o);
            check(Math.abs(Math.hypot(o[2], o[3]) - 1) < 1e-3, "  方向是单位向量");
        }

        System.out.println(fails == 0 ? "全部通过" : fails + " 项失败");
        if (fails > 0) System.exit(1);
    }
}
