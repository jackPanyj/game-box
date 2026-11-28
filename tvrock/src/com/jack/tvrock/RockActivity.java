package com.jack.tvrock;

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
 * 陨石大作战：开着小飞船在太空里打陨石。
 * ◀ ▶ 转向（带缓动），按住 ▲ 喷火前进（有惯性，松开慢慢停），OK 发射，▼ 瞬间传送到别处。
 * 飞出屏幕会从另一边回来。大陨石打中裂成两块中陨石，中的裂成两块小的，小的变成星星。
 * 偶尔有小飞碟飘过，打中加 200 分。陨石全打完进入下一波。
 * 宝宝模式：陨石更少更慢、5 条命、飞船外面有一层泡泡保护罩（被撞一次就破，8 秒后长回来），飞碟不发射，最高分单独记。
 */
public class RockActivity extends Activity {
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

    // 手柄：十字键（HAT）和左摇杆转成方向键按下 / 抬起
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
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, MARGIN = 90;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final float[] RAD = {78, 46, 26};
        private static final int[] PTS = {20, 50, 100};
        private static final int[] ROCK_COL = {Color.rgb(161, 136, 127), Color.rgb(188, 170, 164), Color.rgb(176, 190, 197)};
        private static final int[] ROCK_DARK = {Color.rgb(109, 76, 65), Color.rgb(141, 110, 99), Color.rgb(120, 144, 156)};
        private static final float WARP_OUT = 0.25f, WARP_IN = 0.4f;

        static final class Rock { int size; float x, y, vx, vy, rot, vr, born, flash; final float[] shape = new float[10]; }
        static final class Bullet { boolean on; float x, y, vx, vy, life; }
        static final class Orb { float x, y, vx, vy, life; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final boolean baby = KidCare.baby();
        private final ArrayList<Rock> rocks = new ArrayList<>();
        private final Bullet[] bullets = new Bullet[5];
        private final ArrayList<Orb> orbs = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Bit> bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final float[] starX = new float[90], starY = new float[90], starP = new float[90], starZ = new float[90];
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
        private final String bestKey = baby ? "best_baby" : "best";
        private final int maxLives = baby ? 5 : 3;

        private int state = TITLE, score, best, lives, wave, popped, nextLife;
        private boolean leftHeld, rightHeld, upHeld;
        // 飞船
        private float sx = W / 2, sy = H / 2, svx, svy, ang, angV, thrustK, invuln, fireT = 9;
        private boolean dead;
        private float deadT, warpT = -1, warpCool, warpX, warpY, overDelay = -1;
        private boolean shieldOn;
        private float shieldT, shieldPop = 9;
        // 小飞碟
        private boolean ufoOn;
        private float ufoX, ufoY0, ufoDir, ufoT, ufoSpawn, ufoShot, ufoHum;
        private float time, cardT, shake, scorePulse, lifePulse, shownScore, bannerT = 9, nextWaveT = -1;
        private Shader sky;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("rock", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，分数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < bullets.length; i++) bullets[i] = new Bullet();
            for (int i = 0; i < starX.length; i++) {
                starX[i] = random.nextFloat() * W; starY[i] = random.nextFloat() * H;
                starP[i] = random.nextFloat() * 6; starZ[i] = 0.3f + random.nextFloat() * 0.7f;
            }
            for (int i = 0; i < 5; i++) addRock(0, random.nextFloat() * W, random.nextFloat() * H, 1);   // 开始画面后面飘着几块
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            score = 0; shownScore = 0; lives = maxLives; popped = 0; newRecord = false;
            nextLife = baby ? 3000 : 5000;
            rocks.clear(); orbs.clear(); bits.clear(); pops.clear();
            for (Bullet b : bullets) b.on = false;
            resetShip();
            invuln = 2.0f;
            shieldOn = baby; shieldT = 0;
            ufoOn = false;
            overDelay = -1; nextWaveT = -1;
            startWave(1);
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void resetShip() {
            sx = W / 2; sy = H / 2; svx = svy = 0; ang = 0; angV = 0; thrustK = 0;
            dead = false; warpT = -1; warpCool = 0;
        }

        private int waveRocks(int w) { return baby ? Math.min(5, 2 + (w - 1) / 2) : Math.min(10, 3 + w); }

