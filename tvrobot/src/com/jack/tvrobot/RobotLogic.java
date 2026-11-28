package com.jack.tvrobot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * 小机器人编程的规则（纯 Java，游戏和离线校验共用）。
 *
 * 俯视网格：. 草地  # 大树（不能走也不能跳过）  ~ 小河、r 石头（不能走，可以跳过去）
 *   * 星星（站上去按「拿」才收）  k 钥匙（站上去按「拿」）  g 木门（带着钥匙走进去就打开，用掉一把）
 *   F 小旗（终点）。跳只能越过石头或小河。  N E S W 机器人起点和朝向；地图里没有 F 时，起点就是终点。
 * 指令：前进、左转、右转、跳（向前跳两格，越过中间一格）、拿、函数（执行一遍函数那一行）。
 * 「重复」是加在一块积木上的 ×N 角标。收齐所有星星并站在小旗上就过关（中途做到就立刻过关）。
 */
final class RobotLogic {
    static final int FWD = 0, LEFT = 1, RIGHT = 2, JUMP = 3, GRAB = 4, FUNC = 5;
    static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
    static final int OK = 0, BUMP = 1, NOTHING = 2;
    static final String OPS = "FLRJGP";

    final int w, h, fx, fy, totalStars;
    final char[][] t;
    int x, y, dir, keys, stars;

    RobotLogic(String[] rows) {
        h = rows.length;
        int ww = 0;
        for (String r : rows) ww = Math.max(ww, r.length());
        w = ww;
        t = new char[h][w];
        int ffx = -1, ffy = -1, ts = 0;
        for (int yy = 0; yy < h; yy++)
            for (int xx = 0; xx < w; xx++) {
                char c = xx < rows[yy].length() ? rows[yy].charAt(xx) : '#';
                int d = "NESW".indexOf(c);
                if (d >= 0) { x = xx; y = yy; dir = d; c = '.'; }
                if (c == 'F') { ffx = xx; ffy = yy; }
                if (c == '*') ts++;
                t[yy][xx] = c;
            }
        if (ffx < 0) { ffx = x; ffy = y; t[y][x] = 'F'; }
        fx = ffx; fy = ffy; totalStars = ts;
    }

    private RobotLogic(RobotLogic o) {
        w = o.w; h = o.h; fx = o.fx; fy = o.fy; totalStars = o.totalStars;
        t = new char[h][];
        for (int i = 0; i < h; i++) t[i] = o.t[i].clone();
        x = o.x; y = o.y; dir = o.dir; keys = o.keys; stars = o.stars;
    }

    RobotLogic copy() { return new RobotLogic(this); }

    char tile(int xx, int yy) { return xx < 0 || yy < 0 || xx >= w || yy >= h ? '#' : t[yy][xx]; }

    private boolean walkable(int xx, int yy) {
        char c = tile(xx, yy);
        return c == '.' || c == '*' || c == 'F' || c == 'k';
    }

    boolean won() { return x == fx && y == fy && stars == totalStars; }

    /** 执行一条基本指令（FUNC 不在这里处理）。 */
    int step(int op) {
        switch (op) {
            case FWD: {
                int nx = x + DX[dir], ny = y + DY[dir];
                if (tile(nx, ny) == 'g' && keys > 0) { t[ny][nx] = '.'; keys--; x = nx; y = ny; return OK; }
                if (!walkable(nx, ny)) return BUMP;
                x = nx; y = ny;
                return OK;
            }
            case LEFT: dir = (dir + 3) % 4; return OK;
            case RIGHT: dir = (dir + 1) % 4; return OK;
            case JUMP: {
                int mx = x + DX[dir], my = y + DY[dir], nx = mx + DX[dir], ny = my + DY[dir];
                char m = tile(mx, my);
                if (m != 'r' && m != '~') return BUMP;   // 只能跳过石头和小河
                if (!walkable(nx, ny)) return BUMP;
                x = nx; y = ny;
                return OK;
            }
            case GRAB: {
                char c = t[y][x];
                if (c == '*') { t[y][x] = '.'; stars++; return OK; }
                if (c == 'k') { t[y][x] = '.'; keys++; return OK; }
                return NOTHING;
            }
        }
        return NOTHING;
    }

    // ------------------------------------------------------------------ 程序

