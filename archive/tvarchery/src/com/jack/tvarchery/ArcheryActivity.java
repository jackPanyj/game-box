package com.jack.tvarchery;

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
 * 射箭：方向键移动准星（准星会随着呼吸轻轻晃），按住 OK 拉弓，松开 OK 放箭。
 * 箭会被风吹偏，没拉满会往下掉。6 轮，每轮每人 3 支箭；后面几轮靶子会动、还有气球（射中 +5）。
 * 1 个人玩，或者 2～4 人每轮轮流传遥控器。
 * 宝宝模式：没有风、靶子更大、准星晃得少、靶子动得慢，最高分单独记。
 */
public class ArcheryActivity extends Activity {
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
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);   // 摇杆回中：当作松键，准星才会停
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, TURN = 2, PAUSE = 3, OVER = 4;
        private static final int INTRO = 0, READY = 1, DRAW = 2, FLY = 3, HIT = 4;
        private static final int ROUNDS = 6, ARROWS = 3;
        private static final int[] PCOL = {Color.rgb(239, 83, 80), Color.rgb(66, 165, 245), Color.rgb(255, 202, 40), Color.rgb(171, 71, 188)};
        private static final String[] ROUND_NAME = {"热身", "微风", "远一点", "会动的靶", "气球派对", "大挑战"};
        private static final float[] ROUND_R = {150, 150, 112, 130, 122, 112};
        private static final float[] ROUND_WIND = {0, 1, 1.5f, 1, 2, 2.5f};
        private static final float[] ROUND_MOVE = {0, 0, 0, 300, 0, 260};
        private static final int[] ROUND_BALLOONS = {0, 0, 0, 0, 5, 4};
        private static final float TY = 395, BOW_X = 800, BOW_Y = 790;
        private static final int[] RING = {Color.rgb(250, 250, 250), Color.rgb(250, 250, 250), Color.rgb(48, 48, 56), Color.rgb(48, 48, 56),
                Color.rgb(41, 182, 246), Color.rgb(41, 182, 246), Color.rgb(239, 83, 80), Color.rgb(239, 83, 80), Color.rgb(255, 213, 79), Color.rgb(255, 213, 79)};

        static final class Stuck { float x, y; boolean onTarget; int color; float rot; }
        static final class Balloon { float x, y, phase, vy, r, respawn; int color; boolean alive; }

        private final ArrayList<Stuck> stuck = new ArrayList<>();
        private final Balloon[] balloons = new Balloon[6];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui = new Ui();
        /** 每位玩家的小动物：小熊、小兔、熊猫、小老虎。 */
        private final Critter[] pals = new Critter[4];
        private int lastGot;
        private boolean lastBull;
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, resumeState = PLAY, phase = INTRO, players = 1, cur, round, arrow, best;
        private final int[][] roundScore = new int[4][ROUNDS];
        private float time, cardT, phaseT, shake, pickPulse, scorePulse, shownScore;
        // 准星
        private float rx = 800, ry = TY, rvx, rvy, drawT, draw, fullT;
        private boolean up, down, left, right, okHeld;
        // 风
        private float wind, shownWind;
        // 靶子
        private float tx = 800, targetT, targetWob, targetR;
        // 飞行中的箭
        private float ax0, ay0, aimX, aimY, impX, impY, flightT, flyDraw, arrowX, arrowY, arrowK, arrowRot;
        private String hitBig = "", hitSmall = "";
        private int hitColor = Color.WHITE;
        private Shader sky, grass;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("archery", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            players = Math.max(1, Math.min(4, prefs.getInt("players", 1)));
            pals[0] = Critter.bear();
            pals[1] = Critter.bunny();
            pals[2] = Critter.bear();
            pals[2].body = 0xFFFAFAFA; pals[2].belly = 0xFFFFFFFF; pals[2].inner = 0xFF455A64; pals[2].rebuild();
            pals[3] = Critter.cat();
            pals[3].body = 0xFFFFA726; pals[3].belly = 0xFFFFF8E1; pals[3].rebuild();
            for (int i = 0; i < balloons.length; i++) balloons[i] = new Balloon();
            targetR = radiusFor(0);
            setFocusable(true);
        }

        private float radiusFor(int r) { return ROUND_R[r] * (baby ? 1.45f : 1); }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            for (int[] r : roundScore) java.util.Arrays.fill(r, 0);
            cur = 0; round = 0; newRecord = false; shownScore = 0;
            ui.fx.clear();
            state = PLAY;
            startRound();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void startRound() {
            targetR = radiusFor(round);
            targetT = 0;
            cur = 0;
            int nb = ROUND_BALLOONS[round];
            for (int i = 0; i < balloons.length; i++) {
                Balloon b = balloons[i];
                b.alive = i < nb;
                if (b.alive) spawnBalloon(b, true);
            }
            startSet();
            phase = INTRO; phaseT = 0;
            sound(Sfx.ROUND);
        }

        private void spawnBalloon(Balloon b, boolean anywhere) {
            int[] cols = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(240, 98, 146), Color.rgb(171, 71, 188)};
            b.r = baby ? 48 : 38;
            float side = random.nextBoolean() ? -1 : 1;
            b.x = 800 + side * (targetR + 90 + random.nextFloat() * 380);
            b.y = anywhere ? 180 + random.nextFloat() * 420 : 700;
            b.vy = 34 + random.nextFloat() * 26;
            b.phase = random.nextFloat() * 6.28f;
            b.color = cols[random.nextInt(cols.length)];
            b.respawn = 0;
            b.alive = true;
        }

        /** 一个人这一轮的 3 支箭开始。 */
        private void startSet() {
            arrow = 0;
            stuck.clear();
            shownScore = total(cur);
            nextArrow();
        }

        private void nextArrow() {
            float wr = baby ? 0 : ROUND_WIND[round];
            wind = wr == 0 ? 0 : (random.nextBoolean() ? 1 : -1) * wr * (0.4f + 0.6f * random.nextFloat());
            rx = 800; ry = TY + 40; rvx = rvy = 0;
            drawT = 0; draw = 0; fullT = 0;
            phase = READY; phaseT = 0;
        }

        private int total(int p) {
            int t = 0;
            for (int r = 0; r < ROUNDS; r++) t += roundScore[p][r];
            return t;
        }

        private void afterHit() {
            arrow++;
            if (arrow < ARROWS) { nextArrow(); return; }
            // 这个人这一轮射完了
            if (cur + 1 < players) {
                cur++;
                startSet();
                state = TURN; cardT = 0; sound(Sfx.TURN);
                return;
            }
            if (round + 1 < ROUNDS) {
                round++;
                startRound();
                if (players > 1) { state = TURN; cardT = 0; }
                return;
            }
            gameOver();
        }

        private void gameOver() {
            state = OVER; cardT = -0.2f;
            int top = 0;
            for (int p = 0; p < players; p++) top = Math.max(top, total(p));
            if (top > best) { best = top; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
            confetti(800, 320, 70);
        }

        void onLeave() {
            hidden = true;
            up = down = left = right = false;
            if (phase == DRAW) { phase = READY; drawT = 0; }
            okHeld = false;
            if (state == PLAY || state == TURN) { resumeState = state; state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY || state == TURN) {
                resumeState = state; state = PAUSE; cardT = 0;
                up = down = left = right = false; okHeld = false;
                if (phase == DRAW) { phase = READY; drawT = 0; draw = 0; }
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyUp(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: up = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: down = false; return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: left = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: right = false; return true;
            }
            if (isOk(k)) {
                boolean was = okHeld;
                okHeld = false;
                if (was && state == PLAY && phase == DRAW) release();
                return true;
            }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: up = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: down = true; return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT: left = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: right = true; return true;
                }
                if (isOk(k)) {
                    if (repeat > 0) return true;   // 按住会连发，只认第一下
                    if (phase == INTRO && phaseT > 0.6f) { phase = READY; phaseT = 0; return true; }
                    if (phase == READY && phaseT > 0.25f) {
                        okHeld = true;
                        phase = DRAW; drawT = 0; fullT = 0;
                        sound(Sfx.CREAK);
                    }
                    return true;
                }
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (cardT < 0.25f) return true;
                switch (state) {
                    case TITLE: newGame(); break;
                    case TURN: state = PLAY; sound(Sfx.CLICK); if (phase != INTRO) { phase = READY; phaseT = 0; } break;
                    case PAUSE:
                        state = resumeState; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                        break;
                    case OVER: state = TITLE; cardT = 0; sound(Sfx.CLICK); break;
                }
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
                        players = Math.max(1, Math.min(4, players + d));
                        prefs.edit().putInt("players", players).apply();
                        pickPulse = 1; sound(Sfx.MOVE);
                    } else if (state == PAUSE && d < 0) newGame();
                    return true;
                }
            }
            return false;
        }

        /** 准星现在真正指着的地方（加上呼吸晃动）。 */
        private float swayAmp() {
            float idle = baby ? 16 : 32, steady = baby ? 6 : 11;
            if (phase != DRAW) return idle;
            float a = idle + (steady - idle) * draw;
            if (!baby && fullT > 2.2f) a += Math.min(1, (fullT - 2.2f) / 2f) * 30;   // 拉太久手会累，晃得越来越厉害
            return a;
        }

        private float swayX() {
            return swayAmp() * (0.7f * (float) Math.sin(time * 1.3f) + 0.3f * (float) Math.sin(time * 0.53f + 1));
        }

        /** 呼吸：吸气慢慢往上、呼气慢慢往下（用 easeInOutCubic 走一个来回）。 */
        private float swayY() {
            float u = (time / 3.2f) % 1;
            float tri = u < 0.5f ? u * 2 : 2 - u * 2;
            return swayAmp() * ((easeInOutCubic(tri) * 2 - 1) * 0.8f + 0.2f * (float) Math.sin(time * 2.1f));
        }

        private void release() {
            if (draw < 0.15f) {   // 没怎么拉就松手：不射，提示一下
                phase = READY; phaseT = 0.3f; drawT = 0; draw = 0;
                pop(rx, ry - 70, "按住 OK 拉满再松手哦", 0xFFFF7043, 34);
                return;
            }
            flyDraw = draw;
            aimX = rx + swayX(); aimY = ry + swayY();
            flightT = 0.95f - 0.35f * draw;
            float drop = (1 - draw) * (1 - draw) * (baby ? 120 : 220);
            float drift = wind * 38 * (flightT / 0.7f) * (flightT / 0.7f);
            float scatter = baby ? 0 : 5;
            impX = aimX + drift + (float) random.nextGaussian() * scatter;
            impY = aimY + drop + (float) random.nextGaussian() * scatter;
            ax0 = BOW_X; ay0 = BOW_Y - 60;
            arrowX = ax0; arrowY = ay0; arrowK = 1;
            phase = FLY; phaseT = 0;
            drawT = 0;
            sound(Sfx.TWANG);
        }

        private void land() {
            int got = 0;
            boolean balloonHit = false;
            // 先看有没有射中气球（箭穿过去还会继续飞到靶上）
            for (Balloon b : balloons) {
                if (!b.alive || b.respawn > 0) continue;
                float bx = balloonX(b);
                if (Math.hypot(impX - bx, impY - b.y) < b.r) {
                    b.respawn = 2.2f;
                    got += 5; balloonHit = true;
                    popBalloon(bx, b.y, b.color);
                    pop(bx, b.y - 50, "+5 气球", 0xFFFF9800, 42);
                    sound(Sfx.POP);
                }
            }
            float d = (float) Math.hypot(impX - tx, impY - TY);
            Stuck s = new Stuck();
            s.color = PCOL[cur]; s.rot = (impX - BOW_X) * 0.02f;
            if (d <= targetR) {
                int ring = Math.max(1, 10 - (int) (d / targetR * 10));
                got += ring;
                s.x = impX - tx; s.y = impY - TY; s.onTarget = true;
                stuck.add(s);
                targetWob = 1;
                if (ring == 10) { hitBig = "正中红心！"; hitSmall = "+10"; hitColor = Color.rgb(255, 213, 79); sound(Sfx.BULLSEYE); confetti(impX, impY, 40); shake = 0.15f; }
                else if (ring >= 8) { hitBig = "好厉害！"; hitSmall = "+" + ring; hitColor = Color.rgb(255, 138, 128); sound(Sfx.THUNK); }
                else { hitBig = "射中啦！"; hitSmall = "+" + ring; hitColor = Color.WHITE; sound(Sfx.THUNK); }
                sparks(impX, impY, ring >= 9 ? 16 : 8, RING[Math.min(9, ring - 1)]);
            } else if (impY > TY + targetR - 20 && impY < 650 && Math.abs(impX - tx) < targetR + 130) {
                s.x = impX; s.y = impY; s.onTarget = false;   // 扎在下面的草垛上
                stuck.add(s);
                hitBig = balloonHit ? "射中气球！" : "扎到草垛上啦"; hitSmall = balloonHit ? "" : "差一点点！"; hitColor = Color.WHITE;
                if (!balloonHit) sound(Sfx.MISS);
                puff(impX, impY, Color.rgb(255, 224, 130));
            } else {
                hitBig = balloonHit ? "射中气球！" : "差一点点！"; hitSmall = balloonHit ? "" : "再瞄准一点就中啦"; hitColor = Color.WHITE;
                if (!balloonHit) sound(Sfx.MISS);
            }
            if (got > 0) { roundScore[cur][round] += got; scorePulse = 1; }
            lastGot = got;
            lastBull = d <= targetR && Math.max(1, 10 - (int) (d / targetR * 10)) == 10;
            if (lastBull) pals[cur].jump(1.2f); else if (got > 0) pals[cur].poke(); else pals[cur].hurt();
            phase = HIT; phaseT = 0;
        }

        private float balloonX(Balloon b) { return b.x + (float) Math.sin(time * 0.9f + b.phase) * 40; }

        // ------------------------------------------------------------ 更新

        /** 小动物的动作跟着游戏状态走。 */
        private void updatePals(float dt) {
            int win = 0;
            for (int p = 1; p < players; p++) if (total(p) > total(win)) win = p;
            for (int i = 0; i < pals.length; i++) {
                Critter k = pals[i];
                int pose = Toon.IDLE;
                if (state == TITLE) pose = i < players ? Toon.HAPPY : Toon.IDLE;
                else if (state == OVER) pose = players == 1 || i == win ? Toon.HAPPY : Toon.IDLE;
                else if (state == TURN) pose = i == cur ? Toon.HAPPY : Toon.IDLE;
                else if (state == PAUSE) pose = Toon.SLEEP;
                else if (i == cur) {
                    switch (phase) {
                        case DRAW: pose = Toon.THINK; break;
                        case HIT: pose = lastGot > 0 ? Toon.HAPPY : Toon.SAD; break;
                        default: pose = Toon.IDLE;
                    }
                }
                k.pose = pose;
                k.face = 1;
                k.lookFront = state != PLAY;
                k.update(dt);
            }
        }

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
            ui.fx.update(dt);
            updatePals(dt);
            cardT = Math.min(1, cardT + dt / 0.4f);
            shake = Math.max(0, shake - dt);
            pickPulse = Math.max(0, pickPulse - dt * 4);
            scorePulse = Math.max(0, scorePulse - dt * 3);
            targetWob = Math.max(0, targetWob - dt * 2.2f);
            shownWind += (wind - shownWind) * Math.min(1, dt * 3);
            int tot = total(cur);
            shownScore += (tot - shownScore) * Math.min(1, dt * 8);
            if (Math.abs(tot - shownScore) < 0.5f) shownScore = tot;
            if (state != PLAY) return;
            phaseT += dt;

            // 靶子左右滑（两头慢中间快）
            targetT += dt;
            float mv = ROUND_MOVE[round] * (baby ? 0.6f : 1);
            if (mv > 0) {
                float period = baby ? 8f : 5.2f;
                float u = (targetT / period) % 1;
                float tri = u < 0.5f ? u * 2 : 2 - u * 2;
                tx = 800 + mv * (easeInOutCubic(tri) * 2 - 1);
            } else tx += (800 - tx) * Math.min(1, dt * 4);
            // 气球慢慢往上飘，飘出画面就从下面再来
            for (Balloon b : balloons) {
                if (!b.alive) continue;
                if (b.respawn > 0) { b.respawn -= dt; if (b.respawn <= 0) spawnBalloon(b, false); continue; }
                b.y -= b.vy * dt;
                if (b.y < 110) spawnBalloon(b, false);
            }

            // 准星：按住加速，松手滑一小段停下；拉弓时移动慢一点，方便瞄准
            if (phase == READY || phase == DRAW || phase == INTRO) {
                int dx = (right ? 1 : 0) - (left ? 1 : 0), dy = (down ? 1 : 0) - (up ? 1 : 0);
                float maxV = phase == DRAW ? 260 : 560;
                if (dx != 0) rvx += dx * 2600 * dt; else rvx *= (float) Math.exp(-10 * dt);
                if (dy != 0) rvy += dy * 2600 * dt; else rvy *= (float) Math.exp(-10 * dt);
                rvx = Math.max(-maxV, Math.min(maxV, rvx));
                rvy = Math.max(-maxV, Math.min(maxV, rvy));
                rx += rvx * dt; ry += rvy * dt;
                if (rx < 120 || rx > 1480) { rx = Math.max(120, Math.min(1480, rx)); rvx = 0; }
                if (ry < 150 || ry > 680) { ry = Math.max(150, Math.min(680, ry)); rvy = 0; }
            }
            switch (phase) {
                case INTRO:
                    if (phaseT > 1.9f) { phase = READY; phaseT = 0; }
                    break;
                case DRAW:
                    drawT += dt;
                    draw = easeOutCubic(Math.min(1, drawT / 0.9f));
                    if (drawT >= 0.9f) {
                        if (fullT == 0) sound(Sfx.FULL);
                        fullT += dt;
                    }
                    break;
                case READY:
                    draw += (0 - draw) * Math.min(1, dt * 10);
                    break;
                case FLY: {
                    float u = Math.min(1, phaseT / flightT);
                    float pu = 1 - (1 - u) * (1 - u);
                    float drift = impX - aimX, dropAll = impY - aimY;
                    // 先沿着瞄准线飞，风和重力的偏移越飞越明显（u²）
                    float bx = ax0 + (aimX - ax0) * pu + drift * u * u;
                    float by = ay0 + (aimY - ay0) * pu + dropAll * u * u - (float) Math.sin(u * Math.PI) * 70 * (1.2f - flyDraw * 0.6f);
                    arrowRot = (float) Math.toDegrees(Math.atan2(by - arrowY, bx - arrowX));
                    arrowX = bx; arrowY = by;
                    arrowK = 1 - 0.68f * easeOutCubic(u);
                    draw += (0 - draw) * Math.min(1, dt * 14);
                    if (u >= 1) land();
                    break;
                }
                case HIT:
                    if (phaseT > 1.25f) afterHit();
                    break;
            }
        }

        private void popBalloon(float x, float y, int color) {
            ui.fx.burst(x, y, color, 14, Ui.Fx.DOT);
            ui.fx.burst(x, y, color, 4);
        }

        private void sparks(float x, float y, int n, int color) {
            ui.fx.burst(x, y, color == Color.rgb(250, 250, 250) ? Color.rgb(255, 213, 79) : color, n);
        }

        private void puff(float x, float y, int color) {
            ui.fx.burst(x, y, color, 8, Ui.Fx.DOT);
        }

        private void confetti(float x, float y, int n) {
            ui.fx.burst(x, y, 0, n, Ui.Fx.CONFETTI);
        }

        private void pop(float x, float y, String s, int color, float size) {
            ui.fx.text(x, y, s, color, size);
        }
        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }

        // ------------------------------------------------------------ 绘制

        private float s = 1, ox, oy, baseOx, baseOy;

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            s = Math.min(w / W, h / H);
            baseOx = (w - W * s) / 2; baseOy = (h - H * s) / 2;
            ui.frame(s, baseOx, baseOy, w, h);
        }

        /** 描边笔：先画一遍描边再填色，统一成角色库的风格。 */
        private void outline(float width) {
            paint.setColor(Toon.OUTLINE);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(width);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        private void fill(int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake * s : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake * s : 0;
            ox = baseOx + shx; oy = baseOy + shy;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, oy + 560 * s, Color.rgb(100, 181, 246), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                grass = new LinearGradient(0, oy + 520 * s, 0, h, Color.rgb(156, 204, 101), Color.rgb(85, 139, 47), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, oy + 560 * s, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(grass);
            c.drawRect(0, oy + 520 * s, w, h, paint);
            paint.setShader(null);
            // 云
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 470 + time * (10 + i * 4)) % 2000) - 200, cy = 90 + i % 2 * 70;
                ui.cloud(c, cx + 39, cy + 4, 150, 230);
            }
            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            drawScenery(c);
            drawTarget(c);
            drawBalloons(c);
            for (Stuck st : stuck) if (!st.onTarget) drawStuckArrow(c, st.x, st.y, st.color, st.rot);
            if (state == PLAY && phase == FLY) drawFlyingArrow(c);
            if (state != TITLE && state != OVER) {
                Critter me = pals[cur];
                me.shadow = true;
                me.draw(c, 430, 872, 190);
                drawBow(c);
                if (state == PLAY && (phase == READY || phase == DRAW || phase == INTRO)) drawReticle(c);
            }
            c.restore();
            ui.fx.draw(c);
            if (state == PLAY) drawBanner(c);
            if (state == PLAY || state == PAUSE || state == TURN) drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        private void drawScenery(Canvas c) {
            // 远山
            paint.setColor(Color.rgb(129, 199, 132));
            path.reset();
            path.moveTo(-50, 540);
            for (float x = -50; x <= W + 50; x += 25) path.lineTo(x, 500 - 50 * (float) Math.abs(Math.sin(x / 300 + 0.6f)));
            path.lineTo(W + 50, 560); path.lineTo(-50, 560); path.close();
            c.drawPath(path, paint);
            // 草地上往远处收拢的线
            paint.setStrokeWidth(3);
            paint.setColor(Color.argb(40, 255, 255, 255));
            for (int i = -6; i <= 6; i++) c.drawLine(800 + i * 60, 540, 800 + i * 330, 900, paint);
            // 两边的小树：深色描边 + 上亮下暗 + 小高光
            for (int i = 0; i < 6; i++) {
                float x = i < 3 ? 70 + i * 120 : W - 70 - (i - 3) * 120, y = 560 + (i % 3) * 18;
                outline(6);
                c.drawRect(x - 7, y - 40, x + 7, y, paint);
                c.drawCircle(x, y - 60, 36, paint);
                fill(Color.rgb(121, 85, 72));
                c.drawRect(x - 7, y - 40, x + 7, y, paint);
                fill(Color.rgb(56, 142, 60));
                c.drawCircle(x, y - 60, 36, paint);
                fill(Color.rgb(76, 175, 80));
                c.drawCircle(x - 6, y - 66, 27, paint);
                fill(Color.argb(120, 255, 255, 255));
                c.drawCircle(x - 14, y - 78, 7, paint);
            }
        }

        private void drawTarget(Canvas c) {
            float R = targetR;
            // 支架（三脚架）
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Toon.OUTLINE);
            paint.setStrokeWidth(24);
            c.drawLine(tx - R * 0.55f, TY, tx - R * 0.85f, 650, paint);
            c.drawLine(tx + R * 0.55f, TY, tx + R * 0.85f, 650, paint);
            paint.setColor(Color.rgb(141, 103, 70));
            paint.setStrokeWidth(15);
            c.drawLine(tx - R * 0.55f, TY, tx - R * 0.85f, 650, paint);
            c.drawLine(tx + R * 0.55f, TY, tx + R * 0.85f, 650, paint);
            paint.setStyle(Paint.Style.FILL);
            // 草垛
            for (int i = -1; i <= 1; i++) {
                float hx = tx + i * (R * 0.75f + 50);
                rect.set(hx - 90, 570, hx + 90, 655);
                outline(8);
                c.drawRoundRect(rect, 22, 22, paint);
                fill(Color.rgb(230, 190, 90));
                c.drawRoundRect(rect, 22, 22, paint);
                fill(Color.rgb(205, 160, 60));
                rect.set(hx - 90, 625, hx + 90, 655);
                c.drawRoundRect(rect, 22, 22, paint);
                paint.setStrokeWidth(4);
                for (int q = 0; q < 3; q++) c.drawLine(hx - 76, 590 + q * 18, hx + 76, 590 + q * 18, paint);
                fill(Color.argb(110, 255, 255, 255));
                rect.set(hx - 70, 578, hx - 20, 586);
                c.drawRoundRect(rect, 4, 4, paint);
            }
            // 靶上的小旗：跟着风飘
            float fx = tx + R + 10, fy = TY - R - 10;
            paint.setStrokeWidth(5);
            paint.setColor(Toon.OUTLINE);
            c.drawLine(fx, fy, fx, fy - 90, paint);
            float wv = Math.max(0.15f, Math.min(1, Math.abs(shownWind) / 2.5f));
            float dir = shownWind >= 0 ? 1 : -1;
            if (Math.abs(shownWind) < 0.1f) { wv = 0.12f; dir = 1; }
            path.reset();
            path.moveTo(fx, fy - 90);
            float len = 30 + 50 * wv, droop = 40 * (1 - wv);
            path.quadTo(fx + dir * len * 0.5f, fy - 90 + (float) Math.sin(time * (4 + 6 * wv)) * 6, fx + dir * len, fy - 78 + droop);
            path.lineTo(fx, fy - 60);
            path.close();
            outline(6);
            c.drawPath(path, paint);
            fill(Color.rgb(255, 87, 34));
            c.drawPath(path, paint);
            // 靶面（被射中时轻轻晃一下）
            float wob = (float) Math.sin(targetWob * Math.PI * 4) * targetWob * 0.05f;
            c.save();
            c.scale(1 + wob, 1 - wob, tx, TY);
            paint.setColor(Color.argb(60, 0, 0, 0));
            c.drawCircle(tx + 8, TY + 10, R + 8, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(tx, TY, R + 13, paint);
            paint.setColor(Color.rgb(121, 85, 58));
            c.drawCircle(tx, TY, R + 8, paint);
            for (int i = 0; i < 10; i++) {
                float rr = R * (10 - i) / 10f;
                paint.setColor(RING[i]);
                c.drawCircle(tx, TY, rr, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.5f);
                paint.setColor(i == 2 || i == 3 ? Color.argb(120, 255, 255, 255) : Color.argb(70, 0, 0, 0));
                c.drawCircle(tx, TY, rr, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            // 上亮下暗 + 一小块高光
            paint.setColor(Color.argb(40, 40, 20, 40));
            rect.set(tx - R, TY - R, tx + R, TY + R);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(tx - R * 0.62f, TY - R * 0.8f, tx - R * 0.22f, TY - R * 0.58f);
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(tx, TY, 3, paint);
            for (Stuck st : stuck) if (st.onTarget) drawStuckArrow(c, tx + st.x, TY + st.y, st.color, st.rot);
            c.restore();
        }

        /** 扎在靶上的箭：从正面看只露出尾巴和羽毛。 */
        private void drawStuckArrow(Canvas c, float x, float y, int color, float rot) {
            c.save();
            c.translate(x, y);
            c.rotate(rot * 20);
            paint.setColor(Color.argb(90, 0, 0, 0));
            c.drawCircle(2, 2, 6, paint);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Toon.OUTLINE);
            paint.setStrokeWidth(9);
            c.drawLine(0, 0, 10, 26, paint);
            paint.setColor(Color.rgb(141, 103, 70));
            paint.setStrokeWidth(5);
            c.drawLine(0, 0, 10, 26, paint);
            path.reset();
            path.moveTo(10, 26); path.lineTo(2, 40); path.lineTo(14, 34); path.close();
            path.moveTo(10, 26); path.lineTo(22, 36); path.lineTo(12, 40); path.close();
            outline(4);
            c.drawPath(path, paint);
            fill(color);
            c.drawPath(path, paint);
            c.restore();
        }

        private void drawBalloons(Canvas c) {
            for (Balloon b : balloons) {
                if (!b.alive || b.respawn > 0) continue;
                float x = balloonX(b), y = b.y;
                float sq = (float) Math.sin(time * 2 + b.phase) * 0.03f;
                paint.setColor(Color.argb(170, 80, 60, 70));
                paint.setStrokeWidth(2.5f);
                path.reset();
                path.moveTo(x, y + b.r * 1.15f);
                path.quadTo(x - 12, y + b.r * 1.15f + 40, x + (float) Math.sin(time * 2 + b.phase) * 8, y + b.r * 1.15f + 90);
                paint.setStyle(Paint.Style.STROKE);
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                c.save();
                c.scale(1 + sq, 1 - sq, x, y);
                rect.set(x - b.r, y - b.r * 1.15f, x + b.r, y + b.r * 1.15f);
                path.reset();
                path.moveTo(x, y + b.r * 1.1f); path.lineTo(x - 8, y + b.r * 1.3f); path.lineTo(x + 8, y + b.r * 1.3f); path.close();
                outline(7);
                c.drawOval(rect, paint);
                c.drawPath(path, paint);
                fill(b.color);
                c.drawOval(rect, paint);
                c.drawPath(path, paint);
                paint.setColor(Color.argb(50, 40, 20, 40));
                c.drawArc(rect, 15, 150, false, paint);
                paint.setColor(Color.argb(150, 255, 255, 255));
                rect.set(x - b.r * 0.55f, y - b.r * 0.8f, x - b.r * 0.2f, y - b.r * 0.25f);
                c.drawOval(rect, paint);
                c.restore();
            }
        }

        private void drawArrowShape(Canvas c, int fletch) {
            // 箭杆 + 箭头 + 羽毛：先整体描边再填色
            path.reset();
            path.addRect(-4, -60, 4, 70, Path.Direction.CW);
            path.moveTo(0, -84); path.lineTo(-11, -58); path.lineTo(11, -58); path.close();
            path.moveTo(-4, 44); path.lineTo(-18, 76); path.lineTo(-4, 70); path.close();
            path.moveTo(4, 44); path.lineTo(18, 76); path.lineTo(4, 70); path.close();
            outline(6);
            c.drawPath(path, paint);
            fill(Color.rgb(160, 115, 75));
            c.drawRect(-4, -60, 4, 70, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            c.drawRect(-4, -60, -1, 70, paint);
            paint.setColor(Color.rgb(176, 190, 197));
            path.reset();
            path.moveTo(0, -84); path.lineTo(-11, -58); path.lineTo(11, -58); path.close();
            c.drawPath(path, paint);
            paint.setColor(fletch);
            path.reset();
            path.moveTo(-4, 44); path.lineTo(-18, 76); path.lineTo(-4, 70); path.close();
            path.moveTo(4, 44); path.lineTo(18, 76); path.lineTo(4, 70); path.close();
            c.drawPath(path, paint);
        }

        private void drawFlyingArrow(Canvas c) {
            float k = arrowK;
            c.save();
            c.translate(arrowX, arrowY);
            c.rotate(arrowRot + 90);   // 箭头朝着飞的方向
            c.scale(k, k);
            paint.setColor(Color.argb(60, 0, 0, 0));
            c.drawRect(-3, -60, 5, 70, paint);
            drawArrowShape(c, PCOL[cur]);
            c.restore();
        }

        /** 前景的弓：横着拿，弦被拉向自己；准星在哪，弓就稍微转过去。 */
        private void drawBow(Canvas c) {
            float aim = (float) Math.toDegrees(Math.atan2(rx - BOW_X, BOW_Y - ry)) * 0.35f;
            float shakeA = 0;
            if (phase == DRAW && !baby && fullT > 2.2f) shakeA = (float) Math.sin(time * 40) * Math.min(1, (fullT - 2.2f) / 2f) * 2.5f;
            c.save();
            c.rotate(aim + shakeA, BOW_X, BOW_Y);
            float pull = draw * 90;
            float tipL = BOW_X - 190, tipR = BOW_X + 190, tipY = BOW_Y + 20 + draw * 14;
            // 弦
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Toon.OUTLINE);
            paint.setStrokeWidth(7);
            c.drawLine(tipL, tipY, BOW_X, BOW_Y + 30 + pull, paint);
            c.drawLine(tipR, tipY, BOW_X, BOW_Y + 30 + pull, paint);
            paint.setColor(Color.rgb(250, 250, 250));
            paint.setStrokeWidth(3.5f);
            c.drawLine(tipL, tipY, BOW_X, BOW_Y + 30 + pull, paint);
            c.drawLine(tipR, tipY, BOW_X, BOW_Y + 30 + pull, paint);
            // 弓身
            paint.setStyle(Paint.Style.STROKE);
            path.reset();
            path.moveTo(tipL, tipY);
            path.quadTo(BOW_X - 110, BOW_Y - 80 - draw * 10, BOW_X, BOW_Y - 40);
            path.quadTo(BOW_X + 110, BOW_Y - 80 - draw * 10, tipR, tipY);
            paint.setStrokeWidth(30);
            paint.setColor(Toon.OUTLINE);
            c.drawPath(path, paint);
            paint.setStrokeWidth(21);
            paint.setColor(Color.rgb(121, 85, 58));
            c.drawPath(path, paint);
            paint.setStrokeWidth(8);
            paint.setColor(Color.rgb(188, 143, 98));
            c.save();
            c.translate(0, -4);
            c.drawPath(path, paint);
            c.restore();
            paint.setStyle(Paint.Style.FILL);
            // 握把
            rect.set(BOW_X - 24, BOW_Y - 56, BOW_X + 24, BOW_Y - 24);
            outline(8);
            c.drawRoundRect(rect, 10, 10, paint);
            fill(Color.rgb(198, 40, 40));
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(Color.argb(100, 255, 255, 255));
            rect.set(BOW_X - 16, BOW_Y - 52, BOW_X + 6, BOW_Y - 46);
            c.drawRoundRect(rect, 3, 3, paint);
            // 搭在弦上的箭（飞出去以后就没了）
            if (state == PLAY && (phase == READY || phase == DRAW || phase == INTRO)) {
                float ny = BOW_Y + 30 + pull;
                path.reset();
                path.addRect(BOW_X - 4, BOW_Y - 120, BOW_X + 4, ny, Path.Direction.CW);
                path.moveTo(BOW_X, BOW_Y - 146); path.lineTo(BOW_X - 12, BOW_Y - 116); path.lineTo(BOW_X + 12, BOW_Y - 116); path.close();
                path.moveTo(BOW_X - 4, ny - 30); path.lineTo(BOW_X - 18, ny + 2); path.lineTo(BOW_X - 4, ny - 4); path.close();
                path.moveTo(BOW_X + 4, ny - 30); path.lineTo(BOW_X + 18, ny + 2); path.lineTo(BOW_X + 4, ny - 4); path.close();
                outline(6);
                c.drawPath(path, paint);
                fill(Color.rgb(160, 115, 75));
                c.drawRect(BOW_X - 4, BOW_Y - 120, BOW_X + 4, ny, paint);
                paint.setColor(Color.rgb(176, 190, 197));
                path.reset();
                path.moveTo(BOW_X, BOW_Y - 146); path.lineTo(BOW_X - 12, BOW_Y - 116); path.lineTo(BOW_X + 12, BOW_Y - 116); path.close();
                c.drawPath(path, paint);
                paint.setColor(PCOL[cur]);
                path.reset();
                path.moveTo(BOW_X - 4, ny - 30); path.lineTo(BOW_X - 18, ny + 2); path.lineTo(BOW_X - 4, ny - 4); path.close();
                path.moveTo(BOW_X + 4, ny - 30); path.lineTo(BOW_X + 18, ny + 2); path.lineTo(BOW_X + 4, ny - 4); path.close();
                c.drawPath(path, paint);
            }
            c.restore();
        }

        private void drawReticle(Canvas c) {
            float x = rx + swayX(), y = ry + swayY();
            float r = 34;
            float appear = phase == INTRO ? 0.5f : 1;
            // 拉弓进度圈
            if (phase == DRAW) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(13);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(Color.argb(150, 59, 42, 47));
                c.drawCircle(x, y, r + 16, paint);
                boolean full = drawT >= 0.9f;
                float glow = full ? 0.5f + 0.5f * (float) Math.sin(time * 10) : 0;
                paint.setStrokeWidth(8);
                paint.setColor(full ? Color.rgb(255, (int) (213 + 42 * glow), (int) (79 + 100 * glow)) : Color.rgb(178, 255, 89));
                rect.set(x - r - 16, y - r - 16, x + r + 16, y + r + 16);
                c.drawArc(rect, -90, 360 * draw, false, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(9);
            paint.setColor(Color.argb((int) (200 * appear), 59, 42, 47));
            c.drawCircle(x, y, r, paint);
            c.drawLine(x - r - 12, y, x - r * 0.4f, y, paint);
            c.drawLine(x + r * 0.4f, y, x + r + 12, y, paint);
            c.drawLine(x, y - r - 12, x, y - r * 0.4f, paint);
            c.drawLine(x, y + r * 0.4f, x, y + r + 12, paint);
            paint.setStrokeWidth(4.5f);
            paint.setColor(Color.argb((int) (255 * appear), 255, 255, 255));
            c.drawCircle(x, y, r, paint);
            c.drawLine(x - r - 12, y, x - r * 0.4f, y, paint);
            c.drawLine(x + r * 0.4f, y, x + r + 12, y, paint);
            c.drawLine(x, y - r - 12, x, y - r * 0.4f, paint);
            c.drawLine(x, y + r * 0.4f, x, y + r + 12, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb((int) (255 * appear), 59, 42, 47));
            c.drawCircle(x, y, 7.5f, paint);
            paint.setColor(Color.argb((int) (255 * appear), 255, 82, 82));
            c.drawCircle(x, y, 5, paint);
        }

        private void drawBanner(Canvas c) {
            String big = null, small = null;
            float t = 0, life = 1;
            if (phase == INTRO) {
                big = "第 " + (round + 1) + " 轮 · " + ROUND_NAME[round]; t = phaseT; life = 1.9f;
                small = roundTip();
            } else if (phase == HIT) {
                big = hitBig; small = hitSmall; t = phaseT; life = 1.25f;
            }
            if (big == null) return;
            float k = easeOutBack(clamp01(t / 0.3f));
            float a = t > life - 0.3f ? clamp01((life - t) / 0.3f) : 1;
            float y = phase == INTRO ? 260 : 175;
            y -= 20 * easeOutCubic(clamp01(t / life));
            int al = (int) (255 * a);
            c.save();
            c.scale(k, k, ui.X(800), ui.Y(y));
            int col = phase == HIT ? hitColor : Color.WHITE;
            ui.label(c, big, 800, y, phase == INTRO ? 84 : 70, (col & 0x00FFFFFF) | (al << 24), (Toon.OUTLINE & 0x00FFFFFF) | (al << 24), Paint.Align.CENTER);
            if (small != null && small.length() > 0)
                ui.label(c, small, 800, y + 62, 40, Color.argb(al, 255, 241, 118), (Toon.OUTLINE & 0x00FFFFFF) | (al << 24), Paint.Align.CENTER);
            c.restore();
        }

        private String roundTip() {
            if (ROUND_BALLOONS[round] > 0 && ROUND_MOVE[round] > 0) return "靶子会动，还有气球！";
            if (ROUND_BALLOONS[round] > 0) return "射中气球 +5 分";
            if (ROUND_MOVE[round] > 0) return "靶子会左右滑哦";
            if (round == 2) return "靶子变小了";
            if (!baby && ROUND_WIND[round] > 0) return "看看小旗，风会把箭吹偏";
            return "按住 OK 拉弓，松开放箭";
        }

        // ------------------------------------------------------------ HUD

        /** HUD 胶囊宽度：按最长的样子算，数字变了也不晃。 */
        private float pw(String longest, boolean icon) {
            ui.text.setTextSize(36);
            return ui.text.measureText(longest) + (icon ? 64 + 4 : 22) + 30;
        }

        private void critterIcon(Canvas c, int who, float x, float y, float size) {
            Critter k = pals[who];
            boolean sh = k.shadow;
            k.shadow = false;
            k.draw(c, ui.X(x), ui.Y(y), size * s);
            k.shadow = sh;
        }

        private void drawHud(Canvas c) {
            float y = 22, x = 30;
            float wp = pw("8P", true);
            ui.pill(c, x, y, wp, " ", (cur + 1) + "P", PCOL[cur], 0);
            critterIcon(c, cur, x + 32, y + 57, 58);
            x += wp + 14;
            float wr = pw("第 8 轮", true);
            ui.pill(c, x, y, wr, "🎯", "第 " + (round + 1) + " 轮", 0xFF7E8CE0, 0);
            x += wr + 14;
            // 剩下的箭：固定宽度的胶囊里画 3 支小箭，用掉的变淡
            float wa = 3 * 44 + 30;
            ui.panel(c, x, y, x + wa, y + 64, 32, 0xFF8D6E63);
            c.save();
            c.translate(ui.ox, ui.oy);
            c.scale(s, s);
            float cy = y + 32;
            for (int i = 0; i < ARROWS; i++) {
                boolean left = i >= arrow + (phase == FLY || phase == HIT ? 1 : 0);
                float ax = x + 22 + i * 44 + 10;
                c.save();
                c.translate(ax, cy);
                c.scale(0.3f, 0.3f);
                if (!left) c.saveLayerAlpha(-40, -100, 40, 100, 70);
                drawArrowShape(c, PCOL[cur]);
                if (!left) c.restore();
                c.restore();
            }
            c.restore();
            // 右上：得分
            float ws = pw("得分 888", true);
            ui.pill(c, W - 30 - ws, y, ws, "⭐", "得分 " + Math.round(shownScore), 0xFFFF9F43, scorePulse);
            // 中间：风
            float wwid = 280;
            float wx = W / 2 - wwid / 2 + 40;
            ui.panel(c, wx, y, wx + wwid, y + 64, 32, 0xFF4FA3D9);
            ui.label(c, "风", wx + 22, cy + 12, 32, Color.WHITE, Toon.dark(0xFF4FA3D9, 0.6f), Paint.Align.LEFT);
            float mag = Math.abs(shownWind);
            if (mag < 0.15f) {
                ui.label(c, baby ? "宝宝模式没有风" : "没有风", wx + wwid / 2 + 26, cy + 10, 27, Color.WHITE, Toon.dark(0xFF4FA3D9, 0.6f), Paint.Align.CENTER);
            } else {
                int n = Math.max(1, Math.min(5, Math.round(mag * 2)));
                float dir = shownWind > 0 ? 1 : -1;
                float startX = wx + 80;
                c.save();
                c.translate(ui.ox, ui.oy);
                c.scale(s, s);
                for (int i = 0; i < 5; i++) {
                    float cxp = startX + 14 + i * 34;
                    boolean on = i < n;
                    float pulse = on ? 0.6f + 0.4f * (float) Math.sin(time * 6 - i * dir) : 0;
                    path.reset();
                    path.moveTo(cxp + dir * 10, cy);
                    path.lineTo(cxp - dir * 6, cy - 13);
                    path.lineTo(cxp - dir * 6 + dir * 6, cy);
                    path.lineTo(cxp - dir * 6, cy + 13);
                    path.close();
                    if (on) { outline(5); c.drawPath(path, paint); }
                    fill(on ? Color.argb(255, (int) (200 + 55 * pulse), 255, 255) : Color.argb(70, 255, 255, 255));
                    c.drawPath(path, paint);
                }
                c.restore();
            }
            if (baby) ui.pill(c, 30, y + 76, pw("宝宝模式", true), "👶", "宝宝模式", 0xFF7E8CE0, 0);
            // 底部提示
            if (state == PLAY && phase == READY) {
                ui.label(c, "方向键瞄准　　按住 OK 拉弓，松开放箭", 800, 884, 30, Color.WHITE, Toon.OUTLINE, Paint.Align.CENTER);
            } else if (state == PLAY && phase == DRAW) {
                ui.label(c, drawT >= 0.9f ? "拉满啦！松开 OK 放箭" : "继续按住……", 800, 884, 30, Color.WHITE, Toon.OUTLINE, Paint.Align.CENTER);
            }
        }

        // ------------------------------------------------------------ 卡片

        private static final int CARD_INK = 0xFF6D5A63;

        private void cardButton(Canvas c, float y, String str, int color) {
            ui.text.setTextSize(38);
            float bw = Math.max(300, ui.text.measureText(str) + 90);
            float hk = 1 + 0.03f * (float) Math.sin(time * 4);
            c.save();
            c.scale(hk, hk, ui.X(800), ui.Y(y));
            ui.button(c, 800, y, bw, 80, str, color, 1);
            c.restore();
        }

        private void soft(Canvas c, float l, float t, float r, float b, int color) {
            ui.p.setColor(color);
            ui.rf.set(ui.X(l), ui.Y(t), ui.X(r), ui.Y(b));
            c.drawRoundRect(ui.rf, 14 * s, 14 * s, ui.p);
        }

        private void drawCard(Canvas c) {
            float cw, ch;
            switch (state) {
                case OVER: cw = 1100; ch = 660; break;
                case TURN: cw = 900; ch = 680; break;
                case TITLE: cw = 900; ch = 600; break;
                default: cw = 880; ch = 540;
            }
            int accent = state == TURN ? PCOL[cur] : 0xFFFF9F43;
            ui.beginCard(c, Math.max(0, cardT) * 0.4f, cw, ch, accent);
            float top = H / 2 - ch / 2, cx = W / 2;
            String hint = "";
            switch (state) {
                case TITLE: {
                    ui.title(c, "射箭", cx, top + 105, 84, 0xFFFF7043);
                    ui.center(c, "瞄准靶心，看准风向", cx, top + 160, 36, CARD_INK);
                    float k = 1 + 0.08f * (float) Math.sin(pickPulse * Math.PI);
                    c.save(); c.scale(k, k, ui.X(cx), ui.Y(top + 228));
                    ui.center(c, "◀  " + players + " 人  ▶", cx, top + 228, 50, Toon.OUTLINE);
                    c.restore();
                    for (int i = 0; i < players; i++) {
                        float px = cx + (i - (players - 1) / 2f) * 120;
                        pals[i].draw(c, ui.X(px), ui.Y(top + 335), 92 * s);
                    }
                    ui.center(c, "方向键瞄准 · 按住 OK 拉弓 · 松开放箭", cx, top + 380, 28, CARD_INK);
                    ui.center(c, "6 轮，每轮 3 支箭" + (best > 0 ? " · 最高分 " + best : ""), cx, top + 418, 28, CARD_INK);
                    hint = "按 OK 开始";
                    break;
                }
                case TURN: {
                    pals[cur].draw(c, ui.X(cx), ui.Y(top + 200), 150 * s);
                    ui.title(c, "轮到 " + (cur + 1) + "P 啦！", cx, top + 268, 70, PCOL[cur]);
                    ui.center(c, "把遥控器交给 " + (cur + 1) + "P · 第 " + (round + 1) + " 轮 " + ROUND_NAME[round], cx, top + 318, 32, CARD_INK);
                    ranking(c, top + 360);
                    hint = "按 OK 开始射";
                    break;
                }
                case OVER: {
                    int win = 0;
                    for (int p = 1; p < players; p++) if (total(p) > total(win)) win = p;
                    ui.title(c, players > 1 ? (win + 1) + "P 获胜！" : "6 轮射完啦！", cx, top + 95, 72, 0xFFFF7043);
                    ui.center(c, players > 1 ? "大家都很棒！" + (newRecord ? " · 新纪录！" : "") : total(0) + " 分" + (newRecord ? " · 新纪录！" : ""), cx, top + 150, 36, CARD_INK);
                    if (players > 1) pals[win].draw(c, ui.X(cx - 300), ui.Y(top + 120), 90 * s);
                    drawTable(c, top + 180, cw - 80);
                    hint = "真棒！按 OK 再来一次";
                    break;
                }
                case PAUSE: {
                    ui.title(c, "暂停", cx, top + 110, 80, 0xFFFF7043);
                    pals[cur].draw(c, ui.X(cx), ui.Y(top + 262), 110 * s);
                    ui.center(c, (cur + 1) + "P · 第 " + (round + 1) + " 轮 · " + total(cur) + " 分", cx, top + 312, 36, CARD_INK);
                    hint = "按 OK 继续";
                    break;
                }
            }
            cardButton(c, top + ch - 135, hint, 0xFF4CAF50);
            String mu = "▲ 音乐 " + (musicOn ? "开" : "关"), so = "▼ 音效 " + (soundOn ? "开" : "关");
            if (state == PAUSE) ui.hints(c, top + ch - 48, "◀ 重新开始", mu, so, "返回 退出");
            else if (state == TITLE) ui.hints(c, top + ch - 48, "◀ ▶ 人数", mu, so);
            else ui.hints(c, top + ch - 48, mu, so);
            ui.endCard(c);
        }

        private void ranking(Canvas c, float y) {
            for (int i = 0; i < players; i++) {
                float ry = y + i * 50;
                soft(c, W / 2 - 300, ry - 22, W / 2 + 300, ry + 24, i == cur ? Toon.light(PCOL[i], 0.65f) : 0xFFF3ECE8);
                critterIcon(c, i, W / 2 - 250, ry + 22, 46);
                ui.label(c, (i + 1) + "P", W / 2 - 215, ry + 12, 32, Toon.dark(PCOL[i], 0.8f), 0, Paint.Align.LEFT);
                ui.label(c, total(i) + " 分", W / 2 + 270, ry + 12, 32, Toon.OUTLINE, 0, Paint.Align.RIGHT);
            }
        }

        /** 结算表：每人每轮的分数 + 总分。 */
        private void drawTable(Canvas c, float top, float width) {
            float x0 = W / 2 - width / 2, nameW = 170, totW = 160, rowH = 56;
            float cell = (width - nameW - totW) / ROUNDS;
            for (int r = 0; r <= players; r++) {
                float y = top + r * rowH;
                soft(c, x0, y, x0 + width, y + rowH - 4, r % 2 == 0 ? 0xFFF3ECE8 : 0xFFFBF7F5);
                float ty = y + rowH * 0.64f;
                if (r == 0) ui.center(c, "轮", x0 + nameW / 2, ty, 30, CARD_INK);
                else {
                    critterIcon(c, r - 1, x0 + nameW / 2 - 34, y + rowH - 8, 46);
                    ui.label(c, r + "P", x0 + nameW / 2 - 4, ty, 30, Toon.dark(PCOL[r - 1], 0.8f), 0, Paint.Align.LEFT);
                }
                for (int k = 0; k < ROUNDS; k++)
                    ui.center(c, r == 0 ? String.valueOf(k + 1) : String.valueOf(roundScore[r - 1][k]), x0 + nameW + cell * (k + 0.5f), ty, 30, r == 0 ? CARD_INK : Toon.OUTLINE);
                ui.center(c, r == 0 ? "总分" : String.valueOf(total(r - 1)), x0 + width - totW / 2, ty, 30, 0xFFFF7043);
            }
        }
    }
}
