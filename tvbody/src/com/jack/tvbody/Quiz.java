package com.jack.tvbody;

import java.util.Random;

/** 认识身体的题库、热点位置和出题逻辑（纯 Java，没有 Android 依赖，方便单独自测）。 */
final class Quiz {
    // ---- 身体部位（和 Toon 的比例对齐：本地单位，脚底 (0,0)，头顶约 -200）----
    static final int HAIR = 0, EYE = 1, EAR = 2, NOSE = 3, MOUTH = 4, CHEEK = 5, BELLY = 6, ARM = 7, HAND = 8, LEG = 9, FOOT = 10;
    static final int NP = 11;
    static final String[] PNAME = {"头发", "眼睛", "耳朵", "鼻子", "嘴巴", "脸蛋", "肚子", "手臂", "手", "腿", "脚"};
    /** 每个部位的热点：x, y, 半径（可以有两个：左右各一）。 */
    static final float[][] SPOT = {
            {0, -192, 20},
            {-17, -148, 12, 17, -148, 12},
            {-47, -146, 11, 47, -146, 11},
            {0, -138, 8},
            {0, -128, 10},
            {-23, -133, 8, 23, -133, 8},
            {0, -76, 22},
            {-30, -84, 10, 30, -84, 10},
            {-29, -58, 11, 29, -58, 11},
            {-11, -30, 12, 11, -30, 12},
            {-13, -8, 13, 13, -8, 13},
    };
    static final String[] PFACT = {
            "头发：保护头，要常洗",
            "眼睛：看东西，要爱护它",
            "耳朵：听声音",
            "鼻子：闻味道，帮忙呼吸",
            "嘴巴：吃饭，也能说话",
            "脸蛋：圆圆的，笑起来最可爱",
            "肚子：装下吃进去的食物",
            "手臂：能举高，能抱一抱",
            "手：拿东西，要洗干净",
            "腿：撑着身体，跑跑跳跳",
            "脚：走路、跑步、跳一跳",
    };
    /** 简单关用的 6 个部位。 */
    static final int[] EASY = {EYE, EAR, NOSE, MOUTH, HAND, FOOT};

    // 用途（只有这 8 个器官有）
    static final int U_EYE = 0, U_EAR = 1, U_NOSE = 2, U_MOUTH = 3, U_HAND = 4, U_FOOT = 5, U_TOOTH = 6, U_TONGUE = 7;
    static final int NU = 8;
    static final String[] UNAME = {"眼睛", "耳朵", "鼻子", "嘴巴", "手", "脚", "牙齿", "舌头"};
    static final String[] UEMOJI = {"👀", "👂", "👃", "👄", "✋", "👣", "🍎", "👅"};
    static final String[] USE = {"看东西", "听声音", "闻味道", "吃饭说话", "拿东西", "走路跑步", "嚼碎食物", "尝味道"};
    static final String[] UFACT = {
            "眼睛：看东西，要爱护它",
            "耳朵：听声音，别太大声",
            "鼻子：闻味道，也帮忙呼吸",
            "嘴巴：吃饭，也能说话",
            "手：拿东西，要洗干净",
            "脚：走路、跑步、跳一跳",
            "牙齿：嚼碎食物，要刷牙",
            "舌头：尝出酸甜苦辣",
    };
    /** 前 6 个是基础器官；全部 8 个里牙齿、舌头不是热点（在嘴巴里面）。 */
    static final int BASIC_U = 6;

