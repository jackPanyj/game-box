package com.jack.tvaquarium;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 共享角色库：小动物 / 小怪物（由 common/Critter.java.tmpl 生成，别手改）。
 * 画风「软糖绘本」：暖棕粗描边 + 平涂 + 左上光的径向暗角，约 1.1 头身；侧面是绘本式四足侧视图。
 * 和 Toon 用法一样：pose / face / update(dt) / draw(c, footX, footY, heightPx) / land / jump / hurt。
 * 动作用 Toon 的常量（IDLE WALK RUN JUMP FALL HAPPY SAD HURT WAVE SIT THINK SLEEP），正脸表情用 Toon.Face。
 *
 * 预设：Critter.cat() bear() bunny() dog() fox() chick() mouse() frog() slime() monster()
 * 内部按设计稿的 200×250 格子画（正面脚底 y=195、中线 x=100；侧面脚底 y=195、中心 x≈112），
 * 所以 Path / Shader 都是常量，类加载时建一次，之后每帧不 new 东西。
 */
final class Critter {
    static final int SHAPE_TWO = 0, SHAPE_BLOB = 1;
    static final int EAR_NONE = 0, EAR_CAT = 1, EAR_BEAR = 2, EAR_BUNNY = 3, EAR_DOG = 4, EAR_FOX = 5,
            EAR_MOUSE = 6, EAR_HORNS = 7, EAR_ANTENNA = 8, EAR_TUFT = 9, EAR_FROG = 10;
    static final int VIEW_AUTO = 0, VIEW_FRONT = 1, VIEW_SIDE = 2;
    static final int TAIL_NONE = 0, TAIL_CAT = 1, TAIL_BALL = 2, TAIL_DOG = 3, TAIL_FOX = 4;

    // ---- 外观（改完颜色可以调 rebuild()，不调也会在下一帧自动生效）----
    /** body 主色；belly 肚皮/嘴套；inner 耳朵里 / 狗耳朵 / 狐狸耳尖和袜子；accent 喙、脚爪(鸟)、触角球、角。 */
    int body = 0xFFFFB347, belly = 0xFFFFF1D6, inner = 0xFFFF9FB0, accent = 0xFFFFD35A, eyeColor = 0xFF3A2420;
    int shape = SHAPE_TWO, ears = EAR_CAT, tail = TAIL_CAT, legs = 2;
    boolean snout, whiskers, beak, wings;
    /** 独眼（monster() 预设打开）：团子形状变成蛋形，正脸画一只大眼睛。 */
    boolean cyclops;

    // ---- 状态 ----
    int pose = Toon.IDLE, mood = Toon.MOOD_AUTO;
    float face = 1, walkSpeed = 1, alpha = 1;
    boolean lookFront, shadow = true;
    /** 画法：VIEW_AUTO（走/跑/跳/落用侧面，其余用正面；lookFront=true 强制正面）/ VIEW_FRONT / VIEW_SIDE。 */
    int view = VIEW_AUTO;

    private static final float SCALE = 1.15f;          // draw() 的 size 和以前的观感大小对齐
    private static final int OLC = 0xFF4A2F2B;          // 暖棕描边
    private static final float OW = 3.4f;               // 外轮廓线宽（设计单位）
    private static final int BLUSH = 0x80FF7F96, MOUTH = 0xFF7A2E3A, TONGUE = 0xFFFF8FA3, TEAR = 0xFF9ADCFF,
            TEAR_OL = 0xFF4FA8DC, SHADOW = 0x382C4A1E, DARK_NOSE = 0xFF3A2420;
    private static final float PI = (float) Math.PI;

    private float t, phase, faceShown = 1, sq, sqV, blinkT = 2, blink = 1, flash;
    private float turn = 1, jumpAmt, fallAmt, runAmt;
    private boolean sideOn, viewInit;
    private float tilt, bob, head, droop, wag, walkAmt, earV, earA;
    // 正面四肢：左手 {手x, 手y, 弯点x, 弯点y}，右手同；左脚 {x, 角度, 半径}，右脚镜像
    private final float[] arm = {60, 168, 58, 150, 140, 168, 142, 150};
    private final float[] armT = new float[8];
    private float footX = 84, footR, footRx = 13, drop, headDy, aL, aR;

    private final Paint pf = new Paint(Paint.ANTI_ALIAS_FLAG), po = new Paint(Paint.ANTI_ALIAS_FLAG),
            ps = new Paint(Paint.ANTI_ALIAS_FLAG), pl = new Paint(Paint.ANTI_ALIAS_FLAG), fp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();

    // 派生颜色（主色变了才重算）
    private int lastBody = 1, lastInner = 1, lastAccent = 1, lastBelly = 1;
    private int c2, bodyD, c2D, innerD, accentD, bellyD;
    private float flashK;

    Critter() {
        po.setStyle(Paint.Style.STROKE);
        po.setStrokeWidth(OW);
        po.setStrokeJoin(Paint.Join.ROUND);
        po.setStrokeCap(Paint.Cap.ROUND);
        po.setColor(OLC);
        pl.setStyle(Paint.Style.STROKE);
        pl.setStrokeJoin(Paint.Join.ROUND);
        pl.setStrokeCap(Paint.Cap.ROUND);
        pf.setStyle(Paint.Style.FILL);
        ps.setStyle(Paint.Style.FILL);
        rebuild();
        blinkT = 1 + (float) Math.random() * 3;
        t = (float) Math.random() * 10;
    }

    void rebuild() { lastBody = ~body; syncColors(); }

    // ---- 预设（配色取自设定集 .a-cat 等）----
    static Critter cat() { Critter k = new Critter(); k.body = 0xFFFFB347; k.belly = 0xFFFFF1D6; k.inner = 0xFFFF9FB0; k.ears = EAR_CAT; k.tail = TAIL_CAT; k.snout = true; k.whiskers = true; k.rebuild(); return k; }
    static Critter bear() { Critter k = new Critter(); k.body = 0xFFB98160; k.belly = 0xFFF3D9B1; k.inner = 0xFFF3D9B1; k.ears = EAR_BEAR; k.tail = TAIL_BALL; k.snout = true; k.rebuild(); return k; }
    static Critter bunny() { Critter k = new Critter(); k.body = 0xFFFFFFFF; k.belly = 0xFFF4F0FF; k.inner = 0xFFFFB6C8; k.ears = EAR_BUNNY; k.tail = TAIL_BALL; k.rebuild(); return k; }
    static Critter dog() { Critter k = new Critter(); k.body = 0xFFE3AE74; k.belly = 0xFFFFF1D6; k.inner = 0xFF9A6440; k.ears = EAR_DOG; k.tail = TAIL_DOG; k.snout = true; k.rebuild(); return k; }
    static Critter fox() { Critter k = new Critter(); k.body = 0xFFF77F2E; k.belly = 0xFFFFF4E6; k.inner = 0xFF5E3326; k.ears = EAR_FOX; k.tail = TAIL_FOX; k.snout = true; k.rebuild(); return k; }
    static Critter mouse() { Critter k = new Critter(); k.body = 0xFFB3BCCB; k.belly = 0xFFEEF1F6; k.inner = 0xFFFFB6C8; k.ears = EAR_MOUSE; k.tail = TAIL_CAT; k.snout = true; k.whiskers = true; k.rebuild(); return k; }
    static Critter chick() { Critter k = new Critter(); k.body = 0xFFFFD95A; k.belly = 0xFFFFF2B0; k.shape = SHAPE_BLOB; k.ears = EAR_TUFT; k.tail = TAIL_NONE; k.beak = true; k.wings = true; k.accent = 0xFFFF9A3D; k.rebuild(); return k; }
    static Critter frog() { Critter k = new Critter(); k.body = 0xFF7CCB6A; k.belly = 0xFFE8F8CC; k.shape = SHAPE_BLOB; k.ears = EAR_FROG; k.tail = TAIL_NONE; k.rebuild(); return k; }
    static Critter slime() { Critter k = new Critter(); k.body = 0xFF5BB8EA; k.belly = 0xFFBDE6FB; k.shape = SHAPE_BLOB; k.ears = EAR_ANTENNA; k.tail = TAIL_NONE; k.accent = 0xFFFFD35A; k.rebuild(); return k; }
    static Critter monster() { Critter k = new Critter(); k.body = 0xFFA07BD8; k.belly = 0xFFDACBF3; k.shape = SHAPE_BLOB; k.ears = EAR_HORNS; k.tail = TAIL_NONE; k.accent = 0xFFFFD35A; k.cyclops = true; k.rebuild(); return k; }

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

    // =====================================================================
    //  动画状态
    // =====================================================================

