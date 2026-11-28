package com.jack.tvcolor;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 原创线稿。坐标系 640 × 480，线宽由调用方的画笔决定。
 * s：描边画笔；f：实心黑色画笔（眼珠、鼻子这类不用涂的小地方）。
 * 前后叠在一起的形状用 stack() 按“从前到后”的顺序画，后面的形状会减掉前面的部分，这样不会出现奇怪的小碎块。
 * 内部的分割线（条纹、窗格）用 clip 限制在形状里面，保证两头都接到轮廓上。
 */
final class Pics {
    static final String[] NAMES = {"小猫咪", "小房子", "小鱼", "小汽车", "蝴蝶", "冰淇淋", "火箭", "小恐龙"};
    static final int COUNT = NAMES.length;

    static void draw(int i, Canvas c, Paint s, Paint f) {
        switch (i) {
            case 0: cat(c, s, f); break;
            case 1: house(c, s, f); break;
            case 2: fish(c, s, f); break;
            case 3: car(c, s, f); break;
            case 4: butterfly(c, s, f); break;
            case 5: iceCream(c, s, f); break;
            case 6: rocket(c, s, f); break;
            default: dino(c, s, f); break;
        }
    }

    // ------------------------------------------------------------ 小工具

    private static Path circle(float x, float y, float r) { Path p = new Path(); p.addCircle(x, y, r, Path.Direction.CW); return p; }
    private static Path oval(float l, float t, float r, float b) { Path p = new Path(); p.addOval(new RectF(l, t, r, b), Path.Direction.CW); return p; }
    private static Path rect(float l, float t, float r, float b) { Path p = new Path(); p.addRect(l, t, r, b, Path.Direction.CW); return p; }
    private static Path rrect(float l, float t, float r, float b, float rad) { Path p = new Path(); p.addRoundRect(new RectF(l, t, r, b), rad, rad, Path.Direction.CW); return p; }
    private static Path poly(float... xy) {
        Path p = new Path();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        p.close();
        return p;
    }
    private static Path union(Path... ps) {
        Path u = new Path(ps[0]);
        for (int i = 1; i < ps.length; i++) u.op(ps[i], Path.Op.UNION);
        return u;
    }
    private static Path star(float cx, float cy, float r) {
        float[] xy = new float[20];
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? r : r * 0.45f;
            xy[i * 2] = cx + (float) Math.cos(a) * rr;
            xy[i * 2 + 1] = cy + (float) Math.sin(a) * rr;
        }
        return poly(xy);
    }

    /** 从前到后画：每个形状先减掉排在它前面的所有形状。 */
    private static void stack(Canvas c, Paint s, Path... frontToBack) {
        Path acc = new Path();
        for (Path p : frontToBack) {
            Path d = new Path(p);
            if (!acc.isEmpty()) d.op(acc, Path.Op.DIFFERENCE);
            c.drawPath(d, s);
            acc.op(p, Path.Op.UNION);
        }
    }

    /** 在 shape 里面画分割线（线可以画长一点，会被裁掉）。 */
    private static void inside(Canvas c, Path shape, Paint s, Path lines) {
        c.save();
        c.clipPath(shape);
        c.drawPath(lines, s);
        c.restore();
    }

    private static void sun(Canvas c, Paint s, float x, float y, float r) {
        c.drawCircle(x, y, r, s);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4 + Math.PI / 8;
            c.drawLine(x + (float) Math.cos(a) * (r + 12), y + (float) Math.sin(a) * (r + 12),
                    x + (float) Math.cos(a) * (r + 30), y + (float) Math.sin(a) * (r + 30), s);
        }
    }

    private static Path cloud(float x, float y, float k) {
        return union(circle(x, y, 26 * k), circle(x + 34 * k, y - 14 * k, 34 * k), circle(x + 72 * k, y, 26 * k),
                rect(x, y - 4 * k, x + 72 * k, y + 26 * k));
    }

    /** 小花：花心在前，花瓣一片压一片。 */
    private static void flower(Canvas c, Paint s, float x, float y, float groundY) {
        c.drawLine(x, y + 14, x, groundY, s);
        Path leaf = new Path();
        leaf.moveTo(x, groundY - 18);
        leaf.quadTo(x + 26, groundY - 40, x + 34, groundY - 26);
        leaf.quadTo(x + 18, groundY - 12, x, groundY - 18);
        leaf.close();
        Path[] parts = new Path[6];
        parts[0] = circle(x, y, 10);
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 2 / 5;
            parts[i + 1] = circle(x + (float) Math.cos(a) * 17, y + (float) Math.sin(a) * 17, 12);
        }
        stack(c, s, parts);
        c.drawPath(leaf, s);
    }

    // ------------------------------------------------------------ 1 小猫咪

    private static void cat(Canvas c, Paint s, Paint f) {
        sun(c, s, 560, 72, 34);
        c.drawLine(-10, 445, 650, 445, s);
        flower(c, s, 80, 385, 445);
        flower(c, s, 560, 395, 445);
        Path head = union(circle(320, 185, 92), poly(238, 150, 246, 56, 300, 103), poly(402, 150, 394, 56, 340, 103));
        Path tail = new Path();
        tail.moveTo(400, 372); tail.quadTo(530, 378, 508, 252); tail.quadTo(500, 226, 478, 244);
        tail.quadTo(494, 340, 396, 336); tail.close();
        Path body = union(oval(215, 245, 425, 420), tail);
        stack(c, s, head, oval(238, 398, 302, 436), oval(338, 398, 402, 436), body);
        c.drawPath(poly(254, 124, 256, 80, 286, 106), s);   // 耳朵里面
        c.drawPath(poly(386, 124, 384, 80, 354, 106), s);
        c.drawOval(new RectF(275, 290, 365, 385), s);       // 肚皮
        c.drawOval(new RectF(262, 150, 300, 196), s);       // 眼睛
        c.drawOval(new RectF(340, 150, 378, 196), s);
        c.drawCircle(284, 177, 10, f);
        c.drawCircle(356, 177, 10, f);
        c.drawPath(poly(308, 205, 332, 205, 320, 219), f);  // 鼻子
        Path m = new Path();
        m.moveTo(320, 218); m.quadTo(312, 236, 296, 230);
        m.moveTo(320, 218); m.quadTo(328, 236, 344, 230);
        c.drawPath(m, s);
        c.drawLine(248, 204, 192, 194, s); c.drawLine(248, 216, 190, 222, s);
        c.drawLine(392, 204, 448, 194, s); c.drawLine(392, 216, 450, 222, s);
    }

    // ------------------------------------------------------------ 2 小房子

    private static void house(Canvas c, Paint s, Paint f) {
        sun(c, s, 78, 74, 34);
        c.drawPath(cloud(420, 72, 1.1f), s);
        c.drawLine(-10, 410, 650, 410, s);
        Path roof = poly(138, 212, 320, 92, 502, 212);
        Path chimney = rect(392, 100, 434, 180);
        Path wall = rect(168, 204, 472, 410);
        Path crown = union(circle(562, 262, 56), circle(530, 292, 40), circle(596, 296, 40));
        Path trunk = rect(548, 300, 578, 410);
        stack(c, s, roof, chimney, wall);
        stack(c, s, crown, trunk);
        c.drawPath(rrect(288, 300, 352, 410, 10), s);           // 门
        c.drawCircle(340, 358, 6, f);
        Path w1 = rect(194, 238, 264, 296), w2 = rect(376, 238, 446, 296);
        c.drawPath(w1, s); c.drawPath(w2, s);
        Path cross = new Path();
        cross.moveTo(229, 230); cross.lineTo(229, 304); cross.moveTo(186, 267); cross.lineTo(272, 267);
        cross.moveTo(411, 230); cross.lineTo(411, 304); cross.moveTo(368, 267); cross.lineTo(454, 267);
        inside(c, union(w1, w2), s, cross);
        c.drawPath(poly(296, 410, 344, 410, 372, 490, 268, 490), s);   // 小路
        flower(c, s, 90, 370, 410);
    }

    // ------------------------------------------------------------ 3 小鱼

    private static void fish(Canvas c, Paint s, Paint f) {
        Path sand = new Path();
        sand.moveTo(-10, 420);
        sand.quadTo(80, 395, 160, 418); sand.quadTo(250, 440, 340, 415); sand.quadTo(430, 392, 520, 418); sand.quadTo(590, 435, 650, 410);
        sand.lineTo(650, 490); sand.lineTo(-10, 490); sand.close();
        Path weed1 = new Path();
        weed1.moveTo(70, 430); weed1.quadTo(40, 360, 78, 300); weed1.quadTo(104, 258, 88, 222);
        weed1.quadTo(122, 270, 100, 320); weed1.quadTo(80, 375, 104, 430); weed1.close();
        Path weed2 = new Path();
        weed2.moveTo(585, 425); weed2.quadTo(612, 370, 580, 320); weed2.quadTo(560, 285, 584, 250);
        weed2.quadTo(552, 300, 566, 335); weed2.quadTo(586, 380, 560, 425); weed2.close();
        stack(c, s, weed1, weed2, star(470, 448, 28), sand);
        Path body = oval(170, 150, 440, 330);
        Path tail = poly(425, 240, 548, 160, 528, 240, 548, 320);
        Path topFin = poly(262, 172, 318, 92, 384, 166);
        Path botFin = poly(282, 318, 318, 374, 356, 314);
        stack(c, s, body, tail, topFin, botFin);
        Path stripes = new Path();
        stripes.moveTo(300, 140); stripes.quadTo(272, 240, 300, 340);
        stripes.moveTo(366, 140); stripes.quadTo(340, 240, 366, 340);
        inside(c, body, s, stripes);
        c.drawCircle(232, 214, 18, s);
        c.drawCircle(236, 217, 8, f);
        Path mouth = new Path();
        mouth.moveTo(180, 252); mouth.quadTo(196, 262, 210, 250);
        c.drawPath(mouth, s);
        c.drawCircle(140, 142, 14, s);
        c.drawCircle(112, 96, 11, s);
        c.drawCircle(132, 52, 9, s);
    }

    // ------------------------------------------------------------ 4 小汽车

    private static void car(Canvas c, Paint s, Paint f) {
        sun(c, s, 560, 70, 32);
        c.drawPath(cloud(70, 80, 1f), s);
        c.drawPath(cloud(290, 60, 0.8f), s);
        Path road = rect(-10, 398, 650, 490);
        Path wheelL = circle(200, 378, 46), wheelR = circle(440, 378, 46);
        Path body = union(rrect(108, 258, 532, 366, 26), poly(188, 262, 244, 182, 402, 182, 458, 262));
        stack(c, s, wheelL, wheelR, body, road);
        c.drawCircle(200, 378, 20, s);
        c.drawCircle(440, 378, 20, s);
        c.drawPath(poly(212, 256, 254, 198, 314, 198, 314, 256), s);   // 车窗
        c.drawPath(poly(332, 256, 332, 198, 390, 198, 432, 256), s);
        Path door = new Path();
        door.moveTo(322, 250); door.lineTo(322, 370);
        inside(c, body, s, door);
        c.drawCircle(510, 296, 13, s);   // 车灯
        c.drawPath(rrect(110, 286, 130, 314, 6), s);
        Path dash = new Path();
        for (int x = -20; x < 660; x += 130) dash.addRect(x, 446, x + 70, 458, Path.Direction.CW);
        Path roadOnly = new Path(road);
        roadOnly.op(union(wheelL, wheelR), Path.Op.DIFFERENCE);
        inside(c, roadOnly, s, dash);
    }

    // ------------------------------------------------------------ 5 蝴蝶

    private static void butterfly(Canvas c, Paint s, Paint f) {
        c.drawLine(-10, 450, 650, 450, s);
        flower(c, s, 90, 390, 450);
        flower(c, s, 548, 380, 450);
        Path head = circle(320, 128, 22), body = oval(306, 148, 334, 352);
        Path lt = oval(124, 94, 318, 262), rt = oval(322, 94, 516, 262);
        Path lb = oval(164, 236, 318, 366), rb = oval(322, 236, 476, 366);
        stack(c, s, head, body, lt, rt, lb, rb);
        c.drawCircle(214, 172, 30, s); c.drawCircle(426, 172, 30, s);
        c.drawCircle(166, 136, 12, s); c.drawCircle(474, 136, 12, s);
        c.drawCircle(244, 302, 24, s); c.drawCircle(396, 302, 24, s);
        Path ant = new Path();
        ant.moveTo(312, 110); ant.quadTo(296, 76, 280, 58);
        ant.moveTo(328, 110); ant.quadTo(344, 76, 360, 58);
        c.drawPath(ant, s);
        c.drawCircle(278, 54, 8, f); c.drawCircle(362, 54, 8, f);
        c.drawCircle(312, 124, 4, f); c.drawCircle(328, 124, 4, f);
    }

    // ------------------------------------------------------------ 6 冰淇淋

    private static void iceCream(Canvas c, Paint s, Paint f) {
        c.drawPath(star(92, 92, 30), s);
        c.drawPath(star(556, 118, 26), s);
        c.drawPath(star(100, 360, 24), s);
        c.drawPath(star(548, 378, 30), s);
        Path cherry = circle(320, 86, 18);
        Path s3 = circle(320, 160, 58), s1 = circle(276, 226, 52), s2 = circle(364, 226, 52);
        Path cone = poly(254, 256, 386, 256, 320, 448);
        stack(c, s, cherry, s3, s1, s2, cone);
        Path hatch = new Path();
        for (int k = -6; k <= 6; k++) {
            hatch.moveTo(320 + k * 26 - 120, 250); hatch.lineTo(320 + k * 26 + 120, 460);
            hatch.moveTo(320 + k * 26 + 120, 250); hatch.lineTo(320 + k * 26 - 120, 460);
        }
        Path coneOnly = new Path(cone);
        coneOnly.op(union(s1, s2), Path.Op.DIFFERENCE);
        inside(c, coneOnly, s, hatch);
        Path stem = new Path();
        stem.moveTo(322, 68); stem.quadTo(330, 44, 352, 38);
        c.drawPath(stem, s);
    }

    // ------------------------------------------------------------ 7 火箭

    private static void rocket(Canvas c, Paint s, Paint f) {
        c.drawCircle(110, 112, 50, s);
        c.drawCircle(96, 96, 12, s); c.drawCircle(128, 128, 9, s);
        c.drawPath(star(540, 80, 28), s);
        c.drawPath(star(520, 330, 22), s);
        c.drawPath(star(110, 380, 26), s);
        c.drawPath(star(590, 210, 16), s);
        Path body = new Path();
        body.moveTo(320, 52); body.quadTo(394, 120, 388, 250); body.lineTo(388, 340);
        body.lineTo(252, 340); body.lineTo(252, 250); body.quadTo(246, 120, 320, 52); body.close();
        Path finL = poly(254, 252, 192, 358, 254, 336), finR = poly(386, 252, 448, 358, 386, 336);
        Path flame = new Path();
        flame.moveTo(266, 340); flame.quadTo(278, 400, 298, 384); flame.quadTo(320, 456, 342, 384);
        flame.quadTo(362, 400, 374, 340); flame.close();
        stack(c, s, body, finL, finR, flame);
        Path band = new Path();
        band.moveTo(200, 122); band.lineTo(440, 122);
        band.moveTo(200, 300); band.lineTo(440, 300);
        inside(c, body, s, band);
        c.drawCircle(320, 202, 34, s);
        c.drawCircle(320, 202, 23, s);
    }

    // ------------------------------------------------------------ 8 小恐龙

    private static void dino(Canvas c, Paint s, Paint f) {
        sun(c, s, 82, 72, 32);
        Path volcano = poly(420, 420, 500, 258, 566, 258, 660, 420);
        Path lava = new Path();
        lava.moveTo(492, 274); lava.quadTo(512, 310, 526, 278); lava.quadTo(542, 318, 560, 270); lava.lineTo(576, 274);
        lava.lineTo(576, 230); lava.lineTo(492, 230); lava.close();
        Path egg = oval(372, 352, 424, 418);
        stack(c, s, egg, volcano);
        inside(c, volcano, s, lava);
        Path crack = new Path();
        crack.moveTo(366, 384); crack.lineTo(382, 374); crack.lineTo(392, 388); crack.lineTo(404, 372); crack.lineTo(414, 386); crack.lineTo(430, 376);
        inside(c, egg, s, crack);
        c.drawLine(-10, 420, 650, 420, s);
        Path head = union(rrect(266, 168, 330, 300, 28), rrect(278, 132, 404, 206, 34));
        Path legL = rrect(186, 362, 222, 422, 12), legR = rrect(270, 362, 306, 422, 12);
        Path body = oval(150, 255, 340, 390);
        Path tail = new Path();
        tail.moveTo(166, 336); tail.quadTo(82, 344, 48, 298); tail.quadTo(100, 318, 172, 296); tail.close();
        Path sp1 = poly(176, 276, 190, 236, 214, 264), sp2 = poly(214, 262, 234, 220, 256, 258), sp3 = poly(254, 260, 272, 224, 290, 266);
        stack(c, s, head, legL, legR, body, tail, sp1, sp2, sp3);
        c.drawOval(new RectF(206, 300, 306, 372), s);   // 肚皮
        c.drawOval(new RectF(352, 148, 376, 176), s);   // 眼睛
        c.drawCircle(366, 163, 6, f);
        c.drawCircle(394, 158, 4, f);                   // 鼻孔
        Path smile = new Path();
        smile.moveTo(330, 186); smile.quadTo(360, 200, 392, 186);
        c.drawPath(smile, s);
    }
}
