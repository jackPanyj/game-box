package com.jack.tvpenalty;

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
 * 点球大战：小熊队（我们）对企鹅队（电脑），轮流踢点球。
 * 我们踢：瞄准圈来回晃，按 OK 定方向；力量条一涨一落，再按 OK 定力量。力量太小容易被扑，太大会飞过横梁。
 * 我们守：看准企鹅要踢哪边，在球到之前按 ◀ ▶ 扑左右，▲ 原地跳起，OK / ▼ 站中间。
 * 每队 5 球，提前分出胜负就结束；5 球打平就一球一球地决胜。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：瞄准圈和力量条晃得慢、瞄准圈不会跑出球门、电脑门将更常扑错、电脑射门更常偏、我们扑救范围更大，战绩单独记。
 */
public class PenaltyActivity extends Activity {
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
        private static final float GX = 800, GHW = 360, GTOP = 230, GBOT = 520, SPOT_X = 800, SPOT_Y = 790;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        // 一脚球的阶段
        private static final int INTRO = 0, AIM = 1, POWER = 2, RUN = 3, FLIGHT = 4, RESULT = 5;
        // 结果
        private static final int R_NONE = 0, R_GOAL = 1, R_SAVE = 2, R_WIDE = 3, R_OVER = 4, R_POST = 5, R_POST_IN = 6;
        private static final int MAXK = 40;

        static final class Bit { float x, y, vx, vy, rot, vr, life, max; int color; boolean confetti; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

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
        private final String winsKey = baby ? "wins_baby" : "wins";
        private final String streakKey = baby ? "streak_baby" : "streak";

        private int state = TITLE, wins, streak, bestStreak;
        private final int[] pk = new int[MAXK], ck = new int[MAXK];   // 0 未踢 1 进 2 没进
        private int pTaken, cTaken, pGoals, cGoals;
        private boolean playerWon, decidedEarly;
        private float time, cardT, shake, scorePulseP, scorePulseC;

        // 当前这一脚
        private boolean playerShoots;
        private int phase, result, keeperDir, pressDir = -2;
        private float phaseT, aimT, powerT, lockU, lockV, power, targetU, targetV, flightTime, pressAt, kickAt;
        private float ballX = SPOT_X, ballY = SPOT_Y, ballR = 30, ballRot, afterT;
        private float bounceVx, bounceVy, keeperU, keeperDive, keeperDiveT, celebrate, crowdCheer, netT = 9, netU, netV;
        private float bannerT;
        private Shader sky, grass;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("penalty", Context.MODE_PRIVATE);
            wins = prefs.getInt(winsKey, 0);
            bestStreak = prefs.getInt(streakKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            for (int i = 0; i < MAXK; i++) { pk[i] = 0; ck[i] = 0; }
            pTaken = cTaken = pGoals = cGoals = 0;
            decidedEarly = false;
            bits.clear(); pops.clear();
            state = PLAY;
            startKick(true);
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void startKick(boolean player) {
            playerShoots = player;
            phase = INTRO; phaseT = 0; bannerT = 0;
            result = R_NONE;
            ballX = SPOT_X; ballY = SPOT_Y; ballR = 30; ballRot = 0;
            keeperU = 0; keeperDive = 0; keeperDiveT = 0; keeperDir = 0;
            pressDir = -2; celebrate = 0;
            aimT = random.nextFloat() * 2; powerT = 0;
            sound(Sfx.WHISTLE);
        }

        private void finishKick() {
            boolean goal = result == R_GOAL || result == R_POST_IN;
            if (playerShoots) { pk[pTaken++] = goal ? 1 : 2; if (goal) { pGoals++; scorePulseP = 1; } }
            else { ck[cTaken++] = goal ? 1 : 2; if (goal) { cGoals++; scorePulseC = 1; } }
            // 判断是否已经分出胜负
            int over = 0;
            if (pTaken <= 5 && cTaken <= 5) {   // 前 5 轮：对方剩下的全进也追不上就提前结束
                if (pGoals > cGoals + (5 - cTaken)) over = 1;
                else if (cGoals > pGoals + (5 - pTaken)) over = 2;
                if (over != 0 && (pTaken < 5 || cTaken < 5)) decidedEarly = true;
            }
            if (over == 0 && pTaken == cTaken && pTaken >= 5 && pGoals != cGoals) over = pGoals > cGoals ? 1 : 2;
            if (pTaken >= MAXK - 1 && cTaken >= MAXK - 1 && over == 0) over = pGoals >= cGoals ? 1 : 2;
            if (over != 0) { endMatch(over == 1); return; }
            startKick(!playerShoots);
            if (pTaken == 5 && cTaken == 5 && playerShoots) pop(800, 360, "平局！一球决胜负", Color.rgb(255, 213, 79), 60);
        }

        private void endMatch(boolean won) {
            playerWon = won;
            state = OVER;
            cardT = -0.4f;
            if (won) {
                wins++; streak++;
                bestStreak = Math.max(bestStreak, streak);
                prefs.edit().putInt(winsKey, wins).putInt(streakKey, bestStreak).apply();
                sound(Sfx.WIN);
                crowdCheer = 1.5f;
                confetti(140);
            } else {
                streak = 0;
                sound(Sfx.OVER);
            }
            if (music != null) music.pause();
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
            if (state == OVER) { state = TITLE; cardT = 0; return false; }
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
                if (playerShoots) {
                    if (!isOk(k)) return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                            || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
                    if (phase == AIM) {
                        lockU = aimU(); lockV = aimV();
                        phase = POWER; phaseT = 0; powerT = 0;
                        sound(Sfx.LOCK);
                    } else if (phase == POWER) {
                        power = powerNow();
                        phase = RUN; phaseT = 0;
                        sound(Sfx.LOCK);
                    }
                    return true;
                }
                // 守门：在球到之前选方向
                int d = -2;
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) d = -1;
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) d = 1;
                else if (k == KeyEvent.KEYCODE_DPAD_UP) d = 2;   // 原地跳
                else if (k == KeyEvent.KEYCODE_DPAD_DOWN || isOk(k)) d = 0;
                if (d == -2) return false;
                if (pressDir == -2 && (phase == RUN || phase == FLIGHT)) {
                    pressDir = d; pressAt = time;
                    keeperDir = d; keeperDiveT = 0.0001f;
                    sound(Sfx.DIVE);
                }
                return true;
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

