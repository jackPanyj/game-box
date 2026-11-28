package com.jack.tvsolitaire;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 共享角色库：小动物 / 小怪物（由 common/Critter.java.tmpl 生成，别手改）。
 * 和 Toon 用法一样：pose / face / update(dt) / draw(c, footX, footY, heightPx) / land / jump / hurt。
 * 动作用 Toon 的常量（IDLE WALK RUN JUMP FALL HAPPY SAD HURT SLEEP），表情也共用 Toon.Face。
 *
 * 预设：Critter.cat() bear() bunny() dog() fox() chick() mouse() frog() slime() monster()
 */
final class Critter {
    static final int SHAPE_TWO = 0, SHAPE_BLOB = 1;
    static final int EAR_NONE = 0, EAR_CAT = 1, EAR_BEAR = 2, EAR_BUNNY = 3, EAR_DOG = 4, EAR_FOX = 5,
            EAR_MOUSE = 6, EAR_HORNS = 7, EAR_ANTENNA = 8, EAR_TUFT = 9, EAR_FROG = 10;
    static final int TAIL_NONE = 0, TAIL_CAT = 1, TAIL_BALL = 2, TAIL_DOG = 3, TAIL_FOX = 4;

    // ---- 外观 ----
    int body = 0xFFFFB74D, belly = 0xFFFFF3E0, inner = 0xFFFF9AA2, accent = 0xFFFFF3C4, eyeColor = 0xFF2B1D24;
    int shape = SHAPE_TWO, ears = EAR_CAT, tail = TAIL_CAT, legs = 2;
    boolean snout, whiskers, beak, wings;

    // ---- 状态 ----
    int pose = Toon.IDLE, mood = Toon.MOOD_AUTO;
    float face = 1, walkSpeed = 1, alpha = 1;
    boolean lookFront, shadow = true;

    private float t, phase, faceShown = 1, frontShown, sq, sqV, blinkT = 2, blink = 1, flash;
    private float tilt, bob, head, droop, wag, walkAmt, earV, earA;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ol = new Paint(Paint.ANTI_ALIAS_FLAG),
            shade = new Paint(Paint.ANTI_ALIAS_FLAG), fp = new Paint(Paint.ANTI_ALIAS_FLAG),
            tailP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();
    private final Shader shBody, shHead, shBlob;
    private int bodyD;

    Critter() {
        ol.setColor(Toon.OUTLINE);
        ol.setStyle(Paint.Style.FILL_AND_STROKE);
        ol.setStrokeWidth(Toon.OL * 2);
        ol.setStrokeJoin(Paint.Join.ROUND);
        ol.setStrokeCap(Paint.Cap.ROUND);
        tailP.setStyle(Paint.Style.STROKE);
        tailP.setStrokeCap(Paint.Cap.ROUND);
        tailP.setStrokeJoin(Paint.Join.ROUND);
        int[] g = {Color.argb(80, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 40, 20, 40), Color.argb(60, 40, 20, 40)};
        float[] gp = {0, 0.38f, 0.62f, 1};
        shBody = new LinearGradient(0, -92, 0, -8, g, gp, Shader.TileMode.CLAMP);
        shHead = new LinearGradient(0, -156, 0, -64, g, gp, Shader.TileMode.CLAMP);
        shBlob = new LinearGradient(0, -142, 0, -2, g, gp, Shader.TileMode.CLAMP);
        rebuild();
        blinkT = 1 + (float) Math.random() * 3;
        t = (float) Math.random() * 10;
    }

    void rebuild() { bodyD = Toon.dark(body, 0.85f); }

