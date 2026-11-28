package com.jack.tv2048;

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
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * 电视遥控器版 2048。
 * 方向键滑动；OK 键撤销一步（最多连续 5 步）；返回键打开菜单，菜单里再按返回退出。
 * 自动存档，下次打开接着玩。
 */
public class Game2048Activity extends Activity {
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
        if (game.key(keyCode, event.getRepeatCount())) return true;
        return super.onKeyDown(keyCode, event);
    }

    // ---- 手柄：把十字键（HAT）和左摇杆转成方向键按下/抬起，保证不依赖系统的自动转换 ----
    private int padDir = -1;   // 0 上 1 右 2 下 3 左
    private static final int[] PAD_KEYS = {
            android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
            android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
        if ((e.getSource() & android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK
                && e.getAction() == android.view.MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(android.view.MotionEvent.AXIS_HAT_X);
            float y = e.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) {
                x = e.getAxisValue(android.view.MotionEvent.AXIS_X);
                y = e.getAxisValue(android.view.MotionEvent.AXIS_Y);
            }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f)
                dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) {
                if (padDir >= 0) onKeyUp(PAD_KEYS[padDir],
                        new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, PAD_KEYS[padDir]));
                if (dir >= 0) onKeyDown(PAD_KEYS[dir],
                        new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, PAD_KEYS[dir]));
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }


    static class GameView extends View implements Choreographer.FrameCallback {
        private static final int N = 4;
        private static final int TITLE = 0, PLAY = 1, MENU = 2, WIN = 3, OVER = 4;
        private static final long SLIDE_MS = 120, MERGE_MS = 170, NEW_MS = 200;   // 滑动 / 合并弹跳 / 新方块弹出
        private static final float CARD_IN = 0.38f, CARD_OUT = 0.22f;              // 卡片弹出 / 收起时长（秒）
        private static final int MAX_UNDO = 5;

        static final class Slide { int value, fr, fc, tr, tc; }
        static final class Pop { float age, life; String s; }                      // 「+N」飘字

        private int[][] grid = new int[N][N];
        private final boolean[][] merged = new boolean[N][N];
        private final int[][] spawnAt = new int[N][N];   // 新方块在 animStart 之后多少毫秒开始弹出，-1 表示不是新方块
        private final ArrayList<Slide> slides = new ArrayList<>();
        private final ArrayDeque<int[]> undo = new ArrayDeque<>();   // 每项：16 个格子 + 分数
        private long animStart;
        private int gained;                                          // 本步得分，用来飘「+N」
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;

        private int state;
        private int score, best;
        private boolean keepPlaying;      // 拼出 2048 后选择继续
        private boolean restored;         // 刚恢复存档，显示一下提示
        private long restoredAt;
        private Shader bg;
        private int bgH = -1;

        // ---- 动画 ----
        private boolean frameScheduled, introPending;
        private long lastFrame;
        private final ArrayList<Pop> pops = new ArrayList<>();
        private float cardT, cardAge, outT = 1, undoT = 1, scorePulse, bestPulse, shownScore;
        private int cardKind = TITLE, cardScore;
        private boolean cardCanUndo;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("g2048", Context.MODE_PRIVATE);
            best = prefs.getInt("best", 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字：分数变化时 HUD 不晃
            setFocusable(true);
            clearSpawn();
            if (loadSave()) {
                state = PLAY;
                restored = true;
                restoredAt = SystemClock.uptimeMillis();
                // 恢复存档：方块从左上到右下依次弹出来（等第一帧再开始计时）
                for (int r = 0; r < N; r++)
                    for (int c = 0; c < N; c++)
                        if (grid[r][c] != 0) spawnAt[r][c] = (r + c) * 45;
                introPending = true;
            } else {
                clearBoard();
                state = TITLE;
                cardKind = TITLE;
                cardT = 0;
            }
            shownScore = score;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (state == PLAY && musicOn && music != null) music.restart();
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

        // ------------------------------------------------------------ 帧循环（有动画时才按屏幕刷新率画，静止时不耗电）

        private void kick() {
            if (!frameScheduled) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            if (introPending) { introPending = false; animStart = SystemClock.uptimeMillis(); }
            update(dt);
            invalidate();
            if (busy()) kick();
            else lastFrame = 0;
        }

        private boolean busy() {
            long now = SystemClock.uptimeMillis();
            return (animStart != 0 && now - animStart < 1200) || !pops.isEmpty() || shownScore != score
                    || scorePulse > 0 || bestPulse > 0 || (state != PLAY && cardT < 1) || outT < 1 || undoT < 1
                    || (restored && now - restoredAt < 2900);
        }

        private void update(float dt) {
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            scorePulse = Math.max(0, scorePulse - dt * 4);
            bestPulse = Math.max(0, bestPulse - dt * 2.5f);
            if (state != PLAY) {   // 收起时停在当时的弹出进度
                cardT = Math.min(1, cardT + dt / CARD_IN);
                cardAge += dt;
            }
            outT = Math.min(1, outT + dt / CARD_OUT);
            undoT = Math.min(1, undoT + dt / 0.24f);
        }

        /** 弹出一张卡片；delay 秒后才开始弹（先让玩家看清最后一步）。 */
        private void showCard(int kind, float delay) {
            cardKind = kind;
            cardT = -delay / CARD_IN;
            cardAge = -delay;
            cardScore = score;
            cardCanUndo = !undo.isEmpty();
            outT = 1;
        }

        /** 卡片收起（缩小下沉 + 淡出）。 */
        private void hideCard() {
            outT = 0;
        }

        // ------------------------------------------------------------ 存档

        private boolean loadSave() {
            String s = prefs.getString("board", null);
            if (s == null) return false;
            String[] parts = s.split(",");
            if (parts.length != N * N) return false;
            try {
                for (int i = 0; i < N * N; i++) grid[i / N][i % N] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                return false;
            }
            score = prefs.getInt("score", 0);
            keepPlaying = prefs.getBoolean("keep", false);
            return true;
        }

        private void save() {
            SharedPreferences.Editor e = prefs.edit();
            if (state == PLAY || state == MENU || state == WIN) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < N * N; i++) { if (i > 0) sb.append(','); sb.append(grid[i / N][i % N]); }
                e.putString("board", sb.toString()).putInt("score", score).putBoolean("keep", keepPlaying);
            } else {
                e.remove("board");
            }
            e.putInt("best", best).apply();
        }

        void onLeave() {
            finishAnim();
            if (music != null) music.pause();
            save();
            lastFrame = 0;
        }

        // ------------------------------------------------------------ 规则

        private void clearSpawn() {
            for (int[] row : spawnAt) java.util.Arrays.fill(row, -1);
        }

        private void clearBoard() {
            for (int[] row : grid) java.util.Arrays.fill(row, 0);
            score = 0;
            keepPlaying = false;
            undo.clear();
            slides.clear();
        }

        private void newGame() {
            if (state != PLAY) hideCard();
            clearBoard();
            clearSpawn();
            for (boolean[] m : merged) java.util.Arrays.fill(m, false);
            addRandom(0);
            addRandom(80);          // 第二块晚一点弹出来
            animStart = SystemClock.uptimeMillis();
            shownScore = 0;
            pops.clear();
            undoT = 1;
            restored = false;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            save();
        }

        /** delayMs：这块新方块在 animStart 之后多久开始弹出。 */
        private void addRandom(int delayMs) {
            int empty = 0;
            for (int[] row : grid) for (int v : row) if (v == 0) empty++;
            if (empty == 0) return;
            int pick = random.nextInt(empty);
            for (int r = 0; r < N; r++)
                for (int c = 0; c < N; c++)
                    if (grid[r][c] == 0 && pick-- == 0) {
                        grid[r][c] = random.nextInt(10) == 0 ? 4 : 2;
                        spawnAt[r][c] = delayMs;
                        return;
                    }
        }

        private int[] snapshot() {
            int[] s = new int[N * N + 1];
            for (int i = 0; i < N * N; i++) s[i] = grid[i / N][i % N];
            s[N * N] = score;
            return s;
        }

        /** dir：0 上 1 右 2 下 3 左。返回是否有方块动了。 */
        private boolean move(int dir) {
            int[] before = snapshot();
            int[][] out = new int[N][N];
            for (boolean[] m : merged) java.util.Arrays.fill(m, false);
            slides.clear();
            gained = 0;
            boolean moved = false;
            int maxMerge = 0;

            for (int line = 0; line < N; line++) {
                // 这一行/列从「前方」往后的四个格子坐标
                int[] rs = new int[N], cs = new int[N];
                for (int k = 0; k < N; k++) {
                    switch (dir) {
                        case 0: rs[k] = k;         cs[k] = line;      break;
                        case 1: rs[k] = line;      cs[k] = N - 1 - k; break;
                        case 2: rs[k] = N - 1 - k; cs[k] = line;      break;
                        default: rs[k] = line;     cs[k] = k;         break;
                    }
                }
                int write = 0, prev = -1;
                for (int k = 0; k < N; k++) {
                    int v = grid[rs[k]][cs[k]];
                    if (v == 0) continue;
                    Slide s = new Slide();
                    s.value = v; s.fr = rs[k]; s.fc = cs[k];
                    if (prev >= 0 && out[rs[prev]][cs[prev]] == v && !merged[rs[prev]][cs[prev]]) {
                        out[rs[prev]][cs[prev]] = v * 2;
                        merged[rs[prev]][cs[prev]] = true;
                        gained += v * 2;
                        maxMerge = Math.max(maxMerge, v * 2);
                        s.tr = rs[prev]; s.tc = cs[prev];
                        moved = true;
                    } else {
                        out[rs[write]][cs[write]] = v;
                        s.tr = rs[write]; s.tc = cs[write];
                        if (write != k) moved = true;
                        prev = write;
                        write++;
                    }
                    slides.add(s);
                }
            }
            if (!moved) { slides.clear(); return false; }

            undo.push(before);
            while (undo.size() > MAX_UNDO) undo.removeLast();
            grid = out;
            score += gained;
            if (score > best) { best = score; bestPulse = 1; }
            clearSpawn();
            addRandom((int) SLIDE_MS);   // 滑完再弹出新方块
            animStart = SystemClock.uptimeMillis();
            restored = false;
            undoT = 1;
            if (gained > 0) {
                Pop p = new Pop();
                p.s = "+" + gained; p.life = 0.8f;
                pops.add(p);
                scorePulse = 1;
            }

            if (maxMerge > 0) { if (soundOn && sfx != null) sfx.merge(maxMerge); }
            else sound(Sfx.MOVE);

            if (!keepPlaying && maxTile() >= 2048) {
                state = WIN;
                if (music != null) music.pause();
                sound(Sfx.WIN);
                showCard(WIN, 0.35f);
            } else if (!canMove()) {
                state = OVER;
                if (music != null) music.pause();
                sound(Sfx.OVER);
                showCard(OVER, 0.4f);
            }
            save();
            invalidate();
            return true;
        }

        private int maxTile() {
            int m = 0;
            for (int[] row : grid) for (int v : row) m = Math.max(m, v);
            return m;
        }

        private boolean canMove() {
            for (int r = 0; r < N; r++)
                for (int c = 0; c < N; c++) {
                    if (grid[r][c] == 0) return true;
                    if (c + 1 < N && grid[r][c] == grid[r][c + 1]) return true;
                    if (r + 1 < N && grid[r][c] == grid[r + 1][c]) return true;
                }
            return false;
        }

        private void doUndo() {
            if (undo.isEmpty()) return;
            finishAnim();
            int[] s = undo.pop();
            for (int i = 0; i < N * N; i++) grid[i / N][i % N] = s[i];
            score = s[N * N];
            for (boolean[] m : merged) java.util.Arrays.fill(m, false);
            clearSpawn();
            undoT = 0;   // 所有方块轻轻缩一下再弹回来，表示「退回去了」
            if (state == OVER) {
                state = PLAY;
                hideCard();
                if (musicOn && music != null) music.resume();
            }
            sound(Sfx.UNDO);
            save();
            invalidate();
        }

        /** 新的一步来了：把还没播完的动画直接跳到结尾，不挡输入。 */
        private void finishAnim() { animStart = 0; slides.clear(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 按键

        /** 返回 true 表示要退出。 */
        boolean back() {
            kick();
            switch (state) {
                case PLAY:
                    finishAnim();
                    state = MENU;
                    showCard(MENU, 0);
                    if (music != null) music.pause();
                    sound(Sfx.CLICK);
                    invalidate();
                    return false;
                case MENU:
                    state = PLAY;   // 先恢复成 PLAY 再存档，保证这一局留着
                    save();
                    return true;
                default:
                    return true;
            }
        }

        boolean key(int keyCode, int repeat) {
            kick();
            int dir = -1;
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP: dir = 0; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: dir = 1; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: dir = 2; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: dir = 3; break;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_SPACE:
                    if (repeat == 0) ok();
                    return true;
                default:
                    return false;
            }
            if (repeat > 0 && state != PLAY) return true;
            switch (state) {
                case PLAY:
                    finishAnim();
                    move(dir);
                    break;
                case TITLE:
                case MENU:
                    if (dir == 0) toggleMusic();
                    else if (dir == 2) toggleSound();
                    else if (dir == 3 && state == MENU) newGame();
                    break;
                case OVER:
                    if (dir == 3) doUndo();
                    else if (dir == 0) toggleMusic();
                    else if (dir == 2) toggleSound();
                    break;
            }
            return true;
        }

        private void ok() {
            switch (state) {
                case TITLE:
                    newGame();
                    break;
                case OVER:
                    // 结算卡片还没弹出来时先让它出来，避免连按 OK（撤销）时误开新局
                    if (cardT < 0.15f) { if (cardT < 0) { cardT = 0; cardAge = 0; } }
                    else newGame();
                    break;
                case PLAY:
                    doUndo();
                    break;
                case MENU:
                    state = PLAY;
                    hideCard();
                    sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                    break;
                case WIN:
                    if (cardT < 0.15f) { if (cardT < 0) { cardT = 0; cardAge = 0; } break; }
                    keepPlaying = true;
                    state = PLAY;
                    hideCard();
                    sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                    save();
                    break;
            }
            invalidate();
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

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : (t > 1 ? 1 : t); }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        /** 合并弹跳：快速鼓到最大，再缓缓落回 0。 */
        private static float bump(float t) {
            return t < 0.35f ? easeOutCubic(t / 0.35f) : 1 - easeInOutCubic((t - 0.35f) / 0.65f);
        }

        private static int withAlpha(int col, float a) {
            return (col & 0x00FFFFFF) | ((int) (Color.alpha(col) * clamp01(a)) << 24);
        }

        // ------------------------------------------------------------ 绘制

        private static int tileColor(int v) {
            switch (v) {
                case 2: return Color.rgb(236, 239, 241);
                case 4: return Color.rgb(255, 224, 178);
                case 8: return Color.rgb(255, 183, 77);
                case 16: return Color.rgb(255, 138, 101);
                case 32: return Color.rgb(240, 98, 146);
                case 64: return Color.rgb(239, 83, 80);
                case 128: return Color.rgb(255, 213, 79);
                case 256: return Color.rgb(255, 202, 40);
                case 512: return Color.rgb(174, 213, 129);
                case 1024: return Color.rgb(77, 208, 225);
                case 2048: return Color.rgb(179, 136, 255);
                default: return Color.rgb(124, 77, 255);
            }
        }

        private static int textColor(int v) {
            return (v <= 4 || v == 128 || v == 256 || v == 512) ? Color.rgb(55, 71, 79) : Color.WHITE;
        }

        private float boardX, boardY, cell, gap;

        private float cellX(float c) { return boardX + gap + c * (cell + gap); }
        private float cellY(float r) { return boardY + gap + r * (cell + gap); }

        private void drawTile(Canvas canvas, float x, float y, float size, int v, float a) {
            float rad = size * 0.12f;
            paint.setColor(Color.argb((int) (70 * a), 0, 0, 0));
            rect.set(x, y + size * 0.04f, x + size, y + size + size * 0.04f);
            canvas.drawRoundRect(rect, rad, rad, paint);
            paint.setColor(withAlpha(tileColor(v), a));
            rect.set(x, y, x + size, y + size);
            canvas.drawRoundRect(rect, rad, rad, paint);
            String s = String.valueOf(v);
            float ts = s.length() <= 2 ? 0.46f : s.length() == 3 ? 0.38f : s.length() == 4 ? 0.30f : 0.24f;
            text.setTextSize(size * ts);
            text.setColor(withAlpha(textColor(v), a));
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(s, x + size / 2, y + size / 2 + size * ts * 0.36f, text);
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

            float side = Math.min(w * 0.9f, h * 0.78f);
            boardX = (w - side) / 2;
            boardY = h * 0.15f + (h * 0.83f - side) / 2;
            gap = side * 0.03f;
            cell = (side - gap * (N + 1)) / N;

            paint.setColor(Color.argb(34, 255, 255, 255));
            rect.set(boardX, boardY, boardX + side, boardY + side);
            c.drawRoundRect(rect, side * 0.04f, side * 0.04f, paint);
            paint.setColor(Color.argb(22, 255, 255, 255));
            for (int r = 0; r < N; r++)
                for (int col = 0; col < N; col++) {
                    rect.set(cellX(col), cellY(r), cellX(col) + cell, cellY(r) + cell);
                    c.drawRoundRect(rect, cell * 0.12f, cell * 0.12f, paint);
                }

            float el = animStart == 0 || introPending ? (introPending ? -1 : 1e9f) : now - animStart;
            if (!slides.isEmpty() && el >= 0 && el < SLIDE_MS) {
                // 滑动阶段：旧方块从原来的格子缓出滑到新格子（合并的两块滑进同一格）
                float t = easeOutCubic(el / SLIDE_MS);
                for (Slide s : slides) {
                    float x = cellX(s.fc + (s.tc - s.fc) * t), y = cellY(s.fr + (s.tr - s.fr) * t);
                    drawTile(c, x, y, cell, s.value, 1);
                }
            } else {
                // 落定：合并的格子 1.0 → 1.15 → 1.0 弹一下，新方块从 0.3 带回弹地弹出来并淡入
                for (int r = 0; r < N; r++)
                    for (int col = 0; col < N; col++) {
                        int v = grid[r][col];
                        if (v == 0) continue;
                        float scale = 1, a = 1;
                        int sa = spawnAt[r][col];
                        if (sa >= 0) {
                            float lt = (el - sa) / NEW_MS;
                            if (lt <= 0) continue;   // 还没轮到它出场
                            if (lt < 1) { scale = 0.3f + 0.7f * easeOutBack(lt); a = Math.min(1, lt * 2.5f); }
                        } else if (merged[r][col] && !slides.isEmpty()) {
                            float lt = (el - SLIDE_MS) / MERGE_MS;
                            if (lt >= 0 && lt < 1) scale = 1 + 0.15f * bump(lt);
                        }
                        if (undoT < 1) {
                            scale *= 0.86f + 0.14f * easeOutBack(undoT);
                            a *= 0.35f + 0.65f * easeOutCubic(undoT);
                        }
                        float size = cell * scale, off = (cell - size) / 2;
                        if (size > 1) drawTile(c, cellX(col) + off, cellY(r) + off, size, v, a);
                    }
            }

            drawHud(c, w, h, now);
            if (state != PLAY) {
                if (cardT > 0) drawCard(c, w, h, cardKind, cardT, 0);
            } else if (outT < 1 && cardT > 0) {
                drawCard(c, w, h, cardKind, cardT, outT);
            }
        }

        private float pw(String s, float size) {
            text.setTextSize(size);
            return text.measureText(s) + size * 1.4f;
        }

        /** pwFixed > 0 时用固定宽度、文字靠左，数字变化时胶囊不跟着伸缩；k 是整体缩放（弹一下用）。 */
        private void pill(Canvas c, float cx, float cy, String s, float size, int fill, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(s) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(fill);
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(s, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            } else {
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(s, cx, cy + size * 0.36f, text);
            }
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void drawHud(Canvas c, int w, int h, long now) {
            float size = h * 0.04f, cy = h * 0.075f;
            String sc = "得分 " + Math.round(shownScore), be = "最高 " + best;
            // 宽度按「最多 5 位数」固定（数字用等宽字形），分数滚动时胶囊不晃
            float wa = Math.max(pw("得分 88888", size), pw(sc, size));
            float wb = Math.max(pw("最高 88888", size), pw(be, size));
            float left = w * 0.04f, right = w * 0.96f;
            int fill = Color.argb(40, 255, 255, 255);
            pill(c, left + wa / 2, cy, sc, size, fill, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, right - wb / 2, cy, be, size, fill, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(bestPulse * Math.PI), wb);
            // 本步得分：弹出 → 减速上浮 → 淡出
            text.setTextAlign(Paint.Align.CENTER);
            for (Pop p : pops) {
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float x = left + wa / 2, y = cy + size * 2.2f - easeOutCubic(t) * size * 1.6f;
                float a = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
                text.setTextSize(size * 0.9f);
                text.setColor(withAlpha(Color.rgb(178, 255, 89), a));
                c.save();
                c.scale(k, k, x, y);
                c.drawText(p.s, x, y, text);
                c.restore();
            }
            // 中间的提示：「已恢复上一局」显示一会儿后淡出，换成操作说明淡入
            text.setTextSize(size * 0.75f);
            long rt = now - restoredAt;
            String hint;
            float ha;
            if (restored && rt < 2500) {
                hint = "已恢复上一局，接着玩吧";
                ha = rt > 2100 ? 1 - (rt - 2100) / 400f : Math.min(1, rt / 300f);
            } else {
                hint = "方向键移动 · OK 撤销" + (undo.isEmpty() ? "" : "（还能撤 " + undo.size() + " 步）") + " · 返回 菜单";
                ha = restored ? clamp01((rt - 2500) / 300f) : 1;
            }
            text.setColor(withAlpha(Color.argb(170, 255, 255, 255), ha));
            c.drawText(hint, w / 2f, cy + size * 0.3f, text);
        }

        /** t：弹出进度（easeOutBack，从下方带回弹弹上来）；out：收起进度（缩小下沉 + 淡出）。 */
        private void drawCard(Canvas c, int w, int h, int kind, float t, float out) {
            float o = easeInCubic(out);
            float vis = Math.min(1, Math.max(0, t) * 1.5f) * (1 - easeOutCubic(out));
            paint.setColor(Color.argb((int) (120 * vis), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(clamp01(t));
            float cw = w * 0.46f, ch = h * 0.52f, cx = w / 2f, cy = h * 0.55f, rad = h * 0.04f;
            int save = c.save();
            c.translate(0, (1 - e) * h * 0.12f + o * h * 0.05f);
            float k = (0.6f + 0.4f * e) * (1 - 0.12f * o);
            c.scale(k, k, cx, cy);
            if (out > 0) c.saveLayerAlpha(cx - cw / 2 - 4, cy - ch / 2 - 4, cx + cw / 2 + 4, cy + ch / 2 + 4,
                    (int) (255 * (1 - o)));
            paint.setColor(Color.argb(240, 22, 38, 46));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);

            String title, sub = null, l1, l2 = null, hint;
            int titleColor = Color.rgb(178, 255, 89);
            switch (kind) {
                case TITLE:
                    title = "2048"; sub = "把相同的数字合在一起，拼出 2048！";
                    l1 = "方向键滑动所有方块 · 走错了按 OK 撤销"; hint = "按 OK 键开始"; break;
                case MENU:
                    title = "菜单"; titleColor = Color.rgb(255, 213, 79);
                    l1 = "◀ 重新开始一局"; l2 = "再按 返回 退出（会自动存档）"; hint = "按 OK 键继续"; break;
                case WIN:
                    title = "拼出 2048 啦！"; sub = "得分 " + cardScore;
                    l1 = "太厉害了！还能挑战 4096 哦"; hint = "按 OK 键继续玩"; break;
                default:
                    title = "差一点点！"; titleColor = Color.rgb(255, 213, 79); sub = "得分 " + cardScore;
                    l1 = cardCanUndo ? "◀ 撤销一步，再想想办法" : null; hint = "真棒，按 OK 再来一次吧！"; break;
            }
            // 标题：卡片落定后再轻轻弹一下（拼出 2048 时更明显）
            float tk = 1;
            if (kind == WIN || kind == TITLE) {
                float lt = clamp01((cardAge - 0.25f) / 0.45f);
                tk = 1 + (kind == WIN ? 0.12f : 0.06f) * (float) Math.sin(lt * Math.PI);
            }
            text.setColor(titleColor);
            text.setTextSize(h * (kind == TITLE ? 0.11f : 0.07f));
            float ty = y + ch * 0.22f;
            c.save();
            c.scale(tk, tk, cx, ty - h * 0.03f);
            c.drawText(title, cx, ty, text);
            c.restore();
            if (sub != null) {
                text.setColor(kind == TITLE ? Color.WHITE : Color.rgb(255, 213, 79));
                text.setTextSize(h * (kind == TITLE ? 0.035f : 0.055f));
                c.drawText(sub, cx, y + ch * 0.36f, text);
            }
            text.setColor(Color.argb(200, 255, 255, 255));
            text.setTextSize(h * 0.03f);
            if (l1 != null) c.drawText(l1, cx, y + ch * 0.49f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.57f, text);
            if (kind != WIN)
                c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"),
                        cx, y + ch * 0.67f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.85f, text);
            c.restoreToCount(save);
        }
    }
}
