package com.jack.tvanimal;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 食物、身体、家里的东西，全是代码画的小图（不用 emoji）。
 * id 的分段：水果 0～10，蔬菜 11～18，肉蛋奶 19～26，主食 27～32，零食 33～41，身体 42～52，家里 53～64。
 */
final class Things {
    static final int APPLE = 0, BANANA = 1, ORANGE = 2, GRAPE = 3, STRAW = 4, MELON = 5, PEAR = 6, CHERRY = 7, LEMON = 8, PEACH = 9, PINEAPPLE = 10,
            CARROT = 11, BROCCOLI = 12, CUCUMBER = 13, EGGPLANT = 14, PUMPKIN = 15, MUSHROOM = 16, CABBAGE = 17, ONION = 18,
            EGG = 19, MILK = 20, CHEESE = 21, FISH = 22, DRUMSTICK = 23, STEAK = 24, SHRIMP = 25, YOGURT = 26,
            RICE = 27, NOODLES = 28, BREAD = 29, DUMPLING = 30, BUN = 31, CORN = 32,
            CANDY = 33, LOLLI = 34, CAKE = 35, ICECREAM = 36, DONUT = 37, CHOC = 38, COOKIE = 39, SODA = 40, CHIPS = 41,
            EYE = 42, EAR = 43, NOSE = 44, MOUTH = 45, HAND = 46, FOOT = 47, HEAD = 48, HAIR = 49, TOOTH = 50, LEG = 51, ARM = 52,
            BED = 53, CHAIR = 54, TABLE = 55, DOOR = 56, WINDOW = 57, LAMP = 58, CUP = 59, BOOK = 60, CLOCK = 61, SOFA = 62, BOWL = 63, KEY = 64;
    static final int N = 65;
    /** 中文名（出题、夸奖时用）。 */
    static final String[] CN = {
            "苹果", "香蕉", "橙子", "葡萄", "草莓", "西瓜", "梨", "樱桃", "柠檬", "桃子", "菠萝",
            "胡萝卜", "西兰花", "黄瓜", "茄子", "南瓜", "蘑菇", "白菜", "洋葱",
            "鸡蛋", "牛奶", "奶酪", "鱼", "鸡腿", "牛排", "虾", "酸奶",
            "米饭", "面条", "面包", "饺子", "包子", "玉米",
            "糖果", "棒棒糖", "蛋糕", "冰淇淋", "甜甜圈", "巧克力", "饼干", "汽水", "薯片",
            "眼睛", "耳朵", "鼻子", "嘴巴", "手", "脚", "头", "头发", "牙齿", "腿", "胳膊",
            "床", "椅子", "桌子", "门", "窗户", "台灯", "杯子", "书", "钟", "沙发", "碗", "钥匙"};

    private static final int RED = 0xFFEF5350, GREEN = 0xFF66BB6A, GREEN_D = 0xFF388E3C, BROWN = 0xFF8D6E63, BROWN_D = 0xFF5D4037,
            YELLOW = 0xFFFFD54F, ORANGE_C = 0xFFFFA726, SKIN = 0xFFFFCCA0, SKIN_D = 0xFFF0A88A, WHITE = Color.WHITE, PINK = 0xFFF48FB1, BLUE = 0xFF42A5F5;
    private static final RectF rr = new RectF();

    private Things() { }

    static void draw(Canvas c, int id, float cx, float cy, float size) {
        if (Pics.drawThing(c, id, cx, cy, size)) return;   // 手绘插画（水果蔬菜、家里的东西）；简笔卡通模式或没图时往下走代码画
        Art.begin(c, cx, cy, size);
        switch (id) {
            case APPLE: apple(c); break;
            case BANANA: banana(c); break;
            case ORANGE: orange(c); break;
            case GRAPE: grape(c); break;
            case STRAW: straw(c); break;
            case MELON: melon(c); break;
            case PEAR: pear(c); break;
            case CHERRY: cherry(c); break;
            case LEMON: lemon(c); break;
            case PEACH: peach(c); break;
            case PINEAPPLE: pineapple(c); break;
            case CARROT: carrot(c); break;
            case BROCCOLI: broccoli(c); break;
            case CUCUMBER: cucumber(c); break;
            case EGGPLANT: eggplant(c); break;
            case PUMPKIN: pumpkin(c); break;
            case MUSHROOM: mushroom(c); break;
            case CABBAGE: cabbage(c); break;
            case ONION: onion(c); break;
            case EGG: egg(c); break;
            case MILK: milk(c); break;
            case CHEESE: cheese(c); break;
            case FISH: fish(c); break;
            case DRUMSTICK: drumstick(c); break;
            case STEAK: steak(c); break;
            case SHRIMP: shrimp(c); break;
            case YOGURT: yogurt(c); break;
            case RICE: rice(c); break;
            case NOODLES: noodles(c); break;
            case BREAD: bread(c); break;
            case DUMPLING: dumpling(c); break;
            case BUN: bun(c); break;
            case CORN: corn(c); break;
            case CANDY: candy(c); break;
            case LOLLI: lolli(c); break;
            case CAKE: cake(c); break;
            case ICECREAM: iceCream(c); break;
            case DONUT: donut(c); break;
            case CHOC: choc(c); break;
            case COOKIE: cookie(c); break;
            case SODA: soda(c); break;
            case CHIPS: chips(c); break;
            case EYE: eye(c); break;
            case EAR: ear(c); break;
            case NOSE: nose(c); break;
            case MOUTH: mouth(c); break;
            case HAND: hand(c); break;
            case FOOT: foot(c); break;
            case HEAD: head(c); break;
            case HAIR: hair(c); break;
            case TOOTH: tooth(c); break;
            case LEG: leg(c); break;
            case ARM: arm(c); break;
            case BED: bed(c); break;
            case CHAIR: chair(c); break;
            case TABLE: table(c); break;
            case DOOR: door(c); break;
            case WINDOW: window(c); break;
            case LAMP: lamp(c); break;
            case CUP: cup(c); break;
            case BOOK: book(c); break;
            case CLOCK: clock(c); break;
            case SOFA: sofa(c); break;
            case BOWL: bowl(c); break;
            case KEY: key(c); break;
            default: break;
        }
        Art.end(c);
    }

    /** 一滴颜料（颜色章节用）。 */
    static void drop(Canvas c, float cx, float cy, float size, int color) {
        Art.begin(c, cx, cy, size);
        Art.P.reset();
        Art.P.moveTo(0, -86);
        Art.P.cubicTo(18, -50, 66, -16, 66, 26);
        Art.P.arcTo(rect(-66, -40, 66, 92), 0, 180);
        Art.P.cubicTo(-66, -16, -18, -50, 0, -86);
        Art.P.close();
        Art.fillP(c, color);
        Art.fo(c, -42, 6, -24, 50, Color.argb(110, 255, 255, 255));
        Art.fc(c, -34, -12, 7, Color.argb(130, 255, 255, 255));
        Art.end(c);
    }