    // ---- 预设 ----
    static Critter cat() { Critter k = new Critter(); k.body = 0xFFFFB74D; k.ears = EAR_CAT; k.tail = TAIL_CAT; k.snout = true; k.whiskers = true; k.rebuild(); return k; }
    static Critter bear() { Critter k = new Critter(); k.body = 0xFFA1887F; k.belly = 0xFFEFDCC8; k.inner = 0xFFEFDCC8; k.ears = EAR_BEAR; k.tail = TAIL_BALL; k.snout = true; k.rebuild(); return k; }
    static Critter bunny() { Critter k = new Critter(); k.body = 0xFFF5F5F5; k.belly = 0xFFFFFFFF; k.ears = EAR_BUNNY; k.tail = TAIL_BALL; k.rebuild(); return k; }
    static Critter dog() { Critter k = new Critter(); k.body = 0xFFE0B080; k.belly = 0xFFFFF3E0; k.inner = 0xFF8D6E63; k.ears = EAR_DOG; k.tail = TAIL_DOG; k.snout = true; k.rebuild(); return k; }
    static Critter fox() { Critter k = new Critter(); k.body = 0xFFFF8A3D; k.belly = 0xFFFFFFFF; k.inner = 0xFF5D4037; k.ears = EAR_FOX; k.tail = TAIL_FOX; k.snout = true; k.rebuild(); return k; }
    static Critter mouse() { Critter k = new Critter(); k.body = 0xFFB0BEC5; k.belly = 0xFFECEFF1; k.ears = EAR_MOUSE; k.tail = TAIL_CAT; k.whiskers = true; k.rebuild(); return k; }
    static Critter chick() { Critter k = new Critter(); k.body = 0xFFFFE082; k.belly = 0xFFFFF8E1; k.shape = SHAPE_BLOB; k.ears = EAR_TUFT; k.tail = TAIL_NONE; k.beak = true; k.wings = true; k.accent = 0xFFFF9800; k.rebuild(); return k; }
    static Critter frog() { Critter k = new Critter(); k.body = 0xFF81C784; k.belly = 0xFFE8F5E9; k.shape = SHAPE_BLOB; k.ears = EAR_FROG; k.tail = TAIL_NONE; k.rebuild(); return k; }
    static Critter slime() { Critter k = new Critter(); k.body = 0xFF4FC3F7; k.belly = 0xFFB3E5FC; k.shape = SHAPE_BLOB; k.ears = EAR_ANTENNA; k.tail = TAIL_NONE; k.legs = 0; k.accent = 0xFFFFEB3B; k.rebuild(); return k; }
    static Critter monster() { Critter k = new Critter(); k.body = 0xFFBA68C8; k.belly = 0xFFE1BEE7; k.shape = SHAPE_BLOB; k.ears = EAR_HORNS; k.tail = TAIL_NONE; k.rebuild(); return k; }

    void land(float k) { sqV += 9 * k; }
    void jump(float k) { sqV -= 7 * k; }
    void hurt() { flash = 1; sqV += 5; }
    void poke() { sqV += 4; earV += 6; }

    int currentMood() {
        if (mood != Toon.MOOD_AUTO) return mood;
        switch (pose) {
            case Toon.JUMP: return Toon.EXCITED;
            case Toon.FALL: return Toon.WOW;
            case Toon.HAPPY: return Toon.JOY;
            case Toon.SAD: return Toon.GLUM;
            case Toon.HURT: return Toon.OUCH;
            case Toon.SLEEP: return Toon.DOZE;
            case Toon.THINK: return Toon.HMM;
            default: return Toon.CALM;
        }
    }

