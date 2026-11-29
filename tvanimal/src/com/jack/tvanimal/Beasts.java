package com.jack.tvanimal;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;

/**
 * 26 种小动物：前 8 种用共享角色库 Critter，后 18 种用 Art 画的描边造型（都是代码画的，朝右）。
 */
final class Beasts {
    static final int CAT = 0, DOG = 1, RABBIT = 2, BEAR = 3, FOX = 4, MOUSE = 5, CHICK = 6, FROG = 7, FISH = 8, BIRD = 9,
            DUCK = 10, PIG = 11, COW = 12, SHEEP = 13, HORSE = 14, ELEPHANT = 15, GIRAFFE = 16, MONKEY = 17, LION = 18,
            TURTLE = 19, SNAKE = 20, BUTTERFLY = 21, BEE = 22, WHALE = 23, PENGUIN = 24, OWL = 25;
    static final int N = 26;
    static final String[] CN = {"小猫", "小狗", "兔子", "小熊", "狐狸", "老鼠", "小鸡", "青蛙", "小鱼", "小鸟", "鸭子", "小猪", "奶牛",
            "绵羊", "马", "大象", "长颈鹿", "猴子", "狮子", "乌龟", "蛇", "蝴蝶", "蜜蜂", "鲸鱼", "企鹅", "猫头鹰"};
    static final String[] EN = {"cat", "dog", "rabbit", "bear", "fox", "mouse", "chick", "frog", "fish", "bird", "duck", "pig", "cow",
            "sheep", "horse", "elephant", "giraffe", "monkey", "lion", "turtle", "snake", "butterfly", "bee", "whale", "penguin", "owl"};

    private static final Critter[] CR = new Critter[8];
    private static final Path clip = new Path();

    static {
        CR[CAT] = Critter.cat();
        CR[DOG] = Critter.dog();
        CR[RABBIT] = Critter.bunny();
        CR[BEAR] = Critter.bear();
        CR[FOX] = Critter.fox();
        CR[MOUSE] = Critter.mouse();
        CR[CHICK] = Critter.chick();
        CR[FROG] = Critter.frog();
        for (Critter k : CR) { k.lookFront = true; k.shadow = false; }
    }

    private Beasts() { }

    static Critter crit(int id) { return id >= 0 && id < CR.length ? CR[id] : null; }

    /** 让小动物们动起来（只更新 Critter 那 8 个）。 */
    static void tick(float dt) { for (Critter k : CR) k.update(dt); }

    static int pose(int id, int pose) {
        Critter k = crit(id);
        if (k != null) k.pose = pose;
        return pose;
    }

    /** 画一只动物：cx,cy 是小图中心（屏幕像素），size 是小图边长。t 是时间（扑翅膀、摆尾巴用）。 */
    static void draw(Canvas c, int id, float cx, float cy, float size, float t) {
        Critter k = crit(id);
        if (k != null) { k.draw(c, cx, cy + size * 0.5f, size); return; }
        Art.begin(c, cx, cy, size);
        switch (id) {
            case FISH: fish(c, t); break;
            case BIRD: bird(c, t); break;
            case DUCK: duck(c, t); break;
            case PIG: pig(c); break;
            case COW: cow(c, t); break;
            case SHEEP: sheep(c); break;
            case HORSE: horse(c, t); break;
            case ELEPHANT: elephant(c, t); break;
            case GIRAFFE: giraffe(c); break;
            case MONKEY: monkey(c, t); break;
            case LION: lion(c, t); break;
            case TURTLE: turtle(c, t); break;
            case SNAKE: snake(c, t); break;
            case BUTTERFLY: butterfly(c, t); break;
            case BEE: bee(c, t); break;
            case WHALE: whale(c, t); break;
            case PENGUIN: penguin(c, t); break;
            default: owl(c, t); break;
        }
        Art.end(c);
    }

    private static float sn(float t, float sp, float amp) { return (float) Math.sin(t * sp) * amp; }

