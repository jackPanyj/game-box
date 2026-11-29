package com.jack.covergen;

import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/** 封面第 C 组：弹珠台、点球、投篮、运动会、宠物、农场、餐厅、蛋糕、水族箱、换装、房间、钢琴、架子鼓。 */
final class CoversC {

    // ───────────────────────── 局部坐标画法 ─────────────────────────
    // at(x, y, 缩放, 旋转) 定一个局部坐标系（原点放在虚拟坐标 (x, y)），之后 L 里按局部坐标建路径，
    // fill() 变换成像素后交给 Kit.shape，所以描边粗细永远和 Kit 的物件一致。

    private static Kit K;
    private static final Matrix M = new Matrix();
    private static final ArrayList<Matrix> STACK = new ArrayList<>();
    private static float SC = 1;
    private static final ArrayList<Float> SSTACK = new ArrayList<>();
    private static final Path L = new Path(), T = new Path(), U = new Path();
    private static final Paint Q = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF R = new RectF();
    private static final float[] PT = new float[4];

    private static void begin(Kit k) { K = k; at(0, 0, 1, 0); STACK.clear(); SSTACK.clear(); }

    private static void at(float x, float y, float sc, float rot) {
        M.reset(); M.postScale(K.s * sc, K.s * sc); M.postRotate(rot); M.postTranslate(K.X(x), K.Y(y)); SC = sc;
    }

    private static void push() { STACK.add(new Matrix(M)); SSTACK.add(SC); }
    private static void pop() { M.set(STACK.remove(STACK.size() - 1)); SC = SSTACK.remove(SSTACK.size() - 1); }
    private static void rot(float deg, float px, float py) { M.preRotate(deg, px, py); }
    private static void move(float dx, float dy) { M.preTranslate(dx, dy); }

    private static Path lp() { L.reset(); return L; }
    private static void fill(int col) { T.set(L); T.transform(M); K.shape(T, col); }
    private static void flat(int col) {
        T.set(L); T.transform(M);
        Q.setShader(null); Q.setStyle(Paint.Style.FILL); Q.setColor(col);
        K.c.drawPath(T, Q);
    }
    private static void outline() {
        T.set(L); T.transform(M);
        Q.setShader(null); Q.setStyle(Paint.Style.STROKE); Q.setStrokeWidth(5 * K.s); Q.setStrokeJoin(Paint.Join.ROUND);
        Q.setStrokeCap(Paint.Cap.ROUND); Q.setColor(Toon.OUTLINE);
        K.c.drawPath(T, Q);
        Q.setStyle(Paint.Style.FILL);
    }
    private static void strokeL(float w, int col) {
        T.set(L); T.transform(M);
        Q.setShader(null); Q.setStyle(Paint.Style.STROKE); Q.setStrokeWidth(w * K.s); Q.setStrokeJoin(Paint.Join.ROUND);
        Q.setStrokeCap(Paint.Cap.ROUND); Q.setColor(col);
        K.c.drawPath(T, Q);
        Q.setStyle(Paint.Style.FILL);
    }
    private static void clip() { T.set(L); T.transform(M); K.c.save(); K.c.clipPath(T); }
    private static void unclip() { K.c.restore(); }

