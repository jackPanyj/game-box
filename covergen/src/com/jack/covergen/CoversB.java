package com.jack.covergen;

import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;

import java.util.List;

/** 封面第 B 组：tvmatch tvbubble tvblocks tvsnake tvroll tvrobot tvtangram tvoneline tvsort tvsimon tvmemory tvgomoku tvludo */
final class CoversB {
    static final int OL = Toon.OUTLINE;

    static void register(List<Cover> out) {
        // ───────── 消消乐：扎丸子头的小姑娘欢呼，右边 3×3 水果棋盘，中间一排三个苹果正在消掉 ─────────
        out.add(new Cover() {
            public String id() { return "tvmatch"; }
            public void draw(Kit k) {
                k.bg(0xFFFF9EC4, 0xFFFFE0C2);
                k.blob(1500, 80, 230, 0x30FFFFFF);
                k.blob(120, 820, 260, 0x26FFFFFF);
                k.blob(250, 140, 90, 0x22FFFFFF);
                float cx = 1110, cy = 470, t = 196, g = 16;
                float half = (3 * t + 2 * g) / 2 + 26;
                soft(k, cx - half + 10, cy - half + 18, cx + half + 10, cy + half + 18, 46, 0x40B04070);
                bx(k, cx - half, cy - half, cx + half, cy + half, 46, 0xFFFFF4F8, 8);
                int[][] fr = {{4, 1, 5}, {0, 0, 0}, {2, 3, 1}};
                glowBar(k, cx - half + 14, cy - t / 2 - 8, cx + half - 14, cy + t / 2 + 8, 0xFFFFE066);
                for (int r = 0; r < 3; r++)
                    for (int c = 0; c < 3; c++) {
                        float x = cx + (c - 1) * (t + g), y = cy + (r - 1) * (t + g);
                        boolean hot = r == 1;
                        if (hot && c == 0) {   // 空位：等着放进第三个苹果
                            soft(k, x - t / 2, y - t / 2, x + t / 2, y + t / 2, 30, 0x66FFFFFF);
                            dashRect(k, x - t / 2 + 8, y - t / 2 + 8, x + t / 2 - 8, y + t / 2 - 8, 24, 0xFFFFB300);
                            continue;
                        }
                        bx(k, x - t / 2, y - t / 2, x + t / 2, y + t / 2, 30, hot ? 0xFFFFFBE0 : 0xFFFFFFFF, 6);
                        fruit(k, fr[r][c], x, y + 6, hot ? 74 : 66);
                    }
                k.spark(cx - 340, cy - 40, 30, 0xFFFFFFFF);
                k.spark(cx + 350, cy + 30, 34, 0xFFFFFFFF);
                k.spark(cx + 10, cy - 120, 22, 0xFFFFFFFF);
                k.star(cx + 300, cy - 300, 34, 0xFFFFD54F);
                Toon kid = new Toon();
                kid.hairStyle = Toon.HAIR_BUN; kid.hair = 0xFF6D4C41; kid.shirt = 0xFFFF80AB; kid.pants = 0xFF7E57C2;
                kid.shoes = 0xFFFFFFFF; kid.skirt = true; kid.rebuild();
                kid.pose = Toon.HAPPY; kid.lookFront = true;
                kid.holding = true; kid.aim = 30;
                kid.hand = new Toon.Hand() { public void draw(android.graphics.Canvas c, Paint p) { appleL(c, p, 26, -4, 24, 3.4f); } };
                Kit.warm(kid, 0.8f);
                k.toon(kid, 380, 830, 580);
                k.spark(170, 330, 26, 0xFFFFFFFF);
            }
        });

        // ───────── 泡泡射击：小姑娘挥手，云朵发射器把蓝泡泡射向顶上的彩色泡泡堆 ─────────
        out.add(new Cover() {
            public String id() { return "tvbubble"; }
            public void draw(Kit k) {
                k.bg(0xFF2C2275, 0xFF7B5BD0);
                k.blob(240, 160, 200, 0x18FFFFFF);
                k.blob(1300, 900, 300, 0x18FFFFFF);
                for (int i = 0; i < 14; i++) {
                    float x = (i * 337 + 90) % 1560 + 20, y = (i * 211 + 50) % 520 + 30;
                    k.spark(x, y, 8 + (i % 3) * 5, 0xAAFFFFFF);
                }
                int[] base = {0xFFEF5350, 0xFFFFCA28, 0xFF42A5F5, 0xFF66BB6A, 0xFFAB47BC, 0xFFFF8A3D};
                float R = 62;
                // 顶板（红白斜条纹）
                k.c.save();
                k.c.clipRect(k.X(790), k.Y(-50), k.X(1610), k.Y(84));
                bx(k, 790, -50, 1610, 84, 26, 0xFFFFFFFF, 7);
                k.p.setColor(0xFFFF7A6B);
                for (int i = 0; i < 20; i++) {
                    float x = 780 + i * 60;
                    k.c.drawPath(poly(k, x, 84, x + 30, 84, x + 70, -50, x + 40, -50), k.p);
                }
                k.c.restore();
                k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(7 * k.s); k.p.setColor(OL);
                k.c.drawLine(k.X(790), k.Y(84), k.X(1610), k.Y(84), k.p); k.p.setStyle(Paint.Style.FILL);
                int[][] rows = {{0, 0, 1, 1, 2, 3}, {3, 1, -1, 2, 0}, {2, 4, -1, -1, 1, 5}};
                for (int r = 0; r < rows.length; r++)
                    for (int c = 0; c < rows[r].length; c++) {
                        int v = rows[r][c];
                        if (v < 0) continue;
                        float x = 860 + c * 2 * R + (r % 2) * R, y = 148 + r * R * 1.74f;
                        bubble(k, x, y, R, base[v]);
                    }
                // 瞄准虚线：从发射管口指向第二排的空位
                double a = Math.toRadians(18);
                float dx = (float) Math.sin(a), dy = -(float) Math.cos(a), tx = 1062, ty = 578;
                dashLine(k, tx + dx * 215, ty + dy * 215, tx + dx * 320, ty + dy * 320, 11, 0xDDFFFFFF);
                bubble(k, tx + dx * 140, ty + dy * 140, R, base[2]);
                // 掉下来的小泡泡
                float[][] dr = {{1430, 470, 30}, {1500, 540, 24}, {1390, 580, 20}, {1530, 440, 18}};
                for (int i = 0; i < dr.length; i++) bubble(k, dr[i][0], dr[i][1], dr[i][2], base[i % 2 == 0 ? 5 : 1]);
                k.spark(1460, 400, 34, 0xFFFFFFFF);
                launcher(k, 1000, 770, 1.35f, 18, base[1]);
                Toon kid = new Toon();
                kid.hairStyle = Toon.HAIR_PIGTAIL; kid.hair = 0xFF3E2723; kid.shirt = 0xFFFF7FAA; kid.pants = 0xFF8E6CEF;
                kid.shoes = 0xFFFFFFFF; kid.skirt = true; kid.rebuild();
                kid.pose = Toon.WAVE; kid.lookFront = true;
                Kit.warm(kid, 0.7f);
                k.toon(kid, 420, 850, 560);
            }
        });

        // ───────── 落方块：戴粉帽子的男孩挥手，右边一摞彩色方块，T 块正往下落 ─────────
        out.add(new Cover() {
            public String id() { return "tvblocks"; }
            public void draw(Kit k) {
                k.bg(0xFF1C2457, 0xFF3D55A8);
                k.blob(1450, 120, 220, 0x16FFFFFF);
                k.blob(160, 780, 260, 0x14FFFFFF);
                for (int i = 0; i < 10; i++) k.spark((i * 293 + 60) % 1540 + 30, (i * 157 + 40) % 380 + 30, 7 + (i % 3) * 4, 0x88FFFFFF);
                int[] col = {0xFFF06292, 0xFF4DB6AC, 0xFFAED581, 0xFFFFB74D, 0xFF9575CD, 0xFF4FC3F7, 0xFFFF8A65};
                float c0 = 820, floor = 840, z = 88;
                soft(k, c0 - 18, 150, c0 + 8 * z + 18, floor + 18, 30, 0x40000A30);
                int[][] st = {
                        {1, 1, 2, 2, 3, 6, 6, 5},
                        {1, 0, 0, 2, 3, 3, -1, 5},
                        {0, 0, -1, -1, -1, 3, 5, 5},
                        {-1, -1, -1, -1, -1, -1, -1, 5}};
                for (int r = 1; r < st.length; r++)
                    for (int c = 0; c < 8; c++) if (st[r][c] >= 0) block(k, c0 + c * z, floor - (r + 1) * z, z, col[st[r][c]]);
                glowBar(k, c0 - 10, floor - z - 8, c0 + 8 * z + 10, floor + 8, 0xFFFFFFFF);
                for (int c = 0; c < 8; c++) block(k, c0 + c * z, floor - z, z, col[st[0][c]]);
                k.spark(c0 - 10, floor - z / 2, 34, 0xFFFFFFFF);
                k.spark(c0 + 8 * z + 10, floor - z / 2, 34, 0xFFFFFFFF);
                float tx = c0 + 2 * z, ty = 300;
                for (int i = 0; i < 3; i++) {
                    float x = tx + i * z + z / 2;
                    vline(k, x, ty - 150 + i * 20, ty - 40, 8, 0x66FFFFFF);
                }
                block(k, tx, ty, z, col[4]); block(k, tx + z, ty, z, col[4]); block(k, tx + 2 * z, ty, z, col[4]);
                block(k, tx + z, ty + z, z, col[4]);
                Toon kid = new Toon();
                kid.shirt = 0xFF26A69A; kid.pants = 0xFF3F51B5; kid.shoes = 0xFFFFB74D;
                kid.hairStyle = Toon.HAIR_SPIKY; kid.hat = Toon.HAT_CAP; kid.hatColor = 0xFFF06292; kid.rebuild();
                kid.pose = Toon.WAVE; kid.lookFront = true;
                Kit.warm(kid, 0.7f);
                k.toon(kid, 400, 850, 580);
            }
        });

        // ───────── 贪吃蛇：圆滚滚的绿蛇盘着身子，吐着舌头盯住大红苹果，青蛙在旁边加油 ─────────
        out.add(new Cover() {
            public String id() { return "tvsnake"; }
            public void draw(Kit k) {
                k.bg(0xFF1B5466, 0xFF34A3A0);
                k.p.setColor(0x22FFFFFF);
                for (int x = 60; x < 1600; x += 80) for (int y = 60; y < 900; y += 80) k.c.drawCircle(k.X(x), k.Y(y), 5 * k.s, k.p);
                k.blob(1250, 400, 260, 0x22FFF59D);
                k.blob(1250, 400, 190, 0x22FFF59D);
                apple(k, 1250, 420, 130);
                k.spark(1080, 250, 28, 0xFFFFFFFF); k.spark(1420, 560, 22, 0xFFFFFFFF); k.spark(1410, 250, 16, 0xFFFFF59D);
                Path body = new Path();
                body.moveTo(k.X(140), k.Y(690));
                body.cubicTo(k.X(330), k.Y(800), k.X(700), k.Y(800), k.X(730), k.Y(660));
                body.cubicTo(k.X(760), k.Y(500), k.X(430), k.Y(560), k.X(410), k.Y(410));
                body.cubicTo(k.X(395), k.Y(305), k.X(500), k.Y(260), k.X(600), k.Y(290));
                snakeBody(k, body, 52, 120, 0xFF2E7D32, 0xFFB2FF59);
                snakeHead(k, 660, 305, 122);
                Critter frog = Critter.frog();
                frog.pose = Toon.HAPPY; frog.lookFront = true;
                Kit.warm(frog, 0.5f);
                k.critter(frog, 1350, 860, 300);
            }
        });

        // ───────── 滚滚球：橙色笑脸球在砖台上滚，右边的饼干在发光，旁边一个木箱 ─────────
        out.add(new Cover() {
            public String id() { return "tvroll"; }
            public void draw(Kit k) {
                k.bg(0xFFFFA86B, 0xFFFFE3C4);
                k.blob(1320, 170, 150, 0x55FFF3B0);
                k.blob(1320, 170, 110, 0x88FFF3B0);
                cloud(k, 380, 170, 240, 0xCCFFFFFF); cloud(k, 900, 110, 170, 0xAAFFFFFF);
                float top = 720;
                for (int i = -1; i < 9; i++) k.box(i * 200 + 4, top + 16, i * 200 + 196, top + 120, 18, 0xFF8D5A3B);
                for (int i = -1; i < 9; i++) k.box(i * 200 - 96, top + 128, i * 200 + 96, top + 240, 18, 0xFF7A4A30);
                k.box(-20, top - 6, 1620, top + 30, 16, 0xFF8BCF4E);
                crate(k, 1330, top - 190, 190);
                k.blob(1130, top - 110, 140, 0x55FFF176);
                k.blob(1130, top - 110, 105, 0x66FFF176);
                cookie(k, 1130, top - 110, 92);
                k.spark(1020, top - 260, 26, 0xFFFFFFFF); k.spark(1240, top - 250, 20, 0xFFFFFFFF);
                float R = 215, bx = 560, by = top - R;
                k.shadow(bx, top + 4, R * 0.85f, 20);
                k.speed(bx - R - 30, by - 70, 3, 0xAAFFFFFF);
                for (int i = 0; i < 3; i++) k.blob(bx - R + 10 - i * 70, top - 18 - i * 6, 26 - i * 6, 0xCCFFFFFF);
                rollBall(k, bx, by, R, 0.5f);
            }
        });

        // ───────── 小机器人编程：机器人举着小爪，头顶一串指令积木，绿格子路通向红旗和星星 ─────────
        out.add(new Cover() {
            public String id() { return "tvrobot"; }
            public void draw(Kit k) {
                k.bg(0xFF2A56C6, 0xFF79B4F7);
                k.blob(1460, 120, 200, 0x1AFFFFFF);
                k.blob(120, 120, 140, 0x1AFFFFFF);
                k.ground(760, 14, 0xFF5E9E3E);
                for (int i = 0; i < 6; i++) {
                    float x = 720 + i * 140;
                    k.box(x, 770, x + 126, 830, 14, i % 2 == 0 ? 0xFF9CCC65 : 0xFF8BC34A);
                }
                flag(k, 1430, 770, 230, 0xFFFF5252);
                k.star(1180, 680, 52, 0xFFFFD54F);
                k.spark(1250, 610, 18, 0xFFFFFFFF);
                int[] oc = {0xFF42A5F5, 0xFF42A5F5, 0xFFAB47BC, 0xFF66BB6A};
                int[] ops = {0, 0, 1, 3};
                bx(k, 760, 170, 1480, 370, 40, 0xFFEAF2FF, 7);
                for (int i = 0; i < 4; i++) {
                    float x = 790 + i * 172;
                    bx(k, x, 200, x + 150, 340, 30, oc[i], 6);
                    opIcon(k, ops[i], x + 75, 270, 1);
                }
                robot(k, 470, 820, 620);
            }
        });

        // ───────── 七巧板：丸子头小姑娘开心，右边七块板拼成正方形，最上面的大三角正往里放 ─────────
        out.add(new Cover() {
            public String id() { return "tvtangram"; }
            public void draw(Kit k) {
                k.bg(0xFF3CC6D0, 0xFFC4F3EE);
                k.blob(1480, 830, 280, 0x26FFFFFF);
                k.blob(180, 120, 160, 0x26FFFFFF);
                int[] col = {0xFFEF5350, 0xFF42A5F5, 0xFF66BB6A, 0xFFFFCA28, 0xFFAB47BC, 0xFFFF9800, 0xFFEC407A};
                float u = 132, ox = 880, oy = 250;
                float[][] pcs = {
                        {0, 0, 2, 2, 0, 4},
                        {0, 0, 4, 0, 2, 2},
                        {2, 2, 3, 1, 3, 3},
                        {0, 4, 1, 3, 2, 4},
                        {2, 2, 3, 3, 2, 4, 1, 3},
                        {4, 0, 4, 2, 3, 3, 3, 1}};
                int[] pc = {1, 2, 3, 6, 4, 5};   // 中三角（红）在小姑娘手里
                soft(k, ox - 6, oy + 14, ox + 4 * u + 22, oy + 4 * u + 30, 20, 0x33006064);
                Path slot = poly(k, ox + 4 * u, oy + 4 * u, ox + 2 * u, oy + 4 * u, ox + 4 * u, oy + 2 * u);
                k.p.setStyle(Paint.Style.FILL); k.p.setColor(0x88FFFFFF); k.c.drawPath(slot, k.p);
                k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(8 * k.s); k.p.setColor(0xCCFFFFFF);
                k.p.setPathEffect(new DashPathEffect(new float[]{18 * k.s, 14 * k.s}, 0));
                k.c.drawPath(slot, k.p); k.p.setPathEffect(null); k.p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < pcs.length; i++) {
                    float[] q = pcs[i];
                    float[] v = new float[q.length];
                    for (int j = 0; j < q.length; j += 2) { v[j] = ox + q[j] * u; v[j + 1] = oy + q[j + 1] * u; }
                    shp(k, poly(k, v), col[pc[i]], 8);
                }
                k.spark(ox + 4 * u + 50, oy - 110, 30, 0xFFFFFFFF);
                k.spark(ox - 40, oy - 60, 22, 0xFFFFFFFF);
                Toon kid = new Toon();
                kid.hairStyle = Toon.HAIR_BUN; kid.hair = 0xFF8D6E63; kid.shirt = 0xFFFFCA28; kid.pants = 0xFF26A69A;
                kid.shoes = 0xFFFF7043; kid.skirt = true; kid.rebuild();
                kid.pose = Toon.HAPPY; kid.lookFront = true;
                kid.holding = true; kid.aim = 22;
                final int red = col[0];
                kid.hand = new Toon.Hand() { public void draw(android.graphics.Canvas c, Paint p) {
                    Path tri = new Path();
                    tri.moveTo(-22, 14); tri.lineTo(76, 14); tri.lineTo(76, -84); tri.close();
                    lshape(c, p, tri, red, 3.4f);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.4f); p.setColor(0xBEFFFFFF); p.setStrokeCap(Paint.Cap.ROUND);
                    c.drawLine(40, -30, 60, -50, p); p.setStyle(Paint.Style.FILL);
                } };
                Kit.warm(kid, 0.8f);
                k.toon(kid, 380, 840, 580);
            }
        });

        // ───────── 一笔画：小黄鸡站在点上，身后拖出一条彩虹线，小房子还剩几条白虚线没画 ─────────
        out.add(new Cover() {
            public String id() { return "tvoneline"; }
            public void draw(Kit k) {
                k.bg(0xFF8EDDB8, 0xFFE4FAEC);
                k.blob(1480, 110, 200, 0x33FFFFFF);
                cloud(k, 260, 150, 220, 0xDDFFFFFF);
                cloud(k, 1480, 640, 160, 0x99FFFFFF);
                float[] A = {1420, 790}, B = {800, 790}, C = {800, 470}, D = {1420, 470}, E = {1110, 190};
                float lw = 30;
                dashLine(k, A[0], A[1], B[0], B[1], lw * 0.7f, 0xDDFFFFFF);
                dashLine(k, C[0], C[1], B[0], B[1], lw * 0.7f, 0xDDFFFFFF);
                dashLine(k, A[0], A[1], C[0], C[1], lw * 0.7f, 0xDDFFFFFF);
                float[][] seq = {A, D, E, C, D, B};
                for (int i = 0; i < seq.length - 1; i++) {
                    int c = Color.HSVToColor(new float[]{(i * 52) % 360, 0.75f, 1f});
                    thick(k, seq[i][0], seq[i][1], seq[i + 1][0], seq[i + 1][1], lw, c);
                }
                float[][] vs = {A, B, C, D, E};
                for (float[] v : vs) dot(k, v[0], v[1], 24, v == B ? 0xFFFF7043 : OL);
                k.spark(E[0] + 70, E[1] - 40, 26, 0xFFFFFFFF);
                k.spark(D[0] + 70, D[1] - 50, 20, 0xFFFFFFFF);
                Critter chick = Critter.chick();
                chick.pose = Toon.HAPPY; chick.lookFront = true;
                Kit.warm(chick, 0.6f);
                k.critter(chick, 590, 850, 500);
            }
        });

        // ───────── 颜色排排队：小姑娘欢呼，试管里的彩球排好了队，一颗球正跳进试管 ─────────
        out.add(new Cover() {
            public String id() { return "tvsort"; }
            public void draw(Kit k) {
                k.bg(0xFFB892EE, 0xFFF2E8FF);
                k.blob(1450, 100, 210, 0x30FFFFFF);
                k.blob(150, 760, 250, 0x26FFFFFF);
                int RED = 0xFFEF5350, ORA = 0xFFFFA726, BLU = 0xFF42A5F5, GRN = 0xFF66BB6A;
                int[][] tubes = {{RED, RED, RED, RED}, {ORA, ORA, ORA, ORA}, {BLU, BLU, BLU}, {GRN, GRN, GRN}};
                float shelf = 800, tw = 136, th = 470, br = 52;
                k.box(760, shelf - 6, 1520, shelf + 34, 18, 0xFFB07A4F);
                for (int i = 0; i < 4; i++) {
                    float x = 850 + i * 180;
                    tube(k, x, shelf - 12, tw, th, tubes[i], br);
                }
                k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(7 * k.s); k.p.setColor(0xCCFFFFFF); k.p.setStrokeCap(Paint.Cap.ROUND);
                k.p.setPathEffect(new DashPathEffect(new float[]{16 * k.s, 16 * k.s}, 0));
                Path arc = new Path();
                arc.moveTo(k.X(640), k.Y(250)); arc.quadTo(k.X(950), k.Y(40), k.X(1210), k.Y(250));
                k.c.drawPath(arc, k.p); k.p.setPathEffect(null); k.p.setStyle(Paint.Style.FILL);
                k.spark(850 - 20, shelf - th - 70, 30, 0xFFFFFFFF);
                k.spark(850 + 180 + 30, shelf - th - 40, 22, 0xFFFFFFFF);
                Toon kid = new Toon();
                kid.hair = 0xFF4E342E; kid.shirt = 0xFFAB47BC; kid.pants = 0xFF5C6BC0; kid.shoes = 0xFFFFCA28;
                kid.hairStyle = Toon.HAIR_PIGTAIL; kid.skirt = true; kid.rebuild();
                kid.pose = Toon.HAPPY; kid.lookFront = true;
                kid.holding = true; kid.aim = 40;
                final int blu = BLU;
                kid.hand = new Toon.Hand() { public void draw(android.graphics.Canvas c, Paint p) { lball(c, p, 16, -4, 18, blu, 3.4f); } };
                Kit.warm(kid, 0.8f);
                k.toon(kid, 380, 840, 580);
            }
        });

        // ───────── 跟我学：猫头鹰老师挥着指挥棒，四只小动物在彩色泡泡里唱歌 ─────────
        out.add(new Cover() {
            public String id() { return "tvsimon"; }
            public void draw(Kit k) {
                k.bg(0xFFFFF0C8, 0xFFD6EEFF);
                int[] pad = {0xFFFFD54F, 0xFF66BB6A, 0xFFF48FB1, 0xFF4FC3F7};
                k.blob(120, 150, 130, 0x33F48FB1); k.blob(700, 90, 80, 0x33FFD54F);
                k.blob(80, 760, 150, 0x334FC3F7); k.blob(1540, 860, 170, 0x3366BB6A);
                float cx = 1170, cy = 450, d = 235;
                float[][] pos = {{cx, cy - d}, {cx + d, cy}, {cx, cy + d}, {cx - d, cy}};
                k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(10 * k.s); k.p.setColor(0x44FFFFFF);
                k.c.drawCircle(k.X(cx), k.Y(cy), d * k.s, k.p); k.p.setStyle(Paint.Style.FILL);
                Critter[] pets = new Critter[4];
                pets[0] = Critter.chick();
                pets[1] = Critter.frog();
                Critter pig = new Critter();
                pig.body = 0xFFF48FB1; pig.belly = 0xFFFCE4EC; pig.inner = 0xFFF06292;
                pig.ears = Critter.EAR_CAT; pig.tail = Critter.TAIL_CAT; pig.snout = true; pig.rebuild();
                pets[2] = pig;
                Critter whale = new Critter();
                whale.body = 0xFF4FC3F7; whale.belly = 0xFFE1F5FE; whale.shape = Critter.SHAPE_BLOB;
                whale.ears = Critter.EAR_NONE; whale.tail = Critter.TAIL_NONE; whale.legs = 0; whale.rebuild();
                pets[3] = whale;
                for (int i = 0; i < 4; i++) {
                    float x = pos[i][0], y = pos[i][1];
                    boolean sing = i == 1;
                    if (sing) k.blob(x, y, 160, 0x55FFFFFF);
                    k.ball(x, y, 128, Toon.light(pad[i], sing ? 0.25f : 0.5f));
                    pets[i].lookFront = true;
                    pets[i].shadow = false;
                    pets[i].pose = sing ? Toon.HAPPY : Toon.IDLE;
                    Kit.warm(pets[i], 0.4f);
                    k.critter(pets[i], x, y + 100, 200);
                }
                note(k, cx + d + 120, cy - 150, 46, 0xFF66BB6A);
                note(k, cx + d - 30, cy - 220, 34, 0xFFFF8A65);
                Critter owl = new Critter();
                owl.body = 0xFF8D6E63; owl.belly = 0xFFD7CCC8; owl.inner = 0xFFBCAAA4; owl.accent = 0xFFFFA726;
                owl.shape = Critter.SHAPE_BLOB; owl.ears = Critter.EAR_CAT; owl.tail = Critter.TAIL_NONE;
                owl.beak = true; owl.wings = true; owl.rebuild();
                owl.lookFront = true; owl.view = Toon.VIEW_FRONT; owl.pose = Toon.IDLE; owl.mood = Toon.JOY;
                Kit.warm(owl, 0.5f);
                float ox = 430, foot = 820, H = 560, f = H / 250f;
                k.critter(owl, ox, foot, H);
                baton(k, ox + 74 * f, foot - 92 * f + 40 * f, f, -40);
                note(k, 200, 300, 40, 0xFFAB47BC);
                note(k, 740, 240, 36, 0xFF42A5F5);
            }
        });

        // ───────── 记忆翻牌：小姑娘和小猫开心，右边一摞翻牌，两张小猫牌配上了 ─────────
        out.add(new Cover() {
            public String id() { return "tvmemory"; }
            public void draw(Kit k) {
                k.bg(0xFFFF7E6B, 0xFFFFCBA4);
                k.blob(1480, 100, 220, 0x26FFFFFF);
                k.blob(140, 140, 120, 0x26FFFFFF);
                k.blob(820, 900, 240, 0x22FFFFFF);
                float cw = 190, ch = 250;
                float[][] cs = {{900, 150, -6}, {1110, 140, 4}, {1320, 160, -3}, {900, 470, 5}, {1110, 480, -4}, {1320, 470, 6}};
                for (int i = 0; i < cs.length; i++) {
                    float x = cs[i][0], y = cs[i][1];
                    k.c.save();
                    k.c.rotate(cs[i][2], k.X(x + cw / 2), k.Y(y + ch / 2));
                    if (i == 0 || i == 5) {
                        glowBox(k, x, y, x + cw, y + ch, 0xFFFFF176);
                        bx(k, x, y, x + cw, y + ch, 26, 0xFFFFFFFF, 7);
                        Critter cat = Critter.cat();
                        cat.pose = Toon.HAPPY; cat.lookFront = true; cat.shadow = false;
                        Kit.warm(cat, i == 0 ? 0.3f : 0.55f);
                        k.critter(cat, x + cw / 2, y + ch - 30, 175);
                    } else if (i == 4) {
                        k.c.scale(0.35f, 1, k.X(x + cw / 2), k.Y(y + ch / 2));
                        cardBack(k, x, y, cw, ch);
                    } else cardBack(k, x, y, cw, ch);
                    k.c.restore();
                }
                k.spark(880, 140, 30, 0xFFFFFFFF); k.spark(1530, 720, 30, 0xFFFFFFFF);
                k.spark(1210, 450, 20, 0xFFFFFFFF);
                Toon kid = new Toon();
                kid.hairStyle = Toon.HAIR_PIGTAIL; kid.skirt = true;
                kid.shirt = 0xFFFF7FAA; kid.pants = 0xFF8E6CEF; kid.shoes = 0xFFFFFFFF; kid.hair = 0xFF3E2723; kid.rebuild();
                kid.pose = Toon.HAPPY; kid.lookFront = true;
                kid.holding = true; kid.aim = 35;
                final Critter cc = Critter.cat();
                cc.pose = Toon.HAPPY; cc.lookFront = true; cc.shadow = false;
                Kit.warm(cc, 0.6f);
                kid.hand = new Toon.Hand() { public void draw(android.graphics.Canvas c, Paint p) {
                    c.save(); c.rotate(35);
                    Path cd = new Path();
                    cd.addRoundRect(new RectF(2, -52, 70, 36), 10, 10, Path.Direction.CW);
                    lshape(c, p, cd, 0xFFFFFFFF, 3.4f);
                    cc.draw(c, 36, 26, 58);
                    c.restore();
                } };
                Kit.warm(kid, 0.8f);
                k.toon(kid, 340, 840, 560);
                Critter pet = Critter.cat();
                pet.pose = Toon.HAPPY; pet.lookFront = true;
                Kit.warm(pet, 0.4f);
                k.critter(pet, 640, 850, 230);
            }
        });

        // ───────── 五子棋：男孩欢呼，木棋盘上五颗黑子连成一线在发光，小熊吃惊 ─────────
        out.add(new Cover() {
            public String id() { return "tvgomoku"; }
            public void draw(Kit k) {
                k.bg(0xFF3FB98A, 0xFFC6F0D8);
                k.blob(1500, 90, 200, 0x26FFFFFF);
                k.blob(120, 130, 130, 0x26FFFFFF);
                float bx = 1110, by = 450, bs = 640;
                k.c.save();
                k.c.rotate(-6, k.X(bx), k.Y(by));
                soft(k, bx - bs / 2 + 14, by - bs / 2 + 22, bx + bs / 2 + 14, by + bs / 2 + 22, 34, 0x40204030);
                bx(k, bx - bs / 2, by - bs / 2, bx + bs / 2, by + bs / 2, 34, 0xFFE9B96E, 9);
                int n = 9;
                float g = (bs - 90) / (n - 1), x0 = bx - bs / 2 + 45, y0 = by - bs / 2 + 45;
                k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(3.5f * k.s); k.p.setColor(0xFF8A5A2B);
                for (int i = 0; i < n; i++) {
                    k.c.drawLine(k.X(x0), k.Y(y0 + i * g), k.X(x0 + (n - 1) * g), k.Y(y0 + i * g), k.p);
                    k.c.drawLine(k.X(x0 + i * g), k.Y(y0), k.X(x0 + i * g), k.Y(y0 + (n - 1) * g), k.p);
                }
                k.p.setStyle(Paint.Style.FILL);
                int[][] wh = {{3, 2}, {5, 3}, {2, 5}, {6, 6}, {4, 6}};
                for (int[] w : wh) stone(k, x0 + w[0] * g, y0 + w[1] * g, g * 0.43f, false);
                glowLine(k, x0 + 1 * g, y0 + 1 * g, x0 + 5 * g, y0 + 5 * g, g * 1.0f, 0xFFFFF176);
                for (int i = 1; i <= 5; i++) stone(k, x0 + i * g, y0 + i * g, g * 0.45f, true);
                k.c.restore();
                k.spark(1450, 170, 30, 0xFFFFFFFF); k.spark(800, 160, 24, 0xFFFFFFFF);
                Toon kid = new Toon();
                kid.pose = Toon.HAPPY; kid.lookFront = true;
                kid.holding = true; kid.aim = 25;
                kid.hand = new Toon.Hand() { public void draw(android.graphics.Canvas c, Paint p) { lball(c, p, 14, -6, 15, 0xFF2E2A33, 3.4f); } };
                Kit.warm(kid, 0.8f);
                k.toon(kid, 390, 840, 580);
                Critter bear = Critter.bear();
                bear.pose = Toon.IDLE; bear.mood = Toon.WOW; bear.lookFront = true;
                Kit.warm(bear, 0.4f);
                k.critter(bear, 1470, 880, 250);
            }
        });

        // ───────── 飞行棋：小姑娘欢呼，大骰子翻着跟头，红色飞机棋沿虚线飞起来 ─────────
        out.add(new Cover() {
            public String id() { return "tvludo"; }
            public void draw(Kit k) {
                k.bg(0xFFFFC93C, 0xFFFFF1C2);
                k.blob(1480, 110, 220, 0x40FFFFFF);
                cloud(k, 300, 150, 220, 0xDDFFFFFF);
                cloud(k, 1200, 120, 170, 0xBBFFFFFF);
                int[] colr = {0xFFEF5350, 0xFFFFC107, 0xFF42A5F5, 0xFF66BB6A};
                for (int i = 0; i < 9; i++) {
                    float x = 640 + i * 112, y = 690 - (float) Math.sin(i * 0.5f) * 18;
                    k.box(x, y, x + 100, y + 100, 20, Toon.light(colr[i % 4], 0.35f));
                }
                token(k, 1088, 690 - (float) Math.sin(4 * 0.5f) * 18 + 44, 60, colr[2], 30);
                token(k, 1424, 690 - (float) Math.sin(7 * 0.5f) * 18 + 44, 60, colr[3], -20);
                k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(8 * k.s); k.p.setColor(0xCCFFFFFF);
                k.p.setPathEffect(new DashPathEffect(new float[]{18 * k.s, 16 * k.s}, 0));
                Path tr = new Path();
                tr.moveTo(k.X(752), k.Y(720)); tr.quadTo(k.X(880), k.Y(440), k.X(1160), k.Y(430));
                k.c.drawPath(tr, k.p); k.p.setPathEffect(null); k.p.setStyle(Paint.Style.FILL);
                token(k, 1260, 420, 105, colr[0], 70);
                dice(k, 880, 280, 190, 16, 6);
                k.spark(1400, 300, 30, 0xFFFFFFFF); k.spark(740, 140, 22, 0xFFFFFFFF);
                Toon kid = new Toon();
                kid.shirt = 0xFF42A5F5; kid.pants = 0xFF5C6BC0; kid.shoes = 0xFFEF5350;
                kid.hair = 0xFF3E2723; kid.hairStyle = Toon.HAIR_PIGTAIL; kid.skirt = true; kid.rebuild();
                kid.pose = Toon.HAPPY; kid.lookFront = true;
                kid.holding = true; kid.aim = 60;
                Kit.warm(kid, 0.8f);
                k.toon(kid, 380, 840, 580);
            }
        });
    }

    // =====================================================================
    //  私有画法
    // =====================================================================

    /** 和 Kit.shape 一样的风格，但描边宽度可调（大物件描边要粗一点，约为尺寸的 2%）。 */
    static void shp(Kit k, Path pt, int fill, float sw) {
        Paint p = k.p;
        p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(sw * k.s); p.setColor(OL);
        k.c.drawPath(pt, p);
        p.setStyle(Paint.Style.FILL); p.setColor(fill);
        k.c.drawPath(pt, p);
        RectF r = new RectF();
        pt.computeBounds(r, true);
        p.setShader(Toon.shading(r.left, r.top, r.right, r.bottom));
        k.c.drawPath(pt, p);
        p.setShader(null);
    }

    static void bx(Kit k, float l, float t, float r, float b, float rad, int fill, float sw) {
        Path p = new Path();
        p.addRoundRect(new RectF(k.X(l), k.Y(t), k.X(r), k.Y(b)), rad * k.s, rad * k.s, Path.Direction.CW);
        shp(k, p, fill, sw);
    }

    static void bl(Kit k, float x, float y, float rad, int fill, float sw) {
        Path p = new Path();
        p.addCircle(k.X(x), k.Y(y), rad * k.s, Path.Direction.CW);
        shp(k, p, fill, sw);
        k.highlight(x - rad * 0.35f, y - rad * 0.4f, rad * 0.32f);
    }

    /** 没有描边的半透明圆角块（底板、影子）。 */
    static void soft(Kit k, float l, float t, float r, float b, float rad, int color) {
        k.p.setStyle(Paint.Style.FILL); k.p.setColor(color);
        k.c.drawRoundRect(new RectF(k.X(l), k.Y(t), k.X(r), k.Y(b)), rad * k.s, rad * k.s, k.p);
    }

    /** 自己的云（Kit.cloud 会把坐标换算两次，这里不用它）。 */
    static void cloud(Kit k, float x, float y, float w, int color) {
        float q = w / 200f;
        k.p.setStyle(Paint.Style.FILL); k.p.setColor(color);
        k.c.drawCircle(k.X(x - 50 * q), k.Y(y + 10 * q), 38 * q * k.s, k.p);
        k.c.drawCircle(k.X(x), k.Y(y - 12 * q), 52 * q * k.s, k.p);
        k.c.drawCircle(k.X(x + 55 * q), k.Y(y + 8 * q), 40 * q * k.s, k.p);
        RectF r = new RectF(k.X(x - 85 * q), k.Y(y + 6 * q), k.X(x + 92 * q), k.Y(y + 48 * q));
        k.c.drawRoundRect(r, 22 * q * k.s, 22 * q * k.s, k.p);
    }

    static Path poly(Kit k, float... v) {
        Path p = new Path();
        p.moveTo(k.X(v[0]), k.Y(v[1]));
        for (int i = 2; i < v.length; i += 2) p.lineTo(k.X(v[i]), k.Y(v[i + 1]));
        p.close();
        return p;
    }

    /** 带描边的粗线（圆头）。 */
    static void thick(Kit k, float x1, float y1, float x2, float y2, float w, int color) {
        Paint p = k.p;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(OL); p.setStrokeWidth((w + 10) * k.s);
        k.c.drawLine(k.X(x1), k.Y(y1), k.X(x2), k.Y(y2), p);
        p.setColor(color); p.setStrokeWidth(w * k.s);
        k.c.drawLine(k.X(x1), k.Y(y1), k.X(x2), k.Y(y2), p);
        p.setColor(0x55FFFFFF); p.setStrokeWidth(w * 0.3f * k.s);
        float dy = -w * 0.18f;
        k.c.drawLine(k.X(x1), k.Y(y1 + dy), k.X(x2), k.Y(y2 + dy), p);
        p.setStyle(Paint.Style.FILL);
    }

    static void dashRect(Kit k, float l, float t, float r, float b, float rad, int color) {
        Paint p = k.p;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7 * k.s); p.setColor(color); p.setStrokeCap(Paint.Cap.ROUND);
        p.setPathEffect(new DashPathEffect(new float[]{18 * k.s, 14 * k.s}, 0));
        k.c.drawRoundRect(new RectF(k.X(l), k.Y(t), k.X(r), k.Y(b)), rad * k.s, rad * k.s, p);
        p.setPathEffect(null); p.setStyle(Paint.Style.FILL);
    }

    static void vline(Kit k, float x, float y1, float y2, float w, int color) {
        k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeCap(Paint.Cap.ROUND); k.p.setStrokeWidth(w * k.s); k.p.setColor(color);
        k.c.drawLine(k.X(x), k.Y(y1), k.X(x), k.Y(y2), k.p);
        k.p.setStyle(Paint.Style.FILL);
    }

    static void dashLine(Kit k, float x1, float y1, float x2, float y2, float w, int color) {
        Paint p = k.p;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(w * k.s); p.setColor(color);
        p.setPathEffect(new DashPathEffect(new float[]{w * 0.9f * k.s, w * 1.6f * k.s}, 0));
        k.c.drawLine(k.X(x1), k.Y(y1), k.X(x2), k.Y(y2), p);
        p.setPathEffect(null); p.setStyle(Paint.Style.FILL);
    }

    /** 白色顶点圆（一笔画）。 */
    static void dot(Kit k, float x, float y, float r, int ring) {
        k.p.setStyle(Paint.Style.FILL); k.p.setColor(0x40000000);
        k.c.drawCircle(k.X(x), k.Y(y + 5), r * k.s, k.p);
        k.p.setColor(Color.WHITE);
        k.c.drawCircle(k.X(x), k.Y(y), r * k.s, k.p);
        k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(7 * k.s); k.p.setColor(ring);
        k.c.drawCircle(k.X(x), k.Y(y), r * k.s, k.p);
        k.p.setStyle(Paint.Style.FILL);
    }

    /** 柔光圆角条。 */
    static void glowBar(Kit k, float l, float t, float r, float b, int color) {
        k.p.setStyle(Paint.Style.FILL);
        for (int i = 3; i >= 1; i--) {
            k.p.setColor((color & 0x00FFFFFF) | ((30 + (3 - i) * 30) << 24));
            float e = i * 12;
            RectF rr = new RectF(k.X(l - e), k.Y(t - e), k.X(r + e), k.Y(b + e));
            k.c.drawRoundRect(rr, (30 + e) * k.s, (30 + e) * k.s, k.p);
        }
    }

    static void glowBox(Kit k, float l, float t, float r, float b, int color) { glowBar(k, l, t, r, b, color); }

    static void glowLine(Kit k, float x1, float y1, float x2, float y2, float w, int color) {
        k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 3; i >= 1; i--) {
            k.p.setColor((color & 0x00FFFFFF) | ((40 + (3 - i) * 40) << 24));
            k.p.setStrokeWidth((w + i * 26) * k.s);
            k.c.drawLine(k.X(x1), k.Y(y1), k.X(x2), k.Y(y2), k.p);
        }
        k.p.setStyle(Paint.Style.FILL);
    }

    // ---- 消消乐的水果 ----
    static void fruit(Kit k, int kind, float x, float y, float r) {
        switch (kind) {
            case 0:
                apple(k, x, y, r);
                break;
            case 1: {
                k.ball(x, y, r, 0xFFFF9800);
                leaf(k, x + r * 0.1f, y - r * 0.95f, r * 0.45f, 20);
                k.p.setColor(0x66C66900);
                k.c.drawCircle(k.X(x), k.Y(y - r * 0.8f), r * 0.08f * k.s, k.p);
                break;
            }
            case 2: {
                Path p = new Path();
                RectF o = new RectF(k.X(x - r * 1.05f), k.Y(y - r * 0.75f), k.X(x + r * 1.05f), k.Y(y + r * 0.75f));
                p.addOval(o, Path.Direction.CW);
                p.addCircle(k.X(x - r * 1.0f), k.Y(y), r * 0.18f * k.s, Path.Direction.CW);
                p.addCircle(k.X(x + r * 1.0f), k.Y(y), r * 0.18f * k.s, Path.Direction.CW);
                k.c.save(); k.c.rotate(-20, k.X(x), k.Y(y));
                k.shape(p, 0xFFFFD600);
                k.highlight(x - r * 0.35f, y - r * 0.3f, r * 0.3f);
                k.c.restore();
                break;
            }
            case 3: {
                Path p = new Path();
                RectF o = new RectF(k.X(x - r * 1.1f), k.Y(y - r * 1.25f), k.X(x + r * 1.1f), k.Y(y + r * 0.95f));
                p.arcTo(o, 0, 180); p.close();
                k.shape(p, 0xFF43A047);
                Path q = new Path();
                RectF o2 = new RectF(k.X(x - r * 0.92f), k.Y(y - r * 1.07f), k.X(x + r * 0.92f), k.Y(y + r * 0.72f));
                q.arcTo(o2, 0, 180); q.close();
                k.p.setStyle(Paint.Style.FILL); k.p.setColor(0xFFFF5252); k.c.drawPath(q, k.p);
                k.p.setColor(0xFF3A2420);
                float[][] sd = {{-0.45f, 0}, {0, 0.25f}, {0.45f, 0}, {-0.2f, 0.5f}, {0.25f, 0.5f}};
                for (float[] s : sd) k.c.drawOval(new RectF(k.X(x + s[0] * r - r * 0.06f), k.Y(y - r * 0.1f + s[1] * r - r * 0.1f), k.X(x + s[0] * r + r * 0.06f), k.Y(y - r * 0.1f + s[1] * r + r * 0.1f)), k.p);
                break;
            }
            case 4: {
                float[][] g = {{-0.45f, -0.45f}, {0.0f, -0.5f}, {0.45f, -0.45f}, {-0.25f, 0.0f}, {0.25f, 0.0f}, {0, 0.48f}};
                for (float[] q : g) k.ball(x + q[0] * r, y + q[1] * r + r * 0.1f, r * 0.36f, 0xFFAB47BC);
                leaf(k, x + r * 0.2f, y - r * 0.95f, r * 0.42f, -10);
                break;
            }
            default: {
                k.ball(x, y, r, 0xFFFF8FAB);
                k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(4 * k.s); k.p.setColor(0x88C2185B);
                RectF o = new RectF(k.X(x - r * 0.6f), k.Y(y - r * 0.9f), k.X(x + r * 0.2f), k.Y(y + r * 0.6f));
                k.c.drawArc(o, -60, 100, false, k.p); k.p.setStyle(Paint.Style.FILL);
                leaf(k, x + r * 0.15f, y - r * 0.95f, r * 0.45f, 25);
            }
        }
    }

    // ---- 手里拿的东西：Toon.Hand 的本地坐标（+x 是手臂伸出去的方向） ----
    static void lshape(android.graphics.Canvas c, Paint p, Path pt, int fill, float sw) {
        p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(sw); p.setColor(OL);
        c.drawPath(pt, p);
        p.setStyle(Paint.Style.FILL); p.setColor(fill);
        c.drawPath(pt, p);
        RectF r = new RectF();
        pt.computeBounds(r, true);
        p.setShader(Toon.shading(r.left, r.top, r.right, r.bottom));
        c.drawPath(pt, p);
        p.setShader(null);
    }

    static void lball(android.graphics.Canvas c, Paint p, float x, float y, float r, int fill, float sw) {
        Path pt = new Path();
        pt.addCircle(x, y, r, Path.Direction.CW);
        lshape(c, p, pt, fill, sw);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(sw * 0.9f);
        p.setColor(0xBEFFFFFF);
        float l = r * 0.32f, hx = x - r * 0.35f, hy = y - r * 0.4f;
        c.drawArc(new RectF(hx - l, hy - l, hx + l, hy + l), 200, 70, false, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** 苹果（像素坐标）。 */
    static void appleL(android.graphics.Canvas c, Paint p, float X, float Y, float R, float sw) {
        Path st = new Path();
        st.addRoundRect(new RectF(X - R * 0.07f, Y - R * 1.28f, X + R * 0.07f, Y - R * 0.7f), R * 0.06f, R * 0.06f, Path.Direction.CW);
        lshape(c, p, st, 0xFF6D4C41, sw * 0.8f);
        c.save();
        c.rotate(-10, X + R * 0.18f, Y - R * 1.1f);
        Path lf = new Path();
        float lx = X + R * 0.18f, ly = Y - R * 1.1f, L = R * 0.5f;
        lf.moveTo(lx, ly); lf.quadTo(lx + L * 0.5f, ly - L * 0.45f, lx + L, ly); lf.quadTo(lx + L * 0.5f, ly + L * 0.45f, lx, ly); lf.close();
        lshape(c, p, lf, 0xFF7CB342, sw * 0.8f);
        c.restore();
        Path pa = new Path();
        pa.moveTo(X, Y - R * 0.72f);
        pa.cubicTo(X + R * 0.5f, Y - R * 1.12f, X + R * 1.15f, Y - R * 0.75f, X + R * 1.0f, Y + R * 0.05f);
        pa.cubicTo(X + R * 0.9f, Y + R * 0.75f, X + R * 0.45f, Y + R * 1.05f, X, Y + R * 0.9f);
        pa.cubicTo(X - R * 0.45f, Y + R * 1.05f, X - R * 0.9f, Y + R * 0.75f, X - R * 1.0f, Y + R * 0.05f);
        pa.cubicTo(X - R * 1.15f, Y - R * 0.75f, X - R * 0.5f, Y - R * 1.12f, X, Y - R * 0.72f);
        pa.close();
        lshape(c, p, pa, 0xFFFF4D4D, sw);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(sw);
        p.setColor(0xBEFFFFFF);
        float l = R * 0.35f, hx = X - R * 0.35f, hy = Y - R * 0.2f;
        c.drawArc(new RectF(hx - l, hy - l, hx + l, hy + l), 200, 70, false, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xCCFFFFFF);
        c.drawCircle(X - R * 0.55f, Y - R * 0.4f, R * 0.1f, p);
    }

    static void apple(Kit k, float x, float y, float r) {
        appleL(k.c, k.p, k.X(x), k.Y(y), r * k.s, Math.max(5, r * 0.06f) * k.s);
    }

    static void leaf(Kit k, float x, float y, float len, float rot) {
        k.c.save();
        k.c.rotate(rot - 30, k.X(x), k.Y(y));
        Path p = new Path();
        float X = k.X(x), Y = k.Y(y), L = len * k.s;
        p.moveTo(X, Y);
        p.quadTo(X + L * 0.5f, Y - L * 0.45f, X + L, Y);
        p.quadTo(X + L * 0.5f, Y + L * 0.45f, X, Y);
        p.close();
        k.shape(p, 0xFF7CB342);
        k.c.restore();
    }

    // ---- 泡泡 ----
    static void bubble(Kit k, float x, float y, float r, int color) {
        k.ball(x, y, r, color);
        k.p.setColor(0x66FFFFFF);
        k.c.drawOval(new RectF(k.X(x - r * 0.62f), k.Y(y - r * 0.68f), k.X(x - r * 0.12f), k.Y(y - r * 0.32f)), k.p);
        k.p.setColor(0xEEFFFFFF);
        k.c.drawCircle(k.X(x - r * 0.42f), k.Y(y - r * 0.5f), r * 0.12f * k.s, k.p);
    }

    /** 云朵发射器：底座在 (x, y)，sc 放大，aim 角度（度，向右为正）。 */
    static void launcher(Kit k, float x, float y, float sc, float aim, int ammo) {
        k.c.save();
        k.c.rotate(aim, k.X(x), k.Y(y));
        float m = 70 * sc;
        k.box(x - 32 * sc, y - m - 70 * sc, x + 32 * sc, y, 26 * sc, 0xFF90CAF9);
        for (int i = 0; i < 3; i++) {
            float yy = y - m - 40 * sc + i * 22 * sc;
            k.p.setColor(0xFF64B5F6);
            k.c.drawRect(k.X(x - 27 * sc), k.Y(yy), k.X(x + 27 * sc), k.Y(yy + 8 * sc), k.p);
        }
        bubble(k, x, y - m - 80 * sc, 44 * sc, ammo);
        k.c.restore();
        float[][] cc = {{-60, 34, 40}, {60, 34, 40}, {0, 14, 58}};
        Paint p = k.p;
        p.setStyle(Paint.Style.FILL);
        for (int pass = 0; pass < 2; pass++) {
            float o = pass == 0 ? 6 : 0;
            p.setColor(pass == 0 ? OL : Color.WHITE);
            for (float[] q : cc) k.c.drawCircle(k.X(x + q[0] * sc), k.Y(y + q[1] * sc), (q[2] + o) * sc * k.s, p);
            RectF r = new RectF(k.X(x - (92 + o) * sc), k.Y(y + (30 - o) * sc), k.X(x + (92 + o) * sc), k.Y(y + (74 + o) * sc));
            k.c.drawRoundRect(r, (22 + o) * sc * k.s, (22 + o) * sc * k.s, p);
        }
        p.setColor(0xFFE3ECFA);
        k.c.drawRoundRect(new RectF(k.X(x - 88 * sc), k.Y(y + 58 * sc), k.X(x + 88 * sc), k.Y(y + 72 * sc)), 8 * sc * k.s, 8 * sc * k.s, p);
        p.setColor(0xFF37474F);
        k.c.drawOval(new RectF(k.X(x - 28 * sc), k.Y(y + 22 * sc), k.X(x - 16 * sc), k.Y(y + 38 * sc)), p);
        k.c.drawOval(new RectF(k.X(x + 16 * sc), k.Y(y + 22 * sc), k.X(x + 28 * sc), k.Y(y + 38 * sc)), p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4.5f * sc * k.s); p.setStrokeCap(Paint.Cap.ROUND);
        k.c.drawArc(new RectF(k.X(x - 12 * sc), k.Y(y + 34 * sc), k.X(x + 12 * sc), k.Y(y + 50 * sc)), 20, 140, false, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFCDD2);
        k.c.drawCircle(k.X(x - 42 * sc), k.Y(y + 46 * sc), 9 * sc * k.s, p);
        k.c.drawCircle(k.X(x + 42 * sc), k.Y(y + 46 * sc), 9 * sc * k.s, p);
    }

    // ---- 方块 ----
    static void block(Kit k, float l, float t, float z, int color) {
        float g = 4;
        k.box(l + g, t + g, l + z - g, t + z - g, 16, color);
        k.p.setColor(0x55FFFFFF);
        k.c.drawRoundRect(new RectF(k.X(l + 16), k.Y(t + 14), k.X(l + z - 16), k.Y(t + 26)), 6 * k.s, 6 * k.s, k.p);
    }

    // ---- 蛇 ----
    static void snakeBody(Kit k, Path path, float tailR, float headR, int tailC, int headC) {
        PathMeasure pm = new PathMeasure(path, false);
        float len = pm.getLength();
        int n = 120;
        float[] pt = new float[2];
        float[] xs = new float[n + 1], ys = new float[n + 1];
        for (int i = 0; i <= n; i++) { pm.getPosTan(len * i / n, pt, null); xs[i] = pt[0]; ys[i] = pt[1]; }
        Paint p = k.p;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int pass = 0; pass < 3; pass++)
            for (int i = 0; i < n; i++) {
                float u = i / (float) n;
                float w = 2 * (tailR + (headR - tailR) * (float) Math.sqrt(u)) * k.s;
                float lift = 0;
                if (pass == 0) { p.setColor(OL); w += 10 * k.s; }
                else if (pass == 1) p.setColor(mix(tailC, headC, u));
                else { p.setColor(mix(mix(tailC, headC, u), 0xFFFFFFFF, 0.38f)); w *= 0.26f; lift = -w * 1.1f; }
                p.setStrokeWidth(w);
                k.c.drawLine(xs[i], ys[i] + lift, xs[i + 1], ys[i + 1] + lift, p);
            }
        p.setStyle(Paint.Style.FILL);
        for (int i = 10; i < n - 6; i += 12) {
            float u = i / (float) n;
            float r = (tailR + (headR - tailR) * (float) Math.sqrt(u)) * 0.32f * k.s;
            p.setColor(0x40FFFF8D);
            k.c.drawCircle(xs[i], ys[i], r, p);
        }
    }

    static void snakeHead(Kit k, float x, float y, float r) {
        Paint p = k.p;
        Path t = new Path();
        float X = k.X(x), Y = k.Y(y), R = r * k.s;
        t.moveTo(X + R * 0.8f, Y + R * 0.28f);
        t.lineTo(X + R * 1.45f, Y + R * 0.3f);
        t.lineTo(X + R * 1.65f, Y + R * 0.12f);
        t.lineTo(X + R * 1.55f, Y + R * 0.36f);
        t.lineTo(X + R * 1.68f, Y + R * 0.55f);
        t.lineTo(X + R * 1.43f, Y + R * 0.42f);
        t.lineTo(X + R * 0.8f, Y + R * 0.42f);
        t.close();
        shp(k, t, 0xFFFF5370, 7);
        Path h = new Path();
        h.addOval(new RectF(X - R * 1.05f, Y - R * 0.9f, X + R * 1.1f, Y + R * 0.85f), Path.Direction.CW);
        shp(k, h, 0xFFB2FF59, 9);
        k.highlight(x - r * 0.4f, y - r * 0.35f, r * 0.4f);
        for (int i = -1; i <= 1; i += 2) {
            float ex = x + r * 0.15f + i * r * 0.42f, ey = y - r * 0.3f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(OL);
            k.c.drawCircle(k.X(ex), k.Y(ey), r * 0.3f * k.s, p);
            p.setColor(Color.WHITE);
            k.c.drawCircle(k.X(ex), k.Y(ey), r * 0.25f * k.s, p);
            p.setColor(0xFF3A2420);
            k.c.drawCircle(k.X(ex + r * 0.09f), k.Y(ey + r * 0.02f), r * 0.15f * k.s, p);
            p.setColor(Color.WHITE);
            k.c.drawCircle(k.X(ex + r * 0.04f), k.Y(ey - r * 0.05f), r * 0.055f * k.s, p);
        }
        p.setColor(0x80FF7F96);
        k.c.drawOval(new RectF(k.X(x - r * 0.75f), k.Y(y + r * 0.1f), k.X(x - r * 0.4f), k.Y(y + r * 0.3f)), p);
        k.c.drawOval(new RectF(k.X(x + r * 0.6f), k.Y(y + r * 0.08f), k.X(x + r * 0.92f), k.Y(y + r * 0.28f)), p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6 * k.s); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(OL);
        k.c.drawArc(new RectF(k.X(x - r * 0.1f), k.Y(y), k.X(x + r * 0.5f), k.Y(y + r * 0.42f)), 20, 140, false, p);
        p.setStyle(Paint.Style.FILL);
    }

    // ---- 滚滚球 ----
    static void rollBall(Kit k, float x, float y, float r, float rot) {
        bl(k, x, y, r, 0xFFFF9F1C, 10);
        Paint p = k.p;
        for (int i = 0; i < 3; i++) {
            double a = rot + i * Math.PI * 2 / 3;
            p.setColor(0x70FFE082);
            k.c.drawCircle(k.X(x + (float) Math.cos(a) * r * 0.62f), k.Y(y + (float) Math.sin(a) * r * 0.62f), r * 0.13f * k.s, p);
        }
        p.setColor(0x99FFFFFF);
        k.c.drawOval(new RectF(k.X(x - r * 0.6f), k.Y(y - r * 0.72f), k.X(x - r * 0.12f), k.Y(y - r * 0.44f)), p);
        float ex = r * 0.16f;
        p.setColor(OL);
        k.c.drawOval(new RectF(k.X(x + ex - r * 0.36f), k.Y(y - r * 0.22f), k.X(x + ex - r * 0.16f), k.Y(y + r * 0.08f)), p);
        k.c.drawOval(new RectF(k.X(x + ex + r * 0.16f), k.Y(y - r * 0.22f), k.X(x + ex + r * 0.36f), k.Y(y + r * 0.08f)), p);
        p.setColor(Color.WHITE);
        k.c.drawCircle(k.X(x + ex - r * 0.23f), k.Y(y - r * 0.13f), r * 0.045f * k.s, p);
        k.c.drawCircle(k.X(x + ex + r * 0.29f), k.Y(y - r * 0.13f), r * 0.045f * k.s, p);
        p.setColor(0xCCFF7043);
        k.c.drawCircle(k.X(x + ex - r * 0.5f), k.Y(y + r * 0.2f), r * 0.1f * k.s, p);
        k.c.drawCircle(k.X(x + ex + r * 0.5f), k.Y(y + r * 0.2f), r * 0.1f * k.s, p);
        Path m = new Path();
        m.moveTo(k.X(x + ex - r * 0.18f), k.Y(y + r * 0.14f));
        m.quadTo(k.X(x + ex), k.Y(y + r * 0.5f), k.X(x + ex + r * 0.18f), k.Y(y + r * 0.14f));
        m.close();
        shp(k, m, 0xFF7A2E3A, 7);
    }

    static void cookie(Kit k, float x, float y, float r) {
        bl(k, x, y, r, 0xFFD79B55, 7);
        k.p.setColor(0xFF5D4037);
        float[][] ch = {{-0.4f, -0.3f, 0.13f}, {0.3f, -0.4f, 0.11f}, {0.1f, 0.2f, 0.14f}, {-0.35f, 0.4f, 0.1f}, {0.5f, 0.25f, 0.09f}};
        for (float[] q : ch) k.c.drawCircle(k.X(x + q[0] * r), k.Y(y + q[1] * r), q[2] * r * k.s, k.p);
    }

    static void crate(Kit k, float l, float t, float z) {
        bx(k, l, t, l + z, t + z, 18, 0xFFCD853F, 7);
        k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(12 * k.s); k.p.setStrokeCap(Paint.Cap.ROUND); k.p.setColor(0xFFA0642D);
        k.c.drawRect(k.X(l + z * 0.16f), k.Y(t + z * 0.16f), k.X(l + z * 0.84f), k.Y(t + z * 0.84f), k.p);
        k.c.drawLine(k.X(l + z * 0.16f), k.Y(t + z * 0.16f), k.X(l + z * 0.84f), k.Y(t + z * 0.84f), k.p);
        k.p.setStyle(Paint.Style.FILL);
    }

    // ---- 机器人 ----
    /** 正面的小机器人：脚底在 (x, foot)，总高 H（含天线）。 */
    static void robot(Kit k, float x, float foot, float H) {
        float u = H / 560f;
        k.shadow(x, foot, 230 * u, 22 * u);
        float bt = foot - 400 * u, bb = foot - 30 * u, bw = 190 * u;
        k.box(x - 10 * u, bt - 110 * u, x + 10 * u, bt + 10 * u, 8 * u, 0xFF90A4AE);
        k.ball(x, bt - 120 * u, 38 * u, 0xFFFF5252);
        bx(k, x - bw - 56 * u, bt + 120 * u, x - bw + 20 * u, foot, 22 * u, 0xFF37474F, 8);
        bx(k, x + bw - 20 * u, bt + 120 * u, x + bw + 56 * u, foot, 22 * u, 0xFF37474F, 8);
        for (int i = 0; i < 3; i++) {
            float yy = bt + 170 * u + i * 70 * u;
            k.p.setColor(0xFF546E7A);
            k.c.drawRoundRect(new RectF(k.X(x - bw - 46 * u), k.Y(yy), k.X(x - bw + 10 * u), k.Y(yy + 22 * u)), 8 * k.s, 8 * k.s, k.p);
            k.c.drawRoundRect(new RectF(k.X(x + bw - 10 * u), k.Y(yy), k.X(x + bw + 46 * u), k.Y(yy + 22 * u)), 8 * k.s, 8 * k.s, k.p);
        }
        k.c.save();
        k.c.rotate(-35, k.X(x + bw), k.Y(bt + 200 * u));
        bx(k, x + bw - 10 * u, bt + 184 * u, x + bw + 140 * u, bt + 216 * u, 16 * u, 0xFFFF7043, 7);
        bl(k, x + bw + 140 * u, bt + 200 * u, 30 * u, 0xFFFF8A65, 7);
        float px = x + bw + 150 * u, py = bt + 200 * u;
        shp(k, poly(k, px, py - 18 * u, px + 70 * u, py - 50 * u, px + 86 * u, py - 30 * u, px + 22 * u, py - 2 * u), 0xFFFF7043, 7);
        shp(k, poly(k, px, py + 18 * u, px + 70 * u, py + 50 * u, px + 86 * u, py + 30 * u, px + 22 * u, py + 2 * u), 0xFFFF7043, 7);
        k.c.restore();
        bx(k, x - bw, bt, x + bw, bb, 90 * u, 0xFFECEFF1, 9);
        k.p.setColor(0x22283040);
        k.c.drawRoundRect(new RectF(k.X(x - bw + 20 * u), k.Y(bb - 110 * u), k.X(x + bw - 20 * u), k.Y(bb - 16 * u)), 60 * u * k.s, 60 * u * k.s, k.p);
        bx(k, x - 140 * u, bt + 45 * u, x + 140 * u, bt + 200 * u, 48 * u, 0xFF263238, 7);
        Paint p = k.p;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0x6600E5FF);
        p.setStrokeWidth(34 * u * k.s);
        k.c.drawArc(new RectF(k.X(x - 100 * u), k.Y(bt + 90 * u), k.X(x - 30 * u), k.Y(bt + 160 * u)), 180, 180, false, p);
        k.c.drawArc(new RectF(k.X(x + 30 * u), k.Y(bt + 90 * u), k.X(x + 100 * u), k.Y(bt + 160 * u)), 180, 180, false, p);
        p.setColor(0xFF00E5FF);
        p.setStrokeWidth(18 * u * k.s);
        k.c.drawArc(new RectF(k.X(x - 100 * u), k.Y(bt + 90 * u), k.X(x - 30 * u), k.Y(bt + 160 * u)), 180, 180, false, p);
        k.c.drawArc(new RectF(k.X(x + 30 * u), k.Y(bt + 90 * u), k.X(x + 100 * u), k.Y(bt + 160 * u)), 180, 180, false, p);
        p.setStyle(Paint.Style.FILL);
        int[] lc = {0xFFFF5252, 0xFFFFD54F, 0xFF66BB6A};
        for (int i = 0; i < 3; i++) k.ball(x - 60 * u + i * 60 * u, bt + 265 * u, 20 * u, lc[i]);
    }

    /** 指令积木里的白色图标：0 前进 1 左转 3 跳。 */
    static void opIcon(Kit k, int op, float x, float y, float z) {
        Path p;
        switch (op) {
            case 0:
                p = poly(k, x, y - 50 * z, x + 42 * z, y - 6 * z, x + 16 * z, y - 6 * z, x + 16 * z, y + 46 * z,
                        x - 16 * z, y + 46 * z, x - 16 * z, y - 6 * z, x - 42 * z, y - 6 * z);
                break;
            case 1: {
                Paint pp = k.p;
                pp.setStyle(Paint.Style.STROKE); pp.setStrokeCap(Paint.Cap.ROUND); pp.setStrokeWidth(26 * z * k.s); pp.setColor(Color.WHITE);
                k.c.drawArc(new RectF(k.X(x - 30 * z), k.Y(y - 20 * z), k.X(x + 30 * z), k.Y(y + 40 * z)), 0, -110, false, pp);
                k.c.drawLine(k.X(x + 30 * z), k.Y(y + 10 * z), k.X(x + 30 * z), k.Y(y + 44 * z), pp);
                pp.setStyle(Paint.Style.FILL);
                p = poly(k, x - 46 * z, y - 24 * z, x - 6 * z, y - 50 * z, x - 6 * z, y + 2 * z);
                break;
            }
            default: {
                Paint pp = k.p;
                pp.setStyle(Paint.Style.STROKE); pp.setStrokeCap(Paint.Cap.ROUND); pp.setStrokeWidth(22 * z * k.s); pp.setColor(Color.WHITE);
                k.c.drawArc(new RectF(k.X(x - 40 * z), k.Y(y - 34 * z), k.X(x + 40 * z), k.Y(y + 46 * z)), 180, 120, false, pp);
                pp.setStyle(Paint.Style.FILL);
                p = poly(k, x + 46 * z, y - 30 * z, x + 4 * z, y - 46 * z, x + 20 * z, y - 4 * z);
                k.p.setColor(Color.WHITE);
                k.c.drawRoundRect(new RectF(k.X(x - 46 * z), k.Y(y + 34 * z), k.X(x + 46 * z), k.Y(y + 48 * z)), 7 * k.s, 7 * k.s, k.p);
            }
        }
        k.p.setStyle(Paint.Style.FILL); k.p.setColor(Color.WHITE);
        k.c.drawPath(p, k.p);
    }

    static void flag(Kit k, float x, float foot, float h, int color) {
        k.shadow(x + 10, foot, 50, 10);
        k.box(x - 8, foot - h, x + 8, foot, 6, 0xFFE0E0E0);
        Path f = new Path();
        float t = foot - h + 8;
        f.moveTo(k.X(x + 8), k.Y(t));
        f.quadTo(k.X(x + 70), k.Y(t + 10), k.X(x + 130), k.Y(t + 45));
        f.quadTo(k.X(x + 70), k.Y(t + 80), k.X(x + 8), k.Y(t + 95));
        f.close();
        k.shape(f, color);
        k.ball(x, foot - h - 4, 14, 0xFFFFD54F);
    }

    // ---- 试管 ----
    static void tube(Kit k, float cx, float bottom, float w, float h, int[] balls, float br) {
        float l = cx - w / 2, r = cx + w / 2, t = bottom - h;
        Path p = new Path();
        RectF o = new RectF(k.X(l), k.Y(t), k.X(r), k.Y(bottom));
        float rad = w / 2 * k.s;
        p.addRoundRect(o, new float[]{12 * k.s, 12 * k.s, 12 * k.s, 12 * k.s, rad, rad, rad, rad}, Path.Direction.CW);
        Paint pp = k.p;
        pp.setStyle(Paint.Style.FILL); pp.setColor(0x55FFFFFF);
        k.c.drawPath(p, pp);
        for (int i = 0; i < balls.length; i++) k.ball(cx, bottom - br - 10 - i * (2 * br + 6), br, balls[i]);
        pp.setStyle(Paint.Style.STROKE); pp.setStrokeWidth(7 * k.s); pp.setColor(OL); pp.setStrokeJoin(Paint.Join.ROUND);
        k.c.drawPath(p, pp);
        pp.setColor(0x99FFFFFF); pp.setStrokeWidth(10 * k.s); pp.setStrokeCap(Paint.Cap.ROUND);
        k.c.drawLine(k.X(l + 18), k.Y(t + 40), k.X(l + 18), k.Y(bottom - 60), pp);
        pp.setStyle(Paint.Style.FILL);
        k.box(l - 12, t - 12, r + 12, t + 14, 10, 0xFFF5F5F5);
        if (balls.length == 4) k.star(cx, t - 60, 30, 0xFFFFD54F);
    }

    // ---- 音符 / 指挥棒 ----
    static void note(Kit k, float x, float y, float z, int color) {
        Path p = new Path();
        float X = k.X(x), Y = k.Y(y), Z = z * k.s;
        RectF head = new RectF(X - Z * 0.75f, Y - Z * 0.5f, X + Z * 0.55f, Y + Z * 0.5f);
        k.c.save(); k.c.rotate(-20, X, Y);
        p.addOval(head, Path.Direction.CW);
        p.addRect(X + Z * 0.35f, Y - Z * 2.2f, X + Z * 0.58f, Y, Path.Direction.CW);
        Path fl = new Path();
        fl.moveTo(X + Z * 0.35f, Y - Z * 2.2f);
        fl.quadTo(X + Z * 1.4f, Y - Z * 1.8f, X + Z * 1.1f, Y - Z * 1.0f);
        fl.quadTo(X + Z * 1.0f, Y - Z * 1.5f, X + Z * 0.5f, Y - Z * 1.55f);
        fl.close();
        p.addPath(fl);
        k.shape(p, color);
        k.c.restore();
    }

    static void baton(Kit k, float x, float y, float f, float swing) {
        k.c.save();
        k.c.translate(k.X(x), k.Y(y));
        k.c.scale(f * k.s, f * k.s);
        k.c.rotate(30 + swing);
        Paint p = k.p;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(13); p.setColor(OL);
        k.c.drawLine(0, 0, 60, -50, p);
        p.setStrokeWidth(5); p.setColor(Color.WHITE);
        k.c.drawLine(0, 0, 60, -50, p);
        p.setStyle(Paint.Style.FILL); p.setColor(OL);
        k.c.drawCircle(60, -50, 12, p);
        p.setColor(0xFFFFD54F);
        k.c.drawCircle(60, -50, 8, p);
        k.c.restore();
    }

    // ---- 翻牌 ----
    static void cardBack(Kit k, float x, float y, float w, float h) {
        bx(k, x, y, x + w, y + h, 26, 0xFF6271C8, 7);
        k.p.setColor(0x40FFFFFF);
        for (int a = 0; a < 3; a++)
            for (int b = 0; b < 4; b++)
                k.c.drawCircle(k.X(x + w / 2 + (a - 1) * w * 0.28f), k.Y(y + h * (0.2f + b * 0.2f)), w * 0.06f * k.s, k.p);
        k.star(x + w / 2, y + h / 2, w * 0.2f, 0xFFFFE082);
    }

    // ---- 棋子 ----
    static void stone(Kit k, float x, float y, float r, boolean black) {
        k.p.setColor(0x40201020);
        k.c.drawCircle(k.X(x + r * 0.1f), k.Y(y + r * 0.22f), r * 1.06f * k.s, k.p);
        k.ball(x, y, r, black ? 0xFF2E2A33 : 0xFFF7F5F2);
    }

    // ---- 飞行棋 ----
    static void token(Kit k, float x, float y, float r, int color, float angle) {
        k.shadow(x, y + r * 0.9f, r * 0.85f, r * 0.18f);
        bl(k, x, y, r, color, Math.max(5, r * 0.07f));
        k.c.save();
        k.c.translate(k.X(x), k.Y(y));
        k.c.rotate(angle);
        float q = r / 20f * k.s;
        k.c.scale(q, q);
        Paint p = k.p;
        p.setColor(Color.WHITE);
        k.c.drawRoundRect(new RectF(-3.5f, -15, 3.5f, 13), 3.5f, 3.5f, p);
        Path w = new Path();
        w.moveTo(-2.5f, -4); w.lineTo(-15, 3); w.lineTo(-15, 6.5f); w.lineTo(-2.5f, 3.5f);
        w.lineTo(2.5f, 3.5f); w.lineTo(15, 6.5f); w.lineTo(15, 3); w.lineTo(2.5f, -4); w.close();
        k.c.drawPath(w, p);
        w.reset();
        w.moveTo(-2, 8); w.lineTo(-7.5f, 13); w.lineTo(-7.5f, 15); w.lineTo(7.5f, 15); w.lineTo(7.5f, 13); w.lineTo(2, 8); w.close();
        k.c.drawPath(w, p);
        k.c.restore();
    }

    static void dice(Kit k, float x, float y, float z, float rot, int v) {
        k.c.save();
        k.c.rotate(rot, k.X(x), k.Y(y));
        soft(k, x - z / 2 + 10, y - z / 2 + 18, x + z / 2 + 10, y + z / 2 + 18, z * 0.22f, 0x33000000);
        bx(k, x - z / 2, y - z / 2, x + z / 2, y + z / 2, z * 0.22f, 0xFFFFFFFF, 8);
        float d = z * 0.27f, r = z * 0.085f;
        float[][] six = {{-1, -1}, {-1, 0}, {-1, 1}, {1, -1}, {1, 0}, {1, 1}};
        k.p.setColor(0xFFE53935);
        for (float[] q : six) k.c.drawCircle(k.X(x + q[0] * d), k.Y(y + q[1] * d), r * k.s, k.p);
        k.highlight(x - z * 0.3f, y - z * 0.3f, z * 0.12f);
        k.c.restore();
    }

    static int mix(int a, int b, float t) {
        return Color.argb(255,
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
}