        private void startWave(int w) {
            wave = w;
            int n = waveRocks(w);
            for (int i = 0; i < n; i++) {
                float x, y;
                int tries = 0;
                do {   // 离飞船远一点再放
                    if (random.nextBoolean()) { x = random.nextFloat() * W; y = random.nextBoolean() ? -40 : H + 40; }
                    else { x = random.nextBoolean() ? -40 : W + 40; y = random.nextFloat() * H; }
                    tries++;
                } while (tries < 20 && dist(x, y, sx, sy) < 380);
                addRock(0, x, y, 1);
            }
            ufoSpawn = 14 + random.nextFloat() * 10;
            bannerT = 0;
        }

        private float speedK() { return (baby ? 0.6f : 1f) * (1 + 0.06f * Math.min(8, wave - 1)); }

        private Rock addRock(int size, float x, float y, float k) {
            Rock r = new Rock();
            r.size = size; r.x = x; r.y = y;
            double a = random.nextFloat() * Math.PI * 2;
            float lo = size == 0 ? 40 : size == 1 ? 70 : 100, hi = size == 0 ? 80 : size == 1 ? 125 : 170;
            float sp = (lo + random.nextFloat() * (hi - lo)) * speedK() * k;
            r.vx = (float) Math.cos(a) * sp; r.vy = (float) Math.sin(a) * sp;
            r.rot = random.nextFloat() * 360; r.vr = (random.nextFloat() - 0.5f) * 60;
            for (int i = 0; i < r.shape.length; i++) r.shape[i] = 0.82f + random.nextFloat() * 0.26f;
            r.born = 0;
            rocks.add(r);
            return r;
        }

        private void gameOver() {
            state = OVER;
            cardT = -0.3f;
            leftHeld = rightHeld = upHeld = false;
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        void onLeave() {
            hidden = true;
            leftHeld = rightHeld = upHeld = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; leftHeld = rightHeld = upHeld = false;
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
                case KeyEvent.KEYCODE_DPAD_LEFT: leftHeld = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: rightHeld = false; return true;
                case KeyEvent.KEYCODE_DPAD_UP: upHeld = false; return true;
            }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: leftHeld = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: rightHeld = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP: upHeld = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (repeat == 0) warp(); return true;
                }
                if (isOk(k)) { if (repeat == 0) fire(); return true; }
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

        private void fire() {
            if (dead || warpT >= 0 || overDelay >= 0) return;
            for (Bullet b : bullets) {
                if (b.on) continue;
                double a = Math.toRadians(ang);
                float dx = (float) Math.sin(a), dy = -(float) Math.cos(a);
                b.on = true; b.life = 0.9f;
                b.x = sx + dx * 34; b.y = sy + dy * 34;
                b.vx = dx * 880 + svx * 0.5f; b.vy = dy * 880 + svy * 0.5f;
                fireT = 0;
                sound(Sfx.FIRE);
                return;
            }
        }

