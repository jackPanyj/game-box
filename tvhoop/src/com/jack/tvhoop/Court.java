package com.jack.tvhoop;

/**
 * 投篮的物理（纯 Java，方便单测）：球按抛物线飞，篮筐前后沿是两个小圆，篮板是一条竖线段。
 * 固定步长推进，所以「预测好球区」和真正投出去的结果完全一样。坐标是 1600×900 的虚拟画布，y 向下。
 */
final class Court {
    static final float G = 1500, STEP = 1 / 240f, BALL_R = 24, RIM_R = 6, FLOOR = 820;
    static final float REL_X = 400, REL_Y = 560, ANGLE = (float) Math.toRadians(58);
    static final int EV_RIM = 1, EV_BOARD = 2, EV_SCORE = 4, EV_FLOOR = 8;
    static final int LEVELS = 5;
    static final String[] NAMES = {"站近一点", "退后一步", "篮筐动起来", "上上下下", "飞快的篮筐"};
    // 每关：篮筐中心 x, y, 左右幅度, 左右周期, 上下幅度, 上下周期
    private static final float[][] LV = {
            {1100, 440, 0, 1, 0, 1},
            {1250, 400, 0, 1, 0, 1},
            {1180, 420, 130, 3.8f, 0, 1},
            {1220, 400, 130, 3.2f, 55, 2.6f},
            {1290, 390, 150, 2.5f, 60, 2.0f},
    };

    static final class Ball {
        float x, y, vx, vy, prevY, rot;
        int touched;          // 碰到过篮筐或篮板
        boolean scored;
        int floorHits;
    }

    final boolean baby;
    float rimW;               // 篮筐半宽（中心到前后沿）；调参面板可以乘倍数
    float moveK = 1;          // 篮筐左右上下摆动的快慢倍数（调参面板）
    int level;
    private final float[] hp = new float[2];

    Court(boolean baby) {
        this.baby = baby;
        rimW = baby ? 64 : 46;
    }

    /** 往返的缓动：-1 → 1 → -1，两头慢中间快。 */
    static float pingPong(float t) {
        float ph = ((t % 2f) + 2f) % 2f;
        return ph < 1 ? -1 + 2 * easeInOutCubic(ph) : 1 - 2 * easeInOutCubic(ph - 1);
    }

