package com.jack.tvbilliards;

/**
 * 台球物理（纯 Java，不依赖 Android，方便单元测试）。
 * 坐标是 1600×900 虚拟画布上的像素。台面内沿是 left/top/right/bottom，球心最多到内沿再往里 R。
 * 每帧按最快的球自动切子步，保证一个子步里球最多走 0.4R，不会穿过别的球或库边。
 * 球和球是等质量的弹性碰撞（带一点恢复系数损失），碰库按库边恢复系数反弹，滚动有摩擦。
 */
final class Physics {
    static final int MAX = 16;
    final float[] x = new float[MAX], y = new float[MAX], vx = new float[MAX], vy = new float[MAX];
    final boolean[] on = new boolean[MAX];      // 还在台面上
    final int[] pocketOf = new int[MAX];        // 掉进哪个袋（-1 没掉）
    int n = MAX;
    float R = 16;
    float left = 230, top = 200, right = 1370, bottom = 770;
    final float[] px = new float[6], py = new float[6], pr = new float[6];
    float friction = 220f;     // 滚动摩擦造成的减速度（像素/秒²）
    float damping = 0.3f;      // 和速度成正比的阻尼（/秒）
    float ballE = 0.95f, cushionE = 0.78f;

    // 一杆里发生的事（调用方读完自己清零）
    int firstHit = -1;          // 白球第一个碰到的球
    int hits, cushions;         // 碰撞次数
    float hitSpeed, cushionSpeed;   // 最近一批碰撞里最大的相对速度
    final int[] potQueue = new int[MAX];
    int potCount;

    Physics() { setPockets(34); }

    /** 按袋口半径摆好 6 个袋：四个角稍微往外，两个中袋在长边中间。 */
    void setPockets(float r) {
        float cx = (left + right) / 2, o = R * 0.4f;
        float[][] p = {{left - o, top - o}, {cx, top - R * 0.5f}, {right + o, top - o},
                {left - o, bottom + o}, {cx, bottom + R * 0.5f}, {right + o, bottom + o}};
        for (int i = 0; i < 6; i++) { px[i] = p[i][0]; py[i] = p[i][1]; pr[i] = (i == 1 || i == 4) ? r * 0.9f : r; }
    }

    void place(int i, float bx, float by) { x[i] = bx; y[i] = by; vx[i] = 0; vy[i] = 0; on[i] = true; pocketOf[i] = -1; }

    boolean moving() {
        for (int i = 0; i < n; i++) if (on[i] && (vx[i] != 0 || vy[i] != 0)) return true;
        return false;
    }

    float energy() {
        float e = 0;
        for (int i = 0; i < n; i++) if (on[i]) e += 0.5f * (vx[i] * vx[i] + vy[i] * vy[i]);
        return e;
    }

    void step(float dt) {
        float maxV = 0;
        for (int i = 0; i < n; i++) if (on[i]) maxV = Math.max(maxV, (float) Math.sqrt(vx[i] * vx[i] + vy[i] * vy[i]));
        int sub = (int) Math.ceil(maxV * dt / (R * 0.4f));
        if (sub < 1) sub = 1;
        if (sub > 200) sub = 200;
        float h = dt / sub;
        for (int k = 0; k < sub; k++) substep(h);
    }

