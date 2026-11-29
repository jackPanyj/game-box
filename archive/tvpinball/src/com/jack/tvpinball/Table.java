package com.jack.tvpinball;

import java.util.ArrayList;

/**
 * 弹珠台的物理（纯 Java，不依赖 Android，方便单测）。
 * 坐标：台面 600×1000，y 向下。球是圆，墙是带厚度的线段（两端圆头），弹跳柱是圆，挡板是两头粗细不同的胶囊。
 * 每帧拆成很多小步（每步球最多走 4 个单位），薄墙也不会被穿过去。
 */
final class Table {
    static final float W = 600, H = 1000, BALL_R = 14;
    static final int K_WALL = 0, K_SLING = 1, K_TARGET = 2, K_GATE = 3;
    static final int E_WALL = 0, E_SLING = 1, E_TARGET = 2, E_BUMPER = 3, E_FLIPPER = 4, E_SENSOR = 5, E_DRAIN = 6, E_POST = 7;
    static final int S_LANE0 = 0, S_LANE1 = 1, S_LANE2 = 2, S_ORBIT = 3, S_RAMP = 4;
    static final float LANE_X = 560, PLUNGER_Y = 962;

    static final class Ball {
        float x, y, vx, vy, age, still, spin;
        boolean live = true, ride;     // ride：在坡道上（不参与物理，由游戏按路径搬运）
        float rideT;
        int sensors;                   // 当前在哪些感应区里（位）
        final float[] tx = new float[8], ty = new float[8];
        int th;
        Ball(float x, float y) { this.x = x; this.y = y; for (int i = 0; i < 8; i++) { tx[i] = x; ty[i] = y; } }
    }

    static final class Seg {
        float x1, y1, x2, y2, th, e, kick, nx, ny;
        int kind, id;
        boolean oneWay, on = true;
    }

    static final class Circle {
        float x, y, r, e, kick;
        int id;
        boolean post, on = true;
    }

    static final class Flipper {
        float px, py, len, rb, rt, rest, up, ang, omega;
        boolean held, enabled = true;
        float tipX() { return px + len * (float) Math.cos(ang); }
        float tipY() { return py + len * (float) Math.sin(ang); }
    }

    static final class Sensor { float x1, y1, x2, y2; int id; }

    interface Listener { void event(int type, int id, Ball b, float strength); }

    final ArrayList<Seg> segs = new ArrayList<>();
    final ArrayList<Circle> circles = new ArrayList<>();
    final ArrayList<Sensor> sensors = new ArrayList<>();
    final ArrayList<Ball> balls = new ArrayList<>();
    final Flipper left = new Flipper(), right = new Flipper();
    final Seg[] targets = new Seg[3];
    final Seg[] slings = new Seg[2];
    final Circle[] bumpers = new Circle[3];
    Circle post;
    float gravity = 1100, maxSpeed = 2600;
    float flipUpSpeed = 26, flipDownSpeed = 14;   // 弧度/秒
    Listener listener;

    Table() { build(); }

    // ------------------------------------------------------------ 台面布局

    Seg seg(float x1, float y1, float x2, float y2, float th, float e, int kind, int id) {
        Seg s = new Seg();
        s.x1 = x1; s.y1 = y1; s.x2 = x2; s.y2 = y2; s.th = th; s.e = e; s.kind = kind; s.id = id;
        float dx = x2 - x1, dy = y2 - y1, l = (float) Math.sqrt(dx * dx + dy * dy);
        s.nx = -dy / l; s.ny = dx / l;   // 左手法线
        segs.add(s);
        return s;
    }

    Circle circle(float x, float y, float r, float e, float kick, int id) {
        Circle c = new Circle();
        c.x = x; c.y = y; c.r = r; c.e = e; c.kick = kick; c.id = id;
        circles.add(c);
        return c;
    }

    void sensor(float x1, float y1, float x2, float y2, int id) {
        Sensor s = new Sensor(); s.x1 = x1; s.y1 = y1; s.x2 = x2; s.y2 = y2; s.id = id; sensors.add(s);
    }

