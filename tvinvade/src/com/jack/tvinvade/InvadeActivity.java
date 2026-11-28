package com.jack.tvinvade;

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
 * 外星小怪：一大排可爱的外星小怪左右走、碰到边就往下挪一格。◀ ▶ 移动小炮台，OK 发射（屏幕上同时只有一发）。
 * 小怪会往下丢果冻球，躲到小盾牌后面；盾牌被打中会一点点缺掉。偶尔有飞碟从上面飘过，打中有大奖。
 * 小怪越少走得越快；打完一波来下一波，越来越快。小怪走到最下面会被吓回去，但要扣一条命。
 * 宝宝模式：走得更慢、果冻球更少更慢、5 条命、盾牌更宽，最高分单独记。
 */
public class InvadeActivity extends Activity {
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
        private static final float W = 1600, H = 900, DX = 106, DY = 78, STEP = 24, DROP = 34;
        private static final float CANNON_Y = 812, SHIELD_Y = 630, CELL = 14, LEFT = 60, RIGHT = 1540;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int[] POINTS = {30, 20, 10};

        static final class Alien { int type, row, col; boolean alive; float die = -1, flash; }
        static final class Bomb { float x, y, vy, age; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final boolean baby = KidCare.baby();
        private final int rows = baby ? 4 : 5, cols = baby ? 8 : 9;
        private final int scols = baby ? 15 : 11, srows = 6;
        private final Alien[] aliens = new Alien[rows * cols];
        private final boolean[][][] shield = new boolean[4][srows][scols];
        private final float[] shieldX = new float[4];
        private final ArrayList<Bomb> bombs = new ArrayList<>();
        private final ArrayList<Bomb> bombPool = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Bit> bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final float[] starX = new float[70], starY = new float[70], starP = new float[70];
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

        private int state = TITLE, score, best, lives, wave, dir = 1, frame, aliveCount, popped, nextLife;
        private boolean leftHeld, rightHeld;
        // 小怪队伍：目标位置 + 缓动显示位置（每走一步滑过去，不是瞬移）
        private float fx, fy, fxFrom, fyFrom, fxTo, fyTo, stepT = 1, stepTimer, introT;
        private float px = W / 2, pv, fireT = 9, hitT = 9, invuln, overDelay = -1;
        private boolean shotOn;
        private float shotX, shotY;
        private float closeT, bombT, saucerT, saucerX, saucerDir, saucerHum;
        private boolean saucerOn;
        private float time, cardT, shake, scorePulse, lifePulse, shownScore, bannerT = 9;
        private Shader sky;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("invade", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，分数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < aliens.length; i++) { aliens[i] = new Alien(); aliens[i].row = i / cols; aliens[i].col = i % cols; }
            for (int i = 0; i < starX.length; i++) { starX[i] = random.nextFloat() * W; starY[i] = random.nextFloat() * 760; starP[i] = random.nextFloat() * 6; }
            for (int i = 0; i < 4; i++) shieldX[i] = W * (i + 1) / 5f;
            buildShields();
            setupWave(1);   // 开始画面后面也站着一队小怪
            introT = 9;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            score = 0; shownScore = 0; lives = maxLives; popped = 0; newRecord = false;
            nextLife = baby ? 1500 : 2500;
            px = W / 2; pv = 0; hitT = 9; invuln = 0; overDelay = -1;
            bits.clear(); pops.clear();
            buildShields();
            setupWave(1);
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void setupWave(int w) {
            wave = w;
            for (Alien a : aliens) {
                a.alive = true; a.die = -1; a.flash = 0;
                int r = a.row;
                a.type = r == 0 ? 0 : r < (baby ? 2 : 3) ? 1 : 2;
            }
            aliveCount = aliens.length;
            float formW = (cols - 1) * DX;
            fx = fxFrom = fxTo = (W - formW) / 2;
            fy = fyFrom = fyTo = 190 + (baby ? 0 : Math.min(4, w - 1) * 18);
            dir = 1; stepT = 1; stepTimer = 1.2f; introT = 0; frame = 0;
            for (Bomb b : bombs) bombPool.add(b);
            bombs.clear();
            shotOn = false;
            bombT = 2.5f;
            saucerOn = false; saucerT = 14 + random.nextFloat() * 8;
            bannerT = 0;
        }

