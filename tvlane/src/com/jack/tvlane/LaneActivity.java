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
        private static final float HOR = 300, BASE = 805, CAM = 5, LW = 330, ZFAR = 80;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int BARRIER = 0, BAR = 1, CART = 2, COIN = 3, MAGNET = 4, SHIELD = 5, DOUBLE = 6;
        private static final float GRAV = 3800, JUMP_V = 1280, SLIDE_T = 0.62f, LANE_T = 0.19f;

        static final class Thing { int kind, lane; float z, len, h, hitT, lx; boolean hit, mag; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }
        static final class Side { float z, side, off; int kind; }

        private final ArrayList<Thing> things = new ArrayList<>();
        private final ArrayList<Thing> thingPool = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Bit> bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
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
        private final int maxLives = baby ? 3 : 1;

        private int state = TITLE, best, coins, lives, coinTone;
        private float time, cardT, shake, scorePulse, coinPulse, lifePulse, shownScore;
        private float speed, dist, scoreF, spawnZ, dieT;
        // 玩家
        private int lane;
        private float lanePos, laneFrom, laneT = 1, jumpY, vy, slideT, landSq, invT, runPh, jumpBuf, stumble;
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
            speed = 8;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            for (Thing t : things) thingPool.add(t);
            things.clear(); bits.clear(); pops.clear();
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
            state = OVER; cardT = -0.15f;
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
                if (state == TITLE || (state == OVER && cardT > 0.35f)) newGame();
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
            sound(Sfx.SWOOSH);
        }

        private void jump() {
            if (jumpY <= 0.01f) {
                vy = JUMP_V; jumpY = 0.01f; slideT = 0; landSq = 0;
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
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.38f);
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            coinPulse = Math.max(0, coinPulse - dt * 4);
            lifePulse = Math.max(0, lifePulse - dt * 2.5f);
            shieldPop = Math.max(0, shieldPop - dt * 2.5f);
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 1300 * dt;
                if (b.life <= 0) { bits.remove(i); bitPool.add(b); }
            }
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            shownScore += (score() - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score() - shownScore) < 0.5f) shownScore = score();
            if (state == PAUSE) return;

            float runSpeed = state == PLAY ? speed : (state == TITLE ? 9 : 0);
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

            speed = Math.min(maxSpeed, speed + dt * (baby ? 0.08f : 0.22f));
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
                spawnZ += Math.max(8.5f, speed * gapT);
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
                    jumpY = 0; vy = 0; landSq = 1;
                    if (state == PLAY) sound(Sfx.LAND);
                    if (dropSlide) { dropSlide = false; slideT = SLIDE_T; sound(Sfx.SLIDE); }
                    if (jumpBuf > 0) { jumpBuf = 0; jump(); }
                }
            }
            jumpBuf = Math.max(0, jumpBuf - dt);
            slideT = Math.max(0, slideT - dt);
            landSq = Math.max(0, landSq - dt / 0.3f);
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
            for (int i = 0; i < 12; i++) sparkle(hx, hy, Color.rgb(255, 241, 118), 1);
            if (shieldT > 0) {
                shieldT = 0; shieldPop = 1; invT = 1.0f;
                pop(hx, hy - 180, "护盾挡住啦！", Color.rgb(129, 212, 250), 54);
                shake = 0.2f;
                sound(Sfx.POPSHIELD);
                return;
            }
            lives--; lifePulse = 1; shake = 0.35f; stumble = 0.6f;
            if (lives > 0) {
                invT = 2.0f;
                pop(hx, hy - 180, "哎呀，小心！", Color.WHITE, 54);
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

        private Bit bit() {
            Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
            bits.add(b);
            return b;
        }

        private void sparkle(float x, float y, int color, int n) {
            for (int i = 0; i < n && bits.size() < 200; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float v = 150 + random.nextFloat() * 350;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * v; b.vy = (float) Math.sin(a) * v - 200;
                b.max = b.life = 0.4f + random.nextFloat() * 0.35f; b.color = color; b.star = random.nextInt(3) == 0; b.size = 7 + random.nextFloat() * 5;
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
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

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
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
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 470 + time * (10 + i * 4)) % 2000) - 200, cy = 70 + (i % 2) * 70;
                c.drawCircle(X(cx), Y(cy), 28 * s, paint);
                c.drawCircle(X(cx + 34), Y(cy - 14), 38 * s, paint);
                c.drawCircle(X(cx + 72), Y(cy), 28 * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 72), Y(cy + 28));
                c.drawRect(rect, paint);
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
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(b.size * 3.2f * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), b.size * s * (0.4f + 0.6f * b.life / b.max), paint);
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
            if ((state == TITLE || state == PAUSE || state == OVER) && cardT > 0) drawCard(c, w, h);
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

        private void drawBarrier(Canvas c, float x, float y, float k, int al) {
            float hw = LW * 0.42f * k;
            paint.setColor(a(Color.argb(60, 0, 0, 0), al));
            rect.set(X(x - hw), Y(y - 10 * k), X(x + hw), Y(y + 10 * k));
            c.drawOval(rect, paint);
            paint.setColor(a(Color.rgb(120, 144, 156), al));
            rect.set(X(x - hw + 14 * k), Y(y - 90 * k), X(x - hw + 30 * k), Y(y)); c.drawRect(rect, paint);
            rect.set(X(x + hw - 30 * k), Y(y - 90 * k), X(x + hw - 14 * k), Y(y)); c.drawRect(rect, paint);
            paint.setColor(a(Color.WHITE, al));
            rect.set(X(x - hw), Y(y - 100 * k), X(x + hw), Y(y - 50 * k));
            c.drawRoundRect(rect, 10 * k * s, 10 * k * s, paint);
            paint.setColor(a(Color.rgb(255, 112, 67), al));
            for (int i = 0; i < 4; i++) {
                float sx = x - hw + (i * 2 + 0.5f) * hw / 4;
                path.reset();
                path.moveTo(X(sx), Y(y - 100 * k)); path.lineTo(X(sx + hw / 4), Y(y - 100 * k));
                path.lineTo(X(sx + hw / 8), Y(y - 50 * k)); path.lineTo(X(sx - hw / 8), Y(y - 50 * k)); path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawBar(Canvas c, float x, float y, float k, int al) {
            float hw = LW * 0.46f * k;
            paint.setColor(a(Color.rgb(255, 202, 40), al));
            rect.set(X(x - hw), Y(y - 290 * k), X(x - hw + 22 * k), Y(y)); c.drawRect(rect, paint);
            rect.set(X(x + hw - 22 * k), Y(y - 290 * k), X(x + hw), Y(y)); c.drawRect(rect, paint);
            paint.setColor(a(Color.rgb(66, 165, 245), al));
            rect.set(X(x - hw - 10 * k), Y(y - 290 * k), X(x + hw + 10 * k), Y(y - 160 * k));
            c.drawRoundRect(rect, 18 * k * s, 18 * k * s, paint);
            paint.setColor(a(Color.rgb(227, 242, 253), al));
            rect.set(X(x - hw + 10 * k), Y(y - 275 * k), X(x + hw - 10 * k), Y(y - 175 * k));
            c.drawRoundRect(rect, 12 * k * s, 12 * k * s, paint);
            // 往下的箭头：提示要滑过去
            text.setTextSize(80 * k * s);
            text.setColor(a(Color.rgb(25, 118, 210), al));
            c.drawText("▼", X(x), Y(y - 195 * k), text);
        }

        private void drawCart(Canvas c, Thing t, int al, float lift) {
            float z0 = Math.max(-2.2f, t.z), z1 = t.z + t.len;
            float k0 = sc(z0), k1 = sc(z1);
            float hw = LW * 0.44f, hgt = 200;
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
                paint.setColor(a(side, al));
                path.reset();
                path.moveTo(X(fx + sx * k0), Y(fy)); path.lineTo(X(fx + sx * k0), Y(fy - hgt * k0));
                path.lineTo(X(bx + sx * k1), Y(byy - hgt * k1)); path.lineTo(X(bx + sx * k1), Y(byy)); path.close();
                c.drawPath(path, paint);
            }
            paint.setColor(a(top, al));
            path.reset();
            path.moveTo(X(fx - hw * k0), Y(fy - hgt * k0)); path.lineTo(X(fx + hw * k0), Y(fy - hgt * k0));
            path.lineTo(X(bx + hw * k1), Y(byy - hgt * k1)); path.lineTo(X(bx - hw * k1), Y(byy - hgt * k1)); path.close();
            c.drawPath(path, paint);
            // 车里装满了彩色小球
            int[] balls = {Color.rgb(255, 138, 101), Color.rgb(255, 213, 79), Color.rgb(129, 212, 250)};
            for (int i = 0; i < 6; i++) {
                float f = (i + 0.5f) / 6f, zz = z0 + (z1 - z0) * f, kk = sc(zz);
                float bxx = px(t.lane + ((i % 3) - 1) * 0.22f, zz), byv = py(zz) - lift * k0 - (hgt + 18) * kk;
                paint.setColor(a(balls[i % 3], al));
                c.drawCircle(X(bxx), Y(byv), 34 * kk * s, paint);
            }
            // 正面
            paint.setColor(a(body, al));
            rect.set(X(fx - hw * k0), Y(fy - hgt * k0), X(fx + hw * k0), Y(fy - 30 * k0));
            c.drawRoundRect(rect, 16 * k0 * s, 16 * k0 * s, paint);
            paint.setColor(a(Color.rgb(255, 213, 79), al));
            rect.set(X(fx - hw * k0), Y(fy - 140 * k0), X(fx + hw * k0), Y(fy - 115 * k0));
            c.drawRect(rect, paint);
            paint.setColor(a(Color.rgb(55, 71, 79), al));
            c.drawCircle(X(fx - hw * 0.6f * k0), Y(fy - 30 * k0), 32 * k0 * s, paint);
            c.drawCircle(X(fx + hw * 0.6f * k0), Y(fy - 30 * k0), 32 * k0 * s, paint);
            paint.setColor(a(Color.rgb(176, 190, 197), al));
            c.drawCircle(X(fx - hw * 0.6f * k0), Y(fy - 30 * k0), 12 * k0 * s, paint);
            c.drawCircle(X(fx + hw * 0.6f * k0), Y(fy - 30 * k0), 12 * k0 * s, paint);
            // 车头一对大眼睛，可爱一点
            for (int sd = -1; sd <= 1; sd += 2) {
                paint.setColor(a(Color.WHITE, al));
                c.drawCircle(X(fx + sd * 50 * k0), Y(fy - 170 * k0), 20 * k0 * s, paint);
                paint.setColor(a(Color.rgb(33, 33, 33), al));
                c.drawCircle(X(fx + sd * 50 * k0), Y(fy - 166 * k0), 10 * k0 * s, paint);
            }
        }

        private void drawCoin(Canvas c, float x, float y, float k, int al, float z) {
            float sp = (float) Math.abs(Math.cos(time * 5 + z * 0.4f));   // 转动：宽度变化
            float r = 34 * k;
            paint.setColor(a(Color.rgb(255, 160, 0), al));
            rect.set(X(x - r * Math.max(0.15f, sp)), Y(y - r), X(x + r * Math.max(0.15f, sp)), Y(y + r));
            c.drawOval(rect, paint);
            paint.setColor(a(Color.rgb(255, 213, 79), al));
            rect.set(X(x - r * 0.75f * Math.max(0.12f, sp)), Y(y - r * 0.75f), X(x + r * 0.75f * Math.max(0.12f, sp)), Y(y + r * 0.75f));
            c.drawOval(rect, paint);
        }

        private void drawPower(Canvas c, int kind, float x, float y, float k, int al) {
            float r = 52 * k;
            paint.setColor(a(Color.argb(110, 255, 255, 255), al));
            c.drawCircle(X(x), Y(y), r * 1.35f * s, paint);
            if (kind == MAGNET) {   // 红色马蹄形磁铁
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(26 * k * s);
                paint.setColor(a(Color.rgb(229, 57, 53), al));
                rect.set(X(x - r * 0.7f), Y(y - r * 0.7f), X(x + r * 0.7f), Y(y + r * 0.7f));
                c.drawArc(rect, 0, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(a(Color.rgb(229, 57, 53), al));
                rect.set(X(x - r * 0.7f - 13 * k), Y(y - r * 0.8f), X(x - r * 0.7f + 13 * k), Y(y)); c.drawRect(rect, paint);
                rect.set(X(x + r * 0.7f - 13 * k), Y(y - r * 0.8f), X(x + r * 0.7f + 13 * k), Y(y)); c.drawRect(rect, paint);
                paint.setColor(a(Color.rgb(224, 224, 224), al));
                rect.set(X(x - r * 0.7f - 13 * k), Y(y - r * 0.8f), X(x - r * 0.7f + 13 * k), Y(y - r * 0.45f)); c.drawRect(rect, paint);
                rect.set(X(x + r * 0.7f - 13 * k), Y(y - r * 0.8f), X(x + r * 0.7f + 13 * k), Y(y - r * 0.45f)); c.drawRect(rect, paint);
            } else if (kind == SHIELD) {   // 泡泡
                paint.setColor(a(Color.argb(170, 129, 212, 250), al));
                c.drawCircle(X(x), Y(y), r * s, paint);
                paint.setColor(a(Color.argb(220, 255, 255, 255), al));
                c.drawCircle(X(x - r * 0.35f), Y(y - r * 0.35f), r * 0.22f * s, paint);
            } else {   // ×2
                paint.setColor(a(Color.rgb(255, 193, 7), al));
                c.drawCircle(X(x), Y(y), r * s, paint);
                text.setTextSize(r * 1.1f * s);
                text.setColor(a(Color.rgb(230, 81, 0), al));
                c.drawText("×2", X(x), Y(y + r * 0.38f), text);
            }
        }

        /** 跑步的小朋友（从背后看）：红帽子、蓝衣服、背着黄书包。 */
        private void drawRunner(Canvas c) {
            float x = px(lanePos, 0), base = BASE;
            float blink = invT > 0 && ((int) (time * 12)) % 2 == 0 ? 0.35f : 1f;
            // 影子：跳得越高越小越淡
            float hk = Math.min(1, jumpY / 240f);
            paint.setColor(Color.argb((int) (80 * (1 - hk * 0.6f)), 0, 0, 0));
            rect.set(X(x - (80 - 30 * hk)), Y(base - 16), X(x + (80 - 30 * hk)), Y(base + 16));
            c.drawOval(rect, paint);
            float y = base - jumpY;
            // 挤压：落地压扁、滑铲压低
            float slideK = slideT > 0 ? easeOutCubic(Math.min(1, (SLIDE_T - slideT) / 0.12f)) * (slideT < 0.12f ? easeOutCubic(slideT / 0.12f) : 1) : 0;
            float land = (float) Math.sin((1 - landSq) * Math.PI * 2) * landSq * 0.18f;
            float sy = 1 - land - 0.45f * slideK, sx = 1 + land * 0.8f + 0.15f * slideK;
            if (jumpY > 0) { float st = Math.max(-0.1f, Math.min(0.1f, vy / 9000f)); sy += st; sx -= st * 0.6f; }
            float lean = (lane - lanePos) * 14 + (float) Math.sin(stumble * 30) * 10 * Math.min(1, stumble * 3);
            int alpha = (int) (255 * blink);
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(lean);
            c.scale(sx * s, sy * s);
            float sw = (float) Math.sin(runPh) * (jumpY > 0 || slideT > 0 ? 0.2f : 1f);
            boolean running = state != OVER && dieT <= 0;
            if (!running) sw = 0;
            // 腿
            for (int sd = -1; sd <= 1; sd += 2) {
                float lift = Math.max(0, sd * sw) * 40;
                paint.setColor(a(Color.rgb(55, 71, 79), alpha));
                rect.set(sd * 30 - 17, -110, sd * 30 + 17, -12 - lift);
                c.drawRoundRect(rect, 16, 16, paint);
                paint.setColor(a(Color.rgb(255, 255, 255), alpha));
                rect.set(sd * 30 - 22, -30 - lift, sd * 30 + 22, -lift);
                c.drawRoundRect(rect, 12, 12, paint);
            }
            // 胳膊
            for (int sd = -1; sd <= 1; sd += 2) {
                c.save();
                c.rotate(-sd * sw * 28, sd * 52, -205);
                paint.setColor(a(Color.rgb(30, 136, 229), alpha));
                rect.set(sd * 52 - 15, -215, sd * 52 + 15, -140);
                c.drawRoundRect(rect, 15, 15, paint);
                paint.setColor(a(Color.rgb(255, 204, 128), alpha));
                c.drawCircle(sd * 52, -135, 15, paint);
                c.restore();
            }
            // 身体
            paint.setColor(a(Color.rgb(30, 136, 229), alpha));
            rect.set(-55, -230, 55, -100);
            c.drawRoundRect(rect, 40, 40, paint);
            // 书包
            paint.setColor(a(Color.rgb(255, 193, 7), alpha));
            rect.set(-40, -218, 40, -128);
            c.drawRoundRect(rect, 22, 22, paint);
            paint.setColor(a(Color.rgb(255, 160, 0), alpha));
            rect.set(-30, -170, 30, -140);
            c.drawRoundRect(rect, 10, 10, paint);
            // 头 + 帽子
            paint.setColor(a(Color.rgb(93, 64, 55), alpha));
            c.drawCircle(0, -280, 52, paint);
            paint.setColor(a(Color.rgb(255, 204, 128), alpha));
            c.drawCircle(-50, -276, 12, paint);
            c.drawCircle(50, -276, 12, paint);
            paint.setColor(a(Color.rgb(229, 57, 53), alpha));
            rect.set(-54, -336, 54, -270);
            c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(a(Color.WHITE, alpha));
            c.drawCircle(0, -334, 10, paint);
            // 护盾泡泡
            float sh = shieldT > 0 ? 1 : shieldPop;
            if (sh > 0) {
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

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.038f, cy = h * 0.065f, left = w * 0.025f, right = w * 0.975f, gap = size * 0.5f;
            String a = "得分 " + Math.round(shownScore), b = "金币 " + coins, bb = "最高 " + best;
            float wa = Math.max(pw("得分 88888", size), pw(a, size));
            float wb = Math.max(pw("金币 8888", size), pw(b, size));
            float wc = Math.max(pw("最高 88888", size), pw(bb, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + gap + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(coinPulse * Math.PI), wb);
            pill(c, left + wa + wb + gap * 2 + wc / 2, cy, bb, size, Color.rgb(255, 224, 130), 1, wc);
            // 心：固定宽度
            float wl = size * 1.4f + maxLives * size * 1.15f;
            float lx = right - wl / 2;
            float lk = 1 + 0.08f * (float) Math.sin(lifePulse * Math.PI);
            c.save();
            c.scale(lk, lk, lx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(lx - wl / 2, cy - size * 0.85f, lx + wl / 2, cy + size * 0.85f);
            c.drawRoundRect(rect, size * 0.85f, size * 0.85f, paint);
            text.setTextSize(size);
            for (int i = 0; i < maxLives; i++) {
                text.setColor(i < lives ? Color.rgb(255, 82, 82) : Color.argb(90, 255, 255, 255));
                c.drawText("♥", lx - wl / 2 + size * 0.7f + size * 0.57f + i * size * 1.15f, cy + size * 0.36f, text);
            }
            c.restore();
            // 道具剩余时间：右边一列，固定宽度
            float py = cy + size * 2.1f;
            float wp = pw("磁铁 88", size * 0.8f);
            if (magT > 0) { powerPill(c, right - wp / 2, py, "磁铁 " + (int) Math.ceil(magT), size * 0.8f, Color.rgb(239, 154, 154), wp, magT / (baby ? 14 : 9)); py += size * 1.7f; }
            if (shieldT > 0) { powerPill(c, right - wp / 2, py, "护盾 " + (int) Math.ceil(shieldT), size * 0.8f, Color.rgb(129, 212, 250), wp, shieldT / (baby ? 17 : 12)); py += size * 1.7f; }
            if (dblT > 0) { powerPill(c, right - wp / 2, py, "双倍 " + (int) Math.ceil(dblT), size * 0.8f, Color.rgb(255, 213, 79), wp, dblT / (baby ? 14 : 9)); }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size * 0.8f);
                pill(c, left + wbb / 2, cy + size * 2.1f, bs, size * 0.8f, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void powerPill(Canvas c, float cx, float cy, String str, float size, int fg, float pw, float frac) {
            pill(c, cx, cy, str, size, fg, 1, pw);
            paint.setColor(fg);
            float ph = size * 1.7f;
            rect.set(cx - pw / 2 + ph * 0.4f, cy + ph / 2 - 6, cx - pw / 2 + ph * 0.4f + (pw - ph * 0.8f) * Math.max(0, Math.min(1, frac)), cy + ph / 2 - 2);
            c.drawRoundRect(rect, 2, 2, paint);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.54f, ch = h * 0.58f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 38, 50, 56));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(178, 255, 89);
            if (state == TITLE) {
                title = "三道快跑"; sub = "躲开障碍，收集金币！";
                l1 = "◀ ▶ 换道 · ▲ 或 OK 跳 · ▼ 滑铲";
                l2 = "矮栅栏跳过去 · 高横杆滑过去 · 小矿车换道躲开";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "得分 " + score() + " · 金币 " + coins;
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "差一点点！"; tc = Color.WHITE; sub = score() + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "跑了 " + (int) dist + " 米 · 金币 " + coins + " 个";
                hint = "真棒！按 OK 再跑一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER ? 0.06f : 0.042f));
            c.drawText(sub, cx, y + ch * 0.36f, text);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.5f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.59f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.71f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.88f, text);
            c.restore();
        }
    }
}
