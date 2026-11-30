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
 * 双人合作：开局用哪个设备，那个就是 1P；另一个（手柄 / 第二台手机，或遥控器）在游戏里按 A / OK 随时加入当 2P（红色小团子）。
 * 镜头跟着两个人中间；一个人掉坑或被碰到不算输，变成泡泡飘回同伴身边再冒出来（两个人都倒下才扣心）。
 * 一个人碰到旗子就过关，另一个坐泡泡飞过去。金币和分数两个人合计。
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

    /** 手柄 / 第二台手机（source 是 GAMEPAD 或 JOYSTICK）。 */
    private static boolean fromPad(KeyEvent e) {
        int s = e.getSource();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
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
        if (game.keyDown(keyCode, event.getRepeatCount(), fromPad(event))) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode, fromPad(event))) return true;
        return super.onKeyUp(keyCode, event);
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
            if (dir != padDir) {   // 摇杆也要“松开”，否则按住跑的状态停不下来
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir], true);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true);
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
            Critter bug;   // 小豆虫用角色库画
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
        private int maxLives = tunedLives();   // 先把所有参数登记一遍，面板一打开就列全
        private int tunedLives() { tuneAll(); return Math.max(1, (baby ? 5 : 3) + tuneLives()); }
        // ---- 调参面板（家长菜单键打开）：在原数值上乘倍数，宝宝模式的放宽照样生效 ----
        private static float tuneRun() { return Tune.f("run", "跑步速度", 1f, 0.6f, 1.4f, 0.1f); }
        private static float tuneJump() { return Tune.f("jump", "跳跃高度", 1f, 0.9f, 1.3f, 0.05f); }
        private static float tuneBug() { return Tune.f("bug", "小虫速度", 1f, 0.2f, 2f, 0.1f); }
        private static int tuneLives() { return Tune.i("lives", "命数加减", 0, -2, 5); }
        private static void tuneAll() { tuneRun(); tuneJump(); tuneBug(); tuneLives(); }
        private final float runMax = baby ? 380 : 430, enemySpeed = baby ? 45 : 80;
        private final String sfxKey = baby ? "_baby" : "";

        private int state = TITLE, level, unlocked, lives = maxLives, coins, stomps, score, best, earnedStars;
        private float time, cardT, shake, scorePulse, heartPulse, coinPulse, shownScore, winT, titleCam, joinPulse;
        private float checkX, checkY, goalX, goalY;

        /** 一个小团子（1P / 2P 各一个）。 */
        static final class P {
            final int id;
            final Critter hero;
            boolean active, onGround, left, right, jumpHeld;
            float prevPy, px, py, vx, vy, coyote, buffer, invuln, runPhase, respawnT = 9, safeX, safeY, hurtT = 9, edgeT;
            int facing = 1;
            Ent riding;
            // 泡泡：掉坑 / 被碰到 / 落在后面太远时，坐泡泡飘回同伴身边
            boolean bub;
            float bubT, bubPopT = 9;
            P(int id, Critter hero) { this.id = id; this.hero = hero; }
        }
        private final P[] pl = {new P(0, makeHero(0)), new P(1, makeHero(1))};
        private boolean p1Pad;   // 开局用的是不是手柄：那个设备是 1P，另一种设备是 2P
        private static final int[] PCOL = {0xFF42A5F5, 0xFFEF5350};   // 1P 蓝、2P 红（和手机手柄页面一致）
        private float cam;
        private Shader sky;
        private int shaderH = -1;
        // 共享角色库 / 界面库
        private final Ui ui = new Ui();
        private final Critter heroMascot = makeHero(0), hero2Mascot = makeHero(1), bugMascot = makeBug();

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

        /** 小团子：1P 薄荷绿、头顶一棵小嫩芽；2P 草莓红、头顶小黄芽。 */
        private static Critter makeHero(int id) {
            Critter k = new Critter();
            if (id == 0) { k.body = 0xFF4DD0B4; k.belly = 0xFFB2EBDC; k.accent = 0xFF8BC34A; }
            else { k.body = 0xFFFF7A8A; k.belly = 0xFFFFD6DC; k.accent = 0xFFFFCA28; }
            k.shape = Critter.SHAPE_BLOB; k.ears = Critter.EAR_ANTENNA; k.tail = Critter.TAIL_NONE;
            k.rebuild();
            return k;
        }

        /** 小豆虫：紫色圆豆子，两只小脚，粉色小触角。 */
        private static Critter makeBug() {
            Critter k = new Critter();
            k.body = 0xFF9575CD; k.belly = 0xFFD1C4E9; k.accent = 0xFFFF8A80;
            k.shape = Critter.SHAPE_BLOB; k.ears = Critter.EAR_ANTENNA; k.tail = Critter.TAIL_NONE;
            k.rebuild();
            return k;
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
                case ENEMY: e.w = 50; e.h = 46; e.vx = -enemySpeed; e.bug = makeBug(); e.bug.pose = Toon.WALK; e.bug.face = -1; break;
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
            for (Ent e : ents) if (e.kind == GOAL) { goalX = e.x; goalY = e.y; }
            checkX = 2 * T + T / 2; checkY = 13 * T;
            for (P p : pl) placeAt(p, checkX - p.id * 50, checkY);
            cam = 0; titleCam = 0;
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

        private void placeAt(P p, float x, float y) {
            p.px = p.safeX = x; p.py = p.safeY = y; p.vx = p.vy = 0; p.facing = 1;
            p.riding = null; p.onGround = true; p.bub = false; p.bubT = 0; p.edgeT = 0;
        }

        private void clearInput() { for (P p : pl) { p.left = p.right = p.jumpHeld = false; } }

        private boolean two() { return pl[1].active; }

        /** 站着（没在泡泡里）的玩家。 */
        private boolean up(P p) { return p.active && !p.bub; }

        private P mate(P p) { return pl[1 - p.id]; }

        private void startLevel(int n) {
            level = n;
            buildLevel(n);
            tuneAll();
            maxLives = tunedLives();
            lives = maxLives; coins = 0; stomps = 0; score = 0; shownScore = 0; newRecord = false;
            bits.clear(); pops.clear();
            for (P p : pl) { p.invuln = 0; p.respawnT = 0; p.hurtT = 9; p.buffer = 0; p.bubPopT = 9; }
            pl[0].active = true;
            clearInput();
            best = bestOf(n);
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void join(P p) {
            P a = pl[0];
            p.active = true;
            float x = Math.max(cam + 80, Math.min(cam + W - 80, a.px - 50));
            if (up(a) && a.onGround) placeAt(p, x, a.py); else { placeAt(p, x, 0); bubble(p); }
            p.invuln = 1.2f; p.respawnT = 0; p.hurtT = 9; p.buffer = 0;
            p.left = p.right = p.jumpHeld = false;
            pop(p.px, p.py - 130, "2P 来啦！", PCOL[1], 50);
            sparks(p.px, p.py - 40, 12, Color.rgb(255, 205, 210));
            sound(Sfx.CHECK);
        }

        private void gameOver() {
            state = OVER; cardT = -0.6f;
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        private void win(P who) {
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
            P m = mate(who);   // 同伴坐泡泡飞到旗子旁边
            if (m.active && !m.bub) bubble(m);
        }

        void onLeave() {
            hidden = true;
            clearInput();
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                clearInput();
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER || state == WIN) { toTitle(); return false; }
            return true;
        }

        private void toTitle() { state = TITLE; cardT = 0; pl[1].active = false; buildLevel(level); }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private P who(boolean pad) { return pl[pad == p1Pad ? 0 : 1]; }

        boolean keyUp(int k, boolean pad) {
            P p = who(pad);
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { p.left = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { p.right = false; return true; }
            if (isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP) { p.jumpHeld = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PLAY) {
                P p = who(pad);
                boolean jump = isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP;
                if (!p.active) {   // 另一个设备：按 A / OK 加入
                    if (jump && repeat == 0) join(p);
                    return jump || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_DOWN;
                }
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { p.left = true; return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { p.right = true; return true; }
                if (jump) {
                    if (repeat == 0) { p.buffer = 0.13f; p.jumpHeld = true; }   // 跳跃缓冲：落地前一点点按也算
                    return true;
                }
                return k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) { p1Pad = pad; startLevel(level); }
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
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时游戏暂停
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
            joinPulse += dt;
            for (P p : pl) { p.hurtT += dt; p.bubPopT += dt; }
            updateCharacters(dt);
            if (state == TITLE || state == PLAY || state == WIN) for (Ent e : ents) e.t += dt;

            if (state == TITLE) {   // 开始画面：镜头慢慢扫过选中的关
                updatePlatforms(dt);
                titleCam += dt * 60;
                float maxCam = cols * T - W;
                float k = (float) (0.5 - 0.5 * Math.cos(titleCam / Math.max(200, maxCam) * Math.PI));
                cam = k * maxCam;
                for (P p : pl) p.runPhase += dt * 3;
                return;
            }
            if (state == PAUSE || state == OVER) return;
            if (state == WIN) {
                winT += dt;
                if (random.nextFloat() < dt * 8) confetti();
                updatePlatforms(dt);
                for (P p : pl) {
                    if (!p.active) continue;
                    if (p.bub) { updateBubble(p, dt); continue; }
                    p.vx += (0 - p.vx) * Math.min(1, dt * 6);
                    float wt = winT + p.id * 0.35f;   // 两个人错开一点蹦
                    if (p.onGround && wt > 0.4f && ((int) (wt / 0.7f)) != ((int) ((wt - dt) / 0.7f))) { p.vy = -700; p.onGround = false; p.hero.jump(0.8f); }   // 高兴地蹦
                    physics(p, dt, 0);
                }
                updateCam(dt);
                return;
            }

            updatePlatforms(dt);
            updateEnemies(dt);
            for (P p : pl) {
                if (!p.active || state != PLAY) continue;
                p.invuln = Math.max(0, p.invuln - dt);
                p.respawnT += dt;
                p.buffer -= dt;
                if (p.bub) { updateBubble(p, dt); continue; }
                int dir = (p.right ? 1 : 0) - (p.left ? 1 : 0);
                if (dir != 0) p.facing = dir;
                float target = dir * runMax * tuneRun();
                float a = p.onGround ? (dir != 0 ? 2600 : 3000) : 1700;   // 速度缓动：按住加速，松开滑一小段
                if (p.vx < target) p.vx = Math.min(target, p.vx + a * dt); else if (p.vx > target) p.vx = Math.max(target, p.vx - a * dt);
                p.coyote = p.onGround ? 0.1f : p.coyote - dt;   // 离开平台后 0.1 秒内还能起跳
                if (p.buffer > 0 && p.coyote > 0) {
                    p.vy = -JUMP_V * (float) Math.sqrt(tuneJump()); p.onGround = false; p.coyote = 0; p.buffer = 0; p.riding = null;
                    p.hero.jump(1);
                    dust(p.px, p.py, 5);
                    sound(Sfx.JUMP);
                }
                physics(p, dt, 1);
                if (p.onGround) p.runPhase += Math.abs(p.vx) * dt / 26;

                collectCoins(p);
                touchEnts(p);
                if (state != PLAY) return;
                if (p.py > ROWS * T + 140) fellInPit(p);
                if (state != PLAY) return;
            }
            // 双人：一个人顶在屏幕边上跑了一会儿，落在后面的那个坐泡泡跟上来
            if (two()) for (P p : pl) {
                if (p.edgeT > 1.3f && up(mate(p))) {
                    p.edgeT = 0;
                    bubble(mate(p));
                    pop(mate(p).px, mate(p).py - 120, "跟上来～", PCOL[mate(p).id], 40);
                }
            }
            updateCam(dt);
        }

        private void updateCam(float dt) {
            float target;
            P a = pl[0], b = pl[1];
            if (up(a) && up(b)) target = (a.px + b.px) / 2 - W * 0.5f;   // 双人：镜头跟着两个人中间
            else {
                P f = up(b) && !up(a) ? b : a;
                target = f.px - W * 0.4f + (two() ? 0 : f.vx * 0.35f);
            }
            target = Math.max(0, Math.min(cols * T - W, target));
            cam += (target - cam) * Math.min(1, dt * 5);   // 镜头平滑跟随
        }

        // ------------------------------------------------------------ 泡泡

        private void bubble(P p) {
            p.bub = true; p.bubT = 0;
            p.vx = 0; p.vy = 0; p.onGround = false; p.riding = null; p.buffer = 0;
            p.left = p.right = p.jumpHeld = false;
            if (p.py > H - 80) p.py = H - 80;   // 掉进坑里：从屏幕底下冒出来
            p.px = Math.max(cam + 60, Math.min(cam + W - 60, p.px));
            p.hurtT = 9;
        }

        /** 泡泡先往上飘，再缓缓飘到同伴头顶（过关时飘到旗子旁边），然后啵地一下冒出来。 */
        private void updateBubble(P p, float dt) {
            p.bubT += dt;
            P m = mate(p);
            float tx, ty;
            boolean canPop;
            if (state == WIN) { tx = goalX - 70 - p.id * 10; ty = goalY - 70; canPop = p.bubT > 1.2f; }
            else if (up(m)) { tx = m.px - m.facing * 50; ty = m.py - 120; canPop = p.bubT > (baby ? 2.2f : 2.8f) && m.onGround; }
            else { tx = p.px; ty = Math.min(p.py, H * 0.45f); canPop = false; }   // 两个都在泡泡里：先等着（另一处会处理）
            if (p.bubT < 0.5f) p.py -= 260 * dt * (1 - p.bubT / 0.5f);   // 先往上一冒
            else {
                float k = Math.min(1, dt * 2.4f);
                p.px += (tx - p.px) * k;
                p.py += (ty + (float) Math.sin(p.bubT * 3) * 10 - p.py) * k;
            }
            if (canPop && Math.abs(p.px - tx) < 40 && Math.abs(p.py - ty) < 50) {
                if (state == WIN) popBubble(p, tx, goalY);
                else {   // 冒在同伴身后一点点（那里有地面才行，不然就冒在同伴脚下）
                    float x = m.px - m.facing * 46;
                    int row = (int) (m.py / T);
                    boolean ok = m.riding == null && floorAt((int) ((x - HW) / T), row) && floorAt((int) ((x + HW) / T), row)
                            && !solid((int) ((x - HW) / T), row - 1) && !solid((int) ((x + HW) / T), row - 1);
                    popBubble(p, ok ? x : m.px, m.py);
                }
            }
        }

        private void popBubble(P p, float x, float y) {
            p.bub = false; p.bubPopT = 0;
            p.px = p.safeX = x; p.py = p.safeY = y; p.vx = 0; p.vy = -380; p.onGround = false; p.riding = null;
            p.respawnT = 0.2f; p.invuln = 1.4f;
            p.hero.jump(1);
            sparks(x, y - 60, 14, Color.rgb(179, 229, 252));
            pop(x, y - 140, "啵！", Color.WHITE, 46);
            sound(Sfx.SPRING);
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
                float nx = e.x + e.vx * tuneBug() * dt;
                int row = (int) (e.y / T) ;   // 脚下那一行
                int front = (int) ((nx + Math.signum(e.vx) * e.w / 2) / T);
                boolean wall = solid(front, row - 1);
                boolean floor = floorAt(front, row);
                if (wall || !floor) e.vx = -e.vx; else e.x = nx;
            }
        }

        /** 移动小团子并处理和地形、平台的碰撞。 */
        private void physics(P p, float dt, int mode) {
            p.prevPy = p.py;
            if (p.riding != null) { p.px += p.riding.dx; p.py += p.riding.dy; }
            float gmul = 1;
            if (p.vy < 0 && !p.jumpHeld && mode == 1) gmul = 2.5f;              // 早松手：跳得矮
            else if (Math.abs(p.vy) < 140 && p.jumpHeld) gmul = 0.6f;           // 最高点稍微停一下，好控制
            p.vy = Math.min(MAX_FALL, p.vy + GRAV * gmul * dt);
            // 横向
            float oldPx = p.px;
            p.px += p.vx * dt;
            if (mode == 1 && up(mate(p))) {   // 双人：不能跑出屏幕，顶在边上记个时（太久了就把落后的同伴用泡泡带过来）
                float lo = cam + 40, hi = cam + W - 40;
                boolean push = false;
                if (p.px > hi && p.vx > 0) { p.px = Math.max(hi, oldPx); push = p.right; }
                else if (p.px < lo && p.vx < 0) { p.px = Math.min(lo, oldPx); push = p.left; }
                p.edgeT = push ? p.edgeT + dt : 0;
            } else p.edgeT = 0;
            float top = p.py - PH + 2, bot = p.py - 2;
            int r0 = (int) Math.floor(top / T), r1 = (int) Math.floor(bot / T);
            if (p.vx > 0) {
                int c = (int) Math.floor((p.px + HW) / T);
                for (int r = r0; r <= r1; r++) if (solid(c, r)) { p.px = c * T - HW - 0.01f; p.vx = 0; break; }
            } else if (p.vx < 0) {
                int c = (int) Math.floor((p.px - HW) / T);
                for (int r = r0; r <= r1; r++) if (solid(c, r)) { p.px = (c + 1) * T + HW + 0.01f; p.vx = 0; break; }
            }
            // 纵向
            float old = p.py;
            p.py += p.vy * dt;
            boolean was = p.onGround;
            float impact = p.vy;
            p.onGround = false;
            p.riding = null;
            int cl = (int) Math.floor((p.px - HW + 1) / T), cr = (int) Math.floor((p.px + HW - 1) / T);
            if (p.vy >= 0) {
                int ra = (int) Math.floor(old / T), rb = (int) Math.floor(p.py / T);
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
                    if (p.px + HW < e.x || p.px - HW > e.x + e.w) continue;
                    if (old <= e.y + 0.5f && p.py >= e.y && e.y < land) { land = e.y; best = e; }
                }
                if (land != Float.MAX_VALUE) {
                    p.py = land; p.vy = 0; p.onGround = true; p.riding = best;
                    if (!was && impact > 350) {
                        p.hero.land(Math.min(1.5f, 0.5f + impact / 1600f));
                        dust(p.px, p.py, 4);
                        if (impact > 700) sound(Sfx.LAND);
                    }
                }
            } else {
                float head = p.py - PH;
                int r = (int) Math.floor(head / T);
                boolean hit = false;
                for (int c = cl; c <= cr; c++) if (solid(c, r) && r >= 0) hit = true;
                if (hit) { p.py = (r + 1) * T + PH; p.vy = 0; }
            }
            if (p.px < HW) p.px = HW;
            // 记下最后站稳的地方（宝宝模式掉坑后从这里回来）
            if (p.onGround && p.riding == null) {
                int row = (int) (p.py / T);
                if (floorAt(cl, row) && floorAt(cr, row)) { p.safeX = p.px; p.safeY = p.py; }
            }
        }

        private void collectCoins(P p) {
            int cl = (int) Math.floor((p.px - HW) / T), cr = (int) Math.floor((p.px + HW) / T);
            int r0 = (int) Math.floor((p.py - PH) / T), r1 = (int) Math.floor((p.py - 1) / T);
            for (int r = Math.max(0, r0); r <= r1 && r < ROWS; r++)
                for (int c = Math.max(0, cl); c <= cr && c < cols; c++)
                    if (g[r][c] == 'o') {
                        g[r][c] = '.';
                        coins++; score += 10; scorePulse = 1; coinPulse = 1;
                        sparks(c * T + T / 2, r * T + T / 2, 6, Color.rgb(255, 213, 79));
                        sound(Sfx.COIN);
                    }
        }

        private void touchEnts(P p) {
            float old = p.prevPy;
            for (int i = 0; i < ents.size(); i++) {
                Ent e = ents.get(i);
                switch (e.kind) {
                    case ENEMY: {
                        if (e.dieT >= 0) break;
                        if (Math.abs(p.px - e.x) > HW + e.w / 2 - 4 || p.py < e.y - e.h || p.py - PH > e.y) break;
                        if (p.vy > 0 && old <= e.y - e.h + 22) {   // 从上面踩
                            e.dieT = 0;
                            e.bug.hurt();
                            stomps++; score += 50; scorePulse = 1;
                            p.vy = p.jumpHeld ? -1000 : -720; p.onGround = false; p.hero.jump(0.7f);
                            pop(e.x, e.y - e.h - 30, "+50", Color.rgb(178, 255, 89), 46);
                            sound(Sfx.STOMP);
                        } else if (p.invuln <= 0 && p.respawnT > 0.6f) hurt(p, e.x);
                        break;
                    }
                    case SPRING: {
                        float st = e.y - e.h;
                        if (p.vy > 0 && Math.abs(p.px - e.x) < HW + e.w / 2 && p.py >= st && old <= st + 24) {
                            p.py = st; p.vy = -SPRING_V; p.onGround = false; p.riding = null; e.t = 0; p.hero.jump(1.3f);
                            sound(Sfx.SPRING);
                        }
                        break;
                    }
                    case CHECK:
                        if (!e.on && p.px > e.x - 10) {
                            e.on = true; e.t = 0; checkX = e.x; checkY = e.y;
                            pop(e.x, e.y - 200, "存档啦！", Color.rgb(129, 212, 250), 42);
                            sparks(e.x, e.y - 150, 10, Color.rgb(129, 212, 250));
                            sound(Sfx.CHECK);
                        }
                        break;
                    case GOAL:
                        if (p.px > e.x - 14) { e.on = true; e.t = 0; win(p); return; }
                        break;
                }
            }
        }

        private void hurt(P p, float fromX) {
            if (up(mate(p))) {   // 双人：同伴还站着，就不扣心，变成泡泡飘过去
                p.hero.hurt(); shake = 0.2f;
                sound(Sfx.HURT);
                sparks(p.px, p.py - 40, 8, Color.rgb(255, 205, 210));
                bubble(p);
                return;
            }
            lives--; heartPulse = 1; shake = 0.35f;
            p.hero.hurt(); p.hurtT = 0;
            p.invuln = baby ? 2.4f : 1.6f;
            p.vx = (p.px < fromX ? -1 : 1) * 320; p.vy = -600; p.onGround = false; p.riding = null;
            sound(Sfx.HURT);
            if (lives <= 0) { lives = 0; gameOver(); }
        }

        private void fellInPit(P p) {
            sound(Sfx.FALL);
            if (up(mate(p))) { bubble(p); return; }   // 双人：同伴还站着，坐泡泡回来
            if (baby) {   // 宝宝模式：不扣心，从刚才站稳的地方回来
                p.px = p.safeX; p.py = p.safeY;
                pop(p.px, p.py - 120, "没关系～", Color.rgb(255, 205, 210), 46);
            } else {
                lives--; heartPulse = 1;
                if (lives <= 0) { lives = 0; gameOver(); return; }
                p.px = checkX; p.py = checkY;
            }
            p.vx = 0; p.vy = 0; p.onGround = true; p.riding = null; p.respawnT = 0; p.invuln = 1.2f;
            cam = Math.max(0, Math.min(cols * T - W, p.px - W * 0.4f));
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
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float ss = Math.max(w / W, h / H);
            ui.frame(ss, (w - W * ss) / 2, (h - H * ss) / 2, w, h);   // HUD 和卡片不跟着震屏
        }

        private void updateCharacters(float dt) {
            // 小团子：按状态换动作
            for (P p : pl) {
                Critter hero = p.hero;
                if (p.bub) hero.pose = Toon.HAPPY;
                else if (state == WIN) hero.pose = Toon.HAPPY;
                else if (p.hurtT < 0.5f) hero.pose = Toon.HURT;
                else if (!p.onGround) hero.pose = p.vy < 0 ? Toon.JUMP : Toon.FALL;
                else if (Math.abs(p.vx) > 300) hero.pose = Toon.RUN;
                else if (Math.abs(p.vx) > 30) hero.pose = Toon.WALK;
                else hero.pose = Toon.IDLE;
                hero.walkSpeed = Math.max(0.5f, Math.abs(p.vx) / 300f);
                hero.face = p.facing;
                hero.lookFront = state == WIN || p.bub;
                hero.update(dt);
            }
            for (Ent e : ents) {
                if (e.bug == null) continue;
                e.bug.pose = e.dieT >= 0 ? Toon.HURT : Toon.WALK;
                e.bug.face = e.vx < 0 ? -1 : 1;
                if (state != PAUSE && state != OVER) e.bug.update(dt);
            }
            // 卡片吉祥物
            heroMascot.pose = state == OVER ? Toon.SAD : state == WIN ? Toon.HAPPY : state == PAUSE ? Toon.SLEEP : Toon.IDLE;
            heroMascot.lookFront = true;
            bugMascot.pose = state == PAUSE ? Toon.SLEEP : state == WIN ? Toon.HAPPY : Toon.IDLE;
            bugMascot.face = -1;
            hero2Mascot.pose = heroMascot.pose == Toon.SAD ? Toon.IDLE : heroMascot.pose;
            hero2Mascot.lookFront = true;
            heroMascot.update(dt);
            hero2Mascot.update(dt);
            bugMascot.update(dt);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            drawBackground(c, w, h);
            drawTiles(c);
            for (Ent e : ents) drawEnt(c, e);
            if (state != TITLE) { drawHero(c, pl[1]); drawHero(c, pl[0]); }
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
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
            Tune.draw(c, w, h);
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
                        paint.setColor(Toon.OUTLINE);
                        rect.set(WX(x + T / 2 - rw) - 3.5f * s, Y(cy - 23.5f), WX(x + T / 2 + rw) + 3.5f * s, Y(cy + 23.5f));
                        c.drawOval(rect, paint);
                        paint.setColor(Color.rgb(255, 179, 0));
                        rect.set(WX(x + T / 2 - rw), Y(cy - 20), WX(x + T / 2 + rw), Y(cy + 20));
                        c.drawOval(rect, paint);
                        paint.setColor(Color.rgb(255, 224, 102));
                        rect.set(WX(x + T / 2 - rw * 0.65f), Y(cy - 14), WX(x + T / 2 + rw * 0.65f), Y(cy + 14));
                        c.drawOval(rect, paint);
                        if (Math.abs(k) > 0.4f) {
                            paint.setColor(Color.argb(160, 255, 255, 255));
                            c.drawCircle(WX(x + T / 2 - rw * 0.35f), Y(cy - 9), 3.5f * s, paint);
                        }
                    }
                }
            }
        }

        private void drawEnt(Canvas c, Ent e) {
            if (e.x + e.w + 200 < cam || e.x - 200 > cam + W) return;
            switch (e.kind) {
                case ENEMY: drawBug(c, e); break;
                case PLAT_H: case PLAT_V: {   // 白云平台
                    paint.setColor(Toon.OUTLINE);
                    for (int i = 0; i < 4; i++) c.drawCircle(WX(e.x + 22 + i * 45), Y(e.y + 12), 25.5f * s, paint);
                    rect.set(WX(e.x) - 3.5f * s, Y(e.y) - 3.5f * s, WX(e.x + e.w) + 3.5f * s, Y(e.y + e.h) + 3.5f * s);
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                    for (int i = 0; i < 3; i++) c.drawCircle(WX(e.x + 40 + i * 50), Y(e.y + 2), 19.5f * s, paint);
                    paint.setColor(Color.rgb(207, 216, 220));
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
                    paint.setColor(Toon.OUTLINE);
                    rect.set(WX(e.x - 31.5f), Y(top - 3.5f), WX(e.x + 31.5f), Y(top + 15.5f));
                    c.drawRoundRect(rect, 9 * s, 9 * s, paint);
                    paint.setColor(Color.rgb(239, 83, 80));
                    rect.set(WX(e.x - 28), Y(top), WX(e.x + 28), Y(top + 12));
                    c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    rect.set(WX(e.x - 22), Y(top + 2), WX(e.x + 8), Y(top + 5));
                    c.drawRoundRect(rect, 2 * s, 2 * s, paint);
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

        /** 小豆虫：被踩时压扁，再变成星星。原点在脚底中间。 */
        private void drawBug(Canvas c, Ent e) {
            float sx = 1, sy = 1;
            if (e.dieT >= 0) { float p = easeOutCubic(clamp01(e.dieT / 0.2f)); sx = 1 + 0.5f * p; sy = 1 - 0.65f * p; }
            c.save();
            c.scale(sx, sy, WX(e.x), Y(e.y));
            e.bug.draw(c, WX(e.x), Y(e.y), 68 * s);
            c.restore();
        }

        /** 小团子。原点在脚底中间。 */
        private void drawHero(Canvas c, P p) {
            if (!p.active) return;
            if (p.bub) { drawBubble(c, p); return; }
            boolean blink = p.invuln > 0 && ((int) (p.invuln * 12)) % 2 == 0;   // 受伤后闪烁
            if (!blink) {
                float appear = p.respawnT < 0.45f ? easeOutBack(clamp01(p.respawnT / 0.45f)) : 1;
                p.hero.draw(c, WX(p.px), Y(p.py), 82 * s * appear);
            }
            if (two()) ui.label(c, p.id == 0 ? "1P" : "2P", p.px - cam, p.py - 96, 28, PCOL[p.id], Color.WHITE, Paint.Align.CENTER);
        }

        /** 泡泡：半透明大圆 + 高光，小团子缩在里面，泡泡一胀一缩（缓动）。刚冒出来时用 easeOutBack 胀大。 */
        private void drawBubble(Canvas c, P p) {
            float grow = easeOutBack(clamp01(p.bubT / 0.4f));
            float wob = (float) Math.sin(p.bubT * 5) * 0.05f;
            float r = 66 * grow, cx = WX(p.px), cy = Y(p.py - 50);
            c.save();
            c.scale(1 + wob, 1 - wob, cx, cy);
            p.hero.draw(c, cx, cy + 34 * s * grow, 62 * s * grow);
            paint.setColor(Color.argb(70, 179, 229, 252));
            c.drawCircle(cx, cy, r * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawCircle(cx, cy, r * s, paint);
            paint.setColor(PCOL[p.id] & 0x00FFFFFF | 0xB0000000);
            paint.setStrokeWidth(3 * s);
            c.drawCircle(cx, cy, (r - 6) * s, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(210, 255, 255, 255));
            rect.set(cx - r * 0.62f * s, cy - r * 0.7f * s, cx - r * 0.18f * s, cy - r * 0.42f * s);
            c.drawOval(rect, paint);
            c.drawCircle(cx + r * 0.45f * s, cy + r * 0.4f * s, 5 * s * grow, paint);
            c.restore();
            ui.label(c, p.id == 0 ? "1P" : "2P", p.px - cam, p.py - 50 - r - 14, 28, PCOL[p.id], Color.WHITE, Paint.Align.CENTER);
        }

        // ------------------------------------------------------------ HUD 和卡片

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            ui.pill(c, 30, 26, 230, "🚩", "第 " + (level + 1) + " 关", 0xFF7CB342, 0);
            ui.pill(c, 275, 26, 310, "⭐", "得分 " + Math.round(shownScore), 0xFFFF9F43, scorePulse);
            ui.pill(c, 600, 26, 290, "💰", coins + "/" + coinTotal, 0xFFFFB300, coinPulse);
            ui.pill(c, W - 30 - 220, 26, 220, "❤", "命 " + lives, 0xFFFF5C8A, heartPulse);
            // 2P：没加入时一个轻轻跳的「按 A 加入」提示，加入后变成红色 2P 胶囊（宽度固定）
            if (two()) ui.pill(c, W - 30 - 220 - 16 - 250, 26, 250, null, "2P 一起玩", PCOL[1], 0);
            else if (state == PLAY) {
                float jp = joinPulse % 1.6f;
                ui.pill(c, W - 30 - 220 - 16 - 330, 26, 330, null, p1Pad ? "遥控器按 OK 加入" : "手柄按 A 加入", 0xFF7E8CE0, jp < 0.5f ? jp / 0.5f : 0);
            }
            if (baby) ui.pill(c, 30, 104, 290, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c) {
            String title, sub, l1, hint;
            int tc, accent;
            int starsShown = -1;
            float starT = 10;
            if (state == TITLE) {
                title = "跳跳冒险"; tc = 0xFF43A047; accent = 0xFF7CB342;
                sub = "◀  第 " + (level + 1) + " 关 · " + NAMES[level] + "  ▶";
                l1 = "◀ ▶ 跑 · OK 跳（按久一点跳更高）· 踩小豆虫";
                starsShown = starsOf(level);
                hint = "按 OK 键出发";
            } else if (state == PAUSE) {
                title = "暂停"; tc = 0xFF1E88E5; accent = 0xFF42A5F5;
                sub = "第 " + (level + 1) + " 关 · 金币 " + coins + "/" + coinTotal;
                l1 = "◀ 重玩这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == OVER) {
                title = "差一点点！"; tc = 0xFFFF7043; accent = 0xFFFF8A65;
                sub = "第 " + (level + 1) + " 关 · " + NAMES[level];
                l1 = "拿到 " + coins + " 个金币 · 踩了 " + stomps + " 只小豆虫"; hint = "真棒，按 OK 再来一次吧！";
            } else {
                boolean last = level + 1 >= LEVELS;
                title = last ? "全部通关啦！" : two() ? "一起过关啦！" : "过关啦！"; tc = 0xFFFF9800; accent = 0xFFFFB300;
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "金币 " + coins + "/" + coinTotal + " · 踩了 " + stomps + " 只小豆虫";
                starsShown = earnedStars;
                starT = winT - 0.52f;   // 卡片出现后再一颗颗弹出来
                hint = last ? "太厉害了！按 OK 回到开始" : "按 OK 去下一关";
            }
            ui.beginCard(c, Math.max(0, cardT) * 0.4f, 1000, 600, accent);
            if (two()) {
                heroMascot.draw(c, ui.X(330), ui.Y(420), 130 * ui.s);
                hero2Mascot.draw(c, ui.X(440), ui.Y(440), 130 * ui.s);
            } else heroMascot.draw(c, ui.X(380), ui.Y(420), 150 * ui.s);
            bugMascot.draw(c, ui.X(1220), ui.Y(420), 120 * ui.s);
            ui.title(c, title, 800, 272, 76, tc);
            ui.center(c, sub, 800, 338, 40, 0xFFFF9800);
            if (starsShown >= 0) ui.stars(c, 800, 425, starsShown, 3, starT);
            ui.center(c, l1, 800, starsShown >= 0 ? 510 : 440, 30, 0xFF6D5A63);
            ui.button(c, 800, 590, 500, 86, hint, 0xFF4CAF50, 1);
            if (state == TITLE) ui.hints(c, 690, "另一个人进游戏后按 A 加入", "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            else ui.hints(c, 690, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            ui.endCard(c);
        }
    }
}
