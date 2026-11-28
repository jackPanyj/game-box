package com.jack.tvsudoku;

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
import java.util.Random;

/**
 * 数独：4×4（水果 / 小动物图案）、6×6、9×9，每道题都只有唯一解。
 * 方向键移动选框（往右走出棋盘就到右边的「提示」「铅笔」按钮），OK 打开选数小面板，也可以直接按数字键，0 擦掉。
 * 铅笔模式下填的是小小的备选记号。同一行、列、宫里重复的数字会标红。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：只玩 4×4 图案，提示更多，填错了马上轻轻地提醒，没有铅笔，最快时间单独记。
 */
public class SudokuActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CELEBRATE = 3, WIN = 4;

        // 题型：边长、留几个提示（宝宝模式的 4×4 另外多留）、名字
        private static final int[] P_N = {4, 4, 6, 6, 9, 9, 9};
        private static final int[] P_GIVENS = {9, 7, 20, 16, 38, 31, 26};
        private static final int[] P_GIVENS_BABY = {11, 10};
        private static final String[] P_TOP = {"4×4", "4×4", "6×6", "6×6", "9×9", "9×9", "9×9"};
        private static final String[] P_SUB = {"🍎", "🐶", "简单", "普通", "简单", "普通", "挑战"};
        private static final String[] P_NAME = {"4×4 水果", "4×4 小动物", "6×6 简单", "6×6 普通", "9×9 简单", "9×9 普通", "9×9 挑战"};
        private static final String[][] SYMS = {{"🍎", "🍌", "🍇", "🍓"}, {"🐶", "🐱", "🐰", "🐸"}};
        private static final int[] DR = {-1, 0, 1, 0}, DC = {0, 1, 0, -1};

        // 棋盘位置（虚拟画布 1600×900）
        private static final float GX = 150, GY = 118, GS = 734;
        private static final float SX = 990, SW = 470;

        static final class Bit { float x, y, vx, vy, rot, vr, life, max, size; int color; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final boolean baby = KidCare.baby();
        private final String modeKey = baby ? "_baby" : "";
        private final SharedPreferences prefs;
        private final Random random = new Random();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF(), rect2 = new RectF();
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        private int state = TITLE, preset, menuSel;
        // 当前这道题
        private SudokuGen gen;
        private int n, cur, side = -1, hints, lastStars;
        private int[] sol, val, pen, puzzle;
        private boolean[] given, hinted, conflict;
        private float[] popT, wrongT, confA;
        private float[] flashRow, flashCol, flashBox;
        private float playTime, finalTime;
        private boolean pencil;
        // 选数小面板
        private boolean picking;
        private int pSel;
        private float pickT, psx, psy, psw, psh;
        // 缓动：选框位置、卡片、庆祝
        private float kx = -1, ky, kw, kh, wiggle = 9, cardT, celebT, winT, time, chipX = -1, menuX = -1;
        private long lastMoveAt;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("sudoku", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            preset = prefs.getInt("preset" + modeKey, 0);
            if (preset < 0 || preset >= presetCount()) preset = 0;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，计时变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            newPuzzle();
        }

        private int presetCount() { return baby ? 2 : P_N.length; }

        // ------------------------------------------------------------ 出题和规则

        private void newPuzzle() {
            n = P_N[preset];
            gen = new SudokuGen(n);
            int givens = baby ? P_GIVENS_BABY[preset] : P_GIVENS[preset];
            int[][] r = gen.generate(givens, random);
            puzzle = r[0]; sol = r[1];
            resetBoard();
        }

        private void resetBoard() {
            int cells = n * n;
            val = puzzle.clone();
            pen = new int[cells];
            given = new boolean[cells]; hinted = new boolean[cells]; conflict = new boolean[cells];
            popT = new float[cells]; wrongT = new float[cells]; confA = new float[cells];
            flashRow = new float[n]; flashCol = new float[n]; flashBox = new float[n];
            for (int i = 0; i < cells; i++) { given[i] = puzzle[i] != 0; popT[i] = 9; wrongT[i] = 9; }
            for (int i = 0; i < n; i++) { flashRow[i] = 9; flashCol[i] = 9; flashBox[i] = 9; }
            cur = (n / 2) * n + n / 2; side = -1;
            hints = 0; playTime = 0; picking = false; pickT = 0; pencil = false;
            kx = -1; chipX = -1;
            bits.clear(); pops.clear();
        }

        private boolean editable(int i) { return !given[i] && !hinted[i]; }

        private boolean isSym() { return n == 4 && preset < 2; }

        private String label(int v) { return isSym() ? SYMS[preset][v - 1] : String.valueOf(v); }

        private void recomputeConflicts() {
            int cells = n * n;
            for (int i = 0; i < cells; i++) {
                boolean c = false;
                if (val[i] != 0) for (int j = 0; j < cells && !c; j++) if (val[j] == val[i] && gen.peers(i, j)) c = true;
                conflict[i] = c;
            }
        }

        private void setValue(int i, int v) {
            if (!editable(i)) { sound(Sfx.BUMP); wiggle = 0; return; }
            if (val[i] == v) return;
            val[i] = v;
            pen[i] = 0;
            int bit = 1 << (v - 1);
            for (int j = 0; j < n * n; j++) if (gen.peers(i, j)) pen[j] &= ~bit;   // 同行同列同宫的铅笔记号自动擦掉
            popT[i] = 0;
            recomputeConflicts();
            boolean wrong = v != sol[i];
            if (baby && wrong) {   // 宝宝模式：马上轻轻提醒
                wrongT[i] = 0;
                pop(cellCx(i), cellCy(i) - cellSize() * 0.5f, "再想想 🤔", Color.rgb(255, 204, 128), 40);
                sound(Sfx.OOPS);
            } else if (conflict[i]) {
                sound(Sfx.BUMP);
            } else sound(Sfx.PLACE);
            if (checkUnits(i)) sound(Sfx.UNIT);
            if (solvedNow()) celebrate();
        }

        private void erase(int i) {
            if (!editable(i)) { sound(Sfx.BUMP); wiggle = 0; return; }
            if (val[i] == 0 && pen[i] == 0) { sound(Sfx.BUMP); return; }
            val[i] = 0; pen[i] = 0; popT[i] = 0;
            recomputeConflicts();
            sound(Sfx.ERASE);
        }

        private void togglePencil(int i, int v) {
            if (!editable(i)) { sound(Sfx.BUMP); wiggle = 0; return; }
            if (val[i] != 0) { val[i] = 0; recomputeConflicts(); }
            pen[i] ^= 1 << (v - 1);
            popT[i] = 0.12f;
            sound(Sfx.PENCIL);
        }

        /** 填完一整行 / 列 / 宫（而且都对）时闪一下。 */
        private boolean checkUnits(int i) {
            int r = i / n, c = i % n, b = gen.box(r, c);
            boolean any = false;
            boolean okR = true, okC = true, okB = true;
            for (int j = 0; j < n * n; j++) {
                boolean good = val[j] == sol[j];
                int rj = j / n, cj = j % n;
                if (rj == r && !good) okR = false;
                if (cj == c && !good) okC = false;
                if (gen.box(rj, cj) == b && !good) okB = false;
            }
            if (okR) { flashRow[r] = 0; any = true; }
            if (okC) { flashCol[c] = 0; any = true; }
            if (okB) { flashBox[b] = 0; any = true; }
            return any;
        }

        private boolean solvedNow() {
            for (int i = 0; i < n * n; i++) if (val[i] != sol[i]) return false;
            return true;
        }

        private void hint() {
            int target = editable(cur) && val[cur] != sol[cur] ? cur : -1;
            if (target < 0) {   // 选框所在格不用提示：随便挑一个空格或填错的格
                int cnt = 0;
                for (int i = 0; i < n * n; i++) if (editable(i) && val[i] != sol[i]) cnt++;
                if (cnt == 0) { sound(Sfx.BUMP); return; }
                int pick = random.nextInt(cnt);
                for (int i = 0; i < n * n; i++) if (editable(i) && val[i] != sol[i] && pick-- == 0) { target = i; break; }
            }
            hints++;
            val[target] = sol[target];
            pen[target] = 0;
            hinted[target] = true;
            popT[target] = 0;
            int bit = 1 << (sol[target] - 1);
            for (int j = 0; j < n * n; j++) if (gen.peers(target, j)) pen[j] &= ~bit;
            recomputeConflicts();
            sparks(cellCx(target), cellCy(target), 14, Color.rgb(255, 235, 59));
            pop(cellCx(target), cellCy(target) - cellSize() * 0.5f, "💡", Color.WHITE, 48);
            sound(Sfx.HINT);
            if (checkUnits(target)) sound(Sfx.UNIT);
            if (solvedNow()) celebrate();
        }

        private int starsFor(int h) { return baby ? (h <= 2 ? 3 : h <= 4 ? 2 : 1) : (h == 0 ? 3 : h <= 2 ? 2 : 1); }

        private void celebrate() {
            state = CELEBRATE;
            celebT = 0;
            picking = false;
            finalTime = playTime;
            lastStars = starsFor(hints);
            String k = preset + modeKey;
            int bestT = prefs.getInt("time" + k, 0);
            SharedPreferences.Editor e = prefs.edit();
            newRecord = bestT > 0 && (int) finalTime < bestT;
            if (bestT == 0 || (int) finalTime < bestT) e.putInt("time" + k, Math.max(1, (int) finalTime));
            if (lastStars > prefs.getInt("stars" + k, 0)) e.putInt("stars" + k, lastStars);
            e.apply();
            for (int i = 0; i < 70; i++) {
                Bit b = bit();
                b.x = GX + random.nextFloat() * GS; b.y = GY - 20 - random.nextFloat() * 80;
                b.vx = (random.nextFloat() - 0.5f) * 300; b.vy = -random.nextFloat() * 300;
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 720;
                b.max = b.life = 1.8f + random.nextFloat() * 0.8f; b.size = 10 + random.nextFloat() * 8;
                b.color = CONFETTI[i % CONFETTI.length];
                bits.add(b);
            }
            if (music != null) music.pause();
            sound(Sfx.WIN);
        }

        private static final int[] CONFETTI = {Color.rgb(255, 213, 79), Color.rgb(129, 212, 250), Color.rgb(244, 143, 177),
                Color.rgb(165, 214, 167), Color.rgb(206, 147, 216), Color.rgb(255, 171, 145)};

        private void startGame(boolean fresh) {
            if (fresh) newPuzzle(); else resetBoard();
            state = PLAY;
            prefs.edit().putInt("preset" + modeKey, preset).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; menuSel = 0; menuX = -1; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                if (picking) { closePicker(); return false; }
                state = PAUSE; cardT = 0; menuSel = 0; menuX = -1;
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

        private static int digit(int k) {
            if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) return k - KeyEvent.KEYCODE_0;
            if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) return k - KeyEvent.KEYCODE_NUMPAD_0;
            if (k == KeyEvent.KEYCODE_DEL || k == KeyEvent.KEYCODE_FORWARD_DEL) return 0;
            return -1;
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

        boolean keyDown(int k, int repeat) {
            int d = dirOf(k);
            if (state == PLAY) {
                if (isOk(k)) { if (repeat == 0) okPlay(); return true; }
                int dg = digit(k);
                if (dg >= 0) {
                    if (repeat > 0) return true;
                    if (side >= 0) { side = -1; }
                    if (dg == 0) { erase(cur); if (picking) closePicker(); }
                    else if (dg <= n) {
                        if (pencil && !baby) togglePencil(cur, dg);
                        else { setValue(cur, dg); if (picking) closePicker(); }
                    } else sound(Sfx.BUMP);
                    return true;
                }
                if (d < 0) return false;
                // 按住方向键可以连续走，但不要快过选框的滑动
                long now = android.os.SystemClock.uptimeMillis();
                if (repeat > 0 && now - lastMoveAt < 130) return true;
                lastMoveAt = now;
                if (picking) pickMove(d); else moveCursor(d);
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
                    int np = preset + dx;
                    if (np < 0 || np >= presetCount()) sound(Sfx.BUMP);
                    else { preset = np; newPuzzle(); sound(Sfx.CLICK); }   // 背后的棋盘跟着换成预览
                } else if (state == PAUSE) {
                    menuSel = (menuSel + dx + 4) % 4; sound(Sfx.CLICK);
                }
                return true;
            }
            return false;
        }

        private void okCard() {
            switch (state) {
                case TITLE: startGame(true); break;
                case PAUSE:
                    if (menuSel == 0) { state = PLAY; lastFrame = 0; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }
                    else if (menuSel == 1) startGame(false);
                    else if (menuSel == 2) startGame(true);
                    else { state = TITLE; cardT = 0; chipX = -1; sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (cardT > 0.3f) startGame(true);
                    break;
            }
        }

        private void moveCursor(int d) {
            if (side >= 0) {
                int sc = sideCount();
                if (d == 3) { side = -1; sound(Sfx.MOVE); }
                else if (d == 0 && side > 0) { side--; sound(Sfx.MOVE); }
                else if (d == 2 && side < sc - 1) { side++; sound(Sfx.MOVE); }
                else sound(Sfx.BUMP);
                return;
            }
            int r = cur / n, c = cur % n;
            int nr = r + DR[d], nc = c + DC[d];
            if (nc >= n) { side = 0; sound(Sfx.MOVE); return; }   // 往右走出棋盘：到按钮上
            if (nr < 0 || nr >= n || nc < 0) { sound(Sfx.BUMP); return; }
            cur = nr * n + nc;
            sound(Sfx.MOVE);
        }

        private int sideCount() { return baby ? 1 : 2; }

        private void okPlay() {
            if (picking) { pickChoose(); return; }
            if (side == 0) { hint(); return; }
            if (side == 1) { pencil = !pencil; sound(Sfx.CLICK); return; }
            if (!editable(cur)) { sound(Sfx.BUMP); wiggle = 0; return; }
            picking = true;
            pSel = val[cur] > 0 ? val[cur] - 1 : (n == 9 ? 4 : 0);
            psx = -1;
            sound(Sfx.OPEN);
        }

        private void closePicker() { picking = false; sound(Sfx.CLOSE); }

        // 选数面板：数字按 pc 列排，最下面一行是「铅笔」「擦掉」（宝宝模式只有「擦掉」）
        private int pc() { return n == 4 ? 2 : 3; }
        private int pr() { return n / pc(); }
        private int penItem() { return baby ? -1 : n; }
        private int eraseItem() { return baby ? n : n + 1; }

        private void pickMove(int d) {
            int pc = pc(), pr = pr();
            if (pSel < n) {
                int r = pSel / pc, c = pSel % pc;
                if (d == 0 && r > 0) pSel -= pc;
                else if (d == 2) {
                    if (r < pr - 1) pSel += pc;
                    else pSel = baby ? eraseItem() : c < (pc + 1) / 2 ? penItem() : eraseItem();
                } else if (d == 1 && c < pc - 1) pSel++;
                else if (d == 3 && c > 0) pSel--;
                else { sound(Sfx.BUMP); return; }
            } else {
                if (d == 0) pSel = (pr - 1) * pc + (pSel == penItem() ? 0 : pc - 1);
                else if (d == 1 && pSel == penItem()) pSel = eraseItem();
                else if (d == 3 && pSel == eraseItem() && !baby) pSel = penItem();
                else { sound(Sfx.BUMP); return; }
            }
            sound(Sfx.MOVE);
        }

        private void pickChoose() {
            if (pSel < n) {
                if (pencil && !baby) togglePencil(cur, pSel + 1);
                else { picking = false; setValue(cur, pSel + 1); }
            } else if (pSel == penItem()) { pencil = !pencil; sound(Sfx.CLICK); }
            else { picking = false; erase(cur); }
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
            wiggle += dt;
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 500 * dt; b.vx *= 1 - dt * 0.8f; b.rot += b.vr * dt;
                if (b.life <= 0) { bits.remove(i); bitPool.add(b); }
            }
            int cells = n * n;
            for (int i = 0; i < cells; i++) {
                popT[i] += dt; wrongT[i] += dt;
                float target = conflict[i] || (baby && val[i] != 0 && val[i] != sol[i]) ? 1 : 0;
                confA[i] += (target - confA[i]) * Math.min(1, dt * 10);
            }
            for (int i = 0; i < n; i++) { flashRow[i] += dt; flashCol[i] += dt; flashBox[i] += dt; }
            pickT = picking ? Math.min(1, pickT + dt / 0.26f) : Math.max(0, pickT - dt / 0.16f);
            if (state == PLAY) playTime += dt;
            winT += dt;
            if (state == CELEBRATE) {
                celebT += dt;
                if (celebT > 2.0f) { state = WIN; cardT = 0; winT = 0; }
            }
            // 选框缓动滑到目标位置
            float tx, ty, tw, th;
            if (side >= 0) { tx = SX; ty = sideY(side); tw = SW; th = 104; }
            else { float cs = cellSize(); tx = GX + (cur % n) * cs; ty = GY + (cur / n) * cs; tw = cs; th = cs; }
            if (kx < 0) { kx = tx; ky = ty; kw = tw; kh = th; }
            float f = Math.min(1, dt * 16);
            kx += (tx - kx) * f; ky += (ty - ky) * f; kw += (tw - kw) * f; kh += (th - kh) * f;
        }

        private Bit bit() { return bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1); }

        private void sparks(float x, float y, int cnt, int color) {
            for (int i = 0; i < cnt && bits.size() < 220; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 260;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 120;
                b.rot = 0; b.vr = 300; b.size = 8 + random.nextFloat() * 5;
                b.max = b.life = 0.5f + random.nextFloat() * 0.3f; b.color = color;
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
        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private float cellSize() { return GS / n; }
        private float cellCx(int i) { return GX + (i % n + 0.5f) * cellSize(); }
        private float cellCy(int i) { return GY + (i / n + 0.5f) * cellSize(); }
        private float sideY(int i) { return 330 + i * 130; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(38, 50, 92), Color.rgb(62, 72, 128), Color.rgb(96, 88, 150)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景里慢慢飘的小圆点
            for (int i = 0; i < 14; i++) {
                float px = (i * 233 + time * (8 + i % 4 * 3)) % 1700 - 50, py = 80 + (i * 137) % 760;
                paint.setColor(Color.argb(22, 255, 255, 255));
                c.drawCircle(X(px), Y(py + (float) Math.sin(time * 0.6f + i) * 14), (18 + i % 5 * 8) * s, paint);
            }

            drawBoard(c);
            drawSide(c);
            if (pickT > 0 && state == PLAY) drawPicker(c);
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
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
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
            drawHud(c);
            if (state == TITLE || state == PAUSE || state == WIN) drawCard(c, w, h);
        }

        private void drawBoard(Canvas c) {
            float cs = cellSize();
            // 阴影 + 底板
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(GX - 14), Y(GY - 6), X(GX + GS + 14), Y(GY + GS + 22));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            paint.setColor(Color.rgb(255, 250, 240));
            rect.set(X(GX - 14), Y(GY - 14), X(GX + GS + 14), Y(GY + GS + 14));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            boolean showCursor = state == PLAY && side < 0;
            int cr = cur / n, cc = cur % n, cb = gen.box(cr, cc), cv = val[cur];
            for (int i = 0; i < n * n; i++) {
                int r = i / n, col = i % n, b = gen.box(r, col);
                float l = GX + col * cs, t = GY + r * cs;
                int base = ((b + (n == 6 ? b / 2 : 0)) % 2 == 0) ? Color.rgb(255, 250, 240) : Color.rgb(240, 244, 255);
                paint.setColor(base);
                c.drawRect(X(l), Y(t), X(l + cs), Y(t + cs), paint);
                if (showCursor && (r == cr || col == cc || b == cb)) {
                    paint.setColor(Color.argb(60, 255, 213, 79));
                    c.drawRect(X(l), Y(t), X(l + cs), Y(t + cs), paint);
                }
                if (showCursor && cv != 0 && val[i] == cv && i != cur) {
                    paint.setColor(Color.argb(70, 100, 181, 246));
                    c.drawRect(X(l), Y(t), X(l + cs), Y(t + cs), paint);
                }
                // 整行 / 列 / 宫填对了：闪一下
                float fl = Math.min(flashRow[r], Math.min(flashCol[col], flashBox[b]));
                if (fl < 0.7f) {
                    float delay = (n == 9 ? 0.02f : 0.04f) * (flashRow[r] == fl ? col : flashCol[col] == fl ? r : (r % gen.br) * gen.bc + col % gen.bc);
                    float ft = clamp01((fl - delay) / 0.5f);
                    if (ft > 0 && ft < 1) {
                        paint.setColor(Color.argb((int) (150 * (1 - easeOutCubic(ft))), 129, 199, 132));
                        c.drawRect(X(l), Y(t), X(l + cs), Y(t + cs), paint);
                    }
                }
                if (confA[i] > 0.02f) {
                    boolean soft = baby;
                    paint.setColor(soft ? Color.argb((int) (120 * confA[i]), 255, 183, 77) : Color.argb((int) (110 * confA[i]), 239, 83, 80));
                    c.drawRect(X(l), Y(t), X(l + cs), Y(t + cs), paint);
                }
                drawCellContent(c, i, l, t, cs);
            }
            // 格线：细线分格，粗线分宫
            paint.setColor(Color.rgb(176, 168, 190));
            for (int k = 1; k < n; k++) {
                c.drawRect(X(GX + k * cs) - 1, Y(GY), X(GX + k * cs) + 1, Y(GY + GS), paint);
                c.drawRect(X(GX), Y(GY + k * cs) - 1, X(GX + GS), Y(GY + k * cs) + 1, paint);
            }
            paint.setColor(Color.rgb(84, 74, 120));
            float tk = 3.2f * s;
            for (int k = 0; k <= n; k += gen.bc) c.drawRect(X(GX + k * cs) - tk, Y(GY) - tk, X(GX + k * cs) + tk, Y(GY + GS) + tk, paint);
            for (int k = 0; k <= n; k += gen.br) c.drawRect(X(GX) - tk, Y(GY + k * cs) - tk, X(GX + GS) + tk, Y(GY + k * cs) + tk, paint);
            if (state == PLAY || state == PAUSE) drawCursor(c);
        }

        private void drawCellContent(Canvas c, int i, float l, float t, float cs) {
            float cx = l + cs / 2, cy = t + cs / 2;
            float k = 1;
            if (state == CELEBRATE) {   // 庆祝：一波一波地跳起来
                float d = celebT - ((i / n) + (i % n)) * 0.06f;
                if (d > 0 && d < 0.5f) k = 1 + (float) Math.sin(d / 0.5f * Math.PI) * 0.35f;
            }
            float dx = 0;
            if (wrongT[i] < 0.5f) dx = (float) Math.sin(wrongT[i] * 40) * (1 - wrongT[i] / 0.5f) * cs * 0.07f;
            if (val[i] != 0) {
                if (!given[i] && popT[i] < 0.4f) k *= easeOutBack(clamp01(popT[i] / 0.28f));
                c.save();
                c.scale(k, k, X(cx + dx), Y(cy));
                if (isSym()) {
                    emoji.setTextSize(cs * 0.6f * s);
                    c.drawText(SYMS[preset][val[i] - 1], X(cx + dx), Y(cy + cs * 0.21f), emoji);
                    if (given[i]) {   // 题目给的图案：下面一道小横线，和自己填的区分开
                        paint.setColor(Color.argb(90, 84, 74, 120));
                        rect.set(X(cx - cs * 0.18f), Y(t + cs * 0.86f), X(cx + cs * 0.18f), Y(t + cs * 0.9f));
                        c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                    }
                } else {
                    text.setTextSize(cs * 0.6f * s);
                    int col = given[i] ? Color.rgb(55, 48, 84) : hinted[i] ? Color.rgb(46, 125, 50)
                            : conflict[i] ? Color.rgb(211, 47, 47) : Color.rgb(30, 110, 220);
                    text.setColor(col);
                    c.drawText(String.valueOf(val[i]), X(cx + dx), Y(cy + cs * 0.21f), text);
                }
                c.restore();
            } else if (pen[i] != 0) {
                int pcn = n == 4 ? 2 : 3, prn = n / pcn;
                float sw = cs * 0.84f / pcn, sh = cs * 0.84f / prn;
                float pk = popT[i] < 0.4f ? easeOutBack(clamp01(popT[i] / 0.25f)) : 1;
                for (int v = 1; v <= n; v++) {
                    if ((pen[i] & (1 << (v - 1))) == 0) continue;
                    float px = l + cs * 0.08f + ((v - 1) % pcn + 0.5f) * sw, py = t + cs * 0.08f + ((v - 1) / pcn + 0.5f) * sh;
                    c.save();
                    c.scale(pk, pk, X(cx), Y(cy));
                    if (isSym()) {
                        emoji.setTextSize(Math.min(sw, sh) * 0.62f * s);
                        c.drawText(SYMS[preset][v - 1], X(px), Y(py + Math.min(sw, sh) * 0.22f), emoji);
                    } else {
                        text.setTextSize(Math.min(sw, sh) * 0.7f * s);
                        text.setColor(Color.rgb(120, 112, 150));
                        c.drawText(String.valueOf(v), X(px), Y(py + Math.min(sw, sh) * 0.25f), text);
                    }
                    c.restore();
                }
            }
        }

        private void drawCursor(Canvas c) {
            float wx = wiggle < 0.4f ? (float) Math.sin(wiggle * 45) * (1 - wiggle / 0.4f) * 8 : 0;   // 不能改的格子：选框左右摇一下
            float pulse = 0.5f + 0.5f * (float) Math.sin(time * 5);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7 * s);
            paint.setColor(Color.argb((int) (170 + 85 * pulse), 255, 145, 0));
            rect.set(X(kx + wx + 3), Y(ky + 3), X(kx + wx + kw - 3), Y(ky + kh - 3));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawSide(Canvas c) {
            // 4×4 图案：显示数字键对应哪个图案
            if (isSym()) {
                text.setTextSize(30 * s);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText("数字键也能填", X(SX + SW / 2), Y(170), text);
                for (int v = 1; v <= 4; v++) {
                    float x = SX + (v - 0.5f) * SW / 4;
                    paint.setColor(Color.argb(40, 255, 255, 255));
                    rect.set(X(x - 50), Y(196), X(x + 50), Y(276));
                    c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                    text.setTextSize(26 * s);
                    text.setColor(Color.rgb(255, 213, 79));
                    c.drawText(String.valueOf(v), X(x - 28), Y(246), text);
                    emoji.setTextSize(44 * s);
                    c.drawText(SYMS[preset][v - 1], X(x + 12), Y(252), emoji);
                }
            } else {
                text.setTextSize(32 * s);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText("同一行、列、宫", X(SX + SW / 2), Y(196), text);
                c.drawText("1～" + n + " 都只出现一次", X(SX + SW / 2), Y(244), text);
            }
            int sc = sideCount();
            for (int i = 0; i < sc; i++) {
                float y = sideY(i);
                boolean on = i == 1 && pencil;
                paint.setColor(on ? Color.rgb(255, 213, 79) : Color.argb(55, 255, 255, 255));
                rect.set(X(SX), Y(y), X(SX + SW), Y(y + 104));
                c.drawRoundRect(rect, 52 * s, 52 * s, paint);
                text.setTextSize(40 * s);
                text.setColor(on ? Color.rgb(50, 40, 80) : Color.WHITE);
                String label = i == 0 ? "💡 提示一下" : pencil ? "✏️ 铅笔：开" : "✏️ 铅笔：关";
                c.drawText(label, X(SX + SW / 2), Y(y + 66), text);
            }
            text.setTextSize(26 * s);
            text.setColor(Color.argb(170, 255, 255, 255));
            float y0 = sideY(sc - 1) + 170;
            c.drawText("方向键 移动　OK 选" + (isSym() ? "图案" : "数字"), X(SX + SW / 2), Y(y0), text);
            c.drawText("数字键 直接填　0 擦掉", X(SX + SW / 2), Y(y0 + 42), text);
            if (!baby) c.drawText("往右走到按钮上，OK 按下去", X(SX + SW / 2), Y(y0 + 84), text);
        }

        private void pickerRect(float[] out) {
            int pc = pc(), pr = pr();
            float P = n == 9 ? 104 : 120, pad = 18, bh = 84;
            float pw = pc * P + pad * 2, ph = pr * P + bh + pad * 3;
            float cs = cellSize();
            float cxr = GX + (cur % n + 1) * cs + 16;
            float px = cxr + pw < 1590 ? cxr : GX + (cur % n) * cs - 16 - pw;
            float py = cellCy(cur) - ph / 2;
            py = Math.max(84, Math.min(H - 12 - ph, py));
            out[0] = px; out[1] = py; out[2] = pw; out[3] = ph; out[4] = P; out[5] = pad; out[6] = bh;
        }

        private final float[] pr = new float[7];

        private void itemRect(int i, float[] g, RectF r) {
            int pc = pc(), prr = pr();
            float px = g[0], py = g[1], P = g[4], pad = g[5], bh = g[6];
            if (i < n) {
                float l = px + pad + (i % pc) * P, t = py + pad + (i / pc) * P;
                r.set(l + 5, t + 5, l + P - 5, t + P - 5);
            } else {
                float t = py + pad * 2 + prr * P, full = pc * P;
                if (baby) r.set(px + pad + 5, t, px + pad + full - 5, t + bh);
                else if (i == penItem()) r.set(px + pad + 5, t, px + pad + full / 2 - 5, t + bh);
                else r.set(px + pad + full / 2 + 5, t, px + pad + full - 5, t + bh);
            }
        }

        private void drawPicker(Canvas c) {
            pickerRect(pr);
            float px = pr[0], py = pr[1], pw = pr[2], ph = pr[3];
            float e = picking ? easeOutBack(pickT) : easeInCubic(pickT);
            // 从当前格子的位置弹出来
            float ax = cellCx(cur), ay = cellCy(cur);
            float k = 0.3f + 0.7f * e;
            c.save();
            c.translate(X(ax + (px + pw / 2 - ax) * e) - X(px + pw / 2), Y(ay + (py + ph / 2 - ay) * e) - Y(py + ph / 2));
            c.scale(k, k, X(px + pw / 2), Y(py + ph / 2));
            int alpha = (int) (255 * clamp01(pickT * 1.5f));
            paint.setColor(Color.argb(alpha * 80 / 255, 0, 0, 0));
            rect.set(X(px + 6), Y(py + 12), X(px + pw + 6), Y(py + ph + 12));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            paint.setColor(Color.argb(alpha * 248 / 255, 52, 44, 92));
            rect.set(X(px), Y(py), X(px + pw), Y(py + ph));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            // 选中项：黄色底块缓动滑过去
            itemRect(pSel, pr, rect);
            if (psx < 0) { psx = rect.left; psy = rect.top; psw = rect.width(); psh = rect.height(); }
            psx += (rect.left - psx) * 0.3f; psy += (rect.top - psy) * 0.3f;
            psw += (rect.width() - psw) * 0.3f; psh += (rect.height() - psh) * 0.3f;
            paint.setColor(Color.argb(alpha, 255, 213, 79));
            rect.set(X(psx - 4), Y(psy - 4), X(psx + psw + 4), Y(psy + psh + 4));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            int items = baby ? n + 1 : n + 2;
            for (int i = 0; i < items; i++) {
                itemRect(i, pr, rect);
                boolean sel = i == pSel;
                boolean marked = i < n && pencil && (pen[cur] & (1 << i)) != 0;
                if (!sel) {
                    paint.setColor(marked ? Color.argb(alpha * 120 / 255, 129, 212, 250) : Color.argb(alpha * 40 / 255, 255, 255, 255));
                    rect2.set(X(rect.left), Y(rect.top), X(rect.right), Y(rect.bottom));
                    c.drawRoundRect(rect2, 18 * s, 18 * s, paint);
                }
                float cx = (rect.left + rect.right) / 2, cy = (rect.top + rect.bottom) / 2;
                if (i < n) {
                    if (isSym()) {
                        emoji.setTextSize(rect.height() * 0.62f * s);
                        emoji.setAlpha(alpha);
                        c.drawText(SYMS[preset][i], X(cx), Y(cy + rect.height() * 0.22f), emoji);
                        emoji.setAlpha(255);
                    } else {
                        text.setTextSize(rect.height() * (pencil ? 0.48f : 0.62f) * s);
                        text.setColor(sel ? Color.argb(alpha, 50, 40, 80) : Color.argb(alpha, 255, 255, 255));
                        c.drawText(String.valueOf(i + 1), X(cx), Y(cy + rect.height() * 0.22f), text);
                    }
                } else {
                    text.setTextSize(34 * s);
                    text.setColor(sel ? Color.argb(alpha, 50, 40, 80) : Color.argb(alpha, 255, 255, 255));
                    String l = i == penItem() ? (pencil ? "✏️ 开" : "✏️ 关") : "✖ 擦掉";
                    c.drawText(l, X(cx), Y(cy + 12), text);
                }
            }
            c.restore();
        }

        private void pill(Canvas c, float lx, float cy, String str, float size, int fg, float pw) {
            text.setTextSize(size * s);
            float ph = size * 1.7f;
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(X(lx), Y(cy - ph / 2), X(lx + pw), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变了也不左右晃
            c.drawText(str, X(lx + size * 0.7f), Y(cy + size * 0.36f), text);
            text.setTextAlign(Paint.Align.CENTER);
        }

        private float pw(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s + size * 1.4f; }

        private static String mmss(float sec) {
            int t = (int) sec, m = Math.min(99, t / 60), ss = t % 60;
            return (m < 10 ? "0" : "") + m + ":" + (ss < 10 ? "0" : "") + ss;
        }

        private void drawHud(Canvas c) {
            float size = 32, cy = 54, x = 150;
            String a = P_NAME[preset];
            float wa = pw("9×9 小动物", size);
            pill(c, x, cy, a, size, Color.rgb(255, 213, 79), wa);
            x += wa + 16;
            String t = "⏱ " + mmss(state == WIN || state == CELEBRATE ? finalTime : playTime);
            float wt = pw("⏱ 88:88", size);
            pill(c, x, cy, t, size, Color.WHITE, wt);
            x += wt + 16;
            String hs = "💡 " + hints;
            float wh = pw("💡 88", size);
            pill(c, x, cy, hs, size, Color.rgb(255, 241, 118), wh);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size);
                pill(c, W - 120 - wb, cy, bs, size, Color.rgb(255, 205, 210), wb);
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
            paint.setColor(Color.argb(240, 40, 36, 76));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            float top = cy - ch / 2;
            String title, hint;
            switch (state) {
                case TITLE: title = baby ? "图案数独" : "数独"; hint = "◀ ▶ 选题目　按 OK 开始"; break;
                case PAUSE: title = "休息一下"; hint = "◀ ▶ 选择　OK 确定　再按 返回 退出"; break;
                default: title = "全部填对啦！🎉"; hint = "按 OK 再来一题　返回 换题目"; break;
            }
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(72 * s);
            c.drawText(title, X(cx), Y(top + 105), text);

            if (state == TITLE) {
                int cnt = presetCount();
                float chipW = baby ? 220 : 124, gap = 12, total = cnt * chipW + (cnt - 1) * gap;
                float x0 = cx - total / 2, cy0 = top + 150;
                float tx = x0 + preset * (chipW + gap);
                if (chipX < 0) chipX = tx;
                chipX += (tx - chipX) * 0.25f;   // 白色选框缓动滑过去
                paint.setColor(Color.WHITE);
                rect.set(X(chipX - 6), Y(cy0 - 6), X(chipX + chipW + 6), Y(cy0 + 136));
                c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                for (int i = 0; i < cnt; i++) {
                    float lx = x0 + i * (chipW + gap);
                    boolean sel = i == preset;
                    if (!sel) {
                        paint.setColor(Color.argb(60, 255, 255, 255));
                        rect.set(X(lx), Y(cy0), X(lx + chipW), Y(cy0 + 130));
                        c.drawRoundRect(rect, 20 * s, 20 * s, paint);
                    }
                    text.setTextSize(34 * s);
                    text.setColor(sel ? Color.rgb(40, 36, 76) : Color.WHITE);
                    c.drawText(P_TOP[i], X(lx + chipW / 2), Y(cy0 + 50), text);
                    if (i < 2) {
                        emoji.setTextSize(40 * s);
                        c.drawText(P_SUB[i], X(lx + chipW / 2), Y(cy0 + 108), emoji);
                    } else {
                        text.setTextSize(28 * s);
                        c.drawText(P_SUB[i], X(lx + chipW / 2), Y(cy0 + 104), text);
                    }
                }
                String k = preset + modeKey;
                int bt = prefs.getInt("time" + k, 0), bs = prefs.getInt("stars" + k, 0);
                text.setTextSize(32 * s);
                text.setColor(Color.argb(230, 255, 255, 255));
                c.drawText(bt > 0 ? "最快 " + mmss(bt) + "　" + starStr(bs) : "「" + P_NAME[preset] + "」还没玩过，试试吧！", X(cx), Y(top + 340), text);
            } else if (state == PAUSE) {
                String[] items = {"继续", "从头再来", "换一题", "换题目"};
                float iw = 200, ih = 80, gap = 16, total = 4 * iw + 3 * gap, x0 = cx - total / 2, y0 = top + 170;
                float tx = x0 + menuSel * (iw + gap);
                if (menuX < 0) menuX = tx;
                menuX += (tx - menuX) * 0.25f;   // 黄色高亮缓动滑过去
                for (int i = 0; i < 4; i++) {
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(X(x0 + i * (iw + gap)), Y(y0), X(x0 + i * (iw + gap) + iw), Y(y0 + ih));
                    c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                }
                paint.setColor(Color.rgb(255, 213, 79));
                rect.set(X(menuX), Y(y0), X(menuX + iw), Y(y0 + ih));
                c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                for (int i = 0; i < 4; i++) {
                    text.setTextSize(34 * s);
                    text.setColor(i == menuSel ? Color.rgb(40, 36, 76) : Color.WHITE);
                    c.drawText(items[i], X(x0 + i * (iw + gap) + iw / 2), Y(y0 + 52), text);
                }
                text.setTextSize(30 * s);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText(P_NAME[preset] + "　已用 " + mmss(playTime), X(cx), Y(top + 330), text);
            } else {
                for (int i = 0; i < 3; i++) {   // 星星一颗一颗弹出来
                    float sp = (winT - 0.3f - i * 0.2f) / 0.35f;
                    if (sp <= 0) continue;
                    float sk = easeOutBack(Math.min(1, sp));
                    float sx = cx + (i - 1) * 90, sy = top + 210;
                    c.save();
                    c.scale(sk, sk, X(sx), Y(sy - 24));
                    emoji.setTextSize(66 * s);
                    c.drawText(i < lastStars ? "⭐" : "☆", X(sx), Y(sy), emoji);
                    c.restore();
                }
                text.setColor(Color.argb(235, 255, 255, 255));
                text.setTextSize(36 * s);
                c.drawText("用时 " + mmss(finalTime) + "　提示 " + hints + " 次" + (newRecord ? "　新纪录！" : ""), X(cx), Y(top + 300), text);
                if (lastStars < 3) {
                    text.setTextSize(28 * s);
                    text.setColor(Color.argb(170, 255, 255, 255));
                    c.drawText(baby ? "提示少用一点，就能拿三颗星" : "不用提示，就能拿三颗星", X(cx), Y(top + 350), text);
                }
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), X(cx), Y(top + 420), text);
            text.setColor(Color.WHITE);
            text.setTextSize(38 * s);
            c.drawText(hint, X(cx), Y(top + 495), text);
            c.restore();
        }

        private static String starStr(int k) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 3; i++) sb.append(i < k ? "⭐" : "☆");
            return sb.toString();
        }
    }
}
