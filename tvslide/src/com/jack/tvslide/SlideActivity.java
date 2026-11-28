package com.jack.tvslide;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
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
import java.util.Random;

/**
 * 数字华容道：3×3 / 4×4 / 5×5，数字方块或者代码画出来的图画方块。
 * 方向键把空格旁边的方块往那个方向推进空格（按住可以连续推），按住 OK 偷看拼好的样子。
 * 打乱只走合法的步子，所以一定能拼回去。记录每种玩法的最少步数和最快时间。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：只玩 3×3 图画，底下有淡淡的原图，打乱得很少，拼对位置的方块会亮一下，记录单独存。
 */
public class SlideActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CELEBRATE = 3, WIN = 4;
        private static final float SLIDE_T = 0.17f;

        private static final int[] P_N = {3, 3, 4, 4, 5, 5};
        private static final boolean[] P_PIC = {false, true, false, true, false, true};
        private static final String[] PIC_NAMES = {"小房子", "小帆船", "小火箭"};
        private static final String[] PIC_ICONS = {"🏠", "⛵", "🚀"};
        private static final int[] ROW_COLORS = {Color.rgb(255, 138, 128), Color.rgb(255, 183, 77), Color.rgb(255, 238, 88),
                Color.rgb(129, 199, 132), Color.rgb(100, 181, 246)};

        // 棋盘位置（虚拟画布 1600×900）
        private static final float BX = 170, BY = 132, BS = 716;
        private static final float RX = 1010, RW = 440;

        static final class Bit { float x, y, vx, vy, rot, vr, life, max, size; int color; }

        private final boolean baby = KidCare.baby();
        private final String modeKey = baby ? "_baby" : "";
        private final SharedPreferences prefs;
        private final Random random = new Random();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint picPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Matrix matrix = new Matrix();
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, recMoves, recTime, peekHeld;
        private long lastFrame, lastSlideAt;

        private int state = TITLE, preset, pic, menuSel, moves;
        private SlideLogic board;
        private float playTime, finalTime;
        // 动画：正在滑的方块、偷看、卡片、庆祝、方块归位亮一下
        private int animTile = -1, animFrom, animTo;
        private float animT = 1, peekA, cardT, celebT, winT, time, chipX = -1, menuX = -1, movePulse;
        private float[] homeGlow;
        // 图画：按当前屏幕大小画好的整张图
        private Bitmap picBmp;
        private BitmapShader picShader;
        private int picBmpPx = -1, picBmpIdx = -1;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("slide", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            preset = baby ? 1 : Math.max(0, Math.min(P_N.length - 1, prefs.getInt("preset", 0)));
            pic = Math.max(0, Math.min(2, prefs.getInt("pic" + modeKey, 0)));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，步数、计时变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            board = new SlideLogic(P_N[preset]);
            homeGlow = new float[board.n * board.n];
        }

        private int n() { return board.n; }
        private boolean isPic() { return P_PIC[preset]; }
        private String presetName() { return P_N[preset] + "×" + P_N[preset] + (isPic() ? " 图画" : " 数字"); }
        private String recKey() { return P_N[preset] + (isPic() ? "p" : "d") + modeKey; }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            int n = P_N[preset];
            if (board.n != n) board = new SlideLogic(n);
            int steps = baby ? 8 : n == 3 ? 60 : n == 4 ? 160 : 320;
            board.shuffle(steps, baby ? 3 : n == 3 ? 5 : n * n / 2, random);
            homeGlow = new float[n * n];
            for (int i = 0; i < n * n; i++) homeGlow[i] = 9;
            moves = 0; playTime = 0; animTile = -1; animT = 1; peekA = 0; peekHeld = false;
            bits.clear();
            state = PLAY;
            SharedPreferences.Editor ed = prefs.edit().putInt("pic" + modeKey, pic);
            if (!baby) ed.putInt("preset", preset);
            ed.apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void slide(int d) {
            int oldBlank = board.blank;
            int from = board.slide(d);
            if (from < 0) { sound(Sfx.BUMP); bumpDir = d; bumpT = 0; return; }
            animTile = board.t[oldBlank]; animFrom = from; animTo = oldBlank; animT = 0;
            lastSlideAt = SystemClock.uptimeMillis();
            moves++;
            movePulse = 1;
            if (board.t[oldBlank] == oldBlank + 1) homeGlow[oldBlank] = -SLIDE_T;   // 归位：滑到之后亮一下
            sound(Sfx.SLIDE);
            if (board.solved()) {
                state = CELEBRATE;
                celebT = -SLIDE_T;
                finalTime = playTime;
                String k = recKey();
                int bm = prefs.getInt("moves" + k, 0), bt = prefs.getInt("time" + k, 0);
                recMoves = bm > 0 && moves < bm;
                recTime = bt > 0 && (int) finalTime < bt;
                SharedPreferences.Editor e = prefs.edit();
                if (bm == 0 || moves < bm) e.putInt("moves" + k, moves);
                if (bt == 0 || (int) finalTime < bt) e.putInt("time" + k, Math.max(1, (int) finalTime));
                e.apply();
                if (music != null) music.pause();
            }
        }

        private int bumpDir = 0;
        private float bumpT = 9;

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            hidden = true;
            peekHeld = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; menuSel = 0; menuX = -1; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; menuSel = 0; menuX = -1; peekHeld = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == CELEBRATE) return false;
            if (state == WIN) { state = TITLE; cardT = 0; chipX = -1; return false; }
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
            if (isOk(k)) { peekHeld = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            int d = dirOf(k);
            if (state == PLAY) {
                if (isOk(k)) {   // 按住 OK：偷看拼好的样子
                    if (repeat == 0) { peekHeld = true; sound(Sfx.PEEK); }
                    return true;
                }
                if (d < 0) return false;
                // 按住方向键会连续推，但不快过滑动动画
                if (repeat > 0 && SystemClock.uptimeMillis() - lastSlideAt < SLIDE_T * 1000 + 30) return true;
                slide(d);
                return true;
            }
            if (state == CELEBRATE) return true;
            if (repeat > 0) return true;
            if (isOk(k)) { okCard(); return true; }
            if (d == 0) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true; }
            if (d == 2) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true; }
            if (d == 1 || d == 3) {
                int dx = d == 1 ? 1 : -1;
                if (state == TITLE) {
                    if (baby) { pic = (pic + dx + 3) % 3; sound(Sfx.CLICK); }   // 宝宝模式：选图画
                    else {
                        int np = preset + dx;
                        if (np < 0 || np >= P_N.length) sound(Sfx.BUMP);
                        else { preset = np; board = new SlideLogic(P_N[preset]); homeGlow = new float[P_N[preset] * P_N[preset]]; sound(Sfx.CLICK); }
                    }
                } else if (state == PAUSE) {
                    menuSel = (menuSel + dx + 3) % 3; sound(Sfx.CLICK);
                }
                return true;
            }
            return false;
        }

        private void okCard() {
            switch (state) {
                case TITLE: newGame(); break;
                case PAUSE:
                    if (menuSel == 0) { state = PLAY; lastFrame = 0; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }
                    else if (menuSel == 1) newGame();
                    else { state = TITLE; cardT = 0; chipX = -1; board.reset(); sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (cardT < 0.3f) break;
                    if (isPic()) pic = (pic + 1) % 3;   // 下一局换一张图
                    newGame();
                    break;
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
            if (picBmp != null) { picBmp.recycle(); picBmp = null; picShader = null; picBmpPx = -1; }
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
            winT += dt;
            animT = Math.min(1, animT + dt / SLIDE_T);
            bumpT += dt;
            movePulse = Math.max(0, movePulse - dt * 4);
            for (int i = 0; i < homeGlow.length; i++) homeGlow[i] += dt;
            float pt = peekHeld && state == PLAY ? 1 : 0;
            peekA += (pt - peekA) * Math.min(1, dt * 12);
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 500 * dt; b.vx *= 1 - dt * 0.8f; b.rot += b.vr * dt;
                if (b.life <= 0) { bits.remove(i); bitPool.add(b); }
            }
            if (state == PLAY) playTime += dt;
            if (state == CELEBRATE) {
                float before = celebT;
                celebT += dt;
                if (before < 0 && celebT >= 0) {   // 最后一块飞进来，放彩带
                    sound(Sfx.WIN);
                    for (int i = 0; i < 80; i++) {
                        Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
                        b.x = BX + random.nextFloat() * BS; b.y = BY - 20 - random.nextFloat() * 60;
                        b.vx = (random.nextFloat() - 0.5f) * 320; b.vy = -random.nextFloat() * 320;
                        b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 720;
                        b.max = b.life = 1.8f + random.nextFloat() * 0.8f; b.size = 10 + random.nextFloat() * 8;
                        b.color = ROW_COLORS[i % ROW_COLORS.length];
                        bits.add(b);
                    }
                }
                if (celebT > 1.9f) { state = WIN; cardT = 0; winT = 0; }
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }

        // ------------------------------------------------------------ 图画（全部用代码画）

        private void ensurePicture() {
            int px = Math.max(16, Math.round(BS * s));
            int idx = isPic() || baby ? pic : -1;
            if (idx < 0) return;
            if (picBmp != null && picBmpPx == px && picBmpIdx == idx) return;
            if (picBmp == null || picBmpPx != px) {
                if (picBmp != null) picBmp.recycle();
                picBmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
                picBmpPx = px;
            }
            picBmpIdx = idx;
            drawScene(new Canvas(picBmp), px, idx);
            picShader = new BitmapShader(picBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }

        private void drawScene(Canvas c, float S, int idx) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            Path pa = new Path();
            RectF r = new RectF();
            if (idx == 0) {   // 小房子：蓝天、太阳、山坡、红屋顶、大树、小花
                p.setShader(new LinearGradient(0, 0, 0, S * 0.6f, Color.rgb(100, 181, 246), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP));
                c.drawRect(0, 0, S, S, p);
                p.setShader(null);
                p.setColor(Color.rgb(255, 213, 79));
                c.drawCircle(S * 0.8f, S * 0.18f, S * 0.09f, p);
                p.setStrokeWidth(S * 0.012f);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    c.drawLine(S * 0.8f + (float) Math.cos(a) * S * 0.12f, S * 0.18f + (float) Math.sin(a) * S * 0.12f,
                            S * 0.8f + (float) Math.cos(a) * S * 0.16f, S * 0.18f + (float) Math.sin(a) * S * 0.16f, p);
                }
                p.setColor(Color.WHITE);
                c.drawCircle(S * 0.18f, S * 0.16f, S * 0.06f, p);
                c.drawCircle(S * 0.26f, S * 0.13f, S * 0.08f, p);
                c.drawCircle(S * 0.35f, S * 0.17f, S * 0.055f, p);
                p.setColor(Color.rgb(129, 199, 132));
                pa.reset(); pa.moveTo(0, S * 0.62f); pa.quadTo(S * 0.3f, S * 0.48f, S * 0.6f, S * 0.6f); pa.quadTo(S * 0.85f, S * 0.68f, S, S * 0.56f);
                pa.lineTo(S, S); pa.lineTo(0, S); pa.close();
                c.drawPath(pa, p);
                p.setColor(Color.rgb(102, 187, 106));
                pa.reset(); pa.moveTo(0, S * 0.78f); pa.quadTo(S * 0.5f, S * 0.68f, S, S * 0.8f); pa.lineTo(S, S); pa.lineTo(0, S); pa.close();
                c.drawPath(pa, p);
                // 房子
                p.setColor(Color.rgb(255, 224, 130));
                c.drawRect(S * 0.2f, S * 0.44f, S * 0.52f, S * 0.72f, p);
                p.setColor(Color.rgb(229, 57, 53));
                pa.reset(); pa.moveTo(S * 0.15f, S * 0.46f); pa.lineTo(S * 0.36f, S * 0.27f); pa.lineTo(S * 0.57f, S * 0.46f); pa.close();
                c.drawPath(pa, p);
                p.setColor(Color.rgb(141, 110, 99));
                c.drawRect(S * 0.31f, S * 0.56f, S * 0.41f, S * 0.72f, p);
                p.setColor(Color.rgb(129, 212, 250));
                c.drawRect(S * 0.23f, S * 0.5f, S * 0.29f, S * 0.56f, p);
                c.drawRect(S * 0.44f, S * 0.5f, S * 0.5f, S * 0.56f, p);
                p.setColor(Color.rgb(255, 213, 79));
                c.drawCircle(S * 0.39f, S * 0.64f, S * 0.008f, p);
                // 大树
                p.setColor(Color.rgb(121, 85, 72));
                c.drawRect(S * 0.73f, S * 0.5f, S * 0.79f, S * 0.76f, p);
                p.setColor(Color.rgb(56, 142, 60));
                c.drawCircle(S * 0.76f, S * 0.44f, S * 0.12f, p);
                c.drawCircle(S * 0.68f, S * 0.5f, S * 0.08f, p);
                c.drawCircle(S * 0.85f, S * 0.5f, S * 0.08f, p);
                p.setColor(Color.rgb(239, 83, 80));
                c.drawCircle(S * 0.72f, S * 0.42f, S * 0.018f, p);
                c.drawCircle(S * 0.8f, S * 0.47f, S * 0.018f, p);
                // 小花和小路
                p.setColor(Color.rgb(215, 204, 200));
                pa.reset(); pa.moveTo(S * 0.33f, S * 0.72f); pa.lineTo(S * 0.39f, S * 0.72f); pa.lineTo(S * 0.5f, S); pa.lineTo(S * 0.3f, S); pa.close();
                c.drawPath(pa, p);
                int[] fc = {Color.rgb(244, 143, 177), Color.WHITE, Color.rgb(206, 147, 216), Color.rgb(255, 241, 118)};
                for (int i = 0; i < 9; i++) {
                    float fx = S * (0.06f + (i * 0.37f) % 0.9f), fy = S * (0.82f + (i % 3) * 0.05f);
                    if (fx > S * 0.27f && fx < S * 0.53f) fx += S * 0.3f;
                    p.setColor(fc[i % 4]);
                    for (int k = 0; k < 5; k++) {
                        double a = k * Math.PI * 2 / 5;
                        c.drawCircle(fx + (float) Math.cos(a) * S * 0.014f, fy + (float) Math.sin(a) * S * 0.014f, S * 0.011f, p);
                    }
                    p.setColor(Color.rgb(255, 160, 0));
                    c.drawCircle(fx, fy, S * 0.008f, p);
                }
            } else if (idx == 1) {   // 小帆船：晚霞、太阳、大海、帆船、海鸥、小鱼
                p.setShader(new LinearGradient(0, 0, 0, S * 0.55f, Color.rgb(255, 171, 145), Color.rgb(255, 236, 179), Shader.TileMode.CLAMP));
                c.drawRect(0, 0, S, S * 0.56f, p);
                p.setShader(null);
                p.setColor(Color.rgb(255, 112, 67));
                c.drawCircle(S * 0.24f, S * 0.5f, S * 0.14f, p);
                p.setShader(new LinearGradient(0, S * 0.55f, 0, S, Color.rgb(41, 182, 246), Color.rgb(13, 71, 161), Shader.TileMode.CLAMP));
                c.drawRect(0, S * 0.55f, S, S, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(S * 0.012f);
                p.setColor(Color.argb(170, 255, 255, 255));
                for (int row = 0; row < 5; row++) {
                    float wy = S * (0.62f + row * 0.08f);
                    for (int k = 0; k < 5; k++) {
                        float wx = S * (((k * 0.23f + row * 0.11f) % 1.0f));
                        r.set(wx, wy - S * 0.02f, wx + S * 0.08f, wy + S * 0.02f);
                        c.drawArc(r, 200, 140, false, p);
                    }
                }
                p.setColor(Color.rgb(66, 66, 66));
                p.setStrokeWidth(S * 0.008f);
                for (int k = 0; k < 3; k++) {   // 海鸥
                    float gx = S * (0.55f + k * 0.12f), gy = S * (0.14f + (k % 2) * 0.07f);
                    pa.reset(); pa.moveTo(gx - S * 0.035f, gy); pa.quadTo(gx - S * 0.017f, gy - S * 0.025f, gx, gy);
                    pa.quadTo(gx + S * 0.017f, gy - S * 0.025f, gx + S * 0.035f, gy);
                    c.drawPath(pa, p);
                }
                p.setStyle(Paint.Style.FILL);
                // 船身、桅杆、两面帆
                p.setColor(Color.rgb(121, 85, 72));
                pa.reset(); pa.moveTo(S * 0.4f, S * 0.66f); pa.lineTo(S * 0.86f, S * 0.66f); pa.lineTo(S * 0.78f, S * 0.76f); pa.lineTo(S * 0.47f, S * 0.76f); pa.close();
                c.drawPath(pa, p);
                p.setColor(Color.rgb(255, 213, 79));
                c.drawRect(S * 0.42f, S * 0.665f, S * 0.84f, S * 0.685f, p);
                p.setColor(Color.rgb(93, 64, 55));
                c.drawRect(S * 0.62f, S * 0.22f, S * 0.635f, S * 0.66f, p);
                p.setColor(Color.rgb(229, 57, 53));
                pa.reset(); pa.moveTo(S * 0.645f, S * 0.24f); pa.lineTo(S * 0.645f, S * 0.62f); pa.lineTo(S * 0.86f, S * 0.62f); pa.close();
                c.drawPath(pa, p);
                p.setColor(Color.WHITE);
                pa.reset(); pa.moveTo(S * 0.61f, S * 0.3f); pa.lineTo(S * 0.61f, S * 0.62f); pa.lineTo(S * 0.44f, S * 0.62f); pa.close();
                c.drawPath(pa, p);
                p.setColor(Color.rgb(255, 238, 88));
                pa.reset(); pa.moveTo(S * 0.635f, S * 0.22f); pa.lineTo(S * 0.72f, S * 0.25f); pa.lineTo(S * 0.635f, S * 0.28f); pa.close();
                c.drawPath(pa, p);
                // 小鱼
                int[] fish = {Color.rgb(255, 167, 38), Color.rgb(240, 98, 146), Color.rgb(255, 238, 88)};
                for (int k = 0; k < 3; k++) {
                    float fx = S * (0.18f + k * 0.3f), fy = S * (0.84f + (k % 2) * 0.07f);
                    p.setColor(fish[k]);
                    r.set(fx - S * 0.045f, fy - S * 0.025f, fx + S * 0.045f, fy + S * 0.025f);
                    c.drawOval(r, p);
                    pa.reset(); pa.moveTo(fx + S * 0.035f, fy); pa.lineTo(fx + S * 0.075f, fy - S * 0.03f); pa.lineTo(fx + S * 0.075f, fy + S * 0.03f); pa.close();
                    c.drawPath(pa, p);
                    p.setColor(Color.rgb(33, 33, 33));
                    c.drawCircle(fx - S * 0.022f, fy - S * 0.005f, S * 0.007f, p);
                }
            } else {   // 小火箭：星空、月亮、带环的星球、火箭
                p.setShader(new LinearGradient(0, 0, 0, S, Color.rgb(26, 35, 126), Color.rgb(74, 20, 140), Shader.TileMode.CLAMP));
                c.drawRect(0, 0, S, S, p);
                p.setShader(null);
                Random rr = new Random(7);
                p.setColor(Color.WHITE);
                for (int i = 0; i < 60; i++) c.drawCircle(rr.nextFloat() * S, rr.nextFloat() * S, S * (0.002f + rr.nextFloat() * 0.006f), p);
                p.setColor(Color.rgb(255, 245, 157));   // 月亮
                c.drawCircle(S * 0.2f, S * 0.2f, S * 0.1f, p);
                p.setColor(Color.rgb(40, 32, 130));
                c.drawCircle(S * 0.25f, S * 0.17f, S * 0.09f, p);
                p.setColor(Color.rgb(255, 167, 38));   // 星球
                c.drawCircle(S * 0.78f, S * 0.74f, S * 0.13f, p);
                p.setColor(Color.rgb(255, 204, 128));
                c.drawCircle(S * 0.74f, S * 0.7f, S * 0.04f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(S * 0.02f);
                p.setColor(Color.rgb(206, 147, 216));
                r.set(S * 0.58f, S * 0.7f, S * 0.98f, S * 0.79f);
                c.drawOval(r, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.rgb(129, 199, 132));   // 小星球
                c.drawCircle(S * 0.14f, S * 0.8f, S * 0.06f, p);
                // 火箭（斜着往右上飞）
                c.save();
                c.rotate(30, S * 0.48f, S * 0.48f);
                p.setColor(Color.rgb(255, 112, 67));
                pa.reset(); pa.moveTo(S * 0.43f, S * 0.66f); pa.lineTo(S * 0.48f, S * 0.86f); pa.lineTo(S * 0.53f, S * 0.66f); pa.close();
                c.drawPath(pa, p);
                p.setColor(Color.rgb(255, 238, 88));
                pa.reset(); pa.moveTo(S * 0.45f, S * 0.66f); pa.lineTo(S * 0.48f, S * 0.78f); pa.lineTo(S * 0.51f, S * 0.66f); pa.close();
                c.drawPath(pa, p);
                p.setColor(Color.rgb(229, 57, 53));
                pa.reset(); pa.moveTo(S * 0.4f, S * 0.58f); pa.lineTo(S * 0.36f, S * 0.68f); pa.lineTo(S * 0.42f, S * 0.66f); pa.close();
                c.drawPath(pa, p);
                pa.reset(); pa.moveTo(S * 0.56f, S * 0.58f); pa.lineTo(S * 0.6f, S * 0.68f); pa.lineTo(S * 0.54f, S * 0.66f); pa.close();
                c.drawPath(pa, p);
                p.setColor(Color.rgb(245, 245, 245));
                r.set(S * 0.41f, S * 0.24f, S * 0.55f, S * 0.68f);
                c.drawRoundRect(r, S * 0.07f, S * 0.07f, p);
                p.setColor(Color.rgb(229, 57, 53));
                pa.reset(); pa.moveTo(S * 0.415f, S * 0.32f); pa.quadTo(S * 0.48f, S * 0.12f, S * 0.545f, S * 0.32f); pa.close();
                c.drawPath(pa, p);
                p.setColor(Color.rgb(84, 110, 122));
                c.drawCircle(S * 0.48f, S * 0.42f, S * 0.045f, p);
                p.setColor(Color.rgb(129, 212, 250));
                c.drawCircle(S * 0.48f, S * 0.42f, S * 0.033f, p);
                c.restore();
            }
        }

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
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(24, 70, 84), Color.rgb(38, 104, 112), Color.rgb(64, 140, 128)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            for (int i = 0; i < 12; i++) {   // 背景里慢慢飘的方块
                float px = (i * 271 + time * (10 + i % 3 * 4)) % 1700 - 50, py = 60 + (i * 149) % 780;
                paint.setColor(Color.argb(20, 255, 255, 255));
                float sz = 24 + i % 4 * 12;
                c.save();
                c.rotate(time * 10 + i * 30, X(px), Y(py));
                rect.set(X(px - sz), Y(py - sz), X(px + sz), Y(py + sz));
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                c.restore();
            }
            ensurePicture();
            drawBoard(c);
            drawSide(c);
            for (Bit b : bits) {
                int a = (int) (255 * clamp01(b.life / b.max * 2f));
                paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.save();
                c.translate(X(b.x), Y(b.y));
                c.rotate(b.rot);
                rect.set(-b.size * s / 2, -b.size * s / 3, b.size * s / 2, b.size * s / 3);
                c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                c.restore();
            }
            drawHud(c);
            if (state == TITLE || state == PAUSE || state == WIN) drawCard(c, w, h);
        }

        private void drawBoard(Canvas c) {
            int n = n();
            float cs = BS / n, gap = n == 5 ? 6 : 8;
            // 托盘
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(X(BX - 18), Y(BY - 10), X(BX + BS + 18), Y(BY + BS + 28));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            paint.setColor(Color.rgb(78, 52, 46));
            rect.set(X(BX - 18), Y(BY - 18), X(BX + BS + 18), Y(BY + BS + 18));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            paint.setColor(Color.rgb(55, 36, 32));
            rect.set(X(BX - 4), Y(BY - 4), X(BX + BS + 4), Y(BY + BS + 4));
            c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            // 宝宝模式：底下淡淡的原图，空格里也能看到该放什么
            if (baby && picShader != null) {
                paint.setColor(Color.WHITE);
                paint.setAlpha(70);
                matrix.setTranslate(X(BX), Y(BY));
                picShader.setLocalMatrix(matrix);
                paint.setShader(picShader);
                rect.set(X(BX), Y(BY), X(BX + BS), Y(BY + BS));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                paint.setShader(null);
                paint.setAlpha(255);
            }
            float e = easeOutCubic(animT);
            float bump = bumpT < 0.3f ? (float) Math.sin(bumpT / 0.3f * Math.PI * 3) * (1 - bumpT / 0.3f) * 8 : 0;   // 推不动：整块板轻轻晃一下
            float bdx = SlideLogic.DX[bumpDir] * bump, bdy = SlideLogic.DY[bumpDir] * bump;
            for (int pos = 0; pos < n * n; pos++) {
                int tile = board.t[pos];
                if (tile == 0) continue;
                float gx = pos % n, gy = pos / n;
                if (tile == animTile && animT < 1 && pos == animTo) {
                    gx = animFrom % n + (animTo % n - animFrom % n) * e;
                    gy = animFrom / n + (animTo / n - animFrom / n) * e;
                }
                drawTile(c, tile, BX + gx * cs + gap / 2 + bdx, BY + gy * cs + gap / 2 + bdy, cs - gap, pos);
            }
            // 拼好了：最后一块弹进空格
            if (state == CELEBRATE || state == WIN) {
                float k = state == WIN ? 1 : easeOutBack(clamp01(celebT / 0.35f));
                if (k > 0) {
                    int pos = n * n - 1;
                    float l = BX + (pos % n) * cs + gap / 2, t = BY + (pos / n) * cs + gap / 2;
                    c.save();
                    c.scale(k, k, X(l + (cs - gap) / 2), Y(t + (cs - gap) / 2));
                    drawTile(c, n * n, l, t, cs - gap, pos);
                    c.restore();
                }
            }
            // 偷看：盖一层拼好的样子
            if (peekA > 0.01f) {
                int a = (int) (235 * peekA);
                if (picShader != null && isPic()) {
                    paint.setColor(Color.WHITE);
                    paint.setAlpha(a);
                    matrix.setTranslate(X(BX), Y(BY));
                    picShader.setLocalMatrix(matrix);
                    paint.setShader(picShader);
                    rect.set(X(BX), Y(BY), X(BX + BS), Y(BY + BS));
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                    paint.setShader(null);
                    paint.setAlpha(255);
                } else {
                    paint.setColor(Color.argb(a * 200 / 255, 20, 30, 40));
                    rect.set(X(BX), Y(BY), X(BX + BS), Y(BY + BS));
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                    for (int i = 0; i < n * n - 1; i++) {
                        text.setTextSize(cs * 0.42f * s);
                        text.setColor(Color.argb(a, 255, 255, 255));
                        c.drawText(String.valueOf(i + 1), X(BX + (i % n + 0.5f) * cs), Y(BY + (i / n + 0.5f) * cs + cs * 0.15f), text);
                    }
                }
                text.setTextSize(36 * s);
                text.setColor(Color.argb(a, 255, 255, 255));
                c.drawText("👀 拼好是这样", X(BX + BS / 2), Y(BY - 30), text);
            }
        }

        private void drawTile(Canvas c, int tile, float l, float t, float size, int pos) {
            int n = n();
            int home = tile - 1;
            float rad = size * 0.12f;
            boolean atHome = home == pos;
            // 归位亮一下（宝宝模式另外一直有一圈小光）
            float g = homeGlow.length > pos ? homeGlow[pos] : 9;
            float k = g >= 0 && g < 0.35f ? 1 + (float) Math.sin(g / 0.35f * Math.PI) * 0.06f : 1;
            if (state == CELEBRATE && celebT > 0) {   // 庆祝：一波一波地跳
                float d = celebT - 0.25f - ((home % n) + (home / n)) * 0.07f;
                if (d > 0 && d < 0.45f) k *= 1 + (float) Math.sin(d / 0.45f * Math.PI) * 0.1f;
            }
            c.save();
            c.scale(k, k, X(l + size / 2), Y(t + size / 2));
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(l + 2), Y(t + 6), X(l + size + 2), Y(t + size + 6));
            c.drawRoundRect(rect, rad * s, rad * s, paint);
            rect.set(X(l), Y(t), X(l + size), Y(t + size));
            if ((isPic() || baby) && picShader != null) {
                float cs = BS / n;
                float hx = BX + (home % n) * cs + (cs - size) / 2, hy = BY + (home / n) * cs + (cs - size) / 2;
                matrix.setTranslate(X(l) - X(hx) + X(BX), Y(t) - Y(hy) + Y(BY));
                picShader.setLocalMatrix(matrix);
                picPaint.setColor(Color.WHITE);
                picPaint.setShader(picShader);
                c.drawRoundRect(rect, rad * s, rad * s, picPaint);
                picPaint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 * s);
                paint.setColor(Color.argb(150, 255, 255, 255));
                c.drawRoundRect(rect, rad * s, rad * s, paint);
                paint.setStyle(Paint.Style.FILL);
                if (!baby) {   // 角上小小的数字，帮大一点的孩子对位置
                    float bs = size * 0.26f;
                    paint.setColor(Color.argb(150, 0, 0, 0));
                    c.drawCircle(X(l + bs * 0.75f), Y(t + bs * 0.75f), bs * 0.55f * s, paint);
                    text.setTextSize(bs * 0.62f * s);
                    text.setColor(Color.WHITE);
                    c.drawText(String.valueOf(tile), X(l + bs * 0.75f), Y(t + bs * 0.75f + bs * 0.22f), text);
                }
            } else {
                int col = ROW_COLORS[Math.min(ROW_COLORS.length - 1, home / n)];
                paint.setColor(darker(col));
                c.drawRoundRect(rect, rad * s, rad * s, paint);
                paint.setColor(col);
                rect.set(X(l), Y(t), X(l + size), Y(t + size * 0.93f));
                c.drawRoundRect(rect, rad * s, rad * s, paint);
                paint.setColor(Color.argb(70, 255, 255, 255));
                rect.set(X(l + size * 0.08f), Y(t + size * 0.06f), X(l + size * 0.92f), Y(t + size * 0.3f));
                c.drawRoundRect(rect, rad * s, rad * s, paint);
                text.setTextSize(size * (n == 5 ? 0.46f : 0.5f) * s);
                text.setColor(Color.rgb(62, 39, 35));
                c.drawText(String.valueOf(tile), X(l + size / 2), Y(t + size * 0.47f + size * 0.17f), text);
            }
            if (atHome && (baby || g < 0.6f) && state == PLAY) {   // 放对了：右下角一个小绿点
                float a = baby ? 1 : 1 - clamp01((g - 0.35f) / 0.25f);
                paint.setColor(Color.argb((int) (230 * a), 102, 187, 106));
                c.drawCircle(X(l + size * 0.84f), Y(t + size * 0.84f), size * 0.07f * s, paint);
            }
            c.restore();
        }

        private static int darker(int col) {
            return Color.rgb(Color.red(col) * 3 / 4, Color.green(col) * 3 / 4, Color.blue(col) * 3 / 4);
        }

        private void drawSide(Canvas c) {
            int n = n();
            float pv = 300, px = RX + (RW - pv) / 2, py = 150;
            text.setTextSize(32 * s);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText("拼成这样", X(RX + RW / 2), Y(py - 18), text);
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(px - 10), Y(py - 4), X(px + pv + 10), Y(py + pv + 16));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            if ((isPic() || baby) && picShader != null) {
                float sc = pv / BS;
                matrix.setScale(sc, sc);
                matrix.postTranslate(X(px), Y(py));
                picShader.setLocalMatrix(matrix);
                picPaint.setColor(Color.WHITE);
                picPaint.setShader(picShader);
                rect.set(X(px), Y(py), X(px + pv), Y(py + pv));
                c.drawRoundRect(rect, 16 * s, 16 * s, picPaint);
                picPaint.setShader(null);
            } else {
                float cs = pv / n;
                for (int i = 0; i < n * n - 1; i++) {
                    int col = ROW_COLORS[Math.min(ROW_COLORS.length - 1, i / n)];
                    paint.setColor(col);
                    rect.set(X(px + (i % n) * cs + 3), Y(py + (i / n) * cs + 3), X(px + (i % n + 1) * cs - 3), Y(py + (i / n + 1) * cs - 3));
                    c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                    text.setTextSize(cs * 0.46f * s);
                    text.setColor(Color.rgb(62, 39, 35));
                    c.drawText(String.valueOf(i + 1), X(px + (i % n + 0.5f) * cs), Y(py + (i / n + 0.5f) * cs + cs * 0.16f), text);
                }
            }
            String k = recKey();
            int bm = prefs.getInt("moves" + k, 0), bt = prefs.getInt("time" + k, 0);
            text.setTextSize(30 * s);
            text.setColor(Color.rgb(255, 224, 130));
            c.drawText(bm > 0 ? "最少 " + bm + " 步　最快 " + mmss(bt) : "还没有记录", X(RX + RW / 2), Y(py + pv + 70), text);
            text.setTextSize(27 * s);
            text.setColor(Color.argb(180, 255, 255, 255));
            float y0 = py + pv + 140;
            c.drawText("方向键 把方块推进空格", X(RX + RW / 2), Y(y0), text);
            c.drawText("按住 OK 偷看拼好的样子", X(RX + RW / 2), Y(y0 + 44), text);
            c.drawText("返回 暂停", X(RX + RW / 2), Y(y0 + 88), text);
        }

        private void pill(Canvas c, float lx, float cy, String str, float size, int fg, float pw, float k) {
            text.setTextSize(size * s);
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, X(lx + pw / 2), Y(cy));
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(X(lx), Y(cy - ph / 2), X(lx + pw), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变了也不左右晃
            c.drawText(str, X(lx + size * 0.7f), Y(cy + size * 0.36f), text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s + size * 1.4f; }

        private static String mmss(float sec) {
            int t = (int) sec, m = Math.min(99, t / 60), ss = t % 60;
            return (m < 10 ? "0" : "") + m + ":" + (ss < 10 ? "0" : "") + ss;
        }

        private void drawHud(Canvas c) {
            float size = 32, cy = 54, x = 170;
            float wa = pw("5×5 图画", size);
            pill(c, x, cy, presetName(), size, Color.rgb(255, 224, 130), wa, 1);
            x += wa + 16;
            String m = "步数 " + moves;
            float wm = pw("步数 8888", size);
            pill(c, x, cy, m, size, Color.WHITE, wm, 1 + 0.06f * (float) Math.sin(movePulse * Math.PI));
            x += wm + 16;
            String t = "⏱ " + mmss(state == CELEBRATE || state == WIN ? finalTime : playTime);
            float wt = pw("⏱ 88:88", size);
            pill(c, x, cy, t, size, Color.WHITE, wt, 1);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size);
                pill(c, W - 150 - wb, cy, bs, size, Color.rgb(255, 205, 210), wb, 1);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = cardT;
            paint.setColor(Color.argb((int) ((state == WIN ? 90 : 140) * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 1000, ch = 540, cx = W / 2, cy = 470;
            c.save();
            c.translate(0, (1 - e) * 110 * s);   // 从下面带一点回弹地升上来
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(240, 30, 56, 64));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            float top = cy - ch / 2;
            String title, hint;
            switch (state) {
                case TITLE: title = baby ? "拼图华容道" : "数字华容道"; hint = baby ? "◀ ▶ 选图画　按 OK 开始" : "◀ ▶ 选玩法　按 OK 开始"; break;
                case PAUSE: title = "休息一下"; hint = "◀ ▶ 选择　OK 确定　再按 返回 退出"; break;
                default: title = "拼好啦！🎉"; hint = "按 OK 再玩一次　返回 换玩法"; break;
            }
            text.setColor(Color.rgb(255, 224, 130));
            text.setTextSize(72 * s);
            c.drawText(title, X(cx), Y(top + 105), text);

            if (state == TITLE) {
                int cnt = baby ? 3 : P_N.length;
                int sel = baby ? pic : preset;
                float chipW = baby ? 220 : 140, gap = 14, total = cnt * chipW + (cnt - 1) * gap;
                float x0 = cx - total / 2, cy0 = top + 150;
                float tx = x0 + sel * (chipW + gap);
                if (chipX < 0) chipX = tx;
                chipX += (tx - chipX) * 0.25f;   // 白色选框缓动滑过去
                paint.setColor(Color.WHITE);
                rect.set(X(chipX - 6), Y(cy0 - 6), X(chipX + chipW + 6), Y(cy0 + 136));
                c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                for (int i = 0; i < cnt; i++) {
                    float lx = x0 + i * (chipW + gap);
                    boolean on = i == sel;
                    if (!on) {
                        paint.setColor(Color.argb(60, 255, 255, 255));
                        rect.set(X(lx), Y(cy0), X(lx + chipW), Y(cy0 + 130));
                        c.drawRoundRect(rect, 20 * s, 20 * s, paint);
                    }
                    if (baby) {
                        emoji.setTextSize(52 * s);
                        c.drawText(PIC_ICONS[i], X(lx + chipW / 2), Y(cy0 + 66), emoji);
                        text.setTextSize(30 * s);
                        text.setColor(on ? Color.rgb(30, 56, 64) : Color.WHITE);
                        c.drawText(PIC_NAMES[i], X(lx + chipW / 2), Y(cy0 + 114), text);
                    } else {
                        text.setTextSize(36 * s);
                        text.setColor(on ? Color.rgb(30, 56, 64) : Color.WHITE);
                        c.drawText(P_N[i] + "×" + P_N[i], X(lx + chipW / 2), Y(cy0 + 54), text);
                        if (P_PIC[i]) {
                            emoji.setTextSize(40 * s);
                            c.drawText("🎨", X(lx + chipW / 2), Y(cy0 + 110), emoji);
                        } else {
                            text.setTextSize(30 * s);
                            c.drawText("1 2 3", X(lx + chipW / 2), Y(cy0 + 106), text);
                        }
                    }
                }
                text.setTextSize(30 * s);
                text.setColor(Color.argb(230, 255, 255, 255));
                String k = recKey();
                int bm = prefs.getInt("moves" + k, 0), bt = prefs.getInt("time" + k, 0);
                String line = baby ? "把图画拼回原来的样子" : (isPic() ? "把图画拼回原来的样子" : "按 1、2、3… 的顺序排好");
                c.drawText(line + (bm > 0 ? "　最少 " + bm + " 步 · 最快 " + mmss(bt) : ""), X(cx), Y(top + 340), text);
            } else if (state == PAUSE) {
                String[] items = {"继续", "重新打乱", "换玩法"};
                float iw = 230, ih = 80, gap = 20, total = 3 * iw + 2 * gap, x0 = cx - total / 2, y0 = top + 170;
                float tx = x0 + menuSel * (iw + gap);
                if (menuX < 0) menuX = tx;
                menuX += (tx - menuX) * 0.25f;   // 黄色高亮缓动滑过去
                for (int i = 0; i < 3; i++) {
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(X(x0 + i * (iw + gap)), Y(y0), X(x0 + i * (iw + gap) + iw), Y(y0 + ih));
                    c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                }
                paint.setColor(Color.rgb(255, 224, 130));
                rect.set(X(menuX), Y(y0), X(menuX + iw), Y(y0 + ih));
                c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                for (int i = 0; i < 3; i++) {
                    text.setTextSize(34 * s);
                    text.setColor(i == menuSel ? Color.rgb(30, 56, 64) : Color.WHITE);
                    c.drawText(items[i], X(x0 + i * (iw + gap) + iw / 2), Y(y0 + 52), text);
                }
                text.setTextSize(30 * s);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText(presetName() + "　已走 " + moves + " 步 · " + mmss(playTime), X(cx), Y(top + 330), text);
            } else {
                float k = easeOutBack(clamp01((winT - 0.2f) / 0.4f));   // 大大的结果数字弹出来
                c.save();
                c.scale(k, k, X(cx), Y(top + 200));
                text.setTextSize(58 * s);
                text.setColor(Color.WHITE);
                c.drawText(moves + " 步 · " + mmss(finalTime), X(cx), Y(top + 220), text);
                c.restore();
                text.setTextSize(34 * s);
                text.setColor(Color.rgb(255, 213, 79));
                String rec = recMoves && recTime ? "步数和时间都是新纪录！" : recMoves ? "步数新纪录！" : recTime ? "时间新纪录！" : "真棒，拼好啦！";
                c.drawText(rec, X(cx), Y(top + 300), text);
                String kk = recKey();
                text.setTextSize(28 * s);
                text.setColor(Color.argb(190, 255, 255, 255));
                c.drawText("最少 " + prefs.getInt("moves" + kk, 0) + " 步　最快 " + mmss(prefs.getInt("time" + kk, 0)), X(cx), Y(top + 350), text);
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), X(cx), Y(top + 420), text);
            text.setColor(Color.WHITE);
            text.setTextSize(38 * s);
            c.drawText(hint, X(cx), Y(top + 495), text);
            c.restore();
        }
    }
}
