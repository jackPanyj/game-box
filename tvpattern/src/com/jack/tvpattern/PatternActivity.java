package com.jack.tvpattern;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Random;

/**
 * 找规律：上面是一串有规律的图案，最后一个是「?」，下面 3～4 张大卡片里挑出接下来该是哪个。
 * 题型都是随机生成的：颜色/形状重复（ABAB、AABB、ABC…）、点点越来越多、箭头转圈、数字规律（大孩子）、找不同、3×3 九宫格缺一块。
 * ◀ ▶ 选卡片，OK 确定。每关 6 题，答对连击 🔥 越来越多。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：只有最简单的 ABAB，两张卡片里选一张，选错一次就有提示。
 */
public class PatternActivity extends Activity {
    private GameView game;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        KidCare.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        game = new GameView(this);
        setContentView(game);
    }

    @Override
    protected void onPause() {
        super.onPause();
        KidCare.pause();
        game.onLeave();
    }

    @Override
    protected void onResume() {
        super.onResume();
        KidCare.resume(this);
        game.onReturn();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (game.keyDown(keyCode, event.getRepeatCount())) return true;
        return super.onKeyDown(keyCode, event);
    }

    private int padDir = -1;
    private static final int[] PAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) { x = e.getAxisValue(MotionEvent.AXIS_X); y = e.getAxisValue(MotionEvent.AXIS_Y); }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f) dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    // ================================================================ 题目

    /** 一个图案。kind：形状(a=形状, b=颜色)、点点(a=个数, b=颜色)、数字(a=数)、emoji(a=序号)、箭头(a=方向 0..7, b=颜色)。 */
    static final class Item {
        static final int SHAPE = 0, DOTS = 1, NUM = 2, EMOJI = 3, ARROW = 4;
        final int kind, a, b;
        Item(int kind, int a, int b) { this.kind = kind; this.a = a; this.b = b; }
        boolean same(Item o) { return o != null && kind == o.kind && a == o.a && b == o.b; }
    }

    static final class Puzzle {
        static final int SEQ = 0, ODD = 1, GRID = 2;
        int type;
        Item[] seq;      // SEQ：一排；GRID：9 格（按行）
        int missing;     // 「?」在第几格
        Item[] choices;
        int answer;
    }

    /** 出题器：纯 Java，可以在电脑上单独测。 */
    static final class Gen {
        static final int SHAPES = 6, COLORS = 7, EMOJIS = 24;
        static final int T_REPEAT = 0, T_GROW = 1, T_ROT = 2, T_NUM = 3, T_ODD = 4, T_GRID = 5;
        static final int[][] UNITS = {
                {0, 1}, {0, 0, 1}, {0, 1, 1}, {0, 0, 1, 1}, {0, 1, 2}, {0, 1, 0, 2}, {0, 0, 1, 2}, {0, 1, 2, 3}, {0, 1, 2, 1}};
        final Random r;
        Gen(Random r) { this.r = r; }

        /** level 从 0 开始；baby = 宝宝模式。 */
        Puzzle make(int level, boolean baby) {
            if (baby) return repeat(UNITS[0], r.nextInt(3) == 0 ? 3 : r.nextInt(2), 2, 4);
            int choices = level < 3 ? 3 : 4;
            int[] pool;
            switch (Math.min(level, 7)) {
                case 0: pool = new int[]{T_REPEAT}; break;
                case 1: pool = new int[]{T_REPEAT, T_REPEAT}; break;
                case 2: pool = new int[]{T_REPEAT, T_REPEAT, T_GROW}; break;
                case 3: pool = new int[]{T_REPEAT, T_GROW, T_ROT, T_ODD}; break;
                case 4: pool = new int[]{T_REPEAT, T_GROW, T_ROT, T_ODD, T_GRID}; break;
                case 5: pool = new int[]{T_REPEAT, T_GROW, T_ROT, T_ODD, T_GRID, T_NUM}; break;
                default: pool = new int[]{T_REPEAT, T_GROW, T_ROT, T_ODD, T_GRID, T_NUM, T_NUM}; break;
            }
            switch (pool[r.nextInt(pool.length)]) {
                case T_GROW: return grow(level, choices);
                case T_ROT: return rot(level, choices);
                case T_NUM: return num(level, choices);
                case T_ODD: return odd(level);
                case T_GRID: return grid(level, choices);
                default: {
                    int maxUnit = level == 0 ? 1 : level == 1 ? 3 : level == 2 ? 5 : level < 6 ? 7 : UNITS.length;
                    int[] unit = UNITS[r.nextInt(maxUnit)];
                    int variant = level == 0 ? 0 : r.nextInt(4);
                    return repeat(unit, variant, choices, 0);
                }
            }
        }

        private int[] distinct(int n, int range) {
            int[] out = new int[n];
            for (int i = 0; i < n; i++) {
                int v;
                do { v = r.nextInt(range); } while (contains(out, i, v));
                out[i] = v;
            }
            return out;
        }

        private static boolean contains(int[] a, int n, int v) { for (int i = 0; i < n; i++) if (a[i] == v) return true; return false; }

        /** variant：0 同形状换颜色，1 同颜色换形状，2 形状颜色都换，3 emoji。shown = 0 时自动定长度。 */
        Puzzle repeat(int[] unit, int variant, int choices, int shown) {
            int syms = 0;
            for (int u : unit) syms = Math.max(syms, u + 1);
            Item[] sym = new Item[syms + 2];   // 多出两个当干扰项
            if (variant == 3) {
                int group = r.nextInt(3) * 8;
                int[] e = distinct(syms + 2, 8);
                for (int i = 0; i < sym.length; i++) sym[i] = new Item(Item.EMOJI, group + e[i], 0);
            } else {
                int[] sh = distinct(syms + 2, SHAPES), co = distinct(syms + 2, COLORS);
                int fixedShape = r.nextInt(SHAPES), fixedColor = r.nextInt(COLORS);
                for (int i = 0; i < sym.length; i++)
                    sym[i] = new Item(Item.SHAPE, variant == 0 ? fixedShape : sh[i], variant == 1 ? fixedColor : co[i]);
            }
            int len = unit.length;
            int total = shown > 0 ? shown + 1 : Math.min(8, len * 2 + 1 + r.nextInt(len <= 2 ? 3 : 2));
            Puzzle p = new Puzzle();
            p.type = Puzzle.SEQ;
            p.seq = new Item[total];
            for (int i = 0; i < total; i++) p.seq[i] = sym[unit[i % len]];
            p.missing = total - 1;
            // 干扰项先用这串里出现过的其他图案（宝宝模式两选一就是 A 和 B），再用多出来的
            ArrayList<Item> pool = new ArrayList<>();
            Item ans = p.seq[total - 1];
            int[] order = distinct(syms, syms);
            for (int i : order) if (sym[i] != ans) pool.add(sym[i]);
            pool.add(sym[syms]); pool.add(sym[syms + 1]);
            finish(p, ans, pool, choices, true);
            return p;
        }

        Puzzle grow(int level, int choices) {
            int step = level >= 5 && r.nextBoolean() ? 2 : 1;
            int start = 1 + r.nextInt(step == 2 ? 2 : 3);
            int color = r.nextInt(COLORS);
            Puzzle p = new Puzzle();
            p.type = Puzzle.SEQ;
            p.seq = new Item[5];
            for (int i = 0; i < 5; i++) p.seq[i] = new Item(Item.DOTS, start + i * step, color);
            p.missing = 4;
            int ans = start + 4 * step;
            ArrayList<Item> pool = new ArrayList<>();
            int[] d = {1, -1, 2, step + 1, -step, 3};
            for (int x : d) if (ans + x >= 1 && ans + x <= 12) pool.add(new Item(Item.DOTS, ans + x, color));
            finish(p, p.seq[4], pool, choices, false);
            return p;
        }

        Puzzle rot(int level, int choices) {
            int step = level >= 6 && r.nextBoolean() ? 1 : 2;   // 1 = 每次转 45°，2 = 转 90°
            if (r.nextBoolean()) step = -step;
            int start = r.nextInt(8), color = r.nextInt(COLORS);
            Puzzle p = new Puzzle();
            p.type = Puzzle.SEQ;
            p.seq = new Item[5];
            for (int i = 0; i < 5; i++) p.seq[i] = new Item(Item.ARROW, ((start + i * step) % 8 + 8) % 8, color);
            p.missing = 4;
            ArrayList<Item> pool = new ArrayList<>();
            int ans = p.seq[4].a;
            int[] d = {4, -step, 2, 6, 1, 7, 3, 5};
            for (int x : d) pool.add(new Item(Item.ARROW, (ans + x + 8) % 8, color));
            finish(p, p.seq[4], pool, choices, false);
            return p;
        }

        Puzzle num(int level, int choices) {
            int rule = r.nextInt(level >= 7 ? 8 : 4);
            int start, add = 0;
            boolean dbl = false;
            switch (rule) {
                case 0: add = 1; start = 1 + r.nextInt(5); break;
                case 1: add = 2; start = r.nextInt(2) + 1; break;
                case 2: add = 3; start = r.nextInt(3); break;
                case 3: add = -1; start = 6 + r.nextInt(4); break;
                case 4: add = 5; start = 5 * r.nextInt(2); break;
                case 5: add = 10; start = 10 * r.nextInt(3); break;
                case 6: add = -2; start = 12 + r.nextInt(4) * 2; break;
                default: dbl = true; start = 1 + r.nextInt(2); break;
            }
            Puzzle p = new Puzzle();
            p.type = Puzzle.SEQ;
            p.seq = new Item[6];
            int v = start;
            for (int i = 0; i < 6; i++) { p.seq[i] = new Item(Item.NUM, v, 0); v = dbl ? v * 2 : v + add; }
            p.missing = 5;
            int ans = p.seq[5].a, prev = p.seq[4].a;
            ArrayList<Item> pool = new ArrayList<>();
            int[] cand = {ans + 1, ans - 1, prev, ans + (dbl ? prev : add), ans + 2, ans - 2};
            for (int x : cand) if (x >= 0 && x != ans) pool.add(new Item(Item.NUM, x, 0));
            finish(p, p.seq[5], pool, choices, false);
            return p;
        }

        /** 找不同：4 张卡片里有一张和别的不一样，卡片就是选项。 */
        Puzzle odd(int level) {
            Item[] it = new Item[4];
            int v = r.nextInt(level >= 5 ? 4 : 3);
            Item oddOne;
            if (v == 0) {          // 三个一模一样，一个换颜色
                int sh = r.nextInt(SHAPES), c = distinct(2, COLORS)[0], c2;
                do { c2 = r.nextInt(COLORS); } while (c2 == c);
                for (int i = 0; i < 3; i++) it[i] = new Item(Item.SHAPE, sh, c);
                oddOne = new Item(Item.SHAPE, sh, c2);
            } else if (v == 1) {   // 三个一模一样，一个换形状
                int[] sh = distinct(2, SHAPES);
                int c = r.nextInt(COLORS);
                for (int i = 0; i < 3; i++) it[i] = new Item(Item.SHAPE, sh[0], c);
                oddOne = new Item(Item.SHAPE, sh[1], c);
            } else if (v == 2) {   // 三个水果一个小动物（或者反过来）
                int ga = r.nextInt(2), gb = 1 - ga;   // 只用水果组和动物组，一眼就能分清
                int[] e = distinct(3, 8);
                for (int i = 0; i < 3; i++) it[i] = new Item(Item.EMOJI, ga * 8 + e[i], 0);
                oddOne = new Item(Item.EMOJI, gb * 8 + r.nextInt(8), 0);
            } else {               // 难一点：三个同形状不同颜色，一个形状不一样
                int[] sh = distinct(2, SHAPES), co = distinct(4, COLORS);
                for (int i = 0; i < 3; i++) it[i] = new Item(Item.SHAPE, sh[0], co[i]);
                oddOne = new Item(Item.SHAPE, sh[1], co[3]);
            }
            it[3] = oddOne;
            Puzzle p = new Puzzle();
            p.type = Puzzle.ODD;
            p.seq = new Item[0];
            p.missing = -1;
            p.choices = it;
            shuffle(p.choices);
            for (int i = 0; i < 4; i++) if (p.choices[i] == oddOne) p.answer = i;
            return p;
        }

        /** 九宫格：每一行一种形状，每一列一种颜色（难一点时颜色错开一格），右下角缺一块。 */
        Puzzle grid(int level, int choices) {
            int[] sh = distinct(3, SHAPES), co = distinct(3, COLORS);
            boolean latin = level >= 6 && r.nextBoolean();
            boolean dots = !latin && level >= 5 && r.nextInt(3) == 0;
            Puzzle p = new Puzzle();
            p.type = Puzzle.GRID;
            p.seq = new Item[9];
            int[] cnt = {1 + r.nextInt(2), 0, 0};
            cnt[1] = cnt[0] + 1; cnt[2] = cnt[0] + 2;
            for (int row = 0; row < 3; row++)
                for (int col = 0; col < 3; col++) {
                    if (dots) p.seq[row * 3 + col] = new Item(Item.DOTS, cnt[col], co[row]);   // 行 = 颜色，列 = 个数
                    else p.seq[row * 3 + col] = new Item(Item.SHAPE, sh[row], co[latin ? (row + col) % 3 : col]);
                }
            p.missing = 8;
            Item ans = p.seq[8];
            ArrayList<Item> pool = new ArrayList<>();
            if (dots) {
                for (int i = 0; i < 2; i++) pool.add(new Item(Item.DOTS, cnt[2], co[i]));
                pool.add(new Item(Item.DOTS, cnt[1], co[2]));
                pool.add(new Item(Item.DOTS, cnt[0], co[2]));
            } else {
                for (int i = 0; i < 3; i++) pool.add(new Item(Item.SHAPE, ans.a, co[i]));
                for (int i = 0; i < 3; i++) pool.add(new Item(Item.SHAPE, sh[i], ans.b));
                pool.add(new Item(Item.SHAPE, sh[0], co[0]));
            }
            finish(p, ans, pool, choices, false);
            return p;
        }

        /** 从干扰项里挑几个不重复的，和答案一起打乱。 */
        private void finish(Puzzle p, Item ans, ArrayList<Item> pool, int choices, boolean ordered) {
            ArrayList<Item> out = new ArrayList<>();
            out.add(ans);
            while (out.size() < choices && !pool.isEmpty()) {
                Item c = pool.remove(ordered ? 0 : r.nextInt(pool.size()));
                boolean dup = false;
                for (Item o : out) if (o.same(c)) dup = true;
                if (!dup) out.add(c);
            }
            while (out.size() < choices) {   // 干扰项不够：随便造一个同类的
                Item c;
                switch (ans.kind) {
                    case Item.DOTS: c = new Item(Item.DOTS, 1 + r.nextInt(12), ans.b); break;
                    case Item.NUM: c = new Item(Item.NUM, Math.max(0, ans.a + r.nextInt(9) - 4), 0); break;
                    case Item.EMOJI: c = new Item(Item.EMOJI, r.nextInt(EMOJIS), 0); break;
                    case Item.ARROW: c = new Item(Item.ARROW, r.nextInt(8), ans.b); break;
                    default: c = new Item(Item.SHAPE, r.nextInt(SHAPES), r.nextInt(COLORS)); break;
                }
                boolean dup = false;
                for (Item o : out) if (o.same(c)) dup = true;
                if (!dup) out.add(c);
            }
            p.choices = out.toArray(new Item[0]);
            shuffle(p.choices);
            for (int i = 0; i < p.choices.length; i++) if (p.choices[i] == ans) p.answer = i;
        }

        private void shuffle(Item[] a) {
            for (int i = a.length - 1; i > 0; i--) { int j = r.nextInt(i + 1); Item t = a[i]; a[i] = a[j]; a[j] = t; }
        }
    }

    // ================================================================ 画面

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, SEQ_Y = 330, CHOICE_Y = 690;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, WIN = 3;
        private static final int LEVELS = 12;
        private static final int[] COL = {
                Color.rgb(239, 83, 80), Color.rgb(255, 152, 0), Color.rgb(253, 216, 53), Color.rgb(76, 175, 80),
                Color.rgb(33, 150, 243), Color.rgb(156, 39, 176), Color.rgb(240, 98, 146)};
        private static final int[] COL_DARK = {
                Color.rgb(183, 28, 28), Color.rgb(230, 81, 0), Color.rgb(245, 127, 23), Color.rgb(27, 94, 32),
                Color.rgb(13, 71, 161), Color.rgb(74, 20, 140), Color.rgb(173, 20, 87)};
        private static final String[] EMO = {
                "🍎", "🍌", "🍇", "🍓", "🍉", "🍊", "🍒", "🍑",
                "🐶", "🐱", "🐰", "🐻", "🐼", "🐸", "🐷", "🐵",
                "🌸", "🍄", "🚗", "🎈", "⚽", "⭐", "🌙", "🍀"};

        static final class Bit { boolean on; float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { boolean on; float x, y, age, life, size; String s; int color; }

        private final boolean baby = KidCare.baby();
        private final String suf = baby ? "_baby" : "";
        private final int perLevel = baby ? 5 : 6;
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Random random = new Random();
        private final Gen gen = new Gen(new Random());
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = TITLE, level, unlocked, menuSel, q, firstTry, streak, bestStreak, stars, wrongs, sel;
        private final int[] results = new int[6];   // 0 还没做，1 一次答对，2 答错后答对
        private Puzzle pz;
        private boolean solved;
        private boolean[] disabled = new boolean[4];
        private final float[] wrongT = new float[4];
        private float time, cardT, qT, solvedT, nextAt = -1, selX = -1, streakPulse, levelSelX = -1, menuSelX = -1, winAt;
        private float flyX0, flyY0;
        private final Bit[] bits = new Bit[200];
        private final Pop[] pops = new Pop[12];
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("pattern", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(LEVELS - 1, prefs.getInt("unlocked" + suf, 0));
            level = Math.min(unlocked, prefs.getInt("level" + suf, 0));
            bestStreak = prefs.getInt("streak" + suf, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字
            text.setTextAlign(Paint.Align.CENTER);
            dash.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            for (int i = 0; i < pops.length; i++) pops[i] = new Pop();
            setFocusable(true);
            pz = gen.make(level, baby);   // 开始画面背后先摆一道题
        }

        // ------------------------------------------------------------ 流程

        private void start(int lv) {
            level = lv;
            q = 0; firstTry = 0;
            for (int i = 0; i < results.length; i++) results[i] = 0;
            state = PLAY;
            prefs.edit().putInt("level" + suf, lv).apply();
            newQuestion();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void newQuestion() {
            pz = gen.make(level, baby);
            solved = false; wrongs = 0; nextAt = -1;
            disabled = new boolean[pz.choices.length];
            for (int i = 0; i < 4; i++) wrongT[i] = 0;
            sel = 0; selX = -1; qT = 0;
        }

        private void answer() {
            if (solved || qT < 0.5f || disabled[sel]) return;
            if (sel == pz.answer) {
                solved = true; solvedT = 0;
                results[q] = wrongs == 0 ? 1 : 2;
                if (wrongs == 0) firstTry++;
                streak++; streakPulse = 1;
                if (streak > bestStreak) { bestStreak = streak; prefs.edit().putInt("streak" + suf, bestStreak).apply(); }
                flyX0 = choiceX(sel); flyY0 = CHOICE_Y;
                float tx = pz.type == Puzzle.ODD ? choiceX(sel) : slotX(pz.missing), ty = pz.type == Puzzle.ODD ? CHOICE_Y : slotY(pz.missing);
                float delay = pz.type == Puzzle.ODD ? 0.1f : 0.5f;
                burstAt = time + delay; burstX = tx; burstY = ty;
                nextAt = time + 1.6f;
                sound(Sfx.RIGHT);
                if (streak >= 3 && streak % 3 == 0) pop(W / 2, 200, "🔥 " + streak, Color.rgb(255, 167, 38), 70);
            } else {
                disabled[sel] = true; wrongT[sel] = 1;
                wrongs++;
                streak = 0;
                sound(Sfx.WRONG);
                // 换到下一张还能选的卡片
                for (int k = 1; k <= pz.choices.length; k++) {
                    int c = (sel + k) % pz.choices.length;
                    if (!disabled[c]) { sel = c; break; }
                }
            }
        }

        private float burstAt = -1, burstX, burstY;

        private void finishLevel() {
            state = WIN; cardT = 0; winAt = time;
            stars = firstTry >= perLevel ? 3 : firstTry >= perLevel - 2 ? 2 : 1;
            SharedPreferences.Editor e = prefs.edit();
            if (stars > prefs.getInt("stars" + suf + level, 0)) e.putInt("stars" + suf + level, stars);
            if (level + 1 > unlocked && level + 1 < LEVELS) { unlocked = level + 1; e.putInt("unlocked" + suf, unlocked); }
            e.apply();
            if (music != null) music.pause();
            sound(Sfx.WIN);
            for (int i = 0; i < 5; i++) sparkle(250 + i * 275, 260, 12, COL[i]);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; menuSel = 0; menuSelX = -1; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; menuSel = 0; menuSelX = -1;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == WIN) { state = TITLE; cardT = 0; levelSelX = -1; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (repeat > 0) return true;
            if (state == PLAY) {
                if (isOk(k)) { answer(); return true; }
                if (k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_4) {   // 数字键直接选
                    int c = k - KeyEvent.KEYCODE_1;
                    if (c < pz.choices.length) { sel = c; answer(); }
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (solved) return true;
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1, n = pz.choices.length;
                    for (int s2 = sel + d; s2 >= 0 && s2 < n; s2 += d) if (!disabled[s2]) { sel = s2; sound(Sfx.MOVE); break; }
                    return true;
                }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (isOk(k)) { ok(); return true; }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        int nl = Math.max(0, Math.min(unlocked, level + dx));
                        if (nl != level) { level = nl; pz = gen.make(level, baby); qT = 0; sound(Sfx.MOVE); } else sound(Sfx.WRONG);
                    } else if (state == PAUSE) { menuSel = (menuSel + dx + 3) % 3; sound(Sfx.MOVE); }
                    return true;
                }
            }
            return false;
        }

        private void ok() {
            if (cardT < 0.25f) return;
            switch (state) {
                case TITLE: start(level); break;
                case PAUSE:
                    if (menuSel == 0) {
                        state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                    } else if (menuSel == 1) start(level);
                    else { state = TITLE; cardT = 0; levelSelX = -1; sound(Sfx.CLICK); }
                    break;
                case WIN:
                    start(level + 1 < LEVELS ? level + 1 : level);
                    break;
            }
        }

        // ------------------------------------------------------------ 更新

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() { super.onAttachedToWindow(); kick(); }

        @Override
        protected void onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(this);
            frameScheduled = false;
            if (sfx != null) { sfx.release(); sfx = null; }
            if (music != null) { music.release(); music = null; }
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.033f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.38f);
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt;
                if (b.life <= 0) b.on = false;
            }
            for (Pop p : pops) { if (p.on) { p.age += dt; if (p.age >= p.life) p.on = false; } }
            streakPulse = Math.max(0, streakPulse - dt * 3);
            for (int i = 0; i < 4; i++) wrongT[i] = Math.max(0, wrongT[i] - dt * 2.2f);
            if (state == PAUSE) return;
            qT += dt;
            if (solved) solvedT += dt;
            if (selX < 0) selX = choiceX(sel);
            selX += (choiceX(sel) - selX) * Math.min(1, dt * 14);   // 选框缓动滑过去
            if (burstAt >= 0 && time >= burstAt) {
                burstAt = -1;
                sparkle(burstX, burstY, 18, Color.rgb(255, 241, 118));
                sparkle(burstX, burstY, 8, Color.WHITE);
                sound(Sfx.POP);
            }
            if (state == PLAY && nextAt >= 0 && time >= nextAt) {
                nextAt = -1;
                q++;
                if (q >= perLevel) finishLevel();
                else { newQuestion(); sound(Sfx.NEXT); }
            }
        }

        private void sparkle(float x, float y, int n, int color) {
            for (int i = 0; i < n; i++) {
                Bit b = null;
                for (Bit qq : bits) if (!qq.on) { b = qq; break; }
                if (b == null) return;
                double a = -Math.PI * random.nextFloat();
                float sp = 200 + random.nextFloat() * 380;
                b.on = true; b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 2 == 0;
                b.size = 10 + random.nextFloat() * 10;
            }
        }

        private void pop(float x, float y, String str, int color, float size) {
            for (Pop p : pops) if (!p.on) { p.on = true; p.x = x; p.y = y; p.s = str; p.color = color; p.size = size; p.age = 0; p.life = 1.1f; return; }
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 布局

        private float slotSize() {
            if (pz.type == Puzzle.GRID) return 128;
            return Math.min(160, 1400f / pz.seq.length - 18);
        }
        private float slotX(int i) {
            if (pz.type == Puzzle.GRID) return W / 2 + (i % 3 - 1) * 142;
            float sp = slotSize() + 18;
            return W / 2 + (i - (pz.seq.length - 1) / 2f) * sp;
        }
        private float slotY(int i) { return pz.type == Puzzle.GRID ? SEQ_Y - 10 + (i / 3 - 1) * 142 : SEQ_Y; }
        private float choiceSize() { return pz.type == Puzzle.ODD ? 220 : baby ? 220 : 190; }
        private float choiceX(int i) {
            int n = pz.choices.length;
            float sp = choiceSize() + (baby ? 120 : 50);
            return W / 2 + (i - (n - 1) / 2f) * sp;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(38, 70, 83), Color.rgb(42, 98, 110), Color.rgb(64, 132, 128)}, null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景里慢慢转的小图形
            for (int i = 0; i < 10; i++) {
                float bx = (i * 331 + 80) % 1600, by = (i * 211 + 120) % 900;
                c.save();
                c.rotate(time * (8 + i * 3) * (i % 2 == 0 ? 1 : -1), X(bx), Y(by));
                drawShape(c, i % 6, bx, by, 26 + i % 3 * 10, Color.argb(22, 255, 255, 255), 0, false);
                c.restore();
            }

            drawPuzzle(c);
            drawChoices(c);
            for (Bit b : bits) {
                if (!b.on) continue;
                int a = (int) (255 * clamp(b.life / b.max * 1.6f));
                if (b.star) {
                    text.setTextSize(b.size * 2.2f * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * 0.8f * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), b.size * 0.6f * s, paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                if (!p.on) continue;
                float t = p.age / p.life, k = easeOutBack(clamp(p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c);
            if (state != PLAY) drawCard(c);
        }

        private void drawPuzzle(Canvas c) {
            float e = easeOutCubic(clamp(qT / 0.5f));
            float slide = (1 - e) * 500;   // 新题从右边滑进来
            int alpha = (int) (255 * e);
            if (pz.type == Puzzle.ODD) {
                // 找不同：上面只放一个放大镜和四个小问号
                c.save();
                c.translate(X(slide) - ox, 0);
                text.setTextSize(120 * s);
                text.setColor(Color.argb(alpha, 255, 255, 255));
                float bob = (float) Math.sin(time * 3) * 8;
                c.drawText("🔍", X(W / 2), Y(SEQ_Y + 30 + bob), text);
                text.setTextSize(44 * s);
                text.setColor(Color.argb(alpha * 220 / 255, 255, 255, 255));
                c.drawText("哪个不一样？", X(W / 2), Y(SEQ_Y + 120), text);
                c.restore();
                return;
            }
            float sz = slotSize();
            if (pz.type == Puzzle.GRID) {   // 九宫格底板
                paint.setColor(Color.argb(alpha * 50 / 255, 255, 255, 255));
                rect.set(X(W / 2 - 230 + slide), Y(SEQ_Y - 10 - 230), X(W / 2 + 230 + slide), Y(SEQ_Y - 10 + 230));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            }
            for (int i = 0; i < pz.seq.length; i++) {
                float pe = easeOutBack(clamp((qT - i * 0.06f) / 0.45f));   // 一张张弹出来
                if (pe <= 0) continue;
                float x = slotX(i) + slide, y = slotY(i);
                c.save();
                c.scale(pe, pe, X(x), Y(y));
                if (i == pz.missing) {
                    drawMissing(c, x, y, sz, alpha);
                } else {
                    drawCardBg(c, x, y, sz, Color.argb(alpha * 235 / 255, 255, 255, 255), 0);
                    drawItem(c, pz.seq[i], x, y, sz, alpha);
                }
                c.restore();
            }
            if (solved) {   // 答对的那张飞到「?」的位置
                Item ans = pz.choices[pz.answer];
                float tx = slotX(pz.missing), ty = slotY(pz.missing);
                float p = easeInOutCubic(clamp(solvedT / 0.5f));
                float x = flyX0 + (tx - flyX0) * p, y = flyY0 + (ty - flyY0) * p - (float) Math.sin(p * Math.PI) * 120;
                float sc = (choiceSize() + (sz - choiceSize()) * p) / sz;
                float land = solvedT > 0.5f ? 1 + 0.12f * (float) Math.sin(clamp((solvedT - 0.5f) / 0.35f) * Math.PI) : 1;
                c.save();
                c.scale(sc * land, sc * land, X(x), Y(y));
                drawCardBg(c, x, y, sz, Color.rgb(255, 249, 196), 0);
                drawItem(c, ans, x, y, sz, 255);
                c.restore();
            }
        }

        private void drawMissing(Canvas c, float x, float y, float sz, int alpha) {
            if (solved) return;
            float k = 1 + 0.04f * (float) Math.sin(time * 5);
            c.save();
            c.scale(k, k, X(x), Y(y));
            paint.setColor(Color.argb(alpha * 40 / 255, 255, 255, 255));
            rect.set(X(x - sz / 2), Y(y - sz / 2), X(x + sz / 2), Y(y + sz / 2));
            c.drawRoundRect(rect, sz * 0.16f * s, sz * 0.16f * s, paint);
            dash.setStrokeWidth(5 * s);
            dash.setColor(Color.argb(alpha, 255, 241, 118));
            if (dashS != s) { dashS = s; dash.setPathEffect(new DashPathEffect(new float[]{18 * s, 12 * s}, 0)); }
            c.drawRoundRect(rect, sz * 0.16f * s, sz * 0.16f * s, dash);
            text.setTextSize(sz * 0.6f * s);
            text.setColor(Color.argb(alpha, 255, 241, 118));
            c.drawText("?", X(x), Y(y + sz * 0.21f), text);
            c.restore();
        }

        private void drawChoices(Canvas c) {
            int n = pz.choices.length;
            float sz = choiceSize();
            boolean active = state == PLAY && !solved;
            if (active) {   // 选框
                float k = 1 + 0.03f * (float) Math.sin(time * 6);
                paint.setColor(Color.rgb(255, 213, 79));
                rect.set(X(selX - sz / 2 * k - 12), Y(CHOICE_Y - sz / 2 * k - 12), X(selX + sz / 2 * k + 12), Y(CHOICE_Y + sz / 2 * k + 12));
                c.drawRoundRect(rect, sz * 0.2f * s, sz * 0.2f * s, paint);
            }
            for (int i = 0; i < n; i++) {
                float pe = easeOutBack(clamp((qT - 0.3f - i * 0.08f) / 0.4f));
                if (pe <= 0) continue;
                boolean right = i == pz.answer;
                if (solved && right && pz.type != Puzzle.ODD) continue;   // 正在飞
                float x = choiceX(i), y = CHOICE_Y;
                float shake = wrongT[i] > 0 ? (float) Math.sin(wrongT[i] * 30) * 18 * wrongT[i] : 0;
                // 提示：错了几次以后，正确的那张轻轻摇一摇
                boolean hint = !solved && right && wrongs >= (baby ? 1 : 2);
                float rotA = hint ? (float) Math.sin(time * 9) * 6 : 0;
                float fade = solved && !right ? 1 - 0.6f * clamp(solvedT / 0.3f) : 1;
                float grow = solved && right ? 1 + 0.15f * easeOutBack(clamp(solvedT / 0.4f)) : 1;
                float k = pe * grow * (i == sel && active ? 1.04f : 1);
                int a = (int) (255 * fade * (disabled[i] ? 0.35f : 1));
                c.save();
                c.translate(X(shake) - ox, 0);
                c.rotate(rotA, X(x), Y(y));
                c.scale(k, k, X(x), Y(y));
                drawCardBg(c, x, y, sz, solved && right ? Color.rgb(255, 249, 196) : Color.argb(a, 255, 255, 255), a);
                drawItem(c, pz.choices[i], x, y, sz, a);
                if (disabled[i]) {   // 选错的：盖一个小小的 ✘
                    text.setTextSize(sz * 0.3f * s);
                    text.setColor(Color.argb(200, 239, 83, 80));
                    c.drawText("✘", X(x + sz * 0.32f), Y(y - sz * 0.22f), text);
                }
                c.restore();
            }
        }

        private void drawCardBg(Canvas c, float x, float y, float sz, int color, int shadowA) {
            float r = sz * 0.16f;
            paint.setColor(Color.argb(Math.max(30, (color >>> 24) * 50 / 255), 0, 0, 0));
            rect.set(X(x - sz / 2 + 5), Y(y - sz / 2 + 8), X(x + sz / 2 + 5), Y(y + sz / 2 + 8));
            c.drawRoundRect(rect, r * s, r * s, paint);
            paint.setColor(color);
            rect.set(X(x - sz / 2), Y(y - sz / 2), X(x + sz / 2), Y(y + sz / 2));
            c.drawRoundRect(rect, r * s, r * s, paint);
        }

        private void drawItem(Canvas c, Item it, float x, float y, float sz, int alpha) {
            switch (it.kind) {
                case Item.SHAPE:
                    drawShape(c, it.a, x, y, sz * 0.33f, (COL[it.b] & 0xFFFFFF) | (alpha << 24), (COL_DARK[it.b] & 0xFFFFFF) | (alpha << 24), true);
                    break;
                case Item.DOTS: {
                    int n = it.a;
                    int cols = n <= 3 ? n : n == 4 ? 2 : n <= 6 ? 3 : n <= 8 ? 4 : n == 9 ? 3 : 4;
                    int rows = (n + cols - 1) / cols;
                    float cell = sz * 0.78f / Math.max(cols, rows), rad = cell * 0.36f;
                    paint.setColor((COL[it.b] & 0xFFFFFF) | (alpha << 24));
                    for (int i = 0; i < n; i++) {
                        int row = i / cols, col = i % cols;
                        int inRow = row == rows - 1 ? n - row * cols : cols;
                        float dx = (col - (inRow - 1) / 2f) * cell, dy = (row - (rows - 1) / 2f) * cell;
                        c.drawCircle(X(x + dx), Y(y + dy), rad * s, paint);
                    }
                    break;
                }
                case Item.NUM: {
                    String str = String.valueOf(it.a);
                    text.setTextSize(sz * (str.length() >= 3 ? 0.4f : 0.55f) * s);
                    text.setColor(Color.argb(alpha, 55, 71, 79));
                    c.drawText(str, X(x), Y(y + sz * (str.length() >= 3 ? 0.14f : 0.19f)), text);
                    break;
                }
                case Item.EMOJI:
                    text.setTextSize(sz * 0.6f * s);
                    text.setColor(Color.argb(alpha, 255, 255, 255));
                    c.drawText(EMO[it.a % EMO.length], X(x), Y(y + sz * 0.21f), text);
                    break;
                case Item.ARROW: {
                    c.save();
                    c.rotate(it.a * 45, X(x), Y(y));
                    float L = sz * 0.36f;
                    paint.setColor((COL[it.b] & 0xFFFFFF) | (alpha << 24));
                    path.reset();
                    path.moveTo(X(x), Y(y - L));
                    path.lineTo(X(x + L * 0.75f), Y(y - L * 0.05f));
                    path.lineTo(X(x + L * 0.28f), Y(y - L * 0.05f));
                    path.lineTo(X(x + L * 0.28f), Y(y + L));
                    path.lineTo(X(x - L * 0.28f), Y(y + L));
                    path.lineTo(X(x - L * 0.28f), Y(y - L * 0.05f));
                    path.lineTo(X(x - L * 0.75f), Y(y - L * 0.05f));
                    path.close();
                    c.drawPath(path, paint);
                    c.restore();
                    break;
                }
            }
        }

        /** 六种形状：圆、方、三角、星、心、菱形。 */
        private void drawShape(Canvas c, int shape, float x, float y, float r, int fill, int edge, boolean outline) {
            path.reset();
            switch (shape) {
                case 0: path.addCircle(X(x), Y(y), r * s, Path.Direction.CW); break;
                case 1: rect.set(X(x - r * 0.85f), Y(y - r * 0.85f), X(x + r * 0.85f), Y(y + r * 0.85f)); path.addRoundRect(rect, r * 0.2f * s, r * 0.2f * s, Path.Direction.CW); break;
                case 2:
                    path.moveTo(X(x), Y(y - r)); path.lineTo(X(x + r * 1.0f), Y(y + r * 0.78f)); path.lineTo(X(x - r * 1.0f), Y(y + r * 0.78f)); path.close();
                    break;
                case 3:
                    for (int i = 0; i < 10; i++) {
                        double a = -Math.PI / 2 + i * Math.PI / 5;
                        float rr = i % 2 == 0 ? r * 1.08f : r * 0.46f;
                        float px = X(x + (float) Math.cos(a) * rr), py = Y(y + 0.06f * r + (float) Math.sin(a) * rr);
                        if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
                    }
                    path.close();
                    break;
                case 4:
                    path.moveTo(X(x), Y(y + r * 0.9f));
                    path.cubicTo(X(x - r * 1.35f), Y(y - r * 0.05f), X(x - r * 0.65f), Y(y - r * 1.1f), X(x), Y(y - r * 0.42f));
                    path.cubicTo(X(x + r * 0.65f), Y(y - r * 1.1f), X(x + r * 1.35f), Y(y - r * 0.05f), X(x), Y(y + r * 0.9f));
                    path.close();
                    break;
                default:
                    path.moveTo(X(x), Y(y - r * 1.05f)); path.lineTo(X(x + r * 0.78f), Y(y)); path.lineTo(X(x), Y(y + r * 1.05f)); path.lineTo(X(x - r * 0.78f), Y(y)); path.close();
                    break;
            }
            paint.setColor(fill);
            c.drawPath(path, paint);
            if (outline) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(4 * s);
                paint.setColor(edge);
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        // ------------------------------------------------------------ HUD 和卡片

        private float pw(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s + size * 1.4f; }

        /** 固定宽度胶囊：从 x 开始，文字靠左，数字变化时不晃。 */
        private void pill(Canvas c, float x, float cy, float width, String str, float size, int fg, float k) {
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, X(x + width / 2), Y(cy));
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(X(x), Y(cy - ph / 2), X(x + width), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(size * s);
            text.setColor(fg);
            c.drawText(str, X(x + size * 0.7f), Y(cy + size * 0.36f), text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float size = 36, cy = 52, x = 40;
            String a = "🎯 " + (level + 1), b = "🔥 " + streak, d = "🏆 " + bestStreak;
            float wa = Math.max(pw("🎯 88", size), pw(a, size)), wb = Math.max(pw("🔥 888", size), pw(b, size)), wd = Math.max(pw("🏆 888", size), pw(d, size));
            pill(c, x, cy, wa, a, size, Color.rgb(255, 213, 79), 1);
            pill(c, x + wa + 20, cy, wb, b, size, streak > 0 ? Color.rgb(255, 183, 77) : Color.WHITE, 1 + 0.08f * (float) Math.sin(streakPulse * Math.PI));
            pill(c, x + wa + wb + 40, cy, wd, d, size, Color.rgb(255, 241, 118), 1);
            // 进度点点：这一关第几题
            float dx = 46, sx = W / 2 - (perLevel - 1) * dx / 2;
            if (baby) sx += 60;
            for (int i = 0; i < perLevel; i++) {
                float px = sx + i * dx;
                boolean cur = i == q && state == PLAY;
                float k = cur ? 1 + 0.15f * (float) Math.sin(time * 6) : 1;
                if (results[i] == 1) { text.setTextSize(40 * k * s); text.setColor(Color.rgb(255, 213, 79)); c.drawText("★", X(px), Y(cy + 14), text); }
                else if (results[i] == 2) { text.setTextSize(40 * k * s); text.setColor(Color.WHITE); c.drawText("★", X(px), Y(cy + 14), text); }
                else {
                    paint.setColor(cur ? Color.argb(230, 255, 255, 255) : Color.argb(80, 255, 255, 255));
                    c.drawCircle(X(px), Y(cy), 11 * k * s, paint);
                }
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, W - 40 - wbb, cy, wbb, bs, size, Color.rgb(255, 205, 210), 1);
            }
        }

        private void drawCard(Canvas c) {
            float t = clamp(cardT);
            paint.setColor(Color.argb((int) ((state == WIN ? 100 : 150) * Math.min(1, t * 1.5f)), 0, 20, 30));
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
            float e = easeOutBack(t);
            float cw = 900, ch = 540, cx = W / 2, cy = 470;
            c.save();
            c.translate(0, (1 - e) * 110 * s);   // 从下面带一点回弹地弹上来
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(242, 30, 60, 72));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            float y = cy - ch / 2;
            String title, hint;
            if (state == TITLE) { title = "找规律"; hint = "◀ ▶ 选关　OK 开始"; }
            else if (state == PAUSE) { title = "休息一下"; hint = "◀ ▶ 选择　OK 确定　返回 退出"; }
            else { title = stars == 3 ? "太厉害了！" : "真棒！"; hint = level + 1 < LEVELS ? "OK 下一关" : "OK 再玩一次"; }
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(72 * s);
            c.drawText(title, X(cx), Y(y + 100), text);

            if (state == TITLE) {
                drawDemo(c, cx, y + 180);
                float tw = 104, th = 84, gap = 10, gx0 = cx - (6 * tw + 5 * gap) / 2;
                float stx = gx0 + (level % 6) * (tw + gap), sty = y + 250 + (level / 6) * (th + gap);
                if (levelSelX < 0) { levelSelX = stx; levelSelY = sty; }
                levelSelX += (stx - levelSelX) * 0.25f; levelSelY += (sty - levelSelY) * 0.25f;   // 选框缓动滑过去
                paint.setColor(Color.WHITE);
                rect.set(X(levelSelX - 5), Y(levelSelY - 5), X(levelSelX + tw + 5), Y(levelSelY + th + 5));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                for (int i = 0; i < LEVELS; i++) {
                    float tx = gx0 + (i % 6) * (tw + gap), ty = y + 250 + (i / 6) * (th + gap);
                    boolean open = i <= unlocked, sl = i == level;
                    paint.setColor(sl ? Color.rgb(255, 213, 79) : open ? Color.argb(70, 255, 255, 255) : Color.argb(28, 255, 255, 255));
                    rect.set(X(tx), Y(ty), X(tx + tw), Y(ty + th));
                    c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                    if (open) {
                        int st = prefs.getInt("stars" + suf + i, 0);
                        text.setColor(sl ? Color.rgb(30, 60, 72) : Color.WHITE);
                        text.setTextSize(34 * s);
                        c.drawText(String.valueOf(i + 1), X(tx + tw / 2), Y(ty + (st > 0 ? 44 : 54)), text);
                        if (st > 0) {
                            text.setTextSize(17 * s);
                            text.setColor(sl ? Color.rgb(230, 81, 0) : Color.rgb(255, 213, 79));
                            c.drawText(st == 3 ? "★★★" : st == 2 ? "★★☆" : "★☆☆", X(tx + tw / 2), Y(ty + 70), text);
                        }
                    } else {
                        text.setTextSize(30 * s);
                        c.drawText("🔒", X(tx + tw / 2), Y(ty + 54), text);
                    }
                }
                if (bestStreak > 0) {
                    text.setTextSize(30 * s);
                    text.setColor(Color.rgb(255, 241, 118));
                    c.drawText("🏆 " + bestStreak, X(cx), Y(y + 450 - 40), text);
                }
            } else if (state == PAUSE) {
                String[] items = {"▶ 继续", "↻ 重来", "☰ 选关"};
                float iw = 230, ih = 84, iy = y + 200;
                float mtx = cx + (menuSel - 1) * (iw + 20);
                if (menuSelX < 0) menuSelX = mtx;
                menuSelX += (mtx - menuSelX) * 0.25f;   // 高亮缓动滑过去
                for (int i = 0; i < 3; i++) {
                    float ix = cx + (i - 1) * (iw + 20);
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(X(ix - iw / 2), Y(iy), X(ix + iw / 2), Y(iy + ih));
                    c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                }
                paint.setColor(Color.rgb(255, 213, 79));
                rect.set(X(menuSelX - iw / 2), Y(iy), X(menuSelX + iw / 2), Y(iy + ih));
                c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                for (int i = 0; i < 3; i++) {
                    float ix = cx + (i - 1) * (iw + 20);
                    text.setColor(i == menuSel ? Color.rgb(30, 60, 72) : Color.WHITE);
                    text.setTextSize(38 * s);
                    c.drawText(items[i], X(ix), Y(iy + ih * 0.64f), text);
                }
            } else {
                for (int i = 0; i < 3; i++) {   // 星星一颗一颗弹出来
                    float sp = (time - winAt - 0.3f - i * 0.2f) / 0.35f;
                    if (sp <= 0) continue;
                    float sk = easeOutBack(clamp(sp));
                    float sx = cx + (i - 1) * 120, sy = y + 270;
                    c.save();
                    c.scale(sk, sk, X(sx), Y(sy - 30));
                    text.setTextSize(110 * s);
                    text.setColor(i < stars ? Color.rgb(255, 213, 79) : Color.argb(90, 255, 255, 255));
                    c.drawText("★", X(sx), Y(sy + 10), text);
                    c.restore();
                }
                text.setColor(Color.argb(230, 255, 255, 255));
                text.setTextSize(40 * s);
                c.drawText("✔ " + firstTry + " / " + perLevel + "　🏆 " + bestStreak, X(cx), Y(y + 360), text);
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐 " + (musicOn ? "开" : "关") + "　　▼ 音效 " + (soundOn ? "开" : "关"), X(cx), Y(y + 450), text);
            text.setColor(Color.WHITE);
            text.setTextSize(38 * s);
            c.drawText(hint, X(cx), Y(y + 508), text);
            c.restore();
        }

        private float levelSelY, dashS = -1;

        /** 开始卡片上的小示范：红 蓝 红 蓝 ?，然后一颗红色从下面跳进「?」里，循环播放。 */
        private void drawDemo(Canvas c, float cx, float cy) {
            float p = (time % 3f) / 3f, sz = 52, sp = 64;
            for (int i = 0; i < 5; i++) {
                float x = cx + (i - 2) * sp;
                if (i < 4) drawShape(c, 0, x, cy, sz * 0.36f, COL[i % 2 == 0 ? 0 : 4], COL_DARK[i % 2 == 0 ? 0 : 4], false);
                else if (p < 0.6f) {
                    text.setTextSize(44 * s);
                    text.setColor(Color.rgb(255, 241, 118));
                    c.drawText("?", X(x), Y(cy + 15), text);
                }
            }
            if (p >= 0.3f) {
                float q2 = clamp((p - 0.3f) / 0.3f), x0 = cx + 2 * sp, y0 = cy + 60;
                float y = y0 + (cy - y0) * easeOutBack(q2);
                float k = p > 0.6f ? 1 + 0.2f * (float) Math.sin(clamp((p - 0.6f) / 0.15f) * Math.PI) : 1;
                c.save();
                c.scale(k, k, X(x0), Y(y));
                drawShape(c, 0, x0, y, sz * 0.36f, COL[0], COL_DARK[0], false);
                c.restore();
            }
        }
    }
}
