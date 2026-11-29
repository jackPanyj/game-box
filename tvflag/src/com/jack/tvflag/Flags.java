package com.jack.tvflag;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 国旗：全部用 Canvas 现画（没有图片），颜色和图案按各国国旗的官方规格画。
 * 每面旗在“高度 = 1”的单位里设计，宽 = 宽高比 ASPECT[id]；draw 时整体缩放到 (w, h)。
 */
final class Flags {
    static final int CN = 0, US = 1, JP = 2, KR = 3, UK = 4, FR = 5, DE = 6, RU = 7, BR = 8, CA = 9, AU = 10, IT = 11, IN = 12, TH = 13,
            SG = 14, NL = 15, SE = 16, CH = 17, GR = 18, TR = 19, VN = 20, IE = 21, NO = 22, FI = 23, PL = 24, NZ = 25, CL = 26;
    static final int COUNT = 27;

    static final String[] NAME = {"中国", "美国", "日本", "韩国", "英国", "法国", "德国", "俄罗斯", "巴西", "加拿大", "澳大利亚", "意大利", "印度", "泰国",
            "新加坡", "荷兰", "瑞典", "瑞士", "希腊", "土耳其", "越南", "爱尔兰", "挪威", "芬兰", "波兰", "新西兰", "智利"};
    /** 代表小动物 / 小物件（都是老 emoji）。 */
    static final String[] MASCOT = {"🐼", "🗽", "🗻", "🥋", "💂", "🗼", "🏰", "🐻", "⚽", "🍁", "🐨", "🍕", "🐅", "🐘",
            "🦁", "🌷", "🦌", "🧀", "🏛", "🕌", "🍜", "☘", "⛷", "🎅", "🦅", "🐑", "⛰"};
    /** 国旗的小知识（一句话，都是事实）。 */
    static final String[] TIP = {"五星红旗：一颗大星，四颗小星", "一共有 50 颗星星", "白底中间一个红太阳", "太极旗：中间有红蓝太极", "米字旗：红白蓝三种颜色",
            "蓝、白、红三条竖条", "黑、红、金三条横条", "白、蓝、红三条横条", "绿底黄菱形，里面有蓝圆球", "中间有一片红枫叶", "有一颗大星和南十字星",
            "绿、白、红三条竖条", "中间有一个蓝色的法轮", "红、白、蓝，一共五条", "红白两色，有月牙和五颗星", "红、白、蓝三条横条", "蓝底，黄色的十字",
            "红底，白色的十字，是方形的", "蓝白条纹，左上角有白十字", "红底，有白月牙和白星星", "红底，中间一颗黄星星", "绿、白、橙三条竖条",
            "红底，蓝边白十字", "白底，蓝色的十字", "上面白，下面红", "蓝底，有四颗红星星", "左上角蓝底白星，下面红色"};
    static final float[] ASPECT = {1.5f, 1.9f, 1.5f, 1.5f, 2f, 1.5f, 5f / 3, 1.5f, 10f / 7, 2f, 2f, 1.5f, 1.5f, 1.5f,
            1.5f, 1.5f, 1.6f, 1f, 1.5f, 1.5f, 1.5f, 2f, 11f / 8, 18f / 11, 1.6f, 2f, 1.5f};

    private static final float STAR_IN = 0.381966f;   // 正五角星内外半径比

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pa = new Path();
    private final RectF r = new RectF();

