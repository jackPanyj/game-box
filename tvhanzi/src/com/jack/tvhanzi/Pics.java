package com.jack.tvhanzi;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 80 个字和它们的原创小图（全部用代码画）。
 * 坐标系：中心 (0,0)，范围 -100..100，y 向下。调用方负责平移和缩放。
 * 第 1～20 个字是宝宝模式用的。
 */
final class Pics {
    static final String CH = "日月山水火木人口大小上下鱼鸟花云雨田手目一二三四五六七八九十耳足牙心头女子笑哭吃马牛羊虫猫狗兔飞走坐米果草竹禾瓜豆土石星天风雪电门车伞书笔球灯杯衣家红白中左右开";
    static final String[] PY = {
            "rì", "yuè", "shān", "shuǐ", "huǒ", "mù", "rén", "kǒu", "dà", "xiǎo",
            "shàng", "xià", "yú", "niǎo", "huā", "yún", "yǔ", "tián", "shǒu", "mù",
            "yī", "èr", "sān", "sì", "wǔ", "liù", "qī", "bā", "jiǔ", "shí",
            "ěr", "zú", "yá", "xīn", "tóu", "nǚ", "zǐ", "xiào", "kū", "chī",
            "mǎ", "niú", "yáng", "chóng", "māo", "gǒu", "tù", "fēi", "zǒu", "zuò",
            "mǐ", "guǒ", "cǎo", "zhú", "hé", "guā", "dòu", "tǔ", "shí", "xīng",
            "tiān", "fēng", "xuě", "diàn", "mén", "chē", "sǎn", "shū", "bǐ", "qiú",
            "dēng", "bēi", "yī", "jiā", "hóng", "bái", "zhōng", "zuǒ", "yòu", "kāi",
    };
    /** 声调 1～4，用来放“声调哔声”。 */
    static final int[] TONE = {
            4, 4, 1, 3, 3, 4, 2, 3, 4, 3,
            4, 4, 2, 3, 1, 2, 3, 2, 3, 4,
            1, 4, 1, 4, 3, 4, 1, 1, 3, 2,
            3, 2, 2, 1, 2, 3, 3, 4, 1, 1,
            3, 2, 2, 2, 1, 3, 4, 1, 3, 4,
            3, 3, 3, 2, 2, 1, 4, 3, 2, 1,
            1, 1, 3, 4, 2, 1, 3, 1, 3, 2,
            1, 1, 1, 1, 2, 2, 1, 3, 4, 1,
    };
    static final int COUNT = 80;

    static String ch(int i) { return CH.substring(i, i + 1); }

    private static final int SKIN = Color.rgb(255, 204, 160), SKIN_D = Color.rgb(230, 160, 120);
    private static final int DARK = Color.rgb(62, 39, 35), WHITE = Color.WHITE;
    private static final int RED = Color.rgb(239, 83, 80), RED_D = Color.rgb(198, 40, 40);
    private static final int ORANGE = Color.rgb(255, 152, 0), YELLOW = Color.rgb(255, 213, 79), YELLOW_D = Color.rgb(255, 179, 0);
    private static final int GREEN = Color.rgb(102, 187, 106), GREEN_D = Color.rgb(56, 142, 60), GREEN_L = Color.rgb(174, 213, 129);
    private static final int BLUE = Color.rgb(66, 165, 245), BLUE_D = Color.rgb(30, 136, 229), BLUE_L = Color.rgb(179, 229, 252);
    private static final int BROWN = Color.rgb(141, 110, 99), BROWN_D = Color.rgb(93, 64, 55), GREY = Color.rgb(176, 190, 197);
    private static final int PINK = Color.rgb(244, 143, 177), PURPLE = Color.rgb(171, 71, 188);

    // 数字 1～10 的点阵排法
    private static final float[][] DOTS = {
            {0, 0},
            {-40, 0, 40, 0},
            {-60, 0, 0, 0, 60, 0},
            {-35, -35, 35, -35, -35, 35, 35, 35},
            {-45, -45, 45, -45, 0, 0, -45, 45, 45, 45},
            {-60, -35, 0, -35, 60, -35, -60, 35, 0, 35, 60, 35},
            {-66, -35, -22, -35, 22, -35, 66, -35, -44, 35, 0, 35, 44, 35},
            {-66, -35, -22, -35, 22, -35, 66, -35, -66, 35, -22, 35, 22, 35, 66, 35},
            {-55, -55, 0, -55, 55, -55, -55, 0, 0, 0, 55, 0, -55, 55, 0, 55, 55, 55},
            {-72, -32, -36, -32, 0, -32, 36, -32, 72, -32, -72, 32, -36, 32, 0, 32, 36, 32, 72, 32},
    };
    private static final int[] DOT_COL = {RED, ORANGE, YELLOW_D, GREEN, BLUE, PURPLE, PINK, Color.rgb(38, 166, 154), Color.rgb(255, 112, 67), Color.rgb(92, 107, 192)};