        private void warp() {
            if (dead || warpT >= 0 || warpCool > 0 || overDelay >= 0) return;
            // 找一个离陨石最远的地方
            float bx = W / 2, by = H / 2, bestD = -1;
            for (int t = 0; t < 14; t++) {
                float x = 120 + random.nextFloat() * (W - 240), y = 120 + random.nextFloat() * (H - 240);
                float m = 1e9f;
                for (int i = 0, n = rocks.size(); i < n; i++) { Rock r = rocks.get(i); m = Math.min(m, dist(x, y, r.x, r.y) - RAD[r.size]); }
                if (m > bestD) { bestD = m; bx = x; by = y; }
            }
            warpX = bx; warpY = by; warpT = 0; warpCool = 1.2f;
            sparkle(sx, sy, 10, Color.rgb(179, 229, 252), false);
            sound(Sfx.WARP);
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

        private static float dist(float x0, float y0, float x1, float y1) {
            float dx = x1 - x0, dy = y1 - y0;
            return (float) Math.sqrt(dx * dx + dy * dy);
        }

        private static float wrap(float v, float max, float m) {
            if (v < -m) return v + max + 2 * m;
            if (v > max + m) return v - max - 2 * m;
            return v;
        }

        private void update(float dt) {
            time += dt;
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vx *= 1 - Math.min(1, dt * 2); b.vy *= 1 - Math.min(1, dt * 2);
                if (b.life <= 0) { bitPool.add(b); bits.remove(i); }
            }
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            lifePulse = Math.max(0, lifePulse - dt * 3);
            shieldPop += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            fireT += dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            if (state == PAUSE) return;
            bannerT += dt;
            // 陨石在开始和结算画面后面也慢慢飘
            for (int i = 0, n = rocks.size(); i < n; i++) {
                Rock r = rocks.get(i);
                r.born = Math.min(1, r.born + dt / 0.35f);
                r.flash = Math.max(0, r.flash - dt);
                r.x = wrap(r.x + r.vx * dt, W, MARGIN); r.y = wrap(r.y + r.vy * dt, H, MARGIN);
                r.rot += r.vr * dt;
            }
            if (state != PLAY) return;
            if (musicOn && music != null) music.setSpeed(1f + Math.min(0.15f, wave * 0.015f));

            updateShip(dt);
            updateBullets(dt);
            updateUfo(dt);
            collideShip();
            if (overDelay >= 0) { overDelay -= dt; if (overDelay < 0) { gameOver(); return; } }
            if (rocks.isEmpty() && overDelay < 0) {
                if (nextWaveT < 0) nextWaveT = 1.4f;
                nextWaveT -= dt;
                if (nextWaveT <= 0) { nextWaveT = -1; sound(Sfx.WAVE); startWave(wave + 1); }
            }
        }

        private void updateShip(float dt) {
            invuln = Math.max(0, invuln - dt);
            warpCool = Math.max(0, warpCool - dt);
            if (baby && !shieldOn) {
                shieldT -= dt;
                if (shieldT <= 0) { shieldOn = true; shieldPop = 0; sound(Sfx.SHIELD); }
            }
            if (dead) {
                deadT += dt;
                if (deadT > 1.6f && lives > 0) {
                    resetShip();
                    invuln = 2.5f;
                    if (baby) { shieldOn = true; shieldPop = 0; }
                }
                return;
            }
            if (warpT >= 0) {
                warpT += dt;
                if (warpT >= WARP_OUT && sx != warpX) { sx = warpX; sy = warpY; svx *= 0.3f; svy *= 0.3f; }
                if (warpT >= WARP_OUT + WARP_IN) { warpT = -1; invuln = Math.max(invuln, 0.5f); }
                return;
            }
            // 转向：角速度缓动（按住越转越快，松开慢慢停住）
            float turn = (rightHeld ? 1 : 0) - (leftHeld ? 1 : 0);
            angV += (turn * (baby ? 200 : 250) - angV) * Math.min(1, dt * 10);
            ang += angV * dt;
            // 推进：有惯性
            thrustK += ((upHeld ? 1 : 0) - thrustK) * Math.min(1, dt * 12);
            if (upHeld) {
                double a = Math.toRadians(ang);
                float acc = baby ? 430 : 520;
                svx += (float) Math.sin(a) * acc * dt;
                svy -= (float) Math.cos(a) * acc * dt;
                if (random.nextInt(2) == 0) exhaust();
            }
            float drag = (float) Math.pow(0.55, dt);
            svx *= drag; svy *= drag;
            float sp = (float) Math.sqrt(svx * svx + svy * svy), max = baby ? 460 : 560;
            if (sp > max) { svx *= max / sp; svy *= max / sp; }
            sx = wrap(sx + svx * dt, W, 30); sy = wrap(sy + svy * dt, H, 30);
        }

        private void exhaust() {
            if (bits.size() >= 240) return;
            double a = Math.toRadians(ang);
            float dx = (float) Math.sin(a), dy = -(float) Math.cos(a);
            Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
            b.x = sx - dx * 34; b.y = sy - dy * 34;
            float spread = (random.nextFloat() - 0.5f) * 120;
            b.vx = -dx * 260 + dy * spread + svx * 0.5f; b.vy = -dy * 260 - dx * spread + svy * 0.5f;
            b.max = b.life = 0.25f + random.nextFloat() * 0.15f;
            b.color = random.nextBoolean() ? Color.rgb(255, 213, 79) : Color.rgb(255, 138, 101);
            b.star = false; b.size = 6;
            bits.add(b);
        }

