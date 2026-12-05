package com.jack.tvenglish;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 小对话的小场景：两个 Toon 小人（打招呼时一个换成大人）加道具。
 * t < 0 是答题前的静止姿势；t >= 0 是答对后过去的秒数，按 action 播放动作：
 *   wave 挥手、give 递东西、thank 接过来鞠一躬、greet_morning 太阳升起 + 挥手、greet_night 月亮星星 + 打哈欠再挥手、
 *   birthday 吹蜡烛、intro 先指自己再指对方、point 指着道具、eat / drink 送到嘴边、like 冒爱心。
 * 场景说不清的情境靠中文读音补足。
 *
 * 坐标：draw 给屏幕像素的中心和宽高；里面进入设计空间，高 300（y 从 -150 到 150，地面 FLOOR），宽按比例。
 * 小人的动作缓动由 Toon 自己做（关节指数逼近）；手里道具的位置用同样的逼近速度跟着手走。
 * 只在 UI 线程用；人物建一次缓存（warm()），画笔、路径、渐变都是静态的，每帧不 new 对象。
 */
final class Scenes {
    private Scenes() { }

    private static final float KID = 190, ADULT = 238, FLOOR = 124, HALF_H = 150;
    private static final int A = 0, B = 1, M = 2;   // 小男孩（"你"）、小女孩、大人

    private static Toon kidA, kidB, adult;
    private static float clock, lastT = -1;
    private static String curAction = "";
    private static boolean useAdult;
    /** 每个人朝向那一侧的手：当前位置（相对脚底、Toon 设计单位、未镜像）和目标位置。 */
    private static final float[] hx = new float[3], hy = new float[3], tx = new float[3], ty = new float[3];
    private static final float[] px = new float[3];
    private static final Toon[] actors = new Toon[3];
    private static final float[] size = {KID, KID, ADULT};
    private static final float[] lean = new float[3];

    // 道具：holder = 拿在谁手里（-1 = 放在场景里的 propX/propY），飞行时从 from 飞到 holder
    private static int holder = -1, flyFrom = -1;
    private static float flyStart, flyDur = 0.4f, propX, propY, propSize = 70, propK = 1, propRot, propPop = 1;
    private static String propKey;

    private static final Paint F = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path CLIP = new Path(), FL = new Path();
    private static final RectF R = new RectF();
    private static final Shader WALL = new LinearGradient(0, -HALF_H, 0, 100, 0xFFFFF8E7, 0xFFFFE6CC, Shader.TileMode.CLAMP);
    private static final Shader DAWN = new LinearGradient(0, -HALF_H, 0, 90, 0xFFFFB199, 0xFFFFE0B2, Shader.TileMode.CLAMP);
    private static final Shader DAY = new LinearGradient(0, -HALF_H, 0, 90, 0xFF81D4FA, 0xFFE1F5FE, Shader.TileMode.CLAMP);
    private static final Shader NIGHT = new LinearGradient(0, -HALF_H, 0, 100, 0xFF1A237E, 0xFF5C6BC0, Shader.TileMode.CLAMP);
    private static final float[] STARS = {-0.42f, -110, -0.3f, -60, -0.12f, -125, 0.05f, -80, 0.18f, -118, 0.4f, -40, -0.46f, -20, 0.27f, -10};
    private static final int[] FLAG = {0xFFEF5350, 0xFFFFCA28, 0xFF42A5F5, 0xFF66BB6A, 0xFFAB47BC};

    static {
        F.setStrokeCap(Paint.Cap.ROUND);
        F.setTextAlign(Paint.Align.CENTER);
        F.setFakeBoldText(true);
    }

