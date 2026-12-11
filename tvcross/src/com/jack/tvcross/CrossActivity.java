package com.jack.tvcross;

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
import android.os.Bundle;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.Random;

/**
 * 小鸭过马路：方向键让小鸭子一格一格地跳。先穿过有小汽车的马路，再踩着木头和荷叶过河，
 * 跳进最上面的鸭窝里。五个鸭窝都住满就过关，一关比一关快。共 8 关。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：车和水流都更慢，小鸭子站在车前面时车会停下来等，
 * 掉进河里不会输，会“扑通”一下弹回岸边；7 条命，最高分单独记。
 */
public class CrossActivity extends Activity {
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
        private static final int ROWS = 11, MAX_LEVEL = 8, START_ROW = 10, MID_ROW = 5, NEST_ROW = 0;
        private static final float RH = 72, TOP = 102, COL = 100, START_X = 750;
        private static final float WRAP_L = -500, WRAP_R = 2100, SPAN = WRAP_R - WRAP_L;
        private static final float[] NEST_X = {160, 480, 800, 1120, 1440};
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final int K_CAR = 0, K_TRUCK = 1, K_LOG = 2, K_PADS = 3;
        private static final int D_NONE = 0, D_CAR = 1, D_WATER = 2, D_SWEPT = 3;
        private static final float HOP_T = 0.17f;
        private static final int[] CAR_COLORS = {Color.rgb(239, 83, 80), Color.rgb(66, 165, 245), Color.rgb(255, 202, 40),
                Color.rgb(171, 71, 188), Color.rgb(255, 138, 101), Color.rgb(38, 166, 154)};
        // 每条车道 / 河道：行号、方向、基础速度（像素/秒）、每个东西的长度、数量、种类
        private static final int[] L_ROW = {9, 8, 7, 6, 4, 3, 2, 1};
        private static final int[] L_DIR = {-1, 1, -1, 1, 1, -1, 1, -1};
        private static final float[] L_SPEED = {80, 105, 62, 140, 55, 72, 88, 62};
        private static final float[] L_LEN = {130, 120, 230, 110, 280, 270, 360, 180};
        private static final int[] L_COUNT = {4, 4, 3, 3, 4, 4, 3, 4};
        private static final int[] L_KIND = {K_CAR, K_CAR, K_TRUCK, K_CAR, K_LOG, K_PADS, K_LOG, K_PADS};

        static final class Lane {
            int row, dir, kind, n;
            float speed, k = 1, honkCool;
            boolean river;
            final float[] x = new float[6], len = new float[6];
            final int[] color = new int[6];
        }

        private final Lane[] lanes = new Lane[8];
        private final Lane[] laneByRow = new Lane[ROWS];
        private final boolean[] nests = new boolean[5];
        private final float[] nestT = new float[5];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui = new Ui();
        /** 主角小鸭子，和住进鸭窝的小鸭子们。 */
        private final Critter duck = makeDuck();
        private final Critter[] homeDucks = new Critter[5];
        // 插画风格：SVG 画的场景和分层小鸭子（没有素材、或选了简笔卡通时用代码画法）
        private final Art art;
        private final DuckRig rig = new DuckRig();
        private final DuckRig[] homeRigs = {new DuckRig(), new DuckRig(), new DuckRig(), new DuckRig(), new DuckRig()};
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, allDone;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String keySuffix = baby ? "_baby" : "";
        private int maxLives = tunedLives();   // 先把所有参数登记一遍，面板一打开就列全
        private int tunedLives() { tuneAll(); return Math.max(1, (baby ? 7 : 4) + tuneLives()); }
        // ---- 调参面板（家长菜单键打开）：在原数值上乘倍数 / 加减，宝宝模式的放宽照样生效 ----
        private static float tuneSpeed() { return Tune.f("speed", "车和水流速度", 1f, 0.5f, 1.6f, 0.1f); }
        private static int tuneCars() { return Tune.i("cars", "每排车数加减", 0, -2, 2); }
        private static float tuneLog() { return Tune.f("log", "木头荷叶长度", 1f, 0.8f, 1.5f, 0.1f); }
        private static int tuneLives() { return Tune.i("lives", "命数加减", 0, -3, 5); }
        private static void tuneAll() { tuneSpeed(); tuneCars(); tuneLog(); tuneLives(); }

