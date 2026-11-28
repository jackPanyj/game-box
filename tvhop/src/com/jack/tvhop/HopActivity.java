package com.jack.tvhop;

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
 * 跳跳冒险：横版跳跃。◀ ▶ 跑（带加速和滑行），OK 或 ▲ 跳（按得越久跳得越高），踩小豆虫让它变成星星，
 * 收集金币，碰到旗子过关。6 关，开始卡片上 ◀ ▶ 选择已经解锁的关。
 * 宝宝模式（KidCare.baby()）：掉下坑不扣心（从刚才站的地方回来）、小豆虫走得慢、5 颗心，最高分单独记。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 */
public class HopActivity extends Activity {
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
            if (dir != padDir) {   // 摇杆也要“松开”，否则按住跑的状态停不下来
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, T = 60;
        private static final int ROWS = 15, LEVELS = 6;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3, WIN = 4;
        private static final int ENEMY = 0, PLAT_H = 1, PLAT_V = 2, SPRING = 3, CHECK = 4, GOAL = 5;
        private static final float GRAV = 2600, JUMP_V = 1120, SPRING_V = 1600, MAX_FALL = 1300;
        private static final float HW = 22, PH = 54;   // 小团子的半宽和身高
        private static final String[] NAMES = {"青草小路", "小河跳跳", "弹簧山坡", "云朵吊桥", "蘑菇森林", "彩虹城堡"};

        static final class Ent {
            int kind; float x, y, x0, y0, w, h, vx, dx, dy, t, range, dieT = -1; boolean on;
        }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private char[][] g = new char[ROWS][1];
        private int cols = 1, coinTotal;
        private final ArrayList<Ent> ents = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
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

        // 宝宝模式：掉坑不扣心、小豆虫慢、心更多，最高分单独记
        private final boolean baby = KidCare.baby();
        private final int maxLives = baby ? 5 : 3;
        private final float runMax = baby ? 380 : 430, enemySpeed = baby ? 45 : 80;
        private final String sfxKey = baby ? "_baby" : "";

        private int state = TITLE, level, unlocked, lives = maxLives, coins, stomps, score, best, earnedStars;
        private float time, cardT, shake, scorePulse, heartPulse, coinPulse, shownScore, winT, titleCam;
        // 小团子
        private float prevPy, px, py, vx, vy, sq, sqV, coyote, buffer, invuln, runPhase, respawnT = 9, blinkT = 2, safeX, safeY, checkX, checkY;
        private boolean onGround, left, right, jumpHeld;
        private int facing = 1;
        private Ent riding;
        private float cam;
        private Shader sky;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("hop", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.max(0, Math.min(LEVELS - 1, prefs.getInt("unlocked", 0)));
            level = unlocked;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            buildLevel(level);
            setFocusable(true);
        }

        private int bestOf(int lv) { return prefs.getInt("best_" + lv + sfxKey, 0); }
        private int starsOf(int lv) { return prefs.getInt("stars_" + lv, 0); }

        // ------------------------------------------------------------ 关卡（用几个小函数拼出来）

        private void lv(int w) {
            cols = w;
            g = new char[ROWS][w];
            for (int r = 0; r < ROWS; r++) for (int c = 0; c < w; c++) g[r][c] = r >= 13 ? '#' : '.';
            ents.clear();
        }
        private void gap(int a, int b) { for (int c = a; c <= b; c++) for (int r = 0; r < ROWS; r++) g[r][c] = '.'; }
        private void blk(int x, int y, int w) { for (int i = 0; i < w; i++) g[y][x + i] = '#'; }
        private void one(int x, int y, int w) { for (int i = 0; i < w; i++) g[y][x + i] = '-'; }
        private void hill(int x, int w, int h) { for (int c = x; c < x + w; c++) for (int r = 13 - h; r < 13; r++) g[r][c] = '#'; }
        private void coins(int x, int y, int n) { for (int i = 0; i < n; i++) g[y][x + i] = 'o'; }
        /** y = 脚下那一格的行号（站在第 y 行的顶上）。 */
        private void ent(int kind, int x, int y, float range) {
            Ent e = new Ent();
            e.kind = kind; e.range = range;
            e.x0 = e.x = x * T + (kind == PLAT_H || kind == PLAT_V ? 0 : T / 2); e.y0 = e.y = y * T;
            switch (kind) {
                case ENEMY: e.w = 50; e.h = 46; e.vx = -enemySpeed; break;
                case PLAT_H: case PLAT_V: e.w = 3 * T; e.h = 26; e.t = 0; break;
                case SPRING: e.w = 50; e.h = 34; e.t = 9; break;
                default: e.w = 30; e.h = 160; e.t = 9; break;
            }
            ents.add(e);
        }
        private void E(int x) { ent(ENEMY, x, 13, 0); }

        private void buildLevel(int n) {
            switch (n) {
                case 0:
                    lv(72);
                    coins(5, 11, 4); one(10, 10, 4); coins(10, 9, 4); E(18);
                    gap(24, 25); coins(23, 11, 4);
                    hill(30, 3, 1); hill(33, 3, 2); coins(33, 10, 3);
                    ent(CHECK, 38, 13, 0); E(44);
                    ent(SPRING, 50, 13, 0); coins(49, 6, 3); coins(49, 5, 3);
                    gap(56, 57); coins(55, 11, 4); E(62);
                    ent(GOAL, 68, 13, 0);
                    break;
                case 1:
                    lv(90);
                    coins(4, 11, 3); gap(9, 11); coins(9, 10, 3); E(15);
                    gap(20, 25); one(19, 10, 3); one(23, 8, 3); coins(23, 7, 3);
                    E(30); E(36); ent(CHECK, 40, 13, 0);
                    hill(44, 4, 2); gap(48, 50); hill(51, 4, 2); coins(48, 9, 3);
                    E(58); gap(62, 64); coins(62, 10, 3);
                    ent(SPRING, 70, 13, 0); one(72, 7, 4); coins(72, 6, 4);
                    E(79); ent(GOAL, 85, 13, 0);
                    break;
                case 2:
                    lv(95);
                    hill(8, 3, 2); hill(11, 3, 4); coins(11, 8, 3);
                    ent(SPRING, 16, 13, 0); blk(18, 6, 5); coins(18, 5, 5);
                    gap(24, 27); coins(24, 10, 4); E(31); E(35);
                    ent(CHECK, 38, 13, 0);
                    hill(42, 6, 3); ent(ENEMY, 45, 10, 0);
                    gap(48, 50); ent(SPRING, 53, 13, 0); coins(52, 5, 3);
                    gap(56, 58); one(60, 10, 3); one(64, 8, 3); one(68, 10, 3); coins(64, 7, 3);
                    E(73); E(77); ent(SPRING, 80, 13, 0); blk(82, 7, 4); coins(82, 6, 4);
                    ent(GOAL, 90, 13, 0);
                    break;
                case 3:
                    lv(100);
                    coins(4, 11, 3);
                    gap(10, 16); ent(PLAT_H, 10, 11, 4); coins(11, 9, 5);
                    E(21); ent(CHECK, 26, 13, 0);
                    gap(30, 35); ent(PLAT_V, 32, 12, 3); coins(32, 7, 3);
                    E(40); hill(44, 3, 2);
                    gap(48, 56); ent(PLAT_H, 49, 11, 4); coins(50, 9, 6);
                    ent(CHECK, 60, 13, 0); E(64); E(68);
                    gap(72, 77); one(74, 10, 2); coins(74, 9, 2);
                    ent(SPRING, 81, 13, 0); coins(80, 5, 3);
                    E(88); ent(GOAL, 95, 13, 0);
                    break;
                case 4:
                    lv(105);
                    E(10); E(14);
                    hill(18, 2, 1); hill(20, 2, 2); hill(22, 2, 3); hill(24, 4, 4); ent(ENEMY, 26, 9, 0);
                    gap(28, 30); coins(28, 7, 3);
                    hill(31, 4, 4); hill(35, 2, 3); hill(37, 2, 2); hill(39, 2, 1);
                    ent(CHECK, 44, 13, 0);
                    E(48); E(53); E(57); one(50, 10, 5); coins(50, 9, 5);
                    gap(61, 64); ent(PLAT_H, 61, 11, 2); coins(61, 10, 4);
                    E(68); ent(SPRING, 71, 13, 0); blk(73, 6, 5); ent(ENEMY, 76, 6, 0); coins(73, 5, 5);
                    ent(CHECK, 81, 13, 0);
                    gap(85, 87); coins(85, 11, 3); gap(91, 93); coins(91, 11, 3);
                    E(96); ent(GOAL, 100, 13, 0);
                    break;
                default:
                    lv(115);
                    coins(4, 11, 4); E(9);
                    gap(13, 17); ent(PLAT_H, 13, 11, 3); coins(13, 10, 5);
                    ent(SPRING, 21, 13, 0); blk(23, 7, 4); coins(23, 6, 4);
                    E(30); hill(33, 3, 2); gap(36, 39); hill(40, 3, 2); ent(ENEMY, 41, 11, 0); coins(36, 9, 4);
                    ent(CHECK, 46, 13, 0);
                    gap(49, 53); ent(PLAT_V, 50, 12, 3); coins(50, 7, 3);
                    E(57); E(60);
                    gap(63, 73); one(63, 10, 3); one(67, 8, 3); one(71, 10, 3); coins(67, 7, 3);
                    ent(CHECK, 78, 13, 0); E(82); E(86);
                    ent(SPRING, 90, 13, 0); blk(92, 6, 3); coins(92, 5, 3);
                    gap(97, 101); ent(PLAT_H, 97, 11, 3); coins(97, 10, 5);
                    E(106); ent(GOAL, 110, 13, 0);
                    break;
            }
            coinTotal = 0;
            for (int r = 0; r < ROWS; r++) for (int c = 0; c < cols; c++) if (g[r][c] == 'o') coinTotal++;
            px = 2 * T + T / 2; py = 13 * T; vx = vy = 0; facing = 1;
            safeX = checkX = px; safeY = checkY = py;
            riding = null; onGround = true; cam = 0; titleCam = 0;
        }

        private boolean solid(int c, int r) {
            if (c < 0 || c >= cols) return true;   // 左右两头是墙
            if (r < 0 || r >= ROWS) return false;
            return g[r][c] == '#';
        }
        private boolean floorAt(int c, int r) {
            if (c < 0 || c >= cols || r < 0 || r >= ROWS) return false;
            return g[r][c] == '#' || g[r][c] == '-';
        }

        // ------------------------------------------------------------ 流程

        private void startLevel(int n) {
            level = n;
            buildLevel(n);
            lives = maxLives; coins = 0; stomps = 0; score = 0; shownScore = 0; newRecord = false;
            invuln = 0; respawnT = 0; bits.clear(); pops.clear(); sq = 0; sqV = 0;
            left = right = jumpHeld = false; buffer = 0;
            best = bestOf(n);
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void gameOver() {
            state = OVER; cardT = -0.6f;
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        private void win() {
            state = WIN; winT = 0; cardT = -1.3f;
            score += 200 + lives * 50;
            scorePulse = 1;
            float ratio = coinTotal == 0 ? 1 : coins / (float) coinTotal;
            earnedStars = 1 + (ratio >= 0.5f ? 1 : 0) + (ratio >= 0.8f ? 1 : 0);
            SharedPreferences.Editor ed = prefs.edit();
            if (earnedStars > starsOf(level)) ed.putInt("stars_" + level, earnedStars);
            if (score > bestOf(level)) { ed.putInt("best_" + level + sfxKey, score); newRecord = true; best = score; }
            if (level + 1 > unlocked && level + 1 < LEVELS) { unlocked = level + 1; ed.putInt("unlocked", unlocked); }
            ed.apply();
            if (music != null) music.pause();
            sound(Sfx.WIN);
            for (int i = 0; i < 40; i++) confetti();
        }

        void onLeave() {
            hidden = true;
            left = right = jumpHeld = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                left = right = jumpHeld = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER || state == WIN) { toTitle(); return false; }
            return true;
        }

        private void toTitle() { state = TITLE; cardT = 0; buildLevel(level); }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { left = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { right = false; return true; }
            if (isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP) { jumpHeld = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { left = true; return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { right = true; return true; }
                if (isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP) {
                    if (repeat == 0) { buffer = 0.13f; jumpHeld = true; }   // 跳跃缓冲：落地前一点点按也算
                    return true;
                }
                return k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startLevel(level);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == OVER && cardT > 0.3f) startLevel(level);
                else if (state == WIN && cardT > 0.3f) {
                    if (level + 1 < LEVELS) startLevel(level + 1);
                    else toTitle();
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == TITLE) { if (level > 0) { level--; buildLevel(level); cardT = 0.75f; sound(Sfx.MOVE); } }
                    else if (state == PAUSE || state == OVER || state == WIN) startLevel(level);   // 重玩本关
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && level < unlocked) { level++; buildLevel(level); cardT = 0.75f; sound(Sfx.MOVE); }
                    return true;
            }
            return false;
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
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 1300 * dt;
                if (b.life <= 0) bitPool.add(bits.remove(i));
            }
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 2.5f);
            coinPulse = Math.max(0, coinPulse - dt * 4);
            cardT = Math.min(1, cardT + dt / 0.4f);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            blinkT -= dt; if (blinkT < -0.15f) blinkT = 2 + random.nextFloat() * 3;
            float acc = -200 * sq - 16 * sqV;   // 挤压回弹：sq>0 压扁，<0 拉长
            sqV += acc * dt; sq += sqV * dt;
            if (state == TITLE || state == PLAY || state == WIN) for (Ent e : ents) e.t += dt;