    /** 建好三个人（约十几毫秒），标题卡 / 进单元时调；再调是空操作。 */
    static void warm() {
        if (kidA != null) return;
        Toon a = new Toon();
        a.hairStyle = Toon.HAIR_SPIKY; a.hair = 0xFF5D3A1A;
        a.shirt = 0xFF42A5F5; a.pants = 0xFF3F4F8F; a.shorts = true; a.shoes = 0xFFFF8A3D;
        a.face = 1; a.rebuild(); a.snapFace();
        Toon b = new Toon();
        b.hairStyle = Toon.HAIR_PONY; b.hair = 0xFF8D5524; b.tieColor = 0xFFFFEB3B;
        b.shirt = 0xFFFF8FB3; b.pants = 0xFFAB47BC; b.skirt = true; b.shoes = 0xFFE53970;
        b.hatColor = 0xFFFFC107;   // 生日皇冠
        b.face = -1; b.rebuild(); b.snapFace();
        Toon m = new Toon();
        m.hairStyle = Toon.HAIR_BOB; m.hair = 0xFF6D3B1E;
        m.shirt = 0xFF9575CD; m.pants = 0xFF7E57C2; m.skirt = true; m.shoes = 0xFF5E35B1;
        m.face = -1; m.rebuild(); m.snapFace();
        kidA = a; kidB = b; adult = m;
        actors[A] = a; actors[B] = b; actors[M] = m;
    }

    /** 换题时调：直接摆好这个场景的静止姿势（不从上一题的动作缓过来）。 */
    static void reset(String action, String prop) {
        warm();
        lastT = -1;
        curAction = action == null ? "" : action;
        configure(curAction, prop, -1);
        for (int i = 0; i < 20; i++) for (Toon t : actors) t.update(0.05f);
        for (int i = 0; i < 3; i++) { hx[i] = tx[i]; hy[i] = ty[i]; }
    }

    /** 每帧推进人物动作和手的位置。 */
    static void update(float dt) {
        if (kidA == null) return;
        clock += dt;
        for (Toon t : actors) t.update(dt);
        float a = 1 - (float) Math.exp(-11 * dt);   // 和 Toon 关节一样的逼近速度
        for (int i = 0; i < 3; i++) { hx[i] += (tx[i] - hx[i]) * a; hy[i] += (ty[i] - hy[i]) * a; }
    }

    // ------------------------------------------------------------------ 姿势

    private static void base(Toon t, float face) {
        t.pose = Toon.IDLE; t.mood = Toon.MOOD_AUTO; t.holding = false; t.aim = 0; t.face = face; t.hat = Toon.HAT_NONE;
    }

