package com.jack.tvvehicle;

import java.util.Random;

/** 交通工具的题库和出题逻辑（纯 Java，没有 Android 依赖，方便单独自测）。 */
final class Quiz {
    // 交通工具编号
    static final int CAR = 0, AMBULANCE = 1, FIRE = 2, POLICE = 3, EXCAVATOR = 4, TRACTOR = 5, BUS = 6, BIKE = 7,
            TRAIN = 8, METRO = 9, TRUCK = 10, PLANE = 11, HELI = 12, ROCKET = 13, BALLOON = 14, SHIP = 15,
            SAILBOAT = 16, SUB = 17, BOAT = 18;
    static final int NV = 19;
    static final String[] VNAME = {"小汽车", "救护车", "消防车", "警车", "挖掘机", "拖拉机", "公交车", "自行车",
            "高铁", "地铁", "卡车", "飞机", "直升机", "火箭", "热气球", "轮船", "帆船", "潜水艇", "小船"};
    /** 0 陆地 1 天空 2 水上 */
    static final int[] VDOM = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2};
    static final String[] DOMNAME = {"陆地", "天空", "水上"};
    static final String[] VUSE = {
            "小汽车：载着一家人出门",
            "救护车：送病人去医院",
            "消防车：喷水灭火",
            "警车：抓坏人，保护大家",
            "挖掘机：挖土，帮忙盖房子",
            "拖拉机：在田里耕地",
            "公交车：载很多人上下班",
            "自行车：骑一骑，锻炼身体",
            "高铁：跑得又快又稳",
            "地铁：在地下载人",
            "卡车：运很多货物",
            "飞机：载人飞到很远的地方",
            "直升机：能停在半空救人",
            "火箭：飞向太空",
            "热气球：慢慢飘，看风景",
            "轮船：在海上运人和货物",
            "帆船：靠风力前进",
            "潜水艇：到水下探险",
            "小船：在河里湖里划",
    };

    /** 简单关用的 9 种常见的、长得很不一样的交通工具。 */
    static final int[] COMMON = {CAR, BUS, TRAIN, BIKE, PLANE, HELI, ROCKET, SHIP, SAILBOAT};

    // 情境（谁来帮忙）：tier 0 简单 / 1 全部
    static final String[] STEXT = {
            "着火啦！", "小朋友生病了！", "有人偷东西！", "要挖一个大坑！", "田里的土要翻一翻！",
            "好多货要运走！", "要飞过大海去远方！", "要去太空看月亮！", "想去海底看小鱼！", "好多货要渡海！",
            "好多人要去上班！", "山上有人被困住了！", "想去公园锻炼身体！", "风呼呼，想在湖上玩！", "想快快穿过城市地下！",
            "想在小河里划一划！", "想慢慢飘在天上看风景！", "一家人要出门玩！",
    };
    static final String[] SICON = {
            "🔥", "🤒", "😱", "🏗", "🌾",
            "📦", "🌍", "🌙", "🐠", "🌊",
            "🏢", "⛰", "🌳", "💨", "🌆",
            "🏞", "☁", "🚏",
    };
    static final int[] SANS = {
            FIRE, AMBULANCE, POLICE, EXCAVATOR, TRACTOR,
            TRUCK, PLANE, ROCKET, SUB, SHIP,
            BUS, HELI, BIKE, SAILBOAT, METRO,
            BOAT, BALLOON, CAR,
    };
    /** 这些也算对的（出选项时不能把它们当干扰项）。 */
    static final int[][] SOK = {
            {FIRE},
            {AMBULANCE, CAR},
            {POLICE},
            {EXCAVATOR},
            {TRACTOR, EXCAVATOR},
            {TRUCK, SHIP, TRAIN, PLANE},
            {PLANE},
            {ROCKET},
            {SUB},
            {SHIP, SAILBOAT, BOAT, PLANE},
            {BUS, METRO, TRAIN, CAR, BIKE},
            {HELI, AMBULANCE},
            {BIKE},
            {SAILBOAT, BOAT},
            {METRO},
            {BOAT, SAILBOAT},
            {BALLOON, HELI, PLANE},
            {CAR, BUS, TRAIN, BIKE, METRO, PLANE, SHIP, SAILBOAT, BOAT},
    };
    static final int[] STIER = {
            0, 0, 0, 0, 0,
            0, 1, 0, 1, 1,
            1, 1, 0, 1, 1,
            1, 1, 0,
    };
    static final int NS = SANS.length;

    // 题型
    static final int FIND = 0, SORT = 1, HELP = 2;

    /** 一道题。 */
    static final class Q {
        int type;
        int id;          // FIND/SORT：交通工具；HELP：情境
        int nOpt;
        final int[] opt = new int[4];   // 选项（交通工具编号）
        int ans;         // 正确选项的下标（SORT：正确的区域 0/1/2）
        boolean hasKey(int v) { for (int i = 0; i < nOpt; i++) if (opt[i] == v) return true; return false; }
    }

    // 章节：normal 7 关，宝宝 3 关
    static final int[] LV_TYPE = {FIND, SORT, HELP, FIND, SORT, HELP, -1};
    static final boolean[] LV_ALL = {false, false, false, true, true, true, true};
    static final int[] LV_TIER = {0, 0, 0, 1, 1, 1, 1};
    static final int[] LV_OPTS = {3, 0, 3, 4, 0, 4, 4};
    static final int[] B_TYPE = {FIND, SORT, HELP};
    static final int[] B_OPTS = {2, 0, 2};

    private final Random rnd;
    private final int[][] decks = new int[32][];
    private final int[] pos = new int[32], last = new int[32];

    Quiz(Random r) { rnd = r; reset(); }

    private void shuffle(int[] a) {
        for (int i = a.length - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = a[i]; a[i] = a[j]; a[j] = t; }
    }

    /** 从牌堆里取下一个；牌堆用完重洗，并且保证新一轮的第一张不是刚用过的那张。 */
    private int draw(int key, int[] items) {
        if (decks[key] == null || pos[key] >= decks[key].length) {
            int[] d = items.clone();
            shuffle(d);
            if (d.length > 1 && d[0] == last[key]) { int t = d[0]; d[0] = d[1]; d[1] = t; }
            decks[key] = d;
            pos[key] = 0;
        }
        int v = decks[key][pos[key]++];
        last[key] = v;
        return v;
    }

    static int[] allVehicles() {
        int[] a = new int[NV];
        for (int i = 0; i < NV; i++) a[i] = i;
        return a;
    }

    static int[] scenarios(int tier) {
        int n = 0;
        for (int i = 0; i < NS; i++) if (STIER[i] <= tier) n++;
        int[] a = new int[n];
        n = 0;
        for (int i = 0; i < NS; i++) if (STIER[i] <= tier) a[n++] = i;
        return a;
    }

    /** 重新开始一关时调用（清掉牌堆）。 */
    void reset() {
        for (int i = 0; i < decks.length; i++) { decks[i] = null; pos[i] = 0; last[i] = -1; }
    }

    Q make(int level, boolean baby) {
        int type = baby ? B_TYPE[level] : LV_TYPE[level];
        boolean all = !baby && LV_ALL[level];
        int tier = baby ? 0 : LV_TIER[level];
        int nopt = baby ? B_OPTS[level] : LV_OPTS[level];
        if (type < 0) {   // 大挑战：每题随机一种题型，牌堆按题型分开
            type = rnd.nextInt(3);
            nopt = type == HELP ? 3 : 4;
        }
        Q q = new Q();
        q.type = type;
        if (type == HELP) {
            int sc = draw(level * 3 + HELP, scenarios(tier));
            q.id = sc;
            q.nOpt = nopt;
            fillOptions(q, SANS[sc], SOK[sc], allVehicles(), nopt);
        } else {
            int[] pool = all ? allVehicles() : COMMON;
            int v = draw(level * 3 + type, pool);
            q.id = v;
            if (type == SORT) {
                q.nOpt = 3;
                q.ans = VDOM[v];
                for (int i = 0; i < 3; i++) q.opt[i] = -1;
            } else {
                q.nOpt = nopt;
                fillOptions(q, v, new int[]{v}, pool, nopt);
            }
        }
        return q;
    }

    /** 选项里放答案，其余从 pool 里挑不在 ok 里的，然后洗牌、记下答案的位置。 */
    private void fillOptions(Q q, int answer, int[] ok, int[] pool, int n) {
        int[] cand = new int[pool.length];
        int m = 0;
        for (int v : pool) {
            boolean bad = false;
            for (int o : ok) if (o == v) bad = true;
            if (!bad) cand[m++] = v;
        }
        int[] c2 = new int[m];
        System.arraycopy(cand, 0, c2, 0, m);
        shuffle(c2);
        q.opt[0] = answer;
        for (int i = 1; i < n; i++) q.opt[i] = c2[i - 1];
        for (int i = n - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = q.opt[i]; q.opt[i] = q.opt[j]; q.opt[j] = t; }
        q.ans = 0;
        for (int i = 0; i < n; i++) if (q.opt[i] == answer) q.ans = i;
    }
}
