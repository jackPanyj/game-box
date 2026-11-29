package com.jack.tvcheckers;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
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

import java.util.Random;

/**
 * 跳棋：星形棋盘，每人 10 颗玻璃珠，先把珠子全部送到正对面的角就赢。
 * 开始卡片上 ◀ ▶ 选：你和电脑 / 你和两个电脑 / 两个人玩 / 两人和电脑（几个人轮流用同一个遥控器）。
 * 方向键在自己能走的珠子之间挑，OK 拿起；再用方向键在亮着的落点之间挑，OK 放下（会自动连跳过去）。
 * 在拿起的珠子上再按 OK 或按返回就放回去。返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：电脑很随意，停一会儿会提示一步好棋，胜场单独记。
 */
public class CheckersActivity extends Activity {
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
        private static final int PICK = 0, DEST = 1, MOVING = 2, CPU = 3;
        private static final float D = 55, CX = 905, CY = 456, HOLE_R = 15, BALL_R = 21;
        private static final float HOP_T = 0.3f, STEP_T = 0.24f;
        private static final int HOLES = Checkers.HOLES;
        private static final int[] COLORS = {Color.rgb(244, 67, 54), Color.rgb(33, 150, 243), Color.rgb(76, 175, 80)};
        private static final int[] LIGHT = {Color.rgb(255, 205, 210), Color.rgb(187, 222, 251), Color.rgb(200, 230, 201)};

