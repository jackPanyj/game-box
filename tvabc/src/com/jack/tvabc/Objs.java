package com.jack.tvabc;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * A～Z 每个字母一个原创小图（代码画的实心色块）。局部坐标 -100..100，调用时给中心和半边长。
 * 只在 UI 线程用，共用静态的 RectF / Path，画的时候不 new 对象。
 */
final class Objs {
    static final String[] WORDS = {"Apple", "Ball", "Cat", "Duck", "Egg", "Fish", "Grapes", "Hat", "Ice cream", "Jellyfish",
            "Kite", "Lemon", "Moon", "Nest", "Orange", "Pig", "Queen", "Rainbow", "Sun", "Tree",
            "Umbrella", "Van", "Watermelon", "Xylophone", "Yo-yo", "Zebra"};
    static final String[] CN = {"苹果", "皮球", "小猫", "鸭子", "鸡蛋", "小鱼", "葡萄", "帽子", "冰淇淋", "水母",
            "风筝", "柠檬", "月亮", "鸟窝", "橙子", "小猪", "女王", "彩虹", "太阳", "大树",
            "雨伞", "面包车", "西瓜", "木琴", "悠悠球", "斑马"};

    private static final RectF r = new RectF();
    private static final Path path = new Path(), path2 = new Path();
    private static final int DARK = 0xFF37474F;

    private Objs() { }