    private void substep(float h) {
        for (int i = 0; i < n; i++) if (on[i]) { x[i] += vx[i] * h; y[i] += vy[i] * h; }
        // 球和球
        float d2min = 4 * R * R;
        for (int i = 0; i < n; i++) {
            if (!on[i]) continue;
            for (int j = i + 1; j < n; j++) {
                if (!on[j]) continue;
                float dx = x[j] - x[i], dy = y[j] - y[i], d2 = dx * dx + dy * dy;
                if (d2 >= d2min) continue;
                float d = (float) Math.sqrt(d2), nx, ny;
                if (d < 1e-4f) { nx = 1; ny = 0; d = 0; } else { nx = dx / d; ny = dy / d; }
                float push = (2 * R - d) * 0.5f;   // 各推开一半，消除重叠
                x[i] -= nx * push; y[i] -= ny * push; x[j] += nx * push; y[j] += ny * push;
                float vn = (vx[i] - vx[j]) * nx + (vy[i] - vy[j]) * ny;   // >0 表示在靠近
                if (vn <= 0) continue;
                float imp = (1 + ballE) * 0.5f * vn;
                vx[i] -= imp * nx; vy[i] -= imp * ny; vx[j] += imp * nx; vy[j] += imp * ny;
                if (firstHit < 0) { if (i == 0) firstHit = j; else if (j == 0) firstHit = i; }
                hits++; hitSpeed = Math.max(hitSpeed, vn);
            }
        }
        // 袋口和库边
        for (int i = 0; i < n; i++) {
            if (!on[i]) continue;
            boolean mouth = false;
            for (int p = 0; p < 6; p++) {
                float dx = x[i] - px[p], dy = y[i] - py[p], d2 = dx * dx + dy * dy;
                if (d2 < pr[p] * pr[p]) { pot(i, p); break; }
                float m = pr[p] + R * 1.2f;
                if (d2 < m * m) mouth = true;
            }
            if (!on[i]) continue;
            if (mouth) {   // 在袋口附近没有库边：滚出台面就算进袋
                if (x[i] < left - R * 0.5f || x[i] > right + R * 0.5f || y[i] < top - R * 0.5f || y[i] > bottom + R * 0.5f)
                    pot(i, nearestPocket(i));
                continue;
            }
            float lo = left + R, hi = right - R;
            if (x[i] < lo) { x[i] = lo + (lo - x[i]) * cushionE; if (vx[i] < 0) bounceX(i); }
            else if (x[i] > hi) { x[i] = hi - (x[i] - hi) * cushionE; if (vx[i] > 0) bounceX(i); }
            lo = top + R; hi = bottom - R;
            if (y[i] < lo) { y[i] = lo + (lo - y[i]) * cushionE; if (vy[i] < 0) bounceY(i); }
            else if (y[i] > hi) { y[i] = hi - (y[i] - hi) * cushionE; if (vy[i] > 0) bounceY(i); }
        }
        // 摩擦
        for (int i = 0; i < n; i++) {
            if (!on[i] || (vx[i] == 0 && vy[i] == 0)) continue;
            float sp = (float) Math.sqrt(vx[i] * vx[i] + vy[i] * vy[i]);
            float ns = sp - friction * h - damping * sp * h;
            if (ns <= 2f) { vx[i] = 0; vy[i] = 0; }
            else { float k = ns / sp; vx[i] *= k; vy[i] *= k; }
        }
    }

    private void bounceX(int i) {
        cushions++; cushionSpeed = Math.max(cushionSpeed, Math.abs(vx[i]));
        vx[i] = -vx[i] * cushionE; vy[i] *= 0.97f;
    }

    private void bounceY(int i) {
        cushions++; cushionSpeed = Math.max(cushionSpeed, Math.abs(vy[i]));
        vy[i] = -vy[i] * cushionE; vx[i] *= 0.97f;
    }

    private int nearestPocket(int i) {
        int best = 0; float bd = Float.MAX_VALUE;
        for (int p = 0; p < 6; p++) {
            float dx = x[i] - px[p], dy = y[i] - py[p], d = dx * dx + dy * dy;
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    private void pot(int i, int p) {
        on[i] = false; pocketOf[i] = p; vx[i] = 0; vy[i] = 0;
        if (potCount < MAX) potQueue[potCount++] = i;
    }

    // ------------------------------------------------------------ 瞄准用的几何

    /** 线段 (ax,ay)-(bx,by) 附近 2R 以内有没有别的球（忽略 a、b 两个编号）。 */
    boolean clear(float ax, float ay, float bx, float by, int ignoreA, int ignoreB) {
        float dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
        for (int i = 0; i < n; i++) {
            if (!on[i] || i == ignoreA || i == ignoreB) continue;
            float t = l2 < 1e-6f ? 0 : ((x[i] - ax) * dx + (y[i] - ay) * dy) / l2;
            t = Math.max(0, Math.min(1, t));
            float qx = ax + dx * t - x[i], qy = ay + dy * t - y[i];
            if (qx * qx + qy * qy < 4 * R * R * 0.98f) return false;
        }
        return true;
    }

    /**
     * 从白球沿 (dx,dy) 方向打出去，第一下碰到什么。返回走的距离；hitBall 里写碰到的球（-1 表示先碰库）。
     */
    int hitBall;
    float cast(float dx, float dy) {
        float ox = x[0], oy = y[0], best = Float.MAX_VALUE;
        hitBall = -1;
        float rr = 4 * R * R;
        for (int i = 1; i < n; i++) {
            if (!on[i]) continue;
            float fx = x[i] - ox, fy = y[i] - oy;
            float b = fx * dx + fy * dy;
            if (b <= 0) continue;
            float c = fx * fx + fy * fy - rr;
            float disc = b * b - c;
            if (disc < 0) continue;
            float t = b - (float) Math.sqrt(disc);
            if (t < 0) t = 0;
            if (t < best) { best = t; hitBall = i; }
        }
        float tw = wallT(ox, oy, dx, dy);
        if (tw < best) { best = tw; hitBall = -1; }
        return best;
    }

    float wallT(float ox, float oy, float dx, float dy) {
        float t = Float.MAX_VALUE;
        if (dx > 1e-6f) t = Math.min(t, (right - R - ox) / dx);
        if (dx < -1e-6f) t = Math.min(t, (left + R - ox) / dx);
        if (dy > 1e-6f) t = Math.min(t, (bottom - R - oy) / dy);
        if (dy < -1e-6f) t = Math.min(t, (top + R - oy) / dy);
        return Math.max(0, t);
    }
}
