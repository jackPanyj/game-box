package com.jack.tvdiff;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 15 个原创场景：背景 + 一张物件清单。坐标系 720 × 560。
 * 物件一行是 {种类, x, y, 大小(100 = 约 100 宽), 调色板颜色}。
 */
final class Scenes {
    static final int W = 720, H = 560;
    static final String[] NAMES = {"公园", "厨房", "海底", "太空", "农场", "海边", "雪地", "卧室", "森林", "街道", "生日会", "花园", "露营", "池塘", "彩虹"};
    static final String[] ICONS = {"🌳", "🍰", "🐠", "🚀", "🐮", "🐚", "⛄", "🌙", "🍄", "🚗", "🎂", "🌷", "⛺", "🐸", "🌈"};
    static final int COUNT = NAMES.length;

    private static final int TREE = Art.TREE, FLOWER = Art.FLOWER, SUN = Art.SUN, CLOUD = Art.CLOUD, HOUSE = Art.HOUSE, CAT = Art.CAT,
            DOG = Art.DOG, BIRD = Art.BIRD, FISH = Art.FISH, STAR = Art.STAR, BALLOON = Art.BALLOON, BALL = Art.BALL, APPLE = Art.APPLE,
            CUP = Art.CUP, BOAT = Art.BOAT, CAR = Art.CAR, ROCKET = Art.ROCKET, PLANET = Art.PLANET, MOON = Art.MOON, MUSHROOM = Art.MUSHROOM,
            BUTTERFLY = Art.BUTTERFLY, COW = Art.COW, CHICK = Art.CHICK, SNOWMAN = Art.SNOWMAN, HEART = Art.HEART, CAKE = Art.CAKE,
            CRAB = Art.CRAB, SNAIL = Art.SNAIL, UMBRELLA = Art.UMBRELLA, TENT = Art.TENT, DUCK = Art.DUCK, KITE = Art.KITE, CLOCK = Art.CLOCK,
            TEAPOT = Art.TEAPOT, CARROT = Art.CARROT, FROG = Art.FROG, PINE = Art.PINE, GIFT = Art.GIFT, LAMP = Art.LAMP, TEDDY = Art.TEDDY;