        private void updateBullets(float dt) {
            for (Bullet b : bullets) {
                if (!b.on) continue;
                b.life -= dt;
                if (b.life <= 0) { b.on = false; continue; }
                b.x = wrap(b.x + b.vx * dt, W, 0); b.y = wrap(b.y + b.vy * dt, H, 0);
                for (int i = rocks.size() - 1; i >= 0; i--) {
                    Rock r = rocks.get(i);
                    if (dist(b.x, b.y, r.x, r.y) < RAD[r.size] * (0.4f + 0.6f * r.born) + 8) {
                        b.on = false;
                        breakRock(i, b.vx, b.vy, true);
                        break;
                    }
                }
                if (b.on && ufoOn && Math.abs(b.x - ufoX) < 60 && Math.abs(b.y - ufoY()) < 30) {
                    b.on = false;
                    ufoOn = false; ufoSpawn = 16 + random.nextFloat() * 10;
                    addScore(200);
                    sparkle(ufoX, ufoY(), 22, Color.rgb(255, 213, 79), true);
                    pop(ufoX, ufoY() - 30, "+200 好厉害！", Color.rgb(255, 213, 79), 50);
                    shake = 0.15f;
                    sound(Sfx.BONUS);
                }
            }
        }

        private void breakRock(int i, float hvx, float hvy, boolean scoreIt) {
            Rock r = rocks.remove(i);
            popped++;
            if (scoreIt) {
                addScore(PTS[r.size]);
                pop(r.x, r.y - RAD[r.size] * 0.6f, "+" + PTS[r.size], Color.rgb(255, 241, 118), 38 + 6 * (2 - r.size));
            }
            sparkle(r.x, r.y, 8 + 4 * (2 - r.size), ROCK_COL[r.size], false);
            sparkle(r.x, r.y, r.size == 2 ? 10 : 5, Color.rgb(255, 241, 118), true);
            sound(r.size == 0 ? Sfx.BIG : r.size == 1 ? Sfx.MID : Sfx.SMALL);
            shake = Math.max(shake, r.size == 0 ? 0.14f : 0.06f);
            if (r.size < 2) {   // 裂成两块小一号的，朝子弹的方向两边分开
                float hl = (float) Math.sqrt(hvx * hvx + hvy * hvy);
                float nx = hl > 0 ? hvx / hl : 1, ny = hl > 0 ? hvy / hl : 0;
                for (int sd = -1; sd <= 1; sd += 2) {
                    Rock c = addRock(r.size + 1, r.x, r.y, 1);
                    float sp = (float) Math.sqrt(c.vx * c.vx + c.vy * c.vy);
                    float px = -ny * sd, py = nx * sd;
                    c.vx = (px * 0.8f + nx * 0.5f) * sp + r.vx * 0.4f;
                    c.vy = (py * 0.8f + ny * 0.5f) * sp + r.vy * 0.4f;
                    c.x += px * RAD[r.size + 1] * 0.6f; c.y += py * RAD[r.size + 1] * 0.6f;
                    c.born = 0.3f;
                }
            }
        }

        private void addScore(int v) {
            score += v; scorePulse = 1;
            if (score >= nextLife) {
                nextLife += baby ? 3000 : 5000;
                if (lives < maxLives + 2) { lives++; lifePulse = 1; pop(W - 170, 150, "+1 ❤", Color.rgb(255, 138, 128), 44); sound(Sfx.LIFE); }
            }
        }

        private float ufoY() { return ufoY0 + (float) Math.sin(ufoT * 1.6f) * 70; }

