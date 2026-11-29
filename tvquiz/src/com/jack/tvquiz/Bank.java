package com.jack.tvquiz;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/**
 * 抢答题库（纯 Java，不依赖 Android，可以单独跑自测）。
 * 四类：看图识字、算一算（10 以内加减）、英语单词（动物 / 水果）、颜色形状。每类都不少于 15 题。
 * 同一局 10 题里不会重复；每类各有一副洗好的牌，抽完再洗，所以连着几局也尽量不重复。
 */
final class Bank {
    static final int HANZI = 0, MATH = 1, ENGLISH = 2, LOOK = 3, CATS = 4;
    static final String[] CAT_NAME = {"看图识字", "算一算", "英语单词", "颜色形状"};
    static final String[] CAT_ICON = {"📝", "➕", "🔤", "🎨"};

    /** 题目怎么画：题干是图（emoji）/ 算式 / 文字；选项是文字 / 颜色块 / 形状。 */
    static final int P_EMOJI = 0, P_MATH = 1, P_TEXT = 2;
    static final int O_TEXT = 0, O_COLOR = 1, O_SHAPE = 2;

    static final class Q {
        int cat, promptKind, optKind;
        String prompt, ask;          // 题干（emoji 或 算式 或 文字）、上面的小问句
        int a, b; boolean minus;     // 算一算：画小圆点用
        String[] opts;
        int answer;
        String answerText() { return opts[answer]; }
    }

    // ---- 看图识字：图 → 字 ----
    static final String[][] HANZI_DATA = {
            {"🌞", "日"}, {"🌙", "月"}, {"⭐", "星"}, {"🔥", "火"}, {"💧", "水"},
            {"⛰️", "山"}, {"🐟", "鱼"}, {"🐦", "鸟"}, {"🐮", "牛"}, {"🐑", "羊"},
            {"🐴", "马"}, {"🌸", "花"}, {"🌧️", "雨"}, {"☁️", "云"}, {"✋", "手"},
            {"🚗", "车"}, {"🚪", "门"}, {"🌳", "树"}, {"📖", "书"}, {"🐛", "虫"},
            {"👂", "耳"}, {"❄️", "雪"}, {"⛵", "船"}, {"🐶", "狗"}, {"🐱", "猫"},
    };

    // ---- 英语单词：图 → 单词（动物和水果分开出干扰项）----
    static final String[][] ANIMALS = {
            {"🐱", "cat"}, {"🐶", "dog"}, {"🐰", "rabbit"}, {"🐻", "bear"}, {"🐟", "fish"},
            {"🐦", "bird"}, {"🐷", "pig"}, {"🐮", "cow"}, {"🐑", "sheep"}, {"🐴", "horse"},
            {"🐘", "elephant"}, {"🐵", "monkey"}, {"🐯", "tiger"}, {"🐼", "panda"}, {"🐸", "frog"},
            {"🐭", "mouse"}, {"🐢", "turtle"},
    };
    static final String[][] FRUITS = {
            {"🍎", "apple"}, {"🍌", "banana"}, {"🍊", "orange"}, {"🍇", "grapes"}, {"🍓", "strawberry"},
            {"🍉", "watermelon"}, {"🍐", "pear"}, {"🍒", "cherry"}, {"🍋", "lemon"}, {"🍑", "peach"},
            {"🍍", "pineapple"},
    };

    // ---- 颜色形状 ----
    static final String[] COLOR_NAME = {"红色", "橙色", "黄色", "绿色", "蓝色", "紫色", "粉色", "黑色", "白色", "棕色", "灰色"};
    static final int[] COLOR_VAL = {0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA,
            0xFFF48FB1, 0xFF212121, 0xFFFFFFFF, 0xFF795548, 0xFF9E9E9E};
    /** 容易弄混的颜色放一组，宝宝模式不让它们同时出现。 */
    static final int[] COLOR_GROUP = {0, 0, 1, 2, 3, 4, 0, 5, 6, 7, 5};
    static final String[] SHAPE_NAME = {"圆形", "正方形", "三角形", "长方形", "星形", "心形", "椭圆形", "菱形"};
    static final int[] SHAPE_GROUP = {0, 1, 2, 1, 3, 4, 0, 1};

    static int colorOf(String name) {
        for (int i = 0; i < COLOR_NAME.length; i++) if (COLOR_NAME[i].equals(name)) return COLOR_VAL[i];
        return 0xFF9E9E9E;
    }

    static int shapeOf(String name) {
        for (int i = 0; i < SHAPE_NAME.length; i++) if (SHAPE_NAME[i].equals(name)) return i;
        return 0;
    }

    private final Random rnd;
    private final boolean baby;
    private final int nOpts;
    @SuppressWarnings("unchecked")
    private final ArrayList<Integer>[] decks = new ArrayList[CATS];

