package com.jack.tvdots;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;

/**
 * 连点画画：按 1、2、3……的顺序把点连起来，连完就变成一张彩色的小画，还会动起来。
 * 30 张原创图（星星、小鱼、小汽车、长颈鹿……），点数从 1～10 慢慢加到 1～50。
 * 方向键推着蜡笔走（按住加速、松开滑一小段停下），碰到下一个数字就自动连上；按 OK 蜡笔自己滑到下一个点。
 * 返回键打开暂停卡片。
 * 宝宝模式（KidCare.baby()）：只有前 15 张（最多 20 个点），下一个点一直在跳、有箭头指着，按住 OK 会一个接一个自动连。
 */
public class DotsActivity extends Activity {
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
            if (dir != padDir) {   // 摇杆是“按住”的：松开时也要告诉游戏
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final float K = 6.6f, BX = 470, BY = 158;          // 画框：0～100 的坐标 × K
        private static final int GALLERY = 0, PLAY = 1, PAUSE = 2, DONE = 3;
        private static final int COUNT = Pics.NAMES.length, COLS = 6;
        private static final float CARD_AT = 2.6f;
        private static final int HL = Color.rgb(255, 213, 79);

        static final class Deco { char t; float[] v; int color; }

        private final Deco[][] decos = new Deco[COUNT][];
        private final boolean[] done = new boolean[COUNT];
        private final float[] thumbK = new float[COUNT];
        private final Ui ui = new Ui();
        private final Toon mascot = new Toon();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path(), clip = new Path();
        private final DashPathEffect dash = new DashPathEffect(new float[]{2.2f, 2.2f}, 0);
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        // 宝宝模式：只有前 15 张、全部解锁、下一个点一直跳、蜡笔慢一点、碰到范围大一点
        private final boolean baby = KidCare.baby();
        private final String key = baby ? "_baby" : "";
        private final int count = baby ? 15 : COUNT;
        private final float speed = baby ? 70 : 88, snap = baby ? 7 : 5;

        private int state = GALLERY, sel, pic;
        private float time, galleryT, cardT, enterT, doneT, lockShakeT = 9;

        // 当前这张
        private float[] dots;
        private int n, next;
        private float[] labX, labY, dotPop, segT;
        private float fontU, cxU, cyU;
        private float px, py, vx, vy, crayonTilt;
        private final boolean[] hold = new boolean[4];
        private boolean gliding, okHeld;
        private float gx0, gy0, glideT, glideDur, idleT, closeT = -1;


        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("dots", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            // 吉祥物：拿着蜡笔的小画家
            mascot.hair = 0xFF6D4C41; mascot.shirt = 0xFFFF8A65; mascot.pants = 0xFF5C6BC0; mascot.shoes = 0xFF42A5F5;
            mascot.hairStyle = Toon.HAIR_BOB; mascot.hat = Toon.HAT_BEANIE; mascot.hatColor = 0xFFFFCA28;
            mascot.rebuild();
            mascot.hand = new Toon.Hand() {
                @Override public void draw(Canvas c, Paint p) {   // 小蜡笔：描边 + 笔身 + 高光
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Toon.OUTLINE);
                    c.drawRoundRect(-4, -11, 54, 11, 8, 8, p);
                    path.reset(); path.moveTo(50, -11); path.lineTo(72, 0); path.lineTo(50, 11); path.close();
                    c.drawPath(path, p);
                    p.setColor(0xFFFF7043);
                    c.drawRoundRect(0, -7, 50, 7, 5, 5, p);
                    path.reset(); path.moveTo(50, -7); path.lineTo(66, 0); path.lineTo(50, 7); path.close();
                    c.drawPath(path, p);
                    p.setColor(0xFFFFF176);
                    c.drawRect(14, -7, 22, 7, p);
                    p.setColor(Color.argb(110, 255, 255, 255));
                    c.drawRoundRect(4, -5, 46, -2, 2, 2, p);
                }
            };
            for (int i = 0; i < COUNT; i++) {
                done[i] = prefs.getBoolean("d" + i + key, false);
                thumbK[i] = 1;
                String[] ops = Pics.DECO[i].split("\\|");
                ArrayList<Deco> list = new ArrayList<>();
                for (String op : ops) {
                    String[] a = op.trim().split(" ");
                    if (a.length < 2) continue;
                    Deco d = new Deco();
                    d.t = a[0].charAt(0);
                    int nv = a.length - 1;
                    boolean hasColor = d.t == 'c' || d.t == 'o' || d.t == 'r' || d.t == 'l' || d.t == 't';
                    int colorAt = d.t == 'l' ? 5 : hasColor ? nv : -1;   // 线的颜色在第 5 个，后面是粗细
                    d.v = new float[nv];
                    for (int k = 0; k < nv; k++) {
                        if (k + 1 == colorAt) d.color = 0xFF000000 | Integer.parseInt(a[k + 1], 16);
                        else d.v[k] = Float.parseFloat(a[k + 1]);
                    }
                    list.add(d);
                }
                decos[i] = list.toArray(new Deco[0]);
            }
            sel = Math.max(0, Math.min(count - 1, prefs.getInt("sel" + key, 0)));
            setFocusable(true);
        }

