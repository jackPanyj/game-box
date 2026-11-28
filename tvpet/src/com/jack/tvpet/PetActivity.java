package com.jack.tvpet;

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

import java.util.Random;

/**
 * 我的小宠物：从蛋里孵出一只原创的小叶团子「团团」，照顾它慢慢长大（宝宝 → 小孩 → 大团团，共 3 个阶段）。
 * - 四个需求用图标条显示：🍎 吃饱、⚽ 开心、🛁 干净、💤 精神。需求会随真实时间慢慢下降；
 *   离开游戏时下降得更慢，而且最低只降到 30%，什么都不会丢、不会生病，团团只是在等你回来。
 * - 下面一排大图标：🍎 喂食（选食物）、⚽ 玩（接球 / 躲猫猫两个小游戏）、🛁 洗澡（搓泡泡）、🌙 关灯睡觉、🎀 装扮。
 * - 照顾团团得到 ⭐，⭐ 攒够了就解锁新帽子和房间装饰。
 * - 方向键选择，OK 确认；返回打开暂停卡片，卡片上再按返回退出。卡片上 ▲ 音乐、▼ 音效。
 * 宝宝模式：需求降得更慢，蛋敲几下就孵出来，接球的时机更宽，躲猫猫不洗牌而且会露出小叶子。
 */
