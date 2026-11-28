package com.jack.tvpixel;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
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
 * 像素画：8 张按数字涂色的原创图案 + 2 张自由画布，都是 16×16。
 * 方向键一格一格移动，OK 涂色，按住 OK 再移动可以连着涂；往右走出格子就进入调色板。
 * 按数字涂色时，涂错颜色不会上色（格子抖一下），一种颜色涂完会自动换到下一种。
 * 菜单键 / 手柄 X 换下一个颜色，手柄 Y 跳到下一个还没涂的格子。返回键打开菜单。
 */
public class PixelActivity extends Activity {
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
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int N = 16, CELLS = N * N;
        private static final float GX = 130, GY = 66, CS = 48;      // 格子左上角、每格大小
        private static final int GALLERY = 0, PAINT = 1, MENU = 2;
        private static final int TEMPLATES = Templates.ART.length, SLOTS = TEMPLATES + 2;
        private static final int ERASER = 16;
        static final int[] PALETTE = {
                Color.rgb(229, 57, 53), Color.rgb(251, 140, 0), Color.rgb(253, 216, 53), Color.rgb(67, 160, 71),
                Color.rgb(156, 204, 101), Color.rgb(79, 195, 247), Color.rgb(30, 136, 229), Color.rgb(142, 36, 170),
                Color.rgb(240, 98, 146), Color.rgb(141, 110, 99), Color.rgb(93, 64, 55), Color.rgb(48, 48, 56),
                Color.rgb(255, 255, 255), Color.rgb(158, 158, 158), Color.rgb(255, 204, 188), Color.rgb(248, 187, 208)};
        private static final int INK = Color.rgb(57, 73, 171);

        static final class Bit { float x, y, vx, vy, rot, vr, life; int color; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        // 每个格子位置的数据
        private final int[][] target = new int[SLOTS][];   // 模板的目标颜色（-1 = 空白），自由画布为 null
        private final int[][] paint = new int[SLOTS][];    // 已经涂上的颜色（-1 = 没涂）
        private final int[][] used = new int[SLOTS][];     // 模板用到的颜色（按序号排），下标 + 1 就是格子上的数字
        private final boolean[] done = new boolean[SLOTS];
        private final float[] popT = new float[CELLS];     // 每格上色的弹出动画
        private final ArrayList<Bit> confetti = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paintP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = GALLERY, sel, menuSel, slot, cur;
        private int gx = 8, gy = 8, pIdx;            // 格子光标 / 调色板光标
        private boolean inPalette, okHeld;
        private float dispX, dispY, time, galleryT, enterT, cardT, doneT = 9, wrongT = 9, hintT = 9;
        private int wrongCell = -1, hintColor = -1;
        private final float[] thumbK = new float[SLOTS];
        private final float[] swatchK = new float[17];
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("pixel", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            sel = Math.min(SLOTS - 1, prefs.getInt("sel", 0));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int s = 0; s < SLOTS; s++) {
                thumbK[s] = 1;
                if (s < TEMPLATES) {
                    int[] t = new int[CELLS];
                    boolean[] has = new boolean[16];
                    for (int i = 0; i < CELLS; i++) {
                        char ch = Templates.ART[s][i / N].charAt(i % N);
                        t[i] = ch == '.' ? -1 : Templates.KEYS.indexOf(ch);
                        if (t[i] >= 0) has[t[i]] = true;
                    }
                    int k = 0;
                    for (boolean b : has) if (b) k++;
                    int[] u = new int[k];
                    k = 0;
                    for (int c = 0; c < 16; c++) if (has[c]) u[k++] = c;
                    target[s] = t; used[s] = u;
                }
                paint[s] = load(s);
                done[s] = prefs.getBoolean("d" + s, false);
            }
            for (int i = 0; i < 17; i++) swatchK[i] = 1;
            setFocusable(true);
        }

        private int[] load(int s) {
            int[] p = new int[CELLS];
            java.util.Arrays.fill(p, -1);
            String str = prefs.getString("p" + s, null);
            if (str != null && str.length() == CELLS)
                for (int i = 0; i < CELLS; i++) {
                    int c = Templates.KEYS.indexOf(str.charAt(i));
                    if (c >= 0 && (target[s] == null || target[s][i] == c)) p[i] = c;
                }
            return p;
        }

        private void save(int s) {
            char[] ch = new char[CELLS];
            for (int i = 0; i < CELLS; i++) ch[i] = paint[s][i] < 0 ? '.' : Templates.KEYS.charAt(paint[s][i]);
            prefs.edit().putString("p" + s, new String(ch)).apply();
        }

