package com.jack.tvgomoku;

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
 * 五子棋：15×15 棋盘，黑先，横竖斜连成五个就赢。
 * 开始卡片上 ◀ ▶ 选：和电脑下（简单 / 普通 / 困难）或者两个人轮流下。
 * 方向键移动光标，OK 落子；手柄 X / 菜单键 悔棋（暂停卡片上也能悔棋）。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：电脑下得更松（常常不堵），停一会儿会提示一步好棋，胜场单独记。
 */
public class GomokuActivity extends Activity {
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
        private static final int N = Gomoku.N;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        // 棋盘：边长 790，左上角 (405, 95)，网格离边 35
        private static final float BX = 405, BY = 95, BS = 790, MARGIN = 35, CELL = (BS - MARGIN * 2) / (N - 1), STONE_R = CELL * 0.45f;

        private static final int[] STARS = {3 * N + 3, 3 * N + 11, 7 * N + 7, 11 * N + 3, 11 * N + 11};

        static final class Fade { int cell, color; float t; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Gomoku g = new Gomoku();
        private final float[] placeAge = new float[N * N];
        private final ArrayList<Fade> fades = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        // 模式：普通版 0 简单 1 普通 2 困难 3 双人；宝宝模式只有 0 和电脑玩、1 双人
        private final String[] modeNames = baby ? new String[]{"和电脑玩", "两个人玩"} : new String[]{"电脑·简单", "电脑·普通", "电脑·困难", "两个人玩"};
        private final String sfxKey = baby ? "_baby" : "";
        private int mode, menuSel, menuCount;
        private int state = TITLE, cur = 7 * N + 7, winner, hintCell = -1;
        private int[] winLine;
        private int[] wins = new int[4];
        private int score1, score2;   // 双人模式这次的比分
        private float curX, curY, curFromX, curFromY, curT = 1;
        private float time, cardT, winT, idleT, hudPulse, turnT, menuT = 1, overDelay;
        private boolean thinking;
        private float thinkT;
        private int aiToken;
        private volatile int aiResult = -1, aiResultToken;
        private Shader bg, wood;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("gomoku", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.min(prefs.getInt("mode" + sfxKey, 0), modeNames.length - 1);
            for (int i = 0; i < 4; i++) wins[i] = prefs.getInt("win" + i + sfxKey, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            curX = cx(cur); curY = cy(cur);
            java.util.Arrays.fill(placeAge, 9);
            // 开始画面的棋盘上摆几颗装饰棋子
            int[] demo = {7 * N + 7, 7 * N + 8, 6 * N + 8, 8 * N + 6, 6 * N + 6, 5 * N + 9, 8 * N + 8};
            for (int d : demo) g.place(d);
            menuSel = mode;
            setFocusable(true);
        }

        private boolean vsCpu() { return !(baby ? mode == 1 : mode == 3); }
        private int level() { return baby ? Gomoku.BABY : mode; }
        private boolean cpuTurn() { return state == PLAY && vsCpu() && g.turn() == Gomoku.WHITE && winLine == null; }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            g.reset();
            java.util.Arrays.fill(placeAge, 9);
            fades.clear(); bits.clear(); pops.clear();
            winLine = null; winner = 0; hintCell = -1; idleT = 0; thinking = false; aiToken++;
            moveCursor(7 * N + 7, false);
            state = PLAY; turnT = 0;
            prefs.edit().putInt("mode" + sfxKey, mode).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            startTurn();
        }

        private void startTurn() {
            turnT = 0; idleT = 0; hintCell = -1;
            if (g.full()) { finish(0); return; }
            if (cpuTurn()) startAi();
            else if (baby && vsCpu() && g.moves > 0) hintCell = g.bestMove(g.turn(), Gomoku.NORMAL, random);
        }

        private void startAi() {
            thinking = true; thinkT = 0; aiResult = -1;
            final int token = ++aiToken;
            final Gomoku copy = g.copy();
            final int p = g.turn(), lv = level();
            new Thread(new Runnable() {
                @Override public void run() {
                    int m = copy.bestMove(p, lv, new Random());
                    aiResultToken = token;
                    aiResult = m;
                }
            }).start();
        }

