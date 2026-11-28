package com.jack.tvbilliards;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 共享角色库：Q 版小人（由 common/Toon.java.tmpl 生成，别手改；改模板后跑 sh common/sync-kit.sh）。
 *
 * 用法：
 *   Toon kid = new Toon();                 // 默认短发男孩，可改 skin/hair/shirt/... 后调 rebuild()
 *   kid.pose = Toon.RUN; kid.face = -1;    // 动作、朝向（1 右 / -1 左：眼神和身体倾斜跟着变，带缓动）
 *   kid.update(dt);                        // 每帧推进（关节缓动、眨眼、呼吸、挤压回弹）
 *   kid.draw(canvas, footX, footY, heightPx);   // 屏幕像素：脚底中心 + 整个人的高度
 *   kid.land(1); kid.jump(1); kid.hurt();  // 落地压扁 / 起跳拉长 / 受伤闪一下
 *
 * 画法：正面站姿，左右对称（脸、刘海、耳朵都摆正），两只胳膊长在身体两侧、画在身体后面，
 * 只有手伸到胸前时才画在前面。本地单位里脚底在 (0,0)，头顶约在 -200。
 */
final class Toon {
    // ---- 动作 ----
    static final int IDLE = 0, WALK = 1, RUN = 2, JUMP = 3, FALL = 4, HAPPY = 5, SAD = 6, HURT = 7,
            WAVE = 8, SIT = 9, THINK = 10, SLEEP = 11;
    // ---- 表情（mood = MOOD_AUTO 时按动作自动选）----
    static final int MOOD_AUTO = -1, CALM = 0, JOY = 1, EXCITED = 2, GLUM = 3, OUCH = 4, WOW = 5,
            HMM = 6, DOZE = 7, BRAVE = 8;
    // ---- 发型 / 帽子 ----
    static final int HAIR_SHORT = 0, HAIR_BOB = 1, HAIR_PIGTAIL = 2, HAIR_SPIKY = 3, HAIR_BUN = 4, HAIR_NONE = 5;
    static final int HAT_NONE = 0, HAT_CAP = 1, HAT_HELMET = 2, HAT_BEANIE = 3, HAT_CROWN = 4, HAT_CHEF = 5;

    static final int OUTLINE = 0xFF3B2A2F;
    static final float OL = 4.5f;

    /** 手里拿的东西：在手的位置画，+x 方向就是手臂伸出去的方向。 */
    interface Hand { void draw(Canvas c, Paint p); }

    // ---- 外观（改完调 rebuild()）----
    int skin = 0xFFFFDDC1, hair = 0xFF5D4037, shirt = 0xFF42A5F5, pants = 0xFF3F51B5, shoes = 0xFFFF7043;
    int hatColor = 0xFFE53935, eyeColor = 0xFF2B1D24;
    int hairStyle = HAIR_SHORT, hat = HAT_NONE;
    boolean skirt, shorts;

    // ---- 状态 ----
    int pose = IDLE;
    int mood = MOOD_AUTO;
    float face = 1;          // 1 朝右，-1 朝左
    float walkSpeed = 1;     // 走/跑动画快慢倍数
    boolean lookFront;       // 眼睛看镜头（不往朝向那边瞟）
    boolean holding;         // 朝向那一侧的手按 aim 角度伸直（拿枪、拿棒子）
    float aim;               // 度，0 = 水平向外，正数向上
    Hand hand;               // 朝向那一侧手里画的东西，可为 null
    boolean shadow = true;
    float alpha = 1;

    // ---- 内部 ----
    // F = 朝向那一侧的手/腿，O = 另一侧
    private static final int TILT = 0, HEAD = 1, AO = 2, EO = 3, AF = 4, EF = 5, LO = 6, LF = 7, SPREAD = 8, BOB = 9, N = 10;
    private final float[] cur = new float[N], tgt = new float[N];
    private float t, phase, faceShown = 1, glance = 1, sq, sqV, blinkT = 2, blink = 1, flash;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();
    private final Shader shHead, shBody, shLimb, shFoot;
    private int skinB, hairD;

