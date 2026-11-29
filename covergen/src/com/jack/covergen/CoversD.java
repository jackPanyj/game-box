package com.jack.covergen;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.List;

/** 封面第 D 组：放烟花、口算、数一数、时钟、认字、字母、形状、找不同、拼图、拼音、笔画、古诗、乘法。 */
final class CoversD {

    // ───────── 私有小工具 ─────────

    private static final Paint TP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint LP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF RR = new RectF();

    /** 粗体字（当道具用）：居中画在 (x, y)，ol > 0 时带暖棕描边。 */
    private static void txt(Kit k, String s, float x, float y, float size, int col, float ol) {
        TP.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        TP.setTextAlign(Paint.Align.CENTER);
        TP.setTextSize(size * k.s);
        Paint.FontMetrics fm = TP.getFontMetrics();
        float by = k.Y(y) - (fm.ascent + fm.descent) / 2;
        if (ol > 0) {
            TP.setStyle(Paint.Style.STROKE); TP.setStrokeJoin(Paint.Join.ROUND);
            TP.setStrokeWidth(ol * k.s); TP.setColor(Toon.OUTLINE);
            k.c.drawText(s, k.X(x), by, TP);
        }
        TP.setStyle(Paint.Style.FILL); TP.setColor(col);
        k.c.drawText(s, k.X(x), by, TP);
    }

    /** 多边形路径（虚拟坐标）。 */
    private static Path poly(Kit k, float... xy) {
        Path p = new Path();
        p.moveTo(k.X(xy[0]), k.Y(xy[1]));
        for (int i = 2; i < xy.length; i += 2) p.lineTo(k.X(xy[i]), k.Y(xy[i + 1]));
        p.close();
        return p;
    }

    /** 粗线（虚拟坐标）。 */
    private static void line(Kit k, float x0, float y0, float x1, float y1, float w, int col) {
        LP.setStyle(Paint.Style.STROKE); LP.setStrokeCap(Paint.Cap.ROUND); LP.setStrokeJoin(Paint.Join.ROUND);
        LP.setStrokeWidth(w * k.s); LP.setColor(col); LP.setPathEffect(null);
        k.c.drawLine(k.X(x0), k.Y(y0), k.X(x1), k.Y(y1), LP);
    }

    /** 带描边的粗线（物件化的棍子、指针）。 */
    private static void stick(Kit k, float x0, float y0, float x1, float y1, float w, int col) {
        line(k, x0, y0, x1, y1, w + 10, Toon.OUTLINE);
        line(k, x0, y0, x1, y1, w, col);
    }

