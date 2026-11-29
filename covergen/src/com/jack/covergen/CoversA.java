package com.jack.covergen;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.List;

/** 封面第 A 组：动作 / 跑酷 / 射击类。角色外观都照着各游戏源码里的设定。 */
final class CoversA {

    // ───────── 私有小工具（虚拟坐标 1600×900） ─────────

    /** 多边形物件：暖棕描边 + 填色 + 阴影。 */
    static void poly(Kit k, int col, float... v) {
        Path p = new Path();
        p.moveTo(k.X(v[0]), k.Y(v[1]));
        for (int i = 2; i < v.length; i += 2) p.lineTo(k.X(v[i]), k.Y(v[i + 1]));
        p.close();
        k.shape(p, col);
    }

    static void oval(Kit k, float l, float t, float r, float b, int col) {
        Path p = new Path();
        p.addOval(new RectF(k.X(l), k.Y(t), k.X(r), k.Y(b)), Path.Direction.CW);
        k.shape(p, col);
    }

    static void flat(Kit k, int col) { k.p.setShader(null); k.p.setStyle(Paint.Style.FILL); k.p.setColor(col); }

    static void frect(Kit k, float l, float t, float r, float b, float rad, int col) {
        flat(k, col);
        k.r.set(k.X(l), k.Y(t), k.X(r), k.Y(b));
        k.c.drawRoundRect(k.r, rad * k.s, rad * k.s, k.p);
    }

    static void fcirc(Kit k, float x, float y, float rad, int col) { flat(k, col); k.c.drawCircle(k.X(x), k.Y(y), rad * k.s, k.p); }

    static void foval(Kit k, float l, float t, float r, float b, int col) {
        flat(k, col);
        k.r.set(k.X(l), k.Y(t), k.X(r), k.Y(b));
        k.c.drawOval(k.r, k.p);
    }

    static void line(Kit k, float x0, float y0, float x1, float y1, float w, int col) {
        k.p.setShader(null); k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeCap(Paint.Cap.ROUND);
        k.p.setStrokeWidth(w * k.s); k.p.setColor(col);
        k.c.drawLine(k.X(x0), k.Y(y0), k.X(x1), k.Y(y1), k.p);
        k.p.setStyle(Paint.Style.FILL);
    }

    static Path union(Path p) { Path u = new Path(); u.op(p, new Path(), Path.Op.UNION); return u; }

    static Paint olPaint(float w) {
        Paint o = new Paint(Paint.ANTI_ALIAS_FLAG);
        o.setColor(Toon.OUTLINE); o.setStyle(Paint.Style.FILL_AND_STROKE); o.setStrokeWidth(w); o.setStrokeJoin(Paint.Join.ROUND);
        return o;
    }

    /** 金币（正面）。 */
    static void coin(Kit k, float x, float y, float r, float squash) {
        oval(k, x - r * squash, y - r, x + r * squash, y + r, 0xFFFFB300);
        foval(k, x - r * 0.66f * squash, y - r * 0.68f, x + r * 0.66f * squash, y + r * 0.68f, 0xFFFFE066);
        fcirc(k, x - r * 0.3f * squash, y - r * 0.35f, r * 0.17f, 0xCCFFFFFF);
    }

    /** 软软的云朵。 */
    static void puffCloud(Kit k, float x, float y, float w, int col) {
        float u = w / 200f;
        Path p = new Path();
        p.addCircle(k.X(x - 55 * u), k.Y(y + 8 * u), 38 * u * k.s, Path.Direction.CW);
        p.addCircle(k.X(x), k.Y(y - 18 * u), 55 * u * k.s, Path.Direction.CW);
        p.addCircle(k.X(x + 60 * u), k.Y(y + 6 * u), 40 * u * k.s, Path.Direction.CW);
        k.r.set(k.X(x - 90 * u), k.Y(y), k.X(x + 98 * u), k.Y(y + 46 * u));
        p.addRoundRect(k.r, 23 * u * k.s, 23 * u * k.s, Path.Direction.CW);
        flat(k, col);
        k.c.drawPath(union(p), k.p);
    }

    /** 起伏的山丘（填到 bottom）。 */
    static void hills(Kit k, float top, float amp, float wave, float phase, float bottom, int col) {
        Path p = new Path();
        p.moveTo(k.X(-20), k.Y(bottom));
        for (float x = -20; x <= 1620; x += 20) {
            float y = top + amp * (0.5f - 0.35f * (float) Math.sin((x + phase) / wave) - 0.3f * (float) Math.sin((x + phase) / (wave * 0.47f) + 1.3f));
            p.lineTo(k.X(x), k.Y(y));
        }
        p.lineTo(k.X(1620), k.Y(bottom));
        p.close();
        flat(k, col);
        k.c.drawPath(p, k.p);
    }

    // ───────── 封面 ─────────