    private static void fish(Canvas c, float t) {
        float w = sn(t, 6, 6);
        Art.tri(c, -55, 0, -98, -38 + w, -98, 38 + w, 0xFFFF8A65);
        Art.tri(c, -20, -34, 18, -36, -2, -66, 0xFFFF8A65);
        Art.oval(c, -72, -42, 66, 44, 0xFFFFA726);
        Art.fo(c, -40, 8, 52, 36, 0xFFFFE0B2);
        Art.arc(c, -10, -28, 30, 28, 110, 140, 4, 0xFFFB8C00);
        Art.eye(c, 36, -10, 11);
        Art.arc(c, 40, 6, 62, 24, 20, 90, 4, Art.INK);
    }

    private static void bird(Canvas c, float t) {
        Art.quad(c, -50, -5, -100, -35, -96, 8, -48, 18, 0xFF1E88E5);
        Art.ln(c, -8, 48, -10, 80, 7, 0xFFFFA000);
        Art.ln(c, 18, 48, 20, 80, 7, 0xFFFFA000);
        Art.oval(c, -62, -50, 46, 56, 0xFF42A5F5);
        Art.fo(c, -22, -6, 36, 48, 0xFFE3F2FD);
        Art.circ(c, 34, -42, 34, 0xFF42A5F5);
        Art.tri(c, 60, -52, 96, -38, 60, -28, 0xFFFFA726);
        Art.eye(c, 42, -48, 8);
        Art.cheek(c, 28, -28, 9);
        float f = sn(t, 9, 8);
        Art.oval(c, -56, -22 + f, -4, 32 + f, 0xFF1E88E5);
    }

    private static void duck(Canvas c, float t) {
        Art.tri(c, -60, 4, -96, -22 + sn(t, 5, 3), -58, 34, 0xFFFFCA28);
        Art.ln(c, -14, 50, -14, 80, 7, 0xFFFF9800);
        Art.ln(c, 18, 50, 18, 80, 7, 0xFFFF9800);
        Art.oval(c, -68, -22, 58, 62, 0xFFFFD54F);
        Art.circ(c, 36, -48, 31, 0xFFFFD54F);
        Art.oval(c, 52, -50, 96, -28, 0xFFFF9800);
        Art.eye(c, 40, -56, 8);
        Art.cheek(c, 28, -36, 9);
        Art.oval(c, -48, 4, 6, 48, 0xFFFFC107);
    }

    private static void pig(Canvas c) {
        Art.ln(c, -34, 42, -34, 76, 14, 0xFFF48FB1);
        Art.ln(c, -6, 42, -6, 76, 14, 0xFFF48FB1);
        Art.ln(c, 40, 42, 40, 76, 14, 0xFFF48FB1);
        Art.P.reset(); Art.P.moveTo(-84, -4); Art.P.quadTo(-102, -24, -86, -30); Art.P.quadTo(-80, -42, -92, -40);
        Art.strokeP(c, 5, 0xFFF48FB1);
        Art.oval(c, -86, -40, 42, 56, 0xFFF8BBD0);
        Art.tri(c, 34, -52, 46, -86, 62, -50, 0xFFF48FB1);
        Art.circ(c, 52, -6, 42, 0xFFF8BBD0);
        Art.oval(c, 68, -6, 100, 26, 0xFFF48FB1);
        Art.fo(c, 76, 4, 82, 16, Art.INK);
        Art.fo(c, 88, 4, 94, 16, Art.INK);
        Art.eye(c, 52, -20, 8);
        Art.cheek(c, 40, 4, 8);
    }