    // ---- 好习惯 ----
    static final String[] H_CTX = {
            "吃饭前", "睡觉前", "晚上", "看书的时候", "眼睛累了", "太阳很大", "口渴了", "吃东西",
            "想动一动", "打喷嚏的时候", "手指甲长了", "听音乐", "过马路", "骑自行车", "出了一身汗",
    };
    static final String[] H_GOOD_EMOJI = {"💦", "😁", "💤", "📖", "🌳", "🧢", "🥛", "🍎", "⚽", "🤧", "✂", "🎧", "🚦", "🚲", "🚿"};
    static final String[] H_GOOD = {
            "洗洗手", "刷牙", "早点睡", "坐端正", "看看远处", "戴帽子", "喝白开水", "多吃蔬果",
            "多运动", "捂住嘴", "剪指甲", "声音小点", "看红绿灯", "戴好头盔", "洗个澡",
    };
    static final String[] H_BAD_EMOJI = {"🍚", "🍬", "📺", "🛏", "📱", "☀", "🥤", "🍟", "🛋", "💨", "😬", "🔊", "🏃", "🚴", "🐷"};
    static final String[] H_BAD = {
            "直接就吃", "吃着糖睡", "熬夜看电视", "躺着看", "一直看手机", "不戴帽子", "猛喝饮料", "只吃薯片",
            "一直坐着", "对着别人", "咬指甲", "开到最大", "跑着冲过去", "不戴头盔", "不洗澡",
    };
    static final String[] H_FACT = {
            "饭前洗手，细菌跑光光",
            "刷牙，牙齿白又亮",
            "早点睡，长得高",
            "坐端正，眼睛不累",
            "望望远处，眼睛休息",
            "戴帽子，不晒伤",
            "白开水，最解渴",
            "蔬菜水果，身体棒",
            "多运动，身体壮",
            "捂住嘴，不传给别人",
            "剪指甲，手干净",
            "声音小点，保护耳朵",
            "红灯停，绿灯行",
            "戴头盔，保护头",
            "洗澡，清清爽爽",
    };
    static final int NH = 15;
    static final int NH_EASY = 8;

    // ---- 题型 ----
    static final int FIND = 0, USEQ = 1, MATCH = 2, HABIT = 3;

    static final class Q {
        int type;
        int part;          // FIND：要找的部位；USEQ：用途编号
        boolean easy;
        int nOpt;
        final int[] opt = new int[4];   // USEQ：用途编号；HABIT：habit*2 + (0 好 / 1 坏)
        int ans;
        int ctx;           // HABIT：情境编号
    }

    /** 连线板：n 对，左边是器官（用途编号），右边是用途的摆放顺序。 */
    static final class Board {
        int n;
        final int[] left = new int[6];    // 左列从上到下：用途编号（对应器官）
        final int[] right = new int[6];   // 右列从上到下：用途编号（要连到相同编号的左边）
    }

    // 章节：normal 7 关，宝宝 3 关
    static final int[] LV_TYPE = {FIND, FIND, MATCH, MATCH, HABIT, HABIT, -1};
    static final int[] LV_ROUND = {6, 8, 3, 5, 8, 8, 8};
    static final int[] B_TYPE = {FIND, USEQ, HABIT};
    static final int[] B_ROUND = {5, 5, 5};

    private final Random rnd;
    private final int[][] decks = new int[48][];
    private final int[] pos = new int[48], last = new int[48];

    Quiz(Random r) { rnd = r; reset(); }

    void reset() {
        for (int i = 0; i < decks.length; i++) { decks[i] = null; pos[i] = 0; last[i] = -1; }
    }

    static int roundLen(int level, boolean baby) { return baby ? B_ROUND[level] : LV_ROUND[level]; }

    private void shuffle(int[] a, int n) {
        for (int i = n - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = a[i]; a[i] = a[j]; a[j] = t; }
    }

    private int draw(int key, int[] items) {
        if (decks[key] == null || pos[key] >= decks[key].length) {
            int[] d = items.clone();
            shuffle(d, d.length);
            if (d.length > 1 && d[0] == last[key]) { int t = d[0]; d[0] = d[1]; d[1] = t; }
            decks[key] = d;
            pos[key] = 0;
        }
        int v = decks[key][pos[key]++];
        last[key] = v;
        return v;
    }

    private static int[] range(int n) {
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = i;
        return a;
    }

    /** 器官（用途编号）对应的热点部位，牙齿、舌头没有热点。 */
    static int partOfUse(int u) {
        switch (u) {
            case U_EYE: return EYE;
            case U_EAR: return EAR;
            case U_NOSE: return NOSE;
            case U_MOUTH: return MOUTH;
            case U_HAND: return HAND;
            case U_FOOT: return FOOT;
            default: return -1;
        }
    }

    static int useOfPart(int p) {
        switch (p) {
            case EYE: return U_EYE;
            case EAR: return U_EAR;
            case NOSE: return U_NOSE;
            case MOUTH: return U_MOUTH;
            case HAND: return U_HAND;
            case FOOT: return U_FOOT;
            default: return -1;
        }
    }