    private void build() {
        // 顶上的椭圆拱：从左墙 (20,230) 经过顶点 (300,30) 到右墙 (580,230)
        int n = 28;
        float px = 20, py = 230;
        for (int i = 1; i <= n; i++) {
            double a = Math.PI + Math.PI * i / n;
            float x = 300 + 280 * (float) Math.cos(a), y = 230 + 200 * (float) Math.sin(a);
            seg(px, py, x, y, 4, 0.5f, K_WALL, -1);
            px = x; py = y;
        }
        seg(20, 230, 20, 1000, 4, 0.5f, K_WALL, -1);        // 左墙
        seg(20, 760, 180, 856, 4, 0.3f, K_WALL, -1);        // 左下斜坡 → 左挡板
        seg(580, 230, 580, 1000, 4, 0.4f, K_WALL, -1);      // 右外墙
        seg(540, 300, 540, 1000, 3, 0.4f, K_WALL, -1);      // 发射道内墙
        seg(540, 760, 380, 856, 4, 0.3f, K_WALL, -1);       // 右下斜坡 → 右挡板
        seg(540, PLUNGER_Y, 580, PLUNGER_Y, 3, 0.1f, K_WALL, -1);   // 弹簧顶
        // 发射道出口的单向门：从下面能出去，从上面掉回来会被挡住弹回台面
        Seg gate = seg(580, 250, 540, 300, 3, 0.4f, K_GATE, -1);
        gate.oneWay = true;
        // 顶部三条小通道的隔柱
        for (int i = 0; i < 4; i++) seg(210 + i * 60, 100, 210 + i * 60, 140, 4, 0.5f, K_WALL, -1);
        for (int i = 0; i < 3; i++) sensor(222 + i * 60, 108, 258 + i * 60, 134, S_LANE0 + i);
        sensor(286, 28, 314, 80, S_ORBIT);
        // 坡道入口（右上），进去就被坡道接走
        seg(420, 470, 420, 394, 4, 0.4f, K_WALL, -1);
        seg(480, 470, 480, 394, 4, 0.4f, K_WALL, -1);
        seg(420, 392, 480, 392, 4, 0.4f, K_WALL, -1);
        sensor(426, 398, 474, 440, S_RAMP);
        // 弹跳柱
        bumpers[0] = circle(200, 250, 28, 0.6f, 520, 0);
        bumpers[1] = circle(360, 250, 28, 0.6f, 520, 1);
        bumpers[2] = circle(280, 345, 28, 0.6f, 520, 2);
        // 左右弹弓：斜边会把球踢出去
        seg(75, 620, 75, 722, 4, 0.4f, K_WALL, -1);
        seg(75, 722, 150, 772, 4, 0.4f, K_WALL, -1);
        slings[0] = seg(75, 620, 150, 772, 4, 0.5f, K_SLING, 0);
        slings[0].kick = 430;
        seg(485, 620, 485, 722, 4, 0.4f, K_WALL, -1);
        seg(485, 722, 410, 772, 4, 0.4f, K_WALL, -1);
        slings[1] = seg(485, 620, 410, 772, 4, 0.5f, K_SLING, 1);
        slings[1].kick = 430;
        // 左边一排三个倒靶
        for (int i = 0; i < 3; i++) targets[i] = seg(44, 410 + i * 40, 44, 440 + i * 40, 5, 0.3f, K_TARGET, i);
        // 宝宝模式的中间挡柱（平时关着）
        post = circle(280, 900, 11, 0.5f, 160, 9);
        post.post = true;
        post.on = false;
        // 挡板
        left.px = 185; left.py = 860; left.len = 70; left.rb = 12; left.rt = 7;
        left.rest = (float) Math.toRadians(28); left.up = (float) Math.toRadians(-30); left.ang = left.rest;
        right.px = 375; right.py = 860; right.len = 70; right.rb = 12; right.rt = 7;
        right.rest = (float) Math.toRadians(180 - 28); right.up = (float) Math.toRadians(180 + 30); right.ang = right.rest;
    }

    Ball addBall(float x, float y, float vx, float vy) {
        Ball b = new Ball(x, y);
        b.vx = vx; b.vy = vy;
        balls.add(b);
        return b;
    }

    /** 发射道里等着发射的位置。 */
    Ball addLaneBall() { return addBall(LANE_X, PLUNGER_Y - 3 - BALL_R - 0.5f, 0, 0); }

