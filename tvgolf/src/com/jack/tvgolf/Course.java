package com.jack.tvgolf;

/**
 * 18 个球洞的数据和小球物理。纯 Java，不依赖 Android，方便在电脑上单独跑模拟测试。
 * 坐标都在 1600×900 的虚拟画布上，球场区域大约是 x 160～1440、y 200～820。
 */
final class Course {
    static final float BALL_R = 12, CUP_R = 19, PIPE_R = 22, HUB_R = 16, BLADE_R = 8;
    static final float MAX_SPEED = 1450;

    static final class Hole {
        String name;
        int par;
        float teeX, teeY, cupX, cupY;
        float[][] outlines = new float[0][];   // 球场外圈（可以有好几块），多边形 x,y,x,y...
        float[][] blocks = new float[0][];     // 场内的木头障碍，多边形
        float[] posts = new float[0];          // 弹弹柱：x, y, r
        float[] sand = new float[0];           // 沙坑矩形：x1, y1, x2, y2
        float[] water = new float[0];          // 水塘矩形
        float[] slopes = new float[0];         // 坡：x1, y1, x2, y2, ax, ay（加速度）
        float[] mills = new float[0];          // 风车：cx, cy, 叶片长, 角速度（弧度/秒）
        float[] movers = new float[0];         // 移动挡板：ax, ay, bx, by, r, 周期, 相位
        float[] pipes = new float[0];          // 传送水管：入口 x, y, 出口 x, y

        Hole outline(float... p) { outlines = add(outlines, p); return this; }
        Hole rectOutline(float x1, float y1, float x2, float y2) { return outline(x1, y1, x2, y1, x2, y2, x1, y2); }
        Hole block(float... p) { blocks = add(blocks, p); return this; }
        Hole rectBlock(float x1, float y1, float x2, float y2) { return block(x1, y1, x2, y1, x2, y2, x1, y2); }
        Hole post(float x, float y, float r) { posts = cat(posts, x, y, r); return this; }
        Hole sand(float x1, float y1, float x2, float y2) { sand = cat(sand, x1, y1, x2, y2); return this; }
        Hole water(float x1, float y1, float x2, float y2) { water = cat(water, x1, y1, x2, y2); return this; }
        Hole slope(float x1, float y1, float x2, float y2, float ax, float ay) { slopes = cat(slopes, x1, y1, x2, y2, ax, ay); return this; }
        Hole mill(float cx, float cy, float len, float w) { mills = cat(mills, cx, cy, len, w); return this; }
        Hole mover(float ax, float ay, float bx, float by, float r, float period, float phase) { movers = cat(movers, ax, ay, bx, by, r, period, phase); return this; }
        Hole pipe(float ix, float iy, float ex, float ey) { pipes = cat(pipes, ix, iy, ex, ey); return this; }

        private static float[][] add(float[][] a, float[] p) {
            float[][] b = new float[a.length + 1][];
            System.arraycopy(a, 0, b, 0, a.length);
            b[a.length] = p;
            return b;
        }

        private static float[] cat(float[] a, float... p) {
            float[] b = new float[a.length + p.length];
            System.arraycopy(a, 0, b, 0, a.length);
            System.arraycopy(p, 0, b, a.length, p.length);
            return b;
        }
    }

    private static Hole hole(String name, int par, float tx, float ty, float cx, float cy) {
        Hole h = new Hole();
        h.name = name; h.par = par; h.teeX = tx; h.teeY = ty; h.cupX = cx; h.cupY = cy;
        return h;
    }

