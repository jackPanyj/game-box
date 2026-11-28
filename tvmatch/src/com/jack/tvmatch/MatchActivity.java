package com.jack.tvmatch;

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
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.Random;

/**
 * 消消乐：8×8 的水果棋盘，三个一样的连成一线就消掉。
 * 方向键移动光标，OK 拿起水果，再按方向键和旁边的交换（再按 OK 放下）。
 * 连 4 个变成闪光块（清整行整列），连 5 个变成彩虹块（和谁换就清掉所有那种水果）。
 * 每关有步数和目标分，按分数给 1~3 颗星，进度存在本机。返回 / B / Start 暂停，暂停时再按返回退出。
 */
public class MatchActivity extends Activity {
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
        private static final float W = 1600, H = 900, CELL = 88, BX = 448, BY = 146, BS = CELL * Board.N;
        private static final int N = Board.N;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        // 一局里的阶段：等玩家 / 交换中 / 换不了正在退回 / 消除中 / 下落中 / 洗牌中
        private static final int P_IDLE = 0, P_SWAP = 1, P_BACK = 2, P_CLEAR = 3, P_FALL = 4, P_SHUFFLE = 5;
        // 补间类型
        private static final int M_NONE = 0, M_INOUT = 1, M_FALL = 2, M_ARC = 3;
        private static final float SWAP_T = 0.18f, POP_T = 0.3f, HINT_AFTER = 6f;
        private static final float STAR2 = 1.35f, STAR3 = 1.7f;   // 2 星 / 3 星 = 目标分的倍数
        private static final float[] MARKS = {1 / STAR3, STAR2 / STAR3, 1};   // 进度条上三颗星的位置

        // 10 关：步数和目标分（用模拟器跑过几千盘调出来的，乱按也大多能过前几关）
        private static final int LEVELS = 10;
        private static final int[] MOVES = {25, 25, 24, 24, 23, 23, 22, 22, 22, 22};
        private static final int[] TARGET = {1000, 1200, 1400, 1550, 1700, 1850, 2000, 2100, 2200, 2350};

        private static final String[] FRUITS = {"🍎", "🍊", "🍋", "🍉", "🍇", "🍑"};
        private static final int[] TILE_TOP = {0xFFFFC7C2, 0xFFFFE3BF, 0xFFFFF7C2, 0xFFDCF0C8, 0xFFE8CCF0, 0xFFFDE6EE};
        private static final int[] TILE_BOT = {0xFFFF8F87, 0xFFFFB55C, 0xFFFFE266, 0xFFA5D57B, 0xFFBE7FD0, 0xFFF6B3CC};
        private static final int[] KIND_COLOR = {0xFFFF5252, 0xFFFF9800, 0xFFFFD600, 0xFF66BB6A, 0xFFAB47BC, 0xFFFF80AB};
        private static final int[] RAINBOW_COLORS = {0xFFFF5252, 0xFFFFAB40, 0xFFFFEB3B, 0xFF69F0AE, 0xFF40C4FF, 0xFFB388FF};
        private static final int GOLD = 0xFFFFD54F;

        /** 棋盘上的一块水果。x、y 是当前画的位置（格子坐标，可以是小数）。 */
        static final class Tile {
            int kind, spec;
            float x, y;
            float fx, fy, tx, ty, mt, md, arcK;   // 补间：起点、终点、已过时间（负数 = 还在等）、时长；arcK = 洗牌时往中间收的程度
            int mtype;
            float landT = 9, bornT = 9, shakeT = 9, nudgeT = 9, nudgeDx, nudgeDy;
            float lift, liftFrom, liftT = 9, spin;
            boolean lifted, free;
        }

        /** 正在消失的水果（消除动画）。 */
        static final class Dying { int kind, spec; float x, y, tx, ty, t, delay; boolean merge, sparked; }

        /** 飘字。 */
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Board board;
        private final Tile[] grid = new Tile[Board.SIZE];
        private final Tile[] colTmp = new Tile[N], freeTmp = new Tile[N];
        private final Dying[] dying = new Dying[96];
        private int nDying;
        private final Pop[] pops = new Pop[20];
        private int nPops;
        // 粒子（平行数组，免得每个粒子 new 一个对象）
        private static final int MAX_BITS = 260;
        private final float[] bx = new float[MAX_BITS], by = new float[MAX_BITS], bvx = new float[MAX_BITS], bvy = new float[MAX_BITS],
                blife = new float[MAX_BITS], bmax = new float[MAX_BITS], bsize = new float[MAX_BITS];
        private final int[] bcol = new int[MAX_BITS];
        private int nBits;
        // 闪光光束、彩虹闪电
        private final int[] beamCell = new int[16];
        private final float[] beamT = new float[16];
        private int nBeams;
        private final int[] zapFrom = new int[4], zapN = new int[4];
        private final float[] zapT = new float[4];
        private final int[][] zapTo = new int[4][Board.SIZE];
        private int nZaps;

        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final RectF tileDst = new RectF(-CELL / 2, -CELL / 2, CELL / 2, CELL / 2);
        private final Path star = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = TITLE, phase = P_IDLE, level, selLevel, unlocked, score, movesLeft, combo, bestCombo, stars, starsPlayed;
        private final int[] bestOf = new int[LEVELS], starsOf = new int[LEVELS];
        private boolean picked, swapOk, passed, newRecord, goalShown, hintOn;
        private int cur = 27, swapA, swapB, hintA, hintB;
        private float curFromX = 3, curFromY = 3, curT = 9, curX = 3, curY = 3;
        private float time, phaseT, clearDur, idleT, hintT;
        private float shake, cardT, overT, scorePulse, movesPulse, comboVis, shownScore;
        private final float[] starPulse = new float[3];
        private final boolean[] starLit = new boolean[3];
        private String bannerA, bannerB;
        private float bannerT = 9, bannerLife = 1.6f;
        // HUD 文字缓存：数值变了才重新拼字符串
        private int hudScoreV = -1, hudMovesV = -1, hudLevelV = -1, hudComboV = -1;
        private String hudScoreS = "", hudMovesS = "", hudLevelS = "", hudComboS = "";

        private Shader bg;
        private int shaderH = -1, bmpSize = -1;
        private final Bitmap[] tileBmp = new Bitmap[6];
        private Bitmap bowBmp;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("match", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(LEVELS - 1, prefs.getInt("unlocked", 0));
            for (int i = 0; i < LEVELS; i++) { bestOf[i] = prefs.getInt("best" + i, 0); starsOf[i] = prefs.getInt("stars" + i, 0); }
            selLevel = unlocked;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，分数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            // 五角星（半径 1）
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? 1f : 0.46f;
                if (i == 0) star.moveTo((float) Math.cos(a) * r, (float) Math.sin(a) * r);
                else star.lineTo((float) Math.cos(a) * r, (float) Math.sin(a) * r);
            }
            star.close();
            for (int i = 0; i < Board.SIZE; i++) grid[i] = new Tile();
            for (int i = 0; i < dying.length; i++) dying[i] = new Dying();
            for (int i = 0; i < pops.length; i++) pops[i] = new Pop();
            board = new Board(random);
            dealBoard();   // 开始画面后面也摆一盘水果
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        /** 发一盘新的，水果从上面一排排掉下来。 */
        private void dealBoard() {
            board.fill();
            nDying = 0;
            for (int i = 0; i < Board.SIZE; i++) {
                Tile t = grid[i];
                int r = i / N, c = i % N;
                resetTile(t);
                t.kind = board.kind[i]; t.spec = board.spec[i];
                t.x = c; t.y = r - 9.5f;
                startMove(t, c, r, M_FALL, (N - 1 - r) * 0.045f + c * 0.018f, 0);
            }
        }