        private void updateUfo(float dt) {
            for (int i = orbs.size() - 1; i >= 0; i--) {
                Orb o = orbs.get(i);
                o.life -= dt;
                o.x = wrap(o.x + o.vx * dt, W, 0); o.y = wrap(o.y + o.vy * dt, H, 0);
                if (o.life <= 0) orbs.remove(i);
            }
            if (!ufoOn) {
                if (wave < (baby ? 3 : 2)) return;
                ufoSpawn -= dt;
                if (ufoSpawn <= 0 && !rocks.isEmpty()) {
                    ufoOn = true; ufoT = 0; ufoShot = 1.5f; ufoHum = 0;
                    ufoDir = random.nextBoolean() ? 1 : -1;
                    ufoX = ufoDir > 0 ? -70 : W + 70;
                    ufoY0 = 160 + random.nextFloat() * (H - 320);
                }
                return;
            }
            ufoT += dt;
            ufoX += ufoDir * (baby ? 130 : 170) * dt;
            ufoHum -= dt;
            if (ufoHum <= 0) { ufoHum = 0.6f; sound(Sfx.UFO); }
            if (!baby && !dead) {   // 宝宝模式里飞碟不发射
                ufoShot -= dt;
                if (ufoShot <= 0) {
                    ufoShot = 1.8f + random.nextFloat() * 0.8f;
                    float y = ufoY();
                    double a = Math.atan2(sy - y, sx - ufoX) + (random.nextFloat() - 0.5f) * 0.6f;
                    Orb o = new Orb();
                    o.x = ufoX; o.y = y; o.vx = (float) Math.cos(a) * 260; o.vy = (float) Math.sin(a) * 260; o.life = 2.6f;
                    orbs.add(o);
                }
            }
            if (ufoX < -120 || ufoX > W + 120) { ufoOn = false; ufoSpawn = 14 + random.nextFloat() * 10; }
        }

        private void collideShip() {
            if (dead || warpT >= 0) return;
            for (int i = rocks.size() - 1; i >= 0; i--) {
                Rock r = rocks.get(i);
                if (r.born < 0.6f) continue;
                if (dist(sx, sy, r.x, r.y) < RAD[r.size] * 0.85f + 24) { shipHit(i, r); return; }
            }
            for (int i = orbs.size() - 1; i >= 0; i--) {
                Orb o = orbs.get(i);
                if (dist(sx, sy, o.x, o.y) < 30) { orbs.remove(i); shipHit(-1, null); return; }
            }
            if (ufoOn && Math.abs(sx - ufoX) < 70 && Math.abs(sy - ufoY()) < 40) shipHit(-1, null);
        }

        private void shipHit(int rockIndex, Rock r) {
            if (invuln > 0) return;
            if (shieldOn) {   // 宝宝模式的泡泡保护罩挡一下
                shieldOn = false; shieldT = 8; shieldPop = 0; invuln = 1.2f;
                if (r != null) {
                    float d = Math.max(1, dist(sx, sy, r.x, r.y));
                    svx = (sx - r.x) / d * 260; svy = (sy - r.y) / d * 260;
                    breakRock(rockIndex, sx - r.x, sy - r.y, false);
                }
                sparkle(sx, sy, 14, Color.rgb(179, 229, 252), false);
                pop(sx, sy - 60, "泡泡保护！", Color.rgb(179, 229, 252), 44);
                sound(Sfx.SHIELD);
                return;
            }
            lives--;
            dead = true; deadT = 0; lifePulse = 1; shake = 0.35f;
            sparkle(sx, sy, 18, Color.rgb(255, 241, 118), true);
            sparkle(sx, sy, 12, Color.rgb(129, 212, 250), false);
            pop(sx, sy - 60, lives > 0 ? "哎呀！" : "差一点点！", Color.WHITE, 46);
            sound(Sfx.OUCH);
            if (lives <= 0) { lives = 0; overDelay = 1.4f; }
        }

