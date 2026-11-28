package com.jack.tvpop;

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
 * 消灭方块：10×10 的彩色方块，方向键移动光标，OK 消掉光标所在的同色一团（至少 2 个），得 n²×5 分。
 * 消掉后上面的方块落下来，空出来的列往左并。没有能消的了，这一盘就结束，剩得越少奖励越多。
 * 累计分数达到这一关的目标就进下一关，没达到就结算（鼓励的话）。开始卡片上 ◀ ▶ 选已经到过的关。
 * 宝宝模式（KidCare.baby()）：只有 3 种颜色，目标分低很多，最高分单独记。
 */
public class PopActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final int N = PopGrid.N, MAX_LEVEL = 99;
        private static final float CELL = 70, BX = 450, BY = 150;
        private static final int[] BASE = {
                Color.rgb(239, 83, 80), Color.rgb(255, 193, 7), Color.rgb(66, 165, 245),
                Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};
        private final int[] light = new int[5], dark = new int[5];
        private final Path[] shapes = new Path[5];

        static final class Fx { float x, y, t, delay; int color; boolean burst; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final PopGrid grid = new PopGrid();
        private final int[] buf = new int[N * N], hover = new int[N * N];
        private final boolean[] inHover = new boolean[N * N];
        // 每个格子的动画：从 (r0,c0) 先落下再左移
        private final float[] r0 = new float[N * N], c0 = new float[N * N], rDelay = new float[N * N], cDelay = new float[N * N], rDur = new float[N * N], wig = new float[N * N];
        private final ArrayList<Fx> fxs = new ArrayList<>(), fxPool = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, reached;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String sfxKey = baby ? "_baby" : "";

        private int state = TITLE, level = 1, unlocked, score, best, hoverN, cr = 9, cc = 0, boardPops, endLeft, endIdx, endBonus;
        private float time, cardT, scorePulse, levelPulse, targetPulse, shownScore, shake, hoverT;
        private float animT = 9, animEnd = 0, curX, curY = 9, cursorBounce = 1;
        private boolean endPhase;
        private float endT;
        private Shader bg;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("pop", Context.MODE_PRIVATE);
            best = prefs.getInt("best" + sfxKey, 0);
            unlocked = Math.max(1, Math.min(MAX_LEVEL, prefs.getInt("unlock" + sfxKey, 1)));
            level = unlocked;
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，分数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 5; i++) {
                int c = BASE[i];
                light[i] = Color.rgb(mix(Color.red(c), 255, 0.5f), mix(Color.green(c), 255, 0.5f), mix(Color.blue(c), 255, 0.5f));
                dark[i] = Color.rgb(mix(Color.red(c), 0, 0.28f), mix(Color.green(c), 0, 0.28f), mix(Color.blue(c), 0, 0.28f));
            }
            buildShapes();
            newBoard();
            setFocusable(true);
        }

        private static int mix(int a, int b, float t) { return (int) (a + (b - a) * t); }

        /** 每种颜色上画一个小图案（圆、星、菱形、三角、爱心），分不清颜色也能看形状。单位：半径 1。 */
        private void buildShapes() {
            Path p = new Path();
            p.addCircle(0, 0, 0.8f, Path.Direction.CW);
            shapes[0] = p;
            p = new Path();
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? 1f : 0.45f;
                if (i == 0) p.moveTo((float) Math.cos(a) * r, (float) Math.sin(a) * r);
                else p.lineTo((float) Math.cos(a) * r, (float) Math.sin(a) * r);
            }
            p.close();
            shapes[1] = p;
            p = new Path();
            p.moveTo(0, -1); p.lineTo(0.8f, 0); p.lineTo(0, 1); p.lineTo(-0.8f, 0); p.close();
            shapes[2] = p;
            p = new Path();
            p.moveTo(0, -0.95f); p.lineTo(0.95f, 0.75f); p.lineTo(-0.95f, 0.75f); p.close();
            shapes[3] = p;
            p = new Path();
            p.moveTo(0, 0.9f);
            p.cubicTo(-1.2f, 0.05f, -0.75f, -1.05f, 0, -0.4f);
            p.cubicTo(0.75f, -1.05f, 1.2f, 0.05f, 0, 0.9f);
            p.close();
            shapes[4] = p;
        }

        // ------------------------------------------------------------ 流程

        private int target() { return PopGrid.target(level, baby); }

        /** 新的一盘：方块从上面一列一列掉下来。 */
        private void newBoard() {
            grid.fill(random, PopGrid.colors(level, baby));
            for (int i = 0; i < N * N; i++) {
                int r = i / N, c = i % N;
                r0[i] = r - N - 1 - random.nextFloat() * 2; c0[i] = c;
                rDelay[i] = c * 0.035f + (N - 1 - r) * 0.025f;
                rDur[i] = 0.55f;
                cDelay[i] = 0; wig[i] = 0;
            }
            animT = 0; animEnd = 0.035f * N + 0.025f * N + 0.6f;
            fxs.clear(); bits.clear();
            boardPops = 0; endPhase = false; endT = 0; endBonus = 0; poppedAtEnd = 0; bonusGiven = false;
            reached = score >= target();
            refreshHover();
        }

        private void startGame(int lv) {
            level = lv;
            score = lv > 1 ? PopGrid.target(lv - 1, baby) : 0;
            shownScore = score;
            newRecord = false;
            pops.clear();
            newBoard();
            state = PLAY;
            pop(W / 2, 470, "第 " + level + " 关", Color.WHITE, 80);
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void nextLevel() {
            level++;
            if (level > unlocked) { unlocked = Math.min(MAX_LEVEL, level); prefs.edit().putInt("unlock" + sfxKey, unlocked).apply(); }
            newBoard();
            state = PLAY;
            pop(W / 2, 470, "第 " + level + " 关", Color.WHITE, 80);
            sound(Sfx.START);
            if (musicOn && music != null) music.resume();
        }

        private void boardDone() {
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt("best" + sfxKey, best).apply(); }
            cardT = -0.1f;
            if (music != null) music.pause();
            if (score >= target()) {
                state = CLEAR;
                if (level + 1 > unlocked) { unlocked = Math.min(MAX_LEVEL, level + 1); prefs.edit().putInt("unlock" + sfxKey, unlocked).apply(); }
                sound(Sfx.CLEAR);
            } else {
                state = OVER;
                sound(Sfx.OVER);
            }
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER || state == CLEAR) { state = TITLE; cardT = 0; level = Math.min(level, unlocked); newBoard(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isOk(k)) { if (repeat == 0) tap(); return true; }
                int r = cr, c = cc;
                switch (k) {   // 按住会连发：光标一格一格滑过去
                    case KeyEvent.KEYCODE_DPAD_UP: r = Math.max(0, r - 1); break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = Math.min(N - 1, r + 1); break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(N - 1, c + 1); break;
                    default: return false;
                }
                if (r != cr || c != cc) { cr = r; cc = c; sound(Sfx.MOVE); refreshHover(); }
                return true;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startGame(level);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.3f) nextLevel();
                else if (state == OVER && cardT > 0.3f) startGame(level);   // 从这一关重新来
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        int nl = Math.max(1, Math.min(unlocked, level + d));
                        if (nl != level) { level = nl; levelPulse = 1; sound(Sfx.MOVE); newBoard(); }
                    } else if (state == PAUSE && d < 0) startGame(level);
                    return true;
                }
            }
            return false;
        }

        private void refreshHover() {
            for (int i = 0; i < N * N; i++) inHover[i] = false;
            hoverN = grid.group(cr, cc, hover);
            if (hoverN < 2) hoverN = 0;
            for (int i = 0; i < hoverN; i++) inHover[hover[i]] = true;
            hoverT = 0;
        }

        private void tap() {
            if (animT < animEnd || endPhase) return;
            int n = grid.group(cr, cc, buf);
            if (n < 2) {   // 单独一个：轻轻晃一下
                if (n == 1) wig[cr * N + cc] = 1;
                sound(Sfx.NOPE);
                return;
            }
            int color = grid.cell[buf[0]];
            float sx = 0, sy = 0;
            for (int i = 0; i < n; i++) {   // 从光标处一圈一圈往外破
                int id = buf[i];
                float x = BX + (id % N + 0.5f) * CELL, y = BY + (id / N + 0.5f) * CELL;
                sx += x; sy += y;
                Fx f = fxPool.isEmpty() ? new Fx() : fxPool.remove(fxPool.size() - 1);
                f.x = x; f.y = y; f.t = 0; f.delay = i * 0.028f; f.color = color; f.burst = false;
                fxs.add(f);
            }
            grid.remove(buf, n);
            int gain = PopGrid.points(n);
            score += gain;
            scorePulse = 1;
            boardPops++;
            pop(sx / n, sy / n - 20, "+" + gain, Color.WHITE, 40 + Math.min(30, n * 2));
            if (n >= 8) { pop(sx / n, sy / n - 90, n >= 15 ? "超级棒！" : "好厉害！", Color.rgb(255, 167, 38), 60); shake = 0.15f; sound(Sfx.BIG); }
            else sound(Sfx.POP);
            float popEnd = n * 0.028f + 0.08f;
            grid.collapse();
            // 先落：每列错开一点；再左移：落完以后一列一列滑过去
            float fallEnd = popEnd;
            for (int i = 0; i < N * N; i++) {
                r0[i] = grid.fromR[i]; c0[i] = grid.fromC[i];
                int r = i / N, c = i % N;
                float dist = r - r0[i];
                rDelay[i] = popEnd + c0[i] * 0.02f;
                rDur[i] = dist > 0 ? 0.18f + 0.05f * dist : 0;
                fallEnd = Math.max(fallEnd, rDelay[i] + rDur[i]);
            }
            float slideEnd = fallEnd;
            for (int i = 0; i < N * N; i++) {
                int c = i % N;
                cDelay[i] = fallEnd + c * 0.035f;
                if (c0[i] != c) slideEnd = Math.max(slideEnd, cDelay[i] + 0.3f);
            }
            animT = 0; animEnd = Math.max(fallEnd, slideEnd) + 0.05f;
            if (!reached && score >= target()) {
                reached = true; targetPulse = 1;
                pop(W / 2, 110 + 300, "达到目标啦！", Color.rgb(178, 255, 89), 64);
                sound(Sfx.TARGET);
            }
            refreshHover();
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
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 1200 * dt;
                if (b.life <= 0) { bits.remove(i); bitPool.add(b); }
            }
            cardT = Math.min(1, cardT + dt / 0.4f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            levelPulse = Math.max(0, levelPulse - dt * 3);
            targetPulse = Math.max(0, targetPulse - dt * 1.5f);
            shake = Math.max(0, shake - dt);
            hoverT += dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            // 光标缓动滑到目标格
            float k = Math.min(1, dt * 16);
            curX += (cc - curX) * k; curY += (cr - curY) * k;
            for (int i = 0; i < N * N; i++) if (wig[i] > 0) wig[i] = Math.max(0, wig[i] - dt * 2.5f);
            if (state == PAUSE) return;
            animT += dt;
            for (int i = fxs.size() - 1; i >= 0; i--) {
                Fx f = fxs.get(i);
                if (f.delay > 0) { f.delay -= dt; continue; }
                if (!f.burst) { f.burst = true; burst(f.x, f.y, f.color, 5); }
                f.t += dt;
                if (f.t >= 0.3f) { fxs.remove(i); fxPool.add(f); }
            }
            if (state != PLAY) return;

            // 没有能消的了：剩下的方块一个一个破掉，算奖励，再结算
            if (!endPhase && animT >= animEnd && !grid.hasMoves()) {
                endPhase = true; endT = 0; endIdx = 0; endLeft = grid.count();
                endBonus = PopGrid.bonus(endLeft);
                pop(W / 2, 400, endLeft == 0 ? "一个不剩！" : "剩 " + endLeft + " 个", Color.WHITE, 60);
            }
            if (endPhase) {
                endT += dt;
                float step = 0.08f;
                while (endIdx < N * N && endT > 0.8f + endCount() * step) {
                    int id = endIdx++;
                    if (grid.cell[id] == PopGrid.EMPTY) continue;
                    Fx f = fxPool.isEmpty() ? new Fx() : fxPool.remove(fxPool.size() - 1);
                    f.x = BX + (id % N + 0.5f) * CELL; f.y = BY + (id / N + 0.5f) * CELL; f.t = 0; f.delay = 0; f.color = grid.cell[id]; f.burst = false;
                    fxs.add(f);
                    grid.cell[id] = PopGrid.EMPTY;
                    poppedAtEnd++;
                    sound(Sfx.BONUS);
                }
                float doneAt = 0.8f + endLeft * step + 0.3f;
                if (endT > doneAt && endBonus >= 0 && !bonusGiven) {
                    bonusGiven = true;
                    if (endBonus > 0) {
                        score += endBonus; scorePulse = 1;
                        pop(W / 2, 470, "奖励 +" + endBonus, Color.rgb(255, 213, 79), 70);
                        sound(Sfx.TARGET);
                    }
                    if (!reached && score >= target()) { reached = true; targetPulse = 1; }
                }
                if (endT > doneAt + 1.3f) { endPhase = false; bonusGiven = false; poppedAtEnd = 0; boardDone(); }
            }
        }

        private int poppedAtEnd;
        private boolean bonusGiven;

        private int endCount() { return poppedAtEnd; }

        private void burst(float x, float y, int color, int n) {
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
                double a = -Math.PI * random.nextFloat();
                float sp = 200 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.45f + random.nextFloat() * 0.35f; b.color = color; b.star = i % 3 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.1f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n1 = 7.5625f, d1 = 2.75f;
            if (t < 1 / d1) return n1 * t * t;
            if (t < 2 / d1) { t -= 1.5f / d1; return n1 * t * t + 0.75f; }
            if (t < 2.5f / d1) { t -= 2.25f / d1; return n1 * t * t + 0.9375f; }
            t -= 2.625f / d1; return n1 * t * t + 0.984375f;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(255, 224, 178), Color.rgb(244, 143, 177), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景里慢慢飘的小方块
            for (int i = 0; i < 14; i++) {
                float px = (i * 523) % 1600, py = ((i * 311) + time * (12 + i % 4 * 5)) % 1000 - 50;
                if (px > BX - 60 && px < BX + N * CELL + 60) continue;
                c.save();
                c.rotate(time * 20 + i * 40, X(px), Y(py));
                paint.setColor((BASE[i % 5] & 0x00FFFFFF) | (60 << 24));
                rect.set(X(px - 22), Y(py - 22), X(px + 22), Y(py + 22));
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                c.restore();
            }
            // 棋盘底板
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(X(BX - 16), Y(BY - 16), X(BX + N * CELL + 16), Y(BY + N * CELL + 16));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            paint.setColor(Color.argb(60, 120, 60, 80));
            rect.set(X(BX - 4), Y(BY - 4), X(BX + N * CELL + 4), Y(BY + N * CELL + 4));
            c.drawRoundRect(rect, 18 * s, 18 * s, paint);

            // 方块
            float hk = state == PLAY && hoverN > 0 && animT >= animEnd ? easeOutBack(Math.min(1, hoverT / 0.22f)) : 0;
            c.save();
            c.clipRect(X(BX - 4), Y(BY - 4 - 900), X(BX + N * CELL + 4), Y(BY + N * CELL + 4));
            for (int i = 0; i < N * N; i++) {
                int v = grid.cell[i];
                if (v == PopGrid.EMPTY) continue;
                int r = i / N, col = i % N;
                float pr = progress(animT, rDelay[i], rDur[i]);
                float dr = rDur[i] > 0 ? r0[i] + (r - r0[i]) * easeOutBounce(pr) : r;
                float pc = progress(animT, cDelay[i], 0.3f);
                float dc = c0[i] != col ? c0[i] + (col - c0[i]) * easeInOutCubic(pc) : col;
                float sqx = 1, sqy = 1;
                float since = animT - rDelay[i] - rDur[i];
                if (rDur[i] > 0 && since > 0 && since < 0.22f) {   // 落地：压扁再弹回
                    float p = since / 0.22f, sq = (float) Math.sin(p * Math.PI) * (1 - p) * 0.16f;
                    sqx = 1 + sq; sqy = 1 - sq;
                }
                float wx = wig[i] > 0 ? (float) Math.sin(wig[i] * 22) * 8 * wig[i] : 0;
                boolean hov = inHover[i];
                float lift = hov ? 1 + 0.07f * hk : 1;
                drawBlock(c, BX + dc * CELL + wx, BY + dr * CELL, v, 255, sqx * lift, sqy * lift, hov ? hk : 0);
            }
            c.restore();
            // 光标
            if (state == PLAY || state == PAUSE) {
                float bob = 1 + 0.05f * (float) Math.sin(time * 6);
                float x0 = BX + curX * CELL + CELL / 2, y0 = BY + curY * CELL + CELL / 2, half = CELL / 2 * bob + 4;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7 * s);
                paint.setColor(Color.argb(90, 0, 0, 0));
                rect.set(X(x0 - half + 2), Y(y0 - half + 3), X(x0 + half + 2), Y(y0 + half + 3));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                paint.setColor(Color.WHITE);
                rect.set(X(x0 - half), Y(y0 - half), X(x0 + half), Y(y0 + half));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                paint.setStyle(Paint.Style.FILL);
                // 预告：消掉能得多少分
                if (hoverN >= 2 && animT >= animEnd && !endPhase && state == PLAY) {
                    String ps = hoverN + " 个 +" + PopGrid.points(hoverN);
                    text.setTextSize(30 * s * (0.8f + 0.2f * hk));
                    float tw = text.measureText(ps) + 26 * s, py = y0 - half - 30;
                    if (py < BY - 10) py = y0 + half + 34;
                    paint.setColor(Color.argb((int) (220 * Math.min(1, hk)), 60, 30, 50));
                    rect.set(X(x0) - tw / 2, Y(py - 22), X(x0) + tw / 2, Y(py + 22));
                    c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                    text.setColor(Color.argb((int) (255 * Math.min(1, hk)), 255, 255, 255));
                    c.drawText(ps, X(x0), Y(py + 10), text);
                }
            }
            for (Fx f : fxs) {   // 破掉：先胀一下再缩没，带一点转
                if (f.delay > 0) { drawBlock(c, f.x - CELL / 2, f.y - CELL / 2, f.color, 255, 1, 1, 0); continue; }
                float t = Math.min(1, f.t / 0.3f);
                float k = t < 0.3f ? 1 + 0.18f * easeOutCubic(t / 0.3f) : 1.18f * (1 - easeInCubic((t - 0.3f) / 0.7f));
                c.save();
                c.rotate(t * 40, X(f.x), Y(f.y));
                drawBlock(c, f.x - CELL / 2, f.y - CELL / 2, f.color, (int) (255 * (1 - t * 0.5f)), k, k, 1 - t);
                c.restore();
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(28 * s);
                    text.setColor((light[b.color] & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((BASE[b.color] & 0x00FFFFFF) | (a << 24));
                    rect.set(X(b.x - 6), Y(b.y - 6), X(b.x + 6), Y(b.y + 6));
                    c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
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

        private static float progress(float t, float delay, float dur) {
            if (dur <= 0) return 1;
            return Math.max(0, Math.min(1, (t - delay) / dur));
        }

        /** 方块：左上角 (x,y)，带高光和小图案。glow 是选中时的发亮程度。 */
        private void drawBlock(Canvas c, float x, float y, int v, int alpha, float sx, float sy, float glow) {
            float cx = X(x + CELL / 2), cy = Y(y + CELL / 2), half = (CELL / 2 - 3) * s;
            c.save();
            c.scale(sx, sy, cx, cy + half);   // 以底边为支点压扁，像落在地上
            paint.setColor((dark[v] & 0x00FFFFFF) | (alpha << 24));
            rect.set(cx - half, cy - half, cx + half, cy + half);
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            paint.setColor((BASE[v] & 0x00FFFFFF) | (alpha << 24));
            rect.set(cx - half, cy - half, cx + half, cy + half - 6 * s);
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            paint.setColor((light[v] & 0x00FFFFFF) | ((alpha * 170 / 255) << 24));
            rect.set(cx - half + 7 * s, cy - half + 6 * s, cx + half - 7 * s, cy - half + 18 * s);
            c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            if (glow > 0) {
                paint.setColor(Color.argb((int) (alpha * 0.35f * Math.min(1, glow)), 255, 255, 255));
                rect.set(cx - half, cy - half, cx + half, cy + half);
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            }
            c.save();
            c.translate(cx, cy + 1 * s);
            c.scale(half * 0.42f, half * 0.42f);
            paint.setColor(Color.argb(alpha * 210 / 255, 255, 255, 255));
            c.drawPath(shapes[v], paint);
            c.restore();
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 80, 30, 50));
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
            float wa = Math.max(pw("得分 888888", size), pw(a, size)), wb = Math.max(pw("最高 888888", size), pw(b, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa / 2, cy + size * 2.1f, b, size, Color.rgb(255, 236, 179), 1, Math.max(wa, wb));
            String ts = (reached ? "✔ 目标 " : "目标 ") + target();
            float wt = Math.max(pw("✔ 目标 888888", size), pw(ts, size));
            pill(c, w / 2f, cy, ts, size, reached ? Color.rgb(204, 255, 144) : Color.WHITE, 1 + 0.1f * (float) Math.sin(targetPulse * Math.PI * 2) * targetPulse, wt);
            String ls = "第 " + level + " 关";
            float wl = Math.max(pw("第 88 关", size), pw(ls, size));
            pill(c, right - wl / 2, cy, ls, size, Color.WHITE, 1, wl);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, right - wbb / 2, cy + size * 2.1f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
            // 离目标的进度条
            float bw = N * CELL * s, bh = 12 * s, bx = X(BX), by = Y(BY - 40);
            paint.setColor(Color.argb(70, 80, 30, 50));
            rect.set(bx, by, bx + bw, by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            int lo = level > 1 ? PopGrid.target(level - 1, baby) : 0;
            float p = Math.max(0, Math.min(1, (shownScore - lo) / Math.max(1f, target() - lo)));
            paint.setColor(reached ? Color.rgb(139, 195, 74) : Color.rgb(255, 213, 79));
            rect.set(bx, by, bx + bw * p, by + bh);
            if (p > 0.01f) c.drawRoundRect(rect, bh / 2, bh / 2, paint);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.54f, ch = h * 0.6f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 74, 40, 64));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(255, 213, 79);
            if (state == TITLE) {
                title = "消灭方块"; tc = Color.rgb(255, 171, 145);
                sub = (level > 1 ? "◀  " : "     ") + "从第 " + level + " 关开始" + (level < unlocked ? "  ▶" : "     ");
                l1 = "方向键移动 · OK 消掉连在一起的同色方块";
                l2 = "一次消得越多分越高！目标分 " + target();
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "第 " + level + " 关 · 得分 " + score;
                l1 = "◀ 重新开始这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == CLEAR) {
                title = "第 " + level + " 关过关！"; tc = Color.rgb(178, 255, 89);
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "下一关目标 " + PopGrid.target(level + 1, baby) + " 分";
                hint = "按 OK 键去下一关";
            } else {
                title = "真棒！"; tc = Color.WHITE;
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "玩到第 " + level + " 关，离目标只差 " + Math.max(0, target() - score) + " 分";
                hint = "按 OK 再挑战这一关";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.19f, text);
            text.setColor(Color.rgb(255, 213, 79));
            float subK = state == TITLE ? 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI) : 1;
            text.setTextSize(h * (state == CLEAR || state == OVER ? 0.058f : 0.048f) * subK);
            c.drawText(sub, cx, y + ch * 0.35f, text);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.49f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.58f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.7f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
