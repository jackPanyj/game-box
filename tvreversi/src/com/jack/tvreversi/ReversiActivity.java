package com.jack.tvreversi;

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
 * 黑白棋：8×8，黑先。下子要夹住对方的棋子，夹住的全部翻过来；没地方下就跳过，最后谁的棋子多谁赢。
 * 开始卡片上 ◀ ▶ 选：和电脑下（简单 / 普通 / 困难）或者两个人轮流下。
 * 方向键移动光标，OK 落子（能下的格子有小圆点）；手柄 X / 菜单键 悔棋（暂停卡片上也能悔棋）。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：电脑用最简单的下法，停一会儿会用星星提示一步好棋，胜场单独记。
 */
public class ReversiActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final float BX = 440, BY = 110, BS = 720, CELL = BS / 8, DISC_R = CELL * 0.4f, FLIP_T = 0.34f;
        private static final int BLACK = Reversi.BLACK, WHITE = Reversi.WHITE, EMPTY = Reversi.EMPTY;

        static final class Fade { int cell, color; float t; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Reversi g = new Reversi();
        private final float[] placeAge = new float[64];
        private final float[] flipT = new float[64];      // <0 等待（错开）、0..1 翻转中、>=1 完成
        private final int[] prevColor = new int[64];
        private final int[] flipped = new int[64];
        private final ArrayList<int[]> history = new ArrayList<>();   // 每一手之前的棋盘 + 轮到谁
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
        private final String[] modeNames = baby ? new String[]{"和电脑玩", "两个人玩"} : new String[]{"电脑·简单", "电脑·普通", "电脑·困难", "两个人玩"};
        private final String keySuffix = baby ? "_baby" : "";
        private int mode, menuSel, menuCount;
        private int state = TITLE, cur = 19, hintCell = -1, lastMove = -1, winner;
        private final int[] wins = new int[4];
        private int score1, score2;
        private float curX, curY, curFromX, curFromY, curT = 1;
        private float time, cardT, idleT, turnT, menuT = 1, overDelay, passT;
        private boolean passing, counting;
        private int passWho, countIdx, countB, countW;
        private float countTimer, countPulseB, countPulseW, shownB = 2, shownW = 2;
        private boolean thinking;
        private float thinkT;
        private int aiToken;
        private volatile int aiResult = -1, aiResultToken;
        private Shader bg, felt;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("reversi", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.min(prefs.getInt("mode" + keySuffix, 0), modeNames.length - 1);
            menuSel = mode;
            for (int i = 0; i < 4; i++) wins[i] = prefs.getInt("win" + i + keySuffix, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            g.reset();
            java.util.Arrays.fill(placeAge, 9);
            java.util.Arrays.fill(flipT, 9);
            curX = cx(cur); curY = cy(cur);
            setFocusable(true);
        }

        private boolean vsCpu() { return !(baby ? mode == 1 : mode == 3); }
        private int level() { return baby ? Reversi.EASY : mode; }
        private boolean cpuTurn() { return vsCpu() && g.turn == WHITE; }
        private boolean busy() { return passing || counting || state != PLAY; }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            g.reset();
            java.util.Arrays.fill(placeAge, 9);
            java.util.Arrays.fill(flipT, 9);
            for (int i : new int[]{27, 28, 35, 36}) placeAge[i] = 0;
            history.clear(); fades.clear(); bits.clear(); pops.clear();
            hintCell = -1; lastMove = -1; idleT = 0; thinking = false; aiToken++;
            passing = false; counting = false; winner = 0;
            shownB = 2; shownW = 2;
            moveCursor(19, false);
            state = PLAY;
            prefs.edit().putInt("mode" + keySuffix, mode).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            startTurn();
        }

        private void startTurn() {
            turnT = 0; idleT = 0; hintCell = -1;
            if (g.over()) { startCount(); return; }
            if (!g.hasMove(g.b, g.turn)) {   // 没地方下：先说一声，再跳过
                passing = true; passT = 0; passWho = g.turn;
                sound(Sfx.PASS);
                return;
            }
            if (cpuTurn()) startAi();
            else {
                if (baby) hintCell = g.hintMove(g.turn);
                if (g.b[cur] != EMPTY || !g.legal(cur, g.turn)) {   // 光标停在不能下的地方：挪到最近的能下的格子
                    int best = -1, bd = 99;
                    for (int i = 0; i < 64; i++) {
                        if (!g.legal(i, g.turn)) continue;
                        int d = Math.abs(i / 8 - cur / 8) + Math.abs(i % 8 - cur % 8);
                        if (d < bd) { bd = d; best = i; }
                    }
                    if (best >= 0 && bd > 0) moveCursor(best, false);
                }
            }
        }

        private void startAi() {
            thinking = true; thinkT = 0; aiResult = -1;
            final int token = ++aiToken;
            final Reversi copy = g.copy();
            final int p = g.turn, lv = level();
            new Thread(new Runnable() {
                @Override public void run() {
                    int m = copy.bestMove(p, lv, new Random());
                    aiResultToken = token;
                    aiResult = m;
                }
            }).start();
        }

        private void put(int i) {
            int p = g.turn;
            int[] snap = new int[65];
            System.arraycopy(g.b, 0, snap, 0, 64);
            snap[64] = g.turn;
            int n = g.move(i, flipped);
            if (n == 0) return;
            history.add(snap);
            placeAge[i] = 0;
            lastMove = i;
            int r0 = i / 8, c0 = i % 8;
            for (int k = 0; k < n; k++) {   // 被夹住的子：离得越远翻得越晚，一圈一圈翻过去
                int j = flipped[k];
                int d = Math.max(Math.abs(j / 8 - r0), Math.abs(j % 8 - c0));
                prevColor[j] = Reversi.other(p);
                flipT[j] = -0.12f - 0.09f * (d - 1);
            }
            sound(Sfx.PLACE);
            if (n >= 5) pop(cx(i), cy(i) - 50, "翻了 " + n + " 个！", Color.rgb(255, 213, 79), 40);
            startTurn();
        }

        private void startCount() {
            counting = true; countIdx = 0; countTimer = 0.5f; countB = 0; countW = 0;
            thinking = false;
        }

        private void finish() {
            counting = false;
            int b = g.count(BLACK), w = g.count(WHITE);
            winner = b > w ? BLACK : w > b ? WHITE : 0;
            state = OVER;
            overDelay = 0.6f;
            cardT = 0; menuSel = 0; menuT = 1;
            boolean humanWin = winner != 0 && (!vsCpu() || winner == BLACK);
            if (vsCpu() && winner == BLACK) {
                int m = baby ? 0 : mode;
                wins[m]++;
                prefs.edit().putInt("win" + m + keySuffix, wins[m]).apply();
            }
            if (!vsCpu()) { if (winner == BLACK) score1++; else if (winner == WHITE) score2++; }
            if (music != null) music.pause();
            sound(humanWin || winner == 0 ? Sfx.WIN : Sfx.LOSE);
            if (humanWin) {
                for (int i = 0; i < 64; i++) if (g.b[i] == winner && random.nextInt(3) == 0) sparks(cx(i), cy(i), 3);
            }
        }

        /** 悔棋：和电脑下时退到轮到自己（黑）为止。棋子翻回去、新下的子缩小消失。 */
        private void undo() {
            if (history.isEmpty()) { sound(Sfx.CLICK); return; }
            aiToken++; thinking = false; passing = false; counting = false;
            int[] snap = history.remove(history.size() - 1);
            while (vsCpu() && snap[64] == WHITE && !history.isEmpty()) snap = history.remove(history.size() - 1);
            for (int i = 0; i < 64; i++) {
                if (snap[i] == g.b[i]) continue;
                if (snap[i] == EMPTY) {
                    Fade f = new Fade(); f.cell = i; f.color = g.b[i]; fades.add(f);
                    placeAge[i] = 9;
                } else { prevColor[i] = g.b[i]; flipT[i] = 0; }
            }
            System.arraycopy(snap, 0, g.b, 0, 64);
            g.turn = snap[64];
            lastMove = -1; winner = 0;
            state = PLAY; lastFrame = 0;
            sound(Sfx.UNDO);
            pop(W / 2, 90, "悔一步", Color.rgb(129, 212, 250), 44);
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
                    if (repeat == 0 && !busy() && !cpuTurn()) {
                        if (g.legal(cur, g.turn)) put(cur);
                        else { sound(Sfx.CLICK); pop(cx(cur), cy(cur) - 40, "找有小圆点的格子", Color.WHITE, 34); }
                    }
                    return true;
                }
                int r = cur / 8, c = cur % 8;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: r = Math.max(0, r - 1); break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = Math.min(7, r + 1); break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(7, c + 1); break;
                    default: return false;
                }
                if (r * 8 + c != cur) moveCursor(r * 8 + c, true);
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

        private boolean flipping() {
            for (int i = 0; i < 64; i++) if (flipT[i] < 1) return true;
            return false;
        }

        private void update(float dt) {
            time += dt;
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; if (b.life <= 0) it.remove();
            }
            for (Iterator<Fade> it = fades.iterator(); it.hasNext(); ) { Fade f = it.next(); f.t += dt; if (f.t >= 0.3f) it.remove(); }
            for (int i = 0; i < 64; i++) {
                if (placeAge[i] < 9) placeAge[i] += dt;
                if (flipT[i] < 1) {
                    float before = flipT[i];
                    flipT[i] = Math.min(9, flipT[i] + dt / FLIP_T);
                    if (before < 0 && flipT[i] >= 0) sound(Sfx.FLIP);
                }
            }
            curT = Math.min(1, curT + dt / 0.14f);
            float e = easeOutCubic(curT);
            curX = curFromX + (cx(cur) - curFromX) * e;
            curY = curFromY + (cy(cur) - curFromY) * e;
            menuT = Math.min(1, menuT + dt / 0.2f);
            countPulseB = Math.max(0, countPulseB - dt * 5);
            countPulseW = Math.max(0, countPulseW - dt * 5);
            turnT += dt;
            if (!counting && state != OVER) {   // 平时：显示的数追着真实棋子数滚动
                shownB += (g.count(BLACK) - shownB) * Math.min(1, dt * 8);
                shownW += (g.count(WHITE) - shownW) * Math.min(1, dt * 8);
            }
            if (state == OVER) {
                if (overDelay > 0) overDelay -= dt;
                else cardT = Math.min(1, cardT + dt / 0.4f);
            } else cardT = Math.min(1, cardT + dt / 0.4f);
            if (state != PLAY) return;
            idleT += dt;
            if (passing) {
                passT += dt;
                if (passT >= 1.8f) { passing = false; g.pass(); startTurn(); }
                return;
            }
            if (counting) {   // 最后数子：一颗一颗数过去
                if (flipping()) return;
                countTimer -= dt;
                while (countTimer <= 0 && counting) {
                    if (countIdx >= 64) { finish(); break; }
                    int i = countIdx++;
                    if (g.b[i] == BLACK) { countB++; countPulseB = 1; placeAge[i] = 0.2f; sound(Sfx.COUNT); countTimer += 0.06f; }
                    else if (g.b[i] == WHITE) { countW++; countPulseW = 1; placeAge[i] = 0.2f; sound(Sfx.COUNT); countTimer += 0.06f; }
                }
                shownB = countB; shownW = countW;
                return;
            }
            if (thinking) {
                thinkT += dt;
                if (aiResult >= 0 && aiResultToken == aiToken && thinkT >= 0.8f && !flipping()) {
                    thinking = false;
                    int m = aiResult;
                    aiResult = -1;
                    if (g.legal(m, g.turn)) { moveCursor(m, false); put(m); }
                }
            }
            if (baby && hintCell >= 0 && idleT > 3f && idleT - dt <= 3f) sound(Sfx.HINT);
        }

        private void sparks(float x, float y, int n) {
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(255, 138, 128), Color.rgb(129, 212, 250), Color.rgb(178, 255, 89)};
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 180 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 250;
                b.max = b.life = 0.7f + random.nextFloat() * 0.5f; b.color = cols[random.nextInt(4)]; b.star = random.nextBoolean();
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

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private static float cx(int i) { return BX + (i % 8 + 0.5f) * CELL; }
        private static float cy(int i) { return BY + (i / 8 + 0.5f) * CELL; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(27, 94, 32), Color.rgb(0, 51, 40), Shader.TileMode.CLAMP);
                felt = new LinearGradient(X(BX), Y(BY), X(BX + BS), Y(BY + BS), Color.rgb(76, 175, 80), Color.rgb(46, 125, 50), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留的透明度让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景上的大圆点装饰，慢慢漂
            for (int i = 0; i < 6; i++) {
                float px = (i * 311 + time * (8 + i * 3)) % 1800 - 100, py = 120 + (i * 257) % 700;
                paint.setColor(i % 2 == 0 ? Color.argb(20, 255, 255, 255) : Color.argb(26, 0, 0, 0));
                c.drawCircle(X(px), Y(py), (40 + i * 9) * s, paint);
            }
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
            if (passing) drawPass(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawBoard(Canvas c) {
            paint.setColor(Color.argb(100, 0, 0, 0));
            rect.set(X(BX - 18), Y(BY - 4), X(BX + BS + 26), Y(BY + BS + 30));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            paint.setColor(Color.rgb(121, 85, 72));   // 木框
            rect.set(X(BX - 22), Y(BY - 22), X(BX + BS + 22), Y(BY + BS + 22));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(felt);
            c.drawRect(X(BX), Y(BY), X(BX + BS), Y(BY + BS), paint);
            paint.setShader(null);
            paint.setColor(Color.rgb(27, 94, 32));
            paint.setStrokeWidth(3 * s);
            for (int i = 0; i <= 8; i++) {
                c.drawLine(X(BX + i * CELL), Y(BY), X(BX + i * CELL), Y(BY + BS), paint);
                c.drawLine(X(BX), Y(BY + i * CELL), X(BX + BS), Y(BY + i * CELL), paint);
            }
            for (int i = 2; i <= 6; i += 4) for (int j = 2; j <= 6; j += 4) c.drawCircle(X(BX + i * CELL), Y(BY + j * CELL), 6 * s, paint);

            boolean showMoves = state == PLAY && !busy() && !cpuTurn() && !flipping();
            // 能下的格子：一闪一闪的小圆点
            if (showMoves) {
                for (int i = 0; i < 64; i++) {
                    if (!g.legal(i, g.turn)) continue;
                    float k = easeOutBack(Math.min(1, turnT / 0.3f)) * (1 + 0.12f * (float) Math.sin(time * 4 + i * 0.7f));
                    paint.setColor(g.turn == BLACK ? Color.argb(120, 0, 0, 0) : Color.argb(150, 255, 255, 255));
                    c.drawCircle(X(cx(i)), Y(cy(i)), 11 * k * s, paint);
                }
                // 宝宝模式提示：好的那一格冒星星
                if (baby && hintCell >= 0 && idleT > 3f) {
                    float a = Math.min(1, (idleT - 3f) / 0.4f);
                    float k = easeOutBack(a);
                    paint.setColor(Color.argb((int) (110 * a * (0.6f + 0.4f * Math.sin(time * 5))), 255, 235, 59));
                    c.drawCircle(X(cx(hintCell)), Y(cy(hintCell)), DISC_R * 1.15f * k * s, paint);
                    text.setTextSize(48 * k * s);
                    text.setColor(Color.argb((int) (255 * a), 255, 241, 118));
                    c.drawText("★", X(cx(hintCell)), Y(cy(hintCell)) + 16 * k * s, text);
                }
            }
            for (int i = 0; i < 64; i++) {
                int p = g.b[i];
                if (p == EMPTY) continue;
                float age = placeAge[i], r = DISC_R, yoff = 0;
                if (age < 0.35f) {   // 落子：放大回弹
                    float t = age / 0.35f;
                    r = DISC_R * (0.4f + 0.6f * easeOutBack(t));
                    yoff = -20 * (1 - easeOutCubic(t));
                }
                float ft = flipT[i];
                if (ft < 0) drawDisc(c, cx(i), cy(i), r, 1, prevColor[i], 0);
                else if (ft < 1) {   // 翻面：横向压扁再展开，中间换颜色，同时稍微抬起来
                    float t = easeInOutCubic(ft);
                    float sx = Math.abs((float) Math.cos(t * Math.PI));
                    int col = t < 0.5f ? prevColor[i] : p;
                    drawDisc(c, cx(i), cy(i) - 16 * (float) Math.sin(t * Math.PI), r, Math.max(0.06f, sx), col, (float) Math.sin(t * Math.PI));
                } else drawDisc(c, cx(i), cy(i) + yoff, r, 1, p, 0);
                if (i == lastMove && state == PLAY) {
                    paint.setColor(Color.rgb(239, 83, 80));
                    c.drawCircle(X(cx(i)), Y(cy(i)), (6 + 1.5f * (float) Math.sin(time * 5)) * s, paint);
                }
            }
            for (Fade f : fades) {
                float t = Math.min(1, f.t / 0.3f);
                drawDisc(c, cx(f.cell), cy(f.cell), DISC_R * (1 - easeInCubic(t)), 1, f.color, 0);
            }
            if (state == PLAY || state == PAUSE) {
                boolean mine = !cpuTurn() && !busy();
                boolean ok = mine && g.legal(cur, g.turn);
                float pulse = 1 + 0.05f * (float) Math.sin(time * 6);
                float hs = CELL * 0.48f * pulse;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * s);
                paint.setColor(!mine ? Color.argb(90, 255, 255, 255) : ok ? Color.rgb(255, 235, 59) : Color.argb(200, 255, 255, 255));
                rect.set(X(curX - hs), Y(curY - hs), X(curX + hs), Y(curY + hs));
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                paint.setStyle(Paint.Style.FILL);
                if (ok && g.b[cur] == EMPTY) drawDisc(c, curX, curY, DISC_R * 0.9f, 1, g.turn, 0, 100);
            }
        }

        private void drawDisc(Canvas c, float x, float y, float r, float sx, int p, float lift) { drawDisc(c, x, y, r, sx, p, lift, 255); }

        /** 圆片：sx 是横向压扁比例（翻面用），侧面露一条边，看起来有厚度。 */
        private void drawDisc(Canvas c, float x, float y, float r, float sx, int p, float lift, int alpha) {
            if (r <= 0.5f) return;
            float X = X(x), Y = Y(y), R = r * s, rx = R * sx;
            paint.setColor(Color.argb(alpha * (70 - (int) (30 * lift)) / 255, 0, 0, 0));   // 影子，抬起来时变淡变远
            rect.set(X(x) - R * 0.95f, Y(y + 6 + 16 * lift) - R * 0.95f, X(x) + R * 0.95f, Y(y + 6 + 16 * lift) + R * 0.95f);
            c.drawOval(rect, paint);
            // 侧面（厚度）
            paint.setColor(Color.argb(alpha, 117, 117, 117));
            rect.set(X - Math.max(rx, R * 0.08f), Y - R + 5 * s, X + Math.max(rx, R * 0.08f), Y + R + 5 * s);
            c.drawOval(rect, paint);
            if (p == BLACK) {
                paint.setColor(Color.argb(alpha, 33, 33, 33));
                rect.set(X - rx, Y - R, X + rx, Y + R);
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(alpha, 60, 60, 60));
                rect.set(X - rx * 0.78f, Y - R * 0.86f, X + rx * 0.7f, Y + R * 0.7f);
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(alpha * 120 / 255, 220, 220, 220));
            } else {
                paint.setColor(Color.argb(alpha, 230, 230, 230));
                rect.set(X - rx, Y - R, X + rx, Y + R);
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(alpha, 252, 252, 252));
                rect.set(X - rx * 0.82f, Y - R * 0.88f, X + rx * 0.74f, Y + R * 0.74f);
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(alpha, 255, 255, 255));
            }
            rect.set(X - rx * 0.55f, Y - R * 0.6f, X - rx * 0.15f, Y - R * 0.3f);
            c.drawOval(rect, paint);
        }

        /** 两边的玩家牌：大棋子 + 现在有几颗。 */
        private void drawSide(Canvas c, boolean black) {
            float px = black ? 215 : 1385, py = 470;
            int p = black ? BLACK : WHITE;
            boolean active = state == PLAY && !counting && g.turn == p;
            boolean won = state == OVER && winner == p;
            float bounce = active ? easeOutBack(Math.min(1, turnT / 0.35f)) : 0;
            float k = 1 + 0.05f * bounce + (won ? 0.05f * (float) Math.sin(time * 5) : 0);
            c.save();
            c.scale(k, k, X(px), Y(py));
            paint.setColor(active || won ? Color.argb(235, 255, 248, 225) : Color.argb(150, 255, 255, 255));
            rect.set(X(px - 165), Y(py - 200), X(px + 165), Y(py + 200));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
            if (active || won) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * s);
                paint.setColor(won ? Color.rgb(255, 193, 7) : Color.argb((int) (160 + 90 * Math.sin(time * 5)), 255, 167, 38));
                c.drawRoundRect(rect, 34 * s, 34 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawDisc(c, px, py - 105, 56, 1, p, 0);
            String name = vsCpu() ? (black ? "你" : "电脑") : (black ? "黑棋" : "白棋");
            text.setTextSize(46 * s);
            text.setColor(Color.rgb(27, 94, 32));
            c.drawText(name, X(px), Y(py + 5), text);
            // 棋子数：数字变化时轻轻弹一下（不超过 1.08 倍）
            float pulse = black ? countPulseB : countPulseW;
            int num = Math.round(black ? shownB : shownW);
            float nk = 1 + 0.08f * (float) Math.sin(pulse * Math.PI);
            c.save();
            c.scale(nk, nk, X(px), Y(py + 95));
            text.setTextSize(96 * s);
            text.setColor(Color.rgb(33, 33, 33));
            c.drawText(String.valueOf(num), X(px), Y(py + 125), text);
            c.restore();
            String sub = "";
            if (won) sub = "赢啦！";
            else if (active && passing) sub = "跳过一次";
            else if (active && !black && vsCpu()) {
                int dots = (int) (time * 3) % 4;
                sub = "想一想" + "...".substring(0, dots) + "   ".substring(dots);
            } else if (active) sub = "该你啦";
            text.setTextSize(34 * s);
            text.setColor(won ? Color.rgb(230, 81, 0) : Color.rgb(85, 139, 47));
            c.drawText(sub, X(px), Y(py + 178), text);
            c.restore();
        }

        /** 没地方下：中间弹出一条横幅。 */
        private void drawPass(Canvas c) {
            float t = passT, a = t < 0.3f ? easeOutBack(t / 0.3f) : t > 1.5f ? 1 - easeInCubic((t - 1.5f) / 0.3f) : 1;
            float cy = 470;
            c.save();
            c.scale(Math.max(0.01f, a), Math.max(0.01f, a), X(800), Y(cy));
            paint.setColor(Color.argb(235, 255, 248, 225));
            rect.set(X(470), Y(cy - 70), X(1130), Y(cy + 70));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            drawDisc(c, 560, cy, 38, 1, passWho, 0);
            String who = vsCpu() ? (passWho == BLACK ? "你" : "电脑") : (passWho == BLACK ? "黑棋" : "白棋");
            text.setTextSize(44 * s);
            text.setColor(Color.rgb(62, 39, 35));
            c.drawText(who + "没地方下，跳过一次", X(850), Y(cy + 16), text);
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
            float size = h * 0.034f, cy = h * 0.05f, left = w * 0.025f, right = w * 0.975f;
            String b;
            float wb;
            if (vsCpu()) { b = "赢了 " + wins[baby ? 0 : mode] + " 局"; wb = pw("赢了 8888 局", size); }
            else { b = "黑 " + score1 + " : " + score2 + " 白"; wb = pw("黑 888 : 888 白", size); }
            pill(c, left + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            String m = modeNames[mode];
            float wm = pw("电脑·困难", size);
            pill(c, right - wm / 2, cy, m, size, Color.rgb(200, 230, 201), 1, wm);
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
            paint.setColor(Color.argb(242, 20, 60, 36));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1;
            String[] items;
            int tc = Color.rgb(178, 255, 89);
            if (state == TITLE) {
                title = "黑白棋"; sub = "夹住对方的棋子，就能把它翻过来";
                l1 = "方向键移动 · OK 落子 · 手柄 X 悔棋";
                items = modeNames;
            } else if (state == PAUSE) {
                title = "休息一下"; tc = Color.rgb(255, 213, 79);
                sub = "黑 " + g.count(BLACK) + " : " + g.count(WHITE) + " 白";
                l1 = "再按 返回 退出";
                items = new String[]{"继续", "悔棋", "重新开始"};
            } else {
                int b = g.count(BLACK), wc = g.count(WHITE);
                boolean cpuWon = vsCpu() && winner == WHITE;
                if (winner == 0) title = "平局，都很棒！";
                else if (vsCpu()) title = cpuWon ? "差一点点！" : "你赢啦！";
                else title = winner == BLACK ? "黑棋赢啦！" : "白棋赢啦！";
                tc = cpuWon ? Color.WHITE : Color.rgb(178, 255, 89);
                sub = "黑 " + b + " : " + wc + " 白" + (cpuWon ? " · 再来一局吧" : "");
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
                text.setColor(sel ? Color.rgb(27, 60, 30) : Color.WHITE);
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
