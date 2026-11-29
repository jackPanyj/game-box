package com.jack.covergen;

import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.List;

/** 封面第 E 组：凑十、单词、动物、交通、四季、身体、钱币、日历、安全、音符、国旗、太阳系、成语。 */
final class CoversE {

    // ───────── 私有小工具 ─────────

    private static final Paint TP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint LP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF RR = new RectF();

    /** 折线闭合路径（虚拟坐标 → 像素）。 */
    static Path poly(Kit k, float... v) {
        Path p = new Path();
        p.moveTo(k.X(v[0]), k.Y(v[1]));
        for (int i = 2; i < v.length; i += 2) p.lineTo(k.X(v[i]), k.Y(v[i + 1]));
        p.close();
        return p;
    }

    /** 本地坐标的路径 → 缩放、旋转、平移到虚拟坐标 (cx, cy) 的像素路径。 */
    static Path tf(Kit k, Path local, float cx, float cy, float scale, float deg) {
        Matrix m = new Matrix();
        m.setScale(scale * k.s, scale * k.s);
        m.postRotate(deg);
        m.postTranslate(k.X(cx), k.Y(cy));
        Path o = new Path(local);
        o.transform(m);
        return o;
    }

    /** 文字做成的「物件」路径（数字、字母、字块），中心在 (cx, cy)。 */
    static Path glyph(Kit k, String t, float cx, float cy, float size) {
        TP.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        TP.setTextAlign(Paint.Align.LEFT);
        TP.setTextSize(size * k.s);
        Path p = new Path();
        TP.getTextPath(t, 0, t.length(), 0, 0, p);
        p.computeBounds(RR, true);
        Matrix m = new Matrix();
        m.setTranslate(k.X(cx) - RR.centerX(), k.Y(cy) - RR.centerY());
        p.transform(m);
        return p;
    }

    static void line(Kit k, float x0, float y0, float x1, float y1, float w, int color) {
        LP.setStyle(Paint.Style.STROKE); LP.setStrokeCap(Paint.Cap.ROUND); LP.setStrokeWidth(w * k.s); LP.setColor(color);
        k.c.drawLine(k.X(x0), k.Y(y0), k.X(x1), k.Y(y1), LP);
    }

    /** 带描边的粗线（绳子、杆子）。 */
    static void rope(Kit k, float x0, float y0, float x1, float y1, float w, int color) {
        line(k, x0, y0, x1, y1, w + 9, Toon.OUTLINE);
        line(k, x0, y0, x1, y1, w, color);
    }

    static void dot(Kit k, float x, float y, float r, int color) {
        LP.setStyle(Paint.Style.FILL); LP.setColor(color);
        k.c.drawCircle(k.X(x), k.Y(y), r * k.s, LP);
    }

    static void oval(Kit k, float l, float t, float r, float b, int color) {
        Path p = new Path();
        p.addOval(new RectF(k.X(l), k.Y(t), k.X(r), k.Y(b)), Path.Direction.CW);
        k.shape(p, color);
    }

    static void flat(Kit k, Path p, int color) {
        LP.setStyle(Paint.Style.FILL); LP.setColor(color);
        k.c.drawPath(p, LP);
    }

    static void outline(Kit k, Path p) {
        LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(5 * k.s); LP.setStrokeJoin(Paint.Join.ROUND); LP.setColor(Toon.OUTLINE);
        k.c.drawPath(p, LP);
    }

    static void dots(Kit k, int n, long seed, float y0, float y1, int color, float rMax) {
        java.util.Random r = new java.util.Random(seed);
        for (int i = 0; i < n; i++) dot(k, r.nextFloat() * 1600, y0 + r.nextFloat() * (y1 - y0), 2 + r.nextFloat() * rMax, color);
    }

    static Critter brownBear() {
        Critter b = Critter.bear();
        b.body = Color.rgb(161, 120, 88); b.belly = Color.rgb(239, 214, 186); b.inner = Color.rgb(239, 154, 154);
        b.rebuild();
        return b;
    }

    /** 苹果。 */
    static void apple(Kit k, float x, float y, float rad, int color) {
        rope(k, x, y - rad * 0.75f, x + rad * 0.12f, y - rad * 1.2f, rad * 0.14f, 0xFF8D5A3B);
        Path leaf = new Path();
        float lx = x + rad * 0.15f, ly = y - rad * 1.0f;
        leaf.moveTo(k.X(lx), k.Y(ly));
        leaf.quadTo(k.X(lx + rad * 0.4f), k.Y(ly - rad * 0.5f), k.X(lx + rad * 0.75f), k.Y(ly - rad * 0.2f));
        leaf.quadTo(k.X(lx + rad * 0.4f), k.Y(ly + rad * 0.15f), k.X(lx), k.Y(ly));
        leaf.close();
        k.shape(leaf, 0xFF7CC35A);
        Path b = new Path();
        b.moveTo(0, -0.72f);
        b.cubicTo(0.45f, -1.08f, 1.08f, -0.82f, 1.0f, -0.05f);
        b.cubicTo(0.95f, 0.7f, 0.45f, 1.02f, 0, 0.86f);
        b.cubicTo(-0.45f, 1.02f, -0.95f, 0.7f, -1.0f, -0.05f);
        b.cubicTo(-1.08f, -0.82f, -0.45f, -1.08f, 0, -0.72f);
        b.close();
        k.shape(tf(k, b, x, y, rad, 0), color);
        k.highlight(x - rad * 0.35f, y - rad * 0.15f, rad * 0.35f);
    }

    /** 气球（带字母），cx/cy 是球心。 */
    static void balloon(Kit k, float cx, float cy, float rad, int color, String letter, float tilt) {
        Path s = new Path();
        s.moveTo(k.X(cx), k.Y(cy + rad * 1.18f));
        s.cubicTo(k.X(cx - 40), k.Y(cy + rad * 1.6f), k.X(cx + 40), k.Y(cy + rad * 1.9f), k.X(cx - 10), k.Y(cy + rad * 2.4f));
        LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(5 * k.s); LP.setStrokeCap(Paint.Cap.ROUND); LP.setColor(Toon.OUTLINE);
        k.c.drawPath(s, LP);
        Path b = new Path();
        b.addOval(new RectF(-rad, -rad * 1.15f, rad, rad * 1.1f), Path.Direction.CW);
        Path kn = new Path();
        kn.moveTo(-rad * 0.14f, rad * 1.04f); kn.lineTo(rad * 0.14f, rad * 1.04f); kn.lineTo(rad * 0.2f, rad * 1.22f); kn.lineTo(-rad * 0.2f, rad * 1.22f); kn.close();
        b.op(kn, Path.Op.UNION);
        k.shape(tf(k, b, cx, cy, 1, tilt), color);
        k.highlight(cx - rad * 0.42f, cy - rad * 0.5f, rad * 0.4f);
        if (letter != null) {
            k.c.save(); k.c.rotate(tilt, k.X(cx), k.Y(cy));
            k.shape(glyph(k, letter, cx, cy - rad * 0.02f, rad * 1.2f), Color.WHITE);
            k.c.restore();
        }
    }