        private boolean isTemplate() { return slot < TEMPLATES; }

        private int remaining(int s, int color) {
            int n = 0;
            for (int i = 0; i < CELLS; i++)
                if (target[s][i] >= 0 && paint[s][i] != target[s][i] && (color < 0 || target[s][i] == color)) n++;
            return n;
        }

        private int numberOf(int color) {
            int[] u = used[slot];
            for (int k = 0; k < u.length; k++) if (u[k] == color) return k + 1;
            return 0;
        }

        // ------------------------------------------------------------ 调色板布局

        private int paletteCount() { return isTemplate() ? used[slot].length : 17; }
        private int paletteColor(int idx) { return isTemplate() ? used[slot][idx] : idx; }
        private float swX(int idx) { return isTemplate() ? 1060 : (idx < 9 ? 1035 : 1150); }
        private float swY(int idx) { return isTemplate() ? 150 + idx * 96 : 132 + (idx % 9) * 82; }
        private int paletteIndexOf(int color) {
            for (int i = 0; i < paletteCount(); i++) if (paletteColor(i) == color) return i;
            return 0;
        }

        // ------------------------------------------------------------ 涂色

        private void paintCell() {
            int i = gy * N + gx;
            int[] p = paint[slot];
            if (isTemplate()) {
                int t = target[slot][i];
                if (t < 0 || p[i] == t) return;
                if (cur != t) {   // 颜色不对：不上色，抖一下，提示该用几号色
                    wrongCell = i; wrongT = 0;
                    hintColor = t; hintT = 0;
                    sound(Sfx.WRONG);
                    return;
                }
                p[i] = t;
                popT[i] = 0;
                sound(Sfx.POP0 + numberOf(t) % 3);
                save(slot);
                if (remaining(slot, -1) == 0) { celebrate(); return; }
                if (remaining(slot, t) == 0) {   // 这个颜色涂完了：自动换到下一个没涂完的颜色
                    pop(GX + gx * CS + CS / 2, GY + gy * CS - 10, numberOf(t) + " 号色涂完啦！", INK, 40);
                    sound(Sfx.DONE_COLOR);
                    int[] u = used[slot];
                    for (int k = 1; k <= u.length; k++) {
                        int c = u[(numberOf(t) - 1 + k) % u.length];
                        if (remaining(slot, c) > 0) { cur = c; swatchK[paletteIndexOf(c)] = 1.5f; break; }
                    }
                }
            } else {
                int c = cur == ERASER ? -1 : cur;
                if (p[i] == c) return;
                p[i] = c;
                popT[i] = 0;
                sound(c < 0 ? Sfx.ERASE : Sfx.POP0 + c % 3);
                save(slot);
            }
        }

        private void celebrate() {
            done[slot] = true;
            prefs.edit().putBoolean("d" + slot, true).apply();
            doneT = 0;
            for (int i = 0; i < 90; i++) {
                Bit b = new Bit();
                b.x = random.nextFloat() * W; b.y = -20 - random.nextFloat() * 300;
                b.vx = (random.nextFloat() - 0.5f) * 160; b.vy = 150 + random.nextFloat() * 250;
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 600;
                b.life = 3.5f; b.color = PALETTE[random.nextInt(12)];
                confetti.add(b);
            }
            sound(Sfx.WIN);
        }

        /** 跳到离光标最近、还没涂的当前颜色格子。 */
        private void jumpToNext() {
            if (!isTemplate()) return;
            int best = -1, bestD = Integer.MAX_VALUE;
            for (int i = 0; i < CELLS; i++) {
                if (target[slot][i] != cur || paint[slot][i] == cur) continue;
                int d = (i % N - gx) * (i % N - gx) + (i / N - gy) * (i / N - gy);
                if (d < bestD) { bestD = d; best = i; }
            }
            if (best >= 0) { gx = best % N; gy = best / N; inPalette = false; sound(Sfx.PICK); }
        }

        private void nextColor() {
            int idx = (paletteIndexOf(cur) + 1) % paletteCount();
            if (isTemplate())   // 跳过已经涂完的颜色
                for (int k = 0; k < paletteCount() && remaining(slot, paletteColor(idx)) == 0; k++) idx = (idx + 1) % paletteCount();
            cur = paletteColor(idx);
            swatchK[idx] = 1.5f;
            sound(Sfx.PICK);
        }

