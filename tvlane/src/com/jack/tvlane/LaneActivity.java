package com.jack.tvlane;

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
 * 三道快跑：三条道的无尽奔跑，透视路面全用 Canvas 画。
 * ◀ ▶ 换道（缓动滑过去），▲ 或 OK 跳，▼ 滑铲（空中按 ▼ 快速落地）。
 * 矮栅栏跳过去，高横杆滑过去，小矿车只能换道躲开。金币 +10；磁铁吸金币、泡泡护盾挡一次、双倍得分。越跑越快。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：跑得慢、障碍少（每排最多一个）、3 颗心，最高分单独记。
 */
public class LaneActivity extends Activity {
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
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Tune.key(event)) return true;   // 调参面板：菜单键开关，打开时按键都给它
        return super.dispatchKeyEvent(event);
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
        if (Tune.isOpen()) return true;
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
        private static final float HOR = 300, BASE = 805, CAM = 5, LW = 330, ZFAR = 80;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int BARRIER = 0, BAR = 1, CART = 2, COIN = 3, MAGNET = 4, SHIELD = 5, DOUBLE = 6;
        private static final float GRAV = 3800, JUMP_V = 1280, SLIDE_T = 0.62f, LANE_T = 0.19f;

        static final class Thing { int kind, lane; float z, len, h, hitT, lx; boolean hit, mag; }
        static final class Side { float z, side, off; int kind; }

        private final ArrayList<Thing> things = new ArrayList<>();
        private final ArrayList<Thing> thingPool = new ArrayList<>();
        private final Ui ui = new Ui();
        private final Toon runner = new Toon();
        private final Side[] sides = new Side[18];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";
        private final float startSpeed = baby ? 10.5f : 15.5f, maxSpeed = baby ? 17 : 34;
        private int maxLives = tunedLives();   // 先把所有参数登记一遍，面板一打开就列全
        private int tunedLives() { tuneAll(); return Math.max(1, (baby ? 3 : 1) + tuneLives()); }
        // ---- 调参面板（家长菜单键打开）：在原数值上乘倍数，宝宝模式的放宽照样生效 ----
        private static float tuneSpeed() { return Tune.f("speed", "跑步速度", 1f, 0.5f, 1.6f, 0.1f); }
        private static float tuneAccel() { return Tune.f("accel", "越跑越快", 1f, 0f, 2f, 0.1f); }
        private static float tuneGap() { return Tune.f("gap", "障碍间隔", 1f, 0.7f, 2f, 0.1f); }
        private static int tuneLives() { return Tune.i("lives", "命数加减", 0, -2, 5); }
        private static void tuneAll() { tuneSpeed(); tuneAccel(); tuneGap(); tuneLives(); }

        private int state = TITLE, best, coins, lives, coinTone;
        private float time, cardT, shake, scorePulse, coinPulse, lifePulse, shownScore;
        private float speed, dist, scoreF, spawnZ, dieT;
        // 玩家
        private int lane;
        private float lanePos, laneFrom, laneT = 1, jumpY, vy, slideT, invT, runPh, jumpBuf, stumble;
        private boolean dropSlide;
        private float magT, shieldT, dblT, shieldPop;
        private Shader sky, grass;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("lane", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < sides.length; i++) {
                Side sd = new Side();
                sd.z = (i / 2) * (ZFAR / (sides.length / 2f));
                sd.side = i % 2 == 0 ? -1 : 1;
                sd.off = 2.3f + random.nextFloat() * 1.4f;
                sd.kind = random.nextInt(3);
                sides[i] = sd;
            }
            // 主角：红帽子、蓝衣服的小朋友
            runner.hat = Toon.HAT_CAP; runner.hatColor = 0xFFE53935; runner.hair = 0xFF5D4037;
            runner.shirt = 0xFF1E88E5; runner.pants = 0xFF37474F; runner.shoes = 0xFFFFFFFF;
            runner.shorts = true; runner.shadow = false; runner.lookFront = true;
            runner.rebuild();
            runner.pose = Toon.RUN;
            speed = 8;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            for (Thing t : things) thingPool.add(t);
            things.clear(); ui.fx.clear();
            tuneAll();
            maxLives = tunedLives();
            coins = 0; lives = maxLives; scoreF = 0; shownScore = 0; dist = 0;
            speed = startSpeed; spawnZ = 34;
            lane = 0; lanePos = 0; laneFrom = 0; laneT = 1; jumpY = 0; vy = 0; slideT = 0; invT = 0; stumble = 0; jumpBuf = 0; dropSlide = false;
            magT = shieldT = dblT = 0; dieT = 0; newRecord = false;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private int score() { return (int) scoreF; }

        private void gameOver() {
            state = OVER; cardT = -0.06f;
            int sc = score();
            if (sc > best) { best = sc; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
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
            if (state == OVER) {
                state = TITLE; cardT = 0;
                for (Thing t : things) thingPool.add(t);
                things.clear();
                lane = 0; laneFrom = lanePos; laneT = 0;
                return false;
            }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (dieT > 0) return true;
                if (repeat > 0) return true;   // 换道、跳、滑都是单次动作，忽略连发
                if (isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP) { jump(); return true; }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: moveLane(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: moveLane(1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: slide(); return true;
                }
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.13f)) newGame();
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

        private void moveLane(int d) {
            int to = Math.max(-1, Math.min(1, lane + d));
            if (to == lane) { stumble = 0.25f; sound(Sfx.BUMP); return; }   // 已经在最边上：轻轻晃一下
            lane = to; laneFrom = lanePos; laneT = 0;
            runner.face = d;
            sound(Sfx.SWOOSH);
        }

        private void jump() {
            if (jumpY <= 0.01f) {
                vy = JUMP_V; jumpY = 0.01f; slideT = 0;
                runner.jump(1);
                sound(Sfx.JUMP);
            } else jumpBuf = 0.18f;   // 快落地时按的跳，落地后马上起跳
        }

        private void slide() {
            if (jumpY > 0.01f) { vy = -2000; dropSlide = true; return; }   // 空中：快速落地再滑
            if (slideT <= 0) sound(Sfx.SLIDE);
            slideT = SLIDE_T;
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
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时游戏暂停
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(5, cardT + dt);
            ui.fx.update(dt);
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            coinPulse = Math.max(0, coinPulse - dt * 4);
            lifePulse = Math.max(0, lifePulse - dt * 2.5f);
            shieldPop = Math.max(0, shieldPop - dt * 2.5f);
            shownScore += (score() - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score() - shownScore) < 0.5f) shownScore = score();
            if (state != PAUSE) updateRunnerPose();
            runner.update(dt);
            if (state == PAUSE) return;

            float runSpeed = state == PLAY ? speed * tuneSpeed() : (state == TITLE ? 9 : 0);
            if (state == OVER) runSpeed = 0;
            if (dieT > 0) {   // 撞到之后先停一下再出结算卡片
                dieT -= dt;
                runSpeed = 0;
                stumble = Math.max(0, stumble - dt);
                if (dieT <= 0) gameOver();
            }
            runPh += dt * (6 + runSpeed * 0.35f);
            for (Side sd : sides) {
                sd.z -= runSpeed * dt;
                if (sd.z < -3) { sd.z += ZFAR + 0; sd.off = 2.3f + random.nextFloat() * 1.4f; sd.kind = random.nextInt(3); }
            }
            dist += runSpeed * dt;
            stepPlayer(dt);
            if (state != PLAY || dieT > 0) return;

            speed = Math.min(maxSpeed, speed + dt * (baby ? 0.08f : 0.22f) * tuneAccel());
            if (music != null && musicOn) music.setSpeed(1 + 0.12f * (speed - startSpeed) / (maxSpeed - startSpeed));
            float mult = dblT > 0 ? 2 : 1;
            scoreF += runSpeed * dt * 0.5f * mult;
            magT = Math.max(0, magT - dt);
            dblT = Math.max(0, dblT - dt);
            if (shieldT > 0) { shieldT -= dt; if (shieldT <= 0) { shieldT = 0; shieldPop = 1; } }
            invT = Math.max(0, invT - dt);

            // 生成新的一排
            spawnZ -= runSpeed * dt;
            while (spawnZ < ZFAR) {
                spawnRow(spawnZ);
                float gapT = baby ? Math.max(1.5f, 2.1f - dist * 0.0004f) : Math.max(0.62f, 1.15f - dist * 0.00018f);
                spawnZ += Math.max(8.5f, speed * tuneSpeed() * gapT) * tuneGap();   // 按实际跑速算，间隔的「秒数」不随速度倍数变
            }
            // 移动、碰撞
            for (int i = things.size() - 1; i >= 0; i--) {
                Thing t = things.get(i);
                t.z -= runSpeed * dt;
                if (t.hit) { t.hitT += dt; if (t.hitT > 0.8f) { things.remove(i); thingPool.add(t); } continue; }
                if (t.kind == COIN && magT > 0 && t.z < 16 && t.z > -0.5f) t.mag = true;
                if (t.mag) {   // 磁铁：金币飞向玩家
                    t.lx += (lanePos - t.lx) * Math.min(1, dt * 10);
                    t.z += (0 - t.z) * Math.min(1, dt * 8);
                    t.h += (jumpY + 40 - t.h) * Math.min(1, dt * 8);
                }
                if (t.z + t.len < -2.5f) { things.remove(i); thingPool.add(t); continue; }
                collide(t);
                if (dieT > 0) return;
            }
        }

        private void stepPlayer(float dt) {
            if (laneT < 1) {
                laneT = Math.min(1, laneT + dt / LANE_T);
                lanePos = laneFrom + (lane - laneFrom) * easeInOutCubic(laneT);
            } else lanePos = lane;
            if (jumpY > 0) {
                vy -= GRAV * dt;
                jumpY += vy * dt;
                if (jumpY <= 0) {
                    jumpY = 0; vy = 0;
                    runner.land(1);
                    if (state == PLAY) sound(Sfx.LAND);
                    if (dropSlide) { dropSlide = false; slideT = SLIDE_T; sound(Sfx.SLIDE); }
                    if (jumpBuf > 0) { jumpBuf = 0; jump(); }
                }
            }
            jumpBuf = Math.max(0, jumpBuf - dt);
            slideT = Math.max(0, slideT - dt);
            if (dieT <= 0) stumble = Math.max(0, stumble - dt);
        }

        private void collide(Thing t) {
            float zl = t.z, zh = t.z + Math.max(0.5f, t.len);
            if (zh < -0.4f || zl > 0.4f) return;
            float lx = t.kind == COIN ? t.lx : t.lane;
            if (Math.abs(lanePos - lx) > (t.kind >= COIN ? 0.55f : 0.42f)) return;
            switch (t.kind) {
                case COIN:
                    if (Math.abs(jumpY + 60 - (t.h + 60)) > 150 && !t.mag) return;
                    t.hit = true; t.hitT = 0.8f;
                    coins++; coinPulse = 1;
                    scoreF += 10 * (dblT > 0 ? 2 : 1); scorePulse = 1;
                    sparkle(px(lanePos, 0), BASE - jumpY - 120, Color.rgb(255, 213, 79), 6);
                    coinTone = (coinTone + 1) % 4;
                    sound(coinTone % 2 == 0 ? Sfx.COIN : Sfx.COIN2);
                    return;
                case MAGNET: case SHIELD: case DOUBLE:
                    if (Math.abs(jumpY - t.h) > 170) return;
                    t.hit = true; t.hitT = 0.8f;
                    float dur = baby ? 14 : 9;
                    String msg;
                    int col;
                    if (t.kind == MAGNET) { magT = dur; msg = "磁铁！"; col = Color.rgb(239, 83, 80); }
                    else if (t.kind == SHIELD) { shieldT = dur + 3; msg = "泡泡护盾！"; col = Color.rgb(129, 212, 250); }
                    else { dblT = dur; msg = "双倍得分！"; col = Color.rgb(255, 213, 79); }
                    pop(px(lanePos, 0), BASE - jumpY - 280, msg, col, 60);
                    sparkle(px(lanePos, 0), BASE - jumpY - 140, col, 16);
                    sound(Sfx.POWER);
                    return;
            }
            // 障碍
            boolean clear;
            if (t.kind == BARRIER) clear = jumpY > 75;
            else if (t.kind == BAR) clear = slideT > 0;
            else clear = false;
            if (clear || invT > 0) return;
            t.hit = true; t.hitT = 0;
            float hx = px(lanePos, 0), hy = BASE - 120;
            sparkle(hx, hy, Color.rgb(255, 241, 118), 12);
            if (shieldT > 0) {
                shieldT = 0; shieldPop = 1; invT = 1.0f;
                pop(hx, hy - 180, "护盾挡住啦！", Color.rgb(129, 212, 250), 54);
                shake = 0.2f;
                sound(Sfx.POPSHIELD);
                return;
            }
            lives--; lifePulse = 1; shake = 0.35f; stumble = 0.6f;
            runner.hurt();
            if (lives > 0) {
                invT = 2.0f;
                pop(hx, hy - 180, "哎呀，小心！", Color.rgb(255, 112, 67), 54);
                sound(Sfx.BUMP);
            } else {
                dieT = 0.9f;
                sound(Sfx.CRASH);
            }
        }

        private void spawnRow(float z) {
            float d = dist + z;
            int obstacles;
            if (baby) obstacles = random.nextFloat() < 0.75f ? 1 : 0;
            else obstacles = random.nextFloat() < Math.min(0.55f, 0.1f + d * 0.0004f) ? 2 : 1;
            boolean[] used = new boolean[3];
            int barrierLane = -9;
            for (int i = 0; i < obstacles; i++) {
                int ln;
                do { ln = random.nextInt(3); } while (used[ln]);
                used[ln] = true;
                float r = random.nextFloat();
                int kind;
                boolean bars = d > (baby ? 250 : 200);
                if (r < 0.45f) kind = BARRIER;
                else if (r < 0.7f && bars) kind = BAR;
                else kind = CART;
                Thing t = add(kind, ln - 1, z);
                if (kind == CART) t.len = 4.5f;
                if (kind == BARRIER) barrierLane = ln - 1;
            }
            // 金币：一个空道上一串，或者在栅栏上面画一道弧
            if (barrierLane > -9 && random.nextFloat() < 0.5f) {
                for (int i = 0; i < 6; i++) {
                    float f = i / 5f;
                    Thing c = add(COIN, barrierLane, z - 3.6f + f * 7.2f);
                    c.h = 230 * 4 * f * (1 - f);
                }
            } else if (random.nextFloat() < 0.8f) {
                int ln = -1;
                for (int tries = 0; tries < 6; tries++) { int k = random.nextInt(3); if (!used[k]) { ln = k; break; } }
                if (ln >= 0) {
                    int n = 3 + random.nextInt(2);   // 不会伸进前后两排的矿车里
                    for (int i = 0; i < n; i++) add(COIN, ln - 1, z + 1 + i * 1.6f);
                    used[ln] = true;
                }
            }
            // 道具
            if (random.nextFloat() < (baby ? 0.12f : 0.07f) && d > 60) {
                for (int k = 0; k < 3; k++) if (!used[k]) {
                    int kind = MAGNET + random.nextInt(3);
                    Thing p = add(kind, k - 1, z + 3);
                    p.h = 20;
                    break;
                }
            }
        }

        private Thing add(int kind, int ln, float z) {
            Thing t = thingPool.isEmpty() ? new Thing() : thingPool.remove(thingPool.size() - 1);
            t.kind = kind; t.lane = ln; t.lx = ln; t.z = z; t.len = 0; t.h = 0; t.hit = false; t.hitT = 0; t.mag = false;
            // 按 z 从近到远插入，画的时候倒着画
            int i = things.size();
            while (i > 0 && things.get(i - 1).z > z) i--;
            things.add(i, t);
            return t;
        }

        private void sparkle(float x, float y, int color, int n) {
            ui.fx.burst(x, y, color, n, n > 3 ? Ui.Fx.STAR : Ui.Fx.DOT);
        }

        private void pop(float x, float y, String s, int color, float size) { ui.fx.text(x, y, s, color, size); }

        /** 按游戏状态给主角摆动作。 */
        private void updateRunnerPose() {
            int p;
            if (dieT > 0) p = Toon.HURT;
            else if (state == OVER) p = Toon.SAD;
            else if (jumpY > 0.01f) p = vy > 0 ? Toon.JUMP : Toon.FALL;
            else if (slideT > 0) p = Toon.SIT;
            else if (stumble > 0.3f) p = Toon.HURT;
            else p = Toon.RUN;
            runner.pose = p;
            runner.walkSpeed = (state == PLAY ? speed * tuneSpeed() : 9) / 12f;
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 透视

        private static float sc(float z) { return CAM / (Math.max(-CAM + 0.3f, z) + CAM); }
        private static float py(float z) { return HOR + (BASE - HOR) * sc(z); }
        private static float px(float lx, float z) { return W / 2 + lx * LW * sc(z); }

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private void quad(Canvas c, float lx0, float lx1, float z0, float z1, int color) {
            paint.setColor(color);
            path.reset();
            path.moveTo(X(px(lx0, z0)), Y(py(z0)));
            path.lineTo(X(px(lx1, z0)), Y(py(z0)));
            path.lineTo(X(px(lx1, z1)), Y(py(z1)));
            path.lineTo(X(px(lx0, z1)), Y(py(z1)));
            path.close();
            c.drawPath(path, paint);
        }

        // ------------------------------------------------------------ 绘制

        private float bs = 1, box, boy;

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            bs = Math.max(w / W, h / H);
            box = (w - W * bs) / 2; boy = (h - H * bs) / 2;
            s = bs; ox = box; oy = boy;
            ui.frame(bs, box, boy, w, h);   // 界面不跟着画面抖
            shaderH = -1;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0;
            s = bs; ox = box + shx; oy = boy + shy;
            if (shaderH != h) {
                sky = new LinearGradient(0, Y(0), 0, Y(HOR), Color.rgb(100, 181, 246), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                grass = new LinearGradient(0, Y(HOR), 0, Y(H), Color.rgb(174, 213, 129), Color.rgb(104, 159, 56), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(HOR + 2), paint);
            paint.setShader(null);
            // 太阳和云
            paint.setColor(Color.argb(90, 255, 241, 118));
            c.drawCircle(X(1270), Y(120), 90 * s, paint);
            paint.setColor(Color.rgb(255, 238, 88));
            c.drawCircle(X(1270), Y(120), 62 * s, paint);
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 470 + time * (10 + i * 4)) % 2000) - 200, cy = 70 + (i % 2) * 70;
                ui.cloud(c, cx + 36 + shx / s, cy + shy / s, 150, 235);
            }
            // 远山
            paint.setColor(Color.rgb(129, 199, 132));
            path.reset();
            path.moveTo(X(0), Y(HOR + 2));
            for (float x = 0; x <= W; x += 25) path.lineTo(X(x), Y(HOR - 40 - 36 * (float) Math.abs(Math.sin(x / 210)) - 20 * (float) Math.sin(x / 90)));
            path.lineTo(X(W), Y(HOR + 2)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(grass);
            c.drawRect(0, Y(HOR), w, h, paint);
            paint.setShader(null);

            drawRoad(c);
            // 路边的树和花：远的先画
            for (int pass = 0; pass < 2; pass++)
                for (int i = 0; i < sides.length; i++) {
                    Side sd = sides[i];
                    if ((sd.z > 25) == (pass == 0)) drawSide(c, sd);
                }
            // 东西：远的先画；玩家夹在中间
            for (int i = things.size() - 1; i >= 0; i--) { Thing t = things.get(i); if (t.z > 0.05f) drawThing(c, t); }
            drawRunner(c);
            for (int i = things.size() - 1; i >= 0; i--) { Thing t = things.get(i); if (t.z <= 0.05f) drawThing(c, t); }
            // 速度线
            if (state == PLAY && speed > startSpeed + 6) {
                float k = Math.min(1, (speed - startSpeed - 6) / 10);
                paint.setStrokeWidth(4 * s);
                for (int i = 0; i < 8; i++) {
                    float ph = (time * 2.2f + i * 0.37f) % 1;
                    float side = i % 2 == 0 ? -1 : 1;
                    float x0 = W / 2 + side * (520 + i * 30) * (0.6f + ph), y0 = 470 + (i * 53 % 300) * (0.5f + ph);
                    paint.setColor(Color.argb((int) (90 * k * (1 - ph)), 255, 255, 255));
                    c.drawLine(X(x0), Y(y0), X(x0 + side * 120 * ph), Y(y0 + 60 * ph), paint);
                }
            }
            ui.fx.draw(c);
            drawHud(c);
            if ((state == TITLE || state == PAUSE || state == OVER) && cardT > 0) drawCard(c);
            Tune.draw(c, w, h);
        }

        private void drawRoad(Canvas c) {
            // 整条路
            quad(c, -1.75f, 1.75f, -2.5f, ZFAR, Color.rgb(176, 160, 140));
            // 一段一段的深浅色带 + 两边红白路肩，跟着跑动往后退
            int b0 = (int) Math.floor((dist - 2.5f) / 2.5f), b1 = (int) Math.floor((dist + ZFAR) / 2.5f);
            for (int b = b1; b >= b0; b--) {
                float z0 = b * 2.5f - dist, z1 = z0 + 2.5f;
                z0 = Math.max(-2.5f, z0); z1 = Math.min(ZFAR, z1);
                if (z1 <= z0) continue;
                boolean odd = (b & 1) == 1;
                quad(c, -1.5f, 1.5f, z0, z1, odd ? Color.rgb(161, 136, 127) : Color.rgb(170, 146, 136));
                int curb = odd ? Color.rgb(239, 83, 80) : Color.WHITE;
                quad(c, -1.75f, -1.5f, z0, z1, curb);
                quad(c, 1.5f, 1.75f, z0, z1, curb);
                if (!odd) {   // 车道虚线
                    float zm = z0 + 1.4f;
                    if (zm > z0) {
                        quad(c, -0.53f, -0.47f, z0, Math.min(z1, zm), Color.argb(200, 255, 255, 255));
                        quad(c, 0.47f, 0.53f, z0, Math.min(z1, zm), Color.argb(200, 255, 255, 255));
                    }
                }
            }
            // 远处淡出：一层渐变雾
            paint.setColor(Color.argb(70, 225, 245, 254));
            c.drawRect(X(0), Y(HOR), X(W), Y(HOR + 30), paint);
        }

        private void drawSide(Canvas c, Side sd) {
            if (sd.z > ZFAR || sd.z < -2.5f) return;
            float k = sc(sd.z), x = px(sd.side * sd.off, sd.z), y = py(sd.z);
            if (sd.kind == 2) {   // 一丛小花
                int[] cs = {Color.rgb(255, 245, 157), Color.rgb(248, 187, 208), Color.WHITE};
                for (int i = 0; i < 4; i++) {
                    paint.setColor(cs[i % 3]);
                    c.drawCircle(X(x + (i - 1.5f) * 40 * k), Y(y - (i % 2) * 14 * k), 14 * k * s, paint);
                }
                return;
            }
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(x - 90 * k), Y(y - 18 * k), X(x + 90 * k), Y(y + 18 * k));
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(X(x - 16 * k), Y(y - 170 * k), X(x + 16 * k), Y(y));
            c.drawRect(rect, paint);
            if (sd.kind == 0) {   // 圆圆的树
                paint.setColor(Color.rgb(56, 142, 60));
                c.drawCircle(X(x), Y(y - 230 * k), 110 * k * s, paint);
                paint.setColor(Color.rgb(76, 175, 80));
                c.drawCircle(X(x - 30 * k), Y(y - 260 * k), 70 * k * s, paint);
            } else {   // 尖尖的松树
                paint.setColor(Color.rgb(46, 125, 50));
                for (int i = 0; i < 3; i++) {
                    path.reset();
                    float ty = y - (150 + i * 80) * k, bw = (120 - i * 25) * k;
                    path.moveTo(X(x - bw), Y(ty));
                    path.lineTo(X(x + bw), Y(ty));
                    path.lineTo(X(x), Y(ty - 140 * k));
                    path.close();
                    c.drawPath(path, paint);
                }
            }
        }

        private void drawThing(Canvas c, Thing t) {
            if (t.z > ZFAR) return;
            float z = t.z;
            float k = sc(z), x = px(t.kind == COIN ? t.lx : t.lane, z), y = py(z);
            int alpha = 255;
            float lift = 0;
            if (t.hit) {
                if (t.kind >= COIN) return;
                float p = Math.min(1, t.hitT / 0.8f);   // 被撞飞：往上弹走、转、淡出
                lift = 300 * easeOutCubic(p);
                alpha = (int) (255 * (1 - p));
                c.save();
                c.rotate(200 * p * (t.lane >= 0 ? 1 : -1), X(x), Y(y - lift * k));
            }
            // 远处的东西慢慢浮现
            if (z > ZFAR - 15) alpha = (int) (alpha * Math.max(0, (ZFAR - z) / 15));
            switch (t.kind) {
                case BARRIER: drawBarrier(c, x, y - lift * k, k, alpha); break;
                case BAR: drawBar(c, x, y - lift * k, k, alpha); break;
                case CART: drawCart(c, t, alpha, lift); break;
                case COIN: drawCoin(c, x, y - (t.h + 70) * k, k, alpha, z); break;
                default: drawPower(c, t.kind, x, y - (t.h + 110 + 14 * (float) Math.sin(time * 4 + z)) * k, k, alpha); break;
            }
            if (t.hit) c.restore();
        }

        private int a(int color, int alpha) { return (color & 0x00FFFFFF) | ((Color.alpha(color) * alpha / 255) << 24); }

        /** 统一画法的方块（屏幕像素）：深色描边 + 主色 + 下半边暗一点 + 左上小高光。 */
        private void box(Canvas c, float l, float t, float r, float b, float rad, int col, int al, float ow) {
            paint.setColor(a(Toon.OUTLINE, al));
            rect.set(l - ow, t - ow, r + ow, b + ow);
            c.drawRoundRect(rect, rad + ow, rad + ow, paint);
            paint.setColor(a(col, al));
            rect.set(l, t, r, b);
            c.drawRoundRect(rect, rad, rad, paint);
            c.save();
            c.clipRect(l, t + (b - t) * 0.6f, r, b);
            paint.setColor(a(Toon.dark(col, 0.84f), al));
            c.drawRoundRect(rect, rad, rad, paint);
            c.restore();
            float hh = Math.min((b - t) * 0.16f, ow * 2.2f);
            if (r - l > ow * 6 && hh > 1) {
                paint.setColor(a(Color.argb(110, 255, 255, 255), al));
                rect.set(l + Math.max(rad * 0.5f, ow), t + ow * 0.8f, l + (r - l) * 0.5f, t + ow * 0.8f + hh);
                c.drawRoundRect(rect, hh / 2, hh / 2, paint);
            }
        }

        /** 统一画法的小球（屏幕像素）。 */
        private void ball(Canvas c, float x, float y, float r, int col, int al, float ow) {
            paint.setColor(a(Toon.OUTLINE, al));
            c.drawCircle(x, y, r + ow, paint);
            paint.setColor(a(Toon.dark(col, 0.82f), al));
            c.drawCircle(x, y, r, paint);
            paint.setColor(a(col, al));
            c.drawCircle(x - r * 0.08f, y - r * 0.1f, r * 0.86f, paint);
            paint.setColor(a(Color.argb(150, 255, 255, 255), al));
            c.drawCircle(x - r * 0.35f, y - r * 0.38f, r * 0.22f, paint);
        }

        /** 路径：先粗描边再填色。 */
        private void olPath(Canvas c, int col, int al, float ow) {
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(ow * 2);
            paint.setColor(a(Toon.OUTLINE, al));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(a(col, al));
            c.drawPath(path, paint);
        }

        private void drawBarrier(Canvas c, float x, float y, float k, int al) {
            float hw = LW * 0.42f * k, ow = 4.5f * k * s;
            paint.setColor(a(Color.argb(60, 0, 0, 0), al));
            rect.set(X(x - hw), Y(y - 10 * k), X(x + hw), Y(y + 10 * k));
            c.drawOval(rect, paint);
            box(c, X(x - hw + 14 * k), Y(y - 90 * k), X(x - hw + 30 * k), Y(y), 3 * k * s, Color.rgb(120, 144, 156), al, ow);
            box(c, X(x + hw - 30 * k), Y(y - 90 * k), X(x + hw - 14 * k), Y(y), 3 * k * s, Color.rgb(120, 144, 156), al, ow);
            float l = X(x - hw), t = Y(y - 100 * k), r = X(x + hw), b = Y(y - 50 * k);
            box(c, l, t, r, b, 10 * k * s, Color.WHITE, al, ow);
            c.save();
            rect.set(l, t, r, b);
            c.clipRect(rect);
            paint.setColor(a(Color.rgb(255, 112, 67), al));
            for (int i = 0; i < 4; i++) {
                float sx = x - hw + (i * 2 + 0.5f) * hw / 4;
                path.reset();
                path.moveTo(X(sx), Y(y - 100 * k)); path.lineTo(X(sx + hw / 4), Y(y - 100 * k));
                path.lineTo(X(sx + hw / 8), Y(y - 50 * k)); path.lineTo(X(sx - hw / 8), Y(y - 50 * k)); path.close();
                c.drawPath(path, paint);
            }
            paint.setColor(a(Color.argb(45, 40, 20, 40), al));   // 下半边暗一点
            c.drawRect(l, t + (b - t) * 0.6f, r, b, paint);
            paint.setColor(a(Color.argb(120, 255, 255, 255), al));
            c.drawRect(l, t + (b - t) * 0.1f, r, t + (b - t) * 0.24f, paint);
            c.restore();
        }

        private void drawBar(Canvas c, float x, float y, float k, int al) {
            float hw = LW * 0.46f * k, ow = 4.5f * k * s;
            box(c, X(x - hw), Y(y - 290 * k), X(x - hw + 22 * k), Y(y), 4 * k * s, Color.rgb(255, 202, 40), al, ow);
            box(c, X(x + hw - 22 * k), Y(y - 290 * k), X(x + hw), Y(y), 4 * k * s, Color.rgb(255, 202, 40), al, ow);
            box(c, X(x - hw - 10 * k), Y(y - 290 * k), X(x + hw + 10 * k), Y(y - 160 * k), 18 * k * s, Color.rgb(66, 165, 245), al, ow);
            paint.setColor(a(Color.rgb(227, 242, 253), al));
            rect.set(X(x - hw + 10 * k), Y(y - 272 * k), X(x + hw - 10 * k), Y(y - 178 * k));
            c.drawRoundRect(rect, 12 * k * s, 12 * k * s, paint);
            // 往下的箭头：提示要滑过去
            path.reset();
            path.moveTo(X(x - 34 * k), Y(y - 250 * k)); path.lineTo(X(x + 34 * k), Y(y - 250 * k)); path.lineTo(X(x), Y(y - 196 * k)); path.close();
            olPath(c, Color.rgb(30, 136, 229), al, 3 * k * s);
        }

        private void drawCart(Canvas c, Thing t, int al, float lift) {
            float z0 = Math.max(-2.2f, t.z), z1 = t.z + t.len;
            float k0 = sc(z0), k1 = sc(z1);
            float hw = LW * 0.44f, hgt = 200, ow = 4.5f * k0 * s;
            float fx = px(t.lane, z0), fy = py(z0) - lift * k0, bx = px(t.lane, z1), byy = py(z1) - lift * k0;
            // 车身侧面（朝中间那边看得见）
            int body = Color.rgb(141, 110, 99), top = Color.rgb(188, 170, 164), side = Color.rgb(109, 76, 65);
            paint.setColor(a(Color.argb(60, 0, 0, 0), al));
            path.reset();
            path.moveTo(X(fx - hw * k0), Y(fy)); path.lineTo(X(fx + hw * k0), Y(fy));
            path.lineTo(X(bx + hw * k1), Y(byy)); path.lineTo(X(bx - hw * k1), Y(byy)); path.close();
            c.drawPath(path, paint);
            if (t.lane != 0) {
                float sx = t.lane < 0 ? hw : -hw;
                path.reset();
                path.moveTo(X(fx + sx * k0), Y(fy)); path.lineTo(X(fx + sx * k0), Y(fy - hgt * k0));
                path.lineTo(X(bx + sx * k1), Y(byy - hgt * k1)); path.lineTo(X(bx + sx * k1), Y(byy)); path.close();
                olPath(c, side, al, ow * 0.6f);
            }
            path.reset();
            path.moveTo(X(fx - hw * k0), Y(fy - hgt * k0)); path.lineTo(X(fx + hw * k0), Y(fy - hgt * k0));
            path.lineTo(X(bx + hw * k1), Y(byy - hgt * k1)); path.lineTo(X(bx - hw * k1), Y(byy - hgt * k1)); path.close();
            olPath(c, top, al, ow * 0.6f);
            // 车里装满了彩色小球：远的先画
            int[] balls = {Color.rgb(255, 138, 101), Color.rgb(255, 213, 79), Color.rgb(129, 212, 250)};
            for (int i = 5; i >= 0; i--) {
                float f = (i + 0.5f) / 6f, zz = z0 + (z1 - z0) * f, kk = sc(zz);
                float bxx = px(t.lane + ((i % 3) - 1) * 0.22f, zz), byv = py(zz) - lift * k0 - (hgt + 18) * kk;
                ball(c, X(bxx), Y(byv), 34 * kk * s, balls[i % 3], al, 3 * kk * s);
            }
            // 正面
            box(c, X(fx - hw * k0), Y(fy - hgt * k0), X(fx + hw * k0), Y(fy - 30 * k0), 16 * k0 * s, body, al, ow);
            paint.setColor(a(Color.rgb(255, 213, 79), al));
            rect.set(X(fx - hw * k0), Y(fy - 140 * k0), X(fx + hw * k0), Y(fy - 115 * k0));
            c.drawRect(rect, paint);
            for (int sd = -1; sd <= 1; sd += 2) {
                float wx = X(fx + sd * hw * 0.6f * k0), wy = Y(fy - 30 * k0);
                paint.setColor(a(Toon.OUTLINE, al));
                c.drawCircle(wx, wy, 32 * k0 * s + ow, paint);
                paint.setColor(a(Color.rgb(55, 71, 79), al));
                c.drawCircle(wx, wy, 32 * k0 * s, paint);
                paint.setColor(a(Color.rgb(176, 190, 197), al));
                c.drawCircle(wx, wy, 12 * k0 * s, paint);
            }
            // 车头一对大眼睛，可爱一点
            for (int sd = -1; sd <= 1; sd += 2) {
                float ex = X(fx + sd * 50 * k0), ey = Y(fy - 170 * k0);
                paint.setColor(a(Toon.OUTLINE, al));
                c.drawCircle(ex, ey, 20 * k0 * s + ow * 0.7f, paint);
                paint.setColor(a(Color.WHITE, al));
                c.drawCircle(ex, ey, 20 * k0 * s, paint);
                paint.setColor(a(Color.rgb(33, 33, 33), al));
                c.drawCircle(ex, ey + 4 * k0 * s, 10 * k0 * s, paint);
                paint.setColor(a(Color.WHITE, al));
                c.drawCircle(ex + 3 * k0 * s, ey, 3.5f * k0 * s, paint);
            }
        }

        private void drawCoin(Canvas c, float x, float y, float k, int al, float z) {
            float sp = (float) Math.abs(Math.cos(time * 5 + z * 0.4f));   // 转动：宽度变化
            float r = 34 * k, ow = 3 * k * s;
            float wo = Math.max(0.15f, sp), wi = Math.max(0.12f, sp);
            paint.setColor(a(Toon.OUTLINE, al));
            rect.set(X(x - r * wo) - ow, Y(y - r) - ow, X(x + r * wo) + ow, Y(y + r) + ow);
            c.drawOval(rect, paint);
            paint.setColor(a(Color.rgb(255, 160, 0), al));
            rect.set(X(x - r * wo), Y(y - r), X(x + r * wo), Y(y + r));
            c.drawOval(rect, paint);
            paint.setColor(a(Color.rgb(255, 213, 79), al));
            rect.set(X(x - r * 0.75f * wi), Y(y - r * 0.75f), X(x + r * 0.75f * wi), Y(y + r * 0.75f));
            c.drawOval(rect, paint);
            if (sp > 0.35f) {
                paint.setColor(a(Color.argb(170, 255, 255, 255), al));
                c.drawCircle(X(x - r * 0.3f * sp), Y(y - r * 0.35f), r * 0.16f * s, paint);
            }
        }

        private void drawPower(Canvas c, int kind, float x, float y, float k, int al) {
            float r = 52 * k, ow = 4 * k * s;
            paint.setColor(a(Color.argb(110, 255, 255, 255), al));
            c.drawCircle(X(x), Y(y), r * 1.35f * s, paint);
            if (kind == MAGNET) {   // 红色马蹄形磁铁
                rect.set(X(x - r * 0.7f), Y(y - r * 0.7f), X(x + r * 0.7f), Y(y + r * 0.7f));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(26 * k * s + ow * 2);
                paint.setColor(a(Toon.OUTLINE, al));
                c.drawArc(rect, 0, 180, false, paint);
                for (int sd = -1; sd <= 1; sd += 2) {
                    paint.setStyle(Paint.Style.FILL);
                    rect.set(X(x + sd * r * 0.7f - 13 * k) - ow, Y(y - r * 0.8f) - ow, X(x + sd * r * 0.7f + 13 * k) + ow, Y(y));
                    c.drawRect(rect, paint);
                }
                rect.set(X(x - r * 0.7f), Y(y - r * 0.7f), X(x + r * 0.7f), Y(y + r * 0.7f));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(26 * k * s);
                paint.setColor(a(Color.rgb(229, 57, 53), al));
                c.drawArc(rect, 0, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
                for (int sd = -1; sd <= 1; sd += 2) {
                    paint.setColor(a(Color.rgb(229, 57, 53), al));
                    rect.set(X(x + sd * r * 0.7f - 13 * k), Y(y - r * 0.8f), X(x + sd * r * 0.7f + 13 * k), Y(y)); c.drawRect(rect, paint);
                    paint.setColor(a(Color.rgb(236, 239, 241), al));
                    rect.set(X(x + sd * r * 0.7f - 13 * k), Y(y - r * 0.8f), X(x + sd * r * 0.7f + 13 * k), Y(y - r * 0.45f)); c.drawRect(rect, paint);
                }
            } else if (kind == SHIELD) {   // 泡泡
                paint.setColor(a(Color.argb(200, 59, 42, 47), al));
                c.drawCircle(X(x), Y(y), r * s + ow * 0.7f, paint);
                paint.setColor(a(Color.argb(210, 129, 212, 250), al));
                c.drawCircle(X(x), Y(y), r * s, paint);
                paint.setColor(a(Color.argb(230, 255, 255, 255), al));
                c.drawCircle(X(x - r * 0.35f), Y(y - r * 0.35f), r * 0.22f * s, paint);
            } else {   // ×2
                ball(c, X(x), Y(y), r * s, Color.rgb(255, 193, 7), al, ow);
                text.setTextSize(r * 1.1f * s);
                text.setColor(a(Color.rgb(230, 81, 0), al));
                c.drawText("×2", X(x), Y(y + r * 0.38f), text);
            }
        }

        /** 跑步的小朋友：共享角色库 Toon。 */
        private void drawRunner(Canvas c) {
            float x = px(lanePos, 0), base = BASE;
            float blink = invT > 0 && ((int) (time * 12)) % 2 == 0 ? 0.35f : 1f;
            // 影子：跳得越高越小越淡
            float hk = Math.min(1, jumpY / 240f);
            paint.setColor(Color.argb((int) (80 * (1 - hk * 0.6f)), 0, 0, 0));
            rect.set(X(x - (80 - 30 * hk)), Y(base - 16), X(x + (80 - 30 * hk)), Y(base + 16));
            c.drawOval(rect, paint);
            float y = base - jumpY;
            // 滑铲时压低一点
            float slideK = slideT > 0 ? easeOutCubic(Math.min(1, (SLIDE_T - slideT) / 0.12f)) * (slideT < 0.12f ? easeOutCubic(slideT / 0.12f) : 1) : 0;
            float sy = 1 - 0.2f * slideK, sx = 1 + 0.08f * slideK;
            float lean = (lane - lanePos) * 14 + (float) Math.sin(stumble * 30) * 10 * Math.min(1, stumble * 3);
            runner.alpha = blink;
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(lean);
            c.scale(sx, sy);
            runner.draw(c, 0, 0, 330 * s);
            // 护盾泡泡
            float sh = shieldT > 0 ? 1 : shieldPop;
            if (sh > 0) {
                c.scale(s, s);
                float pk = shieldT > 0 ? 1 + 0.04f * (float) Math.sin(time * 6) : 1 + 0.5f * easeOutCubic(1 - shieldPop);
                int sa = shieldT > 0 ? (shieldT < 2 && ((int) (time * 8)) % 2 == 0 ? 50 : 110) : (int) (110 * shieldPop);
                paint.setColor(Color.argb(sa, 129, 212, 250));
                c.drawCircle(0, -175, 190 * pk, paint);
                paint.setColor(Color.argb(Math.min(255, sa * 2), 255, 255, 255));
                c.drawCircle(-70 * pk, -260 * pk, 20 * pk, paint);
            }
            c.restore();
            // 磁铁的吸力圈
            if (magT > 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4 * s);
                for (int i = 0; i < 2; i++) {
                    float ph = (time * 1.5f + i * 0.5f) % 1;
                    paint.setColor(Color.argb((int) (150 * (1 - ph)), 239, 83, 80));
                    c.drawCircle(X(x), Y(y - 170), (90 + 120 * ph) * s, paint);
                }
                paint.setStyle(Paint.Style.FILL);
            }
        }

        // ------------------------------------------------------------ HUD 和卡片

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            ui.pill(c, 30, 26, 300, "⭐", "得分 " + Math.round(shownScore), 0xFFFF9F43, scorePulse);
            ui.pill(c, 350, 26, 270, "💰", "金币 " + coins, 0xFFFFB300, coinPulse);
            ui.pill(c, 640, 26, 300, "🏆", "最高 " + best, 0xFF7E8CE0, 0);
            // 心：固定宽度
            float wl = 40 + maxLives * 50, lx = 1570 - wl;
            float lk = 1 + 0.08f * (float) Math.sin(lifePulse * Math.PI);
            c.save();
            c.scale(lk, lk, ui.X(lx + wl / 2), ui.Y(58));
            ui.panel(c, lx, 26, lx + wl, 90, 32, 0xFFFF5C8A);
            for (int i = 0; i < maxLives; i++)
                ui.label(c, "❤", lx + 45 + i * 50, 72, 38, i < lives ? Color.WHITE : Color.argb(90, 255, 255, 255), 0, Paint.Align.CENTER);
            c.restore();
            // 道具剩余时间：右边一列，固定宽度
            float py = 110;
            if (magT > 0) { powerPill(c, py, "磁铁 " + (int) Math.ceil(magT), 0xFFEF5350, magT / (baby ? 14 : 9)); py += 78; }
            if (shieldT > 0) { powerPill(c, py, "护盾 " + (int) Math.ceil(shieldT), 0xFF29B6F6, shieldT / (baby ? 17 : 12)); py += 78; }
            if (dblT > 0) powerPill(c, py, "双倍 " + (int) Math.ceil(dblT), 0xFFFFB300, dblT / (baby ? 14 : 9));
            if (baby) ui.pill(c, 30, 110, 280, "👶", "宝宝模式", 0xFFFF8FB1, 0);
        }

        private void powerPill(Canvas c, float y, String str, int color, float frac) {
            float w = 200, x = 1570 - w;
            ui.pill(c, x, y, w, null, str, color, 0);
            paint.setColor(Color.WHITE);
            rect.set(ui.X(x + 26), ui.Y(y + 52), ui.X(x + 26 + (w - 52) * Math.max(0, Math.min(1, frac))), ui.Y(y + 57));
            c.drawRoundRect(rect, 3 * ui.s, 3 * ui.s, paint);
        }

        private void drawCard(Canvas c) {
            float cw = 900, ch = 540, cx = W / 2, top = H / 2 - ch / 2;
            int accent = state == OVER ? 0xFFFF7043 : state == PAUSE ? 0xFFFFB300 : 0xFF66BB6A;
            ui.beginCard(c, cardT, cw, ch, accent);
            String mus = "▲ 音乐 " + (musicOn ? "开" : "关"), snd = "▼ 音效 " + (soundOn ? "开" : "关");
            int sub = 0xFF6D5A63;
            if (state == TITLE) {
                ui.title(c, "三道快跑", cx, top + 120, 84, 0xFF43A047);
                ui.center(c, "躲开障碍，收集金币！", cx, top + 190, 40, 0xFFF57C00);
                ui.center(c, "◀ ▶ 换道 · ▲ 或 OK 跳 · ▼ 滑铲", cx, top + 250, 30, sub);
                ui.center(c, "矮栅栏跳过去 · 高横杆滑过去 · 小矿车换道躲开", cx, top + 295, 30, sub);
                ui.button(c, cx, top + 380, 300, 86, "OK 开始", 0xFF4CAF50, 1);
                ui.hints(c, top + 485, mus, snd);
            } else if (state == PAUSE) {
                ui.title(c, "暂停", cx, top + 120, 84, 0xFFF57C00);
                ui.center(c, "得分 " + score() + " · 金币 " + coins, cx, top + 200, 42, 0xFFF57C00);
                ui.button(c, cx, top + 310, 300, 86, "OK 继续", 0xFF4CAF50, 1);
                ui.hints(c, top + 420, "◀ 重新开始", "返回 退出");
                ui.hints(c, top + 482, mus, snd);
            } else {
                ui.title(c, "差一点点！", cx, top + 115, 80, 0xFFFF7043);
                ui.title(c, score() + " 分", cx, top + 200, 60, 0xFFF57C00);
                if (newRecord) ui.center(c, "🏆 新纪录！", cx, top + 252, 36, 0xFFE53935);
                ui.center(c, "跑了 " + (int) dist + " 米 · 金币 " + coins + " 个", cx, top + (newRecord ? 300 : 270), 32, sub);
                ui.button(c, cx, top + 390, 380, 86, "OK 再跑一次", 0xFF4CAF50, 1);
                ui.hints(c, top + 488, mus, snd, "返回 首页");
            }
            ui.endCard(c);
        }
    }
}