    private static void cow(Canvas c, float t) {
        Art.ln(c, -52, 40, -52, 78, 15, Color.WHITE);
        Art.ln(c, -20, 40, -20, 78, 15, Color.WHITE);
        Art.ln(c, 22, 40, 22, 78, 15, Color.WHITE);
        Art.ln(c, 48, 40, 48, 78, 15, Color.WHITE);
        Art.thin(c, -52, 80, -52, 78, 15, Art.INK);
        Art.P.reset(); Art.P.moveTo(-84, -20); Art.P.quadTo(-100, 10 + sn(t, 3, 6), -92, 40);
        Art.strokeP(c, 5, 0xFF5D4037);
        Art.oval(c, -86, -42, 62, 52, Color.WHITE);
        Art.fo(c, -66, -30, -30, 2, 0xFF424242);
        Art.fo(c, -8, 0, 36, 34, 0xFF424242);
        Art.oval(c, -34, 26, -6, 54, 0xFFF8BBD0);
        Art.tri(c, 36, -70, 44, -94, 54, -66, 0xFFFFF3E0);
        Art.oval(c, 20, -74, 36, -50, 0xFF424242);
        Art.oval(c, 30, -64, 96, 8, Color.WHITE);
        Art.oval(c, 58, -24, 98, 12, 0xFFF8BBD0);
        Art.fo(c, 70, -10, 76, 0, Art.INK);
        Art.fo(c, 84, -10, 90, 0, Art.INK);
        Art.eye(c, 52, -40, 8);
    }

    private static void sheep(Canvas c) {
        Art.ln(c, -40, 40, -40, 80, 9, 0xFF455A64);
        Art.ln(c, -6, 40, -6, 80, 9, 0xFF455A64);
        Art.ln(c, 28, 40, 28, 80, 9, 0xFF455A64);
        Art.ln(c, 54, 40, 54, 80, 9, 0xFF455A64);
        Art.circ(c, -58, -2, 30, 0xFFFFFFFF);
        Art.circ(c, -48, -34, 30, 0xFFFFFFFF);
        Art.circ(c, -18, -42, 32, 0xFFFFFFFF);
        Art.circ(c, 14, -34, 28, 0xFFFFFFFF);
        Art.circ(c, -58, 28, 28, 0xFFFFFFFF);
        Art.circ(c, -20, 30, 34, 0xFFFFFFFF);
        Art.circ(c, 14, 24, 32, 0xFFFFFFFF);
        Art.oval(c, 38, -28, 58, 0, 0xFF37474F);
        Art.oval(c, 40, -34, 92, 30, 0xFF607D8B);
        Art.circ(c, 40, -48, 17, 0xFFFFFFFF);
        Art.eye(c, 64, -10, 8);
        Art.fo(c, 74, 6, 88, 16, 0xFF455A64);
    }

    private static void horse(Canvas c, float t) {
        c.translate(-4, 10); c.scale(0.9f, 0.9f);
        Art.P.reset(); Art.P.moveTo(-76, -16); Art.P.cubicTo(-110, 0 + sn(t, 3, 5), -104, 40, -88, 60);
        Art.strokeP(c, 14, 0xFF4E342E);
        Art.ln(c, -56, 36, -56, 82, 14, 0xFFA1744B);
        Art.ln(c, -26, 36, -26, 82, 14, 0xFFA1744B);
        Art.ln(c, 28, 36, 28, 82, 14, 0xFFA1744B);
        Art.ln(c, 54, 36, 54, 82, 14, 0xFFA1744B);
        Art.thin(c, -56, 84, -56, 80, 14, 0xFF4E342E);
        Art.thin(c, 54, 84, 54, 80, 14, 0xFF4E342E);
        Art.oval(c, -80, -34, 70, 50, 0xFFB5835A);
        Art.quad(c, 30, -22, 52, -78, 84, -68, 66, -4, 0xFFB5835A);
        c.save(); c.rotate(22, 70, -76);
        Art.oval(c, 52, -102, 106, -62, 0xFFB5835A);
        c.restore();
        Art.tri(c, 56, -92, 56, -118, 72, -94, 0xFF4E342E);
        Art.circ(c, 40, -56, 11, 0xFF4E342E);
        Art.circ(c, 48, -38, 11, 0xFF4E342E);
        Art.eye(c, 78, -84, 7);
        Art.fo(c, 94, -76, 100, -68, Art.INK);
    }