    // 身体尺寸（本地单位）
    private static final float HIP_Y = -54, LEG = 48, SHOULDER_X = 24, SHOULDER_Y = -100, UA = 22, FA = 20;
    private static final float HCY = -150, HRX = 48, HRY = 45;

    Toon() {
        ol.setColor(OUTLINE);
        ol.setStyle(Paint.Style.FILL_AND_STROKE);
        ol.setStrokeWidth(OL * 2);
        ol.setStrokeJoin(Paint.Join.ROUND);
        ol.setStrokeCap(Paint.Cap.ROUND);
        int[] g = {Color.argb(80, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 40, 20, 40), Color.argb(55, 40, 20, 40)};
        float[] gp = {0, 0.38f, 0.62f, 1};
        shHead = new LinearGradient(0, HCY - HRY, 0, HCY + HRY, g, gp, Shader.TileMode.CLAMP);
        shBody = new LinearGradient(0, -108, 0, -46, g, gp, Shader.TileMode.CLAMP);
        shLimb = new LinearGradient(-9, 0, 9, 0, g, gp, Shader.TileMode.CLAMP);
        shFoot = new LinearGradient(0, -8, 0, 8, g, gp, Shader.TileMode.CLAMP);
        rebuild();
        blinkT = 1 + (float) Math.random() * 3;
        t = (float) Math.random() * 10;
    }

    /** 改完颜色/发型后调用。 */
    void rebuild() {
        skinB = dark(skin, 0.9f);
        hairD = dark(hair, 0.82f);
    }