        private static void resetTile(Tile t) {
            t.mtype = M_NONE; t.landT = 9; t.bornT = 9; t.shakeT = 9; t.nudgeT = 9; t.liftT = 9;
            t.lift = 0; t.liftFrom = 0; t.lifted = false; t.free = false; t.arcK = 0; t.spin = 0;
        }

        private void newGame(int lv) {
            level = lv;
            score = 0; shownScore = 0; combo = 0; bestCombo = 0; movesLeft = MOVES[lv];
            picked = false; goalShown = false; hintOn = false; idleT = 0;
            nPops = 0; nBits = 0; nBeams = 0; nZaps = 0;
            for (int j = 0; j < 3; j++) { starLit[j] = false; starPulse[j] = 0; }
            dealBoard();
            phase = P_FALL; phaseT = 0;
            cur = 27; curX = curFromX = 3; curY = curFromY = 3; curT = 9;
            state = PLAY;
            banner("第 " + (lv + 1) + " 关", "目标 " + TARGET[lv] + " 分 · " + MOVES[lv] + " 步");
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void endLevel() {
            state = OVER;
            cardT = -1f;   // 先看最后的落地，再弹出结算
            overT = 0; starsPlayed = 0;
            int t = TARGET[level];
            stars = score >= t * STAR3 ? 3 : score >= t * STAR2 ? 2 : score >= t ? 1 : 0;
            passed = stars > 0;
            newRecord = score > bestOf[level];
            SharedPreferences.Editor ed = prefs.edit();
            if (newRecord) { bestOf[level] = score; ed.putInt("best" + level, score); }
            if (stars > starsOf[level]) { starsOf[level] = stars; ed.putInt("stars" + level, stars); }
            if (passed && level + 1 < LEVELS && unlocked < level + 1) { unlocked = level + 1; ed.putInt("unlocked", unlocked); }
            ed.apply();
            selLevel = passed ? Math.min(unlocked, level + 1) : level;
            if (music != null) music.pause();
            sound(passed ? Sfx.WIN : Sfx.RETRY);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void banner(String a, String b) { bannerA = a; bannerB = b; bannerT = 0; bannerLife = 1.7f; }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                if (picked) { drop(); return false; }   // 拿着水果时，返回 = 放下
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

        private static int dirOf(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: return 3;
                default: return -1;
            }
        }

        private static final int[] DR = {-1, 0, 1, 0}, DC = {0, 1, 0, -1};

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                idleT = 0; hintOn = false;
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    if (picked) drop();
                    else if (phase == P_IDLE) pick();
                    return true;
                }
                int d = dirOf(k);
                if (d < 0) return false;
                if (picked) { if (repeat == 0) trySwap(d); }
                else moveCursor(d);
                return true;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) newGame(selLevel);
                else if (state == OVER && cardT > 0.3f) {
                    if (passed && level + 1 >= LEVELS) { state = TITLE; cardT = 0; selLevel = 0; }   // 全部通关：回开始画面
                    else newGame(passed ? level + 1 : level);
                } else if (state == PAUSE) {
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
                    if (state == TITLE) { if (selLevel > 0) { selLevel--; sound(Sfx.MOVE); } }
                    else if (state == PAUSE) newGame(level);
                    else if (state == OVER && cardT > 0.3f && passed) newGame(level);   // 过关了也可以再玩这关拿更多星
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE) { if (selLevel < unlocked) { selLevel++; sound(Sfx.MOVE); } else sound(Sfx.BAD); }
                    return true;
            }
            return false;
        }

        private void moveCursor(int d) {
            int r = cur / N + DR[d], c = cur % N + DC[d];
            if (r < 0 || r >= N || c < 0 || c >= N) return;
            setCursor(r * N + c);
            sound(Sfx.MOVE);
        }

        /** 光标缓动滑到新格子（从当前画的位置出发，连按也顺滑）。 */
        private void setCursor(int i) {
            curFromX = curX; curFromY = curY; curT = 0; cur = i;
        }

        private void setLift(Tile t, boolean on) {
            t.liftFrom = t.lift; t.liftT = 0; t.lifted = on;
        }

        private void pick() {
            Tile t = grid[cur];
            if (t.free || t.kind < 0) return;
            picked = true;
            setLift(t, true);
            sound(Sfx.PICK);
        }

        private void drop() {
            picked = false;
            setLift(grid[cur], false);
            sound(Sfx.DROP);
        }

        private void trySwap(int d) {
            if (phase != P_IDLE) return;
            int r = cur / N + DR[d], c = cur % N + DC[d];
            Tile t = grid[cur];
            if (r < 0 || r >= N || c < 0 || c >= N) {   // 边上：往那边顶一下又弹回来
                t.nudgeT = 0; t.nudgeDx = DC[d]; t.nudgeDy = DR[d];
                sound(Sfx.BAD);
                return;
            }
            int a = cur, b = r * N + c;
            swapA = a; swapB = b;
            swapOk = board.swapValid(a, b);
            Tile ta = grid[a], tb = grid[b];
            startMove(ta, b % N, b / N, M_INOUT, 0, SWAP_T);
            startMove(tb, a % N, a / N, M_INOUT, 0, SWAP_T);
            phase = P_SWAP; phaseT = 0;
            sound(Sfx.SWAP);
            if (swapOk) {
                board.swap(a, b);
                grid[a] = tb; grid[b] = ta;
                picked = false;
                setLift(ta, false);
                movesLeft--; movesPulse = 1;
                setCursor(b);   // 光标跟着拿着的水果走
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

        private void startMove(Tile t, float tx, float ty, int type, float delay, float dur) {
            t.fx = t.x; t.fy = t.y; t.tx = tx; t.ty = ty; t.mtype = type; t.mt = -delay;
            if (type == M_FALL) {   // 落得越远时间越长（像重力一样越落越快）
                float dist = Math.max(0.3f, ty - t.y);
                t.md = 0.1f + 0.12f * (float) Math.sqrt(dist);
            } else t.md = dur;
        }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            if (state == PAUSE) return;   // 暂停：画面全部定住
            for (int i = 0; i < nPops; ) {
                Pop p = pops[i]; p.age += dt;
                if (p.age >= p.life) { pops[i] = pops[nPops - 1]; pops[nPops - 1] = p; nPops--; } else i++;
            }
            for (int i = 0; i < nBits; ) {
                blife[i] -= dt; bx[i] += bvx[i] * dt; by[i] += bvy[i] * dt; bvy[i] += 900 * dt;
                bvx[i] *= 1 - Math.min(1, dt * 1.5f);
                if (blife[i] <= 0) removeBit(i); else i++;
            }
            for (int i = 0; i < nBeams; ) {
                beamT[i] += dt;
                if (beamT[i] >= 0.5f) { nBeams--; beamT[i] = beamT[nBeams]; beamCell[i] = beamCell[nBeams]; } else i++;
            }
            for (int i = 0; i < nZaps; ) {
                zapT[i] += dt;
                if (zapT[i] >= 0.55f) {
                    nZaps--;
                    zapT[i] = zapT[nZaps]; zapFrom[i] = zapFrom[nZaps]; zapN[i] = zapN[nZaps];
                    int[] tmp = zapTo[i]; zapTo[i] = zapTo[nZaps]; zapTo[nZaps] = tmp;
                } else i++;
            }
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            movesPulse = Math.max(0, movesPulse - dt * 3);
            for (int j = 0; j < 3; j++) starPulse[j] = Math.max(0, starPulse[j] - dt * 2.5f);
            bannerT += dt;
            comboVis += ((combo >= 2 ? 1 : 0) - comboVis) * Math.min(1, dt * 12);
            shownScore += (score - shownScore) * Math.min(1, dt * 8);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            if (state == OVER) {
                overT += dt;
                // 结算卡片上的星星一颗一颗蹦出来
                while (starsPlayed < stars && overT > 0.85f + starsPlayed * 0.3f) { starsPlayed++; sound(Sfx.STAR); }
            }
            // 光标缓动
            curT += dt;
            float ce = easeOutCubic(Math.min(1, curT / 0.15f));
            curX = curFromX + ((cur % N) - curFromX) * ce;
            curY = curFromY + ((cur / N) - curFromY) * ce;

            // 水果
            int moving = 0;
            for (int i = 0; i < Board.SIZE; i++) {
                Tile t = grid[i];
                if (t.free) continue;
                if (t.mtype != M_NONE) { updateMove(t, dt); if (t.mtype != M_NONE) moving++; }
                t.landT += dt; t.bornT += dt; t.shakeT += dt; t.nudgeT += dt; t.liftT += dt;
                float p = Math.min(1, t.liftT / (t.lifted ? 0.26f : 0.18f));
                t.lift = t.lifted ? t.liftFrom + (1 - t.liftFrom) * easeOutBack(p) : t.liftFrom * (1 - easeOutCubic(p));
            }
            for (int i = 0; i < nDying; ) {
                Dying d = dying[i];
                d.t += dt;
                if (!d.sparked && d.t >= d.delay) {
                    d.sparked = true;
                    if (!d.merge) sparks(BX + (d.x + 0.5f) * CELL, BY + (d.y + 0.5f) * CELL, 5, d.kind >= 0 && d.kind < 6 ? KIND_COLOR[d.kind] : GOLD);
                }
                if (d.t - d.delay >= POP_T) { dying[i] = dying[nDying - 1]; dying[nDying - 1] = d; nDying--; } else i++;
            }
            if (state != PLAY) return;

            // 阶段推进
            phaseT += dt;
            switch (phase) {
                case P_IDLE:
                    if (!picked) {
                        idleT += dt;
                        if (idleT > HINT_AFTER && !hintOn && board.findMove()) { hintOn = true; hintA = board.hint[0]; hintB = board.hint[1]; hintT = 0; }
                    }
                    hintT += dt;
                    break;
                case P_SWAP:
                    if (moving == 0) {
                        if (swapOk) { combo = 0; resolve(true, swapA, swapB); }
                        else {   // 换不了：滑回去
                            startMove(grid[swapA], swapA % N, swapA / N, M_INOUT, 0, SWAP_T * 0.9f);
                            startMove(grid[swapB], swapB % N, swapB / N, M_INOUT, 0, SWAP_T * 0.9f);
                            phase = P_BACK; phaseT = 0;
                        }
                    }
                    break;
                case P_BACK:
                    if (moving == 0) {
                        grid[swapA].shakeT = 0; grid[swapB].shakeT = 0;
                        pop(BX + ((swapA % N + swapB % N) / 2f + 0.5f) * CELL, BY + ((swapA / N + swapB / N) / 2f) * CELL, "连不起来哦", Color.WHITE, 34);
                        sound(Sfx.BAD);
                        phase = P_IDLE; phaseT = 0;
                    }
                    break;
                case P_CLEAR:
                    if (phaseT >= clearDur) refill();
                    break;
                case P_FALL:
                case P_SHUFFLE:
                    if (moving == 0 && phaseT > 0.05f) { if (!resolve(false, -1, -1)) settle(); }
                    break;
            }
        }

        private void updateMove(Tile t, float dt) {
            t.mt += dt;
            if (t.mt < 0) return;
            float p = Math.min(1, t.mt / t.md), e;
            if (t.mtype == M_FALL) e = p * p;   // 加速落下，落地再挤扁弹一下
            else e = easeInOutCubic(p);
            t.x = t.fx + (t.tx - t.fx) * e;
            t.y = t.fy + (t.ty - t.fy) * e;
            if (t.mtype == M_ARC) {   // 洗牌：先往棋盘中间卷过去再散开
                t.arcK = (float) Math.sin(Math.PI * e);
                float pull = t.arcK * 0.6f;
                t.x += (3.5f - t.x) * pull;
                t.y += (3.5f - t.y) * pull;
            }
            if (p >= 1) {
                t.x = t.tx; t.y = t.ty; t.arcK = 0;
                if (t.mtype == M_FALL) t.landT = 0;   // 开始落地的挤扁动画
                t.mtype = M_NONE;
            }
        }

        /**
         * 找三连并开始消除动画。first = 这是玩家刚交换的那一步。返回有没有消掉东西。
         */
        private boolean resolve(boolean first, int a, int b) {
            boolean rb = first && (board.kind[a] == Board.RAINBOW || board.kind[b] == Board.RAINBOW);
            if (rb) board.activateRainbow(a, b);
            else if (board.findMatches(first ? a : -1, first ? b : -1) == 0) return false;
            board.expand();
            int cleared = board.clearCount();
            combo++;
            bestCombo = Math.max(bestCombo, combo);
            int pts = Board.points(cleared, combo);
            score += pts;
            scorePulse = 1;

            for (int j = 0; j < board.nFlash; j++) addBeam(board.flashFired[j]);
            for (int j = 0; j < board.nBow; j++) addZap(board.bowFired[j], board.bowKind[j]);
            boolean fired = board.nFlash + board.nBow > 0;

            // 被消掉的水果变成“消失动画”；离触发点越远越晚炸，像波纹一样
            float sumX = 0, sumY = 0, maxDelay = 0;
            int nMade = 0, madeSpec = 0, madeAt = -1;
            for (int i = 0; i < Board.SIZE; i++) {
                if (!board.clear[i]) continue;
                int r = i / N, c = i % N;
                sumX += c; sumY += r;
                float delay = 0;
                if (fired) {
                    float best = 99;
                    for (int j = 0; j < board.nFlash; j++) best = Math.min(best, dist(i, board.flashFired[j]));
                    for (int j = 0; j < board.nBow; j++) best = Math.min(best, dist(i, board.bowFired[j]));
                    delay = Math.min(0.32f, best * 0.04f);
                }
                maxDelay = Math.max(maxDelay, delay);
                Tile t = grid[i];
                int to = board.mergeTo[i];
                addDying(t, c, r, delay, to);
                if (board.makeSpec[i] != Board.PLAIN) {   // 这一格会长出新的特殊块
                    nMade++; madeSpec = board.makeSpec[i]; madeAt = i;
                    t.bornT = -0.2f; t.lifted = false; t.lift = 0;
                } else t.free = true;
            }
            board.applyClear();
            for (int i = 0; i < Board.SIZE; i++)
                if (board.makeSpec[i] != Board.PLAIN) { grid[i].kind = board.kind[i]; grid[i].spec = board.spec[i]; }

            sound(Sfx.MATCH + Math.min(2, combo - 1));
            if (board.nFlash > 0) sound(Sfx.FLASH);
            if (board.nBow > 0) sound(Sfx.BOW);
            if (nMade > 0) sound(Sfx.SPECIAL);
            if (fired) shake = 0.22f;
            float px = BX + (sumX / cleared + 0.5f) * CELL, py = BY + (sumY / cleared + 0.5f) * CELL;
            pop(px, py, "+" + pts, Color.WHITE, 46);
            if (combo >= 2) pop(BX + BS / 2, BY + 70, "连消 ×" + combo, Color.rgb(255, 171, 64), 62 + Math.min(4, combo) * 4);
            if (madeAt >= 0) pop(BX + (madeAt % N + 0.5f) * CELL, BY + (madeAt / N) * CELL - 10,
                    madeSpec == Board.BOW ? "彩虹！" : "闪光！", madeSpec == Board.BOW ? Color.rgb(179, 136, 255) : GOLD, 40);
            if (!goalShown && score >= TARGET[level]) {
                goalShown = true;
                banner("达成目标！", "继续消，拿更多星星");
                sound(Sfx.STAR);
            }
            phase = P_CLEAR; phaseT = 0;
            clearDur = POP_T + maxDelay + 0.02f;
            return true;
        }

        private static float dist(int a, int b) {
            float dr = a / N - b / N, dc = a % N - b % N;
            return (float) Math.sqrt(dr * dr + dc * dc);
        }

        private void addDying(Tile t, int c, int r, float delay, int to) {
            if (nDying >= dying.length) return;
            Dying d = dying[nDying++];
            d.kind = t.kind; d.spec = t.spec; d.x = c; d.y = r; d.t = 0; d.delay = delay; d.sparked = false;
            d.merge = to >= 0;
            if (d.merge) { d.tx = to % N; d.ty = to / N; }
        }

        /** 下落 + 补新水果，按列错开一点点时间。 */
        private void refill() {
            board.gravity();
            for (int c = 0; c < N; c++) {
                int nf = 0;
                for (int r = 0; r < N; r++) { Tile t = grid[r * N + c]; if (t.free) freeTmp[nf++] = t; }
                for (int r = 0; r < N; r++) {
                    int src = board.fallFrom[r * N + c];
                    colTmp[r] = src >= 0 ? grid[src * N + c] : freeTmp[--nf];
                }
                for (int r = 0; r < N; r++) {
                    int i = r * N + c, src = board.fallFrom[i];
                    Tile t = colTmp[r];
                    grid[i] = t;
                    t.kind = board.kind[i]; t.spec = board.spec[i];
                    float delay = c * 0.022f;
                    if (src < 0) {
                        resetTile(t);
                        t.x = c; t.y = src - 0.3f;
                        startMove(t, c, r, M_FALL, delay + 0.03f, 0);
                    } else if (src != r) startMove(t, c, r, M_FALL, delay, 0);
                }
            }
            phase = P_FALL; phaseT = 0;
        }

        /** 一步彻底结束：没步数了就结算；没有能消的就洗牌；否则等玩家。 */
        private void settle() {
            combo = 0;
            if (movesLeft <= 0) { endLevel(); return; }
            if (!board.findMove()) { startShuffle(); return; }
            phase = P_IDLE; phaseT = 0; idleT = 0; hintOn = false;
        }

        private void startShuffle() {
            banner("没有可以消的了", "洗一洗");
            sound(Sfx.SHUFFLE);
            board.shuffle();
            for (int i = 0; i < Board.SIZE; i++) colTmpAll[i] = grid[board.perm[i]];
            for (int i = 0; i < Board.SIZE; i++) {
                Tile t = colTmpAll[i];
                grid[i] = t;
                t.kind = board.kind[i]; t.spec = board.spec[i];
                startMove(t, i % N, i / N, M_ARC, 0.6f + random.nextFloat() * 0.15f, 0.85f);
                t.spin = random.nextBoolean() ? 1 : -1;
            }
            phase = P_SHUFFLE; phaseT = 0;
        }

        private final Tile[] colTmpAll = new Tile[Board.SIZE];

        private void addBeam(int cell) {
            if (nBeams >= beamT.length) return;
            beamCell[nBeams] = cell; beamT[nBeams] = 0; nBeams++;
        }

        private void addZap(int from, int k) {
            if (nZaps >= zapT.length) return;
            int n = 0;
            for (int i = 0; i < Board.SIZE; i++) if (board.clear[i] && i != from && (k < 0 || board.kind[i] == k)) zapTo[nZaps][n++] = i;
            zapFrom[nZaps] = from; zapN[nZaps] = n; zapT[nZaps] = 0; nZaps++;
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && nBits < MAX_BITS; i++) {
                int j = nBits++;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 120 + random.nextFloat() * 320;
                bx[j] = x; by[j] = y; bvx[j] = (float) Math.cos(a) * sp; bvy[j] = (float) Math.sin(a) * sp - 160;
                bmax[j] = blife[j] = 0.4f + random.nextFloat() * 0.35f;
                bsize[j] = 5 + random.nextFloat() * 5;
                bcol[j] = i % 3 == 0 ? Color.WHITE : color;
            }
        }

        private void removeBit(int i) {
            int l = --nBits;
            bx[i] = bx[l]; by[i] = by[l]; bvx[i] = bvx[l]; bvy[i] = bvy[l]; blife[i] = blife[l]; bmax[i] = bmax[l]; bsize[i] = bsize[l]; bcol[i] = bcol[l];
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p;
            if (nPops < pops.length) p = pops[nPops++];
            else p = pops[0];   // 满了就顶掉最早的
            p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.age = 0; p.life = 0.95f;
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

        private static int withAlpha(int color, int a) { return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

        /** 把 6 种水果块和彩虹盘预先画成位图（每帧只贴图，电视上省很多事）。 */
        private void buildBitmaps(int size) {
            for (int k = 0; k < 6; k++) if (tileBmp[k] != null) tileBmp[k].recycle();
            if (bowBmp != null) bowBmp.recycle();
            bmpSize = size;
            float u = size / CELL;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            Paint e = new Paint(Paint.ANTI_ALIAS_FLAG);
            e.setTextAlign(Paint.Align.CENTER);
            e.setTextSize(50 * u);
            Paint.FontMetrics fm = e.getFontMetrics();
            RectF r = new RectF();
            for (int k = 0; k < 6; k++) {
                Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                p.setShader(null);
                p.setColor(Color.argb(45, 60, 20, 60));   // 底下的影子
                r.set(6 * u, 9 * u, 82 * u, 85 * u);
                c.drawRoundRect(r, 20 * u, 20 * u, p);
                p.setColor(Color.WHITE);
                p.setShader(new LinearGradient(0, 4 * u, 0, 82 * u, TILE_TOP[k], TILE_BOT[k], Shader.TileMode.CLAMP));
                r.set(5 * u, 4 * u, 83 * u, 81 * u);
                c.drawRoundRect(r, 20 * u, 20 * u, p);
                p.setShader(null);
                p.setColor(Color.argb(95, 255, 255, 255));   // 上半截的高光
                r.set(12 * u, 9 * u, 76 * u, 34 * u);
                c.drawRoundRect(r, 13 * u, 13 * u, p);
                c.drawText(FRUITS[k], 44 * u, 44 * u - (fm.ascent + fm.descent) / 2, e);
                tileBmp[k] = b;
            }
            // 彩虹盘：一圈彩虹色，中间白色（转起来画）
            bowBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bowBmp);
            int[] cols = new int[RAINBOW_COLORS.length + 1];
            for (int i = 0; i < RAINBOW_COLORS.length; i++) cols[i] = RAINBOW_COLORS[i];
            cols[RAINBOW_COLORS.length] = RAINBOW_COLORS[0];
            p.setColor(Color.argb(45, 60, 20, 60));
            c.drawCircle(44 * u, 47 * u, 39 * u, p);
            p.setColor(Color.WHITE);
            p.setShader(new SweepGradient(44 * u, 44 * u, cols, null));
            c.drawCircle(44 * u, 44 * u, 38 * u, p);
            p.setShader(null);
            p.setColor(Color.WHITE);
            c.drawCircle(44 * u, 44 * u, 25 * u, p);
            p.setColor(Color.argb(70, 255, 255, 255));
            r.set(18 * u, 10 * u, 70 * u, 36 * u);
            c.drawOval(r, p);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(129, 212, 250), Color.rgb(248, 187, 208), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            int need = Math.max(16, (int) Math.ceil(CELL * s * 1.2f));
            if (need != bmpSize) buildBitmaps(need);

            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 慢慢往上飘的泡泡
            for (int i = 0; i < 14; i++) {
                float speed = 16 + (i % 5) * 7, span = H + 160;
                float py = H + 80 - ((time * speed + i * 211) % span);
                float px = (i * 263 % 1560) + 20 + (float) Math.sin(time * 0.7f + i) * 22;
                paint.setColor(Color.argb(40 + (i % 3) * 15, 255, 255, 255));
                c.drawCircle(X(px), Y(py), (16 + (i % 4) * 9) * s, paint);
            }
            // 两边轻轻晃动的大水果
            emoji.setTextSize(78 * s);
            emoji.setColor(Color.argb(110, 0, 0, 0));
            for (int i = 0; i < 6; i++) {
                float fx = i < 3 ? 150 + (i % 2) * 140 : 1310 + (i % 2) * 140, fy = 300 + (i % 3) * 230;
                float bob = (float) Math.sin(time * 1.3f + i * 1.7f);
                c.save();
                c.rotate(bob * 8, X(fx), Y(fy));
                c.drawText(FRUITS[i], X(fx), Y(fy + bob * 10 + 26), emoji);
                c.restore();
            }

            // 棋盘底板
            paint.setColor(Color.argb(50, 60, 20, 80));
            rect.set(X(BX - 18), Y(BY - 10), X(BX + BS + 18), Y(BY + BS + 26));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            rect.set(X(BX - 18), Y(BY - 18), X(BX + BS + 18), Y(BY + BS + 18));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
            for (int r = 0; r < N; r++)
                for (int col = 0; col < N; col++) {
                    paint.setColor((r + col) % 2 == 0 ? Color.argb(120, 255, 255, 255) : Color.argb(70, 236, 220, 255));
                    rect.set(X(BX + col * CELL + 3), Y(BY + r * CELL + 3), X(BX + (col + 1) * CELL - 3), Y(BY + (r + 1) * CELL - 3));
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                }

            // 水果（裁掉棋盘上边以外，新水果像从棋盘顶上滑进来）
            c.save();
            c.clipRect(X(BX - 40), Y(BY - 16), X(BX + BS + 40), Y(H + 40));
            for (int i = 0; i < Board.SIZE; i++) {
                Tile t = grid[i];
                if (!t.free && t.lift < 0.01f) drawTile(c, t, i);
            }
            for (int i = 0; i < nDying; i++) drawDying(c, dying[i]);
            c.restore();

            drawEffects(c);
            if (state == PLAY || state == PAUSE) drawCursor(c);
            for (int i = 0; i < Board.SIZE; i++) {   // 拿起来的水果画在最上面
                Tile t = grid[i];
                if (!t.free && t.lift >= 0.01f) drawTile(c, t, i);
            }
            if (picked && phase == P_IDLE && (state == PLAY || state == PAUSE)) drawArrows(c);

            for (int i = 0; i < nBits; i++) {
                float f = blife[i] / bmax[i];
                paint.setColor(withAlpha(bcol[i], (int) (255 * Math.min(1, f * 1.6f))));
                c.drawCircle(X(bx[i]), Y(by[i]), bsize[i] * s * (0.3f + 0.7f * easeOutCubic(f)), paint);
            }
            for (int i = 0; i < nPops; i++) {   // 飘字：弹出 → 减速上浮 → 淡出
                Pop p = pops[i];
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - easeInCubic((t - 0.6f) / 0.4f)));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor(withAlpha(p.color, a));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            if (state == PLAY || state == PAUSE) {
                text.setTextSize(24 * s);
                text.setColor(Color.argb(170, 70, 40, 90));
                c.drawText(picked ? "按方向键和旁边的水果交换 · 再按 OK 放下" : "方向键移动 · OK 拿起水果 · 返回 暂停", X(W / 2), Y(BY + BS + 50), text);
            }
            drawBanner(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private float hintPulse() {
            float q = (float) (0.5 + 0.5 * Math.sin(hintT * 5 - Math.PI / 2));
            return easeInOutCubic(q) * Math.min(1, hintT / 0.4f);
        }

        private void drawTile(Canvas c, Tile t, int i) {
            float cx = X(BX + (t.x + 0.5f) * CELL), cy = Y(BY + (t.y + 0.5f) * CELL);
            float sx = 1, sy = 1, rot = 0, sc = 1;
            if (t.landT < 0.34f) {   // 落地：挤扁再弹回（底边不动）
                float q = t.landT / 0.34f, amp = (1 - q) * (1 - q);
                float sq = (float) Math.sin(q * Math.PI * 2) * amp * 0.17f;
                sx += sq; sy -= sq;
                cy += CELL * s * 0.5f * (1 - sy);
            }
            if (t.bornT < 0) return;   // 新特殊块：等旁边的水果吸过来再长出来
            if (t.bornT < 0.4f) sc *= 0.2f + 0.8f * easeOutBack(t.bornT / 0.4f);
            if (t.shakeT < 0.4f) {   // 换不了：左右摇头
                float q = t.shakeT / 0.4f;
                cx += (float) Math.sin(q * Math.PI * 6) * (1 - q) * (1 - q) * 11 * s;
            }
            if (t.nudgeT < 0.3f) {   // 顶到边：往那边顶一下再回来
                float q = t.nudgeT / 0.3f;
                float d = (q < 0.35f ? easeOutCubic(q / 0.35f) : 1 - easeInOutCubic((q - 0.35f) / 0.65f)) * 0.14f * CELL * s;
                cx += t.nudgeDx * d; cy += t.nudgeDy * d;
            }
            if (t.lift > 0.001f) {   // 拿起来：放大、抬高、左右摇摆
                sc *= 1 + 0.17f * t.lift;
                rot += t.lift * (float) Math.sin(time * 9) * 7;
                paint.setColor(Color.argb((int) (60 * Math.min(1, t.lift)), 40, 10, 60));
                rect.set(cx - 34 * s, cy + 30 * s, cx + 34 * s, cy + 44 * s);
                c.drawOval(rect, paint);
                cy -= 10 * s * t.lift;
            }
            if (t.arcK > 0) { sc *= 1 - 0.28f * t.arcK; rot += t.spin * t.arcK * 40; }
            if (hintOn && phase == P_IDLE && (i == hintA || i == hintB)) {   // 提示：两块轻轻跳动，互相靠一靠
                float hp = hintPulse();
                sc *= 1 + 0.09f * hp;
                int other = i == hintA ? hintB : hintA;
                cx += (other % N - i % N) * 0.09f * CELL * s * hp;
                cy += (other / N - i / N) * 0.09f * CELL * s * hp;
            }
            c.save();
            c.translate(cx, cy);
            if (rot != 0) c.rotate(rot);
            c.scale(s * sx * sc, s * sy * sc);
            drawTileBody(c, t.kind, t.spec, 255);
            if (t.bornT < 0.45f) {   // 特殊块诞生：一圈光往外扩
                float q = t.bornT / 0.45f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * (1 - q) + 1);
                paint.setColor(withAlpha(t.spec == Board.BOW ? 0xFFB388FF : GOLD, (int) (255 * (1 - easeInCubic(q)))));
                c.drawCircle(0, 0, 30 + 40 * easeOutCubic(q), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

        /** 在当前坐标原点画一块（单位 = 世界坐标，一格 88）。 */
        private void drawTileBody(Canvas c, int kind, int spec, int alpha) {
            bmpPaint.setAlpha(alpha);
            if (kind == Board.RAINBOW) {
                c.save();
                c.rotate(time * 140);
                c.drawBitmap(bowBmp, null, tileDst, bmpPaint);
                c.restore();
                float k = 1 + 0.1f * (float) Math.sin(time * 6);
                c.save();
                c.rotate(-time * 60);
                c.scale(18 * k, 18 * k);
                paint.setColor(withAlpha(0xFFFFC400, alpha));
                c.drawPath(star, paint);
                c.restore();
                return;
            }
            if (kind < 0 || kind >= 6) return;
            c.drawBitmap(tileBmp[kind], null, tileDst, bmpPaint);
            if (spec == Board.FLASH) {   // 闪光块：发光的圆环 + 上下左右四颗小火花（提示会清整行整列）
                float pulse = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4.5f);
                paint.setColor(Color.argb((int) (alpha * (0.55f + 0.45f * pulse)), 255, 255, 255));
                c.drawCircle(0, 0, 31, paint);
                paint.setStrokeWidth(2.5f);
                paint.setColor(withAlpha(GOLD, (int) (alpha * 0.9f)));
                c.drawCircle(0, 0, 36 + 2 * pulse, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(withAlpha(0xFFFFFDE7, alpha));
                float d = 37 + 4 * pulse, r = 5.5f + 2.5f * pulse;
                for (int j = 0; j < 4; j++) {
                    c.save();
                    c.translate(DC[j] * d, DR[j] * d);
                    c.rotate(45);
                    c.drawRect(-r, -r, r, r, paint);
                    c.restore();
                }
            }
        }

        private void drawDying(Canvas c, Dying d) {
            float p = (d.t - d.delay) / POP_T;
            float x = d.x, y = d.y, sc = 1;
            int a = 255;
            if (p >= 0) {
                if (d.merge) {   // 被吸进新特殊块
                    float e = easeInCubic(Math.min(1, p));
                    x += (d.tx - d.x) * e; y += (d.ty - d.y) * e;
                    sc = 1 - 0.45f * e;
                    a = (int) (255 * (p < 0.7f ? 1 : 1 - (p - 0.7f) / 0.3f));
                } else {   // 啵：先胀大一点，再缩没
                    sc = p < 0.3f ? 1 + 0.25f * easeOutCubic(p / 0.3f) : 1.25f * (1 - easeInCubic((p - 0.3f) / 0.7f));
                    a = (int) (255 * (1 - easeInCubic(Math.min(1, p))));
                }
            }
            if (sc <= 0.01f || a <= 0) return;
            c.save();
            c.translate(X(BX + (x + 0.5f) * CELL), Y(BY + (y + 0.5f) * CELL));
            c.scale(s * sc, s * sc);
            drawTileBody(c, d.kind, d.spec, a);
            c.restore();
        }

        private void drawEffects(Canvas c) {
            for (int i = 0; i < nBeams; i++) {   // 闪光：整行整列的光带，先变粗再变细淡出
                float q = beamT[i] / 0.5f;
                float th = CELL * 0.9f * (q < 0.2f ? easeOutCubic(q / 0.2f) : 1 - easeInCubic((q - 0.2f) / 0.8f));
                int a = (int) (255 * (1 - easeInCubic(q)));
                int cell = beamCell[i];
                float cx = BX + (cell % N + 0.5f) * CELL, cy = BY + (cell / N + 0.5f) * CELL;
                for (int pass = 0; pass < 2; pass++) {
                    float t2 = pass == 0 ? th : th * 0.45f;
                    paint.setColor(pass == 0 ? withAlpha(GOLD, a / 2) : withAlpha(Color.WHITE, a));
                    rect.set(X(BX - 6), Y(cy - t2 / 2), X(BX + BS + 6), Y(cy + t2 / 2));
                    c.drawRoundRect(rect, t2 / 2 * s, t2 / 2 * s, paint);
                    rect.set(X(cx - t2 / 2), Y(BY - 6), X(cx + t2 / 2), Y(BY + BS + 6));
                    c.drawRoundRect(rect, t2 / 2 * s, t2 / 2 * s, paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setColor(withAlpha(Color.WHITE, a));
                c.drawCircle(X(cx), Y(cy), (30 + 90 * easeOutCubic(q)) * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            for (int i = 0; i < nZaps; i++) {   // 彩虹：从彩虹块射向每个目标的彩色光线
                float q = zapT[i] / 0.55f, reach = easeOutCubic(Math.min(1, q / 0.4f));
                int a = (int) (255 * (1 - easeInCubic(q)));
                int from = zapFrom[i];
                float fx = BX + (from % N + 0.5f) * CELL, fy = BY + (from / N + 0.5f) * CELL;
                paint.setStrokeWidth(6 * s);
                paint.setStrokeCap(Paint.Cap.ROUND);
                for (int j = 0; j < zapN[i]; j++) {
                    int to = zapTo[i][j];
                    float tx = BX + (to % N + 0.5f) * CELL, ty = BY + (to / N + 0.5f) * CELL;
                    paint.setColor(withAlpha(RAINBOW_COLORS[j % RAINBOW_COLORS.length], a));
                    c.drawLine(X(fx), Y(fy), X(fx + (tx - fx) * reach), Y(fy + (ty - fy) * reach), paint);
                }
                paint.setStrokeCap(Paint.Cap.BUTT);
                paint.setStyle(Paint.Style.STROKE);
                for (int r = 0; r < 3; r++) {
                    paint.setColor(withAlpha(RAINBOW_COLORS[(r * 2) % 6], a));
                    c.drawCircle(X(fx), Y(fy), (30 + (60 + r * 30) * easeOutCubic(q)) * s, paint);
                }
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void drawCursor(Canvas c) {
            float breathe = 1 + 0.035f * (float) Math.sin(time * 5);
            float cx = BX + (curX + 0.5f) * CELL, cy = BY + (curY + 0.5f) * CELL, half = CELL * 0.52f * breathe;
            int col = picked ? GOLD : Color.WHITE;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(12 * s);
            paint.setColor(withAlpha(col, 70));
            rect.set(X(cx - half), Y(cy - half), X(cx + half), Y(cy + half));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setStrokeWidth(5.5f * s);
            paint.setColor(withAlpha(col, 255));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** 拿起水果后，四周的小箭头提示可以往哪边换。 */
        private void drawArrows(Canvas c) {
            int r0 = cur / N, c0 = cur % N;
            float cx = BX + (c0 + 0.5f) * CELL, cy = BY + (r0 + 0.5f) * CELL;
            float bob = easeInOutCubic((float) (0.5 + 0.5 * Math.sin(time * 6)));
            for (int d = 0; d < 4; d++) {
                int r = r0 + DR[d], cc = c0 + DC[d];
                if (r < 0 || r >= N || cc < 0 || cc >= N) continue;
                float dist = CELL * 0.62f + 8 * bob;
                c.save();
                c.translate(X(cx + DC[d] * dist), Y(cy + DR[d] * dist));
                c.rotate(d * 90);
                c.scale(s, s);
                paint.setColor(Color.argb(90, 60, 20, 60));
                drawTriangle(c, 2, 3, 15);
                paint.setColor(GOLD);
                drawTriangle(c, 0, 0, 15);
                c.restore();
            }
        }

        private final Path tri = new Path();

        private void drawTriangle(Canvas c, float dx, float dy, float r) {
            tri.reset();
            tri.moveTo(dx, dy - r);
            tri.lineTo(dx + r, dy + r * 0.6f);
            tri.lineTo(dx - r, dy + r * 0.6f);
            tri.close();
            c.drawPath(tri, paint);
        }

        private void drawBanner(Canvas c) {
            if (bannerA == null || bannerT >= bannerLife || state == TITLE) return;
            float k = easeOutBack(Math.min(1, bannerT / 0.35f));
            float out = bannerT > bannerLife - 0.35f ? easeInCubic((bannerT - (bannerLife - 0.35f)) / 0.35f) : 0;
            int a = (int) (255 * (1 - out));
            float cx = X(W / 2), cy = Y(BY + BS / 2 - 20);
            c.save();
            c.scale(k * (1 - 0.15f * out), k * (1 - 0.15f * out), cx, cy);
            c.translate(0, -30 * s * out);
            paint.setColor(Color.argb((int) (a * 0.75f), 74, 40, 110));
            rect.set(cx - 330 * s, cy - 80 * s, cx + 330 * s, cy + 70 * s);
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            text.setTextSize(64 * s);
            text.setColor(withAlpha(Color.WHITE, a));
            c.drawText(bannerA, cx, cy - 4 * s, text);
            text.setTextSize(32 * s);
            text.setColor(withAlpha(GOLD, a));
            c.drawText(bannerB, cx, cy + 46 * s, text);
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed, int alpha) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90 * alpha / 255, 50, 20, 70));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(withAlpha(fg, alpha));
            if (pwFixed > 0) {   // 固定宽度：文字靠左，位数变化时不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawStar(Canvas c, float cx, float cy, float r, int color) {
            paint.setColor(color);
            c.save();
            c.translate(cx, cy);
            c.scale(r, r);
            c.drawPath(star, paint);
            c.restore();
        }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f;
            int sv = Math.round(shownScore);
            if (sv != hudScoreV) { hudScoreV = sv; hudScoreS = "得分 " + sv; }
            if (movesLeft != hudMovesV) { hudMovesV = movesLeft; hudMovesS = "剩 " + movesLeft + " 步"; }
            if (level != hudLevelV) { hudLevelV = level; hudLevelS = "第 " + (level + 1) + " 关"; }
            float wl = pw("第 10 关", size), wa = Math.max(pw("得分 88888", size), pw(hudScoreS, size));
            pill(c, left + wl / 2, cy, hudLevelS, size, GOLD, 1, wl, 255);
            pill(c, left + wl + size * 0.6f + wa / 2, cy, hudScoreS, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa, 255);
            if (comboVis > 0.02f) {
                int cv = Math.max(2, combo);
                if (cv != hudComboV) { hudComboV = cv; hudComboS = "连消 ×" + cv; }
                String cs = hudComboS;
                float k = easeOutBack(Math.min(1, comboVis));
                pill(c, w / 2f, cy, cs, size, Color.rgb(255, 171, 64), k, pw("连消 ×88", size), (int) (255 * Math.min(1, comboVis)));
            }
            boolean low = movesLeft <= 5;
            float wm = pw("剩 88 步", size);
            pill(c, right - wm / 2, cy, hudMovesS, size, low ? Color.rgb(255, 171, 64) : Color.WHITE,
                    1 + 0.18f * (float) Math.sin(movesPulse * Math.PI), wm, 255);
            // 分数进度条：满格 = 3 星，三颗星标在 1 星、2 星、3 星的位置
            float t3 = TARGET[level] * STAR3;
            float bw = w * 0.94f, bh = h * 0.014f, by = h * 0.118f, x0 = w * 0.03f;
            paint.setColor(Color.argb(80, 50, 20, 70));
            rect.set(x0, by, x0 + bw, by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            rect.set(x0, by, x0 + bw * Math.max(0.01f, Math.min(1, shownScore / t3)), by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            for (int j = 0; j < 3; j++) {
                boolean lit = shownScore >= TARGET[level] * (j == 0 ? 1 : j == 1 ? STAR2 : STAR3);
                if (lit && !starLit[j]) { starLit[j] = true; starPulse[j] = 1; }
                float sx = x0 + bw * MARKS[j] - (j == 2 ? h * 0.02f : 0), k = 1 + 0.6f * (float) Math.sin(starPulse[j] * Math.PI);
                drawStar(c, sx + h * 0.003f, by + bh / 2 + h * 0.004f, h * 0.024f * k, Color.argb(70, 50, 20, 70));
                drawStar(c, sx, by + bh / 2, h * 0.024f * k, lit ? Color.rgb(255, 196, 0) : Color.argb(200, 255, 255, 255));
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.6f, ch = h * 0.72f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 58, 34, 88));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            String sound = "▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关");
            if (state == TITLE) {
                text.setColor(Color.rgb(255, 128, 171));
                text.setTextSize(h * 0.085f);
                c.drawText("消消乐", cx, y + ch * 0.15f, text);
                text.setColor(GOLD);
                text.setTextSize(h * 0.036f);
                c.drawText("三个一样的水果连成一线，就能消掉", cx, y + ch * 0.25f, text);
                text.setTextSize(h * 0.027f);
                text.setColor(Color.argb(225, 255, 255, 255));
                c.drawText("连 4 个 → 闪光块：消掉时清空一整行和一整列", cx, y + ch * 0.34f, text);
                c.drawText("连 5 个 → 彩虹块：和哪种水果交换，就清掉所有那种水果", cx, y + ch * 0.405f, text);
                c.drawText("方向键移动，OK 拿起水果，再按方向键和旁边的交换", cx, y + ch * 0.47f, text);
                // 选关
                text.setTextSize(h * 0.046f);
                text.setColor(Color.WHITE);
                c.drawText("第 " + (selLevel + 1) + " 关", cx, y + ch * 0.6f, text);
                float ax = cx - h * 0.17f, bxp = cx + h * 0.17f;
                text.setColor(selLevel > 0 ? GOLD : Color.argb(70, 255, 255, 255));
                c.drawText("◀", ax, y + ch * 0.6f, text);
                text.setColor(selLevel < unlocked ? GOLD : Color.argb(70, 255, 255, 255));
                c.drawText("▶", bxp, y + ch * 0.6f, text);
                for (int j = 0; j < 3; j++)
                    drawStar(c, cx - h * 0.18f + j * h * 0.05f, y + ch * 0.68f, h * 0.02f,
                            j < starsOf[selLevel] ? Color.rgb(255, 196, 0) : Color.argb(80, 255, 255, 255));
                text.setTextSize(h * 0.026f);
                text.setColor(Color.argb(210, 255, 255, 255));
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(bestOf[selLevel] > 0 ? "最高 " + bestOf[selLevel] : "还没玩过", cx - h * 0.05f, y + ch * 0.68f + h * 0.01f, text);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText(sound, cx, y + ch * 0.78f, text);
                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.044f);
                c.drawText("按 OK 键开始", cx, y + ch * 0.9f, text);
            } else if (state == PAUSE) {
                text.setColor(GOLD);
                text.setTextSize(h * 0.09f);
                c.drawText("暂停", cx, y + ch * 0.2f, text);
                text.setTextSize(h * 0.04f);
                c.drawText("第 " + (level + 1) + " 关 · 得分 " + score + " · 还剩 " + movesLeft + " 步", cx, y + ch * 0.36f, text);
                text.setTextSize(h * 0.03f);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("目标 " + TARGET[level] + " 分", cx, y + ch * 0.47f, text);
                c.drawText("◀ 重新开始这关　　再按 返回 退出", cx, y + ch * 0.56f, text);
                c.drawText(sound, cx, y + ch * 0.7f, text);
                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.045f);
                c.drawText("按 OK 键继续", cx, y + ch * 0.87f, text);
            } else {
                boolean all = passed && level + 1 >= LEVELS;
                text.setColor(passed ? Color.rgb(255, 128, 171) : Color.WHITE);
                text.setTextSize(h * 0.085f);
                c.drawText(all ? "全部通关啦！" : passed ? "过关啦！" : "再试一次", cx, y + ch * 0.17f, text);
                // 三颗大星星，挣到的一颗颗蹦出来
                for (int j = 0; j < 3; j++) {
                    float sx = cx + (j - 1) * h * 0.13f, sy = y + ch * 0.35f - (j == 1 ? h * 0.025f : 0), r = h * 0.055f;
                    drawStar(c, sx, sy, r, Color.argb(60, 255, 255, 255));
                    if (j < stars) {
                        float q = (overT - 0.85f - j * 0.3f) / 0.35f;
                        if (q > 0) {
                            float k = easeOutBack(Math.min(1, q));
                            drawStar(c, sx, sy, r * k, Color.rgb(255, 196, 0));
                        }
                    }
                }
                text.setColor(GOLD);
                text.setTextSize(h * 0.055f);
                c.drawText(score + " 分" + (newRecord ? " · 新纪录！" : ""), cx, y + ch * 0.54f, text);
                text.setTextSize(h * 0.029f);
                text.setColor(Color.argb(220, 255, 255, 255));
                if (passed) {
                    c.drawText("目标 " + TARGET[level] + " 分 · 最多连消 ×" + bestCombo, cx, y + ch * 0.63f, text);
                    c.drawText(all ? "◀ 再玩这关" : "◀ 再玩这关，拿更多星星", cx, y + ch * 0.7f, text);
                } else {
                    c.drawText("目标 " + TARGET[level] + " 分 · 差一点点！", cx, y + ch * 0.63f, text);
                    c.drawText("小窍门：连 4 个、连 5 个能变出厉害的特殊水果", cx, y + ch * 0.7f, text);
                }
                c.drawText(sound, cx, y + ch * 0.79f, text);
                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.045f);
                c.drawText(all ? "按 OK 键回到开始" : passed ? "按 OK 键 下一关" : "按 OK 键再试一次", cx, y + ch * 0.9f, text);
            }
            c.restore();
        }
    }
}
