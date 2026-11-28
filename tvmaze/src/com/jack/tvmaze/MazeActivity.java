package com.jack.tvmaze;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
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
 * 迷宫吃豆豆：方向键控制小仓鼠「团团」在迷宫里走，吃光所有豆豆就过关。
 * 方向键可以提前按：走到路口会自动拐过去。小云朵会追你，吃到闪闪的星星糖以后，
 * 小云朵会变成灰灰的小雨云逃跑，这时碰到它们就能抓住（变成星星，再飘回家）。
 * 四张原创迷宫、8 关，越往后小云朵越多越快。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：小云朵更少更慢，5 条命，星星糖时间更长，最高分单独记。
 */
public class MazeActivity extends Activity {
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
        private static final int COLS = 21, ROWS = 15, MAX_LEVEL = 8;
        private static final float T = 52, MX = (W - COLS * T) / 2, MY = 108;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final int C_HOME = 0, C_LEAVE = 1, C_ROAM = 2, C_RETURN = 3;
        private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
        private static final int START_X = 10, START_Y = 13, EXIT_X = 10, EXIT_Y = 5, FRUIT_X = 10, FRUIT_Y = 9;
        private static final String[] FRUITS = {"🍒", "🍓", "🍊", "🍎", "🍇", "🍉", "🍑", "🍌"};
        private static final String[] MAP_NAMES = {"花园小路", "糖果城堡", "星星隧道", "彩虹迷宫"};
        // 四张原创迷宫：# 墙，. 豆豆，o 星星糖，- 小云朵的家门，H 小云朵的家，F 水果出现的地方，空格 没有豆豆的路
        private static final String[][] MAPS = {
                {"#####################", "#o...#.........#...o#", "#.##.#.###.###.#.##.#", "#...................#", "#.##.###.###.###.##.#", "#....#.........#....#", "###.#.. ##-## ..#.###", "   .#.# #HHH# #.#.   ", "###.#.. ##### ..#.###", "#...#.....F.....#...#", "#.#...##.#.#.##...#.#", "#o#.#....#.#....#.#o#", "#...#.##.#.#.##.#...#", "#...................#", "#####################"},
                {"#####################", "#....#o.......o#....#", "#.##.#.###.###.#.##.#", "#.#...............#.#", "#.#.##.#.###.#.##.#.#", "#o.....#.....#.....o#", "##.###. ##-## .###.##", "##.#... #HHH# ...#.##", "##.#.#. ##### .#.#.##", "#....#....F....#....#", "#.##.#.#.###.#.#.##.#", "#.#..#.#.....#.#..#.#", "#.#.##.###.###.##.#.#", "#o.................o#", "#####################"},
                {"#####################", "#.........#.........#", "#.#.###.#.#.#.###.#.#", "#o#.....#...#.....#o#", "#.#.#.#.##.##.#.#.#.#", "#...#.#.......#.#...#", "#.###.# ##-## #.###.#", "  ....# #HHH# #....  ", "#.###.# ##### #.###.#", "#.....#...F...#.....#", "##.#.###.#.#.###.#.##", "#..#o..#.....#..o#..#", "#.##.#.#.#.#.#.#.##.#", "#....#.........#....#", "#####################"},
                {"#####################", "#o........#........o#", "#.##.####.#.####.##.#", "#.#.......#.......#.#", "#...##.#.###.#.##...#", "#.#..#.#.....#.#..#.#", "#.##.#. ##-## .#.##.#", "  ...#. #HHH# .#...  ", "#.#.##. ##### .##.#.#", "#...#.....F.....#...#", "#.#.#.###.#.###.#.#.#", "#o#.......#.......#o#", "#.#.##.##.#.##.##.#.#", "#...................#", "#####################"},
        };
        private static final int[] WALL_A = {Color.rgb(129, 199, 132), Color.rgb(244, 143, 177), Color.rgb(144, 202, 249), Color.rgb(206, 147, 216)};
        private static final int[] WALL_B = {Color.rgb(200, 230, 201), Color.rgb(252, 228, 236), Color.rgb(227, 242, 253), Color.rgb(243, 229, 245)};
        private static final int[] CLOUD = {Color.rgb(255, 138, 170), Color.rgb(77, 208, 170), Color.rgb(179, 136, 255), Color.rgb(255, 171, 64)};
        private static final String[] CLOUD_NAMES = {"粉粉", "薄荷", "紫紫", "橙橙"};
        private static final int[] HOME_X = {10, 9, 11, 10};
        private static final int[][] CORNERS = {{19, 1}, {1, 1}, {19, 13}, {1, 13}};

        static final class Chaser {
            int type, tx, ty, dir = 0, state;
            float prog, homeX, homeY, fx, fy, fromX, fromY, moveT, moveDur, wait, fright, bob;
        }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final char[][] grid = new char[ROWS][COLS];
        private final Chaser[] chasers = new Chaser[4];
        private int nChasers;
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
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, allDone, dotFlip;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String keySuffix = baby ? "_baby" : "";
        private final int maxLives = baby ? 5 : 3;

