package com.jack.tvfirework;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 共享角色库：「软糖绘本」Q 版小人（由 common/Toon.java.tmpl 生成，别手改；改模板后跑 sh common/sync-kit.sh）。
 *
 * 用法：
 *   Toon kid = new Toon();                 // 默认短发男孩，可改 skin/hair/shirt/... 后调 rebuild()
 *   kid.pose = Toon.RUN; kid.face = -1;    // 动作、朝向（1 右 / -1 左）
 *   kid.update(dt);                        // 每帧推进（关节缓动、眨眼、呼吸、挤压回弹）
 *   kid.draw(canvas, footX, footY, heightPx);   // 屏幕像素：脚底中心 + 整个人的高度（发顶到脚底）
 *   kid.land(1); kid.jump(1); kid.hurt();  // 落地压扁 / 起跳拉长 / 受伤闪一下
 *
 * 画法（照 docs/kit/design-src/角色设定集.html）：暖棕描边、平涂 + 左上光源的径向阴影、约 2.35 头身，
 * 躯干上窄下宽，四肢是定粗的圆头“软管”，圆手套、豆形鞋，竖椭圆实心眼加两颗高光。侧面是纯侧脸，
 * 背侧的手脚压暗到 82%。内部坐标就是设定集的 200×250 角色格：脚底基线 y=241，人站在 x=100。
 * 所有固定形状的 Path 和阴影 Shader 都是静态缓存（类加载时建一次），每帧只做 reset + 几段线。
 */
final class Toon {
    // ---- 动作 ----
    static final int IDLE = 0, WALK = 1, RUN = 2, JUMP = 3, FALL = 4, HAPPY = 5, SAD = 6, HURT = 7,
            WAVE = 8, SIT = 9, THINK = 10, SLEEP = 11;
    // ---- 表情（mood = MOOD_AUTO 时按动作自动选）----
    static final int MOOD_AUTO = -1, CALM = 0, JOY = 1, EXCITED = 2, GLUM = 3, OUCH = 4, WOW = 5,
            HMM = 6, DOZE = 7, BRAVE = 8;
    // ---- 发型 / 帽子（CURLY / PONY / BUNS 是新加的，老游戏不用管）----
    static final int HAIR_SHORT = 0, HAIR_BOB = 1, HAIR_PIGTAIL = 2, HAIR_SPIKY = 3, HAIR_BUN = 4, HAIR_NONE = 5,
            HAIR_CURLY = 6, HAIR_PONY = 7, HAIR_BUNS = 8;
    // ---- 视角：AUTO = 走/跑/跳/落且没有 lookFront 时画侧面，其他动作正面 ----
    static final int VIEW_AUTO = 0, VIEW_FRONT = 1, VIEW_SIDE = 2;
    static final int HAT_NONE = 0, HAT_CAP = 1, HAT_HELMET = 2, HAT_BEANIE = 3, HAT_CROWN = 4, HAT_CHEF = 5;

    /** 描边暖棕（设定集 --ol）。 */
    static final int OUTLINE = 0xFF4A2F2B;
    /** 老游戏自己画东西时用的描边宽度，保持不变。 */
    static final float OL = 4.5f;

    /** 手里拿的东西：在手的位置画，+x 方向就是手臂伸出去的方向。 */
    interface Hand { void draw(Canvas c, Paint p); }

    // ---- 外观（改完调 rebuild()）----
    int skin = 0xFFF9D3B4, hair = 0xFF6B432B, shirt = 0xFF5BB8EA, pants = 0xFF3F4F8F, shoes = 0xFFFF8A3D;
    int hatColor = 0xFFEF5B4D, eyeColor = 0xFF3A2420;
    int hairStyle = HAIR_SHORT, hat = HAT_NONE;
    boolean skirt, shorts;
    // ---- 新加的可选外观（默认都关）----
    boolean glasses;          // 圆框眼镜
    boolean freckles;         // 雀斑
    boolean scarf;            // 围巾
    int scarfColor = 0xFFFF6F61;
    int tieColor = 0xFFFF8FB3;   // 发圈 / 头绳
    int tights;               // 裙子/短裤下面的打底裤颜色，0 = 光腿（肤色）

    // ---- 状态 ----
    int pose = IDLE;
    int mood = MOOD_AUTO;
    float face = 1;          // 1 朝右，-1 朝左
    float walkSpeed = 1;     // 走/跑动画快慢倍数
    boolean lookFront;       // 眼睛看镜头（不往朝向那边瞟）；AUTO 视角下也强制画正面
    int view = VIEW_AUTO;    // VIEW_AUTO / VIEW_FRONT / VIEW_SIDE，切换时有 0.15 秒的转身缓动
    boolean holding;         // 朝向那一侧的手按 aim 角度伸直（拿枪、拿棒子）
    float aim;               // 度，0 = 水平向外，正数向上
    Hand hand;               // 朝向那一侧手里画的东西，可为 null
    boolean shadow = true;
    float alpha = 1;

    // =====================================================================
    // 内部
    // =====================================================================
    private static final float REF = 218f;     // 设定集里短发小人从发顶到脚底的高度
    private static final float HS = 1.15f;     // 头的放大（设定集 HS）
    private static final float SW = 3.4f;      // 外轮廓
    private static final float LW = 17, AW = 12, THIGH = 34, SHIN = 36;
    private static final float HAND_K = REF / 200f;   // Hand 回调保持老尺寸

    // 关节参数（cur 缓动追 tgt）
    private static final int BX = 0, BY = 1, CR = 2, TILT = 3, HT = 4, HDY = 5, SHY = 6, OPF = 7, OPO = 8, WAV = 9,
            SPD = 10, STILT = 11, SHT = 12, SBY = 13, GW = 14, SOPN = 15,
            FA1 = 16, FL1 = 17, FA2 = 18, FL2 = 19, OA1 = 20, OL1 = 21, OA2 = 22, OL2 = 23,
            FAX = 24, FAY = 25, FKN = 26, FSP = 27, OAX = 28, OAY = 29, OKN = 30, OSP = 31,
            NA1 = 32, NL1 = 33, NA2 = 34, NL2 = 35, XA1 = 36, XL1 = 37, XA2 = 38, XL2 = 39,
            HN = 40, KN = 41, HF = 42, KF = 43, KUP = 44, N = 45;
    private final float[] cur = new float[N], tgt = new float[N];
    private boolean fPoly;
    private float sideV, tailA = 22;
    private float t, phase, faceShown = 1, glance = 1, sq, sqV, blinkT = 2, blink = 1, flash;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fx = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF(), rf2 = new RectF();
    private final float[] lpts = new float[16];
    private float rx, ry;   // rot() 的结果

    // rebuild() 算好的颜色
    private int skinB, shirtB, legC, legCB, pantsB, shoesB, hairHL, shirtD, brim, hatL, cuff;

    Toon() {
        fill.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        fx.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        rebuild();
        blinkT = 1 + (float) Math.random() * 3;
        t = (float) Math.random() * 10;
        targets();
        System.arraycopy(tgt, 0, cur, 0, N);
    }

    /** 改完颜色/发型后调用。 */
    void rebuild() {
        skinB = dark(skin, 0.82f);
        shirtB = dark(shirt, 0.82f);
        pantsB = dark(pants, 0.82f);
        shoesB = dark(shoes, 0.82f);
        legC = shorts || skirt ? (tights != 0 ? tights : skin) : pants;
        legCB = dark(legC, 0.82f);
        hairHL = light(hair, 0.32f);
        shirtD = dark(shirt, 0.87f);
        brim = dark(hatColor, 0.8f);
        hatL = light(hatColor, 0.45f);
        cuff = mix(hatColor, 0xFFFFF4E0, 0.85f);
    }

