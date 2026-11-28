package com.jack.tvpinball;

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
 * 弹珠台：竖着的台子放在屏幕中间。◀ 左挡板、▶ 右挡板（按住举起，松开放下），▼ 或 OK 按住拉弹簧、松手发射，▲ 摇一摇台子。
 * 撞弹跳柱、打弹弓、打倒三个倒靶点亮坡道，冲进坡道开多球；顶上三条小道点亮 F U N 升倍数。每局 3 个球，刚发射时有保护。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：重力更小、每个球前 30 秒一直保护、中间不时升起小柱子挡住出口、摇台子更宽容，最高分单独记。
 */
public class PinballActivity extends Activity {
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

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode)) return true;
        return super.onKeyUp(keyCode, event);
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
            if (dir != padDir) {
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);   // 挡板要知道什么时候松开
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback, Table.Listener {
        private static final float W = 1600, H = 900;
        private static final float TS = 0.86f, TX = 800 - 300 * TS, TY = 450 - 500 * TS;   // 台面 → 画布
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final String[] LETTERS = {"F", "U", "N"};
        private static final float[] RAMP = {450, 425, 500, 300, 512, 180, 452, 92, 300, 52, 150, 88, 80, 200, 54, 400, 48, 600, 48, 700};
        private static final float RAMP_TIME = 1.4f;

        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private Table table;
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final float[] rampLen = new float[RAMP.length / 2];
        private final float[] tmp = new float[2];
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, score, best, ballsLeft, mult = 1, drained, pendingMulti, bumperHits, rampShots, saves;
        private float time, cardT, shake, scorePulse, multPulse, shownScore;
        private float charge, springBack = 1, springFrom, autoLaunchT, nextBallT, overT, laneIdle;
        private boolean plungerHeld, saveArmed, rampLit, leftHeld, rightHeld;
        private float saveT, tilt, tiltLockT, postT, postAnim, postCycle;
        private final boolean[] lit = new boolean[3];
        private final float[] laneFlash = new float[3], bumperFlash = new float[3], slingFlash = new float[2], targetDrop = new float[3];
        private float targetsResetT, litDoneT, orbitFlash, rampFlash, flipFlashL, flipFlashR;
        private Shader bg, felt;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("pinball", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 1; i < rampLen.length; i++) {
                float dx = RAMP[i * 2] - RAMP[i * 2 - 2], dy = RAMP[i * 2 + 1] - RAMP[i * 2 - 1];
                rampLen[i] = rampLen[i - 1] + (float) Math.sqrt(dx * dx + dy * dy);
            }
            demoTable();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void demoTable() {
            table = new Table();
            table.listener = this;
            table.gravity = baby ? 750 : 1100;
            table.addBall(300, 200, 120, 0);
        }

        private void newGame() {
            table = new Table();
            table.listener = this;
            table.gravity = baby ? 750 : 1100;
            bits.clear(); pops.clear();
            score = 0; shownScore = 0; mult = 1; ballsLeft = 3; drained = 0; pendingMulti = 0;
            bumperHits = 0; rampShots = 0; saves = 0; newRecord = false;
            for (int i = 0; i < 3; i++) { lit[i] = false; targetDrop[i] = 0; }
            rampLit = false; targetsResetT = 0; litDoneT = 0; tilt = 0; tiltLockT = 0; overT = 0;
            postCycle = 0; postT = 0; postAnim = 0;
            charge = 0; plungerHeld = false; springBack = 1;
            state = PLAY;
            newBall();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void newBall() {
            table.addLaneBall();
            saveArmed = true;
            saveT = 0;
            laneIdle = 0;
            autoLaunchT = 0;
        }

        private void gameOver() {
            state = OVER;
            tiltLockT = 0;
            table.left.enabled = true; table.right.enabled = true;
            cardT = -0.2f;
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            releaseAll();
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void releaseAll() {
            leftHeld = rightHeld = false;
            if (table != null) { table.left.held = false; table.right.held = false; }
            plungerHeld = false; charge = 0;
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void add(int base) { score += base * mult; scorePulse = 1; }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                releaseAll();
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; demoTable(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        private static boolean isLeft(int k) {
            return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_BUTTON_L1 || k == KeyEvent.KEYCODE_BUTTON_L2;
        }

        private static boolean isRight(int k) {
            return k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_BUTTON_R1 || k == KeyEvent.KEYCODE_BUTTON_R2;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isLeft(k)) {
                    if (!leftHeld) { leftHeld = true; flip(true); }
                    return true;
                }
                if (isRight(k)) {
                    if (!rightHeld) { rightHeld = true; flip(false); }
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN || isOk(k)) {
                    if (!plungerHeld && laneBall() != null) { plungerHeld = true; charge = 0; sound(Sfx.CHARGE); }
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_BUTTON_Y || k == KeyEvent.KEYCODE_BUTTON_X) {
                    if (repeat == 0) nudge();
                    return true;
                }
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.3f)) newGame();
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
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
            }
            return false;
        }

        boolean keyUp(int k) {
            if (isLeft(k)) { leftHeld = false; if (table != null && state != TITLE) table.left.held = false; return true; }
            if (isRight(k)) { rightHeld = false; if (table != null && state != TITLE) table.right.held = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN || isOk(k)) {
                if (plungerHeld && state == PLAY) { plungerHeld = false; launch(charge); }
                return true;
            }
            return false;
        }

        private void flip(boolean leftSide) {
            Table.Flipper f = leftSide ? table.left : table.right;
            f.held = true;
            if (!f.enabled) return;
            if (leftSide) flipFlashL = 1; else flipFlashR = 1;
            sound(Sfx.FLIP);
            // 顶上的 F U N 跟着挡板挪一格（全亮的时候不动）
            if (!(lit[0] && lit[1] && lit[2]) && litDoneT <= 0) {
                boolean a = lit[0], b = lit[1], c = lit[2];
                if (leftSide) { lit[0] = b; lit[1] = c; lit[2] = a; } else { lit[0] = c; lit[1] = a; lit[2] = b; }
            }
        }

        private Table.Ball laneBall() {
            for (Table.Ball b : table.balls)
                if (b.live && !b.ride && Table.inLane(b) && b.y > 900 && Math.abs(b.vy) < 80) return b;
            return null;
        }

        private void launch(float power) {
            Table.Ball b = laneBall();
            springFrom = Math.max(0.15f, power); springBack = 0;
            charge = 0;
            if (b == null) return;
            b.vy = -(1300 + 600 * power) * (float) Math.sqrt(table.gravity / 1100f);
            b.vx = 0; b.age = 0;
            laneIdle = 0;
            sound(Sfx.LAUNCH);
            if (saveArmed) { saveT = baby ? 30 : 8; saveArmed = false; }
        }

        private void nudge() {
            if (tiltLockT > 0) return;
            tilt += 1;
            shake = 0.25f;
            sound(Sfx.NUDGE);
            for (Table.Ball b : table.balls) {
                if (!b.live || b.ride || Table.inLane(b)) continue;
                b.vx += (random.nextFloat() - 0.5f) * 180; b.vy -= 160;
            }
            float limit = baby ? 4.6f : 3.2f;
            if (tilt >= limit) {
                tiltLockT = 3; tilt = 0;
                table.left.enabled = false; table.right.enabled = false;
                sound(Sfx.TILT);
                pop(800, 300, "轻一点哦～", Color.rgb(255, 138, 128), 64);
            } else if (tilt >= limit - 1.2f) pop(800, 300, "小心别摇太厉害", Color.rgb(255, 213, 79), 44);
        }

        // ------------------------------------------------------------ 台面事件

        @Override
        public void event(int type, int id, Table.Ball b, float strength) {
            boolean play = state == PLAY;
            switch (type) {
                case Table.E_BUMPER:
                    bumperFlash[id] = 1;
                    sound(Sfx.BUMPER);
                    sparks(table.bumpers[id].x, table.bumpers[id].y, 8, Color.rgb(255, 241, 118));
                    if (play) { add(100); bumperHits++; popT(table.bumpers[id].x, table.bumpers[id].y - 40, "+" + 100 * mult, Color.rgb(255, 241, 118), 40); }
                    break;
                case Table.E_SLING:
                    slingFlash[id] = 1;
                    sound(Sfx.SLING);
                    if (play) add(30);
                    break;
                case Table.E_TARGET: {
                    Table.Seg s = table.targets[id];
                    if (!s.on) break;
                    s.on = false;
                    targetDrop[id] = 0.001f;
                    sound(Sfx.TARGET);
                    sparks(s.x1, (s.y1 + s.y2) / 2, 10, Color.rgb(255, 128, 171));
                    if (!play) { targetsResetT = 1.2f; break; }
                    add(200);
                    popT(80, (s.y1 + s.y2) / 2, "+" + 200 * mult, Color.rgb(255, 128, 171), 38);
                    if (!table.targets[0].on && !table.targets[1].on && !table.targets[2].on) {
                        add(1000);
                        rampLit = true; rampFlash = 1;
                        targetsResetT = 1.6f;
                        sound(Sfx.BONUS);
                        pop(800, 330, "坡道亮啦！冲进去开多球", Color.rgb(129, 212, 250), 46);
                    }
                    break;
                }
                case Table.E_SENSOR:
                    if (id <= Table.S_LANE2) {
                        laneFlash[id] = 1;
                        if (!lit[id]) {
                            lit[id] = true;
                            sound(Sfx.LANE);
                            if (play) add(150);
                            if (lit[0] && lit[1] && lit[2] && play) {
                                mult = Math.min(5, mult + 1);
                                multPulse = 1; litDoneT = 1.2f;
                                add(1500);
                                sound(Sfx.BONUS);
                                pop(800, 300, "F U N！倍数 ×" + mult, Color.rgb(178, 255, 89), 58);
                            } else if (lit[0] && lit[1] && lit[2]) litDoneT = 1.2f;
                        }
                    } else if (id == Table.S_ORBIT) {
                        if (b.age > 1.2f && play) {
                            add(500); orbitFlash = 1;
                            sound(Sfx.LANE);
                            popT(300, 110, "绕一圈！+" + 500 * mult, Color.rgb(255, 213, 79), 40);
                        }
                    } else if (id == Table.S_RAMP) {
                        b.ride = true; b.rideT = 0;
                        rampFlash = 1;
                        sound(Sfx.RAMP);
                        if (play) {
                            add(1000); rampShots++;
                            popT(450, 380, "坡道！+" + 1000 * mult, Color.rgb(129, 212, 250), 44);
                            if (rampLit) { rampLit = false; pendingMulti = 2; }
                        }
                    }
                    break;
                case Table.E_POST:
                    sound(Sfx.SLING);
                    sparks(table.post.x, table.post.y, 6, Color.rgb(255, 205, 210));
                    break;
                case Table.E_DRAIN:
                    drained++;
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
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; if (b.life <= 0) it.remove();
            }
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            multPulse = Math.max(0, multPulse - dt * 2.5f);
            cardT = Math.min(1, cardT + dt / 0.4f);
            springBack = Math.min(1, springBack + dt / 0.3f);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            for (int i = 0; i < 3; i++) {
                laneFlash[i] = Math.max(0, laneFlash[i] - dt * 2);
                bumperFlash[i] = Math.max(0, bumperFlash[i] - dt * 3);
                if (targetDrop[i] > 0 && targetDrop[i] < 1) targetDrop[i] = Math.min(1, targetDrop[i] + dt / 0.18f);
                else if (targetDrop[i] < 0) targetDrop[i] = Math.min(0, targetDrop[i] + dt / 0.35f);   // 负数 = 正在弹回来
            }
            for (int i = 0; i < 2; i++) slingFlash[i] = Math.max(0, slingFlash[i] - dt * 4);
            orbitFlash = Math.max(0, orbitFlash - dt * 2);
            rampFlash = Math.max(0, rampFlash - dt * 2);
            flipFlashL = Math.max(0, flipFlashL - dt * 5);
            flipFlashR = Math.max(0, flipFlashR - dt * 5);

            if (state == PAUSE) return;
            if (state == TITLE || state == OVER) { demoAuto(); }
            if (state == PLAY && plungerHeld) charge = Math.min(1, charge + dt / 1.0f);

            table.step(dt);
            for (Table.Ball b : table.balls) {   // 拖尾
                b.th = (b.th + 1) % b.tx.length;
                b.tx[b.th] = b.x; b.ty[b.th] = b.y;
            }
            updateRides(dt);
            updateTargets(dt);
            if (litDoneT > 0) { litDoneT -= dt; if (litDoneT <= 0) for (int i = 0; i < 3; i++) lit[i] = false; }

            if (state != PLAY) {
                // 演示：球掉了就再放一个
                for (Iterator<Table.Ball> it = table.balls.iterator(); it.hasNext(); ) if (!it.next().live) it.remove();
                if (table.balls.isEmpty()) table.addBall(300 + (random.nextFloat() - 0.5f) * 200, 120, (random.nextFloat() - 0.5f) * 300, 0);
                drained = 0;
                return;
            }

            // 摇台子
            tilt = Math.max(0, tilt - dt * 0.6f);
            if (tiltLockT > 0) {
                tiltLockT -= dt;
                if (tiltLockT <= 0) { table.left.enabled = true; table.right.enabled = true; }
            }
            table.left.held = leftHeld; table.right.held = rightHeld;

            // 宝宝模式：中间的小柱子一会儿升起来一会儿落下去
            if (baby) {
                postCycle += dt;
                boolean wantUp = (postCycle % 12f) < 7f;
                if (wantUp != table.post.on && (!wantUp || !ballNear(table.post.x, table.post.y, 30))) table.post.on = wantUp;
                postAnim += ((table.post.on ? 1 : 0) - postAnim) * Math.min(1, dt * 6);
            }

            // 保护时间：球在台面上才倒数
            boolean inPlay = false;
            for (Table.Ball b : table.balls) if (b.live && !Table.inLane(b)) inPlay = true;
            if (saveT > 0 && inPlay) saveT = Math.max(0, saveT - dt);

            // 卡住的球帮一把
            for (Table.Ball b : table.balls) {
                if (b.live && !b.ride && !Table.inLane(b) && b.still > 2.5f) {
                    b.vy = -380; b.vx = (random.nextBoolean() ? 1 : -1) * 120; b.still = 0;
                }
            }

            // 自动发射（被保住的球、多球）
            Table.Ball lb = laneBall();
            if (autoLaunchT > 0) {
                autoLaunchT -= dt;
                if (autoLaunchT <= 0 && lb != null) launch(0.75f);
            } else if (lb != null && !plungerHeld) laneIdle += dt;

            if (pendingMulti > 0) multiball();

            if (drained > 0) handleDrains();
            if (nextBallT > 0) {
                nextBallT -= dt;
                if (nextBallT <= 0) {
                    if (ballsLeft <= 0) gameOver();
                    else {
                        newBall();
                        pop(800, 380, ballsLeft == 1 ? "最后一个球，加油！" : "还有 " + ballsLeft + " 个球", Color.WHITE, 52);
                    }
                }
            }
        }

        private void demoAuto() {
            // 演示模式：球靠近挡板就自动拍
            boolean l = false, r = false;
            for (Table.Ball b : table.balls) {
                if (!b.live || b.ride) continue;
                if (b.y > 790 && b.y < 900 && b.vy > -50) {
                    if (b.x < 280) l = true; else if (b.x < 540) r = true;
                }
            }
            table.left.held = l; table.right.held = r;
        }

        private boolean ballNear(float x, float y, float d) {
            for (Table.Ball b : table.balls) {
                if (!b.live || b.ride) continue;
                float dx = b.x - x, dy = b.y - y;
                if (dx * dx + dy * dy < (d + Table.BALL_R) * (d + Table.BALL_R)) return true;
            }
            return false;
        }

        private void updateTargets(float dt) {
            if (targetsResetT <= 0) return;
            targetsResetT -= dt;
            if (targetsResetT > 0) return;
            if (ballNear(44, 465, 70)) { targetsResetT = 0.3f; return; }   // 球在旁边时先别弹起来
            for (int i = 0; i < 3; i++) { table.targets[i].on = true; targetDrop[i] = -1; }
            sound(Sfx.TARGET);
        }

        private void rampPoint(float f, float[] out) {
            float d = f * rampLen[rampLen.length - 1];
            int i = 1;
            while (i < rampLen.length - 1 && rampLen[i] < d) i++;
            float seg = rampLen[i] - rampLen[i - 1], u = seg <= 0 ? 0 : (d - rampLen[i - 1]) / seg;
            out[0] = RAMP[i * 2 - 2] + (RAMP[i * 2] - RAMP[i * 2 - 2]) * u;
            out[1] = RAMP[i * 2 - 1] + (RAMP[i * 2 + 1] - RAMP[i * 2 - 1]) * u;
        }

        private void updateRides(float dt) {
            for (Table.Ball b : table.balls) {
                if (!b.ride) continue;
                b.rideT += dt / RAMP_TIME;
                rampPoint(easeInOutCubic(Math.min(1, b.rideT)), tmp);
                b.x = tmp[0]; b.y = tmp[1];
                b.spin += dt * 12;
                if (b.rideT >= 1) {
                    b.ride = false;
                    b.x = 48; b.y = 700; b.vx = 0; b.vy = 320; b.sensors = 0; b.still = 0;
                }
            }
        }

        private void multiball() {
            int live = 0;
            for (Table.Ball b : table.balls) if (b.live) live++;
            int add = Math.min(pendingMulti, 3 - live);
            pendingMulti = 0;
            for (int i = 0; i < add; i++) {
                float sx = i == 0 ? -1 : 1;
                table.addBall(300 + sx * 50, 80, sx * 180, 60);
                sparks(300 + sx * 50, 80, 14, Color.rgb(129, 212, 250));
            }
            saveT = Math.max(saveT, 10);
            sound(Sfx.MULTI);
            shake = 0.3f;
            pop(800, 280, "多球！", Color.rgb(129, 212, 250), 90);
        }

        private void handleDrains() {
            int n = drained;
            drained = 0;
            for (Iterator<Table.Ball> it = table.balls.iterator(); it.hasNext(); ) if (!it.next().live) it.remove();
            int live = table.balls.size();
            if (saveT > 0) {
                // 保护中：掉下去的球送回发射道自动打出去
                if (laneBall() == null && live < 3) {
                    table.addLaneBall();
                    autoLaunchT = 0.8f;
                }
                saves++;
                sound(Sfx.SAVE);
                pop(800, 760, "保住啦！再来", Color.rgb(178, 255, 89), 54);
                return;
            }
            if (live > 0) return;   // 多球时掉一个没关系
            ballsLeft--;
            sound(Sfx.DRAIN);
            mult = Math.max(1, mult);
            if (ballsLeft <= 0) { nextBallT = 1.2f; pop(800, 400, "差一点点！", Color.WHITE, 64); }
            else { nextBallT = 1.1f; pop(800, 400, "哎呀，掉下去了", Color.WHITE, 54); }
            if (n > 1) shake = 0.2f;
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 160; i++) {
                Bit b = new Bit();
                double a = Math.PI * 2 * random.nextFloat();
                float sp = 120 + random.nextFloat() * 300;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 100;
                b.max = b.life = 0.4f + random.nextFloat() * 0.35f; b.color = color; b.star = i % 3 == 0;
                bits.add(b);
            }
        }

        private void popT(float lx, float ly, String s, int color, float size) { pop(TX + lx * TS, TY + ly * TS, s, color, size); }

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
            s = Math.min(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(40, 26, 84), Color.rgb(14, 30, 66), Shader.TileMode.CLAMP);
                felt = new LinearGradient(0, 0, 0, Table.H, Color.rgb(30, 90, 170), Color.rgb(20, 130, 150), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景小星星
            for (int i = 0; i < 40; i++) {
                float sx = (i * 397 % 1600), sy = (i * 211 % 900);
                if (sx > 520 && sx < 1080) continue;
                int a = (int) (90 + 80 * Math.sin(time * 1.5 + i));
                paint.setColor(Color.argb(a, 255, 255, 255));
                c.drawCircle(X(sx), Y(sy), (2 + i % 3) * s, paint);
            }

            c.save();
            c.translate(X(TX) + shx * s, Y(TY) + shy * s);
            c.scale(s * TS, s * TS);
            drawTable(c);
            c.restore();

            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 60 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.6f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            if (state != TITLE) drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        /** 台面：坐标是台面自己的 600×1000。 */
        private void drawTable(Canvas c) {
            // 外框阴影 + 木边
            path.reset();
            path.moveTo(-14, 1010);
            path.lineTo(-14, 230);
            rect.set(-14, 16, 614, 444);
            path.arcTo(rect, 180, 180, false);
            path.lineTo(614, 1010);
            path.close();
            paint.setColor(Color.argb(90, 0, 0, 0));
            c.save(); c.translate(10, 14); c.drawPath(path, paint); c.restore();
            paint.setColor(Color.rgb(255, 143, 0));
            c.drawPath(path, paint);
            // 台面
            path.reset();
            path.moveTo(16, 1000);
            path.lineTo(16, 230);
            rect.set(16, 26, 584, 434);
            path.arcTo(rect, 180, 180, false);
            path.lineTo(584, 1000);
            path.close();
            paint.setColor(Color.WHITE);
            paint.setShader(felt);
            c.drawPath(path, paint);
            paint.setShader(null);
            c.save();
            c.clipPath(path);
            // 台面装饰：大圆环、星星
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6);
            paint.setColor(Color.argb(40, 255, 255, 255));
            c.drawCircle(280, 560, 150, paint);
            c.drawCircle(280, 560, 110, paint);
            paint.setStyle(Paint.Style.FILL);
            text.setTextSize(90);
            text.setColor(Color.argb(45, 255, 255, 255));
            c.drawText("★", 280, 590, text);
            // 指向坡道的箭头（亮了就闪）
            float ra = rampLit ? (0.6f + 0.4f * (float) Math.sin(time * 8)) : 0.25f;
            paint.setColor(Color.argb((int) (255 * ra), 129, 212, 250));
            for (int i = 0; i < 3; i++) {
                float ay = 560 - i * 34;
                path.reset();
                path.moveTo(450, ay - 22); path.lineTo(476, ay + 4); path.lineTo(466, ay + 12); path.lineTo(450, ay - 4);
                path.lineTo(434, ay + 12); path.lineTo(424, ay + 4); path.close();
                c.drawPath(path, paint);
            }
            // 倒靶旁边的小灯
            for (int i = 0; i < 3; i++) {
                boolean down = !table.targets[i].on;
                paint.setColor(down ? Color.rgb(255, 128, 171) : Color.argb(70, 255, 255, 255));
                c.drawCircle(96, 425 + i * 40, 8, paint);
            }
            // 顶上三条道的字母
            for (int i = 0; i < 3; i++) {
                float lx = 240 + i * 60, ly = 172;
                boolean on = lit[i] || (litDoneT > 0 && ((int) (litDoneT * 10)) % 2 == 0);
                float k = 1 + 0.3f * (float) Math.sin(Math.min(1, laneFlash[i]) * Math.PI);
                paint.setColor(on ? Color.rgb(255, 213, 79) : Color.argb(60, 255, 255, 255));
                c.drawCircle(lx, ly, 20 * k, paint);
                text.setTextSize(28 * k);
                text.setColor(on ? Color.rgb(90, 50, 0) : Color.argb(140, 255, 255, 255));
                c.drawText(LETTERS[i], lx, ly + 10 * k, text);
            }
            // 绕圈的灯
            if (orbitFlash > 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(10);
                paint.setColor(Color.argb((int) (200 * orbitFlash), 255, 213, 79));
                rect.set(34, 44, 566, 416);
                c.drawArc(rect, 200, 140, false, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            // 保护罩：出口处一道发光的线
            if (state == PLAY && saveT > 0) {
                float a = saveT < 2 ? (float) (0.5 + 0.5 * Math.sin(time * 16)) : 0.75f + 0.25f * (float) Math.sin(time * 4);
                paint.setColor(Color.argb((int) (170 * a), 178, 255, 89));
                rect.set(190, 940, 370, 956);
                c.drawRoundRect(rect, 8, 8, paint);
                text.setTextSize(30);
                text.setColor(Color.argb((int) (230 * a), 255, 255, 255));
                c.drawText("保护中", 280, 990, text);
            }
            c.restore();

            // 墙
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (Table.Seg sg : table.segs) {
                if (sg.kind == Table.K_TARGET || sg.kind == Table.K_SLING) continue;
                paint.setStrokeWidth(sg.th * 2 + 2);
                paint.setColor(sg.kind == Table.K_GATE ? Color.rgb(255, 213, 79) : Color.rgb(225, 245, 254));
                c.drawLine(sg.x1, sg.y1, sg.x2, sg.y2, paint);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            // 弹弓
            for (int i = 0; i < 2; i++) {
                Table.Seg sg = table.slings[i];
                float bx = i == 0 ? 75 : 485;
                path.reset(); path.moveTo(sg.x1, sg.y1); path.lineTo(bx, 722); path.lineTo(sg.x2, sg.y2); path.close();
                paint.setColor(Color.rgb(236, 64, 122));
                c.drawPath(path, paint);
                float f = slingFlash[i];
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(10 + 6 * f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(blend(Color.rgb(255, 205, 210), Color.WHITE, f));
                // 弹弓的皮筋被弹的时候往外鼓一下
                float mx = (sg.x1 + sg.x2) / 2, my = (sg.y1 + sg.y2) / 2;
                float bulge = 10 * (float) Math.sin(f * Math.PI) * (i == 0 ? 1 : -1);
                path.reset(); path.moveTo(sg.x1, sg.y1); path.quadTo(mx + bulge, my - Math.abs(bulge) * 0.5f, sg.x2, sg.y2);
                c.drawPath(path, paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
                paint.setStyle(Paint.Style.FILL);
            }
            // 倒靶：被打中往下沉，复位时弹回来
            for (int i = 0; i < 3; i++) {
                Table.Seg sg = table.targets[i];
                float d = targetDrop[i];
                float k;
                if (d > 0) k = 1 - easeInCubic(d);
                else if (d < 0) k = easeOutBack(1 + d);
                else k = sg.on ? 1 : 0;
                if (!sg.on && d >= 1) k = 0;
                if (k <= 0.01f) continue;
                float cy = (sg.y1 + sg.y2) / 2;
                c.save();
                c.scale(k, 1, 40, cy);
                paint.setColor(Color.rgb(255, 128, 171));
                rect.set(36, sg.y1 - 3, 54, sg.y2 + 3);
                c.drawRoundRect(rect, 5, 5, paint);
                paint.setColor(Color.rgb(255, 205, 220));
                rect.set(46, sg.y1, 51, sg.y2);
                c.drawRoundRect(rect, 3, 3, paint);
                c.restore();
            }
            // 弹跳柱
            for (int i = 0; i < 3; i++) {
                Table.Circle b = table.bumpers[i];
                float f = bumperFlash[i];
                if (f > 0) {   // 一圈扩散的光
                    float e = easeOutCubic(1 - f);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6);
                    paint.setColor(Color.argb((int) (200 * f), 255, 241, 118));
                    c.drawCircle(b.x, b.y, b.r + 6 + 34 * e, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                // 挤压回弹：被撞时先压扁再弹回
                float sq = (float) Math.sin(f * Math.PI * 2.5f) * f * 0.22f;
                c.save();
                c.scale(1 + sq, 1 - sq, b.x, b.y);
                paint.setColor(Color.argb(80, 0, 0, 0));
                c.drawCircle(b.x + 4, b.y + 6, b.r + 4, paint);
                int[] cols = {Color.rgb(255, 112, 67), Color.rgb(171, 71, 188), Color.rgb(38, 166, 154)};
                paint.setColor(cols[i]);
                c.drawCircle(b.x, b.y, b.r + 4, paint);
                paint.setColor(blend(Color.rgb(255, 236, 179), Color.WHITE, f));
                c.drawCircle(b.x, b.y, b.r - 6, paint);
                text.setTextSize(28);
                text.setColor(cols[i]);
                c.drawText("★", b.x, b.y + 10, text);
                c.restore();
            }
            // 宝宝挡柱
            if (baby && postAnim > 0.02f) {
                float k = easeOutBack(Math.min(1, postAnim));
                paint.setColor(Color.argb((int) (90 * postAnim), 255, 205, 210));
                c.drawCircle(table.post.x, table.post.y, (table.post.r + 10) * k, paint);
                paint.setColor(Color.rgb(255, 128, 171));
                c.drawCircle(table.post.x, table.post.y, table.post.r * k, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(table.post.x - 3, table.post.y - 3, 3.5f * k, paint);
            }
            // 发射道的弹簧
            float pull;
            if (plungerHeld) pull = easeOutCubic(charge);
            else pull = springFrom * (1 - easeOutBack(springBack));
            pull = Math.max(-0.15f, pull);
            float top = Table.PLUNGER_Y + 4 + pull * 30;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4);
            paint.setColor(Color.rgb(176, 190, 197));
            path.reset();
            path.moveTo(560, top + 8);
            int coils = 6;
            for (int i = 1; i <= coils; i++) path.lineTo(i % 2 == 0 ? 550 : 570, top + 8 + (996 - top - 8) * i / coils);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(blend(Color.rgb(255, 213, 79), Color.rgb(255, 82, 82), plungerHeld ? charge : 0));
            rect.set(544, top - 3, 576, top + 9);
            c.drawRoundRect(rect, 4, 4, paint);
            // 等发射时的提示箭头
            if (state == PLAY && laneBall() != null && !plungerHeld && laneIdle > 2.5f && autoLaunchT <= 0) {
                float bob = (float) Math.abs(Math.sin(time * 4)) * 14;
                text.setTextSize(34);
                text.setColor(Color.rgb(255, 213, 79));
                c.drawText("▼", 560, 860 + bob, text);
            }
            // 挡板
            drawFlipper(c, table.left, flipFlashL);
            drawFlipper(c, table.right, flipFlashR);
            // 球（坡道上的稍后画在坡道上面）
            for (Table.Ball b : table.balls) if (b.live && !b.ride) drawBall(c, b);
            // 坡道：半透明的高架轨道
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            path.reset();
            path.moveTo(RAMP[0], RAMP[1]);
            for (int i = 2; i < RAMP.length; i += 2) path.lineTo(RAMP[i], RAMP[i + 1]);
            paint.setStrokeWidth(40);
            paint.setColor(Color.argb((int) (60 + 80 * rampFlash), 179, 229, 252));
            c.drawPath(path, paint);
            paint.setStrokeWidth(4);
            paint.setColor(Color.argb((int) (120 + 100 * rampFlash), 255, 255, 255));
            c.drawPath(path, paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStrokeJoin(Paint.Join.MITER);
            paint.setStyle(Paint.Style.FILL);
            if (rampLit) {
                text.setTextSize(26);
                text.setColor(Color.argb((int) (180 + 75 * Math.sin(time * 8)), 255, 255, 255));
                c.drawText("多球", 450, 488, text);
            }
            for (Table.Ball b : table.balls) if (b.live && b.ride) drawBall(c, b);
            // 火花
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(24);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", b.x, b.y + 8, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(b.x, b.y, 5, paint);
                }
            }
            if (tiltLockT > 0) {
                text.setTextSize(64);
                text.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 10)), 255, 138, 128));
                c.drawText("挡板休息一下", 280, 640, text);
            }
        }

        private void drawFlipper(Canvas c, Table.Flipper f, float flash) {
            float tx = f.tipX(), ty = f.tipY();
            float dx = tx - f.px, dy = ty - f.py, l = (float) Math.sqrt(dx * dx + dy * dy);
            float nx = -dy / l, ny = dx / l;
            path.reset();
            path.moveTo(f.px + nx * f.rb, f.py + ny * f.rb);
            path.lineTo(tx + nx * f.rt, ty + ny * f.rt);
            path.lineTo(tx - nx * f.rt, ty - ny * f.rt);
            path.lineTo(f.px - nx * f.rb, f.py - ny * f.rb);
            path.close();
            paint.setColor(Color.argb(70, 0, 0, 0));
            c.save(); c.translate(4, 6); c.drawPath(path, paint); c.drawCircle(f.px, f.py, f.rb, paint); c.restore();
            int col = f.enabled ? blend(Color.rgb(255, 238, 88), Color.WHITE, flash) : Color.rgb(158, 158, 158);
            paint.setColor(col);
            c.drawPath(path, paint);
            c.drawCircle(f.px, f.py, f.rb, paint);
            c.drawCircle(tx, ty, f.rt, paint);
            paint.setColor(Color.rgb(255, 143, 0));
            c.drawCircle(f.px, f.py, 5, paint);
        }

        private void drawBall(Canvas c, Table.Ball b) {
            float r = Table.BALL_R;
            // 拖尾：越旧越淡越小
            for (int i = 1; i < b.tx.length; i++) {
                int idx = (b.th - i + b.tx.length * 2) % b.tx.length;
                float k = 1 - i / (float) b.tx.length;
                paint.setColor(Color.argb((int) (60 * k), 224, 247, 250));
                c.drawCircle(b.tx[idx], b.ty[idx], r * (0.4f + 0.5f * k), paint);
            }
            float lift = b.ride ? 1.15f : 1;   // 在坡道上看起来离得近一点
            paint.setColor(Color.argb(80, 0, 0, 0));
            c.drawCircle(b.x + 4, b.y + 5, r * lift, paint);
            paint.setColor(Color.rgb(207, 216, 220));
            c.drawCircle(b.x, b.y, r * lift, paint);
            paint.setColor(Color.rgb(236, 239, 241));
            c.drawCircle(b.x - 2, b.y - 2, r * lift * 0.75f, paint);
            // 转动的小点让人看出球在滚
            float sx = (float) Math.cos(b.spin) * r * 0.5f, sy = (float) Math.sin(b.spin) * r * 0.3f;
            paint.setColor(Color.rgb(144, 164, 174));
            c.drawCircle(b.x + sx, b.y + sy, 2.5f, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(b.x - r * 0.35f, b.y - r * 0.4f, r * 0.28f, paint);
        }

        private static int blend(int a, int b, float t) {
            t = Math.max(0, Math.min(1, t));
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private void pill(Canvas c, float x, float cy, String str, float size, int fg, float k, float pw) {
            text.setTextSize(size);
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, x + pw / 2, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(x, cy - ph / 2, x + pw, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变化时不晃
            c.drawText(str, x + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c) {
            float size = 34 * s, x = X(60);
            String sc = "得分 " + Math.round(shownScore), bs = "最高 " + best, ms = "倍数 ×" + mult;
            float wid = Math.max(pw("得分 8888888", size), pw(sc, size));
            pill(c, x, Y(70), sc, size, Color.WHITE, 1 + 0.06f * (float) Math.sin(scorePulse * Math.PI), wid);
            pill(c, x, Y(140), bs, size, Color.rgb(255, 213, 79), 1, wid);
            pill(c, x, Y(210), ms, size, Color.rgb(178, 255, 89), 1 + 0.08f * (float) Math.sin(multPulse * Math.PI), pw("倍数 ×8", size));
            // 剩下的球
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(Color.WHITE);
            c.drawText("球", x + size * 0.2f, Y(292), text);
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 3; i++) {
                float bx = X(150 + i * 54), by = Y(280);
                boolean has = i < ballsLeft;
                paint.setColor(has ? Color.rgb(207, 216, 220) : Color.argb(60, 255, 255, 255));
                c.drawCircle(bx, by, 18 * s, paint);
                if (has) { paint.setColor(Color.WHITE); c.drawCircle(bx - 5 * s, by - 6 * s, 5 * s, paint); }
            }
            // F U N 大字
            for (int i = 0; i < 3; i++) {
                float lx = X(120 + i * 110), ly = Y(420);
                boolean on = lit[i] || (litDoneT > 0 && ((int) (litDoneT * 10)) % 2 == 0);
                float k = 1 + 0.15f * (float) Math.sin(Math.min(1, laneFlash[i]) * Math.PI);
                paint.setColor(on ? Color.rgb(255, 213, 79) : Color.argb(50, 255, 255, 255));
                c.drawCircle(lx, ly, 44 * s * k, paint);
                text.setTextSize(56 * s * k);
                text.setColor(on ? Color.rgb(90, 50, 0) : Color.argb(120, 255, 255, 255));
                c.drawText(LETTERS[i], lx, ly + 20 * s * k, text);
            }
            if (saveT > 0) pill(c, x, Y(530), "🛡 保护 " + (int) Math.ceil(saveT) + " 秒", size, Color.rgb(178, 255, 89), 1, pw("🛡 保护 88 秒", size));
            if (rampLit) pill(c, x, Y(600), "坡道 → 多球", size, Color.rgb(129, 212, 250), 1 + 0.05f * (float) Math.sin(time * 6), pw("坡道 → 多球", size));
            if (baby) pill(c, x, Y(820), "👶 宝宝模式", size, Color.rgb(255, 205, 210), 1, pw("👶 宝宝模式", size));
            // 右边：按键示意
            float rx = X(1130), ks = 30 * s;
            drawKey(c, rx, Y(120), "◀", leftHeld, ks); drawKey(c, rx + 70 * s, Y(120), "▶", rightHeld, ks);
            label(c, rx + 130 * s, Y(132), "挡板", ks);
            drawKey(c, rx, Y(210), "▼", plungerHeld, ks);
            label(c, rx + 60 * s, Y(222), "按住拉弹簧", ks);
            if (plungerHeld || charge > 0) {   // 力量条
                paint.setColor(Color.argb(80, 0, 0, 0));
                rect.set(rx + 60 * s, Y(244), rx + 360 * s, Y(262));
                c.drawRoundRect(rect, 9 * s, 9 * s, paint);
                paint.setColor(blend(Color.rgb(255, 213, 79), Color.rgb(255, 82, 82), charge));
                rect.set(rx + 60 * s, Y(244), rx + (60 + 300 * easeOutCubic(charge)) * s, Y(262));
                c.drawRoundRect(rect, 9 * s, 9 * s, paint);
            }
            drawKey(c, rx, Y(310), "▲", tilt > 0.6f, ks);
            label(c, rx + 60 * s, Y(322), "摇一摇", ks);
            // 摇晃计
            float tl = baby ? 4.6f : 3.2f;
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(rx + 200 * s, Y(304), rx + 360 * s, Y(320));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            paint.setColor(tilt / tl > 0.6f ? Color.rgb(255, 138, 128) : Color.rgb(178, 255, 89));
            rect.set(rx + 200 * s, Y(304), rx + (200 + 160 * Math.min(1, tilt / tl)) * s, Y(320));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
        }

        private void drawKey(Canvas c, float x, float cy, String k, boolean down, float size) {
            float r = size * 0.95f, dy = down ? 3 * s : 0;
            paint.setColor(Color.argb(110, 0, 0, 0));
            c.drawCircle(x + r, cy + 4 * s, r, paint);
            paint.setColor(down ? Color.rgb(255, 213, 79) : Color.rgb(236, 239, 241));
            c.drawCircle(x + r, cy + dy, r, paint);
            text.setTextSize(size * 0.9f);
            text.setColor(Color.rgb(55, 71, 79));
            c.drawText(k, x + r, cy + dy + size * 0.32f, text);
        }

        private void label(Canvas c, float x, float y, String str, float size) {
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(Color.argb(230, 255, 255, 255));
            c.drawText(str, x, y, text);
            text.setTextAlign(Paint.Align.CENTER);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.56f, ch = h * 0.6f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 34, 30, 70));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(255, 213, 79);
            if (state == TITLE) {
                title = "弹珠台"; sub = "◀ ▶ 拍挡板，别让球掉下去";
                l1 = "▼ 或 OK 按住拉弹簧，松手发射 · ▲ 摇一摇台子";
                l2 = baby ? "撞星星柱子、点亮 F U N！中间有小柱子帮你挡球" : "撞星星柱子、点亮 F U N、打倒粉色靶子再冲坡道开多球！";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "得分 " + score + " · 还有 " + ballsLeft + " 个球";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "玩得真棒！"; tc = Color.WHITE; sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "撞柱子 " + bumperHits + " 次 · 冲坡道 " + rampShots + " 次 · 倍数 ×" + mult;
                hint = "按 OK 再玩一次";
            }
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(129, 212, 250));
            text.setTextSize(h * (state == OVER ? 0.06f : 0.042f));
            c.drawText(sub, cx, y + ch * 0.35f, text);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.48f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.57f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.7f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