public class PetActivity extends Activity {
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
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);   // 洗澡时海绵要知道方向键松开了
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, PX = 800, PY = 712, FLOOR = 610, ROW_Y = 822;
        private static final int C_NONE = 0, C_TITLE = 1, C_PAUSE = 2;
        private static final int M_ROOM = 0, M_FEED = 1, M_PLAYMENU = 2, M_CATCH = 3, M_PEEK = 4, M_BATH = 5, M_SLEEP = 6, M_DRESS = 7;
        private static final int FOOD = 0, FUN = 1, CLEAN = 2, ENERGY = 3;
        private static final String[] NEED_ICON = {"🍎", "⚽", "🛁", "💤"};
        private static final int[] NEED_COLOR = {Color.rgb(255, 138, 101), Color.rgb(255, 202, 40), Color.rgb(79, 195, 247), Color.rgb(149, 117, 205)};
        private static final float[] NEED_RATE = {1 / 600f, 1 / 480f, 1 / 900f, 1 / 1100f};   // 每秒下降多少（满格 = 1）
        private static final String[] ACTIONS = {"🍎", "⚽", "🛁", "🌙", "🎀"};
        private static final String[] FOODS = {"🍎", "🍌", "🥕", "🍙", "🍪", "🍰"};
        private static final float[] FOOD_FILL = {0.25f, 0.25f, 0.22f, 0.35f, 0.15f, 0.15f};
        private static final float[] FOOD_FUN = {0, 0, 0, 0, 0.1f, 0.14f};
        private static final String[] GAMES = {"⚾", "🙈"};
        // 解锁表：偶数位是帽子，奇数位是装饰，按 ⭐ 总数解锁
        private static final int[] UNLOCK_AT = {3, 6, 10, 15, 20, 26, 33, 40, 48, 56, 65, 75};
        private static final float[] STAGE_K = {0.9f, 0.62f, 0.82f, 1f};
        private static final int[] GROW_AT = {0, 0, 25, 70};
        private static final int E_NORMAL = 0, E_HAPPY = 1, E_SAD = 2, E_SLEEP = 3, E_EAT = 4, E_WOW = 5, E_GIGGLE = 6, E_NO = 7, E_SLEEPY = 8;
        private static final int B_DOT = 0, B_STAR = 1, B_HEART = 2, B_BUBBLE = 3, B_CRUMB = 4, B_DROP = 5, B_NOTE = 6;
        private static final float[] SLOT_X = {460, 800, 1140};

        static final class Bit { boolean on; int type, color; float x, y, vx, vy, life, max, size, ph; }
        static final class Pop { boolean on; float x, y, age, life, size; String s; int color; }

        private final Bit[] bits = new Bit[220];
        private final Pop[] pops = new Pop[24];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, musicStarted;
        private long lastFrame;
        private final boolean baby = KidCare.baby();

        // ---- 存档
        private int stage, stars, hat = -1, decor, eggTaps, celebrated, bestCatch;
        private float xp;
        private final float[] need = {0.8f, 0.8f, 0.8f, 0.8f};
        private boolean sleeping;

        // ---- 流程
        private int card = C_TITLE, mode = M_ROOM, sel, sel2, row2;
        private float time, cardT, rowT = 1, saveT, starPulse, shownStars;
        private final float[] shownNeed = new float[4];
        private final float[] rowScale = new float[8], rowScale2 = new float[8];
        private float ringX = 800, ringX2 = 800, lockShake;
        private int lockShakeIdx = -1;

        // ---- 团团的动作
        private float hopT = 9, hopH, sq, sqV, noT = 9, blinkT = 3, lookX, lookTarget, tempT, mouth, armUp, armTarget, earT = 9, idleT = 4, wiggleT = 9;
        private int tempExpr;
        private float petK, growT = 9, growFrom, bubbleK;
        private boolean growing;
        private float eggWob, eggWobV, hatchT = -1;
        private float unlockT = 9;
        private int unlockIdx;

        // ---- 喂食
        private boolean foodActive;
        private int foodIdx, foodBites;
        private float foodT, foodFromX, foodFromY, foodBefore;

        // ---- 接球
        private int catchRound, catches, catchPhase;
        private float catchT, throwDur, pressT = 9, ballX, ballY, ballVX, ballVY, ballRot;

        // ---- 躲猫猫
        private int peekRound, peekPhase, peekTarget, peekSel = 1, peekFinds, swapsLeft, swapA, swapB, chosen;
        private float peekT, petHideX, petHideY;
        private final int[] cushPos = new int[3];
        private final float[] cushX = new float[3], cushY = new float[3], lift = new float[3];
        private float peekCursorX = 800;

        // ---- 洗澡
        private int bathPhase, nSpots;
        private float bathT, spongeX, spongeY, spongeVX, spongeVY, scrubT, bubbleSpawn, bubbleSound;
        private final float[] spotX = new float[8], spotY = new float[8], spotA = new float[8];
        private boolean up, down, left, right, okHeld;

        // ---- 睡觉
        private int sleepPhase;
        private float sleepT, darkT, zzzT, sleepBefore;

        private Shader wallShader, floorShader;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("pet", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            for (int i = 0; i < pops.length; i++) pops[i] = new Pop();
            load();
            petK = STAGE_K[stage];
            for (int i = 0; i < 4; i++) shownNeed[i] = need[i];
            shownStars = stars;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 存档

        private String bestKey() { return baby ? "best_catch_baby" : "best_catch"; }

        private void load() {
            stage = prefs.getInt("stage", 0);
            xp = prefs.getFloat("xp", 0);
            for (int i = 0; i < 4; i++) need[i] = prefs.getFloat("n" + i, 0.75f);
            stars = prefs.getInt("stars", 0);
            hat = prefs.getInt("hat", -1);
            decor = prefs.getInt("decor", 0);
            eggTaps = prefs.getInt("egg", 0);
            sleeping = prefs.getBoolean("sleeping", false);
            celebrated = prefs.getInt("celeb", 0);
            bestCatch = prefs.getInt(bestKey(), 0);
            long last = prefs.getLong("last", 0), now = System.currentTimeMillis();
            if (last > 0 && stage > 0) applyAway(Math.max(0, Math.min(30L * 86400, (now - last) / 1000)));
            if (sleeping && stage > 0) { mode = M_SLEEP; sleepPhase = 1; darkT = 1; sleepBefore = need[ENERGY]; }
            else sleeping = false;
        }

        /** 离开期间：按真实时间慢慢下降（只有平时的 1/4），最低到 30%；睡着的话精神会补满。 */
        private void applyAway(long sec) {
            float k = baby ? 0.6f : 1f;
            for (int i = 0; i < 4; i++) {
                if (i == ENERGY && sleeping) { need[i] = Math.min(1, need[i] + sec / 20f); continue; }
                float floor = Math.min(need[i], 0.3f);
                need[i] = Math.max(floor, need[i] - NEED_RATE[i] * k * 0.25f * sec);
            }
            if (sleeping && need[ENERGY] >= 1) sleeping = false;
        }

        private void save() {
            SharedPreferences.Editor e = prefs.edit();
            e.putInt("stage", stage).putFloat("xp", xp).putInt("stars", stars).putInt("hat", hat).putInt("decor", decor)
                    .putInt("egg", eggTaps).putBoolean("sleeping", sleeping).putInt("celeb", celebrated)
                    .putInt(bestKey(), bestCatch).putLong("last", System.currentTimeMillis());
            for (int i = 0; i < 4; i++) e.putFloat("n" + i, need[i]);
            e.apply();
        }

        // ------------------------------------------------------------ 流程

        void onLeave() {
            hidden = true;
            if (card == C_NONE) { card = C_PAUSE; cardT = 0; }
            okHeld = up = down = left = right = false;
            if (music != null) music.pause();
            save();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            kick();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void startMusic() { if (musicOn && music != null) music.resume(); }

        private void setMode(int m) {
            mode = m; rowT = 0;
            for (int i = 0; i < 8; i++) { rowScale[i] = 1; rowScale2[i] = 1; }
        }

        private void addStars(int n) {
            if (n <= 0) return;
            stars += n; starPulse = 1;
            sound(Sfx.STAR);
            checkUnlock();
        }

        private void checkUnlock() {
            if (unlockT < 2.6f || celebrated >= UNLOCK_AT.length || stars < UNLOCK_AT[celebrated]) return;
            unlockIdx = celebrated++;
            unlockT = 0;
            int item = unlockIdx / 2;
            if (unlockIdx % 2 == 0) hat = item; else decor |= 1 << item;   // 新东西直接穿上 / 摆上
            sound(Sfx.UNLOCK);
            burst(W / 2, 400, 24, B_STAR, Color.rgb(255, 213, 79));
            save();
        }

        private boolean hatUnlocked(int j) { return stars >= UNLOCK_AT[j * 2]; }
        private boolean decorUnlocked(int j) { return stars >= UNLOCK_AT[j * 2 + 1]; }

        private void setExpr(int e, float t) { tempExpr = e; tempT = t; }

        private void hop(float h) { hopT = 0; hopH = h; sq = 0.1f; sound(Sfx.HOP); }

        private void addXp(float v) { xp += v; }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (card == C_PAUSE || card == C_TITLE) { save(); return true; }
            if (busy()) return false;
            if (mode == M_FEED || mode == M_PLAYMENU || mode == M_DRESS) {
                setMode(M_ROOM); sound(Sfx.CLICK); return false;
            }
            card = C_PAUSE; cardT = 0;
            okHeld = up = down = left = right = false;
            if (music != null) music.pause();
            sound(Sfx.CLICK);
            save();
            return false;
        }

        private boolean busy() { return foodActive || growing || hatchT >= 0; }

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
            }
            return -1;
        }

        boolean keyUp(int k) {
            if (isOk(k)) { okHeld = false; return true; }
            switch (dirOf(k)) {
                case 0: up = false; return true;
                case 1: right = false; return true;
                case 2: down = false; return true;
                case 3: left = false; return true;
            }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            int d = dirOf(k);
            boolean ok = isOk(k);
            if (!ok && d < 0) return false;
            if (card != C_NONE) {
                if (repeat > 0) return true;
                if (ok) {
                    card = C_NONE; lastFrame = 0;
                    sound(Sfx.CLICK);
                    if (musicOn && music != null) { if (musicStarted) music.resume(); else { music.restart(); musicStarted = true; } }
                } else if (d == 0) {
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK);
                } else if (d == 2) {
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK);
                }
                return true;
            }
            if (mode == M_BATH) {   // 洗澡：按住方向键移动海绵，按住 OK 搓泡泡
                if (ok) { if (repeat == 0) { okHeld = true; scrubT = 0.3f; } return true; }
                if (d == 0) up = true; else if (d == 1) right = true; else if (d == 2) down = true; else left = true;
                return true;
            }
            if (repeat > 0) return true;
            if (busy() || unlockT < 0.6f) return true;
            if (unlockT < 2.6f && ok) { unlockT = 2.6f; checkUnlock(); return true; }   // OK 跳过解锁动画
            if (stage == 0) { if (ok && repeat == 0) tapEgg(); return true; }
            switch (mode) {
                case M_ROOM: return roomKey(d, ok);
                case M_FEED: return feedKey(d, ok);
                case M_PLAYMENU: return playMenuKey(d, ok);
                case M_DRESS: return dressKey(d, ok);
                case M_CATCH: if (ok && repeat == 0) catchPress(); return true;
                case M_PEEK: return peekKey(d, ok);
                case M_SLEEP: if (ok && repeat == 0 && sleepPhase == 1) wake(); return true;
            }
            return true;
        }

        private boolean moveSel(int d, int n) {
            if (d == 1 && sel < n - 1) { sel++; sound(Sfx.MOVE); }
            else if (d == 3 && sel > 0) { sel--; sound(Sfx.MOVE); }
            return true;
        }

        private boolean roomKey(int d, boolean ok) {
            if (!ok) return moveSel(d, ACTIONS.length);
            sound(Sfx.OPEN);
            switch (sel) {
                case 0: setMode(M_FEED); sel2 = sel; sel = 0; break;
                case 1: setMode(M_PLAYMENU); sel2 = sel; sel = 0; break;
                case 2: startBath(); break;
                case 3: startSleep(); break;
                case 4: setMode(M_DRESS); sel2 = sel; row2 = 0; sel = hat + 1; break;
            }
            return true;
        }

        private void backToRoom(int s) { setMode(M_ROOM); sel = s; }

        private boolean feedKey(int d, boolean ok) {
            if (!ok) return moveSel(d, FOODS.length);
            if (need[FOOD] > 0.93f) {   // 吃饱了：摇摇头
                noT = 0; setExpr(E_NO, 0.9f); sound(Sfx.NO);
                return true;
            }
            foodActive = true; foodIdx = sel; foodT = 0; foodBites = 0; foodBefore = need[FOOD];
            foodFromX = rowX(sel, FOODS.length); foodFromY = ROW_Y;
            sound(Sfx.THROW);
            return true;
        }

        private boolean playMenuKey(int d, boolean ok) {
            if (!ok) return moveSel(d, GAMES.length);
            if (sel == 0) startCatch(); else startPeek();
            return true;
        }

        private boolean dressKey(int d, boolean ok) {
            int n = row2 == 0 ? 7 : 6;
            if (d == 0 && row2 == 1) { row2 = 0; sel = Math.min(sel + 1, 6); sound(Sfx.MOVE); return true; }
            if (d == 2 && row2 == 0) { row2 = 1; sel = Math.max(0, Math.min(sel - 1, 5)); sound(Sfx.MOVE); return true; }
            if (!ok) return moveSel(d, n);
            if (row2 == 0) {
                if (sel == 0) { hat = -1; sound(Sfx.CLICK); hop(40); }
                else if (hatUnlocked(sel - 1)) { hat = sel - 1; sound(Sfx.OPEN); hop(60); setExpr(E_HAPPY, 1.2f); burst(PX, PY - 260 * petK, 10, B_STAR, Color.rgb(255, 241, 118)); }
                else { lockShake = 0; lockShakeIdx = sel; sound(Sfx.NO); }
            } else {
                if (decorUnlocked(sel)) {
                    decor ^= 1 << sel;
                    sound((decor & (1 << sel)) != 0 ? Sfx.OPEN : Sfx.CLICK);
                    float[] p = decorPos(sel);
                    if ((decor & (1 << sel)) != 0) burst(p[0], p[1], 14, B_STAR, Color.rgb(255, 241, 118));
                } else { lockShake = 0; lockShakeIdx = 10 + sel; sound(Sfx.NO); }
            }
            save();
            return true;
        }

        // ------------------------------------------------------------ 孵蛋

        private void tapEgg() {
            eggTaps++;
            eggWobV += 10 * (eggTaps % 2 == 0 ? 1 : -1);
            sound(Sfx.CRACK);
            burst(PX + (random.nextFloat() - 0.5f) * 80, PY - 150, 6, B_DOT, Color.rgb(255, 248, 225));
            if (eggTaps >= (baby ? 4 : 7)) { hatchT = 0; sound(Sfx.HATCH); }
            save();
        }

        // ------------------------------------------------------------ 接球

        private void startCatch() {
            setMode(M_CATCH);
            catchRound = 0; catches = 0;
            nextThrow();
        }

        private void nextThrow() { catchPhase = 0; catchT = 0; pressT = 9; throwDur = baby ? 1.9f : Math.max(1.15f, 1.5f - catchRound * 0.06f); }

        private float winA() { return baby ? 0.6f : 0.8f; }
        private float catchX() { return PX - 20 * petK; }
        private float catchY() { return PY - 170 * petK; }

        private void catchPress() {
            if (catchPhase == 4) { if (catchT > 0.5f) finishCatch(); return; }
            if (catchPhase != 1 || pressT < 0.3f) return;
            pressT = 0;
            float p = catchT / throwDur;
            if (p >= winA() && p <= 1.05f) {   // 接住啦
                catchPhase = 2; catchT = 0; catches++;
                armTarget = 1; hop(70); setExpr(E_HAPPY, 1f);
                sound(Sfx.CATCH);
                burst(catchX(), catchY(), 14, B_STAR, Color.rgb(255, 213, 79));
                pop(catchX(), catchY() - 120, "★", Color.rgb(255, 213, 79), 70);
            } else {   // 太早了：团团小跳一下，可以再按
                armTarget = 0.6f; hop(25);
            }
        }

        private void finishCatch() {
            need[FUN] = Math.min(1, need[FUN] + 0.12f + 0.07f * catches);
            if (catches > bestCatch) bestCatch = catches;
            addXp(2 + catches);
            backToRoom(1);
            addStars(Math.max(1, (catches + 1) / 2));
            hop(60); setExpr(E_HAPPY, 1.5f);
            save();
        }

        private void updateCatch(float dt) {
            catchT += dt; pressT += dt;
            switch (catchPhase) {
                case 0: if (catchT >= 0.7f) { catchPhase = 1; catchT = 0; sound(Sfx.THROW); } break;
                case 1: {
                    float p = catchT / throwDur;
                    ballX = 260 + (catchX() - 260) * p;
                    ballY = 560 + (catchY() - 560) * p - 300 * 4 * p * (1 - p);
                    ballRot += dt * 500;
                    lookTarget = Math.max(-1, Math.min(1, (ballX - PX) / 500));
                    if (p > 1.08f) {   // 没接到：球弹到地上滚走
                        catchPhase = 3; catchT = 0;
                        ballVX = 420; ballVY = -200;
                        sound(Sfx.MISS); setExpr(E_GIGGLE, 1f);
                        pop(PX, PY - 330 * petK, "差一点！", Color.WHITE, 46);
                    }
                    break;
                }
                case 2:
                    ballX = catchX(); ballY = catchY();
                    if (catchT >= 0.9f) { armTarget = 0; advanceThrow(); }
                    break;
                case 3:
                    ballVY += 1800 * dt; ballX += ballVX * dt; ballY += ballVY * dt; ballRot += ballVX * dt;
                    if (ballY > PY - 30 && ballVY > 0) { ballY = PY - 30; ballVY *= -0.55f; ballVX *= 0.8f; }
                    if (catchT >= 1.1f) advanceThrow();
                    break;
            }
        }

        private void advanceThrow() {
            catchRound++;
            if (catchRound >= 6) { catchPhase = 4; catchT = 0; sound(Sfx.STAR); }
            else nextThrow();
        }

        // ------------------------------------------------------------ 躲猫猫

        private static final int P_SHOW = 0, P_HIDE = 1, P_SWAP = 2, P_CHOOSE = 3, P_REVEAL = 4, P_DONE = 5;

        private void startPeek() {
            setMode(M_PEEK);
            peekRound = 0; peekFinds = 0;
            startPeekRound();
        }

        private void startPeekRound() {
            peekPhase = P_SHOW; peekT = 0;
            peekTarget = random.nextInt(3);
            for (int i = 0; i < 3; i++) { cushPos[i] = i; cushX[i] = SLOT_X[i]; cushY[i] = 0; lift[i] = 0; }
            swapsLeft = baby ? 0 : Math.min(3, peekRound);
            peekSel = 1; chosen = -1;
            petHideX = PX; petHideY = 0;
        }

        private int cushAt(int slot) { for (int i = 0; i < 3; i++) if (cushPos[i] == slot) return i; return 0; }

        private boolean peekKey(int d, boolean ok) {
            if (peekPhase == P_DONE) { if (ok && peekT > 0.5f) finishPeek(); return true; }
            if (peekPhase != P_CHOOSE) return true;
            if (d == 1 && peekSel < 2) { peekSel++; sound(Sfx.MOVE); }
            else if (d == 3 && peekSel > 0) { peekSel--; sound(Sfx.MOVE); }
            else if (ok) {
                chosen = cushAt(peekSel);
                peekPhase = P_REVEAL; peekT = 0;
                sound(Sfx.OPEN);
            }
            return true;
        }

        private void finishPeek() {
            need[FUN] = Math.min(1, need[FUN] + 0.25f);
            addXp(4);
            backToRoom(1);
            addStars(Math.max(1, peekFinds));
            hop(60); setExpr(E_HAPPY, 1.5f);
            save();
        }

        private void updatePeek(float dt) {
            peekT += dt;
            peekCursorX += (SLOT_X[peekSel] - peekCursorX) * Math.min(1, dt * 14);
            // 藏好的深度：宝宝模式只露出头顶的小芽当提示，平时整个藏住
            float hideDepth = baby ? 560 + 276 * petK * 0.8f - 600 : 270;
            switch (peekPhase) {
                case P_SHOW:
                    petHideX = PX; petHideY = 0;
                    if (peekT > 1.0f) { peekPhase = P_HIDE; peekT = 0; sound(Sfx.HOP); }
                    break;
                case P_HIDE: {
                    float e = easeInOutCubic(Math.min(1, peekT / 0.7f));
                    petHideX = PX + (cushX[peekTarget] - PX) * e;
                    petHideY = hideDepth * e - 60 * (float) Math.sin(Math.PI * e);
                    if (peekT >= 0.7f) {
                        peekT = 0;
                        if (swapsLeft > 0) { peekPhase = P_SWAP; pickSwap(); } else peekPhase = P_CHOOSE;
                    }
                    break;
                }
                case P_SWAP: {
                    float e = easeInOutCubic(Math.min(1, peekT / 0.6f));
                    float xa = SLOT_X[cushPos[swapA]], xb = SLOT_X[cushPos[swapB]];
                    cushX[swapA] = xa + (xb - xa) * e; cushY[swapA] = -70 * (float) Math.sin(Math.PI * e);
                    cushX[swapB] = xb + (xa - xb) * e; cushY[swapB] = 24 * (float) Math.sin(Math.PI * e);
                    petHideX = cushX[peekTarget];
                    if (peekT >= 0.6f) {
                        int t = cushPos[swapA]; cushPos[swapA] = cushPos[swapB]; cushPos[swapB] = t;
                        cushY[swapA] = cushY[swapB] = 0;
                        swapsLeft--; peekT = 0;
                        if (swapsLeft > 0) pickSwap(); else peekPhase = P_CHOOSE;
                    }
                    break;
                }
                case P_CHOOSE:
                    petHideX = cushX[peekTarget]; petHideY = hideDepth;
                    break;
                case P_REVEAL: {
                    lift[chosen] = easeOutBack(Math.min(1, peekT / 0.45f));
                    boolean found = chosen == peekTarget;
                    float popAt = found ? 0.25f : 1.0f;
                    if (!found && peekT >= 0.9f) lift[peekTarget] = easeOutBack(Math.min(1, (peekT - 0.9f) / 0.45f));
                    if (peekT >= popAt) {
                        float e = easeOutBack(Math.min(1, (peekT - popAt) / 0.4f));
                        petHideY = hideDepth * (1 - e) - 30 * e;
                    }
                    if (found && peekT >= 0.25f && peekT - dt < 0.25f) {
                        peekFinds++;
                        sound(Sfx.BOO); setExpr(E_WOW, 0.5f);
                        pop(petHideX, 300, "哇！", Color.rgb(255, 213, 79), 80);
                        burst(petHideX, 420, 16, B_HEART, Color.rgb(244, 143, 177));
                    }
                    if (!found && peekT - dt < 0.05f) sound(Sfx.GIGGLE);
                    if (!found && peekT >= 1.0f && peekT - dt < 1.0f) { sound(Sfx.BOO); setExpr(E_GIGGLE, 0.9f); pop(petHideX, 300, "在这里！", Color.WHITE, 60); }
                    if (found && peekT > 0.7f && tempT <= 0) setExpr(E_GIGGLE, 0.8f);
                    if (peekT >= (found ? 1.6f : 2.2f)) {
                        peekRound++;
                        if (peekRound >= 4) { peekPhase = P_DONE; peekT = 0; sound(Sfx.STAR); }
                        else startPeekRound();
                    }
                    break;
                }
            }
        }

        private void pickSwap() {
            int a = random.nextInt(3), b = (a + 1 + random.nextInt(2)) % 3;
            if (random.nextFloat() < 0.6f && a != peekTarget && b != peekTarget) a = peekTarget;   // 多半带着团团一起换
            swapA = a; swapB = b;
            sound(Sfx.MOVE);
        }

        // ------------------------------------------------------------ 洗澡

        private void startBath() {
            setMode(M_BATH);
            bathPhase = 0; bathT = 0;
            spongeX = PX - 260; spongeY = PY - 180; spongeVX = spongeVY = 0;
            nSpots = Math.min(8, 3 + Math.round((1 - need[CLEAN]) * 5));
            for (int i = 0; i < nSpots; i++) {
                float a = random.nextFloat() * 6.283f, r = (float) Math.sqrt(random.nextFloat());
                spotX[i] = (float) Math.cos(a) * r * 80;
                spotY[i] = -105 + (float) Math.sin(a) * r * 80;
                spotA[i] = 1;
            }
        }

        private void updateBath(float dt) {
            bathT += dt;
            switch (bathPhase) {
                case 0: if (bathT >= 0.6f) { bathPhase = 1; bathT = 0; } break;
                case 1: {
                    float ax = (right ? 1 : 0) - (left ? 1 : 0), ay = (down ? 1 : 0) - (up ? 1 : 0);
                    spongeVX += ax * 3000 * dt; spongeVY += ay * 3000 * dt;
                    if (ax == 0) spongeVX *= (float) Math.exp(-9 * dt);
                    if (ay == 0) spongeVY *= (float) Math.exp(-9 * dt);
                    float sp = (float) Math.hypot(spongeVX, spongeVY);
                    if (sp > 720) { spongeVX *= 720 / sp; spongeVY *= 720 / sp; }
                    spongeX = Math.max(PX - 320, Math.min(PX + 320, spongeX + spongeVX * dt));
                    spongeY = Math.max(PY - 360, Math.min(PY - 40, spongeY + spongeVY * dt));
                    scrubT -= dt;
                    boolean scrub = okHeld || scrubT > 0;
                    if (scrub) {
                        bubbleSpawn -= dt; bubbleSound -= dt;
                        if (bubbleSpawn <= 0) { bubbleSpawn = 0.05f; bubble(spongeX + (random.nextFloat() - 0.5f) * 70, spongeY + (random.nextFloat() - 0.5f) * 40); }
                        if (bubbleSound <= 0) { bubbleSound = 0.22f; sound(Sfx.BUBBLE); }
                        float rad = baby ? 110 : 85;
                        boolean any = false;
                        for (int i = 0; i < nSpots; i++) {
                            if (spotA[i] <= 0) continue;
                            float wx = PX + spotX[i] * petK, wy = PY - 20 + spotY[i] * petK;
                            if (Math.hypot(wx - spongeX, wy - spongeY) < rad) {
                                spotA[i] -= dt * (baby ? 3.5f : 2.4f);
                                if (spotA[i] <= 0) { spotA[i] = 0; burst(wx, wy, 6, B_STAR, Color.WHITE); sound(Sfx.STAR); }
                                any = true;
                            }
                        }
                        if (any && tempT <= 0) setExpr(E_GIGGLE, 0.5f);
                    }
                    lookTarget = Math.max(-1, Math.min(1, (spongeX - PX) / 300));
                    boolean clean = true;
                    for (int i = 0; i < nSpots; i++) if (spotA[i] > 0) clean = false;
                    if (clean) { bathPhase = 2; bathT = 0; sound(Sfx.SPLASH); }
                    break;
                }
                case 2:   // 冲水
                    for (int i = 0; i < 3; i++) drop(PX + (random.nextFloat() - 0.5f) * 260, 150);
                    if (bathT >= 1.3f) { bathPhase = 3; bathT = 0; wiggleT = 0; sound(Sfx.GIGGLE); }
                    break;
                case 3:   // 甩甩身体
                    if (random.nextFloat() < 0.5f) {
                        Bit b = bit(B_DROP, PX + (random.nextFloat() - 0.5f) * 200 * petK, PY - random.nextFloat() * 200 * petK, Color.rgb(129, 212, 250));
                        if (b != null) { b.vx = (random.nextFloat() - 0.5f) * 900; b.vy = -300 - random.nextFloat() * 300; }
                    }
                    if (bathT >= 0.9f) { bathPhase = 4; bathT = 0; }
                    break;
                case 4:
                    if (bathT >= 0.55f) {
                        need[CLEAN] = 1;
                        addXp(4);
                        backToRoom(2);
                        addStars(2);
                        hop(70); setExpr(E_HAPPY, 1.6f);
                        burst(PX, PY - 150 * petK, 18, B_STAR, Color.rgb(255, 255, 255));
                        save();
                    }
                    break;
            }
        }

        // ------------------------------------------------------------ 睡觉

        private void startSleep() {
            setMode(M_SLEEP);
            sleepPhase = 0; sleepT = 0; zzzT = 1;
            sleeping = true; sleepBefore = need[ENERGY];
            sound(Sfx.SLEEP);
            save();
        }

        private void wake() {
            sleepPhase = 2; sleepT = 0;
            sleeping = false;
            sound(Sfx.WAKE);
        }

        private void updateSleep(float dt) {
            sleepT += dt;
            if (sleepPhase == 0) {
                darkT = easeInOutCubic(Math.min(1, sleepT / 1.0f));
                if (sleepT >= 1) { sleepPhase = 1; sleepT = 0; }
            } else if (sleepPhase == 1) {
                darkT = 1;
                need[ENERGY] = Math.min(1, need[ENERGY] + dt / 20f);
                zzzT -= dt;
                if (zzzT <= 0) { zzzT = 1.3f; pop(PX + 90 * petK, PY - 250 * petK, "Z", Color.rgb(197, 202, 233), 48 + random.nextInt(20)); }
                if (need[ENERGY] >= 1 && sleepT > 3) wake();
            } else {
                darkT = 1 - easeInOutCubic(Math.min(1, sleepT / 1.0f));
                if (sleepT >= 1) {
                    if (sleepBefore < 0.8f) addStars(1);
                    addXp(2);
                    backToRoom(3);
                    hop(80); setExpr(E_HAPPY, 1.5f);
                    save();
                }
            }
        }

        // ------------------------------------------------------------ 帧循环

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
            cardT = Math.min(1, cardT + dt / 0.38f);
            rowT = Math.min(1, rowT + dt / 0.38f);
            starPulse = Math.max(0, starPulse - dt * 3);
            lockShake += dt;
            shownStars += (stars - shownStars) * Math.min(1, dt * 8);
            if (Math.abs(stars - shownStars) < 0.05f) shownStars = stars;
            for (int i = 0; i < 4; i++) shownNeed[i] += (need[i] - shownNeed[i]) * Math.min(1, dt * 5);
            updateBits(dt);
            updatePetAnim(dt);
            if (card != C_NONE) return;

            if (unlockT < 2.6f) { unlockT += dt; if (unlockT >= 2.6f) checkUnlock(); }
            saveT += dt;
            if (saveT > 10) { saveT = 0; save(); }

            if (stage == 0) { updateEgg(dt); return; }
            float rk = baby ? 0.6f : 1f;
            for (int i = 0; i < 4; i++) {
                if (i == ENERGY && mode == M_SLEEP) continue;
                if (i == FUN && (mode == M_CATCH || mode == M_PEEK)) continue;
                if (i == CLEAN && mode == M_BATH) continue;
                need[i] = Math.max(0.05f, need[i] - NEED_RATE[i] * rk * dt);
            }
            if (foodActive) updateFood(dt);
            if (growing) {
                growT += dt;
                float e = growT < 0.8f ? 0 : easeOutBack(Math.min(1, (growT - 0.8f) / 0.5f));
                petK = growFrom + (STAGE_K[stage] - growFrom) * e;
                if (growT >= 0.8f && growT - dt < 0.8f) {
                    burst(PX, PY - 150 * petK, 30, B_STAR, Color.rgb(255, 241, 118));
                    pop(PX, PY - 380, "长大啦！", Color.rgb(255, 213, 79), 76);
                }
                if (growT >= 1.8f) { growing = false; petK = STAGE_K[stage]; hop(90); setExpr(E_HAPPY, 2f); }
            }
            switch (mode) {
                case M_CATCH: updateCatch(dt); break;
                case M_PEEK: updatePeek(dt); break;
                case M_BATH: updateBath(dt); break;
                case M_SLEEP: updateSleep(dt); break;
                case M_ROOM: case M_FEED: case M_PLAYMENU: case M_DRESS:
                    if (!growing && !foodActive && unlockT >= 2.6f && stage < 3 && xp >= GROW_AT[stage + 1]) {
                        growing = true; growT = 0; growFrom = petK; stage++;
                        sound(Sfx.GROW); save();
                    }
                    break;
            }
            float rx = rowX(sel, rowCount());
            ringX += (rx - ringX) * Math.min(1, dt * 14);
            if (mode == M_DRESS) ringX2 += (rowX(sel, row2 == 0 ? 7 : 6) - ringX2) * Math.min(1, dt * 14);
            for (int i = 0; i < 8; i++) {
                boolean on = mode == M_DRESS ? (row2 == 0 && i == sel) : i == sel;
                rowScale[i] += ((on ? 1.22f : 1f) - rowScale[i]) * Math.min(1, dt * 12);
                boolean on2 = mode == M_DRESS && row2 == 1 && i == sel;
                rowScale2[i] += ((on2 ? 1.22f : 1f) - rowScale2[i]) * Math.min(1, dt * 12);
            }
        }

        private int rowCount() {
            switch (mode) {
                case M_FEED: return FOODS.length;
                case M_PLAYMENU: return GAMES.length;
                case M_DRESS: return row2 == 0 ? 7 : 6;
                default: return ACTIONS.length;
            }
        }

        private float rowX(int i, int n) {
            float gap = n > 6 ? 165 : 185;
            return W / 2 + (i - (n - 1) / 2f) * gap;
        }

        private void updateEgg(float dt) {
            eggWobV += (-140 * eggWob - 7 * eggWobV) * dt;
            eggWob += eggWobV * dt;
            if (hatchT < 0) return;
            hatchT += dt;
            if (hatchT >= 0.5f && hatchT - dt < 0.5f) {
                burst(PX, PY - 120, 30, B_STAR, Color.rgb(255, 241, 118));
                burst(PX, PY - 120, 12, B_HEART, Color.rgb(244, 143, 177));
            }
            if (hatchT >= 1.6f) {
                hatchT = -1; stage = 1; petK = STAGE_K[1];
                for (int i = 0; i < 4; i++) need[i] = 0.7f;
                hop(80); setExpr(E_HAPPY, 2f);
                pop(PX, PY - 330, "你好呀！", Color.rgb(255, 213, 79), 70);
                setMode(M_ROOM); sel = 0;
                addStars(1);
                save();
            }
        }

        private float mouthX() { return PX; }
        private float mouthY() { return PY - 92 * petK; }

        private void updateFood(float dt) {
            foodT += dt;
            if (foodT > 0.35f) mouth += (1 - mouth) * Math.min(1, dt * 12);
            if (foodT >= 0.6f) {
                int b = (int) ((foodT - 0.6f) / 0.32f);
                if (b > foodBites && foodBites < 3) {
                    foodBites = b;
                    sound(Sfx.CHOMP);
                    for (int i = 0; i < 5; i++) {
                        Bit bt = bit(B_CRUMB, mouthX() + (random.nextFloat() - 0.5f) * 50, mouthY(), Color.rgb(255, 204, 128));
                        if (bt != null) { bt.vx = (random.nextFloat() - 0.5f) * 300; bt.vy = -200 - random.nextFloat() * 200; }
                    }
                }
            }
            if (foodT >= 0.6f + 0.32f * 3) {
                foodActive = false;
                need[FOOD] = Math.min(1, need[FOOD] + FOOD_FILL[foodIdx]);
                need[FUN] = Math.min(1, need[FUN] + FOOD_FUN[foodIdx]);
                addXp(3);
                hop(60); setExpr(E_HAPPY, 1.4f);
                sound(Sfx.YUM);
                burst(PX, PY - 200 * petK, 6, B_HEART, Color.rgb(244, 143, 177));
                if (foodBefore < 0.85f) addStars(1);
                save();
            }
        }

        private void updatePetAnim(float dt) {
            hopT += dt;
            float hopDur = 0.5f;
            if (hopT >= hopDur && hopT - dt < hopDur) sqV -= 2.6f;   // 落地：压扁再弹回
            sqV += (-200 * sq - 11 * sqV) * dt;
            sq += sqV * dt;
            noT += dt; earT += dt; wiggleT += dt;
            tempT = Math.max(0, tempT - dt);
            blinkT -= dt;
            if (blinkT < -0.13f) blinkT = 2 + random.nextFloat() * 3;
            lookX += (lookTarget - lookX) * Math.min(1, dt * 7);
            armUp += (armTarget - armUp) * Math.min(1, dt * 10);
            if (!foodActive) mouth += (0 - mouth) * Math.min(1, dt * 10);
            if (armTarget > 0 && armTarget < 1 && armUp > armTarget - 0.05f) armTarget = 0;
            if (mode == M_ROOM && card == C_NONE && stage > 0) {
                lookTarget = Math.max(-1, Math.min(1, (rowX(sel, ACTIONS.length) - PX) / 700));
                idleT -= dt;
                if (idleT <= 0 && !busy()) {
                    idleT = 4 + random.nextFloat() * 4;
                    int r = random.nextInt(4);
                    if (r == 0 && avgNeed() > 0.5f) hop(35);
                    else if (r == 1) earT = 0;
                    else if (r == 2 && avgNeed() > 0.6f) { Bit b = bit(B_NOTE, PX + 100 * petK, PY - 230 * petK, Color.rgb(255, 255, 255)); if (b != null) { b.vx = 30; b.vy = -60; } }
                    else lookTarget = random.nextFloat() * 2 - 1;
                }
            } else if (mode == M_FEED) lookTarget = 0;
            bubbleK += ((mode == M_ROOM && lowestNeed() >= 0 && !busy() ? 1 : 0) - bubbleK) * Math.min(1, dt * 6);
        }

        private float avgNeed() { return (need[0] + need[1] + need[2] + need[3]) / 4; }

        private int lowestNeed() {
            int idx = -1; float mn = 0.35f;
            for (int i = 0; i < 4; i++) if (need[i] < mn) { mn = need[i]; idx = i; }
            return idx;
        }

        private int expr() {
            if (growing && growT < 0.8f) return E_WOW;
            if (mode == M_SLEEP && sleepPhase < 2) return E_SLEEP;
            if (noT < 0.9f) return E_NO;
            if (tempT > 0) return tempExpr;
            if (foodActive) return foodT > 0.6f ? E_EAT : E_WOW;
            float mn = Math.min(Math.min(need[0], need[1]), need[2]);
            if (mn < 0.22f) return E_SAD;
            if (need[ENERGY] < 0.25f) return E_SLEEPY;
            if (avgNeed() > 0.7f) return E_HAPPY;
            return E_NORMAL;
        }

        // ------------------------------------------------------------ 粒子 / 飘字

        private Bit bit(int type, float x, float y, int color) {
            for (Bit b : bits) {
                if (b.on) continue;
                b.on = true; b.type = type; b.x = x; b.y = y; b.color = color;
                b.vx = 0; b.vy = 0; b.max = b.life = 0.7f + random.nextFloat() * 0.4f;
                b.size = 1; b.ph = random.nextFloat() * 6.28f;
                return b;
            }
            return null;
        }

        private void burst(float x, float y, int n, int type, int color) {
            for (int i = 0; i < n; i++) {
                Bit b = bit(type, x, y, color);
                if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 200 + random.nextFloat() * 380;
                b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
            }
        }

        private void bubble(float x, float y) {
            Bit b = bit(B_BUBBLE, x, y, Color.WHITE);
            if (b == null) return;
            b.vx = (random.nextFloat() - 0.5f) * 40; b.vy = -60 - random.nextFloat() * 80;
            b.size = 0.6f + random.nextFloat() * 0.8f;
            b.max = b.life = 1.2f + random.nextFloat() * 0.8f;
        }

        private void drop(float x, float y) {
            Bit b = bit(B_DROP, x, y, Color.rgb(129, 212, 250));
            if (b == null) return;
            b.vy = 500 + random.nextFloat() * 200;
            b.max = b.life = 0.9f;
        }

        private void updateBits(float dt) {
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt;
                if (b.life <= 0) { b.on = false; continue; }
                switch (b.type) {
                    case B_BUBBLE: b.x += (b.vx + (float) Math.sin(time * 3 + b.ph) * 30) * dt; b.y += b.vy * dt; break;
                    case B_HEART: case B_NOTE: b.vx *= (float) Math.exp(-2 * dt); b.vy = b.vy * (float) Math.exp(-2 * dt) - 60 * dt; b.x += b.vx * dt; b.y += b.vy * dt; break;
                    case B_CRUMB: case B_DROP: b.vy += 1500 * dt; b.x += b.vx * dt; b.y += b.vy * dt; break;
                    default: b.vy += 700 * dt; b.vx *= (float) Math.exp(-1.5f * dt); b.x += b.vx * dt; b.y += b.vy * dt;
                }
            }
            for (Pop p : pops) { if (p.on) { p.age += dt; if (p.age >= p.life) p.on = false; } }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop best = pops[0];
            for (Pop p : pops) { if (!p.on) { best = p; break; } if (p.age > best.age) best = p; }
            best.on = true; best.x = x; best.y = y; best.s = s; best.color = color; best.size = size; best.age = 0; best.life = 1.1f;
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
            drawRoom(c, w, h);
            if (stage == 0) drawEggScene(c);
            else {
                switch (mode) {
                    case M_CATCH: drawCatch(c); break;
                    case M_PEEK: drawPeek(c, w); break;
                    case M_BATH: drawBath(c); break;
                    default: drawRoomPet(c); break;
                }
            }
            if (mode == M_SLEEP && darkT > 0) drawNight(c, w, h);
            drawBits(c);
            drawPops(c);
            if (stage > 0) drawRows(c);
            drawHud(c);
            if (unlockT < 2.6f) drawUnlock(c, w, h);
            if (card != C_NONE) drawCard(c, w, h);
        }

        private void drawRoom(Canvas c, int w, int h) {
            if (shaderH != h) {
                wallShader = new LinearGradient(0, Y(0), 0, Y(FLOOR), Color.rgb(255, 243, 224), Color.rgb(255, 224, 204), Shader.TileMode.CLAMP);
                floorShader = new LinearGradient(0, Y(FLOOR), 0, Y(H), Color.rgb(215, 167, 120), Color.rgb(176, 124, 84), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，避免残留透明度
            paint.setShader(wallShader);
            c.drawRect(0, 0, w, Y(FLOOR), paint);
            paint.setColor(Color.WHITE);
            paint.setShader(floorShader);
            c.drawRect(0, Y(FLOOR), w, h, paint);
            paint.setShader(null);
            // 墙纸小圆点
            paint.setColor(Color.argb(40, 255, 171, 145));
            for (int i = 0; i < 9; i++) for (int j = 0; j < 4; j++)
                c.drawCircle(X(90 + i * 180 + (j % 2) * 90), Y(110 + j * 130), 10 * s, paint);
            // 地板缝
            paint.setColor(Color.argb(50, 90, 50, 20));
            for (int i = 0; i < 4; i++) c.drawRect(0, Y(FLOOR + 40 + i * 70), w, Y(FLOOR + 43 + i * 70), paint);
            paint.setColor(Color.rgb(239, 200, 170));
            c.drawRect(0, Y(FLOOR - 16), w, Y(FLOOR), paint);
            // 窗户
            float night = mode == M_SLEEP ? darkT : 0;
            rect.set(X(140), Y(150), X(440), Y(410));
            paint.setColor(Color.rgb(255, 255, 255));
            c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            rect.set(X(158), Y(168), X(422), Y(392));
            paint.setColor(lerpColor(Color.rgb(144, 202, 249), Color.rgb(26, 35, 126), night));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            if (night < 0.5f) {
                paint.setColor(Color.argb((int) (255 * (1 - night * 2)), 255, 235, 59));
                c.drawCircle(X(370), Y(220), 30 * s, paint);
                paint.setColor(Color.argb((int) (230 * (1 - night * 2)), 255, 255, 255));
                float cx = 200 + (time * 8) % 200;
                c.drawCircle(X(cx), Y(300), 22 * s, paint);
                c.drawCircle(X(cx + 26), Y(290), 28 * s, paint);
                c.drawCircle(X(cx + 54), Y(302), 20 * s, paint);
            } else {
                paint.setColor(Color.argb((int) (255 * (night * 2 - 1)), 255, 249, 196));
                c.drawCircle(X(360), Y(225), 30 * s, paint);
                paint.setColor(lerpColor(Color.rgb(144, 202, 249), Color.rgb(26, 35, 126), night));
                c.drawCircle(X(376), Y(215), 26 * s, paint);
            }
            paint.setColor(Color.WHITE);
            c.drawRect(X(286), Y(168), X(294), Y(392), paint);
            c.drawRect(X(158), Y(276), X(422), Y(284), paint);
            // 窗帘
            paint.setColor(Color.rgb(244, 143, 177));
            path.reset(); path.moveTo(X(120), Y(130)); path.lineTo(X(200), Y(130)); path.quadTo(X(165), Y(280), X(190), Y(430)); path.lineTo(X(120), Y(430)); path.close();
            c.drawPath(path, paint);
            path.reset(); path.moveTo(X(460), Y(130)); path.lineTo(X(380), Y(130)); path.quadTo(X(415), Y(280), X(390), Y(430)); path.lineTo(X(460), Y(430)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(188, 143, 98));
            rect.set(X(100), Y(118), X(480), Y(134));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            // 装饰
            for (int i = 0; i < 6; i++) if ((decor & (1 << i)) != 0) {
                float[] p = decorPos(i);
                c.save();
                c.translate(X(p[0]), Y(p[1]));
                c.scale(s, s);
                drawDecor(c, i);
                c.restore();
            }
        }

        private float[] decorPos(int i) {
            switch (i) {
                case 0: return new float[]{1440, 470};   // 气球
                case 1: return new float[]{1180, 250};   // 挂画
                case 2: return new float[]{1450, 700};   // 盆栽
                case 3: return new float[]{800, 60};     // 彩灯
                case 4: return new float[]{PX, PY + 6};  // 地毯
                default: return new float[]{210, 690};   // 鱼缸
            }
        }

        /** 房间装饰：原点在摆放位置。 */
        private void drawDecor(Canvas c, int i) {
            switch (i) {
                case 0: {   // 一串气球
                    int[] cols = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(66, 165, 245)};
                    for (int k = 0; k < 3; k++) {
                        float bx = (k - 1) * 46 + (float) Math.sin(time * 1.3f + k) * 8, by = -150 - (k == 1 ? 40 : 0);
                        paint.setColor(Color.argb(140, 120, 120, 120)); paint.setStrokeWidth(2.5f);
                        c.drawLine(bx, by + 45, 0, 120, paint);
                        paint.setColor(cols[k]);
                        rect.set(bx - 38, by - 48, bx + 38, by + 46);
                        c.drawOval(rect, paint);
                        paint.setColor(Color.argb(110, 255, 255, 255));
                        rect.set(bx - 22, by - 34, bx - 8, by - 8);
                        c.drawOval(rect, paint);
                    }
                    break;
                }
                case 1: {   // 挂画：太阳和小山
                    paint.setColor(Color.rgb(141, 110, 99));
                    rect.set(-110, -80, 110, 80); c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(Color.rgb(179, 229, 252));
                    rect.set(-94, -64, 94, 64); c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(50, -30, 18, paint);
                    paint.setColor(Color.rgb(129, 199, 132));
                    path.reset(); path.moveTo(-94, 64); path.lineTo(-40, -10); path.lineTo(10, 64); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(102, 187, 106));
                    path.reset(); path.moveTo(-20, 64); path.lineTo(40, 0); path.lineTo(94, 64); path.close(); c.drawPath(path, paint);
                    break;
                }
                case 2: {   // 盆栽
                    paint.setColor(Color.rgb(102, 187, 106));
                    for (int k = -2; k <= 2; k++) {
                        c.save(); c.rotate(k * 22 + (float) Math.sin(time * 1.5f + k) * 3, 0, -60);
                        rect.set(-18, -190, 18, -60); c.drawOval(rect, paint);
                        c.restore();
                    }
                    paint.setColor(Color.rgb(230, 126, 34));
                    path.reset(); path.moveTo(-60, -70); path.lineTo(60, -70); path.lineTo(45, 30); path.lineTo(-45, 30); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(211, 84, 0)); rect.set(-66, -80, 66, -56); c.drawRoundRect(rect, 8, 8, paint);
                    break;
                }
                case 3: {   // 一串彩灯
                    paint.setColor(Color.argb(160, 90, 70, 60)); paint.setStrokeWidth(3);
                    paint.setStyle(Paint.Style.STROKE);
                    path.reset(); path.moveTo(-560, 0); path.quadTo(-280, 70, 0, 0); path.quadTo(280, 70, 560, 0);
                    c.drawPath(path, paint);
                    paint.setStyle(Paint.Style.FILL);
                    int[] cols = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
                    for (int k = 0; k < 14; k++) {
                        float t = k / 13f, lx = -560 + t * 1120, seg = (t * 2) % 1;
                        float ly = 4 * 35 * seg * (1 - seg) + 10;
                        float tw = 0.6f + 0.4f * (float) Math.sin(time * 3 + k * 1.7f);
                        int col = cols[k % 5];
                        paint.setColor((col & 0x00FFFFFF) | ((int) (80 * tw) << 24));
                        c.drawCircle(lx, ly, 22, paint);
                        paint.setColor(col);
                        c.drawCircle(lx, ly, 10, paint);
                    }
                    break;
                }
                case 4: {   // 圆地毯
                    paint.setColor(Color.rgb(206, 147, 216));
                    rect.set(-300, -50, 300, 50); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(225, 190, 231));
                    rect.set(-230, -36, 230, 36); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(186, 104, 200));
                    rect.set(-150, -22, 150, 22); c.drawOval(rect, paint);
                    break;
                }
                default: {   // 小桌子上的鱼缸
                    paint.setColor(Color.rgb(161, 136, 127));
                    rect.set(-90, -10, 90, 10); c.drawRoundRect(rect, 6, 6, paint);
                    c.drawRect(-70, 10, -58, 110, paint); c.drawRect(58, 10, 70, 110, paint);
                    paint.setColor(Color.argb(150, 129, 212, 250));
                    c.drawCircle(0, -80, 72, paint);
                    paint.setColor(Color.argb(200, 255, 255, 255));
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4);
                    c.drawCircle(0, -80, 72, paint);
                    paint.setStyle(Paint.Style.FILL);
                    float fx = (float) Math.sin(time * 0.9f) * 34, dir = (float) Math.cos(time * 0.9f) >= 0 ? 1 : -1;
                    paint.setColor(Color.rgb(255, 152, 0));
                    rect.set(fx - 20, -92, fx + 20, -68); c.drawOval(rect, paint);
                    path.reset(); path.moveTo(fx - dir * 16, -80); path.lineTo(fx - dir * 34, -94); path.lineTo(fx - dir * 34, -66); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.BLACK); c.drawCircle(fx + dir * 10, -83, 3, paint);
                    paint.setColor(Color.rgb(102, 187, 106));
                    rect.set(-40, -30, -26, 0); c.drawOval(rect, paint);
                    break;
                }
            }
        }

        private void drawRoomPet(Canvas c) {
            // 地上的影子
            float hopY = hopY();
            paint.setColor(Color.argb((int) (60 - 20 * Math.min(1, -hopY / 100)), 0, 0, 0));
            rect.set(X(PX - 110 * petK), Y(PY - 14), X(PX + 110 * petK), Y(PY + 16));
            c.drawOval(rect, paint);
            float glow = growing && growT < 1.2f ? (float) Math.sin(Math.PI * Math.min(1, growT / 1.2f)) : 0;
            float spin = growing && growT < 0.8f ? 360 * easeInOutCubic(growT / 0.8f) : 0;
            drawPet(c, PX, PY + hopY, petK, spin, glow, stage);
            // 想要什么：头顶的小泡泡
            int ln = lowestNeed();
            if (bubbleK > 0.02f && ln >= 0 && mode == M_ROOM) {
                float bx = PX + 150 * petK, by = PY - 300 * petK - 30 + (float) Math.sin(time * 2.2f) * 6;
                float k = easeOutBack(Math.min(1, bubbleK));
                c.save(); c.scale(k, k, X(bx), Y(by + 50));
                paint.setColor(Color.WHITE);
                c.drawCircle(X(bx - 60), Y(by + 58), 10 * s, paint);
                c.drawCircle(X(bx - 38), Y(by + 40), 15 * s, paint);
                c.drawCircle(X(bx), Y(by), 52 * s, paint);
                emoji(c, NEED_ICON[ln], bx, by, 54, 255);
                c.restore();
            }
            if (foodActive) drawFood(c);
            if (mode == M_SLEEP) { /* 夜晚在 drawNight 里 */ }
        }

        private float hopY() {
            if (hopT >= 0.5f) return 0;
            return -hopH * (float) Math.sin(Math.PI * hopT / 0.5f);
        }

        private void drawFood(Canvas c) {
            float x, y, k;
            if (foodT < 0.6f) {
                float p = easeInOutCubic(foodT / 0.6f);
                x = foodFromX + (mouthX() - foodFromX) * p;
                y = foodFromY + (mouthY() + 10 - foodFromY) * p - 220 * (float) Math.sin(Math.PI * p);
                k = 1 - 0.25f * p;
            } else {
                float b = (foodT - 0.6f) / 0.32f;
                int whole = (int) b;
                float frac = b - whole;
                float from = 0.75f * (1 - whole / 3f), to = 0.75f * (1 - (whole + 1) / 3f);
                k = from + (to - from) * easeOutBack(Math.min(1, frac * 2.5f));
                x = mouthX(); y = mouthY() + 10;
            }
            if (k > 0.02f) emoji(c, FOODS[foodIdx], x, y, 80 * k, 255);
        }

        // ---- 团团本体：原点在脚底中间，往上画。未缩放单位：身体宽 220、高 215。
        private void drawPet(Canvas c, float x, float y, float k, float rot, float glow, int st) {
            int body = Color.rgb(156, 219, 166), dark = Color.rgb(102, 187, 116), belly = Color.rgb(241, 248, 233);
            float breath = (float) Math.sin(time * 2.4f) * 0.015f;
            float sx = 1 + sq - breath, sy = 1 - sq + breath;
            float tilt = 0;
            if (noT < 0.9f) tilt = (float) Math.sin(noT * 22) * 9 * (1 - noT / 0.9f);
            if (wiggleT < 0.9f) tilt = (float) Math.sin(wiggleT * 30) * 12 * (1 - wiggleT / 0.9f);
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(tilt + rot, 0, -100 * k * s);
            c.scale(s * k * sx, s * k * sy);
            int e = expr();
            // 尾巴（小叶子）
            if (st >= 2) {
                c.save();
                c.rotate(-20 + (float) Math.sin(time * (avgNeed() > 0.6f ? 7 : 2.5f)) * 12, 90, -40);
                paint.setColor(dark);
                rect.set(80, -90, 150, -50); c.drawOval(rect, paint);
                c.restore();
            }
            // 耳朵
            float ear = earT < 0.8f ? (float) Math.sin(earT * 25) * 14 * (1 - earT / 0.8f) : 0;
            if (st >= 2) {
                for (int sd = -1; sd <= 1; sd += 2) {
                    c.save();
                    c.rotate(sd * (st == 3 ? 35 : 20) + sd * ear, sd * 62, -180);
                    paint.setColor(st == 3 ? dark : body);
                    if (st == 3) rect.set(sd * 62 - 22, -275, sd * 62 + 22, -165);
                    else rect.set(sd * 62 - 26, -235, sd * 62 + 26, -175);
                    c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(200, 230, 201));
                    if (st == 3) rect.set(sd * 62 - 9, -255, sd * 62 + 9, -180);
                    else rect.set(sd * 62 - 12, -222, sd * 62 + 12, -186);
                    c.drawOval(rect, paint);
                    c.restore();
                }
            }
            // 头顶的小芽
            float sway = (float) Math.sin(time * 1.8f) * 8 + ear * 0.6f;
            c.save();
            c.rotate(sway, 0, -205);
            paint.setColor(Color.rgb(85, 139, 47)); paint.setStrokeWidth(7);
            c.drawLine(0, -205, 0, -250, paint);
            paint.setColor(Color.rgb(124, 179, 66));
            c.save(); c.rotate(-35, 0, -248); rect.set(-4, -276, 50, -248); c.drawOval(rect, paint); c.restore();
            if (st >= 2) { c.save(); c.rotate(35, 0, -248); rect.set(-50, -276, 4, -248); c.drawOval(rect, paint); c.restore(); }
            if (st >= 3) {
                paint.setColor(Color.rgb(248, 187, 208));
                for (int p = 0; p < 5; p++) {
                    double a = p * Math.PI * 2 / 5 + time * 0.3;
                    c.drawCircle((float) Math.cos(a) * 12, -262 + (float) Math.sin(a) * 12, 10, paint);
                }
                paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(0, -262, 8, paint);
            }
            c.restore();
            // 手臂（接球时举起来）
            for (int sd = -1; sd <= 1; sd += 2) {
                c.save();
                c.rotate(sd * (-10 - 120 * armUp), sd * 95, -95);
                paint.setColor(dark);
                rect.set(sd * 95 - 20, -100, sd * 95 + 20, -30); c.drawOval(rect, paint);
                c.restore();
            }
            // 身体
            paint.setColor(body);
            rect.set(-110, -215, 110, 4); c.drawOval(rect, paint);
            paint.setColor(belly);
            rect.set(-68, -120, 68, -6); c.drawOval(rect, paint);
            // 脚
            paint.setColor(dark);
            rect.set(-78, -18, -22, 10); c.drawOval(rect, paint);
            rect.set(22, -18, 78, 10); c.drawOval(rect, paint);
            drawFace(c, e);
            if (hat >= 0) { c.save(); c.translate(0, -208); drawHat(c, hat); c.restore(); }
            if (glow > 0) {   // 长大时发光
                paint.setColor(Color.argb((int) (220 * glow), 255, 255, 255));
                rect.set(-118, -222, 118, 10); c.drawOval(rect, paint);
            }
            c.restore();
        }

        private void drawFace(Canvas c, int e) {
            float lx = lookX * 9;
            boolean blink = blinkT < 0 && (e == E_NORMAL || e == E_SAD || e == E_WOW || e == E_SLEEPY);
            paint.setColor(Color.rgb(255, 171, 145));   // 腮红
            c.drawCircle(-72, -100, 14, paint);
            c.drawCircle(72, -100, 14, paint);
            int ink = Color.rgb(40, 50, 40);
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int sd = -1; sd <= 1; sd += 2) {
                float ex = sd * 42, ey = -132;
                if (blink || e == E_SLEEP) {
                    paint.setColor(ink); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6);
                    rect.set(ex - 15, ey - 10, ex + 15, ey + 8); c.drawArc(rect, 20, 140, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else if (e == E_HAPPY || e == E_EAT) {
                    paint.setColor(ink); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6);
                    rect.set(ex - 15, ey - 6, ex + 15, ey + 18); c.drawArc(rect, 200, 140, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else if (e == E_GIGGLE || e == E_NO) {
                    paint.setColor(ink); paint.setStrokeWidth(6);
                    c.drawLine(ex - sd * 12, ey - 10, ex + sd * 10, ey, paint);
                    c.drawLine(ex + sd * 10, ey, ex - sd * 12, ey + 10, paint);
                } else {
                    float r = e == E_WOW ? 22 : 17;
                    paint.setColor(Color.WHITE); c.drawCircle(ex, ey, r, paint);
                    paint.setColor(ink); c.drawCircle(ex + lx, ey + 2, e == E_WOW ? 9 : 11, paint);
                    paint.setColor(Color.WHITE); c.drawCircle(ex + lx + 4, ey - 3, 4, paint);
                    if (e == E_SLEEPY) {   // 半闭的眼皮
                        paint.setColor(Color.rgb(156, 219, 166));
                        rect.set(ex - r - 2, ey - r - 2, ex + r + 2, ey + 1); c.drawRect(rect, paint);
                    }
                    if (e == E_SAD) {   // 八字眉
                        paint.setColor(ink); paint.setStrokeWidth(5);
                        c.drawLine(ex - sd * 16, ey - 32, ex + sd * 12, ey - 24, paint);
                    }
                }
            }
            paint.setStrokeWidth(6);
            float my = -92;
            switch (e) {
                case E_HAPPY: case E_GIGGLE:
                    paint.setColor(Color.rgb(121, 85, 72));
                    rect.set(-24, my - 12, 24, my + 22); c.drawArc(rect, 0, 180, true, paint);
                    paint.setColor(Color.rgb(240, 98, 146));
                    rect.set(-12, my + 6, 12, my + 20); c.drawOval(rect, paint);
                    break;
                case E_SAD:
                    paint.setColor(ink); paint.setStyle(Paint.Style.STROKE);
                    rect.set(-16, my, 16, my + 18); c.drawArc(rect, 200, 140, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    break;
                case E_EAT: case E_WOW: {
                    float o = e == E_WOW ? 0.7f : 0.25f + 0.75f * mouth;
                    paint.setColor(Color.rgb(121, 85, 72));
                    rect.set(-20, my - 14 * o, 20, my + 26 * o); c.drawOval(rect, paint);
                    break;
                }
                case E_SLEEP:
                    paint.setColor(Color.rgb(121, 85, 72));
                    c.drawCircle(0, my + 4, 7, paint);
                    break;
                case E_NO: case E_SLEEPY:
                    paint.setColor(ink);
                    c.drawLine(-14, my + 4, 14, my + 4, paint);
                    break;
                default:
                    paint.setColor(ink); paint.setStyle(Paint.Style.STROKE);
                    rect.set(-18, my - 12, 18, my + 10); c.drawArc(rect, 20, 140, false, paint);
                    paint.setStyle(Paint.Style.FILL);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
        }

        /** 帽子：原点在头顶中间。 */
        private void drawHat(Canvas c, int i) {
            switch (i) {
                case 0: {   // 蝴蝶结（歪在一边）
                    c.save(); c.translate(56, 20); c.rotate(-15);
                    paint.setColor(Color.rgb(240, 98, 146));
                    path.reset(); path.moveTo(0, 0); path.lineTo(-50, -30); path.lineTo(-50, 30); path.close(); c.drawPath(path, paint);
                    path.reset(); path.moveTo(0, 0); path.lineTo(50, -30); path.lineTo(50, 30); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(248, 187, 208)); c.drawCircle(0, 0, 14, paint);
                    c.restore();
                    break;
                }
                case 1: {   // 派对尖帽
                    paint.setColor(Color.rgb(66, 165, 245));
                    path.reset(); path.moveTo(-50, 10); path.lineTo(50, 10); path.lineTo(6, -120); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(255, 235, 59));
                    path.reset(); path.moveTo(-34, -30); path.lineTo(30, -30); path.lineTo(24, -48); path.lineTo(-26, -48); path.close(); c.drawPath(path, paint);
                    path.reset(); path.moveTo(-14, -78); path.lineTo(18, -78); path.lineTo(14, -92); path.lineTo(-8, -92); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(239, 83, 80)); c.drawCircle(6, -124, 15, paint);
                    break;
                }
                case 2: {   // 小花环
                    int[] cols = {Color.rgb(244, 143, 177), Color.rgb(255, 241, 118), Color.rgb(206, 147, 216), Color.WHITE};
                    for (int k = 0; k < 7; k++) {
                        double a = Math.PI + k * Math.PI / 6;
                        float fx = (float) Math.cos(a) * 92, fy = 20 + (float) Math.sin(a) * 40;
                        paint.setColor(cols[k % 4]);
                        for (int p = 0; p < 5; p++) {
                            double b = p * Math.PI * 2 / 5;
                            c.drawCircle(fx + (float) Math.cos(b) * 10, fy + (float) Math.sin(b) * 10, 9, paint);
                        }
                        paint.setColor(Color.rgb(255, 193, 7)); c.drawCircle(fx, fy, 6, paint);
                    }
                    break;
                }
                case 3: {   // 毛线帽
                    paint.setColor(Color.rgb(255, 112, 67));
                    rect.set(-86, -70, 86, 70); c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.rgb(255, 204, 188));
                    rect.set(-92, -6, 92, 22); c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(Color.WHITE); c.drawCircle(0, -76, 18, paint);
                    break;
                }
                case 4: {   // 金皇冠
                    paint.setColor(Color.rgb(255, 202, 40));
                    path.reset(); path.moveTo(-60, 14); path.lineTo(-64, -50); path.lineTo(-32, -18); path.lineTo(0, -66); path.lineTo(32, -18); path.lineTo(64, -50); path.lineTo(60, 14); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(239, 83, 80)); c.drawCircle(0, -6, 10, paint);
                    paint.setColor(Color.rgb(66, 165, 245)); c.drawCircle(-36, 0, 8, paint); c.drawCircle(36, 0, 8, paint);
                    paint.setColor(Color.argb(150, 255, 255, 255));
                    float tw = (float) Math.sin(time * 4) * 0.5f + 0.5f;
                    c.drawCircle(0, -66, 6 * tw + 2, paint);
                    break;
                }
                default: {   // 小礼帽
                    paint.setColor(Color.rgb(55, 71, 79));
                    rect.set(-80, 0, 80, 20); c.drawRoundRect(rect, 10, 10, paint);
                    rect.set(-50, -100, 50, 6); c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(Color.rgb(229, 57, 53));
                    rect.set(-50, -30, 50, -10); c.drawRect(rect, paint);
                    break;
                }
            }
        }

        private void drawEggScene(Canvas c) {
            float rot = eggWob, shake = 0, scale = 1;
            if (hatchT >= 0 && hatchT < 0.5f) shake = (float) Math.sin(hatchT * 60) * 10;
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(PX - 110), Y(PY - 14), X(PX + 110), Y(PY + 16)); c.drawOval(rect, paint);
            // 软软的小窝
            paint.setColor(Color.rgb(255, 224, 178));
            rect.set(X(PX - 170), Y(PY - 50), X(PX + 170), Y(PY + 30)); c.drawOval(rect, paint);
            if (hatchT >= 0.5f) {   // 蛋壳飞开，团团冒出来
                float t = Math.min(1, (hatchT - 0.5f) / 0.7f);
                float pk = STAGE_K[1] * easeOutBack(t);
                if (pk > 0.01f) drawPet(c, PX, PY, pk, 0, 1 - t, 1);
                float fly = easeOutCubic(t);
                int a = (int) (255 * (1 - t));
                c.save(); c.translate(X(PX - 60 - 200 * fly), Y(PY - 200 - 160 * fly + 300 * t * t)); c.rotate(-200 * fly); c.scale(s, s);
                drawEggHalf(c, true, a); c.restore();
                c.save(); c.translate(X(PX + 60 + 200 * fly), Y(PY - 120 - 80 * fly + 300 * t * t)); c.rotate(160 * fly); c.scale(s, s);
                drawEggHalf(c, false, a); c.restore();
                return;
            }
            c.save();
            c.translate(X(PX + shake), Y(PY - 10));
            c.rotate(rot);
            c.scale(s * scale, s * scale);
            paint.setColor(Color.rgb(255, 253, 231));
            rect.set(-100, -270, 100, 0); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(165, 214, 167));
            c.drawCircle(-40, -180, 18, paint); c.drawCircle(36, -120, 22, paint); c.drawCircle(-30, -60, 14, paint); c.drawCircle(50, -210, 12, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(-70, -240, -30, -160); c.drawOval(rect, paint);
            // 裂纹
            paint.setColor(Color.rgb(121, 85, 72)); paint.setStrokeWidth(5); paint.setStrokeCap(Paint.Cap.ROUND);
            int cracks = Math.min(eggTaps, 7);
            for (int i = 0; i < cracks; i++) {
                float cx = -70 + i * 22, cy = -150 + (i % 2) * 18;
                c.drawLine(cx, cy, cx + 11, cy - 16, paint);
                c.drawLine(cx + 11, cy - 16, cx + 22, cy, paint);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            c.restore();
            if (hatchT < 0) {   // 提示：按 OK
                float b = (float) Math.abs(Math.sin(time * 3.5f));
                float k = 1 + 0.08f * b;
                c.save(); c.scale(k, k, X(PX), Y(PY + 110));
                paint.setColor(Color.argb(200, 255, 255, 255));
                rect.set(X(PX - 70), Y(PY + 72), X(PX + 70), Y(PY + 148)); c.drawRoundRect(rect, 38 * s, 38 * s, paint);
                text.setTextSize(44 * s); text.setColor(Color.rgb(102, 187, 116));
                c.drawText("OK", X(PX), Y(PY + 126), text);
                c.restore();
                emoji(c, "👆", PX + 120, PY + 90 - 20 * b, 60, 255);
            }
        }

        private void drawEggHalf(Canvas c, boolean top, int a) {
            paint.setColor(Color.argb(a, 255, 253, 231));
            if (top) { rect.set(-100, -130, 100, 130); c.drawArc(rect, 180, 180, true, paint); }
            else { rect.set(-100, -130, 100, 130); c.drawArc(rect, 0, 180, true, paint); }
            paint.setColor(Color.argb(a, 165, 214, 167));
            c.drawCircle(top ? -30 : 30, top ? -60 : 50, 16, paint);
        }

        private void drawCatch(Canvas c) {
            float hopY = hopY();
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(PX - 110 * petK), Y(PY - 14), X(PX + 110 * petK), Y(PY + 16)); c.drawOval(rect, paint);
            drawPet(c, PX, PY + hopY, petK, 0, 0, stage);
            // 扔球的小手
            float wind = catchPhase == 0 ? easeInOutCubic(Math.min(1, catchT / 0.7f)) : 0;
            float throwK = catchPhase == 1 ? Math.max(0, 1 - catchT / 0.25f) : 0;
            c.save();
            c.rotate(-30 * wind + 40 * throwK, X(220), Y(640));
            emoji(c, "✋", 220, 600, 120, 255);
            c.restore();
            float p = catchPhase == 1 ? catchT / throwDur : 0;
            // 接球圈：从大缩到小，变绿就按 OK
            if (catchPhase == 1) {
                float wa = winA();
                boolean inWin = p >= wa && p <= 1.05f;
                float r = inWin ? 70 : 70 + 120 * (1 - easeOutCubic(Math.min(1, p / wa)));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth((inWin ? 12 : 7) * s);
                paint.setColor(inWin ? Color.argb(230, 118, 255, 3) : Color.argb(170, 255, 255, 255));
                c.drawCircle(X(catchX()), Y(catchY()), r * s * (inWin ? 1 + 0.06f * (float) Math.sin(time * 20) : 1), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            // 球
            if (catchPhase == 0) { ballX = 260; ballY = 560 - 30 * wind; }
            if (catchPhase != 4) {
                float shadowK = Math.max(0.3f, 1 - (PY - ballY) / 600);
                paint.setColor(Color.argb((int) (50 * shadowK), 0, 0, 0));
                rect.set(X(ballX - 40 * shadowK), Y(PY - 8), X(ballX + 40 * shadowK), Y(PY + 8)); c.drawOval(rect, paint);
                drawBall(c, ballX, ballY, 42);
            }
            // 第几球
            for (int i = 0; i < 6; i++) {
                float dx = W / 2 + (i - 2.5f) * 70, dy = 820;
                boolean done = i < catchRound;
                paint.setColor(done ? Color.rgb(255, 213, 79) : Color.argb(110, 255, 255, 255));
                c.drawCircle(X(dx), Y(dy), (i == catchRound ? 22 : 16) * s, paint);
            }
            if (catchPhase == 4) drawResult(c, "⚾", catches, catchT);
        }

        private void drawBall(Canvas c, float x, float y, float r) {
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(ballRot);
            int[] cols = {Color.rgb(239, 83, 80), Color.rgb(255, 235, 59), Color.rgb(66, 165, 245)};
            rect.set(-r * s, -r * s, r * s, r * s);
            for (int i = 0; i < 6; i++) { paint.setColor(i % 2 == 0 ? cols[i / 2] : Color.WHITE); c.drawArc(rect, i * 60, 60, true, paint); }
            paint.setColor(Color.WHITE); c.drawCircle(0, 0, r * 0.25f * s, paint);
            c.restore();
        }

        /** 小游戏结算：大图标 × 次数，按 OK 回房间。 */
        private void drawResult(Canvas c, String icon, int n, float t) {
            float e = easeOutBack(Math.min(1, t / 0.4f));
            c.save();
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(W / 2), Y(380));
            paint.setColor(Color.argb((int) (230 * Math.min(1, t * 3)), 255, 255, 255));
            rect.set(X(W / 2 - 300), Y(250), X(W / 2 + 300), Y(520)); c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            emoji(c, icon, W / 2 - 110, 340, 100, 255);
            text.setTextSize(90 * s); text.setColor(Color.rgb(255, 152, 0));
            c.drawText("× " + n, X(W / 2 + 70), Y(372), text);
            int st = Math.max(1, (icon.equals("⚾") ? (n + 1) / 2 : n));
            for (int i = 0; i < st; i++) {
                float k = easeOutBack(Math.max(0, Math.min(1, (t - 0.3f - i * 0.12f) / 0.3f)));
                text.setTextSize(56 * s * k); text.setColor(Color.rgb(255, 193, 7));
                c.drawText("★", X(W / 2 + (i - (st - 1) / 2f) * 66), Y(480), text);
            }
            c.restore();
            okHint(c, W / 2, 600, t);
        }

        private void okHint(Canvas c, float x, float y, float t) {
            if (t < 0.6f) return;
            float b = 1 + 0.06f * (float) Math.abs(Math.sin(time * 3.5f));
            c.save(); c.scale(b, b, X(x), Y(y));
            paint.setColor(Color.argb(220, 102, 187, 106));
            rect.set(X(x - 80), Y(y - 40), X(x + 80), Y(y + 40)); c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            text.setTextSize(44 * s); text.setColor(Color.WHITE);
            c.drawText("OK", X(x), Y(y + 16), text);
            c.restore();
        }

        private void drawPeek(Canvas c, int w) {
            float k = petK * 0.8f;
            float floorY = 770;
            // 团团（被枕头挡住；藏起来时只画枕头底边以上）
            c.save();
            c.clipRect(0, 0, w, Y(floorY));
            float py = floorY - 170 + petHideY;
            drawPet(c, petHideX, py, k, 0, 0, stage);
            c.restore();
            // 掀开的枕头下面：没找到时是一颗小星星
            for (int i = 0; i < 3; i++) {
                if (lift[i] > 0.05f && i != peekTarget) emoji(c, "⭐", cushX[i], floorY - 60, 70 * Math.min(1, lift[i]), 255);
            }
            int[] cols = {Color.rgb(244, 143, 177), Color.rgb(129, 212, 250), Color.rgb(255, 224, 130)};
            for (int i = 0; i < 3; i++) {
                float cx = cushX[i], cy = floorY + cushY[i] - 200 * lift[i];
                drawCushion(c, cx, cy, cols[i]);
            }
            if (peekPhase == P_CHOOSE) {   // 选择箭头
                float b = (float) Math.abs(Math.sin(time * 4)) * 18;
                text.setTextSize(70 * s); text.setColor(Color.rgb(255, 255, 255));
                c.drawText("▼", X(peekCursorX), Y(floorY - 230 - b), text);
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8 * s);
                paint.setColor(Color.argb((int) (160 + 80 * Math.sin(time * 6)), 255, 235, 59));
                rect.set(X(peekCursorX - 140), Y(floorY - 190), X(peekCursorX + 140), Y(floorY + 14));
                c.drawRoundRect(rect, 50 * s, 50 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            for (int i = 0; i < 4; i++) {
                paint.setColor(i < peekRound ? Color.rgb(244, 143, 177) : Color.argb(110, 255, 255, 255));
                c.drawCircle(X(W / 2 + (i - 1.5f) * 70), Y(860), (i == peekRound ? 20 : 15) * s, paint);
            }
            if (peekPhase == P_DONE) drawResult(c, "🙈", peekFinds, peekT);
        }

        private void drawCushion(Canvas c, float cx, float bottom, int col) {
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(X(cx - 130), Y(bottom - 10), X(cx + 130), Y(bottom + 14)); c.drawOval(rect, paint);
            paint.setColor(col);
            rect.set(X(cx - 130), Y(bottom - 180), X(cx + 130), Y(bottom));
            c.drawRoundRect(rect, 60 * s, 60 * s, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(X(cx - 100), Y(bottom - 160), X(cx + 20), Y(bottom - 110));
            c.drawRoundRect(rect, 25 * s, 25 * s, paint);
            paint.setColor(Color.argb(60, 0, 0, 0));
            c.drawCircle(X(cx), Y(bottom - 90), 8 * s, paint);
        }

        private void drawBath(Canvas c) {
            float tubIn = bathPhase == 0 ? easeOutBack(Math.min(1, bathT / 0.6f)) : bathPhase == 4 ? 1 - easeInCubic(Math.min(1, bathT / 0.55f)) : 1;
            float tubOff = (1 - tubIn) * 400;
            drawPet(c, PX, PY - 20, petK, 0, 0, stage);
            // 脏脏的小泥点
            for (int i = 0; i < nSpots; i++) {
                if (spotA[i] <= 0) continue;
                paint.setColor(Color.argb((int) (200 * spotA[i]), 141, 110, 99));
                float wx = PX + spotX[i] * petK, wy = PY - 20 + spotY[i] * petK;
                c.drawCircle(X(wx), Y(wy), 18 * petK * s, paint);
                c.drawCircle(X(wx + 14 * petK), Y(wy + 8 * petK), 11 * petK * s, paint);
            }
            // 浴缸
            float ty = PY - 70 + tubOff;
            paint.setColor(Color.rgb(255, 255, 255));
            rect.set(X(PX - 260), Y(ty), X(PX + 260), Y(ty + 170)); c.drawRoundRect(rect, 70 * s, 70 * s, paint);
            paint.setColor(Color.rgb(179, 229, 252));
            rect.set(X(PX - 270), Y(ty - 16), X(PX + 270), Y(ty + 20)); c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(PX - 190), Y(ty + 178), 16 * s, paint);
            c.drawCircle(X(PX + 190), Y(ty + 178), 16 * s, paint);
            // 浴缸边的泡沫
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 9; i++) c.drawCircle(X(PX - 240 + i * 60), Y(ty - 14 + (float) Math.sin(time * 2 + i) * 4), (22 + (i % 3) * 6) * s, paint);
            if (bathPhase == 2) {   // 莲蓬头
                paint.setColor(Color.rgb(176, 190, 197));
                rect.set(X(PX - 90), Y(110), X(PX + 90), Y(150)); c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            }
            if (bathPhase == 1 || bathPhase == 0) {   // 海绵
                float sq2 = okHeld || scrubT > 0 ? 0.1f * (float) Math.sin(time * 30) : 0;
                c.save();
                c.translate(X(spongeX), Y(spongeY));
                c.scale(s * (1 + sq2), s * (1 - sq2));
                paint.setColor(Color.rgb(255, 235, 59));
                rect.set(-60, -38, 60, 38); c.drawRoundRect(rect, 22, 22, paint);
                paint.setColor(Color.rgb(253, 216, 53));
                c.drawCircle(-25, -10, 7, paint); c.drawCircle(18, 8, 9, paint); c.drawCircle(30, -16, 5, paint);
                c.restore();
            }
        }

        private void drawNight(Canvas c, int w, int h) {
            paint.setColor(Color.argb((int) (170 * darkT), 20, 24, 70));
            c.drawRect(0, 0, w, h, paint);
            // 小夜灯一样的柔光
            paint.setColor(Color.argb((int) (40 * darkT), 255, 241, 118));
            c.drawCircle(X(PX), Y(PY - 100), 280 * s, paint);
            text.setTextSize(30 * s);
            for (int i = 0; i < 12; i++) {
                float tw = 0.5f + 0.5f * (float) Math.sin(time * 2 + i * 1.3f);
                text.setColor(Color.argb((int) (220 * darkT * tw), 255, 249, 196));
                c.drawText("★", X(80 + (i * 397) % 1440), Y(80 + (i * 211) % 380), text);
            }
            if (sleepPhase == 1) okHint(c, W - 160, 820, 1);
        }

        private void drawBits(Canvas c) {
            for (Bit b : bits) {
                if (!b.on) continue;
                float f = b.life / b.max;
                int a = (int) (255 * Math.min(1, f * 1.6f));
                switch (b.type) {
                    case B_BUBBLE: {
                        float popK = f < 0.12f ? 1 + (0.12f - f) * 4 : 1;   // 最后一下胀大破掉
                        float r = 22 * b.size * popK * s;
                        int ba = f < 0.12f ? (int) (255 * f / 0.12f) : 255;
                        paint.setColor(Color.argb(ba * 90 / 255, 225, 245, 254));
                        c.drawCircle(X(b.x), Y(b.y), r, paint);
                        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f * s);
                        paint.setColor(Color.argb(ba, 255, 255, 255));
                        c.drawCircle(X(b.x), Y(b.y), r, paint);
                        paint.setStyle(Paint.Style.FILL);
                        c.drawCircle(X(b.x) - r * 0.35f, Y(b.y) - r * 0.35f, r * 0.2f, paint);
                        break;
                    }
                    case B_STAR: case B_HEART: case B_NOTE:
                        text.setTextSize((b.type == B_STAR ? 34 : 40) * s);
                        text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                        c.drawText(b.type == B_STAR ? "★" : b.type == B_HEART ? "♥" : "♪", X(b.x), Y(b.y) + 12 * s, text);
                        break;
                    case B_DROP:
                        paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                        rect.set(X(b.x - 6), Y(b.y - 14), X(b.x + 6), Y(b.y + 6)); c.drawOval(rect, paint);
                        break;
                    default:
                        paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                        c.drawCircle(X(b.x), Y(b.y), (b.type == B_CRUMB ? 6 : 8) * s, paint);
                }
            }
        }

        private void drawPops(Canvas c) {
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                if (!p.on) continue;
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.4f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
        }

        private void emoji(Canvas c, String e, float x, float y, float size, int a) {
            text.setTextSize(size * s);
            text.setColor(Color.argb(a, 255, 255, 255));
            c.drawText(e, X(x), Y(y) + size * 0.36f * s, text);
        }

        private static int lerpColor(int a, int b, float t) {
            t = Math.max(0, Math.min(1, t));
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        // ---- 底部的大图标按钮
        private void drawRows(Canvas c) {
            if (mode == M_ROOM) drawRow(c, ACTIONS, ROW_Y, rowScale, ringX, true, -1);
            else if (mode == M_FEED) drawRow(c, FOODS, ROW_Y, rowScale, ringX, true, -1);
            else if (mode == M_PLAYMENU) drawRow(c, GAMES, ROW_Y, rowScale, ringX, true, -1);
            else if (mode == M_DRESS) {
                drawRow(c, null, ROW_Y - 150, rowScale, ringX, row2 == 0, 0);
                drawRow(c, null, ROW_Y, rowScale2, ringX2, row2 == 1, 1);
            } else if (mode == M_BATH && bathPhase == 1) {
                // 洗澡提示：方向键 + OK
                float b = (float) Math.abs(Math.sin(time * 3));
                emoji(c, "✨", 1420, 820 - b * 10, 70, 220);
                okHint(c, 1260, 820, 1);
            }
        }

        private void drawRow(Canvas c, String[] icons, float y, float[] scales, float ring, boolean active, int dressRow) {
            int n = icons != null ? icons.length : (dressRow == 0 ? 7 : 6);
            float e = easeOutBack(rowT);
            float yy = y + (1 - e) * 220;
            // 底板
            float half = (n - 1) / 2f * (n > 6 ? 165 : 185) + 95;
            paint.setColor(Color.argb(110, 62, 39, 35));
            rect.set(X(W / 2 - half), Y(yy - 78), X(W / 2 + half), Y(yy + 78));
            c.drawRoundRect(rect, 78 * s, 78 * s, paint);
            if (active) {   // 选中光圈：插值滑到当前按钮
                paint.setColor(Color.argb(200, 255, 241, 118));
                c.drawCircle(X(ring), Y(yy), 78 * s, paint);
            }
            for (int i = 0; i < n; i++) {
                float x = rowX(i, n), k = scales[i];
                boolean locked = false;
                if (dressRow == 0 && i > 0) locked = !hatUnlocked(i - 1);
                if (dressRow == 1) locked = !decorUnlocked(i);
                float shake = 0;
                if (lockShake < 0.4f && ((dressRow == 0 && lockShakeIdx == i) || (dressRow == 1 && lockShakeIdx == 10 + i)))
                    shake = (float) Math.sin(lockShake * 50) * 10 * (1 - lockShake / 0.4f);
                c.save();
                c.translate(X(x + shake), Y(yy));
                c.scale(k, k);
                paint.setColor(locked ? Color.rgb(189, 189, 189) : Color.WHITE);
                c.drawCircle(0, 0, 64 * s, paint);
                boolean equipped = (dressRow == 0 && hat == i - 1) || (dressRow == 1 && (decor & (1 << i)) != 0);
                if (equipped) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7 * s);
                    paint.setColor(Color.rgb(102, 187, 106));
                    c.drawCircle(0, 0, 60 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                if (icons != null) {
                    text.setTextSize(70 * s); text.setColor(Color.WHITE);
                    c.drawText(icons[i], 0, 25 * s, text);
                    if (mode == M_FEED) {   // 吃饱了就淡一点
                        if (need[FOOD] > 0.93f) { paint.setColor(Color.argb(110, 255, 255, 255)); c.drawCircle(0, 0, 64 * s, paint); }
                    }
                } else if (dressRow == 0 && i == 0) {   // 不戴帽子
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8 * s);
                    paint.setColor(Color.rgb(239, 154, 154));
                    c.drawCircle(0, 0, 32 * s, paint);
                    c.drawLine(-22 * s, 22 * s, 22 * s, -22 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else if (locked) {
                    text.setTextSize(44 * s); text.setColor(Color.WHITE);
                    c.drawText("🔒", 0, -2 * s, text);
                    text.setTextSize(28 * s); text.setColor(Color.rgb(97, 97, 97));
                    c.drawText("★" + UNLOCK_AT[dressRow == 0 ? (i - 1) * 2 : i * 2 + 1], 0, 40 * s, text);
                } else {
                    c.save();
                    if (dressRow == 0) { c.translate(0, 26 * s); c.scale(s * 0.5f, s * 0.5f); drawHat(c, i - 1); }
                    else { c.scale(s * decorIconK(i), s * decorIconK(i)); c.translate(0, decorIconDy(i)); drawDecor(c, i); }
                    c.restore();
                }
                c.restore();
            }
        }

        private float decorIconK(int i) { return i == 3 ? 0.1f : i == 4 ? 0.18f : i == 0 ? 0.3f : 0.38f; }
        private float decorIconDy(int i) { return i == 0 ? 60 : i == 2 ? 70 : i == 5 ? 40 : i == 3 ? -20 : 0; }

        private void pill(Canvas c, float x, float cy, float pw, float ph) {
            paint.setColor(Color.argb(95, 62, 39, 35));
            rect.set(X(x), Y(cy - ph / 2), X(x + pw), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
        }

        private void drawHud(Canvas c) {
            float cy = 52;
            if (stage > 0) {
                // 四个需求：固定宽度的胶囊，图标 + 进度条
                for (int i = 0; i < 4; i++) {
                    float x = 30 + i * 215;
                    pill(c, x, cy, 200, 66);
                    emoji(c, NEED_ICON[i], x + 38, cy, 40, 255);
                    float bx = x + 70, bw = 112, v = Math.max(0, Math.min(1, shownNeed[i]));
                    paint.setColor(Color.argb(90, 255, 255, 255));
                    rect.set(X(bx), Y(cy - 11), X(bx + bw), Y(cy + 11)); c.drawRoundRect(rect, 11 * s, 11 * s, paint);
                    boolean low = need[i] < 0.3f;
                    int col = NEED_COLOR[i];
                    if (low) col = lerpColor(col, Color.rgb(255, 255, 255), 0.35f + 0.35f * (float) Math.sin(time * 6));
                    paint.setColor(col);
                    rect.set(X(bx), Y(cy - 11), X(bx + bw * Math.max(0.08f, v)), Y(cy + 11)); c.drawRoundRect(rect, 11 * s, 11 * s, paint);
                }
            }
            // 星星：固定宽度，数字等宽靠左
            float sw = 210, sx = W - 30 - sw;
            float k = 1 + 0.08f * (float) Math.sin(starPulse * Math.PI);
            c.save(); c.scale(k, k, X(sx + sw / 2), Y(cy));
            pill(c, sx, cy, sw, 66);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(40 * s); text.setColor(Color.rgb(255, 213, 79));
            c.drawText("★ " + Math.round(shownStars), X(sx + 26), Y(cy + 14), text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
            // 下一个解锁的进度
            if (celebrated < UNLOCK_AT.length && stage > 0) {
                int prev = celebrated == 0 ? 0 : UNLOCK_AT[celebrated - 1], next = UNLOCK_AT[celebrated];
                float f = Math.max(0, Math.min(1, (shownStars - prev) / (float) (next - prev)));
                paint.setColor(Color.argb(80, 62, 39, 35));
                rect.set(X(sx + 10), Y(cy + 42), X(sx + sw - 10), Y(cy + 54)); c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                paint.setColor(Color.rgb(255, 213, 79));
                rect.set(X(sx + 10), Y(cy + 42), X(sx + 10 + (sw - 20) * f), Y(cy + 54)); c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                emoji(c, "🎁", sx - 30, cy + 48, 40, 255);
            }
            if (baby) {
                float bw = 230;
                pill(c, 30, cy + 80, bw, 56);
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(32 * s); text.setColor(Color.rgb(255, 205, 210));
                c.drawText("👶 宝宝模式", X(52), Y(cy + 91), text);
                text.setTextAlign(Paint.Align.CENTER);
            }
        }

        private void drawUnlock(Canvas c, int w, int h) {
            float t = unlockT;
            float in = easeOutBack(Math.min(1, t / 0.45f)), out = t > 2.2f ? easeInCubic(Math.min(1, (t - 2.2f) / 0.4f)) : 0;
            float k = in * (1 - out);
            paint.setColor(Color.argb((int) (90 * Math.min(1, t * 3) * (1 - out)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            c.save();
            c.scale(k, k, X(W / 2), Y(400));
            // 光芒
            paint.setColor(Color.argb(90, 255, 241, 118));
            for (int i = 0; i < 12; i++) {
                c.save(); c.rotate(i * 30 + time * 20, X(W / 2), Y(400));
                path.reset(); path.moveTo(X(W / 2 - 22), Y(400)); path.lineTo(X(W / 2 + 22), Y(400)); path.lineTo(X(W / 2), Y(160)); path.close();
                c.drawPath(path, paint);
                c.restore();
            }
            paint.setColor(Color.WHITE);
            c.drawCircle(X(W / 2), Y(400), 140 * s, paint);
            c.save();
            c.translate(X(W / 2), Y(400));
            int item = unlockIdx / 2;
            if (unlockIdx % 2 == 0) { c.translate(0, 50 * s); c.scale(s * 1.1f, s * 1.1f); drawHat(c, item); }
            else { float dk = decorIconK(item) * 2.2f; c.scale(s * dk, s * dk); c.translate(0, decorIconDy(item)); drawDecor(c, item); }
            c.restore();
            text.setTextSize(60 * s); text.setColor(Color.rgb(255, 213, 79));
            c.drawText("新东西！", X(W / 2), Y(610), text);
            c.restore();
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cx = X(W / 2), cy = Y(450), cw = 760 * s, ch = 520 * s;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 255, 248, 240));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, 50 * s, 50 * s, paint);
            float top = cy - ch / 2;
            text.setTextSize(78 * s);
            text.setColor(Color.rgb(102, 187, 116));
            c.drawText(card == C_TITLE ? "我的小宠物" : "休息一下", cx, top + 110 * s, text);
            // 小团团 / 蛋
            if (stage == 0) {
                paint.setColor(Color.rgb(255, 253, 231));
                rect.set(cx - 55 * s, top + 140 * s, cx + 55 * s, top + 290 * s); c.drawOval(rect, paint);
                paint.setColor(Color.rgb(165, 214, 167));
                c.drawCircle(cx - 20 * s, top + 190 * s, 12 * s, paint); c.drawCircle(cx + 22 * s, top + 240 * s, 14 * s, paint);
            } else {
                float saveS = s, sox = ox, soy = oy;
                drawPet(c, (cx - ox) / s, (top + 300 * s - oy) / s, 0.62f, 0, 0, stage);
                s = saveS; ox = sox; oy = soy;
            }
            text.setTextSize(36 * s);
            text.setColor(Color.rgb(120, 100, 90));
            c.drawText("▲ 🎵 " + (musicOn ? "开" : "关") + "　　▼ 🔊 " + (soundOn ? "开" : "关"), cx, top + 360 * s, text);
            if (card == C_PAUSE) {
                text.setTextSize(30 * s);
                c.drawText("再按 返回 退出", cx, top + 410 * s, text);
            }
            // OK 按钮
            float b = 1 + 0.05f * (float) Math.abs(Math.sin(time * 3.5f));
            c.save(); c.scale(b, b, cx, top + 465 * s);
            paint.setColor(Color.rgb(102, 187, 106));
            rect.set(cx - 130 * s, top + 430 * s, cx + 130 * s, top + 500 * s); c.drawRoundRect(rect, 35 * s, 35 * s, paint);
            text.setTextSize(40 * s); text.setColor(Color.WHITE);
            c.drawText("OK ▶", cx, top + 480 * s, text);
            c.restore();
            c.restore();
        }
    }
}
