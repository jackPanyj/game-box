package com.jack.tvrungun;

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
import java.util.Iterator;
import java.util.Random;

/**
 * 泡泡突击队：横版跑跳射击（原创角色、关卡、音乐）。敌人是小机器人和果冻怪，被泡泡打中就变成星星和小螺丝。
 * 遥控器：◀ ▶ 跑，▲ 跳（按得越久跳得越高），按住 OK 连发泡泡（自动瞄准附近的敌人），▼ 趴下；▼ 再按 ▲ 从木板上跳下去。
 * 手柄：方向键 / 左摇杆跑和瞄准（▲ 朝上，▲ + ◀ ▶ 斜上，空中 ▼ 朝下），A 跳，按住 X（或 Y / R1）连发。
 * 双人：开局用哪个设备，那个就是 1P；另一个（遥控器或手柄）在游戏里按 OK / A 随时加入当 2P。
 * 道具气球：散花泡泡、水柱激光、追踪星星、爱心。4 关，每关最后有一个会出招的大家伙。
 * 宝宝模式（KidCare.baby()）：自动瞄准更准，6 条命 5 颗心，掉坑不扣心，敌人更慢、打得更少，最高分单独记。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 */
public class RunGunActivity extends Activity {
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
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Tune.key(event)) { game.invalidate(); return true; }   // 调参面板打开时按键都给它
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

    // ---- 手柄十字键 / 左摇杆 → 方向键（两个轴分开记，支持斜方向瞄准）----
    private final boolean[] padHeld = new boolean[4];   // 上 右 下 左
    private static final int[] PAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) {
                x = e.getAxisValue(MotionEvent.AXIS_X);
                y = e.getAxisValue(MotionEvent.AXIS_Y);
            }
            boolean[] now = {y < -0.5f, x > 0.5f, y > 0.5f, x < -0.5f};
            for (int i = 0; i < 4; i++) {
                if (now[i] == padHeld[i]) continue;
                padHeld[i] = now[i];
                if (now[i]) game.keyDown(PAD_KEYS[i], 0, true);
                else game.keyUp(PAD_KEYS[i], true);
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, COL = 80, G0 = 820, LV = 70, PIT = 99999;
        private static final float GRAV = 2600, JUMP_V = 1150, MAX_FALL = 1300, RUN = 380, HW = 22;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final int WALKER = 0, GOO = 1, TURRET = 2, FLYER = 3, SHOOTER = 4, CAPSULE = 5;
        private static final int W_BUBBLE = 0, W_SPREAD = 1, W_LASER = 2, W_HOMING = 3;
        private static final int O_ORB = 0, O_LOB = 1, O_WAVE = 2, O_BOMB = 3;
        private static final int A_SPREAD = 0, A_HOP = 1, A_LOB = 2, A_BOMBS = 3, A_RING = 4, A_CHARGE = 5, A_LASER = 6, A_SUMMON = 7, A_AIMED = 8;
        private static final int[][] BOSS_ATK = {
                {A_SPREAD, A_HOP, A_LOB}, {A_HOP, A_LOB, A_SUMMON}, {A_BOMBS, A_AIMED, A_RING}, {A_CHARGE, A_LASER, A_SUMMON, A_SPREAD}};
        private static final String[] STAGE_NAME = {"青草小镇", "果冻沼泽", "夕阳峡谷", "星星基地"};
        private static final String[] BOSS_NAME = {"铁罐大机器人", "果冻大王", "螺旋桨飞艇", "齿轮大城堡"};
        private static final String[] WEAPON_NAME = {"泡泡枪", "散花泡泡", "水柱激光", "追踪星星"};
        private static final String[] WEAPON_BADGE = {"泡", "散", "水", "星"};
        private static final int[] WEAPON_COLOR = {Color.rgb(79, 195, 247), Color.rgb(240, 98, 146), Color.rgb(38, 198, 218), Color.rgb(255, 213, 79)};
        private static final int[] SUIT = {Color.rgb(255, 138, 61), Color.rgb(38, 198, 218)};
        private static final int[] HELM = {Color.rgb(255, 112, 67), Color.rgb(0, 151, 167)};

        // ---- 关卡：每个字符是一列（80 像素）。地形：0 = 坑，1~4 = 地面高度；木板：数字 = 高度；敌人：w 机器人 g 果冻 t 炮台 T 木板上的炮台 r 会射击的机器人 f 三只小飞机 p 武器气球 h 爱心气球
        private static final String[][] TERRAIN = {
                {"1111111111", "1111222211", "1100111111", "1122333221", "1111001111", "1111111222",
                 "2222112211", "1100111111", "1111223322", "1111111001", "1111222211", "1111111111", "11111111111111111111"},
                {"1111111111", "1100112211", "2222002222", "1111333311", "1001111001", "1122222211",
                 "3333110011", "1111222211", "1100111100", "1112333211", "1111001111", "1111111111", "11111111111111111111"},
                {"1111111111", "1122332211", "1100011111", "2223333222", "1111001111", "3333222211",
                 "1111000111", "1122334433", "3322110011", "1111223322", "2211001111", "1111111111", "11111111111111111111"},
                {"1111111111", "1111223322", "2222110022", "1111333333", "3311001133", "1111222211",
                 "1100111100", "1122334433", "3333221111", "1111001111", "2222333322", "1111111111", "11111111111111111111"},
        };
        private static final String[][] PLANKS = {
                {"..........", "..........", "....333...", "..........", "....33....", "..........",
                 "...333....", "..........", "..........", "..33......", "..........", ".........."},
                {"..........", "....33....", "..........", "..........", "..3333....", "..........",
                 "......33..", "..........", "..........", "..........", "...333....", ".........."},
                {"..........", "..........", "...333....", "..........", "..........", "....44....",
                 "....333...", "..........", "..........", "..........", "....33....", ".........."},
                {"..........", "..........", "......33..", "..........", "....33....", "..........",
                 "..33......", "..........", "..........", "....33....", "..........", ".........."},
        };
        private static final String[][] ENEMIES = {
                {"......w...", "..w....w..", ".p...w....", "..t....w..", ".w....f...", "..w..g....",
                 "....T..w..", ".h..w.....", "...t...w.g", "f....w....", "..g..p..w.", "....w....."},
                {"....g.....", "....g.w...", "t......g..", "..w..t...g", "....w....f", "..r....g..",
                 "t.....p..w", "..g..r....", ".f...w...h", "...t...g..", "....T.r...", "..g...w..."},
                {"....w..f..", "..r...t...", "g...T...w.", "..t..r...g", "w....f..r.", "..g.t...w.",
                 ".p.....w..", "..r..t...f", "..t.gr....", "h...w..t..", "..f...r...", "..w...g..."},
                {"...f..w...", "..t...r...", "w...t...f.", "..r..t...w", "g...T...r.", "..w.f..t..",
                 ".p..r.w...", "..t...r..t", ".f..w..h..", "..r...g..f", "t...r..t..", "..w...f..."},
        };
        private static final int[][] SKY = {
                {Color.rgb(110, 199, 255), Color.rgb(214, 241, 255)}, {Color.rgb(120, 104, 196), Color.rgb(188, 232, 214)},
                {Color.rgb(255, 138, 101), Color.rgb(255, 224, 160)}, {Color.rgb(20, 26, 66), Color.rgb(64, 60, 130)}};
        private static final int[] FAR = {Color.rgb(165, 214, 167), Color.rgb(149, 117, 205), Color.rgb(230, 120, 90), Color.rgb(48, 52, 104)};
        private static final int[] MID = {Color.rgb(102, 187, 106), Color.rgb(77, 182, 172), Color.rgb(205, 102, 77), Color.rgb(69, 90, 150)};
        private static final int[] DIRT = {Color.rgb(141, 99, 73), Color.rgb(94, 80, 120), Color.rgb(170, 96, 64), Color.rgb(84, 92, 120)};
        private static final int[] TOP = {Color.rgb(124, 179, 66), Color.rgb(102, 205, 170), Color.rgb(230, 170, 90), Color.rgb(144, 164, 174)};

        static final class Player {
            int id; boolean active, out, pad;
            float x, y, vx, vy, sq, sqV, coyote, buffer, invuln, respawnT, fireCd, runPhase, aimAng, aimShown, shotAng, aimHold, safeX, safeY, dropT, hurtT;
            boolean onGround, crouch, l, r, u, d, jumpHeld, fire;
            int facing = 1, hp, lives, weapon, kills;
        }
        static final class Enemy {
            int type, face = -1, item; boolean active, dead, onGround;
            float x, y, vx, vy, t, cd, tell, hp, ang, flash, sq, sqV, baseY, off, r, cy;
            Critter k;   // 小机器人 / 果冻怪的样子（炮台、飞碟、气球是物体，自己画）
        }
        static final class Shot { boolean on; int kind, owner; float x, y, vx, vy, life, age; Object last; }
        static final class Orb { boolean on; int kind; float x, y, vx, vy, r, life, age; }
        static final class Bit { boolean on; float x, y, vx, vy, life, max, size, rot, vr; int color, shape; }
        static final class Pop { float x, y, age, life, size; String s; int color; }
        static final class Item { float x, y, vy, t; int kind; boolean ground; }
        static final class Plank { float x0, x1, y; }
        static final class Boss {
            int kind, phase, atk = -1, lastAtk = -1, n; boolean alive, angry, ground;
            float x, y, r, hp, maxHp, shownHp, t, wait, fx, fy, tx, ty, mt, md = 1, flash, sq, sqV, homeX, homeY, sub, tell, ax, ay, hopX;
        }

        private final Player[] pl = {new Player(), new Player()};
        private final Ui ui = new Ui();
        private final Toon[] heroes = {new Toon(), new Toon()};
        private final Toon cardHero = new Toon();
        private final Critter cardGoo = Critter.slime();
        private final Paint olp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float cardAge;
        private final ArrayList<Enemy> enemies = new ArrayList<>();
        private final Shot[] shots = new Shot[140];
        private final Orb[] orbs = new Orb[120];
        private final Bit[] bits = new Bit[320];
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Plank> planks = new ArrayList<>();
        private final Boss boss = new Boss();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Path heart = new Path();
        private final float[] starX = new float[60], starY = new float[60];
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, p1Pad, bossLock, finalWin;

        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";
        private int maxHp, startLives;   // 构造时 / 每局开始按调参面板算

        /** 调参面板：家长可调的参数（都在原有数值上乘倍数 / 加减，宝宝模式照样生效）。 */
        private static float tGameSpeed() { return Tune.f("game_speed", "整体速度", 1f, 0.6f, 1.3f, 0.1f); }
        private static float tEnemySpeed() { return Tune.f("enemy_speed", "敌人走路速度", 1f, 0.5f, 1.6f, 0.1f); }
        private static float tFireGap() { return Tune.f("fire_gap", "敌人开火间隔", 1f, 0.5f, 2f, 0.1f); }
        private static float tBossHp() { return Tune.f("boss_hp", "Boss 血量", 1f, 0.5f, 1.5f, 0.1f); }
        private static int tExtraHearts() { return Tune.i("extra_hearts", "多给几颗心", 0, -1, 3); }
        private static int tExtraLives() { return Tune.i("extra_lives", "多给几条命", 0, -2, 5); }
        private static void tuneAll() { tGameSpeed(); tEnemySpeed(); tFireGap(); tBossHp(); tExtraHearts(); tExtraLives(); }

        private int state = TITLE, stage, sel, unlocked, score, best, lostThisStage, starsGot, totalKills, shotSoundSkip;
        private String terrain = "";
        private float cam, time, cardT, shownScore, scorePulse, shake, flash, bannerT = 9, bossBannerT = 9, clearT = -1, overT = -1, menuPulse, titleCam, joinPulse;
        private long lastFrame;
        private Shader skyShader;
        private int shaderKey = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("rungun", Context.MODE_PRIVATE);
            tuneAll();   // 面板一打开就列全
            maxHp = (baby ? 5 : 3) + tExtraHearts(); startLives = (baby ? 6 : 3) + tExtraLives();
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(3, prefs.getInt("unlocked", 0));
            sel = Math.min(unlocked, prefs.getInt("sel", 0));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < shots.length; i++) shots[i] = new Shot();
            for (int i = 0; i < orbs.length; i++) orbs[i] = new Orb();
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            pl[0].id = 0; pl[1].id = 1;
            heart.moveTo(0, 0.85f);
            heart.cubicTo(-1.25f, 0.05f, -0.9f, -0.95f, 0, -0.45f);
            heart.cubicTo(0.9f, -0.95f, 1.25f, 0.05f, 0, 0.85f);
            heart.close();
            Random r = new Random(7);
            for (int i = 0; i < starX.length; i++) { starX[i] = r.nextFloat() * W; starY[i] = r.nextFloat() * 520; }
            for (int i = 0; i < 2; i++) {
                final int id = i;
                Toon k = heroes[i];
                k.shirt = SUIT[i]; k.hat = Toon.HAT_HELMET; k.hatColor = HELM[i];
                k.pants = i == 0 ? 0xFF37474F : 0xFF455A64; k.shoes = Color.WHITE;
                if (i == 1) { k.hair = 0xFF3E2723; k.skin = 0xFFF1C7A5; }
                k.holding = true;
                k.hand = new Toon.Hand() {
                    @Override public void draw(Canvas c, Paint p) { drawGun(c, p, pl[id].weapon); }
                };
                k.rebuild();
            }
            cardHero.shirt = SUIT[0]; cardHero.hat = Toon.HAT_HELMET; cardHero.hatColor = HELM[0];
            cardHero.pants = 0xFF37474F; cardHero.shoes = Color.WHITE; cardHero.rebuild();
            cardGoo.ears = Critter.EAR_NONE; cardGoo.body = 0xFF81C784; cardGoo.belly = 0xFFC8E6C9; cardGoo.rebuild();
            olp.setColor(Toon.OUTLINE);
            olp.setStyle(Paint.Style.FILL_AND_STROKE);
            olp.setStrokeWidth(7);
            olp.setStrokeJoin(Paint.Join.ROUND);
            olp.setStrokeCap(Paint.Cap.ROUND);
            loadStage(sel);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 关卡

        private void loadStage(int st) {
            stage = st;
            StringBuilder sb = new StringBuilder();
            for (String g : TERRAIN[st]) sb.append(g);
            terrain = sb.toString();
            planks.clear();
            StringBuilder pk = new StringBuilder();
            for (String g : PLANKS[st]) pk.append(g);
            for (int i = 0; i < pk.length(); ) {
                char ch = pk.charAt(i);
                if (ch < '1' || ch > '9') { i++; continue; }
                int j = i;
                while (j < pk.length() && pk.charAt(j) == ch) j++;
                Plank p = new Plank(); p.x0 = i * COL + 6; p.x1 = j * COL - 6; p.y = G0 - (ch - '0') * LV;
                planks.add(p);
                i = j;
            }
            enemies.clear();
            StringBuilder en = new StringBuilder();
            for (String g : ENEMIES[st]) en.append(g);
            int capsule = st;
            for (int i = 0; i < en.length(); i++) {
                char ch = en.charAt(i);
                float x = i * COL + COL / 2;
                switch (ch) {
                    case 'w': addEnemy(WALKER, x, groundTop(i), 0); break;
                    case 'g': addEnemy(GOO, x, groundTop(i), 0); break;
                    case 'r': addEnemy(SHOOTER, x, groundTop(i), 0); break;
                    case 't': addEnemy(TURRET, x, groundTop(i), 0); break;
                    case 'T': addEnemy(TURRET, x, plankAt(x, groundTop(i)), 0); break;
                    case 'f':
                        for (int k = 0; k < 3; k++) { Enemy e = addEnemy(FLYER, x, 0, k * 150); e.baseY = 230 + k * 80; }
                        break;
                    case 'p': { Enemy e = addEnemy(CAPSULE, x, 0, 0); e.item = 1 + (capsule++ % 3); break; }
                    case 'h': { Enemy e = addEnemy(CAPSULE, x, 0, 0); e.item = 0; break; }
                }
            }
        }

        private Enemy addEnemy(int type, float x, float y, float off) {
            Enemy e = new Enemy();
            e.type = type; e.x = x; e.y = y; e.off = off; e.face = -1;
            e.hp = type == TURRET ? 5 : type == SHOOTER ? 3 : type == FLYER || type == CAPSULE ? 1 : 2;
            if (baby && type != CAPSULE) e.hp = Math.max(1, e.hp - 1);
            e.r = type == TURRET ? 44 : type == FLYER ? 34 : type == CAPSULE ? 38 : type == GOO ? 38 : 42;
            e.cy = type == GOO ? 34 : type == FLYER || type == CAPSULE ? 0 : type == TURRET ? 40 : 46;
            e.cd = 1 + random.nextFloat() * 1.5f;
            e.ang = (float) Math.PI;
            if (type == WALKER || type == SHOOTER) {
                Critter k = Critter.monster();
                k.ears = Critter.EAR_ANTENNA;
                if (type == WALKER) { k.body = 0xFF90A4AE; k.belly = 0xFFCFD8DC; k.accent = 0xFFFFD54F; }
                else { k.body = 0xFFFFA726; k.belly = 0xFFFFE0B2; k.accent = 0xFFFF5252; }
                k.face = -1;
                k.rebuild();
                e.k = k;
            } else if (type == GOO) {
                Critter k = Critter.slime();
                k.ears = Critter.EAR_NONE;
                if (stage == 1) { k.body = 0xFFBA68C8; k.belly = 0xFFE1BEE7; } else { k.body = 0xFF81C784; k.belly = 0xFFC8E6C9; }
                k.face = -1;
                k.rebuild();
                e.k = k;
            }
            enemies.add(e);
            return e;
        }

        private float groundTop(int col) {
            if (terrain.isEmpty()) return G0;
            col = Math.max(0, Math.min(terrain.length() - 1, col));
            char ch = terrain.charAt(col);
            return ch == '0' ? PIT : G0 - (ch - '1') * LV;
        }

        private float groundAt(float x) { return groundTop((int) Math.floor(x / COL)); }

        private float plankAt(float x, float fallback) {
            for (Plank p : planks) if (x >= p.x0 && x <= p.x1) return p.y;
            return fallback;
        }

        private float arenaStart() { return (terrain.length() - 20) * COL; }

        /** 从 x 往右找第一块能站的地面，返回那一列的中间。 */
        private float safeGroundX(float x) {
            int c = (int) Math.floor(x / COL);
            for (int i = 0; i < 30; i++) if (groundTop(c + i) < PIT) return (c + i) * COL + COL / 2;
            return x;
        }

        // ------------------------------------------------------------ 流程

        private void newGame(boolean pad) {
            tuneAll();
            maxHp = (baby ? 5 : 3) + tExtraHearts(); startLives = (baby ? 6 : 3) + tExtraLives();
            p1Pad = pad;
            score = 0; shownScore = 0; totalKills = 0; newRecord = false; finalWin = false;
            for (Player p : pl) { p.active = false; p.out = false; p.lives = startLives; p.weapon = W_BUBBLE; p.kills = 0; }
            pl[0].active = true; pl[0].pad = pad;
            startStage(sel);
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void startStage(int st) {
            loadStage(st);
            cam = 0; bossLock = false; boss.alive = false; clearT = -1; overT = -1; lostThisStage = 0;
            for (Shot s : shots) s.on = false;
            for (Orb o : orbs) o.on = false;
            for (Bit b : bits) b.on = false;
            pops.clear(); items.clear();
            for (Player p : pl) {
                if (!p.active) continue;
                if (p.out) { p.out = false; p.lives = 1; }   // 新的一关，没命的小伙伴也回来
                resetPlayer(p, 160 + p.id * 90, G0);
                p.hp = maxHp;
            }
            bannerT = 0; bossBannerT = 9;
            state = PLAY;
            lastFrame = 0;
        }

        private void resetPlayer(Player p, float x, float y) {
            p.x = x; p.y = y; p.vx = 0; p.vy = 0; p.onGround = false; p.facing = 1; p.crouch = false;
            p.respawnT = 0; p.invuln = baby ? 2.5f : 1.8f; p.safeX = x; p.safeY = groundAt(x);
            p.aimAng = 0; p.aimShown = 0; p.sq = 0; p.sqV = 0; p.fireCd = 0.2f;
        }

        private void join(boolean pad) {
            Player p = pl[1];
            p.active = true; p.pad = pad; p.out = false; p.lives = startLives; p.hp = maxHp; p.weapon = W_BUBBLE; p.kills = 0;
            Player a = pl[0];
            float x = safeGroundX(Math.max(cam + 120, Math.min(cam + W - 200, a.x - 70)));
            resetPlayer(p, x, -60);
            p.l = p.r = p.u = p.d = p.fire = p.jumpHeld = false;
            pop(x, 300, "2P 来啦！", SUIT[1], 56);
            sound(Sfx.JOIN);
        }

        private void stageClear() {
            state = CLEAR; cardT = -0.2f;
            starsGot = lostThisStage == 0 ? 3 : lostThisStage == 1 ? 2 : 1;
            String sk = "stars" + stage + (baby ? "_baby" : "");
            if (starsGot > prefs.getInt(sk, 0)) prefs.edit().putInt(sk, starsGot).apply();
            finalWin = stage == 3;
            if (!finalWin && stage + 1 > unlocked) { unlocked = stage + 1; prefs.edit().putInt("unlocked", unlocked).apply(); }
            if (!finalWin) { sel = stage + 1; prefs.edit().putInt("sel", sel).apply(); }
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
            for (int i = 0; i < 40; i++) {   // 彩纸
                Bit b = bit(); if (b == null) break;
                b.x = cam + random.nextFloat() * W; b.y = -20 - random.nextFloat() * 200; b.vx = (random.nextFloat() - 0.5f) * 120; b.vy = 100 + random.nextFloat() * 200;
                b.max = b.life = 2.5f; b.size = 9; b.color = Color.HSVToColor(new float[]{random.nextFloat() * 360, 0.6f, 1}); b.shape = 3; b.vr = 300;
            }
        }

        private void gameOver() {
            state = OVER; cardT = -0.2f;
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        private void saveBest() {
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            releaseAll();
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void releaseAll() { for (Player p : pl) { p.l = p.r = p.u = p.d = p.fire = p.jumpHeld = false; } }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; releaseAll();
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER || state == CLEAR) { state = TITLE; cardT = 0; loadStage(sel); sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_BUTTON_X
                    || k == KeyEvent.KEYCODE_BUTTON_Y || k == KeyEvent.KEYCODE_BUTTON_R1;
        }

        private static boolean padFire(int k) {
            return k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y || k == KeyEvent.KEYCODE_BUTTON_R1
                    || k == KeyEvent.KEYCODE_BUTTON_L1 || k == KeyEvent.KEYCODE_BUTTON_R2 || k == KeyEvent.KEYCODE_DPAD_CENTER;
        }

        private static boolean remoteFire(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_X;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PLAY) {
                int pi = pad == p1Pad ? 0 : 1;
                Player p = pl[pi];
                boolean jump, fire;
                if (pad) { jump = k == KeyEvent.KEYCODE_BUTTON_A; fire = padFire(k); }
                else { jump = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_BUTTON_A; fire = remoteFire(k); }
                boolean dir = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
                if (!jump && !fire && !dir) return false;
                if (!p.active) {
                    if (pi == 1 && (jump || fire) && repeat == 0) join(pad);
                    return true;
                }
                if (jump) {
                    if (repeat == 0) { p.buffer = 0.13f; p.jumpHeld = true; }
                    return true;
                }
                if (fire) { p.fire = true; return true; }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: p.l = true; break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: p.r = true; break;
                    case KeyEvent.KEYCODE_DPAD_UP: p.u = true; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: p.d = true; break;
                }
                return true;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) newGame(pad);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.3f) {
                    if (finalWin) { state = TITLE; cardT = 0; sel = 0; loadStage(0); sound(Sfx.CLICK); }
                    else {
                        startStage(stage + 1); sound(Sfx.START);
                        if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
                    }
                } else if (state == OVER && cardT > 0.3f) {
                    sel = stage; newGame(pad);
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        int ns = Math.max(0, Math.min(unlocked, sel + d));
                        if (ns != sel) { sel = ns; prefs.edit().putInt("sel", sel).apply(); loadStage(sel); titleCam = 0; menuPulse = 1; sound(Sfx.CLICK); }
                    } else if (state == PAUSE && d < 0) {
                        boolean pad1 = p1Pad;
                        int keepScore = score;
                        startStage(stage); score = keepScore; p1Pad = pad1;
                        if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
                    }
                    return true;
                }
            }
            return false;
        }

        boolean keyUp(int k, boolean pad) {
            int pi = pad == p1Pad ? 0 : 1;
            Player p = pl[pi];
            boolean jump = pad ? k == KeyEvent.KEYCODE_BUTTON_A : (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_BUTTON_A);
            boolean fire = pad ? padFire(k) : remoteFire(k);
            if (jump) { p.jumpHeld = false; return true; }
            if (fire) { p.fire = false; return true; }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: p.l = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: p.r = false; return true;
                case KeyEvent.KEYCODE_DPAD_UP: p.u = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: p.d = false; return true;
            }
            return false;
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
            dt *= tGameSpeed();
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时暂停
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            menuPulse = Math.max(0, menuPulse - dt * 4);
            shake = Math.max(0, shake - dt);
            flash = Math.max(0, flash - dt * 3);
            joinPulse += dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            if (cardT <= 0) cardAge = 0; else cardAge += dt;
            heroes[0].update(dt); heroes[1].update(dt);
            cardGoo.pose = state == CLEAR ? Toon.SAD : state == OVER ? Toon.HAPPY : state == PAUSE ? Toon.SLEEP : Toon.IDLE;
            cardGoo.update(dt); cardHero.update(dt);
            for (int i = 0; i < enemies.size(); i++) {
                Enemy e = enemies.get(i);
                if (e.k == null || !e.active || e.dead) continue;
                e.k.face = e.face;
                if (e.flash > 0.4f) e.k.pose = Toon.HURT;
                else if (e.tell > 0) e.k.pose = Toon.JUMP;
                else if (!e.onGround && e.type == GOO && Math.abs(e.vy) > 30) e.k.pose = e.vy < 0 ? Toon.JUMP : Toon.FALL;
                else e.k.pose = e.type == GOO ? Toon.IDLE : Toon.WALK;
                e.k.update(dt);
            }
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt; if (b.life <= 0) { b.on = false; continue; }
                b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                if (b.shape == 3) { b.vx *= 1 - dt; } else { b.vy += 900 * dt; b.vx *= 1 - dt * 1.5f; }
            }
            if (state == TITLE) { titleCam += dt * 70; return; }
            if (state != PLAY) return;

            bannerT += dt; bossBannerT += dt;
            for (Player p : pl) if (p.active) updatePlayer(p, dt);
            updateCamera(dt);
            updateEnemies(dt);
            if (boss.alive) updateBoss(dt);
            updateShots(dt);
            updateOrbs(dt);
            updateItems(dt);

            boolean anyAlive = false;
            for (Player p : pl) if (p.active && !p.out) anyAlive = true;
            if (!anyAlive) {
                if (overT < 0) overT = 0;
                overT += dt;
                if (overT > 1.3f) gameOver();
            }
            if (clearT >= 0) { clearT += dt; if (clearT > 1.6f) stageClear(); }
        }

        // ------------------------------------------------------------ 玩家

        private void updatePlayer(Player p, float dt) {
            if (p.out) return;
            p.hurtT = Math.max(0, p.hurtT - dt);
            if (p.respawnT > 0) {
                p.respawnT -= dt;
                if (p.respawnT <= 0) {
                    float x = safeGroundX(cam + 260 + p.id * 80);
                    Player o = pl[1 - p.id];
                    if (o.active && !o.out && o.respawnT <= 0 && o.onGround) x = Math.max(cam + 80, Math.min(cam + W - 120, o.x - 60));
                    x = safeGroundX(x);
                    resetPlayer(p, x, -80);
                    p.hp = maxHp; p.invuln = baby ? 3 : 2.4f;
                }
                return;
            }
            p.invuln = Math.max(0, p.invuln - dt);
            p.fireCd -= dt;
            p.dropT = Math.max(0, p.dropT - dt);
            boolean remote = !p.pad;
            int dir = (p.r ? 1 : 0) - (p.l ? 1 : 0);
            // 手柄只按 ▲ 时原地朝上瞄准；趴下时不跑
            boolean aimUpOnly = !remote && p.u && dir == 0 && p.onGround;
            p.crouch = p.d && p.onGround && !p.u;
            float target = (p.crouch || aimUpOnly) ? 0 : dir * RUN;
            if (p.hurtT > 0.15f) target = p.vx;   // 被撞到的一小下，不受控制
            float acc = p.onGround ? (dir != 0 ? 2600 : 3200) : 1700;   // 速度缓动：按住加速，松开滑一小段
            if (p.vx < target) p.vx = Math.min(target, p.vx + acc * dt); else p.vx = Math.max(target, p.vx - acc * dt);
            if (dir != 0) p.facing = dir;
            // 瞄准方向
            float aim = 0;
            if (!remote) {
                if (p.u && dir != 0) aim = -45;
                else if (p.u) aim = -90;
                else if (p.d && !p.onGround) aim = 90;
            }
            p.aimAng = aim;
            p.aimHold -= dt;
            float show = p.aimHold > 0 ? p.shotAng : aim;   // 自动瞄准时枪口转到真正射出的方向
            p.aimShown += (show - p.aimShown) * Math.min(1, dt * 18);   // 枪口转向带缓动

            // 跳
            p.buffer -= dt;
            p.coyote = p.onGround ? 0.1f : p.coyote - dt;
            if (p.buffer > 0 && p.coyote > 0) {
                boolean onPlank = p.onGround && p.y < groundAt(p.x) - 4;
                if (p.d && onPlank) { p.dropT = 0.25f; p.onGround = false; p.y += 2; }   // ▼ + 跳：从木板跳下去
                else { p.vy = -JUMP_V; p.sqV -= 2.2f; heroes[p.id].jump(1); sound(Sfx.JUMP); }
                p.onGround = false; p.coyote = 0; p.buffer = 0;
            }
            float gmul = 1;
            if (p.vy < 0 && !p.jumpHeld) gmul = 2.4f;          // 早松手：跳得矮
            else if (Math.abs(p.vy) < 140 && p.jumpHeld) gmul = 0.65f;
            p.vy = Math.min(MAX_FALL, p.vy + GRAV * gmul * dt);

            // 水平移动和墙
            float nx = p.x + p.vx * dt;
            float minX = cam + 30, maxX = cam + W - 30;
            if (nx < minX) { nx = minX; p.vx = Math.max(0, p.vx); }
            if (nx > maxX) { nx = maxX; p.vx = Math.min(0, p.vx); }
            if (p.vx != 0) {
                int sgn = p.vx > 0 ? 1 : -1;
                int col = (int) Math.floor((nx + sgn * HW) / COL);
                float top = groundTop(col);
                if (top < p.y - 6) { nx = sgn > 0 ? col * COL - HW - 0.01f : (col + 1) * COL + HW + 0.01f; p.vx = 0; }
            }
            p.x = nx;

            // 竖直移动、落地
            float prev = p.y;
            p.y += p.vy * dt;
            boolean was = p.onGround;
            float impact = p.vy;
            p.onGround = false;
            if (p.vy >= 0) {
                float land = PIT;
                float g1 = groundTop((int) Math.floor((p.x - HW + 4) / COL)), g2 = groundTop((int) Math.floor((p.x + HW - 4) / COL));
                float g = Math.min(g1, g2);
                if (g < PIT && prev <= g + 2 && p.y >= g) land = g;
                boolean ground = land < PIT;
                if (p.dropT <= 0) for (Plank k : planks) {
                    if (p.x + HW - 6 < k.x0 || p.x - HW + 6 > k.x1) continue;
                    if (prev <= k.y + 2 && p.y >= k.y && k.y < land) { land = k.y; ground = false; }
                }
                if (land < PIT) {
                    p.y = land; p.vy = 0; p.onGround = true;
                    if (ground) { p.safeX = p.x; p.safeY = land; }
                    if (!was && impact > 500) { p.sqV += Math.min(3f, impact / 400f); heroes[p.id].land(Math.min(1.2f, impact / 1000f)); }
                }
            }
            // 挤压回弹（弹簧）
            p.sqV += (-p.sq * 180 - p.sqV * 14) * dt;
            p.sq += p.sqV * dt;
            if (p.onGround) p.runPhase += Math.abs(p.vx) * dt / 22;

            // 掉坑
            if (p.y > H + 160) {
                if (!baby) p.hp--;
                p.hurtT = 0;
                if (p.hp <= 0) { killPlayer(p); return; }
                float sx = p.safeX < cam + 40 ? safeGroundX(cam + 260) : p.safeX;
                p.x = sx; p.y = -60; p.vx = 0; p.vy = 0; p.invuln = 1.6f;
                pop(sx, 300, baby ? "没关系！" : "小心坑！", Color.WHITE, 44);
                sound(Sfx.HURT);
                return;
            }

            // 开火
            if (p.fire && p.fireCd <= 0) fire(p);
        }

        private void fire(Player p) {
            float ang;
            float mx = p.x + p.facing * 30, my = p.y - (p.crouch ? 40 : 66);
            if (!p.pad || baby) {
                float base = p.pad ? (p.facing > 0 ? p.aimAng : 180 - p.aimAng) : (p.facing > 0 ? 0 : 180);
                ang = autoAim(mx, my, base, p.pad ? 30 : (baby ? 80 : 50));
            } else ang = p.facing > 0 ? p.aimAng : 180 - p.aimAng;
            // 枪口位置跟着瞄准方向转
            double rad = Math.toRadians(ang);
            mx = p.x + (float) Math.cos(rad) * 46;
            my = p.y - (p.crouch ? 40 : 64) + (float) Math.sin(rad) * 40;
            int w = p.weapon;
            switch (w) {
                case W_SPREAD:
                    for (int i = -2; i <= 2; i++) shot(p, W_SPREAD, mx, my, ang + i * 13, 820);
                    p.fireCd = 0.3f; break;
                case W_LASER:
                    shot(p, W_LASER, mx, my, ang, 1500); p.fireCd = 0.085f; break;
                case W_HOMING:
                    shot(p, W_HOMING, mx, my, ang + (random.nextFloat() - 0.5f) * 20, 620); p.fireCd = 0.2f; break;
                default:
                    shot(p, W_BUBBLE, mx, my, ang, 950); p.fireCd = baby ? 0.14f : 0.16f;
            }
            // 枪口转到实际射出的方向（自动瞄准时也看得到）
            float showAng = p.facing > 0 ? ang : 180 - ang;
            while (showAng > 180) showAng -= 360;
            while (showAng < -180) showAng += 360;
            p.shotAng = showAng; p.aimHold = 0.3f;
            if (++shotSoundSkip % (w == W_LASER ? 3 : 1) == 0) sound(w == W_SPREAD ? Sfx.SPREAD : w == W_LASER ? Sfx.LASER : w == W_HOMING ? Sfx.HOMING : Sfx.SHOT);
        }

        /** 在 base 方向左右 cone 度以内找最近的敌人，返回朝它的角度；找不到就返回 base。 */
        private float autoAim(float mx, float my, float base, float cone) {
            float bestD = 1100, bestA = base;
            for (Enemy e : enemies) {
                if (!e.active || e.dead) continue;
                float ex = e.x, ey = e.y - e.cy;
                if (ex < cam - 20 || ex > cam + W + 20) continue;
                float d = (float) Math.hypot(ex - mx, ey - my);
                if (d >= bestD) continue;
                float a = (float) Math.toDegrees(Math.atan2(ey - my, ex - mx));
                if (Math.abs(angDiff(a, base)) > cone) continue;
                bestD = d; bestA = a;
            }
            if (boss.alive && boss.phase >= 1 && boss.phase <= 4) {
                float d = (float) Math.hypot(boss.x - mx, boss.y - my);
                float a = (float) Math.toDegrees(Math.atan2(boss.y - my, boss.x - mx));
                if (d < bestD + 300 && Math.abs(angDiff(a, base)) <= cone) bestA = a;
            }
            return bestA;
        }

        private static float angDiff(float a, float b) {
            float d = a - b;
            while (d > 180) d -= 360;
            while (d < -180) d += 360;
            return d;
        }

        private void shot(Player p, int kind, float x, float y, float angDeg, float speed) {
            for (Shot s : shots) {
                if (s.on) continue;
                double r = Math.toRadians(angDeg);
                s.on = true; s.kind = kind; s.owner = p.id; s.x = x; s.y = y;
                s.vx = (float) Math.cos(r) * speed; s.vy = (float) Math.sin(r) * speed;
                s.life = kind == W_HOMING ? 1.8f : 1.1f; s.age = 0; s.last = null;
                return;
            }
        }

        private void hurtPlayer(Player p, float fromX) {
            if (p.invuln > 0 || p.respawnT > 0 || p.out) return;
            p.hp--;
            p.invuln = baby ? 2.2f : 1.6f;
            p.hurtT = 0.35f;
            heroes[p.id].hurt();
            p.vx = (p.x < fromX ? -1 : 1) * 260; p.vy = -420; p.onGround = false;
            p.sqV += 2;
            shake = Math.max(shake, 0.18f);
            sound(Sfx.HURT);
            if (p.hp <= 0) killPlayer(p);
            else sparks(p.x, p.y - 60, 8, Color.WHITE, 1);
        }

        private void killPlayer(Player p) {
            p.lives--; lostThisStage++;
            sparks(p.x, Math.min(p.y, H) - 60, 22, SUIT[p.id], 1);
            sparks(p.x, Math.min(p.y, H) - 60, 10, Color.rgb(255, 235, 59), 1);
            pop(p.x, Math.min(p.y, H - 60) - 120, p.lives > 0 ? "加油！" : "休息一下～", Color.WHITE, 50);
            if (!baby) p.weapon = W_BUBBLE;
            p.fire = false;
            if (p.lives > 0) p.respawnT = 1.4f;
            else { p.out = true; p.respawnT = 0; }
            sound(Sfx.HURT);
        }

        private boolean present(Player p) { return p.active && !p.out && p.respawnT <= 0; }

        private Player nearest(float x, float y) {
            Player best = null; float bd = Float.MAX_VALUE;
            for (Player p : pl) {
                if (!present(p)) continue;
                float d = Math.abs(p.x - x) + Math.abs(p.y - y) * 0.5f;
                if (d < bd) { bd = d; best = p; }
            }
            return best;
        }

        private boolean touches(Player p, float cx, float cy, float r) {
            float top = p.y - (p.crouch ? 60 : 108);
            float nx = Math.max(p.x - HW, Math.min(cx, p.x + HW)), ny = Math.max(top, Math.min(cy, p.y));
            float dx = cx - nx, dy = cy - ny;
            return dx * dx + dy * dy < r * r;
        }

        // ------------------------------------------------------------ 镜头

        private void updateCamera(float dt) {
            float maxX = -1, minX = Float.MAX_VALUE;
            for (Player p : pl) {
                if (!present(p)) continue;
                maxX = Math.max(maxX, p.x); minX = Math.min(minX, p.x);
            }
            if (maxX < 0) return;
            float limit = arenaStart();
            float target = Math.min(maxX - 620, minX - 60);
            target = Math.min(target, limit);
            if (target > cam) cam += (target - cam) * Math.min(1, dt * 5);   // 只往前走，缓缓跟上
            if (!bossLock && cam >= limit - 1) {
                cam = limit; bossLock = true;
                spawnBoss();
            }
        }

        // ------------------------------------------------------------ 敌人

        private float eSpeed() { return (baby ? 0.6f : 1f) * tEnemySpeed(); }

        private void updateEnemies(float dt) {
            for (int i = 0; i < enemies.size(); i++) {
                Enemy e = enemies.get(i);
                if (e.dead) continue;
                if (!e.active) {
                    if (e.x - e.off < cam + W + 40) {
                        e.active = true;
                        if (e.type == FLYER || e.type == CAPSULE) { e.x = cam + W + 60 + e.off; e.y = e.type == CAPSULE ? 280 : e.baseY; if (e.type == CAPSULE) e.baseY = 280; }
                    } else continue;
                }
                e.t += dt;
                e.flash = Math.max(0, e.flash - dt * 5);
                e.sqV += (-e.sq * 200 - e.sqV * 13) * dt;
                e.sq += e.sqV * dt;
                Player tgt = nearest(e.x, e.y);
                switch (e.type) {
                    case WALKER: case SHOOTER: {
                        if (e.type == SHOOTER && e.tell > 0) {
                            e.tell -= dt;
                            if (e.tell <= 0) {
                                float dir = tgt != null ? (tgt.x < e.x ? -1 : 1) : e.face;
                                e.face = (int) dir;
                                orb(O_ORB, e.x + dir * 40, e.y - 56, dir * 260 * (baby ? 0.65f : 1), 0, 13);
                                sound(Sfx.ESHOT);
                                e.cd = (2.4f + random.nextFloat()) * (baby ? 1.8f : 1) * tFireGap();
                            }
                            break;
                        }
                        float sp = (e.type == SHOOTER ? 60 : 90) * eSpeed();
                        float nx = e.x + e.face * sp * dt;
                        float front = groundAt(nx + e.face * 26);
                        if (Math.abs(front - e.y) > 4 || nx < cam - 100) e.face = -e.face;
                        else e.x = nx;
                        if (e.type == SHOOTER && onScreen(e.x)) {
                            e.cd -= dt;
                            if (e.cd <= 0 && tgt != null) { e.tell = baby ? 0.9f : 0.6f; }
                        }
                        break;
                    }
                    case GOO: {
                        if (e.onGround || e.vy == 0) {
                            e.cd -= dt;
                            if (e.cd <= 0 && onScreen(e.x)) {
                                float dir = tgt != null ? (tgt.x < e.x ? -1 : 1) : -1;
                                e.face = (int) dir;
                                e.vx = dir * 150 * eSpeed();
                                float land = groundAt(e.x + e.vx * 0.55f);
                                if (land >= PIT || land < e.y - 40) e.vx = 0;
                                e.vy = -620; e.onGround = false; e.sqV -= 2.5f; if (e.k != null) e.k.jump(1);
                                e.cd = (1.1f + random.nextFloat() * 0.6f) / eSpeed();
                            }
                        }
                        if (!e.onGround) {
                            e.vy += GRAV * 0.8f * dt;
                            float nx = e.x + e.vx * dt;
                            if (groundAt(nx + (e.vx > 0 ? 30 : -30)) < e.y - 6) e.vx = 0; else e.x = nx;
                            float prev = e.y;
                            e.y += e.vy * dt;
                            float g = groundAt(e.x);
                            if (e.vy > 0 && g < PIT && prev <= g + 2 && e.y >= g) { e.y = g; e.vy = 0; e.vx = 0; e.onGround = true; e.sqV += 3; if (e.k != null) e.k.land(1); }
                            if (e.y > H + 100) e.dead = true;
                        }
                        break;
                    }
                    case TURRET: {
                        if (tgt != null) {
                            float a = (float) Math.atan2(tgt.y - 60 - (e.y - 52), tgt.x - e.x);
                            if (a > 0.2f && a < Math.PI - 0.2f) a = a > Math.PI / 2 ? (float) Math.PI - 0.2f : 0.2f;   // 炮管只朝上半边
                            float da = a - e.ang;
                            while (da > Math.PI) da -= 2 * Math.PI;
                            while (da < -Math.PI) da += 2 * Math.PI;
                            e.ang += da * Math.min(1, dt * 4);   // 炮管缓缓转过去
                        }
                        if (e.tell > 0) {
                            e.tell -= dt;
                            if (e.tell <= 0) {
                                float sp = 280 * (baby ? 0.62f : 1);
                                orb(O_ORB, e.x + (float) Math.cos(e.ang) * 50, e.y - 52 + (float) Math.sin(e.ang) * 50,
                                        (float) Math.cos(e.ang) * sp, (float) Math.sin(e.ang) * sp, 13);
                                e.sqV += 2;
                                sound(Sfx.ESHOT);
                            }
                        } else if (onScreen(e.x) && tgt != null) {
                            e.cd -= dt;
                            if (e.cd <= 0) { e.tell = baby ? 0.8f : 0.5f; e.cd = (2.0f + random.nextFloat() * 0.8f) * (baby ? 2f : 1) * (stage == 0 ? 1.2f : 1) * tFireGap(); }
                        }
                        break;
                    }
                    case FLYER: {
                        e.x -= 190 * eSpeed() * dt;
                        e.y = e.baseY + (float) Math.sin(e.t * 3 + e.off) * 55;
                        if (stage >= 2 && onScreen(e.x)) {
                            e.cd -= dt;
                            if (e.cd <= 0) { orb(O_ORB, e.x, e.y + 20, 0, 220 * (baby ? 0.6f : 1), 11); e.cd = (2.5f + random.nextFloat() * 2) * (baby ? 2 : 1) * tFireGap(); }
                        }
                        if (e.x < cam - 120) e.dead = true;
                        break;
                    }
                    case CAPSULE: {
                        e.x -= 110 * dt;
                        e.y = e.baseY + (float) Math.sin(e.t * 2.2f) * 50;
                        if (e.x < cam - 120) e.dead = true;
                        break;
                    }
                }
                if (e.x < cam - 260 && e.type != CAPSULE) e.dead = true;
                // 碰到玩家
                if (!e.dead && e.type != CAPSULE) {
                    for (Player p : pl) if (present(p) && touches(p, e.x, e.y - e.cy, e.r * 0.8f)) hurtPlayer(p, e.x);
                }
            }
        }

        private boolean onScreen(float x) { return x > cam + 60 && x < cam + W - 40; }

        private void hitEnemy(Enemy e, float dmg, int owner) {
            e.hp -= dmg;
            e.flash = 1;
            e.sqV += 2.2f;
            if (e.k != null) e.k.hurt();
            if (e.hp > 0) { sound(Sfx.HIT); return; }
            e.dead = true;
            int pts = e.type == TURRET ? 200 : e.type == SHOOTER ? 150 : e.type == GOO ? 120 : e.type == FLYER ? 80 : e.type == CAPSULE ? 50 : 100;
            addScore(pts);
            float cy = e.y - e.cy;
            sparks(e.x, cy, 10, Color.rgb(255, 235, 59), 1);
            sparks(e.x, cy, 6, Color.rgb(176, 190, 197), 2);
            pop(e.x, cy - 40, "+" + pts, Color.rgb(178, 255, 89), 44);
            sound(Sfx.POP);
            if (e.type == CAPSULE) { dropItem(e.x, cy, e.item); return; }
            pl[owner].kills++; totalKills++;
            // 有人只剩一颗心时偶尔掉爱心
            boolean low = false;
            for (Player p : pl) if (present(p) && p.hp <= 1) low = true;
            if (random.nextFloat() < (low ? (baby ? 0.25f : 0.1f) : (baby ? 0.06f : 0.02f))) dropItem(e.x, cy, 0);
        }

        private void dropItem(float x, float y, int kind) {
            Item it = new Item(); it.x = x; it.y = y; it.vy = -500; it.kind = kind; items.add(it);
        }

        private void addScore(int pts) { score += pts; scorePulse = 1; }

        // ------------------------------------------------------------ 子弹

        private void updateShots(float dt) {
            for (Shot s : shots) {
                if (!s.on) continue;
                s.age += dt; s.life -= dt;
                if (s.kind == W_HOMING) {   // 追踪星星：慢慢转向最近的敌人
                    float tx = 0, ty = 0, bd = 900; boolean has = false;
                    for (Enemy e : enemies) {
                        if (!e.active || e.dead) continue;
                        float d = Math.abs(e.x - s.x) + Math.abs(e.y - e.cy - s.y);
                        if (d < bd) { bd = d; tx = e.x; ty = e.y - e.cy; has = true; }
                    }
                    if (boss.alive && boss.phase >= 1 && boss.phase <= 4) {
                        float d = Math.abs(boss.x - s.x) + Math.abs(boss.y - s.y);
                        if (d < bd) { tx = boss.x; ty = boss.y; has = true; }
                    }
                    if (has && s.age > 0.08f) {
                        float want = (float) Math.atan2(ty - s.y, tx - s.x), cur = (float) Math.atan2(s.vy, s.vx);
                        float da = want - cur;
                        while (da > Math.PI) da -= 2 * Math.PI;
                        while (da < -Math.PI) da += 2 * Math.PI;
                        cur += Math.max(-6 * dt, Math.min(6 * dt, da));
                        float sp = (float) Math.hypot(s.vx, s.vy);
                        s.vx = (float) Math.cos(cur) * sp; s.vy = (float) Math.sin(cur) * sp;
                    }
                }
                s.x += s.vx * dt; s.y += s.vy * dt;
                if (s.life <= 0 || s.x < cam - 60 || s.x > cam + W + 60 || s.y < -80 || s.y > H + 40) { s.on = false; continue; }
                // 撞到地形就破掉
                float g = groundAt(s.x);
                if (s.y > g + 6 && s.kind != W_LASER) { s.on = false; burst(s.x, s.y, WEAPON_COLOR[s.kind]); continue; }
                float sr = s.kind == W_SPREAD ? 11 : s.kind == W_LASER ? 12 : 15;
                float dmg = s.kind == W_LASER ? 0.6f : s.kind == W_HOMING ? 1.4f : 1;
                for (int i = 0; i < enemies.size() && s.on; i++) {
                    Enemy e = enemies.get(i);
                    if (!e.active || e.dead || s.last == e) continue;
                    float dx = s.x - e.x, dy = s.y - (e.y - e.cy), rr = e.r + sr;
                    if (dx * dx + dy * dy < rr * rr) {
                        hitEnemy(e, dmg, s.owner);
                        if (s.kind == W_LASER) s.last = e;   // 水柱能穿过去，但同一只只算一次
                        else { s.on = false; burst(s.x, s.y, WEAPON_COLOR[s.kind]); }
                    }
                }
                if (s.on && boss.alive && boss.phase >= 1 && boss.phase <= 4 && s.last != boss) {
                    float dx = s.x - boss.x, dy = s.y - boss.y, rr = boss.r + sr;
                    if (dx * dx + dy * dy < rr * rr) {
                        hitBoss(dmg);
                        if (s.kind == W_LASER) s.last = boss; else { s.on = false; burst(s.x, s.y, WEAPON_COLOR[s.kind]); }
                    }
                }
            }
        }

        private void orb(int kind, float x, float y, float vx, float vy, float r) {
            for (Orb o : orbs) {
                if (o.on) continue;
                o.on = true; o.kind = kind; o.x = x; o.y = y; o.vx = vx; o.vy = vy; o.r = r; o.age = 0;
                o.life = kind == O_WAVE ? 6 : 7;
                return;
            }
        }

        private void updateOrbs(float dt) {
            for (Orb o : orbs) {
                if (!o.on) continue;
                o.age += dt; o.life -= dt;
                if (o.kind == O_LOB || o.kind == O_BOMB) o.vy += (o.kind == O_BOMB ? 900 : 1100) * (baby ? 0.75f : 1) * dt;
                o.x += o.vx * dt; o.y += o.vy * dt;
                if (o.life <= 0 || o.x < cam - 80 || o.x > cam + W + 80 || o.y > H + 60 || o.y < -400) { o.on = false; continue; }
                if (o.kind != O_WAVE) {
                    float g = groundAt(o.x);
                    if (o.y + o.r * 0.5f > g) {
                        o.on = false;
                        burst(o.x, Math.min(o.y, g), o.kind == O_BOMB ? Color.rgb(255, 167, 38) : Color.rgb(186, 104, 200));
                        if (o.kind == O_BOMB) {   // 炸弹落地：往两边各滚一个小果冻球
                            orb(O_WAVE, o.x, g, -240 * (baby ? 0.7f : 1), 0, 10);
                            orb(O_WAVE, o.x, g, 240 * (baby ? 0.7f : 1), 0, 10);
                            sound(Sfx.THUD);
                        }
                        continue;
                    }
                }
                for (Player p : pl) {
                    if (!present(p)) continue;
                    if (o.kind == O_WAVE) {
                        float hgt = o.r > 12 ? 48 : 30;
                        if (Math.abs(p.x - o.x) < HW + o.r * 1.4f && p.y > o.y - hgt) { hurtPlayer(p, o.x); o.on = false; }
                    } else if (touches(p, o.x, o.y, o.r * 0.85f)) { hurtPlayer(p, o.x); o.on = false; burst(o.x, o.y, Color.rgb(186, 104, 200)); }
                }
            }
        }

        // ------------------------------------------------------------ 道具

        private void updateItems(float dt) {
            for (Iterator<Item> it = items.iterator(); it.hasNext(); ) {
                Item i = it.next();
                i.t += dt;
                if (!i.ground) {
                    i.vy += 1500 * dt;
                    float prev = i.y;
                    i.y += i.vy * dt;
                    float g = Math.min(groundAt(i.x), plankAt(i.x, PIT) >= prev ? plankAt(i.x, PIT) : PIT);
                    if (i.y >= g && i.vy > 0) {
                        i.y = g;
                        if (i.vy > 300) i.vy = -i.vy * 0.4f; else { i.vy = 0; i.ground = true; }
                    }
                    if (i.y > H + 100) { it.remove(); continue; }
                }
                if (i.x < cam - 60 || i.t > 14) { it.remove(); continue; }
                for (Player p : pl) {
                    if (!present(p)) continue;
                    if (Math.abs(p.x - i.x) < 50 && p.y > i.y - 60 && p.y - 110 < i.y) {
                        collect(p, i);
                        it.remove();
                        break;
                    }
                }
            }
        }

        private void collect(Player p, Item i) {
            sound(Sfx.PICKUP);
            sparks(i.x, i.y - 30, 12, i.kind == 0 ? Color.rgb(255, 128, 171) : WEAPON_COLOR[i.kind], 1);
            if (i.kind == 0) {
                if (p.hp < maxHp) { p.hp++; pop(i.x, i.y - 80, "+❤", Color.rgb(255, 128, 171), 50); }
                else { addScore(300); pop(i.x, i.y - 80, "+300", Color.rgb(255, 128, 171), 46); }
                return;
            }
            if (p.weapon == i.kind) { addScore(500); pop(i.x, i.y - 80, "+500", WEAPON_COLOR[i.kind], 46); return; }
            p.weapon = i.kind;
            pop(i.x, i.y - 80, WEAPON_NAME[i.kind] + "！", WEAPON_COLOR[i.kind], 52);
        }

        // ------------------------------------------------------------ 大家伙

        private void spawnBoss() {
            Boss b = boss;
            b.kind = stage; b.alive = true; b.phase = 0; b.t = 0; b.angry = false; b.atk = -1; b.lastAtk = -1; b.flash = 0; b.sq = 0; b.sqV = 0;
            float[] hp = {50, 64, 70, 86};
            b.maxHp = b.hp = b.shownHp = hp[stage] * (baby ? 0.55f : 1) * tBossHp();
            b.ground = stage != 2;
            b.r = stage == 1 ? 130 : stage == 2 ? 115 : stage == 3 ? 145 : 120;
            float AR = arenaStart() + W;
            b.homeX = AR - 330; b.homeY = b.ground ? G0 - b.r * 0.92f : 270;
            b.x = b.ground ? AR + 300 : b.homeX; b.y = b.ground ? b.homeY : -300;
            b.fx = b.x; b.fy = b.y; b.tx = b.homeX; b.ty = b.homeY; b.md = 1.6f; b.mt = b.md;
            bossBannerT = 0;
            sound(Sfx.BOSS);
            if (musicOn && music != null) music.setSpeed(1.06f);
        }

        private float spd() { return (baby ? 1.55f : 1) * (boss.angry ? 0.8f : 1); }   // 大于 1 = 更慢

        private void moveBoss(float tx, float ty, float dur) {
            boss.fx = boss.x; boss.fy = boss.y; boss.tx = tx; boss.ty = ty; boss.mt = 0; boss.md = dur;
        }

        private void updateBoss(float dt) {
            Boss b = boss;
            b.t += dt;
            b.flash = Math.max(0, b.flash - dt * 5);
            b.sqV += (-b.sq * 120 - b.sqV * 10) * dt;
            b.sq += b.sqV * dt;
            b.shownHp += (b.hp - b.shownHp) * Math.min(1, dt * 6);
            float AL = arenaStart(), AR = AL + W;
            Player tgt = nearest(b.x, b.y);
            // 插值移动（easeInOutCubic）
            if (b.mt < b.md && b.phase != 0 && !(b.phase == 3 && (b.atk == A_HOP || b.atk == A_CHARGE))) {
                b.mt += dt;
                float u = easeInOutCubic(Math.min(1, b.mt / b.md));
                b.x = b.fx + (b.tx - b.fx) * u; b.y = b.fy + (b.ty - b.fy) * u;
            }
            switch (b.phase) {
                case 0: {   // 出场
                    float u = Math.min(1, b.t / 1.6f);
                    if (b.ground) b.x = AR + 300 + (b.homeX - AR - 300) * easeOutCubic(u);
                    else b.y = -300 + (b.homeY + 300) * easeOutBack(u);
                    if (u >= 1) { b.phase = 1; b.t = 0; b.wait = 1.0f; if (b.ground) { shake = 0.3f; b.sqV += 3; sound(Sfx.THUD); } }
                    break;
                }
                case 1: {   // 等一下、挪位置
                    if (b.t >= b.wait) {
                        int[] set = BOSS_ATK[b.kind];
                        int a;
                        do { a = set[random.nextInt(set.length)]; } while (a == b.lastAtk && set.length > 1);
                        if (a == A_SUMMON && countAlive() >= (baby ? 2 : 4)) a = set[0];
                        b.atk = a; b.phase = 2; b.t = 0;
                        b.tell = (a == A_LASER ? 1.1f : a == A_CHARGE ? 0.95f : a == A_HOP ? 0.7f : 0.75f) * spd();
                        if (a == A_HOP) b.hopX = tgt != null ? Math.max(AL + 220, Math.min(AR - 200, tgt.x)) : AL + 600;
                    }
                    break;
                }
                case 2: {   // 出招前的提示
                    if (b.atk == A_HOP && tgt != null) b.hopX += (Math.max(AL + 220, Math.min(AR - 200, tgt.x)) - b.hopX) * Math.min(1, dt * 1.5f);
                    if (b.t >= b.tell) {
                        b.phase = 3; b.t = 0; b.n = 0; b.sub = 0; b.ax = b.x; b.ay = b.y;
                        if (b.atk == A_HOP || b.atk == A_CHARGE) b.mt = b.md;   // 这两招自己管位置
                    }
                    break;
                }
                case 3: attack(b, dt, tgt, AL, AR); break;
                case 5: {   // 被打败：一边冒星星一边缩小
                    b.sub -= dt;
                    if (b.sub <= 0) { b.sub = 0.12f; sparks(b.x + (random.nextFloat() - 0.5f) * b.r * 1.6f, b.y + (random.nextFloat() - 0.5f) * b.r * 1.4f, 8, Color.rgb(255, 235, 59), 1); sound(Sfx.HIT); }
                    if (b.t > 1.6f) {
                        b.alive = false;
                        sparks(b.x, b.y, 40, Color.rgb(255, 235, 59), 1);
                        sparks(b.x, b.y, 24, Color.rgb(176, 190, 197), 2);
                        flash = 1; shake = 0.4f;
                        pop(b.x, b.y - 60, "+5000", Color.rgb(255, 213, 79), 70);
                        addScore(5000);
                        sound(Sfx.BOSSDOWN);
                        clearT = 0;
                        for (Enemy e : enemies) if (e.active && !e.dead) { e.dead = true; sparks(e.x, e.y - e.cy, 8, Color.rgb(255, 235, 59), 1); }
                        for (Orb o : orbs) o.on = false;
                    }
                    break;
                }
            }
            // 撞到玩家
            if (b.phase >= 1 && b.phase <= 3)
                for (Player p : pl) if (present(p) && touches(p, b.x, b.y, b.r * 0.82f)) hurtPlayer(p, b.x);
        }

        private int countAlive() {
            int n = 0;
            for (Enemy e : enemies) if (e.active && !e.dead && e.type != CAPSULE) n++;
            return n;
        }

        private void endAttack(Boss b, float AL, float AR) {
            b.phase = 1; b.t = 0; b.lastAtk = b.atk;
            b.wait = (baby ? 1.7f : 0.9f) * (b.angry ? 0.75f : 1);
            if (b.ground) moveBoss(Math.max(AL + 800, Math.min(AR - 240, b.homeX - random.nextFloat() * 300)), b.homeY, 1.1f);
            else moveBoss(AL + 500 + random.nextFloat() * 900, 220 + random.nextFloat() * 120, 1.3f);
        }

        private void aimedOrb(float x, float y, Player tgt, float spread, float speed) {
            float a = tgt != null ? (float) Math.atan2(tgt.y - 60 - y, tgt.x - x) : (float) Math.PI;
            a += Math.toRadians(spread);
            float sp = speed * (baby ? 0.62f : 1);
            orb(O_ORB, x, y, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp, 14);
        }

        private void attack(Boss b, float dt, Player tgt, float AL, float AR) {
            switch (b.atk) {
                case A_SPREAD: {
                    int volleys = (baby ? 2 : 3) + (b.angry ? 1 : 0);
                    b.sub -= dt;
                    if (b.sub <= 0 && b.n < volleys) {
                        b.sub = 0.5f * (baby ? 1.3f : 1); b.n++;
                        float mx = b.x - b.r * 0.85f, my = b.y - b.r * 0.15f;
                        int ways = baby ? 2 : 3;
                        for (int i = 0; i < ways; i++) aimedOrb(mx, my, tgt, (i - (ways - 1) / 2f) * 16, 300);
                        b.sqV -= 1.5f;
                        sound(Sfx.ESHOT);
                    }
                    if (b.n >= volleys && b.t > volleys * 0.5f + 0.4f) endAttack(b, AL, AR);
                    break;
                }
                case A_HOP: {
                    float dur = 1.0f * (baby ? 1.3f : 1);
                    float u = Math.min(1, b.t / dur);
                    b.x = b.ax + (b.hopX - b.ax) * easeInOutCubic(u);
                    b.y = b.homeY - (float) Math.sin(Math.PI * u) * 400;
                    if (u >= 1 && b.n == 0) {
                        b.n = 1; b.y = b.homeY; shake = 0.35f; b.sqV += 4;
                        float ws = 380 * (baby ? 0.68f : 1);
                        orb(O_WAVE, b.x - b.r * 0.7f, G0, -ws, 0, 16);
                        orb(O_WAVE, b.x + b.r * 0.7f, G0, ws, 0, 16);
                        sound(Sfx.THUD);
                    }
                    if (b.n == 1 && b.t > dur + 0.5f) endAttack(b, AL, AR);
                    break;
                }
                case A_LOB: {
                    int cnt = (baby ? 3 : 5) + (b.angry ? 2 : 0) + (b.kind == 1 ? 1 : 0);
                    b.sub -= dt;
                    if (b.sub <= 0 && b.n < cnt) {
                        b.sub = 0.18f; b.n++;
                        float vx = -(150 + random.nextFloat() * 450), vy = -(620 + random.nextFloat() * 320);
                        orb(O_LOB, b.x - b.r * 0.3f, b.y - b.r * 0.8f, vx * (baby ? 0.8f : 1), vy, 15);
                        b.sqV -= 1;
                        sound(Sfx.ESHOT);
                    }
                    if (b.n >= cnt && b.t > cnt * 0.18f + 0.8f) endAttack(b, AL, AR);
                    break;
                }
                case A_SUMMON: {
                    if (b.n == 0) {
                        b.n = 1;
                        int count = baby ? 1 : 2;
                        for (int i = 0; i < count; i++) {
                            Enemy e;
                            if (b.kind == 3) { e = addEnemy(FLYER, b.x, 0, 0); e.baseY = 220 + i * 110; e.x = b.x - 60; e.y = e.baseY; e.off = i * 2; }
                            else { e = addEnemy(GOO, b.x - b.r - 20 - i * 70, G0, 0); e.vy = -500; e.vx = -120; e.onGround = false; e.y = G0 - 140; }
                            e.active = true; e.cd = 0.6f;
                            sparks(e.x, e.y - e.cy, 8, Color.rgb(255, 255, 255), 1);
                        }
                        b.sqV -= 2;
                        sound(Sfx.POP);
                    }
                    if (b.t > 0.9f) endAttack(b, AL, AR);
                    break;
                }
                case A_BOMBS: {
                    int cnt = (baby ? 3 : 4) + (b.angry ? 1 : 0);
                    if (b.n == 0) moveBoss(tgt != null ? Math.max(AL + 250, Math.min(AR - 250, tgt.x + 300)) : AL + 800, b.y, cnt * 0.4f + 0.4f);
                    b.sub -= dt;
                    if (b.sub <= 0 && b.n < cnt) {
                        b.sub = 0.4f; b.n++;
                        orb(O_BOMB, b.x, b.y + b.r * 0.6f, 0, 60, 22);
                        sound(Sfx.ESHOT);
                    }
                    if (b.n >= cnt && b.t > cnt * 0.4f + 1.0f) endAttack(b, AL, AR);
                    break;
                }
                case A_AIMED: {
                    int cnt = baby ? 3 : 5 + (b.angry ? 2 : 0);
                    b.sub -= dt;
                    if (b.sub <= 0 && b.n < cnt) {
                        b.sub = 0.24f * (baby ? 1.4f : 1); b.n++;
                        aimedOrb(b.x, b.y + b.r * 0.3f, tgt, 0, 340);
                        sound(Sfx.ESHOT);
                    }
                    if (b.n >= cnt && b.t > cnt * 0.3f + 0.5f) endAttack(b, AL, AR);
                    break;
                }
                case A_RING: {
                    int rings = b.angry ? 2 : 1;
                    if (b.t >= b.n * 0.55f && b.n < rings) {
                        int k = baby ? 6 : 9;
                        float sp = 230 * (baby ? 0.65f : 1);
                        for (int i = 0; i < k; i++) {
                            double a = Math.PI * 2 * i / k + b.n * Math.PI / k;
                            orb(O_ORB, b.x, b.y, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp, 13);
                        }
                        b.n++; b.sqV += 2.5f;
                        sound(Sfx.ESHOT);
                    }
                    if (b.n >= rings && b.t > rings * 0.55f + 0.6f) endAttack(b, AL, AR);
                    break;
                }
                case A_CHARGE: {   // 冲过来（越来越快），停在半场，再慢慢退回去
                    float dur = 0.9f * (baby ? 1.4f : 1);
                    float stopX = AL + 420 + b.r;
                    if (b.t < dur) {
                        b.x = b.ax + (stopX - b.ax) * easeInCubic(b.t / dur);
                    } else if (b.n == 0) {
                        b.n = 1; b.x = stopX; shake = 0.35f; b.sqV += 3; sound(Sfx.THUD);
                        moveBoss(b.homeX, b.homeY, 1.3f);
                        b.mt = -0.45f;   // 停一下再退
                    } else {
                        b.mt += dt;
                        float u = easeInOutCubic(Math.max(0, Math.min(1, b.mt / b.md)));
                        b.x = b.fx + (b.tx - b.fx) * u;
                        if (b.mt >= b.md) { b.phase = 1; b.t = 0; b.lastAtk = b.atk; b.wait = (baby ? 1.5f : 0.8f); }
                    }
                    break;
                }
                case A_LASER: {   // 贴地的激光：跳起来就躲开
                    float on = baby ? 0.35f : 0.5f;
                    if (b.n == 0) { b.n = 1; shake = 0.15f; sound(Sfx.LASER); }
                    if (b.t < on) {
                        for (Player p : pl) {
                            if (!present(p)) continue;
                            if (p.x < b.x && p.y > G0 - 62 && p.y - (p.crouch ? 60 : 108) < G0 - 24) hurtPlayer(p, b.x);
                        }
                    } else if (b.t > on + 0.4f) endAttack(b, AL, AR);
                    break;
                }
                default: endAttack(b, AL, AR);
            }
        }

        private void hitBoss(float dmg) {
            Boss b = boss;
            b.hp -= dmg; b.flash = 1; addScore(5);
            if (random.nextInt(3) == 0) sound(Sfx.HIT);
            if (!b.angry && b.hp < b.maxHp * 0.5f) {
                b.angry = true; b.sqV += 3;
                pop(b.x, b.y - b.r - 40, "生气啦！", Color.rgb(255, 138, 128), 60);
                sound(Sfx.ANGRY);
            }
            if (b.hp <= 0) {
                b.hp = 0; b.phase = 5; b.t = 0; b.sub = 0;
                for (Orb o : orbs) if (o.on) { o.on = false; burst(o.x, o.y, Color.rgb(255, 235, 59)); }
            }
        }

        // ------------------------------------------------------------ 粒子

        private Bit bit() {
            for (Bit b : bits) if (!b.on) { b.on = true; b.rot = 0; b.vr = 0; return b; }
            return null;
        }

        /** shape：0 圆点 1 星星 2 螺丝 3 彩纸 */
        private void sparks(float x, float y, int n, int color, int shape) {
            for (int i = 0; i < n; i++) {
                Bit b = bit(); if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 200 + random.nextFloat() * 420;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
                b.max = b.life = 0.5f + random.nextFloat() * 0.45f; b.color = color; b.shape = shape;
                b.size = shape == 1 ? 26 : shape == 2 ? 9 : 7; b.vr = (random.nextFloat() - 0.5f) * 720;
            }
        }

        private void burst(float x, float y, int color) {
            for (int i = 0; i < 5; i++) {
                Bit b = bit(); if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 80 + random.nextFloat() * 160;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.25f + random.nextFloat() * 0.15f; b.color = color; b.shape = 0; b.size = 5;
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

        private float s, ox, oy, cx0;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private float WX(float wx) { return ox + (wx - cx0) * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            ui.frame(s, (w - W * s) / 2, (h - H * s) / 2, w, h);   // HUD 和卡片不跟着摇
            cx0 = state == TITLE ? titleCam % Math.max(1, arenaStart() - 200) : cam;
            paint.setColor(Color.rgb(20, 20, 30));
            c.drawRect(0, 0, w, h, paint);
            c.save();
            c.clipRect(X(0), Y(0), X(W), Y(H));
            drawBackground(c, w, h);
            drawTerrain(c);
            for (Item i : items) drawItem(c, i);
            for (Enemy e : enemies) if (e.active && !e.dead) drawEnemy(c, e);
            if (boss.alive) drawBoss(c);
            if (state == TITLE) drawTitleHero(c);
            else for (Player p : pl) if (p.active && !p.out && p.respawnT <= 0) drawPlayer(c, p);
            drawShots(c);
            drawOrbs(c);
            drawBits(c);
            drawPops(c);
            if (flash > 0) { paint.setColor(Color.argb((int) (160 * flash), 255, 255, 255)); c.drawRect(0, 0, w, h, paint); }
            c.restore();
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
            Tune.draw(c, getWidth(), getHeight());
        }

        private void drawBackground(Canvas c, int w, int h) {
            int key = stage * 100000 + h;
            if (key != shaderKey) {
                skyShader = new LinearGradient(0, Y(0), 0, Y(H), SKY[stage][0], SKY[stage][1], Shader.TileMode.CLAMP);
                shaderKey = key;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，防止残留透明度让背景变暗
            paint.setShader(skyShader);
            c.drawRect(X(0), Y(0), X(W), Y(H), paint);
            paint.setShader(null);
            // 天上的点缀
            if (stage == 3) {
                for (int i = 0; i < starX.length; i++) {
                    float sx = ((starX[i] - cx0 * 0.05f) % W + W) % W;
                    int a = (int) (150 + 100 * Math.sin(time * 2 + i));
                    paint.setColor(Color.argb(a, 255, 255, 220));
                    c.drawCircle(X(sx), Y(starY[i]), (1.5f + i % 3) * s, paint);
                }
                paint.setColor(Color.rgb(255, 245, 200));
                c.drawCircle(X(1260 - (cx0 * 0.03f) % 200), Y(150), 60 * s, paint);
                paint.setColor(SKY[3][0]);
                c.drawCircle(X(1285 - (cx0 * 0.03f) % 200), Y(135), 52 * s, paint);
            } else if (stage == 2) {
                paint.setColor(Color.argb(200, 255, 241, 118));
                c.drawCircle(X(1150), Y(330), 120 * s, paint);
            } else if (stage == 1) {
                for (int i = 0; i < 12; i++) {   // 慢慢飘上去的泡泡
                    float bx = ((i * 263 - cx0 * 0.15f) % W + W) % W, by = H - ((time * (30 + i * 4) + i * 140) % (H + 100));
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    c.drawCircle(X(bx), Y(by), (10 + i % 4 * 6) * s, paint);
                }
            }
            if (stage != 3) {   // 云
                paint.setColor(Color.argb(stage == 2 ? 150 : 220, 255, 255, 255));
                for (int i = 0; i < 5; i++) {
                    float cx = ((i * 420 - cx0 * 0.1f + time * 8) % 2000 + 2000) % 2000 - 200, cy = 90 + i % 3 * 55;
                    c.drawCircle(X(cx), Y(cy), 28 * s, paint);
                    c.drawCircle(X(cx + 34), Y(cy - 14), 38 * s, paint);
                    c.drawCircle(X(cx + 74), Y(cy), 28 * s, paint);
                    rect.set(X(cx), Y(cy), X(cx + 74), Y(cy + 28));
                    c.drawRect(rect, paint);
                }
            }
            // 远山（视差 0.2）
            paint.setColor(FAR[stage]);
            path.reset();
            path.moveTo(X(0), Y(H));
            float off = cx0 * 0.2f;
            for (float x = 0; x <= W + 40; x += 40) {
                float wx = x + off;
                float y;
                if (stage == 2) y = 520 - 90 * (float) (Math.abs(Math.sin(wx / 330)) > 0.6 ? 1 : 0.4) - 20 * (float) Math.sin(wx / 90);   // 平顶山
                else if (stage == 3) y = 560 - 60 * (float) Math.abs(Math.sin(wx / 210)) - ((int) (wx / 160) % 3 == 0 ? 80 : 0);              // 远处的基地
                else y = 500 - 110 * (float) Math.abs(Math.sin(wx / 300)) - 30 * (float) Math.sin(wx / 120);
                path.lineTo(X(x), Y(y));
            }
            path.lineTo(X(W + 40), Y(H));
            path.close();
            c.drawPath(path, paint);
            // 近处（视差 0.5）：树 / 蘑菇 / 石柱 / 天线
            float off2 = cx0 * 0.5f;
            int first = (int) Math.floor(off2 / 220) - 1;
            for (int i = first; i < first + 10; i++) {
                float x = i * 220 - off2 + (i * 37 % 60);
                float base = 700;
                int seed = Math.abs(i * 7919) % 5;
                if (stage == 0) {
                    paint.setColor(Color.rgb(121, 85, 72));
                    c.drawRect(X(x - 10), Y(base - 70), X(x + 10), Y(base + 60), paint);
                    paint.setColor(MID[0]);
                    c.drawCircle(X(x), Y(base - 100 - seed * 8), (58 + seed * 6) * s, paint);
                    c.drawCircle(X(x - 40), Y(base - 70), 40 * s, paint);
                    c.drawCircle(X(x + 40), Y(base - 70), 40 * s, paint);
                } else if (stage == 1) {
                    paint.setColor(Color.rgb(236, 239, 241));
                    c.drawRect(X(x - 14), Y(base - 60 - seed * 10), X(x + 14), Y(base + 60), paint);
                    paint.setColor(seed % 2 == 0 ? Color.rgb(240, 98, 146) : Color.rgb(171, 71, 188));
                    rect.set(X(x - 70), Y(base - 130 - seed * 10), X(x + 70), Y(base - 30 - seed * 10));
                    c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.argb(160, 255, 255, 255));
                    c.drawCircle(X(x - 26), Y(base - 98 - seed * 10), 12 * s, paint);
                    c.drawCircle(X(x + 22), Y(base - 104 - seed * 10), 9 * s, paint);
                } else if (stage == 2) {
                    paint.setColor(MID[2]);
                    rect.set(X(x - 50), Y(base - 120 - seed * 30), X(x + 50), Y(base + 60));
                    c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                    paint.setColor(Color.rgb(102, 187, 106));   // 仙人掌一样的小草
                    c.drawRect(X(x + 70), Y(base - 40), X(x + 82), Y(base + 60), paint);
                } else {
                    paint.setColor(MID[3]);
                    c.drawRect(X(x - 8), Y(base - 160 - seed * 20), X(x + 8), Y(base + 60), paint);
                    rect.set(X(x - 60), Y(base - 40), X(x + 60), Y(base + 60));
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                    paint.setColor(((int) (time * 2 + i) & 1) == 0 ? Color.rgb(255, 82, 82) : Color.rgb(255, 213, 79));
                    c.drawCircle(X(x), Y(base - 166 - seed * 20), 8 * s, paint);
                }
            }
        }

        private void drawTerrain(Canvas c) {
            int first = (int) Math.floor(cx0 / COL) - 1;
            for (int col = first; col < first + 23; col++) {
                float top = groundTop(col);
                if (col < 0 || col >= terrain.length() || top >= PIT) continue;
                float x0 = col * COL, x1 = x0 + COL;
                paint.setColor(DIRT[stage]);
                c.drawRect(WX(x0), Y(top), WX(x1) + 1, Y(H), paint);
                // 泥土里的小石子 / 条纹
                paint.setColor(Color.argb(40, 0, 0, 0));
                for (float yy = top + 40; yy < H; yy += 50) c.drawCircle(WX(x0 + 20 + (col * 13 + (int) yy) % 40), Y(yy), 6 * s, paint);
                paint.setColor(TOP[stage]);
                rect.set(WX(x0), Y(top - 4), WX(x1) + 1, Y(top + 18));
                c.drawRect(rect, paint);
                paint.setColor(Color.argb(60, 255, 255, 255));
                c.drawRect(WX(x0), Y(top - 4), WX(x1) + 1, Y(top + 2), paint);
                // 边缘的阴影
                float lt = groundTop(col - 1), rt = groundTop(col + 1);
                paint.setColor(Color.argb(60, 0, 0, 0));
                if (lt > top) c.drawRect(WX(x0), Y(top), WX(x0 + 8), Y(Math.min(H, lt)), paint);
                if (rt > top) c.drawRect(WX(x1 - 8), Y(top), WX(x1), Y(Math.min(H, rt)), paint);
            }
            for (Plank k : planks) {
                if (k.x1 < cx0 - 40 || k.x0 > cx0 + W + 40) continue;
                paint.setColor(stage == 3 ? Color.rgb(120, 144, 156) : Color.rgb(161, 110, 67));
                rect.set(WX(k.x0), Y(k.y - 2), WX(k.x1), Y(k.y + 22));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                paint.setColor(stage == 3 ? Color.rgb(176, 190, 197) : Color.rgb(205, 150, 98));
                rect.set(WX(k.x0), Y(k.y - 2), WX(k.x1), Y(k.y + 7));
                c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            }
            // 大家伙的场地：最后一段地上的小旗子
            float as = arenaStart();
            if (as > cx0 - 100 && as < cx0 + W) {
                paint.setColor(Color.rgb(96, 125, 139));
                c.drawRect(WX(as - 4), Y(G0 - 120), WX(as + 4), Y(G0), paint);
                paint.setColor(Color.rgb(255, 82, 82));
                path.reset();
                float wv = (float) Math.sin(time * 5) * 6;
                path.moveTo(WX(as + 4), Y(G0 - 120)); path.lineTo(WX(as + 60), Y(G0 - 104 + wv)); path.lineTo(WX(as + 4), Y(G0 - 88)); path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawTitleHero(Canvas c) {
            Player p = pl[0];
            float bx = cx0 + 420;
            float savedX = p.x, savedY = p.y;
            p.x = bx; p.y = groundAt(bx) < PIT ? groundAt(bx) : G0; p.runPhase = time * 14; p.onGround = true; p.facing = 1; p.vx = RUN; p.aimShown = 0; p.invuln = 0; p.crouch = false; p.weapon = W_BUBBLE; p.hurtT = 0;
            drawPlayer(c, p);
            p.x = savedX; p.y = savedY; p.vx = 0;
        }

        private void drawPlayer(Canvas c, Player p) {
            if (p.invuln > 0 && ((int) (p.invuln * 12)) % 2 == 0) return;   // 无敌时一闪一闪
            Toon k = heroes[p.id];
            boolean run = p.onGround && Math.abs(p.vx) > 30;
            if (state == CLEAR) k.pose = Toon.HAPPY;
            else if (state == OVER) k.pose = Toon.SAD;
            else if (p.hurtT > 0) k.pose = Toon.HURT;
            else if (!p.onGround) k.pose = p.vy < 0 ? Toon.JUMP : Toon.FALL;
            else if (run) { k.pose = Toon.RUN; k.walkSpeed = Math.abs(p.vx) / RUN; }
            else k.pose = Toon.IDLE;
            k.face = p.facing;
            k.aim = -p.aimShown;   // 游戏里正数朝下，Toon 里正数朝上
            float fx = WX(p.x), fy = Y(p.y);
            c.save();
            if (p.crouch) c.scale(1.08f, 0.66f, fx, fy);   // 趴下：压扁一点
            k.draw(c, fx, fy, 140 * s);
            c.restore();
            // 头上的 1P / 2P 小标
            if (pl[1].active && state != TITLE) {
                ui.label(c, p.id == 0 ? "1P" : "2P", (fx - ui.ox) / s, p.y - (p.crouch ? 104 : 156), 26, SUIT[p.id], Color.WHITE, Paint.Align.CENTER);
            }
        }

        /** 泡泡枪：在手的坐标系里画，+x 是手臂伸出去的方向（Toon 的本地单位，身高 200）。 */
        private void drawGun(Canvas c, Paint p, int weapon) {
            int wc = WEAPON_COLOR[weapon];
            p.setStyle(Paint.Style.FILL);
            p.setColor(Toon.OUTLINE);
            rect.set(-8, -14, 56, 14); c.drawRoundRect(rect, 13, 13, p);
            c.drawCircle(60, -2, 13, p);
            p.setColor(0xFF607D8B);
            rect.set(-4, -9, 20, 9); c.drawRoundRect(rect, 7, 7, p);
            p.setColor(Toon.dark(wc, 0.85f));
            rect.set(12, -10, 52, 10); c.drawRoundRect(rect, 10, 10, p);
            p.setColor(wc);
            rect.set(12, -10, 52, 4); c.drawRoundRect(rect, 9, 9, p);
            p.setColor(Color.argb(150, 255, 255, 255));
            rect.set(18, -7, 44, -3); c.drawRoundRect(rect, 2, 2, p);
            p.setColor(Color.argb(220, 225, 245, 254));
            c.drawCircle(60, -2, 9, p);
            p.setColor(Color.WHITE);
            c.drawCircle(57, -5, 3, p);
        }

        private int tint(int color, float flash) {
            if (flash <= 0) return color;
            float f = Math.min(1, flash);
            int r = (int) (Color.red(color) + (255 - Color.red(color)) * f), g = (int) (Color.green(color) + (255 - Color.green(color)) * f), b = (int) (Color.blue(color) + (255 - Color.blue(color)) * f);
            return Color.rgb(r, g, b);
        }

        private void eye(float x, float y, float r, int pupil, float lookX) {
            paint.setColor(Color.WHITE);
            c_drawCircle(x, y, r);
            paint.setColor(pupil);
            c_drawCircle(x + lookX * r * 0.3f, y, r * 0.55f);
            paint.setColor(Color.WHITE);
            c_drawCircle(x + lookX * r * 0.3f + r * 0.2f, y - r * 0.2f, r * 0.18f);
        }

        private Canvas cur;
        private void c_drawCircle(float x, float y, float r) { cur.drawCircle(x, y, r, paint); }

        private void drawEnemy(Canvas c, Enemy e) {
            cur = c;
            if (e.k != null) {   // 小机器人 / 果冻怪：共享角色库
                float fx = WX(e.x), fy = Y(e.y);
                e.k.draw(c, fx, fy, (e.type == GOO ? 82 : 104) * s);
                if (e.type == SHOOTER) {   // 小水枪胳膊
                    c.save();
                    c.translate(fx, fy);
                    c.scale(s * e.face, s);
                    olp.setStrokeWidth(6);
                    rect.set(22, -50, 56, -36); c.drawRoundRect(rect, 7, 7, olp);
                    boolean blink = e.tell > 0 && ((int) (e.tell * 14)) % 2 == 0;
                    paint.setColor(Color.rgb(84, 110, 122));
                    c.drawRoundRect(rect, 7, 7, paint);
                    paint.setColor(blink ? Color.WHITE : Color.rgb(255, 82, 82));
                    c.drawCircle(56, -43, e.tell > 0 ? 7 : 5, paint);
                    c.restore();
                }
                return;
            }
            float sq = Math.max(-0.3f, Math.min(0.3f, e.sq * 0.12f));
            c.save();
            c.translate(WX(e.x), Y(e.y));
            c.scale(s, s);
            float f = e.flash;
            olp.setStrokeWidth(7);
            switch (e.type) {
                case TURRET: {
                    c.scale(1 + sq * 0.5f, 1 - sq * 0.5f);
                    rect.set(-40, -22, 40, 0); c.drawRoundRect(rect, 8, 8, olp);
                    paint.setColor(Color.rgb(96, 125, 139));
                    c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    rect.set(-34, -19, 34, -13); c.drawRoundRect(rect, 3, 3, paint);
                    // 炮管
                    c.save();
                    c.rotate((float) Math.toDegrees(e.ang), 0, -52);
                    rect.set(0, -62, 56, -42); c.drawRoundRect(rect, 9, 9, olp);
                    paint.setColor(tint(Color.rgb(84, 110, 122), f));
                    c.drawRoundRect(rect, 9, 9, paint);
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    rect.set(6, -59, 50, -54); c.drawRoundRect(rect, 3, 3, paint);
                    if (e.tell > 0) {   // 开炮前炮口发亮、慢慢变大
                        float k = 1 - e.tell / (baby ? 0.8f : 0.5f);
                        paint.setColor(Color.argb((int) (120 + 120 * k), 255, 213, 79));
                        c.drawCircle(60, -52, 6 + 12 * easeOutCubic(Math.max(0, k)), paint);
                    }
                    c.restore();
                    rect.set(-36, -88, 36, -16); c.drawArc(rect, 180, 180, true, olp);
                    paint.setColor(tint(Color.rgb(229, 115, 115), f));
                    c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(tint(Color.rgb(239, 154, 154), f));
                    rect.set(-32, -86, 32, -24); c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    c.drawCircle(-18, -70, 6, paint);
                    eye(0, -44, 12, Toon.OUTLINE, (float) Math.cos(e.ang));
                    break;
                }
                case FLYER: {
                    c.scale(1 + sq, 1 - sq);
                    float pw = (float) Math.abs(Math.sin(e.t * 30)) * 34;   // 螺旋桨
                    c.drawRect(-2, -42, 2, -28, olp);
                    rect.set(-pw, -48, pw, -40); c.drawRoundRect(rect, 4, 4, olp);
                    paint.setColor(Color.rgb(84, 110, 122));
                    c.drawRect(-2, -42, 2, -28, paint);
                    c.drawRoundRect(rect, 4, 4, paint);
                    c.drawCircle(0, 0, 30, olp);
                    paint.setColor(tint(Color.rgb(77, 182, 172), f));
                    c.drawCircle(0, 0, 30, paint);
                    paint.setColor(tint(Color.rgb(178, 223, 219), f));
                    rect.set(-30, 0, 30, 30); c.drawArc(rect, 0, 180, true, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    c.drawCircle(-14, -14, 6, paint);
                    eye(-6, -4, 12, Toon.OUTLINE, -1);
                    break;
                }
                case CAPSULE: {
                    float wob = (float) Math.sin(e.t * 4) * 6;
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f);
                    paint.setColor(Color.argb(170, 255, 255, 255));
                    c.drawLine(0, 34, wob, 70, paint);
                    paint.setStyle(Paint.Style.FILL);
                    int col = e.item == 0 ? Color.rgb(255, 128, 171) : WEAPON_COLOR[e.item];
                    rect.set(-32, -38, 32, 34); c.drawOval(rect, olp);
                    paint.setColor(tint(Toon.dark(col, 0.85f), f));
                    c.drawOval(rect, paint);
                    paint.setColor(tint(col, f));
                    rect.set(-29, -36, 29, 24); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(140, 255, 255, 255));
                    c.drawCircle(-12, -18, 8, paint);
                    text.setColor(Color.WHITE);
                    text.setTextSize(34);
                    c.drawText(e.item == 0 ? "❤" : WEAPON_BADGE[e.item], 0, 12, text);
                    break;
                }
            }
            c.restore();
        }

        private void drawItem(Canvas c, Item i) {
            float bob = i.ground ? (float) Math.sin(i.t * 5) * 5 : 0;
            if (i.t > 11 && ((int) (i.t * 8)) % 2 == 0) return;   // 快消失时一闪一闪
            float k = easeOutBack(Math.min(1, i.t / 0.35f));
            c.save();
            c.translate(WX(i.x), Y(i.y - 30 + bob));
            c.scale(s * k, s * k);
            int col = i.kind == 0 ? Color.rgb(255, 128, 171) : WEAPON_COLOR[i.kind];
            paint.setColor(Color.argb(90, 255, 255, 255));
            c.drawCircle(0, 0, 36, paint);
            olp.setStrokeWidth(7);
            if (i.kind == 0) {
                c.save(); c.scale(26, 26); olp.setStrokeWidth(7 / 26f); c.drawPath(heart, olp);
                paint.setColor(col); c.drawPath(heart, paint);
                paint.setColor(Color.argb(150, 255, 255, 255)); c.drawCircle(-0.4f, -0.35f, 0.16f, paint); c.restore();
                olp.setStrokeWidth(7);
            } else {
                c.drawCircle(0, 0, 26, olp);
                paint.setColor(Toon.dark(col, 0.85f));
                c.drawCircle(0, 0, 26, paint);
                paint.setColor(col);
                c.drawCircle(0, -3, 23, paint);
                paint.setColor(Color.argb(140, 255, 255, 255));
                c.drawCircle(-10, -12, 6, paint);
                text.setColor(Color.WHITE);
                text.setTextSize(30);
                c.drawText(WEAPON_BADGE[i.kind], 0, 11, text);
            }
            c.restore();
        }

        private void drawShots(Canvas c) {
            for (Shot sh : shots) {
                if (!sh.on) continue;
                float x = WX(sh.x), y = Y(sh.y);
                switch (sh.kind) {
                    case W_LASER: {
                        float a = (float) Math.toDegrees(Math.atan2(sh.vy, sh.vx));
                        c.save(); c.translate(x, y); c.rotate(a); c.scale(s, s);
                        paint.setColor(Color.argb(200, 38, 198, 218));
                        rect.set(-40, -9, 20, 9); c.drawRoundRect(rect, 9, 9, paint);
                        paint.setColor(Color.argb(230, 224, 247, 250));
                        rect.set(-30, -4, 16, 4); c.drawRoundRect(rect, 4, 4, paint);
                        c.restore();
                        break;
                    }
                    case W_HOMING:
                        text.setTextSize(36 * s);
                        text.setColor(Color.rgb(255, 213, 79));
                        c.save(); c.rotate(sh.age * 600, x, y);
                        c.drawText("★", x, y + 12 * s, text);
                        c.restore();
                        break;
                    default: {
                        float r = (sh.kind == W_SPREAD ? 11 : 15) * Math.min(1, 0.5f + sh.age * 8) * s;
                        paint.setColor(sh.kind == W_SPREAD ? Color.argb(210, 248, 187, 208) : Color.argb(210, 179, 229, 252));
                        c.drawCircle(x, y, r, paint);
                        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f * s);
                        paint.setColor(sh.kind == W_SPREAD ? Color.rgb(240, 98, 146) : Color.rgb(41, 182, 246));
                        c.drawCircle(x, y, r, paint);
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(Color.WHITE);
                        c.drawCircle(x - r * 0.35f, y - r * 0.35f, r * 0.28f, paint);
                    }
                }
            }
        }

        private void drawOrbs(Canvas c) {
            for (Orb o : orbs) {
                if (!o.on) continue;
                float x = WX(o.x), y = Y(o.y);
                if (o.kind == O_WAVE) {   // 贴地滚的果冻浪
                    float hgt = o.r > 12 ? 48 : 30;
                    paint.setColor(Color.argb(220, 186, 104, 200));
                    rect.set(x - o.r * 1.5f * s, y - hgt * s, x + o.r * 1.5f * s, y + hgt * 0.4f * s);
                    c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.argb(140, 255, 255, 255));
                    c.drawCircle(x - o.r * 0.4f * s, y - hgt * 0.6f * s, 5 * s, paint);
                    continue;
                }
                if (o.kind == O_BOMB) {   // 地上的影子提示落点
                    float g = groundAt(o.x);
                    if (g < PIT) {
                        float k = Math.max(0.2f, Math.min(1, 1 - (g - o.y) / 600));
                        paint.setColor(Color.argb((int) (40 + 90 * k), 0, 0, 0));
                        rect.set(x - 34 * k * s, Y(g) - 8 * s, x + 34 * k * s, Y(g) + 8 * s);
                        c.drawOval(rect, paint);
                    }
                    paint.setColor(Color.rgb(255, 167, 38));
                    c.drawCircle(x, y, o.r * s, paint);
                    paint.setColor(Color.rgb(255, 224, 130));
                    c.drawCircle(x - 6 * s, y - 6 * s, 6 * s, paint);
                    continue;
                }
                float pulse = 1 + 0.12f * (float) Math.sin(o.age * 14);
                paint.setColor(Color.argb(90, 186, 104, 200));
                c.drawCircle(x, y, o.r * 1.5f * pulse * s, paint);
                paint.setColor(Color.rgb(171, 71, 188));
                c.drawCircle(x, y, o.r * s, paint);
                paint.setColor(Color.argb(200, 255, 255, 255));
                c.drawCircle(x - o.r * 0.35f * s, y - o.r * 0.35f * s, o.r * 0.3f * s, paint);
            }
        }

        private void drawBits(Canvas c) {
            for (Bit b : bits) {
                if (!b.on) continue;
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.6f));
                int col = (b.color & 0x00FFFFFF) | (a << 24);
                float x = WX(b.x), y = Y(b.y);
                switch (b.shape) {
                    case 1:
                        text.setTextSize(b.size * s);
                        text.setColor(col);
                        c.drawText("★", x, y + b.size * 0.35f * s, text);
                        break;
                    case 2: {   // 小螺丝：六角形
                        c.save(); c.translate(x, y); c.rotate(b.rot); c.scale(s, s);
                        paint.setColor(col);
                        path.reset();
                        for (int i = 0; i < 6; i++) {
                            double an = Math.PI / 3 * i;
                            float px = (float) Math.cos(an) * b.size, py = (float) Math.sin(an) * b.size;
                            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
                        }
                        path.close();
                        c.drawPath(path, paint);
                        paint.setColor((0x455A64) | (a << 24));
                        c.drawCircle(0, 0, b.size * 0.4f, paint);
                        c.restore();
                        break;
                    }
                    case 3:
                        c.save(); c.translate(x, y); c.rotate(b.rot);
                        paint.setColor(col);
                        rect.set(-b.size * s, -b.size * 0.5f * s, b.size * s, b.size * 0.5f * s);
                        c.drawRect(rect, paint);
                        c.restore();
                        break;
                    default:
                        paint.setColor(col);
                        c.drawCircle(x, y, b.size * s, paint);
                }
            }
        }

        private void drawPops(Canvas c) {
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
        }

        // ------------------------------------------------------------ 大家伙的样子

        private void drawBoss(Canvas c) {
            cur = c;
            Boss b = boss;
            float AL = arenaStart();
            float tellK = b.phase == 2 ? Math.min(1, b.t / b.tell) : 0;
            // 提示：跳过来的落点 / 冲撞范围 / 激光线
            if (b.phase == 2 || (b.phase == 3 && b.atk == A_HOP && b.n == 0)) {
                if (b.atk == A_HOP) {
                    float k = b.phase == 2 ? easeOutCubic(tellK) : 1;
                    paint.setColor(Color.argb((int) (60 + 80 * k), 255, 82, 82));
                    rect.set(WX(b.hopX - b.r * k), Y(G0 - 14), WX(b.hopX + b.r * k), Y(G0 + 14));
                    c.drawOval(rect, paint);
                } else if (b.atk == A_CHARGE && b.phase == 2) {
                    paint.setColor(Color.argb((int) (50 + 70 * Math.abs(Math.sin(b.t * 10))), 255, 82, 82));
                    c.drawRect(WX(AL + 420), Y(G0 - 8), WX(b.x), Y(G0 + 6), paint);
                } else if (b.atk == A_LASER && b.phase == 2) {
                    paint.setColor(Color.argb((int) (90 + 120 * Math.abs(Math.sin(b.t * 12))), 255, 82, 82));
                    c.drawRect(WX(AL), Y(G0 - 46), WX(b.x), Y(G0 - 40), paint);
                }
            }
            if (b.phase == 3 && b.atk == A_LASER && b.t < (baby ? 0.35f : 0.5f)) {   // 激光柱
                float k = 1 - b.t / (baby ? 0.35f : 0.5f);
                paint.setColor(Color.argb((int) (200 * k + 50), 255, 138, 128));
                c.drawRect(WX(AL), Y(G0 - 62), WX(b.x), Y(G0 - 24), paint);
                paint.setColor(Color.argb((int) (230 * k + 25), 255, 255, 255));
                c.drawRect(WX(AL), Y(G0 - 50), WX(b.x), Y(G0 - 36), paint);
            }
            // 地上的影子
            if (b.ground) {
                float lift = Math.max(0, Math.min(1, (b.homeY - b.y) / 400));
                paint.setColor(Color.argb((int) (70 - 40 * lift), 0, 0, 0));
                rect.set(WX(b.x - b.r * (1 - lift * 0.4f)), Y(G0 - 12), WX(b.x + b.r * (1 - lift * 0.4f)), Y(G0 + 12));
                c.drawOval(rect, paint);
            }
            float scale = 1;
            if (b.phase == 5) scale = 1 - 0.3f * easeInCubic(Math.min(1, b.t / 1.6f));
            float sq = Math.max(-0.25f, Math.min(0.25f, b.sq * 0.08f));
            float shakeX = b.phase == 2 ? (float) Math.sin(b.t * 50) * 4 * tellK : 0;
            if (b.phase == 2 && (b.atk == A_HOP)) sq = 0.12f * easeOutCubic(tellK);   // 蹲下蓄力
            c.save();
            c.translate(WX(b.x + shakeX), Y(b.y + (b.ground ? b.r * 0.92f : 0)));
            c.scale(s * scale, s * scale);
            c.scale(1 + sq, 1 - sq);
            c.translate(0, b.ground ? -b.r * 0.92f : 0);
            if (b.phase == 5) c.rotate((float) Math.sin(b.t * 20) * 6);
            float f = b.flash;
            float r = b.r;
            olp.setStrokeWidth(10);
            switch (b.kind) {
                case 0: {   // 铁罐大机器人
                    rect.set(-r * 1.3f, r * 0.05f, -r * 0.7f, r * 0.35f); c.drawRoundRect(rect, 16, 16, olp);
                    c.drawRect(-4, -r * 0.9f - 40, 4, -r * 0.9f, olp);
                    c.drawCircle(0, -r * 0.9f - 44, 14, olp);
                    rect.set(-r, -r * 0.9f, r * 0.9f, r * 0.92f); c.drawRoundRect(rect, 40, 40, olp);
                    paint.setColor(tint(Color.rgb(96, 120, 132), f));
                    c.drawRoundRect(rect, 40, 40, paint);
                    paint.setColor(tint(Color.rgb(120, 144, 156), f));
                    rect.set(-r, -r * 0.9f, r * 0.9f, r * 0.75f); c.drawRoundRect(rect, 40, 40, paint);
                    paint.setColor(tint(Color.rgb(176, 190, 197), f));
                    rect.set(-r * 0.85f, -r * 0.75f, r * 0.75f, -r * 0.45f); c.drawRoundRect(rect, 20, 20, paint);
                    for (int i = -1; i <= 1; i++) { paint.setColor(Color.rgb(84, 110, 122)); c.drawCircle(i * 40, r * 0.6f, 9, paint); }
                    eye(-r * 0.45f, -r * 0.1f, 28, b.angry ? Color.rgb(229, 57, 53) : Color.rgb(0, 172, 193), -1);
                    eye(r * 0.1f, -r * 0.1f, 28, b.angry ? Color.rgb(229, 57, 53) : Color.rgb(0, 172, 193), -1);
                    // 炮口胳膊
                    float glow = b.phase == 2 && b.atk == A_SPREAD ? tellK : 0;
                    paint.setColor(tint(Color.rgb(84, 110, 122), f));
                    rect.set(-r * 1.3f, r * 0.05f, -r * 0.7f, r * 0.35f); c.drawRoundRect(rect, 16, 16, paint);
                    if (glow > 0) { paint.setColor(Color.argb((int) (120 + 120 * glow), 255, 213, 79)); c.drawCircle(-r * 1.3f, r * 0.2f, 10 + 20 * easeOutCubic(glow), paint); }
                    paint.setColor(Color.rgb(84, 110, 122));
                    c.drawRect(-4, -r * 0.9f - 40, 4, -r * 0.9f, paint);
                    paint.setColor(b.phase == 2 && b.atk == A_LOB && ((int) (b.t * 12)) % 2 == 0 ? Color.WHITE : Color.rgb(255, 82, 82));
                    c.drawCircle(0, -r * 0.9f - 44, 14, paint);
                    break;
                }
                case 1: {   // 果冻大王
                    float wob = (float) Math.sin(time * 5) * 6;
                    paint.setColor(tint(Color.rgb(156, 39, 176), f));
                    path.reset();
                    path.moveTo(-r * 1.1f, r * 0.92f);
                    path.cubicTo(-r * 1.2f - wob, -r * 0.4f, -r * 0.6f, -r * 1.05f, 0, -r * 1.05f + wob);
                    path.cubicTo(r * 0.6f, -r * 1.05f, r * 1.2f + wob, -r * 0.4f, r * 1.1f, r * 0.92f);
                    path.close();
                    c.drawPath(path, olp);
                    c.drawPath(path, paint);
                    paint.setColor(Color.argb(90, 255, 255, 255));
                    c.drawCircle(-r * 0.5f, -r * 0.55f, 22, paint);
                    c.drawCircle(-r * 0.25f, -r * 0.75f, 10, paint);
                    // 皇冠
                    paint.setColor(Color.rgb(255, 213, 79));
                    path.reset();
                    float cy = -r * 1.0f + wob;
                    path.moveTo(-50, cy); path.lineTo(-56, cy - 50); path.lineTo(-24, cy - 22); path.lineTo(0, cy - 60); path.lineTo(24, cy - 22); path.lineTo(56, cy - 50); path.lineTo(50, cy); path.close();
                    c.drawPath(path, olp);
                    c.drawPath(path, paint);
                    paint.setColor(Color.argb(150, 255, 255, 255));
                    c.drawCircle(-30, cy - 14, 6, paint);
                    eye(-r * 0.4f, -r * 0.25f, 26, Color.rgb(33, 33, 33), -1);
                    eye(r * 0.15f, -r * 0.25f, 26, Color.rgb(33, 33, 33), -1);
                    // 嘴：出招前慢慢张开
                    float open = b.phase == 2 ? 10 + 40 * easeOutCubic(tellK) : 14;
                    paint.setColor(Color.rgb(74, 20, 140));
                    rect.set(-r * 0.45f, r * 0.1f, r * 0.15f, r * 0.1f + open); c.drawOval(rect, paint);
                    break;
                }
                case 2: {   // 螺旋桨飞艇
                    path.reset(); path.moveTo(r * 1.0f, -r * 0.2f); path.lineTo(r * 1.5f, -r * 0.75f); path.lineTo(r * 1.5f, r * 0.75f); path.lineTo(r * 1.0f, r * 0.2f); path.close();
                    c.drawPath(path, olp);
                    rect.set(-r * 0.5f, r * 0.55f, r * 0.4f, r * 0.95f); c.drawRoundRect(rect, 16, 16, olp);
                    rect.set(-r * 1.25f, -r * 0.7f, r * 1.25f, r * 0.7f); c.drawOval(rect, olp);
                    paint.setColor(tint(Color.rgb(255, 179, 0), f));
                    c.drawOval(rect, paint);
                    paint.setColor(tint(Color.rgb(255, 202, 40), f));
                    rect.set(-r * 1.22f, -r * 0.68f, r * 1.22f, r * 0.5f); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(100, 255, 255, 255));
                    rect.set(-r * 0.8f, -r * 0.6f, r * 0.3f, -r * 0.38f); c.drawOval(rect, paint);
                    paint.setColor(tint(Color.rgb(255, 160, 0), f));
                    rect.set(-r * 1.25f, -r * 0.12f, r * 1.25f, r * 0.12f); c.drawRect(rect, paint);
                    // 尾翼和螺旋桨
                    paint.setColor(Color.rgb(239, 108, 0));
                    path.reset(); path.moveTo(r * 1.0f, -r * 0.2f); path.lineTo(r * 1.5f, -r * 0.75f); path.lineTo(r * 1.5f, r * 0.75f); path.lineTo(r * 1.0f, r * 0.2f); path.close();
                    c.drawPath(path, paint);
                    float pw = (float) Math.abs(Math.sin(time * 28)) * 60;
                    paint.setColor(Color.rgb(84, 110, 122));
                    rect.set(r * 1.55f, -pw, r * 1.65f, pw); c.drawRoundRect(rect, 6, 6, paint);
                    // 吊舱
                    paint.setColor(tint(Color.rgb(120, 144, 156), f));
                    rect.set(-r * 0.5f, r * 0.55f, r * 0.4f, r * 0.95f); c.drawRoundRect(rect, 16, 16, paint);
                    float glow = b.phase == 2 ? tellK : 0;
                    eye(-r * 0.7f, -r * 0.2f, 30, b.angry ? Color.rgb(229, 57, 53) : Color.rgb(33, 33, 33), -1);
                    if (glow > 0) { paint.setColor(Color.argb((int) (90 + 120 * glow), 255, 82, 82)); c.drawCircle(-r * 0.7f, -r * 0.2f, 30 + 16 * easeOutCubic(glow), paint); eye(-r * 0.7f, -r * 0.2f, 30, Color.rgb(229, 57, 53), -1); }
                    break;
                }
                case 3: {   // 齿轮大城堡
                    float spin = b.phase == 2 && b.atk == A_CHARGE ? time * 900 : b.phase == 3 && b.atk == A_CHARGE ? time * 1400 : time * 120;
                    for (int i = -1; i <= 1; i += 2) {   // 轮子
                        c.save(); c.translate(i * r * 0.6f, r * 0.68f); c.rotate(spin);
                        paint.setColor(Color.rgb(55, 71, 79));
                        c.drawCircle(0, 0, 44, paint);
                        paint.setColor(Color.rgb(144, 164, 174));
                        for (int k = 0; k < 4; k++) { c.rotate(45); c.drawRect(-4, -40, 4, 40, paint); }
                        c.restore();
                    }
                    for (int i = 0; i < 4; i++) { rect.set(-r + i * r * 0.55f, -r * 1.15f, -r + i * r * 0.55f + r * 0.32f, -r * 0.9f); c.drawRect(rect, olp); }
                    rect.set(-r, -r * 0.95f, r, r * 0.55f); c.drawRoundRect(rect, 30, 30, olp);
                    paint.setColor(tint(Color.rgb(72, 86, 170), f));
                    c.drawRoundRect(rect, 30, 30, paint);
                    paint.setColor(tint(Color.rgb(92, 107, 192), f));
                    rect.set(-r, -r * 0.95f, r, r * 0.38f); c.drawRoundRect(rect, 30, 30, paint);
                    // 城垛
                    for (int i = 0; i < 4; i++) { rect.set(-r + i * r * 0.55f, -r * 1.15f, -r + i * r * 0.55f + r * 0.32f, -r * 0.9f); c.drawRect(rect, paint); }
                    paint.setColor(tint(Color.rgb(197, 202, 233), f));
                    rect.set(-r * 0.8f, -r * 0.6f, r * 0.6f, -r * 0.05f); c.drawRoundRect(rect, 20, 20, paint);
                    eye(-r * 0.45f, -r * 0.33f, 24, b.angry ? Color.rgb(229, 57, 53) : Color.rgb(0, 172, 193), -1);
                    eye(r * 0.15f, -r * 0.33f, 24, b.angry ? Color.rgb(229, 57, 53) : Color.rgb(0, 172, 193), -1);
                    // 胸口的大齿轮
                    c.save(); c.translate(-r * 0.2f, r * 0.22f); c.rotate(-spin * 0.5f);
                    paint.setColor(Color.rgb(255, 213, 79));
                    for (int k = 0; k < 8; k++) { c.rotate(45); c.drawRect(-7, -34, 7, -22, paint); }
                    c.drawCircle(0, 0, 26, paint);
                    paint.setColor(Color.rgb(255, 160, 0));
                    c.drawCircle(0, 0, 9, paint);
                    c.restore();
                    float glow = b.phase == 2 && b.atk == A_LASER ? tellK : 0;
                    if (glow > 0) { paint.setColor(Color.argb((int) (100 + 140 * glow), 255, 82, 82)); c.drawCircle(-r * 1.0f, r * 0.62f - 40, 8 + 18 * easeOutCubic(glow), paint); }
                    break;
                }
            }
            // 出招前头上弹出「!」
            if (b.phase == 2) {
                float k = easeOutBack(Math.min(1, b.t / 0.3f));
                text.setTextSize(80 * k);
                text.setColor(Color.rgb(255, 82, 82));
                c.drawText("!", 0, -r * 1.2f - 30, text);
            }
            c.restore();
        }

        // ------------------------------------------------------------ HUD

        private float panelW() { return 80 + maxHp * 44 + 70 + 64; }

        /** 玩家面板：固定宽度，「1P」+ 心 + 「×3」+ 武器徽章，数字变化不晃。 */
        private void playerPanel(Canvas c, Player p, float left) {
            float top = 22, hh = 64, wP = panelW();
            ui.panel(c, left, top, left + wP, top + hh, hh / 2, Toon.dark(SUIT[p.id], 0.9f));
            ui.label(c, p.id == 0 ? "1P" : "2P", left + 20, top + 45, 34, Color.WHITE, Toon.dark(SUIT[p.id], 0.55f), Paint.Align.LEFT);
            olp.setStrokeWidth(0.3f);
            for (int i = 0; i < maxHp; i++) {
                boolean full = i < p.hp && !p.out;
                c.save(); c.translate(X0(left + 96 + i * 44), Y0(top + hh / 2 - 2)); c.scale(18 * s, 18 * s);
                c.drawPath(heart, olp);
                paint.setColor(full ? Color.rgb(255, 82, 120) : Color.rgb(255, 220, 228));
                c.drawPath(heart, paint);
                if (full) { paint.setColor(Color.argb(150, 255, 255, 255)); c.drawCircle(-0.4f, -0.3f, 0.17f, paint); }
                c.restore();
            }
            ui.label(c, "×" + Math.max(0, p.lives), left + 80 + maxHp * 44, top + 45, 34, Color.WHITE, Toon.dark(SUIT[p.id], 0.55f), Paint.Align.LEFT);
            float bx = left + wP - hh / 2;
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X0(bx), Y0(top + hh / 2), 25 * s, paint);
            paint.setColor(WEAPON_COLOR[p.weapon]);
            c.drawCircle(X0(bx), Y0(top + hh / 2), 21.5f * s, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawCircle(X0(bx - 8), Y0(top + hh / 2 - 9), 5 * s, paint);
            ui.label(c, WEAPON_BADGE[p.weapon], bx, top + hh / 2 + 10, 28, Color.WHITE, Toon.dark(WEAPON_COLOR[p.weapon], 0.55f), Paint.Align.CENTER);
        }

        private float X0(float x) { return ui.X(x); }
        private float Y0(float y) { return ui.Y(y); }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            playerPanel(c, pl[0], 30);
            float p2x = 30 + panelW() + 16;
            if (pl[1].active) playerPanel(c, pl[1], p2x);
            else if (state == PLAY) {
                String js = p1Pad ? "遥控器按 OK 加入" : "手柄按 A 加入";
                ui.pill(c, p2x, 22, 330, null, js, 0xFF7E8CE0, (joinPulse % 1.6f) < 0.5f ? (joinPulse % 1.6f) / 0.5f : 0);
            }
            ui.pill(c, 1270, 22, 300, "⭐", "得分 " + Math.round(shownScore), 0xFFFF9F43, scorePulse);
            ui.pill(c, 1270, 100, 300, "🏆", "最高 " + best, 0xFFFFB300, 0);
            ui.pill(c, 1076, 22, 178, null, "第 " + (stage + 1) + " 关", 0xFF66BB6A, 0);
            if (baby) ui.pill(c, 30, 100, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            // 大家伙血条：底部居中，血量缓动减少
            if (boss.alive && boss.phase != 0) {
                float bl = 400, br = 1200, bt = 836, bb = 866;
                ui.label(c, BOSS_NAME[boss.kind] + (boss.angry ? " 💢" : ""), 800, 822, 34, Color.WHITE, Ui.INK, Paint.Align.CENTER);
                ui.panel(c, bl, bt, br, bb, 15, 0xFF5D4A52);
                float iw = br - bl - 8;
                paint.setColor(Color.rgb(255, 205, 210));
                rect.set(X0(bl + 4), Y0(bt + 4), X0(bl + 4 + iw * Math.max(0, boss.shownHp / boss.maxHp)), Y0(bb - 4));
                c.drawRoundRect(rect, 11 * s, 11 * s, paint);
                paint.setColor(Color.rgb(255, 82, 120));
                rect.set(X0(bl + 4), Y0(bt + 4), X0(bl + 4 + iw * Math.max(0, boss.hp / boss.maxHp)), Y0(bb - 4));
                c.drawRoundRect(rect, 11 * s, 11 * s, paint);
                paint.setColor(Color.argb(90, 255, 255, 255));
                rect.set(X0(bl + 10), Y0(bt + 6), X0(br - 10), Y0(bt + 12));
                c.drawRoundRect(rect, 3 * s, 3 * s, paint);
            }
            // 关卡开始横幅 / 大家伙来啦横幅：弹进来，停一会，再缩走
            if (bannerT < 2.4f) banner(c, bannerT, 2.4f, "第 " + (stage + 1) + " 关", STAGE_NAME[stage], 0xFF43A047);
            if (bossBannerT < 2.6f) banner(c, bossBannerT, 2.6f, "大家伙来啦！", BOSS_NAME[stage], 0xFFFF5252);
        }

        private void banner(Canvas c, float t, float dur, String a, String b, int color) {
            float k = t < 0.45f ? easeOutBack(t / 0.45f) : t > dur - 0.4f ? 1 - easeInCubic((t - (dur - 0.4f)) / 0.4f) : 1;
            if (k <= 0.01f) return;
            float cy = 300;
            c.save();
            c.scale(0.6f + 0.4f * k, 0.6f + 0.4f * k, X0(800), Y0(cy));
            int al = (int) (255 * Math.min(1, Math.max(0, k)));
            if (al < 250) c.saveLayerAlpha(X0(450), Y0(cy - 100), X0(1150), Y0(cy + 100), al);   // 只在弹进/缩走时用图层
            ui.panel(c, 470, cy - 80, 1130, cy + 80, 40, Color.WHITE);
            ui.title(c, a, 800, cy + 2, 64, color);
            ui.center(c, b, 800, cy + 56, 36, 0xFF8D6E63);
            if (al < 250) c.restore();
            c.restore();
        }

        private void drawCard(Canvas c) {
            int accent = state == OVER ? 0xFF9575CD : state == PAUSE ? 0xFF42A5F5 : 0xFF29B6F6;
            ui.beginCard(c, Math.max(0, cardT) * 0.38f, 1000, 620, accent);
            cardHero.pose = state == CLEAR ? Toon.HAPPY : state == OVER ? Toon.SAD : state == PAUSE ? Toon.SIT : Toon.WAVE;
            cardHero.draw(c, X0(380), Y0(340), 150 * s);
            cardGoo.draw(c, X0(1220), Y0(340), 90 * s);
            String btn;
            String m0 = "▲ 音乐：" + (musicOn ? "开" : "关"), m1 = "▼ 音效：" + (soundOn ? "开" : "关");
            if (state == TITLE) {
                ui.title(c, "泡泡突击队", 800, 250, 80, 0xFF29B6F6);
                int stc = prefs.getInt("stars" + sel + (baby ? "_baby" : ""), 0);
                String sub = (sel > 0 ? "◀ " : "　 ") + "第 " + (sel + 1) + " 关 · " + STAGE_NAME[sel] + (sel < unlocked ? " ▶" : " 　");
                float k = 1 + 0.08f * (float) Math.sin(menuPulse * Math.PI);
                c.save();
                c.scale(k, k, X0(800), Y0(318));
                ui.center(c, sub, 800, 332, 42, 0xFFFF7043);
                c.restore();
                for (int i = 0; i < 3; i++) ui.star(c, 740 + i * 60, 388, 22, i < stc, 0);
                ui.center(c, "遥控器：◀▶ 跑 · ▲ 跳 · 按住 OK 连发（自动瞄准）· ▼ 趴下", 800, 450, 26, 0xFF8D6E63);
                ui.center(c, "手柄：A 跳 · 按住 X 连发 · 方向键瞄准（▲ 朝上 · ▲+◀▶ 斜上）", 800, 488, 26, 0xFF8D6E63);
                ui.center(c, "打气球拿新武器！另一个手柄 / 遥控器按 A 或 OK 一起玩", 800, 526, 26, 0xFF8D6E63);
                btn = "OK 开始";
                ui.button(c, 800, 612, 280, 80, btn, 0xFF4CAF50, 1);
                ui.hints(c, 712, m0, m1, "返回 退出");
            } else if (state == PAUSE) {
                ui.title(c, "暂停", 800, 270, 80, 0xFF42A5F5);
                ui.center(c, "得分 " + score + " · 第 " + (stage + 1) + " 关", 800, 350, 42, 0xFFFF7043);
                ui.button(c, 800, 500, 280, 84, "OK 继续", 0xFF4CAF50, 1);
                ui.hints(c, 690, "◀ 重新开始这一关", m0, m1, "返回 退出");
            } else if (state == CLEAR) {
                ui.title(c, finalWin ? "全部通关，太厉害了！" : "过关啦！", 800, 262, finalWin ? 62 : 80, 0xFFFF9F43);
                ui.stars(c, 800, 365, starsGot, 3, cardAge);
                ui.center(c, score + " 分" + (newRecord ? " · 新纪录！" : ""), 800, 458, 42, 0xFFFF7043);
                ui.center(c, "打败了 " + totalKills + " 个小机器人和果冻怪", 800, 508, 28, 0xFF8D6E63);
                ui.button(c, 800, 595, 300, 84, finalWin ? "OK 回到开始" : "OK 下一关", 0xFF4CAF50, 1);
                ui.hints(c, 700, m0, m1, "返回 选关");
            } else {
                ui.title(c, "差一点点！", 800, 270, 80, 0xFF7E57C2);
                ui.center(c, score + " 分" + (newRecord ? " · 新纪录！" : ""), 800, 360, 46, 0xFFFF7043);
                ui.center(c, "第 " + (stage + 1) + " 关 · 打败了 " + totalKills + " 个小机器人 · 真棒！", 800, 425, 28, 0xFF8D6E63);
                ui.button(c, 800, 540, 300, 84, "OK 再试一次", 0xFF4CAF50, 1);
                ui.hints(c, 690, m0, m1, "返回 选关");
            }
            ui.endCard(c);
        }
    }
}
