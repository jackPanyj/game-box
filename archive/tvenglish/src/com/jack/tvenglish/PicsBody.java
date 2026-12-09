package com.jack.tvenglish;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import static com.jack.tvenglish.Pics.*;

/**
 * 单词图（Unit 4）：五官和形容词。由 Pics.draw 分派，200×200 小图空间。只在 UI 线程用；每帧不 new 对象。
 *
 * 五官：同一个 Toon 风格的大头（短发、竖椭圆眼、腮红），要找的部位亮着（黄色光圈 + 箭头），其余压暗一点。
 *   face 是脸的一圈黄光（头发压暗），hair 是头发亮着（脸压暗）。
 * 形容词：一对对比图，答案那个套黄色高光框，另一个压暗一点。
 *   long / short 是同一对蛇（长度对比），big / small 是同一对熊（大小对比），tall 是两个小孩站在身高尺前（高矮对比）。
 */
final class PicsBody {
    private PicsBody() { }

    static final String[] KEYS = {"face", "hair", "eye", "ear", "nose", "mouth", "long", "short", "big", "small", "tall"};

    private static final int HAIR = 0xFF5D3A1A, SKIN_C = 0xFFF9D3B4, SKIN_S = 0xFFEDB892, EYE_C = 0xFF3A2420,
            GLOW = 0x66FFEB3B, GLOW2 = 0xFFFFC400, ARROW = 0xFFFF7043, DIM = 0x80FFFFFF, MOUTH_C = 0xFF7A2E3A;

    // 大头：头部坐标（中心 0,0），画的时候整体缩到 0.84
    private static final Path HAIR_P = new Path(), FACE_P = new Path(), SIL = new Path(), MOUTH_P = new Path(),
            TONGUE_P = new Path(), BROW_P = new Path(), EAR_IN = new Path();
    private static final RectF FACE_R = new RectF(-60, -42, 60, 62);
    private static final Paint GL = new Paint(Paint.ANTI_ALIAS_FLAG);

    static {
        HAIR_P.moveTo(-63, 4);
        HAIR_P.cubicTo(-76, -50, -42, -78, 0, -76);
        HAIR_P.cubicTo(42, -78, 76, -50, 63, 4);
        HAIR_P.quadTo(58, -16, 46, -20);
        HAIR_P.quadTo(32, -6, 16, -20);
        HAIR_P.quadTo(0, -6, -16, -20);
        HAIR_P.quadTo(-32, -6, -46, -20);
        HAIR_P.quadTo(-58, -16, -63, 4);
        HAIR_P.close();
        FACE_P.addOval(FACE_R, Path.Direction.CW);
        Path ears = new Path();
        ears.addOval(new RectF(-76, 0, -50, 36), Path.Direction.CW);
        ears.addOval(new RectF(50, 0, 76, 36), Path.Direction.CW);
        SIL.set(FACE_P);
        SIL.op(ears, Path.Op.UNION);
        SIL.op(HAIR_P, Path.Op.UNION);
        MOUTH_P.moveTo(-15, 40);
        MOUTH_P.quadTo(0, 64, 15, 40);
        MOUTH_P.close();
        TONGUE_P.moveTo(-7, 52);
        TONGUE_P.quadTo(0, 45, 7, 52);
        TONGUE_P.quadTo(0, 57, -7, 52);
        TONGUE_P.close();
        BROW_P.moveTo(-32, -6); BROW_P.quadTo(-24, -11, -16, -7);
        BROW_P.moveTo(16, -7); BROW_P.quadTo(24, -11, 32, -6);
        EAR_IN.moveTo(58, 10); EAR_IN.quadTo(70, 12, 66, 22); EAR_IN.quadTo(62, 28, 60, 24);
        GL.setStyle(Paint.Style.STROKE);
        GL.setStrokeCap(Paint.Cap.ROUND);
        GL.setStrokeJoin(Paint.Join.ROUND);
    }

    static boolean draw(Canvas c, String key) {
        switch (key) {
            case "face": head(c, 0); return true;
            case "hair": head(c, 1); return true;
            case "eye": head(c, 2); return true;
            case "ear": head(c, 3); return true;
            case "nose": head(c, 4); return true;
            case "mouth": head(c, 5); return true;
            case "long": snakes(c, true); return true;
            case "short": snakes(c, false); return true;
            case "big": bears(c, true); return true;
            case "small": bears(c, false); return true;
            case "tall": tall(c); return true;
            default: return false;
        }
    }