    private static final float[] NZ_X = {1.5f, 1.698f, 1.269f, 1.5f}, NZ_Y = {0.2f, 0.372f, 0.4325f, 0.8f};
    private static final float[] NZ_W = {0.0757f, 0.0673f, 0.0757f, 0.084f}, NZ_R = {0.05f, 0.0417f, 0.05f, 0.0583f};
    private static final float[] CA_LEAF = {1.0188f, 0.9229f, 1.0094f, 0.7431f, 1.0325f, 0.7227f, 1.2115f, 0.7542f, 1.1873f, 0.6875f, 1.1915f, 0.6723f,
            1.3875f, 0.5135f, 1.3433f, 0.4929f, 1.3362f, 0.4765f, 1.3750f, 0.3573f, 1.2621f, 0.3812f, 1.2469f, 0.3733f, 1.2250f, 0.3219f,
            1.1369f, 0.4165f, 1.1138f, 0.4046f, 1.1562f, 0.1854f, 1.0881f, 0.2248f, 1.0692f, 0.2192f, 1.0000f, 0.0833f, 0.9308f, 0.2192f,
            0.9119f, 0.2248f, 0.8438f, 0.1854f, 0.8862f, 0.4046f, 0.8631f, 0.4165f, 0.7750f, 0.3219f, 0.7531f, 0.3733f, 0.7379f, 0.3812f,
            0.6250f, 0.3573f, 0.6637f, 0.4765f, 0.6567f, 0.4929f, 0.6125f, 0.5135f, 0.8085f, 0.6723f, 0.8127f, 0.6875f, 0.7885f, 0.7542f,
            0.9675f, 0.7227f, 0.9906f, 0.7431f, 0.9812f, 0.9229f};
    /** 巴西国旗上的 27 颗星：x, y, 半径（旗面坐标，原点在中心）。 */
    private static final float[] BR_STARS = {-600, -132, 31.5f, -535, 177, 31.5f, -625, 243, 26.25f, -463, 132, 15, -382, 250, 26.25f, -404, 323, 21,
            228, -228, 31.5f, 515, 258, 31.5f, 617, 265, 21, 545, 323, 26.25f, 368, 477, 26.25f, 367, 551, 21, 441, 419, 21, 500, 382, 26.25f,
            365, 405, 21, -280, 30, 26.25f, 200, -37, 21, 0, 330, 31.5f, 85, 184, 26.25f, 0, 118, 26.25f, -74, 184, 21, -37, 235, 15,
            220, 495, 26.25f, 283, 430, 21, 162, 412, 21, -295, 390, 31.5f, 0, 575, 10.5f};

    // ------------------------------------------------------------------ 小工具

