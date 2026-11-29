package com.jack.tvfarm;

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

import java.util.ArrayList;
import java.util.Random;

/**
 * 开心小农场：左边是 3 × 5 的小菜地（一开始有 6 块），右边是订单板、小商店、鸡舍、牛棚和卖菜小推车。
 * - 方向键移动光标，OK 做当前能做的事：空地 → 选种子种下；干了 → 浇水；熟了 → 收获（蹦出来飞进篮子，还送 1 个金币）。
 * - 作物按真实时间长大（胡萝卜 20 秒，南瓜最慢 90 秒），长到一半会口渴要再浇一次水。离开游戏也会继续长，
 *   长好了就一直等着，不会枯萎也不会丢。鸡下蛋、牛产奶也一样，做好了就等你来收。
 * - 订单板：交够订单要的东西（比如 3 根胡萝卜 + 2 根玉米）拿到金币和 ⭐；⭐ 越多解锁的种子越多。
 * - 小推车可以把东西一个个卖掉；小商店买小鸡、奶牛和装饰；锁着的地按 OK 花金币买下来。
 * - 天空会慢慢从白天变成晚上再变回来（只是好看，不影响作物）。
 * - 返回打开暂停卡片，卡片上再按返回退出；卡片上 ▲ 音乐、▼ 音效。
 * 宝宝模式：单独一块农场存档，作物长得更快、只要浇一次水、订单更小，开局金币更多，还会一直用小手提示下一步。
 */
public class FarmActivity extends Activity {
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
        private static final float FX = 130, FY = 255, TS = 150, TG = 166;
        private static final int ROWS = 3, COLS = 5, NPLOT = 15;
        private static final int T_ORDER = 15, T_SHOP = 16, T_COOP = 17, T_BARN = 18, T_CART = 19, NT = 20;
        private static final float[] BX = {1150, 1420, 1150, 1420, 1290}, BY = {330, 330, 590, 590, 800};
        private static final int C_NONE = 0, C_TITLE = 1, C_PAUSE = 2;
        private static final int P_NONE = 0, P_SEED = 1, P_ORDER = 2, P_SHOP = 3, P_SELL = 4;
        // 物品：0 胡萝卜 1 玉米 2 向日葵 3 草莓 4 南瓜 5 鸡蛋 6 牛奶
        private static final String[] ICON = {"🥕", "🌽", "🌻", "🍓", "🎃", "🥚", "🥛"};
        private static final int NITEM = 7, NCROP = 5;
        private static final float[] GROW_T = {20, 35, 45, 60, 90};
        private static final int[] SEED_COST = {2, 4, 5, 6, 10};
        private static final int[] SELL = {4, 8, 10, 12, 22, 6, 10};
        private static final int[] SEED_UNLOCK = {0, 0, 2, 4, 7};   // 交了几张订单解锁
        private static final int[] DECOR_COST = {20, 30, 40, 50, 70, 90};
        private static final float CHICK_T = 30, COW_T = 50;
        private static final int B_DOT = 0, B_STAR = 1, B_DROP = 2, B_SOIL = 3, B_LEAF = 4;

        static final class Plot { boolean owned, wet, w2; int crop = -1, shownStage; float g, anim = 9, waterT = 9, plantT = 9, popT = 9, buyT = 9, pokeT = 9; }
        static final class Animal { int kind; float prog, x, tx, wait, face = 1, hopT = 9; Critter k; }
        static final class Fly { boolean on, coin; int item; float x0, y0, x1, y1, t, dur, delay; }
        static final class Order { final int[] item = new int[3], need = new int[3]; int n, reward; float slideT = 9; }
        static final class Bit { boolean on; int type, color; float x, y, vx, vy, life, max; }


        private final Plot[] plots = new Plot[NPLOT];
        private final ArrayList<Animal> animals = new ArrayList<>();
        private final Order[] orders = new Order[3];
        private final Fly[] flies = new Fly[40];
        private final Bit[] bits = new Bit[200];
        private final Ui ui = new Ui();
        private final Critter iconHen = hen(), iconCow = cow(), cardHen = hen(), cardCow = cow(), shopChick = Critter.chick();
        private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean olPass;
        private final int[] inv = new int[NITEM], inFlight = new int[NITEM];
        private final float[] invPulse = new float[NITEM];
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