    static int dark(int c, float k) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) * k), (int) (Color.green(c) * k), (int) (Color.blue(c) * k));
    }

    static int light(int c, float k) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) + (255 - Color.red(c)) * k),
                (int) (Color.green(c) + (255 - Color.green(c)) * k), (int) (Color.blue(c) + (255 - Color.blue(c)) * k));
    }

    // ---- 外部触发的小动作 ----
    void land(float k) { sqV += 9 * k; }
    void jump(float k) { sqV -= 7 * k; }
    void hurt() { flash = 1; sqV += 5; }
    void poke() { sqV += 4; }
    /** 立刻转向（不播缓动）。 */
    void snapFace() { faceShown = face; glance = face; }

    int currentMood() {
        if (mood != MOOD_AUTO) return mood;
        switch (pose) {
            case JUMP: case WAVE: return EXCITED;
            case FALL: return WOW;
            case HAPPY: return JOY;
            case SAD: return GLUM;
            case HURT: return OUCH;
            case THINK: return HMM;
            case SLEEP: return DOZE;
            case RUN: return BRAVE;
            default: return CALM;
        }
    }

    void update(float dt) {
        if (dt > 0.05f) dt = 0.05f;
        t += dt;
        float rate = pose == RUN ? 14 : 8.5f;
        phase += dt * rate * Math.max(0.3f, walkSpeed);
        targets();
        float a = 1 - (float) Math.exp(-16 * dt);
        for (int i = 0; i < N; i++) cur[i] += (tgt[i] - cur[i]) * a;
        float ka = 1 - (float) Math.exp(-14 * dt);
        faceShown += (face - faceShown) * ka;
        boolean center = lookFront || pose == HAPPY || pose == WAVE || pose == SAD || pose == SLEEP || pose == SIT;
        glance += ((center ? 0 : face) - glance) * ka;
        // 挤压回弹：弹簧
        float acc = -380 * sq - 15 * sqV;
        sqV += acc * dt;
        sq += sqV * dt;
        // 眨眼
        blinkT -= dt;
        if (blinkT < 0) {
            float k = -blinkT / 0.16f;
            blink = k < 0.5f ? 1 - k * 2 : (k - 0.5f) * 2;
            if (k >= 1) { blink = 1; blinkT = 2 + (float) Math.random() * 3.5f; }
        }
        if (flash > 0) flash = Math.max(0, flash - dt * 2.5f);
    }

    /** a = 胳膊往外张开的角度（0 垂下，90 平伸，180 举过头），e = 手肘往里弯。lo/lf = 抬脚高度。 */
    private void set(float tilt, float head, float ao, float eo, float af, float ef, float lo, float lf, float spread, float bob) {
        tgt[TILT] = tilt; tgt[HEAD] = head; tgt[AO] = ao; tgt[EO] = eo; tgt[AF] = af; tgt[EF] = ef;
        tgt[LO] = lo; tgt[LF] = lf; tgt[SPREAD] = spread; tgt[BOB] = bob;
    }

    private void targets() {
        float sp = (float) Math.sin(phase);
        float br = (float) Math.sin(t * 2.4f);
        float f = face < 0 ? -1 : 1;
        switch (pose) {
            case WALK:
                set(2.5f * f, -1.5f * f, 12 + 13 * sp, 14, 12 - 13 * sp, 14,
                        Math.max(0, sp) * 15, Math.max(0, -sp) * 15, 0, -4.5f * Math.abs(sp));
                break;
            case RUN:
                set(8 * f, -3 * f, 26 + 24 * sp, 75, 26 - 24 * sp, 75,
                        Math.max(0, sp) * 26, Math.max(0, -sp) * 26, 0, 1 - 8 * Math.abs(sp));
                break;
            case JUMP:
                set(0, 0, 145, 12, 145, 12, 14, 8, 10, 0);
                break;
            case FALL: {
                float w = (float) Math.sin(t * 17) * 22;
                set(0, 3, 118 + w, 18, 118 - w, 18, 0, 0, 16, 0);
                break;
            }
            case HAPPY: {
                float h = Math.abs((float) Math.sin(t * 7));
                float w = (float) Math.sin(t * 14) * 10;
                set(0, (float) Math.sin(t * 3.5f) * 5, 152 + w, -12, 152 - w, -12, 9 * h, 9 * h, 6 * h, -16 * h);
                break;
            }
            case SAD:
                set(0, 7 + (float) Math.sin(t * 1.4f) * 1.5f, 4, 6, 4, 6, 0, 0, 0, 2.5f);
                break;
            case HURT:
                set(-10 * f, -8 * f, 70, -15, 70, -15, 0, 6, 9, 0);
                break;
            case WAVE:
                set(0, -2 + br, 8 + br * 2, 10, 145, -10 + (float) Math.sin(t * 10) * 30, 0, 0, 0, br * 1.5f);
                break;
            case SIT:
                set(0, br, 22, 45, 22, 45, 30, 30, 12, 30 + br);
                break;
            case THINK:
                set(0, -6 * f + br, 9, 10, 20, 140, 0, 0, 0, br * 1.5f);
                break;
            case SLEEP:
                set(0, 13, 4, 8, 4, 8, 0, 0, 0, 3 + (float) Math.sin(t * 1.2f) * 2.5f);
                break;
            default: // IDLE
                set(br * 0.8f, (float) Math.sin(t * 0.9f) * 2.5f, 11 + br * 2, 10, 11 + br * 2, 10, 0, 0, 0, br * 1.5f);
        }
        if (holding) { tgt[AF] = 90 + aim; tgt[EF] = 0; }
    }

    // ---- 画 ----
    void draw(Canvas c, float x, float y, float size) {
        float k = size / 200f;
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        int a255 = (int) (255 * alpha);
        if (shadow) {
            float lift = Math.max(0, -cur[BOB] - 2);
            float ss = 1 - Math.min(0.4f, lift / 60f);
            fill.setShader(null);
            fill.setColor(Color.argb((int) (46 * alpha), 30, 20, 40));
            rf.set(-38 * ss, -7 * ss, 38 * ss, 7 * ss);
            c.drawOval(rf, fill);
        }
        if (a255 < 255) c.saveLayerAlpha(-150, -260, 150, 30, a255);
        c.translate(0, cur[BOB]);
        c.scale(1 + sq * 0.4f, 1 - sq * 0.4f);
        c.rotate(cur[TILT]);

        // 朝右时右手是 F；朝左时左手是 F
        int fs = faceShown >= 0 ? 1 : -1;
        float aL = fs > 0 ? cur[AO] : cur[AF], eL = fs > 0 ? cur[EO] : cur[EF];
        float aR = fs > 0 ? cur[AF] : cur[AO], eR = fs > 0 ? cur[EF] : cur[EO];
        float lL = fs > 0 ? cur[LO] : cur[LF], lR = fs > 0 ? cur[LF] : cur[LO];
        boolean handL = fs < 0, handR = fs > 0;

        // 腿
        leg(c, -1, lL, cur[SPREAD]);
        leg(c, 1, lR, cur[SPREAD]);
        // 身体
        rrect(c, -27, -108, 27, -47, 22, shirt, shBody);
        fill.setColor(light(shirt, 0.4f));
        path.reset();
        path.moveTo(-13, -107); path.lineTo(13, -107); path.lineTo(0, -95); path.close();
        c.drawPath(path, fill);
        if (skirt) {
            path.reset();
            path.moveTo(-25, -66); path.lineTo(25, -66); path.lineTo(35, -38); path.lineTo(-35, -38); path.close();
            c.drawPath(path, ol);
            fill.setColor(pants);
            c.drawPath(path, fill);
            fill.setColor(dark(pants, 0.85f));
            rf.set(-31, -44, 31, -38);
            c.drawRect(rf, fill);
        } else {
            fill.setColor(dark(pants, 0.9f));
            rf.set(-26, -58, 26, -48);
            c.drawRect(rf, fill);
        }
        // 胳膊：长在身体两侧，盖在身体边上
        if (eL <= 100) arm(c, -1, aL, eL, handL);
        if (eR <= 100) arm(c, 1, aR, eR, handR);
        // 头
        c.save();
        c.rotate(cur[HEAD], 0, -104);
        drawHead(c);
        c.restore();
        // 手伸到下巴（想一想）时画在头前面
        if (eL > 100) arm(c, -1, aL, eL, handL);
        if (eR > 100) arm(c, 1, aR, eR, handR);

        if (flash > 0) {
            fill.setColor(Color.argb((int) (150 * flash * (0.5f + 0.5f * (float) Math.sin(t * 40))), 255, 255, 255));
            rf.set(-60, -200, 60, 4);
            c.drawRoundRect(rf, 50, 50, fill);
        }
        if (a255 < 255) c.restore();
        c.restore();
    }

    /** side = -1 左 / 1 右；在镜像后的坐标里统一按“右边”画。 */
    private void arm(Canvas c, int side, float a, float e, boolean withHand) {
        c.save();
        c.scale(side, 1);
        c.translate(SHOULDER_X, SHOULDER_Y);
        c.rotate(-a);
        c.save();
        c.translate(0, UA);
        c.rotate(e);
        rrect(c, -6.5f, -4, 6.5f, FA, 6.5f, skin, shLimb);
        circ(c, 0, FA + 1, 9, skin, null);
        if (withHand && hand != null) {
            c.save();
            c.translate(0, FA + 1);
            c.rotate(90);
            hand.draw(c, fp);
            c.restore();
        }
        c.restore();
        rrect(c, -8, -8, 8, UA + 4, 8, shirt, shLimb);
        c.restore();
    }

    private void leg(Canvas c, int side, float lift, float spread) {
        c.save();
        c.scale(side, 1);
        c.translate(11, HIP_Y);
        c.rotate(-spread);
        float len = LEG - lift;
        float knee = Math.min(len, 22);
        if (shorts || skirt) {
            rrect(c, -8, knee - 4, 8, len, 8, skin, shLimb);
            rrect(c, -10, -6, 10, knee + 2, 9, pants, shLimb);
        } else {
            rrect(c, -9.5f, -6, 9.5f, len, 9, pants, shLimb);
        }
        // 鞋：正面看是一个扁扁的圆角块，略微朝外
        rrect(c, -12, len - 8, 15, len + 7, 8, shoes, shFoot);
        c.restore();
    }

    private void drawHead(Canvas c) {
        float cy = HCY;
        if (hat == HAT_NONE || hat == HAT_CAP || hat == HAT_BEANIE) hairBack(c, cy);
        // 耳朵
        circ(c, -47, cy + 4, 10, skinB, null);
        circ(c, 47, cy + 4, 10, skinB, null);
        // 脸
        rf.set(-HRX, cy - HRY, HRX, cy + HRY);
        c.drawOval(rf, ol);
        fill.setColor(skin);
        c.drawOval(rf, fill);
        shade.setShader(shHead);
        c.drawOval(rf, shade);
        if (hat == HAT_NONE) hairFront(c, cy);
        else hatDraw(c, cy);
        // 五官：整体随朝向轻轻偏一点（≤3），眼珠再多看一点
        Face.draw(c, fp, rf, glance * 3, cy + 6, 46, currentMood(), blink, 1, t, eyeColor, glance);
    }

    private void hairBack(Canvas c, float cy) {
        switch (hairStyle) {
            case HAIR_BOB:
                rrect(c, -55, cy - 40, 55, cy + 42, 30, hairD, null);
                break;
            case HAIR_PIGTAIL:
                circ(c, -60, cy + 8, 17, hair, null);
                circ(c, 60, cy + 8, 17, hair, null);
                circ(c, -48, cy - 4, 6, 0xFFFF5C8A, null);
                circ(c, 48, cy - 4, 6, 0xFFFF5C8A, null);
                break;
            case HAIR_BUN:
                circ(c, 0, cy - HRY - 10, 19, hair, null);
                break;
            default:
        }
    }

    /** 刘海和头顶：先整体描边再整体填色，头发是一整块，没有里面的线。 */
    private void hairFront(Canvas c, float cy) {
        if (hairStyle == HAIR_NONE) return;
        hairShape(c, ol, cy);
        fill.setColor(hair);
        hairShape(c, fill, cy);
        fill.setColor(Color.argb(70, 255, 255, 255));
        rf.set(-24, cy - 41, 4, cy - 34);
        c.drawRoundRect(rf, 4, 4, fill);
    }

    private void hairShape(Canvas c, Paint p, float cy) {
        rf.set(-HRX - 3, cy - HRY - 4, HRX + 3, cy + HRY - 18);
        c.drawArc(rf, 180, 180, true, p);
        switch (hairStyle) {
            case HAIR_SPIKY:
                path.reset();
                path.moveTo(-46, cy - 18);
                path.lineTo(-50, cy - 50); path.lineTo(-28, cy - 46);
                path.lineTo(-20, cy - 66); path.lineTo(-6, cy - 50);
                path.lineTo(6, cy - 50); path.lineTo(20, cy - 66);
                path.lineTo(28, cy - 46); path.lineTo(50, cy - 50);
                path.lineTo(46, cy - 18);
                path.close();
                c.drawPath(path, p);
                for (int i = 0; i < 4; i++) c.drawCircle(-28.5f + i * 19, cy - 22, 12, p);
                break;
            case HAIR_BOB:
            case HAIR_PIGTAIL:
            case HAIR_BUN:
                rf.set(-44, cy - 34, 44, cy - 15);
                c.drawRoundRect(rf, 10, 10, p);
                rf.set(-51, cy - 28, -34, cy + 22);
                c.drawRoundRect(rf, 9, 9, p);
                rf.set(34, cy - 28, 51, cy + 22);
                c.drawRoundRect(rf, 9, 9, p);
                break;
            default: // 短发：一排圆刘海 + 两边鬓角
                for (int i = 0; i < 4; i++) c.drawCircle(-28.5f + i * 19, cy - 24 - (i == 1 || i == 2 ? 3 : 0), 13, p);
                rf.set(-50, cy - 28, -37, cy + 2);
                c.drawRoundRect(rf, 7, 7, p);
                rf.set(37, cy - 28, 50, cy + 2);
                c.drawRoundRect(rf, 7, 7, p);
        }
    }

    private void hatDraw(Canvas c, float cy) {
        switch (hat) {
            case HAT_CAP: {
                hairSides(c, cy);
                rf.set(-HRX - 2, cy - HRY - 6, HRX + 2, cy + HRY - 26);
                c.drawArc(rf, 180, 180, true, ol);
                fill.setColor(hatColor);
                c.drawArc(rf, 180, 180, true, fill);
                // 帽檐：正面看是一条压在额头上的弧形宽带
                rf.set(-50, cy - 26, 50, cy - 12);
                c.drawRoundRect(rf, 7, 7, ol);
                fill.setColor(dark(hatColor, 0.8f));
                c.drawRoundRect(rf, 7, 7, fill);
                circ(c, 0, cy - HRY - 5, 5, light(hatColor, 0.3f), null);
                fill.setColor(Color.argb(80, 255, 255, 255));
                rf.set(-28, cy - 42, -6, cy - 35);
                c.drawRoundRect(rf, 4, 4, fill);
                break;
            }
            case HAT_HELMET: {
                // 头盔：头顶一个大圆顶 + 两边护耳，脸露在下面
                for (int pass = 0; pass < 2; pass++) {
                    Paint p = pass == 0 ? ol : fill;
                    if (pass == 1) fill.setColor(hatColor);
                    rf.set(-HRX - 7, cy - HRY - 9, HRX + 7, cy + HRY - 10);
                    c.drawArc(rf, 180, 180, true, p);
                    rf.set(-HRX - 7, cy - 24, -HRX + 9, cy + 14);
                    c.drawRoundRect(rf, 8, 8, p);
                    rf.set(HRX - 9, cy - 24, HRX + 7, cy + 14);
                    c.drawRoundRect(rf, 8, 8, p);
                }
                fill.setColor(light(hatColor, 0.45f));
                rf.set(-HRX - 4, cy - 22, HRX + 4, cy - 13);
                c.drawRoundRect(rf, 4, 4, fill);
                fill.setColor(Color.argb(110, 255, 255, 255));
                rf.set(-32, cy - 46, -8, cy - 38);
                c.drawRoundRect(rf, 4, 4, fill);
                break;
            }
            case HAT_BEANIE: {
                hairSides(c, cy);
                rf.set(-HRX - 2, cy - HRY - 12, HRX + 2, cy + HRY - 22);
                c.drawArc(rf, 180, 180, true, ol);
                fill.setColor(hatColor);
                c.drawArc(rf, 180, 180, true, fill);
                rrect(c, -HRX - 3, cy - 30, HRX + 3, cy - 16, 7, light(hatColor, 0.3f), null);
                circ(c, 0, cy - HRY - 14, 11, Color.WHITE, null);
                break;
            }
            case HAT_CROWN: {
                hairFront(c, cy);
                path.reset();
                float by = cy - HRY + 6;
                path.moveTo(-28, by);
                path.lineTo(-32, by - 30); path.lineTo(-14, by - 16);
                path.lineTo(0, by - 36); path.lineTo(14, by - 16);
                path.lineTo(32, by - 30); path.lineTo(28, by);
                path.close();
                c.drawPath(path, ol);
                fill.setColor(0xFFFFCA28);
                c.drawPath(path, fill);
                circ(c, 0, by - 10, 5, 0xFFE91E63, null);
                break;
            }
            case HAT_CHEF: {
                hairSides(c, cy);
                for (int pass = 0; pass < 2; pass++) {
                    Paint p = pass == 0 ? ol : fill;
                    if (pass == 1) fill.setColor(Color.WHITE);
                    c.drawCircle(-22, cy - HRY - 18, 22, p);
                    c.drawCircle(22, cy - HRY - 18, 22, p);
                    c.drawCircle(0, cy - HRY - 30, 26, p);
                    rf.set(-42, cy - HRY - 14, 42, cy - 22);
                    c.drawRoundRect(rf, 8, 8, p);
                }
                break;
            }
            default:
        }
    }

    private void hairSides(Canvas c, float cy) {
        if (hairStyle == HAIR_NONE) return;
        for (int pass = 0; pass < 2; pass++) {
            Paint p = pass == 0 ? ol : fill;
            if (pass == 1) fill.setColor(hair);
            rf.set(-50, cy - 24, -37, cy + 4);
            c.drawRoundRect(rf, 7, 7, p);
            rf.set(37, cy - 24, 50, cy + 4);
            c.drawRoundRect(rf, 7, 7, p);
        }
    }

    // ---- 形状小工具：先描边再填色，可选再叠一层明暗 ----
    private void rrect(Canvas c, float l, float tp, float r, float b, float rad, int color, Shader sh) {
        rf.set(l, tp, r, b);
        c.drawRoundRect(rf, rad, rad, ol);
        fill.setColor(color);
        c.drawRoundRect(rf, rad, rad, fill);
        if (sh != null) { shade.setShader(sh); c.drawRoundRect(rf, rad, rad, shade); }
    }

    private void circ(Canvas c, float x, float y, float r, int color, Shader sh) {
        c.drawCircle(x, y, r, ol);
        fill.setColor(color);
        c.drawCircle(x, y, r, fill);
        if (sh != null) { shade.setShader(sh); c.drawCircle(x, y, r, shade); }
    }

    /** 五官：小人和小动物共用。 */
    static final class Face {
        private Face() { }

        /**
         * @param cx,cy 脸中心（两眼中间稍下）
         * @param r     头的半径（按 46 设计）
         * @param front 0 = 3/4 侧脸朝右，1 = 正脸
         */
        static void draw(Canvas c, Paint p, RectF rf, float cx, float cy, float r, int mood, float blink,
                         float front, float t, int eyeColor) {
            draw(c, p, rf, cx, cy, r, mood, blink, front, t, eyeColor, 0);
        }

        /** glance：-1..1，眼珠往左/右瞟。 */
        static void draw(Canvas c, Paint p, RectF rf, float cx, float cy, float r, int mood, float blink,
                         float front, float t, int eyeColor, float glance) {
            float u = r / 46f;
            float far = 1 - 0.22f * (1 - front);
            float gap = 17 * u;
            float ey = cy - 4 * u;
            float exL = cx - gap, exR = cx + gap;
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            // 腮红
            p.setColor(Color.argb(115, 255, 120, 130));
            rf.set(exL - 13 * u * far, ey + 11 * u, exL + 1 * u, ey + 19 * u);
            c.drawOval(rf, p);
            rf.set(exR - 1 * u, ey + 11 * u, exR + 13 * u, ey + 19 * u);
            c.drawOval(rf, p);

            p.setColor(eyeColor);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            float sw = 4.2f * u;
            switch (mood) {
                case JOY:
                    arcEye(c, p, rf, exL, ey, u * far, sw, true);
                    arcEye(c, p, rf, exR, ey, u, sw, true);
                    break;
                case DOZE:
                    arcEye(c, p, rf, exL, ey, u * far, sw, false);
                    arcEye(c, p, rf, exR, ey, u, sw, false);
                    break;
                case OUCH:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(sw);
                    c.drawLine(exL - 7 * u * far, ey - 6 * u, exL + 5 * u * far, ey, p);
                    c.drawLine(exL + 5 * u * far, ey, exL - 7 * u * far, ey + 6 * u, p);
                    c.drawLine(exR + 7 * u, ey - 6 * u, exR - 5 * u, ey, p);
                    c.drawLine(exR - 5 * u, ey, exR + 7 * u, ey + 6 * u, p);
                    p.setStyle(Paint.Style.FILL);
                    break;
                default: {
                    float h = (mood == WOW ? 16 : mood == GLUM ? 12 : 14.5f) * u;
                    float w = (mood == WOW ? 11 : 10) * u;
                    float py = mood == HMM ? -3 * u : 0;
                    float b = mood == WOW ? 1 : blink;
                    if (b < 0.3f) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(sw);
                        c.drawLine(exL - w * far * 0.6f, ey, exL + w * far * 0.6f, ey, p);
                        c.drawLine(exR - w * 0.6f, ey, exR + w * 0.6f, ey, p);
                        p.setStyle(Paint.Style.FILL);
                    } else {
                        eye(c, p, rf, exL + glance * 2 * u, ey + py, w * far, h * b, u, eyeColor);
                        eye(c, p, rf, exR + glance * 2 * u, ey + py, w, h * b, u, eyeColor);
                    }
                }
            }
            // 眉毛
            p.setColor(eyeColor);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.6f * u);
            float by = ey - 17 * u;
            switch (mood) {
                case GLUM:
                    c.drawLine(exL - 8 * u * far, by + 2 * u, exL + 6 * u * far, by - 3 * u, p);
                    c.drawLine(exR + 8 * u, by + 2 * u, exR - 6 * u, by - 3 * u, p);
                    break;
                case BRAVE:
                    c.drawLine(exL - 8 * u * far, by - 3 * u, exL + 6 * u * far, by + 2 * u, p);
                    c.drawLine(exR + 8 * u, by - 3 * u, exR - 6 * u, by + 2 * u, p);
                    break;
                case WOW:
                    rf.set(exL - 8 * u * far, by - 6 * u, exL + 8 * u * far, by + 2 * u);
                    c.drawArc(rf, 200, 140, false, p);
                    rf.set(exR - 8 * u, by - 6 * u, exR + 8 * u, by + 2 * u);
                    c.drawArc(rf, 200, 140, false, p);
                    break;
                case HMM:
                    c.drawLine(exR - 7 * u, by - 4 * u, exR + 8 * u, by - 7 * u, p);
                    break;
                default:
            }
            // 嘴
            float mx = cx + 2 * u * (1 - front), my = cy + 15 * u;
            p.setStrokeWidth(4 * u);
            switch (mood) {
                case JOY:
                case EXCITED: {
                    rf.set(mx - 10 * u, my - 7 * u, mx + 10 * u, my + 11 * u);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFF8E3B46);
                    c.drawArc(rf, 0, 180, true, p);
                    p.setColor(0xFFFF8A9A);
                    rf.set(mx - 5.5f * u, my + 3 * u, mx + 5.5f * u, my + 10 * u);
                    c.drawOval(rf, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(3.4f * u);
                    p.setColor(eyeColor);
                    rf.set(mx - 10 * u, my - 7 * u, mx + 10 * u, my + 11 * u);
                    c.drawArc(rf, 0, 180, true, p);
                    break;
                }
                case WOW:
                case OUCH: {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFF8E3B46);
                    float s = mood == OUCH ? 1.2f : 1;
                    rf.set(mx - 5 * u * s, my - 3 * u, mx + 5 * u * s, my + 8 * u);
                    c.drawOval(rf, p);
                    break;
                }
                case GLUM:
                    rf.set(mx - 8 * u, my + 1 * u, mx + 8 * u, my + 11 * u);
                    c.drawArc(rf, 200, 140, false, p);
                    break;
                case HMM:
                    c.drawLine(mx - 3 * u, my + 3 * u, mx + 7 * u, my + 1 * u, p);
                    break;
                case DOZE:
                    rf.set(mx - 4 * u, my, mx + 4 * u, my + 6 * u);
                    c.drawOval(rf, p);
                    break;
                default:
                    rf.set(mx - 8 * u, my - 6 * u, mx + 8 * u, my + 5 * u);
                    c.drawArc(rf, 25, 130, false, p);
            }
            p.setStyle(Paint.Style.FILL);
        }

        private static void eye(Canvas c, Paint p, RectF rf, float x, float y, float w, float h, float u, int col) {
            p.setColor(col);
            rf.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
            c.drawOval(rf, p);
            if (h > 6 * u) {
                p.setColor(Color.WHITE);
                c.drawCircle(x - w * 0.12f, y - h * 0.2f, 3.3f * u, p);
                c.drawCircle(x + w * 0.2f, y + h * 0.2f, 1.5f * u, p);
            }
        }

        private static void arcEye(Canvas c, Paint p, RectF rf, float x, float y, float u, float sw, boolean up) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            if (up) {
                rf.set(x - 8 * u, y - 5 * u, x + 8 * u, y + 9 * u);
                c.drawArc(rf, 200, 140, false, p);
            } else {
                rf.set(x - 8 * u, y - 8 * u, x + 8 * u, y + 4 * u);
                c.drawArc(rf, 20, 140, false, p);
            }
            p.setStyle(Paint.Style.FILL);
        }
    }
}