        private Checkers g = new Checkers(2);
        private final int[] dest = new int[HOLES], parent = new int[HOLES];
        private int destCount;
        private final int[] path = new int[HOLES];
        private int pathLen, pathSeg, movingPlayer;
        private float segT;
        private final float[] squash = new float[HOLES];
        private final Ui ui = new Ui();
        private final Toon mascot = new Toon();
        private final float[] focus = new float[4];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path tri = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String[] modeNames = {"你和电脑", "你和两个电脑", "两个人玩", "两人和电脑"};
        private static final boolean[][] HUMAN = {{true, false}, {true, false, false}, {true, true}, {true, true, false}};
        private final String key = baby ? "_baby" : "";
        private int mode, menuSel, menuCount;
        private int state = TITLE, phase = PICK, cur, sel = -1, winner = -1, hintFrom = -1, hintTo = -1;
        private final int[] wins = new int[2];
        private final int[] homeBefore = new int[3];
        private float curX, curY, curFromX, curFromY, curT = 1;
        private float time, cardT, menuT = 1, overDelay, turnT, selT, idleT, hudPulse, thinkT, badT = 9;
        private Shader bg, boardShade;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("checkers", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.min(prefs.getInt("mode" + key, 0), modeNames.length - 1);
            for (int i = 0; i < 2; i++) wins[i] = prefs.getInt("win" + i + key, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            g.reset(HUMAN[mode].length);
            cur = g.tip[1];
            curX = px(cur); curY = py(cur);
            menuSel = mode;
            mascot.skin = 0xFFFFE0CC; mascot.hair = 0xFF3E2723; mascot.shirt = 0xFFEF5350; mascot.pants = 0xFF3949AB;
            mascot.shoes = 0xFFFFCA28; mascot.hairStyle = Toon.HAIR_PIGTAIL; mascot.skirt = true;
            mascot.rebuild();
            mascot.lookFront = true;
            setFocusable(true);
        }

        private boolean human(int p) { return HUMAN[mode][p]; }
        private int humans() { int n = 0; for (boolean b : HUMAN[mode]) if (b) n++; return n; }
        private String name(int p) {
            if (human(p)) return humans() == 1 ? "你" : (p + 1) + "P";
            int cpus = HUMAN[mode].length - humans();
            if (cpus == 1) return "电脑";
            int k = 0;
            for (int q = 0; q <= p; q++) if (!human(q)) k++;
            return "电脑" + k;
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            g = new Checkers(HUMAN[mode].length);
            java.util.Arrays.fill(squash, 9);
            ui.fx.clear();
            winner = -1; sel = -1;
            state = PLAY;
            prefs.edit().putInt("mode" + key, mode).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            startTurn();
        }

        private void startTurn() {
            turnT = 0; idleT = 0; hintFrom = hintTo = -1; sel = -1;
            int p = g.turn;
            if (!g.hasMove(p)) {   // 被堵住了：跳过（几乎不会发生）
                pop(800, 140, name(p) + " 没路走，跳过一次", Ui.INK, 40);
                g.nextTurn();
                if (!g.hasMove(g.turn)) { finish(-1); return; }
                startTurn();
                return;
            }
            if (!human(p)) { phase = CPU; thinkT = 0; return; }
            phase = PICK;
            if (!(g.b[cur] == p && g.canMove(cur))) moveCursor(nearestOwn(cur), false);
            if (baby && HUMAN[mode].length - humans() > 0) {
                int m = g.bestMove(Checkers.NORMAL, random);
                if (m >= 0) { hintFrom = m & 0xFF; hintTo = m >> 8; }
            }
        }

        private int nearestOwn(int from) {
            int best = -1;
            float bd = 1e9f;
            for (int i = 0; i < HOLES; i++) {
                if (g.b[i] != g.turn || !g.canMove(i)) continue;
                float dx = px(i) - px(from), dy = py(i) - py(from), d = dx * dx + dy * dy;
                if (d < bd) { bd = d; best = i; }
            }
            return best < 0 ? from : best;
        }

        private void select(int f) {
            sel = f; selT = 0;
            destCount = g.destinations(f, dest, parent);
            phase = DEST;
            // 光标先放到走得最远的落点上
            int best = dest[0], bd = 999;
            for (int k = 0; k < destCount; k++) {
                int d = Checkers.dist(dest[k], g.tip[g.turn]);
                if (hintTo >= 0 && f == hintFrom && dest[k] == hintTo) { best = dest[k]; break; }
                if (d < bd) { bd = d; best = dest[k]; }
            }
            moveCursor(best, false);
            sound(Sfx.PICK);
        }

        private void startMove(int f, int t) {
            if (sel != f) destCount = g.destinations(f, dest, parent);
            pathLen = Checkers.path(f, t, parent, path);
            pathSeg = 0; segT = 0;
            movingPlayer = g.turn;
            for (int p = 0; p < g.players; p++) homeBefore[p] = g.inTarget(p);
            g.b[f] = Checkers.EMPTY;   // 动画期间珠子不在棋盘上
            phase = MOVING;
            sel = f;
            hudPulse = 1;
            sound(isHop(0) ? Sfx.HOP : Sfx.STEP);
        }

        private boolean isHop(int seg) {
            return Checkers.dist(path[seg], path[seg + 1]) == 2;
        }

        private void arrived() {
            int f = path[0], t = path[pathLen - 1], p = movingPlayer;
            g.b[f] = p;
            g.move(f, t);
            squash[t] = 0;
            sel = -1;
            int now = g.inTarget(p);
            if (now > homeBefore[p]) {
                sound(Sfx.HOME);
                sparks(px(t), py(t), 10, COLORS[p]);
                pop(px(t), py(t) - 40, "到家 " + now + "/10", COLORS[p], 38);
            } else if (pathLen > 3) {
                pop(px(t), py(t) - 40, "连跳 " + (pathLen - 1) + " 下！", 0xFFFF8A3D, 40);
            }
            if (g.won(p)) { finish(p); return; }
            g.nextTurn();
            startTurn();
        }

        private void finish(int who) {
            winner = who;
            state = OVER;
            overDelay = 1.2f;
            cardT = 0; menuSel = 0; menuT = 1;
            boolean happy = who >= 0 && human(who);
            if (who >= 0 && humans() == 1 && human(who) && mode < 2) {
                wins[mode]++;
                prefs.edit().putInt("win" + mode + key, wins[mode]).apply();
            }
            if (music != null) music.pause();
            sound(happy ? Sfx.WIN : Sfx.LOSE);
            if (who >= 0) for (int i = 0; i < HOLES; i++)
                if (g.b[i] == who && Checkers.inCorner(i, g.target[who])) sparks(px(i), py(i), 4, COLORS[who]);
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
                if (phase == DEST) { cancelSelect(); return false; }
                state = PAUSE; cardT = 0; menuSel = 0; menuT = 1;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; menuT = 1; menuSel = mode; return false; }
            return true;
        }