        private void openSlot(int s) {
            slot = s;
            state = PAINT;
            enterT = 0; doneT = 9; wrongT = 9; hintT = 9;
            confetti.clear(); pops.clear();
            java.util.Arrays.fill(popT, 9);
            gx = 8; gy = 8; inPalette = false; okHeld = false;
            dispX = GX + gx * CS + CS / 2; dispY = GY + gy * CS + CS / 2;
            if (isTemplate()) {
                cur = used[s][0];
                for (int c : used[s]) if (remaining(s, c) > 0) { cur = c; break; }
            } else cur = prefs.getInt("cur", 0);
            prefs.edit().putInt("sel", s).apply();
            sound(Sfx.OPEN);
        }

        private void clearSlot() {
            java.util.Arrays.fill(paint[slot], -1);
            done[slot] = false;
            prefs.edit().putBoolean("d" + slot, false).apply();
            save(slot);
            doneT = 9; confetti.clear();
            if (isTemplate()) cur = used[slot][0];
            sound(Sfx.CLEAR);
        }

        void onLeave() {
            hidden = true; okHeld = false;
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.2f; pops.add(p);
        }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PAINT) { state = MENU; menuSel = 0; cardT = 0; okHeld = false; sound(Sfx.CLICK); return false; }
            if (state == MENU) { state = GALLERY; galleryT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PAINT) return paintKey(k, repeat);
            boolean arrow = k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT;
            if (repeat > 0 && !arrow) return true;
            if (state == GALLERY) {
                int r = sel / 5, c = sel % 5;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(4, c + 1); break;
                    case KeyEvent.KEYCODE_DPAD_UP: r = 0; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = 1; break;
                    default:
                        if (isOk(k)) { openSlot(sel); return true; }
                        return false;
                }
                int ns = r * 5 + c;
                if (ns != sel) { sel = ns; sound(Sfx.MOVE); }
                return true;
            }
            switch (k) {   // MENU
                case KeyEvent.KEYCODE_DPAD_LEFT: menuSel = (menuSel + 2) % 3; sound(Sfx.MOVE); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: menuSel = (menuSel + 1) % 3; sound(Sfx.MOVE); return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (repeat > 0) return true;
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply();
                    if (music != null) { if (musicOn) music.resume(); else music.pause(); }
                    sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (repeat > 0) return true;
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
            }
            if (isOk(k)) {
                if (menuSel == 0) { state = PAINT; sound(Sfx.CLICK); }
                else if (menuSel == 1) { clearSlot(); state = PAINT; }
                else { state = GALLERY; galleryT = 0; sound(Sfx.CLICK); }
                return true;
            }
            return false;
        }

        private boolean paintKey(int k, int repeat) {
            if (k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_BUTTON_X) { if (repeat == 0) nextColor(); return true; }
            if (k == KeyEvent.KEYCODE_BUTTON_Y) { if (repeat == 0) jumpToNext(); return true; }
            if (isOk(k)) {
                if (repeat > 0) return true;
                if (inPalette) {   // 选好颜色，光标回到画上
                    int c = paletteColor(pIdx);
                    cur = c;
                    swatchK[pIdx] = 1.5f;
                    if (!isTemplate()) prefs.edit().putInt("cur", c).apply();
                    inPalette = false;
                    sound(Sfx.PICK);
                } else { okHeld = true; paintCell(); }
                return true;
            }
            int dx = 0, dy = 0;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: dx = -1; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: dx = 1; break;
                case KeyEvent.KEYCODE_DPAD_UP: dy = -1; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: dy = 1; break;
                default: return false;
            }
            if (inPalette) {
                int n = paletteCount();
                if (dy != 0) {
                    if (isTemplate()) pIdx = (pIdx + dy + n) % n;
                    else {
                        int col = pIdx / 9, row = pIdx % 9, rows = col == 0 ? 9 : n - 9;
                        pIdx = col * 9 + (row + dy + rows) % rows;
                    }
                    sound(Sfx.MOVE);
                } else if (dx < 0) {
                    if (!isTemplate() && pIdx >= 9) pIdx -= 9;
                    else { inPalette = false; gx = N - 1; }
                    sound(Sfx.MOVE);
                } else if (!isTemplate() && pIdx < 9) { pIdx = Math.min(n - 1, pIdx + 9); sound(Sfx.MOVE); }
                return true;
            }
            if (gx + dx >= N) {   // 往右走出格子：进入调色板
                if (repeat > 0) return true;
                inPalette = true;
                pIdx = paletteIndexOf(cur);
                sound(Sfx.MOVE);
                return true;
            }
            int nx = Math.max(0, Math.min(N - 1, gx + dx)), ny = Math.max(0, Math.min(N - 1, gy + dy));
            if (nx != gx || ny != gy) {
                gx = nx; gy = ny;
                if (okHeld) paintCell(); else sound(Sfx.MOVE);
            }
            return true;
        }

        boolean keyUp(int k) {
            if (isOk(k)) { okHeld = false; return true; }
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
            time += dt; galleryT += dt; doneT += dt; wrongT += dt; hintT += dt;
            enterT = Math.min(1, enterT + dt / 0.45f);
            cardT = Math.min(1, cardT + dt / 0.35f);
            for (int i = 0; i < CELLS; i++) if (popT[i] < 9) popT[i] += dt;
            for (int s = 0; s < SLOTS; s++) thumbK[s] += ((state == GALLERY && s == sel ? 1.08f : 1f) - thumbK[s]) * Math.min(1, dt * 12);
            if (state != GALLERY) {
                int curIdx = paletteIndexOf(cur);
                for (int i = 0; i < 17; i++) {
                    float t = inPalette && i == pIdx ? 1.22f : (i == curIdx ? 1.1f : 1f);
                    swatchK[i] += (t - swatchK[i]) * Math.min(1, dt * 12);
                }
                // 光标缓动跟随（在调色板里就跟到色块上）
                float tx = inPalette ? swX(pIdx) : GX + gx * CS + CS / 2, ty = inPalette ? swY(pIdx) : GY + gy * CS + CS / 2;
                dispX += (tx - dispX) * Math.min(1, dt * 20);
                dispY += (ty - dispY) * Math.min(1, dt * 20);
            }
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = confetti.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                b.vx += (float) Math.sin(time * 3 + b.rot) * 40 * dt;
                if (b.life <= 0 || b.y > H + 40) it.remove();
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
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
            if (bgH != h) {
                bg = new LinearGradient(0, 0, w, h, new int[]{Color.rgb(232, 234, 246), Color.rgb(237, 231, 246), Color.rgb(225, 245, 254)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paintP.setColor(Color.WHITE);
            paintP.setShader(bg);
            c.drawRect(0, 0, w, h, paintP);
            paintP.setShader(null);
            // 背景上淡淡的方块
            for (int i = 0; i < 16; i++) {
                float px = (i * 263 % 1600) + (float) Math.sin(time * 0.3 + i) * 25;
                float py = (i * 149 % 900) + (float) Math.cos(time * 0.25 + i * 2) * 20;
                float sz = 22 + i % 4 * 12;
                paintP.setColor((PALETTE[i % 12] & 0x00FFFFFF) | 0x1E000000);
                c.save();
                c.rotate(time * 8 + i * 30, X(px), Y(py));
                c.drawRect(X(px - sz), Y(py - sz), X(px + sz), Y(py + sz), paintP);
                c.restore();
            }
            if (state == GALLERY) drawGallery(c);
            else {
                drawPaint(c);
                if (state == MENU) drawMenu(c, w, h);
            }
        }

        /** 小缩略图：模板没涂的格子画成浅灰。 */
        private void drawThumb(Canvas c, int sl, float l, float t, float size) {
            float cs = size / N;
            int[] p = paint[sl], tg = target[sl];
            for (int i = 0; i < CELLS; i++) {
                int col;
                if (p[i] >= 0) col = PALETTE[p[i]];
                else if (tg != null && tg[i] >= 0) col = Color.rgb(222, 226, 236);
                else continue;
                paintP.setColor(col);
                c.drawRect(X(l + (i % N) * cs), Y(t + (i / N) * cs), X(l + (i % N + 1) * cs) + 0.5f, Y(t + (i / N + 1) * cs) + 0.5f, paintP);
            }
        }

        private void drawGallery(Canvas c) {
            float head = easeOutCubic(Math.min(1, galleryT / 0.5f));
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(64 * s);
            text.setColor(Color.argb((int) (255 * head), 57, 73, 171));
            c.drawText("像素画", X(80), Y(100 - 30 * (1 - head)), text);
            text.setTextSize(28 * s);
            text.setColor(Color.argb((int) (170 * head), 57, 73, 171));
            c.drawText("按数字涂色，或者在空白画布上自由画", X(290), Y(95 - 30 * (1 - head)), text);
            text.setTextAlign(Paint.Align.CENTER);
            float tw = 250;
            for (int i = 0; i < SLOTS; i++) {
                float a = Math.max(0, Math.min(1, (galleryT - 0.05f * i) / 0.5f));
                if (a <= 0) continue;
                float e = easeOutBack(a);
                float l = 95 + (i % 5) * (tw + 40), t = 150 + (i / 5) * (tw + 95) + (1 - e) * 100;
                float k = thumbK[i];
                boolean selected = i == sel;
                c.save();
                c.scale(k, k, X(l + tw / 2), Y(t + tw / 2));
                if (selected) {
                    paintP.setColor(Color.argb((int) (140 + 60 * Math.sin(time * 3)), 255, 179, 0));
                    rect.set(X(l - 12), Y(t - 12), X(l + tw + 12), Y(t + tw + 12));
                    c.drawRoundRect(rect, 26 * s, 26 * s, paintP);
                }
                paintP.setColor(Color.argb(50, 0, 0, 0));
                rect.set(X(l + 6), Y(t + 10), X(l + tw + 6), Y(t + tw + 10));
                c.drawRoundRect(rect, 18 * s, 18 * s, paintP);
                paintP.setColor(Color.WHITE);
                rect.set(X(l), Y(t), X(l + tw), Y(t + tw));
                c.drawRoundRect(rect, 18 * s, 18 * s, paintP);
                drawThumb(c, i, l + 25, t + 25, tw - 50);
                boolean empty = true;
                for (int v : paint[i]) if (v >= 0) { empty = false; break; }
                if (i >= TEMPLATES && empty) {
                    text.setTextSize(90 * s);
                    text.setColor(Color.argb(60, 57, 73, 171));
                    c.drawText("+", X(l + tw / 2), Y(t + tw / 2 + 32), text);
                }
                if (done[i]) {
                    text.setTextSize(44 * s);
                    c.drawText("⭐", X(l + tw - 24), Y(t + 42), text);
                }
                String name = i < TEMPLATES ? Templates.NAMES[i] : "自由画 " + (i - TEMPLATES + 1);
                text.setTextSize((selected ? 34 : 30) * s);
                text.setColor(selected ? INK : Color.argb(200, 57, 73, 171));
                c.drawText(name, X(l + tw / 2), Y(t + tw + 46), text);
                c.restore();
            }
            text.setTextSize(30 * s);
            text.setColor(Color.argb((int) (200 * head), 57, 73, 171));
            c.drawText("方向键选择 · OK 打开 · 返回 退出", X(W / 2), Y(872), text);
        }

        private void drawPaint(Canvas c) {
            boolean tpl = isTemplate();
            int[] p = paint[slot], tg = target[slot];
            float e = easeOutBack(enterT);
            float fin = doneT < 9 ? easeOutCubic(Math.min(1, doneT / 0.6f)) : 0;   // 完成后：格线淡出，画放大一点
            float bump = doneT < 9 ? 1 + 0.06f * easeOutBack(Math.min(1, doneT / 0.5f)) : 1;
            float cx = GX + N * CS / 2, cy = GY + N * CS / 2;
            float k = (0.85f + 0.15f * e) * bump;
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            paintP.setColor(Color.argb(45, 0, 0, 0));
            rect.set(X(GX - 14 + 8), Y(GY - 14 + 12), X(GX + N * CS + 14 + 8), Y(GY + N * CS + 14 + 12));
            c.drawRoundRect(rect, 20 * s, 20 * s, paintP);
            paintP.setColor(Color.WHITE);
            rect.set(X(GX - 14), Y(GY - 14), X(GX + N * CS + 14), Y(GY + N * CS + 14));
            c.drawRoundRect(rect, 20 * s, 20 * s, paintP);
            int curNum = tpl ? numberOf(cur) : 0;
            for (int i = 0; i < CELLS; i++) {
                float l = GX + (i % N) * CS, t = GY + (i / N) * CS;
                if (i == wrongCell && wrongT < 0.35f) l += (float) Math.sin(wrongT * 45) * 7 * (1 - wrongT / 0.35f);
                boolean target = tg != null && tg[i] >= 0;
                if (p[i] >= 0) {
                    float pk = popT[i] < 0.3f ? easeOutBack(popT[i] / 0.3f) : 1;   // 上色：从小弹到满格
                    float half = CS / 2 * (0.3f + 0.7f * pk);
                    paintP.setColor(PALETTE[p[i]]);
                    c.drawRect(X(l + CS / 2 - half), Y(t + CS / 2 - half), X(l + CS / 2 + half) + 0.6f, Y(t + CS / 2 + half) + 0.6f, paintP);
                    if (fin < 1) {   // 小高光，完成后淡掉
                        paintP.setColor(Color.argb((int) (55 * (1 - fin)), 255, 255, 255));
                        c.drawRect(X(l + 6), Y(t + 5), X(l + CS - 6), Y(t + 10), paintP);
                    }
                } else if (target) {
                    boolean hl = tg[i] == cur;   // 当前颜色要涂的格子：淡淡地染上这个颜色
                    paintP.setColor(hl ? ((PALETTE[tg[i]] & 0x00FFFFFF) | ((int) (70 + 25 * Math.sin(time * 4)) << 24)) : Color.rgb(240, 242, 248));
                    c.drawRect(X(l), Y(t), X(l + CS) + 0.6f, Y(t + CS) + 0.6f, paintP);
                    text.setTextSize(22 * s);
                    text.setColor(hl ? Color.rgb(40, 40, 60) : Color.rgb(150, 156, 176));
                    c.drawText(String.valueOf(numberOf(tg[i])), X(l + CS / 2), Y(t + CS / 2 + 8), text);
                }
            }
            if (fin < 1) {   // 格线
                paintP.setColor(Color.argb((int) (40 * (1 - fin)), 57, 73, 171));
                paintP.setStrokeWidth(Math.max(1, 1.5f * s));
                for (int i = 0; i <= N; i++) {
                    c.drawLine(X(GX + i * CS), Y(GY), X(GX + i * CS), Y(GY + N * CS), paintP);
                    c.drawLine(X(GX), Y(GY + i * CS), X(GX + N * CS), Y(GY + i * CS), paintP);
                }
            }
            c.restore();

            // 工具栏从右边滑进来
            float slide = (1 - easeOutCubic(enterT)) * 600;
            c.save();
            c.translate(slide * s, 0);
            paintP.setColor(Color.argb(205, 255, 255, 255));
            rect.set(X(960), Y(52), X(1555), Y(852));
            c.drawRoundRect(rect, 28 * s, 28 * s, paintP);
            int n = paletteCount();
            for (int idx = 0; idx < n; idx++) {
                int col = paletteColor(idx);
                float sx = swX(idx), sy = swY(idx), kk = swatchK[idx];
                float r = (tpl ? 38 : 32) * kk;
                boolean selected = col == cur && !(idx == ERASER && cur != ERASER);
                boolean hinted = hintT < 1.2f && col == hintColor;
                if (hinted) {   // 涂错时提示正确的颜色：一圈一圈闪
                    paintP.setColor(Color.argb((int) (180 * (1 - hintT / 1.2f)), 255, 179, 0));
                    c.drawCircle(X(sx), Y(sy), (r + 16 + 10 * (float) Math.sin(hintT * 12)) * s, paintP);
                }
                if (selected) {
                    paintP.setColor(INK);
                    c.drawCircle(X(sx), Y(sy), (r + 9) * s, paintP);
                    paintP.setColor(Color.WHITE);
                    c.drawCircle(X(sx), Y(sy), (r + 5) * s, paintP);
                }
                paintP.setColor(Color.argb(40, 0, 0, 0));
                rect.set(X(sx - r + 3), Y(sy - r + 5), X(sx + r + 3), Y(sy + r + 5));
                c.drawRoundRect(rect, 10 * s * kk, 10 * s * kk, paintP);
                if (idx == ERASER && !tpl) {
                    paintP.setColor(Color.rgb(248, 187, 208));
                    rect.set(X(sx - r), Y(sy - r), X(sx + r), Y(sy + r));
                    c.drawRoundRect(rect, 10 * s * kk, 10 * s * kk, paintP);
                    paintP.setColor(Color.rgb(144, 202, 249));
                    c.drawRect(X(sx), Y(sy - r), X(sx + r - 4), Y(sy + r), paintP);
                } else {
                    paintP.setColor(PALETTE[col]);
                    rect.set(X(sx - r), Y(sy - r), X(sx + r), Y(sy + r));
                    c.drawRoundRect(rect, 10 * s * kk, 10 * s * kk, paintP);
                    if (col == 12) {   // 白色加个边，不然看不见
                        paintP.setStyle(Paint.Style.STROKE); paintP.setStrokeWidth(2 * s); paintP.setColor(Color.rgb(200, 200, 210));
                        c.drawRoundRect(rect, 10 * s * kk, 10 * s * kk, paintP);
                        paintP.setStyle(Paint.Style.FILL);
                    }
                }
                if (tpl) {   // 编号 + 剩几格
                    int left = remaining(slot, col);
                    text.setTextSize(34 * s * kk);
                    text.setColor(isDark(col) ? Color.WHITE : Color.rgb(40, 40, 60));
                    c.drawText(left == 0 ? "✓" : String.valueOf(idx + 1), X(sx), Y(sy + 12 * kk), text);
                    text.setTextAlign(Paint.Align.LEFT);
                    text.setTextSize(24 * s);
                    text.setColor(left == 0 ? Color.rgb(67, 160, 71) : Color.argb(170, 57, 73, 171));
                    c.drawText(left == 0 ? "完成" : "还差 " + left, X(sx + 56), Y(sy + 9), text);
                    text.setTextAlign(Paint.Align.CENTER);
                }
            }
            // 右半边：名字、预览、进度
            String name = tpl ? Templates.NAMES[slot] : "自由画 " + (slot - TEMPLATES + 1);
            text.setTextSize(40 * s);
            text.setColor(INK);
            c.drawText(name, X(1395), Y(122), text);
            paintP.setColor(Color.rgb(245, 246, 250));
            rect.set(X(1275), Y(150), X(1515), Y(390));
            c.drawRoundRect(rect, 14 * s, 14 * s, paintP);
            if (tpl) {   // 预览：涂完的样子
                float cs = 13;
                for (int i = 0; i < CELLS; i++) {
                    if (tg[i] < 0) continue;
                    paintP.setColor(p[i] >= 0 ? PALETTE[tg[i]] : (PALETTE[tg[i]] & 0x00FFFFFF) | 0x50000000);
                    c.drawRect(X(1291 + (i % N) * cs), Y(166 + (i / N) * cs), X(1291 + (i % N + 1) * cs) + 0.5f, Y(166 + (i / N + 1) * cs) + 0.5f, paintP);
                }
                int total = 0, left = remaining(slot, -1);
                for (int v : tg) if (v >= 0) total++;
                float prog = 1 - left / (float) total;
                paintP.setColor(Color.argb(40, 57, 73, 171));
                rect.set(X(1275), Y(415), X(1515), Y(433));
                c.drawRoundRect(rect, 9 * s, 9 * s, paintP);
                paintP.setColor(Color.rgb(102, 187, 106));
                rect.set(X(1275), Y(415), X(1275 + 240 * prog), Y(433));
                c.drawRoundRect(rect, 9 * s, 9 * s, paintP);
                text.setTextSize(26 * s);
                text.setColor(Color.argb(200, 57, 73, 171));
                c.drawText(left == 0 ? "全部涂完啦！" : "还剩 " + left + " 格", X(1395), Y(470), text);
            } else drawThumb(c, slot, 1291, 166, 208);
            text.setTextSize(24 * s);
            text.setColor(Color.argb(160, 57, 73, 171));
            float hy = tpl ? 560 : 470;
            c.drawText("按住 OK 再移动", X(1395), Y(hy), text);
            c.drawText("可以连着涂", X(1395), Y(hy + 34), text);
            c.drawText("往右走出格子 选颜色", X(1395), Y(hy + 80), text);
            c.drawText("菜单键 换下一个颜色", X(1395), Y(hy + 114), text);
            if (tpl) c.drawText("手柄 Y 跳到没涂的格子", X(1395), Y(hy + 148), text);
            c.restore();

            if (state == PAINT && doneT > 1.5f) drawCursor(c);
            for (Pop pp : pops) {
                float t = pp.age / pp.life, kk = easeOutBack(Math.min(1, pp.age / 0.25f));
                float y = pp.y - 60 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.7f ? 1 : 1 - (t - 0.7f) / 0.3f));
                text.setTextSize(pp.size * s);
                float tw = text.measureText(pp.s);
                float px = Math.max(GX + tw / s / 2, Math.min(GX + N * CS - tw / s / 2, pp.x));
                c.save();
                c.scale(kk, kk, X(px), Y(y));
                paintP.setColor(Color.argb((int) (a * 0.9f), 255, 255, 255));
                rect.set(X(px) - tw / 2 - 16 * s, Y(y) - pp.size * s, X(px) + tw / 2 + 16 * s, Y(y) + pp.size * s * 0.4f);
                c.drawRoundRect(rect, 20 * s, 20 * s, paintP);
                text.setColor((pp.color & 0x00FFFFFF) | (a << 24));
                c.drawText(pp.s, X(px), Y(y), text);
                c.restore();
            }
            for (Bit b : confetti) {
                c.save();
                c.translate(X(b.x), Y(b.y));
                c.rotate(b.rot);
                paintP.setColor((b.color & 0x00FFFFFF) | ((int) (255 * Math.min(1, b.life)) << 24));
                c.drawRect(-9 * s, -5 * s, 9 * s, 5 * s, paintP);
                c.restore();
            }
            if (doneT < 2.6f) {
                float kk = easeOutBack(Math.min(1, Math.max(0, doneT - 0.3f) / 0.4f));
                int a = (int) (255 * (doneT < 2.1f ? 1 : 1 - (doneT - 2.1f) / 0.5f));
                if (kk > 0) {
                    c.save();
                    c.scale(kk, kk, X(cx), Y(cy));
                    paintP.setColor(((a * 230 / 255) << 24) | 0x3949AB);
                    rect.set(X(cx - 250), Y(cy - 75), X(cx + 250), Y(cy + 50));
                    c.drawRoundRect(rect, 40 * s, 40 * s, paintP);
                    text.setTextSize(80 * s);
                    text.setColor((a << 24) | 0xFFFFFF);
                    c.drawText("完成啦！🎉", X(cx), Y(cy + 12), text);
                    c.restore();
                }
            }
        }

        private static boolean isDark(int col) {
            int v = PALETTE[col];
            return Color.red(v) * 0.3 + Color.green(v) * 0.59 + Color.blue(v) * 0.11 < 140;
        }

        private void drawCursor(Canvas c) {
            float size = inPalette ? (isTemplate() ? 100 : 86) : CS + 10;
            float pulse = 1 + 0.05f * (float) Math.sin(time * 6);
            float half = size / 2 * pulse;
            float x = dispX, y = dispY;
            if (okHeld && !inPalette) {   // 按住 OK：里面填上半透明的当前颜色
                paintP.setColor(cur == ERASER ? Color.argb(70, 248, 187, 208) : (PALETTE[cur] & 0x00FFFFFF) | 0x50000000);
                rect.set(X(x - half), Y(y - half), X(x + half), Y(y + half));
                c.drawRoundRect(rect, 10 * s, 10 * s, paintP);
            }
            paintP.setStyle(Paint.Style.STROKE);
            paintP.setStrokeWidth(9 * s);
            paintP.setColor(Color.WHITE);
            rect.set(X(x - half), Y(y - half), X(x + half), Y(y + half));
            c.drawRoundRect(rect, 12 * s, 12 * s, paintP);
            paintP.setStrokeWidth(4.5f * s);
            paintP.setColor(INK);
            c.drawRoundRect(rect, 12 * s, 12 * s, paintP);
            paintP.setStyle(Paint.Style.FILL);
            if (!inPalette) {   // 右下角一个小色块：当前颜色
                float b = 13;
                paintP.setColor(Color.WHITE);
                c.drawCircle(X(x + half), Y(y + half), (b + 4) * s, paintP);
                paintP.setColor(cur == ERASER ? Color.rgb(248, 187, 208) : PALETTE[cur]);
                c.drawCircle(X(x + half), Y(y + half), b * s, paintP);
                if (cur == 12 || cur == ERASER) {
                    paintP.setStyle(Paint.Style.STROKE); paintP.setStrokeWidth(2 * s); paintP.setColor(Color.rgb(180, 180, 190));
                    c.drawCircle(X(x + half), Y(y + half), b * s, paintP);
                    paintP.setStyle(Paint.Style.FILL);
                }
            }
        }

        private void drawMenu(Canvas c, int w, int h) {
            float t = cardT, e = easeOutBack(t);
            paintP.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paintP);
            float cw = w * 0.5f, ch = h * 0.46f, mx = w / 2f, my = h * 0.5f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, mx, my);
            paintP.setColor(Color.argb(245, 255, 255, 255));
            rect.set(mx - cw / 2, my - ch / 2, mx + cw / 2, my + ch / 2);
            c.drawRoundRect(rect, h * 0.04f, h * 0.04f, paintP);
            float y = my - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(h * 0.075f);
            text.setColor(INK);
            c.drawText("休息一下", mx, y + ch * 0.24f, text);
            String[] items = {"继续画", "清空重画", "换一张"};
            float iw = cw * 0.28f, ih = ch * 0.17f;
            for (int i = 0; i < 3; i++) {
                float ix = mx + (i - 1) * iw * 1.1f;
                boolean on = i == menuSel;
                paintP.setColor(on ? Color.rgb(92, 107, 192) : Color.argb(40, 92, 107, 192));
                rect.set(ix - iw / 2, y + ch * 0.38f, ix + iw / 2, y + ch * 0.38f + ih);
                c.drawRoundRect(rect, ih / 2, ih / 2, paintP);
                text.setTextSize(ih * 0.42f);
                text.setColor(on ? Color.WHITE : INK);
                c.drawText(items[i], ix, y + ch * 0.38f + ih * 0.64f, text);
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(190, 57, 73, 171));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), mx, y + ch * 0.72f, text);
            c.drawText("◀ ▶ 选择 · OK 确定 · 再按 返回 回到画册", mx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
