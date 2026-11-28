package com.jack.tvcheckers;

import java.util.Random;

/**
 * 跳棋（星形棋盘）的规则和电脑 AI，纯 Java，不依赖 Android，方便单独测试。
 * 坐标用立方坐标 (x, y, z)，x + y + z = 0。121 个洞 = 两个大三角形 {各坐标 ≥ -4} ∪ {各坐标 ≤ 4} 的并集。
 * 六个角各 10 个洞，用 (轴, 正负) 表示：坐标[轴] × 正负 > 4。每个玩家从自己的角出发，走到正对面的角。
 * 走法：走到相邻的空洞；或者隔着相邻的一颗子（谁的都行）跳到正后方的空洞，可以连着跳很多下。
 * 赢：对面的角全部被占满，而且里面至少有一颗是自己的（防止别人赖在你的终点不走）。
 * AI：给每一步算“往前走了多少”，再往后看自己的下一步（简单的前瞻），落后的子优先追上。
 */
final class Checkers {
    static final int HOLES = 121, EMPTY = -1;
    static final int[] DX = {1, 1, 0, -1, -1, 0}, DY = {-1, 0, 1, 1, 0, -1}, DZ = {0, -1, -1, 0, 1, 1};
    static final int EASY = 0, NORMAL = 1;

    static final int[] X = new int[HOLES], Y = new int[HOLES], Z = new int[HOLES];
    static final int[][] NB = new int[HOLES][6], JP = new int[HOLES][6];
    private static final int[][] INDEX = new int[17][17];   // [x + 8][z + 8]

    static {
        for (int[] row : INDEX) java.util.Arrays.fill(row, -1);
        int n = 0;
        // 从上到下（z 从小到大）、从左到右排号，方便画
        for (int z = -8; z <= 8; z++)
            for (int x = -8; x <= 8; x++) {
                int y = -x - z;
                if (y < -8 || y > 8) continue;
                boolean t1 = x >= -4 && y >= -4 && z >= -4, t2 = x <= 4 && y <= 4 && z <= 4;
                if (!t1 && !t2) continue;
                X[n] = x; Y[n] = y; Z[n] = z;
                INDEX[x + 8][z + 8] = n++;
            }
        for (int i = 0; i < HOLES; i++)
            for (int d = 0; d < 6; d++) {
                NB[i][d] = at(X[i] + DX[d], Z[i] + DZ[d]);
                JP[i][d] = at(X[i] + 2 * DX[d], Z[i] + 2 * DZ[d]);
            }
    }

    static int at(int x, int z) {
        if (x < -8 || x > 8 || z < -8 || z > 8) return -1;
        int y = -x - z;
        if (y < -8 || y > 8) return -1;
        return INDEX[x + 8][z + 8];
    }

    static int coord(int i, int axis) { return axis == 0 ? X[i] : axis == 1 ? Y[i] : Z[i]; }

    /** 角：0 下(z>4) 1 上(z<-4) 2 右上(x>4) 3 左下(x<-4) 4 左上(y>4) 5 右下(y<-4)。 */
    static final int[] CORNER_AXIS = {2, 2, 0, 0, 1, 1}, CORNER_SIGN = {1, -1, 1, -1, 1, -1};

    static boolean inCorner(int i, int corner) { return coord(i, CORNER_AXIS[corner]) * CORNER_SIGN[corner] > 4; }
    static int opposite(int corner) { return corner ^ 1; }

    final int[] b = new int[HOLES];
    int players;
    final int[] home = new int[3], target = new int[3];
    final int[] tip = new int[3];
    int turn;      // 轮到第几个玩家
    int moves;     // 一共走了多少步
    final int[] lastFrom = new int[3], lastTo = new int[3];

    Checkers(int players) { reset(players); }

    void reset(int np) {
        players = np;
        java.util.Arrays.fill(b, EMPTY);
        int[] corners = np == 2 ? new int[]{0, 1} : new int[]{0, 2, 4};
        for (int p = 0; p < np; p++) {
            home[p] = corners[p];
            target[p] = opposite(corners[p]);
            int ax = CORNER_AXIS[target[p]], sg = CORNER_SIGN[target[p]];
            int[] c = new int[3];
            // 终点角的尖：坐标[轴] = 8 × 正负，其它两个 = -4 × 正负
            c[ax] = 8 * sg;
            for (int k = 0; k < 3; k++) if (k != ax) c[k] = -4 * sg;
            tip[p] = at(c[0], c[2]);
            for (int i = 0; i < HOLES; i++) if (inCorner(i, home[p])) b[i] = p;
            lastFrom[p] = lastTo[p] = -1;
        }
        turn = 0; moves = 0;
    }

    Checkers copy() {
        Checkers c = new Checkers(players);
        System.arraycopy(b, 0, c.b, 0, HOLES);
        c.turn = turn; c.moves = moves;
        System.arraycopy(lastFrom, 0, c.lastFrom, 0, 3);
        System.arraycopy(lastTo, 0, c.lastTo, 0, 3);
        return c;
    }

    static int dist(int a, int c) {
        return Math.max(Math.abs(X[a] - X[c]), Math.max(Math.abs(Y[a] - Y[c]), Math.abs(Z[a] - Z[c])));
    }

    // ------------------------------------------------------------------ 走法