    /** n 颗星星（数字章节用，1～10）。 */
    static void stars(Canvas c, float cx, float cy, float size, int n, int color) {
        Art.begin(c, cx, cy, size);
        int[] rows = n <= 3 ? new int[]{n} : n <= 5 ? new int[]{(n + 1) / 2, n / 2} : new int[]{(n + 1) / 2, n / 2};
        float r = n <= 3 ? 30 : n <= 6 ? 26 : 21, gx = r * 2.15f, gy = r * 2.1f;
        float top = -(rows.length - 1) * gy / 2;
        for (int ry = 0; ry < rows.length; ry++) {
            for (int i = 0; i < rows[ry]; i++) {
                float x = (i - (rows[ry] - 1) / 2f) * gx, y = top + ry * gy;
                Art.P.reset();
                for (int k = 0; k < 10; k++) {
                    double a = Math.PI * k / 5 - Math.PI / 2;
                    float rad = k % 2 == 0 ? r : r * 0.5f;
                    float px = x + (float) Math.cos(a) * rad, py = y + (float) Math.sin(a) * rad;
                    if (k == 0) Art.P.moveTo(px, py); else Art.P.lineTo(px, py);
                }
                Art.P.close();
                Art.fillP(c, color);
                Art.fc(c, x - r * 0.25f, y - r * 0.2f, r * 0.14f, Color.argb(130, 255, 255, 255));
            }
        }
        Art.end(c);
    }

    private static RectF rect(float l, float t, float r, float b) { rr.set(l, t, r, b); return rr; }

    // ------------------------------------------------------------ 水果

    private static void apple(Canvas c) {
        Art.P.reset(); Art.P.addCircle(-30, 8, 46, Path.Direction.CW); Art.P.addCircle(30, 8, 46, Path.Direction.CW);
        Art.P.addOval(rect(-50, -30, 50, 74), Path.Direction.CW);
        Art.fillP(c, RED);
        Art.fo(c, -52, -6, -34, 26, Color.argb(110, 255, 255, 255));
        Art.ln(c, 0, -32, 6, -66, 7, BROWN_D);
        Art.leaf(c, 8, -52, 50, -76, 14, GREEN);
    }

    private static void banana(Canvas c) {
        c.save(); c.rotate(-8);
        Art.P.reset(); Art.P.arcTo(rect(-84, -100, 84, 40), 8, 164);
        Art.strokeP(c, 44, YELLOW);
        Art.P.reset(); Art.P.arcTo(rect(-76, -92, 76, 32), 22, 130);
        c.drawPath(Art.P, hl());
        Art.fc(c, 83, -24, 10, BROWN_D);
        Art.fc(c, -83, -24, 8, BROWN_D);
        c.restore();
    }

    private static android.graphics.Paint hlPaint;

    private static android.graphics.Paint hl() {
        if (hlPaint == null) {
            hlPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            hlPaint.setStyle(android.graphics.Paint.Style.STROKE);
            hlPaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            hlPaint.setStrokeWidth(6);
            hlPaint.setColor(Color.argb(120, 255, 255, 255));
        }
        return hlPaint;
    }

    private static void orange(Canvas c) {
        Art.circ(c, 0, 8, 64, ORANGE_C);
        Art.fc(c, -20, -4, 4, 0xFFF57C00); Art.fc(c, 18, 20, 4, 0xFFF57C00); Art.fc(c, 30, -14, 4, 0xFFF57C00); Art.fc(c, -8, 38, 4, 0xFFF57C00);
        Art.fc(c, 0, -52, 7, GREEN_D);
        Art.leaf(c, 2, -52, 44, -74, 12, GREEN);
    }

    private static void grape(Canvas c) {
        int g = 0xFF8E24AA;
        float[][] p = {{-36, -22}, {36, -22}, {0, -26}, {-18, 6}, {18, 6}, {0, 36}};
        for (float[] q : p) Art.circ(c, q[0], q[1] + 10, 27, g);
        Art.ln(c, 0, -56, 6, -80, 7, BROWN_D);
        Art.leaf(c, 8, -66, 52, -84, 14, GREEN);
    }

    private static void straw(Canvas c) {
        Art.P.reset(); Art.P.moveTo(-62, -30); Art.P.quadTo(0, -64, 62, -30); Art.P.quadTo(54, 34, 0, 80); Art.P.quadTo(-54, 34, -62, -30);
        Art.fillP(c, RED);
        float[][] s = {{-30, -14}, {0, -20}, {30, -14}, {-40, 14}, {-12, 8}, {16, 10}, {42, 14}, {-22, 38}, {8, 36}, {-2, 60}};
        for (float[] q : s) Art.fo(c, q[0] - 4, q[1] - 6, q[0] + 4, q[1] + 6, 0xFFFFF59D);
        Art.leaf(c, 0, -44, -44, -60, 12, GREEN);
        Art.leaf(c, 0, -44, 44, -60, 12, GREEN);
        Art.leaf(c, 0, -44, -18, -76, 10, GREEN_D);
        Art.leaf(c, 0, -44, 18, -76, 10, GREEN_D);
    }

    private static void melon(Canvas c) {
        Art.P.reset(); Art.P.moveTo(82, -20); Art.P.arcTo(rect(-82, -102, 82, 62), 0, 180); Art.P.close();
        Art.fillP(c, 0xFF2E7D32);
        Art.P.reset(); Art.P.moveTo(72, -20); Art.P.arcTo(rect(-72, -92, 72, 52), 0, 180); Art.P.close();
        Art.F.setColor(0xFFE8F5E9); c.drawPath(Art.P, Art.F);
        Art.P.reset(); Art.P.moveTo(64, -20); Art.P.arcTo(rect(-64, -84, 64, 44), 0, 180); Art.P.close();
        Art.F.setColor(0xFFEF5350); c.drawPath(Art.P, Art.F);
        float[][] s = {{-36, 0}, {-8, 14}, {20, 0}, {44, 10}, {-14, -8}};
        for (float[] q : s) Art.fo(c, q[0] - 5, q[1] - 8, q[0] + 5, q[1] + 8, Art.INK);
        Art.thin(c, -80, -20, 80, -20, 5, Art.INK);
    }