    private static void oval(float cx, float cy, float rx, float ry, int col) {
        lp(); R.set(cx - rx, cy - ry, cx + rx, cy + ry); L.addOval(R, Path.Direction.CW); fill(col);
    }
    private static void ovalF(float cx, float cy, float rx, float ry, int col) {
        lp(); R.set(cx - rx, cy - ry, cx + rx, cy + ry); L.addOval(R, Path.Direction.CW); flat(col);
    }
    private static void rr(float l, float t, float r, float b, float rad, int col) {
        lp(); R.set(l, t, r, b); L.addRoundRect(R, rad, rad, Path.Direction.CW); fill(col);
    }
    private static void rrF(float l, float t, float r, float b, float rad, int col) {
        lp(); R.set(l, t, r, b); L.addRoundRect(R, rad, rad, Path.Direction.CW); flat(col);
    }
    private static void poly(int col, float... xy) {
        lp(); L.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) L.lineTo(xy[i], xy[i + 1]);
        L.close(); fill(col);
    }
    private static void polyF(int col, float... xy) {
        lp(); L.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) L.lineTo(xy[i], xy[i + 1]);
        L.close(); flat(col);
    }

    /** 带描边的粗线（局部坐标，w 是内芯宽度）。 */
    private static void stick(float x1, float y1, float x2, float y2, float w, int col) {
        PT[0] = x1; PT[1] = y1; PT[2] = x2; PT[3] = y2; M.mapPoints(PT);
        Q.setShader(null); Q.setStyle(Paint.Style.STROKE); Q.setStrokeCap(Paint.Cap.ROUND);
        Q.setStrokeWidth((w * SC + 10) * K.s); Q.setColor(Toon.OUTLINE);
        K.c.drawLine(PT[0], PT[1], PT[2], PT[3], Q);
        Q.setStrokeWidth(w * SC * K.s); Q.setColor(col);
        K.c.drawLine(PT[0], PT[1], PT[2], PT[3], Q);
        Q.setStyle(Paint.Style.FILL);
    }

    /** 不描边的线。 */
    private static void lineF(float x1, float y1, float x2, float y2, float w, int col) {
        PT[0] = x1; PT[1] = y1; PT[2] = x2; PT[3] = y2; M.mapPoints(PT);
        Q.setShader(null); Q.setStyle(Paint.Style.STROKE); Q.setStrokeCap(Paint.Cap.ROUND);
        Q.setStrokeWidth(w * SC * K.s); Q.setColor(col);
        K.c.drawLine(PT[0], PT[1], PT[2], PT[3], Q);
        Q.setStyle(Paint.Style.FILL);
    }

    /** 白色小高光（局部坐标）。 */
    private static void hi(float x, float y, float len) {
        PT[0] = x; PT[1] = y; M.mapPoints(PT);
        float l = len * SC * K.s;
        Q.setShader(null); Q.setStyle(Paint.Style.STROKE); Q.setStrokeCap(Paint.Cap.ROUND); Q.setStrokeWidth(4.5f * K.s);
        Q.setColor(Color.argb(190, 255, 255, 255));
        R.set(PT[0] - l, PT[1] - l, PT[0] + l, PT[1] + l);
        K.c.drawArc(R, 200, 70, false, Q);
        Q.setStyle(Paint.Style.FILL);
    }

    private static void heartPath(float cx, float cy, float sz) {
        lp();
        L.moveTo(cx, cy + sz * 0.9f);
        L.cubicTo(cx - sz * 1.7f, cy - sz * 0.15f, cx - sz * 0.7f, cy - sz * 1.35f, cx, cy - sz * 0.45f);
        L.cubicTo(cx + sz * 0.7f, cy - sz * 1.35f, cx + sz * 1.7f, cy - sz * 0.15f, cx, cy + sz * 0.9f);
        L.close();
    }
    private static void heart(float cx, float cy, float sz, int col) { heartPath(cx, cy, sz); fill(col); hi(cx - sz * 0.6f, cy - sz * 0.35f, sz * 0.3f); }

    /** 八分音符（局部坐标，sz≈符头半宽）。 */
    private static void note(float x, float y, float sz, int col) {
        lp();
        R.set(x - sz, y - sz * 0.75f, x + sz, y + sz * 0.75f);
        L.addOval(R, Path.Direction.CW);
        U.reset();
        U.addRect(x + sz * 0.62f, y - sz * 3.6f, x + sz * 1.0f, y, Path.Direction.CW);
        L.op(U, Path.Op.UNION);
        U.reset();
        U.moveTo(x + sz * 0.62f, y - sz * 3.6f);
        U.quadTo(x + sz * 1.3f, y - sz * 3.0f, x + sz * 2.0f, y - sz * 2.4f);
        U.quadTo(x + sz * 1.9f, y - sz * 1.8f, x + sz * 1.6f, y - sz * 1.5f);
        U.quadTo(x + sz * 1.5f, y - sz * 2.3f, x + sz * 0.62f, y - sz * 2.5f);
        U.close();
        L.op(U, Path.Op.UNION);
        fill(col);
        hi(x - sz * 0.3f, y - sz * 0.2f, sz * 0.35f);
    }

    /** 足球。 */
    private static void soccer(float x, float y, float r) {
        oval(x, y, r, r, 0xFFFFFFFF);
        lp(); R.set(x - r, y - r, x + r, y + r); L.addOval(R, Path.Direction.CW); clip();
        int dk = 0xFF33302E;
        pent(x + r * 0.05f, y + r * 0.05f, r * 0.36f, 0, dk);
        for (int i = 0; i < 5; i++) {
            double a = Math.toRadians(-90 + i * 72 + 36);
            pent(x + (float) Math.cos(a) * r * 1.0f, y + (float) Math.sin(a) * r * 1.0f, r * 0.34f, 36, dk);
        }
        unclip();
        lp(); R.set(x - r, y - r, x + r, y + r); L.addOval(R, Path.Direction.CW); outline();
        hi(x - r * 0.38f, y - r * 0.42f, r * 0.3f);
    }
    private static void pent(float x, float y, float r, float off, int col) {
        lp();
        for (int i = 0; i < 5; i++) {
            double a = Math.toRadians(-90 + off + i * 72);
            float px = x + (float) Math.cos(a) * r, py = y + (float) Math.sin(a) * r;
            if (i == 0) L.moveTo(px, py); else L.lineTo(px, py);
        }
        L.close(); flat(col);
    }

    /** 篮球。 */
    private static void basketball(float x, float y, float r) {
        oval(x, y, r, r, 0xFFFF8A2B);
        lp(); R.set(x - r, y - r, x + r, y + r); L.addOval(R, Path.Direction.CW); clip();
        lp(); L.moveTo(x - r, y); L.lineTo(x + r, y); L.moveTo(x, y - r); L.lineTo(x, y + r);
        L.moveTo(x - r * 0.7f, y - r * 0.75f); L.quadTo(x - r * 0.15f, y, x - r * 0.7f, y + r * 0.75f);
        L.moveTo(x + r * 0.7f, y - r * 0.75f); L.quadTo(x + r * 0.15f, y, x + r * 0.7f, y + r * 0.75f);
        strokeL(4.5f, Toon.OUTLINE);
        unclip();
        hi(x - r * 0.4f, y - r * 0.42f, r * 0.3f);
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** 透明的大光束（舞台灯、水下光）。 */
    private static void beam(float x0, float y0, float w0, float x1, float y1, float w1, int col) {
        polyF(col, x0 - w0, y0, x0 + w0, y0, x1 + w1, y1, x1 - w1, y1);
    }

    // ───────────────────────── 封面 ─────────────────────────

    static void register(List<Cover> out) {

        // 弹珠台：戴黄帽子的紫衣小朋友欢呼，右边是台面、弹跳柱、挡板和飞过来的银色钢珠
        out.add(new Cover() {
            public String id() { return "tvpinball"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFF1F2466, 0xFF4A2F96);
                k.blob(240, 160, 230, 0x18FFFFFF);
                for (int i = 0; i < 14; i++) {
                    float x = (i * 397) % 1600, y = 60 + (i * 211) % 420;
                    k.spark(x, y, 6 + (i % 3) * 4, 0x99FFFFFF);
                }
                // 台面（青色，带一圈霓虹边）
                at(0, 0, 1, 0);
                rr(800, 90, 1700, 1000, 150, 0xFF27A9B5);
                rrF(850, 140, 1700, 1000, 120, 0xFF1F93A3);
                lp(); R.set(870, 160, 1720, 1020); L.addRoundRect(R, 110, 110, Path.Direction.CW); strokeL(8, 0x88FFFFFF);
                // 弹跳柱
                bumper(1060, 270, 86, 0xFFEF5350);
                bumper(1350, 230, 72, 0xFFFFCA28);
                bumper(1230, 440, 62, 0xFF66BB6A);
                // 三角弹弓
                poly(0xFFFF6FA0, 880, 540, 880, 700, 990, 745);
                poly(0xFFFF6FA0, 1600, 540, 1600, 700, 1490, 745);
                // 两块挡板（黄色）
                flipper(920, 750, 20);
                flipper(1560, 750, 160);
                // 银色钢珠 + 速度线
                k.speed(1150, 560, 3, 0x88FFFFFF);
                at(0, 0, 1, 0);
                oval(1240, 620, 60, 60, 0xFFE3E8EE);
                ovalF(1255, 640, 40, 36, 0x22000000);
                ovalF(1218, 598, 20, 14, 0xCCFFFFFF);
                hi(1216, 600, 24);
                k.spark(1320, 560, 24, 0xFFFFFFFF);
                k.spark(1460, 400, 16, 0xFFFFF59D);
                // 小朋友
                Toon kid = new Toon();
                kid.shirt = 0xFF7E57C2; kid.pants = 0xFF37474F; kid.hat = Toon.HAT_CAP; kid.hatColor = 0xFFFFCA28; kid.shorts = true;
                kid.rebuild();
                kid.pose = Toon.HAPPY; kid.face = 1;
                Kit.warm(kid, 0.7f);
                k.toon(kid, 430, 840, 580);
                k.star(180, 300, 34, 0xFFFFD54F);
                k.star(700, 170, 24, 0xFFFF8FB3);
            }
        });

        // 点球大战：小熊起脚射门，足球飞向球门上角，企鹅门将扑错方向
        out.add(new Cover() {
            public String id() { return "tvpenalty"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFF6EC6FF, 0xFFB9E5FF);
                // 看台
                at(0, 0, 1, 0);
                rrF(-20, 150, 1620, 420, 0, 0xFF3F51B5);
                int[] fan = {0xFFEF5350, 0xFFFFCA28, 0xFF66BB6A, 0xFFFFFFFF, 0xFFAB47BC, 0xFF29B6F6, 0xFFFF8A65};
                for (int row = 0; row < 4; row++)
                    for (int i = 0; i < 34; i++) {
                        float x = 20 + i * 48 + (row % 2) * 24, y = 180 + row * 58;
                        ovalF(x, y, 15, 15, fan[(i * 3 + row * 5) % fan.length]);
                    }
                rrF(-20, 400, 1620, 440, 0, 0xFF283593);
                // 草地
                rrF(-20, 430, 1620, 920, 0, 0xFF5DBB46);
                for (int i = 0; i < 9; i++) if (i % 2 == 0) polyF(0xFF6CC852, i * 200 - 100, 430, i * 200 + 100, 430, i * 260 - 40, 920, i * 260 - 300, 920);
                // 球门：网
                rrF(930, 210, 1640, 640, 0, 0x33FFFFFF);
                for (int i = 0; i < 18; i++) lineF(950 + i * 40, 220, 950 + i * 40, 640, 4, 0xAAFFFFFF);
                for (int j = 0; j < 11; j++) lineF(930, 240 + j * 40, 1640, 240 + j * 40, 4, 0xAAFFFFFF);
                // 门柱
                rr(905, 190, 945, 650, 18, 0xFFFFFFFF);
                rr(905, 190, 1660, 230, 18, 0xFFFFFFFF);
                // 球门线
                rrF(780, 640, 1640, 652, 6, 0xEEFFFFFF);
                // 企鹅门将：往右下扑
                Critter peng = Critter.chick();
                peng.body = 0xFF37474F; peng.belly = 0xFFFFFFFF; peng.ears = Critter.EAR_NONE; peng.accent = 0xFFFF9800;
                peng.rebuild();
                peng.pose = Toon.JUMP; peng.face = 1; peng.mood = Toon.WOW; peng.shadow = false;
                Kit.warm(peng, 0.5f);
                k.shadow(1340, 640, 120, 16);
                k.c.save();
                k.c.rotate(28, k.X(1330), k.Y(500));
                k.critter(peng, 1330, 610, 380);
                k.c.restore();
                // 足球飞向左上角
                k.speed(1000, 300, 3, 0xCCFFFFFF);
                at(0, 0, 1, 0);
                soccer(1060, 300, 58);
                k.spark(1150, 250, 24, 0xFFFFFFFF);
                // 小熊射门
                Critter bear = Critter.bear();
                bear.pose = Toon.HAPPY; bear.lookFront = true; bear.mood = Toon.EXCITED;
                Kit.warm(bear, 0.6f);
                k.critter(bear, 450, 840, 560);
                k.spark(160, 520, 22, 0xFFFFFFFF);
            }
        });

        // 投篮高手：紫色球衣的小朋友起跳出手，篮球划着弧线飞向篮筐
        out.add(new Cover() {
            public String id() { return "tvhoop"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFFFF9E57, 0xFFFFE0A6);
                k.blob(330, 220, 170, 0x55FFF3C4);
                at(0, 0, 1, 0);
                // 远处的楼
                int bd = 0x40FFFFFF;
                rrF(40, 420, 200, 720, 16, bd); rrF(230, 340, 380, 720, 16, bd); rrF(640, 460, 790, 720, 16, bd);
                rrF(820, 380, 960, 720, 16, bd); rrF(990, 500, 1110, 720, 16, bd);
                // 球场地板
                rrF(-20, 700, 1620, 920, 0, 0xFFE8873E);
                rrF(-20, 700, 1620, 716, 0, 0xFFF5A35A);
                lineF(-20, 780, 1620, 780, 3, 0x22000000);
                lineF(-20, 850, 1620, 850, 3, 0x22000000);
                lp(); R.set(700, 730, 1900, 1020); L.addArc(R, 180, 180); strokeL(8, 0xCCFFFFFF);
                // 篮架
                rr(1452, 300, 1490, 760, 14, 0xFF90A4AE);
                rr(1140, 120, 1520, 380, 22, 0xFFFFFFFF);
                lp(); R.set(1250, 220, 1410, 340); L.addRect(R, Path.Direction.CW); strokeL(9, 0xFFFF7043);
                // 网
                for (int i = 0; i <= 5; i++) {
                    float x0 = 1215 + i * 46, x1 = 1255 + i * 30;
                    lineF(x0, 360, x1, 480, 5, 0xEEFFFFFF);
                }
                lineF(1228, 400, 1392, 400, 5, 0xEEFFFFFF);
                lineF(1245, 445, 1375, 445, 5, 0xEEFFFFFF);
                // 篮筐
                rr(1200, 345, 1460, 375, 15, 0xFFE53935);
                // 投出去的弧线和球
                for (int i = 0; i < 8; i++) {
                    float t = i / 9f;
                    float x = 620 + t * 700, y = 230 - 4 * 170 * t * (1 - t) + t * 30;
                    ovalF(x, y, 10, 10, 0xBBFFFFFF);
                }
                basketball(1330, 265, 72);
                k.spark(1440, 180, 26, 0xFFFFFFFF);
                k.spark(1190, 150, 18, 0xFFFFFFFF);
                // 小朋友起跳
                Toon kid = new Toon();
                kid.hairStyle = Toon.HAIR_SPIKY; kid.hair = 0xFF3E2723; kid.skin = 0xFFF1C7A5;
                kid.shirt = 0xFF8E24AA; kid.pants = 0xFF8E24AA; kid.shorts = true; kid.shoes = 0xFF42A5F5;
                kid.rebuild();
                kid.shadow = false; kid.lookFront = true;
                kid.holding = true; kid.aim = 70;
                kid.pose = Toon.JUMP; kid.face = 1; kid.mood = Toon.EXCITED;
                Kit.warm(kid, 0.6f);
                k.shadow(470, 800, 130, 18);
                k.toon(kid, 470, 740, 580);
            }
        });

        // 运动会：红色号码衣的小运动员全速冲刺，前面是终点彩带，头顶一块金牌
        out.add(new Cover() {
            public String id() { return "tvsprint"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFF8EDCC8, 0xFFE4FBF2);
                at(0, 0, 1, 0);
                // 看台
                rrF(-20, 330, 1620, 520, 0, 0xFF4DB6AC);
                int[] fan = {0xFFEF5350, 0xFFFFCA28, 0xFF42A5F5, 0xFFFFFFFF, 0xFFAB47BC};
                for (int row = 0; row < 3; row++)
                    for (int i = 0; i < 34; i++) ovalF(20 + i * 48 + (row % 2) * 24, 360 + row * 52, 14, 14, fan[(i * 2 + row) % fan.length]);
                k.cloud(260, 150, 230); k.cloud(1050, 110, 180);
                at(0, 0, 1, 0);
                // 跑道
                rrF(-20, 520, 1620, 920, 0, 0xFFE2694A);
                for (int i = 0; i < 4; i++) lineF(-20, 560 + i * 110, 1620, 560 + i * 110, 7, 0xDDFFFFFF);
                // 终点线（黑白格）
                for (int j = 0; j < 12; j++) for (int i = 0; i < 2; i++)
                    rrF(1290 + i * 26, 560 + j * 30, 1316 + i * 26, 590 + j * 30, 0, (i + j) % 2 == 0 ? 0xFFFFFFFF : 0xFF37474F);
                // 终点柱 + 彩带
                rr(1150, 380, 1180, 880, 12, 0xFFFFFFFF);
                rr(1440, 380, 1470, 880, 12, 0xFFFFFFFF);
                lp(); L.moveTo(1165, 470); L.quadTo(1310, 540, 1455, 470); L.lineTo(1455, 492); L.quadTo(1310, 562, 1165, 492); L.close();
                fill(0xFFFF5252);
                // 金牌
                poly(0xFF42A5F5, 1410, 60, 1460, 60, 1500, 170, 1470, 180);
                poly(0xFFEF5350, 1560, 60, 1510, 60, 1470, 170, 1500, 180);
                k.ball(1485, 220, 62, 0xFFFFC72C);
                k.star(1485, 222, 30, 0xFFFFE57F);
                k.spark(1380, 190, 22, 0xFFFFFFFF);
                // 运动员
                k.speed(330, 360, 4, 0xCCFFFFFF);
                Toon kid = new Toon();
                kid.shirt = 0xFFEF5350; kid.shorts = true; kid.pants = 0xFF37474F; kid.shoes = 0xFFFFFFFF;
                kid.hat = Toon.HAT_CAP; kid.hatColor = 0xFFFFCA28;
                kid.rebuild();
                kid.pose = Toon.RUN; kid.face = 1; kid.mood = Toon.EXCITED;
                Kit.warm(kid, 0.36f);
                k.toon(kid, 640, 820, 590);
            }
        });

        // 我的小宠物：小叶团子“团团”开心举手，旁边是苹果、足球和爱心
        out.add(new Cover() {
            public String id() { return "tvpet"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFFFFC9B8, 0xFFFFEDE3);
                at(0, 0, 1, 0);
                // 窗户
                rr(1060, 90, 1420, 380, 26, 0xFFFFFFFF);
                rrF(1085, 115, 1395, 355, 14, 0xFF9FDBFF);
                ovalF(1320, 170, 34, 34, 0xFFFFE57F);
                lineF(1240, 115, 1240, 355, 10, 0xFFFFFFFF);
                lineF(1085, 235, 1395, 235, 10, 0xFFFFFFFF);
                rr(1020, 70, 1090, 410, 30, 0xFFF48FB1);
                rr(1390, 70, 1460, 410, 30, 0xFFF48FB1);
                // 地板
                rrF(-20, 690, 1620, 920, 0, 0xFFEDB98A);
                rrF(-20, 690, 1620, 706, 0, 0xFFF7CFA4);
                for (int i = 0; i < 6; i++) lineF(i * 300, 706, i * 300 - 120, 920, 4, 0x22000000);
                // 地毯
                ovalF(560, 790, 360, 70, 0xFFB2DFDB);
                // 团团
                float px = 560, py = 790, kk = 1.95f;
                at(px, py, kk, 0);
                int dark = 0xFF66BB74;
                // 头顶小芽
                stick(0, -200, 0, -252, 7, 0xFF558B2F);
                push(); rot(-35, 0, -248); oval(23, -262, 27, 14, 0xFF7CB342); pop();
                push(); rot(35, 0, -248); oval(-23, -262, 27, 14, 0xFF7CB342); pop();
                // 手臂举起来
                for (int sd = -1; sd <= 1; sd += 2) {
                    push(); rot(sd * -125, sd * 95, -95); oval(sd * 95, -65, 20, 35, dark); pop();
                }
                Critter pet = new Critter();
                pet.body = 0xFF9CDBA6; pet.belly = 0xFFF1F8E9; pet.inner = 0xFFC8E6C9;
                pet.shape = Critter.SHAPE_BLOB; pet.ears = Critter.EAR_NONE; pet.tail = Critter.TAIL_NONE;
                pet.shadow = false; pet.lookFront = true; pet.mood = Toon.EXCITED; pet.pose = Toon.HAPPY;
                pet.rebuild();
                Kit.warm(pet, 0.5f);
                k.critter(pet, px, py, 300 * kk);
                // 道具
                at(0, 0, 1, 0);
                k.shadow(1130, 760, 110, 16);
                oval(1130, 640, 112, 104, 0xFFEF5350);
                stick(1130, 540, 1140, 490, 9, 0xFF6D4C41);
                push(); rot(-25, 1180, 510); oval(1190, 505, 50, 22, 0xFF7CB342); pop();
                hi(1085, 590, 34);
                k.shadow(1400, 770, 80, 12);
                soccer(1400, 700, 72);
                heart(830, 250, 46, 0xFFFF6F91);
                heart(940, 160, 28, 0xFFFF9EB5);
                k.spark(260, 230, 26, 0xFFFFFFFF);
                k.spark(860, 420, 18, 0xFFFFFFFF);
            }
        });

        // 开心小农场：奶牛和母鸡站在菜地边，胡萝卜冒出土，后面是红色小谷仓
        out.add(new Cover() {
            public String id() { return "tvfarm"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFFFFE08A, 0xFFFFF6D6);
                k.blob(1450, 140, 120, 0xFFFFF59D);
                k.blob(1450, 140, 170, 0x33FFFFFF);
                k.cloud(250, 130, 220); k.cloud(900, 90, 170);
                k.ground(560, 40, 0xFFA5D86A);
                // 谷仓
                at(0, 0, 1, 0);
                rr(1140, 330, 1520, 700, 18, 0xFFE53935);
                poly(0xFFB71C1C, 1110, 350, 1330, 190, 1550, 350);
                rr(1250, 470, 1410, 700, 12, 0xFFFFF3E0);
                stick(1262, 482, 1398, 688, 10, 0xFFE53935);
                stick(1398, 482, 1262, 688, 10, 0xFFE53935);
                rr(1290, 260, 1370, 320, 14, 0xFFFFF3E0);
                // 篱笆
                for (int i = 0; i < 6; i++) rr(30 + i * 150, 520, 66 + i * 150, 680, 12, 0xFFFFF3E0);
                rr(0, 560, 920, 590, 12, 0xFFFFF3E0);
                k.ground(660, 24, 0xFF8BCB56);
                at(0, 0, 1, 0);
                // 菜地 + 胡萝卜
                rr(860, 740, 1640, 940, 40, 0xFF9C6B44);
                for (int i = 0; i < 4; i++) {
                    float x = 960 + i * 175, y = 770;
                    poly(0xFFFF8F2B, x - 40, y, x + 40, y, x, y + 70);
                    oval(x - 26, y - 48, 16, 46, 0xFF66BB6A);
                    oval(x + 26, y - 48, 16, 46, 0xFF66BB6A);
                    oval(x, y - 58, 18, 52, 0xFF7CCB6A);
                }
                // 奶牛
                Critter cow = Critter.bear();
                cow.body = 0xFFF5F5F5; cow.belly = 0xFFFFFFFF; cow.inner = 0xFFFFB0C4; cow.accent = 0xFFF2C77E;
                cow.ears = Critter.EAR_HORNS; cow.tail = Critter.TAIL_CAT; cow.snout = true;
                cow.rebuild();
                cow.pose = Toon.HAPPY; cow.lookFront = true;
                Kit.warm(cow, 0.6f);
                k.critter(cow, 440, 800, 540);
                // 牛铃（让人一眼认出是奶牛）
                at(0, 0, 1, 0);
                lp(); L.moveTo(410, 560); L.lineTo(470, 560); L.lineTo(490, 625); L.quadTo(440, 640, 390, 625); L.close(); fill(0xFFFFC93C);
                oval(440, 632, 12, 12, 0xFFB8860B);
                rr(360, 540, 520, 566, 13, 0xFFE53935);
                hi(420, 590, 14);
                // 母鸡
                Critter hen = Critter.chick();
                hen.body = 0xFFFFFDF7; hen.belly = 0xFFFFF3E0; hen.accent = 0xFFFFA000; hen.inner = 0xFFE53935;
                hen.rebuild();
                hen.pose = Toon.HAPPY; hen.lookFront = true;
                Kit.warm(hen, 0.3f);
                k.critter(hen, 780, 840, 320);
                // 一颗鸡蛋
                at(0, 0, 1, 0);
                oval(640, 830, 34, 42, 0xFFFFF8E1);
                hi(628, 815, 14);
                k.spark(700, 420, 22, 0xFFFFFFFF);
            }
        });

        // 小小餐厅：小猫客人开心地等着，台面上是叠得高高的汉堡和一杯汽水
        out.add(new Cover() {
            public String id() { return "tvcafe"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFFFF8A65, 0xFFFFD3C2);
                at(0, 0, 1, 0);
                // 遮阳棚
                for (int i = 0; i < 9; i++) {
                    int col = i % 2 == 0 ? 0xFFE53935 : 0xFFFFF8E1;
                    rrF(i * 180 - 10, -20, i * 180 + 180, 110, 0, col);
                    lp(); R.set(i * 180 - 10, 60, i * 180 + 180, 160); L.addArc(R, 0, 180); L.close(); fill(col);
                }
                // 柜台
                rr(760, 700, 1700, 960, 20, 0xFFB9774A);
                rrF(760, 700, 1700, 730, 10, 0xFFD69866);
                // 盘子
                oval(1080, 700, 240, 34, 0xFFFFFFFF);
                // 汉堡（从下往上）
                rr(900, 600, 1260, 680, 36, 0xFFF0A24A);
                rr(880, 545, 1280, 610, 30, 0xFF7A4A2E);
                poly(0xFFFFD54F, 890, 540, 1270, 540, 1250, 585, 1180, 560, 1110, 600, 1040, 560, 970, 595, 900, 565);
                lp(); L.moveTo(870, 520);
                for (int i = 0; i < 8; i++) L.quadTo(895 + i * 52, 565, 922 + i * 52, 520);
                L.lineTo(1290, 505); L.lineTo(870, 505); L.close(); fill(0xFF7CCB4E);
                rr(890, 470, 1270, 515, 22, 0xFFEF5350);
                lp(); L.moveTo(880, 480); L.cubicTo(880, 300, 1280, 300, 1280, 480); L.close(); fill(0xFFF5A947);
                int seed = 0xFFFFF3D6;
                ovalF(990, 400, 13, 8, seed); ovalF(1060, 375, 13, 8, seed); ovalF(1130, 385, 13, 8, seed);
                ovalF(1190, 420, 13, 8, seed); ovalF(1030, 435, 13, 8, seed); ovalF(1110, 430, 13, 8, seed);
                hi(950, 410, 40);
                // 汽水
                poly(0xFFFFFFFF, 1370, 450, 1540, 450, 1515, 720, 1395, 720);
                polyF(0xFFEF5350, 1376, 520, 1534, 520, 1520, 640, 1390, 640);
                rr(1355, 425, 1555, 465, 16, 0xFFEF5350);
                stick(1480, 435, 1520, 300, 12, 0xFF4FC3F7);
                stick(1520, 300, 1570, 300, 12, 0xFF4FC3F7);
                hi(1400, 480, 22);
                // 小猫
                Critter cat = Critter.cat();
                cat.pose = Toon.HAPPY; cat.lookFront = true; cat.mood = Toon.EXCITED;
                Kit.warm(cat, 0.6f);
                k.critter(cat, 420, 830, 560);
                at(0, 0, 1, 0);
                k.spark(700, 260, 26, 0xFFFFFFFF);
                heart(700, 380, 34, 0xFFFF5C8A);
                k.spark(170, 330, 20, 0xFFFFFFFF);
            }
        });

        // 蛋糕小屋：小白兔捧场，旁边一个两层草莓奶油蛋糕和裱花袋，头顶彩旗
        out.add(new Cover() {
            public String id() { return "tvbakery"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFFFFA8C8, 0xFFFFE4EF);
                at(0, 0, 1, 0);
                // 彩旗
                lp(); L.moveTo(-20, 40); L.quadTo(800, 150, 1620, 40); strokeL(4, Toon.OUTLINE);
                int[] fl = {0xFFFFD54F, 0xFF4FC3F7, 0xFFFFFFFF, 0xFF81C784, 0xFFBA68C8};
                for (int i = 0; i < 12; i++) {
                    float x = 40 + i * 135, t = (x + 20) / 1640f, y = 40 + 110 * 2 * t * (1 - t) + 4;
                    poly(fl[i % fl.length], x - 42, y, x + 42, y, x, y + 70);
                }
                // 桌子
                rr(720, 720, 1700, 960, 20, 0xFFFFF3E0);
                rrF(720, 760, 1700, 780, 0, 0xFFF8BBD0);
                // 蛋糕台
                oval(1150, 715, 300, 34, 0xFFFFFFFF);
                // 下层
                rr(910, 500, 1390, 705, 34, 0xFFF48FB1);
                lp(); L.moveTo(905, 530); L.lineTo(905, 520); L.quadTo(905, 495, 935, 495); L.lineTo(1365, 495); L.quadTo(1395, 495, 1395, 520);
                for (int i = 0; i < 6; i++) { float x = 1395 - i * 81; L.lineTo(x, 545); L.quadTo(x - 20, 600, x - 40, 545); }
                L.lineTo(905, 545); L.close(); fill(0xFFFFF8F0);
                for (int i = 0; i < 6; i++) ovalF(960 + i * 80, 650, 10, 10, 0xFFFFFFFF);
                // 上层
                rr(1000, 350, 1300, 500, 30, 0xFFFFF8F0);
                lp(); L.moveTo(995, 380); L.quadTo(995, 345, 1030, 345); L.lineTo(1270, 345); L.quadTo(1305, 345, 1305, 380);
                for (int i = 0; i < 4; i++) { float x = 1305 - i * 77; L.lineTo(x, 395); L.quadTo(x - 19, 440, x - 38, 395); }
                L.lineTo(995, 395); L.close(); fill(0xFFF06292);
                // 草莓 + 蜡烛
                rr(1138, 210, 1162, 345, 8, 0xFF64B5F6);
                lp(); L.moveTo(1150, 150); L.quadTo(1180, 195, 1150, 210); L.quadTo(1120, 195, 1150, 150); L.close(); fill(0xFFFFC107);
                heart(1060, 330, 28, 0xFFE53935);
                heart(1240, 330, 28, 0xFFE53935);
                hi(1020, 400, 22);
                // 裱花袋
                push(); move(-60, 20); rot(35, 1480, 420);
                lp(); L.moveTo(1420, 300); L.lineTo(1540, 300); L.lineTo(1480, 520); L.close(); fill(0xFFFFFFFF);
                rr(1410, 280, 1550, 315, 14, 0xFF4FC3F7);
                poly(0xFFB0BEC5, 1465, 515, 1495, 515, 1480, 560);
                pop();
                // 小兔子
                Critter bun = Critter.bunny();
                bun.pose = Toon.HAPPY; bun.lookFront = true; bun.mood = Toon.EXCITED;
                Kit.warm(bun, 0.6f);
                k.critter(bun, 430, 840, 580);
                k.spark(760, 300, 26, 0xFFFFFFFF);
                k.spark(1420, 640, 20, 0xFFFFFFFF);
            }
        });

        // 梦幻水族箱：大大的橙色条纹小鱼游过来，后面是圆圆鲀、霓虹小鱼、水草和粉色小城堡
        out.add(new Cover() {
            public String id() { return "tvaquarium"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFF4FD0F2, 0xFF1478C8);
                at(0, 0, 1, 0);
                beam(300, -20, 90, 160, 900, 200, 0x22FFFFFF);
                beam(820, -20, 70, 760, 900, 170, 0x1AFFFFFF);
                beam(1300, -20, 80, 1420, 900, 190, 0x1AFFFFFF);
                // 沙地
                k.ground(790, 22, 0xFFFFE0A8);
                at(0, 0, 1, 0);
                // 水草
                for (int i = 0; i < 3; i++) {
                    float x = 90 + i * 60;
                    lp(); L.moveTo(x, 830); L.quadTo(x - 60, 680 - i * 40, x + 10, 520 - i * 50); L.quadTo(x - 20, 690, x + 28, 830); L.close();
                    fill(i == 1 ? 0xFF43A047 : 0xFF66BB6A);
                }
                // 小城堡
                rr(1310, 560, 1530, 820, 14, 0xFFF8BBD0);
                rr(1290, 470, 1370, 600, 10, 0xFFF48FB1);
                rr(1470, 470, 1550, 600, 10, 0xFFF48FB1);
                poly(0xFFEC407A, 1280, 480, 1330, 400, 1380, 480);
                poly(0xFFEC407A, 1460, 480, 1510, 400, 1560, 480);
                lp(); L.moveTo(1380, 820); L.lineTo(1380, 720); L.cubicTo(1380, 670, 1460, 670, 1460, 720); L.lineTo(1460, 820); L.close(); fill(0xFFAD1457);
                // 贝壳
                lp(); L.moveTo(1060, 830); L.cubicTo(1060, 760, 1180, 760, 1180, 830); L.close(); fill(0xFFFFAB91);
                for (int i = 0; i < 4; i++) lineF(1120, 828, 1072 + i * 32, 790 + (i == 0 || i == 3 ? 20 : 0), 4, 0x66BF360C);
                // 圆圆鲀
                puffer(1240, 300, 96);
                // 霓虹小鱼
                fishSmall(1060, 560, 0.75f, 0xFF42A5F5, 0xFFFF5252);
                fishSmall(1200, 630, 0.7f, 0xFF42A5F5, 0xFFFF5252);
                fishSmall(1090, 700, 0.62f, 0xFF42A5F5, 0xFFFF5252);
                // 主角小橙鱼
                orangeFish(620, 420, 1.0f);
                // 气泡
                bubble(960, 280, 30); bubble(1000, 200, 20); bubble(975, 135, 14);
                bubble(240, 300, 18); bubble(1460, 180, 22);
                k.spark(420, 170, 22, 0xFFFFFFFF);
            }
        });

        // 换装小熊：戴红色棒球帽、穿条纹衫的小熊挥手，旁边衣架上挂着裙子，飘着皇冠和派对帽
        out.add(new Cover() {
            public String id() { return "tvdressup"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFFF7B3D2, 0xFFFDE7F1);
                k.blob(600, 450, 380, 0x40FFFFFF);
                k.blob(600, 450, 300, 0x33FFFFFF);
                k.ground(770, 26, 0xFFB7E08E);
                // 衣架
                at(0, 0, 1, 0);
                rr(1080, 160, 1530, 186, 12, 0xFFB0855C);
                rr(1090, 170, 1112, 800, 10, 0xFFB0855C);
                rr(1498, 170, 1520, 800, 10, 0xFFB0855C);
                oval(1101, 805, 50, 14, 0xFFB0855C);
                oval(1509, 805, 50, 14, 0xFFB0855C);
                // 挂着的裙子
                lp(); L.moveTo(1230, 240); L.lineTo(1230, 200); L.quadTo(1230, 178, 1250, 182);
                L.moveTo(1170, 270); L.lineTo(1230, 238); L.lineTo(1290, 270);
                strokeL(6, Toon.OUTLINE);
                lp(); L.moveTo(1180, 262); L.lineTo(1280, 262); L.lineTo(1300, 380); L.lineTo(1370, 600); L.quadTo(1230, 640, 1090, 600); L.lineTo(1160, 380); L.close();
                fill(0xFFFFD54F);
                for (int i = 0; i < 5; i++) ovalF(1135 + i * 48, 585 + Math.abs(i - 2) * 4, 9, 9, 0xFFFFFFFF);
                rrF(1158, 370, 1302, 392, 10, 0xFFF9A825);
                // 第二件：蓝色 T 恤
                lp(); L.moveTo(1420, 240); L.lineTo(1420, 200); L.quadTo(1420, 178, 1440, 182);
                strokeL(6, Toon.OUTLINE);
                poly(0xFF4FC3F7, 1360, 250, 1480, 250, 1520, 300, 1490, 330, 1470, 315, 1470, 450, 1370, 450, 1370, 315, 1350, 330, 1320, 300);
                k.star(1420, 340, 26, 0xFFFFEB3B);
                // 飘着的皇冠、派对帽
                poly(0xFFFFCA28, 880, 230, 900, 150, 935, 200, 965, 130, 995, 200, 1030, 150, 1050, 230);
                ovalF(965, 205, 10, 10, 0xFFE53935);
                push(); rot(-14, 900, 420);
                poly(0xFF7E57C2, 850, 470, 950, 470, 900, 320);
                oval(900, 315, 18, 18, 0xFFFFD54F);
                pop();
                // 小熊
                dressBear(560, 820, 1.08f);
                k.spark(200, 260, 26, 0xFFFFFFFF);
                k.spark(1000, 560, 20, 0xFFFFFFFF);
                k.star(260, 520, 22, 0xFFFFD54F);
            }
        });

        // 我的小房间：双马尾小朋友在自己布置的卧室里挥手，有窗户、小床、台灯和小猫
        out.add(new Cover() {
            public String id() { return "tvroom"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFFFFE9A6, 0xFFFFF4CF);
                at(0, 0, 1, 0);
                for (int i = 0; i < 12; i++) rrF(i * 140 + 40, -20, i * 140 + 90, 640, 0, 0x26FFFFFF);
                // 窗户
                rr(980, 110, 1290, 400, 22, 0xFFFFFFFF);
                rrF(1004, 134, 1266, 376, 12, 0xFF90D5FF);
                ovalF(1200, 190, 30, 30, 0xFFFFF176);
                k.cloud(1080, 300, 110);
                at(0, 0, 1, 0);
                lineF(1135, 134, 1135, 376, 10, 0xFFFFFFFF);
                lineF(1004, 255, 1266, 255, 10, 0xFFFFFFFF);
                rr(940, 90, 1010, 430, 28, 0xFFFF8FB3);
                rr(1260, 90, 1330, 430, 28, 0xFFFF8FB3);
                rr(920, 80, 1350, 104, 12, 0xFFB0855C);
                // 墙上的画
                rr(700, 150, 860, 290, 14, 0xFFB0855C);
                rrF(718, 168, 842, 272, 6, 0xFFE1F5FE);
                polyF(0xFF81C784, 718, 272, 770, 205, 810, 245, 842, 215, 842, 272);
                // 地板
                rrF(-20, 640, 1620, 920, 0, 0xFFDDA06A);
                rrF(-20, 640, 1620, 660, 0, 0xFFC2864F);
                for (int j = 0; j < 3; j++) lineF(-20, 730 + j * 80, 1620, 730 + j * 80, 4, 0x22000000);
                // 地毯
                ovalF(560, 830, 330, 60, 0xFFB39DDB);
                // 小床
                rr(1130, 420, 1190, 790, 22, 0xFF5C9DE0);
                rr(1150, 560, 1580, 720, 30, 0xFFFFFFFF);
                rr(1220, 590, 1600, 770, 30, 0xFF64B5F6);
                for (int i = 0; i < 4; i++) ovalF(1290 + i * 80, 660 + (i % 2) * 40, 12, 12, 0xFFBBDEFB);
                rr(1175, 520, 1290, 600, 30, 0xFFFFF8E1);
                rr(1560, 600, 1610, 800, 20, 0xFF5C9DE0);
                // 台灯
                rr(905, 470, 925, 770, 8, 0xFF8D6E63);
                oval(915, 775, 60, 16, 0xFF8D6E63);
                poly(0xFFFFD54F, 850, 480, 980, 480, 950, 380, 880, 380);
                // 小猫
                Critter cat = Critter.cat();
                cat.pose = Toon.SIT; cat.lookFront = true; cat.mood = Toon.JOY;
                Kit.warm(cat, 0.6f);
                k.critter(cat, 1020, 830, 230);
                // 小朋友
                Toon kid = new Toon();
                kid.hairStyle = Toon.HAIR_PIGTAIL; kid.shirt = 0xFFFF8A65; kid.pants = 0xFF26A69A; kid.shoes = 0xFF7E57C2; kid.skirt = true;
                kid.rebuild();
                kid.pose = Toon.WAVE; kid.face = 1;
                Kit.warm(kid, 0.55f);
                k.toon(kid, 520, 840, 580);
                k.spark(260, 240, 24, 0xFFFFFFFF);
                k.spark(1420, 470, 18, 0xFFFFFFFF);
            }
        });

        // 小小钢琴：紫衣双马尾小朋友开心地弹，彩色琴键上飘起一串音符
        out.add(new Cover() {
            public String id() { return "tvpiano"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFFC9B6F2, 0xFFF1E9FF);
                k.blob(1250, 150, 110, 0x40FFFFFF);
                k.blob(180, 650, 160, 0x30FFFFFF);
                k.blob(820, 120, 70, 0x40FFE0F0);
                // 钢琴（斜一点）
                at(1080, 650, 1.05f, -5);
                rr(-520, -170, 520, 230, 40, 0xFF7E57C2);
                rrF(-500, -150, 500, -110, 16, 0xFF9575CD);
                int[] tops = {0xFFFF8A80, 0xFFFFB74D, 0xFFFFF176, 0xFFAED581, 0xFF81D4FA, 0xFF9FA8DA, 0xFFCE93D8, 0xFFFF8A80, 0xFFFFB74D};
                float kw = 108;
                for (int i = 0; i < 9; i++) {
                    float l = -486 + i * kw;
                    rr(l, -96, l + kw - 8, 200, 16, 0xFFFFFFFF);
                    rrF(l + 4, 150, l + kw - 12, 196, 12, tops[i]);
                }
                for (int i = 0; i < 8; i++) {
                    if (i == 2 || i == 6) continue;
                    float x = -486 + (i + 1) * kw - 4;
                    rr(x - 30, -96, x + 30, 70, 12, 0xFF3A2C4A);
                }
                rr(-486 + 3 * kw, -86, -486 + 4 * kw - 8, 210, 16, 0xFFFFF59D);
                rrF(-486 + 3 * kw + 4, 160, -486 + 4 * kw - 12, 206, 12, tops[3]);
                for (int i = 3; i <= 3; i++) { float x = -486 + (i + 1) * kw - 4; rr(x - 30, -96, x + 30, 70, 12, 0xFF3A2C4A); }
                // 音符
                at(0, 0, 1, 0);
                note(860, 330, 34, 0xFFFF6F91);
                note(1060, 240, 42, 0xFF42A5F5);
                note(1300, 300, 34, 0xFFFFB300);
                note(1480, 190, 28, 0xFF66BB6A);
                k.spark(980, 400, 20, 0xFFFFFFFF);
                k.spark(1200, 140, 24, 0xFFFFFFFF);
                // 小朋友
                Toon kid = new Toon();
                kid.hairStyle = Toon.HAIR_PIGTAIL; kid.hair = 0xFF3E2723; kid.shirt = 0xFFAB47BC;
                kid.pants = 0xFF5C6BC0; kid.shoes = 0xFFFFFFFF; kid.skirt = true;
                kid.rebuild();
                kid.pose = Toon.HAPPY; kid.face = 1;
                Kit.warm(kid, 0.7f);
                k.toon(kid, 400, 850, 590);
                k.spark(150, 230, 24, 0xFFFFFFFF);
            }
        });

        // 架子鼓：小熊鼓手举着鼓棒敲小红鼓，后面是大鼓、嗵鼓和金色大镲，舞台灯光打下来
        out.add(new Cover() {
            public String id() { return "tvdrum"; }
            public void draw(Kit k) {
                begin(k);
                k.bg(0xFF6A1B9A, 0xFFC2185B);
                at(0, 0, 1, 0);
                beam(450, -20, 40, 450, 900, 330, 0x22FFFFFF);
                beam(1200, -20, 40, 1180, 900, 380, 0x1AFFF59D);
                ovalF(800, 880, 900, 150, 0x40000000);
                for (int i = 0; i < 16; i++) k.spark((i * 331) % 1600, 40 + (i * 157) % 300, 5 + (i % 3) * 3, 0x88FFFFFF);
                at(0, 0, 1, 0);
                // 大镲
                rr(1428, 290, 1444, 820, 6, 0xFFB0BEC5);
                poly(0xFFB0BEC5, 1436, 780, 1376, 830, 1496, 830);
                push(); rot(-12, 1436, 280);
                oval(1436, 280, 150, 30, 0xFFFFC93C);
                ovalF(1436, 272, 110, 14, 0x55FFFFFF);
                oval(1436, 262, 22, 14, 0xFFF9A825);
                pop();
                // 嗵鼓
                rr(1210, 330, 1360, 470, 20, 0xFF42A5F5);
                oval(1285, 330, 75, 22, 0xFFFAF8F0);
                // 大鼓
                oval(1140, 640, 190, 190, 0xFFE53935);
                oval(1140, 640, 150, 150, 0xFFFAF8F0);
                k.star(1140, 645, 80, 0xFFFFD54F);
                hi(1060, 560, 40);
                // 鼓手小熊
                drummer(470, 790, 560);
                note(820, 250, 36, 0xFFFFEB3B);
                note(700, 130, 26, 0xFF80DEEA);
                k.spark(260, 240, 24, 0xFFFFFFFF);
            }
        });
    }

    // ───────────────────────── 各封面用到的物件 ─────────────────────────

    private static void bumper(float x, float y, float r, int col) {
        at(0, 0, 1, 0);
        K.shadow(x + 8, y + r * 0.9f, r * 0.9f, r * 0.22f);
        oval(x, y, r, r, col);
        oval(x, y, r * 0.66f, r * 0.66f, 0xFFFFFFFF);
        K.star(x, y, r * 0.42f, col);
        hi(x - r * 0.45f, y - r * 0.5f, r * 0.3f);
    }

    /** 挡板：圆头在 (x, y)，按 deg 转。 */
    private static void flipper(float x, float y, float deg) {
        at(x, y, 1, deg);
        lp();
        L.addCircle(0, 0, 44, Path.Direction.CW);
        U.reset(); U.addCircle(330, 0, 22, Path.Direction.CW); L.op(U, Path.Op.UNION);
        U.reset(); U.moveTo(0, -44); U.lineTo(330, -22); U.lineTo(330, 22); U.lineTo(0, 44); U.close(); L.op(U, Path.Op.UNION);
        fill(0xFFFFCA28);
        oval(0, 0, 14, 14, 0xFFFFF59D);
        at(0, 0, 1, 0);
    }

    private static void bubble(float x, float y, float r) {
        at(0, 0, 1, 0);
        lp(); R.set(x - r, y - r, x + r, y + r); L.addOval(R, Path.Direction.CW);
        flat(0x33FFFFFF);
        strokeL(4, 0xDDFFFFFF);
        hi(x - r * 0.3f, y - r * 0.3f, r * 0.4f);
    }

    private static void fishEye(float x, float y, float r) {
        ovalF(x, y, r, r * 1.15f, Toon.OUTLINE);
        ovalF(x - r * 0.3f, y - r * 0.4f, r * 0.36f, r * 0.36f, 0xFFFFFFFF);
        ovalF(x + r * 0.3f, y + r * 0.35f, r * 0.16f, r * 0.16f, 0xFFFFFFFF);
    }

    /** 主角小橙鱼（游戏里的“小橙鱼”：橙色、三道白条、叉尾），朝右。sc=1 时身长约 560。 */
    private static void orangeFish(float x, float y, float sc) {
        at(x, y, sc, -6);
        float Lh = 280, bh = 170;
        int c1 = 0xFFFF8A4C, dk = 0xFFE96A2E;
        // 尾巴
        lp(); L.moveTo(-Lh * 0.75f, 0);
        L.quadTo(-Lh * 1.2f, -bh * 0.2f, -Lh * 1.42f, -bh * 1.0f);
        L.quadTo(-Lh * 1.2f, 0, -Lh * 1.42f, bh * 1.0f);
        L.quadTo(-Lh * 1.2f, bh * 0.2f, -Lh * 0.75f, 0); L.close();
        fill(c1);
        // 背鳍、腹鳍
        lp(); L.moveTo(-Lh * 0.35f, -bh * 0.8f); L.quadTo(-Lh * 0.05f, -bh * 1.65f, Lh * 0.3f, -bh * 0.8f); L.close(); fill(dk);
        lp(); L.moveTo(-Lh * 0.2f, bh * 0.85f); L.quadTo(0, bh * 1.35f, Lh * 0.15f, bh * 0.85f); L.close(); fill(dk);
        // 身体
        lp(); R.set(-Lh, -bh, Lh, bh); L.addOval(R, Path.Direction.CW);
        fill(c1);
        clip();
        for (int i = -1; i <= 1; i++) {
            float cx = i * Lh * 0.48f + Lh * 0.12f;
            rrF(cx - Lh * 0.1f, -bh * 1.2f, cx + Lh * 0.1f, bh * 1.2f, 0, 0xFFFFFFFF);
        }
        ovalF(0, bh * 0.75f, Lh * 1.2f, bh * 0.55f, 0x22501E00);
        unclip();
        lp(); R.set(-Lh, -bh, Lh, bh); L.addOval(R, Path.Direction.CW); outline();
        // 胸鳍
        push(); rot(25, Lh * 0.05f, bh * 0.2f); oval(-Lh * 0.05f, bh * 0.25f, Lh * 0.17f, bh * 0.16f, dk); pop();
        // 脸
        fishEye(Lh * 0.55f, -bh * 0.2f, 28);
        ovalF(Lh * 0.55f, bh * 0.25f, 26, 15, 0x80FF7F96);
        lp(); L.moveTo(Lh * 0.82f, bh * 0.12f); L.quadTo(Lh * 0.88f, bh * 0.3f, Lh * 0.96f, bh * 0.12f); strokeL(5, Toon.OUTLINE);
        hi(-Lh * 0.45f, -bh * 0.55f, 40);
        at(0, 0, 1, 0);
    }

    private static void fishSmall(float x, float y, float sc, int c1, int c2) {
        at(x, y, sc, 0);
        float Lh = 80, bh = 34;
        poly(c1, -Lh * 0.8f, 0, -Lh * 1.4f, -bh, -Lh * 1.4f, bh);
        lp(); R.set(-Lh, -bh, Lh, bh); L.addOval(R, Path.Direction.CW); fill(c1);
        clip();
        rrF(-Lh, bh * 0.1f, Lh * 0.3f, bh, 0, c2);
        rrF(-Lh, -bh * 0.25f, Lh * 0.8f, bh * 0.05f, 0, 0xFF80FFFF);
        unclip();
        lp(); R.set(-Lh, -bh, Lh, bh); L.addOval(R, Path.Direction.CW); outline();
        fishEye(Lh * 0.5f, -bh * 0.2f, 12);
        at(0, 0, 1, 0);
    }

    private static void puffer(float x, float y, float r) {
        at(x, y, 1, 0);
        int c1 = 0xFFFFD54F, c2 = 0xFFE6A032;
        poly(c2, r * 0.85f, 0, r * 1.45f, -r * 0.5f, r * 1.45f, r * 0.5f);
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI * 2 / 12;
            float cx = (float) Math.cos(a), cy = (float) Math.sin(a);
            poly(c2, cx * r * 0.9f - cy * r * 0.12f, cy * r * 0.9f + cx * r * 0.12f, cx * r * 1.22f, cy * r * 1.22f,
                    cx * r * 0.9f + cy * r * 0.12f, cy * r * 0.9f - cx * r * 0.12f);
        }
        oval(0, 0, r, r, c1);
        ovalF(0, r * 0.45f, r * 0.7f, r * 0.45f, 0xFFFFF8E1);
        for (int i = 0; i < 5; i++) ovalF(-r * 0.4f + i * r * 0.2f, -r * 0.45f + (i % 2) * r * 0.15f, r * 0.07f, r * 0.07f, 0x8CC8781E);
        fishEye(-r * 0.42f, -r * 0.18f, 16);
        ovalF(-r * 0.55f, r * 0.2f, 16, 10, 0x80FF7F96);
        oval(-r * 0.92f, r * 0.12f, 11, 11, 0xFFF06292);
        hi(-r * 0.3f, -r * 0.6f, 22);
        at(0, 0, 1, 0);
    }

    /** 换装游戏里的小熊（棒球帽 + 条纹衫 + 短裤 + 运动鞋），右手挥起来。脚底在 (x, y)，sc=1 时帽顶到脚底约 560。 */
    private static void dressBear(float x, float y, float sc) {
        int fur = 0xFFB07A4F, lt = mix(fur, Color.WHITE, 0.45f);
        int red = 0xFFE53935, redD = mix(red, Color.BLACK, 0.3f), redL = mix(red, Color.WHITE, 0.45f);
        int blue = 0xFF1E88E5, green = 0xFF43A047;
        K.shadow(x, y + 4 * sc, 130 * sc, 20 * sc);
        at(x, y, sc, 0);
        // 腿
        rr(-70, -118, -18, -12, 24, fur);
        rr(18, -118, 70, -12, 24, fur);
        // 鞋
        for (int sd = -1; sd <= 1; sd += 2) {
            float fx = sd * 48;
            rr(fx - 46, -40, fx + 46, 4, 22, green);
            rrF(fx - 44, -8, fx + 44, 2, 6, 0xFFFFFFFF);
            lineF(fx - 12, -32, fx + 8, -24, 4, 0xFFFFFFFF);
        }
        // 身体（含衣服）
        Path body = new Path();
        body.addOval(new RectF(-92, -282, 92, -68), Path.Direction.CW);
        lp(); L.set(body); fill(fur);
        Path lower = new Path(), rect = new Path();
        rect.addRect(-120, -128, 120, -40, Path.Direction.CW);
        lower.op(body, rect, Path.Op.INTERSECT);
        lp(); L.set(lower); flat(blue);
        rr(-74, -122, -14, -66, 12, blue);
        rr(14, -122, 74, -66, 12, blue);
        Path top = new Path();
        rect.reset(); rect.addRect(-120, -320, 120, -118, Path.Direction.CW);
        top.op(body, rect, Path.Op.INTERSECT);
        lp(); L.set(top); flat(red);
        clip();
        for (float yy = -270; yy < -110; yy += 34) rrF(-100, yy, 100, yy + 13, 0, 0xDDFFFFFF);
        unclip();
        lp(); R.set(-34, -292, 34, -262); L.addArc(R, 0, 180); L.close(); flat(redD);
        lp(); L.set(body); outline();
        // 胳膊：左边垂着，右边举起来挥手
        bearArm(-80, -235, 24, fur, lt, red, redD);
        bearArm(80, -235, -150, fur, lt, red, redD);
        // 耳朵
        oval(-82, -462, 38, 38, fur); ovalF(-82, -462, 20, 20, lt);
        oval(82, -462, 38, 38, fur); ovalF(82, -462, 20, 20, lt);
        // 头
        oval(0, -370, 118, 118, fur);
        ovalF(0, -332, 46, 34, lt);
        ovalF(0, -350, 15, 10, 0xFF3E2723);
        K.c.save();
        K.c.concat(M);
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        Toon.Face.draw(K.c, fp, new RectF(), 0, -372.6f, 100, Toon.JOY, 1, 1, 0, 0xFF3E2723, 0);
        K.c.restore();
        hi(-60, -440, 26);
        // 棒球帽
        lp(); R.set(-112, -560, 112, -410); L.addArc(R, 180, 180); L.close(); fill(red);
        rr(-30, -500, 170, -470, 16, redD);
        oval(0, -556, 10, 10, redL);
        at(0, 0, 1, 0);
    }

    private static void bearArm(float sx, float sy, float deg, int fur, int lt, int sleeve, int sleeveD) {
        push();
        move(sx, sy); rot(deg, 0, 0);
        rr(-21, -14, 21, 110, 21, fur);
        rr(-24, -18, 24, 46, 22, sleeve);
        rrF(-24, 34, 24, 46, 6, sleeveD);
        oval(0, 104, 23, 23, lt);
        pop();
    }

    /** 架子鼓的小熊鼓手 + 小红鼓 + 鼓棒（照游戏里的画法），脚底在 (x, y)，身高 h。 */
    private static void drummer(float x, float y, float h) {
        Critter bear = Critter.bear();
        bear.lookFront = true; bear.pose = Toon.IDLE; bear.mood = Toon.EXCITED;
        Kit.warm(bear, 0.5f);
        K.critter(bear, x, y, h);
        float f = h / 330f;
        int fur = bear.body, furD = Toon.dark(bear.body, 0.85f);
        // 小鼓（在身体前面）
        at(x, y - 166 * f, f, 0);
        rr(-75, 104, 75, 180, 18, 0xFFE53935);
        rrF(-70, 160, 70, 175, 12, Toon.dark(0xFFE53935, 0.78f));
        rrF(-52, 132, -36, 160, 8, 0x96FFFFFF);
        oval(0, 111, 79, 18, 0xFFFAF8F0);
        // 手臂 + 鼓棒：左手举高，右手敲下去
        float[] angs = {115, 22};
        for (int i = 0; i < 2; i++) {
            int sd = i == 0 ? -1 : 1;
            at(x + sd * 58 * f, y - 116 * f, f, 0);
            rot(angs[i], 0, 0);
            float ex = i == 0 ? -50 : -55, ey = i == 0 ? 145 : 100;
            stick(0, 64, ex, ey, 9, 0xFFFFE0B2);
            oval(ex, ey, 9, 9, 0xFFFFE0B2);
            rr(-17, -12, 17, 72, 17, fur);
            rrF(-13, 52, 13, 68, 10, furD);
            ovalF(0, 60, 9, 9, bear.belly);
        }
        at(0, 0, 1, 0);
    }
}