    static void draw(Canvas c, int i, Paint p, float cx, float cy, float size) {
        c.save();
        c.translate(cx, cy);
        c.scale(size / 100f, size / 100f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        switch (i) {
            case 0: apple(c, p); break;
            case 1: ball(c, p); break;
            case 2: cat(c, p); break;
            case 3: duck(c, p); break;
            case 4: egg(c, p); break;
            case 5: fish(c, p); break;
            case 6: grapes(c, p); break;
            case 7: hat(c, p); break;
            case 8: iceCream(c, p); break;
            case 9: jelly(c, p); break;
            case 10: kite(c, p); break;
            case 11: lemon(c, p); break;
            case 12: moon(c, p); break;
            case 13: nest(c, p); break;
            case 14: orange(c, p); break;
            case 15: pig(c, p); break;
            case 16: crown(c, p); break;
            case 17: rainbow(c, p); break;
            case 18: sun(c, p); break;
            case 19: tree(c, p); break;
            case 20: umbrella(c, p); break;
            case 21: van(c, p); break;
            case 22: melon(c, p); break;
            case 23: xylo(c, p); break;
            case 24: yoyo(c, p); break;
            default: zebra(c, p); break;
        }
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    // ------------------------------------------------------------ 小工具

    private static void col(Paint p, int color) { p.setColor(color); }
    private static void oval(Canvas c, Paint p, float l, float t, float rr, float b) { r.set(l, t, rr, b); c.drawOval(r, p); }
    private static void rrect(Canvas c, Paint p, float l, float t, float rr, float b, float rad) { r.set(l, t, rr, b); c.drawRoundRect(r, rad, rad, p); }
    private static void poly(Canvas c, Paint p, float... xy) {
        path.reset();
        path.moveTo(xy[0], xy[1]);
        for (int k = 2; k < xy.length; k += 2) path.lineTo(xy[k], xy[k + 1]);
        path.close();
        c.drawPath(path, p);
    }
    private static void stroke(Paint p, int color, float w) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(color); }
    private static void fill(Paint p) { p.setStyle(Paint.Style.FILL); }
    private static void eyes(Canvas c, Paint p, float dx, float y, float rad) {
        col(p, DARK);
        c.drawCircle(-dx, y, rad, p);
        c.drawCircle(dx, y, rad, p);
        col(p, 0xFFFFFFFF);
        c.drawCircle(-dx + rad * 0.35f, y - rad * 0.35f, rad * 0.35f, p);
        c.drawCircle(dx + rad * 0.35f, y - rad * 0.35f, rad * 0.35f, p);
    }
    private static void smile(Canvas c, Paint p, float y, float w) {
        stroke(p, DARK, 5);
        r.set(-w, y - w * 0.6f, w, y + w * 0.6f);
        c.drawArc(r, 20, 140, false, p);
        fill(p);
    }
    private static void leaf(Canvas c, Paint p, float x, float y, float rot) {
        c.save();
        c.rotate(rot, x, y);
        col(p, 0xFF7CB342);
        oval(c, p, x, y - 13, x + 50, y + 13);
        col(p, 0xFF558B2F);
        c.drawRect(x + 4, y - 1.5f, x + 44, y + 1.5f, p);
        c.restore();
    }

    // ------------------------------------------------------------ A～Z

    private static void apple(Canvas c, Paint p) {
        col(p, 0xFF6D4C41); rrect(c, p, -6, -82, 6, -38, 5);
        leaf(c, p, 4, -60, -30);
        col(p, 0xFFE53935);
        c.drawCircle(-28, 12, 60, p);
        c.drawCircle(28, 12, 60, p);
        col(p, 0xFFC62828); oval(c, p, -14, -46, 14, -36);
        col(p, 0x66FFFFFF); oval(c, p, -62, -22, -36, 22);
    }

    private static void ball(Canvas c, Paint p) {
        col(p, 0xFF1E88E5);
        c.drawCircle(0, 0, 86, p);
        c.save();
        path2.reset(); path2.addCircle(0, 0, 86, Path.Direction.CW);
        c.clipPath(path2);
        col(p, 0xFFFFEB3B); c.drawRect(-100, -24, 100, 24, p);
        col(p, 0xFFE53935); c.drawRect(-24, -100, 24, 100, p);
        col(p, 0xFF43A047); c.drawCircle(0, 0, 30, p);
        c.restore();
        col(p, 0x77FFFFFF); c.drawCircle(-38, -40, 16, p);
    }

    private static void cat(Canvas c, Paint p) {
        col(p, 0xFFFFA726);
        poly(c, p, -78, -25, -62, -98, -18, -60);
        poly(c, p, 78, -25, 62, -98, 18, -60);
        col(p, 0xFFF8BBD0);
        poly(c, p, -64, -40, -58, -80, -32, -58);
        poly(c, p, 64, -40, 58, -80, 32, -58);
        col(p, 0xFFFFA726); c.drawCircle(0, 12, 78, p);
        col(p, 0xFFFFE0B2); oval(c, p, -40, 20, 40, 80);
        col(p, 0xFFF57C00);
        rrect(c, p, -8, -62, 8, -30, 6);
        rrect(c, p, -34, -58, -22, -34, 6);
        rrect(c, p, 22, -58, 34, -34, 6);
        eyes(c, p, 30, 4, 11);
        col(p, 0xFFF06292); poly(c, p, -10, 26, 10, 26, 0, 37);
        stroke(p, DARK, 4);
        r.set(-18, 30, 0, 50); c.drawArc(r, 0, 160, false, p);
        r.set(0, 30, 18, 50); c.drawArc(r, 20, 160, false, p);
        stroke(p, 0xAA5D4037, 3);
        c.drawLine(-30, 38, -84, 28, p); c.drawLine(-30, 46, -84, 52, p);
        c.drawLine(30, 38, 84, 28, p); c.drawLine(30, 46, 84, 52, p);
        fill(p);
    }

    private static void duck(Canvas c, Paint p) {
        col(p, 0xFF4FC3F7); rrect(c, p, -100, 58, 100, 96, 19);
        col(p, 0xFFB3E5FC); rrect(c, p, -70, 66, -20, 74, 4); rrect(c, p, 20, 80, 70, 88, 4);
        col(p, 0xFFFFEB3B);
        poly(c, p, -70, 10, -100, -22, -58, -6);
        oval(c, p, -82, -8, 70, 72);
        c.drawCircle(40, -42, 42, p);
        col(p, 0xFFFDD835); oval(c, p, -48, 8, 20, 50);
        col(p, 0xFFFF9800); poly(c, p, 74, -48, 108, -36, 74, -24);
        col(p, DARK); c.drawCircle(52, -52, 7, p);
        col(p, 0xFFFFFFFF); c.drawCircle(54, -54, 2.5f, p);
        col(p, 0xFFFFAB91); c.drawCircle(36, -30, 7, p);
    }

    private static void egg(Canvas c, Paint p) {
        col(p, 0xFFFFE0B2);
        oval(c, p, -52, -88, 52, 40);
        oval(c, p, -60, -30, 60, 72);
        col(p, 0x88FFFFFF); oval(c, p, -36, -62, -16, -22);
        col(p, 0xFFEF5350);
        r.set(-66, -6, 66, 98); c.drawArc(r, 0, 180, true, p);
        rrect(c, p, -34, 88, 34, 100, 6);
        col(p, 0xFFFFFFFF);
        c.drawCircle(-30, 66, 7, p); c.drawCircle(0, 74, 7, p); c.drawCircle(30, 66, 7, p);
    }

    private static void fish(Canvas c, Paint p) {
        col(p, 0xFFFF7043);
        poly(c, p, -55, 0, -100, -48, -92, 0, -100, 48);
        poly(c, p, -24, -42, 6, -84, 34, -40);
        poly(c, p, -10, 40, 10, 66, 22, 40);
        oval(c, p, -76, -52, 80, 52);
        col(p, 0xFFFFCCBC);
        oval(c, p, -36, -44, -16, 44);
        oval(c, p, -4, -48, 14, 48);
        col(p, 0xFFFFFFFF); c.drawCircle(42, -10, 15, p);
        col(p, DARK); c.drawCircle(46, -10, 8, p);
        stroke(p, 0xFFBF360C, 4);
        r.set(56, 10, 74, 26); c.drawArc(r, 200, 140, false, p);
        fill(p);
    }

    private static void grapes(Canvas c, Paint p) {
        col(p, 0xFF6D4C41); rrect(c, p, -4, -88, 6, -44, 4);
        leaf(c, p, 6, -66, -20);
        float[] xy = {-48, -24, -16, -24, 16, -24, 48, -24, -32, 10, 0, 10, 32, 10, -16, 44, 16, 44, 0, 76};
        for (int k = 0; k < xy.length; k += 2) {
            col(p, 0xFF8E24AA); c.drawCircle(xy[k], xy[k + 1], 23, p);
            col(p, 0xFFCE93D8); c.drawCircle(xy[k] - 8, xy[k + 1] - 8, 6, p);
        }
    }

    private static void hat(Canvas c, Paint p) {
        col(p, 0xFFF9A825); oval(c, p, -100, 18, 100, 66);
        col(p, 0xFFFFCA28);
        oval(c, p, -98, 14, 98, 58);
        oval(c, p, -56, -66, 56, 0);
        c.drawRect(-56, -32, 56, 38, p);
        col(p, 0xFFE53935); c.drawRect(-57, 6, 57, 28, p);
        col(p, 0xFFFFFFFF);
        for (int k = 0; k < 5; k++) {
            double a = k * Math.PI * 2 / 5;
            c.drawCircle(30 + (float) Math.cos(a) * 9, 17 + (float) Math.sin(a) * 9, 7, p);
        }
        col(p, 0xFFFFC107); c.drawCircle(30, 17, 6, p);
    }

    private static void iceCream(Canvas c, Paint p) {
        col(p, 0xFFFFB74D); poly(c, p, -46, 4, 46, 4, 0, 100);
        stroke(p, 0xFFE65100, 3);
        c.drawLine(-30, 10, 10, 80, p); c.drawLine(0, 8, 22, 46, p);
        c.drawLine(30, 10, -10, 80, p); c.drawLine(0, 8, -22, 46, p);
        fill(p);
        col(p, 0xFFF48FB1); c.drawCircle(-24, -16, 40, p);
        col(p, 0xFFA5D6A7); c.drawCircle(24, -16, 40, p);
        col(p, 0xFF8D6E63); c.drawCircle(0, -52, 38, p);
        col(p, 0x55FFFFFF); c.drawCircle(-14, -64, 9, p);
        stroke(p, 0xFF558B2F, 4); c.drawLine(0, -90, 10, -104, p); fill(p);
        col(p, 0xFFE53935); c.drawCircle(0, -88, 12, p);
    }

    private static void jelly(Canvas c, Paint p) {
        stroke(p, 0xFFF8BBD0, 9);
        for (int k = 0; k < 4; k++) {
            float x = -45 + k * 30;
            path.reset();
            path.moveTo(x, 10);
            path.quadTo(x - 18, 35, x, 58);
            path.quadTo(x + 18, 80, x, 98);
            c.drawPath(path, p);
        }
        fill(p);
        col(p, 0xFFF06292);
        r.set(-78, -86, 78, 62); c.drawArc(r, 180, 180, true, p);
        for (int k = 0; k < 5; k++) c.drawCircle(-62 + k * 31, -12, 16, p);
        col(p, 0x55FFFFFF); oval(c, p, -52, -70, -26, -40);
        eyes(c, p, 24, -36, 9);
        smile(c, p, -16, 14);
    }

    private static void kite(Canvas c, Paint p) {
        stroke(p, 0xFF795548, 3);
        path.reset(); path.moveTo(0, 70); path.quadTo(30, 90, 10, 100); path.quadTo(-10, 110, 40, 120);
        c.drawPath(path, p);
        fill(p);
        col(p, 0xFFE53935); poly(c, p, 0, -96, 0, -16, -66, -16);
        col(p, 0xFFFFEB3B); poly(c, p, 0, -96, 66, -16, 0, -16);
        col(p, 0xFF1E88E5); poly(c, p, -66, -16, 0, -16, 0, 72);
        col(p, 0xFF43A047); poly(c, p, 66, -16, 0, 72, 0, -16);
        col(p, 0xFFFF9800);
        poly(c, p, 18, 88, 2, 80, 2, 96);
        poly(c, p, 18, 88, 34, 80, 34, 96);
    }

    private static void lemon(Canvas c, Paint p) {
        col(p, 0xFFFDD835);
        c.drawCircle(-80, 4, 13, p);
        c.drawCircle(80, -4, 13, p);
        col(p, 0xFFFFEE58); oval(c, p, -82, -56, 82, 58);
        col(p, 0x88FFFFFF); oval(c, p, -50, -40, -10, -24);
        leaf(c, p, 50, -50, -40);
    }

    private static void moon(Canvas c, Paint p) {
        path.reset(); path.addCircle(0, 0, 80, Path.Direction.CW);
        path2.reset(); path2.addCircle(42, -26, 70, Path.Direction.CW);
        path.op(path2, Path.Op.DIFFERENCE);
        col(p, 0xFFFFD54F); c.drawPath(path, p);
        stroke(p, DARK, 5);
        r.set(-56, -10, -36, 6); c.drawArc(r, 20, 140, false, p);
        fill(p);
        col(p, 0xFFFFAB91); c.drawCircle(-38, 24, 8, p);
        col(p, 0xFFFFEB3B);
        c.drawCircle(60, 50, 7, p); c.drawCircle(80, 10, 5, p); c.drawCircle(40, 80, 5, p);
    }

    private static void nest(Canvas c, Paint p) {
        col(p, 0xFF81D4FA);
        oval(c, p, -64, -40, -14, 26);
        oval(c, p, 14, -40, 64, 26);
        col(p, 0xFF4FC3F7); oval(c, p, -26, -56, 26, 14);
        col(p, 0xFFFFFFFF); c.drawCircle(-10, -36, 5, p);
        col(p, 0xFF8D6E63);
        r.set(-96, -30, 96, 92); c.drawArc(r, 0, 180, true, p);
        stroke(p, 0xFF5D4037, 4);
        c.drawLine(-84, 40, 60, 60, p); c.drawLine(-60, 72, 84, 42, p); c.drawLine(-90, 34, 90, 30, p);
        fill(p);
    }

    private static void orange(Canvas c, Paint p) {
        col(p, 0xFF6D4C41); rrect(c, p, -4, -84, 5, -62, 3);
        leaf(c, p, 4, -72, -20);
        col(p, 0xFFFF9800); c.drawCircle(0, 8, 80, p);
        col(p, 0xFFF57C00);
        for (int k = 0; k < 9; k++) c.drawCircle(-50 + (k * 37 % 100), -20 + (k * 53 % 80), 3.5f, p);
        col(p, 0x66FFFFFF); oval(c, p, -52, -36, -26, -6);
    }

    private static void pig(Canvas c, Paint p) {
        col(p, 0xFFF48FB1);
        poly(c, p, -72, -30, -70, -96, -24, -62);
        poly(c, p, 72, -30, 70, -96, 24, -62);
        col(p, 0xFFF8BBD0); c.drawCircle(0, 10, 80, p);
        col(p, 0xFFF48FB1); oval(c, p, -36, 14, 36, 62);
        col(p, 0xFFC2185B); oval(c, p, -18, 28, -6, 48); oval(c, p, 6, 28, 18, 48);
        eyes(c, p, 32, -16, 10);
        col(p, 0xFFF06292); c.drawCircle(-54, 24, 10, p); c.drawCircle(54, 24, 10, p);
    }

    private static void crown(Canvas c, Paint p) {
        col(p, 0xFFFFC107); poly(c, p, -90, 64, -90, -42, -46, 8, 0, -74, 46, 8, 90, -42, 90, 64);
        col(p, 0xFFFFA000); c.drawRect(-90, 40, 90, 70, p);
        col(p, 0xFFFFD54F);
        c.drawCircle(-90, -46, 12, p); c.drawCircle(0, -78, 12, p); c.drawCircle(90, -46, 12, p);
        col(p, 0xFFE53935); c.drawCircle(0, 55, 12, p);
        col(p, 0xFF1E88E5); c.drawCircle(-50, 55, 9, p); c.drawCircle(50, 55, 9, p);
        col(p, 0xFF43A047); c.drawCircle(0, 0, 13, p);
    }

    private static final int[] RAINBOW = {0xFFE53935, 0xFFFF9800, 0xFFFFEB3B, 0xFF43A047, 0xFF1E88E5, 0xFF5E35B1, 0xFF8E24AA};

    private static void rainbow(Canvas c, Paint p) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeWidth(13);
        for (int k = 0; k < 7; k++) {
            float rad = 92 - k * 12.5f;
            r.set(-rad, -rad + 40, rad, rad + 40);
            p.setColor(RAINBOW[k]);
            c.drawArc(r, 180, 180, false, p);
        }
        fill(p);
        col(p, 0xFFCFD8DC);
        for (int sd = -1; sd <= 1; sd += 2) {
            c.drawCircle(sd * 76, 46, 22, p); c.drawCircle(sd * 56, 54, 18, p); c.drawCircle(sd * 94, 56, 16, p);
        }
        col(p, 0xFFF5F5F5);
        for (int sd = -1; sd <= 1; sd += 2) { c.drawCircle(sd * 74, 44, 16, p); c.drawCircle(sd * 58, 52, 12, p); }
    }