    private static void pear(Canvas c) {
        Art.P.reset(); Art.P.addCircle(0, 30, 50, Path.Direction.CW); Art.P.addCircle(0, -26, 31, Path.Direction.CW);
        Art.P.moveTo(-30, -20); Art.P.lineTo(30, -20); Art.P.lineTo(44, 14); Art.P.lineTo(-44, 14); Art.P.close();
        Art.fillP(c, 0xFFC5E1A5);
        Art.fo(c, -36, 14, -22, 50, Color.argb(110, 255, 255, 255));
        Art.ln(c, 0, -52, 6, -78, 7, BROWN_D);
        Art.leaf(c, 8, -66, 46, -82, 13, GREEN);
    }

    private static void cherry(Canvas c) {
        Art.P.reset(); Art.P.moveTo(-34, 18); Art.P.quadTo(-28, -40, 12, -72); Art.strokeP(c, 5, GREEN_D);
        Art.P.reset(); Art.P.moveTo(30, 24); Art.P.quadTo(34, -40, 12, -72); Art.strokeP(c, 5, GREEN_D);
        Art.leaf(c, 12, -72, 62, -66, 14, GREEN);
        Art.circ(c, -34, 40, 30, 0xFFD32F2F);
        Art.circ(c, 32, 48, 30, 0xFFD32F2F);
    }

    private static void lemon(Canvas c) {
        Art.P.reset(); Art.P.addOval(rect(-66, -46, 66, 46), Path.Direction.CW);
        Art.P.addCircle(-70, 0, 13, Path.Direction.CW); Art.P.addCircle(70, 0, 13, Path.Direction.CW);
        Art.fillP(c, 0xFFFFEE58);
        Art.fo(c, -40, -30, -10, -16, Color.argb(120, 255, 255, 255));
        Art.leaf(c, 6, -44, 40, -66, 11, GREEN);
    }

    private static void peach(Canvas c) {
        Art.P.reset(); Art.P.addCircle(-26, 6, 52, Path.Direction.CW); Art.P.addCircle(26, 6, 52, Path.Direction.CW);
        Art.P.addOval(rect(-52, -30, 52, 70), Path.Direction.CW);
        Art.fillP(c, 0xFFFFAB91);
        Art.fo(c, 8, -20, 62, 48, Color.argb(90, 255, 112, 130));
        Art.arc(c, -20, -44, 40, 44, 250, 100, 4, 0xFFE57373);
        Art.leaf(c, 0, -46, 44, -70, 13, GREEN);
        Art.ln(c, 0, -46, 0, -58, 5, BROWN_D);
    }

    private static void pineapple(Canvas c) {
        Art.leaf(c, 0, -30, -36, -92, 13, GREEN);
        Art.leaf(c, 0, -30, 36, -92, 13, GREEN);
        Art.leaf(c, 0, -30, -14, -100, 12, GREEN_D);
        Art.leaf(c, 0, -30, 14, -100, 12, GREEN_D);
        Art.oval(c, -50, -34, 50, 82, 0xFFFFB300);
        c.save();
        Art.P.reset(); Art.P.addOval(rect(-50, -34, 50, 82), Path.Direction.CW); c.clipPath(Art.P);
        for (int i = -4; i <= 4; i++) {
            Art.thin(c, i * 22 - 60, -40, i * 22 + 60, 88, 4, 0xFFE65100);
            Art.thin(c, i * 22 + 60, -40, i * 22 - 60, 88, 4, 0xFFE65100);
        }
        c.restore();
    }

    // ------------------------------------------------------------ 蔬菜

    private static void carrot(Canvas c) {
        c.save(); c.rotate(24);
        Art.leaf(c, 0, -40, -34, -96, 12, GREEN);
        Art.leaf(c, 0, -40, 0, -104, 12, GREEN_D);
        Art.leaf(c, 0, -40, 34, -96, 12, GREEN);
        Art.P.reset(); Art.P.moveTo(-34, -44); Art.P.quadTo(0, -62, 34, -44); Art.P.lineTo(6, 92); Art.P.lineTo(-6, 92); Art.P.close();
        Art.fillP(c, 0xFFFF7043);
        Art.thin(c, -24, -10, -6, -6, 4, 0xFFD84315);
        Art.thin(c, 8, 10, 22, 14, 4, 0xFFD84315);
        Art.thin(c, -12, 36, 2, 40, 4, 0xFFD84315);
        Art.thin(c, -22, -30, -12, -28, 4, 0xFFFFAB91);
        c.restore();
    }

    private static void broccoli(Canvas c) {
        Art.rr(c, -20, 10, 20, 82, 10, 0xFF9CCC65);
        Art.circ(c, -42, -2, 32, 0xFF2E7D32);
        Art.circ(c, 42, -2, 32, 0xFF2E7D32);
        Art.circ(c, -16, -40, 36, 0xFF388E3C);
        Art.circ(c, 22, -38, 36, 0xFF43A047);
        Art.circ(c, 0, -6, 34, 0xFF43A047);
        Art.fc(c, -24, -52, 4, 0xFF81C784); Art.fc(c, 14, -20, 4, 0xFF81C784); Art.fc(c, 34, -52, 4, 0xFF81C784); Art.fc(c, -42, -8, 4, 0xFF81C784);
    }

    private static void cucumber(Canvas c) {
        c.save(); c.rotate(-24);
        Art.rr(c, -88, -28, 88, 28, 28, 0xFF43A047);
        Art.thin(c, -66, -8, 70, -8, 4, 0xFF2E7D32);
        Art.thin(c, -70, 10, 66, 10, 4, 0xFF2E7D32);
        for (int i = -4; i <= 4; i++) { Art.fc(c, i * 17, -18, 3, 0xFFA5D6A7); Art.fc(c, i * 17 + 8, 18, 3, 0xFFA5D6A7); }
        Art.fc(c, 88, 0, 7, 0xFF8BC34A);
        c.restore();
    }

    private static void eggplant(Canvas c) {
        c.save(); c.rotate(-28);
        Art.oval(c, -38, -34, 38, 90, 0xFF7E57C2);
        Art.rr(c, -5, -84, 5, -50, 4, GREEN_D);
        Art.P.reset(); Art.P.moveTo(-30, -38); Art.P.lineTo(-18, -54); Art.P.lineTo(0, -42); Art.P.lineTo(18, -54); Art.P.lineTo(30, -38); Art.P.quadTo(0, -20, -30, -38); Art.P.close();
        Art.fillP(c, GREEN);
        c.restore();
    }

    private static void pumpkin(Canvas c) {
        Art.oval(c, -84, -44, -4, 60, 0xFFFF9800);
        Art.oval(c, 4, -44, 84, 60, 0xFFFF9800);
        Art.oval(c, -46, -54, 46, 66, 0xFFFFA726);
        Art.arc(c, -22, -44, 22, 56, 100, 160, 4, 0xFFE65100);
        Art.arc(c, -64, -30, -18, 46, 100, 160, 4, 0xFFE65100);
        Art.arc(c, 18, -30, 64, 46, 280, 160, 4, 0xFFE65100);
        Art.rr(c, -9, -80, 9, -50, 5, 0xFF6D8B3A);
        Art.leaf(c, 8, -62, 50, -78, 11, GREEN);
    }

