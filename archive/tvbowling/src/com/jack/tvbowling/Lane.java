package com.jack.tvbowling;

import java.util.Random;

/**
 * 球道上的简单物理：俯视的 x-z 平面（x 向右，z 往球瓶方向，单位米）。
 * 球和瓶、瓶和瓶都是圆的弹性碰撞；瓶被撞得够快就倒下，倒下的瓶会往倒的方向扫倒旁边的瓶。
 * 纯 Java，不依赖 Android，方便单独测试。
 */
final class Lane {
    static final float HALF = 0.53f, GUTTER = 0.13f, BALL_R = 0.11f, PIN_R = 0.06f;
    static final float HEAD_Z = 17.4f, PIT_Z = 18.9f, WALL_X = 0.78f, PIN_LEN = 0.38f;
    static final float[] SPOT_X = new float[10], SPOT_Z = new float[10];

    static {
        int k = 0;
        for (int row = 0; row < 4; row++)
            for (int i = 0; i <= row; i++) {
                SPOT_X[k] = (i - row / 2f) * 0.305f;
                SPOT_Z[k] = HEAD_Z + row * 0.264f;
                k++;
            }
    }

    static final class Pin {
        float x, z, vx, vz;
        boolean down, gone, removed;   // 倒了 / 滑进后面的坑里 / 已经被扫走
        float dir, fallT, wob;         // 倒下的方向（0 = 往后倒）、倒下用了多久、被碰到时的摇晃
    }

    final Pin[] pins = new Pin[10];
    float bx, bz, bvx, bvz, spin, rollDist;
    boolean rolling, gutter, bumpers, baby;
    float bumperHit, pinHit;   // 这一步撞到挡板 / 撞到瓶的力度（给音效用）
    float sinceHit = -1;       // 球第一次碰到瓶以后过了多久
    private final Random rnd;

    Lane(Random rnd) {
        this.rnd = rnd;
        for (int i = 0; i < 10; i++) pins[i] = new Pin();
        rack();
    }

    /** 摆满 10 个瓶。 */
    void rack() {
        for (int i = 0; i < 10; i++) {
            Pin p = pins[i];
            p.x = SPOT_X[i]; p.z = SPOT_Z[i]; p.vx = p.vz = 0;
            p.down = p.gone = p.removed = false; p.fallT = 0; p.wob = 0;
        }
    }

    /** 第一球之后：倒下的瓶扫走，站着的瓶放回原位。 */
    void clearFallen() {
        for (int i = 0; i < 10; i++) {
            Pin p = pins[i];
            if (p.down || p.gone) p.removed = true;
            else { p.x = SPOT_X[i]; p.z = SPOT_Z[i]; p.vx = p.vz = 0; p.wob = 0; }
        }
    }

    int standingCount() {
        int c = 0;
        for (Pin p : pins) if (!p.removed && !p.down && !p.gone) c++;
        return c;
    }

    void throwBall(float x, float angle, float speed, float spin) {
        bx = x; bz = 0;
        bvx = (float) Math.sin(angle) * speed; bvz = (float) Math.cos(angle) * speed;
        this.spin = spin;
        rolling = true; gutter = false; sinceHit = -1; rollDist = 0;
    }

    private boolean active(Pin p) { return !p.removed && !p.gone; }

    /** 倒下的瓶：碰撞圆的中心往倒的方向挪一点（躺下的瓶身更长）。 */
    private float tilt(Pin p) { return Math.min(1, p.fallT / 0.45f); }

    void step(float dt) {
        bumperHit = 0; pinHit = 0;
        float maxV = rolling ? Math.abs(bvz) + Math.abs(bvx) : 0;
        for (Pin p : pins) if (active(p)) maxV = Math.max(maxV, Math.abs(p.vx) + Math.abs(p.vz));
        int n = Math.max(1, Math.min(40, (int) Math.ceil(maxV * dt / 0.015f)));
        float h = dt / n;
        for (int k = 0; k < n; k++) sub(h);
        for (Pin p : pins) {
            if (p.down) p.fallT += dt;
            p.wob = Math.max(0, p.wob - dt * 1.6f);
        }
        if (sinceHit >= 0) sinceHit += dt;
    }

