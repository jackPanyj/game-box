package com.jack.tvcafe;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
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

import java.util.Random;

/**
 * 小小餐厅：可爱的小动物客人走进来，头上的泡泡用图画告诉你它想吃什么（一层层的汉堡、饮料、几个球的冰淇淋）。
 * - 下面两排食材按钮：◀ ▶ 选，▲ ▼ 换一排，OK 放上去（汉堡要按从下到上的顺序叠）。↩ 撤回上一步，🔔 上菜。
 * - 做得越对小费越多；客人很有耐心，等很久也不会走，只是小费少一点。没有失败。
 * - 一天接待几位客人，打烊后看今天赚了多少，然后去小商店买新菜谱（芝士、生菜、番茄、冰淇淋、饮料……）和装饰。
 * - 每天的客人会慢慢变多，点的东西也慢慢变复杂。金币、天数、菜谱、装饰都自动存在本机。
 * - 返回打开暂停卡片，卡片上再按返回退出；卡片上 ▲ 音乐、▼ 音效。
 * 宝宝模式：单独存档，客人更少、点得更简单、耐心更长；放错的食材不会放上去，下一步该按的按钮一直会发光。
 */
public class CafeActivity extends Activity {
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

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final float COUNTER = 345, ROW0 = 738, ROW1 = 848, GAP = 128;
        private static final float CONE_X = 440, PLATE_X = 800, CUP_X = 1160, TRAY_Y = 650;
        // 食材
        private static final int BUN_B = 0, PATTY = 1, CHEESE = 2, LETTUCE = 3, TOMATO = 4, BUN_T = 5,
                CONE = 6, VANILLA = 7, STRAWB = 8, CHOCO = 9, JUICE_O = 10, JUICE_P = 11, JUICE_G = 12, UNDO = 20, BELL = 21;
        private static final float[] LAYER_H = {34, 30, 12, 16, 14, 54};
        private static final int[] VALUE = {1, 3, 2, 2, 2, 1, 1, 3, 3, 3, 4, 4, 4};
        // 商店：0~8 菜谱，然后 6 个装饰
        private static final int U_CHEESE = 0, U_LETTUCE = 1, U_TOMATO = 2, U_ICE = 3, U_STRAW = 4, U_CHOCO = 5, U_JO = 6, U_JP = 7, U_JG = 8;
        private static final int[] RECIPE_COST = {12, 20, 28, 35, 25, 25, 25, 25, 30};
        private static final int[] RECIPE_ITEM = {CHEESE, LETTUCE, TOMATO, VANILLA, STRAWB, CHOCO, JUICE_O, JUICE_P, JUICE_G};
        private static final int[] DECOR_COST = {15, 25, 35, 45, 55, 70};
        private static final String[] GUESTS = {"🐱", "🐶", "🐰", "🐼", "🐻", "🐷", "🐸", "🐵", "🐨", "🦊", "🐯", "🐮"};
        private static final int[] SHIRT = {Color.rgb(239, 154, 154), Color.rgb(144, 202, 249), Color.rgb(255, 224, 130), Color.rgb(165, 214, 167),
                Color.rgb(206, 147, 216), Color.rgb(255, 171, 145), Color.rgb(128, 222, 234), Color.rgb(188, 170, 164)};
        private static final int S_CARD = 0, S_SERVE = 1, S_SHOP = 2;
        private static final int C_NONE = 0, C_TITLE = 1, C_PAUSE = 2, C_DAY = 3, C_END = 4;
        private static final int G_IN = 0, G_WAIT = 1, G_REACT = 2, G_OUT = 3;
        private static final int B_DOT = 0, B_STAR = 1, B_HEART = 2;

        static final class Order {
            final int[] burger = new int[10]; int nb;
            final int[] scoops = new int[5]; int ns; boolean ice;
            int drink = -1;
        }

        static final class Guest {
            boolean on; int face, shirt, phase; float x, t, patience, acc, bob;
            final Order order = new Order();
        }

        static final class Bit { boolean on; int type, color; float x, y, vx, vy, life, max; }
        static final class Pop { boolean on; float x, y, age, life, size; String s; int color; }
        static final class Coin { boolean on; float x0, y0, t, delay; int value; }

        private final Guest guest = new Guest(), leaving = new Guest();
        private final Bit[] bits = new Bit[180];
        private final Pop[] pops = new Pop[20];
        private final Coin[] coinsFly = new Coin[30];
        private final Random random = new Random();
        private final SharedPreferences prefs, settings;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, musicStarted;
        private long lastFrame;
        private final boolean baby = KidCare.baby();

        // ---- 存档
        private int coins, day = 1, unlocks, decor, served, dayCoins, perfects, best;

        // ---- 托盘上正在做的
        private final int[] stack = new int[10];
        private final float[] stackDrop = new float[10];
        private int ns;
        private boolean cone;
        private float coneDrop = 9;
        private final int[] scoops = new int[5];
        private final float[] scoopDrop = new float[5];
        private int nsc;
        private int drink = -1;
        private float pourT = 9, stackSq, stackSqV;
        private final int[] history = new int[24];
        private int nh;

