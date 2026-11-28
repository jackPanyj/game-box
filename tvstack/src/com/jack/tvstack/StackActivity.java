package com.jack.tvstack;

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
 * 叠叠高：积木在塔顶上左右滑，按 OK 放下。没对齐的部分会被切掉掉下去，对得正正好是「完美」，有加分和一圈光。
 * 塔越叠越高，镜头跟着慢慢往上升，天空从白天变成傍晚再变成星空，积木颜色随高度渐变。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：滑得慢、完美判定宽、切掉的少（只切 60%），还有 3 颗心，掉一块不会马上结束；最高分单独记。
 */
public class StackActivity extends Activity {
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

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final float BH = 58;          // 每块积木的高度（世界坐标）
        private static final float GROUND = 820;     // 地面在屏幕上的 y（镜头为 0 时）
        private static final float LEFT = 170, RIGHT = 1430;   // 滑动积木中心的左右边界
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final float DROP_T = 0.16f;

        static final class Block { float x, w, landT = 9, glow; int color, dark, light; }
        static final class Piece { float x, w, y, vx, vy, rot, vr, life; int color, dark, light; }
        static final class Ripple { float x, w, y, t; }
        static final class Bit { float x, y, vx, vy, life, max; int color; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Block> blocks = new ArrayList<>();
        private final ArrayList<Piece> pieces = new ArrayList<>();
        private final ArrayList<Ripple> ripples = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final float[] hsv = new float[3];
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        // 宝宝模式：滑得慢、完美判定宽、只切掉 60% 的多余部分、3 颗心
        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";
        private final float startW = baby ? 460 : 400;
        private final float perfectWin = baby ? 28 : 9;
        private final float keepRatio = baby ? 0.4f : 0f;

        private int state = TITLE, score, best, streak, perfects, hearts, baseHue;
        private float time, cardT, scorePulse, heartPulse, streakPulse, shownScore, overDelay;
        // 正在滑的积木
        private float curW, slideU, slideDir = 1, spawnT, dropT;
        private boolean dropping, hasCur;
        private float curCenter;
        // 镜头
        private float cam, zoom = 1;
        private Shader skyShader, groundShader;
        private int skyKey = -1, groundH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("stack", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            resetTower();
        }

        // ------------------------------------------------------------ 流程

        private void resetTower() {
            blocks.clear(); pieces.clear(); ripples.clear(); bits.clear(); pops.clear();
            baseHue = random.nextInt(360);
            Block b = new Block();
            b.w = startW; b.x = 800 - startW / 2;
            colorize(b, 0);
            blocks.add(b);
            curW = startW;
            nextBlock();
        }

        private void newGame() {
            resetTower();
            score = 0; shownScore = 0; streak = 0; perfects = 0; hearts = baby ? 3 : 0; newRecord = false;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void nextBlock() {
            hasCur = true; dropping = false; spawnT = 0;
            int n = blocks.size();
            slideDir = n % 2 == 1 ? 1 : -1;      // 左右交替出场
            slideU = slideDir > 0 ? 0 : 1;
            curCenter = slidePos();
        }

        private void gameOver() {
            state = OVER;
            cardT = -0.5f;
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void colorize(Block b, int i) { int[] c = colorsFor(i); b.color = c[0]; b.dark = c[1]; b.light = c[2]; }

        private final int[] tmpColors = new int[3];
        /** 积木颜色按高度渐变：色相每层转一点，亮度轻轻起伏。 */
        private int[] colorsFor(int i) {
            hsv[0] = (baseHue + i * 8) % 360;
            hsv[1] = 0.55f + 0.1f * (float) Math.sin(i * 0.35f);
            hsv[2] = 0.96f;
            tmpColors[0] = Color.HSVToColor(hsv);
            hsv[2] = 0.74f;
            tmpColors[1] = Color.HSVToColor(hsv);
            hsv[1] *= 0.45f; hsv[2] = 1f;
            tmpColors[2] = Color.HSVToColor(hsv);
            return tmpColors;
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; resetTower(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isOk(k) || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (repeat == 0 && hasCur && !dropping && spawnT > 0.12f) { dropping = true; dropT = 0; }
                    return true;
                }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.3f)) newGame();
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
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
                    if (state == PAUSE) newGame();
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
            }
            return false;
        }

