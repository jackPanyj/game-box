package com.jack.tvxiangqi;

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
 * 中国象棋：红方在下先走。开始卡片上 ◀ ▶ 选：和电脑下（简单 / 普通 / 困难）或者两个人轮流下。
 * 方向键移动光标，OK 拿起自己的子，再按 OK 放到亮点上；手柄 X / 菜单键 悔棋（暂停卡片上也能悔棋）。
 * 普通模式每局能悔 3 次。返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：电脑最简单，能走的子一闪一闪、能去的地方亮出来，悔棋不限次数，胜场单独记。
 */
public class XiangqiActivity extends Activity {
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
        // 棋盘网格：9 × 10 个交叉点，格距 76，左上角 (496, 150)
        private static final float CELL = 76, GX = 800 - CELL * 4, GY = 150, PR = 33;
        private static final float SLIDE_T = 0.38f;
        private static final int NORMAL_UNDOS = 3;

        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Xiangqi g = new Xiangqi();
        private final float[] appear = new float[Xiangqi.SIZE];   // 悔棋后子重新出现的缩放计时
        private final int[] targets = new int[20];
        private int targetCount;
        private final boolean[] movable = new boolean[Xiangqi.SIZE];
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
        // 模式：普通版 0 简单 1 普通 2 困难 3 双人；宝宝模式 0 和电脑玩 1 双人
        private final String[] modeNames = baby ? new String[]{"和电脑玩", "两个人玩"} : new String[]{"电脑·简单", "电脑·普通", "电脑·困难", "两个人玩"};
        private final String key = baby ? "_baby" : "";
        private int mode, menuSel, menuCount;
        private int state = TITLE, cur = 6 * 9 + 4, sel = -1, winner, undosLeft;
        private final int[] wins = new int[4];
        private int scoreRed, scoreBlack;
        private float curX, curY, curFromX, curFromY, curT = 1;
        private float time, cardT, menuT = 1, overDelay, turnT, selT, hudPulse, checkT = 9, badT = 9;
        private int checkSide;   // 被将军的一方（画帅/将发红光）
        // 走子动画
        private int animPiece, animFrom = -1, animTo = -1, capPiece;
        private float animT = 1, capT = 9;
        private boolean thinking;
        private float thinkT;
        private int aiToken;
        private volatile int aiResult = -1, aiResultToken;
        private Shader bg, wood;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("xiangqi", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.min(prefs.getInt("mode" + key, baby ? 0 : 1), modeNames.length - 1);
            for (int i = 0; i < 4; i++) wins[i] = prefs.getInt("win" + i + key, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            curX = cx(cur); curY = cy(cur);
            java.util.Arrays.fill(appear, 9);
            menuSel = mode;
            setFocusable(true);
        }

        private boolean vsCpu() { return !(baby ? mode == 1 : mode == 3); }
        private int level() { return baby ? Xiangqi.BABY : mode + 1; }
        private boolean cpuTurn() { return state == PLAY && vsCpu() && g.side == Xiangqi.BLACK && winner == 0; }
        private boolean animating() { return animT < 1; }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            g.reset();
            java.util.Arrays.fill(appear, 0);   // 开局：所有子弹出来
            bits.clear(); pops.clear();
            sel = -1; targetCount = 0; winner = 0; thinking = false; aiToken++;
            animT = 1; animFrom = animTo = -1; capT = 9; checkT = 9;
            undosLeft = NORMAL_UNDOS;
            moveCursor(6 * 9 + 4, false);
            state = PLAY;
            prefs.edit().putInt("mode" + key, mode).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            startTurn();
        }

        private void startTurn() {
            turnT = 0;
            sel = -1; targetCount = 0;
            computeMovable();
            int r = g.result();
            if (r != 0) { finish(r); return; }
            if (cpuTurn()) startAi();
        }

        private void computeMovable() {
            java.util.Arrays.fill(movable, false);
            int[] all = new int[128];
            int n = g.legal(all);
            for (int i = 0; i < n; i++) movable[Xiangqi.from(all[i])] = true;
        }