    static void register(List<Cover> out) {

        // 跳跳冒险：薄荷绿小团子踩着红弹簧高高跳起，吃金币，紫色小豆虫在下面
        out.add(new Cover() {
            public String id() { return "tvhop"; }
            public void draw(Kit k) {
                k.bg(0xFF56B9F2, 0xFFE3F8F4);
                fcirc(k, 1360, 150, 120, 0x55FFF59D);
                fcirc(k, 1360, 150, 78, 0xFFFFEE58);
                puffCloud(k, 260, 150, 260, 0xEEFFFFFF);
                puffCloud(k, 980, 110, 200, 0xDDFFFFFF);
                hills(k, 520, 140, 160, 0, 900, 0xFFB5DFB0);
                hills(k, 610, 90, 110, 300, 900, 0xFF8FCB8C);
                // 草皮 + 土块地面
                frect(k, -20, 728, 1620, 920, 0, 0xFFA16E4C);
                for (int i = 0; i < 22; i++) fcirc(k, 30 + i * 76 + (i % 3) * 14, 800 + (i * 37 % 70), 9, 0xFF8D5E40);
                frect(k, -20, 712, 1620, 748, 0, 0xFF7CB342);
                for (int i = 0; i < 41; i++) fcirc(k, i * 40, 748, 20, 0xFF7CB342);
                frect(k, -20, 712, 1620, 724, 0, 0xFF9CCC65);
                // 木板平台 + 金币
                k.box(1010, 470, 1330, 500, 12, 0xFFBC8F62);
                frect(k, 1020, 474, 1320, 482, 4, 0xFFD7AF82);
                for (int i = 0; i < 4; i++) coin(k, 1060 + i * 75, 420, 26, i % 2 == 0 ? 0.85f : 0.55f);
                for (int i = 0; i < 4; i++) {
                    float t = i / 3f;
                    coin(k, 760 + i * 70, 300 - (float) Math.sin(t * Math.PI) * 60 + i * 10, 30, i == 2 ? 0.5f : 0.9f);
                }
                // 红弹簧
                k.box(400, 704, 560, 722, 6, 0xFF78909C);
                k.p.setShader(null); k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(12 * k.s); k.p.setColor(0xFFB0BEC5);
                k.p.setStrokeJoin(Paint.Join.ROUND);
                Path z = new Path();
                z.moveTo(k.X(480), k.Y(704));
                for (int i = 1; i <= 4; i++) z.lineTo(k.X(480 + (i % 2 == 0 ? -40 : 40)), k.Y(704 - i * 26));
                k.c.drawPath(z, k.p);
                k.p.setStyle(Paint.Style.FILL);
                k.box(392, 576, 568, 604, 12, 0xFFEF5350);
                frect(k, 410, 582, 500, 589, 3, 0x88FFFFFF);
                // 小豆虫
                Critter bug = new Critter();
                bug.body = 0xFF9575CD; bug.belly = 0xFFD1C4E9; bug.accent = 0xFFFF8A80;
                bug.shape = Critter.SHAPE_BLOB; bug.ears = Critter.EAR_ANTENNA; bug.tail = Critter.TAIL_NONE;
                bug.rebuild(); bug.pose = Toon.WALK; bug.face = -1;
                Kit.warm(bug, 0.5f);
                k.critter(bug, 1300, 726, 190);
                // 主角：小团子起跳
                Critter hero = new Critter();
                hero.body = 0xFF4DD0B4; hero.belly = 0xFFB2EBDC; hero.accent = 0xFF8BC34A;
                hero.shape = Critter.SHAPE_BLOB; hero.ears = Critter.EAR_ANTENNA; hero.tail = Critter.TAIL_NONE;
                hero.rebuild(); hero.pose = Toon.JUMP; hero.face = 1; hero.shadow = false;
                Kit.warm(hero, 0.6f);
                k.shadow(480, 726, 100, 15);
                k.critter(hero, 500, 590, 540);
                k.speed(300, 330, 3, 0xAAFFFFFF);
                k.spark(250, 330, 30, 0xFFFFFFFF); k.spark(860, 180, 24, 0xFFFFFFFF); k.spark(1480, 380, 26, 0xFFFFFFFF);
            }
        });

        // 小恐龙快跑：绿色小恐龙跃过开花仙人掌，草莓飘在空中，暖橙色天空
        out.add(new Cover() {
            public String id() { return "tvdino"; }
            public void draw(Kit k) {
                k.bg(0xFFFFB86B, 0xFFFFEBC8);
                fcirc(k, 1270, 240, 170, 0x44FFFFFF);
                fcirc(k, 1270, 240, 115, 0xFFFFF3A6);
                puffCloud(k, 300, 140, 220, 0xCCFFFFFF);
                puffCloud(k, 900, 90, 170, 0xAAFFFFFF);
                hills(k, 520, 150, 190, 80, 900, 0xFFD6A7DF);
                hills(k, 610, 90, 120, 500, 900, 0xFFC28FCF);
                frect(k, -20, 720, 1620, 920, 0, 0xFFBFA393);
                frect(k, -20, 706, 1620, 730, 0, 0xFF8BC34A);
                frect(k, -20, 706, 1620, 714, 0, 0xFFAED581);
                for (int i = 0; i < 10; i++) { frect(k, 40 + i * 170, 790, 100 + i * 170, 802, 6, 0xFFA1887F); frect(k, 120 + i * 170, 850, 146 + i * 170, 860, 5, 0xFFA1887F); }
                cactus(k, 410, 724, 150, 190);
                cactus(k, 1180, 724, 90, 150);
                k.box(1400, 650, 1540, 730, 34, 0xFF90A4AE);
                frect(k, 1418, 662, 1480, 676, 7, 0xFFCFD8DC);
                strawberry(k, 1060, 300, 62, -12);
                strawberry(k, 1320, 420, 50, 10);
                strawberry(k, 1460, 250, 44, -4);
                Critter d = Critter.dog();
                d.body = 0xFF66BB6A; d.belly = 0xFFDCEDC8; d.inner = 0xFF43A047; d.accent = 0xFFFFB74D;
                d.ears = Critter.EAR_HORNS; d.tail = Critter.TAIL_DOG; d.snout = true;
                d.rebuild(); d.pose = Toon.JUMP; d.face = 1; d.shadow = false;
                Kit.warm(d, 0.5f);
                k.shadow(480, 722, 110, 16);
                fcirc(k, 170, 690, 34, 0xCCF5EEE8); fcirc(k, 120, 700, 24, 0xAAF5EEE8); fcirc(k, 220, 705, 22, 0xAAF5EEE8);
                k.critter(d, 480, 520, 460);
                k.spark(160, 300, 28, 0xFFFFFFFF); k.spark(880, 160, 22, 0xFFFFFFFF);
            }
        });

        // 雪球小勇士：红毛线帽蓝外套的小朋友扔雪团，蘑菇团被雪裹住一半，旁边一个大雪球
        out.add(new Cover() {
            public String id() { return "tvsnow"; }
            public void draw(Kit k) {
                k.bg(0xFF7B98E6, 0xFFE2ECFF);
                fcirc(k, 1330, 150, 90, 0x40FFFFFF);
                fcirc(k, 1330, 150, 62, 0xFFFFF8D6);
                for (int i = 0; i < 9; i++) pine(k, 60 + i * 190 + (i % 2) * 40, 700, 150 + (i * 53 % 90), 0xFFA9BDEB, 0xFFF4F8FF);
                for (int i = 0; i < 6; i++) pine(k, 150 + i * 290, 730, 230 + (i * 71 % 80), 0xFF8EA8E2, 0xFFFFFFFF);
                hills(k, 720, 40, 140, 0, 920, 0xFFF7FAFF);
                frect(k, -20, 800, 1620, 920, 0, 0xFFEAF1FF);
                // 大雪球
                foval(k, 1240, 812, 1500, 836, 0x332C3A5A);
                k.box(1300, 790, 1350, 822, 14, 0xFFCDB9AE);
                k.box(1390, 790, 1440, 822, 14, 0xFFCDB9AE);
                k.ball(1370, 690, 128, 0xFFFFFFFF);
                fcirc(k, 1400, 720, 92, 0x3390CAF9);
                fcirc(k, 1360, 680, 92, 0xFFFFFFFF);
                k.highlight(1320, 640, 40);
                // 蘑菇团（被雪裹住一半）
                Critter m = Critter.slime(); m.ears = Critter.EAR_NONE; m.legs = 2;
                m.body = Color.rgb(255, 224, 178); m.belly = Toon.light(m.body, 0.55f); m.rebuild();
                m.pose = Toon.HURT; m.face = -1;
                Kit.warm(m, 0.4f);
                float mx = 1040, my = 800, ms = 300;
                k.critter(m, mx, my, ms);
                Canvas c = k.c;
                c.save();
                c.translate(k.X(mx), k.Y(my));
                float u = ms / 84f * k.s;
                c.scale(u, u);
                Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG); ol.setColor(Toon.OUTLINE);
                Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
                RectF rr = new RectF();
                rr.set(-35.5f, -73.5f, 35.5f, -34.5f); c.drawArc(rr, 180, 180, true, ol);
                pt.setColor(Color.rgb(229, 57, 53));
                rr.set(-32, -70, 32, -38); c.drawArc(rr, 180, 180, true, pt);
                pt.setColor(Color.WHITE);
                c.drawCircle(-14, -60, 5, pt); c.drawCircle(6, -64, 4, pt); c.drawCircle(20, -56, 4, pt);
                // 刚被砸中：头顶和身上糊着雪
                pt.setColor(Color.WHITE);
                c.drawCircle(-20, -50, 9, ol); c.drawCircle(-12, -54, 7, ol);
                c.drawCircle(-20, -50, 7.5f, pt); c.drawCircle(-12, -54, 5.6f, pt);
                c.drawCircle(18, -18, 8.5f, ol); c.drawCircle(18, -18, 7, pt);
                c.restore();
                // 飞出去的雪团
                for (int i = 0; i < 3; i++) {
                    float x = 700 + i * 110, y = 470 + i * 14;
                    line(k, x - 80, y, x - 30, y, 10, 0x88FFFFFF);
                    k.ball(x, y, 22 - i * 2, 0xFFFFFFFF);
                }
                // 主角
                Toon kid = new Toon();
                kid.shirt = Color.rgb(66, 165, 245); kid.hatColor = Color.rgb(239, 83, 80); kid.hat = Toon.HAT_BEANIE;
                kid.pants = 0xFF455A64; kid.shoes = Color.rgb(121, 85, 72); kid.hairStyle = Toon.HAIR_SHORT; kid.hair = 0xFF5D4037;
                kid.rebuild();
                kid.pose = Toon.IDLE; kid.face = 1; kid.holding = true; kid.aim = 8; kid.mood = Toon.EXCITED;
                kid.hand = new Toon.Hand() {
                    @Override public void draw(Canvas cc, Paint p) {
                        p.setStyle(Paint.Style.FILL);
                        p.setColor(Toon.OUTLINE); cc.drawCircle(14, 0, 17, p);
                        p.setColor(Color.WHITE); cc.drawCircle(14, 0, 14, p);
                        p.setColor(0x5590CAF9); cc.drawCircle(17, 4, 9, p);
                    }
                };
                Kit.warm(kid, 0.4f);
                k.toon(kid, 400, 820, 560);
                int[] fx = {120, 260, 520, 640, 900, 1180, 1500, 80, 760, 1540, 1000, 340};
                int[] fy = {120, 330, 90, 240, 170, 300, 260, 520, 360, 560, 80, 620};
                for (int i = 0; i < fx.length; i++) fcirc(k, fx[i], fy[i], 7 + i % 3 * 3, 0xEEFFFFFF);
                k.spark(860, 300, 26, 0xFFFFFFFF); k.spark(1180, 560, 22, 0xFFFFFFFF);
            }
        });

        // 扑扑小鸟：小黄鸡扇着翅膀，从两棵大树中间的空当钻过去
        out.add(new Cover() {
            public String id() { return "tvflap"; }
            public void draw(Kit k) {
                k.bg(0xFFFFC2B0, 0xFFB3E5FC);
                fcirc(k, 1240, 200, 130, 0x50FFFFFF);
                fcirc(k, 1240, 200, 84, 0xFFFFF59D);
                puffCloud(k, 300, 130, 240, 0xEEFFFFFF);
                puffCloud(k, 760, 240, 160, 0xCCFFFFFF);
                hills(k, 560, 170, 170, 0, 900, 0xFFC1A9E4);
                hills(k, 700, 60, 90, 200, 900, 0xFF81C784);
                for (int i = 0; i < 13; i++) fcirc(k, i * 130 - 20, 730 + (i % 3) * 10, 40 + (i * 7 % 18), 0xFF66BB6A);
                frect(k, -20, 800, 1620, 920, 0, 0xFF8D6E63);
                frect(k, -20, 790, 1620, 822, 0, 0xFF7CB342);
                tree(k, 860, 450, 400);
                tree(k, 1390, 330, 380);
                Critter b = Critter.chick();
                b.body = 0xFFFFD54F; b.belly = 0xFFFFECB3; b.accent = 0xFFFF7043; b.rebuild();
                b.shadow = false; b.pose = Toon.JUMP; b.face = 1;
                Kit.warm(b, 0.15f);
                Canvas c = k.c;
                c.save();
                c.rotate(-14, k.X(470), k.Y(470));
                k.critter(b, 470, 690, 500);
                c.restore();
                k.p.setShader(null); k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(9 * k.s); k.p.setStrokeCap(Paint.Cap.ROUND); k.p.setColor(0xCCFFFFFF);
                for (int i = 0; i < 3; i++) {
                    k.r.set(k.X(170 + i * 30), k.Y(380 + i * 70), k.X(330 + i * 30), k.Y(470 + i * 70));
                    k.c.drawArc(k.r, 150, 60, false, k.p);
                }
                k.p.setStyle(Paint.Style.FILL);
                k.spark(760, 300, 26, 0xFFFFFFFF); k.spark(170, 700, 20, 0xFFFFFFFF);
            }
        });

        // 三道快跑：红帽子小朋友在透视跑道上朝我们冲过来，金币一路排开，后面有大眼睛小矿车
        out.add(new Cover() {
            public String id() { return "tvlane"; }
            public void draw(Kit k) {
                final float HOR = 400;
                k.bg(0xFFFFB24D, 0xFFFFF0C8);
                fcirc(k, 800, HOR - 10, 180, 0x55FFFFFF);
                fcirc(k, 800, HOR - 10, 110, 0xFFFFF59D);
                puffCloud(k, 260, 150, 220, 0xDDFFFFFF);
                puffCloud(k, 1320, 110, 240, 0xDDFFFFFF);
                hills(k, HOR - 60, 70, 120, 0, 900, 0xFFB7D88A);
                frect(k, -20, HOR, 1620, 920, 0, 0xFF9CCC65);
                for (int b = 14; b >= 0; b--) {
                    float d0 = b, d1 = d0 + 1;
                    roadQuad(k, HOR, -1.15f, 1.15f, d0, d1, (b & 1) == 1 ? 0xFFEF5350 : 0xFFFFFFFF);
                    roadQuad(k, HOR, -1f, 1f, d0, d1, (b & 1) == 1 ? 0xFFA1887F : 0xFFAA9288);
                    if ((b & 1) == 0) {
                        roadQuad(k, HOR, -0.35f, -0.31f, d0, d0 + 0.6f, 0xCCFFFFFF);
                        roadQuad(k, HOR, 0.31f, 0.35f, d0, d0 + 0.6f, 0xCCFFFFFF);
                    }
                }
                for (int i = 3; i >= 0; i--) {
                    float d = 1.5f + i * 2.2f;
                    for (int sd = -1; sd <= 1; sd += 2) {
                        float sc = rs(d), x = 800 + sd * 1.6f * 820 * sc, y = HOR + 560 * sc;
                        k.box(x - 30 * sc, y - 270 * sc, x + 30 * sc, y, 4, 0xFF8D6E63);
                        k.ball(x, y - 360 * sc, 165 * sc, 0xFF66BB6A);
                    }
                }
                cart(k, 800 + 0.66f * 820 * rs(3.2f), HOR + 560 * rs(3.2f), rs(3.2f) * 3.1f);
                float[] cd = {1f, 2.5f, 4.5f, 7f};
                for (int i = 3; i >= 0; i--) {
                    float d = cd[i], sc = rs(d);
                    coin(k, 800, HOR + 560 * sc - 150 * sc, 70 * sc, 0.75f);
                }
                Toon r = new Toon();
                r.hat = Toon.HAT_CAP; r.hatColor = 0xFFE53935; r.hair = 0xFF5D4037;
                r.shirt = 0xFF1E88E5; r.pants = 0xFF37474F; r.shoes = 0xFFFFFFFF;
                r.shorts = true; r.lookFront = true; r.rebuild();
                r.pose = Toon.RUN; r.mood = Toon.JOY;
                Kit.warm(r, 0.37f);
                k.shadow(470, 860, 120, 18);
                k.toon(r, 470, 860, 560);
                for (int i = 0; i < 4; i++) {
                    line(k, 1240 + i * 40, 520 + i * 70, 1340 + i * 60, 560 + i * 90, 8, 0x99FFFFFF);
                    line(k, 120 - i * 20, 560 + i * 70, 40 - i * 30, 600 + i * 90, 8, 0x99FFFFFF);
                }
                k.spark(1180, 300, 26, 0xFFFFFFFF); k.spark(140, 330, 22, 0xFFFFFFFF);
            }
        });