        // ------------------------------------------------------------ 规则

        private float slideSpeed() {
            int n = blocks.size();
            return baby ? Math.min(430, 280 + n * 5) : Math.min(960, 470 + n * 14);
        }

        /** 来回滑：大部分匀速好掌握，两头掺一点缓动，掉头时不会生硬。 */
        private float slidePos() {
            float u = slideU, e = 0.6f * u + 0.4f * easeInOutCubic(u);
            float half = curW / 2;
            return LEFT + half * 0.2f + (RIGHT - LEFT - half * 0.4f) * e;
        }

        private void land() {
            dropping = false; hasCur = false;
            Block top = blocks.get(blocks.size() - 1);
            float cx = curCenter, l = cx - curW / 2, r = cx + curW / 2;
            float tl = top.x, tr = top.x + top.w;
            int n = blocks.size();
            float yb = n * BH;
            float dx = cx - (tl + tr) / 2;
            int[] col = colorsFor(n);
            if (Math.abs(dx) <= perfectWin && curW <= top.w + 0.5f) {   // 完美：对齐，不切
                Block b = new Block();
                b.w = curW; b.x = (tl + tr) / 2 - curW / 2; b.color = col[0]; b.dark = col[1]; b.light = col[2];
                b.landT = 0; b.glow = 1;
                blocks.add(b);
                streak++; perfects++;
                int bonus = 2 + Math.min(streak - 1, 3);
                score += 1 + bonus; scorePulse = 1; streakPulse = 1;
                Ripple rp = new Ripple(); rp.x = b.x; rp.w = b.w; rp.y = yb; ripples.add(rp);
                if (streak >= 2) { Ripple r2 = new Ripple(); r2.x = b.x; r2.w = b.w; r2.y = yb; r2.t = -0.12f; ripples.add(r2); }
                sparkle(b.x + b.w / 2, yb + BH, 14, Color.rgb(255, 241, 118));
                pop(b.x + b.w / 2, yb + BH + 60, streak >= 2 ? "完美 ×" + streak + "！" : "完美！", Color.rgb(255, 241, 118), 56);
                pop(b.x + b.w / 2, yb + BH + 120, "+" + (1 + bonus), Color.WHITE, 44);
                if (sfx != null && soundOn) sfx.play(Sfx.PERFECT, 1f + Math.min(streak - 1, 8) * 0.06f);
                // 连续完美：积木变宽一点（最多回到起始宽度）
                if (streak % (baby ? 2 : 3) == 0 && curW < startW) {
                    float add = Math.min(baby ? 40 : 24, startW - curW);
                    curW += add; b.w += add; b.x -= add / 2;
                    pop(b.x + b.w / 2, yb + BH + 180, "变宽啦！", Color.rgb(178, 255, 89), 40);
                    sound(Sfx.GROW);
                }
                return;
            }
            float ol = Math.max(l, tl), or = Math.min(r, tr);
            float lo = Math.max(0, tl - l), ro = Math.max(0, r - tr);
            float keepL = Math.max(l, ol - lo * keepRatio), keepR = Math.min(r, or + ro * keepRatio);
            if (or - ol < 3) {   // 完全没搭上
                miss(l, curW, yb, col, dx > 0 ? 1 : -1);
                return;
            }
            streak = 0;
            Block b = new Block();
            b.x = keepL; b.w = keepR - keepL; b.color = col[0]; b.dark = col[1]; b.light = col[2]; b.landT = 0;
            blocks.add(b);
            curW = b.w;
            score += 1; scorePulse = 1;
            if (keepL > l + 0.5f) addPiece(l, keepL - l, yb, -1, col);
            if (keepR < r - 0.5f) addPiece(keepR, r - keepR, yb, 1, col);
            sound(Sfx.DROP);
            sound(Sfx.CUT);
        }