    private static void sun(Canvas c, Paint p) {
        col(p, 0xFFFFB300);
        for (int k = 0; k < 12; k++) {
            c.save();
            c.rotate(k * 30);
            poly(c, p, -12, -62, 12, -62, 0, -98);
            c.restore();
        }
        col(p, 0xFFFFEB3B); c.drawCircle(0, 0, 60, p);
        eyes(c, p, 20, -10, 8);
        col(p, 0xFFFFAB91); c.drawCircle(-34, 12, 8, p); c.drawCircle(34, 12, 8, p);
        smile(c, p, 12, 20);
    }

    private static void tree(Canvas c, Paint p) {
        col(p, 0xFF8D6E63); rrect(c, p, -15, 10, 15, 98, 6);
        col(p, 0xFF43A047);
        c.drawCircle(0, -42, 54, p); c.drawCircle(-46, -2, 42, p); c.drawCircle(46, -2, 42, p); c.drawCircle(0, 10, 44, p);
        col(p, 0xFF66BB6A); c.drawCircle(-14, -58, 20, p);
        col(p, 0xFFE53935);
        c.drawCircle(-40, -10, 9, p); c.drawCircle(24, -44, 9, p); c.drawCircle(36, 18, 9, p); c.drawCircle(-6, 22, 9, p);
    }

