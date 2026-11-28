package com.jack.tvchain;

/**
 * 珠子滚的轨道：用代码画出来的折线（1600×900 虚拟画布），纯逻辑，可以单独测试。
 * 发射器在 (CX, CY)，轨道都绕着它，终点是洞。
 */
final class Track {
    static final float CX = 800, CY = 490;
    static final int SHAPES = 6;
    static final String[] NAMES = {"大螺旋", "弯弯小路", "方方回廊", "波浪圈", "反着转", "花边圈"};

    float[] x = new float[256], y = new float[256], cum;
    int n;
    float len;

    private void add(float px, float py) {
        if (n > 0) {
            float dx = px - x[n - 1], dy = py - y[n - 1];
            if (dx * dx + dy * dy < 9) return;   // 太近的点不要
        }
        if (n == x.length) {
            float[] nx = new float[n * 2], ny = new float[n * 2];
            System.arraycopy(x, 0, nx, 0, n); System.arraycopy(y, 0, ny, 0, n);
            x = nx; y = ny;
        }
        x[n] = px; y[n] = py; n++;
    }

    private void line(float px, float py) {
        float sx = x[n - 1], sy = y[n - 1];
        float d = (float) Math.hypot(px - sx, py - sy);
        int k = Math.max(1, (int) (d / 8));
        for (int i = 1; i <= k; i++) add(sx + (px - sx) * i / k, sy + (py - sy) * i / k);
    }

    /** 圆弧：圆心 (cx,cy)，从角度 a0 转 sweep 度（正数 = 顺时针，屏幕 y 朝下）。 */
    private void arc(float cx, float cy, float r, float a0, float sweep) {
        int k = Math.max(2, (int) (Math.abs(sweep) * Math.PI / 180 * r / 8));
        for (int i = 0; i <= k; i++) {
            double a = Math.toRadians(a0 + sweep * i / k);
            add(cx + r * (float) Math.cos(a), cy + r * (float) Math.sin(a));
        }
    }

    /** 椭圆螺旋：角度从 a0 转 turns 圈（负数逆时针），半径从 1 缩到 1-shrink，wav 是花边起伏。 */
    private void spiral(double a0, double turns, float shrink, float rx, float ry, float wav, int petals) {
        int k = 1400;
        for (int i = 0; i <= k; i++) {
            double t = i / (double) k, a = a0 + t * turns * Math.PI * 2;
            double r = (1 - shrink * t) * (1 + wav * Math.cos(petals * a));
            add(CX + (float) (rx * r * Math.cos(a)), CY + (float) (ry * r * Math.sin(a)));
        }
    }

    static Track build(int shape) {
        Track t = new Track();
        switch (shape) {
            case 0:   // 从左边进来，顺时针转向中间
                t.add(-40, CY); t.line(140, CY);
                t.spiral(Math.PI, 1.6, 0.5f, 660, 330, 0, 0);
                break;
            case 1:   // 蛇形弯道，一来一回四趟
                t.add(-40, 175); t.line(1400, 175);
                t.arc(1400, 260, 85, -90, 180);
                t.line(200, 345);
                t.arc(200, 495, 150, -90, -180);
                t.line(1400, 645);
                t.arc(1400, 730, 85, -90, 180);
                t.line(700, 815);
                break;
            case 2:   // 圆角方形，绕两圈
                t.add(-40, 170); t.line(1400, 170);
                t.arc(1400, 250, 80, -90, 90);
                t.line(1480, 730);
                t.arc(1400, 730, 80, 0, 90);
                t.line(200, 810);
                t.arc(200, 730, 80, 90, 90);
                t.line(120, 430);
                t.arc(250, 430, 130, 180, 90);
                t.line(1230, 300);
                t.arc(1230, 380, 80, -90, 90);
                t.line(1310, 600);
                t.arc(1230, 600, 80, 0, 90);
                t.line(520, 680);
                break;
            case 3:   // 从上面进来，带波浪的大圈
                t.add(CX, -40); t.line(CX, CY - 330 * 1.05f);
                t.spiral(-Math.PI / 2, 1.5, 0.45f, 660, 330, 0.05f, 8);
                break;
            case 4:   // 从右边进来，逆时针
                t.add(1640, CY); t.line(CX + 660, CY);
                t.spiral(0, -1.6, 0.5f, 660, 330, 0, 0);
                break;
            default:   // 从下面进来，五瓣花边
                t.add(CX, 940); t.line(CX, CY + 340);
                t.spiral(Math.PI / 2, 1.25, 0.45f, 650, 340, 0.06f, 5);
                break;
        }
        t.finish();
        return t;
    }

    private void finish() {
        cum = new float[n];
        for (int i = 1; i < n; i++) cum[i] = cum[i - 1] + (float) Math.hypot(x[i] - x[i - 1], y[i] - y[i - 1]);
        len = cum[n - 1];
    }

    /** 走过 s 的位置：out[0..1] 坐标，out[2..3] 前进方向（单位向量）。 */
    void at(float s, float[] out) {
        if (s <= 0) { seg(0, s, out); return; }
        if (s >= len) { seg(n - 2, s, out); return; }
        int lo = 0, hi = n - 1;
        while (hi - lo > 1) {
            int m = (lo + hi) >>> 1;
            if (cum[m] <= s) lo = m; else hi = m;
        }
        seg(lo, s, out);
    }

    private void seg(int i, float s, float[] out) {
        float dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], l = cum[i + 1] - cum[i];
        float k = l > 0 ? (s - cum[i]) / l : 0;
        out[0] = x[i] + dx * k; out[1] = y[i] + dy * k;
        out[2] = l > 0 ? dx / l : 1; out[3] = l > 0 ? dy / l : 0;
    }
}