    static final int[][][] OBJS = {
            {   // 0 公园
                    {SUN, 630, 80, 90, 2}, {CLOUD, 160, 80, 110, 8}, {CLOUD, 420, 60, 90, 8}, {TREE, 90, 255, 140, 3}, {TREE, 610, 280, 120, 10},
                    {BALLOON, 300, 175, 85, 0}, {BIRD, 480, 175, 65, 4}, {DOG, 205, 420, 110, 7}, {CAT, 460, 445, 95, 1},
                    {BALL, 330, 495, 60, 4}, {FLOWER, 60, 470, 75, 6}, {FLOWER, 650, 470, 75, 5}},
            {   // 1 厨房
                    {CLOCK, 360, 90, 90, 4}, {HEART, 110, 110, 60, 6}, {FLOWER, 610, 175, 80, 1}, {CUP, 110, 315, 70, 0},
                    {TEAPOT, 250, 305, 95, 10}, {CAKE, 420, 305, 90, 6}, {APPLE, 555, 320, 60, 0}, {APPLE, 630, 320, 55, 3},
                    {CAT, 150, 475, 100, 9}, {BALL, 320, 500, 55, 1}, {CARROT, 470, 470, 75, 1}, {GIFT, 615, 475, 80, 5}},
            {   // 2 海底
                    {FISH, 140, 110, 90, 1}, {FISH, 520, 95, 80, 2}, {FISH, 350, 220, 105, 0}, {FISH, 610, 290, 75, 5},
                    {FISH, 120, 320, 75, 10}, {FISH, 450, 370, 65, 6}, {CRAB, 160, 495, 85, 0}, {SNAIL, 570, 495, 75, 6},
                    {STAR, 330, 500, 70, 1}},
            {   // 3 太空
                    {PLANET, 140, 130, 110, 1}, {MOON, 570, 100, 90, 2}, {ROCKET, 360, 270, 130, 8}, {STAR, 70, 330, 60, 2},
                    {STAR, 650, 300, 60, 2}, {STAR, 260, 80, 50, 6}, {STAR, 470, 460, 50, 11}, {PLANET, 600, 460, 95, 5},
                    {PLANET, 170, 450, 80, 10}},
            {   // 4 农场（左边的红谷仓是背景）
                    {SUN, 640, 70, 80, 2}, {CLOUD, 390, 70, 100, 8}, {BIRD, 520, 165, 55, 4}, {COW, 385, 350, 130, 12},
                    {TREE, 625, 255, 130, 3}, {CHICK, 175, 455, 70, 2}, {CHICK, 270, 490, 60, 2}, {DUCK, 565, 460, 85, 8},
                    {CARROT, 445, 495, 60, 1}, {FLOWER, 70, 485, 65, 6}},
            {   // 5 海边
                    {SUN, 90, 80, 90, 2}, {CLOUD, 480, 70, 100, 8}, {KITE, 220, 150, 80, 5}, {BIRD, 610, 150, 55, 9},
                    {BOAT, 360, 255, 110, 0}, {UMBRELLA, 565, 385, 120, 6}, {BALL, 200, 435, 70, 0}, {CRAB, 420, 485, 70, 0},
                    {STAR, 95, 500, 60, 1}, {SNAIL, 650, 505, 55, 2}},
            {   // 6 雪地
                    {CLOUD, 150, 80, 100, 8}, {SUN, 610, 80, 70, 2}, {BIRD, 420, 110, 55, 0}, {PINE, 70, 300, 130, 10},
                    {HOUSE, 380, 255, 120, 0}, {PINE, 625, 290, 140, 3}, {SNOWMAN, 215, 385, 140, 4}, {PINE, 520, 335, 90, 10},
                    {GIFT, 460, 480, 75, 5}, {BALL, 100, 490, 55, 4}, {DOG, 625, 470, 90, 7}},
            {   // 7 卧室（左上角的窗户是背景）
                    {CLOCK, 360, 110, 80, 1}, {MOON, 280, 190, 55, 2}, {STAR, 450, 170, 50, 2}, {KITE, 570, 110, 90, 4},
                    {LAMP, 610, 300, 100, 2}, {TEDDY, 150, 420, 110, 7}, {DUCK, 250, 500, 55, 2}, {BALL, 340, 480, 60, 0},
                    {GIFT, 500, 460, 80, 6}, {CAR, 645, 500, 70, 0}},
            {   // 8 森林
                    {PINE, 75, 250, 150, 10}, {TREE, 250, 220, 150, 3}, {BIRD, 360, 85, 55, 0}, {TREE, 460, 250, 120, 1},
                    {PINE, 625, 240, 150, 10}, {MUSHROOM, 140, 470, 80, 0}, {SNAIL, 300, 500, 65, 6}, {FROG, 420, 495, 70, 3},
                    {BUTTERFLY, 500, 395, 65, 5}, {MUSHROOM, 575, 480, 65, 1}},
            {   // 9 街道
                    {CLOUD, 300, 80, 100, 8}, {SUN, 640, 70, 70, 2}, {BIRD, 460, 115, 55, 12}, {HOUSE, 110, 240, 130, 2},
                    {TREE, 345, 250, 120, 3}, {HOUSE, 565, 240, 120, 10}, {CAR, 185, 420, 130, 0}, {CAR, 525, 440, 120, 4},
                    {DOG, 400, 515, 70, 7}, {BALL, 625, 520, 50, 1}, {FLOWER, 60, 505, 60, 6}},
            {   // 10 生日会
                    {BALLOON, 100, 140, 90, 0}, {BALLOON, 220, 110, 85, 2}, {STAR, 360, 100, 60, 2}, {BALLOON, 520, 110, 85, 4},
                    {BALLOON, 635, 150, 80, 5}, {GIFT, 150, 345, 100, 4}, {CUP, 255, 350, 60, 1}, {CAKE, 365, 325, 140, 6},
                    {GIFT, 585, 355, 90, 3}, {TEDDY, 150, 490, 90, 7}, {BALL, 450, 505, 55, 0}, {CAT, 605, 490, 85, 1}},
            {   // 11 花园（后面的白篱笆是背景）
                    {SUN, 640, 70, 70, 2}, {BIRD, 130, 115, 55, 0}, {BUTTERFLY, 290, 175, 80, 4}, {BUTTERFLY, 525, 140, 65, 1},
                    {TREE, 420, 250, 130, 3}, {FLOWER, 80, 360, 90, 0}, {FLOWER, 185, 385, 80, 5}, {FLOWER, 565, 370, 90, 2},
                    {FLOWER, 655, 395, 75, 6}, {FROG, 200, 500, 65, 3}, {SNAIL, 335, 485, 70, 2}, {MUSHROOM, 470, 475, 70, 0}},
            {   // 12 露营（夜晚）
                    {STAR, 120, 70, 45, 2}, {STAR, 300, 110, 40, 2}, {STAR, 450, 60, 45, 2}, {MOON, 605, 90, 100, 2},
                    {PINE, 70, 285, 110, 10}, {TENT, 255, 330, 160, 1}, {PINE, 610, 290, 140, 10}, {TEDDY, 445, 440, 80, 7},
                    {CUP, 115, 465, 55, 0}, {MUSHROOM, 570, 485, 60, 0}, {FROG, 335, 505, 60, 3}},
            {   // 13 池塘（中间的水塘是背景）
                    {SUN, 380, 70, 80, 2}, {CLOUD, 565, 80, 90, 8}, {BUTTERFLY, 205, 150, 60, 6}, {TREE, 80, 220, 140, 3},
                    {TREE, 645, 230, 120, 10}, {DUCK, 300, 350, 100, 2}, {DUCK, 485, 385, 80, 8}, {FROG, 205, 425, 70, 3},
                    {FISH, 400, 445, 60, 1}, {FLOWER, 75, 490, 70, 0}, {SNAIL, 645, 500, 60, 5}},
            {   // 14 彩虹
                    {KITE, 120, 110, 85, 0}, {BIRD, 360, 120, 55, 4}, {BALLOON, 600, 120, 80, 5}, {TREE, 110, 335, 120, 3},
                    {HOUSE, 600, 330, 110, 6}, {CHICK, 250, 460, 60, 2}, {COW, 420, 450, 120, 12}, {BALL, 300, 520, 45, 0},
                    {FLOWER, 645, 480, 70, 4}},
    };

