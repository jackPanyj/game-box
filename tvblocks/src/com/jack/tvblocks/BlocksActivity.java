package com.jack.tvblocks;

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
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/**
 * 落方块：电视遥控器 / 手柄版的下落方块消除游戏（原创名字、配色和音乐）。
 * 左右键移动（按住连续移动），上键或 OK 旋转，按住下键加速；返回键 / B / Start 打开菜单，菜单里再按返回退出。
 */
public class BlocksActivity extends Activity {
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

    // ---- 手柄：把十字键（HAT）和左摇杆转成方向键按下/抬起 ----
    private int padDir = -1;   // 0 上 1 右 2 下 3 左
    private static final int[] PAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) {
                x = e.getAxisValue(MotionEvent.AXIS_X);
                y = e.getAxisValue(MotionEvent.AXIS_Y);
            }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f)
                dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) {
                if (padDir >= 0) onKeyUp(PAD_KEYS[padDir], new KeyEvent(KeyEvent.ACTION_UP, PAD_KEYS[padDir]));
                if (dir >= 0) onKeyDown(PAD_KEYS[dir], new KeyEvent(KeyEvent.ACTION_DOWN, PAD_KEYS[dir]));
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }


    static class GameView extends View implements Choreographer.FrameCallback {
        private static final int COLS = 10, ROWS = 20, HIDDEN = 2;
        private static final int TITLE = 0, PLAY = 1, MENU = 2, OVER = 3;
        private static final long DAS = 170, ARR = 55, SOFT = 45, LOCK_DELAY = 450, CLEAR_MS = 240;

        /** 七种方块（每种 4 格），box = 旋转所用的方框边长。 */
        private static final int[][][] SHAPES = {
                {{0, 1}, {1, 1}, {2, 1}, {3, 1}},   // 长条
                {{0, 0}, {1, 0}, {0, 1}, {1, 1}},   // 方块
                {{1, 0}, {0, 1}, {1, 1}, {2, 1}},   // 凸字
                {{1, 0}, {2, 0}, {0, 1}, {1, 1}},   // 右斜
                {{0, 0}, {1, 0}, {1, 1}, {2, 1}},   // 左斜
                {{0, 0}, {0, 1}, {1, 1}, {2, 1}},   // 左钩
                {{2, 0}, {0, 1}, {1, 1}, {2, 1}},   // 右钩
        };
        private static final int[] BOX = {4, 2, 3, 3, 3, 3, 3};
        /** 原创配色（不沿用其他游戏的颜色对应关系）。 */
        private static final int[] COLORS = {
                Color.rgb(240, 98, 146), Color.rgb(77, 182, 172), Color.rgb(174, 213, 129), Color.rgb(255, 183, 77),
                Color.rgb(149, 117, 205), Color.rgb(79, 195, 247), Color.rgb(255, 138, 101)};

        /** 飘字（棋盘格子坐标）：弹出 → 减速上浮 → 淡出。 */
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final int[][] grid = new int[ROWS + HIDDEN][COLS];   // 0 空，否则 = 颜色序号 + 1
        private final Random random = new Random();
        private final ArrayList<Integer> bag = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;

        private int state = TITLE;
        private int score, best, lines, level = 1;
        private boolean newRecord;

        // 当前方块
        private int type, next;
        private int[][] cells = new int[4][2];
        private int px, py;                 // 方块方框左上角在棋盘中的位置
        private long lastFall, landedAt;
        private int lockResets;
        private boolean landed;

        // 按键状态
        private boolean leftHeld, rightHeld, downHeld;
        private long leftAt, rightAt, lastShift, lastSoft;

        // 消行动画
        private final ArrayList<Integer> clearing = new ArrayList<>();
        private long clearStart;

        private boolean frameScheduled;
        private long lastNanos;
        private Shader bg;
        private int bgH = -1;

        // ---- 纯视觉的缓动状态（逻辑仍然按格子走）----
        private float offX, offY;                  // 方块画出来的位置相对逻辑位置的偏移（格），每帧缓缓归零
        private float rotT = 9;                    // 旋转后的时间：从上一个朝向转过来（easeOutBack）
        private float spawnT = 9;                  // 新方块出现：轻轻弹出
        private float trailA;                      // 按住加速下落时的残影
        private float lockT = 9;                   // 方块锁定：那几格压扁回弹 + 整个堆轻轻一沉
        private boolean lockSoft;
        private final int[][] lockCells = new int[4][2];
        private final float[] rowShift = new float[ROWS + HIDDEN];   // 消行后上面各行要往下滑的格数
        private float slideT = 9;
        private float cardT;                       // 弹窗出现进度 0→1
        private float shownScore, scorePulse, linesPulse, levelPulse;
        private float levelT = 9;                  // 升级横幅
        private float nextT = 9;                   // “下一个”预览弹出
        private float overT = 9;                   // 游戏结束：方块从下往上慢慢变灰

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("blocks", Context.MODE_PRIVATE);
            best = prefs.getInt("best", 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字：1 和 8 一样宽，分数变化时 HUD 不抖
            setFocusable(true);
            next = drawFromBag();
        }

        // ------------------------------------------------------------ 规则

        private int drawFromBag() {
            if (bag.isEmpty()) {
                for (int i = 0; i < 7; i++) bag.add(i);
                Collections.shuffle(bag, random);
            }
            return bag.remove(0);
        }

        private void newGame() {
            for (int[] row : grid) java.util.Arrays.fill(row, 0);
            score = 0; lines = 0; level = 1; newRecord = false;
            bag.clear();
            clearing.clear();
            pops.clear();
            java.util.Arrays.fill(rowShift, 0);
            shownScore = 0; slideT = 9; lockT = 9; levelT = 9; overT = 9; trailA = 0;
            next = drawFromBag();
            spawn();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            kick();
        }

        private void spawn() {
            type = next;
            next = drawFromBag();
            for (int i = 0; i < 4; i++) { cells[i][0] = SHAPES[type][i][0]; cells[i][1] = SHAPES[type][i][1]; }
            px = (COLS - BOX[type]) / 2;
            py = HIDDEN - 1;
            landed = false;
            lockResets = 0;
            lastFall = SystemClock.uptimeMillis();
            offX = offY = 0; rotT = 9; spawnT = 0; nextT = 0;
            if (!fits(cells, px, py)) gameOver();
        }

        private boolean fits(int[][] cs, int ox, int oy) {
            for (int[] c : cs) {
                int x = ox + c[0], y = oy + c[1];
                if (x < 0 || x >= COLS || y >= ROWS + HIDDEN) return false;
                if (y >= 0 && grid[y][x] != 0) return false;
            }
            return true;
        }

        private boolean tryMove(int dx, int dy) {
            if (!fits(cells, px + dx, py + dy)) return false;
            px += dx; py += dy;
            // 画面上从旧位置滑过去（只影响绘制）
            offX = Math.max(-2, Math.min(2, offX - dx));
            offY = Math.max(-2, Math.min(0, offY - dy));
            if (dx != 0) resetLock();
            return true;
        }

        private void resetLock() {
            if (landed && lockResets < 12) { landedAt = SystemClock.uptimeMillis(); lockResets++; }
        }

        /** 顺时针旋转；贴墙转不过去时依次试着左右挪 1、2 格，长条再试往上 1 格。 */
        private void rotate() {
            if (type == 1) return;   // 方块不用转
            int n = BOX[type];
            int[][] r = new int[4][2];
            for (int i = 0; i < 4; i++) { r[i][0] = n - 1 - cells[i][1]; r[i][1] = cells[i][0]; }
            int[][] kicks = {{0, 0}, {-1, 0}, {1, 0}, {-2, 0}, {2, 0}, {0, -1}};
            for (int[] k : kicks) {
                if (fits(r, px + k[0], py + k[1])) {
                    cells = r; px += k[0]; py += k[1];
                    rotT = 0;                                  // 画面上从旧朝向转过来
                    offX = Math.max(-2, Math.min(2, offX - k[0]));
                    offY = Math.max(-2, Math.min(2, offY - k[1]));
                    resetLock();
                    sound(Sfx.ROTATE);
                    return;
                }
            }
        }

        private int ghostY() {
            int gy = py;
            while (fits(cells, px, gy + 1)) gy++;
            return gy;
        }

        private void lockPiece() {
            for (int[] c : cells) {
                int x = px + c[0], y = py + c[1];
                if (y >= 0) grid[y][x] = type + 1;
            }
            // 锁定动画：记下这 4 格
            for (int i = 0; i < 4; i++) { lockCells[i][0] = px + cells[i][0]; lockCells[i][1] = py + cells[i][1]; }
            lockT = 0;
            lockSoft = downHeld;
            offX = offY = 0;
            sound(Sfx.LOCK);
            // 锁定时还有格子在可见区上方 → 顶到头了
            for (int[] c : cells) if (py + c[1] < HIDDEN) { gameOver(); return; }
            clearing.clear();
            for (int y = 0; y < ROWS + HIDDEN; y++) {
                boolean full = true;
                for (int x = 0; x < COLS; x++) if (grid[y][x] == 0) { full = false; break; }
                if (full) clearing.add(y);
            }
            if (!clearing.isEmpty()) {
                clearStart = SystemClock.uptimeMillis();
                if (soundOn && sfx != null) sfx.clear(clearing.size());
            } else {
                spawn();
            }
        }

        private void finishClear() {
            int n = clearing.size();
            // 记下每一行要往下滑几格（画面上从原位置缓缓滑下去）
            java.util.Arrays.fill(rowShift, 0);
            float midRow = 0;
            for (int y : clearing) midRow += y;
            midRow = midRow / Math.max(1, n) - HIDDEN + 0.5f;
            for (int y = 0; y < ROWS + HIDDEN; y++) {
                if (clearing.contains(y)) continue;
                int cnt = 0;
                for (int cy : clearing) if (cy > y) cnt++;
                if (cnt > 0 && y + cnt < ROWS + HIDDEN) rowShift[y + cnt] = cnt;
            }
            slideT = 0;
            lockT = 9;   // 行号变了，锁定动画就此结束
            for (int y : clearing) {
                for (int yy = y; yy > 0; yy--) System.arraycopy(grid[yy - 1], 0, grid[yy], 0, COLS);
                java.util.Arrays.fill(grid[0], 0);
            }
            clearing.clear();
            int[] pts = {0, 100, 300, 500, 800};
            int gain = pts[Math.min(n, 4)] * level;
            score += gain;
            scorePulse = 1;
            linesPulse = 1;
            pop(COLS / 2f, midRow, "+" + gain, Color.rgb(255, 213, 79), 1);
            if (n >= 2) {
                String[] word = {"", "", "两行！", "三行！", "四行全消！"};
                pop(COLS / 2f, midRow - 1.3f, word[Math.min(n, 4)], Color.rgb(178, 255, 89), 0.8f);
            }
            lines += n;
            int newLevel = lines / 10 + 1;
            if (newLevel > level) { level = newLevel; levelT = 0; levelPulse = 1; sound(Sfx.LEVEL); }
            if (score > best) best = score;
            spawn();
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
        }

        private void gameOver() {
            state = OVER;
            cardT = -0.3f;   // 先看方块变灰，再弹出结算
            overT = 0;
            leftHeld = rightHeld = downHeld = false;
            if (music != null) music.pause();
            if (score >= best && score > 0) { best = score; newRecord = true; }
            prefs.edit().putInt("best", best).apply();
            sound(Sfx.OVER);
            invalidate();
            kick();
        }

        /** 等级 1 每格 0.9 秒，每升一级快 70ms，最快 0.12 秒。 */
        private long fallInterval() { return Math.max(120, 900 - (level - 1) * 70); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            if (state == PLAY) { state = MENU; cardT = 0; leftHeld = rightHeld = downHeld = false; }
            if (music != null) music.pause();
            prefs.edit().putInt("best", best).apply();
        }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PLAY) {
                state = MENU;
                cardT = 0;
                leftHeld = rightHeld = downHeld = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                invalidate();
                kick();
                return false;
            }
            return true;
        }

        boolean keyDown(int keyCode, int repeat) {
            long now = SystemClock.uptimeMillis();
            boolean menu = state != PLAY;
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (menu) { if (state == MENU && repeat == 0) newGame(); return true; }
                    if (!leftHeld && clearing.isEmpty()) { if (tryMove(-1, 0)) sound(Sfx.MOVE); }
                    if (!leftHeld) { leftHeld = true; leftAt = now; lastShift = now; rightHeld = false; }
                    kick();
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (menu) return true;
                    if (!rightHeld && clearing.isEmpty()) { if (tryMove(1, 0)) sound(Sfx.MOVE); }
                    if (!rightHeld) { rightHeld = true; rightAt = now; lastShift = now; leftHeld = false; }
                    kick();
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (menu) { if (repeat == 0) toggleSound(); return true; }
                    downHeld = true;
                    kick();
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (menu) { if (repeat == 0) toggleMusic(); return true; }
                    if (repeat == 0 && clearing.isEmpty()) rotate();
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_BUTTON_X:
                case KeyEvent.KEYCODE_SPACE:
                    if (repeat > 0) return true;
                    if (state == PLAY) { if (clearing.isEmpty()) rotate(); }
                    else if (state == MENU) {
                        state = PLAY;
                        lastFall = now;
                        sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                        kick();
                    } else newGame();
                    invalidate();
                    return true;
                default:
                    return false;
            }
        }

        boolean keyUp(int keyCode) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_LEFT: leftHeld = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: rightHeld = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: downHeld = false; return true;
                default: return false;
            }
        }

        private void toggleMusic() {
            musicOn = !musicOn;
            prefs.edit().putBoolean("music", musicOn).apply();
            sound(Sfx.CLICK);
            invalidate();
        }

        private void toggleSound() {
            soundOn = !soundOn;
            prefs.edit().putBoolean("sound", soundOn).apply();
            sound(Sfx.CLICK);
            invalidate();
        }

        // ------------------------------------------------------------ 帧循环

        private void kick() {
            if (!frameScheduled) {
                frameScheduled = true;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            kick();   // 开始画面的弹窗也要动起来
        }

        @Override
        protected void onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(this);
            frameScheduled = false;
            if (sfx != null) { sfx.release(); sfx = null; }
            if (music != null) { music.release(); music = null; }
            super.onDetachedFromWindow();
        }

        /** 还有动画没播完：帧循环要继续跑。 */
        private boolean animating() {
            return cardT < 1 || !pops.isEmpty() || levelT < 1.6f || nextT < 0.35f || lockT < 0.32f || slideT < 0.22f
                    || shownScore != score || scorePulse > 0 || linesPulse > 0 || levelPulse > 0
                    || (state == OVER && overT < 1.5f) || rotT < 0.12f || spawnT < 0.2f || trailA > 0
                    || Math.abs(offX) > 0.002f || Math.abs(offY) > 0.002f;
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            // 真实 dt，只用于动画；游戏逻辑仍按 uptimeMillis 计时
            float dt = lastNanos == 0 ? 0.016f : Math.min(0.05f, (frameTimeNanos - lastNanos) / 1e9f);
            lastNanos = frameTimeNanos;
            animate(dt);

            if (state == PLAY) {
                long now = SystemClock.uptimeMillis();
                if (!clearing.isEmpty()) {
                    if (now - clearStart >= CLEAR_MS) finishClear();
                } else {
                    // 按住左右：先等 DAS，再按 ARR 连续移动
                    if (leftHeld && now - leftAt >= DAS && now - lastShift >= ARR) { if (tryMove(-1, 0)) sound(Sfx.MOVE); lastShift = now; }
                    if (rightHeld && now - rightAt >= DAS && now - lastShift >= ARR) { if (tryMove(1, 0)) sound(Sfx.MOVE); lastShift = now; }
                    // 按住下：加速下落，每格 +1 分
                    if (downHeld && now - lastSoft >= SOFT) {
                        lastSoft = now;
                        if (tryMove(0, 1)) { score++; lastFall = now; }
                    }
                    // 重力
                    if (now - lastFall >= fallInterval()) {
                        lastFall = now;
                        tryMove(0, 1);
                    }
                    // 落地后等一小会儿再锁定，给最后调整的机会
                    boolean onGround = !fits(cells, px, py + 1);
                    if (onGround) {
                        if (!landed) { landed = true; landedAt = now; }
                        else if (now - landedAt >= LOCK_DELAY) lockPiece();
                    } else {
                        landed = false;
                    }
                }
            }
            invalidate();
            // 游戏中一直刷新；不在游戏中时等动画播完就停下帧循环，省电
            if (state == PLAY || animating()) kick();
            else lastNanos = 0;
        }

        private static float approach(float v, float target, float step) {
            return v < target ? Math.min(target, v + step) : Math.max(target, v - step);
        }

        private void animate(float dt) {
            // 位置偏移按指数衰减归零 ≈ 80ms 走完（缓出）
            float decay = (float) Math.exp(-dt * 38);
            offX *= decay; offY *= decay;
            if (Math.abs(offX) < 0.002f) offX = 0;
            if (Math.abs(offY) < 0.002f) offY = 0;
            rotT += dt; spawnT += dt; lockT += dt; slideT += dt; nextT += dt; levelT += dt; overT += dt;
            trailA = approach(trailA, state == PLAY && downHeld && !landed && clearing.isEmpty() ? 1 : 0, dt / 0.15f);
            cardT = Math.min(1, cardT + dt / 0.38f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            linesPulse = Math.max(0, linesPulse - dt * 4);
            levelPulse = Math.max(0, levelPulse - dt * 3);
            shownScore += (score - shownScore) * Math.min(1, dt * 8);   // 分数滚动上涨
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            for (java.util.Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static int withAlpha(int color, float a) { return (color & 0x00FFFFFF) | ((int) (255 * clamp01(a)) << 24); }
        private static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        // ------------------------------------------------------------ 绘制

        private float bx, by, cs;   // 棋盘左上角、格子边长

        private void block(Canvas c, float x, float y, float size, int color, int alpha) {
            float p = size * 0.06f, r = size * 0.18f;
            paint.setColor(Color.argb(alpha * 90 / 255, 0, 0, 0));
            rect.set(x + p, y + p + size * 0.06f, x + size - p, y + size - p + size * 0.06f);
            c.drawRoundRect(rect, r, r, paint);
            paint.setColor((color & 0x00FFFFFF) | (alpha << 24));
            rect.set(x + p, y + p, x + size - p, y + size - p);
            c.drawRoundRect(rect, r, r, paint);
            paint.setColor(Color.argb(alpha * 80 / 255, 255, 255, 255));
            rect.set(x + size * 0.2f, y + size * 0.16f, x + size * 0.62f, y + size * 0.34f);
            c.drawRoundRect(rect, size * 0.08f, size * 0.08f, paint);
        }

        private boolean isLockCell(int x, int y) {
            for (int[] lc : lockCells) if (lc[0] == x && lc[1] == y) return true;
            return false;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            long now = SystemClock.uptimeMillis();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h,
                        new int[]{Color.rgb(15, 32, 39), Color.rgb(32, 58, 67), Color.rgb(44, 83, 100)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            cs = h * 0.88f / ROWS;
            bx = (w - cs * COLS) / 2;
            by = (h - cs * ROWS) / 2;

            // 棋盘
            paint.setColor(Color.argb(40, 0, 0, 0));
            rect.set(bx - cs * 0.3f, by - cs * 0.3f, bx + cs * COLS + cs * 0.3f, by + cs * ROWS + cs * 0.3f);
            c.drawRoundRect(rect, cs * 0.5f, cs * 0.5f, paint);
            paint.setColor(Color.argb(20, 255, 255, 255));
            for (int y = 0; y < ROWS; y++)
                for (int x = 0; x < COLS; x++)
                    c.drawCircle(bx + (x + 0.5f) * cs, by + (y + 0.5f) * cs, cs * 0.06f, paint);

            // 锁定时：那几格压扁回弹，整个堆轻轻往下一沉再弹回
            float lp = lockT / 0.32f;
            float lq = lp < 1 ? (float) Math.sin(lp * Math.PI * 2.5f) * (1 - lp) * (1 - lp) : 0;
            float dip = lq * cs * (lockSoft ? 0.1f : 0.05f);
            // 消行动画进度
            float ct = clearing.isEmpty() ? -1 : clamp01((now - clearStart) / (float) CLEAR_MS);
            float slide = slideT < 0.22f ? 1 - easeOutCubic(slideT / 0.22f) : 0;

            c.save();
            c.clipRect(bx - cs * 0.3f, by - cs * 0.3f, bx + cs * COLS + cs * 0.3f, by + cs * ROWS + cs * 0.3f);
            for (int y = HIDDEN; y < ROWS + HIDDEN; y++) {
                boolean clr = ct >= 0 && clearing.contains(y);
                float rowY = by + (y - HIDDEN - rowShift[y] * slide) * cs + dip;
                // 游戏结束：从最下面一行开始依次变灰
                float grey = state == OVER ? clamp01((overT - (ROWS + HIDDEN - 1 - y) * 0.03f) / 0.3f) : 0;
                if (clr) {   // 要消掉的行：先亮起一道白光
                    paint.setColor(Color.argb((int) (110 * (1 - ct)), 255, 255, 255));
                    rect.set(bx, rowY, bx + cs * COLS, rowY + cs);
                    c.drawRoundRect(rect, cs * 0.2f, cs * 0.2f, paint);
                }
                for (int x = 0; x < COLS; x++) {
                    int v = grid[y][x];
                    if (v == 0) continue;
                    int col = COLORS[v - 1];
                    float cellX = bx + x * cs;
                    if (clr) {
                        // 先渐渐变白，再从中间往两边依次缩小淡出
                        int wcol = mix(col, Color.WHITE, easeOutCubic(clamp01(ct / 0.35f)));
                        float d = Math.abs(x + 0.5f - COLS / 2f) / (COLS / 2f) * 0.25f;
                        float p = clamp01((ct - 0.3f - d) / 0.45f);
                        float k = 1 - easeInCubic(p);
                        if (k <= 0.02f) continue;
                        float sz = cs * k;
                        block(c, cellX + (cs - sz) / 2, rowY + (cs - sz) / 2, sz, wcol, (int) (255 * (1 - p * 0.6f)));
                        continue;
                    }
                    if (grey > 0) col = mix(col, Color.rgb(96, 110, 120), easeInOutCubic(grey));
                    if (lq != 0 && isLockCell(x, y)) {
                        // 锁定的那几格：底边不动，压扁再弹回，并稍微亮一下
                        c.save();
                        c.scale(1 + lq * 0.12f, 1 - lq * 0.2f, cellX + cs / 2, rowY + cs);
                        block(c, cellX, rowY, cs, mix(col, Color.WHITE, Math.max(0, lq) * 0.35f), 255);
                        c.restore();
                    } else {
                        block(c, cellX, rowY, cs, col, 255);
                    }
                }
            }
            c.restore();

            if ((state == PLAY || state == MENU) && clearing.isEmpty()) {
                int n = BOX[type];
                // 旋转：从上一个朝向转过来（easeOutBack 稍微转过头再回正）
                float rot = rotT < 0.1f ? -90 * (1 - easeOutBack(rotT / 0.1f)) : 0;
                // 影子：落点提示（跟着左右滑动、旋转）
                int gy = ghostY();
                float gcx = bx + (px + offX + n / 2f) * cs, gcy = by + (gy - HIDDEN + n / 2f) * cs;
                c.save();
                if (rot != 0) c.rotate(rot, gcx, gcy);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cs * 0.06f);
                paint.setColor((COLORS[type] & 0x00FFFFFF) | ((int) (150 * clamp01(spawnT / 0.2f)) << 24));
                for (int[] cc : cells) {
                    int y = gy + cc[1] - HIDDEN;
                    if (y < 0) continue;
                    float gx = bx + (px + cc[0] + offX) * cs;
                    rect.set(gx + cs * 0.12f, by + y * cs + cs * 0.12f, gx + cs - cs * 0.12f, by + (y + 1) * cs - cs * 0.12f);
                    c.drawRoundRect(rect, cs * 0.16f, cs * 0.16f, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                c.restore();

                // 当前方块：位置缓动 + 旋转缓动 + 出现时弹出
                float pcx = bx + (px + offX + n / 2f) * cs, pcy = by + (py + offY - HIDDEN + n / 2f) * cs;
                float ks = spawnT < 0.2f ? 0.7f + 0.3f * easeOutBack(spawnT / 0.2f) : 1;
                // 按住加速：后面拖两道淡淡的残影
                if (trailA > 0.01f) {
                    for (int i = 1; i <= 2; i++) {
                        int a = (int) (70 * trailA / i);
                        for (int[] cc : cells) {
                            float y = py + cc[1] - HIDDEN + offY - i * 0.45f;
                            if (py + cc[1] < HIDDEN) continue;
                            block(c, bx + (px + cc[0] + offX) * cs, by + y * cs, cs, COLORS[type], a);
                        }
                    }
                }
                c.save();
                if (rot != 0) c.rotate(rot, pcx, pcy);
                if (ks != 1) c.scale(ks, ks, pcx, pcy);
                for (int[] cc : cells) {
                    int y = py + cc[1] - HIDDEN;
                    if (y < 0) continue;
                    block(c, bx + (px + cc[0] + offX) * cs, by + (y + offY) * cs, cs, COLORS[type], 255);
                }
                c.restore();
            }

            drawPops(c);
            if (levelT < 1.6f) {   // 升级横幅：easeOutBack 弹出，停一会儿再淡出
                float k = easeOutBack(Math.min(1, levelT / 0.35f));
                float a = levelT < 1.2f ? 1 : 1 - (levelT - 1.2f) / 0.4f;
                float cx = bx + cs * COLS / 2f, cy = by + cs * ROWS * 0.36f;
                c.save();
                c.scale(k, k, cx, cy);
                paint.setColor(Color.argb((int) (200 * a), 22, 38, 46));
                rect.set(cx - cs * 4.6f, cy - cs * 1.1f, cx + cs * 4.6f, cy + cs * 1.1f);
                c.drawRoundRect(rect, cs * 1.1f, cs * 1.1f, paint);
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(cs * 1.15f);
                text.setColor(withAlpha(Color.rgb(178, 255, 89), a));
                c.drawText("升级！第 " + level + " 级", cx, cy + cs * 0.4f, text);
                c.restore();
            }

            drawSide(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawPops(Canvas c) {
            text.setTextAlign(Paint.Align.CENTER);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float x = bx + p.x * cs, y = by + (p.y - 2.2f * easeOutCubic(t)) * cs;
                float a = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
                text.setTextSize(cs * 1.3f * p.size);
                c.save();
                c.scale(k, k, x, y);
                text.setColor(Color.argb((int) (160 * a), 0, 0, 0));
                c.drawText(p.s, x + cs * 0.06f, y + cs * 0.08f, text);
                text.setColor(withAlpha(p.color, a));
                c.drawText(p.s, x, y, text);
                c.restore();
            }
        }

        /** 固定宽度的胶囊，文字靠左、数字等宽，数值变化时不伸缩也不挪动；k = 缩放（弹一下）。 */
        private void pill(Canvas c, float cx, float cy, String label, String value, float size, int fg, float k) {
            float pw = size * 6.2f, ph = size * 2.6f;
            c.save();
            if (k != 1) c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(36, 255, 255, 255));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, size * 0.7f, size * 0.7f, paint);
            float lx = cx - pw / 2 + size * 0.75f;
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(size * 0.62f);
            text.setColor(Color.argb(170, 255, 255, 255));
            c.drawText(label, lx, cy - size * 0.35f, text);
            text.setTextSize(size);
            text.setColor(fg);
            c.drawText(value, lx, cy + size * 0.85f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private static float pulse(float p) { return 1 + 0.08f * (float) Math.sin(p * Math.PI); }

        private void drawSide(Canvas c, int w, int h) {
            float size = h * 0.045f;
            float lx = bx / 2;
            pill(c, lx, h * 0.20f, "得分", String.valueOf(Math.round(shownScore)), size, Color.WHITE, pulse(scorePulse));
            pill(c, lx, h * 0.38f, "最高", String.valueOf(best), size, Color.rgb(255, 213, 79), 1);
            pill(c, lx, h * 0.56f, "消行", String.valueOf(lines), size, Color.WHITE, pulse(linesPulse));
            pill(c, lx, h * 0.74f, "等级", String.valueOf(level), size, Color.rgb(178, 255, 89), pulse(levelPulse));

            // 右侧：下一个 + 操作说明
            float rx = bx + cs * COLS + (w - bx - cs * COLS) / 2;
            float box = cs * 4.6f;
            paint.setColor(Color.argb(36, 255, 255, 255));
            rect.set(rx - box / 2, h * 0.14f, rx + box / 2, h * 0.14f + box);
            c.drawRoundRect(rect, size * 0.7f, size * 0.7f, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(size * 0.62f);
            text.setColor(Color.argb(170, 255, 255, 255));
            c.drawText("下一个", rx, h * 0.14f + size * 1.0f, text);
            int n = BOX[next];
            float pcs = cs * 0.9f;
            float minY = 9, maxY = -1;
            for (int[] cc : SHAPES[next]) { minY = Math.min(minY, cc[1]); maxY = Math.max(maxY, cc[1]); }
            float ox = rx - n * pcs / 2, oy = h * 0.14f + box * 0.58f - (minY + maxY + 1) * pcs / 2;
            // 换了新的“下一个”：easeOutBack 弹出 + 淡入
            float nk = nextT < 0.35f ? easeOutBack(nextT / 0.35f) : 1;
            int na = (int) (255 * clamp01(nextT / 0.15f));
            c.save();
            c.scale(nk, nk, rx, h * 0.14f + box * 0.58f);
            for (int[] cc : SHAPES[next]) block(c, ox + cc[0] * pcs, oy + cc[1] * pcs, pcs, COLORS[next], na);
            c.restore();

            text.setTextSize(size * 0.6f);
            text.setColor(Color.argb(170, 255, 255, 255));
            String[] help = {"◀ ▶  移动", "▲ / OK  旋转", "▼  按住加速", "返回  菜单"};
            for (int i = 0; i < help.length; i++) c.drawText(help[i], rx, h * 0.62f + i * size * 1.25f, text);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            // 遮罩淡入；卡片从下方升起，同时 0.6 → 1 easeOutBack 放大
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.46f, ch = h * 0.5f, cx = w / 2f, cy = h * 0.52f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 22, 38, 46));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);

            String title, sub = null, l1 = null, hint;
            int titleColor = Color.rgb(178, 255, 89);
            if (state == TITLE) {
                title = "落方块"; sub = "把一整行填满就能消掉它！"; hint = "按 OK 键开始";
                l1 = "◀ ▶ 移动 · ▲ 或 OK 旋转 · ▼ 按住加速";
            } else if (state == MENU) {
                title = "暂停"; titleColor = Color.rgb(255, 213, 79); hint = "按 OK 键继续";
                l1 = "◀ 重新开始一局　　再按 返回 退出";
            } else {
                title = "差一点点！"; titleColor = Color.rgb(255, 213, 79); sub = score + " 分 · 消了 " + lines + " 行"; hint = "真棒，按 OK 再来一次吧！";
            }
            text.setColor(titleColor);
            text.setTextSize(h * (state == TITLE ? 0.10f : 0.075f));
            c.drawText(title, cx, y + ch * 0.24f, text);
            if (sub != null) {
                text.setColor(state == TITLE ? Color.WHITE : Color.rgb(255, 213, 79));
                text.setTextSize(h * (state == TITLE ? 0.035f : 0.045f));
                c.drawText(sub, cx, y + ch * 0.38f, text);
            }
            if (state == OVER && newRecord) {
                // “新纪录！”比卡片晚一点弹出
                float kr = easeOutBack(clamp01((cardT - 0.35f) / 0.6f));
                text.setTextSize(h * 0.03f);
                text.setColor(Color.rgb(255, 87, 34));
                c.save();
                c.scale(kr, kr, cx, y + ch * 0.48f - h * 0.01f);
                c.drawText("新纪录！", cx, y + ch * 0.48f, text);
                c.restore();
            }
            text.setColor(Color.argb(200, 255, 255, 255));
            text.setTextSize(h * 0.03f);
            if (l1 != null) c.drawText(l1, cx, y + ch * 0.52f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"),
                    cx, y + ch * 0.64f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.84f, text);
            c.restore();
        }
    }
}