        // 小鸭过马路：小黄鸭跳着过马路，下面是小汽车，上面是漂着木头和荷叶的小河
        out.add(new Cover() {
            public String id() { return "tvcross"; }
            public void draw(Kit k) {
                k.bg(0xFF9CCC65, 0xFF9CCC65);
                frect(k, -20, -20, 1620, 110, 0, 0xFF7CB342);
                for (int i = 0; i < 5; i++) {
                    float x = 160 + i * 320;
                    oval(k, x - 70, 30, x + 70, 90, 0xFF8D6E63);
                    foval(k, x - 50, 40, x + 50, 76, 0xFF5D4037);
                }
                frect(k, -20, 110, 1620, 420, 0, 0xFF4FC3F7);
                frect(k, -20, 110, 1620, 128, 0, 0xFF29B6F6);
                for (int i = 0; i < 12; i++) frect(k, 40 + i * 140 + (i % 2) * 50, 180 + (i % 3) * 90, 110 + i * 140 + (i % 2) * 50, 190 + (i % 3) * 90, 5, 0x66FFFFFF);
                log(k, 760, 1260, 200);
                log(k, -40, 300, 200);
                for (int i = 0; i < 4; i++) lily(k, 900 + i * 110, 340, (i % 2 == 1));
                lily(k, 120, 340, false); lily(k, 230, 340, true);
                frect(k, -20, 420, 1620, 500, 0, 0xFF9CCC65);
                frect(k, -20, 500, 1620, 800, 0, 0xFF78909C);
                frect(k, -20, 500, 1620, 512, 0, 0xFFB0BEC5);
                frect(k, -20, 788, 1620, 800, 0, 0xFFB0BEC5);
                for (int i = 0; i < 12; i++) frect(k, 30 + i * 140, 644, 110 + i * 140, 656, 6, 0xDDFFFFFF);
                car(k, 1080, 590, 1, 0xFFEF5350, 1.0f);
                car(k, 1420, 590, 1, 0xFFFFCA28, 0.9f);
                car(k, 900, 735, -1, 0xFF42A5F5, 1.0f);
                car(k, 120, 735, -1, 0xFFAB47BC, 0.9f);
                frect(k, -20, 800, 1620, 920, 0, 0xFF9CCC65);
                for (int i = 0; i < 10; i++) flower(k, 60 + i * 160, 850 + (i % 2) * 24, i % 2 == 0 ? 0xFFFFFFFF : 0xFFF8BBD0);
                Critter d = Critter.chick();
                d.body = 0xFFFFEB3B; d.belly = 0xFFFFF9C4; d.accent = 0xFFFF9800; d.rebuild();
                d.pose = Toon.JUMP; d.lookFront = true; d.shadow = false; d.mood = Toon.EXCITED;
                Kit.warm(d, 0.2f);
                k.shadow(520, 770, 110, 18);
                k.critter(d, 520, 690, 400);
                k.p.setShader(null); k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(8 * k.s); k.p.setColor(0xCCFFFFFF); k.p.setStrokeCap(Paint.Cap.ROUND);
                k.p.setPathEffect(new DashPathEffect(new float[]{18 * k.s, 18 * k.s}, 0));
                k.r.set(k.X(400), k.Y(560), k.X(640), k.Y(1000));
                k.c.drawArc(k.r, 200, 140, false, k.p);
                k.p.setPathEffect(null); k.p.setStyle(Paint.Style.FILL);
                k.spark(700, 300, 24, 0xFFFFFFFF); k.spark(300, 460, 20, 0xFFFFFFFF);
            }
        });

        // 迷宫吃豆豆：橘色小仓鼠团团在迷宫里吃豆豆，前面一颗星星糖，彩色小云朵在追
        out.add(new Cover() {
            public String id() { return "tvmaze"; }
            public void draw(Kit k) {
                k.bg(0xFF3F3778, 0xFF28467A);
                for (int i = 0; i < 26; i++) fcirc(k, (i * 337) % 1600, (i * 211) % 900, 2 + i % 3, 0x88FFFFFF);
                int A = Color.rgb(129, 199, 132), B = Color.rgb(200, 230, 201);
                wall(k, 40, 100, 1560, 170, A, B);
                wall(k, 40, 740, 1560, 810, A, B);
                wall(k, 40, 100, 110, 810, A, B);
                wall(k, 1490, 100, 1560, 380, A, B);
                wall(k, 1490, 480, 1560, 810, A, B);
                wall(k, 760, 360, 1100, 440, A, B);
                wall(k, 1200, 360, 1380, 440, A, B);
                wall(k, 220, 360, 330, 440, A, B);
                float yy = 560;
                for (int i = 0; i < 4; i++) { fcirc(k, 860 + i * 110, yy, 15, 0xAA3B2A2F); fcirc(k, 860 + i * 110, yy, 12, 0xFFFFF176); fcirc(k, 856 + i * 110, yy - 4, 4, 0xCCFFFFFF); }
                for (int i = 0; i < 6; i++) { fcirc(k, 260 + i * 110, 270, 15, 0xAA3B2A2F); fcirc(k, 260 + i * 110, 270, 12, 0xFFFFF176); }
                fcirc(k, 1060, 270, 50, 0x55FFEB3B);
                k.star(1060, 270, 42, 0xFFFFD54F);
                int[] CL = {Color.rgb(255, 138, 170), Color.rgb(77, 208, 170), Color.rgb(179, 136, 255)};
                float[][] pos = {{1340, 330, 190}, {1300, 700, 190}, {640, 320, 120}};
                for (int i = 0; i < 3; i++) {
                    Critter cl = Critter.slime(); cl.ears = Critter.EAR_NONE; cl.legs = 0;
                    cl.body = CL[i]; cl.belly = Toon.light(CL[i], 0.55f); cl.rebuild();
                    cl.pose = Toon.IDLE; cl.face = -1; cl.mood = Toon.BRAVE;
                    Kit.warm(cl, 0.3f + i * 0.2f);
                    k.critter(cl, pos[i][0], pos[i][1], pos[i][2]);
                }
                Critter h = Critter.mouse();
                h.body = 0xFFFFB74D; h.belly = 0xFFFFECB3; h.inner = 0xFFFFAB91;
                h.shape = Critter.SHAPE_BLOB; h.ears = Critter.EAR_BEAR; h.tail = Critter.TAIL_NONE; h.whiskers = true;
                h.rebuild(); h.pose = Toon.RUN; h.face = 1; h.mood = Toon.EXCITED;
                Kit.warm(h, 0.35f);
                k.critter(h, 500, 700, 480);
                k.speed(300, 470, 3, 0x88FFFFFF);
                k.spark(1000, 430, 22, 0xFFFFFFFF); k.spark(1380, 230, 18, 0xFFFFFFFF);
            }
        });

        // 泡泡突击队：橙色头盔的小队员边跑边发泡泡，打中灰色小机器人和果冻怪
        out.add(new Cover() {
            public String id() { return "tvrungun"; }
            public void draw(Kit k) {
                k.bg(0xFF7FD3F7, 0xFFFFF6C4);
                puffCloud(k, 330, 130, 230, 0xEEFFFFFF);
                puffCloud(k, 1150, 100, 190, 0xDDFFFFFF);
                hills(k, 560, 120, 170, 0, 900, 0xFFA5D6A7);
                for (int i = 0; i < 7; i++) {
                    float x = 90 + i * 240, h = 200 + (i * 43 % 70);
                    frect(k, x - 14, 720 - h * 0.5f, x + 14, 730, 6, 0xFF8D6E63);
                    fcirc(k, x, 720 - h * 0.6f, 80, 0xFF66BB6A);
                    fcirc(k, x - 20, 720 - h * 0.65f - 20, 40, 0xFF81C784);
                }
                frect(k, -20, 740, 1620, 920, 0, 0xFF8D6E63);
                frect(k, -20, 730, 1620, 758, 0, 0xFF7CB342);
                k.box(1300, 620, 1640, 940, 14, 0xFF8D6E63);
                k.box(1300, 610, 1640, 650, 14, 0xFF7CB342);
                Critter w = Critter.monster(); w.ears = Critter.EAR_ANTENNA;
                w.body = 0xFF90A4AE; w.belly = 0xFFCFD8DC; w.accent = 0xFFFFD54F; w.rebuild();
                w.pose = Toon.HURT; w.face = -1;
                Kit.warm(w, 0.2f);
                k.critter(w, 1220, 744, 300);
                Critter g = Critter.slime(); g.ears = Critter.EAR_NONE;
                g.body = 0xFF81C784; g.belly = 0xFFC8E6C9; g.rebuild();
                g.pose = Toon.WALK; g.face = -1;
                Kit.warm(g, 0.3f);
                k.critter(g, 1460, 624, 190);
                float[][] bb = {{890, 425, 40}, {1020, 418, 34}};
                for (float[] q : bb) bubble(k, q[0], q[1], q[2]);
                k.star(1130, 440, 40, 0xFFFFD54F);
                k.star(1250, 380, 26, 0xFFFFF176);
                k.box(1170, 360, 1196, 386, 5, 0xFFB0BEC5);
                Toon hero = new Toon();
                hero.shirt = Color.rgb(255, 138, 61); hero.hat = Toon.HAT_HELMET; hero.hatColor = Color.rgb(255, 112, 67);
                hero.pants = 0xFF37474F; hero.shoes = Color.WHITE; hero.rebuild();
                hero.pose = Toon.RUN; hero.face = 1; hero.holding = true; hero.aim = 2; hero.mood = Toon.BRAVE;
                hero.hand = new Toon.Hand() {
                    @Override public void draw(Canvas c, Paint p) { gun(c, p, Color.rgb(79, 195, 247)); }
                };
                Kit.warm(hero, 0.42f);
                k.toon(hero, 440, 760, 560);
                k.spark(200, 320, 26, 0xFFFFFFFF); k.spark(820, 230, 22, 0xFFFFFFFF);
            }
        });

