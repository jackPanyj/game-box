package com.jack.tvbomb;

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
import java.util.Collections;
import java.util.Iterator;
import java.util.Random;

/**
 * 炸弹小子：按住方向键走路，OK 放炸弹。炸弹的火焰是十字形的，能炸开木箱子，
 * 箱子里藏着道具（💣 多放一个炸弹、🔥 火焰更长、👟 走得更快）和出口小门。
 * 把小怪全部变成星星以后，出口小门就会打开，走进去过关。共 8 关。
 * 双人合作：开始卡片上按手柄 X 切换成双人，遥控器控制 1P（红帽子），手柄控制 2P（蓝帽子）。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：小怪碰到你只会把你弹开（不扣命），炸弹引线更长，小怪更少更慢，6 条命，最高分单独记。
 */
public class BombActivity extends Activity {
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
        private static final float W = 1600, H = 900;
        private static final int COLS = 15, ROWS = 11, MAX_LEVEL = 8;
        private static final float T = 72, MX = (W - COLS * T) / 2, MY = 100;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final int EMPTY = 0, PILLAR = 1, CRATE = 2;
        private static final int I_BOMB = 0, I_FIRE = 1, I_SPEED = 2, I_DOOR = 3;
        private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
        private static final int[][] STARTS = {{1, 1}, {13, 9}};
        private static final String[] ITEM_EMOJI = {"💣", "🔥", "👟"};
        private static final int[] HAT = {Color.rgb(239, 83, 80), Color.rgb(66, 165, 245)};
        private static final String[] LEVEL_NAMES = {"青草地", "小花园", "沙滩边", "蘑菇林", "雪地", "糖果屋", "月亮湖", "星星城"};
        private static final int[] FLOOR_A = {Color.rgb(165, 214, 167), Color.rgb(197, 225, 165), Color.rgb(255, 236, 179), Color.rgb(188, 170, 164),
                Color.rgb(225, 245, 254), Color.rgb(248, 187, 208), Color.rgb(159, 168, 218), Color.rgb(179, 157, 219)};
        private static final int[] FLOOR_B = {Color.rgb(129, 199, 132), Color.rgb(174, 213, 129), Color.rgb(255, 224, 130), Color.rgb(161, 136, 127),
                Color.rgb(179, 229, 252), Color.rgb(244, 143, 177), Color.rgb(121, 134, 203), Color.rgb(149, 117, 205)};

        static final class Player {
            int id, tx, ty, dir = -1, face = 2, lives, bombs, fire, speed, placed;
            float prog, v, shield, bonk, dyingT, walk, land, spawnT;
            boolean joined, out, dying;
            final boolean[] held = new boolean[4];
            final long[] pressAt = new long[4];
        }
        static final class Bomb { int x, y, owner, range, pass; float fuse, age; }
        static final class Blast { int x, y; final int[] len = new int[4]; float t; }
        static final class Enemy { int type, tx, ty, dir; float prog, speed, hop, deadT; boolean dead; }
        static final class Item { int x, y, kind; float age; }
        static final class Break { int x, y; float t; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final int[][] grid = new int[ROWS][COLS];
        private final int[][] hidden = new int[ROWS][COLS];
        private final Player[] players = {new Player(), new Player()};
        private final ArrayList<Bomb> bombs = new ArrayList<>();
        private final ArrayList<Blast> blasts = new ArrayList<>();
        private final ArrayList<Enemy> enemies = new ArrayList<>();
        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Break> breaks = new ArrayList<>();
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
        private boolean soundOn, musicOn, hidden2, frameScheduled, newRecord, allDone, twoP;
        private long lastFrame, pressClock;

        private final boolean baby = KidCare.baby();
        private final String keySuffix = baby ? "_baby" : "";
        private final int maxLives = baby ? 6 : 3;
        private final float fuseTime = baby ? 3.6f : 2.4f;

        private int state = TITLE, score, best, level = 1, pickLevel = 1, unlocked, enemiesLeft, popped;
        private float time, cardT, scorePulse, levelPulse, shownScore, shake, doorOpenT, doorShowT, modePulse;
        private int doorX = -1, doorY = -1;
        private boolean doorRevealed;
        private Shader bg;
        private int shaderH = -1;
        private Bitmap floorBmp;
        private int floorLevel = -1;
        private float floorS = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("bomb", Context.MODE_PRIVATE);
            best = prefs.getInt("best" + keySuffix, 0);
            unlocked = Math.max(1, Math.min(MAX_LEVEL, prefs.getInt("unlocked" + keySuffix, 1)));
            pickLevel = unlocked;
            level = pickLevel;
            twoP = prefs.getBoolean("twoP", false);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            players[0].id = 0; players[1].id = 1;
            buildLevel();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 关卡

        private int enemyCount() { return baby ? 2 + (level - 1) / 2 : Math.min(8, 2 + level); }
        private float enemySpeed(int type) { return (type == 0 ? 1.5f : 2.3f) * (1 + 0.04f * (level - 1)) * (baby ? 0.65f : 1f); }

