package com.jack.tvcolor;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.Rect;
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
 * 涂色本：先选一张画，再用方向键移动蜡笔，OK 把蜡笔尖下面那一块涂上颜色。
 * 右边是调色板（12 种颜色 + 橡皮 + 撤销），把蜡笔移过去按 OK 就能换。菜单键 / 手柄 X 换下一个颜色，手柄 Y 撤销。
 * 涂过的颜色自动保存。返回键打开菜单（继续 / 清空重画 / 换一张）。
 */
public class ColorActivity extends Activity {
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
            if (game.analog()) {   // 涂色时：摇杆和十字键直接控制蜡笔速度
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

    /** 一张画：线稿、分区结果、每个区域的颜色。 */
    static final class Pic {
        final int index;
        volatile boolean ready;
        Picture lines;              // 线稿（抗锯齿，640×480 坐标）
        int[] label;                // 每个像素属于哪个区域，-1 = 线
        int regions;
        int[] start, pix;           // 区域 r 的像素：pix[start[r] .. start[r+1])
        int[] colors;               // 每个区域的颜色序号，-1 = 没涂
        int[] pixels;               // 上色层
        Bitmap bmp;
        boolean done;
        Pic(int index) { this.index = index; }
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int MW = 480, MH = 360;                 // 分区用的位图大小
        private static final float PX = 64, PY = 58, PW = 1060, PH = 795;   // 画纸位置
        private static final int GALLERY = 0, PAINT = 1, MENU = 2;
        private static final int ERASER = 12, UNDO_BTN = 13;
        private static final int[] PALETTE = {
                Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 235, 59), Color.rgb(156, 204, 101),
                Color.rgb(67, 160, 71), Color.rgb(79, 195, 247), Color.rgb(30, 136, 229), Color.rgb(171, 71, 188),
                Color.rgb(240, 98, 146), Color.rgb(141, 110, 99), Color.rgb(255, 204, 170), Color.rgb(144, 164, 174)};
        private static final int LINE = Color.rgb(55, 48, 52);

        static final class Bit { float x, y, vx, vy, rot, vr, life; int color; }

        private final Pic[] pics = new Pic[Pics.COUNT];
        private final ArrayList<int[]> undo = new ArrayList<>();
        private final ArrayList<Bit> confetti = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final Rect dst = new Rect();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = GALLERY, sel, menuSel, pi, color;
        private float time, galleryT, enterT, cardT, celebrateT = 9, pressT = 9;
        private final float[] thumbK = new float[Pics.COUNT];
        private final float[] swatchK = new float[14];
        // 蜡笔
        private float cx = PX + PW / 2, cy = PY + PH / 2, vx, vy, stickX, stickY;
        private boolean left, right, up, down;
        // 涂色动画
        private int fillRegion = -1, fillDone, fillN;
        private int[] fillOrder;
        private int fillArgb;
        private float fillT, fillDur, ringX, ringY, ringT = 9;
        private int ringColor;
        private boolean bmpDirty;
        private Shader bg;
        private int bgH = -1;
        // 共享界面库 + 吉祥物小画家
        private final Ui ui = new Ui();
        private final Toon kid = new Toon();
        private final Critter cat = Critter.cat();
        private final float[] menuFocus = {1, 0, 0};
        private final android.graphics.Path tip = new android.graphics.Path();

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("color", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            sel = Math.min(Pics.COUNT - 1, prefs.getInt("sel", 0));
            color = prefs.getInt("color", 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < Pics.COUNT; i++) { pics[i] = new Pic(i); thumbK[i] = 1; }
            for (int i = 0; i < 14; i++) swatchK[i] = 1;
            setFocusable(true);
            kid.hairStyle = Toon.HAIR_BOB; kid.hair = 0xFF6D4C41; kid.shirt = 0xFFAB47BC; kid.pants = 0xFF5C6BC0;
            kid.shoes = 0xFFFF8A65; kid.skirt = true; kid.hat = Toon.HAT_BEANIE; kid.hatColor = 0xFFFFB300;
            kid.rebuild();
            kid.hand = new Toon.Hand() {   // 手里的蜡笔，颜色跟着当前颜色变
                @Override public void draw(Canvas c, Paint p) {
                    int col = color == ERASER ? Color.rgb(248, 187, 208) : PALETTE[color];
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Toon.OUTLINE);
                    c.drawRoundRect(-8, -11, 44, 11, 6, 6, p);
                    c.drawCircle(50, 0, 10, p);
                    p.setColor(col);
                    c.drawRoundRect(-4, -7, 40, 7, 4, 4, p);
                    c.drawCircle(48, 0, 6.5f, p);
                    p.setColor(Color.WHITE);
                    c.drawRect(8, -7, 26, 7, p);
                    p.setColor(Color.argb(110, 255, 255, 255));
                    c.drawRect(-2, -5, 40, -2, p);
                }
            };
            // 线稿分区比较费时间，放到后台线程，画廊先显示，算好一张亮一张
            new Thread(new Runnable() {
                @Override public void run() {
                    for (Pic p : pics) { build(p); postInvalidate(); }
                }
            }, "color-build").start();
        }

