package com.jack.covergen;

import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.List;

/** 封面第 G 组：拔萝卜比赛、英语课本。 */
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

    private static final Paint TP = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** 字母积木：中心 (x, y)，边长 sz，转 rot 度，块上一个粗体字母。 */
    private static void tile(Kit k, String ch, float x, float y, float sz, float rot, int col) {
        k.c.save();
        k.c.rotate(rot, k.X(x), k.Y(y));
        k.box(x - sz / 2, y - sz / 2, x + sz / 2, y + sz / 2, sz * 0.18f, col);
        k.highlight(x - sz * 0.3f, y - sz * 0.3f, sz * 0.12f);
        TP.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        TP.setTextAlign(Paint.Align.CENTER);
        TP.setTextSize(sz * 0.7f * k.s);
        Paint.FontMetrics fm = TP.getFontMetrics();
        float by = k.Y(y) - (fm.ascent + fm.descent) / 2;
        TP.setStyle(Paint.Style.STROKE); TP.setStrokeJoin(Paint.Join.ROUND);
        TP.setStrokeWidth(sz * 0.08f * k.s); TP.setColor(Toon.OUTLINE);
        k.c.drawText(ch, k.X(x), by, TP);
        TP.setStyle(Paint.Style.FILL); TP.setColor(0xFFFFFFFF);
        k.c.drawText(ch, k.X(x), by, TP);
        k.c.restore();
    }

    /** 红苹果：中心 (x, y)，半径 r。 */
    private static void apple(Kit k, float x, float y, float r) {
        Path a = new Path();
        a.moveTo(k.X(x), k.Y(y - r * 0.7f));
        a.cubicTo(k.X(x + r * 0.6f), k.Y(y - r * 1.15f), k.X(x + r * 1.25f), k.Y(y - r * 0.5f), k.X(x + r * 0.95f), k.Y(y + r * 0.45f));
        a.cubicTo(k.X(x + r * 0.75f), k.Y(y + r * 1.05f), k.X(x + r * 0.25f), k.Y(y + r * 1.1f), k.X(x), k.Y(y + r * 0.9f));
        a.cubicTo(k.X(x - r * 0.25f), k.Y(y + r * 1.1f), k.X(x - r * 0.75f), k.Y(y + r * 1.05f), k.X(x - r * 0.95f), k.Y(y + r * 0.45f));
        a.cubicTo(k.X(x - r * 1.25f), k.Y(y - r * 0.5f), k.X(x - r * 0.6f), k.Y(y - r * 1.15f), k.X(x), k.Y(y - r * 0.7f));
        a.close();
        CoversA.line(k, x, y - r * 0.6f, x + r * 0.12f, y - r * 1.15f, r * 0.2f, Toon.OUTLINE);
        CoversA.line(k, x, y - r * 0.6f, x + r * 0.12f, y - r * 1.15f, r * 0.1f, 0xFF8D5A3B);
        Path lf = new Path();
        lf.moveTo(k.X(x + r * 0.1f), k.Y(y - r * 0.95f));
        lf.quadTo(k.X(x + r * 0.45f), k.Y(y - r * 1.45f), k.X(x + r * 0.8f), k.Y(y - r * 1.15f));
        lf.quadTo(k.X(x + r * 0.45f), k.Y(y - r * 0.8f), k.X(x + r * 0.1f), k.Y(y - r * 0.95f));
        lf.close();
        k.shape(lf, 0xFF66BB6A);
        k.shape(a, 0xFFEF4B4B);
        k.highlight(x - r * 0.45f, y - r * 0.15f, r * 0.35f);
    }

    /** 声波：从 (x, y) 往右（d=1）或往左（d=-1）一层层的弧。 */
    private static void wave(Kit k, float x, float y, float d, int col) {
        k.p.setShader(null);
        k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 3; i++) {
            float rr = 40 + i * 38;
            k.r.set(k.X(x - rr), k.Y(y - rr), k.X(x + rr), k.Y(y + rr));
            float st = d > 0 ? -40 : 140;
            k.p.setStrokeWidth(20 * k.s); k.p.setColor(Toon.OUTLINE);
            k.c.drawArc(k.r, st, 80, false, k.p);
            k.p.setStrokeWidth(11 * k.s); k.p.setColor(col);
            k.c.drawArc(k.r, st, 80, false, k.p);
        }
        k.p.setStyle(Paint.Style.FILL);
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
        // 英语课本：小男孩高高举起画着苹果的单词卡，卡片在"说话"（声波），旁边摊开的课本里蹦出字母积木和音符
        out.add(new Cover() {
            public String id() { return "tvenglish"; }
            public void draw(Kit k) {
                k.bg(0xFF7FCBFF, 0xFFE6F6FF);
                k.blob(1380, 200, 260, 0x30FFFFFF);
                k.blob(180, 760, 240, 0x22FFFFFF);
                k.cloud(260, 140, 220); k.cloud(1460, 110, 180);
                k.ground(760, 26, 0xFFA5DC7A);
                k.ground(815, 14, 0xFF86C653);

                // 摊开的课本（右下）
                k.shadow(1200, 812, 330, 22);
                Path lp = new Path();
                lp.moveTo(k.X(1200), k.Y(690)); lp.quadTo(k.X(1030), k.Y(640), k.X(880), k.Y(670));
                lp.lineTo(k.X(900), k.Y(800)); lp.quadTo(k.X(1050), k.Y(775), k.X(1200), k.Y(815)); lp.close();
                k.shape(lp, 0xFFFFFFFF);
                Path rp = new Path();
                rp.moveTo(k.X(1200), k.Y(690)); rp.quadTo(k.X(1370), k.Y(640), k.X(1520), k.Y(670));
                rp.lineTo(k.X(1500), k.Y(800)); rp.quadTo(k.X(1350), k.Y(775), k.X(1200), k.Y(815)); rp.close();
                k.shape(rp, 0xFFFFFFFF);
                CoversA.line(k, 1200, 695, 1200, 810, 5, 0x664A2F2B);
                for (int i = 0; i < 3; i++) {   // 书页上的横线
                    CoversA.line(k, 940, 700 + i * 28, 1150, 712 + i * 26, 6, 0x5542A5F5);
                    CoversA.line(k, 1250, 712 + i * 26, 1460, 700 + i * 28, 6, 0x5542A5F5);
                }

                // 从书里蹦出来的字母积木和音符
                tile(k, "a", 1010, 560, 110, -12, 0xFFFF7043);
                tile(k, "b", 1190, 470, 124, 6, 0xFF42A5F5);
                tile(k, "c", 1380, 560, 110, 14, 0xFF66BB6A);
                CoversB.note(k, 1110, 320, 34, 0xFFFFCA28);
                CoversB.note(k, 1330, 300, 40, 0xFFAB47BC);
                CoversB.note(k, 1480, 420, 30, 0xFFFF6F91);
                k.spark(1290, 400, 22, 0xFFFFFFFF);
                k.spark(930, 450, 20, 0xFFFFFFFF);

                // 小男孩：举起单词卡
                Toon kid = new Toon();
                kid.hairStyle = Toon.HAIR_SHORT; kid.hair = 0xFF5D4037; kid.shirt = 0xFFFFB300; kid.pants = 0xFF3F51B5;
                kid.shoes = 0xFFEF5350; kid.rebuild();
                kid.pose = Toon.HAPPY; kid.lookFront = true; kid.face = 1;
                kid.holding = true; kid.aim = 62;
                Kit.warm(kid, 0.8f);
                k.toon(kid, 360, 800, 560);

                // 单词卡（只画苹果，不写字），挡在手前面
                float cx = 610, cy = 270;
                k.c.save();
                k.c.rotate(-6, k.X(cx), k.Y(cy));
                k.box(cx - 150, cy - 125, cx + 150, cy + 125, 30, 0xFFFFFFFF);
                k.box(cx - 124, cy - 100, cx + 124, cy + 100, 20, 0xFFFFF3C4);
                apple(k, cx, cy + 8, 72);
                k.c.restore();
                k.ball(472, 314, 24, kid.skin);   // 捏着卡片的手
                wave(k, cx + 175, cy - 10, 1, 0xFFFFFFFF);
                k.spark(cx - 190, cy - 140, 26, 0xFFFFFFFF);
                k.spark(160, 420, 20, 0xFFFFFFFF);
            }
        });
    }
}
