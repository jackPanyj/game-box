package com.jack.tvshop;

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
import java.util.Iterator;
import java.util.Random;

/**
 * 小小超市：小朋友当收银员。小动物客人把东西放上柜台，扫码“滴”一声，收银机上显示一共多少钱。
 * 💛 帮客人付钱：从下面的钱包里选硬币 / 纸币放进托盘，凑够价钱就行。
 * 🔄 找零：客人给了一张大钞，从收银抽屉里拿出该找的钱。
 * ◀ ▶ 选钱，OK 放进托盘；最右边的 ↶ 把最后一个拿回来。放多了会自己弹回去，没有失败，只是星星少一点。
 * 6 关：1~5 元 → 1~10 元 → 20 元以内 → 找零 → 50 元以内 → 100 元以内，每关 5 位客人。
 * 宝宝模式（KidCare.baby()）：只数东西不算钱。按 OK 一件件扫码，屏幕上一颗颗点亮小圆点，再从三张数字卡里选出一共几件。进度、星星单独存。
 */
public class ShopActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, CLEAR = 2, PAUSE = 3;
        // 一位客人的流程
        private static final int ARRIVE = 0, SCAN = 1, HAND = 2, TASK = 3, BSCAN = 4, PICK = 5, DONE = 6, LEAVE = 7;
        private static final int ROUNDS = 5;

        private static final String[] GOODS = {"🍎", "🍌", "🍞", "🥛", "🍪", "🍬", "🍉", "🍇", "🥕", "🍦", "🍩", "🍰",
                "🥚", "🍅", "🍓", "🍊", "🍋", "🧀", "🎈", "⚽", "📚", "✏", "🎁", "🍭"};

        // 普通关：最多几件、单件最贵、总价上限、找零概率、能用的钱
        private static final int[] L_ITEMS = {1, 1, 2, 1, 3, 3};
        private static final int[] L_EACH = {5, 10, 12, 9, 25, 45};
        private static final int[] L_MAX = {5, 10, 20, 9, 50, 100};
        private static final float[] L_CHANGE = {0, 0, 0, 1, 0.35f, 0.5f};
        private static final int[][] L_DENOM = {{1, 5}, {1, 5, 10}, {1, 5, 10, 20}, {1, 5}, {1, 5, 10, 20, 50}, {1, 5, 10, 20, 50, 100}};
        private static final String[] L_NAME = {"1~5 元", "1~10 元", "20 元以内", "找零钱", "50 元以内", "100 元以内"};
        // 宝宝关：最少几件 ~ 最多几件
        private static final int[] B_MIN = {1, 1, 2, 3}, B_MAX = {3, 5, 7, 10};

        static final class Good { int icon, price; float x, y, fx, fy, tx, ty, t, dur; int st; }
        static final class Money { int v; float x, y, fx, fy, tx, ty, t; int st; float rot; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Good> goods = new ArrayList<>();
        private final ArrayList<Money> tray = new ArrayList<>();
        private final ArrayList<Money> flying = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String sfx_ = baby ? "_baby" : "";
        private final int levels = baby ? B_MIN.length : L_ITEMS.length;

        private int state = TITLE, level, unlocked, round, phase, mistakes, roundMistakes, customer, total, paid, target, sel, scanned, pickSel, lastStars;
        private int[] denom = {1, 5};
        private int[] cards = new int[3];
        private boolean change, newBest;
        private float time, cardT, phaseT, custX, shownTotal, totalPulse, selX, hintT, laser, cardShake, sumPulse, drawerOpen, happyT;
        private final int[] stars;
        private Shader wall, counter;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("shop", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.max(1, Math.min(levels, prefs.getInt("unlocked" + sfx_, 1)));
            stars = new int[levels];
            for (int i = 0; i < levels; i++) stars[i] = prefs.getInt("star" + i + sfx_, 0);
            level = unlocked - 1;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void startLevel() {
            state = PLAY; round = 0; mistakes = 0;
            if (!baby) denom = L_DENOM[level];
            if (musicOn && music != null) music.restart();
            sound(Sfx.BELL);
            nextCustomer();
        }

        private void nextCustomer() {
            goods.clear(); tray.clear(); flying.clear();
            customer = random.nextInt(6);
            total = 0; shownTotal = 0; roundMistakes = 0; scanned = 0; hintT = 0; sel = 0; selX = 0; drawerOpen = 0; happyT = 0;
            int n;
            if (baby) {
                n = B_MIN[level] + random.nextInt(B_MAX[level] - B_MIN[level] + 1);
                int icon = random.nextInt(GOODS.length);
                for (int i = 0; i < n; i++) {   // 宝宝模式：同一种或两种东西，好数
                    Good g = new Good();
                    g.icon = i % 3 == 2 ? (icon + 3) % GOODS.length : icon;
                    goods.add(g);
                }
            } else {
                n = 1 + random.nextInt(L_ITEMS[level]);
                int max = L_MAX[level], each = L_EACH[level];
                int left = max;
                for (int i = 0; i < n; i++) {
                    int remainItems = n - i - 1;
                    int hi = Math.min(each, left - remainItems);
                    if (hi < 1) break;
                    int lo = level >= 4 && i == 0 ? Math.min(hi, 6) : 1;
                    Good g = new Good();
                    g.icon = random.nextInt(GOODS.length);
                    g.price = lo + random.nextInt(hi - lo + 1);
                    left -= g.price;
                    goods.add(g);
                }
                int sum = 0;
                for (Good g : goods) sum += g.price;
                change = random.nextFloat() < L_CHANGE[level];
                paid = 0;
                if (change) {
                    int[] notes = {5, 10, 20, 50, 100};
                    for (int v : notes) if (v > sum) { paid = v; break; }
                    if (paid == 0 || paid - sum > 99) change = false;
                    if (level == 3) paid = 10;   // 找零关：都是给 10 块
                }
                target = change ? paid - sum : sum;
            }
            // 东西先放在柜台右边排队
            for (int i = 0; i < goods.size(); i++) {
                Good g = goods.get(i);
                float qx = 1000 + (i % 5) * 92, qy = 575 - (i / 5) * 80;
                g.fx = qx; g.fy = 300; g.tx = qx; g.ty = qy; g.x = qx; g.y = -100; g.t = -0.12f * i; g.dur = 0.5f; g.st = 0;
            }
            phase = ARRIVE; phaseT = 0; custX = 1800;
        }

        private void setPhase(int p) { phase = p; phaseT = 0; }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == CLEAR) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                boolean lr = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
                if (repeat > 0 && !lr) return true;
                if (phase == TASK) {
                    int n = denom.length + 1;
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT && sel > 0) { sel--; sound(Sfx.MOVE); }
                    else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && sel < n - 1) { sel++; sound(Sfx.MOVE); }
                    else if (isOk(k)) tapDrawer();
                    return true;
                }
                if (phase == BSCAN) {
                    if (isOk(k)) scanNext();
                    return true;
                }
                if (phase == PICK) {
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT && pickSel > 0) { pickSel--; sound(Sfx.MOVE); }
                    else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && pickSel < 2) { pickSel++; sound(Sfx.MOVE); }
                    else if (isOk(k) && phaseT > 0.5f) pick();
                    return true;
                }
                return true;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE && cardT > 0.3f) startLevel();
                else if (state == CLEAR && cardT > 0.5f) {
                    if (level < levels - 1 && level + 1 < unlocked) level++;
                    startLevel();
                } else if (state == PAUSE) { state = PLAY; lastFrame = 0; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == TITLE && level > 0) { level--; sound(Sfx.MOVE); }
                    else if (state == PAUSE) startLevel();
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && level < unlocked - 1) { level++; sound(Sfx.MOVE); }
                    return true;
            }
            return false;
        }

        private int traySum() {
            int s = 0;
            for (Money m : tray) s += m.v;
            for (Money m : flying) if (m.st == 0) s += m.v;
            return s;
        }

        private float slotX(int i) {
            int n = denom.length + 1;
            float gap = Math.min(190, 1300f / n);
            return 800 + (i - (n - 1) / 2f) * gap;
        }

        private static final float SLOT_Y = 815;

        private void tapDrawer() {
            hintT = 0;
            if (sel == denom.length) {   // 撤回最后一个
                if (tray.isEmpty()) { sound(Sfx.OOPS); return; }
                Money m = tray.remove(tray.size() - 1);
                sendBack(m);
                sound(Sfx.BACK);
                return;
            }
            int v = denom[sel];
            Money m = new Money();
            m.v = v; m.fx = slotX(sel); m.fy = SLOT_Y; m.x = m.fx; m.y = m.fy; m.t = 0; m.st = 0;
            m.rot = (random.nextFloat() - 0.5f) * 14;
            int idx = 0;
            for (Money o : tray) if (o.v == v) idx++;
            for (Money o : flying) if (o.v == v && o.st == 0) idx++;
            placeInTray(m, v, idx);
            flying.add(m);
            sound(v < 5 ? Sfx.COIN : Sfx.NOTE);
            sumPulse = 1;
        }

        /** 托盘里按面额一列一列摞起来。 */
        private void placeInTray(Money m, int v, int idx) {
            int col = 0;
            for (int i = 0; i < denom.length; i++) if (denom[i] == v) col = i;
            float left = 800 - (denom.length - 1) * 60;
            m.tx = left + col * 120; m.ty = 680 - Math.min(idx, 12) * (v < 5 ? 11 : 9);
        }

        private void sendBack(Money m) {
            m.st = 2; m.fx = m.x; m.fy = m.y; m.t = 0;
            int col = 0;
            for (int i = 0; i < denom.length; i++) if (denom[i] == m.v) col = i;
            m.tx = slotX(col); m.ty = SLOT_Y;
            flying.add(m);
        }

        private void checkTray() {
            int sum = 0;
            for (Money m : tray) sum += m.v;
            if (sum == target) {
                setPhase(DONE);
                happyT = 0;
                sound(Sfx.RIGHT);
                pop(800, 480, "正好！", Color.rgb(255, 193, 7), 80, 1.4f);
                sparkle(800, 640, 16, Color.rgb(255, 241, 118));
            } else if (sum > target) {
                mistakes++; roundMistakes++;
                Money m = tray.remove(tray.size() - 1);
                sendBack(m);
                pop(800, 520, "多啦，拿回一个", Color.WHITE, 52, 1.3f);
                sound(Sfx.OOPS);
            }
        }

        private void scanNext() {
            if (scanned >= goods.size()) return;
            Good g = goods.get(scanned);
            if (g.st != 1) return;   // 上一件还在路上
            moveToScanner(g);
        }

        private void moveToScanner(Good g) {
            g.st = 2; g.fx = g.x; g.fy = g.y; g.tx = SCAN_X; g.ty = 585; g.t = 0; g.dur = 0.35f;
        }

        private void pick() {
            int n = goods.size();
            if (cards[pickSel] == n) {
                setPhase(DONE);
                happyT = 0;
                sound(Sfx.RIGHT);
                pop(800, 430, n + " 个！", Color.rgb(255, 193, 7), 90, 1.4f);
                sparkle(cardX(pickSel), 720, 16, Color.rgb(255, 241, 118));
            } else {
                mistakes++; roundMistakes++;
                cardShake = 1;
                pop(800, 560, "再数数看 👀", Color.WHITE, 52, 1.3f);
                sound(Sfx.OOPS);
            }
        }

        private float cardX(int i) { return 800 + (i - 1) * 300; }

        private void finishRound() {
            round++;
            if (round >= ROUNDS) {
                state = CLEAR; cardT = -0.2f;
                int st = mistakes == 0 ? 3 : mistakes <= 2 ? 2 : 1;
                if (baby) st = Math.max(2, st);
                lastStars = st;
                newBest = st > stars[level];
                if (newBest) { stars[level] = st; prefs.edit().putInt("star" + level + sfx_, st).apply(); }
                if (level + 1 < levels && unlocked < level + 2) { unlocked = level + 2; prefs.edit().putInt("unlocked" + sfx_, unlocked).apply(); }
                if (music != null) music.pause();
                sound(Sfx.STAR);
            } else nextCustomer();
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

        private static final float SCAN_X = 760;

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            totalPulse = Math.max(0, totalPulse - dt * 3);
            sumPulse = Math.max(0, sumPulse - dt * 4);
            cardShake = Math.max(0, cardShake - dt * 2.5f);
            laser = Math.max(0, laser - dt * 3);
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; if (b.life <= 0) it.remove();
            }
            if (state != PLAY) return;
            phaseT += dt;
            happyT += dt;
            shownTotal += (total - shownTotal) * Math.min(1, dt * 10);
            if (Math.abs(total - shownTotal) < 0.5f) shownTotal = total;
            selX += (sel - selX) * Math.min(1, dt * 14);
            boolean drawerWanted = phase == TASK || phase == PICK;
            drawerOpen += ((drawerWanted ? 1 : 0) - drawerOpen) * Math.min(1, dt * 7);

            // 客人走进来 / 走出去
            float custTarget = phase == LEAVE ? -300 : 1300;
            custX += (custTarget - custX) * Math.min(1, dt * (phase == LEAVE ? 2.5f : 3.2f));

            // 东西的动画
            for (int i = 0; i < goods.size(); i++) {
                Good g = goods.get(i);
                if (g.st == 0) {   // 从客人篮子里跳到柜台上
                    if (phase == ARRIVE && phaseT < 0.7f) continue;
                    g.t += dt / g.dur;
                    if (g.t > 0) {
                        float e = Math.min(1, g.t);
                        g.x = g.fx + (g.tx - g.fx) * easeOutCubic(e);
                        g.y = g.fy + (g.ty - g.fy) * easeOutBounce(e) - (float) Math.sin(e * Math.PI) * 60;
                        if (g.t >= 1) { g.st = 1; g.x = g.tx; g.y = g.ty; sound(Sfx.SLIDE); }
                    }
                } else if (g.st == 2 || g.st == 3) {
                    g.t = Math.min(1, g.t + dt / g.dur);
                    float e = easeInOutCubic(g.t);
                    g.x = g.fx + (g.tx - g.fx) * e;
                    g.y = g.fy + (g.ty - g.fy) * e - (g.st == 3 ? (float) Math.sin(g.t * Math.PI) * 40 : 0);
                    if (g.t >= 1) {
                        if (g.st == 2) {   // 到扫码器上：滴！
                            laser = 1;
                            sound(baby ? Sfx.COUNT : Sfx.BEEP);
                            scanned++;
                            if (!baby) { total += g.price; totalPulse = 1; }
                            else { totalPulse = 1; pop(SCAN_X, 450, "" + scanned, Color.rgb(255, 193, 7), 70, 0.8f); }
                            g.st = 3; g.fx = g.x; g.fy = g.y;
                            int bi = scanned - 1;
                            g.tx = 95 + (bi % 5) * 66; g.ty = 615 + (bi / 5) * 72; g.t = 0; g.dur = 0.4f;
                        } else g.st = 4;
                    }
                }
            }
            // 钱的动画：从抽屉划个弧线飞进托盘，或者飞回去
            for (Iterator<Money> it = flying.iterator(); it.hasNext(); ) {
                Money m = it.next();
                m.t = Math.min(1, m.t + dt / 0.45f);
                float e = easeInOutCubic(m.t);
                m.x = m.fx + (m.tx - m.fx) * e;
                m.y = m.fy + (m.ty - m.fy) * e - (float) Math.sin(m.t * Math.PI) * 90;
                if (m.t >= 1) {
                    it.remove();
                    m.x = m.tx; m.y = m.ty;
                    if (m.st == 0) { m.st = 1; tray.add(m); if (phase == TASK) checkTray(); }
                }
            }

            switch (phase) {
                case ARRIVE: {
                    boolean landed = true;
                    for (Good g : goods) if (g.st == 0) landed = false;
                    if (landed && phaseT > 1.0f) setPhase(baby ? BSCAN : SCAN);
                    break;
                }
                case SCAN: {   // 一件一件自动扫码
                    boolean busy = false;
                    for (Good g : goods) if (g.st == 2) busy = true;
                    if (!busy && scanned < goods.size() && phaseT > 0.3f) {
                        Good g = goods.get(scanned);
                        if (g.st == 1) { moveToScanner(g); phaseT = 0; }
                    }
                    boolean allDone = scanned >= goods.size();
                    for (Good g : goods) if (g.st == 3) allDone = false;
                    if (allDone && phaseT > 0.4f) {
                        if (change) { setPhase(HAND); sound(Sfx.NOTE); }
                        else setPhase(TASK);
                    }
                    break;
                }
                case HAND:
                    if (phaseT > 1.2f) setPhase(TASK);
                    break;
                case TASK:
                    hintT += dt;
                    break;
                case BSCAN: {
                    boolean allDone = scanned >= goods.size();
                    for (Good g : goods) if (g.st == 3 || g.st == 2) allDone = false;
                    if (allDone && phaseT > 0.3f) {
                        int n = goods.size();
                        int a = n - 1 - random.nextInt(2), b = n + 1 + random.nextInt(2);
                        if (a < 1) a = n + 3;
                        int[] opts = {n, a, b};
                        for (int i = 2; i > 0; i--) { int j = random.nextInt(i + 1); int t = opts[i]; opts[i] = opts[j]; opts[j] = t; }
                        cards = opts; pickSel = 1;
                        setPhase(PICK);
                        sound(Sfx.SLIDE);
                    }
                    break;
                }
                case DONE:
                    if (phaseT > 1.6f) { setPhase(LEAVE); sound(Sfx.BELL); }
                    break;
                case LEAVE:
                    if (phaseT > 1.3f) finishRound();
                    break;
            }
        }

        private void sparkle(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 150; i++) {
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 280;
                Bit b = new Bit(); b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 250;
                b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 2 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size, float life) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = life; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n1 = 7.5625f, d1 = 2.75f;
            if (t < 1 / d1) return n1 * t * t;
            if (t < 2 / d1) { t -= 1.5f / d1; return n1 * t * t + 0.75f; }
            if (t < 2.5f / d1) { t -= 2.25f / d1; return n1 * t * t + 0.9375f; }
            t -= 2.625f / d1; return n1 * t * t + 0.984375f;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                wall = new LinearGradient(0, Y(0), 0, Y(520), Color.rgb(255, 248, 225), Color.rgb(255, 236, 179), Shader.TileMode.CLAMP);
                counter = new LinearGradient(0, Y(520), 0, Y(H), Color.rgb(161, 120, 95), Color.rgb(109, 76, 65), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(wall);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawShelves(c);
            // 遮阳棚
            for (int i = 0; i < 17; i++) {
                paint.setColor(i % 2 == 0 ? Color.rgb(239, 83, 80) : Color.WHITE);
                c.drawRect(X(i * 100 - 20), Y(-10), X(i * 100 + 80), Y(60), paint);
                c.drawCircle(X(i * 100 + 30), Y(60), 50 * s, paint);
            }
            // 客人（在柜台后面）
            if (state == PLAY || state == PAUSE) {
                boolean happy = phase == DONE || phase == LEAVE;
                float bob = (float) Math.sin(time * 3) * 5 + (happy ? -(float) Math.abs(Math.sin(happyT * 8)) * 18 * Math.max(0, 1 - happyT / 1.5f) : 0);
                drawAnimal(c, customer, custX, 330 + bob, 1.05f, happy ? 1 : 0, phase == LEAVE);
            }
            // 柜台
            paint.setColor(Color.WHITE);
            paint.setShader(counter);
            c.drawRect(0, Y(520), w, h, paint);
            paint.setShader(null);
            paint.setColor(Color.rgb(188, 150, 120));
            c.drawRect(0, Y(510), w, Y(540), paint);
            drawRegister(c);
            drawScanner(c);
            if (state == PLAY || state == PAUSE) {
                for (Good g : goods) drawGood(c, g);
                if (phase == HAND || (phase == TASK && change)) drawPaidNote(c);
                if (!baby) drawTray(c);
                drawDrawer(c);
                if (phase == PICK || (phase == DONE && baby)) drawCards(c);
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(30 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 7 * s, paint);
                }
            }
            for (Pop p : pops) {
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            if (state == PLAY || state == PAUSE) drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawShelves(Canvas c) {
            for (int r = 0; r < 2; r++) {
                float y = 210 + r * 150;
                paint.setColor(Color.rgb(215, 180, 140));
                c.drawRect(X(0), Y(y), X(W), Y(y + 16), paint);
                for (int i = 0; i < 14; i++) {
                    if (i >= 5 && i <= 8 && r == 1) continue;
                    text.setTextSize(64 * s);
                    text.setColor(Color.argb(150, 255, 255, 255));
                    c.drawText(GOODS[(i * 5 + r * 7) % GOODS.length], X(60 + i * 115), Y(y - 12), text);
                }
            }
        }

        private void drawRegister(Canvas c) {
            float rx = 300, ry = 300;
            // 收银机机身
            paint.setColor(Color.rgb(66, 165, 245));
            rect.set(X(rx - 200), Y(ry + 60), X(rx + 200), Y(ry + 230));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            paint.setColor(Color.rgb(30, 136, 229));
            path.reset();
            path.moveTo(X(rx - 180), Y(ry + 70)); path.lineTo(X(rx - 150), Y(ry - 110)); path.lineTo(X(rx + 150), Y(ry - 110)); path.lineTo(X(rx + 180), Y(ry + 70)); path.close();
            c.drawPath(path, paint);
            // 屏幕
            float k = 1 + 0.06f * (float) Math.sin(totalPulse * Math.PI);
            paint.setColor(Color.rgb(38, 50, 56));
            rect.set(X(rx - 140), Y(ry - 90), X(rx + 140), Y(ry + 40));
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            if (state == PLAY || state == PAUSE) {
                if (baby) {
                    // 一颗颗亮起来的小圆点（每行 5 个）
                    int n = phase == DONE || phase == LEAVE ? goods.size() : scanned;
                    for (int i = 0; i < Math.max(n, 0); i++) {
                        float dx = rx - 104 + (i % 5) * 52, dy = ry - 52 + (i / 5) * 54;
                        paint.setColor(Color.rgb(118, 255, 3));
                        c.drawCircle(X(dx), Y(dy), 20 * s * (i == n - 1 ? k : 1), paint);
                    }
                } else {
                    c.save();
                    c.scale(k, k, X(rx), Y(ry - 25));
                    text.setTextAlign(Paint.Align.RIGHT);
                    text.setTextSize(78 * s);
                    text.setColor(Color.rgb(118, 255, 3));
                    c.drawText("¥" + Math.round(shownTotal), X(rx + 120), Y(ry + 2), text);
                    text.setTextAlign(Paint.Align.CENTER);
                    c.restore();
                }
            }
            // 按键
            for (int i = 0; i < 8; i++) {
                paint.setColor(i == 7 ? Color.rgb(255, 213, 79) : Color.rgb(227, 242, 253));
                rect.set(X(rx - 160 + (i % 4) * 82), Y(ry + 90 + (i / 4) * 56), X(rx - 96 + (i % 4) * 82), Y(ry + 132 + (i / 4) * 56));
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            }
        }

        private void drawScanner(Canvas c) {
            paint.setColor(Color.rgb(84, 110, 122));
            rect.set(X(SCAN_X - 90), Y(575), X(SCAN_X + 90), Y(625));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            paint.setColor(Color.rgb(176, 190, 197));
            rect.set(X(SCAN_X - 76), Y(580), X(SCAN_X + 76), Y(612));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            // 红色扫描线：扫到时亮一下
            float glow = 0.35f + 0.65f * laser;
            paint.setColor(Color.argb((int) (255 * glow), 255, 23, 68));
            c.drawRect(X(SCAN_X - 70), Y(594), X(SCAN_X + 70), Y(598), paint);
            if (laser > 0) {
                paint.setColor(Color.argb((int) (90 * laser), 255, 82, 82));
                path.reset();
                path.moveTo(X(SCAN_X - 70), Y(596)); path.lineTo(X(SCAN_X - 20), Y(480)); path.lineTo(X(SCAN_X + 20), Y(480)); path.lineTo(X(SCAN_X + 70), Y(596)); path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawGood(Canvas c, Good g) {
            if (g.st == 0 && g.t <= 0) return;
            float sq = 1;
            if (g.st == 2 && g.t > 0.85f) sq = 1 + 0.1f * (float) Math.sin((g.t - 0.85f) / 0.15f * Math.PI);
            text.setTextSize(78 * s * sq);
            text.setColor(Color.argb(70, 0, 0, 0));
            c.drawText(GOODS[g.icon], X(g.x) + 4 * s, Y(g.y) + 4 * s, text);
            text.setColor(Color.WHITE);
            c.drawText(GOODS[g.icon], X(g.x), Y(g.y), text);
            if (!baby && g.st <= 2) {   // 价签
                String p = "¥" + g.price;
                text.setTextSize(30 * s);
                float tw = text.measureText(p) / s + 20;
                c.save();
                c.rotate(-6, X(g.x + 30), Y(g.y + 20));
                paint.setColor(Color.rgb(255, 235, 59));
                rect.set(X(g.x + 30 - tw / 2), Y(g.y + 2), X(g.x + 30 + tw / 2), Y(g.y + 42));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                text.setColor(Color.rgb(183, 28, 28));
                c.drawText(p, X(g.x + 30), Y(g.y + 33), text);
                c.restore();
            }
        }

        private void drawPaidNote(Canvas c) {
            // 客人递过来的大钞
            float e = easeOutBack(Math.min(1, phaseT / 0.6f));
            if (phase == TASK) e = 1;
            float x = 1250 - 170 * e, y = 470 + 60 * e;
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(-8 * e);
            c.scale(s * 1.1f, s * 1.1f);
            drawNote(c, paid);
            c.restore();
        }

        private void drawTray(Canvas c) {
            if (phase != TASK && phase != DONE && tray.isEmpty() && flying.isEmpty()) return;
            // 托盘
            float tw = Math.max(420, denom.length * 120 + 80);
            paint.setColor(Color.rgb(207, 216, 220));
            rect.set(X(800 - tw / 2), Y(625), X(800 + tw / 2), Y(725));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            paint.setColor(Color.rgb(236, 239, 241));
            rect.inset(10 * s, 10 * s);
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            for (Money m : tray) drawMoneyAt(c, m.v, m.x, m.y, m.rot, 0.62f);
            // 题目和托盘里有多少
            int sum = 0;
            for (Money m : tray) sum += m.v;
            String q = change ? paid + " − " + total + " = " + (phase == DONE ? "" + target : "?") : "¥" + target;
            text.setTextSize(44 * s);
            text.setColor(Color.rgb(255, 248, 225));
            c.drawText(q, X(800), Y(570 - 60), text);
            float pw = 230, k = 1 + 0.08f * (float) Math.sin(sumPulse * Math.PI);
            String ss = "💰 " + sum;
            c.save();
            c.scale(k, k, X(800 + tw / 2 + 30 + pw / 2), Y(675));
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(X(800 + tw / 2 + 30), Y(645), X(800 + tw / 2 + 30 + pw), Y(705));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(40 * s);
            text.setColor(sum == target ? Color.rgb(178, 255, 89) : Color.WHITE);
            c.drawText(ss, X(800 + tw / 2 + 50), Y(689), text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void drawDrawer(Canvas c) {
            float e = easeOutCubic(Math.max(0, Math.min(1, drawerOpen)));
            if (e < 0.01f) return;
            float dy = (1 - e) * 200;
            if (baby) return;
            // 钱包（帮客人付钱）或者收银抽屉（找零）
            paint.setColor(change ? Color.rgb(96, 125, 139) : Color.rgb(141, 85, 60));
            rect.set(X(130), Y(735 + dy), X(1470), Y(905 + dy));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
            text.setTextSize(48 * s);
            c.drawText(change ? "🗄" : "👛", X(80), Y(830 + dy), text);
            int n = denom.length + 1;
            float hx;
            // 选中框缓动滑过去
            float f = selX - (float) Math.floor(selX);
            int a0 = (int) Math.floor(selX), a1 = Math.min(n - 1, a0 + 1);
            hx = slotX(a0) + (slotX(a1) - slotX(a0)) * f;
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(X(hx - 82), Y(SLOT_Y - 70 + dy), X(hx + 82), Y(SLOT_Y + 70 + dy));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * s);
            paint.setColor(Color.rgb(255, 235, 59));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            // 提示：卡住一会儿或者多放了两次，就轻轻提示该拿哪个
            int hint = -1;
            if (phase == TASK && (hintT > 10 || roundMistakes >= 2)) {
                int rest = target;
                for (Money m : tray) rest -= m.v;
                for (int i = denom.length - 1; i >= 0; i--) if (denom[i] <= rest) { hint = i; break; }
            }
            for (int i = 0; i < n; i++) {
                float x = slotX(i), k = i == sel ? 1.08f : 0.95f;
                float y = SLOT_Y + dy;
                if (i == hint) {
                    float b = (float) Math.abs(Math.sin(time * 5));
                    text.setTextSize(50 * s);
                    text.setColor(Color.rgb(255, 235, 59));
                    c.drawText("👇", X(x), Y(y - 82 - b * 16), text);
                }
                if (i == denom.length) {
                    paint.setColor(Color.rgb(255, 167, 38));
                    c.drawCircle(X(x), Y(y), 46 * s * k, paint);
                    text.setTextSize(56 * s * k);
                    text.setColor(Color.WHITE);
                    c.drawText("↶", X(x), Y(y + 20 * k), text);
                } else drawMoneyAt(c, denom[i], x, y, 0, 0.85f * k);
            }
            for (Money m : flying) drawMoneyAt(c, m.v, m.x, m.y, m.rot, m.st == 2 ? 0.85f - 0.23f * (1 - m.t) : 0.85f - 0.23f * m.t);
        }

        private void drawMoneyAt(Canvas c, int v, float x, float y, float rot, float k) {
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(rot);
            c.scale(s * k, s * k);
            if (v < 5) drawCoin(c, v); else drawNote(c, v);
            c.restore();
        }

        /** 硬币：原创样子，金色圆片中间写面额。 */
        private void drawCoin(Canvas c, int v) {
            paint.setColor(Color.rgb(230, 160, 0));
            c.drawCircle(2, 4, 50, paint);
            paint.setColor(Color.rgb(255, 202, 40));
            c.drawCircle(0, 0, 50, paint);
            paint.setColor(Color.rgb(255, 224, 130));
            c.drawCircle(0, 0, 40, paint);
            text.setTextSize(52);
            text.setColor(Color.rgb(191, 120, 0));
            c.drawText("" + v, 0, 18, text);
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(-20, -22, 8, paint);
        }

        /** 纸币：原创样子，不同面额不同颜色，左边画几个小圆点帮着认。 */
        private void drawNote(Canvas c, int v) {
            int col = v == 5 ? Color.rgb(171, 71, 188) : v == 10 ? Color.rgb(66, 165, 245) : v == 20 ? Color.rgb(255, 152, 0)
                    : v == 50 ? Color.rgb(102, 187, 106) : Color.rgb(239, 83, 80);
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(-72, -38, 80, 46);
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(col);
            rect.set(-76, -42, 76, 42);
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(-66, -32, 66, 32);
            c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.argb(160, 255, 255, 255));
            c.drawCircle(-44, 0, 20, paint);
            text.setTextSize(v >= 100 ? 40 : 46);
            text.setColor(Color.WHITE);
            c.drawText("" + v, 18, 16, text);
            text.setTextSize(20);
            text.setColor(col);
            c.drawText("¥", -44, 7, text);
        }

        private void drawCards(Canvas c) {
            for (int i = 0; i < 3; i++) {
                float appear = easeOutBack(Math.max(0, Math.min(1, (phaseT - i * 0.12f) / 0.4f)));
                if (phase == DONE) appear = 1;
                if (appear <= 0) continue;
                boolean on = i == pickSel;
                boolean right = phase == DONE && cards[i] == goods.size();
                if (phase == DONE && !right) continue;
                float x = cardX(i), y = 740 + (1 - appear) * 200;
                float shake = on ? (float) Math.sin(cardShake * 30) * 14 * cardShake : 0;
                float k = (on ? 1.1f + 0.03f * (float) Math.sin(time * 5) : 0.92f) * (right ? 1.1f : 1);
                c.save();
                c.translate(X(x + shake), Y(y));
                c.scale(k, k);
                paint.setColor(Color.argb(70, 0, 0, 0));
                rect.set(-118 * s + 8 * s, -140 * s + 10 * s, 118 * s + 8 * s, 140 * s + 10 * s);
                c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                paint.setColor(right ? Color.rgb(255, 249, 196) : Color.WHITE);
                rect.set(-118 * s, -140 * s, 118 * s, 140 * s);
                c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                if (on) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8 * s); paint.setColor(Color.rgb(255, 193, 7));
                    c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                text.setTextSize(130 * s);
                text.setColor(Color.rgb(229, 57, 53));
                c.drawText("" + cards[i], 0, 30 * s, text);
                // 数字下面的小圆点，一行 5 个
                int n = cards[i];
                for (int d = 0; d < n; d++) {
                    float dx = (d % 5 - 2) * 34, dy2 = 75 + (d / 5) * 32;
                    paint.setColor(Color.rgb(66, 165, 245));
                    c.drawCircle(dx * s, dy2 * s, 12 * s, paint);
                }
                c.restore();
            }
        }

        private static final int[][] ANIMAL = {
                {161, 120, 90}, {255, 183, 77}, {245, 245, 245}, {250, 250, 250}, {248, 187, 208}, {255, 138, 80}};

        /** 小动物客人：原点在头中心。mood 1 = 开心。 */
        private void drawAnimal(Canvas c, int kind, float x, float y, float k, int mood, boolean wave) {
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k, s * k);
            int[] a = ANIMAL[kind];
            int body = Color.rgb(a[0], a[1], a[2]);
            int dark = kind == 3 ? Color.rgb(50, 50, 50) : darker(body);
            paint.setColor(Color.rgb(100 + kind * 25, 181, 246 - kind * 20));
            rect.set(-95, 80, 95, 320);
            c.drawRoundRect(rect, 80, 80, paint);
            // 购物篮
            paint.setColor(Color.rgb(255, 167, 38));
            rect.set(-150, 170, -40, 250);
            c.drawRoundRect(rect, 14, 14, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8);
            rect.set(-140, 120, -50, 210);
            c.drawArc(rect, 180, 180, false, paint);
            paint.setStyle(Paint.Style.FILL);
            if (wave) {   // 挥挥手说再见
                c.save();
                c.rotate((float) Math.sin(time * 10) * 25, 90, 130);
                paint.setColor(body);
                rect.set(70, 20, 120, 150);
                c.drawRoundRect(rect, 25, 25, paint);
                c.restore();
            }
            paint.setColor(kind == 3 ? dark : body);
            if (kind == 2) {
                rect.set(-55, -190, -15, -50); c.drawRoundRect(rect, 20, 20, paint);
                rect.set(15, -190, 55, -50); c.drawRoundRect(rect, 20, 20, paint);
                paint.setColor(Color.rgb(248, 187, 208));
                rect.set(-45, -175, -25, -70); c.drawRoundRect(rect, 10, 10, paint);
                rect.set(25, -175, 45, -70); c.drawRoundRect(rect, 10, 10, paint);
            } else if (kind == 1 || kind == 5) {
                path.reset();
                path.moveTo(-90, -40); path.lineTo(-70, -130); path.lineTo(-20, -80); path.close();
                path.moveTo(90, -40); path.lineTo(70, -130); path.lineTo(20, -80); path.close();
                c.drawPath(path, paint);
            } else {
                c.drawCircle(-70, -70, 34, paint);
                c.drawCircle(70, -70, 34, paint);
            }
            paint.setColor(body);
            c.drawCircle(0, 0, 100, paint);
            if (kind == 3) {
                paint.setColor(dark);
                rect.set(-62, -30, -18, 18); c.drawOval(rect, paint);
                rect.set(18, -30, 62, 18); c.drawOval(rect, paint);
            }
            if (kind == 5) { paint.setColor(Color.WHITE); rect.set(-60, 10, 60, 90); c.drawOval(rect, paint); }
            if (mood == 1) {   // 开心：弯弯的笑眼
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7); paint.setColor(Color.rgb(33, 33, 33));
                rect.set(-50, -16, -24, 8); c.drawArc(rect, 200, 140, false, paint);
                rect.set(24, -16, 50, 8); c.drawArc(rect, 200, 140, false, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                paint.setColor(Color.rgb(33, 33, 33));
                float blink = ((time % 3.1f) < 0.12f) ? 0.15f : 1;
                rect.set(-48, -12 * blink - 4, -28, 12 * blink - 4); c.drawOval(rect, paint);
                rect.set(28, -12 * blink - 4, 48, 12 * blink - 4); c.drawOval(rect, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(-35, -8, 4, paint);
                c.drawCircle(41, -8, 4, paint);
            }
            paint.setColor(Color.argb(120, 255, 128, 171));
            c.drawCircle(-62, 30, 15, paint);
            c.drawCircle(62, 30, 15, paint);
            paint.setColor(Color.rgb(66, 40, 30));
            if (kind == 4) { paint.setColor(Color.rgb(240, 98, 146)); rect.set(-24, 12, 24, 44); c.drawOval(rect, paint); }
            else { rect.set(-12, 16, 12, 32); c.drawOval(rect, paint); }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5);
            paint.setColor(Color.rgb(66, 40, 30));
            rect.set(-22, mood == 1 ? 28 : 36, 22, mood == 1 ? 72 : 56);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private static int darker(int col) {
            return Color.rgb((int) (Color.red(col) * 0.8f), (int) (Color.green(col) * 0.8f), (int) (Color.blue(col) * 0.8f));
        }

        private float pillW(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s + size * 1.4f; }

        private void pill(Canvas c, float left, float cy, float pw, String str, float size, int fg) {
            float ph = size * 1.7f;
            paint.setColor(Color.argb(100, 80, 40, 20));
            rect.set(X(left), Y(cy - ph / 2), X(left + pw), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(size * s);
            text.setColor(fg);
            c.drawText(str, X(left + size * 0.7f), Y(cy + size * 0.36f), text);
            text.setTextAlign(Paint.Align.CENTER);
        }

        private void drawHud(Canvas c) {
            float size = 34, y = 150;
            // 第几关 + 这一关的客人：小脸一个个点亮
            String lv = "第 " + (level + 1) + " 关";
            float wl = Math.max(pillW("第 8 关", size), pillW(lv, size));
            pill(c, 40, y, wl, lv, size, Color.WHITE);
            float x0 = 40 + wl + 30;
            for (int i = 0; i < ROUNDS; i++) {
                boolean done = i < round || (i == round && (phase == DONE || phase == LEAVE));
                paint.setColor(done ? Color.rgb(255, 193, 7) : Color.argb(90, 80, 40, 20));
                c.drawCircle(X(x0 + i * 52 + 20), Y(y), 18 * s, paint);
                if (done) {
                    text.setTextSize(24 * s);
                    text.setColor(Color.WHITE);
                    c.drawText("★", X(x0 + i * 52 + 20), Y(y + 9), text);
                }
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pillW(bs, size * 0.8f);
                pill(c, 1560 - wb, y, wb, bs, size * 0.8f, Color.rgb(255, 205, 210));
            }
            if (baby && phase == BSCAN && phaseT > 0.4f) {
                float b = (float) Math.abs(Math.sin(time * 4));
                text.setTextSize(50 * s * (1 + 0.05f * b));
                text.setColor(Color.rgb(255, 248, 225));
                c.drawText("按 OK 滴一下", X(800), Y(470 + 20), text);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (100 * Math.min(1, t * 1.5f)), 40, 20, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 900, ch = 560, cx = W / 2, cy = H / 2;
            c.save();
            c.translate(0, (1 - e) * 110 * s);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(242, 255, 253, 245));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8 * s); paint.setColor(Color.rgb(239, 83, 80));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            float y = cy - ch / 2;
            text.setColor(Color.rgb(211, 47, 47));
            text.setTextSize(78 * s);
            String title = state == TITLE ? "小小超市" : state == PAUSE ? "休息一下" : "真能干！";
            c.drawText(title, X(cx), Y(y + 105), text);
            if (state == TITLE || state == CLEAR) {
                // 选关：◀ 关卡 ▶，下面星星
                int lv = level;
                if (state == CLEAR) {
                    for (int i = 0; i < 3; i++) {
                        float k = easeOutBack(Math.max(0, Math.min(1, (cardT * 2.5f - 0.5f - i * 0.3f))));
                        text.setTextSize(100 * s * Math.max(0.01f, k));
                        text.setColor(i < lastStars ? Color.rgb(255, 193, 7) : Color.rgb(224, 224, 224));
                        c.drawText("★", X(cx - 130 + i * 130), Y(y + 250), text);
                    }
                    text.setTextSize(38 * s);
                    text.setColor(Color.rgb(121, 85, 72));
                    c.drawText(ROUNDS + " 位客人都很开心 😊" + (newBest ? " 新纪录！" : ""), X(cx), Y(y + 330), text);
                } else {
                    text.setTextSize(64 * s);
                    text.setColor(level > 0 ? Color.rgb(239, 83, 80) : Color.rgb(224, 224, 224));
                    c.drawText("◀", X(cx - 300), Y(y + 250), text);
                    text.setColor(level < unlocked - 1 ? Color.rgb(239, 83, 80) : Color.rgb(224, 224, 224));
                    c.drawText("▶", X(cx + 300), Y(y + 250), text);
                    text.setTextSize(56 * s);
                    text.setColor(Color.rgb(121, 85, 72));
                    String nm = baby ? "🍎 ×" + B_MIN[lv] + "~" + B_MAX[lv] : L_NAME[lv];
                    c.drawText("第 " + (lv + 1) + " 关", X(cx), Y(y + 220), text);
                    text.setTextSize(38 * s);
                    c.drawText(nm, X(cx), Y(y + 275), text);
                    text.setTextSize(44 * s);
                    for (int i = 0; i < 3; i++) {
                        text.setColor(i < stars[lv] ? Color.rgb(255, 193, 7) : Color.rgb(224, 224, 224));
                        c.drawText("★", X(cx - 50 + i * 50), Y(y + 335), text);
                    }
                }
            } else {
                text.setTextSize(36 * s);
                text.setColor(Color.rgb(121, 85, 72));
                c.drawText("◀ 这一关重来　　再按 返回 退出", X(cx), Y(y + 250), text);
            }
            text.setTextSize(28 * s);
            text.setColor(Color.rgb(161, 136, 127));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), X(cx), Y(y + 420), text);
            text.setColor(Color.rgb(211, 47, 47));
            text.setTextSize(46 * s * (1 + 0.04f * (float) Math.sin(time * 4)));
            String hint = state == TITLE ? "按 OK 开店" : state == PAUSE ? "按 OK 继续" : (level + 1 < unlocked ? "按 OK 下一关" : "按 OK 再玩一次");
            c.drawText(hint, X(cx), Y(y + 505), text);
            c.restore();
        }
    }
}