    private static void umbrella(Canvas c, Paint p) {
        stroke(p, 0xFF5D4037, 9);
        c.drawLine(0, 10, 0, 76, p);
        r.set(-28, 60, 0, 92); c.drawArc(r, 0, 180, false, p);
        fill(p);
        r.set(-96, -84, 96, 104);
        for (int k = 0; k < 6; k++) {
            col(p, k % 2 == 0 ? 0xFFE53935 : 0xFFFFEB3B);
            c.drawArc(r, 180 + k * 30, 30, true, p);
        }
        col(p, 0xFF5D4037); c.drawCircle(0, -86, 7, p);
    }

    private static void van(Canvas c, Paint p) {
        col(p, 0xFF29B6F6); rrect(c, p, -96, -52, 96, 48, 24);
        col(p, 0xFFE1F5FE);
        rrect(c, p, 42, -40, 84, -2, 10);
        rrect(c, p, -82, -40, -32, -2, 8);
        rrect(c, p, -24, -40, 28, -2, 8);
        col(p, 0xFFFFFFFF); c.drawRect(-96, 12, 96, 22, p);
        col(p, 0xFFFFEB3B); c.drawCircle(88, 30, 7, p);
        col(p, DARK); c.drawCircle(-54, 50, 23, p); c.drawCircle(54, 50, 23, p);
        col(p, 0xFFB0BEC5); c.drawCircle(-54, 50, 9, p); c.drawCircle(54, 50, 9, p);
    }