        private void buildShields() {
            for (int i = 0; i < 4; i++)
                for (int r = 0; r < srows; r++)
                    for (int c = 0; c < scols; c++) {
                        boolean on = true;
                        if (r == 0 && (c < 2 || c >= scols - 2)) on = false;   // 圆一点的顶角
                        if (r == 1 && (c == 0 || c == scols - 1)) on = false;
                        int mid = scols / 2;
                        if (r >= srows - 2 && Math.abs(c - mid) <= 1) on = false;   // 底下的小门洞
                        shield[i][r][c] = on;
                    }
        }

        private void gameOver() {
            state = OVER;
            cardT = -0.3f;
            leftHeld = rightHeld = false;
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        void onLeave() {
            hidden = true;
            leftHeld = rightHeld = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; leftHeld = rightHeld = false;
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
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { leftHeld = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { rightHeld = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { leftHeld = true; return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { rightHeld = true; return true; }
                if (isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP) { if (repeat == 0) fire(); return true; }
                return k == KeyEvent.KEYCODE_DPAD_DOWN;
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
            if (shotOn || hitT < 1.2f || introT < 1.2f || overDelay >= 0) return;
            shotOn = true; shotX = px; shotY = CANNON_Y - 50;
            fireT = 0;
            sound(Sfx.FIRE);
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

        private float ax(Alien a) { return fx + a.col * DX; }
        private float ay(Alien a) { return fy + a.row * DY; }

        private float stepInterval() {
            float base = baby ? 0.95f : 0.66f;
            float f = 0.2f + 0.8f * aliveCount / (float) aliens.length;
            float wv = (float) Math.pow(baby ? 0.95f : 0.9f, Math.min(8, wave - 1));
            return Math.max(baby ? 0.2f : 0.075f, base * f * wv);
        }

        private void update(float dt) {
            time += dt;
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 500 * dt; b.vx *= 1 - Math.min(1, dt * 1.2f);
                if (b.life <= 0) { bitPool.add(b); bits.remove(i); }
            }
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            lifePulse = Math.max(0, lifePulse - dt * 3);
            cardT = Math.min(1, cardT + dt / 0.4f);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            for (Alien a : aliens) { if (a.die >= 0 && a.die < 1) a.die += dt; a.flash = Math.max(0, a.flash - dt); }
            fireT += dt;
            if (state == PAUSE) return;
            introT += dt;
            bannerT += dt;
            hitT += dt;
            invuln = Math.max(0, invuln - dt);
            closeT = Math.max(0, closeT - dt);
            // 小炮台：按住加速、松开滑一小段停下
            float target = (rightHeld ? 1 : 0) - (leftHeld ? 1 : 0);
            if (state != PLAY || hitT < 1.2f || overDelay >= 0) target = 0;
            pv += (target * (baby ? 560 : 640) - pv) * Math.min(1, dt * 9);
            px += pv * dt;
            if (px < LEFT) { px = LEFT; pv = 0; }
            if (px > RIGHT) { px = RIGHT; pv = 0; }
            // 队伍每一步都缓动滑过去
            stepT = Math.min(1, stepT + dt / 0.11f);
            float e = easeOutCubic(stepT);
            fx = fxFrom + (fxTo - fxFrom) * e;
            fy = fyFrom + (fyTo - fyFrom) * e;
            if (state == TITLE) {   // 开始画面：小怪慢悠悠地左右走
                stepTimer -= dt;
                if (stepTimer <= 0) { stepTimer = 0.7f; march(false); }
                return;
            }
            if (state != PLAY) return;
            if (overDelay >= 0) { overDelay -= dt; if (overDelay < 0) gameOver(); return; }
            if (introT < 1.2f) return;

            stepTimer -= dt;
            if (stepTimer <= 0 && aliveCount > 0) { stepTimer = stepInterval(); march(true); }
            if (musicOn && music != null) music.setSpeed(1f + 0.22f * (1 - aliveCount / (float) aliens.length));

            updateShot(dt);
            updateBombs(dt);
            updateSaucer(dt);
            // 小怪碰到盾牌就把那一块挤掉
            for (Alien a : aliens) {
                if (!a.alive) continue;
                float x = ax(a), y = ay(a);
                if (y + 30 > SHIELD_Y) for (int i = 0; i < 4; i++) carve(i, x - 34, y - 26, x + 34, y + 30);
                if (y + 30 > CANNON_Y - 24 && closeT <= 0) { tooClose(); break; }
            }
            if (aliveCount == 0) {
                boolean anim = false;
                for (Alien a : aliens) if (a.die >= 0 && a.die < 0.4f) anim = true;
                if (!anim) {
                    sound(Sfx.WAVE);
                    if (baby && lives < maxLives) { lives++; lifePulse = 1; }
                    buildShields();   // 每一波盾牌都重新长好
                    setupWave(wave + 1);
                }
            }
        }

        /** 队伍走一步：能横着走就横着走，碰到边就往下挪一格并掉头。 */
        private void march(boolean play) {
            int minC = cols, maxC = -1;
            for (Alien a : aliens) if (a.alive) { minC = Math.min(minC, a.col); maxC = Math.max(maxC, a.col); }
            if (maxC < 0) return;
            fxFrom = fx; fyFrom = fy;
            float nx = fxTo + dir * STEP;
            if (nx + maxC * DX + 40 > W - 30 || nx + minC * DX - 40 < 30) {
                if (play) fyTo += DROP;
                dir = -dir;
            } else fxTo = nx;
            stepT = 0;
            frame ^= 1;
            if (play) sound(frame == 0 ? Sfx.STEP0 : Sfx.STEP1);
        }

        private void tooClose() {
            lives--;
            lifePulse = 1; shake = 0.3f;
            pop(W / 2, 420, "小怪被吓回去啦！", Color.rgb(255, 213, 79), 56);
            sound(Sfx.OUCH);
            fxFrom = fx; fyFrom = fy;
            fyTo = 190;
            stepT = 0; stepTimer = 1.0f; closeT = 1.0f;
            for (Bomb b : bombs) bombPool.add(b);
            bombs.clear();
            if (lives <= 0) { lives = 0; overDelay = 1.0f; }
        }

        private void updateShot(float dt) {
            if (!shotOn) return;
            float dist = 1150 * dt;
            int n = (int) Math.ceil(dist / 10);
            for (int k = 0; k < n && shotOn; k++) {
                shotY -= dist / n;
                if (shotY < 60) { shotOn = false; break; }
                // 打中果冻球：两个一起消失
                for (int i = bombs.size() - 1; i >= 0; i--) {
                    Bomb b = bombs.get(i);
                    if (Math.abs(b.x - shotX) < 18 && Math.abs(b.y - shotY) < 22) {
                        sparkle(b.x, b.y, 6, Color.rgb(206, 147, 216), false);
                        bombPool.add(b); bombs.remove(i);
                        shotOn = false; sound(Sfx.CHIP);
                        break;
                    }
                }
                if (!shotOn) break;
                if (hitShield(shotX, shotY)) { shotOn = false; break; }
                for (Alien a : aliens) {
                    if (!a.alive) continue;
                    float x = ax(a), y = ay(a);
                    if (Math.abs(shotX - x) < 36 && Math.abs(shotY - y) < 30) { killAlien(a, x, y); shotOn = false; break; }
                }
                if (!shotOn) break;
                if (saucerOn && Math.abs(shotX - saucerX) < 70 && Math.abs(shotY - 112) < 34) {
                    int[] bon = {50, 100, 150, 300};
                    int v = bon[random.nextInt(bon.length)];
                    addScore(v);
                    sparkle(saucerX, 112, 22, Color.rgb(255, 213, 79), true);
                    pop(saucerX, 90, "+" + v + " 大奖！", Color.rgb(255, 213, 79), 54);
                    saucerOn = false; saucerT = 18 + random.nextFloat() * 10;
                    shake = 0.15f;
                    sound(Sfx.BONUS);
                    shotOn = false;
                }
            }
        }

        private void killAlien(Alien a, float x, float y) {
            a.alive = false; a.die = 0;
            aliveCount--; popped++;
            int pts = POINTS[a.type];
            addScore(pts);
            sparkle(x, y, 12, a.type == 0 ? Color.rgb(248, 187, 208) : a.type == 1 ? Color.rgb(206, 147, 216) : Color.rgb(128, 222, 234), true);
            pop(x, y - 30, "+" + pts, Color.rgb(255, 241, 118), 40);
            sound(Sfx.HIT);
        }

        private void addScore(int v) {
            score += v; scorePulse = 1;
            if (score >= nextLife) {
                nextLife += baby ? 1500 : 2500;
                if (lives < maxLives + 1) { lives++; lifePulse = 1; pop(W - 160, 140, "+1 ❤", Color.rgb(255, 138, 128), 44); sound(Sfx.LIFE); }
            }
        }

        private void updateBombs(float dt) {
            bombT -= dt;
            int maxB = baby ? 1 : Math.min(4, 2 + wave / 2);
            if (bombT <= 0 && bombs.size() < maxB && hitT > 1.2f) {
                bombT = (baby ? 2.6f : Math.max(0.55f, 1.25f - wave * 0.08f)) * (0.6f + random.nextFloat() * 0.8f);
                // 随便挑一列，从这一列最下面的小怪那里丢下来；一半的时候挑离炮台最近的一列
                Alien pick = null;
                boolean aim = !baby && random.nextBoolean();
                float bestD = 1e9f;
                int col = random.nextInt(cols);
                for (int c = 0; c < cols; c++) {
                    Alien low = null;
                    for (int r = rows - 1; r >= 0; r--) { Alien a = aliens[r * cols + c]; if (a.alive) { low = a; break; } }
                    if (low == null) continue;
                    float d = aim ? Math.abs(ax(low) - px) : Math.abs(c - col);
                    if (d < bestD) { bestD = d; pick = low; }
                }
                if (pick != null) {
                    Bomb b = bombPool.isEmpty() ? new Bomb() : bombPool.remove(bombPool.size() - 1);
                    b.x = ax(pick); b.y = ay(pick) + 30; b.age = 0;
                    b.vy = (baby ? 170 : 240 + Math.min(6, wave) * 15);
                    bombs.add(b);
                    sound(Sfx.DROP);
                }
            }
            for (int i = bombs.size() - 1; i >= 0; i--) {
                Bomb b = bombs.get(i);
                b.age += dt;
                b.y += b.vy * dt;
                boolean gone = false;
                if (hitShield(b.x, b.y + 12)) gone = true;
                else if (b.y > CANNON_Y - 30 && b.y < CANNON_Y + 30 && Math.abs(b.x - px) < 50 && hitT > 1.2f && invuln <= 0) {
                    gone = true;
                    cannonHit();
                } else if (b.y > 880) {
                    gone = true;
                    sparkle(b.x, 870, 4, Color.rgb(206, 147, 216), false);
                }
                if (gone) { bombPool.add(b); bombs.remove(i); }
            }
        }

        private void cannonHit() {
            lives--;
            hitT = 0; invuln = 3.0f; lifePulse = 1; shake = 0.3f;
            sparkle(px, CANNON_Y, 16, Color.rgb(255, 241, 118), true);
            pop(px, CANNON_Y - 80, lives > 0 ? "哎呀！" : "差一点点！", Color.WHITE, 46);
            sound(Sfx.OUCH);
            if (lives <= 0) { lives = 0; overDelay = 1.3f; }
        }

        private void updateSaucer(float dt) {
            if (!saucerOn) {
                saucerT -= dt;
                if (saucerT <= 0 && aliveCount > 4) {
                    saucerOn = true;
                    saucerDir = random.nextBoolean() ? 1 : -1;
                    saucerX = saucerDir > 0 ? -80 : W + 80;
                    saucerHum = 0;
                }
                return;
            }
            saucerX += saucerDir * (baby ? 150 : 200) * dt;
            saucerHum -= dt;
            if (saucerHum <= 0) { saucerHum = 0.6f; sound(Sfx.SAUCER); }
            if (saucerX < -120 || saucerX > W + 120) { saucerOn = false; saucerT = 16 + random.nextFloat() * 10; }
        }

        private boolean hitShield(float x, float y) {
            for (int i = 0; i < 4; i++) {
                float left = shieldX[i] - scols * CELL / 2;
                int c = (int) Math.floor((x - left) / CELL), r = (int) Math.floor((y - SHIELD_Y) / CELL);
                if (c < 0 || c >= scols || r < 0 || r >= srows || !shield[i][r][c]) continue;
                shield[i][r][c] = false;
                for (int k = 0; k < 3; k++) {   // 顺带啃掉旁边一两块
                    int rr = r + random.nextInt(3) - 1, cc = c + random.nextInt(3) - 1;
                    if (rr >= 0 && rr < srows && cc >= 0 && cc < scols && random.nextInt(2) == 0) shield[i][rr][cc] = false;
                }
                sparkle(x, y, 5, Color.rgb(165, 214, 167), false);
                sound(Sfx.CHIP);
                return true;
            }
            return false;
        }

        private void carve(int i, float x0, float y0, float x1, float y1) {
            float left = shieldX[i] - scols * CELL / 2;
            for (int r = 0; r < srows; r++)
                for (int c = 0; c < scols; c++) {
                    if (!shield[i][r][c]) continue;
                    float cx = left + c * CELL + CELL / 2, cy = SHIELD_Y + r * CELL + CELL / 2;
                    if (cx > x0 && cx < x1 && cy > y0 && cy < y1) shield[i][r][c] = false;
                }
        }

        private void sparkle(float x, float y, int n, int color, boolean stars) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
                double a = Math.PI * 2 * random.nextFloat();
                float sp = 140 + random.nextFloat() * 320;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 120;
                b.max = b.life = 0.45f + random.nextFloat() * 0.35f; b.color = color;
                b.star = stars && i % 2 == 0; b.size = b.star ? 24 + random.nextFloat() * 10 : 5;
                bits.add(b);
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
                sky = new LinearGradient(0, 0, 0, h, Color.rgb(26, 35, 76), Color.rgb(74, 40, 110), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            for (int i = 0; i < starX.length; i++) {
                float tw = 0.5f + 0.5f * (float) Math.sin(time * 1.8f + starP[i]);
                paint.setColor(Color.argb((int) (60 + 150 * tw), 255, 255, 255));
                c.drawCircle(X(starX[i]), Y(starY[i]), (1.5f + tw * 1.5f) * s, paint);
            }
            // 远处的小星球
            paint.setColor(Color.rgb(255, 183, 77));
            c.drawCircle(X(1420), Y(240), 46 * s, paint);
            paint.setColor(Color.argb(140, 255, 224, 178));
            rect.set(X(1350), Y(232), X(1490), Y(250));
            c.drawOval(rect, paint);
            // 地面
            paint.setColor(Color.rgb(94, 53, 177));
            rect.set(X(-20), Y(856), X(W + 20), Y(H + 60));
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(126, 87, 194));
            for (int i = 0; i < 9; i++) { rect.set(X(i * 190 + 30), Y(868), X(i * 190 + 110), Y(882)); c.drawOval(rect, paint); }

            drawShields(c);
            for (Alien a : aliens) drawAlienAt(c, a);
            if (saucerOn) drawSaucer(c, saucerX, 112);
            for (int i = 0, n = bombs.size(); i < n; i++) drawBomb(c, bombs.get(i));
            if (shotOn) {
                paint.setColor(Color.argb(90, 255, 241, 118));
                rect.set(X(shotX - 9), Y(shotY - 26), X(shotX + 9), Y(shotY + 30));
                c.drawRoundRect(rect, 9 * s, 9 * s, paint);
                paint.setColor(Color.rgb(255, 241, 118));
                rect.set(X(shotX - 5), Y(shotY - 20), X(shotX + 5), Y(shotY + 20));
                c.drawRoundRect(rect, 5 * s, 5 * s, paint);
            }
            if (state != TITLE) drawCannon(c);
            for (int i = 0, n = bits.size(); i < n; i++) {
                Bit b = bits.get(i);
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(b.size * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * 0.35f * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), b.size * s, paint);
                }
            }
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
            int a = (int) (255 * Math.min(1, k));
            c.save();
            c.scale(k, k, X(W / 2), Y(470));
            text.setTextSize(84 * s);
            text.setColor(Color.argb(a / 2, 0, 0, 0));
            c.drawText("第 " + wave + " 波", X(W / 2) + 4 * s, Y(500) + 4 * s, text);
            text.setColor(Color.argb(a, 255, 241, 118));
            c.drawText("第 " + wave + " 波", X(W / 2), Y(500), text);
            c.restore();
        }

        private void drawShields(Canvas c) {
            for (int i = 0; i < 4; i++) {
                float left = shieldX[i] - scols * CELL / 2;
                for (int r = 0; r < srows; r++)
                    for (int col = 0; col < scols; col++) {
                        if (!shield[i][r][col]) continue;
                        paint.setColor(r == 0 || (r == 1 && (col == 1 || col == scols - 2)) ? Color.rgb(165, 214, 167) : (r + col) % 2 == 0 ? Color.rgb(102, 187, 106) : Color.rgb(129, 199, 132));
                        float x0 = left + col * CELL, y0 = SHIELD_Y + r * CELL;
                        rect.set(X(x0), Y(y0), X(x0 + CELL) + 0.6f, Y(y0 + CELL) + 0.6f);
                        c.drawRect(rect, paint);
                    }
            }
        }

        private void drawAlienAt(Canvas c, Alien a) {
            if (!a.alive && (a.die < 0 || a.die >= 0.4f)) return;
            float x = ax(a), y = ay(a);
            float k = 1, rot = 0;
            if (introT < 1.2f && a.alive) {   // 一波开始：一个接一个从上面弹下来
                float t = Math.max(0, Math.min(1, (introT - (a.row * cols + a.col) * 0.018f) / 0.35f));
                if (t <= 0) return;
                k = easeOutBack(t);
                y -= (1 - easeOutCubic(t)) * 80;
            }
            if (a.die >= 0) { float t = a.die / 0.4f; k = 1 - easeInCubic(t); rot = t * 260; }
            // 每走一步轻轻压扁再弹回
            float sq = (1 - easeOutBack(stepT)) * 0.12f;
            float bob = (float) Math.sin(time * 3 + a.col * 0.7f + a.row) * 3;
            c.save();
            c.translate(X(x), Y(y + bob));
            c.scale(s * k * (1 + sq), s * k * (1 - sq));
            c.rotate(rot);
            boolean leg = frame == 1;
            if (a.type == 0) drawBubbler(c, leg);
            else if (a.type == 1) drawFuzz(c, leg);
            else drawJelly(c, leg);
            c.restore();
        }

        /** 泡泡怪：粉色圆身子、一只大眼睛、头顶天线。 */
        private void drawBubbler(Canvas c, boolean leg) {
            paint.setColor(Color.rgb(240, 98, 146));
            paint.setStrokeWidth(4);
            c.drawLine(0, -22, leg ? 8 : -8, -40, paint);
            paint.setColor(Color.rgb(255, 241, 118));
            c.drawCircle(leg ? 8 : -8, -42, 7, paint);
            paint.setColor(Color.rgb(240, 98, 146));
            for (int i = -1; i <= 1; i++) {
                float lx = i * 16 + (leg ? 3 : -3);
                rect.set(lx - 6, 14, lx + 6, 32);
                c.drawRoundRect(rect, 6, 6, paint);
            }
            paint.setColor(Color.rgb(248, 187, 208));
            c.drawCircle(0, 0, 28, paint);
            paint.setColor(Color.argb(160, 255, 255, 255));
            c.drawCircle(-12, -12, 6, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(0, -2, 13, paint);
            paint.setColor(Color.rgb(74, 20, 140));
            c.drawCircle(leg ? 2 : -2, 0, 7.5f, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(leg ? 4 : 0, -3, 2.6f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            paint.setColor(Color.rgb(173, 20, 87));
            rect.set(-8, 10, 8, 20);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** 毛球怪：紫色毛茸茸，两只小角。 */
        private void drawFuzz(Canvas c, boolean leg) {
            paint.setColor(Color.rgb(149, 117, 205));
            path.reset();
            path.moveTo(-24, -14); path.lineTo(leg ? -34 : -30, -36); path.lineTo(-12, -22); path.close();
            path.moveTo(24, -14); path.lineTo(leg ? 30 : 34, -36); path.lineTo(12, -22); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(126, 87, 194));
            for (int i = 0; i < 12; i++) {   // 一圈毛
                double a = i * Math.PI / 6 + (leg ? 0.15 : 0);
                c.drawCircle((float) Math.cos(a) * 26, (float) Math.sin(a) * 24, 9, paint);
            }
            paint.setColor(Color.rgb(179, 157, 219));
            c.drawCircle(0, 0, 26, paint);
            drawEyes2(c, 0, -3, 8);
            paint.setColor(Color.argb(150, 255, 138, 128));
            c.drawCircle(-17, 9, 5, paint);
            c.drawCircle(17, 9, 5, paint);
            paint.setColor(Color.rgb(74, 20, 140));
            rect.set(-5, 8, 5, 16);
            c.drawOval(rect, paint);
        }

        /** 果冻章鱼：青色圆顶，下面四条小腿一摆一摆。 */
        private void drawJelly(Canvas c, boolean leg) {
            paint.setColor(Color.rgb(0, 172, 193));
            for (int i = 0; i < 4; i++) {
                float lx = -24 + i * 16;
                float sw = ((i % 2 == 0) == leg ? 5 : -5);
                rect.set(lx - 6 + sw, 6, lx + 6 + sw, 30);
                c.drawRoundRect(rect, 6, 6, paint);
            }
            paint.setColor(Color.rgb(77, 208, 225));
            rect.set(-32, -26, 32, 22);
            c.drawRoundRect(rect, 30, 22, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            rect.set(-22, -18, -8, -8);
            c.drawOval(rect, paint);
            drawEyes2(c, 0, -2, 7.5f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            paint.setColor(Color.rgb(0, 96, 100));
            rect.set(-9, 4, 9, 14);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawEyes2(Canvas c, float cx, float cy, float r) {
            for (int sd = -1; sd <= 1; sd += 2) {
                float ex = cx + sd * r * 1.4f;
                paint.setColor(Color.WHITE);
                c.drawCircle(ex, cy, r, paint);
                paint.setColor(Color.rgb(33, 33, 33));
                c.drawCircle(ex, cy + r * 0.15f, r * 0.6f, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(ex + r * 0.25f, cy - r * 0.2f, r * 0.22f, paint);
            }
        }

        private void drawSaucer(Canvas c, float x, float y) {
            float bob = (float) Math.sin(time * 4) * 6;
            c.save();
            c.translate(X(x), Y(y + bob));
            c.scale(s, s);
            c.rotate((float) Math.sin(time * 3) * 6);
            paint.setColor(Color.argb(120, 179, 229, 252));   // 玻璃罩
            c.drawCircle(0, -10, 30, paint);
            paint.setColor(Color.rgb(165, 214, 167));   // 里面坐着的小家伙
            c.drawCircle(0, -6, 16, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(-6, -8, 3.5f, paint);
            c.drawCircle(6, -8, 3.5f, paint);
            paint.setColor(Color.rgb(255, 128, 171));
            rect.set(-68, -6, 68, 24);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(255, 205, 210));
            rect.set(-56, -4, 56, 10);
            c.drawOval(rect, paint);
            for (int i = 0; i < 5; i++) {   // 一圈小灯
                boolean on = ((int) (time * 8) + i) % 2 == 0;
                paint.setColor(on ? Color.rgb(255, 241, 118) : Color.rgb(255, 183, 77));
                c.drawCircle(-44 + i * 22, 14, 5, paint);
            }
            c.restore();
        }

        private void drawBomb(Canvas c, Bomb b) {
            float q = (float) Math.sin(b.age * 14) * 0.15f;
            c.save();
            c.translate(X(b.x), Y(b.y));
            c.scale(s * (1 + q), s * (1 - q));
            paint.setColor(Color.argb(90, 206, 147, 216));
            c.drawCircle(0, 0, 18, paint);
            paint.setColor(Color.rgb(186, 104, 200));
            path.reset();
            path.moveTo(0, -18); path.quadTo(12, -2, 11, 6); path.quadTo(0, 18, -11, 6); path.quadTo(-12, -2, 0, -18); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(-4, 0, 3.5f, paint);
            c.restore();
        }

        private void drawCannon(Canvas c) {
            float k = 1, rot = 0;
            boolean blink = invuln > 0 && hitT >= 1.2f && (int) (time * 10) % 2 == 0;
            if (hitT < 1.2f) {   // 被打中：转两圈、缩一下，再弹回来
                float t = hitT / 1.2f;
                rot = easeOutCubic(t) * 720;
                k = t < 0.5f ? 1 - 0.4f * easeOutCubic(t * 2) : 0.6f + 0.4f * easeOutBack((t - 0.5f) * 2);
            }
            if (overDelay >= 0 && lives <= 0) k *= Math.max(0, overDelay / 1.3f);
            float recoil = fireT < 0.18f ? (1 - easeOutCubic(fireT / 0.18f)) * 10 : 0;
            float tilt = Math.max(-1, Math.min(1, pv / 640)) * 6;
            c.save();
            c.translate(X(px), Y(CANNON_Y));
            c.scale(s * k, s * k);
            c.rotate(rot + tilt);
            if (blink) { c.restore(); return; }
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-56, 34, 56, 48);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(255, 202, 40));   // 炮管
            rect.set(-10, -52 + recoil, 10, -6);
            c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.rgb(255, 241, 118));
            rect.set(-13, -58 + recoil, 13, -46 + recoil);
            c.drawRoundRect(rect, 6, 6, paint);
            paint.setColor(Color.rgb(41, 182, 246));   // 车身
            rect.set(-52, -16, 52, 30);
            c.drawRoundRect(rect, 22, 22, paint);
            paint.setColor(Color.rgb(129, 212, 250));
            rect.set(-30, -30, 30, 4);
            c.drawRoundRect(rect, 18, 18, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-10, -14, 7, paint);
            c.drawCircle(10, -14, 7, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(-9, -13, 4, paint);
            c.drawCircle(11, -13, 4, paint);
            paint.setColor(Color.rgb(1, 87, 155));   // 轮子
            float wr = px / 14f * 57.3f;
            for (int i = -1; i <= 1; i++) {
                c.drawCircle(i * 32, 30, 12, paint);
                paint.setColor(Color.rgb(179, 229, 252));
                c.save(); c.rotate(wr, i * 32, 30); c.drawRect(i * 32 - 2, 20, i * 32 + 2, 40, paint); c.restore();
                paint.setColor(Color.rgb(1, 87, 155));
            }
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
            pill(c, right - wl - size * 0.6f - ww / 2, cy, wv, size, Color.rgb(128, 222, 234), 1, ww);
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
            float cw = w * 0.54f, ch = h * 0.56f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 40, 30, 70));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(128, 222, 234);
            if (state == TITLE) {
                title = "外星小怪"; sub = "◀ ▶ 移动小炮台，OK 发射";
                l1 = "把一排排走下来的小怪都变成星星！";
                l2 = "躲在绿色小盾牌后面 · 打中飞碟有大奖";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "得分 " + score + " · 第 " + wave + " 波";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "差一点点！"; tc = Color.WHITE; sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "打到第 " + wave + " 波 · " + popped + " 只小怪变成了星星";
                hint = "真棒！按 OK 再来一次吧";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.21f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER ? 0.06f : 0.045f));
            c.drawText(sub, cx, y + ch * 0.38f, text);
            text.setTextSize(h * 0.031f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.51f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.6f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.71f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