        // ---- 界面
        private int state = S_CARD, card = C_TITLE, row, col, shopRow, shopCol, lastGuest = -1;
        private final int[] row0 = new int[8], row1 = new int[10];
        private int n0, n1;
        private float time, cardT, shopT, coinPulse, shownCoins, ringX = 800, ringY = ROW0, idleT, rejectT = 9, serveT = 9, shake = 9;
        private int rejectId = -1, coinsInFlight;
        private final float[] btnScale = new float[24];
        private boolean newBest;
        private Shader wallShader, floorShader;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            settings = context.getSharedPreferences("cafe", Context.MODE_PRIVATE);
            prefs = baby ? context.getSharedPreferences("cafe_baby", Context.MODE_PRIVATE) : settings;   // 宝宝模式单独存档
            soundOn = settings.getBoolean("sound", true);
            musicOn = settings.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            for (int i = 0; i < pops.length; i++) pops[i] = new Pop();
            for (int i = 0; i < coinsFly.length; i++) coinsFly[i] = new Coin();
            coins = prefs.getInt("coins", 0);
            day = prefs.getInt("day", 1);
            unlocks = prefs.getInt("unlocks", 0);
            decor = prefs.getInt("decor", 0);
            served = prefs.getInt("served", 0);
            dayCoins = prefs.getInt("dayCoins", 0);
            perfects = prefs.getInt("perfects", 0);
            best = prefs.getInt("best", 0);
            if (served >= guestsToday()) { day++; served = 0; }   // 上次在打烊卡片上退出
            shownCoins = coins;
            for (int i = 0; i < btnScale.length; i++) btnScale[i] = 1;
            buildRows();
            setFocusable(true);
        }

        private void save() {
            prefs.edit().putInt("coins", coins).putInt("day", day).putInt("unlocks", unlocks).putInt("decor", decor)
                    .putInt("served", served).putInt("dayCoins", dayCoins).putInt("perfects", perfects).putInt("best", best).apply();
        }

        private boolean has(int u) { return (unlocks & (1 << u)) != 0; }
        private boolean hasIce() { return has(U_ICE); }
        private boolean hasDrink() { return has(U_JO); }
        private int guestsToday() { return baby ? Math.min(6, 3 + (day - 1) / 2) : Math.min(10, 4 + day); }

        private void buildRows() {
            n0 = 0;
            row0[n0++] = BUN_B; row0[n0++] = PATTY;
            if (has(U_CHEESE)) row0[n0++] = CHEESE;
            if (has(U_LETTUCE)) row0[n0++] = LETTUCE;
            if (has(U_TOMATO)) row0[n0++] = TOMATO;
            row0[n0++] = BUN_T;
            n1 = 0;
            if (hasIce()) { row1[n1++] = CONE; row1[n1++] = VANILLA; if (has(U_STRAW)) row1[n1++] = STRAWB; if (has(U_CHOCO)) row1[n1++] = CHOCO; }
            if (hasDrink()) { row1[n1++] = JUICE_O; if (has(U_JP)) row1[n1++] = JUICE_P; if (has(U_JG)) row1[n1++] = JUICE_G; }
            row1[n1++] = UNDO; row1[n1++] = BELL;
        }

        private int rowLen(int r) { return r == 0 ? n0 : n1; }
        private int btn(int r, int c) { return r == 0 ? row0[c] : row1[c]; }
        private float btnX(int r, int c) { int n = rowLen(r); return W / 2 + (c - (n - 1) / 2f) * GAP; }

        // ------------------------------------------------------------ 订单

        private void makeOrder(Order o) {
            int d = day;
            boolean wantIce = hasIce() && random.nextFloat() < 0.45f;
            boolean wantDrink = hasDrink() && random.nextFloat() < 0.5f;
            boolean wantBurger = (!wantIce && !wantDrink) || random.nextFloat() < 0.7f;
            o.nb = 0; o.ns = 0; o.ice = false; o.drink = -1;
            if (wantBurger) {
                int[] mids = new int[5]; int nm = 0;
                mids[nm++] = PATTY;
                if (has(U_CHEESE)) mids[nm++] = CHEESE;
                if (has(U_LETTUCE)) mids[nm++] = LETTUCE;
                if (has(U_TOMATO)) mids[nm++] = TOMATO;
                int count = baby ? 1 + random.nextInt(Math.min(2, nm)) : 1 + random.nextInt(Math.min(4, 1 + d / 2));
                if (wantIce && wantDrink) count = Math.min(count, 2);
                o.burger[o.nb++] = BUN_B;
                boolean hasPatty = false;
                for (int i = 0; i < count; i++) {
                    int m = mids[random.nextInt(nm)];
                    if (i == count - 1 && !hasPatty) m = PATTY;   // 汉堡里一定有肉饼
                    if (m == PATTY) hasPatty = true;
                    o.burger[o.nb++] = m;
                }
                o.burger[o.nb++] = BUN_T;
            }
            if (wantIce) {
                o.ice = true;
                int[] fl = new int[3]; int nf = 0;
                fl[nf++] = VANILLA;
                if (has(U_STRAW)) fl[nf++] = STRAWB;
                if (has(U_CHOCO)) fl[nf++] = CHOCO;
                int count = baby ? 1 + random.nextInt(2) : 1 + random.nextInt(Math.min(3, 1 + d / 3));
                for (int i = 0; i < count; i++) o.scoops[o.ns++] = fl[random.nextInt(nf)];
            }
            if (wantDrink) {
                int[] dr = new int[3]; int nd = 0;
                dr[nd++] = JUICE_O;
                if (has(U_JP)) dr[nd++] = JUICE_P;
                if (has(U_JG)) dr[nd++] = JUICE_G;
                o.drink = dr[random.nextInt(nd)];
            }
        }

        private int orderValue(Order o) {
            int v = 0;
            for (int i = 0; i < o.nb; i++) v += VALUE[o.burger[i]];
            if (o.ice) { v += VALUE[CONE]; for (int i = 0; i < o.ns; i++) v += VALUE[o.scoops[i]]; }
            if (o.drink >= 0) v += VALUE[o.drink];
            return v;
        }

        /** 0~1：一层层比对，多了少了都算一点点错。 */
        private float accuracy(Order o) {
            float sum = 0; int parts = 0;
            if (o.nb > 0 || ns > 0) {
                int m = 0;
                for (int i = 0; i < Math.min(o.nb, ns); i++) if (stack[i] == o.burger[i]) m++;
                sum += o.nb == 0 ? 0 : m / (float) Math.max(o.nb, ns);
                parts++;
            }
            if (o.ice || cone || nsc > 0) {
                float a = 0;
                if (o.ice) {
                    int m = cone ? 1 : 0;
                    for (int i = 0; i < Math.min(o.ns, nsc); i++) if (scoops[i] == o.scoops[i]) m++;
                    a = m / (float) (1 + Math.max(o.ns, nsc));
                }
                sum += a; parts++;
            }
            if (o.drink >= 0 || drink >= 0) { sum += o.drink >= 0 && drink == o.drink ? 1 : 0; parts++; }
            return parts == 0 ? 0 : sum / parts;
        }

        /** 现在放哪些食材是“对的下一步”（宝宝模式只接受这些；也用来让按钮发光）。 */
        private boolean validNext(int id) {
            Order o = guest.order;
            if (id == BELL) return isComplete();
            if (id == UNDO) return !onTrack();
            if (id <= BUN_T) return o.nb > 0 && ns < o.nb && burgerPrefixOk() && o.burger[ns] == id;
            if (id == CONE) return o.ice && !cone;
            if (id >= VANILLA && id <= CHOCO) return o.ice && cone && nsc < o.ns && scoopPrefixOk() && o.scoops[nsc] == id;
            return o.drink == id && drink != id;
        }

        private boolean burgerPrefixOk() { for (int i = 0; i < ns; i++) if (i >= guest.order.nb || stack[i] != guest.order.burger[i]) return false; return true; }
        private boolean scoopPrefixOk() { for (int i = 0; i < nsc; i++) if (i >= guest.order.ns || scoops[i] != guest.order.scoops[i]) return false; return true; }
        private boolean onTrack() { return burgerPrefixOk() && scoopPrefixOk() && (drink < 0 || drink == guest.order.drink) && (!cone || guest.order.ice); }
        private boolean isComplete() {
            Order o = guest.order;
            return ns == o.nb && burgerPrefixOk() && cone == o.ice && nsc == o.ns && scoopPrefixOk() && drink == o.drink;
        }

        // ------------------------------------------------------------ 流程

        void onLeave() {
            hidden = true;
            if (state == S_SERVE && card == C_NONE) { card = C_PAUSE; cardT = 0; }
            if (music != null) music.pause();
            save();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void showCard(int k) { card = k; cardT = 0; state = S_CARD; }

        private void startDay() {
            state = S_SERVE; card = C_NONE;
            if (served >= guestsToday()) { day++; served = 0; }   // 打烊卡片上退出过：直接开始新的一天
            if (served == 0) { dayCoins = 0; perfects = 0; }
            clearTray();
            leaving.on = false;
            spawnGuest();
            row = 0; col = 0;
            sound(Sfx.OPEN);
        }

        private void spawnGuest() {
            Guest g = guest;
            g.on = true;
            int f;
            do { f = random.nextInt(GUESTS.length); } while (f == lastGuest);
            lastGuest = f;
            g.face = f; g.shirt = random.nextInt(SHIRT.length);
            g.phase = G_IN; g.t = 0; g.x = 1800; g.patience = 1; g.bob = random.nextFloat() * 6;
            makeOrder(g.order);
            sound(Sfx.ARRIVE);
            idleT = 0;
        }

        private void clearTray() {
            ns = 0; nsc = 0; cone = false; drink = -1; nh = 0;
        }

        private void serve() {
            Guest g = guest;
            if (g.phase != G_WAIT) return;
            if (ns == 0 && !cone && drink < 0) { shake = 0; sound(Sfx.NO); return; }   // 托盘是空的
            float acc = accuracy(g.order);
            int base = orderValue(g.order);
            int pay = Math.round(base * (0.5f + 0.5f * acc));
            int tip = Math.round(base * 0.6f * acc * (0.4f + 0.6f * g.patience));
            int total = Math.max(1, pay + tip);
            g.acc = acc; g.phase = G_REACT; g.t = 0;
            coins += total; dayCoins += total;
            coinsInFlight += total;
            int n = Math.min(8, 2 + total / 4);
            for (int i = 0; i < n; i++) coinFly(g.x + 40, 240, 0.35f + i * 0.07f, i == n - 1 ? total - (total / n) * (n - 1) : total / n);
            boolean perfect = acc > 0.999f;
            if (perfect) perfects++;
            served++;
            serveT = 0;
            sound(Sfx.BELL);
            if (perfect) {
                sound(Sfx.PERFECT);
                burst(g.x, 200, 18, B_HEART, Color.rgb(244, 143, 177));
                pop(g.x, 120, "太棒了！", Color.rgb(255, 213, 79), 66);
            } else {
                sound(Sfx.GOOD);
                burst(g.x, 200, 6, B_HEART, Color.rgb(244, 143, 177));
                pop(g.x, 120, acc >= 0.5f ? "谢谢！" : "好吃！", Color.WHITE, 56);
            }
            save();
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == S_SHOP) { showCard(C_DAY); sound(Sfx.CLICK); return false; }
            if (card != C_NONE) { save(); return true; }
            card = C_PAUSE; cardT = 0;
            if (music != null) music.pause();
            sound(Sfx.CLICK);
            save();
            return false;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private static int dirOf(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: return 3;
            }
            return -1;
        }

        boolean keyDown(int k, int repeat) {
            int d = dirOf(k);
            boolean ok = isOk(k);
            if (!ok && d < 0) return false;
            if (repeat > 0) return true;
            idleT = 0;
            if (card != C_NONE) return cardKey(d, ok);
            if (state == S_SHOP) return shopKey(d, ok);
            if (state != S_SERVE) return true;
            if (d == 0 && row == 1) { col = nearest(0, btnX(1, col)); row = 0; sound(Sfx.MOVE); return true; }
            if (d == 2 && row == 0) { col = nearest(1, btnX(0, col)); row = 1; sound(Sfx.MOVE); return true; }
            if (d == 1 && col < rowLen(row) - 1) { col++; sound(Sfx.MOVE); return true; }
            if (d == 3 && col > 0) { col--; sound(Sfx.MOVE); return true; }
            if (ok) press(btn(row, col));
            return true;
        }

        private int nearest(int r, float x) {
            int best = 0; float bd = 1e9f;
            for (int c = 0; c < rowLen(r); c++) { float dd = Math.abs(btnX(r, c) - x); if (dd < bd) { bd = dd; best = c; } }
            return best;
        }

        private boolean cardKey(int d, boolean ok) {
            if (d == 0) { musicOn = !musicOn; settings.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); if (!musicOn && music != null) music.pause(); return true; }
            if (d == 2) { soundOn = !soundOn; settings.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true; }
            if (!ok || cardT < 0.3f) return true;
            sound(Sfx.CLICK);
            if (musicOn && music != null) { if (musicStarted) music.resume(); else { music.restart(); musicStarted = true; } }
            switch (card) {
                case C_TITLE: showCard(C_DAY); break;
                case C_DAY: startDay(); break;
                case C_PAUSE: card = C_NONE; state = S_SERVE; lastFrame = 0; break;
                case C_END: openShop(); break;
            }
            return true;
        }

        private void press(int id) {
            Guest g = guest;
            if (g.phase != G_WAIT) { if (id != BELL) sound(Sfx.CLICK); return; }
            if (id == BELL) { serve(); return; }
            if (id == UNDO) { undo(); return; }
            if (baby && !validNext(id)) { rejectId = id; rejectT = 0; sound(Sfx.NO); return; }   // 宝宝模式：放错了不放上去
            if (id <= BUN_T) {
                if (ns >= stack.length) { rejectId = id; rejectT = 0; sound(Sfx.NO); return; }
                stack[ns] = id; stackDrop[ns] = 0; ns++;
                history[nh++ % history.length] = 0;
                sound(Sfx.DROP);
            } else if (id == CONE) {
                if (cone) { rejectId = id; rejectT = 0; sound(Sfx.NO); return; }
                cone = true; coneDrop = 0;
                history[nh++ % history.length] = 1;
                sound(Sfx.DROP);
            } else if (id >= VANILLA && id <= CHOCO) {
                if (!cone || nsc >= scoops.length) { rejectId = id; rejectT = 0; sound(Sfx.NO); return; }   // 先拿甜筒
                scoops[nsc] = id; scoopDrop[nsc] = 0; nsc++;
                history[nh++ % history.length] = 2;
                sound(Sfx.SCOOP);
            } else {
                if (drink == id) { rejectId = id; rejectT = 0; sound(Sfx.NO); return; }
                drink = id; pourT = 0;
                history[nh++ % history.length] = 3;
                sound(Sfx.POUR);
            }
        }

        private void undo() {
            if (nh <= 0) { rejectId = UNDO; rejectT = 0; sound(Sfx.NO); return; }
            int h = history[--nh % history.length];
            if (h == 0 && ns > 0) ns--;
            else if (h == 1) { if (nsc > 0) { nsc = 0; } cone = false; }
            else if (h == 2 && nsc > 0) nsc--;
            else if (h == 3) drink = -1;
            sound(Sfx.UNDO);
        }

        // ---- 商店

        private int shopLen(int r) { return r == 0 ? 6 : r == 1 ? 3 : r == 2 ? 6 : 1; }

        private int shopCost(int r, int c) {
            float k = baby ? 0.7f : 1f;
            if (r == 0) return Math.round(RECIPE_COST[c] * k);
            if (r == 1) return Math.round(RECIPE_COST[6 + c] * k);
            if (r == 2) return Math.round(DECOR_COST[c] * k);
            return 0;
        }

        private boolean shopOwned(int r, int c) {
            if (r == 0) return has(c);
            if (r == 1) return has(6 + c);
            if (r == 2) return (decor & (1 << c)) != 0;
            return false;
        }

        /** 前置条件：草莓 / 巧克力球要先有冰淇淋，粉色 / 绿色饮料要先有橙汁。 */
        private boolean shopReady(int r, int c) {
            if (r == 0 && (c == U_STRAW || c == U_CHOCO)) return hasIce();
            if (r == 1 && c > 0) return hasDrink();
            return true;
        }

        private void openShop() {
            day++; served = 0;   // 今天结束了，买完东西开始新的一天
            save();
            state = S_SHOP; card = C_NONE; shopT = 0;
            shopRow = 3; shopCol = 0;
            for (int r = 0; r < 3 && shopRow == 3; r++)
                for (int c = 0; c < shopLen(r); c++)
                    if (!shopOwned(r, c) && shopReady(r, c) && coins >= shopCost(r, c)) { shopRow = r; shopCol = c; break; }
            sound(Sfx.OPEN);
        }

        private boolean shopKey(int d, boolean ok) {
            if (d == 0 && shopRow > 0) { shopRow--; shopCol = Math.min(shopCol, shopLen(shopRow) - 1); sound(Sfx.MOVE); return true; }
            if (d == 2 && shopRow < 3) { shopRow++; shopCol = Math.min(shopCol, shopLen(shopRow) - 1); sound(Sfx.MOVE); return true; }
            if (d == 1 && shopCol < shopLen(shopRow) - 1) { shopCol++; sound(Sfx.MOVE); return true; }
            if (d == 3 && shopCol > 0) { shopCol--; sound(Sfx.MOVE); return true; }
            if (!ok) return true;
            if (shopRow == 3) { showCard(C_DAY); sound(Sfx.CLICK); return true; }
            int cost = shopCost(shopRow, shopCol);
            if (shopOwned(shopRow, shopCol) || !shopReady(shopRow, shopCol) || coins < cost) { shake = 0; sound(Sfx.NO); return true; }
            coins -= cost; coinPulse = 1;
            if (shopRow == 0) unlocks |= 1 << shopCol;
            else if (shopRow == 1) unlocks |= 1 << (6 + shopCol);
            else decor |= 1 << shopCol;
            if (shopRow == 0 && shopCol == U_ICE) { /* 冰淇淋同时带来甜筒和香草球 */ }
            buildRows();
            sound(Sfx.BUY);
            burst(shopTileX(shopRow, shopCol), shopTileY(shopRow), 20, B_STAR, Color.rgb(255, 213, 79));
            save();
            return true;
        }

        private float shopTileX(int r, int c) { return W / 2 + (c - (shopLen(r) - 1) / 2f) * 150; }
        private float shopTileY(int r) { return r == 0 ? 270 : r == 1 ? 440 : r == 2 ? 610 : 765; }

        // ------------------------------------------------------------ 帧循环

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
            shopT = Math.min(1, shopT + dt / 0.38f);
            coinPulse = Math.max(0, coinPulse - dt * 3);
            rejectT += dt; shake += dt; serveT += dt; pourT += dt; coneDrop += dt;
            for (int i = 0; i < ns; i++) {
                float before = stackDrop[i];
                stackDrop[i] += dt;
                if (before < 0.42f && stackDrop[i] >= 0.42f) stackSqV -= 2.2f;   // 落到汉堡上：整摞压一下再弹回
            }
            for (int i = 0; i < nsc; i++) scoopDrop[i] += dt;
            stackSqV += (-220 * stackSq - 12 * stackSqV) * dt;
            stackSq += stackSqV * dt;
            float target = coins - coinsInFlight;
            shownCoins += (target - shownCoins) * Math.min(1, dt * 10);
            if (Math.abs(target - shownCoins) < 0.5f) shownCoins = target;
            updateBits(dt);
            updateCoins(dt);
            // 选择光圈插值滑动
            float k = Math.min(1, dt * 14);
            ringX += (btnX(row, Math.min(col, rowLen(row) - 1)) - ringX) * k;
            ringY += ((row == 0 ? ROW0 : ROW1) - ringY) * k;
            for (int r = 0; r < 2; r++) for (int c = 0; c < rowLen(r); c++) {
                int id = btn(r, c);
                float tgt = (r == row && c == col && state == S_SERVE) ? 1.18f : 1f;
                btnScale[id] += (tgt - btnScale[id]) * Math.min(1, dt * 12);
            }
            if (card != C_NONE || state != S_SERVE) return;
            idleT += dt;
            if (guest.on) updateGuest(guest, dt);
            else if (endDayAfter > 0) { endDayAfter -= dt; if (endDayAfter <= 0) endDay(); }
            if (leaving.on) updateGuest(leaving, dt);
        }

        private void updateGuest(Guest g, float dt) {
            g.t += dt;
            switch (g.phase) {
                case G_IN: {
                    float e = easeOutCubic(Math.min(1, g.t / 1.3f));
                    g.x = 1800 + (520 - 1800) * e;
                    if (g.t >= 1.3f) { g.phase = G_WAIT; g.t = 0; }
                    break;
                }
                case G_WAIT: {
                    int parts = g.order.nb + g.order.ns + (g.order.drink >= 0 ? 1 : 0);
                    float span = baby ? 160 : 70 + parts * 10;   // 很有耐心
                    g.patience = Math.max(0, g.patience - dt / span);
                    break;
                }
                case G_REACT:
                    if (g.t >= 1.4f) {
                        // 走掉的客人交给 leaving，下一位进来
                        copyGuest(g, leaving);
                        leaving.phase = G_OUT; leaving.t = 0;
                        clearTray();
                        if (served >= guestsToday()) { g.on = false; endDayAfter = 1.2f; }
                        else spawnGuest();
                    }
                    break;
                case G_OUT: {
                    float e = easeInCubic(Math.min(1, g.t / 1.1f));
                    g.x = 520 + (-300 - 520) * e;
                    if (g.t >= 1.1f) g.on = false;
                    break;
                }
            }
        }

        private float endDayAfter;

        private void copyGuest(Guest a, Guest b) {
            b.on = true; b.face = a.face; b.shirt = a.shirt; b.x = a.x; b.acc = a.acc; b.patience = a.patience; b.bob = a.bob;
            b.order.nb = a.order.nb; System.arraycopy(a.order.burger, 0, b.order.burger, 0, a.order.nb);
            b.order.ns = a.order.ns; System.arraycopy(a.order.scoops, 0, b.order.scoops, 0, a.order.ns);
            b.order.ice = a.order.ice; b.order.drink = a.order.drink;
        }

        private void endDay() {
            newBest = dayCoins > best;
            if (newBest) best = dayCoins;
            showCard(C_END);
            sound(Sfx.DAY);
            save();
        }

        private int dayStars() {
            int n = guestsToday();
            float r = perfects / (float) Math.max(1, n);
            return r >= 0.8f ? 3 : r >= 0.5f ? 2 : 1;
        }

        // ------------------------------------------------------------ 粒子 / 飘字 / 金币

        private Bit bit(int type, float x, float y, int color) {
            for (Bit b : bits) {
                if (b.on) continue;
                b.on = true; b.type = type; b.x = x; b.y = y; b.color = color; b.vx = b.vy = 0;
                b.max = b.life = 0.7f + random.nextFloat() * 0.4f;
                return b;
            }
            return null;
        }

        private void burst(float x, float y, int n, int type, int color) {
            for (int i = 0; i < n; i++) {
                Bit b = bit(type, x, y, color);
                if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 180 + random.nextFloat() * 360;
                b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
            }
        }

        private void updateBits(float dt) {
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt;
                if (b.life <= 0) { b.on = false; continue; }
                if (b.type == B_HEART) { b.vx *= (float) Math.exp(-2 * dt); b.vy = b.vy * (float) Math.exp(-2 * dt) - 60 * dt; }
                else { b.vy += 700 * dt; b.vx *= (float) Math.exp(-1.5f * dt); }
                b.x += b.vx * dt; b.y += b.vy * dt;
            }
            for (Pop p : pops) if (p.on) { p.age += dt; if (p.age >= p.life) p.on = false; }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop best = pops[0];
            for (Pop p : pops) { if (!p.on) { best = p; break; } if (p.age > best.age) best = p; }
            best.on = true; best.x = x; best.y = y; best.s = s; best.color = color; best.size = size; best.age = 0; best.life = 1.1f;
        }

        private void coinFly(float x, float y, float delay, int value) {
            for (Coin c : coinsFly) {
                if (c.on) continue;
                c.on = true; c.x0 = x; c.y0 = y; c.t = 0; c.delay = delay; c.value = value;
                return;
            }
            coinsInFlight -= value;
        }

        private void updateCoins(float dt) {
            for (Coin c : coinsFly) {
                if (!c.on) continue;
                c.t += dt;
                if (c.t >= c.delay + 0.65f) { c.on = false; coinsInFlight -= c.value; coinPulse = 1; sound(Sfx.COIN); }
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            if (t < 1 / 2.75f) return 7.5625f * t * t;
            if (t < 2 / 2.75f) { t -= 1.5f / 2.75f; return 7.5625f * t * t + 0.75f; }
            if (t < 2.5f / 2.75f) { t -= 2.25f / 2.75f; return 7.5625f * t * t + 0.9375f; }
            t -= 2.625f / 2.75f; return 7.5625f * t * t + 0.984375f;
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
            drawRoom(c, w, h);
            if (leaving.on) drawGuest(c, leaving);
            if (guest.on && state == S_SERVE) drawGuest(c, guest);
            drawCounter(c, w);
            if (state == S_SERVE) {
                drawTray(c);
                drawButtons(c);
            }
            drawBits(c);
            drawCoins(c);
            drawPops(c);
            drawHud(c);
            if (state == S_SHOP) drawShop(c, w, h);
            if (card != C_NONE) drawCard(c, w, h);
        }

        private void drawRoom(Canvas c, int w, int h) {
            if (shaderH != h) {
                wallShader = new LinearGradient(0, 0, 0, Y(COUNTER), Color.rgb(255, 236, 210), Color.rgb(255, 214, 186), Shader.TileMode.CLAMP);
                floorShader = new LinearGradient(0, Y(COUNTER), 0, h, Color.rgb(255, 248, 240), Color.rgb(240, 225, 210), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(wallShader);
            c.drawRect(0, 0, w, Y(COUNTER), paint);
            paint.setShader(null);
            // 墙上的竖条纹
            paint.setColor(Color.argb(35, 255, 138, 101));
            for (float x = -40; x < W + 40; x += 110) c.drawRect(X(x), 0, X(x + 50), Y(COUNTER), paint);
            // 装饰
            for (int i = 0; i < 6; i++) if ((decor & (1 << i)) != 0) {
                float[] p = decorPos(i);
                c.save(); c.translate(X(p[0]), Y(p[1])); c.scale(s, s);
                drawDecor(c, i);
                c.restore();
            }
            // 厨房地面（格子）
            paint.setColor(Color.WHITE);
            paint.setShader(floorShader);
            c.drawRect(0, Y(COUNTER), w, h, paint);
            paint.setShader(null);
        }

        private float[] decorPos(int i) {
            switch (i) {
                case 0: return new float[]{1360, COUNTER - 6};   // 柜台上的花瓶
                case 1: return new float[]{800, 30};             // 彩旗
                case 2: return new float[]{1180, 150};           // 挂画
                case 3: return new float[]{1530, COUNTER};       // 大盆栽
                case 4: return new float[]{800, 8};              // 小吊灯
                default: return new float[]{180, 160};           // 窗户
            }
        }

        private void drawDecor(Canvas c, int i) {
            switch (i) {
                case 0: {   // 花瓶
                    int[] cols = {Color.rgb(244, 143, 177), Color.rgb(255, 241, 118), Color.rgb(206, 147, 216)};
                    paint.setColor(Color.rgb(85, 139, 47)); paint.setStrokeWidth(4);
                    for (int k = -1; k <= 1; k++) c.drawLine(0, -40, k * 26, -100 - (k == 0 ? 16 : 0), paint);
                    for (int k = -1; k <= 1; k++) {
                        float fx = k * 26, fy = -100 - (k == 0 ? 16 : 0) + (float) Math.sin(time * 1.5f + k) * 2;
                        paint.setColor(cols[k + 1]);
                        for (int p = 0; p < 5; p++) { double a = p * Math.PI * 2 / 5; c.drawCircle(fx + (float) Math.cos(a) * 11, fy + (float) Math.sin(a) * 11, 10, paint); }
                        paint.setColor(Color.rgb(255, 193, 7)); c.drawCircle(fx, fy, 6, paint);
                    }
                    paint.setColor(Color.rgb(100, 181, 246));
                    rect.set(-30, -50, 30, 0); c.drawRoundRect(rect, 16, 16, paint);
                    break;
                }
                case 1: {   // 一串三角彩旗
                    int[] cols = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
                    paint.setColor(Color.argb(150, 120, 90, 70)); paint.setStrokeWidth(3);
                    paint.setStyle(Paint.Style.STROKE);
                    path.reset(); path.moveTo(-760, 0); path.quadTo(-380, 60, 0, 0); path.quadTo(380, 60, 760, 0); c.drawPath(path, paint);
                    paint.setStyle(Paint.Style.FILL);
                    for (int k = 0; k < 16; k++) {
                        float t = k / 15f, fx = -720 + t * 1440, seg = ((fx + 760) / 760) % 1;
                        float fy = 4 * 30 * seg * (1 - seg);
                        float sw = (float) Math.sin(time * 2 + k) * 4;
                        paint.setColor(cols[k % 5]);
                        path.reset(); path.moveTo(fx - 22, fy); path.lineTo(fx + 22, fy); path.lineTo(fx + sw, fy + 50); path.close(); c.drawPath(path, paint);
                    }
                    break;
                }
                case 2: {   // 挂画：一杯奶昔
                    paint.setColor(Color.rgb(161, 136, 127));
                    rect.set(-90, -80, 90, 80); c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(Color.rgb(255, 249, 196));
                    rect.set(-76, -66, 76, 66); c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(248, 187, 208));
                    path.reset(); path.moveTo(-30, -20); path.lineTo(30, -20); path.lineTo(20, 50); path.lineTo(-20, 50); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.WHITE); c.drawCircle(-12, -26, 16, paint); c.drawCircle(12, -28, 18, paint);
                    paint.setColor(Color.rgb(229, 57, 53)); c.drawCircle(4, -48, 9, paint);
                    break;
                }
                case 3: {   // 大盆栽（立在地上）
                    paint.setColor(Color.rgb(102, 187, 106));
                    for (int k = -2; k <= 2; k++) {
                        c.save(); c.rotate(k * 20 + (float) Math.sin(time * 1.2f + k) * 3, 0, -60);
                        rect.set(-20, -230, 20, -60); c.drawOval(rect, paint);
                        c.restore();
                    }
                    paint.setColor(Color.rgb(255, 255, 255));
                    path.reset(); path.moveTo(-55, -70); path.lineTo(55, -70); path.lineTo(42, 20); path.lineTo(-42, 20); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(255, 138, 101)); rect.set(-55, -50, 55, -36); c.drawRect(rect, paint);
                    break;
                }
                case 4: {   // 三盏小吊灯
                    for (int k = -1; k <= 1; k++) {
                        float lx = k * 420, sw = (float) Math.sin(time * 1.1f + k) * 3;
                        c.save(); c.rotate(sw, lx, 0);
                        paint.setColor(Color.rgb(120, 100, 90)); paint.setStrokeWidth(3);
                        c.drawLine(lx, 0, lx, 70, paint);
                        paint.setColor(Color.argb(70, 255, 241, 118)); c.drawCircle(lx, 96, 60, paint);
                        paint.setColor(Color.rgb(255, 202, 40));
                        rect.set(lx - 40, 66, lx + 40, 106); c.drawArc(rect, 180, 180, true, paint);
                        paint.setColor(Color.rgb(255, 249, 196)); c.drawCircle(lx, 90, 10, paint);
                        c.restore();
                    }
                    break;
                }
                default: {   // 窗户：外面有小树和云
                    paint.setColor(Color.WHITE);
                    rect.set(-120, -100, 120, 100); c.drawRoundRect(rect, 16, 16, paint);
                    paint.setColor(Color.rgb(144, 202, 249));
                    rect.set(-104, -84, 104, 84); c.drawRect(rect, paint);
                    paint.setColor(Color.WHITE);
                    float cx = -60 + (time * 10) % 140;
                    c.drawCircle(cx, -40, 16, paint); c.drawCircle(cx + 20, -48, 20, paint); c.drawCircle(cx + 40, -40, 15, paint);
                    paint.setColor(Color.rgb(102, 187, 106));
                    c.drawCircle(50, 50, 40, paint);
                    paint.setColor(Color.rgb(141, 110, 99)); c.drawRect(44, 70, 56, 84, paint);
                    paint.setColor(Color.WHITE);
                    c.drawRect(-4, -84, 4, 84, paint); c.drawRect(-104, -4, 104, 4, paint);
                    break;
                }
            }
        }

        private void drawCounter(Canvas c, int w) {
            paint.setColor(Color.rgb(188, 125, 82));
            c.drawRect(0, Y(COUNTER), w, Y(COUNTER + 95), paint);
            paint.setColor(Color.rgb(215, 155, 105));
            c.drawRect(0, Y(COUNTER - 12), w, Y(COUNTER + 12), paint);
            paint.setColor(Color.argb(50, 0, 0, 0));
            for (float x = 0; x < W; x += 160) c.drawRect(X(x), Y(COUNTER + 14), X(x + 4), Y(COUNTER + 95), paint);
            if ((decor & 1) != 0) {   // 花瓶要画在柜台上面
                float[] p = decorPos(0);
                c.save(); c.translate(X(p[0]), Y(p[1])); c.scale(s, s); drawDecor(c, 0); c.restore();
            }
        }

        private void drawGuest(Canvas c, Guest g) {
            float walking = (g.phase == G_IN || g.phase == G_OUT) ? (float) Math.abs(Math.sin(g.t * 9)) * 16 : 0;
            float hop = g.phase == G_REACT && g.acc > 0.999f ? (float) Math.abs(Math.sin(g.t * 8)) * 34 * Math.max(0, 1 - g.t / 1.4f) : 0;
            float breath = (float) Math.sin(time * 2 + g.bob) * 3;
            float y = COUNTER - walking - hop + breath;
            // 身体（衣服）在柜台后面
            paint.setColor(SHIRT[g.shirt]);
            rect.set(X(g.x - 85), Y(y - 90), X(g.x + 85), Y(y + 120)); c.drawRoundRect(rect, 60 * s, 60 * s, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(g.x - 30), Y(y - 90), X(g.x + 30), Y(y - 50)); c.drawArc(rect, 0, 180, true, paint);
            // 头
            float tilt = g.phase == G_WAIT ? (float) Math.sin(time * 1.5f + g.bob) * 4 : 0;
            c.save();
            c.rotate(tilt, X(g.x), Y(y - 90));
            text.setTextSize(175 * s); text.setColor(Color.WHITE);
            c.drawText(GUESTS[g.face], X(g.x), Y(y - 105), text);
            c.restore();
            if (g.phase == G_WAIT && g.patience <= 0.01f) {   // 等太久：打个小盹，不会走
                float zb = (float) Math.sin(time * 2) * 6;
                text.setTextSize(48 * s); text.setColor(Color.rgb(121, 134, 203));
                c.drawText("z", X(g.x + 80), Y(y - 220 + zb), text);
                c.drawText("Z", X(g.x + 110), Y(y - 260 + zb), text);
            }
            if (g.phase == G_WAIT || (g.phase == G_IN && g.t > 0.9f)) drawBubble(c, g);
        }

        private void drawBubble(Canvas c, Guest g) {
            Order o = g.order;
            float appear = g.phase == G_IN ? easeOutBack(Math.min(1, (g.t - 0.9f) / 0.4f)) : 1;
            int parts = (o.nb > 0 ? 1 : 0) + (o.ice ? 1 : 0) + (o.drink >= 0 ? 1 : 0);
            float bw = 150 + parts * 170, bx = g.x + 130, by = 70, bh = 240;
            c.save();
            c.scale(appear, appear, X(bx), Y(by + bh));
            paint.setColor(Color.WHITE);
            rect.set(X(bx), Y(by), X(bx + bw), Y(by + bh)); c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            path.reset(); path.moveTo(X(bx + 10), Y(by + bh - 70)); path.lineTo(X(bx - 40), Y(by + bh + 10)); path.lineTo(X(bx + 70), Y(by + bh - 20)); path.close();
            c.drawPath(path, paint);
            float x = bx + 120;
            if (o.nb > 0) { drawBurger(c, x, by + 200, 0.62f, o.burger, o.nb, null, false); x += 170; }
            if (o.ice) { drawIce(c, x, by + 220, 0.55f, true, o.scoops, o.ns, null, 9); x += 170; }
            if (o.drink >= 0) { drawCup(c, x, by + 215, 0.6f, o.drink, 1); }
            // 耐心条：心 + 进度
            float px = bx + 30, py = by + bh - 18, pw = bw - 60;
            paint.setColor(Color.rgb(240, 240, 240));
            rect.set(X(px), Y(py - 9), X(px + pw), Y(py + 9)); c.drawRoundRect(rect, 9 * s, 9 * s, paint);
            paint.setColor(g.patience > 0.4f ? Color.rgb(244, 143, 177) : Color.rgb(255, 204, 128));
            rect.set(X(px), Y(py - 9), X(px + pw * Math.max(0.04f, g.patience)), Y(py + 9)); c.drawRoundRect(rect, 9 * s, 9 * s, paint);
            c.restore();
        }

        // ---- 食物

        private void drawLayer(Canvas c, int id, float w) {
            float hw = w / 2;
            switch (id) {
                case BUN_B:
                    paint.setColor(Color.rgb(224, 160, 96));
                    rect.set(-hw, -34, hw, 0); c.drawRoundRect(rect, 16, 16, paint);
                    paint.setColor(Color.rgb(240, 190, 120));
                    rect.set(-hw + 6, -34, hw - 6, -22); c.drawRoundRect(rect, 6, 6, paint);
                    break;
                case PATTY:
                    paint.setColor(Color.rgb(109, 76, 65));
                    rect.set(-hw - 6, -30, hw + 6, 0); c.drawRoundRect(rect, 15, 15, paint);
                    paint.setColor(Color.rgb(78, 52, 46));
                    for (int k = -2; k <= 2; k++) c.drawRect(k * hw / 3 - 3, -22, k * hw / 3 + 3, -8, paint);
                    break;
                case CHEESE:
                    paint.setColor(Color.rgb(255, 202, 40));
                    rect.set(-hw - 4, -12, hw + 4, 0); c.drawRect(rect, paint);
                    path.reset(); path.moveTo(-hw * 0.6f, 0); path.lineTo(-hw * 0.4f, 0); path.lineTo(-hw * 0.5f, 18); path.close(); c.drawPath(path, paint);
                    path.reset(); path.moveTo(hw * 0.3f, 0); path.lineTo(hw * 0.55f, 0); path.lineTo(hw * 0.42f, 22); path.close(); c.drawPath(path, paint);
                    break;
                case LETTUCE:
                    paint.setColor(Color.rgb(124, 179, 66));
                    for (float x = -hw - 6; x <= hw + 6; x += 22) c.drawCircle(x, -8, 12, paint);
                    break;
                case TOMATO:
                    paint.setColor(Color.rgb(229, 57, 53));
                    rect.set(-hw + 4, -14, -4, 0); c.drawRoundRect(rect, 7, 7, paint);
                    rect.set(4, -14, hw - 4, 0); c.drawRoundRect(rect, 7, 7, paint);
                    paint.setColor(Color.rgb(255, 138, 128));
                    c.drawCircle(-hw / 2, -7, 3, paint); c.drawCircle(hw / 2, -7, 3, paint);
                    break;
                default:   // 上层面包：圆顶 + 芝麻
                    paint.setColor(Color.rgb(224, 160, 96));
                    rect.set(-hw, -54 * 2, hw, 0); c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.rgb(240, 190, 120));
                    rect.set(-hw * 0.7f, -96, -hw * 0.1f, -70); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(255, 248, 225));
                    for (int k = 0; k < 6; k++) {
                        float sx = (k - 2.5f) * hw / 3.4f, sy = -30 - 18 * (float) Math.cos(sx / hw * 1.4f);
                        rect.set(sx - 4, sy - 7, sx + 4, sy + 1); c.drawOval(rect, paint);
                    }
                    break;
            }
        }

        /** 汉堡：从下往上叠。drops != null 时每层带掉落动画。 */
        private void drawBurger(Canvas c, float x, float y, float k, int[] layers, int n, float[] drops, boolean live) {
            c.save();
            c.translate(X(x), Y(y));
            float sx = live ? 1 + stackSq : 1, sy = live ? 1 - stackSq : 1;
            c.scale(s * k * sx, s * k * sy);
            if (!live) {   // 小盘子
                paint.setColor(Color.rgb(236, 239, 241));
                rect.set(-140, -10, 140, 18); c.drawOval(rect, paint);
            }
            float yy = 0;
            for (int i = 0; i < n; i++) {
                int id = layers[i];
                float off = 0;
                if (drops != null) {
                    float t = Math.min(1, drops[i] / 0.42f);
                    off = -340 * (1 - easeOutBounce(t));
                }
                c.save();
                c.translate(0, yy + off);
                drawLayer(c, id, 200);
                c.restore();
                yy -= LAYER_H[id];
            }
            c.restore();
        }

        private int scoopColor(int id) {
            return id == VANILLA ? Color.rgb(255, 248, 225) : id == STRAWB ? Color.rgb(248, 187, 208) : Color.rgb(141, 110, 99);
        }

        private void drawIce(Canvas c, float x, float y, float k, boolean hasCone, int[] sc, int n, float[] drops, float coneT) {
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k, s * k);
            if (hasCone) {
                float off = coneT < 0.4f ? -200 * (1 - easeOutBounce(coneT / 0.4f)) : 0;
                c.save(); c.translate(0, off);
                paint.setColor(Color.rgb(230, 170, 100));
                path.reset(); path.moveTo(-50, -130); path.lineTo(50, -130); path.lineTo(0, 0); path.close(); c.drawPath(path, paint);
                paint.setColor(Color.argb(90, 150, 90, 40)); paint.setStrokeWidth(4);
                for (int i = 1; i < 4; i++) { c.drawLine(-50 + i * 25, -130, -50 + i * 25 + 30, -60, paint); c.drawLine(50 - i * 25, -130, 50 - i * 25 - 30, -60, paint); }
                c.restore();
            }
            for (int i = 0; i < n; i++) {
                float off = 0;
                if (drops != null) off = -300 * (1 - easeOutBounce(Math.min(1, drops[i] / 0.42f)));
                float cy = -160 - i * 62 + off;
                paint.setColor(scoopColor(sc[i]));
                c.drawCircle(0, cy, 52, paint);
                for (int d = -1; d <= 1; d++) c.drawCircle(d * 30, cy + 34, 16, paint);
                paint.setColor(Color.argb(90, 255, 255, 255)); c.drawCircle(-18, cy - 18, 12, paint);
            }
            if (n > 0 && drops == null) { paint.setColor(Color.rgb(229, 57, 53)); c.drawCircle(0, -160 - (n - 1) * 62 - 56, 13, paint); }
            c.restore();
        }

        private int drinkColor(int id) {
            return id == JUICE_O ? Color.rgb(255, 167, 38) : id == JUICE_P ? Color.rgb(244, 143, 177) : Color.rgb(156, 204, 101);
        }

        private void drawCup(Canvas c, float x, float y, float k, int id, float fill) {
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k, s * k);
            // 吸管
            paint.setColor(Color.rgb(239, 83, 80));
            c.save(); c.rotate(12, 0, -150); rect.set(-7, -230, 7, -60); c.drawRect(rect, paint); c.restore();
            // 杯子
            paint.setColor(Color.argb(200, 236, 239, 241));
            path.reset(); path.moveTo(-60, -160); path.lineTo(60, -160); path.lineTo(46, 0); path.lineTo(-46, 0); path.close(); c.drawPath(path, paint);
            if (id >= 0 && fill > 0) {
                float top = -150 * fill;
                c.save();
                c.clipPath(path);
                paint.setColor(drinkColor(id));
                c.drawRect(-70, top, 70, 4, paint);
                paint.setColor(Color.argb(70, 255, 255, 255));
                c.drawRect(-38, top + 10, -24, -10, paint);
                c.restore();
            }
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5); paint.setColor(Color.argb(160, 255, 255, 255));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawTray(Canvas c) {
            // 上菜：托盘上的东西缓动飞向客人，越飞越小
            float e = serveT < 0.45f ? easeInOutCubic(serveT / 0.45f) : -1;
            boolean flying = e >= 0 && guest.phase == G_REACT;
            float gx = guest.x, gy = 260;
            // 工作台底座
            paint.setColor(Color.argb(40, 0, 0, 0));
            rect.set(X(PLATE_X - 170), Y(TRAY_Y - 6), X(PLATE_X + 170), Y(TRAY_Y + 30)); c.drawOval(rect, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(PLATE_X - 160), Y(TRAY_Y - 14), X(PLATE_X + 160), Y(TRAY_Y + 20)); c.drawOval(rect, paint);
            if (hasIce()) {
                paint.setColor(Color.rgb(176, 190, 197));
                rect.set(X(CONE_X - 60), Y(TRAY_Y - 10), X(CONE_X + 60), Y(TRAY_Y + 24)); c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            }
            if (hasDrink()) {
                paint.setColor(Color.rgb(176, 190, 197));
                rect.set(X(CUP_X - 70), Y(TRAY_Y - 8), X(CUP_X + 70), Y(TRAY_Y + 20)); c.drawOval(rect, paint);
            }
            if (guest.phase == G_REACT && serveT >= 0.45f) return;   // 已经端走了
            float k = flying ? 1 - 0.75f * e : 1;
            float bx = PLATE_X, by = TRAY_Y + 4;
            if (flying) { bx += (gx - bx) * e; by += (gy - by) * e - 120 * (float) Math.sin(Math.PI * e); }
            if (ns > 0) drawBurger(c, bx, by, k, stack, ns, stackDrop, !flying);
            if (cone || nsc > 0) {
                float ix = CONE_X, iy = TRAY_Y + 4;
                if (flying) { ix += (gx - ix) * e; iy += (gy - iy) * e - 120 * (float) Math.sin(Math.PI * e); }
                drawIce(c, ix, iy, k * 0.9f, cone, scoops, nsc, scoopDrop, coneDrop);
            }
            if (drink >= 0) {
                float cx = CUP_X, cy = TRAY_Y + 4;
                if (flying) { cx += (gx - cx) * e; cy += (gy - cy) * e - 120 * (float) Math.sin(Math.PI * e); }
                float fill = easeOutCubic(Math.min(1, pourT / 0.6f));
                drawCup(c, cx, cy, k * 0.95f, drink, fill);
                if (pourT < 0.6f && !flying) {   // 倒饮料的水流
                    paint.setColor(drinkColor(drink));
                    rect.set(X(CUP_X - 8), Y(TRAY_Y - 300), X(CUP_X + 8), Y(TRAY_Y - 150 * fill * 0.95f));
                    c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                }
            }
        }

        private void drawButtons(Canvas c) {
            float shk = shake < 0.35f ? (float) Math.sin(shake * 50) * 10 * (1 - shake / 0.35f) : 0;
            // 底板
            for (int r = 0; r < 2; r++) {
                int n = rowLen(r);
                float y = r == 0 ? ROW0 : ROW1, half = (n - 1) / 2f * GAP + 70;
                paint.setColor(Color.argb(60, 121, 85, 72));
                rect.set(X(W / 2 - half), Y(y - 60), X(W / 2 + half), Y(y + 60)); c.drawRoundRect(rect, 60 * s, 60 * s, paint);
            }
            paint.setColor(Color.argb(210, 255, 241, 118));
            c.drawCircle(X(ringX), Y(ringY), 66 * s, paint);
            boolean showHint = guest.phase == G_WAIT && (baby || idleT > 5);
            for (int r = 0; r < 2; r++) for (int col2 = 0; col2 < rowLen(r); col2++) {
                int id = btn(r, col2);
                float x = btnX(r, col2), y = r == 0 ? ROW0 : ROW1;
                float rj = (rejectId == id && rejectT < 0.4f) ? (float) Math.sin(rejectT * 50) * 10 * (1 - rejectT / 0.4f) : 0;
                if (id == BELL) rj += shk;
                float k = btnScale[id];
                c.save();
                c.translate(X(x + rj), Y(y));
                c.scale(k, k);
                if (showHint && validNext(id)) {   // 下一步该按的：一圈柔光
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 5);
                    paint.setColor(Color.argb((int) (90 + 90 * g), 129, 199, 132));
                    c.drawCircle(0, 0, (62 + 6 * g) * s, paint);
                }
                paint.setColor(id == BELL ? Color.rgb(255, 213, 79) : Color.WHITE);
                c.drawCircle(0, 0, 52 * s, paint);
                drawIcon(c, id);
                c.restore();
            }
        }

        /** 按钮上的图标：在按钮中心（已平移、已缩放成选中大小）画，单位是像素。 */
        private void drawIcon(Canvas c, int id) {
            if (id == UNDO || id == BELL) {
                text.setTextSize(52 * s); text.setColor(Color.WHITE);
                c.drawText(id == UNDO ? "↩️" : "🔔", 0, 18 * s, text);
                return;
            }
            float saveOx = ox, saveOy = oy;
            ox = 0; oy = 0;   // 让 X()/Y() 以按钮中心为原点
            if (id <= BUN_T) {
                c.save(); c.translate(0, (id == BUN_T ? 22 : 10) * s); c.scale(s * 0.42f, s * 0.42f); drawLayer(c, id, 200); c.restore();
            } else if (id == CONE) {
                drawIce(c, 0, 38, 0.36f, true, scoops, 0, null, 9);
            } else if (id <= CHOCO) {
                paint.setColor(scoopColor(id));
                c.drawCircle(0, 0, 30 * s, paint);
                for (int d = -1; d <= 1; d++) c.drawCircle(d * 17 * s, 18 * s, 9 * s, paint);
                paint.setColor(Color.argb(90, 255, 255, 255)); c.drawCircle(-10 * s, -10 * s, 7 * s, paint);
            } else {
                drawCup(c, 0, 34, 0.38f, id, 1);
            }
            ox = saveOx; oy = saveOy;
        }

        private void drawBits(Canvas c) {
            for (Bit b : bits) {
                if (!b.on) continue;
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.6f));
                if (b.type == B_DOT) {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 7 * s, paint);
                } else {
                    text.setTextSize((b.type == B_STAR ? 32 : 40) * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText(b.type == B_STAR ? "★" : "♥", X(b.x), Y(b.y) + 12 * s, text);
                }
            }
        }

        private void drawCoins(Canvas c) {
            for (Coin f : coinsFly) {
                if (!f.on || f.t < f.delay) continue;
                float t = Math.min(1, (f.t - f.delay) / 0.65f), e = easeInOutCubic(t);
                float x = f.x0 + (80 - f.x0) * e, y = f.y0 + (52 - f.y0) * e - 140 * (float) Math.sin(Math.PI * e);
                drawCoin(c, x, y, 22 * (1 - 0.3f * e));
            }
        }

        private void drawCoin(Canvas c, float x, float y, float r) {
            paint.setColor(Color.rgb(255, 160, 0));
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(x), Y(y), r * 0.78f * s, paint);
            paint.setColor(Color.rgb(255, 160, 0));
            rect.set(X(x - r * 0.15f), Y(y - r * 0.45f), X(x + r * 0.15f), Y(y + r * 0.45f));
            c.drawRoundRect(rect, r * 0.1f * s, r * 0.1f * s, paint);
        }

        private void drawPops(Canvas c) {
            for (Pop p : pops) {
                if (!p.on) continue;
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save(); c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.4f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
        }

        private void pillBg(Canvas c, float x, float cy, float pw, float ph) {
            paint.setColor(Color.argb(110, 121, 85, 72));
            rect.set(X(x), Y(cy - ph / 2), X(x + pw), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
        }

        private void drawHud(Canvas c) {
            float cy = 52;
            // 金币：固定宽度，等宽数字靠左
            float k = 1 + 0.08f * (float) Math.sin(coinPulse * Math.PI);
            c.save(); c.scale(k, k, X(160), Y(cy));
            pillBg(c, 30, cy, 260, 70);
            drawCoin(c, 72, cy, 22);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(42 * s); text.setColor(Color.WHITE);
            c.drawText(String.valueOf(Math.round(shownCoins)), X(106), Y(cy + 15), text);
            c.restore();
            // 第几天：固定宽度
            pillBg(c, W - 260, cy, 230, 70);
            text.setTextSize(40 * s); text.setColor(Color.rgb(255, 224, 130));
            c.drawText("☀ 第 " + day + " 天", X(W - 238), Y(cy + 14), text);
            text.setTextAlign(Paint.Align.CENTER);
            // 今天的客人：小圆点
            if (state == S_SERVE) {
                int n = guestsToday();
                for (int i = 0; i < n; i++) {
                    float x = W - 145 + (i - (n - 1) / 2f) * 22, y = cy + 54;
                    paint.setColor(i < served ? Color.rgb(255, 213, 79) : Color.argb(110, 121, 85, 72));
                    c.drawCircle(X(x), Y(y), 8 * s, paint);
                }
            }
            if (baby) {
                pillBg(c, 30, cy + 76, 230, 54);
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(30 * s); text.setColor(Color.rgb(255, 205, 210));
                c.drawText("👶 宝宝模式", X(50), Y(cy + 86), text);
                text.setTextAlign(Paint.Align.CENTER);
            }
        }

        private void drawShop(Canvas c, int w, int h) {
            float t = shopT;
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float shk = shake < 0.35f ? (float) Math.sin(shake * 50) * 10 * (1 - shake / 0.35f) : 0;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(W / 2), Y(480));
            paint.setColor(Color.argb(245, 255, 248, 240));
            rect.set(X(W / 2 - 560), Y(150), X(W / 2 + 560), Y(830)); c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            paint.setColor(Color.rgb(255, 138, 101));
            c.drawCircle(X(W / 2), Y(150), 50 * s, paint);
            text.setTextSize(54 * s); text.setColor(Color.WHITE);
            c.drawText("🏪", X(W / 2), Y(170), text);
            for (int r = 0; r < 3; r++) for (int col2 = 0; col2 < shopLen(r); col2++) {
                float x = shopTileX(r, col2), y = shopTileY(r);
                boolean on = r == shopRow && col2 == shopCol;
                boolean own = shopOwned(r, col2), ready = shopReady(r, col2), afford = coins >= shopCost(r, col2);
                float sk = on ? 1.1f : 1f;
                c.save();
                c.translate(on ? shk : 0, 0);
                c.scale(sk, sk, X(x), Y(y));
                paint.setColor(!ready ? Color.rgb(224, 224, 224) : own ? Color.rgb(220, 237, 200) : Color.WHITE);
                rect.set(X(x - 65), Y(y - 75), X(x + 65), Y(y + 75)); c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                if (on) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7 * s); paint.setColor(Color.rgb(255, 160, 0)); c.drawRoundRect(rect, 26 * s, 26 * s, paint); paint.setStyle(Paint.Style.FILL); }
                c.save();
                float saveOx = ox, saveOy = oy;
                c.translate(X(x), Y(y - 18));
                ox = 0; oy = 0;
                if (r == 2) { float dk = col2 == 1 ? 0.07f : col2 == 4 ? 0.1f : col2 == 3 ? 0.28f : 0.4f; c.translate(0, (col2 == 3 ? 30 : col2 == 0 ? 20 : col2 == 4 ? -30 : 0) * s); c.scale(s * dk, s * dk); drawDecor(c, col2); }
                else if (r == 0 && col2 == U_ICE) drawIce(c, 0, 50, 0.3f, true, new int[]{VANILLA}, 1, null, 9);
                else drawIcon(c, RECIPE_ITEM[r == 0 ? col2 : 6 + col2]);
                ox = saveOx; oy = saveOy;
                c.restore();
                if (!ready) { text.setTextSize(40 * s); text.setColor(Color.WHITE); c.drawText("🔒", X(x), Y(y - 4), text); }
                if (own) { text.setTextSize(36 * s); text.setColor(Color.WHITE); c.drawText("✅", X(x), Y(y + 62), text); }
                else {
                    drawCoin(c, x - 24, y + 48, 14);
                    text.setTextAlign(Paint.Align.LEFT);
                    text.setTextSize(30 * s); text.setColor(afford && ready ? Color.rgb(255, 143, 0) : Color.rgb(176, 176, 176));
                    c.drawText(String.valueOf(shopCost(r, col2)), X(x - 6), Y(y + 59), text);
                    text.setTextAlign(Paint.Align.CENTER);
                }
                c.restore();
            }
            // 开始下一天
            boolean on = shopRow == 3;
            float b = on ? 1.1f + 0.04f * (float) Math.abs(Math.sin(time * 4)) : 1;
            c.save(); c.scale(b, b, X(W / 2), Y(765));
            paint.setColor(Color.rgb(255, 138, 101));
            rect.set(X(W / 2 - 150), Y(730), X(W / 2 + 150), Y(800)); c.drawRoundRect(rect, 35 * s, 35 * s, paint);
            if (on) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7 * s); paint.setColor(Color.rgb(255, 213, 79)); c.drawRoundRect(rect, 35 * s, 35 * s, paint); paint.setStyle(Paint.Style.FILL); }
            text.setTextSize(40 * s); text.setColor(Color.WHITE);
            c.drawText("☀ ▶", X(W / 2), Y(780), text);
            c.restore();
            c.restore();
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cx = X(W / 2), cy = Y(450), cw = 780 * s, ch = 520 * s;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(244, 255, 248, 240));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, 50 * s, 50 * s, paint);
            float top = cy - ch / 2;
            String title;
            switch (card) {
                case C_TITLE: title = "小小餐厅"; break;
                case C_PAUSE: title = "休息一下"; break;
                case C_DAY: title = "第 " + day + " 天"; break;
                default: title = "打烊啦！";
            }
            text.setTextSize(78 * s); text.setColor(Color.rgb(255, 112, 67));
            c.drawText(title, cx, top + 110 * s, text);
            if (card == C_TITLE) {
                String[] row = {"🍔", "🥤", "🍦"};
                for (int i = 0; i < 3; i++) {
                    float bounce = (float) Math.abs(Math.sin(time * 3 + i * 0.7f)) * 14;
                    text.setTextSize(80 * s); text.setColor(Color.WHITE);
                    c.drawText(row[i], cx + (i - 1) * 130 * s, top + 230 * s - bounce * s, text);
                }
            } else if (card == C_DAY) {   // 今天的客人数
                int n = served >= guestsToday() ? guestsToday() : guestsToday() - served;
                for (int i = 0; i < n; i++) {
                    float bounce = (float) Math.abs(Math.sin(time * 3 + i * 0.5f)) * 10;
                    text.setTextSize(52 * s); text.setColor(Color.WHITE);
                    c.drawText(GUESTS[(i * 5 + day) % GUESTS.length], cx + (i - (n - 1) / 2f) * 66 * s, top + 220 * s - bounce * s, text);
                }
            } else if (card == C_END) {
                drawCoin(c, (cx - ox) / s - 70, (top + 190 * s - oy) / s, 30);
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(64 * s); text.setColor(Color.rgb(255, 143, 0));
                c.drawText("+" + dayCoins, cx - 30 * s, top + 212 * s, text);
                text.setTextAlign(Paint.Align.CENTER);
                int st = dayStars();
                for (int i = 0; i < 3; i++) {
                    float kk = easeOutBack(Math.max(0, Math.min(1, (t * 2.6f - 0.6f - i * 0.25f))));
                    text.setTextSize(70 * s * Math.max(0.01f, kk)); text.setColor(i < st ? Color.rgb(255, 193, 7) : Color.rgb(224, 224, 224));
                    c.drawText("★", cx + (i - 1) * 90 * s, top + 300 * s, text);
                }
                if (newBest) { text.setTextSize(34 * s); text.setColor(Color.rgb(255, 112, 67)); c.drawText("🏆 新纪录！", cx, top + 345 * s, text); }
            } else {
                text.setTextSize(30 * s); text.setColor(Color.rgb(120, 100, 90));
                c.drawText("再按 返回 退出", cx, top + 220 * s, text);
            }
            text.setTextSize(34 * s); text.setColor(Color.rgb(120, 100, 90));
            c.drawText("▲ 🎵 " + (musicOn ? "开" : "关") + "　　▼ 🔊 " + (soundOn ? "开" : "关"), cx, top + 395 * s, text);
            float b = 1 + 0.05f * (float) Math.abs(Math.sin(time * 3.5f));
            c.save(); c.scale(b, b, cx, top + 465 * s);
            paint.setColor(Color.rgb(255, 138, 101));
            rect.set(cx - 130 * s, top + 430 * s, cx + 130 * s, top + 500 * s); c.drawRoundRect(rect, 35 * s, 35 * s, paint);
            text.setTextSize(40 * s); text.setColor(Color.WHITE);
            c.drawText(card == C_END ? "🏪 ▶" : "OK ▶", cx, top + 480 * s, text);
            c.restore();
            c.restore();
        }
    }
}