    static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }

    void hoopAt(float t, float[] out) {
        float[] l = LV[level];
        t *= moveK;
        out[0] = l[0] + l[2] * pingPong(t / (l[3] / 2));
        out[1] = l[1] + l[4] * pingPong(t / (l[5] / 2) + 0.5f);
    }

    boolean moving() { return LV[level][2] > 0; }

    /** 这一关篮架（含底座）最右能到哪里：双人模式按它把半场缩放到半个屏幕。 */
    float rightEdge() { return LV[level][0] + LV[level][2] + rimW + 14 + 40 + 74; }

    /** 按当前篮筐位置估算刚好进的出手速度。 */
    float perfectSpeed(float t) {
        hoopAt(t, hp);
        float dx = hp[0] - REL_X, dy = REL_Y - hp[1];
        float c = (float) Math.cos(ANGLE), tn = (float) Math.tan(ANGLE);
        return (float) Math.sqrt(G * dx * dx / (2 * c * c * (dx * tn - dy)));
    }

    /** 力量指针 n（0~1）对应的出手速度：0.5 大约正好。 */
    float speedFor(float n, float t) { return perfectSpeed(t) * (0.8f + 0.4f * n); }

    void launch(Ball b, float speed) {
        b.x = REL_X; b.y = REL_Y; b.prevY = REL_Y;
        b.vx = speed * (float) Math.cos(ANGLE); b.vy = -speed * (float) Math.sin(ANGLE);
        b.touched = 0; b.scored = false; b.floorHits = 0;
    }

    /** 推进一个固定步长；t 是这一步对应的关卡时间。返回发生的事件。 */
    int step(Ball b, float t) {
        hoopAt(t, hp);
        float hx = hp[0], hy = hp[1], h = STEP;
        int ev = 0;
        b.vy += G * h;
        // 宝宝模式：球快落到篮筐上方时轻轻往中间吸一点
        if (baby && b.vy > 0 && !b.scored && b.y < hy && hy - b.y < 170 && Math.abs(b.x - hx) < rimW + 50)
            b.vx += (hx - b.x) * 6f * h;
        b.prevY = b.y;
        b.x += b.vx * h; b.y += b.vy * h;
        b.rot += b.vx * h * 0.9f;
        if (hitCircle(b, hx - rimW, hy, RIM_R, 0.5f)) { ev |= EV_RIM; b.touched |= EV_RIM; }
        if (hitCircle(b, hx + rimW, hy, RIM_R, 0.5f)) { ev |= EV_RIM; b.touched |= EV_RIM; }
        if (hitBoard(b, hx + rimW + 14, hy - 165, hy + 25)) { ev |= EV_BOARD; b.touched |= EV_BOARD; }
        if (!b.scored && b.vy > 0 && b.prevY < hy && b.y >= hy && b.x > hx - rimW + RIM_R && b.x < hx + rimW - RIM_R) {
            b.scored = true; ev |= EV_SCORE;
        }
        if (b.y > FLOOR - BALL_R && b.vy > 0) {
            b.y = FLOOR - BALL_R; b.vy *= -0.55f; b.vx *= 0.8f; b.floorHits++;
            if (Math.abs(b.vy) > 60) ev |= EV_FLOOR;
        }
        return ev;
    }

    private static boolean hitCircle(Ball b, float cx, float cy, float r, float e) {
        float dx = b.x - cx, dy = b.y - cy, rr = BALL_R + r, d2 = dx * dx + dy * dy;
        if (d2 >= rr * rr || d2 < 1e-6f) return false;
        float d = (float) Math.sqrt(d2), nx = dx / d, ny = dy / d;
        b.x = cx + nx * rr; b.y = cy + ny * rr;
        float vn = b.vx * nx + b.vy * ny;
        if (vn < 0) { b.vx -= (1 + e) * vn * nx; b.vy -= (1 + e) * vn * ny; return true; }
        return false;
    }

    private static boolean hitBoard(Ball b, float x, float y1, float y2) {
        float cy = Math.max(y1, Math.min(y2, b.y));
        float dx = b.x - x, dy = b.y - cy, rr = BALL_R + 5, d2 = dx * dx + dy * dy;
        if (d2 >= rr * rr || d2 < 1e-6f) return false;
        float d = (float) Math.sqrt(d2), nx = dx / d, ny = dy / d;
        b.x = x + nx * rr; b.y = cy + ny * rr;
        float vn = b.vx * nx + b.vy * ny;
        if (vn < 0) { b.vx -= 1.6f * vn * nx; b.vy -= 1.6f * vn * ny; return true; }
        return false;
    }

    /** 模拟一次出手：0 没进，1 进了（碰过筐或板），2 空心。 */
    int simulate(float n, float t0, Ball tmp) {
        launch(tmp, speedFor(n, t0));
        float t = t0;
        for (int i = 0; i < 700; i++) {
            step(tmp, t);
            t += STEP;
            if (tmp.scored) return tmp.touched == 0 ? 2 : 1;
            if (tmp.vy > 0 && tmp.y > 700) return 0;
            if (tmp.x > 1700 || tmp.x < -100) return 0;
        }
        return 0;
    }

    /** 把力量 0~1 分成 out.length 份，每份都模拟一下，得到好球区。 */
    void zone(float t0, int[] out, Ball tmp) {
        for (int i = 0; i < out.length; i++) out[i] = simulate((i + 0.5f) / out.length, t0, tmp);
    }
}