    /** 按 action 和 t 摆姿势（每帧调，只改字段；动作过渡由 Toon 缓动）。顺带算出手的目标位置和道具归属。 */
    private static void configure(String a, String prop, float t) {
        boolean act = t >= 0;
        base(kidA, 1); base(kidB, -1); base(adult, -1);
        for (int i = 0; i < 3; i++) lean[i] = 0;
        useAdult = false;
        px[A] = -110; px[B] = 110; px[M] = 125;
        boolean hasProp = prop != null && !prop.equals("-") && Pics.has(prop);
        propKey = hasProp ? prop : null;
        holder = -1; flyFrom = -1; propSize = 72; propK = 1; propRot = 0; propPop = 1;
        propX = 0; propY = FLOOR - 40;
        switch (a) {
            case "wave":
                if (act) { kidA.pose = Toon.WAVE; if (t > 0.35f) kidB.pose = Toon.WAVE; }
                break;
            case "give":
                px[A] = -92; px[B] = 92;
                kidA.holding = true; kidA.aim = -35;
                holder = A;
                if (act) {
                    if (t < 1.1f) kidA.aim = 0;
                    else { kidA.holding = false; kidA.pose = Toon.HAPPY; }
                    if (t > 0.25f) { kidB.holding = true; kidB.aim = t < 1.4f ? 0 : -35; kidB.mood = Toon.JOY; }
                    if (t > 0.6f) { holder = B; flyFrom = A; flyStart = 0.6f; flyDur = 0.4f; }
                }
                break;
            case "thank":
                px[A] = -92; px[B] = 92;
                kidB.holding = true; kidB.aim = 0;
                holder = B;
                if (act) {
                    if (t > 0.1f) { kidA.holding = true; kidA.aim = t < 0.9f ? 0 : -35; kidA.mood = Toon.JOY; }
                    if (t > 0.45f) { holder = A; flyFrom = B; flyStart = 0.45f; flyDur = 0.4f; }
                    if (t > 0.8f) { kidB.holding = false; kidB.pose = Toon.WAVE; }
                    lean[A] = 18 * bump(t, 0.95f, 0.9f);   // 鞠一躬
                }
                break;
            case "greet_morning":
            case "greet_night":
                useAdult = true;
                px[A] = -170; px[M] = 160;   // 中间留给升起来的太阳
                boolean night = a.equals("greet_night");
                if (act) {
                    if (night && t < 1.1f) { kidA.pose = Toon.SLEEP; kidA.mood = Toon.DOZE; }   // 打个哈欠
                    else kidA.pose = Toon.WAVE;
                    if (t > 0.4f) { adult.pose = Toon.WAVE; adult.mood = Toon.JOY; }
                }
                break;
            case "birthday":
                px[A] = -185; px[B] = 185;
                kidB.hat = Toon.HAT_CROWN;
                propX = -95; propY = FLOOR - 30; propSize = 70;   // 礼物放在地上
                if (act) {
                    kidA.pose = t < 1.2f ? Toon.WAVE : Toon.HAPPY;
                    if (t > 1.2f) kidB.pose = Toon.HAPPY;
                    lean[B] = -14 * bump(t, 0.2f, 0.9f);   // 凑过去吹
                }
                break;
            case "intro":
                if (act) {
                    if (t < 1.1f) { kidA.pose = Toon.THINK; kidA.mood = Toon.JOY; }   // 手放胸口：我（笑着，不冒问号）
                    else { kidA.holding = true; kidA.aim = 6; }   // 再指对方
                    if (t > 1.3f) kidB.pose = Toon.WAVE;
                }
                propSize = 64;
                break;
            case "point":
                px[A] = -185; px[B] = 185;
                propX = 0; propY = FLOOR - 62; propSize = 128;
                if (act) {
                    kidA.holding = true; kidA.aim = propKey != null ? -22 : 4;
                    if (propKey != null) propK = 1 + squash(t - 0.35f);
                    if (t > 0.6f) kidB.pose = Toon.HAPPY;
                }
                break;
            case "eat":
            case "drink": {
                boolean eat = a.equals("eat");
                if (propKey == null && eat) {   // 我饿了：先捂肚子，答对后拿起面包
                    propKey = "bread";
                    if (!act) { kidA.pose = Toon.SAD; kidA.mood = Toon.GLUM; propPop = 0; }
                    else propPop = Ui.outBack(t / 0.35f);
                }
                holder = A; propSize = 64;
                if (!act) { if (kidA.pose != Toon.SAD) { kidA.holding = true; kidA.aim = -35; } }
                else if (t < 1.6f) {
                    kidA.pose = Toon.THINK; kidA.mood = Toon.JOY;   // 送到嘴边
                    float bite = Ui.clamp((t - 0.4f) / 1.0f);
                    if (eat) propK = 1 - 0.35f * bite;
                    else propRot = 35 * bump(t, 0.35f, 1.1f);
                } else {
                    kidA.pose = Toon.HAPPY;
                    if (eat) { holder = -1; propKey = null; }
                    else { kidA.holding = true; kidA.aim = -35; }
                }
                if (act && t > 0.8f) kidB.pose = Toon.HAPPY;
                break;
            }
            case "like":
                px[A] = -175; px[B] = 175;
                propX = 0; propY = FLOOR - 92; propSize = 92;   // 放在小桌子上
                if (act) {
                    kidA.pose = Toon.HAPPY;
                    propK = 1 + squash(t - 0.1f);
                    if (t > 0.5f) kidB.pose = Toon.HAPPY;
                }
                break;
            default:
                if (act) kidA.pose = Toon.WAVE;
        }
        if (useAdult) { kidB.pose = Toon.IDLE; }
        for (int i = 0; i < 3; i++) handTarget(i);
    }

    /** 从 start 开始、持续 dur 秒的一下起伏（0 → 1 → 0，两头缓）。 */
    private static float bump(float t, float start, float dur) {
        float p = (t - start) / dur;
        if (p <= 0 || p >= 1) return 0;
        return (float) Math.sin(Math.PI * Ui.inOutCubic(p));
    }

