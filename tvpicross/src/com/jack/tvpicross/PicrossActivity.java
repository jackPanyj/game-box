package com.jack.tvpicross;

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
 * 填格画（数织）：按行、列旁边的数字把格子涂满，涂对了就会变出一张彩色小像素画。
 * 5×5、8×8、10×10、15×15 四种大小，一共 34 张原创图，每张都能只靠行列推理解出唯一答案。
 * 方向键移动，OK 涂格（再按一次擦掉），按住 OK 再移动可以连着涂；长按 OK 或手柄 X / 菜单键打 ✕。
 * 光标所在的行、列数字会高亮，已经对上的行、列数字变灰。返回键打开暂停卡片。
 * 宝宝模式（KidCare.baby()）：只有 5×5，涂错的格子马上提示并自动打上 ✕。
 */
public class PicrossActivity extends Activity {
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
        private static final int GALLERY = 0, PLAY = 1, PAUSE = 2, DONE = 3;
        private static final int[] SIZES = {5, 8, 10, 15};
        private static final int COUNT = Puzzles.ART.length;
        private static final float LONG_T = 0.45f, CARD_AT = 2.3f;
        private static final int INK = Color.rgb(57, 73, 171), MARKC = Color.rgb(144, 164, 174), HL = Color.rgb(255, 213, 79);
        private static final int FILL_MODE = 0, MARK_MODE = 1, BABY_COLS = 6;

        static final class Bit { float x, y, vx, vy, rot, vr, life; int color; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final int[][] rowsOf = new int[4][];     // 每种大小有哪些题
        private final int[] sizeOf = new int[COUNT];
        private final boolean[] solved = new boolean[COUNT];
        private final float[] thumbK = new float[COUNT];
        private final ArrayList<Bit> confetti = new ArrayList<>();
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

        // 宝宝模式：只有 5×5、全部解锁、涂错马上提示；进度单独存
        private final boolean baby = KidCare.baby();
        private final String sfxKey = baby ? "_baby" : "";

        private int state = GALLERY, selRow, selCol, puz;
        private float time, galleryT, cardT, enterT, doneT, lockShakeT = 9;

        // 当前这一题
        private int n;
        private boolean[] sol;
        private int[] st;                 // 0 空 1 涂了 2 打叉
        private float[] popT;             // 每格的弹出动画
        private int[][] rowClue, colClue;
        private boolean[] rowOk, colOk;
        private float[] rowFlash, colFlash;
        private int cx, cy;
        private float dispX, dispY, lastMove;
        private float cs, gridX, gridY, clueW, clueH;
        private int wrongCell = -1;
        private float wrongT = 9;

        // 按键状态：按住 OK / X 连着涂
        private boolean okHeld, okMoved, okLong, xHeld;
        private float okT;
        private int okPrev, dragMode, dragVal = -1;

        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("picross", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            int[] cnt = new int[4];
            for (int i = 0; i < COUNT; i++) {
                sizeOf[i] = Puzzles.ART[i].length;
                cnt[rowIndex(sizeOf[i])]++;
                solved[i] = prefs.getBoolean("s" + i + sfxKey, false);
                thumbK[i] = 1;
            }
            for (int r = 0; r < 4; r++) { rowsOf[r] = new int[cnt[r]]; cnt[r] = 0; }
            for (int i = 0; i < COUNT; i++) { int r = rowIndex(sizeOf[i]); rowsOf[r][cnt[r]++] = i; }
            int last = prefs.getInt("sel" + sfxKey, 0);
            if (last >= 0 && last < COUNT && (!baby || sizeOf[last] == 5)) {
                selRow = rowIndex(sizeOf[last]);
                for (int k = 0; k < rowsOf[selRow].length; k++) if (rowsOf[selRow][k] == last) selCol = k;
            }
            setFocusable(true);
        }

        private static int rowIndex(int size) {
            for (int r = 0; r < 4; r++) if (SIZES[r] == size) return r;
            return 0;
        }

        private int rowCount() { return baby ? 1 : 4; }

        private boolean unlocked(int row, int col) {
            if (baby) return true;
            int id = rowsOf[row][col];
            if (solved[id]) return true;
            if (col > 0) return solved[rowsOf[row][col - 1]];
            if (row == 0) return true;
            int done = 0;
            for (int i : rowsOf[row - 1]) if (solved[i]) done++;
            return done >= 3;
        }

        // ------------------------------------------------------------ 流程

        private void openPuzzle(int id, boolean fresh) {
            puz = id;
            n = sizeOf[id];
            sol = new boolean[n * n];
            st = new int[n * n];
            popT = new float[n * n];
            for (int i = 0; i < n * n; i++) { sol[i] = Puzzles.ART[id][i / n].charAt(i % n) != '.'; popT[i] = 9; }
            rowClue = new int[n][];
            colClue = new int[n][];
            for (int r = 0; r < n; r++) rowClue[r] = clueOf(sol, r * n, 1);
            for (int c = 0; c < n; c++) colClue[c] = clueOf(sol, c, n);
            rowOk = new boolean[n]; colOk = new boolean[n];
            rowFlash = new float[n]; colFlash = new float[n];
            java.util.Arrays.fill(rowFlash, 9); java.util.Arrays.fill(colFlash, 9);
            String saved = fresh ? null : prefs.getString("g" + id + sfxKey, null);
            if (saved != null && saved.length() == n * n)
                for (int i = 0; i < n * n; i++) st[i] = Math.max(0, Math.min(2, saved.charAt(i) - '0'));
            for (int r = 0; r < n; r++) rowOk[r] = lineOk(r * n, 1, rowClue[r]);
            for (int c = 0; c < n; c++) colOk[c] = lineOk(c, n, colClue[c]);
            layout();
            cx = n / 2; cy = n / 2;
            dispX = cx; dispY = cy;
            okHeld = false; xHeld = false; dragVal = -1;
            wrongT = 9; enterT = 0;
            confetti.clear(); pops.clear();
            state = PLAY;
            prefs.edit().putInt("sel" + sfxKey, id).apply();
            sound(Sfx.OPEN);
        }

