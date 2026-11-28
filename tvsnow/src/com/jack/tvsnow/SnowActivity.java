package com.jack.tvsnow;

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
 * 雪球小勇士：一屏一关的平台小游戏（原创角色、关卡和音乐）。
 * ◀ ▶ 走，▲ / 手柄 A 跳（可以从下面穿过平台），▼ 从平台上跳下去，OK 扔雪团（按住连扔）。
 * 雪团多砸几下，小怪就被裹成大雪球；贴着雪球按 OK 一踢，雪球滚起来：撞墙反弹、从平台边掉下去、
 * 一路撞倒别的小怪（连滚加分越来越多，还会喷出一堆宝石），最后碎成星星。雪球放太久，小怪会自己抖出来。
 * 道具：👟 跑得快、大雪团（一下顶两下）、远射药水。20 关分 4 个世界，每 5 关有一个大怪。
 * 双人：遥控器是 1P，手柄是 2P，另一个人随时按 OK / A 加入。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：小怪两下就变雪球、走得慢、雪球冻得久，6 颗心，没有催促的小乌云，最高分单独记。
 */
public class SnowActivity extends Activity {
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

    private static boolean fromPad(KeyEvent e) {
        int s = e.getSource();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (game.keyDown(keyCode, event.getRepeatCount(), fromPad(event))) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode, fromPad(event))) return true;
        return super.onKeyUp(keyCode, event);
    }

    // ---- 手柄十字键 / 左摇杆 → 方向（算作手柄输入，也就是 2P）----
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
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir], true);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, FLOOR = 850, WALL = 22, CEIL = 110, TILE = 50;
        private static final float GRAV = 2600, JUMP_V = 1080, MAX_FALL = 1300, ROLL = 720, BALL_R = 38;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3, CLEAR = 4;
        private static final int GEM = 0, SHOES = 1, BIG = 2, POTION = 3;
        private static final int LEVELS = 20;
        private static final int[] TIER_ROW = {14, 11, 8, 5};
        private static final String[] WORLDS = {"雪松林", "糖果镇", "贝壳海滩", "星星夜空"};
        private static final String[] BOSSES = {"蘑菇大王", "果冻大王", "螃蟹将军", "月亮猫头鹰"};
        // 每关的平台：{层, 起始列, 长度, ...}，层 0~3 = 从下往上，一屏 32 列（每列 50）。用 python 检查过每块都跳得上去。
        private static final int[][] LEVELS_DATA = {
                {0, 4, 8, 0, 20, 8, 1, 10, 12, 2, 2, 6, 2, 24, 6},   // 1
                {0, 0, 6, 0, 13, 6, 0, 26, 6, 1, 5, 8, 1, 19, 8, 2, 11, 10},   // 2
                {0, 3, 26, 1, 0, 8, 1, 24, 8, 2, 9, 14, 3, 2, 6, 3, 24, 6},   // 3
                {0, 6, 6, 0, 20, 6, 1, 0, 10, 1, 22, 10, 2, 8, 16, 3, 13, 6},   // 4
                {0, 0, 6, 0, 26, 6, 0, 12, 8, 1, 4, 8, 1, 20, 8},   // 5 大怪
                {0, 2, 10, 0, 20, 10, 1, 8, 16, 2, 0, 9, 2, 23, 9, 3, 7, 6, 3, 19, 6},   // 6
                {0, 0, 12, 0, 20, 12, 1, 6, 6, 1, 20, 6, 2, 0, 10, 2, 13, 6, 2, 22, 10, 3, 6, 20},   // 7
                {0, 4, 24, 1, 0, 6, 1, 13, 6, 1, 26, 6, 2, 4, 24, 3, 0, 6, 3, 13, 6, 3, 26, 6},   // 8
                {0, 0, 8, 0, 12, 8, 0, 24, 8, 1, 4, 8, 1, 20, 8, 2, 0, 6, 2, 10, 12, 2, 26, 6, 3, 4, 8, 3, 20, 8},   // 9
                {0, 3, 7, 0, 22, 7, 1, 0, 6, 1, 12, 8, 1, 26, 6, 2, 3, 5, 2, 24, 5},   // 10 大怪
                {0, 8, 16, 1, 0, 10, 1, 22, 10, 2, 6, 8, 2, 18, 8, 3, 0, 12, 3, 20, 12},   // 11
                {0, 0, 7, 0, 25, 7, 0, 11, 10, 1, 4, 10, 1, 18, 10, 2, 0, 8, 2, 12, 8, 2, 24, 8, 3, 6, 20},   // 12
                {0, 2, 8, 0, 14, 4, 0, 22, 8, 1, 7, 18, 2, 0, 9, 2, 23, 9, 3, 9, 14},   // 13
                {0, 0, 10, 0, 22, 10, 1, 9, 14, 2, 0, 10, 2, 22, 10, 3, 9, 14},   // 14
                {0, 0, 6, 0, 26, 6, 0, 13, 6, 1, 5, 6, 1, 21, 6},   // 15 大怪
                {0, 4, 6, 0, 14, 4, 0, 22, 6, 1, 0, 8, 1, 12, 8, 1, 24, 8, 2, 5, 6, 2, 14, 4, 2, 21, 6, 3, 0, 10, 3, 22, 10},   // 16
                {0, 0, 14, 0, 18, 14, 1, 6, 20, 2, 0, 10, 2, 22, 10, 3, 4, 8, 3, 20, 8},   // 17
                {0, 3, 6, 0, 13, 6, 0, 23, 6, 1, 0, 5, 1, 8, 6, 1, 18, 6, 1, 27, 5, 2, 3, 10, 2, 19, 10, 3, 10, 12},   // 18
                {0, 6, 20, 1, 0, 8, 1, 24, 8, 2, 5, 22, 3, 0, 6, 3, 13, 6, 3, 26, 6},   // 19
                {0, 0, 7, 0, 25, 7, 1, 5, 6, 1, 21, 6, 2, 9, 14},   // 20 大怪
        };

        static class Body { float x, y, vx, vy, hw, h; boolean onGround; int plat = -2; }
        static final class Plat { float x0, x1, y; }
        static final class Hero extends Body {
            boolean joined, active, out, left, right, down, jumpHeld, fireHeld, shoes, big, potion;
            int lives, facing = 1, id;
            float sq, sqV, invuln, coyote, buffer, fireCd, throwT = 9, runPhase, dropT, enterT = 9, kickT = 9;
        }
        static final class Critter extends Body {
            int kind, dir = 1, chain;
            boolean ball, rolling, dead, boss, angry;
            float snow, snowCd, ballT, rollT, rot, bounces, spawnT, hitT, sq, sqV, hopT, offT, thinkT, deadT, speed, hp, maxHp, minionT, hitCd, walkPhase;
        }
        static final class Puff { float x, y, vx, vy, dist, range, r; int power, owner; }
        static final class Item extends Body { int kind; float age; }
        static final class Bit { float x, y, vx, vy, life, max, size, grav; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Plat> plats = new ArrayList<>();
        private final ArrayList<Critter> critters = new ArrayList<>();
        private final ArrayList<Puff> puffs = new ArrayList<>(), puffPool = new ArrayList<>();
        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Hero[] heroes = {new Hero(), new Hero()};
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

        // 宝宝模式：两下就成雪球、小怪慢、雪球冻得久、心多、没有小乌云，最高分单独记
        private final boolean baby = KidCare.baby();
        private final int maxLives = baby ? 6 : 3;
        private final float snowMax = baby ? 2 : 4, freezeTime = baby ? 14 : 8, speedMul = baby ? 0.55f : 1f;
        private final String bestSuffix = baby ? "_baby" : "";

        private int state = TITLE, level, unlocked, score, earnedStars, hurts, bestChain;
        private float time, cardT, shake, scorePulse, heartPulse, shownScore, levelT, winT = -1, hurryT, bossShown = 1;
        private boolean cloudOn, warned;
        private float cloudX, cloudY, cloudVx, cloudVy, cloudPuff;
        private Shader sky;
        private int shaderH = -1, shaderWorld = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("snow", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.max(0, Math.min(LEVELS - 1, prefs.getInt("unlocked", 0)));
            level = unlocked;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            heroes[0].id = 0; heroes[1].id = 1;
            buildLevel(level);
            setFocusable(true);
        }

        private int bestOf(int lv) { return prefs.getInt("best_" + lv + bestSuffix, 0); }
        private int starsOf(int lv) { return prefs.getInt("stars_" + lv, 0); }
        private int world() { return level / 5; }
        private boolean bossLevel() { return level % 5 == 4; }

        // ------------------------------------------------------------ 关卡

        /** 摆平台、放小怪（开始画面也用它来预览选中的关）。 */
        private void buildLevel(int lv) {
            plats.clear();
            int[] d = LEVELS_DATA[lv];
            for (int i = 0; i + 2 < d.length; i += 3) {
                Plat p = new Plat();
                p.y = TIER_ROW[d[i]] * TILE;
                p.x0 = d[i + 1] * TILE; p.x1 = (d[i + 1] + d[i + 2]) * TILE;
                p.x0 = Math.max(WALL, p.x0); p.x1 = Math.min(W - WALL, p.x1);
                plats.add(p);
            }
            critters.clear(); puffs.clear(); items.clear();
            int wIdx = lv / 5, inWorld = lv % 5;
            float base = (80 + wIdx * 14 + inWorld * 5) * speedMul;
            if (lv % 5 == 4) {
                Critter b = newCritter(0, W / 2, FLOOR, base * 0.9f, 0.2f);
                b.boss = true; b.hw = 78; b.h = 150;
                b.maxHp = b.hp = baby ? 14 : 22 + wIdx * 2;
                b.minionT = 4;
                for (int i = 0; i < 2; i++) {
                    Plat p = plats.get(plats.size() - 1 - i);
                    newCritter(i, (p.x0 + p.x1) / 2, p.y, base, 0.8f + i * 0.4f);
                }
            } else {
                int n = 3 + inWorld + wIdx / 2;
                if (baby) n = Math.max(2, n - 1);
                for (int i = 0; i < n; i++) {
                    Plat p = plats.get(plats.size() - 1 - (i % plats.size()));   // 先放高处的平台
                    float x = p.x0 + 40 + random.nextFloat() * Math.max(1, p.x1 - p.x0 - 80);
                    int kind = random.nextFloat() < 0.25f + wIdx * 0.1f ? 1 : 0;
                    newCritter(kind, x, p.y, base * (kind == 1 ? 0.9f : 1f), 0.3f + i * 0.25f);
                }
            }
        }

        private Critter newCritter(int kind, float x, float y, float speed, float delay) {
            Critter c = new Critter();
            c.kind = kind; c.x = x; c.y = y; c.hw = 28; c.h = 54; c.speed = speed;
            c.dir = random.nextBoolean() ? 1 : -1;
            c.spawnT = -delay;
            c.hopT = 2 + random.nextFloat() * 3;
            c.thinkT = 2 + random.nextFloat() * 3;
            critters.add(c);
            return c;
        }

        private void startLevel(int lv, int starter) {
            level = lv;
            buildLevel(lv);
            if (starter >= 0) { heroes[0].joined = starter == 0; heroes[1].joined = starter == 1; }
            for (Hero h : heroes) {
                h.active = h.joined; h.out = false;
                resetHero(h);
            }
            bits.clear(); pops.clear();
            score = 0; shownScore = 0; hurts = 0; bestChain = 0; levelT = 0; winT = -1; newRecord = false;
            cloudOn = false; warned = false; bossShown = 1;
            state = PLAY; cardT = 0;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void resetHero(Hero h) {
            h.lives = maxLives;
            h.x = h.id == 0 ? 160 : W - 160; h.y = FLOOR; h.vx = 0; h.vy = 0; h.hw = 22; h.h = 62;
            h.facing = h.id == 0 ? 1 : -1;
            h.left = h.right = h.down = h.jumpHeld = h.fireHeld = false;
            h.shoes = h.big = h.potion = false;
            h.invuln = 1.5f; h.sq = 0; h.sqV = 0; h.enterT = 0; h.buffer = 0; h.coyote = 0; h.dropT = 0;
        }

        /** 另一个人在游戏中按 OK / A：从天上掉下来加入。 */
        private void join(Hero h) {
            h.joined = true; h.active = true; h.out = false;
            resetHero(h);
            h.y = CEIL + h.h + 10; h.vy = 200;
            pop(h.x, 300, (h.id + 1) + "P 来啦！", h.id == 0 ? Color.rgb(129, 212, 250) : Color.rgb(255, 204, 128), 52);
            sound(Sfx.JOIN);
        }

        private void finishLevel() {
            state = CLEAR; cardT = -0.2f; winT = 0;
            earnedStars = 1 + (hurts == 0 ? 1 : 0) + (levelT < (baby ? 120 : bossLevel() ? 100 : 70) ? 1 : 0);
            SharedPreferences.Editor ed = prefs.edit();
            if (score > bestOf(level)) { ed.putInt("best_" + level + bestSuffix, score); newRecord = true; }
            if (earnedStars > starsOf(level)) ed.putInt("stars_" + level, earnedStars);
            if (level + 1 > unlocked && level + 1 < LEVELS) { unlocked = level + 1; ed.putInt("unlocked", unlocked); }
            ed.apply();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
        }

        private void gameOver() {
            state = OVER; cardT = -0.3f;
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        private void toTitle() {
            state = TITLE; cardT = 0;
            for (Hero h : heroes) { h.active = false; h.joined = false; }
            buildLevel(level);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            releaseKeys();
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void releaseKeys() { for (Hero h : heroes) h.left = h.right = h.down = h.jumpHeld = h.fireHeld = false; }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                releaseKeys();
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER || state == CLEAR) { toTitle(); return false; }
            return true;
        }

        private static boolean isThrow(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y || k == KeyEvent.KEYCODE_BUTTON_R1
                    || k == KeyEvent.KEYCODE_SPACE;
        }

        private static boolean isJump(int k) { return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_BUTTON_L1; }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PLAY) {
                Hero h = heroes[pad ? 1 : 0];
                boolean jump = isJump(k), fire = isThrow(k);
                boolean dirKey = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_DOWN;
                if (!jump && !fire && !dirKey) return false;
                if (!h.active) {
                    if (!h.out && !h.joined && repeat == 0 && (jump || fire) && winT < 0) join(h);
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) h.left = true;
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) h.right = true;
                else if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (repeat == 0 && h.onGround && h.plat >= 0) { h.dropT = 0.22f; h.onGround = false; }   // 从平台上跳下去
                    h.down = true;
                } else if (jump) {
                    if (repeat == 0) { h.buffer = 0.13f; h.jumpHeld = true; }   // 跳跃缓冲：落地前一点点按也算
                } else if (repeat == 0) {
                    h.fireHeld = true;
                    if (h.fireCd <= 0) act(h);
                }
                return true;
            }
            boolean ok = isThrow(k) || k == KeyEvent.KEYCODE_BUTTON_A;
            boolean dirKey = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (!ok && !dirKey) return false;
            if (repeat > 0) return true;
            int who = pad ? 1 : 0;
            if (ok) {
                if (state == TITLE) startLevel(level, who);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == OVER && cardT > 0.3f) startLevel(level, -1);
                else if (state == CLEAR && cardT > 0.3f) {
                    if (level + 1 < LEVELS) startLevel(level + 1, -1);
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
                    else if (state == PAUSE || ((state == OVER || state == CLEAR) && cardT > 0.3f)) startLevel(level, -1);   // 重玩本关
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && level < unlocked) { level++; buildLevel(level); cardT = 0.75f; sound(Sfx.MOVE); }
                    return true;
            }
            return true;
        }

        boolean keyUp(int k, boolean pad) {
            Hero h = heroes[pad ? 1 : 0];
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { h.left = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { h.right = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) { h.down = false; return true; }
            if (isJump(k)) { h.jumpHeld = false; return true; }
            if (isThrow(k)) { h.fireHeld = false; return true; }
            return false;
        }

        /** OK：贴着雪球就踢，不然扔雪团。 */
        private void act(Hero h) {
            Critter best = null;
            float bd = 1e9f;
            for (Critter c : critters) {
                if (!c.ball || c.rolling || c.dead) continue;
                float dx = c.x - h.x;
                if (Math.abs(dx) < c.hw + h.hw + 18 && Math.abs((c.y - c.h / 2) - (h.y - h.h / 2)) < 50 && Math.abs(dx) < bd) { best = c; bd = Math.abs(dx); }
            }
            if (best != null) {
                int d = Math.abs(best.x - h.x) < 6 ? h.facing : (best.x > h.x ? 1 : -1);
                h.facing = d;
                best.rolling = true; best.dir = d; best.vx = d * ROLL; best.rollT = 0; best.bounces = 0; best.chain = 0;
                best.sqV += 3; h.kickT = 0; h.sqV += 1.5f;
                h.fireCd = 0.3f;
                shake = Math.max(shake, 0.12f);
                snowBurst(best.x - d * BALL_R, best.y - BALL_R, 8);
                sound(Sfx.KICK);
                return;
            }
            int mine = 0;
            for (Puff p : puffs) if (p.owner == h.id) mine++;
            if (mine >= 3) return;
            Puff p = puffPool.isEmpty() ? new Puff() : puffPool.remove(puffPool.size() - 1);
            p.owner = h.id; p.power = h.big ? 2 : 1; p.r = h.big ? 22 : 14; p.range = h.potion ? 620 : 380;
            p.x = h.x + h.facing * 26; p.y = h.y - 38; p.vx = h.facing * 900; p.vy = -60; p.dist = 0;
            puffs.add(p);
            h.throwT = 0; h.fireCd = 0.2f;
            sound(Sfx.THROW);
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

        // ------------------------------------------------------------ 物理

        /** 通用移动：重力、左右墙、地板，平台只挡下落（从下面能穿上去）。返回撞到的墙：-1 左、1 右、0 没撞。 */
        private int move(Body b, float dt, boolean drop, float gmul) {
            b.vy = Math.min(MAX_FALL, b.vy + GRAV * gmul * dt);
            b.x += b.vx * dt;
            int wall = 0;
            if (b.x < WALL + b.hw) { b.x = WALL + b.hw; wall = -1; }
            else if (b.x > W - WALL - b.hw) { b.x = W - WALL - b.hw; wall = 1; }
            float old = b.y;
            b.y += b.vy * dt;
            b.onGround = false; b.plat = -2;
            if (b.vy >= 0) {
                if (b.y >= FLOOR) { b.y = FLOOR; b.vy = 0; b.onGround = true; b.plat = -1; }
                else if (!drop) {
                    for (int i = 0; i < plats.size(); i++) {
                        Plat p = plats.get(i);
                        if (old <= p.y + 1 && b.y >= p.y && b.x + b.hw * 0.5f > p.x0 && b.x - b.hw * 0.5f < p.x1) {
                            b.y = p.y; b.vy = 0; b.onGround = true; b.plat = i; break;
                        }
                    }
                }
            }
            if (b.y - b.h < CEIL) { b.y = CEIL + b.h; if (b.vy < 0) b.vy = 0; }
            return wall;
        }

        private void update(float dt) {
            time += dt;
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += b.grav * dt;
                if (b.life <= 0) bitPool.add(bits.remove(i));
            }
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 2.5f);
            cardT = Math.min(1, cardT + dt / 0.4f);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            for (Hero h : heroes) {   // 挤压回弹：sq>0 压扁，<0 拉长
                float acc = -200 * h.sq - 16 * h.sqV;
                h.sqV += acc * dt; h.sq += h.sqV * dt;
            }
            for (Critter c : critters) {
                float acc = -220 * c.sq - 15 * c.sqV;
                c.sqV += acc * dt; c.sq += c.sqV * dt;
            }

            if (state == TITLE) { updateCritters(dt, false); return; }
            if (state == PAUSE || state == OVER) return;
            if (state == CLEAR) {
                winT += dt;
                if (random.nextFloat() < dt * 6) confetti();
                return;
            }

            levelT += dt;
            for (Hero h : heroes) if (h.active) updateHero(h, dt);
            updatePuffs(dt);
            updateCritters(dt, true);
            updateItems(dt);
            updateCloud(dt);
            for (Hero h : heroes) if (h.active) touchHero(h);

            int alive = 0;
            for (Critter c : critters) if (!c.dead) alive++;
            if (alive == 0 && winT < 0) {
                winT = 0;
                pop(W / 2, 330, "全部打败啦！", Color.rgb(255, 213, 79), 76);
            }
            if (winT >= 0) {
                winT += dt;
                if (random.nextFloat() < dt * 8) confetti();
                if (winT > 1.8f) finishLevel();
            }
        }

        private void updateHero(Hero h, float dt) {
            h.invuln = Math.max(0, h.invuln - dt);
            h.fireCd -= dt; h.buffer -= dt; h.dropT -= dt;
            h.throwT += dt; h.kickT += dt; h.enterT += dt;
            int dir = (h.right ? 1 : 0) - (h.left ? 1 : 0);
            if (dir != 0) h.facing = dir;
            float runMax = (h.shoes ? 560 : 420) * (baby ? 0.95f : 1f);
            float target = dir * runMax;
            float a = h.onGround ? (dir != 0 ? 2600 : 3200) : 1800;   // 速度缓动：按住加速，松开滑一小段
            if (h.vx < target) h.vx = Math.min(target, h.vx + a * dt); else if (h.vx > target) h.vx = Math.max(target, h.vx - a * dt);
            h.coyote = h.onGround ? 0.1f : h.coyote - dt;
            if (h.buffer > 0 && h.coyote > 0) {
                h.vy = -JUMP_V; h.onGround = false; h.coyote = 0; h.buffer = 0;
                h.sqV -= 2.4f;
                dust(h.x, h.y);
                sound(Sfx.JUMP);
            }
            float gmul = 1;
            if (h.vy < 0 && !h.jumpHeld) gmul = 2.4f;                 // 早松手：跳得矮
            else if (Math.abs(h.vy) < 140 && h.jumpHeld) gmul = 0.6f;  // 最高点稍微停一下
            boolean was = h.onGround;
            float impact = h.vy;
            move(h, dt, h.dropT > 0, gmul);
            if (h.onGround && !was && impact > 350) h.sqV += Math.min(3f, 1f + impact / 800f);
            if (h.onGround) h.runPhase += Math.abs(h.vx) * dt / 24;
            if (h.fireHeld && h.fireCd <= 0) { act(h); h.fireCd = Math.max(h.fireCd, 0.32f); }   // 按住连扔
            // 推雪球：走着顶到不动的雪球，它会被慢慢推走
            for (Critter c : critters) {
                if (!c.ball || c.rolling || c.dead) continue;
                if (Math.abs(c.y - h.y) > 40) continue;
                float dx = c.x - h.x, min = c.hw + h.hw;
                if (Math.abs(dx) >= min) continue;
                int d = dx >= 0 ? 1 : -1;
                if (h.vx * d > 0) {
                    c.x += d * 150 * dt;
                    c.rot += d * 150 * dt / BALL_R * 57.3f;
                    c.x = Math.max(WALL + c.hw, Math.min(W - WALL - c.hw, c.x));
                    h.vx = Math.max(-200, Math.min(200, h.vx));
                }
                h.x = c.x - d * min;
                h.x = Math.max(WALL + h.hw, Math.min(W - WALL - h.hw, h.x));
            }
        }

        private void updatePuffs(float dt) {
            for (int i = puffs.size() - 1; i >= 0; i--) {
                Puff p = puffs.get(i);
                p.x += p.vx * dt;
                p.dist += Math.abs(p.vx) * dt;
                if (p.dist > p.range * 0.7f) p.vy += 1600 * dt;   // 飞到后面慢慢往下掉
                p.y += p.vy * dt;
                boolean gone = p.dist > p.range || p.x < WALL || p.x > W - WALL || p.y > FLOOR;
                if (!gone) {
                    for (Critter c : critters) {
                        if (c.dead || c.rolling || c.spawnT < 0.3f) continue;
                        float cy = c.y - c.h / 2;
                        if (Math.abs(p.x - c.x) < p.r + c.hw && Math.abs(p.y - cy) < p.r + c.h / 2) {
                            hitCritter(c, p);
                            gone = true;
                            break;
                        }
                    }
                }
                if (gone) {
                    snowBurst(p.x, p.y, p.power == 2 ? 7 : 4);
                    puffPool.add(puffs.remove(i));
                }
            }
        }

        private void hitCritter(Critter c, Puff p) {
            int d = p.vx > 0 ? 1 : -1;
            if (c.boss) {
                c.hp -= p.power; c.hitT = 0.25f; c.sqV += 1.2f;
                addScore(20, false);
                sound(Sfx.BOSS_HIT);
                if (c.hp <= 0) bossDown(c);
                return;
            }
            if (c.ball) {   // 打在雪球上：重新冻牢，还会被推一点点
                c.ballT = freezeTime; c.sqV += 1;
                c.x = Math.max(WALL + c.hw, Math.min(W - WALL - c.hw, c.x + d * 14));
                sound(Sfx.HIT);
                return;
            }
            c.snow = Math.min(snowMax, c.snow + p.power);
            c.snowCd = 0; c.hitT = 0.2f; c.sqV += 2;
            addScore(10, false);
            if (c.snow >= snowMax) {
                c.ball = true; c.rolling = false; c.ballT = freezeTime; c.vx = 0; c.angry = false;
                float bottom = c.y;
                c.hw = BALL_R; c.h = BALL_R * 2; c.y = bottom; c.rot = 0;
                addScore(50, true);
                pop(c.x, c.y - 110, "+50", Color.rgb(179, 229, 252), 44);
                sparks(c.x, c.y - BALL_R, 10, Color.rgb(225, 245, 254), true);
                sound(Sfx.FREEZE);
            } else sound(Sfx.HIT);
        }

        private void updateCritters(float dt, boolean live) {
            for (int i = critters.size() - 1; i >= 0; i--) {
                Critter c = critters.get(i);
                c.hitT = Math.max(0, c.hitT - dt);
                c.hitCd = Math.max(0, c.hitCd - dt);
                if (c.dead) {   // 被撞飞：打着转飞起来，然后变成星星
                    c.deadT += dt;
                    if (c.boss) {   // 大怪：原地晃一晃、缩小，变成一大把星星
                        if (c.deadT > 0.55f) { sparks(c.x, c.y - c.h / 2, 30, Color.rgb(255, 235, 59), true); critters.remove(i); }
                        continue;
                    }
                    c.x += c.vx * dt; c.y += c.vy * dt; c.vy += 1800 * dt; c.rot += c.dir * 720 * dt;
                    if (c.deadT > 0.55f) {
                        sparks(c.x, c.y - 30, 14, Color.rgb(255, 235, 59), true);
                        critters.remove(i);
                    }
                    continue;
                }
                c.spawnT += dt;
                if (c.spawnT < 0) continue;
                if (c.ball) { updateBall(c, i, dt, live); continue; }
                if (c.boss) { updateBoss(c, dt, live); continue; }
                // 身上的雪会慢慢化掉
                c.snowCd += dt;
                if (c.snow > 0 && c.snowCd > (baby ? 4 : 2.5f)) c.snow = Math.max(0, c.snow - dt * (baby ? 0.35f : 0.6f));
                float frac = c.snow / snowMax;
                float sp = c.speed * (1 - 0.85f * frac) * (c.angry ? 1.35f : 1f);
                if (c.angry && c.snowCd > 6) c.angry = false;
                // 想一想：偶尔转身，偶尔朝最近的小勇士走
                c.thinkT -= dt;
                if (c.thinkT <= 0 && c.onGround) {
                    c.thinkT = 2.5f + random.nextFloat() * 3;
                    Hero t = nearestHero(c.x, c.y);
                    if (t != null && random.nextFloat() < 0.5f) c.dir = t.x > c.x ? 1 : -1;
                    else if (random.nextFloat() < 0.3f) c.dir = -c.dir;
                }
                c.offT -= dt;
                if (c.onGround && c.plat >= 0 && c.offT <= 0) {   // 走到平台边：要么回头，要么跳下去
                    Plat p = plats.get(c.plat);
                    float nx = c.x + c.dir * c.hw * 0.7f;
                    if (nx < p.x0 || nx > p.x1) {
                        if (random.nextFloat() < 0.4f) c.offT = 0.6f; else c.dir = -c.dir;
                    }
                }
                c.vx = c.dir * sp;
                c.hopT -= dt * (baby ? 0.6f : 1f);
                if (c.hopT <= 0 && c.onGround && frac < 0.25f) {   // 跳到上一层去
                    c.hopT = c.kind == 1 ? 1.8f + random.nextFloat() * 1.5f : 4 + random.nextFloat() * 3;
                    c.vy = c.kind == 1 ? -1060 : -1040;
                    c.sqV -= 2;
                }
                boolean was = c.onGround;
                int wall = move(c, dt, false, 1);
                if (wall != 0) c.dir = -wall;
                if (c.onGround && !was) c.sqV += 1.4f;
                if (c.onGround) c.walkPhase += Math.abs(c.vx) * dt / 14;
            }
            // 大怪：隔一会儿叫出一个小跟班
            if (!live) return;
            for (int i = 0; i < critters.size(); i++) {
                Critter b = critters.get(i);
                if (!b.boss || b.dead || b.spawnT < 0) continue;
                b.minionT -= dt;
                int minions = 0;
                for (Critter c : critters) if (!c.boss && !c.dead) minions++;
                if (b.minionT <= 0) {
                    b.minionT = baby ? 10 : 7;
                    if (minions < 3) {
                        Critter m = newCritter(random.nextInt(2), b.x, b.y - b.h * 0.6f, b.speed * 1.1f, 0);
                        m.vy = -800; m.dir = random.nextBoolean() ? 1 : -1; m.spawnT = 0.3f;
                        b.sqV -= 2;
                        sound(Sfx.FREE);
                    }
                }
            }
        }

        private void updateBoss(Critter b, float dt, boolean live) {
            b.vx = b.dir * b.speed * (b.hp < b.maxHp / 2 ? 1.3f : 1f);
            b.hopT -= dt;
            if (b.hopT <= 0 && b.onGround) {
                b.hopT = 3 + random.nextFloat() * 2;
                b.vy = -950; b.sqV -= 2.5f;
            }
            boolean was = b.onGround;
            int wall = move(b, dt, true, 1);   // 大怪很重，平台托不住它，只站在地板上
            if (wall != 0) b.dir = -wall;
            if (b.onGround && !was) { b.sqV += 2.5f; if (live) { shake = Math.max(shake, 0.18f); dust(b.x, b.y); } }
            b.walkPhase += Math.abs(b.vx) * dt / 20;
            b.thinkT -= dt;
            if (b.thinkT <= 0) {
                b.thinkT = 3 + random.nextFloat() * 2;
                Hero t = nearestHero(b.x, b.y);
                if (t != null) b.dir = t.x > b.x ? 1 : -1;
            }
        }

        private void updateBall(Critter c, int idx, float dt, boolean live) {
            if (!c.rolling) {
                c.ballT -= dt;
                c.vx = 0;
                move(c, dt, false, 1);
                if (c.ballT <= 0) breakFree(c);
                return;
            }
            c.rollT += dt;
            c.vx = c.dir * ROLL;
            int wall = move(c, dt, false, 1);
            c.rot += c.vx * dt / BALL_R * 57.3f;
            if (wall != 0) {
                c.dir = -wall; c.bounces++; c.sqV += 2.5f;
                shake = Math.max(shake, 0.1f);
                snowBurst(c.x + wall * BALL_R, c.y - BALL_R, 6);
                sound(Sfx.BOUNCE);
                if (c.bounces >= 4) { breakBall(c); return; }
            }
            if (c.rollT > 7) { breakBall(c); return; }
            // 一路撞倒别的小怪
            for (int j = 0; j < critters.size(); j++) {
                Critter o = critters.get(j);
                if (o == c || o.dead || o.spawnT < 0) continue;
                if (Math.abs(o.x - c.x) > o.hw + c.hw - 6) continue;
                if (Math.abs((o.y - o.h / 2) - (c.y - c.h / 2)) > o.h / 2 + c.h / 2 - 8) continue;
                if (o.boss) {
                    if (c.hitCd > 0) continue;
                    o.hp -= 5; o.hitT = 0.35f; o.sqV += 2;
                    c.dir = o.x > c.x ? -1 : 1; c.bounces++; c.hitCd = 0.3f;
                    shake = Math.max(shake, 0.2f);
                    pop(o.x, o.y - o.h - 20, "咚！", Color.WHITE, 52);
                    addScore(200, true);
                    sound(Sfx.BOSS_HIT);
                    if (o.hp <= 0) bossDown(o);
                    if (c.bounces >= 4) { breakBall(c); return; }
                    continue;
                }
                if (o.ball && !o.rolling) {   // 撞到别的雪球：它也滚起来，连滚接着算
                    o.rolling = true; o.dir = c.dir; o.rollT = 0; o.bounces = 0;
                    c.chain++; o.chain = c.chain;
                    chainScore(c, o.x, o.y - BALL_R);
                    continue;
                }
                if (o.ball) continue;
                c.chain++;
                chainScore(c, o.x, o.y - o.h / 2);
                defeat(o, c.dir);
            }
        }

        private void chainScore(Critter ball, float x, float y) {
            int n = ball.chain;
            int pts = 100 << Math.min(5, n - 1);
            addScore(pts, true);
            bestChain = Math.max(bestChain, n);
            int[] cols = {Color.rgb(178, 255, 89), Color.rgb(129, 212, 250), Color.rgb(255, 213, 79), Color.rgb(255, 167, 38), Color.rgb(240, 98, 146)};
            int col = cols[Math.min(4, n - 1)];
            pop(x, y - 40, "+" + pts, col, 46 + Math.min(5, n) * 6);
            if (n >= 2) pop(W / 2, 260, n + " 连滚！", col, 60 + Math.min(5, n) * 8);
            gems(x, y, Math.min(12, 1 + n * 2));
            shake = Math.max(shake, 0.12f + 0.03f * n);
            sound(Sfx.CHAIN + Math.min(4, n - 1));
        }

        private void defeat(Critter o, int dir) {
            o.dead = true; o.deadT = 0; o.dir = dir;
            o.vx = dir * 260; o.vy = -760;
            if (o.ball) { o.ball = false; }
            maybeDrop(o.x, o.y - 30);
        }

        private void breakBall(Critter c) {
            c.dead = true; c.deadT = 0.5f; c.vx = 0; c.vy = -300;
            c.ball = false; c.rolling = false;
            sparks(c.x, c.y - BALL_R, 18, Color.rgb(255, 241, 118), true);
            snowBurst(c.x, c.y - BALL_R, 12);
            int pts = 200 + c.chain * 100;
            addScore(pts, true);
            pop(c.x, c.y - 100, "+" + pts, Color.WHITE, 48);
            gems(c.x, c.y - BALL_R, 2 + c.chain);
            maybeDrop(c.x, c.y - 30);
            sound(Sfx.BREAK);
        }

        /** 雪球放太久：小怪抖一抖钻出来，有点生气，跑得快一点。 */
        private void breakFree(Critter c) {
            c.ball = false; c.rolling = false; c.snow = 0; c.snowCd = 0; c.angry = true;
            float bottom = c.y;
            c.hw = 28; c.h = 54; c.y = bottom;
            c.vy = -600; c.sqV -= 2.5f;
            snowBurst(c.x, c.y - 30, 10);
            pop(c.x, c.y - 100, "溜出来啦！", Color.rgb(255, 204, 128), 38);
            sound(Sfx.FREE);
        }

        private void bossDown(Critter b) {
            b.dead = true; b.deadT = -0.6f; b.vx = 0; b.vy = -500; b.dir = 1;
            sparks(b.x, b.y - b.h / 2, 40, Color.rgb(255, 213, 79), true);
            sparks(b.x, b.y - b.h / 2, 20, Color.rgb(240, 98, 146), false);
            addScore(3000, true);
            pop(b.x, b.y - b.h - 30, "+3000", Color.rgb(255, 213, 79), 64);
            pop(W / 2, 260, BOSSES[world()] + " 被打败啦！", Color.WHITE, 60);
            gems(b.x, b.y - b.h / 2, 16);
            shake = 0.5f;
            for (Critter c : critters) if (!c.dead && c != b) defeat(c, c.x > b.x ? 1 : -1);   // 小跟班一起变星星
            sound(Sfx.BOSS_DOWN);
        }

        private void maybeDrop(float x, float y) {
            if (random.nextFloat() > (baby ? 0.3f : 0.22f)) return;
            Item it = new Item();
            it.kind = 1 + random.nextInt(3);
            it.x = Math.max(WALL + 30, Math.min(W - WALL - 30, x)); it.y = y; it.vy = -650; it.vx = 0; it.hw = 22; it.h = 40;
            items.add(it);
        }

        private void gems(float x, float y, int n) {
            for (int i = 0; i < n && items.size() < 60; i++) {
                Item it = new Item();
                it.kind = GEM; it.x = x; it.y = y; it.hw = 12; it.h = 24;
                double a = -Math.PI * (0.15 + 0.7 * random.nextFloat());
                float sp = 380 + random.nextFloat() * 380;
                it.vx = (float) Math.cos(a) * sp; it.vy = (float) Math.sin(a) * sp;
                items.add(it);
            }
        }

        private void updateItems(float dt) {
            for (int i = items.size() - 1; i >= 0; i--) {
                Item it = items.get(i);
                it.age += dt;
                if (it.kind == GEM) {
                    Hero t = nearestHero(it.x, it.y);
                    if (t != null && (it.age > 0.9f || winT >= 0)) {   // 宝石自己飞向最近的小勇士，越飞越快
                        float dx = t.x - it.x, dy = (t.y - 30) - it.y, dist = (float) Math.sqrt(dx * dx + dy * dy);
                        float sp = Math.min(1500, 200 + (it.age - 0.9f) * 1400);
                        if (dist < 34) { collect(t, it); items.remove(i); continue; }
                        it.x += dx / dist * sp * dt; it.y += dy / dist * sp * dt;
                        continue;
                    }
                    it.vx *= (float) Math.pow(0.4, dt);
                    move(it, dt, false, 1);
                    if (it.onGround) it.vx *= 0.8f;
                    if (it.age > 8) items.remove(i);
                    continue;
                }
                move(it, dt, false, 0.8f);
                if (it.age > 12) items.remove(i);
            }
        }

        private void collect(Hero h, Item it) {
            if (it.kind == GEM) {
                addScore(50, false);
                sparks(it.x, it.y, 3, Color.rgb(128, 222, 234), false);
                sound(Sfx.GEM);
                return;
            }
            String s;
            if (it.kind == SHOES) { h.shoes = true; s = "跑得快！"; }
            else if (it.kind == BIG) { h.big = true; s = "大雪团！"; }
            else { h.potion = true; s = "扔得远！"; }
            addScore(100, true);
            pop(h.x, h.y - 110, s, Color.rgb(255, 241, 118), 46);
            sparks(it.x, it.y - 20, 10, Color.rgb(255, 241, 118), true);
            sound(Sfx.ITEM);
        }

        private void touchHero(Hero h) {
            for (int i = items.size() - 1; i >= 0; i--) {
                Item it = items.get(i);
                if (it.kind == GEM) continue;
                if (Math.abs(it.x - h.x) < it.hw + h.hw && Math.abs((it.y - it.h / 2) - (h.y - h.h / 2)) < (it.h + h.h) / 2) {
                    collect(h, it);
                    items.remove(i);
                }
            }
            if (h.invuln > 0 || winT >= 0) return;
            for (Critter c : critters) {
                if (c.dead || c.ball || c.spawnT < 0.4f) continue;
                if (!c.boss && c.snow >= 0.5f) continue;   // 身上有雪的小怪冻得软软的，不会碰疼人
                if (Math.abs(c.x - h.x) < c.hw + h.hw - 10 && Math.abs((c.y - c.h / 2) - (h.y - h.h / 2)) < (c.h + h.h) / 2 - 14) {
                    hurt(h, c.x);
                    return;
                }
            }
            if (cloudOn && Math.abs(cloudX - h.x) < 80 && Math.abs(cloudY - (h.y - 30)) < 60) {
                hurt(h, cloudX);
                cloudVy = -500;   // 小乌云被弹回天上
            }
        }

        private void hurt(Hero h, float fromX) {
            h.lives--; hurts++;
            h.invuln = baby ? 3 : 2.5f;
            h.vy = -620; h.vx = (h.x >= fromX ? 1 : -1) * 260; h.onGround = false;
            h.sqV += 2;
            heartPulse = 1;
            shake = Math.max(shake, 0.2f);
            sound(Sfx.HURT);
            if (h.lives <= 0) {
                h.active = false; h.out = true;
                sparks(h.x, h.y - 30, 16, Color.rgb(255, 205, 210), true);
                pop(h.x, h.y - 100, "休息一下～", Color.WHITE, 42);
                boolean any = false;
                for (Hero o : heroes) if (o.active) any = true;
                if (!any) gameOver();
            } else pop(h.x, h.y - 100, "哎呀！", Color.rgb(255, 205, 210), 42);
        }

        /** 不按时间的话：小乌云飘出来慢慢追人（宝宝模式没有）。 */
        private void updateCloud(float dt) {
            if (baby || winT >= 0) { cloudOn = false; return; }
            float limit = bossLevel() ? 100 : 70;
            if (!warned && levelT > limit - 8) {
                warned = true;
                pop(W / 2, 300, "小乌云要来啦，快一点！", Color.rgb(207, 216, 220), 50);
                sound(Sfx.CLOUD);
            }
            if (!cloudOn && levelT > limit) {
                cloudOn = true; cloudX = W / 2; cloudY = CEIL - 60; cloudVx = 0; cloudVy = 120; cloudPuff = 0;
            }
            if (!cloudOn) return;
            cloudPuff += dt;
            Hero t = nearestHero(cloudX, cloudY);
            if (t == null) return;
            float sp = Math.min(150, 70 + (levelT - limit) * 2);
            float dx = t.x - cloudX, dy = (t.y - 40) - cloudY, d = Math.max(1, (float) Math.sqrt(dx * dx + dy * dy));
            float tx = dx / d * sp, ty = dy / d * sp;
            cloudVx += (tx - cloudVx) * Math.min(1, dt * 1.5f);   // 速度缓动：慢慢转向
            cloudVy += (ty - cloudVy) * Math.min(1, dt * 1.5f);
            cloudX += cloudVx * dt; cloudY += cloudVy * dt;
            cloudY = Math.max(CEIL - 40, cloudY);
        }

        private Hero nearestHero(float x, float y) {
            Hero best = null;
            float bd = 1e12f;
            for (Hero h : heroes) {
                if (!h.active) continue;
                float d = (h.x - x) * (h.x - x) + (h.y - y) * (h.y - y);
                if (d < bd) { bd = d; best = h; }
            }
            return best;
        }

        private void addScore(int n, boolean pulse) { score += n; if (pulse) scorePulse = 1; }

        // ------------------------------------------------------------ 粒子和飘字

        private Bit bit() { return bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1); }

        private void sparks(float x, float y, int n, int color, boolean star) {
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 200 + random.nextFloat() * 420;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 150;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color; b.star = star && i % 2 == 0;
                b.size = 6 + random.nextFloat() * 4; b.grav = 1100;
                bits.add(b);
            }
        }

        private void snowBurst(float x, float y, int n) {
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 80 + random.nextFloat() * 220;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 60;
                b.max = b.life = 0.3f + random.nextFloat() * 0.3f; b.color = Color.WHITE; b.star = false;
                b.size = 4 + random.nextFloat() * 5; b.grav = 600;
                bits.add(b);
            }
        }

        private void dust(float x, float y) {
            for (int i = 0; i < 5 && bits.size() < 260; i++) {
                Bit b = bit();
                b.x = x + (random.nextFloat() - 0.5f) * 30; b.y = y - 4;
                b.vx = (random.nextFloat() - 0.5f) * 220; b.vy = -60 - random.nextFloat() * 80;
                b.max = b.life = 0.3f + random.nextFloat() * 0.2f; b.color = Color.rgb(236, 239, 241); b.star = false;
                b.size = 5; b.grav = 300;
                bits.add(b);
            }
        }

        private void confetti() {
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(129, 212, 250), Color.rgb(240, 98, 146), Color.rgb(178, 255, 89), Color.WHITE};
            for (int i = 0; i < 3 && bits.size() < 260; i++) {
                Bit b = bit();
                b.x = random.nextFloat() * W; b.y = CEIL - 20;
                b.vx = (random.nextFloat() - 0.5f) * 120; b.vy = 100 + random.nextFloat() * 120;
                b.max = b.life = 2.2f; b.color = cols[random.nextInt(cols.length)]; b.star = random.nextFloat() < 0.4f;
                b.size = 7; b.grav = 80;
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
        private static float clamp01(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private static final int[][] SKY = {
                {Color.rgb(144, 202, 249), Color.rgb(232, 245, 253)},
                {Color.rgb(248, 187, 208), Color.rgb(255, 243, 224)},
                {Color.rgb(129, 212, 250), Color.rgb(255, 236, 179)},
                {Color.rgb(26, 35, 126), Color.rgb(92, 107, 192)},
        };

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            int wd = world();
            if (shaderH != h || shaderWorld != wd) {
                sky = new LinearGradient(0, Y(0), 0, Y(H), SKY[wd][0], SKY[wd][1], Shader.TileMode.CLAMP);
                shaderH = h; shaderWorld = wd;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawScenery(c, wd);
            drawSnowfall(c);
            // 两边的墙
            int wallCol = wd == 0 ? Color.rgb(93, 64, 55) : wd == 1 ? Color.rgb(236, 64, 122) : wd == 2 ? Color.rgb(161, 136, 127) : Color.rgb(57, 73, 171);
            paint.setColor(wallCol);
            c.drawRect(0, 0, X(WALL), h, paint);
            c.drawRect(X(W - WALL), 0, w, h, paint);
            drawPlatform(c, WALL, W - WALL, FLOOR, wd, true);
            for (Plat p : plats) drawPlatform(c, p.x0, p.x1, p.y, wd, false);
            for (Item it : items) drawItem(c, it);
            for (Critter cr : critters) drawCritter(c, cr, wd);
            for (Hero hr : heroes) if (hr.active) drawHero(c, hr);
            for (Puff p : puffs) {
                float a = p.dist > p.range * 0.7f ? 1 - (p.dist - p.range * 0.7f) / (p.range * 0.3f) : 1;
                paint.setColor(Color.argb((int) (255 * clamp01(a)), 255, 255, 255));
                c.drawCircle(X(p.x), Y(p.y), p.r * s, paint);
                paint.setColor(Color.argb((int) (120 * clamp01(a)), 179, 229, 252));
                c.drawCircle(X(p.x + p.r * 0.25f), Y(p.y + p.r * 0.25f), p.r * 0.55f * s, paint);
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(b.size * 4 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * 1.4f * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), b.size * s, paint);
                }
            }
            if (cloudOn) drawCloud(c);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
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

        private void drawScenery(Canvas c, int wd) {
            if (wd == 0) {   // 雪松林：远处一排松树，树梢带雪
                for (int i = 0; i < 12; i++) {
                    float x = 60 + i * 140 + (i % 2) * 30, base = 860, hh = 220 + (i * 37 % 90);
                    paint.setColor(Color.rgb(102, 153, 128));
                    path.reset(); path.moveTo(X(x), Y(base - hh)); path.lineTo(X(x - 70), Y(base)); path.lineTo(X(x + 70), Y(base)); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.argb(230, 255, 255, 255));
                    path.reset(); path.moveTo(X(x), Y(base - hh)); path.lineTo(X(x - 22), Y(base - hh + 64)); path.lineTo(X(x + 22), Y(base - hh + 64)); path.close();
                    c.drawPath(path, paint);
                }
            } else if (wd == 1) {   // 糖果镇：圆圆的软糖山和棒棒糖
                paint.setColor(Color.rgb(255, 205, 210));
                for (int i = 0; i < 6; i++) c.drawCircle(X(i * 300 + 80), Y(900), 200 * s, paint);
                for (int i = 0; i < 5; i++) {
                    float x = 150 + i * 330, y = 520 + (i % 2) * 60;
                    paint.setColor(Color.rgb(255, 255, 255));
                    c.drawRect(X(x - 5), Y(y), X(x + 5), Y(860), paint);
                    paint.setColor(i % 2 == 0 ? Color.rgb(255, 138, 128) : Color.rgb(186, 104, 200));
                    c.drawCircle(X(x), Y(y), 46 * s, paint);
                    paint.setColor(Color.argb(150, 255, 255, 255));
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7 * s);
                    rect.set(X(x - 28), Y(y - 28), X(x + 28), Y(y + 28));
                    c.drawArc(rect, time * 40 + i * 50, 250, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            } else if (wd == 2) {   // 贝壳海滩：太阳和起伏的海浪
                paint.setColor(Color.rgb(255, 241, 118));
                c.drawCircle(X(1300), Y(220), 70 * s, paint);
                for (int band = 0; band < 2; band++) {
                    paint.setColor(band == 0 ? Color.rgb(79, 195, 247) : Color.rgb(41, 182, 246));
                    path.reset();
                    float by = 640 + band * 70;
                    path.moveTo(X(0), Y(900));
                    for (float x = 0; x <= W; x += 40) path.lineTo(X(x), Y(by + 14 * (float) Math.sin(x / 90 + time * (1.2f + band * 0.4f))));
                    path.lineTo(X(W), Y(900)); path.close();
                    c.drawPath(path, paint);
                }
            } else {   // 星星夜空：月亮和一闪一闪的小星星
                paint.setColor(Color.rgb(255, 249, 196));
                c.drawCircle(X(1320), Y(230), 64 * s, paint);
                paint.setColor(SKY[3][0]);
                c.drawCircle(X(1350), Y(210), 56 * s, paint);
                for (int i = 0; i < 40; i++) {
                    float x = (i * 389 % 1540) + 30, y = 130 + (i * 211 % 600);
                    float tw = 0.5f + 0.5f * (float) Math.sin(time * 2 + i);
                    paint.setColor(Color.argb((int) (90 + 140 * tw), 255, 255, 255));
                    c.drawCircle(X(x), Y(y), (2 + 2 * tw) * s, paint);
                }
            }
        }

        private void drawSnowfall(Canvas c) {
            for (int i = 0; i < 36; i++) {
                float sp = 30 + (i % 5) * 9;
                float y = ((i * 53 % 900) + time * sp) % 900;
                float x = (i * 461 % 1560) + 20 + 20 * (float) Math.sin(time * 0.8f + i);
                paint.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(X(x), Y(y), (2.5f + i % 3) * s, paint);
            }
        }

        private void drawPlatform(Canvas c, float x0, float x1, float y, int wd, boolean floor) {
            float th = floor ? H - y : 24;
            int body, top;
            switch (wd) {
                case 0: body = Color.rgb(141, 110, 99); top = Color.WHITE; break;
                case 1: body = Color.rgb(240, 98, 146); top = Color.rgb(255, 245, 250); break;
                case 2: body = Color.rgb(255, 204, 128); top = Color.rgb(255, 236, 179); break;
                default: body = Color.rgb(179, 157, 219); top = Color.rgb(237, 231, 246); break;
            }
            paint.setColor(body);
            rect.set(X(x0), Y(y), X(x1), Y(y + th));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            if (wd == 1) {   // 糖果条纹
                paint.setColor(Color.argb(110, 255, 255, 255));
                c.save(); c.clipRect(rect);
                for (float x = x0 - 40; x < x1; x += 36) {
                    path.reset(); path.moveTo(X(x), Y(y + th)); path.lineTo(X(x + 14), Y(y + th)); path.lineTo(X(x + 14 + th), Y(y)); path.lineTo(X(x + th), Y(y)); path.close();
                    c.drawPath(path, paint);
                }
                c.restore();
            }
            paint.setColor(top);   // 顶上一层白白的雪 / 糖霜，边上垂下几个小圆
            rect.set(X(x0 - 3), Y(y - 6), X(x1 + 3), Y(y + 9));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            if (!floor) for (float x = x0 + 18; x < x1 - 10; x += 46) c.drawCircle(X(x), Y(y + 9), 6 * s, paint);
        }

        private void drawItem(Canvas c, Item it) {
            if (it.kind != GEM && it.age > 10 && ((int) (it.age * 8)) % 2 == 0) return;   // 快消失时闪一闪
            float bob = it.onGround ? (float) Math.sin(time * 4 + it.x) * 4 : 0;
            float cx = X(it.x), cy = Y(it.y - it.h / 2 + bob);
            float k = easeOutBack(Math.min(1, it.age / 0.3f));
            c.save();
            c.translate(cx, cy);
            c.scale(s * k, s * k);
            if (it.kind == GEM) {
                int col = ((int) (it.x * 7)) % 3 == 0 ? Color.rgb(240, 98, 146) : ((int) (it.x * 7)) % 3 == 1 ? Color.rgb(77, 208, 225) : Color.rgb(255, 213, 79);
                paint.setColor(col);
                path.reset(); path.moveTo(0, -14); path.lineTo(12, -3); path.lineTo(0, 14); path.lineTo(-12, -3); path.close();
                c.drawPath(path, paint);
                paint.setColor(Color.argb(170, 255, 255, 255));
                path.reset(); path.moveTo(0, -14); path.lineTo(5, -3); path.lineTo(-5, -3); path.close();
                c.drawPath(path, paint);
            } else {
                paint.setColor(Color.argb(90, 255, 255, 255));
                c.drawCircle(0, 0, 30 + 3 * (float) Math.sin(time * 6), paint);
                drawPowerIcon(c, it.kind, 1);
            }
            c.restore();
        }

        /** 道具图标，原点在中心，大约 40 宽。 */
        private void drawPowerIcon(Canvas c, int kind, float alpha) {
            int a = (int) (255 * alpha);
            if (kind == SHOES) {   // 带翅膀的小靴子
                paint.setColor(Color.argb(a, 239, 83, 80));
                rect.set(-14, -16, 2, 8); c.drawRoundRect(rect, 5, 5, paint);
                rect.set(-14, 0, 18, 14); c.drawRoundRect(rect, 7, 7, paint);
                paint.setColor(Color.argb(a, 255, 255, 255));
                rect.set(-16, 10, 20, 16); c.drawRoundRect(rect, 3, 3, paint);
                path.reset(); path.moveTo(2, -12); path.lineTo(20, -20); path.lineTo(14, -8); path.lineTo(22, -6); path.lineTo(4, -2); path.close();
                c.drawPath(path, paint);
            } else if (kind == BIG) {   // 大雪花
                paint.setColor(Color.argb(a, 255, 255, 255));
                paint.setStrokeWidth(5);
                for (int i = 0; i < 3; i++) {
                    double ang = i * Math.PI / 3;
                    float dx = (float) Math.cos(ang) * 18, dy = (float) Math.sin(ang) * 18;
                    c.drawLine(-dx, -dy, dx, dy, paint);
                }
                paint.setColor(Color.argb(a, 129, 212, 250));
                c.drawCircle(0, 0, 6, paint);
            } else {   // 远射药水：圆肚子小瓶
                paint.setColor(Color.argb(a, 224, 224, 224));
                rect.set(-5, -20, 5, -8); c.drawRect(rect, paint);
                paint.setColor(Color.argb(a, 141, 110, 99));
                rect.set(-6, -24, 6, -19); c.drawRect(rect, paint);
                paint.setColor(Color.argb(a, 171, 71, 188));
                c.drawCircle(0, 4, 14, paint);
                paint.setColor(Color.argb((int) (a * 0.6f), 255, 255, 255));
                c.drawCircle(-5, 0, 4, paint);
            }
        }

        private void drawHero(Canvas c, Hero h) {
            if (h.invuln > 0 && h.enterT > 0.5f && ((int) (h.invuln * 10)) % 2 == 0) return;   // 刚被碰到：闪一闪
            float bob = h.onGround && Math.abs(h.vx) > 30 ? (float) Math.abs(Math.sin(h.runPhase)) * -4 : 0;
            float sx = 1 + h.sq * 0.12f, sy = 1 - h.sq * 0.12f;
            int coat = h.id == 0 ? Color.rgb(66, 165, 245) : Color.rgb(255, 167, 38);
            int hat = h.id == 0 ? Color.rgb(239, 83, 80) : Color.rgb(102, 187, 106);
            int f = h.facing;
            c.save();
            c.scale(sx, sy, X(h.x), Y(h.y));
            c.translate(X(h.x), Y(h.y + bob));
            c.scale(s, s);
            // 靴子（走路时一前一后）
            float swing = h.onGround ? (float) Math.sin(h.runPhase) * 6 * Math.min(1, Math.abs(h.vx) / 200) : 3;
            paint.setColor(Color.rgb(78, 52, 46));
            rect.set(-16 + swing, -10, -2 + swing, 0); c.drawRoundRect(rect, 5, 5, paint);
            rect.set(2 - swing, -10, 16 - swing, 0); c.drawRoundRect(rect, 5, 5, paint);
            // 外套
            paint.setColor(coat);
            rect.set(-21, -42, 21, -6); c.drawRoundRect(rect, 16, 16, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(-3, -40, 3, -8); c.drawRect(rect, paint);
            // 手（扔雪团 / 踢的时候往前伸）
            float reach = h.throwT < 0.18f ? 1 - h.throwT / 0.18f : 0;
            paint.setColor(hat);
            c.drawCircle(f * (18 + 14 * easeOutCubic(reach)), -26 - 6 * reach, 7, paint);
            c.drawCircle(-f * 18, -22, 6.5f, paint);
            // 头
            paint.setColor(Color.rgb(255, 224, 189));
            c.drawCircle(0, -56, 19, paint);
            // 围巾
            paint.setColor(hat);
            rect.set(-17, -42, 17, -34); c.drawRoundRect(rect, 4, 4, paint);
            rect.set(-f * 12 - 4, -38, -f * 12 + 4, -22); c.drawRoundRect(rect, 3, 3, paint);
            // 毛线帽 + 绒球
            rect.set(-20, -78, 20, -50); c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(Color.WHITE);
            rect.set(-21, -66, 21, -58); c.drawRoundRect(rect, 4, 4, paint);
            c.drawCircle(-f * 4, -80, 6, paint);
            // 眼睛和腮红
            paint.setColor(Color.rgb(38, 50, 56));
            c.drawCircle(f * 5 - 6, -54, 3.2f, paint);
            c.drawCircle(f * 5 + 6, -54, 3.2f, paint);
            paint.setColor(Color.argb(150, 255, 138, 128));
            c.drawCircle(f * 5 - 12, -47, 4, paint);
            c.drawCircle(f * 5 + 12, -47, 4, paint);
            paint.setColor(Color.rgb(38, 50, 56));
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.2f);
            rect.set(f * 5 - 4, -50, f * 5 + 4, -44); c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
            boolean two = heroes[0].joined && heroes[1].joined;
            if (two) {   // 两个人一起玩时头顶标 1P / 2P
                text.setTextSize(24 * s);
                text.setColor(h.id == 0 ? Color.rgb(129, 212, 250) : Color.rgb(255, 204, 128));
                c.drawText((h.id + 1) + "P", X(h.x), Y(h.y - 92), text);
            }
        }

        private static final int[][] CRIT_COL = {
                {Color.rgb(255, 224, 178), Color.rgb(188, 170, 164)},
                {Color.rgb(244, 143, 177), Color.rgb(179, 157, 219)},
                {Color.rgb(239, 83, 80), Color.rgb(255, 183, 77)},
                {Color.rgb(149, 117, 205), Color.rgb(77, 208, 225)},
        };

        private void drawCritter(Canvas c, Critter cr, int wd) {
            if (cr.spawnT < 0) return;
            float appear = easeOutBack(clamp01(cr.spawnT / 0.35f));
            if (cr.ball || (cr.dead && cr.deadT >= 0.4f && cr.h == BALL_R * 2 && !cr.boss)) { drawBall(c, cr, wd, appear); return; }
            float k = cr.boss ? 2.7f : 1f;
            float sx = (1 + cr.sq * 0.13f) * appear, sy = (1 - cr.sq * 0.13f) * appear;
            c.save();
            if (cr.dead) {
                float fade = cr.boss ? clamp01(1 - (cr.deadT + 0.6f) / 1.1f) : clamp01(1 - cr.deadT / 0.55f);
                c.translate(X(cr.x), Y(cr.y - 27 * k));
                c.rotate(cr.boss ? (float) Math.sin(time * 30) * 6 : cr.rot);
                c.scale(0.4f + 0.6f * fade, 0.4f + 0.6f * fade);
                c.translate(0, 27 * k * s);
            } else {
                c.translate(X(cr.x), Y(cr.y));
            }
            c.scale(sx * s * k, sy * s * k);
            int body = CRIT_COL[wd][cr.kind];
            if (cr.hitT > 0 && cr.boss) body = blend(body, Color.WHITE, cr.hitT / 0.35f);
            int f = cr.dir;
            // 小脚
            float sw = (float) Math.sin(cr.walkPhase) * 5;
            paint.setColor(darker(body));
            rect.set(-20 + sw, -8, -6 + sw, 0); c.drawOval(rect, paint);
            rect.set(6 - sw, -8, 20 - sw, 0); c.drawOval(rect, paint);
            drawCritterBody(c, wd, cr.kind, body, f);
            // 眼睛
            boolean dizzy = cr.dead;
            for (int sd = -1; sd <= 1; sd += 2) {
                float ex = f * 6 + sd * 10, ey = -30;
                if (dizzy) {
                    paint.setColor(Color.rgb(33, 33, 33)); paint.setStrokeWidth(3);
                    c.drawLine(ex - 5, ey - 5, ex + 5, ey + 5, paint);
                    c.drawLine(ex + 5, ey - 5, ex - 5, ey + 5, paint);
                } else {
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex, ey, 7.5f, paint);
                    paint.setColor(Color.rgb(33, 33, 33));
                    c.drawCircle(ex + f * 2, ey + 1, 4.2f, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex + f * 2 + 1.5f, ey - 1, 1.4f, paint);
                }
            }
            if ((cr.angry || cr.boss) && !dizzy) {   // 生气的小眉毛（还是很可爱）
                paint.setColor(Color.rgb(62, 39, 35)); paint.setStrokeWidth(2.6f);
                c.drawLine(f * 6 - 16, -42, f * 6 - 5, -39, paint);
                c.drawLine(f * 6 + 16, -42, f * 6 + 5, -39, paint);
            }
            paint.setColor(Color.argb(140, 255, 138, 128));
            c.drawCircle(f * 6 - 17, -20, 4, paint);
            c.drawCircle(f * 6 + 17, -20, 4, paint);
            if (cr.boss) {   // 小王冠
                paint.setColor(Color.rgb(255, 213, 79));
                path.reset(); path.moveTo(-14, -56); path.lineTo(-14, -70); path.lineTo(-7, -62); path.lineTo(0, -74); path.lineTo(7, -62); path.lineTo(14, -70); path.lineTo(14, -56); path.close();
                c.drawPath(path, paint);
            }
            // 身上的雪：从下往上裹上来
            float frac = clamp01(cr.snow / snowMax);
            if (frac > 0 && !cr.dead) {
                c.save();
                c.clipRect(-40, -56 * frac - 2, 40, 4);
                paint.setColor(Color.argb(240, 255, 255, 255));
                rect.set(-33, -58, 33, 3); c.drawOval(rect, paint);
                c.restore();
                paint.setColor(Color.WHITE);
                for (int i = -2; i <= 2; i++) c.drawCircle(i * 12, -56 * frac + 1, 7, paint);
            }
            c.restore();
            if (cr.boss && !cr.dead) {   // 大怪的血条：缓动追到当前值
                bossShown += (cr.hp / cr.maxHp - bossShown) * 0.15f;
                float bw = 180, bx = cr.x - bw / 2, by = cr.y - cr.h - 50;
                paint.setColor(Color.argb(110, 0, 0, 0));
                rect.set(X(bx), Y(by), X(bx + bw), Y(by + 14)); c.drawRoundRect(rect, 7 * s, 7 * s, paint);
                paint.setColor(Color.rgb(255, 138, 128));
                rect.set(X(bx), Y(by), X(bx + bw * clamp01(bossShown)), Y(by + 14)); c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            }
        }

        /** 小怪的身体和每个世界的特色小配件。原点在脚底中间，身体大约 56 宽 52 高。 */
        private void drawCritterBody(Canvas c, int wd, int kind, int body, int f) {
            if (wd == 2 && kind == 0) {   // 小螃蟹：两只大钳子 + 眼睛长在小柄上
                paint.setColor(body);
                c.drawCircle(-30, -24, 11, paint);
                c.drawCircle(30, -24, 11, paint);
                paint.setColor(Color.argb(255, 255, 205, 210));
                path.reset(); path.moveTo(-36, -30); path.lineTo(-26, -24); path.lineTo(-38, -20); path.close(); c.drawPath(path, paint);
                path.reset(); path.moveTo(36, -30); path.lineTo(26, -24); path.lineTo(38, -20); path.close(); c.drawPath(path, paint);
                paint.setColor(body);
                c.drawRect(f * 6 - 12, -46, f * 6 - 8, -34, paint);
                c.drawRect(f * 6 + 8, -46, f * 6 + 12, -34, paint);
            }
            paint.setColor(body);
            rect.set(-28, -50, 28, -2); c.drawOval(rect, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(-18, -46, -4, -36); c.drawOval(rect, paint);
            switch (wd * 2 + kind) {
                case 0: {   // 蘑菇团：红帽子白点点
                    paint.setColor(Color.rgb(229, 57, 53));
                    rect.set(-32, -66, 32, -30); c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(-14, -56, 5, paint); c.drawCircle(6, -60, 4, paint); c.drawCircle(20, -52, 4, paint);
                    break;
                }
                case 1: {   // 橡果仔：带小柄的帽子
                    paint.setColor(Color.rgb(109, 76, 65));
                    rect.set(-27, -60, 27, -36); c.drawArc(rect, 180, 180, true, paint);
                    rect.set(-2, -66, 3, -56); c.drawRect(rect, paint);
                    break;
                }
                case 2: {   // 果冻团：亮晶晶的高光
                    paint.setColor(Color.argb(140, 255, 255, 255));
                    rect.set(8, -44, 18, -38); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(90, 255, 255, 255));
                    rect.set(-24, -12, 24, -4); c.drawOval(rect, paint);
                    break;
                }
                case 3: {   // 棒棒糖头
                    paint.setColor(Color.WHITE);
                    c.drawRect(-2, -66, 2, -46, paint);
                    paint.setColor(Color.rgb(255, 213, 79));
                    c.drawCircle(0, -70, 10, paint);
                    paint.setColor(Color.rgb(239, 83, 80));
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f);
                    rect.set(-6, -76, 6, -64); c.drawArc(rect, 0, 270, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    break;
                }
                case 4: break;   // 小螃蟹前面画过了
                case 5: {   // 背着小海螺
                    paint.setColor(Color.rgb(255, 236, 179));
                    c.drawCircle(-f * 14, -50, 14, paint);
                    paint.setColor(Color.rgb(255, 167, 38));
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f);
                    rect.set(-f * 14 - 8, -58, -f * 14 + 8, -42); c.drawArc(rect, 0, 280, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    break;
                }
                case 6: {   // 星星触角
                    paint.setColor(Color.rgb(126, 87, 194));
                    paint.setStrokeWidth(3);
                    c.drawLine(0, -48, f * 6, -64, paint);
                    text.setTextSize(22);
                    text.setColor(Color.rgb(255, 235, 59));
                    c.drawText("★", f * 6, -58, text);
                    break;
                }
                default: {   // 月牙帽
                    paint.setColor(Color.rgb(255, 241, 118));
                    c.drawCircle(f * 4, -52, 13, paint);
                    paint.setColor(body);
                    c.drawCircle(f * 4 + 6, -56, 11, paint);
                    break;
                }
            }
        }

        private void drawBall(Canvas c, Critter cr, int wd, float appear) {
            float r = BALL_R;
            float wob = !cr.rolling && cr.ballT < 2 && !cr.dead ? (float) Math.sin(time * 40) * 4 * (1 - cr.ballT / 2) : 0;   // 快抖出来了
            float sx = (1 + cr.sq * 0.1f) * appear, sy = (1 - cr.sq * 0.1f) * appear;
            float cx = X(cr.x + wob), cy = Y(cr.y - r);
            c.save();
            c.scale(sx, sy, cx, Y(cr.y));
            // 影子
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(cx - r * 0.9f * s, Y(cr.y - 6), cx + r * 0.9f * s, Y(cr.y + 4)); c.drawOval(rect, paint);
            if (!cr.rolling) {   // 小脚从雪球底下露出来
                paint.setColor(darker(CRIT_COL[wd][cr.kind]));
                rect.set(cx - 22 * s, Y(cr.y - 8), cx - 8 * s, Y(cr.y)); c.drawOval(rect, paint);
                rect.set(cx + 8 * s, Y(cr.y - 8), cx + 22 * s, Y(cr.y)); c.drawOval(rect, paint);
            }
            paint.setColor(Color.WHITE);
            c.drawCircle(cx, cy, r * s, paint);
            paint.setColor(Color.argb(90, 144, 202, 249));
            c.drawCircle(cx + r * 0.25f * s, cy + r * 0.25f * s, r * 0.72f * s, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(cx - r * 0.1f * s, cy - r * 0.1f * s, r * 0.7f * s, paint);
            // 滚动的花纹
            c.save();
            c.rotate(cr.rot, cx, cy);
            paint.setColor(Color.argb(110, 144, 202, 249));
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3 * s);
            rect.set(cx - r * 0.6f * s, cy - r * 0.6f * s, cx + r * 0.6f * s, cy + r * 0.6f * s);
            c.drawArc(rect, 20, 90, false, paint);
            c.drawArc(rect, 200, 90, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
            if (!cr.rolling) {   // 雪球里探出两只眼睛
                for (int sd = -1; sd <= 1; sd += 2) {
                    paint.setColor(Color.rgb(33, 33, 33));
                    c.drawCircle(cx + sd * 10 * s, cy - 2 * s, 4 * s, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(cx + sd * 10 * s + 1.4f * s, cy - 3.4f * s, 1.3f * s, paint);
                }
            } else {   // 滚起来时身后拖一串雪
                paint.setColor(Color.argb(120, 255, 255, 255));
                for (int i = 1; i <= 3; i++) c.drawCircle(cx - cr.dir * i * 16 * s, Y(cr.y - 8 - i * 2), (9 - i * 2) * s, paint);
            }
            c.restore();
        }

        private void drawCloud(Canvas c) {
            float bob = (float) Math.sin(cloudPuff * 3) * 6;
            float x = cloudX, y = cloudY + bob, k = easeOutBack(clamp01(cloudPuff / 0.6f));
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k, s * k);
            paint.setColor(Color.rgb(144, 164, 174));
            c.drawCircle(-36, 6, 30, paint); c.drawCircle(0, -12, 40, paint); c.drawCircle(38, 6, 30, paint);
            rect.set(-60, 0, 60, 36); c.drawRoundRect(rect, 18, 18, paint);
            paint.setColor(Color.rgb(38, 50, 56));
            c.drawCircle(-14, 0, 4.5f, paint); c.drawCircle(14, 0, 4.5f, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3);
            rect.set(-8, 10, 8, 20); c.drawArc(rect, 200, 140, false, paint);   // 嘟着嘴
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(160, 129, 212, 250));   // 小雨点
            for (int i = 0; i < 4; i++) {
                float ry = 44 + ((cloudPuff * 120 + i * 20) % 50);
                c.drawCircle(-36 + i * 24, ry, 4, paint);
            }
            c.restore();
        }

        private static int darker(int col) {
            return Color.rgb((int) (Color.red(col) * 0.7f), (int) (Color.green(col) * 0.7f), (int) (Color.blue(col) * 0.7f));
        }

        private static int blend(int a, int b, float t) {
            t = clamp01(t);
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        // ------------------------------------------------------------ HUD 和卡片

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
            float size = h * 0.034f, cy = h * 0.05f, gap = size * 0.6f;
            float left = X(WALL) + size * 0.4f, right = X(W - WALL) - size * 0.4f;
            String a = "得分 " + Math.round(shownScore), b = "最高 " + Math.max(bestOf(level), score);
            float wa = Math.max(pw("得分 888888", size), pw(a, size)), wb = Math.max(pw("最高 888888", size), pw(b, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.06f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + gap + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            String lv = "第 " + (level + 1) + " 关 · " + WORLDS[world()];
            float wl = pw("第 88 关 · 星星夜空", size);
            pill(c, w / 2f, cy, lv, size, Color.rgb(178, 255, 89), 1, wl);
            // 每个小勇士的心：固定宽度
            float wh = Math.max(pw("1P ❤×8", size), pw("2P ❤×8", size));
            float x = right - wh / 2;
            for (int i = 0; i < 2; i++) {
                Hero hr = heroes[i];
                if (!hr.joined) continue;
                String hs = (i + 1) + "P ❤×" + Math.max(0, hr.lives);
                int col = hr.out ? Color.argb(150, 255, 255, 255) : i == 0 ? Color.rgb(129, 212, 250) : Color.rgb(255, 204, 128);
                pill(c, x, cy, hs, size, col, 1 + 0.08f * (float) Math.sin(heartPulse * Math.PI), wh);
                // 拿到的道具图标排在心下面
                float ix = x - wh / 2 + size * 0.9f;
                boolean[] has = {hr.shoes, hr.big, hr.potion};
                for (int k = 0; k < 3; k++) {
                    if (!has[k]) continue;
                    c.save();
                    c.translate(ix, cy + size * 1.75f);
                    c.scale(size / 40f, size / 40f);
                    drawPowerIcon(c, k + 1, 1);
                    c.restore();
                    ix += size * 1.4f;
                }
                x -= wh + gap;
            }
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
            float cw = w * 0.58f, ch = h * 0.62f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 26, 54, 93));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(179, 229, 252);
            int starsShown = -1;
            if (state == TITLE) {
                title = "❄ 雪球小勇士 ❄";
                sub = "◀  第 " + (level + 1) + " 关 · " + WORLDS[world()] + (bossLevel() ? " · 大怪" : "") + "  ▶";
                starsShown = starsOf(level);
                l1 = "◀ ▶ 走 · ▲ 跳 · OK 扔雪团 · 贴着雪球按 OK 踢";
                l2 = "遥控器是 1P，手柄是 2P（手柄 A 跳、X 扔），随时按一下就加入";
                hint = "按 OK 键出发";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79);
                sub = "第 " + (level + 1) + " 关 · 得分 " + score;
                l1 = "◀ 重玩这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == OVER) {
                title = "差一点点！"; tc = Color.WHITE;
                sub = "第 " + (level + 1) + " 关 · " + WORLDS[world()];
                l1 = "得了 " + score + " 分" + (bestChain >= 2 ? " · 最多 " + bestChain + " 连滚" : "");
                hint = "真棒，按 OK 再来一次吧！";
            } else {
                boolean last = level + 1 >= LEVELS;
                title = last ? "全部通关啦！" : bossLevel() ? "打败大怪啦！" : "过关啦！"; tc = Color.rgb(255, 213, 79);
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                starsShown = earnedStars;
                l1 = (bestChain >= 2 ? "最多 " + bestChain + " 连滚 · " : "") + (hurts == 0 ? "一下都没被碰到！" : "下次少碰一下就多一颗星");
                hint = last ? "太厉害了！按 OK 回到开始" : "按 OK 去下一关　◀ 再玩一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.08f);
            c.drawText(title, cx, y + ch * 0.17f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.045f);
            c.drawText(sub, cx, y + ch * 0.3f, text);
            if (starsShown >= 0) {   // 三颗星：过关时依次弹出来
                for (int i = 0; i < 3; i++) {
                    float local = state == CLEAR ? clamp01((Math.max(0, winT - 0.5f) / 0.9f - i * 0.25f) / 0.35f) : 1;
                    float k = i < starsShown ? easeOutBack(local) : 1;
                    text.setTextSize(h * 0.07f * Math.max(0.01f, k));
                    text.setColor(i < starsShown ? Color.rgb(255, 213, 79) : Color.argb(70, 255, 255, 255));
                    c.drawText("★", cx + (i - 1) * h * 0.09f, y + ch * 0.45f, text);
                }
            }
            float ly = starsShown >= 0 ? 0.56f : 0.47f;
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * ly, text);
            if (l2 != null) { text.setTextSize(h * 0.026f); c.drawText(l2, cx, y + ch * (ly + 0.075f), text); text.setTextSize(h * 0.03f); }
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.74f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            float hk = state == TITLE ? 1 + 0.04f * (float) Math.sin(time * 4) : 1;   // 开始提示轻轻呼吸
            c.save();
            c.scale(hk, hk, cx, y + ch * 0.88f);
            c.drawText(hint, cx, y + ch * 0.89f, text);
            c.restore();
            c.restore();
        }
    }
}