    void update(float dt) {
        if (dt > 0.05f) dt = 0.05f;
        t += dt;
        boolean moving = pose == Toon.WALK || pose == Toon.RUN;
        phase += dt * (pose == Toon.RUN ? 16 : 10) * Math.max(0.3f, walkSpeed);
        float a = 1 - (float) Math.exp(-14 * dt);
        float tTilt = 0, tBob, tHead = 0, tDroop = 0, tWag = 0.25f;
        float br = (float) Math.sin(t * 2.6f);
        switch (pose) {
            case Toon.WALK: tTilt = (float) Math.sin(phase) * 5; tBob = -Math.abs((float) Math.cos(phase)) * 6; tWag = 0.5f; break;
            case Toon.RUN: tTilt = 8; tBob = -Math.abs((float) Math.cos(phase)) * 14; tWag = 0.7f; break;
            case Toon.JUMP: tTilt = -6; tBob = 0; tHead = -6; tDroop = -0.4f; tWag = 0.6f; break;
            case Toon.FALL: tTilt = 4; tBob = 0; tDroop = -0.6f; break;
            case Toon.HAPPY: tBob = -Math.abs((float) Math.sin(t * 7)) * 18; tHead = (float) Math.sin(t * 3.5f) * 6; tWag = 1; break;
            case Toon.SAD: tBob = 2; tHead = 10; tDroop = 1; tWag = 0; break;
            case Toon.HURT: tTilt = -14; tBob = 0; tHead = -8; tDroop = -0.5f; break;
            case Toon.SLEEP: tBob = 4 + (float) Math.sin(t * 1.2f) * 2; tHead = 12; tDroop = 0.8f; tWag = 0; break;
            default: tBob = br * 1.6f; tHead = (float) Math.sin(t * 0.9f) * 3;
        }
        tilt += (tTilt - tilt) * a;
        bob += (tBob - bob) * a;
        head += (tHead - head) * a;
        droop += (tDroop - droop) * a;
        wag += (tWag - wag) * a;
        walkAmt += ((moving ? 1 : 0) - walkAmt) * a;
        faceShown += (face - faceShown) * (1 - (float) Math.exp(-20 * dt));
        boolean front = lookFront || pose == Toon.HAPPY || pose == Toon.SAD || pose == Toon.SLEEP;
        frontShown += ((front ? 1 : 0) - frontShown) * (1 - (float) Math.exp(-10 * dt));
        float acc = -380 * sq - 15 * sqV;
        sqV += acc * dt;
        sq += sqV * dt;
        // 耳朵/触角跟着身体晃：小弹簧
        float eAcc = -160 * earA - 7 * earV + (moving ? (float) Math.cos(phase) * 30 * walkAmt : 0);
        earV += eAcc * dt;
        earA += earV * dt;
        blinkT -= dt;
        if (blinkT < 0) {
            float k = -blinkT / 0.16f;
            blink = k < 0.5f ? 1 - k * 2 : (k - 0.5f) * 2;
            if (k >= 1) { blink = 1; blinkT = 2 + (float) Math.random() * 3.5f; }
        }
        if (flash > 0) flash = Math.max(0, flash - dt * 2.5f);
    }

    void draw(Canvas c, float x, float y, float size) {
        float k = size / 200f;
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        if (shadow) {
            float lift = Math.max(0, -bob - 2);
            float ss = 1 - Math.min(0.4f, lift / 60f);
            fill.setColor(Color.argb((int) (46 * alpha), 30, 20, 40));
            rf.set(-52 * ss, -8 * ss, 52 * ss, 8 * ss);
            c.drawOval(rf, fill);
        }
        int a255 = (int) (255 * alpha);
        if (a255 < 255) c.saveLayerAlpha(-180, -260, 180, 30, a255);
        c.translate(0, bob);
        float fs = Math.abs(faceShown) < 0.08f ? (faceShown < 0 ? -0.08f : 0.08f) : faceShown;
        c.scale(fs, 1);
        c.scale(1 + sq * 0.4f, 1 - sq * 0.4f);
        c.rotate(tilt);
        float lookX = (1 - frontShown) * 6;
        if (shape == SHAPE_BLOB) drawBlob(c, lookX);
        else drawTwo(c, lookX);
        if (flash > 0) {
            fill.setColor(Color.argb((int) (150 * flash * (0.5f + 0.5f * (float) Math.sin(t * 40))), 255, 255, 255));
            rf.set(-80, -190, 80, 4);
            c.drawRoundRect(rf, 70, 70, fill);
        }
        if (a255 < 255) c.restore();
        c.restore();
    }

    private float footLift(int i) {
        if (walkAmt < 0.02f) return 0;
        float s = (float) Math.sin(phase + (i % 2 == 0 ? 0 : Math.PI));
        return Math.max(0, s) * (pose == Toon.RUN ? 16 : 10) * walkAmt;
    }