        // 星空战机：天蓝色小战机冲向星空，连发子弹，橙色飞碟和紫色菱形敌机
        out.add(new Cover() {
            public String id() { return "tvshooter"; }
            public void draw(Kit k) {
                k.bg(0xFF1D1650, 0xFF4A3592);
                k.blob(1300, 820, 420, 0x14FF80AB);
                k.blob(1180, 760, 250, 0x14FF80AB);
                for (int i = 0; i < 46; i++) {
                    float x = (i * 389) % 1600, y = (i * 241 + i * i * 7) % 900;
                    fcirc(k, x, y, 2 + i % 3 * 1.4f, i % 5 == 0 ? 0xFFFFF59D : 0xAAFFFFFF);
                }
                k.ball(1390, 170, 90, 0xFFFF8A80);
                k.p.setShader(null); k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(14 * k.s); k.p.setColor(0xFFFFE082);
                k.r.set(k.X(1250), k.Y(140), k.X(1530), k.Y(200)); k.c.drawArc(k.r, -10, 200, false, k.p);
                k.p.setStyle(Paint.Style.FILL);
                Canvas c = k.c;
                for (int i = 0; i < 4; i++) {
                    float x = 760 + i * 120, y = 330 - i * 60;
                    c.save(); c.rotate(28, k.X(x), k.Y(y));
                    k.box(x - 12, y - 34, x + 12, y + 34, 12, 0xFFFFE082);
                    frect(k, x - 5, y - 26, x + 1, y + 10, 3, 0xCCFFFFFF);
                    c.restore();
                }
                enemyUfo(k, 1230, 300, 3.2f);
                enemyDiamond(k, 1360, 600, 2.6f);
                enemyDart(k, 1020, 130, 2.2f);
                k.star(1120, 230, 30, 0xFFFFF176);
                jet(k, 520, 560, 6.2f, 28);
                k.spark(260, 300, 26, 0xFFFFFFFF); k.spark(880, 700, 22, 0xFFFFFFFF); k.spark(1500, 420, 20, 0xFFFFFFFF);
            }
        });

        // 小坦克保卫战：黄坦克开炮，戴绿头盔的小坦克兵从舱口探出来举红旗，炮弹打向砖墙
        out.add(new Cover() {
            public String id() { return "tvtank"; }
            public void draw(Kit k) {
                k.bg(0xFF5FB8B0, 0xFFD9F2EE);
                puffCloud(k, 300, 120, 200, 0xCCFFFFFF);
                puffCloud(k, 1000, 90, 170, 0xAAFFFFFF);
                hills(k, 600, 90, 150, 0, 900, 0xFF9BD3C4);
                frect(k, -20, 760, 1620, 920, 0, 0xFF8DBF7A);
                frect(k, -20, 752, 1620, 770, 0, 0xFFA6D08F);
                for (int r = 0; r < 5; r++) for (int col = 0; col < 3; col++) {
                    if (col == 0 && (r == 1 || r == 2)) continue;
                    if (r == 0 && col == 0) continue;
                    brick(k, 1200 + col * 120, 760 - (r + 1) * 110);
                }
                steel(k, 1200, 650);
                k.box(1110, 420, 1160, 460, 6, Color.rgb(192, 112, 58));
                k.box(1150, 530, 1185, 560, 6, Color.rgb(192, 112, 58));
                k.box(1080, 560, 1110, 585, 5, Color.rgb(192, 112, 58));
                k.star(1205, 500, 70, 0xFFFFF176);
                fcirc(k, 1205, 500, 30, 0xFFFFFFFF);
                tank(k);
                k.spark(160, 300, 26, 0xFFFFFFFF); k.spark(1500, 160, 22, 0xFFFFFFFF);
            }
        });

        // 花园保卫战：种子炮打出种子，莓果丛结着能量果，小虫从右边爬过来
        out.add(new Cover() {
            public String id() { return "tvgarden"; }
            public void draw(Kit k) {
                k.bg(0xFFFFE27A, 0xFFFFF6D8);
                fcirc(k, 1380, 110, 110, 0x55FFFFFF);
                fcirc(k, 1380, 110, 70, 0xFFFFF59D);
                puffCloud(k, 520, 100, 200, 0xEEFFFFFF);
                for (float x = 10; x < 1600; x += 64) k.box(x, 170, x + 38, 330, 12, 0xFFF3EEEA);
                frect(k, -20, 205, 1620, 220, 0, 0xFFE0D6CF);
                for (int r = 0; r < 4; r++) for (int col = 0; col < 9; col++)
                    frect(k, col * 180 - 20, 320 + r * 150, col * 180 + 160, 470 + r * 150, 0, (r + col) % 2 == 0 ? Color.rgb(139, 195, 74) : Color.rgb(124, 179, 66));
                for (int i = 0; i < 14; i++) { float fx = 60 + i * 113, fy = 360 + (i * 211 % 500); fcirc(k, fx, fy, 6, 0x99FFFFFF); fcirc(k, fx + 10, fy + 4, 6, 0x99FFF59D); }
                plant(k, 0, 200, 520, 2.1f);
                Critter big = Critter.monster(); big.body = 0xFFF48FB1; big.belly = 0xFFFCE4EC; big.ears = Critter.EAR_NONE; big.rebuild();
                big.pose = Toon.WALK; big.face = -1;
                Kit.warm(big, 0.5f);
                k.critter(big, 1440, 640, 300);
                flowerHat(k, 1426, 640 - 300 * 0.74f, 2f);
                Critter g = Critter.slime(); g.body = 0xFF81C784; g.belly = 0xFFC8E6C9; g.ears = Critter.EAR_NONE; g.rebuild();
                g.pose = Toon.HURT; g.face = -1;
                Kit.warm(g, 0.2f);
                k.critter(g, 1160, 800, 230);
                for (int i = 0; i < 3; i++) {
                    float x = 770 + i * 130, y = 495;
                    line(k, x - 70, y, x - 26, y, 9, 0x99FFFFFF);
                    k.ball(x, y, 26, Color.rgb(85, 139, 47));
                }
                k.star(1110, 600, 34, 0xFFFFF176);
                k.shadow(470, 790, 150, 22);
                plant(k, 1, 470, 610, 4.2f);
                k.ball(240, 260, 26, 0xFFFFCA28);
                k.spark(240, 210, 16, 0xFFFFFFFF);
                k.spark(720, 300, 24, 0xFFFFFFFF); k.spark(980, 380, 18, 0xFFFFFFFF);
            }
        });

        // 打地鼠：棕色小地鼠从洞里探出头，红色大锤子正要敲下去，后面还有地鼠和小兔子冒头
        out.add(new Cover() {
            public String id() { return "tvmole"; }
            public void draw(Kit k) {
                k.bg(0xFFFFC7D6, 0xFFFFEFF3);
                puffCloud(k, 260, 110, 220, 0xEEFFFFFF);
                puffCloud(k, 1240, 80, 180, 0xDDFFFFFF);
                hills(k, 300, 50, 160, 0, 920, 0xFFAED581);
                k.p.setShader(new LinearGradient(0, k.Y(330), 0, k.Y(900), 0xFFAED581, 0xFF8BC34A, Shader.TileMode.CLAMP));
                k.c.drawRect(0, k.Y(330), k.c.getWidth(), k.c.getHeight(), k.p);
                k.p.setShader(null);
                int[] FL = {0xFFFFF59D, 0xFFFFFFFF, 0xFFF8BBD0};
                float[][] fls = {{120, 420}, {320, 860}, {980, 420}, {1520, 520}, {1400, 860}, {860, 860}, {60, 700}, {1160, 520}};
                for (int i = 0; i < fls.length; i++) flower(k, fls[i][0], fls[i][1], FL[i % 3]);
                Critter bun = Critter.bunny(); bun.shadow = false; bun.lookFront = true; bun.pose = Toon.HAPPY;
                Kit.warm(bun, 0.3f);
                hole(k, 1060, 380, 0.9f, bun, 1f);
                Critter m2 = mole(); m2.pose = Toon.IDLE;
                Kit.warm(m2, 0.4f);
                hole(k, 1420, 430, 0.9f, m2, 0.75f);
                Critter m = mole(); m.pose = Toon.HAPPY; m.mood = Toon.JOY;
                Kit.warm(m, 0.3f);
                hole(k, 560, 720, 2.6f, m, 1f);
                hammer(k, 1010, 470, 2.6f, 52);
                k.spark(330, 300, 26, 0xFFFFFFFF); k.spark(880, 250, 30, 0xFFFFFFFF);
            }
        });