        private void miss(float l, float w, float yb, int[] col, int side) {
            Piece p = addPiece(l, w, yb, side, col);
            p.vx = side * 160; p.vy = 120;
            streak = 0;
            sound(Sfx.MISS);
            if (baby && hearts > 1) {
                hearts--; heartPulse = 1;
                pop(800, blocks.size() * BH + BH * 2.5f, "没关系，再来一块！", Color.rgb(255, 205, 210), 46);
                nextBlockDelay = 0.6f;
            } else {
                if (baby) { hearts = 0; heartPulse = 1; }
                overDelay = 1.0f;
            }
        }

        private float nextBlockDelay;

        private Piece addPiece(float x, float w, float yb, int side, int[] col) {
            Piece p = new Piece();
            p.x = x; p.w = w; p.y = yb; p.vx = side * (50 + random.nextFloat() * 40); p.vy = 60;
            p.vr = side * (100 + random.nextFloat() * 80); p.life = 3.5f;
            p.color = col[0]; p.dark = col[1]; p.light = col[2];
            pieces.add(p);
            return p;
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
            cardT = Math.min(1, cardT + dt / 0.4f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 3);
            streakPulse = Math.max(0, streakPulse - dt * 3);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;

            // 镜头：塔高了慢慢往上升；结束时拉远看整座塔
            int n = blocks.size();
            float camTarget = Math.max(0, (n + 2.6f) * BH - 520);
            float zoomTarget = 1;
            if (state == OVER) {
                float towerTop = n * BH + 140;
                zoomTarget = Math.min(1, 640 / towerTop);
                camTarget = 0;
            }
            cam += (camTarget - cam) * Math.min(1, dt * 3.2f);
            zoom += (zoomTarget - zoom) * Math.min(1, dt * 2.5f);

            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy -= 900 * dt; if (b.life <= 0) bits.remove(i);
            }
            for (int i = ripples.size() - 1; i >= 0; i--) { Ripple r = ripples.get(i); r.t += dt; if (r.t > 0.8f) ripples.remove(i); }
            for (int i = pieces.size() - 1; i >= 0; i--) {
                Piece p = pieces.get(i);
                p.life -= dt; p.x += p.vx * dt; p.y += p.vy * dt; p.vy -= 2200 * dt; p.rot += p.vr * dt;
                if (p.life <= 0) pieces.remove(i);
            }
            for (Block b : blocks) { b.landT += dt; b.glow = Math.max(0, b.glow - dt * 1.6f); }

            if (state == PAUSE) return;
            if (state == OVER) return;

