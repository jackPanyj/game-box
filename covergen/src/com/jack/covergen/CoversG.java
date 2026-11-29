package com.jack.covergen;

import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

import java.util.List;

/** 封面第 G 组：拔萝卜比赛。 */
final class CoversG {

    /** 一个大萝卜：顶部中心 (cx, top)，长 len，整体歪 tilt 度；叶子再往 lean 方向倒。 */
    private static void carrot(Kit k, float cx, float top, float len, float tilt, float lean) {
        float w = len * 0.43f;
        k.c.save();
        k.c.rotate(tilt, k.X(cx), k.Y(top));
        for (int i = 0; i < 4; i++) {   // 叶子
            k.c.save();
            k.c.rotate(-38 + i * 25 + lean, k.X(cx), k.Y(top));
            float lh = len * (i == 1 || i == 2 ? 0.5f : 0.4f), lw = lh * 0.26f;
            Path lf = new Path();
            lf.moveTo(k.X(cx), k.Y(top));
            lf.cubicTo(k.X(cx - lw), k.Y(top - lh * 0.25f), k.X(cx - lw * 0.9f), k.Y(top - lh * 0.8f), k.X(cx), k.Y(top - lh));
            lf.cubicTo(k.X(cx + lw * 0.9f), k.Y(top - lh * 0.8f), k.X(cx + lw), k.Y(top - lh * 0.25f), k.X(cx), k.Y(top));
            k.shape(lf, i % 2 == 0 ? 0xFF66BB6A : 0xFF43A047);
            CoversA.line(k, cx, top - 10, cx, top - lh * 0.85f, 4, 0x802E7D32);
            k.c.restore();
        }
        Path p = new Path();
        p.moveTo(k.X(cx - w / 2), k.Y(top + len * 0.06f));
        p.cubicTo(k.X(cx - w * 0.48f), k.Y(top + len * 0.37f), k.X(cx - w * 0.2f), k.Y(top + len * 0.79f), k.X(cx), k.Y(top + len));
        p.cubicTo(k.X(cx + w * 0.2f), k.Y(top + len * 0.79f), k.X(cx + w * 0.48f), k.Y(top + len * 0.37f), k.X(cx + w / 2), k.Y(top + len * 0.06f));
        p.cubicTo(k.X(cx + w * 0.4f), k.Y(top - len * 0.04f), k.X(cx - w * 0.4f), k.Y(top - len * 0.04f), k.X(cx - w / 2), k.Y(top + len * 0.06f));
        p.close();
        k.shape(p, 0xFFFF8A2A);
        k.p.setShader(new LinearGradient(k.X(cx - w / 2), 0, k.X(cx + w / 2), 0, 0x55FFE0B2, 0x00FFFFFF, Shader.TileMode.CLAMP));
        k.c.drawPath(p, k.p);
        k.p.setShader(null);
        for (int i = 0; i < 5; i++) {   // 纹路
            float y = top + len * (0.2f + i * 0.14f), hw = w / 2 * (1 - (y - top) / len * 0.9f);
            float x0 = i % 2 == 0 ? cx - hw * 0.85f : cx + hw * 0.15f, x1 = i % 2 == 0 ? cx - hw * 0.2f : cx + hw * 0.8f;
            CoversA.line(k, x0, y, x1, y + 5, 5, 0xA0B4501A);
        }
        CoversA.line(k, cx - w * 0.3f, top + len * 0.12f, cx - w * 0.24f, top + len * 0.4f, 10, 0x80FFFFFF);
        k.c.restore();
    }

    /** 萝卜缨子：从萝卜顶连到小动物的爪子，再画两只小爪子。 */
    private static void stems(Kit k, float x0, float y0, float x1, float y1, int paw) {
        Path p = new Path();
        p.moveTo(k.X(x0), k.Y(y0));
        p.quadTo(k.X((x0 + x1) / 2), k.Y(Math.max(y0, y1) + 10), k.X(x1), k.Y(y1));
        k.p.setShader(null);
        k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeCap(Paint.Cap.ROUND);
        k.p.setStrokeWidth(30 * k.s); k.p.setColor(Toon.OUTLINE); k.c.drawPath(p, k.p);
        k.p.setStrokeWidth(20 * k.s); k.p.setColor(0xFF4CAF50); k.c.drawPath(p, k.p);
        k.p.setStrokeWidth(6 * k.s); k.p.setColor(0xFF9CCC65); k.c.drawPath(p, k.p);
        k.p.setStyle(Paint.Style.FILL);
        float d = x1 > x0 ? 1 : -1;
        k.ball(x1, y1, 26, paw);
        k.ball(x1 + d * 26, y1 + 12, 26, paw);
    }

