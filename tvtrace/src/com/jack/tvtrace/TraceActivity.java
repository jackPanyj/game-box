package com.jack.tvtrace;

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
 * 跟我描：大大的虚线轮廓（形状、数字 0-9、简单汉字、小图画），跟着箭头用画笔描。
 * 画笔停在线上往前走，颜色就一点点填满这一笔；一笔描完自动换下一笔（按笔顺），全部描完得一颗星星。
 * 一打开会先示范一遍笔顺（发光的小球沿着线走），左右两边的大按钮换上一个 / 下一个，右上的 👀 再看一遍示范。
 * 宝宝模式：线更宽容，靠近线时画笔会被轻轻吸过去，按住 OK 画笔自己沿着线走。返回键打开菜单。
 */
public class TraceActivity extends Activity {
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
            if (game.analog()) {   // 描线时：摇杆直接控制画笔速度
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

    static final class Bit { float x, y, vx, vy, rot, vr, life, max; int color; boolean star; }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final float BX = 420, BY = 95, BS = 7.6f;   // 描字板：0..100 → 760 像素
        private static final int GALLERY = 0, TRACE = 1, DONE = 2, MENU = 3;
        private static final int CATS = 4;
        private static final int[] STROKE_COLORS = {
                Color.rgb(255, 112, 67), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188),
                Color.rgb(255, 202, 40), Color.rgb(38, 198, 218), Color.rgb(236, 64, 122)};
        private static final int INK = Color.rgb(69, 90, 100);
        // 描字板周围的按钮
        private static final int BTN_PREV = 0, BTN_NEXT = 1, BTN_DEMO = 2;
        private static final float[] BTN_X = {215, 1385, 1385}, BTN_Y = {560, 560, 300}, BTN_R = {78, 78, 62};

