package com.jack.tvseason;

import java.util.Random;

/** 四季天气的题库和出题逻辑（纯 Java，没有 Android 依赖，方便单独自测）。 */
final class Quiz {
    static final String[] SEASON = {"春天", "夏天", "秋天", "冬天"};
    static final String[] SEASON_ICON = {"🌸", "☀", "🍂", "❄"};
    static final String[] SEASON_FACT = {
            "春天：花开了，小草绿了",
            "夏天：天气热，树叶最绿",
            "秋天：树叶黄了，果子熟了",
            "冬天：天气冷，会下雪",
    };
    /** 每个季节的线索（4 季 × 5 条），线索都只在这个季节才对。 */
    static final String[][] SEASON_CLUE = {
            {"花儿开了，小草发芽了", "燕子从南方飞回来了", "春雨沙沙，种子醒来了", "小朋友去郊外放风筝", "树上冒出嫩绿的新叶"},
            {"天气好热，要吃冰棒", "树上的知了在大声叫", "池塘里荷花开满了", "小朋友最爱去游泳", "冰冰凉凉的大西瓜"},
            {"树叶变黄了，飘下来", "苹果和梨子都成熟了", "大雁排着队往南飞", "桂花开了，香香的", "田里的稻谷丰收了"},
            {"下雪了，白茫茫一片", "可以和朋友堆雪人", "树叶都掉光了，好冷", "要穿厚厚的棉衣", "小河里结了冰"},
    };

    static final String[] WEATHER = {"晴天", "多云", "下雨", "下雪", "刮风", "大雾"};
    static final String[] WEATHER_ICON = {"☀", "⛅", "🌧", "❄", "💨", "🌫"};
    static final String[][] WEATHER_CLUE = {
            {"太阳公公笑眯眯", "天空蓝蓝的，没有云", "最适合晒被子了"},
            {"天上有好多白云", "太阳躲进云朵后面了", "云朵像棉花糖飘来飘去"},
            {"滴答滴答，要打雨伞", "地上有一个个小水坑", "天上掉下一条条水线"},
            {"白白的雪花飘下来", "地上白茫茫，可以堆雪人", "又冷又白，雪花飞舞"},
            {"呼呼呼，树枝摇啊摇", "风筝飞得高高的", "风吹得头发乱飞"},
            {"远处白蒙蒙，看不清", "像盖了一层薄薄的白纱", "开车要开得慢慢的"},
    };

    static final String[] WEATHER_FACT = {
            "晴天：太阳出来了，暖洋洋",
            "多云：天上有好多云",
            "下雨：天上落雨滴，要打伞",
            "下雪：天很冷，雪花白白的",
            "刮风：风一吹，树枝摇起来",
            "大雾：远处白蒙蒙，看不清",
    };

    // 穿衣服的物品
    static final int UMBRELLA = 0, COAT = 1, TSHIRT = 2, SUNHAT = 3, SCARF = 4;
    static final String[] ITEM = {"雨伞", "外套", "短袖短裤", "太阳帽", "围巾帽子"};
    static final int NI = 5;

    static final int WSUN = 0, WCLOUD = 1, WRAIN = 2, WSNOW = 3, WWIND = 4, WFOG = 5;
    // 情境：季节、天气、必须选的物品（位掩码）、明显不对的物品、一句话、答错时的提示
    static final int[] DS = {1, 1, 3, 1, 2, 0, 3, 1,   3, 3, 1, 1, 3, 2};
    static final int[] DW = {WSUN, WSUN, WSNOW, WRAIN, WWIND, WRAIN, WFOG, WCLOUD,   WSNOW, WRAIN, WRAIN, WSUN, WWIND, WRAIN};
    static final int[] DNEED = {
            1 << TSHIRT, 1 << SUNHAT, 1 << COAT, 1 << UMBRELLA, 1 << COAT, 1 << UMBRELLA, 1 << COAT, 1 << TSHIRT,
            (1 << COAT) | (1 << SCARF), (1 << COAT) | (1 << UMBRELLA), (1 << TSHIRT) | (1 << UMBRELLA),
            (1 << TSHIRT) | (1 << SUNHAT), (1 << COAT) | (1 << SCARF), (1 << COAT) | (1 << UMBRELLA),
    };
    static final int[] DBAD = {
            (1 << COAT) | (1 << SCARF), (1 << COAT) | (1 << SCARF), (1 << TSHIRT) | (1 << SUNHAT), (1 << COAT) | (1 << SCARF),
            (1 << TSHIRT) | (1 << SUNHAT), (1 << SUNHAT) | (1 << TSHIRT), (1 << TSHIRT) | (1 << SUNHAT), (1 << COAT) | (1 << SCARF),
            (1 << TSHIRT) | (1 << SUNHAT), (1 << TSHIRT) | (1 << SUNHAT), (1 << COAT) | (1 << SCARF),
            (1 << COAT) | (1 << SCARF), (1 << TSHIRT) | (1 << SUNHAT), (1 << TSHIRT) | (1 << SUNHAT),
    };
    static final String[] DTEXT = {
            "夏天，太阳大，好热！", "太阳晒得睁不开眼！", "冬天，下雪了，好冷！", "夏天，下大雨了！",
            "秋天，风呼呼，凉飕飕！", "春天，下着蒙蒙细雨", "冬天，大雾，又冷又湿", "夏天，闷闷的，好热！",
            "冬天，又冷又下雪！", "冬天，下雨又很冷！", "夏天，又热又下雨！", "夏天，大太阳，好热！",
            "冬天，寒风呼呼吹！", "秋天，下雨，凉凉的！",
    };
    static final String[] DHINT = {
            "天气热，穿短袖", "太阳大，戴上帽子", "好冷，穿厚外套", "下雨了，要打伞",
            "天凉了，加件外套", "下雨了，要打伞", "又冷又湿，穿外套", "天气热，穿短袖",
            "雪天要穿外套，围上围巾", "又冷又湿，外套和雨伞", "又热又湿，短袖和雨伞", "天热又晒，短袖和帽子",
            "风大要穿外套，围上围巾", "凉凉的雨天，外套和雨伞",
    };
    static final int ND = DS.length;
    static final int NSINGLE = 8;   // 前 8 个是只要选一样的