    static int dark(int c, float k) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) * k), (int) (Color.green(c) * k), (int) (Color.blue(c) * k));
    }

    static int light(int c, float k) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) + (255 - Color.red(c)) * k),
                (int) (Color.green(c) + (255 - Color.green(c)) * k), (int) (Color.blue(c) + (255 - Color.blue(c)) * k));
    }

    private static int mix(int a, int b, float k) {
        return Color.argb(255, (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * k),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * k),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k));
    }

    /** 设定集的形体阴影：左上光源的径向渐变，范围是形状外框（l,t,r,b），本地坐标。Critter 也可以用。 */
    static Shader shading(float l, float t, float r, float b) {
        RadialGradient g = new RadialGradient(0, 0, 1, new int[]{0x005A2E1A, 0x005A2E1A, 0x2B5A2E1A},
                new float[]{0, 0.52f, 1}, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        float w = r - l, h = b - t;
        m.setScale(0.88f * w, 0.88f * h);
        m.postTranslate(l + 0.32f * w, t + 0.26f * h);
        g.setLocalMatrix(m);
        return g;
    }

    // ---- 外部触发的小动作 ----
    void land(float k) { sqV += 9 * k; }
    void jump(float k) { sqV -= 7 * k; }
    void hurt() { flash = 1; sqV += 5; }
    void poke() { sqV += 4; }
    /** 立刻转向（不播缓动）。 */
    void snapFace() { faceShown = face; glance = face; sideV = wantSide() ? 1 : 0; }

    /** 现在要不要画侧面。 */
    boolean wantSide() {
        if (view == VIEW_SIDE) return true;
        if (view == VIEW_FRONT || lookFront) return false;
        return pose == WALK || pose == RUN || pose == JUMP || pose == FALL;
    }

    int currentMood() {
        if (mood != MOOD_AUTO) return mood;
        switch (pose) {
            case JUMP: return EXCITED;
            case FALL: return WOW;
            case HAPPY: case WAVE: case RUN: return JOY;
            case SAD: return GLUM;
            case HURT: return OUCH;
            case THINK: return HMM;
            case SLEEP: return DOZE;
            default: return CALM;
        }
    }

    void update(float dt) {
        if (dt > 0.05f) dt = 0.05f;
        t += dt;
        float rate = pose == RUN ? 14 : 8.5f;
        phase += dt * rate * Math.max(0.3f, walkSpeed);
        targets();
        boolean cyc = pose == WALK || pose == RUN;
        float a = 1 - (float) Math.exp(-(cyc ? 30 : 11) * dt);
        for (int i = 0; i < N; i++) cur[i] += (tgt[i] - cur[i]) * a;
        float goal = wantSide() ? 1 : 0, step = dt / 0.15f;
        sideV += Math.max(-step, Math.min(step, goal - sideV));
        float ka = 1 - (float) Math.exp(-14 * dt);
        faceShown += (face - faceShown) * ka;
        boolean center = lookFront || pose == HAPPY || pose == WAVE || pose == SAD || pose == SLEEP || pose == SIT;
        glance += ((center ? 0 : face) - glance) * Math.min(1, ka * 1.6f);   // 眼睛先转过去，身体再跟上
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
        float tt = pose == RUN ? 52 + 12 * (float) Math.sin(phase * 2) : pose == WALK ? 30 + 6 * (float) Math.sin(phase * 2)
                : pose == JUMP ? 62 : pose == FALL ? 74 : 22;
        tailA += (tt - tailA) * (1 - (float) Math.exp(-12 * dt));
    }

    // ---------------------------------------------------------------------
    // 动作目标
    // ---------------------------------------------------------------------
    private static float sin(float a) { return (float) Math.sin(a); }
    private static float cos(float a) { return (float) Math.cos(a); }
    private static float cl(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }

    /** 正面手臂：给肘相对肩、手相对肘的偏移（x 往外为正），换算成角度 + 长度。 */
    private void armF(boolean f, float ex, float ey, float hx, float hy) {
        int b = f ? FA1 : OA1;
        tgt[b] = (float) Math.toDegrees(Math.atan2(ex, ey));
        tgt[b + 1] = (float) Math.sqrt(ex * ex + ey * ey);
        tgt[b + 2] = (float) Math.toDegrees(Math.atan2(hx, hy));
        tgt[b + 3] = (float) Math.sqrt(hx * hx + hy * hy);
    }

    /** 正面手臂直接给角度（0 垂下，90 平伸向外，180 举过头）和长度。 */
    private void armP(boolean f, float a1, float l1, float a2, float l2) {
        int b = f ? FA1 : OA1;
        tgt[b] = a1; tgt[b + 1] = l1; tgt[b + 2] = a2; tgt[b + 3] = l2;
    }

    /** 正面腿：脚踝往外挪 ax、抬起 lift、膝盖往外鼓 knee、鞋尖外八 splay（度）。 */
    private void legF(boolean f, float ax, float lift, float knee, float splay) {
        int b = f ? FAX : OAX;
        tgt[b] = ax; tgt[b + 1] = lift; tgt[b + 2] = knee; tgt[b + 3] = splay;
    }

    /** 侧面手臂：角度 0 垂下、90 向前平伸、180 举过头。 */
    private void armS(boolean near, float a1, float l1, float a2, float l2) {
        int b = near ? NA1 : XA1;
        tgt[b] = a1; tgt[b + 1] = l1; tgt[b + 2] = a2; tgt[b + 3] = l2;
    }

    private void legS(boolean near, float hip, float knee) {
        tgt[near ? HN : HF] = hip;
        tgt[near ? KN : KF] = knee;
    }

    private int sadVariant() { return (hairStyle * 3 + hat * 5 + (skirt ? 1 : 0)) & 3; }

    private void targets() {
        float sp = sin(phase);
        float br = sin(t * 2.4f);
        fPoly = false;
        // ---- 正面基础 = 设定集「正面站立」：重心偏一侧，手离开身体 ----
        tgt[BX] = -2 + sin(t * 0.5f) * 0.6f; tgt[BY] = 0; tgt[CR] = 0; tgt[TILT] = 0;
        tgt[HT] = -2 + sin(t * 0.9f) * 1.5f; tgt[HDY] = 0; tgt[SHY] = br * 0.9f;
        tgt[OPF] = 0; tgt[OPO] = 0; tgt[WAV] = 0; tgt[SPD] = 0; tgt[SOPN] = 0; tgt[KUP] = 0;
        armF(false, 15, 21, 0, 24);
        armF(true, 14, 21, 1, 24);
        tgt[OA1] += br * 1.5f; tgt[FA1] += br * 1.5f;
        legF(false, 0, 0, 0, 9);
        legF(true, 2, 0, 4, 9);
        switch (pose) {
            case WALK: {
                tgt[BX] = 0; tgt[HT] = -1.5f * sp; tgt[TILT] = 1.5f * sp; tgt[BY] = -3 * Math.abs(sp); tgt[SHY] = 0;
                armP(true, 16 - 14 * sp, 25, 12 - 18 * sp, 23);
                armP(false, 16 + 14 * sp, 25, 12 + 18 * sp, 23);
                legF(true, 1, Math.max(0, sp) * 13, Math.max(0, sp) * 5, 9);
                legF(false, 1, Math.max(0, -sp) * 13, Math.max(0, -sp) * 5, 9);
                break;
            }
            case RUN: {
                tgt[BX] = 0; tgt[HT] = -2 * sp; tgt[TILT] = 2 * sp; tgt[BY] = 1 - 8 * Math.abs(sp); tgt[SHY] = 0;
                armP(true, 34 - 20 * sp, 24, -120 - 20 * sp, 17);
                armP(false, 34 + 20 * sp, 24, -120 + 20 * sp, 17);
                legF(true, 2, Math.max(0, sp) * 22, Math.max(0, sp) * 8, 12);
                legF(false, 2, Math.max(0, -sp) * 22, Math.max(0, -sp) * 8, 12);
                break;
            }
            case JUMP:
                tgt[BX] = 0; tgt[HT] = 0;
                armF(true, 24, -16, 14, -24); armF(false, 24, -16, 14, -24);
                tgt[OPF] = 1; tgt[OPO] = 1;
                legF(true, 3, 16, 8, 14); legF(false, 2, 10, 6, 14);
                break;
            case FALL: {
                float w = sin(t * 17) * 18;
                tgt[BX] = 0; tgt[HT] = 2;
                armP(true, 125 + w, 25, 145 + w, 23); armP(false, 125 - w, 25, 145 - w, 23);
                tgt[OPF] = 1; tgt[OPO] = 1;
                legF(true, 6, 3 + w * 0.15f, 5, 16); legF(false, 6, 3 - w * 0.15f, 5, 16);
                break;
            }
            case HAPPY: {
                float h = Math.abs(sin(t * 7));
                tgt[BX] = 0; tgt[BY] = -10 - 8 * h; tgt[SHY] = -4; tgt[HT] = sin(t * 3.5f) * 4;
                armF(true, 20, -24, 16, -38); armF(false, 20, -24, 16, -38);
                float wg = sin(t * 14) * 12;
                tgt[FA2] += wg; tgt[OA2] -= wg; tgt[FA1] += wg * 0.4f; tgt[OA1] -= wg * 0.4f;
                tgt[OPF] = 1; tgt[OPO] = 1;
                legF(true, 4, 3 + 4 * h, 5, 14); legF(false, 4, 3 + 4 * h, 5, 14);
                break;
            }
            case SAD: {
                tgt[BX] = 0;
                float sw = sin(t * 1.4f) * 1.5f;
                switch (sadVariant()) {
                    case 0:   // 低头揉眼
                        tgt[HT] = -8 + sw; tgt[HDY] = 6;
                        armF(false, 11, 21, -2, 23);
                        armF(true, 14, 8, -13.6f + sin(t * 9) * 1.5f, -35.2f);
                        legF(false, -5, 0, 0, -4); legF(true, -5, 0, 0, -4);
                        break;
                    case 1:   // 双手交叠、脚尖内扣
                        tgt[HT] = -5 + sw; tgt[HDY] = 5;
                        armF(false, 5, 25, -20, 19); armF(true, 5, 25, -20, 19);
                        legF(false, -9, 0, 0, -10); legF(true, -9, 0, 0, -10);
                        break;
                    case 2:   // 垂肩耷拉手
                        tgt[HT] = sw; tgt[HDY] = 9; tgt[SHY] = 2;
                        armF(false, 5, 24, -2, 23); armF(true, 5, 24, -2, 23);
                        legF(false, -5, 0, 0, -4); legF(true, -5, 0, 0, -4);
                        break;
                    default:  // 抱紧自己
                        tgt[HT] = -6 + sw; tgt[HDY] = 6;
                        armF(false, 6, 20, -46, -1); armF(true, 6, 30, -46, -1);
                        legF(false, -7, 0, 0, -6); legF(true, -6, 0, -6, -12);
                }
                break;
            }
            case HURT: {
                float tr = sin(t * 38) * 0.9f;
                tgt[BX] = -4 + tr; tgt[TILT] = -6; tgt[HT] = -10; tgt[SHY] = -2;
                armF(true, 18, -2, 3, -23); armF(false, 18, -2, 3, -23);
                legF(true, 0, 12, -3, 6); legF(false, 2, 0, 2, 9);
                break;
            }
            case WAVE:
                tgt[BX] = -1; tgt[HT] = -5 + sin(t * 1.5f);
                armF(false, 13, 21, -1, 24);
                armF(true, 31, -17, 14, -46);
                tgt[FA2] += sin(t * 9) * 16;
                tgt[FA1] += sin(t * 9 - 0.6f) * 4;
                tgt[OPF] = 1; tgt[WAV] = 1;
                fPoly = true;
                legF(false, -1, 0, 0, 8); legF(true, 0, 0, 0, 8);
                break;
            case SIT:
                tgt[BX] = 0; tgt[CR] = 38; tgt[HT] = br; tgt[SHY] = br * 0.8f; tgt[KUP] = 15;
                armF(false, 13, 24, -2, 23); armF(true, 13, 24, -2, 23);
                legF(false, 8, 0, 17, 22); legF(true, 8, 0, 17, 22);
                break;
            case THINK:
                tgt[BX] = 0; tgt[HT] = 6 + sin(t * 1.3f) * 1.5f;
                armF(false, 16, 16, -8, 14);
                armF(true, 14, 26, -26, -25 + sin(t * 2.2f) * 1.2f);
                legF(false, 0, 0, 0, 9); legF(true, 3, 0, 3, 9);
                break;
            case SLEEP:
                tgt[BX] = sin(t * 0.6f); tgt[HT] = 10 + sin(t * 0.8f) * 2; tgt[HDY] = 6;
                tgt[SHY] = sin(t * 1.2f) * 1.5f;
                armF(false, 6, 24, 1, 24); armF(true, 6, 24, 1, 24);
                legF(false, -2, 0, 2, 6); legF(true, -2, 0, 2, 6);
                break;
            default:
        }
        if (holding) { armP(true, 90 + aim, 24, 90 + aim, 24); fPoly = true; tgt[OPF] = 0; }
        sideTargets(sp);
    }

    /** 跑步腿：hip = 往前摆的角度，knee = 往后弯（设定集「侧面跑」的两条腿是这个循环里相差半圈的两帧）。 */
    private void legRun(boolean near, float ph) {
        float k = 0.5f + 0.5f * cos(ph + 0.5f);
        legS(near, 16 + 36 * sin(ph), 16 + 76 * k * (float) Math.sqrt(k));
    }

    /** 走路腿：往前摆的时候屈膝。 */
    private void legWalk(boolean near, float ph) {
        legS(near, 3 + 20 * sin(ph), 4 + 34 * (float) Math.pow(Math.max(0, cos(ph)), 1.1));
    }

    private void sideTargets(float sp) {
        tgt[STILT] = tgt[TILT]; tgt[SHT] = tgt[HT]; tgt[SBY] = tgt[BY] + tgt[CR]; tgt[GW] = 1;
        switch (pose) {
            case WALK: {
                legWalk(true, phase);
                legWalk(false, phase + (float) Math.PI);
                float a = 26 * sp;
                armS(true, 4 - a, 23, (4 - a) * 1.45f, 18);
                armS(false, 4 + a, 23, (4 + a) * 1.45f, 18);
                tgt[STILT] = 5; tgt[SHT] = 2; tgt[SBY] = 0;
                break;
            }
            case RUN: {
                legRun(true, phase);
                legRun(false, phase + (float) Math.PI);
                float an = -9 - 36 * sp, af = -9 + 36 * sp;
                armS(true, an, 25, an + 92 * (float) Math.tanh(an / 12), 22);
                armS(false, af, 25, af + 92 * (float) Math.tanh(af / 12), 22);
                tgt[STILT] = 14; tgt[SHT] = 8; tgt[SBY] = -7 * Math.abs(cos(phase)); tgt[GW] = 0.5f; tgt[SPD] = 1;
                break;
            }
            case JUMP:
                legS(true, -15, 27); legS(false, 65, 69);
                armS(true, 92, 30, 124, 33); armS(false, -37, 25, -62, 17);
                tgt[SOPN] = 1;
                tgt[STILT] = 6; tgt[SHT] = -7; tgt[GW] = 0; tgt[SBY] = 0;
                break;
            case FALL: {
                float w = sin(t * 17);
                legS(true, 18 + 6 * w, 22); legS(false, -10 - 6 * w, 16);
                armS(true, 104 + 14 * w, 29, 132 + 16 * w, 31); armS(false, 200 - 14 * w, 25, 214 - 16 * w, 22);
                tgt[SOPN] = 1;
                tgt[STILT] = -4; tgt[SHT] = 3; tgt[GW] = 0; tgt[SBY] = 0;
                break;
            }
            case SIT:
                legS(true, 88, 88); legS(false, 92, 90);
                armS(true, 30, 24, 62, 22); armS(false, 26, 24, 58, 22);
                tgt[STILT] = 0; tgt[SHT] = tgt[HT]; tgt[SBY] = 0;
                break;
            default: {
                // 其他动作（强制侧面时）：腿站直，手臂沿用正面的角度
                legS(true, 3, 4); legS(false, -3, 4);
                armS(true, tgt[FA1], tgt[FL1] * 0.95f, tgt[FA2], tgt[FL2] * 0.85f);
                armS(false, tgt[OA1], tgt[OL1] * 0.95f, tgt[OA2], tgt[OL2] * 0.85f);
                tgt[SOPN] = tgt[OPF];
                // 侧面举手时手伸到脸前面去，不挡脸
                if (pose == WAVE) { armS(true, 95, 32, 130 + sin(t * 9) * 14, 32); tgt[SOPN] = 1; }
                else if (pose == HAPPY) {
                    float wg = sin(t * 14) * 8;
                    armS(true, 95 + wg, 31, 128 + wg, 32); armS(false, 112 - wg, 28, 146 - wg, 30); tgt[SOPN] = 1;
                } else if (pose == HURT) { armS(true, 60, 26, 140, 24); armS(false, 40, 24, 120, 22); }
                tgt[SBY] = tgt[BY] + tgt[CR] * 0.5f;
                if (pose == SAD || pose == SLEEP) tgt[SHT] = 8;
            }
        }
        if (holding) { armS(true, 90 + aim, 24, 90 + aim, 24); tgt[SOPN] = 0; }
        if (!wantSide()) tgt[GW] = 0;
    }

    // ---------------------------------------------------------------------
    // 画
    // ---------------------------------------------------------------------
    void draw(Canvas c, float x, float y, float size) {
        if (ChrArt.dumping()) dumpArt();
        if (hand == null && !holding && ChrArt.has(artKey()) && drawArt(c, x, y, size)) return;
        float k = size / REF;
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        boolean side = sideV >= 0.5f;
        if (shadow) {
            float lift = Math.max(0, -(side ? cur[SBY] : cur[BY]) - 1);
            float ss = 1 - Math.min(0.45f, lift / 50f);
            fill.setShader(null);
            fill.setColor(Color.argb((int) (52 * alpha), 44, 36, 30));
            rf.set(-42 * ss, 1 - 7 * ss, 42 * ss, 1 + 7 * ss);
            c.drawOval(rf, fill);
        }
        int a255 = (int) (255 * alpha);
        boolean layer = a255 < 255 || flash > 0;
        if (layer) c.saveLayerAlpha(-170, -300, 170, 30, a255);
        c.scale(1 + sq * 0.4f, 1 - sq * 0.4f);
        // 转身要有立体感，不能像一张纸那样压扁再翻过来：
        // - 正面↔侧面：在中途换画法，宽度最少只缩到 0.8；
        // - 侧面左右换向：中间先转成正面，再转到另一边的侧面；
        // - 转的过程中轻轻跳一下，身体朝新方向歪一点。
        float u = sideV;
        float m = Math.abs(2 * u - 1);
        float sm = u <= 0 || u >= 1 ? 1 : m * m * (3 - 2 * m);
        float fa = Math.abs(faceShown);
        boolean flipping = fa < 0.98f;
        int fs = faceShown >= 0 ? 1 : -1;
        float sx = 0.8f + 0.2f * sm;
        boolean drawSideNow = side;
        if (side && flipping) {
            if (fa < 0.45f) drawSideNow = false;
            sx *= 0.8f + 0.2f * (fa < 0.45f ? 1 - fa / 0.45f : (fa - 0.45f) / 0.55f);
        }
        float turnP = Math.max(1 - sm, flipping ? 1 - fa : 0);
        if (turnP > 0) {
            c.translate(0, -turnP * 8);
            c.rotate(fs * 5 * turnP);
        }
        c.scale(sx * fs, 1);
        c.translate(-100, -241);
        if (drawSideNow) drawSide(c);
        else drawFront(c, fs);
        if (flash > 0) {
            fx.setColor(Color.argb((int) (170 * flash * (0.55f + 0.45f * sin(t * 40))), 255, 255, 255));
            c.drawRect(-80, -80, 280, 260, fx);
        }
        if (layer) c.restore();
        c.restore();
    }

    /** 当前的挤压回弹量（插画小人照着它做同样的挤压）。 */
    float squash() { return sq; }

    // ---- 手绘角色（ChrArt）----
    private int lookSig = 1;
    private String lookKey;

    /** 外观 key：颜色、发型、帽子……任何一项变了就是另一套手绘图。 */
    String artKey() {
        int h = skin;
        h = h * 31 + hair; h = h * 31 + shirt; h = h * 31 + pants; h = h * 31 + shoes;
        h = h * 31 + hatColor; h = h * 31 + eyeColor; h = h * 31 + hairStyle; h = h * 31 + hat;
        h = h * 31 + (skirt ? 1 : 0); h = h * 31 + (shorts ? 2 : 0); h = h * 31 + (glasses ? 4 : 0);
        h = h * 31 + (freckles ? 8 : 0); h = h * 31 + (scarf ? 16 : 0); h = h * 31 + scarfColor;
        h = h * 31 + tieColor; h = h * 31 + tights;
        if (lookKey == null || h != lookSig) { lookSig = h; lookKey = "t" + String.format("%08x", h); }
        return lookKey;
    }

    /** 用手绘图画：动作只剩整体的弹跳、挤压、歪身子和转身，四肢不动。 */
    private boolean drawArt(Canvas c, float x, float y, float size) {
        boolean side = sideV >= 0.5f;
        int m = currentMood(), g;
        if (side) g = ChrArt.SIDE;
        else if (pose == SLEEP || m == DOZE) g = ChrArt.SLEEP;
        else if (m == JOY || m == EXCITED || m == WOW || m == BRAVE) g = ChrArt.JOY;
        else if (m == GLUM || m == OUCH) g = ChrArt.SAD;
        else g = ChrArt.CALM;
        float k = size / REF;
        float by = side ? cur[SBY] : cur[BY] + cur[CR];
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        if (shadow) {
            float ss = 1 - Math.min(0.45f, Math.max(0, -by - 1) / 50f);
            fill.setShader(null);
            fill.setColor(Color.argb((int) (52 * alpha), 44, 36, 30));
            rf.set(-42 * ss, 1 - 7 * ss, 42 * ss, 1 + 7 * ss);
            c.drawOval(rf, fill);
        }
        int a255 = (int) (255 * alpha);
        boolean layer = flash > 0;
        if (layer) c.saveLayerAlpha(-170, -300, 170, 30, a255);
        c.scale(1 + sq * 0.4f, 1 - sq * 0.4f);
        float u = sideV, mm = Math.abs(2 * u - 1);
        float sm = u <= 0 || u >= 1 ? 1 : mm * mm * (3 - 2 * mm);
        float fa = Math.abs(faceShown);
        int fs = faceShown >= 0 ? 1 : -1;
        float sx = 0.8f + 0.2f * sm;
        if (fa < 0.98f) sx *= 0.8f + 0.2f * (fa < 0.45f ? 1 - fa / 0.45f : (fa - 0.45f) / 0.55f);
        float turnP = Math.max(1 - sm, fa < 0.98f ? 1 - fa : 0);
        if (turnP > 0) {
            c.translate(0, -turnP * 8);
            c.rotate(fs * 5 * turnP);
        }
        c.scale(sx * fs, 1);
        if (pose == WALK || pose == RUN) c.rotate((pose == RUN ? 4 : 2.5f) * sin(phase));
        c.translate(0, by);
        c.rotate(side ? cur[STILT] : cur[TILT], 0, -80);
        boolean ok = ChrArt.draw(c, artKey(), g, layer ? 255 : a255);
        if (layer) {
            fx.setColor(Color.argb((int) (170 * flash * (0.55f + 0.45f * sin(t * 40))), 255, 255, 255));
            c.drawRect(-170, -300, 170, 30, fx);
            c.restore();
        }
        c.restore();
        return ok;
    }

    /** 导出模式：把这种外观的 5 个姿势用代码画法画成 PNG。 */
    private void dumpArt() {
        String key = artKey();
        if (!ChrArt.claim(key)) return;
        float sz = 440;
        for (int g = 0; g < ChrArt.GROUPS; g++) {
            Toon d = new Toon();
            d.skin = skin; d.hair = hair; d.shirt = shirt; d.pants = pants; d.shoes = shoes;
            d.hatColor = hatColor; d.eyeColor = eyeColor; d.hairStyle = hairStyle; d.hat = hat;
            d.skirt = skirt; d.shorts = shorts; d.glasses = glasses; d.freckles = freckles; d.scarf = scarf;
            d.scarfColor = scarfColor; d.tieColor = tieColor; d.tights = tights;
            d.rebuild();
            d.shadow = false;
            d.lookFront = g != ChrArt.SIDE;
            d.view = g == ChrArt.SIDE ? VIEW_SIDE : VIEW_FRONT;
            d.pose = g == ChrArt.JOY ? HAPPY : g == ChrArt.SAD ? SAD : g == ChrArt.SLEEP ? SLEEP : IDLE;
            d.mood = g == ChrArt.JOY ? JOY : g == ChrArt.SAD ? GLUM : g == ChrArt.SLEEP ? DOZE : CALM;
            for (int i = 0; i < 45; i++) { d.blinkT = 99; d.blink = 1; d.update(1 / 30f); }
            d.sq = 0; d.sqV = 0;
            d.cur[BY] = 0; d.cur[SBY] = 0; d.cur[TILT] = 0; d.cur[STILT] = 0; d.cur[CR] = 0;
            Bitmap b = Bitmap.createBitmap(ChrArt.DW, ChrArt.DH, Bitmap.Config.ARGB_8888);
            d.draw(new Canvas(b), ChrArt.DX, ChrArt.DY, sz);
            ChrArt.save(key + "_" + g, b, sz / REF);
            b.recycle();
        }
    }

    // ---- 形状小工具 ----
    private void o(Canvas c, Path p, int color) { o(c, p, color, OUTLINE); }

    private void o(Canvas c, Path p, int color, int olc) {
        fill.setColor(color);
        c.drawPath(p, fill);
        line.setColor(olc);
        line.setStrokeWidth(SW);
        c.drawPath(p, line);
    }

    private void oCirc(Canvas c, float x, float y, float r, int color) {
        fill.setColor(color);
        c.drawCircle(x, y, r, fill);
        line.setColor(OUTLINE);
        line.setStrokeWidth(SW);
        c.drawCircle(x, y, r, line);
    }

    private void oOval(Canvas c, float x, float y, float rx_, float ry_, int color) {
        rf.set(x - rx_, y - ry_, x + rx_, y + ry_);
        fill.setColor(color);
        c.drawOval(rf, fill);
        line.setColor(OUTLINE);
        line.setStrokeWidth(SW);
        c.drawOval(rf, line);
    }

    private void stroke(Canvas c, Path p, int color, float w) {
        line.setColor(color);
        line.setStrokeWidth(w);
        c.drawPath(p, line);
    }

    /** 头发高光线（比发色浅）。 */
    private void hh(Canvas c, Path p) { stroke(c, p, hairHL, 3.2f); }

    /** 白色半透明高光线。 */
    private void iw(Canvas c, Path p) { stroke(c, p, 0xB3FFFFFF, 2.4f); }

    /** 先描边再填色的圆圈组：重叠处没有内线（卷发、厨师帽）。 */
    private void blob(Canvas c, float[] d, int color, float inset) {
        fill.setColor(color);
        line.setColor(OUTLINE);
        line.setStrokeWidth(SW);
        for (int i = 0; i < d.length; i += 3) { c.drawCircle(d[i], d[i + 1], d[i + 2], fill); c.drawCircle(d[i], d[i + 1], d[i + 2], line); }
        for (int i = 0; i < d.length; i += 3) c.drawCircle(d[i], d[i + 1], d[i + 2] - inset, fill);
    }

    /** 软管四肢：描边粗 w+7，颜色粗 w；poly = 折线（肘/膝有角），否则过中点的平滑曲线（切 4 段）。
     *  用 drawLines + 圆头：不生成动态 Path，老电视上也不会每帧重新光栅化。 */
    private void limb(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, boolean poly, float w, int col, int olc) {
        float[] q = lpts;
        int n;
        if (poly) {
            q[0] = x1; q[1] = y1; q[2] = x2; q[3] = y2; q[4] = x2; q[5] = y2; q[6] = x3; q[7] = y3;
            n = 8;
        } else {
            float cx = 2 * x2 - (x1 + x3) / 2, cy = 2 * y2 - (y1 + y3) / 2;
            float px = x1, py = y1;
            n = 0;
            for (int i = 1; i <= 4; i++) {
                float tt = i / 4f, a = (1 - tt) * (1 - tt), b = 2 * tt * (1 - tt), d = tt * tt;
                float nx = a * x1 + b * cx + d * x3, ny = a * y1 + b * cy + d * y3;
                q[n++] = px; q[n++] = py; q[n++] = nx; q[n++] = ny;
                px = nx; py = ny;
            }
        }
        line.setColor(olc);
        line.setStrokeWidth(w + 7);
        c.drawLines(q, 0, n, line);
        line.setColor(col);
        line.setStrokeWidth(w);
        c.drawLines(q, 0, n, line);
    }

    /** 平头粗线段（短裤）：先描边色再填色。 */
    private void bar(Canvas c, float x1, float y1, float x2, float y2, float w, int col, int olc) {
        line.setStrokeCap(Paint.Cap.BUTT);
        line.setColor(olc);
        line.setStrokeWidth(w + 7);
        c.drawLine(x1, y1, x2, y2, line);
        line.setColor(col);
        line.setStrokeWidth(w);
        c.drawLine(x1, y1, x2, y2, line);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    private void handClosed(Canvas c, float x, float y, int col, int olc) {
        fill.setColor(col);
        c.drawCircle(x, y, 8.5f, fill);
        line.setColor(olc);
        line.setStrokeWidth(SW);
        c.drawCircle(x, y, 8.5f, line);
        fill.setColor(0x80FFFFFF);
        c.drawCircle(x - 2.8f, y - 3, 2.2f, fill);
    }

    /** 张开的手掌，手指朝 -y，r = 旋转角度。 */
    private void handOpen(Canvas c, float x, float y, float r, boolean mirror) {
        c.save();
        c.translate(x, y);
        if (mirror) c.scale(-1, 1);
        c.rotate(r);
        o(c, HO_FING, skin);
        rf.set(-8.6f, -8.4f, 8.6f, 8.4f);
        fill.setColor(skin);
        c.drawOval(rf, fill);
        line.setColor(OUTLINE);
        line.setStrokeWidth(SW);
        c.drawOval(rf, line);
        stroke(c, HO_FILL, skin, 4.6f);
        fill.setColor(0x80FFFFFF);
        c.drawCircle(-2.6f, -2, 2.1f, fill);
        c.restore();
    }

    private void handItem(Canvas c, float x, float y, float rot) {
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        c.scale(HAND_K, HAND_K);
        hand.draw(c, hp);
        c.restore();
    }

    /** 绕胯点 (100,161) 转 deg 度，结果放进 rx/ry。 */
    private void rot(float x, float y, float deg) {
        float r = (float) Math.toRadians(deg), cs = cos(r), sn = sin(r);
        float dx = x - 100, dy = y - 161;
        rx = 100 + dx * cs - dy * sn;
        ry = 161 + dx * sn + dy * cs;
    }

    // =====================================================================
    // 正面
    // =====================================================================
    private void drawFront(Canvas c, int fs) {
        float bx = cur[BX], by = cur[BY] + cur[CR];
        legFront(c, false);
        legFront(c, true);
        shoeFront(c, false);
        shoeFront(c, true);
        c.save();
        c.rotate(cur[TILT], 100 + bx, 161 + by);
        torsoFront(c, bx, by);
        headFront(c, bx, by, fs);
        armFront(c, false, bx, by);
        armFront(c, true, bx, by);
        c.restore();
    }

    private float ankX(boolean f) { return 100 + (f ? 16 + cur[FAX] : -16 - cur[OAX]); }
    private float ankY(boolean f) { return 227 + cur[BY] - cur[f ? FAY : OAY]; }

    private void legFront(Canvas c, boolean f) {
        float sg = f ? 1 : -1;
        float hx = 100 + cur[BX] + 12 * sg, hy = 156 + cur[BY] + cur[CR];
        float ax = ankX(f), ay = ankY(f);
        float kn = cur[f ? FKN : OKN];
        float mx = (hx + ax) / 2 + sg * kn, my = (hy + ay) / 2 + Math.abs(kn) * 0.4f - cur[KUP];
        limb(c, hx, hy, mx, my, ax, ay, false, LW, legC, OUTLINE);
        if (shorts) {
            // 短裤：大腿上段套一截裤子
            float tq = 0.42f, cx = 2 * mx - (hx + ax) / 2, cy = 2 * my - (hy + ay) / 2;
            float qx = (1 - tq) * (1 - tq) * hx + 2 * tq * (1 - tq) * cx + tq * tq * ax;
            float qy = (1 - tq) * (1 - tq) * hy + 2 * tq * (1 - tq) * cy + tq * tq * ay;
            bar(c, hx, hy - 4, qx, qy, LW + 3.2f, pants, OUTLINE);
        }
    }

    private void shoeFront(Canvas c, boolean f) {
        c.save();
        c.translate(ankX(f) + (f ? 1 : -1), ankY(f) + 6);
        if (f) c.scale(-1, 1);
        c.rotate(-cur[f ? FSP : OSP]);
        o(c, SH_F, shoes);
        iw(c, SH_F_H);
        c.restore();
    }

    private void torsoFront(Canvas c, float bx, float by) {
        c.save();
        c.translate(bx, 9 + by);
        fill.setColor(shirt);
        c.drawPath(T_F, fill);
        shade.setShader(SH_TF);
        c.drawPath(T_F, shade);
        if (!skirt) {
            fill.setColor(shirtD);
            c.drawPath(HEM_F, fill);
            stroke(c, HEM_FL, OUTLINE, 2.3f);
        }
        stroke(c, T_F, OUTLINE, SW);
        o(c, COLLAR_F, shirtD);
        if (skirt) {
            o(c, SKIRT_F, pants);
            stroke(c, SKIRT_FL, 0x664A2F2B, 1.7f);
        }
        if (scarf) {
            o(c, SCARF_FT, scarfColor);
            iw(c, SCARF_FTL);
            o(c, SCARF_FW, scarfColor);
            iw(c, SCARF_FWL);
        }
        c.restore();
    }

    private void armFront(Canvas c, boolean f, float bx, float by) {
        float sg = f ? 1 : -1;
        float sx = 100 + bx + 21 * sg, sy = 115 + by + cur[SHY];
        int b = f ? FA1 : OA1;
        float a1 = (float) Math.toRadians(cur[b]), l1 = cur[b + 1];
        float a2 = (float) Math.toRadians(cur[b + 2]), l2 = cur[b + 3];
        float ex = sx + sg * sin(a1) * l1, ey = sy + cos(a1) * l1;
        float hx = ex + sg * sin(a2) * l2, hy = ey + cos(a2) * l2;
        limb(c, sx, sy, ex, ey, hx, hy, f && fPoly, AW, shirt, OUTLINE);
        if (cur[f ? OPF : OPO] > 0.5f) handOpen(c, hx, hy, sg * (180 - cur[b + 2]), !f);
        else handClosed(c, hx, hy, skin, OUTLINE);
        if (f && hand != null) handItem(c, hx, hy, 90 - cur[b + 2]);
        if (f && cur[WAV] > 0.05f) waveLines(c, hx, hy);
    }

    private void waveLines(Canvas c, float hx, float hy) {
        int a = (int) (255 * cl(cur[WAV], 0, 1) * (0.6f + 0.4f * sin(t * 9)));
        c.save();
        c.translate(hx, hy);
        stroke(c, WAVE_L, (a << 24) | (OUTLINE & 0xFFFFFF), 2.8f);
        c.restore();
    }

    private boolean hatHides() { return hat == HAT_CAP || hat == HAT_BEANIE || hat == HAT_HELMET; }

    private float tailSway() { return sin(t * 2.1f) * 2.5f + (tailA - 22) * 0.12f; }

    private void headFront(Canvas c, float bx, float by, int fs) {
        c.save();
        c.translate(100 + bx, 110 + by + cur[HDY]);
        c.rotate(cur[HT]);
        c.scale(HS, HS);
        c.translate(-100, -100);
        if (fs < 0) { c.translate(200, 0); c.scale(-1, 1); }   // 头里的东西不跟着镜像
        boolean hid = hatHides();
        hairBackF(c, hid);
        oOval(c, 61, 72, 7, 9, skin);
        oOval(c, 139, 72, 7, 9, skin);
        rf.set(61, 32, 139, 100);
        fill.setColor(skin);
        c.drawOval(rf, fill);
        shade.setShader(SH_HF);
        c.drawOval(rf, shade);
        line.setColor(OUTLINE);
        line.setStrokeWidth(SW);
        c.drawOval(rf, line);
        Face.front(c, fp, rf2, currentMood(), blink, glance, 1, 0, eyeColor, t);
        if (freckles) freckles(c, FRECK_F);
        if (!hid) hairFrontF(c);
        if (glasses) {
            fill.setColor(0x29FFFFFF);
            c.drawCircle(84, 72, 12.5f, fill);
            c.drawCircle(116, 72, 12.5f, fill);
            line.setColor(0xFF3B2A3A);
            line.setStrokeWidth(3);
            c.drawCircle(84, 72, 12.5f, line);
            c.drawCircle(116, 72, 12.5f, line);
            c.drawPath(GL_F, line);
            iw(c, GL_FW);
        }
        if (hat != HAT_NONE) hatFront(c);
        c.restore();
    }

    private void freckles(Canvas c, float[] d) {
        fill.setColor(0xFFC9764A);
        for (int i = 0; i < d.length; i += 2) c.drawCircle(d[i], d[i + 1], 1.4f, fill);
    }

    private void tail(Canvas c, Path p, float px, float py, float ang, int color) {
        c.save();
        c.rotate(ang, px, py);
        o(c, p, color);
        c.restore();
    }

    private void hairBackF(Canvas c, boolean hid) {
        switch (hairStyle) {
            case HAIR_SHORT:
            case HAIR_SPIKY:
                o(c, hat == HAT_CAP ? HB_CAP : HB_SIDE, hair);
                break;
            case HAIR_BOB:
                o(c, HB_BOB, hair);
                break;
            case HAIR_PIGTAIL: {
                float sw = tailSway();
                tail(c, HB_PIGL, 70, 52, sw, hair);
                tail(c, HB_PIGR, 130, 52, -sw, hair);
                break;
            }
            case HAIR_PONY:
                tail(c, HB_PONY, 124, 38, -tailSway() * 0.6f, hair);
                break;
            case HAIR_BUNS:
                if (hid) o(c, HB_SIDE, hair);
                else { oCirc(c, 62, 38, 21, hair); oCirc(c, 138, 38, 21, hair); }
                break;
            case HAIR_BUN:
                if (hid) o(c, HB_SIDE, hair);
                else oCirc(c, 100, 20, 19, hair);
                break;
            case HAIR_CURLY:
                blob(c, hid ? CURL_FBS : CURL_FB, hair, 1.5f);
                break;
            default:
        }
    }

    private void hairFrontF(Canvas c) {
        switch (hairStyle) {
            case HAIR_SHORT: o(c, HF_SHORT, hair); hh(c, HH_SHORT); break;
            case HAIR_SPIKY: o(c, HF_SPIKY, hair); hh(c, HH_SPIKY); break;
            case HAIR_BOB: o(c, HF_BOB, hair); hh(c, HH_BOB); break;
            case HAIR_PIGTAIL:
                o(c, HF_BANG, hair);
                oCirc(c, 68, 52, 5.6f, tieColor); oCirc(c, 132, 52, 5.6f, tieColor);
                hh(c, HH_BANG);
                break;
            case HAIR_BUNS:
                o(c, HF_BANG, hair);
                oCirc(c, 73, 50, 5.2f, tieColor); oCirc(c, 127, 50, 5.2f, tieColor);
                hh(c, HH_BANG); hh(c, HH_BUNS);
                break;
            case HAIR_BUN:
                o(c, HF_BANG, hair);
                oOval(c, 100, 37, 8, 4, tieColor);
                hh(c, HH_BANG); hh(c, HH_BUN);
                break;
            case HAIR_PONY:
                o(c, HF_PONY, hair);
                oCirc(c, 126, 36, 6.2f, tieColor);
                hh(c, HH_PONY);
                break;
            case HAIR_CURLY:
                blob(c, CURL_FF, hair, 1.4f);
                hh(c, HH_CURLY);
                break;
            default:
        }
    }

    private void hatFront(Canvas c) {
        switch (hat) {
            case HAT_CAP:
                o(c, CAP_F, hatColor);
                iw(c, CAP_FW);
                oCirc(c, 100, 23, 4.5f, brim);
                o(c, CAP_FB, brim);
                break;
            case HAT_BEANIE:
                if (hairStyle != HAIR_NONE) o(c, BEA_FRINGE_F, hair);
                o(c, BEA_F, hatColor);
                iw(c, BEA_FW);
                o(c, BEA_CUFF_F, cuff);
                stroke(c, BEA_RIB_F, 0x594A2F2B, 1.4f);
                oCirc(c, 100, 12, 11, Color.WHITE);
                stroke(c, BEA_POM_HL, 0xFFDDDDEE, 2);
                break;
            case HAT_HELMET:
                fill.setColor(hatColor);
                c.drawPath(HEL_F, fill);
                fill.setColor(hatL);
                c.drawPath(HEL_FS, fill);
                shade.setShader(SH_HF);
                c.drawPath(HEL_F, shade);
                stroke(c, HEL_F, OUTLINE, SW);
                o(c, HEL_FR, brim);
                oCirc(c, 60, 78, 9, brim);
                oCirc(c, 140, 78, 9, brim);
                iw(c, HEL_FW);
                break;
            case HAT_CROWN:
                o(c, CROWN_F, 0xFFFFC247);
                oCirc(c, 68, 8, 3.4f, 0xFFFFC247);
                oCirc(c, 100, 2, 3.4f, 0xFFFFC247);
                oCirc(c, 132, 8, 3.4f, 0xFFFFC247);
                oCirc(c, 100, 24, 3.8f, 0xFFEF5B4D);
                iw(c, CROWN_FW);
                break;
            case HAT_CHEF:
                blob(c, CHEF_F, Color.WHITE, 1.6f);
                o(c, CHEF_FB, Color.WHITE);
                stroke(c, CHEF_FL, 0x4D4A2F2B, 1.4f);
                iw(c, CHEF_FW);
                break;
            default:
        }
    }

    // =====================================================================
    // 侧面（朝 +x）：背侧手脚压暗 82% 画在躯干后面，近侧画在前面
    // =====================================================================
    private float legAx, legAy, legKx, legKy, legHx, legHy, legR;

    private void legFK(boolean near) {
        rot(near ? 104 : 99, 157, cur[STILT]);
        legHx = rx; legHy = ry;
        float h = (float) Math.toRadians(cur[near ? HN : HF]), kk = (float) Math.toRadians(cur[near ? KN : KF]);
        legKx = legHx + sin(h) * THIGH;
        legKy = legHy + cos(h) * THIGH;
        float s = h - kk;
        legAx = legKx + sin(s) * SHIN;
        legAy = legKy + cos(s) * SHIN;
        legR = cl(-(float) Math.toDegrees(s) + 14 * (1 - cur[GW]), -40, 125);
    }

    /** 两只脚里最低的那只踩在地上（鞋底 y = 241）。 */
    private float groundDy() {
        float lowest = -1000;
        for (int i = 0; i < 2; i++) {
            legFK(i == 0);
            float r = (float) Math.toRadians(legR), sn = sin(r), cs = cos(r);
            float y1 = -10 * sn + 14 * cs, y2 = 18 * sn + 14 * cs;
            lowest = Math.max(lowest, legAy + Math.max(y1, y2));
        }
        return cl(241 - lowest, -10, 44);
    }

    private void drawSide(Canvas c) {
        float gd = groundDy();
        c.translate(0, cur[SBY] + gd * cur[GW]);
        if (cur[SPD] > 0.05f) stroke(c, SPEED_L, ((int) (115 * cl(cur[SPD], 0, 1)) << 24) | (OUTLINE & 0xFFFFFF), 2.6f);
        legSide(c, false);
        armSide(c, false);
        legSide(c, true);
        c.save();
        c.rotate(cur[STILT], 100, 161);
        torsoSide(c);
        c.restore();
        headSide(c);
        armSide(c, true);
    }

    private void legSide(Canvas c, boolean near) {
        legFK(near);
        int olc = near ? OUTLINE : OL_B;
        limb(c, legHx, legHy, legKx, legKy, legAx, legAy, true, LW, near ? legC : legCB, olc);
        if (shorts) bar(c, legHx, legHy - 4, legHx + (legKx - legHx) * 0.82f, legHy + (legKy - legHy) * 0.82f,
                LW + 3.2f, near ? pants : pantsB, olc);
        c.save();
        c.translate(legAx, legAy);
        c.rotate(legR);
        c.translate(2, 6);
        o(c, SH_S, near ? shoes : shoesB, olc);
        if (near) iw(c, SH_S_H);
        c.restore();
    }

    private void armSide(Canvas c, boolean near) {
        rot(103, 116, cur[STILT]);
        float sx = rx + (near ? 0 : -3), sy = ry + (near ? 0 : 1);
        int b = near ? NA1 : XA1;
        float a1 = (float) Math.toRadians(cur[b]), l1 = cur[b + 1];
        float a2 = (float) Math.toRadians(cur[b + 2]), l2 = cur[b + 3];
        float ex = sx + sin(a1) * l1, ey = sy + cos(a1) * l1;
        float hx = ex + sin(a2) * l2, hy = ey + cos(a2) * l2;
        int olc = near ? OUTLINE : OL_B;
        limb(c, sx, sy, ex, ey, hx, hy, true, AW, near ? shirt : shirtB, olc);
        if (near && cur[SOPN] > 0.5f) handOpen(c, hx, hy, 180 - cur[b + 2], false);
        else handClosed(c, hx, hy, near ? skin : skinB, olc);
        if (near && hand != null && holding) handItem(c, hx, hy, 90 - cur[b + 2]);
    }

    private void torsoSide(Canvas c) {
        c.save();
        c.translate(0, 9);
        if (scarf) {
            c.save();
            c.rotate(-12 * cur[SPD] + sin(t * 18) * 4 * cur[SPD], 88, 108);
            o(c, SCARF_ST, scarfColor);
            c.restore();
        }
        fill.setColor(shirt);
        c.drawPath(T_S, fill);
        shade.setShader(SH_TS);
        c.drawPath(T_S, shade);
        if (!skirt) {
            fill.setColor(shirtD);
            c.drawPath(HEM_S, fill);
            stroke(c, HEM_SL, OUTLINE, 2.3f);
        }
        stroke(c, T_S, OUTLINE, SW);
        o(c, COLLAR_S, shirtD);
        if (skirt) {
            o(c, SKIRT_S, pants);
            stroke(c, SKIRT_SL, 0x664A2F2B, 1.7f);
        }
        if (scarf) {
            o(c, SCARF_SW, scarfColor);
            iw(c, SCARF_SWL);
        }
        c.restore();
    }

    private void headSide(Canvas c) {
        rot(100, 107, cur[STILT]);
        c.save();
        c.translate(rx + 3, ry + 3);
        c.rotate(cur[SHT]);
        c.scale(HS, HS);
        c.translate(-100, -100);
        boolean hid = hatHides();
        hairBackS(c, hid);
        fill.setColor(skin);
        c.drawPath(H_PS, fill);
        shade.setShader(SH_HS);
        c.drawPath(H_PS, shade);
        stroke(c, H_PS, OUTLINE, SW);
        // 耳朵：实心肉色，靠后
        rf.set(73.4f, 70.4f, 88.6f, 89.6f);
        fill.setColor(skin);
        c.drawOval(rf, fill);
        rf.set(76, 74.9f, 84, 86.1f);
        fill.setColor(0x33B5603A);
        c.drawOval(rf, fill);
        stroke(c, EAR_SO, OUTLINE, 3);
        stroke(c, EAR_SI, OUTLINE, 1.7f);
        Face.sideFace(c, fp, rf2, currentMood(), blink, eyeColor, t);
        if (freckles) freckles(c, FRECK_S);
        if (!hid) hairFrontS(c);
        if (glasses) {
            fill.setColor(0x29FFFFFF);
            c.drawCircle(121, 71, 10.5f, fill);
            line.setColor(0xFF3B2A3A);
            line.setStrokeWidth(3);
            c.drawCircle(121, 71, 10.5f, line);
            c.drawLine(110.5f, 69, 94, 69, line);
        }
        if (hat != HAT_NONE) hatSide(c);
        c.restore();
    }

    private float tailLift() { return (tailA - 22) * 0.8f + sin(t * 2.1f) * 2; }

    private void hairBackS(Canvas c, boolean hid) {
        switch (hairStyle) {
            case HAIR_SHORT:
            case HAIR_SPIKY:
                o(c, hat == HAT_CAP ? HBS_CAP : HBS_SIDE, hair);
                break;
            case HAIR_BOB:
                o(c, HBS_BOB, hair);
                break;
            case HAIR_PIGTAIL:
                tail(c, HBS_PIG, 78, 54, tailLift(), hair);
                break;
            case HAIR_PONY:
                c.save();
                c.rotate(tailLift(), 78, 40);
                o(c, HBS_PONY, hair);
                hh(c, HHS_PONYT);
                c.restore();
                break;
            case HAIR_BUNS:
                if (hid) o(c, HBS_SIDE, hair);
                else { oCirc(c, 80, 34, 20, hair); oCirc(c, 104, 28, 21, hair); }
                break;
            case HAIR_BUN:
                if (hid) o(c, HBS_SIDE, hair);
                else oCirc(c, 84, 22, 19, hair);
                break;
            case HAIR_CURLY:
                blob(c, hid ? CURL_SBS : CURL_SB, hair, 1.5f);
                break;
            default:
        }
    }

    private void hairFrontS(Canvas c) {
        switch (hairStyle) {
            case HAIR_SHORT: o(c, HFS_SHORT, hair); hh(c, HHS_SHORT); break;
            case HAIR_SPIKY: o(c, HFS_SPIKY, hair); hh(c, HHS_SPIKY); break;
            case HAIR_BOB: o(c, HFS_BOB, hair); hh(c, HHS_BOB); break;
            case HAIR_PIGTAIL:
                o(c, HFS_BANG, hair);
                oCirc(c, 78, 54, 5.6f, tieColor);
                hh(c, HHS_BANG);
                break;
            case HAIR_BUNS:
                o(c, HFS_BANG, hair);
                oCirc(c, 90, 42, 5.2f, tieColor);
                hh(c, HHS_BUNS);
                break;
            case HAIR_BUN:
                o(c, HFS_BANG, hair);
                oCirc(c, 86, 40, 5, tieColor);
                hh(c, HHS_BUN);
                break;
            case HAIR_PONY:
                o(c, HFS_PONY, hair);
                oCirc(c, 80, 40, 6.2f, tieColor);
                hh(c, HHS_PONY);
                break;
            case HAIR_CURLY:
                blob(c, CURL_SF, hair, 1.4f);
                hh(c, HHS_CURLY);
                break;
            default:
        }
    }

    private void hatSide(Canvas c) {
        switch (hat) {
            case HAT_CAP:
                o(c, CAP_SB, brim);
                o(c, CAP_S, hatColor);
                iw(c, CAP_SW);
                oCirc(c, 100, 23, 4.5f, brim);
                break;
            case HAT_BEANIE:
                if (hairStyle != HAIR_NONE) o(c, BEA_FRINGE_S, hair);
                o(c, BEA_S, hatColor);
                iw(c, BEA_SW);
                o(c, BEA_CUFF_S, cuff);
                stroke(c, BEA_RIB_S, 0x594A2F2B, 1.4f);
                oCirc(c, 100, 12, 11, Color.WHITE);
                break;
            case HAT_HELMET:
                fill.setColor(hatColor);
                c.drawPath(HEL_S, fill);
                fill.setColor(hatL);
                c.drawPath(HEL_SS, fill);
                shade.setShader(SH_HS);
                c.drawPath(HEL_S, shade);
                stroke(c, HEL_S, OUTLINE, SW);
                o(c, HEL_SR, brim);
                oCirc(c, 82, 80, 10, brim);
                iw(c, HEL_SW);
                break;
            case HAT_CROWN:
                c.save();
                c.rotate(6, 100, 34);
                o(c, CROWN_S, 0xFFFFC247);
                oCirc(c, 72, 10, 3.2f, 0xFFFFC247);
                oCirc(c, 102, 4, 3.4f, 0xFFFFC247);
                oCirc(c, 130, 12, 3.2f, 0xFFFFC247);
                oCirc(c, 104, 25, 3.6f, 0xFFEF5B4D);
                c.restore();
                break;
            case HAT_CHEF:
                blob(c, CHEF_S, Color.WHITE, 1.6f);
                o(c, CHEF_SB, Color.WHITE);
                stroke(c, CHEF_SL, 0x4D4A2F2B, 1.4f);
                break;
            default:
        }
    }

    // =====================================================================
    // 静态形状（设定集的 SVG 路径，坐标：头 = 头部零件坐标，下巴在 (100,100)；身体 = 躯干坐标）
    // =====================================================================
    /** 只认绝对坐标的 M L H V Q C Z（加相对 m l），类加载时解析一次。 */
    static Path P(String d) {
        Path p = new Path();
        int n = d.length(), i = 0;
        char cmd = 'M';
        float x = 0, y = 0;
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
            int cnt = cmd == 'Q' ? 4 : cmd == 'C' ? 6 : cmd == 'H' || cmd == 'V' ? 1 : 2;
            for (int k = 0; k < cnt; k++) {
                while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',')) i++;
                int s = i;
                if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++;
                boolean dot = false;
                while (i < n) {
                    char q = d.charAt(i);
                    if (q >= '0' && q <= '9') i++;
                    else if (q == '.' && !dot) { dot = true; i++; }
                    else break;
                }
                v[k] = Float.parseFloat(d.substring(s, i));
            }
            switch (cmd) {
                case 'M': p.moveTo(v[0], v[1]); x = v[0]; y = v[1]; cmd = 'L'; break;
                case 'm': x += v[0]; y += v[1]; p.moveTo(x, y); cmd = 'l'; break;
                case 'L': p.lineTo(v[0], v[1]); x = v[0]; y = v[1]; break;
                case 'l': x += v[0]; y += v[1]; p.lineTo(x, y); break;
                case 'H': x = v[0]; p.lineTo(x, y); break;
                case 'V': y = v[0]; p.lineTo(x, y); break;
                case 'Q': p.quadTo(v[0], v[1], v[2], v[3]); x = v[2]; y = v[3]; break;
                case 'C': p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]); x = v[4]; y = v[5]; break;
                default:
            }
        }
        return p;
    }

    private static final int OL_B = dark(OUTLINE, 0.82f);

    // 头 / 躯干 / 鞋 / 手
    private static final Path H_PS = P("M100 32 C124 32 139 46 139 65 C139 69 142 72 140 76 C139 79 136 80 135 83 C131 98 118 101 100 101 C76 101 62 87 62 66 C62 46 78 32 100 32Z");
    private static final Path EAR_SO = P("M85 70.6 Q73.6 69.4 73.4 80 Q73.8 90.6 84 89.6");
    private static final Path EAR_SI = P("M83.6 74.6 Q78.4 76.2 79 81.2 Q79.6 84.6 83.4 84.4");
    private static final Path T_F = P("M78 98 Q100 92 122 98 L128 150 Q100 158 72 150Z");
    private static final Path T_S = P("M85 98 Q103 92 119 99 Q124 126 119 152 Q101 158 83 152 Q79 126 85 98Z");
    private static final Path HEM_F = P("M75.3 139 Q100 146 124.7 139 L128 150 Q100 158 72 150Z");
    private static final Path HEM_FL = P("M76.5 139.6 Q100 146 123.5 139.6");
    private static final Path HEM_S = P("M81.4 140 Q101 146 121.6 140 Q121 146 119 152 Q101 158 83 152 Q81.6 146 81.4 140Z");
    private static final Path HEM_SL = P("M82 140.6 Q101 146 121 140.6");
    private static final Path COLLAR_F = P("M83 98 Q100 114 117 98 Q100 104 83 98Z");
    private static final Path COLLAR_S = P("M97 98 Q108 109 119 100 Q108 101 97 98Z");
    private static final Path SKIRT_F = P("M76 134 Q100 142 124 134 L140 168 Q100 180 60 168Z");
    private static final Path SKIRT_FL = P("M86 141 L80 172 M100 144 L100 176 M114 141 L120 172");
    private static final Path SKIRT_S = P("M84 134 Q104 142 122 134 L136 168 Q104 180 68 168Z");
    private static final Path SKIRT_SL = P("M94 141 L88 172 M106 144 L104 176 M118 140 L124 170");
    private static final Path SCARF_FT = P("M108 112 L119 112 L121 142 L108 144Z");
    private static final Path SCARF_FTL = P("M109 128 L120 128");
    private static final Path SCARF_FW = P("M80 97 Q100 114 120 97 L122 110 Q100 126 78 110Z");
    private static final Path SCARF_FWL = P("M84 106 L82 116 M96 112 L95 122 M108 111 L107 121");
    private static final Path SCARF_ST = P("M86 106 Q70 110 62 128 L72 134 Q76 122 90 118Z");
    private static final Path SCARF_SW = P("M84 98 Q102 104 120 98 L121 110 Q102 117 83 110Z");
    private static final Path SCARF_SWL = P("M93 103 L92 113 M105 105 L104 115");
    private static final Path SH_F = P("M-15.5 0 Q-15.5 -10.5 0 -10.5 Q15.5 -10.5 15.5 0 Q15.5 8 0 8 Q-15.5 8 -15.5 0Z");
    private static final Path SH_F_H = P("M-9 -4.5 Q-4 -8 2 -7.6 M-13 4 Q0 9 13 4");
    private static final Path SH_S = P("M-14 -8 Q-14 -16.5 -3.5 -16.5 L6 -14 Q22.5 -10.5 22.5 1 Q22.5 8 14 8 L-9.5 8 Q-14 8 -14 0Z");
    private static final Path SH_S_H = P("M-11.5 4.5 L20 4.5 M6 -11.5 Q13 -9.5 15.5 -4.5");
    private static final Path HO_FING = new Path();
    private static final Path WAVE_L = P("M15 -20 Q25 -8 19 8 M22 -30 Q36 -12 28 12 M-14 -22 Q-20 -10 -17 2");
    private static final Path SPEED_L = P("M24 113 L44 113 M16 127 L40 127 M26 141 L42 141");
    private static final Path HO_FILL = P("M-6.5 -12 L-5.5 -6 M0 -14 L0 -7 M6.5 -12 L5.5 -6");
    private static final Path GL_F = P("M96.5 71 Q100 68 103.5 71 M71.5 70 L62 67 M128.5 70 L138 67");
    private static final Path GL_FW = P("M76 66 Q80 62 85 62");
    private static final float[] FRECK_F = {69, 79, 75, 77, 80, 80, 131, 79, 125, 77, 120, 80};
    private static final float[] FRECK_S = {116, 80, 122, 79, 110, 79};

    // 头发（正面）
    private static final Path HB_SIDE = P("M62 62 Q58 78 66 88 L70 66Z M138 62 Q142 78 134 88 L130 66Z");
    private static final Path HB_CAP = P("M62 60 Q56 78 68 88 Q66 74 72 62Z M138 60 Q144 78 132 88 Q134 74 128 62Z");
    private static final Path HF_SPIKY = P("M60 64 Q56 40 76 32 L80 20 L91 29 L100 16 L110 29 L121 20 L125 32 Q146 40 140 64 Q138 52 126 44 Q116 52 98 46 Q84 52 74 44 Q64 50 60 64Z");
    private static final Path HH_SPIKY = P("M74 44 Q78 37 86 34");
    private static final Path HF_SHORT = P("M60 64 Q54 36 80 28 Q100 21 120 28 Q146 36 140 64 Q138 52 126 44 Q116 52 98 46 Q84 52 74 44 Q64 50 60 64Z");
    private static final Path HH_SHORT = P("M73 43 Q78 34 88 31");
    private static final Path HB_BOB = P("M62 54 Q50 90 66 104 Q76 100 76 84 L74 56Z M138 54 Q150 90 134 104 Q124 100 124 84 L126 56Z");
    private static final Path HF_BOB = P("M58 66 Q54 24 100 22 Q146 24 142 66 Q140 58 134 52 L130 57 L122 53 L114 56 L106 51 L94 51 L86 56 L78 53 L70 57 L66 52 Q60 58 58 66Z");
    private static final Path HH_BOB = P("M72 41 Q78 32 90 29");
    private static final Path HF_BANG = P("M61 66 Q58 38 100 33 Q142 38 139 66 Q134 50 122 47 Q112 52 100 47 Q88 52 78 47 Q66 50 61 66Z");
    private static final Path HH_BANG = P("M72 42 Q77 37 85 36");
    private static final Path HH_BUNS = P("M48 36 Q49 28 56 24 M124 34 Q125 26 132 22");
    private static final Path HH_BUN = P("M90 14 Q93 7 101 5");
    private static final Path HB_PIGL = P("M74 46 Q34 36 30 76 Q30 98 44 110 Q42 84 64 66Z");
    private static final Path HB_PIGR = P("M126 46 Q166 36 170 76 Q170 98 156 110 Q158 84 136 66Z");
    private static final Path HB_PONY = P("M114 34 Q158 12 162 58 Q160 86 140 98 Q150 62 128 46Z");
    private static final Path HF_PONY = P("M60 66 Q56 38 84 30 Q112 24 134 36 Q144 48 140 66 Q134 52 120 49 Q106 58 92 47 Q80 55 72 53 Q64 58 60 66Z");
    private static final Path HH_PONY = P("M74 44 Q78 37 86 34 M138 30 Q146 28 151 34");
    private static final float[] CURL_FB = {60, 56, 14, 66, 38, 15, 84, 27, 16, 104, 23, 16, 122, 28, 16, 136, 40, 15, 141, 58, 14};
    private static final float[] CURL_FBS = {60, 60, 12, 141, 62, 12};
    private static final float[] CURL_FF = {75, 45, 12, 95, 41, 13, 117, 44, 12, 133, 54, 9, 66, 57, 8};
    private static final Path HH_CURLY = P("M89 35 Q92 32 97 31 M70 40 Q72 37 76 36");
    // 头发（侧面）
    private static final Path HBS_SIDE = P("M66 58 Q58 80 70 92 L82 76Z");
    private static final Path HBS_CAP = P("M66 62 Q56 80 70 92 L80 74Z");
    private static final Path HFS_SPIKY = P("M62 70 Q56 36 92 30 L96 18 L106 28 L116 18 L120 31 Q140 36 141 56 Q128 46 118 48 Q108 56 96 48 Q86 54 80 50 Q76 62 80 72 Q68 80 62 70Z");
    private static final Path HHS_SPIKY = P("M86 39 Q91 33 99 32");
    private static final Path HFS_SHORT = P("M62 70 Q55 34 96 27 Q132 26 141 56 Q128 46 118 48 Q108 56 96 48 Q86 54 80 50 Q76 62 80 72 Q68 80 62 70Z");
    private static final Path HHS_SHORT = P("M84 38 Q90 31 100 30");
    private static final Path HBS_BOB = P("M66 54 Q52 90 70 103 Q86 101 90 86 L88 56Z");
    private static final Path HFS_BOB = P("M60 72 Q54 26 100 22 Q138 24 142 56 L136 52 L132 58 L124 53 L116 58 L110 51 Q96 50 88 54 Q82 64 86 78 Q70 84 60 72Z");
    private static final Path HHS_BOB = P("M80 36 Q88 28 100 27");
    private static final Path HFS_BANG = P("M62 70 Q58 38 100 32 Q136 36 140 56 Q126 46 112 50 Q94 56 82 50 Q74 60 80 74 Q66 78 62 70Z");
    private static final Path HHS_BANG = P("M84 40 Q90 34 99 33");
    private static final Path HHS_BUNS = P("M93 22 Q96 14 104 12");
    private static final Path HHS_BUN = P("M74 18 Q77 10 85 8");
    private static final Path HBS_PIG = P("M80 50 Q42 44 38 80 Q38 102 52 112 Q48 86 72 68Z");
    private static final Path HBS_PONY = P("M82 36 Q38 16 30 62 Q30 94 56 108 Q48 80 70 60Z");
    private static final Path HHS_PONYT = P("M42 44 Q46 36 54 33");
    private static final Path HFS_PONY = P("M62 70 Q56 40 86 32 Q118 26 136 42 Q142 50 138 62 Q126 50 110 52 Q96 58 84 52 Q78 62 82 74 Q66 80 62 70Z");
    private static final Path HHS_PONY = P("M94 36 Q99 33 107 33");
    private static final float[] CURL_SB = {66, 62, 15, 64, 46, 15, 74, 33, 16, 92, 26, 16, 112, 27, 16, 128, 37, 14};
    private static final float[] CURL_SBS = {66, 64, 13, 68, 78, 10};
    private static final float[] CURL_SF = {100, 42, 13, 118, 44, 12, 133, 52, 9, 82, 46, 11};
    private static final Path HHS_CURLY = P("M94 35 Q97 32 102 31");
    // 帽子
    private static final Path CAP_F = P("M60 58 Q58 26 100 22 Q142 26 140 58 Q100 50 60 58Z");
    private static final Path CAP_FW = P("M100 23 Q90 38 88 52 M100 23 Q110 38 112 52");
    private static final Path CAP_FB = P("M64 55 Q100 66 136 55 Q132 48 100 48 Q68 48 64 55Z");
    private static final Path CAP_S = P("M62 64 Q56 26 100 22 Q138 24 142 54 Q104 50 62 64Z");
    private static final Path CAP_SW = P("M100 23 Q86 36 80 54");
    private static final Path CAP_SB = P("M112 50 Q140 46 158 56 Q156 64 142 62 Q126 58 112 60Z");
    private static final Path BEA_FRINGE_F = P("M66 54 L70 60 L78 56 L86 59 L94 54 L106 54 L114 59 L122 56 L130 60 L134 54Z");
    private static final Path BEA_F = P("M58 52 Q58 14 100 12 Q142 14 142 52 Q100 44 58 52Z");
    private static final Path BEA_FW = P("M82 17 Q76 34 72 46 M118 17 Q124 34 128 46");
    private static final Path BEA_CUFF_F = P("M58 52 Q100 62 142 52 L142 40 Q100 50 58 40Z");
    private static final Path BEA_RIB_F = P("M72 46 L72 56 M86 49 L86 59 M100 51 L100 61 M114 49 L114 59 M128 46 L128 56");
    private static final Path BEA_POM_HL = P("M94 9 Q98 5 103 6");
    private static final Path BEA_FRINGE_S = P("M112 52 L116 61 L124 55 L132 62 L140 54Z");
    private static final Path BEA_S = P("M60 54 Q58 14 100 12 Q142 14 142 50 Q100 46 60 54Z");
    private static final Path BEA_SW = P("M84 18 Q76 34 72 46");
    private static final Path BEA_CUFF_S = P("M60 54 Q100 62 142 50 L142 38 Q100 48 60 42Z");
    private static final Path BEA_RIB_S = P("M76 47 L76 57 M92 50 L92 60 M108 51 L108 61 M124 48 L124 58");
    private static final Path HEL_F = P("M 55 59 Q 51 9 100 7 Q 149 9 145 59 Q 100 47 55 59Z");
    private static final Path HEL_FS = P("M 92 8 Q 90 29 92 49.5 Q 100 48.6 108 49.5 Q 110 29 108 8 Q 100 7 92 8Z");
    private static final Path HEL_FR = P("M 55 59 Q 100 47 145 59 Q 147 65 143 67 Q 100 55 57 67 Q 53 65 55 59Z");
    private static final Path HEL_FW = P("M 68 27 Q 74 17 86 12");
    private static final Path HEL_S = P("M 58 65 Q 52 9 102 7 Q 146 11 146 51 Q 100 45 58 65Z");
    private static final Path HEL_SS = P("M 94 8 Q 122 9 136 25 L 129 32 Q 116 20 93 18Z");
    private static final Path HEL_SR = P("M 58 65 Q 100 45 146 51 Q 149 55 147 59 Q 102 53 61 73 Q 55 71 58 65Z");
    private static final Path HEL_SW = P("M 70 27 Q 76 17 88 12");
    private static final Path CROWN_F = P("M72 36 L68 8 L85 22 L100 2 L115 22 L132 8 L128 36 Q100 30 72 36Z");
    private static final Path CROWN_FW = P("M76 30 L74 16");
    private static final Path CROWN_S = P("M76 36 L72 10 L88 22 L102 4 L116 22 L130 12 L126 37 Q100 30 76 36Z");
    private static final float[] CHEF_F = {76, 10, 18, 124, 10, 18, 100, -1, 22, 88, 4, 15, 112, 4, 15};
    private static final Path CHEF_FB = P("M62 42 Q100 33 138 42 L136 20 Q100 13 64 20Z");
    private static final Path CHEF_FL = P("M80 21 L80 37 M100 18 L100 35 M120 21 L120 37");
    private static final Path CHEF_FW = P("M66 6 Q70 -2 80 -4");
    private static final float[] CHEF_S = {80, 9, 18, 120, 12, 17, 100, -1, 21};
    private static final Path CHEF_SB = P("M62 46 Q100 34 140 40 L138 21 Q100 13 66 22Z");
    private static final Path CHEF_SL = P("M84 20 L84 40 M104 17 L104 37 M122 19 L122 38");

    // 阴影（本地坐标里的外框）
    private static final Shader SH_HF = shading(61, 32, 139, 100);
    private static final Shader SH_HS = shading(62, 32, 141, 101);
    private static final Shader SH_TF = shading(72, 95, 128, 154);
    private static final Shader SH_TS = shading(81, 95, 121.5f, 155);

    static {
        RectF r = new RectF();
        Matrix m = new Matrix();
        float[][] f = {{-6.5f, -8, 3.4f, 6, -24}, {0, -10, 3.4f, 6.4f, 0}, {6.5f, -8, 3.4f, 6, 24}, {-9.5f, 1, 3.4f, 5.4f, -62}};
        Path tmp = new Path();
        for (float[] e : f) {
            tmp.reset();
            r.set(e[0] - e[2], e[1] - e[3], e[0] + e[2], e[1] + e[3]);
            tmp.addOval(r, Path.Direction.CW);
            m.setRotate(e[4], e[0], e[1]);
            tmp.transform(m);
            HO_FING.addPath(tmp);
        }
    }

    // =====================================================================
    // 五官：小人和小动物共用（设定集的表情表：竖椭圆实心眼 + 两颗高光、腮红、暖棕细线嘴）
    // =====================================================================
    static final class Face {
        private Face() { }

        private static final int BLUSH = 0x80FF7F96, MO = 0xFF7A2E3A, TG = 0xFFFF8FA3;
        // 眼睛种类：0 普通 1 大 2 闪亮 3 笑眯（^） 4 犯困（半闭） 5 吓呆（白眼小瞳孔）
        // 下标就是 mood：CALM JOY EXCITED GLUM OUCH WOW HMM DOZE BRAVE
        private static final int[] ET = {0, 3, 2, 1, 5, 1, 0, 4, 0};
        private static final float[] EY = {72, 73, 72, 73, 72, 72, 71, 74, 72};
        private static final float[] EXO = {0, 0, 0, 0, 0, 0, 1.5f, 0, 0};
        private static final float[] SEY = {71, 72, 71, 72, 71, 71, 70, 73, 71};
        private static final float[] SEX = {121, 121, 121, 121, 121, 121, 122.5f, 121, 121};

        private static final Path[] BROW = {
                P("M77 62 Q84 58 91 61 M109 61 Q116 58 123 62"),
                P("M77 61 Q84 56 91 60 M109 60 Q116 56 123 61"),
                P("M76 58 Q84 52 92 57 M108 57 Q116 52 124 58"),
                P("M76 63 Q84 61 91 56 M124 63 Q116 61 109 56"),
                P("M76 61 Q84 59 91 54 M124 61 Q116 59 109 54"),
                P("M77 56 Q84 50 91 55 M109 55 Q116 50 123 56"),
                P("M77 63 L91 63 M109 58 Q116 52 123 57"),
                P("M77 64 Q84 62 91 64 M109 64 Q116 62 123 64"),
                P("M76 59 L92 63 M124 59 L108 63")};
        private static final Path[] SBROW = {
                P("M112 61 Q120 57 128 60"),
                P("M112 60 Q120 55 128 59"),
                P("M112 58 Q120 52 129 57"),
                P("M111 63 Q119 61 128 55"),
                P("M111 60 Q119 58 128 53"),
                P("M112 57 Q120 51 128 56"),
                P("M112 56 Q120 51 128 56"),
                P("M112 63 Q120 61 128 63"),
                P("M111 57 L128 63")};
        // 线条嘴（CALM GLUM OUCH HMM BRAVE），张嘴的另有路径
        private static final Path[] MOUTH = {
                P("M94 85 Q100 91 106 85"), null, null,
                P("M93 91 Q100 83 107 91"),
                P("M91 90 Q95 85 99 90 Q103 95 108 89"), null,
                P("M92 87 Q96 83 100 87 Q104 91 108 87"), null,
                P("M92 85 Q100 90 109 82")};
        private static final Path[] SMOUTH = {
                P("M121 87 Q128 92 134 86"), null, null,
                P("M125 92 Q131 85 137 91"),
                P("M123 91 Q127 86 131 91 Q135 96 139 90"), null,
                P("M123 89 Q127 85 131 89 Q135 93 139 88"), null,
                P("M124 88 Q132 92 139 83")};
        private static final Path M_JOY = P("M90 82 Q100 101 110 82Z"), T_JOY = P("M95 93 Q100 88 105 93 Q100 98 95 93Z");
        private static final Path M_EXC = P("M86 80 Q100 108 114 80Z"), T_EXC = P("M93 95 Q100 88 107 95 Q100 102 93 95Z");
        private static final Path SM_JOY = P("M117 84 Q125 99 133 84Z"), ST_JOY = P("M121 92 Q125 88 129 92 Q125 96 121 92Z");
        private static final Path SM_EXC = P("M115 82 Q125 104 135 82Z"), ST_EXC = P("M120 94 Q125 88 130 94 Q125 99 120 94Z");
        private static final Path SPARK = P("M0 -9.5 L2.5 -2.5 L10 0 L2.5 2.5 L0 9.5 L-2.5 2.5 L-10 0 L-2.5 -2.5Z");
        private static final Path TEAR = P("M0 0 Q-5 8 0 13 Q5 8 0 0Z");
        private static final Path QMARK = P("M0 -12 Q0 -24 9 -24 Q18 -24 18 -16 Q18 -10 9 -6 L9 0");
        private static final Path ZZ1 = P("M0 0 L10 0 L0 12 L10 12"), ZZ2 = P("M0 0 L7 0 L0 9 L7 9");
        private static final Path E_C = P("M-6.5 2.5 Q0 -7 6.5 2.5");
        private static final Path E_Z = new Path();

        static {
            E_Z.moveTo(-5.5f, 0);
            E_Z.arcTo(new RectF(-5.5f, -5.5f, 5.5f, 5.5f), 180, -180);
            E_Z.close();
        }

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
            float s = r / 43f;
            c.save();
            c.translate(cx, cy);
            c.scale(s, s);
            c.translate(-100, -76);
            front(c, p, rf, mood, blink, glance, 1 - 0.22f * (1 - front), 4 * (1 - front), eyeColor, t);
            c.restore();
        }

        /** 纯侧脸（朝 +x，一只眼）：cx,cy = 眼睛中心，r = 头半径（按 46 设计）。 */
        static void side(Canvas c, Paint p, RectF rf, float cx, float cy, float r, int mood, float blink, float t, int eyeColor) {
            float s = r / 43f;
            c.save();
            c.translate(cx, cy);
            c.scale(s, s);
            c.translate(-121, -71);
            sideFace(c, p, rf, mood, blink, eyeColor, t);
            c.restore();
        }

        private static void fillP(Paint p, int col) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
        }

        private static void strokeP(Paint p, int col, float w) {
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(col);
            p.setStrokeWidth(w);
        }

        /** 一只眼：type 见 ET；b = 睁眼程度（眨眼）；k = 横向压缩（3/4 脸远侧那只）。 */
        private static void eye(Canvas c, Paint p, RectF rf, int type, float x, float y, float b, float k, int col) {
            if (type == 3) {
                c.save(); c.translate(x, y); c.scale(k, 1);
                strokeP(p, OUTLINE, 3);
                c.drawPath(E_C, p);
                c.restore();
                return;
            }
            if (type == 4) {
                c.save(); c.translate(x, y); c.scale(k, 1);
                fillP(p, col);
                c.drawPath(E_Z, p);
                strokeP(p, OUTLINE, 3);
                c.drawLine(-7, 0, 7, 0, p);
                c.restore();
                return;
            }
            float rx = type == 0 ? 5 : type == 1 ? 6.2f : type == 2 ? 6.4f : 7.4f;
            float ry = type == 0 ? 6.6f : type == 1 ? 7.6f : type == 2 ? 7.8f : 7.4f;
            if (b < 0.3f) {
                strokeP(p, OUTLINE, 3);
                c.drawLine(x - rx * k, y + 1, x + rx * k, y + 1, p);
                return;
            }
            if (type == 5) {
                rf.set(x - rx * k, y - ry * b, x + rx * k, y + ry * b);
                fillP(p, Color.WHITE);
                c.drawOval(rf, p);
                strokeP(p, OUTLINE, 2);
                c.drawOval(rf, p);
                fillP(p, col);
                c.drawCircle(x + 0.5f * k, y + 0.5f * b, 2.4f, p);
                return;
            }
            fillP(p, col);
            rf.set(x - rx * k, y - ry * b, x + rx * k, y + ry * b);
            c.drawOval(rf, p);
            if (b > 0.6f) {
                p.setColor(Color.WHITE);
                if (type == 0) {
                    c.drawCircle(x - 1.6f * k, y - 2.4f * b, 2.1f, p);
                    c.drawCircle(x + 1.8f * k, y + 2.4f * b, 1, p);
                } else if (type == 1) {
                    c.drawCircle(x - 2 * k, y - 2.8f * b, 2.8f, p);
                    c.drawCircle(x + 2.4f * k, y + 3 * b, 1.4f, p);
                } else {
                    c.drawCircle(x - 2.2f * k, y - 3 * b, 3, p);
                    c.drawCircle(x + 2.6f * k, y + 2.8f * b, 1.7f, p);
                    c.drawCircle(x + 3 * k, y - 3.5f * b, 1, p);
                }
            }
        }

        private static void spark(Canvas c, Paint p, float x, float y, float s) {
            c.save();
            c.translate(x, y);
            c.scale(s, s);
            fillP(p, 0xFFFFD35A);
            c.drawPath(SPARK, p);
            strokeP(p, 0xFFE0A020, 1.2f / s);
            c.drawPath(SPARK, p);
            c.restore();
        }

        private static void drop(Canvas c, Paint p, float x, float y, float s) {
            c.save();
            c.translate(x, y);
            c.scale(s, s);
            fillP(p, 0xFF9ADCFF);
            c.drawPath(TEAR, p);
            strokeP(p, 0xFF4FA8DC, 1.3f);
            c.drawPath(TEAR, p);
            c.restore();
        }

        private static void openMouth(Canvas c, Paint p, Path m, Path tg) {
            fillP(p, MO);
            c.drawPath(m, p);
            strokeP(p, OUTLINE, 2.3f);
            c.drawPath(m, p);
            fillP(p, TG);
            c.drawPath(tg, p);
        }

        private static void ovalMouth(Canvas c, Paint p, RectF rf, float x, float y, float rx, float ry) {
            rf.set(x - rx, y - ry, x + rx, y + ry);
            fillP(p, MO);
            c.drawOval(rf, p);
            strokeP(p, OUTLINE, 2.3f);
            c.drawOval(rf, p);
        }

        private static void bandage(Canvas c, Paint p, RectF rf, float x, float y, boolean lines) {
            c.save();
            c.rotate(-22, x + 9, y + 4);
            rf.set(x, y, x + 18, y + 8);
            fillP(p, 0xFFFFD9A8);
            c.drawRoundRect(rf, 4, 4, p);
            strokeP(p, OUTLINE, 1.7f);
            c.drawRoundRect(rf, 4, 4, p);
            if (lines) {
                p.setStrokeWidth(1);
                c.drawLine(x + 6, y + 1.5f, x + 6, y + 6.5f, p);
                c.drawLine(x + 12, y + 1.5f, x + 12, y + 6.5f, p);
            }
            c.restore();
        }

        private static void question(Canvas c, Paint p, float x, float y) {
            strokeP(p, OUTLINE, 3.4f);
            c.save();
            c.translate(x, y);
            c.drawPath(QMARK, p);
            fillP(p, OUTLINE);
            c.drawCircle(9, 7, 2.3f, p);
            c.restore();
        }

        private static void zz(Canvas c, Paint p, float x, float y, float t) {
            float f = (t * 0.45f) % 1;
            int a = (int) (255 * Math.min(1, Math.min(f * 5, (1 - f) * 3)));
            c.save();
            c.translate(x, y - f * 8);
            strokeP(p, (a << 24) | (OUTLINE & 0xFFFFFF), 3.2f);
            c.drawPath(ZZ1, p);
            c.translate(14, -16);
            p.setStrokeWidth(2.6f);
            c.drawPath(ZZ2, p);
            c.restore();
        }

        /** 正脸，头部零件坐标（头中心 100,66，眼睛 y72）。far = 左眼横向压缩，sh = 五官整体右移。 */
        static void front(Canvas c, Paint p, RectF rf, int mood, float blink, float glance, float far, float sh, int eyeColor, float t) {
            if (mood < 0 || mood > 8) mood = 0;
            c.save();
            c.translate(sh, 0);
            fillP(p, BLUSH);
            rf.set(72 - 7.5f * far, 79.8f, 72 + 7.5f * far, 88.2f);
            c.drawOval(rf, p);
            rf.set(120.5f, 79.8f, 135.5f, 88.2f);
            c.drawOval(rf, p);
            float gx = glance * 1.6f, ey = EY[mood], xo = EXO[mood];
            int et = ET[mood];
            float b = mood == WOW || mood == OUCH ? Math.max(blink, 0.5f) : blink;
            eye(c, p, rf, et, 84 + xo + gx * far, ey, b, far, eyeColor);
            eye(c, p, rf, et, 116 + xo + gx, ey, b, 1, eyeColor);
            strokeP(p, OUTLINE, 2.7f);
            c.drawPath(BROW[mood], p);
            switch (mood) {
                case JOY: openMouth(c, p, M_JOY, T_JOY); break;
                case EXCITED:
                    openMouth(c, p, M_EXC, T_EXC);
                    spark(c, p, 152, 61.5f, 0.9f + 0.18f * (float) Math.sin(t * 7));
                    spark(c, p, 50, 63, 0.66f + 0.14f * (float) Math.sin(t * 7 + 2));
                    break;
                case WOW: ovalMouth(c, p, rf, 100, 88, 5, 6.5f); break;
                case DOZE:
                    ovalMouth(c, p, rf, 100, 88, 3.2f, 4);
                    zz(c, p, 146, 38, t);
                    break;
                default:
                    strokeP(p, OUTLINE, 2.3f);
                    c.drawPath(MOUTH[mood], p);
            }
            if (mood == GLUM) drop(c, p, 78, 82 + Math.abs((float) Math.sin(t * 1.6f)) * 2.5f, 1);
            else if (mood == HMM) question(c, p, 148, 52 + (float) Math.sin(t * 3) * 1.5f);
            else if (mood == OUCH) drop(c, p, 142, 40 + (float) Math.sin(t * 5) * 1.2f, 1.25f);
            else if (mood == BRAVE) bandage(c, p, rf, 119, 76, true);
            c.restore();
            fillP(p, eyeColor);   // 和老版一样：画完 Paint 留在 FILL
        }

        /** 侧脸，头部零件坐标（眼睛 121,71，鼻尖约 140,75）。 */
        static void sideFace(Canvas c, Paint p, RectF rf, int mood, float blink, int eyeColor, float t) {
            if (mood < 0 || mood > 8) mood = 0;
            fillP(p, BLUSH);
            rf.set(103, 81, 117, 89);
            c.drawOval(rf, p);
            float b = mood == WOW || mood == OUCH ? Math.max(blink, 0.5f) : blink;
            eye(c, p, rf, ET[mood], SEX[mood], SEY[mood], b, 1, eyeColor);
            strokeP(p, OUTLINE, 2.7f);
            c.drawPath(SBROW[mood], p);
            switch (mood) {
                case JOY: openMouth(c, p, SM_JOY, ST_JOY); break;
                case EXCITED:
                    openMouth(c, p, SM_EXC, ST_EXC);
                    spark(c, p, 152, 55.5f, 0.9f + 0.18f * (float) Math.sin(t * 7));
                    break;
                case WOW: ovalMouth(c, p, rf, 131, 89, 4, 5.5f); break;
                case DOZE:
                    ovalMouth(c, p, rf, 131, 89, 3, 3.8f);
                    zz(c, p, 146, 36, t);
                    break;
                default:
                    strokeP(p, OUTLINE, 2.3f);
                    c.drawPath(SMOUTH[mood], p);
            }
            if (mood == GLUM) drop(c, p, 109, 84 + Math.abs((float) Math.sin(t * 1.6f)) * 2.5f, 1);
            else if (mood == HMM) question(c, p, 146, 52 + (float) Math.sin(t * 3) * 1.5f);
            else if (mood == OUCH) drop(c, p, 148, 44 + (float) Math.sin(t * 5) * 1.2f, 1.25f);
            else if (mood == BRAVE) bandage(c, p, rf, 99, 78, false);
            fillP(p, eyeColor);
        }
    }
}