        private void buildLevel() {
            bombs.clear(); blasts.clear(); enemies.clear(); items.clear(); breaks.clear(); bits.clear(); pops.clear();
            float density = Math.min(0.72f, 0.5f + 0.03f * level);
            for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) {
                hidden[y][x] = -1;
                if (x == 0 || y == 0 || x == COLS - 1 || y == ROWS - 1 || (x % 2 == 0 && y % 2 == 0)) grid[y][x] = PILLAR;
                else grid[y][x] = random.nextFloat() < density ? CRATE : EMPTY;
            }
            // 出生点周围留出空地，第一颗炸弹有地方躲
            for (int[] st : STARTS) {
                clear(st[0], st[1]);
                for (int d = 0; d < 4; d++) { clear(st[0] + DX[d], st[1] + DY[d]); clear(st[0] + DX[d] * 2, st[1] + DY[d] * 2); }
            }
            // 小怪
            int n = enemyCount(), guard = 0;
            while (enemies.size() < n && guard++ < 500) {
                int x = 1 + random.nextInt(COLS - 2), y = 1 + random.nextInt(ROWS - 2);
                if (grid[y][x] == PILLAR) continue;
                if (Math.abs(x - 1) + Math.abs(y - 1) < 7) continue;
                if (twoP && Math.abs(x - 13) + Math.abs(y - 9) < 5) continue;
                boolean taken = false;
                for (Enemy e : enemies) if (e.tx == x && e.ty == y) taken = true;
                if (taken) continue;
                clear(x, y);
                // 再清出一条小路，免得一出来就被关住
                int d = random.nextInt(4);
                for (int k = 0; k < 4; k++) {
                    int dd = (d + k) % 4, nx = x + DX[dd], ny = y + DY[dd];
                    if (grid[ny][nx] != PILLAR) { clear(nx, ny); break; }
                }
                Enemy e = new Enemy();
                e.type = level >= 3 && enemies.size() % 3 == 2 ? 1 : 0;
                e.tx = x; e.ty = y; e.dir = random.nextInt(4); e.speed = enemySpeed(e.type); e.hop = random.nextFloat() * 6;
                enemies.add(e);
            }
            enemiesLeft = enemies.size();
            // 箱子里藏东西：一扇出口小门 + 几个道具
            ArrayList<int[]> crates = new ArrayList<>();
            for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) if (grid[y][x] == CRATE) crates.add(new int[]{x, y});
            Collections.shuffle(crates, random);
            doorX = -1; doorY = -1;
            for (int[] cr : crates) if (Math.abs(cr[0] - 1) + Math.abs(cr[1] - 1) >= 6) { doorX = cr[0]; doorY = cr[1]; break; }
            if (doorX < 0) {   // 万一没有合适的箱子：把门放在右下角附近，并盖一个箱子
                doorX = COLS - 2; doorY = 1; grid[doorY][doorX] = CRATE;
            }
            hidden[doorY][doorX] = I_DOOR;
            int nItems = (baby ? 6 : 4) + level / 2, made = 0;
            for (int[] cr : crates) {
                if (made >= nItems) break;
                if (hidden[cr[1]][cr[0]] != -1) continue;
                hidden[cr[1]][cr[0]] = made % 3 == 0 ? I_BOMB : made % 3 == 1 ? I_FIRE : I_SPEED;
                made++;
            }
            doorRevealed = false; doorOpenT = 0; doorShowT = 0;
        }

        private void clear(int x, int y) {
            if (x <= 0 || y <= 0 || x >= COLS - 1 || y >= ROWS - 1) return;
            if (grid[y][x] == CRATE) grid[y][x] = EMPTY;
        }

        private void resetPlayer(Player p, boolean full) {
            p.tx = STARTS[p.id][0]; p.ty = STARTS[p.id][1]; p.dir = -1; p.prog = 0; p.v = 0;
            p.face = 2; p.dying = false; p.dyingT = 0; p.bonk = 0; p.land = 0; p.spawnT = 0;
            p.shield = 2.5f;
            for (int d = 0; d < 4; d++) p.held[d] = false;
            if (full) { p.lives = maxLives; p.bombs = 1; p.fire = 1; p.speed = 0; p.out = false; }
        }

        private void startLevel(int lv, boolean fresh) {
            level = lv;
            if (fresh) { score = 0; shownScore = 0; newRecord = false; popped = 0; }
            buildLevel();
            for (int i = 0; i < 2; i++) {
                Player p = players[i];
                p.joined = i == 0 || twoP;
                resetPlayer(p, fresh || p.out);
                p.placed = 0;
            }
            allDone = false;
            state = PLAY;
            levelPulse = 1;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            pop(W / 2, MY + 5 * T, "第 " + level + " 关 · " + LEVEL_NAMES[level - 1], Color.WHITE, 60);
        }

        private void levelClear() {
            state = CLEAR;
            cardT = -0.5f;
            score += 500; scorePulse = 1;
            if (level < MAX_LEVEL) {
                if (level + 1 > unlocked) { unlocked = level + 1; prefs.edit().putInt("unlocked" + keySuffix, unlocked).apply(); }
            } else allDone = true;
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
            float x = MX + (doorX + 0.5f) * T, y = MY + (doorY + 0.5f) * T;
            for (int i = 0; i < 4; i++) sparks(x, y, 12, i % 2 == 0 ? Color.rgb(255, 235, 59) : Color.rgb(129, 212, 250));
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

        private void releaseKeys() { for (Player p : players) for (int d = 0; d < 4; d++) p.held[d] = false; }

        void onLeave() {
            hidden2 = true;
            releaseKeys();
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden2 = false; lastFrame = 0; kick(); }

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
            if (state == OVER || state == CLEAR) { state = TITLE; cardT = 0; pickLevel = Math.min(unlocked, level); previewLevel(); return false; }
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

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PLAY) {
                Player p = players[twoP && pad ? 1 : 0];
                int d = dirOf(k);
                if (d >= 0) {
                    if (!p.held[d]) { p.held[d] = true; p.pressAt[d] = ++pressClock; }
                    return true;
                }
                if (isOk(k)) { if (repeat == 0) placeBomb(p); return true; }
                return false;
            }
            if (repeat > 0) return true;
            if (state == TITLE && (k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y
                    || k == KeyEvent.KEYCODE_1 || k == KeyEvent.KEYCODE_2)) {
                twoP = k == KeyEvent.KEYCODE_1 ? false : k == KeyEvent.KEYCODE_2 || !twoP;
                prefs.edit().putBoolean("twoP", twoP).apply();
                modePulse = 1;
                sound(Sfx.CLICK);
                return true;
            }
            if (isOk(k)) {
                if (state == TITLE) startLevel(pickLevel, true);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.3f) {
                    if (allDone) { state = TITLE; cardT = 0; pickLevel = unlocked; previewLevel(); }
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
                    else if (state == TITLE && pickLevel > 1) { pickLevel--; levelPulse = 1; sound(Sfx.TICK); previewLevel(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && pickLevel < unlocked) { pickLevel++; levelPulse = 1; sound(Sfx.TICK); previewLevel(); }
                    return true;
            }
            return false;
        }

        boolean keyUp(int k, boolean pad) {
            int d = dirOf(k);
            if (d < 0) return false;
            players[twoP && pad ? 1 : 0].held[d] = false;
            if (!twoP) players[0].held[d] = false;
            return true;
        }

        private void previewLevel() { level = pickLevel; buildLevel(); }

        private int heldDir(Player p) {
            int best = -1; long at = -1;
            for (int d = 0; d < 4; d++) if (p.held[d] && p.pressAt[d] > at) { at = p.pressAt[d]; best = d; }
            return best;
        }

        // ------------------------------------------------------------ 规则

        private Bomb bombAt(int x, int y) {
            for (int i = 0; i < bombs.size(); i++) { Bomb b = bombs.get(i); if (b.x == x && b.y == y) return b; }
            return null;
        }

        private boolean canEnter(Player p, int x, int y) {
            if (x < 0 || y < 0 || x >= COLS || y >= ROWS || grid[y][x] != EMPTY) return false;
            Bomb b = bombAt(x, y);
            return b == null || (b.pass & (1 << p.id)) != 0;
        }

        private boolean enemyOpen(int x, int y) {
            return x >= 0 && y >= 0 && x < COLS && y < ROWS && grid[y][x] == EMPTY && bombAt(x, y) == null;
        }

        private int nearX(Player p) { return p.dir >= 0 && p.prog >= 0.5f ? p.tx + DX[p.dir] : p.tx; }
        private int nearY(Player p) { return p.dir >= 0 && p.prog >= 0.5f ? p.ty + DY[p.dir] : p.ty; }
        private float fx(Player p) { return p.tx + (p.dir >= 0 ? DX[p.dir] * p.prog : 0); }
        private float fy(Player p) { return p.ty + (p.dir >= 0 ? DY[p.dir] * p.prog : 0); }

        private boolean occupies(Player p, int x, int y) {
            if (p.tx == x && p.ty == y) return true;
            return p.dir >= 0 && p.prog > 0 && p.tx + DX[p.dir] == x && p.ty + DY[p.dir] == y;
        }

        private void placeBomb(Player p) {
            if (!p.joined || p.out || p.dying || p.placed >= p.bombs) return;
            int x = nearX(p), y = nearY(p);
            if (grid[y][x] != EMPTY || bombAt(x, y) != null) return;
            Bomb b = new Bomb();
            b.x = x; b.y = y; b.owner = p.id; b.range = p.fire; b.fuse = fuseTime;
            for (Player q : players) if (q.joined && !q.out && occupies(q, x, y)) b.pass |= 1 << q.id;
            bombs.add(b);
            p.placed++;
            sound(Sfx.PLACE);
        }

        private void explode(Bomb b) {
            bombs.remove(b);
            players[b.owner].placed = Math.max(0, players[b.owner].placed - 1);
            Blast bl = new Blast();
            bl.x = b.x; bl.y = b.y;
            for (int d = 0; d < 4; d++) {
                int len = 0;
                for (int k = 1; k <= b.range; k++) {
                    int x = b.x + DX[d] * k, y = b.y + DY[d] * k;
                    if (grid[y][x] == PILLAR) break;
                    len = k;
                    if (grid[y][x] == CRATE) { breakCrate(x, y); break; }
                    Bomb o = bombAt(x, y);
                    if (o != null) { o.fuse = Math.min(o.fuse, 0.08f); break; }   // 连锁爆炸
                }
                bl.len[d] = len;
            }
            blasts.add(bl);
            shake = Math.max(shake, 0.18f);
            sound(Sfx.BOOM);
        }

        private void breakCrate(int x, int y) {
            grid[y][x] = EMPTY;
            Break br = new Break(); br.x = x; br.y = y; breaks.add(br);
            score += 10; scorePulse = 1;
            float cx = MX + (x + 0.5f) * T, cy = MY + (y + 0.5f) * T;
            for (int i = 0; i < 8 && bits.size() < 240; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 120 + random.nextFloat() * 240;
                b.x = cx; b.y = cy; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
                b.max = b.life = 0.45f + random.nextFloat() * 0.3f; b.color = Color.rgb(188, 124, 72);
                bits.add(b);
            }
            int h = hidden[y][x];
            hidden[y][x] = -1;
            if (h == I_DOOR) { doorRevealed = true; doorShowT = 0; }
            else if (h >= 0) { Item it = new Item(); it.x = x; it.y = y; it.kind = h; it.age = -0.3f; items.add(it); }
            sound(Sfx.CRATE);
        }

        private boolean inBlast(int x, int y) {
            for (int i = 0; i < blasts.size(); i++) {
                Blast b = blasts.get(i);
                if (b.t > 0.5f) continue;
                if (x == b.x && y == b.y) return true;
                if (x == b.x && y < b.y && b.y - y <= b.len[0]) return true;
                if (x == b.x && y > b.y && y - b.y <= b.len[2]) return true;
                if (y == b.y && x > b.x && x - b.x <= b.len[1]) return true;
                if (y == b.y && x < b.x && b.x - x <= b.len[3]) return true;
            }
            return false;
        }

        // ------------------------------------------------------------ 更新

        private void kick() {
            if (!frameScheduled && !hidden2) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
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
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; if (b.life <= 0) it.remove();
            }
            scorePulse = Math.max(0, scorePulse - dt * 4);
            levelPulse = Math.max(0, levelPulse - dt * 3);
            modePulse = Math.max(0, modePulse - dt * 3);
            shake = Math.max(0, shake - dt);
            cardT = Math.min(1, cardT + dt / 0.4f);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            for (Enemy e : enemies) e.hop += dt;
            if (state != PLAY) return;

            for (Iterator<Break> it = breaks.iterator(); it.hasNext(); ) { Break b = it.next(); b.t += dt; if (b.t > 0.4f) it.remove(); }
            for (Item it : items) it.age += dt;
            for (Iterator<Blast> it = blasts.iterator(); it.hasNext(); ) { Blast b = it.next(); b.t += dt; if (b.t > 0.65f) it.remove(); }
            // 炸弹：倒计时、走开以后就不能再穿过去
            for (int i = bombs.size() - 1; i >= 0; i--) {
                if (i >= bombs.size()) continue;
                Bomb b = bombs.get(i);
                b.age += dt;
                for (Player q : players) if ((b.pass & (1 << q.id)) != 0 && !occupies(q, b.x, b.y)) b.pass &= ~(1 << q.id);
                b.fuse -= dt;
                if (b.fuse <= 0) explode(b);
            }
            if (doorRevealed) doorShowT += dt;
            float doorTarget = doorRevealed && enemiesLeft == 0 ? 1 : 0;
            if (doorTarget > 0 && doorOpenT == 0) { sound(Sfx.DOOR); pop(MX + (doorX + 0.5f) * T, MY + doorY * T, "门开啦！", Color.rgb(255, 235, 59), 46); }
            doorOpenT = doorTarget > 0 ? Math.min(1, doorOpenT + dt / 0.6f) : 0;

            for (Player p : players) if (p.joined && !p.out) updatePlayer(p, dt);
            if (state != PLAY) return;
            for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); ) {
                Enemy e = it.next();
                if (e.dead) { e.deadT += dt; if (e.deadT > 0.35f) it.remove(); continue; }
                moveEnemy(e, dt);
                int ex = e.prog >= 0.5f ? e.tx + DX[e.dir] : e.tx, ey = e.prog >= 0.5f ? e.ty + DY[e.dir] : e.ty;
                if (inBlast(ex, ey)) {
                    e.dead = true; e.deadT = 0; enemiesLeft--; popped++;
                    int pts = e.type == 0 ? 100 : 200;
                    score += pts; scorePulse = 1;
                    float x = MX + (efx(e) + 0.5f) * T, y = MY + (efy(e) + 0.5f) * T;
                    pop(x, y - 30, "+" + pts, Color.rgb(255, 235, 59), 46);
                    sparks(x, y, 16, e.type == 0 ? Color.rgb(129, 199, 132) : Color.rgb(244, 143, 177));
                    sparks(x, y, 6, Color.rgb(255, 235, 59));
                    sound(Sfx.POP);
                    if (enemiesLeft == 0 && !doorRevealed) pop(W / 2, MY + 5 * T, "小怪都变成星星啦！找出口 🚪", Color.WHITE, 44);
                    continue;
                }
                // 碰到玩家
                for (Player p : players) {
                    if (!p.joined || p.out || p.dying) continue;
                    float dx = fx(p) - efx(e), dy = fy(p) - efy(e);
                    if (dx * dx + dy * dy > 0.55f * 0.55f) continue;
                    if (baby) {   // 宝宝模式：咚地弹开，不扣命
                        if (p.bonk <= 0) {
                            p.bonk = 0.9f;
                            reverseEnemy(e);
                            pop(MX + (fx(p) + 0.5f) * T, MY + fy(p) * T, "咚！", Color.WHITE, 40);
                            sound(Sfx.BONK);
                        }
                    } else if (p.shield <= 0) hurt(p);
                }
            }
        }

        private float efx(Enemy e) { return e.tx + DX[e.dir] * e.prog; }
        private float efy(Enemy e) { return e.ty + DY[e.dir] * e.prog; }

        private void reverseEnemy(Enemy e) {
            if (e.prog > 0) { e.tx += DX[e.dir]; e.ty += DY[e.dir]; e.prog = 1 - e.prog; }
            e.dir = (e.dir + 2) % 4;
        }

        private void hurt(Player p) {
            p.dying = true; p.dyingT = 0;
            for (int d = 0; d < 4; d++) p.held[d] = false;
            sound(Sfx.OUCH);
        }

        private void updatePlayer(Player p, float dt) {
            p.shield = Math.max(0, p.shield - dt);
            p.bonk = Math.max(0, p.bonk - dt);
            p.land = Math.max(0, p.land - dt * 5);
            p.spawnT += dt;
            if (p.dying) {
                p.dyingT += dt;
                if (p.dyingT >= 1.3f) {
                    p.lives--;
                    if (p.lives <= 0) {
                        p.lives = 0; p.out = true; p.dying = false;
                        boolean anyone = false;
                        for (Player q : players) if (q.joined && !q.out) anyone = true;
                        if (!anyone) gameOver();
                    } else {
                        resetPlayer(p, false);
                        pop(MX + (p.tx + 0.5f) * T, MY + p.ty * T, "加油！", Color.WHITE, 40);
                    }
                }
                return;
            }
            movePlayer(p, dt);
            int nx = nearX(p), ny = nearY(p);
            if (p.shield <= 0 && inBlast(nx, ny)) { hurt(p); return; }
            for (Iterator<Item> it = items.iterator(); it.hasNext(); ) {
                Item item = it.next();
                if (item.age < 0 || item.x != nx || item.y != ny) continue;
                it.remove();
                String msg;
                if (item.kind == I_BOMB) { p.bombs = Math.min(6, p.bombs + 1); msg = "炸弹 +1"; }
                else if (item.kind == I_FIRE) { p.fire = Math.min(6, p.fire + 1); msg = "火焰变长"; }
                else { p.speed = Math.min(3, p.speed + 1); msg = "跑得更快"; }
                score += 50; scorePulse = 1;
                float x = MX + (nx + 0.5f) * T, y = MY + (ny + 0.5f) * T;
                pop(x, y - 30, msg, Color.rgb(255, 235, 59), 40);
                sparks(x, y, 12, Color.rgb(255, 241, 118));
                sound(Sfx.ITEM);
            }
            if (doorOpenT >= 1 && nx == doorX && ny == doorY && Math.abs(p.prog) < 0.35f + (p.dir < 0 ? 1 : 0)) levelClear();
        }

        private void movePlayer(Player p, float dt) {
            int want = heldDir(p);
            float target = (baby ? 3.0f : 3.3f) + 0.6f * p.speed;
            if (p.dir < 0) p.v = target * 0.4f;
            p.v += (target - p.v) * Math.min(1, dt * 8);   // 起步慢慢加速
            float d = p.v * dt;
            if (p.dir >= 0 && want == (p.dir + 2) % 4 && p.prog > 0) {   // 中途掉头
                p.tx += DX[p.dir]; p.ty += DY[p.dir]; p.dir = want; p.prog = 1 - p.prog;
            }
            int guard = 0;
            while (d > 0 && guard++ < 4) {
                if (p.prog == 0) {
                    if (want < 0) { if (p.dir >= 0) p.land = 1; p.dir = -1; break; }
                    p.face = want;
                    if (canEnter(p, p.tx + DX[want], p.ty + DY[want])) p.dir = want;
                    else {   // 被挡住：停下来，轻轻一顿
                        if (p.dir >= 0) p.land = 1;
                        p.dir = -1; break;
                    }
                }
                float step = Math.min(d, 1 - p.prog);
                p.prog += step; d -= step;
                p.walk += step * (float) Math.PI;
                if (p.prog >= 1 - 1e-4f) { p.tx += DX[p.dir]; p.ty += DY[p.dir]; p.prog = 0; }
            }
            if (p.dir >= 0) p.face = p.dir;
        }

        private void moveEnemy(Enemy e, float dt) {
            float d = e.speed * dt;
            // 前面突然放了炸弹：掉头
            if (e.prog > 0 && !enemyOpen(e.tx + DX[e.dir], e.ty + DY[e.dir]) && bombAt(e.tx + DX[e.dir], e.ty + DY[e.dir]) != null) reverseEnemy(e);
            int guard = 0;
            while (d > 0 && guard++ < 4) {
                if (e.prog == 0) {
                    int nd = chooseEnemyDir(e);
                    if (nd < 0) return;   // 被围住了：原地蹦蹦
                    e.dir = nd;
                }
                float step = Math.min(d, 1 - e.prog);
                e.prog += step; d -= step;
                if (e.prog >= 1 - 1e-4f) { e.tx += DX[e.dir]; e.ty += DY[e.dir]; e.prog = 0; }
            }
        }

        private final int[] opt = new int[4];

        private int chooseEnemyDir(Enemy e) {
            int n = 0, back = (e.dir + 2) % 4;
            for (int d = 0; d < 4; d++) if (d != back && enemyOpen(e.tx + DX[d], e.ty + DY[d])) opt[n++] = d;
            if (n == 0) return enemyOpen(e.tx + DX[back], e.ty + DY[back]) ? back : -1;
            if (e.type == 1) {   // 蹦蹦球：看到同一行或同一列的小朋友就追过去
                for (Player p : players) {
                    if (!p.joined || p.out || p.dying) continue;
                    int px = nearX(p), py = nearY(p);
                    int want = -1;
                    if (px == e.tx && Math.abs(py - e.ty) <= 5) want = py < e.ty ? 0 : 2;
                    else if (py == e.ty && Math.abs(px - e.tx) <= 5) want = px > e.tx ? 1 : 3;
                    if (want >= 0) for (int i = 0; i < n; i++) if (opt[i] == want) return want;
                }
            }
            for (int i = 0; i < n; i++) if (opt[i] == e.dir && random.nextFloat() < 0.7f) return e.dir;   // 大多数时候直走
            return opt[random.nextInt(n)];
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 240; i++) {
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
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2 + shx * s; oy = (h - H * s) / 2 + shy * s;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(255, 224, 178), Color.rgb(255, 183, 120), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawFloor(c);
            // 出口小门
            if (doorRevealed) drawDoor(c);
            for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) if (grid[y][x] == CRATE) drawCrate(c, x, y, 1);
            for (Break b : breaks) drawCrate(c, b.x, b.y, 1 - easeInCubic(Math.min(1, b.t / 0.4f)));
            // 所有小怪都没了而门还藏着：门所在的箱子一闪一闪地提示
            if (!doorRevealed && enemiesLeft == 0 && state == PLAY && grid[doorY][doorX] == CRATE) {
                float a = 0.5f + 0.5f * (float) Math.sin(time * 5);
                text.setTextSize(30 * s);
                text.setColor(Color.argb((int) (255 * a), 255, 255, 255));
                c.drawText("✦", X(MX + (doorX + 0.8f) * T), Y(MY + (doorY + 0.3f) * T), text);
            }
            for (Item it : items) drawItem(c, it);
            for (Bomb b : bombs) drawBomb(c, b);
            for (Blast b : blasts) drawBlast(c, b);
            for (Enemy e : enemies) drawEnemy(c, e);
            if (state != TITLE) for (Player p : players) if (p.joined && !p.out) drawPlayer(c, p);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(28 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    rect.set(X(b.x - 6), Y(b.y - 4), X(b.x + 6), Y(b.y + 4));
                    c.drawRoundRect(rect, 2 * s, 2 * s, paint);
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

        /** 地板和石柱画一次存进 Bitmap。 */
        private void drawFloor(Canvas c) {
            int bw = Math.max(1, Math.round(COLS * T * s)), bh = Math.max(1, Math.round(ROWS * T * s));
            if (floorBmp == null || floorLevel != level || floorS != s) {
                if (floorBmp == null || floorBmp.getWidth() != bw || floorBmp.getHeight() != bh) {
                    if (floorBmp != null) floorBmp.recycle();
                    floorBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                }
                floorBmp.eraseColor(Color.TRANSPARENT);
                Canvas bc = new Canvas(floorBmp);
                bc.scale(s, s);
                int li = level - 1;
                for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) {
                    float l = x * T, t = y * T;
                    boolean wall = x == 0 || y == 0 || x == COLS - 1 || y == ROWS - 1 || (x % 2 == 0 && y % 2 == 0);
                    if (!wall) {
                        paint.setColor((x + y) % 2 == 0 ? FLOOR_A[li] : FLOOR_B[li]);
                        bc.drawRect(l, t, l + T, t + T, paint);
                        continue;
                    }
                    paint.setColor(Color.rgb(84, 110, 122));
                    rect.set(l + 2, t + 4, l + T - 2, t + T);
                    bc.drawRoundRect(rect, 14, 14, paint);
                    paint.setColor(Color.rgb(144, 164, 174));
                    rect.set(l + 2, t + 2, l + T - 2, t + T - 8);
                    bc.drawRoundRect(rect, 14, 14, paint);
                    paint.setColor(Color.rgb(176, 190, 197));
                    rect.set(l + 10, t + 8, l + T - 22, t + 18);
                    bc.drawRoundRect(rect, 5, 5, paint);
                }
                floorLevel = level; floorS = s;
            }
            c.drawBitmap(floorBmp, X(MX), Y(MY), null);
        }

        private void drawCrate(Canvas c, int x, int y, float k) {
            if (k <= 0.01f) return;
            float cx = MX + (x + 0.5f) * T, cy = MY + (y + 0.5f) * T, r = (T / 2 - 4) * k;
            paint.setColor(Color.rgb(141, 85, 46));
            rect.set(X(cx - r), Y(cy - r + 3), X(cx + r), Y(cy + r + 3));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            paint.setColor(Color.rgb(205, 133, 72));
            rect.set(X(cx - r), Y(cy - r), X(cx + r), Y(cy + r - 3));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            paint.setColor(Color.rgb(165, 101, 52));
            float b = 7 * k;
            rect.set(X(cx - r + b), Y(cy - r + b), X(cx + r - b), Y(cy + r - b - 3));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4 * s * k);
            c.drawRoundRect(rect, 4 * s, 4 * s, paint);
            c.drawLine(X(cx - r + b), Y(cy - r + b), X(cx + r - b), Y(cy + r - b - 3), paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawDoor(Canvas c) {
            float cx = MX + (doorX + 0.5f) * T, cy = MY + (doorY + 0.5f) * T;
            float k = easeOutBack(Math.min(1, doorShowT / 0.4f));
            float open = easeInOutCubic(doorOpenT);
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            if (open > 0) {   // 打开后有一圈光
                paint.setColor(Color.argb((int) (110 * open * (0.7f + 0.3f * Math.sin(time * 5))), 255, 241, 118));
                c.drawCircle(X(cx), Y(cy), (34 + 6 * (float) Math.sin(time * 4)) * s, paint);
            }
            paint.setColor(Color.rgb(93, 64, 55));
            rect.set(X(cx - 24), Y(cy - 28), X(cx + 24), Y(cy + 30));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setColor(Color.rgb(255, 249, 196));   // 门里的光
            rect.set(X(cx - 19), Y(cy - 23), X(cx + 19), Y(cy + 30));
            c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            // 门板：打开时往一边转（变窄）
            float wDoor = 38 * (1 - 0.8f * open);
            paint.setColor(Color.rgb(255, 138, 101));
            rect.set(X(cx - 19), Y(cy - 23), X(cx - 19 + wDoor), Y(cy + 30));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(cx - 19 + wDoor - 7 * (1 - open)), Y(cy + 4), 3.5f * s, paint);
            c.restore();
        }

        private void drawItem(Canvas c, Item it) {
            if (it.age < 0) return;
            float cx = MX + (it.x + 0.5f) * T, cy = MY + (it.y + 0.5f) * T + (float) Math.sin(time * 4 + it.x) * 3;
            float k = easeOutBack(Math.min(1, it.age / 0.35f));
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            paint.setColor(it.kind == I_BOMB ? Color.rgb(129, 212, 250) : it.kind == I_FIRE ? Color.rgb(255, 171, 145) : Color.rgb(197, 225, 165));
            rect.set(X(cx - 27), Y(cy - 27), X(cx + 27), Y(cy + 27));
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            rect.set(X(cx - 22), Y(cy - 23), X(cx + 22), Y(cy - 12));
            c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            text.setTextSize(34 * s);
            text.setColor(Color.WHITE);
            c.drawText(ITEM_EMOJI[it.kind], X(cx), Y(cy) + 12 * s, text);
            c.restore();
        }

        private void drawBomb(Canvas c, Bomb b) {
            float cx = MX + (b.x + 0.5f) * T, cy = MY + (b.y + 0.55f) * T;
            float appear = easeOutBack(Math.min(1, b.age / 0.25f));
            float hurry = 1 - b.fuse / fuseTime;
            float beat = (float) Math.sin(b.age * (6 + 14 * hurry));
            float sx = appear * (1 + 0.07f * beat), sy = appear * (1 - 0.07f * beat);
            c.save();
            c.translate(X(cx), Y(cy));
            c.scale(s * sx, s * sy);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-24, 18, 24, 28);
            c.drawOval(rect, paint);
            paint.setColor(hurry > 0.75f && ((int) (b.age * 10)) % 2 == 0 ? Color.rgb(239, 83, 80) : Color.rgb(48, 63, 159));
            c.drawCircle(0, 0, 25, paint);
            paint.setColor(Color.rgb(121, 134, 203));
            c.drawCircle(-8, -8, 7, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-10, -10, 3, paint);
            paint.setColor(Color.rgb(97, 97, 97));
            rect.set(-6, -30, 6, -21);
            c.drawRoundRect(rect, 3, 3, paint);
            // 引线越烧越短
            paint.setColor(Color.rgb(161, 136, 127));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.5f);
            float fl = 16 * (1 - hurry);
            path.reset(); path.moveTo(0, -30); path.quadTo(4, -30 - fl * 0.7f, 2 + fl * 0.6f, -30 - fl);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            float fx = 2 + fl * 0.6f, fy = -30 - fl;
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(fx, fy, 5 + 2 * (float) Math.sin(time * 30), paint);
            paint.setColor(Color.rgb(255, 255, 255));
            c.drawCircle(fx, fy, 2.2f, paint);
            c.restore();
        }

        /** 十字火焰：从中间往四边“噗”地长出去，再慢慢收回、变淡。 */
        private void drawBlast(Canvas c, Blast b) {
            float grow = easeOutCubic(Math.min(1, b.t / 0.15f));
            float fade = b.t < 0.4f ? 1 : 1 - easeInCubic(Math.min(1, (b.t - 0.4f) / 0.25f));
            float thick = (b.t < 0.4f ? 1 : 1 - 0.6f * easeInCubic((b.t - 0.4f) / 0.25f));
            float cx = MX + (b.x + 0.5f) * T, cy = MY + (b.y + 0.5f) * T;
            for (int layer = 0; layer < 3; layer++) {
                int col = layer == 0 ? Color.rgb(255, 112, 67) : layer == 1 ? Color.rgb(255, 202, 40) : Color.rgb(255, 253, 231);
                float half = (layer == 0 ? 30 : layer == 1 ? 21 : 11) * thick * (0.92f + 0.08f * (float) Math.sin(time * 40 + layer));
                paint.setColor((col & 0x00FFFFFF) | ((int) (255 * fade) << 24));
                float up = b.len[0] * T * grow, dn = b.len[2] * T * grow, rt = b.len[1] * T * grow, lf = b.len[3] * T * grow;
                rect.set(X(cx - half), Y(cy - half - up), X(cx + half), Y(cy + half + dn));
                c.drawRoundRect(rect, half * s, half * s, paint);
                rect.set(X(cx - half - lf), Y(cy - half), X(cx + half + rt), Y(cy + half));
                c.drawRoundRect(rect, half * s, half * s, paint);
                c.drawCircle(X(cx), Y(cy), (half + 6) * s, paint);
            }
        }

        private void drawEnemy(Canvas c, Enemy e) {
            float gx = efx(e), gy = efy(e);
            float cx = MX + (gx + 0.5f) * T, cy = MY + (gy + 0.5f) * T;
            float k = 1, alpha = 1;
            if (e.dead) {   // 变成星星：先鼓起来再消失
                float t = Math.min(1, e.deadT / 0.35f);
                k = 1 + 0.5f * easeOutCubic(t);
                alpha = 1 - t;
            }
            int a = (int) (255 * alpha);
            c.save();
            if (e.type == 0) {   // 软糖虫：绿色果冻，一扭一扭
                float wob = (float) Math.sin(e.hop * 8) * 0.08f;
                c.translate(X(cx), Y(cy + 14));
                c.scale(s * k * (1 + wob), s * k * (1 - wob));
                paint.setColor(Color.argb(a, 102, 187, 106));
                path.reset();
                path.moveTo(-26, 12);
                path.cubicTo(-28, -22, -14, -36, 0, -36);
                path.cubicTo(14, -36, 28, -22, 26, 12);
                path.close();
                c.drawPath(path, paint);
                paint.setColor(Color.argb((int) (120 * alpha), 255, 255, 255));
                c.drawCircle(-10, -24, 5, paint);
                faceEyes(c, e, -9, -12, a);
                paint.setColor(Color.argb(a, 46, 125, 50));
                rect.set(-6, -4, 6, 4);
                c.drawArc(rect, 0, 180, true, paint);
            } else {   // 蹦蹦球：粉色毛球，头上一根小天线，一蹦一蹦
                float hop = Math.abs((float) Math.sin(e.hop * 7)) * 10;
                float sq = hop < 2 ? 0.1f : 0;
                c.translate(X(cx), Y(cy + 4 - hop));
                c.scale(s * k * (1 + sq), s * k * (1 - sq));
                paint.setColor(Color.argb(a, 240, 98, 146));
                paint.setStrokeWidth(3);
                c.drawLine(0, -22, 4, -36, paint);
                paint.setColor(Color.argb(a, 255, 235, 59));
                c.drawCircle(4, -37, 5, paint);
                paint.setColor(Color.argb(a, 244, 143, 177));
                c.drawCircle(0, 0, 24, paint);
                for (int i = 0; i < 8; i++) {   // 毛茸茸的边
                    double an = i * Math.PI / 4 + e.hop;
                    c.drawCircle((float) Math.cos(an) * 22, (float) Math.sin(an) * 22, 6, paint);
                }
                faceEyes(c, e, -9, -4, a);
                paint.setColor(Color.argb(a, 173, 20, 87));
                c.drawCircle(0, 9, 3.5f, paint);
            }
            c.restore();
        }

        private void faceEyes(Canvas c, Enemy e, float lx, float ey, int a) {
            float ex = DX[e.dir] * 2.5f, eyy = DY[e.dir] * 2f;
            for (int sd = -1; sd <= 1; sd += 2) {
                float x = sd * -lx;
                paint.setColor(Color.argb(a, 255, 255, 255));
                c.drawCircle(x, ey, 7, paint);
                paint.setColor(Color.argb(a, 33, 33, 33));
                c.drawCircle(x + ex, ey + eyy, 4, paint);
            }
        }

        /** 小炸弹侠：圆圆的小朋友，戴毛线帽（1P 红色、2P 蓝色）。 */
        private void drawPlayer(Canvas c, Player p) {
            if (p.shield > 0 && !p.dying && ((int) (p.shield * 10)) % 2 == 0) return;   // 刚出生时闪一闪，表示有保护
            float gx = fx(p), gy = fy(p);
            float cx = MX + (gx + 0.5f) * T, cy = MY + (gy + 0.5f) * T;
            boolean walking = p.dir >= 0;
            float hop = walking ? -Math.abs((float) Math.sin(p.walk)) * 5 : 0;
            float sq = p.land * 0.12f + (p.bonk > 0.6f ? (float) Math.sin((0.9f - p.bonk) * 30) * 0.12f : 0);
            float k = easeOutBack(Math.min(1, p.spawnT / 0.4f)), rot = 0;
            if (p.dying) {
                float t = Math.min(1, p.dyingT / 1.1f);
                rot = 540 * easeInCubic(t);
                k *= 1 - 0.8f * easeInCubic(t);
            }
            c.save();
            c.translate(X(cx), Y(cy + hop + 6));
            c.rotate(rot);
            c.scale(s * k * (1 + sq), s * k * (1 - sq));
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(-20, 22, 20, 30);
            c.drawOval(rect, paint);
            // 小脚
            float step = walking ? (float) Math.sin(p.walk * 2) * 5 : 0;
            paint.setColor(Color.rgb(93, 64, 55));
            rect.set(-17, 18 + step * 0.3f, -3, 28); c.drawRoundRect(rect, 6, 6, paint);
            rect.set(3, 18 - step * 0.3f, 17, 28); c.drawRoundRect(rect, 6, 6, paint);
            // 身体
            paint.setColor(Color.WHITE);
            c.drawCircle(0, 6, 19, paint);
            paint.setColor(HAT[p.id]);
            rect.set(-12, 10, 12, 18);
            c.drawRoundRect(rect, 4, 4, paint);
            // 头
            paint.setColor(Color.rgb(255, 224, 189));
            c.drawCircle(0, -12, 18, paint);
            // 毛线帽
            paint.setColor(HAT[p.id]);
            rect.set(-19, -32, 19, -4);
            c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(Color.WHITE);
            rect.set(-20, -20, 20, -13);
            c.drawRoundRect(rect, 4, 4, paint);
            c.drawCircle(0, -33, 6, paint);
            // 眼睛：看着走的方向
            float ex = p.face == 1 ? 4 : p.face == 3 ? -4 : 0, ey = p.face == 0 ? -2 : p.face == 2 ? 2 : 0;
            if (p.dying || p.bonk > 0.5f) {
                paint.setColor(Color.rgb(62, 39, 35));
                paint.setStrokeWidth(2.5f);
                for (int sd = -1; sd <= 1; sd += 2) {
                    float x0 = sd * 7;
                    c.drawLine(x0 - 3.5f, -11, x0 + 3.5f, -4, paint);
                    c.drawLine(x0 + 3.5f, -11, x0 - 3.5f, -4, paint);
                }
            } else if (p.face != 0) {
                paint.setColor(Color.rgb(62, 39, 35));
                c.drawCircle(-7 + ex, -8 + ey, 3.5f, paint);
                c.drawCircle(7 + ex, -8 + ey, 3.5f, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(-6 + ex, -9.5f + ey, 1.2f, paint);
                c.drawCircle(8 + ex, -9.5f + ey, 1.2f, paint);
                paint.setColor(Color.argb(160, 255, 138, 128));
                c.drawCircle(-12 + ex * 0.4f, -2, 3.5f, paint);
                c.drawCircle(12 + ex * 0.4f, -2, 3.5f, paint);
            }
            c.restore();
            if (p.dying && p.dyingT > 0.3f) {
                for (int i = 0; i < 3; i++) {
                    double an = time * 7 + i * Math.PI * 2 / 3;
                    text.setTextSize(22 * s);
                    text.setColor(Color.rgb(255, 235, 59));
                    c.drawText("★", X(cx + (float) Math.cos(an) * 28), Y(cy - 30 + (float) Math.sin(an) * 8), text);
                }
            }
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
            float size = 34 * s, cy = Y(50), left = X(40);
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best, lv = "第 " + level + " 关", en = "小怪 " + enemiesLeft;
            float wa = Math.max(pw("得分 88888", size), pw(a, size)), wb = Math.max(pw("最高 88888", size), pw(b, size));
            float wl = pw("第 8 关", size), we = Math.max(pw("小怪 88", size), pw(en, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            pill(c, left + wa + wb + size * 1.2f + wl / 2, cy, lv, size, Color.rgb(178, 255, 89), 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI), wl);
            pill(c, X(W - 40) - we / 2, cy, en, size, enemiesLeft == 0 ? Color.rgb(178, 255, 89) : Color.WHITE, 1, we);
            // 两边的小面板：1P 在左，2P 在右
            for (int i = 0; i < 2; i++) {
                Player p = players[i];
                if (!p.joined) continue;
                float px = i == 0 ? MX / 2 : W - MX / 2, ps = 30 * s, pwid = 200 * s;
                float top = MY + 60;
                pill(c, X(px), Y(top), (i == 0 ? "1P" : "2P") + (p.out ? " 休息中" : ""), ps, HAT[i], 1, pwid);
                pill(c, X(px), Y(top + 64), (p.lives > 0 ? "❤ " : "♡ ") + p.lives, ps, Color.rgb(239, 83, 80), 1, pwid);
                pill(c, X(px), Y(top + 128), "💣 " + p.bombs, ps, Color.WHITE, 1, pwid);
                pill(c, X(px), Y(top + 192), "🔥 " + p.fire, ps, Color.WHITE, 1, pwid);
                pill(c, X(px), Y(top + 256), "👟 " + (p.speed + 1), ps, Color.WHITE, 1, pwid);
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float bsz = 28 * s;
                pill(c, X(MX / 2), Y(MY + 380), bs, bsz, Color.rgb(255, 205, 210), 1, 200 * s);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 900 * s, ch = 540 * s, cx = w / 2f, cy = h * 0.52f, rad = 36 * s;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 62, 39, 35));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(255, 202, 40);
            if (state == TITLE) {
                title = "炸弹小子";
                sub = "◀  第 " + pickLevel + " 关 · " + LEVEL_NAMES[pickLevel - 1] + "  ▶";
                l1 = "按住方向键走 · OK 放炸弹 · 炸开箱子找出口";
                l2 = (twoP ? "【双人】遥控器 1P · 手柄 2P" : "【单人】") + "　　手柄按 X 切换单人 / 双人";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "得分 " + score + " · 第 " + level + " 关";
                l1 = "◀ 重新开始这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == CLEAR) {
                title = allDone ? "全部通关！太厉害了！" : "过关啦！"; tc = Color.rgb(178, 255, 89);
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = allDone ? "八个地方都闯过啦" : "下一关：" + LEVEL_NAMES[level];
                hint = allDone ? "按 OK 键回到开始" : "按 OK 键去下一关";
            } else {
                title = "差一点点！"; tc = Color.WHITE;
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "把 " + popped + " 只小怪变成了星星";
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
            if (state == TITLE) drawTitleDemo(c, cx, y + ch * 0.5f);
            text.setTextSize(28 * s);
            text.setColor(Color.argb(220, 255, 255, 255));
            float ly = state == TITLE ? 0.64f : 0.52f;
            c.drawText(l1, cx, y + ch * ly, text);
            if (l2 != null) {
                float mk = 1 + 0.08f * (float) Math.sin(modePulse * Math.PI);
                text.setTextSize(28 * s * mk);
                text.setColor(twoP ? Color.rgb(129, 212, 250) : Color.argb(220, 255, 255, 255));
                c.drawText(l2, cx, y + ch * (ly + 0.08f), text);
                text.setTextSize(28 * s);
                text.setColor(Color.argb(220, 255, 255, 255));
            }
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.8f, text);
            text.setColor(Color.rgb(255, 235, 59));
            text.setTextSize(40 * s);
            c.drawText(hint, cx, y + ch * 0.92f, text);
            c.restore();
        }

        /** 开始卡片上的示范：一颗炸弹一闪一闪，然后“噗”地炸成十字。 */
        private void drawTitleDemo(Canvas c, float cx, float cy) {
            float cyc = time % 2.6f;
            float sox = ox, soy = oy;
            ox = cx - (MX + 7.5f * T) * s; oy = cy - (MY + 0.5f * T) * s;
            if (cyc < 1.8f) {
                demoBomb.x = 7; demoBomb.y = 0; demoBomb.age = cyc; demoBomb.fuse = fuseTime * (1 - cyc / 1.8f);
                drawBomb(c, demoBomb);
            } else {
                demoBlast.x = 7; demoBlast.y = 0; demoBlast.len[0] = 0; demoBlast.len[2] = 0; demoBlast.len[1] = 2; demoBlast.len[3] = 2;
                demoBlast.t = (cyc - 1.8f) * 0.8f;
                drawBlast(c, demoBlast);
            }
            ox = sox; oy = soy;
        }

        private final Bomb demoBomb = new Bomb();
        private final Blast demoBlast = new Blast();
    }
}
