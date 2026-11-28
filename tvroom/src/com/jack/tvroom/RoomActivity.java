package com.jack.tvroom;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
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
 * 我的小房间：布置卧室、厨房、花园、树屋。
 * 房间正面看过去：墙上一排 7 个挂东西的位置，地板上 3 排 × 7 格放家具。方向键移动小手；往下走到底就是下面的目录，
 * ◀ ▶ 挑东西（再往下是分类），OK 拿起来回到房间，再按 OK 放下（会从上面掉下来弹两下）。
 * 工具：✋ 玩一玩（开灯关灯、小狗跳、火箭飞……，直接对着东西按 OK 也行）、🔄 翻个面、🎨 换颜色、🗑 收起来。
 * 墙纸和地板选好按 OK 就整面换掉。窗户按一下是白天 / 晚上，晚上灯会亮。小猫小狗小兔子自己会走来走去。
 * 每个房间自动保存。手柄 X 翻面、Y / 菜单键换颜色。
 * 宝宝模式：没有分类，一排最好玩的东西直接挑。
 */
public class RoomActivity extends Activity {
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

    static final class Cell {
        int kind = -1, color, rug = -1, rugColor;
        boolean flip, on;
        float dropT = 9, animT = 9, flipT = 9, paintT = 9, moveT = 9, petWait = 3, onK;
        int fromR, fromC;

        void clearItem() { kind = -1; color = 0; flip = false; on = false; dropT = 9; animT = 9; flipT = 9; paintT = 9; moveT = 9; onK = 0; }
    }

    static final class Room {
        int paper, floor;
        boolean night;
        final Cell[] cells = new Cell[28];
        Room() { for (int i = 0; i < 28; i++) cells[i] = new Cell(); }
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, EDIT = 1, PAUSE = 2;
        private static final int COLS = 7, ROWS = 4, CAT_ROW = 4, TAB_ROW = 5;

        // 东西
        private static final int BED = 0, SOFA = 1, TABLE = 2, CHAIR = 3, SHELF = 4, FRIDGE = 5, STOVE = 6, BENCH = 7,
                LAMP = 8, TV = 9, MUSH = 10, POT = 11, FLOWERS = 12, CACTUS = 13, TREE = 14, SUNF = 15,
                BALL = 16, TEDDY = 17, BLOCKS = 18, ROCKET = 19, CAT = 20, DOG = 21, BUNNY = 22, FISH = 23, BIRD = 24,
                WINDOW = 25, CLOCK = 26, PICTURE = 27, GARLAND = 28, NKIND = 29;
        private static final int RUG = 100, PAPER = 200, FLOOR = 300, TOOL = 400;
        private static final int T_HAND = TOOL, T_FLIP = TOOL + 1, T_COLOR = TOOL + 2, T_ERASE = TOOL + 3;
        private static final int[] MAIN = {
                Color.rgb(100, 181, 246), Color.rgb(239, 83, 80), Color.rgb(161, 110, 72), Color.rgb(255, 167, 38),
                Color.rgb(141, 103, 70), Color.rgb(236, 239, 241), Color.rgb(176, 190, 197), Color.rgb(102, 187, 106),
                Color.rgb(255, 202, 40), Color.rgb(84, 110, 122), Color.rgb(239, 83, 80), Color.rgb(205, 120, 80),
                Color.rgb(126, 87, 194), Color.rgb(205, 120, 80), Color.rgb(102, 187, 106), Color.rgb(255, 213, 79),
                Color.rgb(239, 83, 80), Color.rgb(161, 110, 72), Color.rgb(66, 165, 245), Color.rgb(239, 83, 80),
                Color.rgb(255, 167, 38), Color.rgb(188, 143, 98), Color.rgb(245, 245, 245), Color.rgb(129, 212, 250), Color.rgb(255, 213, 79),
                Color.rgb(240, 98, 146), Color.rgb(255, 138, 101), Color.rgb(255, 202, 40), Color.rgb(239, 83, 80)};
        private static final int[] ALT = {
                Color.rgb(244, 143, 177), Color.rgb(129, 212, 250), Color.rgb(128, 222, 234), Color.rgb(179, 157, 219), Color.rgb(255, 241, 118)};
        private static final int[] RUG_COL = {Color.rgb(255, 138, 101), Color.rgb(77, 182, 172), Color.rgb(149, 117, 205)};

        private static final String[] TAB_ICON = {"🔧", "🛏", "💡", "🌷", "⚽", "🐶", "🖼", "🎨"};
        private static final int[][] TABS = {
                {T_HAND, T_FLIP, T_COLOR, T_ERASE},
                {BED, SOFA, TABLE, CHAIR, SHELF, FRIDGE, STOVE, BENCH, RUG, RUG + 1, RUG + 2},
                {LAMP, TV, MUSH},
                {POT, FLOWERS, CACTUS, TREE, SUNF},
                {BALL, TEDDY, BLOCKS, ROCKET},
                {CAT, DOG, BUNNY, FISH, BIRD},
                {WINDOW, CLOCK, PICTURE, GARLAND},
                {PAPER, PAPER + 1, PAPER + 2, PAPER + 3, PAPER + 4, PAPER + 5, FLOOR, FLOOR + 1, FLOOR + 2, FLOOR + 3, FLOOR + 4},
        };
        private static final int[] BABY_ITEMS = {T_HAND, T_ERASE, BED, SOFA, LAMP, TV, FLOWERS, TREE, SUNF, BALL, TEDDY, ROCKET,
                CAT, DOG, FISH, WINDOW, PICTURE, GARLAND, RUG, PAPER + 2, FLOOR + 3};
        private static final int[] PAPER_BASE = {Color.rgb(227, 242, 253), Color.rgb(255, 236, 239), Color.rgb(232, 234, 246), Color.rgb(248, 250, 246), Color.rgb(144, 202, 249), Color.rgb(188, 140, 100)};
        private static final int[] FLOOR_BASE = {Color.rgb(222, 184, 135), Color.rgb(250, 250, 250), Color.rgb(179, 157, 219), Color.rgb(124, 179, 66), Color.rgb(141, 103, 70)};
        private static final int[] BOOKS = {Color.rgb(239, 83, 80), Color.rgb(66, 165, 245), Color.rgb(255, 202, 40), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};
        private static final int[] PETALS = {Color.rgb(240, 98, 146), Color.rgb(255, 213, 79), Color.rgb(171, 71, 188)};
        private static final String[] LETTERS = {"A", "B", "C"};
        private static final int[] DR = {0, 0, -1, 1}, DC = {-1, 1, 0, 0};
        private static final String[] ROOM_NAME = {"卧室", "厨房", "花园", "树屋"};
        private static final String[] ROOM_ICON = {"🛏", "🍳", "🌻", "🌳"};

        static final class Bit { boolean on; float x, y, vx, vy, life, max, size, rot, vr; int color; String s; }
        static final class Gone { boolean on; int kind, color; boolean flip; float x, y, k, t; }

        private final Bit[] bits = new Bit[150];
        private final Gone[] gones = new Gone[6];
        private final Room[] rooms = new Room[4];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;
        private final boolean baby = KidCare.baby();

        private int state = TITLE, roomI, cr = 2, cc = 3, lastGridRow = 2, tab = 1;
        private final int[] tabSel = new int[TABS.length];
        private int babySel = 2;
        private float time, cardT, curX, curY, curK = 1, shakeT = 9, catScroll, nightK, saveT, countPulse, shownCount;
        private final float[] roomK = {1, 1, 1, 1}, tabK = new float[TABS.length];
        private float itemK = 1;
        private int prevPaper = -1, prevFloor = -1;
        private float paperT = 9, floorT = 9;
        private boolean dirty;
        private Shader glowShader;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("room", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            roomI = Math.max(0, Math.min(3, prefs.getInt("roomI", 0)));
            for (int i = 0; i < 4; i++) {
                rooms[i] = new Room();
                if (!load(i)) defaults(i);
            }
            for (int i = 0; i < TABS.length; i++) tabK[i] = 1;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            for (int i = 0; i < gones.length; i++) gones[i] = new Gone();
            curX = cellX(cr, cc); curY = cellY(cr);
            nightK = room().night ? 1 : 0;
            shownCount = count();
            setFocusable(true);
        }

        private Room room() { return rooms[roomI]; }
        private Cell cell(int r, int c) { return room().cells[r * COLS + c]; }

        // ------------------------------------------------------------ 存取

        private void put(Room rm, int r, int c, int kind) { Cell e = rm.cells[r * COLS + c]; e.kind = kind; e.dropT = 9; }

        private void defaults(int i) {
            Room rm = rooms[i];
            switch (i) {
                case 0: rm.paper = 0; rm.floor = 0; put(rm, 1, 1, BED); put(rm, 0, 3, WINDOW); put(rm, 1, 5, LAMP); rm.cells[2 * COLS + 3].rug = 0; put(rm, 3, 4, CAT); break;
                case 1: rm.paper = 3; rm.floor = 1; put(rm, 1, 1, FRIDGE); put(rm, 1, 2, STOVE); put(rm, 2, 4, TABLE); put(rm, 0, 5, CLOCK); break;
                case 2: rm.paper = 4; rm.floor = 3; put(rm, 1, 1, TREE); put(rm, 3, 2, SUNF); put(rm, 1, 5, BENCH); put(rm, 2, 4, DOG); break;
                default: rm.paper = 5; rm.floor = 4; put(rm, 0, 3, WINDOW); put(rm, 0, 1, GARLAND); put(rm, 2, 2, TEDDY); put(rm, 1, 5, SHELF); break;
            }
        }

        private boolean load(int i) {
            String s = prefs.getString("room" + i, "");
            if (s.length() == 0) return false;
            try {
                String[] p = s.split(";");
                String[] head = p[0].split(",");
                Room rm = rooms[i];
                rm.paper = Integer.parseInt(head[0]) % 6;
                rm.floor = Integer.parseInt(head[1]) % 5;
                rm.night = "1".equals(head[2]);
                String[] cs = p[1].split(",");
                for (int k = 0; k < 28 && k < cs.length; k++) {
                    String[] f = cs[k].split(":");
                    Cell e = rm.cells[k];
                    e.kind = Integer.parseInt(f[0]);
                    if (e.kind >= NKIND) e.kind = -1;
                    e.color = Integer.parseInt(f[1]) % 6;
                    e.flip = "1".equals(f[2]);
                    e.on = "1".equals(f[3]);
                    e.rug = Integer.parseInt(f[4]);
                    if (e.rug > 2) e.rug = -1;
                    e.rugColor = Integer.parseInt(f[5]) % 6;
                    e.onK = e.on ? 1 : 0;
                }
                return true;
            } catch (Exception ex) {
                rooms[i] = new Room();
                return false;
            }
        }

