package com.jack.tvsticker;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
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
 * 贴纸画：先挑一个场景（草地 / 海底 / 太空 / 城市 / 糖果乐园，都是代码画的），再从右边的贴纸盒里拿贴纸，
 * 把小手移到画面上按 OK 「啪」地贴上去（拿着的贴纸可以一直贴）。
 * 下面一排：✋ 空手（空手时 OK 选中贴纸，按住 OK 可以拖着走）、换场景、放大、缩小、转一转、翻面、删掉。
 * 贴纸会轻轻地动（小动物蹦、花草摇、车子晃…）。每个画框自动保存，首页是小画册。返回键打开菜单。
 */
public class StickerActivity extends Activity {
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
            float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X), hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            float sx = e.getAxisValue(MotionEvent.AXIS_X), sy = e.getAxisValue(MotionEvent.AXIS_Y);
            if (game.analog()) {   // 贴贴纸时：摇杆直接控制小手的速度
                game.stick(Math.abs(hx) > 0.5f ? hx : sx, Math.abs(hy) > 0.5f ? hy : sy);
                return true;
            }
            float x = hx, y = hy;
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) { x = sx; y = sy; }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f) dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    /** 一张贴上去的贴纸。目标值（scale/rot/flip）变了以后，显示值缓动地追过去。 */
    static final class St {
        int cat, idx;
        float x, y, scale = 1, rot;
        boolean flip;
        float shownScale, shownRot, shownFlip = 1, popT, dieT = -1, phase;
    }

    static final class Bit { float x, y, vx, vy, life, max, rot; int color; }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final float SX = 40, SY = 40, SW = 1180, SH = 720;   // 场景
        private static final float SZ = 120;                                 // 贴纸 1 倍时的大小
        private static final int GALLERY = 0, EDIT = 1, MENU = 2;
        private static final int SLOTS = 8, MAX_STICKERS = 60, SCENES = 5;
        static final String[][] STICKERS = {
                {"🐶", "🐱", "🐰", "🐻", "🐼", "🐸", "🐷", "🐥", "🐘", "🐠"},
                {"🌸", "🌻", "🌷", "🌳", "🌴", "🌵", "🍄", "🍀", "🌹", "🌲"},
                {"🚗", "🚌", "🚓", "🚒", "🚑", "🚲", "🚀", "✈️", "🚂", "⛵"},
                {"🍎", "🍌", "🍉", "🍓", "🍰", "🍦", "🍩", "🍪", "🍭", "🍕"},
                {"☀️", "⛅", "☁️", "🌈", "⭐", "🌙", "❄️", "⚡", "💧", "☔"},
                {"😀", "😄", "😊", "😍", "😜", "😎", "😴", "😮", "😇", "🙂"}};
        private static final int CATS = 6;
        private static final int[] CITY_H = {300, 420, 250, 360, 470, 280, 390, 320};
        private static final int[] CITY_COLORS = {Color.rgb(121, 134, 203), Color.rgb(77, 182, 172), Color.rgb(255, 138, 101), Color.rgb(149, 117, 205),
                Color.rgb(100, 181, 246), Color.rgb(240, 98, 146), Color.rgb(129, 199, 132), Color.rgb(255, 183, 77)};
        private static final int[] CAT_COLORS = {
                Color.rgb(255, 183, 77), Color.rgb(129, 199, 132), Color.rgb(100, 181, 246),
                Color.rgb(240, 98, 146), Color.rgb(77, 208, 225), Color.rgb(255, 213, 79)};
        // 按钮种类
        private static final int B_TAB = 0, B_STK = 1, B_HAND = 2, B_SCENE = 3, B_BIG = 4, B_SMALL = 5, B_ROT = 6, B_FLIP = 7, B_DEL = 8;

        private final boolean baby = KidCare.baby();
        @SuppressWarnings("unchecked")
        private final ArrayList<St>[] slots = new ArrayList[SLOTS];
        private final int[] slotScene = new int[SLOTS];
        private final boolean[] used = new boolean[SLOTS];   // 这个画框动过没有（只换了场景也算）
        private final float[] thumbK = new float[SLOTS];
        private final Bitmap[][] emoji = new Bitmap[CATS][10];
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Bit> bitPool = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path(), star = new Path();
        private final Shader[] sky = new Shader[SCENES];
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        // 按钮
        private final float[] bx = new float[40], by = new float[40], br = new float[40], bk = new float[40];
        private final int[] btype = new int[40], bval = new int[40];
        private int bn;

        private int state = GALLERY, sel, menuSel, slot, cat, scene, sceneFrom;
        private int handCat = -1, handIdx;                 // 手里拿着的贴纸；-1 = 空手
        private ArrayList<St> list;
        private St picked, dragging;
        private float dragDx, dragDy;
        private float time, galleryT, enterT, cardT, trayT = 1, sceneT = 1, pressT = 9, noSelT = 9, handT = 9;
        private float cx = SX + SW / 2, cy = SY + SH / 2, vx, vy, stickX, stickY, holdT;
        private boolean left, right, up, down, okHeld;
        private Shader bgShader;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("sticker", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            sel = Math.max(0, Math.min(SLOTS - 1, prefs.getInt("sel", 0)));
            cat = Math.max(0, Math.min(CATS - 1, prefs.getInt("cat", 0)));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            dash.setStyle(Paint.Style.STROKE);
            dash.setStrokeWidth(5);
            dash.setStrokeCap(Paint.Cap.ROUND);
            dash.setPathEffect(new DashPathEffect(new float[]{14, 12}, 0));
            for (int i = 0; i < SLOTS; i++) {
                slots[i] = new ArrayList<>();
                slotScene[i] = load(prefs.getString("s" + i, null), slots[i]);
                used[i] = prefs.contains("s" + i);
                thumbK[i] = 1;
            }
            for (int i = 0; i < 10; i++) {
                double a = Math.PI / 5 * i - Math.PI / 2;
                float r = i % 2 == 0 ? 1f : 0.45f;
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
            // 天空渐变：用场景本地坐标，画缩略图时跟着画布一起缩放
            sky[0] = grad(Color.rgb(129, 212, 250), Color.rgb(225, 245, 254), 0, 520);
            sky[1] = grad(Color.rgb(128, 222, 234), Color.rgb(1, 87, 155), 0, SH);
            sky[2] = grad(Color.rgb(13, 17, 48), Color.rgb(49, 27, 86), 0, SH);
            sky[3] = grad(Color.rgb(255, 204, 128), Color.rgb(179, 229, 252), 0, 560);
            sky[4] = grad(Color.rgb(248, 187, 208), Color.rgb(225, 190, 231), 0, SH);
            buildButtons();
            setFocusable(true);
        }

        private static Shader grad(int a, int b, float y0, float y1) {
            return new LinearGradient(0, y0, 0, y1, a, b, Shader.TileMode.CLAMP);
        }

        private void addB(int type, int val, float x, float y, float r) {
            btype[bn] = type; bval[bn] = val; bx[bn] = x; by[bn] = y; br[bn] = r; bk[bn] = 1; bn++;
        }

        private void buildButtons() {
            for (int i = 0; i < CATS; i++) addB(B_TAB, i, 1300 + (i % 3) * 112, 100 + (i / 3) * 96, 42);
            for (int i = 0; i < 10; i++) addB(B_STK, i, 1340 + (i % 2) * 145, 312 + (i / 2) * 110, 50);
            addB(B_HAND, 0, 92, 828, 36);
            for (int i = 0; i < SCENES; i++) addB(B_SCENE, i, 200 + i * 84, 828, 34);
            addB(B_BIG, 0, 690, 828, 36);
            addB(B_SMALL, 0, 790, 828, 36);
            addB(B_ROT, 0, 890, 828, 36);
            addB(B_FLIP, 0, 990, 828, 36);
            addB(B_DEL, 0, 1110, 828, 36);
        }

        private int hitButton(float x, float y) {
            int best = -1;
            float bestD = Float.MAX_VALUE;
            for (int i = 0; i < bn; i++) {
                float dx = x - bx[i], dy = y - by[i], d = dx * dx + dy * dy, r = br[i] * (baby ? 1.45f : 1.2f) + 6;
                if (d < r * r && d < bestD) { bestD = d; best = i; }
            }
            return best;
        }

        private Bitmap emojiBmp(int c, int i) {
            Bitmap b = emoji[c][i];
            if (b == null) {   // 第一次用到时把 emoji 画成位图，之后直接贴图，又快又清楚
                b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
                Canvas bc = new Canvas(b);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(92);
                Paint.FontMetrics fm = p.getFontMetrics();
                bc.drawText(STICKERS[c][i], 64, 64 - (fm.ascent + fm.descent) / 2, p);
                emoji[c][i] = b;
            }
            return b;
        }

        // ------------------------------------------------------------ 保存

        private void saveSlot() {
            StringBuilder sb = new StringBuilder();
            sb.append(scene);
            for (St st : list) {
                if (st.dieT >= 0) continue;
                sb.append(';').append(st.cat).append(',').append(st.idx).append(',').append(Math.round(st.x)).append(',').append(Math.round(st.y))
                        .append(',').append(Math.round(st.scale * 100)).append(',').append(Math.round(st.rot)).append(',').append(st.flip ? 1 : 0);
            }
            slotScene[slot] = scene;
            used[slot] = true;
            prefs.edit().putString("s" + slot, sb.toString()).apply();
        }

        private int load(String s, ArrayList<St> out) {
            if (s == null || s.length() == 0) return 0;
            try {
                String[] parts = s.split(";");
                int sc = Math.max(0, Math.min(SCENES - 1, Integer.parseInt(parts[0])));
                for (int k = 1; k < parts.length; k++) {
                    String[] f = parts[k].split(",");
                    if (f.length < 7) continue;
                    St st = new St();
                    st.cat = Math.max(0, Math.min(CATS - 1, Integer.parseInt(f[0])));
                    st.idx = Math.max(0, Math.min(9, Integer.parseInt(f[1])));
                    st.x = Integer.parseInt(f[2]); st.y = Integer.parseInt(f[3]);
                    st.scale = Math.max(0.4f, Math.min(3f, Integer.parseInt(f[4]) / 100f));
                    st.rot = Integer.parseInt(f[5]);
                    st.flip = "1".equals(f[6]);
                    st.shownScale = st.scale; st.shownRot = st.rot; st.shownFlip = st.flip ? -1 : 1; st.popT = 1;
                    st.phase = random.nextFloat() * 6.28f;
                    out.add(st);
                }
                return sc;
            } catch (Exception e) {
                out.clear();
                return 0;
            }
        }

        // ------------------------------------------------------------ 操作

        private boolean inScene() { return cx >= SX && cx <= SX + SW && cy >= SY && cy <= SY + SH; }

        private St hitSticker(float lx, float ly) {
            for (int i = list.size() - 1; i >= 0; i--) {   // 从最上面那张开始找
                St st = list.get(i);
                if (st.dieT >= 0) continue;
                float r = SZ * st.scale * (baby ? 0.62f : 0.5f) + 10, dx = lx - st.x, dy = ly - st.y;
                if (dx * dx + dy * dy < r * r) return st;
            }
            return null;
        }

        private void burst(float lx, float ly, int n, int baseColor) {
            for (int i = 0; i < n; i++) {
                Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
                double a = random.nextDouble() * Math.PI * 2;
                float sp = 160 + random.nextFloat() * 260;
                b.x = lx; b.y = ly; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f;
                b.rot = random.nextFloat() * 360;
                b.color = i % 3 == 0 ? Color.WHITE : i % 3 == 1 ? Color.rgb(255, 235, 59) : baseColor;
                bits.add(b);
            }
        }

        private void stamp(float lx, float ly) {
            int alive = 0;
            for (St st : list) if (st.dieT < 0) alive++;
            if (alive >= MAX_STICKERS) { sound(Sfx.BUMP); return; }
            St st = new St();
            st.cat = handCat; st.idx = handIdx;
            st.x = lx; st.y = ly;
            st.scale = baby ? 1.35f : 1.1f;
            st.shownScale = st.scale; st.shownFlip = 1;
            st.popT = 0;
            st.phase = random.nextFloat() * 6.28f;
            list.add(st);
            picked = st;
            burst(lx, ly, 14, CAT_COLORS[st.cat]);
            saveSlot();
            sound(Sfx.STAMP);
        }

        private void useButton(int b) {
            bk[b] = 1.35f;
            int v = bval[b];
            switch (btype[b]) {
                case B_TAB:
                    if (cat != v) { cat = v; trayT = 0; prefs.edit().putInt("cat", v).apply(); }
                    sound(Sfx.CLICK);
                    break;
                case B_STK:
                    handCat = cat; handIdx = v; handT = 0;
                    sound(Sfx.PICK);
                    break;
                case B_HAND:
                    handCat = -1; handT = 0;
                    sound(Sfx.CLICK);
                    break;
                case B_SCENE:
                    if (scene != v) { sceneFrom = scene; scene = v; sceneT = 0; saveSlot(); sound(Sfx.SCENE); }
                    else sound(Sfx.CLICK);
                    break;
                default:
                    if (picked == null || picked.dieT >= 0) { noSelT = 0; sound(Sfx.BUMP); return; }
                    switch (btype[b]) {
                        case B_BIG: if (picked.scale < 2.9f) { picked.scale = Math.min(3f, picked.scale * 1.2f); sound(Sfx.SIZE); } else sound(Sfx.BUMP); break;
                        case B_SMALL: if (picked.scale > 0.45f) { picked.scale = Math.max(0.4f, picked.scale / 1.2f); sound(Sfx.SIZE); } else sound(Sfx.BUMP); break;
                        case B_ROT: picked.rot += 30; sound(Sfx.ROT); break;
                        case B_FLIP: picked.flip = !picked.flip; sound(Sfx.FLIP); break;
                        default:
                            picked.dieT = 0;
                            burst(picked.x, picked.y, 10, Color.rgb(200, 200, 200));
                            picked = null;
                            sound(Sfx.DEL);
                    }
                    saveSlot();
            }
        }

        private void openSlot(int i) {
            slot = i;
            list = slots[i];
            scene = slotScene[i];
            sceneT = 1;
            picked = null; dragging = null;
            handCat = -1;
            bits.clear();
            state = EDIT;
            enterT = 0; trayT = 0;
            cx = SX + SW / 2; cy = SY + SH / 2; vx = vy = 0;
            prefs.edit().putInt("sel", i).apply();
            sound(Sfx.OPEN);
        }

        void onLeave() {
            hidden = true;
            if (dragging != null) { dragging = null; saveSlot(); }
            left = right = up = down = okHeld = false; stickX = stickY = 0;
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        boolean analog() { return state == EDIT; }

        void stick(float x, float y) {
            stickX = Math.abs(x) > 0.15f ? x : 0;
            stickY = Math.abs(y) > 0.15f ? y : 0;
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == EDIT) {
                if (dragging != null) { dragging = null; saveSlot(); }
                state = MENU; menuSel = 0; cardT = 0;
                left = right = up = down = okHeld = false; stickX = stickY = 0;
                sound(Sfx.CLICK);
                return false;
            }
            return true;   // 首页或菜单卡片上再按返回：退出
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        private int findButton(int type) { for (int i = 0; i < bn; i++) if (btype[i] == type) return i; return 0; }

        boolean keyDown(int k, int repeat) {
            if (state == EDIT) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: left = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: right = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP: up = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: down = true; return true;
                    case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_BUTTON_X:
                        if (repeat == 0) useButton(findButton(B_ROT));
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_Y:
                        if (repeat == 0) useButton(findButton(B_DEL));
                        return true;
                }
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    okHeld = true;
                    pressT = 0;
                    if (inScene()) {
                        float lx = cx - SX, ly = cy - SY;
                        if (handCat >= 0) stamp(lx, ly);
                        else {
                            St st = hitSticker(lx, ly);
                            if (st != null) {   // 选中，并且按住 OK 可以拖着走（拿到最上面）
                                picked = st; dragging = st;
                                dragDx = st.x - lx; dragDy = st.y - ly;
                                list.remove(st); list.add(st);
                                st.popT = 0.55f;
                                sound(Sfx.GRAB);
                            } else { picked = null; sound(Sfx.CLICK); }
                        }
                    } else {
                        int b = hitButton(cx, cy);
                        if (b >= 0) useButton(b); else sound(Sfx.BUMP);
                    }
                    return true;
                }
                return false;
            }
            if (repeat > 0 && !(k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT)) return true;
            if (state == GALLERY) {
                int r = sel / 4, c = sel % 4;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(3, c + 1); break;
                    case KeyEvent.KEYCODE_DPAD_UP: r = 0; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = 1; break;
                    default:
                        if (isOk(k)) { openSlot(sel); return true; }
                        return false;
                }
                int ns = r * 4 + c;
                if (ns != sel) { sel = ns; sound(Sfx.MOVE); }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: menuSel = (menuSel + 1) % 2; sound(Sfx.MOVE); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: menuSel = (menuSel + 1) % 2; sound(Sfx.MOVE); return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply();
                    if (music != null) { if (musicOn) music.resume(); else music.pause(); }
                    sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
            }
            if (isOk(k)) {
                if (menuSel == 0) state = EDIT;
                else { state = GALLERY; galleryT = 0; sel = slot; }
                sound(Sfx.CLICK);
                return true;
            }
            return false;
        }

        boolean keyUp(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: left = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: right = false; return true;
                case KeyEvent.KEYCODE_DPAD_UP: up = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: down = false; return true;
            }
            if (isOk(k)) {
                okHeld = false;
                if (dragging != null) { dragging.popT = 0.55f; dragging = null; saveSlot(); sound(Sfx.STAMP); }
                return true;
            }
            return false;
        }

        // ------------------------------------------------------------ 更新

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (musicOn && music != null) music.restart();
            kick();
        }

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
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            galleryT += dt; enterT = Math.min(1, enterT + dt / 0.45f); cardT = Math.min(1, cardT + dt / 0.38f);
            trayT += dt; pressT += dt; noSelT += dt; handT += dt;
            sceneT = Math.min(1, sceneT + dt / 0.6f);
            for (int i = 0; i < SLOTS; i++) thumbK[i] += ((state == GALLERY && i == sel ? 1.08f : 1f) - thumbK[i]) * Math.min(1, dt * 12);
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt;
                b.x += b.vx * dt; b.y += b.vy * dt;
                b.vx *= 1 - Math.min(1, dt * 3); b.vy = b.vy * (1 - Math.min(1, dt * 3)) + 200 * dt;
                b.rot += 200 * dt;
                if (b.life <= 0) { bits.remove(i); bitPool.add(b); }
            }
            if (state != EDIT) return;
            int hover = !inScene() ? hitButton(cx, cy) : -1;
            for (int i = 0; i < bn; i++) {
                boolean on = (btype[i] == B_TAB && bval[i] == cat) || (btype[i] == B_SCENE && bval[i] == scene)
                        || (btype[i] == B_STK && handCat == cat && bval[i] == handIdx) || (btype[i] == B_HAND && handCat < 0);
                float target = i == hover ? 1.2f : on ? 1.08f : 1f;
                bk[i] += (target - bk[i]) * Math.min(1, dt * 12);
            }
            for (int i = list.size() - 1; i >= 0; i--) {
                St st = list.get(i);
                float a = Math.min(1, dt * 10);
                st.shownScale += (st.scale - st.shownScale) * a;
                st.shownRot += (st.rot - st.shownRot) * a;
                st.shownFlip += ((st.flip ? -1 : 1) - st.shownFlip) * a;
                st.popT = Math.min(1, st.popT + dt / 0.45f);
                if (st.dieT >= 0) { st.dieT += dt / 0.3f; if (st.dieT >= 1) list.remove(i); }
            }
            // 小手：按住方向键越走越快，松开后滑一小段停下
            boolean moving = left || right || up || down;
            holdT = moving ? holdT + dt : 0;
            float sp = (baby ? 430 : 520) + Math.min(1, holdT / 0.9f) * (baby ? 330 : 560);
            float maxStick = baby ? 760 : 1050;
            float tx = ((right ? 1 : 0) - (left ? 1 : 0)) * sp + stickX * maxStick;
            float ty = ((down ? 1 : 0) - (up ? 1 : 0)) * sp + stickY * maxStick;
            vx += (tx - vx) * Math.min(1, dt * 8);
            vy += (ty - vy) * Math.min(1, dt * 8);
            cx = Math.max(20, Math.min(W - 20, cx + vx * dt));
            cy = Math.max(20, Math.min(H - 20, cy + vy * dt));
            if (dragging != null) {
                dragging.x = Math.max(0, Math.min(SW, cx - SX + dragDx));
                dragging.y = Math.max(0, Math.min(SH, cy - SY + dragDy));
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgH != h) {
                bgShader = new LinearGradient(0, 0, w, h, new int[]{Color.rgb(255, 248, 225), Color.rgb(232, 245, 233), Color.rgb(227, 242, 253)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bgShader);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            if (state == GALLERY) drawGallery(c);
            else {
                drawEdit(c);
                if (state == MENU) drawMenu(c, w, h);
            }
        }

        // ---------- 场景（场景本地坐标 0..SW × 0..SH，调用前已经平移缩放好）

        private void drawScene(Canvas c, int sc, boolean live) {
            float t = live ? time : 0;
            paint.setColor(Color.WHITE);
            paint.setShader(sky[sc]);
            c.drawRect(0, 0, SW, SH, paint);
            paint.setShader(null);
            switch (sc) {
                case 0: {   // 草地：太阳、白云、两座小山、草地和小花
                    c.save(); c.translate(1010, 120); c.rotate(t * 12);
                    paint.setColor(Color.argb(120, 255, 235, 59));
                    for (int i = 0; i < 10; i++) { c.rotate(36); rect.set(-8, -118, 8, -84); c.drawRoundRect(rect, 8, 8, paint); }
                    c.restore();
                    paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(1010, 120, 66, paint);
                    cloud(c, 220 + (t * 14) % 1400 - 200, 120, 1f);
                    cloud(c, 700 + (t * 9) % 1400 - 400, 200, 0.75f);
                    paint.setColor(Color.rgb(139, 195, 74)); c.drawCircle(250, 760, 380, paint);
                    paint.setColor(Color.rgb(124, 179, 66)); c.drawCircle(900, 800, 420, paint);
                    paint.setColor(Color.rgb(104, 159, 56)); c.drawRect(0, 560, SW, SH, paint);
                    for (int i = 0; i < 26; i++) {
                        float fx = (i * 157) % SW, fy = 590 + (i * 53) % 120;
                        paint.setColor(i % 3 == 0 ? Color.WHITE : i % 3 == 1 ? Color.rgb(255, 241, 118) : Color.rgb(244, 143, 177));
                        c.drawCircle(fx, fy, 7, paint);
                        paint.setColor(Color.rgb(255, 193, 7)); c.drawCircle(fx, fy, 3, paint);
                    }
                    break;
                }
                case 1: {   // 海底：光线、海草、沙地、泡泡
                    paint.setColor(Color.argb(30, 255, 255, 255));
                    for (int i = 0; i < 4; i++) {
                        path.rewind();
                        float x0 = 150 + i * 280 + (float) Math.sin(t * 0.4 + i) * 30;
                        path.moveTo(x0, 0); path.lineTo(x0 + 90, 0); path.lineTo(x0 + 260, SH); path.lineTo(x0 + 120, SH); path.close();
                        c.drawPath(path, paint);
                    }
                    paint.setColor(Color.rgb(255, 224, 178));
                    path.rewind(); path.moveTo(0, 620);
                    for (int x = 0; x <= SW; x += 118) path.quadTo(x + 59, 590, x + 118, 620);
                    path.lineTo(SW, SH); path.lineTo(0, SH); path.close();
                    c.drawPath(path, paint);
                    line.setStrokeWidth(18);
                    for (int i = 0; i < 7; i++) {
                        float x0 = 70 + i * 170;
                        line.setColor(i % 2 == 0 ? Color.rgb(67, 160, 71) : Color.rgb(102, 187, 106));
                        path.rewind(); path.moveTo(x0, 640);
                        float sw = (float) Math.sin(t * 1.5 + i) * 22;
                        path.quadTo(x0 - 30 + sw, 560, x0 + sw, 500); path.quadTo(x0 + 30 + sw * 1.4f, 450, x0 + sw * 1.6f, 410);
                        c.drawPath(path, line);
                    }
                    line.setStrokeWidth(4);
                    line.setColor(Color.argb(150, 255, 255, 255));
                    for (int i = 0; i < 12; i++) {
                        float bxp = (i * 97) % SW + (float) Math.sin(t * 2 + i) * 10;
                        float byp = SH - ((t * (40 + i * 6) + i * 140) % (SH + 40));
                        c.drawCircle(bxp, byp, 8 + i % 3 * 5, line);
                    }
                    break;
                }
                case 2: {   // 太空：闪烁的星星、带环的星球、月球地面
                    for (int i = 0; i < 60; i++) {
                        float sx = (i * 211) % SW, sy = (i * 97) % 560;
                        float tw = 0.5f + 0.5f * (float) Math.sin(t * 2 + i * 1.7);
                        paint.setColor(Color.argb((int) (120 + 135 * tw), 255, 255, 255));
                        c.drawCircle(sx, sy, 2 + i % 3, paint);
                    }
                    paint.setColor(Color.rgb(255, 138, 101)); c.drawCircle(930, 170, 80, paint);
                    paint.setColor(Color.rgb(255, 171, 145)); c.drawCircle(905, 145, 26, paint);
                    line.setColor(Color.rgb(255, 224, 130)); line.setStrokeWidth(10);
                    rect.set(810, 140, 1050, 200);
                    c.save(); c.rotate(-15, 930, 170); c.drawOval(rect, line); c.restore();
                    paint.setColor(Color.rgb(176, 190, 197)); c.drawCircle(SW / 2, SH + 900, 1100, paint);
                    paint.setColor(Color.rgb(144, 164, 174));
                    c.drawCircle(230, 660, 40, paint); c.drawCircle(720, 640, 26, paint); c.drawCircle(1000, 690, 50, paint);
                    break;
                }
                case 3: {   // 城市：楼房和窗户、马路
                    paint.setColor(Color.rgb(255, 245, 157)); c.drawCircle(160, 130, 56, paint);
                    cloud(c, 500 + (t * 10) % 1400 - 300, 110, 0.8f);
                    int[] hs = CITY_H, cols = CITY_COLORS;
                    for (int i = 0; i < 8; i++) {
                        float l = i * 148 + 4, top = 600 - hs[i];
                        paint.setColor(cols[i]);
                        rect.set(l, top, l + 140, 610); c.drawRoundRect(rect, 10, 10, paint);
                        for (int wy = 0; top + 30 + wy * 60 < 560; wy++)
                            for (int wx = 0; wx < 3; wx++) {
                                boolean lit = ((i * 7 + wx * 3 + wy * 5) % 4) != 0;
                                paint.setColor(lit ? Color.rgb(255, 249, 196) : Color.argb(90, 255, 255, 255));
                                rect.set(l + 18 + wx * 40, top + 30 + wy * 60, l + 44 + wx * 40, top + 64 + wy * 60);
                                c.drawRoundRect(rect, 4, 4, paint);
                            }
                    }
                    paint.setColor(Color.rgb(97, 97, 97)); c.drawRect(0, 610, SW, SH, paint);
                    paint.setColor(Color.rgb(255, 255, 255));
                    for (int x = 20; x < SW; x += 120) { rect.set(x, 658, x + 60, 670); c.drawRoundRect(rect, 6, 6, paint); }
                    break;
                }
                default: {   // 糖果乐园：棉花糖云、条纹小山、棒棒糖树
                    cloud(c, 240 + (float) Math.sin(t * 0.5) * 30, 120, 1f);
                    cloud(c, 860 + (float) Math.sin(t * 0.4 + 2) * 30, 170, 0.8f);
                    paint.setColor(Color.rgb(244, 143, 177)); c.drawCircle(300, 820, 360, paint);
                    paint.setColor(Color.rgb(206, 147, 216)); c.drawCircle(950, 860, 420, paint);
                    line.setStrokeWidth(22); line.setColor(Color.argb(110, 255, 255, 255));
                    for (int i = 0; i < 6; i++) { rect.set(300 - 300 + i * 30, 520 + i * 40, 300 + 300 - i * 30, 1120 - i * 40); c.drawArc(rect, 200, 140, false, line); }
                    paint.setColor(Color.rgb(255, 205, 210)); c.drawRect(0, 640, SW, SH, paint);
                    for (int i = 0; i < 4; i++) {
                        float lx = 140 + i * 300, ly = 430 + (i % 2) * 50;
                        paint.setColor(Color.WHITE); rect.set(lx - 7, ly, lx + 7, ly + 220); c.drawRoundRect(rect, 7, 7, paint);
                        int lc = i % 2 == 0 ? Color.rgb(255, 82, 82) : Color.rgb(124, 77, 255);
                        paint.setColor(lc); c.drawCircle(lx, ly, 62, paint);
                        line.setColor(Color.WHITE); line.setStrokeWidth(9);
                        c.save(); c.rotate(t * 30 * (i % 2 == 0 ? 1 : -1), lx, ly);
                        rect.set(lx - 40, ly - 40, lx + 40, ly + 40); c.drawArc(rect, 0, 270, false, line);
                        rect.set(lx - 20, ly - 20, lx + 20, ly + 20); c.drawArc(rect, 90, 270, false, line);
                        c.restore();
                    }
                }
            }
        }

        private void cloud(Canvas c, float x, float y, float k) {
            paint.setColor(Color.argb(235, 255, 255, 255));
            c.drawCircle(x, y, 44 * k, paint);
            c.drawCircle(x + 50 * k, y - 18 * k, 56 * k, paint);
            c.drawCircle(x + 104 * k, y, 42 * k, paint);
            rect.set(x - 10 * k, y, x + 120 * k, y + 40 * k);
            c.drawRoundRect(rect, 20 * k, 20 * k, paint);
        }

        private void drawSticker(Canvas c, St st, boolean live) {
            float t = live ? time : 0, x = st.x, y = st.y, rot = st.shownRot, ksx = 1, ksy = 1;
            float ph = st.phase;
            if (live) {   // 小小的待机动画，每类不一样
                switch (st.cat) {
                    case 0: y -= Math.abs((float) Math.sin(t * 3 + ph)) * 9; break;
                    case 1: rot += (float) Math.sin(t * 2 + ph) * 6; break;
                    case 2: x += (float) Math.sin(t * 2 + ph) * 6; rot += (float) Math.sin(t * 6 + ph) * 1.5f; break;
                    case 3: { float q = (float) Math.sin(t * 3 + ph) * 0.04f; ksx = 1 + q; ksy = 1 - q; break; }
                    case 4: y += (float) Math.sin(t * 1.5 + ph) * 8; break;
                    default: { float q = (float) Math.sin(t * 2.5 + ph) * 0.05f; ksx = ksy = 1 + q; }
                }
            }
            float pop = st.popT >= 1 ? 1 : 0.3f + 0.7f * easeOutBack(st.popT);
            if (st.dieT >= 0) pop *= 1 - easeInCubic(Math.min(1, st.dieT));
            float k = SZ * st.shownScale / 128f * pop;
            c.save();
            c.translate(x, y);
            c.rotate(rot);
            c.scale(k * ksx * st.shownFlip, k * ksy);
            c.drawBitmap(emojiBmp(st.cat, st.idx), -64, -64, bmpPaint);
            c.restore();
        }

        private void drawGallery(Canvas c) {
            float head = easeOutCubic(Math.min(1, galleryT / 0.5f));
            c.save();
            c.translate(X(118), Y(92 - 30 * (1 - head)));
            c.rotate((float) Math.sin(time * 2) * 8);
            c.scale(0.55f * s, 0.55f * s);
            c.drawBitmap(emojiBmp(0, 0), -64, -64, bmpPaint);
            c.restore();
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(64 * s);
            text.setColor(Color.argb((int) (255 * head), 230, 81, 0));
            c.drawText("贴纸画", X(170), Y(115 - 30 * (1 - head)), text);
            text.setTextAlign(Paint.Align.CENTER);
            float tw = 330, th = tw * SH / SW;
            for (int i = 0; i < SLOTS; i++) {
                float a = Math.max(0, Math.min(1, (galleryT - 0.06f * i) / 0.5f));
                if (a <= 0) continue;
                float e = easeOutBack(a);
                float l = 95 + (i % 4) * (tw + 40), t = 200 + (i / 4) * (th + 100) + (1 - e) * 100;
                boolean selected = i == sel;
                c.save();
                c.scale(thumbK[i], thumbK[i], X(l + tw / 2), Y(t + th / 2));
                if (selected) {
                    paint.setColor(Color.argb((int) (140 + 60 * Math.sin(time * 3)), 255, 143, 0));
                    rect.set(X(l - 12), Y(t - 12), X(l + tw + 12), Y(t + th + 12));
                    c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                }
                paint.setColor(Color.argb(50, 0, 0, 0));
                rect.set(X(l + 6), Y(t + 10), X(l + tw + 6), Y(t + th + 10));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                rect.set(X(l), Y(t), X(l + tw), Y(t + th));
                if (!used[i]) {
                    paint.setColor(Color.argb(200, 255, 255, 255));
                    c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                    paint.setColor(Color.argb(selected ? 220 : 120, 255, 143, 0));
                    float kk = selected ? 1 + 0.06f * (float) Math.sin(time * 4) : 1;
                    rect.set(X(l + tw / 2 - 9 * kk), Y(t + th / 2 - 46 * kk), X(l + tw / 2 + 9 * kk), Y(t + th / 2 + 46 * kk));
                    c.drawRoundRect(rect, 9 * s, 9 * s, paint);
                    rect.set(X(l + tw / 2 - 46 * kk), Y(t + th / 2 - 9 * kk), X(l + tw / 2 + 46 * kk), Y(t + th / 2 + 9 * kk));
                    c.drawRoundRect(rect, 9 * s, 9 * s, paint);
                } else {
                    c.save();
                    c.clipRect(rect);
                    c.translate(X(l), Y(t));
                    c.scale(s * tw / SW, s * tw / SW);
                    drawScene(c, slotScene[i], selected);
                    for (St st : slots[i]) drawSticker(c, st, selected);
                    c.restore();
                }
                c.restore();
            }
            text.setTextSize(30 * s);
            text.setColor(Color.argb((int) (190 * head), 230, 81, 0));
            c.drawText("◀ ▶ ▲ ▼ 选画框 · OK 开始贴", X(W / 2), Y(860), text);
        }

        private void drawEdit(Canvas c) {
            float e = easeOutBack(enterT);
            float k = 0.88f + 0.12f * e;
            c.save();
            c.scale(k, k, X(SX + SW / 2), Y(SY + SH / 2));
            paint.setColor(Color.argb(45, 0, 0, 0));
            rect.set(X(SX + 8), Y(SY + 12), X(SX + SW + 8), Y(SY + SH + 12));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            rect.set(X(SX), Y(SY), X(SX + SW), Y(SY + SH));
            c.save();
            c.clipRect(rect);
            c.translate(X(SX), Y(SY));
            c.scale(s, s);
            if (sceneT < 1) {   // 换场景：新场景从中间圆形展开
                drawScene(c, sceneFrom, true);
                path.rewind();
                path.addCircle(SW / 2, SH / 2, 700 * easeInOutCubic(sceneT), Path.Direction.CW);
                c.save();
                c.clipPath(path);
                drawScene(c, scene, true);
                c.restore();
            } else drawScene(c, scene, true);
            for (St st : list) drawSticker(c, st, true);
            if (picked != null && picked.dieT < 0) {   // 选中的贴纸：一圈转动的虚线
                float r = SZ * picked.shownScale * 0.62f + 8 * (float) Math.sin(time * 4);
                dash.setColor(Color.WHITE);
                dash.setStrokeWidth(9);
                c.save(); c.rotate(time * 40, picked.x, picked.y);
                c.drawCircle(picked.x, picked.y, r, dash);
                dash.setColor(Color.rgb(255, 143, 0));
                dash.setStrokeWidth(5);
                c.drawCircle(picked.x, picked.y, r, dash);
                c.restore();
            }
            for (Bit b : bits) {
                float a = b.life / b.max;
                paint.setColor((b.color & 0x00FFFFFF) | ((int) (255 * a) << 24));
                c.save(); c.translate(b.x, b.y); c.rotate(b.rot); c.scale(10 * (0.5f + a), 10 * (0.5f + a)); c.drawPath(star, paint); c.restore();
            }
            c.restore();
            c.restore();

            // 下面一排按钮（从下面升上来）和右边的贴纸盒（从右边滑进来）
            float up = (1 - easeOutCubic(enterT)) * 200;
            c.save();
            c.translate(0, up * s);
            paint.setColor(Color.argb(210, 255, 255, 255));
            rect.set(X(SX), Y(784), X(SX + SW), Y(872));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            for (int i = 0; i < bn; i++) if (btype[i] >= B_HAND) drawButton(c, i);
            c.restore();
            float slide = (1 - easeOutCubic(enterT)) * 420;
            c.save();
            c.translate(slide * s, 0);
            paint.setColor(Color.argb(210, 255, 255, 255));
            rect.set(X(1245), Y(40), X(1580), Y(872));
            c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            paint.setColor(withAlpha(CAT_COLORS[cat], 70));
            rect.set(X(1262), Y(252), X(1563), Y(856));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            for (int i = 0; i < bn; i++) if (btype[i] <= B_STK) drawButton(c, i);
            c.restore();
            if (baby) {
                String bs = "👶 宝宝模式";
                text.setTextSize(26 * s);
                float pw = text.measureText(bs) + 36 * s;
                paint.setColor(Color.argb(110, 0, 0, 0));
                rect.set(X(SX + 18), Y(SY + 16), X(SX + 18) + pw, Y(SY + 60));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                text.setTextAlign(Paint.Align.LEFT);
                text.setColor(Color.rgb(255, 205, 210));
                c.drawText(bs, X(SX + 18) + 18 * s, Y(SY + 47), text);
                text.setTextAlign(Paint.Align.CENTER);
            }
            if (state == EDIT) drawCursor(c);
        }

        private static int withAlpha(int col, int a) { return (col & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

        private void drawButton(Canvas c, int i) {
            float x = bx[i], y = by[i], r = br[i], k = bk[i];
            int type = btype[i], v = bval[i];
            int orange = Color.rgb(255, 143, 0), brown = Color.rgb(121, 85, 72);
            boolean tool = type >= B_BIG;
            boolean dim = tool && (picked == null || picked.dieT >= 0);
            float shake = tool && noSelT < 0.4f ? (float) Math.sin(noSelT * 50) * 6 * (1 - noSelT / 0.4f) : 0;
            c.save();
            c.translate(X(x + shake), Y(y));
            float kk = k;
            if (type == B_STK && trayT < 0.6f) {   // 换贴纸盒：一个一个弹出来
                float a = Math.max(0, Math.min(1, (trayT - v * 0.035f) / 0.3f));
                kk *= easeOutBack(a);
            }
            c.scale(kk * s, kk * s);
            switch (type) {
                case B_TAB: {
                    boolean on = v == cat;
                    paint.setColor(on ? CAT_COLORS[v] : withAlpha(CAT_COLORS[v], 70));
                    c.drawCircle(0, 0, r, paint);
                    if (on) { line.setColor(Color.WHITE); line.setStrokeWidth(5); c.drawCircle(0, 0, r - 3, line); }
                    float ek = r * 1.3f / 128f;
                    c.scale(ek, ek);
                    c.drawBitmap(emojiBmp(v, 0), -64, -64, bmpPaint);
                    break;
                }
                case B_STK: {
                    boolean on = handCat == cat && handIdx == v;
                    paint.setColor(on ? Color.WHITE : Color.argb(150, 255, 255, 255));
                    c.drawCircle(0, 0, r, paint);
                    if (on) { line.setColor(orange); line.setStrokeWidth(6); c.drawCircle(0, 0, r, line); }
                    float ek = r * 1.55f / 128f;
                    c.scale(ek, ek);
                    c.drawBitmap(emojiBmp(cat, v), -64, -64, bmpPaint);
                    break;
                }
                case B_HAND: {
                    boolean on = handCat < 0;
                    paint.setColor(on ? orange : withAlpha(orange, 50));
                    c.drawCircle(0, 0, r, paint);
                    drawHand(c, r * 0.7f, on ? Color.WHITE : brown);
                    break;
                }
                case B_SCENE: {
                    boolean on = v == scene;
                    if (on) { paint.setColor(orange); rect.set(-r - 7, -r * 0.75f - 7, r + 7, r * 0.75f + 7); c.drawRoundRect(rect, 14, 14, paint); }
                    rect.set(-r, -r * 0.75f, r, r * 0.75f);
                    c.save();
                    c.clipRect(rect);
                    c.translate(-r, -r * 0.75f);
                    c.scale(2 * r / SW, 2 * r / SW);
                    drawScene(c, v, false);
                    c.restore();
                    break;
                }
                default: {
                    paint.setColor(dim ? Color.argb(30, 121, 85, 72) : withAlpha(orange, 60));
                    c.drawCircle(0, 0, r, paint);
                    int fg = dim ? Color.argb(90, 121, 85, 72) : brown;
                    line.setColor(fg); line.setStrokeWidth(7);
                    paint.setColor(fg);
                    if (type == B_BIG || type == B_SMALL) {   // 放大镜里一个 + / -
                        float rr = r * 0.42f;
                        c.drawCircle(-4, -4, rr, line);
                        c.drawLine(rr * 0.7f - 4, rr * 0.7f - 4, r * 0.62f, r * 0.62f, line);
                        line.setStrokeWidth(5);
                        c.drawLine(-4 - rr * 0.5f, -4, -4 + rr * 0.5f, -4, line);
                        if (type == B_BIG) c.drawLine(-4, -4 - rr * 0.5f, -4, -4 + rr * 0.5f, line);
                    } else if (type == B_ROT) {
                        rect.set(-r * 0.45f, -r * 0.45f, r * 0.45f, r * 0.45f);
                        c.drawArc(rect, -60, 290, false, line);
                        path.rewind();
                        path.moveTo(r * 0.12f, -r * 0.6f); path.lineTo(r * 0.38f, -r * 0.38f); path.lineTo(r * 0.08f, -r * 0.22f);
                        c.drawPath(path, line);
                    } else if (type == B_FLIP) {
                        line.setStrokeWidth(4);
                        c.drawLine(0, -r * 0.55f, 0, r * 0.55f, line);
                        path.rewind();
                        path.moveTo(-6, -r * 0.4f); path.lineTo(-r * 0.6f, r * 0.35f); path.lineTo(-6, r * 0.35f); path.close();
                        c.drawPath(path, paint);
                        path.rewind();
                        path.moveTo(6, -r * 0.4f); path.lineTo(r * 0.6f, r * 0.35f); path.lineTo(6, r * 0.35f); path.close();
                        c.drawPath(path, line);
                    } else {   // 垃圾桶
                        rect.set(-r * 0.36f, -r * 0.25f, r * 0.36f, r * 0.5f); c.drawRoundRect(rect, 5, 5, paint);
                        rect.set(-r * 0.46f, -r * 0.42f, r * 0.46f, -r * 0.31f); c.drawRoundRect(rect, 3, 3, paint);
                        rect.set(-r * 0.14f, -r * 0.52f, r * 0.14f, -r * 0.38f); c.drawRoundRect(rect, 3, 3, paint);
                    }
                }
            }
            c.restore();
        }

        /** 简单的小手（手掌 + 四个手指 + 大拇指）。 */
        private void drawHand(Canvas c, float r, int col) {
            paint.setColor(col);
            rect.set(-r * 0.55f, -r * 0.1f, r * 0.55f, r * 0.85f); c.drawRoundRect(rect, r * 0.35f, r * 0.35f, paint);
            for (int i = 0; i < 4; i++) {
                float fx = -r * 0.48f + i * r * 0.32f;
                rect.set(fx, -r * (i == 1 || i == 2 ? 0.95f : 0.78f), fx + r * 0.26f, r * 0.1f);
                c.drawRoundRect(rect, r * 0.13f, r * 0.13f, paint);
            }
            c.save(); c.rotate(-35, -r * 0.5f, r * 0.35f);
            rect.set(-r * 0.95f, r * 0.2f, -r * 0.4f, r * 0.46f); c.drawRoundRect(rect, r * 0.13f, r * 0.13f, paint);
            c.restore();
        }

        private void drawCursor(Canvas c) {
            float x = X(cx), y = Y(cy);
            float pk = 1;
            if (pressT < 0.3f) { float p = pressT / 0.3f; pk = 1 - (float) Math.sin(p * Math.PI) * 0.22f * (1 - p); }
            if (handCat >= 0) {   // 拿着贴纸：贴纸半透明地跟着走，换贴纸时弹一下
                float hk = handT < 0.4f ? 0.5f + 0.5f * easeOutBack(handT / 0.4f) : 1;
                float sc = (baby ? 1.35f : 1.1f) * SZ / 128f * s * pk * hk;
                c.save();
                c.translate(x, y + (float) Math.sin(time * 4) * 4 * s);
                c.scale(sc, sc);
                bmpPaint.setAlpha(inScene() ? 200 : 150);
                c.drawBitmap(emojiBmp(handCat, handIdx), -64, -64, bmpPaint);
                bmpPaint.setAlpha(255);
                c.restore();
                line.setStrokeWidth(4 * s);
                line.setColor(Color.argb(200, 255, 255, 255));
                c.drawCircle(x, y, 10 * s, line);
                line.setStrokeWidth(2 * s);
                line.setColor(Color.argb(200, 90, 60, 50));
                c.drawCircle(x, y, 10 * s, line);
            } else {   // 空手：小手指针
                c.save();
                c.translate(x, y);
                c.scale(s * pk, s * pk);
                c.rotate(-15);
                paint.setColor(Color.argb(60, 0, 0, 0));
                c.save(); c.translate(4, 6); drawHand(c, 26, Color.argb(60, 0, 0, 0)); c.restore();
                drawHand(c, 26, Color.WHITE);
                line.setColor(Color.rgb(121, 85, 72)); line.setStrokeWidth(3);
                c.drawCircle(0, 0, 32, line);
                c.restore();
            }
        }

        private void drawMenu(Canvas c, int w, int h) {
            float t = cardT, e = easeOutBack(t);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float cw = w * 0.46f, ch = h * 0.48f, mx = w / 2f, my = h * 0.5f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, mx, my);
            paint.setColor(Color.argb(245, 255, 255, 255));
            rect.set(mx - cw / 2, my - ch / 2, mx + cw / 2, my + ch / 2);
            c.drawRoundRect(rect, h * 0.04f, h * 0.04f, paint);
            float y = my - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(h * 0.075f);
            text.setColor(Color.rgb(230, 81, 0));
            c.drawText("休息一下", mx, y + ch * 0.22f, text);
            String[] items = {"⭐ 继续贴", "🖼 画册"};
            float iw = cw * 0.36f, ih = ch * 0.17f;
            for (int i = 0; i < 2; i++) {
                float ix = mx + (i - 0.5f) * iw * 1.15f;
                boolean on = i == menuSel;
                float kk = on ? 1 + 0.04f * (float) Math.sin(time * 5) : 1;
                c.save();
                c.scale(kk, kk, ix, y + ch * 0.38f + ih / 2);
                paint.setColor(on ? Color.rgb(255, 143, 0) : Color.argb(50, 255, 143, 0));
                rect.set(ix - iw / 2, y + ch * 0.38f, ix + iw / 2, y + ch * 0.38f + ih);
                c.drawRoundRect(rect, ih / 2, ih / 2, paint);
                text.setTextSize(ih * 0.4f);
                text.setColor(on ? Color.WHITE : Color.rgb(230, 81, 0));
                c.drawText(items[i], ix, y + ch * 0.38f + ih * 0.64f, text);
                c.restore();
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(190, 230, 81, 0));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), mx, y + ch * 0.72f, text);
            c.drawText("◀ ▶ 选择 · OK 确定 · 再按 返回 退出", mx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
