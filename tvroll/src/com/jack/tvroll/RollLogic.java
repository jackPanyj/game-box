package com.jack.tvroll;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

/**
 * 滚滚球的规则（纯 Java，不依赖 Android，游戏里和离线校验程序共用同一份）。
 *
 * 侧视网格，小球只能 ◀ ▶ 滚一格，然后按重力结算：
 *   #  墙          .  空           O  小球起点      C  饼干（终点，碰到就过关）
 *   B  木箱：被球横着推一格（后面要空），会掉落，在冰上会一直滑
 *   J  果冻：球横着滚进去就把它吃掉；从上面压着它不会吃（能站在上面）
 *   I  冰块：站在冰上横着滚会一直滑，直到撞到东西或者掉下去
 *   ^  向上的风扇：上方一列的风把球托起来，托到顶就悬停
 *   >  向右吹的风扇、<  向左吹的风扇：这一行的风把球一路吹走，吹的时候不往下掉
 *   S  开关：球或箱子压一下，所有门 D 永久打开
 *   D  门：关着时是墙
 *   K  钥匙：滚到上面就捡起来       L  锁：带着钥匙横着滚进去，锁就打开（用掉一把钥匙）
 * 箱子不受风影响，会挡风；只有一个箱子能被推（箱子后面还有箱子就推不动）。
 */
final class RollLogic {
    static final char EMPTY = '.', WALL = '#', JELLY = 'J', ICE = 'I', FAN_UP = '^', FAN_R = '>', FAN_L = '<',
            SWITCH = 'S', DOOR = 'D', KEY = 'K', LOCK = 'L', COOKIE = 'C';

    final int w, h;
    final char[][] t;
    int bx, by, keys, ballMom;
    int[] cx, cy, cmom;
    boolean doorsOpen, won;