    Q make(int level, boolean baby) {
        int type = baby ? B_TYPE[level] : LV_TYPE[level];
        if (type < 0) {
            int[] ts = {FIND, USEQ, HABIT};
            type = ts[rnd.nextInt(3)];
        }
        Q q = new Q();
        q.type = type;
        int key = level * 4 + type;
        boolean easy = baby || level == 0;
        q.easy = easy;
        if (type == FIND) {
            q.part = draw(key, easy ? EASY : range(NP));
        } else if (type == USEQ) {
            int pool = baby ? BASIC_U : NU;
            int u = draw(key, range(pool));
            q.part = u;
            int n = baby ? 2 : 3;
            q.nOpt = n;
            int[] others = new int[pool - 1];
            int m = 0;
            for (int i = 0; i < pool; i++) if (i != u) others[m++] = i;
            shuffle(others, m);
            q.opt[0] = u;
            for (int i = 1; i < n; i++) q.opt[i] = others[i - 1];
            shuffle(q.opt, n);
            for (int i = 0; i < n; i++) if (q.opt[i] == u) q.ans = i;
        } else if (type == HABIT) {
            boolean ez = baby || level == 4;
            int h = draw(key, range(ez ? NH_EASY : NH));
            q.ctx = h;
            int n = baby ? 2 : 3;
            q.nOpt = n;
            q.opt[0] = h * 2;
            q.opt[1] = h * 2 + 1;
            if (n == 3) {
                int o;
                do o = rnd.nextInt(NH); while (o == h);
                q.opt[2] = o * 2 + 1;
            }
            shuffle(q.opt, n);
            for (int i = 0; i < n; i++) if (q.opt[i] == h * 2) q.ans = i;
        }
        return q;
    }

    /** 连线板：从 pool 个器官里随机挑 n 个，左右各自洗牌，并且右边不能整列和左边同序。 */
    Board makeBoard(int n, int pool) {
        Board b = new Board();
        b.n = n;
        int[] all = range(pool);
        shuffle(all, pool);
        int[] pick = new int[n];
        System.arraycopy(all, 0, pick, 0, n);
        int[] l = pick.clone(), r = pick.clone();
        for (int t = 0; t < 20; t++) {
            shuffle(l, n);
            shuffle(r, n);
            boolean same = true;
            for (int i = 0; i < n; i++) if (l[i] != r[i]) same = false;
            if (!same) break;
        }
        for (int i = 0; i < n; i++) { b.left[i] = l[i]; b.right[i] = r[i]; }
        return b;
    }

    // ---- 热点导航：往某个方向找最近的热点 ----
    /** 热点总表：part、x、y、r。 */
    static final int NS;
    static final int[] SPART;
    static final float[] SX, SY, SR;
    static {
        int n = 0;
        for (float[] s : SPOT) n += s.length / 3;
        NS = n;
        SPART = new int[n]; SX = new float[n]; SY = new float[n]; SR = new float[n];
        int k = 0;
        for (int p = 0; p < NP; p++)
            for (int j = 0; j < SPOT[p].length; j += 3) { SPART[k] = p; SX[k] = SPOT[p][j]; SY[k] = SPOT[p][j + 1]; SR[k] = SPOT[p][j + 2]; k++; }
    }

    /** mask：哪些部位可选（位掩码）。dir：0 上 1 右 2 下 3 左。返回新的热点下标，没有就返回 cur。 */
    static int move(int cur, int dir, int mask) {
        float dx = dir == 1 ? 1 : dir == 3 ? -1 : 0, dy = dir == 2 ? 1 : dir == 0 ? -1 : 0;
        int best = -1;
        float bestScore = 1e9f;
        for (int i = 0; i < NS; i++) {
            if (i == cur || (mask >> SPART[i] & 1) == 0) continue;
            float vx = SX[i] - SX[cur], vy = SY[i] - SY[cur];
            float along = vx * dx + vy * dy;
            float perp = Math.abs(vx * dy - vy * dx);
            if (along < 2f) continue;
            if (perp > along * 2.2f) continue;
            float score = along + perp * 2.2f;
            if (score < bestScore) { bestScore = score; best = i; }
        }
        return best < 0 ? cur : best;
    }

    static int maskOf(int[] parts) {
        int m = 0;
        for (int p : parts) m |= 1 << p;
        return m;
    }

    /** 离某个点最近的、掩码里的热点（刚开始时放光标用）。 */
    static int firstSpot(int mask) {
        for (int i = 0; i < NS; i++) if ((mask >> SPART[i] & 1) != 0) return i;
        return 0;
    }
}