    private static void teamRing(Kit k, float x, float y, int col) {
        CoversA.flat(k, col);
        k.r.set(k.X(x - 170), k.Y(y - 24), k.X(x + 170), k.Y(y + 24));
        k.c.drawOval(k.r, k.p);
    }

    static void register(List<Cover> out) {
        // 拔萝卜比赛：菜园、蓝天，1P 淡蓝小兔和 2P 红棕小熊各拽着一个大萝卜使劲往后仰，萝卜冒出大半截，土块乱飞
        out.add(new Cover() {
            public String id() { return "tvcarrot"; }
            public void draw(Kit k) {
                k.bg(0xFF6EC6FF, 0xFFE3F6FF);
                k.blob(1450, 120, 150, 0x55FFF59D);
                k.blob(1450, 120, 96, 0xFFFFE066);
                k.cloud(220, 150, 280);
                k.cloud(860, 90, 220);
                k.ground(600, 40, 0xFFA5D6A7);
                CoversA.frect(k, -20, 610, 1620, 700, 0, 0xFF8BC34A);
                for (int i = 0; i < 17; i++) k.box(10 + i * 100, 560, 36 + i * 100, 650, 10, 0xFFFFF3E0);   // 篱笆
                k.box(-20, 582, 1620, 598, 4, 0xFFFFF3E0);
                CoversA.frect(k, -20, 690, 1620, 920, 0, 0xFFA1704D);   // 泥土地
                for (int i = 0; i < 4; i++) CoversA.frect(k, -20, 740 + i * 52, 1620, 754 + i * 52, 7, 0xFF8D5A3B);
                CoversA.frect(k, -20, 684, 1620, 698, 0, 0xFF6FA83A);

                // 两个大萝卜，冒出大半截，叶子被拽向外侧
                carrot(k, 640, 400, 400, -6, -18);
                carrot(k, 960, 420, 400, 6, 18);
                for (int i = -1; i <= 1; i += 2) {   // 萝卜脚下的土堆（扁扁的）
                    for (int j = 0; j < 2; j++) {
                        float mx = (j == 0 ? 640 : 960) + i * 78;
                        Path m = new Path();
                        k.r.set(k.X(mx - 62), k.Y(690), k.X(mx + 62), k.Y(746));
                        m.addOval(k.r, Path.Direction.CW);
                        k.shape(m, 0xFF8D5A3B);
                        k.highlight(mx - 20, 708, 16);
                    }
                }
                // 飞溅的土块和小星星
                float[][] dd = {{540, 610, 16}, {500, 560, 11}, {745, 590, 14}, {790, 520, 10}, {820, 600, 12}, {860, 550, 15},
                        {1060, 600, 13}, {1110, 560, 10}, {700, 520, 8}, {900, 500, 9}};
                for (float[] d : dd) k.ball(d[0], d[1], d[2], 0xFF8D5A3B);
                k.star(800, 300, 40, 0xFFFFD54F);
                k.spark(800, 420, 30, 0xFFFFFFFF);
                k.spark(720, 220, 22, 0xFFFFFFFF);
                k.spark(890, 230, 22, 0xFFFFFFFF);

                // 1P 小兔：淡蓝色，脚下蓝圈，往左后仰
                Critter a = Critter.bunny();
                a.body = 0xFFBFE3FF; a.belly = 0xFFF2FAFF; a.inner = 0xFFFFB6C8; a.rebuild();
                a.view = Critter.VIEW_SIDE; a.face = 1; a.pose = Toon.IDLE; a.mood = Toon.BRAVE;
                Kit.warm(a, 0.6f);
                teamRing(k, 300, 815, 0x6642A5F5);
                k.c.save();
                k.c.rotate(-20, k.X(300), k.Y(815));
                k.critter(a, 300, 815, 460);
                k.c.restore();
                stems(k, 640, 408, 446, 548, a.body);

                // 2P 小熊：红棕色，脚下红圈，往右后仰
                Critter b = Critter.bear();
                b.body = 0xFFE0735A; b.belly = 0xFFFFE0C2; b.inner = 0xFFFFC7A8; b.rebuild();
                b.view = Critter.VIEW_SIDE; b.face = -1; b.pose = Toon.IDLE; b.mood = Toon.BRAVE;
                Kit.warm(b, 0.6f);
                teamRing(k, 1300, 815, 0x66EF5350);
                k.c.save();
                k.c.rotate(20, k.X(1300), k.Y(815));
                k.critter(b, 1300, 815, 460);
                k.c.restore();
                stems(k, 960, 428, 1154, 548, b.body);

                k.spark(130, 420, 24, 0xFFFFFFFF);
                k.spark(1480, 420, 24, 0xFFFFFFFF);
            }
        });
    }
}
