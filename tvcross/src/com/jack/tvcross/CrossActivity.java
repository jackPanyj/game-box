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
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star, drop; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Lane[] lanes = new Lane[8];
        private final Lane[] laneByRow = new Lane[ROWS];
        private final boolean[] nests = new boolean[5];
        private final float[] nestT = new float[5];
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
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, allDone;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String keySuffix = baby ? "_baby" : "";
        private final int maxLives = baby ? 7 : 4;

        private int state = TITLE, score, best, level = 1, pickLevel = 1, unlocked, lives, filled, furthest, hops;
        private float time, cardT, scorePulse, heartPulse, levelPulse, nestPulse, shownScore;
        // 小鸭子
        private int row = START_ROW, face = 0, fromRow, toRow, deadKind;
        private float dx = START_X, fromX, toX, hopT = -1, hopDur = HOP_T, hopArc = 28, land, spawnT, deadT, faceFlip = 1, faceFlipTarget = 1;
        private boolean hopping, bouncing, dead;
        private int nestTarget = -1;
        private Shader bg;
        private int shaderH = -1;
        private Bitmap bgBmp;
        private float bgS = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("cross", Context.MODE_PRIVATE);
            best = prefs.getInt("best" + keySuffix, 0);
            unlocked = Math.max(1, Math.min(MAX_LEVEL, prefs.getInt("unlocked" + keySuffix, 1)));
            pickLevel = unlocked;
            level = pickLevel;
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 8; i++) lanes[i] = new Lane();
            buildLanes();
            setFocusable(true);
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
                    float shrink = baby ? 1.15f : Math.max(0.72f, 1 - 0.04f * (level - 1));
                    if (l.kind == K_LOG) len *= shrink;
                    else len = 90 * Math.max(2, Math.round(len / 90 * shrink));   // 荷叶一片 90 宽
                } else if (!baby) n = Math.min(5, n + (level - 1) / 3);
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
            spawnT = 0; furthest = 0; land = 0;
        }

        private void startLevel(int lv, boolean fresh) {
            level = lv;
            if (fresh) { score = 0; shownScore = 0; lives = maxLives; newRecord = false; hops = 0; }
            for (int i = 0; i < 5; i++) { nests[i] = false; nestT[i] = 0; }
            filled = 0;
            buildLanes();
            respawnDuck();
            bits.clear(); pops.clear();
            allDone = false;
            state = PLAY;
            levelPulse = 1;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            pop(W / 2, rowY(MID_ROW) + 10, "第 " + level + " 关", Color.WHITE, 60);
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
                if (isOk(k)) { if (repeat == 0 && !hopping && !dead) { sound(Sfx.QUACK); land = 1; } return true; }   // OK：嘎嘎叫一声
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
            if (d == 1) faceFlipTarget = 1; else if (d == 3) faceFlipTarget = -1;
            int tr = row;
            float tx = dx;
            if (d == 0) tr = row - 1;
            else if (d == 2) tr = row + 1;
            else tx = dx + (d == 1 ? COL : -COL);
            if (tr > START_ROW) return;
            if (tx < 50 - 1 || tx > W - 50 + 1) { tx = Math.max(50, Math.min(W - 50, tx)); if (Math.abs(tx - dx) < 5) { land = 1; sound(Sfx.BUMP); return; } }
            nestTarget = -1;
            if (tr == NEST_ROW) {   // 只能跳进空着的鸭窝，草丛那里跳不上去
                int bestI = -1; float bestD = 75;
                for (int i = 0; i < 5; i++) if (!nests[i] && Math.abs(NEST_X[i] - dx) < bestD) { bestD = Math.abs(NEST_X[i] - dx); bestI = i; }
                if (bestI < 0) { land = 1; sound(Sfx.BUMP); return; }
                nestTarget = bestI; tx = NEST_X[bestI];
            } else if (!isRiver(tr)) tx = colSnap(tx);   // 落在路上或草地上：对齐到格子
            startHop(tr, tx, HOP_T, 28, false);
            sound(Sfx.HOP);
            hops++;
        }

        private void startHop(int tr, float tx, float dur, float arc, boolean bounce) {
            fromRow = row; toRow = tr; fromX = dx; toX = tx;
            hopT = 0; hopDur = dur; hopArc = arc; hopping = true; bouncing = bounce;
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
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += (b.drop ? 1400 : 700) * dt; if (b.life <= 0) it.remove();
            }
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 3);
            levelPulse = Math.max(0, levelPulse - dt * 3);
            nestPulse = Math.max(0, nestPulse - dt * 3);
            land = Math.max(0, land - dt * 5);
            cardT = Math.min(1, cardT + dt / 0.4f);
            faceFlip += (faceFlipTarget - faceFlip) * Math.min(1, dt * 14);   // 转身也是缓动的
            for (int i = 0; i < 5; i++) if (nests[i]) nestT[i] += dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            if (state == PAUSE || state == CLEAR || state == OVER) return;
            moveLanes(dt);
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
                    hopping = false; row = toRow; dx = toX; land = 1;
                    landed();
                    if (!hopping) bouncing = false;
                    if (dead || state != PLAY) return;
                }
            }
            // 站在木头 / 荷叶上：跟着漂
            if (!hopping && isRiver(row)) {
                Lane l = laneByRow[row];
                dx += l.dir * l.speed * l.k * dt;
                if (platformAt(l, dx) < 0) { fall(); return; }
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
                pop(NEST_X[nestTarget], rowY(NEST_ROW) - 20, "+" + pts, Color.rgb(255, 235, 59), 46);
                pop(NEST_X[nestTarget], rowY(NEST_ROW) + 60, "到家啦！", Color.WHITE, 40);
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
                if (platformAt(l, dx) < 0) fall();
            }
        }

        private int platformAt(Lane l, float x) {
            for (int j = 0; j < l.n; j++) if (Math.abs(x - l.x[j]) <= l.len[j] / 2 - 4) return j;
            return -1;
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
            pop(dx, rowY(row) - 30, "扑通～", Color.rgb(129, 212, 250), 40);
            startHop(safe, tx, 0.42f, 60, true);
        }

        private void die(int kind) {
            dead = true; deadT = 0; deadKind = kind; hopping = false;
            if (kind == D_WATER || kind == D_SWEPT) sound(Sfx.SPLASH);
            else { sound(Sfx.OUCH); sparks(dx, rowY(row), 10, Color.rgb(255, 235, 59)); }
            pop(dx, rowY(row) - 40, kind == D_CAR ? "哎呀，小心车车！" : kind == D_SWEPT ? "漂走啦～" : "扑通！", Color.WHITE, 40);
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
                float v = l.dir * l.speed * l.k * dt;
                for (int j = 0; j < l.n; j++) {
                    l.x[j] += v;
                    if (l.dir > 0 && l.x[j] - l.len[j] / 2 > WRAP_R) l.x[j] -= SPAN;
                    if (l.dir < 0 && l.x[j] + l.len[j] / 2 < WRAP_L) l.x[j] += SPAN;
                }
            }
        }

        private boolean duckInLane(int r) { return row == r || (hopping && toRow == r); }

        private void splash(float x, float y) {
            for (int i = 0; i < 12 && bits.size() < 200; i++) {
                Bit b = new Bit();
                b.x = x + (random.nextFloat() - 0.5f) * 30; b.y = y;
                b.vx = (random.nextFloat() - 0.5f) * 260; b.vy = -250 - random.nextFloat() * 300;
                b.max = b.life = 0.5f + random.nextFloat() * 0.3f; b.color = Color.rgb(179, 229, 252); b.drop = true;
                bits.add(b);
            }
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 300;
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
        private static float rowY(int r) { return TOP + (r + 0.5f) * RH; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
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
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        /** 草地、马路、河道画一次存进 Bitmap。 */
        private void drawBackground(Canvas c) {
            int bw = Math.max(1, Math.round(W * s)), bh = Math.max(1, Math.round(ROWS * RH * s));
            if (bgBmp == null || bgS != s) {
                if (bgBmp != null) bgBmp.recycle();
                bgBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                Canvas bc = new Canvas(bgBmp);
                bc.scale(s, s);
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

        private void drawNests(Canvas c) {
            for (int i = 0; i < 5; i++) {
                float cx = NEST_X[i], cy = rowY(NEST_ROW) + 6;
                paint.setColor(Color.rgb(121, 85, 72));
                rect.set(X(cx - 46), Y(cy - 20), X(cx + 46), Y(cy + 26));
                c.drawOval(rect, paint);
                paint.setColor(Color.rgb(161, 136, 127));
                rect.set(X(cx - 36), Y(cy - 14), X(cx + 36), Y(cy + 14));
                c.drawOval(rect, paint);
                paint.setColor(Color.rgb(93, 64, 55));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 * s);
                for (int k = -2; k <= 2; k++) c.drawLine(X(cx - 40 + k * 4), Y(cy + 4 + k * 3), X(cx + 40 + k * 4), Y(cy + 2 - k * 3), paint);
                paint.setStyle(Paint.Style.FILL);
                if (nests[i]) {   // 住进去的小鸭子：弹一下，然后开心地摇摆
                    float k = easeOutBack(Math.min(1, nestT[i] / 0.4f));
                    c.save();
                    c.translate(X(cx), Y(cy - 8));
                    c.rotate((float) Math.sin(time * 3 + i) * 6);
                    c.scale(s * k * 0.85f, s * k * 0.85f);
                    duckShape(c, 1, true, false);
                    c.restore();
                } else if (state == PLAY) {   // 空鸭窝：上面一颗小星星一闪一闪
                    float a = 0.4f + 0.4f * (float) Math.sin(time * 4 + i);
                    text.setTextSize(26 * s);
                    text.setColor(Color.argb((int) (255 * a), 255, 241, 118));
                    c.drawText("★", X(cx), Y(cy - 24), text);
                }
            }
        }

        private void drawRiverLane(Canvas c, Lane l) {
            float cy = rowY(l.row);
            for (int j = 0; j < l.n; j++) {
                float x = l.x[j], len = l.len[j];
                if (x + len / 2 < -20 || x - len / 2 > W + 20) continue;
                float bob = (float) Math.sin(time * 2 + j + l.row) * 2;
                if (l.kind == K_LOG) {
                    paint.setColor(Color.argb(60, 0, 0, 0));
                    rect.set(X(x - len / 2 + 4), Y(cy - 20 + 8), X(x + len / 2 + 4), Y(cy + 24 + 8));
                    c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                    paint.setColor(Color.rgb(141, 110, 99));
                    rect.set(X(x - len / 2), Y(cy - 24 + bob), X(x + len / 2), Y(cy + 24 + bob));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                    paint.setColor(Color.rgb(161, 136, 127));
                    rect.set(X(x - len / 2 + 10), Y(cy - 20 + bob), X(x + len / 2 - 10), Y(cy - 8 + bob));
                    c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                    paint.setColor(Color.rgb(109, 76, 65));
                    for (float bx = x - len / 2 + 50; bx < x + len / 2 - 40; bx += 70) {
                        rect.set(X(bx), Y(cy + 2 + bob), X(bx + 30), Y(cy + 7 + bob));
                        c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                    }
                    // 木头一端的年轮
                    float ex = x + l.dir * (len / 2 - 14);
                    paint.setColor(Color.rgb(215, 204, 200));
                    rect.set(X(ex - 12), Y(cy - 20 + bob), X(ex + 12), Y(cy + 20 + bob));
                    c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(161, 136, 127));
                    rect.set(X(ex - 6), Y(cy - 10 + bob), X(ex + 6), Y(cy + 10 + bob));
                    c.drawOval(rect, paint);
                } else {
                    int m = Math.round(len / 90);
                    for (int p = 0; p < m; p++) {
                        float px = x - len / 2 + 45 + p * 90, pb = (float) Math.sin(time * 2.4f + p + j) * 2.5f;
                        paint.setColor(Color.rgb(56, 142, 60));
                        c.drawCircle(X(px), Y(cy + pb + 3), 38 * s, paint);
                        paint.setColor(Color.rgb(102, 187, 106));
                        rect.set(X(px - 38), Y(cy + pb - 38), X(px + 38), Y(cy + pb + 38));
                        c.drawArc(rect, 30 + p * 40, 320, true, paint);
                        paint.setColor(Color.rgb(129, 199, 132));
                        c.drawCircle(X(px - 10), Y(cy + pb - 10), 8 * s, paint);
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
                float hl = len / 2;
                paint.setColor(Color.argb(60, 0, 0, 0));
                rect.set(-hl + 4, 14, hl + 4, 30);
                c.drawRoundRect(rect, 10, 10, paint);
                // 轮子
                paint.setColor(Color.rgb(55, 71, 79));
                float wr = 11;
                c.drawCircle(-hl + 26, 18, wr, paint);
                c.drawCircle(hl - 26, 18, wr, paint);
                if (l.kind == K_TRUCK) c.drawCircle(-hl + 58, 18, wr, paint);
                paint.setColor(Color.rgb(176, 190, 197));
                c.drawCircle(-hl + 26, 18, 4, paint);
                c.drawCircle(hl - 26, 18, 4, paint);
                if (l.kind == K_TRUCK) {   // 小货车：后面一个大货箱，前面一个小车头
                    paint.setColor(Color.rgb(236, 239, 241));
                    rect.set(-hl, -28, hl - 60, 16);
                    c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(l.color[j]);
                    rect.set(-hl + 10, -6, hl - 70, 2);
                    c.drawRoundRect(rect, 4, 4, paint);
                    rect.set(hl - 64, -18, hl, 16);
                    c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(Color.rgb(179, 229, 252));
                    rect.set(hl - 40, -12, hl - 10, 0);
                    c.drawRoundRect(rect, 5, 5, paint);
                } else {   // 圆圆的小汽车
                    paint.setColor(l.color[j]);
                    rect.set(-hl, -10, hl, 16);
                    c.drawRoundRect(rect, 13, 13, paint);
                    rect.set(-hl * 0.55f, -30, hl * 0.4f, 0);
                    c.drawRoundRect(rect, 14, 14, paint);
                    paint.setColor(Color.rgb(179, 229, 252));
                    rect.set(-hl * 0.45f, -24, -4, -6);
                    c.drawRoundRect(rect, 6, 6, paint);
                    rect.set(4, -24, hl * 0.32f, -6);
                    c.drawRoundRect(rect, 6, 6, paint);
                    paint.setColor(Color.argb(110, 255, 255, 255));
                    rect.set(-hl + 8, -6, hl - 20, -1);
                    c.drawRoundRect(rect, 3, 3, paint);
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
            float y = rowY(row), x = dx, arcY = 0, k = 1, rot = 0, sq = land * 0.16f;
            if (hopping) {   // 跳：位置用 easeOutCubic，高度是一道弧线，起跳拉长、落地压扁
                float t = Math.min(1, hopT / hopDur);
                float fy = rowY(fromRow), ty = rowY(toRow);
                y = fy + (ty - fy) * easeOutCubic(t);
                arcY = -(float) Math.sin(Math.PI * t) * hopArc;
                sq = -0.12f * (float) Math.sin(Math.PI * t);
            }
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
            c.save();
            c.translate(X(x), Y(y + arcY + 6));
            c.rotate(rot);
            c.scale(s * k * (1 + sq), s * k * (1 - sq));
            if (alpha < 1) c.saveLayerAlpha(-60, -80, 60, 60, (int) (255 * alpha));
            duckShape(c, faceFlip, false, dead && deadKind == D_CAR);
            if (alpha < 1) c.restore();
            c.restore();
            if (dead && deadKind == D_CAR && deadT > 0.25f) {
                for (int i = 0; i < 3; i++) {
                    double an = time * 7 + i * Math.PI * 2 / 3;
                    text.setTextSize(22 * s);
                    text.setColor(Color.rgb(255, 235, 59));
                    c.drawText("★", X(x + (float) Math.cos(an) * 30), Y(y - 34 + (float) Math.sin(an) * 8), text);
                }
            }
        }

        /** 小鸭子：原点在身体中间偏下。flip = 1 朝右，-1 朝左（中间值时是转身动画）。 */
        private void duckShape(Canvas c, float flip, boolean happy, boolean dizzy) {
            c.save();
            c.scale(flip, 1);
            // 身体
            paint.setColor(Color.rgb(255, 235, 59));
            rect.set(-26, -18, 24, 18);
            c.drawOval(rect, paint);
            // 小尾巴
            path.reset(); path.moveTo(-22, -6); path.lineTo(-34, -16); path.lineTo(-24, 6); path.close();
            c.drawPath(path, paint);
            // 头
            c.drawCircle(10, -26, 16, paint);
            paint.setColor(Color.rgb(255, 249, 196));
            c.drawCircle(5, -31, 5, paint);
            // 翅膀
            paint.setColor(Color.rgb(253, 216, 53));
            float flap = (float) Math.sin(time * (happy ? 10 : 4)) * (happy ? 12 : 4);
            c.save();
            c.rotate(flap, -6, -2);
            rect.set(-16, -8, 6, 8);
            c.drawOval(rect, paint);
            c.restore();
            // 嘴巴
            paint.setColor(Color.rgb(255, 152, 0));
            rect.set(20, -26, 36, -17);
            c.drawRoundRect(rect, 5, 5, paint);
            // 眼睛
            if (dizzy) {
                paint.setColor(Color.rgb(62, 39, 35));
                paint.setStrokeWidth(2.5f);
                c.drawLine(10, -33, 18, -26, paint);
                c.drawLine(18, -33, 10, -26, paint);
            } else if (happy) {
                paint.setColor(Color.rgb(62, 39, 35));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.5f);
                rect.set(9, -33, 19, -25);
                c.drawArc(rect, 180, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                paint.setColor(Color.rgb(62, 39, 35));
                c.drawCircle(15, -29, 3.6f, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(16, -30.5f, 1.3f, paint);
            }
            paint.setColor(Color.argb(150, 255, 138, 128));
            c.drawCircle(8, -20, 4, paint);
            // 小脚丫
            paint.setColor(Color.rgb(255, 152, 0));
            rect.set(-10, 15, 2, 21); c.drawRoundRect(rect, 3, 3, paint);
            rect.set(4, 15, 16, 21); c.drawRoundRect(rect, 3, 3, paint);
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
            float size = 34 * s, cy = Y(50), left = X(40), right = X(W - 40);
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best, lv = "第 " + level + " 关";
            float wa = Math.max(pw("得分 88888", size), pw(a, size)), wb = Math.max(pw("最高 88888", size), pw(b, size));
            float wl = pw("第 8 关", size);
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            pill(c, left + wa + wb + size * 1.2f + wl / 2, cy, lv, size, Color.rgb(178, 255, 89), 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI), wl);
            float x = left + wa + wb + wl + size * 1.8f;
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, x + wbb / 2, cy, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
            String hs = "❤ " + lives, ns = "🐣 " + filled + "/5";
            float wh = Math.max(pw("❤ 8", size), pw(hs, size)), wn = Math.max(pw("🐣 8/5", size), pw(ns, size));
            pill(c, right - wh / 2, cy, hs, size, Color.rgb(239, 83, 80), 1 + 0.08f * (float) Math.sin(heartPulse * Math.PI), wh);
            pill(c, right - wh - size * 0.6f - wn / 2, cy, ns, size, Color.rgb(255, 241, 118), 1 + 0.08f * (float) Math.sin(nestPulse * Math.PI), wn);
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
            paint.setColor(Color.argb(240, 27, 77, 62));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, hint;
            int tc = Color.rgb(255, 235, 59);
            if (state == TITLE) {
                title = "小鸭过马路";
                sub = "◀  第 " + pickLevel + " 关  ▶";
                l1 = "方向键跳一格 · 躲开小汽车 · 踩着木头和荷叶过河";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "得分 " + score + " · 回家 " + filled + "/5";
                l1 = "◀ 重新开始这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == CLEAR) {
                title = allDone ? "全部通关！太厉害了！" : "五只小鸭都到家啦！"; tc = Color.rgb(178, 255, 89);
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = allDone ? "八关都过完啦" : "下一关车车和水流会快一点哦";
                hint = allDone ? "按 OK 键回到开始" : "按 OK 键去下一关";
            } else {
                title = "差一点点！"; tc = Color.WHITE;
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "已经有 " + filled + " 只小鸭到家 · 一共跳了 " + hops + " 下";
                hint = "真棒！按 OK 再来一次吧";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(76 * s);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.WHITE);
            float subK = state == TITLE ? 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI) : 1;
            text.setTextSize(42 * s * subK);
            c.drawText(sub, cx, y + ch * 0.36f, text);
            if (state == TITLE) {   // 示范：小鸭子原地一跳一跳
                float ht = (time % 1.0f) / 0.4f;
                float arc = ht < 1 ? (float) Math.sin(Math.PI * ht) * 26 : 0;
                float sq = ht < 1 ? -0.12f * (float) Math.sin(Math.PI * ht) : (ht < 1.4f ? 0.14f * (1 - (ht - 1) / 0.4f) : 0);
                c.save();
                c.translate(cx, y + ch * 0.55f - arc * s);
                c.scale(s * 1.3f * (1 + sq), s * 1.3f * (1 - sq));
                duckShape(c, 1, false, false);
                c.restore();
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * (state == TITLE ? 0.68f : 0.52f), text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.78f, text);
            text.setColor(Color.rgb(255, 235, 59));
            text.setTextSize(40 * s);
            c.drawText(hint, cx, y + ch * 0.91f, text);
            c.restore();
        }
    }
}