    private void sub(float h) {
        if (rolling) {
            // 旋转让球后半段拐弯（勾球）
            float hook = Math.max(0, Math.min(1, (bz - 5) / 7f));
            if (!gutter) bvx += spin * 0.24f * hook * h;
            bvz -= 0.06f * h;
            bx += bvx * h; bz += bvz * h;
            rollDist += Math.hypot(bvx, bvz) * h;
            float edge = HALF - BALL_R;
            if (!gutter && Math.abs(bx) > edge) {
                if (bumpers) {   // 宝宝模式：两边有挡板，弹回来
                    bx = Math.signum(bx) * edge;
                    if (bvx * bx > 0) { bumperHit = Math.abs(bvx); bvx = -bvx * 0.6f; }
                    spin *= 0.5f;
                } else if (Math.abs(bx) > HALF - BALL_R * 0.35f) {
                    gutter = true;   // 掉进沟里：沿着沟一直滚到底，碰不到瓶
                }
            }
            if (gutter) {
                float target = Math.signum(bx) * (HALF + GUTTER / 2);
                bx += (target - bx) * Math.min(1, h * 14);
                bvx = 0;
            }
            if (bz > PIT_Z + 0.4f || bvz < 0.15f) rolling = false;
        }
        // 球撞瓶
        if (rolling && !gutter) {
            for (Pin p : pins) {
                if (!active(p)) continue;
                collide(p, true);
            }
        }
        // 瓶撞瓶
        for (int i = 0; i < 10; i++) {
            Pin a = pins[i];
            if (!active(a)) continue;
            for (int j = i + 1; j < 10; j++) {
                Pin b = pins[j];
                if (!active(b)) continue;
                pinPin(a, b);
            }
        }
        // 倒下的瓶躺下时扫到旁边站着的瓶
        float reach = baby ? PIN_LEN + 0.12f : PIN_LEN + 0.05f;
        for (Pin a : pins) {
            if (!active(a) || !a.down) continue;
            float t = tilt(a);
            if (t < 0.25f) continue;
            float ex = a.x + (float) Math.sin(a.dir) * reach * t, ez = a.z + (float) Math.cos(a.dir) * reach * t;
            for (Pin b : pins) {
                if (b == a || !active(b) || b.down) continue;
                if (segDist(b.x, b.z, a.x, a.z, ex, ez) < PIN_R + 0.035f) {
                    float sp = Math.max(0.7f, (float) Math.hypot(a.vx, a.vz) + 0.5f);
                    knock(b, (float) Math.sin(a.dir) * sp + (rnd.nextFloat() - 0.5f) * 0.3f, (float) Math.cos(a.dir) * sp);
                }
            }
        }
        // 瓶滑动
        for (Pin p : pins) {
            if (!active(p)) continue;
            if (!p.down) { p.vx = 0; p.vz = 0; continue; }
            float sp = (float) Math.hypot(p.vx, p.vz);
            float dec = 2.2f * h;
            if (sp <= dec) { p.vx = p.vz = 0; }
            else { p.vx *= (sp - dec) / sp; p.vz *= (sp - dec) / sp; }
            p.x += p.vx * h; p.z += p.vz * h;
            if (Math.abs(p.x) > WALL_X) { p.x = Math.signum(p.x) * WALL_X; p.vx = -p.vx * 0.6f; }
            if (p.z > PIT_Z) { p.gone = true; }
            if (p.z < HEAD_Z - 1.2f) { p.z = HEAD_Z - 1.2f; p.vz = Math.abs(p.vz) * 0.3f; }
        }
    }

    private static float segDist(float px, float pz, float ax, float az, float bx, float bz) {
        float dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
        float t = l2 == 0 ? 0 : ((px - ax) * dx + (pz - az) * dz) / l2;
        t = Math.max(0, Math.min(1, t));
        float qx = ax + dx * t - px, qz = az + dz * t - pz;
        return (float) Math.sqrt(qx * qx + qz * qz);
    }

    private float fallSpeed() { return baby ? 0.18f : 0.24f; }

    /** 站着的瓶被推了一下：够快就倒，不然就摇一摇。 */
    private void knock(Pin p, float vx, float vz) {
        float sp = (float) Math.hypot(vx, vz);
        if (p.down) { p.vx = vx; p.vz = vz; return; }
        if (sp > fallSpeed()) {
            p.down = true; p.fallT = 0;
            p.vx = vx; p.vz = vz;
            p.dir = (float) Math.atan2(vx, vz);
        } else p.wob = Math.max(p.wob, 0.5f + sp);
    }