    /** 展开后的一步：指令 + 在哪一行第几块（用来高亮）+ 重复到第几次。 */
    static final class Step {
        int op, mi, mIter, mReps, fi = -1, fIter, fReps;
    }

    /** 程序每一行是 int[]{指令, 重复次数} 的列表。 */
    static ArrayList<Step> flatten(ArrayList<int[]> main, ArrayList<int[]> func, int limit) {
        ArrayList<Step> out = new ArrayList<>();
        for (int i = 0; i < main.size() && out.size() < limit; i++) {
            int[] b = main.get(i);
            for (int r = 0; r < b[1] && out.size() < limit; r++) {
                if (b[0] == FUNC) {
                    if (func == null || func.isEmpty()) {   // 空函数：也算一步，什么都不做
                        Step s = new Step(); s.op = FUNC; s.mi = i; s.mIter = r; s.mReps = b[1]; out.add(s);
                        continue;
                    }
                    for (int j = 0; j < func.size() && out.size() < limit; j++) {
                        int[] fb = func.get(j);
                        for (int q = 0; q < fb[1] && out.size() < limit; q++) {
                            Step s = new Step(); s.op = fb[0]; s.mi = i; s.mIter = r; s.mReps = b[1];
                            s.fi = j; s.fIter = q; s.fReps = fb[1];
                            out.add(s);
                        }
                    }
                } else {
                    Step s = new Step(); s.op = b[0]; s.mi = i; s.mIter = r; s.mReps = b[1]; out.add(s);
                }
            }
        }
        return out;
    }

    /** 跑一遍：返回 1 过关，0 跑完没过关，-1 撞到了（state 停在撞之前）。 */
    static int run(RobotLogic s, ArrayList<int[]> main, ArrayList<int[]> func) {
        for (Step st : flatten(main, func, 400)) {
            if (st.op == FUNC) continue;
            if (s.step(st.op) == BUMP) return -1;
            if (s.won()) return 1;
        }
        return 0;
    }

    /** "F3RG|JG" → 两行程序（数字 = 重复次数）。 */
    static ArrayList<int[]>[] parse(String prog) {
        @SuppressWarnings("unchecked")
        ArrayList<int[]>[] r = new ArrayList[]{new ArrayList<int[]>(), new ArrayList<int[]>()};
        int line = 0;
        for (int i = 0; i < prog.length(); i++) {
            char c = prog.charAt(i);
            if (c == '|') { line = 1; continue; }
            if (c >= '2' && c <= '9') { r[line].get(r[line].size() - 1)[1] = c - '0'; continue; }
            r[line].add(new int[]{OPS.indexOf(c), 1});
        }
        return r;
    }

    String key() {
        StringBuilder sb = new StringBuilder();
        sb.append((char) (x + 65)).append((char) (y + 65)).append(dir).append(keys);
        for (int yy = 0; yy < h; yy++) for (int xx = 0; xx < w; xx++) {
            char c = t[yy][xx];
            if (c == '*' || c == 'k' || c == 'g') sb.append((char) ('a' + (yy * w + xx) % 26));
        }
        return sb.toString();
    }

