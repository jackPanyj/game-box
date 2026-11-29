package com.jack.tvbilliards;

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
    static final int VIEW_AUTO = 0, VIEW_FRONT = 1, VIEW_SIDE = 2;
    static final int TAIL_NONE = 0, TAIL_CAT = 1, TAIL_BALL = 2, TAIL_DOG = 3, TAIL_FOX = 4;

    // ---- 外观 ----
    int body = 0xFFFFB74D, belly = 0xFFFFF3E0, inner = 0xFFFF9AA2, accent = 0xFFFFF3C4, eyeColor = 0xFF2B1D24;
    int shape = SHAPE_TWO, ears = EAR_CAT, tail = TAIL_CAT, legs = 2;
    boolean snout, whiskers, beak, wings;

    // ---- 状态 ----
    int pose = Toon.IDLE, mood = Toon.MOOD_AUTO;
    float face = 1, walkSpeed = 1, alpha = 1;
    boolean lookFront, shadow = true;
    /** 画法：VIEW_AUTO（走/跑/跳/落用侧面，其余用正面；lookFront=true 强制正面）/ VIEW_FRONT / VIEW_SIDE。 */
    int view = VIEW_AUTO;

    private float t, phase, faceShown = 1, frontShown, sq, sqV, blinkT = 2, blink = 1, flash;
    private float turn = 1, jumpAmt, fallAmt, runAmt;
    private boolean sideOn, viewInit;
    private float tilt, bob, head, droop, wag, walkAmt, earV, earA;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ol = new Paint(Paint.ANTI_ALIAS_FLAG),
            shade = new Paint(Paint.ANTI_ALIAS_FLAG), fp = new Paint(Paint.ANTI_ALIAS_FLAG),
            tailP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();
    private final Shader shBody, shHead, shBlob, shSBody, shSHead, shSBlob;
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
        shSBody = new LinearGradient(0, -95, 0, -29, g, gp, Shader.TileMode.CLAMP);
        shSHead = new LinearGradient(0, -36, 0, 36, g, gp, Shader.TileMode.CLAMP);
        shSBlob = new LinearGradient(0, -100, 0, -6, g, gp, Shader.TileMode.CLAMP);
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
        jumpAmt += ((pose == Toon.JUMP ? 1 : 0) - jumpAmt) * a;
        fallAmt += ((pose == Toon.FALL ? 1 : 0) - fallAmt) * a;
        runAmt += ((pose == Toon.RUN ? 1 : 0) - runAmt) * a;
        boolean ws = wantSide();
        if (!viewInit) { sideOn = ws; turn = 1; viewInit = true; }
        if (ws != sideOn) {
            turn -= dt / 0.075f;
            if (turn <= 0) { turn = 0; sideOn = ws; }
        } else if (turn < 1) turn = Math.min(1, turn + dt / 0.075f);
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
        if (!viewInit) { sideOn = wantSide(); turn = 1; viewInit = true; }
        float ease = turn * turn * (3 - 2 * turn), tw = Math.max(0.04f, ease);
        float k = size / 200f;
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        if (shadow) {
            float lift = Math.max(0, -bob - 2);
            float ss = 1 - Math.min(0.4f, lift / 60f);
            fill.setColor(Color.argb((int) (46 * alpha), 30, 20, 40));
            float sw0 = (sideOn ? 76 : 52) * ss * (0.45f + 0.55f * ease);
            rf.set(-sw0, -8 * ss, sw0, 8 * ss);
            c.drawOval(rf, fill);
        }
        int a255 = (int) (255 * alpha);
        if (a255 < 255) c.saveLayerAlpha(-180, -260, 180, 30, a255);
        c.translate(0, bob);
        float fs = Math.abs(faceShown) < 0.08f ? (faceShown < 0 ? -0.08f : 0.08f) : faceShown;
        c.scale(fs * tw, 1);
        c.scale(1 + sq * 0.4f, 1 - sq * 0.4f);
        float lookX = (1 - frontShown) * 6;
        if (sideOn) {
            c.rotate(tilt * 0.6f);
            drawSide(c);
        } else {
            c.rotate(tilt);
            if (shape == SHAPE_BLOB) drawBlob(c, lookX);
            else drawTwo(c, lookX);
        }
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

    // =====================================================================
    //  侧面画法（面朝右画，face = -1 时整体镜像）
    // =====================================================================

    private boolean wantSide() {
        if (view == VIEW_SIDE) return true;
        if (view == VIEW_FRONT || lookFront) return false;
        return pose == Toon.WALK || pose == Toon.RUN || pose == Toon.JUMP || pose == Toon.FALL;
    }

    private static float lerp(float a, float b, float k) { return a + (b - a) * k; }

    private void drawSide(Canvas c) {
        if (shape == SHAPE_BLOB) {
            if (ears == EAR_FROG) sideFrog(c);
            else if (beak) sideChick(c);
            else sideBlob(c);
        } else sideQuad(c);
    }

    // ---------- 四足动物 ----------
    private float legAngle(float off, boolean front, boolean far) {
        float air = Math.max(jumpAmt, fallAmt), jf = jumpAmt + fallAmt;
        float cyc = (24 + 10 * runAmt) * walkAmt * (float) Math.sin(phase + off);
        float tgt = jf > 0.001f ? (52 * jumpAmt + 16 * fallAmt) / jf : 0;
        tgt = front ? tgt : -tgt;
        tgt += (far ? (front ? -10 : 10) : 0) * air;
        return cyc * (1 - air) + tgt * air;
    }

    private float legLift(float off) {
        float air = Math.max(jumpAmt, fallAmt);
        return Math.max(0, (float) Math.cos(phase + off)) * (8 + 8 * runAmt) * walkAmt * (1 - air);
    }

    /** 一条腿：髋在 (hx, hy)，ang 度（正 = 脚往前），脚底踩在地上（lift 抬起的高度）。 */
    private void sideLeg(Canvas c, float hx, float ang, float lift, int color) {
        float hy = -38, w = 16, air = Math.max(jumpAmt, fallAmt);
        float a = (float) Math.toRadians(ang), ca = Math.max(0.5f, (float) Math.cos(a));
        float len = lerp((38 - lift) / ca, 38, air);
        float fx = hx + (float) Math.sin(a) * len, fy = hy + (float) Math.cos(a) * len;
        tailP.setStrokeWidth(w + Toon.OL * 2);
        tailP.setColor(Toon.OUTLINE);
        c.drawLine(hx, hy, fx, fy - 4, tailP);
        rf.set(fx - w / 2 - 3, fy - 11, fx + w / 2 + 11, fy + 1);
        c.drawOval(rf, ol);
        tailP.setStrokeWidth(w);
        tailP.setColor(color);
        c.drawLine(hx, hy, fx, fy - 4, tailP);
        fill.setColor(color);
        c.drawOval(rf, fill);
    }

    private void sideQuad(Canvas c) {
        float oNF = 0, oFF = lerp((float) Math.PI, 0.6f, runAmt), oNB = (float) Math.PI, oFB = lerp(0, (float) Math.PI + 0.6f, runAmt);
        // 尾巴
        sideTail(c);
        // 远侧两条腿（暗一点）
        sideLeg(c, -22, legAngle(oFB, false, true), legLift(oFB), bodyD);
        sideLeg(c, 16, legAngle(oFF, true, true), legLift(oFF), bodyD);
        // 身体
        oval(c, -58, -93, 38, -31, body, shSBody);
        fill.setColor(belly);
        rf.set(-52, -87, 32, -35);
        c.drawArc(rf, 28, 124, false, fill);
        // 近侧两条腿
        sideLeg(c, -34, legAngle(oNB, false, false), legLift(oNB), body);
        sideLeg(c, 26, legAngle(oNF, true, false), legLift(oNF), body);
        // 头：朝向那一侧、比背高一点
        sideHead(c, 40, -108 + (jumpAmt - fallAmt) * -2);
    }

    private void sideTail(Canvas c) {
        float w = (float) Math.sin(t * (4 + wag * 12)) * (6 + wag * 18);
        float rx = -52, ry = -62;
        float up = jumpAmt * -6 + runAmt * 8;      // 跑起来尾巴向后飘平
        switch (tail) {
            case TAIL_CAT: {
                boolean thin = ears == EAR_MOUSE;
                float tw = thin ? 6 : 12;
                path.reset();
                if (thin) {
                    path.moveTo(rx + 8, ry + 14);
                    path.cubicTo(rx - 22, ry + 26, rx - 34 + w * 0.3f, ry + 8 + up, rx - 40 + w * 0.5f, ry + 20 + up);
                    path.cubicTo(rx - 44, ry + 26, rx - 36, ry + 34, rx - 42 + w * 0.2f, ry + 34);
                } else {
                    path.moveTo(rx + 8, ry + 8);
                    path.cubicTo(rx - 26, ry + 8, rx - 44, ry - 6 + up, rx - 34 + w * 0.3f, ry - 34 + up * 1.5f);
                    path.cubicTo(rx - 30, ry - 46 + up * 1.5f, rx - 18 + w, ry - 54 + up * 1.5f, rx - 16 + w, ry - 62 + up * 1.5f);
                }
                tailP.setColor(Toon.OUTLINE);
                tailP.setStrokeWidth(tw + Toon.OL * 2);
                c.drawPath(path, tailP);
                tailP.setColor(body);
                tailP.setStrokeWidth(tw);
                c.drawPath(path, tailP);
                break;
            }
            case TAIL_BALL:
                c.drawCircle(rx - 4, ry + 10, 13, ol);
                fill.setColor(belly);
                c.drawCircle(rx - 4, ry + 10, 13, fill);
                break;
            case TAIL_DOG:
                c.save();
                c.translate(rx + 4, ry + 4);
                c.rotate(-58 + w * 1.6f + runAmt * 14);
                oval(c, -8, -38, 8, 4, body, null);
                c.restore();
                break;
            case TAIL_FOX:
                c.save();
                c.translate(rx + 6, ry + 6);
                c.rotate(-72 + w * 0.8f + runAmt * 20);
                path.reset();
                path.moveTo(-6, 4);
                path.cubicTo(-30, -12, -24, -56, 0, -76);
                path.cubicTo(24, -56, 30, -12, 6, 4);
                path.close();
                c.drawPath(path, ol);
                fill.setColor(body);
                c.drawPath(path, fill);
                path.reset();
                path.moveTo(-17, -50);
                path.cubicTo(-14, -62, -8, -70, 0, -76);
                path.cubicTo(8, -70, 14, -62, 17, -50);
                path.cubicTo(8, -56, -8, -56, -17, -50);
                path.close();
                fill.setColor(Color.WHITE);
                c.drawPath(path, fill);
                c.restore();
                break;
            default:
        }
    }

    private void sideHead(Canvas c, float hx, float hy) {
        c.save();
        c.translate(hx, hy);
        c.rotate(head * 0.8f, -16, 22);
        sideEars(c, true, 1f);
        boolean fox = ears == EAR_FOX && snout, mouse = ears == EAR_MOUSE && !snout, pointed = fox || mouse;
        if (pointed) {
            path.reset();
            if (fox) { path.moveTo(14, -12); path.quadTo(44, -12, 63, 8); path.quadTo(46, 25, 14, 27); }
            else { path.moveTo(18, -14); path.quadTo(40, -12, 57, 7); path.quadTo(40, 22, 18, 24); }
            path.close();
            c.drawPath(path, ol);
        }
        rf.set(-36, -33, 38, 33);
        c.drawOval(rf, ol);
        if (pointed) { fill.setColor(body); c.drawPath(path, fill); }
        fill.setColor(body);
        c.drawOval(rf, fill);
        shade.setShader(shSHead);
        c.drawOval(rf, shade);
        // 嘴巴位置（给下面的表情用）
        float mx = 36, my = 16;
        if (pointed) {
            if (fox) {
                path.reset();
                path.moveTo(16, 12); path.quadTo(40, 10, 61, 11); path.quadTo(46, 25, 16, 27); path.close();
                fill.setColor(belly);
                c.drawPath(path, fill);
                fill.setColor(0xFF4E342E);
                c.drawCircle(60, 7, 5.5f, fill);
                mx = 48; my = 19;
            } else {
                fill.setColor(inner);
                c.drawCircle(56, 7, 5, fill);
                mx = 42; my = 16;
            }
        } else if (snout) {
            float l = 20, r = 45, t = -2, b = 21;
            if (ears == EAR_DOG) { l = 16; r = 55; t = -4; b = 25; }
            else if (ears == EAR_CAT) { r = 43; b = 20; }
            rf.set(l, t, r, b);
            c.drawOval(rf, ol);
            fill.setColor(belly);
            c.drawOval(rf, fill);
            fill.setColor(0xFF4E342E);
            rf.set(r - 13, t + 0.5f, r + 1, t + (ears == EAR_DOG ? 11 : 8.5f));
            c.drawOval(rf, fill);
            mx = r - 10; my = b - 7;
        } else {
            // 没有嘴套：小圆鼻子 + 圆鼓鼓的脸颊（兔子）
            if (ears == EAR_BUNNY) {
                fill.setColor(belly);
                rf.set(12, 4, 34, 26);
                c.drawOval(rf, fill);
            }
            fill.setColor(ears == EAR_BUNNY || ears == EAR_MOUSE ? inner : 0xFF4E342E);
            rf.set(33, -1, 43, 7);
            c.drawOval(rf, ol);
            c.drawOval(rf, fill);
            mx = 32; my = 14;
        }
        sideEars(c, false, 1f);
        // 脸颊红晕
        fill.setColor(Color.argb(115, 255, 120, 130));
        rf.set(-4, 9, 12, 19);
        c.drawOval(rf, fill);
        sideEye(c, 15, -8, 1f);
        sideMouth(c, mx, my);
        if (whiskers) {
            fp.setShader(null);
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeWidth(2.4f);
            fp.setColor(Toon.OUTLINE);
            float wx = pointed ? 38 : 35;
            c.drawLine(wx, 10, wx + 24, 3, fp);
            c.drawLine(wx, 14, wx + 25, 14, fp);
            c.drawLine(wx, 18, wx + 22, 25, fp);
            fp.setStyle(Paint.Style.FILL);
        }
        c.restore();
    }

    private void sideEye(Canvas c, float x, float y, float s) {
        int m = currentMood();
        fp.setShader(null);
        fp.setColor(eyeColor);
        fp.setStrokeCap(Paint.Cap.ROUND);
        fp.setStrokeJoin(Paint.Join.ROUND);
        if (m == Toon.JOY || m == Toon.DOZE) {
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeWidth(4 * s);
            if (m == Toon.JOY) { rf.set(x - 8 * s, y - 4 * s, x + 8 * s, y + 10 * s); c.drawArc(rf, 200, 140, false, fp); }
            else { rf.set(x - 8 * s, y - 8 * s, x + 8 * s, y + 6 * s); c.drawArc(rf, 20, 140, false, fp); }
            fp.setStyle(Paint.Style.FILL);
            return;
        }
        if (m == Toon.OUCH) {
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeWidth(4 * s);
            c.drawLine(x - 7 * s, y - 7 * s, x + 7 * s, y + 7 * s, fp);
            c.drawLine(x + 7 * s, y - 7 * s, x - 7 * s, y + 7 * s, fp);
            fp.setStyle(Paint.Style.FILL);
            return;
        }
        float h = (m == Toon.WOW ? 16 : 14) * s, w = (m == Toon.WOW ? 11 : 9) * s;
        float b = m == Toon.WOW ? 1 : blink;
        if (b < 0.3f) {
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeWidth(4 * s);
            c.drawLine(x - 7 * s, y, x + 7 * s, y, fp);
            fp.setStyle(Paint.Style.FILL);
        } else {
            fp.setStyle(Paint.Style.FILL);
            rf.set(x - w, y - h * b, x + w, y + h * b);
            c.drawOval(rf, fp);
            fp.setColor(Color.WHITE);
            c.drawCircle(x + w * 0.28f, y - h * b * 0.38f, w * 0.42f, fp);
            c.drawCircle(x - w * 0.3f, y + h * b * 0.36f, w * 0.2f, fp);
        }
        fp.setColor(eyeColor);
        fp.setStyle(Paint.Style.STROKE);
        fp.setStrokeWidth(3.4f * s);
        float by = y - h - 5 * s;
        if (m == Toon.GLUM) c.drawLine(x - 8 * s, by + 2 * s, x + 7 * s, by - 3 * s, fp);
        else if (m == Toon.BRAVE) c.drawLine(x - 8 * s, by - 3 * s, x + 7 * s, by + 2 * s, fp);
        else if (m == Toon.HMM) c.drawLine(x - 7 * s, by - 3 * s, x + 8 * s, by - 6 * s, fp);
        fp.setStyle(Paint.Style.FILL);
    }

    private void sideMouth(Canvas c, float mx, float my) {
        int m = currentMood();
        fp.setShader(null);
        switch (m) {
            case Toon.JOY:
            case Toon.EXCITED:
                fp.setStyle(Paint.Style.FILL);
                fp.setColor(0xFF8E3B46);
                rf.set(mx - 8, my - 5, mx + 8, my + 9);
                c.drawArc(rf, 0, 180, true, fp);
                fp.setColor(0xFFFF8A9A);
                rf.set(mx - 4, my + 2, mx + 4, my + 8);
                c.drawOval(rf, fp);
                fp.setStyle(Paint.Style.STROKE);
                fp.setStrokeWidth(3);
                fp.setColor(eyeColor);
                rf.set(mx - 8, my - 5, mx + 8, my + 9);
                c.drawArc(rf, 0, 180, true, fp);
                break;
            case Toon.WOW:
            case Toon.OUCH:
                fp.setStyle(Paint.Style.FILL);
                fp.setColor(0xFF8E3B46);
                rf.set(mx - 4, my - 2, mx + 4, my + 8);
                c.drawOval(rf, fp);
                break;
            case Toon.GLUM:
                fp.setStyle(Paint.Style.STROKE);
                fp.setStrokeWidth(3.4f);
                fp.setColor(eyeColor);
                rf.set(mx - 7, my + 1, mx + 7, my + 11);
                c.drawArc(rf, 200, 140, false, fp);
                break;
            default:
                fp.setStyle(Paint.Style.STROKE);
                fp.setStrokeWidth(3.4f);
                fp.setColor(eyeColor);
                rf.set(mx - 7, my - 6, mx + 7, my + 4);
                c.drawArc(rf, 30, 120, false, fp);
        }
        fp.setStyle(Paint.Style.FILL);
    }

    /** 侧面耳朵：坐标在头的本地系（头中心为原点，头顶约 -33），u 是缩放。behind=true 画在头后面。 */
    private void sideEars(Canvas c, boolean behind, float u) {
        float wob = earA * 2;
        switch (ears) {
            case EAR_CAT:
            case EAR_FOX: {
                if (!behind) return;
                boolean fox = ears == EAR_FOX;
                float hgt = (fox ? 48 : 36) * u, half = (fox ? 14 : 16) * u;
                for (int s = 0; s < 2; s++) {      // 0 = 远侧耳朵（先画，偏前一点，暗一点），1 = 近侧
                    c.save();
                    c.translate((s == 0 ? 6 : -16) * u, -26 * u);
                    c.rotate(-8 + droop * 40 - (jumpAmt + runAmt) * 12 + wob);
                    path.reset();
                    path.moveTo(-half - 3 * u, 8 * u); path.lineTo(-3 * u, -hgt); path.lineTo(half + 3 * u, 8 * u); path.close();
                    c.drawPath(path, ol);
                    fill.setColor(s == 0 ? bodyD : body);
                    c.drawPath(path, fill);
                    if (s == 1) {
                        path.reset();
                        path.moveTo(-half * 0.45f - 2 * u, 3 * u); path.lineTo(-3 * u, -hgt * 0.62f); path.lineTo(half * 0.45f + 2 * u, 3 * u); path.close();
                        fill.setColor(fox ? Color.WHITE : inner);
                        c.drawPath(path, fill);
                    }
                    c.restore();
                }
                break;
            }
            case EAR_BEAR:
            case EAR_MOUSE: {
                if (!behind) return;
                boolean mouse = ears == EAR_MOUSE;
                float er = (mouse ? 21 : 14) * u;
                for (int s = 0; s < 2; s++) {
                    float ex = (s == 0 ? 10 : -12) * u, ey = (mouse ? -27 : -30) * u + droop * 6;
                    c.drawCircle(ex, ey, er, ol);
                    fill.setColor(s == 0 ? bodyD : body);
                    c.drawCircle(ex, ey, er, fill);
                    if (s == 1) {
                        fill.setColor(inner);
                        c.drawCircle(ex + 2 * u, ey + 2 * u, er * 0.55f, fill);
                    }
                }
                break;
            }
            case EAR_BUNNY: {
                if (!behind) return;
                for (int s = 0; s < 2; s++) {
                    float ang = -12 - (droop > 0 ? 70 * droop : -35 * droop) - runAmt * 22 + wob * (s == 0 ? 1 : 1.4f);
                    if (s == 0) ang += 10;
                    c.save();
                    c.translate((s == 0 ? 4 : -14) * u, -26 * u);
                    c.rotate(ang);
                    rf.set(-10 * u, -58 * u, 10 * u, 6 * u);
                    c.drawRoundRect(rf, 10 * u, 10 * u, ol);
                    fill.setColor(s == 0 ? bodyD : body);
                    c.drawRoundRect(rf, 10 * u, 10 * u, fill);
                    if (s == 1) {
                        fill.setColor(inner);
                        rf.set(-4.5f * u, -50 * u, 4.5f * u, -2 * u);
                        c.drawRoundRect(rf, 5 * u, 5 * u, fill);
                    }
                    c.restore();
                }
                break;
            }
            case EAR_DOG: {
                if (behind) {
                    c.save();
                    c.translate(12 * u, -28 * u);
                    c.rotate(-14 - runAmt * 10 + wob);
                    rf.set(-9 * u, -10 * u, 9 * u, 30 * u);
                    c.drawRoundRect(rf, 9 * u, 9 * u, ol);
                    fill.setColor(Toon.dark(inner, 0.85f));
                    c.drawRoundRect(rf, 9 * u, 9 * u, fill);
                    c.restore();
                } else {
                    c.save();
                    c.translate(-14 * u, -24 * u);
                    c.rotate(8 - droop * -10 + runAmt * 30 + jumpAmt * 25 + fallAmt * 18 + wob * 1.5f);
                    rf.set(-12 * u, -6 * u, 12 * u, 44 * u);
                    c.drawRoundRect(rf, 12 * u, 12 * u, ol);
                    fill.setColor(inner);
                    c.drawRoundRect(rf, 12 * u, 12 * u, fill);
                    c.restore();
                }
                break;
            }
            case EAR_HORNS: {
                if (!behind) return;
                for (int s = 0; s < 2; s++) {
                    c.save();
                    c.translate((s == 0 ? 14 : -12) * u, -30 * u);
                    c.rotate(-4 + (s == 0 ? 8 : 0));
                    path.reset();
                    path.moveTo(-9 * u, 8 * u); path.quadTo(-8 * u, -18 * u, 2 * u, -28 * u); path.quadTo(9 * u, -10 * u, 9 * u, 8 * u); path.close();
                    c.drawPath(path, ol);
                    fill.setColor(s == 0 ? Toon.dark(accent, 0.85f) : accent);
                    c.drawPath(path, fill);
                    c.restore();
                }
                break;
            }
            case EAR_ANTENNA: {
                if (!behind) return;
                c.save();
                c.translate(-4 * u, -32 * u);
                c.rotate(-10 + wob * 3 + (float) Math.sin(t * 2) * 4 - runAmt * 12);
                tailP.setColor(Toon.OUTLINE);
                tailP.setStrokeWidth(5 * u + Toon.OL * 2);
                c.drawLine(0, 0, 0, -32 * u, tailP);
                tailP.setColor(Toon.dark(body, 0.8f));
                tailP.setStrokeWidth(5 * u);
                c.drawLine(0, 0, 0, -32 * u, tailP);
                c.drawCircle(0, -36 * u, 9 * u, ol);
                fill.setColor(accent);
                c.drawCircle(0, -36 * u, 9 * u, fill);
                c.restore();
                break;
            }
            case EAR_TUFT: {
                if (!behind) return;
                c.save();
                c.translate(-4 * u, -32 * u);
                c.rotate(-14 + wob * 2 - runAmt * 10);
                for (int pass = 0; pass < 2; pass++)
                    for (int i = -1; i <= 1; i++) {
                        rf.set(i * 7 * u - 5 * u, -22 * u + Math.abs(i) * 6 * u, i * 7 * u + 5 * u, 4 * u);
                        if (pass == 0) c.drawOval(rf, ol);
                        else { fill.setColor(body); c.drawOval(rf, fill); }
                    }
                c.restore();
                break;
            }
            case EAR_FROG: {
                if (behind) return;
                c.drawCircle(8 * u, -28 * u, 15 * u, ol);
                fill.setColor(body);
                c.drawCircle(8 * u, -28 * u, 15 * u, fill);
                break;
            }
            default:
        }
    }

    // ---------- 团子（史莱姆 / 怪物）----------
    private void sideBlob(Canvas c) {
        float cx = 0, cy = -72;
        float sw = walkAmt * (float) Math.sin(phase * 2) * 0.06f;
        if (legs > 0) {
            sideFoot(c, -26, 0, bodyD);
            sideFoot(c, 6, 1, bodyD);
        }
        c.save();
        c.scale(1 + sw, 1 - sw, 0, 0);
        c.rotate(head * 0.4f);
        c.save();
        c.translate(8, cy - 18);
        sideEars(c, true, 1.3f);
        c.restore();
        oval(c, cx - 64, cy - 70, cx + 64, cy + 70, body, shBlob);
        fill.setColor(belly);
        rf.set(cx - 22, cy + 10, cx + 46, cy + 62);
        c.drawOval(rf, fill);
        Toon.Face.draw(c, fp, rf, cx + 38, cy - 14, 44, currentMood(), blink, 0, t, eyeColor, 1);
        c.restore();
        if (legs > 0) {
            sideFoot(c, -6, 1, body);
            sideFoot(c, 26, 0, body);
        }
    }

    private void sideFoot(Canvas c, float x, int i, int color) {
        float l = footLift(i);
        oval(c, x - 14, -16 - l, x + 18, 0 - l, color, null);
    }

    // ---------- 小鸡：圆圆的侧身 ----------
    private void sideChick(Canvas c) {
        float flap = pose == Toon.HAPPY || pose == Toon.JUMP || pose == Toon.FALL ? (float) Math.sin(t * 22) * 28 : (float) Math.sin(phase * 2) * 6 * walkAmt;
        float sw = walkAmt * (float) Math.sin(phase * 2) * 0.05f;
        float cx = 0, cy = -68;
        // 两条细腿（橙色），交替迈步
        for (int i = 0; i < 2; i++) {
            float off = i == 0 ? 0 : (float) Math.PI;
            float ang = Math.max(jumpAmt, fallAmt) > 0.01f ? (i == 0 ? 30 : -22) * jumpAmt + (i == 0 ? 10 : -10) * fallAmt
                    : 26 * walkAmt * (float) Math.sin(phase + off);
            float lift = legLift(off);
            float hx = i == 0 ? 10 : -12;
            float a = (float) Math.toRadians(ang), air = Math.max(jumpAmt, fallAmt);
            float L = 26;
            float len = lerp((L - lift) / Math.max(0.6f, (float) Math.cos(a)), L, air);
            float fx = hx + (float) Math.sin(a) * len, fy = -22 + (float) Math.cos(a) * len;
            tailP.setColor(Toon.OUTLINE);
            tailP.setStrokeWidth(8 + Toon.OL * 2);
            c.drawLine(hx, -22, fx, fy - 2, tailP);
            path.reset();
            path.moveTo(fx - 2, fy - 4); path.lineTo(fx + 16, fy); path.lineTo(fx - 2, fy + 1); path.close();
            c.drawPath(path, ol);
            tailP.setColor(i == 0 ? accent : Toon.dark(accent, 0.8f));
            tailP.setStrokeWidth(8);
            c.drawLine(hx, -22, fx, fy - 2, tailP);
            fill.setColor(i == 0 ? accent : Toon.dark(accent, 0.8f));
            c.drawPath(path, fill);
        }
        c.save();
        c.scale(1 + sw, 1 - sw, 0, 0);
        c.rotate(head * 0.4f, 0, -20);
        // 头顶小呆毛
        c.save();
        c.translate(24, cy - 11);
        sideEars(c, true, 1.1f);
        c.restore();
        // 尾羽
        c.save();
        c.translate(-52, cy - 6);
        c.rotate(-22 + (float) Math.sin(t * 6) * 4 * (1 + runAmt));
        path.reset();
        path.moveTo(8, 8); path.lineTo(-14, 0); path.lineTo(-2, -7); path.lineTo(-13, -16); path.lineTo(8, -12); path.close();
        c.drawPath(path, ol);
        fill.setColor(bodyD);
        c.drawPath(path, fill);
        c.restore();
        // 圆身子
        oval(c, cx - 56, cy - 54, cx + 56, cy + 52, body, shBlob);
        fill.setColor(belly);
        rf.set(cx - 2, cy + 6, cx + 46, cy + 48);
        c.drawOval(rf, fill);
        // 小翅膀
        if (wings) {
            c.save();
            c.translate(-14, cy + 2);
            c.rotate(-8 - flap);
            path.reset();
            path.moveTo(-4, -10); path.cubicTo(16, -14, 26, 4, 4, 20); path.cubicTo(-8, 22, -20, 10, -4, -10); path.close();
            c.drawPath(path, ol);
            fill.setColor(Toon.dark(body, 0.9f));
            c.drawPath(path, fill);
            c.restore();
        }
        // 尖嘴
        path.reset();
        float bx = cx + 54, by = cy - 12;
        path.moveTo(bx - 4, by - 9); path.lineTo(bx + 24, by + 2); path.lineTo(bx - 4, by + 12); path.close();
        c.drawPath(path, ol);
        fill.setColor(accent);
        c.drawPath(path, fill);
        // 脸蛋和眼睛
        fill.setColor(Color.argb(115, 255, 120, 130));
        rf.set(cx + 14, cy - 8, cx + 34, cy + 4);
        c.drawOval(rf, fill);
        sideEye(c, cx + 32, cy - 26, 1f);
        c.restore();
    }

    // ---------- 青蛙：蹲姿侧视 ----------
    private void sideFrog(Canvas c) {
        float ext = Math.min(1, walkAmt * 0.5f * (1 + (float) Math.sin(phase)) * (0.6f + 0.4f * runAmt) + jumpAmt + fallAmt * 0.35f);
        float hopSq = walkAmt * (1 - ext) * 0.05f;
        c.scale(1.12f, 1.12f);
        // 远侧后腿、前臂（暗一点）
        frogHind(c, ext, -6, bodyD);
        frogArm(c, ext, 10, bodyD);
        c.save();
        c.scale(1 + hopSq, 1 - hopSq, 0, 0);
        c.rotate(-ext * 6);
        // 身体 + 前面圆圆的头：先描边再填色，轮廓才连得上
        rf.set(-64, -92, 42, -10);
        c.drawOval(rf, ol);
        rf.set(6, -86, 68, -30);
        c.drawOval(rf, ol);
        fill.setColor(body);
        rf.set(-64, -92, 42, -10);
        c.drawOval(rf, fill);
        shade.setShader(shSBlob);
        c.drawOval(rf, shade);
        fill.setColor(body);
        rf.set(6, -86, 68, -30);
        c.drawOval(rf, fill);
        shade.setShader(shSBlob);
        c.drawOval(rf, shade);
        fill.setColor(belly);
        rf.set(-56, -84, 36, -14);
        c.drawArc(rf, 22, 136, false, fill);
        // 眼泡：远侧一颗在后面，近侧一颗在前
        c.drawCircle(2, -92, 15, ol);
        fill.setColor(bodyD);
        c.drawCircle(2, -92, 15, fill);
        c.drawCircle(30, -94, 19, ol);
        fill.setColor(body);
        c.drawCircle(30, -94, 19, fill);
        fill.setColor(Color.argb(115, 255, 120, 130));
        rf.set(28, -56, 46, -46);
        c.drawOval(rf, fill);
        sideEye(c, 32, -96, 1.0f);
        // 鼻孔 + 大嘴巴
        fill.setColor(Toon.OUTLINE);
        c.drawCircle(60, -69, 2.6f, fill);
        int m = currentMood();
        fp.setShader(null);
        fp.setStrokeCap(Paint.Cap.ROUND);
        if (m == Toon.EXCITED || m == Toon.JOY || m == Toon.WOW || m == Toon.OUCH) {
            fp.setStyle(Paint.Style.FILL);
            fp.setColor(0xFF8E3B46);
            path.reset();
            path.moveTo(66, -56); path.quadTo(46, -40, 24, -52); path.quadTo(46, -64, 66, -56); path.close();
            c.drawPath(path, fp);
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeWidth(3.6f);
            fp.setColor(eyeColor);
            c.drawPath(path, fp);
        } else {
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeWidth(3.8f);
            fp.setColor(eyeColor);
            path.reset();
            path.moveTo(66, -55); path.quadTo(46, -46, 22, -53);
            c.drawPath(path, fp);
        }
        fp.setStyle(Paint.Style.FILL);
        c.restore();
        // 近侧前臂、后腿
        frogArm(c, ext, 20, body);
        frogHind(c, ext, 0, body);
    }

    private void frogHind(Canvas c, float ext, float dx, int color) {
        // 髋 H，脚 F：蹲着时脚平放在身下，跳起来整条腿向后蹬直
        float hx = -28 + dx, hy = -36;
        float fx = lerp(12, -80, ext) + dx, fy = lerp(-6, -24, ext);
        float l1 = 34, l2 = 40;
        float dxx = fx - hx, dyy = fy - hy, d = (float) Math.sqrt(dxx * dxx + dyy * dyy);
        d = Math.min(d, l1 + l2 - 1);
        float a = (d * d + l1 * l1 - l2 * l2) / (2 * d);
        float h = (float) Math.sqrt(Math.max(0, l1 * l1 - a * a));
        float ux = dxx / Math.max(1, (float) Math.sqrt(dxx * dxx + dyy * dyy)), uy = dyy / Math.max(1, (float) Math.sqrt(dxx * dxx + dyy * dyy));
        float kx = hx + ux * a + uy * h, ky = hy + uy * a - ux * h;     // 膝盖朝上
        if (ky > hy + uy * a) { kx = hx + ux * a - uy * h; ky = hy + uy * a + ux * h; }
        // 大腿（鼓鼓的椭圆）+ 小腿（细）+ 脚（扁长）
        float ang = (float) Math.toDegrees(Math.atan2(ky - hy, kx - hx));
        float tl = (float) Math.sqrt((kx - hx) * (kx - hx) + (ky - hy) * (ky - hy));
        tailP.setColor(Toon.OUTLINE);
        tailP.setStrokeWidth(14 + Toon.OL * 2);
        c.drawLine(kx, ky, fx, fy - 6, tailP);
        rf.set(fx - 10, fy - 11, fx + 24, fy + 1);
        c.drawOval(rf, ol);
        tailP.setColor(color);
        tailP.setStrokeWidth(14);
        c.drawLine(kx, ky, fx, fy - 6, tailP);
        fill.setColor(color);
        c.drawOval(rf, fill);
        c.save();
        c.translate((hx + kx) / 2, (hy + ky) / 2);
        c.rotate(ang);
        oval(c, -tl / 2 - 14, -17, tl / 2 + 14, 17, color, null);
        c.restore();
    }

    private void frogArm(Canvas c, float ext, float dx, int color) {
        float hx = 36 + dx * 0.4f, hy = -36;
        float fx = lerp(46, 76, ext) + dx * 0.4f, fy = lerp(-4, -52, ext);
        tailP.setColor(Toon.OUTLINE);
        tailP.setStrokeWidth(13 + Toon.OL * 2);
        c.drawLine(hx, hy, fx, fy - 3, tailP);
        rf.set(fx - 7, fy - 8, fx + 13, fy + 1);
        c.drawOval(rf, ol);
        tailP.setColor(color);
        tailP.setStrokeWidth(13);
        c.drawLine(hx, hy, fx, fy - 3, tailP);
        fill.setColor(color);
        c.drawOval(rf, fill);
    }

    private void oval(Canvas c, float l, float tp, float r, float b, int color, Shader sh) {
        rf.set(l, tp, r, b);
        c.drawOval(rf, ol);
        fill.setColor(color);
        c.drawOval(rf, fill);
        if (sh != null) { shade.setShader(sh); c.drawOval(rf, shade); }
    }
}