        private void startAi() {
            thinking = true; thinkT = 0; aiResult = -1;
            final int token = ++aiToken;
            final Xiangqi copy = g.copy();
            final int lv = level();
            new Thread(new Runnable() {
                @Override public void run() {
                    int m = copy.bestMove(lv, new Random());
                    aiResultToken = token;
                    aiResult = m;
                }
            }).start();
        }

        private void doMove(int m) {
            int f = Xiangqi.from(m), t = Xiangqi.to(m);
            animPiece = g.b[f]; animFrom = f; animTo = t; animT = 0;
            capPiece = g.make(m);
            capT = 9;
            sel = -1; targetCount = 0;
            hudPulse = 1;
            sound(Sfx.PICK);
        }

        /** 走子动画落地：吃子特效、将军提示、判断输赢、换人。 */
        private void landed() {
            int t = animTo;
            if (capPiece != 0) {
                capT = 0;
                sound(Sfx.CAPTURE);
                sparks(cx(t), cy(t), 14, capPiece > 0 ? Color.rgb(239, 83, 80) : Color.rgb(120, 144, 156));
                pop(cx(t), cy(t) - 50, "吃掉" + Xiangqi.name(capPiece) + "！", Color.rgb(255, 213, 79), 40);
            } else sound(Sfx.PLACE);
            if (g.inCheck(g.side) && g.result() == 0) {
                checkSide = g.side; checkT = 0;
                pop(800, 110, "将军！", Color.rgb(255, 82, 82), 64);
                sound(Sfx.CHECK);
            }
            startTurn();
        }

        private void finish(int r) {
            winner = r;
            state = OVER;
            overDelay = r == 2 ? 0.6f : 1.4f;
            cardT = 0; menuSel = 0; menuT = 1;
            thinking = false;
            boolean humanWin = r == Xiangqi.RED || (!vsCpu() && r == Xiangqi.BLACK);
            if (vsCpu() && r == Xiangqi.RED) {
                int m = baby ? 0 : mode;
                wins[m]++;
                prefs.edit().putInt("win" + m + key, wins[m]).apply();
            }
            if (!vsCpu()) { if (r == Xiangqi.RED) scoreRed++; else if (r == Xiangqi.BLACK) scoreBlack++; }
            if (music != null) music.pause();
            sound(r == 2 ? Sfx.DRAW : humanWin ? Sfx.WIN : Sfx.LOSE);
            if (r != 2) {
                int k = g.kingSq(-r);
                if (k >= 0) { checkSide = -r; checkT = 0; }
                if (humanWin) for (int i = 0; i < 4; i++) sparks(cx(g.kingSq(r)), cy(g.kingSq(r)), 10, Color.rgb(255, 213, 79));
            }
        }

        private boolean canUndo() { return baby || undosLeft > 0; }

        /** 悔棋：和电脑下时退到轮到自己（红）为止；两个人下时退一步。 */
        private void undo() {
            if (g.moves == 0 || animating()) { sound(Sfx.BAD); return; }
            if (!canUndo()) { sound(Sfx.BAD); pop(800, 110, "这局不能再悔棋啦", Color.WHITE, 40); return; }
            aiToken++; thinking = false;
            int n = 1;
            if (vsCpu()) n = g.side == Xiangqi.RED ? 2 : 1;
            if (n > g.moves) n = g.moves;
            for (int k = 0; k < n; k++) {
                int m = g.lastMove(), f = Xiangqi.from(m), t = Xiangqi.to(m);
                g.unmake();
                appear[f] = 0;
                if (g.b[t] != 0) appear[t] = 0;
                if (k == n - 1) moveCursor(f, false);
            }
            if (!baby) undosLeft--;
            winner = 0; checkT = 9; capT = 9;
            state = PLAY; lastFrame = 0;
            sound(Sfx.UNDO);
            pop(800, 110, "悔一步", Color.rgb(129, 212, 250), 44);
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
                if (sel >= 0) { sel = -1; targetCount = 0; sound(Sfx.CLICK); return false; }   // 先放下拿起的子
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
            if (snd) sound(Sfx.MOVE);
        }