    private static final float[] CLOUD = {-46, 10, 32, -6, -10, 44, 40, 8, 30, 4, 22, 44, -60, 26, 24};
    private static final float[] WOOL = {-50, -6, 30, -18, -24, 32, 18, -24, 32, 46, -4, 28, -30, 26, 30, 10, 28, 32, 40, 22, 26};
    private static final int[] PINWHEEL = {RED, YELLOW_D, GREEN, BLUE}, BALL = {RED, YELLOW, BLUE, WHITE, GREEN, ORANGE}, RINGS = {RED, WHITE, RED, WHITE};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), path2 = new Path();
    private final RectF r = new RectF();
    private Canvas cv;
    private float time;

    Pics() {
        st.setStyle(Paint.Style.STROKE);
        st.setStrokeCap(Paint.Cap.ROUND);
        st.setStrokeJoin(Paint.Join.ROUND);
    }

    void draw(Canvas c, int i, float t) {
        cv = c; time = t;
        switch (i) {
            case 0: sun(); break;
            case 1: moon(); break;
            case 2: mountain(); break;
            case 3: water(); break;
            case 4: fire(); break;
            case 5: tree(); break;
            case 6: person(); break;
            case 7: mouth(); break;
            case 8: big(); break;
            case 9: small(); break;
            case 10: up(); break;
            case 11: down(); break;
            case 12: fish(); break;
            case 13: bird(); break;
            case 14: flower(); break;
            case 15: cloud(0, 0, 1, BLUE_L, WHITE); break;
            case 16: rain(); break;
            case 17: field(); break;
            case 18: hand(); break;
            case 19: eye(); break;
            case 20: case 21: case 22: case 23: case 24: case 25: case 26: case 27: case 28: case 29: dots(i - 19); break;
            case 30: ear(); break;
            case 31: foot(); break;
            case 32: tooth(); break;
            case 33: heart(); break;
            case 34: head(); break;
            case 35: girl(); break;
            case 36: child(); break;
            case 37: face(0, 0, 72, 0); break;
            case 38: face(0, 0, 72, 1); break;
            case 39: eat(); break;
            case 40: horse(); break;
            case 41: cow(); break;
            case 42: sheep(); break;
            case 43: bug(); break;
            case 44: cat(); break;
            case 45: dog(); break;
            case 46: rabbit(); break;
            case 47: plane(); break;
            case 48: walk(); break;
            case 49: chair(); break;
            case 50: rice(); break;
            case 51: apple(0, 0, 1); break;
            case 52: grass(); break;
            case 53: bamboo(); break;
            case 54: grain(); break;
            case 55: melon(); break;
            case 56: bean(); break;
            case 57: soil(); break;
            case 58: stone(); break;
            case 59: bigStar(); break;
            case 60: sky(); break;
            case 61: wind(); break;
            case 62: snow(); break;
            case 63: bolt(); break;
            case 64: door(); break;
            case 65: car(); break;
            case 66: umbrella(); break;
            case 67: book(); break;
            case 68: pencil(); break;
            case 69: ball(); break;
            case 70: bulb(); break;
            case 71: cup(); break;
            case 72: shirt(); break;
            case 73: house(); break;
            case 74: paint(RED, RED_D); break;
            case 75: paint(WHITE, GREY); break;
            case 76: target(); break;
            case 77: arrow(-1, GREEN, GREEN_D); break;
            case 78: arrow(1, BLUE, BLUE_D); break;
            default: openDoor(); break;
        }
        p.setAlpha(255);
    }

    // ------------------------------------------------------------ 小工具

    private void circle(float x, float y, float rad, int col) { p.setColor(col); cv.drawCircle(x, y, rad, p); }
    private void oval(float l, float t, float rr, float b, int col) { p.setColor(col); r.set(l, t, rr, b); cv.drawOval(r, p); }
    private void rrect(float l, float t, float rr, float b, float rad, int col) { p.setColor(col); r.set(l, t, rr, b); cv.drawRoundRect(r, rad, rad, p); }
    private void rect(float l, float t, float rr, float b, int col) { p.setColor(col); cv.drawRect(l, t, rr, b, p); }
    private void line(float x1, float y1, float x2, float y2, float w, int col) { st.setColor(col); st.setStrokeWidth(w); cv.drawLine(x1, y1, x2, y2, st); }
    private void arcS(float l, float t, float rr, float b, float a0, float sw, float w, int col) {
        st.setColor(col); st.setStrokeWidth(w); r.set(l, t, rr, b); cv.drawArc(r, a0, sw, false, st);
    }
    private void tri(float x1, float y1, float x2, float y2, float x3, float y3, int col) {
        path.reset(); path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.close();
        p.setColor(col); cv.drawPath(path, p);
    }
    private void poly(int col, float... xy) {
        path.reset(); path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close(); p.setColor(col); cv.drawPath(path, p);
    }
    private void eyes(float x, float y, float sep, float rad) {
        circle(x - sep, y, rad, DARK); circle(x + sep, y, rad, DARK);
        circle(x - sep + rad * 0.35f, y - rad * 0.35f, rad * 0.35f, WHITE); circle(x + sep + rad * 0.35f, y - rad * 0.35f, rad * 0.35f, WHITE);
    }
    private void starPath(float cx, float cy, float rad) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? rad : rad * 0.45f;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
    }
    private float wave(float speed, float ph) { return (float) Math.sin(time * speed + ph); }

    // ------------------------------------------------------------ 图

    private void sun() {
        cv.save();
        cv.rotate(time * 18);
        for (int k = 0; k < 8; k++) { cv.save(); cv.rotate(k * 45); line(0, -64, 0, -90, 12, ORANGE); cv.restore(); }
        cv.restore();
        circle(0, 0, 56, YELLOW_D);
        circle(0, 0, 49, YELLOW);
        eyes(0, -10, 17, 6);
        arcS(-20, -8, 20, 24, 20, 140, 5, DARK);
        circle(-30, 10, 7, Color.rgb(255, 171, 145)); circle(30, 10, 7, Color.rgb(255, 171, 145));
    }

    private void moon() {
        path.reset(); path.addCircle(-5, 0, 66, Path.Direction.CW);
        path2.reset(); path2.addCircle(30, -20, 58, Path.Direction.CW);
        path.op(path2, Path.Op.DIFFERENCE);
        p.setColor(YELLOW); cv.drawPath(path, p);
        circle(-40, 0, 5, DARK);
        arcS(-46, 14, -24, 34, 200, 120, 4, DARK);
        float k = 1 + 0.25f * wave(4, 0);
        starPath(55, -55, 14 * k); p.setColor(YELLOW_D); cv.drawPath(path, p);
        starPath(70, 30, 9 * (2 - k)); cv.drawPath(path, p);
    }

    private void mountain() {
        tri(-100, 80, -48, -20, 8, 80, GREEN_D);
        tri(-10, 80, 52, -10, 100, 80, GREEN_D);
        tri(-48, 80, 8, -84, 62, 80, GREEN);
        tri(8, -84, -9, -55, 25, -55, WHITE);
        rect(-100, 76, 100, 90, BROWN);
    }

    private void water() {
        circle(0, -40, 26, BLUE);
        tri(0, -92, -24, -48, 24, -48, BLUE);
        circle(-8, -46, 7, Color.argb(160, 255, 255, 255));
        st.setColor(BLUE_D); st.setStrokeWidth(9);
        for (int row = 0; row < 3; row++) {
            float y = 15 + row * 28;
            path.reset();
            for (int x = -90; x <= 90; x += 10) {
                float yy = y + 8 * (float) Math.sin(x / 16f + time * 3 + row);
                if (x == -90) path.moveTo(x, yy); else path.lineTo(x, yy);
            }
            cv.drawPath(path, st);
        }
    }

    private void flame(float k, int col, float sway) {
        float base = 72;
        path.reset();
        path.moveTo(-42 * k, base - 52 * k);
        path.quadTo(-30 * k, base - 110 * k, sway, base - 165 * k);
        path.quadTo(30 * k, base - 110 * k, 42 * k, base - 52 * k);
        path.close();
        p.setColor(col); cv.drawPath(path, p);
        cv.drawCircle(0, base - 44 * k, 44 * k, p);
    }

    private void fire() {
        cv.save(); cv.rotate(18, 0, 80); rrect(-60, 70, 60, 86, 8, BROWN_D); cv.restore();
        cv.save(); cv.rotate(-18, 0, 80); rrect(-60, 70, 60, 86, 8, BROWN); cv.restore();
        flame(1, RED, 10 * wave(6, 0));
        flame(0.72f, ORANGE, 8 * wave(7, 1));
        flame(0.45f, YELLOW, 6 * wave(8, 2));
    }

    private void tree() {
        rect(-14, 0, 14, 82, BROWN);
        line(-14, 80, -32, 90, 8, BROWN); line(14, 80, 32, 90, 8, BROWN);
        circle(0, -34, 50, GREEN);
        circle(-40, -6, 34, GREEN);
        circle(40, -6, 34, GREEN);
        circle(-14, -50, 16, GREEN_L);
    }

    private void person() {
        line(-10, 25, -32, 88, 12, BLUE_D);
        line(10, 25, 32, 88, 12, BLUE_D);
        rrect(-24, -34, 24, 34, 16, RED);
        line(-20, -24, -50, 14, 10, SKIN_D);
        line(20, -24, 50, 14, 10, SKIN_D);
        circle(0, -60, 24, SKIN);
        arcS(-24, -86, 24, -40, 180, 180, 10, BROWN_D);
        eyes(0, -60, 9, 3.5f);
    }

    private void mouth() {
        oval(-82, -48, 82, 48, RED);
        oval(-64, -30, 64, 34, RED_D);
        rrect(-48, -32, 48, -12, 6, WHITE);
        oval(-32, 4, 32, 34, PINK);
    }

    private void big() {
        line(-10, 16, -62, 86, 12, BLUE_D);
        line(10, 16, 62, 86, 12, BLUE_D);
        line(-16, -26, -88, -46, 11, SKIN_D);
        line(16, -26, 88, -46, 11, SKIN_D);
        rrect(-22, -38, 22, 22, 14, ORANGE);
        circle(0, -62, 22, SKIN);
        eyes(0, -64, 8, 3.5f);
        arcS(-9, -62, 9, -50, 20, 140, 3, DARK);
    }

    private void small() {
        line(0, -84, 0, 84, 9, GREEN);
        circle(-58, 30, 12, BROWN); circle(58, 30, 12, BROWN);
        float y = -10 + 14 * wave(2, 0);
        circle(0, y - 26, 11, DARK);
        circle(0, y, 24, RED);
        line(0, y - 22, 0, y + 22, 3, DARK);
        circle(-10, y - 4, 4.5f, DARK); circle(10, y + 6, 4.5f, DARK); circle(-8, y + 12, 3.5f, DARK); circle(9, y - 10, 3.5f, DARK);
    }

    private void up() {
        rect(-85, 58, 85, 72, BROWN);
        float b = Math.abs(wave(2.4f, 0));
        circle(20, 34 - 70 * b, 22, RED);
        line(-55, 40, -55, -60, 10, GREEN_D);
        tri(-55, -86, -74, -54, -36, -54, GREEN_D);
    }

    private void down() {
        rect(-85, -72, 85, -58, BROWN);
        float b = Math.abs(wave(2.4f, 0));
        line(20, -58, 20, -10 + 50 * b, 3, GREY);
        circle(20, 2 + 50 * b, 20, RED);
        line(-55, -40, -55, 60, 10, BLUE_D);
        tri(-55, 86, -74, 54, -36, 54, BLUE_D);
    }

    private void fish() {
        cv.save(); cv.rotate(12 * wave(5, 0), 40, 0);
        tri(36, 0, 88, -38, 88, 38, Color.rgb(245, 124, 0));
        cv.restore();
        oval(-68, -40, 52, 40, ORANGE);
        tri(-14, -34, 6, -62, 26, -32, Color.rgb(245, 124, 0));
        circle(-36, -8, 11, WHITE); circle(-38, -8, 6, DARK);
        arcS(-60, 4, -40, 20, 300, 100, 3, DARK);
        circle(-80, -40, 6, BLUE_L); circle(-90, -62, 4, BLUE_L);
    }

    private void bird() {
        tri(-44, 14, -88, -12, -82, 30, BLUE_D);
        circle(-2, 16, 46, BLUE);
        circle(26, -30, 30, BLUE);
        tri(52, -38, 80, -28, 52, -20, ORANGE);
        circle(34, -36, 6, DARK);
        cv.save(); cv.rotate(-20 + 18 * wave(8, 0), 0, 10);
        oval(-42, -4, 14, 34, BLUE_D);
        cv.restore();
        line(-8, 60, -12, 86, 5, ORANGE); line(10, 60, 14, 86, 5, ORANGE);
    }

    private void flower() {
        line(0, -10, 0, 92, 8, GREEN_D);
        cv.save(); cv.rotate(-35, 0, 50); oval(0, 40, 50, 62, GREEN); cv.restore();
        cv.save(); cv.translate(0, -34); cv.rotate(time * 15);
        for (int k = 0; k < 6; k++) {
            double a = k * Math.PI / 3;
            circle((float) Math.cos(a) * 32, (float) Math.sin(a) * 32, 24, PINK);
        }
        cv.restore();
        circle(0, -34, 20, YELLOW);
    }

    private void cloud(float x, float y, float k, int out, int in) {
        float[] cs = CLOUD;
        for (int pass = 0; pass < 2; pass++) {
            int col = pass == 0 ? out : in;
            float grow = pass == 0 ? 6 : 0;
            for (int i = 0; i < cs.length; i += 3) circle(x + cs[i] * k, y + cs[i + 1] * k, (cs[i + 2] + grow) * k, col);
            rrect(x - 72 * k - grow, y + 6 * k - grow, x + 72 * k + grow, y + 48 * k + grow, 22 * k, col);
        }
    }

    private void rain() {
        for (int k = 0; k < 6; k++) {
            float x = -62 + k * 25, y = ((time * 110 + k * 37) % 70) + 10;
            int a = (int) (255 * (1 - (y - 10) / 70f));
            p.setColor(BLUE);
            p.setAlpha(a);
            cv.drawCircle(x, y + 10, 7, p);
            path.reset(); path.moveTo(x, y - 6); path.lineTo(x - 6.5f, y + 8); path.lineTo(x + 6.5f, y + 8); path.close();
            cv.drawPath(path, p);
            p.setAlpha(255);
        }
        cloud(0, -50, 1, Color.rgb(120, 144, 156), Color.rgb(176, 190, 197));
    }

    private void field() {
        rrect(-84, -84, 84, 84, 12, GREEN);
        line(0, -84, 0, 84, 12, BROWN);
        line(-84, 0, 84, 0, 12, BROWN);
        for (int i = 0; i < 4; i++) {
            float cx = i % 2 == 0 ? -42 : 42, cy = i < 2 ? -42 : 42;
            for (int k = -1; k <= 1; k++) { line(cx + k * 20, cy + 12, cx + k * 20 + 6 * wave(2, k), cy - 10, 5, GREEN_D); }
        }
    }

    private void hand() {
        int sk = Color.rgb(255, 190, 140);
        rrect(-44, -12, 44, 76, 34, sk);
        float wig = 4 * wave(4, 0);
        rrect(-42, -78 + wig, -22, 0, 10, sk);
        rrect(-19, -92, 1, 0, 10, sk);
        rrect(4, -88 - wig, 24, 0, 10, sk);
        rrect(27, -72, 45, 0, 9, sk);
        cv.save(); cv.rotate(-40, -40, 30); rrect(-62, 0, -40, 50, 10, sk); cv.restore();
        arcS(-20, 20, 20, 50, 20, 140, 4, SKIN_D);
    }

    private void eye() {
        float blink = (time % 3.2f) > 3.05f ? 0.15f : 1f;
        cv.save(); cv.scale(1, blink);
        path.reset(); path.moveTo(-92, 0); path.quadTo(0, -78, 92, 0); path.quadTo(0, 78, -92, 0); path.close();
        p.setColor(WHITE); cv.drawPath(path, p);
        st.setColor(DARK); st.setStrokeWidth(6); cv.drawPath(path, st);
        circle(0, 0, 32, Color.rgb(121, 85, 72));
        circle(0, 0, 15, DARK);
        circle(9, -9, 6, WHITE);
        cv.restore();
        for (int k = -2; k <= 2; k++) line(k * 26, -38 * blink, k * 32, -58 * blink - 2, 5, DARK);
    }

    private void dots(int n) {
        float[] d = DOTS[n - 1];
        float rad = n <= 3 ? 26 : n <= 9 ? 21 : 16;
        int col = DOT_COL[n - 1];
        for (int i = 0; i < d.length; i += 2) {
            float bob = 4 * wave(4, i);
            circle(d[i], d[i + 1] + bob, rad, col);
            circle(d[i] - rad * 0.3f, d[i + 1] + bob - rad * 0.3f, rad * 0.3f, Color.argb(150, 255, 255, 255));
        }
    }

    private void ear() {
        oval(-48, -84, 48, 84, SKIN);
        oval(-26, -58, 26, 50, Color.rgb(255, 183, 140));
        arcS(-14, -40, 20, 30, 180, 220, 7, SKIN_D);
        circle(8, 62, 18, SKIN);
    }

    private void foot() {
        int sk = Color.rgb(255, 190, 140);
        oval(-36, -28, 36, 88, sk);
        circle(-30, -48, 11, sk); circle(-11, -60, 12, sk); circle(9, -62, 12, sk); circle(27, -54, 11, sk); circle(40, -38, 9, sk);
    }

    private void tooth() {
        int g = Color.rgb(207, 216, 220);
        for (int pass = 0; pass < 2; pass++) {
            int col = pass == 0 ? g : WHITE;
            float e = pass == 0 ? 5 : 0;
            rrect(-52 - e, -72 - e, 52 + e, 22 + e, 38, col);
            oval(-52 - e, -4, -4 + e, 84 + e, col);
            oval(4 - e, -4, 52 + e, 84 + e, col);
        }
        eyes(0, -30, 18, 6);
        arcS(-16, -24, 16, 0, 20, 140, 4, DARK);
        float k = 0.6f + 0.4f * Math.abs(wave(3, 0));
        starPath(64, -64, 16 * k); p.setColor(YELLOW_D); cv.drawPath(path, p);
    }

    private void heartPath(float k) {
        path.reset();
        path.moveTo(0, 72 * k);
        path.cubicTo(-112 * k, 0, -62 * k, -92 * k, 0, -40 * k);
        path.cubicTo(62 * k, -92 * k, 112 * k, 0, 0, 72 * k);
        path.close();
    }

    private void heart() {
        float k = 1 + 0.06f * Math.max(0, wave(5, 0));
        heartPath(k);
        p.setColor(RED); cv.drawPath(path, p);
        oval(-50 * k, -40 * k, -26 * k, -18 * k, Color.argb(130, 255, 255, 255));
    }

    private void head() {
        circle(-62, 4, 14, SKIN); circle(62, 4, 14, SKIN);
        circle(0, 6, 62, SKIN);
        path.reset(); path.addCircle(0, 6, 64, Path.Direction.CW);
        path2.reset(); path2.addRect(-80, -26, 80, 90, Path.Direction.CW);
        path.op(path2, Path.Op.DIFFERENCE);
        p.setColor(BROWN_D); cv.drawPath(path, p);
        eyes(0, 4, 22, 7);
        arcS(-20, 10, 20, 36, 20, 140, 5, DARK);
        circle(-36, 22, 8, Color.rgb(255, 171, 145)); circle(36, 22, 8, Color.rgb(255, 171, 145));
    }

    private void girl() {
        line(-14, 60, -18, 90, 8, SKIN_D); line(14, 60, 18, 90, 8, SKIN_D);
        tri(0, -18, -52, 66, 52, 66, PINK);
        circle(-40, -52, 15, BROWN_D); circle(40, -52, 15, BROWN_D);
        circle(0, -46, 30, SKIN);
        arcS(-30, -78, 30, -20, 190, 160, 12, BROWN_D);
        eyes(0, -44, 11, 4);
        arcS(-9, -42, 9, -30, 20, 140, 3, DARK);
    }

    private void child() {
        oval(-38, -18, 38, 88, BLUE_L);
        arcS(-30, 10, 30, 70, 200, 140, 4, BLUE);
        line(-58, 2, 58, 2, 14, SKIN);
        circle(0, -46, 32, SKIN);
        arcS(-8, -86, 14, -66, 180, 200, 5, BROWN_D);
        eyes(0, -46, 11, 4);
        oval(-6, -32, 6, -24, PINK);
    }

    private void face(float x, float y, float rad, int mood) {
        circle(x, y, rad, YELLOW);
        float k = rad / 72f;
        if (mood == 1) {   // 哭：闭眼、嘴往下、眼泪往下流
            arcS(x - 36 * k, y - 22 * k, x - 10 * k, y - 4 * k, 200, 140, 5, DARK);
            arcS(x + 10 * k, y - 22 * k, x + 36 * k, y - 4 * k, 200, 140, 5, DARK);
            arcS(x - 22 * k, y + 24 * k, x + 22 * k, y + 52 * k, 200, 140, 5, DARK);
            float d = (time * 40) % 40;
            p.setColor(BLUE); p.setAlpha((int) (255 * (1 - d / 40)));
            cv.drawCircle(x - 24 * k, y + (6 + d) * k, 7 * k, p);
            cv.drawCircle(x + 24 * k, y + (6 + d) * k, 7 * k, p);
            p.setAlpha(255);
        } else if (mood == 2) {   // 张嘴吃东西
            eyes(x, y - 16 * k, 22 * k, 7 * k);
            float o = 0.6f + 0.4f * Math.abs(wave(5, 0));
            oval(x - 18 * k, y + 14 * k, x + 18 * k, y + (14 + 34 * o) * k, RED_D);
        } else {   // 笑
            arcS(x - 36 * k, y - 26 * k, x - 10 * k, y - 4 * k, 200, 140, 5, DARK);
            arcS(x + 10 * k, y - 26 * k, x + 36 * k, y - 4 * k, 200, 140, 5, DARK);
            path.reset();
            r.set(x - 36 * k, y - 10 * k, x + 36 * k, y + 50 * k);
            path.arcTo(r, 0, 180);
            path.close();
            p.setColor(RED_D); cv.drawPath(path, p);
            circle(x - 44 * k, y + 14 * k, 9 * k, Color.rgb(255, 138, 101));
            circle(x + 44 * k, y + 14 * k, 9 * k, Color.rgb(255, 138, 101));
        }
    }

    private void eat() {
        face(-24, 0, 58, 2);
        float b = 6 * wave(5, 1);
        apple(62 - b, 36, 0.45f);
    }

    private void horse() {
        line(-58, -6, -86, 34, 10, BROWN_D);
        rect(-50, 18, -38, 82, BROWN); rect(-26, 18, -14, 82, BROWN); rect(12, 18, 24, 82, BROWN); rect(30, 18, 42, 82, BROWN);
        rect(-50, 74, -38, 84, DARK); rect(-26, 74, -14, 84, DARK); rect(12, 74, 24, 84, DARK); rect(30, 74, 42, 84, DARK);
        rrect(-62, -22, 46, 32, 26, Color.rgb(188, 143, 98));
        poly(Color.rgb(188, 143, 98), 18, -8, 44, -66, 66, -56, 44, 4);
        rrect(42, -80, 94, -48, 15, Color.rgb(188, 143, 98));
        tri(50, -78, 56, -98, 64, -78, BROWN);
        line(36, -64, 18, -16, 9, BROWN_D);
        circle(70, -68, 4.5f, DARK);
        circle(88, -58, 3, BROWN_D);
    }

    private void cow() {
        tri(-44, -40, -70, -78, -30, -52, YELLOW_D); tri(44, -40, 70, -78, 30, -52, YELLOW_D);
        oval(-86, -40, -40, -14, GREY); oval(40, -40, 86, -14, GREY);
        rrect(-56, -58, 56, 66, 44, GREY);
        rrect(-52, -54, 52, 62, 42, WHITE);
        oval(-50, -50, -8, -8, DARK);
        oval(-40, 14, 40, 60, PINK);
        circle(-16, 36, 6, RED_D); circle(16, 36, 6, RED_D);
        eyes(0, -14, 22, 6);
    }

    private void sheep() {
        line(-40, 30, -40, 80, 9, DARK); line(-12, 30, -12, 82, 9, DARK); line(18, 30, 18, 82, 9, DARK); line(42, 30, 42, 80, 9, DARK);
        float[] cs = WOOL;
        for (int pass = 0; pass < 2; pass++) {
            int col = pass == 0 ? GREY : WHITE;
            float grow = pass == 0 ? 5 : 0;
            for (int i = 0; i < cs.length; i += 3) circle(cs[i], cs[i + 1], cs[i + 2] + grow, col);
        }
        oval(50, -44, 92, 6, DARK);
        oval(40, -40, 58, -26, DARK);
        circle(76, -24, 4, WHITE);
    }

    private void bug() {
        for (int k = 0; k < 4; k++) {
            float x = -66 + k * 34, y = 22 + 12 * wave(5, k * 0.9f);
            circle(x, y, 22, k % 2 == 0 ? GREEN : GREEN_L);
            line(x, y + 18, x, y + 32, 4, GREEN_D);
        }
        float hy = 4 + 12 * wave(5, 3.6f);
        circle(72, hy, 28, GREEN_D);
        line(66, hy - 24, 56, hy - 56, 4, GREEN_D); line(80, hy - 24, 92, hy - 54, 4, GREEN_D);
        circle(56, hy - 56, 6, RED); circle(92, hy - 54, 6, RED);
        circle(80, hy - 4, 7, WHITE); circle(82, hy - 4, 4, DARK);
        arcS(64, hy, 88, hy + 16, 20, 140, 3, DARK);
    }

    private void cat() {
        int fur = Color.rgb(255, 167, 38);
        tri(-56, -12, -44, -80, -6, -40, fur); tri(56, -12, 44, -80, 6, -40, fur);
        tri(-46, -26, -40, -64, -18, -40, PINK); tri(46, -26, 40, -64, 18, -40, PINK);
        circle(0, 14, 58, fur);
        line(-30, -30, -26, -12, 5, Color.rgb(239, 108, 0)); line(0, -40, 0, -18, 5, Color.rgb(239, 108, 0)); line(30, -30, 26, -12, 5, Color.rgb(239, 108, 0));
        eyes(0, 4, 24, 8);
        tri(-8, 24, 8, 24, 0, 34, PINK);
        arcS(-14, 28, 0, 42, 0, 180, 3, DARK); arcS(0, 28, 14, 42, 0, 180, 3, DARK);
        for (int sd = -1; sd <= 1; sd += 2) { line(sd * 22, 30, sd * 70, 22, 3, DARK); line(sd * 22, 38, sd * 70, 42, 3, DARK); }
    }

    private void dog() {
        int fur = Color.rgb(215, 170, 120);
        cv.save(); cv.rotate(8 * wave(3, 0), -50, -20); oval(-82, -34, -36, 48, BROWN); cv.restore();
        cv.save(); cv.rotate(-8 * wave(3, 0), 50, -20); oval(36, -34, 82, 48, BROWN); cv.restore();
        circle(0, 6, 56, fur);
        oval(-30, 14, 30, 58, Color.rgb(255, 236, 210));
        oval(-14, 12, 14, 30, DARK);
        eyes(0, -14, 22, 7);
        oval(-8, 44, 8, 66 + 4 * wave(6, 0), PINK);
    }

    private void rabbit() {
        float wig = 5 * wave(3, 0);
        cv.save(); cv.rotate(-8 + wig, -22, -20);
        rrect(-38, -96, -8, -14, 15, GREY); rrect(-35, -93, -11, -17, 12, WHITE); rrect(-28, -84, -18, -26, 5, PINK);
        cv.restore();
        cv.save(); cv.rotate(8 - wig, 22, -20);
        rrect(8, -96, 38, -14, 15, GREY); rrect(11, -93, 35, -17, 12, WHITE); rrect(18, -84, 28, -26, 5, PINK);
        cv.restore();
        circle(0, 26, 54, GREY);
        circle(0, 26, 51, WHITE);
        eyes(0, 14, 20, 7);
        tri(-7, 32, 7, 32, 0, 40, PINK);
        rrect(-8, 44, 8, 58, 3, WHITE);
        st.setColor(GREY); st.setStrokeWidth(2); cv.drawRect(-8, 44, 8, 58, st);
        circle(-34, 38, 8, Color.rgb(255, 205, 210)); circle(34, 38, 8, Color.rgb(255, 205, 210));
    }

    private void plane() {
        cv.save();
        cv.translate(0, 8 * wave(2, 0));
        cv.rotate(-12);
        poly(BLUE_D, -10, -6, 26, -6, -14, -76, -38, -76);
        poly(BLUE_D, -10, 6, 26, 6, -14, 76, -38, 76);
        tri(-84, -6, -60, -6, -88, -42, RED);
        rrect(-90, -14, 82, 14, 14, BLUE_L);
        circle(82, 0, 14, BLUE_L);
        for (int k = 0; k < 4; k++) circle(-36 + k * 24, -2, 5, BLUE);
        cv.restore();
    }

    private void walk() {
        cv.save(); cv.translate(-34, 34); cv.rotate(-10); cv.scale(0.5f, 0.5f);
        foot(); cv.restore();
        cv.save(); cv.translate(30, -36); cv.rotate(10); cv.scale(-0.5f, 0.5f);
        foot(); cv.restore();
        line(-80, 70, -60, 70, 5, GREY); line(-86, 50, -66, 50, 5, GREY);
    }

    private void chair() {
        rect(-48, 14, -36, 88, BROWN_D); rect(36, 14, 48, 88, BROWN_D);
        rrect(-52, -84, -34, 20, 6, BROWN);
        rrect(-56, -2, 56, 18, 6, BROWN);
        rrect(-46, -14, 50, 2, 8, RED);
        rrect(-48, -70, -38, -20, 4, Color.rgb(188, 143, 98));
    }

    private void rice() {
        line(20, -40, 80, -86, 6, BROWN); line(32, -34, 88, -76, 6, BROWN);
        oval(-66, -46, 66, 12, GREY);
        oval(-63, -43, 63, 9, WHITE);
        for (int k = 0; k < 7; k++) oval(-46 + k * 14, -30 + (k % 3) * 8, -38 + k * 14, -24 + (k % 3) * 8, Color.rgb(224, 224, 224));
        path.reset(); r.set(-78, -40, 78, 92); path.arcTo(r, 0, 180); path.close();
        p.setColor(BLUE); cv.drawPath(path, p);
        line(-60, 30, 60, 30, 5, BLUE_L);
    }

    private void apple(float x, float y, float k) {
        line(x, y - 38 * k, x + 6 * k, y - 62 * k, 7 * k, BROWN_D);
        cv.save(); cv.rotate(-30, x + 8 * k, y - 50 * k); oval(x + 8 * k, y - 62 * k, x + 44 * k, y - 44 * k, GREEN); cv.restore();
        circle(x - 20 * k, y + 8 * k, 44 * k, RED);
        circle(x + 20 * k, y + 8 * k, 44 * k, RED);
        oval(x - 44 * k, y - 18 * k, x - 24 * k, y + 10 * k, Color.argb(140, 255, 255, 255));
    }

    private void grass() {
        for (int k = 0; k < 7; k++) {
            float x = -78 + k * 26, hgt = 90 + (k % 3) * 30, sway = 8 * wave(2.5f, k);
            tri(x - 12, 80, x + 12, 80, x + sway + (k % 2 == 0 ? -10 : 10), 80 - hgt, k % 2 == 0 ? GREEN : GREEN_D);
        }
        rect(-90, 78, 90, 90, BROWN);
    }

    private void bamboo() {
        for (int k = 0; k < 2; k++) {
            float x = k == 0 ? -26 : 30, top = k == 0 ? -92 : -70;
            rrect(x - 14, top, x + 14, 90, 8, GREEN);
            for (float y = top + 40; y < 90; y += 42) line(x - 15, y, x + 15, y, 5, GREEN_D);
        }
        cv.save(); cv.rotate(-30, -12, -40); oval(-12, -50, 40, -34, GREEN_D); cv.restore();
        cv.save(); cv.rotate(28, 44, -10); oval(44, -18, 92, -2, GREEN_D); cv.restore();
        cv.save(); cv.rotate(20, -40, 10); oval(-90, 0, -40, 16, GREEN_D); cv.restore();
    }

    private void grain() {
        float sway = 4 * wave(2, 0);
        st.setColor(GREEN_D); st.setStrokeWidth(7);
        path.reset(); path.moveTo(0, 90); path.quadTo(0, -40, 50 + sway, -40); cv.drawPath(path, st);
        cv.save(); cv.rotate(-30, 0, 40); oval(-56, 30, 0, 44, GREEN); cv.restore();
        cv.save(); cv.rotate(30, 0, 60); oval(0, 52, 56, 66, GREEN); cv.restore();
        for (int k = 0; k < 7; k++) {
            float t = k / 6f;
            float x = 20 + t * 40 + sway, y = -46 + t * t * 90;
            oval(x - 12, y - 8, x + 4, y + 8, YELLOW_D);
            oval(x - 2, y - 2, x + 14, y + 14, YELLOW_D);
        }
    }

    private void melon() {
        oval(-84, -54, 84, 54, GREEN_D);
        for (int k = -1; k <= 1; k++) { arcS(k * 30 - 30, -54, k * 30 + 30, 54, 270, 180, 6, Color.rgb(27, 94, 32)); }
        oval(-60, -40, -20, -20, Color.argb(90, 255, 255, 255));
        line(80, -20, 92, -40, 6, BROWN);
    }

    private void bean() {
        cv.save(); cv.rotate(-15);
        oval(-88, -34, 88, 34, GREEN_D);
        oval(-82, -26, 82, 26, GREEN);
        for (int k = 0; k < 4; k++) {
            float x = -51 + k * 34, b = 2 * wave(4, k);
            circle(x, b, 17, GREEN_L);
            circle(x - 5, b - 5, 5, Color.argb(160, 255, 255, 255));
        }
        line(84, -6, 100, -22, 6, GREEN_D);
        cv.restore();
    }

    private void soil() {
        path.reset(); r.set(-92, 10, 92, 130); path.arcTo(r, 180, 180); path.close();
        p.setColor(BROWN); cv.drawPath(path, p);
        circle(-40, 52, 6, BROWN_D); circle(30, 44, 5, BROWN_D); circle(52, 62, 6, BROWN_D);
        float g = 0.85f + 0.15f * wave(2, 0);
        line(0, 14, 0, 14 - 60 * g, 7, GREEN_D);
        cv.save(); cv.rotate(-30, 0, 14 - 50 * g); oval(-46, 4 - 60 * g, 0, 24 - 60 * g, GREEN); cv.restore();
        cv.save(); cv.rotate(30, 0, 14 - 50 * g); oval(0, 4 - 60 * g, 46, 24 - 60 * g, GREEN); cv.restore();
    }

    private void stone() {
        oval(-86, 4, 26, 82, Color.rgb(144, 164, 174));
        oval(-14, -14, 88, 78, GREY);
        oval(-44, -62, 30, 14, Color.rgb(120, 144, 156));
        oval(-30, -50, -4, -34, Color.argb(110, 255, 255, 255));
        oval(10, 0, 40, 16, Color.argb(110, 255, 255, 255));
    }

    private void bigStar() {
        float k = 1 + 0.07f * wave(4, 0);
        starPath(0, 6, 92 * k);
        p.setColor(YELLOW_D); cv.drawPath(path, p);
        starPath(0, 6, 80 * k);
        p.setColor(YELLOW); cv.drawPath(path, p);
        eyes(0, 4, 16, 6);
        arcS(-12, 8, 12, 26, 20, 140, 4, DARK);
    }

    private void sky() {
        rrect(-88, -88, 88, 88, 26, Color.rgb(129, 212, 250));
        circle(46, -46, 20, YELLOW);
        cloud(-18 + 10 * wave(1, 0), 10, 0.6f, WHITE, WHITE);
        float b = 6 * wave(3, 0);
        arcS(-70, -60 + b, -50, -44 + b, 200, 140, 4, DARK); arcS(-50, -60 + b, -30, -44 + b, 200, 140, 4, DARK);
        rect(-88, 60, 88, 88, GREEN);
        rrect(-88, 60, 88, 88, 0, GREEN);
    }

    private void wind() {
        st.setColor(BLUE_L); st.setStrokeWidth(7);
        for (int k = 0; k < 3; k++) {
            float off = (time * 60 + k * 30) % 60;
            float y = -60 + k * 40;
            path.reset(); path.moveTo(-96 + off * 0.5f, y); path.quadTo(-40, y - 16, 0 + off * 0.5f, y);
            cv.drawPath(path, st);
        }
        line(30, 0, 30, 92, 7, BROWN);
        cv.save(); cv.translate(30, 0); cv.rotate(time * 160);
        int[] cols = PINWHEEL;
        for (int k = 0; k < 4; k++) { cv.save(); cv.rotate(k * 90); tri(0, 0, 0, -56, 40, -30, cols[k]); cv.restore(); }
        circle(0, 0, 7, WHITE);
        cv.restore();
    }

    private void snow() {
        cv.save(); cv.rotate(time * 12);
        for (int k = 0; k < 6; k++) {
            cv.save(); cv.rotate(k * 60);
            line(0, 0, 0, -84, 9, BLUE);
            line(0, -48, -20, -66, 7, BLUE); line(0, -48, 20, -66, 7, BLUE);
            line(0, -24, -14, -36, 6, BLUE); line(0, -24, 14, -36, 6, BLUE);
            cv.restore();
        }
        circle(0, 0, 12, BLUE_L);
        cv.restore();
    }

    private void bolt() {
        boolean flash = (time % 1.4f) < 0.12f;
        if (flash) circle(0, 0, 90, Color.argb(70, 255, 235, 59));
        poly(YELLOW_D, 22, -92, -52, 10, -6, 10, -26, 92, 52, -18, 6, -18);
        poly(YELLOW, 16, -78, -40, 4, 0, 4, -14, 70, 40, -12, 0, -12);
    }

    private void door() {
        rrect(-62, -92, 62, 92, 8, BROWN_D);
        rrect(-52, -82, 52, 92, 6, Color.rgb(188, 143, 98));
        st.setColor(BROWN); st.setStrokeWidth(5);
        r.set(-38, -66, 38, -10); cv.drawRoundRect(r, 6, 6, st);
        r.set(-38, 6, 38, 74); cv.drawRoundRect(r, 6, 6, st);
        circle(34, 0, 8, YELLOW_D);
    }

    private void car() {
        rrect(-46, -54, 42, -4, 18, RED);
        rrect(-38, -46, -6, -12, 8, BLUE_L);
        rrect(2, -46, 32, -12, 8, BLUE_L);
        rrect(-88, -14, 88, 36, 16, RED);
        circle(80, 4, 7, YELLOW);
        for (int sd = -1; sd <= 1; sd += 2) {
            float x = sd * 50;
            circle(x, 38, 22, DARK);
            circle(x, 38, 10, GREY);
            cv.save(); cv.rotate(time * 200, x, 38); line(x - 8, 38, x + 8, 38, 3, DARK); cv.restore();
        }
    }

    private void umbrella() {
        st.setColor(DARK); st.setStrokeWidth(7);
        path.reset(); path.moveTo(0, -10); path.lineTo(0, 70); path.quadTo(0, 88, -16, 88); path.quadTo(-30, 88, -30, 74);
        cv.drawPath(path, st);
        cv.save(); cv.rotate(6 * wave(1.6f, 0), 0, 80);
        path.reset(); r.set(-90, -80, 90, 30); path.arcTo(r, 180, 180); path.close();
        p.setColor(PURPLE); cv.drawPath(path, p);
        path.reset(); r.set(-30, -80, 30, 30); path.arcTo(r, 180, 180); path.close();
        p.setColor(PINK); cv.drawPath(path, p);
        line(0, -80, 0, -96, 6, DARK);
        cv.restore();
    }

    private void book() {
        rrect(-92, -56, 92, 70, 10, BLUE_D);
        poly(WHITE, 0, -46, -84, -60, -84, 56, 0, 66);
        poly(Color.rgb(250, 250, 250), 0, -46, 84, -60, 84, 56, 0, 66);
        line(0, -46, 0, 66, 4, GREY);
        for (int k = 0; k < 4; k++) {
            float y = -30 + k * 22;
            line(-70, y - 3, -14, y + 1, 4, GREY);
            line(14, y + 1, 70, y - 3, 4, GREY);
        }
    }

    private void pencil() {
        cv.save(); cv.rotate(-35 + 4 * wave(2, 0));
        rrect(-92, -15, -70, 15, 6, PINK);
        rect(-74, -15, -60, 15, GREY);
        rect(-60, -15, 50, 15, YELLOW);
        rect(-60, -15, 50, -5, YELLOW_D);
        tri(50, -15, 50, 15, 88, 0, Color.rgb(255, 224, 178));
        tri(74, -6, 74, 6, 88, 0, DARK);
        cv.restore();
    }

    private void ball() {
        float bounce = Math.abs(wave(3, 0)) * 16;
        cv.save(); cv.translate(0, -bounce); cv.rotate(time * 40);
        int[] cols = BALL;
        r.set(-68, -68, 68, 68);
        for (int k = 0; k < 6; k++) { p.setColor(cols[k]); cv.drawArc(r, k * 60, 60, true, p); }
        circle(0, 0, 14, WHITE);
        cv.restore();
        oval(-46, -46 - bounce, -22, -24 - bounce, Color.argb(120, 255, 255, 255));
    }

    private void bulb() {
        float g = 0.5f + 0.5f * Math.abs(wave(2, 0));
        circle(0, -20, 76, Color.argb((int) (70 * g), 255, 235, 59));
        circle(0, -22, 50, YELLOW);
        rect(-24, 22, 24, 40, YELLOW);
        rrect(-26, 40, 26, 80, 6, GREY);
        line(-26, 54, 26, 54, 4, Color.rgb(120, 144, 156)); line(-26, 68, 26, 68, 4, Color.rgb(120, 144, 156));
        st.setColor(ORANGE); st.setStrokeWidth(4);
        path.reset(); path.moveTo(-14, 28); path.lineTo(-10, -20); path.lineTo(0, -8); path.lineTo(10, -20); path.lineTo(14, 28); cv.drawPath(path, st);
        circle(-18, -40, 9, Color.argb(160, 255, 255, 255));
    }

    private void cup() {
        st.setColor(GREY); st.setStrokeWidth(5);
        for (int k = 0; k < 3; k++) {
            float x = -26 + k * 22, a = (time * 0.8f + k * 0.33f) % 1;
            st.setAlpha((int) (255 * (1 - a)));
            path.reset(); path.moveTo(x, -40 - a * 30);
            path.quadTo(x - 10, -55 - a * 30, x, -70 - a * 30);
            path.quadTo(x + 10, -85 - a * 30, x, -100 - a * 30 + 10);
            cv.drawPath(path, st);
        }
        st.setAlpha(255);
        arcS(22, -10, 74, 50, 270, 180, 12, Color.rgb(0, 137, 123));
        rrect(-56, -32, 44, 76, 14, Color.rgb(38, 166, 154));
        heartPath(0.22f);
        cv.save(); cv.translate(-6, 22); p.setColor(WHITE); cv.drawPath(path, p); cv.restore();
    }

    private void shirt() {
        poly(ORANGE, -30, -72, 30, -72, 84, -40, 62, -6, 40, -22, 40, 84, -40, 84, -40, -22, -62, -6, -84, -40);
        path.reset(); r.set(-26, -90, 26, -50); path.arcTo(r, 0, 180); path.close();
        p.setColor(Color.rgb(239, 108, 0)); cv.drawPath(path, p);
        starPath(0, 20, 22); p.setColor(YELLOW); cv.drawPath(path, p);
    }

    private void house() {
        rect(38, -78, 58, -30, BROWN_D);
        rect(-62, -14, 62, 82, Color.rgb(255, 224, 130));
        tri(-84, -8, 0, -86, 84, -8, RED);
        rrect(-20, 26, 20, 82, 6, BROWN);
        circle(12, 56, 3.5f, YELLOW_D);
        rect(28, 6, 54, 32, BLUE_L); line(41, 6, 41, 32, 3, WHITE); line(28, 19, 54, 19, 3, WHITE);
        rect(-54, 6, -28, 32, BLUE_L); line(-41, 6, -41, 32, 3, WHITE); line(-54, 19, -28, 19, 3, WHITE);
        float sm = (time * 0.7f) % 1;
        circle(48, -90 - sm * 30, 8 + sm * 8, Color.argb((int) (160 * (1 - sm)), 200, 200, 200));
    }

    private void paint(int col, int edge) {
        for (int pass = 0; pass < 2; pass++) {
            int c = pass == 0 ? edge : col;
            float e = pass == 0 ? 4 : 0;
            circle(-10, -14, 54 + e, c);
            circle(42, -46, 16 + e, c);
            circle(-58, -54, 12 + e, c);
            circle(50, 14, 22 + e, c);
            rrect(-34 - e, 10, -16 + e, 52 + e, 9, c);
        }
        cv.save(); cv.rotate(-30, 40, 70);
        rrect(-10, 58, 90, 82, 6, edge);
        rrect(-6, 61, 86, 79, 5, col);
        tri(90, 58, 90, 82, 108, 70, edge);
        cv.restore();
    }

    private void target() {
        int[] cols = RINGS;
        for (int k = 0; k < 4; k++) circle(0, 0, 84 - k * 20, cols[k]);
        circle(0, 0, 14, RED_D);
        float d = 6 * Math.max(0, wave(3, 0));
        line(0, -96 - d, 0, 96 + d, 8, DARK);
    }

    private void arrow(int dir, int col, int dark) {
        float off = dir * 12 * (float) Math.sin(time * 3);
        cv.save(); cv.translate(off, 0); cv.scale(dir, 1);
        poly(dark, 90, 0, 24, -66, 24, -28, -84, -28, -84, 28, 24, 28, 24, 66);
        poly(col, 80, 0, 30, -52, 30, -20, -76, -20, -76, 20, 30, 20, 30, 52);
        cv.restore();
    }

    private void openDoor() {
        rrect(-62, -92, 62, 92, 8, BROWN_D);
        rect(-52, -82, 52, 92, Color.rgb(255, 241, 118));
        float sw = 0.75f + 0.25f * wave(1.5f, 0);
        poly(Color.rgb(188, 143, 98), -52, -82, -52 + 70 * (1 - sw) + 30, -66, -52 + 70 * (1 - sw) + 30, 76, -52, 92);
        circle(-52 + 70 * (1 - sw) + 22, 4, 6, YELLOW_D);
        for (int k = 0; k < 3; k++) line(20, -40 + k * 40, 44, -50 + k * 40, 4, Color.argb(160, 255, 193, 7));
    }
}