    /** 每个场景“多出来的东西”可以用哪些小物件。 */
    static final int[][] EXTRAS = {
            {BUTTERFLY, STAR, APPLE, BIRD}, {APPLE, CUP, HEART, STAR}, {FISH, STAR, CRAB}, {STAR, PLANET, HEART}, {CHICK, APPLE, BUTTERFLY},
            {STAR, BALL, CRAB}, {STAR, GIFT, BIRD}, {STAR, HEART, BALL}, {BUTTERFLY, APPLE, BIRD}, {BALL, BIRD, STAR}, {HEART, STAR, GIFT},
            {BUTTERFLY, APPLE, STAR}, {STAR, HEART, MUSHROOM}, {FISH, BUTTERFLY, STAR}, {STAR, BUTTERFLY, HEART}};

    private static final RectF R = new RectF();
    private static final android.graphics.PorterDuffColorFilter OUTLINE_CF =
            new android.graphics.PorterDuffColorFilter(Toon.OUTLINE, android.graphics.PorterDuff.Mode.SRC_IN);
    private static final Path P = new Path();

    private static void grad(Canvas c, Paint p, float t, float b, int c1, int c2) {
        p.setColor(0xFFFFFFFF);
        p.setShader(new LinearGradient(0, t, 0, b, c1, c2, Shader.TileMode.CLAMP));
        c.drawRect(0, t, W, b, p);
        p.setShader(null);
    }

    private static void hills(Canvas c, Paint p, float y, int col) {
        p.setColor(col);
        P.reset(); P.moveTo(0, y + 20);
        for (int x = 0; x <= W; x += 20) P.lineTo(x, y - 30 * (float) Math.abs(Math.sin(x / 150.0)));
        P.lineTo(W, y + 20); P.close();
        c.drawPath(P, p);
    }