    RollLogic(String[] rows) {
        h = rows.length;
        int ww = 0;
        for (String r : rows) ww = Math.max(ww, r.length());
        w = ww;
        t = new char[h][w];
        ArrayList<int[]> crates = new ArrayList<>();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                char ch = x < rows[y].length() ? rows[y].charAt(x) : WALL;
                if (ch == ' ') ch = EMPTY;
                if (ch == 'O') { bx = x; by = y; ch = EMPTY; }
                if (ch == 'B') { crates.add(new int[]{x, y}); ch = EMPTY; }
                t[y][x] = ch;
            }
        int n = crates.size();
        cx = new int[n]; cy = new int[n]; cmom = new int[n];
        for (int i = 0; i < n; i++) { cx[i] = crates.get(i)[0]; cy[i] = crates.get(i)[1]; }
        settle(null);
    }

    private RollLogic(RollLogic o) {
        w = o.w; h = o.h;
        t = new char[h][];
        for (int y = 0; y < h; y++) t[y] = o.t[y].clone();
        bx = o.bx; by = o.by; keys = o.keys; ballMom = o.ballMom;
        cx = o.cx.clone(); cy = o.cy.clone(); cmom = o.cmom.clone();
        doorsOpen = o.doorsOpen; won = o.won;
    }

    RollLogic copy() { return new RollLogic(this); }

    char tile(int x, int y) { return x < 0 || y < 0 || x >= w || y >= h ? WALL : t[y][x]; }

    int crateAt(int x, int y) {
        for (int i = 0; i < cx.length; i++) if (cx[i] == x && cy[i] == y) return i;
        return -1;
    }

    /** 这个格子本身是空气（不算箱子和球）：空、开关、钥匙、饼干、开着的门。 */
    boolean airTile(int x, int y) {
        char c = tile(x, y);
        return c == EMPTY || c == SWITCH || c == KEY || c == COOKIE || (c == DOOR && doorsOpen);
    }

    boolean ballFree(int x, int y) { return airTile(x, y) && crateAt(x, y) < 0; }

    private boolean crateFree(int x, int y) {
        char c = tile(x, y);
        return (c == EMPTY || c == SWITCH || (c == DOOR && doorsOpen)) && crateAt(x, y) < 0 && !(x == bx && y == by);
    }

    /** 球横着进入 (x,y)：空气直接进；果冻吃掉进；有钥匙时锁打开进。 */
    private boolean ballEnterH(int x, int y) {
        if (ballFree(x, y)) return true;
        if (crateAt(x, y) >= 0) return false;
        char c = tile(x, y);
        if (c == JELLY) { t[y][x] = EMPTY; return true; }
        if (c == LOCK && keys > 0) { t[y][x] = EMPTY; keys--; return true; }
        return false;
    }

    private void onBallCell() {
        char c = t[by][bx];
        if (c == KEY) { keys++; t[by][bx] = EMPTY; }
        else if (c == COOKIE) won = true;
        else if (c == SWITCH) doorsOpen = true;
    }

    /** 风能吹过的格子：空气（球不挡风）。 */
    boolean windPass(int x, int y) { return airTile(x, y) && crateAt(x, y) < 0; }

    boolean inUpWind(int x, int y) {
        for (int yy = y + 1; yy < h; yy++) {
            if (tile(x, yy) == FAN_UP) return true;
            if (!windPass(x, yy)) return false;
        }
        return false;
    }

    int sideWind(int x, int y) {
        int wd = 0;
        for (int xx = x - 1; xx >= 0; xx--) {
            if (tile(xx, y) == FAN_R) { wd++; break; }
            if (!windPass(xx, y)) break;
        }
        for (int xx = x + 1; xx < w; xx++) {
            if (tile(xx, y) == FAN_L) { wd--; break; }
            if (!windPass(xx, y)) break;
        }
        return wd;
    }

    /** 每一小步之后的快照（给动画用）。frames 为 null 时不记录（求解器用）。 */
    boolean move(int dir, ArrayList<RollLogic> frames) {
        if (won) return false;
        int nx = bx + dir;
        int ci = crateAt(nx, by);
        if (ci >= 0) {
            if (!crateFree(nx + dir, by)) return false;
            cx[ci] = nx + dir; cmom[ci] = dir;
            if (t[by][cx[ci]] == SWITCH) doorsOpen = true;
        } else if (!ballEnterH(nx, by)) return false;
        bx = nx; ballMom = dir;
        onBallCell();
        if (frames != null) frames.add(copy());
        settle(frames);
        return true;
    }


    private void settle(ArrayList<RollLogic> frames) {
        int n = cx.length;
        Integer[] ord = new Integer[n];
        for (int i = 0; i < n; i++) ord[i] = i;
        for (int iter = 0; iter < 400 && !won; iter++) {
            boolean moved = false;
            final int[] fy = cy;
            Arrays.sort(ord, (a, b) -> fy[b] - fy[a]);   // 下面的箱子先掉
            for (int k = 0; k < n; k++) {
                int i = ord[k];
                if (crateFree(cx[i], cy[i] + 1)) { cy[i]++; cmom[i] = 0; moved = true; }
                else if (cmom[i] != 0 && tile(cx[i], cy[i] + 1) == ICE && crateFree(cx[i] + cmom[i], cy[i])) { cx[i] += cmom[i]; moved = true; }
                else cmom[i] = 0;
                if (t[cy[i]][cx[i]] == SWITCH) doorsOpen = true;
            }
            boolean up = inUpWind(bx, by);
            int wd;
            if (up && ballFree(bx, by - 1)) { by--; ballMom = 0; moved = true; onBallCell(); }
            else if (!up && (wd = sideWind(bx, by)) != 0 && ballFree(bx + wd, by)) { bx += wd; ballMom = 0; moved = true; onBallCell(); }
            else if (!up && ballFree(bx, by + 1)) { by++; ballMom = 0; moved = true; onBallCell(); }
            else if (ballMom != 0 && tile(bx, by + 1) == ICE && ballEnterH(bx + ballMom, by)) { bx += ballMom; moved = true; onBallCell(); }
            else ballMom = 0;
            if (!moved) break;
            if (frames != null) frames.add(copy());
        }
    }

    String key() {
        StringBuilder sb = new StringBuilder(w * h + 16);
        sb.append((char) (bx + 64)).append((char) (by + 64)).append((char) (keys + 48)).append(doorsOpen ? '1' : '0');
        int n = cx.length;
        int[] cs = new int[n];
        for (int i = 0; i < n; i++) cs[i] = cy[i] * 64 + cx[i];
        Arrays.sort(cs);
        for (int v : cs) sb.append((char) (v + 32));
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                char c = t[y][x];
                if (c == JELLY || c == KEY || c == LOCK) sb.append((char) ('a' + (y * w + x) % 26));
                else if (c == EMPTY) sb.append('.');
            }
        return sb.toString();
    }

    /**
     * 广度优先求最少步数的走法；返回方向序列（-1 左 / 1 右），找不到返回 null。
     * maxNodes 防止在电视上算太久。
     */
    static int[] solve(RollLogic start, int maxNodes) {
        if (start.won) return new int[0];
        HashMap<String, String> parent = new HashMap<>();
        HashMap<String, Integer> how = new HashMap<>();
        HashMap<String, RollLogic> states = new HashMap<>();
        ArrayDeque<String> q = new ArrayDeque<>();
        String k0 = start.key();
        parent.put(k0, null);
        states.put(k0, start);
        q.add(k0);
        while (!q.isEmpty() && parent.size() < maxNodes) {
            String k = q.poll();
            RollLogic s = states.remove(k);
            for (int d = -1; d <= 1; d += 2) {
                RollLogic n = s.copy();
                if (!n.move(d, null)) continue;
                String nk = n.key();
                if (parent.containsKey(nk)) continue;
                parent.put(nk, k);
                how.put(nk, d);
                if (n.won) {
                    ArrayList<Integer> path = new ArrayList<>();
                    for (String c = nk; parent.get(c) != null; c = parent.get(c)) path.add(0, how.get(c));
                    int[] r = new int[path.size()];
                    for (int i = 0; i < r.length; i++) r[i] = path.get(i);
                    return r;
                }
                states.put(nk, n);
                q.add(nk);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 关卡

    static final String[] NAMES = {
            "向前滚", "跳下台阶", "往左走", "选对洞口", "推箱子", "填两个坑",
            "吃果冻", "果冻挡洞", "冰面滑滑", "冰上推箱", "风扇电梯", "大风吹",
            "开关开门", "钥匙开锁", "箱子压开关", "果冻和箱子", "挡住风扇", "上上下下",
            "冰上两次推", "先开门再下去", "顶风前进", "钥匙绕一圈", "果冻城堡", "冰雪工厂",
            "大冒险", "饼干宝库",
    };

    static final String[][] LEVELS = {
            {"#########", "#.......#", "#O.....C#", "#########"},
            {"##########", "#O.......#", "####.....#", "#...###..#", "#.......C#", "##########"},
            {"##########", "#.....O..#", "#.########", "#C.......#", "##########"},
            {"############", "#....O.....#", "###.####.###", "#...#..#...#", "#...#..#..C#", "############"},
            {"##########", "#........#", "#O.B....C#", "####.#####", "##########"},
            {"###########", "#.........#", "#O.B.B...C#", "####.##.###", "###########"},
            {"##########", "#........#", "#O..JJ..C#", "##########"},
            {   // 8 果冻挡洞
                    "##########",
                    "#O..JJ...#",
                    "####.#####",
                    "#C.......#",
                    "##########",
            },
            {   // 9 冰面滑滑
                    "############",
                    "#O.........#",
                    "#IIIIIIII..#",
                    "#.......#..#",
                    "#.......#.C#",
                    "############",
            },
            {   // 10 冰上推箱
                    "#############",
                    "#O.B.......C#",
                    "#IIIIIIII.###",
                    "#############",
            },
            {   // 11 风扇电梯
                    "##########",
                    "#......C.#",
                    "#.########",
                    "#........#",
                    "#.......O#",
                    "#^########",
                    "##########",
            },
            {   // 12 大风吹
                    "############",
                    "#O.........#",
                    "##.#########",
                    "#>........C#",
                    "#..........#",
                    "############",
            },
            {   // 13 开关开门
                    "############",
                    "#..O....D.C#",
                    "#.#####.####",
                    "#...S......#",
                    "#######^####",
                    "############",
            },
            {   // 14 钥匙开锁
                    "############",
                    "#..O...L..C#",
                    "#.####.#####",
                    "#..K.......#",
                    "######^#####",
                    "############",
            },
            {   // 15 箱子压开关
                    "############",
                    "#O.B.....D.#",
                    "####S#####.#",
                    "##########C#",
                    "############",
            },
            {   // 16 果冻和箱子
                    "#############",
                    "#O..JB....JC#",
                    "######.######",
                    "#############",
            },
            {   // 17 挡住风扇
                    "############",
                    "#####.######",
                    "#####.######",
                    "#O.B......C#",
                    "#####.######",
                    "#####^######",
                    "############",
            },
            {   // 18 上上下下
                    "############",
                    "#....C.....#",
                    "#.##########",
                    "#..........#",
                    "#^########.#",
                    "#O.........#",
                    "##########^#",
                    "############",
            },
            {   // 19 冰上两次推
                    "##############",
                    "#O.B....B...C#",
                    "#IIIII.III.II#",
                    "##############",
            },
            {   // 20 先开门再下去
                    "#############",
                    "#....O.B....#",
                    "#.#######S###",
                    "#.###########",
                    "#.........DC#",
                    "#############",
            },
            {   // 21 顶风前进
                    "##############",
                    "#C..........##",
                    "##########.###",
                    "#O.B........<#",
                    "##########^###",
                    "##############",
            },
            {   // 22 钥匙绕一圈
                    "##############",
                    "#K..O....L..C#",
                    "#.######.#####",
                    "#.......J....#",
                    "########^#####",
                    "##############",
            },
            {   // 23 果冻城堡
                    "###############",
                    "#..B.J.O..B...#",
                    "##S########.###",
                    "###########.DC#",
                    "###########.###",
                    "###############",
            },
            {   // 24 冰雪工厂
                    "##############",
                    "#O.B.........#",
                    "#IIIII.IIIIII#",
                    "#...B........#",
                    "#.I.II.IIIIII#",
                    "#C############",
                    "##############",
            },
            {   // 25 大冒险
                    "###############",
                    "#K...O.B...L.C#",
                    "#.#######S.####",
                    "#.########.####",
                    "#.......D.....#",
                    "##########^####",
                    "###############",
            },
            {   // 26 饼干宝库
                    "#################",
                    "#.B..O.J.B..#.LC#",
                    "#S########.##.###",
                    "##.K.......D..###",
                    "##IIIIIIII.##^###",
                    "#################",
            },
    };
}