        private boolean unlocked(int i) {
            return baby || i < 3 || done[i] || done[i - 1];
        }

        // ------------------------------------------------------------ 流程

        private void openPic(int i) {
            pic = i;
            dots = Pics.DOTS[i];
            n = dots.length / 2;
            next = 0;
            labX = new float[n]; labY = new float[n];
            dotPop = new float[n]; segT = new float[n];
            java.util.Arrays.fill(dotPop, -1); java.util.Arrays.fill(segT, -1);
            fontU = (n <= 12 ? 36 : n <= 20 ? 31 : n <= 30 ? 27 : n <= 40 ? 24 : 21) / K;
            float sx = 0, sy = 0;
            for (int k = 0; k < n; k++) { sx += dots[2 * k]; sy += dots[2 * k + 1]; }
            cxU = sx / n; cyU = sy / n;
            // 数字放在轮廓外侧：沿法线往外挪一点
            for (int k = 0; k < n; k++) {
                int a = (k + n - 1) % n, b = (k + 1) % n;
                float tx = dots[2 * b] - dots[2 * a], ty = dots[2 * b + 1] - dots[2 * a + 1];
                float len = (float) Math.sqrt(tx * tx + ty * ty);
                if (len < 0.001f) { tx = 1; ty = 0; len = 1; }
                float nx = ty / len, ny = -tx / len;
                float x = dots[2 * k], y = dots[2 * k + 1];
                if (inside(x + nx * 1.5f, y + ny * 1.5f)) { nx = -nx; ny = -ny; }
                float off = 2.6f + fontU * 0.62f;
                labX[k] = x + nx * off;
                labY[k] = y + ny * off + fontU * 0.36f;
            }
            // 蜡笔从画框左下角出发
            px = -6; py = 104; vx = vy = 0;
            java.util.Arrays.fill(hold, false);
            gliding = false; okHeld = false; idleT = 0; closeT = -1;
            ui.fx.clear();
            enterT = 0;
            state = PLAY;
            prefs.edit().putInt("sel" + key, i).apply();
            sound(Sfx.OPEN);
        }