    private static void mushroom(Canvas c) {
        Art.rr(c, -26, 0, 26, 78, 16, 0xFFFFF3E0);
        Art.P.reset(); Art.P.moveTo(-84, 16); Art.P.arcTo(rect(-84, -78, 84, 52), 180, 180); Art.P.quadTo(0, 26, -84, 16); Art.P.close();
        Art.fillP(c, RED);
        Art.fc(c, -38, -30, 13, WHITE); Art.fc(c, 20, -48, 11, WHITE); Art.fc(c, 46, -14, 9, WHITE); Art.fc(c, -6, -10, 8, WHITE);
    }

    private static void cabbage(Canvas c) {
        Art.oval(c, -70, -46, 70, 76, 0xFF9CCC65);
        Art.oval(c, -48, -60, 48, 56, 0xFFAED581);
        Art.arc(c, -30, -50, 30, 50, 200, 140, 4, 0xFF689F38);
        Art.thin(c, 0, 50, 0, -30, 4, 0xFFDCEDC8);
        Art.thin(c, 0, 20, -34, -14, 4, 0xFFDCEDC8);
        Art.thin(c, 0, 20, 34, -14, 4, 0xFFDCEDC8);
        Art.arc(c, -60, -30, 0, 60, 90, 120, 4, 0xFF689F38);
    }

    private static void onion(Canvas c) {
        Art.P.reset(); Art.P.addCircle(0, 20, 56, Path.Direction.CW);
        Art.P.moveTo(-18, -22); Art.P.quadTo(-8, -54, 0, -84); Art.P.quadTo(8, -54, 18, -22); Art.P.close();
        Art.fillP(c, 0xFFD1A3E8);
        Art.arc(c, -34, -20, 34, 70, 100, 160, 4, 0xFFAB47BC);
        Art.arc(c, -14, -20, 14, 70, 100, 160, 4, 0xFFAB47BC);
        Art.thin(c, -10, 74, -16, 90, 4, 0xFFFFF3E0); Art.thin(c, 0, 76, 0, 92, 4, 0xFFFFF3E0); Art.thin(c, 10, 74, 16, 90, 4, 0xFFFFF3E0);
    }

    // ------------------------------------------------------------ 肉蛋奶

    private static void egg(Canvas c) {
        Art.P.reset(); Art.P.addOval(rect(-50, -66, 50, 66), Path.Direction.CW);
        Art.P.addCircle(0, 20, 50, Path.Direction.CW);
        Art.fillP(c, 0xFFFFF8E1);
        Art.fc(c, -18, 30, 3, 0xFFE0C9A6); Art.fc(c, 14, 8, 3, 0xFFE0C9A6); Art.fc(c, 24, 42, 3, 0xFFE0C9A6); Art.fc(c, -2, 52, 3, 0xFFE0C9A6);
        Art.fo(c, -32, -34, -16, -2, Color.argb(130, 255, 255, 255));
    }

    private static void milk(Canvas c) {
        Art.quad(c, -46, -36, 46, -36, 32, -74, -32, -74, 0xFF90CAF9);
        Art.rr(c, -46, -40, 46, 84, 6, WHITE);
        Art.fr(c, -46, 8, 46, 56, 0, BLUE);
        Art.P.reset(); Art.P.moveTo(0, 14); Art.P.cubicTo(6, 26, 18, 32, 18, 40); Art.P.arcTo(rect(-18, 22, 18, 50), 0, 180); Art.P.cubicTo(-18, 32, -6, 26, 0, 14); Art.P.close();
        Art.F.setColor(WHITE); c.drawPath(Art.P, Art.F);
        Art.fr(c, -46, -40, 46, -30, 0, 0xFFE3F2FD);
    }

    private static void cheese(Canvas c) {
        Art.quad(c, -84, 14, 80, -46, 80, 44, -84, 62, 0xFFFFCA28);
        Art.quad(c, -84, 14, 80, -46, 62, -56, -66, 0, 0xFFFFE082);
        Art.fc(c, -42, 40, 10, 0xFFF9A825); Art.fc(c, 14, 14, 11, 0xFFF9A825); Art.fc(c, 52, 22, 8, 0xFFF9A825); Art.fc(c, -8, 40, 6, 0xFFF9A825);
    }

    private static void fish(Canvas c) {
        Art.tri(c, -56, 0, -98, -34, -98, 34, 0xFF42A5F5);
        Art.tri(c, -20, -34, 20, -36, 0, -64, 0xFF42A5F5);
        Art.oval(c, -72, -42, 68, 44, 0xFF90CAF9);
        Art.fo(c, -44, 10, 54, 36, 0xFFE3F2FD);
        Art.arc(c, -16, -30, 24, 30, 110, 140, 4, 0xFF42A5F5);
        Art.eye(c, 40, -10, 11);
    }

    private static void drumstick(Canvas c) {
        c.save(); c.rotate(32);
        Art.ln(c, 0, 4, 0, 66, 15, 0xFFFFF3E0);
        Art.circ(c, -12, 76, 13, 0xFFFFF3E0);
        Art.circ(c, 12, 76, 13, 0xFFFFF3E0);
        Art.oval(c, -48, -80, 48, 20, 0xFFD2793A);
        Art.arc(c, -30, -64, 26, -8, 200, 100, 5, 0xFFF0A868);
        c.restore();
    }

    private static void steak(Canvas c) {
        Art.P.reset(); Art.P.moveTo(-76, -6); Art.P.cubicTo(-80, -64, 20, -70, 50, -50); Art.P.cubicTo(92, -36, 84, 34, 40, 52);
        Art.P.cubicTo(0, 66, -70, 62, -76, -6); Art.P.close();
        Art.fillP(c, 0xFFFFCDD2);
        Art.P.reset(); Art.P.moveTo(-60, -4); Art.P.cubicTo(-62, -48, 14, -54, 42, -38); Art.P.cubicTo(74, -26, 68, 26, 34, 40);
        Art.P.cubicTo(-4, 50, -56, 46, -60, -4); Art.P.close();
        Art.F.setColor(0xFFA1523A); c.drawPath(Art.P, Art.F);
        Art.thin(c, -30, -22, -4, 12, 5, 0xFF6D3322); Art.thin(c, -6, -30, 20, 6, 5, 0xFF6D3322); Art.thin(c, 20, -26, 44, 4, 5, 0xFF6D3322);
        Art.fc(c, 30, 28, 8, 0xFFFFF3E0);
    }