        /** 按最长的数字列算好格子大小，让整块题板放进左边的区域。 */
        private void layout() {
            int mr = 1, mc = 1;
            for (int[] c : rowClue) mr = Math.max(mr, c.length);
            for (int[] c : colClue) mc = Math.max(mc, c.length);
            float k = 0.62f, areaX = 40, areaW = 1110, areaY = 128, areaH = 750;
            cs = Math.min(96, Math.min(areaW / (n + mr * k + 0.3f), areaH / (n + mc * k + 0.3f)));
            clueW = mr * k * cs; clueH = mc * k * cs;
            float bw = clueW + n * cs, bh = clueH + n * cs;
            gridX = areaX + (areaW - bw) / 2 + clueW;
            gridY = areaY + (areaH - bh) / 2 + clueH;
        }

        private static int[] clueOf(boolean[] m, int start, int step) {
            int n = (int) Math.round(Math.sqrt(m.length));
            int[] tmp = new int[n];
            int k = 0, run = 0;
            for (int i = 0; i < n; i++) {
                if (m[start + i * step]) run++;
                else if (run > 0) { tmp[k++] = run; run = 0; }
            }
            if (run > 0) tmp[k++] = run;
            int[] out = new int[k];
            System.arraycopy(tmp, 0, out, 0, k);
            return out;
        }

        private boolean lineOk(int start, int step, int[] clue) {
            int k = 0, run = 0;
            for (int i = 0; i < n; i++) {
                if (st[start + i * step] == 1) run++;
                else if (run > 0) { if (k >= clue.length || clue[k] != run) return false; k++; run = 0; }
            }
            if (run > 0) { if (k >= clue.length || clue[k] != run) return false; k++; }
            return k == clue.length;
        }

        private void save() {
            char[] ch = new char[n * n];
            for (int i = 0; i < n * n; i++) ch[i] = (char) ('0' + st[i]);
            prefs.edit().putString("g" + puz + sfxKey, new String(ch)).apply();
        }

        /** 改了一格之后：检查这一行、这一列有没有对上，全部对上就完成。 */
        private void changed(int i) {
            int r = i / n, c = i % n;
            boolean ro = lineOk(r * n, 1, rowClue[r]), co = lineOk(c, n, colClue[c]);
            boolean ding = false;
            if (ro && !rowOk[r]) { rowFlash[r] = 0; ding = true; }
            if (co && !colOk[c]) { colFlash[c] = 0; ding = true; }
            rowOk[r] = ro; colOk[c] = co;
            save();
            boolean all = true;
            for (int k = 0; k < n && all; k++) if (!rowOk[k] || !colOk[k]) all = false;
            if (all) { win(); return; }
            if (ding) sound(Sfx.LINE);
        }

        private void win() {
            state = DONE;
            doneT = 0;
            okHeld = false; xHeld = false;
            if (!solved[puz]) { solved[puz] = true; prefs.edit().putBoolean("s" + puz + sfxKey, true).apply(); }
            prefs.edit().remove("g" + puz + sfxKey).apply();
            sound(Sfx.LINE);
        }

        private void nextPuzzle() {
            int row = rowIndex(n), col = 0;
            for (int k = 0; k < rowsOf[row].length; k++) if (rowsOf[row][k] == puz) col = k;
            if (col + 1 < rowsOf[row].length) col++;
            else if (!baby && row < 3 && unlocked(row + 1, 0)) { row++; col = 0; }
            else col = 0;
            selRow = row; selCol = col;
            openPuzzle(rowsOf[row][col], true);
        }

        void onLeave() {
            hidden = true; okHeld = false; xHeld = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
        }

        // ------------------------------------------------------------ 涂格

        private void setCell(int i, int v) {
            if (st[i] == v) return;
            if (v == 1 && baby && !sol[i]) {   // 宝宝模式：这格不该涂，抖一下并打上 ✕
                st[i] = 2; popT[i] = 0;
                wrongCell = i; wrongT = 0;
                dragVal = -1;
                sound(Sfx.WRONG);
                save();
                return;
            }
            st[i] = v;
            popT[i] = 0;
            sound(v == 1 ? Sfx.FILL : v == 2 ? Sfx.MARK : Sfx.ERASE);
            changed(i);
        }

        private void okDown() {
            int i = cy * n + cx;
            okHeld = true; okMoved = false; okLong = false; okT = 0;
            okPrev = st[i];
            dragMode = FILL_MODE;
            int v = st[i] == 1 ? 0 : st[i] == 2 ? 0 : 1;
            dragVal = v;
            setCell(i, v);
        }

