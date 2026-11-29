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
            Critter pet;
        }
        static final class Runner { float x, y, t; int dir; Critter pet; }
        static final class Puff { float x, y, t; }
        static final class Coin { float x, y, t, delay; }

        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Runner> runners = new ArrayList<>();
        private final ArrayList<Puff> puffs = new ArrayList<>();
        private final ArrayList<Coin> coins = new ArrayList<>();
        private final Ui ui = new Ui();
        private final Toon miner = new Toon();   // 地面上摇绞盘的小矿工
        private final Paint olp = new Paint(Paint.ANTI_ALIAS_FLAG);   // 物体的深色描边
        private float minerMood;   // >0 开心，<0 沮丧（秒）
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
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
        private float timeLeft, time, cardT, moneyPulse, timePulse, dynPulse, shownMoney, targetPulse;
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
            miner.hat = Toon.HAT_HELMET; miner.hatColor = 0xFFFFC107; miner.shirt = 0xFFFF7043; miner.pants = 0xFF4285F4;
            miner.shoes = 0xFF5D4037; miner.skin = 0xFFFFDDC1; miner.rebuild();
            olp.setColor(Toon.OUTLINE);
            olp.setStyle(Paint.Style.STROKE);
            olp.setStrokeJoin(Paint.Join.ROUND);
            olp.setStrokeCap(Paint.Cap.ROUND);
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
            runners.clear(); puffs.clear(); coins.clear(); ui.fx.clear(); minerMood = 0;
            state = PLAY;
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
            if (strength > 1) pop(PX, 330, "💪 大力气！", 0xFFFFA000, 50);
            if (clover) pop(PX, 400, "🍀 福袋变多啦", 0xFF43A047, 44);
            if (hourglassNext) pop(PX, 470, "⏳ 多 15 秒", 0xFF039BE5, 44);
        }

        private void endRound() {
            if (music != null) music.pause();
            cardT = -0.08f;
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
                    it.pet = hamster();
                }
                items.add(it);
                return;
            }
        }

        /** 小仓鼠：角色库的小老鼠换成奶黄色、圆耳朵、短尾巴。 */
        private static Critter hamster() {
            Critter k = Critter.mouse();
            k.body = 0xFFFFCC80; k.belly = 0xFFFFF3E0; k.inner = 0xFFF48FB1;
            k.ears = Critter.EAR_BEAR; k.tail = Critter.TAIL_BALL; k.whiskers = true;
            k.rebuild();
            return k;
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
                } else if (state == CLEAR && cardT > 0.12f) openShop();
                else if (state == TRY && cardT > 0.12f) { sound(Sfx.START); startRound(level); }
                else if (state == SHOP && cardT > 0.12f) buy(shopSel);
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
            cardT += dt;   // 秒
            moneyPulse = Math.max(0, moneyPulse - dt * 4);
            timePulse = Math.max(0, timePulse - dt * 3);
            dynPulse = Math.max(0, dynPulse - dt * 3);
            targetPulse = Math.max(0, targetPulse - dt * 2);
            shopShake = Math.max(0, shopShake - dt * 3);
            for (int i = 0; i < 4; i++) {
                float tgt = state == SHOP && i == shopSel ? 1.08f : 1f;
                shopScale[i] += (tgt - shopScale[i]) * Math.min(1, dt * 10);
            }
            shownMoney += (roundMoney - shownMoney) * Math.min(1, dt * 8);
            if (Math.abs(roundMoney - shownMoney) < 0.5f) shownMoney = roundMoney;

            ui.fx.update(dt);
            updateMiner(dt);
            for (int i = puffs.size() - 1; i >= 0; i--) { Puff p = puffs.get(i); p.t += dt; if (p.t > 0.7f) puffs.remove(i); }
            for (int i = runners.size() - 1; i >= 0; i--) { Runner r = runners.get(i); r.t += dt; r.pet.update(dt); if (r.t > 1.6f) runners.remove(i); }
            for (Item it : items) if (it.pet != null) {
                it.pet.pose = it.wait > 0 || state != PLAY && state != TITLE ? Toon.IDLE : Toon.WALK;
                it.pet.face = it.dir;
                it.pet.update(dt);
            }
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
            miner.poke();
            switch (it.kind) {
                case ROCK_S: case ROCK_L: sound(Sfx.THUNK); minerMood = -1.2f; if (dyn > 0) pop(it.x, it.y - 70, "▼ 炸掉它", 0xFFFF7043, 36); break;
                case GEM: sound(Sfx.GEM); break;
                case CRITTER: {   // 小仓鼠把宝石交给爪子，开心地跑走
                    sound(Sfx.GEM);
                    Runner r = new Runner(); r.x = it.x; r.y = it.y; r.dir = it.dir; r.pet = it.pet; runners.add(r);
                    r.pet.pose = Toon.HAPPY; r.pet.poke();
                    it.kind = GEM; it.r = 20; it.weight = 0.6f; it.value = VALUE[CRITTER]; it.pet = null;
                    pop(it.x, it.y - 60, "谢谢小仓鼠！", 0xFFFF8A65, 36);
                    break;
                }
                default: sound(Sfx.CLINK);
            }
            ui.fx.burst(it.x, it.y, 0xFFFFEE58, 6);
        }

        private void boom() {
            if (held == null) return;
            Puff p = new Puff(); p.x = held.x; p.y = held.y; puffs.add(p);
            ui.fx.burst(held.x, held.y, 0xFFFFCC80, 14);
            pop(held.x, held.y - 40, "砰！", 0xFFFF9100, 60);
            minerMood = 0;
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
            miner.land(0.8f);
            if (it.kind != ROCK_S && it.kind != ROCK_L) minerMood = 1.2f;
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
            pop(PX + 120, 250, msg, it.kind == GEM ? 0xFF00ACC1 : 0xFFFFA000, 56);
            if (v > 0) {
                roundMoney += v; wallet += v;
                int n = Math.min(8, 2 + v / 80);
                for (int i = 0; i < n; i++) { Coin co = new Coin(); co.x = PX + 40; co.y = 230; co.delay = i * 0.05f; coins.add(co); }
                if (!reachedPop && roundMoney >= target) {
                    reachedPop = true; targetPulse = 1;
                    pop(W / 2, 360, "达到目标啦！", 0xFF43A047, 64);
                    ui.fx.burst(W / 2, 360, 0, 20, Ui.Fx.CONFETTI);
                    miner.jump(1);
                    sound(Sfx.WIN);
                }
            }
        }

        private void pop(float x, float y, String s, int color, float size) { ui.fx.text(x, y, s, color, size); }

        /** 小矿工的动作：拉绳时摇把手，抓到宝贝开心，抓到石头沮丧，结算时跟着结果做表情。 */
        private void updateMiner(float dt) {
            if (minerMood > 0) minerMood = Math.max(0, minerMood - dt);
            else if (minerMood < 0) minerMood = Math.min(0, minerMood + dt);
            int pose = Toon.IDLE;
            if (state == CLEAR || state == SHOP) pose = Toon.HAPPY;
            else if (state == TRY) pose = Toon.SAD;
            else if (state == TITLE) pose = Toon.WAVE;
            else if (minerMood > 0) pose = Toon.HAPPY;
            else if (minerMood < 0) pose = Toon.SAD;
            else if (claw == REEL && held != null && held.weight >= 4) pose = Toon.THINK;
            miner.pose = pose;
            boolean crank = state == PLAY && (pose == Toon.IDLE || pose == Toon.THINK);
            miner.holding = crank;
            if (crank) {
                float pull = claw == REEL ? (float) Math.sin(time * (held != null && held.weight >= 4 ? 8 : 16)) : 0;
                miner.aim = -30 + pull * 22;
            }
            miner.update(dt);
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
            ui.frame(s, ox, oy, w, h);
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
                r.pet.pose = r.t > 0.35f ? Toon.RUN : Toon.HAPPY;
                r.pet.face = r.dir;
                r.pet.alpha = 1 - e;
                r.pet.draw(c, X(x), Y(r.y + 30), 72 * s);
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
            ui.fx.draw(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) {
                if (state == SHOP) drawShop(c);
                else drawCard(c);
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
            lastCanvas = c;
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
                    outline(it);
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
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    c.drawCircle(X(it.x - it.r * 0.4f), Y(it.y - it.r * 0.4f), it.r * 0.12f * s, paint);
                    outline(it);
                    break;
                }
                case GEM: drawGem(c, it.x, it.y, it.r, it.gemColor, it.phase); break;
                case BAG: {
                    float r = it.r, sw = (float) Math.sin(time * 2 + it.phase) * 4;
                    c.save();
                    c.rotate(sw, X(it.x), Y(it.y - r));
                    float o = Math.max(2, r * 0.1f);
                    path.reset();
                    path.moveTo(X(it.x - r * 0.45f), Y(it.y - r * 0.55f));
                    path.lineTo(X(it.x - r * 0.6f), Y(it.y - r * 1.15f));
                    path.lineTo(X(it.x + r * 0.6f), Y(it.y - r * 1.15f));
                    path.lineTo(X(it.x + r * 0.45f), Y(it.y - r * 0.55f));
                    path.close();
                    olp.setStrokeWidth(o * 2 * s);
                    c.drawPath(path, olp);
                    paint.setColor(Toon.OUTLINE);
                    rect.set(X(it.x - r - o), Y(it.y - r * 0.6f - o), X(it.x + r + o), Y(it.y + r + o));
                    c.drawRoundRect(rect, (r * 0.8f + o) * s, (r * 0.8f + o) * s, paint);
                    paint.setColor(Color.rgb(188, 140, 90));
                    rect.set(X(it.x - r), Y(it.y - r * 0.6f), X(it.x + r), Y(it.y + r));
                    c.drawRoundRect(rect, r * 0.8f * s, r * 0.8f * s, paint);
                    paint.setColor(Color.argb(50, 40, 20, 40));   // 下半边暗一点
                    rect.set(X(it.x - r), Y(it.y + r * 0.3f), X(it.x + r), Y(it.y + r));
                    c.drawRoundRect(rect, r * 0.6f * s, r * 0.6f * s, paint);
                    paint.setColor(Color.rgb(161, 110, 66));
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(229, 57, 53));
                    rect.set(X(it.x - r * 0.55f), Y(it.y - r * 0.68f), X(it.x + r * 0.55f), Y(it.y - r * 0.5f));
                    c.drawRoundRect(rect, 4 * s, 4 * s, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    c.drawCircle(X(it.x - r * 0.5f), Y(it.y - r * 0.2f), r * 0.14f * s, paint);
                    ui.label(c, "?", it.x, it.y + r * 0.55f, r * 1.1f, 0xFFFFF176, Toon.OUTLINE, Paint.Align.CENTER);
                    c.restore();
                    break;
                }
                case CRITTER: {   // 小仓鼠抱着宝石：宝石在头顶上一晃一晃
                    if (it.pet != null) it.pet.draw(c, X(it.x), Y(it.y + 30), 72 * s);
                    drawGem(c, it.x + it.dir * 6, it.y - 44 + (float) Math.sin(time * 6 + it.phase) * 3, 12, GEM_COLORS[0], it.phase);
                    break;
                }
            }
        }

        /** 描一圈深色边（金块、石头的不规则轮廓）。 */
        private void outline(Item it) {
            blob(it, 1);
            olp.setStrokeWidth(Math.max(2.5f, it.r * 0.1f) * s);
            lastCanvas.drawPath(path, olp);
        }

        private Canvas lastCanvas;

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
            olp.setStrokeWidth(Math.max(2.5f, r * 0.14f) * 2 * s);
            c.drawPath(path, olp);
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
            // 小矿工：站在绞盘左边摇把手（场景里的那个，卡片出来时淡出，卡片里再画一个）
            float ma = state == PLAY ? 1 : 1 - Ui.clamp(Math.max(0, cardT) / 0.3f);
            if (state == TITLE) ma = 1;
            if (ma > 0.01f) {
                miner.alpha = ma;
                miner.draw(c, X(640), Y(SURFACE - 14), 150 * s);
                miner.alpha = 1;
                if (held != null && held.weight >= 4 && claw == REEL) {   // 很重：冒汗
                    paint.setColor(Color.rgb(129, 212, 250));
                    float dy2 = (time * 40) % 20;
                    c.drawCircle(X(600), Y(70 + dy2), 4 * s, paint);
                }
            }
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
            paint.setColor(Toon.OUTLINE);
            rect.set(-11, -23, 11, 23);
            c.drawRoundRect(rect, 7, 7, paint);
            c.drawCircle(0, -26, 8, paint);
            paint.setColor(Color.rgb(229, 57, 53));
            rect.set(-8, -20, 8, 20);
            c.drawRoundRect(rect, 5, 5, paint);
            paint.setColor(Color.rgb(255, 205, 210));
            c.drawRect(-8, -6, 8, -2, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(0, -26, 5, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            c.drawRect(-5, -16, -2, 14, paint);
        }

        private float moneyPillX, moneyPillY;

        private void drawHud(Canvas c, int w, int h) {
            moneyPillX = X(20 + 32); moneyPillY = Y(22 + 32);
            // 飞向钱数胶囊的金币（屏幕坐标里插值，先慢后快）
            for (Coin co : coins) {
                float t = Math.max(0, Math.min(1, (co.t - co.delay) / 0.6f));
                if (co.t < co.delay) continue;
                float e = easeInCubic(t);
                float sx = X(co.x), sy = Y(co.y);
                float x = sx + (moneyPillX - sx) * e, y = sy + (moneyPillY - sy) * e - (float) Math.sin(t * Math.PI) * 80 * s;
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(x, y, 17 * s, paint);
                paint.setColor(Color.rgb(255, 193, 7));
                c.drawCircle(x, y, 14 * s, paint);
                paint.setColor(Color.rgb(255, 236, 179));
                c.drawCircle(x - 3 * s, y - 3 * s, 6 * s, paint);
            }
            if (state == TITLE) return;
            ui.pill(c, 20, 22, 270, "💰", "" + Math.round(shownMoney), 0xFFFFA726, moneyPulse);
            boolean met = roundMoney >= target;
            ui.pill(c, 306, 22, 320, met ? "✓" : "🎯", "目标 " + target, met ? 0xFF66BB6A : 0xFF8D6E63, targetPulse);
            int sec = (int) Math.ceil(timeLeft);
            boolean hurry = sec <= 10 && state == PLAY;
            ui.pill(c, 1376, 22, 204, "⏱", sec + " 秒", hurry ? 0xFFFF5252 : 0xFF42A5F5, timePulse);
            ui.pill(c, 1140, 22, 220, null, "第 " + level + " 关", 0xFF7E57C2, 0);
            if (!baby || dyn > 0)
                ui.pill(c, 20, 100, 270, "▼", "炸药 ×" + dyn, dyn > 0 ? 0xFFEF5350 : 0xFFB0A0A6, dynPulse);
            float rx = 1580;
            if (baby) { ui.pill(c, rx - 290, 100, 290, "👶", "宝宝模式", 0xFF7E8CE0, 0); rx -= 306; }
            if (strength > 1) ui.pill(c, rx - 200, 100, 200, "💪", "大力", 0xFFFFA000, 0);
        }

        private void drawCard(Canvas c) {
            float t = Math.max(0, cardT);
            int accent = state == CLEAR ? 0xFF66BB6A : state == TRY ? 0xFFFF7043 : state == PAUSE ? 0xFFFFB300 : 0xFFFFA726;
            ui.beginCard(c, t, 920, 600, accent);
            String title, sub, l1, l2 = null, btn;
            if (state == TITLE) {
                title = "挖宝矿工";
                sub = unlocked > 1 ? "◀  第 " + pickLevel + " 关  ▶" : "第 1 关";
                l1 = baby ? "按 OK 放爪子，抓金子和宝石" : "按 OK 放爪子 · 抓到石头按 ▼ 扔小炸药";
                l2 = "时间到之前，钱够目标就过关";
                btn = "OK 开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "第 " + level + " 关 · 💰 " + roundMoney + " / " + target;
                l1 = "◀ 重新开始这一关"; btn = "OK 继续";
            } else if (state == CLEAR) {
                title = "过关啦！";
                sub = "这一关赚了 💰 " + roundMoney;
                l1 = "钱包里有 💰 " + wallet + "，去小商店看看吧"; btn = "OK 去商店";
            } else {
                title = "差一点点！";
                sub = "赚了 💰 " + roundMoney + "，目标是 " + target;
                l1 = "先抓大金块和宝石，会更快哦"; btn = "OK 再试一次";
            }
            ui.title(c, title, 800, 262, 80, accent);
            ui.title(c, sub, 800, 350, 44, 0xFF8D6E63);
            ui.center(c, l1, 800, 440, 32, 0xFF6D5A63);
            if (l2 != null) ui.center(c, l2, 800, 485, 30, 0xFF8D7B83);
            ui.button(c, 800, 600, 320, 84, btn, accent, 1);
            ui.hints(c, 700, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), "返回 退出");
            if (state != TITLE) miner.draw(c, X(440), Y(705), 170 * s);
            ui.endCard(c);
        }

        // 宝宝模式没有石头，用不上炸药，换成多给时间的沙漏
        private final String[] SHOP_NAME = {"大力药水", baby ? "沙漏" : "小炸药", "幸运草"};
        private final String[] SHOP_DESC = {"下一关拉得快", baby ? "下一关多 15 秒" : "炸掉石头", "下一关福袋多"};

        private void drawShop(Canvas c) {
            float t = Math.max(0, cardT);
            ui.beginCard(c, t, 1180, 640, 0xFFFFA726);
            ui.title(c, "小商店", 800, 222, 64, 0xFFFF8F00);
            ui.title(c, "钱包 💰 " + wallet, 800, 288, 40, 0xFF8D6E63);
            float bw = 240, gap = 30, bh = 310;
            float x0 = 800 - (bw * 4 + gap * 3) / 2, by = 320;
            for (int i = 0; i < 4; i++) {
                float bx = x0 + i * (bw + gap) + bw / 2;
                float shake = i == shakeIdx && shopShake > 0 ? (float) Math.sin(shopShake * 30) * shopShake * 12 * s : 0;
                c.save();
                c.translate(shake, 0);
                c.scale(shopScale[i], shopScale[i], X(bx), Y(by + bh / 2));
                boolean sel = i == shopSel;
                if (sel) {   // 选中：外面一圈呼吸的光
                    paint.setColor(Color.argb((int) (120 + 80 * Math.sin(time * 6)), 255, 183, 77));
                    rect.set(X(bx - bw / 2 - 12), Y(by - 12), X(bx + bw / 2 + 12), Y(by + bh + 12));
                    c.drawRoundRect(rect, 40 * s, 40 * s, paint);
                }
                ui.panel(c, bx - bw / 2, by, bx + bw / 2, by + bh, 30, sel ? 0xFFFFE0B2 : 0xFFF3ECE8);
                c.save();
                c.translate(X(bx), Y(by + 95));
                c.scale(s * 1.6f, s * 1.6f);
                if (i == 0) drawPotion(c);
                else if (i == 1) { if (baby) drawHourglass(c); else drawDynamite(c); }
                else if (i == 2) drawClover(c);
                else drawGo(c);
                c.restore();
                ui.center(c, i == 3 ? "出发！" : SHOP_NAME[i], bx, by + 200, 36, Ui.INK);
                ui.center(c, i == 3 ? "去第 " + (level + 1) + " 关" : SHOP_DESC[i], bx, by + 242, 24, 0xFF8D7B83);
                if (i < 3) {
                    boolean can = wallet >= price(i);
                    ui.center(c, bought[i] ? "已买 ✓" : "💰 " + price(i), bx, by + 286, 30,
                            bought[i] ? 0xFF43A047 : can ? 0xFFEF6C00 : 0xFFE53935);
                }
                c.restore();
            }
            ui.hints(c, 712, "◀ ▶ 选择", "OK 购买", "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
            ui.endCard(c);
        }

        private void drawPotion(Canvas c) {
            paint.setColor(Toon.OUTLINE);
            c.drawRect(-11, -35, 11, -12, paint);
            c.drawCircle(0, 2, 21, paint);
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
            paint.setColor(Toon.OUTLINE);
            for (int i = 0; i < 4; i++) c.drawCircle(i % 2 == 0 ? -9 : 9, i < 2 ? -6 : 10, 13, paint);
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
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(0, 0, 27, paint);
            paint.setColor(Color.rgb(102, 187, 106));
            c.drawCircle(0, 0, 24, paint);
            paint.setColor(Color.argb(50, 40, 20, 40));
            c.drawArc(-24, -24, 24, 24, 20, 140, false, paint);
            paint.setColor(Color.WHITE);
            path.reset();
            path.moveTo(-8, -12); path.lineTo(12, 0); path.lineTo(-8, 12); path.close();
            c.drawPath(path, paint);
        }
    }
}