            if (state == TITLE) {   // 开始画面：镜头慢慢扫过选中的关
                updatePlatforms(dt);
                titleCam += dt * 60;
                float maxCam = cols * T - W;
                float k = (float) (0.5 - 0.5 * Math.cos(titleCam / Math.max(200, maxCam) * Math.PI));
                cam = k * maxCam;
                runPhase += dt * 3;
                return;
            }
            if (state == PAUSE || state == OVER) return;
            if (state == WIN) {
                winT += dt;
                if (random.nextFloat() < dt * 8) confetti();
                vx += (0 - vx) * Math.min(1, dt * 6);
                if (onGround && winT > 0.4f && ((int) (winT / 0.7f)) != ((int) ((winT - dt) / 0.7f))) { vy = -700; onGround = false; sqV -= 2; }   // 高兴地蹦
                updatePlatforms(dt);
                physics(dt, 0);
                updateCam(dt);
                return;
            }

            updatePlatforms(dt);
            updateEnemies(dt);
            invuln = Math.max(0, invuln - dt);
            respawnT += dt;
            buffer -= dt;
            int dir = (right ? 1 : 0) - (left ? 1 : 0);
            if (dir != 0) facing = dir;
            float target = dir * runMax;
            float a = onGround ? (dir != 0 ? 2600 : 3000) : 1700;   // 速度缓动：按住加速，松开滑一小段
            if (vx < target) vx = Math.min(target, vx + a * dt); else if (vx > target) vx = Math.max(target, vx - a * dt);
            coyote = onGround ? 0.1f : coyote - dt;   // 离开平台后 0.1 秒内还能起跳
            if (buffer > 0 && coyote > 0) {
                vy = -JUMP_V; onGround = false; coyote = 0; buffer = 0; riding = null;
                sqV -= 2.4f;
                dust(px, py, 5);
                sound(Sfx.JUMP);
            }
            physics(dt, 1);
            if (onGround) runPhase += Math.abs(vx) * dt / 26;