        private final boolean baby = KidCare.baby();   // 宝宝模式的星星单独存（key 后面加 _baby）
        private final float tol = baby ? 66 : 40;                  // 离线多远还算「在线上」（像素）
        private final boolean[][] stars = new boolean[CATS][];
        private final Path[][] previews = new Path[CATS][];
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path(), star = new Path(), arrow = new Path();
        private final float[] btnK = {1, 1, 1};
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = GALLERY, cat, sel, menuSel, doneSel;
        private boolean onTabs;                     // 画册里光标在上面的分类栏
        private int ci, ii;                         // 正在描的类、序号
        private float[][] pts;                      // 每一笔的点（屏幕虚拟坐标）
        private Path[] full;
        private int strokeIdx, ticks;
        private float prog, shown;                  // 当前这一笔走到第几个点；显示值缓动地追
        private float time, galleryT, enterT, cardT, celebrateT = 9, strokeFlashT = 9, demoT = -1, idleT, starFlyT = 9;
        private int starCount;
        private float shownStars, starPulse = 9;
        private final float[] thumbK = new float[16];
        private float tabK0 = 1;
        // 画笔
        private float cx = 800, cy = 450, vx, vy, stickX, stickY, holdT;
        private boolean left, right, up, down, okHeld;
        private Shader bgShader;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("trace", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            cat = Math.max(0, Math.min(CATS - 1, prefs.getInt("cat", 0)));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            for (int c = 0; c < CATS; c++) {
                int n = Items.ITEMS[c].length;
                stars[c] = new boolean[n];
                previews[c] = new Path[n];
                for (int i = 0; i < n; i++) {
                    stars[c][i] = prefs.getBoolean("st_" + c + "_" + i + (baby ? "_baby" : ""), false);
                    if (stars[c][i]) starCount++;
                    Path p = new Path();
                    for (float[] st : Items.ITEMS[c][i]) {
                        p.moveTo(st[0], st[1]);
                        for (int k = 2; k + 1 < st.length; k += 2) p.lineTo(st[k], st[k + 1]);
                    }
                    previews[c][i] = p;
                }
            }
            shownStars = starCount;
            sel = Math.max(0, Math.min(Items.ITEMS[cat].length - 1, prefs.getInt("sel", 0)));
            for (int i = 0; i < 16; i++) thumbK[i] = 1;
            for (int i = 0; i < 10; i++) {
                double a = Math.PI / 5 * i - Math.PI / 2;
                float r = i % 2 == 0 ? 1f : 0.45f;
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
            arrow.moveTo(1, 0); arrow.lineTo(-0.6f, -0.75f); arrow.lineTo(-0.25f, 0); arrow.lineTo(-0.6f, 0.75f); arrow.close();
            setFocusable(true);
        }

        private int totalItems() { int n = 0; for (int c = 0; c < CATS; c++) n += Items.ITEMS[c].length; return n; }

        // ------------------------------------------------------------ 描线

        private void openItem(int c, int i) {
            ci = c; ii = i;
            float[][] src = Items.ITEMS[c][i];
            pts = new float[src.length][];
            full = new Path[src.length];
            for (int k = 0; k < src.length; k++) {
                float[] s0 = src[k], p = new float[s0.length];
                for (int q = 0; q < s0.length; q += 2) { p[q] = BX + s0[q] * BS; p[q + 1] = BY + s0[q + 1] * BS; }
                pts[k] = p;
                Path fp = new Path();
                fp.moveTo(p[0], p[1]);
                for (int q = 2; q + 1 < p.length; q += 2) fp.lineTo(p[q], p[q + 1]);
                full[k] = fp;
            }
            strokeIdx = 0; prog = 0; shown = 0; ticks = 0;
            celebrateT = 9; strokeFlashT = 9; starFlyT = 9;
            bits.clear();
            demoT = -0.5f;      // 进来先示范一遍笔顺
            idleT = 0;
            state = TRACE;
            enterT = 0;
            prefs.edit().putInt("cat", c).putInt("sel", i).apply();
            sound(Sfx.OPEN);
        }

        private int pointCount(int k) { return pts[k].length / 2; }

        private float demoLen(int k) { return 0.7f + pointCount(k) / 90f; }

        private float demoTotal() { float t = 0; for (int k = 0; k < pts.length; k++) t += demoLen(k) + 0.25f; return t; }

        private void startDemo() { demoT = 0; idleT = 0; sound(Sfx.DEMO); }

        private void traceStep(float dt) {
            if (strokeIdx >= pts.length) return;
            float[] p = pts[strokeIdx];
            int n = p.length / 2;
            int cur = (int) prog;
            // 宝宝模式：按住 OK，画笔自己沿着线往前走；靠近线时轻轻吸过去
            if (baby) {
                int ahead = Math.min(n - 1, cur + 4);
                float tx = p[2 * ahead], ty = p[2 * ahead + 1];
                float dx = tx - cx, dy = ty - cy, d = (float) Math.sqrt(dx * dx + dy * dy);
                if (okHeld) {
                    float sp = Math.min(d, 230 * dt);
                    if (d > 0.01f) { cx += dx / d * sp; cy += dy / d * sp; }
                    vx = vy = 0;
                } else if ((left || right || up || down || stickX != 0 || stickY != 0) && d < tol * 2.4f) {
                    cx += dx * Math.min(1, dt * 3.5f);
                    cy += dy * Math.min(1, dt * 3.5f);
                }
            }
            // 往前找：窗口内离画笔够近的最远那个点（不能一下跳过一大段）
            int look = (int) (tol * 1.5f / (Items.STEP * BS)) + 2;
            int best = -1;
            for (int j = cur; j < Math.min(n, cur + look + 1); j++) {
                float dx = cx - p[2 * j], dy = cy - p[2 * j + 1];
                if (dx * dx + dy * dy < tol * tol) best = j;
            }
            if (best > prog) {
                prog = best;
                int tk = (int) (prog * 8 / Math.max(1, n - 1));
                if (tk > ticks) { ticks = tk; sound(Sfx.TICK); }
                idleT = 0;
            }
            if (prog >= n - 1) {   // 这一笔描完
                strokeFlashT = 0;
                burst(p[2 * n - 2], p[2 * n - 1], 12, STROKE_COLORS[strokeIdx % STROKE_COLORS.length], false);
                strokeIdx++;
                prog = 0; shown = 0; ticks = 0;
                if (strokeIdx >= pts.length) finishItem();
                else sound(Sfx.STROKE);
            }
        }

        private void finishItem() {
            celebrateT = 0;
            starFlyT = 0;
            if (!stars[ci][ii]) {
                stars[ci][ii] = true;
                starCount++;
                prefs.edit().putBoolean("st_" + ci + "_" + ii + (baby ? "_baby" : ""), true).apply();
            }
            for (int i = 0; i < 70; i++) {
                Bit b = new Bit();
                b.x = random.nextFloat() * W; b.y = -20 - random.nextFloat() * 300;
                b.vx = (random.nextFloat() - 0.5f) * 160; b.vy = 150 + random.nextFloat() * 220;
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 500;
                b.max = b.life = 3.2f; b.color = STROKE_COLORS[random.nextInt(STROKE_COLORS.length)];
                bits.add(b);
            }
            sound(Sfx.STAR);
        }

        private void burst(float x, float y, int n, int col, boolean bigStars) {
            for (int i = 0; i < n; i++) {
                Bit b = new Bit();
                double a = random.nextDouble() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 250;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.rot = random.nextFloat() * 360; b.vr = 300;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f;
                b.color = i % 2 == 0 ? col : Color.rgb(255, 235, 59);
                b.star = true;
                bits.add(b);
            }
        }

        private void stepItem(int d) {
            int n = Items.ITEMS[ci].length;
            int ni = ii + d, nc = ci;
            if (ni >= n) { nc = (ci + 1) % CATS; ni = 0; }
            if (ni < 0) { nc = (ci + CATS - 1) % CATS; ni = Items.ITEMS[nc].length - 1; }
            openItem(nc, ni);
        }

        void onLeave() {
            hidden = true;
            left = right = up = down = okHeld = false; stickX = stickY = 0;
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        boolean analog() { return state == TRACE; }

        void stick(float x, float y) {
            stickX = Math.abs(x) > 0.15f ? x : 0;
            stickY = Math.abs(y) > 0.15f ? y : 0;
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == TRACE) {
                state = MENU; menuSel = 0; cardT = 0;
                left = right = up = down = okHeld = false; stickX = stickY = 0;
                sound(Sfx.CLICK);
                return false;
            }
            if (state == DONE) { state = GALLERY; galleryT = 0; cat = ci; sel = ii; onTabs = false; sound(Sfx.CLICK); return false; }
            return true;   // 画册或菜单卡片上再按返回：退出
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        private int hitBtn() {
            for (int i = 0; i < 3; i++) {
                float dx = cx - BTN_X[i], dy = cy - BTN_Y[i], r = BTN_R[i] * (baby ? 1.3f : 1.1f);
                if (dx * dx + dy * dy < r * r) return i;
            }
            return -1;
        }

        private boolean toggleSound(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_UP) {
                musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply();
                if (music != null) { if (musicOn) music.resume(); else music.pause(); }
                sound(Sfx.CLICK); return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
            }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == TRACE) {
                boolean dir = k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT;
                if (dir && demoT >= 0.3f && celebrateT > 8) demoT = -1;   // 一动画笔就不看示范了
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: left = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: right = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP: up = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: down = true; return true;
                    case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_BUTTON_X: case KeyEvent.KEYCODE_BUTTON_Y:
                        if (repeat == 0 && celebrateT > 8) startDemo();
                        return true;
                }
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    okHeld = true;
                    int b = hitBtn();
                    if (b >= 0 && celebrateT > 8) {
                        btnK[b] = 1.3f;
                        if (b == BTN_PREV) stepItem(-1);
                        else if (b == BTN_NEXT) stepItem(1);
                        else startDemo();
                    } else if (demoT >= 0) demoT = -1;
                    return true;
                }
                return false;
            }
            if (repeat > 0 && !(k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT)) return true;
            if (state == GALLERY) {
                int n = Items.ITEMS[cat].length;
                if (onTabs) {
                    switch (k) {
                        case KeyEvent.KEYCODE_DPAD_LEFT: cat = (cat + CATS - 1) % CATS; sel = 0; galleryT = 0.4f; sound(Sfx.MOVE); return true;
                        case KeyEvent.KEYCODE_DPAD_RIGHT: cat = (cat + 1) % CATS; sel = 0; galleryT = 0.4f; sound(Sfx.MOVE); return true;
                        case KeyEvent.KEYCODE_DPAD_DOWN: onTabs = false; sound(Sfx.MOVE); return true;
                        case KeyEvent.KEYCODE_DPAD_UP: return true;
                    }
                    if (isOk(k)) { onTabs = false; sound(Sfx.CLICK); return true; }
                    return false;
                }
                int r = sel / 8, c = sel % 8;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(7, c + 1); break;
                    case KeyEvent.KEYCODE_DPAD_UP: if (r == 0) { onTabs = true; sound(Sfx.MOVE); return true; } r--; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r++; break;
                    default:
                        if (isOk(k)) { openItem(cat, sel); return true; }
                        return false;
                }
                int ns = Math.min(n - 1, r * 8 + c);
                if (r * 8 > n - 1) ns = sel;
                if (ns != sel) { sel = ns; sound(Sfx.MOVE); }
                return true;
            }
            if (state == DONE) {
                if (toggleSound(k)) return true;
                if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) { doneSel = 1 - doneSel; sound(Sfx.MOVE); return true; }
                if (isOk(k)) { if (doneSel == 0) stepItem(1); else openItem(ci, ii); return true; }
                return false;
            }
            // MENU
            if (toggleSound(k)) return true;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: menuSel = (menuSel + 2) % 3; sound(Sfx.MOVE); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: menuSel = (menuSel + 1) % 3; sound(Sfx.MOVE); return true;
            }
            if (isOk(k)) {
                if (menuSel == 0) { state = TRACE; sound(Sfx.CLICK); }
                else if (menuSel == 1) openItem(ci, ii);
                else { state = GALLERY; galleryT = 0; cat = ci; sel = ii; onTabs = false; sound(Sfx.CLICK); }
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
            time += dt;
            galleryT += dt; enterT = Math.min(1, enterT + dt / 0.45f); cardT = Math.min(1, cardT + dt / 0.38f);
            strokeFlashT += dt; starPulse += dt;
            for (int i = 0; i < 16; i++) thumbK[i] += ((state == GALLERY && !onTabs && i == sel ? 1.1f : 1f) - thumbK[i]) * Math.min(1, dt * 12);
            tabK0 += ((onTabs ? 1.1f : 1f) - tabK0) * Math.min(1, dt * 12);
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                if (b.star) { b.vx *= 1 - Math.min(1, dt * 3); b.vy = b.vy * (1 - Math.min(1, dt * 3)) + 160 * dt; }
                else b.vx += (float) Math.sin(time * 3 + b.rot) * 40 * dt;
                if (b.life <= 0 || b.y > H + 40) bits.remove(i);
            }
            // HUD 上的星星数：飞过去的星星到了才加，加的时候轻轻弹一下
            if (starFlyT < 9) {
                starFlyT += dt;
                if (starFlyT >= 1.1f && shownStars < starCount) { shownStars = starCount; starPulse = 0; starFlyT = 9; }
            }
            if (state == GALLERY) shownStars = starCount;
            if (state != TRACE) return;
            int hover = hitBtn();
            for (int i = 0; i < 3; i++) btnK[i] += ((i == hover ? 1.15f : 1f) - btnK[i]) * Math.min(1, dt * 12);
            if (celebrateT < 9) {
                celebrateT += dt;
                if (celebrateT > 1.9f) { state = DONE; doneSel = 0; cardT = 0; celebrateT = 9; }
            }
            if (demoT > -1) {
                demoT += dt;
                if (demoT > demoTotal() + 0.4f) demoT = -1;
            }
            // 画笔：按住方向键越走越快，松开后滑一小段停下
            boolean moving = left || right || up || down;
            holdT = moving ? holdT + dt : 0;
            float sp = (baby ? 360 : 440) + Math.min(1, holdT / 1.0f) * (baby ? 260 : 420);
            float maxStick = baby ? 640 : 900;
            float tx = ((right ? 1 : 0) - (left ? 1 : 0)) * sp + stickX * maxStick;
            float ty = ((down ? 1 : 0) - (up ? 1 : 0)) * sp + stickY * maxStick;
            vx += (tx - vx) * Math.min(1, dt * 8);
            vy += (ty - vy) * Math.min(1, dt * 8);
            cx = Math.max(20, Math.min(W - 20, cx + vx * dt));
            cy = Math.max(20, Math.min(H - 20, cy + vy * dt));
            if (demoT < 0 && celebrateT > 8) {
                traceStep(dt);
                idleT += dt;
                if (idleT > 9 && strokeIdx < pts.length) startDemo();   // 好久没动：再示范一次
            }
            shown += (prog - shown) * Math.min(1, dt * 14);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }

        private static int withAlpha(int col, int a) { return (col & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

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
                bgShader = new LinearGradient(0, 0, w, h, new int[]{Color.rgb(232, 245, 233), Color.rgb(255, 249, 196), Color.rgb(225, 245, 254)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bgShader);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            if (state == GALLERY) drawGallery(c);
            else {
                drawTrace(c);
                if (state == DONE) drawDone(c, w, h);
                if (state == MENU) drawMenu(c, w, h);
            }
            drawHud(c);
        }

        private void drawHud(Canvas c) {
            float size = 34 * s, cyy = Y(48), lx = X(36);
            text.setTextSize(size);
            text.setFontFeatureSettings("tnum");
            int total = totalItems();
            String str = "⭐ " + Math.round(shownStars) + "/" + total;
            float pw = Math.max(text.measureText("⭐ 88/88"), text.measureText(str)) + size * 1.4f, ph = size * 1.7f;
            float k = starPulse < 0.35f ? 1 + 0.08f * (float) Math.sin(starPulse / 0.35f * Math.PI) : 1;
            c.save();
            c.scale(k, k, lx + pw / 2, cyy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(lx, cyy - ph / 2, lx + pw, cyy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(Color.rgb(255, 236, 130));
            c.drawText(str, lx + size * 0.7f, cyy + size * 0.36f, text);
            c.restore();
            if (baby) {
                String bs = "👶 宝宝模式";
                float bw = text.measureText(bs) + size * 1.4f, bl = lx + pw + size * 0.6f;
                paint.setColor(Color.argb(90, 0, 0, 0));
                rect.set(bl, cyy - ph / 2, bl + bw, cyy + ph / 2);
                c.drawRoundRect(rect, ph / 2, ph / 2, paint);
                text.setColor(Color.rgb(255, 205, 210));
                c.drawText(bs, bl + size * 0.7f, cyy + size * 0.36f, text);
            }
            text.setFontFeatureSettings(null);
            text.setTextAlign(Paint.Align.CENTER);
        }

        private void drawPreview(Canvas c, Path p, float l, float t, float size, int col, float width) {
            c.save();
            c.translate(X(l), Y(t));
            c.scale(size * s / 100f, size * s / 100f);
            line.setColor(col);
            line.setStrokeWidth(width);
            c.drawPath(p, line);
            c.restore();
        }

        private void drawGallery(Canvas c) {
            float head = easeOutCubic(Math.min(1, galleryT / 0.5f));
            text.setTextAlign(Paint.Align.CENTER);
            // 分类栏
            float tabW = 250, tabH = 84, tabY = 120;
            for (int i = 0; i < CATS; i++) {
                float tx = W / 2 + (i - 1.5f) * (tabW + 30);
                boolean on = i == cat;
                float k = on && onTabs ? tabK0 : 1;
                c.save();
                c.scale(k, k, X(tx), Y(tabY));
                paint.setColor(on ? Color.rgb(67, 160, 71) : Color.argb(60, 67, 160, 71));
                rect.set(X(tx - tabW / 2), Y(tabY - tabH / 2), X(tx + tabW / 2), Y(tabY + tabH / 2));
                c.drawRoundRect(rect, tabH / 2 * s, tabH / 2 * s, paint);
                if (on && onTabs) {
                    line.setColor(Color.argb((int) (160 + 80 * Math.sin(time * 4)), 255, 193, 7));
                    line.setStrokeWidth(6 * s);
                    c.drawRoundRect(rect, tabH / 2 * s, tabH / 2 * s, line);
                }
                // 小图标：该类第一个东西的轮廓
                drawPreview(c, previews[i][i == 2 ? 7 : i == 1 ? 3 : 1], tx - tabW / 2 + 22, tabY - 28, 56, on ? Color.WHITE : Color.rgb(46, 125, 50), 9);
                text.setTextSize(38 * s);
                text.setColor(on ? Color.WHITE : Color.rgb(46, 125, 50));
                c.drawText(Items.CAT_NAMES[i], X(tx + 30), Y(tabY + 14), text);
                int got = 0;
                for (boolean b : stars[i]) if (b) got++;
                c.restore();
                if (got == stars[i].length) { text.setTextSize(32 * s); c.drawText("⭐", X(tx + tabW / 2 - 8), Y(tabY - 30), text); }
            }
            // 格子
            int n = Items.ITEMS[cat].length;
            float tw = 160, th = 200, gap = 22;
            float rowW = Math.min(8, n) * tw + (Math.min(8, n) - 1) * gap;
            for (int i = 0; i < n; i++) {
                float a = Math.max(0, Math.min(1, (galleryT - 0.04f * i) / 0.45f));
                if (a <= 0) continue;
                float e = easeOutBack(a);
                int r = i / 8, col = i % 8;
                float l = (W - rowW) / 2 + col * (tw + gap), t = 230 + r * (th + 50) + (1 - e) * 80;
                boolean selected = !onTabs && i == sel;
                c.save();
                c.scale(thumbK[i], thumbK[i], X(l + tw / 2), Y(t + th / 2));
                if (selected) {
                    paint.setColor(Color.argb((int) (140 + 60 * Math.sin(time * 3)), 255, 193, 7));
                    rect.set(X(l - 10), Y(t - 10), X(l + tw + 10), Y(t + th + 10));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                }
                paint.setColor(Color.argb(40, 0, 0, 0));
                rect.set(X(l + 5), Y(t + 8), X(l + tw + 5), Y(t + th + 8));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                paint.setColor(Color.WHITE);
                rect.set(X(l), Y(t), X(l + tw), Y(t + th));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                boolean got = stars[cat][i];
                drawPreview(c, previews[cat][i], l + 15, t + 12, tw - 30, got ? STROKE_COLORS[i % STROKE_COLORS.length] : Color.rgb(176, 190, 197), got ? 9 : 6);
                if (got) { text.setTextSize(40 * s); c.drawText("⭐", X(l + tw / 2), Y(t + th - 14), text); }
                else {
                    paint.setColor(Color.rgb(224, 224, 224));
                    c.save(); c.translate(X(l + tw / 2), Y(t + th - 28)); c.scale(16 * s, 16 * s); c.drawPath(star, paint); c.restore();
                }
                c.restore();
            }
            text.setTextSize(30 * s);
            text.setColor(withAlpha(Color.rgb(46, 125, 50), (int) (190 * head)));
            c.drawText("方向键选 · OK 开始描 · ▲ 到上面换种类", X(W / 2), Y(870), text);
        }

        private void drawTrace(Canvas c) {
            float e = easeOutBack(enterT);
            float k = 0.85f + 0.15f * e;
            c.save();
            c.scale(k, k, X(BX + 380), Y(BY + 380));
            // 描字板
            paint.setColor(Color.argb(45, 0, 0, 0));
            rect.set(X(BX - 30 + 8), Y(BY - 30 + 12), X(BX + 790 + 8), Y(BY + 790 + 12));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(BX - 30), Y(BY - 30), X(BX + 790), Y(BY + 790));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
            if (ci == 2) {   // 汉字：浅红色田字格 + 米字虚线
                line.setColor(Color.argb(70, 229, 115, 115));
                line.setStrokeWidth(3 * s);
                c.drawRect(X(BX), Y(BY), X(BX + 760), Y(BY + 760), line);
                line.setStrokeWidth(2 * s);
                for (int q = 0; q < 20; q++) {
                    float a0 = q / 20f, a1 = (q + 0.5f) / 20f;
                    c.drawLine(X(BX + 380), Y(BY + 760 * a0), X(BX + 380), Y(BY + 760 * a1), line);
                    c.drawLine(X(BX + 760 * a0), Y(BY + 380), X(BX + 760 * a1), Y(BY + 380), line);
                    c.drawLine(X(BX + 760 * a0), Y(BY + 760 * a0), X(BX + 760 * a1), Y(BY + 760 * a1), line);
                    c.drawLine(X(BX + 760 * a0), Y(BY + 760 - 760 * a0), X(BX + 760 * a1), Y(BY + 760 - 760 * a1), line);
                }
            }
            float sw = baby ? 40 : 30;   // 描出来的线有多粗
            // 已经描完的笔：实心彩色
            for (int st = 0; st < Math.min(strokeIdx, pts.length); st++) {
                int col = STROKE_COLORS[st % STROKE_COLORS.length];
                float fk = st == strokeIdx - 1 && strokeFlashT < 0.5f ? 1 + 0.35f * (1 - easeOutCubic(strokeFlashT / 0.5f)) : 1;
                drawWorldPath(c, full[st], col, sw * fk);
            }
            // 还没描的笔：一颗颗圆点组成的虚线
            for (int st = strokeIdx; st < pts.length; st++) {
                float[] p = pts[st];
                paint.setColor(st == strokeIdx ? Color.rgb(144, 164, 174) : Color.rgb(207, 216, 220));
                float r = (st == strokeIdx ? 9 : 7) * s;
                for (int q = 0; q < p.length; q += 6) c.drawCircle(X(p[q]), Y(p[q + 1]), r, paint);
                c.drawCircle(X(p[p.length - 2]), Y(p[p.length - 1]), r, paint);
            }
            // 正在描的这一笔：已经走过的部分填上颜色
            if (strokeIdx < pts.length && demoT < 0) {
                float[] p = pts[strokeIdx];
                int col = STROKE_COLORS[strokeIdx % STROKE_COLORS.length];
                int m = Math.min(p.length / 2, (int) shown + 1);
                if (shown > 0.3f) {
                    buildPath(p, m, shown);
                    drawWorldPath(c, path, col, sw);
                }
                // 起点（呼吸的绿圈 + 笔顺数字）、终点小旗、方向箭头
                drawStrokeBadges(c);
                drawGuideArrow(c, p, col);
            } else if (strokeIdx < pts.length) drawStrokeBadges(c);
            if (demoT >= 0) drawDemo(c);
            c.restore();

            // 两边的大按钮
            float slide = 1 - easeOutCubic(enterT);
            drawBtn(c, BTN_PREV, -slide * 300);
            drawBtn(c, BTN_NEXT, slide * 300);
            drawBtn(c, BTN_DEMO, slide * 300);
            // 左上：完成的样子（小图）
            paint.setColor(Color.argb(170, 255, 255, 255));
            rect.set(X(110), Y(170), X(320), Y(380));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            drawPreview(c, previews[ci][ii], 125, 185, 180, stars[ci][ii] ? Color.rgb(255, 179, 0) : Color.rgb(120, 144, 156), 7);
            if (stars[ci][ii]) {
                paint.setColor(Color.rgb(255, 202, 40));
                c.save(); c.translate(X(300), Y(185)); c.rotate(time * 30); c.scale(26 * s, 26 * s); c.drawPath(star, paint); c.restore();
            }
            // 笔数进度：一排小圆点
            int ns = pts.length;
            for (int q = 0; q < ns; q++) {
                float dx = 215 + (q - (ns - 1) / 2f) * 34;
                boolean doneQ = q < strokeIdx, curQ = q == strokeIdx;
                paint.setColor(doneQ ? STROKE_COLORS[q % STROKE_COLORS.length] : curQ ? Color.rgb(144, 164, 174) : Color.rgb(207, 216, 220));
                float rr = curQ ? 12 + 2 * (float) Math.sin(time * 5) : 11;
                c.drawCircle(X(dx), Y(410), rr * s, paint);
            }

            for (Bit b : bits) {
                float a = Math.min(1, b.life / (b.star ? b.max : 1));
                paint.setColor(withAlpha(b.color, (int) (255 * a)));
                c.save();
                c.translate(X(b.x), Y(b.y));
                c.rotate(b.rot);
                if (b.star) { c.scale(11 * s * (0.5f + a), 11 * s * (0.5f + a)); c.drawPath(star, paint); }
                else c.drawRect(-9 * s, -5 * s, 9 * s, 5 * s, paint);
                c.restore();
            }
            if (starFlyT < 1.1f) {   // 大星星：先在描字板中间弹出来，再飞到左上角的星星胶囊里
                float t = starFlyT;
                float popK = easeOutBack(Math.min(1, t / 0.35f));
                float fly = t < 0.45f ? 0 : easeInOutCubic(Math.min(1, (t - 0.45f) / 0.65f));
                float sx = BX + 380, sy = BY + 380, ex = 70, ey = 48;
                float x = sx + (ex - sx) * fly, y = sy + (ey - sy) * fly - (float) Math.sin(fly * Math.PI) * 120;
                float size = (150 * popK) * (1 - 0.8f * fly);
                paint.setColor(Color.argb(90, 255, 160, 0));
                c.save(); c.translate(X(x), Y(y)); c.rotate(t * 200); c.scale(size * 1.25f * s, size * 1.25f * s); c.drawPath(star, paint); c.restore();
                paint.setColor(Color.rgb(255, 202, 40));
                c.save(); c.translate(X(x), Y(y)); c.rotate(t * 200); c.scale(size * s, size * s); c.drawPath(star, paint); c.restore();
            }
            if (state == TRACE && celebrateT > 8) drawCursor(c);
        }

        private void buildPath(float[] p, int m, float frac) {
            path.rewind();
            path.moveTo(p[0], p[1]);
            for (int q = 1; q < m; q++) path.lineTo(p[2 * q], p[2 * q + 1]);
            int i0 = (int) frac;
            if (i0 + 1 < p.length / 2) {   // 最后一小段按小数部分插值，填色平滑
                float f = frac - i0;
                path.lineTo(p[2 * i0] + (p[2 * i0 + 2] - p[2 * i0]) * f, p[2 * i0 + 1] + (p[2 * i0 + 3] - p[2 * i0 + 1]) * f);
            }
        }

        private void drawWorldPath(Canvas c, Path p, int col, float width) {
            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            line.setColor(withAlpha(col, 60));
            line.setStrokeWidth(width * 1.5f);
            c.drawPath(p, line);
            line.setColor(col);
            line.setStrokeWidth(width);
            c.drawPath(p, line);
            line.setColor(Color.argb(70, 255, 255, 255));
            line.setStrokeWidth(width * 0.3f);
            c.drawPath(p, line);
            c.restore();
        }

        private void drawStrokeBadges(Canvas c) {
            // 后面几笔的起点：灰色小数字（笔顺）
            text.setTextAlign(Paint.Align.CENTER);
            for (int st = pts.length - 1; st >= strokeIdx; st--) {
                float[] p = pts[st];
                boolean cur = st == strokeIdx;
                float r = cur ? 30 : 22;
                if (cur && prog < 1) r *= 1 + 0.12f * (float) Math.sin(time * 5);
                if (cur && prog >= 1) continue;
                paint.setColor(cur ? Color.rgb(102, 187, 106) : Color.argb(200, 176, 190, 197));
                c.drawCircle(X(p[0]), Y(p[1]), r * s, paint);
                if (pts.length > 1 || !cur) {
                    text.setTextSize((cur ? 34 : 26) * s);
                    text.setColor(Color.WHITE);
                    c.drawText(String.valueOf(st + 1), X(p[0]), Y(p[1]) + (cur ? 12 : 9) * s, text);
                } else {
                    paint.setColor(Color.WHITE);
                    c.drawCircle(X(p[0]), Y(p[1]), 10 * s, paint);
                }
            }
            if (strokeIdx < pts.length) {   // 终点：一面小旗
                float[] p = pts[strokeIdx];
                float ex = p[p.length - 2], ey = p[p.length - 1];
                line.setColor(Color.rgb(121, 85, 72)); line.setStrokeWidth(5 * s);
                c.drawLine(X(ex), Y(ey), X(ex), Y(ey - 54), line);
                float wave = (float) Math.sin(time * 6) * 4;
                path.rewind();
                path.moveTo(X(ex), Y(ey - 54)); path.lineTo(X(ex + 36), Y(ey - 44 + wave)); path.lineTo(X(ex), Y(ey - 32));
                path.close();
                paint.setColor(Color.rgb(239, 83, 80));
                c.drawPath(path, paint);
            }
        }

        /** 当前位置前面一点：一个往前顶的箭头，告诉小朋友往哪走。离起点太远时，再从画笔画一串小点指过去。 */
        private void drawGuideArrow(Canvas c, float[] p, int col) {
            int n = p.length / 2;
            int i0 = Math.min(n - 1, (int) shown + 6), i1 = Math.min(n - 1, i0 + 4);
            if (i1 == i0) i0 = Math.max(0, i1 - 4);
            float ax = p[2 * i0], ay = p[2 * i0 + 1];
            float dx = p[2 * i1] - p[2 * i0], dy = p[2 * i1 + 1] - p[2 * i0 + 1];
            float ang = (float) Math.toDegrees(Math.atan2(dy, dx));
            float bob = (float) (0.5 + 0.5 * Math.sin(time * 6)) * 14;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len > 0.01f) { ax += dx / len * bob; ay += dy / len * bob; }
            c.save();
            c.translate(X(ax), Y(ay));
            c.rotate(ang);
            c.scale(34 * s, 34 * s);
            paint.setColor(Color.WHITE);
            c.save(); c.scale(1.3f, 1.3f); c.drawPath(arrow, paint); c.restore();
            paint.setColor(col);
            c.drawPath(arrow, paint);
            c.restore();
            // 画笔离当前位置太远：画一串往那边去的小点
            int ti = Math.min(n - 1, (int) prog);
            float gx = p[2 * ti] - cx, gy = p[2 * ti + 1] - cy, gd = (float) Math.sqrt(gx * gx + gy * gy);
            if (gd > tol * 2.5f) {
                paint.setColor(withAlpha(Color.rgb(102, 187, 106), 170));
                float phase = (time * 1.6f) % 1f;
                for (int q = 0; q < 6; q++) {
                    float f = (q + phase) / 6f * 0.8f + 0.1f;
                    float a = (float) Math.sin(f * Math.PI);
                    paint.setAlpha((int) (200 * a));
                    c.drawCircle(X(cx + gx * f), Y(cy + gy * f), (6 + 4 * a) * s, paint);
                }
            }
        }

        private void drawDemo(Canvas c) {
            float t = demoT;
            if (t < 0) return;
            int sw = baby ? 40 : 30;
            for (int st = 0; st < pts.length; st++) {
                float len = demoLen(st);
                float[] p = pts[st];
                int n = p.length / 2;
                int col = STROKE_COLORS[st % STROKE_COLORS.length];
                if (t >= len + 0.25f) {   // 已经示范过的笔：淡淡的颜色留着
                    drawWorldPathAlpha(c, full[st], col, sw, 110);
                    t -= len + 0.25f;
                    continue;
                }
                float f = easeInOutCubic(Math.min(1, t / len)) * (n - 1);
                int m = Math.min(n, (int) f + 1);
                buildPath(p, m, f);
                drawWorldPathAlpha(c, path, col, sw, 150);
                int i0 = Math.min(n - 1, (int) f);
                float fr = f - i0;
                float bx = p[2 * i0], by = p[2 * i0 + 1];
                if (i0 + 1 < n) { bx += (p[2 * i0 + 2] - bx) * fr; by += (p[2 * i0 + 3] - by) * fr; }
                // 发光的小球 + 笔顺数字
                float pulse = 1 + 0.1f * (float) Math.sin(time * 10);
                paint.setColor(withAlpha(col, 80));
                c.drawCircle(X(bx), Y(by), 40 * s * pulse, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(X(bx), Y(by), 24 * s, paint);
                paint.setColor(col);
                c.drawCircle(X(bx), Y(by), 17 * s, paint);
                text.setTextSize(34 * s);
                text.setColor(col);
                float bk = easeOutBack(Math.min(1, t / 0.3f));
                c.save();
                c.scale(bk, bk, X(p[0]), Y(p[1] - 48));
                paint.setColor(Color.WHITE);
                c.drawCircle(X(p[0]), Y(p[1] - 48), 24 * s, paint);
                c.drawText(String.valueOf(st + 1), X(p[0]), Y(p[1] - 36), text);
                c.restore();
                break;
            }
            // 「看」的小标记
            text.setTextSize(40 * s);
            c.drawText("👀", X(BX + 720), Y(BY + 30), text);
        }

        private void drawWorldPathAlpha(Canvas c, Path p, int col, float width, int a) {
            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            line.setColor(withAlpha(col, a));
            line.setStrokeWidth(width);
            c.drawPath(p, line);
            c.restore();
        }

        private void drawBtn(Canvas c, int b, float dx) {
            float x = BTN_X[b] + dx, y = BTN_Y[b], r = BTN_R[b], k = btnK[b];
            c.save();
            c.translate(X(x), Y(y));
            c.scale(k * s, k * s);
            paint.setColor(Color.argb(40, 0, 0, 0));
            c.drawCircle(4, 7, r, paint);
            paint.setColor(b == BTN_DEMO ? Color.rgb(255, 202, 40) : Color.rgb(102, 187, 106));
            c.drawCircle(0, 0, r, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            c.drawCircle(-r * 0.3f, -r * 0.35f, r * 0.3f, paint);
            if (b == BTN_DEMO) {
                text.setTextSize(r * 0.9f);
                c.drawText("👀", 0, r * 0.32f, text);
            } else {
                paint.setColor(Color.WHITE);
                c.save();
                if (b == BTN_PREV) c.scale(-1, 1);
                c.translate(r * 0.08f, 0);
                c.scale(r * 0.5f, r * 0.5f);
                path.rewind();
                path.moveTo(-0.6f, -0.8f); path.lineTo(0.8f, 0); path.lineTo(-0.6f, 0.8f); path.close();
                c.drawPath(path, paint);
                c.restore();
            }
            c.restore();
        }

        private void drawCursor(Canvas c) {
            float x = X(cx), y = Y(cy);
            boolean onLine = false;
            if (strokeIdx < pts.length) {
                float[] p = pts[strokeIdx];
                int q = Math.min(p.length / 2 - 1, (int) prog);
                float dx = cx - p[2 * q], dy = cy - p[2 * q + 1];
                onLine = dx * dx + dy * dy < tol * tol * 1.4f;
            }
            int col = strokeIdx < pts.length ? STROKE_COLORS[strokeIdx % STROKE_COLORS.length] : Color.rgb(255, 202, 40);
            // 容差圈：在线上时变成彩色
            line.setStrokeWidth(4 * s);
            line.setColor(onLine ? withAlpha(col, 200) : Color.argb(110, 96, 125, 139));
            c.drawCircle(x, y, tol * 0.55f * s, line);
            paint.setColor(col);
            c.drawCircle(x, y, 9 * s, paint);
            // 铅笔
            c.save();
            c.translate(x, y);
            c.scale(s, s);
            c.rotate(-40);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(34, -8, 134, 16); c.drawRoundRect(rect, 6, 6, paint);
            path.rewind();
            path.moveTo(10, 0); path.lineTo(32, -12); path.lineTo(32, 12); path.close();
            paint.setColor(Color.rgb(255, 224, 178));
            c.drawPath(path, paint);
            path.rewind();
            path.moveTo(10, 0); path.lineTo(17, -4); path.lineTo(17, 4); path.close();
            paint.setColor(col);
            c.drawPath(path, paint);
            paint.setColor(col);
            rect.set(31, -12, 112, 12); c.drawRect(rect, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(31, -12, 112, -5); c.drawRect(rect, paint);
            paint.setColor(Color.rgb(176, 190, 197));
            rect.set(110, -12, 122, 12); c.drawRect(rect, paint);
            paint.setColor(Color.rgb(244, 143, 177));
            rect.set(120, -12, 136, 12); c.drawRoundRect(rect, 6, 6, paint);
            c.restore();
        }

        private void drawCardBase(Canvas c, int w, int h, float cw, float ch) {
            float t = cardT, e = easeOutBack(t);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float mx = w / 2f, my = h * 0.5f;
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, mx, my);
            paint.setColor(Color.argb(245, 255, 255, 255));
            rect.set(mx - cw / 2, my - ch / 2, mx + cw / 2, my + ch / 2);
            c.drawRoundRect(rect, h * 0.04f, h * 0.04f, paint);
        }

        private void drawItems(Canvas c, String[] items, int selIdx, float mx, float top, float cw, float ch) {
            int n = items.length;
            float iw = cw * (n == 2 ? 0.36f : 0.29f), ih = ch * 0.17f;
            for (int i = 0; i < n; i++) {
                float ix = mx + (i - (n - 1) / 2f) * iw * 1.12f;
                boolean on = i == selIdx;
                float kk = on ? 1 + 0.04f * (float) Math.sin(time * 5) : 1;
                c.save();
                c.scale(kk, kk, ix, top + ih / 2);
                paint.setColor(on ? Color.rgb(67, 160, 71) : Color.argb(45, 67, 160, 71));
                rect.set(ix - iw / 2, top, ix + iw / 2, top + ih);
                c.drawRoundRect(rect, ih / 2, ih / 2, paint);
                text.setTextSize(ih * 0.4f);
                text.setColor(on ? Color.WHITE : Color.rgb(46, 125, 50));
                c.drawText(items[i], ix, top + ih * 0.64f, text);
                c.restore();
            }
        }

        private void drawDone(Canvas c, int w, int h) {
            float cw = w * 0.5f, ch = h * 0.56f, mx = w / 2f, my = h * 0.5f;
            c.save();
            drawCardBase(c, w, h, cw, ch);
            float y = my - ch / 2;
            // 一排星星依次弹出
            for (int i = 0; i < 3; i++) {
                float pk = easeOutBack(Math.min(1, Math.max(0, (cardT - i * 0.15f) / 0.6f)));
                float sx = mx + (i - 1) * h * 0.13f, sy = y + ch * 0.2f - (i == 1 ? h * 0.025f : 0);
                paint.setColor(Color.rgb(255, 202, 40));
                c.save(); c.translate(sx, sy); c.rotate((float) Math.sin(time * 2 + i) * 8); c.scale(h * 0.055f * pk, h * 0.055f * pk); c.drawPath(star, paint); c.restore();
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(h * 0.07f);
            text.setColor(Color.rgb(46, 125, 50));
            c.drawText("描得真棒！", mx, y + ch * 0.43f, text);
            drawItems(c, new String[]{"▶ 下一个", "↻ 再描一次"}, doneSel, mx, y + ch * 0.53f, cw, ch);
            text.setTextSize(h * 0.028f);
            text.setColor(Color.argb(190, 46, 125, 50));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), mx, y + ch * 0.82f, text);
            c.drawText("◀ ▶ 选择 · OK 确定 · 返回 回到画册", mx, y + ch * 0.92f, text);
            c.restore();
        }

        private void drawMenu(Canvas c, int w, int h) {
            float cw = w * 0.52f, ch = h * 0.48f, mx = w / 2f, my = h * 0.5f;
            c.save();
            drawCardBase(c, w, h, cw, ch);
            float y = my - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(h * 0.075f);
            text.setColor(Color.rgb(46, 125, 50));
            c.drawText("休息一下", mx, y + ch * 0.22f, text);
            drawItems(c, new String[]{"✏️ 继续描", "↻ 重来", "🖼 选别的"}, menuSel, mx, y + ch * 0.38f, cw, ch);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(190, 46, 125, 50));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), mx, y + ch * 0.72f, text);
            c.drawText("◀ ▶ 选择 · OK 确定 · 再按 返回 退出", mx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