    void update(float dt) {
        if (dt > 0.05f) dt = 0.05f;
        t += dt;
        boolean moving = pose == Toon.WALK || pose == Toon.RUN;
        phase += dt * (pose == Toon.RUN ? 15 : 9.5f) * Math.max(0.3f, walkSpeed);
        if (phase > 2000 * PI) phase -= 2000 * PI;
        float a = 1 - (float) Math.exp(-14 * dt), af = 1 - (float) Math.exp(-22 * dt);
        float tTilt = 0, tBob, tHead = 0, tDroop = 0, tWag = 0.25f;
        float br = (float) Math.sin(t * 2.6f);
        // 正面四肢目标
        float hx = 60, hy = 168 + br * 0.8f, cx = 58, cy = 150;
        float rhx = 0, rhy = 0, rcx = 0, rcy = 0;
        boolean mirror = true;
        float tfx = 84, tfr = 0, tfrx = 13, tDrop = 0, tHeadDy = 0, taL = 0, taR = 0;
        switch (pose) {
            case Toon.WALK:
            case Toon.RUN: {
                float s = (float) Math.sin(phase), amp = pose == Toon.RUN ? 1.6f : 1;
                tTilt = s * (pose == Toon.RUN ? 3 : 4);
                tBob = -Math.abs((float) Math.cos(phase)) * (pose == Toon.RUN ? 9 : 4);
                tWag = pose == Toon.RUN ? 0.8f : 0.5f;
                hy = 166 - s * 4 * amp; hx = 60 - s * 2 * amp;
                rhx = 140 - s * 2 * amp; rhy = 166 + s * 4 * amp; rcx = 142; rcy = 150;
                mirror = false;
                taL = s * 0.25f * amp; taR = -s * 0.25f * amp;
                break;
            }
            case Toon.JUMP: tTilt = -4; tBob = 0; tHead = -4; tDroop = -0.4f; tWag = 0.6f;
                hx = 50; hy = 116; cx = 52; cy = 136; tfx = 90; tfr = 14; tfrx = 12; taL = taR = 0.75f; break;
            case Toon.FALL: tTilt = 3; tBob = 0; tDroop = -0.6f;
                hx = 40; hy = 122 + (float) Math.sin(t * 18) * 4; cx = 50; cy = 136; tfx = 78; tfr = -18; taL = taR = 0.9f; break;
            case Toon.HAPPY: tBob = -Math.abs((float) Math.sin(t * 7)) * 16; tHead = (float) Math.sin(t * 3.5f) * 5; tWag = 1; tDroop = -0.3f;
                hx = 52; hy = 106 + (float) Math.sin(t * 14) * 3; cx = 53; cy = 129; tfx = 80; tfr = -12; taL = taR = 1; break;
            case Toon.SAD: tBob = 0; tHead = -4; tDroop = 1; tWag = 0;
                hx = 88; hy = 168; cx = 66; cy = 160; tfx = 92; tfr = 8; tfrx = 12; tHeadDy = 4; taL = taR = -1; break;
            case Toon.HURT: tTilt = -12; tBob = 0; tHead = -8; tDroop = -0.5f;
                hx = 44; hy = 146; cx = 54; cy = 134; tfx = 82; tfr = -6; taL = taR = 0.5f; break;
            case Toon.WAVE: tBob = br * 1.2f; tHead = 5; tWag = 0.7f;
                rhx = 154 + (float) Math.sin(t * 9) * 9; rhy = 100; rcx = 150; rcy = 126; mirror = false;
                taR = 0.85f + (float) Math.sin(t * 9) * 0.25f; break;
            case Toon.SIT: tBob = br * 0.8f; tHead = (float) Math.sin(t * 0.9f) * 2;
                hx = 78; hy = 172; cx = 62; cy = 160; tfx = 79; tfr = -20; tfrx = 12; tDrop = 11; taL = taR = -0.3f; break;
            case Toon.THINK: tBob = br * 0.8f; tHead = 7;
                rhx = 116; rhy = 121; rcx = 142; rcy = 150; mirror = false; taR = 0.45f; tWag = 0.15f; break;
            case Toon.SLEEP: tBob = (float) Math.sin(t * 1.2f) * 1.2f; tHead = 8; tDroop = 0.8f; tWag = 0;
                hx = 86; hy = 171; cx = 66; cy = 162; tfx = 80; tfr = -18; tfrx = 12; tDrop = 12; tHeadDy = 3; taL = taR = -0.6f; break;
            default: tBob = br * 1.2f; tHead = (float) Math.sin(t * 0.9f) * 2.5f;
        }
        if (mirror) { rhx = 200 - hx; rhy = hy; rcx = 200 - cx; rcy = cy; }
        armT[0] = hx; armT[1] = hy; armT[2] = cx; armT[3] = cy;
        armT[4] = rhx; armT[5] = rhy; armT[6] = rcx; armT[7] = rcy;
        for (int i = 0; i < 8; i++) arm[i] += (armT[i] - arm[i]) * af;
        footX += (tfx - footX) * a; footR += (tfr - footR) * a; footRx += (tfrx - footRx) * a;
        drop += (tDrop - drop) * a; headDy += (tHeadDy - headDy) * a;
        aL += (taL - aL) * af; aR += (taR - aR) * af;
        tilt += (tTilt - tilt) * a;
        bob += (tBob - bob) * a;
        head += (tHead - head) * a;
        droop += (tDroop - droop) * a;
        wag += (tWag - wag) * a;
        walkAmt += ((moving ? 1 : 0) - walkAmt) * a;
        faceShown += (face - faceShown) * (1 - (float) Math.exp(-20 * dt));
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

    private boolean wantSide() {
        if (view == VIEW_SIDE) return true;
        if (view == VIEW_FRONT || lookFront) return false;
        return pose == Toon.WALK || pose == Toon.RUN || pose == Toon.JUMP || pose == Toon.FALL;
    }

    // =====================================================================
    //  画
    // =====================================================================

    void draw(Canvas c, float x, float y, float size) {
        if (!viewInit) { sideOn = wantSide(); turn = 1; viewInit = true; }
        if (ChrArt.dumping()) dumpArt();
        if (ChrArt.has(artKey()) && drawArt(c, x, y, size)) return;
        syncColors();
        flashK = flash > 0 ? flash * (0.55f + 0.45f * (float) Math.sin(t * 40)) * 0.8f : 0;
        float ease = turn * turn * (3 - 2 * turn), tw = Math.max(0.04f, ease);
        float k = size / 200f * SCALE;
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        float lift = Math.max(0, -bob - 2) + (sideOn ? sideLift() : 0);
        if (shadow) {
            float ss = 1 - Math.min(0.45f, lift / 70f);
            pf.setColor(Color.argb((int) (Color.alpha(SHADOW) * alpha * (0.6f + 0.4f * ss)), 0x2C, 0x4A, 0x1E));
            float sw0 = (sideOn ? 70 : 46) * ss * (0.5f + 0.5f * ease);
            float sx = sideOn ? 4 * faceShown : 0;
            rf.set(sx - sw0, -6.5f * ss, sx + sw0, 6.5f * ss);
            c.drawOval(rf, pf);
        }
        int a255 = (int) (255 * alpha);
        if (a255 < 255) c.saveLayerAlpha(-140, -230, 140, 20, a255);
        c.translate(0, bob);
        // 转身要有立体感：宽度最少只缩到 0.8；侧面左右换向时中间先转成正面；转的时候轻轻跳一下、歪一点
        float fa = Math.abs(faceShown);
        boolean flipping = fa < 0.98f;
        int fsg = faceShown >= 0 ? 1 : -1;
        float sxs = 0.8f + 0.2f * ease;
        boolean sideNow = sideOn;
        if (sideOn && flipping) {
            if (fa < 0.45f) sideNow = false;
            sxs *= 0.8f + 0.2f * (fa < 0.45f ? 1 - fa / 0.45f : (fa - 0.45f) / 0.55f);
        }
        float turnP = Math.max(1 - ease, flipping ? 1 - fa : 0);
        if (turnP > 0) {
            c.translate(0, -turnP * 9);
            c.rotate(fsg * 5 * turnP);
        }
        c.scale(fsg * sxs, 1);
        c.scale(1 + sq * 0.4f, 1 - sq * 0.4f);
        if (sideNow) {
            c.rotate(tilt * 0.5f);
            c.translate(-112, -195);
            drawSide(c);
        } else {
            c.rotate(tilt);
            c.translate(-100, -195);
            if (shape == SHAPE_BLOB) frontBlob(c);
            else frontTwo(c);
        }
        if (a255 < 255) c.restore();
        c.restore();
    }

    // ---- 手绘角色（ChrArt）----
    private int lookSig = 1;
    private String lookKey;

    /** 外观 key：颜色、身形、耳朵、尾巴……任何一项变了就是另一套手绘图。 */
    String artKey() {
        int h = body;
        h = h * 31 + belly; h = h * 31 + inner; h = h * 31 + accent; h = h * 31 + eyeColor;
        h = h * 31 + shape; h = h * 31 + ears; h = h * 31 + tail; h = h * 31 + legs;
        h = h * 31 + (snout ? 1 : 0) + (whiskers ? 2 : 0) + (beak ? 4 : 0) + (wings ? 8 : 0) + (cyclops ? 16 : 0);
        if (lookKey == null || h != lookSig) { lookSig = h; lookKey = "c" + String.format("%08x", h); }
        return lookKey;
    }

    /** 用手绘图画：动作只剩整体的弹跳、挤压、歪身子和转身，四肢不动。 */
    private boolean drawArt(Canvas c, float x, float y, float size) {
        syncColors();
        int m = currentMood(), g;
        if (sideOn) g = ChrArt.SIDE;
        else if (pose == Toon.SLEEP || m == Toon.DOZE) g = ChrArt.SLEEP;
        else if (m == Toon.JOY || m == Toon.EXCITED || m == Toon.WOW || m == Toon.BRAVE) g = ChrArt.JOY;
        else if (m == Toon.GLUM || m == Toon.OUCH) g = ChrArt.SAD;
        else g = ChrArt.CALM;
        float ease = turn * turn * (3 - 2 * turn);
        float k = size / 200f * SCALE;
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        float lift = Math.max(0, -bob - 2) + (sideOn ? sideLift() : 0);
        if (shadow) {
            float ss = 1 - Math.min(0.45f, lift / 70f);
            pf.setColor(Color.argb((int) (Color.alpha(SHADOW) * alpha * (0.6f + 0.4f * ss)), 0x2C, 0x4A, 0x1E));
            float sw0 = (sideOn ? 70 : 46) * ss * (0.5f + 0.5f * ease);
            rf.set(-sw0, -6.5f * ss, sw0, 6.5f * ss);
            c.drawOval(rf, pf);
        }
        int a255 = (int) (255 * alpha);
        boolean layer = flash > 0;
        if (layer) c.saveLayerAlpha(-170, -300, 170, 30, a255);
        c.translate(0, bob - (sideOn ? sideLift() : 0));
        float fa = Math.abs(faceShown);
        boolean flipping = fa < 0.98f;
        int fsg = faceShown >= 0 ? 1 : -1;
        float sxs = 0.8f + 0.2f * ease;
        if (sideOn && flipping) sxs *= 0.8f + 0.2f * (fa < 0.45f ? 1 - fa / 0.45f : (fa - 0.45f) / 0.55f);
        float turnP = Math.max(1 - ease, flipping ? 1 - fa : 0);
        if (turnP > 0) {
            c.translate(0, -turnP * 9);
            c.rotate(fsg * 5 * turnP);
        }
        c.scale(fsg * sxs, 1);
        c.scale(1 + sq * 0.4f, 1 - sq * 0.4f);
        if (walkAmt > 0.05f) c.rotate((runAmt > 0.5f ? 4 : 2.5f) * walkAmt * (float) Math.sin(phase));
        c.rotate(sideOn ? tilt * 0.5f : tilt);
        boolean ok = ChrArt.draw(c, artKey(), g, layer ? 255 : a255);
        if (layer) {
            fp.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP));
            fp.setColor(Color.argb((int) (255 * flashK), 255, 255, 255));
            c.drawRect(-170, -300, 170, 30, fp);
            fp.setXfermode(null);
            c.restore();
        }
        c.restore();
        return ok;
    }

    /** 导出模式：把这种外观的 5 个姿势用代码画法画成 PNG。 */
    private void dumpArt() {
        String key = artKey();
        if (!ChrArt.claim(key)) return;
        float sz = 330;
        for (int g = 0; g < ChrArt.GROUPS; g++) {
            Critter d = new Critter();
            d.body = body; d.belly = belly; d.inner = inner; d.accent = accent; d.eyeColor = eyeColor;
            d.shape = shape; d.ears = ears; d.tail = tail; d.legs = legs;
            d.snout = snout; d.whiskers = whiskers; d.beak = beak; d.wings = wings; d.cyclops = cyclops;
            d.rebuild();
            d.shadow = false;
            d.lookFront = g != ChrArt.SIDE;
            d.view = g == ChrArt.SIDE ? VIEW_SIDE : VIEW_FRONT;
            d.pose = g == ChrArt.JOY ? Toon.HAPPY : g == ChrArt.SAD ? Toon.SAD : g == ChrArt.SLEEP ? Toon.SLEEP : Toon.IDLE;
            d.mood = g == ChrArt.JOY ? Toon.JOY : g == ChrArt.SAD ? Toon.GLUM : g == ChrArt.SLEEP ? Toon.DOZE : Toon.CALM;
            for (int i = 0; i < 45; i++) { d.blinkT = 99; d.blink = 1; d.update(1 / 30f); }
            d.sq = 0; d.sqV = 0; d.bob = 0; d.tilt = 0; d.flash = 0;
            Bitmap b = Bitmap.createBitmap(ChrArt.DW, ChrArt.DH, Bitmap.Config.ARGB_8888);
            d.draw(new Canvas(b), ChrArt.DX, ChrArt.DY, sz);
            ChrArt.save(key + "_" + g, b, sz / 200f * SCALE);
            b.recycle();
        }
    }

    // ---------------------------------------------------------------------
    //  正面：两段式小动物（头 + 豆形身子 + 两只手 + 两只脚）
    // ---------------------------------------------------------------------

    private void frontTwo(Canvas c) {
        boolean feet = legs > 0, sitting = drop > 6;
        float lL = frontLift(0), lR = frontLift(1);
        float dy = drop + (feet ? 0 : 10);
        int paw = pawColor();
        c.save();
        c.translate(0, dy);
        frontTail(c, 0, 0);
        if (wings) { frontWing(c, 66, 128, 0.78f, aL, false); frontWing(c, 134, 128, 0.78f, aR, true); }
        c.restore();
        if (feet && !sitting) frontFeet(c, lL, lR, paw);
        c.save();
        c.translate(0, dy);
        // 身体
        shadeOval(c, 100, 150, 33, 36, body, SH_BODY);
        ovalF(c, 100, 158, 19, 23, belly);
        c.restore();
        if (feet && sitting) frontFeet(c, lL, lR, paw);
        c.save();
        c.translate(0, dy);
        // 头
        c.save();
        c.translate(0, headDy);
        c.rotate(head, 100, 124);
        frontHead(c);
        c.restore();
        // 手
        frontArm(c, 70, 137, arm[2], arm[3], arm[0], arm[1], paw);
        frontArm(c, 130, 137, arm[6], arm[7], arm[4], arm[5], paw);
        c.restore();
    }

    private int pawColor() { return ears == EAR_FOX ? inner : body; }

    private void frontFeet(Canvas c, float lL, float lR, int paw) {
        ovalO(c, footX, 187 - lL, footRx, 7.5f, footR, paw);
        ovalO(c, 200 - footX, 187 - lR, footRx, 7.5f, -footR, paw);
    }

    private float frontLift(int i) {
        if (walkAmt < 0.02f) return 0;
        float s = (float) Math.sin(phase + (i == 0 ? 0 : PI));
        return Math.max(0, s) * (pose == Toon.RUN ? 12 : 7) * walkAmt;
    }

    private void frontArm(Canvas c, float sx, float sy, float cx, float cy, float hx, float hy, int paw) {
        limb(c, sx, sy, cx, cy, hx, hy, 10, 17, body, OLC);
        float dx = hx - cx, dy = hy - cy, d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 0.01f) d = 1;
        circleO(c, hx + dx / d * 2.5f, hy + dy / d * 2.5f, 7, paw);
    }

    private void frontHead(Canvas c) {
        frontEars(c, 0, 0);
        shadeOval(c, 100, 92, 40, 33, body, SH_HEAD);
        if (ears == EAR_CAT && whiskers) {
            pl.setColor(tc(c2));
            pl.setStrokeWidth(3);
            c.drawLine(100, 62, 100, 72, pl);
            c.drawLine(90, 64, 92, 71, pl);
            c.drawLine(110, 64, 108, 71, pl);
        } else if (ears == EAR_DOG) {
            ovalF(c, 118, 89, 14, 13, inner);
            highlight(c, P_DOG_HI);
        }
        boolean nose = snout || isAnimalEar();
        float mw = 15, mh = 10, my = 104;
        if (snout) {
            if (ears == EAR_FOX) fillP(c, P_FOX_MASK, belly);
            else {
                if (ears == EAR_BEAR) { mw = 17; mh = 13; my = 103; }
                else if (ears == EAR_DOG) { mw = 18; mh = 13; }
                else if (ears == EAR_MOUSE) { mw = 12; mh = 8; }
                ovalF(c, 100, my, mw, mh, belly);
            }
        }
        if (ears == EAR_BUNNY && !snout && !beak) teeth(c, 95.6f, 106);
        if (cyclops) cyclopsFace(c, 100, -6, 0.82f);
        else Toon.Face.draw(c, fp, rf, 100, 94, 46, currentMood(), blink, 1, t, eyeColor, lookFront ? 0 : 0.4f);
        if (beak) frontBeak(c, 100, 98, 0.9f);
        else if (nose) {
            fillP(c, P_NOSE, noseColor());
            po.setStrokeWidth(1.4f);
            c.drawPath(P_NOSE, po);
            po.setStrokeWidth(OW);
        }
        if (whiskers) {
            fineLine(1.8f);
            float wl = ears == EAR_MOUSE ? 16 : 18;
            c.drawLine(66, 102, 66 - wl, 98, pl);
            c.drawLine(66, 107, 66 - wl, 109, pl);
            c.drawLine(134, 102, 134 + wl, 98, pl);
            c.drawLine(134, 107, 134 + wl, 109, pl);
        }
    }

    private boolean isAnimalEar() {
        return ears == EAR_CAT || ears == EAR_BEAR || ears == EAR_BUNNY || ears == EAR_DOG || ears == EAR_FOX || ears == EAR_MOUSE;
    }

    private int noseColor() {
        if (ears == EAR_CAT || ears == EAR_BUNNY || ears == EAR_MOUSE) {
            float l = lum(inner);
            if (l > 0.3f && l < 0.9f && sat(inner) > 0.2f) return inner;
            return 0xFFFF8FA3;
        }
        return DARK_NOSE;
    }

    private void teeth(Canvas c, float x, float y) {
        for (int i = 0; i < 2; i++) {
            rf.set(x + i * 4.6f, y, x + i * 4.6f + 4.2f, y + 7.5f);
            pf.setColor(tc(Color.WHITE));
            c.drawRoundRect(rf, 1.4f, 1.4f, pf);
            fineLine(1.6f);
            c.drawRoundRect(rf, 1.4f, 1.4f, pl);
        }
    }

    private void frontBeak(Canvas c, float x, float y, float s) {
        int m = currentMood();
        boolean open = m == Toon.JOY || m == Toon.EXCITED || m == Toon.WOW;
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        if (open) {
            path.reset();
            path.moveTo(-10, 0); path.lineTo(10, 0); path.lineTo(0, 6); path.close();
            fillO(c, path, accent, 2.4f);
        } else {
            path.reset();
            path.moveTo(-9, 1); path.lineTo(9, 1); path.lineTo(0, 13); path.close();
            fillO(c, path, accent, 2.4f);
        }
        c.restore();
    }

    /** 正面耳朵：在正脸头部坐标系里（头中心 100,92，头顶 y=59）。dy / spread 用来挪到团子身上。 */
    private void frontEars(Canvas c, float dy, float spread) {
        float wob = earA * 2;
        switch (ears) {
            case EAR_ANTENNA: {
                c.save();
                c.translate(0, dy);
                c.rotate(wob * 2.5f + (float) Math.sin(t * 2) * 4, 100, 64);
                limbQ(c, 100, 64, 100, 46, 106, 34, 5, 11, c2);
                circleO(c, 106, 28, 9, accent);
                c.restore();
                return;
            }
            case EAR_TUFT: {
                c.save();
                c.translate(0, dy);
                c.rotate(wob * 1.5f, 100, 63);
                fillO(c, P_TUFT, c2, OW);
                c.restore();
                return;
            }
            case EAR_NONE: return;
            default:
        }
        for (int s = 0; s < 2; s++) {
            c.save();
            c.translate(0, dy);
            if (s == 1) c.scale(-1, 1, 100, 0);
            c.translate(-spread, 0);
            frontEar(c, wob * (s == 0 ? 1 : 1.3f));
            c.restore();
        }
    }

    private void frontEar(Canvas c, float wob) {
        switch (ears) {
            case EAR_CAT:
                c.rotate(-droop * 18 + wob, 76, 76);
                fillO(c, P_EAR_CAT, body, OW);
                fillP(c, P_EAR_CAT_IN, inner);
                break;
            case EAR_FOX:
                c.rotate(-droop * 16 + wob, 76, 76);
                fillO(c, P_EAR_FOX, body, OW);
                fillP(c, P_EAR_FOX_IN, inner);
                break;
            case EAR_BEAR:
                c.translate(-droop * 2, droop * 3 + wob * 0.3f);
                circleO(c, 68, 66, 13, body);
                circleF(c, 68, 67, 7, inner);
                break;
            case EAR_MOUSE:
                c.translate(-droop * 2, droop * 3 + wob * 0.3f);
                circleO(c, 66, 64, 19, body);
                circleF(c, 66, 64, 11, inner);
                break;
            case EAR_BUNNY:
                c.rotate(-8 - Math.max(0, droop) * 22 + Math.max(0, -droop) * 6 + wob * 1.5f, 82, 68);
                ovalO(c, 80, 40, 11, 30, 0, body);
                ovalF(c, 80, 43, 5.5f, 21, inner);
                break;
            case EAR_DOG:
                c.rotate(droop * 8 - Math.max(0, -droop) * 26 + wob * 2, 68, 76);
                fillO(c, P_EAR_DOG, inner, OW);
                break;
            case EAR_HORNS:
                fillO(c, P_HORN, accent, OW);
                break;
            case EAR_FROG:
                circleO(c, 74, 66, 15, body);
                break;
            default:
        }
    }

    private void frontTail(Canvas c, float dx, float dy) {
        if (tail == TAIL_NONE) return;
        float w = (float) Math.sin(t * (2.5f + wag * 9)) * (3 + wag * 9);
        c.save();
        c.translate(dx, dy);
        switch (tail) {
            case TAIL_CAT:
                if (ears == EAR_MOUSE) {
                    c.rotate(w * 0.6f, 130, 174);
                    strokeP(c, P_TAILF_MOUSE, 4.4f, 10, inner);
                } else {
                    c.rotate(w * 0.6f, 126, 164);
                    strokeP(c, P_TAILF_CAT, 10, 17, body);
                }
                break;
            case TAIL_BALL:
                if (ears == EAR_BUNNY) circleO(c, 130, 176, 11, body);
                else circleO(c, 128, 176, 8, body);
                break;
            case TAIL_DOG:
                c.rotate(w * 1.4f, 128, 164);
                strokeP(c, P_TAILF_DOG, 10, 17, body);
                break;
            case TAIL_FOX:
                c.rotate(w * 0.5f, 126, 172);
                fillO(c, P_TAILF_FOX, body, OW);
                fillP(c, P_TAILF_FOX_TIP, belly);
                break;
            default:
        }
        c.restore();
    }

    /** 小翅膀（左边那片的形状；right=true 镜像）。amt：-1 垂下、0 平时、1 举起。 */
    private void frontWing(Canvas c, float px, float py, float s, float amt, boolean right) {
        float flap = 0;
        if (pose == Toon.HAPPY || pose == Toon.JUMP || pose == Toon.FALL) flap = ((float) Math.sin(t * 22) * 0.5f + 0.5f) * 22;
        float ang = amt >= 0 ? amt * 108 : amt * 18;
        c.save();
        if (right) c.scale(-1, 1, 100, 0);
        float x = right ? 200 - px : px;
        c.translate(x - 58, py - 124);
        c.scale(s, s, 58, 124);
        c.rotate(ang + flap, 58, 124);
        fillO(c, P_WING_F, c2, OW);
        c.restore();
    }

    // ---------------------------------------------------------------------
    //  正面：团子（小鸡 / 青蛙 / 圆团子 / 独眼蛋）
    // ---------------------------------------------------------------------

    private static final int K_BALL = 0, K_CHICK = 1, K_FROG = 2, K_EGG = 3;

    private int blobKind() {
        if (ears == EAR_FROG) return K_FROG;
        if (beak) return K_CHICK;
        if (cyclops) return K_EGG;
        return K_BALL;
    }

    private void frontBlob(Canvas c) {
        int kind = blobKind();
        boolean feet = legs > 0;
        float lL = frontLift(0), lR = frontLift(1);
        float sink = feet ? 0 : (kind == K_CHICK ? 16 : kind == K_BALL ? 10 : 6);
        float top = kind == K_CHICK ? 70 : kind == K_FROG ? 104 : kind == K_EGG ? 68 : 72;
        float spread = kind == K_FROG ? 10 : kind == K_CHICK ? 4 : kind == K_BALL ? 6 : 2;
        // 脚
        if (feet) {
            if (kind == K_CHICK) {
                chickLegF(c, 86, lL);
                chickLegF(c, 114, lR);
            } else if (kind == K_FROG) {
                ovalO(c, 60, 188 - lL, 21, 8, 0, body);
                ovalO(c, 140, 188 - lR, 21, 8, 0, body);
            } else {
                float fy = kind == K_EGG ? 189 : 188;
                ovalO(c, 80, fy - lL, 15, 8, 0, c2);
                ovalO(c, 120, fy - lR, 15, 8, 0, c2);
            }
        }
        c.save();
        c.translate(0, sink + drop * 0.6f);
        c.rotate(head * 0.4f, 100, 180);
        frontTail(c, kind == K_FROG ? 16 : 12, 4);
        if (ears != EAR_FROG) frontEars(c, top - 59, spread);
        boolean fins = !wings && (kind == K_BALL || kind == K_EGG);
        if (fins) {
            if (kind == K_BALL) { blobFin(c, P_FIN_BALL, 50, 120, aL, false); blobFin(c, P_FIN_BALL, 50, 120, aR, true); }
            else { blobFin(c, P_FIN_EGG, 58, 146, aL, false); blobFin(c, P_FIN_EGG, 58, 146, aR, true); }
        }
        // 身体
        float fcx = 100, fcy, fr;
        switch (kind) {
            case K_CHICK:
                shadeOval(c, 100, 124, 52, 54, body, SH_CHICK);
                ovalF(c, 100, 146, 31, 27, belly);
                fcy = 106; fr = 48.7f;
                break;
            case K_FROG:
                shadeOval(c, 100, 146, 52, 42, body, SH_FROG);
                ovalF(c, 100, 162, 30, 26, belly);
                circleO(c, 72, 104, 18, body);
                circleO(c, 128, 104, 18, body);
                fcy = 128; fr = 48.7f;
                break;
            case K_EGG:
                fillP(c, P_EGG, body);
                ps.setShader(SH_EGG);
                c.drawPath(P_EGG, ps);
                c.drawPath(P_EGG, po);
                ovalF(c, 100, 158, 30, 24, belly);
                fcy = 118; fr = 50;
                break;
            default:
                shadeOval(c, 100, 128, 56, 56, body, SH_BALL);
                ovalF(c, 100, 150, 33, 26, belly);
                fcy = 120.5f; fr = 52;
        }
        // 脸
        int m = currentMood();
        if (kind == K_FROG) frogFace(c, m);
        else if (kind == K_EGG) cyclopsFace(c, 100, 0, 1);
        else {
            if (snout) ovalF(c, fcx, fcy + 9, 15, 10, belly);
            Toon.Face.draw(c, fp, rf, fcx, fcy, fr, m, blink, 1, t, eyeColor, lookFront ? 0 : 0.4f);
        }
        if (beak) frontBeak(c, 100, fcy + 3.5f, 1);
        else if (snout && kind != K_FROG) {
            c.save();
            c.translate(0, fcy - 94 + 3);
            fillP(c, P_NOSE, noseColor());
            po.setStrokeWidth(1.4f);
            c.drawPath(P_NOSE, po);
            po.setStrokeWidth(OW);
            c.restore();
        }
        if (whiskers) {
            fineLine(1.8f);
            float wy = fcy + 9;
            c.drawLine(58, wy, 40, wy - 4, pl);
            c.drawLine(58, wy + 5, 40, wy + 7, pl);
            c.drawLine(142, wy, 160, wy - 4, pl);
            c.drawLine(142, wy + 5, 160, wy + 7, pl);
        }
        if (wings) {
            float py = kind == K_FROG ? 146 : kind == K_EGG ? 140 : 124;
            float px = kind == K_CHICK ? 58 : kind == K_FROG ? 56 : kind == K_EGG ? 62 : 52;
            frontWing(c, px, py, 1, aL, false);
            frontWing(c, 200 - px, py, 1, aR, true);
        }
        if (kind == K_FROG) {
            frogArmF(c, aL, false);
            frogArmF(c, aR, true);
        }
        c.restore();
    }

    private void chickLegF(Canvas c, float x, float lift) {
        path.reset();
        path.moveTo(x, 176 - lift); path.lineTo(x, 191 - lift);
        path.moveTo(x - 8, 195 - lift); path.lineTo(x, 191 - lift); path.lineTo(x + 8, 195 - lift);
        strokePath(c, path, 4.4f, 9, accent, OLC);
    }

    private void blobFin(Canvas c, Path p, float px, float py, float amt, boolean right) {
        c.save();
        if (right) c.scale(-1, 1, 100, 0);
        c.rotate(-amt * 22, px, py);
        fillO(c, p, c2, OW);
        c.restore();
    }

    private void frogArmF(Canvas c, float amt, boolean right) {
        float k0, x0, y0, x1, y1, x2, y2;
        if (amt >= 0) {
            k0 = Math.min(1, amt);
            x0 = lerp(70, 62, k0); y0 = lerp(176, 170, k0); x1 = lerp(58, 46, k0); y1 = lerp(168, 150, k0); x2 = lerp(62, 52, k0); y2 = lerp(160, 132, k0);
        } else {
            k0 = Math.min(1, -amt);
            x0 = lerp(70, 76, k0); y0 = 176; x1 = lerp(58, 80, k0); y1 = lerp(168, 184, k0); x2 = lerp(62, 90, k0); y2 = lerp(160, 180, k0);
        }
        c.save();
        if (right) c.scale(-1, 1, 100, 0);
        limb(c, x0, y0, x1, y1, x2, y2, 8, 14, body, OLC);
        c.restore();
    }

    // ---- 青蛙脸（眼睛长在头顶两个泡泡里，自己画）----
    private void frogFace(Canvas c, int m) {
        ovalF(c, 62, 136, 8, 4.5f, BLUSH);
        ovalF(c, 138, 136, 8, 4.5f, BLUSH);
        for (int s = 0; s < 2; s++) {
            float ex = s == 0 ? 73 : 127, dir = s == 0 ? 1 : -1;
            circleF(c, ex, 104, 11.5f, Color.WHITE);
            bubbleEye(c, ex, 104, dir, m, 1);
        }
        // 鼻孔
        pf.setColor(Toon.dark(body, 0.45f));
        c.drawCircle(96, 124, 1.6f, pf);
        c.drawCircle(104, 124, 1.6f, pf);
        // 大嘴
        switch (m) {
            case Toon.JOY:
            case Toon.EXCITED:
                path.reset();
                path.moveTo(68, 130); path.quadTo(100, 164, 132, 130); path.close();
                mouthFill(c, path, 2.3f);
                path.reset();
                path.moveTo(88, 150); path.quadTo(100, 140, 112, 150); path.quadTo(100, 160, 88, 150); path.close();
                fillP(c, path, TONGUE);
                break;
            case Toon.GLUM:
                path.reset();
                path.moveTo(76, 144); path.quadTo(100, 128, 124, 144);
                fineLine(2.3f);
                c.drawPath(path, pl);
                tear(c, 80, 118, 1);
                break;
            case Toon.WOW:
            case Toon.OUCH:
                ovalF(c, 100, 140, 7, 8.5f, MOUTH);
                fineLine(2.3f);
                rf.set(93, 131.5f, 107, 148.5f);
                c.drawOval(rf, pl);
                break;
            default:
                path.reset();
                path.moveTo(68, 132); path.quadTo(100, 152, 132, 132);
                fineLine(2.3f);
                c.drawPath(path, pl);
        }
    }

    /** 泡泡眼（青蛙）：白眼球已画好，这里画眼珠 / 闭眼。dir = 眼珠往哪边看（1 = 往右）。 */
    private void bubbleEye(Canvas c, float ex, float ey, float dir, int m, float s) {
        switch (m) {
            case Toon.JOY:
                arcStroke(c, ex, ey + 3 * s, 6.5f * s, 3 * s, true);
                return;
            case Toon.DOZE:
                arcStroke(c, ex, ey, 6 * s, 3 * s, false);
                return;
            case Toon.OUCH:
                fineLine(2.8f * s);
                c.drawLine(ex - 5 * s, ey - 5 * s, ex + 5 * s, ey + 5 * s, pl);
                c.drawLine(ex + 5 * s, ey - 5 * s, ex - 5 * s, ey + 5 * s, pl);
                return;
            default:
        }
        float b = m == Toon.WOW ? 1 : blink;
        float px = ex + dir * 3 * s, py = ey + (m == Toon.GLUM ? 5 : 1) * s, pr = (m == Toon.WOW ? 5 : 6.2f) * s;
        if (b < 0.3f) {
            fineLine(2.8f * s);
            c.drawLine(ex - 7 * s, ey + 1, ex + 7 * s, ey + 1, pl);
            return;
        }
        pf.setColor(tc(eyeColor));
        rf.set(px - pr, py - pr * b, px + pr, py + pr * b);
        c.drawOval(rf, pf);
        circleF(c, px - 2 * s, py - 3 * s * b, 2.2f * s, Color.WHITE);
        if (m == Toon.GLUM) {
            // 下垂的眼皮
            pf.setColor(tc(body));
            rf.set(ex - 12.5f * s, ey - 12.5f * s, ex + 12.5f * s, ey + 12.5f * s);
            c.drawArc(rf, 200, 140, false, pf);
            fineLine(2.3f * s);
            c.drawLine(ex - 11 * s, ey - 4 * s, ex + 11 * s, ey - 4 * s, pl);
        }
    }

    // ---- 独眼脸（monster）----
    private void cyclopsFace(Canvas c, float cx, float dy, float s) {
        int m = currentMood();
        c.save();
        c.translate(cx, dy);
        c.scale(s, s, 0, 112);
        ovalF(c, -32, 138, 8, 4.4f, BLUSH);
        ovalF(c, 32, 138, 8, 4.4f, BLUSH);
        float ey = 112;
        switch (m) {
            case Toon.JOY:
                path.reset();
                path.moveTo(-24, 118); path.quadTo(0, 90, 24, 118);
                fineLine(5);
                c.drawPath(path, pl);
                break;
            case Toon.DOZE:
                path.reset();
                path.moveTo(-22, 112); path.quadTo(0, 126, 22, 112);
                fineLine(4.4f);
                c.drawPath(path, pl);
                break;
            case Toon.OUCH:
                circleO(c, 0, ey, 22, Color.WHITE);
                fineLine(4);
                c.drawLine(-9, ey - 9, 9, ey + 9, pl);
                c.drawLine(9, ey - 9, -9, ey + 9, pl);
                break;
            default: {
                boolean glum = m == Toon.GLUM, wow = m == Toon.WOW;
                if (!glum && !wow && blink < 0.3f) {
                    path.reset();
                    path.moveTo(-21, 112); path.quadTo(0, 122, 21, 112);
                    fineLine(4);
                    c.drawPath(path, pl);
                    break;
                }
                circleO(c, 0, ey, 22, Color.WHITE);
                float ix = glum ? 0 : 2 + (lookFront ? -2 : 0), iy = glum ? 118 : 114;
                circleF(c, ix, iy, wow ? 10 : 13, c2);
                circleF(c, ix, iy, wow ? 5 : 8, eyeColor);
                circleF(c, ix - 4, iy - 6, 4, Color.WHITE);
                circleF(c, ix + 4, iy + 5, 1.8f, Color.WHITE);
                float lid = glum ? 0.42f : (m == Toon.WOW ? 0 : 1 - blink);
                if (lid > 0.02f) {
                    float hgt = 44 * Math.min(1, lid);
                    float th = (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (22 - hgt) / 22f))));
                    rf.set(-22, ey - 22, 22, ey + 22);
                    pf.setColor(tc(body));
                    c.drawArc(rf, 270 - th, 2 * th, false, pf);
                    c.drawArc(rf, 270 - th, 2 * th, false, po);
                }
                if (glum) tear(c, -20, 126, 1);
            }
        }
        // 嘴 + 小尖牙
        switch (m) {
            case Toon.JOY:
            case Toon.EXCITED:
                path.reset();
                path.moveTo(-16, 142); path.quadTo(0, 164, 16, 142); path.close();
                mouthFill(c, path, 2.3f);
                path.reset();
                path.moveTo(-8, 156); path.quadTo(0, 148, 8, 156); path.quadTo(0, 162, -8, 156); path.close();
                fillP(c, path, TONGUE);
                fang(c, -14, 143, -11, 150, -7, 144);
                fang(c, 14, 143, 11, 150, 7, 144);
                break;
            case Toon.GLUM:
                path.reset();
                path.moveTo(-12, 152); path.quadTo(0, 144, 12, 152);
                fineLine(2.3f);
                c.drawPath(path, pl);
                break;
            case Toon.WOW:
            case Toon.OUCH:
            case Toon.DOZE:
                ovalF(c, 0, 150, m == Toon.DOZE ? 3.6f : 6, m == Toon.DOZE ? 4.4f : 8, MOUTH);
                fineLine(2.3f);
                rf.set(m == Toon.DOZE ? -3.6f : -6, m == Toon.DOZE ? 145.6f : 142, m == Toon.DOZE ? 3.6f : 6, m == Toon.DOZE ? 154.4f : 158);
                c.drawOval(rf, pl);
                break;
            default:
                path.reset();
                path.moveTo(-14, 146); path.quadTo(0, 156, 14, 146);
                fineLine(2.3f);
                c.drawPath(path, pl);
                fang(c, -8, 149, -6, 156, -2, 151);
                fang(c, 8, 149, 6, 156, 2, 151);
        }
        c.restore();
    }

    private void fang(Canvas c, float x0, float y0, float x1, float y1, float x2, float y2) {
        path.reset();
        path.moveTo(x0, y0); path.lineTo(x1, y1); path.lineTo(x2, y2); path.close();
        pf.setColor(tc(Color.WHITE));
        c.drawPath(path, pf);
        fineLine(1.4f);
        c.drawPath(path, pl);
    }

    // =====================================================================
    //  侧面（面朝右画，face = -1 时整体镜像）
    // =====================================================================

    /** 侧面时身体离地的高度（跑/跳的腾空），给影子用。 */
    private float sideLift() {
        if (shape == SHAPE_BLOB && ears == EAR_FROG) return hopLift(14, 26);
        if (shape == SHAPE_TWO && ears == EAR_BUNNY) return hopLift(9, 20);
        return 0;
    }

    private void drawSide(Canvas c) {
        if (shape == SHAPE_BLOB) {
            switch (blobKind()) {
                case K_FROG: sideFrog(c); break;
                case K_CHICK: sideChick(c); break;
                default: sideBlob(c, blobKind() == K_EGG);
            }
        } else if (ears == EAR_BUNNY) sideBunny(c);
        else sideQuad(c);
    }

    // ---------- 四足动物 ----------
    private float air() { return Math.max(jumpAmt, fallAmt); }

    /** 腿的角度（度，正 = 脚往前）。front：前腿；far：远侧那条（相位稍错开）。 */
    private float legAng(boolean front, boolean far) {
        float air = air();
        float off = far ? 0.45f : 0;
        float wk = 27 * (float) Math.sin(phase + (front == far ? PI : 0) + off * 0.3f);
        float rs = (float) Math.sin(phase + off);
        float rn = front ? 24 + 50 * rs : -24 - 50 * rs;
        float g = lerp(wk, rn, runAmt) * walkAmt;
        float jf = jumpAmt + fallAmt;
        float ta = 0;
        if (jf > 0.001f) {
            float j = front ? (far ? 46 : 58) : (far ? -50 : -62);
            float f = front ? (far ? 14 : 24) : (far ? -22 : -12);
            ta = (j * jumpAmt + f * fallAmt) / jf;
        }
        return g * (1 - air) + ta * air;
    }

    private float legLift(boolean front, boolean far) {
        float off = far ? 0.45f * 0.3f : 0;
        float c0 = (float) Math.cos(phase + (front == far ? PI : 0) + off);
        return Math.max(0, c0) * 8 * walkAmt * (1 - runAmt) * (1 - air());
    }

    private float quadBodyLift() {
        float rs = (float) Math.sin(phase + 0.2f);
        return runAmt * walkAmt * (5 + 7 * rs) * (1 - air()) + air() * 6;
    }

    private void sideQuad(Canvas c) {
        float bl = quadBodyLift();
        float pitch = -runAmt * walkAmt * (1 - air()) * (2 + 3 * (float) Math.sin(phase + 0.2f)) - 6 * jumpAmt + 4 * fallAmt;
        if (legs > 0) {
            // 远侧两条（压暗）
            sideLeg(c, 84, 150 - bl, legAng(false, true), legLift(false, true), true);
            sideLeg(c, 140, 150 - bl, legAng(true, true), legLift(true, true), true);
            // 近侧两条
            sideLeg(c, 72, 150 - bl, legAng(false, false), legLift(false, false), false);
            sideLeg(c, 128, 150 - bl, legAng(true, false), legLift(true, false), false);
        }
        c.save();
        c.translate(0, -bl + (legs > 0 ? 0 : 34) + (float) Math.sin(phase * 2) * 1.2f * walkAmt * (1 - runAmt));
        c.rotate(pitch, 100, 128);
        sideTail(c, 0, 0);
        if (wings) sideWing(c, 100, 104, 0.8f);
        fillP(c, P_SBODY, body);
        ps.setShader(SH_SBODY);
        c.drawPath(P_SBODY, ps);
        c.drawPath(P_SBODY, po);
        fillP(c, P_SBELLY, belly);
        c.save();
        c.translate(0, (float) Math.sin(phase * 2 + 0.6f) * 1.5f * walkAmt);
        c.rotate(head * 0.8f + (jumpAmt * -4) + fallAmt * 3, 140, 112);
        sideHead(c);
        c.restore();
        c.restore();
    }

    /** 一条腿：髋 (hx,hy)，角度 ang，抬脚 lift。腿是一笔粗圆头线 + 椭圆爪。 */
    private void sideLeg(Canvas c, float hx, float hy, float ang, float lift, boolean far) {
        float air = air();
        float a = (float) Math.toRadians(ang), sa = (float) Math.sin(a), ca = (float) Math.cos(a);
        float lg = Math.min(42, (184 - lift - hy) / Math.max(0.3f, ca));
        float len = lerp(lg, 37, air);
        float ex = hx + sa * len, ey = hy + ca * len;
        // 膝盖往身体中间稍稍弯一点
        float bend = (hx > 100 ? -3 : 3) - (hx > 100 ? 2 : -2) * runAmt;
        float mx = (hx + ex) / 2 + ca * bend, my = (hy + ey) / 2 - sa * bend;
        int col = far ? bodyD : body;
        int ol = far ? dim(OLC, 0.82f) : OLC;
        limb(c, hx, hy, mx, my, ex, ey, 14, 21, col, ol);
        int pc = ears == EAR_FOX ? (far ? innerD : inner) : col;
        po.setColor(ol);
        ovalO(c, ex + sa * 4.4f, ey + ca * 4.4f, 10, 6.4f, ang * 0.37f, pc);
        po.setColor(OLC);
    }

    private void sideTail(Canvas c, float dx, float dy) {
        if (tail == TAIL_NONE) return;
        float w = (float) Math.sin(t * (2.5f + wag * 9)) * (3 + wag * 9);
        float up = -runAmt * walkAmt * 18 + jumpAmt * 8;
        c.save();
        c.translate(dx, dy);
        switch (tail) {
            case TAIL_CAT:
                if (ears == EAR_MOUSE) {
                    c.rotate(w * 0.5f + up * 0.6f, 56, 130);
                    strokeP(c, P_TAILS_MOUSE, 4.4f, 10, inner);
                } else {
                    c.rotate(w * 0.5f + up, 56, 124);
                    strokeP(c, P_TAILS_CAT, 14, 21, body);
                    if (ears == EAR_CAT && whiskers) {
                        pl.setColor(tc(c2));
                        pl.setStrokeWidth(3);
                        c.drawLine(30, 104, 22, 106, pl);
                        c.drawLine(24, 88, 16, 86, pl);
                    }
                }
                break;
            case TAIL_BALL:
                if (ears == EAR_BUNNY) {
                    circleO(c, 50, 124, 14, body);
                    highlightCol(c, P_RAB_TAIL_HI, c2);
                } else circleO(c, 52, 120, 10, body);
                break;
            case TAIL_DOG:
                c.rotate(w * 1.3f + up, 56, 114);
                strokeP(c, P_TAILS_DOG, 14, 21, body);
                break;
            case TAIL_FOX:
                c.rotate(w * 0.4f + up * 1.2f, 60, 118);
                fillO(c, P_TAILS_FOX, body, OW);
                fillP(c, P_TAILS_FOX_TIP, belly);
                break;
            default:
        }
        c.restore();
    }

    /** 侧面头：设计坐标里头中心 (158,92)，半径 33×29。 */
    private void sideHead(Canvas c) {
        int m = currentMood();
        float wob = earA * 2;
        // 头后面的东西：远侧耳朵、长鼻子
        sideEarsBack(c, wob);
        boolean foxS = snout && ears == EAR_FOX, mouseS = snout && ears == EAR_MOUSE;
        if (foxS) fillO(c, P_FOX_SNOUT, body, OW);
        if (mouseS) ovalO(c, 190, 100, 17, 10, 0, body);
        sideEarsMid(c, wob);
        shadeOval(c, 158, 92, 33, 29, body, SH_SHEAD);
        if (ears == EAR_CAT && whiskers) {
            pl.setColor(tc(c2));
            pl.setStrokeWidth(3);
            c.drawLine(150, 64, 152, 74, pl);
            c.drawLine(160, 63, 160, 72, pl);
        } else if (ears == EAR_DOG) ovalF(c, 168, 87, 11, 11, inner);
        // 嘴套 / 鼻子 / 嘴
        float nx = 188, ny = 94, nrx = 3.4f, nry = 2.8f, mx = 186, my = 100;
        boolean nose = snout || isAnimalEar();
        if (foxS) {
            fillP(c, P_FOX_JAW, belly);
            nx = 211; ny = 102; nrx = 4.4f; nry = 3.6f; mx = 200; my = 108;
        } else if (mouseS) {
            ovalF(c, 184, 102, 12, 8, belly);
            nx = 204; ny = 98; nrx = 4; nry = 3.2f; mx = 198; my = 106;
        } else if (snout) {
            float rx = 13, ry = 9.5f, cy = 100;
            nx = 193; ny = 96; nrx = 3.6f; nry = 2.8f; mx = 190; my = 101;
            if (ears == EAR_BEAR) { rx = 16; ry = 12; cy = 101; nx = 196; nrx = 5.4f; nry = 3.8f; my = 104; }
            else if (ears == EAR_DOG) { rx = 17; ry = 12; cy = 102; nx = 198; ny = 97; nrx = 6.4f; nry = 4.6f; my = 106; }
            ovalF(c, 184, cy, rx, ry, belly);
        } else if (ears == EAR_BUNNY) {
            ovalF(c, 182, 100, 11, 8, belly);
            nx = 191; ny = 96; nrx = 3.8f; nry = 3; mx = 190; my = 100;
        }
        if (beak) {
            sideBeak(c, 186, 92, 0.9f, m);
        } else {
            if (nose) {
                ovalF(c, nx, ny, nrx, nry, noseColor());
                fineLine(1.4f);
                rf.set(nx - nrx, ny - nry, nx + nrx, ny + nry);
                c.drawOval(rf, pl);
            }
            if (ears == EAR_BUNNY && !snout) teeth1(c, 184, 104);
            sideMouth(c, mx, my, m, 1);
        }
        if (whiskers) {
            fineLine(1.7f);
            float wx = mouseS ? 196 : foxS ? 202 : 186;
            float wy = mouseS ? 102 : foxS ? 106 : 100;
            c.drawLine(wx, wy, wx + 22, wy - 6, pl);
            c.drawLine(wx + 1, wy + 3, wx + 22, wy + 5, pl);
        }
        ovalF(c, 154, 102, 7, 4, BLUSH);
        if (cyclops) sideCyclopsEye(c, 168, 86, 0.62f, m);
        else sideEye(c, 170, 88, 1, m);
    }

    private void teeth1(Canvas c, float x, float y) {
        rf.set(x, y, x + 4.2f, y + 7);
        pf.setColor(tc(Color.WHITE));
        c.drawRoundRect(rf, 1.3f, 1.3f, pf);
        fineLine(1.5f);
        c.drawRoundRect(rf, 1.3f, 1.3f, pl);
    }

    private void sideBeak(Canvas c, float x, float y, float s, int m) {
        boolean open = m == Toon.JOY || m == Toon.EXCITED || m == Toon.WOW;
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        path.reset();
        path.moveTo(0, -7); path.lineTo(22, 0); path.lineTo(0, 6); path.close();
        fillO(c, path, accent, 2.4f);
        c.save();
        if (open) c.rotate(16, 0, 6);
        path.reset();
        path.moveTo(0, 6); path.lineTo(15, 8); path.lineTo(0, 12); path.close();
        fillO(c, path, accentD, 2.2f);
        c.restore();
        c.restore();
    }

    private void sideEarsBack(Canvas c, float wob) {
        int col = bodyD;
        switch (ears) {
            case EAR_CAT:
                c.save(); c.rotate(-droop * 14 + wob - runAmt * walkAmt * 8, 164, 68);
                po.setColor(dim(OLC, 0.82f)); fillO(c, P_SE_CAT_FAR, col, OW); po.setColor(OLC);
                c.restore();
                break;
            case EAR_FOX:
                c.save(); c.rotate(-droop * 14 + wob - runAmt * walkAmt * 8, 166, 66);
                po.setColor(dim(OLC, 0.82f)); fillO(c, P_SE_FOX_FAR, col, OW); po.setColor(OLC);
                c.restore();
                break;
            case EAR_BEAR:
                po.setColor(dim(OLC, 0.82f)); circleO(c, 160, 64 + droop * 3, 11, col); po.setColor(OLC);
                break;
            case EAR_MOUSE:
                po.setColor(dim(OLC, 0.82f)); circleO(c, 164, 64 + droop * 3, 15, col); po.setColor(OLC);
                break;
            case EAR_BUNNY:
                c.save();
                c.rotate(bunnyEarRot() * 0.8f + wob * 1.4f, 160, 68);
                po.setColor(dim(OLC, 0.82f));
                ovalO(c, 166, 40, 10, 31, 18, col);
                po.setColor(OLC);
                ovalF(c, 166, 42, 4.6f, 22, 18, innerD);
                c.restore();
                break;
            case EAR_HORNS:
                po.setColor(dim(OLC, 0.82f)); fillO(c, P_SHORN_FAR, accentD, OW); po.setColor(OLC);
                break;
            default:
        }
    }

    private float bunnyEarRot() {
        return Math.max(0, droop) * -58 + Math.max(0, -droop) * 4 - runAmt * walkAmt * 26 - jumpAmt * 10;
    }

    private void sideEarsMid(Canvas c, float wob) {
        switch (ears) {
            case EAR_CAT:
                c.save(); c.rotate(-droop * 18 + wob - runAmt * walkAmt * 10, 148, 70);
                fillO(c, P_SE_CAT, body, OW); fillP(c, P_SE_CAT_IN, inner);
                c.restore();
                break;
            case EAR_FOX:
                c.save(); c.rotate(-droop * 18 + wob - runAmt * walkAmt * 10, 150, 70);
                fillO(c, P_SE_FOX, body, OW); fillP(c, P_SE_FOX_IN, inner);
                c.restore();
                break;
            case EAR_BEAR:
                circleO(c, 140, 68 + droop * 3, 12, body);
                circleF(c, 140, 69 + droop * 3, 6.5f, inner);
                break;
            case EAR_MOUSE:
                circleO(c, 144, 66 + droop * 3, 17, body);
                circleF(c, 145, 67 + droop * 3, 10, inner);
                break;
            case EAR_BUNNY:
                c.save();
                c.rotate(bunnyEarRot() + wob, 148, 68);
                ovalO(c, 144, 36, 11.5f, 33, -12, body);
                ovalF(c, 144, 40, 5.6f, 24, -12, inner);
                c.restore();
                break;
            case EAR_DOG:
                c.save();
                c.rotate(droop * 10 - runAmt * walkAmt * 22 - jumpAmt * 18 + fallAmt * 10 + wob * 2, 148, 76);
                fillO(c, P_SE_DOG, inner, OW);
                c.restore();
                break;
            case EAR_HORNS:
                fillO(c, P_SHORN, accent, OW);
                break;
            case EAR_ANTENNA:
                c.save();
                c.rotate(wob * 2.5f + (float) Math.sin(t * 2) * 4 - runAmt * walkAmt * 14, 156, 66);
                limbQ(c, 156, 66, 158, 48, 168, 38, 5, 11, c2);
                circleO(c, 170, 33, 8.5f, accent);
                c.restore();
                break;
            case EAR_TUFT:
                c.save();
                c.rotate(wob * 1.5f - runAmt * walkAmt * 10, 160, 66);
                c.translate(16, 9);
                fillO(c, P_STUFT, c2, OW);
                c.restore();
                break;
            case EAR_FROG:
                circleO(c, 164, 66, 14, body);
                break;
            default:
        }
    }

    // ---------- 侧脸五官 ----------
    private void sideEye(Canvas c, float x, float y, float s, int m) {
        switch (m) {
            case Toon.JOY:
                arcStroke(c, x, y + 1 * s, 6.5f * s, 3 * s, true);
                return;
            case Toon.DOZE: {
                path.reset();
                rf.set(x - 5.5f * s, y - 5.5f * s + 1, x + 5.5f * s, y + 5.5f * s + 1);
                pf.setColor(tc(eyeColor));
                c.drawArc(rf, 0, 180, true, pf);
                fineLine(3 * s);
                c.drawLine(x - 7 * s, y + 1, x + 7 * s, y + 1, pl);
                return;
            }
            case Toon.OUCH:
                fineLine(3 * s);
                c.drawLine(x - 5 * s, y - 5 * s, x + 5 * s, y, pl);
                c.drawLine(x + 5 * s, y, x - 5 * s, y + 5 * s, pl);
                return;
            default:
        }
        boolean big = m == Toon.GLUM || m == Toon.EXCITED, wow = m == Toon.WOW;
        float rx = (wow ? 6.4f : big ? 6.2f : 5) * s, ry = (wow ? 7.8f : big ? 7.6f : 6.6f) * s;
        float b = wow ? 1 : blink;
        if (b < 0.3f) {
            fineLine(3 * s);
            c.drawLine(x - 6 * s, y, x + 6 * s, y, pl);
        } else {
            pf.setColor(tc(eyeColor));
            rf.set(x - rx, y - ry * b, x + rx, y + ry * b);
            c.drawOval(rf, pf);
            circleF(c, x - rx * 0.33f, y - ry * b * 0.36f, rx * 0.43f, Color.WHITE);
            circleF(c, x + rx * 0.37f, y + ry * b * 0.37f, rx * 0.21f, Color.WHITE);
            if (wow) circleF(c, x + rx * 0.47f, y - ry * 0.45f, rx * 0.16f, Color.WHITE);
        }
        // 眉毛
        pl.setColor(OLC);
        pl.setStrokeWidth(2.4f * s);
        if (m == Toon.GLUM) {
            path.reset();
            path.moveTo(x - 10 * s, y - 9 * s); path.quadTo(x - 2 * s, y - 11 * s, x + 7 * s, y - 17 * s);
            c.drawPath(path, pl);
            tear(c, x - 12 * s, y + 10 * s, s * 0.9f);
        } else if (m == Toon.BRAVE) {
            c.drawLine(x - 9 * s, y - 14 * s, x + 7 * s, y - 9 * s, pl);
        } else if (m == Toon.HMM || wow) {
            path.reset();
            path.moveTo(x - 9 * s, y - 13 * s); path.quadTo(x - 1 * s, y - 19 * s, x + 8 * s, y - 14 * s);
            c.drawPath(path, pl);
        }
    }

    private void sideMouth(Canvas c, float mx, float my, int m, float s) {
        switch (m) {
            case Toon.JOY:
            case Toon.EXCITED:
                path.reset();
                path.moveTo(mx + 1 * s, my - 1 * s); path.quadTo(mx - 4 * s, my + 13 * s, mx - 12 * s, my + 1 * s); path.close();
                mouthFill(c, path, 1.9f);
                ovalF(c, mx - 5 * s, my + 5.5f * s, 3 * s, 2.2f * s, TONGUE);
                break;
            case Toon.WOW:
            case Toon.OUCH:
                ovalF(c, mx - 4 * s, my + 5 * s, 3.4f * s, 4.4f * s, MOUTH);
                fineLine(1.9f);
                rf.set(mx - 7.4f * s, my + 0.6f * s, mx - 0.6f * s, my + 9.4f * s);
                c.drawOval(rf, pl);
                break;
            case Toon.GLUM:
                path.reset();
                path.moveTo(mx - 1 * s, my + 5 * s); path.quadTo(mx - 5 * s, my + 1 * s, mx - 10 * s, my + 5 * s);
                fineLine(1.9f);
                c.drawPath(path, pl);
                break;
            case Toon.DOZE:
                ovalF(c, mx - 4 * s, my + 4 * s, 2.4f * s, 3 * s, MOUTH);
                break;
            default:
                path.reset();
                path.moveTo(mx, my); path.quadTo(mx - 4 * s, my + 5 * s, mx - 9 * s, my + 2 * s);
                fineLine(1.9f);
                c.drawPath(path, pl);
        }
    }

    // ---------- 兔子：一蹦一跳 ----------
    /** 蹦跳：返回离地高度。u 在 0..0.55 腾空，其余在地上蹲着。 */
    private float hopLift(float hw, float hr) {
        float air = air();
        float u = (phase / (2 * PI)) % 1f;
        float s = u < 0.55f ? (float) Math.sin(PI * u / 0.55f) : 0;
        return s * lerp(hw, hr, runAmt) * walkAmt * (1 - air);
    }

    private float hopExt() {
        float u = (phase / (2 * PI)) % 1f;
        float s = u < 0.55f ? (float) Math.sin(PI * Math.min(1, u / 0.42f)) : 0;
        float e = s * walkAmt * (0.55f + 0.45f * runAmt);
        float air = air();
        return e * (1 - air) + (jumpAmt * 1 + fallAmt * 0.45f) / Math.max(1, jumpAmt + fallAmt) * air;
    }

    private void sideBunny(Canvas c) {
        float e = hopExt(), h = hopLift(9, 20);
        c.save();
        c.translate(4 * e, 8 * e - h);
        c.rotate(-8 * e, 100, 130);
        int pcD = bodyD, pc = body;
        int olD = dim(OLC, 0.82f);
        if (legs > 0) {
            // 远侧后脚、前腿（压暗）
            po.setColor(olD);
            ovalO(c, lerp(72, 34, e), lerp(189, 160, e), lerp(22, 23, e), 7, lerp(0, -22, e), pcD);
            float fhx = lerp(120, 126, e), fhy = lerp(150, 146, e), fex = lerp(122, 154, e), fey = lerp(183, 170, e);
            limb(c, fhx, fhy, (fhx + fex) / 2, (fhy + fey) / 2, fex, fey, 14, 21, pcD, olD);
            po.setColor(olD);
            ovalO(c, fex + lerp(5, 4, e), fey + lerp(5, 4, e), 10, 6.4f, lerp(0, 30, e), pcD);
            po.setColor(OLC);
        }
        sideTail(c, 0, 4);
        fillP(c, P_RB, body);
        ps.setShader(SH_RB);
        c.drawPath(P_RB, ps);
        c.drawPath(P_RB, po);
        fillP(c, P_RB_BELLY, belly);
        if (wings) sideWing(c, 100, 108, 0.8f);
        // 大腿
        shadeOval(c, 82, 152, 29, 27, body, SH_THIGH);
        highlightCol(c, P_RB_THIGH_HI, c2);
        if (legs > 0) {
            ovalO(c, lerp(92, 44, e), lerp(189, 170, e), lerp(22, 25, e), lerp(7.5f, 7.5f, e), lerp(0, -26, e), pc);
            float nhx = lerp(134, 136, e), nhy = 148, nex = lerp(137, 166, e), ney = lerp(183, 176, e);
            limb(c, nhx, nhy, (nhx + nex) / 2 + lerp(2, 0, e), (nhy + ney) / 2, nex, ney, 14, 21, pc, OLC);
            ovalO(c, nex + lerp(4, 5, e), ney + lerp(5, 4, e), 10.5f, 6.6f, lerp(0, 30, e), pc);
        }
        c.save();
        c.rotate(head * 0.8f + e * 4, 140, 112);
        sideHead(c);
        c.restore();
        c.restore();
    }

    private void sideWing(Canvas c, float x, float y, float s) {
        float flap = (pose == Toon.JUMP || pose == Toon.FALL || pose == Toon.HAPPY) ? ((float) Math.sin(t * 22) * 0.5f + 0.5f) * 40
                : runAmt * walkAmt * (36 + 12 * (float) Math.sin(phase * 2)) + walkAmt * (1 - runAmt) * 4 * (float) Math.sin(phase * 2);
        c.save();
        c.translate(x - 100, y - 134);
        c.scale(s, s, 100, 134);
        c.rotate(flap, 100, 134);
        fillO(c, P_SWING, c2, OW);
        c.restore();
    }

    // ---------- 小鸡：圆身子 + 圆头 ----------
    private void sideChick(Canvas c) {
        float air = air(), run = runAmt * walkAmt * (1 - air);
        float lean = 8 * run + jumpAmt * -4 + fallAmt * 4;
        float up = 6 * run + (float) Math.abs(Math.sin(phase)) * 3 * walkAmt * (1 - runAmt);
        if (legs > 0) {
            for (int i = 0; i < 2; i++) {
                boolean far = i == 0;
                float off = far ? PI : 0;
                float hx = far ? 94 : 118, hy = 174 - up * 0.5f;
                float amp = lerp(26, 52, runAmt);
                float ang = amp * walkAmt * (float) Math.sin(phase + off);
                if (air > 0.01f) ang = lerp(ang, far ? -30 : 26, air);
                float lift = Math.max(0, (float) Math.cos(phase + off)) * lerp(6, 12, runAmt) * walkAmt * (1 - air);
                float a = (float) Math.toRadians(ang);
                float L = Math.min(24, (193 - lift - hy) / Math.max(0.35f, (float) Math.cos(a)));
                L = lerp(L, 19, air);
                float ax = hx + (float) Math.sin(a) * L, ay = hy + (float) Math.cos(a) * L;
                float ta = air > 0.5f ? 30 : 0;
                path.reset();
                path.moveTo(hx, hy); path.lineTo(ax, ay);
                float ca = (float) Math.cos(Math.toRadians(ta)), sn = (float) Math.sin(Math.toRadians(ta));
                path.moveTo(ax - 8 * ca + 3 * sn, ay + 3 * ca + 8 * sn * 0.3f);
                path.lineTo(ax, ay);
                path.lineTo(ax + 8 * ca + 3 * sn, ay + 3 * ca - 8 * sn * 0.3f);
                strokePath(c, path, 4.4f, 9, far ? accentD : accent, far ? dim(OLC, 0.82f) : OLC);
            }
        }
        c.save();
        c.translate(0, -up);
        c.rotate(lean, 104, 138);
        int m = currentMood();
        // 后面的耳朵 / 头顶毛
        sideTail(c, 0, 14);
        shadeOval(c, 104, 138, 50, 42, body, SH_SCHICK);
        fillP(c, P_SCHICK_BELLY, belly);
        c.save();
        c.rotate(head * 0.6f, 130, 110);
        if (ears == EAR_TUFT) {
            c.save();
            c.rotate(earA * 3 - run * 12, 146, 58);
            fillO(c, P_STUFT, c2, OW);
            c.restore();
        } else {
            c.save();
            c.translate(-16, -9);
            sideEarsBack(c, earA * 2);
            sideEarsMid(c, earA * 2);
            c.restore();
        }
        shadeOval(c, 142, 84, 30, 30, body, SH_SCHICKH);
        pl.setColor(tc(c2));
        pl.setStrokeWidth(2.4f);
        path.reset();
        path.moveTo(118, 108); path.quadTo(132, 116, 150, 110);
        c.drawPath(path, pl);
        if (beak) sideBeak(c, 168, 87, 1, m);
        else {
            sideMouth(c, 170, 94, m, 1);
        }
        ovalF(c, 148, 96, 6.5f, 3.8f, BLUSH);
        sideEye(c, 154, 78, m == Toon.CALM ? 1.15f : 1, m);
        c.restore();
        if (wings) sideWing(c, 96, 134, 1);
        c.restore();
    }

    // ---------- 团子（圆团子 / 独眼蛋）----------
    private void sideBlob(Canvas c, boolean egg) {
        float air = air(), run = runAmt * walkAmt * (1 - air);
        float lean = 8 * run - 4 * jumpAmt + 4 * fallAmt;
        float up = 8 * run + Math.abs((float) Math.sin(phase)) * 4 * walkAmt * (1 - runAmt);
        float sink = legs > 0 ? 0 : (egg ? 6 : 10);
        if (legs > 0) {
            for (int i = 0; i < 2; i++) {
                boolean far = i == 0;
                float off = far ? PI : 0;
                float s = (float) Math.sin(phase + off) * walkAmt * (1 - air);
                float bx = far ? (egg ? 96 : 92) : (egg ? 136 : 134), by = far ? (egg ? 190 : 186) : (egg ? 188 : 184);
                float amp = lerp(10, 40, runAmt);
                float fx = bx + s * amp - (far ? 0 : 0);
                float lift = Math.max(0, (float) Math.cos(phase + off)) * lerp(5, 16, runAmt) * walkAmt * (1 - air);
                float rot = far ? 0 : -8;
                rot += s * lerp(10, 30, runAmt);
                if (air > 0.01f) { fx = lerp(fx, far ? bx - 22 : bx + 14, air); lift = lerp(lift, far ? 14 : 8, air); rot = lerp(rot, far ? -30 : 20, air); }
                po.setColor(far ? dim(OLC, 0.82f) : OLC);
                ovalO(c, fx, by - lift, 15, 8, rot, far ? c2D : c2);
                po.setColor(OLC);
            }
        }
        int m = currentMood();
        c.save();
        c.translate(0, -up + sink);
        c.rotate(lean, 112, 140);
        c.rotate(head * 0.4f, 112, 180);
        sideTail(c, egg ? 8 : 2, egg ? 20 : 14);
        // 后面的角 / 触角 / 鳍
        if (egg && ears == EAR_HORNS) {
            fillO(c, P_M2S_HORN1, accent, OW);
            fillO(c, P_M2S_HORN2, accent, OW);
        } else if (!egg && ears == EAR_ANTENNA) {
            c.save();
            c.rotate(earA * 2.5f + (float) Math.sin(t * 2) * 4 - run * 14, 120, 72);
            limbQ(c, 120, 72, 124, 56, 132, 46, 5, 11, c2);
            circleO(c, 134, 40, 9, accent);
            c.restore();
        } else if (ears != EAR_NONE) {
            c.save();
            if (egg) c.translate(-30, 5);
            else c.translate(-32, 7);
            sideEarsBack(c, earA * 2);
            sideEarsMid(c, earA * 2);
            c.restore();
        }
        if (!wings) {
            c.save();
            c.rotate(-aL * 20 + run * 12, egg ? 64 : 66, egg ? 148 : 114);
            fillO(c, egg ? P_M2S_FIN : P_M1S_FIN, c2, OW);
            c.restore();
        }
        if (egg) {
            fillP(c, P_M2S, body);
            ps.setShader(SH_M2S);
            c.drawPath(P_M2S, ps);
            c.drawPath(P_M2S, po);
            fillP(c, P_M2S_BELLY, belly);
            sideCyclopsEye(c, 140, 110, 1, m);
            ovalF(c, 132, 136, 8, 4.4f, BLUSH);
            blobMouthS(c, 138, 148, 164, 144, m, true);
        } else {
            shadeOval(c, 112, 126, 56, 56, body, SH_M1S);
            fillP(c, P_M1S_BELLY, belly);
            if (snout) {
                ovalF(c, 160, 128, 12, 9, belly);
                ovalF(c, 168, 123, 3.6f, 2.8f, noseColor());
            }
            if (beak) sideBeak(c, 164, 118, 0.9f, m);
            else blobMouthS(c, 148, 136, 170, 132, m, false);
            ovalF(c, 136, 134, 8, 4.4f, BLUSH);
            sideEye(c, 146, 112, 1.1f, m);
            if (whiskers) {
                fineLine(1.7f);
                c.drawLine(160, 126, 182, 120, pl);
                c.drawLine(161, 129, 182, 131, pl);
            }
        }
        if (wings) sideWing(c, 106, 132, 1);
        c.restore();
    }

    /** 团子侧面的嘴：从 (x0,y0) 到 (x1,y1) 的弧。 */
    private void blobMouthS(Canvas c, float x0, float y0, float x1, float y1, int m, boolean fangs) {
        float mx = (x0 + x1) / 2;
        switch (m) {
            case Toon.JOY:
            case Toon.EXCITED:
                path.reset();
                path.moveTo(x0, y0 - 2); path.quadTo(mx, y0 + 20, x1, y1 - 2); path.close();
                mouthFill(c, path, 2.3f);
                ovalF(c, mx, y0 + 8, 5, 3, TONGUE);
                break;
            case Toon.GLUM:
                path.reset();
                path.moveTo(x0 + 2, y0 + 6); path.quadTo(mx, y0 - 2, x1 - 2, y1 + 6);
                fineLine(2.3f);
                c.drawPath(path, pl);
                break;
            case Toon.WOW:
            case Toon.OUCH:
            case Toon.DOZE: {
                float r = m == Toon.DOZE ? 3 : 5;
                ovalF(c, mx, y0 + 3, r, r * 1.3f, MOUTH);
                fineLine(2.3f);
                rf.set(mx - r, y0 + 3 - r * 1.3f, mx + r, y0 + 3 + r * 1.3f);
                c.drawOval(rf, pl);
                break;
            }
            default:
                path.reset();
                path.moveTo(x0, y0); path.quadTo(mx, y0 + 8, x1, y1);
                fineLine(2.3f);
                c.drawPath(path, pl);
                if (fangs) fang(c, mx - 5, y0 + 3, mx - 3, y0 + 10, mx + 1, y0 + 4);
        }
    }

    private void sideCyclopsEye(Canvas c, float x, float y, float s, int m) {
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        switch (m) {
            case Toon.JOY:
                path.reset();
                path.moveTo(-16, 6); path.quadTo(2, -16, 18, 6);
                fineLine(4.4f);
                c.drawPath(path, pl);
                break;
            case Toon.DOZE:
                path.reset();
                path.moveTo(-16, 0); path.quadTo(2, 12, 18, 0);
                fineLine(4);
                c.drawPath(path, pl);
                break;
            default: {
                boolean glum = m == Toon.GLUM;
                if (!glum && m != Toon.WOW && blink < 0.3f) {
                    path.reset();
                    path.moveTo(-16, 0); path.quadTo(2, 9, 18, 0);
                    fineLine(3.6f);
                    c.drawPath(path, pl);
                    break;
                }
                circleO(c, 0, 0, 20, Color.WHITE);
                float ix = 6, iy = glum ? 6 : 2;
                circleF(c, ix, iy, m == Toon.WOW ? 9 : 12, c2);
                circleF(c, ix + 2, iy, m == Toon.WOW ? 4.5f : 7.4f, eyeColor);
                circleF(c, ix - 1, iy - 5, 3.6f, Color.WHITE);
                if (m == Toon.OUCH) {
                    fineLine(3.4f);
                    c.drawLine(-2, -8, 14, 8, pl);
                    c.drawLine(14, -8, -2, 8, pl);
                }
                float lid = glum ? 0.42f : (m == Toon.WOW ? 0 : 1 - blink);
                if (lid > 0.02f) {
                    float hgt = 40 * Math.min(1, lid);
                    float th = (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (20 - hgt) / 20f))));
                    rf.set(-20, -20, 20, 20);
                    pf.setColor(tc(body));
                    c.drawArc(rf, 270 - th, 2 * th, false, pf);
                    c.drawArc(rf, 270 - th, 2 * th, false, po);
                }
            }
        }
        c.restore();
    }

    // ---------- 青蛙：蹲着 ↔ 蹬腿跳 ----------
    private void sideFrog(Canvas c) {
        float e = hopExt(), h = hopLift(14, 26);
        int m = currentMood();
        int olD = dim(OLC, 0.82f);
        c.save();
        c.translate(0, -h);
        if (legs > 0) {
            // 远侧后腿（伸直时才看得见）+ 远侧前臂
            if (e > 0.05f) {
                frogLegS(c, e, bodyD, olD, true);
            }
            if (e > 0.05f) {
                float k = e;
                limb(c, lerp(150, 160, k), lerp(160, 126, k), lerp(150, 176, k), lerp(160, 122, k), lerp(152, 192, k), lerp(170, 118, k), 9, 16, bodyD, olD);
                po.setColor(olD);
                ovalO(c, lerp(152, 198, k), lerp(170, 117, k), 9, 4.6f, 0, bodyD);
                po.setColor(OLC);
            }
            // 蹲着时的后脚 + 大腿
            if (e < 0.95f) {
                float k = 1 - e;
                c.save();
                c.translate(0, (1 - k) * -20);
                ovalO(c, 66, 184, 26 * (0.6f + 0.4f * k), 8, 0, body);
                ovalO(c, 84, 158, 28, 22, 0, body);
                c.restore();
            }
        }
        c.save();
        c.translate(8 * e, -30 * e);
        c.rotate(-20 * e + head * 0.3f, 112, 150);
        sideTail(c, 2, 26);
        shadeOval(c, 112, 150, 58, 36, body, SH_SFROG);
        fillP(c, P_SFROG_BELLY, belly);
        if (ears == EAR_FROG) {
            circleO(c, 146, 118, 18, body);
            circleF(c, 150, 118, 11.5f, Color.WHITE);
            bubbleEye(c, 150, 118, 1, m, 1);
        } else {
            c.save();
            c.translate(-12, 50);
            sideEarsBack(c, earA * 2);
            sideEarsMid(c, earA * 2);
            c.restore();
            sideEye(c, 152, 118, 1.1f, m);
        }
        ovalF(c, 146, 146, 8, 4.4f, BLUSH);
        // 大嘴
        if (m == Toon.JOY || m == Toon.EXCITED) {
            path.reset();
            path.moveTo(149, 148); path.quadTo(172, 166, 179, 139); path.quadTo(168, 151, 149, 148); path.close();
            mouthFill(c, path, 2.3f);
        } else if (m == Toon.WOW || m == Toon.OUCH) {
            ovalF(c, 170, 148, 4.5f, 5.5f, MOUTH);
        } else {
            path.reset();
            if (m == Toon.GLUM) { path.moveTo(152, 152); path.quadTo(166, 146, 178, 150); }
            else { path.moveTo(150, 150); path.quadTo(172, 154, 178, 140); }
            fineLine(2.3f);
            c.drawPath(path, pl);
        }
        pf.setColor(Toon.dark(body, 0.45f));
        c.drawCircle(174, 128, 1.6f, pf);
        c.restore();
        if (legs > 0) {
            // 近侧后腿
            if (e > 0.05f) frogLegS(c, e, body, OLC, false);
            // 近侧前臂
            float k = e;
            limb(c, lerp(130, 164, k), lerp(170, 132, k), lerp(146, 180, k), lerp(180, 130, k), lerp(158, 196, k), lerp(188, 128, k), 9, 15, body, OLC);
            ovalO(c, lerp(164, 202, k), lerp(190, 127, k), lerp(12, 10, k), lerp(5.5f, 5, k), 0, body);
            if (e > 0.6f) {
                pl.setColor(Color.argb((int) (115 * (e - 0.6f) / 0.4f), 0x4A, 0x2F, 0x2B));
                pl.setStrokeWidth(2.4f);
                path.reset();
                path.moveTo(30, 150); path.quadTo(20, 156, 18, 166);
                path.moveTo(44, 140); path.quadTo(32, 144, 28, 152);
                c.drawPath(path, pl);
            }
        }
        c.restore();
    }

    private void frogLegS(Canvas c, float e, int col, int ol, boolean far) {
        float hx = far ? 74 : 84, hy = far ? 150 : 140;
        float kx = far ? 40 : 48, ky = far ? 176 : 170, ax = far ? 14 : 22, ay = far ? 186 : 182;
        // 从蹲姿（腿收在大腿下）伸到蹬直
        kx = lerp(96, kx, e); ky = lerp(178, ky, e); ax = lerp(70, ax, e); ay = lerp(186, ay, e);
        hy = lerp(158, hy, e);
        path.reset();
        path.moveTo(hx, hy); path.lineTo(kx, ky); path.lineTo(ax, ay);
        strokePath(c, path, far ? 12 : 14, far ? 19 : 21, col, ol);
        po.setColor(ol);
        ovalO(c, ax - (far ? 4 : 6), ay + 2, far ? 15 : 17, far ? 5.5f : 6, far ? -14 : -16, col);
        if (!far) {
            float k = e;
            ovalO(c, 84, lerp(158, 138, k), lerp(28, 24, k), lerp(22, 17, k), -30 * k, col);
        }
        po.setColor(OLC);
    }

    // =====================================================================
    //  小工具（都不 new 东西）
    // =====================================================================

    private void syncColors() {
        if (body == lastBody && inner == lastInner && accent == lastAccent && belly == lastBelly) return;
        lastBody = body; lastInner = inner; lastAccent = accent; lastBelly = belly;
        c2 = deep(body);
        bodyD = dim(body, 0.82f);
        c2D = dim(c2, 0.82f);
        innerD = dim(inner, 0.82f);
        accentD = dim(accent, 0.82f);
        bellyD = dim(belly, 0.82f);
    }

    /** 闪白：受伤时所有填色往白色靠。 */
    private int tc(int col) {
        if (flashK <= 0) return col;
        int a = Color.alpha(col);
        return Color.argb(a, (int) (Color.red(col) + (255 - Color.red(col)) * flashK),
                (int) (Color.green(col) + (255 - Color.green(col)) * flashK), (int) (Color.blue(col) + (255 - Color.blue(col)) * flashK));
    }

    private static int dim(int c, float k) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) * k), (int) (Color.green(c) * k), (int) (Color.blue(c) * k));
    }

    private static float lum(int c) {
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
    }

    private static float sat(int c) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        return mx == 0 ? 0 : (mx - mn) / (float) mx;
    }

    /** 第二色（设定集里的 c2）：同色相，更深一点、更饱和一点，黄橙色往暖处偏。 */
    private static int deep(int col) {
        float r = Color.red(col) / 255f, g = Color.green(col) / 255f, b = Color.blue(col) / 255f;
        float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn;
        float h = 0;
        if (d > 1e-4f) {
            if (mx == r) h = 60 * (((g - b) / d) % 6);
            else if (mx == g) h = 60 * ((b - r) / d + 2);
            else h = 60 * ((r - g) / d + 4);
        }
        if (h < 0) h += 360;
        float s = mx == 0 ? 0 : d / mx, v = mx;
        if (s < 0.08f) { // 白 / 灰：偏一点淡紫灰
            v *= 0.88f;
            return Color.rgb((int) (v * 236), (int) (v * 231), (int) (v * 248));
        }
        float vk = 0.84f;
        if (h > 38 && h < 70) { h -= 9; vk = 1; }          // 黄：更橙，不变暗（小鸡 FFD95A → FFB23D）
        else if (h > 15 && h <= 38) { h -= 6; vk = 0.91f; } // 橙（猫 FFB347 → E8892F）
        s = Math.min(1, s * 1.1f + 0.05f);
        v *= vk;
        float cc = v * s, x = cc * (1 - Math.abs((h / 60f) % 2 - 1)), m = v - cc;
        float rr, gg, bb;
        if (h < 60) { rr = cc; gg = x; bb = 0; }
        else if (h < 120) { rr = x; gg = cc; bb = 0; }
        else if (h < 180) { rr = 0; gg = cc; bb = x; }
        else if (h < 240) { rr = 0; gg = x; bb = cc; }
        else if (h < 300) { rr = x; gg = 0; bb = cc; }
        else { rr = cc; gg = 0; bb = x; }
        return Color.rgb((int) ((rr + m) * 255), (int) ((gg + m) * 255), (int) ((bb + m) * 255));
    }

    private static float lerp(float a, float b, float k) { return a + (b - a) * k; }

    private void fineLine(float w) {
        pl.setColor(OLC);
        pl.setStrokeWidth(w);
    }

    private void fillP(Canvas c, Path p, int col) {
        pf.setColor(tc(col));
        c.drawPath(p, pf);
    }

    private void fillO(Canvas c, Path p, int col, float w) {
        pf.setColor(tc(col));
        c.drawPath(p, pf);
        po.setStrokeWidth(w);
        c.drawPath(p, po);
        po.setStrokeWidth(OW);
    }

    private void mouthFill(Canvas c, Path p, float w) {
        pf.setColor(MOUTH);
        c.drawPath(p, pf);
        fineLine(w);
        c.drawPath(p, pl);
    }

    private void shadeOval(Canvas c, float cx, float cy, float rx, float ry, int col, Shader sh) {
        rf.set(cx - rx, cy - ry, cx + rx, cy + ry);
        pf.setColor(tc(col));
        c.drawOval(rf, pf);
        ps.setShader(sh);
        c.drawOval(rf, ps);
        c.drawOval(rf, po);
    }

    private void ovalF(Canvas c, float cx, float cy, float rx, float ry, int col) {
        rf.set(cx - rx, cy - ry, cx + rx, cy + ry);
        pf.setColor(tc(col));
        c.drawOval(rf, pf);
    }

    private void ovalF(Canvas c, float cx, float cy, float rx, float ry, float rot, int col) {
        c.save();
        c.rotate(rot, cx, cy);
        ovalF(c, cx, cy, rx, ry, col);
        c.restore();
    }

    private void ovalO(Canvas c, float cx, float cy, float rx, float ry, float rot, int col) {
        if (rot != 0) { c.save(); c.rotate(rot, cx, cy); }
        rf.set(cx - rx, cy - ry, cx + rx, cy + ry);
        pf.setColor(tc(col));
        c.drawOval(rf, pf);
        c.drawOval(rf, po);
        if (rot != 0) c.restore();
    }

    private void circleO(Canvas c, float x, float y, float r, int col) {
        pf.setColor(tc(col));
        c.drawCircle(x, y, r, pf);
        c.drawCircle(x, y, r, po);
    }

    private void circleF(Canvas c, float x, float y, float r, int col) {
        pf.setColor(tc(col));
        c.drawCircle(x, y, r, pf);
    }

    /** 二次曲线粗线（腿、胳膊、尾巴）：先画深色粗线当描边，再画细一点的颜色线。 */
    private void limb(Canvas c, float x0, float y0, float cx, float cy, float x1, float y1, float w, float wo, int col, int ol) {
        path.reset();
        path.moveTo(x0, y0);
        path.quadTo(cx, cy, x1, y1);
        strokePath(c, path, w, wo, col, ol);
    }

    private void limbQ(Canvas c, float x0, float y0, float cx, float cy, float x1, float y1, float w, float wo, int col) {
        limb(c, x0, y0, cx, cy, x1, y1, w, wo, col, OLC);
    }

    private void strokePath(Canvas c, Path p, float w, float wo, int col, int ol) {
        pl.setColor(ol);
        pl.setStrokeWidth(wo);
        c.drawPath(p, pl);
        pl.setColor(tc(col));
        pl.setStrokeWidth(w);
        c.drawPath(p, pl);
    }

    private void strokeP(Canvas c, Path p, float w, float wo, int col) { strokePath(c, p, w, wo, col, OLC); }

    private void highlight(Canvas c, Path p) {
        pl.setColor(0xB3FFFFFF);
        pl.setStrokeWidth(2.4f);
        c.drawPath(p, pl);
    }

    private void highlightCol(Canvas c, Path p, int col) {
        pl.setColor(tc(col));
        pl.setStrokeWidth(2.3f);
        c.drawPath(p, pl);
    }

    /** 弯弯眼：up=true 是笑眼 ∩，false 是闭眼 ∪。 */
    private void arcStroke(Canvas c, float x, float y, float r, float w, boolean up) {
        path.reset();
        if (up) { path.moveTo(x - r, y + r * 0.38f); path.quadTo(x, y - r * 1.08f, x + r, y + r * 0.38f); }
        else { path.moveTo(x - r, y - r * 0.2f); path.quadTo(x, y + r * 0.9f, x + r, y - r * 0.2f); }
        fineLine(w);
        c.drawPath(path, pl);
    }

    private void tear(Canvas c, float x, float y, float s) {
        path.reset();
        path.moveTo(x, y); path.quadTo(x - 5 * s, y + 8 * s, x, y + 13 * s); path.quadTo(x + 5 * s, y + 8 * s, x, y);
        path.close();
        pf.setColor(TEAR);
        c.drawPath(path, pf);
        pl.setColor(TEAR_OL);
        pl.setStrokeWidth(1.3f);
        c.drawPath(path, pl);
    }

    // =====================================================================
    //  常量形状（设计稿里的 SVG 路径，类加载时解析一次）
    // =====================================================================

    private static final Path P_NOSE = svg("M94 97 Q100 93 106 97 Q104 103 100 104 Q96 103 94 97Z");
    private static final Path P_EAR_CAT = svg("M66 82 L61 46 Q80 50 93 66Z");
    private static final Path P_EAR_CAT_IN = svg("M69 76 L67 56 Q76 58 84 66Z");
    private static final Path P_EAR_FOX = svg("M64 82 L56 38 Q80 44 94 64Z");
    private static final Path P_EAR_FOX_IN = svg("M67 74 L63 52 Q75 56 84 64Z");
    private static final Path P_EAR_DOG = svg("M64 72 Q44 82 50 114 Q68 116 74 90Z");
    private static final Path P_DOG_HI = svg("M92 62 Q100 58 108 62");
    private static final Path P_FOX_MASK = svg("M62 94 Q78 108 100 100 Q122 108 138 94 Q134 122 100 124 Q66 122 62 94Z");
    private static final Path P_HORN = svg("M72 67 L66 41 L90 59Z");
    private static final Path P_TUFT = svg("M90 63 Q84 45 96 53 Q98 37 104 53 Q116 43 110 63Z");
    private static final Path P_TAILF_CAT = svg("M126 164 Q162 164 158 128 Q156 114 144 118");
    private static final Path P_TAILF_DOG = svg("M128 164 Q156 152 152 126");
    private static final Path P_TAILF_FOX = svg("M126 172 Q172 178 176 134 Q174 114 152 112 Q160 134 140 150Z");
    private static final Path P_TAILF_FOX_TIP = svg("M174 128 Q170 114 152 112 Q162 124 166 140Z");
    private static final Path P_TAILF_MOUSE = svg("M130 174 Q166 184 168 156 Q170 144 160 140");
    private static final Path P_WING_F = svg("M50 118 Q34 134 48 154 Q64 150 66 128Z");
    private static final Path P_FIN_BALL = svg("M48 112 Q28 102 32 128 Q38 134 50 130Z");
    private static final Path P_FIN_EGG = svg("M56 142 Q42 150 48 164 Q58 162 60 150Z");
    private static final Path P_EGG = svg("M54 140 Q52 72 100 68 Q148 72 146 140 Q146 188 100 188 Q54 188 54 140Z");
    // 侧面
    private static final Path P_SBODY = svg("M52 128 Q50 94 96 90 Q146 88 150 126 Q150 156 100 158 Q54 160 52 128Z");
    private static final Path P_SBELLY = svg("M72 142 Q100 160 134 144 Q128 152 100 154 Q78 154 72 142Z");
    private static final Path P_SE_CAT_FAR = svg("M150 70 L162 40 Q176 48 178 68Z");
    private static final Path P_SE_CAT = svg("M136 72 L132 40 Q150 44 160 62Z");
    private static final Path P_SE_CAT_IN = svg("M139 66 L138 50 Q146 52 152 60Z");
    private static final Path P_SE_FOX_FAR = svg("M152 68 L160 36 Q176 46 178 66Z");
    private static final Path P_SE_FOX = svg("M138 72 L132 36 Q152 42 160 62Z");
    private static final Path P_SE_FOX_IN = svg("M141 66 L138 48 Q148 52 153 60Z");
    private static final Path P_SE_DOG = svg("M140 72 Q124 84 134 114 Q152 112 158 86Z");
    private static final Path P_FOX_SNOUT = svg("M170 80 Q196 88 212 100 Q214 108 204 110 L170 114Z");
    private static final Path P_FOX_JAW = svg("M168 104 Q196 106 208 108 Q198 116 170 116Z");
    private static final Path P_SHORN_FAR = svg("M158 68 L168 42 L178 70Z");
    private static final Path P_SHORN = svg("M138 74 L134 48 L158 66Z");
    private static final Path P_STUFT = svg("M136 58 Q128 40 140 48 Q142 32 148 48 Q160 40 152 60Z");
    private static final Path P_TAILS_CAT = svg("M56 124 Q16 120 20 80 Q24 62 40 68");
    private static final Path P_TAILS_DOG = svg("M56 114 Q26 108 28 76");
    private static final Path P_TAILS_FOX = svg("M58 126 Q14 136 6 92 Q10 66 36 66 Q30 90 62 108Z");
    private static final Path P_TAILS_FOX_TIP = svg("M6 92 Q10 66 36 66 Q26 78 20 98Z");
    private static final Path P_TAILS_MOUSE = svg("M56 130 Q20 138 14 112 Q10 98 24 92");
    private static final Path P_RAB_TAIL_HI = svg("M44 118 Q47 114 52 114");
    private static final Path P_RB = svg("M54 142 Q48 104 88 94 Q122 86 140 108 Q152 128 142 150 Q128 164 96 164 Q62 164 54 142Z");
    private static final Path P_RB_BELLY = svg("M100 162 Q130 162 142 146 Q134 158 112 162Z");
    private static final Path P_RB_THIGH_HI = svg("M62 140 Q68 130 80 128");
    private static final Path P_SWING = svg("M84 124 Q62 140 78 164 Q102 162 108 140Z");
    private static final Path P_SCHICK_BELLY = svg("M80 166 Q110 184 146 158 Q136 176 110 178 Q88 178 80 166Z");
    private static final Path P_SFROG_BELLY = svg("M90 164 Q124 178 164 156 Q150 176 120 180 Q96 178 90 164Z");
    private static final Path P_M1S_BELLY = svg("M96 152 Q128 172 160 140 Q150 168 124 174 Q100 172 96 152Z");
    private static final Path P_M1S_FIN = svg("M64 106 Q44 98 48 122 Q54 128 66 124Z");
    private static final Path P_M2S = svg("M64 142 Q60 74 114 68 Q168 74 164 142 Q164 190 114 190 Q66 190 64 142Z");
    private static final Path P_M2S_BELLY = svg("M98 158 Q124 176 158 148 Q150 178 124 182 Q102 180 98 158Z");
    private static final Path P_M2S_HORN1 = svg("M96 76 L88 50 L112 70Z");
    private static final Path P_M2S_HORN2 = svg("M130 74 L134 50 L148 76Z");
    private static final Path P_M2S_FIN = svg("M62 144 Q46 152 54 166 Q64 164 66 152Z");

    // 左上光源的径向暗角（#5A2E1A，边缘 17% 不透明），按每个形状的外接框摆好
    private static final Shader SH_BODY = shade(67, 114, 133, 186);
    private static final Shader SH_HEAD = shade(60, 59, 140, 125);
    private static final Shader SH_CHICK = shade(48, 70, 152, 178);
    private static final Shader SH_FROG = shade(48, 104, 152, 188);
    private static final Shader SH_BALL = shade(44, 72, 156, 184);
    private static final Shader SH_EGG = shade(54, 68, 146, 188);
    private static final Shader SH_SBODY = shade(51, 89, 150, 159);
    private static final Shader SH_SHEAD = shade(125, 63, 191, 121);
    private static final Shader SH_SCHICK = shade(54, 96, 154, 180);
    private static final Shader SH_SCHICKH = shade(112, 54, 172, 114);
    private static final Shader SH_SFROG = shade(54, 114, 170, 186);
    private static final Shader SH_M1S = shade(56, 70, 168, 182);
    private static final Shader SH_M2S = shade(63, 68, 165, 190);
    private static final Shader SH_RB = shade(51, 90, 148, 164);
    private static final Shader SH_THIGH = shade(53, 125, 111, 179);

    private static Shader shade(float l, float tp, float r, float b) {
        float w = r - l, h = b - tp, cx = l + 0.32f * w, cy = tp + 0.26f * h;
        RadialGradient g = new RadialGradient(cx, cy, 0.88f * w, new int[]{0x005A2E1A, 0x005A2E1A, 0x2B5A2E1A},
                new float[]{0, 0.52f, 1}, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(1, h / w, cx, cy);
        g.setLocalMatrix(m);
        return g;
    }

    /** 只认绝对坐标的 M L Q C Z（设计稿里就这几种）。 */
    private static Path svg(String d) {
        Path p = new Path();
        int n = d.length(), i = 0;
        char cmd = 'M';
        float[] v = new float[6];
        while (i < n) {
            char ch = d.charAt(i);
            if (ch == ' ' || ch == ',') { i++; continue; }
            if (Character.isLetter(ch)) {
                cmd = ch;
                i++;
                if (cmd == 'Z' || cmd == 'z') p.close();
                continue;
            }
            int cnt = cmd == 'Q' ? 4 : cmd == 'C' ? 6 : 2;
            for (int k = 0; k < cnt; k++) {
                while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',')) i++;
                int s = i;
                while (i < n && (Character.isDigit(d.charAt(i)) || d.charAt(i) == '.' || d.charAt(i) == '-')) i++;
                v[k] = Float.parseFloat(d.substring(s, i));
            }
            switch (cmd) {
                case 'M': p.moveTo(v[0], v[1]); cmd = 'L'; break;
                case 'L': p.lineTo(v[0], v[1]); break;
                case 'Q': p.quadTo(v[0], v[1], v[2], v[3]); break;
                case 'C': p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]); break;
                default:
            }
        }
        return p;
    }
}