    // 题型
    static final int DIAL_S = 0, DIAL_W = 1, DRESS = 2;

    static final class Q {
        int type;
        boolean clue;
        int target;      // 季节 / 天气 / 情境编号
        int clueIdx;
        int nOpt;
        final int[] opt = new int[5];   // DRESS：选项（物品编号）
        int need;        // DRESS：还没选的必需物品位掩码
        int needTotal;
    }

    // 章节：normal 7 关，宝宝 3 关
    static final int[] LV_TYPE = {DIAL_S, DIAL_S, DIAL_W, DIAL_W, DRESS, DRESS, -1};
    static final boolean[] LV_CLUE = {false, true, false, true, false, false, true};
    static final int[] LV_ROUND = {4, 8, 6, 8, 8, 8, 8};
    static final int[] B_TYPE = {DIAL_S, DIAL_W, DRESS};
    static final int[] B_ROUND = {4, 4, 5};

    private final Random rnd;
    private final int[][] decks = new int[48][];
    private final int[] pos = new int[48], last = new int[48];

    Quiz(Random r) { rnd = r; reset(); }

    void reset() {
        for (int i = 0; i < decks.length; i++) { decks[i] = null; pos[i] = 0; last[i] = -1; }
    }

    static int roundLen(int level, boolean baby) { return baby ? B_ROUND[level] : LV_ROUND[level]; }

    private void shuffle(int[] a) {
        for (int i = a.length - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = a[i]; a[i] = a[j]; a[j] = t; }
    }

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

    private static int[] range(int n) {
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = i;
        return a;
    }

    /** 这一关能用的天气（宝宝只有 晴 雨 雪 风）。 */
    static int[] weathers(boolean baby) { return baby ? new int[]{WSUN, WRAIN, WSNOW, WWIND} : range(6); }

    Q make(int level, boolean baby) {
        int type = baby ? B_TYPE[level] : LV_TYPE[level];
        boolean clue = !baby && LV_CLUE[level];
        if (type < 0) {   // 大挑战
            int[] ts = {DIAL_S, DIAL_W, DRESS};
            type = ts[rnd.nextInt(3)];
        }
        Q q = new Q();
        q.type = type;
        q.clue = clue;
        int key = level * 3 + type;
        if (type == DIAL_S) {
            if (clue) {
                int v = draw(key, range(20));
                q.target = v / 5; q.clueIdx = v % 5;
            } else q.target = draw(key, range(4));
        } else if (type == DIAL_W) {
            int[] ws = weathers(baby);
            if (clue) {
                int[] items = new int[ws.length * 3];
                for (int i = 0; i < ws.length; i++) for (int j = 0; j < 3; j++) items[i * 3 + j] = ws[i] * 3 + j;
                int v = draw(key, items);
                q.target = v / 3; q.clueIdx = v % 3;
            } else q.target = draw(key, ws);
        } else {
            int n = baby || (!baby && level == 4) ? NSINGLE : ND;
            q.target = draw(key, range(n));
            int sc = q.target;
            int need = DNEED[sc], bad = DBAD[sc];
            int cnt = 0;
            int[] needs = new int[NI], bads = new int[NI];
            int nn = 0, nb = 0;
            for (int i = 0; i < NI; i++) {
                if ((need >> i & 1) != 0) needs[nn++] = i;
                if ((bad >> i & 1) != 0) bads[nb++] = i;
            }
            shuffleN(bads, nb);
            int useBad = baby ? 1 : Math.min(nb, nn == 1 ? 2 : 2);
            for (int i = 0; i < nn; i++) q.opt[cnt++] = needs[i];
            for (int i = 0; i < useBad; i++) q.opt[cnt++] = bads[i];
            q.nOpt = cnt;
            for (int i = cnt - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = q.opt[i]; q.opt[i] = q.opt[j]; q.opt[j] = t; }
            q.need = need; q.needTotal = need;
        }
        return q;
    }

    private void shuffleN(int[] a, int n) {
        for (int i = n - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = a[i]; a[i] = a[j]; a[j] = t; }
    }
}