    /** 挤压回弹的缩放增量（同 GameView.squash）。 */
    private static float squash(float t) {
        if (t < 0 || t > 0.7f) return 0;
        float p = t / 0.7f;
        return (float) (Math.sin(p * Math.PI * 3) * Math.pow(1 - p, 1.6)) * 0.2f;
    }

    /** 朝向那一侧手的目标位置（相对脚底，Toon 设计单位，朝右为正），对应 Toon.targets() 里的手臂参数。 */
    private static void handTarget(int i) {
        Toon t = actors[i];
        float x, y;
        if (t.holding) {
            double r = Math.toRadians(t.aim);
            x = 19 + 48 * (float) Math.cos(r); y = -126 - 48 * (float) Math.sin(r);
        } else if (t.pose == Toon.THINK) { x = 9; y = -125; }
        else if (t.pose == Toon.WAVE) { x = 65; y = -189; }
        else if (t.pose == Toon.HAPPY) { x = 57; y = -202; }
        else if (t.pose == Toon.SAD) { x = 6; y = -97; }
        else { x = 34; y = -81; }
        tx[i] = x; ty[i] = y;
    }

    // ------------------------------------------------------------------ 画

    /** 画场景：屏幕像素中心 (cx, cy)、宽高 w × h；t < 0 静止，t >= 0 是答对后的秒数。 */
    static void draw(Canvas c, String action, String prop, float t, float cx, float cy, float w, float h) {
        warm();
        if (action == null) action = "";
        if (!action.equals(curAction)) reset(action, prop);
        configure(action, prop, t);
        // 一次性的小动作（落地压扁、跳一下）在 t 越过某个时刻时触发
        if (t >= 0) {
            if (action.equals("eat") || action.equals("drink")) {
                for (int k = 0; k < 3; k++) { float at = 0.55f + k * 0.3f; if (lastT < at && t >= at) kidA.land(0.35f); }
            } else if (action.equals("birthday")) {
                if (lastT < 0.5f && t >= 0.5f) kidB.jump(0.6f);
            } else if (action.equals("point") && propKey == null) {
                if (lastT < 0.45f && t >= 0.45f) kidB.jump(1);
            } else if (action.equals("give") || action.equals("thank")) {
                int to = action.equals("give") ? B : A;
                if (lastT < 1.0f && t >= 1.0f) actors[to].land(0.5f);
            }
        }
        lastT = t;

        float k = h / (HALF_H * 2);
        float dw = w / k;
        c.save();
        c.translate(cx, cy);
        c.scale(k, k);
        R.set(-dw / 2, -HALF_H, dw / 2, HALF_H);
        CLIP.reset();
        CLIP.addRoundRect(R, 34, 34, Path.Direction.CW);
        c.save();
        c.clipPath(CLIP);
        backdrop(c, action, t, dw);
        // 场景里的东西（桌子、蛋糕、放在地上的道具）
        if (action.equals("birthday")) cake(c, 0, FLOOR, t);
        if (action.equals("like")) table(c, 0, FLOOR, 110);
        if (holder < 0 && propKey != null && !action.equals("intro")) drawProp(c, propX, propY, propSize * propK, propRot);
        // 人
        drawActor(c, A, t);
        drawActor(c, useAdult ? M : B, t);
        // 飞在两人之间的道具
        if (holder >= 0 && flyFrom >= 0 && propKey != null && t < flyStart + flyDur) {
            float p = Ui.outCubic((t - flyStart) / flyDur);
            float x0 = handX(flyFrom), y0 = handY(flyFrom) - propSize * 0.3f;
            float x1 = handX(holder), y1 = handY(holder) - propSize * 0.3f;
            drawProp(c, Ui.lerp(x0, x1, p), Ui.lerp(y0, y1, p) - 36 * (float) Math.sin(Math.PI * p), propSize, 0);
        }
        overlay(c, action, prop, t, dw);
        c.restore();
        c.restore();
    }

