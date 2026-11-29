package com.jack.covergen;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.List;

/** 封面第 F 组：抢答小擂台。 */
final class CoversF {

    /** 抢答台 + 顶上一盏大抢答灯（lit 时发光带光芒）。 */
    private static void desk(Kit k, float cx, float top, int col, boolean lit) {
        k.box(cx - 170, top, cx + 170, 940, 30, Toon.dark(col, 0.72f));
        CoversA.frect(k, cx - 166, top + 4, cx + 166, top + 30, 14, Toon.light(col, 0.25f));
        k.star(cx, top + 130, 46, 0xFFFFD54F);   // 台子正面的星星贴纸
        float lx = cx, ly = top - 30, r = 66;
        if (lit) {
            CoversA.fcirc(k, lx, ly - 10, r * 2.1f, (Toon.light(col, 0.5f) & 0x00FFFFFF) | 0x55000000);
            for (int a = 0; a < 12; a++) {
                double ang = a * Math.PI / 6 + 0.2;
                CoversA.line(k, lx + (float) Math.cos(ang) * r * 1.45f, ly - 10 + (float) Math.sin(ang) * r * 1.45f,
                        lx + (float) Math.cos(ang) * r * 2.05f, ly - 10 + (float) Math.sin(ang) * r * 2.05f, 12, 0xEEFFF59D);
            }
        }
        k.box(lx - r - 22, ly + 14, lx + r + 22, ly + 42, 12, 0xFFB0BEC5);   // 灯座
        Path p = new Path();
        k.r.set(k.X(lx - r), k.Y(ly - r), k.X(lx + r), k.Y(ly + r));
        p.arcTo(k.r, 180, 180);
        p.lineTo(k.X(lx + r), k.Y(ly + 16)); p.lineTo(k.X(lx - r), k.Y(ly + 16)); p.close();
        k.shape(p, lit ? Toon.light(col, 0.35f) : Toon.dark(col, 0.55f));
        k.highlight(lx - r * 0.35f, ly - r * 0.35f, r * 0.35f);
    }

    static void register(List<Cover> out) {
        // 抢答小擂台：紫色舞台、彩旗，1P 蓝衣男孩拍亮了蓝灯高兴得跳，2P 红衣女孩伸手去抢红灯，中间题板上一个大问号
        out.add(new Cover() {
            public String id() { return "tvquiz"; }
            public void draw(Kit k) {
                k.bg(0xFF35267E, 0xFFB050B0);
                for (int i = 0; i < 3; i++) {   // 聚光灯
                    float x = 300 + i * 500;
                    Path p = new Path();
                    p.moveTo(k.X(x - 30), k.Y(-10)); p.lineTo(k.X(x + 30), k.Y(-10));
                    p.lineTo(k.X(x + 230), k.Y(860)); p.lineTo(k.X(x - 230), k.Y(860)); p.close();
                    CoversA.flat(k, 0x1CFFFFF0); k.c.drawPath(p, k.p);
                }
                CoversA.fcirc(k, 290, 0, 320, 0x2642A5F5);
                CoversA.fcirc(k, 1310, 0, 320, 0x26EF5350);
                for (int i = 0; i < 30; i++) {
                    float x = (i * 397) % 1600, y = 170 + (i * 211) % 520;
                    CoversA.fcirc(k, x, y, 3 + i % 3, 0x88FFF0C8);
                }
                CoversA.line(k, -20, 66, 1620, 66, 4, 0x88FFFFFF);   // 彩旗
                int[] fc = {0xFF64B5F6, 0xFFEF9A9A, 0xFFFFE082};
                for (int i = 0; i < 14; i++) {
                    float x = i * 120;
                    Path p = new Path();
                    p.moveTo(k.X(x + 10), k.Y(66)); p.lineTo(k.X(x + 110), k.Y(66)); p.lineTo(k.X(x + 60), k.Y(132)); p.close();
                    k.shape(p, fc[i % 3]);
                }
                CoversA.frect(k, -20, 830, 1620, 920, 0, 0xFF8D5A3B);   // 地板
                CoversA.frect(k, -20, 830, 1620, 846, 0, 0xFFA86F48);
                // 中间的题板：大问号（画出来的形状）
                k.box(560, 210, 1040, 560, 40, 0xFFFFFBF3);
                k.box(650, 182, 950, 236, 26, 0xFF7E57C2);
                Path qm = new Path();
                k.r.set(k.X(726), k.Y(262), k.X(874), k.Y(410));
                qm.arcTo(k.r, 180, 270);
                qm.lineTo(k.X(800), k.Y(450));
                k.p.setShader(null);
                k.p.setStyle(Paint.Style.STROKE);
                k.p.setStrokeCap(Paint.Cap.ROUND); k.p.setStrokeJoin(Paint.Join.ROUND);
                k.p.setStrokeWidth(54 * k.s); k.p.setColor(Toon.OUTLINE);
                k.c.drawPath(qm, k.p);
                k.p.setStrokeWidth(40 * k.s); k.p.setColor(0xFFFFA726);
                k.c.drawPath(qm, k.p);
                k.p.setStyle(Paint.Style.FILL);
                k.ball(800, 510, 26, 0xFFFFA726);
                // 三个选项小牌：颜色、星星、方块
                for (int i = 0; i < 3; i++) k.box(600 + i * 140, 600, 720 + i * 140, 700, 22, i == 1 ? 0xFFC8F2C2 : 0xFFFFFFFF);
                k.ball(660, 650, 30, 0xFFE53935);
                k.star(800, 653, 36, 0xFFFFA726);
                k.box(918, 628, 962, 672, 6, 0xFF1E88E5);
                // 1P：蓝衣男孩，灯亮了，高兴地跳起来
                Toon a = new Toon();
                a.shirt = 0xFF42A5F5; a.pants = 0xFF283593; a.shoes = Color.WHITE; a.hat = Toon.HAT_CAP; a.hatColor = 0xFF1565C0;
                a.hairStyle = Toon.HAIR_SHORT; a.hair = 0xFF5D4037; a.rebuild();
                a.pose = Toon.HAPPY; a.face = 1; a.lookFront = true; a.mood = Toon.EXCITED;
                Kit.warm(a, 0.5f);
                k.toon(a, 290, 690, 540);
                desk(k, 290, 680, 0xFF42A5F5, true);
                // 2P：红衣女孩，伸手去抢
                Toon b = new Toon();
                b.shirt = 0xFFEF5350; b.skirt = true; b.pants = 0xFFC62828; b.shoes = 0xFFC62828; b.hairStyle = Toon.HAIR_PONY;
                b.hair = 0xFF3E2723; b.tieColor = 0xFFFFEB3B; b.rebuild();
                b.pose = Toon.IDLE; b.face = -1; b.holding = true; b.aim = 30; b.mood = Toon.EXCITED;
                Kit.warm(b, 0.5f);
                k.toon(b, 1310, 700, 520);
                desk(k, 1310, 680, 0xFFEF5350, false);
                k.star(470, 330, 34, 0xFFFFD54F);
                k.star(430, 230, 22, 0xFFFFF176);
                k.spark(1130, 300, 28, 0xFFFFFFFF);
                k.spark(500, 470, 20, 0xFFFFFFFF);
                k.spark(1500, 360, 22, 0xFFFFFFFF);
            }
        });
    }
}