    private static void elephant(Canvas c, float t) {
        c.translate(-6, -4); c.scale(0.92f, 0.92f);
        Art.ln(c, -54, 34, -54, 80, 24, 0xFF90A4AE);
        Art.ln(c, -14, 34, -14, 80, 24, 0xFF90A4AE);
        Art.ln(c, 30, 34, 30, 80, 24, 0xFF90A4AE);
        Art.ln(c, 56, 34, 56, 80, 24, 0xFF90A4AE);
        Art.ln(c, -84, -10, -96, 30 + sn(t, 3, 4), 5, 0xFF78909C);
        Art.oval(c, -88, -52, 36, 52, 0xFFB0BEC5);
        Art.circ(c, 40, -26, 42, 0xFFB0BEC5);
        Art.P.reset(); Art.P.moveTo(70, -8); Art.P.cubicTo(100, 10, 100, 40 + sn(t, 3, 4), 84, 66);
        Art.strokeP(c, 22, 0xFFB0BEC5);
        Art.oval(c, 6, -64, 52, -2, 0xFF90A4AE);
        Art.fo(c, 16, -52, 44, -14, 0xFFF8BBD0);
        Art.tri(c, 62, 0, 82, 12, 66, 26, 0xFFFFFDE7);
        Art.eye(c, 56, -34, 8);
    }

    private static void giraffe(Canvas c) {
        c.translate(10, 14); c.scale(0.86f, 0.86f);
        Art.ln(c, -54, 30, -54, 84, 12, 0xFFFFCA28);
        Art.ln(c, -26, 30, -26, 84, 12, 0xFFFFCA28);
        Art.ln(c, 20, 30, 20, 84, 12, 0xFFFFCA28);
        Art.ln(c, 44, 30, 44, 84, 12, 0xFFFFCA28);
        Art.ln(c, -76, 0, -90, 34, 5, 0xFF8D6E63);
        Art.oval(c, -80, -14, 56, 44, 0xFFFFCA28);
        Art.quad(c, 26, 4, 36, -90, 62, -90, 56, 10, 0xFFFFCA28);
        Art.oval(c, 28, -108, 88, -76, 0xFFFFCA28);
        Art.ln(c, 40, -106, 38, -122, 5, 0xFF8D6E63);
        Art.ln(c, 58, -108, 60, -124, 5, 0xFF8D6E63);
        Art.oval(c, 66, -96, 92, -76, 0xFFFFE0B2);
        Art.eye(c, 56, -96, 6);
        Art.fc(c, -40, 4, 11, 0xFF8D6E63);
        Art.fc(c, -6, 14, 12, 0xFF8D6E63);
        Art.fc(c, 20, -4, 9, 0xFF8D6E63);
        Art.fc(c, 46, -52, 7, 0xFF8D6E63);
        Art.fc(c, 42, -20, 8, 0xFF8D6E63);
        Art.fc(c, -62, 24, 8, 0xFF8D6E63);
    }

