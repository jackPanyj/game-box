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

        private final ArrayList<Good> goods = new ArrayList<>();
        private final ArrayList<Money> tray = new ArrayList<>();
        private final ArrayList<Money> flying = new ArrayList<>();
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
        private float time, cardT, phaseT, custX, shownTotal, totalPulse, selX, hintT, laser, cardShake, sumPulse, drawerOpen;
        private final int[] stars;
        private Shader wall, counter;
        private int shaderH = -1;
        private final Ui ui = new Ui();
        // 小动物客人（共享角色库）：小熊、小猫、小兔、熊猫、小猪、小狐狸
        private final Critter[] guests = {Critter.bear(), Critter.cat(), Critter.bunny(), panda(), piggy(), Critter.fox()};
        private final Toon clerk = new Toon();               // 卡片上的小店员
        private final Critter cardPet = Critter.bunny();     // 卡片上的小兔
        private float sadT = 9, cardAge, cardSeen;

        private static Critter panda() {
            Critter k = Critter.bear();
            k.body = 0xFFF5F5F5; k.belly = 0xFFFFFFFF; k.inner = 0xFF424242;
            k.rebuild();
            return k;
        }

        private static Critter piggy() {
            Critter k = Critter.bear();
            k.body = 0xFFF8BBD0; k.belly = 0xFFFCE4EC; k.inner = 0xFFF06292; k.ears = Critter.EAR_CAT; k.tail = Critter.TAIL_BALL;
            k.rebuild();
            return k;
        }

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
            for (Critter g : guests) { g.shadow = false; g.face = -1; }
            clerk.hat = Toon.HAT_CAP; clerk.hatColor = 0xFFE53935; clerk.shirt = 0xFFFFFFFF; clerk.pants = 0xFF5D4037;
            clerk.hairStyle = Toon.HAIR_BOB; clerk.hair = 0xFF6D4C41; clerk.shoes = 0xFFE53935;
            clerk.rebuild();
            cardPet.face = -1;
            cardPoses();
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
            guests[customer].face = -1; guests[customer].mood = Toon.MOOD_AUTO; sadT = 9;
            total = 0; shownTotal = 0; roundMistakes = 0; scanned = 0; hintT = 0; sel = 0; selX = 0; drawerOpen = 0;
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
            if (state == PLAY) { state = PAUSE; cardT = 0; cardPoses(); }
            if (music != null) music.pause();
        }

        /** 卡片吉祥物：开始挥手，暂停睡觉，过关开心。 */
        private void cardPoses() {
            if (state == PAUSE) { clerk.pose = Toon.SLEEP; cardPet.pose = Toon.SLEEP; }
            else if (state == CLEAR) { clerk.pose = Toon.HAPPY; cardPet.pose = Toon.HAPPY; clerk.jump(1); cardPet.jump(1); }
            else { clerk.pose = Toon.WAVE; cardPet.pose = Toon.HAPPY; }
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; cardPoses();
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == CLEAR) { state = TITLE; cardT = 0; cardPoses(); return false; }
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
                sound(Sfx.RIGHT);
                pop(800, 480, "正好！", 0xFFFFB300, 80);
                guests[customer].poke();
                sparkle(800, 640, 16, Color.rgb(255, 241, 118));
            } else if (sum > target) {
                mistakes++; roundMistakes++;
                Money m = tray.remove(tray.size() - 1);
                sendBack(m);
                pop(800, 520, "多啦，拿回一个", 0xFF8D6E63, 52);
                sadT = 0;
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
                sound(Sfx.RIGHT);
                pop(800, 430, n + " 个！", 0xFFFFB300, 90);
                guests[customer].poke();
                sparkle(cardX(pickSel), 720, 16, Color.rgb(255, 241, 118));
            } else {
                mistakes++; roundMistakes++;
                cardShake = 1;
                pop(800, 560, "再数数看 👀", 0xFF8D6E63, 52);
                sadT = 0;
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
                cardPoses();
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
            ui.fx.update(dt);
            if (cardT < cardSeen) cardAge = 0;   // 卡片刚出现：星星重新依次弹出
            cardAge += dt;
            cardSeen = cardT;
            clerk.update(dt);
            cardPet.update(dt);
            Critter g0 = guests[customer];
            g0.update(dt);
            if (state != PLAY) return;
            sadT += dt;
            // 客人：走进来 / 站着等 / 难过一下 / 开心 / 开开心心走出去
            boolean walking = phase == LEAVE || (phase == ARRIVE && Math.abs(custX - 1300) > 25);
            g0.pose = walking ? Toon.WALK : (phase == DONE ? Toon.HAPPY : sadT < 0.8f ? Toon.SAD : Toon.IDLE);
            g0.mood = phase == LEAVE ? Toon.JOY : Toon.MOOD_AUTO;
            g0.face = -1;
            phaseT += dt;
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
                            else { totalPulse = 1; pop(SCAN_X, 450, "" + scanned, 0xFFFFB300, 70); }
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

        private void sparkle(float x, float y, int n, int color) { ui.fx.burst(x, y, color, n); }

        private void pop(float x, float y, String s, int color, float size) { ui.fx.text(x, y, s, color, size); }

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
            ui.frame(s, ox, oy, w, h);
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
            paint.setColor(Toon.OUTLINE);
            for (int i = 0; i < 17; i++) c.drawCircle(X(i * 100 + 30), Y(60), 54 * s, paint);
            for (int i = 0; i < 17; i++) {
                paint.setColor(i % 2 == 0 ? Color.rgb(239, 83, 80) : Color.WHITE);
                c.drawRect(X(i * 100 - 20), Y(-10), X(i * 100 + 80), Y(60), paint);
                c.drawCircle(X(i * 100 + 30), Y(60), 50 * s, paint);
            }
            // 客人（在柜台后面）
            if (state == PLAY || state == PAUSE) {
                guests[customer].draw(c, X(custX), Y(580), 440 * s);
            }
            // 柜台
            paint.setColor(Color.WHITE);
            paint.setShader(counter);
            c.drawRect(0, Y(520), w, h, paint);
            paint.setShader(null);
            paint.setColor(Toon.OUTLINE);
            c.drawRect(0, Y(506), w, Y(544), paint);
            paint.setColor(Color.rgb(188, 150, 120));
            c.drawRect(0, Y(510), w, Y(540), paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            c.drawRect(0, Y(512), w, Y(518), paint);
            drawRegister(c);
            drawScanner(c);
            if (state == PLAY || state == PAUSE) {
                for (Good g : goods) drawGood(c, g);
                if (phase == HAND || (phase == TASK && change)) drawPaidNote(c);
                if (!baby) drawTray(c);
                drawDrawer(c);
                if (phase == PICK || (phase == DONE && baby)) drawCards(c);
            }
            ui.fx.draw(c);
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
            float rx = 300, ry = 300, o = 4;
            // 收银机机身：先画深色描边
            paint.setColor(Toon.OUTLINE);
            rect.set(X(rx - 200 - o), Y(ry + 60 - o), X(rx + 200 + o), Y(ry + 230 + o));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            path.reset();
            path.moveTo(X(rx - 180 - o), Y(ry + 70)); path.lineTo(X(rx - 150 - o), Y(ry - 110 - o)); path.lineTo(X(rx + 150 + o), Y(ry - 110 - o)); path.lineTo(X(rx + 180 + o), Y(ry + 70)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(66, 165, 245));
            rect.set(X(rx - 200), Y(ry + 60), X(rx + 200), Y(ry + 230));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            paint.setColor(Color.rgb(30, 136, 229));
            path.reset();
            path.moveTo(X(rx - 180), Y(ry + 70)); path.lineTo(X(rx - 150), Y(ry - 110)); path.lineTo(X(rx + 150), Y(ry - 110)); path.lineTo(X(rx + 180), Y(ry + 70)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));   // 顶部高光
            rect.set(X(rx - 140), Y(ry - 104), X(rx + 140), Y(ry - 96));
            c.drawRoundRect(rect, 4 * s, 4 * s, paint);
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
                paint.setColor(Toon.OUTLINE);
                rect.set(X(rx - 163 + (i % 4) * 82), Y(ry + 87 + (i / 4) * 56), X(rx - 93 + (i % 4) * 82), Y(ry + 135 + (i / 4) * 56));
                c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                paint.setColor(i == 7 ? Color.rgb(255, 213, 79) : Color.rgb(227, 242, 253));
                rect.set(X(rx - 160 + (i % 4) * 82), Y(ry + 90 + (i / 4) * 56), X(rx - 96 + (i % 4) * 82), Y(ry + 132 + (i / 4) * 56));
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            }
        }

        private void drawScanner(Canvas c) {
            paint.setColor(Toon.OUTLINE);
            rect.set(X(SCAN_X - 94), Y(571), X(SCAN_X + 94), Y(629));
            c.drawRoundRect(rect, 15 * s, 15 * s, paint);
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
                paint.setColor(Toon.OUTLINE);
                rect.set(X(g.x + 27 - tw / 2), Y(g.y - 1), X(g.x + 33 + tw / 2), Y(g.y + 45));
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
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
            paint.setColor(Toon.OUTLINE);
            rect.set(X(800 - tw / 2 - 4), Y(621), X(800 + tw / 2 + 4), Y(729));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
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
            ui.label(c, q, 800, 510, 44, 0xFFFFF8E1, Ui.INK, Paint.Align.CENTER);
            ui.pill(c, 800 + tw / 2 + 30, 643, 200, "💰", "" + sum, sum == target ? 0xFF66BB6A : 0xFFFF9F43, sumPulse);
        }

        private void drawDrawer(Canvas c) {
            float e = easeOutCubic(Math.max(0, Math.min(1, drawerOpen)));
            if (e < 0.01f) return;
            float dy = (1 - e) * 200;
            if (baby) return;
            // 钱包（帮客人付钱）或者收银抽屉（找零）
            paint.setColor(Toon.OUTLINE);
            rect.set(X(126), Y(731 + dy), X(1474), Y(909 + dy));
            c.drawRoundRect(rect, 38 * s, 38 * s, paint);
            int dc = change ? Color.rgb(96, 125, 139) : Color.rgb(141, 85, 60);
            paint.setColor(dc);
            rect.set(X(130), Y(735 + dy), X(1470), Y(905 + dy));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
            paint.setColor(Toon.light(dc, 0.25f));
            rect.set(X(130), Y(735 + dy), X(1470), Y(860 + dy));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(X(170), Y(743 + dy), X(1430), Y(751 + dy));
            c.drawRoundRect(rect, 4 * s, 4 * s, paint);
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
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(x), Y(y), 50 * s * k, paint);
                    paint.setColor(Color.rgb(239, 140, 20));
                    c.drawCircle(X(x), Y(y), 46 * s * k, paint);
                    paint.setColor(Color.rgb(255, 167, 38));
                    c.drawCircle(X(x - 3 * k), Y(y - 4 * k), 41 * s * k, paint);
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
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(0, 0, 54, paint);
            paint.setColor(Color.rgb(230, 160, 0));
            c.drawCircle(0, 0, 50, paint);
            paint.setColor(Color.rgb(255, 202, 40));
            c.drawCircle(-2, -3, 46, paint);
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
            paint.setColor(Toon.OUTLINE);
            rect.set(-80, -46, 80, 46);
            c.drawRoundRect(rect, 13, 13, paint);
            paint.setColor(Toon.dark(col, 0.82f));
            rect.set(-76, -42, 76, 42);
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(col);
            rect.set(-76, -42, 76, 34);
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
            paint.setColor(Color.argb(170, 255, 255, 255));
            rect.set(-68, -36, -40, -31);
            c.drawRoundRect(rect, 3, 3, paint);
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
                paint.setColor(Toon.OUTLINE);
                rect.set(-123 * s, -145 * s, 123 * s, 145 * s);
                c.drawRoundRect(rect, 32 * s, 32 * s, paint);
                paint.setColor(right ? Color.rgb(255, 236, 160) : Color.rgb(236, 230, 226));
                rect.set(-118 * s, -140 * s, 118 * s, 140 * s);
                c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                paint.setColor(right ? Color.rgb(255, 249, 196) : Color.WHITE);
                rect.set(-118 * s, -140 * s, 118 * s, 128 * s);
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

        private void drawHud(Canvas c) {
            // 第几关 + 这一关的客人：小星星一个个点亮
            ui.pill(c, 40, 118, 220, "🏪", "第 " + (level + 1) + " 关", 0xFFEF5350, 0);
            float x0 = 290;
            for (int i = 0; i < ROUNDS; i++) {
                boolean done = i < round || (i == round && (phase == DONE || phase == LEAVE));
                float cx = x0 + i * 56 + 20;
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(cx), Y(150), 22 * s, paint);
                paint.setColor(done ? Color.rgb(255, 193, 7) : Color.rgb(236, 224, 212));
                c.drawCircle(X(cx), Y(150), 18 * s, paint);
                if (done) ui.starRaw(c, X(cx), Y(151), 12 * s, 0, whiteStar());
                paint.setColor(Color.argb(150, 255, 255, 255));
                c.drawCircle(X(cx - 7), Y(143), 4 * s, paint);
            }
            if (baby) ui.pill(c, 1290, 118, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            if (baby && phase == BSCAN && phaseT > 0.4f) {
                float b = (float) Math.abs(Math.sin(time * 4));
                c.save();
                c.scale(1 + 0.05f * b, 1 + 0.05f * b, X(800), Y(475));
                ui.label(c, "按 OK 滴一下", 800, 490, 50, 0xFFFFF8E1, Ui.INK, Paint.Align.CENTER);
                c.restore();
            }
        }

        private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private Paint whiteStar() { starPaint.setColor(Color.WHITE); return starPaint; }

        private void drawCard(Canvas c, int w, int h) {
            String title = state == TITLE ? "小小超市" : state == PAUSE ? "休息一下" : "真能干！";
            ui.beginCard(c, Math.max(0, cardT) * 0.4f, 960, 620, 0xFFEF5350);
            ui.title(c, title, 800, 255, 80, 0xFFD32F2F);
            if (state == TITLE) {
                int lv = level;
                ui.label(c, "◀", 560, 380, 64, level > 0 ? 0xFFEF5350 : 0xFFE0E0E0, 0, Paint.Align.CENTER);
                ui.label(c, "▶", 1040, 380, 64, level < unlocked - 1 ? 0xFFEF5350 : 0xFFE0E0E0, 0, Paint.Align.CENTER);
                ui.center(c, "第 " + (lv + 1) + " 关", 800, 355, 56, 0xFF795548);
                ui.center(c, baby ? "🍎 ×" + B_MIN[lv] + "~" + B_MAX[lv] : L_NAME[lv], 800, 408, 38, 0xFF795548);
                ui.stars(c, 800, 475, stars[lv], 3, 9);
            } else if (state == CLEAR) {
                ui.stars(c, 800, 360, lastStars, 3, cardAge);
                ui.center(c, ROUNDS + " 位客人都很开心 😊" + (newBest ? " 新纪录！" : ""), 800, 455, 38, 0xFF795548);
            } else {
                ui.center(c, "◀ 这一关重来　　再按 返回 退出", 800, 390, 36, 0xFF795548);
            }
            String hint = state == TITLE ? "按 OK 开店" : state == PAUSE ? "按 OK 继续" : (level + 1 < unlocked ? "按 OK 下一关" : "按 OK 再玩一次");
            ui.button(c, 800, 590, 420, 84, hint, 0xFF4CAF50, 1);
            ui.hints(c, 695, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
            clerk.draw(c, ui.X(430), ui.Y(320), 140 * s);
            cardPet.draw(c, ui.X(1170), ui.Y(320), 125 * s);
            ui.endCard(c);
        }
    }
}
