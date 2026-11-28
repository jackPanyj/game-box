package com.jack.tvbubble;

import java.util.Arrays;
import java.util.Random;

/**
 * 泡泡格子（六边形错位排列），纯逻辑，不依赖 Android，可以单独测试（见 tvbubble/test）。
 * 偶数行 cols 个；奇数行 cols-1 个，向右错开半格。格子编号 id = r * cols + c。
 */
final class BubbleGrid {
    static final int EMPTY = -1;
    static final int LEVELS = 12;
    private static final int[] L_ROWS = {4, 5, 5, 6, 6, 7, 7, 7, 8, 8, 8, 9};
    private static final int[] L_COLORS = {3, 3, 4, 4, 4, 5, 5, 5, 5, 6, 6, 6};
    private static final int[] L_DROP = {10, 9, 9, 8, 8, 8, 7, 7, 7, 6, 6, 6};

    final int cols, rows;
    final int[] cell;
    private final int[] queue, nb = new int[6];
    private final boolean[] mark;

    BubbleGrid(int cols, int rows) {
        this.cols = cols;
        this.rows = rows;
        cell = new int[cols * rows];
        queue = new int[cols * rows];
        mark = new boolean[cols * rows];
        clear();
    }

    void clear() { Arrays.fill(cell, EMPTY); }

    int width(int r) { return (r & 1) == 0 ? cols : cols - 1; }

    boolean in(int r, int c) { return r >= 0 && r < rows && c >= 0 && c < width(r); }

    int get(int r, int c) { return in(r, c) ? cell[r * cols + c] : EMPTY; }

    void set(int r, int c, int v) { cell[r * cols + c] = v; }

    /** 格子中心的横坐标，单位是“泡泡直径”，0 = 最左边泡泡的中心。 */
    float colX(int r, int c) { return c + ((r & 1) == 1 ? 0.5f : 0f); }

    private static final int[] DR = {0, 0, -1, -1, 1, 1};
    private static final int[] EVEN_DC = {-1, 1, -1, 0, -1, 0};
    private static final int[] ODD_DC = {-1, 1, 0, 1, 0, 1};

    /** (r,c) 的邻居编号写进 out，返回个数。 */
    int neighbors(int r, int c, int[] out) {
        int n = 0;
        int[] dc = (r & 1) == 0 ? EVEN_DC : ODD_DC;
        for (int i = 0; i < 6; i++) {
            int rr = r + DR[i], cc = c + dc[i];
            if (in(rr, cc)) out[n++] = rr * cols + cc;
        }
        return n;
    }

    boolean hasNeighbor(int r, int c) {
        int n = neighbors(r, c, nb);
        for (int i = 0; i < n; i++) if (cell[nb[i]] != EMPTY) return true;
        return false;
    }

    /** 从 (r,c) 开始找同色相连的一团，按 BFS 顺序写进 out（离起点近的在前），返回个数。 */
    int flood(int r, int c, int[] out) {
        int color = get(r, c);
        if (color == EMPTY) return 0;
        Arrays.fill(mark, false);
        int head = 0, tail = 0;
        out[tail++] = r * cols + c;
        mark[r * cols + c] = true;
        while (head < tail) {
            int id = out[head++];
            int n = neighbors(id / cols, id % cols, nb);
            for (int i = 0; i < n; i++) {
                int j = nb[i];
                if (!mark[j] && cell[j] == color) { mark[j] = true; out[tail++] = j; }
            }
        }
        return tail;
    }

    /** 找出和顶上不连着的泡泡（会掉下去），写进 out，返回个数。 */
    int floating(int[] out) {
        Arrays.fill(mark, false);
        int head = 0, tail = 0;
        for (int c = 0; c < width(0); c++) if (cell[c] != EMPTY) { mark[c] = true; queue[tail++] = c; }
        while (head < tail) {
            int id = queue[head++];
            int n = neighbors(id / cols, id % cols, nb);
            for (int i = 0; i < n; i++) {
                int j = nb[i];
                if (!mark[j] && cell[j] != EMPTY) { mark[j] = true; queue[tail++] = j; }
            }
        }
        int n = 0;
        for (int i = 0; i < cell.length; i++) if (cell[i] != EMPTY && !mark[i]) out[n++] = i;
        return n;
    }

    int count() {
        int n = 0;
        for (int v : cell) if (v != EMPTY) n++;
        return n;
    }

    /** 盘面上还有哪些颜色（按位）。 */
    int colorMask() {
        int m = 0;
        for (int v : cell) if (v != EMPTY) m |= 1 << v;
        return m;
    }

