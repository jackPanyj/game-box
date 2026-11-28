package com.jack.tvgolf;

import java.util.PriorityQueue;

/** 电脑上跑的模拟测试：每个洞用"贪心最好的一杆"打一遍，确认都能打进、杆数合理、球不会飞出场外。 */
public class GolfSim {
    static final int G = 8;
    static float[][] field(Course.Hole h) {
        int nx = 1600 / G, ny = 900 / G;
        float[][] d = new float[nx][ny];
        for (float[] r : d) java.util.Arrays.fill(r, Float.MAX_VALUE);
        PriorityQueue<float[]> q = new PriorityQueue<>((a, b) -> Float.compare(a[0], b[0]));
        int cx = (int) (h.cupX / G), cy = (int) (h.cupY / G);
        d[cx][cy] = 0; q.add(new float[]{0, cx, cy});
        while (!q.isEmpty()) {
            float[] e = q.poll();
            int x = (int) e[1], y = (int) e[2];
            if (e[0] > d[x][y]) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
                int X = x + dx, Y = y + dy;
                if ((dx == 0 && dy == 0) || X < 0 || Y < 0 || X >= nx || Y >= ny) continue;
                float px = X * G + G / 2f, py = Y * G + G / 2f;
                if (!Course.legal(h, px, py) || Course.inWater(h, px, py)) continue;
                float nd = e[0] + (float) Math.hypot(dx, dy) * G;
                if (nd < d[X][Y]) { d[X][Y] = nd; q.add(new float[]{nd, X, Y}); }
            }
            // 水管：从出口倒推到入口
            for (int i = 0; i < h.pipes.length; i += 4) {
                int ex = (int) (h.pipes[i + 2] / G), ey = (int) (h.pipes[i + 3] / G);
                if (Math.abs(ex - x) <= 1 && Math.abs(ey - y) <= 1) {
                    int ix = (int) (h.pipes[i] / G), iy = (int) (h.pipes[i + 1] / G);
                    float nd = e[0] + 30;
                    if (nd < d[ix][iy]) { d[ix][iy] = nd; q.add(new float[]{nd, ix, iy}); }
                }
            }
        }
        return d;
    }

    static int lastResult; static float maxOut;
    static Course.Ball shoot(Course.Hole h, float x, float y, double ang, float pow, float t0, boolean baby) {
        Course.Ball b = new Course.Ball();
        b.x = x; b.y = y;
        b.vx = (float) Math.cos(ang) * pow * Course.MAX_SPEED; b.vy = (float) Math.sin(ang) * pow * Course.MAX_SPEED;
        float t = t0;
        for (int f = 0; f < 60 * 15; f++) {
            int r = Course.step(h, b, t, 1 / 60f, baby);
            t += 1 / 60f;
            if (!Course.legal(h, b.x, b.y)) { System.out.println("  !! 球出界 " + b.x + "," + b.y); }
            if (r == Course.PIPE) { Course.exitPipe(h, b); continue; }
            if (r != Course.ROLLING) { lastResult = r; return b; }
        }
        lastResult = Course.STOPPED; return b;
    }

    public static void main(String[] a) {
        boolean baby = a.length > 0;
        Course.Hole[] holes = Course.build();
        int totalPar = 0, total = 0;
        for (int hi = 0; hi < holes.length; hi++) {
            Course.Hole h = holes[hi];
            if (!Course.legal(h, h.teeX, h.teeY) || !Course.legal(h, h.cupX, h.cupY)) System.out.println("!! tee/cup 不合法 " + hi);
            float[][] d = field(h);
            float x = h.teeX, y = h.teeY;
            int strokes = 0; boolean in = false;
            float t = 0;
            int sinkN = 0;
            for (int ai = 0; ai < 360; ai++) for (int pi = 1; pi <= 20; pi++) { shoot(h, x, y, ai * Math.PI * 2 / 360, pi / 20f, 0, baby); if (lastResult == Course.SUNK) sinkN++; }
            while (strokes < 10 && !in) {
                float bestScore = Float.MAX_VALUE; float bx = x, by = y; boolean bin = false;
                for (int ai = 0; ai < 90; ai++) for (int pi = 1; pi <= 12; pi++) {
                    Course.Ball b = shoot(h, x, y, ai * Math.PI * 2 / 90, pi / 12f, t, baby);
                    float sc;
                    if (lastResult == Course.SUNK) sc = -1000 - pi; // 能进就挑力气小的
                    else if (lastResult == Course.WATER) sc = 1e8f;
                    else { int gx = (int) (b.x / G), gy = (int) (b.y / G); sc = d[gx][gy]; }
                    if (sc < bestScore) { bestScore = sc; bx = b.x; by = b.y; bin = lastResult == Course.SUNK; }
                }
                strokes++; t += 7.3f;
                x = bx; y = by; in = bin;
            }
            System.out.printf("洞 %2d %-8s 标准杆 %d  贪心 %d 杆%s%n", hi + 1, h.name, h.par, strokes, in ? "" : "  (没进!)");
            System.out.printf("      一杆进洞的出手占比 %.2f%%%n", sinkN * 100f / 7200);
            totalPar += h.par; total += strokes;
        }
        System.out.println("总标准杆 " + totalPar + "，贪心总杆 " + total);
    }
}