    private static void shrimp(Canvas c) {
        Art.tri(c, -52, 52, -96, 30, -78, 70, 0xFFFF7043);
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i <= 9; i++) {
                float t = i / 9f, u = 1 - t;
                float x = u * u * u * -50 + 3 * u * u * t * -78 + 3 * u * t * t * 20 + t * t * t * 62;
                float y = u * u * u * 44 + 3 * u * u * t * -52 + 3 * u * t * t * -80 + t * t * t * -4;
                float r = 12 + 9 * t;
                if (pass == 0) Art.fc(c, x, y, r + 3, Art.INK); else Art.fc(c, x, y, r, i % 2 == 0 ? 0xFFFF8A65 : 0xFFFFAB91);
            }
        }
        Art.eye(c, 70, -12, 7);
        Art.thin(c, 68, -24, 86, -48, 4, 0xFFFF7043);
        Art.thin(c, 74, -18, 96, -34, 4, 0xFFFF7043);
    }

    private static void yogurt(Canvas c) {
        Art.quad(c, -44, -28, 44, -28, 34, 76, -34, 76, 0xFFFCE4EC);
        Art.P.reset(); Art.P.moveTo(-40, 6); Art.P.lineTo(40, 6); Art.P.lineTo(36, 46); Art.P.lineTo(-36, 46); Art.P.close();
        Art.F.setColor(PINK); c.drawPath(Art.P, Art.F);
        Art.circ(c, 0, 26, 12, RED);
        Art.rr(c, -50, -44, 50, -24, 8, 0xFFCFD8DC);
        Art.leaf(c, 0, 14, 12, 4, 5, GREEN);
    }

    // ------------------------------------------------------------ 主食

    private static void bowlBody(Canvas c, int col) {
        Art.P.reset(); Art.P.moveTo(80, -6); Art.P.arcTo(rect(-80, -66, 80, 66), 0, 180); Art.P.close();
        Art.fillP(c, col);
        Art.fr(c, -66, 20, 66, 28, 0, Color.argb(120, 255, 255, 255));
        Art.rr(c, -34, 62, 34, 76, 6, dkc(col));
    }

    private static int dkc(int col) { return Art.dk(col, 0.8f); }

    private static void rice(Canvas c) {
        Art.oval(c, -68, -64, 68, 12, WHITE);
        Art.fo(c, -30, -44, -22, -34, 0xFFEEEEEE); Art.fo(c, 6, -52, 14, -42, 0xFFEEEEEE); Art.fo(c, 30, -34, 38, -24, 0xFFEEEEEE); Art.fo(c, -4, -30, 4, -20, 0xFFEEEEEE);
        bowlBody(c, 0xFF5C6BC0);
        Art.ln(c, 24, -92, 62, -8, 5, 0xFFD7A86E);
        Art.ln(c, 36, -94, 78, -10, 5, 0xFFD7A86E);
    }

    private static void noodles(Canvas c) {
        for (int k = 0; k < 4; k++) {
            float x = -42 + k * 28;
            Art.P.reset(); Art.P.moveTo(x, 0); Art.P.cubicTo(x + 24, -30, x - 24, -50, x + 10, -80);
            Art.strokeP(c, 8, 0xFFFFE082);
        }
        Art.oval(c, -74, -16, 74, 16, 0xFFFFCC80);
        bowlBody(c, 0xFFEF5350);
        Art.fc(c, -30, 0, 7, 0xFF66BB6A); Art.fc(c, 30, 2, 7, 0xFFFFF3E0);
        Art.ln(c, 40, -96, 76, -16, 5, 0xFFD7A86E);
    }

    private static void bread(Canvas c) {
        Art.P.reset(); Art.P.moveTo(-58, 66); Art.P.lineTo(-58, -2); Art.P.cubicTo(-96, -6, -90, -80, -34, -76); Art.P.cubicTo(-12, -96, 12, -96, 34, -76);
        Art.P.cubicTo(90, -80, 96, -6, 58, -2); Art.P.lineTo(58, 66); Art.P.close();
        Art.fillP(c, 0xFFD39A4E);
        c.save(); c.translate(0, 4); c.scale(0.8f, 0.82f);
        Art.F.setColor(0xFFFFE9C4); c.drawPath(Art.P, Art.F);
        c.restore();
        Art.fc(c, -20, -20, 3, 0xFFE8C791); Art.fc(c, 18, 6, 3, 0xFFE8C791); Art.fc(c, -10, 30, 3, 0xFFE8C791); Art.fc(c, 26, -30, 3, 0xFFE8C791);
    }

    private static void dumpling(Canvas c) {
        Art.P.reset(); Art.P.moveTo(-86, 28); Art.P.cubicTo(-76, -76, 76, -76, 86, 28); Art.P.quadTo(0, 66, -86, 28); Art.P.close();
        Art.fillP(c, 0xFFFFE3BC);
        for (int i = -3; i <= 3; i++) {
            float x = i * 20, y = -44 + Math.abs(i) * 7;
            Art.thin(c, x, y, x + 8, y + 20, 5, 0xFFE8D2B0);
        }
        Art.fo(c, -50, -20, -26, -8, Color.argb(130, 255, 255, 255));
    }

    private static void bun(Canvas c) {
        Art.oval(c, -80, 26, 80, 70, 0xFFE0E0E0);
        Art.P.reset(); Art.P.moveTo(-72, 40); Art.P.cubicTo(-90, -80, 90, -80, 72, 40); Art.P.quadTo(0, 60, -72, 40); Art.P.close();
        Art.fillP(c, 0xFFFFEBC8);
        Art.fo(c, -46, -36, -16, -20, Color.argb(150, 255, 255, 255));
        Art.arc(c, -20, -40, 40, 10, 200, 120, 4, 0xFFE8D2B0);
    }

    private static void corn(Canvas c) {
        c.save(); c.rotate(18);
        Art.rr(c, -30, -78, 30, 54, 30, 0xFFFFD54F);
        for (int r = 0; r < 5; r++) for (int k = -1; k <= 1; k++) Art.fo(c, k * 18 - 6, -62 + r * 22 - 6, k * 18 + 6, -62 + r * 22 + 6, 0xFFFFB300);
        Art.leaf(c, 0, 82, -56, -16, 26, 0xFF66BB6A);
        Art.leaf(c, 0, 82, 56, -16, 26, 0xFF81C784);
        Art.rr(c, -8, 70, 8, 94, 4, 0xFFAED581);
        c.restore();
    }

    // ------------------------------------------------------------ 零食

    private static void candy(Canvas c) {
        Art.tri(c, -34, 0, -90, -36, -90, 36, 0xFFFF80AB);
        Art.tri(c, 34, 0, 90, -36, 90, 36, 0xFFFF80AB);
        Art.circ(c, 0, 0, 42, 0xFFFF4081);
        Art.arc(c, -26, -26, 26, 26, 200, 100, 7, WHITE);
        Art.arc(c, -26, -26, 26, 26, 20, 100, 7, WHITE);
    }

    private static void lolli(Canvas c) {
        c.save(); c.rotate(-12);
        Art.ln(c, 0, 20, 0, 92, 9, 0xFFEEEEEE);
        Art.circ(c, 0, -26, 62, 0xFFFF7043);
        Art.fc(c, 0, -26, 48, WHITE);
        Art.fc(c, 0, -26, 36, 0xFFFFCA28);
        Art.fc(c, 0, -26, 24, WHITE);
        Art.fc(c, 0, -26, 12, 0xFFEC407A);
        c.restore();
    }

    private static void cake(Canvas c) {
        Art.oval(c, -88, 48, 88, 80, WHITE);
        Art.rr(c, -64, -8, 64, 62, 12, 0xFFFFE0B2);
        Art.fr(c, -64, 22, 64, 36, 0, WHITE);
        Art.oval(c, -66, -34, 66, 8, 0xFFF48FB1);
        Art.circ(c, 0, -46, 15, 0xFFD32F2F);
        Art.ln(c, 2, -60, 10, -76, 4, GREEN_D);
    }

    private static void iceCream(Canvas c) {
        Art.tri(c, -42, 0, 42, 0, 0, 94, 0xFFFFB74D);
        Art.thin(c, -26, 8, 18, 56, 4, 0xFFE08A1E); Art.thin(c, 26, 8, -18, 56, 4, 0xFFE08A1E);
        Art.thin(c, -10, 8, 0, 20, 4, 0xFFE08A1E);
        Art.circ(c, 0, -8, 44, 0xFFF48FB1);
        Art.circ(c, 0, -50, 34, 0xFFFFF3E0);
        Art.circ(c, 0, -84, 10, 0xFFD32F2F);
    }

    private static void donut(Canvas c) {
        Art.P.reset(); Art.P.addCircle(0, 0, 76, Path.Direction.CW); Art.P.addCircle(0, 0, 26, Path.Direction.CCW);
        Art.fillP(c, 0xFFE0A15C);
        Art.P.reset(); Art.P.addOval(rect(-66, -66, 66, 62), Path.Direction.CW); Art.P.addCircle(0, 0, 30, Path.Direction.CCW);
        Art.F.setColor(0xFFF48FB1); c.drawPath(Art.P, Art.F);
        int[] cols = {0xFFFFF59D, 0xFF4FC3F7, 0xFF81C784, WHITE, 0xFFFFB74D};
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI * 2 / 9 + 0.3;
            float r = 48 + (i % 2) * 6;
            float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
            Art.thin(c, x - 4, y - 3, x + 4, y + 3, 6, cols[i % cols.length]);
        }
    }

    private static void choc(Canvas c) {
        Art.rr(c, -58, -84, 58, 70, 8, 0xFF6D4C41);
        for (int r = 0; r < 3; r++) for (int k = 0; k < 2; k++) Art.rr(c, -48 + k * 50, -74 + r * 38, -4 + k * 50, -42 + r * 38, 5, 0xFF8D6E63);
        Art.rr(c, -62, 14, 62, 86, 8, 0xFFCFD8DC);
        Art.fr(c, -62, 40, 62, 60, 0, 0xFFE53935);
        Art.fc(c, 0, 50, 6, WHITE);
    }

    private static void cookie(Canvas c) {
        Art.circ(c, 0, 0, 74, 0xFFE0A15C);
        float[][] p = {{-34, -30}, {20, -42}, {42, -4}, {-12, 8}, {-44, 24}, {16, 40}, {-6, -10}};
        for (float[] q : p) Art.fo(c, q[0] - 9, q[1] - 7, q[0] + 9, q[1] + 7, 0xFF5D4037);
        Art.fo(c, -50, -40, -30, -30, Color.argb(110, 255, 255, 255));
    }

    private static void soda(Canvas c) {
        Art.ln(c, 12, -54, 38, -100, 9, 0xFFFFEB3B);
        Art.quad(c, -46, -40, 46, -40, 36, 80, -36, 80, 0xFFE53935);
        Art.P.reset(); Art.P.moveTo(-42, -4); Art.P.lineTo(42, -4); Art.P.lineTo(38, 36); Art.P.lineTo(-38, 36); Art.P.close();
        Art.F.setColor(WHITE); c.drawPath(Art.P, Art.F);
        Art.fc(c, -14, 16, 6, 0xFFE53935); Art.fc(c, 8, 12, 6, 0xFFE53935); Art.fc(c, 24, 20, 5, 0xFFE53935);
        Art.rr(c, -54, -56, 54, -38, 8, 0xFFECEFF1);
    }

    private static void chips(Canvas c) {
        Art.rr(c, -58, -76, 58, 80, 12, 0xFFFFA726);
        Art.rr(c, -58, -84, 58, -58, 5, 0xFFEF6C00);
        for (int i = -5; i <= 5; i++) Art.thin(c, i * 10, -82, i * 10, -62, 3, 0xFFFFB74D);
        Art.rr(c, -58, 58, 58, 82, 5, 0xFFEF6C00);
        Art.oval(c, -34, -36, 34, 30, WHITE);
        Art.oval(c, -22, -16, 22, 12, 0xFFFFD54F);
        Art.arc(c, -14, -14, 14, 10, 200, 120, 4, 0xFFF9A825);
    }

    // ------------------------------------------------------------ 身体

    private static void eye(Canvas c) {
        Art.P.reset(); Art.P.moveTo(-88, 0); Art.P.quadTo(0, -86, 88, 0); Art.P.quadTo(0, 86, -88, 0); Art.P.close();
        Art.fillP(c, WHITE);
        Art.circ(c, 0, 0, 36, 0xFF42A5F5);
        Art.fc(c, 0, 0, 22, 0xFF1565C0);
        Art.fc(c, 0, 0, 14, Art.INK);
        Art.fc(c, -10, -12, 7, WHITE);
        for (int i = -2; i <= 2; i++) Art.thin(c, i * 22, -34 + Math.abs(i) * 8, i * 28, -58 + Math.abs(i) * 10, 5, Art.INK);
        Art.arc(c, -80, -96, 80, -16, 200, 140, 7, BROWN_D);
    }

    private static void ear(Canvas c) {
        c.save(); c.rotate(8);
        Art.oval(c, -52, -76, 52, 76, SKIN);
        Art.fo(c, -32, -54, 32, 54, SKIN_D);
        Art.fo(c, -18, -34, 18, 34, SKIN);
        Art.fc(c, 4, 6, 9, 0xFFB5654A);
        Art.arc(c, -34, -58, 34, 30, 200, 120, 4, 0xFFD98B6E);
        c.restore();
    }

    private static void nose(Canvas c) {
        Art.quad(c, -18, -74, 18, -74, 40, 6, -40, 6, SKIN);
        Art.oval(c, -48, -6, 48, 56, SKIN);
        Art.fo(c, -26, 26, -8, 44, 0xFFB5654A);
        Art.fo(c, 8, 26, 26, 44, 0xFFB5654A);
        Art.cheek(c, -52, 18, 10);
        Art.cheek(c, 52, 18, 10);
        Art.thin(c, -14, -50, -22, -4, 4, Color.argb(80, 160, 80, 60));
    }

    private static void mouth(Canvas c) {
        Art.P.reset(); Art.P.moveTo(-76, -12); Art.P.quadTo(0, -34, 76, -12); Art.P.quadTo(0, 90, -76, -12); Art.P.close();
        Art.fillP(c, 0xFFB71C1C);
        Art.fo(c, -32, 22, 32, 62, 0xFFFF8A80);
        Art.rr(c, -48, -22, 48, 6, 6, WHITE);
        Art.arc(c, -90, -52, 90, 40, 20, 140, 8, 0xFFE53935);
    }

    private static void hand(Canvas c) {
        Art.rr(c, -40, -78, -18, 0, 11, SKIN);
        Art.rr(c, -14, -92, 8, 0, 11, SKIN);
        Art.rr(c, 12, -86, 34, 0, 11, SKIN);
        Art.rr(c, 38, -66, 58, 0, 10, SKIN);
        c.save(); c.rotate(-52, -40, 30);
        Art.rr(c, -92, 8, -30, 36, 13, SKIN);
        c.restore();
        Art.oval(c, -50, -30, 60, 70, SKIN);
        Art.arc(c, -30, 6, 30, 46, 20, 140, 4, SKIN_D);
    }

    private static void foot(Canvas c) {
        Art.oval(c, -46, -6, 54, 92, SKIN);
        Art.circ(c, -26, -22, 18, SKIN);
        Art.circ(c, 4, -34, 14, SKIN);
        Art.circ(c, 28, -28, 13, SKIN);
        Art.circ(c, 46, -14, 11, SKIN);
        Art.circ(c, 56, 4, 9, SKIN);
        Art.fo(c, -28, 28, -4, 60, SKIN_D);
    }

    private static void head(Canvas c) {
        Art.circ(c, -66, 6, 14, SKIN);
        Art.circ(c, 66, 6, 14, SKIN);
        Art.circ(c, 0, 4, 70, SKIN);
        Art.P.reset(); Art.P.moveTo(-72, -4); Art.P.cubicTo(-92, -92, 92, -92, 72, -4); Art.P.quadTo(40, -44, 0, -40); Art.P.quadTo(-40, -44, -72, -4); Art.P.close();
        Art.fillP(c, BROWN_D);
        Art.eye(c, -26, 6, 10);
        Art.eye(c, 26, 6, 10);
        Art.cheek(c, -44, 34, 11);
        Art.cheek(c, 44, 34, 11);
        Art.fo(c, -5, 18, 5, 30, SKIN_D);
        Art.smile(c, 0, 40, 36);
    }

    private static void hair(Canvas c) {
        Art.P.reset(); Art.P.moveTo(-78, 66); Art.P.cubicTo(-108, -72, 108, -72, 78, 66); Art.P.quadTo(62, 12, 40, 4); Art.P.quadTo(0, -28, -40, 4); Art.P.quadTo(-62, 12, -78, 66); Art.P.close();
        Art.fillP(c, BROWN_D);
        Art.arc(c, -60, -64, 20, 10, 190, 90, 5, 0xFF8D6E63);
        Art.arc(c, -20, -70, 60, 0, 200, 90, 5, 0xFF8D6E63);
        Art.arc(c, 10, -56, 80, 20, 220, 80, 5, 0xFF8D6E63);
        Art.thin(c, -66, 20, -62, 56, 5, 0xFF8D6E63);
        Art.thin(c, 66, 20, 62, 56, 5, 0xFF8D6E63);
        Art.circ(c, -36, -30, 11, 0xFFEC407A);
    }

    private static void tooth(Canvas c) {
        Art.P.reset(); Art.P.moveTo(-56, -48); Art.P.quadTo(0, -78, 56, -48); Art.P.quadTo(66, 10, 38, 42); Art.P.quadTo(36, 86, 18, 86);
        Art.P.quadTo(8, 86, 4, 46); Art.P.quadTo(0, 40, -4, 46); Art.P.quadTo(-8, 86, -18, 86); Art.P.quadTo(-36, 86, -38, 42); Art.P.quadTo(-66, 10, -56, -48); Art.P.close();
        Art.fillP(c, WHITE);
        Art.fo(c, -42, -44, -22, -14, 0xFFBBDEFB);
        Art.star(c, 52, -52, 12, 0xFFFFF59D);
    }

    private static void leg(Canvas c) {
        Art.rr(c, -26, -94, 26, 56, 24, SKIN);
        Art.rr(c, -28, -96, 28, -56, 12, BLUE);
        Art.rr(c, -26, 26, 26, 58, 8, WHITE);
        Art.fr(c, -26, 38, 26, 44, 0, 0xFFEF5350);
        Art.oval(c, -32, 44, 56, 86, 0xFFFF7043);
        Art.fr(c, -10, 52, 36, 58, 3, WHITE);
    }

    private static void arm(Canvas c) {
        c.save(); c.rotate(-24);
        Art.rr(c, -22, -50, 22, 56, 20, SKIN);
        Art.rr(c, -34, -96, 34, -34, 20, 0xFF66BB6A);
        Art.oval(c, -28, 40, 28, 92, SKIN);
        c.save(); c.rotate(-40, -20, 56);
        Art.rr(c, -50, 44, -14, 62, 9, SKIN);
        c.restore();
        c.restore();
    }

    // ------------------------------------------------------------ 家里

    private static void bed(Canvas c) {
        Art.rr(c, -88, 50, -72, 84, 4, BROWN);
        Art.rr(c, 72, 50, 88, 84, 4, BROWN);
        Art.rr(c, -96, -62, -76, 60, 8, BROWN);
        Art.rr(c, -92, 8, 92, 56, 8, BROWN);
        Art.rr(c, -84, -18, 90, 26, 14, WHITE);
        Art.rr(c, -14, -28, 92, 22, 14, BLUE);
        Art.fr(c, -8, -4, 86, 0, 0, Color.argb(110, 255, 255, 255));
        Art.oval(c, -78, -42, -18, -6, 0xFFFFF3E0);
    }

    private static void chair(Canvas c) {
        Art.rr(c, -42, 20, -30, 74, 4, BROWN);
        Art.rr(c, 30, 20, 42, 74, 4, BROWN);
        Art.rr(c, -46, -90, 46, -6, 12, 0xFFFFB74D);
        Art.fr(c, -34, -76, -24, -20, 3, 0xFFFFE0B2);
        Art.fr(c, -6, -76, 4, -20, 3, 0xFFFFE0B2);
        Art.fr(c, 24, -76, 34, -20, 3, 0xFFFFE0B2);
        Art.rr(c, -58, -10, 58, 24, 10, 0xFFFFA726);
        Art.rr(c, -56, 24, -40, 90, 4, BROWN);
        Art.rr(c, 40, 24, 56, 90, 4, BROWN);
    }

    private static void table(Canvas c) {
        Art.rr(c, -72, 8, -54, 86, 4, BROWN);
        Art.rr(c, 54, 8, 72, 86, 4, BROWN);
        Art.rr(c, -88, -28, 88, 12, 12, 0xFFFFB74D);
        Art.fr(c, -76, -20, 76, -14, 3, Color.argb(110, 255, 255, 255));
        Art.rr(c, -72, 12, 72, 26, 6, 0xFFFFA726);
    }

    private static void door(Canvas c) {
        Art.rr(c, -54, -92, 54, 88, 10, BROWN);
        Art.rr(c, -36, -74, 36, -8, 8, 0xFFA1887F);
        Art.rr(c, -36, 6, 36, 70, 8, 0xFFA1887F);
        Art.circ(c, 32, 2, 8, 0xFFFFCA28);
    }

    private static void window(Canvas c) {
        Art.rr(c, -80, 62, 80, 82, 6, BROWN);
        Art.rr(c, -72, -78, 72, 66, 10, 0xFFFFFFFF);
        Art.fr(c, -62, -68, -4, -4, 4, 0xFF81D4FA);
        Art.fr(c, 4, -68, 62, -4, 4, 0xFF81D4FA);
        Art.fr(c, -62, 4, -4, 56, 4, 0xFF81D4FA);
        Art.fr(c, 4, 4, 62, 56, 4, 0xFF81D4FA);
        Art.thin(c, -50, -52, -30, -26, 6, Color.argb(160, 255, 255, 255));
        Art.thin(c, 16, -52, 36, -26, 6, Color.argb(160, 255, 255, 255));
        Art.fc(c, 36, -44, 4, 0xFFFFF59D);
    }

    private static void lamp(Canvas c) {
        Art.fc(c, 0, -34, 84, Color.argb(45, 255, 235, 120));
        Art.oval(c, -44, 60, 44, 88, BROWN);
        Art.ln(c, 0, -4, 0, 66, 10, BROWN);
        Art.quad(c, -40, -72, 40, -72, 66, -4, -66, -4, 0xFFFFD54F);
        Art.fr(c, -30, -64, -14, -14, 0, Color.argb(120, 255, 255, 255));
    }

    private static void cup(Canvas c) {
        Art.P.reset(); Art.P.moveTo(36, -22); Art.P.cubicTo(92, -30, 92, 38, 34, 32);
        Art.strokeP(c, 12, RED);
        Art.oval(c, -74, 52, 62, 82, WHITE);
        Art.rr(c, -54, -48, 42, 62, 18, RED);
        Art.oval(c, -56, -58, 44, -34, 0xFF5D4037);
        Art.fr(c, -42, -2, 30, 12, 6, Color.argb(120, 255, 255, 255));
        Art.arc(c, -34, -96, -10, -62, 100, 200, 4, 0xFFB0BEC5);
        Art.arc(c, 4, -96, 28, -62, 100, 200, 4, 0xFFB0BEC5);
    }

    private static void book(Canvas c) {
        Art.rr(c, -50, -72, 66, 72, 6, WHITE);
        Art.rr(c, -60, -78, 56, 76, 10, BLUE);
        Art.fr(c, -60, -78, -42, 76, 6, 0xFF1E88E5);
        Art.fr(c, -22, -52, 40, -40, 5, WHITE);
        Art.fr(c, -22, -30, 28, -20, 5, WHITE);
        Art.star(c, 10, 26, 22, 0xFFFFEE58);
        Art.tri(c, 30, 76, 42, 76, 36, 96, RED);
    }

    private static void clock(Canvas c) {
        Art.ln(c, -30, 76, -44, 92, 8, BROWN);
        Art.ln(c, 30, 76, 44, 92, 8, BROWN);
        Art.circ(c, 0, 0, 82, RED);
        Art.circ(c, 0, 0, 66, WHITE);
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            float c0 = (float) Math.cos(a), s0 = (float) Math.sin(a);
            Art.thin(c, c0 * 52, s0 * 52, c0 * (i % 3 == 0 ? 42 : 46), s0 * (i % 3 == 0 ? 42 : 46), i % 3 == 0 ? 6 : 4, Art.INK);
        }
        Art.ln(c, 0, 0, -26, -22, 8, Art.INK);
        Art.ln(c, 0, 0, 24, -36, 6, Art.INK);
        Art.fc(c, 0, 0, 7, RED);
    }

    private static void sofa(Canvas c) {
        Art.rr(c, -78, -56, 78, 14, 24, 0xFF7E57C2);
        Art.rr(c, -102, -26, -66, 58, 18, 0xFF673AB7);
        Art.rr(c, 66, -26, 102, 58, 18, 0xFF673AB7);
        Art.rr(c, -80, -6, 80, 52, 18, 0xFF9575CD);
        Art.thin(c, 0, -2, 0, 44, 4, 0xFF673AB7);
        Art.rr(c, -86, 52, -70, 72, 4, BROWN);
        Art.rr(c, 70, 52, 86, 72, 4, BROWN);
        Art.circ(c, -44, -16, 20, 0xFFFFCA28);
    }

    private static void bowl(Canvas c) {
        bowlBody(c, 0xFFFFA726);
        Art.oval(c, -80, -14, 80, 16, 0xFFFFE0B2);
        Art.ln(c, 40, -64, 70, -24, 6, 0xFFB0BEC5);
        Art.oval(c, 60, -34, 86, -8, 0xFFB0BEC5);
    }

    private static void key(Canvas c) {
        c.save(); c.rotate(-35);
        Art.rr(c, -10, -30, 100, -8, 6, 0xFFFFCA28);
        Art.rr(c, 68, -10, 82, 22, 4, 0xFFFFCA28);
        Art.rr(c, 40, -10, 54, 14, 4, 0xFFFFCA28);
        Art.P.reset(); Art.P.addCircle(-46, -19, 40, Path.Direction.CW); Art.P.addCircle(-46, -19, 16, Path.Direction.CCW);
        Art.fillP(c, 0xFFFFCA28);
        c.restore();
    }
}
