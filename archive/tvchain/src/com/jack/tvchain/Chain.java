package com.jack.tvchain;

/**
 * 一串沿着轨道滚动的珠子，纯逻辑，不依赖 Android，可以单独测试（见 tvchain/test）。
 * pos 是珠子在轨道上走过的距离；下标 0 是最前面（离洞最近）的珠子。
 * - 最后面的珠子被推着往前走，挨着的珠子一个推一个；中间断开时，前面那段停下。
 * - 断口两边颜色一样，前面那段会被吸回来（越吸越快），碰上后再检查能不能消，形成连锁。
 * - 新插进来的珠子从 0 慢慢长大（grow），把前面的珠子缓缓挤开；消掉的珠子慢慢缩小再拿掉。
 */
final class Chain {
    static final float D = 44;   // 珠子直径
    static final int MAX = 240;
    static final byte NORMAL = 0, INSERT = 1, POP = 2;
    private static final float INSERT_T = 0.2f, POP_T = 0.28f, TOUCH = 1.5f;

    interface Listener {
        /** 一组珠子开始消失：count 个，combo = 第几次连锁（1 = 直接打中的）。 */
        void popped(int first, int count, int combo);
        /** 被吸回来的一段碰上了。 */
        void contact(int index);
    }

    int n;
    final int[] color = new int[MAX];
    final float[] pos = new float[MAX], grow = new float[MAX], size = new float[MAX], pullV = new float[MAX];
    final float[] fromX = new float[MAX], fromY = new float[MAX];   // 插入时飞来的位置（画面用）
    final byte[] st = new byte[MAX];
    final boolean[] check = new boolean[MAX], chained = new boolean[MAX];
    int combo;
    Listener listener;

    void clear() { n = 0; combo = 0; }

    /** 在最后面接一颗（开局摆队伍用），不带动画。 */
    void append(int c, float p) {
        if (n >= MAX) return;
        color[n] = c; pos[n] = p; grow[n] = 1; size[n] = 1; st[n] = NORMAL; check[n] = false; chained[n] = false; pullV[n] = 0;
        n++;
    }

    float spacing(int i) { return D * 0.5f * (size[i] + size[i + 1]); }

    /** i 和 i+1 是否挨着。 */
    boolean touching(int i) { return pos[i] - pos[i + 1] - spacing(i) <= TOUCH; }

    /**
     * 在下标 k 处插入一颗（插在原来的 k-1 和 k 之间），从 (fx,fy) 飞过来、慢慢长大。
     * afterHit = 插在被打中那颗的后面（被打中的是 k-1），否则插在它前面（被打中的是原来的 k）。
     * 新珠子贴着被打中的那颗放，这样就算另一边是断口也不会跑到断口里去。
     */
    int insert(int k, int c, float fx, float fy, boolean afterHit) {
        if (n >= MAX) return -1;
        k = Math.max(0, Math.min(n, k));
        for (int i = n; i > k; i--) copy(i - 1, i);
        n++;
        color[k] = c; grow[k] = 0; size[k] = 0; st[k] = INSERT; check[k] = false; chained[k] = false; pullV[k] = 0;
        fromX[k] = fx; fromY[k] = fy;
        boolean back = afterHit ? k > 0 : k + 1 >= n;
        if (back && k > 0) pos[k] = pos[k - 1] - D * 0.5f * size[k - 1];
        else if (k + 1 < n) pos[k] = pos[k + 1] + D * 0.5f * size[k + 1];
        else pos[k] = 0;
        return k;
    }

    private void copy(int a, int b) {
        color[b] = color[a]; pos[b] = pos[a]; grow[b] = grow[a]; size[b] = size[a]; st[b] = st[a];
        check[b] = check[a]; chained[b] = chained[a]; pullV[b] = pullV[a]; fromX[b] = fromX[a]; fromY[b] = fromY[a];
    }

    void remove(int k) {
        for (int i = k; i < n - 1; i++) copy(i + 1, i);
        n--;
    }

    /** 和 i 同色、挨着的一串（都不在动画里）：结果写进 runA/runB（含），返回长度。 */
    int runA, runB;

    int findRun(int i) {
        int c = color[i];
        int a = i, b = i;
        while (a > 0 && st[a - 1] == NORMAL && color[a - 1] == c && touching(a - 1)) a--;
        while (b < n - 1 && st[b + 1] == NORMAL && color[b + 1] == c && touching(b)) b++;
        runA = a; runB = b;
        return b - a + 1;
    }

    private int segStart(int i) {
        int k = i;
        while (k > 0 && touching(k - 1)) k--;
        return k;
    }

    static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }

    /** 推进 dt 秒：最后面那颗以 push 的速度往前推。 */
    void update(float dt, float push) {
        // 1. 长大 / 缩小
        for (int i = 0; i < n; i++) {
            if (st[i] == INSERT) {
                grow[i] += dt / INSERT_T;
                if (grow[i] >= 1) { grow[i] = 1; st[i] = NORMAL; check[i] = true; }
            } else if (st[i] == POP) {
                grow[i] -= dt / POP_T;
            }
            size[i] = easeOutCubic(Math.max(0, grow[i]));
        }
        for (int i = n - 1; i >= 0; i--) if (st[i] == POP && grow[i] <= 0) remove(i);
        if (n == 0) return;
        // 2. 最后面那颗往前推
        pos[n - 1] += push * dt;
        // 3. 断口两边同色：前面那段被吸回来
        for (int i = 0; i < n - 1; i++) {
            float gap = pos[i] - pos[i + 1] - spacing(i);
            if (gap > TOUCH && color[i] == color[i + 1] && st[i] != POP && st[i + 1] != POP) {
                pullV[i] = Math.min(pullV[i] + 2600 * dt, 1100);
                float mv = Math.min(pullV[i] * dt, gap);
                int a = segStart(i);
                for (int j = a; j <= i; j++) pos[j] -= mv;
                if (mv >= gap - 0.01f) {
                    pullV[i] = 0;
                    check[i + 1] = true; chained[i + 1] = true;
                    if (listener != null) listener.contact(i);
                }
            } else pullV[i] = 0;
        }
        // 4. 后面的推前面的（不重叠）
        for (int i = n - 2; i >= 0; i--) {
            float need = pos[i + 1] + spacing(i);
            if (pos[i] < need) pos[i] = need;
        }
        // 5. 检查消除
        for (int i = 0; i < n; i++) {
            if (!check[i] || st[i] != NORMAL) continue;
            boolean ch = chained[i];
            check[i] = false; chained[i] = false;
            int len = findRun(i);
            if (len >= 3) {
                combo = ch ? combo + 1 : 1;
                for (int j = runA; j <= runB; j++) { st[j] = POP; check[j] = false; }
                if (listener != null) listener.popped(runA, len, combo);
            }
        }
    }

    /** 还在场上（没在消失）的珠子有哪些颜色（按位）。 */
    int colorMask() {
        int m = 0;
        for (int i = 0; i < n; i++) if (st[i] != POP) m |= 1 << color[i];
        return m;
    }

    int alive() {
        int k = 0;
        for (int i = 0; i < n; i++) if (st[i] != POP) k++;
        return k;
    }

    boolean busy() {
        for (int i = 0; i < n; i++) if (st[i] != NORMAL || pullV[i] > 0) return true;
        return false;
    }
}