    /** 波浪形的旗面路径（虚拟坐标）。 */
    static Path flagPath(Kit k, float x0, float y0, float w, float h, float wave) {
        Path p = new Path();
        int n = 24;
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n, x = x0 + w * t, dy = wave * (float) Math.sin(t * Math.PI * 2) * t;
            if (i == 0) p.moveTo(k.X(x), k.Y(y0 + dy)); else p.lineTo(k.X(x), k.Y(y0 + dy));
        }
        for (int i = n; i >= 0; i--) {
            float t = i / (float) n, x = x0 + w * t, dy = wave * (float) Math.sin(t * Math.PI * 2) * t;
            p.lineTo(k.X(x), k.Y(y0 + h + dy));
        }
        p.close();
        return p;
    }

    static Path starPath(Kit k, float x, float y, float size, float rotDeg) {
        Path p = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(-90 + rotDeg + i * 36);
            float rr = (i % 2 == 0 ? size : size * 0.4f) * k.s;
            float px = k.X(x) + rr * (float) Math.cos(a), py = k.Y(y) + rr * (float) Math.sin(a);
            if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
        }
        p.close();
        return p;
    }

    static void wheel(Kit k, float x, float y, float r) {
        k.ball(x, y, r, 0xFF455A64);
        dot(k, x, y, r * 0.45f, 0xFFCFD8DC);
        dot(k, x, y, r * 0.16f, 0xFF78909C);
    }

    static Path noteHead(Kit k, float x, float y, float r) {
        Path h = new Path();
        h.addOval(new RectF(-r * 1.15f, -r * 0.8f, r * 1.15f, r * 0.8f), Path.Direction.CW);
        return tf(k, h, x, y, 1, -24);
    }

    /** 八分音符，头在 (x, y)。 */
    static void note(Kit k, float x, float y, float r, int color) {
        float sx = x + r * 0.95f;
        rope(k, sx, y - r * 0.2f, sx, y - r * 3.4f, r * 0.28f, color);
        Path f = new Path();
        f.moveTo(k.X(sx), k.Y(y - r * 3.5f));
        f.cubicTo(k.X(sx + r * 0.3f), k.Y(y - r * 2.6f), k.X(sx + r * 1.6f), k.Y(y - r * 2.5f), k.X(sx + r * 1.1f), k.Y(y - r * 1.2f));
        f.cubicTo(k.X(sx + r * 1.2f), k.Y(y - r * 2.1f), k.X(sx + r * 0.4f), k.Y(y - r * 2.3f), k.X(sx), k.Y(y - r * 2.5f));
        f.close();
        k.shape(f, color);
        k.shape(noteHead(k, x, y, r), color);
        k.highlight(x - r * 0.3f, y - r * 0.1f, r * 0.45f);
    }

    /** 双连八分音符。 */
    static void note2(Kit k, float x, float y, float r, float gap, int color) {
        float s1 = x + r * 0.95f, s2 = x + gap + r * 0.95f;
        rope(k, s1, y - r * 0.2f, s1, y - r * 3.4f, r * 0.28f, color);
        rope(k, s2, y - r * 0.6f, s2, y - r * 3.8f, r * 0.28f, color);
        k.shape(poly(k, s1 - r * 0.15f, y - r * 3.6f, s2 + r * 0.15f, y - r * 4.0f, s2 + r * 0.15f, y - r * 3.3f, s1 - r * 0.15f, y - r * 2.9f), color);
        for (int i = 0; i < 2; i++) {
            float hx = x + gap * i, hy = y - r * 0.4f * i;
            k.shape(noteHead(k, hx, hy, r), color);
            k.highlight(hx - r * 0.3f, hy - r * 0.1f, r * 0.45f);
        }
    }

    static void leaf(Kit k, float x, float y, float r, float deg, int color) {
        Path l = new Path();
        l.moveTo(0, -r); l.quadTo(r * 0.9f, 0, 0, r); l.quadTo(-r * 0.9f, 0, 0, -r); l.close();
        k.shape(tf(k, l, x, y, 1, deg), color);
    }

    static void flake(Kit k, float x, float y, float r) {
        for (int i = 0; i < 3; i++) {
            double a = i * Math.PI / 3;
            float dx = r * (float) Math.cos(a), dy = r * (float) Math.sin(a);
            rope(k, x - dx, y - dy, x + dx, y + dy, 5, 0xFF9AD4F5);
        }
    }

    /** 火箭（照游戏里的形状放大），舷窗里坐着小熊。 */
    static void drawRocket(Kit k, float cx, float cy, float sc, float tilt) {
        Path body = new Path();
        body.moveTo(0, -62); body.cubicTo(32, -40, 29, 20, 21, 46); body.lineTo(-21, 46); body.cubicTo(-29, 20, -32, -40, 0, -62); body.close();
        Path tip = new Path();
        tip.moveTo(0, -62); tip.cubicTo(14, -53, 20, -42, 23, -30); tip.lineTo(-23, -30); tip.cubicTo(-20, -42, -14, -53, 0, -62); tip.close();
        Path fl1 = new Path(); fl1.moveTo(-17, 44); fl1.quadTo(0, 150, 17, 44); fl1.close();
        Path fl2 = new Path(); fl2.moveTo(-10, 44); fl2.quadTo(0, 110, 10, 44); fl2.close();
        Path finL = new Path(); finL.moveTo(-19, 8); finL.lineTo(-48, 56); finL.lineTo(-19, 42); finL.close();
        Path finR = new Path(); finR.moveTo(19, 8); finR.lineTo(48, 56); finR.lineTo(19, 42); finR.close();
        Path base = new Path(); base.addRoundRect(new RectF(-22, 38, 22, 50), 5, 5, Path.Direction.CW);
        double tr = Math.toRadians(tilt);
        float ux = (float) Math.sin(tr), uy = -(float) Math.cos(tr);   // 火箭“向上”的方向
        for (int i = -1; i <= 1; i++) {
            float ox = (float) Math.cos(tr) * i * 70, oy = (float) Math.sin(tr) * i * 70;
            float d0 = 330, d1 = 540 - Math.abs(i) * 90;
            line(k, cx + ox - ux * d0, cy + oy - uy * d0, cx + ox - ux * d1, cy + oy - uy * d1, 12, 0x66FFFFFF);
        }
        k.shape(tf(k, fl1, cx, cy, sc, tilt), 0xFFFF7043);
        k.shape(tf(k, fl2, cx, cy, sc, tilt), 0xFFFFEB3B);
        k.shape(tf(k, finL, cx, cy, sc, tilt), 0xFFEF5350);
        k.shape(tf(k, finR, cx, cy, sc, tilt), 0xFFEF5350);
        k.shape(tf(k, base, cx, cy, sc, tilt), 0xFF78909C);
        k.shape(tf(k, body, cx, cy, sc, tilt), 0xFFF5F5F5);
        k.shape(tf(k, tip, cx, cy, sc, tilt), 0xFFEF5350);
        float wx = cx + ux * 6 * sc, wy = cy + uy * 6 * sc;
        float wr = 19 * sc;
        Path win = new Path(); win.addCircle(k.X(wx), k.Y(wy), wr * k.s, Path.Direction.CW);
        k.shape(win, 0xFFB3E5FC);
        k.c.save();
        Path wc = new Path(); wc.addCircle(k.X(wx), k.Y(wy), (wr - 3) * k.s, Path.Direction.CW);
        k.c.clipPath(wc);
        Critter b = brownBear();
        b.pose = Toon.HAPPY; b.lookFront = true; b.shadow = false;
        Kit.warm(b, 0.5f);
        k.critter(b, wx, wy + wr * 2.0f, wr * 3.6f);
        k.c.restore();
        LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(12 * k.s); LP.setColor(Toon.OUTLINE);
        k.c.drawCircle(k.X(wx), k.Y(wy), wr * k.s, LP);
        LP.setStrokeWidth(7 * k.s); LP.setColor(0xFFB0BEC5);
        k.c.drawCircle(k.X(wx), k.Y(wy), wr * k.s, LP);
        k.highlight(wx - wr * 0.35f, wy - wr * 0.35f, wr * 0.5f);
    }

    // ───────── 封面 ─────────

    static void register(List<Cover> out) {

        // 凑十：小兔糖糖和平平的跷跷板天平，两边的苹果一样多
        out.add(new Cover() {
            public String id() { return "tvten"; }
            public void draw(Kit k) {
                k.bg(0xFF9FE8C8, 0xFFE6FFF2);
                k.blob(1420, 130, 190, 0x33FFFFFF);
                k.blob(180, 120, 120, 0x26FFFFFF);
                k.cloud(760, 130, 220); k.cloud(1320, 200, 160);
                k.ground(770, 26, 0xFF8BD06A);
                k.ground(820, 18, 0xFF72BC55);
                k.shadow(1070, 790, 170, 16);
                k.shape(poly(k, 1070, 400, 1175, 790, 965, 790), 0xFF9C7458);
                k.box(630, 380, 1510, 422, 21, 0xFFFFB547);
                k.ball(1070, 401, 28, 0xFFFFF3E0);
                float[] cx = {740, 1400};
                for (int side = 0; side < 2; side++) {
                    float x = cx[side];
                    rope(k, x, 410, x - 150, 650, 4, 0xFF8D6E63);
                    rope(k, x, 410, x + 150, 650, 4, 0xFF8D6E63);
                    k.ball(x, 410, 15, 0xFFFFE0B2);
                    for (int i = 0; i < 3; i++) apple(k, x - 84 + i * 84, 610, 42, side == 1 && i == 2 ? 0xFFFFC233 : 0xFFEF4B3F);
                    for (int i = 0; i < 2; i++) apple(k, x - 42 + i * 84, 538, 42, side == 1 && i == 1 ? 0xFFFFC233 : 0xFFEF4B3F);
                    k.box(x - 175, 648, x + 175, 678, 15, 0xFFFFF6EA);
                }
                Critter b = Critter.bunny();
                b.pose = Toon.HAPPY; b.lookFront = true;
                Kit.warm(b, 0.55f);
                k.critter(b, 300, 830, 480);
                k.star(1070, 270, 38, 0xFFFFD54F);
                k.spark(960, 300, 20, 0xFFFFFFFF); k.spark(1190, 250, 24, 0xFFFFFFFF);
                k.spark(140, 420, 22, 0xFFFFFFFF);
            }
        });

        // 单词乐园：蓝色小果冻跳起来，准星对准写着字母的大气球
        out.add(new Cover() {
            public String id() { return "tvword"; }
            public void draw(Kit k) {
                k.bg(0xFFF7A8D8, 0xFFFFE8F5);
                k.blob(1300, 760, 360, 0x22FFFFFF);
                k.blob(200, 150, 160, 0x26FFFFFF);
                k.cloud(300, 170, 200); k.cloud(1450, 120, 170);
                k.ground(790, 28, 0xFFB7E27F);
                k.ground(840, 16, 0xFF98D062);
                balloon(k, 830, 360, 120, 0xFFEF5350, "A", -8);
                balloon(k, 1400, 400, 115, 0xFF66BB6A, "C", 9);
                balloon(k, 1110, 250, 135, 0xFF42A5F5, "B", 0);
                float x = 1110, y = 260;
                LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(17 * k.s); LP.setColor(Toon.OUTLINE);
                k.c.drawCircle(k.X(x), k.Y(y), 92 * k.s, LP);
                LP.setStrokeWidth(9 * k.s); LP.setColor(Color.WHITE);
                k.c.drawCircle(k.X(x), k.Y(y), 92 * k.s, LP);
                rope(k, x - 140, y, x - 60, y, 8, Color.WHITE);
                rope(k, x + 60, y, x + 140, y, 8, Color.WHITE);
                rope(k, x, y - 140, x, y - 60, 8, Color.WHITE);
                rope(k, x, y + 60, x, y + 140, 8, Color.WHITE);
                Critter p = Critter.slime();
                p.pose = Toon.JUMP; p.lookFront = true; p.shadow = false;
                Kit.warm(p, 0.35f);
                k.shadow(370, 835, 170, 20);
                k.critter(p, 370, 770, 480);
                k.spark(600, 220, 26, 0xFFFFFFFF); k.spark(1530, 640, 22, 0xFFFFFFFF); k.spark(140, 470, 20, 0xFFFFFFFF);
            }
        });

        // 动物朋友：小青蛙蹦向池塘的家，小鸡在天上
        out.add(new Cover() {
            public String id() { return "tvanimal"; }
            public void draw(Kit k) {
                k.bg(0xFF8EE3E0, 0xFFF4FFD6);
                k.blob(250, 120, 170, 0x26FFFFFF);
                k.cloud(1180, 150, 260); k.cloud(420, 180, 170);
                k.ground(700, 30, 0xFFA8DA6B);
                k.ground(780, 20, 0xFF86C653);
                oval(k, 820, 660, 1560, 860, 0xFF4FB3EF);
                oval(k, 880, 690, 1500, 830, 0xFF7FCDF7);
                Path pad = new Path();
                pad.addOval(new RectF(k.X(1010), k.Y(735), k.X(1250), k.Y(800)), Path.Direction.CW);
                pad.op(poly(k, 1130, 767, 1250, 740, 1250, 790), Path.Op.DIFFERENCE);
                k.shape(pad, 0xFF6CC24A);
                Path pad2 = new Path();
                pad2.addOval(new RectF(k.X(1340), k.Y(700), k.X(1470), k.Y(738)), Path.Direction.CW);
                k.shape(pad2, 0xFF6CC24A);
                for (int i = 0; i < 3; i++) {
                    float x = 1500 + i * 26;
                    rope(k, x, 760, x - 6 + i * 6, 560 + i * 20, 5, 0xFF6CA34A);
                    k.box(x - 16 + i * 6, 560 + i * 20, x + 4 + i * 6, 630 + i * 20, 10, 0xFF9C6B45);
                }
                LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(10 * k.s); LP.setStrokeCap(Paint.Cap.ROUND);
                LP.setColor(0x99FFFFFF);
                LP.setPathEffect(new DashPathEffect(new float[]{4 * k.s, 30 * k.s}, 0));
                Path arc = new Path();
                arc.moveTo(k.X(250), k.Y(760)); arc.quadTo(k.X(560), k.Y(120), k.X(1100), k.Y(720));
                k.c.drawPath(arc, LP);
                LP.setPathEffect(null);
                Critter f = Critter.frog();
                f.pose = Toon.JUMP; f.face = 1; f.lookFront = true; f.shadow = false;
                Kit.warm(f, 0.3f);
                k.shadow(520, 805, 190, 20);
                k.critter(f, 520, 650, 600);
                Critter ch = Critter.chick();
                ch.pose = Toon.HAPPY; ch.lookFront = true; ch.shadow = false;
                Kit.warm(ch, 0.4f);
                k.critter(ch, 1190, 380, 250);
                k.spark(860, 230, 24, 0xFFFFFFFF); k.spark(160, 430, 20, 0xFFFFFFFF);
            }
        });

        // 交通工具：戴红帽的小司机挥手，身边一辆大消防车，天上一架飞机
        out.add(new Cover() {
            public String id() { return "tvvehicle"; }
            public void draw(Kit k) {
                k.bg(0xFFFFC94D, 0xFFFFF0C2);
                k.blob(1450, 140, 200, 0x33FFFFFF);
                k.blob(120, 700, 220, 0x22FFFFFF);
                k.cloud(260, 150, 200);
                LP.setStyle(Paint.Style.FILL);
                LP.setColor(0xFF7F8C99); k.c.drawRect(0, k.Y(630), k.X(1600), k.Y(790), LP);
                LP.setColor(0xFFCFD8DC); k.c.drawRect(0, k.Y(790), k.X(1600), k.Y(900), LP);
                LP.setColor(0xFFB0BEC5); k.c.drawRect(0, k.Y(790), k.X(1600), k.Y(806), LP);
                for (int i = 0; i < 9; i++) k.box(20 + i * 200, 702, 130 + i * 200, 718, 8, 0xFFFFFFFF);
                float px = 1120, py = 170;
                k.shape(poly(k, px - 40, py, px + 60, py, px - 10, py + 110, px - 70, py + 110), 0xFF42A5F5);
                k.shape(poly(k, px - 170, py - 10, px - 140, py - 90, px - 110, py - 90, px - 110, py), 0xFF42A5F5);
                k.box(px - 190, py - 30, px + 170, py + 30, 30, 0xFFFFFFFF);
                for (int i = 0; i < 4; i++) dot(k, px - 80 + i * 45, py - 4, 10, 0xFF64B5F6);
                k.shape(poly(k, px - 40, py, px + 50, py, px - 20, py - 80, px - 60, py - 80), 0xFF1E88E5);
                k.speed(px - 210, py - 10, 2, 0x88FFFFFF);
                k.shadow(1200, 790, 360, 22);
                k.box(860, 440, 1340, 740, 26, 0xFFEF4B3F);
                k.box(1300, 400, 1530, 740, 34, 0xFFEF4B3F);
                k.box(1350, 440, 1500, 560, 22, 0xFFB3E5FC);
                k.highlight(1385, 475, 22);
                k.box(860, 600, 1530, 640, 12, 0xFFFFFFFF);
                k.box(1360, 360, 1450, 404, 16, 0xFF42A5F5);
                k.box(880, 380, 1270, 404, 10, 0xFFCFD8DC);
                k.box(880, 420, 1270, 444, 10, 0xFFCFD8DC);
                for (int i = 0; i < 7; i++) k.box(900 + i * 55, 382, 914 + i * 55, 442, 6, 0xFFCFD8DC);
                k.ball(990, 520, 52, 0xFFFFC233);
                dot(k, 990, 520, 20, 0xFFEF4B3F);
                k.box(1120, 470, 1250, 570, 14, 0xFFFFD54F);
                wheel(k, 990, 740, 66); wheel(k, 1400, 740, 66);
                Toon d = new Toon();
                d.skin = 0xFFFFDDC1; d.hair = 0xFF5D4037; d.shirt = 0xFFFFCA28; d.pants = 0xFF3F51B5;
                d.hat = Toon.HAT_CAP; d.hatColor = 0xFFE53935; d.rebuild();
                d.pose = Toon.WAVE;
                Kit.warm(d, 0.5f);
                k.toon(d, 380, 860, 500);
                k.spark(640, 300, 24, 0xFFFFFFFF); k.spark(160, 420, 18, 0xFFFFFFFF);
            }
        });

        // 四季天气：一棵四季树（春花、夏果、秋叶、冬雪），夏天打扮的小朋友
        out.add(new Cover() {
            public String id() { return "tvseason"; }
            public void draw(Kit k) {
                k.bg(0xFFA7E4FF, 0xFFEFFAFF);
                k.blob(240, 160, 120, 0x40FFF59D);
                k.ball(240, 160, 72, 0xFFFFD54F);
                k.cloud(640, 150, 180); k.cloud(1460, 120, 150);
                k.ground(760, 26, 0xFF9AD66B);
                k.ground(810, 18, 0xFF7FC453);
                float tx = 1040;
                k.shadow(tx, 790, 170, 18);
                k.shape(poly(k, tx - 50, 790, tx - 38, 520, tx + 38, 520, tx + 50, 790), 0xFF9C6B45);
                Path crown = new Path();
                float[][] cc = {{tx, 330, 190}, {tx - 200, 420, 150}, {tx + 200, 420, 150}, {tx - 120, 250, 140}, {tx + 120, 250, 140}, {tx, 500, 150}};
                for (float[] q : cc) {
                    Path c1 = new Path(); c1.addCircle(k.X(q[0]), k.Y(q[1]), q[2] * k.s, Path.Direction.CW);
                    crown.op(c1, Path.Op.UNION);
                }
                k.shape(crown, 0xFF6CC24A);
                int[] col = {0xFFFFB3CF, 0xFF6CC24A, 0xFFFFA43B, 0xFFF4FAFF};
                float cy = 400;
                for (int q = 0; q < 4; q++) {
                    if (q == 1) continue;
                    k.c.save();
                    k.c.clipPath(crown);
                    float l = q == 0 || q == 3 ? 0 : tx, r = q == 0 || q == 3 ? tx : 1600;
                    float t = q < 2 ? 0 : cy, b = q < 2 ? cy : 900;
                    k.c.clipRect(k.X(l), k.Y(t), k.X(r), k.Y(b));
                    LP.setStyle(Paint.Style.FILL); LP.setColor(col[q]);
                    k.c.drawRect(k.X(l), k.Y(t), k.X(r), k.Y(b), LP);
                    k.c.restore();
                }
                k.c.save(); k.c.clipPath(crown);
                line(k, tx, 0, tx, 900, 6, 0x66FFFFFF);
                line(k, 0, cy, 1600, cy, 6, 0x66FFFFFF);
                k.c.restore();
                outline(k, crown);
                float[][] fl = {{900, 260}, {980, 200}, {860, 350}, {960, 330}};
                for (float[] f : fl) {
                    for (int i = 0; i < 5; i++) {
                        double a = i * Math.PI * 2 / 5;
                        dot(k, f[0] + 13 * (float) Math.cos(a), f[1] + 13 * (float) Math.sin(a), 11, 0xFFFFFFFF);
                    }
                    dot(k, f[0], f[1], 8, 0xFFFFC233);
                }
                k.ball(1130, 250, 22, 0xFFEF4B3F); k.ball(1210, 330, 22, 0xFFEF4B3F); k.ball(1100, 340, 22, 0xFFEF4B3F);
                leaf(k, 1260, 480, 30, 30, 0xFFE8572C);
                leaf(k, 1150, 540, 26, -20, 0xFFFFD54F);
                leaf(k, 1330, 660, 28, 60, 0xFFFFA43B);
                flake(k, 880, 480, 30); flake(k, 980, 560, 22); flake(k, 800, 600, 18);
                Toon d = new Toon();
                d.skin = 0xFFFFDDC1; d.hair = 0xFF5D4037;
                d.shirt = 0xFFFFD54F; d.pants = 0xFF42A5F5; d.shorts = true; d.hat = Toon.HAT_CAP; d.hatColor = 0xFFFFA726; d.shoes = 0xFFFFFFFF;
                d.rebuild(); d.pose = Toon.HAPPY; d.lookFront = true;
                Kit.warm(d, 0.5f);
                k.toon(d, 450, 850, 470);
                k.spark(620, 380, 22, 0xFFFFFFFF); k.spark(1490, 330, 20, 0xFFFFFFFF);
            }
        });

        // 认识身体：大大的小朋友挥手，放大镜照着一只大眼睛
        out.add(new Cover() {
            public String id() { return "tvbody"; }
            public void draw(Kit k) {
                k.bg(0xFFFFC9A8, 0xFFFFF1E6);
                k.blob(1300, 300, 300, 0x33FFFFFF);
                k.blob(250, 760, 260, 0x26FFFFFF);
                k.blob(150, 140, 110, 0x26FFFFFF);
                Toon d = new Toon();
                d.skin = 0xFFFFDDC1; d.hair = 0xFF5D4037; d.shirt = 0xFF64B5F6; d.pants = 0xFF5C6BC0; d.shoes = 0xFFFF8A65;
                d.rebuild(); d.pose = Toon.WAVE; d.lookFront = true;
                Kit.warm(d, 0.5f);
                k.toon(d, 620, 870, 760);
                float mx = 1180, my = 380;
                rope(k, mx + 110, my + 110, mx + 250, my + 250, 34, 0xFFFF8A3D);
                LP.setStyle(Paint.Style.FILL); LP.setColor(0x55FFFFFF);
                k.c.drawCircle(k.X(mx), k.Y(my), 150 * k.s, LP);
                LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(42 * k.s); LP.setColor(Toon.OUTLINE);
                k.c.drawCircle(k.X(mx), k.Y(my), 150 * k.s, LP);
                LP.setStrokeWidth(32 * k.s); LP.setColor(0xFFFFB547);
                k.c.drawCircle(k.X(mx), k.Y(my), 150 * k.s, LP);
                oval(k, mx - 90, my - 55, mx + 90, my + 55, 0xFFFFFFFF);
                k.ball(mx, my, 44, 0xFF6B432B);
                dot(k, mx, my, 22, 0xFF2B1A14);
                dot(k, mx - 14, my - 16, 10, 0xFFFFFFFF);
                k.highlight(mx - 60, my - 60, 80);
                k.spark(1450, 640, 26, 0xFFFFFFFF); k.spark(240, 300, 22, 0xFFFFFFFF); k.spark(960, 120, 18, 0xFFFFFFFF);
            }
        });

        // 认识钱币：小熊的小摊，红白遮阳棚，一枚大金币
        out.add(new Cover() {
            public String id() { return "tvcoin"; }
            public void draw(Kit k) {
                k.bg(0xFFFFE7B8, 0xFFFFF6E2);
                LP.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 9; i++) {
                    LP.setColor(i % 2 == 0 ? 0xFFEF5350 : 0xFFFFFFFF);
                    k.c.drawRect(k.X(i * 180 - 20), 0, k.X(i * 180 + 160), k.Y(120), LP);
                }
                for (int i = 0; i < 9; i++) {
                    Path sc = new Path();
                    sc.addCircle(k.X(i * 180 + 70), k.Y(120), 90 * k.s, Path.Direction.CW);
                    Path half = new Path(); half.addRect(k.X(i * 180 - 20), k.Y(120), k.X(i * 180 + 160), k.Y(220), Path.Direction.CW);
                    sc.op(half, Path.Op.INTERSECT);
                    k.shape(sc, i % 2 == 0 ? 0xFFEF5350 : 0xFFFFFFFF);
                }
                Critter b = brownBear();
                b.pose = Toon.HAPPY; b.lookFront = true; b.shadow = false;
                Kit.warm(b, 0.5f);
                k.critter(b, 400, 860, 620);
                k.box(-20, 690, 1620, 940, 18, 0xFFC98B5A);
                k.box(-20, 670, 1620, 712, 14, 0xFFE0A872);
                for (int i = 0; i < 6; i++) line(k, 130 + i * 280, 740, 130 + i * 280, 900, 5, 0x55704428);
                float cx = 1080, cy = 400;
                k.blob(cx, cy, 230, 0x40FFF59D);
                k.ball(cx, cy, 175, 0xFFFFC233);
                LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(10 * k.s); LP.setColor(0xFFE69A12);
                k.c.drawCircle(k.X(cx), k.Y(cy), 135 * k.s, LP);
                k.shape(glyph(k, "5", cx, cy, 220), 0xFFF29B0C);
                for (int i = 0; i < 4; i++) oval(k, 1300, 600 - i * 34, 1500, 660 - i * 34, 0xFFFFC233);
                k.ball(1400, 470, 70, 0xFFFFC233);
                LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(6 * k.s); LP.setColor(0xFFE69A12);
                k.c.drawCircle(k.X(1400), k.Y(470), 50 * k.s, LP);
                k.spark(860, 200, 28, 0xFFFFFFFF); k.spark(1300, 260, 22, 0xFFFFFFFF); k.spark(1500, 380, 18, 0xFFFFFFFF);
            }
        });

        // 日历星期：小松鼠栗栗和一列彩色的星期火车，一本撕页日历
        out.add(new Cover() {
            public String id() { return "tvcalendar"; }
            public void draw(Kit k) {
                k.bg(0xFF8FE0D8, 0xFFE8FFFB);
                k.blob(1450, 760, 260, 0x26FFFFFF);
                k.cloud(220, 150, 180); k.cloud(780, 110, 150);
                k.ground(740, 24, 0xFFA5D86E);
                k.ground(800, 16, 0xFF88C656);
                k.box(1110, 70, 1390, 360, 26, 0xFFFFFFFF);
                k.c.save();
                Path top = new Path(); RR.set(k.X(1110), k.Y(70), k.X(1390), k.Y(360));
                top.addRoundRect(RR, 26 * k.s, 26 * k.s, Path.Direction.CW);
                k.c.clipPath(top);
                LP.setStyle(Paint.Style.FILL); LP.setColor(0xFFEF5350);
                k.c.drawRect(k.X(1110), k.Y(70), k.X(1390), k.Y(150), LP);
                k.c.restore();
                outline(k, top);
                k.box(1170, 50, 1194, 100, 10, 0xFFCFD8DC); k.box(1306, 50, 1330, 100, 10, 0xFFCFD8DC);
                k.shape(glyph(k, "7", 1250, 258, 170), 0xFFEF5350);
                k.box(560, 712, 1620, 730, 8, 0xFF8D6E63);
                for (int i = 0; i < 12; i++) k.box(580 + i * 90, 726, 620 + i * 90, 746, 6, 0xFFA1887F);
                int[] cars = {0xFFEF5350, 0xFFFFA726, 0xFFFFD54F, 0xFF66BB6A};
                String[] num = {"1", "2", "3", "4"};
                for (int i = 0; i < 4; i++) {
                    float x = 600 + i * 162;
                    k.box(x, 560, x + 150, 690, 20, cars[i]);
                    k.box(x + 22, 580, x + 128, 640, 12, 0xFFFFFFFF);
                    k.shape(glyph(k, num[i], x + 75, 612, 56), cars[i]);
                    wheel(k, x + 38, 700, 22); wheel(k, x + 112, 700, 22);
                    if (i < 3) k.box(x + 146, 650, x + 166, 664, 6, 0xFF6D4C41);
                }
                float ex = 1250;
                k.box(ex, 520, ex + 140, 690, 20, 0xFF42A5F5);
                k.box(ex + 120, 580, ex + 300, 690, 30, 0xFF42A5F5);
                k.box(ex + 22, 545, ex + 118, 620, 12, 0xFFB3E5FC);
                k.box(ex + 210, 520, ex + 254, 590, 10, 0xFF37474F);
                k.box(ex - 10, 500, ex + 150, 530, 12, 0xFFEF5350);
                k.ball(ex + 296, 640, 18, 0xFFFFEB3B);
                wheel(k, ex + 50, 694, 30); wheel(k, ex + 160, 700, 24); wheel(k, ex + 250, 700, 24);
                k.ui.cloud(k.c, ex + 236, 470, 80, 240); k.ui.cloud(k.c, ex + 300, 405, 100, 240);
                Critter q = Critter.fox();
                q.body = 0xFFC68642; q.belly = 0xFFFFF3E0; q.inner = 0xFFE8B98A; q.ears = Critter.EAR_BEAR;
                q.rebuild(); q.pose = Toon.HAPPY; q.lookFront = true;
                Kit.warm(q, 0.5f);
                k.critter(q, 300, 840, 530);
                k.spark(560, 330, 24, 0xFFFFFFFF); k.spark(960, 260, 20, 0xFFFFFFFF);
            }
        });

        // 安全小卫士：安安走在斑马线上，红绿灯亮着绿灯，小汽车停着等
        out.add(new Cover() {
            public String id() { return "tvsafe"; }
            public void draw(Kit k) {
                k.bg(0xFFFFE9A3, 0xFFFFF8E1);
                int[] bc = {0xFFFFB3B3, 0xFFB2E59A, 0xFF9FD8F5, 0xFFD7B8F2, 0xFFFFD08A, 0xFFA8E6DA, 0xFFFFB3D6};
                for (int i = 0; i < 7; i++) {
                    float x = -40 + i * 240, h = 200 + (i * 73 % 3) * 60;
                    k.box(x, 470 - h, x + 220, 520, 14, bc[i]);
                    for (int r = 0; r < 2; r++) for (int cI = 0; cI < 3; cI++)
                        k.box(x + 26 + cI * 62, 470 - h + 40 + r * 80, x + 70 + cI * 62, 470 - h + 90 + r * 80, 6, 0xFFFFFFFF);
                }
                LP.setStyle(Paint.Style.FILL);
                LP.setColor(0xFFE6DCCB); k.c.drawRect(0, k.Y(500), k.X(1600), k.Y(560), LP);
                LP.setColor(0xFF6E7B88); k.c.drawRect(0, k.Y(560), k.X(1600), k.Y(830), LP);
                LP.setColor(0xFFE6DCCB); k.c.drawRect(0, k.Y(830), k.X(1600), k.Y(900), LP);
                for (int i = 0; i < 6; i++) k.box(520 + i * 70, 572, 562 + i * 70, 818, 8, 0xFFFFFFFF);
                for (int i = 0; i < 4; i++) k.box(1000 + i * 170, 688, 1100 + i * 170, 702, 6, 0xFFFFE082);
                k.shadow(250, 790, 200, 16);
                k.box(80, 560, 330, 680, 50, 0xFF42A5F5);
                k.box(20, 630, 440, 770, 40, 0xFF42A5F5);
                k.box(120, 585, 300, 650, 18, 0xFFB3E5FC);
                k.ball(425, 690, 18, 0xFFFFEB3B);
                wheel(k, 120, 770, 44); wheel(k, 340, 770, 44);
                float lx = 1280;
                k.box(lx - 20, 330, lx + 20, 840, 12, 0xFF607D8B);
                k.box(lx - 90, 80, lx + 90, 470, 40, 0xFF37474F);
                dot(k, lx, 150, 50, 0xFF7A3A3A);
                dot(k, lx, 275, 50, 0xFF7A6A3A);
                dot(k, lx, 400, 66, 0x6676FF8A);
                k.ball(lx, 400, 52, 0xFF4CDB6A);

                Toon d = new Toon();
                d.skin = 0xFFFFDDC1; d.hair = 0xFF3E2723; d.shirt = 0xFF66BB6A; d.pants = 0xFF5C6BC0; d.shoes = 0xFFFF7043;
                d.hairStyle = Toon.HAIR_SHORT; d.hat = Toon.HAT_CAP; d.hatColor = 0xFFFFCA28;
                d.rebuild(); d.pose = Toon.WALK; d.face = 1;
                Kit.warm(d, 0.4f);
                k.toon(d, 720, 790, 470);
                k.spark(1450, 240, 24, 0xFFFFFFFF); k.spark(1000, 140, 20, 0xFFFFFFFF);
            }
        });

        // 认识音符：小熊挥手，彩色琴键，大音符在五线上跳
        out.add(new Cover() {
            public String id() { return "tvnote"; }
            public void draw(Kit k) {
                k.bg(0xFFC4AFF2, 0xFFF1EAFF);
                k.blob(1400, 140, 200, 0x26FFFFFF);
                k.blob(150, 200, 140, 0x22FFFFFF);
                for (int i = 0; i < 5; i++) {
                    Path w = new Path();
                    float y = 150 + i * 46;
                    w.moveTo(k.X(560), k.Y(y + 40));
                    w.cubicTo(k.X(900), k.Y(y - 40), k.X(1200), k.Y(y + 80), k.X(1640), k.Y(y - 10));
                    LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(6 * k.s); LP.setColor(0x88FFFFFF);
                    k.c.drawPath(w, LP);
                }
                note(k, 860, 300, 48, 0xFFEF5350);
                note2(k, 1180, 330, 44, 190, 0xFF5C6BC0);
                k.box(600, 540, 1580, 900, 30, 0xFF8D5A3B);
                int[] kc = {0xFFFFB3C1, 0xFFFFD3A8, 0xFFFFE98A, 0xFFB9EBA0, 0xFFA8E2F0, 0xFFB8C7FF, 0xFFDCB8F5};
                float w = 128;
                for (int i = 0; i < 7; i++) k.box(630 + i * w, 590, 630 + i * w + w - 10, 880, 16, kc[i]);
                for (int i = 0; i < 6; i++) if (i != 2) k.box(630 + i * w + w - 40, 590, 630 + i * w + w + 30, 750, 10, 0xFF4A2F2B);
                Critter b = brownBear();
                b.pose = Toon.WAVE; b.lookFront = true;
                Kit.warm(b, 0.5f);
                k.critter(b, 310, 850, 550);
                k.spark(560, 380, 22, 0xFFFFFFFF); k.spark(1500, 470, 20, 0xFFFFFFFF); k.spark(1050, 120, 18, 0xFFFFFFFF);
            }
        });

        // 认识国旗：小熊欢呼，高高的旗杆上飘着五星红旗，旁边还有一面三色旗
        out.add(new Cover() {
            public String id() { return "tvflag"; }
            public void draw(Kit k) {
                k.bg(0xFF7FCBFF, 0xFFE0F4FF);
                k.blob(1450, 120, 160, 0x33FFFFFF);
                k.cloud(1300, 560, 200); k.cloud(260, 150, 200);
                k.ground(770, 28, 0xFF8BCF6A);
                k.ground(820, 18, 0xFF6DB650);
                float p2 = 1280;
                k.box(p2 - 10, 300, p2 + 10, 800, 8, 0xFFCFD8DC);
                k.ball(p2, 296, 18, 0xFFFFC233);
                Path f2 = flagPath(k, p2 + 10, 320, 240, 160, 14);
                k.shape(f2, 0xFFFFFFFF);
                k.c.save(); k.c.clipPath(f2);
                LP.setStyle(Paint.Style.FILL);
                LP.setColor(0xFF2E9E4F); k.c.drawRect(k.X(p2), 0, k.X(p2 + 90), k.Y(900), LP);
                LP.setColor(0xFFE53935); k.c.drawRect(k.X(p2 + 170), 0, k.X(p2 + 260), k.Y(900), LP);
                k.c.restore();
                outline(k, f2);
                float px = 700;
                k.box(px - 13, 110, px + 13, 800, 10, 0xFFCFD8DC);
                k.ball(px, 104, 24, 0xFFFFC233);
                float fx = px + 13, fy = 130, fw = 450, fh = 300;
                Path f = flagPath(k, fx, fy, fw, fh, 26);
                k.shape(f, 0xFFE53935);
                k.c.save(); k.c.clipPath(f);
                flat(k, starPath(k, fx + fw * 0.17f, fy + fh * 0.27f, fh * 0.16f, 0), 0xFFFFDE00);
                float[][] sm = {{0.34f, 0.1f, 20}, {0.4f, 0.2f, 45}, {0.4f, 0.35f, 0}, {0.34f, 0.45f, 20}};
                for (float[] q : sm) {
                    float sx = fx + fw * q[0];
                    float dy = 26 * (float) Math.sin(q[0] * Math.PI * 2) * q[0];
                    flat(k, starPath(k, sx, fy + fh * q[1] + dy, fh * 0.055f, q[2]), 0xFFFFDE00);
                }
                k.c.restore();
                Critter b = brownBear();
                b.pose = Toon.HAPPY; b.lookFront = true;
                Kit.warm(b, 0.5f);
                k.critter(b, 330, 850, 540);
                k.spark(1180, 200, 26, 0xFFFFFFFF); k.spark(560, 300, 20, 0xFFFFFFFF); k.spark(1500, 680, 18, 0xFFFFFFFF);
            }
        });

        // 太阳系：小熊坐在火箭里冲向星空，土星、地球、月亮
        out.add(new Cover() {
            public String id() { return "tvspace"; }
            public void draw(Kit k) {
                k.bg(0xFF1B2257, 0xFF43307E);
                k.blob(300, 800, 380, 0x1AFFFFFF);
                k.blob(1300, 200, 300, 0x14B388FF);
                dots(k, 70, 7, 0, 900, 0xCCFFFFFF, 3);
                k.ball(1440, 160, 70, 0xFF42A5F5);
                k.c.save();
                Path e = new Path(); e.addCircle(k.X(1440), k.Y(160), 66 * k.s, Path.Direction.CW); k.c.clipPath(e);
                flat(k, poly(k, 1390, 110, 1440, 120, 1450, 170, 1400, 200, 1370, 160), 0xFF66BB6A);
                flat(k, poly(k, 1460, 190, 1500, 170, 1520, 220, 1470, 240), 0xFF66BB6A);
                k.c.restore();
                k.ball(940, 130, 40, 0xFFE0E0E0);
                dot(k, 950, 140, 9, 0xFFBDBDBD);
                float sx = 1240, sy = 600, sr = 160;
                Path ring = new Path();
                ring.addOval(new RectF(-sr * 1.75f, -sr * 0.42f, sr * 1.75f, sr * 0.42f), Path.Direction.CW);
                Path inner = new Path(); inner.addOval(new RectF(-sr * 1.3f, -sr * 0.24f, sr * 1.3f, sr * 0.24f), Path.Direction.CW);
                ring.op(inner, Path.Op.DIFFERENCE);
                Path ringP = tf(k, ring, sx, sy, 1, -14);
                k.shape(ringP, 0xFFFFE0A3);
                k.ball(sx, sy, sr, 0xFFF4B860);
                k.c.save();
                Path pl = new Path(); pl.addCircle(k.X(sx), k.Y(sy), sr * k.s, Path.Direction.CW); k.c.clipPath(pl);
                line(k, sx - 200, sy - 30, sx + 200, sy - 80, 22, 0x55E08A3A);
                line(k, sx - 200, sy + 60, sx + 200, sy + 10, 16, 0x55E08A3A);
                k.c.restore();
                k.c.save();
                Path front = new Path(); front.addRect(k.X(sx - 400), k.Y(sy), k.X(sx + 400), k.Y(sy + 300), Path.Direction.CW);
                Matrix m = new Matrix(); m.setRotate(-14, k.X(sx), k.Y(sy)); front.transform(m);
                k.c.clipPath(front);
                k.shape(ringP, 0xFFFFE0A3);
                k.c.restore();
                k.ball(1490, 420, 40, 0xFF4FC3F7);
                drawRocket(k, 560, 470, 5.2f, 32);
                k.spark(260, 220, 26, 0xFFFFFFFF); k.spark(1000, 360, 20, 0xFFFFFFFF); k.spark(1520, 780, 22, 0xFFFFFFFF);
                k.star(860, 760, 26, 0xFFFFD54F);
            }
        });

        // 成语小课堂：小猫老师，三块字块已经放好，第四块正飞进格子
        out.add(new Cover() {
            public String id() { return "tvidiom"; }
            public void draw(Kit k) {
                k.bg(0xFF7B95EE, 0xFFD3DDFF);
                k.blob(1400, 160, 220, 0x26FFFFFF);
                k.blob(200, 160, 130, 0x22FFFFFF);
                k.cloud(700, 150, 180);
                k.ground(780, 22, 0xFFAFC0F7);
                String[] w = {"老", "马", "识"};
                int[] col = {0xFFFF8A65, 0xFFFFC233, 0xFF66BB6A};
                float y = 600, hw = 112;
                for (int i = 0; i < 3; i++) {
                    float x = 690 + i * 248;
                    k.shadow(x, y + hw + 26, 100, 13);
                    k.box(x - hw, y - hw, x + hw, y + hw, 30, col[i]);
                    k.shape(glyph(k, w[i], x, y - 4, 160), 0xFFFFFFFF);
                }
                float ex = 690 + 3 * 248, hw2 = hw;
                LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(8 * k.s); LP.setColor(0xCCFFFFFF);
                LP.setPathEffect(new DashPathEffect(new float[]{24 * k.s, 16 * k.s}, 0));
                RR.set(k.X(ex - hw2), k.Y(y - hw2), k.X(ex + hw2), k.Y(y + hw2));
                k.c.drawRoundRect(RR, 28 * k.s, 28 * k.s, LP);
                LP.setPathEffect(null);
                float fx = 1400, fy = 250;
                Path tile = new Path();
                tile.addRoundRect(new RectF(-108, -108, 108, 108), 30, 30, Path.Direction.CW);
                k.shape(tf(k, tile, fx, fy, 1, 12), 0xFFBA68C8);
                k.c.save();
                k.c.rotate(12, k.X(fx), k.Y(fy));
                k.shape(glyph(k, "途", fx, fy - 4, 152), 0xFFFFFFFF);
                k.c.restore();
                k.speed(fx - 135, fy - 55, 3, 0xAAFFFFFF);
                k.spark(1560, 150, 22, 0xFFFFFFFF); k.spark(1280, 160, 18, 0xFFFFFFFF);
                Critter cat = Critter.cat();
                cat.pose = Toon.HAPPY; cat.lookFront = true;
                Kit.warm(cat, 0.5f);
                k.critter(cat, 290, 860, 520);
                k.spark(560, 250, 24, 0xFFFFFFFF);
            }
        });
    }
}