        private void cancelSelect() {
            int f = sel;
            sel = -1; phase = PICK;
            moveCursor(f, false);
            sound(Sfx.CLICK);
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private void moveCursor(int i, boolean snd) {
            if (i == cur && curT >= 1) return;
            curFromX = curX; curFromY = curY; curT = 0;
            cur = i;
            idleT = 0;
            if (snd) sound(Sfx.MOVE);
        }

        private boolean candidate(int i) {
            if (phase == PICK) return g.b[i] == g.turn && g.canMove(i);
            if (phase == DEST) {
                if (i == sel) return true;
                for (int k = 0; k < destCount; k++) if (dest[k] == i) return true;
            }
            return false;
        }

        /** 按方向找最近的候选洞：沿方向的距离 + 偏离方向的距离 × 2.5。 */
        private void nav(float dx, float dy) {
            float x0 = px(cur), y0 = py(cur), best = 1e9f;
            int pick = -1;
            for (int i = 0; i < HOLES; i++) {
                if (i == cur || !candidate(i)) continue;
                float ex = px(i) - x0, ey = py(i) - y0;
                float along = ex * dx + ey * dy, perp = Math.abs(ex * dy - ey * dx);
                if (along < 8) continue;
                float sc = along + perp * 2.5f;
                if (sc < best) { best = sc; pick = i; }
            }
            if (pick >= 0) moveCursor(pick, true);
            else { badT = 0; sound(Sfx.BAD); }
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (phase == MOVING || phase == CPU) return isOk(k) || (k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT);
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    if (phase == PICK) {
                        if (g.b[cur] == g.turn && g.canMove(cur)) select(cur);
                        else { badT = 0; sound(Sfx.BAD); }
                    } else if (phase == DEST) {
                        if (cur == sel) cancelSelect();
                        else if (candidate(cur)) startMove(sel, cur);
                    }
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: nav(0, -1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: nav(0, 1); return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT: nav(-1, 0); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: nav(1, 0); return true;
                }
                return false;
            }
            if (repeat > 0) return true;
            if (state == OVER && cardT <= 0) return true;
            menuCount = state == TITLE ? modeNames.length : 2;
            if (isOk(k)) {
                sound(Sfx.CLICK);
                if (state == TITLE) { mode = menuSel; newGame(); }
                else if (state == PAUSE) {
                    if (menuSel == 0) { state = PLAY; lastFrame = 0; if (musicOn && music != null) music.resume(); }
                    else newGame();
                } else {
                    if (menuSel == 0) newGame(); else { state = TITLE; cardT = 0; menuT = 1; menuSel = mode; }
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (menuSel > 0) { menuSel--; menuT = 0; sound(Sfx.MOVE); previewMode(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (menuSel < menuCount - 1) { menuSel++; menuT = 0; sound(Sfx.MOVE); previewMode(); }
                    return true;
            }
            return false;
        }

        /** 开始画面换玩法时，背后的棋盘跟着换成 2 人 / 3 人的摆法。 */
        private void previewMode() {
            if (state != TITLE) return;
            int np = HUMAN[menuSel].length;
            if (np != g.players) { g = new Checkers(np); java.util.Arrays.fill(squash, 0); }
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
            for (int i = 0; i < HOLES; i++) if (squash[i] < 9) squash[i] += dt;
            curT = Math.min(1, curT + dt / 0.14f);
            float e = easeOutCubic(curT);
            curX = curFromX + (px(cur) - curFromX) * e;
            curY = curFromY + (py(cur) - curFromY) * e;
            hudPulse = Math.max(0, hudPulse - dt * 4);
            menuT = Math.min(1, menuT + dt / 0.2f);
            turnT += dt; selT += dt; badT += dt;
            if (state == OVER) {
                if (overDelay > 0) overDelay -= dt;
                else cardT += dt;
            } else cardT += dt;
            ui.fx.update(dt);
            mascot.update(dt);
            for (int i = 0; i < focus.length; i++) focus[i] = Ui.approach(focus[i], i == menuSel ? 1 : 0, 14, dt);
            if (state != PLAY) {
                int pose;
                if (state == TITLE) pose = Toon.WAVE;
                else if (state == PAUSE) pose = Toon.SIT;
                else if (winner >= 0 && human(winner)) pose = Toon.HAPPY;
                else if (winner >= 0 && humans() == 1) pose = Toon.SAD;
                else pose = Toon.HAPPY;
                if (mascot.pose != pose) { mascot.pose = pose; mascot.land(1); }
            }
            if (state != PLAY) return;
            idleT += dt;
            if (phase == MOVING) {
                float dur = isHop(pathSeg) ? HOP_T : STEP_T;
                segT += dt / dur;
                if (segT >= 1) {
                    squash[path[pathSeg + 1]] = 0;
                    pathSeg++; segT = 0;
                    if (pathSeg >= pathLen - 1) { arrived(); return; }
                    sound(isHop(pathSeg) ? Sfx.HOP : Sfx.STEP);
                }
            } else if (phase == CPU) {
                thinkT += dt;
                if (thinkT >= 0.7f) {
                    int m = g.bestMove(baby ? Checkers.EASY : Checkers.NORMAL, random);
                    if (m < 0) { g.nextTurn(); startTurn(); return; }
                    int f = m & 0xFF, t = m >> 8;
                    destCount = g.destinations(f, dest, parent);
                    sel = f;
                    moveCursor(t, false);
                    startMove(f, t);
                }
            } else if (baby && hintFrom >= 0 && idleT > 2.5f && idleT - dt <= 2.5f) sound(Sfx.HINT);
        }

        private void sparks(float x, float y, int n, int color) {
            ui.fx.burst(x, y, color, (n + 1) / 2);
            ui.fx.burst(x, y, 0xFFFFCA28, n / 2, Ui.Fx.DOT);
        }

        private void pop(float x, float y, String s, int color, float size) { ui.fx.text(x, y, s, color, size); }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private static float px(int i) { return CX + (Checkers.X[i] + Checkers.Z[i] / 2f) * D; }
        private static float py(int i) { return CY + Checkers.Z[i] * D * 0.866f; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(40, 53, 147), Color.rgb(74, 20, 140), Shader.TileMode.CLAMP);
                boardShade = new RadialGradient(X(CX), Y(CY), 520 * s, Color.rgb(255, 248, 225), Color.rgb(255, 224, 178), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留的透明度让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景里慢慢飘的小星星
            for (int i = 0; i < 24; i++) {
                float sx = (i * 263 % 1600), sy = (i * 157 % 900) + (float) Math.sin(time * 0.6 + i) * 8;
                paint.setColor(Color.argb((int) (60 + 50 * Math.sin(time * 1.5 + i)), 255, 255, 255));
                c.drawCircle(X(sx), Y(sy), (2 + i % 3) * s, paint);
            }
            drawBoard(c);
            drawPanel(c);
            ui.fx.draw(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        /** 画一个角的三角形底色。 */
        private void cornerTri(Canvas c, int corner, int color) {
            int ax = Checkers.CORNER_AXIS[corner], sg = Checkers.CORNER_SIGN[corner];
            int[] pts = new int[3];
            int n = 0;
            for (int i = 0; i < HOLES && n < 3; i++) {
                if (!Checkers.inCorner(i, corner)) continue;
                int v = Checkers.coord(i, ax) * sg;
                boolean edge = v == 8 || (v == 5 && (Checkers.coord(i, (ax + 1) % 3) * sg == -4 || Checkers.coord(i, (ax + 2) % 3) * sg == -4));
                if (edge) pts[n++] = i;
            }
            if (n < 3) return;
            float gx = 0, gy = 0;
            for (int k = 0; k < 3; k++) { gx += px(pts[k]); gy += py(pts[k]); }
            gx /= 3; gy /= 3;
            tri.reset();
            for (int k = 0; k < 3; k++) {
                float x = px(pts[k]) + (px(pts[k]) - gx) * 0.42f, y = py(pts[k]) + (py(pts[k]) - gy) * 0.42f;
                if (k == 0) tri.moveTo(X(x), Y(y)); else tri.lineTo(X(x), Y(y));
            }
            tri.close();
            paint.setColor(color);
            c.drawPath(tri, paint);
        }

        private void drawBoard(Canvas c) {
            // 六角星底板：两个大三角形
            float R = 8 * D * 0.866f + 59;
            for (int k = 0; k < 2; k++) {
                tri.reset();
                for (int j = 0; j < 3; j++) {
                    double a = Math.PI / 2 + k * Math.PI + j * Math.PI * 2 / 3;
                    float x = CX + (float) Math.cos(a) * R, y = CY + (float) Math.sin(a) * R;
                    if (j == 0) tri.moveTo(X(x), Y(y + 10)); else tri.lineTo(X(x), Y(y + 10));
                }
                tri.close();
                paint.setColor(Color.argb(80, 0, 0, 0));
                c.drawPath(tri, paint);
            }
            paint.setColor(Color.WHITE);
            paint.setShader(boardShade);
            for (int k = 0; k < 2; k++) {
                tri.reset();
                for (int j = 0; j < 3; j++) {
                    double a = Math.PI / 2 + k * Math.PI + j * Math.PI * 2 / 3;
                    float x = CX + (float) Math.cos(a) * R, y = CY + (float) Math.sin(a) * R;
                    if (j == 0) tri.moveTo(X(x), Y(y)); else tri.lineTo(X(x), Y(y));
                }
                tri.close();
                c.drawPath(tri, paint);
            }
            paint.setShader(null);
            // 每个玩家的家（浅）和终点（亮一点，一闪一闪）
            for (int p = 0; p < g.players; p++) {
                cornerTri(c, g.home[p], (LIGHT[p] & 0x00FFFFFF) | (120 << 24));
                int a = state == PLAY && g.turn == p ? (int) (150 + 60 * Math.sin(time * 4)) : 110;
                cornerTri(c, g.target[p], (COLORS[p] & 0x00FFFFFF) | (a * 2 / 3 << 24));
            }
            // 洞
            for (int i = 0; i < HOLES; i++) {
                paint.setColor(Color.argb(70, 120, 80, 40));
                c.drawCircle(X(px(i)), Y(py(i) + 2), HOLE_R * s, paint);
                paint.setColor(Color.argb(60, 255, 255, 255));
                c.drawCircle(X(px(i)), Y(py(i) - 1.5f), HOLE_R * 0.75f * s, paint);
            }
            // 落点提示
            if (phase == DEST && state == PLAY) {
                float grow = easeOutBack(Math.min(1, selT / 0.25f));
                for (int k = 0; k < destCount; k++) {
                    int t = dest[k];
                    float pulse = 0.5f + 0.5f * (float) Math.sin(time * 6 + k);
                    paint.setColor((COLORS[g.turn] & 0x00FFFFFF) | ((int) (120 + 90 * pulse) << 24));
                    c.drawCircle(X(px(t)), Y(py(t)), HOLE_R * 0.75f * grow * (1 + 0.15f * pulse) * s, paint);
                    if (baby && t == hintTo && sel == hintFrom) {
                        text.setTextSize(30 * s);
                        text.setColor(Color.argb((int) (255 * pulse), 255, 235, 59));
                        c.drawText("★", X(px(t)), Y(py(t) - 30), text);
                    }
                }
                // 光标落点：画出从拿起的珠子跳过去的路线
                if (cur != sel && candidate(cur)) {
                    int[] pth = new int[HOLES];
                    int n = Checkers.path(sel, cur, parent, pth);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(4 * s);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setColor(Color.argb(170, 255, 255, 255));
                    for (int k = 0; k + 1 < n; k++) {
                        float x0 = px(pth[k]), y0 = py(pth[k]), x1 = px(pth[k + 1]), y1 = py(pth[k + 1]);
                        float mx = (x0 + x1) / 2, my = (y0 + y1) / 2 - (Checkers.dist(pth[k], pth[k + 1]) == 2 ? 34 : 10);
                        Path arc = tri;
                        arc.reset();
                        arc.moveTo(X(x0), Y(y0));
                        arc.quadTo(X(mx), Y(my), X(x1), Y(y1));
                        c.drawPath(arc, paint);
                    }
                    paint.setStrokeCap(Paint.Cap.BUTT);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            // 宝宝提示：该走的那颗珠子上面一颗星星
            boolean myTurn = state == PLAY && (phase == PICK || phase == DEST);
            if (baby && myTurn && phase == PICK && hintFrom >= 0 && idleT > 2.5f) {
                float a = Math.min(1, (idleT - 2.5f) / 0.4f) * (0.6f + 0.4f * (float) Math.sin(time * 5));
                paint.setColor(Color.argb((int) (110 * a), 255, 235, 59));
                c.drawCircle(X(px(hintFrom)), Y(py(hintFrom)), BALL_R * 1.7f * s, paint);
                text.setTextSize(32 * s);
                text.setColor(Color.argb((int) (255 * a), 255, 255, 255));
                c.drawText("★", X(px(hintFrom)), Y(py(hintFrom) - 34), text);
            }
            // 珠子
            for (int i = 0; i < HOLES; i++) {
                int p = g.b[i];
                if (p < 0) continue;
                float lift = 0;
                if (i == sel && phase == DEST) lift = 12 * easeOutBack(Math.min(1, selT / 0.25f)) + 2 * (float) Math.sin(time * 5);
                float sx = 1, sy = 1;
                if (squash[i] < 0.3f) {   // 落地：压扁再弹回
                    float q = squash[i] / 0.3f;
                    float sq = (float) Math.sin(q * Math.PI * 2) * (1 - q) * 0.2f;
                    sx = 1 + sq; sy = 1 - sq;
                }
                float shake = badT < 0.3f && i == cur ? (float) Math.sin(badT * 60) * 5 * (1 - badT / 0.3f) : 0;
                drawBall(c, px(i) + shake, py(i) - lift, p, sx, sy, lift);
            }
            // 正在跳的珠子
            if (phase == MOVING && pathSeg < pathLen - 1) {
                int a = path[pathSeg], b = path[pathSeg + 1];
                float t = easeInOutCubic(Math.min(1, segT));
                boolean hop = isHop(pathSeg);
                float x = px(a) + (px(b) - px(a)) * t, y = py(a) + (py(b) - py(a)) * t;
                float arc = (float) Math.sin(Math.min(1, segT) * Math.PI) * (hop ? 46 : 14);
                float st = hop ? 1 + 0.12f * (float) Math.sin(Math.min(1, segT) * Math.PI) : 1;
                drawBall(c, x, y - arc, movingPlayer, 1 / st, st, arc);
            }
            // 光标
            if (state == PLAY && (phase == PICK || phase == DEST)) {
                float pulse = 1 + 0.08f * (float) Math.sin(time * 6);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setColor(Color.WHITE);
                c.drawCircle(X(curX), Y(curY), (BALL_R + 9) * pulse * s, paint);
                paint.setStrokeWidth(3 * s);
                paint.setColor(COLORS[g.turn]);
                c.drawCircle(X(curX), Y(curY), (BALL_R + 14) * pulse * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        /** 玻璃珠：深色描边 + 上亮下暗 + 白色高光。lift 越高影子越淡越远。 */
        private void drawBall(Canvas c, float x, float y, int p, float sx, float sy, float lift) {
            float X = X(x), Y = Y(y), R = BALL_R * s;
            paint.setColor(Color.argb((int) Math.max(20, 80 - lift), 0, 0, 0));
            rect.set(X - R * 0.9f, Y + R * 0.5f + lift * s, X + R * 0.9f, Y + R * 1.1f + lift * s);
            c.drawOval(rect, paint);
            c.save();
            c.scale(sx, sy, X, Y + R);
            int col = COLORS[p];
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X, Y, R + 2.6f * s, paint);
            paint.setColor(Toon.dark(col, 0.72f));
            c.drawCircle(X, Y, R, paint);
            paint.setColor(col);
            c.drawCircle(X, Y - R * 0.1f, R * 0.88f, paint);
            paint.setColor(Toon.light(col, 0.3f));
            c.drawCircle(X - R * 0.08f, Y - R * 0.28f, R * 0.6f, paint);
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawCircle(X - R * 0.36f, Y - R * 0.4f, R * 0.22f, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            c.drawCircle(X + R * 0.32f, Y + R * 0.38f, R * 0.12f, paint);
            c.restore();
        }

        /** 左边的玩家牌：颜色、名字、到家几颗。轮到谁谁发亮、轻轻跳。 */
        private void drawPanel(Canvas c) {
            float x0 = 40, top = 250;
            for (int p = 0; p < g.players; p++) {
                float y = top + p * 150;
                boolean active = state == PLAY && g.turn == p;
                boolean won = state == OVER && winner == p;
                float bounce = active ? easeOutBack(Math.min(1, turnT / 0.35f)) : 0;
                float k = 1 + 0.05f * bounce + (won ? 0.05f * (float) Math.sin(time * 5) : 0);
                c.save();
                c.scale(k, k, X(x0 + 170), Y(y));
                if (active || won) {
                    paint.setColor(won ? Color.argb(200, 255, 202, 40) : (COLORS[p] & 0x00FFFFFF) | ((int) (130 + 80 * Math.sin(time * 5)) << 24));
                    rect.set(X(x0 - 9), Y(y - 69), X(x0 + 349), Y(y + 69));
                    c.drawRoundRect(rect, 38 * s, 38 * s, paint);
                }
                ui.panel(c, x0, y - 60, x0 + 340, y + 60, 30, active || won ? 0xFFFFF8E1 : 0xFFE3DCEF);
                drawBall(c, x0 + 52, y - 4, p, 1.25f, 1.25f, 0);
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(42 * s);
                text.setColor(Color.rgb(55, 40, 90));
                c.drawText(name(p), X(x0 + 100), Y(y - 6), text);
                text.setTextSize(28 * s);
                text.setColor(Color.rgb(110, 90, 140));
                String sub;
                if (won) sub = "赢啦！";
                else if (active && phase == CPU) { int d = (int) (time * 3) % 4; sub = "想一想" + "...".substring(0, d); }
                else if (active) sub = phase == DEST ? "选个落点" : "该你啦";
                else sub = "到家 " + g.inTarget(p) + "/10";
                c.drawText(sub, X(x0 + 100), Y(y + 34), text);
                text.setTextAlign(Paint.Align.CENTER);
                c.restore();
            }
        }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            ui.pill(c, 30, 24, 250, "👣", "第 " + g.moves + " 步", 0xFF7E57C2, hudPulse);
            if (mode < 2) ui.pill(c, 300, 24, 290, "🏆", "赢了 " + wins[mode] + " 局", 0xFFFF9F43, 0);
            ui.pill(c, 1250, 24, 320, "🎲", modeNames[mode], 0xFF26A69A, 0);
            if (baby) ui.pill(c, 30, 104, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c) {
            String title, sub, l1;
            String[] items;
            int accent = 0xFF7E57C2;
            if (state == TITLE) {
                title = "跳棋"; sub = "把珠子都跳到对面的角，就赢啦";
                l1 = "方向键挑珠子 · OK 拿起 · 再挑个亮点 · OK 放下";
                items = modeNames;
            } else if (state == PAUSE) {
                title = "休息一下"; accent = 0xFF42A5F5; sub = "已经走了 " + g.moves + " 步";
                l1 = "再按 返回 退出";
                items = new String[]{"继续", "重新开始"};
            } else {
                boolean happy = winner >= 0 && human(winner);
                if (winner < 0) { title = "大家都很棒！"; sub = "珠子都堵住啦"; }
                else if (humans() == 1) { title = happy ? "你赢啦！" : "差一点点！"; sub = happy ? "珠子全都到家了，真厉害！" : name(winner) + "先到家了，再来一局吧"; }
                else { title = name(winner) + " 赢啦！"; sub = "大家都下得很棒"; }
                accent = happy || humans() > 1 ? 0xFFFF9F43 : 0xFF42A5F5;
                l1 = "按 返回 换个玩法";
                items = new String[]{"再来一局", "换个玩法"};
            }
            float cw = 1140, chh = 600, l = 800 - cw / 2, t = 450 - chh / 2;
            ui.beginCard(c, cardT, cw, chh, accent);
            mascot.draw(c, ui.X(l + 140), ui.Y(t + 250), 190 * s);
            ui.title(c, title, 800, t + 125, 80, Toon.dark(accent, 0.85f));
            ui.center(c, sub, 800, t + 190, 36, 0xFF6D5A63);
            int n = items.length;
            float bw = n > 2 ? 250 : 280, gap = n > 2 ? 14 : 40, bh = n > 2 ? 72 : 86;
            float x0 = 800 - (n * bw + (n - 1) * gap) / 2 + bw / 2;
            int[] cols = {0xFF4CAF50, 0xFF42A5F5, 0xFFFF9F43, 0xFFAB47BC};
            for (int i = 0; i < n; i++)
                ui.button(c, x0 + i * (bw + gap), t + 300, bw, bh, items[i], cols[i], focus[i]);
            ui.center(c, l1, 800, t + 400, 30, 0xFF8D7B84);
            ui.center(c, "按 OK 键确定", 800, t + 455, 38, Ui.INK);
            ui.hints(c, t + 530, "◀ ▶ 选择", "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            ui.endCard(c);
        }
    }
}
