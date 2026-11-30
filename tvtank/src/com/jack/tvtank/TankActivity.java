package com.jack.tvtank;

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
import android.os.SystemClock;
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
 * 小坦克保卫战：电视遥控器 / 手柄版坦克游戏（原创地图、画面和音乐）。
 * 方向键移动，OK / A / X 开炮（按住连发）；返回 / B / Start 暂停，暂停时再按返回退出。
 * 双人模式：遥控器（或键盘）控制 1 号黄坦克，手柄控制 2 号绿坦克。
 * 吃星星炮弹升级时坦克外形也跟着升级：1 星炮管更长更粗，2 星加侧装甲 + 大炮塔，3 星双炮管 + 发光描边。
 * 宝宝模式（KidCare.baby()）：敌人更少更慢、开炮更少，8 条命，水晶能挨 3 下（挨打后自动围上钢墙），出生护盾更久。
 */
public class TankActivity extends Activity {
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

    // ---- 手柄十字键 / 左摇杆 → 方向（算作手柄输入）----
    private int padDir = -1;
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
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f)
                dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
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
        private static final int COLS = 21, ROWS = 12;
        private static final int EMPTY = 0, BRICK = 1, STEEL = 2, WATER = 3, GRASS = 4, BASE = 5;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final float TS = 0.82f;                 // 坦克边长（格）
        private static final float TURN_TIME = 0.09f;          // 车身转向动画时长
        private static final int[][] DXY = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        private static final int[][] BASE_WALL = {{9, 10}, {10, 10}, {11, 10}, {9, 11}, {11, 11}};
        private static final int[][] SPAWNS = {{0, 0}, {10, 0}, {20, 0}};
        private static final float[][] P_START = {{7.5f, 11.5f}, {13.5f, 11.5f}};
        private static final int BASE_C = 10, BASE_R = 11;      // 水晶所在格（每张地图都一样）
        private static final int BABY_LIVES = 8, BABY_BASE_HP = 3;
        private static final float UPG_TIME = 0.55f, DOWN_TIME = 0.6f;   // 外形升级 / 降级动画时长
        private static final int BRICK_COLOR = Color.rgb(192, 112, 58), STEEL_COLOR = Color.rgb(176, 190, 197), CRYSTAL = Color.rgb(77, 208, 225);

        private static final String[] MAP_NAMES = {"砖墙迷宫", "钢铁河道", "草丛埋伏", "钢铁堡垒"};
        private static final String[][] MAPS = {
                {".....................", ".BB..BB..BBB..BB..BB.", ".BB..BB...S...BB..BB.", ".BB..BB..BBB..BB..BB.",
                 ".....................", "SS..BBBB.GGG.BBBB..SS", "........GGGGG........", ".BB..BB..BBB..BB..BB.",
                 ".BB..BB.......BB..BB.", ".BB.......B.......BB.", "........BBBBB........", ".........BCB........."},
                {".....................", "..SS....BBBBB....SS..", "..SS.............SS..", "......BB.....BB......",
                 "WWW...BB..S..BB...WWW", ".......GG...GG.......", "BB.WWWWW.....WWWWW.BB", "...........S.........",
                 ".SS..BBB.....BBB..SS.", ".....B.........B.....", "..GG....BBBBB....GG..", ".........BCB........."},
                {".....................", ".GGGG..GGG.GGG..GGGG.", ".GBBG..GBG.GBG..GBBG.", ".GGGG..GGG.GGG..GGGG.",
                 ".....................", "BBB..SS.GGGGG.SS..BBB", "....GGGGG...GGGGG....", ".BB.GBBBG...GBBBG.BB.",
                 ".BB.GGGGG...GGGGG.BB.", "......GG.....GG......", "..GGG...BBBBB...GGG..", "..GGG....BCB....GGG.."},
                {".....................", ".SBS..BBBBBBBBB..SBS.", ".B.B...........B.B...", ".SBS..SS.S.S.SS..SBS.",
                 "......B.......B......", "BBBBB...SSSSS...BBBBB", "....B...B...B...B....", ".WW.B.BBB...BBB.B.WW.",
                 ".WW...............WW.", "..SBBS..B...B..SBBS..", "........BBBBB........", ".........BCB........."},
        };

        static final class Tank {
            boolean player; int who;           // who：玩家 0/1
            int type;                          // 敌人：0 普通 1 快速 2 重甲
            float x, y; int dir;
            int hp; float speed;
            float fireCd, aiT, spawnT, shieldT, flash, tread;
            boolean carrier, blocked;
            // 以下只管画面：转向角度缓动、对齐半格时的滑动偏移、出生弹出、开炮后坐、起步 / 刹车的挤压回弹
            float angFrom, turnT = 1, vox, voy, spawnMax = 1, appear, recoil, sq, sqV, moveT, shieldAge;
            boolean moving;
        }
        static final class Bullet { float x, y; int dir; float speed; boolean mine; int who; int power; float travel; }
        static final class Item { float x, y, t; int type; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; }
        static final class Ctrl { final boolean[] held = new boolean[4]; int last = -1; boolean fire; }
        static final class Pop { float x, y, age, life; String s; int color; }                          // 飘字
        static final class Ring { float x, y, age, life, r0, r1, width; int color; boolean fill; }        // 冲击波 / 闪光
        static final class Shard { float x, y, vx, vy, rot, vr, size, life, max; int color; }             // 墙被打碎的碎块

        private static final String[] ITEM_LABEL = {"星", "盾", "停", "铲", "命", "炸", "枪"};
        private static final String[] ITEM_NAME = {"炮弹升级", "无敌护盾", "定住敌人", "钢墙护家", "生命 +1", "全屏炸弹", "直接满级"};
        private static final int[] ITEM_COLOR = {Color.rgb(255, 202, 40), Color.rgb(79, 195, 247), Color.rgb(149, 117, 205),
                Color.rgb(141, 110, 99), Color.rgb(240, 98, 146), Color.rgb(239, 83, 80), Color.rgb(255, 143, 0)};

        private final int[][] tile = new int[ROWS][COLS];
        private final int[][] brickHp = new int[ROWS][COLS];
        private final float[][] tileAge = new float[ROWS][COLS];   // 墙块出现以来的秒数（铲子换墙时弹出来）
        private final float[][] tileHit = new float[ROWS][COLS];   // 墙块被打中的白光
        private final ArrayList<Tank> tanks = new ArrayList<>();
        private final ArrayList<Bullet> bullets = new ArrayList<>();
        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Ring> rings = new ArrayList<>();
        private final ArrayList<Shard> shards = new ArrayList<>();
        private final Ctrl[] ctrl = {new Ctrl(), new Ctrl()};
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui = new Ui();
        private final Toon kid = new Toon();   // 卡片上的小吉祥物：戴头盔的小坦克兵
        private final float[] modeK = new float[2];
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";   // 宝宝模式单独记最高分

        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;

        private int state = TITLE;
        private boolean twoPlayer;
        private int level = 1, score, best;
        private boolean newRecord;
        private final int[] lives = new int[2], star = new int[2];
        private final float[] respawnT = new float[2];
        private int toSpawn, spawnedCount, spawnIdx;
        private float spawnTimer, freezeT, shovelT, clearT, baseDeadT;
        private boolean baseAlive = true;
        private int baseHp = 1;                    // 宝宝模式水晶能挨好几下
        private float baseHitT = 9;                // 水晶挨打后的时间（抖动 + 少一颗心的动画）

        // 玩家坦克外形等级（跟着 star[] 走，按玩家记，坦克被打掉重生后也接得上）
        private final float[] lookFrom = new float[2], lookTo = new float[2], lookT = {1, 1};
        private final boolean[] lookUp = new boolean[2], lookPendingDown = new boolean[2];
        private final float[] upgT = {9, 9};       // 刚升级后的时间：白闪、缩放弹出、星星圈

        // 动画计时
        private float cardT, shownScore, scorePulse, shake, flash, bannerT = 9, menuPulse;
        private int flashColor = Color.RED, pulsedScore;
        private final float[] lifePulse = new float[2];
        private final int[] pulsedLife = new int[2];

        private long lastFrame;
        private boolean frameScheduled;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("tank", Context.MODE_PRIVATE);
            tuneAll();   // 面板一打开就列全
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            twoPlayer = prefs.getBoolean("two", false);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字：分数变化时顶栏不晃
            kid.hat = Toon.HAT_HELMET; kid.hatColor = 0xFF66BB6A; kid.shirt = 0xFFFFCA28; kid.pants = 0xFF5D4037;
            kid.shoes = 0xFF37474F; kid.rebuild();
            kid.holding = true; kid.aim = 70;
            kid.hand = new Toon.Hand() {   // 举着一面小旗
                @Override public void draw(Canvas c, Paint p) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Toon.OUTLINE);
                    c.drawRoundRect(-4, -6, 84, 6, 6, 6, p);
                    c.drawRoundRect(52, 2, 86, 46, 6, 6, p);
                    p.setColor(0xFFBCAAA4);
                    c.drawRoundRect(0, -2.5f, 80, 2.5f, 3, 3, p);
                    p.setColor(0xFFEF5350);
                    c.drawRoundRect(56, 6, 82, 42, 4, 4, p);
                    p.setColor(Color.argb(130, 255, 255, 255));
                    c.drawRect(60, 10, 78, 16, p);
                }
            };
            setFocusable(true);
            loadMap(0);
        }

        // ------------------------------------------------------------ 地图与流程

        private void loadMap(int idx) {
            String[] m = MAPS[idx % MAPS.length];
            for (int r = 0; r < ROWS; r++)
                for (int c = 0; c < COLS; c++) {
                    char ch = m[r].charAt(c);
                    tile[r][c] = ch == 'B' ? BRICK : ch == 'S' ? STEEL : ch == 'W' ? WATER : ch == 'G' ? GRASS : ch == 'C' ? BASE : EMPTY;
                    brickHp[r][c] = 2;
                    tileAge[r][c] = 9; tileHit[r][c] = 0;
                }
        }

        /** 调参面板：家长可调的参数（都是在原有数值上乘倍数 / 加减，宝宝模式照样生效）。 */
        private static float tEnemySpeed() { return Tune.f("enemy_speed", "敌人速度", 1f, 0.5f, 1.6f, 0.1f); }
        private static float tEnemyFire() { return Tune.f("enemy_fire", "敌人开炮间隔", 1f, 0.5f, 2f, 0.1f); }
        private static float tEnemyCount() { return Tune.f("enemy_count", "每关敌人数量", 1f, 0.5f, 1.5f, 0.1f); }
        private static float tSpawnGap() { return Tune.f("spawn_gap", "敌人出现间隔", 1f, 0.5f, 2f, 0.1f); }
        private static float tMySpeed() { return Tune.f("my_speed", "我的坦克速度", 1f, 0.7f, 1.5f, 0.1f); }
        private static int tExtraLives() { return Tune.i("extra_lives", "多给几条命", 0, -3, 5); }
        private static void tuneAll() { tEnemySpeed(); tEnemyFire(); tEnemyCount(); tSpawnGap(); tMySpeed(); tExtraLives(); }

        private void newGame() {
            tuneAll();
            level = 1; score = 0; newRecord = false;
            int startLives = (baby ? BABY_LIVES : 5) + tExtraLives();
            lives[0] = startLives; lives[1] = twoPlayer ? startLives : 0;
            star[0] = star[1] = 0;
            for (int p = 0; p < 2; p++) {   // 外形直接回到 0 级，不播动画
                lookFrom[p] = lookTo[p] = 0; lookT[p] = 1; lookPendingDown[p] = false; upgT[p] = 9;
            }
            shownScore = 0; pulsedScore = 0;
            startLevel();
            for (int p = 0; p < 2; p++) pulsedLife[p] = lives[p] * 10 + star[p];
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void startLevel() {
            loadMap(level - 1);
            tanks.clear(); bullets.clear(); items.clear(); bits.clear();
            pops.clear(); rings.clear(); shards.clear();
            baseAlive = true; baseDeadT = 0;
            baseHp = baby ? BABY_BASE_HP : 1; baseHitT = 9;
            freezeT = 0; shovelT = 0; clearT = 0;
            toSpawn = baby ? Math.min(16, 6 + level) : Math.min(30, 10 + level * 2);   // 宝宝模式敌人少一半
            toSpawn = Math.max(2, Math.round(toSpawn * tEnemyCount()));
            spawnedCount = 0; spawnIdx = 0; spawnTimer = 1.0f;
            for (int p = 0; p < 2; p++) {
                respawnT[p] = 0;
                if (lives[p] > 0) spawnPlayer(p);
            }
            bannerT = 0;   // “第 N 关”横幅
            state = PLAY;
            lastFrame = 0;
            kick();
        }

        private void spawnPlayer(int p) {
            Tank t = new Tank();
            t.player = true; t.who = p;
            t.x = P_START[p][0]; t.y = P_START[p][1]; t.dir = 0;
            t.hp = 1; t.speed = 2.7f; t.shieldT = baby ? 6 : 3; t.spawnT = 0.6f;   // 宝宝模式出生护盾 6 秒
            t.spawnMax = t.spawnT; t.angFrom = 0;
            tanks.add(t);
        }

        private Tank playerTank(int p) {
            for (Tank t : tanks) if (t.player && t.who == p) return t;
            return null;
        }

        private int maxOnField() {
            if (baby) return Math.min(3, 2 + (level - 1) / 3);   // 宝宝模式场上最多 2~3 辆
            return Math.min(6, 4 + (level - 1) / 2);
        }

        private void spawnEnemy() {
            int enemiesOnField = 0;
            for (Tank t : tanks) if (!t.player) enemiesOnField++;
            if (enemiesOnField >= maxOnField()) return;
            for (int tries = 0; tries < 3; tries++) {
                int[] sp = SPAWNS[(spawnIdx + tries) % 3];
                float sx = sp[0] + 0.5f, sy = sp[1] + 0.5f;
                if (blockedByTank(null, sx, sy)) continue;
                Tank t = new Tank();
                t.player = false;
                float r = random.nextFloat();
                float armored = baby ? Math.min(0.12f, 0.04f + level * 0.02f) : Math.min(0.35f, 0.08f + level * 0.04f);
                float fast = baby ? 0.12f : 0.22f;
                t.type = r < armored ? 2 : r < armored + fast ? 1 : 0;
                t.hp = t.type == 2 ? (baby ? 2 : 3) : 1;
                t.speed = t.type == 1 ? 2.6f : t.type == 2 ? 1.2f : 1.5f;
                if (baby) t.speed *= 0.65f;   // 宝宝模式敌人慢吞吞
                t.x = sx; t.y = sy; t.dir = 2;
                t.spawnT = 0.9f;
                t.spawnMax = t.spawnT; t.angFrom = 180;
                t.fireCd = (1.2f + random.nextFloat()) * (baby ? 2 : 1);
                spawnedCount++;
                t.carrier = spawnedCount % 4 == 0;
                tanks.add(t);
                toSpawn--;
                spawnIdx = (spawnIdx + tries + 1) % 3;
                return;
            }
        }

        private void gameOver() {
            if (state == OVER) return;
            state = OVER;
            cardT = baseAlive ? -0.12f : 0;   // 坦克全没了时先看一眼爆炸，再弹结算
            if (music != null) music.pause();
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            sound(Sfx.OVER);
        }

        void onLeave() {
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            for (Ctrl c : ctrl) { java.util.Arrays.fill(c.held, false); c.last = -1; c.fire = false; }
            if (music != null) music.pause();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                for (Ctrl c : ctrl) { java.util.Arrays.fill(c.held, false); c.last = -1; c.fire = false; }
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                invalidate();
                return false;
            }
            return true;
        }

        private int who(boolean pad) { return twoPlayer && pad ? 1 : 0; }

        private static int dirOf(int keyCode) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: return 3;
                default: return -1;
            }
        }

        private static boolean isFire(int keyCode) {
            return keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A
                    || keyCode == KeyEvent.KEYCODE_BUTTON_X || keyCode == KeyEvent.KEYCODE_BUTTON_Y
                    || keyCode == KeyEvent.KEYCODE_BUTTON_R1 || keyCode == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int keyCode, int repeat, boolean pad) {
            int d = dirOf(keyCode);
            boolean fire = isFire(keyCode);
            if (d < 0 && !fire) return false;
            if (state == PLAY) {
                Ctrl c = ctrl[who(pad)];
                if (d >= 0) { c.held[d] = true; c.last = d; }
                if (fire) c.fire = true;
                kick();
                return true;
            }
            if (repeat > 0) return true;
            if (fire) {
                switch (state) {
                    case OVER:
                        if (cardT < 0.12f) break;   // 结算卡片还没弹出来，防止按住开炮时误开新局
                        newGame(); break;
                    case TITLE: newGame(); break;
                    case PAUSE:
                        state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                        kick();
                        break;
                    case CLEAR:
                        level++;
                        for (int p = 0; p < 2; p++) if (lives[p] <= 0 && twoPlayer && lives[1 - p] > 1) { lives[p] = 1; lives[1 - p]--; }
                        startLevel(); sound(Sfx.START);
                        if (musicOn && music != null) music.resume();
                        break;
                }
            } else if (d == 0) toggleMusic();
            else if (d == 2) toggleSound();
            else if (state == TITLE || state == OVER) {
                twoPlayer = !twoPlayer;
                prefs.edit().putBoolean("two", twoPlayer).apply();
                sound(Sfx.CLICK);
                menuPulse = 1;   // 选项那一行弹一下
                kid.poke();
            } else if (state == PAUSE && d == 3) newGame();
            invalidate();
            kick();
            return true;
        }

        boolean keyUp(int keyCode, boolean pad) {
            int d = dirOf(keyCode);
            Ctrl c = ctrl[who(pad)];
            if (d >= 0) {
                c.held[d] = false;
                if (c.last == d) { c.last = -1; for (int i = 0; i < 4; i++) if (c.held[i]) c.last = i; }
                return true;
            }
            if (isFire(keyCode)) { c.fire = false; return true; }
            return false;
        }

        private void toggleMusic() { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); }

        private void toggleSound() { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); }

        // ------------------------------------------------------------ 帧循环

        private void kick() {
            if (!frameScheduled) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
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
        public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0 : Math.min(0.033f, (frameTimeNanos - lastFrame) / 1e9f);
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时暂停
            lastFrame = frameTimeNanos;
            update(dt);
            invalidate();
            if (state == PLAY || animating()) kick();   // 菜单画面静止时不再耗电（动画播完才停）
            else lastFrame = 0;
        }

        /** 还有动画没播完（卡片弹出、碎片、飘字、震屏……），帧循环就继续跑。 */
        private boolean animating() {
            return cardT < 4 || !bits.isEmpty() || !pops.isEmpty() || !rings.isEmpty() || !shards.isEmpty()
                    || shake > 0 || flash > 0 || scorePulse > 0 || menuPulse > 0 || lifePulse[0] > 0 || lifePulse[1] > 0
                    || shownScore != score;
        }

        // ------------------------------------------------------------ 碰撞

        private boolean solid(int c, int r) {
            if (c < 0 || c >= COLS || r < 0 || r >= ROWS) return true;
            int t = tile[r][c];
            return t == BRICK || t == STEEL || t == WATER || t == BASE;
        }

        private boolean hitsTiles(float x, float y) {
            float h = TS / 2;
            int c0 = (int) Math.floor(x - h), c1 = (int) Math.floor(x + h - 0.001f);
            int r0 = (int) Math.floor(y - h), r1 = (int) Math.floor(y + h - 0.001f);
            for (int r = r0; r <= r1; r++) for (int c = c0; c <= c1; c++) if (solid(c, r)) return true;
            return false;
        }

        private boolean blockedByTank(Tank self, float x, float y) {
            for (Tank o : tanks) {
                if (o == self) continue;
                if (Math.abs(o.x - x) < TS && Math.abs(o.y - y) < TS) return true;
            }
            return false;
        }

        private boolean canBe(Tank t, float x, float y) { return !hitsTiles(x, y) && !blockedByTank(t, x, y); }

        /** 转向时把另一个坐标对齐到半格，方便钻过一格宽的路口。 */
        private void turn(Tank t, int d) {
            if (d == t.dir) return;
            float x0 = t.x, y0 = t.y;
            if ((d % 2) != (t.dir % 2)) {
                if (d % 2 == 1) { float sy = Math.round(t.y * 2) / 2f; if (Math.abs(sy - t.y) < 0.35f && canBe(t, t.x, sy)) t.y = sy; }
                else { float sx = Math.round(t.x * 2) / 2f; if (Math.abs(sx - t.x) < 0.35f && canBe(t, sx, t.y)) t.x = sx; }
            }
            // 画面上：对齐半格的那一下改成很快地滑过去，车身转向也缓动过去（判定位置照旧立刻生效）
            t.vox += x0 - t.x; t.voy += y0 - t.y;
            t.angFrom = tankAngle(t); t.turnT = 0;
            t.dir = d;
        }

        private boolean step(Tank t, float dist) {
            float nx = t.x + DXY[t.dir][0] * dist, ny = t.y + DXY[t.dir][1] * dist;
            if (canBe(t, nx, ny)) { t.x = nx; t.y = ny; t.tread += dist; return true; }
            return false;
        }

        /** 记录这一帧有没有在走：起步时车身往前一伸，刹住时压扁再弹回。 */
        private void setMoving(Tank t, boolean m, float dt) {
            if (m && !t.moving) t.sqV -= 1.0f;
            else if (!m && t.moving) t.sqV += 0.6f + 1.2f * Math.min(1, t.moveT / 0.3f);
            t.moveT = m ? t.moveT + dt : 0;
            t.moving = m;
        }

        // ------------------------------------------------------------ 更新

        private void update(float dt) {
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next();
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vx *= 0.95f; b.vy *= 0.95f;
                if (b.life <= 0) it.remove();
            }
            for (Iterator<Shard> it = shards.iterator(); it.hasNext(); ) {
                Shard s = it.next();
                s.life -= dt; s.x += s.vx * dt; s.y += s.vy * dt; s.rot += s.vr * dt;
                float f = Math.max(0, 1 - dt * 4); s.vx *= f; s.vy *= f; s.vr *= f;   // 越飞越慢
                if (s.life <= 0) it.remove();
            }
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Ring> it = rings.iterator(); it.hasNext(); ) { Ring r = it.next(); r.age += dt; if (r.age >= r.life) it.remove(); }
            for (int r = 0; r < ROWS; r++)
                for (int c = 0; c < COLS; c++) {
                    if (tileAge[r][c] < 9) tileAge[r][c] += dt;
                    if (tileHit[r][c] > 0) tileHit[r][c] = Math.max(0, tileHit[r][c] - dt * 6);
                }
            // 动画计时（菜单里也要走，卡片才能弹出来）
            cardT = Math.min(10, cardT + dt);
            for (int m = 0; m < 2; m++) modeK[m] = Ui.approach(modeK[m], (m == 1) == twoPlayer ? 1 : 0, 14, dt);
            kid.pose = state == CLEAR ? Toon.HAPPY : state == OVER ? Toon.SAD : state == PAUSE ? Toon.THINK : Toon.WAVE;
            kid.update(dt);
            shake = Math.max(0, shake - dt);
            flash = Math.max(0, flash - dt * 2);
            menuPulse = Math.max(0, menuPulse - dt * 4);
            bannerT += dt;
            if (score != pulsedScore) { pulsedScore = score; scorePulse = 1; }
            scorePulse = Math.max(0, scorePulse - dt * 4);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            baseHitT += dt;
            for (int p = 0; p < 2; p++) {
                lookT[p] = Math.min(1, lookT[p] + dt / (lookUp[p] ? UPG_TIME : DOWN_TIME));
                upgT[p] += dt;
                int v = lives[p] * 10 + star[p];
                if (v != pulsedLife[p]) { pulsedLife[p] = v; lifePulse[p] = 1; }
                lifePulse[p] = Math.max(0, lifePulse[p] - dt * 4);
            }
            if (state != PLAY) return;

            if (freezeT > 0) freezeT -= dt;
            if (shovelT > 0) { shovelT -= dt; if (shovelT <= 0) setBaseWall(BRICK); }

            // 刷敌人
            if (toSpawn > 0) {
                spawnTimer -= dt;
                if (spawnTimer <= 0) { spawnTimer = Math.max(1.2f, 2.6f - level * 0.1f) * (baby ? 1.6f : 1) * tSpawnGap(); spawnEnemy(); }
            }
            // 玩家复活
            for (int p = 0; p < 2; p++) {
                if (respawnT[p] > 0) {
                    respawnT[p] -= dt;
                    if (respawnT[p] <= 0 && lives[p] > 0 && playerTank(p) == null) {
                        if (blockedByTank(null, P_START[p][0], P_START[p][1])) respawnT[p] = 0.3f;
                        else spawnPlayer(p);
                    }
                }
            }

            for (Tank t : new ArrayList<>(tanks)) {
                // 画面动画：转向、滑动偏移衰减、后坐回位、挤压弹簧
                t.turnT = Math.min(1, t.turnT + dt / TURN_TIME);
                float decay = Math.min(1, dt * 22);
                t.vox -= t.vox * decay; t.voy -= t.voy * decay;
                t.recoil = Math.max(0, t.recoil - dt * 7);
                float acc = -260 * t.sq - 16 * t.sqV;
                t.sqV += acc * dt; t.sq += t.sqV * dt;
                t.shieldAge += dt;
                if (t.flash > 0) t.flash -= dt;
                if (t.shieldT > 0) t.shieldT -= dt;
                if (t.spawnT > 0) {
                    t.spawnT -= dt;
                    if (t.spawnT <= 0) ring(t.x, t.y, 0.2f, 0.9f, 0.3f, 0.06f, Color.WHITE, false);   // 出生时一圈白光
                    continue;
                }
                t.appear = Math.min(1, t.appear + dt / 0.3f);
                if (t.player && lookPendingDown[t.who]) {   // 丢命后星级降了：重生出来再缩回低一级的样子
                    lookPendingDown[t.who] = false;
                    lookFrom[t.who] = lookTo[t.who]; lookTo[t.who] = star[t.who];
                    lookT[t.who] = 0; lookUp[t.who] = false;
                }
                if (t.fireCd > 0) t.fireCd -= dt;
                if (t.player) updatePlayer(t, dt);
                else if (freezeT <= 0) updateEnemy(t, dt);
            }

            updateBullets(dt);

            for (Iterator<Item> it = items.iterator(); it.hasNext(); ) {
                Item i = it.next();
                i.t += dt;
                if (i.t > 14) { it.remove(); continue; }
                for (Tank t : tanks) {
                    if (t.player && t.spawnT <= 0 && Math.abs(t.x - i.x) < 0.8f && Math.abs(t.y - i.y) < 0.8f) {
                        takeItem(t, i.type);
                        ring(i.x, i.y, 0.3f, 1.4f, 0.4f, 0.08f, ITEM_COLOR[i.type], false);
                        pop(i.x, i.y - 0.4f, ITEM_NAME[i.type] + " +500", ITEM_COLOR[i.type]);
                        it.remove(); break;
                    }
                }
            }

            if (!baseAlive) {
                baseDeadT -= dt;
                if (baseDeadT <= 0) gameOver();
                return;
            }
            boolean anyPlayer = false;
            for (int p = 0; p < 2; p++) if (lives[p] > 0 || playerTank(p) != null) anyPlayer = true;
            if (!anyPlayer) { gameOver(); return; }

            boolean enemiesLeft = toSpawn > 0;
            for (Tank t : tanks) if (!t.player) enemiesLeft = true;
            if (!enemiesLeft) {
                clearT += dt;
                if (clearT > 1.8f) {
                    state = CLEAR;
                    cardT = 0;
                    score += 1000;
                    if (score > best) best = score;
                    if (music != null) music.pause();
                    sound(Sfx.CLEAR);
                }
            }
        }

        private void updatePlayer(Tank t, float dt) {
            Ctrl c = ctrl[t.who];
            int d = c.last;
            boolean moved = false;
            if (d >= 0) {
                turn(t, d);
                moved = step(t, t.speed * tMySpeed() * dt);
            }
            setMoving(t, moved, dt);
            if (c.fire && t.fireCd <= 0) {
                int mine = 0;
                for (Bullet b : bullets) if (b.mine && b.who == t.who) mine++;
                if (mine < (star[t.who] >= 2 ? 2 : 1)) { fire(t); t.fireCd = 0.22f; }
            }
        }

        private void updateEnemy(Tank t, float dt) {
            t.aiT -= dt;
            if (t.aiT <= 0 || t.blocked) {
                t.blocked = false;
                int d = chooseDir(t);
                turn(t, d);
                t.aiT = 0.8f + random.nextFloat() * 1.8f;
            }
            boolean moved = step(t, t.speed * tEnemySpeed() * dt);
            if (!moved) t.blocked = true;
            setMoving(t, moved, dt);
            if (t.fireCd <= 0) {
                fire(t);
                t.fireCd = Math.max(0.9f, 2.2f - level * 0.08f) * (0.7f + random.nextFloat() * 0.8f) * (baby ? 2.2f : 1) * tEnemyFire();
            }
        }

        private int toward(Tank t, float tx, float ty) {
            float dx = tx - t.x, dy = ty - t.y;
            if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? 1 : 3;
            return dy > 0 ? 2 : 0;
        }

        private int chooseDir(Tank t) {
            float r = random.nextFloat();
            int d;
            if (r < (baby ? 0.2f : 0.35f)) d = toward(t, 10.5f, 11.5f);   // 冲水晶（宝宝模式少冲一点）
            else if (r < 0.55f) {                                     // 追最近的玩家
                Tank best = null; float bd = 1e9f;
                for (Tank o : tanks) if (o.player) { float dd = Math.abs(o.x - t.x) + Math.abs(o.y - t.y); if (dd < bd) { bd = dd; best = o; } }
                d = best != null ? toward(t, best.x, best.y) : random.nextInt(4);
            } else d = random.nextInt(4);
            // 这个方向一步都走不了就换一个能走的
            for (int k = 0; k < 4; k++) {
                int dd = (d + k) % 4;
                if (canBe(t, t.x + DXY[dd][0] * 0.05f, t.y + DXY[dd][1] * 0.05f)) return dd;
            }
            return d;
        }

        private void fire(Tank t) {
            Bullet b = new Bullet();
            b.dir = t.dir;
            b.x = t.x + DXY[t.dir][0] * 0.5f; b.y = t.y + DXY[t.dir][1] * 0.5f;
            b.mine = t.player; b.who = t.who;
            b.power = t.player ? star[t.who] : 0;
            b.speed = t.player ? (star[t.who] >= 1 ? 11f : 8.5f) : Math.min(7f, 4.8f + level * 0.25f) * (baby ? 0.7f : 1);
            bullets.add(b);
            t.recoil = 1;   // 炮管往回一缩
            ring(t.x + DXY[t.dir][0] * 0.62f, t.y + DXY[t.dir][1] * 0.62f, 0.05f, 0.26f, 0.12f, 0, Color.rgb(255, 241, 118), true);   // 炮口火光
            if (t.player) sound(Sfx.SHOOT);
        }

        private void updateBullets(float dt) {
            for (Iterator<Bullet> it = bullets.iterator(); it.hasNext(); ) {
                Bullet b = it.next();
                float dist = b.speed * dt;
                b.travel += dist;
                int steps = Math.max(1, (int) Math.ceil(dist / 0.1f));
                boolean dead = false;
                for (int s = 0; s < steps && !dead; s++) {
                    b.x += DXY[b.dir][0] * dist / steps;
                    b.y += DXY[b.dir][1] * dist / steps;
                    dead = bulletHits(b);
                }
                if (dead) it.remove();
            }
            // 子弹互相抵消
            for (int i = 0; i < bullets.size(); i++)
                for (int j = i + 1; j < bullets.size(); j++) {
                    Bullet a = bullets.get(i), c = bullets.get(j);
                    if (a.mine != c.mine && Math.abs(a.x - c.x) < 0.25f && Math.abs(a.y - c.y) < 0.25f) {
                        bullets.remove(j); bullets.remove(i);
                        burst(a.x, a.y, 6, Color.rgb(255, 238, 88), 0.06f);
                        ring(a.x, a.y, 0.05f, 0.45f, 0.25f, 0.05f, Color.rgb(255, 238, 88), false);
                        i--;
                        break;
                    }
                }
        }

        /** 砖块挨一炮：打穿就碎成几块飞出去，没打穿就闪一下白光。判定和原来一样。 */
        private void damageBrick(int c, int r, Bullet b) {
            if (b.power >= 3 || --brickHp[r][c] <= 0) { tile[r][c] = EMPTY; shatter(c, r, BRICK_COLOR, b.dir); }
            else tileHit[r][c] = 1;
        }

        /** 处理子弹在当前位置碰到的东西，返回子弹是否消失。 */
        private boolean bulletHits(Bullet b) {
            int c = (int) Math.floor(b.x), r = (int) Math.floor(b.y);
            if (c < 0 || c >= COLS || r < 0 || r >= ROWS) {
                sound(Sfx.STEEL);
                ring(Math.max(0, Math.min(COLS, b.x)), Math.max(0, Math.min(ROWS, b.y)), 0.05f, 0.35f, 0.2f, 0.05f, Color.WHITE, false);
                return true;
            }
            int t = tile[r][c];
            if (t == BRICK) {
                damageBrick(c, r, b);
                burst(b.x, b.y, 8, BRICK_COLOR, 0.07f);
                sound(Sfx.BRICK);
                // 同时打到并排的另一块砖（子弹有宽度）
                int pc = c + (b.dir % 2 == 0 ? (b.x - c < 0.5f ? -1 : 1) : 0);
                int pr = r + (b.dir % 2 == 1 ? (b.y - r < 0.5f ? -1 : 1) : 0);
                if ((pc != c || pr != r) && pc >= 0 && pc < COLS && pr >= 0 && pr < ROWS && tile[pr][pc] == BRICK
                        && Math.abs((b.dir % 2 == 0 ? b.x - (pc + 0.5f) : b.y - (pr + 0.5f))) < 0.65f) {
                    damageBrick(pc, pr, b);
                }
                return true;
            }
            if (t == STEEL) {
                if (b.power >= 3) {
                    tile[r][c] = EMPTY; burst(b.x, b.y, 10, STEEL_COLOR, 0.07f); sound(Sfx.BRICK);
                    shatter(c, r, STEEL_COLOR, b.dir);
                } else {
                    sound(Sfx.STEEL);
                    tileHit[r][c] = 1;
                    ring(b.x, b.y, 0.05f, 0.3f, 0.18f, 0.05f, Color.WHITE, false);   // 打在钢板上溅个火星
                }
                return true;
            }
            if (t == BASE) {
                if (!b.mine && baseAlive && baseHp > 1) {   // 宝宝模式：水晶还有心，掉一颗，自动围上钢墙
                    baseHp--;
                    baseHitT = 0;
                    burst(c + 0.5f, r + 0.5f, 16, CRYSTAL, 0.08f);
                    ring(c + 0.5f, r + 0.5f, 0.3f, 1.8f, 0.45f, 0.1f, CRYSTAL, false);
                    pop(c + 0.5f, r - 0.6f, "小心水晶！", CRYSTAL);
                    shake = Math.max(shake, 0.35f); flash = 0.5f; flashColor = Color.rgb(255, 167, 38);
                    shovelT = Math.max(shovelT, 10); setBaseWall(STEEL);
                    sound(Sfx.BOOM);
                } else if (!b.mine && baseAlive) {        // 只有敌人的炮弹会打坏水晶
                    baseHp = 0;
                    baseHitT = 0;
                    baseAlive = false;
                    baseDeadT = 1.6f;
                    burst(c + 0.5f, r + 0.5f, 40, CRYSTAL, 0.12f);
                    shatter(c, r, CRYSTAL, b.dir);
                    shatter(c, r, Color.rgb(224, 247, 250), (b.dir + 2) % 4);
                    ring(c + 0.5f, r + 0.5f, 0.3f, 1.6f, 0.3f, 0, Color.WHITE, true);
                    ring(c + 0.5f, r + 0.5f, 0.4f, 4f, 0.8f, 0.18f, CRYSTAL, false);
                    shake = 0.8f; flash = 1; flashColor = Color.rgb(229, 57, 53);   // 基地被打：震屏 + 红闪
                    sound(Sfx.BIG_BOOM);
                }
                return true;
            }
            for (Iterator<Tank> it = tanks.iterator(); it.hasNext(); ) {
                Tank k = it.next();
                if (k.spawnT > 0 || k.player == b.mine) continue;
                if (Math.abs(k.x - b.x) < TS / 2 + 0.05f && Math.abs(k.y - b.y) < TS / 2 + 0.05f) {
                    if (k.player) {
                        if (k.shieldT > 0) {
                            ring(b.x, b.y, 0.05f, 0.35f, 0.2f, 0.05f, Color.rgb(129, 212, 250), false);
                            return true;
                        }
                        it.remove();
                        killPlayer(k);
                    } else {
                        k.hp--; k.flash = 0.15f;
                        k.vox += DXY[b.dir][0] * 0.1f; k.voy += DXY[b.dir][1] * 0.1f;   // 被打得往后一顶（只是画面）
                        if (k.carrier) { k.carrier = false; dropItem(); }
                        if (k.hp <= 0) {
                            it.remove();
                            int pts = k.type == 2 ? 400 : k.type == 1 ? 200 : 100;
                            score += pts;
                            if (score > best) best = score;
                            burst(k.x, k.y, 26, Color.rgb(255, 167, 38), 0.1f);
                            explode(k.x, k.y, Color.rgb(255, 167, 38), 1);
                            pop(k.x, k.y - 0.3f, "+" + pts, Color.rgb(255, 241, 118));
                            sound(Sfx.BOOM);
                        } else {
                            ring(b.x, b.y, 0.05f, 0.4f, 0.2f, 0.06f, Color.WHITE, false);
                            sound(Sfx.STEEL);
                        }
                    }
                    return true;
                }
            }
            return false;
        }

        private void killPlayer(Tank k) {
            int p = k.who;
            int color = p == 0 ? Color.rgb(255, 202, 40) : Color.rgb(102, 187, 106);
            burst(k.x, k.y, 34, color, 0.12f);
            explode(k.x, k.y, color, 1.3f);
            shake = Math.max(shake, 0.35f);
            sound(Sfx.HURT);
            lives[p]--;
            int old = star[p];
            star[p] = Math.max(0, star[p] - 1);
            if (star[p] < old) lookPendingDown[p] = true;   // 重生后再播缩回去的动画
            if (lives[p] > 0) respawnT[p] = baby ? 1.0f : 1.6f;
        }

        private void dropItem() {
            for (int tries = 0; tries < 60; tries++) {
                int c = 1 + random.nextInt(COLS - 2), r = 1 + random.nextInt(ROWS - 3);
                if (tile[r][c] == EMPTY || tile[r][c] == GRASS) {
                    Item i = new Item();
                    i.x = c + 0.5f; i.y = r + 0.5f;
                    float x = random.nextFloat();
                    i.type = x < 0.26f ? 0 : x < 0.33f ? 6 : x < 0.48f ? 1 : x < 0.62f ? 2 : x < 0.76f ? 3 : x < 0.88f ? 4 : 5;   // 6 = 枪：稀有，吃了直接 3 星
                    items.add(i);
                    sound(Sfx.WARN);
                    return;
                }
            }
        }

        private void setBaseWall(int kind) {
            for (int[] w : BASE_WALL) {
                // 坦克正好压在上面时不放墙，免得卡死
                if (blockedByTank(null, w[0] + 0.5f, w[1] + 0.5f) && kind != EMPTY) continue;
                if (tile[w[1]][w[0]] != kind || brickHp[w[1]][w[0]] != 2) tileAge[w[1]][w[0]] = 0;   // 换上的墙弹出来
                tile[w[1]][w[0]] = kind;
                brickHp[w[1]][w[0]] = 2;
            }
        }

        private void takeItem(Tank t, int type) {
            sound(Sfx.POWER);
            score += 500;
            switch (type) {
                case 0: {
                    int old = star[t.who];
                    star[t.who] = Math.min(3, star[t.who] + 1);
                    if (star[t.who] > old) upgradeLook(t, old);
                    break;
                }
                case 1: t.shieldT = 10; t.shieldAge = 0; break;
                case 2: freezeT = 8; break;
                case 3: shovelT = 15; setBaseWall(STEEL); break;
                case 4: lives[t.who] = Math.min(9, lives[t.who] + 1); break;
                case 6: {   // 枪：直接变成最强的 3 星
                    int old = star[t.who];
                    star[t.who] = 3;
                    if (3 > old) upgradeLook(t, old);
                    flash = Math.max(flash, 0.45f); flashColor = Color.rgb(255, 213, 79);
                    shake = Math.max(shake, 0.2f);
                    break;
                }
                default:
                    for (Iterator<Tank> it = tanks.iterator(); it.hasNext(); ) {
                        Tank k = it.next();
                        if (!k.player && k.spawnT <= 0) {
                            burst(k.x, k.y, 20, Color.rgb(255, 167, 38), 0.1f);
                            explode(k.x, k.y, Color.rgb(255, 167, 38), 1);
                            it.remove();
                        }
                    }
                    shake = Math.max(shake, 0.4f); flash = 0.6f; flashColor = Color.WHITE;
                    sound(Sfx.BOMB);
            }
        }

        /** 吃到星星：外形从 old 级变到 star 级（easeOutBack 弹出），白闪 + 星星圈 + “升级！”飘字。 */
        private void upgradeLook(Tank t, int old) {
            int p = t.who;
            lookPendingDown[p] = false;
            lookFrom[p] = old; lookTo[p] = star[p]; lookT[p] = 0; lookUp[p] = true;
            upgT[p] = 0;
            int col = p == 0 ? Color.rgb(255, 213, 79) : Color.rgb(165, 214, 167);
            ring(t.x, t.y, 0.2f, 1.1f, 0.3f, 0, Color.WHITE, true);
            ring(t.x, t.y, 0.4f, 1.9f, 0.55f, 0.09f, col, false);
            burst(t.x, t.y, 18, Color.rgb(255, 241, 118), 0.07f);
            pop(t.x, t.y - 1.0f, "升级！", col);
        }

        /** 第 i 个外形部件的显示程度：已有的 1，新长出来的跟着缓动（升级 easeOutBack 带回弹，降级 easeInOutCubic 缩回）。 */
        private float part(int p, int i) {
            float a = Math.max(0, Math.min(1, lookFrom[p] - i)), b = Math.max(0, Math.min(1, lookTo[p] - i));
            if (a == b) return a;
            float e = lookUp[p] ? easeOutBack(lookT[p]) : easeInOutCubic(lookT[p]);
            return Math.max(0, a + (b - a) * e);
        }

        private void burst(float x, float y, int n, int color, float size) {
            for (int i = 0; i < n && bits.size() < 500; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 0.6f + random.nextFloat() * 3.5f;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.3f + random.nextFloat() * 0.4f;
                b.size = size * (0.6f + random.nextFloat() * 0.8f);
                b.color = color;
                bits.add(b);
            }
        }

        /** 爆炸：中心白光 + 向外扩散的冲击波圈。 */
        private void explode(float x, float y, int color, float k) {
            ring(x, y, 0.1f * k, 0.7f * k, 0.22f, 0, Color.rgb(255, 249, 196), true);
            ring(x, y, 0.2f * k, 1.3f * k, 0.45f, 0.1f * k, color, false);
        }

        /** 冲击波 / 闪光：半径 r0→r1（easeOutCubic），边走边淡出。单位是格。 */
        private void ring(float x, float y, float r0, float r1, float life, float width, int color, boolean fill) {
            if (rings.size() > 80) return;
            Ring r = new Ring();
            r.x = x; r.y = y; r.r0 = r0; r.r1 = r1; r.life = life; r.width = width; r.color = color; r.fill = fill;
            rings.add(r);
        }

        /** 墙块碎成四块大的、几块小的，沿炮弹方向飞散、打转、缩小淡出。 */
        private void shatter(int c, int r, int color, int dir) {
            float cx = c + 0.5f, cy = r + 0.5f;
            for (int i = 0; i < 7 && shards.size() < 200; i++) {
                Shard s = new Shard();
                float qx, qy;
                if (i < 4) { qx = i % 2 == 0 ? -0.22f : 0.22f; qy = i < 2 ? -0.22f : 0.22f; }
                else { qx = (random.nextFloat() - 0.5f) * 0.6f; qy = (random.nextFloat() - 0.5f) * 0.6f; }
                s.x = cx + qx; s.y = cy + qy;
                float sp = 1.5f + random.nextFloat() * 2.5f;
                s.vx = qx * 6 + DXY[dir][0] * sp + (random.nextFloat() - 0.5f);
                s.vy = qy * 6 + DXY[dir][1] * sp + (random.nextFloat() - 0.5f);
                s.rot = random.nextFloat() * 90; s.vr = (random.nextFloat() - 0.5f) * 900;
                s.size = i < 4 ? 0.4f : 0.16f + random.nextFloat() * 0.1f;
                s.max = s.life = 0.45f + random.nextFloat() * 0.3f;
                s.color = color;
                shards.add(s);
            }
        }

        private void pop(float x, float y, String str, int color) {
            if (pops.size() > 30) pops.remove(0);
            Pop p = new Pop(); p.x = x; p.y = y; p.s = str; p.color = color; p.life = 0.9f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }
        private static int alpha(int color, float a) {
            return (color & 0x00FFFFFF) | ((int) (255 * Math.max(0, Math.min(1, a))) << 24);
        }

        /** 车身当前画出来的角度：从转向前的角度沿最短方向缓动到新方向。 */
        private static float tankAngle(Tank t) {
            float to = t.dir * 90;
            if (t.turnT >= 1) return to;
            float d = ((to - t.angFrom) % 360 + 540) % 360 - 180;
            return t.angFrom + d * easeOutCubic(t.turnT);
        }

        // ------------------------------------------------------------ 绘制

        private float T, fx, fy;   // 格子边长、场地左上角
        private float X(float x) { return fx + x * T; }
        private float Y(float y) { return fy + y * T; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float s = Math.min(w / 1600f, h / 900f);
            ui.frame(s, (w - 1600 * s) / 2, (h - 900 * s) / 2, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            long now = SystemClock.uptimeMillis();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(15, 32, 39), Color.rgb(32, 58, 67), Color.rgb(44, 83, 100)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            float top = h * 0.1f;
            T = Math.min(w * 0.97f / COLS, (h - top - h * 0.02f) / ROWS);
            fx = (w - T * COLS) / 2; fy = top + (h - top - T * ROWS) / 2 - h * 0.005f;

            c.save();
            if (shake > 0) {   // 震屏只晃场地，顶栏不动
                float k = Math.min(1, shake / 0.4f) * T * 0.22f;
                c.translate((random.nextFloat() - 0.5f) * k, (random.nextFloat() - 0.5f) * k);
            }
            paint.setColor(Color.rgb(24, 30, 34));
            rect.set(X(0) - T * 0.1f, Y(0) - T * 0.1f, X(COLS) + T * 0.1f, Y(ROWS) + T * 0.1f);
            c.drawRoundRect(rect, T * 0.3f, T * 0.3f, paint);

            for (int r = 0; r < ROWS; r++)
                for (int col = 0; col < COLS; col++) drawTile(c, col, r, now, false);
            for (Item i : items) drawItem(c, i);
            for (Shard s : shards) {   // 墙的碎块：打着转飞出去，缩小、淡出
                float f = Math.max(0, s.life / s.max), k = easeOutCubic(f);
                float half = s.size * T * 0.5f * (0.4f + 0.6f * k);
                c.save();
                c.translate(X(s.x), Y(s.y));
                c.rotate(s.rot);
                paint.setColor(alpha(s.color, k));
                c.drawRect(-half, -half, half, half, paint);
                c.restore();
            }
            for (Tank t : tanks) drawTank(c, t, now);
            for (Bullet b : bullets) {   // 炮弹：后面拖一条渐隐的尾巴
                int col = b.mine ? Color.rgb(255, 245, 157) : Color.rgb(255, 138, 128);
                for (int k = 5; k >= 1; k--) {
                    float off = Math.min(b.travel, k * 0.07f), f = 1 - k / 6f;
                    paint.setColor(alpha(col, 0.55f * f));
                    c.drawCircle(X(b.x - DXY[b.dir][0] * off), Y(b.y - DXY[b.dir][1] * off), T * 0.09f * (0.4f + 0.6f * f), paint);
                }
                paint.setColor(alpha(col, 0.35f));
                c.drawCircle(X(b.x), Y(b.y), T * 0.15f, paint);
                paint.setColor(col);
                c.drawCircle(X(b.x), Y(b.y), T * 0.09f, paint);
            }
            for (int r = 0; r < ROWS; r++)
                for (int col = 0; col < COLS; col++) if (tile[r][col] == GRASS) drawTile(c, col, r, now, true);
            if (baby) drawBaseHp(c);
            for (Bit b : bits) {   // 火花：边飞边缩小、淡出
                float f = Math.max(0, b.life / b.max);
                paint.setColor(alpha(b.color, f));
                c.drawCircle(X(b.x), Y(b.y), b.size * T * (0.35f + 0.65f * easeOutCubic(f)), paint);
            }
            drawRings(c);
            drawPops(c);
            if (freezeT > 0) {   // 定住时紫色罩子：开头淡入、结束前淡出
                float a = Math.min(1, Math.min((8 - freezeT) / 0.3f, freezeT / 0.6f));
                paint.setColor(Color.argb((int) (30 * Math.max(0, a)), 149, 117, 205));
                c.drawRect(X(0), Y(0), X(COLS), Y(ROWS), paint);
            }
            if (state == PLAY && bannerT < 1.9f) {   // “第 N 关”横幅：easeOutBack 弹出、停留、淡出
                float k = easeOutBack(Math.min(1, bannerT / 0.4f));
                float a = bannerT < 1.5f ? 1 : 1 - (bannerT - 1.5f) / 0.4f;
                String str = "第 " + level + " 关 · " + MAP_NAMES[(level - 1) % MAP_NAMES.length];
                float cx = X(COLS / 2f), cy = Y(ROWS * 0.42f);
                c.save();
                c.scale(k, k, cx, cy);
                ui.label(c, str, (cx - ui.ox) / ui.s, (cy - ui.oy) / ui.s, T * 1.1f / ui.s, alpha(Color.rgb(255, 213, 79), a), alpha(Toon.OUTLINE, a), Paint.Align.CENTER);
                c.restore();
            }
            c.restore();
            if (flash > 0) {   // 全屏闪光：一开始最亮，迅速淡出
                paint.setColor(alpha(flashColor, 0.45f * flash * flash));
                c.drawRect(0, 0, w, h, paint);
            }
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
            Tune.draw(c, w, h);
            if (Tune.isOpen()) postInvalidateOnAnimation();   // 面板弹出动画（菜单画面帧循环是停的）
        }

        /** 宝宝模式：水晶上方一排小菱形表示还能挨几下，掉的那颗鼓一下后缩小淡出。 */
        private void drawBaseHp(Canvas c) {
            int n = baseHp + (baseHitT < 0.45f ? 1 : 0);
            float cy = Y(BASE_R) - T * 0.18f;
            for (int i = 0; i < n && i < BABY_BASE_HP; i++) {
                float k = 1, a = 1;
                if (i == baseHp && baseHitT < 0.45f) {
                    float q = baseHitT / 0.45f;
                    k = (1 + 0.4f * (float) Math.sin(Math.min(1, q / 0.3f) * Math.PI)) * (1 - easeInCubic(q));
                    a = 1 - q;
                }
                if (k <= 0.01f) continue;
                float cx = X(BASE_C + 0.5f) + (i - (BABY_BASE_HP - 1) / 2f) * T * 0.3f, r = T * 0.11f * k;
                paint.setColor(alpha(Color.BLACK, 0.45f * a));
                c.drawCircle(cx, cy, r * 1.5f, paint);
                path.reset();
                path.moveTo(cx, cy - r * 1.2f); path.lineTo(cx + r, cy); path.lineTo(cx, cy + r * 1.2f); path.lineTo(cx - r, cy); path.close();
                paint.setColor(alpha(CRYSTAL, a));
                c.drawPath(path, paint);
            }
        }

        private void drawRings(Canvas c) {
            for (Ring r : rings) {
                float t = r.age / r.life, e = easeOutCubic(t);
                float rad = (r.r0 + (r.r1 - r.r0) * e) * T;
                if (r.fill) {
                    paint.setColor(alpha(r.color, (1 - t) * (1 - t) * 0.85f));
                    c.drawCircle(X(r.x), Y(r.y), rad, paint);
                } else {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(Math.max(1, r.width * T * (1 - e * 0.8f)));
                    paint.setColor(alpha(r.color, 1 - easeInCubic(t)));
                    c.drawCircle(X(r.x), Y(r.y), rad, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
        }

        private void drawPops(Canvas c) {
            text.setTextAlign(Paint.Align.CENTER);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 0.8f * easeOutCubic(t);
                float a = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
                text.setTextSize(T * 0.45f);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(alpha(Color.BLACK, a * 0.5f));
                c.drawText(p.s, X(p.x) + T * 0.03f, Y(y) + T * 0.04f, text);
                text.setColor(alpha(p.color, a));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
        }

        private void drawItem(Canvas c, Item i) {
            // 出现时 easeOutBack 弹出，平时上下浮动；快消失时柔和地一明一暗，最后缩小淡出
            float k = easeOutBack(Math.min(1, i.t / 0.35f));
            float a = 1;
            if (i.t > 10) a = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.cos((i.t - 10) * Math.PI * 6));
            if (i.t > 13.6f) { float f = (14 - i.t) / 0.4f; a *= f; k *= 0.5f + 0.5f * f; }
            float cx = X(i.x), cy = Y(i.y + (float) Math.sin(i.t * 4) * 0.06f);
            c.save();
            c.scale(k, k, cx, cy);
            if (i.type == 6) {   // 稀有道具：一圈呼吸的金光
                float g = 0.5f + 0.5f * (float) Math.sin(i.t * 6);
                paint.setColor(alpha(Color.rgb(255, 213, 79), a * (0.25f + 0.3f * g)));
                c.drawCircle(cx, cy, T * (0.62f + 0.08f * g), paint);
            }
            paint.setColor(alpha(Color.WHITE, a * 0.31f));
            rect.set(cx - T * 0.48f, cy - T * 0.48f, cx + T * 0.48f, cy + T * 0.48f);
            c.drawRoundRect(rect, T * 0.2f, T * 0.2f, paint);
            paint.setColor(alpha(Toon.OUTLINE, a));
            rect.set(cx - T * 0.44f, cy - T * 0.44f, cx + T * 0.44f, cy + T * 0.44f);
            c.drawRoundRect(rect, T * 0.21f, T * 0.21f, paint);
            paint.setColor(alpha(ITEM_COLOR[i.type], a));
            rect.set(cx - T * 0.4f, cy - T * 0.4f, cx + T * 0.4f, cy + T * 0.4f);
            c.drawRoundRect(rect, T * 0.18f, T * 0.18f, paint);
            paint.setColor(alpha(Color.rgb(40, 20, 40), a * 0.22f));
            rect.set(cx - T * 0.4f, cy + T * 0.08f, cx + T * 0.4f, cy + T * 0.4f);
            c.drawRoundRect(rect, T * 0.18f, T * 0.18f, paint);
            paint.setColor(alpha(Color.WHITE, a * 0.5f));
            rect.set(cx - T * 0.3f, cy - T * 0.34f, cx - T * 0.05f, cy - T * 0.26f);
            c.drawRoundRect(rect, T * 0.04f, T * 0.04f, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(T * 0.5f);
            text.setColor(alpha(Color.WHITE, a));
            c.drawText(ITEM_LABEL[i.type], cx, cy + T * 0.18f, text);
            c.restore();
        }

        private void drawTile(Canvas c, int col, int r, long now, boolean grassLayer) {
            int t = tile[r][col];
            float l = X(col), tp = Y(r), rr = X(col + 1), b = Y(r + 1);
            boolean anim = tileAge[r][col] < 0.35f && (t == BRICK || t == STEEL);
            if (anim) {   // 铲子换上的墙：easeOutBack 弹出来
                float k = easeOutBack(tileAge[r][col] / 0.35f);
                c.save();
                c.scale(k, k, (l + rr) / 2, (tp + b) / 2);
            }
            switch (t) {
                case BRICK: {
                    boolean cracked = brickHp[r][col] < 2;
                    paint.setColor(cracked ? Color.rgb(150, 85, 45) : BRICK_COLOR);
                    rect.set(l + T * 0.03f, tp + T * 0.03f, rr - T * 0.03f, b - T * 0.03f);
                    c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(110, 60, 30));
                    float lw = T * 0.05f;
                    c.drawRect(l, tp + T * 0.47f, rr, tp + T * 0.47f + lw, paint);
                    c.drawRect(l + T * 0.48f, tp, l + T * 0.48f + lw, tp + T * 0.47f, paint);
                    c.drawRect(l + T * 0.22f, tp + T * 0.5f, l + T * 0.22f + lw, b, paint);
                    c.drawRect(l + T * 0.74f, tp + T * 0.5f, l + T * 0.74f + lw, b, paint);
                    if (cracked) {
                        paint.setColor(Color.rgb(40, 25, 15));
                        path.reset();
                        path.moveTo(l + T * 0.2f, tp + T * 0.15f); path.lineTo(l + T * 0.45f, tp + T * 0.55f);
                        path.lineTo(l + T * 0.35f, tp + T * 0.85f); path.lineTo(l + T * 0.42f, tp + T * 0.85f);
                        path.lineTo(l + T * 0.52f, tp + T * 0.55f); path.lineTo(l + T * 0.27f, tp + T * 0.15f); path.close();
                        c.drawPath(path, paint);
                    }
                    break;
                }
                case STEEL:
                    paint.setColor(Color.rgb(144, 164, 174));
                    rect.set(l + T * 0.04f, tp + T * 0.04f, rr - T * 0.04f, b - T * 0.04f);
                    c.drawRoundRect(rect, T * 0.08f, T * 0.08f, paint);
                    paint.setColor(Color.rgb(207, 216, 220));
                    rect.set(l + T * 0.2f, tp + T * 0.2f, rr - T * 0.2f, b - T * 0.2f);
                    c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(96, 125, 139));
                    float rv = T * 0.06f;
                    c.drawCircle(l + T * 0.14f, tp + T * 0.14f, rv, paint); c.drawCircle(rr - T * 0.14f, tp + T * 0.14f, rv, paint);
                    c.drawCircle(l + T * 0.14f, b - T * 0.14f, rv, paint); c.drawCircle(rr - T * 0.14f, b - T * 0.14f, rv, paint);
                    break;
                case WATER: {
                    paint.setColor(Color.rgb(30, 136, 229));
                    c.drawRect(l, tp, rr, b, paint);
                    paint.setColor(Color.argb(120, 187, 222, 251));
                    float ph = (now % 1200) / 1200f;
                    for (int k = 0; k < 3; k++) {
                        float yy = tp + T * (0.2f + k * 0.3f);
                        float xx = l + T * (((ph + k * 0.33f) % 1f) * 0.6f);
                        rect.set(xx, yy, xx + T * 0.35f, yy + T * 0.07f);
                        c.drawRoundRect(rect, T * 0.04f, T * 0.04f, paint);
                    }
                    break;
                }
                case GRASS:
                    if (!grassLayer) break;
                    paint.setColor(Color.argb(230, 56, 142, 60));
                    c.drawRect(l, tp, rr, b, paint);
                    paint.setColor(Color.argb(230, 102, 187, 106));
                    for (int k = 0; k < 4; k++) c.drawCircle(l + T * (0.25f + (k % 2) * 0.5f), tp + T * (0.25f + (k / 2) * 0.5f), T * 0.2f, paint);
                    break;
                case BASE: {
                    float cx = (l + rr) / 2, cy = (tp + b) / 2;
                    if (baseAlive && baseHitT < 0.5f) {   // 挨打：左右抖一下，幅度衰减
                        float q = baseHitT / 0.5f;
                        float dx = (float) Math.sin(baseHitT * 60) * T * 0.08f * (1 - q) * (1 - q);
                        cx += dx; l += dx; rr += dx;
                    }
                    if (baseAlive) {
                        float glow = 0.5f + 0.5f * (float) Math.sin(now / 250.0);
                        paint.setColor(Color.argb((int) (60 + 60 * glow), 77, 208, 225));
                        c.drawCircle(cx, cy, T * 0.55f, paint);
                        path.reset();
                        path.moveTo(cx, tp + T * 0.08f); path.lineTo(rr - T * 0.18f, cy - T * 0.05f);
                        path.lineTo(cx, b - T * 0.06f); path.lineTo(l + T * 0.18f, cy - T * 0.05f); path.close();
                        paint.setColor(CRYSTAL);
                        c.drawPath(path, paint);
                        path.reset();
                        path.moveTo(cx, tp + T * 0.2f); path.lineTo(cx + T * 0.14f, cy - T * 0.05f);
                        path.lineTo(cx, cy + T * 0.18f); path.lineTo(cx - T * 0.14f, cy - T * 0.05f); path.close();
                        paint.setColor(Color.rgb(224, 247, 250));
                        c.drawPath(path, paint);
                    } else {
                        paint.setColor(Color.rgb(69, 90, 100));
                        for (int k = 0; k < 5; k++) c.drawCircle(l + T * (0.2f + k * 0.15f), b - T * (0.2f + (k % 2) * 0.12f), T * 0.13f, paint);
                    }
                    break;
                }
                default:
            }
            if (tileHit[r][col] > 0 && (t == BRICK || t == STEEL)) {   // 挨打的墙闪一下白光，慢慢褪掉
                paint.setColor(alpha(Color.WHITE, 0.55f * tileHit[r][col]));
                c.drawRect(l, tp, rr, b, paint);
            }
            if (anim) c.restore();
        }

        private void drawTank(Canvas c, Tank t, long now) {
            if (t.spawnT > 0) {   // 出生闪光：旋转的星星，easeOutBack 弹开，快出来时缩回去
                float age = t.spawnMax - t.spawnT;
                float k = easeOutBack(Math.min(1, age / 0.25f));
                if (t.spawnT < 0.15f) k *= easeOutCubic(t.spawnT / 0.15f);
                float a = (float) (now / 120.0);
                paint.setColor(Color.argb(200, 255, 255, 255));
                c.save();
                c.translate(X(t.x), Y(t.y));
                c.rotate((float) Math.toDegrees(a));
                float s = T * k * (0.3f + 0.15f * (0.5f + 0.5f * (float) Math.sin(a * 2)));
                path.reset();
                for (int kk = 0; kk < 8; kk++) {
                    double ang = kk * Math.PI / 4;
                    float rr = kk % 2 == 0 ? s : s * 0.35f;
                    float px = (float) (Math.cos(ang) * rr), py = (float) (Math.sin(ang) * rr);
                    if (kk == 0) path.moveTo(px, py); else path.lineTo(px, py);
                }
                path.close();
                c.drawPath(path, paint);
                paint.setColor(Color.argb((int) (60 * k), 255, 255, 255));
                c.drawCircle(0, 0, s * 1.3f, paint);
                c.restore();
                return;
            }
            int body, dark, light;
            if (t.player) {
                if (t.who == 0) { body = Color.rgb(255, 202, 40); dark = Color.rgb(121, 85, 72); light = Color.rgb(255, 236, 179); }
                else { body = Color.rgb(102, 187, 106); dark = Color.rgb(46, 90, 50); light = Color.rgb(200, 230, 201); }
            } else if (t.type == 2) {
                body = t.hp >= 3 ? Color.rgb(198, 40, 40) : t.hp == 2 ? Color.rgb(229, 115, 115) : Color.rgb(239, 154, 154);
                dark = Color.rgb(74, 20, 20); light = Color.rgb(255, 205, 210);
            } else if (t.type == 1) { body = Color.rgb(77, 182, 172); dark = Color.rgb(0, 77, 64); light = Color.rgb(178, 223, 219); }
            else { body = Color.rgb(144, 164, 174); dark = Color.rgb(55, 71, 79); light = Color.rgb(207, 216, 220); }
            if (t.carrier) {   // 带道具的敌人：红光一呼一吸（不再硬闪）
                float p = 0.5f + 0.5f * (float) Math.sin(now / 200.0 * Math.PI);
                body = mix(body, Color.rgb(255, 82, 82), p);
            }
            if (t.flash > 0) body = mix(body, Color.WHITE, Math.min(1, t.flash / 0.15f));   // 受击白光慢慢褪掉
            // 玩家外形等级：w1 炮管加长加粗，w2 侧装甲 + 大炮塔，w3 双炮管 + 发光描边
            float w1 = 0, w2 = 0, w3 = 0, upK = 1, downK = 1;
            int accent = 0;
            if (t.player) {
                int p = t.who;
                w1 = part(p, 0); w2 = part(p, 1); w3 = part(p, 2);
                accent = p == 0 ? Color.rgb(255, 112, 67) : Color.rgb(77, 208, 225);
                float u = upgT[p] / UPG_TIME;
                if (u < 1) {
                    // 升级：先缩一点再 easeOutBack 弹大回来，同时整车闪白慢慢褪掉
                    upK = 0.7f + 0.3f * easeOutBack(u);
                    float wf = 1 - easeOutCubic(Math.min(1, u / 0.6f));
                    body = mix(body, Color.WHITE, wf); light = mix(light, Color.WHITE, wf); dark = mix(dark, Color.WHITE, wf * 0.7f);
                }
                if (!lookUp[p] && lookT[p] < 1) downK = 1 - 0.12f * (float) Math.sin(lookT[p] * Math.PI);   // 降级：瘪一下再恢复
            }

            float gx = X(t.x + t.vox), gy = Y(t.y + t.voy);
            float pop = easeOutBack(t.appear) * upK * downK;        // 刚出生时弹出来
            float sq = Math.max(-0.25f, Math.min(0.25f, t.sq));     // 起步拉长 / 刹车压扁
            c.save();
            c.translate(gx, gy);
            c.rotate(tankAngle(t));
            c.scale(pop * (1 + sq * 0.5f), pop * (1 - sq));
            float h = TS * T / 2;
            float rc = t.recoil * t.recoil;                          // 后坐：炮管缩回、车身往后一坐
            c.translate(0, rc * T * 0.04f);
            if (w3 > 0.01f) {   // 3 星：外圈发光描边，一呼一吸
                float br = 0.6f + 0.4f * (float) Math.sin(now / 180.0);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(T * 0.07f);
                paint.setColor(alpha(t.who == 0 ? Color.rgb(255, 241, 118) : Color.rgb(178, 255, 89), 0.5f * br * Math.min(1, w3)));
                float g = h * (1.06f + 0.08f * Math.min(1, w3));
                rect.set(-g, -g, g, g);
                c.drawRoundRect(rect, T * 0.16f, T * 0.16f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            // 履带（深色描边：先画一圈放大的描边色，再填色）
            float o = T * 0.035f;
            paint.setColor(Toon.OUTLINE);
            rect.set(-h - o, -h - o, -h * 0.55f + o, h + o); c.drawRoundRect(rect, T * 0.06f + o, T * 0.06f + o, paint);
            rect.set(h * 0.55f - o, -h - o, h + o, h + o); c.drawRoundRect(rect, T * 0.06f + o, T * 0.06f + o, paint);
            paint.setColor(dark);
            rect.set(-h, -h, -h * 0.55f, h); c.drawRoundRect(rect, T * 0.06f, T * 0.06f, paint);
            rect.set(h * 0.55f, -h, h, h); c.drawRoundRect(rect, T * 0.06f, T * 0.06f, paint);
            paint.setColor(Color.argb(120, 0, 0, 0));
            float off = (t.tread * T * 2) % (T * 0.2f);
            for (float yy = -h + off; yy < h; yy += T * 0.2f) {
                c.drawRect(-h, yy, -h * 0.55f, yy + T * 0.05f, paint);
                c.drawRect(h * 0.55f, yy, h, yy + T * 0.05f, paint);
            }
            if (w2 > 0.01f) {   // 2 星：履带外侧加装甲板（从中间撑开出来）
                paint.setColor(mix(body, dark, 0.35f));
                float pk = w2;
                for (int sd = -1; sd <= 1; sd += 2) {
                    float pcx = sd * h * 0.8f;
                    c.save();
                    c.scale(pk, pk, pcx, h * 0.05f);
                    int pc = paint.getColor();
                    paint.setColor(Toon.OUTLINE);
                    rect.set(pcx - h * 0.3f - o, -h * 0.55f - o, pcx + h * 0.3f + o, h * 0.65f + o);
                    c.drawRoundRect(rect, T * 0.07f + o, T * 0.07f + o, paint);
                    paint.setColor(pc);
                    rect.set(pcx - h * 0.3f, -h * 0.55f, pcx + h * 0.3f, h * 0.65f);
                    c.drawRoundRect(rect, T * 0.07f, T * 0.07f, paint);
                    paint.setColor(light);
                    c.drawCircle(pcx, -h * 0.35f, T * 0.035f, paint);
                    c.drawCircle(pcx, h * 0.45f, T * 0.035f, paint);
                    paint.setColor(mix(body, dark, 0.35f));
                    c.restore();
                }
            }
            // 车身 + 炮塔 + 炮管的描边先一起画，填色再盖上去，轮廓连成一体
            float bw = T * (0.055f + 0.022f * w1), btop = -h * (1.15f + 0.22f * w1) + rc * T * 0.12f;
            float split = T * 0.085f * w3, turR = h * (0.38f + 0.1f * w2);
            paint.setColor(Toon.OUTLINE);
            rect.set(-h * 0.6f - o, -h * 0.75f - o, h * 0.6f + o, h * 0.85f + o); c.drawRoundRect(rect, T * 0.08f + o, T * 0.08f + o, paint);
            c.drawCircle(0, h * 0.1f, turR + o, paint);
            if (split < 0.5f) { rect.set(-bw - o, btop - o, bw + o, h * 0.05f); c.drawRect(rect, paint); }
            else {
                float bw2 = bw * (1 - 0.2f * Math.min(1, w3));
                rect.set(-split - bw2 - o, btop - o, -split + bw2 + o, h * 0.05f); c.drawRect(rect, paint);
                rect.set(split - bw2 - o, btop - o, split + bw2 + o, h * 0.05f); c.drawRect(rect, paint);
            }
            paint.setColor(body);
            rect.set(-h * 0.6f, -h * 0.75f, h * 0.6f, h * 0.85f); c.drawRoundRect(rect, T * 0.08f, T * 0.08f, paint);
            paint.setColor(Color.argb(55, 40, 20, 40));   // 下半边暗一点
            rect.set(-h * 0.6f, h * 0.35f, h * 0.6f, h * 0.85f); c.drawRoundRect(rect, T * 0.08f, T * 0.08f, paint);
            if (w3 > 0.01f) {   // 3 星：车身上一道彩色条纹
                paint.setColor(alpha(accent, Math.min(1, w3)));
                rect.set(-h * 0.6f * Math.min(1, w3), h * 0.5f, h * 0.6f * Math.min(1, w3), h * 0.66f);
                c.drawRect(rect, paint);
            }
            // 炮塔和炮管（等级越高炮塔越大、炮管越长越粗，3 星分成两根）
            paint.setColor(light);
            c.drawCircle(0, h * 0.1f, turR, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));   // 炮塔高光
            c.drawCircle(-turR * 0.35f, h * 0.1f - turR * 0.35f, turR * 0.22f, paint);
            paint.setColor(dark);
            if (split < 0.5f) {
                rect.set(-bw, btop, bw, h * 0.05f); c.drawRect(rect, paint);
            } else {
                float bw2 = bw * (1 - 0.2f * Math.min(1, w3));
                rect.set(-split - bw2, btop, -split + bw2, h * 0.05f); c.drawRect(rect, paint);
                rect.set(split - bw2, btop, split + bw2, h * 0.05f); c.drawRect(rect, paint);
            }
            if (w1 > 0.01f) {   // 炮口加一圈亮色的箍
                paint.setColor(alpha(light, Math.min(1, w1)));
                float mw = (split < 0.5f ? bw : split + bw) + T * 0.02f;
                rect.set(-mw, btop, mw, btop + T * 0.06f); c.drawRect(rect, paint);
            }
            if (w2 > 0.01f) {   // 炮塔中间的小舱盖
                paint.setColor(alpha(dark, Math.min(1, w2)));
                c.drawCircle(0, h * 0.12f, h * 0.14f * Math.min(1, w2), paint);
            }
            c.restore();

            if (t.player && upgT[t.who] < 0.8f) {   // 升级：一圈小星星向外散开、旋转、淡出
                float u = upgT[t.who] / 0.8f, e = easeOutCubic(u);
                float rad = T * (0.35f + 0.75f * e), sz = T * 0.11f * (1 - 0.6f * u);
                paint.setColor(alpha(Color.rgb(255, 241, 118), 1 - u));
                for (int kk = 0; kk < 8; kk++) {
                    double ang = kk * Math.PI / 4 + u * 1.2;
                    float sxp = gx + (float) Math.cos(ang) * rad, syp = gy + (float) Math.sin(ang) * rad;
                    path.reset();
                    path.moveTo(sxp, syp - sz); path.lineTo(sxp + sz * 0.3f, syp - sz * 0.3f);
                    path.lineTo(sxp + sz, syp); path.lineTo(sxp + sz * 0.3f, syp + sz * 0.3f);
                    path.lineTo(sxp, syp + sz); path.lineTo(sxp - sz * 0.3f, syp + sz * 0.3f);
                    path.lineTo(sxp - sz, syp); path.lineTo(sxp - sz * 0.3f, syp - sz * 0.3f); path.close();
                    c.drawPath(path, paint);
                }
            }

            if (t.shieldT > 0) {   // 护盾：easeOutBack 弹开，快结束时淡出
                float k = easeOutBack(Math.min(1, t.shieldAge / 0.35f));
                float a = Math.min(1, t.shieldT / 0.5f);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(T * 0.05f);
                paint.setColor(alpha(Color.rgb(129, 212, 250), 0.78f * a));
                float rot = (now / 4f) % 360, rad = T * 0.58f * k;
                rect.set(gx - rad, gy - rad, gx + rad, gy + rad);
                for (int kk = 0; kk < 6; kk++) c.drawArc(rect, rot + kk * 60, 35, false, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void drawHud(Canvas c) {
            int remaining = toSpawn;
            for (Tank t : tanks) if (!t.player) remaining++;
            // 胶囊宽度固定、数字等宽靠左，数字变化时整排不会左右晃
            float x = 20;
            if (baby) { ui.pill(c, x, 14, 250, "👶", "宝宝模式", 0xFFFF8FB1, 0); x += 262; }
            ui.pill(c, x, 14, 200, "🗺", "第 " + level + " 关", 0xFF5C6BC0, 0); x += 212;
            ui.pill(c, x, 14, 200, "🎯", "敌人 " + remaining, 0xFFEF5350, 0); x += 212;
            ui.pill(c, x, 14, 200, "⭐", String.valueOf(Math.round(shownScore)), 0xFFFF9F43, scorePulse); x += 212;
            ui.pill(c, x, 14, 200, "🏆", String.valueOf(best), 0xFF7E8CE0, 0); x += 200;
            // 右边：玩家生命和炮弹等级
            float rx = 1580;
            for (int p = twoPlayer ? 1 : 0; p >= 0; p--) {
                ui.pill(c, rx - 190, 14, 190, "♥", Math.max(0, lives[p]) + " ★" + star[p], p == 0 ? 0xFFFFB300 : 0xFF66BB6A, lifePulse[p]);
                rx -= 202;
            }
            if (freezeT > 0 || shovelT > 0) {
                String s = (freezeT > 0 ? "停 " + (int) Math.ceil(freezeT) + "  " : "") + (shovelT > 0 ? "铲 " + (int) Math.ceil(shovelT) : "");
                float px = rx - 220, py = 14;
                if (px < x + 12) { px = 690; py = 100; }   // 顶栏放不下：挪到场地上方中间
                ui.pill(c, px, py, 220, null, s, 0xFFAB47BC, 0);
            }
        }

        private static final int SOFT = 0xFF6D5A63, GO = 0xFF43A047;

        /** 菜单 / 暂停 / 过关 / 结算卡片（共享 Ui 卡片：遮罩淡入 + 升起 + 回弹放大）。 */
        private void drawCard(Canvas c) {
            float t = Math.max(0, cardT);
            String musicS = "▲ 音乐：" + (musicOn ? "开" : "关"), sfxS = "▼ 音效：" + (soundOn ? "开" : "关");
            float mk = 1 + 0.08f * (float) Math.sin(menuPulse * Math.PI);   // 切换单人 / 双人时说明弹一下
            switch (state) {
                case TITLE:
                    ui.beginCard(c, t, 1000, 640, 0xFFFFB300);
                    ui.title(c, "小坦克保卫战", 800, 235, 80, 0xFFFFA000);
                    ui.center(c, "保护好基地里的能量水晶，消灭所有敌人！", 800, 305, 32, Ui.INK);
                    ui.center(c, "方向键移动 · OK 开炮（按住连发）", 800, 352, 28, SOFT);
                    ui.button(c, 670, 432, 220, 80, "单人", 0xFFFFB300, modeK[0]);
                    ui.button(c, 930, 432, 220, 80, "双人", 0xFF66BB6A, modeK[1]);
                    c.save();
                    c.scale(mk, mk, ui.X(800), ui.Y(500));
                    ui.center(c, twoPlayer ? "遥控器 = 黄坦克，手柄 = 绿坦克" : "◀ ▶ 选择单人 / 双人", 800, 510, 26, GO);
                    c.restore();
                    ui.center(c, "道具：星 炮弹升级 · 盾 无敌 · 停 定住敌人 · 铲 钢墙护家 · 命 · 炸", 800, 556, 24, SOFT);
                    ui.hints(c, 628, musicS, sfxS);
                    ui.title(c, "按 OK 键出发", 800, 714, 44, GO);
                    kid.draw(c, ui.X(370), ui.Y(752), 150 * ui.s);
                    break;
                case PAUSE:
                    ui.beginCard(c, t, 900, 500, 0xFFFFB300);
                    ui.title(c, "暂停", 800, 300, 84, 0xFFFF8F00);
                    ui.center(c, "◀ 重新开始　　再按 返回 退出", 820, 400, 30, SOFT);
                    ui.title(c, "按 OK 键继续", 820, 500, 46, GO);
                    ui.hints(c, 620, musicS, sfxS);
                    kid.draw(c, ui.X(430), ui.Y(690), 140 * ui.s);
                    break;
                case CLEAR:
                    ui.beginCard(c, t, 900, 540, 0xFF66BB6A);
                    ui.title(c, "过关啦！", 800, 285, 80, 0xFF43A047);
                    ui.center(c, "+1000 分 · 得分 " + score, 820, 362, 44, 0xFFFF8F00);
                    ui.center(c, "下一关：" + MAP_NAMES[level % MAP_NAMES.length], 820, 428, 30, SOFT);
                    ui.title(c, "按 OK 键进入第 " + (level + 1) + " 关", 820, 522, 44, GO);
                    ui.hints(c, 630, musicS, sfxS);
                    kid.draw(c, ui.X(430), ui.Y(705), 150 * ui.s);
                    break;
                default:
                    ui.beginCard(c, t, 900, 600, 0xFFFFA726);
                    ui.title(c, baseAlive ? "差一点点！" : "哎呀，水晶碎啦", 800, 260, 76, 0xFFFF7043);
                    ui.center(c, score + " 分 · 第 " + level + " 关", 820, 332, 44, 0xFFFF8F00);
                    if (newRecord) ui.center(c, "新纪录！", 820, 384, 32, Color.rgb(255, 87, 34));
                    c.save();
                    c.scale(mk, mk, ui.X(800), ui.Y(460));
                    ui.button(c, 690, 460, 200, 76, "单人", 0xFFFFB300, modeK[0]);
                    ui.button(c, 930, 460, 200, 76, "双人", 0xFF66BB6A, modeK[1]);
                    c.restore();
                    ui.title(c, "真棒，按 OK 再来一次吧！", 820, 562, 42, GO);
                    ui.hints(c, 660, musicS, sfxS);
                    kid.draw(c, ui.X(425), ui.Y(730), 150 * ui.s);
            }
            ui.endCard(c);
        }
    }
}