        private boolean isTarget(int i) {
            for (int k = 0; k < targetCount; k++) if (targets[k] == i) return true;
            return false;
        }

        private void pressOk() {
            if (cpuTurn() || animating() || winner != 0) return;
            int p = g.b[cur];
            if (sel >= 0 && isTarget(cur)) { doMove(Xiangqi.mv(sel, cur)); return; }
            if (p != 0 && Xiangqi.sideOf(p) == g.side) {
                if (sel == cur) { sel = -1; targetCount = 0; sound(Sfx.CLICK); return; }   // 再按一次放下
                targetCount = g.legalFrom(cur, targets);
                if (targetCount == 0) { sel = -1; badT = 0; sound(Sfx.BAD); return; }
                sel = cur; selT = 0;
                sound(Sfx.PICK);
                return;
            }
            // 不能走到这里
            badT = 0;
            sound(Sfx.BAD);
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isUndo(k)) { if (repeat == 0) undo(); return true; }
                if (isOk(k)) { if (repeat == 0) pressOk(); return true; }
                int r = cur / 9, c = cur % 9;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: r = Math.max(0, r - 1); break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = Math.min(9, r + 1); break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(8, c + 1); break;
                    default: return false;
                }
                if (r * 9 + c != cur) moveCursor(r * 9 + c, true);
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
            for (int i = 0; i < Xiangqi.SIZE; i++) if (appear[i] < 9) appear[i] += dt;
            curT = Math.min(1, curT + dt / 0.14f);
            float e = easeOutCubic(curT);
            curX = curFromX + (cx(cur) - curFromX) * e;
            curY = curFromY + (cy(cur) - curFromY) * e;
            hudPulse = Math.max(0, hudPulse - dt * 4);
            menuT = Math.min(1, menuT + dt / 0.2f);
            selT += dt; turnT += dt; badT += dt; checkT += dt;
            if (capT < 9) capT += dt;
            if (state == OVER) {
                if (overDelay > 0) overDelay -= dt;
                else cardT = Math.min(1, cardT + dt / 0.4f);
            } else cardT = Math.min(1, cardT + dt / 0.4f);
            if (state != PLAY) return;
            if (animT < 1) {
                animT = Math.min(1, animT + dt / SLIDE_T);
                if (animT >= 1) landed();
                return;
            }
            if (thinking) {
                thinkT += dt;
                if (aiResultToken == aiToken && aiResult != -1 && thinkT >= 0.6f) {
                    thinking = false;
                    int m = aiResult;
                    aiResult = -1;
                    if (m >= 0 && g.isLegal(m)) { moveCursor(Xiangqi.to(m), false); doMove(m); }
                }
            }
        }

        private void sparks(float x, float y, int n, int color) {
            int[] cols = {color, Color.rgb(255, 213, 79), Color.rgb(255, 241, 118)};
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 160 + random.nextFloat() * 340;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 220;
                b.max = b.life = 0.6f + random.nextFloat() * 0.5f; b.color = cols[i % 3]; b.star = i % 2 == 0;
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
        private static float cx(int i) { return GX + (i % 9) * CELL; }
        private static float cy(int i) { return GY + (i / 9) * CELL; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(78, 52, 46), Color.rgb(46, 60, 54), Shader.TileMode.CLAMP);
                wood = new LinearGradient(X(GX - 40), Y(GY - 40), X(GX + CELL * 8 + 40), Y(GY + CELL * 9 + 40),
                        Color.rgb(243, 211, 145), Color.rgb(222, 172, 100), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留的透明度让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawBoard(c);
            drawSide(c, false);
            drawSide(c, true);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(28 * s);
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

        private void line(Canvas c, float x0, float y0, float x1, float y1) { c.drawLine(X(x0), Y(y0), X(x1), Y(y1), paint); }

        private void drawBoard(Canvas c) {
            float x0 = GX, y0 = GY, x1 = GX + CELL * 8, y1 = GY + CELL * 9;
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(X(x0 - 44 + 10), Y(y0 - 44 + 14), X(x1 + 44 + 10), Y(y1 + 44 + 14));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(wood);
            rect.set(X(x0 - 44), Y(y0 - 44), X(x1 + 44), Y(y1 + 44));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setShader(null);
            // 木纹
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * s);
            paint.setColor(Color.argb(26, 120, 70, 20));
            for (int i = 0; i < 9; i++) {
                float yy = y0 - 20 + i * 86;
                rect.set(X(x0 - 200 + i * 37 % 120), Y(yy), X(x1 + 200), Y(yy + 60 + i % 3 * 20));
                c.drawArc(rect, 200, 140, false, paint);
            }
            paint.setColor(Color.rgb(120, 70, 30));
            paint.setStrokeWidth(4 * s);
            rect.set(X(x0 - 8), Y(y0 - 8), X(x1 + 8), Y(y1 + 8));
            c.drawRect(rect, paint);
            paint.setStrokeWidth(2.2f * s);
            for (int r = 0; r < 10; r++) line(c, x0, y0 + r * CELL, x1, y0 + r * CELL);
            for (int col = 0; col < 9; col++) {
                float x = x0 + col * CELL;
                if (col == 0 || col == 8) line(c, x, y0, x, y1);
                else { line(c, x, y0, x, y0 + 4 * CELL); line(c, x, y0 + 5 * CELL, x, y1); }
            }
            // 九宫斜线
            line(c, x0 + 3 * CELL, y0, x0 + 5 * CELL, y0 + 2 * CELL);
            line(c, x0 + 5 * CELL, y0, x0 + 3 * CELL, y0 + 2 * CELL);
            line(c, x0 + 3 * CELL, y0 + 7 * CELL, x0 + 5 * CELL, y1);
            line(c, x0 + 5 * CELL, y0 + 7 * CELL, x0 + 3 * CELL, y1);
            // 炮位、兵位的小角标
            int[] marks = {2 * 9 + 1, 2 * 9 + 7, 7 * 9 + 1, 7 * 9 + 7, 27, 29, 31, 33, 35, 54, 56, 58, 60, 62};
            float g1 = 6, g2 = 18;
            for (int m : marks) {
                float mx = cx(m), my = cy(m);
                for (int sx = -1; sx <= 1; sx += 2) {
                    if ((m % 9 == 0 && sx < 0) || (m % 9 == 8 && sx > 0)) continue;
                    for (int sy = -1; sy <= 1; sy += 2) {
                        line(c, mx + sx * g1, my + sy * g1, mx + sx * g2, my + sy * g1);
                        line(c, mx + sx * g1, my + sy * g1, mx + sx * g1, my + sy * g2);
                    }
                }
            }
            paint.setStyle(Paint.Style.FILL);
            // 河界
            text.setTextSize(44 * s);
            text.setColor(Color.argb(150, 120, 70, 30));
            float ry = y0 + 4.5f * CELL + 16;
            c.drawText("楚  河", X(x0 + 2 * CELL), Y(ry), text);
            c.drawText("汉  界", X(x0 + 6 * CELL), Y(ry), text);

            // 上一步：起点淡淡一圈
            int lm = g.lastMove();
            if (lm >= 0 && state != TITLE) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 * s);
                paint.setColor(Color.argb(110, 66, 165, 245));
                c.drawCircle(X(cx(Xiangqi.from(lm))), Y(cy(Xiangqi.from(lm))), PR * 0.7f * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            boolean myTurn = state == PLAY && !cpuTurn() && !animating() && winner == 0;
            // 能去的地方
            if (sel >= 0) {
                for (int k = 0; k < targetCount; k++) {
                    int t = targets[k];
                    float pulse = 0.5f + 0.5f * (float) Math.sin(time * 6 + k);
                    float grow = easeOutBack(Math.min(1, selT / 0.25f));
                    if (g.b[t] != 0) {   // 能吃：红圈
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(5 * s);
                        paint.setColor(Color.argb((int) (170 + 80 * pulse), 255, 82, 82));
                        c.drawCircle(X(cx(t)), Y(cy(t)), (PR + 8) * grow * s, paint);
                        paint.setStyle(Paint.Style.FILL);
                    } else {
                        float r = (baby ? 16 : 11) * grow * (1 + 0.15f * pulse);
                        paint.setColor(Color.argb(baby ? 220 : 170, 76, 175, 80));
                        c.drawCircle(X(cx(t)), Y(cy(t)), r * s, paint);
                        if (baby) {
                            paint.setColor(Color.argb((int) (90 * pulse), 178, 255, 89));
                            c.drawCircle(X(cx(t)), Y(cy(t)), r * 1.8f * s, paint);
                        }
                    }
                }
            }
            // 棋子
            for (int i = 0; i < Xiangqi.SIZE; i++) {
                int p = g.b[i];
                if (p == 0) continue;
                if (animating() && i == animTo) continue;
                float k = 1;
                if (appear[i] < 0.4f) k = Math.max(0, easeOutBack(appear[i] / 0.4f));
                float lift = 0;
                if (i == sel) lift = 10 * easeOutBack(Math.min(1, selT / 0.25f)) + 2 * (float) Math.sin(time * 5);
                boolean glow = baby && myTurn && sel < 0 && movable[i] && Xiangqi.sideOf(p) == g.side;
                if (glow) {
                    paint.setColor(Color.argb((int) (60 + 50 * Math.sin(time * 4 + i)), 255, 235, 59));
                    c.drawCircle(X(cx(i)), Y(cy(i)), (PR + 9) * s, paint);
                }
                if (checkT < 1.6f && type(p) == Xiangqi.K && Xiangqi.sideOf(p) == checkSide) {
                    float a = (1 - checkT / 1.6f);
                    paint.setColor(Color.argb((int) (200 * a * (0.6f + 0.4f * Math.sin(time * 14))), 255, 23, 68));
                    c.drawCircle(X(cx(i)), Y(cy(i)), (PR + 14) * s, paint);
                }
                float shake = 0;
                if (badT < 0.3f && i == cur) shake = (float) Math.sin(badT * 60) * 6 * (1 - badT / 0.3f);
                drawPiece(c, cx(i) + shake, cy(i) - lift, PR * k, p, 255, lift);
            }
            // 被吃的子：先被压一下，再放大变淡飞走
            if (capT < 0.5f && capPiece != 0) {
                float t = capT / 0.5f;
                float k = 1 + 0.6f * easeOutCubic(t);
                drawPiece(c, cx(animTo), cy(animTo) - 30 * easeOutCubic(t), PR * k, capPiece, (int) (255 * (1 - t)), 0);
            }
            // 走动中的子：带一点弧线滑过去
            if (animating() && animTo >= 0) {
                float t = easeInOutCubic(animT);
                float x = cx(animFrom) + (cx(animTo) - cx(animFrom)) * t;
                float y = cy(animFrom) + (cy(animTo) - cy(animFrom)) * t;
                float arc = (float) Math.sin(animT * Math.PI) * 22;
                drawPiece(c, x, y - arc, PR * (1 + 0.1f * (float) Math.sin(animT * Math.PI)), animPiece, 255, arc);
            }
            // 光标
            if (state == PLAY || state == PAUSE) {
                float pulse = 1 + 0.06f * (float) Math.sin(time * 6);
                float hs = CELL * 0.5f * pulse, len = CELL * 0.2f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(myTurn ? (g.side == Xiangqi.RED ? Color.rgb(255, 61, 0) : Color.rgb(41, 121, 255)) : Color.argb(120, 120, 120, 120));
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

        private static int type(int p) { return Math.abs(p); }

        /** 一颗棋子：木头圆片，外圈 + 内圈细线，中间写字。lift 越大影子越远越淡。 */
        private void drawPiece(Canvas c, float x, float y, float r, int p, int alpha, float lift) {
            if (r <= 0.5f) return;
            float X = X(x), Y = Y(y), R = r * s;
            paint.setColor(Color.argb((int) (alpha * (80 - lift) / 255), 0, 0, 0));
            c.drawCircle(X + R * 0.1f, Y + R * 0.2f + lift * s * 0.8f, R, paint);
            paint.setColor(Color.argb(alpha, 205, 160, 95));
            c.drawCircle(X, Y, R, paint);
            paint.setColor(Color.argb(alpha, 252, 236, 200));
            c.drawCircle(X, Y - R * 0.06f, R * 0.92f, paint);
            int col = p > 0 ? Color.rgb(198, 40, 40) : Color.rgb(38, 50, 56);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f * s * r / PR);
            paint.setColor((col & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(X, Y - R * 0.06f, R * 0.76f, paint);
            paint.setStyle(Paint.Style.FILL);
            text.setTextSize(R * 1.12f);
            text.setColor((col & 0x00FFFFFF) | (alpha << 24));
            c.drawText(Xiangqi.name(p), X, Y - R * 0.06f + R * 0.4f, text);
        }

        /** 两边的玩家牌：上面黑方，下面红方；还画出被吃掉的子。 */
        private void drawSide(Canvas c, boolean red) {
            float px = red ? 1360 : 240, py = red ? 560 : 340;
            int side = red ? Xiangqi.RED : Xiangqi.BLACK;
            boolean active = state == PLAY && winner == 0 && g.side == side;
            boolean won = state == OVER && winner == side;
            float bounce = active ? easeOutBack(Math.min(1, turnT / 0.35f)) : 0;
            float k = 1 + 0.05f * bounce + (won ? 0.05f * (float) Math.sin(time * 5) : 0);
            c.save();
            c.scale(k, k, X(px), Y(py));
            paint.setColor(active || won ? Color.argb(235, 255, 248, 225) : Color.argb(150, 255, 255, 255));
            rect.set(X(px - 170), Y(py - 150), X(px + 170), Y(py + 150));
            c.drawRoundRect(rect, 32 * s, 32 * s, paint);
            if (active || won) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * s);
                paint.setColor(won ? Color.rgb(255, 193, 7) : Color.argb((int) (160 + 90 * Math.sin(time * 5)), 255, 167, 38));
                c.drawRoundRect(rect, 32 * s, 32 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawPiece(c, px - 92, py - 80, 40, side * Xiangqi.K, 255, 0);
            String name = vsCpu() ? (red ? "你" : "电脑") : (red ? "红方" : "黑方");
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(50 * s);
            text.setColor(Color.rgb(62, 39, 35));
            c.drawText(name, X(px - 36), Y(py - 62), text);
            String sub;
            if (won) sub = "赢啦！";
            else if (active && !red && vsCpu()) {
                int dots = (int) (time * 3) % 4;
                sub = "想一想" + "...".substring(0, dots);
            } else if (active) sub = sel >= 0 ? "放到亮点上" : "该你啦";
            else sub = "";
            text.setTextSize(30 * s);
            text.setColor(won ? Color.rgb(230, 81, 0) : Color.rgb(121, 85, 72));
            c.drawText(sub, X(px - 36), Y(py - 20), text);
            text.setTextAlign(Paint.Align.CENTER);
            // 吃掉的对方棋子：一排排小棋子
            int[] init = {0, 1, 2, 2, 2, 2, 2, 5};
            int[] cnt = new int[8];
            for (int i = 0; i < Xiangqi.SIZE; i++) if (Xiangqi.sideOf(g.b[i]) == -side) cnt[type(g.b[i])]++;
            if (capT < 0.5f && capPiece != 0 && Xiangqi.sideOf(capPiece) == -side) cnt[type(capPiece)]++;   // 还在飞的那颗先不算
            int n = 0;
            for (int t = 7; t >= 2; t--)
                for (int q = cnt[t]; q < init[t]; q++) {
                    float sx = px - 132 + (n % 7) * 44, sy = py + 40 + (n / 7) * 48;
                    drawPiece(c, sx, sy, 19, -side * t, 235, 0);
                    n++;
                }
            if (n == 0) {
                text.setTextSize(26 * s);
                text.setColor(Color.argb(140, 121, 85, 72));
                c.drawText("吃掉的子放这里", X(px), Y(py + 70), text);
            }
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
            float size = h * 0.034f, cy = h * 0.05f, left = w * 0.02f, right = w * 0.98f;
            String a = "第 " + ((g.moves + 1) / 2) + " 回合";
            float wa = pw("第 888 回合", size);
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.06f * (float) Math.sin(hudPulse * Math.PI), wa);
            String b;
            float wb;
            if (vsCpu()) { b = "赢了 " + wins[baby ? 0 : mode] + " 局"; wb = pw("赢了 8888 局", size); }
            else { b = "红 " + scoreRed + " : " + scoreBlack + " 黑"; wb = pw("红 888 : 888 黑", size); }
            pill(c, left + wa + size * 0.5f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            String m = modeNames[mode];
            float wm = pw("电脑·困难", size);
            pill(c, right - wm / 2, cy, m, size, Color.rgb(178, 235, 242), 1, wm);
            String u = baby ? "悔棋 不限" : "悔棋 还有 " + undosLeft + " 次";
            float wu = pw("悔棋 还有 8 次", size);
            pill(c, right - wm - size * 0.5f - wu / 2, cy, u, size, Color.rgb(200, 230, 201), 1, wu);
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
            float cw = w * 0.58f, ch = h * 0.6f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 78, 40, 30));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1;
            String[] items;
            int tc = Color.rgb(255, 224, 130);
            if (state == TITLE) {
                title = "中国象棋"; sub = "把对方的“将”围住，就赢啦";
                l1 = "方向键移动 · OK 拿起和放下 · 手柄 X 悔棋";
                items = modeNames;
            } else if (state == PAUSE) {
                title = "休息一下"; tc = Color.rgb(255, 213, 79); sub = "已经下了 " + ((g.moves + 1) / 2) + " 回合";
                l1 = "再按 返回 退出";
                items = new String[]{"继续", "悔棋", "重新开始"};
            } else {
                boolean cpuWon = vsCpu() && winner == Xiangqi.BLACK;
                if (winner == 2) { title = "和棋，都很棒！"; sub = "好久都没有吃子啦"; }
                else if (vsCpu()) { title = cpuWon ? "差一点点！" : "你赢啦！"; sub = cpuWon ? "电脑把帅围住了，再来一局吧" : "把将围住了，真厉害！"; }
                else { title = winner == Xiangqi.RED ? "红方赢啦！" : "黑方赢啦！"; sub = "两个人都下得很棒"; }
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
            float isz = h * 0.036f, gap = isz * 0.8f, total = 0;
            float[] iw = new float[items.length];
            for (int i = 0; i < items.length; i++) { iw[i] = pw(items[i], isz) + isz * 0.4f; total += iw[i]; }
            total += gap * (items.length - 1);
            float ix = cx - total / 2, iy = y + ch * 0.5f;
            for (int i = 0; i < items.length; i++) {
                boolean on = i == menuSel;
                float k = on ? 0.9f + 0.18f * easeOutBack(menuT) : 0.92f;
                float mx = ix + iw[i] / 2;
                c.save();
                c.scale(k, k, mx, iy);
                paint.setColor(on ? Color.rgb(255, 193, 7) : Color.argb(70, 255, 255, 255));
                rect.set(ix, iy - isz * 0.95f, ix + iw[i], iy + isz * 0.95f);
                c.drawRoundRect(rect, isz, isz, paint);
                text.setTextSize(isz);
                text.setColor(on ? Color.rgb(62, 39, 35) : Color.WHITE);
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