    private static void melon(Canvas c, Paint p) {
        r.set(-100, -80, 100, 120); col(p, 0xFF43A047); c.drawArc(r, 0, 180, true, p);
        r.set(-90, -70, 90, 110); col(p, 0xFFC5E1A5); c.drawArc(r, 0, 180, true, p);
        r.set(-82, -62, 82, 102); col(p, 0xFFEF5350); c.drawArc(r, 0, 180, true, p);
        col(p, DARK);
        float[] xy = {-48, 40, -16, 56, 16, 56, 48, 40, -30, 76, 0, 84, 30, 76};
        for (int k = 0; k < xy.length; k += 2) oval(c, p, xy[k] - 4, xy[k + 1] - 7, xy[k] + 4, xy[k + 1] + 7);
    }

    private static void xylo(Canvas c, Paint p) {
        col(p, 0xFF8D6E63);
        c.save(); c.rotate(-8); rrect(c, p, -100, -64, 100, -52, 6); c.restore();
        c.save(); c.rotate(8); rrect(c, p, -100, 52, 100, 64, 6); c.restore();
        for (int k = 0; k < 6; k++) {
            float x = -82 + k * 30, h = 78 - k * 8;
            col(p, RAINBOW[k]);
            rrect(c, p, x, -h, x + 24, h, 8);
            col(p, 0xFFECEFF1); c.drawCircle(x + 12, -h + 14, 3.5f, p); c.drawCircle(x + 12, h - 14, 3.5f, p);
        }
        stroke(p, 0xFF795548, 6);
        c.drawLine(30, 96, 90, 30, p); c.drawLine(-10, 98, 60, 44, p);
        fill(p);
        col(p, 0xFFE53935); c.drawCircle(90, 30, 12, p); c.drawCircle(60, 44, 12, p);
    }