        private void save() {
            Room rm = room();
            StringBuilder b = new StringBuilder();
            b.append(rm.paper).append(',').append(rm.floor).append(',').append(rm.night ? 1 : 0).append(';');
            for (int k = 0; k < 28; k++) {
                Cell e = rm.cells[k];
                if (k > 0) b.append(',');
                b.append(e.kind).append(':').append(e.color).append(':').append(e.flip ? 1 : 0).append(':')
                        .append(e.on ? 1 : 0).append(':').append(e.rug).append(':').append(e.rugColor);
            }
            prefs.edit().putString("room" + roomI, b.toString()).putInt("roomI", roomI).apply();
            dirty = false;
        }

        private void changed() { dirty = true; saveT = 0.8f; }

        private int count() {
            int n = 0;
            for (Cell e : room().cells) { if (e.kind >= 0) n++; if (e.rug >= 0) n++; }
            return n;
        }

        // ------------------------------------------------------------ 流程

        void onLeave() {
            hidden = true;
            if (state == EDIT) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
            if (dirty) save();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void enterRoom() {
            state = EDIT;
            nightK = room().night ? 1 : 0;
            shownCount = count();
            paperT = floorT = 9;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            // 进门时，屋里的东西依次落下来
            for (int k = 0; k < 28; k++) {
                Cell e = room().cells[k];
                if (e.kind >= 0) e.dropT = -(k % COLS) * 0.05f - (k / COLS) * 0.08f;
            }
            prefs.edit().putInt("roomI", roomI).apply();
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == EDIT) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                if (dirty) save();
                return false;
            }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            if (state == EDIT) return editKey(k, repeat);
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (cardT < 0.25f) return true;
                if (state == TITLE) enterRoom();
                else {
                    state = EDIT; lastFrame = 0; sound(Sfx.CLICK);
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
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int dir = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) { roomI = (roomI + dir + 4) % 4; roomK[roomI] = 0.7f; nightK = room().night ? 1 : 0; sound(Sfx.MOVE); }
                    else if (state == PAUSE && dir < 0) { state = TITLE; cardT = 0; sound(Sfx.CLICK); }
                    return true;
                }
            }
            return false;
        }

        private int[] items() { return baby ? BABY_ITEMS : TABS[tab]; }
        private int selIndex() { return baby ? babySel : tabSel[tab]; }
        private int hand() { int[] it = items(); return it[Math.min(it.length - 1, selIndex())]; }

        private boolean editKey(int k, int repeat) {
            if (k == KeyEvent.KEYCODE_BUTTON_X) { if (repeat == 0 && cr < ROWS) apply(T_FLIP); return true; }
            if (k == KeyEvent.KEYCODE_BUTTON_Y || k == KeyEvent.KEYCODE_MENU) { if (repeat == 0 && cr < ROWS) apply(T_COLOR); return true; }
            if (!baby && (k == KeyEvent.KEYCODE_BUTTON_L1 || k == KeyEvent.KEYCODE_BUTTON_R1)) {
                if (repeat == 0) setTab((tab + (k == KeyEvent.KEYCODE_BUTTON_L1 ? -1 : 1) + TABS.length) % TABS.length);
                return true;
            }
            if (isOk(k)) {
                if (repeat > 0) return true;
                if (cr < ROWS) apply(hand());
                else { cr = lastGridRow; sound(Sfx.CLICK); itemK = 0.7f; }   // 目录里按 OK：拿着东西回到房间
                return true;
            }
            int dr = 0, dc = 0;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: dr = -1; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: dr = 1; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: dc = -1; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: dc = 1; break;
                default: return false;
            }
            if (cr < ROWS) {   // 在房间里移动小手
                if (dr > 0 && cr == ROWS - 1) { lastGridRow = cr; cr = CAT_ROW; sound(Sfx.MOVE); return true; }
                int nr = Math.max(0, Math.min(ROWS - 1, cr + dr)), nc = Math.max(0, Math.min(COLS - 1, cc + dc));
                if (nr != cr || nc != cc) { cr = nr; cc = nc; sound(Sfx.MOVE); }
                return true;
            }
            if (cr == CAT_ROW) {
                if (dr < 0) { cr = lastGridRow; sound(Sfx.MOVE); return true; }
                if (dr > 0) { if (!baby) { cr = TAB_ROW; sound(Sfx.MOVE); } return true; }
                int n = items().length, ns = Math.max(0, Math.min(n - 1, selIndex() + dc));
                if (ns != selIndex()) {
                    if (baby) babySel = ns; else tabSel[tab] = ns;
                    itemK = 0.7f; sound(Sfx.MOVE);
                }
                return true;
            }
            // 分类
            if (dr < 0) { cr = CAT_ROW; sound(Sfx.MOVE); return true; }
            if (dc != 0) setTab((tab + dc + TABS.length) % TABS.length);
            return true;
        }

        private void setTab(int t) {
            if (t == tab) return;
            tab = t; tabK[tab] = 0.7f; itemK = 0.7f;
            sound(Sfx.MOVE);
        }

        private static boolean isWall(int kind) { return kind >= WINDOW && kind < NKIND; }
        private static boolean isPet(int kind) { return kind == CAT || kind == DOG || kind == BUNNY; }

        /** 在小手所在的格子上用 h（东西 / 工具 / 墙纸 / 地板）。 */
        private void apply(int h) {
            Cell e = cell(cr, cc);
            float px = cellX(cr, cc), py = cellY(cr) - (cr == 0 ? 0 : 60 * cellK(cr));
            if (h >= PAPER && h < PAPER + 6) {
                if (room().paper == h - PAPER) return;
                prevPaper = room().paper; room().paper = h - PAPER; paperT = 0; sound(Sfx.SWEEP); changed();
                return;
            }
            if (h >= FLOOR && h < FLOOR + 5) {
                if (room().floor == h - FLOOR) return;
                prevFloor = room().floor; room().floor = h - FLOOR; floorT = 0; sound(Sfx.SWEEP); changed();
                return;
            }
            if (h >= RUG && h < RUG + 3) {
                if (cr == 0) { nope(); return; }
                if (e.rug == h - RUG) { e.rugColor = (e.rugColor + 1) % 6; sound(Sfx.PAINT); }
                else { e.rug = h - RUG; e.rugColor = 0; sound(Sfx.DROP); }
                sparkle(px, cellY(cr), 6);
                changed();
                return;
            }
            switch (h) {
                case T_FLIP:
                    if (e.kind < 0) { nope(); return; }
                    e.flip = !e.flip; e.flipT = 0; sound(Sfx.FLIP); changed();
                    return;
                case T_COLOR:
                    if (e.kind < 0) {
                        if (e.rug >= 0) { e.rugColor = (e.rugColor + 1) % 6; sound(Sfx.PAINT); changed(); sparkle(px, cellY(cr), 6); }
                        else nope();
                        return;
                    }
                    e.color = (e.color + 1) % 6; e.paintT = 0; sound(Sfx.PAINT); sparkle(px, py, 10); changed();
                    return;
                case T_ERASE:
                    if (e.kind >= 0) {
                        Gone g = gone();
                        if (g != null) { g.kind = e.kind; g.color = e.color; g.flip = e.flip; g.x = cellX(cr, cc); g.y = cellY(cr); g.k = cellK(cr); g.t = 0; }
                        e.clearItem(); sound(Sfx.ERASE); changed();
                    } else if (e.rug >= 0) { e.rug = -1; sound(Sfx.ERASE); changed(); }
                    else nope();
                    return;
                case T_HAND:
                    if (e.kind >= 0) interact(e, px, py); else nope();
                    return;
            }
            // 家具：空格子放下，有东西就玩一玩
            if (e.kind >= 0) { interact(e, px, py); return; }
            if (isWall(h) != (cr == 0)) { nope(); return; }
            e.kind = h; e.color = 0; e.flip = false; e.on = false; e.onK = 0;
            e.dropT = 0; e.animT = 9; e.moveT = 9; e.petWait = 2 + random.nextFloat() * 3;
            sound(Sfx.WHOOSH);
            changed();
            countPulse = 1;
        }

        private void nope() { shakeT = 0; sound(Sfx.MOVE); }

        private void interact(Cell e, float x, float y) {
            e.animT = 0;
            switch (e.kind) {
                case LAMP: case TV: case MUSH: case GARLAND: case STOVE:
                    e.on = !e.on; sound(Sfx.SWITCH); changed();
                    if (e.on && e.kind != STOVE) sparkle(x, y - 40, 6);
                    break;
                case FRIDGE: e.on = !e.on; sound(Sfx.SWITCH); burst(x, y - 60, "❄", Color.rgb(179, 229, 252), 6); break;
                case WINDOW:
                    room().night = !room().night; sound(Sfx.DING); changed();
                    burst(x, y, room().night ? "★" : "✦", Color.rgb(255, 241, 118), 8);
                    break;
                case CAT: sound(Sfx.MEOW); burst(x, y - 60, "♥", Color.rgb(240, 98, 146), 5); break;
                case DOG: sound(Sfx.WOOF); burst(x, y - 60, "♥", Color.rgb(240, 98, 146), 5); break;
                case BUNNY: sound(Sfx.BOUNCE); burst(x, y - 60, "♥", Color.rgb(248, 187, 208), 5); break;
                case BIRD: sound(Sfx.CHIRP); burst(x, y - 90, "♪", Color.rgb(255, 213, 79), 4); break;
                case FISH: sound(Sfx.BOUNCE); burst(x, y - 60, "○", Color.rgb(179, 229, 252), 6); break;
                case BED: sound(Sfx.DING); burst(x, y - 70, "z", Color.WHITE, 4); break;
                case BALL: sound(Sfx.BOUNCE); break;
                case ROCKET: sound(Sfx.WHOOSH); burst(x, y, "✦", Color.rgb(255, 167, 38), 8); break;
                case TEDDY: sound(Sfx.BOUNCE); burst(x, y - 70, "♥", Color.rgb(240, 98, 146), 3); break;
                case CLOCK: sound(Sfx.DING); break;
                case POT: case FLOWERS: case CACTUS: case TREE: case SUNF: sound(Sfx.SPARKLE); sparkle(x, y - 60, 10); break;
                default: sound(Sfx.BOUNCE); break;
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

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.38f);
            shakeT += dt;
            paperT += dt; floorT += dt;
            countPulse = Math.max(0, countPulse - dt * 4);
            itemK += (1 - itemK) * Math.min(1, dt * 10);
            for (int i = 0; i < 4; i++) roomK[i] += (1 - roomK[i]) * Math.min(1, dt * 10);
            for (int i = 0; i < TABS.length; i++) tabK[i] += (1 - tabK[i]) * Math.min(1, dt * 10);
            nightK += ((room().night ? 1 : 0) - nightK) * Math.min(1, dt * 4);
            int n = count();
            shownCount += (n - shownCount) * Math.min(1, dt * 10);
            if (Math.abs(n - shownCount) < 0.5f) shownCount = n;
            // 小手缓动跟到目标格子
            float tx, ty;
            if (cr < ROWS) { tx = cellX(cr, cc); ty = cellY(cr); } else { tx = curX; ty = curY; }
            curX += (tx - curX) * Math.min(1, dt * 14);
            curY += (ty - curY) * Math.min(1, dt * 14);
            curK += ((cr < ROWS ? cellK(cr) : curK) - curK) * Math.min(1, dt * 14);
            // 目录滚动：让选中的那个一直看得见
            int sel = selIndex(), cnt = items().length;
            float box = baby ? 112 : 104, span = cnt * box, view = 1400;
            float target = Math.max(0, Math.min(Math.max(0, span - view), sel * box - view / 2 + box / 2));
            catScroll += (target - catScroll) * Math.min(1, dt * 10);
            if (saveT > 0) { saveT -= dt; if (saveT <= 0 && dirty) save(); }

            if (state != EDIT && state != TITLE) return;
            Room rm = room();
            for (int k = 0; k < 28; k++) {
                Cell e = rm.cells[k];
                if (e.kind < 0) continue;
                float before = e.dropT;
                e.dropT += dt; e.animT += dt; e.flipT += dt; e.paintT += dt; e.moveT += dt;
                if (before < 0.36f && e.dropT >= 0.36f && before >= 0 && state == EDIT) sound(Sfx.DROP);
                e.onK += ((e.on ? 1 : 0) - e.onK) * Math.min(1, dt * 6);
                if (e.kind == FRIDGE && e.on && e.animT > 2.2f) { e.on = false; }   // 冰箱门过一会儿自己关上
                if (isPet(e.kind) && state == EDIT) {
                    e.petWait -= dt;
                    if (e.petWait <= 0 && e.dropT > 1 && e.moveT > 0.9f) {
                        e.petWait = 3 + random.nextFloat() * 4;
                        walk(k);
                    }
                }
            }
            for (Gone g : gones) if (g.on) { g.t += dt; if (g.t > 0.5f) g.on = false; }
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt;
                if (b.life <= 0) { b.on = false; continue; }
                b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                b.vy += 260 * dt; b.vx *= 1 - dt;
            }
        }

        /** 小动物往旁边的空格子走一步。 */
        private void walk(int k) {
            int r = k / COLS, c = k % COLS;
            int start = random.nextInt(4);
            for (int i = 0; i < 4; i++) {
                int d = (start + i) % 4, nr = r + DR[d], nc = c + DC[d];
                if (nr < 1 || nr >= ROWS || nc < 0 || nc >= COLS) continue;
                Cell to = room().cells[nr * COLS + nc];
                if (to.kind >= 0) continue;
                Cell from = room().cells[k];
                to.kind = from.kind; to.color = from.color; to.on = from.on; to.onK = from.onK;
                to.flip = DC[d] != 0 ? DC[d] < 0 : from.flip;
                to.dropT = 9; to.animT = 9; to.flipT = 9; to.paintT = 9;
                to.moveT = 0; to.fromR = r; to.fromC = c; to.petWait = from.petWait;
                from.clearItem();
                changed();
                return;
            }
        }

        private Bit bit() {
            for (Bit b : bits) if (!b.on) { b.on = true; return b; }
            return null;
        }

        private Gone gone() {
            for (Gone g : gones) if (!g.on) { g.on = true; return g; }
            return null;
        }

        private void sparkle(float x, float y, int n) { burst(x, y, "✦", Color.rgb(255, 241, 118), n); }

        private void burst(float x, float y, String s, int color, int n) {
            for (int i = 0; i < n; i++) {
                Bit b = bit();
                if (b == null) return;
                double a = -Math.PI / 2 + (random.nextFloat() - 0.5f) * 2.2f;
                float sp = 120 + random.nextFloat() * 160;
                b.x = x + (random.nextFloat() - 0.5f) * 40; b.y = y;
                b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 120;
                b.max = b.life = 0.9f + random.nextFloat() * 0.4f; b.size = 30 + random.nextFloat() * 12;
                b.rot = 0; b.vr = (random.nextFloat() - 0.5f) * 200; b.s = s; b.color = color;
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBounce(float t) {
            float n1 = 7.5625f, d1 = 2.75f;
            if (t < 1 / d1) return n1 * t * t;
            if (t < 2 / d1) { t -= 1.5f / d1; return n1 * t * t + 0.75f; }
            if (t < 2.5f / d1) { t -= 2.25f / d1; return n1 * t * t + 0.9375f; }
            t -= 2.625f / d1; return n1 * t * t + 0.984375f;
        }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }

        // ------------------------------------------------------------ 坐标

        private static final float WALL_Y = 430, FLOOR_Y = 772;
        private static final float[] ROW_V = {0, 0.22f, 0.52f, 0.86f};

        private float cellK(int r) { return r == 0 ? 1 : 0.78f + 0.22f * (r - 1) / 2f; }
        private float cellY(int r) { return r == 0 ? 245 : WALL_Y + (FLOOR_Y - WALL_Y) * ROW_V[r]; }
        private float cellX(int r, int c) { return 800 + (c - 3) * 190 * (r == 0 ? 1 : cellK(r)); }

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private int col(int kind, int color) { return color == 0 ? MAIN[kind] : ALT[(color - 1) % ALT.length]; }

        // ------------------------------------------------------------ 绘制

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            paint.setColor(Color.rgb(62, 39, 35));
            c.drawRect(0, 0, w, h, paint);
            Room rm = room();
            c.save();
            c.clipRect(X(0), Y(0), X(W), Y(FLOOR_Y));
            // 墙纸（换的时候从左往右刷过去）
            drawPaper(c, paperT < 0.6f && prevPaper >= 0 ? prevPaper : rm.paper);
            if (paperT < 0.6f && prevPaper >= 0) {
                float e = easeInOutCubic(paperT / 0.6f);
                c.save(); c.clipRect(X(0), Y(0), X(W * e), Y(WALL_Y)); drawPaper(c, rm.paper); c.restore();
                drawRoller(c, W * e, 0, WALL_Y);
            }
            drawFloor(c, floorT < 0.6f && prevFloor >= 0 ? prevFloor : rm.floor);
            if (floorT < 0.6f && prevFloor >= 0) {
                float e = easeInOutCubic(floorT / 0.6f);
                c.save(); c.clipRect(X(0), Y(WALL_Y), X(W * e), Y(FLOOR_Y)); drawFloor(c, rm.floor); c.restore();
                drawRoller(c, W * e, WALL_Y, FLOOR_Y);
            }
            // 踢脚线
            paint.setColor(Color.rgb(250, 245, 235));
            rect.set(X(0), Y(WALL_Y - 14), X(W), Y(WALL_Y + 4));
            c.drawRect(rect, paint);
            paint.setColor(Color.argb(40, 0, 0, 0));
            rect.set(X(0), Y(WALL_Y + 4), X(W), Y(WALL_Y + 14));
            c.drawRect(rect, paint);
            // 地毯
            for (int r = 1; r < ROWS; r++) for (int cc2 = 0; cc2 < COLS; cc2++) {
                Cell e = rm.cells[r * COLS + cc2];
                if (e.rug >= 0) drawRug(c, cellX(r, cc2), cellY(r), cellK(r), e.rug, e.rugColor == 0 ? RUG_COL[e.rug] : ALT[(e.rugColor - 1) % 5]);
            }
            // 光标在地上的光圈（在家具下面）
            boolean showCur = state == EDIT && cr < ROWS;
            if (showCur && cr > 0) {
                float pu = 0.5f + 0.5f * (float) Math.sin(time * 6);
                paint.setColor(Color.argb((int) (90 + 60 * pu), 255, 241, 118));
                rect.set(X(curX - 88 * curK), Y(curY - 26 * curK), X(curX + 88 * curK), Y(curY + 22 * curK));
                c.drawOval(rect, paint);
            }
            // 墙上的东西
            for (int cc2 = 0; cc2 < COLS; cc2++) drawCellItem(c, 0, cc2);
            if (showCur && cr == 0) {
                float pu = 0.5f + 0.5f * (float) Math.sin(time * 6);
                stroke.setColor(Color.argb((int) (140 + 80 * pu), 255, 241, 118)); stroke.setStrokeWidth(7 * s);
                rect.set(X(curX - 86), Y(curY - 86), X(curX + 86), Y(curY + 86));
                c.drawRoundRect(rect, 24 * s, 24 * s, stroke);
            }
            // 地上的东西：后排先画
            for (int r = 1; r < ROWS; r++) for (int cc2 = 0; cc2 < COLS; cc2++) drawCellItem(c, r, cc2);
            // 被收起来的东西：缩小转圈消失
            for (Gone g : gones) {
                if (!g.on) continue;
                float t = g.t / 0.5f, k = 1 - easeInCubic(t);
                c.save();
                float py = g.kind >= WINDOW ? g.y : g.y - 50 * g.k;
                c.translate(X(g.x), Y(py - 60 * easeOutCubic(t)));
                c.rotate(360 * t);
                c.scale(s * g.k * k * (g.flip ? -1 : 1), s * g.k * k);
                c.translate(0, g.kind >= WINDOW ? 0 : 50);
                drawItem(c, g.kind, g.color, false, 9, 0, 0);
                c.restore();
            }
            // 晚上：整间屋子变暗，亮着的灯发光
            if (nightK > 0.01f) {
                paint.setColor(Color.argb((int) (150 * nightK), 16, 20, 60));
                c.drawRect(X(0), Y(0), X(W), Y(FLOOR_Y), paint);
                for (int k = 0; k < 28; k++) {
                    Cell e = rm.cells[k];
                    if (e.kind < 0 || e.onK < 0.02f) continue;
                    if (e.kind != LAMP && e.kind != TV && e.kind != MUSH && e.kind != GARLAND && e.kind != STOVE) continue;
                    int r = k / COLS, cc2 = k % COLS;
                    float gx = cellX(r, cc2), gy = cellY(r) - (r == 0 ? 0 : (e.kind == LAMP ? 150 : e.kind == STOVE ? 80 : 70) * cellK(r));
                    float rad = (e.kind == GARLAND ? 170 : 230) * cellK(r);
                    int gc = e.kind == TV ? Color.rgb(160, 220, 255) : Color.rgb(255, 230, 150);
                    glow(c, gx, gy, rad, gc, (int) (150 * e.onK * nightK));
                }
            }
            c.restore();
            // 小手
            if (showCur) drawHand(c);
            drawBits(c);
            drawCatalog(c);
            drawHud(c);
            if (state != EDIT && cardT > 0) drawCard(c, w, h);
        }

        private void glow(Canvas c, float x, float y, float r, int color, int alpha) {
            glowShader = new RadialGradient(X(x), Y(y), r * s, (color & 0x00FFFFFF) | (alpha << 24), color & 0x00FFFFFF, Shader.TileMode.CLAMP);
            paint.setColor(Color.WHITE);
            paint.setShader(glowShader);
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setShader(null);
        }

        private void drawRoller(Canvas c, float x, float y0, float y1) {
            paint.setColor(Color.argb(200, 255, 255, 255));
            rect.set(X(x - 10), Y(y0), X(x + 10), Y(y1));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
        }

        private void drawCellItem(Canvas c, int r, int cc2) {
            Cell e = cell(r, cc2);
            boolean here = state == EDIT && r == cr && cc2 == cc;
            if (e.kind < 0) {
                // 空格子：小手拿着家具时，画个半透明的影子
                int hd = hand();
                if (here && hd < NKIND && isWall(hd) == (r == 0)) {
                    float k = cellK(r);
                    c.save();
                    c.translate(X(cellX(r, cc2)), Y(cellY(r)));
                    c.scale(s * k, s * k);
                    int sc = c.saveLayerAlpha(-200, -320, 200, 120, 110);
                    drawItem(c, hd, 0, false, 9, cc2, r);
                    c.restoreToCount(sc);
                    c.restore();
                }
                return;
            }
            float x = cellX(r, cc2), y = cellY(r), k = cellK(r);
            float hop = 0;
            if (e.moveT < 0.9f) {   // 小动物在走：从旧格子缓动过来，路上蹦两下
                float t = e.moveT / 0.9f, ee = easeInOutCubic(t);
                x = cellX(e.fromR, e.fromC) + (x - cellX(e.fromR, e.fromC)) * ee;
                y = cellY(e.fromR) + (y - cellY(e.fromR)) * ee;
                k = cellK(e.fromR) + (k - cellK(e.fromR)) * ee;
                hop = -Math.abs((float) Math.sin(t * Math.PI * 2)) * 26;
            }
            float drop = 0, sqx = 1, sqy = 1;
            if (e.dropT < 0) return;   // 还没轮到它落下
            if (e.dropT < 0.6f) {   // 从上面掉下来，弹两下
                float t = e.dropT / 0.6f;
                drop = -(1 - easeOutBounce(t)) * 320;
                float land = clamp01((e.dropT - 0.2f) / 0.3f);
                float q = (float) Math.sin(land * Math.PI) * 0.14f;
                sqx = 1 + q; sqy = 1 - q;
            }
            // 玩一玩的晃动
            float wob = 0;
            if (e.animT < 1.2f && e.kind != BALL && e.kind != ROCKET) wob = (float) Math.sin(e.animT * 18) * (float) Math.exp(-e.animT * 4) * 8;
            if (e.paintT < 0.4f) { float q = (float) Math.sin(e.paintT / 0.4f * Math.PI) * 0.1f; sqx *= 1 + q; sqy *= 1 + q; }
            if (here && cr < ROWS) { float b = 1 + 0.025f * (float) Math.sin(time * 6); sqx *= b; sqy *= b; }
            float fx = e.flip ? -1 : 1;
            if (e.flipT < 0.35f) fx = (e.flip ? -1 : 1) * -(float) Math.cos(Math.PI * easeInOutCubic(e.flipT / 0.35f));
            // 影子
            if (r > 0) {
                float sh = 1 - Math.min(1, -drop / 320f);
                paint.setColor(Color.argb((int) (60 * sh), 0, 0, 0));
                rect.set(X(x - 70 * k * sh), Y(y - 12 * k), X(x + 70 * k * sh), Y(y + 10 * k));
                c.drawOval(rect, paint);
            }
            c.save();
            c.translate(X(x), Y(y + drop + hop));
            c.rotate(wob);
            c.scale(s * k * sqx * fx, s * k * sqy);
            drawItem(c, e.kind, e.color, e.on, e.animT, cc2 + r * 7, e.onK);
            c.restore();
        }

        // ------------------------------------------------------------ 墙纸 / 地板

        private void drawPaper(Canvas c, int p) {
            paint.setColor(PAPER_BASE[p]);
            c.drawRect(X(0), Y(0), X(W), Y(WALL_Y), paint);
            switch (p) {
                case 0:
                    paint.setColor(Color.rgb(200, 228, 250));
                    for (float x = 0; x < W; x += 90) c.drawRect(X(x), Y(0), X(x + 42), Y(WALL_Y), paint);
                    break;
                case 1:
                    paint.setColor(Color.rgb(248, 200, 216));
                    for (int i = 0; i < 18; i++) for (int j = 0; j < 6; j++)
                        c.drawCircle(X(i * 90 + (j % 2) * 45 + 20), Y(j * 72 + 30), 12 * s, paint);
                    break;
                case 2:
                    text.setTextSize(30 * s); text.setColor(Color.rgb(197, 202, 233));
                    for (int i = 0; i < 16; i++) for (int j = 0; j < 5; j++)
                        c.drawText("★", X(i * 100 + (j % 2) * 50 + 30), Y(j * 86 + 50), text);
                    break;
                case 3:
                    stroke.setColor(Color.rgb(200, 230, 201)); stroke.setStrokeWidth(3 * s);
                    for (float x = 0; x < W; x += 64) c.drawLine(X(x), Y(0), X(x), Y(WALL_Y), stroke);
                    for (float y = 0; y < WALL_Y; y += 64) c.drawLine(X(0), Y(y), X(W), Y(y), stroke);
                    break;
                case 4:   // 天空 + 云
                    paint.setColor(Color.rgb(187, 222, 251));
                    c.drawRect(X(0), Y(250), X(W), Y(WALL_Y), paint);
                    paint.setColor(Color.WHITE);
                    for (int i = 0; i < 5; i++) {
                        float cx = (i * 360 + time * 10) % 1900 - 150, cy = 70 + (i % 2) * 70;
                        c.drawCircle(X(cx), Y(cy), 30 * s, paint);
                        c.drawCircle(X(cx + 36), Y(cy - 14), 40 * s, paint);
                        c.drawCircle(X(cx + 76), Y(cy), 30 * s, paint);
                    }
                    paint.setColor(Color.rgb(165, 214, 167));   // 远处的树篱
                    for (int i = 0; i < 20; i++) c.drawCircle(X(i * 90), Y(WALL_Y - 10), 60 * s, paint);
                    break;
                default:   // 木板
                    stroke.setColor(Color.rgb(150, 105, 70)); stroke.setStrokeWidth(4 * s);
                    for (float y = 50; y < WALL_Y; y += 62) c.drawLine(X(0), Y(y), X(W), Y(y), stroke);
                    for (int j = 0; j < 7; j++) for (int i = 0; i < 6; i++) {
                        float x = i * 300 + (j % 2) * 150;
                        c.drawLine(X(x), Y(j * 62 - 12), X(x), Y(j * 62 + 50), stroke);
                    }
                    break;
            }
        }

        /** 地板上一点：u 横向 0~1，v 从里到外 0~1。 */
        private float fx(float u, float v) { return 800 + (u - 0.5f) * 2000 * (1 + v * 0.7f); }
        private float fy(float v) { return WALL_Y + (FLOOR_Y - WALL_Y) * v; }

        private void quad(Canvas c, float u0, float v0, float u1, float v1) {
            path.reset();
            path.moveTo(X(fx(u0, v0)), Y(fy(v0))); path.lineTo(X(fx(u1, v0)), Y(fy(v0)));
            path.lineTo(X(fx(u1, v1)), Y(fy(v1))); path.lineTo(X(fx(u0, v1)), Y(fy(v1))); path.close();
            c.drawPath(path, paint);
        }

        private void drawFloor(Canvas c, int f) {
            paint.setColor(FLOOR_BASE[f]);
            c.drawRect(X(0), Y(WALL_Y), X(W), Y(FLOOR_Y), paint);
            switch (f) {
                case 0: case 4: {   // 木地板：透视线 + 错开的接缝
                    stroke.setColor(f == 0 ? Color.rgb(196, 152, 104) : Color.rgb(109, 76, 52)); stroke.setStrokeWidth(3 * s);
                    for (int i = 0; i <= 16; i++) { float u = i / 16f; c.drawLine(X(fx(u, 0)), Y(fy(0)), X(fx(u, 1)), Y(fy(1)), stroke); }
                    for (int j = 0; j < 5; j++) {
                        float v0 = j / 5f, v1 = (j + 1) / 5f;
                        for (int i = j % 2; i < 16; i += 2) { float u = (i + 0.5f) / 16f; c.drawLine(X(fx(u, v0)), Y(fy(v0)), X(fx(u, v1)), Y(fy(v1)), stroke); }
                    }
                    break;
                }
                case 1: {   // 格子
                    paint.setColor(Color.rgb(239, 154, 154));
                    for (int i = 0; i < 16; i++) for (int j = 0; j < 5; j++) if ((i + j) % 2 == 0) quad(c, i / 16f, j / 5f, (i + 1) / 16f, (j + 1) / 5f);
                    break;
                }
                case 2: {   // 地毯：一圈花边
                    paint.setColor(Color.rgb(209, 196, 233));
                    quad(c, 0.25f, 0.1f, 0.75f, 0.9f);
                    paint.setColor(Color.rgb(179, 157, 219));
                    quad(c, 0.28f, 0.18f, 0.72f, 0.82f);
                    break;
                }
                case 3: {   // 草地
                    paint.setColor(Color.rgb(104, 159, 56));
                    for (int i = 0; i < 40; i++) {
                        float u = (i * 0.137f) % 1, v = (i * 0.291f) % 1;
                        float x = fx(u, v), y = fy(v), k = 0.7f + v * 0.5f;
                        path.reset();
                        path.moveTo(X(x - 12 * k), Y(y)); path.lineTo(X(x - 4 * k), Y(y - 18 * k)); path.lineTo(X(x), Y(y));
                        path.lineTo(X(x + 6 * k), Y(y - 22 * k)); path.lineTo(X(x + 12 * k), Y(y)); path.close();
                        c.drawPath(path, paint);
                    }
                    break;
                }
            }
        }

        private void drawRug(Canvas c, float x, float y, float k, int rug, int color) {
            c.save();
            c.translate(X(x), Y(y - 6 * k));
            c.scale(s * k, s * k * 0.32f);
            paint.setColor(Color.argb(40, 0, 0, 0));
            c.drawCircle(4, 10, 92, paint);
            paint.setColor(color);
            if (rug == 0) {
                c.drawCircle(0, 0, 90, paint);
                paint.setColor(Color.argb(110, 255, 255, 255));
                c.drawCircle(0, 0, 62, paint);
                paint.setColor(color);
                c.drawCircle(0, 0, 40, paint);
            } else if (rug == 1) {
                rect.set(-95, -80, 95, 80); c.drawRoundRect(rect, 20, 20, paint);
                paint.setColor(Color.argb(110, 255, 255, 255));
                for (int i = -2; i <= 2; i++) { rect.set(i * 36 - 8, -80, i * 36 + 8, 80); c.drawRect(rect, paint); }
            } else {
                star(c, 0, 0, 105, 50);
                paint.setColor(Color.argb(110, 255, 255, 255));
                star(c, 0, 0, 60, 28);
            }
            c.restore();
        }

        // ------------------------------------------------------------ 每样东西的画法
        // 原点：地上的东西在底边中间，墙上的东西在正中间。单位是虚拟像素（前排 1 倍大小）。

        private void drawItem(Canvas c, int kind, int color, boolean on, float anim, int seed, float onK) {
            int m = col(kind, color);
            float ph = seed * 0.9f;
            switch (kind) {
                case BED: {
                    paint.setColor(Color.rgb(161, 110, 72));
                    rect.set(-90, -130, -62, 0); c.drawRoundRect(rect, 10, 10, paint);
                    rect.set(-90, -138, -50, -100); c.drawRoundRect(rect, 20, 20, paint);
                    rect.set(70, -60, 88, 0); c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(Color.rgb(250, 250, 250));
                    rect.set(-70, -70, 82, -36); c.drawRoundRect(rect, 12, 12, paint);
                    rect.set(-66, -92, -18, -66); c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(m);
                    rect.set(-30, -76, 84, -24); c.drawRoundRect(rect, 16, 16, paint);
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    for (int i = 0; i < 3; i++) c.drawCircle(-6 + i * 32, -50, 8, paint);
                    paint.setColor(Color.rgb(121, 85, 72));
                    rect.set(-70, -30, 82, -8); c.drawRect(rect, paint);
                    break;
                }
                case SOFA: {
                    paint.setColor(shade(m, 0.8f));
                    rect.set(-74, -112, 74, -50); c.drawRoundRect(rect, 22, 22, paint);
                    paint.setColor(m);
                    rect.set(-80, -62, 80, -14); c.drawRoundRect(rect, 14, 14, paint);
                    rect.set(-96, -84, -64, -10); c.drawRoundRect(rect, 16, 16, paint);
                    rect.set(64, -84, 96, -10); c.drawRoundRect(rect, 16, 16, paint);
                    stroke.setColor(shade(m, 0.75f)); stroke.setStrokeWidth(3);
                    c.drawLine(0, -60, 0, -18, stroke);
                    paint.setColor(Color.rgb(93, 64, 55));
                    rect.set(-82, -14, -70, 0); c.drawRect(rect, paint);
                    rect.set(70, -14, 82, 0); c.drawRect(rect, paint);
                    break;
                }
                case TABLE: {
                    paint.setColor(shade(m, 0.8f));
                    rect.set(-66, -78, -54, 0); c.drawRect(rect, paint);
                    rect.set(54, -78, 66, 0); c.drawRect(rect, paint);
                    paint.setColor(m);
                    rect.set(-84, -92, 84, -74); c.drawRoundRect(rect, 8, 8, paint);
                    // 桌上的小蛋糕
                    paint.setColor(Color.rgb(255, 224, 178)); rect.set(-20, -120, 20, -92); c.drawRoundRect(rect, 6, 6, paint);
                    paint.setColor(Color.rgb(244, 143, 177)); rect.set(-22, -124, 22, -112); c.drawRoundRect(rect, 6, 6, paint);
                    paint.setColor(Color.rgb(229, 57, 53)); c.drawCircle(0, -130, 7, paint);
                    break;
                }
                case CHAIR: {
                    paint.setColor(shade(m, 0.8f));
                    rect.set(-38, -150, 38, -66); c.drawRoundRect(rect, 14, 14, paint);
                    rect.set(-36, -60, -26, 0); c.drawRect(rect, paint);
                    rect.set(26, -60, 36, 0); c.drawRect(rect, paint);
                    paint.setColor(m);
                    rect.set(-46, -72, 46, -54); c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    c.drawCircle(0, -110, 14, paint);
                    break;
                }
                case SHELF: {
                    paint.setColor(m);
                    rect.set(-60, -180, 60, 0); c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(shade(m, 0.6f));
                    for (int i = 0; i < 3; i++) { rect.set(-50, -170 + i * 56, 50, -122 + i * 56); c.drawRect(rect, paint); }
                    for (int i = 0; i < 3; i++) for (int j = 0; j < 5; j++) {
                        paint.setColor(BOOKS[(i * 2 + j) % 5]);
                        float hb = 34 + ((i + j * 3) % 3) * 6;
                        rect.set(-46 + j * 18, -122 + i * 56 - hb, -32 + j * 18, -122 + i * 56); c.drawRect(rect, paint);
                    }
                    break;
                }
                case FRIDGE: {
                    paint.setColor(m);
                    rect.set(-50, -190, 50, 0); c.drawRoundRect(rect, 18, 18, paint);
                    stroke.setColor(shade(m, 0.75f)); stroke.setStrokeWidth(4);
                    c.drawLine(-50, -120, 50, -120, stroke);
                    if (onK > 0.05f) {   // 开门：里面亮亮的，有好吃的
                        paint.setColor(Color.rgb(255, 253, 231));
                        rect.set(-42, -112, 42, -8); c.drawRect(rect, paint);
                        paint.setColor(Color.rgb(239, 83, 80)); c.drawCircle(-18, -86, 12, paint);
                        paint.setColor(Color.rgb(255, 202, 40)); rect.set(4, -100, 32, -72); c.drawRect(rect, paint);
                        paint.setColor(Color.rgb(129, 199, 132)); c.drawCircle(0, -36, 14, paint);
                        // 门板：转开
                        paint.setColor(shade(m, 0.92f));
                        float dw = 92 * (1 - easeOutCubic(onK));
                        rect.set(-46 - Math.max(8, 92 - dw) * 0.35f, -116, -46 + Math.max(10, dw), -4); c.drawRoundRect(rect, 12, 12, paint);
                    } else {
                        paint.setColor(shade(m, 0.6f));
                        rect.set(30, -110, 38, -60); c.drawRoundRect(rect, 4, 4, paint);
                    }
                    paint.setColor(shade(m, 0.6f));
                    rect.set(30, -176, 38, -136); c.drawRoundRect(rect, 4, 4, paint);
                    paint.setColor(Color.rgb(240, 98, 146)); c.drawCircle(-20, -160, 9, paint);   // 冰箱贴
                    paint.setColor(Color.rgb(66, 165, 245)); c.drawCircle(-2, -150, 7, paint);
                    break;
                }
                case STOVE: {
                    paint.setColor(m);
                    rect.set(-64, -110, 64, 0); c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(Color.rgb(55, 71, 79));
                    rect.set(-46, -74, 46, -16); c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(onK > 0.5f ? Color.rgb(255, 167, 38) : Color.rgb(84, 110, 122));
                    rect.set(-38, -66, 38, -24); c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(Color.rgb(38, 50, 56));
                    rect.set(-64, -118, 64, -106); c.drawRect(rect, paint);
                    for (int i = 0; i < 4; i++) { paint.setColor(Color.rgb(250, 250, 250)); c.drawCircle(-36 + i * 24, -92, 6, paint); }
                    if (onK > 0.05f) {   // 小火苗 + 锅里冒热气
                        paint.setColor(Color.rgb(84, 110, 122));
                        rect.set(-40, -150, 30, -118); c.drawRoundRect(rect, 10, 10, paint);
                        for (int i = 0; i < 3; i++) {
                            float f = (float) Math.sin(time * 12 + i * 2) * 4;
                            paint.setColor(Color.argb((int) (220 * onK), 255, 138, 50));
                            c.drawCircle(-24 + i * 20, -116 + f * 0.3f, 7 + f * 0.4f, paint);
                        }
                        for (int i = 0; i < 3; i++) {
                            float t = (time * 0.7f + i / 3f) % 1;
                            paint.setColor(Color.argb((int) (120 * (1 - t) * onK), 255, 255, 255));
                            c.drawCircle(-10 + (float) Math.sin(t * 8 + i) * 10, -160 - t * 80, 10 + t * 12, paint);
                        }
                    }
                    break;
                }
                case BENCH: {
                    paint.setColor(Color.rgb(84, 110, 122));
                    rect.set(-80, -60, -68, 0); c.drawRect(rect, paint);
                    rect.set(68, -60, 80, 0); c.drawRect(rect, paint);
                    paint.setColor(m);
                    for (int i = 0; i < 3; i++) { rect.set(-94, -126 + i * 22, 94, -112 + i * 22); c.drawRoundRect(rect, 6, 6, paint); }
                    rect.set(-94, -64, 94, -48); c.drawRoundRect(rect, 6, 6, paint);
                    break;
                }
                case LAMP: {
                    paint.setColor(Color.rgb(93, 64, 55));
                    rect.set(-30, -10, 30, 0); c.drawRoundRect(rect, 5, 5, paint);
                    rect.set(-4, -150, 4, -8); c.drawRect(rect, paint);
                    if (onK > 0.02f) {   // 灯光
                        paint.setColor(Color.argb((int) (90 * onK), 255, 241, 118));
                        path.reset(); path.moveTo(-34, -146); path.lineTo(34, -146); path.lineTo(70, -10); path.lineTo(-70, -10); path.close();
                        c.drawPath(path, paint);
                    }
                    paint.setColor(onK > 0.5f ? Color.rgb(255, 245, 157) : m);
                    path.reset(); path.moveTo(-24, -200); path.lineTo(24, -200); path.lineTo(44, -144); path.lineTo(-44, -144); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(shade(m, 0.8f));
                    rect.set(-46, -150, 46, -142); c.drawRoundRect(rect, 4, 4, paint);
                    break;
                }
                case TV: {
                    paint.setColor(Color.rgb(121, 85, 72));
                    rect.set(-70, -50, 70, 0); c.drawRoundRect(rect, 8, 8, paint);
                    paint.setColor(m);
                    rect.set(-74, -150, 74, -56); c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(Color.rgb(38, 50, 56));
                    rect.set(-64, -142, 64, -64); c.drawRoundRect(rect, 8, 8, paint);
                    if (onK > 0.05f) {   // 开着：小太阳在彩色山坡上蹦
                        c.save();
                        c.clipRect(-64, -142, 64, -64);
                        paint.setColor(Color.argb((int) (255 * onK), 129, 212, 250)); c.drawRect(-64, -142, 64, -64, paint);
                        paint.setColor(Color.argb((int) (255 * onK), 129, 199, 132)); c.drawCircle(-30, -40, 50, paint); c.drawCircle(40, -44, 46, paint);
                        float by = -100 - Math.abs((float) Math.sin(time * 4)) * 26;
                        paint.setColor(Color.argb((int) (255 * onK), 255, 202, 40)); c.drawCircle((float) Math.sin(time * 1.3f) * 30, by, 12, paint);
                        c.restore();
                    }
                    stroke.setColor(Color.rgb(84, 110, 122)); stroke.setStrokeWidth(4);
                    c.drawLine(-20, -150, -40, -186, stroke); c.drawLine(20, -150, 40, -186, stroke);
                    break;
                }
                case MUSH: {
                    paint.setColor(Color.rgb(255, 243, 224));
                    rect.set(-20, -70, 20, 0); c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(onK > 0.5f ? lighten(m) : m);
                    rect.set(-66, -140, 66, -40); c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(-30, -104, 10, paint); c.drawCircle(8, -118, 12, paint); c.drawCircle(36, -98, 8, paint);
                    paint.setColor(Color.rgb(62, 39, 35));
                    c.drawCircle(-8, -40, 3.5f, paint); c.drawCircle(8, -40, 3.5f, paint);
                    break;
                }
                case POT: case FLOWERS: case CACTUS: case SUNF: {
                    plant(c, kind, m, anim, ph);
                    break;
                }
                case TREE: {
                    float sway = (float) Math.sin(time * 1.2f + ph) * 2 + (anim < 1.2f ? (float) Math.sin(anim * 14) * (1 - anim / 1.2f) * 6 : 0);
                    c.save();
                    c.rotate(sway, 0, 0);
                    paint.setColor(Color.rgb(121, 85, 72));
                    rect.set(-14, -110, 14, 0); c.drawRoundRect(rect, 6, 6, paint);
                    paint.setColor(m);
                    c.drawCircle(-36, -140, 52, paint); c.drawCircle(36, -140, 52, paint); c.drawCircle(0, -190, 60, paint);
                    paint.setColor(Color.rgb(239, 83, 80));
                    c.drawCircle(-40, -130, 9, paint); c.drawCircle(30, -170, 9, paint); c.drawCircle(10, -120, 9, paint);
                    c.restore();
                    break;
                }
                case BALL: {
                    float jump = anim < 1.0f ? Math.abs((float) Math.sin(anim * Math.PI * 3)) * (1 - anim) * 140 : 0;
                    paint.setColor(Color.argb(50, 0, 0, 0));
                    c.drawCircle(0, -2, 30 - jump * 0.1f, paint);
                    c.save();
                    c.translate(0, -36 - jump);
                    c.rotate(anim < 1 ? anim * 720 : 0);
                    paint.setColor(m); c.drawCircle(0, 0, 36, paint);
                    paint.setColor(Color.WHITE);
                    rect.set(-36, -36, 36, 36); c.drawArc(rect, 0, 60, true, paint); c.drawArc(rect, 120, 60, true, paint); c.drawArc(rect, 240, 60, true, paint);
                    paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(0, 0, 8, paint);
                    c.restore();
                    break;
                }
                case TEDDY: {
                    int fur = m;
                    paint.setColor(fur);
                    c.drawCircle(-40, -16, 18, paint); c.drawCircle(40, -16, 18, paint);
                    rect.set(-42, -96, 42, -6); c.drawOval(rect, paint);
                    c.drawCircle(-32, -150, 16, paint); c.drawCircle(32, -150, 16, paint);
                    c.drawCircle(0, -126, 40, paint);
                    // 挥手
                    float wave = anim < 1.5f ? (float) Math.sin(anim * 14) * 30 * (1 - anim / 1.5f) : 0;
                    c.save(); c.rotate(-40 - wave, 34, -70);
                    rect.set(30, -82, 76, -58); c.drawRoundRect(rect, 12, 12, paint);
                    c.restore();
                    rect.set(-76, -82, -30, -58); c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(lighten(fur));
                    rect.set(-24, -76, 24, -26); c.drawOval(rect, paint);
                    rect.set(-18, -120, 18, -96); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(62, 39, 35));
                    c.drawCircle(-14, -134, 5, paint); c.drawCircle(14, -134, 5, paint); c.drawCircle(0, -112, 6, paint);
                    paint.setColor(Color.rgb(229, 57, 53));
                    path.reset(); path.moveTo(-14, -92); path.lineTo(14, -80); path.lineTo(14, -92); path.lineTo(-14, -80); path.close();
                    c.drawPath(path, paint);
                    break;
                }
                case BLOCKS: {
                    float tumble = anim < 1 ? (float) Math.sin(anim * 10) * (1 - anim) * 12 : 0;
                    for (int i = 0; i < 3; i++) {
                        float bx = i == 2 ? 0 : (i == 0 ? -26 : 26), by = i == 2 ? -100 : -50;
                        c.save();
                        c.rotate(tumble * (i - 1), bx, by + 25);
                        paint.setColor(i == 0 ? m : BOOKS[2 + i]);
                        rect.set(bx - 25, by, bx + 25, by + 50); c.drawRoundRect(rect, 6, 6, paint);
                        text.setTextSize(34); text.setColor(Color.WHITE);
                        c.drawText(LETTERS[i], bx, by + 37, text);
                        c.restore();
                    }
                    break;
                }
                case ROCKET: {
                    float fly = 0;
                    if (anim < 1.6f) { float t = anim / 1.6f; fly = (t < 0.5f ? easeInCubic(t * 2) : 1 - easeOutCubic((t - 0.5f) * 2)) * -380; }
                    paint.setColor(Color.rgb(120, 144, 156));
                    rect.set(-34, -12, 34, 0); c.drawRoundRect(rect, 5, 5, paint);
                    c.save();
                    c.translate(0, fly);
                    if (anim < 1.6f) {
                        paint.setColor(Color.rgb(255, 167, 38));
                        float fl = 20 + (float) Math.sin(time * 30) * 6;
                        path.reset(); path.moveTo(-12, -16); path.lineTo(12, -16); path.lineTo(0, -16 + fl); path.close();
                        c.drawPath(path, paint);
                    }
                    paint.setColor(m);
                    path.reset(); path.moveTo(-34, -16); path.lineTo(-20, -60); path.lineTo(-20, -16); path.close(); c.drawPath(path, paint);
                    path.reset(); path.moveTo(34, -16); path.lineTo(20, -60); path.lineTo(20, -16); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(236, 239, 241));
                    rect.set(-22, -150, 22, -16); c.drawRoundRect(rect, 22, 22, paint);
                    paint.setColor(m);
                    path.reset(); path.moveTo(-22, -120); path.quadTo(0, -190, 22, -120); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(66, 165, 245)); c.drawCircle(0, -90, 11, paint);
                    c.restore();
                    break;
                }
                case CAT: case DOG: case BUNNY: pet(c, kind, m, anim, ph); break;
                case FISH: {
                    paint.setColor(Color.rgb(161, 110, 72));
                    rect.set(-40, -40, 40, 0); c.drawRoundRect(rect, 6, 6, paint);
                    paint.setColor(Color.argb(120, 179, 229, 252));
                    c.drawCircle(0, -94, 56, paint);
                    paint.setColor(Color.argb(160, 79, 195, 247));
                    rect.set(-52, -110, 52, -42); c.drawArc(rect, 0, 180, true, paint);
                    rect.set(-52, -86, 52, -64); c.drawOval(rect, paint);
                    float sp = anim < 1.5f ? 4 : 1.2f;
                    float fxp = (float) Math.sin(time * sp + ph) * 26, dir = (float) Math.cos(time * sp + ph) >= 0 ? 1 : -1;
                    c.save();
                    c.translate(fxp, -84 + (float) Math.sin(time * 2.3f) * 4);
                    c.scale(dir, 1);
                    paint.setColor(m);
                    rect.set(-16, -9, 12, 9); c.drawOval(rect, paint);
                    path.reset(); path.moveTo(-12, 0); path.lineTo(-26, -10); path.lineTo(-26, 10); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(33, 33, 33)); c.drawCircle(5, -2, 2.5f, paint);
                    c.restore();
                    stroke.setColor(Color.argb(150, 255, 255, 255)); stroke.setStrokeWidth(4);
                    rect.set(-40, -140, 0, -100); c.drawArc(rect, 200, 60, false, stroke);
                    break;
                }
                case BIRD: {
                    paint.setColor(Color.rgb(161, 110, 72));
                    rect.set(-36, -18, 36, 0); c.drawRoundRect(rect, 6, 6, paint);
                    float hop = anim < 1.2f ? Math.abs((float) Math.sin(anim * 12)) * 16 : Math.abs((float) Math.sin(time * 3 + ph)) * 3;
                    c.save();
                    c.translate(0, -40 - hop);
                    paint.setColor(m);
                    rect.set(-18, -22, 18, 10); c.drawOval(rect, paint);
                    c.drawCircle(12, -24, 12, paint);
                    paint.setColor(Color.rgb(255, 143, 0));
                    path.reset(); path.moveTo(22, -26); path.lineTo(32, -22); path.lineTo(22, -18); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(33, 33, 33)); c.drawCircle(15, -27, 2.5f, paint);
                    c.restore();
                    stroke.setColor(Color.rgb(255, 202, 40)); stroke.setStrokeWidth(4);
                    for (int i = -3; i <= 3; i++) c.drawLine(i * 12, -16, i * 7, -132 + Math.abs(i) * 6, stroke);
                    rect.set(-42, -170, 42, -60); c.drawArc(rect, 180, 180, false, stroke);
                    c.drawCircle(0, -174, 6, stroke);
                    break;
                }
                case WINDOW: {
                    paint.setColor(Color.rgb(250, 245, 235));
                    rect.set(-76, -76, 76, 76); c.drawRoundRect(rect, 10, 10, paint);
                    int sky = blend(Color.rgb(129, 212, 250), Color.rgb(26, 35, 126), nightK);
                    paint.setColor(sky);
                    rect.set(-64, -64, 64, 64); c.drawRect(rect, paint);
                    if (nightK < 0.5f) { paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(24, -24, 18, paint); }
                    else {
                        paint.setColor(Color.rgb(255, 249, 196)); c.drawCircle(22, -26, 16, paint);
                        paint.setColor(sky); c.drawCircle(30, -32, 13, paint);
                        text.setTextSize(16); text.setColor(Color.WHITE);
                        c.drawText("✦", -36, -30, text); c.drawText("✦", -10, 10, text); c.drawText("✦", 40, 30, text);
                    }
                    paint.setColor(Color.rgb(250, 245, 235));
                    rect.set(-4, -64, 4, 64); c.drawRect(rect, paint);
                    rect.set(-64, -4, 64, 4); c.drawRect(rect, paint);
                    // 窗帘
                    paint.setColor(m);
                    float cw = 26 + (anim < 0.8f ? (float) Math.sin(anim / 0.8f * Math.PI) * 30 : 0);
                    path.reset(); path.moveTo(-84, -86); path.lineTo(-84 + cw + 14, -86); path.quadTo(-84 + cw, 0, -84 + cw + 10, 86); path.lineTo(-84, 86); path.close(); c.drawPath(path, paint);
                    path.reset(); path.moveTo(84, -86); path.lineTo(84 - cw - 14, -86); path.quadTo(84 - cw, 0, 84 - cw - 10, 86); path.lineTo(84, 86); path.close(); c.drawPath(path, paint);
                    paint.setColor(Color.rgb(161, 110, 72));
                    rect.set(-96, -96, 96, -84); c.drawRoundRect(rect, 6, 6, paint);
                    break;
                }
                case CLOCK: {
                    float bob = anim < 1 ? (float) Math.sin(anim * 20) * (1 - anim) * 0.12f : 0;
                    c.save(); c.scale(1 + bob, 1 - bob);
                    paint.setColor(m); c.drawCircle(0, 0, 60, paint);
                    paint.setColor(Color.WHITE); c.drawCircle(0, 0, 48, paint);
                    paint.setColor(Color.rgb(93, 64, 55));
                    for (int i = 0; i < 12; i++) { double a = i * Math.PI / 6; c.drawCircle((float) Math.cos(a) * 40, (float) Math.sin(a) * 40, i % 3 == 0 ? 4 : 2.2f, paint); }
                    stroke.setColor(Color.rgb(62, 39, 35)); stroke.setStrokeWidth(5);
                    double am = time * 0.6, ah = time * 0.05;
                    c.drawLine(0, 0, (float) Math.sin(am) * 34, -(float) Math.cos(am) * 34, stroke);
                    stroke.setStrokeWidth(7);
                    c.drawLine(0, 0, (float) Math.sin(ah) * 22, -(float) Math.cos(ah) * 22, stroke);
                    paint.setColor(Color.rgb(229, 57, 53)); c.drawCircle(0, 0, 5, paint);
                    c.restore();
                    if (anim < 1.2f) {   // 布谷！小鸟探出来
                        float o = (float) Math.sin(Math.min(1, anim / 1.2f) * Math.PI);
                        paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(0, -64 - 30 * o, 14 * o, paint);
                        paint.setColor(Color.rgb(255, 143, 0)); c.drawCircle(12 * o, -64 - 30 * o, 5 * o, paint);
                    }
                    break;
                }
                case PICTURE: {
                    float tilt = anim < 1.2f ? (float) Math.sin(anim * 12) * (1 - anim / 1.2f) * 10 : 0;
                    c.save(); c.rotate(tilt, 0, -70);
                    stroke.setColor(Color.rgb(121, 85, 72)); stroke.setStrokeWidth(3);
                    c.drawLine(-30, -54, 0, -78, stroke); c.drawLine(30, -54, 0, -78, stroke);
                    paint.setColor(m); rect.set(-76, -56, 76, 56); c.drawRoundRect(rect, 6, 6, paint);
                    paint.setColor(Color.rgb(179, 229, 252)); rect.set(-62, -42, 62, 42); c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(129, 199, 132));
                    path.reset(); path.moveTo(-62, 42); path.lineTo(-20, -12); path.lineTo(10, 20); path.lineTo(34, -4); path.lineTo(62, 26); path.lineTo(62, 42); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(36, -22, 10, paint);
                    c.restore();
                    break;
                }
                case GARLAND: {
                    stroke.setColor(Color.rgb(85, 139, 47)); stroke.setStrokeWidth(4);
                    path.reset(); path.moveTo(-94, -30); path.quadTo(0, 40, 94, -30);
                    c.drawPath(path, stroke);
                    for (int i = 0; i < 7; i++) {
                        float t = (i + 0.5f) / 7, bx = -94 + 188 * t, by = -30 + 140 * t * (1 - t) * 0.5f * 2 + 8;
                        boolean lit = onK > 0.5f && ((int) (time * 3) + i) % 3 != 0;
                        int bc = i % 5 == 4 ? m : BOOKS[i % 5];
                        if (lit) { paint.setColor((bc & 0x00FFFFFF) | 0x66000000); c.drawCircle(bx, by + 10, 18, paint); }
                        paint.setColor(lit ? lighten(bc) : shade(bc, 0.7f));
                        rect.set(bx - 8, by, bx + 8, by + 22); c.drawOval(rect, paint);
                    }
                    break;
                }
            }
        }

        private void plant(Canvas c, int kind, int m, float anim, float ph) {
            float sway = (float) Math.sin(time * 1.6f + ph) * 3 + (anim < 1.2f ? (float) Math.sin(anim * 16) * (1 - anim / 1.2f) * 10 : 0);
            int pot = kind == FLOWERS ? m : Color.rgb(205, 120, 80);
            paint.setColor(pot);
            path.reset(); path.moveTo(-32, -56); path.lineTo(32, -56); path.lineTo(24, 0); path.lineTo(-24, 0); path.close();
            c.drawPath(path, paint);
            paint.setColor(shade(pot, 0.85f));
            rect.set(-36, -62, 36, -50); c.drawRoundRect(rect, 5, 5, paint);
            c.save();
            c.rotate(sway, 0, -56);
            switch (kind) {
                case POT: {
                    paint.setColor(kind == POT && m != MAIN[POT] ? m : Color.rgb(76, 175, 80));
                    for (int i = 0; i < 5; i++) {
                        c.save(); c.rotate(-60 + i * 30, 0, -60);
                        rect.set(-14, -150, 14, -60); c.drawOval(rect, paint);
                        c.restore();
                    }
                    break;
                }
                case FLOWERS: {
                    stroke.setColor(Color.rgb(76, 175, 80)); stroke.setStrokeWidth(5);
                    float bloom = anim < 0.6f ? 1 + 0.3f * (float) Math.sin(anim / 0.6f * Math.PI) : 1;
                    for (int i = -1; i <= 1; i++) {
                        float tx = i * 26, ty = -130 + Math.abs(i) * 18;
                        c.drawLine(0, -58, tx, ty, stroke);
                        paint.setColor(PETALS[i + 1]);
                        for (int p = 0; p < 5; p++) {
                            double a = p * Math.PI * 2 / 5 + time * 0.3;
                            c.drawCircle(tx + (float) Math.cos(a) * 11 * bloom, ty + (float) Math.sin(a) * 11 * bloom, 9 * bloom, paint);
                        }
                        paint.setColor(Color.rgb(255, 241, 118)); c.drawCircle(tx, ty, 7, paint);
                    }
                    break;
                }
                case CACTUS: {
                    paint.setColor(m == MAIN[CACTUS] ? Color.rgb(102, 187, 106) : m);
                    rect.set(-18, -150, 18, -56); c.drawRoundRect(rect, 18, 18, paint);
                    rect.set(-46, -120, -26, -80); c.drawRoundRect(rect, 10, 10, paint);
                    rect.set(-46, -92, -14, -78); c.drawRoundRect(rect, 7, 7, paint);
                    rect.set(26, -134, 46, -96); c.drawRoundRect(rect, 10, 10, paint);
                    rect.set(14, -108, 46, -94); c.drawRoundRect(rect, 7, 7, paint);
                    paint.setColor(Color.rgb(240, 98, 146)); c.drawCircle(0, -152, 9, paint);
                    break;
                }
                default: {   // 向日葵
                    stroke.setColor(Color.rgb(76, 175, 80)); stroke.setStrokeWidth(8);
                    c.drawLine(0, -58, 0, -170, stroke);
                    paint.setColor(Color.rgb(102, 187, 106));
                    rect.set(0, -120, 40, -100); c.drawOval(rect, paint);
                    paint.setColor(m);
                    for (int p = 0; p < 12; p++) {
                        double a = p * Math.PI / 6 + time * 0.2;
                        c.drawCircle((float) Math.cos(a) * 28, -190 + (float) Math.sin(a) * 28, 13, paint);
                    }
                    paint.setColor(Color.rgb(121, 85, 72)); c.drawCircle(0, -190, 22, paint);
                    paint.setColor(Color.rgb(62, 39, 35));
                    c.drawCircle(-7, -194, 3, paint); c.drawCircle(7, -194, 3, paint);
                    stroke.setColor(Color.rgb(62, 39, 35)); stroke.setStrokeWidth(3);
                    rect.set(-8, -192, 8, -180); c.drawArc(rect, 20, 140, false, stroke);
                    break;
                }
            }
            c.restore();
        }

        private void pet(Canvas c, int kind, int m, float anim, float ph) {
            float jump = anim < 0.7f ? (float) Math.sin(anim / 0.7f * Math.PI) * 60 : 0;
            float breathe = (float) Math.sin(time * 3 + ph) * 0.02f;
            float blink = ((time + ph) % 3.5f) < 0.15f ? 0.15f : 1;
            c.save();
            c.translate(0, -jump);
            c.scale(1 + breathe, 1 - breathe, 0, 0);
            int light = lighten(m);
            if (kind == CAT || kind == DOG) {
                // 尾巴
                stroke.setColor(m); stroke.setStrokeWidth(12);
                float wag = (float) Math.sin(time * (kind == DOG ? 10 : 2.5f) + ph) * (kind == DOG ? 18 : 10);
                path.reset(); path.moveTo(-30, -20); path.quadTo(-70, -30 + wag * 0.3f, -66 + wag, -76);
                c.drawPath(path, stroke);
            } else {
                paint.setColor(Color.WHITE); c.drawCircle(-36, -22, 14, paint);
            }
            paint.setColor(m);
            rect.set(-40, -80, 40, 0); c.drawOval(rect, paint);
            paint.setColor(light);
            rect.set(-20, -60, 20, -6); c.drawOval(rect, paint);
            // 头
            float hy = -104;
            if (kind == CAT) {
                paint.setColor(m);
                path.reset(); path.moveTo(-36, hy - 10); path.lineTo(-30, hy - 52); path.lineTo(-8, hy - 30); path.close(); c.drawPath(path, paint);
                path.reset(); path.moveTo(36, hy - 10); path.lineTo(30, hy - 52); path.lineTo(8, hy - 30); path.close(); c.drawPath(path, paint);
            } else if (kind == BUNNY) {
                paint.setColor(m);
                rect.set(-28, hy - 96, -8, hy - 20); c.drawOval(rect, paint);
                rect.set(8, hy - 96, 28, hy - 20); c.drawOval(rect, paint);
                paint.setColor(Color.rgb(248, 187, 208));
                rect.set(-23, hy - 86, -13, hy - 30); c.drawOval(rect, paint);
                rect.set(13, hy - 86, 23, hy - 30); c.drawOval(rect, paint);
            }
            paint.setColor(m);
            c.drawCircle(0, hy, 38, paint);
            if (kind == DOG) {   // 垂耳朵
                paint.setColor(shade(m, 0.7f));
                rect.set(-46, hy - 30, -24, hy + 22); c.drawOval(rect, paint);
                rect.set(24, hy - 30, 46, hy + 22); c.drawOval(rect, paint);
                paint.setColor(light);
                rect.set(-18, hy, 18, hy + 26); c.drawOval(rect, paint);
            }
            paint.setColor(Color.rgb(33, 33, 33));
            rect.set(-20, hy - 12 - 6 * blink, -8, hy - 12 + 6 * blink); c.drawOval(rect, paint);
            rect.set(8, hy - 12 - 6 * blink, 20, hy - 12 + 6 * blink); c.drawOval(rect, paint);
            paint.setColor(kind == DOG ? Color.rgb(33, 33, 33) : Color.rgb(240, 98, 146));
            c.drawCircle(0, hy + 4, 5, paint);
            paint.setColor(Color.argb(90, 255, 82, 82));
            c.drawCircle(-24, hy + 6, 7, paint); c.drawCircle(24, hy + 6, 7, paint);
            if (kind == CAT) {
                stroke.setColor(Color.argb(140, 62, 39, 35)); stroke.setStrokeWidth(2);
                c.drawLine(10, hy + 6, 34, hy + 2, stroke); c.drawLine(-10, hy + 6, -34, hy + 2, stroke);
            }
            c.restore();
        }

        private static int shade(int c, float f) { return Color.rgb((int) (Color.red(c) * f), (int) (Color.green(c) * f), (int) (Color.blue(c) * f)); }
        private static int lighten(int c) { return Color.rgb((Color.red(c) + 255) / 2, (Color.green(c) + 255) / 2, (Color.blue(c) + 255) / 2); }
        private static int blend(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private void star(Canvas c, float x, float y, float ro, float ri) {
            path.reset();
            for (int j = 0; j < 10; j++) {
                double a = -Math.PI / 2 + j * Math.PI / 5;
                float rr = j % 2 == 0 ? ro : ri;
                float px = x + (float) Math.cos(a) * rr, py = y + (float) Math.sin(a) * rr;
                if (j == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            c.drawPath(path, paint);
        }

        // ------------------------------------------------------------ 小手、目录、HUD、卡片

        private void drawHand(Canvas c) {
            float shx = shakeT < 0.35f ? (float) Math.sin(shakeT * 50) * (1 - shakeT / 0.35f) * 14 : 0;
            float bob = (float) Math.sin(time * 4) * 6;
            float hx = curX + 40 * curK + shx, hy = curY - (cr == 0 ? 10 : 30 * curK) + bob;
            c.save();
            c.translate(X(hx), Y(hy));
            c.scale(s, s);
            int hd = hand();
            if (hd >= TOOL) {   // 拿着工具：小手旁边显示工具
                text.setTextSize(54); text.setColor(Color.BLACK);
                c.drawText(toolIcon(hd), 40, -10, text);
            }
            text.setTextSize(70); text.setColor(Color.BLACK);
            c.drawText("👆", 0, 50, text);
            c.restore();
        }

        private static String toolIcon(int t) {
            switch (t) {
                case T_HAND: return "✋";
                case T_FLIP: return "🔄";
                case T_COLOR: return "🎨";
                default: return "🗑";
            }
        }

        private void drawCatalog(Canvas c) {
            float top = FLOOR_Y;
            paint.setColor(Color.rgb(141, 103, 70));
            rect.set(X(0), Y(top), X(W), Y(H));
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(109, 76, 52));
            rect.set(X(0), Y(top), X(W), Y(top + 8));
            c.drawRect(rect, paint);
            int[] it = items();
            int sel = selIndex();
            float box = baby ? 112 : 104, bs = baby ? 100 : 88, cy = baby ? 836 : 816;
            boolean active = state == EDIT && cr == CAT_ROW;
            c.save();
            c.clipRect(X(70), Y(top + 6), X(1530), Y(H));
            for (int i = 0; i < it.length; i++) {
                float x = 100 + box / 2 + i * box - catScroll;
                if (x < 20 || x > 1580) continue;
                boolean isSel = i == sel;
                float k = isSel ? (active ? 1.12f : 1.04f) * (isSel ? itemK : 1) : 0.92f;
                c.save();
                c.scale(k, k, X(x), Y(cy));
                paint.setColor(isSel ? (active ? Color.rgb(255, 241, 118) : Color.rgb(255, 224, 178)) : Color.argb(200, 255, 248, 225));
                rect.set(X(x - bs / 2), Y(cy - bs / 2), X(x + bs / 2), Y(cy + bs / 2));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                drawIcon(c, it[i], x, cy, bs);
                c.restore();
            }
            c.restore();
            if (!baby) {   // 分类
                float ty = 878;
                boolean tabAct = state == EDIT && cr == TAB_ROW;
                for (int i = 0; i < TABS.length; i++) {
                    float x = 800 + (i - 3.5f) * 96;
                    boolean isSel = i == tab;
                    float k = tabK[i] * (isSel ? 1.1f : 0.9f);
                    c.save();
                    c.scale(k, k, X(x), Y(ty));
                    paint.setColor(isSel ? (tabAct ? Color.rgb(255, 241, 118) : Color.rgb(255, 204, 128)) : Color.argb(90, 255, 255, 255));
                    rect.set(X(x - 40), Y(ty - 19), X(x + 40), Y(ty + 19));
                    c.drawRoundRect(rect, 19 * s, 19 * s, paint);
                    text.setTextSize(28 * s); text.setColor(Color.BLACK);
                    c.drawText(TAB_ICON[i], X(x), Y(ty + 10), text);
                    c.restore();
                }
            }
            if (active) {   // 提示可以按上回到房间
                float b = (float) Math.abs(Math.sin(time * 4)) * 8;
                text.setTextSize(36 * s); text.setColor(Color.rgb(255, 241, 118));
                c.drawText("▲ OK", X(1555), Y(cy - 10 - b), text);
            }
        }

        private void drawIcon(Canvas c, int code, float x, float y, float bs) {
            if (code >= TOOL) {
                text.setTextSize(bs * 0.55f * s); text.setColor(Color.BLACK);
                c.drawText(toolIcon(code), X(x), Y(y + bs * 0.2f), text);
                return;
            }
            if (code >= FLOOR) {   // 地板小样
                c.save();
                c.clipRect(X(x - bs * 0.38f), Y(y - bs * 0.3f), X(x + bs * 0.38f), Y(y + bs * 0.38f));
                float so = s, oxo = ox, oyo = oy;
                s = so * 0.2f; ox = oxo + (x - 800 * 0.2f) * so; oy = oyo + (y - 600 * 0.2f) * so;
                drawFloor(c, code - FLOOR);
                s = so; ox = oxo; oy = oyo;
                c.restore();
                return;
            }
            if (code >= PAPER) {   // 墙纸小样
                c.save();
                c.clipRect(X(x - bs * 0.38f), Y(y - bs * 0.38f), X(x + bs * 0.38f), Y(y + bs * 0.38f));
                float so = s, oxo = ox, oyo = oy;
                s = so * 0.2f; ox = oxo + (x - 800 * 0.2f) * so; oy = oyo + (y - 215 * 0.2f) * so;
                drawPaper(c, code - PAPER);
                s = so; ox = oxo; oy = oyo;
                c.restore();
                return;
            }
            if (code >= RUG) {
                drawRug(c, x, y + 26, 0.42f, code - RUG, RUG_COL[code - RUG]);
                return;
            }
            float k = isWall(code) ? 0.42f : (code == TREE || code == SUNF || code == LAMP || code == FRIDGE || code == SHELF ? 0.34f : 0.4f);
            c.save();
            c.translate(X(x), Y(isWall(code) ? y : y + bs * 0.4f));
            c.scale(s * k, s * k);
            drawItem(c, code, 0, false, 9, 0, 0);
            c.restore();
        }

        private void pill(Canvas c, float x, float cy, String str, float size, int fg, float k, float pw) {
            text.setTextSize(size);
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, x + pw / 2, cy);
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(x, cy - ph / 2, x + pw, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变化时不晃
            c.drawText(str, x + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float size = 32 * s, cy = Y(46), x = X(30);
            String a = ROOM_ICON[roomI] + " " + ROOM_NAME[roomI];
            float wa = pw("🛏 卧室", size);
            pill(c, x, cy, a, size, Color.WHITE, 1, wa);
            String b = "🏠 " + Math.round(shownCount);
            float wb = pw("🏠 88", size);
            pill(c, x + wa + size * 0.5f, cy, b, size, Color.rgb(255, 224, 130), 1 + 0.08f * (float) Math.sin(countPulse * Math.PI), wb);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, X(1570) - wbb, cy, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void drawBits(Canvas c) {
            for (Bit b : bits) {
                if (!b.on) continue;
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.6f));
                text.setTextSize(b.size * s);
                text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.save();
                c.rotate(b.rot, X(b.x), Y(b.y));
                c.drawText(b.s, X(b.x), Y(b.y) + b.size * 0.35f * s, text);
                c.restore();
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = clamp01(cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 960, ch = 580, cx = 800, cy = 450;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(244, 255, 248, 225));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            float top = cy - ch / 2;
            text.setTextSize(76 * s);
            text.setColor(Color.rgb(141, 103, 70));
            if (state == TITLE) {
                c.drawText("我的小房间 🏠", X(cx), Y(top + 100), text);
                for (int i = 0; i < 4; i++) {
                    float bx = cx + (i - 1.5f) * 215, by = top + 270;
                    boolean sel = i == roomI;
                    float k = roomK[i] * (sel ? 1.12f : 0.9f);
                    c.save();
                    c.scale(k, k, X(bx), Y(by));
                    paint.setColor(sel ? Color.rgb(255, 204, 128) : Color.argb(80, 141, 103, 70));
                    rect.set(X(bx - 95), Y(by - 100), X(bx + 95), Y(by + 100));
                    c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                    text.setTextSize(86 * s); text.setColor(Color.BLACK);
                    c.drawText(ROOM_ICON[i], X(bx), Y(by + 14), text);
                    text.setTextSize(36 * s); text.setColor(sel ? Color.rgb(121, 85, 72) : Color.rgb(161, 136, 127));
                    c.drawText(ROOM_NAME[i], X(bx), Y(by + 80), text);
                    c.restore();
                }
                hints(c, top, ch, "◀ ▶ 选房间　OK 进去");
            } else {
                c.drawText("休息一下 ☕", X(cx), Y(top + 100), text);
                text.setTextSize(40 * s); text.setColor(Color.rgb(121, 85, 72));
                c.drawText("OK 继续", X(cx), Y(top + 200), text);
                text.setTextSize(34 * s);
                c.drawText("◀ 换房间　　房间会自动保存", X(cx), Y(top + 270), text);
                c.drawText("再按 返回 退出", X(cx), Y(top + 325), text);
                hints(c, top, ch, null);
            }
            c.restore();
        }

        private void hints(Canvas c, float top, float ch, String main) {
            text.setTextSize(30 * s);
            text.setColor(Color.rgb(161, 136, 127));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), X(800), Y(top + ch - 110), text);
            if (main != null) {
                text.setTextSize(44 * s);
                text.setColor(Color.rgb(230, 81, 0));
                c.drawText(main, X(800), Y(top + ch - 45), text);
            }
        }
    }
}
