package com.jack.tvhoop;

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
 * 投篮高手：力量表的指针在半圆上来回摆，指到绿色好球区时按 OK 出手。60 秒里投进够数就过关。
 * 空心入网多加分；连进 3 个「着火」，之后每球分数翻倍。后面几关篮筐会左右、上下移动。
 * 开始卡片上 ◀ ▶ 选已经解锁的关；返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：篮筐更大、指针摆得更慢、球快到篮筐时会轻轻往里吸、过关要求更低，记录单独存。
 * 双人比赛：开始 / 结算卡片上用手柄（或第二台手机）按 A，2P 就加入。屏幕分成左右两个半场，
 * 1P（蓝球衣，遥控器 OK）在左边往右投，2P（红球衣，手柄 A）在右边往左投，同时开投，60 秒比谁进得多。
 * 双人不记过关和纪录；宝宝模式下只差 1 个也算平局。双人开始卡片上按返回变回一个人。
 */
public class HoopActivity extends Activity {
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

    /** 手柄 / 第二台手机发来的键算 2P（照抄 tvsnow）。 */
    private static boolean fromPad(KeyEvent e) {
        int s = e.getSource();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Tune.key(event)) { game.invalidate(); return true; }   // 调参面板打开时按键都给它
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (game.keyDown(keyCode, event.getRepeatCount(), fromPad(event))) return true;
        return super.onKeyDown(keyCode, event);
    }

    // ---- 手柄十字键 / 左摇杆 → 方向（算作手柄输入，也就是 2P）----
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
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, ROUND = 60;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int READY = 0, GO = 1, TIMEUP = 2;
        private static final float GX = 170, GY = 640, GR = 112;   // 力量表（单人）
        private static final int ZN = 48;
        static final int BLUE = 0xFF1E88E5, RED = 0xFFE53935;      // 1P 蓝、2P 红（和手机手柄页面一致）

        static final class Shot { final Court.Ball b = new Court.Ball(); float t, acc, life; boolean resolved, fire; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; }   // 火球的火苗

        /**
         * 一个投篮的小朋友和他的半场。单人只用 sides[0]，坐标就是原来的整屏；
         * 双人时两个半场都缩小，1P 在左边往右投，2P 在右边往左投（镜像），篮板背靠背在中间。
         * 物理照旧在 Court 的坐标里算（本地坐标），画的时候整体变换：虚拟 x = ax + dir·k·本地x，y 以地板为基准缩放 k。
         */
        static final class Side {
            final int id;
            final ArrayList<Shot> shots = new ArrayList<>();
            final ArrayList<Bit> bits = new ArrayList<>();
            final Toon kid = new Toon();
            int score, baskets, shotsTaken, swishes, combo, bestCombo;
            float needleT, reloadT, handT = 1, shootT = 9, shownScore, scorePulse, basketPulse, comboPulse;
            float netT = 9, rimShake, boardShake, fireT, cheerT = 9, missT = 9;
            boolean hasBall = true, fire;
            float k = 1, ax = 0, dir = 1;
            Side(int id) { this.id = id; }
            float vx(float x) { return ax + dir * k * x; }
            float vy(float y) { return Court.FLOOR + k * (y - Court.FLOOR); }
        }

        private final Court court;
        private final Side[] sides = {new Side(0), new Side(1)};
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final float[] hp = new float[2];
        private final int[] zone = new int[ZN];
        private final Court.Ball simBall = new Court.Ball();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, passed;
        private boolean two;          // 双人比赛
        private int winner;           // 双人结算：0 = 1P 赢，1 = 2P 赢，-1 = 平局

        private final boolean baby = KidCare.baby();
        private final String sfx_ = baby ? "_baby" : "";
        private final int[] targets;

        private int state = TITLE, sub, level, unlocked, starsGot;
        private long lastFrame;
        private float time, clock, cardT, readyT, timeLeft, zoneT, timePulse;
        private int lastTick;
        private Shader sky, floor;
        private int shaderH = -1;
        private final Ui ui = new Ui();
        private final Toon mascot = new Toon(), mascot2 = new Toon();   // 卡片上的吉祥物（双人时两个）
        private float cardAge, cardSeen, joinT = 9;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("hoop", Context.MODE_PRIVATE);
            tuneAll();   // 面板一打开就列全
            court = new Court(baby);
            targets = new int[Court.LEVELS];
            applyTune();
            unlocked = Math.max(0, Math.min(Court.LEVELS - 1, prefs.getInt("unlocked" + sfx_, 0)));
            level = Math.min(unlocked, prefs.getInt("last" + sfx_, 0));
            court.level = level;
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            court.zone(0, zone, simBall);
            for (Side p : sides) { p.kid.shadow = false; p.kid.aim = 80; }   // 起跳时影子留在地上，自己画
            dress();
            mascot.pose = Toon.WAVE; mascot2.pose = Toon.WAVE; mascot2.face = -1;
            setFocusable(true);
        }

        /** 衣服：单人是紫色 23 号球衣；双人 1P 蓝球衣、2P 红球衣（2P 换个发型、发色，一眼分得清）。 */
        private void dress() {
            Toon[] ks = {sides[0].kid, mascot, sides[1].kid, mascot2};
            for (int i = 0; i < 4; i++) {
                Toon k = ks[i];
                boolean p2 = i >= 2;
                int jersey = !two && !p2 ? 0xFF8E24AA : p2 ? RED : BLUE;
                k.hairStyle = p2 ? Toon.HAIR_PONY : Toon.HAIR_SPIKY;
                k.hair = p2 ? 0xFF5D4037 : 0xFF3E2723;
                k.skin = p2 ? 0xFFFFDCC2 : 0xFFF1C7A5;
                k.shirt = jersey; k.pants = jersey; k.shorts = true;
                k.shoes = p2 ? 0xFFFFFFFF : 0xFF42A5F5;
                k.rebuild();
            }
        }

        private int best(int lv) { return prefs.getInt("best" + lv + sfx_, 0); }

        private int stars(int lv) { return prefs.getInt("stars" + lv + sfx_, 0); }

        /** 双人时每个半场的缩放：这一关篮架最远处正好落在屏幕中线旁边。 */
        private void layout() {
            Side a = sides[0], b = sides[1];
            if (!two) { a.k = 1; a.ax = 0; a.dir = 1; return; }
            float k = Math.min(0.75f, (790 - 20) / (court.rightEdge() - 250));
            a.k = b.k = k;
            a.dir = 1; a.ax = 20 - 250 * k;
            b.dir = -1; b.ax = W - a.ax;
        }

        private void setTwo(boolean on) {
            if (two == on) return;
            two = on;
            dress();
            layout();
            joinT = 0;
            cardT = 0.75f;   // 卡片轻轻弹一下
            sound(on ? Sfx.LEVEL : Sfx.CLICK);
        }

        // ------------------------------------------------------------ 流程

        private void resetSide(Side p) {
            p.shots.clear(); p.bits.clear();
            p.score = 0; p.shownScore = 0; p.baskets = 0; p.shotsTaken = 0; p.swishes = 0; p.combo = 0; p.bestCombo = 0;
            p.fire = false; p.cheerT = 9; p.missT = 9; p.netT = 9;
            p.hasBall = true; p.handT = 1; p.reloadT = 0; p.shootT = 9;
            p.needleT = random.nextFloat() * 2;
        }

        /** 调参面板：家长可调的参数（都在原有数值上乘倍数 / 加减，宝宝模式照样生效）。 */
        private static float tNeedle() { return Tune.f("needle_speed", "力量指针速度", 1f, 0.4f, 1.5f, 0.1f); }
        private static float tRim() { return Tune.f("rim_size", "篮筐大小", 1f, 0.8f, 1.5f, 0.1f); }
        private static float tMove() { return Tune.f("hoop_move", "篮筐移动速度", 1f, 0.3f, 1.5f, 0.1f); }
        private static int tExtraTime() { return Math.round(Tune.f("extra_time", "每局多给时间（秒）", 0f, -20f, 60f, 10f)); }
        private static int tFewer() { return Tune.i("fewer_baskets", "过关少投几个", 0, -2, 3); }
        private static void tuneAll() { tNeedle(); tRim(); tMove(); tExtraTime(); tFewer(); }

        private float roundTime = ROUND;

        private void applyTune() {
            tuneAll();
            int[] base = baby ? new int[]{4, 4, 5, 5, 5} : new int[]{6, 7, 7, 8, 8};
            for (int i = 0; i < base.length; i++) targets[i] = Math.max(1, base[i] - tFewer());
            court.rimW = (baby ? 64 : 46) * tRim();
            court.moveK = tMove();
            roundTime = ROUND + tExtraTime();
        }

        private void newGame() {
            applyTune();
            court.level = level;
            layout();
            if (!two) prefs.edit().putInt("last" + sfx_, level).apply();
            ui.fx.clear();
            resetSide(sides[0]); resetSide(sides[1]);
            newRecord = false; passed = false;
            clock = 0; timeLeft = roundTime; lastTick = 11;
            court.zone(0, zone, simBall); zoneT = 0;
            state = PLAY; sub = READY; readyT = 0;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void endRound() {
            state = OVER;
            cardT = -0.2f;
            if (music != null) music.pause();
            if (two) {
                int a = sides[0].baskets, b = sides[1].baskets;
                // 宝宝模式更宽松：只差 1 个也算平局，两个人一起开心
                winner = Math.abs(a - b) <= (baby ? 1 : 0) ? -1 : a > b ? 0 : 1;
                mascot.pose = Toon.HAPPY; mascot2.pose = Toon.HAPPY;
                if (winner != 1) mascot.jump(1);
                if (winner != 0) mascot2.jump(1);
                sound(Sfx.LEVEL);
                ui.fx.burst(800, 300, 0xFFFFEB3B, 30);
                return;
            }
            Side p = sides[0];
            int tg = targets[level];
            passed = p.baskets >= tg;
            starsGot = !passed ? 0 : p.baskets >= tg + 6 ? 3 : p.baskets >= tg + 3 ? 2 : 1;
            SharedPreferences.Editor ed = prefs.edit();
            if (p.score > best(level)) { newRecord = true; ed.putInt("best" + level + sfx_, p.score); }
            if (starsGot > stars(level)) ed.putInt("stars" + level + sfx_, starsGot);
            if (passed && level + 1 > unlocked && level + 1 < Court.LEVELS) { unlocked = level + 1; ed.putInt("unlocked" + sfx_, unlocked); }
            ed.apply();
            mascot.pose = passed ? Toon.HAPPY : Toon.SAD;
            if (passed) mascot.jump(1);
            sound(passed ? Sfx.LEVEL : Sfx.OVER);
        }

        private void pauseMascots() { mascot.pose = Toon.SLEEP; mascot2.pose = Toon.SLEEP; }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; pauseMascots(); }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; pauseMascots();
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { toTitle(); return false; }
            if (state == TITLE && two) { setTwo(false); return false; }   // 双人开始卡片上按返回：变回一个人
            return true;
        }

        private void toTitle() {
            state = TITLE; cardT = 0; mascot.pose = Toon.WAVE; mascot2.pose = Toon.WAVE;
            court.level = level; court.zone(0, zone, simBall);
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PLAY) {
                if (isOk(k)) { if (repeat == 0) shoot(sides[two && pad ? 1 : 0]); return true; }
                return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                        || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                // 手柄（或第二台手机）在开始 / 结算卡片上按 A：2P 加入，变成两个人比赛
                if (pad && !two && (state == TITLE || (state == OVER && cardT > 0.3f))) {
                    if (state == OVER) toTitle();
                    setTwo(true);
                    return true;
                }
                if (state == TITLE) newGame();
                else if (state == OVER && cardT > 0.3f) {
                    if (!two && passed && level + 1 < Court.LEVELS) level++;
                    newGame();
                } else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == PAUSE || (state == OVER && cardT > 0.3f)) newGame();   // 重来这一关
                    else if (state == TITLE && level > 0) { level--; selectLevel(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && level < unlocked) { level++; selectLevel(); }
                    return true;
            }
            return false;
        }

        private void selectLevel() {
            court.level = level;
            court.zone(0, zone, simBall);
            layout();
            cardT = 0.75f;   // 卡片轻轻弹一下
            sound(Sfx.CLICK);
        }

        private float needle(Side p) { return 0.5f + 0.5f * Court.pingPong(p.needleT / (baby ? 1.45f : 0.85f) - 0.5f); }

        private void shoot(Side p) {
            if (sub != GO || !p.hasBall) return;
            float n = needle(p);
            Shot sh = new Shot();
            court.launch(sh.b, court.speedFor(n, clock));
            sh.t = clock;
            sh.fire = p.fire;
            p.shots.add(sh);
            if (p.shots.size() > 4) p.shots.remove(0);
            p.shotsTaken++;
            p.hasBall = false; p.reloadT = 0.55f; p.shootT = 0;
            p.kid.jump(1);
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
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时暂停
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void updateLook(Side p, float dt) {
            for (Iterator<Bit> it = p.bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt;
                b.vy -= 200 * dt; b.vx *= (1 - dt * 3);
                if (b.life <= 0) it.remove();
            }
            // 投篮小朋友：拿着球时举在头顶，出手后跟随动作，进球开心，没进有点难过
            float oldShoot = p.shootT;
            p.cheerT += dt; p.missT += dt;
            Toon kid = p.kid;
            kid.holding = p.hasBall && state != OVER;
            if (state == OVER && two) kid.pose = Toon.HAPPY;
            else kid.pose = p.cheerT < 1 ? Toon.HAPPY : p.missT < 0.8f ? Toon.SAD : p.shootT < 0.45f ? Toon.JUMP : Toon.IDLE;
            if (oldShoot < 0.45f && p.shootT + dt >= 0.45f) kid.land(0.8f);
            kid.lookFront = true;   // 原地起跳投篮，保持正面（球举在头顶）
            kid.update(dt);
            p.scorePulse = Math.max(0, p.scorePulse - dt * 4);
            p.basketPulse = Math.max(0, p.basketPulse - dt * 3);
            p.comboPulse = Math.max(0, p.comboPulse - dt * 3);
            p.rimShake = Math.max(0, p.rimShake - dt * 3);
            p.boardShake = Math.max(0, p.boardShake - dt * 3);
            p.netT += dt;
            p.shootT += dt;
            p.handT = Math.min(1, p.handT + dt / 0.35f);
            if (p.fire) p.fireT += dt;
            p.shownScore += (p.score - p.shownScore) * Math.min(1, dt * 10);
            if (Math.abs(p.score - p.shownScore) < 0.5f) p.shownScore = p.score;
        }

        private void update(float dt) {
            time += dt;
            joinT += dt;
            ui.fx.update(dt);
            if (cardT < cardSeen) cardAge = 0;   // 卡片刚出现（或选关时弹一下）：星星重新弹出
            cardAge += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            cardSeen = cardT;
            mascot.update(dt); mascot2.update(dt);
            timePulse = Math.max(0, timePulse - dt * 3);
            int n = two ? 2 : 1;
            for (int i = 0; i < n; i++) updateLook(sides[i], dt);
            if (state == TITLE) { for (int i = 0; i < n; i++) sides[i].needleT += dt * tNeedle(); return; }
            if (state != PLAY) return;

            for (int i = 0; i < n; i++) sides[i].needleT += dt * tNeedle();
            if (sub == READY) {
                readyT += dt;
                if (readyT >= 2.4f) { sub = GO; sound(Sfx.BUZZER); }
                return;
            }
            clock += dt;
            if (sub == GO) {
                timeLeft -= dt;
                int sec = (int) Math.ceil(timeLeft);
                if (sec <= 10 && sec < lastTick && sec > 0) { lastTick = sec; timePulse = 1; sound(Sfx.TICK); }
                if (timeLeft <= 0) {
                    timeLeft = 0; sub = TIMEUP; readyT = 0;
                    for (Side p : sides) p.hasBall = false;
                    sound(Sfx.BUZZER);
                }
            } else {
                readyT += dt;
                boolean flying = false;
                for (int i = 0; i < n; i++) for (Shot sh : sides[i].shots) if (!sh.resolved) flying = true;
                if (readyT > 2.2f || (!flying && readyT > 0.8f)) { endRound(); return; }
            }
            // 好球区：篮筐在动就经常重算（两个半场的篮筐动作一样，好球区共用）
            if (court.moving()) {
                zoneT -= dt;
                if (zoneT <= 0) { zoneT = 0.1f; court.zone(clock, zone, simBall); }
            }
            for (int i = 0; i < n; i++) updateShots(sides[i], dt);
        }

        private void updateShots(Side p, float dt) {
            if (!p.hasBall && sub == GO) {
                p.reloadT -= dt;
                if (p.reloadT <= 0) { p.hasBall = true; p.handT = 0; }
            }
            for (Iterator<Shot> it = p.shots.iterator(); it.hasNext(); ) {
                Shot sh = it.next();
                sh.life += dt;
                sh.acc += dt;
                while (sh.acc >= Court.STEP) {
                    sh.acc -= Court.STEP;
                    int ev = court.step(sh.b, sh.t);
                    sh.t += Court.STEP;
                    if (ev != 0) shotEvent(p, sh, ev);
                }
                if (sh.fire && !sh.resolved && p.bits.size() < (two ? 110 : 220)) flame(p, sh.b.x, sh.b.y);
                if (!sh.resolved && (sh.b.x > 1700 || sh.b.x < -100)) miss(p, sh);
                if (sh.life > 4 || sh.b.x > 1750) it.remove();
            }
        }

        /** 本地坐标 → 虚拟画布坐标（飘字、星星用）。 */
        private float fx(Side p, float x) { return p.vx(x); }
        private float fy(Side p, float y) { return p.vy(y); }
        private float midX(Side p) { return two ? (p.id == 0 ? 400 : 1200) : 800; }

        private void shotEvent(Side p, Shot sh, int ev) {
            court.hoopAt(sh.t, hp);
            if ((ev & Court.EV_RIM) != 0) { p.rimShake = 1; sound(Sfx.RIM); }
            if ((ev & Court.EV_BOARD) != 0) { p.boardShake = 1; sound(Sfx.BOARD); }
            if ((ev & Court.EV_SCORE) != 0 && !sh.resolved) {
                sh.resolved = true;
                boolean swish = sh.b.touched == 0;
                p.combo++;
                p.bestCombo = Math.max(p.bestCombo, p.combo);
                p.baskets++;
                if (swish) p.swishes++;
                boolean wasFire = p.fire;
                if (p.combo >= 3) p.fire = true;
                int pts = (2 + (swish ? 1 : 0)) * (p.fire ? 2 : 1);
                p.score += pts;
                p.scorePulse = 1; p.basketPulse = 1; p.netT = 0;
                p.cheerT = 0; p.missT = 9;
                sound(Sfx.SWISH);
                float px = fx(p, hp[0]), py = fy(p, hp[1]);
                // 双人比的是进球个数，飘「+1」；单人照旧飘分数
                pop(px, py - 90, two ? "+1" : "+" + pts, two ? (p.id == 0 ? BLUE : RED) : p.fire ? 0xFFFF6D00 : 0xFF43A047, 58);
                if (swish) pop(px, py - 150, "空心！", 0xFF1E88E5, two ? 38 : 46);
                stars(px, fy(p, hp[1] + 30), swish ? 14 : 8);
                if (p.fire && !wasFire) {
                    p.fireT = 0; p.comboPulse = 1;
                    sound(Sfx.FIRE);
                    pop(midX(p), 260, two ? "🔥 着火啦！" : "🔥 着火啦！分数翻倍", 0xFFFF6D00, two ? 50 : 64);
                } else if (p.combo >= 2) p.comboPulse = 1;
                if (!two && p.baskets == targets[level]) { sound(Sfx.LEVEL); pop(800, 330, "够数啦！再多投几个拿星星", 0xFFFF9800, 48); }
            }
            if ((ev & Court.EV_FLOOR) != 0) {
                if (sh.b.floorHits <= 2) sound(Sfx.BOUNCE);
                if (!sh.resolved) miss(p, sh);
            }
        }

        private void miss(Side p, Shot sh) {
            sh.resolved = true;
            if (p.combo >= 3) pop(midX(p), 260, "火灭了，再来！", 0xFF78909C, two ? 38 : 44);
            if (p.cheerT > 1) p.missT = 0;
            p.combo = 0;
            p.fire = false;
            sound(Sfx.MISS);
            String[] cheer = {"差一点点！", "再试一次！", "加油！"};
            float x = Math.min(1450, Math.max(150, sh.b.x));
            float vx = fx(p, x);
            if (two) vx = p.id == 0 ? Math.min(700, Math.max(130, vx)) : Math.min(1470, Math.max(900, vx));
            pop(vx, two ? 760 : 700, cheer[random.nextInt(cheer.length)], 0xFF7E57C2, two ? 34 : 40);
        }

        private void flame(Side p, float x, float y) {
            Bit b = new Bit();
            b.x = x + (random.nextFloat() - 0.5f) * 20; b.y = y + (random.nextFloat() - 0.5f) * 20;
            b.vx = (random.nextFloat() - 0.5f) * 60; b.vy = (random.nextFloat() - 0.5f) * 60;
            b.max = b.life = 0.35f + random.nextFloat() * 0.25f; b.size = 14 + random.nextFloat() * 10;
            b.color = random.nextBoolean() ? Color.rgb(255, 145, 0) : Color.rgb(255, 214, 0);
            p.bits.add(b);
        }

        private void stars(float x, float y, int n) { ui.fx.burst(x, y, 0xFFFFEB3B, n); }

        private void pop(float x, float y, String s, int color, float size) { ui.fx.text(x, y, s, color, size); }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n = 7.5625f, d = 2.75f;
            if (t < 1 / d) return n * t * t;
            if (t < 2 / d) { t -= 1.5f / d; return n * t * t + 0.75f; }
            if (t < 2.5f / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
            t -= 2.625f / d; return n * t * t + 0.984375f;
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
                sky = new LinearGradient(0, 0, 0, Y(700), Color.rgb(100, 181, 246), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                floor = new LinearGradient(0, Y(740), 0, h, Color.rgb(255, 183, 77), Color.rgb(230, 126, 34), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(745), paint);
            paint.setShader(null);
            boolean anyFire = sides[0].fire || (two && sides[1].fire);
            if (anyFire) {   // 着火时天空泛一点暖色
                paint.setColor(Color.argb((int) (40 + 20 * Math.sin(time * 6)), 255, 112, 67));
                c.drawRect(0, 0, w, Y(745), paint);
            }
            // 太阳和云
            paint.setColor(Color.argb(200, 255, 241, 118));
            c.drawCircle(X(1450), Y(120), 60 * s, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 3; i++) {
                float cx = ((i * 560 + time * (12 + i * 4)) % 1900) - 150, cy = 90 + i * 55;
                c.drawCircle(X(cx), Y(cy), 28 * s, paint);
                c.drawCircle(X(cx + 34), Y(cy - 12), 38 * s, paint);
                c.drawCircle(X(cx + 72), Y(cy), 28 * s, paint);
                c.drawRect(X(cx), Y(cy), X(cx + 72), Y(cy + 28), paint);
            }
            // 远处的楼和树
            int[] bc = {Color.rgb(144, 202, 249), Color.rgb(129, 199, 132), Color.rgb(179, 157, 219)};
            for (int i = 0; i < 9; i++) {
                float bx = i * 190 - 30, bh = 140 + (i * 67 % 160);
                paint.setColor(bc[i % 3]);
                c.drawRect(X(bx), Y(745 - bh), X(bx + 150), Y(745), paint);
                paint.setColor(Color.argb(120, 255, 255, 255));
                for (int r = 0; r < bh / 50 - 1; r++)
                    for (int k = 0; k < 3; k++) c.drawRect(X(bx + 20 + k * 44), Y(745 - bh + 25 + r * 50), X(bx + 44 + k * 44), Y(745 - bh + 50 + r * 50), paint);
            }
            paint.setColor(Color.rgb(102, 187, 106));
            for (int i = 0; i < 12; i++) c.drawCircle(X(i * 150 + 40), Y(735), 50 * s, paint);
            // 球场地面
            paint.setColor(Color.WHITE);
            paint.setShader(floor);
            c.drawRect(0, Y(740), w, h, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawLine(0, Y(760), w, Y(760), paint);
            if (two) {   // 双人：中线 + 两边各一个罚球弧
                c.drawLine(X(800), Y(760), X(800), h, paint);
                rect.set(X(-400), Y(760), X(360), Y(880));
                c.drawArc(rect, -90, 180, false, paint);
                rect.set(X(1240), Y(760), X(2000), Y(880));
                c.drawArc(rect, 90, 180, false, paint);
            } else {
                rect.set(X(700), Y(760), X(1900), Y(880));
                c.drawArc(rect, 90, 180, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);

            court.hoopAt(state == PLAY || state == PAUSE || state == OVER ? clock : time, hp);
            if (state == TITLE && !court.moving()) court.hoopAt(0, hp);
            float hx = hp[0], hy = hp[1];
            if (two) {
                drawSide(c, sides[0], hx, hy);
                drawSide(c, sides[1], hx, hy);
                drawGauge(c, sides[0], 175, 420, 0.8f);
                drawGauge(c, sides[1], 1425, 420, 0.8f);
            } else {
                drawSide(c, sides[0], hx, hy);
                drawGauge(c, sides[0], GX, GY, 1);
            }
            ui.fx.draw(c);
            if (two) drawTags(c);
            if (state == PLAY && sub == READY) drawCountdown(c);
            if (state == PLAY && sub == TIMEUP) {
                float k = easeOutBack(Math.min(1, readyT / 0.35f));
                c.save();
                c.scale(k, k, X(800), Y(415));
                ui.label(c, "时间到！", 800, 450, 110, 0xFFFFB300, Color.WHITE, Paint.Align.CENTER);
                c.restore();
            }
            if (state != TITLE) drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
            Tune.draw(c, w, h);
        }

        /** 画一个半场：在本地坐标里画，用画布变换缩放 / 镜像到它在屏幕上的位置。 */
        private void drawSide(Canvas c, Side p, float hx, float hy) {
            c.save();
            float fl = oy + Court.FLOOR * s;
            c.translate(ox + p.ax * s, fl);
            c.scale(p.dir * p.k, p.k);
            c.translate(-ox, -fl);
            drawStand(c, p, hx, hy);
            drawRim(c, p, hx, hy, true);
            // 地上的影子
            for (Shot sh : p.shots) {
                float k = Math.max(0.3f, 1 - (Court.FLOOR - sh.b.y) / 700f);
                paint.setColor(Color.argb((int) (70 * k), 0, 0, 0));
                rect.set(X(sh.b.x - 26 * k), Y(Court.FLOOR - 6), X(sh.b.x + 26 * k), Y(Court.FLOOR + 6));
                c.drawOval(rect, paint);
            }
            drawShooter(c, p);
            for (Bit b : p.bits) {
                float k = b.life / b.max;
                paint.setColor((b.color & 0x00FFFFFF) | ((int) (220 * k) << 24));
                c.drawCircle(X(b.x), Y(b.y), b.size * (0.4f + 0.6f * k) * s, paint);
            }
            for (Shot sh : p.shots) {
                float fade = sh.life > 3.2f ? Math.max(0, 1 - (sh.life - 3.2f) / 0.8f) : 1;
                drawBall(c, sh.b.x, sh.b.y, sh.b.rot, fade, sh.fire);
            }
            drawRim(c, p, hx, hy, false);
            c.restore();
        }

        /** 双人时两个小朋友头上标 1P / 2P（在变换外面画，字不会被镜像）。 */
        private void drawTags(Canvas c) {
            for (Side p : sides) {
                float x = p.vx(346), y = p.vy(Court.FLOOR - 8 - 320) - 30;
                float bob = (float) Math.sin(time * 3 + p.id) * 4;
                ui.label(c, p.id == 0 ? "1P" : "2P", x, y + bob, 34, Color.WHITE, p.id == 0 ? BLUE : RED, Paint.Align.CENTER);
            }
        }

        private void drawStand(Canvas c, Side p, float hx, float hy) {
            float bx = hx + court.rimW + 14;
            float shake = (float) Math.sin(p.boardShake * 30) * 4 * p.boardShake;
            // 立柱和底座（会动的关卡底座有轮子）
            float px = bx + 40, o = 4;
            paint.setColor(Toon.OUTLINE);
            c.drawRect(X(px - 9 - o), Y(hy - 40 - o), X(px + 9 + o), Y(Court.FLOOR - 20), paint);
            c.drawRect(X(bx), Y(hy - 50 - o), X(px), Y(hy - 34 + o), paint);
            rect.set(X(px - 70 - o), Y(Court.FLOOR - 34 - o), X(px + 70 + o), Y(Court.FLOOR - 10 + o));
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            paint.setColor(Color.rgb(84, 110, 122));
            c.drawRect(X(px - 9), Y(hy - 40), X(px + 9), Y(Court.FLOOR - 20), paint);
            c.drawRect(X(bx), Y(hy - 50), X(px), Y(hy - 34), paint);
            rect.set(X(px - 70), Y(Court.FLOOR - 34), X(px + 70), Y(Court.FLOOR - 10));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));   // 立柱高光
            c.drawRect(X(px - 6), Y(hy - 36), X(px - 1), Y(Court.FLOOR - 24), paint);
            if (court.moving()) {
                paint.setColor(Color.rgb(55, 71, 79));
                float spin = hx * 0.05f;
                for (int sd = -1; sd <= 1; sd += 2) {
                    float wx = px + sd * 50, wy = Court.FLOOR - 8;
                    c.drawCircle(X(wx), Y(wy), 14 * s, paint);
                    paint.setColor(Color.rgb(176, 190, 197));
                    c.drawLine(X(wx), Y(wy), X(wx + (float) Math.cos(spin) * 10), Y(wy + (float) Math.sin(spin) * 10), paint);
                    paint.setColor(Color.rgb(55, 71, 79));
                }
            }
            // 篮板（正面画出来，小朋友好认）；双人时篮板的框是自己的颜色
            int frame = !two ? Color.rgb(239, 108, 0) : p.id == 0 ? BLUE : RED;
            c.save();
            c.translate(X(shake) - X(0), 0);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(hx - 70 + 8), Y(hy - 175 + 8), X(bx + 12 + 8), Y(hy + 30 + 8));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(Toon.OUTLINE);
            rect.set(X(hx - 74), Y(hy - 179), X(bx + 16), Y(hy + 34));
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            paint.setColor(Color.rgb(227, 236, 242));
            rect.set(X(hx - 70), Y(hy - 175), X(bx + 12), Y(hy + 30));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(hx - 70), Y(hy - 175), X(bx + 12), Y(hy + 4));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * s);
            paint.setColor(frame);
            rect.set(X(hx - 70 + 8), Y(hy - 175 + 8), X(bx + 4), Y(hy + 22));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            rect.set(X(hx - 34), Y(hy - 90), X(hx + 34), Y(hy - 10));
            c.drawRect(rect, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        /** 篮筐：先画后半圈（在球后面），再画前半圈和网（在球前面）。 */
        private void drawRim(Canvas c, Side p, float hx, float hy, boolean back) {
            float rw = court.rimW, rh = rw * 0.3f;
            float wob = (float) Math.sin(p.rimShake * 28) * 3 * p.rimShake;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8 * s);
            paint.setColor(back ? Color.rgb(191, 54, 12) : Color.rgb(255, 87, 34));
            rect.set(X(hx - rw), Y(hy - rh + wob), X(hx + rw), Y(hy + rh + wob));
            c.drawArc(rect, back ? 180 : 0, 180, false, paint);
            paint.setStyle(Paint.Style.FILL);
            if (back) return;
            // 网：进球时往下一甩，再弹回来
            float sw = p.netT < 1.5f ? (float) Math.exp(-p.netT * 3.5f) : 0;
            float stretch = 28 * sw * (float) Math.abs(Math.sin(p.netT * 9 + 0.6f));
            float squeeze = 1 - 0.25f * sw;
            float nh = 78 + stretch, bw = rw * 0.6f * squeeze;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * s);
            paint.setColor(Color.argb(230, 255, 255, 255));
            int n = 7;
            for (int i = 0; i <= n; i++) {
                float f = i / (float) n;
                float tx = hx - rw + 2 * rw * f, ty = hy + rh * (float) Math.sin(f * Math.PI) * 0.8f;
                float sway = (float) Math.sin(p.netT * 12 + i) * 6 * sw;
                float bx = hx - bw + 2 * bw * f + sway, by = hy + nh;
                c.drawLine(X(tx), Y(ty + wob), X(bx), Y(by), paint);
                if (i < n) {   // 斜着的网线
                    float f2 = (i + 1) / (float) n;
                    float bx2 = hx - bw + 2 * bw * f2 + sway;
                    float mx = (tx + bx2) / 2, my = (ty + by) / 2;
                    c.drawLine(X(tx), Y(ty + wob), X(mx), Y(my), paint);
                }
            }
            for (int r = 1; r <= 2; r++) {
                float f = r / 3f, yy = hy + nh * f, ww = rw + (bw - rw) * f;
                c.drawLine(X(hx - ww), Y(yy), X(hx + ww), Y(yy), paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        /** 篮球：深色描边 + 下暗上亮 + 球纹 + 小高光。 */
        private void drawBall(Canvas c, float x, float y, float rot, float fade, boolean onFire) {
            float r = Court.BALL_R;
            int a = (int) (255 * fade);
            int col = onFire ? Color.rgb(255, 112, 0) : Color.rgb(245, 124, 0);
            paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (a << 24));
            c.drawCircle(X(x), Y(y), (r + 3) * s, paint);
            paint.setColor((Toon.dark(col, 0.78f) & 0x00FFFFFF) | (a << 24));
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setColor((col & 0x00FFFFFF) | (a << 24));
            c.drawCircle(X(x - r * 0.12f), Y(y - r * 0.14f), r * 0.84f * s, paint);
            c.save();
            c.translate(X(x), Y(y));
            c.rotate((float) Math.toDegrees(rot) * 0.6f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.6f * s);
            paint.setColor(Color.argb(a, 62, 39, 35));
            c.drawLine(-r * s, 0, r * s, 0, paint);
            c.drawLine(0, -r * s, 0, r * s, paint);
            rect.set(-r * 1.6f * s, -r * s, -r * 0.35f * s, r * s);
            c.drawArc(rect, -60, 120, false, paint);
            rect.set(r * 0.35f * s, -r * s, r * 1.6f * s, r * s);
            c.drawArc(rect, 120, 120, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
            paint.setColor(Color.argb((int) (170 * fade), 255, 255, 255));
            c.drawCircle(X(x - r * 0.4f), Y(y - r * 0.45f), r * 0.2f * s, paint);
        }

        /** 投篮的小朋友（共享角色库）：举着球，出手时跳一下、双手往上一挥。 */
        private void drawShooter(Canvas c, Side p) {
            float x = 346, y = Court.FLOOR - 8;
            float jump = p.shootT < 0.45f ? (float) Math.sin(p.shootT / 0.45f * Math.PI) * 30 : 0;
            float sk = 1 - Math.min(0.4f, jump / 75f);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(x - 60 * sk), Y(y - 10 * sk), X(x + 60 * sk), Y(y + 10 * sk));
            c.drawOval(rect, paint);
            p.kid.draw(c, X(x), Y(y - jump), 320 * s);
            // 手里的球：新球弹进手里（球心正好在举起的手上方）
            if (p.hasBall && state != OVER) {
                float k = easeOutBounce(p.handT);
                float bx = Court.REL_X + (1 - k) * -120, by = Court.REL_Y + (1 - k) * 240;
                drawBall(c, bx, by - jump, time * 0.5f, 1, p.fire);
            }
        }

        /** 半圆力量表：绿色是好球区（亮绿是空心），指针来回摆。双人时每人一个，边框是自己的颜色。 */
        private void drawGauge(Canvas c, Side p, float gx, float gy, float sc) {
            float n = needle(p);
            c.save();
            c.scale(sc, sc, X(gx), Y(gy));
            paint.setColor(Color.argb(140, 0, 0, 0));
            rect.set(X(gx - GR - 26), Y(gy - GR - 26), X(gx + GR + 26), Y(gy + 40));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            if (two) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7 * s);
                paint.setColor(p.id == 0 ? BLUE : RED);
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            rect.set(X(gx - GR), Y(gy - GR), X(gx + GR), Y(gy + GR));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(26 * s);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawArc(rect, 180, 180, false, paint);
            float seg = 180f / ZN;
            for (int i = 0; i < ZN; i++) {
                if (zone[i] == 0) continue;
                paint.setColor(zone[i] == 2 ? Color.rgb(178, 255, 89) : Color.rgb(76, 175, 80));
                c.drawArc(rect, 180 + i * seg - 0.3f, seg + 0.6f, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            // 指针
            boolean ready = state == PLAY && sub == GO && p.hasBall;
            int zi = Math.max(0, Math.min(ZN - 1, (int) (n * ZN)));
            boolean good = zone[zi] > 0;
            double a = Math.PI + Math.PI * n;
            float tx = gx + (float) Math.cos(a) * (GR + 14), ty = gy + (float) Math.sin(a) * (GR + 14);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(9 * s);
            paint.setColor(!ready ? Color.argb(150, 255, 255, 255) : good ? Color.rgb(255, 235, 59) : Color.WHITE);
            c.drawLine(X(gx), Y(gy), X(tx), Y(ty), paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(two ? (p.id == 0 ? BLUE : RED) : Color.rgb(255, 87, 34));
            c.drawCircle(X(gx), Y(gy), 14 * s, paint);
            text.setTextSize(28 * s);
            text.setColor(Color.WHITE);
            String ok = two && p.id == 1 ? "就是现在！A" : "就是现在！OK";
            c.drawText(ready && good ? ok : two ? (p.id == 0 ? "1P 力量" : "2P 力量") : "力量", X(gx), Y(gy + 30), text);
            c.restore();
        }

        private void drawCountdown(Canvas c) {
            int n = 3 - (int) (readyT / 0.6f);
            String sx = n > 0 ? String.valueOf(n) : "开始！";
            float local = (readyT % 0.6f) / 0.6f;
            if (n <= 0) local = Math.min(1, (readyT - 1.8f) / 0.6f);
            float k = easeOutBack(Math.min(1, local / 0.5f));
            int a = (int) (255 * (local < 0.7f ? 1 : 1 - (local - 0.7f) / 0.3f));
            c.save();
            c.scale(k, k, X(800), Y(430));
            ui.label(c, sx, 800, 480, 150, (0xFFFFB300 & 0x00FFFFFF) | (a << 24), Color.argb(a, 255, 255, 255), Paint.Align.CENTER);
            c.restore();
            String tip = two ? (int) roundTime + " 秒，谁投进得多谁赢！" : "第 " + (level + 1) + " 关 · 投进 " + targets[level] + " 个就过关";
            ui.label(c, tip, 800, 580, 44, Ui.INK, Color.WHITE, Paint.Align.CENTER);
        }

        private void drawTimeBar(Canvas c, float bl, float br, boolean hurry) {
            float bt = 100, bb = 112;
            float f = Math.max(0, Math.min(1, timeLeft / roundTime));
            paint.setColor(Toon.OUTLINE);
            rect.set(X(bl - 3), Y(bt - 3), X(br + 3), Y(bb + 3));
            c.drawRoundRect(rect, 9 * s, 9 * s, paint);
            paint.setColor(Color.rgb(240, 232, 226));
            rect.set(X(bl), Y(bt), X(br), Y(bb));
            c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            paint.setColor(hurry ? Color.rgb(255, 82, 82) : Color.rgb(255, 193, 7));
            rect.set(X(bl), Y(bt), X(bl + (br - bl) * f), Y(bb));
            c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(X(bl + 6), Y(bt + 2), X(bl + Math.max(12, (br - bl) * f - 6)), Y(bt + 5));
            c.drawRoundRect(rect, 2 * s, 2 * s, paint);
        }

        private void drawHud(Canvas c, int w, int h) {
            int sec = (int) Math.ceil(timeLeft);
            boolean hurry = sec <= 10 && state == PLAY && sub == GO;
            if (two) {
                Side a = sides[0], b = sides[1];
                ui.pill(c, 30, 24, 330, "🏀", "1P 进球 " + a.baskets, BLUE, a.basketPulse);
                ui.pill(c, 1240, 24, 330, "🏀", "2P 进球 " + b.baskets, RED, b.basketPulse);
                ui.pill(c, 690, 24, 220, "⏱", sec + " 秒", hurry ? 0xFFEF5350 : 0xFF7E57C2, timePulse);
                drawTimeBar(c, 30, 1570, hurry);
                if (a.combo >= 2) ui.pill(c, 30, 126, 260, a.fire ? "🔥" : "👍", "连进 " + a.combo, a.fire ? 0xFFFF6D00 : 0xFF42A5F5, a.comboPulse);
                if (b.combo >= 2) ui.pill(c, 1310, 126, 260, b.fire ? "🔥" : "👍", "连进 " + b.combo, b.fire ? 0xFFFF6D00 : 0xFF42A5F5, b.comboPulse);
                if (baby) ui.pill(c, 660, 126, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
                return;
            }
            Side p = sides[0];
            boolean done = p.baskets >= targets[level];
            ui.pill(c, 30, 24, 300, "⭐", "得分 " + Math.round(p.shownScore), 0xFFFF9F43, p.scorePulse);
            ui.pill(c, 345, 24, 330, "🏀", "进球 " + p.baskets + " / " + targets[level], done ? 0xFF66BB6A : 0xFFFFB300, p.basketPulse);
            if (p.combo >= 2)
                ui.pill(c, 700, 24, 300, p.fire ? "🔥" : "👍", "连进 " + p.combo + (p.fire ? " ×2" : ""), p.fire ? 0xFFFF6D00 : 0xFF42A5F5, p.comboPulse);
            ui.pill(c, 1350, 24, 220, "⏱", sec + " 秒", hurry ? 0xFFEF5350 : 0xFF7E57C2, timePulse);
            drawTimeBar(c, 30, 1570, hurry);
            ui.pill(c, 30, 126, 220, "🏁", "第 " + (level + 1) + " 关", 0xFF26A69A, 0);
            if (baby) ui.pill(c, 265, 126, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c, int w, int h) {
            String title, sub2, l1 = null, l2 = null, hint, foot = null;
            int tc = 0xFFFF7043, starN = -1;
            String lv = (level > 0 ? "◀ " : "　 ") + "第 " + (level + 1) + " 关：" + Court.NAMES[level] + (level < unlocked ? " ▶" : " 　");
            if (state == TITLE && two) {
                title = "两个人比投篮"; tc = 0xFF5C6BC0;
                sub2 = lv;
                l1 = "1P 遥控器按 OK 投，2P 手柄按 A 投";
                l2 = (int) roundTime + " 秒，谁投进得多谁赢！";
                hint = "按 OK 键开始";
                foot = "按 返回 变回一个人玩";
            } else if (state == TITLE) {
                title = "投篮高手";
                sub2 = lv;
                starN = stars(level);
                l1 = "最高 " + best(level) +  " 分 · " + (int) roundTime + " 秒投进 " + targets[level] + " 个过关";
                l2 = "指针指到绿色时按 OK 投篮，连进 3 个会着火！";
                hint = "按 OK 键开始";
                foot = "🎮 手柄按 A：两个人比赛";
            } else if (state == PAUSE) {
                title = "暂停"; tc = 0xFF42A5F5;
                if (two) sub2 = "1P " + sides[0].baskets + " 个 · 2P " + sides[1].baskets + " 个 · 还剩 " + (int) Math.ceil(timeLeft) + " 秒";
                else sub2 = "得分 " + sides[0].score + " · 进球 " + sides[0].baskets + " · 还剩 " + (int) Math.ceil(timeLeft) + " 秒";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (two) {
                int a = sides[0].baskets, b = sides[1].baskets;
                if (winner == 0) { title = "🏆 1P 赢了！"; tc = BLUE; }
                else if (winner == 1) { title = "🏆 2P 赢了！"; tc = RED; }
                else { title = "平局！一样棒！"; tc = 0xFFFF9800; }
                sub2 = "1P 进了 " + a + " 个  ·  2P 进了 " + b + " 个";
                l1 = winner < 0 ? "两个人都投得超准！" : "两个人都投得真棒，" + (winner == 0 ? "2P" : "1P") + " 下次追上来！";
                l2 = "◀ 再比一场　　返回 回到开始";
                hint = "按 OK 再比一场";
            } else if (passed) {
                Side p = sides[0];
                title = "过关啦！"; tc = 0xFFFF9800; starN = starsGot;
                sub2 = p.score + " 分 · 进了 " + p.baskets + " 个" + (newRecord ? " · 新纪录！" : "");
                l1 = "空心 " + p.swishes + " 个 · 最多连进 " + p.bestCombo + " 个 · 命中率 " + (p.shotsTaken == 0 ? 0 : Math.round(p.baskets * 100f / p.shotsTaken)) + "%";
                l2 = "◀ 再玩这一关";
                hint = level + 1 < Court.LEVELS ? "按 OK 去下一关" : "全部通关！按 OK 再来";
                foot = "🎮 手柄按 A：两个人比赛";
            } else {
                Side p = sides[0];
                title = "时间到，真棒！"; tc = 0xFF7E57C2;
                sub2 = "进了 " + p.baskets + " 个，还差 " + (targets[level] - p.baskets) + " 个就过关";
                l1 = "等指针指到绿色再按 OK 哦"; hint = "按 OK 再来一次吧！";
                foot = "🎮 手柄按 A：两个人比赛";
            }
            ui.beginCard(c, Math.max(0, cardT) * 0.4f, 920, 640, tc);
            ui.title(c, title, 800, 240, 80, tc);
            ui.center(c, sub2, 800, 313, 40, 0xFFFF9F43);
            float y = 390;
            if (starN >= 0) { ui.stars(c, 800, 375, starN, 3, state == TITLE ? cardAge + 1 : cardAge); y = 465; }
            if (l1 != null) ui.center(c, l1, 800, y, 30, 0xFF6D5A63);
            if (l2 != null) ui.center(c, l2, 800, y + 45, 30, 0xFF6D5A63);
            ui.button(c, 800, 600, 520, 80, hint, 0xFF4CAF50, 1);
            if (foot != null) ui.hints(c, 690, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), foot);
            else ui.hints(c, 690, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
            if (two) {
                float jk = easeOutBack(Math.min(1, joinT / 0.4f));   // 2P 刚加入：两个吉祥物弹出来
                c.save(); c.scale(jk, jk, ui.X(420), ui.Y(330));
                mascot.draw(c, ui.X(420), ui.Y(330), 130 * s);
                ui.label(c, "1P", 420, 360, 30, Color.WHITE, BLUE, Paint.Align.CENTER);
                c.restore();
                c.save(); c.scale(jk, jk, ui.X(1180), ui.Y(330));
                mascot2.draw(c, ui.X(1180), ui.Y(330), 130 * s);
                ui.label(c, "2P", 1180, 360, 30, Color.WHITE, RED, Paint.Align.CENTER);
                c.restore();
            } else mascot.draw(c, ui.X(425), ui.Y(322), 140 * s);
            ui.endCard(c);
        }
    }
}