    Bank(Random rnd, boolean baby) {
        this.rnd = rnd;
        this.baby = baby;
        this.nOpts = baby ? 2 : 3;
        for (int i = 0; i < CATS; i++) decks[i] = new ArrayList<>();
    }

    /** 每类有多少道不同的题。 */
    int size(int cat) {
        switch (cat) {
            case HANZI: return HANZI_DATA.length;
            case MATH: return mathPool().size();
            case ENGLISH: return ANIMALS.length + FRUITS.length;
            default: return COLOR_NAME.length + SHAPE_NAME.length;
        }
    }

    /** 10 以内加减（宝宝模式 5 以内）。编码成 a*1000+b*10+(减法?1:0)。 */
    private ArrayList<Integer> mathPool() {
        ArrayList<Integer> out = new ArrayList<>();
        int max = baby ? 5 : 10;
        for (int a = 1; a <= max; a++)
            for (int b = 1; b <= max; b++) {
                if (a + b <= max) out.add(a * 1000 + b * 10);
                if (b <= a && a - b >= 0 && !(baby && b == a)) out.add(a * 1000 + b * 10 + 1);
            }
        return out;
    }

    /** 从这一类的牌里抽一张；牌抽完了重新洗，但跳过这一局已经出过的。 */
    private int draw(int cat, java.util.HashSet<Integer> used) {
        ArrayList<Integer> d = decks[cat];
        for (int pass = 0; pass < 2; pass++) {
            for (int i = d.size() - 1; i >= 0; i--) {
                if (!used.contains(cat * 1000 + d.get(i))) return d.remove(i);
            }
            d.clear();
            int n = size(cat);
            for (int i = 0; i < n; i++) d.add(i);
            Collections.shuffle(d, rnd);
        }
        return d.remove(d.size() - 1);
    }

    /** 出一局：n 道题，四类轮着来（每 4 题一轮、轮内打乱，相邻两题不同类），不重复。 */
    ArrayList<Q> match(int n) {
        ArrayList<Integer> order = new ArrayList<>();
        int last = -1;
        while (order.size() < n) {
            ArrayList<Integer> block = new ArrayList<>();
            for (int i = 0; i < CATS; i++) block.add(i);
            Collections.shuffle(block, rnd);
            if (block.get(0) == last) Collections.swap(block, 0, CATS - 1);
            for (int c : block) if (order.size() < n) order.add(c);
            last = block.get(CATS - 1);
        }
        ArrayList<Q> out = new ArrayList<>();
        java.util.HashSet<Integer> used = new java.util.HashSet<>();
        for (int c : order) {
            int idx = draw(c, used);
            used.add(c * 1000 + idx);
            out.add(make(c, idx));
        }
        return out;
    }

    Q make(int cat, int idx) {
        Q q = new Q();
        q.cat = cat;
        ArrayList<String> wrong = new ArrayList<>();
        String right;
        switch (cat) {
            case HANZI: {
                q.promptKind = P_EMOJI; q.optKind = O_TEXT;
                q.prompt = HANZI_DATA[idx][0]; q.ask = "这是哪个字？";
                right = HANZI_DATA[idx][1];
                for (String[] h : HANZI_DATA) if (!h[1].equals(right)) wrong.add(h[1]);
                break;
            }
            case MATH: {
                int code = mathPool().get(idx);
                q.a = code / 1000; q.b = code / 10 % 100; q.minus = code % 10 == 1;
                int ans = q.minus ? q.a - q.b : q.a + q.b;
                q.promptKind = P_MATH; q.optKind = O_TEXT;
                q.prompt = q.a + (q.minus ? " − " : " + ") + q.b + " = ?"; q.ask = "算一算";
                right = String.valueOf(ans);
                int[] near = {ans + 1, ans - 1, ans + 2, ans - 2, ans + 3, ans - 3};
                for (int v : near) if (v >= 0 && v <= 10) wrong.add(String.valueOf(v));
                // 只取最近的几个，避免太离谱
                while (wrong.size() > 3) wrong.remove(wrong.size() - 1);
                break;
            }
            case ENGLISH: {
                String[][] grp = idx < ANIMALS.length ? ANIMALS : FRUITS;
                int k = idx < ANIMALS.length ? idx : idx - ANIMALS.length;
                q.promptKind = P_EMOJI; q.optKind = O_TEXT;
                q.prompt = grp[k][0]; q.ask = "英语怎么说？";
                right = grp[k][1];
                for (String[] w : grp) if (!w[1].equals(right)) wrong.add(w[1]);
                break;
            }
            default: {
                q.promptKind = P_TEXT;
                if (idx < COLOR_NAME.length) {
                    q.optKind = O_COLOR;
                    right = COLOR_NAME[idx];
                    q.prompt = "哪个是" + right + "？"; q.ask = "找颜色";
                    for (int i = 0; i < COLOR_NAME.length; i++)
                        if (i != idx && !(baby && COLOR_GROUP[i] == COLOR_GROUP[idx])) wrong.add(COLOR_NAME[i]);
                } else {
                    int k = idx - COLOR_NAME.length;
                    q.optKind = O_SHAPE;
                    right = SHAPE_NAME[k];
                    q.prompt = "哪个是" + right + "？"; q.ask = "找形状";
                    for (int i = 0; i < SHAPE_NAME.length; i++)
                        if (i != k && !(baby && SHAPE_GROUP[i] == SHAPE_GROUP[k])) wrong.add(SHAPE_NAME[i]);
                }
                break;
            }
        }
        Collections.shuffle(wrong, rnd);
        q.opts = new String[nOpts];
        q.answer = rnd.nextInt(nOpts);
        int w = 0;
        for (int i = 0; i < nOpts; i++) q.opts[i] = i == q.answer ? right : wrong.get(w++);
        if (cat == MATH) {   // 数字选项从小到大排，更好找
            String[] sorted = q.opts.clone();
            java.util.Arrays.sort(sorted, (x, y) -> Integer.parseInt(x) - Integer.parseInt(y));
            q.opts = sorted;
            for (int i = 0; i < nOpts; i++) if (q.opts[i].equals(right)) q.answer = i;
        }
        return q;
    }