    // =====================================================================
    // 五官
    // =====================================================================
    private static void ear(Canvas c, float sx) {
        c.save();
        c.scale(sx, 1);
        oval(c, 50, 0, 76, 36, SKIN_C);
        F.setStyle(Paint.Style.STROKE); F.setStrokeWidth(3.2f); F.setColor(0xFFD9967A); c.drawPath(EAR_IN, F); F.setStyle(Paint.Style.FILL);
        c.restore();
    }

    private static void faceBase(Canvas c) {
        c.drawPath(FACE_P, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(SKIN_C);
        c.drawPath(FACE_P, F);
        SH.setColor(0x22140A1E);
        R.set(-58, -40, 58, 60);
        c.drawArc(R, 20, 140, false, SH);
        fo(c, -50, 26, -30, 38, 0x78FF7890);
        fo(c, 30, 26, 50, 38, 0x78FF7890);
    }

    private static void eyeOne(Canvas c, float x) {
        fo(c, x - 9, 0, x + 9, 24, EYE_C);
        fc(c, x - 3.4f, 7, 3.8f, WHITE);
        fc(c, x + 3.4f, 17, 1.8f, WHITE);
    }

    private static void brows(Canvas c) {
        F.setStyle(Paint.Style.STROKE); F.setStrokeWidth(3.2f); F.setColor(INK); c.drawPath(BROW_P, F); F.setStyle(Paint.Style.FILL);
    }

    private static void nose(Canvas c) {
        R.set(-9, 24, 9, 35);
        O.setStyle(Paint.Style.STROKE); O.setStrokeWidth(2.8f); c.drawOval(R, O);
        O.setStyle(Paint.Style.FILL_AND_STROKE); O.setStrokeWidth(OL);
        F.setColor(SKIN_S);
        c.drawOval(R, F);
        fc(c, -3.5f, 27.5f, 2.2f, 0xAAFFFFFF);
    }

    private static void mouth(Canvas c) {
        c.drawPath(MOUTH_P, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(MOUTH_C);
        c.drawPath(MOUTH_P, F);
        F.setColor(0xFFFF8FA3);
        c.drawPath(TONGUE_P, F);
    }

    private static void hair(Canvas c) {
        c.drawPath(HAIR_P, O);
        F.setStyle(Paint.Style.FILL);
        F.setColor(HAIR);
        c.drawPath(HAIR_P, F);
        arc(c, -50, -66, 10, -20, 200, 60, 4, Toon.light(HAIR, 0.32f));
    }

    private static void dim(Canvas c, Path p) {
        F.setStyle(Paint.Style.FILL);
        F.setColor(DIM);
        c.drawPath(p, F);
    }

    /** 柔和的黄色光圈（半透明底 + 亮黄圈），圆心 (x,y) 半径 rx×ry。 */
    private static void halo(Canvas c, float x, float y, float rx, float ry) {
        R.set(x - rx, y - ry, x + rx, y + ry);
        F.setStyle(Paint.Style.FILL);
        F.setColor(GLOW);
        c.drawOval(R, F);
    }

    private static void ring(Canvas c, float x, float y, float rx, float ry) {
        R.set(x - rx, y - ry, x + rx, y + ry);
        GL.setColor(0x88FFF59D);
        GL.setStrokeWidth(13);
        c.drawOval(R, GL);
        GL.setColor(GLOW2);
        GL.setStrokeWidth(5);
        c.drawOval(R, GL);
    }

    private static void glowPath(Canvas c, Path p) {
        GL.setColor(0x99FFF176);
        GL.setStrokeWidth(18);
        c.drawPath(p, GL);
        GL.setColor(GLOW2);
        GL.setStrokeWidth(6);
        c.drawPath(p, GL);
    }

    /** 粗箭头：尖在 (x,y)，从 deg 方向（0 = 从右边指过来）伸出来，长 len。 */
    private static void arrow(Canvas c, float x, float y, float deg, float len) {
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        P.reset();
        P.moveTo(0, 0);
        P.lineTo(20, -16);
        P.lineTo(20, -7);
        P.lineTo(len, -7);
        P.lineTo(len, 7);
        P.lineTo(20, 7);
        P.lineTo(20, 16);
        P.close();
        fillP(c, ARROW);
        thin(c, 24, -3, len - 4, -3, 2.5f, 0x88FFFFFF);
        c.restore();
    }

    private static void sparkle(Canvas c, float x, float y, float r) {
        P.reset();
        P.moveTo(x, y - r);
        P.quadTo(x, y, x + r, y);
        P.quadTo(x, y, x, y + r);
        P.quadTo(x, y, x - r, y);
        P.quadTo(x, y, x, y - r);
        P.close();
        F.setStyle(Paint.Style.FILL);
        F.setColor(0xFFFFD600);
        c.drawPath(P, F);
    }

    /** part：0 脸 1 头发 2 眼睛 3 耳朵 4 鼻子 5 嘴巴。 */
    private static void head(Canvas c, int part) {
        c.save();
        c.translate(0, 8);
        c.scale(0.84f, 0.84f);
        ear(c, -1);
        ear(c, 1);
        if (part == 0) glowPath(c, FACE_P);
        faceBase(c);
        if (part == 0) {
            GL.setColor(GLOW2);
            GL.setStrokeWidth(6);
            c.drawOval(FACE_R, GL);
        }
        eyeOne(c, -24);
        eyeOne(c, 24);
        brows(c);
        nose(c);
        mouth(c);
        if (part == 1) glowPath(c, HAIR_P);
        hair(c);
        switch (part) {
            case 0:
                dim(c, HAIR_P);
                sparkle(c, -84, 52, 12);
                sparkle(c, 84, 52, 12);
                sparkle(c, 0, 92, 10);
                break;
            case 1:
                dim(c, FACE_P);
                c.save(); c.scale(-1, 1); dim(c, EARS()); c.restore();
                dim(c, EARS());
                hair(c);
                GL.setColor(GLOW2);
                GL.setStrokeWidth(5);
                c.drawPath(HAIR_P, GL);
                sparkle(c, -78, -64, 13);
                sparkle(c, 80, -60, 11);
                sparkle(c, 0, -102, 10);
                break;
            case 2:
                dim(c, SIL);
                halo(c, 24, 12, 22, 22);
                eyeOne(c, 24);
                ring(c, 24, 12, 22, 22);
                arrow(c, 40, -6, -45, 72);
                break;
            case 3:
                dim(c, SIL);
                halo(c, 63, 18, 22, 26);
                ear(c, 1);
                ring(c, 63, 18, 22, 26);
                arrow(c, 82, 40, 45, 56);
                break;
            case 4:
                dim(c, SIL);
                halo(c, 0, 30, 19, 17);
                nose(c);
                ring(c, 0, 30, 19, 17);
                arrow(c, 20, 30, 0, 84);
                break;
            case 5:
                dim(c, SIL);
                halo(c, 0, 48, 25, 18);
                mouth(c);
                ring(c, 0, 48, 25, 18);
                arrow(c, 0, 67, 90, 50);
                break;
            default:
        }
        c.restore();
    }

    /** 右耳形状（左耳用镜像）。 */
    private static Path EARS() {
        P.reset();
        R.set(50, 0, 76, 36);
        P.addOval(R, Path.Direction.CW);
        return P;
    }

    // =====================================================================
    // 形容词：对比图 + 高光框
    // =====================================================================
    private static void frameGlow(Canvas c, float l, float t, float r, float b) {
        R.set(l, t, r, b);
        F.setStyle(Paint.Style.FILL);
        F.setColor(0x40FFEB3B);
        c.drawRoundRect(R, 16, 16, F);
    }

    private static void frameRing(Canvas c, float l, float t, float r, float b) {
        R.set(l, t, r, b);
        GL.setColor(0x88FFF59D);
        GL.setStrokeWidth(13);
        c.drawRoundRect(R, 16, 16, GL);
        GL.setColor(GLOW2);
        GL.setStrokeWidth(5.5f);
        c.drawRoundRect(R, 16, 16, GL);
    }

    private static void fade(Canvas c, float l, float t, float r, float b) {
        R.set(l, t, r, b);
        F.setStyle(Paint.Style.FILL);
        F.setColor(0x66FFFFFF);
        c.drawRoundRect(R, 16, 16, F);
    }

    /** 一条蛇：尾巴在 x0，头在 x1（朝右），身体在 y 上下摆动 amp。 */
    private static void snake(Canvas c, float x0, float x1, float y, float amp, int col) {
        int n = Math.max(2, Math.round((x1 - x0) / 34));
        float seg = (x1 - x0) / n;
        P.reset();
        P.moveTo(x0, y);
        for (int i = 0; i < n; i++) {
            float sx = x0 + seg * i;
            P.quadTo(sx + seg / 2, y + (i % 2 == 0 ? -amp : amp), sx + seg, y);
        }
        strokeP(c, 17, col);
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(4);
        F.setColor(Toon.light(col, 0.45f));
        c.drawPath(P, F);
        F.setStyle(Paint.Style.FILL);
        // 头
        oval(c, x1 - 8, y - 15, x1 + 22, y + 13, col);
        fc(c, x1 + 9, y - 5, 4.2f, WHITE);
        fc(c, x1 + 10, y - 5, 2.4f, INK);
        thin(c, x1 + 22, y + 3, x1 + 31, y + 3, 2.5f, 0xFFE53935);
        thin(c, x1 + 31, y + 3, x1 + 35, y, 2.2f, 0xFFE53935);
        thin(c, x1 + 31, y + 3, x1 + 35, y + 6, 2.2f, 0xFFE53935);
    }

    /** long / short：上面一条长蛇，下面一条短蛇；答案那条套框。 */
    private static void snakes(Canvas c, boolean longOne) {
        float lt = -86, lb = -14, sl = -44, st = 12, sr = 54, sb = 84;
        if (longOne) frameGlow(c, -96, lt, 96, lb); else frameGlow(c, sl, st, sr, sb);
        snake(c, -80, 50, -50, 12, 0xFF66BB6A);
        snake(c, -30, 10, 48, 7, 0xFFFFA726);
        if (longOne) {
            fade(c, sl, st, sr, sb);
            frameRing(c, -96, lt, 96, lb);
        } else {
            fade(c, -96, lt, 96, lb);
            frameRing(c, sl, st, sr, sb);
        }
    }

    private static Critter kBig, kSmall;
    private static Toon tTall, tShort;

    private static Critter settleK(Critter k) {
        k.rebuild();
        for (int i = 0; i < 20; i++) k.update(0.05f);
        return k;
    }

    private static Toon settleT(Toon t) {
        t.rebuild();
        t.snapFace();
        for (int i = 0; i < 20; i++) t.update(0.05f);
        return t;
    }

    /** big / small：一只大熊和一只小熊；答案那只套框。 */
    private static void bears(Canvas c, boolean bigOne) {
        if (kBig == null) {
            Critter b = Critter.bear(); b.pose = Toon.IDLE; b.face = 1; kBig = settleK(b);
            Critter s = Critter.bear(); s.pose = Toon.IDLE; s.face = -1; kSmall = settleK(s);
        }
        float bl = -96, bt = -90, br = 30, bb = 92, sl = 36, st = 14, sr = 96, sb = 92;
        if (bigOne) frameGlow(c, bl, bt, br, bb); else frameGlow(c, sl, st, sr, sb);
        kBig.draw(c, -33, 84, 168);
        kSmall.draw(c, 66, 84, 66);
        if (bigOne) {
            fade(c, sl, st, sr, sb);
            frameRing(c, bl, bt, br, bb);
        } else {
            fade(c, bl, bt, br, bb);
            frameRing(c, sl, st, sr, sb);
        }
    }

    /** tall：两个小孩站在身高尺前，高的那个套框。 */
    private static void tall(Canvas c) {
        if (tTall == null) {
            Toon a = new Toon();
            a.hairStyle = Toon.HAIR_SHORT; a.hair = 0xFF3E2723;
            a.shirt = 0xFF7E57C2; a.pants = 0xFF3F4F8F; a.shoes = 0xFFFF8A3D;
            a.pose = Toon.IDLE; a.mood = Toon.JOY; a.face = 1;
            tTall = settleT(a);
            Toon b = new Toon();
            b.hairStyle = Toon.HAIR_BUNS; b.hair = 0xFF8D5524; b.tieColor = 0xFF4FC3F7;
            b.shirt = 0xFFFFCA28; b.pants = 0xFFEF5350; b.skirt = true; b.shoes = 0xFFE53970;
            b.pose = Toon.IDLE; b.face = -1;
            tShort = settleT(b);
        }
        // 身高尺
        rr(c, -16, -92, 16, 88, 4, 0xFFFFF3E0);
        for (int i = 0; i < 9; i++) {
            float y = 80 - i * 20;
            thin(c, -16, y, i % 2 == 0 ? 6 : -4, y, 3, 0xFF8D6E63);
        }
        float l = -96, t = -96, r = -18, b = 94;
        frameGlow(c, l, t, r, b);
        tTall.draw(c, -56, 88, 176);
        tShort.draw(c, 56, 88, 104);
        fade(c, 18, -40, 96, 94);
        frameRing(c, l, t, r, b);
    }
}