        private void sparkle(float x, float y, int n, int color, boolean stars) {
            for (int i = 0; i < n && bits.size() < 240; i++) {
                Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
                double a = Math.PI * 2 * random.nextFloat();
                float sp = 100 + random.nextFloat() * 300;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.45f + random.nextFloat() * 0.4f; b.color = color;
                b.star = stars; b.size = stars ? 22 + random.nextFloat() * 12 : 4 + random.nextFloat() * 5;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake * s : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake * s : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, h, Color.rgb(13, 27, 62), Color.rgb(49, 27, 82), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 星星：近的亮、跟着飞船稍微反向挪一点（视差）
            for (int i = 0; i < starX.length; i++) {
                float tw = 0.5f + 0.5f * (float) Math.sin(time * 2 + starP[i]);
                float x = starX[i] - (sx - W / 2) * 0.04f * starZ[i], y = starY[i] - (sy - H / 2) * 0.04f * starZ[i];
                paint.setColor(Color.argb((int) ((50 + 150 * tw) * starZ[i]), 255, 255, 255));
                c.drawCircle(X(x), Y(y), (1.2f + 2 * starZ[i]) * s, paint);
            }
            // 远处的大星球
            paint.setColor(Color.rgb(77, 182, 172));
            c.drawCircle(X(220), Y(720), 110 * s, paint);
            paint.setColor(Color.rgb(128, 203, 196));
            c.drawCircle(X(190), Y(690), 26 * s, paint);
            c.drawCircle(X(262), Y(760), 16 * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(10 * s);
            paint.setColor(Color.argb(140, 255, 224, 178));
            rect.set(X(70), Y(690), X(370), Y(750));
            c.drawOval(rect, paint);
            paint.setStyle(Paint.Style.FILL);

            for (int i = 0, n = rocks.size(); i < n; i++) drawRock(c, rocks.get(i));
            for (int i = 0, n = orbs.size(); i < n; i++) {
                Orb o = orbs.get(i);
                float pr = 1 + 0.2f * (float) Math.sin(time * 14);
                paint.setColor(Color.argb(90, 255, 128, 171));
                c.drawCircle(X(o.x), Y(o.y), 20 * s * pr, paint);
                paint.setColor(Color.rgb(255, 128, 171));
                c.drawCircle(X(o.x), Y(o.y), 10 * s, paint);
            }
            if (ufoOn) drawUfo(c);
            for (Bullet b : bullets) {
                if (!b.on) continue;
                float a = Math.min(1, b.life / 0.2f);
                paint.setColor(Color.argb((int) (110 * a), 255, 241, 118));
                c.drawCircle(X(b.x), Y(b.y), 13 * s, paint);
                paint.setColor(Color.argb((int) (255 * a), 255, 253, 231));
                c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
            }
            for (int i = 0, n = bits.size(); i < n; i++) {
                Bit b = bits.get(i);
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(b.size * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * 0.35f * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), b.size * s * (0.4f + 0.6f * b.life / b.max), paint);
                }
            }
            if (state == PLAY || state == PAUSE) drawShip(c);
            for (int i = 0, n = pops.size(); i < n; i++) {   // 飘字：弹出 → 减速上浮 → 淡出
                Pop p = pops.get(i);
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 60 * easeOutCubic(t);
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
            if (state == PLAY && bannerT < 1.8f) drawBanner(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawBanner(Canvas c) {
            float t = bannerT;
            float k = t < 0.4f ? easeOutBack(t / 0.4f) : t < 1.4f ? 1 : 1 - easeInCubic((t - 1.4f) / 0.4f);
            int a = (int) (255 * Math.max(0, Math.min(1, k)));
            c.save();
            c.scale(k, k, X(W / 2), Y(300));
            text.setTextSize(80 * s);
            text.setColor(Color.argb(a / 2, 0, 0, 0));
            c.drawText("第 " + wave + " 波", X(W / 2) + 4 * s, Y(330) + 4 * s, text);
            text.setColor(Color.argb(a, 255, 241, 118));
            c.drawText("第 " + wave + " 波", X(W / 2), Y(330), text);
            c.restore();
        }

        /** 陨石：凹凸不平的圆、几个小坑，大的和中的还有一张困困的小脸。 */
        private void drawRock(Canvas c, Rock r) {
            float rad = RAD[r.size];
            float k = easeOutBack(r.born);
            c.save();
            c.translate(X(r.x), Y(r.y));
            c.scale(s * k, s * k);
            c.save();
            c.rotate(r.rot);
            path.reset();
            int n = r.shape.length;
            for (int i = 0; i <= n; i++) {
                double a = (i % n) * Math.PI * 2 / n;
                float rr = rad * r.shape[i % n];
                float x = (float) Math.cos(a) * rr, y = (float) Math.sin(a) * rr;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            paint.setColor(ROCK_DARK[r.size]);
            c.save(); c.translate(4, 6); c.drawPath(path, paint); c.restore();
            paint.setColor(ROCK_COL[r.size]);
            c.drawPath(path, paint);
            paint.setColor(ROCK_DARK[r.size]);
            c.drawCircle(rad * 0.38f, -rad * 0.3f, rad * 0.16f, paint);
            c.drawCircle(-rad * 0.42f, rad * 0.36f, rad * 0.12f, paint);
            c.drawCircle(rad * 0.1f, rad * 0.5f, rad * 0.09f, paint);
            c.restore();
            // 脸不跟着转，一直朝上，小朋友看着更可爱
            float er = rad * 0.11f;
            boolean blink = ((int) (time * 0.7f + r.shape[0] * 10)) % 5 == 0 && (time * 0.7f + r.shape[0] * 10) % 1 < 0.15f;
            for (int sd = -1; sd <= 1; sd += 2) {
                float ex = sd * rad * 0.28f, ey = -rad * 0.08f;
                if (blink) {
                    paint.setColor(Color.rgb(62, 39, 35));
                    c.drawRect(ex - er, ey - er * 0.2f, ex + er, ey + er * 0.2f, paint);
                } else {
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex, ey, er * 1.3f, paint);
                    paint.setColor(Color.rgb(33, 33, 33));
                    c.drawCircle(ex, ey + er * 0.2f, er * 0.8f, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex + er * 0.3f, ey - er * 0.2f, er * 0.3f, paint);
                }
            }
            if (r.size < 2) {
                paint.setColor(Color.argb(130, 255, 138, 128));
                c.drawCircle(-rad * 0.46f, rad * 0.14f, er * 0.9f, paint);
                c.drawCircle(rad * 0.46f, rad * 0.14f, er * 0.9f, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(2, rad * 0.05f));
                paint.setColor(Color.rgb(62, 39, 35));
                rect.set(-rad * 0.14f, rad * 0.08f, rad * 0.14f, rad * 0.26f);
                c.drawArc(rect, 20, 140, false, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

        private void drawUfo(Canvas c) {
            float y = ufoY();
            c.save();
            c.translate(X(ufoX), Y(y));
            c.scale(s, s);
            c.rotate((float) Math.cos(ufoT * 1.6f) * 8);
            paint.setColor(Color.argb(60, 255, 241, 118));   // 下面的光柱
            path.reset(); path.moveTo(-24, 12); path.lineTo(24, 12); path.lineTo(44, 70); path.lineTo(-44, 70); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(130, 179, 229, 252));
            c.drawCircle(0, -8, 26, paint);
            paint.setColor(Color.rgb(255, 171, 145));
            c.drawCircle(0, -4, 13, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(-5, -6, 3, paint);
            c.drawCircle(5, -6, 3, paint);
            paint.setColor(Color.rgb(156, 204, 101));
            rect.set(-60, -4, 60, 22);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(197, 225, 165));
            rect.set(-48, -2, 48, 10);
            c.drawOval(rect, paint);
            for (int i = 0; i < 4; i++) {
                boolean on = ((int) (ufoT * 8) + i) % 2 == 0;
                paint.setColor(on ? Color.rgb(255, 241, 118) : Color.rgb(255, 183, 77));
                c.drawCircle(-36 + i * 24, 13, 5, paint);
            }
            c.restore();
        }

        private void drawShip(Canvas c) {
            if (dead) return;
            float k = 1;
            if (warpT >= 0) {   // 传送：缩没了，再从新地方弹出来
                if (warpT < WARP_OUT) k = 1 - easeInCubic(warpT / WARP_OUT);
                else k = easeOutBack(Math.min(1, (warpT - WARP_OUT) / WARP_IN));
            }
            if (invuln > 0 && warpT < 0) {   // 无敌时一闪一闪（平滑地变淡变亮）
                float a = 0.45f + 0.55f * (0.5f + 0.5f * (float) Math.cos(time * 14));
                c.saveLayerAlpha(X(sx - 80), Y(sy - 80), X(sx + 80), Y(sy + 80), (int) (255 * a));
            } else c.save();
            c.translate(X(sx), Y(sy));
            c.scale(s * k, s * k);
            // 泡泡保护罩
            if (baby && shieldOn) {
                float pk = easeOutBack(Math.min(1, shieldPop / 0.4f)) * (1 + 0.04f * (float) Math.sin(time * 5));
                paint.setColor(Color.argb(55, 129, 212, 250));
                c.drawCircle(0, 0, 54 * pk, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4);
                paint.setColor(Color.argb(170, 179, 229, 252));
                c.drawCircle(0, 0, 54 * pk, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(-22 * pk, -26 * pk, 7 * pk, paint);
            } else if (baby && shieldPop < 0.4f) {   // 刚破：泡泡涨大变淡
                float t = shieldPop / 0.4f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4 * (1 - t));
                paint.setColor(Color.argb((int) (200 * (1 - t)), 179, 229, 252));
                c.drawCircle(0, 0, 54 + 40 * easeOutCubic(t), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.rotate(ang);
            // 尾焰：长度跟着 thrustK 缓动，还会抖
            if (thrustK > 0.03f) {
                float fl = thrustK * (34 + 10 * (float) Math.sin(time * 40));
                paint.setColor(Color.rgb(255, 138, 101));
                path.reset(); path.moveTo(-12, 26); path.lineTo(12, 26); path.lineTo(0, 26 + fl); path.close();
                c.drawPath(path, paint);
                paint.setColor(Color.rgb(255, 241, 118));
                path.reset(); path.moveTo(-6, 26); path.lineTo(6, 26); path.lineTo(0, 26 + fl * 0.6f); path.close();
                c.drawPath(path, paint);
            }
            float recoil = fireT < 0.15f ? (1 - easeOutCubic(fireT / 0.15f)) * 4 : 0;
            c.translate(0, recoil);
            paint.setColor(Color.rgb(239, 83, 80));   // 两边的翅膀
            path.reset(); path.moveTo(-14, 4); path.lineTo(-30, 28); path.lineTo(-12, 22); path.close();
            path.moveTo(14, 4); path.lineTo(30, 28); path.lineTo(12, 22); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(236, 239, 241));   // 机身
            path.reset();
            path.moveTo(0, -38);
            path.quadTo(20, -18, 16, 22);
            path.lineTo(-16, 22);
            path.quadTo(-20, -18, 0, -38);
            path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(239, 83, 80));   // 鼻尖
            path.reset(); path.moveTo(0, -38); path.quadTo(10, -28, 12, -20); path.lineTo(-12, -20); path.quadTo(-10, -28, 0, -38); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(41, 182, 246));   // 窗户里的小脸
            c.drawCircle(0, -2, 10, paint);
            paint.setColor(Color.rgb(179, 229, 252));
            c.drawCircle(-3, -5, 3, paint);
            paint.setColor(Color.rgb(176, 190, 197));
            rect.set(-10, 20, 10, 27);
            c.drawRoundRect(rect, 3, 3, paint);
            c.restore();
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
            text.setTextAlign(Paint.Align.LEFT);   // 文字靠左：位数变化时不挪动
            c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f;
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best, wv = "第 " + wave + " 波", lv = "❤ " + lives;
            float wa = Math.max(pw("得分 88888", size), pw(a, size));
            float wb = Math.max(pw("最高 88888", size), pw(b, size));
            float ww = Math.max(pw("第 88 波", size), pw(wv, size));
            float wl = Math.max(pw("❤ 8", size), pw(lv, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            pill(c, right - wl - size * 0.6f - ww / 2, cy, wv, size, Color.rgb(128, 203, 196), 1, ww);
            pill(c, right - wl / 2, cy, lv, size, Color.rgb(255, 138, 128), 1 + 0.08f * (float) Math.sin(lifePulse * Math.PI), wl);
            if (baby) {   // 宝宝模式标记：第二行靠左，固定宽度
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, cy + size * 2.1f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.56f, ch = h * 0.58f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 22, 32, 64));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(128, 203, 196);
            if (state == TITLE) {
                title = "陨石大作战"; sub = "开着小飞船，把陨石都变成星星！";
                l1 = "◀ ▶ 转弯 · 按住 ▲ 前进 · OK 发射";
                l2 = baby ? "▼ 瞬间传送 · 泡泡保护罩会保护你哦" : "▼ 瞬间传送 · 小心别撞上陨石";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "得分 " + score + " · 第 " + wave + " 波";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "差一点点！"; tc = Color.WHITE; sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "飞到第 " + wave + " 波 · 打碎了 " + popped + " 块陨石";
                hint = "真棒！按 OK 再来一次吧";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER ? 0.06f : 0.042f));
            c.drawText(sub, cx, y + ch * 0.36f, text);
            text.setTextSize(h * 0.031f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.5f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.59f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.71f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