        private void longPress() {
            int i = cy * n + cx;
            okLong = true;
            if (state != PLAY) return;
            st[i] = okPrev;                     // 先撤回刚才那一下，再改成打叉
            dragMode = MARK_MODE;
            int v = okPrev == 2 ? 0 : 2;
            dragVal = v;
            st[i] = v; popT[i] = 0;
            sound(Sfx.MARK);
            changed(i);
        }

        private void xDown() {
            int i = cy * n + cx;
            xHeld = true;
            dragMode = MARK_MODE;
            int v = st[i] == 2 ? 0 : 2;
            dragVal = v;
            st[i] = v; popT[i] = 0;
            sound(Sfx.MARK);
            changed(i);
        }

        private void dragTo(int i) {
            if (dragVal < 0) return;
            if (dragMode == FILL_MODE) {
                if (dragVal == 1 && st[i] == 0) setCell(i, 1);
                else if (dragVal == 0 && st[i] == 1) setCell(i, 0);
            } else {
                if (dragVal == 2 && st[i] == 0) { st[i] = 2; popT[i] = 0; sound(Sfx.MARK); save(); }
                else if (dragVal == 0 && st[i] == 2) { st[i] = 0; popT[i] = 0; sound(Sfx.ERASE); save(); }
            }
        }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PLAY) { state = PAUSE; cardT = 0; okHeld = false; xHeld = false; sound(Sfx.CLICK); return false; }
            if (state == PAUSE || state == DONE) { state = GALLERY; galleryT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        private static boolean isMark(int k) {
            return k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyUp(int k) {
            if (isOk(k)) { okHeld = false; return true; }
            if (isMark(k)) { xHeld = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) return playKey(k, repeat);
            boolean arrow = k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT;
            if (repeat > 0 && !(arrow && state == GALLERY)) return true;
            if (state == GALLERY) {
                int r = selRow, c = selCol;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(rowsOf[r].length - 1, c + 1); break;
                    case KeyEvent.KEYCODE_DPAD_UP:
                        if (baby) { if (c >= BABY_COLS) c -= BABY_COLS; } else r = Math.max(0, r - 1);
                        break;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        if (baby) { if (c + BABY_COLS < rowsOf[0].length) c += BABY_COLS; } else r = Math.min(rowCount() - 1, r + 1);
                        break;
                    default:
                        if (isOk(k)) {
                            if (unlocked(selRow, selCol)) openPuzzle(rowsOf[selRow][selCol], solved[rowsOf[selRow][selCol]]);
                            else { lockShakeT = 0; sound(Sfx.WRONG); }
                            return true;
                        }
                        return false;
                }
                c = Math.min(c, rowsOf[r].length - 1);
                if (r != selRow || c != selCol) { selRow = r; selCol = c; sound(Sfx.MOVE); }
                return true;
            }
            if (state == DONE) {
                if (isOk(k) && doneT > CARD_AT + 0.2f) { nextPuzzle(); return true; }
                return true;
            }
            // 暂停卡片
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply();
                    if (music != null) { if (musicOn) music.resume(); else music.pause(); }
                    sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    openPuzzle(puz, true); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
            }
            if (isOk(k)) { state = PLAY; sound(Sfx.CLICK); return true; }
            return false;
        }

