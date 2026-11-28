package com.jack.tvminer;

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
 * 挖宝矿工：地面上的小矿工放下爪子，爪子像钟摆一样左右摆，按 OK 射出去抓东西。
 * 金块越大越值钱但拉得越慢；宝石小又值钱；石头重又不值钱（▼ 扔小炸药把它炸掉）；福袋里有惊喜；
 * 小仓鼠抱着宝石跑来跑去，抓到它的宝石最值钱（小仓鼠会开心地跑走）。
 * 每关在时间内赚够目标就过关，过关后能在小商店买大力药水、小炸药、幸运草。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：时间更长、目标更低、没有石头、拉得更快、商店更便宜，记录单独存。
 */
public class MinerActivity extends Activity {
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
        private static final float PX = 800, PY = 192;       // 滑轮（爪子绳子的起点）
        private static final float LEN0 = 56, SURFACE = 200;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, TRY = 4, SHOP = 5;
        private static final int SWING = 0, SHOOT = 1, REEL = 2;
        private static final int GOLD_S = 0, GOLD_M = 1, GOLD_L = 2, ROCK_S = 3, ROCK_L = 4, GEM = 5, BAG = 6, CRITTER = 7;
        private static final float[] RAD = {22, 36, 58, 28, 46, 17, 27, 25};
        private static final int[] VALUE = {50, 150, 500, 20, 40, 400, 0, 600};
        private static final float[] WEIGHT = {1.0f, 2.4f, 5.0f, 3.0f, 6.0f, 0.5f, 1.2f, 0.7f};
        private static final int[] GEM_COLORS = {Color.rgb(77, 208, 225), Color.rgb(240, 98, 146), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};

        static final class Item {
            int kind, value, gemColor; float x, y, r, weight, phase;
            final float[] shape = new float[9];
            float x0, x1, moveT, moveDur, wait; int dir = 1;   // 小仓鼠来回跑
        }
        static final class Runner { float x, y, t; int dir; }
        static final class Puff { float x, y, t; }
        static final class Coin { float x, y, t, delay; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Runner> runners = new ArrayList<>();
        private final ArrayList<Puff> puffs = new ArrayList<>();
        private final ArrayList<Coin> coins = new ArrayList<>();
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

        // 宝宝模式：90 秒、目标低、没有石头、拉得快、商店半价
        private final boolean baby = KidCare.baby();
        private final float roundTime = baby ? 90 : 60;
        private final String sfxKey = baby ? "_baby" : "";

        private int state = TITLE, level = 1, pickLevel = 1, unlocked, bestMoney, wallet, roundMoney, target, dyn, lastTick;
        private float timeLeft, time, cardT, moneyPulse, timePulse, dynPulse, shownMoney, minerBounce, targetPulse;
        private boolean timeUp, reachedPop;
        // 爪子
        private int claw = SWING;
        private float swingPhase, angle, len = LEN0, shootV, clawOpen = 1, crank;
        private Item held;
        private float dynT = -1;          // 小炸药飞行进度，-1 = 没有
        // 道具
        private float strength = 1;       // 本关的力气（大力药水 1.5）
        private boolean potionNext, cloverNext, hourglassNext, clover;   // 商店买的东西：对下一关（重试这一关时也）有效
        private final boolean[] bought = new boolean[3];
        private int shopSel = 3;
        private final float[] shopScale = {1, 1, 1, 1};
        private float shopShake; private int shakeIdx = -1;

        private Shader sky, dirt;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("miner", Context.MODE_PRIVATE);
            unlocked = Math.max(1, prefs.getInt("unlock" + sfxKey, 1));
            bestMoney = prefs.getInt("best" + sfxKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            pickLevel = unlocked;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            generate(1);
        }

        // ------------------------------------------------------------ 流程

        private int targetFor(int n) {
            return baby ? 200 + (n - 1) * 90 : 450 + (n - 1) * 200 + (n - 1) * (n - 1) * 5;
        }

        private void startRun(int n) {
            wallet = 0; dyn = baby ? 0 : 1;
            potionNext = false; cloverNext = false; hourglassNext = false;
            startRound(n);
            sound(Sfx.START);
        }

        private void startRound(int n) {
            level = n;
            target = targetFor(n);
            strength = potionNext ? 1.5f : 1f;
            clover = cloverNext;
            generate(n);
            roundMoney = 0; shownMoney = 0;
            timeLeft = roundTime + (hourglassNext ? 15 : 0); timeUp = false; reachedPop = false; lastTick = 11;
            claw = SWING; len = LEN0; held = null; dynT = -1; swingPhase = 0;
            runners.clear(); puffs.clear(); coins.clear(); bits.clear(); pops.clear();
            state = PLAY;
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
            if (strength > 1) pop(PX, 330, "💪 大力气！", Color.rgb(255, 213, 79), 50);
            if (clover) pop(PX, 400, "🍀 福袋变多啦", Color.rgb(178, 255, 89), 44);
            if (hourglassNext) pop(PX, 470, "⏳ 多 15 秒", Color.rgb(129, 212, 250), 44);
        }

        private void endRound() {
            if (music != null) music.pause();
            cardT = -0.2f;
            if (roundMoney >= target) {
                state = CLEAR;
                if (level + 1 > unlocked) { unlocked = level + 1; prefs.edit().putInt("unlock" + sfxKey, unlocked).apply(); }
                pickLevel = Math.min(unlocked, level + 1);
                sound(Sfx.WIN);
            } else {
                state = TRY;
                sound(Sfx.TRY);
            }
            if (wallet > bestMoney) { bestMoney = wallet; prefs.edit().putInt("best" + sfxKey, bestMoney).apply(); }
        }

        private void openShop() {
            state = SHOP; cardT = 0; shopSel = 3;
            bought[0] = bought[1] = bought[2] = false;
            potionNext = false; cloverNext = false; hourglassNext = false;
        }

        private int price(int i) {
            int p = i == 0 ? 150 + level * 30 : i == 1 ? 80 + level * 15 : 100 + level * 25;
            return baby ? p / 2 : p;
        }