    private static void star5(Kit k, float x, float y, float size, float rot, int color) {
        Path p = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(-90 + rot + i * 36);
            float rr = (i % 2 == 0 ? size : size * 0.5f);
            float px = k.X(x + rr * (float) Math.cos(a)), py = k.Y(y + rr * (float) Math.sin(a));
            if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
        }
        p.close();
        k.shape(p, color);
    }

    /** 把几块重叠的轮廓合并成一个外轮廓。 */
    private static Path merge(Path p) {
        Path m = new Path();
        m.op(p, new Path(), Path.Op.UNION);
        return m;
    }

    /** 小人手里画东西用：在手的坐标系里描边 + 填色 + 阴影。 */
    private static void handShape(Canvas c, Paint p, Path pt, int fill) {
        p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(3.6f); p.setColor(Toon.OUTLINE); p.setShader(null);
        c.drawPath(pt, p);
        p.setStyle(Paint.Style.FILL); p.setColor(fill);
        c.drawPath(pt, p);
        RectF r = new RectF();
        pt.computeBounds(r, true);
        p.setShader(Toon.shading(r.left, r.top, r.right, r.bottom));
        c.drawPath(pt, p);
        p.setShader(null);
    }

    /** 烟花：一圈光点射线。 */
    private static void burst(Kit k, float x, float y, float r, int col, int n, float rot) {
        k.blob(x, y, r * 1.25f, (col & 0x00FFFFFF) | 0x22000000);
        k.blob(x, y, r * 0.55f, (col & 0x00FFFFFF) | 0x26000000);
        for (int i = 0; i < n; i++) {
            double a = Math.toRadians(rot + i * 360.0 / n);
            float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
            line(k, x + cs * r * 0.22f, y + sn * r * 0.22f, x + cs * r * 0.86f, y + sn * r * 0.86f, r * 0.055f, col);
            k.blob(x + cs * r, y + sn * r, r * 0.07f, 0xFFFFFFFF);
            k.blob(x + cs * r, y + sn * r, r * 0.045f, col);
        }
        k.blob(x, y, r * 0.09f, 0xFFFFFFFF);
    }

    /** 草莓（数一数里的小东西）。 */
    private static void berry(Kit k, float x, float y, float sz) {
        Path p = new Path();
        p.moveTo(k.X(x), k.Y(y + sz));
        p.cubicTo(k.X(x - sz * 1.15f), k.Y(y + sz * 0.2f), k.X(x - sz * 0.95f), k.Y(y - sz * 0.75f), k.X(x), k.Y(y - sz * 0.62f));
        p.cubicTo(k.X(x + sz * 0.95f), k.Y(y - sz * 0.75f), k.X(x + sz * 1.15f), k.Y(y + sz * 0.2f), k.X(x), k.Y(y + sz));
        p.close();
        k.shape(p, 0xFFF0444C);
        for (int i = 0; i < 7; i++) {
            float sx = x + (float) Math.cos(i * 2.4) * sz * 0.45f, sy = y + 0.1f * sz + (float) Math.sin(i * 2.4) * sz * 0.35f;
            k.blob(sx, sy, sz * 0.055f, 0xFFFFE6A0);
        }
        Path l = new Path();
        float ly = y - sz * 0.62f;
        l.moveTo(k.X(x - sz * 0.62f), k.Y(ly - sz * 0.02f));
        l.lineTo(k.X(x - sz * 0.2f), k.Y(ly - sz * 0.22f));
        l.lineTo(k.X(x), k.Y(ly - sz * 0.4f));
        l.lineTo(k.X(x + sz * 0.2f), k.Y(ly - sz * 0.22f));
        l.lineTo(k.X(x + sz * 0.62f), k.Y(ly - sz * 0.02f));
        l.lineTo(k.X(x), k.Y(ly + sz * 0.16f));
        l.close();
        k.shape(l, 0xFF5CBF4A);
        k.highlight(x - sz * 0.38f, y - sz * 0.15f, sz * 0.28f);
    }

    /** 苹果。 */
    private static void apple(Kit k, float x, float y, float r) {
        line(k, x, y - r * 0.8f, x + r * 0.15f, y - r * 1.25f, r * 0.16f, Toon.OUTLINE);
        k.ball(x, y, r, 0xFFE53935);
        Path l = new Path();
        l.moveTo(k.X(x + r * 0.12f), k.Y(y - r * 1.0f));
        l.quadTo(k.X(x + r * 0.6f), k.Y(y - r * 1.5f), k.X(x + r * 0.85f), k.Y(y - r * 1.05f));
        l.quadTo(k.X(x + r * 0.45f), k.Y(y - r * 0.8f), k.X(x + r * 0.12f), k.Y(y - r * 1.0f));
        l.close();
        k.shape(l, 0xFF66BB6A);
    }

    /** 闹钟。 */
    private static void alarmClock(Kit k, float x, float y, float r, float hour, float min) {
        stick(k, x - r * 0.55f, y + r * 0.75f, x - r * 0.75f, y + r * 1.05f, r * 0.09f, 0xFFB0413E);
        stick(k, x + r * 0.55f, y + r * 0.75f, x + r * 0.75f, y + r * 1.05f, r * 0.09f, 0xFFB0413E);
        stick(k, x - r * 0.62f, y - r * 0.92f, x - r * 0.42f, y - r * 0.72f, r * 0.08f, 0xFF9E9E9E);
        stick(k, x + r * 0.62f, y - r * 0.92f, x + r * 0.42f, y - r * 0.72f, r * 0.08f, 0xFF9E9E9E);
        bell(k, x - r * 0.68f, y - r * 0.98f, r * 0.36f, -40);
        bell(k, x + r * 0.68f, y - r * 0.98f, r * 0.36f, 40);
        k.ball(x, y - r * 1.08f, r * 0.1f, 0xFFFFC94D);
        k.ball(x, y, r, 0xFFEF5350);
        Path face = new Path();
        face.addCircle(k.X(x), k.Y(y), r * 0.82f * k.s, Path.Direction.CW);
        k.shape(face, 0xFFFFFCF2);
        for (int i = 0; i < 12; i++) {
            double a = Math.toRadians(i * 30);
            float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
            boolean big = i % 3 == 0;
            float r0 = r * (big ? 0.6f : 0.66f), r1 = r * 0.74f;
            line(k, x + cs * r0, y + sn * r0, x + cs * r1, y + sn * r1, r * (big ? 0.06f : 0.035f), big ? 0xFF4A2F2B : 0xFFB59A8E);
        }
        double ha = Math.toRadians((hour % 12 + min / 60f) * 30 - 90), ma = Math.toRadians(min * 6 - 90);
        stick(k, x, y, x + (float) Math.cos(ha) * r * 0.4f, y + (float) Math.sin(ha) * r * 0.4f, r * 0.08f, 0xFF3F51B5);
        stick(k, x, y, x + (float) Math.cos(ma) * r * 0.6f, y + (float) Math.sin(ma) * r * 0.6f, r * 0.055f, 0xFFFF7043);
        k.ball(x, y, r * 0.085f, 0xFFFFC94D);
        k.highlight(x - r * 0.45f, y - r * 0.5f, r * 0.3f);
    }

    private static void bell(Kit k, float x, float y, float r, float rot) {
        k.c.save();
        k.c.rotate(rot, k.X(x), k.Y(y));
        Path p = new Path();
        RR.set(k.X(x - r), k.Y(y - r), k.X(x + r), k.Y(y + r));
        p.addArc(RR, 180, 180);
        p.lineTo(k.X(x + r), k.Y(y + r * 0.15f));
        p.lineTo(k.X(x - r), k.Y(y + r * 0.15f));
        p.close();
        k.shape(p, 0xFFFFC94D);
        k.c.restore();
    }

    /** 拼图块路径：方块边长 sz，左上角 (x, y)；tabs 依次是 上 右 下 左：1 凸 -1 凹 0 平。 */
    private static Path piece(Kit k, float x, float y, float sz, int[] tabs) {
        Path p = new Path();
        float[][] c = {{x, y}, {x + sz, y}, {x + sz, y + sz}, {x, y + sz}};
        p.moveTo(k.X(x), k.Y(y));
        for (int e = 0; e < 4; e++) {
            float ax = c[e][0], ay = c[e][1], bx = c[(e + 1) % 4][0], by = c[(e + 1) % 4][1];
            float dx = (bx - ax), dy = (by - ay);
            float nx = dy / sz, ny = -dx / sz;   // 朝外的法线
            int t = tabs[e];
            if (t == 0) { p.lineTo(k.X(bx), k.Y(by)); continue; }
            float h = sz * 0.22f * t;
            p.lineTo(k.X(ax + dx * 0.36f), k.Y(ay + dy * 0.36f));
            p.cubicTo(k.X(ax + dx * 0.40f + nx * h * 0.35f), k.Y(ay + dy * 0.40f + ny * h * 0.35f),
                    k.X(ax + dx * 0.28f + nx * h), k.Y(ay + dy * 0.28f + ny * h),
                    k.X(ax + dx * 0.5f + nx * h * 1.05f), k.Y(ay + dy * 0.5f + ny * h * 1.05f));
            p.cubicTo(k.X(ax + dx * 0.72f + nx * h), k.Y(ay + dy * 0.72f + ny * h),
                    k.X(ax + dx * 0.60f + nx * h * 0.35f), k.Y(ay + dy * 0.60f + ny * h * 0.35f),
                    k.X(ax + dx * 0.64f), k.Y(ay + dy * 0.64f));
            p.lineTo(k.X(bx), k.Y(by));
        }
        p.close();
        return p;
    }

    /** 拼图上的小风景（画在 (x, y, w, h) 里）。 */
    private static void scene(Kit k, float x, float y, float w, float h) {
        Paint p = k.p;
        p.setStyle(Paint.Style.FILL); p.setShader(null);
        p.setColor(0xFF8FD3FF); k.c.drawRect(k.X(x - 80), k.Y(y - 80), k.X(x + w + 80), k.Y(y + h + 80), p);
        k.ball(x + w * 0.78f, y + h * 0.22f, h * 0.11f, 0xFFFFD54F);
        k.cloud(x + w * 0.3f, y + h * 0.2f, w * 0.24f);
        Path hill = new Path();
        hill.moveTo(k.X(x - 80), k.Y(y + h * 0.62f));
        hill.quadTo(k.X(x + w * 0.3f), k.Y(y + h * 0.42f), k.X(x + w * 0.62f), k.Y(y + h * 0.6f));
        hill.quadTo(k.X(x + w * 0.85f), k.Y(y + h * 0.5f), k.X(x + w + 80), k.Y(y + h * 0.58f));
        hill.lineTo(k.X(x + w + 80), k.Y(y + h + 80)); hill.lineTo(k.X(x - 80), k.Y(y + h + 80)); hill.close();
        p.setColor(0xFF7CCB5E); k.c.drawPath(hill, p);
        k.box(x + w * 0.2f - 10, y + h * 0.5f, x + w * 0.2f + 10, y + h * 0.66f, 4, 0xFF8D6E63);
        k.ball(x + w * 0.2f, y + h * 0.45f, h * 0.1f, 0xFF43A047);
        for (int i = 0; i < 3; i++) k.ball(x + w * (0.5f + i * 0.14f), y + h * (0.8f + (i % 2) * 0.06f), h * 0.035f, i == 1 ? 0xFFFFEE58 : 0xFFFF7FAA);
        line(k, x + w * 0.62f, y + h * 0.36f, x + w * 0.6f, y + h * 0.5f, 3, 0xFF6D4C41);
        k.ball(x + w * 0.62f, y + h * 0.3f, h * 0.06f, 0xFFEF5350);
    }

    /** 小火车车厢：中心 x，底边 y。 */
    private static void wagon(Kit k, float x, float y, float w, float h, int col, String s) {
        k.box(x - w / 2, y - h, x + w / 2, y - 18, 22, col);
        k.box(x - w / 2 + 26, y - h + 24, x + w / 2 - 26, y - 48, 18, 0xFFFFFFFF);
        txt(k, s, x, y - h / 2 - 30, h * 0.62f, col, 0);
        k.ball(x - w * 0.28f, y - 8, 30, 0xFF5D5D6E);
        k.ball(x + w * 0.28f, y - 8, 30, 0xFF5D5D6E);
        k.blob(x - w * 0.28f, y - 8, 10, 0xFFCFD8DC);
        k.blob(x + w * 0.28f, y - 8, 10, 0xFFCFD8DC);
    }

    /** 文字云（古诗里飘下来的字）。 */
    private static void wordCloud(Kit k, float x, float y, float w, String s, int col) {
        Path p = new Path();
        float r = w * 0.26f;
        p.addCircle(k.X(x - w * 0.28f), k.Y(y + r * 0.2f), r * k.s, Path.Direction.CW);
        p.addCircle(k.X(x + w * 0.3f), k.Y(y + r * 0.25f), r * 0.9f * k.s, Path.Direction.CW);
        p.addCircle(k.X(x), k.Y(y - r * 0.25f), r * 1.25f * k.s, Path.Direction.CW);
        RR.set(k.X(x - w * 0.5f), k.Y(y), k.X(x + w * 0.5f), k.Y(y + r * 1.15f));
        p.addRoundRect(RR, r * k.s, r * k.s, Path.Direction.CW);
        k.shape(merge(p), 0xFFFFFFFF);
        txt(k, s, x, y + r * 0.12f, w * 0.48f, col, 0);
    }

    // ───────── 封面 ─────────

    static void register(List<Cover> out) {

        // 放烟花：戴蓝毛线帽的小朋友在湖边欢呼，身边是发射小推车，夜空里炸开大烟花
        out.add(new Cover() {
            public String id() { return "tvfirework"; }
            public void draw(Kit k) {
                k.bg(0xFF1B1F5E, 0xFF5B3A9E);
                for (int i = 0; i < 26; i++) {
                    float sx = (i * 397) % 1600, sy = 30 + (i * 173) % 420;
                    k.blob(sx, sy, 3 + (i % 3) * 1.5f, 0xCCFFFFFF);
                }
                burst(k, 1060, 250, 210, 0xFFFF5C8A, 18, 5);
                burst(k, 1420, 390, 150, 0xFFFFD54F, 14, 12);
                burst(k, 760, 150, 120, 0xFF4DD0E1, 12, 0);
                burst(k, 1330, 120, 80, 0xFFB388FF, 10, 9);
                // 城市剪影
                int city = 0xFF2A2468;
                float[] bx = {-10, 120, 230, 330, 470, 600, 700, 860, 980, 1100, 1230, 1360, 1480};
                float[] bh = {200, 260, 170, 300, 220, 160, 250, 190, 280, 210, 240, 180, 260};
                k.p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < bx.length; i++) {
                    k.p.setColor(city);
                    k.c.drawRect(k.X(bx[i]), k.Y(690 - bh[i]), k.X(bx[i] + 130), k.Y(700), k.p);
                    k.p.setColor(0xFFFFD877);
                    for (int w = 0; w < 6; w++) {
                        float wx = bx[i] + 22 + (w % 2) * 52, wy = 690 - bh[i] + 30 + (w / 2) * 52;
                        if (wy < 670 && (i + w) % 3 != 0) k.c.drawRect(k.X(wx), k.Y(wy), k.X(wx + 22), k.Y(wy + 26), k.p);
                    }
                }
                // 湖
                k.p.setColor(0xFF20306E);
                k.c.drawRect(0, k.Y(690), k.c.getWidth(), k.Y(790), k.p);
                for (int i = 0; i < 9; i++) line(k, 900 + i * 60 - (i % 2) * 20, 715 + (i % 3) * 18, 940 + i * 60, 715 + (i % 3) * 18, 6, (i % 2 == 0 ? 0x88FF5C8A : 0x88FFD54F));
                // 岸边
                k.ground(780, 14, 0xFF4E8F5A);
                k.ground(820, 10, 0xFF3F7A4C);
                // 发射小推车
                float cx = 760;
                k.c.save();
                k.c.rotate(12, k.X(cx), k.Y(700));
                k.box(cx - 52, 520, cx + 52, 712, 18, 0xFFE53935);
                k.box(cx - 62, 520, cx + 62, 556, 12, 0xFFFFD54F);
                k.box(cx - 62, 640, cx + 62, 668, 10, 0xFFFFD54F);
                k.c.restore();
                k.box(cx - 120, 700, cx + 120, 760, 16, 0xFF8D6E63);
                k.ball(cx - 80, 772, 30, 0xFF5D5D6E);
                k.ball(cx + 80, 772, 30, 0xFF5D5D6E);
                k.spark(810, 470, 30, 0xFFFFF59D);
                // 小朋友
                Toon kid = new Toon();
                kid.hair = 0xFF3E2723; kid.shirt = 0xFFFF7043; kid.pants = 0xFF3949AB; kid.shoes = 0xFFFFCA28;
                kid.hairStyle = Toon.HAIR_SHORT; kid.hat = Toon.HAT_BEANIE; kid.hatColor = 0xFF42A5F5;
                kid.rebuild();
                kid.pose = Toon.HAPPY; kid.lookFront = true;
                Kit.warm(kid, 0.9f);
                k.toon(kid, 400, 820, 500);
                k.spark(160, 360, 22, 0xFFFFFFFF); k.spark(560, 300, 16, 0xFFFFFFFF);
            }
        });

        // 口算小达人：戴头盔的小宇航员举手欢呼，三个答案泡泡 + 往月亮飞的小火箭
        out.add(new Cover() {
            public String id() { return "tvmath"; }
            public void draw(Kit k) {
                k.bg(0xFF2C2A7A, 0xFF7E57C2);
                for (int i = 0; i < 22; i++) {
                    float sx = (i * 389) % 1600, sy = 30 + (i * 211) % 520;
                    k.blob(sx, sy, 3 + (i % 3) * 1.5f, 0xCCFFFFFF);
                }
                k.blob(1380, 170, 170, 0x22FFF59D);
                k.ball(1380, 170, 110, 0xFFFFE066);
                k.blob(1350, 150, 18, 0x33A0782A); k.blob(1420, 200, 26, 0x33A0782A); k.blob(1405, 120, 12, 0x33A0782A);
                // 火箭
                k.c.save();
                k.c.rotate(35, k.X(1110), k.Y(270));
                float rx = 1110, ry = 270;
                k.shape(poly(k, rx - 22, ry + 85, rx, ry + 165, rx + 22, ry + 85), 0xFFFF9800);
                Path body = new Path();
                body.moveTo(k.X(rx), k.Y(ry - 110));
                body.cubicTo(k.X(rx + 60), k.Y(ry - 60), k.X(rx + 48), k.Y(ry + 40), k.X(rx + 36), k.Y(ry + 90));
                body.lineTo(k.X(rx - 36), k.Y(ry + 90));
                body.cubicTo(k.X(rx - 48), k.Y(ry + 40), k.X(rx - 60), k.Y(ry - 60), k.X(rx), k.Y(ry - 110));
                body.close();
                k.shape(poly(k, rx - 40, ry + 20, rx - 78, ry + 92, rx - 34, ry + 80), 0xFFE53935);
                k.shape(poly(k, rx + 40, ry + 20, rx + 78, ry + 92, rx + 34, ry + 80), 0xFFE53935);
                k.shape(body, 0xFFF5F5F5);
                k.ball(rx, ry - 20, 24, 0xFF4FC3F7);
                k.c.restore();
                k.spark(980, 420, 18, 0xFFFFFFFF); k.spark(1250, 110, 14, 0xFFFFFFFF);
                k.ground(780, 22, 0xFF5E4BB0);
                k.ground(830, 12, 0xFF4B3C99);
                int[] cols = {0xFFFF7043, 0xFF42A5F5, 0xFF66BB6A};
                for (int i = 0; i < 3; i++) {
                    float bx = 860 + i * 230, by = 640 - (i == 2 ? 30 : 0);
                    float r = i == 2 ? 110 : 92;
                    k.shadow(bx, 790, r * 0.8f, 14);
                    k.ball(bx, by, r, cols[i]);
                    txt(k, String.valueOf(i + 1), bx, by + 4, r * 1.25f, 0xFFFFFFFF, 12);
                }
                k.spark(1450, 520, 26, 0xFFFFF59D);
                Toon kid = new Toon();
                kid.skin = 0xFFFFDDC1; kid.hair = 0xFF5D4037; kid.shirt = 0xFFFF8A3D; kid.pants = 0xFF3949AB; kid.shoes = 0xFFECEFF1;
                kid.hairStyle = Toon.HAIR_SHORT; kid.hat = Toon.HAT_HELMET; kid.hatColor = 0xFFE3F2FD;
                kid.rebuild();
                kid.pose = Toon.HAPPY; kid.lookFront = true;
                Kit.warm(kid, 0.9f);
                k.toon(kid, 390, 810, 560);
            }
        });

        // 数一数：小熊团团挥手数草莓，草莓头上冒着 1 2 3
        out.add(new Cover() {
            public String id() { return "tvcount"; }
            public void draw(Kit k) {
                k.bg(0xFFFFE08A, 0xFFFFF4D6);
                k.blob(1420, 130, 190, 0x33FFFFFF);
                k.ball(1420, 130, 80, 0xFFFFC233);
                k.cloud(260, 120, 220); k.cloud(980, 90, 170);
                k.ground(700, 36, 0xFFA5D86E);
                k.ground(770, 22, 0xFF86C653);
                float[] xs = {820, 1060, 1300}, ys = {470, 410, 470};
                int[] tc = {0xFFFF7043, 0xFF42A5F5, 0xFF66BB6A};
                for (int i = 0; i < 3; i++) {
                    k.shadow(xs[i], 740, 60, 12);
                    berry(k, xs[i], ys[i], 105);
                    float tx = xs[i], ty = ys[i] - 185;
                    k.ball(tx, ty, 52, tc[i]);
                    txt(k, String.valueOf(i + 1), tx, ty + 3, 72, 0xFFFFFFFF, 10);
                }
                k.spark(950, 230, 22, 0xFFFFFFFF); k.spark(1460, 330, 18, 0xFFFFFFFF);
                Critter bear = Critter.bear();
                bear.body = Color.rgb(161, 120, 88); bear.belly = Color.rgb(239, 214, 186); bear.inner = Color.rgb(239, 154, 154);
                bear.rebuild(); bear.lookFront = true;
                bear.pose = Toon.WAVE;
                Kit.warm(bear, 0.8f);
                k.critter(bear, 360, 820, 600);
            }
        });

        // 认识时钟：猫头鹰嘟嘟站在大红闹钟旁边，钟停在 10:10
        out.add(new Cover() {
            public String id() { return "tvclock"; }
            public void draw(Kit k) {
                k.bg(0xFF7FD8D0, 0xFFE4FBF5);
                k.blob(1050, 430, 420, 0x30FFFFFF);
                k.cloud(220, 140, 220); k.cloud(1450, 110, 180);
                k.ground(760, 26, 0xFF8BCF8A);
                k.ground(810, 14, 0xFF6DB86E);
                k.shadow(1060, 790, 260, 22);
                alarmClock(k, 1060, 430, 300, 10, 10);
                k.spark(1460, 330, 26, 0xFFFFFFFF); k.spark(700, 180, 20, 0xFFFFFFFF);
                Critter owl = Critter.chick();
                owl.body = Color.rgb(141, 110, 99); owl.belly = Color.rgb(215, 204, 200); owl.inner = Color.rgb(188, 170, 164);
                owl.ears = Critter.EAR_CAT; owl.accent = Color.rgb(255, 167, 38);
                owl.rebuild(); owl.lookFront = true;
                owl.pose = Toon.WAVE;
                Kit.warm(owl, 0.8f);
                k.critter(owl, 370, 820, 580);
            }
        });

        // 认字卡片：小熊猫跳起来，身边是“山”的图卡和字卡
        out.add(new Cover() {
            public String id() { return "tvhanzi"; }
            public void draw(Kit k) {
                k.bg(0xFFF0505A, 0xFFFFC2A8);
                k.blob(1250, 420, 420, 0x22FFFFFF);
                k.blob(120, 120, 140, 0x22FFFFFF);
                k.ground(780, 22, 0xFFF59A86);
                k.c.save();
                k.c.rotate(-8, k.X(870), k.Y(470));
                k.box(720, 270, 1020, 640, 30, 0xFFFFFFFF);
                k.box(744, 294, 996, 560, 20, 0xFFBFE8FF);
                k.shape(poly(k, 760, 540, 840, 380, 910, 540), 0xFF66BB6A);
                k.shape(poly(k, 850, 540, 930, 340, 990, 540), 0xFF43A047);
                k.ball(950, 330, 22, 0xFFFFD54F);
                star5(k, 820, 600, 18, 0, 0xFFFFC233); star5(k, 870, 600, 18, 0, 0xFFFFC233); star5(k, 920, 600, 18, 0, 0xFFFFC233);
                k.c.restore();
                k.c.save();
                k.c.rotate(7, k.X(1260), k.Y(450));
                k.box(1080, 220, 1440, 660, 34, 0xFFFFFFFF);
                txt(k, "山", 1260, 450, 270, 0xFFD84315, 0);
                k.c.restore();
                k.spark(1040, 250, 30, 0xFFFFFFFF); k.spark(1500, 700, 22, 0xFFFFFFFF);
                Critter panda = Critter.bear();
                panda.body = Color.rgb(250, 250, 250); panda.belly = Color.WHITE; panda.inner = Color.rgb(66, 66, 66);
                panda.rebuild(); panda.lookFront = true;
                panda.pose = Toon.HAPPY;
                Kit.warm(panda, 0.55f);
                k.critter(panda, 360, 820, 590);
            }
        });

        // 字母乐园：扎辫子的小女孩欢呼，旁边垒着 A B C 字母积木
        out.add(new Cover() {
            public String id() { return "tvabc"; }
            public void draw(Kit k) {
                k.bg(0xFFFF9EC7, 0xFFFFE3F0);
                k.blob(1250, 380, 380, 0x26FFFFFF);
                k.cloud(250, 130, 200); k.cloud(1430, 100, 170);
                k.ground(770, 24, 0xFFB79AF0);
                k.ground(815, 12, 0xFF9C7FE0);
                k.shadow(1090, 770, 300, 18);
                k.box(830, 520, 1070, 760, 30, 0xFFEF5350);
                txt(k, "A", 950, 645, 200, 0xFFFFFFFF, 14);
                k.box(1110, 520, 1350, 760, 30, 0xFF42A5F5);
                txt(k, "B", 1230, 645, 200, 0xFFFFFFFF, 14);
                k.c.save();
                k.c.rotate(-9, k.X(1090), k.Y(400));
                k.box(970, 280, 1210, 520, 30, 0xFF66BB6A);
                txt(k, "C", 1090, 405, 200, 0xFFFFFFFF, 14);
                k.c.restore();
                line(k, 1450, 335, 1420, 600, 4, Toon.OUTLINE);
                k.ball(1450, 240, 95, 0xFFFFCA28);
                txt(k, "a", 1450, 228, 130, 0xFFFFFFFF, 12);
                k.spark(800, 330, 26, 0xFFFFFFFF); k.spark(1500, 640, 18, 0xFFFFFFFF);
                Toon girl = new Toon();
                girl.hairStyle = Toon.HAIR_PIGTAIL; girl.shirt = 0xFFFF7FAA; girl.pants = 0xFF8E6CEF;
                girl.skirt = true; girl.shoes = 0xFFFFFFFF; girl.rebuild();
                girl.lookFront = true; girl.pose = Toon.HAPPY;
                Kit.warm(girl, 0.9f);
                k.toon(girl, 400, 800, 540);
            }
        });

        // 形状颜色：短发小朋友举着星星积木，旁边是形状盒子
        out.add(new Cover() {
            public String id() { return "tvshapes"; }
            public void draw(Kit k) {
                k.bg(0xFFFFC24D, 0xFFFFEAB0);
                int[] fl = {0xFF4FC3F7, 0xFF81C784, 0xFFFFB74D, 0xFFBA68C8, 0xFFF06292};
                line(k, -20, 40, 1620, 60, 4, 0x994A2F2B);
                for (int i = 0; i < 13; i++) {
                    float fx = 30 + i * 125, fy = 41 + i * 1.5f;
                    k.shape(poly(k, fx - 38, fy, fx + 38, fy, fx, fy + 70), fl[i % 5]);
                }
                k.blob(1150, 430, 380, 0x26FFFFFF);
                k.p.setStyle(Paint.Style.FILL);
                k.p.setColor(0xFFD69A5C); k.c.drawRect(0, k.Y(720), k.c.getWidth(), k.c.getHeight(), k.p);
                for (int i = 0; i < 3; i++) line(k, -10, 760 + i * 50, 1610, 760 + i * 50, 4, 0x55804A20);
                k.shadow(1150, 715, 330, 20);
                k.box(830, 380, 1470, 700, 40, 0xFF42A5F5);
                int hole = 0xFF1E4F9A;
                k.p.setColor(hole);
                Path s = new Path();
                for (int i = 0; i < 10; i++) {
                    double a = Math.toRadians(-90 + i * 36);
                    float rr = (i % 2 == 0 ? 85 : 42);
                    float px = k.X(990 + rr * (float) Math.cos(a)), py = k.Y(550 + rr * (float) Math.sin(a));
                    if (i == 0) s.moveTo(px, py); else s.lineTo(px, py);
                }
                s.close(); k.c.drawPath(s, k.p);
                k.c.drawCircle(k.X(1150), k.Y(550), 70 * k.s, k.p);
                k.c.drawPath(poly(k, 1310, 475, 1390, 615, 1230, 615), k.p);
                k.shape(poly(k, 690, 640, 770, 780, 610, 780), 0xFFFFEE58);
                Path hex = new Path();
                for (int i = 0; i < 6; i++) {
                    double a = Math.toRadians(30 + i * 60);
                    float px = k.X(1380 + 75 * (float) Math.cos(a)), py = k.Y(800 + 75 * (float) Math.sin(a));
                    if (i == 0) hex.moveTo(px, py); else hex.lineTo(px, py);
                }
                hex.close(); k.shape(hex, 0xFFEF5350);
                k.ball(1170, 810, 60, 0xFFAB47BC);
                k.spark(820, 250, 24, 0xFFFFFFFF); k.spark(1520, 300, 18, 0xFFFFFFFF);
                Toon kid = new Toon();
                kid.skin = 0xFFFFDDC1; kid.hair = 0xFF5D4037; kid.shirt = 0xFF66BB6A; kid.pants = 0xFF3F51B5;
                kid.shoes = 0xFFFF7043; kid.hairStyle = Toon.HAIR_BOB; kid.shorts = true; kid.rebuild();
                kid.pose = Toon.HAPPY; kid.lookFront = true;
                kid.holding = true; kid.aim = 60;
                kid.hand = new Toon.Hand() {
                    public void draw(Canvas c, Paint p) {
                        Path st = new Path();
                        for (int i = 0; i < 10; i++) {
                            double a = Math.toRadians(-90 + i * 36);
                            float rr = (i % 2 == 0 ? 46 : 23);
                            float px = 34 + rr * (float) Math.cos(a), py = rr * (float) Math.sin(a);
                            if (i == 0) st.moveTo(px, py); else st.lineTo(px, py);
                        }
                        st.close();
                        handShape(c, p, st, 0xFFFFB300);
                    }
                };
                Kit.warm(kid, 0.9f);
                k.toon(kid, 400, 820, 540);
            }
        });

        // 找不同：小猫拿着大放大镜，后面两张小图，右图圈出一处不同
        out.add(new Cover() {
            public String id() { return "tvdiff"; }
            public void draw(Kit k) {
                k.bg(0xFFFF8FAB, 0xFFFFE0E8);
                k.blob(1150, 420, 400, 0x26FFFFFF);
                k.ground(790, 16, 0xFFF7A8BC);
                float[] px = {760, 1150};
                float[] rot = {-5, 5};
                for (int i = 0; i < 2; i++) {
                    k.c.save();
                    k.c.rotate(rot[i], k.X(px[i] + 160), k.Y(430));
                    k.box(px[i], 230, px[i] + 330, 640, 26, 0xFFFFFFFF);
                    k.c.save();
                    RR.set(k.X(px[i] + 20), k.Y(250), k.X(px[i] + 310), k.Y(620));
                    k.c.clipRect(RR);
                    k.p.setStyle(Paint.Style.FILL); k.p.setColor(0xFF9EDBFF); k.c.drawRect(RR, k.p);
                    k.p.setColor(0xFF8BD06A);
                    k.c.drawRect(k.X(px[i] + 20), k.Y(500), k.X(px[i] + 310), k.Y(620), k.p);
                    k.box(px[i] + 80, 400, px[i] + 100, 510, 6, 0xFF8D6E63);
                    k.ball(px[i] + 90, 390, 50, 0xFF43A047);
                    k.ball(px[i] + 240, 310, 34, 0xFFFFD54F);
                    if (i == 0) {
                        line(k, px[i] + 225, 430, px[i] + 222, 500, 3, 0xFF6D4C41);
                        k.ball(px[i] + 225, 410, 26, 0xFFEF5350);
                    }
                    k.ball(px[i] + 230, 560, 18, i == 0 ? 0xFFFF7FAA : 0xFFFFEE58);
                    k.c.restore();
                    k.c.restore();
                }
                LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(10 * k.s); LP.setColor(0xFFE53935); LP.setPathEffect(null);
                k.c.drawCircle(k.X(1380), k.Y(440), 62 * k.s, LP);
                k.spark(560, 220, 22, 0xFFFFFFFF); k.spark(1500, 720, 20, 0xFFFFFFFF);
                Critter cat = Critter.cat();
                cat.lookFront = true; cat.pose = Toon.HAPPY;
                Kit.warm(cat, 0.55f);
                k.critter(cat, 320, 820, 580);
                float gx = 650, gy = 360, hx = 470, hy = 530;
                stick(k, hx, hy, gx - 80, gy + 80, 34, 0xFF8D5A3B);
                Path ring = new Path();
                ring.addCircle(k.X(gx), k.Y(gy), 125 * k.s, Path.Direction.CW);
                ring.addCircle(k.X(gx), k.Y(gy), 98 * k.s, Path.Direction.CCW);
                k.blob(gx, gy, 100, 0xAAE8F7FF);
                k.ball(gx + 10, gy - 10, 34, 0xFFEF5350);
                line(k, gx + 10, gy + 24, gx + 6, gy + 90, 4, 0xFF6D4C41);
                k.shape(ring, 0xFFFFB300);
                k.highlight(gx - 42, gy - 42, 40);
                k.ball(hx, hy, 26, 0xFFFFB347);
            }
        });

        // 拼拼图：橘猫在拼一幅风景拼图，最后一块正飞过去
        out.add(new Cover() {
            public String id() { return "tvjigsaw"; }
            public void draw(Kit k) {
                k.bg(0xFF8EC9FF, 0xFFE5F3FF);
                k.blob(1130, 440, 400, 0x30FFFFFF);
                k.cloud(220, 120, 200);
                k.ground(790, 16, 0xFFB3D4F5);
                float sz = 240, ox = 760, oy = 250;
                int[][] tabs = {{0, 1, -1, 0}, {0, 0, 1, -1}, {1, -1, 0, 0}, {-1, 0, 0, 1}};
                k.shadow(ox + sz, oy + sz * 2 + 40, sz * 1.1f, 18);
                k.box(ox - 34, oy - 34, ox + sz * 2 + 34, oy + sz * 2 + 34, 28, 0xFFFFFFFF);
                k.box(ox - 6, oy - 6, ox + sz * 2 + 6, oy + sz * 2 + 6, 10, 0xFFE3EEF8);
                for (int i = 0; i < 3; i++) {
                    float px = ox + (i % 2) * sz, py = oy + (i / 2) * sz;
                    drawPiece(k, piece(k, px, py, sz, tabs[i]), ox, oy, sz);
                }
                Path hole = piece(k, ox + sz, oy + sz, sz, tabs[3]);
                LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(5 * k.s); LP.setColor(0x994A2F2B);
                LP.setPathEffect(new DashPathEffect(new float[]{18 * k.s, 12 * k.s}, 0));
                k.c.drawPath(hole, LP); LP.setPathEffect(null);
                k.c.save();
                float fx = 1250, fy = 120;
                k.c.translate(k.X(fx) - k.X(ox + sz), k.Y(fy) - k.Y(oy + sz));
                k.c.rotate(14, k.X(ox + sz * 1.5f), k.Y(oy + sz * 1.5f));
                drawPiece(k, piece(k, ox + sz, oy + sz, sz, tabs[3]), ox, oy, sz);
                k.c.restore();
                k.spark(1220, 110, 24, 0xFFFFFFFF); k.spark(700, 200, 20, 0xFFFFFFFF);
                Critter cat = Critter.cat();
                cat.body = 0xFFFFB74D; cat.rebuild();
                cat.lookFront = true; cat.pose = Toon.WAVE;
                Kit.warm(cat, 0.8f);
                k.critter(cat, 340, 820, 590);
            }
        });

        // 拼音拼读：小白兔跳跳看着拼音小火车 b + a
        out.add(new Cover() {
            public String id() { return "tvpinyin"; }
            public void draw(Kit k) {
                k.bg(0xFF9EE6C4, 0xFFE8FFF3);
                k.blob(1150, 380, 380, 0x30FFFFFF);
                k.cloud(260, 120, 210); k.cloud(1400, 110, 190);
                k.ground(690, 20, 0xFF7CCB8E);
                k.p.setStyle(Paint.Style.FILL); k.p.setColor(0xFF6DB87F);
                k.c.drawRect(0, k.Y(700), k.c.getWidth(), k.c.getHeight(), k.p);
                for (int i = 0; i < 17; i++) k.box(i * 100 - 10, 700, i * 100 + 40, 730, 6, 0xFFA1887F);
                line(k, -10, 705, 1610, 705, 10, 0xFF78909C);
                wagon(k, 1110, 690, 240, 230, 0xFFEF5350, "b");
                wagon(k, 1380, 690, 240, 230, 0xFFFFB300, "a");
                line(k, 960, 640, 990, 640, 12, Toon.OUTLINE);
                line(k, 1230, 640, 1260, 640, 12, Toon.OUTLINE);
                float ex = 830;
                k.box(ex + 20, 380, ex + 120, 520, 18, 0xFF1E88E5);
                k.box(ex + 38, 400, ex + 102, 460, 12, 0xFFBBDEFB);
                k.box(ex - 150, 500, ex + 130, 672, 28, 0xFF3949AB);
                k.box(ex - 90, 400, ex - 40, 510, 10, 0xFF283593);
                k.box(ex - 102, 380, ex - 28, 410, 10, 0xFFEF5350);
                k.ball(ex - 150, 600, 22, 0xFFFFE082);
                k.ball(ex - 70, 682, 38, 0xFF5D5D6E); k.ball(ex + 70, 682, 38, 0xFF5D5D6E);
                k.cloud(ex - 80, 320, 120); k.cloud(ex - 20, 250, 90);
                k.spark(1250, 330, 24, 0xFFFFFFFF); k.spark(1500, 260, 18, 0xFFFFFFFF);
                Critter bunny = Critter.bunny();
                bunny.inner = Color.rgb(255, 171, 190); bunny.rebuild();
                bunny.lookFront = true; bunny.pose = Toon.HAPPY;
                Kit.warm(bunny, 0.55f);
                k.critter(bunny, 340, 830, 580);
            }
        });

        // 笔画笔顺：小猫墨墨拿着毛笔，田字格里“十”字写到一半
        out.add(new Cover() {
            public String id() { return "tvstroke"; }
            public void draw(Kit k) {
                k.bg(0xFFFFAE6B, 0xFFFFE6CC);
                k.blob(1130, 440, 400, 0x26FFFFFF);
                k.ground(790, 16, 0xFFF7C394);
                k.c.save();
                k.c.rotate(4, k.X(1130), k.Y(450));
                k.box(850, 170, 1410, 730, 34, 0xFFFFFFFF);
                LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(6 * k.s); LP.setColor(0xFFE57373); LP.setPathEffect(null);
                RR.set(k.X(890), k.Y(210), k.X(1370), k.Y(690));
                k.c.drawRect(RR, LP);
                LP.setStrokeWidth(4 * k.s);
                LP.setPathEffect(new DashPathEffect(new float[]{16 * k.s, 12 * k.s}, 0));
                k.c.drawLine(k.X(1130), k.Y(210), k.X(1130), k.Y(690), LP);
                k.c.drawLine(k.X(890), k.Y(450), k.X(1370), k.Y(450), LP);
                LP.setPathEffect(null);
                line(k, 960, 440, 1300, 440, 54, 0xFFE0E0E0);
                line(k, 1130, 250, 1130, 650, 54, 0xFFE0E0E0);
                line(k, 960, 440, 1300, 440, 54, 0xFF3E2C28);
                line(k, 1130, 250, 1130, 470, 54, 0xFFFF8A3D);
                k.c.restore();
                k.c.save();
                k.c.rotate(-30, k.X(1150), k.Y(470));
                k.box(1130, 60, 1170, 380, 16, 0xFFC68B4F);
                k.box(1124, 330, 1176, 380, 10, 0xFF8D5A3B);
                Path tip = new Path();
                tip.moveTo(k.X(1124), k.Y(380));
                tip.cubicTo(k.X(1120), k.Y(420), k.X(1140), k.Y(450), k.X(1150), k.Y(480));
                tip.cubicTo(k.X(1160), k.Y(450), k.X(1180), k.Y(420), k.X(1176), k.Y(380));
                tip.close();
                k.shape(tip, 0xFF3E2C28);
                k.c.restore();
                k.spark(800, 220, 24, 0xFFFFFFFF); k.spark(1480, 760, 18, 0xFFFFFFFF);
                Critter cat = Critter.cat();
                cat.lookFront = true; cat.pose = Toon.WAVE;
                Kit.warm(cat, 0.8f);
                k.critter(cat, 340, 820, 590);
            }
        });

        // 古诗填空：小狐狸果果举着篮子接住飘下来的字云，背后是展开的诗卷
        out.add(new Cover() {
            public String id() { return "tvpoem"; }
            public void draw(Kit k) {
                k.bg(0xFFB59CF0, 0xFFF1E8FF);
                k.ball(200, 140, 70, 0xFFFFF1A8);
                k.ground(700, 40, 0xFF9C88DE);
                k.ground(770, 24, 0xFF8574CC);
                k.box(760, 70, 1500, 340, 16, 0xFFFFF6DC);
                k.box(738, 50, 772, 360, 14, 0xFF8D5A3B);
                k.box(1488, 50, 1522, 360, 14, 0xFF8D5A3B);
                for (int r = 0; r < 2; r++) {
                    for (int i = 0; i < 7; i++) {
                        float cx = 856 + i * 90, cy = 150 + r * 116;
                        if (r == 0 && i == 2) {
                            k.box(cx - 38, cy - 38, cx + 38, cy + 38, 12, 0xFFFFE082);
                            txt(k, "?", cx, cy, 56, 0xFFFF8F00, 0);
                            continue;
                        }
                        k.box(cx - 28, cy - 28, cx + 28, cy + 28, 10, 0xFFD7C4A8);
                    }
                }
                wordCloud(k, 1000, 520, 220, "月", 0xFF5E35B1);
                wordCloud(k, 1340, 600, 200, "山", 0xFF8E8E9E);
                k.spark(1500, 430, 24, 0xFFFFFFFF); k.spark(160, 300, 18, 0xFFFFFFFF);
                Critter fox = Critter.fox();
                fox.lookFront = true; fox.pose = Toon.HAPPY;
                Kit.warm(fox, 0.55f);
                float fx = 600;
                k.critter(fox, fx, 830, 560);
                Path bk = new Path();
                bk.moveTo(k.X(fx - 190), k.Y(650));
                bk.lineTo(k.X(fx + 190), k.Y(650));
                bk.lineTo(k.X(fx + 145), k.Y(800));
                bk.lineTo(k.X(fx - 145), k.Y(800));
                bk.close();
                k.shape(bk, 0xFFC68B4F);
                for (int i = 0; i < 3; i++) line(k, fx - 170, 695 + i * 36, fx + 170, 695 + i * 36, 5, 0x664A2F2B);
                k.box(fx - 205, 632, fx + 205, 666, 14, 0xFFA86F3D);
            }
        });

        // 乘法口诀：松鼠栗栗在苹果树下分果子，地上一篮一篮
        out.add(new Cover() {
            public String id() { return "tvtimes"; }
            public void draw(Kit k) {
                k.bg(0xFFBDE8A0, 0xFFFFF8C8);
                k.ball(130, 120, 70, 0xFFFFD54F);
                k.ground(740, 26, 0xFF8BC34A);
                k.ground(800, 14, 0xFF7CB342);
                k.box(1110, 380, 1210, 760, 30, 0xFF8D6E63);
                Path crown = new Path();
                float[][] bb = {{1000, 300, 170}, {1180, 230, 200}, {1360, 310, 170}, {1100, 400, 150}, {1290, 410, 150}};
                for (float[] b : bb) crown.addCircle(k.X(b[0]), k.Y(b[1]), b[2] * k.s, Path.Direction.CW);
                k.shape(merge(crown), 0xFF66BB6A);
                k.blob(1120, 200, 60, 0x2BFFFFFF);
                float[][] ap = {{960, 300}, {1090, 210}, {1250, 180}, {1380, 290}, {1180, 360}, {1040, 420}, {1320, 430}, {1440, 380}, {1150, 280}};
                for (float[] a : ap) apple(k, a[0], a[1], 34);
                for (int b = 0; b < 2; b++) {
                    float bx = b == 0 ? 760 : 1420, by = 760;
                    for (int i = 0; i < 3; i++) apple(k, bx - 50 + i * 50, by - 100 - (i == 1 ? 18 : 0), 32);
                    Path bk = new Path();
                    bk.moveTo(k.X(bx - 110), k.Y(by - 100));
                    bk.lineTo(k.X(bx + 110), k.Y(by - 100));
                    bk.lineTo(k.X(bx + 85), k.Y(by));
                    bk.lineTo(k.X(bx - 85), k.Y(by));
                    bk.close();
                    k.shape(bk, 0xFFC68B4F);
                    line(k, bx - 95, by - 60, bx + 95, by - 60, 5, 0x664A2F2B);
                    line(k, bx - 88, by - 28, bx + 88, by - 28, 5, 0x664A2F2B);
                }
                k.box(560, 140, 860, 300, 24, 0xFFFFF3D6);
                txt(k, "2×3", 710, 222, 104, 0xFF558B2F, 0);
                k.spark(900, 520, 20, 0xFFFFFFFF);
                Critter sq = Critter.fox();
                sq.body = Color.rgb(181, 101, 29); sq.belly = Color.rgb(255, 224, 178);
                sq.inner = Color.rgb(93, 64, 55); sq.rebuild();
                sq.lookFront = true; sq.pose = Toon.HAPPY;
                Kit.warm(sq, 0.55f);
                k.critter(sq, 330, 820, 590);
            }
        });
    }

    /** 画一块带风景的拼图。 */
    private static void drawPiece(Kit k, Path pc, float ox, float oy, float sz) {
        k.shape(pc, 0xFFFFFFFF);
        k.c.save(); k.c.clipPath(pc);
        scene(k, ox, oy, sz * 2, sz * 2);
        k.c.restore();
        LP.setStyle(Paint.Style.STROKE); LP.setStrokeWidth(5 * k.s); LP.setColor(Toon.OUTLINE); LP.setPathEffect(null);
        k.c.drawPath(pc, LP);
    }
}