        // 小车大赛：黄色卡丁车冲刺，戴黄头盔的车手，加速箭头、问号盒子、格子旗
        out.add(new Cover() {
            public String id() { return "tvracer"; }
            public void draw(Kit k) {
                k.bg(0xFFB27BE0, 0xFFFFCF99);
                fcirc(k, 1220, 300, 150, 0x40FFFFFF);
                fcirc(k, 1220, 300, 100, 0xFFFFF0B3);
                puffCloud(k, 300, 140, 220, 0xDDFFFFFF);
                hills(k, 520, 80, 160, 0, 900, 0xFF9CCC65);
                for (int i = 0; i < 18; i++) oval(k, i * 92 - 20, 520, i * 92 + 66, 572, i % 2 == 0 ? 0xFF455A64 : 0xFFEF5350);
                frect(k, -20, 580, 1620, 920, 0, 0xFF8796A3);
                for (int i = 0; i < 17; i++) frect(k, i * 100 - 20, 580, i * 100 + 30, 606, 0, i % 2 == 0 ? 0xFFEF5350 : 0xFFFFFFFF);
                for (int i = 0; i < 8; i++) frect(k, 40 + i * 220, 840, 160 + i * 220, 856, 8, 0xCCFFFFFF);
                for (int i = 0; i < 3; i++) poly(k, 0xFFFFD54F, 1150 + i * 90, 680, 1200 + i * 90, 680, 1250 + i * 90, 730, 1200 + i * 90, 780, 1150 + i * 90, 780, 1200 + i * 90, 730);
                qbox(k, 1000, 250, 80);
                flag(k, 1290, 240);
                Toon t = new Toon();
                t.shirt = 0xFFFFCA28; t.pants = 0xFF455A64; t.shoes = 0xFF263238;
                t.hat = Toon.HAT_HELMET; t.hatColor = 0xFFFFCA28;
                t.skin = 0xFFFFDDC1; t.hair = 0xFF5D4037; t.hairStyle = Toon.HAIR_SHORT;
                t.lookFront = true; t.rebuild(); t.pose = Toon.IDLE; t.mood = Toon.EXCITED;
                Kit.warm(t, 0.3f);
                poly(k, 0xFFFF9800, 180, 650, 30, 690, 180, 730);
                poly(k, 0xFFFFF176, 180, 668, 90, 690, 180, 712);
                k.speed(130, 560, 3, 0xAAFFFFFF);
                kartSide(k, 640, 820, 1.15f, 0xFFFFCA28, t);
                k.spark(760, 200, 26, 0xFFFFFFFF); k.spark(160, 400, 20, 0xFFFFFFFF);
            }
        });
    }

    // ───────── 各封面用到的物件 ─────────

    static void cactus(Kit k, float l, float b, float w, float h) {
        float trunk = w * 0.42f, cx = l + w / 2, arm = trunk * 0.62f;
        Path p = new Path();
        RectF r = new RectF();
        r.set(k.X(cx - trunk / 2), k.Y(b - h), k.X(cx + trunk / 2), k.Y(b)); p.addRoundRect(r, trunk / 2 * k.s, trunk / 2 * k.s, Path.Direction.CW);
        r.set(k.X(l), k.Y(b - h * 0.62f), k.X(l + arm), k.Y(b - h * 0.3f)); p.addRoundRect(r, arm / 2 * k.s, arm / 2 * k.s, Path.Direction.CW);
        r.set(k.X(l + arm / 2), k.Y(b - h * 0.38f), k.X(cx), k.Y(b - h * 0.3f)); p.addRect(r, Path.Direction.CW);
        r.set(k.X(l + w - arm), k.Y(b - h * 0.78f), k.X(l + w), k.Y(b - h * 0.45f)); p.addRoundRect(r, arm / 2 * k.s, arm / 2 * k.s, Path.Direction.CW);
        r.set(k.X(cx), k.Y(b - h * 0.53f), k.X(l + w - arm / 2), k.Y(b - h * 0.45f)); p.addRect(r, Path.Direction.CW);
        k.shape(union(p), Color.rgb(67, 160, 71));
        frect(k, cx - trunk * 0.3f, b - h + 16, cx - trunk * 0.1f, b - 18, 5, Color.rgb(129, 199, 132));
        for (int i = 0; i < 5; i++) line(k, cx + trunk * 0.22f, b - h + 40 + i * h / 6, cx + trunk * 0.36f, b - h + 34 + i * h / 6, 3, 0xFF2E7D32);
        for (int i = 0; i < 5; i++) { double a = i * Math.PI * 2 / 5; k.ball(cx + (float) Math.cos(a) * w * 0.09f, b - h - 4 + (float) Math.sin(a) * w * 0.09f, w * 0.075f, Color.rgb(244, 143, 177)); }
        fcirc(k, cx, b - h - 4, w * 0.05f, Color.rgb(255, 235, 59));
    }

    static void strawberry(Kit k, float x, float y, float r, float rot) {
        k.c.save();
        k.c.rotate(rot, k.X(x), k.Y(y));
        Path p = new Path();
        p.moveTo(k.X(x), k.Y(y + r * 1.05f));
        p.cubicTo(k.X(x - r * 1.25f), k.Y(y + r * 0.2f), k.X(x - r * 1.05f), k.Y(y - r * 0.85f), k.X(x), k.Y(y - r * 0.62f));
        p.cubicTo(k.X(x + r * 1.05f), k.Y(y - r * 0.85f), k.X(x + r * 1.25f), k.Y(y + r * 0.2f), k.X(x), k.Y(y + r * 1.05f));
        p.close();
        k.shape(p, 0xFFEF3B4E);
        for (int i = 0; i < 7; i++) {
            float sx = x + ((i * 37) % 9 - 4) * r * 0.16f, sy = y - r * 0.2f + (i * 0.17f) * r;
            foval(k, sx - r * 0.05f, sy - r * 0.08f, sx + r * 0.05f, sy + r * 0.08f, 0xFFFFE082);
        }
        Path lf = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(-90 + i * 36);
            float rr = (i % 2 == 0 ? r * 0.55f : r * 0.2f);
            float px = k.X(x) + rr * k.s * (float) Math.cos(a), py = k.Y(y - r * 0.62f) + rr * k.s * 0.6f * (float) Math.sin(a);
            if (i == 0) lf.moveTo(px, py); else lf.lineTo(px, py);
        }
        lf.close();
        k.shape(lf, 0xFF66BB6A);
        k.highlight(x - r * 0.4f, y - r * 0.15f, r * 0.3f);
        k.c.restore();
    }

    static void pine(Kit k, float x, float b, float h, int col, int snow) {
        for (int i = 0; i < 3; i++) {
            float w = h * (0.42f - i * 0.09f), top = b - h * (0.45f + i * 0.27f), bot = b - h * (i * 0.25f);
            Path p = new Path();
            p.moveTo(k.X(x), k.Y(top)); p.lineTo(k.X(x + w), k.Y(bot)); p.lineTo(k.X(x - w), k.Y(bot)); p.close();
            flat(k, col); k.c.drawPath(p, k.p);
            Path sp = new Path();
            sp.moveTo(k.X(x), k.Y(top)); sp.lineTo(k.X(x + w * 0.4f), k.Y(top + (bot - top) * 0.4f));
            sp.quadTo(k.X(x), k.Y(top + (bot - top) * 0.5f), k.X(x - w * 0.4f), k.Y(top + (bot - top) * 0.4f)); sp.close();
            flat(k, snow); k.c.drawPath(sp, k.p);
        }
    }

    static void tree(Kit k, float x, float gapY, float gapH) {
        float tw = 190, top = gapY - gapH / 2, bot = gapY + gapH / 2;
        k.box(x + 14, -40, x + tw - 14, top - 10, 10, Color.rgb(141, 103, 72));
        k.box(x + 14, bot + 10, x + tw - 14, 810, 10, Color.rgb(141, 103, 72));
        frect(k, x + 30, -40, x + 44, top - 20, 6, 0x40FFFFFF);
        frect(k, x + 30, bot + 20, x + 44, 800, 6, 0x40FFFFFF);
        for (int i = 0; i < 4; i++) if (bot + 115 + i * 110 < 790) frect(k, x + 60, bot + 70 + i * 110, x + 76, bot + 115 + i * 110, 7, Color.rgb(109, 76, 65));
        if (810 - bot > 240) foval(k, x + 60, bot + 140, x + tw - 60, bot + 200, Color.rgb(78, 52, 46));
        leaves(k, x + tw / 2, top - 14, true);
        leaves(k, x + tw / 2, bot + 14, false);
    }

    static void leaves(Kit k, float cx, float cy, boolean hanging) {
        Path p = new Path();
        p.addCircle(k.X(cx - 62), k.Y(cy), 44 * k.s, Path.Direction.CW);
        p.addCircle(k.X(cx + 62), k.Y(cy), 44 * k.s, Path.Direction.CW);
        p.addCircle(k.X(cx), k.Y(cy + (hanging ? -12 : 12)), 58 * k.s, Path.Direction.CW);
        k.shape(union(p), Color.rgb(56, 142, 60));
        fcirc(k, cx - 36, cy + (hanging ? 4 : -4), 30, Color.rgb(102, 187, 106));
        fcirc(k, cx + 32, cy + (hanging ? 10 : -10), 24, Color.rgb(102, 187, 106));
        k.ball(cx + 14, cy + (hanging ? 34 : -34), 12, Color.rgb(239, 83, 80));
    }

    /** 透视路面：x 是车道比例（±1 = 路边），d 是离镜头的距离。 */
    static float rs(float d) { return 1f / (1f + d * 0.55f); }

    static void roadQuad(Kit k, float hor, float xa, float xb, float d0, float d1, int col) {
        float s0 = rs(d0), s1 = rs(d1), W = 820, Hh = 560;
        Path p = new Path();
        p.moveTo(k.X(800 + xa * W * s0), k.Y(hor + Hh * s0));
        p.lineTo(k.X(800 + xb * W * s0), k.Y(hor + Hh * s0));
        p.lineTo(k.X(800 + xb * W * s1), k.Y(hor + Hh * s1));
        p.lineTo(k.X(800 + xa * W * s1), k.Y(hor + Hh * s1));
        p.close();
        flat(k, col);
        k.c.drawPath(p, k.p);
    }

    /** 三道快跑的小矿车（正面），脚底中心 (x, y)。 */
    static void cart(Kit k, float x, float y, float u) {
        float hw = 80 * u, h = 140 * u;
        int[] balls = {Color.rgb(255, 138, 101), Color.rgb(255, 213, 79), Color.rgb(129, 212, 250)};
        for (int i = 0; i < 3; i++) k.ball(x + (i - 1) * 46 * u, y - h - 10 * u, 28 * u, balls[i]);
        k.box(x - hw, y - h, x + hw, y - 20 * u, 14 * u, Color.rgb(141, 110, 99));
        frect(k, x - hw + 3, y - h * 0.62f, x + hw - 3, y - h * 0.5f, 0, Color.rgb(255, 213, 79));
        for (int sd = -1; sd <= 1; sd += 2) {
            k.ball(x + sd * hw * 0.62f, y - 20 * u, 24 * u, Color.rgb(55, 71, 79));
            oval(k, x + sd * 34 * u - 17 * u, y - h * 0.86f - 17 * u, x + sd * 34 * u + 17 * u, y - h * 0.86f + 17 * u, 0xFFFFFFFF);
            fcirc(k, x + sd * 34 * u, y - h * 0.86f + 4 * u, 8 * u, 0xFF212121);
        }
    }

    static void log(Kit k, float l, float r, float cy) {
        k.box(l, cy - 46, r, cy + 46, 46, Color.rgb(141, 110, 99));
        frect(k, l + 10, cy + 10, r - 10, cy + 40, 26, Color.rgb(121, 92, 82));
        frect(k, l + 24, cy - 38, r - 24, cy - 20, 9, Color.rgb(170, 145, 136));
        for (float bx = l + 90; bx < r - 70; bx += 130) frect(k, bx, cy + 2, bx + 50, cy + 10, 4, Color.rgb(109, 76, 65));
        oval(k, r - 60, cy - 38, r - 14, cy + 38, Color.rgb(215, 204, 200));
        foval(k, r - 48, cy - 20, r - 26, cy + 20, Color.rgb(161, 136, 127));
    }

    static void lily(Kit k, float x, float y, boolean flower) {
        k.ball(x, y, 52, Color.rgb(56, 142, 60));
        flat(k, Color.rgb(102, 187, 106));
        k.r.set(k.X(x - 46), k.Y(y - 46), k.X(x + 46), k.Y(y + 46));
        k.c.drawArc(k.r, 30, 300, true, k.p);
        if (flower) {
            for (int q = 0; q < 5; q++) { double a = q * Math.PI * 2 / 5; k.ball(x + 14 + (float) Math.cos(a) * 12, y + 6 + (float) Math.sin(a) * 12, 10, Color.rgb(248, 187, 208)); }
            fcirc(k, x + 14, y + 6, 8, Color.rgb(255, 235, 59));
        }
    }

    /** 小鸭过马路的圆圆小汽车（侧面），中心 (x, cy)，dir 车头朝向。 */
    static void car(Kit k, float x, float cy, int dir, int col, float u) {
        Canvas c = k.c;
        c.save();
        c.translate(k.X(x), k.Y(cy));
        float sc = k.s * 2.6f * u;
        c.scale(sc * dir, sc);
        Paint o = olPaint(6);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF r = new RectF();
        float hl = 60, wr = 13;
        f.setColor(0x40000000); r.set(-hl + 4, 14, hl + 4, 30); c.drawRoundRect(r, 10, 10, f);
        c.drawCircle(-hl + 26, 18, wr, o); c.drawCircle(hl - 26, 18, wr, o);
        r.set(-hl, -10, hl, 16); c.drawRoundRect(r, 13, 13, o);
        r.set(-hl * 0.55f, -32, hl * 0.4f, 0); c.drawRoundRect(r, 14, 14, o);
        f.setColor(Color.rgb(55, 71, 79)); c.drawCircle(-hl + 26, 18, wr, f); c.drawCircle(hl - 26, 18, wr, f);
        f.setColor(Color.rgb(176, 190, 197)); c.drawCircle(-hl + 26, 18, 5, f); c.drawCircle(hl - 26, 18, 5, f);
        f.setColor(col);
        r.set(-hl, -10, hl, 16); c.drawRoundRect(r, 13, 13, f);
        r.set(-hl * 0.55f, -32, hl * 0.4f, 0); c.drawRoundRect(r, 14, 14, f);
        f.setColor(Toon.dark(col, 0.82f)); r.set(-hl, 5, hl, 16); c.drawRoundRect(r, 10, 10, f);
        f.setColor(Color.rgb(179, 229, 252));
        r.set(-hl * 0.45f, -26, -4, -6); c.drawRoundRect(r, 6, 6, f);
        r.set(4, -26, hl * 0.32f, -6); c.drawRoundRect(r, 6, 6, f);
        f.setColor(0x8CFFFFFF); r.set(-hl + 8, -6, hl - 20, -1); c.drawRoundRect(r, 3, 3, f);
        f.setColor(Color.rgb(255, 249, 196)); r.set(hl - 14, -6, hl - 3, 5); c.drawOval(r, f);
        f.setColor(Color.rgb(239, 83, 80)); r.set(-hl + 1, -3, -hl + 8, 6); c.drawRoundRect(r, 2, 2, f);
        c.restore();
    }

    static void wall(Kit k, float l, float t, float r, float b, int a, int bb) {
        k.box(l, t, r, b, 22, a);
        frect(k, l + 12, t + 12, r - 12, b - 12, 14, bb);
    }

    static void bubble(Kit k, float x, float y, float r) {
        line(k, x - r - 60, y, x - r - 14, y, 7, 0x99FFFFFF);
        fcirc(k, x, y, r, 0xD2B3E5FC);
        k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(5 * k.s); k.p.setColor(Color.rgb(41, 182, 246));
        k.c.drawCircle(k.X(x), k.Y(y), r * k.s, k.p);
        k.p.setStyle(Paint.Style.FILL);
        fcirc(k, x - r * 0.35f, y - r * 0.35f, r * 0.28f, 0xFFFFFFFF);
    }

    static void gun(Canvas c, Paint p, int wc) {
        RectF rect = new RectF();
        p.setStyle(Paint.Style.FILL);
        p.setColor(Toon.OUTLINE);
        rect.set(-8, -14, 56, 14); c.drawRoundRect(rect, 13, 13, p);
        c.drawCircle(60, -2, 13, p);
        p.setColor(0xFF607D8B);
        rect.set(-4, -9, 20, 9); c.drawRoundRect(rect, 7, 7, p);
        p.setColor(Toon.dark(wc, 0.85f));
        rect.set(12, -10, 52, 10); c.drawRoundRect(rect, 10, 10, p);
        p.setColor(wc);
        rect.set(12, -10, 52, 4); c.drawRoundRect(rect, 9, 9, p);
        p.setColor(Color.argb(150, 255, 255, 255));
        rect.set(18, -7, 44, -3); c.drawRoundRect(rect, 2, 2, p);
        p.setColor(Color.argb(220, 225, 245, 254));
        c.drawCircle(60, -2, 9, p);
        p.setColor(Color.WHITE);
        c.drawCircle(57, -5, 3, p);
    }

    /** 星空战机的小战机（游戏里的造型放大），机头默认朝上，rot 度顺时针。 */
    static void jet(Kit k, float x, float y, float u, float rot) {
        Canvas c = k.c;
        c.save();
        c.translate(k.X(x), k.Y(y));
        c.rotate(rot);
        c.scale(k.s * u, k.s * u);
        Paint o = olPaint(3.2f);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path p = new Path();
        p.moveTo(-14, 28); p.lineTo(0, 92); p.lineTo(14, 28); p.close(); f.setColor(Color.argb(150, 255, 112, 67)); c.drawPath(p, f);
        p.reset(); p.moveTo(-10, 30); p.lineTo(0, 76); p.lineTo(10, 30); p.close(); f.setColor(Color.rgb(255, 167, 38)); c.drawPath(p, f);
        p.reset(); p.moveTo(-5, 30); p.lineTo(0, 56); p.lineTo(5, 30); p.close(); f.setColor(Color.rgb(255, 245, 157)); c.drawPath(p, f);
        p.reset();
        p.moveTo(0, -52); p.lineTo(12, -12); p.lineTo(46, 20); p.lineTo(46, 32);
        p.lineTo(14, 24); p.lineTo(0, 34); p.lineTo(-14, 24); p.lineTo(-46, 32);
        p.lineTo(-46, 20); p.lineTo(-12, -12); p.close();
        c.drawPath(p, o);
        f.setColor(Color.rgb(79, 195, 247)); c.drawPath(p, f);
        f.setShader(Toon.shading(-46, -52, 46, 34)); c.drawPath(p, f); f.setShader(null);
        f.setColor(Color.rgb(2, 136, 209));
        c.drawRect(-46, 18, -38, 32, f); c.drawRect(38, 18, 46, 32, f); c.drawRect(-30, 21, 30, 25, f);
        f.setColor(0xFFFFE082);
        star(c, f, -28, 14, 5); star(c, f, 28, 14, 5);
        RectF r = new RectF(-9, -30, 9, 6);
        c.drawOval(r, o);
        f.setColor(Color.rgb(225, 245, 254)); c.drawOval(r, f);
        f.setColor(0x6681D4FA); r.set(-9, -10, 9, 6); c.drawOval(r, f);
        f.setColor(Color.argb(220, 255, 255, 255)); r.set(-6, -26, -1, -14); c.drawOval(r, f);
        f.setColor(Color.argb(200, 255, 255, 255)); c.drawCircle(-4, -40, 2.6f, f);
        c.restore();
    }

    static void star(Canvas c, Paint f, float x, float y, float r) {
        Path p = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(-90 + i * 36);
            float rr = i % 2 == 0 ? r : r * 0.45f;
            float px = x + rr * (float) Math.cos(a), py = y + rr * (float) Math.sin(a);
            if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
        }
        p.close();
        c.drawPath(p, f);
    }

    static void enemyUfo(Kit k, float x, float y, float u) {
        Canvas c = k.c; c.save(); c.translate(k.X(x), k.Y(y)); c.rotate(-10); c.scale(k.s * u, k.s * u);
        Paint o = olPaint(5), f = new Paint(Paint.ANTI_ALIAS_FLAG); RectF r = new RectF();
        r.set(-18, -30, 18, 2); c.drawOval(r, o);
        r.set(-42, -14, 42, 18); c.drawOval(r, o);
        f.setColor(Color.rgb(255, 167, 38)); c.drawOval(r, f);
        f.setColor(Color.rgb(239, 108, 0)); r.set(-38, 4, 38, 18); c.drawOval(r, f);
        f.setColor(Color.rgb(255, 224, 178)); r.set(-18, -30, 18, 2); c.drawOval(r, f);
        f.setColor(Color.argb(190, 255, 255, 255)); c.drawCircle(-7, -20, 4, f);
        f.setColor(Color.rgb(230, 81, 0)); for (int i = -2; i <= 2; i++) c.drawCircle(i * 15, 6, 4, f);
        c.restore();
    }

    static void enemyDiamond(Kit k, float x, float y, float u) {
        Canvas c = k.c; c.save(); c.translate(k.X(x), k.Y(y)); c.scale(k.s * u, k.s * u);
        Paint o = olPaint(5), f = new Paint(Paint.ANTI_ALIAS_FLAG); Path p = new Path();
        p.moveTo(0, -30); p.lineTo(32, 0); p.lineTo(0, 30); p.lineTo(-32, 0); p.close();
        c.drawPath(p, o); f.setColor(Color.rgb(171, 71, 188)); c.drawPath(p, f);
        p.reset(); p.moveTo(32, 0); p.lineTo(0, 30); p.lineTo(-32, 0); p.close(); f.setColor(Color.rgb(123, 31, 162)); c.drawPath(p, f);
        f.setColor(Color.rgb(225, 190, 231)); c.drawCircle(0, 0, 9, f);
        f.setColor(Color.argb(170, 255, 255, 255)); c.drawCircle(-8, -14, 4, f);
        c.restore();
    }

    static void enemyDart(Kit k, float x, float y, float u) {
        Canvas c = k.c; c.save(); c.translate(k.X(x), k.Y(y)); c.rotate(200); c.scale(k.s * u, k.s * u);
        Paint o = olPaint(5), f = new Paint(Paint.ANTI_ALIAS_FLAG); Path p = new Path();
        p.moveTo(0, 34); p.lineTo(28, -20); p.lineTo(0, -6); p.lineTo(-28, -20); p.close();
        c.drawPath(p, o); f.setColor(Color.rgb(239, 83, 80)); c.drawPath(p, f);
        f.setColor(Color.rgb(198, 40, 40)); c.drawCircle(0, 18, 5, f);
        f.setColor(Color.rgb(255, 205, 210)); c.drawCircle(0, 6, 6, f);
        c.restore();
    }

    static void brick(Kit k, float l, float t) {
        k.box(l, t, l + 116, t + 106, 6, Color.rgb(192, 112, 58));
        int m = Color.rgb(140, 78, 40);
        frect(k, l + 4, t + 50, l + 112, t + 56, 0, m);
        frect(k, l + 55, t + 4, l + 61, t + 50, 0, m);
        frect(k, l + 26, t + 56, l + 32, t + 102, 0, m);
        frect(k, l + 84, t + 56, l + 90, t + 102, 0, m);
        frect(k, l + 10, t + 10, l + 44, t + 18, 4, 0x55FFFFFF);
    }

    static void steel(Kit k, float l, float t) {
        k.box(l, t, l + 116, t + 106, 10, Color.rgb(144, 164, 174));
        frect(k, l + 24, t + 22, l + 92, t + 84, 4, Color.rgb(207, 216, 220));
        for (int i = 0; i < 4; i++) fcirc(k, l + (i % 2 == 0 ? 14 : 102), t + (i < 2 ? 12 : 94), 5, Color.rgb(96, 125, 139));
    }

    /** 侧面的黄坦克 + 舱口里探出来的小坦克兵。 */
    static void tank(Kit k) {
        Toon kid = new Toon();
        kid.hat = Toon.HAT_HELMET; kid.hatColor = 0xFF66BB6A; kid.shirt = 0xFFFFCA28; kid.pants = 0xFF5D4037;
        kid.shoes = 0xFF37474F; kid.rebuild();
        kid.holding = true; kid.aim = 70; kid.face = -1; kid.pose = Toon.IDLE; kid.mood = Toon.EXCITED; kid.shadow = false;
        kid.hand = new Toon.Hand() {
            @Override public void draw(Canvas c, Paint p) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Toon.OUTLINE);
                c.drawRoundRect(-4, -6, 104, 6, 6, 6, p);
                c.drawRoundRect(58, 2, 106, 58, 7, 7, p);
                p.setColor(0xFFBCAAA4);
                c.drawRoundRect(0, -2.5f, 100, 2.5f, 3, 3, p);
                p.setColor(0xFFEF5350);
                c.drawRoundRect(62, 6, 102, 54, 5, 5, p);
                p.setColor(Color.argb(130, 255, 255, 255));
                c.drawRect(66, 10, 98, 17, p);
            }
        };
        Kit.warm(kid, 0.3f);
        k.shadow(500, 772, 400, 26);
        k.toon(kid, 470, 540, 400);
        k.box(560, 405, 1010, 455, 12, Color.rgb(121, 85, 72));
        k.box(980, 395, 1040, 465, 12, Color.rgb(141, 103, 86));
        k.star(1075, 430, 46, 0xFFFFB74D);
        k.ball(1150, 470, 22, Color.rgb(121, 85, 72));
        Path t = new Path();
        t.moveTo(k.X(300), k.Y(540));
        t.lineTo(k.X(330), k.Y(420)); t.quadTo(k.X(470), k.Y(360), k.X(620), k.Y(420)); t.lineTo(k.X(650), k.Y(540)); t.close();
        k.shape(t, Color.rgb(255, 236, 179));
        k.highlight(380, 470, 40);
        poly(k, Color.rgb(255, 202, 40), 170, 540, 790, 540, 850, 620, 120, 620);
        frect(k, 150, 590, 820, 616, 6, 0x33281428);
        frect(k, 220, 556, 700, 566, 5, 0x80FFFFFF);
        k.box(110, 615, 860, 770, 76, Color.rgb(121, 85, 72));
        for (int i = 0; i < 6; i++) {
            float wx = 190 + i * 118;
            k.ball(wx, 694, 48, Color.rgb(188, 170, 164));
            fcirc(k, wx, 694, 18, Color.rgb(121, 85, 72));
        }
        k.star(480, 584, 26, 0xFFFF7043);
    }

    /** 花园保卫战的植物（kind 0 = 莓果丛，1 = 种子炮），原点格子中间，u 倍。 */
    static void plant(Kit k, int kind, float x, float y, float u) {
        Canvas c = k.c;
        c.save();
        c.translate(k.X(x), k.Y(y));
        c.scale(k.s * u, k.s * u);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF rect = new RectF();
        for (int pass = 0; pass < 2; pass++) {
            boolean ol = pass == 0;
            p.setStyle(ol ? Paint.Style.FILL_AND_STROKE : Paint.Style.FILL);
            p.setStrokeWidth(ol ? 6 : 0);
            p.setStrokeJoin(Paint.Join.ROUND);
            if (kind == 0) {
                p.setColor(ol ? Toon.OUTLINE : Color.rgb(85, 139, 47));
                c.drawCircle(-26, 14, 30, p); c.drawCircle(26, 14, 30, p);
                p.setColor(ol ? Toon.OUTLINE : Color.rgb(104, 159, 56));
                c.drawCircle(0, -10, 36, p); c.drawCircle(-22, 22, 24, p); c.drawCircle(22, 22, 24, p);
                p.setColor(ol ? Toon.OUTLINE : Color.rgb(255, 202, 40));
                float br = 10;
                c.drawCircle(-30, -6, br, p); c.drawCircle(30, -4, br, p); c.drawCircle(-12, -36, br, p);
                c.drawCircle(16, -34, br, p); c.drawCircle(0, 30, br, p);
            } else {
                p.setColor(ol ? Toon.OUTLINE : Color.rgb(85, 139, 47));
                rect.set(-6, -10, 6, 46); c.drawRect(rect, p);
                p.setColor(ol ? Toon.OUTLINE : Color.rgb(124, 179, 66));
                rect.set(-38, 26, -2, 44); c.drawOval(rect, p);
                rect.set(2, 26, 38, 44); c.drawOval(rect, p);
                c.save();
                c.translate(-4, 0);
                c.scale(1.08f, 0.94f, 0, -22);
                p.setColor(ol ? Toon.OUTLINE : Color.rgb(124, 179, 66));
                rect.set(14, -38, 62, -8); c.drawRoundRect(rect, 14, 14, p);
                p.setColor(ol ? Toon.OUTLINE : Color.rgb(156, 204, 101));
                c.drawCircle(0, -24, 32, p);
                p.setColor(ol ? Toon.OUTLINE : Color.rgb(51, 105, 30));
                c.drawCircle(60, -23, 9, p);
                p.setColor(ol ? Toon.OUTLINE : Color.rgb(104, 159, 56));
                rect.set(-30, -66, -4, -48); c.drawOval(rect, p);
                if (!ol) {
                    p.setShader(Toon.shading(-32, -56, 62, 8));
                    c.drawCircle(0, -24, 32, p);
                    p.setShader(null);
                    p.setColor(Color.WHITE); c.drawCircle(2, -32, 10, p);
                    p.setColor(Color.rgb(33, 33, 33)); c.drawCircle(5, -32, 6, p);
                    p.setColor(Color.WHITE); c.drawCircle(7, -34, 2, p);
                    p.setColor(Color.argb(140, 255, 138, 128)); c.drawCircle(-14, -16, 6, p);
                    p.setColor(Color.argb(150, 255, 255, 255)); c.drawCircle(-14, -38, 5, p);
                }
                c.restore();
            }
        }
        if (kind == 0) {
            p.setStyle(Paint.Style.FILL);
            for (int sd = -1; sd <= 1; sd += 2) {
                float ex = sd * 7 * 1.6f;
                p.setColor(Color.WHITE); c.drawCircle(ex, 4, 7, p);
                p.setColor(Color.rgb(33, 33, 33)); c.drawCircle(ex, 5, 4.3f, p);
            }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f); p.setColor(Color.rgb(33, 33, 33));
            rect.set(-10, 8, 10, 20); c.drawArc(rect, 20, 140, false, p);
            p.setStyle(Paint.Style.FILL); p.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(-34, -10, 3, p); c.drawCircle(-16, -40, 3, p); c.drawCircle(12, -38, 3, p);
        }
        c.restore();
    }

    static void flowerHat(Kit k, float x, float y, float u) {
        for (int i = 0; i < 5; i++) { double a = i * Math.PI * 2 / 5; k.ball(x + (float) Math.cos(a) * 13 * u, y + (float) Math.sin(a) * 13 * u, 9 * u, Color.rgb(255, 213, 79)); }
        fcirc(k, x, y, 7 * u, Color.rgb(255, 112, 67));
    }

    static void flower(Kit k, float x, float y, int col) {
        for (int p = 0; p < 5; p++) { double a = p * Math.PI * 2 / 5; fcirc(k, x + (float) Math.cos(a) * 11, y + (float) Math.sin(a) * 11, 11, Toon.OUTLINE); }
        for (int p = 0; p < 5; p++) { double a = p * Math.PI * 2 / 5; fcirc(k, x + (float) Math.cos(a) * 11, y + (float) Math.sin(a) * 11, 8.5f, col); }
        fcirc(k, x, y, 6, Color.rgb(255, 193, 7));
    }

    static Critter mole() {
        Critter m = Critter.mouse();
        m.body = 0xFF9C7563; m.belly = 0xFFE8D5C4; m.inner = 0xFFFFB3A7;
        m.snout = true; m.whiskers = true; m.shadow = false; m.lookFront = true; m.tail = Critter.TAIL_NONE;
        m.rebuild();
        return m;
    }

    /** 打地鼠的洞（照游戏画法），hgt = 露出来多少。 */
    static void hole(Kit k, float x, float y, float s, Critter cr, float hgt) {
        Canvas c = k.c;
        oval(k, x - 118 * s, y - 44 * s, x + 118 * s, y + 44 * s, Color.rgb(109, 76, 65));
        foval(k, x - 100 * s, y - 34 * s, x + 100 * s, y + 34 * s, Color.rgb(50, 33, 28));
        float CR = 240, sc = CR * s / 200f;
        float upFoot = y - 135 * s + 154 * sc, downFoot = y + 12 * s + 270 * sc;
        float foot = downFoot + (upFoot - downFoot) * hgt;
        c.save();
        c.clipRect(0, 0, c.getWidth(), k.Y(y + 12 * s));
        k.critter(cr, x - 14 * sc * cr.face, foot, CR * s);
        c.restore();
        Path p = new Path();
        k.r.set(k.X(x - 124 * s), k.Y(y - 22 * s), k.X(x + 124 * s), k.Y(y + 48 * s));
        p.arcTo(k.r, 0, 180); p.close();
        k.shape(p, Color.rgb(141, 103, 86));
        k.p.setShader(null); k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(10 * s * k.s); k.p.setColor(Color.rgb(188, 156, 140)); k.p.setStrokeCap(Paint.Cap.ROUND);
        k.r.set(k.X(x - 108 * s), k.Y(y - 4 * s), k.X(x + 108 * s), k.Y(y + 24 * s));
        k.c.drawArc(k.r, 15, 150, false, k.p);
        k.p.setStyle(Paint.Style.FILL);
        if (cr.body == 0xFF9C7563 && hgt > 0.75f) {
            for (int sd = -1; sd <= 1; sd += 2) oval(k, x + sd * 48 * s - 18 * s, y + 2 * s, x + sd * 48 * s + 18 * s, y + 20 * s, cr.body);
        }
    }

    static void hammer(Kit k, float px, float py, float u, float a) {
        Canvas c = k.c;
        c.save();
        c.translate(k.X(px), k.Y(py));
        c.scale(k.s * u, k.s * u);
        c.rotate(a);
        Paint ol = olPaint(9), p = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF rect = new RectF();
        p.setColor(Color.argb(50, 0, 0, 0)); rect.set(-150, 2, 4, 18); c.drawRoundRect(rect, 8, 8, p);
        rect.set(-150, -8, 30, 8); c.drawRoundRect(rect, 8, 8, ol);
        rect.set(-196, -56, -126, 58); c.drawRoundRect(rect, 22, 22, ol);
        p.setColor(Color.rgb(188, 143, 98)); rect.set(-150, -8, 30, 8); c.drawRoundRect(rect, 8, 8, p);
        p.setColor(Color.rgb(141, 103, 70)); rect.set(-10, -8, 30, 8); c.drawRoundRect(rect, 8, 8, p);
        p.setColor(Color.rgb(198, 40, 40)); rect.set(-196, -50, -126, 58); c.drawRoundRect(rect, 22, 22, p);
        p.setColor(Color.rgb(239, 83, 80)); rect.set(-196, -50, -126, 40); c.drawRoundRect(rect, 22, 22, p);
        p.setColor(Color.rgb(255, 205, 210)); rect.set(-196, -56, -126, -38); c.drawRoundRect(rect, 9, 9, p);
        rect.set(-196, 40, -126, 58); c.drawRoundRect(rect, 9, 9, p);
        p.setColor(Color.argb(150, 255, 255, 255)); rect.set(-186, -30, -174, 22); c.drawRoundRect(rect, 6, 6, p);
        c.restore();
    }

    static void qbox(Kit k, float x, float y, float r) {
        k.c.save(); k.c.rotate(-10, k.X(x), k.Y(y));
        k.box(x - r, y - r, x + r, y + r, 26, 0xFFFFCA28);
        frect(k, x - r + 16, y - r + 14, x + r - 16, y - r + 30, 6, 0x88FFFFFF);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTextAlign(Paint.Align.CENTER); t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        t.setTextSize(150 * k.s);
        t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(14 * k.s); t.setStrokeJoin(Paint.Join.ROUND); t.setColor(Toon.OUTLINE);
        k.c.drawText("?", k.X(x), k.Y(y + 52), t);
        t.setStyle(Paint.Style.FILL); t.setColor(Color.WHITE);
        k.c.drawText("?", k.X(x), k.Y(y + 52), t);
        k.c.restore();
    }

    static void flag(Kit k, float x, float y) {
        k.box(x - 9, y - 20, x + 9, y + 330, 8, 0xFFBCAAA4);
        k.ball(x, y - 26, 18, 0xFFFFD54F);
        float w = 230, h = 150;
        Path p = new Path();
        p.moveTo(k.X(x + 6), k.Y(y));
        p.cubicTo(k.X(x + 80), k.Y(y - 30), k.X(x + 150), k.Y(y + 30), k.X(x + w), k.Y(y));
        p.lineTo(k.X(x + w), k.Y(y + h));
        p.cubicTo(k.X(x + 150), k.Y(y + h + 30), k.X(x + 80), k.Y(y + h - 30), k.X(x + 6), k.Y(y + h));
        p.close();
        k.shape(p, 0xFFFFFFFF);
        k.c.save();
        k.c.clipPath(p);
        flat(k, 0xFF37474F);
        int n = 5, m = 3;
        for (int i = 0; i < n; i++) for (int j = 0; j < m + 1; j++) if ((i + j) % 2 == 0) {
            float cx = x + 6 + i * (w / n), wav = (float) Math.sin(i / (float) n * Math.PI * 2) * -18;
            k.r.set(k.X(cx), k.Y(y + j * (h / m) + wav - 10), k.X(cx + w / n), k.Y(y + (j + 1) * (h / m) + wav - 10));
            k.c.drawRect(k.r, k.p);
        }
        k.c.restore();
        k.p.setStyle(Paint.Style.STROKE); k.p.setStrokeWidth(5 * k.s); k.p.setColor(Toon.OUTLINE); k.c.drawPath(p, k.p); k.p.setStyle(Paint.Style.FILL);
    }

    /** 侧面卡丁车，原点 (x, 地面 y)，u 倍；driver 不为空就坐个车手。 */
    static void kartSide(Kit k, float x, float y, float u, int col, Toon driver) {
        float X0 = x, Y0 = y;
        k.shadow(X0 + 30 * u, Y0, 440 * u, 26 * u);
        if (driver != null) k.toon(driver, X0 - 40 * u, Y0 - 62 * u, 360 * u);
        else {
            k.ball(X0 - 40 * u, Y0 - 260 * u, 70 * u, Color.WHITE);
            frect(k, X0 - 20 * u, Y0 - 285 * u, X0 + 30 * u, Y0 - 245 * u, 14 * u, 0xFF424242);
        }
        k.box(X0 - 330 * u, Y0 - 190 * u, X0 - 300 * u, Y0 - 110 * u, 8 * u, Toon.dark(col, 0.75f));
        k.box(X0 - 400 * u, Y0 - 230 * u, X0 - 250 * u, Y0 - 185 * u, 14 * u, Toon.dark(col, 0.85f));
        poly(k, col,
                X0 - 360 * u, Y0 - 70 * u,
                X0 - 330 * u, Y0 - 160 * u,
                X0 - 150 * u, Y0 - 170 * u,
                X0 - 110 * u, Y0 - 120 * u,
                X0 + 120 * u, Y0 - 140 * u,
                X0 + 330 * u, Y0 - 120 * u,
                X0 + 400 * u, Y0 - 80 * u,
                X0 + 380 * u, Y0 - 50 * u,
                X0 - 340 * u, Y0 - 40 * u);
        frect(k, X0 - 330 * u, Y0 - 78 * u, X0 + 380 * u, Y0 - 52 * u, 10 * u, 0x33281428);
        frect(k, X0 - 60 * u, Y0 - 128 * u, X0 + 260 * u, Y0 - 116 * u, 6 * u, 0x88FFFFFF);
        k.ball(X0 + 200 * u, Y0 - 90 * u, 34 * u, 0xFFFFFFFF);
        k.star(X0 + 200 * u, Y0 - 90 * u, 24 * u, col == 0xFFFFCA28 ? 0xFFEF5350 : 0xFFFFCA28);
        if (driver != null) {   // 座舱围板，挡住车手的腿
            line(k, X0 + 60 * u, Y0 - 190 * u, X0 + 110 * u, Y0 - 250 * u, 14 * u, Toon.OUTLINE);
            k.box(X0 - 190 * u, Y0 - 222 * u, X0 + 100 * u, Y0 - 110 * u, 56 * u, col);
            frect(k, X0 - 150 * u, Y0 - 206 * u, X0 + 40 * u, Y0 - 194 * u, 6 * u, 0x99FFFFFF);
        }
        for (int i = 0; i < 2; i++) {
            float wx = i == 0 ? X0 - 230 * u : X0 + 270 * u, wr = (i == 0 ? 82 : 70) * u;
            k.ball(wx, Y0 - wr, wr, Color.rgb(55, 71, 79));
            fcirc(k, wx, Y0 - wr, wr * 0.45f, Color.rgb(176, 190, 197));
            fcirc(k, wx, Y0 - wr, wr * 0.16f, Color.rgb(96, 125, 139));
        }
    }
}
