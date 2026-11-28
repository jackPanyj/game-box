package com.jack.tvgarden;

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
 * 花园保卫战：5 行 × 9 列的小花园，一波波搞怪小虫从右边爬过来，种下小植物把它们挡住。
 * - 莓果丛会结出能量果，能量果自己飞到左上角的能量罐里；种植物要花能量。
 * - 方向键移动花园里的光标，OK 种下当前卡片；光标在最上面一行时按 ▲ 跳到卡片栏，◀ ▶ 选卡片，▼ / OK 回到花园。
 * - 种子炮打种子，胖胖墙很耐啃，雪花花让小虫变慢，炸弹莓把周围 3×3 的小虫都变成星星；铲子可以把植物铲掉。
 * - 每行最左边有一个滚滚木，小虫走到头时它会滚出去把这一行清空（每关每行一次）。
 * - 8 关，逐关解锁新植物；过关按剩下的滚滚木给 1～3 颗星。
 * 宝宝模式：开局能量更多、能量果结得更快、小虫更少更慢，滚滚木用完 20 秒后会长回来。
 */
public class GardenActivity extends Activity {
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
        private static final float W = 1600, H = 900, GX = 250, GY = 206, CW = 146, CH = 136;
        private static final int ROWS = 5, COLS = 9, LEVELS = 8;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3, WIN = 4;
        // 植物
        private static final int BERRY = 0, POPPER = 1, WALL = 2, ICE = 3, BOMB = 4, SHOVEL = 5;
        private static final int[] COST = {50, 100, 50, 150, 150, 0};
        private static final float[] CD = {7.5f, 7.5f, 20, 10, 28, 0};
        private static final float[] PHP = {300, 300, 2600, 300, 99999, 0};
        private static final String[] PNAME = {"莓果丛", "种子炮", "胖胖墙", "雪花花", "炸弹莓", "铲子"};
        // 小虫
        private static final int SLIME = 0, HOPPER = 1, SHELL = 2, BIG = 3;
        private static final float[] BHP = {180, 130, 480, 1000};
        private static final float[] BSPEED = {22, 38, 18, 13};
        private static final float[] BITE = {45, 35, 45, 80};
        // 关卡：小虫总数、出虫间隔（开头 → 结尾）、四种小虫的比例、能用的植物数
        private static final int[] LV_TOTAL = {6, 9, 12, 14, 16, 18, 21, 25};
        private static final float[] LV_I0 = {18, 15, 13, 12, 11, 10, 9, 8.5f};
        private static final float[] LV_I1 = {12, 9, 8, 7, 6, 5.5f, 5, 4.5f};
        private static final int[][] LV_MIX = {{1, 0, 0, 0}, {3, 1, 0, 0}, {3, 1, 1, 0}, {3, 2, 2, 0}, {3, 2, 2, 1}, {2, 2, 2, 1}, {2, 2, 3, 1}, {2, 2, 3, 2}};
        private static final int[] LV_CARDS = {2, 3, 4, 4, 5, 5, 5, 5};
        private static final float ENX = 130, ENY = 96;   // 能量罐的位置（能量果飞向这里）
        private static final float ROLL_T = 2.4f;