    int lowestRow() {
        for (int r = rows - 1; r >= 0; r--)
            for (int c = 0; c < width(r); c++) if (cell[r * cols + c] != EMPTY) return r;
        return -1;
    }

    // ------------------------------------------------------------ 关卡

    static int colors(int lv, boolean baby) { return baby ? 3 : L_COLORS[lv]; }

    static int dropEvery(int lv) { return L_DROP[lv]; }

    static int rowsOf(int lv, boolean baby) { return baby ? Math.max(3, L_ROWS[lv] - 1) : L_ROWS[lv]; }

    /** 摆出第 lv 关（从 0 开始）的图案。每关一个用代码画的形状。 */
    void fillLevel(int lv, boolean baby) {
        clear();
        int nr = rowsOf(lv, baby), nc = colors(lv, baby);
        Random rnd = new Random(1000 + lv * 7919L);
        float mid = (cols - 1) / 2f;
        for (int r = 0; r < nr; r++) {
            for (int c = 0; c < width(r); c++) {
                float x = colX(r, c), dx = x - mid, adx = Math.abs(dx);
                int v = EMPTY;
                switch (lv) {
                    case 0:   // 一行一种颜色
                        v = r % nc;
                        break;
                    case 1:   // 大方块拼色
                        v = (r / 2 + (int) (x / 3)) % nc;
                        break;
                    case 2:   // 倒三角
                        if (adx <= mid + 0.6f - r * 1.05f) v = ((int) (adx / 1.6f) + r) % nc;
                        break;
                    case 3: {   // 爱心
                        float X = dx / 4.4f, Y = 1.22f - r / (float) (nr - 1) * 2.35f;
                        float a = X * X + Y * Y - 1;
                        if (a * a * a - X * X * Y * Y * Y <= 0) v = ((int) (adx + r) / 2) % nc;
                        break;
                    }
                    case 4: {   // 顶上一条横梁，下面挂一颗大菱形
                        float d = adx / (mid + 0.5f) + Math.abs(r - (nr - 1) / 2f) / (nr / 2f);
                        if (r == 0 || d <= 1f) v = r == 0 ? (int) (x / 4) % nc : (int) (d * 3.2f) % nc;
                        break;
                    }
                    case 5:   // 竖条纹，每三行错一下
                        v = ((int) (x / 2) + r / 3) % nc;
                        break;
                    case 6:   // 拱桥：上面两行桥面，下面两条桥腿，中间挂个小铃铛
                        if (r < 2 || adx > 3.4f || (adx < 0.8f && r < nr - 2)) v = (r + (int) (adx / 2)) % nc;
                        break;
                    case 8: {   // 折线
                        int zig = Math.abs((r % 4) - 2);
                        v = (int) Math.floor((x + zig * 1.5f) / 2f) % nc;
                        break;
                    }
                    case 9: {   // 小花
                        float cy = (nr - 1) / 2f, ddx = dx / 1.15f, ddy = r - cy;
                        float d = (float) Math.sqrt(ddx * ddx + ddy * ddy);
                        double ang = Math.atan2(ddy, ddx);
                        if (r == 0 || d < 2.3f + 1.9f * Math.abs(Math.cos(3 * ang))) {
                            if (d < 1.5f) v = 1 % nc;
                            else v = (2 + (int) ((ang + Math.PI) / (Math.PI / 3))) % nc;
                        }
                        break;
                    }
                    case 10: {   // 彩虹圈
                        float ddy = r + 1.5f;
                        v = (int) (Math.sqrt(dx * dx + ddy * ddy) / 1.5f) % nc;
                        break;
                    }
                    default: {   // 7、11：随机的一小团一小团
                        if (lv == 11 && r > 1 && rnd.nextFloat() < 0.12f) break;
                        int left = c > 0 ? get(r, c - 1) : EMPTY, up = r > 0 ? get(r - 1, c) : EMPTY;
                        float p = rnd.nextFloat();
                        if (left != EMPTY && p < 0.3f) v = left;
                        else if (up != EMPTY && p < 0.5f) v = up;
                        else v = rnd.nextInt(nc);
                        break;
                    }
                }
                set(r, c, v);
            }
        }
        // 保证每个泡泡都挂在顶上
        int n = floating(tmp());
        for (int i = 0; i < n; i++) cell[tmpBuf[i]] = EMPTY;
    }

    private int[] tmpBuf;

    private int[] tmp() {
        if (tmpBuf == null) tmpBuf = new int[cell.length];
        return tmpBuf;
    }
}