    /** 18 个洞，全部在代码里设计。前 9 洞简单，后 9 洞机关多一些。 */
    static Hole[] build() {
        Hole[] H = new Hole[18];
        H[0] = hole("直直的小路", 2, 330, 500, 1240, 500).rectOutline(220, 380, 1380, 620);
        H[1] = hole("拐个弯", 3, 320, 670, 1130, 330)
                .outline(200, 560, 1000, 560, 1000, 220, 1260, 220, 1260, 780, 200, 780);
        H[2] = hole("软软的沙坑", 3, 320, 500, 1260, 500).rectOutline(200, 300, 1400, 700)
                .sand(640, 390, 960, 610);
        H[3] = hole("小水塘", 3, 300, 400, 1280, 400).rectOutline(180, 240, 1420, 760)
                .water(560, 240, 960, 560);
        H[4] = hole("斜斜坡", 3, 320, 500, 1280, 500).rectOutline(200, 300, 1400, 700)
                .slope(520, 300, 780, 700, 0, 240).slope(900, 300, 1160, 700, 0, -240);
        H[5] = hole("大风车", 3, 320, 500, 1270, 500).rectOutline(200, 340, 1400, 660)
                .rectBlock(780, 340, 820, 430).rectBlock(780, 570, 820, 660)
                .mill(800, 500, 125, 1.6f);
        H[6] = hole("弹弹柱", 3, 300, 500, 1270, 500).rectOutline(200, 240, 1400, 760)
                .post(600, 380, 34).post(600, 620, 34).post(800, 500, 40).post(1000, 380, 34).post(1000, 620, 34);
        H[7] = hole("传送水管", 3, 300, 500, 1300, 380)
                .rectOutline(180, 260, 700, 740).rectOutline(900, 260, 1420, 740)
                .pipe(600, 500, 1000, 500);
        H[8] = hole("移动挡板", 3, 320, 500, 1270, 500).rectOutline(200, 330, 1400, 670)
                .mover(720, 420, 720, 580, 46, 2.6f, 0f).mover(1000, 580, 1000, 420, 46, 2.2f, 0.3f);
        H[9] = hole("Z 字弯", 4, 300, 290, 1300, 700)
                .outline(200, 200, 1060, 200, 1060, 600, 1400, 600, 1400, 800, 880, 800, 880, 380, 200, 380)
                .slope(880, 380, 1060, 600, 0, 200);
        H[10] = hole("沙坑和水塘", 4, 280, 340, 1320, 330).rectOutline(180, 220, 1420, 780)
                .water(540, 220, 780, 560).sand(900, 560, 1120, 780).rectBlock(1180, 220, 1220, 560);
        H[11] = hole("双风车", 4, 280, 500, 1320, 500).rectOutline(180, 330, 1420, 670)
                .rectBlock(560, 330, 600, 430).rectBlock(560, 570, 600, 670)
                .rectBlock(1000, 330, 1040, 430).rectBlock(1000, 570, 1040, 670)
                .mill(580, 500, 120, 1.4f).mill(1020, 500, 120, -1.9f);
        H[12] = hole("钻石阵", 3, 290, 500, 1310, 500)
                .outline(400, 220, 1200, 220, 1420, 440, 1420, 560, 1200, 780, 400, 780, 180, 560, 180, 440)
                .block(800, 380, 920, 500, 800, 620, 680, 500)
                .post(560, 330, 26).post(560, 670, 26).post(1040, 330, 26).post(1040, 670, 26);
        H[13] = hole("水管迷宫", 4, 260, 340, 1340, 700)
                .rectOutline(160, 200, 620, 480).rectOutline(160, 560, 1000, 820).rectOutline(1080, 200, 1440, 820)
                .pipe(540, 340, 240, 690).pipe(920, 690, 1160, 300)
                .mover(580, 630, 580, 750, 32, 2.4f, 0f);
        H[14] = hole("滑滑梯", 3, 320, 500, 1300, 500).rectOutline(200, 300, 1400, 700)
                .slope(450, 300, 600, 700, 0, 260).slope(650, 300, 800, 700, 0, -260)
                .slope(850, 300, 1000, 700, 0, 260).slope(1050, 300, 1200, 700, 0, -260)
                .mover(925, 400, 925, 600, 30, 2.0f, 0f);
        H[15] = hole("风车城堡", 4, 320, 320, 320, 680).rectOutline(200, 200, 1400, 800)
                .rectBlock(200, 440, 1150, 560)
                .mill(1275, 500, 110, 1.5f)
                .mover(700, 620, 700, 740, 30, 2.4f, 0f);
        H[16] = hole("小岛果岭", 3, 330, 500, 1250, 500).rectOutline(180, 200, 1420, 800)
                .water(560, 200, 1000, 450).water(560, 550, 1000, 800)
                .water(1000, 200, 1420, 300).water(1000, 700, 1420, 800);
        H[17] = hole("大结局", 5, 280, 300, 1320, 700).rectOutline(160, 200, 1440, 820)
                .rectBlock(560, 200, 600, 640).rectBlock(1000, 380, 1040, 820)
                .mill(580, 730, 100, 1.5f)
                .slope(600, 200, 1000, 820, 0, -120)
                .mover(800, 300, 800, 540, 34, 3.0f, 0f)
                .sand(1250, 420, 1440, 560)
                .pipe(800, 770, 1150, 640);
        return H;
    }