    /** 自测：javac Bank.java BankTest... 这里直接用 main 跑。 */
    public static void main(String[] args) {
        for (boolean baby : new boolean[]{false, true}) {
            Bank bk = new Bank(new Random(7), baby);
            for (int c = 0; c < CATS; c++) {
                int n = bk.size(c);
                System.out.println((baby ? "宝宝 " : "普通 ") + CAT_NAME[c] + " 共 " + n + " 题");
                if (!baby && n < 15) throw new AssertionError("题太少 " + c);
                for (int i = 0; i < n; i++) {
                    for (int rep = 0; rep < 30; rep++) {
                        Q q = bk.make(c, i);
                        check(q, baby);
                    }
                }
            }
            for (int m = 0; m < 2000; m++) {
                ArrayList<Q> list = bk.match(10);
                if (list.size() != 10) throw new AssertionError("不是 10 题");
                java.util.HashSet<String> seen = new java.util.HashSet<>();
                for (int i = 0; i < 10; i++) {
                    Q q = list.get(i);
                    if (!seen.add(q.cat + ":" + q.prompt)) throw new AssertionError("一局里重复 " + q.prompt);
                    if (i > 0 && list.get(i - 1).cat == q.cat) throw new AssertionError("相邻同类");
                    check(q, baby);
                }
            }
            Bank show = new Bank(new Random(3), baby);
            for (Q q : show.match(10)) System.out.println("  [" + CAT_NAME[q.cat] + "] " + q.prompt + "  " + java.util.Arrays.toString(q.opts) + " -> " + q.answerText());
        }
        System.out.println("题库自测通过");
    }

    private static void check(Q q, boolean baby) {
        int n = baby ? 2 : 3;
        if (q.opts.length != n) throw new AssertionError("选项数");
        java.util.HashSet<String> s = new java.util.HashSet<>();
        for (String o : q.opts) if (o == null || !s.add(o)) throw new AssertionError("选项重复/空 " + q.prompt);
        String r = q.opts[q.answer];
        switch (q.cat) {
            case MATH: {
                int v = q.minus ? q.a - q.b : q.a + q.b;
                if (v < 0 || v > 10 || q.a > 10 || q.b > 10) throw new AssertionError("超出 10 " + q.prompt);
                if (baby && (q.a > 5 || v > 5)) throw new AssertionError("宝宝超出 5");
                if (Integer.parseInt(r) != v) throw new AssertionError("答案错 " + q.prompt);
                for (String o : q.opts) { int x = Integer.parseInt(o); if (x < 0 || x > 10) throw new AssertionError("选项越界"); }
                break;
            }
            case HANZI: {
                boolean ok = false;
                for (String[] h : HANZI_DATA) if (h[0].equals(q.prompt) && h[1].equals(r)) ok = true;
                if (!ok) throw new AssertionError("字不对 " + q.prompt);
                break;
            }
            case ENGLISH: {
                boolean ok = false;
                for (String[] h : ANIMALS) if (h[0].equals(q.prompt) && h[1].equals(r)) ok = true;
                for (String[] h : FRUITS) if (h[0].equals(q.prompt) && h[1].equals(r)) ok = true;
                if (!ok) throw new AssertionError("单词不对 " + q.prompt);
                break;
            }
            default:
                if (!q.prompt.equals("哪个是" + r + "？")) throw new AssertionError("颜色形状不对");
        }
    }
}