        private boolean playKey(int k, int repeat) {
            if (isOk(k)) { if (repeat == 0) okDown(); return true; }
            if (isMark(k)) { if (repeat == 0) xDown(); return true; }
            int dx = 0, dy = 0;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: dx = -1; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: dx = 1; break;
                case KeyEvent.KEYCODE_DPAD_UP: dy = -1; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: dy = 1; break;
                default: return false;
            }
            if (repeat > 0 && time - lastMove < 0.075f) return true;   // 按住方向键：匀一点地连走
            int nx = Math.max(0, Math.min(n - 1, cx + dx)), ny = Math.max(0, Math.min(n - 1, cy + dy));
            if (nx == cx && ny == cy) return true;
            cx = nx; cy = ny; lastMove = time;
            if (okHeld && !okLong) okMoved = true;
            if (okHeld || xHeld) dragTo(cy * n + cx);
            else sound(Sfx.MOVE);
            return true;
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
            cardT = Math.min(1, cardT + dt / 0.4f);
            enterT = Math.min(1, enterT + dt / 0.45f);
            lockShakeT += dt;
            wrongT += dt;
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = confetti.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 60 * dt; b.rot += b.vr * dt;
                if (b.life <= 0 || b.y > H + 40) it.remove();
            }
            for (int i = 0; i < COUNT; i++) {
                boolean on = state == GALLERY && rowsOf[selRow][Math.min(selCol, rowsOf[selRow].length - 1)] == i;
                thumbK[i] += ((on ? 1.12f : 1f) - thumbK[i]) * Math.min(1, dt * 12);
            }
            if (st == null) return;
            for (int i = 0; i < popT.length; i++) if (popT[i] < 9) popT[i] += dt;
            for (int i = 0; i < n; i++) { if (rowFlash[i] < 9) rowFlash[i] += dt; if (colFlash[i] < 9) colFlash[i] += dt; }
            // 光标：缓动滑到目标格
            dispX += (cx - dispX) * Math.min(1, dt * 20);
            dispY += (cy - dispY) * Math.min(1, dt * 20);
            if (state == PLAY && okHeld && !okMoved && !okLong) {
                okT += dt;
                if (okT >= LONG_T) longPress();
            }
            if (state == DONE) {
                float before = doneT;
                doneT += dt;
                if (before < 1.3f && doneT >= 1.3f) celebrate();
                if (before < CARD_AT && doneT >= CARD_AT) cardT = 0;
                // 揭晓颜色时的轻轻“叮”
                int steps = 2 * n - 1;
                for (int d = 0; d < steps; d++) {
                    float at = revealAt(d, 0);
                    if (before < at && doneT >= at && d % 2 == 0) { sound(Sfx.REVEAL); break; }
                }
            }
        }

        private void celebrate() {
            for (int i = 0; i < 80; i++) {
                Bit b = new Bit();
                b.x = random.nextFloat() * W; b.y = -20 - random.nextFloat() * 300;
                b.vx = (random.nextFloat() - 0.5f) * 160; b.vy = 150 + random.nextFloat() * 250;
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 600;
                b.life = 3.5f;
                b.color = colorOf("RYGBPVOC".charAt(random.nextInt(8)));
                confetti.add(b);
            }
            pop(gridX + n * cs / 2, gridY - 30, Puzzles.EMOJI[puz] + " " + Puzzles.NAMES[puz], Color.WHITE, 64);
            sound(Sfx.WIN);
        }

        /** 第 d 条斜线（r + c = d）的格子开始翻色的时间。 */
        private float revealAt(int r, int c) { return 0.3f + (r + c) / (float) Math.max(1, 2 * n - 2) * 0.9f; }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }

        static int colorOf(char ch) {
            switch (ch) {
                case 'K': return Color.rgb(69, 90, 100);
                case 'R': return Color.rgb(229, 57, 53);
                case 'O': return Color.rgb(251, 140, 0);
                case 'Y': return Color.rgb(253, 216, 53);
                case 'G': return Color.rgb(67, 160, 71);
                case 'L': return Color.rgb(156, 204, 101);
                case 'B': return Color.rgb(30, 136, 229);
                case 'C': return Color.rgb(79, 195, 247);
                case 'P': return Color.rgb(240, 98, 146);
                case 'V': return Color.rgb(142, 36, 170);
                case 'N': return Color.rgb(141, 110, 99);
                case 'S': return Color.rgb(255, 204, 188);
                case 'E': return Color.rgb(176, 190, 197);
                case 'W': return Color.WHITE;
                default: return Color.TRANSPARENT;
            }
        }

        private static int lerpColor(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private static int alpha(int color, float a) {
            return (color & 0x00FFFFFF) | ((int) (255 * clamp01(a) * (Color.alpha(color) / 255f)) << 24);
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
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(179, 157, 219), Color.rgb(178, 235, 242), Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景上慢慢飘的小方块
            for (int i = 0; i < 14; i++) {
                float bx = (i * 251 + time * (8 + i % 4 * 3)) % 1700 - 50, by = (i * 137) % 900;
                paint.setColor(Color.argb(40, 255, 255, 255));
                float sz = 18 + i % 3 * 10;
                c.save();
                c.rotate(time * 10 + i * 30, X(bx), Y(by));
                rect.set(X(bx - sz), Y(by - sz), X(bx + sz), Y(by + sz));
                c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                c.restore();
            }

            if (state == GALLERY) drawGallery(c);
            else drawBoard(c);

            for (Bit b : confetti) {
                paint.setColor(alpha(b.color, Math.min(1, b.life)));
                c.save();
                c.rotate(b.rot, X(b.x), Y(b.y));
                rect.set(X(b.x - 9), Y(b.y - 5), X(b.x + 9), Y(b.y + 5));
                c.drawRect(rect, paint);
                c.restore();
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 60 * easeOutCubic(t);
                float a = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 120), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor(alpha(p.color, a));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            if (state == PAUSE) drawPauseCard(c, w, h);
            if (state == DONE && doneT >= CARD_AT) drawDoneCard(c);
        }

        // ---------------- 选图

        private void drawGallery(Canvas c) {
            float e = easeOutCubic(galleryT);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(64 * s);
            text.setColor(Color.argb(90, 0, 0, 0));
            c.drawText("填格画", X(64 + 3), Y(96 + 3), text);
            text.setColor(Color.WHITE);
            c.drawText("填格画", X(64), Y(96), text);
            // 标题旁边的小示范：一行格子依次涂上
            for (int i = 0; i < 5; i++) {
                float p = clamp01(((time * 1.2f) % 3f) - i * 0.25f);
                float k = p > 0 ? easeOutBack(Math.min(1, p * 3)) : 0;
                rect.set(X(300 + i * 46), Y(52), X(300 + i * 46 + 40), Y(92));
                paint.setColor(Color.argb(120, 255, 255, 255));
                c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                if (k > 0 && i != 2) {
                    float m = 20 * (1 - k);
                    rect.set(X(300 + i * 46 + m), Y(52 + m), X(300 + i * 46 + 40 - m), Y(92 - m));
                    paint.setColor(INK);
                    c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                }
            }
            text.setTextAlign(Paint.Align.CENTER);
            if (baby) pill(c, X(1440), Y(76), "👶 宝宝模式", 30 * s, Color.rgb(255, 205, 210), 1, 0);

            if (baby) {   // 宝宝模式：只有 5×5，排成两行大卡片
                float ts = 190, step = 220;
                for (int k = 0; k < rowsOf[0].length; k++) {
                    int id = rowsOf[0][k], vr = k / BABY_COLS, vc = k % BABY_COLS;
                    float x = 800 - (BABY_COLS - 1) * step / 2 + vc * step, y = 330 + vr * 270 + (1 - e) * 120 * (vr + 1);
                    boolean on = k == selCol;
                    float sh = on && lockShakeT < 0.4f ? (float) Math.sin(lockShakeT * 50) * 10 * (1 - lockShakeT / 0.4f) : 0;
                    drawThumb(c, id, x + sh, y, ts, thumbK[id], on, true);
                }
            } else {
                float rowH = 172, top = 160, ts = 104, step = 122;
                for (int r = 0; r < rowCount(); r++) {
                    float y = top + r * rowH;
                    float slide = (1 - e) * 80 * (r + 1);
                    // 行首：大小标记
                    pill(c, X(112 - slide), Y(y + ts / 2), SIZES[r] + "×" + SIZES[r], 34 * s,
                            r == selRow ? HL : Color.WHITE, 1, pw("15×15", 34 * s));
                    for (int k = 0; k < rowsOf[r].length; k++) {
                        int id = rowsOf[r][k];
                        float x = 216 + k * step + ts / 2 + slide;
                        boolean on = r == selRow && k == selCol;
                        float sh = on && lockShakeT < 0.4f ? (float) Math.sin(lockShakeT * 50) * 10 * (1 - lockShakeT / 0.4f) : 0;
                        drawThumb(c, id, x + sh, y + ts / 2, ts, thumbK[id], on, unlocked(r, k));
                    }
                }
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("◀ ▶ ▲ ▼ 选图　　OK 开始", X(800), Y(870), text);
        }

        private void drawThumb(Canvas c, int id, float x, float y, float ts, float k, boolean on, boolean open) {
            c.save();
            c.scale(k, k, X(x), Y(y));
            float half = ts / 2;
            rect.set(X(x - half), Y(y - half), X(x + half), Y(y + half));
            paint.setColor(Color.argb(60, 0, 0, 0));
            c.save(); c.translate(0, 5 * s); c.drawRoundRect(rect, 14 * s, 14 * s, paint); c.restore();
            paint.setColor(open ? Color.rgb(255, 253, 245) : Color.rgb(207, 216, 220));
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            int sz = sizeOf[id];
            float inner = ts - 18, cell = inner / sz, gx = x - inner / 2, gy = y - inner / 2;
            if (solved[id]) {
                for (int r = 0; r < sz; r++)
                    for (int col = 0; col < sz; col++) {
                        char ch = Puzzles.ART[id][r].charAt(col);
                        if (ch == '.') continue;
                        paint.setColor(colorOf(ch));
                        c.drawRect(X(gx + col * cell), Y(gy + r * cell), X(gx + (col + 1) * cell) + 0.5f, Y(gy + (r + 1) * cell) + 0.5f, paint);
                    }
                text.setTextSize(ts * 0.22f * s);
                c.drawText("⭐", X(x + half - 10), Y(y - half + 18), text);
            } else if (open) {
                text.setTextSize(ts * 0.5f * s);
                text.setColor(Color.rgb(159, 168, 218));
                c.drawText("?", X(x), Y(y + ts * 0.18f), text);
            } else {
                text.setTextSize(ts * 0.36f * s);
                text.setColor(Color.argb(160, 255, 255, 255));
                c.drawText("🔒", X(x), Y(y + ts * 0.13f), text);
            }
            if (on) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * s);
                paint.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 213, 79));
                rect.set(X(x - half - 6), Y(y - half - 6), X(x + half + 6), Y(y + half + 6));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

        // ---------------- 题板

        private void drawBoard(Canvas c) {
            float ent = easeOutBack(enterT);
            float bx0 = gridX - clueW - 16, by0 = gridY - clueH - 16, bx1 = gridX + n * cs + 16, by1 = gridY + n * cs + 16;
            float pcx = (bx0 + bx1) / 2, pcy = (by0 + by1) / 2;
            c.save();
            float sc = 0.85f + 0.15f * ent;
            // 完成后：整张图轻轻地一跳一跳
            if (state == DONE && doneT > 1.4f) {
                float t = doneT - 1.4f;
                sc *= 1 + 0.035f * (float) Math.sin(t * 3.2f) * Math.min(1, t * 2);
                c.rotate((float) Math.sin(t * 2.1f) * 1.6f * Math.min(1, t), X(pcx), Y(pcy));
            }
            c.scale(sc, sc, X(pcx), Y(pcy));
            float fade = state == DONE ? 1 - easeOutCubic(clamp01(doneT / 0.4f)) : 1;
            // 底板
            rect.set(X(bx0), Y(by0), X(bx1), Y(by1));
            paint.setColor(Color.argb(50, 0, 0, 0));
            c.save(); c.translate(0, 8 * s); c.drawRoundRect(rect, 24 * s, 24 * s, paint); c.restore();
            paint.setColor(Color.argb((int) (235 * (0.35f + 0.65f * fade)), 255, 255, 255));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            if (fade > 0) drawClues(c, fade);
            // 格子底色 + 当前行列淡淡的高亮
            paint.setColor(alpha(Color.rgb(250, 248, 240), fade));
            c.drawRect(X(gridX), Y(gridY), X(gridX + n * cs), Y(gridY + n * cs), paint);
            if (state != DONE) {
                paint.setColor(Color.argb(60, 255, 213, 79));
                c.drawRect(X(gridX), Y(gridY + dispY * cs), X(gridX + n * cs), Y(gridY + (dispY + 1) * cs), paint);
                c.drawRect(X(gridX + dispX * cs), Y(gridY), X(gridX + (dispX + 1) * cs), Y(gridY + n * cs), paint);
            }
            for (int i = 0; i < n * n; i++) drawCell(c, i, fade);
            if (fade > 0) drawGridLines(c, fade);
            if (state == PLAY || state == PAUSE) drawCursor(c);
            c.restore();
            drawSidePanel(c);
            drawHud(c);
        }

        private void drawClues(Canvas c, float fade) {
            float k = 0.62f * cs, fs = Math.min(cs * 0.55f, k * 0.92f);
            text.setTextSize(fs * s);
            int curR = state == PLAY || state == PAUSE ? cy : -1, curC = state == PLAY || state == PAUSE ? cx : -1;
            for (int r = 0; r < n; r++) {
                float y = gridY + r * cs;
                if (r == curR) {
                    paint.setColor(alpha(HL, 0.55f * fade));
                    rect.set(X(gridX - clueW - 6), Y(y + 3), X(gridX - 4), Y(y + cs - 3));
                    c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                }
                float fl = rowFlash[r] < 0.5f ? (float) Math.sin(rowFlash[r] / 0.5f * Math.PI) : 0;
                int[] cl = rowClue[r];
                int len = Math.max(1, cl.length);
                for (int j = 0; j < len; j++) {
                    String str = cl.length == 0 ? "0" : String.valueOf(cl[j]);
                    float x = gridX - (len - j - 0.5f) * k - 8;
                    float sc = 1 + 0.3f * fl;
                    c.save();
                    c.scale(sc, sc, X(x), Y(y + cs / 2));
                    text.setColor(alpha(rowOk[r] ? Color.rgb(176, 176, 176) : Color.rgb(55, 71, 79), fade));
                    c.drawText(str, X(x), Y(y + cs / 2 + fs * 0.36f), text);
                    c.restore();
                }
            }
            for (int col = 0; col < n; col++) {
                float x = gridX + col * cs;
                if (col == curC) {
                    paint.setColor(alpha(HL, 0.55f * fade));
                    rect.set(X(x + 3), Y(gridY - clueH - 6), X(x + cs - 3), Y(gridY - 4));
                    c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                }
                float fl = colFlash[col] < 0.5f ? (float) Math.sin(colFlash[col] / 0.5f * Math.PI) : 0;
                int[] cl = colClue[col];
                int len = Math.max(1, cl.length);
                for (int j = 0; j < len; j++) {
                    String str = cl.length == 0 ? "0" : String.valueOf(cl[j]);
                    float y = gridY - (len - j - 0.5f) * k - 8;
                    float sc = 1 + 0.3f * fl;
                    c.save();
                    c.scale(sc, sc, X(x + cs / 2), Y(y));
                    text.setColor(alpha(colOk[col] ? Color.rgb(176, 176, 176) : Color.rgb(55, 71, 79), fade));
                    c.drawText(str, X(x + cs / 2), Y(y + fs * 0.36f), text);
                    c.restore();
                }
            }
        }

        private void drawGridLines(Canvas c, float fade) {
            for (int i = 0; i <= n; i++) {
                boolean major = i % 5 == 0 && n > 5 || i == 0 || i == n;
                paint.setStrokeWidth((major ? 3f : 1.2f) * s);
                paint.setColor(alpha(major ? Color.rgb(120, 144, 156) : Color.rgb(207, 216, 220), fade));
                c.drawLine(X(gridX + i * cs), Y(gridY), X(gridX + i * cs), Y(gridY + n * cs), paint);
                c.drawLine(X(gridX), Y(gridY + i * cs), X(gridX + n * cs), Y(gridY + i * cs), paint);
            }
        }

        private void drawCell(Canvas c, int i, float fade) {
            int r = i / n, col = i % n;
            float x = gridX + col * cs, y = gridY + r * cs;
            if (i == wrongCell && wrongT < 0.45f) x += (float) Math.sin(wrongT * 55) * 6 * (1 - wrongT / 0.45f);
            float pad = Math.max(1.5f, cs * 0.06f);
            if (state == DONE) {
                char ch = Puzzles.ART[puz][r].charAt(col);
                if (ch == '.') return;
                // 斜着一条条翻过来，翻到一半换成真实颜色
                float p = easeInOutCubic(clamp01((doneT - revealAt(r, col)) / 0.4f));
                float fx = Math.abs((float) Math.cos(p * Math.PI));
                int color = p < 0.5f ? INK : colorOf(ch);
                float pd = pad * fade;
                paint.setColor(color);
                float mx = x + cs / 2;
                rect.set(X(mx - (cs / 2 - pd) * fx), Y(y + pd), X(mx + (cs / 2 - pd) * fx) + 0.6f, Y(y + cs - pd) + 0.6f);
                c.drawRoundRect(rect, cs * 0.12f * fade * s, cs * 0.12f * fade * s, paint);
                if (ch == 'W' && p >= 0.5f) {   // 白色格子描一圈淡边，免得看不见
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.2f * s);
                    paint.setColor(Color.rgb(207, 216, 220));
                    c.drawRect(rect, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                return;
            }
            float pt = popT[i] < 9 ? clamp01(popT[i] / 0.22f) : 1;
            if (st[i] == 1) {
                float k = 0.55f + 0.45f * easeOutBack(pt);
                float half = (cs / 2 - pad) * k;
                paint.setColor(INK);
                rect.set(X(x + cs / 2 - half), Y(y + cs / 2 - half), X(x + cs / 2 + half), Y(y + cs / 2 + half));
                c.drawRoundRect(rect, cs * 0.14f * s, cs * 0.14f * s, paint);
                paint.setColor(Color.argb(50, 255, 255, 255));
                rect.set(X(x + cs / 2 - half * 0.7f), Y(y + cs / 2 - half * 0.75f), X(x + cs / 2 - half * 0.2f), Y(y + cs / 2 - half * 0.5f));
                c.drawRoundRect(rect, 3 * s, 3 * s, paint);
            } else if (st[i] == 2) {
                float k = easeOutBack(pt);
                float m = cs * 0.28f * k;
                boolean wrong = i == wrongCell && wrongT < 1.2f;
                paint.setColor(wrong ? Color.rgb(239, 83, 80) : MARKC);
                paint.setStrokeWidth(Math.max(2, cs * 0.09f) * s);
                paint.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(X(x + cs / 2 - m), Y(y + cs / 2 - m), X(x + cs / 2 + m), Y(y + cs / 2 + m), paint);
                c.drawLine(X(x + cs / 2 + m), Y(y + cs / 2 - m), X(x + cs / 2 - m), Y(y + cs / 2 + m), paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
            } else if (popT[i] < 0.2f) {   // 擦掉：缩小淡出
                float k = 1 - easeInCubic(popT[i] / 0.2f);
                float half = (cs / 2 - pad) * k;
                paint.setColor(alpha(INK, k));
                rect.set(X(x + cs / 2 - half), Y(y + cs / 2 - half), X(x + cs / 2 + half), Y(y + cs / 2 + half));
                c.drawRoundRect(rect, cs * 0.14f * s, cs * 0.14f * s, paint);
            }
        }

        private void drawCursor(Canvas c) {
            float x = gridX + dispX * cs, y = gridY + dispY * cs;
            float pulse = 1 + 0.04f * (float) Math.sin(time * 6);
            float m = cs * 0.5f * (pulse - 1) + 2;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(4, cs * 0.1f) * s);
            paint.setColor(Color.rgb(255, 112, 67));
            rect.set(X(x - m), Y(y - m), X(x + cs + m), Y(y + cs + m));
            c.drawRoundRect(rect, cs * 0.18f * s, cs * 0.18f * s, paint);
            // 长按 OK：一圈进度，满了就变成打叉
            if (okHeld && !okMoved && !okLong && okT > 0.12f) {
                float p = easeOutCubic(clamp01((okT - 0.12f) / (LONG_T - 0.12f)));
                paint.setColor(Color.rgb(255, 213, 79));
                paint.setStrokeWidth(Math.max(4, cs * 0.08f) * s);
                rect.set(X(x - cs * 0.15f), Y(y - cs * 0.15f), X(x + cs * 1.15f), Y(y + cs * 1.15f));
                c.drawArc(rect, -90, 360 * p, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawSidePanel(Canvas c) {
            if (state == DONE && doneT >= CARD_AT) return;   // 完成卡片占这块地方
            float px = 1215, pwid = 340, py = 140;
            // 小预览：已经涂的格子
            float box = 260, cell = box / n, bx = px + (pwid - box) / 2, byy = py + 20;
            rect.set(X(bx - 14), Y(byy - 14), X(bx + box + 14), Y(byy + box + 14));
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            for (int i = 0; i < n * n; i++) {
                int r = i / n, col = i % n;
                int color;
                if (state == DONE) {
                    char ch = Puzzles.ART[puz][r].charAt(col);
                    if (ch == '.') continue;
                    color = clamp01((doneT - revealAt(r, col)) / 0.4f) > 0.5f ? colorOf(ch) : INK;
                } else {
                    if (st[i] != 1) continue;
                    color = INK;
                }
                paint.setColor(color);
                c.drawRect(X(bx + col * cell), Y(byy + r * cell), X(bx + (col + 1) * cell) + 0.5f, Y(byy + (r + 1) * cell) + 0.5f, paint);
            }
            if (state == DONE) return;
            // 操作说明：图标为主
            float ly = byy + box + 70;
            legend(c, px + 20, ly, "OK", 0);
            legend(c, px + 20, ly + 86, "长按", 1);
            legend(c, px + 20, ly + 172, "按住+移动", 2);
        }

        private void legend(Canvas c, float x, float y, String key, int kind) {
            text.setTextSize(30 * s);
            float kw = pw(key, 30 * s) / s;
            rect.set(X(x), Y(y - 30), X(x + kw), Y(y + 30));
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            text.setColor(Color.rgb(69, 90, 100));
            c.drawText(key, X(x + kw / 2), Y(y + 11), text);
            float ix = x + kw + 50;
            if (kind == 0) {
                paint.setColor(INK);
                rect.set(X(ix - 26), Y(y - 26), X(ix + 26), Y(y + 26));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            } else if (kind == 1) {
                paint.setColor(Color.rgb(84, 110, 122));
                paint.setStrokeWidth(7 * s);
                paint.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(X(ix - 18), Y(y - 18), X(ix + 18), Y(y + 18), paint);
                c.drawLine(X(ix + 18), Y(y - 18), X(ix - 18), Y(y + 18), paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
                text.setTextSize(24 * s);
                text.setColor(Color.argb(200, 69, 90, 100));
                c.drawText("/ 手柄 X", X(ix + 100), Y(y + 9), text);
            } else {
                // 一排依次涂上的小方块，示范按住 OK 连着涂
                for (int i = 0; i < 3; i++) {
                    float p = clamp01(((time * 1.5f) % 3f) - i * 0.4f);
                    float k = p > 0 ? easeOutBack(Math.min(1, p * 3)) : 0;
                    float cxp = ix - 20 + i * 44;
                    paint.setColor(Color.argb(90, 255, 255, 255));
                    rect.set(X(cxp - 19), Y(y - 19), X(cxp + 19), Y(y + 19));
                    c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                    if (k > 0) {
                        paint.setColor(INK);
                        rect.set(X(cxp - 19 * k), Y(y - 19 * k), X(cxp + 19 * k), Y(y + 19 * k));
                        c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                    }
                }
            }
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

        private void drawHud(Canvas c) {
            float size = 32 * s, cy0 = Y(58), left = X(40);
            int row = rowIndex(n), idx = 0;
            for (int k = 0; k < rowsOf[row].length; k++) if (rowsOf[row][k] == puz) idx = k + 1;
            String a = "🧩 " + n + "×" + n, b = "第 " + idx + " 张";
            float wa = Math.max(pw("🧩 15×15", size), pw(a, size)), wb = Math.max(pw("第 88 张", size), pw(b, size));
            pill(c, left + wa / 2, cy0, a, size, Color.WHITE, 1, wa);
            pill(c, left + wa + size * 0.6f + wb / 2, cy0, b, size, HL, 1, wb);
            int okLines = 0;
            for (int i = 0; i < n; i++) { if (rowOk[i]) okLines++; if (colOk[i]) okLines++; }
            String d = "✔ " + okLines + "/" + (2 * n);
            float wd = Math.max(pw("✔ 88/88", size), pw(d, size));
            pill(c, left + wa + wb + size * 1.2f + wd / 2, cy0, d, size, Color.rgb(200, 230, 201), 1, wd);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, X(1560) - wbb / 2, cy0, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        // ---------------- 卡片

        private void cardFrame(Canvas c, float cx, float cy, float cw, float ch, float t, boolean dim) {
            if (dim) {
                paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
                c.drawRect(0, 0, getWidth(), getHeight(), paint);
            }
            float e = easeOutBack(t);
            c.translate(0, (1 - e) * 110 * s);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 49, 27, 146));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
        }

        private void drawPauseCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            float cx = X(800), cy = Y(450), cw = 760 * s, ch = 480 * s;
            c.save();
            cardFrame(c, cx, cy, cw, ch, t, true);
            float top = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(HL);
            text.setTextSize(78 * s);
            c.drawText("⏸ 休息一下", cx, top + 110 * s, text);
            text.setTextSize(34 * s);
            text.setColor(Color.WHITE);
            c.drawText("OK  继续", cx, top + 200 * s, text);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText("◀  重新开始", cx, top + 260 * s, text);
            c.drawText("▲ 🎵 " + (musicOn ? "开" : "关") + "　　▼ 🔊 " + (soundOn ? "开" : "关"), cx, top + 330 * s, text);
            text.setTextSize(28 * s);
            text.setColor(Color.argb(170, 255, 255, 255));
            c.drawText("返回  选图", cx, top + 410 * s, text);
            c.restore();
        }

        private void drawDoneCard(Canvas c) {
            float t = Math.max(0, cardT);
            float cx = X(1385), cy = Y(560), cw = 330 * s, ch = 520 * s;
            c.save();
            cardFrame(c, cx, cy, cw, ch, t, false);
            float top = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            float bounce = 1 + 0.06f * (float) Math.sin(time * 4);
            c.save();
            c.scale(bounce, bounce, cx, top + 120 * s);
            text.setTextSize(110 * s);
            text.setColor(Color.WHITE);
            c.drawText(Puzzles.EMOJI[puz], cx, top + 160 * s, text);
            c.restore();
            text.setTextSize(50 * s);
            text.setColor(HL);
            c.drawText(Puzzles.NAMES[puz], cx, top + 250 * s, text);
            text.setTextSize(40 * s);
            text.setColor(Color.WHITE);
            c.drawText("完成啦！", cx, top + 320 * s, text);
            text.setTextSize(32 * s);
            c.drawText("OK  下一张 ▶", cx, top + 410 * s, text);
            text.setTextSize(26 * s);
            text.setColor(Color.argb(170, 255, 255, 255));
            c.drawText("返回  选图", cx, top + 470 * s, text);
            c.restore();
        }
    }
}
