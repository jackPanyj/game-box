package com.jack.tvmole;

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
 * 打地鼠：方向键移动锤子，OK 敲。60 秒里尽量多得分。
 * 普通地鼠 +10，金地鼠 +50 还加 3 秒，戴头盔的要敲两下，小兔子别敲（-20）。连续敲中有连击加成。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：90 秒、地鼠露头更久、没有头盔地鼠、小兔子少且敲到不扣分，最高分单独记。
 * 双人：开始卡片上 ◀▶ 选「两个人」（或手柄直接按 A）。草地分成左右两半，1P（遥控器 / 第一台手机）用蓝锤子打左边，
 * 2P（手柄 / 第二台手机）用红锤子打右边，两边同时冒出一样的地鼠，比谁分高。
 */
public class MoleActivity extends Activity {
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

    /** 手柄 / 第二台手机（source 是 GAMEPAD 或 JOYSTICK）就是 2P。 */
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
        private static final float W = 1600, H = 900, GAME_TIME = 60;
        private static final float[] HX = {520, 800, 1080}, HY = {350, 565, 785}, HS = {0.8f, 0.92f, 1.04f};
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int NONE = 0, MOLE = 1, HELMET = 2, GOLD = 3, BUNNY = 4;
        private static final int IDLE = 0, RISE = 1, UP = 2, FALL = 3, HIT = 4;
        private static final float RISE_T = 0.22f, FALL_T = 0.22f, HIT_T = 0.6f;

        static final class Hole { int kind, phase; float t, upTime; boolean helmet; Critter mole, bunny; }
        static final class Helmet { float x, y, vx, vy, rot, vr, life, k; }

        private final Hole[] holes = new Hole[18];   // 双人时 0..8 是左边（1P），9..17 是右边（2P）
        private final ArrayList<Helmet> helmets = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui = new Ui();
        private final Critter mascot = moleCritter();
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        // 宝宝模式：90 秒、地鼠露头更久、没有头盔地鼠、小兔子少（敲到只提醒不扣分）、变快得慢，最高分单独记
        private final boolean baby = KidCare.baby();
        private float gameTime = baby ? 90 : GAME_TIME;   // 每局开始再加上调参面板的“多给时间”

        /** 调参面板：家长可调的参数（都在原有数值上乘倍数 / 加减，宝宝模式照样生效）。 */
        private static float tUpTime() { return Tune.f("up_time", "地鼠露头时间", 1f, 0.6f, 2f, 0.1f); }
        private static float tSpawnGap() { return Tune.f("spawn_gap", "地鼠出现间隔", 1f, 0.5f, 2f, 0.1f); }
        private static int tMoreMoles() { return Tune.i("more_moles", "同时多冒几只", 0, -1, 2); }
        private static int tExtraTime() { return Math.round(Tune.f("extra_time", "每局多给时间（秒）", 0f, -30f, 60f, 10f)); }
        private static void tuneAll() { tUpTime(); tSpawnGap(); tMoreMoles(); tExtraTime(); }
        private final String bestKey = baby ? "best_baby" : "best";