    static boolean inLane(Ball b) { return b.x > 540 && b.y > 600; }

    // ------------------------------------------------------------ 推进

    void step(float dt) {
        float vmax = 0;
        for (int i = 0; i < balls.size(); i++) {
            Ball b = balls.get(i);
            if (!b.live || b.ride) continue;
            vmax = Math.max(vmax, Math.abs(b.vx) + Math.abs(b.vy));
        }
        boolean flipMoving = left.ang != target(left) || right.ang != target(right);
        int n = (int) Math.ceil((vmax + 300) * dt / 4f);
        if (flipMoving) n = Math.max(n, (int) Math.ceil(flipUpSpeed * left.len * dt / 4f));
        n = Math.max(2, Math.min(60, n));
        float h = dt / n;
        for (int k = 0; k < n; k++) sub(h);
        for (int i = 0; i < balls.size(); i++) {
            Ball b = balls.get(i);
            b.age += dt;
            float sp = Math.abs(b.vx) + Math.abs(b.vy);
            b.still = sp < 12 ? b.still + dt : 0;
            b.spin += b.vx * dt / BALL_R;
        }
    }

    private float target(Flipper f) { return f.held && f.enabled ? f.up : f.rest; }

    private void moveFlipper(Flipper f, float h) {
        float t = target(f), prev = f.ang;
        boolean up = t == f.up;
        float sp = (up ? flipUpSpeed : flipDownSpeed) * h;
        if (Math.abs(t - f.ang) <= sp) f.ang = t;
        else f.ang += Math.signum(t - f.ang) * sp;
        f.omega = (f.ang - prev) / h;
    }

    private void sub(float h) {
        moveFlipper(left, h);
        moveFlipper(right, h);
        for (int i = 0; i < balls.size(); i++) {
            Ball b = balls.get(i);
            if (!b.live || b.ride) continue;
            b.vy += gravity * h;
            float sp = (float) Math.sqrt(b.vx * b.vx + b.vy * b.vy);
            if (sp > maxSpeed) { b.vx *= maxSpeed / sp; b.vy *= maxSpeed / sp; }
            b.x += b.vx * h;
            b.y += b.vy * h;
            for (int s = 0; s < segs.size(); s++) collideSeg(b, segs.get(s));
            for (int s = 0; s < circles.size(); s++) collideCircle(b, circles.get(s));
            collideFlipper(b, left);
            collideFlipper(b, right);
            for (int j = i + 1; j < balls.size(); j++) {
                Ball o = balls.get(j);
                if (o.live && !o.ride) collideBalls(b, o);
            }
            for (int s = 0; s < sensors.size(); s++) {
                Sensor z = sensors.get(s);
                boolean in = b.x >= z.x1 && b.x <= z.x2 && b.y >= z.y1 && b.y <= z.y2;
                int bit = 1 << z.id;
                if (in && (b.sensors & bit) == 0) { b.sensors |= bit; emit(E_SENSOR, z.id, b, 0); if (b.ride) break; }
                else if (!in) b.sensors &= ~bit;
            }
            if (b.y > H + 30) { b.live = false; emit(E_DRAIN, 0, b, 0); }
            else if (b.x < 0 || b.x > W || b.y < -40) {   // 理论上不会发生：保险起见放回发射道
                b.x = LANE_X; b.y = PLUNGER_Y - 3 - BALL_R - 0.5f; b.vx = 0; b.vy = 0;
            }
        }
    }

    private void emit(int type, int id, Ball b, float strength) { if (listener != null) listener.event(type, id, b, strength); }

