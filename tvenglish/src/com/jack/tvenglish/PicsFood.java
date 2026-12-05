package com.jack.tvenglish;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import static com.jack.tvenglish.Pics.*;

/**
 * 单词图（Unit 5～6）：饮料、水果、食物。和 Pics 同一套画笔和 200×200 小图空间，由 Pics.draw 分派。
 * 水果的基本形参考 tvword 的 Things（拷过来改的，不跨包引用）。只在 UI 线程用；每帧不 new 对象。
 */
final class PicsFood {
    private PicsFood() { }

    private static final int MILK = 0xFFFFFFFF, GLASS = 0xFFCDE7F5, GLASS_HL = 0xB0FFFFFF,
            TOMATO = 0xFFF4511E, APPLE = 0xFFE53935, CRUST = 0xFFD39A4E, BOWL_BLUE = 0xFF5C6BC0;

    /** 有这张图就画，返回 true。 */
    static boolean draw(Canvas c, String key) {
        switch (key) {
            case "milk": milk(c); return true;
            case "water": water(c); return true;
            case "tea": tea(c); return true;
            case "juice": juice(c); return true;
            case "cola": cola(c); return true;
            case "apple": apple(c); return true;
            case "banana": banana(c); return true;
            case "orange": orange(c); return true;
            case "grape": grape(c); return true;
            case "lemon": lemon(c); return true;
            case "ice_cream": iceCream(c); return true;
            case "candy": candy(c); return true;
            case "cake": cake(c); return true;
            case "bread": bread(c); return true;
            case "rice": rice(c); return true;
            case "noodles": noodles(c); return true;
            case "soup": soup(c); return true;
            case "egg": egg(c); return true;
            case "chicken": chicken(c); return true;
            case "fish": fish(c); return true;
            case "tomato": tomato(c); return true;
            case "potato": potato(c); return true;
            case "vegetable": vegetable(c); return true;
            default: return false;
        }
    }

    static final String[] KEYS = {"milk", "water", "tea", "juice", "cola", "apple", "banana", "orange", "grape", "lemon",
            "ice_cream", "candy", "cake", "bread", "rice", "noodles", "soup", "egg", "chicken", "fish", "tomato", "potato", "vegetable"};