            if (overDelay > 0) {
                overDelay -= dt;
                if (overDelay <= 0) { overDelay = 0; gameOver(); }
                return;
            }
            if (nextBlockDelay > 0) {
                nextBlockDelay -= dt;
                if (nextBlockDelay <= 0) { nextBlockDelay = 0; nextBlock(); }
                return;
            }
            if (!hasCur) {
                if (state == PLAY || state == TITLE) nextBlock();
                return;
            }
            spawnT += dt;
            if (dropping) {
                dropT += dt / DROP_T;
                if (dropT >= 1) { dropT = 1; land(); }
                return;
            }
            float range = RIGHT - LEFT - curW * 0.2f;
            slideU += slideDir * slideSpeed() * (state == TITLE ? 0.6f : 1f) / range * dt;
            if (slideU >= 1) { slideU = 2 - slideU; slideDir = -1; }
            if (slideU <= 0) { slideU = -slideU; slideDir = 1; }
            curCenter = slidePos();
        }

        private void sparkle(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 160; i++) {
                Bit b = new Bit();
                double a = Math.PI * random.nextFloat();
                float sp = 220 + random.nextFloat() * 380;
                b.x = x + (random.nextFloat() - 0.5f) * 200; b.y = y;
                b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color;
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
        /** 世界坐标（y 向上，0 是地面）→ 虚拟画布坐标 */
        private float vx(float wx) { return 800 + (wx - 800) * zoom; }
        private float vy(float wy) { return GROUND - (wy - cam) * zoom; }

        private static int mix(int a, int b, float t) {
            t = Math.max(0, Math.min(1, t));
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;

            // 天空：越高越接近傍晚、星空（按镜头高度渐变）
            float alt = cam / BH;                        // 大约第几层
            int k = (int) Math.min(100, alt * 100 / 60);   // 每 0.6 层换一次渐变
            if (k != skyKey || groundH != h) {
                float d = k / 100f;
                int top, bot;
                if (d < 0.5f) {
                    top = mix(Color.rgb(100, 181, 246), Color.rgb(149, 117, 205), d * 2);
                    bot = mix(Color.rgb(225, 245, 254), Color.rgb(255, 204, 128), d * 2);
                } else {
                    top = mix(Color.rgb(149, 117, 205), Color.rgb(16, 26, 66), (d - 0.5f) * 2);
                    bot = mix(Color.rgb(255, 204, 128), Color.rgb(57, 73, 171), (d - 0.5f) * 2);
                }
                skyShader = new LinearGradient(0, 0, 0, h, top, bot, Shader.TileMode.CLAMP);
                skyKey = k;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(skyShader);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            // 星星（高处才出现，一闪一闪）
            float night = Math.max(0, Math.min(1, (alt - 30) / 25f));
            if (night > 0) {
                for (int i = 0; i < 40; i++) {
                    float sx = (i * 397 % 1600), sy = ((i * 211 + cam * 0.15f) % 900);
                    float tw = 0.5f + 0.5f * (float) Math.sin(time * 2.3f + i);
                    paint.setColor(Color.argb((int) (220 * night * tw), 255, 255, 255));
                    c.drawCircle(X(sx), Y(sy), (2 + i % 3) * s, paint);
                }
            }
            // 云（有视差，往下飘走）
            paint.setColor(Color.argb((int) (230 * (1 - night * 0.7f)), 255, 255, 255));
            for (int i = 0; i < 6; i++) {
                float cx = ((i * 331 + time * (10 + i * 4)) % 1900) - 150;
                float cy = ((i * 260 + cam * 0.35f) % 1560) - 300;
                drawCloud(c, cx, cy, 0.8f + (i % 3) * 0.2f);
            }

            // 远处的小山和地面（跟着镜头往下走）
            float gy = vy(0);
            if (gy < H + 200) {
                paint.setColor(Color.rgb(129, 199, 132));
                path.reset();
                path.moveTo(X(0), Y(gy + 30));
                for (float x = 0; x <= W; x += 25) path.lineTo(X(x), Y(gy - 70 * zoom - 50 * zoom * (float) Math.abs(Math.sin(x / 230 + 0.7f))));
                path.lineTo(X(W), Y(gy + 30)); path.close();
                c.drawPath(path, paint);
                paint.setColor(Color.rgb(102, 187, 106));
                c.drawRect(0, Y(gy), w, Math.max(Y(gy), h), paint);
                paint.setColor(Color.rgb(85, 139, 47));
                c.drawRect(0, Y(gy), w, Y(gy + 10 * zoom), paint);
                // 底座：木头台子
                float pw = (startW + 80) * zoom;
                paint.setColor(Color.rgb(141, 110, 99));
                rect.set(X(800 - pw / 2), Y(gy - 6 * zoom), X(800 + pw / 2), Y(gy + 26 * zoom));
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                paint.setColor(Color.rgb(188, 170, 164));
                rect.set(X(800 - pw / 2), Y(gy - 6 * zoom), X(800 + pw / 2), Y(gy + 2 * zoom));
                c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            }

            // 塔
            int n = blocks.size();
            for (int i = 0; i < n; i++) {
                Block b = blocks.get(i);
                float yb = i * BH;
                float sy = vy(yb);
                if (sy < -40 || vy(yb + BH) > H + 40) continue;
                float sx = 1, sq = 1;
                if (b.landT < 0.35f) {   // 落地：压扁再弹回
                    float p = b.landT / 0.35f;
                    float q = (float) Math.sin(p * Math.PI * 2) * (1 - p) * 0.16f;
                    sx = 1 + q; sq = 1 - q;
                }
                c.save();
                c.scale(sx, sq, X(vx(b.x + b.w / 2)), Y(sy));
                drawBlock(c, b.x, yb, b.w, b.color, b.dark, b.light, 255);
                if (b.glow > 0) {   // 完美时整块闪一下白光
                    paint.setColor(Color.argb((int) (170 * easeInCubic(b.glow)), 255, 255, 255));
                    rect.set(X(vx(b.x)), Y(vy(yb + BH)), X(vx(b.x + b.w)), Y(sy));
                    c.drawRoundRect(rect, 8 * s * zoom, 8 * s * zoom, paint);
                }
                c.restore();
            }
            // 完美的光圈：从积木边上往外扩散、淡出
            paint.setStyle(Paint.Style.STROKE);
            for (Ripple r : ripples) {
                if (r.t < 0) continue;
                float p = Math.min(1, r.t / 0.8f), e = easeOutCubic(p), g = 8 + 70 * e;
                paint.setStrokeWidth((10 - 7 * e) * s);
                paint.setColor(Color.argb((int) (230 * (1 - p)), 255, 248, 180));
                rect.set(X(vx(r.x) - g * zoom), Y(vy(r.y + BH) - g * 0.6f * zoom), X(vx(r.x + r.w) + g * zoom), Y(vy(r.y) + g * 0.6f * zoom));
                c.drawRoundRect(rect, (12 + g * 0.4f) * s, (12 + g * 0.4f) * s, paint);
            }
            paint.setStyle(Paint.Style.FILL);

            // 正在滑的积木
            if (hasCur && state != OVER) {
                float hover = n * BH + BH * 1.6f;
                float yb = hover;
                if (dropping) yb = hover + (n * BH - hover) * easeInCubic(Math.min(1, dropT));
                float appear = easeOutBack(Math.min(1, spawnT / 0.3f));
                float l = curCenter - curW / 2;
                if (baby && !dropping) {   // 宝宝模式：两条淡淡的辅助线，看得出会落在哪
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    paint.setStrokeWidth(3 * s);
                    for (int side = 0; side < 2; side++) {
                        float ex = side == 0 ? l : l + curW;
                        for (float yy = yb; yy > n * BH; yy -= 16) c.drawLine(X(vx(ex)), Y(vy(yy)), X(vx(ex)), Y(vy(Math.max(n * BH, yy - 8))), paint);
                    }
                }
                int[] col = colorsFor(n);
                c.save();
                c.scale(appear, appear, X(vx(curCenter)), Y(vy(yb + BH / 2)));
                drawBlock(c, l, yb, curW, col[0], col[1], col[2], (int) (255 * Math.min(1, spawnT / 0.15f)));
                c.restore();
            }

            // 掉下去的碎块：一边转一边掉
            for (Piece p : pieces) {
                float a = Math.min(1, p.life / 0.6f);
                c.save();
                float cx = X(vx(p.x + p.w / 2)), cy = Y(vy(p.y + BH / 2));
                c.rotate(p.rot, cx, cy);
                drawBlock(c, p.x, p.y, p.w, p.color, p.dark, p.light, (int) (255 * a));
                c.restore();
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                text.setTextSize(30 * s);
                text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.drawText("★", X(vx(b.x)), Y(vy(b.y)) + 10 * s, text);
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, kk = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = vy(p.y) - 70 * easeOutCubic(t);
                float x = Math.max(200, Math.min(1400, vx(p.x)));
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(kk, kk, X(x), Y(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, X(x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(x), Y(y), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawCloud(Canvas c, float cx, float cy, float k) {
            c.drawCircle(X(cx), Y(cy), 34 * k * s, paint);
            c.drawCircle(X(cx + 40 * k), Y(cy - 16 * k), 44 * k * s, paint);
            c.drawCircle(X(cx + 86 * k), Y(cy), 34 * k * s, paint);
            rect.set(X(cx), Y(cy), X(cx + 86 * k), Y(cy + 34 * k));
            c.drawRect(rect, paint);
        }

        /** 一块积木：x 是左边，yb 是底部（世界坐标）。 */
        private void drawBlock(Canvas c, float x, float yb, float bw, int color, int dark, int light, int alpha) {
            float l = X(vx(x)), r = X(vx(x + bw)), t = Y(vy(yb + BH)), b = Y(vy(yb));
            float rad = 8 * s * zoom;
            paint.setColor((dark & 0x00FFFFFF) | (alpha << 24));
            rect.set(l, t, r, b);
            c.drawRoundRect(rect, rad, rad, paint);
            paint.setColor((color & 0x00FFFFFF) | (alpha << 24));
            rect.set(l, t, r, b - (b - t) * 0.2f);
            c.drawRoundRect(rect, rad, rad, paint);
            paint.setColor((light & 0x00FFFFFF) | ((alpha * 200 / 255) << 24));
            rect.set(l + rad, t + (b - t) * 0.12f, r - rad, t + (b - t) * 0.24f);
            c.drawRoundRect(rect, rad / 2, rad / 2, paint);
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(80, 0, 0, 0));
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
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f;
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best;
            float wa = Math.max(pw("得分 8888", size), pw(a, size)), wb = Math.max(pw("最高 8888", size), pw(b, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            String fl = "高 " + (blocks.size() - 1) + " 层";
            float wf = Math.max(pw("高 888 层", size), pw(fl, size));
            pill(c, right - wf / 2, cy, fl, size, Color.WHITE, 1, wf);
            if (streak >= 2) {
                String cs = "完美 ×" + streak;
                pill(c, w / 2f, cy, cs, size, Color.rgb(255, 241, 118), 1 + 0.08f * (float) Math.sin(streakPulse * Math.PI), Math.max(pw("完美 ×88", size), pw(cs, size)));
            }
            float y2 = cy + size * 2.1f;
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, y2, bs, size, Color.rgb(255, 205, 210), 1, wbb);
                String hstr = "❤ ×" + hearts;
                float wh = pw("❤ ×8", size);
                pill(c, right - wh / 2, y2, hstr, size, Color.rgb(255, 128, 171), 1 + 0.08f * (float) Math.sin(heartPulse * Math.PI), wh);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.5f, ch = h * 0.52f, cx = w / 2f, cy = h * 0.47f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 40, 36, 72));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, hint;
            int tc = Color.rgb(178, 255, 89);
            if (state == TITLE) {
                title = "叠叠高"; sub = "积木对齐放，叠得越高越好";
                l1 = "按 OK 放下积木 · 对得正正好有加分"; hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "得分 " + score + " · " + (blocks.size() - 1) + " 层";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                int fl = blocks.size() - 1;
                title = fl >= 10 ? "好高的塔，真棒！" : "差一点点！"; tc = Color.WHITE;
                sub = "叠了 " + fl + " 层 · " + score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "完美 " + perfects + " 次"; hint = "按 OK 再叠一次吧！";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.23f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.045f);
            c.drawText(sub, cx, y + ch * 0.4f, text);
            text.setTextSize(h * 0.032f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.54f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.68f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.05f);
            float pulse = 1 + 0.04f * (float) Math.sin(time * 4);
            c.save();
            c.scale(pulse, pulse, cx, y + ch * 0.86f);
            c.drawText(hint, cx, y + ch * 0.86f, text);
            c.restore();
            c.restore();
        }
    }
}