        private int coins, ordersDone, decor, coinsInFlight;
        private int card = C_TITLE, panel = P_NONE, cur = 0, prow, pcol, newSeed = -1;
        private float time, cardT, panelT, saveT, idleT, hintT, coinPulse, starPulse, shownCoins, newSeedT = 9, dayClock;
        private int hint = -1;
        private float curX, curY, curW = TS, curH = TS, panelShake = 9;
        private Shader skyShader, grassShader;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            settings = context.getSharedPreferences("farm", Context.MODE_PRIVATE);
            prefs = baby ? context.getSharedPreferences("farm_baby", Context.MODE_PRIVATE) : settings;   // 宝宝模式单独一块农场
            soundOn = settings.getBoolean("sound", true);
            musicOn = settings.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < NPLOT; i++) plots[i] = new Plot();
            for (int i = 0; i < 3; i++) orders[i] = new Order();
            for (int i = 0; i < flies.length; i++) flies[i] = new Fly();
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            ol.setColor(Toon.OUTLINE);
            ol.setStyle(Paint.Style.FILL_AND_STROKE);
            ol.setStrokeJoin(Paint.Join.ROUND);
            ol.setStrokeCap(Paint.Cap.ROUND);
            cardCow.face = -1;
            load();
            shownCoins = coins;
            curX = tx(cur); curY = ty(cur);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 存档

        private void load() {
            coins = prefs.getInt("coins", baby ? 40 : 20);
            ordersDone = prefs.getInt("orders", 0);
            decor = prefs.getInt("decor", 0);
            dayClock = prefs.getFloat("clock", 20);
            for (int i = 0; i < NITEM; i++) inv[i] = prefs.getInt("inv" + i, 0);
            String ps = prefs.getString("plots", "");
            boolean ok = false;
            try {
                String[] parts = ps.split(";");
                if (parts.length == NPLOT) {
                    for (int i = 0; i < NPLOT; i++) {
                        String[] f = parts[i].split(",");
                        Plot p = plots[i];
                        p.owned = f[0].equals("1"); p.crop = Integer.parseInt(f[1]); p.g = Float.parseFloat(f[2]);
                        p.wet = f[3].equals("1"); p.w2 = f[4].equals("1");
                        if (p.crop >= NCROP) p.crop = -1;
                    }
                    ok = true;
                }
            } catch (Exception ignored) { }
            if (!ok) for (int i = 0; i < NPLOT; i++) { plots[i] = new Plot(); plots[i].owned = (i / COLS) < 2 && (i % COLS) < 3; }
            try {
                String as = prefs.getString("animals", "");
                if (as.length() > 0) for (String a : as.split(";")) {
                    String[] f = a.split(",");
                    Animal an = newAnimal(Integer.parseInt(f[0]));
                    an.prog = Float.parseFloat(f[1]);
                }
            } catch (Exception ignored) { animals.clear(); }
            boolean ordOk = false;
            try {
                String[] os = prefs.getString("ordersList", "").split(";");
                if (os.length == 3) {
                    for (int i = 0; i < 3; i++) {
                        String[] f = os[i].split(",");
                        Order o = orders[i];
                        o.n = Integer.parseInt(f[0]); o.reward = Integer.parseInt(f[1]);
                        for (int k = 0; k < o.n; k++) { o.item[k] = Integer.parseInt(f[2 + k * 2]); o.need[k] = Integer.parseInt(f[3 + k * 2]); }
                    }
                    ordOk = true;
                }
            } catch (Exception ignored) { }
            if (!ordOk) firstOrders();
            long last = prefs.getLong("last", 0), now = System.currentTimeMillis();
            if (last > 0) away(Math.max(0, Math.min(30L * 86400, (now - last) / 1000)));
            for (int i = 0; i < NPLOT; i++) plots[i].shownStage = stage(plots[i]);
        }

        /** 离开期间按真实时间继续长；长好了 / 口渴了就停下来等着。 */
        private void away(long sec) {
            for (Plot p : plots) grow(p, sec);
            for (Animal a : animals) a.prog = Math.min(prodT(a.kind), a.prog + sec);
        }

        private void save() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < NPLOT; i++) {
                Plot p = plots[i];
                if (i > 0) sb.append(';');
                sb.append(p.owned ? '1' : '0').append(',').append(p.crop).append(',').append(p.g).append(',')
                        .append(p.wet ? '1' : '0').append(',').append(p.w2 ? '1' : '0');
            }
            StringBuilder ab = new StringBuilder();
            for (int i = 0; i < animals.size(); i++) {
                if (i > 0) ab.append(';');
                ab.append(animals.get(i).kind).append(',').append(animals.get(i).prog);
            }
            StringBuilder ob = new StringBuilder();
            for (int i = 0; i < 3; i++) {
                Order o = orders[i];
                if (i > 0) ob.append(';');
                ob.append(o.n).append(',').append(o.reward);
                for (int k = 0; k < o.n; k++) ob.append(',').append(o.item[k]).append(',').append(o.need[k]);
            }
            SharedPreferences.Editor e = prefs.edit();
            e.putInt("coins", coins).putInt("orders", ordersDone).putInt("decor", decor).putFloat("clock", dayClock)
                    .putString("plots", sb.toString()).putString("animals", ab.toString()).putString("ordersList", ob.toString())
                    .putLong("last", System.currentTimeMillis());
            for (int i = 0; i < NITEM; i++) e.putInt("inv" + i, inv[i]);
            e.apply();
        }

        // ------------------------------------------------------------ 规则

        private float growT(int crop) { return GROW_T[crop] * (baby ? 0.6f : 1f); }
        private float prodT(int kind) { return (kind == 0 ? CHICK_T : COW_T) * (baby ? 0.7f : 1f); }

        /** 0 种子 1 小芽 2 长大 3 成熟；-1 空地。 */
        private int stage(Plot p) {
            if (p.crop < 0) return -1;
            float T = growT(p.crop);
            if (p.g >= T) return 3;
            if (p.g >= T * 2 / 3f) return 2;
            if (p.g >= T / 3f) return 1;
            return 0;
        }

        private boolean thirsty(Plot p) { return p.crop >= 0 && !p.wet && stage(p) < 3; }

        private void grow(Plot p, float sec) {
            if (p.crop < 0 || !p.wet) return;
            float T = growT(p.crop), mid = T * 2 / 3f;
            p.g += sec;
            if (!p.w2 && p.g >= mid) { p.g = mid; p.wet = false; }   // 长到一半口渴了，等着浇水
            if (p.g >= T) p.g = T;
        }

        private int plotPrice() {
            int owned = 0;
            for (Plot p : plots) if (p.owned) owned++;
            return (baby ? 10 : 15) + 10 * Math.max(0, owned - 6);
        }

        private int count(int kind) { int n = 0; for (Animal a : animals) if (a.kind == kind) n++; return n; }
        private int animalPrice(int kind) { int n = count(kind); return kind == 0 ? 30 + 15 * n : 60 + 30 * n; }
        private int animalMax(int kind) { return kind == 0 ? 3 : 2; }

        /** 母鸡：小鸡预设改成白身子、红冠子。 */
        private static Critter hen() {
            Critter k = Critter.chick();
            k.body = 0xFFFFFDF7; k.belly = 0xFFFFF3E0; k.accent = 0xFFFFA000; k.inner = 0xFFE53935;
            k.rebuild();
            return k;
        }

        /** 奶牛：白身子、粉鼻子、一对小角。 */
        private static Critter cow() {
            Critter k = Critter.bear();
            k.body = 0xFFF5F5F5; k.belly = 0xFFFFFFFF; k.inner = 0xFFFFB0C4; k.accent = 0xFFFFE0A0;
            k.ears = Critter.EAR_HORNS; k.tail = Critter.TAIL_CAT; k.snout = true;
            k.rebuild();
            return k;
        }

        private Animal newAnimal(int kind) {
            Animal a = new Animal();
            a.kind = kind;
            a.k = kind == 0 ? hen() : cow();
            float base = kind == 0 ? BX[2] : BX[3];
            a.x = a.tx = base - 40 + random.nextFloat() * 120;
            a.wait = random.nextFloat() * 2;
            animals.add(a);
            return a;
        }

        private boolean seedUnlocked(int c) { return ordersDone >= SEED_UNLOCK[c]; }
        private int seedCost(int c) { return c == 0 && coins < SEED_COST[0] ? 0 : SEED_COST[c]; }   // 没钱时胡萝卜种子免费，永远不会卡住

        private void firstOrders() {
            // 第一张订单：3 根胡萝卜 + 2 根玉米
            Order o = orders[0];
            o.n = 2; o.item[0] = 0; o.need[0] = baby ? 2 : 3; o.item[1] = 1; o.need[1] = baby ? 1 : 2;
            o.reward = reward(o);
            o = orders[1]; o.n = 1; o.item[0] = 0; o.need[0] = 2; o.reward = reward(o);
            o = orders[2]; o.n = 1; o.item[0] = 1; o.need[0] = baby ? 1 : 2; o.reward = reward(o);
        }

        private int reward(Order o) {
            int v = 0;
            for (int k = 0; k < o.n; k++) v += SELL[o.item[k]] * o.need[k];
            return Math.round(v * 1.6f) + 4;
        }

        private void newOrder(Order o) {
            int[] avail = new int[NITEM];
            int na = 0;
            for (int c = 0; c < NCROP; c++) if (seedUnlocked(c)) avail[na++] = c;
            if (count(0) > 0) avail[na++] = 5;
            if (count(1) > 0) avail[na++] = 6;
            int types = baby ? (random.nextFloat() < 0.3f ? 2 : 1) : 1 + random.nextInt(2) + (ordersDone > 5 && random.nextFloat() < 0.3f ? 1 : 0);
            types = Math.min(types, Math.min(3, na));
            o.n = 0;
            while (o.n < types) {
                int it = avail[random.nextInt(na)];
                boolean dup = false;
                for (int k = 0; k < o.n; k++) if (o.item[k] == it) dup = true;
                if (dup) continue;
                o.item[o.n] = it;
                o.need[o.n] = it == 4 ? 1 : (baby ? 1 + random.nextInt(2) : 1 + random.nextInt(3));
                o.n++;
            }
            o.reward = reward(o);
        }

        private boolean canDeliver(Order o) {
            for (int k = 0; k < o.n; k++) if (inv[o.item[k]] < o.need[k]) return false;
            return true;
        }

        // ------------------------------------------------------------ 流程

        void onLeave() {
            hidden = true;
            if (card == C_NONE) { card = C_PAUSE; cardT = 0; }
            if (music != null) music.pause();
            save();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (card != C_NONE) { save(); return true; }
            if (panel != P_NONE) { panel = P_NONE; sound(Sfx.CLOSE); return false; }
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
            if (card != C_NONE) {
                if (ok) {
                    card = C_NONE; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) { if (musicStarted) music.resume(); else { music.restart(); musicStarted = true; } }
                } else if (d == 0) { musicOn = !musicOn; settings.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); }
                else if (d == 2) { soundOn = !soundOn; settings.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); }
                return true;
            }
            if (newSeedT < 0.6f) return true;
            if (newSeedT < 2.4f && ok) { newSeedT = 2.4f; return true; }
            if (panel != P_NONE) return panelKey(d, ok);
            if (ok) { act(cur); return true; }
            int n = nav(cur, d);
            if (n != cur) { cur = n; sound(Sfx.MOVE); }
            return true;
        }

        private float tx(int i) { return i < NPLOT ? FX + (i % COLS) * TG + TS / 2 : BX[i - NPLOT]; }
        private float ty(int i) { return i < NPLOT ? FY + (i / COLS) * TG + TS / 2 : BY[i - NPLOT]; }

        /** 按方向找最近的目标（空间导航）。 */
        private int nav(int from, int d) {
            float fx = tx(from), fy = ty(from);
            float dx = d == 1 ? 1 : d == 3 ? -1 : 0, dy = d == 2 ? 1 : d == 0 ? -1 : 0;
            int best = from; float bs = 1e9f;
            for (int i = 0; i < NT; i++) {
                if (i == from) continue;
                float vx = tx(i) - fx, vy = ty(i) - fy;
                float along = vx * dx + vy * dy;
                if (along <= 20) continue;
                float perp = Math.abs(vx * dy - vy * dx);
                float sc = along + perp * 2.2f;
                if (sc < bs) { bs = sc; best = i; }
            }
            return best;
        }

        private void act(int i) {
            if (i < NPLOT) { actPlot(i); return; }
            switch (i) {
                case T_ORDER: openPanel(P_ORDER); break;
                case T_SHOP: openPanel(P_SHOP); break;
                case T_CART: openPanel(P_SELL); break;
                case T_COOP: collect(0); break;
                case T_BARN: collect(1); break;
            }
        }

        private void openPanel(int p) {
            panel = p; panelT = 0; prow = 0; pcol = 0;
            if (p == P_ORDER) for (int k = 0; k < 3; k++) if (canDeliver(orders[k])) { pcol = k; break; }
            if (p == P_SELL) for (int k = 0; k < NITEM; k++) if (inv[k] > 0) { pcol = k; break; }
            sound(Sfx.OPEN);
        }

        private void actPlot(int i) {
            Plot p = plots[i];
            float x = tx(i), y = ty(i);
            if (!p.owned) {
                int price = plotPrice();
                if (coins >= price) {
                    coins -= price; coinPulse = 1;
                    p.owned = true; p.buyT = 0;
                    sound(Sfx.BUY);
                    burst(x, y, 20, B_STAR, Color.rgb(255, 241, 118));
                    save();
                } else { p.pokeT = 0; sound(Sfx.NO); }
                return;
            }
            if (p.crop < 0) { openPanel(P_SEED); return; }
            int st = stage(p);
            if (st == 3) { harvest(i); return; }
            if (!p.wet) {
                p.wet = true;
                if (p.g >= growT(p.crop) * 2 / 3f - 0.01f) p.w2 = true;
                p.waterT = 0;
                sound(Sfx.WATER);
                save();
                return;
            }
            p.pokeT = 0;   // 正在长：轻轻晃一下
            sound(Sfx.CLICK);
        }

        private void harvest(int i) {
            Plot p = plots[i];
            int item = p.crop;
            float x = tx(i), y = ty(i);
            harvestedCrop[i] = item;
            p.crop = -1; p.g = 0; p.wet = false; p.w2 = false; p.popT = 0; p.shownStage = -1;
            inv[item]++; inFlight[item]++;
            fly(item, x, y - 30, 0.32f);
            coins += 1; coinFly(x, y - 30, 0.45f);
            sound(Sfx.HARVEST);
            burst(x, y, 14, B_STAR, Color.rgb(255, 241, 118));
            for (int k = 0; k < 8; k++) { Bit b = bit(B_SOIL, x, y + 30, Color.rgb(141, 110, 99)); if (b != null) { b.vx = (random.nextFloat() - 0.5f) * 400; b.vy = -200 - random.nextFloat() * 300; } }
            save();
        }

        private void collect(int kind) {
            int got = 0, have = 0;
            for (Animal a : animals) {
                if (a.kind != kind) continue;
                have++;
                if (a.prog >= prodT(kind)) {
                    a.prog = 0; a.hopT = 0;
                    int item = kind == 0 ? 5 : 6;
                    inv[item]++; inFlight[item]++;
                    fly(item, a.x, animalY(a) - 40, 0.1f + got * 0.12f);
                    got++;
                }
            }
            if (have == 0) { openPanel(P_SHOP); pcol = kind; return; }
            if (got > 0) { sound(kind == 0 ? Sfx.CLUCK : Sfx.MOO); save(); }
            else { for (Animal a : animals) if (a.kind == kind) a.hopT = 0; sound(kind == 0 ? Sfx.CLUCK : Sfx.MOO); }
        }

        private int panelCols() {
            switch (panel) {
                case P_SEED: return NCROP;
                case P_ORDER: return 3;
                case P_SHOP: return prow == 0 ? 2 : 6;
                default: return NITEM;
            }
        }

        private boolean panelKey(int d, boolean ok) {
            if (panel == P_SHOP && d == 0 && prow == 1) { prow = 0; pcol = Math.min(pcol / 3, 1); sound(Sfx.MOVE); return true; }
            if (panel == P_SHOP && d == 2 && prow == 0) { prow = 1; pcol = Math.min(pcol * 3 + 1, 5); sound(Sfx.MOVE); return true; }
            if (d == 1 && pcol < panelCols() - 1) { pcol++; sound(Sfx.MOVE); return true; }
            if (d == 3 && pcol > 0) { pcol--; sound(Sfx.MOVE); return true; }
            if (!ok) return true;
            switch (panel) {
                case P_SEED: {
                    if (!seedUnlocked(pcol) || coins < seedCost(pcol)) { no(); return true; }
                    Plot p = plots[cur];
                    coins -= seedCost(pcol); coinPulse = 1;
                    p.crop = pcol; p.g = 0; p.wet = false; p.w2 = baby; p.plantT = 0; p.shownStage = 0; p.anim = 0;
                    sound(Sfx.PLANT);
                    for (int k = 0; k < 8; k++) { Bit b = bit(B_SOIL, tx(cur), ty(cur) + 20, Color.rgb(141, 110, 99)); if (b != null) { b.vx = (random.nextFloat() - 0.5f) * 300; b.vy = -150 - random.nextFloat() * 200; } }
                    panel = P_NONE;
                    save();
                    break;
                }
                case P_ORDER: {
                    Order o = orders[pcol];
                    if (!canDeliver(o)) { no(); return true; }
                    for (int k = 0; k < o.n; k++) inv[o.item[k]] -= o.need[k];
                    coins += o.reward;
                    int nCoins = Math.min(8, 3 + o.reward / 10);
                    coinsInFlight += o.reward;
                    for (int k = 0; k < nCoins; k++) coinFlyRaw(orderCardX(pcol), 470, 0.1f + k * 0.06f, k == nCoins - 1 ? o.reward - (o.reward / nCoins) * (nCoins - 1) : o.reward / nCoins);
                    ordersDone++; starPulse = 1;
                    sound(Sfx.ORDER);
                    burst(orderCardX(pcol), 430, 24, B_STAR, Color.rgb(255, 213, 79));
                    for (int c = 0; c < NCROP; c++) if (SEED_UNLOCK[c] == ordersDone) { newSeed = c; newSeedT = 0; sound(Sfx.UNLOCK); }
                    newOrder(o); o.slideT = 0;
                    save();
                    break;
                }
                case P_SHOP: {
                    if (prow == 0) {
                        int kind = pcol;
                        if (count(kind) >= animalMax(kind) || coins < animalPrice(kind)) { no(); return true; }
                        coins -= animalPrice(kind); coinPulse = 1;
                        Animal a = newAnimal(kind); a.hopT = 0;
                        sound(Sfx.BUY);
                        sound(kind == 0 ? Sfx.CLUCK : Sfx.MOO);
                        burst(a.x, animalY(a), 16, B_STAR, Color.rgb(255, 241, 118));
                    } else {
                        if ((decor & (1 << pcol)) != 0 || coins < DECOR_COST[pcol]) { no(); return true; }
                        coins -= DECOR_COST[pcol]; coinPulse = 1;
                        decor |= 1 << pcol;
                        sound(Sfx.BUY);
                        float[] dp = decorPos(pcol);
                        burst(dp[0], dp[1], 20, B_STAR, Color.rgb(255, 241, 118));
                        panel = P_NONE;   // 关掉面板，让小朋友看到新装饰
                    }
                    save();
                    break;
                }
                case P_SELL: {
                    if (inv[pcol] - inFlight[pcol] <= 0) { no(); return true; }
                    inv[pcol]--;
                    invPulse[pcol] = 1;
                    coins += SELL[pcol];
                    coinsInFlight += SELL[pcol];
                    coinFlyRaw(sellTileX(pcol), 470, 0, SELL[pcol]);
                    sound(Sfx.COIN);
                    save();
                    break;
                }
            }
            return true;
        }

        private void no() { panelShake = 0; sound(Sfx.NO); }

        // ------------------------------------------------------------ 飞行物

        private float invX(int i) { return W / 2 + (i - 3) * 106; }
        private static final float INV_Y = 52;

        private void fly(int item, float x, float y, float delay) {
            for (Fly f : flies) {
                if (f.on) continue;
                f.on = true; f.coin = false; f.item = item; f.x0 = x; f.y0 = y; f.x1 = invX(item); f.y1 = INV_Y;
                f.t = 0; f.delay = delay; f.dur = 0.6f;
                return;
            }
            inFlight[item]--;
        }

        private void coinFly(float x, float y, float delay) { coinsInFlight += 1; coinFlyRaw(x, y, delay, 1); }

        private void coinFlyRaw(float x, float y, float delay, int value) {
            for (Fly f : flies) {
                if (f.on) continue;
                f.on = true; f.coin = true; f.item = value; f.x0 = x; f.y0 = y; f.x1 = 90; f.y1 = INV_Y;
                f.t = 0; f.delay = delay; f.dur = 0.65f;
                return;
            }
            coinsInFlight -= value;
        }

        private void updateFlies(float dt) {
            for (Fly f : flies) {
                if (!f.on) continue;
                f.t += dt;
                if (f.t >= f.delay + f.dur) {
                    f.on = false;
                    if (f.coin) { coinsInFlight -= f.item; coinPulse = 1; sound(Sfx.COIN); }
                    else { inFlight[f.item]--; invPulse[f.item] = 1; }
                }
            }
        }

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
            cardT = Math.min(5, cardT + dt);   // 秒，ui.beginCard 里做淡入 + 升起 + 回弹
            ui.fx.update(dt);
            iconHen.update(dt); iconCow.update(dt); cardHen.update(dt); cardCow.update(dt); shopChick.update(dt);
            cardHen.pose = cardCow.pose = card == C_PAUSE ? Toon.SLEEP : Toon.HAPPY;
            panelT = Math.min(1, panelT + dt / 0.38f);
            coinPulse = Math.max(0, coinPulse - dt * 3);
            starPulse = Math.max(0, starPulse - dt * 3);
            panelShake += dt;
            for (int i = 0; i < NITEM; i++) invPulse[i] = Math.max(0, invPulse[i] - dt * 3);
            float target = coins - coinsInFlight;
            shownCoins += (target - shownCoins) * Math.min(1, dt * 10);
            if (Math.abs(target - shownCoins) < 0.5f) shownCoins = target;
            updateBits(dt);
            updateFlies(dt);
            // 光标框插值滑到目标
            float tw = cur < NPLOT ? TS + 16 : 250, th = cur < NPLOT ? TS + 16 : 230;
            float k = Math.min(1, dt * 16);
            curX += (tx(cur) - curX) * k; curY += (ty(cur) - curY) * k;
            curW += (tw - curW) * k; curH += (th - curH) * k;
            for (Order o : orders) o.slideT += dt;
            for (Plot p : plots) { p.anim += dt; p.waterT += dt; p.plantT += dt; p.popT += dt; p.buyT += dt; p.pokeT += dt; }
            updateAnimals(dt);
            if (card != C_NONE) return;
            newSeedT += dt;
            dayClock += dt;
            for (Plot p : plots) {
                grow(p, dt);
                int st = stage(p);
                if (st != p.shownStage) {   // 换阶段：弹一下
                    if (st > p.shownStage && st > 0) { p.anim = 0; sound(Sfx.SPROUT); }
                    p.shownStage = st;
                }
            }
            for (Animal a : animals) a.prog = Math.min(prodT(a.kind), a.prog + dt);
            saveT += dt;
            if (saveT > 8) { saveT = 0; save(); }
            idleT += dt;
            hintT -= dt;
            if (hintT <= 0) { hintT = 0.5f; hint = computeHint(); }
        }

        private void updateAnimals(float dt) {
            for (Animal a : animals) {
                a.hopT += dt;
                a.wait -= dt;
                if (a.wait <= 0) {
                    float base = a.kind == 0 ? BX[2] : BX[3];
                    a.tx = base - (a.kind == 0 ? 60 : 45) + random.nextFloat() * (a.kind == 0 ? 120 : 90);   // 侧面身体更宽，走动范围收一点，别超出棚台
                    a.wait = 2 + random.nextFloat() * 3;
                }
                float dx = a.tx - a.x;
                if (Math.abs(dx) > 2) a.face = dx > 0 ? 1 : -1;
                a.x += dx * Math.min(1, dt * (a.kind == 0 ? 2.2f : 1.2f));   // 缓动走到目标点
                // 小动物的动作：被点到跳一下、做好了开心、走路、晚上睡觉
                Critter k = a.k;
                k.face = a.face;
                k.lookFront = a.hopT < 0.45f;   // 点一下原地蹦：画正面；走路才是侧面
                if (a.hopT < 0.45f) k.pose = Toon.JUMP;
                else if (a.prog >= prodT(a.kind)) k.pose = Toon.HAPPY;
                else if (Math.abs(dx) > 3) k.pose = Toon.WALK;
                else k.pose = night() > 0.6f ? Toon.SLEEP : Toon.IDLE;
                if (a.hopT < dt * 1.5f) k.jump(1);
                if (a.hopT >= 0.45f && a.hopT - dt < 0.45f) k.land(1);
                k.update(dt);
            }
        }

        private float animalY(Animal a) { return a.kind == 0 ? BY[2] + 60 : BY[3] + 50; }

        /** 下一步建议做什么（小手提示）。 */
        private int computeHint() {
            for (int i = 0; i < NPLOT; i++) if (plots[i].owned && stage(plots[i]) == 3) return i;
            for (Animal a : animals) if (a.prog >= prodT(a.kind)) return a.kind == 0 ? T_COOP : T_BARN;
            for (int i = 0; i < NPLOT; i++) if (plots[i].owned && thirsty(plots[i])) return i;
            for (Order o : orders) if (canDeliver(o)) return T_ORDER;
            for (int i = 0; i < NPLOT; i++) if (plots[i].owned && plots[i].crop < 0) return i;
            if (coins >= plotPrice()) for (int i = 0; i < NPLOT; i++) if (!plots[i].owned) return i;
            return -1;
        }

        // ------------------------------------------------------------ 粒子 / 飘字

        private Bit bit(int type, float x, float y, int color) {
            for (Bit b : bits) {
                if (b.on) continue;
                b.on = true; b.type = type; b.x = x; b.y = y; b.color = color; b.vx = b.vy = 0;
                b.max = b.life = 0.6f + random.nextFloat() * 0.4f;
                return b;
            }
            return null;
        }

        private void burst(float x, float y, int n, int type, int color) {
            ui.fx.burst(x, y, color, n);
        }

        private void updateBits(float dt) {
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt;
                if (b.life <= 0) { b.on = false; continue; }
                b.vy += 1400 * dt;
                b.vx *= (float) Math.exp(-1.5f * dt);
                b.x += b.vx * dt; b.y += b.vy * dt;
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
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        /** 深色描边的圆角块：先描边再填色，再加一条顶部高光（统一画风）。 */
        private void oRR(float l, float t, float r, float b, float rad, int color) {
            ol.setStrokeWidth(7 * s);
            rect.set(X(l), Y(t), X(r), Y(b));
            c0.drawRoundRect(rect, rad * s, rad * s, ol);
            paint.setColor(color);
            c0.drawRoundRect(rect, rad * s, rad * s, paint);
            paint.setColor(Color.argb(40, 40, 20, 40));
            rect.set(X(l), Y(b - (b - t) * 0.28f), X(r), Y(b));
            c0.drawRoundRect(rect, rad * s, rad * s, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(X(l + Math.min(rad, (r - l) * 0.2f)), Y(t + 6), X(r - Math.min(rad, (r - l) * 0.2f)), Y(t + 6 + Math.min(14, (b - t) * 0.16f)));
            c0.drawRoundRect(rect, 7 * s, 7 * s, paint);
        }

        /** 当前 path 先描边再填色。 */
        private void oPath(int color) {
            ol.setStrokeWidth(7 * s);
            c0.drawPath(path, ol);
            paint.setColor(color);
            c0.drawPath(path, paint);
        }

        private Canvas c0;

        /** 0 = 白天，1 = 最深的夜。周期 3 分钟，夜里大约占三分之一。 */
        private float night() {
            double ph = (dayClock % 180) / 180.0;
            float v = (float) ((-Math.cos(ph * Math.PI * 2) - 0.25) / 0.75);
            v = Math.max(0, Math.min(1, v));
            return v * v * (3 - 2 * v);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            c0 = c;
            float nt = night();
            drawWorld(c, w, h, nt);
            for (int i = 0; i < NPLOT; i++) drawPlot(c, i);
            drawBuildings(c, nt);
            drawCursor(c);
            if (nt > 0.01f) {   // 夜色
                paint.setColor(Color.argb((int) (120 * nt), 20, 30, 90));
                c.drawRect(0, 0, w, h, paint);
                for (int i = 0; i < 8; i++) {   // 萤火虫
                    float fx = 150 + (i * 263) % 1300 + (float) Math.sin(time * 0.7f + i) * 40, fy = 300 + (i * 157) % 450 + (float) Math.cos(time * 0.9f + i * 2) * 30;
                    float tw = 0.5f + 0.5f * (float) Math.sin(time * 3 + i);
                    paint.setColor(Color.argb((int) (90 * nt * tw), 255, 255, 140));
                    c.drawCircle(X(fx), Y(fy), 14 * s, paint);
                    paint.setColor(Color.argb((int) (230 * nt * tw), 255, 255, 180));
                    c.drawCircle(X(fx), Y(fy), 5 * s, paint);
                }
            }
            drawHint(c);
            drawBits(c);
            ui.fx.draw(c);
            drawFlies(c);
            drawHud(c);
            if (panel != P_NONE) drawPanel(c, w, h);
            if (newSeedT < 2.4f && newSeed >= 0) drawNewSeed(c, w, h);
            if (card != C_NONE) drawCard(c, w, h);
        }

        private void drawWorld(Canvas c, int w, int h, float nt) {
            if (shaderH != h) {
                skyShader = new LinearGradient(0, 0, 0, Y(220), Color.rgb(129, 212, 250), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                grassShader = new LinearGradient(0, Y(200), 0, h, Color.rgb(174, 213, 129), Color.rgb(124, 179, 66), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(skyShader);
            c.drawRect(0, 0, w, Y(230), paint);
            paint.setShader(null);
            // 太阳 / 月亮沿着弧线走
            double ph = (dayClock % 180) / 180.0;
            float sunA = (float) (ph * Math.PI * 2);
            float sx = W / 2 - (float) Math.sin(sunA) * 650, sy = 260 - (float) Math.cos(sunA) * 200;
            if (sy < 230) { paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(X(sx), Y(sy), 40 * s, paint); }
            float mx = W / 2 + (float) Math.sin(sunA) * 650, my = 260 + (float) Math.cos(sunA) * 200;
            if (my < 230) {
                paint.setColor(Color.rgb(255, 249, 196)); c.drawCircle(X(mx), Y(my), 34 * s, paint);
                paint.setColor(Color.rgb(200, 220, 240)); c.drawCircle(X(mx + 14), Y(my - 8), 28 * s, paint);
            }
            // 云
            paint.setColor(Color.argb(230, 255, 255, 255));
            for (int i = 0; i < 3; i++) {
                float cx = ((i * 560 + time * (10 + i * 4)) % 1900) - 150, cy = 130 + (i % 2) * 40;
                c.drawCircle(X(cx), Y(cy), 26 * s, paint);
                c.drawCircle(X(cx + 32), Y(cy - 12), 34 * s, paint);
                c.drawCircle(X(cx + 66), Y(cy), 26 * s, paint);
            }
            // 远山
            paint.setColor(Color.rgb(156, 204, 101));
            path.reset(); path.moveTo(0, Y(230));
            for (float x = 0; x <= W; x += 40) path.lineTo(X(x), Y(205 - 30 * (float) Math.abs(Math.sin(x / 300 + 1))));
            path.lineTo(X(W), Y(240)); path.lineTo(0, Y(240)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(grassShader);
            c.drawRect(0, Y(220), w, h, paint);
            paint.setShader(null);
            // 草丛
            paint.setColor(Color.argb(70, 85, 139, 47));
            for (int i = 0; i < 30; i++) {
                float gx = (i * 313) % 1580 + 10, gy = 240 + (i * 197) % 640;
                c.drawCircle(X(gx), Y(gy), 6 * s, paint);
                c.drawCircle(X(gx + 10), Y(gy - 4), 5 * s, paint);
            }
            // 菜地底下的土台
            paint.setColor(Color.rgb(161, 136, 127));
            rect.set(X(FX - 20), Y(FY - 20), X(FX + 4 * TG + TS + 20), Y(FY + 2 * TG + TS + 20));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            for (int i = 0; i < 6; i++) if ((decor & (1 << i)) != 0) {
                float[] p = decorPos(i);
                c.save(); c.translate(X(p[0]), Y(p[1])); c.scale(s, s);
                drawDecor(c, i);
                c.restore();
            }
        }

        private float[] decorPos(int i) {
            switch (i) {
                case 0: return new float[]{FX + 2 * TG + TS / 2, 830};      // 一排小花
                case 1: return new float[]{FX + 2 * TG + TS / 2, FY + TG + TS / 2};   // 篱笆
                case 2: return new float[]{1015, 760};    // 稻草人
                case 3: return new float[]{1500, 820};    // 小池塘
                case 4: return new float[]{985, 250};     // 风车
                default: return new float[]{55, 330};     // 苹果树
            }
        }

        private void drawDecor(Canvas c, int i) {
            switch (i) {
                case 0: {
                    int[] cols = {Color.rgb(244, 143, 177), Color.rgb(255, 241, 118), Color.WHITE, Color.rgb(206, 147, 216)};
                    for (int k = 0; k < 12; k++) {
                        float fx = -380 + k * 69, sw = (float) Math.sin(time * 1.6f + k) * 4;
                        paint.setColor(Color.rgb(85, 139, 47)); paint.setStrokeWidth(4);
                        c.drawLine(fx, 30, fx + sw, -10, paint);
                        paint.setColor(cols[k % 4]);
                        for (int p = 0; p < 5; p++) {
                            double a = p * Math.PI * 2 / 5;
                            c.drawCircle(fx + sw + (float) Math.cos(a) * 11, -14 + (float) Math.sin(a) * 11, 10, paint);
                        }
                        paint.setColor(Color.rgb(255, 193, 7)); c.drawCircle(fx + sw, -14, 7, paint);
                    }
                    break;
                }
                case 1: {   // 篱笆围一圈
                    float hw = 2 * TG + TS / 2 + 34, hh = TG + TS / 2 + 34;
                    paint.setColor(Color.rgb(255, 236, 179));
                    for (int side = 0; side < 2; side++) {
                        float yy = side == 0 ? -hh : hh;
                        c.drawRect(-hw, yy - 4, hw, yy + 4, paint);
                        for (float x = -hw; x <= hw; x += 54) { rect.set(x - 7, yy - 22, x + 7, yy + 14); c.drawRoundRect(rect, 6, 6, paint); }
                    }
                    for (int side = 0; side < 2; side++) {
                        float xx = side == 0 ? -hw : hw;
                        c.drawRect(xx - 4, -hh, xx + 4, hh, paint);
                        for (float y = -hh; y <= hh; y += 54) { rect.set(xx - 7, y - 18, xx + 7, y + 10); c.drawRoundRect(rect, 6, 6, paint); }
                    }
                    break;
                }
                case 2: {   // 稻草人
                    float sw = (float) Math.sin(time * 1.2f) * 4;
                    c.save(); c.rotate(sw, 0, 60);
                    paint.setColor(Color.rgb(141, 110, 99));
                    c.drawRect(-5, -60, 5, 70, paint);
                    c.drawRect(-60, -30, 60, -20, paint);
                    paint.setColor(Color.rgb(239, 83, 80));
                    rect.set(-38, -40, 38, 20); c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(Color.rgb(255, 224, 130)); c.drawCircle(0, -70, 26, paint);
                    paint.setColor(Color.rgb(121, 85, 72));
                    rect.set(-40, -96, 40, -84); c.drawRect(rect, paint);
                    rect.set(-22, -124, 22, -88); c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(Color.BLACK); c.drawCircle(-9, -72, 4, paint); c.drawCircle(9, -72, 4, paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3);
                    rect.set(-10, -70, 10, -56); c.drawArc(rect, 20, 140, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    c.restore();
                    break;
                }
                case 3: {   // 小池塘 + 小鸭
                    paint.setColor(Color.rgb(100, 181, 246));
                    rect.set(-90, -40, 90, 40); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    rect.set(-50, -20, 10, -6); c.drawOval(rect, paint);
                    float dx = (float) Math.sin(time * 0.6f) * 40;
                    text.setTextSize(44); text.setColor(Color.WHITE);
                    c.save(); c.translate(dx, 0); if (Math.cos(time * 0.6f) < 0) c.scale(-1, 1);
                    c.drawText("🦆", 0, 10, text);
                    c.restore();
                    break;
                }
                case 4: {   // 风车
                    paint.setColor(Color.rgb(255, 255, 255));
                    path.reset(); path.moveTo(-26, 0); path.lineTo(26, 0); path.lineTo(14, -110); path.lineTo(-14, -110); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(239, 83, 80));
                    path.reset(); path.moveTo(-20, -108); path.lineTo(20, -108); path.lineTo(0, -132); path.close(); c.drawPath(path, paint);
                    c.save(); c.translate(0, -112); c.rotate(time * 60);
                    paint.setColor(Color.rgb(255, 236, 179));
                    for (int k = 0; k < 4; k++) { c.rotate(90); rect.set(-8, -70, 8, -6); c.drawRect(rect, paint); }
                    paint.setColor(Color.rgb(141, 110, 99)); c.drawCircle(0, 0, 8, paint);
                    c.restore();
                    break;
                }
                default: {   // 苹果树
                    paint.setColor(Color.rgb(121, 85, 72));
                    c.drawRect(-12, -40, 12, 70, paint);
                    paint.setColor(Color.rgb(102, 187, 106));
                    c.drawCircle(0, -80, 62, paint); c.drawCircle(-40, -50, 40, paint); c.drawCircle(40, -50, 40, paint);
                    paint.setColor(Color.rgb(229, 57, 53));
                    c.drawCircle(-24, -90, 9, paint); c.drawCircle(20, -60, 9, paint); c.drawCircle(30, -110, 9, paint); c.drawCircle(-40, -46, 9, paint);
                    break;
                }
            }
        }

        private void drawPlot(Canvas c, int i) {
            Plot p = plots[i];
            float cx = tx(i), cy = ty(i);
            float poke = p.pokeT < 0.4f ? (float) Math.sin(p.pokeT * 40) * 6 * (1 - p.pokeT / 0.4f) : 0;
            if (!p.owned) {   // 没买的草地：锁 + 价钱
                paint.setColor(Color.argb(150, 139, 195, 74));
                rect.set(X(cx - TS / 2 + poke), Y(cy - TS / 2), X(cx + TS / 2 + poke), Y(cy + TS / 2));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                emoji(c, "🔒", cx + poke, cy - 20, 44, 200);
                drawCoin(c, cx - 30 + poke, cy + 36, 15);
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(32 * s); text.setColor(coins >= plotPrice() ? Color.WHITE : Color.argb(170, 255, 255, 255));
                c.drawText(String.valueOf(plotPrice()), X(cx - 10 + poke), Y(cy + 47), text);
                text.setTextAlign(Paint.Align.CENTER);
                return;
            }
            float bk = p.buyT < 0.5f ? easeOutBack(p.buyT / 0.5f) : 1;
            c.save();
            c.scale(bk, bk, X(cx), Y(cy));
            paint.setColor(p.crop >= 0 && p.wet ? Color.rgb(93, 64, 55) : Color.rgb(141, 110, 99));
            rect.set(X(cx - TS / 2), Y(cy - TS / 2), X(cx + TS / 2), Y(cy + TS / 2));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setColor(Color.argb(40, 0, 0, 0));
            for (int r = 0; r < 3; r++) { rect.set(X(cx - TS / 2 + 14), Y(cy - 40 + r * 40), X(cx + TS / 2 - 14), Y(cy - 32 + r * 40)); c.drawRoundRect(rect, 4 * s, 4 * s, paint); }
            int st = stage(p);
            if (p.crop >= 0) {
                float grow = p.anim < 0.5f ? easeOutBack(p.anim / 0.5f) : 1;   // 换阶段时弹着长出来
                float sway = (float) Math.sin(time * 2 + i) * 3;
                c.save();
                c.translate(X(cx + poke), Y(cy + 40));
                c.rotate(sway);
                c.scale(s * grow, s * grow);
                // 两遍：先用深色把整株的轮廓描出来，再正常上色 → 统一的描边画风
                olPass = true;
                paint.setStyle(Paint.Style.FILL_AND_STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(OLW);
                drawCrop(c, p.crop, st, i);
                paint.setStyle(Paint.Style.FILL);
                olPass = false;
                drawCrop(c, p.crop, st, i);
                c.restore();
                if (thirsty(p)) {   // 口渴：水滴泡泡
                    float b = (float) Math.sin(time * 3 + i) * 6;
                    paint.setColor(Color.argb(230, 255, 255, 255));
                    c.drawCircle(X(cx + 46), Y(cy - 60 + b), 30 * s, paint);
                    emoji(c, "💧", cx + 46, cy - 60 + b, 36, 255);
                } else if (st < 3) {   // 正在长：小小的进度圈
                    float T = growT(p.crop), f = Math.min(1, p.g / T);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7 * s);
                    paint.setColor(Color.argb(90, 255, 255, 255));
                    c.drawCircle(X(cx + 52), Y(cy - 52), 18 * s, paint);
                    paint.setColor(Color.rgb(174, 234, 0));
                    rect.set(X(cx + 34), Y(cy - 70), X(cx + 70), Y(cy - 34));
                    c.drawArc(rect, -90, 360 * f, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else {   // 熟了：闪闪
                    float tw = (float) Math.abs(Math.sin(time * 3 + i));
                    text.setTextSize(30 * s); text.setColor(Color.argb((int) (255 * tw), 255, 255, 255));
                    c.drawText("✦", X(cx + 50), Y(cy - 44), text);
                    c.drawText("✦", X(cx - 52), Y(cy - 10), text);
                }
            }
            c.restore();
            // 浇水动画：水壶倾斜 + 水滴
            if (p.waterT < 0.9f) {
                float t = p.waterT / 0.9f;
                float tilt = t < 0.25f ? easeOutCubic(t / 0.25f) : t > 0.75f ? 1 - easeInCubic((t - 0.75f) / 0.25f) : 1;
                c.save();
                c.rotate(-40 * tilt, X(cx + 40), Y(cy - 80));
                emoji(c, "🚿", cx + 60, cy - 90, 64, 255);
                c.restore();
                if (t > 0.2f && t < 0.8f && random.nextFloat() < 0.7f) {
                    Bit b = bit(B_DROP, cx + 10 + (random.nextFloat() - 0.5f) * 60, cy - 70, Color.rgb(129, 212, 250));
                    if (b != null) { b.vy = 200; b.max = b.life = 0.4f; }
                }
            }
            // 种下：种子从上面掉下来
            if (p.plantT < 0.5f) {
                float t = p.plantT / 0.5f;
                float yy = cy - 120 + 150 * easeOutBounce(t);
                paint.setColor(Color.rgb(255, 224, 130));
                rect.set(X(cx - 8), Y(yy - 11), X(cx + 8), Y(yy + 11)); c.drawOval(rect, paint);
            }
            // 收获：作物蹦出来
            if (p.popT < 0.35f) {
                float t = p.popT / 0.35f;
                float yy = cy - 90 * easeOutBack(t);
                emoji(c, ICON[lastHarvest(i)], cx, yy, 70 * (1 + 0.3f * (float) Math.sin(t * Math.PI)), 255);
            }
        }

        private final int[] harvestedCrop = new int[NPLOT];
        private int lastHarvest(int i) { return harvestedCrop[i]; }

        private static final float OLW = 8;

        /** 描边那一遍统一用深色；上色那一遍用真颜色。 */
        private void col(int color) { paint.setColor(olPass ? Toon.OUTLINE : color); }

        /** 粗线：描边那一遍线更粗，画完把描边宽度还原。 */
        private void line(Canvas c, float x1, float y1, float x2, float y2, float w) {
            paint.setStrokeWidth(olPass ? w + OLW : w);
            c.drawLine(x1, y1, x2, y2, paint);
            paint.setStrokeWidth(OLW);
        }

        /** 果实上的小高光（只在上色那一遍画）。 */
        private void shine(Canvas c, float x, float y, float r) {
            if (olPass) return;
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(x, y, r, paint);
        }

        /** 作物：原点在地块下沿附近（根部）。 */
        private void drawCrop(Canvas c, int crop, int st, int seed) {
            int leaf = Color.rgb(102, 187, 106), leafDark = Color.rgb(56, 142, 60);
            if (st == 0) {   // 小土包 + 种子
                col(Color.rgb(121, 85, 72));
                rect.set(-30, -24, 30, 6); c.drawArc(rect, 180, 180, true, paint);
                col(Color.rgb(255, 224, 130));
                c.drawCircle(0, -20, 6, paint);
                return;
            }
            if (st == 1) {   // 小芽
                col(leafDark);
                line(c, 0, 0, 0, -40, 6);
                col(leaf);
                c.save(); c.rotate(-30, 0, -38); rect.set(0, -58, 40, -36); c.drawOval(rect, paint); c.restore();
                c.save(); c.rotate(30, 0, -38); rect.set(-40, -58, 0, -36); c.drawOval(rect, paint); c.restore();
                return;
            }
            switch (crop) {
                case 0:   // 胡萝卜：羽毛状叶子
                    col(leaf);
                    for (int k = -2; k <= 2; k++) { c.save(); c.rotate(k * 18, 0, -10); rect.set(-9, -90, 9, -10); c.drawOval(rect, paint); c.restore(); }
                    if (st == 3) {
                        col(Color.rgb(255, 152, 0));
                        path.reset(); path.moveTo(-24, -12); path.lineTo(24, -12); path.lineTo(0, 30); path.close(); c.drawPath(path, paint);
                        col(Color.rgb(255, 183, 77));
                        rect.set(-26, -22, 26, -4); c.drawOval(rect, paint);
                        shine(c, -12, -15, 4);
                    }
                    break;
                case 1:   // 玉米：高高的杆子
                    col(leafDark);
                    c.drawRect(-6, st == 3 ? -130 : -95, 6, 0, paint);
                    col(leaf);
                    c.save(); c.rotate(-40, 0, -40); rect.set(-8, -100, 8, -30); c.drawOval(rect, paint); c.restore();
                    c.save(); c.rotate(40, 0, -60); rect.set(-8, -120, 8, -50); c.drawOval(rect, paint); c.restore();
                    if (st == 3) {
                        for (int sd = -1; sd <= 1; sd += 2) {
                            col(Color.rgb(255, 213, 79));
                            rect.set(sd * 22 - 14, -100, sd * 22 + 14, -40); c.drawOval(rect, paint);
                            shine(c, sd * 22 - 5, -86, 4);
                            if (olPass) continue;
                            col(Color.rgb(174, 213, 129));
                            path.reset(); path.moveTo(sd * 8, -40); path.lineTo(sd * 36, -40); path.lineTo(sd * 22, -110); path.close();
                            c.save(); c.clipRect(sd > 0 ? sd * 22 : -60, -120, sd > 0 ? 60 : sd * 22, 0); c.drawPath(path, paint); c.restore();
                        }
                    }
                    break;
                case 2:   // 向日葵
                    col(leafDark);
                    c.drawRect(-5, -110, 5, 0, paint);
                    col(leaf);
                    rect.set(-40, -60, -4, -40); c.drawOval(rect, paint);
                    rect.set(4, -80, 40, -60); c.drawOval(rect, paint);
                    if (st == 3) {
                        float spin = (float) Math.sin(time * 1.2f + seed) * 10;
                        c.save(); c.rotate(spin, 0, -120);
                        col(Color.rgb(255, 202, 40));
                        for (int k = 0; k < 10; k++) {
                            double a = k * Math.PI / 5;
                            c.drawCircle((float) Math.cos(a) * 30, -120 + (float) Math.sin(a) * 30, 14, paint);
                        }
                        col(Color.rgb(121, 85, 72)); c.drawCircle(0, -120, 22, paint);
                        shine(c, -8, -128, 5);
                        c.restore();
                    } else {
                        col(leafDark); c.drawCircle(0, -112, 14, paint);
                    }
                    break;
                case 3:   // 草莓小丛
                    col(leaf);
                    c.drawCircle(-24, -26, 24, paint); c.drawCircle(24, -26, 24, paint); c.drawCircle(0, -46, 26, paint);
                    if (st == 3) {
                        for (int k = 0; k < 3; k++) {
                            float bx = -30 + k * 30, by = -14 - (k == 1 ? 28 : 0);
                            col(Color.rgb(229, 57, 53));
                            path.reset(); path.moveTo(bx - 12, by - 6); path.lineTo(bx + 12, by - 6); path.lineTo(bx, by + 16); path.close(); c.drawPath(path, paint);
                            c.drawCircle(bx, by - 6, 12, paint);
                            if (olPass) continue;
                            col(Color.rgb(255, 241, 118));
                            c.drawCircle(bx - 4, by - 4, 2, paint); c.drawCircle(bx + 4, by + 2, 2, paint);
                            shine(c, bx - 5, by - 10, 3);
                        }
                    } else {
                        col(Color.WHITE);
                        c.drawCircle(-20, -40, 7, paint); c.drawCircle(18, -30, 7, paint);
                    }
                    break;
                default:   // 南瓜藤
                    col(leaf);
                    c.drawCircle(-34, -20, 20, paint); c.drawCircle(36, -24, 22, paint);
                    col(leafDark);
                    line(c, -50, -10, 50, -14, 5);
                    float r = st == 3 ? 42 : 18;
                    col(st == 3 ? Color.rgb(255, 143, 0) : Color.rgb(174, 213, 129));
                    rect.set(-r * 1.2f, -r * 2, r * 1.2f, 0); c.drawOval(rect, paint);
                    if (!olPass) {
                        paint.setColor(Color.argb(60, 0, 0, 0));
                        rect.set(-r * 0.3f, -r * 2, r * 0.3f, 0); c.drawOval(rect, paint);
                    }
                    shine(c, -r * 0.6f, -r * 1.45f, r * 0.16f);
                    col(leafDark); c.drawRect(-4, -r * 2 - 12, 4, -r * 2 + 4, paint);
                    break;
            }
        }

        private void drawBuildings(Canvas c, float nt) {
            // 订单板
            float bx = BX[0], by = BY[0];
            oRR(bx - 70, by + 40, bx - 58, by + 110, 3, Color.rgb(141, 110, 99));
            oRR(bx + 58, by + 40, bx + 70, by + 110, 3, Color.rgb(141, 110, 99));
            oRR(bx - 105, by - 85, bx + 105, by + 60, 14, Color.rgb(188, 143, 98));
            for (int k = 0; k < 3; k++) {
                Order o = orders[k];
                float nx = bx - 64 + k * 64, ny = by - 10;
                float sl = o.slideT < 0.5f ? easeOutBack(o.slideT / 0.5f) : 1;
                c.save(); c.scale(sl, sl, X(nx), Y(ny));
                paint.setColor(canDeliver(o) ? Color.rgb(220, 237, 200) : Color.rgb(255, 253, 231));
                rect.set(X(nx - 28), Y(ny - 50), X(nx + 28), Y(ny + 50)); c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                for (int j = 0; j < o.n; j++) emoji(c, ICON[o.item[j]], nx, ny - 26 + j * 28, 24, 255);
                paint.setColor(Color.rgb(239, 83, 80)); c.drawCircle(X(nx), Y(ny - 48), 5 * s, paint);
                c.restore();
            }
            boolean any = false;
            for (Order o : orders) if (canDeliver(o)) any = true;
            if (any) {
                float b = (float) Math.abs(Math.sin(time * 4)) * 8;
                emoji(c, "✅", bx + 92, by - 92 - b, 40, 255);
            }
            // 小商店
            bx = BX[1]; by = BY[1];
            oRR(bx - 95, by - 30, bx + 95, by + 90, 6, Color.rgb(255, 236, 179));
            oRR(bx - 105, by + 30, bx + 105, by + 52, 6, Color.rgb(188, 143, 98));
            ol.setStrokeWidth(7 * s);
            rect.set(X(bx - 110), Y(by - 90), X(bx + 112), Y(by - 30)); c.drawRect(rect, ol);
            for (int k = 0; k < 6; k++) {   // 条纹遮阳棚，边缘轻轻飘
                paint.setColor(k % 2 == 0 ? Color.rgb(239, 83, 80) : Color.WHITE);
                float wx = bx - 110 + k * 37;
                rect.set(X(wx), Y(by - 90), X(wx + 37), Y(by - 30)); c.drawRect(rect, paint);
                float wv = (float) Math.sin(time * 2 + k) * 3;
                rect.set(X(wx), Y(by - 48 + wv), X(wx + 37), Y(by - 14 + wv)); c.drawArc(rect, 0, 180, true, paint);
            }
            emoji(c, "🛒", bx - 40, by + 10, 46, 255);
            shopChick.shadow = false;
            shopChick.draw(c, X(bx + 40), Y(by + 36), 62 * s);
            // 鸡舍
            bx = BX[2]; by = BY[2];
            oRR(bx - 105, by + 30, bx + 105, by + 100, 16, Color.rgb(255, 204, 128));
            oRR(bx - 100, by - 50, bx - 10, by + 30, 4, Color.rgb(239, 154, 154));
            path.reset(); path.moveTo(X(bx - 115), Y(by - 45)); path.lineTo(X(bx + 5), Y(by - 45)); path.lineTo(X(bx - 55), Y(by - 100)); path.close();
            oPath(Color.rgb(198, 40, 40));
            oRR(bx - 72, by - 20, bx - 38, by + 30, 16, nt > 0.3f ? Color.rgb(255, 241, 118) : Color.rgb(93, 64, 55));
            // 牛棚
            bx = BX[3]; by = BY[3];
            oRR(bx - 105, by + 30, bx + 105, by + 100, 16, Color.rgb(200, 230, 201));
            oRR(bx, by - 50, bx + 100, by + 30, 4, Color.rgb(211, 47, 47));
            path.reset(); path.moveTo(X(bx - 10), Y(by - 45)); path.lineTo(X(bx + 110), Y(by - 45)); path.lineTo(X(bx + 50), Y(by - 100)); path.close();
            oPath(Color.rgb(183, 28, 28));
            paint.setColor(Color.WHITE); paint.setStrokeWidth(5 * s);
            c.drawLine(X(bx + 25), Y(by - 20), X(bx + 75), Y(by + 30), paint);
            c.drawLine(X(bx + 75), Y(by - 20), X(bx + 25), Y(by + 30), paint);
            // 动物（共享角色库的小鸡 / 奶牛）
            for (Animal a : animals) {
                float ay = animalY(a), hop = a.hopT < 0.45f ? -40 * (float) Math.sin(Math.PI * a.hopT / 0.45f) : 0;
                a.k.draw(c, X(a.x), Y(ay + 30 + hop), (a.kind == 0 ? 82 : 116) * s);
                if (a.prog >= prodT(a.kind)) {   // 做好了：头顶冒出蛋 / 奶
                    float b = (float) Math.sin(time * 3 + a.x) * 5;
                    float by2 = ay - (a.kind == 0 ? 66 : 94) + b;
                    ol.setStrokeWidth(5 * s);
                    c.drawCircle(X(a.x), Y(by2), 24 * s, ol);
                    paint.setColor(Color.argb(240, 255, 255, 255));
                    c.drawCircle(X(a.x), Y(by2), 24 * s, paint);
                    emoji(c, a.kind == 0 ? "🥚" : "🥛", a.x, by2, 30, 255);
                }
            }
            if (count(0) == 0) { iconHen.alpha = 0.45f; iconHen.draw(c, X(BX[2] + 40), Y(BY[2] + 92), 70 * s); iconHen.alpha = 1; }
            if (count(1) == 0) { iconCow.alpha = 0.4f; iconCow.draw(c, X(BX[3] - 50), Y(BY[3] + 96), 96 * s); iconCow.alpha = 1; }
            // 卖菜小推车
            bx = BX[4]; by = BY[4];
            oRR(bx - 100, by - 20, bx + 100, by + 40, 12, Color.rgb(161, 136, 127));
            for (int sd = -1; sd <= 1; sd += 2) {
                ol.setStrokeWidth(6 * s);
                c.drawCircle(X(bx + sd * 60), Y(by + 50), 22 * s, ol);
                paint.setColor(Color.rgb(121, 85, 72));
                c.drawCircle(X(bx + sd * 60), Y(by + 50), 22 * s, paint);
                paint.setColor(Color.rgb(188, 170, 164));
                c.drawCircle(X(bx + sd * 60), Y(by + 50), 9 * s, paint);
            }
            int shown = 0;
            for (int k = 0; k < NITEM && shown < 4; k++) if (inv[k] > 0) { emoji(c, ICON[k], bx - 60 + shown * 40, by - 30, 40, 255); shown++; }
            drawCoin(c, bx + 80, by - 50, 20);
        }

        private void drawCursor(Canvas c) {
            if (card != C_NONE) return;
            float pulse = 1 + 0.03f * (float) Math.sin(time * 6);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8 * s);
            paint.setColor(Color.rgb(255, 235, 59));
            rect.set(X(curX - curW / 2 * pulse), Y(curY - curH / 2 * pulse), X(curX + curW / 2 * pulse), Y(curY + curH / 2 * pulse));
            c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            paint.setStrokeWidth(16 * s);
            c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawHint(Canvas c) {
            if (card != C_NONE || panel != P_NONE || hint < 0) return;
            if (idleT < (baby ? 1.5f : 6f) || hint == cur) return;
            float a = Math.min(1, (idleT - (baby ? 1.5f : 6f)) * 2);
            float b = (float) Math.abs(Math.sin(time * 4)) * 22;
            emoji(c, "👇", tx(hint), ty(hint) - (hint < NPLOT ? 100 : 140) - b, 64, (int) (255 * a));
        }

        private void drawCoin(Canvas c, float x, float y, float r) {
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(x), Y(y), (r + Math.max(1.5f, r * 0.12f)) * s, paint);
            paint.setColor(Color.rgb(255, 160, 0));
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(x), Y(y), r * 0.78f * s, paint);
            paint.setColor(Color.rgb(255, 160, 0));
            rect.set(X(x - r * 0.15f), Y(y - r * 0.45f), X(x + r * 0.15f), Y(y + r * 0.45f));
            c.drawRoundRect(rect, r * 0.1f * s, r * 0.1f * s, paint);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(X(x - r * 0.42f), Y(y - r * 0.42f), r * 0.16f * s, paint);
        }

        private void drawFlies(Canvas c) {
            for (Fly f : flies) {
                if (!f.on || f.t < f.delay) continue;
                float t = Math.min(1, (f.t - f.delay) / f.dur);
                float e = easeInOutCubic(t);
                float x = f.x0 + (f.x1 - f.x0) * e;
                float y = f.y0 + (f.y1 - f.y0) * e - 160 * (float) Math.sin(Math.PI * e);
                float k = 1 - 0.35f * e;
                if (f.coin) drawCoin(c, x, y, 20 * k);
                else emoji(c, ICON[f.item], x, y, 64 * k, 255);
            }
        }

        private void drawBits(Canvas c) {
            for (Bit b : bits) {
                if (!b.on) continue;
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.6f));
                if (b.type == B_DROP) {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    rect.set(X(b.x - 5), Y(b.y - 12), X(b.x + 5), Y(b.y + 5)); c.drawOval(rect, paint);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 7 * s, paint);
                }
            }
        }


        private void emoji(Canvas c, String e, float x, float y, float size, int a) {
            text.setTextSize(size * s);
            text.setColor(Color.argb(a, 255, 255, 255));
            c.drawText(e, X(x), Y(y) + size * 0.36f * s, text);
        }

        private void drawHud(Canvas c) {
            float cy = INV_Y;
            // 金币：固定宽度胶囊，等宽数字靠左
            float k = 1 + 0.08f * (float) Math.sin(coinPulse * Math.PI);
            ui.pill(c, 30, cy - 32, 240, "", String.valueOf(Math.round(shownCoins)), 0xFFFFA726, coinPulse);
            c.save(); c.scale(k, k, X(150), Y(cy));
            drawCoin(c, 62, cy, 20);
            c.restore();
            // 篮子：7 格固定位置
            ui.panel(c, invX(0) - 56, cy - 34, invX(6) + 56, cy + 34, 34, 0xFF8BC34A);
            for (int i = 0; i < NITEM; i++) {
                int n = inv[i] - inFlight[i];
                float pk = 1 + 0.08f * (float) Math.sin(invPulse[i] * Math.PI);
                c.save(); c.scale(pk, pk, X(invX(i)), Y(cy));
                emoji(c, ICON[i], invX(i) - 22, cy, 36, n > 0 ? 255 : 90);
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(30 * s); text.setColor(n > 0 ? Color.WHITE : Color.argb(110, 255, 255, 255));
                c.drawText(String.valueOf(Math.min(99, n)), X(invX(i) + 2), Y(cy + 11), text);
                c.restore();
            }
            // 交了几张订单
            text.setTextAlign(Paint.Align.CENTER);
            ui.pill(c, W - 230, cy - 32, 200, "★", String.valueOf(ordersDone), 0xFFFFB300, starPulse);
            if (baby) ui.pill(c, 30, cy + 42, 250, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        // ---- 面板

        private float orderCardX(int k) { return W / 2 + (k - 1) * 330; }
        private float sellTileX(int k) { return W / 2 + (k - 3) * 150; }

        private void drawPanel(Canvas c, int w, int h) {
            float t = panelT;
            paint.setColor(Color.argb((int) (100 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float shake = panelShake < 0.35f ? (float) Math.sin(panelShake * 50) * 10 * (1 - panelShake / 0.35f) : 0;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(W / 2), Y(470));
            float pw = panel == P_SELL ? 1160 : panel == P_SHOP ? 1060 : 1060, ph = panel == P_SHOP ? 540 : 420;
            ui.panel(c, W / 2 - pw / 2, 470 - ph / 2, W / 2 + pw / 2, 470 + ph / 2, 44, 0xFFFFF8E1);
            String head = panel == P_SEED ? "🌱" : panel == P_ORDER ? "📋" : panel == P_SHOP ? "🏪" : "💰";
            ol.setStrokeWidth(7 * s);
            c.drawCircle(X(W / 2), Y(470 - ph / 2), 52 * s, ol);
            paint.setColor(Color.rgb(139, 195, 74));
            c.drawCircle(X(W / 2), Y(470 - ph / 2), 52 * s, paint);
            emoji(c, head, W / 2, 470 - ph / 2, 56, 255);
            switch (panel) {
                case P_SEED:
                    for (int i = 0; i < NCROP; i++) {
                        float x = W / 2 + (i - 2) * 190;
                        boolean un = seedUnlocked(i), afford = coins >= seedCost(i);
                        tile(c, x + (i == pcol ? shake : 0), 470, i == pcol, !un);
                        if (un) {
                            emoji(c, ICON[i], x, 440, 76, afford ? 255 : 120);
                            priceTag(c, x, 520, seedCost(i), afford);
                        } else {
                            emoji(c, "🔒", x, 440, 56, 220);
                            text.setTextSize(30 * s); text.setColor(Color.rgb(120, 120, 120));
                            c.drawText("★" + SEED_UNLOCK[i], X(x), Y(530), text);
                        }
                    }
                    break;
                case P_ORDER:
                    for (int k = 0; k < 3; k++) {
                        Order o = orders[k];
                        float x = orderCardX(k) + (k == pcol ? shake : 0);
                        float sl = o.slideT < 0.5f ? easeOutBack(o.slideT / 0.5f) : 1;
                        c.save(); c.scale(sl, sl, X(x), Y(470));
                        boolean can = canDeliver(o), on = k == pcol;
                        float sc = on ? 1.06f : 1;
                        c.save(); c.scale(sc, sc, X(x), Y(470));
                        paint.setColor(can ? Color.rgb(220, 237, 200) : Color.WHITE);
                        rect.set(X(x - 145), Y(330), X(x + 145), Y(620)); c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                        if (on) {
                            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8 * s); paint.setColor(Color.rgb(255, 193, 7));
                            c.drawRoundRect(rect, 26 * s, 26 * s, paint); paint.setStyle(Paint.Style.FILL);
                        }
                        for (int j = 0; j < o.n; j++) {
                            float yy = 380 + j * 64;
                            emoji(c, ICON[o.item[j]], x - 70, yy, 50, 255);
                            int have = Math.min(inv[o.item[j]], o.need[j]);
                            text.setTextAlign(Paint.Align.LEFT);
                            text.setTextSize(40 * s);
                            text.setColor(have >= o.need[j] ? Color.rgb(56, 142, 60) : Color.rgb(120, 110, 100));
                            c.drawText(have + "/" + o.need[j], X(x - 30), Y(yy + 14), text);
                            text.setTextAlign(Paint.Align.CENTER);
                        }
                        drawCoin(c, x - 40, 580, 20);
                        text.setTextAlign(Paint.Align.LEFT);
                        text.setTextSize(38 * s); text.setColor(Color.rgb(255, 143, 0));
                        c.drawText(String.valueOf(o.reward), X(x - 12), Y(593), text);
                        text.setTextAlign(Paint.Align.CENTER);
                        if (can) emoji(c, "✅", x + 110, 350, 44, 255);
                        c.restore();
                        c.restore();
                    }
                    break;
                case P_SHOP:
                    for (int i = 0; i < 2; i++) {
                        float x = W / 2 + (i - 0.5f) * 220;
                        boolean max = count(i) >= animalMax(i), afford = coins >= animalPrice(i);
                        tile(c, x + (prow == 0 && i == pcol ? shake : 0), 360, prow == 0 && i == pcol, false);
                        Critter ic = i == 0 ? iconHen : iconCow;
                        ic.alpha = max || !afford ? 0.55f : 1;
                        ic.pose = prow == 0 && i == pcol ? Toon.HAPPY : Toon.IDLE;
                        ic.draw(c, X(x), Y(i == 0 ? 372 : 378), (i == 0 ? 92 : 104) * s);
                        ic.alpha = 1;
                        if (max) emoji(c, "✅", x, 410, 40, 255);
                        else priceTag(c, x, 410, animalPrice(i), afford);
                        text.setTextSize(26 * s); text.setColor(Color.rgb(140, 120, 100));
                        c.drawText(count(i) + "/" + animalMax(i), X(x + 62), Y(300), text);
                    }
                    for (int i = 0; i < 6; i++) {
                        float x = W / 2 + (i - 2.5f) * 165;
                        boolean own = (decor & (1 << i)) != 0, afford = coins >= DECOR_COST[i];
                        tile(c, x + (prow == 1 && i == pcol ? shake : 0), 590, prow == 1 && i == pcol, false);
                        c.save();
                        float dk = i == 1 ? 0.12f : i == 0 ? 0.13f : 0.36f;
                        c.translate(X(x), Y(570 + (i == 4 ? 30 : i == 5 ? 20 : i == 2 ? 20 : 0)));
                        c.scale(s * dk, s * dk);
                        drawDecor(c, i);
                        c.restore();
                        if (own) emoji(c, "✅", x, 640, 36, 255);
                        else priceTag(c, x, 640, DECOR_COST[i], afford);
                    }
                    break;
                case P_SELL:
                    for (int i = 0; i < NITEM; i++) {
                        float x = sellTileX(i);
                        int n = inv[i] - inFlight[i];
                        float pk = 1 + 0.08f * (float) Math.sin(invPulse[i] * Math.PI);
                        c.save(); c.scale(pk, pk, X(x), Y(470));
                        tile(c, x + (i == pcol ? shake : 0), 470, i == pcol, n <= 0);
                        emoji(c, ICON[i], x, 430, 64, n > 0 ? 255 : 90);
                        text.setTextSize(34 * s); text.setColor(n > 0 ? Color.rgb(93, 64, 55) : Color.rgb(170, 170, 170));
                        c.drawText("×" + n, X(x), Y(492), text);
                        priceTag(c, x, 530, SELL[i], n > 0);
                        c.restore();
                    }
                    break;
            }
            c.restore();
        }

        private void tile(Canvas c, float x, float y, boolean on, boolean dim) {
            float k = on ? 1.1f : 1f;
            c.save(); c.scale(k, k, X(x), Y(y));
            paint.setColor(dim ? Color.rgb(224, 224, 224) : Color.WHITE);
            rect.set(X(x - 72), Y(y - 95), X(x + 72), Y(y + 95)); c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            if (on) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8 * s); paint.setColor(Color.rgb(255, 193, 7));
                c.drawRoundRect(rect, 28 * s, 28 * s, paint); paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

        private void priceTag(Canvas c, float x, float y, int price, boolean afford) {
            drawCoin(c, x - 26, y - 10, 15);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(32 * s); text.setColor(afford ? Color.rgb(255, 143, 0) : Color.rgb(176, 176, 176));
            c.drawText(String.valueOf(price), X(x - 6), Y(y + 1), text);
            text.setTextAlign(Paint.Align.CENTER);
        }

        private void drawNewSeed(Canvas c, int w, int h) {
            float t = newSeedT;
            float in = easeOutBack(Math.min(1, t / 0.45f)), out = t > 2.0f ? easeInCubic(Math.min(1, (t - 2.0f) / 0.4f)) : 0;
            float k = in * (1 - out);
            paint.setColor(Color.argb((int) (90 * (1 - out) * Math.min(1, t * 3)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            c.save(); c.scale(k, k, X(W / 2), Y(420));
            paint.setColor(Color.argb(90, 255, 241, 118));
            for (int i = 0; i < 12; i++) {
                c.save(); c.rotate(i * 30 + time * 25, X(W / 2), Y(420));
                path.reset(); path.moveTo(X(W / 2 - 20), Y(420)); path.lineTo(X(W / 2 + 20), Y(420)); path.lineTo(X(W / 2), Y(190)); path.close();
                c.drawPath(path, paint);
                c.restore();
            }
            paint.setColor(Color.WHITE); c.drawCircle(X(W / 2), Y(420), 130 * s, paint);
            emoji(c, ICON[newSeed], W / 2, 420, 140, 255);
            text.setTextSize(58 * s); text.setColor(Color.rgb(255, 213, 79));
            c.drawText("新种子！", X(W / 2), Y(620), text);
            c.restore();
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            float ch = 560, top = H / 2 - ch / 2;
            ui.beginCard(c, t, 860, ch, 0xFF7CB342);
            ui.title(c, card == C_TITLE ? "开心小农场" : "休息一下", W / 2, top + 120, 80, 0xFF689F38);
            // 母鸡和奶牛站两边，中间一排蹦蹦跳的作物
            cardHen.draw(c, X(W / 2 - 330), Y(top + 260), 110 * s);
            cardCow.draw(c, X(W / 2 + 330), Y(top + 262), 130 * s);
            for (int i = 0; i < 5; i++) {
                float bounce = (float) Math.abs(Math.sin(time * 3 + i * 0.6f)) * 14;
                emoji(c, ICON[i], W / 2 + (i - 2) * 90, top + 215 - bounce, 60, 255);
            }
            float pulse = 0.85f + 0.15f * (float) Math.sin(time * 4);
            ui.button(c, W / 2, top + 365, 300, 84, card == C_TITLE ? "OK 开始" : "OK 继续", 0xFF7CB342, pulse);
            if (card == C_PAUSE) ui.hints(c, top + ch - 50, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), "返回 退出");
            else ui.hints(c, top + ch - 50, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
            ui.endCard(c);
        }

    }
}