        private int state = TITLE, score, best, level = 1, pickLevel = 1, unlocked, lives, filled, furthest, hops;
        private float time, cardT, scorePulse, heartPulse, levelPulse, nestPulse, shownScore;
        // 小鸭子
        private int row = START_ROW, face = 0, fromRow, toRow, deadKind;
        private boolean hopSide;   // 左右跳画侧面，前后跳保持正面
        private float dx = START_X, fromX, toX, hopT = -1, hopDur = HOP_T, hopArc = 28, spawnT, deadT, faceFlipTarget = 1;
        private boolean hopping, bouncing, dead;
        private int nestTarget = -1;
        // 脚底相对行中心的高度：草地马路上站在格子下半截；木头站在顶面（深色侧面之上）；荷叶站在叶子中间
        private static final float LAND_FOOT = 27, LOG_FOOT = 4, PAD_FOOT = 8, WATER_FOOT = 16;
        private int fromJ = -1, fromP;   // 起跳时脚下的木头 / 荷叶（-1 = 不在河里的东西上）
        private float deadFoot, shownFoot = rowY(START_ROW) + LAND_FOOT;
        // 落到木头 / 荷叶上：那块往下一沉再弹回来，周围的水荡开一圈
        private Lane dipLane;
        private int dipJ, dipP;
        private float dipT = 9;
        private Shader bg;
        private int shaderH = -1;
        private Bitmap bgBmp;
        private float bgS = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("cross", Context.MODE_PRIVATE);
            art = new Art(context);
            best = prefs.getInt("best" + keySuffix, 0);
            unlocked = Math.max(1, Math.min(MAX_LEVEL, prefs.getInt("unlocked" + keySuffix, 1)));
            pickLevel = unlocked;
            level = pickLevel;
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            for (int i = 0; i < 5; i++) { homeDucks[i] = makeDuck(); homeDucks[i].pose = Toon.HAPPY; homeDucks[i].lookFront = true; }
            for (int i = 0; i < 8; i++) lanes[i] = new Lane();
            buildLanes();
            setFocusable(true);
        }

        private static Critter makeDuck() {
            Critter d = Critter.chick();
            d.body = 0xFFFFEB3B; d.belly = 0xFFFFF9C4; d.accent = 0xFFFF9800;
            d.rebuild();
            return d;
        }

        // ------------------------------------------------------------ 关卡

        private void buildLanes() {
            float sp = (1 + 0.11f * (level - 1)) * (baby ? 0.6f : 1f);
            for (int r = 0; r < ROWS; r++) laneByRow[r] = null;
            for (int i = 0; i < 8; i++) {
                Lane l = lanes[i];
                l.row = L_ROW[i]; l.dir = L_DIR[i]; l.kind = L_KIND[i]; l.river = l.kind >= K_LOG;
                l.speed = L_SPEED[i] * sp; l.k = 1; l.honkCool = 0;
                int n = L_COUNT[i];
                float len = L_LEN[i];
                if (l.river) {
                    float shrink = (baby ? 1.15f : Math.max(0.72f, 1 - 0.04f * (level - 1))) * tuneLog();
                    if (l.kind == K_LOG) len *= shrink;
                    else len = 90 * Math.max(2, Math.round(len / 90 * shrink));   // 荷叶一片 90 宽
                } else {
                    if (!baby) n = Math.min(5, n + (level - 1) / 3);
                    n = Math.max(1, Math.min(6, n + tuneCars()));
                }
                l.n = n;
                float spacing = SPAN / n;
                for (int j = 0; j < n; j++) {
                    l.len[j] = len;
                    l.x[j] = WRAP_L + j * spacing + spacing / 2 + (random.nextFloat() - 0.5f) * Math.max(0, spacing - len - 160) * 0.5f;
                    l.color[j] = CAR_COLORS[random.nextInt(CAR_COLORS.length)];
                }
                laneByRow[l.row] = l;
            }
        }

        private void respawnDuck() {
            row = START_ROW; dx = START_X; face = 0; hopping = false; bouncing = false; dead = false; deadKind = D_NONE;
            dipLane = null; dipT = 9;
            spawnT = 0; furthest = 0;
        }

        private void startLevel(int lv, boolean fresh) {
            level = lv;
            tuneAll();
            if (fresh) { maxLives = tunedLives(); score = 0; shownScore = 0; lives = maxLives; newRecord = false; hops = 0; }
            for (int i = 0; i < 5; i++) { nests[i] = false; nestT[i] = 0; }
            filled = 0;
            buildLanes();
            respawnDuck();
            ui.fx.clear();
            allDone = false;
            state = PLAY;
            levelPulse = 1;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            pop(W / 2, rowY(MID_ROW) + 10, "第 " + level + " 关", 0xFF1E88E5, 60);
        }

        private void levelClear() {
            state = CLEAR;
            cardT = -0.6f;
            score += 300 * level; scorePulse = 1;
            if (level < MAX_LEVEL) {
                if (level + 1 > unlocked) { unlocked = level + 1; prefs.edit().putInt("unlocked" + keySuffix, unlocked).apply(); }
            } else allDone = true;
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
            for (int i = 0; i < 5; i++) sparks(NEST_X[i], rowY(NEST_ROW), 10, Color.rgb(255, 235, 59));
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
            if (state == OVER || state == CLEAR) { state = TITLE; cardT = 0; pickLevel = Math.min(unlocked, level); level = pickLevel; buildLanes(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: hop(0); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: hop(1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: hop(2); return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT: hop(3); return true;
                }
                if (isOk(k)) { if (repeat == 0 && !hopping && !dead) { sound(Sfx.QUACK); duck.poke(); } return true; }   // OK：嘎嘎叫一声
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startLevel(pickLevel, true);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.3f) {
                    if (allDone) { state = TITLE; cardT = 0; pickLevel = unlocked; level = pickLevel; buildLanes(); }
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
                    else if (state == TITLE && pickLevel > 1) { pickLevel--; levelPulse = 1; sound(Sfx.CLICK); level = pickLevel; buildLanes(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && pickLevel < unlocked) { pickLevel++; levelPulse = 1; sound(Sfx.CLICK); level = pickLevel; buildLanes(); }
                    return true;
            }
            return false;
        }

        private static float colSnap(float x) { return 50 + COL * Math.round((x - 50) / COL); }

        private void hop(int d) {
            if (hopping || dead || spawnT < 0.25f) return;
            face = d;
            hopSide = d == 1 || d == 3;
            if (d == 1) faceFlipTarget = 1; else if (d == 3) faceFlipTarget = -1;
            int tr = row;
            float tx = dx;
            if (d == 0) tr = row - 1;
            else if (d == 2) tr = row + 1;
            else tx = dx + (d == 1 ? COL : -COL);
            if (tr > START_ROW) return;
            if (tx < 50 - 1 || tx > W - 50 + 1) { tx = Math.max(50, Math.min(W - 50, tx)); if (Math.abs(tx - dx) < 5) { duck.land(1); rig.land(1); sound(Sfx.BUMP); return; } }
            nestTarget = -1;
            if (tr == NEST_ROW) {   // 只能跳进空着的鸭窝，草丛那里跳不上去
                int bestI = -1; float bestD = 75;
                for (int i = 0; i < 5; i++) if (!nests[i] && Math.abs(NEST_X[i] - dx) < bestD) { bestD = Math.abs(NEST_X[i] - dx); bestI = i; }
                if (bestI < 0) { duck.land(1); rig.land(1); sound(Sfx.BUMP); return; }
                nestTarget = bestI; tx = NEST_X[bestI];
            } else if (!isRiver(tr)) tx = colSnap(tx);   // 落在路上或草地上：对齐到格子
            startHop(tr, tx, HOP_T, 28, false);
            sound(Sfx.HOP);
            hops++;
        }

        private void startHop(int tr, float tx, float dur, float arc, boolean bounce) {
            fromRow = row; toRow = tr; fromX = dx; toX = tx;
            fromJ = -1; fromP = 0;
            Lane fl = laneByRow[row];
            if (fl != null && fl.river && !dead) {
                fromJ = platformAt(fl, dx);
                if (fromJ >= 0 && fl.kind == K_PADS) fromP = padAt(fl, fromJ, dx);
            }
            hopT = 0; hopDur = dur; hopArc = arc; hopping = true; bouncing = bounce;
            duck.jump(1);
            rig.jump(1);
        }

        private boolean isRiver(int r) { return r >= 1 && r <= 4; }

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
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时游戏暂停
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            ui.fx.update(dt);
            updateDucks(dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 3);
            levelPulse = Math.max(0, levelPulse - dt * 3);
            nestPulse = Math.max(0, nestPulse - dt * 3);
            cardT = Math.min(1, cardT + dt / 0.4f);
            for (int i = 0; i < 5; i++) if (nests[i]) nestT[i] += dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            if (state == PAUSE || state == CLEAR || state == OVER) return;
            moveLanes(dt);
            dipT += dt;
            if (state != PLAY) return;
            spawnT += dt;

            if (dead) {
                deadT += dt;
                if (deadT >= 1.3f) {
                    lives--; heartPulse = 1;
                    if (lives <= 0) { lives = 0; gameOver(); return; }
                    respawnDuck();
                }
                return;
            }
            if (hopping) {
                hopT += dt;
                float t = Math.min(1, hopT / hopDur);
                float e = easeOutCubic(t);
                dx = fromX + (toX - fromX) * e;
                if (t >= 0.5f) row = toRow;   // 过半就算到了下一行
                if (t >= 1) {
                    hopping = false; row = toRow; dx = toX; duck.land(1); rig.land(1);
                    landed();
                    if (!hopping) bouncing = false;
                    if (dead || state != PLAY) return;
                }
            }
            // 站在木头 / 荷叶上：跟着漂
            if (!hopping && isRiver(row)) {
                Lane l = laneByRow[row];
                dx += l.dir * l.speed * tuneSpeed() * l.k * dt;
                int pj = platformAt(l, dx);
                if (pj < 0) { fall(); return; }
                if (l.kind == K_PADS) {   // 荷叶：慢慢挪到脚下那片叶子的正中间，别跨在两片叶子的缝上（只会更靠里，不会更危险）
                    float pc = l.x[pj] - l.len[pj] / 2 + 45 + padAt(l, pj, dx) * 90;
                    dx += (pc - dx) * Math.min(1, dt * 8);
                }
                if (dx < 30 || dx > W - 30) {
                    if (baby) { dx = Math.max(30, Math.min(W - 30, dx)); if (platformAt(l, dx) < 0) { fall(); return; } }
                    else { die(D_SWEPT); return; }
                }
            }
            // 被车碰到
            Lane rl = laneByRow[row];
            if (rl != null && !rl.river && !(hopping && hopT / hopDur < 0.5f)) {
                for (int j = 0; j < rl.n; j++) {
                    if (Math.abs(dx - rl.x[j]) < rl.len[j] / 2 + 20) { die(D_CAR); return; }
                }
            }
        }

        private void landed() {
            if (toRow == NEST_ROW && nestTarget >= 0) {
                nests[nestTarget] = true; nestT[nestTarget] = 0; filled++;
                int pts = 100 + 20 * level;
                score += pts; scorePulse = 1; nestPulse = 1;
                pop(NEST_X[nestTarget], rowY(NEST_ROW) - 20, "+" + pts, 0xFFFF9800, 46);
                pop(NEST_X[nestTarget], rowY(NEST_ROW) + 60, "到家啦！", 0xFF43A047, 40);
                sparks(NEST_X[nestTarget], rowY(NEST_ROW), 16, Color.rgb(255, 241, 118));
                sound(Sfx.NEST);
                if (filled >= 5) { levelClear(); return; }
                respawnDuck();
                return;
            }
            int prog = START_ROW - row;
            if (prog > furthest) { score += 10 * (prog - furthest); furthest = prog; scorePulse = 1; }
            if (isRiver(row)) {
                Lane l = laneByRow[row];
                int j = platformAt(l, dx);
                if (j < 0) fall();
                else {   // 稳稳落上去：脚下那块往下一沉、再弹回来
                    dipLane = l; dipJ = j; dipP = l.kind == K_PADS ? padAt(l, j, dx) : 0; dipT = 0;
                }
            }
        }

        private int platformAt(Lane l, float x) {
            for (int j = 0; j < l.n; j++) if (Math.abs(x - l.x[j]) <= l.len[j] / 2 - 4) return j;
            return -1;
        }

        /** 一串荷叶里，x 落在第几片上。 */
        private static int padAt(Lane l, int j, float x) {
            int m = Math.max(1, Math.round(l.len[j] / 90));
            int p = (int) Math.floor((x - (l.x[j] - l.len[j] / 2)) / 90);
            return Math.max(0, Math.min(m - 1, p));
        }

        private float logBob(Lane l, int j) { return (float) Math.sin(time * 2 + j + l.row) * 2; }

        private float padBob(int j, int p) { return (float) Math.sin(time * 2.4f + p + j) * 2.5f; }

        /** 落脚的下沉回弹：先沉下去约 5 像素，再轻轻往上弹一点，0.8 秒内停稳。 */
        private float dipNow() {
            if (dipT >= 0.8f) return 0;
            return 8 * (float) (Math.exp(-4.5 * dipT) * Math.sin(13 * dipT));
        }

        /** 第 j 根木头 / 第 j 串荷叶里第 p 片现在被踩得沉下去多少；同一串里旁边的荷叶跟着轻轻动。 */
        private float dipOf(Lane l, int j, int p) {
            if (dipLane != l || dipJ != j) return 0;
            float d = dipNow();
            return l.kind == K_PADS && p != dipP ? d * 0.3f : d;
        }

        /** 站在第 r 行、x 处时脚底的 y：河里会跟着木头 / 荷叶一起上下浮动。j、p 是脚下那块（j 小于 0 = 水里）。 */
        private float footY(int r, int j, int p) {
            float cy = rowY(r);
            Lane l = laneByRow[r];
            if (l == null || !l.river) return cy + LAND_FOOT;
            if (j < 0 || j >= l.n) return cy + WATER_FOOT;
            if (l.kind == K_LOG) return cy + LOG_FOOT + logBob(l, j) + dipOf(l, j, 0);
            return cy + PAD_FOOT + padBob(j, p) + dipOf(l, j, p);
        }

        private float footYAt(int r, float x) {
            Lane l = laneByRow[r];
            if (l == null || !l.river) return rowY(r) + LAND_FOOT;
            int j = platformAt(l, x);
            return footY(r, j, j >= 0 && l.kind == K_PADS ? padAt(l, j, x) : 0);
        }

        /** 掉进水里：普通模式少一条命；宝宝模式扑通一下弹回安全的地方。 */
        private void fall() {
            splash(dx, rowY(row));
            if (!baby) { die(D_WATER); return; }
            int safe = MID_ROW;
            if (bouncing) safe = MID_ROW;
            else if (!isRiver(fromRow)) safe = fromRow;
            else if (platformAt(laneByRow[fromRow], dx) >= 0) safe = fromRow;
            float tx = isRiver(safe) ? dx : colSnap(dx);
            sound(Sfx.SPLASH);
            pop(dx, rowY(row) - 30, "扑通～", 0xFF0288D1, 40);
            startHop(safe, tx, 0.42f, 60, true);
        }

        private void die(int kind) {
            dead = true; deadT = 0; deadKind = kind; hopping = false;
            deadFoot = shownFoot;   // 倒下时留在刚才画的位置，别跳一下
            if (kind == D_CAR) { duck.hurt(); rig.hurt(); }
            if (kind == D_WATER || kind == D_SWEPT) sound(Sfx.SPLASH);
            else { sound(Sfx.OUCH); sparks(dx, rowY(row), 10, Color.rgb(255, 235, 59)); }
            pop(dx, rowY(row) - 40, kind == D_CAR ? "哎呀，小心车车！" : kind == D_SWEPT ? "漂走啦～" : "扑通！", kind == D_CAR ? 0xFFE53935 : 0xFF0288D1, 40);
        }

        private void moveLanes(float dt) {
            for (Lane l : lanes) {
                // 宝宝模式：小鸭子站在车前面，整条车道慢慢停下来等它
                float target = 1;
                if (baby && !l.river && state == PLAY && !dead && duckInLane(l.row)) {
                    for (int j = 0; j < l.n; j++) {
                        float front = l.x[j] + l.dir * l.len[j] / 2;
                        float gap = (dx - front) * l.dir;   // 车头到小鸭子的距离（只看前方）
                        if (gap > -10 && gap < 170) { target = 0; break; }
                    }
                }
                if (target == 0 && l.k > 0.6f && l.honkCool <= 0) { sound(Sfx.HONK); l.honkCool = 3; }
                l.honkCool = Math.max(0, l.honkCool - dt);
                l.k += (target - l.k) * Math.min(1, dt * (target < l.k ? 6 : 2));   // 刹车快、起步慢
                float v = l.dir * l.speed * tuneSpeed() * l.k * dt;
                for (int j = 0; j < l.n; j++) {
                    l.x[j] += v;
                    if (l.dir > 0 && l.x[j] - l.len[j] / 2 > WRAP_R) l.x[j] -= SPAN;
                    if (l.dir < 0 && l.x[j] + l.len[j] / 2 < WRAP_L) l.x[j] += SPAN;
                }
            }
        }

        private boolean duckInLane(int r) { return row == r || (hopping && toRow == r); }

        private void splash(float x, float y) {
            ui.fx.burst(x, y, Color.rgb(129, 212, 250), 12, Ui.Fx.DOT);
        }

        private void sparks(float x, float y, int n, int color) {
            ui.fx.burst(x, y, color, n);
        }

        private void pop(float x, float y, String s, int color, float size) {
            ui.fx.text(x, y, s, color, size);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s = 1, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private static float rowY(int r) { return TOP + (r + 0.5f) * RH; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(129, 212, 250), Color.rgb(200, 230, 201), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawBackground(c);
            // 河面上慢慢流动的小波纹
            paint.setColor(Color.argb(70, 255, 255, 255));
            for (int r = 1; r <= 4; r++) {
                Lane l = laneByRow[r];
                for (int i = 0; i < 7; i++) {
                    float x = ((i * 260 + l.dir * time * l.speed * 0.5f) % 1820 + 1820) % 1820 - 110;
                    float y = rowY(r) + ((i % 2) * 2 - 1) * 16;
                    rect.set(X(x), Y(y - 2.5f), X(x + 60), Y(y + 2.5f));
                    c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                }
            }
            c.save();
            c.clipRect(X(0), Y(TOP), X(W), Y(TOP + ROWS * RH));
            for (Lane l : lanes) if (l.river) drawRiverLane(c, l);
            drawNests(c);
            boolean duckOnTop = !dead || deadKind == D_CAR;
            if (state != TITLE && !duckOnTop) drawDuck(c);
            for (Lane l : lanes) if (!l.river) drawRoadLane(c, l);
            if (state != TITLE && duckOnTop) drawDuck(c);
            c.restore();
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
            Tune.draw(c, w, h);
        }

        /** 草地、马路、河道画一次存进 Bitmap。 */
        private void drawBackground(Canvas c) {
            int bw = Math.max(1, Math.round(W * s)), bh = Math.max(1, Math.round(ROWS * RH * s));
            if (bgBmp == null || bgS != s) {
                if (bgBmp != null) bgBmp.recycle();
                bgBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                Canvas bc = new Canvas(bgBmp);
                bc.scale(s, s);
                if (art.fill(bc, "bg.jpg", 0, 0, W, ROWS * RH)) { bgS = s; c.drawBitmap(bgBmp, X(0), Y(TOP), null); return; }
                for (int r = 0; r < ROWS; r++) {
                    float t = r * RH;
                    if (r == NEST_ROW) {
                        paint.setColor(Color.rgb(85, 139, 47));
                        bc.drawRect(0, t, W, t + RH, paint);
                        paint.setColor(Color.rgb(104, 159, 56));   // 一团一团的草丛
                        for (int i = 0; i < 26; i++) bc.drawCircle(i * 64 + 20, t + 20 + (i % 2) * 10, 30, paint);
                    } else if (isRiver(r)) {
                        paint.setColor(r % 2 == 0 ? Color.rgb(79, 195, 247) : Color.rgb(41, 182, 246));
                        bc.drawRect(0, t, W, t + RH, paint);
                    } else if (r == MID_ROW || r == START_ROW) {
                        paint.setColor(Color.rgb(156, 204, 101));
                        bc.drawRect(0, t, W, t + RH, paint);
                        paint.setColor(Color.rgb(139, 195, 74));
                        bc.drawRect(0, t, W, t + 8, paint);
                        for (int i = 0; i < 18; i++) {   // 小花
                            float fx = (i * 389 + r * 97) % 1560 + 20, fy = t + 24 + (i * 53 % 34);
                            paint.setColor(i % 3 == 0 ? Color.WHITE : i % 3 == 1 ? Color.rgb(255, 245, 157) : Color.rgb(248, 187, 208));
                            for (int p = 0; p < 5; p++) {
                                double a = p * Math.PI * 2 / 5;
                                bc.drawCircle(fx + (float) Math.cos(a) * 6, fy + (float) Math.sin(a) * 6, 4.5f, paint);
                            }
                            paint.setColor(Color.rgb(255, 193, 7));
                            bc.drawCircle(fx, fy, 3.2f, paint);
                        }
                    } else {   // 马路
                        paint.setColor(Color.rgb(96, 109, 120));
                        bc.drawRect(0, t, W, t + RH, paint);
                        if (r != 6) {
                            paint.setColor(Color.argb(200, 255, 255, 255));
                            for (int i = 0; i < 20; i++) bc.drawRect(i * 90 + 10, t - 3, i * 90 + 60, t + 3, paint);
                        }
                    }
                }
                // 马路两边的路沿
                paint.setColor(Color.rgb(207, 216, 220));
                bc.drawRect(0, 6 * RH - 5, W, 6 * RH + 3, paint);
                bc.drawRect(0, 10 * RH - 3, W, 10 * RH + 5, paint);
                // 河岸
                paint.setColor(Color.rgb(188, 170, 164));
                bc.drawRect(0, RH - 4, W, RH + 2, paint);
                bc.drawRect(0, 5 * RH - 2, W, 5 * RH + 4, paint);
                bgS = s;
            }
            c.drawBitmap(bgBmp, X(0), Y(TOP), null);
        }

        /** 描边笔：先画一遍深色描边，再填色（和角色库同一个风格）。 */
        private void ol(float width) {
            paint.setColor(Toon.OUTLINE);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(width);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        private void fill(int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
        }

        private void drawNests(Canvas c) {
            for (int i = 0; i < 5; i++) {
                float cx = NEST_X[i], cy = rowY(NEST_ROW) + 6;
                if (art.has("nest_back.webp")) { drawNestArt(c, i, cx, cy); continue; }
                rect.set(X(cx - 46), Y(cy - 20), X(cx + 46), Y(cy + 26));
                ol(5 * s);
                c.drawOval(rect, paint);
                fill(Color.rgb(121, 85, 72));
                c.drawOval(rect, paint);
                paint.setColor(Color.rgb(161, 136, 127));
                rect.set(X(cx - 36), Y(cy - 14), X(cx + 36), Y(cy + 14));
                c.drawOval(rect, paint);
                paint.setColor(Color.rgb(93, 64, 55));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 * s);
                for (int k = -2; k <= 2; k++) c.drawLine(X(cx - 40 + k * 4), Y(cy + 4 + k * 3), X(cx + 40 + k * 4), Y(cy + 2 - k * 3), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(90, 255, 255, 255));
                rect.set(X(cx - 30), Y(cy - 17), X(cx - 6), Y(cy - 12));
                c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                if (nests[i]) {   // 住进去的小鸭子：弹一下，然后开心地摇摆
                    float k = easeOutBack(Math.min(1, nestT[i] / 0.4f));
                    c.save();
                    c.rotate((float) Math.sin(time * 3 + i) * 6, X(cx), Y(cy + 12));
                    homeDucks[i].draw(c, X(cx), Y(cy + 12), 66 * s * Math.max(0.01f, k));
                    c.restore();
                } else if (state == PLAY) {   // 空鸭窝：上面一颗小星星一闪一闪
                    float a = 0.4f + 0.4f * (float) Math.sin(time * 4 + i);
                    paint.setColor(Color.argb((int) (255 * a), 255, 241, 118));
                    ui.starRaw(c, X(cx), Y(cy - 32), 13 * s, 0, paint);
                }
            }
        }

        private static final float DUCK_ART = 92;   // 插画小鸭子整张画布的高（设计像素），身高约 84

        /** 插画鸭窝：后半圈 → 住进去的小鸭子 → 前半圈挡住它的下半身。 */
        private void drawNestArt(Canvas c, int i, float cx, float cy) {
            float sc = 100f / 220, l = cx - 120 * sc, t = cy + 26 - 150 * sc;
            art.fill(c, "nest_back.webp", X(l), Y(t), X(l + 240 * sc), Y(t + 160 * sc));
            if (nests[i]) {
                float k = easeOutBack(Math.min(1, nestT[i] / 0.4f));
                c.save();
                c.rotate((float) Math.sin(time * 3 + i) * 6, X(cx), Y(cy + 8));
                homeRigs[i].draw(c, art, X(cx), Y(cy + 8), DUCK_ART * 0.8f * s * Math.max(0.01f, k), 255);
                c.restore();
            }
            art.fill(c, "nest_front.webp", X(l), Y(t), X(l + 240 * sc), Y(t + 160 * sc));
            if (!nests[i] && state == PLAY) {
                float a = 0.4f + 0.4f * (float) Math.sin(time * 4 + i);
                paint.setColor(Color.argb((int) (255 * a), 255, 241, 118));
                ui.starRaw(c, X(cx), Y(cy - 32), 13 * s, 0, paint);
            }
        }

        /** 插画木头：三截拼起来（后端、中间按长度拉伸、带年轮的前端），年轮朝前进方向。 */
        private boolean drawLogArt(Canvas c, Lane l, float x, float len, float cy, float bob) {
            if (!art.has("log_m.webp")) return false;
            float sc = 0.5f, t = cy - 24 + bob - 16 * sc, b = t + 128 * sc, cap = 64 * sc;
            float L = x - len / 2, R = x + len / 2;
            c.save();
            if (l.dir < 0) c.scale(-1, 1, X(x), 0);
            art.fill(c, "log_l.webp", X(L), Y(t), X(L + cap), Y(b));
            art.fill(c, "log_m.webp", X(L + cap - 1), Y(t), X(R - cap + 1), Y(b));
            art.fill(c, "log_r.webp", X(R - cap), Y(t), X(R), Y(b));
            c.restore();
            return true;
        }

        private static String colorName(int col) {
            for (int i = 0; i < CAR_COLORS.length; i++) if (CAR_COLORS[i] == col) return Art.COLORS[i];
            return Art.COLORS[0];
        }

        private void drawRiverLane(Canvas c, Lane l) {
            float cy = rowY(l.row);
            if (dipLane == l && dipT < 0.6f && dipJ < l.n) {   // 落脚时水面荡开的一圈波纹（画在木头 / 荷叶下面）
                float t = dipT / 0.6f, e = easeOutCubic(t), x = l.x[dipJ], len = l.len[dipJ];
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth((5 - 3 * t) * s);
                paint.setColor(Color.argb((int) (170 * (1 - t)), 255, 255, 255));
                if (l.kind == K_LOG) {
                    float g = 4 + 18 * e;
                    rect.set(X(x - len / 2 - g), Y(cy - 24 - g * 0.6f), X(x + len / 2 + g), Y(cy + 26 + g * 0.6f));
                    c.drawRoundRect(rect, (24 + g) * s, (24 + g * 0.6f) * s, paint);
                } else {
                    float px = x - len / 2 + 45 + dipP * 90, rr = 42 + 26 * e;
                    rect.set(X(px - rr), Y(cy + 3 - rr * 0.8f), X(px + rr), Y(cy + 3 + rr * 0.8f));
                    c.drawOval(rect, paint);
                }
                paint.setStyle(Paint.Style.FILL);
            }
            for (int j = 0; j < l.n; j++) {
                float x = l.x[j], len = l.len[j];
                if (x + len / 2 < -20 || x - len / 2 > W + 20) continue;
                float bob = logBob(l, j) + dipOf(l, j, 0);   // 小鸭子站在上面时跟着同一个起伏走
                if (l.kind == K_LOG) {
                    paint.setColor(Color.argb(60, 0, 0, 0));
                    rect.set(X(x - len / 2 + 4), Y(cy - 20 + 8), X(x + len / 2 + 4), Y(cy + 24 + 8));
                    c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                    if (drawLogArt(c, l, x, len, cy, bob)) continue;
                    rect.set(X(x - len / 2), Y(cy - 24 + bob), X(x + len / 2), Y(cy + 24 + bob));
                    ol(5 * s);
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                    fill(Color.rgb(141, 110, 99));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                    paint.setColor(Color.rgb(121, 92, 82));
                    rect.set(X(x - len / 2), Y(cy + 6 + bob), X(x + len / 2), Y(cy + 24 + bob));
                    c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                    paint.setColor(Color.rgb(170, 145, 136));
                    rect.set(X(x - len / 2 + 10), Y(cy - 20 + bob), X(x + len / 2 - 10), Y(cy - 8 + bob));
                    c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    rect.set(X(x - len / 2 + 18), Y(cy - 18 + bob), X(x - len / 2 + 48), Y(cy - 13 + bob));
                    c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                    paint.setColor(Color.rgb(109, 76, 65));
                    for (float bx = x - len / 2 + 50; bx < x + len / 2 - 40; bx += 70) {
                        rect.set(X(bx), Y(cy + 2 + bob), X(bx + 30), Y(cy + 7 + bob));
                        c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                    }
                    // 木头一端的年轮
                    float ex = x + l.dir * (len / 2 - 14);
                    rect.set(X(ex - 12), Y(cy - 20 + bob), X(ex + 12), Y(cy + 20 + bob));
                    ol(3.5f * s);
                    c.drawOval(rect, paint);
                    fill(Color.rgb(215, 204, 200));
                    c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(161, 136, 127));
                    rect.set(X(ex - 6), Y(cy - 10 + bob), X(ex + 6), Y(cy + 10 + bob));
                    c.drawOval(rect, paint);
                } else {
                    int m = Math.round(len / 90);
                    for (int p = 0; p < m; p++) {
                        float px = x - len / 2 + 45 + p * 90, pb = padBob(j, p) + dipOf(l, j, p);
                        if (art.has("pad.webp")) {   // 插画荷叶：盘面约 76 宽，正好盖住原来那片圆叶子
                            float hw = 192 * 76f / 176 / 2;
                            art.fill(c, (j + p) % 4 == 1 ? "pad_flower.webp" : "pad.webp", X(px - hw), Y(cy + pb + 3 - hw), X(px + hw), Y(cy + pb + 3 + hw));
                            continue;
                        }
                        ol(5 * s);
                        c.drawCircle(X(px), Y(cy + pb + 3), 38 * s, paint);
                        fill(Color.rgb(56, 142, 60));
                        c.drawCircle(X(px), Y(cy + pb + 3), 38 * s, paint);
                        paint.setColor(Color.rgb(102, 187, 106));
                        rect.set(X(px - 38), Y(cy + pb - 38), X(px + 38), Y(cy + pb + 38));
                        c.drawArc(rect, 30 + p * 40, 320, true, paint);
                        paint.setColor(Color.argb(130, 255, 255, 255));
                        c.drawCircle(X(px - 14), Y(cy + pb - 16), 7 * s, paint);
                        if ((j + p) % 4 == 1) {   // 有的荷叶上开着小粉花
                            paint.setColor(Color.rgb(248, 187, 208));
                            for (int q = 0; q < 5; q++) {
                                double a = q * Math.PI * 2 / 5 + time * 0.5;
                                c.drawCircle(X(px + 14 + (float) Math.cos(a) * 7), Y(cy + pb + 8 + (float) Math.sin(a) * 7), 5 * s, paint);
                            }
                            paint.setColor(Color.rgb(255, 235, 59));
                            c.drawCircle(X(px + 14), Y(cy + pb + 8), 4 * s, paint);
                        }
                    }
                }
            }
        }

        private void drawRoadLane(Canvas c, Lane l) {
            float cy = rowY(l.row);
            for (int j = 0; j < l.n; j++) {
                float x = l.x[j], len = l.len[j];
                if (x + len / 2 < -20 || x - len / 2 > W + 20) continue;
                c.save();
                c.translate(X(x), Y(cy));
                c.scale(s * l.dir, s);   // 车头朝前进方向
                float jiggle = (float) Math.sin(time * 14 + j * 2) * 1.2f * l.k;
                c.translate(0, jiggle);
                float hl = len / 2, wr = 11;
                paint.setColor(Color.argb(60, 0, 0, 0));
                rect.set(-hl + 4, 14, hl + 4, 30);
                c.drawRoundRect(rect, 10, 10, paint);
                String an = (l.kind == K_TRUCK ? "truck_" : "car_") + colorName(l.color[j]) + ".webp";
                if (art.has(an)) {   // 插画车：车身左右正好是 len，轮子底贴在原来轮子底的位置
                    float cw = l.kind == K_TRUCK ? 480 : 260, sc = len / (cw - 12);
                    art.fill(c, an, -hl - 6 * sc, 29 - 132 * sc, hl + 6 * sc, 29 + 8 * sc);
                    c.restore();
                    continue;
                }
                // 先把轮子和车身整体描一圈深色边
                ol(9);
                c.drawCircle(-hl + 26, 18, wr, paint);
                c.drawCircle(hl - 26, 18, wr, paint);
                if (l.kind == K_TRUCK) {
                    c.drawCircle(-hl + 58, 18, wr, paint);
                    rect.set(-hl, -28, hl - 60, 16); c.drawRoundRect(rect, 10, 10, paint);
                    rect.set(hl - 64, -18, hl, 16); c.drawRoundRect(rect, 12, 12, paint);
                } else {
                    rect.set(-hl, -10, hl, 16); c.drawRoundRect(rect, 13, 13, paint);
                    rect.set(-hl * 0.55f, -30, hl * 0.4f, 0); c.drawRoundRect(rect, 14, 14, paint);
                }
                // 轮子
                fill(Color.rgb(55, 71, 79));
                c.drawCircle(-hl + 26, 18, wr, paint);
                c.drawCircle(hl - 26, 18, wr, paint);
                if (l.kind == K_TRUCK) c.drawCircle(-hl + 58, 18, wr, paint);
                paint.setColor(Color.rgb(176, 190, 197));
                c.drawCircle(-hl + 26, 18, 4, paint);
                c.drawCircle(hl - 26, 18, 4, paint);
                if (l.kind == K_TRUCK) c.drawCircle(-hl + 58, 18, 4, paint);
                int col = l.color[j], dark = Toon.dark(col, 0.82f);
                if (l.kind == K_TRUCK) {   // 小货车：后面一个大货箱，前面一个小车头
                    paint.setColor(Color.rgb(236, 239, 241));
                    rect.set(-hl, -28, hl - 60, 16);
                    c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(Color.rgb(207, 216, 220));
                    rect.set(-hl, 4, hl - 60, 16);
                    c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(col);
                    rect.set(-hl + 10, -6, hl - 70, 2);
                    c.drawRoundRect(rect, 4, 4, paint);
                    rect.set(hl - 64, -18, hl, 16);
                    c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(dark);
                    rect.set(hl - 64, 4, hl, 16);
                    c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(Color.rgb(179, 229, 252));
                    rect.set(hl - 40, -12, hl - 10, 0);
                    c.drawRoundRect(rect, 5, 5, paint);
                    paint.setColor(Color.argb(150, 255, 255, 255));
                    rect.set(-hl + 10, -22, -hl + 70, -17);
                    c.drawRoundRect(rect, 3, 3, paint);
                } else {   // 圆圆的小汽车
                    paint.setColor(col);
                    rect.set(-hl, -10, hl, 16);
                    c.drawRoundRect(rect, 13, 13, paint);
                    rect.set(-hl * 0.55f, -30, hl * 0.4f, 0);
                    c.drawRoundRect(rect, 14, 14, paint);
                    paint.setColor(dark);
                    rect.set(-hl, 5, hl, 16);
                    c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(Color.rgb(179, 229, 252));
                    rect.set(-hl * 0.45f, -24, -4, -6);
                    c.drawRoundRect(rect, 6, 6, paint);
                    rect.set(4, -24, hl * 0.32f, -6);
                    c.drawRoundRect(rect, 6, 6, paint);
                    paint.setColor(Color.argb(140, 255, 255, 255));
                    rect.set(-hl + 8, -6, hl - 20, -1);
                    c.drawRoundRect(rect, 3, 3, paint);
                    c.drawCircle(-hl * 0.35f, -19, 3, paint);
                }
                // 车灯像一只眼睛，停车等小鸭子时眨眨眼
                float blink = l.k < 0.3f ? (float) Math.abs(Math.sin(time * 3)) : 1;
                paint.setColor(Color.rgb(255, 249, 196));
                rect.set(hl - 13, 0 - 5 * blink, hl - 3, 0 + 5 * blink);
                c.drawOval(rect, paint);
                paint.setColor(Color.rgb(239, 83, 80));
                rect.set(-hl + 1, -2, -hl + 7, 6);
                c.drawRoundRect(rect, 2, 2, paint);
                c.restore();
            }
        }

        private void drawDuck(Canvas c) {
            float foot, x = dx, arcY = 0, k = 1, rot = 0;
            if (dead) foot = deadFoot;
            else if (hopping) {   // 跳：位置用 easeOutCubic，高度是一道弧线；起跳拉长、落地压扁交给角色库
                float t = Math.min(1, hopT / hopDur), e = easeOutCubic(t);
                // 脚底从起跳那块（草地 / 木头顶面 / 荷叶中间）平滑过渡到要落的那块，落地时正好踩在上面
                float f0 = footY(fromRow, fromJ, fromP), f1 = footYAt(toRow, toX);
                foot = f0 + (f1 - f0) * e;
                arcY = -(float) Math.sin(Math.PI * t) * hopArc;
            } else foot = footYAt(row, dx);   // 站着：跟着脚下的木头 / 荷叶一起浮、一起被踩得往下沉
            if (!dead) shownFoot = foot;
            float y = foot - LAND_FOOT;
            if (state == PLAY && spawnT < 0.4f && !dead) k = easeOutBack(Math.min(1, spawnT / 0.4f));
            float alpha = 1;
            if (dead) {
                float t = Math.min(1, deadT / 1.1f);
                if (deadKind == D_CAR) { rot = 540 * easeInCubic(t); k = 1 - 0.7f * easeInCubic(t); }
                else { k = 1 - 0.5f * easeInCubic(t); alpha = 1 - t; arcY = 10 * easeOutCubic(t); }
            }
            if (alpha <= 0.02f) return;
            paint.setColor(Color.argb((int) (60 * alpha), 0, 0, 0));
            float sh = 1 + arcY / 80f;
            rect.set(X(x - 26 * sh), Y(y + 20), X(x + 26 * sh), Y(y + 30));
            c.drawOval(rect, paint);
            float fx = X(x), fy = Y(y + arcY + 27);
            c.save();
            c.rotate(rot, fx, Y(y + arcY - 4));
            if (!rig.draw(c, art, fx, fy, DUCK_ART * s * Math.max(0.01f, k), (int) (255 * alpha))) {
                duck.alpha = alpha;
                duck.draw(c, fx, fy, 84 * s * Math.max(0.01f, k));
                duck.alpha = 1;
            }
            c.restore();
            if (dead && deadKind == D_CAR && deadT > 0.25f) {
                paint.setColor(Color.rgb(255, 235, 59));
                for (int i = 0; i < 3; i++) {
                    double an = time * 7 + i * Math.PI * 2 / 3;
                    ui.starRaw(c, X(x + (float) Math.cos(an) * 30), Y(y - 40 + (float) Math.sin(an) * 8), 11 * s, 0, paint);
                }
            }
        }

        /** 小鸭子的动作跟着游戏状态走。 */
        private void updateDucks(float dt) {
            int pose;
            if (state == TITLE || state == CLEAR) pose = Toon.HAPPY;
            else if (state == OVER) pose = Toon.SAD;
            else if (dead) pose = deadKind == D_CAR ? Toon.HURT : Toon.SAD;
            else if (hopping) pose = hopT / hopDur < 0.5f ? Toon.JUMP : Toon.FALL;
            else pose = Toon.IDLE;
            duck.pose = pose;
            duck.face = faceFlipTarget;
            duck.lookFront = state != PLAY || !hopSide;
            duck.update(dt);
            rig.update(dt, pose, state == PLAY && hopSide && !dead ? (int) faceFlipTarget : 0);   // 和代码画的那只一样：左右跳后保持侧面，前后跳转回正面
            for (int i = 0; i < 5; i++) if (nests[i]) { homeDucks[i].update(dt); homeRigs[i].update(dt, Toon.HAPPY, 0); }
        }

        // ------------------------------------------------------------ HUD

        /** 胶囊宽度按最长的样子算：数字变了也不左右晃。 */
        private float pw(String longest) {
            ui.text.setTextSize(36);
            return ui.text.measureText(longest) + 64 + 4 + 30;
        }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float y = 18, x = 24, gap = 12;
            float wa = pw("得分 88888"), wb = pw("最高 88888"), wl = pw("第 8 关");
            ui.pill(c, x, y, wa, "⭐", "得分 " + Math.round(shownScore), 0xFFFF9F43, scorePulse);
            x += wa + gap;
            ui.pill(c, x, y, wb, "🏆", "最高 " + best, 0xFFAB7BD6, 0);
            x += wb + gap;
            ui.pill(c, x, y, wl, "🚩", "第 " + level + " 关", 0xFF4CAF50, levelPulse);
            x += wl + gap;
            if (baby) ui.pill(c, x, y, pw("宝宝模式"), "👶", "宝宝模式", 0xFF7E8CE0, 0);
            float wh = pw("命 8"), wn = pw("8/5");
            ui.pill(c, W - 24 - wh, y, wh, "❤", "命 " + lives, 0xFFFF5C8A, heartPulse);
            ui.pill(c, W - 24 - wh - gap - wn, y, wn, "🐣", filled + "/5", 0xFF4FA3D9, nestPulse);
        }

        // ------------------------------------------------------------ 卡片

        private static final int CARD_INK = 0xFF6D5A63;

        private void drawCard(Canvas c) {
            float cw = 900, ch = 560;
            String title, sub, l1, hint;
            int tc = 0xFFFF7043, accent = 0xFFFFCA28;
            if (state == TITLE) {
                title = "小鸭过马路";
                sub = "◀  第 " + pickLevel + " 关  ▶";
                l1 = "方向键跳一格 · 躲开小汽车 · 踩着木头和荷叶过河";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "得分 " + score + " · 回家 " + filled + "/5";
                l1 = ""; hint = "按 OK 键继续";
            } else if (state == CLEAR) {
                title = allDone ? "全部通关！太厉害了！" : "五只小鸭都到家啦！"; tc = 0xFF43A047; accent = 0xFF66BB6A;
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = allDone ? "八关都过完啦" : "下一关车车和水流会快一点哦";
                hint = allDone ? "按 OK 键回到开始" : "按 OK 键去下一关";
            } else {
                title = "差一点点！"; accent = 0xFF4FA3D9;
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "已经有 " + filled + " 只小鸭到家 · 一共跳了 " + hops + " 下";
                hint = "真棒！按 OK 再来一次吧";
            }
            ui.beginCard(c, Math.max(0, cardT) * 0.4f, cw, ch, accent);
            float top = H / 2 - ch / 2, cx = W / 2;
            ui.title(c, title, cx, top + 105, 70, tc);
            float subK = state == TITLE ? 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI) : 1;
            c.save();
            c.scale(subK, subK, ui.X(cx), ui.Y(top + 170));
            ui.center(c, sub, cx, top + 170, 42, Toon.OUTLINE);
            c.restore();
            duck.alpha = 1;
            if (!rig.draw(c, art, ui.X(cx), ui.Y(top + 305), 120 * s * DUCK_ART / 84, 255)) duck.draw(c, ui.X(cx), ui.Y(top + 305), 120 * s);
            if (l1.length() > 0) ui.center(c, l1, cx, top + 350, 28, CARD_INK);
            ui.text.setTextSize(38);
            float bw = Math.max(300, ui.text.measureText(hint) + 90);
            float hk = 1 + 0.03f * (float) Math.sin(time * 4);
            c.save();
            c.scale(hk, hk, ui.X(cx), ui.Y(top + ch - 135));
            ui.button(c, cx, top + ch - 135, bw, 80, hint, 0xFF4CAF50, 1);
            c.restore();
            String mu = "▲ 音乐 " + (musicOn ? "开" : "关"), so = "▼ 音效 " + (soundOn ? "开" : "关");
            if (state == PAUSE) ui.hints(c, top + ch - 48, "◀ 重新开始这一关", mu, so, "返回 退出");
            else if (state == TITLE) ui.hints(c, top + ch - 48, "◀ ▶ 选关", mu, so);
            else ui.hints(c, top + ch - 48, mu, so);
            ui.endCard(c);
        }
    }
}