    private void collideSeg(Ball b, Seg s) {
        if (!s.on) return;
        float dx = s.x2 - s.x1, dy = s.y2 - s.y1;
        float t = ((b.x - s.x1) * dx + (b.y - s.y1) * dy) / (dx * dx + dy * dy);
        t = Math.max(0, Math.min(1, t));
        float cx = s.x1 + dx * t, cy = s.y1 + dy * t;
        float ex = b.x - cx, ey = b.y - cy, d2 = ex * ex + ey * ey, rr = BALL_R + s.th;
        if (d2 >= rr * rr) return;
        if (s.oneWay && (b.x - s.x1) * s.nx + (b.y - s.y1) * s.ny < 0) return;
        float d = (float) Math.sqrt(d2), nx, ny;
        if (d < 1e-4f) { nx = s.nx; ny = s.ny; } else { nx = ex / d; ny = ey / d; }
        b.x = cx + nx * rr; b.y = cy + ny * rr;
        float vn = b.vx * nx + b.vy * ny;
        if (vn < 0) {
            b.vx -= (1 + s.e) * vn * nx; b.vy -= (1 + s.e) * vn * ny;
            float tx = -ny, ty = nx, vt = b.vx * tx + b.vy * ty;   // 一点点摩擦
            b.vx -= vt * 0.004f * tx; b.vy -= vt * 0.004f * ty;
            if (s.kind == K_SLING && -vn > 60) {
                b.vx += nx * s.kick; b.vy += ny * s.kick;
                emit(E_SLING, s.id, b, -vn);
            } else if (s.kind == K_TARGET) emit(E_TARGET, s.id, b, -vn);
            else if (-vn > 250) emit(E_WALL, s.id, b, -vn);
        }
    }

    private void collideCircle(Ball b, Circle c) {
        if (!c.on) return;
        float ex = b.x - c.x, ey = b.y - c.y, rr = BALL_R + c.r, d2 = ex * ex + ey * ey;
        if (d2 >= rr * rr) return;
        float d = (float) Math.sqrt(d2), nx = d < 1e-4f ? 0 : ex / d, ny = d < 1e-4f ? -1 : ey / d;
        b.x = c.x + nx * rr; b.y = c.y + ny * rr;
        float vn = b.vx * nx + b.vy * ny;
        if (vn < 0) {
            b.vx -= (1 + c.e) * vn * nx; b.vy -= (1 + c.e) * vn * ny;
            b.vx += nx * c.kick; b.vy += ny * c.kick;
            emit(c.post ? E_POST : E_BUMPER, c.id, b, -vn);
        }
    }

    private void collideFlipper(Ball b, Flipper f) {
        float tx = f.tipX(), ty = f.tipY();
        float dx = tx - f.px, dy = ty - f.py;
        float t = ((b.x - f.px) * dx + (b.y - f.py) * dy) / (dx * dx + dy * dy);
        t = Math.max(0, Math.min(1, t));
        float cx = f.px + dx * t, cy = f.py + dy * t, rf = f.rb + (f.rt - f.rb) * t;
        float ex = b.x - cx, ey = b.y - cy, d2 = ex * ex + ey * ey, rr = BALL_R + rf;
        if (d2 >= rr * rr) return;
        float d = (float) Math.sqrt(d2), nx = d < 1e-4f ? 0 : ex / d, ny = d < 1e-4f ? -1 : ey / d;
        b.x = cx + nx * rr; b.y = cy + ny * rr;
        // 挡板表面在接触点的速度 = ω × r
        float rx = b.x - nx * BALL_R - f.px, ry = b.y - ny * BALL_R - f.py;
        float sx = -f.omega * ry, sy = f.omega * rx;
        float rvx = b.vx - sx, rvy = b.vy - sy, vn = rvx * nx + rvy * ny;
        if (vn < 0) {
            float e = 0.35f;
            rvx -= (1 + e) * vn * nx; rvy -= (1 + e) * vn * ny;
            b.vx = rvx + sx; b.vy = rvy + sy;
            if (-vn > 300) emit(E_FLIPPER, f == left ? 0 : 1, b, -vn);
        }
    }

    private void collideBalls(Ball a, Ball o) {
        float ex = o.x - a.x, ey = o.y - a.y, d2 = ex * ex + ey * ey, rr = BALL_R * 2;
        if (d2 >= rr * rr || d2 < 1e-6f) return;
        float d = (float) Math.sqrt(d2), nx = ex / d, ny = ey / d, push = (rr - d) / 2;
        a.x -= nx * push; a.y -= ny * push; o.x += nx * push; o.y += ny * push;
        float vn = (o.vx - a.vx) * nx + (o.vy - a.vy) * ny;
        if (vn < 0) {
            float j = -(1 + 0.9f) * vn / 2;
            a.vx -= j * nx; a.vy -= j * ny; o.vx += j * nx; o.vy += j * ny;
        }
    }
}