    private static void monkey(Canvas c, float t) {
        Art.P.reset(); Art.P.moveTo(26, 50); Art.P.cubicTo(80, 56, 90, 10 + sn(t, 4, 4), 70, -20);
        Art.strokeP(c, 10, 0xFF8D6E63);
        Art.ln(c, -22, 12, -50, 44 + sn(t, 4, 3), 11, 0xFF8D6E63);
        Art.ln(c, 22, 12, 46, 40, 11, 0xFF8D6E63);
        Art.oval(c, -32, -6, 34, 64, 0xFF8D6E63);
        Art.fo(c, -16, 8, 20, 54, 0xFFFFE0B2);
        Art.oval(c, -34, 52, -4, 76, 0xFF795548);
        Art.oval(c, 6, 52, 36, 76, 0xFF795548);
        Art.circ(c, -38, -46, 15, 0xFF8D6E63);
        Art.circ(c, 38, -46, 15, 0xFF8D6E63);
        Art.fc(c, -38, -46, 8, 0xFFFFCCBC);
        Art.fc(c, 38, -46, 8, 0xFFFFCCBC);
        Art.circ(c, 0, -44, 36, 0xFF8D6E63);
        Art.oval(c, -26, -42, 26, 4, 0xFFFFE0B2);
        Art.eye(c, -12, -42, 7);
        Art.eye(c, 12, -42, 7);
        Art.fo(c, -6, -22, -2, -16, Art.INK);
        Art.fo(c, 2, -22, 6, -16, Art.INK);
        Art.smile(c, 0, -14, 20);
    }

