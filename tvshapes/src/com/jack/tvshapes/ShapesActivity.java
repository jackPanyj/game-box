package com.jack.tvshapes;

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
 * 形状颜色：给小小孩的形状、颜色游戏，四种玩法：
 *   形状盒子（把积木塞进一样形状的洞）、颜色篮子（按颜色放进篮子）、找不同（哪个不一样）、拼拼图（用形状拼出小房子、雪人……）。
 * 操作：◀ ▶ 移动小手，OK 拿起；拿着积木时 ◀ ▶ 选洞（篮子、空位），OK 放下，▼ 放回去。
 * 放错了积木只会弹回来，不扣分；每轮结束按第一次就放对的比例给 1～3 颗星和一张贴纸。
 * 宝宝模式（KidCare.baby()）：只有圆形、正方形、三角形和红黄蓝三种颜色，积木更大，停一会儿会提示放哪儿。
 * 返回 / B / Start：游戏中暂停，暂停时再按返回退出。卡片上 ▲ 开关音乐、▼ 开关音效。
 */
public class ShapesActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, RESULT = 3;
        private static final int SORTER = 0, COLORS = 1, ODD = 2, BUILD = 3;
        // 形状
        private static final int CIRCLE = 0, SQUARE = 1, TRIANGLE = 2, STAR = 3, HEART = 4, RECT = 5, DIAMOND = 6, HEXAGON = 7;
        private static final int NSHAPE = 8;
        // 颜色：红 黄 蓝 绿 橙 紫
        private static final int[] COL = {
                Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(66, 165, 245),
                Color.rgb(102, 187, 106), Color.rgb(255, 152, 0), Color.rgb(171, 71, 188)};
        private static final int[] COL_D = {
                Color.rgb(198, 40, 40), Color.rgb(249, 168, 37), Color.rgb(21, 101, 192),
                Color.rgb(46, 125, 50), Color.rgb(230, 81, 0), Color.rgb(106, 27, 154)};
        // 拼图：每个部件 {形状, x, y, 大小, 横向拉伸, 纵向拉伸, 旋转, 颜色(rgb)}，坐标相对画的中心
        private static final int HOUSE = 0, SNOWMAN = 1, ICECREAM = 2, TREE = 3, CAR = 4, ROCKET = 5;
        private static final float[][][] PICS = {
                {{SQUARE, 0, 70, 1.8f, 1, 1, 0}, {TRIANGLE, 0, -92, 1.9f, 1.3f, 0.8f, 0}},
                {{CIRCLE, 0, 74, 1.9f, 1, 1, 0}, {CIRCLE, 0, -82, 1.3f, 1, 1, 0}},
                {{TRIANGLE, 0, 80, 1.5f, 0.85f, 1.3f, 180}, {CIRCLE, 0, -48, 1.5f, 1, 1, 0}},
                {{CIRCLE, 0, -52, 2.1f, 1, 1, 0}, {SQUARE, 0, 104, 0.8f, 0.7f, 1.3f, 0}},
                {{RECT, 0, 30, 3.0f, 1, 1, 0}, {CIRCLE, -88, 112, 0.9f, 1, 1, 0}, {CIRCLE, 88, 112, 0.9f, 1, 1, 0}},
                {{RECT, 0, 30, 2.2f, 1, 1, 90}, {TRIANGLE, 0, -130, 1.25f, 1, 1, 0},
                        {TRIANGLE, -84, 112, 0.75f, 1, 1, -20}, {TRIANGLE, 84, 112, 0.75f, 1, 1, 20}},
        };
        private static final int[][] PIC_COL = {
                {0xFFFFD54F, 0xFFEF5350},
                {0xFFFAFAFA, 0xFFFAFAFA},
                {0xFFFFB74D, 0xFFF48FB1},
                {0xFF66BB6A, 0xFF8D6E63},
                {0xFF42A5F5, 0xFF455A64, 0xFF455A64},
                {0xFFECEFF1, 0xFFEF5350, 0xFFFFA726, 0xFFFFA726},
        };

        static final class Piece {
            int shape, ci, col, state, spot, stack;
            float x, y, hx, hy, size, sx = 1, sy = 1, rot, fx, fy, t, sq, wob, enter;
            boolean wrong, distractor;
        }
        static final int TRAY = 0, HELD = 1, FLY = 2, DONE = 3, BACK = 4, GONE = 5;
        static final class Spot { int shape, ci, filled; float x, y, size, sx = 1, sy = 1, rot, glow, shake, sq; int col; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Path[] unit = new Path[NSHAPE];
        private final ArrayList<Piece> pieces = new ArrayList<>();
        private final ArrayList<Spot> spots = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), freeBits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        // 宝宝模式：3 种形状、3 种颜色、积木更大、停一会儿会亮起提示
        private final boolean baby = KidCare.baby();
        private final int nShape = baby ? 3 : NSHAPE, nCol = baby ? 3 : 6;
        private final float pieceSize = baby ? 1.75f : 1.45f;
        private final String sfxKey = baby ? "_baby" : "";

        private int state = TITLE, mode, modeSel;
        private float time, cardT, resT, shownStars, starPulse, progPulse;
        private final int[] best = new int[4];
        private int totalStars;

        // 一轮
        private int setNo, setCount, placed, firstTry, held = -1, traySel, spotSel, picKind;
        private float aliveDX, aliveDY;
        private float handX = 800, handY = 760, idleT, setDoneT, aliveT, setEnterT;
        private boolean setDone;
        private final int[] picOrder = new int[6];
        // 找不同
        private int qi, oddIdx, sel, oddN;
        private boolean answered, wrongThisQ;
        private float ansT, selX = 800;
        private final int[] oddShape = new int[4], oddCol = new int[4];
        private final float[] oddWob = new float[4], oddK = new float[4];
        private final boolean[] oddDim = new boolean[4];
        // 结算
        private int resultStars, stickerShape, stickerCol;
        private boolean newBest;

        private Shader wall, floor;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("shapes", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            for (int m = 0; m < 4; m++) best[m] = prefs.getInt("best" + m + sfxKey, 0);
            totalStars = prefs.getInt("stars" + sfxKey, 0);
            shownStars = totalStars;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，数字变化时 HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            buildShapes();
            setFocusable(true);
        }

        /** 每种形状一条单位路径（大约 100×100，中心在原点），画的时候用画布缩放，不用每帧新建。 */
        private void buildShapes() {
            for (int k = 0; k < NSHAPE; k++) unit[k] = new Path();
            unit[CIRCLE].addCircle(0, 0, 50, Path.Direction.CW);
            unit[SQUARE].addRoundRect(new RectF(-48, -48, 48, 48), 10, 10, Path.Direction.CW);
            Path t = unit[TRIANGLE];
            t.moveTo(0, -50); t.lineTo(54, 44); t.lineTo(-54, 44); t.close();
            Path st = unit[STAR];
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? 54 : 24;
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r + 4;
                if (i == 0) st.moveTo(x, y); else st.lineTo(x, y);
            }
            st.close();
            Path h = unit[HEART];
            h.moveTo(0, 46); h.cubicTo(-76, -4, -44, -66, 0, -30); h.cubicTo(44, -66, 76, -4, 0, 46); h.close();
            unit[RECT].addRoundRect(new RectF(-50, -28, 50, 28), 8, 8, Path.Direction.CW);
            Path d = unit[DIAMOND];
            d.moveTo(0, -54); d.lineTo(40, 0); d.lineTo(0, 54); d.lineTo(-40, 0); d.close();
            Path hx = unit[HEXAGON];
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3;
                float x = (float) Math.cos(a) * 50, y = (float) Math.sin(a) * 50;
                if (i == 0) hx.moveTo(x, y); else hx.lineTo(x, y);
            }
            hx.close();
        }

        // ------------------------------------------------------------ 流程

        private void startRound(int m) {
            mode = m; state = PLAY; cardT = 0;
            bits.clear(); pops.clear();
            placed = 0; firstTry = 0; setNo = 0; held = -1;
            if (m == SORTER) setCount = 3;
            else if (m == COLORS) setCount = 2;
            else if (m == BUILD) {
                setCount = baby ? 2 : 3;
                int n = baby ? 4 : 6;
                for (int i = 0; i < n; i++) picOrder[i] = i;
                for (int i = n - 1; i > 0; i--) { int j = random.nextInt(i + 1); int tt = picOrder[i]; picOrder[i] = picOrder[j]; picOrder[j] = tt; }
            } else { setCount = 8; qi = -1; }
            if (m == ODD) nextOdd(); else newSet();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private float trayX(int i, int n) { float gap = Math.min(300, 1360f / n); return 800 + (i - (n - 1) / 2f) * gap; }

        private Piece addPiece(int shape, int ci, int col, float hx, float hy) {
            Piece p = new Piece();
            p.shape = shape; p.ci = ci; p.col = col; p.hx = hx; p.hy = hy; p.x = hx; p.y = hy + 400;
            p.size = pieceSize; p.state = TRAY; p.enter = -pieces.size() * 0.08f;
            pieces.add(p);
            return p;
        }

        private void newSet() {
            pieces.clear(); spots.clear();
            setDone = false; setDoneT = 0; aliveT = 0; setEnterT = 0; idleT = 0; held = -1;
            if (mode == SORTER) {
                int n = baby ? 3 : Math.min(5, 3 + setNo);
                int[] sh = pickDistinct(n, nShape);
                int[] cs = pickDistinct(n, nCol);
                for (int i = 0; i < n; i++) {
                    Spot sp = new Spot();
                    sp.shape = sh[i]; sp.x = trayX(i, n); sp.y = 330; sp.size = pieceSize * 1.08f;
                    spots.add(sp);
                }
                int[] perm = pickDistinct(n, n);
                for (int i = 0; i < n; i++) addPiece(sh[perm[i]], cs[perm[i]], COL[cs[perm[i]]], trayX(i, n), 745);
            } else if (mode == COLORS) {
                int nb = baby ? 3 : 4, ni = baby ? 5 : 7;
                int[] cs = pickDistinct(nb, nCol);
                for (int i = 0; i < nb; i++) {
                    Spot sp = new Spot();
                    sp.ci = cs[i]; sp.x = 800 + (i - (nb - 1) / 2f) * 340; sp.y = 330; sp.size = 2.2f;
                    spots.add(sp);
                }
                for (int i = 0; i < ni; i++) {
                    int ci = cs[i < nb ? i : random.nextInt(nb)];
                    int shape = baby ? CIRCLE : (random.nextInt(3) == 0 ? STAR : random.nextBoolean() ? HEART : CIRCLE);
                    Piece p = addPiece(shape, ci, COL[ci], 0, 760);
                    p.size = baby ? 1.25f : 1.05f;
                }
                for (int i = pieces.size() - 1; i > 0; i--) { int j = random.nextInt(i + 1); Piece tt = pieces.get(i); pieces.set(i, pieces.get(j)); pieces.set(j, tt); }
                for (int i = 0; i < ni; i++) { Piece p = pieces.get(i); p.hx = trayX(i, ni); p.x = p.hx; p.enter = -i * 0.08f; }
            } else {   // 拼拼图
                picKind = picOrder[setNo];
                float[][] parts = PICS[picKind];
                for (int q = 0; q < parts.length; q++) {
                    float[] pt = parts[q];
                    Spot sp = new Spot();
                    sp.shape = (int) pt[0]; sp.x = 800 + pt[1]; sp.y = 320 + pt[2]; sp.size = pt[3]; sp.sx = pt[4]; sp.sy = pt[5]; sp.rot = pt[6];
                    sp.col = PIC_COL[picKind][q];
                    spots.add(sp);
                }
                int n = parts.length + (baby ? 0 : 1);
                int[] perm = pickDistinct(n, n);
                for (int i = 0; i < n; i++) {
                    int k = perm[i];
                    if (k < parts.length) addPiece((int) parts[k][0], -1, PIC_COL[picKind][k], trayX(i, n), 770).size = Math.min(1.3f, parts[k][3] * 0.7f);
                    else {
                        int shape;
                        do { shape = random.nextInt(nShape); } while (inPicture(shape));
                        Piece p = addPiece(shape, -1, COL[random.nextInt(nCol)], trayX(i, n), 770);
                        p.size = 1.1f; p.distractor = true;
                    }
                }
                for (int i = 0; i < pieces.size(); i++) pieces.get(i).enter = -i * 0.08f;
            }
            traySel = firstTray(handX);
        }

        private boolean inPicture(int shape) {
            for (Spot sp : spots) if (sp.shape == shape) return true;
            return false;
        }

        private int[] pickDistinct(int n, int from) {
            int[] all = new int[from];
            for (int i = 0; i < from; i++) all[i] = i;
            for (int i = from - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = all[i]; all[i] = all[j]; all[j] = t; }
            int[] out = new int[n];
            System.arraycopy(all, 0, out, 0, n);
            return out;
        }

        private void nextOdd() {
            qi++;
            if (qi >= setCount) { finishRound(); return; }
            oddN = baby ? 3 : 4;
            oddIdx = random.nextInt(oddN);
            boolean byShape = baby ? qi < 5 : qi % 2 == 0;
            int a, b, ca, cb;
            if (byShape) {
                a = random.nextInt(nShape);
                do { b = random.nextInt(nShape); } while (b == a);
                ca = cb = random.nextInt(nCol);
            } else {
                a = b = random.nextInt(nShape);
                ca = random.nextInt(nCol);
                do { cb = random.nextInt(nCol); } while (cb == ca);
            }
            for (int i = 0; i < 4; i++) {
                oddShape[i] = i == oddIdx ? b : a;
                oddCol[i] = i == oddIdx ? cb : ca;
                oddWob[i] = 0; oddDim[i] = false; oddK[i] = 1;
            }
            sel = oddN / 2; selX = oddX(sel);
            answered = false; ansT = 0; wrongThisQ = false; setEnterT = 0;
        }

        private float oddX(int i) { return 800 + (i - (oddN - 1) / 2f) * (baby ? 400 : 330); }

        private void finishRound() {
            float r = placed == 0 ? 1 : firstTry / (float) placed;
            resultStars = r >= 0.85f ? 3 : r >= 0.5f ? 2 : 1;
            newBest = resultStars > best[mode];
            if (newBest) { best[mode] = resultStars; prefs.edit().putInt("best" + mode + sfxKey, resultStars).apply(); }
            totalStars += resultStars;
            prefs.edit().putInt("stars" + sfxKey, totalStars).apply();
            starPulse = 1;
            stickerShape = random.nextInt(nShape); stickerCol = random.nextInt(nCol);
            state = RESULT; cardT = -0.25f; resT = 0;
            sound(Sfx.WIN);
            if (music != null) music.pause();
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
            if (state == RESULT) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT, right = k == KeyEvent.KEYCODE_DPAD_RIGHT;
            boolean ok = isOk(k);
            if (state == PLAY) {
                if (repeat > 0) return true;
                idleT = 0;
                if (mode == ODD) {
                    if ((left || right) && !answered) {
                        int n = Math.max(0, Math.min(oddN - 1, sel + (left ? -1 : 1)));
                        if (n != sel) { sel = n; sound(Sfx.MOVE); }
                    } else if (ok && !answered && setEnterT > 0.4f) pickOdd(sel);
                    return left || right || ok || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
                }
                if (setDone) return true;
                if (left || right) { moveSel(left ? -1 : 1); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN) { if (held >= 0) putBack(); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_UP) return true;
                if (ok) { if (held < 0) pickUp(); else drop(); return true; }
                return false;
            }
            if (repeat > 0) return true;
            if (ok) {
                if (state == TITLE && cardT > 0.3f) startRound(modeSel);
                else if (state == RESULT && resT > 0.8f) { state = TITLE; cardT = 0; sound(Sfx.CLICK); }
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
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE) {
                        int n = Math.max(0, Math.min(3, modeSel + (left ? -1 : 1)));
                        if (n != modeSel) { modeSel = n; sound(Sfx.MOVE); }
                    } else if (state == PAUSE && left) { state = TITLE; cardT = 0; sound(Sfx.CLICK); }
                    return true;
            }
            return false;
        }

        // ---- 拿起 / 放下

        private boolean selectable(Spot sp) { return mode == COLORS || sp.filled == 0; }

        private int firstTray(float nearX) {
            int bestI = -1; float bd = 1e9f;
            for (int i = 0; i < pieces.size(); i++) {
                Piece p = pieces.get(i);
                if (p.state != TRAY) continue;
                float d = Math.abs(p.hx - nearX);
                if (d < bd) { bd = d; bestI = i; }
            }
            return bestI;
        }

        private int nearestSpot(float nearX) {
            int bestI = -1; float bd = 1e9f;
            for (int i = 0; i < spots.size(); i++) {
                Spot sp = spots.get(i);
                if (!selectable(sp)) continue;
                float d = Math.abs(sp.x - nearX);
                if (d < bd) { bd = d; bestI = i; }
            }
            return bestI;
        }

        /** ◀ ▶：在积木（没拿东西时）或者洞/篮子/空位（拿着时）之间按 x 顺序移动。 */
        private void moveSel(int d) {
            if (held < 0) {
                if (traySel < 0) { traySel = firstTray(handX); return; }
                float cx = pieces.get(traySel).hx;
                int bestI = -1; float bd = 1e9f;
                for (int i = 0; i < pieces.size(); i++) {
                    Piece p = pieces.get(i);
                    if (p.state != TRAY || i == traySel) continue;
                    float dx = (p.hx - cx) * d;
                    if (dx > 1 && dx < bd) { bd = dx; bestI = i; }
                }
                if (bestI >= 0) { traySel = bestI; sound(Sfx.MOVE); }
            } else {
                if (spotSel < 0) { spotSel = nearestSpot(handX); return; }
                Spot cur = spots.get(spotSel);
                int bestI = -1; float bd = 1e9f;
                for (int i = 0; i < spots.size(); i++) {
                    Spot sp = spots.get(i);
                    if (!selectable(sp) || i == spotSel) continue;
                    float dx = (sp.x - cur.x) * d + Math.abs(sp.y - cur.y) * 0.01f;
                    if (sp.x == cur.x) dx = (sp.y - cur.y) * d * 0.5f;   // 同一竖排（雪人、火箭）：按上下排
                    if (dx > 0.5f && dx < bd) { bd = dx; bestI = i; }
                }
                if (bestI >= 0) { spotSel = bestI; sound(Sfx.MOVE); }
            }
        }

        private void pickUp() {
            if (traySel < 0 || traySel >= pieces.size() || pieces.get(traySel).state != TRAY) { traySel = firstTray(handX); return; }
            Piece p = pieces.get(traySel);
            p.state = HELD; p.sq = 1;
            held = traySel;
            spotSel = nearestSpot(p.hx);
            sound(Sfx.PICK);
        }

        private void putBack() {
            Piece p = pieces.get(held);
            p.state = BACK; p.fx = p.x; p.fy = p.y; p.t = 0;
            traySel = held; held = -1;
            sound(Sfx.MOVE);
        }

        private boolean accepts(Spot sp, Piece p) {
            if (mode == COLORS) return sp.ci == p.ci;
            return sp.shape == p.shape && sp.filled == 0;
        }

        private void drop() {
            if (spotSel < 0) return;
            Piece p = pieces.get(held);
            Spot sp = spots.get(spotSel);
            if (accepts(sp, p)) {
                p.state = FLY; p.fx = p.x; p.fy = p.y; p.t = 0; p.spot = spotSel; p.stack = sp.filled;
                sp.filled++;
                placed++;
                if (!p.wrong) firstTry++;
                held = -1;
                sound(Sfx.WHOOSH);
            } else {
                p.state = BACK; p.fx = p.x; p.fy = p.y; p.t = 0; p.wrong = true;
                sp.shake = 1;
                held = -1;
                sound(Sfx.BOING);
            }
            traySel = firstTray(handX);
        }

        private void pickOdd(int i) {
            if (i == oddIdx) {
                answered = true; ansT = 0;
                placed++;
                if (!wrongThisQ) firstTry++;
                sparks(oddX(i), 470, 22, COL[oddCol[i]]);
                pop(oddX(i), 300, "★", Color.rgb(255, 213, 79), 76);
                progPulse = 1;
                sound(Sfx.CHEER);
            } else {
                oddWob[i] = 1; oddDim[i] = true; wrongThisQ = true;
                sound(Sfx.BOING);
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
            resT += dt;
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt;
                if (b.life <= 0) { bits.remove(i); freeBits.add(b); }
            }
            starPulse = Math.max(0, starPulse - dt * 3);
            progPulse = Math.max(0, progPulse - dt * 3);
            shownStars += (totalStars - shownStars) * Math.min(1, dt * 8);
            if (Math.abs(totalStars - shownStars) < 0.05f) shownStars = totalStars;
            if (state != PLAY) return;
            setEnterT += dt;
            idleT += dt;
            if (mode == ODD) { updateOdd(dt); return; }

            // 小手跟着选中的东西走（缓动）
            float tx = handX, ty = handY;
            if (held >= 0 && spotSel >= 0) { Spot sp = spots.get(spotSel); tx = sp.x; ty = sp.y - 40; }
            else if (held < 0 && traySel >= 0 && traySel < pieces.size()) { Piece p = pieces.get(traySel); tx = p.hx; ty = p.hy + 10; }
            handX += (tx - handX) * Math.min(1, dt * 12);
            handY += (ty - handY) * Math.min(1, dt * 12);

            for (Spot sp : spots) {
                sp.shake = Math.max(0, sp.shake - dt * 2.2f);
                sp.glow = Math.max(0, sp.glow - dt * 1.5f);
                sp.sq = Math.max(0, sp.sq - dt * 2.5f);
            }
            for (int i = 0; i < pieces.size(); i++) {
                Piece p = pieces.get(i);
                p.sq = Math.max(0, p.sq - dt * 2.4f);
                p.wob = Math.max(0, p.wob - dt * 1.6f);
                p.enter += dt;
                switch (p.state) {
                    case TRAY: {
                        float e = easeOutBack(clamp01(p.enter / 0.45f));
                        p.x = p.hx; p.y = p.hy + (1 - e) * 420;
                        p.sx += (1 - p.sx) * Math.min(1, dt * 10); p.sy += (1 - p.sy) * Math.min(1, dt * 10);
                        p.rot += (0 - p.rot) * Math.min(1, dt * 10);
                        break;
                    }
                    case HELD:
                        p.x += (handX - p.x) * Math.min(1, dt * 18);
                        p.y += (handY - 70 - p.y) * Math.min(1, dt * 18);
                        break;
                    case FLY: {
                        p.t += dt;
                        Spot sp = spots.get(p.spot);
                        float tgx = sp.x, tgy = sp.y;
                        if (mode == COLORS) { tgx = sp.x + ((p.stack * 37) % 90) - 45; tgy = sp.y - 20 - Math.min(3, p.stack) * 8; }
                        float u = easeInOutCubic(clamp01(p.t / 0.45f));
                        p.x = p.fx + (tgx - p.fx) * u;
                        p.y = p.fy + (tgy - p.fy) * u - 90 * (float) Math.sin(u * Math.PI);
                        if (mode == BUILD) {
                            p.sx = 1 + (sp.size * sp.sx / p.size - 1) * u;
                            p.sy = 1 + (sp.size * sp.sy / p.size - 1) * u;
                            p.rot = sp.rot * u;
                        }
                        if (p.t >= 0.45f) landed(p, sp);
                        break;
                    }
                    case DONE:
                        if (mode == SORTER) {   // 掉进洞里：先压扁，再缩小往下沉
                            p.t += dt;
                            if (p.t > 0.5f) p.state = GONE;
                        }
                        break;
                    case BACK: {
                        p.t += dt;
                        float u = clamp01(p.t / 0.55f);
                        float e = easeOutBounce(u);
                        p.x = p.fx + (p.hx - p.fx) * easeOutCubic(u);
                        p.y = p.fy + (p.hy - p.fy) * e;
                        if (u >= 1) { p.state = TRAY; p.enter = 1; p.sq = 1; p.wob = 1; }
                        break;
                    }
                }
            }

            if (!setDone && setComplete()) {
                setDone = true; setDoneT = 0; aliveT = 0;
                sound(Sfx.CHEER);
                if (mode == BUILD) {
                    sparks(800, 320, 30, Color.rgb(255, 213, 79));
                    for (Piece p : pieces) if (p.distractor && p.state == TRAY) { p.state = BACK; p.fx = p.x; p.fy = p.y; p.t = 0; p.hy = 1100; }
                    if (picKind == CAR || picKind == ROCKET) sound(Sfx.VROOM);
                }
                pop(800, mode == BUILD ? 120 : 180, "★", Color.rgb(255, 213, 79), 96);
                progPulse = 1;
            }
            if (setDone) {
                setDoneT += dt; aliveT += dt;
                if (setDoneT > (mode == BUILD ? 2.6f : 1.5f)) {
                    setNo++;
                    if (setNo >= setCount) finishRound();
                    else newSet();
                }
            }
            // 宝宝模式：拿着积木停 3 秒，对的位置会亮起来
            if (baby && held >= 0 && idleT > 3) {
                Piece p = pieces.get(held);
                for (Spot sp : spots) if (accepts(sp, p)) sp.glow = Math.max(sp.glow, 0.6f + 0.4f * (float) Math.sin(time * 6));
            }
        }

        private void landed(Piece p, Spot sp) {
            p.state = DONE; p.t = 0; p.sq = 1;
            sp.sq = 1; sp.glow = 1;
            if (mode == COLORS) { p.x = sp.x + ((p.stack * 37) % 90) - 45; p.y = sp.y - 20 - Math.min(3, p.stack) * 8; }
            else { p.x = sp.x; p.y = sp.y; }
            sparks(sp.x, sp.y, 14, mode == COLORS ? COL[sp.ci] : Color.rgb(255, 241, 118));
            pop(sp.x, sp.y - 110, "★", Color.rgb(255, 213, 79), 60);
            progPulse = 1;
            sound(mode == SORTER ? Sfx.PLOP : Sfx.SNAP);
        }

        private boolean setComplete() {
            if (mode == BUILD) { for (Spot sp : spots) if (sp.filled == 0) return false; for (Piece p : pieces) if (p.state == FLY) return false; return true; }
            for (Piece p : pieces) if (p.state == TRAY || p.state == HELD || p.state == FLY || p.state == BACK) return false;
            if (mode == SORTER) for (Piece p : pieces) if (p.state == DONE) return false;
            return true;
        }

        private void updateOdd(float dt) {
            selX += (oddX(sel) - selX) * Math.min(1, dt * 14);
            for (int i = 0; i < 4; i++) {
                oddWob[i] = Math.max(0, oddWob[i] - dt * 1.8f);
                float tk = !answered && i == sel ? 1.12f : 1f;
                oddK[i] += (tk - oddK[i]) * Math.min(1, dt * 12);
            }
            if (answered) {
                ansT += dt;
                if (ansT > 1.6f) nextOdd();
            }
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = freeBits.isEmpty() ? new Bit() : freeBits.remove(freeBits.size() - 1);
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 200 + random.nextFloat() * 420;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 220;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 3 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 0.95f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n = 7.5625f, d = 2.75f;
            if (t < 1 / d) return n * t * t;
            if (t < 2 / d) { t -= 1.5f / d; return n * t * t + 0.75f; }
            if (t < 2.5 / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
            t -= 2.625f / d; return n * t * t + 0.984375f;
        }
        private static int alpha(int color, float a) { return (color & 0x00FFFFFF) | ((int) (255 * clamp01(a)) << 24); }
        /** 挤压回弹：t 从 1 衰减到 0，返回压扁的量。 */
        private static float squash(float t) { return t > 0 ? (float) Math.sin((1 - t) * Math.PI * 3) * 0.2f * t : 0; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                wall = new LinearGradient(0, 0, 0, Y(600), Color.rgb(255, 243, 224), Color.rgb(255, 224, 178), Shader.TileMode.CLAMP);
                floor = new LinearGradient(0, Y(590), 0, h, Color.rgb(215, 167, 120), Color.rgb(161, 110, 70), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(wall);
            c.drawRect(0, 0, w, Y(600), paint);
            paint.setColor(Color.WHITE);
            paint.setShader(floor);
            c.drawRect(0, Y(590), w, h, paint);
            paint.setShader(null);
            // 墙上的小彩旗
            for (int i = 0; i < 14; i++) {
                float x = 60 + i * 115, y = 40 + 14 * (float) Math.sin(i * 0.9f);
                paint.setColor(alpha(COL[i % 6], 0.55f));
                path.reset();
                path.moveTo(X(x - 34), Y(y)); path.lineTo(X(x + 34), Y(y)); path.lineTo(X(x), Y(y + 52 + 4 * (float) Math.sin(time * 2 + i)));
                path.close();
                c.drawPath(path, paint);
            }
            // 地板缝
            paint.setColor(Color.argb(40, 0, 0, 0));
            for (int i = 1; i < 4; i++) c.drawRect(0, Y(600 + i * 80), w, Y(603 + i * 80), paint);

            if (state == PLAY || state == PAUSE) {
                if (mode == ODD) drawOdd(c);
                else drawBoard(c);
            } else drawTitleScene(c);

            for (Bit b : bits) {
                float a = Math.min(1, b.life / b.max * 1.5f);
                if (b.star) {
                    text.setTextSize(30 * s);
                    text.setColor(alpha(b.color, a));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor(alpha(b.color, a));
                    c.drawCircle(X(b.x), Y(b.y), 7 * s * (0.5f + 0.5f * a), paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 80 * easeOutCubic(t);
                float a = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(alpha(Color.BLACK, a * 0.3f));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor(alpha(p.color, a));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        /** 画一个形状积木：中心 (x,y)，size=1 大约 100 像素。face=true 时带小脸。 */
        private void shape(Canvas c, int k, float x, float y, float size, float sx, float sy, float rot, int col, int dark, boolean face, float sq) {
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(rot);
            c.scale(s * size * sx * (1 + sq), s * size * sy * (1 - sq));
            paint.setColor(dark);
            c.save(); c.translate(0, 5); c.drawPath(unit[k], paint); c.restore();
            paint.setColor(col);
            c.drawPath(unit[k], paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            c.drawCircle(-18, -18, 9, paint);
            c.restore();
            if (face) {   // 脸不跟着拉伸，保持圆圆的
                c.save();
                c.translate(X(x), Y(y + (k == TRIANGLE ? 14 : k == HEART ? -4 : 0) * size));
                c.scale(s * size * (1 + sq), s * size * (1 - sq));
                boolean blink = (time + x * 0.01f) % 3.4f > 3.25f;
                paint.setColor(Color.rgb(62, 39, 35));
                if (blink) { c.drawRect(-20, -6, -10, -3, paint); c.drawRect(10, -6, 20, -3, paint); }
                else { c.drawCircle(-15, -5, 5, paint); c.drawCircle(15, -5, 5, paint); }
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3.5f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                rect.set(-9, 0, 9, 14);
                c.drawArc(rect, 20, 140, false, paint);
                paint.setStyle(Paint.Style.FILL);
                c.restore();
            }
        }

        private int darker(int col) {
            return Color.rgb(Color.red(col) * 3 / 4, Color.green(col) * 3 / 4, Color.blue(col) * 3 / 4);
        }

        private void drawBoard(Canvas c) {
            if (mode == SORTER) drawSorterBox(c);
            else if (mode == COLORS) for (int i = 0; i < spots.size(); i++) drawBasket(c, spots.get(i), true);
            else drawPicture(c);

            // 拼好的小汽车开走、小火箭飞走
            float ax = 0, ay = 0;
            if (mode == BUILD && setDone) {
                float u = easeInCubic(clamp01((aliveT - 0.8f) / 1.3f));
                if (picKind == CAR) ax = 950 * u;
                if (picKind == ROCKET) ay = -850 * u;
            }
            aliveDX = ax; aliveDY = ay;
            // 篮子里的东西要画在篮子后片和前片之间
            for (Piece p : pieces) {
                if (p.state == GONE || p.state == HELD) continue;
                boolean moved = mode == BUILD && p.state == DONE && (ax != 0 || ay != 0);
                if (moved) { c.save(); c.translate(ax * s, ay * s); }
                if (p.state == DONE && mode == SORTER) {
                    float u = clamp01(p.t / 0.5f);
                    float k = 1 - easeInCubic(u);
                    if (k > 0.02f) {
                        c.save();
                        c.clipRect(0, 0, getWidth(), Y(p.y + 40));
                        shape(c, p.shape, p.x, p.y + 30 * u, p.size * k, 1, 1, 0, p.col, darker(p.col), true, squash(p.sq));
                        c.restore();
                    }
                    continue;
                }
                if (p.state == TRAY && traySel >= 0 && pieces.get(traySel) == p && held < 0) {   // 选中：脚下一圈光，轻轻呼吸
                    paint.setColor(Color.argb((int) (110 + 70 * Math.sin(time * 6)), 255, 241, 118));
                    rect.set(X(p.x - 90 * p.size), Y(p.y + 40 * p.size), X(p.x + 90 * p.size), Y(p.y + 75 * p.size));
                    c.drawOval(rect, paint);
                }
                float breathe = p.state == TRAY ? 0.02f * (float) Math.sin(time * 3 + p.hx * 0.01f) : 0;
                float wob = p.wob > 0 ? (float) Math.sin(p.wob * 24) * 12 * p.wob : 0;
                shape(c, p.shape, p.x, p.y, p.size, p.sx, p.sy, p.rot + wob, p.col, darker(p.col), mode != BUILD || p.state != DONE, squash(p.sq) + breathe);
                if (moved) c.restore();
            }
            if (mode == COLORS) for (Spot sp : spots) drawBasket(c, sp, false);
            if (mode == BUILD && setDone) drawAlive(c);

            // 拿着的积木：影子 + 抬起来
            if (held >= 0) {
                Piece p = pieces.get(held);
                paint.setColor(Color.argb(50, 0, 0, 0));
                float sy = spotSel >= 0 ? spots.get(spotSel).y + 60 : p.hy + 60;
                rect.set(X(p.x - 60 * p.size), Y(sy - 12), X(p.x + 60 * p.size), Y(sy + 12));
                c.drawOval(rect, paint);
                shape(c, p.shape, p.x, p.y + 6 * (float) Math.sin(time * 4), p.size * 1.08f, 1, 1, 6 * (float) Math.sin(time * 3), p.col, darker(p.col), true, squash(p.sq));
            }
            if (!setDone) drawHand(c);
        }

        private void drawSorterBox(Canvas c) {
            float e = easeOutBack(clamp01(setEnterT / 0.5f));
            float l = 160, r = 1440, t = 200, b = 470;
            c.save();
            c.translate(0, (1 - e) * -500 * s);
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(X(l + 10), Y(b), X(r + 10), Y(b + 40));
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(30, 136, 229));
            rect.set(X(l), Y(t + 40), X(r), Y(b));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            paint.setColor(Color.rgb(100, 181, 246));
            rect.set(X(l - 20), Y(t), X(r + 20), Y(t + 270));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(X(l), Y(t + 12), X(r), Y(t + 40));
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            for (int i = 0; i < spots.size(); i++) {
                Spot sp = spots.get(i);
                float shx = sp.shake > 0 ? (float) Math.sin(sp.shake * 30) * 12 * sp.shake : 0;
                if (sp.glow > 0) {
                    paint.setColor(alpha(Color.rgb(255, 241, 118), sp.glow * 0.8f));
                    c.drawCircle(X(sp.x), Y(sp.y), 90 * sp.size * s, paint);
                }
                shape(c, sp.shape, sp.x + shx, sp.y, sp.size, 1, 1, 0, Color.rgb(13, 71, 161), Color.rgb(21, 101, 192), false, squash(sp.sq));
                if (sp.filled > 0) {   // 塞进去了：洞里冒个小星星
                    text.setTextSize(44 * s);
                    text.setColor(Color.rgb(255, 213, 79));
                    c.drawText("★", X(sp.x), Y(sp.y + 16), text);
                }
            }
            c.restore();
        }

        private void drawBasket(Canvas c, Spot sp, boolean backPart) {
            float e = easeOutBack(clamp01(setEnterT / 0.5f));
            float sq = squash(sp.sq), shx = sp.shake > 0 ? (float) Math.sin(sp.shake * 30) * 12 * sp.shake : 0;
            c.save();
            c.translate(X(sp.x + shx), Y(sp.y + 60 + (1 - e) * -600));
            c.scale(s * (1 + sq), s * (1 - sq));
            int col = COL[sp.ci], dark = COL_D[sp.ci];
            if (backPart) {
                if (sp.glow > 0) { paint.setColor(alpha(Color.rgb(255, 241, 118), sp.glow * 0.8f)); c.drawCircle(0, -30, 170, paint); }
                paint.setColor(Color.argb(50, 0, 0, 0));
                rect.set(-140, 90, 140, 120); c.drawOval(rect, paint);
                paint.setColor(dark);
                rect.set(-130, -80, 130, -40); c.drawOval(rect, paint);
                // 提手
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(14);
                paint.setColor(dark);
                rect.set(-100, -190, 100, 0);
                c.drawArc(rect, 180, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                paint.setColor(col);
                path.reset();
                path.moveTo(-135, -60); path.lineTo(135, -60); path.lineTo(105, 100); path.lineTo(-105, 100); path.close();
                c.drawPath(path, paint);
                paint.setColor(Color.argb(50, 255, 255, 255));
                for (int i = 0; i < 3; i++) { rect.set(-120 + i * 8, -30 + i * 40, 120 - i * 8, -18 + i * 40); c.drawRoundRect(rect, 6, 6, paint); }
                paint.setColor(dark);
                rect.set(-142, -72, 142, -48); c.drawRoundRect(rect, 12, 12, paint);
                // 篮子上的颜色小圆点（不用字）
                paint.setColor(Color.WHITE);
                c.drawCircle(0, 44, 30, paint);
                paint.setColor(col);
                c.drawCircle(0, 44, 22, paint);
            }
            c.restore();
        }

        private void drawPicture(Canvas c) {
            float e = easeOutBack(clamp01(setEnterT / 0.5f));
            c.save();
            c.scale(e, e, X(800), Y(320));
            // 底板
            paint.setColor(Color.argb(170, 255, 255, 255));
            rect.set(X(520), Y(70), X(1080), Y(560));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            if (picKind == CAR) {   // 小路
                paint.setColor(Color.rgb(176, 190, 197));
                rect.set(X(530), Y(470), X(1070), Y(500));
                c.drawRect(rect, paint);
            }
            for (Spot sp : spots) {
                if (sp.filled > 0) continue;
                float shx = sp.shake > 0 ? (float) Math.sin(sp.shake * 30) * 12 * sp.shake : 0;
                if (sp.glow > 0) {
                    paint.setColor(alpha(Color.rgb(255, 241, 118), sp.glow * 0.8f));
                    c.drawCircle(X(sp.x), Y(sp.y), 70 * sp.size * s, paint);
                }
                // 虚线轮廓 = 浅灰剪影
                c.save();
                c.translate(X(sp.x + shx), Y(sp.y));
                c.rotate(sp.rot);
                c.scale(s * sp.size * sp.sx, s * sp.size * sp.sy);
                paint.setColor(Color.argb(60, 0, 0, 0));
                c.drawPath(unit[sp.shape], paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4 / Math.max(0.5f, sp.size));
                paint.setColor(Color.argb((int) (140 + 80 * Math.sin(time * 4)), 255, 255, 255));
                c.drawPath(unit[sp.shape], paint);
                paint.setStyle(Paint.Style.FILL);
                c.restore();
            }
            c.restore();
        }

        /** 拼好之后画面活起来。 */
        private void drawAlive(Canvas c) {
            float a = aliveT;
            float k = easeOutBack(clamp01(a / 0.5f));
            switch (picKind) {
                case HOUSE: {
                    c.save(); c.scale(k, k, X(800), Y(420));
                    paint.setColor(Color.rgb(141, 110, 99));
                    rect.set(X(770), Y(350), X(830), Y(458)); c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                    paint.setColor(Color.rgb(255, 241, 118));
                    rect.set(X(670), Y(320), X(730), Y(375)); c.drawRect(rect, paint);
                    rect.set(X(870), Y(320), X(930), Y(375)); c.drawRect(rect, paint);
                    c.restore();
                    for (int i = 0; i < 3; i++) {
                        float u = ((a * 0.7f) + i / 3f) % 1;
                        paint.setColor(Color.argb((int) (180 * (1 - u)), 220, 220, 220));
                        c.drawCircle(X(880 + 20 * u), Y(170 - 120 * u), (14 + 16 * u) * s, paint);
                    }
                    break;
                }
                case SNOWMAN: {
                    c.save(); c.scale(k, k, X(800), Y(240));
                    paint.setColor(Color.rgb(62, 39, 35));
                    c.drawCircle(X(778), Y(228), 7 * s, paint); c.drawCircle(X(822), Y(228), 7 * s, paint);
                    for (int i = 0; i < 3; i++) c.drawCircle(X(800), Y(350 + i * 40), 8 * s, paint);
                    paint.setColor(Color.rgb(255, 112, 67));
                    path.reset(); path.moveTo(X(800), Y(240)); path.lineTo(X(850), Y(252)); path.lineTo(X(800), Y(258)); path.close();
                    c.drawPath(path, paint);
                    c.restore();
                    float hy = 150 - 300 * (1 - easeOutBounce(clamp01(a / 0.8f)));
                    paint.setColor(Color.rgb(55, 71, 79));
                    rect.set(X(745), Y(hy + 30), X(855), Y(hy + 44)); c.drawRect(rect, paint);
                    rect.set(X(765), Y(hy - 30), X(835), Y(hy + 32)); c.drawRect(rect, paint);
                    break;
                }
                case ICECREAM: {
                    for (int i = 0; i < 7; i++) {
                        float sk = easeOutBack(clamp01((a - i * 0.07f) / 0.3f));
                        paint.setColor(COL[i % 6]);
                        float x = 760 + (i * 23) % 80, y = 240 + (i * 37) % 70;
                        c.save(); c.rotate(i * 40, X(x), Y(y));
                        rect.set(X(x - 10 * sk), Y(y - 4 * sk), X(x + 10 * sk), Y(y + 4 * sk));
                        c.drawRoundRect(rect, 4 * s, 4 * s, paint); c.restore();
                    }
                    float cy = 150 - 250 * (1 - easeOutBounce(clamp01(a / 0.7f)));
                    paint.setColor(Color.rgb(198, 40, 40));
                    c.drawCircle(X(800), Y(cy), 22 * s, paint);
                    break;
                }
                case TREE: {
                    for (int i = 0; i < 4; i++) {
                        float sk = easeOutBack(clamp01((a - i * 0.15f) / 0.35f));
                        float x = 740 + (i % 2) * 110 + (i / 2) * 10, y = 220 + (i / 2) * 70 + (i % 2) * 20;
                        paint.setColor(Color.rgb(229, 57, 53));
                        c.drawCircle(X(x), Y(y), 18 * sk * s, paint);
                    }
                    break;
                }
                case CAR: {
                    c.save(); c.translate(aliveDX * s, 0);
                    c.save(); c.scale(k, k, X(800), Y(330));
                    paint.setColor(Color.rgb(179, 229, 252));
                    rect.set(X(700), Y(290), X(790), Y(335)); c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                    rect.set(X(810), Y(290), X(900), Y(335)); c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                    paint.setColor(Color.rgb(255, 241, 118));
                    c.drawCircle(X(940), Y(360), 14 * s, paint);
                    c.restore();
                    for (int i = 0; i < 3; i++) {   // 排气小烟
                        float u = ((a * 1.5f) + i / 3f) % 1;
                        paint.setColor(Color.argb((int) (160 * (1 - u)), 200, 200, 200));
                        c.drawCircle(X(640 - 70 * u), Y(400 - 10 * u), (10 + 14 * u) * s, paint);
                    }
                    c.restore();
                    break;
                }
                case ROCKET: {
                    c.save(); c.translate(0, aliveDY * s);
                    paint.setColor(Color.rgb(129, 212, 250));
                    c.drawCircle(X(800), Y(320), 26 * s * k, paint);
                    float fl = 1 + 0.25f * (float) Math.sin(time * 30);
                    paint.setColor(Color.rgb(255, 152, 0));
                    path.reset(); path.moveTo(X(770), Y(462)); path.lineTo(X(830), Y(462)); path.lineTo(X(800), Y(462 + 90 * fl * k)); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(255, 235, 59));
                    path.reset(); path.moveTo(X(784), Y(462)); path.lineTo(X(816), Y(462)); path.lineTo(X(800), Y(462 + 50 * fl * k)); path.close();
                    c.drawPath(path, paint);
                    c.restore();
                    break;
                }
            }
        }

        private void drawHand(Canvas c) {
            float bob = (float) Math.sin(time * 5) * 6;
            float x = handX + 40, y = handY + 40 + bob;
            if (held >= 0) y = handY - 10 + bob;
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(-20);
            c.scale(s, s);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-28, 8, 32, 72); c.drawRoundRect(rect, 26, 26, paint);
            paint.setColor(Color.WHITE);
            rect.set(-32, 0, 28, 64); c.drawRoundRect(rect, 26, 26, paint);
            rect.set(-12, -46, 6, 20); c.drawRoundRect(rect, 9, 9, paint);   // 食指
            paint.setColor(Color.rgb(207, 216, 220));
            rect.set(-36, 52, 32, 74); c.drawRoundRect(rect, 10, 10, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            paint.setColor(Color.rgb(176, 190, 197));
            rect.set(-32, 0, 28, 64); c.drawRoundRect(rect, 26, 26, paint);
            rect.set(-12, -46, 6, 20); c.drawRoundRect(rect, 9, 9, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawOdd(Canvas c) {
            // 一张桌子
            paint.setColor(Color.rgb(255, 204, 128));
            rect.set(X(140), Y(560), X(1460), Y(620));
            c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            for (int i = 0; i < oddN; i++) {
                float e = easeOutBack(clamp01((setEnterT - i * 0.08f) / 0.45f));
                float x = oddX(i), y = 440 + (1 - e) * 500;
                float size = baby ? 2.2f : 1.9f;
                float hop = 0, sq = 0;
                if (answered) {
                    if (i == oddIdx) {   // 对了：跳起来、落地压扁
                        float u = clamp01(ansT / 0.7f);
                        hop = -150 * (float) Math.sin(u * Math.PI);
                        if (ansT > 0.7f) sq = squash(clamp01(1 - (ansT - 0.7f) / 0.5f));
                    } else hop = -20 * Math.abs((float) Math.sin(ansT * 8)) * clamp01(1 - ansT);
                } else hop = -6 * Math.abs((float) Math.sin(time * 3 + i));
                float wob = oddWob[i] > 0 ? (float) Math.sin(oddWob[i] * 24) * 12 * oddWob[i] : 0;
                paint.setColor(Color.argb(50, 0, 0, 0));
                rect.set(X(x - 80), Y(565), X(x + 80), Y(590));
                c.drawOval(rect, paint);
                if (!answered && i == sel) {
                    paint.setColor(Color.argb((int) (110 + 70 * Math.sin(time * 6)), 255, 241, 118));
                    c.drawCircle(X(x), Y(y), 120 * s * oddK[i], paint);
                }
                int col = COL[oddCol[i]];
                if (oddDim[i]) col = Color.rgb((Color.red(col) + 400) / 3, (Color.green(col) + 400) / 3, (Color.blue(col) + 400) / 3);
                shape(c, oddShape[i], x, y + hop, size * oddK[i], 1, 1, wob, col, darker(col), true, sq);
            }
            if (!answered && setEnterT > 0.4f) {   // 上面跳动的小箭头
                float bob = Math.abs((float) Math.sin(time * 5)) * 14;
                paint.setColor(Color.rgb(255, 112, 67));
                path.reset();
                path.moveTo(X(selX), Y(260 - bob)); path.lineTo(X(selX - 26), Y(226 - bob)); path.lineTo(X(selX + 26), Y(226 - bob)); path.close();
                c.drawPath(path, paint);
            }
        }

        /** 开始画面：几块积木在地上蹦蹦跳跳。 */
        private void drawTitleScene(Canvas c) {
            for (int i = 0; i < 6; i++) {
                float x = 200 + i * 240, ph = time * 2.4f + i * 0.9f;
                float jump = Math.abs((float) Math.sin(ph));
                float y = 760 - 120 * jump;
                float sq = jump < 0.15f ? (0.15f - jump) * 1.2f : 0;
                int k = i % nShape;
                paint.setColor(Color.argb(40, 0, 0, 0));
                rect.set(X(x - 60 + 20 * jump), Y(815), X(x + 60 - 20 * jump), Y(835));
                c.drawOval(rect, paint);
                shape(c, k, x, y, 1.1f, 1, 1, 0, COL[i % nCol], darker(COL[i % nCol]), true, sq);
            }
        }

        // ------------------------------------------------------------ HUD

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
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f;
            String a = "★ " + Math.round(shownStars);
            float wa = Math.max(pw("★ 8888", size), pw(a, size));
            pill(c, left + wa / 2, cy, a, size, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(starPulse * Math.PI), wa);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, cy + size * 2.1f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
            if (state == PLAY || state == PAUSE) {   // 右上角：这一轮的进度圆点
                int n = mode == ODD ? setCount : setCount;
                int done = mode == ODD ? qi + (answered ? 1 : 0) : setNo + (setDone ? 1 : 0);
                float r = h * 0.016f, gap = r * 3.2f, right = w * 0.97f;
                float x0 = right - gap * (n - 1) - r;
                paint.setColor(Color.argb(90, 0, 0, 0));
                rect.set(x0 - r * 2, cy - r * 2, right + r, cy + r * 2);
                c.drawRoundRect(rect, r * 2, r * 2, paint);
                for (int i = 0; i < n; i++) {
                    boolean on = i < done;
                    float k = on && i == done - 1 ? 1 + 0.35f * (float) Math.sin(progPulse * Math.PI) : 1;
                    paint.setColor(on ? Color.rgb(255, 213, 79) : Color.argb(120, 255, 255, 255));
                    c.drawCircle(x0 + i * gap, cy, r * k, paint);
                }
            }
        }

        // ------------------------------------------------------------ 卡片

        private void label(Canvas c, String str, float x, float y, float size, int color) {
            text.setTextSize(size * s);
            text.setColor(color);
            c.drawText(str, X(x), Y(y), text);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = state == TITLE ? 1300 : 860, ch = state == TITLE ? 620 : 560;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(800), Y(450));
            paint.setColor(Color.argb(242, 38, 50, 72));
            rect.set(X(800 - cw / 2), Y(450 - ch / 2), X(800 + cw / 2), Y(450 + ch / 2));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            float top = 450 - ch / 2;
            if (state == TITLE) drawTitleCard(c, top);
            else if (state == PAUSE) {
                label(c, "暂停", 800, top + 130, 80, Color.rgb(255, 213, 79));
                label(c, "OK 继续", 800, top + 240, 46, Color.WHITE);
                label(c, "◀ 换玩法　　返回 退出", 800, top + 320, 36, Color.argb(220, 255, 255, 255));
            } else drawResultCard(c, top);
            label(c, "▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), 800, top + ch - 36, 28, Color.argb(190, 255, 255, 255));
            c.restore();
        }

        private void drawTitleCard(Canvas c, float top) {
            label(c, "形状颜色", 800, top + 95, 64, Color.rgb(178, 255, 89));
            for (int m = 0; m < 4; m++) {
                float x = 800 + (m - 1.5f) * 300, y = top + 280;
                boolean on = m == modeSel;
                float k = on ? 1.12f + 0.02f * (float) Math.sin(time * 5) : 0.95f;
                c.save();
                c.scale(k, k, X(x), Y(y));
                if (on) {
                    paint.setColor(Color.argb((int) (170 + 60 * Math.sin(time * 6)), 255, 213, 79));
                    rect.set(X(x - 128), Y(y - 128), X(x + 128), Y(y + 128));
                    c.drawRoundRect(rect, 36 * s, 36 * s, paint);
                }
                paint.setColor(Color.rgb(255, 248, 231));
                rect.set(X(x - 118), Y(y - 118), X(x + 118), Y(y + 118));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                float j = on ? Math.abs((float) Math.sin(time * 4)) * 14 : 0;
                if (m == SORTER) {
                    paint.setColor(Color.rgb(100, 181, 246));
                    rect.set(X(x - 90), Y(y + 10), X(x + 90), Y(y + 90)); c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                    shape(c, CIRCLE, x - 45, y + 48, 0.45f, 1, 1, 0, Color.rgb(13, 71, 161), Color.rgb(13, 71, 161), false, 0);
                    shape(c, TRIANGLE, x + 45, y + 48, 0.45f, 1, 1, 0, Color.rgb(13, 71, 161), Color.rgb(13, 71, 161), false, 0);
                    shape(c, CIRCLE, x - 45, y - 50 - j, 0.55f, 1, 1, 0, COL[0], COL_D[0], true, 0);
                } else if (m == COLORS) {
                    shape(c, CIRCLE, x - 30, y - 40 - j, 0.45f, 1, 1, 0, COL[2], COL_D[2], false, 0);
                    shape(c, CIRCLE, x + 30, y - 30, 0.45f, 1, 1, 0, COL[2], COL_D[2], false, 0);
                    paint.setColor(COL[2]);
                    path.reset();
                    path.moveTo(X(x - 85), Y(y)); path.lineTo(X(x + 85), Y(y)); path.lineTo(X(x + 65), Y(y + 90)); path.lineTo(X(x - 65), Y(y + 90)); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(COL_D[2]);
                    rect.set(X(x - 92), Y(y - 10), X(x + 92), Y(y + 8)); c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                } else if (m == ODD) {
                    shape(c, CIRCLE, x - 60, y, 0.5f, 1, 1, 0, COL[3], COL_D[3], false, 0);
                    shape(c, CIRCLE, x, y, 0.5f, 1, 1, 0, COL[3], COL_D[3], false, 0);
                    shape(c, TRIANGLE, x + 60, y - j, 0.5f, 1, 1, 0, COL[3], COL_D[3], false, 0);
                    text.setTextSize(60 * s); text.setColor(Color.rgb(255, 112, 67));
                    c.drawText("?", X(x + 60), Y(y - 50 - j), text);
                } else {
                    shape(c, SQUARE, x, y + 40, 0.95f, 1, 1, 0, 0xFFFFD54F, darker(0xFFFFD54F), false, 0);
                    shape(c, TRIANGLE, x, y - 48 - j, 0.95f, 1.3f, 0.8f, 0, 0xFFEF5350, darker(0xFFEF5350), false, 0);
                }
                c.restore();
                for (int i = 0; i < 3; i++) {
                    text.setTextSize(44 * s);
                    text.setColor(i < best[m] ? Color.rgb(255, 213, 79) : Color.argb(80, 255, 255, 255));
                    c.drawText("★", X(x - 46 + i * 46), Y(y + 180), text);
                }
            }
            String[] names = {"形状盒子", "颜色篮子", "找不同", "拼拼图"};
            label(c, names[modeSel], 800, top + 515, 40, Color.WHITE);
            label(c, "◀ ▶　OK", 800, top + 560, 28, Color.argb(200, 178, 255, 89));
        }

        private void drawResultCard(Canvas c, float top) {
            String[] words = {"加油！", "很好！", "真棒！"};
            label(c, words[resultStars - 1], 800, top + 110, 84, Color.rgb(178, 255, 89));
            for (int i = 0; i < 3; i++) {
                float st = clamp01((resT - 0.45f - i * 0.25f) / 0.35f);
                float k = i < resultStars ? easeOutBack(st) : 1;
                float x = 680 + i * 120, y = top + 250 - (i == 1 ? 24 : 0);
                text.setTextSize(110 * s);
                text.setColor(Color.argb(70, 255, 255, 255));
                c.drawText("★", X(x), Y(y + 38), text);
                if (i < resultStars && k > 0.01f) {
                    c.save();
                    c.scale(k, k, X(x), Y(y));
                    text.setColor(Color.rgb(255, 213, 79));
                    c.drawText("★", X(x), Y(y + 38), text);
                    c.restore();
                }
            }
            if (resT > 1.3f) {   // 贴纸：一个带笑脸的形状
                float sk = easeOutBounce(clamp01((resT - 1.3f) / 0.6f));
                c.save();
                c.rotate(-8 + (float) Math.sin(time * 2) * 3, X(800), Y(top + 390));
                c.scale(sk, sk, X(800), Y(top + 390));
                paint.setColor(Color.WHITE);
                rect.set(X(800 - 82), Y(top + 390 - 82), X(800 + 82), Y(top + 390 + 82));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                shape(c, stickerShape, 800, top + 390, 1.15f, 1, 1, 0, COL[stickerCol], darker(COL[stickerCol]), true, 0);
                c.restore();
                if (newBest) label(c, "新纪录！", 1020, top + 400, 36, Color.rgb(255, 213, 79));
            }
            label(c, "OK", 800, top + 500, 40, Color.WHITE);
        }
    }
}