        // 双人：两个玩家各一套分数、连击、锤子；单人只用下标 0
        private boolean two, twoGame, modeChosen;   // modeChosen：这次在开始卡片上用 ◀▶ 选过模式了   // two = 卡片上选的模式，twoGame = 这一局是不是双人
        private int state = TITLE, best, lastTick;
        private final int[] score = new int[2], combo = new int[2], bestCombo = new int[2], hits = new int[2], swings = new int[2], cur = {4, 4};
        private float timeLeft = gameTime, elapsed, spawnT, time, modeT = 1;
        private final float[] hx = new float[2], hy = new float[2], swingT = {9, 9};
        private final float[] scorePulse = new float[2], comboPulse = new float[2], shownScore = new float[2];
        private float shake, cardT, timePulse;
        private static final int[] PCOL = {0xFF42A5F5, 0xFFEF5350};   // 1P 蓝、2P 红（和手机手柄页面一致）
        private Shader sky, grass;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("mole", Context.MODE_PRIVATE);
            tuneAll();   // 面板一打开就列全
            gameTime += tExtraTime(); timeLeft = gameTime;
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，分数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            ol.setColor(Toon.OUTLINE);
            ol.setStyle(Paint.Style.FILL_AND_STROKE);
            ol.setStrokeJoin(Paint.Join.ROUND);
            ol.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 18; i++) {
                Hole o = holes[i] = new Hole();
                o.mole = moleCritter();
                o.bunny = Critter.bunny();
                o.bunny.shadow = false;
                o.bunny.lookFront = true;
            }
            mascot.pose = Toon.WAVE;
            mascot.shadow = true;
            setFocusable(true);
            for (int p = 0; p < 2; p++) { hx[p] = holeX(p * 9 + 4); hy[p] = holeY(4); }
        }

        // ------------------------------------------------------------ 洞的位置
        // 单人：中间 3×3；双人：左右各一片 3×3，缩小一点

        private int nHoles() { return twoGame ? 18 : 9; }
        private static final float FIELD_K = 0.78f;
        private float holeX(int i) {
            if (!twoGame) return HX[i % 3];
            return (i < 9 ? 170 : 970) + (i % 9 % 3) * 230;
        }
        private float holeY(int i) { return HY[i % 9 / 3]; }
        private float holeK(int i) { return HS[i % 9 / 3] * (twoGame ? FIELD_K : 1); }
        private int owner(int i) { return twoGame && i >= 9 ? 1 : 0; }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            tuneAll();
            gameTime = (baby ? 90 : GAME_TIME) + tExtraTime();
            for (Hole o : holes) { o.kind = NONE; o.phase = IDLE; o.t = 0; }
            helmets.clear(); ui.fx.clear();
            twoGame = two;
            for (int p = 0; p < 2; p++) {
                score[p] = 0; combo[p] = 0; bestCombo[p] = 0; hits[p] = 0; swings[p] = 0; shownScore[p] = 0;
                cur[p] = p * 9 + 4; hx[p] = holeX(cur[p]); hy[p] = holeY(cur[p]); swingT[p] = 9;
            }
            if (!twoGame) cur[0] = 4;
            timeLeft = gameTime; elapsed = 0; spawnT = 0.6f; lastTick = 11; newRecord = false;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void gameOver() {
            state = OVER;
            cardT = -0.12f;
            for (Hole o : holes) if (o.phase == RISE || o.phase == UP) { o.phase = FALL; o.t = 0; }
            if (!twoGame && score[0] > best) { best = score[0]; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            // 结算吉祥物：敲中不少就开心，几乎没敲中就“差一点点”；双人总是开心
            mascot.pose = twoGame || newRecord || hits[0] >= 5 ? Toon.HAPPY : Toon.SAD;
            mascot.land(1);
            if (newRecord || twoGame) ui.fx.burst(W / 2, 240, 0, 30, Ui.Fx.CONFETTI);
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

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
            if (state == OVER) { state = TITLE; cardT = 0; mascot.pose = Toon.WAVE; modeChosen = false; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PLAY) {
                int p = twoGame && pad ? 1 : 0, base = p * 9;   // 双人时手柄管右边的红锤子；单人谁按都行
                if (isOk(k)) { if (repeat == 0) whack(cur[p], p); return true; }
                if (k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_9) {   // 数字键直接敲对应的洞（手机键盘排列）
                    if (repeat == 0) { cur[p] = base + k - KeyEvent.KEYCODE_1; whack(cur[p], p); }
                    return true;
                }
                int j = cur[p] - base, r = j / 3, c = j % 3;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: r = Math.max(0, r - 1); break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = Math.min(2, r + 1); break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(2, c + 1); break;
                    default: return false;
                }
                if (base + r * 3 + c != cur[p]) { cur[p] = base + r * 3 + c; sound(Sfx.MOVE); }
                return true;
            }
            if (repeat > 0) return true;
            if (state == TITLE && pad && !two && !modeChosen && isOk(k)) {   // 手柄在开始画面按 A：直接切到两个人（用 ◀▶ 选过「一个人」就照常开始）
                setTwo(true);
                return true;
            }
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.12f)) newGame();
                else if (state == PAUSE) {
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
                    if (state == PAUSE) newGame();
                    else if (state == TITLE) { modeChosen = true; setTwo(!two); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE) { modeChosen = true; setTwo(!two); }
                    return true;
            }
            return false;
        }

        private void setTwo(boolean v) {
            if (two == v) return;
            two = v; modeT = 0;
            if (state == TITLE) {   // 背景里的草地也跟着变成一片 / 两半
                for (Hole o : holes) { o.kind = NONE; o.phase = IDLE; o.t = 0; }
                twoGame = v;
            }
            mascot.poke();
            sound(Sfx.CLICK);
        }

        private float height(Hole o) {
            switch (o.phase) {
                case RISE: return easeOutBack(Math.min(1, o.t / RISE_T));
                case UP: return 1;
                case FALL: return 1 - easeInCubic(Math.min(1, o.t / FALL_T));
                case HIT: return o.t < 0.35f ? 1 : 1 - easeInCubic(Math.min(1, (o.t - 0.35f) / (HIT_T - 0.35f)));
                default: return 0;
            }
        }

        private void whack(int i, int p) {
            swingT[p] = 0; swings[p]++;
            Hole o = holes[i];
            float k = holeK(i), x = holeX(i), y = holeY(i);
            boolean can = (o.phase == RISE || o.phase == UP || o.phase == FALL) && height(o) > 0.35f;
            if (!can) {
                sound(Sfx.MISS);
                dirt(x, y, k);
                return;
            }
            float topY = y - 135 * k;
            if (o.kind == BUNNY && baby) {   // 宝宝模式：敲到小兔子只轻轻提醒，不扣分、不断连击
                o.phase = HIT; o.t = 0;
                o.bunny.poke();
                pop(x, topY - 60, "是小兔子哦 🐰", Color.rgb(248, 187, 208), 44);
                sound(Sfx.BUNNY);
                return;
            }
            if (o.kind == BUNNY) {
                o.phase = HIT; o.t = 0;
                o.bunny.pose = Toon.SAD; o.bunny.hurt();
                score[p] = Math.max(0, score[p] - 20); combo[p] = 0;
                shake = 0.2f;
                pop(x, topY - 40, "-20", Color.rgb(255, 82, 82), 54);
                pop(x, topY - 100, "别敲小兔子！", Color.WHITE, 40);
                sound(Sfx.BUNNY);
                return;
            }
            if (o.kind == HELMET && o.helmet) {   // 第一下：头盔飞走
                o.helmet = false;
                o.phase = UP; o.t = 0; o.upTime = 0.9f;
                o.mole.poke(); o.mole.pose = Toon.FALL;   // 头盔被敲飞：吓一跳
                Helmet hm = new Helmet();
                hm.x = x; hm.y = topY + 10 * k; hm.k = k;
                hm.vx = (random.nextBoolean() ? 1 : -1) * (260 + random.nextFloat() * 160); hm.vy = -900;
                hm.vr = hm.vx > 0 ? 540 : -540; hm.life = 1.2f;
                helmets.add(hm);
                sparks(x, topY, 10, Color.rgb(255, 241, 118));
                pop(x, topY - 60, "再敲一下！", Color.rgb(255, 213, 79), 40);
                shake = 0.12f;
                sound(Sfx.CLANG);
                return;
            }
            o.phase = HIT; o.t = 0;
            o.mole.pose = Toon.HURT; o.mole.hurt();
            hits[p]++; combo[p]++;
            bestCombo[p] = Math.max(bestCombo[p], combo[p]);
            int mult = combo[p] >= 10 ? 3 : combo[p] >= 5 ? 2 : 1;
            int base = o.kind == GOLD ? 50 : o.kind == HELMET ? 20 : 10;
            score[p] += base * mult;
            scorePulse[p] = 1;
            shake = 0.15f;
            pop(x, topY - 40, "+" + base * mult + (mult > 1 ? " ×" + mult : ""), o.kind == GOLD ? Color.rgb(255, 213, 79) : Color.rgb(178, 255, 89), 54);
            sparks(x, topY, o.kind == GOLD ? 22 : 12, o.kind == GOLD ? Color.rgb(255, 213, 79) : Color.rgb(255, 241, 118));
            if (o.kind == GOLD && !twoGame) {   // 双人共用一个倒计时，金地鼠只加分不加时间
                timeLeft += 3;
                pop(x, topY - 105, "+3 秒", Color.rgb(129, 212, 250), 42);
                sound(Sfx.GOLD);
            } else if (o.kind == GOLD) {
                sound(Sfx.GOLD);
            } else sound(Sfx.HIT);
            if (combo[p] % 5 == 0) {
                comboPulse[p] = 1;
                pop(twoGame ? (p == 0 ? 400 : 1200) : W / 2, 250, combo[p] + " 连击！", Color.rgb(255, 167, 38), twoGame ? 60 : 70);
                sound(Sfx.COMBO);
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
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时暂停
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            ui.fx.update(dt);
            mascot.update(dt);
            for (Hole o : holes) {
                if (o.phase == IDLE) continue;
                if (o.kind == BUNNY) o.bunny.update(dt); else o.mole.update(dt);
            }
            for (Iterator<Helmet> it = helmets.iterator(); it.hasNext(); ) {
                Helmet hm = it.next(); hm.life -= dt; hm.x += hm.vx * dt; hm.y += hm.vy * dt; hm.vy += 2200 * dt; hm.rot += hm.vr * dt;
                if (hm.life <= 0) it.remove();
            }
            shake = Math.max(0, shake - dt);
            timePulse = Math.max(0, timePulse - dt * 3);
            cardT = Math.min(5, cardT + dt);
            modeT = Math.min(1, modeT + dt * 3);
            for (int p = 0; p < 2; p++) {
                scorePulse[p] = Math.max(0, scorePulse[p] - dt * 4);
                comboPulse[p] = Math.max(0, comboPulse[p] - dt * 3);
                swingT[p] += dt;
                shownScore[p] += (score[p] - shownScore[p]) * Math.min(1, dt * 10);
                if (Math.abs(score[p] - shownScore[p]) < 0.5f) shownScore[p] = score[p];
                // 锤子缓动跟到当前的洞
                hx[p] += (holeX(cur[p]) - hx[p]) * Math.min(1, dt * 18);
                hy[p] += (holeY(cur[p]) - hy[p]) * Math.min(1, dt * 18);
            }

            if (state == PAUSE) return;
            for (int i = 0; i < 18; i++) {
                Hole o = holes[i];
                if (o.phase == IDLE) continue;
                o.t += dt;
                switch (o.phase) {
                    case RISE: if (o.t >= RISE_T) { o.phase = UP; o.t = 0; } break;
                    case UP: if (o.t >= o.upTime) { o.phase = FALL; o.t = 0; } break;
                    case FALL:
                        if (o.t >= FALL_T) {
                            if (state == PLAY && o.kind != BUNNY && combo[owner(i)] > 0) combo[owner(i)] = 0;   // 让地鼠溜了：连击断掉
                            o.phase = IDLE; o.kind = NONE;
                        }
                        break;
                    case HIT: if (o.t >= HIT_T) { o.phase = IDLE; o.kind = NONE; } break;
                }
            }
            if (state == TITLE) {   // 开始画面：地鼠随便冒冒头
                spawnT -= dt;
                if (spawnT <= 0) { spawnT = 0.9f; spawn(1.0f); }
                return;
            }
            if (state != PLAY) return;

            elapsed += dt;
            timeLeft -= dt;
            int sec = (int) Math.ceil(timeLeft);
            if (sec <= 10 && sec < lastTick && sec > 0) { lastTick = sec; timePulse = 1; sound(Sfx.TICK); if (musicOn && music != null) music.setSpeed(1.12f); }
            if (sec > 10) lastTick = 11;
            if (timeLeft <= 0) { timeLeft = 0; gameOver(); return; }

            spawnT -= dt;
            int active = 0, active2 = 0;
            for (int i = 0; i < 9; i++) { if (holes[i].phase != IDLE) active++; if (twoGame && holes[i + 9].phase != IDLE) active2++; }
            active = Math.max(active, active2);   // 双人：按忙的那边算
            if (baby) {   // 宝宝模式：最多同时 2 只，间隔长、露头久，变快得很慢
                int maxActive = Math.max(1, Math.min(2, 1 + (int) (elapsed / 30)) + tMoreMoles());
                if (spawnT <= 0 && active < maxActive) {
                    spawnT = Math.max(0.75f, 1.2f - elapsed * 0.004f) * (0.7f + random.nextFloat() * 0.6f) * tSpawnGap();
                    spawn(Math.max(1.4f, 2.2f - elapsed * 0.006f) * tUpTime());
                }
                return;
            }
            int maxActive = Math.max(1, Math.min(3, 1 + (int) (elapsed / 16)) + tMoreMoles());
            if (spawnT <= 0 && active < maxActive) {
                spawnT = Math.max(0.4f, 0.95f - elapsed * 0.01f) * (0.7f + random.nextFloat() * 0.6f) * tSpawnGap();
                spawn(Math.max(0.65f, 1.35f - elapsed * 0.011f) * tUpTime());
            }
        }

        /** 双人时两边在同一个位置冒出一模一样的小动物，公平比赛。 */
        private boolean freeAt(int j) { return holes[j].phase == IDLE && (!twoGame || holes[j + 9].phase == IDLE); }

        private void spawn(float upTime) {
            int free = 0;
            for (int j = 0; j < 9; j++) if (freeAt(j)) free++;
            if (free == 0) return;
            int pick = random.nextInt(free);
            for (int j = 0; j < 9; j++) {
                if (!freeAt(j)) continue;
                if (pick-- > 0) continue;
                float r = random.nextFloat();
                boolean title = state == TITLE;
                int kind;
                if (baby) {   // 宝宝模式：没有头盔地鼠，小兔子只有 6%
                    kind = r < 0.1f ? GOLD : r < 0.16f && (title || elapsed > 4) ? BUNNY : MOLE;
                } else if (r < 0.08f) kind = GOLD;
                else if (r < 0.22f && (title || elapsed > 8)) kind = HELMET;
                else if (r < 0.34f && (title || elapsed > 4)) kind = BUNNY;
                else kind = MOLE;
                float up = upTime * (kind == GOLD ? 0.6f : kind == BUNNY ? 1.15f : kind == HELMET ? 1.3f : 1f);
                setup(holes[j], kind, up);
                if (twoGame) setup(holes[j + 9], kind, up);
                if (!title) sound(Sfx.POP);
                return;
            }
        }

        private void setup(Hole o, int kind, float up) {
            o.kind = kind;
            o.helmet = kind == HELMET;
            if (kind == BUNNY) { o.bunny.pose = Toon.IDLE; }
            else {
                boolean gold = kind == GOLD;
                o.mole.body = gold ? 0xFFFFCA28 : 0xFF9C7563;
                o.mole.belly = gold ? 0xFFFFF3C4 : 0xFFE8D5C4;
                o.mole.inner = gold ? 0xFFFFAB91 : 0xFFFFB3A7;
                o.mole.rebuild();
                o.mole.pose = gold ? Toon.HAPPY : Toon.IDLE;
            }
            o.upTime = up;
            o.phase = RISE; o.t = 0;
        }

        private void sparks(float x, float y, int n, int color) { ui.fx.burst(x, y, color, n, Ui.Fx.STAR); }

        private void dirt(float x, float y, float k) { ui.fx.burst(x, y, Color.rgb(141, 110, 99), 8, Ui.Fx.DOT); }

        private void pop(float x, float y, String s, int color, float size) { ui.fx.text(x, y, s, color, size); }

        /** 地鼠：用小老鼠的样子改成棕色，正脸看镜头。 */
        private static Critter moleCritter() {
            Critter m = Critter.mouse();
            m.body = 0xFF9C7563; m.belly = 0xFFE8D5C4; m.inner = 0xFFFFB3A7;
            m.snout = true; m.whiskers = true;
            m.shadow = false; m.lookFront = true;
            m.rebuild();
            return m;
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s = 1, ox, oy, ox0, oy0;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            s = Math.max(w / W, h / H);
            ox = ox0 = (w - W * s) / 2; oy = oy0 = (h - H * s) / 2;
            ui.frame(s, ox0, oy0, w, h);
            sky = new LinearGradient(0, 0, 0, Y(240), Color.rgb(129, 212, 250), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
            grass = new LinearGradient(0, Y(230), 0, h, Color.rgb(156, 204, 101), Color.rgb(85, 139, 47), Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (sky == null) return;
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 24 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 24 * shake : 0;
            ox = ox0 + shx; oy = oy0 + shy;
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(260), paint);
            paint.setShader(null);
            // 云
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 430 + time * (14 + i * 5)) % 2000) - 200, cy = 80 + i % 2 * 60;
                ui.cloud(c, cx, cy, 130 + i % 2 * 40, 230);
            }
            // 远处小山：深色描边
            path.reset();
            path.moveTo(X(-20), Y(260));
            for (float x = -20; x <= W + 20; x += 20) path.lineTo(X(x), Y(230 - 40 * (float) Math.abs(Math.sin(x / 260))));
            path.lineTo(X(W + 20), Y(260)); path.close();
            ol.setStrokeWidth(7 * s);
            c.drawPath(path, ol);
            paint.setColor(Color.rgb(174, 213, 129));
            c.drawPath(path, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawRect(0, Y(237), w, Y(241), paint);
            paint.setColor(Color.WHITE);
            paint.setShader(grass);
            c.drawRect(0, Y(240), w, h, paint);
            paint.setShader(null);
            // 草地上的小花（固定位置，避开洞）
            for (int i = 0; i < 26; i++) {
                float fx = (i * 487 % 1560) + 20, fy = 280 + (i * 173 % 600);
                boolean nearHole = twoGame && Math.abs(fx - W / 2) < 40;
                for (int q = 0; q < nHoles(); q++)
                    if (Math.abs(fx - holeX(q)) < 170 * holeK(q) / HS[q % 9 / 3] && Math.abs(fy - holeY(q)) < 90) nearHole = true;
                if (nearHole) continue;
                paint.setColor(Toon.OUTLINE);
                for (int p = 0; p < 5; p++) {
                    double a = p * Math.PI * 2 / 5;
                    c.drawCircle(X(fx + (float) Math.cos(a) * 7), Y(fy + (float) Math.sin(a) * 7), 7.5f * s, paint);
                }
                paint.setColor(FLOWERS[i % 3]);
                for (int p = 0; p < 5; p++) {
                    double a = p * Math.PI * 2 / 5;
                    c.drawCircle(X(fx + (float) Math.cos(a) * 7), Y(fy + (float) Math.sin(a) * 7), 5.5f * s, paint);
                }
                paint.setColor(Color.rgb(255, 193, 7));
                c.drawCircle(X(fx), Y(fy), 4 * s, paint);
            }

            if (twoGame) drawSides(c, h);
            for (int i = 0; i < nHoles(); i++) drawHole(c, i, w);
            for (Helmet hm : helmets) {
                c.save();
                c.translate(X(hm.x), Y(hm.y));
                c.rotate(hm.rot);
                c.scale(s * hm.k, s * hm.k);
                drawHelmet(c, 0, 0);
                c.restore();
            }
            if (state == PLAY || state == PAUSE) {
                drawHammer(c, 0);
                if (twoGame) drawHammer(c, 1);
            }
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
            Tune.draw(c, w, h);
        }

        private static final int[] FLOWERS = {0xFFFFF59D, 0xFFFFFFFF, 0xFFF8BBD0};

        /** 双人：左边淡蓝、右边淡红，中间一道小篱笆，地上写 1P / 2P。 */
        private void drawSides(Canvas c, int h) {
            paint.setColor(Color.argb(36, 66, 165, 245));
            c.drawRect(0, Y(242), X(W / 2), h, paint);
            paint.setColor(Color.argb(30, 239, 83, 80));
            c.drawRect(X(W / 2), Y(242), getWidth(), h, paint);
            // 篱笆：一根横杆 + 一排木桩，描边 + 高光
            ol.setStrokeWidth(5 * s);
            for (float y = 262; y < H + 40; y += 64) {
                rect.set(X(W / 2 - 11), Y(y), X(W / 2 + 11), Y(y + 50));
                c.drawRoundRect(rect, 8 * s, 8 * s, ol);
                paint.setColor(Color.rgb(255, 236, 179));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                paint.setColor(Color.argb(120, 255, 255, 255));
                c.drawCircle(X(W / 2 - 4), Y(y + 10), 3 * s, paint);
            }
            ui.label(c, "1P", 46, 300, 52, PCOL[0], Color.WHITE, Paint.Align.LEFT);
            ui.label(c, "2P", W - 46, 300, 52, PCOL[1], Color.WHITE, Paint.Align.RIGHT);
        }

        private void drawHole(Canvas c, int i, int w) {
            Hole o = holes[i];
            float k = holeK(i), x = holeX(i), y = holeY(i);
            // 洞：描边 + 土色外圈 + 深色洞口
            ol.setStrokeWidth(8 * s * k);
            rect.set(X(x - 118 * k), Y(y - 44 * k), X(x + 118 * k), Y(y + 44 * k));
            c.drawOval(rect, ol);
            paint.setColor(Color.rgb(109, 76, 65));
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(50, 33, 28));
            rect.set(X(x - 100 * k), Y(y - 34 * k), X(x + 100 * k), Y(y + 34 * k));
            c.drawOval(rect, paint);
            // 小动物（只露出洞口以上的部分）
            float hgt = height(o);
            if (o.phase != IDLE && hgt > 0.01f) {
                c.save();
                c.clipRect(0, 0, w, Y(y + 12 * k));
                drawCritter(c, o, x, y, k, hgt);
                c.restore();
            }
            // 洞口前沿的土堆，挡住身体下半截：描边 + 上亮下暗 + 高光
            rect.set(X(x - 124 * k), Y(y - 22 * k), X(x + 124 * k), Y(y + 48 * k));
            c.drawArc(rect, 0, 180, true, ol);
            paint.setColor(Color.rgb(141, 103, 86));
            c.drawArc(rect, 0, 180, true, paint);
            paint.setColor(Color.argb(55, 40, 20, 30));
            rect.set(X(x - 110 * k), Y(y + 2 * k), X(x + 110 * k), Y(y + 44 * k));
            c.drawArc(rect, 20, 140, false, paint);
            paint.setColor(Color.rgb(188, 156, 140));
            rect.set(X(x - 112 * k), Y(y + 4 * k), X(x + 112 * k), Y(y + 22 * k));
            c.drawArc(rect, 0, 180, false, paint);
            paint.setColor(Color.argb(140, 255, 255, 255));
            c.drawCircle(X(x - 80 * k), Y(y + 18 * k), 5 * s * k, paint);
            // 爪子扒着洞口
            if (o.phase != IDLE && hgt > 0.75f && o.kind != BUNNY && !(o.phase == HIT && o.t > 0.3f)) {
                int pc = o.mole.body;
                ol.setStrokeWidth(6 * s * k);
                for (int sd = -1; sd <= 1; sd += 2) {
                    rect.set(X(x + sd * 48 * k - 18 * k), Y(y + 2 * k), X(x + sd * 48 * k + 18 * k), Y(y + 20 * k));
                    c.drawOval(rect, ol);
                    paint.setColor(pc);
                    c.drawOval(rect, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    c.drawCircle(X(x + sd * 48 * k - 6 * k), Y(y + 7 * k), 3.5f * s * k, paint);
                }
            }
            // 当前选中的洞：地上一圈淡淡的光
            int sel = i == cur[0] ? 0 : twoGame && i == cur[1] ? 1 : -1;
            if ((state == PLAY || state == PAUSE) && sel >= 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * s);
                int a = (int) (120 + 80 * Math.sin(time * 6));
                if (twoGame) paint.setColor(sel == 0 ? Color.argb(a + 40, 66, 165, 245) : Color.argb(a + 40, 239, 83, 80));
                else paint.setColor(Color.argb(a, 255, 235, 59));
                rect.set(X(x - 134 * k), Y(y - 54 * k), X(x + 134 * k), Y(y + 58 * k));
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        // 小动物在洞里的大小：size = CR * k（虚拟单位），完全钻出来时头顶在 y - 135k
        private static final float CR = 240;

        private void drawCritter(Canvas c, Hole o, float x, float y, float k, float hgt) {
            boolean bunny = o.kind == BUNNY;
            Critter cr = bunny ? o.bunny : o.mole;
            float sc = CR * k / 200f;                // 虚拟单位 / Critter 本地单位
            float upFoot = y - 135 * k + 154 * sc;   // 完全露头时的脚底（头顶 = 本地 -154）
            float downFoot = y + 12 * k + 270 * sc;  // 完全缩回去（连耳朵都在洞口下面）
            float foot = downFoot + (upFoot - downFoot) * hgt;
            float hx = x - 14 * sc * cr.face;        // Critter 的头偏向朝向那边 14，挪回洞中间
            cr.draw(c, X(hx), Y(foot), CR * k * s);
            float headTop = foot - 154 * sc;
            if (o.kind == HELMET && o.helmet) {
                c.save();
                c.translate(X(x), Y(headTop - 8 * k));
                c.scale(s * k * 0.95f, s * k * 0.95f);
                drawHelmet(c, 0, 0);
                c.restore();
            }
            if (o.phase == HIT && !bunny) {   // 头上转圈的小星星
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(30 * s * k);
                for (int i = 0; i < 3; i++) {
                    double a = time * 7 + i * Math.PI * 2 / 3;
                    float px = x + (float) Math.cos(a) * 58 * k, py = headTop - 6 * k + (float) Math.sin(a) * 12 * k;
                    text.setColor(Toon.OUTLINE);
                    c.drawText("★", X(px) + 2 * s, Y(py + 10 * k) + 2 * s, text);
                    text.setColor(Color.rgb(255, 235, 59));
                    c.drawText("★", X(px), Y(py + 10 * k), text);
                }
            }
        }

        /** 黄色安全帽，原点在帽顶中间：描边 + 上亮下暗 + 高光。 */
        private void drawHelmet(Canvas c, float x, float y) {
            ol.setStrokeWidth(9);
            rect.set(x - 56, y - 22, x + 56, y + 58);
            c.drawArc(rect, 180, 180, true, ol);
            rect.set(x - 74, y + 12, x + 74, y + 30);
            c.drawRoundRect(rect, 9, 9, ol);
            paint.setColor(Color.rgb(255, 193, 7));
            rect.set(x - 56, y - 22, x + 56, y + 58);
            c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(Color.argb(60, 120, 60, 0));
            rect.set(x - 56, y - 2, x + 56, y + 58);
            c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(Color.rgb(255, 160, 0));
            rect.set(x - 74, y + 12, x + 74, y + 30);
            c.drawRoundRect(rect, 9, 9, paint);
            paint.setColor(Color.rgb(255, 224, 130));
            rect.set(x - 8, y - 22, x + 8, y + 14);
            c.drawRect(rect, paint);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(x - 30, y - 2, 6, paint);
        }

        private void drawHammer(Canvas c, int p) {
            float hx = this.hx[p], hy = this.hy[p], swingT = this.swingT[p];
            float k = (HS[0] + (hy - HY[0]) / (HY[2] - HY[0]) * (HS[2] - HS[0])) * (twoGame ? FIELD_K : 1);
            boolean blue = twoGame && p == 0;   // 双人：1P 蓝锤子，2P 红锤子；单人还是原来的红锤子
            float a;
            // 手握在洞的右下方；平时锤头举在右上方（两个洞之间的空当里），敲的时候斜着砸到地鼠头顶
            if (swingT < 0.06f) a = 80 - 52 * easeInCubic(swingT / 0.06f);              // 敲下去：越来越快
            else if (swingT < 0.32f) a = 28 + 52 * easeOutCubic((swingT - 0.06f) / 0.26f);   // 抬起来：越来越慢
            else a = 80 + (float) Math.sin(time * 3) * 2.5f;                                 // 等着：轻轻晃
            float px = hx + 150 * k, py = hy - 60 * k;
            // 锤子在目标洞上投下的影子：举得越高越淡越小，一看就知道要敲哪个洞
            float lift = Math.max(0, Math.min(1, (a - 28) / 52f));
            paint.setColor(Color.argb((int) (90 - 45 * lift), 0, 0, 0));
            rect.set(X(hx - (52 - 18 * lift) * k), Y(hy - 20 * k), X(hx + (52 - 18 * lift) * k), Y(hy + 6 * k));
            c.drawOval(rect, paint);
            c.save();
            c.translate(X(px), Y(py));
            c.scale(s * k * 1.12f, s * k * 1.12f);
            c.rotate(a);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-150, -4, 4, 14);
            c.drawRoundRect(rect, 8, 8, paint);
            ol.setStrokeWidth(9);
            rect.set(-150, -8, 6, 8);   // 木柄
            c.drawRoundRect(rect, 8, 8, ol);
            rect.set(-196, -56, -126, 58);   // 锤头
            c.drawRoundRect(rect, 22, 22, ol);
            paint.setColor(Color.rgb(188, 143, 98));
            rect.set(-150, -8, 6, 8);
            c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.rgb(141, 103, 70));
            rect.set(-30, -8, 6, 8);
            c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(blue ? Color.rgb(21, 101, 192) : Color.rgb(198, 40, 40));
            rect.set(-196, -50, -126, 58);
            c.drawRoundRect(rect, 22, 22, paint);
            paint.setColor(blue ? Color.rgb(66, 165, 245) : Color.rgb(239, 83, 80));
            rect.set(-196, -50, -126, 40);
            c.drawRoundRect(rect, 22, 22, paint);
            paint.setColor(blue ? Color.rgb(187, 222, 251) : Color.rgb(255, 205, 210));   // 两头的软垫
            rect.set(-196, -56, -126, -38);
            c.drawRoundRect(rect, 9, 9, paint);
            rect.set(-196, 40, -126, 58);
            c.drawRoundRect(rect, 9, 9, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            rect.set(-186, -30, -174, 22);
            c.drawRoundRect(rect, 6, 6, paint);
            c.restore();
            if (twoGame) ui.label(c, p == 0 ? "1P" : "2P", hx + 118 * k, hy - 318 * k, 30, PCOL[p], Color.WHITE, Paint.Align.CENTER);
        }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            int sec = (int) Math.ceil(timeLeft);
            boolean hurry = sec <= 10 && state == PLAY;
            if (twoGame) {
                // 双人：左上 1P 蓝胶囊，右上 2P 红胶囊，中间倒计时；宽度固定
                ui.pill(c, 30, 26, 280, null, "1P  " + Math.round(shownScore[0]) + " 分", PCOL[0], scorePulse[0]);
                ui.pill(c, W - 30 - 280, 26, 280, null, "2P  " + Math.round(shownScore[1]) + " 分", PCOL[1], scorePulse[1]);
                if (combo[0] >= 2) ui.pill(c, 330, 26, 230, "🔥", "连击 " + combo[0], 0xFFFF7043, comboPulse[0]);
                if (combo[1] >= 2) ui.pill(c, W - 330 - 230, 26, 230, "🔥", "连击 " + combo[1], 0xFFFF7043, comboPulse[1]);
                ui.pill(c, W / 2 - 110, 26, 220, "⏱", sec + " 秒", hurry ? 0xFFEF5350 : 0xFF26A69A, timePulse);
            } else {
                // 胶囊宽度都固定，数字变化时绝不左右晃
                ui.pill(c, 30, 26, 290, "⭐", "得分 " + Math.round(shownScore[0]), 0xFFFF9F43, scorePulse[0]);
                ui.pill(c, 340, 26, 290, "🏆", "最高 " + best, 0xFF42A5F5, 0);
                if (combo[0] >= 2) {
                    int mult = combo[0] >= 10 ? 3 : combo[0] >= 5 ? 2 : 1;
                    ui.pill(c, 650, 26, 300, "🔥", "连击 " + combo[0] + (mult > 1 ? " ×" + mult : ""), 0xFFFF7043, comboPulse[0]);
                }
                // 倒计时：胶囊 + 进度条，最后 10 秒变红并跳动
                ui.pill(c, W - 30 - 220, 26, 220, "⏱", sec + " 秒", hurry ? 0xFFEF5350 : 0xFF26A69A, timePulse);
            }
            float bl = 30, br = W - 30, bt = 104, bb = 118;
            ui.rf.set(ui.X(bl) - 3 * s, ui.Y(bt) - 3 * s, ui.X(br) + 3 * s, ui.Y(bb) + 3 * s);
            paint.setColor(Toon.OUTLINE);
            c.drawRoundRect(ui.rf, 10 * s, 10 * s, paint);
            ui.rf.set(ui.X(bl), ui.Y(bt), ui.X(br), ui.Y(bb));
            paint.setColor(Color.rgb(240, 232, 226));
            c.drawRoundRect(ui.rf, 7 * s, 7 * s, paint);
            float frac = Math.max(0, Math.min(1, timeLeft / gameTime));
            if (frac > 0.005f) {
                ui.rf.set(ui.X(bl), ui.Y(bt), ui.X(bl + (br - bl) * frac), ui.Y(bb));
                paint.setColor(hurry ? 0xFFFF5252 : 0xFFFFCA28);
                c.drawRoundRect(ui.rf, 7 * s, 7 * s, paint);
                ui.rf.set(ui.X(bl + 6), ui.Y(bt + 3), ui.X(Math.max(bl + 7, bl + (br - bl) * frac - 6)), ui.Y(bt + 6));
                paint.setColor(Color.argb(110, 255, 255, 255));
                c.drawRoundRect(ui.rf, 2 * s, 2 * s, paint);
            }
            if (baby) ui.pill(c, twoGame ? W / 2 - 140 : 30, 134, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c) {
            int accent = state == TITLE ? 0xFF8D6E63 : state == PAUSE ? 0xFFFFB300 : 0xFFFF7043;
            ui.beginCard(c, cardT, 1100, 580, accent);
            mascot.draw(c, ui.X(380), ui.Y(640), 200 * s);
            float cx = 870;
            int ink = 0xFF6D5A63;
            String hm = "▲ 音乐 " + (musicOn ? "开" : "关"), hs = "▼ 音效 " + (soundOn ? "开" : "关");
            if (state == TITLE) {
                ui.title(c, "打地鼠", cx, 250, 80, Toon.dark(accent, 0.85f));
                if (two) {
                    ui.center(c, "左边 1P 蓝锤子 · 右边 2P 红锤子", cx, 312, 32, 0xFFFF8F00);
                    ui.center(c, (int) gameTime + " 秒，看谁敲得多！", cx, 360, 28, ink);
                    ui.center(c, "遥控器管左边 · 手柄管右边", cx, 400, 28, ink);
                } else {
                    ui.center(c, (int) gameTime + " 秒，敲得越多分越高", cx, 312, 32, 0xFFFF8F00);
                    ui.center(c, "地鼠 +10 · 金地鼠 +50 还加 3 秒", cx, 360, 28, ink);
                    if (!baby) ui.center(c, "戴头盔的要敲两下", cx, 400, 28, ink);
                }
                ui.center(c, "小兔子是好朋友，别敲它！", cx, 440, 28, 0xFFEC407A);
                // 模式：◀ 一个人 / 两个人 ▶，选中的那个亮起来、轻轻弹一下
                float f = Ui.outBack(modeT);
                ui.button(c, cx - 140, 500, 220, 60, "一个人", PCOL[0], two ? 1 - f : f);
                ui.button(c, cx + 140, 500, 220, 60, "两个人", PCOL[1], two ? f : 1 - f);
                ui.button(c, cx, 590, 320, 76, "按 OK 开始", 0xFF66BB6A, 1);
                ui.hints(c, 690, "◀▶ 一个人 / 两个人", two ? "OK 敲" : "手柄按 A 一起玩", hm, hs);
            } else if (state == PAUSE) {
                ui.title(c, "暂停", cx, 280, 84, Toon.dark(accent, 0.8f));
                String sc = twoGame ? "1P " + score[0] + " 分 · 2P " + score[1] + " 分" : "得分 " + score[0];
                ui.center(c, sc + " · 还剩 " + (int) Math.ceil(timeLeft) + " 秒", cx, 370, 36, ink);
                ui.button(c, cx, 490, 320, 84, "按 OK 继续", accent, 1);
                ui.hints(c, 680, "◀ 重新开始", hm, hs, "再按 返回 退出");
            } else if (twoGame) {
                // 双人结算：谁赢都夸两个人；宝宝模式差 30 分以内算平局
                int d = score[0] - score[1], tie = baby ? 30 : 0;
                String head = Math.abs(d) <= tie ? "平局！一样棒！" : d > 0 ? "1P 赢了！" : "2P 赢了！";
                int hc = Math.abs(d) <= tie ? 0xFF66BB6A : d > 0 ? PCOL[0] : PCOL[1];
                ui.title(c, head, cx, 262, 80, hc);
                ui.label(c, "1P", cx - 150, 350, 40, Color.WHITE, Toon.dark(PCOL[0], 0.55f), Paint.Align.CENTER);
                ui.label(c, "2P", cx + 150, 350, 40, Color.WHITE, Toon.dark(PCOL[1], 0.55f), Paint.Align.CENTER);
                ui.title(c, score[0] + " 分", cx - 150, 410, 54, PCOL[0]);
                ui.title(c, score[1] + " 分", cx + 150, 410, 54, PCOL[1]);
                ui.center(c, "敲中 " + hits[0] + " 下", cx - 150, 452, 26, ink);
                ui.center(c, "敲中 " + hits[1] + " 下", cx + 150, 452, 26, ink);
                ui.center(c, "两个人都好厉害！", cx, 500, 32, 0xFFFF8F00);
                ui.button(c, cx, 575, 360, 76, "按 OK 再比一次", accent, 1);
                ui.hints(c, 680, hm, hs, "返回 换模式");
            } else {
                ui.title(c, "时间到，真棒！", cx, 270, 76, accent);
                ui.title(c, score[0] + " 分" + (newRecord ? " · 新纪录！" : ""), cx, 360, 60, 0xFFFFA000);
                int acc = swings[0] == 0 ? 0 : Math.round(hits[0] * 100f / swings[0]);
                ui.center(c, "敲中 " + hits[0] + " 下 · 命中率 " + acc + "% · 最多连击 " + bestCombo[0], cx, 430, 30, ink);
                ui.button(c, cx, 540, 360, 84, "按 OK 再玩一次", accent, 1);
                ui.hints(c, 680, hm, hs);
            }
            ui.endCard(c);
        }
    }
}