    private void drawTwo(Canvas c, float lookX) {
        // 尾巴（身体后面）
        drawTail(c, -48, -58);
        // 后脚
        if (legs >= 4) { foot(c, -32, footLift(1), bodyD); foot(c, 14, footLift(0), bodyD); }
        else foot(c, -14, footLift(1), bodyD);
        // 身体
        oval(c, -52, -92, 46, -8, body, shBody);
        fill.setColor(belly);
        rf.set(-18 + lookX, -76, 34 + lookX, -14);
        c.drawOval(rf, fill);
        // 前脚
        if (legs >= 4) { foot(c, -18, footLift(0), body); foot(c, 28, footLift(1), body); }
        else foot(c, 18, footLift(0), body);
        // 头
        float hx = 14, hy = -110;
        c.save();
        c.rotate(head, 4, -78);
        earsDraw(c, hx, hy, 46, lookX, true);
        oval(c, hx - 47, hy - 44, hx + 47, hy + 44, body, shHead);
        earsDraw(c, hx, hy, 46, lookX, false);
        faceDraw(c, hx + lookX, hy + 6, 46, lookX);
        c.restore();
    }

    private void drawBlob(Canvas c, float lookX) {
        if (legs > 0) { foot(c, -26, footLift(1), bodyD); }
        float cx = 0, cy = -72;
        c.save();
        c.rotate(head * 0.5f, 0, 0);
        earsDraw(c, cx, cy - 18, 60, lookX, true);
        if (wings) wing(c, -56 + lookX * 0.2f, -70, true);
        oval(c, cx - 64, cy - 70, cx + 64, cy + 70, body, shBlob);
        fill.setColor(belly);
        rf.set(cx - 34 + lookX, cy + 4, cx + 38 + lookX, cy + 62);
        c.drawOval(rf, fill);
        earsDraw(c, cx, cy - 18, 60, lookX, false);
        faceDraw(c, cx + lookX * 1.2f, cy - 20, 56, lookX);
        if (wings) wing(c, 50 + lookX * 0.4f, -66, false);
        c.restore();
        if (legs > 0) { foot(c, 26, footLift(0), body); }
    }

    private void wing(Canvas c, float x, float y, boolean back) {
        float flap = pose == Toon.HAPPY || pose == Toon.JUMP || pose == Toon.FALL ? (float) Math.sin(t * 22) * 30 : (float) Math.sin(t * 3) * 6;
        c.save();
        c.translate(x, y);
        c.rotate(back ? -20 - flap : 20 + flap);
        oval(c, -12, -6, 12, 34, back ? bodyD : Toon.light(body, 0.25f), null);
        c.restore();
    }

    private void foot(Canvas c, float x, float lift, int color) {
        oval(c, x - 14, -16 - lift, x + 16, 0 - lift, color, null);
    }

    private void faceDraw(Canvas c, float cx, float cy, float r, float lookX) {
        float u = r / 46f;
        if (snout) {
            fill.setColor(belly);
            rf.set(cx - 17 * u, cy + 4 * u, cx + 19 * u, cy + 28 * u);
            c.drawOval(rf, ol);
            c.drawOval(rf, fill);
            fill.setColor(0xFF4E342E);
            rf.set(cx - 5 * u, cy + 6 * u, cx + 7 * u, cy + 13 * u);
            c.drawOval(rf, fill);
        }
        Toon.Face.draw(c, fp, rf, cx, cy - (snout ? 2 * u : 0), r, currentMood(), blink, frontShown, t, eyeColor);
        if (beak) {
            path.reset();
            float bx = cx + 2 * u, by = cy + 12 * u;
            path.moveTo(bx - 10 * u, by - 2 * u); path.lineTo(bx + 10 * u, by - 2 * u); path.lineTo(bx, by + 10 * u); path.close();
            c.drawPath(path, ol);
            fill.setColor(accent);
            c.drawPath(path, fill);
        }
        if (whiskers) {
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeWidth(2.4f * u);
            fp.setColor(Toon.OUTLINE);
            for (int s = -1; s <= 1; s += 2) {
                float wx = cx + s * 24 * u;
                c.drawLine(wx, cy + 14 * u, wx + s * 20 * u, cy + 10 * u, fp);
                c.drawLine(wx, cy + 19 * u, wx + s * 20 * u, cy + 21 * u, fp);
            }
            fp.setStyle(Paint.Style.FILL);
        }
    }