        // ------------------------------------------------------------ 瞄准 / 力量（来回晃，带缓动）

        private static float pingPong(float t) {
            float ph = ((t % 2f) + 2f) % 2f;
            return ph < 1 ? -1 + 2 * easeInOutCubic(ph) : 1 - 2 * easeInOutCubic(ph - 1);
        }

        private float aimU() { return pingPong(aimT / (baby ? 1.5f : 0.95f)) * (baby ? 0.92f : 1.12f); }

        private float aimV() {
            float p = pingPong(aimT / (baby ? 2.3f : 1.45f) + 0.5f);
            return baby ? 0.5f + 0.32f * p : 0.55f + 0.53f * p;
        }

        private float powerNow() { return 0.5f + 0.5f * pingPong(powerT / (baby ? 1.0f : 0.62f) - 0.5f); }

        private boolean powerGood(float p) { return p >= 0.4f && p <= (baby ? 0.95f : 0.86f); }

        private float goalX(float u) { return GX + u * GHW; }

        private float goalY(float v) { return GBOT - v * (GBOT - GTOP); }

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
                Bit b = it.next(); b.life -= dt;
                b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                if (b.confetti) { b.vy += (180 - b.vy) * Math.min(1, dt * 2); b.vx *= (1 - dt * 0.8f); }
                else b.vy += 900 * dt;
                if (b.life <= 0) it.remove();
            }
            shake = Math.max(0, shake - dt);
            scorePulseP = Math.max(0, scorePulseP - dt * 3);
            scorePulseC = Math.max(0, scorePulseC - dt * 3);
            crowdCheer = Math.max(0, crowdCheer - dt * 0.6f);
            netT += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            bannerT += dt;
            if (state != PLAY) {
                if (state == TITLE) aimT += dt;   // 开始画面里瞄准圈也晃晃
                return;
            }
            phaseT += dt;
            if (keeperDiveT > 0) keeperDiveT += dt;
            switch (phase) {
                case INTRO:
                    if (phaseT > 1.3f) {
                        phaseT = 0;
                        if (playerShoots) { phase = AIM; aimT = random.nextFloat() * 2; }
                        else cpuPrepare();
                    }
                    break;
                case AIM: aimT += dt; break;
                case POWER: powerT += dt; break;
                case RUN:
                    if (playerShoots && phaseT >= 0.45f) playerKick();
                    else if (!playerShoots && phaseT >= cpuRunTime()) cpuKick();
                    break;
                case FLIGHT: updateFlight(dt); break;
                case RESULT:
                    updateAfter(dt);
                    if (phaseT > 2.2f) finishKick();
                    break;
            }
        }

        private float cpuRunTime() { return baby ? 1.9f : 1.25f; }

        private void cpuPrepare() {
            // 电脑选一个方向；有时会踢偏（宝宝模式更常踢偏）
            targetU = (random.nextFloat() * 2 - 1) * 0.85f;
            targetV = 0.15f + random.nextFloat() * 0.7f;
            if (random.nextFloat() < (baby ? 0.25f : 0.1f)) {
                if (random.nextBoolean()) targetU = Math.signum(targetU + 0.001f) * (1.1f + random.nextFloat() * 0.12f);
                else targetV = 1.1f + random.nextFloat() * 0.1f;
            }
            power = 0.65f;
            phase = RUN; phaseT = 0;
        }

        private void playerKick() {
            float u = lockU, v = lockV, p = power;
            float over = baby ? 0.95f : 0.86f;
            if (p > over) v += (p - over) * 4.5f;   // 太用力：往上飞
            if (p < 0.25f) v *= 0.6f;                // 太轻：贴地慢慢滚
            targetU = u; targetV = v;
            flightTime = 0.95f - 0.45f * p;
            // 电脑门将：猜对方向的概率（宝宝模式经常扑错）
            int zone = u < -0.33f ? -1 : u > 0.33f ? 1 : 0;
            float right = baby ? 0.15f : 0.4f;
            if (random.nextFloat() < right) keeperDir = zone;
            else { int[] other = new int[2]; int n = 0; for (int d = -1; d <= 1; d++) if (d != zone) other[n++] = d; keeperDir = other[random.nextInt(2)]; }
            keeperDiveT = 0.0001f;
            kickAt = time;
            phase = FLIGHT; phaseT = 0;
            shake = 0.08f;
            sound(Sfx.KICK);
        }

        private void cpuKick() {
            flightTime = baby ? 1.05f : 0.75f;
            kickAt = time;
            phase = FLIGHT; phaseT = 0;
            shake = 0.08f;
            sound(Sfx.KICK);
        }

        private void updateFlight(float dt) {
            float t = Math.min(1, phaseT / flightTime);
            float e = 0.35f * t + 0.65f * easeOutCubic(t);
            float tx = goalX(targetU), ty = goalY(targetV);
            float arc = (float) Math.sin(Math.PI * t) * (40 + 90 * Math.min(1, targetV));
            ballX = SPOT_X + (tx - SPOT_X) * e;
            ballY = SPOT_Y + (ty - SPOT_Y) * e - arc * (1 - e) * 0.6f;
            ballR = 30 + (14 - 30) * e;
            ballRot += dt * 900 * (1 - t * 0.5f);
            if (t >= 1) resolve();
        }

        /** 门将在球到的那一刻能扑到哪里。 */
        private boolean keeperReaches(float u, float v) {
            if (playerShoots) {   // 电脑门将
                float weak = power < 0.3f ? 0.3f : 0;
                if (keeperDir == 0) return Math.abs(u) < 0.38f + weak && v < 1.0f;
                float ku = keeperDir * 0.6f;
                return Math.abs(u - ku) < 0.42f + weak && v < 0.85f;
            }
            float extra = baby ? 0.18f : 0;
            if (pressDir == -2) return Math.abs(u) < 0.28f + extra && v < 0.6f;
            float prog = Math.max(0, Math.min(1, (kickAt + flightTime - pressAt + 0.05f) / 0.3f));
            if (pressDir == 0) return Math.abs(u) < 0.36f + extra && v < 0.75f;
            if (pressDir == 2) return Math.abs(u) < 0.36f + extra && v < 1.02f && prog > 0.4f;
            float ku = pressDir * 0.6f * easeOutCubic(prog);
            return Math.abs(u - ku) < 0.42f + extra && v < 0.9f + extra * 0.3f;
        }

        private void resolve() {
            float u = targetU, v = targetV, au = Math.abs(u);
            phase = RESULT; phaseT = 0; afterT = 0;
            boolean postHit = (au >= 0.97f && au <= 1.05f && v <= 1.05f) || (v >= 0.97f && v <= 1.05f && au <= 1.05f);
            if (au > 1.05f) result = R_WIDE;
            else if (v > 1.05f) result = R_OVER;
            else if (postHit) result = random.nextFloat() < 0.35f ? R_POST_IN : R_POST;
            else if (keeperReaches(u, v)) result = R_SAVE;
            else result = R_GOAL;
            boolean goodForUs = playerShoots == (result == R_GOAL || result == R_POST_IN);
            switch (result) {
                case R_GOAL: case R_POST_IN:
                    netT = 0; netU = u; netV = Math.min(0.95f, v);
                    if (result == R_POST_IN) { sound(Sfx.POST); pop(800, 200, "碰柱进啦！", Color.rgb(255, 213, 79), 56); }
                    sound(Sfx.NET);
                    bounceVx = 0; bounceVy = 0;
                    break;
                case R_SAVE:
                    sound(Sfx.SAVE);
                    bounceVx = (u >= 0 ? 1 : -1) * (300 + random.nextFloat() * 200); bounceVy = -260;
                    break;
                case R_POST:
                    sound(Sfx.POST);
                    shake = 0.15f;
                    bounceVx = -Math.signum(u) * 200; bounceVy = 380;
                    if (v >= 0.97f && au <= 1.05f) { bounceVx = (random.nextFloat() - 0.5f) * 300; bounceVy = 400; }
                    break;
                default:
                    bounceVx = Math.signum(u) * 160; bounceVy = result == R_OVER ? -200 : 0;
                    break;
            }
            if (goodForUs) {
                crowdCheer = 1.2f;
                sound(Sfx.CHEER);
                celebrate = 0.0001f;
                if (playerShoots) { confetti(60); pop(800, 150, result == R_POST_IN ? "进球！" : "进球啦！", Color.rgb(178, 255, 89), 84); }
                else pop(800, 150, result == R_SAVE ? "扑住啦！好厉害！" : (result == R_WIDE || result == R_OVER) ? "企鹅踢偏啦！" : "打在门柱上！", Color.rgb(178, 255, 89), 70);
            } else {
                sound(Sfx.AWW);
                String s;
                if (playerShoots) s = result == R_SAVE ? "被扑住了，差一点点！" : result == R_POST ? "打在门柱上啦！" : "哎呀，偏了一点点";
                else s = "企鹅进球了，下次扑住它！";
                pop(800, 150, s, Color.WHITE, 60);
            }
        }

        private void updateAfter(float dt) {
            afterT += dt;
            if (result == R_GOAL || result == R_POST_IN) {
                // 球钻进网里，往下落再弹两下
                float t = Math.min(1, afterT / 0.6f);
                float gy = goalY(netV), floor = GBOT - 18;
                ballY = gy + (floor - gy) * easeOutBounce(t);
                ballR = 14 - 2 * easeOutCubic(t);
                ballRot += dt * 200 * (1 - t);
            } else {
                ballX += bounceVx * dt; ballY += bounceVy * dt;
                bounceVy += 700 * dt;
                bounceVx *= (1 - dt * 0.8f);
                if (ballY > 620 && bounceVy > 0) { ballY = 620; bounceVy *= -0.45f; }
                ballRot += dt * bounceVx * 2;
            }
            if (celebrate > 0) celebrate += dt;
        }

        private void confetti(int n) {
            int[] cols = {Color.rgb(255, 82, 82), Color.rgb(255, 213, 79), Color.rgb(105, 240, 174), Color.rgb(64, 196, 255), Color.rgb(234, 128, 252)};
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = new Bit();
                b.x = random.nextFloat() * 1600; b.y = -20 - random.nextFloat() * 200;
                b.vx = (random.nextFloat() - 0.5f) * 200; b.vy = 100 + random.nextFloat() * 150;
                b.vr = (random.nextFloat() - 0.5f) * 720;
                b.max = b.life = 2.5f + random.nextFloat() * 1.5f; b.color = cols[i % cols.length]; b.confetti = true;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.8f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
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
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, Y(200), Color.rgb(25, 32, 72), Color.rgb(57, 73, 171), Shader.TileMode.CLAMP);
                grass = new LinearGradient(0, Y(450), 0, h, Color.rgb(102, 187, 106), Color.rgb(46, 125, 50), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(460), paint);
            paint.setShader(null);
            drawCrowd(c, w);
            // 广告牌
            paint.setColor(Color.rgb(21, 101, 192));
            c.drawRect(0, Y(410), w, Y(462), paint);
            text.setTextSize(30 * s);
            for (int i = 0; i < 6; i++) {
                text.setColor(i % 2 == 0 ? Color.rgb(255, 213, 79) : Color.WHITE);
                c.drawText(i % 2 == 0 ? "加油 ⚽" : "小熊 vs 企鹅", X(140 + i * 270), Y(446), text);
            }
            // 草地 + 条纹
            paint.setColor(Color.WHITE);
            paint.setShader(grass);
            c.drawRect(0, Y(460), w, h, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(28, 255, 255, 255));
            for (int i = -6; i <= 6; i += 2) {
                path.reset();
                path.moveTo(X(800 + i * 130), Y(460)); path.lineTo(X(800 + (i + 1) * 130), Y(460));
                path.lineTo(X(800 + (i + 1) * 330), Y(900)); path.lineTo(X(800 + i * 330), Y(900)); path.close();
                c.drawPath(path, paint);
            }
            // 禁区线
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(200, 255, 255, 255));
            path.reset();
            path.moveTo(X(330), Y(522)); path.lineTo(X(1270), Y(522));
            path.moveTo(X(330), Y(522)); path.lineTo(X(180), Y(700)); path.lineTo(X(1420), Y(700)); path.lineTo(X(1270), Y(522));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            rect.set(X(SPOT_X - 16), Y(SPOT_Y + 18), X(SPOT_X + 16), Y(SPOT_Y + 30));
            c.drawOval(rect, paint);

            boolean inNet = state == PLAY && phase == RESULT && (result == R_GOAL || result == R_POST_IN);
            drawNet(c);
            if (inNet) drawBall(c);
            drawKeeper(c);
            drawPosts(c);
            // 影子：守门时宝宝模式提前提示企鹅要踢的位置
            if (state == PLAY && !playerShoots && phase == RUN) {
                float lead = baby ? 0.9f : 0.25f, left = cpuRunTime() - phaseT;
                if (left < lead) {
                    float a = 1 - left / lead;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6 * s);
                    paint.setColor(Color.argb((int) ((baby ? 200 : 90) * a), 255, 235, 59));
                    float tx = goalX(Math.max(-1.1f, Math.min(1.1f, targetU))), ty = goalY(Math.min(1.1f, targetV));
                    c.drawCircle(X(tx), Y(ty), (60 - 30 * easeOutCubic(a)) * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            if (state == PLAY || state == TITLE) drawShooter(c);
            if (!inNet) drawBall(c);
            if (state == PLAY && playerShoots && (phase == AIM || phase == POWER || phase == RUN)) drawAim(c);
            if (state == TITLE) drawTitleAim(c);
            if (state == PLAY && !playerShoots && (phase == RUN || phase == FLIGHT) && pressDir == -2) drawKeepHint(c);

            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 2));
                paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.save();
                c.translate(X(b.x), Y(b.y));
                c.rotate(b.rot);
                c.scale(1, (float) Math.abs(Math.cos(b.rot * 0.05)) + 0.2f);
                c.drawRect(-7 * s, -4 * s, 7 * s, 4 * s, paint);
                c.restore();
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.3f));
                float y = p.y - 50 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.7f ? 1 : 1 - (t - 0.7f) / 0.3f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.6f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 4 * s, Y(y) + 4 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            if (state == PLAY && phase == INTRO) drawBanner(c, w);
            if (state != TITLE) drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawCrowd(Canvas c, int w) {
            int[] cols = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(66, 165, 245), Color.rgb(255, 255, 255), Color.rgb(171, 71, 188), Color.rgb(255, 138, 101)};
            paint.setColor(Color.rgb(48, 40, 80));
            c.drawRect(0, Y(60), w, Y(412), paint);
            for (int row = 0; row < 6; row++) {
                float ry = 110 + row * 54;
                for (int i = 0; i < 30; i++) {
                    float x = (i * 56 + (row % 2) * 28) - 20;
                    int seed = row * 31 + i;
                    float jump = 0;
                    if (crowdCheer > 0) jump = Math.abs((float) Math.sin(time * (7 + seed % 4) + seed)) * 18 * Math.min(1, crowdCheer);
                    else jump = Math.abs((float) Math.sin(time * 2 + seed)) * 3;
                    paint.setColor(cols[seed % cols.length]);
                    rect.set(X(x - 20), Y(ry - jump + 4), X(x + 20), Y(ry + 40 - jump));
                    c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                    paint.setColor(seed % 3 == 0 ? Color.rgb(141, 110, 99) : Color.rgb(255, 224, 178));
                    c.drawCircle(X(x), Y(ry - jump - 6), 14 * s, paint);
                    if (crowdCheer > 0 && seed % 5 == 0) {   // 举起小旗子
                        paint.setColor(cols[(seed + 2) % cols.length]);
                        c.drawRect(X(x + 16), Y(ry - jump - 40), X(x + 19), Y(ry - jump), paint);
                        rect.set(X(x + 19), Y(ry - jump - 40), X(x + 44), Y(ry - jump - 24));
                        c.drawRect(rect, paint);
                    }
                }
            }
        }

        private void drawNet(Canvas c) {
            float l = GX - GHW, r = GX + GHW, inset = 40, depthTop = 26;
            // 网后面的阴影
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(l + inset), Y(GTOP + depthTop), X(r - inset), Y(GBOT));
            c.drawRect(rect, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f * s);
            paint.setColor(Color.argb(170, 255, 255, 255));
            // 网格：进球时以落点为中心泛起涟漪
            int nx = 24, ny = 10;
            float ix = goalX(netU), iy = goalY(netV);
            for (int j = 0; j <= ny; j++) {
                path.reset();
                for (int i = 0; i <= nx; i++) {
                    float x = l + inset + (r - l - inset * 2) * i / nx, y = GTOP + depthTop + (GBOT - GTOP - depthTop) * j / ny;
                    float[] d = ripple(x, y, ix, iy);
                    if (i == 0) path.moveTo(X(x + d[0]), Y(y + d[1])); else path.lineTo(X(x + d[0]), Y(y + d[1]));
                }
                c.drawPath(path, paint);
            }
            for (int i = 0; i <= nx; i++) {
                path.reset();
                for (int j = 0; j <= ny; j++) {
                    float x = l + inset + (r - l - inset * 2) * i / nx, y = GTOP + depthTop + (GBOT - GTOP - depthTop) * j / ny;
                    float[] d = ripple(x, y, ix, iy);
                    if (j == 0) path.moveTo(X(x + d[0]), Y(y + d[1])); else path.lineTo(X(x + d[0]), Y(y + d[1]));
                }
                c.drawPath(path, paint);
            }
            // 侧网
            for (int sd = -1; sd <= 1; sd += 2) {
                float px = sd < 0 ? l : r, qx = sd < 0 ? l + inset : r - inset;
                for (int k = 0; k <= 4; k++) {
                    float f = k / 4f;
                    c.drawLine(X(px + (qx - px) * f), Y(GTOP + depthTop * f), X(px + (qx - px) * f), Y(GBOT), paint);
                }
                c.drawLine(X(px), Y(GTOP), X(qx), Y(GTOP + depthTop), paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        private final float[] rip = new float[2];

        private float[] ripple(float x, float y, float ix, float iy) {
            rip[0] = 0; rip[1] = 0;
            if (netT > 2.5f) return rip;
            float dx = x - ix, dy = y - iy, d = (float) Math.sqrt(dx * dx + dy * dy);
            // 衰减的波：离落点越近、时间越早，鼓得越厉害
            float amp = 22 * (float) Math.exp(-netT * 2.2f) * (float) Math.exp(-d / 260f);
            float wv = (float) Math.sin(d * 0.045f - netT * 14);
            float push = amp * (0.6f + 0.4f * wv);
            if (d > 1) { rip[0] = dx / d * push * 0.5f; rip[1] = dy / d * push * 0.5f - push * 0.3f; }
            return rip;
        }

        private void drawPosts(Canvas c) {
            float l = GX - GHW, r = GX + GHW, pw = 16;
            paint.setColor(Color.argb(70, 0, 0, 0));
            c.drawRect(X(l - pw / 2 + 6), Y(GTOP - pw / 2 + 6), X(r + pw / 2 + 6), Y(GTOP + pw / 2 + 6), paint);
            paint.setColor(Color.WHITE);
            c.drawRect(X(l - pw / 2), Y(GTOP - pw / 2), X(l + pw / 2), Y(GBOT), paint);
            c.drawRect(X(r - pw / 2), Y(GTOP - pw / 2), X(r + pw / 2), Y(GBOT), paint);
            c.drawRect(X(l - pw / 2), Y(GTOP - pw / 2), X(r + pw / 2), Y(GTOP + pw / 2), paint);
            paint.setColor(Color.rgb(207, 216, 220));
            c.drawRect(X(l + 2), Y(GTOP), X(l + pw / 2), Y(GBOT), paint);
            c.drawRect(X(r + 2), Y(GTOP), X(r + pw / 2), Y(GBOT), paint);
        }

        private void drawKeeper(Canvas c) {
            // 门将：我们踢时是企鹅，我们守时是小熊
            boolean bear = state == PLAY && !playerShoots;
            float dive = 0, dir = keeperDir;
            if (state == PLAY && keeperDiveT > 0 && (phase == FLIGHT || phase == RESULT || phase == RUN)) {
                dive = easeOutCubic(Math.min(1, keeperDiveT / 0.32f));
            }
            float sway = state == PLAY && (phase == FLIGHT || phase == RESULT) && keeperDiveT > 0 ? 0 : (float) Math.sin(time * 3) * 0.06f;
            float ku, kyOff, rot;
            if (dir == 2) { ku = 0; kyOff = -110 * (float) Math.sin(Math.min(1, keeperDiveT / 0.6f) * Math.PI); rot = 0; }
            else {
                ku = sway + dir * 0.6f * dive;
                kyOff = -60 * (float) Math.sin(dive * Math.PI) * (dir == 0 ? 0 : 1) - (dir == 0 ? 20 * dive : 0);
                rot = dir * 72 * dive;
            }
            if (dir != 0 && dir != 2 && dive >= 1) kyOff = 30;   // 扑出去以后躺在地上
            float kx = goalX(ku), ky = GBOT - 4 + kyOff;
            boolean holding = state == PLAY && phase == RESULT && result == R_SAVE;
            c.save();
            c.translate(X(kx), Y(ky));
            c.scale(s, s);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-60, -10, 60, 12);
            c.drawOval(rect, paint);
            c.rotate(rot, 0, -90);
            int jersey = bear ? Color.rgb(102, 187, 106) : Color.rgb(255, 202, 40);
            // 腿
            paint.setColor(bear ? Color.rgb(121, 85, 72) : Color.rgb(38, 50, 56));
            rect.set(-30, -60, -10, 0); c.drawRoundRect(rect, 8, 8, paint);
            rect.set(10, -60, 30, 0); c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(bear ? Color.rgb(93, 64, 55) : Color.rgb(255, 152, 0));
            rect.set(-38, -10, -6, 4); c.drawRoundRect(rect, 7, 7, paint);
            rect.set(6, -10, 38, 4); c.drawRoundRect(rect, 7, 7, paint);
            // 手臂：等着时张开，扑的时候举过头
            float armUp = dir == 2 ? 1 : dive;
            for (int sd = -1; sd <= 1; sd += 2) {
                float a = (float) Math.toRadians(sd < 0 ? 200 + 60 * armUp : -20 - 60 * armUp);
                float sx = sd * 40, sy = -135;
                float hx = sx + (float) Math.cos(a) * 70, hy = sy + (float) Math.sin(a) * 70;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(20);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(jersey);
                c.drawLine(sx, sy, hx, hy, paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                c.drawCircle(hx, hy, 17, paint);
                paint.setColor(Color.rgb(239, 83, 80));
                c.drawCircle(hx, hy, 9, paint);
            }
            // 身体
            paint.setColor(jersey);
            rect.set(-44, -160, 44, -55); c.drawRoundRect(rect, 26, 26, paint);
            text.setTextSize(40);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("1", 0, -92, text);
            // 头
            if (bear) {
                paint.setColor(Color.rgb(141, 110, 99));
                c.drawCircle(-32, -222, 16, paint); c.drawCircle(32, -222, 16, paint);
                c.drawCircle(0, -195, 44, paint);
                paint.setColor(Color.rgb(215, 204, 200));
                rect.set(-22, -192, 22, -160); c.drawOval(rect, paint);
                paint.setColor(Color.rgb(62, 39, 35));
                rect.set(-9, -188, 9, -176); c.drawOval(rect, paint);
            } else {
                paint.setColor(Color.rgb(38, 50, 56));
                c.drawCircle(0, -195, 44, paint);
                paint.setColor(Color.WHITE);
                rect.set(-32, -215, 32, -160); c.drawOval(rect, paint);
                paint.setColor(Color.rgb(255, 152, 0));
                path.reset(); path.moveTo(-10, -186); path.lineTo(10, -186); path.lineTo(0, -170); path.close();
                c.drawPath(path, paint);
            }
            boolean happy = holding || (state == PLAY && phase == RESULT && bear && result != R_GOAL && result != R_POST_IN);
            for (int sd = -1; sd <= 1; sd += 2) {
                float ex = sd * 16, ey = bear ? -205 : -198;
                if (happy) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4);
                    paint.setColor(Color.rgb(33, 33, 33));
                    rect.set(ex - 7, ey - 4, ex + 7, ey + 6); c.drawArc(rect, 180, 180, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else {
                    paint.setColor(Color.WHITE); c.drawCircle(ex, ey, 9, paint);
                    paint.setColor(Color.rgb(33, 33, 33)); c.drawCircle(ex + (ballX - kx) * 0.004f, ey + 1, 5, paint);
                }
            }
            paint.setColor(Color.argb(150, 255, 138, 128));
            c.drawCircle(-28, bear ? -182 : -178, 7, paint);
            c.drawCircle(28, bear ? -182 : -178, 7, paint);
            c.restore();
        }

        /** 射门的球员（从背后看）。 */
        private void drawShooter(Canvas c) {
            boolean bear = state != PLAY || playerShoots;
            float run = 0;
            if (state == PLAY && phase == RUN) run = playerShoots ? Math.min(1, phaseT / 0.45f) : Math.min(1, phaseT / cpuRunTime());
            if (state == PLAY && (phase == FLIGHT || phase == RESULT)) run = 1;
            float runE = easeInCubic(run);
            float x0 = 610, y0 = 900, x1 = 735, y1 = 830;
            float x = x0 + (x1 - x0) * runE, y = y0 + (y1 - y0) * runE;
            float bob = state == PLAY && phase == RUN ? (float) Math.abs(Math.sin(phaseT * 16)) * -10 : 0;
            if (celebrate > 0 && state == PLAY && phase == RESULT && ((result == R_GOAL || result == R_POST_IN) == playerShoots) && bear == playerShoots) {
                bob = -Math.abs((float) Math.sin(celebrate * 9)) * 50 * Math.max(0, 1 - celebrate / 2.2f);
            }
            float k = 1.15f;
            float kickLeg = state == PLAY && (phase == FLIGHT || (phase == RESULT && phaseT < 0.3f)) ? easeOutBack(Math.min(1, (time - kickAt) / 0.2f)) : 0;
            c.save();
            c.translate(X(x), Y(y + bob));
            c.scale(s * k, s * k);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-55, -bob / k - 8, 55, -bob / k + 12);
            c.drawOval(rect, paint);
            int fur = bear ? Color.rgb(141, 110, 99) : Color.rgb(38, 50, 56);
            int jersey = bear ? Color.rgb(229, 57, 53) : Color.rgb(30, 136, 229);
            // 腿（踢球的右腿往前甩）
            paint.setColor(fur);
            rect.set(-30, -60, -10, 0); c.drawRoundRect(rect, 8, 8, paint);
            c.save();
            c.rotate(-50 * kickLeg, 20, -55);
            rect.set(10, -60, 30, 0); c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.WHITE);
            rect.set(6, -12, 36, 6); c.drawRoundRect(rect, 7, 7, paint);
            c.restore();
            paint.setColor(Color.WHITE);
            rect.set(-36, -12, -6, 6); c.drawRoundRect(rect, 7, 7, paint);
            // 身体和球衣号码
            paint.setColor(jersey);
            rect.set(-46, -160, 46, -52); c.drawRoundRect(rect, 26, 26, paint);
            paint.setColor(fur);
            float armSwing = (float) Math.sin(time * (phase == RUN ? 16 : 2)) * (phase == RUN ? 25 : 4);
            for (int sd = -1; sd <= 1; sd += 2) {
                c.save();
                c.rotate(sd * (15 + armSwing * sd), sd * 44, -145);
                rect.set(sd * 44 - 10, -150, sd * 44 + 10, -90); c.drawRoundRect(rect, 10, 10, paint);
                c.restore();
            }
            text.setTextSize(50);
            text.setColor(Color.WHITE);
            c.drawText(bear ? "10" : "7", 0, -88, text);
            // 后脑勺
            if (bear) {
                paint.setColor(fur);
                c.drawCircle(-32, -222, 16, paint); c.drawCircle(32, -222, 16, paint);
                c.drawCircle(0, -195, 46, paint);
                paint.setColor(Color.rgb(121, 85, 72));
                c.drawCircle(-32, -222, 8, paint); c.drawCircle(32, -222, 8, paint);
            } else {
                paint.setColor(fur);
                c.drawCircle(0, -195, 46, paint);
                paint.setColor(Color.rgb(255, 152, 0));   // 从后面能看到一点嘴尖
                path.reset(); path.moveTo(36, -192); path.lineTo(54, -186); path.lineTo(36, -180); path.close();
                c.drawPath(path, paint);
            }
            c.restore();
        }

        private void drawBall(Canvas c) {
            float r = ballR;
            float shadowY = ballY + r * 0.9f;
            if (state == PLAY && phase == FLIGHT) {   // 飞在空中时影子贴着地面走
                float t = Math.min(1, phaseT / flightTime);
                shadowY = SPOT_Y + 28 + (GBOT - 4 - SPOT_Y - 28) * (0.35f * t + 0.65f * easeOutCubic(t));
            }
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(ballX - r), Y(shadowY - r * 0.25f), X(ballX + r), Y(shadowY + r * 0.25f));
            c.drawOval(rect, paint);
            c.save();
            c.translate(X(ballX), Y(ballY));
            c.rotate(ballRot);
            paint.setColor(Color.WHITE);
            c.drawCircle(0, 0, r * s, paint);
            paint.setColor(Color.rgb(38, 50, 56));
            path.reset();
            for (int i = 0; i < 5; i++) {
                double a = -Math.PI / 2 + i * Math.PI * 2 / 5;
                float px = (float) Math.cos(a) * r * 0.38f * s, py = (float) Math.sin(a) * r * 0.38f * s;
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            c.drawPath(path, paint);
            for (int i = 0; i < 5; i++) {
                double a = -Math.PI / 2 + i * Math.PI * 2 / 5 + Math.PI / 5;
                c.drawCircle((float) Math.cos(a) * r * 0.85f * s, (float) Math.sin(a) * r * 0.85f * s, r * 0.2f * s, paint);
            }
            c.restore();
            paint.setColor(Color.argb(110, 255, 255, 255));
            c.drawCircle(X(ballX - r * 0.35f), Y(ballY - r * 0.4f), r * 0.25f * s, paint);
        }

        private void drawAim(Canvas c) {
            float u = phase == AIM ? aimU() : lockU, v = phase == AIM ? aimV() : lockV;
            float x = goalX(u), y = goalY(v);
            boolean locked = phase != AIM;
            float pulse = locked ? 1 + 0.12f * (float) Math.sin(Math.min(1, phaseT * 4) * Math.PI) : 1;
            // 瞄准轨迹上淡淡的小点
            if (!locked) {
                for (int i = 1; i <= 5; i++) {
                    float t0 = aimT;
                    aimT -= i * 0.05f;
                    float px = goalX(aimU()), py = goalY(aimV());
                    aimT = t0;
                    paint.setColor(Color.argb(120 - i * 20, 255, 235, 59));
                    c.drawCircle(X(px), Y(py), (8 - i) * s, paint);
                }
            }
            float r = 42 * pulse;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7 * s);
            paint.setColor(locked ? Color.rgb(105, 240, 174) : Color.rgb(255, 235, 59));
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setStrokeWidth(4 * s);
            c.drawCircle(X(x), Y(y), r * 0.45f * s, paint);
            c.drawLine(X(x - r * 1.3f), Y(y), X(x - r * 0.6f), Y(y), paint);
            c.drawLine(X(x + r * 0.6f), Y(y), X(x + r * 1.3f), Y(y), paint);
            c.drawLine(X(x), Y(y - r * 1.3f), X(x), Y(y - r * 0.6f), paint);
            c.drawLine(X(x), Y(y + r * 0.6f), X(x), Y(y + r * 1.3f), paint);
            paint.setStyle(Paint.Style.FILL);
            // 力量条（球右边）
            if (phase == POWER || phase == RUN) {
                float p = phase == POWER ? powerNow() : power;
                float bx = 900, top = 600, bot = 840, bw = 40;
                float appear = easeOutBack(Math.min(1, (phase == POWER ? phaseT : 1) / 0.3f));
                c.save();
                c.scale(appear, appear, X(bx + bw / 2), Y(bot));
                paint.setColor(Color.argb(140, 0, 0, 0));
                rect.set(X(bx - 6), Y(top - 6), X(bx + bw + 6), Y(bot + 6));
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                // 绿色的好力量区
                float g0 = 0.4f, g1 = baby ? 0.95f : 0.86f;
                paint.setColor(Color.argb(110, 105, 240, 174));
                rect.set(X(bx), Y(bot - (bot - top) * g1), X(bx + bw), Y(bot - (bot - top) * g0));
                c.drawRect(rect, paint);
                paint.setColor(powerGood(p) ? Color.rgb(105, 240, 174) : p > g1 ? Color.rgb(255, 82, 82) : Color.rgb(255, 213, 79));
                rect.set(X(bx + 6), Y(bot - (bot - top) * p), X(bx + bw - 6), Y(bot));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                text.setTextSize(30 * s);
                text.setColor(Color.WHITE);
                c.drawText("力量", X(bx + bw / 2), Y(top - 20), text);
                c.restore();
            }
            // 提示
            String hint = phase == AIM ? "按 OK 定方向" : phase == POWER ? "再按 OK 定力量" : null;
            if (hint != null) {
                float k = easeOutBack(Math.min(1, phaseT / 0.3f));
                text.setTextSize(44 * s * k);
                text.setColor(Color.argb(140, 0, 0, 0));
                c.drawText(hint, X(803), Y(633), text);
                text.setColor(Color.WHITE);
                c.drawText(hint, X(800), Y(630), text);
            }
        }

        private void drawTitleAim(Canvas c) {
            float x = goalX(aimU()), y = goalY(aimV());
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * s);
            paint.setColor(Color.argb(160, 255, 235, 59));
            c.drawCircle(X(x), Y(y), 40 * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawKeepHint(Canvas c) {
            float k = easeOutBack(Math.min(1, phaseT / 0.3f));
            float y = 640;
            String[] keys = {"◀", "▲", "▶"};
            for (int i = 0; i < 3; i++) {
                float x = 650 + i * 150;
                float bob = (float) Math.sin(time * 6 + i) * 4;
                c.save();
                c.scale(k, k, X(x), Y(y));
                paint.setColor(Color.argb(150, 0, 0, 0));
                c.drawCircle(X(x), Y(y + bob), 42 * s, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(X(x), Y(y + bob), 36 * s, paint);
                text.setTextSize(40 * s);
                text.setColor(Color.rgb(55, 71, 79));
                c.drawText(keys[i], X(x), Y(y + bob + 14), text);
                c.restore();
            }
            text.setTextSize(40 * s * k);
            text.setColor(Color.WHITE);
            c.drawText("看准了就扑！", X(800), Y(570), text);
        }

        private void drawBanner(Canvas c, int w) {
            float t = Math.min(1, bannerT / 0.45f), out = phaseT > 1.0f ? easeInCubic(Math.min(1, (phaseT - 1.0f) / 0.3f)) : 0;
            float e = easeOutBack(t);
            float bx = -900 + 1700 * e + 1700 * out;
            String main, sub;
            boolean sudden = pTaken >= 5 && cTaken >= 5;
            int rd = Math.max(pTaken, cTaken) + (pTaken == cTaken ? 1 : 0);
            if (playerShoots) { main = "🐻 轮到小熊踢球"; sub = sudden ? "一球决胜负" : "第 " + rd + " 轮"; }
            else { main = "🐧 企鹅来踢了，小熊守门"; sub = sudden ? "一球决胜负" : "第 " + rd + " 轮"; }
            paint.setColor(Color.argb(220, playerShoots ? 198 : 21, playerShoots ? 40 : 101, playerShoots ? 40 : 192));
            rect.set(X(bx - 520), Y(560), X(bx + 520), Y(700));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            text.setTextSize(56 * s);
            text.setColor(Color.WHITE);
            c.drawText(main, X(bx), Y(628), text);
            text.setTextSize(34 * s);
            text.setColor(Color.rgb(255, 213, 79));
            c.drawText(sub, X(bx), Y(678), text);
        }

        private void pill(Canvas c, float x, float cy, String str, float size, int fg, float k, float pw) {
            text.setTextSize(size);
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, x + pw / 2, cy);
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(x, cy - ph / 2, x + pw, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变化时不晃
            c.drawText(str, x + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            float size = h * 0.038f, cy = h * 0.06f;
            String a = "🐻 小熊 " + pGoals, b = "企鹅 " + cGoals + " 🐧";
            float wa = pw("🐻 小熊 88", size), wb = pw("企鹅 88 🐧", size);
            float gap = size * 0.8f;
            pill(c, w / 2f - gap / 2 - wa, cy, a, size, Color.rgb(255, 138, 128), 1 + 0.12f * (float) Math.sin(scorePulseP * Math.PI), wa);
            pill(c, w / 2f + gap / 2, cy, b, size, Color.rgb(129, 212, 250), 1 + 0.12f * (float) Math.sin(scorePulseC * Math.PI), wb);
            text.setTextSize(size);
            text.setColor(Color.WHITE);
            c.drawText(":", w / 2f, cy + size * 0.34f, text);
            // 每一脚的记录：绿勾 / 红叉 / 空圈
            int shown = Math.max(5, Math.max(pTaken, cTaken) + (pTaken == cTaken ? 0 : 0));
            int start = Math.max(0, shown - 7);
            float dr = size * 0.32f, dy = cy + size * 1.5f;
            for (int team = 0; team < 2; team++) {
                int[] arr = team == 0 ? pk : ck;
                for (int i = start; i < shown; i++) {
                    int slot = i - start;
                    float x = team == 0 ? w / 2f - gap / 2 - dr * 1.4f - slot * dr * 2.6f : w / 2f + gap / 2 + dr * 1.4f + slot * dr * 2.6f;
                    int v = arr[i];
                    paint.setColor(v == 1 ? Color.rgb(105, 240, 174) : v == 2 ? Color.rgb(255, 82, 82) : Color.argb(90, 255, 255, 255));
                    c.drawCircle(x, dy, dr, paint);
                }
            }
            float left = w * 0.03f, right = w * 0.97f;
            String ws = "赢了 " + wins + " 场";
            float ww = Math.max(pw("赢了 888 场", size), pw(ws, size));
            pill(c, right - ww, cy, ws, size, Color.rgb(255, 213, 79), 1, ww);
            int rd = Math.max(1, Math.max(pTaken, cTaken) + (pTaken == cTaken ? 1 : 0));
            boolean sudden = pTaken >= 5 && cTaken >= 5;
            String rs = sudden ? "决胜球" : "第 " + Math.min(5, rd) + " / 5 轮";
            pill(c, left, cy, rs, size, Color.WHITE, 1, pw("第 8 / 5 轮", size));
            if (baby) pill(c, left, cy + size * 2, "👶 宝宝模式", size, Color.rgb(255, 205, 210), 1, pw("👶 宝宝模式", size));
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.54f, ch = h * 0.58f, cx = w / 2f, cy = h * 0.52f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 20, 50, 40));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(178, 255, 89);
            if (state == TITLE) {
                title = "点球大战"; sub = "🐻 小熊队  对  企鹅队 🐧";
                l1 = "踢球：按 OK 定方向，再按 OK 定力量（绿色最好）";
                l2 = "守门：看准了按 ◀ ▶ 扑球，▲ 跳起来，OK 站中间";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "小熊 " + pGoals + " : " + cGoals + " 企鹅";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (playerWon) {
                title = "🏆 小熊队赢啦！"; tc = Color.rgb(255, 213, 79); sub = pGoals + " : " + cGoals + (decidedEarly ? " · 提前锁定胜局" : "");
                l1 = "一共赢了 " + wins + " 场 · 最多连赢 " + bestStreak + " 场"; hint = "按 OK 再踢一场";
            } else {
                title = "差一点点！"; tc = Color.WHITE; sub = pGoals + " : " + cGoals;
                l1 = "企鹅队这次运气好，下次一定能赢！"; hint = "真棒，按 OK 再来一次吧！";
            }
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER ? 0.06f : 0.042f));
            c.drawText(sub, cx, y + ch * 0.36f, text);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.49f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.58f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.7f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