    /** 用基本指令（ops 里允许的）走到终点的最短指令序列；走不到返回 null。 */
    static int[] bfs(RobotLogic start, String ops) {
        if (start.won()) return new int[0];
        HashMap<String, String> par = new HashMap<>();
        HashMap<String, Integer> how = new HashMap<>();
        HashMap<String, RobotLogic> st = new HashMap<>();
        ArrayDeque<String> q = new ArrayDeque<>();
        String k0 = start.key();
        par.put(k0, null); st.put(k0, start); q.add(k0);
        while (!q.isEmpty() && par.size() < 200000) {
            String k = q.poll();
            RobotLogic s = st.remove(k);
            for (int op = 0; op < 5; op++) {
                if (ops.indexOf(OPS.charAt(op)) < 0) continue;
                RobotLogic n = s.copy();
                if (n.step(op) != OK) continue;
                String nk = n.key();
                if (par.containsKey(nk)) continue;
                par.put(nk, k); how.put(nk, op);
                if (n.won()) {
                    ArrayList<Integer> path = new ArrayList<>();
                    for (String c = nk; par.get(c) != null; c = par.get(c)) path.add(0, how.get(c));
                    int[] r = new int[path.size()];
                    for (int i = 0; i < r.length; i++) r[i] = path.get(i);
                    return r;
                }
                st.put(nk, n); q.add(nk);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 关卡

    static final class Level {
        final String name, ops, ref;
        final String[] map;
        final int mainSlots, funcSlots;
        Level(String name, String ops, int mainSlots, int funcSlots, String ref, String... map) {
            this.name = name; this.ops = ops; this.mainSlots = mainSlots; this.funcSlots = funcSlots; this.ref = ref; this.map = map;
        }
        /** 参考答案用了几块积木（重复角标不算块）。 */
        int par() { ArrayList<int[]>[] p = parse(ref); return p[0].size() + p[1].size(); }
        boolean hasLoop() { return ops.indexOf('X') >= 0; }
        boolean hasFunc() { return ops.indexOf('P') >= 0; }
    }

    // ops：F 前进 L 左转 R 右转 J 跳 G 拿 P 函数 X 重复
    static final Level[] LEVELS = {
            new Level("向前走", "F", 6, 0, "FFFF", "E...F"),
            new Level("往上走", "F", 6, 0, "FFF", "..F..", ".....", ".....", "..N.."),
            new Level("向右转", "FR", 8, 0, "FFRFF", "E..", "##.", "##F"),
            new Level("向左转", "FL", 8, 0, "FFLFF", "##F", "##.", "E.."),
            new Level("绕过大树", "FLR", 10, 0, "LFRFFFRF", "....", "E##F"),
            new Level("拿星星", "FG", 8, 0, "FFGFF", "E.*.F"),
            new Level("两颗星星", "FRG", 12, 0, "FGFRFGFRFF", "E*.", "##*", "F.."),
            new Level("跳过石头", "FJ", 6, 0, "FJF", "E.r.F"),
            new Level("跳过小河", "FJR", 10, 0, "FJRFFRJF", "E.~.", "###.", "F.~."),
            new Level("石头后的星星", "FJRG", 12, 0, "FJGFRFFRJFF", "E.r*.", "####.", "F..~."),
            new Level("钥匙开门", "FG", 8, 0, "FGFFFF", "Ek.g.F"),
            new Level("钥匙在上面", "FLRG", 12, 0, "FFLFGRRFLFF", "..k##", "E..gF"),
            new Level("重复前进", "FX", 2, 0, "F7", "E......F"),
            new Level("重复和转弯", "FRX", 3, 0, "F3RF3", "E...", "###.", "###.", "###F"),
            new Level("跳跳跳", "FJX", 3, 0, "FJ3F", "E.r.r.r.F"),
            new Level("大弯路", "FRX", 5, 0, "F4RF3RF4", "E....#", "####.#", "####.#", "F....#"),
            new Level("函数小帮手", "FGP", 5, 2, "PPPPF|FG", "E****F"),
            new Level("函数加重复", "FGPX", 2, 2, "P6|FG", "E*****F"),
            new Level("爬楼梯", "FLRPX", 2, 4, "P5|FRFL", "E.####", "#..###", "##..##", "###..#", "####.F"),
            new Level("方形巡逻", "FRGPX", 2, 3, "P3|F3GR", "E..*", ".##.", ".##.", "F..*"),
            new Level("跳过一排石头", "JGPX", 2, 2, "P4|JG", "Er*r*r*rF"),
            new Level("绕湖一圈", "FRGPX", 2, 3, "P4|F4GR", "E...*", "F~~~.", ".~~~.", ".~~~.", "*...*"),
            new Level("跳水圈", "JGRPX", 2, 3, "P4|JGR", "E~*", "~#~", "*~*"),
            new Level("小迷宫", "FLRX", 11, 0, "FRF2LF2LF2RF2RF2", "E.#...", "#.#.#.", "#...#F"),
            new Level("两把钥匙", "FRGX", 9, 0, "F2GF4RF2RF2GF4", "E.k.g..", "######.", "F.g.k.."),
            new Level("Z 字跳", "FJLRPX", 2, 4, "P3F|JRFL", "Er.#####", "##.r.###", "####.r.#", "######.F"),
            new Level("钥匙开三道门", "FGPX", 2, 3, "P7|FG", "EkgkgkgF"),
            new Level("终极挑战", "FJRGPX", 1, 5, "P4|F2JF2GR", "E..r..*", ".~~~~~.", ".~###~.", "r~###~r", ".~###~.", ".~~~~~.", "*..r..*"),
    };
}