    private void earsDraw(Canvas c, float cx, float cy, float r, float lookX, boolean behind) {
        float u = r / 46f, sh = -lookX * 0.3f;
        float wob = earA * 2;
        switch (ears) {
            case EAR_CAT:
            case EAR_FOX: {
                if (!behind) return;
                boolean fox = ears == EAR_FOX;
                float hgt = (fox ? 44 : 32) * u, half = (fox ? 18 : 15) * u;
                for (int s = -1; s <= 1; s += 2) {
                    c.save();
                    c.translate(cx + s * 26 * u + sh, cy - 32 * u);
                    c.rotate(s * (16 + droop * 30) + wob);
                    path.reset();
                    path.moveTo(-half, 6 * u); path.lineTo(0, -hgt); path.lineTo(half, 6 * u); path.close();
                    c.drawPath(path, ol);
                    fill.setColor(body);
                    c.drawPath(path, fill);
                    path.reset();
                    path.moveTo(-half * 0.5f, 2 * u); path.lineTo(0, -hgt * 0.62f); path.lineTo(half * 0.5f, 2 * u); path.close();
                    fill.setColor(fox ? Color.WHITE : inner);
                    c.drawPath(path, fill);
                    c.restore();
                }
                break;
            }
            case EAR_BEAR:
            case EAR_MOUSE: {
                if (!behind) return;
                float er = (ears == EAR_MOUSE ? 24 : 15) * u;
                for (int s = -1; s <= 1; s += 2) {
                    float ex = cx + s * (ears == EAR_MOUSE ? 34 : 32) * u + sh, ey = cy - (ears == EAR_MOUSE ? 32 : 34) * u + droop * 8;
                    c.drawCircle(ex, ey, er, ol);
                    fill.setColor(body);
                    c.drawCircle(ex, ey, er, fill);
                    fill.setColor(inner);
                    c.drawCircle(ex, ey + 2 * u, er * 0.55f, fill);
                }
                break;
            }
            case EAR_BUNNY: {
                if (!behind) return;
                for (int s = -1; s <= 1; s += 2) {
                    c.save();
                    c.translate(cx + s * 16 * u + sh, cy - 36 * u);
                    c.rotate(s * (8 + Math.max(0, droop) * 75 - Math.min(0, droop) * 10) + wob * (s < 0 ? 1 : 1.4f));
                    rf.set(-11 * u, -54 * u, 11 * u, 6 * u);
                    c.drawRoundRect(rf, 11 * u, 11 * u, ol);
                    fill.setColor(body);
                    c.drawRoundRect(rf, 11 * u, 11 * u, fill);
                    fill.setColor(inner);
                    rf.set(-5 * u, -46 * u, 5 * u, -4 * u);
                    c.drawRoundRect(rf, 5 * u, 5 * u, fill);
                    c.restore();
                }
                break;
            }
            case EAR_DOG: {
                if (behind) return;
                for (int s = -1; s <= 1; s += 2) {
                    c.save();
                    c.translate(cx + s * 38 * u + sh, cy - 26 * u);
                    c.rotate(s * (14 - droop * 10) + wob * 1.5f);
                    rf.set(-12 * u, -6 * u, 12 * u, 40 * u);
                    c.drawRoundRect(rf, 12 * u, 12 * u, ol);
                    fill.setColor(inner);
                    c.drawRoundRect(rf, 12 * u, 12 * u, fill);
                    c.restore();
                }
                break;
            }
            case EAR_HORNS: {
                if (!behind) return;
                for (int s = -1; s <= 1; s += 2) {
                    c.save();
                    c.translate(cx + s * 30 * u + sh, cy - 34 * u);
                    c.rotate(s * 18);
                    path.reset();
                    path.moveTo(-9 * u, 8 * u); path.quadTo(-6 * u, -18 * u, s * 4 * u, -26 * u); path.quadTo(8 * u, -10 * u, 9 * u, 8 * u); path.close();
                    c.drawPath(path, ol);
                    fill.setColor(accent);
                    c.drawPath(path, fill);
                    c.restore();
                }
                break;
            }
            case EAR_ANTENNA: {
                if (!behind) return;
                c.save();
                c.translate(cx + sh, cy - 46 * u);
                c.rotate(wob * 3 + (float) Math.sin(t * 2) * 4);
                tailP.setColor(Toon.OUTLINE);
                tailP.setStrokeWidth(5 * u + Toon.OL * 2);
                c.drawLine(0, 0, 0, -34 * u, tailP);
                tailP.setColor(Toon.dark(body, 0.8f));
                tailP.setStrokeWidth(5 * u);
                c.drawLine(0, 0, 0, -34 * u, tailP);
                c.drawCircle(0, -38 * u, 9 * u, ol);
                fill.setColor(accent);
                c.drawCircle(0, -38 * u, 9 * u, fill);
                c.restore();
                break;
            }
            case EAR_TUFT: {
                if (!behind) return;
                c.save();
                c.translate(cx + sh, cy - 44 * u);
                c.rotate(wob * 2);
                for (int i = -1; i <= 1; i++) {
                    rf.set(i * 7 * u - 5 * u, -22 * u + Math.abs(i) * 6 * u, i * 7 * u + 5 * u, 4 * u);
                    c.drawOval(rf, ol);
                }
                fill.setColor(body);
                for (int i = -1; i <= 1; i++) {
                    rf.set(i * 7 * u - 5 * u, -22 * u + Math.abs(i) * 6 * u, i * 7 * u + 5 * u, 4 * u);
                    c.drawOval(rf, fill);
                }
                c.restore();
                break;
            }
            case EAR_FROG: {
                if (behind) return;
                // 青蛙：头顶两个大眼泡（眼睛本身还是 Face 画）
                for (int s = -1; s <= 1; s += 2) {
                    float ex = cx + s * 22 * u + lookX, ey = cy - 30 * u;
                    c.drawCircle(ex, ey, 17 * u, ol);
                    fill.setColor(body);
                    c.drawCircle(ex, ey, 17 * u, fill);
                }
                break;
            }
            default:
        }
    }