    /**
     * 从 f 出发能到的所有洞，写进 dest；parent[洞] = 跳过来之前的洞（走一步的话 = f），给动画画路线用。
     * 返回个数。
     */
    int destinations(int f, int[] dest, int[] parent) {
        java.util.Arrays.fill(parent, -2);
        int n = 0;
        parent[f] = -1;
        for (int d = 0; d < 6; d++) {
            int t = NB[f][d];
            if (t >= 0 && b[t] == EMPTY) { parent[t] = f; dest[n++] = t; }
        }
        // 连跳：广度优先
        int[] queue = new int[HOLES];
        int qh = 0, qt = 0;
        queue[qt++] = f;
        while (qh < qt) {
            int cur = queue[qh++];
            for (int d = 0; d < 6; d++) {
                int over = NB[cur][d], t = JP[cur][d];
                if (over < 0 || t < 0 || b[over] == EMPTY || b[t] != EMPTY || t == f) continue;
                if (parent[t] != -2) continue;
                parent[t] = cur;
                dest[n++] = t;
                queue[qt++] = t;
            }
        }
        return n;
    }

    /** 路线：从 f 到 t 经过的洞（含两头）。 */
    static int path(int f, int t, int[] parent, int[] out) {
        int n = 0, c = t;
        int[] tmp = new int[HOLES];
        while (c != -1 && c != f) { tmp[n++] = c; c = parent[c]; }
        out[0] = f;
        for (int k = 0; k < n; k++) out[k + 1] = tmp[n - 1 - k];
        return n + 1;
    }

    boolean canMove(int f) {
        if (b[f] == EMPTY) return false;
        for (int d = 0; d < 6; d++) {
            int t = NB[f][d];
            if (t >= 0 && b[t] == EMPTY) return true;
            int j = JP[f][d];
            if (t >= 0 && j >= 0 && b[t] != EMPTY && b[j] == EMPTY) return true;
        }
        return false;
    }

    boolean isLegal(int f, int t) {
        if (f < 0 || t < 0 || b[f] != turn || b[t] != EMPTY) return false;
        int[] dest = new int[HOLES], parent = new int[HOLES];
        int n = destinations(f, dest, parent);
        for (int k = 0; k < n; k++) if (dest[k] == t) return true;
        return false;
    }

    void move(int f, int t) {
        b[t] = b[f]; b[f] = EMPTY;
        lastFrom[turn] = f; lastTo[turn] = t;
        moves++;
    }

    void nextTurn() { turn = (turn + 1) % players; }

    int inTarget(int p) {
        int n = 0;
        for (int i = 0; i < HOLES; i++) if (b[i] == p && inCorner(i, target[p])) n++;
        return n;
    }

    boolean won(int p) {
        int mine = 0;
        for (int i = 0; i < HOLES; i++) {
            if (!inCorner(i, target[p])) continue;
            if (b[i] == EMPTY) return false;
            if (b[i] == p) mine++;
        }
        return mine > 0;
    }

    boolean hasMove(int p) {
        for (int i = 0; i < HOLES; i++) if (b[i] == p && canMove(i)) return true;
        return false;
    }

    // ------------------------------------------------------------------ AI

    /** 这个玩家离终点还差多少（越小越好）：每颗子到终点尖的距离，落后的子多算一点。 */
    int remaining(int p) {
        int sum = 0, worst = 0;
        for (int i = 0; i < HOLES; i++) {
            if (b[i] != p) continue;
            int d = dist(i, tip[p]);
            sum += d;
            worst = Math.max(worst, d);
        }
        return sum * 4 + worst * 3;
    }

    /** 选一步，返回 from | to << 8；没得走返回 -1。 */
    int bestMove(int level, Random rnd) {
        int p = turn;
        int[] dest = new int[HOLES], parent = new int[HOLES];
        int[] dest2 = new int[HOLES], parent2 = new int[HOLES];
        int base = remaining(p);
        int best = -1;
        double bestV = -1e18;
        for (int f = 0; f < HOLES; f++) {
            if (b[f] != p) continue;
            int n = destinations(f, dest, parent);
            for (int k = 0; k < n; k++) {
                int t = dest[k];
                b[t] = p; b[f] = EMPTY;
                double v;
                if (won(p)) v = 1e9;
                else {
                    int now = remaining(p);
                    v = base - now;
                    // 别把已经进了终点的子挪出来，也别在出发的角里磨蹭
                    if (inCorner(f, target[p]) && !inCorner(t, target[p])) v -= 30;
                    if (t == lastFrom[p] && f == lastTo[p]) v -= 25;   // 别来回走
                    if (level == NORMAL) {
                        // 往后看一步：我下一步最多还能前进多少
                        int follow = 0;
                        for (int f2 = 0; f2 < HOLES; f2++) {
                            if (b[f2] != p) continue;
                            int n2 = destinations(f2, dest2, parent2);
                            int d0 = dist(f2, tip[p]);
                            for (int k2 = 0; k2 < n2; k2++) {
                                int gain = d0 - dist(dest2[k2], tip[p]);
                                if (gain > follow) follow = gain;
                            }
                        }
                        v += follow * 2.0;
                        v += rnd.nextDouble() * 0.5;
                    } else {
                        v += rnd.nextDouble() * 6;   // 简单：随便一点
                        if (v > 0 && rnd.nextInt(3) == 0) v *= 0.4;
                    }
                }
                b[f] = p; b[t] = EMPTY;
                if (v > bestV) { bestV = v; best = f | (t << 8); }
            }
        }
        return best;
    }
}