        private int state = TITLE, score, best, level = 1, pickLevel = 1, unlocked, lives, dotsLeft, dotsTotal, chain, caughtCount;
        private float time, cardT, scorePulse, heartPulse, levelPulse, shownScore, readyT, dyingT, modeT, powerT;
        private boolean dying;
        // 团团（玩家）
        private int ptx, pty, pdir = -1, want = -1, lastFace = 3;
        private float pprog, pspeed, chomp, faceTilt, walkPhase, spawnT;
        // 水果
        private boolean fruitOn, fruit1, fruit2;
        private float fruitT, fruitAge;
        private Shader bg;
        private int shaderH = -1;
        private Bitmap wallBmp;
        private int wallMap = -1;
        private float wallS = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("maze", Context.MODE_PRIVATE);
            best = prefs.getInt("best" + keySuffix, 0);
            unlocked = Math.max(1, Math.min(MAX_LEVEL, prefs.getInt("unlocked" + keySuffix, 1)));
            pickLevel = unlocked;
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 4; i++) { chasers[i] = new Chaser(); chasers[i].type = i; }
            loadMap(0);
            placeActors();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 难度

        private int mapIndex() { return (level - 1) % MAPS.length; }
        private float playerSpeed() { return baby ? 4.0f : 4.6f + 0.12f * (level - 1); }
        private float chaserSpeed() { return playerSpeed() * (baby ? 0.55f : Math.min(0.95f, 0.78f + 0.025f * (level - 1))); }
        private float powerTime() { return baby ? 10f : Math.max(3.5f, 7.5f - 0.5f * (level - 1)); }
        private int chaserCount() { return baby ? (level <= 2 ? 1 : 2) : (level == 1 ? 2 : level == 2 ? 3 : 4); }

        // ------------------------------------------------------------ 流程

        private void loadMap(int m) {
            String[] rows = MAPS[m];
            dotsTotal = 0;
            for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) {
                char ch = rows[y].charAt(x);
                if (x == START_X && y == START_Y) ch = ' ';
                grid[y][x] = ch;
                if (ch == '.' || ch == 'o') dotsTotal++;
            }
            dotsLeft = dotsTotal;
        }

        private void placeActors() {
            ptx = START_X; pty = START_Y; pdir = -1; want = -1; pprog = 0; pspeed = 0; lastFace = 3; spawnT = 0;
            nChasers = chaserCount();
            for (int i = 0; i < 4; i++) {
                Chaser c = chasers[i];
                c.state = C_HOME; c.fright = 0; c.prog = 0; c.dir = 0;
                c.homeX = HOME_X[i]; c.homeY = 7;
                c.fx = c.homeX; c.fy = c.homeY;
                c.bob = i * 1.3f;
                c.wait = baby ? 2.5f + i * 6f : 1.2f + i * 4f;   // 一只一只出门
            }
            // 第一只直接从门口出发
            chasers[0].state = C_ROAM; chasers[0].tx = EXIT_X; chasers[0].ty = EXIT_Y; chasers[0].dir = 3;
            chasers[0].fx = EXIT_X; chasers[0].fy = EXIT_Y;
            powerT = 0; modeT = 0; dying = false;
            readyT = 1.6f;
        }

        private void startLevel(int lv, boolean fresh) {
            level = lv;
            if (fresh) { score = 0; shownScore = 0; lives = maxLives; newRecord = false; }
            loadMap(mapIndex());
            placeActors();
            fruitOn = false; fruit1 = false; fruit2 = false;
            bits.clear(); pops.clear();
            allDone = false;
            state = PLAY;
            levelPulse = 1;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            pop(W / 2, MY + (EXIT_Y + 2) * T, "第 " + level + " 关", Color.WHITE, 64);
        }

        private void levelClear() {
            state = CLEAR;
            cardT = -0.5f;
            if (level < MAX_LEVEL) {
                if (level + 1 > unlocked) { unlocked = level + 1; prefs.edit().putInt("unlocked" + keySuffix, unlocked).apply(); }
            } else allDone = true;
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
            for (int i = 0; i < 5; i++) sparks(MX + random.nextFloat() * COLS * T, MY + random.nextFloat() * ROWS * T, 10, CLOUD[i % 4]);
        }

        private void gameOver() {
            state = OVER;
            cardT = -0.2f;
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        private void saveBest() {
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt("best" + keySuffix, best).apply(); }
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
            if (state == OVER || state == CLEAR) { state = TITLE; cardT = 0; pickLevel = Math.min(unlocked, Math.max(1, level)); previewMap(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                int d = -1;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: d = 0; break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: d = 1; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: d = 2; break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: d = 3; break;
                }
                if (d >= 0) { want = d; return true; }   // 记住想走的方向，到路口自动拐
                return isOk(k);
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startLevel(pickLevel, true);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.3f) {
                    if (allDone) { state = TITLE; cardT = 0; pickLevel = unlocked; previewMap(); }
                    else startLevel(level + 1, false);
                } else if (state == OVER && cardT > 0.3f) startLevel(level, true);
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == PAUSE) startLevel(level, false);
                    else if (state == TITLE && pickLevel > 1) { pickLevel--; levelPulse = 1; sound(Sfx.MOVE); previewMap(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && pickLevel < unlocked) { pickLevel++; levelPulse = 1; sound(Sfx.MOVE); previewMap(); }
                    return true;
            }
            return false;
        }

        private void previewMap() { level = pickLevel; loadMap(mapIndex()); placeActors(); }

        // ------------------------------------------------------------ 地图

        private boolean open(int x, int y, boolean ghost) {
            if (y < 0 || y >= ROWS) return false;
            x = ((x % COLS) + COLS) % COLS;
            char ch = grid[y][x];
            return ch != '#' && ch != '-' && ch != 'H';
        }

        private boolean canGo(int x, int y, int d) { return d >= 0 && open(x + DX[d], y + DY[d], false); }

        private static int wrapX(int x) { return ((x % COLS) + COLS) % COLS; }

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
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; b.vx *= 1 - dt * 1.5f; if (b.life <= 0) it.remove();
            }
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 3);
            levelPulse = Math.max(0, levelPulse - dt * 3);
            chomp = Math.max(0, chomp - dt * 6);
            cardT = Math.min(1, cardT + dt / 0.4f);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            for (int i = 0; i < 4; i++) chasers[i].bob += dt;
            if (state != PLAY) return;

            if (readyT > 0) { readyT -= dt; spawnT += dt; return; }
            spawnT += dt;
            if (dying) {
                dyingT += dt;
                if (dyingT >= 1.5f) {
                    dying = false;
                    lives--; heartPulse = 1;
                    if (lives <= 0) { lives = 0; gameOver(); return; }
                    placeActors();
                    pop(W / 2, MY + (EXIT_Y + 2) * T, "再来一次，加油！", Color.WHITE, 50);
                }
                return;
            }
            modeT += dt;
            if (powerT > 0) {
                powerT -= dt;
                if (powerT <= 0) { powerT = 0; for (int i = 0; i < nChasers; i++) chasers[i].fright = 0; }
            }
            movePlayer(dt);
            if (state != PLAY) return;
            for (int i = 0; i < nChasers; i++) updateChaser(chasers[i], dt);
            if (fruitOn) {
                fruitT -= dt; fruitAge += dt;
                if (fruitT <= 0) fruitOn = false;
                else if (pdist(FRUIT_X, FRUIT_Y) < 0.6f) {
                    fruitOn = false;
                    int pts = 100 * level;
                    score += pts; scorePulse = 1;
                    float fx = MX + (FRUIT_X + 0.5f) * T, fy = MY + (FRUIT_Y + 0.5f) * T;
                    pop(fx, fy - 30, "+" + pts, Color.rgb(255, 213, 79), 48);
                    sparks(fx, fy, 14, Color.rgb(255, 138, 128));
                    sound(Sfx.FRUIT);
                }
            }
            collide();
        }

        private float px() { return ptx + (pdir >= 0 ? DX[pdir] * pprog : 0); }
        private float py() { return pty + (pdir >= 0 ? DY[pdir] * pprog : 0); }

        private float pdist(float x, float y) {
            float dx = Math.abs(px() - x), dy = Math.abs(py() - y);
            if (dx > COLS / 2f) dx = COLS - dx;
            return (float) Math.sqrt(dx * dx + dy * dy);
        }

        private void movePlayer(float dt) {
            float target = playerSpeed();
            if (pdir < 0) pspeed = target * 0.35f;
            pspeed += (target - pspeed) * Math.min(1, dt * 7);   // 起步有一点加速
            float d = pspeed * dt;
            // 中途掉头：马上反向
            if (pdir >= 0 && want == (pdir + 2) % 4 && pprog > 0) {
                ptx = wrapX(ptx + DX[pdir]); pty += DY[pdir];
                pdir = want; pprog = 1 - pprog;
            }
            int guard = 0;
            while (d > 0 && guard++ < 4) {
                if (pprog == 0) {
                    if (want >= 0 && want != pdir && canGo(ptx, pty, want)) pdir = want;
                    if (pdir < 0 || !canGo(ptx, pty, pdir)) { pdir = -1; break; }
                }
                float step = Math.min(d, 1 - pprog);
                pprog += step; d -= step;
                walkPhase += step * (float) Math.PI;
                if (pprog >= 1 - 1e-4f) {
                    ptx = wrapX(ptx + DX[pdir]); pty += DY[pdir]; pprog = 0;
                    enterTile();
                    if (state != PLAY) return;
                }
            }
            if (pdir >= 0) lastFace = pdir;
            float tilt = lastFace == 1 ? 8 : lastFace == 3 ? -8 : 0;
            if (pdir < 0) tilt = 0;
            faceTilt += (tilt - faceTilt) * Math.min(1, dt * 10);
        }

        private void enterTile() {
            char ch = grid[pty][ptx];
            if (ch == '.' || ch == 'o') {
                grid[pty][ptx] = ' ';
                dotsLeft--;
                chomp = 1;
                float x = MX + (ptx + 0.5f) * T, y = MY + (pty + 0.5f) * T;
                if (ch == '.') {
                    score += 10;
                    dotFlip = !dotFlip;
                    sound(dotFlip ? Sfx.DOT : Sfx.DOT2);
                } else {
                    score += 50;
                    powerUp();
                    sparks(x, y, 16, Color.rgb(255, 235, 59));
                }
                scorePulse = 1;
                int eaten = dotsTotal - dotsLeft;
                if (!fruit1 && eaten >= dotsTotal * 0.3f) { fruit1 = true; spawnFruit(); }
                if (!fruit2 && eaten >= dotsTotal * 0.7f) { fruit2 = true; spawnFruit(); }
                if (dotsLeft <= 0) levelClear();
            }
        }

        private void spawnFruit() { fruitOn = true; fruitT = baby ? 14 : 9; fruitAge = 0; }

        private void powerUp() {
            powerT = powerTime();
            chain = 0;
            sound(Sfx.POWER);
            pop(MX + (ptx + 0.5f) * T, MY + (pty + 0.5f) * T - 40, "星星糖！", Color.rgb(255, 235, 59), 46);
            for (int i = 0; i < nChasers; i++) {
                Chaser c = chasers[i];
                if (c.state != C_ROAM) continue;
                c.fright = 1;
                if (c.prog > 0) { c.tx = wrapX(c.tx + DX[c.dir]); c.ty += DY[c.dir]; c.prog = 1 - c.prog; }
                c.dir = (c.dir + 2) % 4;   // 吓一跳，掉头跑
            }
        }

        private void updateChaser(Chaser c, float dt) {
            switch (c.state) {
                case C_HOME:
                    c.fx = c.homeX; c.fy = c.homeY;
                    c.wait -= dt;
                    if (c.wait <= 0) {
                        c.state = C_LEAVE; c.fromX = c.homeX; c.fromY = c.homeY; c.moveT = 0; c.moveDur = 0.8f;
                    }
                    break;
                case C_LEAVE: {
                    c.moveT += dt;
                    float t = easeInOutCubic(Math.min(1, c.moveT / c.moveDur));
                    c.fx = c.fromX + (EXIT_X - c.fromX) * t;
                    c.fy = c.fromY + (EXIT_Y - c.fromY) * t;
                    if (c.moveT >= c.moveDur) {
                        c.state = C_ROAM; c.tx = EXIT_X; c.ty = EXIT_Y; c.prog = 0;
                        c.dir = random.nextBoolean() ? 1 : 3; c.fright = 0;
                    }
                    break;
                }
                case C_RETURN: {   // 被抓住后变成一小朵云，慢慢飘回家
                    c.moveT += dt;
                    float t = easeInOutCubic(Math.min(1, c.moveT / c.moveDur));
                    c.fx = c.fromX + (c.homeX - c.fromX) * t;
                    c.fy = c.fromY + (c.homeY - c.fromY) * t;
                    if (c.moveT >= c.moveDur) {
                        c.state = C_HOME; c.wait = baby ? 3f : 1.5f; c.fright = 0;
                        sound(Sfx.HOME);
                    }
                    break;
                }
                default: {
                    float sp = chaserSpeed() * (c.fright > 0 ? 0.55f : 1f);
                    if (c.ty == 7 && (c.tx <= 2 || c.tx >= COLS - 3)) sp *= 0.6f;   // 隧道里慢一点
                    float d = sp * dt;
                    int guard = 0;
                    while (d > 0 && guard++ < 4) {
                        if (c.prog == 0) c.dir = chooseDir(c);
                        float step = Math.min(d, 1 - c.prog);
                        c.prog += step; d -= step;
                        if (c.prog >= 1 - 1e-4f) { c.tx = wrapX(c.tx + DX[c.dir]); c.ty += DY[c.dir]; c.prog = 0; }
                    }
                    c.fx = c.tx + DX[c.dir] * c.prog;
                    c.fy = c.ty + DY[c.dir] * c.prog;
                }
            }
        }

        private int chooseDir(Chaser c) {
            int back = (c.dir + 2) % 4, n = 0;
            int[] opts = optBuf;
            for (int d = 0; d < 4; d++) if (d != back && canGo(c.tx, c.ty, d)) opts[n++] = d;
            if (n == 0) return back;
            if (n == 1) return opts[0];
            if (c.fright > 0) return opts[random.nextInt(n)];
            int tx, ty;
            boolean scatter = modeT % 26 < 6;
            int[] corner = CORNERS[c.type];
            int pfx = ptx, pfy = pty, face = pdir >= 0 ? pdir : lastFace;
            switch (c.type) {
                case 0: tx = pfx; ty = pfy; break;                                     // 粉粉：直接追
                case 1: tx = pfx + DX[face] * 3; ty = pfy + DY[face] * 3; break;      // 薄荷：抄到前面堵你
                case 2:                                                               // 紫紫：东逛逛西逛逛
                    if (random.nextFloat() < 0.65f) return opts[random.nextInt(n)];
                    tx = pfx; ty = pfy; break;
                default: {                                                            // 橙橙：离得远就追，离近了就害羞跑开
                    int ddx = c.tx - pfx, ddy = c.ty - pfy;
                    if (ddx * ddx + ddy * ddy > 36) { tx = pfx; ty = pfy; } else { tx = corner[0]; ty = corner[1]; }
                }
            }
            if (scatter) { tx = corner[0]; ty = corner[1]; }
            int bestD = opts[0], bestV = Integer.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                int d = opts[i];
                int nx = c.tx + DX[d], ny = c.ty + DY[d];
                int v = (nx - tx) * (nx - tx) + (ny - ty) * (ny - ty);
                if (v < bestV) { bestV = v; bestD = d; }
            }
            return bestD;
        }

        private final int[] optBuf = new int[4];

        private void collide() {
            float pxv = px(), pyv = py();
            for (int i = 0; i < nChasers; i++) {
                Chaser c = chasers[i];
                if (c.state != C_ROAM) continue;
                float dx = Math.abs(pxv - c.fx), dy = Math.abs(pyv - c.fy);
                if (dx > COLS / 2f) dx = COLS - dx;
                if (dx * dx + dy * dy > 0.62f * 0.62f) continue;
                float x = MX + (c.fx + 0.5f) * T, y = MY + (c.fy + 0.5f) * T;
                if (c.fright > 0) {
                    int pts = 200 << Math.min(3, chain);
                    chain++; caughtCount++;
                    score += pts; scorePulse = 1;
                    pop(x, y - 30, "+" + pts, Color.rgb(129, 212, 250), 50);
                    pop(x, y - 80, "抓到啦！", Color.WHITE, 38);
                    sparks(x, y, 18, CLOUD[c.type]);
                    sparks(x, y, 8, Color.rgb(255, 235, 59));
                    sound(Sfx.CATCH);
                    c.state = C_RETURN; c.fromX = c.fx; c.fromY = c.fy; c.moveT = 0;
                    float dist = (float) Math.hypot(c.homeX - c.fx, c.homeY - c.fy);
                    c.moveDur = 0.6f + dist / 7f;
                } else {
                    dying = true; dyingT = 0;
                    sound(Sfx.OUCH);
                    sparks(MX + (pxv + 0.5f) * T, MY + (pyv + 0.5f) * T, 10, Color.rgb(255, 235, 59));
                    return;
                }
            }
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 350;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 150;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 2 == 0;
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
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(63, 55, 120), Color.rgb(40, 70, 120), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景里慢慢闪的小星星
            for (int i = 0; i < 40; i++) {
                float sx = (i * 397 % 1600), sy = (i * 211 % 900);
                float a = 0.35f + 0.35f * (float) Math.sin(time * 1.5f + i);
                paint.setColor(Color.argb((int) (a * 160), 255, 255, 255));
                c.drawCircle(X(sx), Y(sy), (1.5f + i % 3) * s, paint);
            }
            drawWalls(c);
            drawDots(c);
            c.save();
            c.clipRect(X(MX), Y(MY), X(MX + COLS * T), Y(MY + ROWS * T));
            if (fruitOn) drawFruit(c);
            for (int i = 0; i < nChasers; i++) drawChaserWrapped(c, chasers[i]);
            if (state != TITLE) drawPlayerWrapped(c);
            c.restore();
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(26 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 9 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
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
            if (state == PLAY && readyT > 0 && !dying) drawReady(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        /** 墙画一次存进 Bitmap，之后每帧直接贴图，老电视也不卡。 */
        private void drawWalls(Canvas c) {
            int m = mapIndex();
            int bw = Math.max(1, Math.round(COLS * T * s)), bh = Math.max(1, Math.round(ROWS * T * s));
            if (wallBmp == null || wallMap != m || wallS != s) {
                if (wallBmp == null || wallBmp.getWidth() != bw || wallBmp.getHeight() != bh) {
                    if (wallBmp != null) wallBmp.recycle();
                    wallBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                }
                wallBmp.eraseColor(Color.TRANSPARENT);
                Canvas bc = new Canvas(wallBmp);
                bc.scale(s, s);
                String[] rows = MAPS[m];
                for (int pass = 0; pass < 2; pass++) {
                    float in = pass == 0 ? 5 : 12;
                    paint.setColor(pass == 0 ? WALL_A[m] : WALL_B[m]);
                    for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) {
                        if (rows[y].charAt(x) != '#') continue;
                        float l = x * T, t = y * T;
                        rect.set(l + in, t + in, l + T - in, t + T - in);
                        bc.drawRoundRect(rect, 12, 12, paint);
                        boolean r = x + 1 < COLS && rows[y].charAt(x + 1) == '#', d = y + 1 < ROWS && rows[y + 1].charAt(x) == '#';
                        if (r) bc.drawRect(l + T / 2, t + in, l + T + T / 2, t + T - in, paint);
                        if (d) bc.drawRect(l + in, t + T / 2, l + T - in, t + T + T / 2, paint);
                        if (r && d && rows[y + 1].charAt(x + 1) == '#') bc.drawRect(l + T / 2, t + T / 2, l + T + T / 2, t + T + T / 2, paint);
                    }
                }
                // 小云朵的家
                paint.setColor(Color.argb(60, 255, 255, 255));
                rect.set(9 * T - 2, 7 * T + 6, 12 * T + 2, 8 * T - 6);
                bc.drawRoundRect(rect, 16, 16, paint);
                wallMap = m; wallS = s;
            }
            c.drawBitmap(wallBmp, X(MX), Y(MY), null);
            // 家门：粉色小栅栏，有小云朵进出时轻轻打开
            paint.setColor(Color.rgb(255, 205, 210));
            rect.set(X(MX + 10 * T + 4), Y(MY + 6 * T + T / 2 - 5), X(MX + 11 * T - 4), Y(MY + 6 * T + T / 2 + 5));
            c.drawRoundRect(rect, 5 * s, 5 * s, paint);
        }

        private void drawDots(Canvas c) {
            for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) {
                char ch = grid[y][x];
                float cx = MX + (x + 0.5f) * T, cy = MY + (y + 0.5f) * T;
                if (ch == '.') {
                    paint.setColor(Color.rgb(255, 241, 118));
                    c.drawCircle(X(cx), Y(cy), 6 * s, paint);
                    paint.setColor(Color.argb(170, 255, 255, 255));
                    c.drawCircle(X(cx - 2), Y(cy - 2), 2.2f * s, paint);
                } else if (ch == 'o') {
                    float k = 1 + 0.12f * (float) Math.sin(time * 5 + x);
                    paint.setColor(Color.argb(70, 255, 235, 59));
                    c.drawCircle(X(cx), Y(cy), 22 * k * s, paint);
                    star(c, X(cx), Y(cy), 17 * k * s, 7.5f * k * s, time * 40 + x * 20, Color.rgb(255, 213, 79));
                    star(c, X(cx), Y(cy), 9 * k * s, 4 * k * s, time * 40 + x * 20, Color.rgb(255, 249, 196));
                }
            }
        }

        private void star(Canvas c, float cx, float cy, float ro, float ri, float rotDeg, int color) {
            path.reset();
            for (int i = 0; i < 10; i++) {
                double a = Math.toRadians(rotDeg) - Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? ro : ri;
                float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            paint.setColor(color);
            c.drawPath(path, paint);
        }

        private void drawFruit(Canvas c) {
            float k = easeOutBack(Math.min(1, fruitAge / 0.4f));
            if (fruitT < 2) k *= 0.85f + 0.15f * (float) Math.sin(time * 18);   // 快消失了：一闪一闪
            float cx = MX + (FRUIT_X + 0.5f) * T, cy = MY + (FRUIT_Y + 0.5f) * T + (float) Math.sin(time * 4) * 4;
            text.setTextSize(44 * s * k);
            text.setColor(Color.WHITE);
            c.drawText(FRUITS[(level - 1) % FRUITS.length], X(cx), Y(cy) + 15 * s * k, text);
        }

        private void drawPlayerWrapped(Canvas c) {
            float gx = px();
            drawPlayer(c, gx, py());
            if (gx < 0.5f) drawPlayer(c, gx + COLS, py());
            else if (gx > COLS - 1.5f) drawPlayer(c, gx - COLS, py());
        }

        private void drawChaserWrapped(Canvas c, Chaser ch) {
            drawChaser(c, ch, ch.fx, ch.fy);
            if (ch.state == C_ROAM) {
                if (ch.fx < 0.5f) drawChaser(c, ch, ch.fx + COLS, ch.fy);
                else if (ch.fx > COLS - 1.5f) drawChaser(c, ch, ch.fx - COLS, ch.fy);
            }
        }

        /** 团团：圆滚滚的小仓鼠，吃豆豆时鼓腮帮子。 */
        private void drawPlayer(Canvas c, float gx, float gy) {
            float cx = MX + (gx + 0.5f) * T, cy = MY + (gy + 0.5f) * T;
            float hop = pdir >= 0 && !dying ? -Math.abs((float) Math.sin(walkPhase)) * 4 : 0;
            float k = 1, rot = faceTilt;
            if (dying) {   // 被小云朵碰到：转圈圈，晕乎乎地变小
                float t = Math.min(1, dyingT / 1.2f);
                rot = 720 * easeInCubic(t);
                k = 1 - 0.85f * easeInCubic(t);
            } else if (state == PLAY && readyT > 0 && spawnT < 0.5f) k = easeOutBack(Math.min(1, spawnT / 0.5f));
            float sq = chomp * 0.12f;
            c.save();
            c.translate(X(cx), Y(cy + hop));
            c.rotate(rot);
            c.scale(s * k * (1 + sq), s * k * (1 - sq * 0.6f));
            float r = 21;
            int fur = Color.rgb(255, 183, 77), light = Color.rgb(255, 236, 179);
            // 耳朵
            paint.setColor(fur);
            c.drawCircle(-14, -17, 8, paint);
            c.drawCircle(14, -17, 8, paint);
            paint.setColor(Color.rgb(255, 171, 145));
            c.drawCircle(-14, -17, 4, paint);
            c.drawCircle(14, -17, 4, paint);
            paint.setColor(fur);
            c.drawCircle(0, 0, r, paint);
            paint.setColor(light);
            rect.set(-14, -2, 14, 20);
            c.drawOval(rect, paint);
            // 眼睛看着前进方向
            int face = lastFace;
            float ex = face == 1 ? 4 : face == 3 ? -4 : 0, ey = face == 0 ? -3 : face == 2 ? 2 : 0;
            if (dying) {
                paint.setColor(Color.rgb(62, 39, 35));
                paint.setStrokeWidth(2.5f);
                for (int sd = -1; sd <= 1; sd += 2) {
                    float x0 = sd * 8;
                    c.drawLine(x0 - 4, -8, x0 + 4, 0, paint);
                    c.drawLine(x0 + 4, -8, x0 - 4, 0, paint);
                }
            } else {
                paint.setColor(Color.rgb(62, 39, 35));
                c.drawCircle(-8 + ex, -5 + ey, 4, paint);
                c.drawCircle(8 + ex, -5 + ey, 4, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(-6.5f + ex, -6.5f + ey, 1.5f, paint);
                c.drawCircle(9.5f + ex, -6.5f + ey, 1.5f, paint);
            }
            // 腮帮子：吃东西时鼓起来
            float cheek = 5 + chomp * 3;
            paint.setColor(Color.argb(200, 255, 138, 128));
            c.drawCircle(-14 + ex * 0.5f, 5, cheek, paint);
            c.drawCircle(14 + ex * 0.5f, 5, cheek, paint);
            // 小嘴巴
            paint.setColor(Color.rgb(121, 85, 72));
            float mo = 1.5f + chomp * 3.5f;
            rect.set(-3 + ex * 0.6f, 5 - mo / 2 + 2, 3 + ex * 0.6f, 5 + mo / 2 + 2);
            c.drawOval(rect, paint);
            c.restore();
            if (dying && dyingT > 0.3f) {
                for (int i = 0; i < 3; i++) {
                    double a = time * 7 + i * Math.PI * 2 / 3;
                    text.setTextSize(20 * s);
                    text.setColor(Color.rgb(255, 235, 59));
                    c.drawText("★", X(cx + (float) Math.cos(a) * 26), Y(cy - 26 + (float) Math.sin(a) * 8), text);
                }
            }
        }

        /** 小云朵：圆鼓鼓的彩色云，有眼睛和小腮红。害怕时变成灰蓝色的小雨云。 */
        private void drawChaser(Canvas c, Chaser ch, float gx, float gy) {
            float cx = MX + (gx + 0.5f) * T, cy = MY + (gy + 0.5f) * T;
            boolean home = ch.state == C_HOME;
            if (home) cy += (float) Math.sin(ch.bob * 4) * 5;
            float bob = (float) Math.sin(ch.bob * 6) * 2;
            int col = CLOUD[ch.type];
            float k = 1, alpha = 1;
            boolean scared = ch.fright > 0 && ch.state == C_ROAM;
            if (ch.state == C_RETURN) { k = 0.55f; alpha = 0.6f; }
            if (scared) {
                col = Color.rgb(144, 164, 196);
                if (powerT < 2 && ((int) (powerT * 6)) % 2 == 0) col = Color.rgb(236, 239, 241);
            }
            c.save();
            c.translate(X(cx), Y(cy + bob));
            float wob = scared ? (float) Math.sin(time * 20) * 0.04f : 0;
            c.scale(s * k * (1 + wob), s * k * (1 - wob));
            int a = (int) (255 * alpha);
            paint.setColor((col & 0x00FFFFFF) | (a << 24));
            // 云朵身体：几个圆拼起来
            c.drawCircle(-11, -6, 13, paint);
            c.drawCircle(4, -11, 15, paint);
            c.drawCircle(15, -2, 11, paint);
            rect.set(-22, -6, 24, 18);
            c.drawRoundRect(rect, 12, 12, paint);
            // 底下三个小圆鼓包
            for (int i = 0; i < 3; i++) {
                float bx = -14 + i * 14 + (float) Math.sin(time * 8 + i) * 1.5f;
                c.drawCircle(bx, 17, 6, paint);
            }
            paint.setColor(Color.argb((int) (90 * alpha), 255, 255, 255));
            c.drawCircle(-1, -15, 6, paint);
            // 眼睛看着前进方向
            float ex = 0, ey = 0;
            if (ch.state == C_ROAM) { ex = DX[ch.dir] * 3; ey = DY[ch.dir] * 3; }
            if (scared) {
                paint.setColor(Color.argb(a, 255, 255, 255));
                c.drawCircle(-7, -2, 3, paint);
                c.drawCircle(9, -2, 3, paint);
                // 歪歪扭扭的小嘴巴
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.2f);
                path.reset();
                path.moveTo(-9, 8);
                for (int i = 1; i <= 6; i++) path.lineTo(-9 + i * 3.3f, 8 + (i % 2 == 0 ? 0 : -3));
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                // 小雨滴
                paint.setColor(Color.argb(160, 129, 212, 250));
                for (int i = 0; i < 2; i++) {
                    float dy = (time * 40 + i * 13) % 20;
                    c.drawCircle(-8 + i * 16, 24 + dy, 2.5f, paint);
                }
            } else {
                paint.setColor(Color.argb(a, 255, 255, 255));
                rect.set(-13 + ex, -9 + ey, -3 + ex, 3 + ey); c.drawOval(rect, paint);
                rect.set(3 + ex, -9 + ey, 13 + ex, 3 + ey); c.drawOval(rect, paint);
                paint.setColor(Color.argb(a, 55, 71, 79));
                c.drawCircle(-8 + ex * 1.5f, -3 + ey * 1.3f, 3, paint);
                c.drawCircle(8 + ex * 1.5f, -3 + ey * 1.3f, 3, paint);
                paint.setColor(Color.argb((int) (150 * alpha), 255, 255, 255));
                c.drawCircle(-7 + ex * 1.5f, -4.5f + ey * 1.3f, 1.1f, paint);
                c.drawCircle(9 + ex * 1.5f, -4.5f + ey * 1.3f, 1.1f, paint);
                paint.setColor(Color.argb((int) (120 * alpha), 255, 255, 255));
                c.drawCircle(-15, 6, 3.5f, paint);
                c.drawCircle(15, 6, 3.5f, paint);
                paint.setColor(Color.argb(a, 55, 71, 79));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f);
                rect.set(-4, 4, 4, 10);
                c.drawArc(rect, 0, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

        private void drawReady(Canvas c) {
            float t = 1 - readyT / 1.6f;
            String str = readyT > 0.5f ? "预备～" : "出发！";
            float k = easeOutBack(Math.min(1, (readyT > 0.5f ? t : (0.5f - readyT) / 0.5f) * 3));
            float cx = MX + (FRUIT_X + 0.5f) * T, cy = MY + (FRUIT_Y + 0.5f) * T + 14;
            text.setTextSize(46 * s);
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            text.setColor(Color.argb(140, 0, 0, 0));
            c.drawText(str, X(cx) + 3 * s, Y(cy) + 3 * s, text);
            text.setColor(Color.rgb(255, 235, 59));
            c.drawText(str, X(cx), Y(cy), text);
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
            if (pwFixed > 0) {   // 固定宽度：文字靠左，位数变化时不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = 34 * s, cy = Y(52), left = X(40), right = X(W - 40);
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best, lv = "第 " + level + " 关";
            float wa = Math.max(pw("得分 88888", size), pw(a, size)), wb = Math.max(pw("最高 88888", size), pw(b, size));
            float wl = pw("第 8 关", size);
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            pill(c, left + wa + wb + size * 1.2f + wl / 2, cy, lv, size, Color.rgb(178, 255, 89), 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI), wl);
            StringBuilder hs = new StringBuilder();
            StringBuilder full = new StringBuilder();
            for (int i = 0; i < maxLives; i++) { hs.append(i < lives ? "❤" : "♡"); full.append("❤"); }
            String hstr = hs.toString();
            float wh = Math.max(pw(full.toString(), size), pw(hstr, size));
            pill(c, right - wh / 2, cy, hstr, size, Color.rgb(239, 83, 80), 1 + 0.08f * (float) Math.sin(heartPulse * Math.PI), wh);
            // 星星糖剩余时间：右边第二个胶囊，固定宽度
            if (powerT > 0) {
                String ps = "⭐ " + (int) Math.ceil(powerT) + " 秒";
                float wp = Math.max(pw("⭐ 88 秒", size), pw(ps, size));
                pill(c, right - wh - size * 0.6f - wp / 2, cy, ps, size, Color.rgb(255, 235, 59), 1, wp);
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size * 0.8f);
                pill(c, X(MX / 2), Y(MY + 60), bs, size * 0.8f, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 860 * s, ch = 520 * s, cx = w / 2f, cy = h * 0.52f, rad = 36 * s;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 40, 36, 82));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, hint;
            int tc = Color.rgb(255, 213, 79);
            if (state == TITLE) {
                title = "迷宫吃豆豆";
                sub = "◀  第 " + pickLevel + " 关 · " + MAP_NAMES[(pickLevel - 1) % MAPS.length] + "  ▶";
                l1 = "吃光豆豆就过关 · 吃到 ⭐ 能抓小云朵";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "得分 " + score + " · 第 " + level + " 关";
                l1 = "◀ 重新开始这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == CLEAR) {
                title = allDone ? "全部通关！太厉害了！" : "过关啦！"; tc = Color.rgb(178, 255, 89);
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = allDone ? "八张迷宫都走完啦" : "下一关：" + MAP_NAMES[level % MAPS.length];
                hint = allDone ? "按 OK 键回到开始" : "按 OK 键去下一关";
            } else {
                title = "差一点点！"; tc = Color.WHITE;
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "抓到小云朵 " + caughtCount + " 次 · 还剩 " + dotsLeft + " 颗豆豆";
                hint = "真棒！按 OK 再来一次吧";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(76 * s);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.WHITE);
            float subK = state == TITLE ? 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI) : 1;
            text.setTextSize(42 * s * subK);
            c.drawText(sub, cx, y + ch * 0.37f, text);
            if (state == TITLE) drawTitleCast(c, cx, y + ch * 0.53f);
            text.setTextSize(28 * s);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * (state == TITLE ? 0.68f : 0.52f), text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.77f, text);
            text.setColor(Color.rgb(255, 235, 59));
            text.setTextSize(40 * s);
            c.drawText(hint, cx, y + ch * 0.91f, text);
            c.restore();
        }

        /** 开始卡片上的小演示：团团在前面跑，小云朵在后面追。 */
        private void drawTitleCast(Canvas c, float cx, float cy) {
            float savedS = s, sox = ox, soy = oy;
            float run = (float) Math.sin(time * 1.6f) * 60;
            // 借用 drawPlayer / drawChaser：临时把坐标系对准卡片中间
            ox = cx - (MX + 0.5f * T) * s + run * s; oy = cy - (MY + 0.5f * T) * s;
            int keepFace = lastFace; float keepTilt = faceTilt; boolean keepDying = dying;
            lastFace = Math.cos(time * 1.6f) > 0 ? 1 : 3; faceTilt = 0; dying = false;
            int keepDir = pdir; pdir = -1;
            drawPlayer(c, 2, 0);
            pdir = keepDir;
            for (int i = 0; i < 3; i++) {
                Chaser ch = chasers[i];
                int st = ch.state; ch.state = C_HOME; float fr = ch.fright; ch.fright = 0;
                drawChaser(c, ch, -1.2f * (i + 1) + 1, 0);
                ch.state = st; ch.fright = fr;
            }
            lastFace = keepFace; faceTilt = keepTilt; dying = keepDying;
            s = savedS; ox = sox; oy = soy;
        }
    }
}