    private void rect(int color, float l, float t, float rr, float b) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        cv.drawRect(l, t, rr, b, p);
    }

    private void circle(int color, float x, float y, float rad) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        cv.drawCircle(x, y, rad, p);
    }

    /** 五角星：rot = 0 时一个角朝上，顺时针转 rot 度。n 角星用 ratio 控制胖瘦。 */
    private void star(int color, float cx, float cy, float rad, float rot, int n, float ratio) {
        pa.reset();
        for (int i = 0; i < 2 * n; i++) {
            double a = Math.toRadians(-90 + rot + i * 180.0 / n);
            float rr = i % 2 == 0 ? rad : rad * ratio;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) pa.moveTo(x, y); else pa.lineTo(x, y);
        }
        pa.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        cv.drawPath(pa, p);
    }

    private void star(int color, float cx, float cy, float rad, float rot) { star(color, cx, cy, rad, rot, 5, STAR_IN); }

    private void poly(int color, float... xy) {
        pa.reset();
        for (int i = 0; i < xy.length; i += 2) { if (i == 0) pa.moveTo(xy[0], xy[1]); else pa.lineTo(xy[i], xy[i + 1]); }
        pa.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        cv.drawPath(pa, p);
    }

    private void line(int color, float width, float x0, float y0, float x1, float y1) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setColor(color);
        cv.drawLine(x0, y0, x1, y1, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void vbands(float a, int... cols) {   // 竖条，等宽
        float w = a / cols.length;
        for (int i = 0; i < cols.length; i++) rect(cols[i], i * w - 0.001f, 0, (i + 1) * w + 0.001f, 1);
    }

    private void hbands(float a, int... cols) {   // 横条，等高
        float h = 1f / cols.length;
        for (int i = 0; i < cols.length; i++) rect(cols[i], 0, i * h - 0.001f, a, (i + 1) * h + 0.001f);
    }

    // ------------------------------------------------------------------ 画旗

    private Canvas cv;

    /** 在 (0,0)-(w,h) 里画第 id 面旗。w/h 应该等于 ASPECT[id]。 */
    void draw(Canvas c, int id, float w, float h) {
        cv = c;
        float a = ASPECT[id];
        c.save();
        c.scale(h, h);   // 以下全是“高度 = 1”的单位
        switch (id) {
            case CN: {
                rect(0xFFEE1C25, 0, 0, a, 1);
                star(0xFFFFFF00, 0.25f, 0.25f, 0.15f, 0);
                star(0xFFFFFF00, 0.5f, 0.1f, 0.05f, 23.036f);
                star(0xFFFFFF00, 0.6f, 0.2f, 0.05f, 45.87f);
                star(0xFFFFFF00, 0.6f, 0.35f, 0.05f, 69.945f);
                star(0xFFFFFF00, 0.5f, 0.45f, 0.05f, 20.66f);
                break;
            }
            case US: {
                for (int i = 0; i < 13; i++) rect(i % 2 == 0 ? 0xFFB22234 : Color.WHITE, 0, i / 13f - 0.001f, a, (i + 1) / 13f + 0.001f);
                float cw = 0.76f, ch = 7f / 13;
                rect(0xFF3C3B6E, 0, 0, cw, ch);
                for (int row = 0; row < 9; row++) {
                    int n = row % 2 == 0 ? 6 : 5;
                    for (int k = 0; k < n; k++) {
                        float x = row % 2 == 0 ? 0.063f + k * 0.126f : 0.126f + k * 0.126f;
                        star(Color.WHITE, x, 0.054f + row * 0.054f, 0.0308f, 0);
                    }
                }
                break;
            }
            case JP:
                rect(Color.WHITE, 0, 0, a, 1);
                circle(0xFFBC002D, a / 2, 0.5f, 0.3f);
                break;
            case KR: korea(c, a); break;
            case UK: union(c, 0, 0, a, 1); break;
            case FR: vbands(a, 0xFF0055A4, Color.WHITE, 0xFFEF4135); break;
            case DE: hbands(a, 0xFF000000, 0xFFDD0000, 0xFFFFCE00); break;
            case RU: hbands(a, Color.WHITE, 0xFF0039A6, 0xFFD52B1E); break;
            case IT: vbands(a, 0xFF009246, Color.WHITE, 0xFFCE2B37); break;
            case NL: hbands(a, 0xFFAE1C28, Color.WHITE, 0xFF21468B); break;
            case IE: vbands(a, 0xFF169B62, Color.WHITE, 0xFFFF883E); break;
            case PL: hbands(a, Color.WHITE, 0xFFDC143C); break;
            case TH:   // 红 白 蓝 白 红，高度比 1:1:2:1:1
                rect(0xFFA51931, 0, 0, a, 1);
                rect(Color.WHITE, 0, 1f / 6, a, 5f / 6);
                rect(0xFF2D2A4A, 0, 2f / 6, a, 4f / 6);
                break;
            case SE:
                rect(0xFF005293, 0, 0, a, 1);
                rect(0xFFFECB00, 0, 0.4f, a, 0.6f);
                rect(0xFFFECB00, 0.5f, 0, 0.7f, 1);
                break;
            case CH: {
                rect(0xFFFF0000, 0, 0, 1, 1);
                float u = 1 / 32f;
                poly(Color.WHITE, 13 * u, 6 * u, 19 * u, 6 * u, 19 * u, 13 * u, 26 * u, 13 * u, 26 * u, 19 * u, 19 * u, 19 * u,
                        19 * u, 26 * u, 13 * u, 26 * u, 13 * u, 19 * u, 6 * u, 19 * u, 6 * u, 13 * u, 13 * u, 13 * u);
                break;
            }
            case GR: {
                float u = 1 / 18f;
                rect(0xFF0D5EAF, 0, 0, a, 1);
                for (int i = 0; i < 4; i++) rect(Color.WHITE, 0, (2 + 4 * i) * u, a, (4 + 4 * i) * u);
                rect(0xFF0D5EAF, 0, 0, 10 * u, 10 * u);
                rect(Color.WHITE, 4 * u, 0, 6 * u, 10 * u);
                rect(Color.WHITE, 0, 4 * u, 10 * u, 6 * u);
                break;
            }
            case TR: {
                rect(0xFFE30A17, 0, 0, a, 1);
                circle(Color.WHITE, 0.5f, 0.5f, 0.25f);
                circle(0xFFE30A17, 0.5625f, 0.5f, 0.2f);
                star(Color.WHITE, 0.8208f, 0.5f, 0.125f, -90);
                break;
            }
            case VN:
                rect(0xFFDA251D, 0, 0, a, 1);
                star(0xFFFFFF00, 0.75f, 0.5f, 0.3f, 0);
                break;
            case NO: {
                float u = 1 / 16f;
                rect(0xFFBA0C2F, 0, 0, a, 1);
                rect(Color.WHITE, 0, 6 * u, a, 10 * u);
                rect(Color.WHITE, 6 * u, 0, 10 * u, 1);
                rect(0xFF00205B, 0, 7 * u, a, 9 * u);
                rect(0xFF00205B, 7 * u, 0, 9 * u, 1);
                break;
            }
            case FI: {
                float u = 1 / 11f;
                rect(Color.WHITE, 0, 0, a, 1);
                rect(0xFF002F6C, 0, 4 * u, a, 7 * u);
                rect(0xFF002F6C, 5 * u, 0, 8 * u, 1);
                break;
            }
            case CL: {
                rect(Color.WHITE, 0, 0, a, 1);
                rect(0xFFDA291C, 0, 0.5f, a, 1);
                rect(0xFF0032A0, 0, 0, 0.5f, 0.5f);
                star(Color.WHITE, 0.25f, 0.25f, 0.125f, 0);
                break;
            }
            case SG: singapore(a); break;
            case IN: india(a); break;
            case CA: {
                rect(0xFFFF0000, 0, 0, a, 1);
                rect(Color.WHITE, 0.5f, 0, 1.5f, 1);
                pa.reset();
                for (int i = 0; i < CA_LEAF.length; i += 2) { if (i == 0) pa.moveTo(CA_LEAF[0], CA_LEAF[1]); else pa.lineTo(CA_LEAF[i], CA_LEAF[i + 1]); }
                pa.close();
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFF0000);
                c.drawPath(pa, p);
                break;
            }
            case BR: brazil(c, a); break;
            case AU: {
                rect(0xFF00008B, 0, 0, a, 1);
                union(c, 0, 0, 1, 0.5f);
                int wh = Color.WHITE;
                star(wh, 0.5f, 0.75f, 0.15f, 0, 7, 0.4444f);
                star(wh, 1.5f, 0.8333f, 0.0714f, 0, 7, 0.4444f);
                star(wh, 1.25f, 0.4375f, 0.0714f, 0, 7, 0.4444f);
                star(wh, 1.5f, 0.1667f, 0.0714f, 0, 7, 0.4444f);
                star(wh, 1.7222f, 0.3708f, 0.0714f, 0, 7, 0.4444f);
                star(wh, 1.6f, 0.5417f, 0.0417f, 0, 5, 0.4444f);
                break;
            }
            case NZ: {
                rect(0xFF012169, 0, 0, a, 1);
                union(c, 0, 0, 1, 0.5f);
                for (int i = 0; i < 4; i++) {
                    star(Color.WHITE, NZ_X[i], NZ_Y[i], NZ_W[i], 0);
                    star(0xFFC8102E, NZ_X[i], NZ_Y[i], NZ_R[i], 0);
                }
                break;
            }
            default:
                rect(0xFFCCCCCC, 0, 0, a, 1);
        }
        c.restore();
    }

    /** 米字旗（英国）：画在 (x, y)-(x + w, y + h)，宽高比 2:1。澳大利亚、新西兰的左上角也用它。 */
    private void union(Canvas c, float x, float y, float w, float h) {
        c.save();
        c.translate(x, y);
        c.scale(w / 600f, h / 300f);
        rect(0xFF012169, 0, 0, 600, 300);
        c.save();
        c.clipRect(0, 0, 600, 300);
        line(Color.WHITE, 60, 0, 0, 600, 300);
        line(Color.WHITE, 60, 0, 300, 600, 0);
        c.save();   // 红色斜线：每个角上错开一点，只画在四个三角形里
        pa.reset();
        pa.moveTo(0, 0); pa.lineTo(300, 150); pa.lineTo(0, 150); pa.close();
        pa.moveTo(300, 0); pa.lineTo(600, 0); pa.lineTo(300, 150); pa.close();
        pa.moveTo(300, 150); pa.lineTo(600, 150); pa.lineTo(600, 300); pa.close();
        pa.moveTo(300, 150); pa.lineTo(300, 300); pa.lineTo(0, 300); pa.close();
        c.clipPath(pa);
        line(0xFFC8102E, 40, 0, 0, 600, 300);
        line(0xFFC8102E, 40, 0, 300, 600, 0);
        c.restore();
        rect(Color.WHITE, 250, 0, 350, 300);
        rect(Color.WHITE, 0, 100, 600, 200);
        rect(0xFFC8102E, 270, 0, 330, 300);
        rect(0xFFC8102E, 0, 120, 600, 180);
        c.restore();
        c.restore();
    }

    private void korea(Canvas c, float a) {
        c.save();
        c.translate(a / 2, 0.5f);
        c.scale(1 / 96f, 1 / 96f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE);
        c.drawRect(-72, -48, 72, 48, p);
        int bk = 0xFF000000;
        // 四卦：乾（左上，三条实线）、坤（右下，三条断线）；离（左下）、坎（右上）
        c.save();
        c.rotate(33.69f);
        for (int i = 0; i < 3; i++) line(bk, 4, -50 + 6 * i, -12, -50 + 6 * i, 12);
        for (int i = 0; i < 3; i++) { float x = 38 + 6 * i; line(bk, 4, x, -12, x, -1); line(bk, 4, x, 1, x, 12); }
        c.restore();
        c.save();
        c.rotate(-33.69f);
        line(bk, 4, -50, -12, -50, 12);
        line(bk, 4, -44, -12, -44, -1); line(bk, 4, -44, 1, -44, 12);
        line(bk, 4, -38, -12, -38, 12);
        line(bk, 4, 38, -12, 38, -1); line(bk, 4, 38, 1, 38, 12);
        line(bk, 4, 44, -12, 44, 12);
        line(bk, 4, 50, -12, 50, -1); line(bk, 4, 50, 1, 50, 12);
        c.restore();
        // 太极：上红下蓝，沿对角线方向倾斜
        c.rotate(33.69f);
        pa.reset();
        pa.moveTo(12, 0);
        r.set(-24, -18, 12, 18); pa.arcTo(r, 0, 180);
        r.set(-24, -24, 24, 24); pa.arcTo(r, 180, 180);
        pa.close();
        p.setColor(0xFFCD2E3A);
        c.drawPath(pa, p);
        pa.reset();
        pa.moveTo(-24, 0);
        r.set(-24, -24, 24, 24); pa.arcTo(r, 180, -180);
        r.set(0, -12, 24, 12); pa.arcTo(r, 0, -180);
        r.set(-24, -12, 0, 12); pa.arcTo(r, 0, 180);
        pa.close();
        p.setColor(0xFF0047A0);
        c.drawPath(pa, p);
        c.restore();
    }

    private void singapore(float a) {
        float u = 1 / 36f;
        rect(0xFFED2939, 0, 0, a, 0.5f);
        rect(Color.WHITE, 0, 0.5f, a, 1);
        circle(Color.WHITE, 11.405f * u, 9 * u, 6.625f * u);
        circle(0xFFED2939, 15.03f * u, 9 * u, 7.25f * u);
        for (int i = 0; i < 5; i++) {
            double ang = Math.toRadians(-90 + i * 72);
            float cx = 15.03f * u + (float) Math.cos(ang) * 3.8f * u, cy = 9 * u + (float) Math.sin(ang) * 3.8f * u;
            star(Color.WHITE, cx, cy, 1.725f * u, i * 72);
        }
    }

    private void india(float a) {
        float u = 1 / 60f;
        rect(0xFFFF6820, 0, 0, a, 1f / 3);
        rect(Color.WHITE, 0, 1f / 3, a, 2f / 3);
        rect(0xFF046A38, 0, 2f / 3, a, 1);
        int navy = 0xFF07038D;
        cv.save();
        cv.translate(a / 2, 0.5f);
        circle(navy, 0, 0, 9.25f * u);
        circle(Color.WHITE, 0, 0, 8 * u);
        for (int i = 0; i < 24; i++) {
            double ang = Math.toRadians(i * 15);
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            line(navy, 0.5f * u, cs * 1.6f * u, sn * 1.6f * u, cs * 7.8f * u, sn * 7.8f * u);
            double an2 = Math.toRadians(i * 15 + 7.5);
            circle(navy, (float) Math.cos(an2) * 7.5f * u, (float) Math.sin(an2) * 7.5f * u, 0.55f * u);
        }
        circle(navy, 0, 0, 1.6f * u);
        cv.restore();
    }

    private void brazil(Canvas c, float a) {
        c.save();
        c.translate(a / 2, 0.5f);
        c.scale(1 / 2940f, 1 / 2940f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF009440);
        c.drawRect(-2100, -1470, 2100, 1470, p);
        poly(0xFFFFCB00, -1743, 0, 0, 1113, 1743, 0, 0, -1113);
        circle(0xFF302681, 0, 0, 735);
        c.save();
        pa.reset();
        pa.addCircle(0, 0, 735, Path.Direction.CW);
        c.clipPath(pa);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(105);
        p.setColor(Color.WHITE);
        c.drawCircle(-420, 1470, 1732.5f, p);   // 白色缎带（字样省略）
        p.setStyle(Paint.Style.FILL);
        c.restore();
        for (int i = 0; i < BR_STARS.length; i += 3) star(Color.WHITE, BR_STARS[i], BR_STARS[i + 1], BR_STARS[i + 2], 0);
        c.restore();
    }
}