        private void put(int i) {
            int p = g.turn();
            if (!g.place(i)) return;
            placeAge[i] = 0;
            hudPulse = 1;
            sound(p == Gomoku.BLACK ? Sfx.BLACK : Sfx.WHITE);
            int[] line = g.winLine(i);
            if (line != null) { winLine = line; winT = 0; finish(p); return; }
            startTurn();
        }

        private void finish(int who) {
            winner = who;
            state = OVER;
            overDelay = who == 0 ? 0.5f : 1.5f;
            cardT = 0; menuSel = 0; menuT = 1;
            thinking = false;
            boolean humanWin = who != 0 && (!vsCpu() || who == Gomoku.BLACK);
            if (vsCpu() && who == Gomoku.BLACK) {
                int m = baby ? 0 : mode;
                wins[m]++;
                prefs.edit().putInt("win" + m + sfxKey, wins[m]).apply();
            }
            if (!vsCpu()) { if (who == Gomoku.BLACK) score1++; else if (who == Gomoku.WHITE) score2++; }
            if (music != null) music.pause();
            sound(humanWin || who == 0 ? Sfx.WIN : Sfx.LOSE);
            if (humanWin && winLine != null) for (int k = 0; k < 5; k++) sparks(cx(winLine[k]), cy(winLine[k]), 10);
        }