        private boolean inside(float x, float y) {
            boolean in = false;
            for (int i = 0, j = n - 1; i < n; j = i++) {
                float xi = dots[2 * i], yi = dots[2 * i + 1], xj = dots[2 * j], yj = dots[2 * j + 1];
                if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) in = !in;
            }
            return in;
        }

        private void connect(int i) {
            dotPop[i] = 0;
            if (i > 0) segT[i] = 0;   // 第 i 段：从第 i-1 个点画到第 i 个点
            next = i + 1;
            idleT = 0;
            sound(Sfx.DOT);
            if (i > 0) sound(Sfx.LINE);
            sparks(dots[2 * i], dots[2 * i + 1], 6, Pics.COLOR[pic]);
            if (next >= n) { segT[0] = -0.3f; closeT = 0; }   // 最后一段：回到 1 号点（稍等一下再画）
        }

        private void startGlide() {
            if (gliding || next >= n || state != PLAY) return;
            gliding = true;
            gx0 = px; gy0 = py; glideT = 0;
            float dx = dots[2 * next] - px, dy = dots[2 * next + 1] - py;
            glideDur = 0.28f + (float) Math.sqrt(dx * dx + dy * dy) / 160f;
            vx = vy = 0;
            sound(Sfx.GLIDE);
        }

        private void finish() {
            state = DONE;
            doneT = 0;
            gliding = false;
            if (!done[pic]) { done[pic] = true; prefs.edit().putBoolean("d" + pic + key, true).apply(); }
        }

        private void nextPic() {
            sel = (pic + 1) % count;
            if (!unlocked(sel)) sel = pic;
            openPic(sel);
        }

        void onLeave() {
            hidden = true; okHeld = false;
            java.util.Arrays.fill(hold, false);
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        /** 连上一个点时冒的小星星（x、y 是画框坐标）。 */
        private void sparks(float x, float y, int cnt, int color) {
            float lum = (Color.red(color) * 0.3f + Color.green(color) * 0.59f + Color.blue(color) * 0.11f) / 255f;
            ui.fx.burst(UX(x), UY(y), lum > 0.85f ? HL : color, (cnt + 1) / 2, Ui.Fx.STAR);
        }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; okHeld = false; java.util.Arrays.fill(hold, false);
                sound(Sfx.CLICK); return false;
            }
            if (state == PAUSE || state == DONE) { state = GALLERY; galleryT = 0; sound(Sfx.CLICK); return false; }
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

        boolean keyUp(int k) {
            int d = dirOf(k);
            if (d >= 0) { hold[d] = false; return true; }
            if (isOk(k)) { okHeld = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            int d = dirOf(k);
            if (state == PLAY) {
                if (d >= 0) { hold[d] = true; return true; }
                if (isOk(k)) {
                    if (repeat == 0) { okHeld = true; startGlide(); }
                    return true;
                }
                return false;
            }
            if (repeat > 0 && !(d >= 0 && state == GALLERY)) return true;
            if (state == GALLERY) {
                int r = sel / COLS, c = sel % COLS, rows = (count + COLS - 1) / COLS;
                switch (d) {
                    case 0: r = Math.max(0, r - 1); break;
                    case 1: c = Math.min(COLS - 1, c + 1); break;
                    case 2: r = Math.min(rows - 1, r + 1); break;
                    case 3: c = Math.max(0, c - 1); break;
                    default:
                        if (isOk(k)) {
                            if (unlocked(sel)) openPic(sel);
                            else { lockShakeT = 0; sound(Sfx.BUMP); }
                            return true;
                        }
                        return false;
                }
                int ns = Math.min(count - 1, r * COLS + c);
                if (ns != sel) { sel = ns; sound(Sfx.MOVE); }
                return true;
            }
            if (state == DONE) {
                if (isOk(k) && doneT > CARD_AT + 0.2f) nextPic();
                return true;
            }
            switch (k) {   // 暂停卡片
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply();
                    if (music != null) { if (musicOn) music.resume(); else music.pause(); }
                    sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    openPic(pic); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
            }
            if (isOk(k)) { state = PLAY; sound(Sfx.CLICK); return true; }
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
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.033f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            galleryT = Math.min(1, galleryT + dt / 0.4f);
            cardT = Math.min(5, cardT + dt);
            ui.fx.update(dt);
            mascot.pose = state == DONE ? Toon.HAPPY : state == PAUSE ? Toon.SIT : Toon.WAVE;
            mascot.holding = state == GALLERY;
            mascot.aim = 20;
            mascot.update(dt);
            enterT = Math.min(1, enterT + dt / 0.45f);
            lockShakeT += dt;
            for (int i = 0; i < COUNT; i++)
                thumbK[i] += ((state == GALLERY && i == sel ? 1.12f : 1f) - thumbK[i]) * Math.min(1, dt * 12);
            if (dots == null) return;
            for (int i = 0; i < n; i++) {
                if (dotPop[i] >= 0) dotPop[i] += dt;
                if (segT[i] > -1) segT[i] += dt;
            }
            if (state == PAUSE || state == GALLERY) return;
            if (state == DONE) {
                float before = doneT;
                doneT += dt;
                if (before < 0.9f && doneT >= 0.9f) celebrate();
                if (before < CARD_AT && doneT >= CARD_AT) { cardT = 0; mascot.land(1); }
                return;
            }
            // 最后一段画完 → 完成
            if (closeT >= 0) {
                closeT += dt;
                if (closeT > 0.75f) finish();
                return;
            }
            idleT += dt;
            if (gliding) {   // 蜡笔自己滑过去（缓入缓出）
                glideT += dt;
                float p = Math.min(1, glideT / glideDur), e = easeInOutCubic(p);
                float tx = dots[2 * next], ty = dots[2 * next + 1];
                float nx = gx0 + (tx - gx0) * e, ny = gy0 + (ty - gy0) * e;
                crayonTilt += ((nx - px) * 60 - crayonTilt) * Math.min(1, dt * 8);
                px = nx; py = ny;
                if (p >= 1) {
                    gliding = false;
                    connect(next);
                    if (baby && okHeld && next < n) startGlide();   // 宝宝：按住 OK 一个接一个连
                }
                return;
            }
            // 速度缓动：按住加速，松开滑一小段停下
            float ix = (hold[1] ? 1 : 0) - (hold[3] ? 1 : 0), iy = (hold[2] ? 1 : 0) - (hold[0] ? 1 : 0);
            float il = (float) Math.sqrt(ix * ix + iy * iy);
            if (il > 0) { ix /= il; iy /= il; }
            float rate = il > 0 ? 6 : 9;
            vx += (ix * speed - vx) * Math.min(1, dt * rate);
            vy += (iy * speed - vy) * Math.min(1, dt * rate);
            px = Math.max(-12, Math.min(112, px + vx * dt));
            py = Math.max(-10, Math.min(108, py + vy * dt));
            crayonTilt += (vx * 0.18f - crayonTilt) * Math.min(1, dt * 8);
            if (il > 0) idleT = 0;
            if (next < n) {
                float dx = dots[2 * next] - px, dy = dots[2 * next + 1] - py;
                if (dx * dx + dy * dy < snap * snap) connect(next);
            }
        }

        private void celebrate() {
            for (int i = 0; i < 5; i++) ui.fx.burst(UX(10 + i * 20), UY(8 + (i % 2) * 14), 0, 14, Ui.Fx.CONFETTI);
            ui.fx.burst(UX(cxU), UY(cyU), HL, 16, Ui.Fx.STAR);
            sound(Sfx.WIN);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }

        private static int alpha(int color, float a) {
            return (color & 0x00FFFFFF) | ((int) (255 * clamp01(a) * (Color.alpha(color) / 255f)) << 24);
        }

        private static int darker(int color, float k) {
            return Color.rgb((int) (Color.red(color) * k), (int) (Color.green(color) * k), (int) (Color.blue(color) * k));
        }

        /** 线条颜色：浅色的画用深一点的线。 */
        private int inkOf(int p) {
            int c = Pics.COLOR[p];
            float lum = (Color.red(c) * 0.3f + Color.green(c) * 0.59f + Color.blue(c) * 0.11f) / 255f;
            return lum > 0.8f ? Color.rgb(84, 110, 122) : darker(c, 0.55f);
        }


        // ------------------------------------------------------------ 绘制

        private float s = 1, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private float UX(float u) { return BX + u * K; }   // 画框坐标 → 虚拟画布
        private float UY(float u) { return BY + u * K; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            ui.sky(c, 0xFFFFF3E0, 0xFFFFE0B2);
            // 背景：淡淡的小点点
            paint.setColor(Color.argb(40, 255, 152, 0));
            for (int i = 0; i < 40; i++) {
                float bx = (i * 397) % 1600, by = (i * 211 + time * 6 * (1 + i % 3)) % 940 - 20;
                c.drawCircle(X(bx), Y(by), (4 + i % 3 * 3) * s, paint);
            }
            if (state == GALLERY) drawGallery(c);
            else drawPlay(c);
            ui.fx.draw(c);
            if (state == PAUSE) drawPauseCard(c);
            if (state == DONE && doneT >= CARD_AT) drawDoneCard(c);
        }

        // ---------------- 选图

        private void drawGallery(Canvas c) {
            float e = easeOutCubic(galleryT);
            ui.label(c, "连点画画", 64, 96, 64, Color.rgb(230, 81, 0), Color.WHITE, Paint.Align.LEFT);
            // 标题旁边的小示范：1 → 2 → 3 连起来
            float demo = (time * 0.8f) % 3f;
            float[] dx = {370, 430, 490}, dy = {84, 44, 84};
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 1; i < 3; i++) {
                float p = easeInOutCubic(clamp01(demo - i * 0.6f));
                if (p <= 0) continue;
                paint.setColor(Color.rgb(230, 81, 0));
                paint.setStrokeWidth(7 * s);
                c.drawLine(X(dx[i - 1]), Y(dy[i - 1]), X(dx[i - 1] + (dx[i] - dx[i - 1]) * p), Y(dy[i - 1] + (dy[i] - dy[i - 1]) * p), paint);
            }
            for (int i = 0; i < 3; i++) {
                paint.setColor(Color.rgb(93, 64, 55));
                c.drawCircle(X(dx[i]), Y(dy[i]), 8 * s, paint);
                ui.center(c, String.valueOf(i + 1), dx[i], dy[i] + (i == 1 ? -16 : 38), 24, Color.rgb(93, 64, 55));
            }
            // 拿着蜡笔挥手的小画家
            mascot.draw(c, X(640), Y(146), 132 * s);
            if (baby) ui.pill(c, 1290, 30, 280, "👶", "宝宝模式", 0xFFFF8FB1, 0);
            float ts = 128, stepX = 216, stepY = 146, x0 = 800 - (COLS - 1) * stepX / 2, y0 = 222;
            for (int i = 0; i < count; i++) {
                int r = i / COLS, col = i % COLS;
                float x = x0 + col * stepX, y = y0 + r * stepY + (1 - e) * 60 * (r + 1);
                float sh = i == sel && lockShakeT < 0.4f ? (float) Math.sin(lockShakeT * 50) * 10 * (1 - lockShakeT / 0.4f) : 0;
                drawThumb(c, i, x + sh, y, ts, thumbK[i], i == sel, unlocked(i));
            }
            ui.center(c, "◀ ▶ ▲ ▼ 选图　　OK 开始", 800, 893, 26, Color.argb(200, 93, 64, 55));
        }

        private void drawThumb(Canvas c, int i, float x, float y, float ts, float k, boolean on, boolean open) {
            c.save();
            c.scale(k, k, X(x), Y(y));
            float half = ts / 2;
            if (on) {   // 选中：外面一圈会呼吸的光
                paint.setColor(Color.argb((int) (150 + 60 * Math.sin(time * 6)), 255, 167, 38));
                rect.set(X(x - half * 1.25f - 12), Y(y - half - 12), X(x + half * 1.25f + 12), Y(y + half + 12));
                c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            }
            ui.panel(c, x - half * 1.25f, y - half, x + half * 1.25f, y + half, 16, open ? Color.WHITE : Color.rgb(215, 204, 200));
            float[] d = Pics.DOTS[i];
            int m = d.length / 2;
            float sc = (ts - 26) / 100f, bx = x - 50 * sc, by = y - 50 * sc;
            if (done[i]) {
                path.reset();
                for (int q = 0; q < m; q++) {
                    float qx = X(bx + d[2 * q] * sc), qy = Y(by + d[2 * q + 1] * sc);
                    if (q == 0) path.moveTo(qx, qy); else path.lineTo(qx, qy);
                }
                path.close();
                paint.setColor(Pics.COLOR[i]);
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(2.5f * s);
                paint.setColor(inkOf(i));
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                ui.star(c, x + half * 1.25f - 16, y - half + 14, 16, true, 0);
            } else if (open) {
                paint.setColor(Color.rgb(141, 110, 99));
                for (int q = 0; q < m; q++) c.drawCircle(X(bx + d[2 * q] * sc), Y(by + d[2 * q + 1] * sc), 2.6f * s, paint);
            } else {
                ui.center(c, "🔒", x, y + 16, 44, Color.argb(170, 255, 255, 255));
            }
            // 点数：1-10 … 1-50
            String rs = "1-" + m;
            text.setTextSize(22 * s);
            float rw = text.measureText(rs) / s + 18;
            float l = x - half * 1.25f + 8;
            paint.setColor(Toon.OUTLINE);
            rect.set(X(l) - 2 * s, Y(y + half - 34) - 2 * s, X(l + rw) + 2 * s, Y(y + half - 8) + 2 * s);
            c.drawRoundRect(rect, 15 * s, 15 * s, paint);
            paint.setColor(open ? Color.rgb(255, 167, 38) : Color.rgb(200, 170, 140));
            rect.set(X(l), Y(y + half - 34), X(l + rw), Y(y + half - 8));
            c.drawRoundRect(rect, 13 * s, 13 * s, paint);
            ui.center(c, rs, l + rw / 2, y + half - 13, 22, Color.WHITE);
            c.restore();
        }

        // ---------------- 画画

        private void drawPlay(Canvas c) {
            float ent = easeOutBack(enterT);
            // 画纸：描边 + 厚阴影 + 顶部高光（同一套面板风格）
            c.save();
            float sc = 0.9f + 0.1f * ent;
            c.scale(sc, sc, X(800), Y(490));
            ui.panel(c, BX - 60, BY - 70, BX + 100 * K + 60, BY + 100 * K + 50, 30, Color.rgb(255, 253, 248));
            c.restore();

            int ink = inkOf(pic), col = Pics.COLOR[pic];
            float stroke = (n > 35 ? 1.0f : 1.25f);
            // 画框坐标系：0～100
            c.save();
            c.translate(X(BX), Y(BY));
            c.scale(s * K, s * K);
            float animK = state == DONE ? easeOutCubic(clamp01((doneT - 1.2f) / 0.6f)) : 0;
            c.save();
            if (state == DONE) applyAnim(c, doneT - 1.2f, animK);

            if (state == DONE) {   // 填色：从中间一圈圈晕开
                float p = easeOutCubic(clamp01(doneT / 0.9f));
                path.reset();
                for (int k = 0; k < n; k++) { if (k == 0) path.moveTo(dots[0], dots[1]); else path.lineTo(dots[2 * k], dots[2 * k + 1]); }
                path.close();
                c.save();
                clip.reset();
                clip.addCircle(cxU, cyU, 80 * p, Path.Direction.CW);
                c.clipPath(clip);
                paint.setColor(col);
                c.drawPath(path, paint);
                c.restore();
                drawDecos(c);
            }
            // 已经画好的线
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(stroke);
            paint.setColor(ink);
            for (int i = 0; i < n; i++) {
                if (segT[i] < 0) continue;
                int a = (i + n - 1) % n;
                float p = easeInOutCubic(clamp01(segT[i] / 0.32f));
                float ax = dots[2 * a], ay = dots[2 * a + 1], bx = dots[2 * i], by = dots[2 * i + 1];
                c.drawLine(ax, ay, ax + (bx - ax) * p, ay + (by - ay) * p, paint);
            }
            // 从上一个点到蜡笔的虚线（告诉小朋友线会从哪里画出来）
            if (state == PLAY && next > 0 && next < n && closeT < 0) {
                paint.setPathEffect(dash);
                paint.setStrokeWidth(0.5f);
                paint.setColor(alpha(ink, 0.45f));
                c.drawLine(dots[2 * (next - 1)], dots[2 * (next - 1) + 1], px, py, paint);
                paint.setPathEffect(null);
            }
            // 点和数字
            float dotFade = state == DONE ? 1 - easeOutCubic(clamp01((doneT - 0.4f) / 0.6f)) : 1;
            if (dotFade > 0) drawDots(c, dotFade, ink);
            c.restore();
            c.restore();
            if (state == PLAY || state == PAUSE) drawCrayon(c);
            drawHud(c);
        }

        private void drawDots(Canvas c, float fade, int ink) {
            boolean hint = next < n && (baby || idleT > 3.5f);
            for (int i = 0; i < n; i++) {
                float x = dots[2 * i], y = dots[2 * i + 1];
                boolean isNext = i == next && state == PLAY;
                float r = 1.0f;
                if (dotPop[i] >= 0) r *= 1 + 0.6f * (float) Math.sin(clamp01(dotPop[i] / 0.35f) * Math.PI);
                if (isNext) {
                    float pulse = hint ? 0.5f + 0.5f * (float) Math.sin(time * 7) : 0;
                    paint.setColor(alpha(Color.rgb(255, 145, 0), (hint ? 0.35f : 0.18f) * fade));
                    c.drawCircle(x, y, 3.2f + 1.6f * pulse, paint);
                    r = 1.35f + 0.35f * pulse;
                }
                paint.setColor(alpha(i < next ? ink : isNext ? Color.rgb(255, 111, 0) : Color.rgb(93, 64, 55), fade));
                c.drawCircle(x, y, r, paint);
                if (i < next) {
                    paint.setColor(alpha(Color.WHITE, 0.8f * fade));
                    c.drawCircle(x - 0.3f, y - 0.3f, r * 0.35f, paint);
                }
                // 数字
                float fs = fontU * (isNext ? 1.25f : 1f);
                text.setTextSize(fs);
                text.setColor(alpha(i < next ? Color.rgb(188, 170, 164) : isNext ? Color.rgb(230, 81, 0) : Color.rgb(78, 52, 46), fade));
                c.drawText(String.valueOf(i + 1), labX[i], labY[i] + (fs - fontU) * 0.36f, text);
            }
            // 宝宝模式：从蜡笔指向下一个点的小箭头
            if (baby && state == PLAY && next < n && !gliding) {
                float tx = dots[2 * next], ty = dots[2 * next + 1];
                float dx = tx - px, dy = ty - py, len = (float) Math.sqrt(dx * dx + dy * dy);
                if (len > 10) {
                    float ux = dx / len, uy = dy / len, bob = 1.5f * (float) Math.sin(time * 6);
                    float ax = px + ux * (7 + bob), ay = py + uy * (7 + bob);
                    path.reset();
                    path.moveTo(ax + ux * 3.2f, ay + uy * 3.2f);
                    path.lineTo(ax - uy * 2f, ay + ux * 2f);
                    path.lineTo(ax + uy * 2f, ay - ux * 2f);
                    path.close();
                    paint.setStyle(Paint.Style.FILL_AND_STROKE);
                    paint.setStrokeJoin(Paint.Join.ROUND);
                    paint.setStrokeWidth(0.8f);
                    paint.setColor(Color.argb(200, 59, 42, 47));
                    c.drawPath(path, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.argb(230, 255, 111, 0));
                    c.drawPath(path, paint);
                }
            }
        }

        /** 画好以后的动画：每张图有自己的动法，幅度慢慢放开。 */
        private void applyAnim(Canvas c, float t, float k) {
            if (t < 0) return;
            float cx = 50, cy = 50;
            switch (Pics.ANIM[pic]) {
                case 0: c.rotate((float) Math.sin(t * 3) * 8 * k, cx, cy); break;
                case 1: {
                    float hop = Math.abs((float) Math.sin(t * 3.4f));
                    float sq = (float) Math.pow(1 - hop, 6) * 0.1f * k;
                    c.translate(0, -7 * hop * k);
                    c.scale(1 + sq, 1 - sq, cx, 95);
                    break;
                }
                case 2:
                    c.translate((float) Math.sin(t * 1.6f) * 9 * k, (float) Math.sin(t * 3.2f) * 1.5f * k);
                    c.rotate((float) Math.cos(t * 1.6f) * 6 * k, cx, cy);
                    break;
                case 3:
                    c.translate((float) Math.sin(t * 1.3f) * 12 * k, -Math.abs((float) Math.sin(t * 14)) * 0.6f * k);
                    break;
                case 4:
                    c.translate(0, (float) Math.sin(t * 2.2f) * 4 * k);
                    c.rotate((float) Math.sin(t * 1.4f) * 6 * k, cx, cy);
                    break;
                case 5: {
                    float beat = (float) Math.pow(Math.abs(Math.sin(t * 3.2f)), 8);
                    c.scale(1 + 0.09f * beat * k, 1 + 0.09f * beat * k, cx, cy);
                    break;
                }
                case 6: c.rotate((float) Math.sin(t * 2) * 5 * k, cx, 95); break;
                case 7: {
                    float up = (float) Math.pow(Math.sin(t * 1.1f), 2);
                    c.translate((float) Math.sin(t * 40) * 0.4f * k, -12 * up * k);
                    break;
                }
            }
        }
        private void drawDecos(Canvas c) {
            Deco[] ds = decos[pic];
            for (int i = 0; i < ds.length; i++) {
                float p = clamp01((doneT - 0.6f - i * 0.09f) / 0.35f);
                if (p <= 0) continue;
                float k = easeOutBack(p);
                Deco d = ds[i];
                float[] v = d.v;
                float ax, ay;
                switch (d.t) {
                    case 'l': ax = (v[0] + v[2]) / 2; ay = (v[1] + v[3]) / 2; break;
                    case 't': ax = (v[0] + v[2] + v[4]) / 3; ay = (v[1] + v[3] + v[5]) / 3; break;
                    case 'r': ax = v[0] + v[2] / 2; ay = v[1] + v[3] / 2; break;
                    default: ax = v[0]; ay = v[1];
                }
                c.save();
                c.scale(k, k, ax, ay);
                switch (d.t) {
                    case 'e': {   // 眼睛：白眼球 + 黑眼珠（会眨眼）+ 高光
                        float blink = ((time + i * 0.7f) % 3.2f) < 0.14f ? 0.15f : 1;
                        paint.setColor(Color.WHITE);
                        rect.set(v[0] - v[2], v[1] - v[2] * blink, v[0] + v[2], v[1] + v[2] * blink);
                        c.drawOval(rect, paint);
                        paint.setColor(Color.rgb(38, 50, 56));
                        rect.set(v[0] - v[2] * 0.62f, v[1] - v[2] * 0.62f * blink + v[2] * 0.1f, v[0] + v[2] * 0.62f, v[1] + v[2] * 0.62f * blink + v[2] * 0.1f);
                        c.drawOval(rect, paint);
                        if (blink > 0.5f) {
                            paint.setColor(Color.WHITE);
                            c.drawCircle(v[0] + v[2] * 0.25f, v[1] - v[2] * 0.2f, v[2] * 0.22f, paint);
                        }
                        break;
                    }
                    case 'c': paint.setColor(d.color); c.drawCircle(v[0], v[1], v[2], paint); break;
                    case 'o':
                        paint.setColor(d.color);
                        rect.set(v[0] - v[2], v[1] - v[3], v[0] + v[2], v[1] + v[3]);
                        c.drawOval(rect, paint);
                        break;
                    case 'r':
                        paint.setColor(d.color);
                        rect.set(v[0], v[1], v[0] + v[2], v[1] + v[3]);
                        c.drawRoundRect(rect, 1.2f, 1.2f, paint);
                        break;
                    case 'l':
                        paint.setColor(d.color);
                        paint.setStrokeWidth(v[5]);
                        paint.setStrokeCap(Paint.Cap.ROUND);
                        c.drawLine(v[0], v[1], v[2], v[3], paint);
                        break;
                    case 't':
                        paint.setColor(d.color);
                        path.reset();
                        path.moveTo(v[0], v[1]); path.lineTo(v[2], v[3]); path.lineTo(v[4], v[5]); path.close();
                        c.drawPath(path, paint);
                        break;
                    case 's':
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(0.9f);
                        paint.setStrokeCap(Paint.Cap.ROUND);
                        paint.setColor(Color.rgb(62, 39, 35));
                        rect.set(v[0] - v[2], v[1] - v[2], v[0] + v[2], v[1] + v[2] * 0.6f);
                        c.drawArc(rect, 20, 140, false, paint);
                        paint.setStyle(Paint.Style.FILL);
                        break;
                    case 'k':
                        paint.setColor(Color.argb(140, 244, 143, 177));
                        c.drawCircle(v[0], v[1], v[2], paint);
                        break;
                }
                c.restore();
            }
        }

        private void drawCrayon(Canvas c) {
            float x = X(UX(px)), y = Y(UY(py));
            int col = Color.rgb(255, 112, 67);
            c.save();
            c.translate(x, y);
            c.rotate(35 + Math.max(-25, Math.min(25, crayonTilt)));
            c.scale(s, s);
            // 影子
            paint.setColor(Color.argb(45, 0, 0, 0));
            rect.set(4, -14, 104, 18);
            c.drawRoundRect(rect, 8, 8, paint);
            // 笔尖在 (0,0)，笔身往右上方。先画一圈深色描边
            path.reset();
            path.moveTo(0, 0); path.lineTo(22, -11); path.lineTo(22, 11); path.close();
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(6);
            paint.setColor(Toon.OUTLINE);
            c.drawPath(path, paint);
            rect.set(20, -13, 100, 13);
            c.drawRoundRect(rect, 6, 6, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(darker(col, 0.8f));
            c.drawPath(path, paint);
            paint.setColor(col);
            c.drawRoundRect(rect, 6, 6, paint);
            paint.setColor(darker(col, 0.86f));   // 下半边暗一点
            c.drawRect(22, 3, 98, 13, paint);
            paint.setColor(Color.rgb(255, 241, 118));
            c.drawRect(36, -13, 50, 13, paint);
            c.drawRect(78, -13, 86, 13, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(24, -10, 98, -5);
            c.drawRoundRect(rect, 3, 3, paint);
            c.restore();
        }

        private void drawHud(Canvas c) {
            int got = Math.min(next, n);
            float bump = next > 0 && dotPop[next - 1] >= 0 ? 1 - clamp01(dotPop[next - 1] / 0.33f) : 0;
            ui.pill(c, 30, 26, 230, "✏", got + "/" + n, 0xFFFF8A3D, bump);
            if (baby) ui.pill(c, 1290, 26, 280, "👶", "宝宝模式", 0xFFFF8FB1, 0);
            // 右边：下一个数字，大大的
            if (state == PLAY && next < n) {
                float bx = 1400, by = 330;
                float k = dotPop[Math.max(0, next - 1)] >= 0 ? 1 + 0.08f * (float) Math.sin(clamp01(dotPop[Math.max(0, next - 1)] / 0.3f) * Math.PI) : 1;
                c.save();
                c.scale(k, k, X(bx), Y(by));
                paint.setColor(Color.argb(60, 30, 20, 40));
                c.drawCircle(X(bx), Y(by + 10), 98 * s, paint);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(bx), Y(by), 99 * s, paint);
                paint.setColor(Color.rgb(255, 145, 0));
                c.drawCircle(X(bx), Y(by), 95 * s, paint);
                paint.setColor(Color.rgb(255, 250, 240));
                c.drawCircle(X(bx), Y(by), 84 * s, paint);
                paint.setColor(Color.rgb(255, 236, 214));   // 下半边暗一点
                rect.set(X(bx - 84), Y(by - 84), X(bx + 84), Y(by + 84));
                c.drawArc(rect, 20, 140, false, paint);
                paint.setColor(Color.argb(150, 255, 255, 255));
                c.drawCircle(X(bx - 42), Y(by - 48), 14 * s, paint);
                ui.label(c, String.valueOf(next + 1), bx, by + 34, 96, Color.rgb(230, 81, 0), Color.WHITE, Paint.Align.CENTER);
                c.restore();
                int tip = Color.argb(210, 93, 64, 55);
                ui.center(c, "➜ 找到它", bx, by + 140, 30, tip);
                // 操作提示
                ui.center(c, "OK  自动连", bx, by + 300, 28, tip);
                ui.center(c, "◀ ▲ ▼ ▶  推蜡笔", bx, by + 350, 28, tip);
            }
        }

        // ---------------- 卡片

        private void drawPauseCard(Canvas c) {
            float cw = 760, ch = 480, top = H / 2 - ch / 2;
            ui.beginCard(c, cardT, cw, ch, 0xFFFF7043);
            mascot.draw(c, X(W / 2 - cw / 2 - 100), Y(top + ch - 30), 230 * s);
            ui.title(c, "⏸ 休息一下", W / 2, top + 120, 74, 0xFFE65100);
            ui.button(c, W / 2 - 150, top + 240, 250, 86, "OK 继续", 0xFF4CAF50, 1);
            ui.button(c, W / 2 + 150, top + 240, 250, 86, "◀ 重新画", 0xFFFFA726, 0);
            ui.hints(c, top + 370, "▲ 🎵 " + (musicOn ? "开" : "关"), "▼ 🔊 " + (soundOn ? "开" : "关"));
            ui.hints(c, top + 430, "返回  选图");
            ui.endCard(c);
        }

        /** 画好以后的小卡片：放在右边，不挡住画。动画和 ui.beginCard 一样（升起 + 回弹放大），只是不压暗背景。 */
        private void drawDoneCard(Canvas c) {
            float cx = 1400, cy = 560, cw = 300, ch = 500, top = cy - ch / 2;
            float tIn = clamp01(cardT / 0.38f);
            float k = 0.6f + 0.4f * easeOutBack(tIn);
            c.save();
            c.translate(0, (1 - easeOutCubic(tIn)) * 160 * s);
            c.scale(k, k, X(cx), Y(cy));
            ui.panel(c, cx - cw / 2, top, cx + cw / 2, top + ch, 40, Color.WHITE);
            paint.setColor(0xFFFF7043);
            c.save();
            rect.set(X(cx - cw / 2), Y(top), X(cx + cw / 2), Y(top + 22));
            c.clipRect(rect);
            rect.set(X(cx - cw / 2), Y(top), X(cx + cw / 2), Y(top + 80));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            c.restore();
            // 小画家站在卡片上开心地蹦
            mascot.draw(c, X(cx + 70), Y(top + 4), 150 * s);
            float bounce = 1 + 0.06f * (float) Math.sin(time * 4);
            c.save();
            c.scale(bounce, bounce, X(cx), Y(top + 120));
            ui.center(c, Pics.EMOJI[pic], cx, top + 150, 96, Color.WHITE);
            c.restore();
            ui.title(c, Pics.NAMES[pic], cx, top + 240, 50, 0xFFE65100);
            ui.center(c, "画好啦！", cx, top + 305, 40, Ui.INK);
            ui.button(c, cx, top + 380, 240, 76, "OK 下一张", 0xFF4CAF50, 1);
            ui.center(c, "返回  选图", cx, top + 465, 26, 0xFF6D5A63);
            c.restore();
        }
    }
}