        static final class Plant { int kind; float hp, max, t, age, hurt, shot, fuse; }
        static final class Bug { int kind, row; float x, hp, max, speed, slow, flash, die = -1, phase; boolean eating; }
        static final class Seed { int row; float x, age; boolean ice; }
        static final class Drop { float x, y, x0, y0, ty, t; int phase; }   // 0 从天上落下 1 从莓果丛弹出 2 停一下 3 飞向能量罐
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }
        static final class Ring { float x, y, age, life, r; int color; }

        private final Plant[][] grid = new Plant[ROWS][COLS];
        private final ArrayList<Bug> bugs = new ArrayList<>();
        private final ArrayList<Seed> seeds = new ArrayList<>();
        private final ArrayList<Drop> drops = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Ring> rings = new ArrayList<>();
        private final ArrayList<Bit> bitPool = new ArrayList<>();
        private final ArrayList<Seed> seedPool = new ArrayList<>();
        private final int[] rollState = new int[ROWS];   // 0 待命 1 正在滚 2 用掉了
        private final float[] rollX = new float[ROWS], rollT = new float[ROWS], rollBack = new float[ROWS], rollAppear = new float[ROWS];
        private final float[] cdLeft = new float[6], cardLift = new float[6], cardShake = new float[6];
        private final int[] stars = new int[LEVELS];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;

        private final boolean baby = KidCare.baby();
        private final String sfxKey = baby ? "_baby" : "";
        private long lastFrame;

        private int state = TITLE, level, levelSel, unlocked, curR = 2, curC = 1, sel, energy, spawned, total, finalStart, rollersLeft, winStars;
        private boolean focusBar, finalWave, lastLevelDone;
        private float time, cardT, shownEnergy, energyPulse, energyShake, curX, curY, barGlow;
        private float spawnT, skyT, bannerT = 9, winDelay = -1, shownProg, lvT;
        private Shader sky, lawnShade;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("garden", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.max(0, Math.min(LEVELS - 1, prefs.getInt("unlock" + sfxKey, 0)));
            for (int i = 0; i < LEVELS; i++) stars[i] = prefs.getInt("star" + i + sfxKey, 0);
            levelSel = unlocked;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，数字变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            curX = colX(curC); curY = rowY(curR);
            setFocusable(true);
        }

        private static float colX(int c) { return GX + c * CW + CW / 2; }
        private static float rowY(int r) { return GY + r * CH + CH / 2; }
        private int cardCount() { return LV_CARDS[level] + 1; }
        private int cardKind(int i) { return i < LV_CARDS[level] ? i : SHOVEL; }

        // ------------------------------------------------------------ 流程

        private void startLevel(int lv) {
            level = lv;
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) grid[r][c] = null;
                rollState[r] = 0; rollX[r] = GX - 50; rollT[r] = 0; rollBack[r] = 0; rollAppear[r] = 1;
            }
            bugs.clear(); seeds.clear(); drops.clear(); bits.clear(); pops.clear(); rings.clear();
            for (int i = 0; i < 6; i++) { cdLeft[i] = 0; cardLift[i] = 0; cardShake[i] = 0; }
            energy = (lv == 0 ? 150 : 150 + 25 * Math.min(4, lv)) + (baby ? 150 : 0);
            shownEnergy = energy;
            total = baby ? Math.max(4, Math.round(LV_TOTAL[lv] * 0.6f)) : LV_TOTAL[lv];
            finalStart = total - (int) Math.ceil(total * 0.3f);
            spawned = 0; finalWave = false; bannerT = 9; winDelay = -1; shownProg = 0; lvT = 0;
            spawnT = baby ? 26 : 20;
            skyT = 4;
            sel = 0; focusBar = false; curR = 2; curC = 1;
            rollersLeft = ROWS;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void lose() {
            state = OVER; cardT = -0.4f;
            if (music != null) music.pause();
            sound(Sfx.LOSE);
        }

        private void win() {
            state = WIN; cardT = -0.2f;
            winStars = rollersLeft >= ROWS ? 3 : rollersLeft >= 3 ? 2 : 1;
            SharedPreferences.Editor ed = prefs.edit();
            if (winStars > stars[level]) { stars[level] = winStars; ed.putInt("star" + level + sfxKey, winStars); }
            lastLevelDone = level == LEVELS - 1;
            if (level + 1 < LEVELS && unlocked < level + 1) { unlocked = level + 1; ed.putInt("unlock" + sfxKey, unlocked); }
            ed.apply();
            levelSel = Math.min(unlocked, level + 1);
            if (music != null) music.pause();
            sound(Sfx.WIN);
            for (int i = 0; i < 40; i++) burst(200 + random.nextFloat() * 1200, 300 + random.nextFloat() * 400, 1, i % 2 == 0 ? Color.rgb(255, 213, 79) : Color.rgb(255, 138, 128));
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
            if (state == OVER || state == WIN) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    if (focusBar) { focusBar = false; sound(Sfx.CLICK); } else place();
                    return true;
                }
                if (k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_6) {
                    int i = k - KeyEvent.KEYCODE_1;
                    if (repeat == 0 && i < cardCount()) { sel = i; sound(Sfx.MOVE); }
                    return true;
                }
                if (focusBar) {
                    switch (k) {
                        case KeyEvent.KEYCODE_DPAD_LEFT: if (sel > 0) { sel--; sound(Sfx.MOVE); } return true;
                        case KeyEvent.KEYCODE_DPAD_RIGHT: if (sel < cardCount() - 1) { sel++; sound(Sfx.MOVE); } return true;
                        case KeyEvent.KEYCODE_DPAD_DOWN: focusBar = false; sound(Sfx.MOVE); return true;
                        case KeyEvent.KEYCODE_DPAD_UP: return true;
                    }
                    return false;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                        if (curR > 0) curR--; else if (repeat == 0) focusBar = true;
                        break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (curR < ROWS - 1) curR++; break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: if (curC > 0) curC--; break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: if (curC < COLS - 1) curC++; break;
                    default: return false;
                }
                sound(Sfx.MOVE);
                return true;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startLevel(levelSel);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == OVER && cardT > 0.3f) startLevel(level);
                else if (state == WIN && cardT > 0.3f) startLevel(lastLevelDone ? level : Math.min(LEVELS - 1, level + 1));
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == TITLE) { levelSel = (levelSel + unlocked) % (unlocked + 1); sound(Sfx.MOVE); }
                    else if (state == PAUSE || (state == WIN && cardT > 0.3f)) startLevel(level);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE) { levelSel = (levelSel + 1) % (unlocked + 1); sound(Sfx.MOVE); }
                    return true;
            }
            return false;
        }

        private void place() {
            int kind = cardKind(sel);
            Plant p = grid[curR][curC];
            float x = colX(curC), y = rowY(curR);
            if (kind == SHOVEL) {
                if (p == null) { sound(Sfx.MISS); return; }
                grid[curR][curC] = null;
                leaves(x, y, 10);
                sound(Sfx.GONE);
                return;
            }
            if (p != null) { pop(x, y - 70, "这里有啦", Color.WHITE, 36); sound(Sfx.MISS); return; }
            if (cdLeft[kind] > 0) { cardShake[sel] = 1; pop(x, y - 70, "还在长哦", Color.rgb(200, 230, 201), 36); sound(Sfx.MISS); return; }
            if (energy < COST[kind]) { cardShake[sel] = 1; energyShake = 1; pop(x, y - 70, "能量不够啦", Color.rgb(255, 224, 130), 36); sound(Sfx.MISS); return; }
            p = new Plant();
            p.kind = kind; p.hp = p.max = PHP[kind];
            p.t = kind == BERRY ? 6 : 0.4f;
            grid[curR][curC] = p;
            energy -= COST[kind];
            energyPulse = 1;
            cdLeft[kind] = CD[kind] * (baby ? 0.7f : 1f);
            leaves(x, y + 40, 6);
            sound(Sfx.PLANT);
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
            cardT = Math.min(1, cardT + dt / 0.4f);
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = rings.size() - 1; i >= 0; i--) { Ring g = rings.get(i); g.age += dt; if (g.age >= g.life) rings.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; b.vx *= 1 - Math.min(1, dt * 1.5f);
                if (b.life <= 0) { bitPool.add(b); bits.remove(i); }
            }
            energyPulse = Math.max(0, energyPulse - dt * 4);
            energyShake = Math.max(0, energyShake - dt * 3);
            shownEnergy += (energy - shownEnergy) * Math.min(1, dt * 10);
            if (Math.abs(energy - shownEnergy) < 0.5f) shownEnergy = energy;
            // 光标、卡片都缓动到目标位置
            curX += (colX(curC) - curX) * Math.min(1, dt * 16);
            curY += (rowY(curR) - curY) * Math.min(1, dt * 16);
            barGlow += ((focusBar ? 1 : 0) - barGlow) * Math.min(1, dt * 10);
            for (int i = 0; i < 6; i++) {
                cardLift[i] += ((i == sel ? 1 : 0) - cardLift[i]) * Math.min(1, dt * 14);
                cardShake[i] = Math.max(0, cardShake[i] - dt * 2.5f);
            }
            if (state != PLAY) return;

            lvT += dt;
            bannerT += dt;
            shownProg += (spawned / (float) total - shownProg) * Math.min(1, dt * 3);
            for (int i = 0; i < 6; i++) cdLeft[i] = Math.max(0, cdLeft[i] - dt);
            updateSpawns(dt);
            // 天上掉能量果
            skyT -= dt;
            if (skyT <= 0) {
                skyT = (baby ? 7 : 10) * (0.8f + random.nextFloat() * 0.4f);
                Drop d = new Drop();
                d.x = colX(random.nextInt(COLS)) + (random.nextFloat() - 0.5f) * 60;
                d.y0 = -40; d.y = d.y0; d.ty = rowY(random.nextInt(ROWS)) + 10; d.phase = 0;
                drops.add(d);
            }
            updatePlants(dt);
            updateSeeds(dt);
            updateBugs(dt);
            updateRollers(dt);
            updateDrops(dt);
            if (state != PLAY) return;
            if (spawned >= total && bugs.isEmpty()) {
                if (winDelay < 0) winDelay = 1.2f;
                winDelay -= dt;
                if (winDelay <= 0) win();
            }
        }

        private void updateSpawns(float dt) {
            if (spawned >= total) return;
            spawnT -= dt;
            if (spawnT > 0) return;
            if (spawned == finalStart && !finalWave) {
                finalWave = true; bannerT = 0; spawnT = 3.2f;
                sound(Sfx.WAVE);
                if (musicOn && music != null) music.setSpeed(1.08f);
                return;
            }
            Bug b = new Bug();
            int[] mix = LV_MIX[level];
            int sum = 0;
            for (int m : mix) sum += m;
            int r = random.nextInt(sum), kind = 0;
            while (r >= mix[kind]) { r -= mix[kind]; kind++; }
            if (spawned < 2) kind = SLIME;   // 每关开头先来两只最简单的
            b.kind = kind;
            b.row = level == 0 ? 1 + random.nextInt(3) : random.nextInt(ROWS);
            b.x = W + 50 + random.nextFloat() * 40;
            b.hp = b.max = BHP[kind] * (baby ? 1f : 1f + 0.1f * level);   // 后面的关小虫更耐打（宝宝模式不变）
            b.speed = BSPEED[kind] * (baby ? 0.7f : 1f) * (0.92f + random.nextFloat() * 0.16f);
            b.phase = random.nextFloat() * 6;
            bugs.add(b);
            spawned++;
            if (finalWave) spawnT = (baby ? 4.5f : 2.4f) * (0.7f + random.nextFloat() * 0.6f);
            else {
                float p = spawned / (float) Math.max(1, finalStart);
                spawnT = (LV_I0[level] + (LV_I1[level] - LV_I0[level]) * Math.min(1, p)) * (baby ? 1.35f : 1f) * (0.8f + random.nextFloat() * 0.4f);
            }
        }

        private boolean bugAhead(int row, float x) {
            for (int i = 0, n = bugs.size(); i < n; i++) {
                Bug b = bugs.get(i);
                if (b.row == row && b.die < 0 && b.x > x - 10 && b.x < W + 10) return true;
            }
            return false;
        }

        private void updatePlants(float dt) {
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    Plant p = grid[r][c];
                    if (p == null) continue;
                    p.age += dt;
                    p.hurt = Math.max(0, p.hurt - dt);
                    p.shot = Math.max(0, p.shot - dt * 5);
                    float x = colX(c), y = rowY(r);
                    switch (p.kind) {
                        case BERRY:
                            p.t -= dt;
                            if (p.t <= 0) {
                                p.t = baby ? 9 : 12;
                                Drop d = new Drop();
                                d.x = d.x0 = x; d.y = d.y0 = y - 10; d.phase = 1;
                                drops.add(d);
                                p.shot = 1;
                            }
                            break;
                        case POPPER:
                        case ICE:
                            p.t = Math.max(0, p.t - dt);
                            if (p.t <= 0 && bugAhead(r, x)) {
                                p.t = p.kind == ICE ? 1.8f : 1.5f;
                                p.shot = 1;
                                Seed s = seedPool.isEmpty() ? new Seed() : seedPool.remove(seedPool.size() - 1);
                                s.row = r; s.x = x + 55; s.ice = p.kind == ICE; s.age = 0;
                                seeds.add(s);
                                sound(s.ice ? Sfx.ICE : Sfx.SHOOT);
                            }
                            break;
                        case BOMB:
                            p.fuse += dt;
                            if (p.fuse >= 1.0f) { grid[r][c] = null; explode(r, x, y); }
                            break;
                    }
                }
            }
        }

        private void explode(int r, float x, float y) {
            for (int i = 0, n = bugs.size(); i < n; i++) {
                Bug b = bugs.get(i);
                if (b.die < 0 && Math.abs(b.row - r) <= 1 && Math.abs(b.x - x) < CW * 1.6f) killBug(b);
            }
            Ring g = new Ring(); g.x = x; g.y = y; g.r = CW * 1.6f; g.life = 0.55f; g.color = Color.rgb(255, 213, 79); rings.add(g);
            Ring g2 = new Ring(); g2.x = x; g2.y = y; g2.r = CW * 1.1f; g2.life = 0.4f; g2.color = Color.WHITE; rings.add(g2);
            burst(x, y, 24, Color.rgb(255, 138, 128));
            burst(x, y, 12, Color.rgb(255, 241, 118));
            pop(x, y - 60, "砰！", Color.rgb(255, 241, 118), 64);
            sound(Sfx.BOOM);
        }

        private void updateSeeds(float dt) {
            for (int i = seeds.size() - 1; i >= 0; i--) {
                Seed s = seeds.get(i);
                s.x += 640 * dt; s.age += dt;
                boolean hit = false;
                for (int j = 0, n = bugs.size(); j < n; j++) {
                    Bug b = bugs.get(j);
                    if (b.row != s.row || b.die >= 0) continue;
                    float half = b.kind == BIG ? 56 : 40;
                    if (s.x > b.x - half && s.x < b.x + half) {
                        b.hp -= 20;
                        b.flash = 0.12f;
                        if (s.ice) b.slow = 4;
                        if (b.hp <= 0) killBug(b);
                        else sound(Sfx.HIT);
                        hit = true;
                        bit(s.x, rowY(s.row) - 20, s.ice ? Color.rgb(179, 229, 252) : Color.rgb(174, 213, 129), false, 4);
                        break;
                    }
                }
                if (hit || s.x > W + 40) { seeds.remove(i); seedPool.add(s); }
            }
        }

        private void killBug(Bug b) {
            if (b.die >= 0) return;
            b.die = 0;
            float y = rowY(b.row);
            burst(b.x, y, b.kind == BIG ? 18 : 10, Color.rgb(255, 241, 118));
            pop(b.x, y - 70, "★", Color.rgb(255, 213, 79), 50);
            sound(Sfx.POP);
        }

        private void updateBugs(float dt) {
            for (int i = bugs.size() - 1; i >= 0; i--) {
                Bug b = bugs.get(i);
                if (b.die >= 0) { b.die += dt; if (b.die > 0.4f) bugs.remove(i); continue; }
                b.flash = Math.max(0, b.flash - dt);
                b.slow = Math.max(0, b.slow - dt);
                float k = b.slow > 0 ? 0.5f : 1f;
                b.phase += dt * k * (b.eating ? 1.6f : 1f);
                b.eating = false;
                for (int c = 0; c < COLS; c++) {
                    Plant p = grid[b.row][c];
                    if (p == null) continue;
                    float cx = colX(c);
                    if (b.x > cx && b.x < cx + 85) {
                        b.eating = true;
                        p.hp -= BITE[b.kind] * dt * k;
                        p.hurt = 0.15f;
                        if ((int) (b.phase * 2.5f) != (int) ((b.phase - dt * k * 1.6f) * 2.5f) && random.nextInt(3) == 0) sound(Sfx.MUNCH);
                        if (p.hp <= 0) { grid[b.row][c] = null; leaves(cx, rowY(b.row), 8); sound(Sfx.GONE); }
                        break;
                    }
                }
                if (!b.eating) b.x -= b.speed * k * dt;
                if (b.x < GX + 20 && rollState[b.row] == 0 && rollAppear[b.row] >= 1) {
                    rollState[b.row] = 1; rollT[b.row] = 0; rollersLeft--;
                    sound(Sfx.ROLL);
                }
                if (b.x < 110 && rollState[b.row] != 1) { lose(); return; }
            }
        }

        private void updateRollers(float dt) {
            for (int r = 0; r < ROWS; r++) {
                if (rollAppear[r] < 1) rollAppear[r] = Math.min(1, rollAppear[r] + dt / 0.5f);
                if (rollState[r] == 1) {
                    rollT[r] += dt;
                    float t = Math.min(1, rollT[r] / ROLL_T);
                    rollX[r] = GX - 50 + 1550 * easeInCubic(t);
                    for (int i = 0, n = bugs.size(); i < n; i++) {
                        Bug b = bugs.get(i);
                        if (b.row == r && b.die < 0 && Math.abs(b.x - rollX[r]) < 70) killBug(b);
                    }
                    if (t >= 1) { rollState[r] = 2; rollBack[r] = baby ? 20 : -1; }
                } else if (rollState[r] == 2 && rollBack[r] > 0) {
                    rollBack[r] -= dt;
                    if (rollBack[r] <= 0) {   // 宝宝模式：滚滚木长回来
                        rollState[r] = 0; rollX[r] = GX - 50; rollAppear[r] = 0; rollersLeft++;
                        pop(GX - 50, rowY(r) - 60, "回来啦", Color.rgb(200, 230, 201), 32);
                    }
                }
            }
        }

        private void updateDrops(float dt) {
            for (int i = drops.size() - 1; i >= 0; i--) {
                Drop d = drops.get(i);
                d.t += dt;
                switch (d.phase) {
                    case 0: {   // 从天上飘下来：越落越慢
                        float t = Math.min(1, d.t / 1.8f);
                        d.y = d.y0 + (d.ty - d.y0) * easeOutCubic(t);
                        if (t >= 1) { d.phase = 2; d.t = 0; d.y0 = d.y; }
                        break;
                    }
                    case 1: {   // 从莓果丛里弹出来
                        float t = Math.min(1, d.t / 0.4f);
                        d.y = d.y0 - 60 * easeOutBack(t);
                        if (t >= 1) { d.phase = 2; d.t = 0; d.y0 = d.y; }
                        break;
                    }
                    case 2:
                        d.y = d.y0 + (float) Math.sin(d.t * 8) * 4;
                        if (d.t >= 0.5f) { d.phase = 3; d.t = 0; d.x0 = d.x; d.y0 = d.y; }
                        break;
                    case 3: {   // 自己飞向能量罐：先慢后快再慢，走一条往上拱的弧线
                        float t = Math.min(1, d.t / 0.8f), e = easeInOutCubic(t);
                        float cx = (d.x0 + ENX) / 2, cy = Math.min(d.y0, ENY) - 160;
                        float u = 1 - e;
                        d.x = u * u * d.x0 + 2 * u * e * cx + e * e * ENX;
                        d.y = u * u * d.y0 + 2 * u * e * cy + e * e * ENY;
                        if (t >= 1) {
                            energy = Math.min(9990, energy + 25);
                            energyPulse = 1;
                            sound(Sfx.COLLECT);
                            drops.remove(i);
                        }
                        break;
                    }
                }
            }
        }

        // ------------------------------------------------------------ 粒子

        private void bit(float x, float y, int color, boolean star, int n) {
            for (int i = 0; i < n && bits.size() < 240; i++) {
                Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
                double a = Math.PI * 2 * random.nextFloat();
                float sp = 120 + random.nextFloat() * 260;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 150;
                b.max = b.life = 0.4f + random.nextFloat() * 0.35f; b.color = color; b.star = star; b.size = star ? 30 : 7;
                bits.add(b);
            }
        }

        private void burst(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 240; i++) {
                Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
                double a = Math.PI * 2 * random.nextFloat();
                float sp = 200 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 2 == 0; b.size = 26 + random.nextFloat() * 14;
                bits.add(b);
            }
        }

        private void leaves(float x, float y, int n) {
            for (int i = 0; i < n && bits.size() < 240; i++) {
                Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
                b.x = x + (random.nextFloat() - 0.5f) * 60; b.y = y;
                b.vx = (random.nextFloat() - 0.5f) * 300; b.vy = -180 - random.nextFloat() * 260;
                b.max = b.life = 0.45f + random.nextFloat() * 0.25f;
                b.color = i % 2 == 0 ? Color.rgb(124, 179, 66) : Color.rgb(141, 110, 99); b.star = false; b.size = 8;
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
                sky = new LinearGradient(0, Y(0), 0, Y(GY), Color.rgb(129, 212, 250), Color.rgb(200, 235, 255), Shader.TileMode.CLAMP);
                lawnShade = new LinearGradient(0, Y(GY), 0, Y(H), Color.argb(0, 0, 0, 0), Color.argb(40, 0, 40, 0), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setShader(null);
            paint.setColor(Color.rgb(85, 139, 47));
            c.drawRect(0, 0, w, h, paint);
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(X(0), Y(0), X(W), Y(GY), paint);
            paint.setShader(null);
            drawBackground(c);
            for (int r = 0; r < ROWS; r++) {
                drawRoller(c, r);
                for (int col = 0; col < COLS; col++) if (grid[r][col] != null) drawPlantAt(c, grid[r][col], colX(col), rowY(r));
                for (int i = 0, n = bugs.size(); i < n; i++) if (bugs.get(i).row == r) drawBug(c, bugs.get(i));
            }
            for (int i = 0, n = seeds.size(); i < n; i++) drawSeed(c, seeds.get(i));
            if (state == PLAY || state == PAUSE) drawCursor(c);
            for (int i = 0, n = rings.size(); i < n; i++) {
                Ring g = rings.get(i);
                float t = g.age / g.life;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(18 * s * (1 - t));
                paint.setColor((g.color & 0x00FFFFFF) | ((int) (230 * (1 - t)) << 24));
                c.drawCircle(X(g.x), Y(g.y), g.r * s * easeOutCubic(t), paint);
                paint.setStyle(Paint.Style.FILL);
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
                    c.drawCircle(X(b.x), Y(b.y), b.size * s, paint);
                }
            }
            drawTopBar(c);
            for (int i = 0, n = drops.size(); i < n; i++) drawDrop(c, drops.get(i));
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
            if (state == PLAY && finalWave && bannerT < 3) drawBanner(c);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawBackground(Canvas c) {
            // 远处的篱笆
            paint.setColor(Color.rgb(239, 235, 233));
            for (float x = 10; x < W; x += 54) {
                rect.set(X(x), Y(150), X(x + 30), Y(GY - 4));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            }
            c.drawRect(X(0), Y(166), X(W), Y(176), paint);
            // 草坪：深浅相间的格子
            for (int r = 0; r < ROWS; r++) {
                for (int col = 0; col < COLS; col++) {
                    paint.setColor((r + col) % 2 == 0 ? Color.rgb(139, 195, 74) : Color.rgb(124, 179, 66));
                    c.drawRect(X(GX + col * CW), Y(GY + r * CH), X(GX + col * CW + CW) + 1, Y(GY + r * CH + CH) + 1, paint);
                }
            }
            paint.setColor(Color.WHITE);
            paint.setShader(lawnShade);
            c.drawRect(X(GX), Y(GY), X(W), Y(H), paint);
            paint.setShader(null);
            // 左边的小石板路和小房子的墙
            paint.setColor(Color.rgb(188, 170, 164));
            c.drawRect(X(0), Y(GY), X(GX - 90), Y(H), paint);
            paint.setColor(Color.rgb(215, 204, 200));
            for (int i = 0; i < 7; i++) {
                rect.set(X(16), Y(GY + 14 + i * 98), X(GX - 106), Y(GY + 90 + i * 98));
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            }
            paint.setColor(Color.rgb(165, 214, 167));
            c.drawRect(X(GX - 90), Y(GY), X(GX), Y(H), paint);
            // 草地上的小花
            for (int i = 0; i < 14; i++) {
                float fx = GX + 30 + (i * 389 % (W - GX - 60)), fy = GY + 20 + (i * 211 % (H - GY - 40));
                paint.setColor(i % 2 == 0 ? Color.argb(150, 255, 255, 255) : Color.argb(150, 255, 245, 157));
                c.drawCircle(X(fx), Y(fy), 4 * s, paint);
                c.drawCircle(X(fx + 8), Y(fy + 3), 4 * s, paint);
                c.drawCircle(X(fx + 3), Y(fy + 9), 4 * s, paint);
            }
        }

        private void drawTopBar(Canvas c) {
            // 木头卡片栏
            paint.setColor(Color.argb(150, 93, 64, 55));
            rect.set(X(14), Y(12), X(1040), Y(186));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            if (barGlow > 0.02f) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * s);
                paint.setColor(Color.argb((int) (barGlow * (170 + 70 * Math.sin(time * 6))), 255, 235, 59));
                c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            if (state == TITLE) return;
            // 能量罐：固定宽度胶囊，数字靠左
            float shx = energyShake > 0 ? (float) Math.sin(energyShake * 40) * 8 * energyShake : 0;
            String es = "☀ " + Math.round(shownEnergy);
            float size = 42;
            float ew = Math.max(pwV("☀ 8888", size), pwV(es, size));
            float k = 1 + 0.08f * (float) Math.sin(energyPulse * Math.PI);
            pill(c, X(ENX + shx), Y(ENY), es, size * s, Color.rgb(255, 241, 118), k, ew * s);
            text.setTextSize(22 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("能量", X(ENX), Y(ENY + 62), text);
            // 卡片
            for (int i = 0, n = cardCount(); i < n; i++) drawCardSlot(c, i);
            // 右边：第几关 + 小虫进度 + 宝宝模式
            String ls = "第 " + (level + 1) + " 关";
            float lw = pwV("第 8 关", 40);
            pill(c, X(1080 + lw / 2), Y(60), ls, 40 * s, Color.WHITE, 1, lw * s);
            if (baby) {
                String bs = "👶 宝宝模式";
                float bw = pwV(bs, 34);
                pill(c, X(1570 - bw / 2), Y(60), bs, 34 * s, Color.rgb(255, 205, 210), 1, bw * s);
            }
            float bx = 1080, bw = 470, by = 128, bh = 22;
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(X(bx), Y(by), X(bx + bw), Y(by + bh));
            c.drawRoundRect(rect, bh / 2 * s, bh / 2 * s, paint);
            paint.setColor(finalWave ? Color.rgb(255, 138, 128) : Color.rgb(174, 213, 129));
            rect.set(X(bx), Y(by), X(bx + bw * Math.max(0.04f, shownProg)), Y(by + bh));
            c.drawRoundRect(rect, bh / 2 * s, bh / 2 * s, paint);
            float fx = bx + bw * finalStart / (float) total;   // 最后一大波的小旗子
            paint.setColor(Color.rgb(121, 85, 72));
            c.drawRect(X(fx - 2), Y(by - 26), X(fx + 2), Y(by + bh), paint);
            paint.setColor(Color.rgb(239, 83, 80));
            path.reset(); path.moveTo(X(fx + 2), Y(by - 26)); path.lineTo(X(fx + 30), Y(by - 18)); path.lineTo(X(fx + 2), Y(by - 10)); path.close();
            c.drawPath(path, paint);
            // 小虫头像跟着进度走
            c.save();
            c.translate(X(bx + bw * Math.max(0.04f, shownProg)), Y(by + bh / 2 + 6));
            c.scale(s * 0.36f, s * 0.36f);
            drawSlime(c, Color.rgb(129, 199, 132), Color.rgb(102, 187, 106), 0, false);
            c.restore();
        }

        private void drawCardSlot(Canvas c, int i) {
            int kind = cardKind(i);
            float lift = easeOutCubic(cardLift[i]);
            float shx = cardShake[i] > 0 ? (float) Math.sin(cardShake[i] * 30) * 10 * cardShake[i] : 0;
            float x0 = 270 + i * 124 + shx, y0 = 30 - 14 * lift, cw = 112, ch = 140;
            boolean ok = kind == SHOVEL || (energy >= COST[kind] && cdLeft[kind] <= 0);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(x0 + 4), Y(y0 + 8), X(x0 + cw + 4), Y(y0 + ch + 8));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            paint.setColor(kind == SHOVEL ? Color.rgb(215, 204, 200) : Color.rgb(255, 248, 225));
            rect.set(X(x0), Y(y0), X(x0 + cw), Y(y0 + ch));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            c.save();
            c.clipRect(rect);
            c.translate(X(x0 + cw / 2), Y(y0 + 62));
            c.scale(s * 0.6f, s * 0.6f);
            drawPlant(c, kind, null, 0);
            c.restore();
            rect.set(X(x0), Y(y0), X(x0 + cw), Y(y0 + ch));
            if (kind != SHOVEL) {
                text.setTextSize(28 * s);
                text.setColor(energy >= COST[kind] ? Color.rgb(93, 64, 55) : Color.rgb(229, 57, 53));
                c.drawText(String.valueOf(COST[kind]), X(x0 + cw / 2), Y(y0 + ch - 12), text);
            }
            if (!ok) {   // 买不起 / 还在长：灰一层，冷却从上往下退
                paint.setColor(Color.argb(110, 0, 0, 0));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                if (cdLeft[kind] > 0) {
                    float f = cdLeft[kind] / (CD[kind] * (baby ? 0.7f : 1f));
                    paint.setColor(Color.argb(90, 0, 0, 0));
                    c.save();
                    c.clipRect(X(x0), Y(y0), X(x0 + cw), Y(y0 + ch * f));
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                    c.restore();
                }
            }
            if (i == sel) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7 * s);
                paint.setColor(focusBar ? Color.argb((int) (200 + 55 * Math.sin(time * 8)), 255, 235, 59) : Color.rgb(255, 202, 40));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                paint.setStyle(Paint.Style.FILL);
                if (focusBar) {   // 名字小标签
                    text.setTextSize(24 * s);
                    text.setColor(Color.WHITE);
                    paint.setColor(Color.argb(170, 0, 0, 0));
                    float tw = text.measureText(PNAME[kind]) / s + 24;
                    rect.set(X(x0 + cw / 2 - tw / 2), Y(y0 + ch + 6), X(x0 + cw / 2 + tw / 2), Y(y0 + ch + 40));
                    c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                    c.drawText(PNAME[kind], X(x0 + cw / 2), Y(y0 + ch + 32), text);
                }
            }
        }

        private void drawCursor(Canvas c) {
            float a = 1 - barGlow;
            if (a < 0.03f) return;
            int kind = cardKind(sel);
            Plant here = grid[curR][curC];
            boolean can = kind == SHOVEL ? here != null : here == null && energy >= COST[kind] && cdLeft[kind] <= 0;
            if (kind != SHOVEL && here == null) {   // 半透明的预览
                c.saveLayerAlpha(X(curX - CW / 2), Y(curY - CH / 2 - 30), X(curX + CW / 2), Y(curY + CH / 2), (int) (a * (can ? 120 : 60)));
                c.translate(X(curX), Y(curY));
                c.scale(s, s);
                drawPlant(c, kind, null, 0);
                c.restore();
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7 * s);
            int col = can ? Color.rgb(255, 235, 59) : Color.rgb(255, 255, 255);
            paint.setColor((col & 0x00FFFFFF) | ((int) (a * (170 + 70 * Math.sin(time * 6))) << 24));
            rect.set(X(curX - CW / 2 + 6), Y(curY - CH / 2 + 6), X(curX + CW / 2 - 6), Y(curY + CH / 2 - 6));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            if (kind == SHOVEL) {
                c.save();
                c.translate(X(curX + 30), Y(curY - 30));
                c.scale(s * 0.7f, s * 0.7f);
                drawShovel(c);
                c.restore();
            }
        }

        private void drawBanner(Canvas c) {
            float t = bannerT, x;
            if (t < 0.5f) x = W + 500 - (W / 2 + 500) * easeOutBack(t / 0.5f);
            else if (t < 2.4f) x = W / 2;
            else x = W / 2 - (W / 2 + 600) * easeInCubic((t - 2.4f) / 0.6f);
            paint.setColor(Color.argb(190, 183, 28, 28));
            rect.set(X(x - 420), Y(440), X(x + 420), Y(560));
            c.drawRoundRect(rect, 60 * s, 60 * s, paint);
            text.setTextSize(64 * s);
            text.setColor(Color.WHITE);
            c.drawText("一大波小虫来啦！", X(x), Y(522), text);
        }

        private void drawDrop(Canvas c, Drop d) {
            float k = 1;
            if (d.phase == 1) k = easeOutBack(Math.min(1, d.t / 0.3f));
            else if (d.phase == 3) k = 1 - 0.4f * easeInCubic(Math.min(1, d.t / 0.8f));
            float x = X(d.x), y = Y(d.y), r = 26 * s * k;
            paint.setColor(Color.argb(90, 255, 241, 118));
            c.drawCircle(x, y, r * (1.5f + 0.1f * (float) Math.sin(time * 9)), paint);
            paint.setColor(Color.rgb(255, 179, 0));
            c.drawCircle(x, y, r, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(x - r * 0.12f, y - r * 0.12f, r * 0.78f, paint);
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawCircle(x - r * 0.35f, y - r * 0.35f, r * 0.22f, paint);
            paint.setColor(Color.rgb(104, 159, 56));   // 小叶子
            rect.set(x - r * 0.1f, y - r * 1.35f, x + r * 0.8f, y - r * 0.8f);
            c.drawOval(rect, paint);
        }

        private void drawSeed(Canvas c, Seed sd) {
            float x = X(sd.x), y = Y(rowY(sd.row) - 22);
            float k = easeOutBack(Math.min(1, sd.age / 0.12f));
            if (sd.ice) {
                paint.setColor(Color.argb(120, 179, 229, 252));
                c.drawCircle(x, y, 22 * s * k, paint);
                text.setTextSize(36 * s * k);
                text.setColor(Color.rgb(225, 245, 254));
                c.save();
                c.rotate(time * 360, x, y);
                c.drawText("❄", x, y + 12 * s * k, text);
                c.restore();
            } else {
                paint.setColor(Color.rgb(85, 139, 47));
                c.drawCircle(x, y, 15 * s * k, paint);
                paint.setColor(Color.rgb(156, 204, 101));
                c.drawCircle(x - 4 * s, y - 4 * s, 9 * s * k, paint);
            }
        }

        private void drawRoller(Canvas c, int r) {
            if (rollState[r] == 2) return;
            float x = rollX[r], y = rowY(r) + 22;
            float k = easeOutBack(rollAppear[r]);
            float ang = rollState[r] == 1 ? (x - (GX - 50)) / 40f * 57.3f : (float) Math.sin(time * 2 + r) * 4;
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k, s * k);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-44, 30, 44, 46);
            c.drawOval(rect, paint);
            c.rotate(ang);
            paint.setColor(Color.rgb(161, 136, 127));
            c.drawCircle(0, 0, 40, paint);
            paint.setColor(Color.rgb(215, 204, 200));
            c.drawCircle(0, 0, 30, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4);
            paint.setColor(Color.rgb(161, 136, 127));
            c.drawCircle(0, 0, 19, paint);
            c.drawCircle(0, 0, 8, paint);
            paint.setStyle(Paint.Style.FILL);
            c.rotate(-ang);
            paint.setColor(Color.rgb(104, 159, 56));   // 头顶的小叶子
            rect.set(-6, -58, 22, -38);
            c.drawOval(rect, paint);
            drawEyes(c, 0, -2, 7, false);
            c.restore();
        }

        private void drawPlantAt(Canvas c, Plant p, float x, float y) {
            float g = easeOutBack(Math.min(1, p.age / 0.35f));
            float sx = g, sy = g;
            if (p.hurt > 0) { float q = (float) Math.sin(time * 50) * 0.04f; sx += q; sy -= q; }
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * sx, s * sy, 0, 45 * s);
            paint.setColor(Color.argb(55, 0, 0, 0));
            rect.set(-46, 36, 46, 54);
            c.drawOval(rect, paint);
            drawPlant(c, p.kind, p, x);
            c.restore();
        }

        /** 植物：原点在格子中间，大约占 ±60 的范围。p 为 null 时画成卡片上的样子。 */
        private void drawPlant(Canvas c, int kind, Plant p, float seed) {
            float sway = (float) Math.sin(time * 2.2f + seed * 0.01f) * 3;
            float shot = p == null ? 0 : p.shot;
            switch (kind) {
                case BERRY: {
                    c.save();
                    c.rotate(sway, 0, 45);
                    paint.setColor(Color.rgb(85, 139, 47));
                    c.drawCircle(-26, 14, 30, paint);
                    c.drawCircle(26, 14, 30, paint);
                    paint.setColor(Color.rgb(104, 159, 56));
                    c.drawCircle(0, -10, 36, paint);
                    c.drawCircle(-22, 22, 24, paint);
                    c.drawCircle(22, 22, 24, paint);
                    boolean ready = p != null && p.t < 1.5f;
                    float br = 9 + (ready ? 3 * (float) Math.abs(Math.sin(time * 8)) : 0) + shot * 4;
                    paint.setColor(ready ? Color.rgb(255, 202, 40) : Color.rgb(255, 167, 38));
                    c.drawCircle(-30, -6, br, paint);
                    c.drawCircle(30, -4, br, paint);
                    c.drawCircle(-12, -36, br, paint);
                    c.drawCircle(16, -34, br, paint);
                    c.drawCircle(0, 30, br, paint);
                    drawEyes(c, 0, 4, 7, false);
                    smile(c, 0, 14, 10);
                    c.restore();
                    break;
                }
                case POPPER:
                case ICE: {
                    boolean ice = kind == ICE;
                    paint.setColor(Color.rgb(85, 139, 47));
                    rect.set(-6, -10, 6, 46);
                    c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(124, 179, 66));
                    rect.set(-38, 26, -2, 44); c.drawOval(rect, paint);
                    rect.set(2, 26, 38, 44); c.drawOval(rect, paint);
                    c.save();
                    c.rotate(sway * 0.6f, 0, 40);
                    c.translate(-8 * shot, 0);
                    float hk = 1 + 0.12f * shot;
                    c.scale(hk, 2 - hk, 0, -22);
                    if (ice) {
                        paint.setColor(Color.rgb(179, 229, 252));
                        for (int i = 0; i < 6; i++) {
                            double a = i * Math.PI / 3 + time * 0.6;
                            c.drawCircle((float) Math.cos(a) * 28, -24 + (float) Math.sin(a) * 28, 17, paint);
                        }
                        paint.setColor(Color.rgb(129, 212, 250));
                        rect.set(18, -34, 54, -12);
                        c.drawRoundRect(rect, 10, 10, paint);
                        paint.setColor(Color.rgb(1, 87, 155));
                        c.drawCircle(52, -23, 6, paint);
                        paint.setColor(Color.WHITE);
                        c.drawCircle(0, -24, 24, paint);
                    } else {
                        paint.setColor(Color.rgb(124, 179, 66));
                        rect.set(14, -38, 62, -8);
                        c.drawRoundRect(rect, 14, 14, paint);
                        paint.setColor(Color.rgb(156, 204, 101));
                        c.drawCircle(0, -24, 32, paint);
                        paint.setColor(Color.rgb(51, 105, 30));
                        c.drawCircle(60, -23, 9, paint);
                        paint.setColor(Color.rgb(104, 159, 56));   // 头顶小叶
                        rect.set(-30, -66, -4, -48);
                        c.drawOval(rect, paint);
                    }
                    paint.setColor(Color.WHITE);
                    c.drawCircle(2, -32, 10, paint);
                    paint.setColor(Color.rgb(33, 33, 33));
                    c.drawCircle(5, -32, 6, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(7, -34, 2, paint);
                    paint.setColor(Color.argb(140, 255, 138, 128));
                    c.drawCircle(-14, -16, 6, paint);
                    c.restore();
                    break;
                }
                case WALL: {
                    float f = p == null ? 1 : p.hp / p.max;
                    c.save();
                    c.rotate(sway * 0.4f, 0, 45);
                    paint.setColor(Color.rgb(46, 125, 50));
                    for (int i = 0; i < 7; i++) {
                        double a = Math.PI + i * Math.PI / 6;
                        if (f < 0.35f && i % 2 == 1) continue;   // 被啃得少了几片
                        c.drawCircle((float) Math.cos(a) * 44, 6 + (float) Math.sin(a) * 44, 22, paint);
                    }
                    paint.setColor(Color.rgb(67, 160, 71));
                    rect.set(-56, -36, 56, 50);
                    c.drawRoundRect(rect, 44, 44, paint);
                    paint.setColor(Color.rgb(102, 187, 106));
                    c.drawCircle(-24, -14, 10, paint);
                    if (f > 0.6f) { drawEyes(c, 0, 0, 9, false); smile(c, 0, 18, 12); }
                    else {   // 担心的表情
                        drawEyes(c, 0, 2, 8, false);
                        paint.setColor(Color.rgb(33, 33, 33));
                        rect.set(-8, 18, 8, 30);
                        c.drawOval(rect, paint);
                        paint.setColor(Color.rgb(129, 212, 250));
                        c.drawCircle(30, -6, 5, paint);
                    }
                    c.restore();
                    break;
                }
                case BOMB: {
                    float fuse = p == null ? 0 : p.fuse;
                    float k = 1 + 0.3f * easeInCubic(Math.min(1, fuse)) + (fuse > 0 ? 0.04f * (float) Math.sin(time * 40) : 0);
                    c.save();
                    c.scale(k, k, 0, 10);
                    paint.setColor(Color.rgb(85, 139, 47));
                    rect.set(-4, -48, 4, -26);
                    c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(124, 179, 66));
                    rect.set(2, -52, 32, -36);
                    c.drawOval(rect, paint);
                    paint.setColor(fuse > 0 && (int) (time * 12) % 2 == 0 ? Color.rgb(255, 82, 82) : Color.rgb(198, 40, 40));
                    c.drawCircle(0, 6, 38, paint);
                    paint.setColor(Color.argb(150, 255, 255, 255));
                    c.drawCircle(-14, -10, 9, paint);
                    drawEyes(c, 0, 2, 7, false);
                    paint.setColor(Color.rgb(33, 33, 33));
                    rect.set(-7, 16, 7, 26);
                    c.drawOval(rect, paint);
                    if (fuse > 0) {
                        text.setTextSize(30);
                        text.setColor(Color.rgb(255, 241, 118));
                        c.drawText("✦", 0, -50, text);
                    }
                    c.restore();
                    break;
                }
                case SHOVEL:
                    drawShovel(c);
                    break;
            }
        }

        private void drawShovel(Canvas c) {
            c.save();
            c.rotate(-30);
            paint.setColor(Color.rgb(141, 110, 99));
            rect.set(-7, -60, 7, 10);
            c.drawRoundRect(rect, 6, 6, paint);
            rect.set(-18, -70, 18, -56);
            c.drawRoundRect(rect, 7, 7, paint);
            paint.setColor(Color.rgb(176, 190, 197));
            path.reset();
            path.moveTo(-24, 8); path.lineTo(24, 8); path.lineTo(18, 44); path.quadTo(0, 66, -18, 44); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(236, 239, 241));
            rect.set(-14, 14, -6, 40);
            c.drawRoundRect(rect, 4, 4, paint);
            c.restore();
        }

        private void drawBug(Canvas c, Bug b) {
            float y = rowY(b.row) + 6;
            float k = 1, rot = 0;
            if (b.die >= 0) { float t = Math.min(1, b.die / 0.4f); k = 1 - easeInCubic(t); rot = t * 300; }
            c.save();
            c.translate(X(b.x), Y(y));
            c.scale(s * k, s * k);
            c.rotate(rot);
            if (b.eating) c.rotate((float) Math.sin(b.phase * 14) * 6, 0, 40);
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(-44, 38, 44, 52);
            c.drawOval(rect, paint);
            switch (b.kind) {
                case SLIME: drawSlime(c, Color.rgb(129, 199, 132), Color.rgb(102, 187, 106), b.phase, b.eating); break;
                case BIG:
                    c.scale(1.45f, 1.45f, 0, 44);
                    drawSlime(c, Color.rgb(244, 143, 177), Color.rgb(236, 64, 122), b.phase, b.eating);
                    paint.setColor(Color.rgb(255, 213, 79));   // 小花帽
                    for (int i = 0; i < 5; i++) {
                        double a = i * Math.PI * 2 / 5;
                        c.drawCircle(10 + (float) Math.cos(a) * 9, -22 + (float) Math.sin(a) * 9, 6, paint);
                    }
                    paint.setColor(Color.rgb(255, 112, 67));
                    c.drawCircle(10, -22, 5, paint);
                    break;
                case HOPPER: drawHopper(c, b.phase); break;
                case SHELL: drawShell(c, b.phase, b.eating); break;
            }
            if (b.flash > 0) {
                paint.setColor(Color.argb((int) (160 * b.flash / 0.12f), 255, 255, 255));
                c.drawCircle(0, 10, 40, paint);
            }
            if (b.slow > 0) {
                paint.setColor(Color.argb(70, 129, 212, 250));
                c.drawCircle(0, 10, 42, paint);
                text.setTextSize(26);
                text.setColor(Color.rgb(225, 245, 254));
                c.drawText("❄", 26, -30, text);
            }
            c.restore();
        }

        /** 果冻史莱姆：原点在身体中间，脚底在 y=44。面朝左。 */
        private void drawSlime(Canvas c, int body, int dark, float phase, boolean eating) {
            float q = (float) Math.sin(phase * 6) * 0.07f;
            c.save();
            c.scale(1 + q, 1 - q, 0, 44);
            paint.setColor(dark);
            rect.set(-42, -20, 42, 46);
            c.drawRoundRect(rect, 40, 34, paint);
            paint.setColor(body);
            rect.set(-38, -24, 38, 40);
            c.drawRoundRect(rect, 38, 32, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            rect.set(-26, -16, -10, 0);
            c.drawOval(rect, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-16, 6, 9, paint);
            c.drawCircle(6, 6, 9, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(-19, 7, 5, paint);
            c.drawCircle(3, 7, 5, paint);
            paint.setColor(Color.rgb(56, 142, 60));
            if (eating && Math.sin(phase * 14) > 0) {
                rect.set(-18, 18, -2, 30);
                paint.setColor(Color.rgb(33, 33, 33));
                c.drawOval(rect, paint);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3);
                paint.setColor(Color.rgb(33, 33, 33));
                rect.set(-18, 14, -4, 24);
                c.drawArc(rect, 20, 140, false, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

        /** 蹦蹦虫：一跳一跳的绿色小虫。 */
        private void drawHopper(Canvas c, float phase) {
            float hop = -(float) Math.abs(Math.sin(phase * 5)) * 18;
            c.translate(0, hop);
            paint.setColor(Color.rgb(104, 159, 56));   // 后腿
            paint.setStrokeWidth(6);
            float leg = (float) Math.sin(phase * 10) * 6;
            c.drawLine(18, 10, 34, 34 + leg, paint);
            c.drawLine(34, 34 + leg, 22, 44, paint);
            c.drawLine(-4, 18, -10, 44, paint);
            paint.setColor(Color.rgb(174, 213, 129));
            rect.set(-30, -6, 40, 28);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(156, 204, 101));
            rect.set(-4, -12, 44, 14);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(197, 225, 165));
            c.drawCircle(-30, 2, 20, paint);
            paint.setColor(Color.rgb(85, 139, 47));   // 触角
            paint.setStrokeWidth(3);
            c.drawLine(-34, -14, -48, -38, paint);
            c.drawLine(-26, -16, -30, -40, paint);
            paint.setColor(Color.rgb(255, 202, 40));
            c.drawCircle(-48, -38, 5, paint);
            c.drawCircle(-30, -40, 5, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-36, -2, 10, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(-39, -1, 6, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-41, -3, 2, paint);
            paint.setColor(Color.argb(150, 255, 138, 128));
            c.drawCircle(-24, 10, 5, paint);
        }

        /** 硬壳虫：蓝色带黄点的圆壳，走得慢、很耐打。 */
        private void drawShell(Canvas c, float phase, boolean eating) {
            float step = (float) Math.sin(phase * 8) * 5;
            paint.setColor(Color.rgb(55, 71, 79));
            paint.setStrokeWidth(5);
            for (int i = -1; i <= 1; i++) c.drawLine(i * 18, 30, i * 18 + (i % 2 == 0 ? step : -step), 46, paint);
            paint.setColor(Color.rgb(69, 90, 100));
            c.drawCircle(-38, 18, 17, paint);
            paint.setColor(Color.rgb(30, 136, 229));
            rect.set(-34, -26, 42, 50);
            c.drawArc(rect, 180, 180, true, paint);
            rect.set(-34, 8, 42, 34);
            c.drawRoundRect(rect, 12, 12, paint);
            paint.setColor(Color.rgb(100, 181, 246));
            rect.set(-24, -18, 0, -4);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(14, -4, 7, paint);
            c.drawCircle(-6, 16, 6, paint);
            c.drawCircle(26, 18, 6, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-44, 14, 6, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(-46, 15, 3.5f, paint);
            if (eating && Math.sin(phase * 14) > 0) c.drawCircle(-50, 26, 4, paint);
        }

        private void drawEyes(Canvas c, float cx, float cy, float r, boolean closed) {
            for (int sd = -1; sd <= 1; sd += 2) {
                float ex = cx + sd * r * 1.6f;
                if (closed) {
                    paint.setColor(Color.rgb(33, 33, 33));
                    c.drawRect(ex - r, cy - 1.5f, ex + r, cy + 1.5f, paint);
                    continue;
                }
                paint.setColor(Color.WHITE);
                c.drawCircle(ex, cy, r, paint);
                paint.setColor(Color.rgb(33, 33, 33));
                c.drawCircle(ex, cy + r * 0.15f, r * 0.62f, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(ex + r * 0.25f, cy - r * 0.2f, r * 0.22f, paint);
            }
        }

        private void smile(Canvas c, float cx, float cy, float r) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            paint.setColor(Color.rgb(33, 33, 33));
            rect.set(cx - r, cy - r * 0.6f, cx + r, cy + r * 0.6f);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        // ------------------------------------------------------------ HUD 和卡片

        /** cx, cy, size, pwFixed 都是屏幕坐标。固定宽度时文字靠左，数字变化不挪动。 */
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

        /** 按虚拟坐标量胶囊宽度。 */
        private float pwV(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.56f, ch = h * 0.58f, cx = w / 2f, cy = h * 0.55f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 38, 50, 30));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(178, 255, 89);
            int starsShow = -1;
            if (state == TITLE) {
                title = "花园保卫战"; sub = "◀  第 " + (levelSel + 1) + " 关  ▶";
                starsShow = stars[levelSel];
                l1 = "种下小植物，挡住搞怪小虫！";
                l2 = "方向键移动 · OK 种下 · 最上面按 ▲ 换卡片";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "第 " + (level + 1) + " 关";
                l1 = "◀ 重新开始这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == WIN) {
                title = lastLevelDone ? "全部过关！" : "过关啦！"; tc = Color.WHITE; sub = "";
                starsShow = winStars;
                l1 = lastLevelDone ? "你是最棒的花园小卫士！" : (level + 1 < LEVELS && LV_CARDS[level + 1] > LV_CARDS[level] ? "下一关有新植物：" + PNAME[LV_CARDS[level + 1] - 1] + "！" : "小虫都变成星星啦");
                l2 = "◀ 再玩一次这关";
                hint = lastLevelDone ? "按 OK 再玩一次" : "按 OK 去下一关";
            } else {
                title = "差一点点！"; tc = Color.WHITE; sub = "有只小虫溜进家啦";
                l1 = "多种几棵莓果丛，能量会更多哦"; hint = "真棒！按 OK 再来一次吧";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.18f, text);
            if (starsShow >= 0) {
                text.setTextSize(h * 0.065f);
                for (int i = 0; i < 3; i++) {
                    float sk = 1;
                    if (state == WIN) sk = easeOutBack(Math.max(0, Math.min(1, (cardT - 0.3f * i) * 3 + 0.0f)));
                    c.save();
                    float sx = cx + (i - 1) * h * 0.08f, sy = y + ch * (state == WIN ? 0.35f : 0.47f);
                    c.scale(sk, sk, sx, sy - h * 0.02f);
                    text.setColor(i < starsShow ? Color.rgb(255, 213, 79) : Color.argb(80, 255, 255, 255));
                    c.drawText("★", sx, sy, text);
                    c.restore();
                }
            }
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.05f);
            if (sub.length() > 0) c.drawText(sub, cx, y + ch * 0.34f, text);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.57f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.65f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.75f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.9f, text);
            c.restore();
        }
    }
}