        /** 悔棋：和电脑下时退到轮到自己（黑）为止。 */
        private void undo() {
            if (g.moves == 0) { sound(Sfx.CLICK); return; }
            aiToken++; thinking = false;
            int n = 1;
            if (vsCpu()) {
                n = g.turn() == Gomoku.BLACK ? 2 : 1;   // 轮到黑：最后一手是电脑的，连电脑那手一起退
                if (n > g.moves) n = g.moves;
            }
            for (int k = 0; k < n; k++) {
                int i = g.last();
                Fade f = new Fade(); f.cell = i; f.color = g.b[i]; f.t = 0; fades.add(f);
                g.undo();
                placeAge[i] = 9;
                if (k == n - 1) moveCursor(i, true);
            }
            winLine = null; winner = 0;
            state = PLAY; lastFrame = 0;
            sound(Sfx.UNDO);
            pop(W / 2, 120, "悔一步", Color.rgb(129, 212, 250), 44);
            if (musicOn && music != null) music.resume();
            startTurn();
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; menuSel = 0; menuT = 1; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; menuSel = 0; menuT = 1;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; menuT = 1; menuSel = mode; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private static boolean isUndo(int k) {
            return k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_DEL;
        }

        private void moveCursor(int i, boolean snd) {
            if (i == cur && curT >= 1) return;
            curFromX = curX; curFromY = curY; curT = 0;
            cur = i;
            idleT = 0;
            if (snd) sound(Sfx.MOVE);
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isUndo(k)) { if (repeat == 0) undo(); return true; }
                if (isOk(k)) {
                    if (repeat == 0 && !cpuTurn() && winLine == null) {
                        if (g.b[cur] == Gomoku.EMPTY) put(cur);
                        else { sound(Sfx.CLICK); placeAge[cur] = Math.min(placeAge[cur], 0.18f); }   // 已经有子：轻轻抖一下
                    }
                    return true;
                }
                int r = cur / N, c = cur % N;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: r = Math.max(0, r - 1); break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = Math.min(N - 1, r + 1); break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(N - 1, c + 1); break;
                    default: return false;
                }
                if (r * N + c != cur) moveCursor(r * N + c, true);
                return true;
            }
            if (repeat > 0) return true;
            if (state == OVER && cardT <= 0) return true;
            menuCount = state == TITLE ? modeNames.length : state == PAUSE ? 3 : 2;
            if (isUndo(k) && (state == PAUSE || state == OVER)) { undo(); return true; }
            if (isOk(k)) {
                sound(Sfx.CLICK);
                if (state == TITLE) { mode = menuSel; newGame(); }
                else if (state == PAUSE) {
                    if (menuSel == 0) { state = PLAY; lastFrame = 0; if (musicOn && music != null) music.resume(); }
                    else if (menuSel == 1) undo();
                    else newGame();
                } else {
                    if (menuSel == 0) newGame(); else undo();
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (menuSel > 0) { menuSel--; menuT = 0; sound(Sfx.MOVE); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (menuSel < menuCount - 1) { menuSel++; menuT = 0; sound(Sfx.MOVE); }
                    return true;
            }
            return false;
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
            aiToken++;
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
            for (Iterator<Fade> it = fades.iterator(); it.hasNext(); ) { Fade f = it.next(); f.t += dt; if (f.t >= 0.3f) it.remove(); }
            for (int i = 0; i < N * N; i++) if (placeAge[i] < 9) placeAge[i] += dt;
            curT = Math.min(1, curT + dt / 0.14f);
            float e = easeOutCubic(curT);
            curX = curFromX + (cx(cur) - curFromX) * e;
            curY = curFromY + (cy(cur) - curFromY) * e;
            hudPulse = Math.max(0, hudPulse - dt * 4);
            menuT = Math.min(1, menuT + dt / 0.2f);
            turnT += dt;
            if (state == OVER) {
                winT += dt;
                if (overDelay > 0) overDelay -= dt;
                else cardT = Math.min(1, cardT + dt / 0.4f);
            } else cardT = Math.min(1, cardT + dt / 0.4f);
            if (state != PLAY) return;
            idleT += dt;
            if (thinking) {
                thinkT += dt;
                if (aiResult >= 0 && aiResultToken == aiToken && thinkT >= 0.7f) {
                    thinking = false;
                    int m = aiResult;
                    aiResult = -1;
                    if (g.b[m] == Gomoku.EMPTY) { moveCursor(m, false); put(m); }
                }
            }
            if (baby && hintCell >= 0 && idleT > 2.5f && idleT - dt <= 2.5f) sound(Sfx.HINT);
        }

        private void sparks(float x, float y, int n) {
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(255, 138, 128), Color.rgb(129, 212, 250), Color.rgb(178, 255, 89)};
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 180 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 250;
                b.max = b.life = 0.7f + random.nextFloat() * 0.5f; b.color = cols[i % 4]; b.star = i % 2 == 0;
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
        private static float cx(int i) { return BX + MARGIN + (i % N) * CELL; }
        private static float cy(int i) { return BY + MARGIN + (i / N) * CELL; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(62, 39, 35), Color.rgb(38, 50, 56), Shader.TileMode.CLAMP);
                wood = new LinearGradient(X(BX), Y(BY), X(BX + BS), Y(BY + BS), Color.rgb(240, 200, 120), Color.rgb(214, 160, 88), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留的透明度让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawBoard(c);
            drawSide(c, true);
            drawSide(c, false);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(30 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
                }
            }
            for (Pop p : pops) {
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 60 * easeOutCubic(t);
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

        private void drawBoard(Canvas c) {
            // 阴影 + 木头
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(X(BX + 10), Y(BY + 14), X(BX + BS + 10), Y(BY + BS + 14));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(wood);
            rect.set(X(BX), Y(BY), X(BX + BS), Y(BY + BS));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setShader(null);
            // 木纹
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * s);
            paint.setColor(Color.argb(28, 120, 70, 20));
            for (int i = 0; i < 9; i++) {
                float yy = BY + 40 + i * 88;
                rect.set(X(BX - 200 + i * 37 % 120), Y(yy), X(BX + BS + 200), Y(yy + 60 + i % 3 * 20));
                c.drawArc(rect, 200, 140, false, paint);
            }
            // 网格
            paint.setColor(Color.rgb(110, 72, 34));
            paint.setStrokeWidth(2.2f * s);
            float x0 = BX + MARGIN, y0 = BY + MARGIN, x1 = x0 + CELL * (N - 1), y1 = y0 + CELL * (N - 1);
            for (int i = 0; i < N; i++) {
                c.drawLine(X(x0 + i * CELL), Y(y0), X(x0 + i * CELL), Y(y1), paint);
                c.drawLine(X(x0), Y(y0 + i * CELL), X(x1), Y(y0 + i * CELL), paint);
            }
            paint.setStrokeWidth(4 * s);
            c.drawRect(X(x0), Y(y0), X(x1), Y(y1), paint);
            paint.setStyle(Paint.Style.FILL);
            for (int st : STARS) c.drawCircle(X(cx(st)), Y(cy(st)), 6 * s, paint);

            // 提示（宝宝模式）：一颗半透明的棋子一闪一闪
            if (state == PLAY && baby && hintCell >= 0 && idleT > 2.5f && g.b[hintCell] == Gomoku.EMPTY && !thinking) {
                float a = Math.min(1, (idleT - 2.5f) / 0.4f) * (0.55f + 0.45f * (float) Math.sin(time * 5));
                float k = easeOutBack(Math.min(1, (idleT - 2.5f) / 0.4f));
                paint.setColor(Color.argb((int) (120 * a), 255, 235, 59));
                c.drawCircle(X(cx(hintCell)), Y(cy(hintCell)), STONE_R * 1.35f * k * s, paint);
                drawStone(c, cx(hintCell), cy(hintCell), STONE_R * k, g.turn(), (int) (150 * a));
                text.setTextSize(30 * s);
                text.setColor(Color.argb((int) (255 * a), 255, 255, 255));
                c.drawText("★", X(cx(hintCell)), Y(cy(hintCell) - STONE_R * 1.5f), text);
            }
            // 棋子
            int last = g.last();
            for (int i = 0; i < N * N; i++) {
                int p = g.b[i];
                if (p == 0) continue;
                float age = placeAge[i], r = STONE_R, yoff = 0;
                int alpha = 255;
                if (age < 0.35f) {   // 落子：从上方落下、放大回弹
                    float t = age / 0.35f;
                    r = STONE_R * (0.6f + 0.4f * easeOutBack(t));
                    yoff = -30 * (1 - easeOutCubic(t));
                    alpha = (int) (255 * Math.min(1, t * 3));
                    // 落下时的涟漪
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(3 * s);
                    paint.setColor(Color.argb((int) (160 * (1 - t)), 255, 255, 255));
                    c.drawCircle(X(cx(i)), Y(cy(i)), STONE_R * (1 + easeOutCubic(t) * 0.9f) * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                if (winLine != null && inLine(i)) r *= 1 + 0.08f * (float) Math.sin(winT * 6 + i);
                drawStone(c, cx(i), cy(i) + yoff, r, p, alpha);
                if (i == last && winLine == null) {   // 最后一手：红点
                    paint.setColor(Color.rgb(239, 83, 80));
                    c.drawCircle(X(cx(i)), Y(cy(i) + yoff), (5 + 1.5f * (float) Math.sin(time * 5)) * s, paint);
                }
            }
            for (Fade f : fades) {   // 悔棋：缩小消失
                float t = Math.min(1, f.t / 0.3f);
                drawStone(c, cx(f.cell), cy(f.cell), STONE_R * (1 - easeInCubic(t)), f.color, (int) (255 * (1 - t)));
            }
            // 连成五个：金色的线慢慢画过去
            if (winLine != null) {
                float t = easeInOutCubic(Math.min(1, winT / 0.6f));
                float ax = cx(winLine[0]), ay = cy(winLine[0]), bx = cx(winLine[4]), by = cy(winLine[4]);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(14 * s);
                paint.setColor(Color.argb(200, 255, 213, 79));
                c.drawLine(X(ax), Y(ay), X(ax + (bx - ax) * t), Y(ay + (by - ay) * t), paint);
                paint.setStrokeWidth(5 * s);
                paint.setColor(Color.argb(230, 255, 255, 255));
                c.drawLine(X(ax), Y(ay), X(ax + (bx - ax) * t), Y(ay + (by - ay) * t), paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
            }
            // 光标
            if (state == PLAY || state == PAUSE) {
                boolean mine = !cpuTurn();
                if (mine && g.b[cur] == Gomoku.EMPTY && winLine == null) drawStone(c, curX, curY, STONE_R, g.turn(), 90);
                float pulse = 1 + 0.06f * (float) Math.sin(time * 6);
                float hs = CELL * 0.5f * pulse, len = CELL * 0.22f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(mine ? (g.turn() == Gomoku.BLACK ? Color.rgb(255, 82, 82) : Color.rgb(41, 121, 255)) : Color.argb(120, 120, 120, 120));
                for (int sx = -1; sx <= 1; sx += 2)
                    for (int sy = -1; sy <= 1; sy += 2) {
                        float px = curX + sx * hs, py = curY + sy * hs;
                        c.drawLine(X(px), Y(py), X(px - sx * len), Y(py), paint);
                        c.drawLine(X(px), Y(py), X(px), Y(py - sy * len), paint);
                    }
                paint.setStrokeCap(Paint.Cap.BUTT);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private boolean inLine(int i) {
            for (int k = 0; k < 5; k++) if (winLine[k] == i) return true;
            return false;
        }

        /** 棋子：黑子带一点灰色高光，白子带浅灰阴影。坐标是虚拟坐标。 */
        private void drawStone(Canvas c, float x, float y, float r, int p, int alpha) {
            if (r <= 0.5f) return;
            float X = X(x), Y = Y(y), R = r * s;
            paint.setColor(Color.argb(alpha * 70 / 255, 0, 0, 0));
            c.drawCircle(X + R * 0.12f, Y + R * 0.18f, R, paint);
            if (p == Gomoku.BLACK) {
                paint.setColor(Color.argb(alpha, 33, 33, 33));
                c.drawCircle(X, Y, R, paint);
                paint.setColor(Color.argb(alpha, 66, 66, 66));
                c.drawCircle(X - R * 0.12f, Y - R * 0.12f, R * 0.78f, paint);
                paint.setColor(Color.argb(alpha * 150 / 255, 200, 200, 200));
                c.drawCircle(X - R * 0.36f, Y - R * 0.38f, R * 0.2f, paint);
            } else {
                paint.setColor(Color.argb(alpha, 189, 189, 189));
                c.drawCircle(X, Y, R, paint);
                paint.setColor(Color.argb(alpha, 250, 250, 250));
                c.drawCircle(X - R * 0.08f, Y - R * 0.1f, R * 0.88f, paint);
                paint.setColor(Color.argb(alpha, 255, 255, 255));
                c.drawCircle(X - R * 0.36f, Y - R * 0.38f, R * 0.22f, paint);
            }
        }

        /** 两边的玩家牌：轮到谁，谁的牌发亮、轻轻跳。 */
        private void drawSide(Canvas c, boolean black) {
            float px = black ? 200 : 1400, py = 470;
            int p = black ? Gomoku.BLACK : Gomoku.WHITE;
            boolean active = state == PLAY && winLine == null && g.turn() == p;
            boolean won = winLine != null && winner == p;
            float bounce = active ? easeOutBack(Math.min(1, turnT / 0.35f)) : 0;
            float k = 1 + 0.06f * bounce + (won ? 0.05f * (float) Math.sin(time * 5) : 0);
            c.save();
            c.scale(k, k, X(px), Y(py));
            paint.setColor(active || won ? Color.argb(235, 255, 248, 225) : Color.argb(150, 255, 255, 255));
            rect.set(X(px - 150), Y(py - 170), X(px + 150), Y(py + 170));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
            if (active || won) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * s);
                paint.setColor(won ? Color.rgb(255, 193, 7) : Color.argb((int) (160 + 90 * Math.sin(time * 5)), 255, 167, 38));
                c.drawRoundRect(rect, 34 * s, 34 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawStone(c, px, py - 60, 62, p, 255);
            String name;
            if (vsCpu()) name = black ? "你" : "电脑";
            else name = black ? "黑棋" : "白棋";
            text.setTextSize(52 * s);
            text.setColor(Color.rgb(62, 39, 35));
            c.drawText(name, X(px), Y(py + 60), text);
            String sub;
            if (won) sub = "赢啦！";
            else if (active && !black && vsCpu()) {
                int dots = (int) (time * 3) % 4;
                sub = "想一想" + "...".substring(0, dots) + "   ".substring(dots);
            } else if (active) sub = "该你啦";
            else sub = "";
            text.setTextSize(36 * s);
            text.setColor(won ? Color.rgb(230, 81, 0) : Color.rgb(121, 85, 72));
            c.drawText(sub, X(px), Y(py + 120), text);
            c.restore();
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
            float size = h * 0.036f, cy = h * 0.055f, left = w * 0.025f, right = w * 0.975f;
            String a = "第 " + g.moves + " 手";
            float wa = pw("第 888 手", size);
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.06f * (float) Math.sin(hudPulse * Math.PI), wa);
            String b;
            float wb;
            if (vsCpu()) { b = "赢了 " + wins[baby ? 0 : mode] + " 局"; wb = pw("赢了 8888 局", size); }
            else { b = "黑 " + score1 + " : " + score2 + " 白"; wb = pw("黑 888 : 888 白", size); }
            pill(c, left + wa + size * 0.5f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            String m = modeNames[mode];
            float wm = pw("电脑·困难", size);
            pill(c, right - wm / 2, cy, m, size, Color.rgb(178, 235, 242), 1, wm);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, cy + size * 2.0f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.56f, ch = h * 0.58f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 62, 39, 35));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1;
            String[] items;
            int tc = Color.rgb(255, 224, 130);
            if (state == TITLE) {
                title = "五子棋"; sub = "横、竖、斜，连成五个就赢";
                l1 = "方向键移动 · OK 落子 · 手柄 X 悔棋";
                items = modeNames;
            } else if (state == PAUSE) {
                title = "休息一下"; tc = Color.rgb(255, 213, 79); sub = "已经下了 " + g.moves + " 手";
                l1 = "再按 返回 退出";
                items = new String[]{"继续", "悔棋", "重新开始"};
            } else {
                boolean cpuWon = vsCpu() && winner == Gomoku.WHITE;
                if (winner == 0) { title = "平局，都很棒！"; sub = "棋盘下满啦"; }
                else if (vsCpu()) { title = cpuWon ? "差一点点！" : "你赢啦！"; sub = cpuWon ? "电脑连成了五个，再来一局吧" : "连成五个，真厉害！"; }
                else { title = winner == Gomoku.BLACK ? "黑棋赢啦！" : "白棋赢啦！"; sub = "两个人都下得很棒"; }
                tc = cpuWon ? Color.WHITE : Color.rgb(255, 224, 130);
                l1 = "按 返回 换个玩法";
                items = new String[]{"再来一局", "悔一步"};
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.19f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.038f);
            c.drawText(sub, cx, y + ch * 0.32f, text);
            // 菜单：◀ ▶ 选，选中的放大发亮
            float isz = h * 0.036f, gap = isz * 0.8f, total = 0;
            float[] iw = new float[items.length];
            for (int i = 0; i < items.length; i++) { iw[i] = pw(items[i], isz) + isz * 0.4f; total += iw[i]; }
            total += gap * (items.length - 1);
            float ix = cx - total / 2, iy = y + ch * 0.5f;
            for (int i = 0; i < items.length; i++) {
                boolean sel = i == menuSel;
                float k = sel ? 0.9f + 0.18f * easeOutBack(menuT) : 0.92f;
                float mx = ix + iw[i] / 2;
                c.save();
                c.scale(k, k, mx, iy);
                paint.setColor(sel ? Color.rgb(255, 193, 7) : Color.argb(70, 255, 255, 255));
                rect.set(ix, iy - isz * 0.95f, ix + iw[i], iy + isz * 0.95f);
                c.drawRoundRect(rect, isz, isz, paint);
                text.setTextSize(isz);
                text.setColor(sel ? Color.rgb(62, 39, 35) : Color.WHITE);
                c.drawText(items[i], mx, iy + isz * 0.36f, text);
                c.restore();
                ix += iw[i] + gap;
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText("◀ ▶ 选择", cx, y + ch * 0.64f, text);
            c.drawText(l1, cx, y + ch * 0.73f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.82f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.042f);
            c.drawText("按 OK 键确定", cx, y + ch * 0.94f, text);
            c.restore();
        }
    }
}