    // =====================================================================
    // 小工具
    // =====================================================================
    /** 叶子：从 (x1,y1) 到 (x2,y2)，w 是最宽处。 */
    static void leaf(Canvas c, float x1, float y1, float x2, float y2, float w, int col) {
        float mx = (x1 + x2) / 2, my = (y1 + y2) / 2, dx = x2 - x1, dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1) return;
        float nx = -dy / len * w, ny = dx / len * w;
        P.reset();
        P.moveTo(x1, y1);
        P.quadTo(mx + nx, my + ny, x2, y2);
        P.quadTo(mx - nx, my - ny, x1, y1);
        P.close();
        fillP(c, col);
        thin(c, x1 + dx * 0.15f, y1 + dy * 0.15f, x1 + dx * 0.8f, y1 + dy * 0.8f, 2, Toon.dark(col, 0.78f));
    }

    private static void eye(Canvas c, float x, float y, float r) {
        circ(c, x, y, r, WHITE);
        fc(c, x + r * 0.12f, y + r * 0.05f, r * 0.62f, INK);
        fc(c, x + r * 0.3f, y - r * 0.2f, r * 0.22f, WHITE);
    }

    /** 梯形玻璃杯：上宽下窄（缩进 d），液面在 top，液体颜色 col（0 = 空杯）。 */
    private static void glass(Canvas c, float l, float t, float r, float b, float d, float top, int col) {
        quad(c, l, t, r, t, r - d, b, l + d, b, GLASS);
        if (col != 0) {
            float k = (top - t) / (b - t);
            P.reset();
            P.moveTo(l + d * k + 3, top);
            P.lineTo(r - d * k - 3, top);
            P.lineTo(r - d - 3, b - 3);
            P.lineTo(l + d + 3, b - 3);
            P.close();
            fillOnly(c, col);
            fo(c, l + d * k + 3, top - 5, r - d * k - 3, top + 5, Toon.light(col, 0.25f));
        }
        // 杯身高光 + 再描一遍边，让液体压在杯里
        thin(c, l + 10, t + 10, l + d + 10, b - 12, 5, GLASS_HL);
        P.reset();
        P.moveTo(l, t); P.lineTo(r, t); P.lineTo(r - d, b); P.lineTo(l + d, b); P.close();
        outline(c, P, OL);
    }

    /** 冒热气：三条弯弯的线。 */
    private static void steam(Canvas c, float x, float y, float gap) {
        for (int i = -1; i <= 1; i++) {
            float sx = x + i * gap;
            P.reset();
            P.moveTo(sx, y);
            P.cubicTo(sx - 10, y - 10, sx + 10, y - 20, sx, y - 30);
            P.cubicTo(sx - 8, y - 38, sx + 6, y - 44, sx, y - 50);
            F.setStyle(Paint.Style.STROKE);
            F.setStrokeWidth(5);
            F.setColor(0xFF90A4AE);
            c.drawPath(P, F);
            F.setStyle(Paint.Style.FILL);
        }
    }

    /** 碗身（半圆），碗口宽 2*w，口在 y。 */
    private static void bowl(Canvas c, float y, float w, float depth, int col) {
        P.reset();
        P.moveTo(-w, y);
        R.set(-w, y - depth, w, y + depth);
        P.arcTo(R, 180, -180);
        P.close();
        fillP(c, col);
        fr(c, -w * 0.82f, y + depth * 0.32f, w * 0.82f, y + depth * 0.44f, 3, 0x66FFFFFF);
        rr(c, -w * 0.42f, y + depth - 6, w * 0.42f, y + depth + 8, 5, Toon.dark(col, 0.8f));
    }

    private static void plate(Canvas c, float y, float w) {
        oval(c, -w, y - 16, w, y + 16, WHITE);
        arc(c, -w * 0.78f, y - 11, w * 0.78f, y + 11, 0, 180, 3, 0xFFCFD8DC);
    }

    // =====================================================================
    // 饮料
    // =====================================================================
    /** milk：蓝白牛奶盒 + 一杯白白的牛奶。 */
    private static void milk(Canvas c) {
        // 牛奶盒
        quad(c, -86, -40, -18, -40, -28, -78, -76, -78, 0xFF90CAF9);
        rr(c, -86, -42, -18, 82, 5, WHITE);
        fr(c, -84, 4, -20, 50, 0, BLUE);
        P.reset();
        P.moveTo(-52, 10); P.cubicTo(-46, 22, -38, 26, -38, 34);
        R.set(-66, 20, -38, 48);
        P.arcTo(R, 0, 180);
        P.cubicTo(-66, 26, -58, 22, -52, 10);
        P.close();
        fillOnly(c, WHITE);
        R.set(-86, -42, -18, 82);
        O.setStyle(Paint.Style.STROKE); c.drawRoundRect(R, 5, 5, O); O.setStyle(Paint.Style.FILL_AND_STROKE);
        // 杯子
        glass(c, -6, -26, 82, 84, 9, 2, MILK);
        fo(c, 4, -4, 72, 8, 0xFFFFFDF5);
    }

    /** water：透明水瓶（蓝盖、波浪标签）+ 一杯浅蓝的水 + 一颗水滴。 */
    private static void water(Canvas c) {
        // 瓶子
        rr(c, -52, -86, -22, -70, 4, BLUE_D);
        P.reset();
        P.moveTo(-50, -70); P.lineTo(-24, -70);
        P.quadTo(-6, -56, -6, -34);
        P.lineTo(-6, 76); P.quadTo(-6, 84, -14, 84);
        P.lineTo(-60, 84); P.quadTo(-68, 84, -68, 76);
        P.lineTo(-68, -34); P.quadTo(-68, -56, -50, -70);
        P.close();
        fillP(c, 0xFFD6EEFA);
        fr(c, -66, -20, -8, 80, 6, 0xFF81D4FA);
        rr(c, -68, 8, -6, 40, 2, BLUE);
        P.reset();
        P.moveTo(-64, 26); P.quadTo(-56, 16, -48, 26); P.quadTo(-40, 36, -32, 26); P.quadTo(-24, 16, -16, 26);
        F.setStyle(Paint.Style.STROKE); F.setStrokeWidth(4); F.setColor(WHITE); c.drawPath(P, F); F.setStyle(Paint.Style.FILL);
        thin(c, -58, -50, -58, 0, 5, GLASS_HL);
        // 杯子
        glass(c, 6, -14, 86, 84, 8, 10, 0xFF81D4FA);
        // 水滴
        P.reset();
        P.moveTo(40, -86);
        P.cubicTo(46, -72, 60, -62, 60, -50);
        R.set(20, -70, 60, -30);
        P.arcTo(R, 0, 180);
        P.cubicTo(20, -62, 34, -72, 40, -86);
        P.close();
        fillP(c, 0xFF4FC3F7);
        shine(c, 28, -56, 36, -44);
    }

    /** tea：茶杯 + 茶碟，茶色的茶，冒热气，杯边挂着茶包标签。 */
    private static void tea(Canvas c) {
        oval(c, -86, 50, 86, 80, WHITE);
        arc(c, -66, 56, 66, 74, 0, 180, 3, 0xFFCFD8DC);
        // 把手
        R.set(42, -8, 84, 38);
        O.setStyle(Paint.Style.STROKE); O.setStrokeWidth(16); c.drawArc(R, -80, 170, false, O);
        F.setStyle(Paint.Style.STROKE); F.setStrokeWidth(8); F.setColor(WHITE); c.drawArc(R, -80, 170, false, F);
        F.setStyle(Paint.Style.FILL); O.setStyle(Paint.Style.FILL_AND_STROKE); O.setStrokeWidth(OL);
        // 杯身
        P.reset();
        P.moveTo(-60, -10);
        P.lineTo(60, -10);
        P.cubicTo(60, 40, 40, 64, 0, 64);
        P.cubicTo(-40, 64, -60, 40, -60, -10);
        P.close();
        fillP(c, WHITE);
        fr(c, -56, 14, 56, 24, 0, 0xFF66BB6A);
        oval(c, -60, -20, 60, 2, 0xFFF5F5F5);
        fo(c, -52, -15, 52, -1, 0xFFB5651D);
        fo(c, -40, -13, 0, -7, 0x55FFFFFF);
        // 茶包线 + 标签
        thin(c, -30, -10, -50, 26, 2.5f, 0xFF8D6E63);
        c.save();
        c.rotate(-10, -56, 36);
        rr(c, -68, 24, -44, 46, 3, YELLOW);
        c.restore();
        steam(c, 0, -30, 22);
    }

    /** juice：高杯橙汁，吸管，杯口卡一片橙子。 */
    private static void juice(Canvas c) {
        // 吸管（先画，被杯子挡住一截）
        ln(c, 6, -20, 30, -90, 9, 0xFFFF5277);
        ln(c, 30, -90, 50, -90, 9, 0xFFFF5277);
        glass(c, -50, -54, 50, 84, 10, -34, 0xFFFFA726);
        // 吸管在杯里那一截（透过橙汁看得见）
        thin(c, -2, 70, 6, -20, 6, 0x88FF5277);
        // 杯口的橙子片
        c.save();
        c.rotate(-20, -46, -54);
        P.reset();
        R.set(-80, -86, -12, -18);
        P.arcTo(R, 180, 180);
        P.close();
        fillP(c, 0xFFFFB74D);
        R.set(-74, -80, -18, -24);
        P.reset();
        P.arcTo(R, 180, 180);
        P.close();
        fillOnly(c, 0xFFFFE0A0);
        for (int i = 1; i < 5; i++) {
            double a = Math.PI + Math.PI * i / 5;
            thin(c, -46, -52, -46 + (float) Math.cos(a) * 26, -52 + (float) Math.sin(a) * 26, 2.5f, 0xFFFFB74D);
        }
        c.restore();
        // 气泡
        fc(c, -20, 20, 4, 0x66FFFFFF);
        fc(c, 18, 44, 3, 0x66FFFFFF);
    }

    /** cola：一杯深棕色可乐（冰块、气泡、吸管）+ 一罐没有牌子的红色汽水罐。 */
    private static void cola(Canvas c) {
        // 罐子（后面）
        rr(c, -88, -46, -30, 80, 10, 0xFFE53935);
        rr(c, -84, -56, -34, -42, 5, 0xFFCFD8DC);
        rr(c, -84, 70, -34, 84, 5, 0xFFCFD8DC);
        fc(c, -72, 0, 6, 0xCCFFFFFF);
        fc(c, -56, 22, 9, 0xCCFFFFFF);
        fc(c, -66, 44, 4, 0xCCFFFFFF);
        thin(c, -80, -34, -80, 60, 4, 0x55FFFFFF);
        // 吸管
        ln(c, 30, -20, 46, -88, 8, 0xFF42A5F5);
        // 杯子
        glass(c, -16, -40, 84, 84, 9, -20, 0xFF4E2A1A);
        fo(c, -10, -28, 78, -14, 0xFFD7B899);   // 泡沫
        // 冰块
        c.save(); c.rotate(12, 14, 0);
        fr(c, 2, -12, 26, 12, 4, 0x88FFFFFF);
        c.restore();
        c.save(); c.rotate(-10, 50, 10);
        fr(c, 40, -6, 62, 16, 4, 0x77FFFFFF);
        c.restore();
        // 气泡
        fc(c, 14, 40, 3.5f, 0xBBFFFFFF);
        fc(c, 30, 60, 3, 0xBBFFFFFF);
        fc(c, 52, 36, 4, 0xBBFFFFFF);
        fc(c, 62, 62, 3, 0xBBFFFFFF);
        fc(c, 22, 24, 2.5f, 0xBBFFFFFF);
        fc(c, 44, 70, 2.5f, 0xBBFFFFFF);
        fc(c, 70, -40, 4, 0xFFD7B899);
        fc(c, 6, -46, 3, 0xFFD7B899);
    }

    // =====================================================================
    // 水果
    // =====================================================================
    private static void apple(Canvas c) {
        P.reset();
        P.addCircle(-30, 10, 52, Path.Direction.CW);
        P.addCircle(30, 10, 52, Path.Direction.CW);
        R.set(-54, -30, 54, 80);
        P.addOval(R, Path.Direction.CW);
        fillP(c, APPLE);
        fo(c, -60, -10, -38, 26, 0x70FFFFFF);
        ln(c, 0, -34, 8, -72, 7, BROWN_D);
        leaf(c, 10, -56, 56, -80, 15, GREEN);
    }

    private static void banana(Canvas c) {
        c.save();
        c.rotate(-8);
        for (int i = 0; i < 2; i++) {
            float dy = i * 26;
            P.reset();
            R.set(-84, -110 + dy, 84, 30 + dy);
            P.arcTo(R, 8, 164);
            strokeP(c, 40, i == 0 ? 0xFFFFE066 : 0xFFFFD54F);
            P.reset();
            R.set(-76, -102 + dy, 76, 22 + dy);
            P.arcTo(R, 30, 120);
            F.setStyle(Paint.Style.STROKE); F.setStrokeWidth(6); F.setColor(0x80FFFFFF); c.drawPath(P, F); F.setStyle(Paint.Style.FILL);
            fc(c, -83, -34 + dy, 8, BROWN_D);
        }
        // 把儿
        ln(c, 82, -36, 96, -50, 12, 0xFF8D9A3A);
        c.restore();
    }

    private static void orange(Canvas c) {
        circ(c, -16, 0, 66, 0xFFFFA726);
        fc(c, -36, -8, 3.5f, 0xFFF57C00); fc(c, 2, 20, 3.5f, 0xFFF57C00); fc(c, 14, -18, 3.5f, 0xFFF57C00); fc(c, -24, 34, 3.5f, 0xFFF57C00);
        fc(c, -16, -62, 7, GREEN_D);
        leaf(c, -14, -62, 32, -86, 13, GREEN);
        // 切开的半个
        circ(c, 50, 54, 38, 0xFFFFA726);
        fc(c, 50, 54, 31, 0xFFFFE0A0);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            P.reset();
            P.moveTo(50, 54);
            P.lineTo(50 + (float) Math.cos(a - 0.3) * 27, 54 + (float) Math.sin(a - 0.3) * 27);
            P.quadTo(50 + (float) Math.cos(a) * 32, 54 + (float) Math.sin(a) * 32,
                    50 + (float) Math.cos(a + 0.3) * 27, 54 + (float) Math.sin(a + 0.3) * 27);
            P.close();
            fillOnly(c, 0xFFFFB74D);
        }
        fc(c, 50, 54, 4, 0xFFFFF3D0);
    }

    private static final float[] GRAPES = {-44, -26, -15, -30, 15, -30, 44, -26, -30, 2, 0, 0, 30, 2, -15, 30, 15, 30, 0, 58};

    private static void grape(Canvas c) {
        int g = 0xFF8E24AA;
        ln(c, 0, -56, 8, -84, 7, BROWN_D);
        leaf(c, 8, -66, 56, -86, 15, GREEN);
        for (int i = 0; i < GRAPES.length; i += 2) {
            circ(c, GRAPES[i], GRAPES[i + 1] + 4, 21, g);
            fc(c, GRAPES[i] - 7, GRAPES[i + 1] - 4, 4, 0x99FFFFFF);
        }
    }

    private static void lemon(Canvas c) {
        c.save();
        c.rotate(-14);
        P.reset();
        R.set(-70, -46, 62, 42);
        P.addOval(R, Path.Direction.CW);
        P.addCircle(-72, -2, 12, Path.Direction.CW);
        P.addCircle(64, -2, 12, Path.Direction.CW);
        c.translate(-8, -14);
        fillP(c, 0xFFFFEE58);
        fo(c, -44, -32, -12, -18, 0x80FFFFFF);
        leaf(c, -4, -44, 34, -70, 11, GREEN);
        c.restore();
        // 一片柠檬
        circ(c, 46, 54, 34, 0xFFFFEE58);
        fc(c, 46, 54, 27, 0xFFFFF9C4);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            thin(c, 46, 54, 46 + (float) Math.cos(a) * 26, 54 + (float) Math.sin(a) * 26, 3, 0xFFFFEE58);
        }
    }

    private static void tomato(Canvas c) {
        P.reset();
        R.set(-78, -48, 78, 76);
        P.addOval(R, Path.Direction.CW);
        fillP(c, TOMATO);
        arc(c, -50, -40, 10, 70, 110, 120, 4, 0xFFD84315);
        arc(c, -10, -40, 50, 70, 310, 120, 4, 0xFFD84315);
        fo(c, -56, -20, -30, 8, 0x80FFFFFF);
        // 绿色五角星蒂
        P.reset();
        for (int k = 0; k < 10; k++) {
            double a = Math.PI * k / 5 - Math.PI / 2;
            float rad = k % 2 == 0 ? 36 : 11;
            float px = (float) Math.cos(a) * rad, py = -46 + (float) Math.sin(a) * rad * 0.55f;
            if (k == 0) P.moveTo(px, py); else P.lineTo(px, py);
        }
        P.close();
        fillP(c, 0xFF43A047);
        ln(c, 0, -48, 4, -70, 7, 0xFF2E7D32);
    }

    private static void potato(Canvas c) {
        P.reset();
        P.moveTo(-84, 10);
        P.cubicTo(-90, -40, -40, -60, 0, -48);
        P.cubicTo(30, -40, 50, -64, 78, -36);
        P.cubicTo(98, -10, 84, 50, 40, 56);
        P.cubicTo(10, 60, -10, 74, -46, 62);
        P.cubicTo(-74, 54, -80, 34, -84, 10);
        P.close();
        fillP(c, 0xFFD7A86E);
        fo(c, -60, -30, -30, -14, 0x55FFFFFF);
        fo(c, -4, 34, 60, 54, 0x22000000);
        // 芽眼
        arc(c, -50, -6, -38, 4, 200, 140, 3, 0xFF8D6E63);
        arc(c, 10, -24, 22, -14, 200, 140, 3, 0xFF8D6E63);
        arc(c, 44, 12, 56, 22, 200, 140, 3, 0xFF8D6E63);
        arc(c, -16, 30, -4, 40, 200, 140, 3, 0xFF8D6E63);
        fc(c, -20, -10, 2.5f, 0xFF8D6E63);
        fc(c, 30, 30, 2.5f, 0xFF8D6E63);
        fc(c, 62, -20, 2.5f, 0xFF8D6E63);
        fc(c, -62, 30, 2.5f, 0xFF8D6E63);
    }

    /** vegetable：一堆蔬菜：白菜（后）、胡萝卜（斜）、西兰花（前）。 */
    private static void vegetable(Canvas c) {
        // 白菜
        oval(c, -92, -60, -8, 60, 0xFF9CCC65);
        oval(c, -80, -76, -20, 30, 0xFFC5E1A5);
        thin(c, -50, 40, -50, -50, 5, 0xFFF1F8E9);
        thin(c, -50, 0, -68, -26, 4, 0xFFF1F8E9);
        thin(c, -50, 0, -32, -26, 4, 0xFFF1F8E9);
        // 胡萝卜
        c.save();
        c.translate(46, -6);
        c.rotate(28);
        leaf(c, 0, -46, -26, -90, 10, GREEN);
        leaf(c, 0, -46, 0, -96, 10, GREEN_D);
        leaf(c, 0, -46, 26, -90, 10, GREEN);
        P.reset();
        P.moveTo(-24, -48); P.quadTo(0, -60, 24, -48); P.lineTo(4, 66); P.lineTo(-4, 66); P.close();
        fillP(c, 0xFFFF7043);
        thin(c, -16, -16, -4, -12, 4, 0xFFD84315);
        thin(c, 6, 6, 16, 10, 4, 0xFFD84315);
        thin(c, -8, 30, 2, 34, 4, 0xFFD84315);
        c.restore();
        // 西兰花
        c.save();
        c.translate(-14, 30);
        c.scale(0.68f, 0.68f);
        rr(c, -20, 10, 20, 82, 10, 0xFF9CCC65);
        circ(c, -42, -2, 32, 0xFF2E7D32);
        circ(c, 42, -2, 32, 0xFF2E7D32);
        circ(c, -16, -40, 36, 0xFF388E3C);
        circ(c, 22, -38, 36, 0xFF43A047);
        circ(c, 0, -6, 34, 0xFF43A047);
        fc(c, -24, -52, 5, 0xFF81C784); fc(c, 14, -20, 5, 0xFF81C784); fc(c, 34, -52, 5, 0xFF81C784); fc(c, -42, -8, 5, 0xFF81C784);
        c.restore();
    }

    // =====================================================================
    // 食物
    // =====================================================================
    private static void iceCream(Canvas c) {
        tri(c, -44, 0, 44, 0, 0, 96, 0xFFFFB74D);
        thin(c, -28, 8, 18, 60, 4, 0xFFE08A1E);
        thin(c, 28, 8, -18, 60, 4, 0xFFE08A1E);
        thin(c, -6, 8, 26, 40, 4, 0xFFE08A1E);
        thin(c, 6, 8, -26, 40, 4, 0xFFE08A1E);
        circ(c, 0, -14, 46, 0xFFF48FB1);
        // 化开的边
        fc(c, -30, 22, 12, 0xFFF48FB1);
        fc(c, 4, 26, 11, 0xFFF48FB1);
        fc(c, 32, 20, 10, 0xFFF48FB1);
        circ(c, 0, -58, 36, 0xFFFFF3E0);
        fc(c, -14, -64, 3, 0xFF4FC3F7); fc(c, 12, -50, 3, 0xFFFFEB3B); fc(c, 18, -72, 3, 0xFF81C784); fc(c, -4, -46, 3, 0xFFFF7043);
        circ(c, 0, -94, 11, 0xFFD32F2F);
        ln(c, 2, -104, 10, -116, 3, GREEN_D);
    }

    private static void candy(Canvas c) {
        c.save();
        c.rotate(-16);
        P.reset();
        P.moveTo(-36, 0); P.lineTo(-92, -38); P.quadTo(-80, 0, -92, 38); P.close();
        fillP(c, 0xFFFF80AB);
        P.reset();
        P.moveTo(36, 0); P.lineTo(92, -38); P.quadTo(80, 0, 92, 38); P.close();
        fillP(c, 0xFFFF80AB);
        thin(c, -60, -12, -80, -24, 3, 0xFFF06292);
        thin(c, -60, 12, -80, 24, 3, 0xFFF06292);
        thin(c, 60, -12, 80, -24, 3, 0xFFF06292);
        thin(c, 60, 12, 80, 24, 3, 0xFFF06292);
        circ(c, 0, 0, 44, 0xFFFF4081);
        arc(c, -30, -30, 30, 30, 200, 100, 8, WHITE);
        arc(c, -30, -30, 30, 30, 20, 100, 8, WHITE);
        arc(c, -16, -16, 16, 16, 110, 100, 6, WHITE);
        c.restore();
    }

    /** cake：生日蛋糕，粉色糖霜往下滴，三根蜡烛在燃。 */
    private static void cake(Canvas c) {
        plate(c, 76, 90);
        rr(c, -70, -6, 70, 72, 12, 0xFFFFE0B2);
        fr(c, -70, 30, 70, 40, 0, 0xFFF48FB1);
        // 顶层糖霜 + 滴落
        P.reset();
        P.moveTo(-72, -8);
        P.lineTo(72, -8);
        P.lineTo(72, 10);
        P.quadTo(64, 24, 56, 10);
        P.quadTo(46, 30, 36, 10);
        P.quadTo(24, 20, 12, 10);
        P.quadTo(0, 30, -12, 10);
        P.quadTo(-24, 22, -36, 10);
        P.quadTo(-46, 28, -56, 10);
        P.quadTo(-64, 22, -72, 10);
        P.close();
        fillP(c, 0xFFF06292);
        fc(c, -40, 54, 3, 0xFF4FC3F7); fc(c, 0, 58, 3, 0xFFFFEB3B); fc(c, 40, 54, 3, 0xFF81C784);
        fc(c, -20, 52, 3, 0xFFFF7043); fc(c, 22, 60, 3, 0xFF9575CD);
        // 蜡烛
        for (int i = -1; i <= 1; i++) {
            float x = i * 34;
            rr(c, x - 6, -50, x + 6, -6, 3, i == 0 ? 0xFF4FC3F7 : 0xFFFFEB3B);
            thin(c, x - 6, -40, x + 6, -34, 3, WHITE);
            thin(c, x - 6, -26, x + 6, -20, 3, WHITE);
            thin(c, x, -50, x, -56, 2.5f, INK);
            P.reset();
            P.moveTo(x, -80);
            P.quadTo(x + 10, -64, x, -56);
            P.quadTo(x - 10, -64, x, -80);
            P.close();
            fillP(c, 0xFFFFA726);
            fo(c, x - 3, -68, x + 3, -59, 0xFFFFF59D);
        }
    }

    private static void bread(Canvas c) {
        P.reset();
        P.moveTo(-60, 74); P.lineTo(-60, 0);
        P.cubicTo(-98, -4, -92, -82, -36, -78);
        P.cubicTo(-12, -98, 12, -98, 36, -78);
        P.cubicTo(92, -82, 98, -4, 60, 0);
        P.lineTo(60, 74);
        P.close();
        fillP(c, CRUST);
        c.save();
        c.translate(0, 6);
        c.scale(0.8f, 0.82f);
        fillOnly(c, 0xFFFFE9C4);
        c.restore();
        fc(c, -22, -20, 3, 0xFFE8C791); fc(c, 18, 6, 3, 0xFFE8C791); fc(c, -10, 34, 3, 0xFFE8C791); fc(c, 28, -32, 3, 0xFFE8C791);
        fc(c, 30, 40, 3, 0xFFE8C791); fc(c, -34, 14, 3, 0xFFE8C791);
    }

    /** rice：一碗堆得冒尖的白米饭（不放筷子、不放勺子，和面条、汤分开）。 */
    private static void rice(Canvas c) {
        P.reset();
        P.moveTo(-76, 6);
        P.cubicTo(-76, -50, -40, -78, 0, -78);
        P.cubicTo(40, -78, 76, -50, 76, 6);
        P.close();
        fillP(c, WHITE);
        for (int i = 0; i < 16; i++) {
            float x = -54 + (i % 6) * 21 + (i / 6) * 7, y = -54 + (i / 6) * 20 + (i % 2) * 6;
            c.save();
            c.rotate((i * 37) % 80 - 40, x, y);
            fo(c, x - 6, y - 3, x + 6, y + 3, 0xFFE0E0E0);
            c.restore();
        }
        fo(c, -40, -64, -16, -50, 0xCCFFFFFF);
        bowl(c, 0, 84, 76, BOWL_BLUE);
        // 碗上的花纹
        fc(c, -40, 34, 6, 0xFFE8EAF6);
        fc(c, 0, 44, 6, 0xFFE8EAF6);
        fc(c, 40, 34, 6, 0xFFE8EAF6);
    }

    /** noodles：一碗面，筷子夹起一把面条。 */
    private static void noodles(Canvas c) {
        oval(c, -78, -20, 78, 12, 0xFFFFCC80);
        // 碗里的面
        for (int i = 0; i < 4; i++) {
            float y = -12 + i * 5;
            P.reset();
            P.moveTo(-66, y);
            P.quadTo(-50, y - 8, -34, y); P.quadTo(-18, y + 8, -2, y); P.quadTo(14, y - 8, 30, y); P.quadTo(46, y + 8, 62, y);
            F.setStyle(Paint.Style.STROKE); F.setStrokeWidth(4); F.setColor(0xFFFFE082); c.drawPath(P, F); F.setStyle(Paint.Style.FILL);
        }
        // 夹起来的面条
        for (int k = 0; k < 4; k++) {
            float x = -18 + k * 9;
            P.reset();
            P.moveTo(x, -6);
            P.cubicTo(x + 14, -30, x - 14, -46, x + 6, -74);
            strokeP(c, 6, 0xFFFFE082);
        }
        // 筷子
        ln(c, -40, -66, 74, -96, 6, 0xFFD7A86E);
        ln(c, -40, -80, 76, -84, 6, 0xFFD7A86E);
        bowl(c, 0, 86, 74, 0xFFEF5350);
        // 碗上的花纹
        thin(c, -50, 30, -30, 30, 4, WHITE);
        thin(c, -10, 40, 10, 40, 4, WHITE);
        thin(c, 30, 30, 50, 30, 4, WHITE);
        fc(c, -36, -4, 8, 0xFF66BB6A);
        oval(c, 24, -12, 50, 2, WHITE);
        fc(c, 37, -5, 4, 0xFFFFB300);
    }

    /** soup：宽口汤碗，橙色的汤，勺子，冒热气。 */
    private static void soup(Canvas c) {
        oval(c, -90, -24, 90, 26, 0xFFFFF8E1);
        fo(c, -80, -16, 80, 18, 0xFFFFB74D);
        fc(c, -46, -2, 7, 0xFF66BB6A);
        fc(c, -18, 8, 6, 0xFFFF7043);
        fc(c, 18, -6, 6, 0xFFFF7043);
        fc(c, 46, 6, 7, 0xFF66BB6A);
        fc(c, -2, -8, 5, 0xFFFFF59D);
        fo(c, -62, -10, -22, -4, 0x66FFFFFF);
        // 勺子
        ln(c, 36, 0, 84, -72, 8, 0xFFCFD8DC);
        oval(c, 18, -8, 50, 10, 0xFFCFD8DC);
        bowl(c, 1, 90, 64, 0xFF26A69A);
        fc(c, -46, 38, 5, 0xFFE0F2F1);
        fc(c, 0, 50, 5, 0xFFE0F2F1);
        fc(c, 46, 38, 5, 0xFFE0F2F1);
        steam(c, -16, -30, 26);
    }

    private static void egg(Canvas c) {
        // 整个蛋
        P.reset();
        P.moveTo(-44, -76);
        P.cubicTo(-16, -76, -2, -18, -2, 6);
        P.cubicTo(-2, 32, -20, 46, -44, 46);
        P.cubicTo(-68, 46, -86, 32, -86, 6);
        P.cubicTo(-86, -18, -72, -76, -44, -76);
        P.close();
        fillP(c, 0xFFFFF3E0);
        fo(c, -68, -50, -52, -20, 0x99FFFFFF);
        fc(c, -24, 0, 2.5f, 0xFFE0C9A6);
        fc(c, -52, 20, 2.5f, 0xFFE0C9A6);
        // 剥开的半个
        oval(c, -6, 6, 88, 76, WHITE);
        circ(c, 41, 40, 22, 0xFFFFC107);
        fo(c, 30, 30, 40, 38, 0x80FFFFFF);
    }

    /** chicken：盘子里一只烤鸡（两条鸡腿翘着、白色骨头），是吃的鸡。 */
    private static void chicken(Canvas c) {
        plate(c, 60, 92);
        // 鸡腿（后面两条，骨头翘起来）
        ln(c, -40, 0, -70, -50, 12, 0xFFFFF3E0);
        circ(c, -76, -56, 8, 0xFFFFF3E0);
        circ(c, -66, -62, 8, 0xFFFFF3E0);
        ln(c, 40, 0, 70, -50, 12, 0xFFFFF3E0);
        circ(c, 76, -56, 8, 0xFFFFF3E0);
        circ(c, 66, -62, 8, 0xFFFFF3E0);
        oval(c, -62, -32, -18, 20, 0xFFD2793A);
        oval(c, 18, -32, 62, 20, 0xFFD2793A);
        // 身子
        oval(c, -66, -24, 66, 62, 0xFFE0904A);
        arc(c, -50, -14, 50, 50, 200, 140, 5, 0xFFF4B475);
        fo(c, -40, -12, -14, 0, 0x66FFFFFF);
        // 配菜
        leaf(c, -84, 56, -56, 40, 8, GREEN);
        leaf(c, 84, 56, 56, 40, 8, GREEN);
        fc(c, 68, 62, 7, 0xFFEF5350);
    }

    private static void fish(Canvas c) {
        tri(c, -54, 0, -96, -40, -96, 40, 0xFF42A5F5);
        tri(c, -18, -38, 24, -40, -6, -70, 0xFF42A5F5);
        tri(c, -4, 34, 22, 38, 0, 58, 0xFF42A5F5);
        oval(c, -74, -46, 74, 46, 0xFF90CAF9);
        fo(c, -44, 12, 60, 38, 0xFFE3F2FD);
        // 鳞片
        arc(c, -30, -24, -6, 0, 300, 120, 3, 0xFF64B5F6);
        arc(c, -10, -30, 14, -6, 300, 120, 3, 0xFF64B5F6);
        arc(c, -20, -6, 4, 18, 300, 120, 3, 0xFF64B5F6);
        arc(c, 0, -12, 24, 12, 300, 120, 3, 0xFF64B5F6);
        arc(c, 20, -40, 50, 40, 110, 140, 4, 0xFF42A5F5);
        eye(c, 46, -12, 12);
        arc(c, 54, 8, 70, 20, 30, 120, 3.5f, INK);
        fc(c, 94, -40, 6, 0xAAB3E5FC);
        fc(c, 84, -60, 4, 0xAAB3E5FC);
    }
}