    private static float handX(int i) { return px[i] + actors[i].face * hx[i] * size[i] / 218f; }

    private static float handY(int i) { return FLOOR + hy[i] * size[i] / 218f; }

    private static void drawActor(Canvas c, int i, float t) {
        Toon toon = actors[i];
        c.save();
        if (lean[i] != 0) c.rotate(lean[i] * toon.face, px[i], FLOOR);
        toon.draw(c, px[i], FLOOR, size[i]);
        boolean inHand = holder == i && propKey != null && (flyFrom < 0 || t >= flyStart + flyDur);
        if (inHand && propPop > 0.01f) {
            float s = propSize * propK * propPop;
            drawProp(c, handX(i), handY(i) - s * 0.3f, s, propRot * toon.face);
        }
        c.restore();
    }

    private static void drawProp(Canvas c, float x, float y, float s, float rot) {
        if (s < 1) return;
        if (rot != 0) { c.save(); c.rotate(rot, x, y); }
        Pics.draw(c, propKey, x, y, s);
        if (rot != 0) c.restore();
    }

    // ------------------------------------------------------------------ 背景

    private static void fillRect(Canvas c, float l, float t, float r, float b, Shader sh, int col) {
        F.setStyle(Paint.Style.FILL);
        F.setShader(sh);
        F.setColor(col);
        R.set(l, t, r, b);
        c.drawRect(R, F);
        F.setShader(null);
    }

    private static void backdrop(Canvas c, String a, float t, float dw) {
        float l = -dw / 2, r = dw / 2;
        if (a.equals("greet_morning")) {
            float up = t < 0 ? 0 : Ui.outCubic(t / 1.6f);
            fillRect(c, l, -HALF_H, r, HALF_H, DAWN, 0xFFFFFFFF);
            fillRect(c, l, -HALF_H, r, HALF_H, DAY, ((int) (255 * up) << 24) | 0xFFFFFF);
            // 太阳：答题前刚露头，答对后升起来
            float sx = 0, sy = 70 - 150 * up, sr = 46;
            c.save();
            c.rotate(clock * 12, sx, sy);
            for (int i = 0; i < 12; i++) {
                c.rotate(30, sx, sy);
                Pics.ln(c, sx, sy - sr - 12, sx, sy - sr - 28, 7, 0xFFFFB300);
            }
            c.restore();
            Pics.circ(c, sx, sy, sr, 0xFFFFD54F);
            Pics.cheek(c, sx - 24, sy + 10, 7);
            Pics.cheek(c, sx + 24, sy + 10, 7);
            Pics.fc(c, sx - 14, sy - 6, 4.5f, Pics.INK);
            Pics.fc(c, sx + 14, sy - 6, 4.5f, Pics.INK);
            Pics.arc(c, sx - 12, sy - 6, sx + 12, sy + 14, 20, 140, 4, Pics.INK);
            hills(c, l, r, 0xFF81C784, 0xFF66BB6A);
        } else if (a.equals("greet_night")) {
            fillRect(c, l, -HALF_H, r, HALF_H, NIGHT, 0xFFFFFFFF);
            for (int i = 0; i < STARS.length; i += 2) {
                float tw = 0.75f + 0.25f * (float) Math.sin(clock * 3 + i);
                Pics.star(c, STARS[i] * dw, STARS[i + 1], 9 * tw, 0xFFFFF59D);
            }
            // 月牙
            float mx = dw * 0.4f, my = -96;
            Pics.circ(c, mx, my, 38, 0xFFFFF176);
            Pics.fc(c, mx + 20, my - 16, 34, 0xFF26308A);   // 用接近夜空的颜色咬掉一块
            hills(c, l, r, 0xFF3949AB, 0xFF283593);
        } else {
            fillRect(c, l, -HALF_H, r, HALF_H, WALL, 0xFFFFFFFF);
            if (a.equals("birthday")) {
                // 彩旗
                F.setStyle(Paint.Style.STROKE);
                F.setStrokeWidth(3);
                F.setColor(Pics.INK);
                c.drawLine(l, -118, r, -118, F);
                F.setStyle(Paint.Style.FILL);
                int n = (int) (dw / 56);
                for (int i = 0; i < n; i++) {
                    float x = l + 28 + i * 56;
                    float sw = (float) Math.sin(clock * 2 + i) * 3;
                    Pics.tri(c, x - 18, -118, x + 18, -118, x + sw, -86, FLAG[i % FLAG.length]);
                }
            } else {
                // 窗户
                Pics.rr(c, -70, -126, 70, -30, 12, 0xFFB3E5FC);
                Pics.thin(c, 0, -126, 0, -30, 5, Pics.INK);
                Pics.thin(c, -70, -78, 70, -78, 5, Pics.INK);
                Pics.fc(c, -30, -104, 12, 0xCCFFFFFF);
                Pics.fc(c, -16, -108, 14, 0xCCFFFFFF);
            }
            // 地板
            fillRect(c, l, FLOOR - 16, r, HALF_H, null, 0xFFE8C9A0);
            fillRect(c, l, FLOOR - 16, r, FLOOR - 10, null, 0xFFD7B48A);
        }
    }