        private void buy(int i) {
            if (i == 3) { sound(Sfx.START); startRound(level + 1); return; }
            if (bought[i]) { sound(Sfx.EMPTY); return; }
            int p = price(i);
            if (wallet < p) {
                shakeIdx = i; shopShake = 1; sound(Sfx.EMPTY);
                return;
            }
            wallet -= p; bought[i] = true;
            if (i == 0) potionNext = true;
            else if (i == 1) { if (baby) hourglassNext = true; else dyn++; }
            else cloverNext = true;
            shopScale[i] = 1.25f;
            sound(Sfx.BUY);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 关卡

        private void generate(int n) {
            items.clear();
            int[] count = new int[8];
            if (baby) {
                count[GOLD_S] = 5; count[GOLD_M] = 4; count[GOLD_L] = 1 + (n >= 4 ? 1 : 0);
                count[GEM] = n >= 2 ? 1 : 0; count[BAG] = 2; count[CRITTER] = n >= 3 ? 1 : 0;
            } else {
                count[GOLD_S] = 4; count[GOLD_M] = 3; count[GOLD_L] = 1 + (n >= 3 ? 1 : 0);
                count[ROCK_S] = 2 + Math.min(n, 3); count[ROCK_L] = 1 + Math.min(n / 2, 3);
                count[GEM] = n >= 2 ? Math.min(3, 1 + n / 3) : 0; count[BAG] = 2;
                count[CRITTER] = n >= 2 ? Math.min(3, n / 2) : 0;
            }
            if (clover) count[BAG] += 2;
            int[] order = {CRITTER, GOLD_L, ROCK_L, GOLD_M, ROCK_S, BAG, GOLD_S, GEM};
            for (int k : order) for (int i = 0; i < count[k]; i++) place(k);
            // 保证金子够：总价值不够目标的 1.7 倍（宝宝 2.2 倍）就再补金块
            float need = targetFor(n) * (baby ? 2.2f : 1.7f);
            for (int guard = 0; guard < 12 && worth() < need; guard++) place(guard % 3 == 0 ? GOLD_L : GOLD_M);
        }

        private int worth() {
            int v = 0;
            for (Item it : items) v += it.kind == BAG ? 150 : it.kind == ROCK_S || it.kind == ROCK_L ? 0 : it.value;
            return v;
        }

        private void place(int kind) {
            float r = RAD[kind];
            float minY = kind == GOLD_L || kind == GEM ? 560 : kind == GOLD_S ? 300 : 330;
            float maxY = kind == GOLD_S ? 640 : 850;
            for (int tries = 0; tries < 60; tries++) {
                float x = 90 + r + random.nextFloat() * (W - 180 - 2 * r);
                float y = minY + r + random.nextFloat() * (maxY - minY - 2 * r);
                if (kind == CRITTER) y = 380 + random.nextInt(4) * 120;
                boolean ok = true;
                for (Item o : items) {
                    float dx = o.x - x, dy = o.y - y, min = o.r + r + 18;
                    if (o.kind == CRITTER) {   // 别挡住小仓鼠跑的那条路
                        if (Math.abs(dy) < o.r + r + 24 && x > o.x0 - r - 50 && x < o.x1 + r + 50) ok = false;
                    } else if (kind == CRITTER) { if (Math.abs(dy) < o.r + r + 10) ok = false; }
                    else if (dx * dx + dy * dy < min * min) ok = false;
                    if (!ok) break;
                }
                if (!ok) continue;
                Item it = new Item();
                it.kind = kind; it.x = x; it.y = y; it.r = r; it.weight = WEIGHT[kind]; it.value = VALUE[kind];
                it.phase = random.nextFloat() * 10;
                it.gemColor = GEM_COLORS[random.nextInt(GEM_COLORS.length)];
                for (int i = 0; i < 9; i++) it.shape[i] = 0.82f + random.nextFloat() * 0.22f;
                if (kind == CRITTER) {
                    float span = 260 + random.nextFloat() * 260;
                    it.x0 = Math.max(110, x - span / 2); it.x1 = Math.min(W - 110, x + span / 2);
                    it.x = it.x0; it.moveDur = (it.x1 - it.x0) / (baby ? 110 : 170); it.moveT = random.nextFloat();
                    it.dir = 1;
                }
                items.add(it);
                return;
            }
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == CLEAR || state == TRY || state == SHOP) { state = TITLE; cardT = 0; generate(pickLevel); claw = SWING; len = LEN0; held = null; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (repeat > 0) return true;
                if (isOk(k)) {
                    if (claw == SWING && !timeUp) { claw = SHOOT; shootV = 120; sound(Sfx.SHOOT); }
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN) { throwDynamite(); return true; }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startRun(pickLevel);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.3f) openShop();
                else if (state == TRY && cardT > 0.3f) { sound(Sfx.START); startRound(level); }
                else if (state == SHOP && cardT > 0.3f) buy(shopSel);
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        int np = Math.max(1, Math.min(unlocked, pickLevel + d));
                        if (np != pickLevel) { pickLevel = np; generate(pickLevel); sound(Sfx.MOVE); }
                    } else if (state == SHOP) {
                        int ns = Math.max(0, Math.min(3, shopSel + d));
                        if (ns != shopSel) { shopSel = ns; sound(Sfx.MOVE); }
                    } else if (state == PAUSE && d < 0) { sound(Sfx.START); startRound(level); }
                    return true;
                }
            }
            return false;
        }

        private void throwDynamite() {
            if (claw != REEL || held == null || dyn <= 0 || dynT >= 0) return;
            dyn--; dynPulse = 1; dynT = 0;
            sound(Sfx.SHOOT);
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

        private float tipX() { return PX + (float) Math.sin(Math.toRadians(angle)) * len; }
        private float tipY() { return PY + (float) Math.cos(Math.toRadians(angle)) * len; }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            moneyPulse = Math.max(0, moneyPulse - dt * 4);
            timePulse = Math.max(0, timePulse - dt * 3);
            dynPulse = Math.max(0, dynPulse - dt * 3);
            targetPulse = Math.max(0, targetPulse - dt * 2);
            minerBounce = Math.max(0, minerBounce - dt * 2.5f);
            shopShake = Math.max(0, shopShake - dt * 3);
            for (int i = 0; i < 4; i++) {
                float tgt = state == SHOP && i == shopSel ? 1.08f : 1f;
                shopScale[i] += (tgt - shopScale[i]) * Math.min(1, dt * 10);
            }
            shownMoney += (roundMoney - shownMoney) * Math.min(1, dt * 8);
            if (Math.abs(roundMoney - shownMoney) < 0.5f) shownMoney = roundMoney;

            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 1200 * dt; if (b.life <= 0) bits.remove(i);
            }
            for (int i = puffs.size() - 1; i >= 0; i--) { Puff p = puffs.get(i); p.t += dt; if (p.t > 0.7f) puffs.remove(i); }
            for (int i = runners.size() - 1; i >= 0; i--) { Runner r = runners.get(i); r.t += dt; if (r.t > 1.6f) runners.remove(i); }
            for (int i = coins.size() - 1; i >= 0; i--) {
                Coin co = coins.get(i);
                co.t += dt;
                if (co.t - co.delay > 0.6f) { coins.remove(i); moneyPulse = 1; }
            }
            if (state == PAUSE || state == SHOP || state == CLEAR || state == TRY) return;

            // 小仓鼠：来回跑，两头停一下再掉头（缓入缓出）
            for (Item it : items) {
                if (it.kind != CRITTER || it == held) continue;
                if (it.wait > 0) { it.wait -= dt; continue; }
                it.moveT += dt / it.moveDur;
                if (it.moveT >= 1) { it.moveT = 0; it.dir = -it.dir; it.wait = 0.5f; }
                float e = easeInOutCubic(it.moveT);
                it.x = it.dir > 0 ? it.x0 + (it.x1 - it.x0) * e : it.x1 - (it.x1 - it.x0) * e;
            }

            // 爪子
            float openTarget = held != null ? 0 : 1;
            clawOpen += (openTarget - clawOpen) * Math.min(1, dt * 14);
            if (claw == SWING) {
                swingPhase += dt * (baby ? 1.9f : 2.5f);
                angle = 68 * (float) Math.sin(swingPhase);   // 钟摆：两头慢、中间快
                len += (LEN0 - len) * Math.min(1, dt * 10);
            } else if (claw == SHOOT) {
                shootV = Math.min(baby ? 680 : 760, shootV + 3200 * dt);   // 起步加速
                len += shootV * dt;
                crank -= shootV * dt * 0.02f;
                float tx = tipX(), ty = tipY();
                for (Item it : items) {
                    float dx = it.x - tx, dy = it.y - ty, rr = it.r + 14;
                    if (dx * dx + dy * dy < rr * rr) { grab(it); break; }
                }
                if (claw == SHOOT && (tx < 24 || tx > W - 24 || ty > H - 20)) {
                    claw = REEL; sound(Sfx.EMPTY);
                }
            } else {
                float v;
                if (held == null) v = 1100;
                else v = (baby ? 860 : 720) * strength / (0.55f + 0.45f * held.weight);
                float near = len - LEN0;
                if (near < 60) v *= Math.max(0.3f, near / 60);   // 快到时慢慢停（缓出）
                len -= v * dt;
                crank += v * dt * 0.02f;
                if (held != null) { held.x = tipX() + (float) Math.sin(Math.toRadians(angle)) * held.r * 0.7f; held.y = tipY() + (float) Math.cos(Math.toRadians(angle)) * held.r * 0.7f; }
                if (dynT >= 0) {
                    dynT += dt / 0.28f;
                    if (dynT >= 1) { dynT = -1; boom(); }
                }
                if (len <= LEN0 + 1) { len = LEN0; collect(); }
            }

            if (state == TITLE) {   // 开始画面：爪子自己摆
                if (claw != SWING) { claw = SWING; held = null; }
                return;
            }
            if (state != PLAY) return;

            if (!timeUp) {
                timeLeft -= dt;
                int sec = (int) Math.ceil(timeLeft);
                if (sec <= 10 && sec < lastTick && sec > 0) { lastTick = sec; timePulse = 1; sound(Sfx.TICK); if (musicOn && music != null) music.setSpeed(1.1f); }
                if (timeLeft <= 0) { timeLeft = 0; timeUp = true; }
            }
            boolean anyLeft = false;
            for (Item it : items) if (it.kind != ROCK_S && it.kind != ROCK_L) { anyLeft = true; break; }
            if ((timeUp || !anyLeft) && claw == SWING && coins.isEmpty()) endRound();
        }

        private void grab(Item it) {
            held = it; claw = REEL;
            minerBounce = 0.5f;
            switch (it.kind) {
                case ROCK_S: case ROCK_L: sound(Sfx.THUNK); if (dyn > 0) pop(it.x, it.y - 70, "▼ 炸掉它", Color.WHITE, 36); break;
                case GEM: sound(Sfx.GEM); break;
                case CRITTER: {   // 小仓鼠把宝石交给爪子，开心地跑走
                    sound(Sfx.GEM);
                    Runner r = new Runner(); r.x = it.x; r.y = it.y; r.dir = it.dir; runners.add(r);
                    it.kind = GEM; it.r = 20; it.weight = 0.6f; it.value = VALUE[CRITTER];
                    pop(it.x, it.y - 60, "谢谢小仓鼠！", Color.rgb(255, 224, 178), 36);
                    break;
                }
                default: sound(Sfx.CLINK);
            }
            sparks(it.x, it.y, 6, Color.rgb(255, 241, 118));
        }

        private void boom() {
            if (held == null) return;
            Puff p = new Puff(); p.x = held.x; p.y = held.y; puffs.add(p);
            sparks(held.x, held.y, 14, Color.rgb(255, 204, 128));
            pop(held.x, held.y - 40, "砰！", Color.rgb(255, 171, 64), 60);
            items.remove(held);
            held = null;
            sound(Sfx.PUFF);
        }

        private void collect() {
            claw = SWING;
            if (held == null) return;
            Item it = held;
            held = null;
            items.remove(it);
            int v = it.value;
            minerBounce = 1;
            String msg;
            if (it.kind == BAG) {
                float r = random.nextFloat();
                if (!baby && r < 0.18f) { dyn++; dynPulse = 1; msg = "小炸药 +1"; v = 0; }
                else if (r < 0.36f) { strength = 1.5f; msg = "💪 大力气！"; v = 0; }
                else {
                    v = (baby ? 80 : 30) + random.nextInt(baby ? 320 : 520);
                    if (clover) v = v * 3 / 2;
                    msg = "+" + v;
                }
                sound(Sfx.BAG);
            } else {
                msg = "+" + v;
                if (it.kind == ROCK_S || it.kind == ROCK_L) sound(Sfx.THUNK);
                else sound(Sfx.COIN);
            }
            pop(PX + 120, 250, msg, it.kind == GEM ? Color.rgb(128, 222, 234) : Color.rgb(255, 213, 79), 56);
            if (v > 0) {
                roundMoney += v; wallet += v;
                int n = Math.min(8, 2 + v / 80);
                for (int i = 0; i < n; i++) { Coin co = new Coin(); co.x = PX + 40; co.y = 230; co.delay = i * 0.05f; coins.add(co); }
                if (!reachedPop && roundMoney >= target) {
                    reachedPop = true; targetPulse = 1;
                    pop(W / 2, 360, "达到目标啦！", Color.rgb(178, 255, 89), 64);
                    sound(Sfx.WIN);
                }
            }
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 160; i++) {
                Bit b = new Bit();
                double a = -Math.PI * random.nextFloat();
                float sp = 200 + random.nextFloat() * 360;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.45f + random.nextFloat() * 0.3f; b.color = color; b.star = i % 2 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.1f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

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
                sky = new LinearGradient(0, Y(0), 0, Y(SURFACE), Color.rgb(129, 212, 250), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                dirt = new LinearGradient(0, Y(SURFACE), 0, Y(H), Color.rgb(161, 122, 92), Color.rgb(93, 64, 55), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(SURFACE), paint);
            paint.setColor(Color.WHITE);
            paint.setShader(dirt);
            c.drawRect(0, Y(SURFACE), w, h, paint);
            paint.setShader(null);
            // 太阳和云
            paint.setColor(Color.rgb(255, 238, 88));
            c.drawCircle(X(1420), Y(70), 42 * s, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 3; i++) {
                float cx = ((i * 560 + time * (12 + i * 4)) % 1900) - 200, cy = 60 + i % 2 * 40;
                c.drawCircle(X(cx), Y(cy), 22 * s, paint);
                c.drawCircle(X(cx + 28), Y(cy - 10), 30 * s, paint);
                c.drawCircle(X(cx + 58), Y(cy), 22 * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 58), Y(cy + 22));
                c.drawRect(rect, paint);
            }
            // 地层纹路和小石子（固定位置）
            paint.setColor(Color.argb(40, 62, 39, 35));
            for (int layer = 0; layer < 4; layer++) {
                float by = 340 + layer * 150;
                path.reset();
                path.moveTo(X(0), Y(by));
                for (float x = 0; x <= W; x += 40) path.lineTo(X(x), Y(by + 14 * (float) Math.sin(x / 140 + layer)));
                path.lineTo(X(W), Y(by + 26)); path.lineTo(X(0), Y(by + 26)); path.close();
                c.drawPath(path, paint);
            }
            paint.setColor(Color.argb(60, 255, 255, 255));
            for (int i = 0; i < 40; i++) {
                float px = (i * 523 % 1560) + 20, py = 230 + (i * 197 % 650);
                c.drawCircle(X(px), Y(py), (3 + i % 4) * s, paint);
            }
            // 草地
            paint.setColor(Color.rgb(124, 179, 66));
            c.drawRect(0, Y(SURFACE - 16), w, Y(SURFACE + 6), paint);
            paint.setColor(Color.rgb(156, 204, 101));
            c.drawRect(0, Y(SURFACE - 16), w, Y(SURFACE - 8), paint);

            for (Item it : items) if (it != held) drawItem(c, it);
            for (Runner r : runners) {   // 跑走的小仓鼠：越跑越快，淡出
                float e = easeInCubic(Math.min(1, r.t / 1.6f));
                float x = r.x + r.dir * 900 * e;
                int a = (int) (255 * (1 - e));
                c.save();
                c.translate(X(x), Y(r.y + (float) Math.abs(Math.sin(r.t * 18)) * -8));
                c.scale(s * r.dir, s);
                drawHamster(c, false, a, r.t);
                c.restore();
            }
            drawSurface(c);
            drawClaw(c);
            for (Puff p : puffs) {   // 一团彩色的烟，向外散开淡出
                float t = p.t / 0.7f, e = easeOutCubic(t);
                int a = (int) (200 * (1 - t));
                for (int i = 0; i < 7; i++) {
                    double ang = i * Math.PI * 2 / 7 + p.t;
                    float d = 20 + 70 * e;
                    paint.setColor(Color.argb(a, i % 2 == 0 ? 255 : 236, i % 3 == 0 ? 224 : 239, i % 2 == 0 ? 178 : 241));
                    c.drawCircle(X(p.x + (float) Math.cos(ang) * d), Y(p.y + (float) Math.sin(ang) * d), (26 + 20 * e) * s, paint);
                }
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(28 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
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
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) {
                if (state == SHOP) drawShop(c, w, h);
                else drawCard(c, w, h);
            }
        }

        private void blob(Item it, float k) {
            path.reset();
            for (int i = 0; i <= 9; i++) {
                double a = (i % 9) * Math.PI * 2 / 9;
                float rr = it.r * it.shape[i % 9] * k;
                float x = X(it.x + (float) Math.cos(a) * rr * 1.12f), y = Y(it.y + (float) Math.sin(a) * rr * 0.92f);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
        }

        private void drawItem(Canvas c, Item it) {
            switch (it.kind) {
                case GOLD_S: case GOLD_M: case GOLD_L: {
                    paint.setColor(Color.rgb(230, 162, 0));
                    blob(it, 1); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(255, 202, 40));
                    c.save(); c.translate(-it.r * 0.08f * s, -it.r * 0.1f * s);
                    blob(it, 0.84f); c.drawPath(path, paint);
                    c.restore();
                    paint.setColor(Color.argb(170, 255, 248, 200));
                    rect.set(X(it.x - it.r * 0.55f), Y(it.y - it.r * 0.55f), X(it.x - it.r * 0.15f), Y(it.y - it.r * 0.3f));
                    c.drawOval(rect, paint);
                    twinkle(c, it.x + it.r * 0.4f, it.y - it.r * 0.4f, it.phase, it.r * 0.5f);
                    break;
                }
                case ROCK_S: case ROCK_L: {
                    paint.setColor(Color.rgb(96, 125, 139));
                    blob(it, 1); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(144, 164, 174));
                    c.save(); c.translate(-it.r * 0.08f * s, -it.r * 0.12f * s);
                    blob(it, 0.8f); c.drawPath(path, paint);
                    c.restore();
                    paint.setColor(Color.argb(110, 55, 71, 79));
                    paint.setStrokeWidth(3 * s);
                    c.drawLine(X(it.x - it.r * 0.2f), Y(it.y - it.r * 0.3f), X(it.x), Y(it.y + it.r * 0.05f), paint);
                    c.drawLine(X(it.x), Y(it.y + it.r * 0.05f), X(it.x + it.r * 0.25f), Y(it.y + it.r * 0.1f), paint);
                    break;
                }
                case GEM: drawGem(c, it.x, it.y, it.r, it.gemColor, it.phase); break;
                case BAG: {
                    float r = it.r, sw = (float) Math.sin(time * 2 + it.phase) * 4;
                    c.save();
                    c.rotate(sw, X(it.x), Y(it.y - r));
                    paint.setColor(Color.rgb(188, 140, 90));
                    rect.set(X(it.x - r), Y(it.y - r * 0.6f), X(it.x + r), Y(it.y + r));
                    c.drawRoundRect(rect, r * 0.8f * s, r * 0.8f * s, paint);
                    paint.setColor(Color.rgb(161, 110, 66));
                    path.reset();
                    path.moveTo(X(it.x - r * 0.45f), Y(it.y - r * 0.55f));
                    path.lineTo(X(it.x - r * 0.6f), Y(it.y - r * 1.15f));
                    path.lineTo(X(it.x + r * 0.6f), Y(it.y - r * 1.15f));
                    path.lineTo(X(it.x + r * 0.45f), Y(it.y - r * 0.55f));
                    path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(229, 57, 53));
                    rect.set(X(it.x - r * 0.55f), Y(it.y - r * 0.68f), X(it.x + r * 0.55f), Y(it.y - r * 0.5f));
                    c.drawRoundRect(rect, 4 * s, 4 * s, paint);
                    text.setTextSize(r * 1.1f * s);
                    text.setColor(Color.rgb(255, 241, 118));
                    c.drawText("?", X(it.x), Y(it.y + r * 0.55f), text);
                    c.restore();
                    break;
                }
                case CRITTER: {
                    c.save();
                    float hop = it.wait > 0 ? 0 : (float) Math.abs(Math.sin(time * 14 + it.phase)) * -6;
                    c.translate(X(it.x), Y(it.y + hop));
                    c.scale(s * it.dir, s);
                    drawHamster(c, true, 255, time + it.phase);
                    c.restore();
                    break;
                }
            }
        }

        private void twinkle(Canvas c, float x, float y, float phase, float size) {
            float tw = (float) Math.sin(time * 2.2f + phase * 3);
            if (tw < 0.6f) return;
            float k = (tw - 0.6f) / 0.4f;
            paint.setColor(Color.argb((int) (230 * k), 255, 255, 255));
            float l = size * k;
            path.reset();
            path.moveTo(X(x), Y(y - l)); path.lineTo(X(x + l * 0.22f), Y(y)); path.lineTo(X(x), Y(y + l)); path.lineTo(X(x - l * 0.22f), Y(y)); path.close();
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(X(x - l), Y(y)); path.lineTo(X(x), Y(y + l * 0.22f)); path.lineTo(X(x + l), Y(y)); path.lineTo(X(x), Y(y - l * 0.22f)); path.close();
            c.drawPath(path, paint);
        }

        private void drawGem(Canvas c, float x, float y, float r, int color, float phase) {
            path.reset();
            path.moveTo(X(x - r * 0.6f), Y(y - r * 0.7f));
            path.lineTo(X(x + r * 0.6f), Y(y - r * 0.7f));
            path.lineTo(X(x + r * 1.1f), Y(y - r * 0.15f));
            path.lineTo(X(x), Y(y + r * 1.05f));
            path.lineTo(X(x - r * 1.1f), Y(y - r * 0.15f));
            path.close();
            paint.setColor(color);
            c.drawPath(path, paint);
            paint.setColor(Color.argb(140, 255, 255, 255));
            path.reset();
            path.moveTo(X(x - r * 0.6f), Y(y - r * 0.7f));
            path.lineTo(X(x), Y(y - r * 0.7f));
            path.lineTo(X(x - r * 0.3f), Y(y - r * 0.15f));
            path.lineTo(X(x - r * 1.1f), Y(y - r * 0.15f));
            path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(70, 0, 0, 0));
            path.reset();
            path.moveTo(X(x + r * 0.3f), Y(y - r * 0.15f));
            path.lineTo(X(x + r * 1.1f), Y(y - r * 0.15f));
            path.lineTo(X(x), Y(y + r * 1.05f));
            path.close();
            c.drawPath(path, paint);
            twinkle(c, x + r * 0.5f, y - r * 0.6f, phase, r * 0.9f);
        }

        /** 小仓鼠：原点在身体中间，面朝右。carry = 举着宝石。 */
        private void drawHamster(Canvas c, boolean carry, int alpha, float t) {
            int a = alpha << 24;
            float leg = (float) Math.sin(t * 16) * 5;
            paint.setColor(0x00A1887F | a);   // 脚
            c.drawCircle(-12 + leg, 22, 7, paint);
            c.drawCircle(12 - leg, 22, 7, paint);
            paint.setColor(0x00FFCC80 | a);   // 身体
            rect.set(-30, -20, 30, 26);
            c.drawOval(rect, paint);
            paint.setColor(0x00FFF3E0 | a);
            rect.set(-12, -4, 22, 24);
            c.drawOval(rect, paint);
            paint.setColor(0x00FFB74D | a);   // 耳朵
            c.drawCircle(-12, -20, 8, paint);
            c.drawCircle(10, -22, 8, paint);
            paint.setColor(0x00F48FB1 | a);
            c.drawCircle(-12, -20, 4, paint);
            c.drawCircle(10, -22, 4, paint);
            paint.setColor(0x00212121 | a);   // 眼睛和鼻子
            c.drawCircle(14, -6, 4, paint);
            paint.setColor(0x00F06292 | a);
            c.drawCircle(28, 0, 3.5f, paint);
            paint.setColor(0x00FF8A80 | a);   // 腮红
            c.drawCircle(18, 6, 4, paint);
            if (carry) {   // 举着宝石
                paint.setColor(0x00FFCC80 | a);
                c.drawCircle(20, -24, 6, paint);
                float gs = 13;
                float gy = -44 + (float) Math.sin(t * 6) * 2;
                path.reset();
                path.moveTo(20 - gs * 0.6f, gy - gs * 0.7f);
                path.lineTo(20 + gs * 0.6f, gy - gs * 0.7f);
                path.lineTo(20 + gs * 1.1f, gy - gs * 0.15f);
                path.lineTo(20, gy + gs * 1.05f);
                path.lineTo(20 - gs * 1.1f, gy - gs * 0.15f);
                path.close();
                paint.setColor(0x004DD0E1 | a);
                c.drawPath(path, paint);
                paint.setColor(Color.argb(alpha * 150 / 255, 255, 255, 255));
                c.drawCircle(16, gy - 4, 3, paint);
            }
        }

        /** 地面上的绞盘、滑轮和小矿工。 */
        private void drawSurface(Canvas c) {
            // 木头支架
            paint.setColor(Color.rgb(141, 103, 70));
            paint.setStrokeWidth(12 * s);
            c.drawLine(X(740), Y(SURFACE - 10), X(PX), Y(PY - 70), paint);
            c.drawLine(X(860), Y(SURFACE - 10), X(PX), Y(PY - 70), paint);
            // 绞盘（拉绳时转）
            float dx = 700, dy = 150;
            paint.setColor(Color.rgb(121, 85, 72));
            c.drawCircle(X(dx), Y(dy), 34 * s, paint);
            paint.setColor(Color.rgb(188, 143, 98));
            c.drawCircle(X(dx), Y(dy), 26 * s, paint);
            paint.setColor(Color.rgb(93, 64, 55));
            paint.setStrokeWidth(5 * s);
            for (int i = 0; i < 4; i++) {
                double a = crank + i * Math.PI / 2;
                c.drawLine(X(dx), Y(dy), X(dx + (float) Math.cos(a) * 30), Y(dy + (float) Math.sin(a) * 30), paint);
            }
            // 绳子从绞盘到滑轮
            paint.setColor(Color.rgb(62, 39, 35));
            paint.setStrokeWidth(4 * s);
            c.drawLine(X(dx), Y(dy - 26), X(PX), Y(PY - 70), paint);
            c.drawLine(X(PX), Y(PY - 70), X(PX), Y(PY), paint);
            paint.setColor(Color.rgb(176, 190, 197));
            c.drawCircle(X(PX), Y(PY - 70), 12 * s, paint);
            paint.setColor(Color.rgb(96, 125, 139));
            c.drawCircle(X(PX), Y(PY), 9 * s, paint);
            // 小矿工：站在绞盘左边摇把手，拉东西时一上一下
            float pull = claw == REEL ? (float) Math.sin(time * (held != null && held.weight >= 4 ? 8 : 16)) : 0;
            float bounce = minerBounce > 0 ? (float) Math.sin((1 - minerBounce) * Math.PI * 3) * minerBounce * 0.12f : 0;
            float mx = 620, my = SURFACE - 16;
            c.save();
            c.scale(1 - bounce, 1 + bounce, X(mx), Y(my));
            c.translate(X(mx), Y(my));
            c.scale(s, s);
            paint.setColor(Color.rgb(93, 64, 55));   // 鞋
            rect.set(-26, -12, -4, 0); c.drawRoundRect(rect, 6, 6, paint);
            rect.set(6, -12, 28, 0); c.drawRoundRect(rect, 6, 6, paint);
            paint.setColor(Color.rgb(66, 133, 244));   // 背带裤
            rect.set(-24, -62, 24, -10); c.drawRoundRect(rect, 12, 12, paint);
            paint.setColor(Color.rgb(255, 112, 67));   // 衣服
            rect.set(-26, -86, 26, -50); c.drawRoundRect(rect, 14, 14, paint);
            paint.setColor(Color.rgb(66, 133, 244));
            c.drawRect(-14, -74, 14, -54, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(-9, -66, 3, paint);
            c.drawCircle(9, -66, 3, paint);
            // 手臂伸向摇把
            paint.setColor(Color.rgb(255, 204, 128));
            paint.setStrokeWidth(10);
            c.drawLine(18, -72, 58, -58 + pull * 14, paint);
            c.drawCircle(60, -58 + pull * 14, 8, paint);
            // 头
            paint.setColor(Color.rgb(255, 204, 128));
            c.drawCircle(0, -112, 28, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(9, -114, 3.5f, paint);
            c.drawCircle(-5, -114, 3.5f, paint);
            paint.setColor(Color.rgb(255, 138, 128));
            c.drawCircle(16, -104, 5, paint);
            c.drawCircle(-14, -104, 5, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(-6, -108, 10, -96);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            // 安全帽 + 头灯
            paint.setColor(Color.rgb(255, 193, 7));
            rect.set(-30, -146, 30, -106);
            c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(Color.rgb(255, 160, 0));
            rect.set(-36, -130, 36, -122);
            c.drawRoundRect(rect, 4, 4, paint);
            paint.setColor(Color.rgb(255, 249, 196));
            c.drawCircle(0, -136, 7, paint);
            if (held != null && held.weight >= 4 && claw == REEL) {   // 很重：冒汗
                paint.setColor(Color.rgb(129, 212, 250));
                float dy2 = (time * 40) % 20;
                c.drawCircle(-30, -120 + dy2, 4, paint);
            }
            c.restore();
        }

        private void drawClaw(Canvas c) {
            float tx = tipX(), ty = tipY();
            paint.setColor(Color.rgb(62, 39, 35));
            paint.setStrokeWidth(4 * s);
            c.drawLine(X(PX), Y(PY), X(tx), Y(ty), paint);
            if (held != null) drawItem(c, held);
            // 小炸药顺着绳子滑下去
            if (dynT >= 0) {
                float e = easeInCubic(Math.min(1, dynT));
                float x = PX + (tx - PX) * e, y = PY + (ty - PY) * e;
                c.save();
                c.translate(X(x), Y(y));
                c.rotate(time * 720);
                c.scale(s, s);
                drawDynamite(c);
                c.restore();
            }
            c.save();
            c.translate(X(tx), Y(ty));
            c.rotate(-angle);
            c.scale(s, s);
            paint.setColor(Color.rgb(120, 144, 156));
            rect.set(-14, -10, 14, 8);
            c.drawRoundRect(rect, 5, 5, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Color.rgb(176, 190, 197));
            float open = 18 + 22 * clawOpen;
            for (int sd = -1; sd <= 1; sd += 2) {
                c.save();
                c.rotate(sd * open, sd * 8, 4);
                path.reset();
                path.moveTo(sd * 8, 4);
                path.quadTo(sd * 30, 22, sd * 12, 42);
                c.drawPath(path, paint);
                c.restore();
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawDynamite(Canvas c) {
            paint.setColor(Color.rgb(229, 57, 53));
            rect.set(-8, -20, 8, 20);
            c.drawRoundRect(rect, 5, 5, paint);
            paint.setColor(Color.rgb(255, 205, 210));
            c.drawRect(-8, -6, 8, -2, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(0, -26, 5, paint);
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private float moneyPillX, moneyPillY;

        private void drawHud(Canvas c, int w, int h) {
            float size = h * 0.036f, cy = h * 0.055f, left = w * 0.02f, right = w * 0.98f;
            String a = "💰 " + Math.round(shownMoney);
            float wa = Math.max(pw("💰 88888", size), pw(a, size));
            moneyPillX = left + wa / 2; moneyPillY = cy;
            // 飞向钱数胶囊的金币（屏幕坐标里插值，先慢后快）
            for (Coin co : coins) {
                float t = Math.max(0, Math.min(1, (co.t - co.delay) / 0.6f));
                if (co.t < co.delay) continue;
                float e = easeInCubic(t);
                float sx = X(co.x), sy = Y(co.y);
                float x = sx + (moneyPillX - sx) * e, y = sy + (moneyPillY - sy) * e - (float) Math.sin(t * Math.PI) * 80 * s;
                paint.setColor(Color.rgb(255, 193, 7));
                c.drawCircle(x, y, 14 * s, paint);
                paint.setColor(Color.rgb(255, 236, 179));
                c.drawCircle(x - 3 * s, y - 3 * s, 6 * s, paint);
            }
            if (state == TITLE) return;
            pill(c, moneyPillX, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(moneyPulse * Math.PI), wa);
            boolean met = roundMoney >= target;
            String b = (met ? "✓ 目标 " : "目标 ") + target;
            float wb = Math.max(pw("✓ 目标 88888", size), pw(b, size));
            pill(c, left + wa + size * 0.5f + wb / 2, cy, b, size, met ? Color.rgb(178, 255, 89) : Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(targetPulse * Math.PI), wb);
            int sec = (int) Math.ceil(timeLeft);
            boolean hurry = sec <= 10 && state == PLAY;
            String ts = "⏱ " + sec + " 秒";
            float wt = Math.max(pw("⏱ 88 秒", size), pw(ts, size));
            pill(c, right - wt / 2, cy, ts, size, hurry ? Color.rgb(255, 138, 128) : Color.WHITE, 1 + 0.08f * (float) Math.sin(timePulse * Math.PI), wt);
            String ls = "第 " + level + " 关";
            float wl = Math.max(pw("第 88 关", size), pw(ls, size));
            pill(c, right - wt - size * 0.5f - wl / 2, cy, ls, size, Color.WHITE, 1, wl);
            float y2 = cy + size * 2f;
            if (!baby || dyn > 0) {
                String ds = "▼ 炸药 ×" + dyn;
                float wd = Math.max(pw("▼ 炸药 ×88", size), pw(ds, size));
                pill(c, left + wd / 2, y2, ds, size, dyn > 0 ? Color.rgb(255, 171, 145) : Color.argb(150, 255, 255, 255), 1 + 0.08f * (float) Math.sin(dynPulse * Math.PI), wd);
            }
            float rx = right;
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, rx - wbb / 2, y2, bs, size, Color.rgb(255, 205, 210), 1, wbb);
                rx -= wbb + size * 0.5f;
            }
            if (strength > 1) {
                String ps = "💪 大力";
                float wp = pw(ps, size);
                pill(c, rx - wp / 2, y2, ps, size, Color.rgb(255, 213, 79), 1, wp);
            }
        }

        private void cardFrame(Canvas c, int w, int h, float cw, float ch, float cy) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cx = w / 2f, rad = h * 0.04f;
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 62, 44, 34));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
        }

        private void drawCard(Canvas c, int w, int h) {
            float cw = w * 0.54f, ch = h * 0.56f, cx = w / 2f, cy = h * 0.52f;
            c.save();
            cardFrame(c, w, h, cw, ch, cy);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(255, 213, 79);
            if (state == TITLE) {
                title = "挖宝矿工";
                sub = unlocked > 1 ? "◀  第 " + pickLevel + " 关  ▶" : "第 1 关";
                l1 = baby ? "按 OK 放爪子，抓金子和宝石" : "按 OK 放爪子 · 抓到石头按 ▼ 扔小炸药";
                l2 = "时间到之前，钱够目标就过关";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "第 " + level + " 关 · 💰 " + roundMoney + " / " + target;
                l1 = "◀ 重新开始这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == CLEAR) {
                title = "过关啦！"; tc = Color.rgb(178, 255, 89);
                sub = "这一关赚了 💰 " + roundMoney;
                l1 = "钱包里有 💰 " + wallet + "，去小商店看看吧"; hint = "按 OK 去商店";
            } else {
                title = "差一点点！"; tc = Color.WHITE;
                sub = "赚了 💰 " + roundMoney + "，目标是 " + target;
                l1 = "先抓大金块和宝石，会更快哦"; hint = "按 OK 再试一次吧！";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 224, 178));
            text.setTextSize(h * 0.045f);
            c.drawText(sub, cx, y + ch * 0.36f, text);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.5f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.59f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.71f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.048f);
            float pulse = 1 + 0.04f * (float) Math.sin(time * 4);
            c.save();
            c.scale(pulse, pulse, cx, y + ch * 0.87f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
            c.restore();
        }

        // 宝宝模式没有石头，用不上炸药，换成多给时间的沙漏
        private final String[] SHOP_NAME = {"大力药水", baby ? "沙漏" : "小炸药", "幸运草"};
        private final String[] SHOP_DESC = {"下一关拉得快", baby ? "下一关多 15 秒" : "炸掉石头", "下一关福袋多"};

        private void drawShop(Canvas c, int w, int h) {
            float cw = w * 0.74f, ch = h * 0.66f, cx = w / 2f, cy = h * 0.53f;
            c.save();
            cardFrame(c, w, h, cw, ch, cy);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.07f);
            c.drawText("小商店", cx, y + ch * 0.15f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.04f);
            c.drawText("钱包 💰 " + wallet, cx, y + ch * 0.26f, text);
            float bw = cw * 0.2f, gap = cw * 0.04f, bh = ch * 0.46f;
            float x0 = cx - (bw * 4 + gap * 3) / 2, by = y + ch * 0.33f;
            for (int i = 0; i < 4; i++) {
                float bx = x0 + i * (bw + gap) + bw / 2;
                float shake = i == shakeIdx && shopShake > 0 ? (float) Math.sin(shopShake * 30) * shopShake * 12 * s : 0;
                c.save();
                c.translate(shake, 0);
                c.scale(shopScale[i], shopScale[i], bx, by + bh / 2);
                boolean sel = i == shopSel;
                paint.setColor(sel ? Color.argb(255, 121, 85, 72) : Color.argb(255, 93, 64, 55));
                rect.set(bx - bw / 2, by, bx + bw / 2, by + bh);
                c.drawRoundRect(rect, h * 0.025f, h * 0.025f, paint);
                if (sel) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5 * s);
                    paint.setColor(Color.argb((int) (180 + 70 * Math.sin(time * 6)), 255, 213, 79));
                    c.drawRoundRect(rect, h * 0.025f, h * 0.025f, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                float iy = by + bh * 0.32f;
                c.save();
                c.translate(bx, iy);
                c.scale(s * 1.6f, s * 1.6f);
                if (i == 0) drawPotion(c);
                else if (i == 1) { if (baby) drawHourglass(c); else drawDynamite(c); }
                else if (i == 2) drawClover(c);
                else drawGo(c);
                c.restore();
                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.034f);
                c.drawText(i == 3 ? "出发！" : SHOP_NAME[i], bx, by + bh * 0.66f, text);
                text.setTextSize(h * 0.024f);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText(i == 3 ? "去第 " + (level + 1) + " 关" : SHOP_DESC[i], bx, by + bh * 0.78f, text);
                if (i < 3) {
                    boolean can = wallet >= price(i);
                    text.setTextSize(h * 0.03f);
                    text.setColor(bought[i] ? Color.rgb(178, 255, 89) : can ? Color.rgb(255, 213, 79) : Color.rgb(255, 138, 128));
                    c.drawText(bought[i] ? "已买 ✓" : "💰 " + price(i), bx, by + bh * 0.92f, text);
                }
                c.restore();
            }
            text.setColor(Color.argb(220, 255, 255, 255));
            text.setTextSize(h * 0.03f);
            c.drawText("◀ ▶ 选择　OK 购买　　▲ 音乐：" + (musicOn ? "开" : "关") + "　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.92f, text);
            c.restore();
        }

        private void drawPotion(Canvas c) {
            paint.setColor(Color.rgb(207, 216, 220));
            c.drawRect(-6, -26, 6, -14, paint);
            paint.setColor(Color.rgb(141, 110, 99));
            c.drawRect(-8, -32, 8, -26, paint);
            paint.setColor(Color.rgb(236, 64, 122));
            c.drawCircle(0, 2, 18, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(-6, -4, 5, paint);
        }

        private void drawHourglass(Canvas c) {
            paint.setColor(Color.rgb(141, 110, 99));
            c.drawRect(-18, -28, 18, -22, paint);
            c.drawRect(-18, 22, 18, 28, paint);
            paint.setColor(Color.argb(200, 225, 245, 254));
            path.reset();
            path.moveTo(-14, -22); path.lineTo(14, -22); path.lineTo(2, 0); path.lineTo(14, 22); path.lineTo(-14, 22); path.lineTo(-2, 0); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            path.reset();
            path.moveTo(-8, -14); path.lineTo(8, -14); path.lineTo(0, -2); path.close();
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(0, 8); path.lineTo(12, 22); path.lineTo(-12, 22); path.close();
            c.drawPath(path, paint);
        }

        private void drawClover(Canvas c) {
            paint.setColor(Color.rgb(67, 160, 71));
            paint.setStrokeWidth(4);
            c.drawLine(0, 4, 6, 28, paint);
            paint.setColor(Color.rgb(102, 187, 106));
            c.drawCircle(-9, -6, 10, paint);
            c.drawCircle(9, -6, 10, paint);
            c.drawCircle(-9, 10, 10, paint);
            c.drawCircle(9, 10, 10, paint);
            paint.setColor(Color.rgb(165, 214, 167));
            c.drawCircle(-11, -8, 3, paint);
        }

        private void drawGo(Canvas c) {
            paint.setColor(Color.rgb(102, 187, 106));
            c.drawCircle(0, 0, 24, paint);
            paint.setColor(Color.WHITE);
            path.reset();
            path.moveTo(-8, -12); path.lineTo(12, 0); path.lineTo(-8, 12); path.close();
            c.drawPath(path, paint);
        }
    }
}