    private void drawTail(Canvas c, float x, float y) {
        float w = (float) Math.sin(t * (4 + wag * 12)) * (6 + wag * 18);
        switch (tail) {
            case TAIL_CAT: {
                path.reset();
                path.moveTo(x + 6, y + 10);
                path.cubicTo(x - 24, y + 4, x - 30 + w * 0.3f, y - 30, x - 14 + w, y - 46);
                tailP.setColor(Toon.OUTLINE);
                tailP.setStrokeWidth(12 + Toon.OL * 2);
                c.drawPath(path, tailP);
                tailP.setColor(body);
                tailP.setStrokeWidth(12);
                c.drawPath(path, tailP);
                break;
            }
            case TAIL_BALL:
                c.drawCircle(x + 2, y + 18, 13, ol);
                fill.setColor(belly);
                c.drawCircle(x + 2, y + 18, 13, fill);
                break;
            case TAIL_DOG:
                c.save();
                c.translate(x + 4, y);
                c.rotate(-40 + w * 1.5f);
                oval(c, -8, -34, 8, 4, body, null);
                c.restore();
                break;
            case TAIL_FOX:
                c.save();
                c.translate(x + 6, y + 6);
                c.rotate(-50 + w);
                oval(c, -18, -56, 18, 6, body, null);
                fill.setColor(Color.WHITE);
                rf.set(-12, -56, 12, -34);
                c.drawOval(rf, fill);
                c.restore();
                break;
            default:
        }
    }

    private void oval(Canvas c, float l, float tp, float r, float b, int color, Shader sh) {
        rf.set(l, tp, r, b);
        c.drawOval(rf, ol);
        fill.setColor(color);
        c.drawOval(rf, fill);
        if (sh != null) { shade.setShader(sh); c.drawOval(rf, shade); }
    }
}