    // ================================================================ 物理

    static final int ROLLING = 0, STOPPED = 1, SUNK = 2, WATER = 3, PIPE = 4;

    static final class Ball {
        float x, y, vx, vy, restT;
        int pipe = -1;          // 进了哪根水管
        float hitWall, hitBump; // 这一帧撞墙 / 撞弹弹柱的力度（给音效用）
        boolean lip;            // 太快了从洞边擦过
        boolean onSand;
    }

    static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }

    /** 移动挡板在 t 秒时的位置，结果写进 out[0..1]。 */
    static void moverPos(float[] m, int i, float t, float[] out) {
        float period = m[i + 5], phase = m[i + 6];
        float u = t / period + phase;
        u -= (float) Math.floor(u);
        float tri = u < 0.5f ? u * 2 : 2 - u * 2;
        float e = easeInOutCubic(tri);
        out[0] = m[i] + (m[i + 2] - m[i]) * e;
        out[1] = m[i + 1] + (m[i + 3] - m[i + 1]) * e;
    }

    private static final float[] tmp = new float[2], tmp2 = new float[2];

    static boolean inRect(float[] r, int i, float x, float y) {
        return x >= r[i] && x <= r[i + 2] && y >= r[i + 1] && y <= r[i + 3];
    }

    static boolean inPoly(float[] p, float x, float y) {
        boolean in = false;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) {
            float xi = p[i], yi = p[i + 1], xj = p[j], yj = p[j + 1];
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) in = !in;
        }
        return in;
    }

    /** 球心能不能待在这里：在某块球场里面，并且不在障碍里面。 */
    static boolean legal(Hole h, float x, float y) {
        boolean in = false;
        for (float[] o : h.outlines) if (inPoly(o, x, y)) { in = true; break; }
        if (!in) return false;
        for (float[] b : h.blocks) if (inPoly(b, x, y)) return false;
        return true;
    }

    static boolean inWater(Hole h, float x, float y) {
        for (int i = 0; i < h.water.length; i += 4) if (inRect(h.water, i, x, y)) return true;
        return false;
    }

    /** 和一条线段碰撞（线段本身可以在动：wvx/wvy 是线段在接触点的速度）。返回碰撞时的法向速度。 */
    private static float seg(Ball b, float x1, float y1, float x2, float y2, float rad, float e, float wvx, float wvy) {
        float dx = x2 - x1, dy = y2 - y1, len2 = dx * dx + dy * dy;
        float t = len2 == 0 ? 0 : ((b.x - x1) * dx + (b.y - y1) * dy) / len2;
        t = Math.max(0, Math.min(1, t));
        float px = x1 + dx * t, py = y1 + dy * t;
        float nx = b.x - px, ny = b.y - py, d2 = nx * nx + ny * ny;
        if (d2 >= rad * rad) return -1;
        float d = (float) Math.sqrt(d2);
        if (d < 1e-4f) {
            float len = (float) Math.sqrt(len2);
            nx = -dy / len; ny = dx / len;
        } else { nx /= d; ny /= d; }
        b.x = px + nx * rad; b.y = py + ny * rad;
        float rvx = b.vx - wvx, rvy = b.vy - wvy, vn = rvx * nx + rvy * ny;
        if (vn < 0) {
            rvx -= (1 + e) * vn * nx; rvy -= (1 + e) * vn * ny;
            // 沿墙方向稍微损失一点
            float tx = -ny, ty = nx, vt = rvx * tx + rvy * ty;
            rvx -= vt * tx * 0.04f; rvy -= vt * ty * 0.04f;
            b.vx = rvx + wvx; b.vy = rvy + wvy;
            return -vn;
        }
        return 0;
    }

    private static float circle(Ball b, float cx, float cy, float r, float e, float mvx, float mvy) {
        float nx = b.x - cx, ny = b.y - cy, rad = r + BALL_R, d2 = nx * nx + ny * ny;
        if (d2 >= rad * rad) return -1;
        float d = (float) Math.sqrt(d2);
        if (d < 1e-4f) { nx = 1; ny = 0; } else { nx /= d; ny /= d; }
        b.x = cx + nx * rad; b.y = cy + ny * rad;
        float rvx = b.vx - mvx, rvy = b.vy - mvy, vn = rvx * nx + rvy * ny;
        if (vn < 0) {
            rvx -= (1 + e) * vn * nx; rvy -= (1 + e) * vn * ny;
            b.vx = rvx + mvx; b.vy = rvy + mvy;
            return -vn;
        }
        return 0;
    }

    private static void polyWalls(Ball b, float[] p, float e) {
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) {
            float v = seg(b, p[j], p[j + 1], p[i], p[i + 1], BALL_R, e, 0, 0);
            if (v > b.hitWall) b.hitWall = v;
        }
    }

    /**
     * 推进 dt 秒。t 是这一帧开始时这一洞的计时（风车、移动挡板按它转）。
     * 返回 ROLLING / STOPPED / SUNK / WATER / PIPE。
     */
    static int step(Hole h, Ball b, float t, float dt, boolean baby) {
        b.hitWall = 0; b.hitBump = 0; b.lip = false;
        float speed = (float) Math.hypot(b.vx, b.vy);
        int n = Math.max(1, Math.min(60, (int) Math.ceil(speed * dt / 3f)));
        // 风车、挡板也会推静止的球，所以至少走几步
        n = Math.max(n, 4);
        float sub = dt / n;
        for (int k = 0; k < n; k++) {
            float tt = t + sub * k;
            float px = b.x, py = b.y;
            // 地面：坡、沙、摩擦
            float ax = 0, ay = 0;
            boolean onSlope = false;
            for (int i = 0; i < h.slopes.length; i += 6) {
                if (inRect(h.slopes, i, b.x, b.y)) { ax += h.slopes[i + 4]; ay += h.slopes[i + 5]; onSlope = true; }
            }
            b.onSand = false;
            for (int i = 0; i < h.sand.length; i += 4) if (inRect(h.sand, i, b.x, b.y)) b.onSand = true;
            float dcx = h.cupX - b.x, dcy = h.cupY - b.y, dc = (float) Math.hypot(dcx, dcy);
            if (baby && dc < 140 && dc > 1) {   // 宝宝模式：洞口有磁力，把球轻轻吸过去
                float pull = 900 * (1 - dc / 140);
                ax += dcx / dc * pull; ay += dcy / dc * pull;
            }
            b.vx += ax * sub; b.vy += ay * sub;
            float sp = (float) Math.hypot(b.vx, b.vy);
            float lin = b.onSand ? 2.6f : 0.62f, con = b.onSand ? 260 : 62;
            if (baby && dc < 140) { lin += 1.2f; }
            float dec = (lin * sp + con) * sub;
            if (dec >= sp) { b.vx = 0; b.vy = 0; } else { b.vx *= (sp - dec) / sp; b.vy *= (sp - dec) / sp; }

            b.x += b.vx * sub; b.y += b.vy * sub;

            // 墙
            for (float[] o : h.outlines) polyWalls(b, o, 0.78f);
            for (float[] o : h.blocks) polyWalls(b, o, 0.78f);
            for (int i = 0; i < h.posts.length; i += 3) {
                float v = circle(b, h.posts[i], h.posts[i + 1], h.posts[i + 2], 0.95f, 0, 0);
                if (v > b.hitBump) b.hitBump = v;
            }
            // 风车：中间的轴 + 4 片会转的叶片
            for (int i = 0; i < h.mills.length; i += 4) {
                float cx = h.mills[i], cy = h.mills[i + 1], len = h.mills[i + 2], w = h.mills[i + 3];
                float v = circle(b, cx, cy, HUB_R, 0.7f, 0, 0);
                if (v > b.hitWall) b.hitWall = v;
                float a0 = tt * w;
                for (int q = 0; q < 4; q++) {
                    double a = a0 + q * Math.PI / 2;
                    float ex = cx + (float) Math.cos(a) * len, ey = cy + (float) Math.sin(a) * len;
                    // 叶片在接触点的速度 = ω × r，用球的位置近似接触点
                    float rx = b.x - cx, ry = b.y - cy;
                    float r = (float) Math.hypot(rx, ry);
                    if (r > len + BALL_R + BLADE_R) continue;
                    float wvx = -w * ry, wvy = w * rx;
                    v = seg(b, cx, cy, ex, ey, BALL_R + BLADE_R, 0.6f, wvx, wvy);
                    if (v > b.hitWall) b.hitWall = v;
                }
            }
            // 移动挡板
            for (int i = 0; i < h.movers.length; i += 7) {
                moverPos(h.movers, i, tt, tmp);
                moverPos(h.movers, i, tt + sub, tmp2);
                float mvx = (tmp2[0] - tmp[0]) / sub, mvy = (tmp2[1] - tmp[1]) / sub;
                float v = circle(b, tmp2[0], tmp2[1], h.movers[i + 4], 0.9f, mvx, mvy);
                if (v > b.hitBump) b.hitBump = v;
            }
            // 保险：万一被挤出了球场，退回上一步并反弹
            if (!legal(h, b.x, b.y)) {
                b.x = px; b.y = py;
                if (!legal(h, b.x, b.y)) { b.vx = 0; b.vy = 0; }
                else { b.vx *= -0.5f; b.vy *= -0.5f; }
            }
            // 限速
            sp = (float) Math.hypot(b.vx, b.vy);
            if (sp > MAX_SPEED * 1.2f) { b.vx *= MAX_SPEED * 1.2f / sp; b.vy *= MAX_SPEED * 1.2f / sp; }

            // 洞
            dcx = h.cupX - b.x; dcy = h.cupY - b.y; dc = (float) Math.hypot(dcx, dcy);
            if (dc < CUP_R) {
                float sinkMax = baby ? 900 : 440;
                if (sp < sinkMax) return SUNK;
                if (!b.lip) {   // 太快：从洞边擦过去，拐一点、慢一点
                    b.lip = true;
                    float cross = b.vx * dcy - b.vy * dcx;
                    double rot = (cross > 0 ? 1 : -1) * 0.35;
                    float c = (float) Math.cos(rot), s = (float) Math.sin(rot);
                    float nvx = b.vx * c - b.vy * s, nvy = b.vx * s + b.vy * c;
                    b.vx = nvx * 0.72f; b.vy = nvy * 0.72f;
                }
            }
            // 水
            if (inWater(h, b.x, b.y)) return WATER;
            // 水管
            for (int i = 0, idx = 0; i < h.pipes.length; i += 4, idx++) {
                float dx = h.pipes[i] - b.x, dy = h.pipes[i + 1] - b.y, d = (float) Math.hypot(dx, dy);
                if (baby && d < 90 && d > 1) {   // 宝宝模式：水管口也吸一点
                    b.vx += dx / d * 500 * (1 - d / 90) * sub; b.vy += dy / d * 500 * (1 - d / 90) * sub;
                }
                if (d < PIPE_R - 2) { b.pipe = idx; return PIPE; }
            }
            // 停下
            sp = (float) Math.hypot(b.vx, b.vy);
            boolean pushed = false;
            for (int i = 0; i < h.movers.length; i += 7) {
                moverPos(h.movers, i, tt, tmp);
                if (Math.hypot(tmp[0] - b.x, tmp[1] - b.y) < h.movers[i + 4] + BALL_R + 6) pushed = true;
            }
            for (int i = 0; i < h.mills.length; i += 4) {
                if (Math.hypot(h.mills[i] - b.x, h.mills[i + 1] - b.y) < h.mills[i + 2] + BALL_R + BLADE_R + 4) pushed = true;
            }
            if (!onSlope && !pushed && sp < 9) { b.vx = 0; b.vy = 0; return STOPPED; }
            if (sp < 30) b.restT += sub; else b.restT = 0;
            if (b.restT > 0.6f) { b.vx = 0; b.vy = 0; b.restT = 0; return STOPPED; }
        }
        return ROLLING;
    }

    /** 从水管出来：放到出口，保持方向，速度至少 260。 */
    static void exitPipe(Hole h, Ball b) {
        int i = b.pipe * 4;
        b.x = h.pipes[i + 2]; b.y = h.pipes[i + 3];
        float sp = (float) Math.hypot(b.vx, b.vy);
        float ns = Math.max(260, sp * 0.85f);
        if (sp < 1) { b.vx = ns; b.vy = 0; } else { b.vx *= ns / sp; b.vy *= ns / sp; }
        b.pipe = -1;
        b.restT = 0;
    }
}