    private static void hills(Canvas c, float l, float r, int back, int front) {
        FL.reset();
        FL.moveTo(l, 80);
        FL.quadTo(l * 0.5f, 30, 0, 72);
        FL.quadTo(r * 0.5f, 34, r, 76);
        FL.lineTo(r, HALF_H);
        FL.lineTo(l, HALF_H);
        FL.close();
        F.setStyle(Paint.Style.FILL);
        F.setColor(back);
        c.drawPath(FL, F);
        fillRect(c, l, FLOOR - 18, r, HALF_H, null, front);
    }

    private static void table(Canvas c, float x, float floor, float w) {
        Pics.rr(c, x - 10, floor - 60, x + 10, floor, 4, 0xFFA1887F);
        Pics.rr(c, x - w / 2, floor - 72, x + w / 2, floor - 56, 8, 0xFFBCAAA4);
    }

    /** 生日蛋糕放在桌上，三根蜡烛；答对后被吹灭，冒几缕烟。 */
    private static void cake(Canvas c, float x, float floor, float t) {
        table(c, x, floor, 150);
        float top = floor - 72;
        Pics.rr(c, x - 62, top - 52, x + 62, top, 14, 0xFFF8BBD0);
        Pics.rr(c, x - 46, top - 88, x + 46, top - 50, 12, 0xFFFFF3E0);
        for (int i = -2; i <= 2; i++) Pics.fc(c, x + i * 24, top - 30, 6, i % 2 == 0 ? 0xFFEF5350 : 0xFF42A5F5);
        float out = t < 0 ? 0 : Ui.outCubic((t - 0.55f) / 0.3f);
        for (int i = -1; i <= 1; i++) {
            float cx = x + i * 26, cy = top - 88;
            Pics.rr(c, cx - 5, cy - 34, cx + 5, cy, 3, i == 0 ? 0xFF81D4FA : 0xFFFFCC80);
            float fk = (1 - out) * (0.85f + 0.15f * (float) Math.sin(clock * 17 + i * 2));
            if (fk > 0.02f) {
                FL.reset();
                FL.moveTo(cx, cy - 34 - 26 * fk);
                FL.quadTo(cx + 11 * fk, cy - 44, cx, cy - 38);
                FL.quadTo(cx - 11 * fk, cy - 44, cx, cy - 34 - 26 * fk);
                F.setStyle(Paint.Style.FILL);
                F.setColor(0xFFFF9800);
                c.drawPath(FL, F);
                Pics.fc(c, cx, cy - 42, 4 * fk, 0xFFFFF59D);
            }
            if (t > 0.8f && t < 2.6f) {
                float p = (t - 0.8f) / 1.8f;
                int al = (int) (150 * (1 - p));
                Pics.fc(c, cx + (float) Math.sin(p * 6 + i) * 6, cy - 44 - p * 60, 6 + p * 10, (al << 24) | 0xBDBDBD);
            }
        }
    }

    // ------------------------------------------------------------------ 前景小效果