    private void collide(Pin p, boolean ball) {
        float t = p.down ? tilt(p) : 0;
        float cx = p.x + (float) Math.sin(p.dir) * 0.15f * t, cz = p.z + (float) Math.cos(p.dir) * 0.15f * t;
        float pr = p.down ? 0.08f : PIN_R;
        float dx = cx - bx, dz = cz - bz, d = (float) Math.hypot(dx, dz), rad = BALL_R + pr;
        if (d >= rad || d < 1e-5f) return;
        float nx = dx / d, nz = dz / d;
        // 一点点随机，让每次结果不完全一样
        double jit = (rnd.nextFloat() - 0.5f) * 0.08f;
        float c = (float) Math.cos(jit), s = (float) Math.sin(jit);
        float tnx = nx * c - nz * s, tnz = nx * s + nz * c;
        nx = tnx; nz = tnz;
        float rv = (bvx - p.vx) * nx + (bvz - p.vz) * nz;
        float mb = 7.3f, mp = 1.5f, e = 0.75f;
        // 推开
        float push = rad - d;
        p.x += nx * push * 0.8f; p.z += nz * push * 0.8f;
        bx -= nx * push * 0.2f; bz -= nz * push * 0.2f;
        if (rv <= 0) return;
        float j = (1 + e) * rv / (1 / mb + 1 / mp);
        bvx -= j / mb * nx; bvz -= j / mb * nz;
        float pvx = p.vx + j / mp * nx, pvz = p.vz + j / mp * nz;
        pinHit = Math.max(pinHit, rv);
        if (sinceHit < 0) sinceHit = 0;
        knock(p, pvx, pvz);
    }

    private void pinPin(Pin a, Pin b) {
        float ta = a.down ? tilt(a) : 0, tb = b.down ? tilt(b) : 0;
        float ax = a.x + (float) Math.sin(a.dir) * 0.15f * ta, az = a.z + (float) Math.cos(a.dir) * 0.15f * ta;
        float bx2 = b.x + (float) Math.sin(b.dir) * 0.15f * tb, bz2 = b.z + (float) Math.cos(b.dir) * 0.15f * tb;
        float ra = a.down ? 0.08f : PIN_R, rb = b.down ? 0.08f : PIN_R;
        float dx = bx2 - ax, dz = bz2 - az, d = (float) Math.hypot(dx, dz), rad = ra + rb;
        if (d >= rad || d < 1e-5f) return;
        float nx = dx / d, nz = dz / d;
        float push = (rad - d) / 2;
        if (a.down) { a.x -= nx * push; a.z -= nz * push; }
        if (b.down) { b.x += nx * push; b.z += nz * push; }
        float rv = (a.vx - b.vx) * nx + (a.vz - b.vz) * nz;
        if (rv <= 0) return;
        float e = baby ? 0.88f : 0.8f;
        float j = (1 + e) * rv / 2;
        float avx = a.vx - j * nx, avz = a.vz - j * nz, bvx2 = b.vx + j * nx, bvz2 = b.vz + j * nz;
        pinHit = Math.max(pinHit, rv * 0.6f);
        knock(a, avx, avz);
        knock(b, bvx2, bvz2);
        if (!a.down) { a.vx = 0; a.vz = 0; }
        if (!b.down) { b.vx = 0; b.vz = 0; }
    }

    /** 球滚完、瓶都停下（或者等够了）就算这一球结束。 */
    boolean settled() {
        if (rolling) return false;
        if (sinceHit > 3.2f) return true;
        for (Pin p : pins) {
            if (!active(p)) continue;
            if (p.down && (Math.hypot(p.vx, p.vz) > 0.05f || p.fallT < 0.6f)) return false;
            if (p.wob > 0.05f) return false;
        }
        return true;
    }

    /** 这一球打倒了几个（不算之前已经扫走的）。 */
    int knocked() {
        int c = 0;
        for (Pin p : pins) if (!p.removed && (p.down || p.gone)) c++;
        return c;
    }
}