        // ------------------------------------------------------------ 分区

        private void build(Pic p) {
            // 1. 抗锯齿线稿，用来显示
            Picture pic = new Picture();
            Canvas pc = pic.beginRecording(640, 480);
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setStyle(Paint.Style.STROKE); s.setStrokeWidth(6); s.setColor(LINE);
            s.setStrokeCap(Paint.Cap.ROUND); s.setStrokeJoin(Paint.Join.ROUND);
            Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
            f.setColor(LINE);
            Pics.draw(p.index, pc, s, f);
            pic.endRecording();
            p.lines = pic;

            // 2. 不抗锯齿地画到小位图上，找出所有被线围起来的区域
            Bitmap b = Bitmap.createBitmap(MW, MH, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.scale(MW / 640f, MH / 480f);
            Paint s2 = new Paint();
            s2.setStyle(Paint.Style.STROKE); s2.setStrokeWidth(6); s2.setColor(Color.BLACK);
            s2.setStrokeCap(Paint.Cap.ROUND); s2.setStrokeJoin(Paint.Join.ROUND);
            Paint f2 = new Paint();
            f2.setColor(Color.BLACK);
            Pics.draw(p.index, c, s2, f2);
            int n = MW * MH;
            int[] px = new int[n];
            b.getPixels(px, 0, MW, 0, 0, MW, MH);
            b.recycle();
            int[] lab = new int[n];
            for (int i = 0; i < n; i++) lab[i] = (px[i] >>> 24) > 100 ? -1 : -2;
            int[] queue = new int[n];
            int[] sizes = new int[256];
            int count = 0;
            for (int i = 0; i < n; i++) {
                if (lab[i] != -2) continue;
                if (count == sizes.length) sizes = java.util.Arrays.copyOf(sizes, count * 2);
                int head = 0, tail = 0;
                queue[tail++] = i; lab[i] = count;
                while (head < tail) {
                    int q = queue[head++], x = q % MW, y = q / MW;
                    if (x > 0 && lab[q - 1] == -2) { lab[q - 1] = count; queue[tail++] = q - 1; }
                    if (x < MW - 1 && lab[q + 1] == -2) { lab[q + 1] = count; queue[tail++] = q + 1; }
                    if (y > 0 && lab[q - MW] == -2) { lab[q - MW] = count; queue[tail++] = q - MW; }
                    if (y < MH - 1 && lab[q + MW] == -2) { lab[q + MW] = count; queue[tail++] = q + MW; }
                }
                sizes[count++] = tail;
            }
            // 太小的碎块（线交叉处的缝）不算区域
            int[] remap = new int[count];
            int regions = 0;
            for (int r = 0; r < count; r++) remap[r] = sizes[r] >= 30 ? regions++ : -1;
            int[] start = new int[regions + 1];
            for (int i = 0; i < n; i++) {
                if (lab[i] >= 0) lab[i] = remap[lab[i]];
                if (lab[i] >= 0) start[lab[i] + 1]++;
            }
            for (int r = 0; r < regions; r++) start[r + 1] += start[r];
            int[] fillPos = java.util.Arrays.copyOf(start, regions);
            int[] pix = new int[start[regions]];
            for (int i = 0; i < n; i++) if (lab[i] >= 0) pix[fillPos[lab[i]]++] = i;

            int[] colors = new int[regions];
            java.util.Arrays.fill(colors, -1);
            String saved = prefs.getString("c" + p.index, null);
            if (saved != null && prefs.getInt("n" + p.index, -1) == regions) {
                String[] parts = saved.split(",");
                for (int r = 0; r < regions && r < parts.length; r++) {
                    try { colors[r] = Integer.parseInt(parts[r]); } catch (NumberFormatException ignored) { }
                    if (colors[r] < -1 || colors[r] >= PALETTE.length) colors[r] = -1;
                }
            }
            int[] pixels = new int[n];
            for (int i = 0; i < n; i++) pixels[i] = lab[i] >= 0 && colors[lab[i]] >= 0 ? PALETTE[colors[lab[i]]] : Color.WHITE;
            Bitmap bmp = Bitmap.createBitmap(MW, MH, Bitmap.Config.ARGB_8888);
            bmp.setPixels(pixels, 0, MW, 0, 0, MW, MH);
            p.label = lab; p.regions = regions; p.start = start; p.pix = pix; p.colors = colors; p.pixels = pixels; p.bmp = bmp;
            p.done = prefs.getBoolean("d" + p.index, false);
            p.ready = true;
        }

        private void save(Pic p) {
            StringBuilder sb = new StringBuilder();
            for (int r = 0; r < p.regions; r++) { if (r > 0) sb.append(','); sb.append(p.colors[r]); }
            prefs.edit().putString("c" + p.index, sb.toString()).putInt("n" + p.index, p.regions).apply();
        }

        // ------------------------------------------------------------ 涂色

        private void fillAt(float wx, float wy) {
            Pic p = pics[pi];
            if (!p.ready) return;
            finishFill();
            int mx = (int) ((wx - PX) / PW * MW), my = (int) ((wy - PY) / PH * MH);
            mx = Math.max(0, Math.min(MW - 1, mx)); my = Math.max(0, Math.min(MH - 1, my));
            int region = p.label[my * MW + mx];
            if (region < 0) {   // 正好点在线上：找最近的区域
                int bestD = Integer.MAX_VALUE;
                for (int dy = -6; dy <= 6; dy++)
                    for (int dx = -6; dx <= 6; dx++) {
                        int x = mx + dx, y = my + dy;
                        if (x < 0 || y < 0 || x >= MW || y >= MH) continue;
                        int r = p.label[y * MW + x], d = dx * dx + dy * dy;
                        if (r >= 0 && d < bestD) { bestD = d; region = r; }
                    }
            }
            if (region < 0) { sound(Sfx.BUMP); return; }
            int newColor = color == ERASER ? -1 : color;
            ringX = wx; ringY = wy; ringT = 0;
            ringColor = newColor < 0 ? Color.rgb(200, 200, 200) : PALETTE[newColor];
            if (p.colors[region] == newColor) { sound(Sfx.BUMP); return; }
            undo.add(new int[]{region, p.colors[region]});
            if (undo.size() > 200) undo.remove(0);
            p.colors[region] = newColor;
            // 按到点击处的距离排序，颜色像水一样从蜡笔尖往外漫开
            int a = p.start[region], b = p.start[region + 1], n = b - a;
            int maxD = 0;
            int[] dist = new int[n];
            for (int k = 0; k < n; k++) {
                int q = p.pix[a + k], ddx = q % MW - mx, ddy = q / MW - my;
                dist[k] = (int) Math.sqrt(ddx * ddx + ddy * ddy);
                if (dist[k] > maxD) maxD = dist[k];
            }
            int[] cnt = new int[maxD + 2];
            for (int k = 0; k < n; k++) cnt[dist[k] + 1]++;
            for (int d = 0; d <= maxD; d++) cnt[d + 1] += cnt[d];
            int[] order = new int[n];
            for (int k = 0; k < n; k++) order[cnt[dist[k]]++] = p.pix[a + k];
            fillOrder = order; fillN = n; fillDone = 0; fillT = 0;
            fillDur = 0.22f + Math.min(0.55f, n / 60000f);
            fillArgb = newColor < 0 ? Color.WHITE : PALETTE[newColor];
            fillRegion = region;
            sound(color == ERASER ? Sfx.UNDO : Sfx.FILL0 + color % 3);
        }

        private void stepFill(float dt) {
            if (fillRegion < 0) return;
            fillT += dt;
            int target = fillT >= fillDur ? fillN : (int) (fillN * easeOutCubic(fillT / fillDur));
            int[] px = pics[pi].pixels;
            for (int k = fillDone; k < target; k++) px[fillOrder[k]] = fillArgb;
            fillDone = target;
            bmpDirty = true;
            if (fillDone >= fillN) endFill();
        }

        private void finishFill() {
            if (fillRegion < 0) return;
            int[] px = pics[pi].pixels;
            for (int k = fillDone; k < fillN; k++) px[fillOrder[k]] = fillArgb;
            fillDone = fillN;
            bmpDirty = true;
            endFill();
        }

        private void endFill() {
            fillRegion = -1;
            fillOrder = null;
            Pic p = pics[pi];
            save(p);
            boolean all = true;
            for (int r = 0; r < p.regions; r++) if (p.colors[r] < 0) { all = false; break; }
            if (all && celebrateT > 3) {
                celebrateT = 0;
                p.done = true;
                prefs.edit().putBoolean("d" + p.index, true).apply();
                ui.fx.burst(PX + PW / 2, H * 0.45f, 0xFFFFCA28, 16);
                ui.fx.burst(PX + PW / 2, H * 0.45f, 0, 20, Ui.Fx.CONFETTI);
                kid.jump(1);
                for (int i = 0; i < 90; i++) {
                    Bit bt = new Bit();
                    bt.x = random.nextFloat() * W; bt.y = -20 - random.nextFloat() * 300;
                    bt.vx = (random.nextFloat() - 0.5f) * 160; bt.vy = 150 + random.nextFloat() * 250;
                    bt.rot = random.nextFloat() * 360; bt.vr = (random.nextFloat() - 0.5f) * 600;
                    bt.life = 3.5f; bt.color = PALETTE[random.nextInt(PALETTE.length)];
                    confetti.add(bt);
                }
                sound(Sfx.WIN);
            }
        }

        private void undoLast() {
            Pic p = pics[pi];
            if (!p.ready || undo.isEmpty()) { sound(Sfx.BUMP); return; }
            finishFill();
            int[] u = undo.remove(undo.size() - 1);
            int r = u[0];
            p.colors[r] = u[1];
            int argb = u[1] < 0 ? Color.WHITE : PALETTE[u[1]];
            for (int k = p.start[r]; k < p.start[r + 1]; k++) p.pixels[p.pix[k]] = argb;
            bmpDirty = true;
            save(p);
            sound(Sfx.UNDO);
        }

        private void clearAll() {
            Pic p = pics[pi];
            if (!p.ready) return;
            finishFill();
            java.util.Arrays.fill(p.colors, -1);
            java.util.Arrays.fill(p.pixels, Color.WHITE);
            bmpDirty = true;
            undo.clear();
            save(p);
            sound(Sfx.CLEAR);
        }

        // ------------------------------------------------------------ 调色板位置

        private float swatchX(int i) { return i < 12 ? 1265 + (i % 3) * 105 : (i == ERASER ? 1270 : 1460); }
        private float swatchY(int i) { return i < 12 ? 215 + (i / 3) * 105 : 650; }

        private int hitTool(float x, float y) {
            for (int i = 0; i < 12; i++) {
                float dx = x - swatchX(i), dy = y - swatchY(i);
                if (dx * dx + dy * dy < 52 * 52) return i;
            }
            if (Math.abs(x - swatchX(ERASER)) < 85 && Math.abs(y - swatchY(ERASER)) < 46) return ERASER;
            if (Math.abs(x - swatchX(UNDO_BTN)) < 85 && Math.abs(y - swatchY(UNDO_BTN)) < 46) return UNDO_BTN;
            return -1;
        }

        // ------------------------------------------------------------ 流程

        private void openPic(int i) {
            pi = i;
            undo.clear();
            confetti.clear();
            celebrateT = 9;
            state = PAINT;
            enterT = 0;
            cx = PX + PW / 2; cy = PY + PH / 2; vx = vy = 0;
            prefs.edit().putInt("sel", i).apply();
            sound(Sfx.OPEN);
        }

        void onLeave() {
            hidden = true;
            finishFill();
            left = right = up = down = false; stickX = stickY = 0;
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        boolean analog() { return state == PAINT; }

        void stick(float x, float y) {
            stickX = Math.abs(x) > 0.15f ? x : 0;
            stickY = Math.abs(y) > 0.15f ? y : 0;
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PAINT) { state = MENU; menuSel = 0; menuFocus[0] = 1; menuFocus[1] = menuFocus[2] = 0; cardT = 0; kid.land(1); finishFill(); left = right = up = down = false; sound(Sfx.CLICK); return false; }
            if (state == MENU) { state = GALLERY; galleryT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PAINT) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: left = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: right = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP: up = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: down = true; return true;
                    case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_BUTTON_X:
                        if (repeat == 0) { color = (color + 1) % 12; swatchK[color] = 1.5f; prefs.edit().putInt("color", color).apply(); sound(Sfx.PICK); }
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_Y:
                        if (repeat == 0) undoLast();
                        return true;
                }
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    pressT = 0;
                    if (cx >= PX && cx < PX + PW && cy >= PY && cy < PY + PH) fillAt(cx, cy);
                    else {
                        int t = hitTool(cx, cy);
                        if (t == UNDO_BTN) { swatchK[UNDO_BTN] = 1.3f; undoLast(); }
                        else if (t >= 0) { color = t; swatchK[t] = 1.5f; prefs.edit().putInt("color", color).apply(); sound(Sfx.PICK); }
                        else sound(Sfx.BUMP);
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
                        if (isOk(k)) { if (pics[sel].ready) openPic(sel); else sound(Sfx.BUMP); return true; }
                        return false;
                }
                int ns = Math.min(Pics.COUNT - 1, r * 4 + c);
                if (ns != sel) { sel = ns; sound(Sfx.MOVE); }
                return true;
            }
            // MENU
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: menuSel = (menuSel + 2) % 3; sound(Sfx.MOVE); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: menuSel = (menuSel + 1) % 3; sound(Sfx.MOVE); return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply();
                    if (music != null) { if (musicOn) music.resume(); else music.pause(); }
                    sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
            }
            if (isOk(k)) {
                if (menuSel == 0) { state = PAINT; sound(Sfx.CLICK); }
                else if (menuSel == 1) { clearAll(); state = PAINT; }
                else { state = GALLERY; galleryT = 0; sound(Sfx.CLICK); }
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
            galleryT += dt; enterT = Math.min(1, enterT + dt / 0.45f); cardT = Math.min(1, cardT + dt / 0.35f);
            celebrateT += dt; pressT += dt; ringT += dt;
            for (int i = 0; i < Pics.COUNT; i++) thumbK[i] += ((state == GALLERY && i == sel ? 1.08f : 1f) - thumbK[i]) * Math.min(1, dt * 12);
            int hover = state == PAINT ? hitTool(cx, cy) : -1;
            for (int i = 0; i < 14; i++) {
                float target = i == hover ? 1.2f : (i == color ? 1.1f : 1f);
                swatchK[i] += (target - swatchK[i]) * Math.min(1, dt * 12);
            }
            for (Iterator<Bit> it = confetti.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                b.vx += (float) Math.sin(time * 3 + b.rot) * 40 * dt;
                if (b.life <= 0 || b.y > H + 40) it.remove();
            }
            if (state == PAINT) {
                // 蜡笔：按住方向键加速，松开后滑一小段停下（缓入缓出）
                float tx = ((right ? 1 : 0) - (left ? 1 : 0) + stickX) * 950;
                float ty = ((down ? 1 : 0) - (up ? 1 : 0) + stickY) * 950;
                vx += (tx - vx) * Math.min(1, dt * 9);
                vy += (ty - vy) * Math.min(1, dt * 9);
                cx = Math.max(20, Math.min(W - 20, cx + vx * dt));
                cy = Math.max(20, Math.min(H - 20, cy + vy * dt));
            }
            stepFill(dt);
            for (int i = 0; i < 3; i++) menuFocus[i] = Ui.approach(menuFocus[i], i == menuSel ? 1 : 0, 14, dt);
            // 吉祥物：画廊里招手，菜单里坐下歇歇，画完了蹦起来
            if (state == GALLERY) { kid.pose = Toon.WAVE; kid.holding = false; }
            else if (state == MENU) { kid.pose = Toon.SIT; kid.holding = false; }
            else if (celebrateT < 2.4f) { kid.pose = Toon.HAPPY; kid.holding = false; }
            else { kid.pose = Toon.IDLE; kid.holding = true; kid.aim = 30; }
            kid.lookFront = state != PAINT;
            cat.pose = Toon.SLEEP;
            kid.update(dt);
            cat.update(dt);
            ui.fx.update(dt);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, w, h, new int[]{Color.rgb(255, 243, 224), Color.rgb(252, 228, 236), Color.rgb(227, 242, 253)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景上淡淡的彩色圆点
            for (int i = 0; i < 14; i++) {
                float px = (i * 263 % 1600) + (float) Math.sin(time * 0.3 + i) * 25;
                float py = (i * 149 % 900) + (float) Math.cos(time * 0.25 + i * 2) * 20;
                paint.setColor((PALETTE[i % 12] & 0x00FFFFFF) | 0x22000000);
                c.drawCircle(X(px), Y(py), (24 + i % 4 * 14) * s, paint);
            }
            if (bmpDirty && pics[pi].ready) { pics[pi].bmp.setPixels(pics[pi].pixels, 0, MW, 0, 0, MW, MH); bmpDirty = false; }
            if (state == GALLERY) drawGallery(c, w, h);
            else {
                drawPaint(c, w, h);
                if (state == MENU) drawMenu(c);
            }
        }

        /** 统一风格的小圆球：深色描边 + 下面暗一圈 + 小高光（虚拟坐标）。 */
        private void ball(Canvas c, float x, float y, float r, int col) {
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(x), Y(y), (r + 3.5f) * s, paint);
            paint.setColor(Toon.dark(col, 0.82f));
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setColor(col);
            c.drawCircle(X(x), Y(y - r * 0.08f), r * 0.9f * s, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawCircle(X(x - r * 0.32f), Y(y - r * 0.34f), r * 0.24f * s, paint);
        }

        private void drawPicture(Canvas c, Pic p, float l, float t, float pw, float ph) {
            if (p.ready) {
                dst.set((int) X(l), (int) Y(t), (int) X(l + pw), (int) Y(t + ph));
                c.drawBitmap(p.bmp, null, dst, bmpPaint);
            }
            if (p.lines != null) {
                c.save();
                c.translate(X(l), Y(t));
                c.scale(pw * s / 640f, ph * s / 480f);
                c.drawPicture(p.lines);
                c.restore();
            }
        }

        private void drawGallery(Canvas c, int w, int h) {
            float head = easeOutCubic(Math.min(1, galleryT / 0.5f));
            int ha = (int) (255 * head);
            ui.label(c, "涂色本", 80, 100 - 30 * (1 - head), 64, Color.argb(ha, 94, 53, 177), Color.argb(ha, 255, 255, 255), Paint.Align.LEFT);
            ui.label(c, "选一张画开始涂色 · 涂过的会自动保存", 290, 95 - 30 * (1 - head), 28, Color.argb((int) (170 * head), 94, 53, 177), 0, Paint.Align.LEFT);
            // 右上角的小画家在招手
            kid.draw(c, X(1500), Y(140 + 40 * (1 - head)), 130 * s);
            text.setTextAlign(Paint.Align.CENTER);
            float tw = 330, th = 248;
            for (int i = 0; i < Pics.COUNT; i++) {
                float a = Math.max(0, Math.min(1, (galleryT - 0.06f * i) / 0.5f));
                if (a <= 0) continue;
                float e = easeOutBack(a);
                float l = 80 + (i % 4) * (tw + 40), t = 150 + (i / 4) * (th + 92) + (1 - e) * 100;
                float k = thumbK[i];
                boolean selected = i == sel;
                c.save();
                c.scale(k, k, X(l + tw / 2), Y(t + th / 2));
                if (selected) {
                    paint.setColor(Color.argb((int) (140 + 60 * Math.sin(time * 3)), 255, 179, 0));
                    rect.set(X(l - 12), Y(t - 12), X(l + tw + 12), Y(t + th + 12));
                    c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                }
                ui.panel(c, l, t, l + tw, t + th, 18, Color.WHITE);
                rect.set(X(l), Y(t), X(l + tw), Y(t + th));
                c.save();
                c.clipRect(rect);
                drawPicture(c, pics[i], l, t, tw, th);
                c.restore();
                if (pics[i].ready && pics[i].done) {
                    text.setTextSize(44 * s);
                    c.drawText("⭐", X(l + tw - 26), Y(t + 44), text);
                }
                if (!pics[i].ready) {
                    text.setTextSize(26 * s);
                    text.setColor(Color.argb(150, 120, 120, 120));
                    c.drawText("准备中…", X(l + tw / 2), Y(t + th - 20), text);
                }
                ui.label(c, Pics.NAMES[i], l + tw / 2, t + th + 50, selected ? 34 : 30,
                        selected ? Color.rgb(94, 53, 177) : Color.argb(200, 94, 53, 177), selected ? Color.WHITE : 0, Paint.Align.CENTER);
                c.restore();
            }
            text.setTextSize(30 * s);
            text.setColor(Color.argb((int) (200 * head), 94, 53, 177));
            c.drawText("方向键选择 · OK 打开 · 返回 退出", X(W / 2), Y(870), text);
        }

        private void drawPaint(Canvas c, int w, int h) {
            Pic p = pics[pi];
            float e = easeOutBack(enterT);
            // 画纸：从小弹到正常大小
            float k = 0.85f + 0.15f * e;
            c.save();
            c.scale(k, k, X(PX + PW / 2), Y(PY + PH / 2));
            ui.panel(c, PX, PY, PX + PW, PY + PH, 20, Color.WHITE);
            rect.set(X(PX), Y(PY), X(PX + PW), Y(PY + PH));
            c.save();
            c.clipRect(rect);
            drawPicture(c, p, PX, PY, PW, PH);
            c.restore();
            if (ringT < 0.55f) {   // 涂色时从蜡笔尖扩散的一圈光
                float t = ringT / 0.55f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8 * s * (1 - t));
                paint.setColor((ringColor & 0x00FFFFFF) | ((int) (200 * (1 - t)) << 24));
                c.drawCircle(X(ringX), Y(ringY), (20 + 110 * easeOutCubic(t)) * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();

            // 右边的工具栏：从右边滑进来
            float slide = (1 - easeOutCubic(enterT)) * 420;
            c.save();
            c.translate(slide * s, 0);
            ui.panel(c, 1175, 70, 1565, 880, 28, 0xFFFFFBF7);
            ui.center(c, Pics.NAMES[pi], 1370, 138, 40, Color.rgb(94, 53, 177));
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 12; i++) {
                float sx = swatchX(i), sy = swatchY(i), kk = swatchK[i];
                if (i == color) {
                    paint.setColor(Color.rgb(94, 53, 177));
                    c.drawCircle(X(sx), Y(sy), 51 * kk * s, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(X(sx), Y(sy), 46 * kk * s, paint);
                }
                paint.setColor(Color.argb(40, 0, 0, 0));
                c.drawCircle(X(sx + 3), Y(sy + 6), 38 * kk * s, paint);
                ball(c, sx, sy, 37 * kk, PALETTE[i]);
            }
            drawButton(c, ERASER, "橡皮", color == ERASER);
            drawButton(c, UNDO_BTN, "↶ 撤销", false);
            ui.center(c, "菜单键 换颜色", 1370, 760, 25, Color.argb(170, 94, 53, 177));
            ui.center(c, "返回键 打开菜单", 1370, 800, 25, Color.argb(170, 94, 53, 177));
            c.restore();

            // 彩带 + 完成横幅
            for (Bit b : confetti) {
                c.save();
                c.translate(X(b.x), Y(b.y));
                c.rotate(b.rot);
                paint.setColor((b.color & 0x00FFFFFF) | ((int) (255 * Math.min(1, b.life)) << 24));
                c.drawRect(-9 * s, -5 * s, 9 * s, 5 * s, paint);
                c.restore();
            }
            if (celebrateT < 2.4f) {
                float kk = easeOutBack(Math.min(1, celebrateT / 0.4f));
                int a = (int) (255 * (celebrateT < 1.9f ? 1 : 1 - (celebrateT - 1.9f) / 0.5f));
                float bx = PX + PW / 2, by = H * 0.45f;
                c.saveLayerAlpha(0, 0, getWidth(), getHeight(), a);
                c.save();
                c.scale(kk, kk, X(bx), Y(by));
                ui.panel(c, bx - 260, by - 80, bx + 260, by + 50, 40, 0xFF7E57C2);
                ui.label(c, "画完啦！🎉", bx, by + 14, 84, Color.WHITE, 0xFF4527A0, Paint.Align.CENTER);
                c.restore();
                kid.draw(c, X(bx - 340), Y(by + 60), 190 * s);   // 小画家一起蹦
                c.restore();
            }
            ui.fx.draw(c);
            if (state == PAINT) drawCrayon(c);
            ui.center(c, "方向键移动蜡笔 · OK 涂色 · 移到右边换颜色", PX + PW / 2, H - 8, 24, Color.argb(150, 94, 53, 177));
        }

        private void drawButton(Canvas c, int id, String label, boolean active) {
            float bx = swatchX(id), by = swatchY(id), kk = swatchK[id];
            c.save();
            c.scale(kk, kk, X(bx), Y(by));
            ui.panel(c, bx - 80, by - 40, bx + 80, by + 40, 40, active ? Color.rgb(126, 87, 194) : 0xFFEDE7F6);
            if (id == ERASER) {
                paint.setColor(Toon.OUTLINE);
                rect.set(X(bx - 65), Y(by - 19), X(bx - 23), Y(by + 19));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                paint.setColor(Color.rgb(248, 187, 208));
                rect.set(X(bx - 62), Y(by - 16), X(bx - 26), Y(by + 16));
                c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                paint.setColor(Color.rgb(144, 202, 249));
                rect.set(X(bx - 44), Y(by - 16), X(bx - 26), Y(by + 16));
                c.drawRect(rect, paint);
            }
            ui.label(c, label, bx + (id == ERASER ? 18 : 0), by + 11, 30, active ? Color.WHITE : Color.rgb(94, 53, 177),
                    active ? 0xFF4527A0 : 0, Paint.Align.CENTER);
            c.restore();
        }

        /** 蜡笔光标：尖端就是涂色的位置。 */
        private void drawCrayon(Canvas c) {
            float k = 1;
            if (pressT < 0.3f) { float p = pressT / 0.3f; k = 1 - (float) Math.sin(p * Math.PI) * 0.18f * (1 - p); }
            float x = X(cx), y = Y(cy);
            // 尖端的小圆圈，方便看清点在哪
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(160, 255, 255, 255));
            c.drawCircle(x, y, 16 * s, paint);
            paint.setStrokeWidth(2.5f * s);
            paint.setColor(Color.argb(200, 60, 50, 60));
            c.drawCircle(x, y, 16 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            c.save();
            c.translate(x, y);
            c.scale(s * k, s * k);
            c.rotate(-40);
            if (color == ERASER) {
                paint.setColor(Color.argb(60, 0, 0, 0));
                rect.set(4, -18, 84, 22); c.drawRoundRect(rect, 8, 8, paint);
                paint.setColor(Toon.OUTLINE);
                rect.set(-4, -24, 84, 24); c.drawRoundRect(rect, 11, 11, paint);
                paint.setColor(Color.rgb(248, 187, 208));
                rect.set(0, -20, 44, 20); c.drawRoundRect(rect, 8, 8, paint);
                paint.setColor(Color.rgb(144, 202, 249));
                rect.set(40, -20, 80, 20); c.drawRect(rect, paint);
            } else {
                int col = PALETTE[color];
                tip.reset();
                tip.moveTo(0, 0); tip.lineTo(30, -14); tip.lineTo(30, 14); tip.close();
                paint.setColor(Color.argb(60, 0, 0, 0));
                rect.set(32, -10, 132, 22); c.drawRoundRect(rect, 6, 6, paint);
                paint.setColor(Toon.OUTLINE);   // 深色描边
                paint.setStyle(Paint.Style.FILL_AND_STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(8);
                c.drawPath(tip, paint);
                rect.set(28, -15, 128, 15); c.drawRoundRect(rect, 6, 6, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(col);
                c.drawPath(tip, paint);
                rect.set(28, -15, 128, 15); c.drawRoundRect(rect, 6, 6, paint);
                paint.setColor(Color.WHITE);          // 包装纸
                rect.set(56, -15, 104, 15); c.drawRect(rect, paint);
                paint.setColor(col);
                rect.set(62, -9, 98, -5); c.drawRect(rect, paint);
                rect.set(62, 5, 98, 9); c.drawRect(rect, paint);
                paint.setColor(Color.argb(90, 255, 255, 255));
                rect.set(30, -12, 128, -6); c.drawRect(rect, paint);
                paint.setColor(Color.argb(45, 40, 20, 40));
                rect.set(30, 7, 128, 15); c.drawRect(rect, paint);
            }
            c.restore();
        }

        private void drawMenu(Canvas c) {
            ui.beginCard(c, cardT * 0.38f, 1100, 500, 0xFF7E57C2);
            // 吉祥物：小画家坐着歇歇，小猫在旁边打盹
            kid.draw(c, X(340), Y(560), 190 * s);
            cat.draw(c, X(1260), Y(560), 150 * s);
            ui.title(c, "休息一下", 800, 320, 72, Color.rgb(94, 53, 177));
            String[] items = {"继续涂", "清空重画", "换一张"};
            int[] cols = {0xFF4CAF50, 0xFFFF7043, 0xFF42A5F5};
            for (int i = 0; i < 3; i++) ui.button(c, 800 + (i - 1) * 250, 430, 220, 82, items[i], cols[i], menuFocus[i]);
            ui.hints(c, 545, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            ui.hints(c, 610, "◀ ▶ 选择", "OK 确定", "返回 回到画册");
            ui.endCard(c);
        }
    }
}