    /** 背景（两边完全一样）。 */
    static void background(Canvas c, Paint p, int scene) {
        p.setStyle(Paint.Style.FILL);
        switch (scene) {
            case 0: case 9: case 14: default:
                grad(c, p, 0, 320, 0xFF81D4FA, 0xFFE1F5FE);
                if (scene == 14) {   // 彩虹
                    int[] rb = {0xFFEF5350, 0xFFFFA726, 0xFFFFEE58, 0xFF66BB6A, 0xFF42A5F5, 0xFFAB47BC};
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(18);
                    for (int i = 0; i < rb.length; i++) {
                        p.setColor((rb[i] & 0x00FFFFFF) | 0xCC000000);
                        float r = 300 - i * 18;
                        R.set(360 - r, 380 - r, 360 + r, 380 + r);
                        c.drawArc(R, 180, 180, false, p);
                    }
                    p.setStyle(Paint.Style.FILL);
                }
                if (scene == 9) {   // 远处的楼
                    int[] bc = {0xFFB0BEC5, 0xFF90A4AE, 0xFFCFD8DC};
                    for (int i = 0; i < 8; i++) {
                        p.setColor(bc[i % 3]);
                        float x = i * 95 - 20, top = 150 + (i * 37 % 70);
                        c.drawRect(x, top, x + 80, 330, p);
                        p.setColor(0x66FFFFFF);
                        for (float wy = top + 14; wy < 310; wy += 30) { c.drawRect(x + 12, wy, x + 30, wy + 14, p); c.drawRect(x + 48, wy, x + 66, wy + 14, p); }
                    }
                    p.setColor(0xFFBDBDBD); c.drawRect(0, 320, W, 370, p);
                    p.setColor(0xFF616161); c.drawRect(0, 370, W, 480, p);
                    p.setColor(0xFFFFFFFF); for (int x = 20; x < W; x += 110) c.drawRect(x, 420, x + 60, 428, p);
                    p.setColor(0xFFBDBDBD); c.drawRect(0, 480, W, H, p);
                    break;
                }
                hills(c, p, 300, 0xFFAED581);
                grad(c, p, 300, H, 0xFF9CCC65, 0xFF689F38);
                break;
            case 1: {   // 厨房：墙砖、窗户、台面
                grad(c, p, 0, 360, 0xFFFFF8E1, 0xFFFFECB3);
                p.setColor(0x22FF8F00);
                for (int y = 200; y < 360; y += 40) for (int x = (y / 40 % 2) * 20; x < W; x += 40) c.drawRect(x, y, x + 36, y + 36, p);
                p.setColor(0xFF8D6E63); c.drawRect(500, 60, 690, 200, p);
                p.setColor(0xFF81D4FA); c.drawRect(512, 72, 678, 188, p);
                p.setColor(0xFF8D6E63); c.drawRect(591, 72, 599, 188, p);
                p.setColor(0xFFA1887F); c.drawRect(0, 345, W, 375, p);
                grad(c, p, 375, H, 0xFFD7CCC8, 0xFFBCAAA4);
                p.setColor(0x22000000); for (int x = 0; x < W; x += 90) c.drawRect(x, 375, x + 3, H, p);
                break;
            }
            case 2: {   // 海底
                grad(c, p, 0, H, 0xFF4FC3F7, 0xFF0D47A1);
                p.setColor(0x33FFFFFF);
                for (int i = 0; i < 14; i++) c.drawCircle((i * 151) % W, (i * 97) % 440 + 20, 4 + i % 4 * 2, p);
                p.setColor(0xFF2E7D32);
                for (int i = 0; i < 6; i++) {
                    float x = 40 + i * 130;
                    P.reset(); P.moveTo(x, H); P.quadTo(x - 30, 470, x + 6, 420); P.quadTo(x + 30, 380, x + 10, 350);
                    P.quadTo(x + 40, 400, x + 22, 440); P.quadTo(x + 6, 490, x + 22, H); P.close(); c.drawPath(P, p);
                }
                p.setColor(0xFFFFE0B2);
                P.reset(); P.moveTo(0, 480); P.quadTo(180, 450, 360, 480); P.quadTo(540, 505, W, 470); P.lineTo(W, H); P.lineTo(0, H); P.close();
                c.drawPath(P, p);
                break;
            }
            case 3: case 12: {   // 太空 / 夜晚
                grad(c, p, 0, H, scene == 3 ? 0xFF1A237E : 0xFF0D1B4A, scene == 3 ? 0xFF311B92 : 0xFF283593);
                p.setColor(0xCCFFFFFF);
                for (int i = 0; i < 40; i++) c.drawCircle((i * 173 + 31) % W, (i * 89 + 17) % (scene == 3 ? H : 330), 1.5f + i % 3, p);
                if (scene == 12) {
                    hills(c, p, 350, 0xFF1B5E20);
                    grad(c, p, 350, H, 0xFF2E7D32, 0xFF1B5E20);
                    p.setColor(0xFF6D4C41); c.drawRect(420, 500, 480, 512, p);
                    p.setShader(new RadialGradient(450, 495, 40, 0xCCFFB300, 0x00FF6F00, Shader.TileMode.CLAMP));
                    c.drawCircle(450, 495, 40, p);
                    p.setShader(null);
                }
                break;
            }
            case 4: {   // 农场：谷仓
                grad(c, p, 0, 300, 0xFF81D4FA, 0xFFE1F5FE);
                hills(c, p, 290, 0xFFC5E1A5);
                grad(c, p, 290, H, 0xFFAED581, 0xFF7CB342);
                p.setColor(0xFFC62828); c.drawRect(40, 180, 220, 330, p);
                p.setColor(0xFF8E0000); P.reset(); P.moveTo(26, 186); P.lineTo(130, 120); P.lineTo(234, 186); P.close(); c.drawPath(P, p);
                p.setColor(0xFFFFFFFF); c.drawRect(100, 250, 160, 330, p);
                p.setColor(0xFFC62828); c.drawRect(106, 256, 154, 330, p);
                p.setColor(0xFFFFFFFF); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4);
                c.drawLine(106, 256, 154, 330, p); c.drawLine(154, 256, 106, 330, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFFFFF); c.drawCircle(130, 210, 14, p);
                p.setColor(0xFFA1887F);
                for (int x = 250; x < W; x += 50) c.drawRect(x, 300, x + 8, 340, p);
                c.drawRect(240, 308, W, 314, p);
                break;
            }
            case 5: {   // 海边
                grad(c, p, 0, 230, 0xFF4FC3F7, 0xFFE1F5FE);
                grad(c, p, 230, 340, 0xFF29B6F6, 0xFF0288D1);
                p.setColor(0x66FFFFFF); for (int x = 30; x < W; x += 120) c.drawRect(x, 260 + (x / 120 % 2) * 30, x + 50, 264 + (x / 120 % 2) * 30, p);
                p.setColor(0xFFFFE082);
                P.reset(); P.moveTo(0, 340); P.quadTo(360, 310, W, 345); P.lineTo(W, H); P.lineTo(0, H); P.close(); c.drawPath(P, p);
                break;
            }
            case 6: {   // 雪地
                grad(c, p, 0, 320, 0xFFB3E5FC, 0xFFE1F5FE);
                p.setColor(0xFFFFFFFF);
                P.reset(); P.moveTo(0, 330); P.quadTo(200, 290, 400, 325); P.quadTo(560, 350, W, 315); P.lineTo(W, H); P.lineTo(0, H); P.close(); c.drawPath(P, p);
                p.setColor(0xFFE3F2FD); for (int i = 0; i < 6; i++) { R.set(i * 130, 420 + i % 2 * 50, i * 130 + 110, 440 + i % 2 * 50); c.drawOval(R, p); }
                p.setColor(0xCCFFFFFF); for (int i = 0; i < 30; i++) c.drawCircle((i * 131) % W, (i * 71) % 300, 3, p);
                break;
            }
            case 7: {   // 卧室：墙纸、窗、地板
                grad(c, p, 0, 380, 0xFFE1BEE7, 0xFFCE93D8);
                p.setColor(0x22FFFFFF); for (int x = 0; x < W; x += 60) c.drawRect(x, 0, x + 26, 380, p);
                p.setColor(0xFFFFFFFF); c.drawRect(36, 46, 204, 234, p);
                p.setColor(0xFF1A237E); c.drawRect(46, 56, 194, 224, p);
                p.setColor(0xFFFFF59D); c.drawCircle(150, 100, 16, p);
                p.setColor(0xFFFFFFFF); c.drawRect(116, 56, 124, 224, p); c.drawRect(46, 136, 194, 144, p);
                p.setColor(0xFFF48FB1); c.drawRect(26, 40, 60, 250, p); c.drawRect(180, 40, 214, 250, p);
                grad(c, p, 380, H, 0xFFBCAAA4, 0xFF8D6E63);
                p.setColor(0x22000000); for (int y = 410; y < H; y += 36) c.drawRect(0, y, W, y + 3, p);
                p.setColor(0xFF81D4FA); R.set(60, 470, 660, 556); c.drawOval(R, p);
                p.setColor(0xFFB3E5FC); R.set(110, 484, 610, 542); c.drawOval(R, p);
                break;
            }
            case 8: {   // 森林
                grad(c, p, 0, 360, 0xFFC8E6C9, 0xFF81C784);
                p.setColor(0xFF66BB6A); for (int i = 0; i < 7; i++) { float x = i * 115; P.reset(); P.moveTo(x - 50, 360); P.lineTo(x + 10, 120 + i % 3 * 30); P.lineTo(x + 70, 360); P.close(); c.drawPath(P, p); }
                grad(c, p, 350, H, 0xFF558B2F, 0xFF33691E);
                p.setColor(0x33FFFFFF); for (int i = 0; i < 10; i++) c.drawCircle((i * 157) % W, 380 + (i * 61) % 160, 6, p);
                break;
            }
            case 10: {   // 生日会：墙、彩旗、桌子
                grad(c, p, 0, 390, 0xFFFCE4EC, 0xFFF8BBD0);
                int[] fl = {0xFFEF5350, 0xFFFFCA28, 0xFF66BB6A, 0xFF42A5F5, 0xFFAB47BC};
                p.setColor(0xFF8D6E63); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2);
                P.reset(); P.moveTo(0, 30); P.quadTo(360, 80, W, 30); c.drawPath(P, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 12; i++) {
                    float x = 20 + i * 60, t = x / W, y = 30 + 50 * 4 * t * (1 - t) * 0.5f;
                    p.setColor(fl[i % 5]); P.reset(); P.moveTo(x - 18, y); P.lineTo(x + 18, y); P.lineTo(x, y + 34); P.close(); c.drawPath(P, p);
                }
                p.setColor(0xFFFFFFFF); c.drawRect(0, 370, W, 400, p);
                p.setColor(0xFFF48FB1); for (int x = 0; x < W; x += 40) { R.set(x, 386, x + 40, 414); c.drawArc(R, 0, 180, true, p); }
                grad(c, p, 400, H, 0xFFFFE0B2, 0xFFFFCC80);
                break;
            }
            case 11: {   // 花园：篱笆
                grad(c, p, 0, 320, 0xFF81D4FA, 0xFFE1F5FE);
                grad(c, p, 300, H, 0xFF9CCC65, 0xFF689F38);
                p.setColor(0xFFFFFFFF);
                for (int x = 10; x < W; x += 48) { P.reset(); P.moveTo(x, 330); P.lineTo(x, 250); P.lineTo(x + 15, 234); P.lineTo(x + 30, 250); P.lineTo(x + 30, 330); P.close(); c.drawPath(P, p); }
                c.drawRect(0, 262, W, 274, p); c.drawRect(0, 300, W, 312, p);
                break;
            }
            case 13: {   // 池塘
                grad(c, p, 0, 280, 0xFF81D4FA, 0xFFE1F5FE);
                hills(c, p, 270, 0xFFC5E1A5);
                grad(c, p, 270, H, 0xFF9CCC65, 0xFF689F38);
                p.setColor(0xFF4FC3F7); R.set(150, 300, 620, 500); c.drawOval(R, p);
                p.setColor(0xFF81D4FA); R.set(190, 320, 560, 450); c.drawOval(R, p);
                p.setColor(0xFF66BB6A); R.set(520, 420, 580, 446); c.drawOval(R, p); R.set(170, 380, 220, 400); c.drawOval(R, p);
                break;
            }
        }
    }

    static void obj(Canvas c, Paint p, int type, float x, float y, float size, int col, boolean flip) {
        c.save();
        c.translate(x, y);
        float k = size / 100f;
        c.scale(flip ? -k : k, k);
        // 第一遍：深色描边（颜色滤镜把所有颜色压成 Toon.OUTLINE），第二遍正常上色
        p.setColorFilter(OUTLINE_CF);
        Art.outlinePass = true;
        Art.draw(c, p, type, col);
        Art.outlinePass = false;
        p.setColorFilter(null);
        Art.draw(c, p, type, col);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(0);
        c.restore();
    }
}
