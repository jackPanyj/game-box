package com.jack.tvjigsaw;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 原创小物件，全部用代码画。每个物件画在以 (0,0) 为中心、大约 100×100 的格子里，
 * 调用方负责平移、缩放、左右翻转。col 是主色，其他颜色由主色推出来或固定。
 */
final class Art {
    static final int TREE = 0, FLOWER = 1, SUN = 2, CLOUD = 3, HOUSE = 4, CAT = 5, DOG = 6, BIRD = 7, FISH = 8, STAR = 9,
            BALLOON = 10, BALL = 11, APPLE = 12, CUP = 13, BOAT = 14, CAR = 15, ROCKET = 16, PLANET = 17, MOON = 18, MUSHROOM = 19,
            BUTTERFLY = 20, COW = 21, CHICK = 22, SNOWMAN = 23, HEART = 24, CAKE = 25, CRAB = 26, SNAIL = 27, UMBRELLA = 28, TENT = 29,
            DUCK = 30, KITE = 31, CLOCK = 32, TEAPOT = 33, CARROT = 34, FROG = 35, PINE = 36, GIFT = 37, LAMP = 38, TEDDY = 39;

    /** 调色板：0 红 1 橙 2 黄 3 绿 4 蓝 5 紫 6 粉 7 棕 8 白 9 灰 10 青 11 天蓝 12 深灰 */
    static final int[] PAL = {
            0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFFF06292,
            0xFF8D6E63, 0xFFFAFAFA, 0xFF90A4AE, 0xFF26A69A, 0xFF4FC3F7, 0xFF455A64};

    /** 左右翻过来能看出不一样的物件。 */
    static boolean asym(int t) {
        switch (t) {
            case CLOUD: case HOUSE: case CAT: case DOG: case BIRD: case FISH: case BALLOON: case APPLE: case CUP: case BOAT:
            case CAR: case ROCKET: case PLANET: case MOON: case COW: case CHICK: case SNOWMAN: case CAKE: case SNAIL: case UMBRELLA:
            case TENT: case DUCK: case KITE: case CLOCK: case TEAPOT: case CARROT: case LAMP: case TEDDY:
                return true;
            default:
                return false;
        }
    }

    private static final Path P = new Path(), Q = new Path();
    private static final RectF R = new RectF();