    private static void lion(Canvas c, float t) {
        Art.ln(c, -62, 30, -62, 80, 16, 0xFFFFB74D);
        Art.ln(c, -30, 30, -30, 80, 16, 0xFFFFB74D);
        Art.P.reset(); Art.P.moveTo(-80, 0); Art.P.cubicTo(-110, 10, -104, 40 + sn(t, 3, 5), -92, 50);
        Art.strokeP(c, 6, 0xFFFFB74D);
        Art.circ(c, -92, 50, 9, 0xFF8D4F1B);
        Art.oval(c, -84, -26, -4, 52, 0xFFFFB74D);
        Art.circ(c, 22, -14, 66, 0xFFB5651D);
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI / 5;
            Art.fc(c, 22 + (float) Math.cos(a) * 58, -14 + (float) Math.sin(a) * 58, 12, 0xFF9C5518);
        }
        Art.circ(c, 22, -10, 44, 0xFFFFCC80);
        Art.circ(c, -6, -56, 12, 0xFFFFB74D);
        Art.circ(c, 50, -56, 12, 0xFFFFB74D);
        Art.eye(c, 6, -20, 8);
        Art.eye(c, 38, -20, 8);
        Art.tri(c, 16, -2, 28, -2, 22, 6, 0xFF6D4C41);
        Art.arc(c, 8, 4, 22, 20, 10, 150, 4, Art.INK);
        Art.arc(c, 22, 4, 36, 20, 20, 150, 4, Art.INK);
        Art.cheek(c, -4, 0, 8);
        Art.cheek(c, 48, 0, 8);
    }

    private static void turtle(Canvas c, float t) {
        Art.ln(c, -46, 30, -52, 58, 22, 0xFF9CCC65);
        Art.ln(c, 34, 30, 40, 58, 22, 0xFF9CCC65);
        Art.tri(c, -66, 10, -100, 24, -66, 30, 0xFF9CCC65);
        Art.circ(c, 70, 0, 22 + sn(t, 3, 1), 0xFF9CCC65);
        Art.eye(c, 76, -6, 6);
        Art.smile(c, 84, 8, 12);
        Art.oval(c, -76, -56, 56, 40, 0xFF558B2F);
        Art.fo(c, -22, -38, 24, -4, 0xFF8BC34A);
        Art.fo(c, -62, -16, -30, 14, 0xFF8BC34A);
        Art.fo(c, 30, -16, 52, 14, 0xFF8BC34A);
        Art.fo(c, -54, 12, -22, 32, 0xFF8BC34A);
        Art.fo(c, 12, 12, 44, 32, 0xFF8BC34A);
        Art.rr(c, -62, 32, 44, 44, 6, 0xFFFFE082);
    }

    private static void snake(Canvas c, float t) {
        int n = 22;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < n; i++) {
                float x = -84 + i * 7.6f, y = 40 + (float) Math.sin(i * 0.55f - t * 4) * 22 - i * 1.2f;
                float r = 12 + (i > 14 ? 0 : 0) - (i < 3 ? (3 - i) * 2f : 0);
                if (pass == 0) { Art.fc(c, x, y, r + 3, Art.INK); }
                else Art.fc(c, x, y, r, i % 3 == 0 ? 0xFFFFEE58 : 0xFF66BB6A);
            }
        }
        float hx = -84 + (n - 1) * 7.6f + 6, hy = 40 + (float) Math.sin((n - 1) * 0.55f - t * 4) * 22 - (n - 1) * 1.2f - 14;
        Art.oval(c, hx - 18, hy - 16, hx + 24, hy + 16, 0xFF66BB6A);
        Art.eye(c, hx + 8, hy - 6, 6);
        float tl = sn(t, 12, 3);
        Art.thin(c, hx + 24, hy + 4, hx + 38, hy + 4 + tl, 4, 0xFFE53935);
        Art.thin(c, hx + 38, hy + 4 + tl, hx + 46, hy - 2 + tl, 3, 0xFFE53935);
        Art.thin(c, hx + 38, hy + 4 + tl, hx + 46, hy + 10 + tl, 3, 0xFFE53935);
    }

    private static void butterfly(Canvas c, float t) {
        float k = 0.55f + 0.45f * Math.abs((float) Math.cos(t * 6));
        c.save();
        c.scale(k, 1, 0, 0);
        Art.oval(c, -92, -78, -4, 4, 0xFFAB47BC);
        Art.oval(c, 4, -78, 92, 4, 0xFFAB47BC);
        Art.oval(c, -76, -8, -4, 62, 0xFFFF7043);
        Art.oval(c, 4, -8, 76, 62, 0xFFFF7043);
        Art.fc(c, -52, -40, 14, 0xFFFFF59D);
        Art.fc(c, 52, -40, 14, 0xFFFFF59D);
        Art.fc(c, -40, 30, 10, 0xFFFFF59D);
        Art.fc(c, 40, 30, 10, 0xFFFFF59D);
        c.restore();
        Art.oval(c, -9, -52, 9, 62, 0xFF5D4037);
        Art.ln(c, -4, -50, -22, -86, 4, Art.INK);
        Art.ln(c, 4, -50, 22, -86, 4, Art.INK);
        Art.fc(c, -22, -88, 6, Art.INK);
        Art.fc(c, 22, -88, 6, Art.INK);
    }

    private static void bee(Canvas c, float t) {
        float f = sn(t, 30, 8);
        Art.oval(c, -34, -80 - f, 4, -26, 0xCCE3F2FD);
        Art.oval(c, 0, -84 + f, 40, -26, 0xCCE3F2FD);
        Art.tri(c, -48, 0, -86, -6, -48, 12, 0xFF5D4037);
        Art.oval(c, -50, -34, 50, 38, 0xFFFFCA28);
        c.save();
        clip.reset();
        clip.addOval(-50, -34, 50, 38, Path.Direction.CW);
        c.clipPath(clip);
        Art.fr(c, -30, -40, -14, 44, 0, 0xFF3E2723);
        Art.fr(c, 2, -40, 18, 44, 0, 0xFF3E2723);
        c.restore();
        Art.R.set(-50, -34, 50, 38);
        Art.F.setStyle(android.graphics.Paint.Style.STROKE);
        Art.F.setStrokeWidth(5);
        Art.F.setColor(Art.INK);
        c.drawOval(Art.R, Art.F);
        Art.F.setStyle(android.graphics.Paint.Style.FILL);
        Art.circ(c, 52, -8, 26, 0xFFFFD54F);
        Art.eye(c, 60, -14, 7);
        Art.smile(c, 62, 6, 16);
        Art.ln(c, 50, -32, 44, -56, 4, Art.INK);
        Art.ln(c, 60, -32, 70, -54, 4, Art.INK);
        Art.cheek(c, 50, 4, 7);
        Art.ln(c, -16, 38, -20, 54, 5, Art.INK);
        Art.ln(c, 14, 38, 18, 54, 5, Art.INK);
    }

    private static void whale(Canvas c, float t) {
        float w = sn(t, 3, 5);
        Art.P.reset(); Art.P.moveTo(-60, 4); Art.P.quadTo(-96, -6 + w, -100, -46 + w); Art.P.quadTo(-78, -40 + w, -66, -34);
        Art.P.quadTo(-44, -50 + w, -34, -64 + w); Art.P.quadTo(-38, -22, -40, 0); Art.P.close();
        Art.fillP(c, 0xFF1E88E5);
        Art.oval(c, -80, -30, 74, 52, 0xFF42A5F5);
        Art.fo(c, -56, 20, 64, 46, 0xFFBBDEFB);
        Art.eye(c, 44, -6, 8);
        Art.arc(c, 30, 8, 72, 40, 10, 90, 4, Art.INK);
        Art.fc(c, 18, -52 - w, 8, 0xFF81D4FA);
        Art.fc(c, 4, -68, 6, 0xFF81D4FA);
        Art.fc(c, 32, -74 + w, 7, 0xFF81D4FA);
        Art.ln(c, 18, -34, 18, -46, 5, 0xFF81D4FA);
    }

    private static void penguin(Canvas c, float t) {
        float w = sn(t, 5, 6);
        Art.oval(c, -34, 58, -2, 78, 0xFFFFA726);
        Art.oval(c, 2, 58, 34, 78, 0xFFFFA726);
        c.save(); c.rotate(-18 + w, -34, -10);
        Art.oval(c, -52, -20, -26, 44, 0xFF37474F);
        c.restore();
        c.save(); c.rotate(18 - w, 34, -10);
        Art.oval(c, 26, -20, 52, 44, 0xFF37474F);
        c.restore();
        Art.oval(c, -40, -66, 40, 66, 0xFF37474F);
        Art.oval(c, -26, -26, 26, 60, Color.WHITE);
        Art.eye(c, -14, -38, 9);
        Art.eye(c, 14, -38, 9);
        Art.tri(c, -9, -26, 9, -26, 0, -10, 0xFFFFA726);
        Art.cheek(c, -26, -22, 8);
        Art.cheek(c, 26, -22, 8);
    }

    private static void owl(Canvas c, float t) {
        Art.ln(c, -16, 56, -16, 76, 8, 0xFFFFA726);
        Art.ln(c, 16, 56, 16, 76, 8, 0xFFFFA726);
        Art.tri(c, -40, -48, -28, -86, -10, -56, 0xFF8D6E63);
        Art.tri(c, 40, -48, 28, -86, 10, -56, 0xFF8D6E63);
        Art.oval(c, -50, -62, 50, 66, 0xFF8D6E63);
        Art.fo(c, -28, 6, 28, 60, 0xFFD7CCC8);
        for (int i = 0; i < 3; i++) Art.arc(c, -18 + i * 8, 14 + i * 12, 6 + i * 8, 36 + i * 12, 20, 140, 3, 0xFF8D6E63);
        Art.oval(c, -64, -10, -42, 50, 0xFF6D4C41);
        Art.oval(c, 42, -10, 64, 50, 0xFF6D4C41);
        float bl = (float) Math.abs(Math.sin(t * 1.3f)) > 0.97f ? 0.2f : 1f;
        Art.circ(c, -22, -26, 22, 0xFFFFF3E0);
        Art.circ(c, 22, -26, 22, 0xFFFFF3E0);
        Art.fo(c, -30, -26 - 11 * bl, -14, -26 + 11 * bl, Art.INK);
        Art.fo(c, 14, -26 - 11 * bl, 30, -26 + 11 * bl, Art.INK);
        Art.fc(c, -18, -30, 4, Color.WHITE);
        Art.fc(c, 26, -30, 4, Color.WHITE);
        Art.tri(c, -8, -10, 8, -10, 0, 8, 0xFFFFA726);
    }
}