            collectCoins();
            touchEnts();
            if (state != PLAY) return;
            if (py > ROWS * T + 140) fellInPit();
            updateCam(dt);
        }

        private void updateCam(float dt) {
            float look = vx * 0.35f;
            float target = Math.max(0, Math.min(cols * T - W, px - W * 0.4f + look));
            cam += (target - cam) * Math.min(1, dt * 5);   // 镜头平滑跟随
        }

        private void updatePlatforms(float dt) {
            float period = baby ? 5.5f : 4.2f;
            for (Ent e : ents) {
                if (e.kind != PLAT_H && e.kind != PLAT_V) continue;
                float k = (float) (0.5 - 0.5 * Math.cos(e.t / period * Math.PI * 2));   // 往返本身就是缓入缓出
                float nx = e.kind == PLAT_H ? e.x0 + k * e.range * T : e.x0;
                float ny = e.kind == PLAT_V ? e.y0 - k * e.range * T : e.y0;
                e.dx = nx - e.x; e.dy = ny - e.y; e.x = nx; e.y = ny;
            }
        }

        private void updateEnemies(float dt) {
            for (int i = ents.size() - 1; i >= 0; i--) {
                Ent e = ents.get(i);
                if (e.kind != ENEMY) continue;
                if (e.dieT >= 0) {   // 被踩：压扁 → 变成星星
                    e.dieT += dt;
                    if (e.dieT > 0.28f) {
                        sparks(e.x, e.y - 20, 14, Color.rgb(255, 235, 59));
                        ents.remove(i);
                    }
                    continue;
                }
                float nx = e.x + e.vx * dt;
                int row = (int) (e.y / T) ;   // 脚下那一行
                int front = (int) ((nx + Math.signum(e.vx) * e.w / 2) / T);
                boolean wall = solid(front, row - 1);
                boolean floor = floorAt(front, row);
                if (wall || !floor) e.vx = -e.vx; else e.x = nx;
            }
        }

        /** 移动小团子并处理和地形、平台的碰撞。 */
        private void physics(float dt, int mode) {
            prevPy = py;
            if (riding != null) { px += riding.dx; py += riding.dy; }
            float gmul = 1;
            if (vy < 0 && !jumpHeld && mode == 1) gmul = 2.5f;              // 早松手：跳得矮
            else if (Math.abs(vy) < 140 && jumpHeld) gmul = 0.6f;           // 最高点稍微停一下，好控制
            vy = Math.min(MAX_FALL, vy + GRAV * gmul * dt);
            // 横向
            px += vx * dt;
            float top = py - PH + 2, bot = py - 2;
            int r0 = (int) Math.floor(top / T), r1 = (int) Math.floor(bot / T);
            if (vx > 0) {
                int c = (int) Math.floor((px + HW) / T);
                for (int r = r0; r <= r1; r++) if (solid(c, r)) { px = c * T - HW - 0.01f; vx = 0; break; }
            } else if (vx < 0) {
                int c = (int) Math.floor((px - HW) / T);
                for (int r = r0; r <= r1; r++) if (solid(c, r)) { px = (c + 1) * T + HW + 0.01f; vx = 0; break; }
            }
            // 纵向
            float old = py;
            py += vy * dt;
            boolean was = onGround;
            float impact = vy;
            onGround = false;
            riding = null;
            int cl = (int) Math.floor((px - HW + 1) / T), cr = (int) Math.floor((px + HW - 1) / T);
            if (vy >= 0) {
                int ra = (int) Math.floor(old / T), rb = (int) Math.floor(py / T);
                float land = Float.MAX_VALUE;
                for (int r = Math.max(0, ra); r <= rb && r < ROWS; r++) {
                    if (r * T < old - 0.5f) continue;
                    boolean hit = false;
                    for (int c = cl; c <= cr; c++) if (floorAt(c, r)) hit = true;
                    if (hit) { land = r * T; break; }
                }
                Ent best = null;
                for (Ent e : ents) {
                    if (e.kind != PLAT_H && e.kind != PLAT_V) continue;
                    if (px + HW < e.x || px - HW > e.x + e.w) continue;
                    if (old <= e.y + 0.5f && py >= e.y && e.y < land) { land = e.y; best = e; }
                }
                if (land != Float.MAX_VALUE) {
                    py = land; vy = 0; onGround = true; riding = best;
                    if (!was && impact > 350) {
                        sqV += Math.min(3f, 1f + impact / 800f);
                        dust(px, py, 4);
                        if (impact > 700) sound(Sfx.LAND);
                    }
                }
            } else {
                float head = py - PH;
                int r = (int) Math.floor(head / T);
                boolean hit = false;
                for (int c = cl; c <= cr; c++) if (solid(c, r) && r >= 0) hit = true;
                if (hit) { py = (r + 1) * T + PH; vy = 0; }
            }
            if (px < HW) px = HW;
            // 记下最后站稳的地方（宝宝模式掉坑后从这里回来）
            if (onGround && riding == null) {
                int row = (int) (py / T);
                if (floorAt(cl, row) && floorAt(cr, row)) { safeX = px; safeY = py; }
            }
        }

        private void collectCoins() {
            int cl = (int) Math.floor((px - HW) / T), cr = (int) Math.floor((px + HW) / T);
            int r0 = (int) Math.floor((py - PH) / T), r1 = (int) Math.floor((py - 1) / T);
            for (int r = Math.max(0, r0); r <= r1 && r < ROWS; r++)
                for (int c = Math.max(0, cl); c <= cr && c < cols; c++)
                    if (g[r][c] == 'o') {
                        g[r][c] = '.';
                        coins++; score += 10; scorePulse = 1; coinPulse = 1;
                        sparks(c * T + T / 2, r * T + T / 2, 6, Color.rgb(255, 213, 79));
                        sound(Sfx.COIN);
                    }
        }

        private void touchEnts() {
            float old = prevPy;
            for (int i = 0; i < ents.size(); i++) {
                Ent e = ents.get(i);
                switch (e.kind) {
                    case ENEMY: {
                        if (e.dieT >= 0) break;
                        if (Math.abs(px - e.x) > HW + e.w / 2 - 4 || py < e.y - e.h || py - PH > e.y) break;
                        if (vy > 0 && old <= e.y - e.h + 22) {   // 从上面踩
                            e.dieT = 0;
                            stomps++; score += 50; scorePulse = 1;
                            vy = jumpHeld ? -1000 : -720; onGround = false; sqV -= 1.6f;
                            pop(e.x, e.y - e.h - 30, "+50", Color.rgb(178, 255, 89), 46);
                            sound(Sfx.STOMP);
                        } else if (invuln <= 0 && respawnT > 0.6f) hurt(e.x);
                        break;
                    }
                    case SPRING: {
                        float st = e.y - e.h;
                        if (vy > 0 && Math.abs(px - e.x) < HW + e.w / 2 && py >= st && old <= st + 24) {
                            py = st; vy = -SPRING_V; onGround = false; riding = null; e.t = 0; sqV -= 3f;
                            sound(Sfx.SPRING);
                        }
                        break;
                    }
                    case CHECK:
                        if (!e.on && px > e.x - 10) {
                            e.on = true; e.t = 0; checkX = e.x; checkY = e.y;
                            pop(e.x, e.y - 200, "存档啦！", Color.rgb(129, 212, 250), 42);
                            sparks(e.x, e.y - 150, 10, Color.rgb(129, 212, 250));
                            sound(Sfx.CHECK);
                        }
                        break;
                    case GOAL:
                        if (px > e.x - 14) { e.on = true; e.t = 0; win(); return; }
                        break;
                }
            }
        }

        private void hurt(float fromX) {
            lives--; heartPulse = 1; shake = 0.35f;
            invuln = baby ? 2.4f : 1.6f;
            vx = (px < fromX ? -1 : 1) * 320; vy = -600; onGround = false; riding = null;
            sound(Sfx.HURT);
            if (lives <= 0) { lives = 0; gameOver(); }
        }

        private void fellInPit() {
            sound(Sfx.FALL);
            if (baby) {   // 宝宝模式：不扣心，从刚才站稳的地方回来
                px = safeX; py = safeY;
                pop(px, py - 120, "没关系～", Color.rgb(255, 205, 210), 46);
            } else {
                lives--; heartPulse = 1;
                if (lives <= 0) { lives = 0; gameOver(); return; }
                px = checkX; py = checkY;
            }
            vx = 0; vy = 0; onGround = true; riding = null; respawnT = 0; invuln = 1.2f;
            cam = Math.max(0, Math.min(cols * T - W, px - W * 0.4f));
        }

        private Bit bit() {
            Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
            bits.add(b);
            return b;
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = bit();
                double a = -Math.PI * random.nextFloat();
                float sp = 220 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.45f + random.nextFloat() * 0.35f; b.color = color; b.star = i % 2 == 0; b.size = 7;
            }
        }

        private void dust(float x, float y, int n) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = bit();
                b.x = x + (random.nextFloat() - 0.5f) * 40; b.y = y - 4;
                b.vx = (random.nextFloat() - 0.5f) * 240; b.vy = -80 - random.nextFloat() * 120;
                b.max = b.life = 0.3f + random.nextFloat() * 0.2f; b.color = Color.rgb(239, 235, 233); b.star = false; b.size = 6;
            }
        }

        private void confetti() {
            if (bits.size() >= 220) return;
            Bit b = bit();
            final int[] cs = {Color.rgb(255, 82, 82), Color.rgb(255, 213, 79), Color.rgb(105, 240, 174), Color.rgb(64, 196, 255), Color.rgb(234, 128, 252)};
            b.x = cam + random.nextFloat() * W; b.y = -20;
            b.vx = (random.nextFloat() - 0.5f) * 120; b.vy = 100 + random.nextFloat() * 200;
            b.max = b.life = 1.6f + random.nextFloat(); b.color = cs[random.nextInt(cs.length)]; b.star = random.nextBoolean(); b.size = 8;
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 0.95f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private float WX(float wx) { return ox + (wx - cam) * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            drawBackground(c, w, h);
            drawTiles(c);
            for (Ent e : ents) drawEnt(c, e);
            if (state != TITLE) drawHero(c);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(b.size * 4 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", WX(b.x), Y(b.y) + b.size * 1.3f * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(WX(b.x), Y(b.y), b.size * s, paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, WX(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, WX(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, WX(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawBackground(Canvas c, int w, int h) {
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, h, Color.rgb(100, 181, 246), Color.rgb(224, 247, 250), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留透明度
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 太阳
            paint.setColor(Color.argb(70, 255, 241, 118));
            c.drawCircle(X(1350), Y(150), 95 * s, paint);
            paint.setColor(Color.rgb(255, 238, 88));
            c.drawCircle(X(1350), Y(150), 62 * s, paint);
            // 云（很慢的视差）
            paint.setColor(Color.argb(230, 255, 255, 255));
            for (int i = 0; i < 6; i++) {
                float cx = ((i * 380 - cam * 0.12f + time * 10) % 2200 + 2200) % 2200 - 300, cy = 120 + (i % 3) * 70;
                c.drawCircle(X(cx), Y(cy), 34 * s, paint);
                c.drawCircle(X(cx + 40), Y(cy - 18), 44 * s, paint);
                c.drawCircle(X(cx + 86), Y(cy), 32 * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 86), Y(cy + 32));
                c.drawRect(rect, paint);
            }
            // 远山、近山两层视差
            hills(c, 0.2f, 560, 120, 380, Color.rgb(165, 214, 167));
            hills(c, 0.45f, 650, 90, 250, Color.rgb(129, 199, 132));
        }

        private void hills(Canvas c, float par, float base, float amp, float wave, int color) {
            paint.setColor(color);
            path.reset();
            path.moveTo(X(0), Y(H));
            float off = cam * par;
            for (float x = 0; x <= W + 20; x += 25) {
                float wx = x + off;
                float y = base - amp * (0.6f * (float) Math.abs(Math.sin(wx / wave)) + 0.4f * (float) Math.abs(Math.sin(wx / (wave * 0.53f) + 1.3f)));
                path.lineTo(X(x), Y(y));
            }
            path.lineTo(X(W + 20), Y(H));
            path.close();
            c.drawPath(path, paint);
        }

        private void drawTiles(Canvas c) {
            int c0 = Math.max(0, (int) (cam / T) - 1), c1 = Math.min(cols - 1, (int) ((cam + W) / T) + 1);
            for (int col = c0; col <= c1; col++) {
                float x = col * T;
                for (int r = 0; r < ROWS; r++) {
                    char ch = g[r][col];
                    float y = r * T;
                    if (ch == '#') {
                        boolean topOpen = r == 0 || g[r - 1][col] != '#';
                        paint.setColor(Color.rgb(161, 110, 76));
                        rect.set(WX(x) - 0.5f, Y(y), WX(x + T) + 0.5f, Y(y + T) + 0.5f);
                        c.drawRect(rect, paint);
                        paint.setColor(Color.rgb(141, 94, 64));   // 土里的小石子
                        c.drawCircle(WX(x + 16 + (col * 7 + r * 13) % 28), Y(y + 22 + (col * 11 + r * 5) % 26), 5 * s, paint);
                        if (topOpen) {   // 草皮：圆圆的波浪边
                            paint.setColor(Color.rgb(124, 179, 66));
                            rect.set(WX(x) - 0.5f, Y(y), WX(x + T) + 0.5f, Y(y + 18));
                            c.drawRect(rect, paint);
                            for (int k = 0; k < 3; k++) c.drawCircle(WX(x + 10 + k * 20), Y(y + 18), 10 * s, paint);
                            paint.setColor(Color.rgb(156, 204, 101));
                            rect.set(WX(x) - 0.5f, Y(y), WX(x + T) + 0.5f, Y(y + 6));
                            c.drawRect(rect, paint);
                        }
                    } else if (ch == '-') {   // 木板：可以从下面跳上去
                        paint.setColor(Color.rgb(188, 143, 98));
                        rect.set(WX(x + 1), Y(y), WX(x + T - 1), Y(y + 20));
                        c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                        paint.setColor(Color.rgb(215, 175, 130));
                        rect.set(WX(x + 4), Y(y + 2), WX(x + T - 4), Y(y + 7));
                        c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                    } else if (ch == 'o') {   // 金币：转圈（横向缩放）+ 上下轻轻浮
                        float k = (float) Math.cos(time * 4 + col * 0.6f);
                        float cy = y + T / 2 + (float) Math.sin(time * 3 + col) * 4;
                        float rw = 18 * Math.max(0.15f, Math.abs(k));
                        paint.setColor(Color.rgb(255, 179, 0));
                        rect.set(WX(x + T / 2 - rw), Y(cy - 20), WX(x + T / 2 + rw), Y(cy + 20));
                        c.drawOval(rect, paint);
                        paint.setColor(Color.rgb(255, 224, 102));
                        rect.set(WX(x + T / 2 - rw * 0.65f), Y(cy - 14), WX(x + T / 2 + rw * 0.65f), Y(cy + 14));
                        c.drawOval(rect, paint);
                    }
                }
            }
        }

        private void drawEnt(Canvas c, Ent e) {
            if (e.x + e.w + 200 < cam || e.x - 200 > cam + W) return;
            switch (e.kind) {
                case ENEMY: drawBug(c, e); break;
                case PLAT_H: case PLAT_V: {   // 白云平台
                    paint.setColor(Color.rgb(236, 239, 241));
                    for (int i = 0; i < 4; i++) c.drawCircle(WX(e.x + 22 + i * 45), Y(e.y + 12), 22 * s, paint);
                    paint.setColor(Color.WHITE);
                    rect.set(WX(e.x), Y(e.y), WX(e.x + e.w), Y(e.y + e.h));
                    c.drawRoundRect(rect, 13 * s, 13 * s, paint);
                    for (int i = 0; i < 3; i++) c.drawCircle(WX(e.x + 40 + i * 50), Y(e.y + 2), 16 * s, paint);
                    break;
                }
                case SPRING: {
                    float comp = 0;   // 被踩时压下去再弹起来
                    if (e.t < 0.45f) { float p = e.t / 0.45f; comp = (float) Math.sin(p * Math.PI * 2.2f) * (1 - p); }
                    float top = e.y - e.h * (1 - 0.45f * comp);
                    paint.setColor(Color.rgb(120, 144, 156));
                    rect.set(WX(e.x - 26), Y(e.y - 8), WX(e.x + 26), Y(e.y));
                    c.drawRoundRect(rect, 4 * s, 4 * s, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5 * s);
                    paint.setColor(Color.rgb(176, 190, 197));
                    path.reset();
                    path.moveTo(WX(e.x), Y(e.y - 8));
                    int n = 4;
                    for (int i = 1; i <= n; i++) {
                        float yy = e.y - 8 - (e.y - 8 - (top + 8)) * i / n;
                        path.lineTo(WX(e.x + (i % 2 == 0 ? -16 : 16)), Y(yy));
                    }
                    c.drawPath(path, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.rgb(239, 83, 80));
                    rect.set(WX(e.x - 28), Y(top), WX(e.x + 28), Y(top + 12));
                    c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                    break;
                }
                case CHECK: {
                    paint.setColor(Color.rgb(141, 110, 99));
                    rect.set(WX(e.x - 4), Y(e.y - 140), WX(e.x + 4), Y(e.y));
                    c.drawRect(rect, paint);
                    float up = e.on ? easeOutBack(clamp01(e.t / 0.5f)) : 0;
                    float fy = e.y - 30 - 100 * up;
                    paint.setColor(e.on ? Color.rgb(41, 182, 246) : Color.rgb(176, 190, 197));
                    float wave = (float) Math.sin(time * 6) * 6;
                    path.reset();
                    path.moveTo(WX(e.x + 4), Y(fy - 30));
                    path.quadTo(WX(e.x + 30), Y(fy - 30 + wave), WX(e.x + 58), Y(fy - 15));
                    path.quadTo(WX(e.x + 30), Y(fy + wave), WX(e.x + 4), Y(fy));
                    path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(255, 213, 79));
                    c.drawCircle(WX(e.x), Y(e.y - 144), 9 * s, paint);
                    break;
                }
                case GOAL: {
                    paint.setColor(Color.rgb(224, 224, 224));
                    rect.set(WX(e.x - 6), Y(e.y - 320), WX(e.x + 6), Y(e.y));
                    c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(121, 85, 72));
                    rect.set(WX(e.x - 30), Y(e.y - 20), WX(e.x + 30), Y(e.y));
                    c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                    float up = e.on ? easeOutCubic(clamp01(e.t / 1.0f)) : 0;
                    float fy = e.y - 60 - 220 * up;
                    float wave = (float) Math.sin(time * 5) * 8;
                    paint.setColor(Color.rgb(255, 112, 67));
                    path.reset();
                    path.moveTo(WX(e.x + 6), Y(fy - 60));
                    path.quadTo(WX(e.x + 50), Y(fy - 60 + wave), WX(e.x + 100), Y(fy - 30));
                    path.quadTo(WX(e.x + 50), Y(fy + wave), WX(e.x + 6), Y(fy));
                    path.close();
                    c.drawPath(path, paint);
                    text.setTextSize(34 * s);
                    text.setColor(Color.WHITE);
                    c.drawText("★", WX(e.x + 42), Y(fy - 18), text);
                    float k = 1 + 0.12f * (float) Math.sin(time * 4);
                    text.setTextSize(56 * s * k);
                    text.setColor(Color.rgb(255, 213, 79));
                    c.drawText("★", WX(e.x), Y(e.y - 312), text);
                    break;
                }
            }
        }

        /** 小豆虫：紫色圆豆子，两只小脚，被踩时压扁。原点在脚底中间。 */
        private void drawBug(Canvas c, Ent e) {
            float sx = 1, sy = 1;
            if (e.dieT >= 0) { float p = easeOutCubic(clamp01(e.dieT / 0.2f)); sx = 1 + 0.5f * p; sy = 1 - 0.65f * p; }
            float bob = e.dieT >= 0 ? 0 : (float) Math.abs(Math.sin(e.t * 9)) * 4;
            c.save();
            c.translate(WX(e.x), Y(e.y));
            c.scale(s * sx, s * sy);
            int dir = e.vx < 0 ? -1 : 1;
            paint.setColor(Color.rgb(74, 20, 140));   // 脚
            float step = (float) Math.sin(e.t * 9) * 6;
            rect.set(-20 + step, -10, -4 + step, 0); c.drawOval(rect, paint);
            rect.set(4 - step, -10, 20 - step, 0); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(149, 117, 205));
            rect.set(-26, -50 - bob, 26, -6 - bob);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(179, 157, 219));
            rect.set(-16, -44 - bob, 2, -30 - bob);
            c.drawOval(rect, paint);
            // 眼睛（看向前进方向）
            for (int i = -1; i <= 1; i += 2) {
                float ex = dir * 6 + i * 9;
                paint.setColor(Color.WHITE);
                c.drawCircle(ex, -32 - bob, 7, paint);
                paint.setColor(Color.rgb(33, 33, 33));
                c.drawCircle(ex + dir * 2, -31 - bob, 3.6f, paint);
            }
            // 小触角
            paint.setColor(Color.rgb(74, 20, 140));
            paint.setStrokeWidth(3);
            c.drawLine(-6, -48 - bob, -12, -60 - bob, paint);
            c.drawLine(6, -48 - bob, 12, -60 - bob, paint);
            paint.setColor(Color.rgb(255, 138, 128));
            c.drawCircle(-12, -61 - bob, 4, paint);
            c.drawCircle(12, -61 - bob, 4, paint);
            c.restore();
        }

        /** 小团子：薄荷绿的圆团子，头顶一片小叶子，围着红围巾。原点在脚底中间。 */
        private void drawHero(Canvas c) {
            if (invuln > 0 && ((int) (invuln * 12)) % 2 == 0) return;   // 受伤后闪烁
            float appear = respawnT < 0.45f ? easeOutBack(clamp01(respawnT / 0.45f)) : 1;
            float sqv = Math.max(-0.45f, Math.min(0.45f, sq));
            c.save();
            c.translate(WX(px), Y(py));
            c.scale(s * appear * (1 + sqv * 0.25f), s * appear * (1 - sqv * 0.25f));
            int f = facing;
            boolean air = !onGround;
            // 影子
            paint.setColor(Color.argb(50, 0, 0, 0));
            if (!air) { rect.set(-24, -5, 24, 4); c.drawOval(rect, paint); }
            // 脚
            float ph = (float) Math.sin(runPhase);
            float moving = Math.min(1, Math.abs(vx) / 200);
            paint.setColor(Color.rgb(255, 143, 0));
            float lf = air ? -6 : ph * 9 * moving, rf = air ? 6 : -ph * 9 * moving;
            float ly = air ? -8 : -Math.max(0, ph) * 6 * moving, ry = air ? -4 : -Math.max(0, -ph) * 6 * moving;
            rect.set(-20 + lf, -10 + ly, -2 + lf, 1 + ly); c.drawOval(rect, paint);
            rect.set(2 + rf, -10 + ry, 20 + rf, 1 + ry); c.drawOval(rect, paint);
            // 围巾尾巴（往身后飘）
            float flutter = (float) Math.sin(time * 14) * 4 + Math.min(14, Math.abs(vx) / 30);
            paint.setColor(Color.rgb(229, 57, 53));
            path.reset();
            path.moveTo(-f * 8, -26);
            path.quadTo(-f * (24 + flutter), -30 + flutter * 0.3f, -f * (34 + flutter), -18 - flutter * 0.4f);
            path.lineTo(-f * (30 + flutter), -12);
            path.quadTo(-f * 20, -18, -f * 6, -18);
            path.close();
            c.drawPath(path, paint);
            // 身体
            paint.setColor(Color.rgb(77, 208, 180));
            rect.set(-27, -58, 27, -6);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(178, 235, 220));   // 肚皮
            rect.set(-15 + f * 3, -34, 15 + f * 3, -8);
            c.drawOval(rect, paint);
            // 围巾
            paint.setColor(Color.rgb(239, 83, 80));
            rect.set(-24, -30, 24, -20);
            c.drawRoundRect(rect, 5, 5, paint);
            // 头顶小叶子（左右摆）
            c.save();
            c.rotate((float) Math.sin(time * 5) * 12 - vx * 0.02f, 0, -56);
            paint.setColor(Color.rgb(104, 159, 56));
            c.drawRect(-1.5f, -68, 1.5f, -56, paint);
            paint.setColor(Color.rgb(139, 195, 74));
            path.reset();
            path.moveTo(0, -66);
            path.quadTo(10, -82, 22, -76);
            path.quadTo(14, -62, 0, -66);
            path.close();
            c.drawPath(path, paint);
            c.restore();
            // 眼睛
            float eye = blinkT < 0 ? 0.15f : 1;
            for (int i = -1; i <= 1; i += 2) {
                float ex = f * 7 + i * 10;
                paint.setColor(Color.WHITE);
                rect.set(ex - 7, -48 - 8 * eye, ex + 7, -48 + 8 * eye);
                c.drawOval(rect, paint);
                if (eye > 0.5f) {
                    paint.setColor(Color.rgb(38, 50, 56));
                    c.drawCircle(ex + f * 2, -47, 4.5f, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex + f * 3.5f, -49, 1.6f, paint);
                }
            }
            paint.setColor(Color.argb(150, 255, 138, 128));   // 腮红
            c.drawCircle(f * 7 - 17, -38, 4.5f, paint);
            c.drawCircle(f * 7 + 17, -38, 4.5f, paint);
            paint.setColor(Color.rgb(38, 50, 56));   // 嘴
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f);
            rect.set(f * 7 - 5, -42, f * 7 + 5, -34);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        // ------------------------------------------------------------ HUD 和卡片

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {   // 固定宽度：文字靠左，位数变化时不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void heart(Canvas c, float cx, float cy, float r, boolean full) {
            paint.setColor(full ? Color.rgb(239, 83, 80) : Color.argb(110, 255, 255, 255));
            c.drawCircle(cx - r * 0.5f, cy - r * 0.2f, r * 0.55f, paint);
            c.drawCircle(cx + r * 0.5f, cy - r * 0.2f, r * 0.55f, paint);
            path.reset();
            path.moveTo(cx - r * 1.02f, cy);
            path.lineTo(cx, cy + r * 1.05f);
            path.lineTo(cx + r * 1.02f, cy);
            path.lineTo(cx, cy - r * 0.2f);
            path.close();
            c.drawPath(path, paint);
        }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f, gapw = size * 0.6f;
            String a = "第 " + (level + 1) + " 关", b = "得分 " + Math.round(shownScore), d = "● " + coins + "/" + coinTotal;
            float wa = Math.max(pw("第 8 关", size), pw(a, size));
            float wb = Math.max(pw("得分 88888", size), pw(b, size));
            float wd = Math.max(pw("● 888/888", size), pw(d, size));
            pill(c, left + wa / 2, cy, a, size, Color.rgb(178, 255, 89), 1, wa);
            pill(c, left + wa + gapw + wb / 2, cy, b, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wb);
            pill(c, left + wa + wb + gapw * 2 + wd / 2, cy, d, size, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(coinPulse * Math.PI), wd);
            // 心：固定宽度的胶囊里画心形
            float hr = size * 0.42f, step = size * 1.15f, wh = maxLives * step + size * 0.9f, ph = size * 1.7f;
            float hcx = right - wh / 2, k = 1 + 0.08f * (float) Math.sin(heartPulse * Math.PI);
            c.save();
            c.scale(k, k, hcx, cy);
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(hcx - wh / 2, cy - ph / 2, hcx + wh / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            for (int i = 0; i < maxLives; i++) heart(c, right - wh + size * 0.45f + step * (i + 0.5f), cy - hr * 0.1f, hr, i < lives);
            c.restore();
            if (baby) {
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
            float cw = w * 0.54f, ch = h * 0.6f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 27, 58, 66));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, hint;
            int tc = Color.rgb(178, 255, 89);
            int starsShown = -1;
            if (state == TITLE) {
                title = "跳跳冒险";
                sub = "◀  第 " + (level + 1) + " 关 · " + NAMES[level] + "  ▶";
                l1 = "◀ ▶ 跑 · OK 跳（按久一点跳更高）· 踩小豆虫";
                starsShown = starsOf(level);
                hint = "按 OK 键出发";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "第 " + (level + 1) + " 关 · 金币 " + coins + "/" + coinTotal;
                l1 = "◀ 重玩这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == OVER) {
                title = "差一点点！"; tc = Color.WHITE; sub = "第 " + (level + 1) + " 关 · " + NAMES[level];
                l1 = "拿到 " + coins + " 个金币 · 踩了 " + stomps + " 只小豆虫"; hint = "真棒，按 OK 再来一次吧！";
            } else {
                boolean last = level + 1 >= LEVELS;
                title = last ? "全部通关啦！" : "过关啦！"; tc = Color.rgb(255, 213, 79);
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "金币 " + coins + "/" + coinTotal + " · 踩了 " + stomps + " 只小豆虫";
                starsShown = earnedStars;
                hint = last ? "太厉害了！按 OK 回到开始" : "按 OK 去下一关";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.18f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.045f);
            c.drawText(sub, cx, y + ch * 0.32f, text);
            if (starsShown >= 0) {   // 三颗星：依次弹出来
                for (int i = 0; i < 3; i++) {
                    float local = state == WIN ? clamp01((starAnim() - i * 0.25f) / 0.35f) : 1;
                    float k = i < starsShown ? easeOutBack(local) : 1;
                    text.setTextSize(h * 0.07f * Math.max(0.01f, k));
                    text.setColor(i < starsShown ? Color.rgb(255, 213, 79) : Color.argb(70, 255, 255, 255));
                    c.drawText("★", cx + (i - 1) * h * 0.09f, y + ch * 0.47f, text);
                }
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * (starsShown >= 0 ? 0.58f : 0.5f), text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.7f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
        }

        private float starAnim() { return Math.max(0, winT - 0.9f) / 0.9f; }
    }
}