    static int shade(int c, float f) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) * f), (int) (Color.green(c) * f), (int) (Color.blue(c) * f));
    }

    static int light(int c, float f) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) + (255 - Color.red(c)) * f),
                (int) (Color.green(c) + (255 - Color.green(c)) * f), (int) (Color.blue(c) + (255 - Color.blue(c)) * f));
    }

    private static void oval(Canvas c, Paint p, float l, float t, float r, float b) { R.set(l, t, r, b); c.drawOval(R, p); }
    private static void rr(Canvas c, Paint p, float l, float t, float r, float b, float rad) { R.set(l, t, r, b); c.drawRoundRect(R, rad, rad, p); }
    private static void tri(Canvas c, Paint p, float x1, float y1, float x2, float y2, float x3, float y3) {
        P.reset(); P.moveTo(x1, y1); P.lineTo(x2, y2); P.lineTo(x3, y3); P.close(); c.drawPath(P, p);
    }
    private static void line(Canvas c, Paint p, float x1, float y1, float x2, float y2, float w) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(x1, y1, x2, y2, p);
        p.setStyle(Paint.Style.FILL);
    }
    private static void eye(Canvas c, Paint p, float x, float y, float r) {
        p.setColor(0xFF263238); c.drawCircle(x, y, r, p);
        p.setColor(Color.WHITE); c.drawCircle(x + r * 0.35f, y - r * 0.35f, r * 0.35f, p);
    }
    private static void starPath(Path path, float cx, float cy, float r, float inner) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? r : r * inner;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
    }
    private static void heartPath(Path path, float cx, float cy, float r) {
        path.reset();
        path.moveTo(cx, cy + r * 0.9f);
        path.cubicTo(cx - r * 1.5f, cy - r * 0.1f, cx - r * 0.9f, cy - r * 1.3f, cx, cy - r * 0.45f);
        path.cubicTo(cx + r * 0.9f, cy - r * 1.3f, cx + r * 1.5f, cy - r * 0.1f, cx, cy + r * 0.9f);
        path.close();
    }

    static void draw(Canvas c, Paint p, int type, int col) {
        p.setStyle(Paint.Style.FILL);
        int dark = shade(col, 0.72f), lite = light(col, 0.45f);
        switch (type) {
            case TREE:
                p.setColor(0xFF795548); rr(c, p, -9, 4, 9, 50, 4);
                p.setColor(dark); c.drawCircle(-22, 4, 22, p); c.drawCircle(22, 4, 22, p);
                p.setColor(col); c.drawCircle(0, -18, 30, p); c.drawCircle(-18, -2, 20, p); c.drawCircle(18, -2, 20, p); c.drawCircle(0, 6, 22, p);
                p.setColor(lite); c.drawCircle(-10, -26, 8, p);
                break;
            case FLOWER:
                p.setColor(0xFF43A047); line(c, p, 0, 0, 0, 50, 6);
                oval(c, p, 2, 24, 26, 36);
                p.setColor(col);
                for (int i = 0; i < 5; i++) {
                    double a = -Math.PI / 2 + i * Math.PI * 2 / 5;
                    c.drawCircle((float) Math.cos(a) * 17, -14 + (float) Math.sin(a) * 17, 13, p);
                }
                p.setColor(0xFFFFD54F); c.drawCircle(0, -14, 10, p);
                p.setColor(0xFFFF8F00); c.drawCircle(0, -14, 4, p);
                break;
            case SUN:
                p.setColor(light(col, 0.2f));
                for (int i = 0; i < 10; i++) {
                    double a = i * Math.PI / 5;
                    float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
                    tri(c, p, cs * 48, sn * 48, -sn * 8 + cs * 30, cs * 8 + sn * 30, sn * 8 + cs * 30, -cs * 8 + sn * 30);
                }
                p.setColor(col); c.drawCircle(0, 0, 30, p);
                eye(c, p, -10, -5, 4); eye(c, p, 10, -5, 4);
                p.setColor(0xFFFF8A65); c.drawCircle(-18, 6, 5, p); c.drawCircle(18, 6, 5, p);
                p.setColor(0xFF6D4C41); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3);
                R.set(-10, -2, 10, 14); c.drawArc(R, 20, 140, false, p);
                p.setStyle(Paint.Style.FILL);
                break;
            case CLOUD:
                p.setColor(shade(col, 0.9f)); rr(c, p, -44, 4, 46, 26, 12);
                p.setColor(col);
                c.drawCircle(-26, 6, 18, p); c.drawCircle(-6, -10, 26, p); c.drawCircle(22, 0, 20, p); c.drawCircle(38, 12, 12, p);
                rr(c, p, -42, 2, 46, 22, 10);
                break;
            case HOUSE:
                p.setColor(0xFF6D4C41); c.drawRect(20, -44, 32, -16, p);
                p.setColor(col); c.drawRect(-38, -8, 38, 46, p);
                p.setColor(0xFFC62828); tri(c, p, -48, -4, 0, -46, 48, -4);
                p.setColor(0xFF8D6E63); rr(c, p, -28, 12, -8, 46, 3);
                p.setColor(0xFFFFD54F); c.drawCircle(-12, 30, 2.5f, p);
                p.setColor(0xFFB3E5FC); c.drawRect(6, 6, 28, 26, p);
                p.setColor(Color.WHITE); c.drawRect(16, 6, 18, 26, p); c.drawRect(6, 15, 28, 17, p);
                break;
            case CAT:
                p.setColor(col);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(9); p.setStrokeCap(Paint.Cap.ROUND);
                P.reset(); P.moveTo(-26, 18); P.quadTo(-52, 10, -42, -18); c.drawPath(P, p);
                p.setStyle(Paint.Style.FILL);
                oval(c, p, -34, -2, 22, 38);
                rr(c, p, -26, 26, -16, 46, 5); rr(c, p, 6, 26, 16, 46, 5);
                tri(c, p, 8, -22, 12, -44, 24, -26); tri(c, p, 30, -26, 42, -44, 44, -20);
                c.drawCircle(26, -10, 20, p);
                p.setColor(lite); oval(c, p, -16, 8, 10, 32);
                eye(c, p, 20, -12, 3.5f); eye(c, p, 34, -12, 3.5f);
                p.setColor(0xFFF06292); tri(c, p, 25, -4, 31, -4, 28, 0);
                break;
            case DOG:
                p.setColor(col);
                line(c, p, -30, 8, -44, -14, 8);
                p.setColor(col);
                oval(c, p, -36, -2, 20, 34);
                rr(c, p, -28, 22, -18, 46, 5); rr(c, p, 4, 22, 14, 46, 5);
                c.drawCircle(22, -8, 19, p);
                p.setColor(lite); oval(c, p, 26, -6, 48, 10);
                p.setColor(dark); oval(c, p, 4, -22, 18, 6);
                eye(c, p, 26, -14, 3.5f);
                p.setColor(0xFF263238); c.drawCircle(46, -2, 4.5f, p);
                p.setColor(0xFFE53935); rr(c, p, 6, 6, 26, 12, 3);
                break;
            case BIRD:
                p.setColor(dark); tri(c, p, -18, 0, -44, -12, -40, 12);
                p.setColor(col); c.drawCircle(0, 4, 22, p); c.drawCircle(18, -12, 14, p);
                p.setColor(dark); oval(c, p, -16, -2, 10, 16);
                p.setColor(0xFFFFA000); tri(c, p, 30, -16, 44, -10, 30, -6);
                eye(c, p, 22, -15, 3);
                p.setColor(0xFFFFA000); line(c, p, -4, 24, -6, 36, 3); line(c, p, 6, 24, 8, 36, 3);
                break;
            case FISH:
                p.setColor(dark); tri(c, p, -24, 0, -48, -20, -48, 20);
                tri(c, p, -6, -16, 10, -30, 14, -14);
                p.setColor(col); oval(c, p, -32, -20, 28, 20);
                p.setColor(lite); oval(c, p, -14, -14, 0, 14);
                eye(c, p, 14, -4, 4.5f);
                p.setColor(dark); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f);
                R.set(14, 2, 26, 12); c.drawArc(R, 90, 90, false, p);
                p.setStyle(Paint.Style.FILL);
                break;
            case STAR:
                starPath(P, 0, 4, 46, 0.48f);
                p.setColor(dark); c.save(); c.translate(2, 3); c.drawPath(P, p); c.restore();
                p.setColor(col); c.drawPath(P, p);
                p.setColor(lite); c.drawCircle(-8, -6, 5, p);
                break;
            case BALLOON:
                p.setColor(0xFF616161); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2);
                P.reset(); P.moveTo(0, 12); P.cubicTo(-10, 24, 16, 34, 8, 50); c.drawPath(P, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(col); oval(c, p, -24, -48, 24, 10); tri(c, p, -5, 14, 5, 14, 0, 6);
                p.setColor(lite); oval(c, p, -14, -38, -6, -22);
                break;
            case BALL:
                p.setColor(col); c.drawCircle(0, 0, 32, p);
                c.save(); P.reset(); P.addCircle(0, 0, 32, Path.Direction.CW); c.clipPath(P);
                p.setColor(Color.WHITE); c.drawRect(-40, -8, 40, 8, p);
                p.setColor(0xFFFDD835); c.drawRect(-8, -40, 8, -8, p); c.drawRect(-8, 8, 8, 40, p);
                c.restore();
                p.setColor(0x55FFFFFF); c.drawCircle(-12, -14, 7, p);
                break;
            case APPLE:
                p.setColor(0xFF6D4C41); line(c, p, 0, -24, 4, -40, 5);
                p.setColor(0xFF43A047); oval(c, p, 6, -44, 30, -32);
                p.setColor(col); c.drawCircle(-12, 4, 26, p); c.drawCircle(12, 4, 26, p); oval(c, p, -26, -4, 26, 34);
                p.setColor(lite); oval(c, p, -24, -10, -12, 6);
                break;
            case CUP:
                p.setColor(dark); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(8);
                R.set(10, -10, 38, 18); c.drawArc(R, -90, 180, false, p);
                p.setColor(0x88B0BEC5); p.setStrokeWidth(3);
                P.reset(); P.moveTo(-10, -26); P.quadTo(-2, -36, -10, -46); P.moveTo(4, -26); P.quadTo(12, -36, 4, -46); c.drawPath(P, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(col); rr(c, p, -28, -20, 20, 30, 10);
                p.setColor(Color.WHITE); c.drawCircle(-4, 6, 8, p);
                p.setColor(col); c.drawCircle(-4, 6, 4, p);
                break;
            case BOAT:
                p.setColor(0xFF6D4C41); c.drawRect(-3, -46, 3, 12, p);
                p.setColor(Color.WHITE); tri(c, p, 5, -44, 5, 6, 40, 6);
                p.setColor(0xFFE0E0E0); tri(c, p, -5, -30, -5, 6, -26, 6);
                p.setColor(0xFFE53935); tri(c, p, 3, -46, 3, -36, -12, -41);
                p.setColor(col); P.reset(); P.moveTo(-46, 10); P.lineTo(48, 10); P.lineTo(32, 34); P.lineTo(-32, 34); P.close(); c.drawPath(P, p);
                p.setColor(Color.WHITE); c.drawCircle(-16, 21, 4, p); c.drawCircle(0, 21, 4, p); c.drawCircle(16, 21, 4, p);
                break;
            case CAR:
                p.setColor(col); P.reset(); P.moveTo(-30, -2); P.lineTo(-22, -28); P.lineTo(12, -28); P.lineTo(28, -2); P.close(); c.drawPath(P, p);
                rr(c, p, -48, -6, 48, 22, 10);
                p.setColor(0xFFB3E5FC); P.reset(); P.moveTo(-22, -4); P.lineTo(-17, -22); P.lineTo(-4, -22); P.lineTo(-4, -4); P.close(); c.drawPath(P, p);
                P.reset(); P.moveTo(2, -4); P.lineTo(2, -22); P.lineTo(10, -22); P.lineTo(21, -4); P.close(); c.drawPath(P, p);
                p.setColor(0xFFFFEE58); rr(c, p, 40, 0, 48, 8, 3);
                p.setColor(0xFF263238); c.drawCircle(-26, 22, 12, p); c.drawCircle(26, 22, 12, p);
                p.setColor(0xFFB0BEC5); c.drawCircle(-26, 22, 5, p); c.drawCircle(26, 22, 5, p);
                break;
            case ROCKET:
                c.save(); c.rotate(25);
                p.setColor(0xFFFF9800); tri(c, p, -9, 30, 9, 30, 0, 50);
                p.setColor(0xFFFFEB3B); tri(c, p, -5, 30, 5, 30, 0, 42);
                p.setColor(dark); tri(c, p, -14, 4, -28, 32, -14, 26); tri(c, p, 14, 4, 28, 32, 14, 26);
                p.setColor(col); rr(c, p, -14, -30, 14, 30, 12);
                p.setColor(0xFFE53935); P.reset(); P.moveTo(-14, -24); P.quadTo(0, -56, 14, -24); P.close(); c.drawPath(P, p);
                p.setColor(0xFF90CAF9); c.drawCircle(0, -6, 7, p);
                p.setColor(Color.WHITE); c.drawCircle(-2, -8, 2.2f, p);
                c.restore();
                break;
            case PLANET:
                c.save(); c.rotate(-18);
                p.setColor(light(col, 0.6f)); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6);
                R.set(-50, -12, 50, 12); c.drawArc(R, 180, 180, false, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(col); c.drawCircle(0, 0, 28, p);
                p.setColor(dark); oval(c, p, -18, -10, 4, -2); oval(c, p, 4, 8, 20, 14);
                p.setColor(light(col, 0.6f)); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6);
                c.drawArc(R, 0, 180, false, p);
                p.setStyle(Paint.Style.FILL);
                c.restore();
                p.setColor(Color.WHITE); c.drawCircle(-10, -14, 4, p);
                break;
            case MOON:
                P.reset(); P.addCircle(0, 0, 36, Path.Direction.CW);
                Q.reset(); Q.addCircle(18, -10, 30, Path.Direction.CW);
                P.op(Q, Path.Op.DIFFERENCE);
                p.setColor(col); c.drawPath(P, p);
                p.setColor(dark); c.drawCircle(-20, 8, 4, p); c.drawCircle(-8, 22, 3, p);
                eye(c, p, -18, -4, 3);
                break;
            case MUSHROOM:
                p.setColor(0xFFFFF3E0); rr(c, p, -12, -4, 12, 40, 8);
                p.setColor(col); R.set(-42, -38, 42, 14); c.drawArc(R, 180, 180, true, p);
                rr(c, p, -42, -14, 42, -6, 4);
                p.setColor(Color.WHITE); c.drawCircle(-20, -20, 6, p); c.drawCircle(6, -28, 5, p); c.drawCircle(24, -16, 6, p);
                break;
            case BUTTERFLY:
                p.setColor(col); oval(c, p, -40, -34, -2, 2); oval(c, p, 2, -34, 40, 2);
                p.setColor(dark); oval(c, p, -32, 0, -2, 26); oval(c, p, 2, 0, 32, 26);
                p.setColor(lite); c.drawCircle(-20, -16, 7, p); c.drawCircle(20, -16, 7, p);
                p.setColor(0xFF4E342E); rr(c, p, -4, -24, 4, 26, 4);
                line(c, p, -2, -24, -12, -40, 2.5f); line(c, p, 2, -24, 12, -40, 2.5f);
                break;
            case COW:
                p.setColor(0xFFFAFAFA);
                rr(c, p, -40, -14, 22, 22, 14);
                rr(c, p, -34, 14, -24, 44, 4); rr(c, p, 6, 14, 16, 44, 4);
                p.setColor(col); oval(c, p, -30, -10, -12, 6); oval(c, p, -6, 2, 12, 18);
                line(c, p, -40, -6, -50, 10, 4);
                p.setColor(0xFFFAFAFA); oval(c, p, 14, -32, 44, -2);
                p.setColor(0xFFFFE082); tri(c, p, 18, -30, 14, -42, 24, -32); tri(c, p, 36, -32, 44, -42, 40, -28);
                p.setColor(0xFFF8BBD0); oval(c, p, 26, -14, 50, 2);
                eye(c, p, 26, -22, 3); eye(c, p, 38, -22, 3);
                p.setColor(0xFF263238); rr(c, p, -34, 40, -24, 46, 2); rr(c, p, 6, 40, 16, 46, 2);
                break;
            case CHICK:
                p.setColor(0xFFFF8F00); line(c, p, -6, 26, -8, 38, 3); line(c, p, 6, 26, 8, 38, 3);
                p.setColor(col); c.drawCircle(-2, 8, 24, p); c.drawCircle(14, -16, 16, p);
                p.setColor(dark); oval(c, p, -18, 0, 4, 16);
                p.setColor(0xFFFF8F00); tri(c, p, 28, -20, 40, -14, 28, -10);
                eye(c, p, 18, -19, 3);
                p.setColor(0xFFFFAB91); c.drawCircle(12, -8, 3.5f, p);
                break;
            case SNOWMAN:
                p.setColor(0xFF6D4C41); line(c, p, -18, 6, -42, -16, 3.5f); line(c, p, 18, 10, 40, 22, 3.5f);
                p.setColor(Color.WHITE); c.drawCircle(0, 22, 26, p); c.drawCircle(0, -14, 18, p);
                p.setColor(col); rr(c, p, -18, -2, 18, 6, 3); rr(c, p, 6, 0, 14, 20, 3);
                p.setColor(0xFF37474F); rr(c, p, -16, -36, 16, -30, 2); rr(c, p, -10, -52, 10, -32, 2);
                eye(c, p, -6, -18, 2.5f); eye(c, p, 6, -18, 2.5f);
                p.setColor(0xFFFF7043); tri(c, p, 0, -14, 0, -9, 16, -11);
                p.setColor(0xFF37474F); c.drawCircle(0, 16, 3, p); c.drawCircle(0, 28, 3, p);
                break;
            case HEART:
                heartPath(P, 0, 4, 40);
                p.setColor(dark); c.save(); c.translate(2, 3); c.drawPath(P, p); c.restore();
                p.setColor(col); c.drawPath(P, p);
                p.setColor(lite); c.drawCircle(-16, -10, 6, p);
                break;
            case CAKE:
                p.setColor(0xFFFFF59D); rr(c, p, 14, -30, 20, -4, 2);
                p.setColor(0xFFFF9800); oval(c, p, 12, -42, 22, -30);
                p.setColor(col); rr(c, p, -38, -6, 38, 36, 6);
                p.setColor(Color.WHITE); rr(c, p, -40, -10, 40, 2, 6);
                c.drawCircle(-26, 4, 6, p); c.drawCircle(-6, 6, 6, p); c.drawCircle(14, 4, 6, p); c.drawCircle(30, 6, 5, p);
                p.setColor(0xFFE53935); c.drawCircle(-20, 20, 4, p); c.drawCircle(4, 22, 4, p); c.drawCircle(26, 20, 4, p);
                break;
            case CRAB:
                p.setColor(dark);
                for (int sd = -1; sd <= 1; sd += 2) {
                    line(c, p, sd * 20, 10, sd * 40, 24, 4); line(c, p, sd * 22, 4, sd * 44, 12, 4);
                    line(c, p, sd * 18, -4, sd * 32, -22, 5);
                }
                p.setColor(col); c.drawCircle(-34, -26, 11, p); c.drawCircle(34, -26, 11, p);
                oval(c, p, -30, -14, 30, 22);
                p.setColor(Color.WHITE); c.drawCircle(-10, -16, 7, p); c.drawCircle(10, -16, 7, p);
                eye(c, p, -10, -16, 3.5f); eye(c, p, 10, -16, 3.5f);
                break;
            case SNAIL:
                p.setColor(0xFFFFCC80); rr(c, p, -40, 14, 44, 30, 8);
                line(c, p, 32, 16, 38, -8, 3); line(c, p, 40, 18, 48, -4, 3);
                p.setColor(0xFF263238); c.drawCircle(38, -8, 3.5f, p); c.drawCircle(48, -4, 3.5f, p);
                p.setColor(col); c.drawCircle(-4, -2, 28, p);
                p.setColor(dark); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4);
                P.reset(); P.moveTo(-4, -2);
                for (int i = 1; i <= 24; i++) {
                    double a = i * 0.45, rr = i * 1.05;
                    P.lineTo(-4 + (float) (Math.cos(a) * rr), -2 + (float) (Math.sin(a) * rr));
                }
                c.drawPath(P, p);
                p.setStyle(Paint.Style.FILL);
                break;
            case UMBRELLA:
                c.save(); c.rotate(14);
                p.setColor(0xFF6D4C41); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5); p.setStrokeCap(Paint.Cap.ROUND);
                P.reset(); P.moveTo(0, -30); P.lineTo(0, 34); P.quadTo(0, 44, 10, 44); P.quadTo(18, 44, 18, 36); c.drawPath(P, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(col); R.set(-48, -46, 48, 10); c.drawArc(R, 180, 180, true, p);
                p.setColor(lite);
                P.reset(); P.moveTo(0, -18); P.quadTo(-12, -36, 0, -46); P.quadTo(12, -36, 0, -18); P.close(); c.drawPath(P, p);
                p.setColor(dark); for (int i = -2; i <= 1; i++) { R.set(i * 24, -26, i * 24 + 24, -10); c.drawArc(R, 0, 180, true, p); }
                c.restore();
                break;
            case TENT:
                p.setColor(0xFF6D4C41); line(c, p, 30, -6, 30, -50, 3);
                p.setColor(0xFFE53935); tri(c, p, 31, -50, 31, -38, 48, -44);
                p.setColor(col); tri(c, p, -48, 40, 0, -40, 48, 40);
                p.setColor(dark); tri(c, p, -14, 40, 0, 4, 14, 40);
                p.setColor(lite); tri(c, p, -4, -30, 0, -40, 6, -28);
                break;
            case DUCK:
                p.setColor(col); oval(c, p, -40, -6, 26, 30); c.drawCircle(18, -18, 16, p);
                tri(c, p, -40, 6, -50, -10, -30, 0);
                p.setColor(shade(col, 0.85f)); oval(c, p, -26, 0, 6, 18);
                p.setColor(0xFFFF8F00); oval(c, p, 28, -18, 48, -8);
                eye(c, p, 22, -22, 3);
                break;
            case KITE:
                p.setColor(0xFF616161); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2);
                P.reset(); P.moveTo(0, 30); P.cubicTo(-8, 40, -24, 30, -30, 46); c.drawPath(P, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFE53935); tri(c, p, -10, 36, -18, 30, -16, 42); tri(c, p, -26, 38, -32, 32, -34, 44);
                p.setColor(col); P.reset(); P.moveTo(0, -42); P.lineTo(28, -6); P.lineTo(0, 30); P.lineTo(-28, -6); P.close(); c.drawPath(P, p);
                p.setColor(lite); tri(c, p, 0, -42, 28, -6, 0, -6); tri(c, p, 0, -6, -28, -6, 0, 30);
                break;
            case CLOCK:
                p.setColor(col); c.drawCircle(0, 0, 38, p);
                p.setColor(0xFFFFFDE7); c.drawCircle(0, 0, 30, p);
                p.setColor(0xFF455A64);
                for (int i = 0; i < 12; i++) {
                    double a = i * Math.PI / 6;
                    c.drawCircle((float) Math.cos(a) * 24, (float) Math.sin(a) * 24, i % 3 == 0 ? 3 : 1.6f, p);
                }
                line(c, p, 0, 0, 0, -20, 4); line(c, p, 0, 0, 16, 4, 4);
                c.drawCircle(0, 0, 4, p);
                break;
            case TEAPOT:
                p.setColor(col);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7);
                R.set(-46, -16, -18, 14); c.drawArc(R, 90, 180, false, p);
                p.setStyle(Paint.Style.FILL);
                P.reset(); P.moveTo(22, 4); P.lineTo(46, -20); P.lineTo(50, -16); P.lineTo(30, 18); P.close(); c.drawPath(P, p);
                oval(c, p, -32, -24, 34, 32);
                p.setColor(dark); rr(c, p, -16, -32, 18, -22, 4); c.drawCircle(1, -36, 5, p);
                p.setColor(Color.WHITE); c.drawCircle(-6, 4, 7, p); c.drawCircle(12, 10, 5, p);
                break;
            case CARROT:
                c.save(); c.rotate(-30);
                p.setColor(0xFF43A047); tri(c, p, -4, -26, -14, -48, 2, -30); tri(c, p, 0, -28, 4, -50, 8, -28); tri(c, p, 4, -26, 18, -44, 6, -24);
                p.setColor(col); P.reset(); P.moveTo(-14, -26); P.quadTo(0, -34, 14, -26); P.lineTo(2, 46); P.lineTo(-2, 46); P.close(); c.drawPath(P, p);
                p.setColor(dark); line(c, p, -8, -8, 0, -6, 2.5f); line(c, p, 2, 10, 8, 8, 2.5f); line(c, p, -4, 26, 2, 24, 2.5f);
                c.restore();
                break;
            case FROG:
                p.setColor(dark); oval(c, p, -46, 18, -14, 34); oval(c, p, 14, 18, 46, 34);
                p.setColor(col); oval(c, p, -38, -14, 38, 32);
                c.drawCircle(-18, -18, 14, p); c.drawCircle(18, -18, 14, p);
                p.setColor(Color.WHITE); c.drawCircle(-18, -20, 9, p); c.drawCircle(18, -20, 9, p);
                eye(c, p, -17, -20, 5); eye(c, p, 19, -20, 5);
                p.setColor(dark); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.5f);
                R.set(-18, -6, 18, 12); c.drawArc(R, 20, 140, false, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFF8A80); c.drawCircle(-24, 4, 5, p); c.drawCircle(24, 4, 5, p);
                break;
            case PINE:
                p.setColor(0xFF6D4C41); c.drawRect(-8, 30, 8, 50, p);
                p.setColor(col); tri(c, p, -44, 34, 0, -6, 44, 34); tri(c, p, -36, 10, 0, -30, 36, 10); tri(c, p, -26, -14, 0, -50, 26, -14);
                p.setColor(dark); tri(c, p, 0, -6, 44, 34, 0, 34);
                break;
            case GIFT:
                p.setColor(col); rr(c, p, -36, -14, 36, 40, 4);
                p.setColor(dark); c.drawRect(-36, -14, 36, -4, p);
                p.setColor(0xFFFFF176); c.drawRect(-6, -14, 6, 40, p);
                oval(c, p, -26, -32, -2, -14); oval(c, p, 2, -32, 26, -14);
                c.drawCircle(0, -16, 6, p);
                break;
            case LAMP:
                p.setColor(0xFF607D8B); rr(c, p, -30, 38, 6, 46, 4);
                line(c, p, -12, 40, -20, 2, 5); line(c, p, -20, 2, 10, -24, 5);
                p.setColor(0x55FFF59D); tri(c, p, 12, -18, 40, 30, 50, 6);
                p.setColor(col); P.reset(); P.moveTo(2, -36); P.lineTo(26, -36); P.lineTo(44, -8); P.lineTo(18, -8); P.close();
                c.save(); c.rotate(28, 18, -22); c.drawPath(P, p); c.restore();
                break;
            case TEDDY:
                p.setColor(col); c.drawCircle(-22, -34, 10, p); c.drawCircle(22, -34, 10, p);
                oval(c, p, -26, -4, 26, 46);
                c.drawCircle(0, -20, 22, p);
                oval(c, p, -40, 0, -20, 22); oval(c, p, 20, 0, 40, 22);
                p.setColor(lite); oval(c, p, -10, -18, 10, -4); oval(c, p, -14, 12, 14, 36);
                eye(c, p, -8, -24, 3); eye(c, p, 8, -24, 3);
                p.setColor(0xFF4E342E); c.drawCircle(0, -14, 3.5f, p);
                heartPath(Q, 14, 20, 7); p.setColor(0xFFE53935); c.drawPath(Q, p);
                break;
        }
    }
}