    private static void overlay(Canvas c, String a, String prop, float t, float dw) {
        if (t < 0) {
            if ((a.equals("eat")) && kidA.pose == Toon.SAD) rumble(c, px[A] + 34, FLOOR - 82);
            return;
        }
        if (a.equals("like")) hearts(c, 0, FLOOR - 140, t, 6);
        else if (a.equals("eat") || a.equals("drink")) { if (t > 1.5f) hearts(c, px[A] + 20, FLOOR - 190, t - 1.5f, 3); }
        else if (a.equals("thank")) { if (t > 1.0f) hearts(c, px[A] + 30, FLOOR - 200, t - 1.0f, 3); }
        else if (a.equals("greet_night") && t < 1.4f) zzz(c, px[A] + 46, FLOOR - 196, t);
        else if (a.equals("intro") && propKey != null) {
            // 头顶冒一个说话气泡，里面是道具（I have big eyes. → 眼睛）
            float pk = Ui.outBack(t / 0.35f);
            float bx = px[A] + 74, by = FLOOR - 222;
            c.save();
            c.scale(pk, pk, bx - 30, by + 40);
            Pics.tri(c, bx - 34, by + 26, bx - 52, by + 58, bx - 10, by + 30, 0xFFFFFFFF);
            Pics.rr(c, bx - 52, by - 40, bx + 52, by + 36, 30, 0xFFFFFFFF);
            Pics.draw(c, propKey, bx, by - 2, propSize);
            c.restore();
        } else if (a.equals("point") && propKey != null) {
            float p = Ui.clamp((t - 0.3f) / 0.5f);
            if (p > 0 && p < 1) {
                int al = (int) (255 * (1 - p));
                for (int i = 0; i < 4; i++) {
                    float ang = (float) (i * Math.PI / 2 + 0.6f);
                    float rr = 70 + 30 * Ui.outCubic(p);
                    Pics.star(c, propX + (float) Math.cos(ang) * rr, propY + (float) Math.sin(ang) * rr * 0.8f, 9, (al << 24) | 0xFFD54F);
                }
            }
        }
    }

    /** 往上飘、渐隐的爱心（位置全由 t 算出来，不用粒子对象）。 */
    private static void hearts(Canvas c, float x, float y, float t, int n) {
        for (int i = 0; i < n; i++) {
            float p = (t * 0.7f + i / (float) n) % 1f;
            if (t * 0.7f < i / (float) n) continue;   // 一颗一颗冒出来
            float k = Ui.outBack(Math.min(1, p * 5));
            int al = (int) (255 * (1 - p));
            float hx0 = x + (i - (n - 1) / 2f) * 34 + (float) Math.sin(p * 7 + i) * 10;
            Pics.heartP(hx0, y - p * 90, 17 * k);
            F.setStyle(Paint.Style.FILL);
            F.setColor((al << 24) | 0xFF5277);
            c.drawPath(Pics.P, F);
        }
    }

    private static void zzz(Canvas c, float x, float y, float t) {
        for (int i = 0; i < 3; i++) {
            float p = Ui.clamp((t - i * 0.25f) / 0.9f);
            if (p <= 0 || p >= 1) continue;
            F.setStyle(Paint.Style.FILL);
            F.setColor(((int) (255 * (1 - p)) << 24) | 0xFFFFFF);
            F.setTextSize(22 + i * 6);
            c.drawText("z", x + i * 16, y - i * 16 - p * 24, F);
        }
    }

    /** 肚子咕咕叫的小波浪线。 */
    private static void rumble(Canvas c, float x, float y) {
        F.setStyle(Paint.Style.STROKE);
        F.setStrokeWidth(3.5f);
        F.setColor(Pics.INK);
        for (int i = 0; i < 2; i++) {
            float yy = y + i * 14 + (float) Math.sin(clock * 8 + i) * 2;
            FL.reset();
            FL.moveTo(x, yy);
            FL.quadTo(x + 7, yy - 7, x + 14, yy);
            FL.quadTo(x + 21, yy + 7, x + 28, yy);
            c.drawPath(FL, F);
        }
        F.setStyle(Paint.Style.FILL);
    }
}