    private static void yoyo(Canvas c, Paint p) {
        stroke(p, 0xFF795548, 4); c.drawLine(0, -100, 0, -30, p); fill(p);
        col(p, 0xFF8D6E63); c.drawCircle(0, -100, 8, p);
        col(p, 0xFFE53935); c.drawCircle(0, 22, 72, p);
        col(p, 0xFFEF9A9A); c.drawCircle(0, 22, 46, p);
        col(p, 0xFFB71C1C); c.drawCircle(0, 22, 18, p);
        col(p, 0x77FFFFFF); oval(c, p, -50, -20, -26, 10);
    }

    private static void zebra(Canvas c, Paint p) {
        col(p, DARK);
        poly(c, p, -46, -50, -60, -100, -18, -66);
        poly(c, p, 46, -50, 60, -100, 18, -66);
        rrect(c, p, -16, -98, 16, -50, 10);
        oval(c, p, -58, -78, 58, 82);
        col(p, 0xFFFFFFFF); oval(c, p, -52, -72, 52, 76);
        c.save();
        path2.reset(); r.set(-52, -72, 52, 76); path2.addOval(r, Path.Direction.CW);
        c.clipPath(path2);
        col(p, DARK);
        for (int k = 0; k < 4; k++) {
            float y = -58 + k * 24;
            poly(c, p, -60, y, -18, y + 6, -60, y + 12);
            poly(c, p, 60, y, 18, y + 6, 60, y + 12);
        }
        c.restore();
        col(p, 0xFF9E9E9E); oval(c, p, -40, 28, 40, 86);
        col(p, DARK); oval(c, p, -22, 48, -10, 64); oval(c, p, 10, 48, 22, 64);
        eyes(c, p, 24, -10, 9);
    }
}
