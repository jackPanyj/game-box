package com.jack.tvsnake;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.Random;

/**
 * 电视遥控器版贪吃蛇（软糖绘本画风）。
 * 开始画面：确认键（OK / Enter / 手柄 A）开始。
 * 游戏中：方向键转弯，确认键暂停；返回键暂停，暂停卡片上再按返回退出。
 * 为小朋友放宽：场地边缘可以钻过去，从对面出来；只有咬到自己才结束。
 * 宝宝模式（KidCare.baby()）：走得慢；咬到自己不会结束，只是晕一下、掉几节尾巴，
 * 晕完自动拐开继续玩。最高分单独记。
 */
public class SnakeActivity extends Activity {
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
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Tune.key(event)) return true;   // 调参面板：菜单键开关，打开时按键都给它
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (event.getRepeatCount() > 0 && game.isOneShot(keyCode)) return true;   // 单次操作忽略连发
        if (game.handleKey(keyCode)) return true;
        return super.onKeyDown(keyCode, event);
    }

    // ---- 手柄：把十字键（HAT）和左摇杆转成方向键按下/抬起，保证不依赖系统的自动转换 ----
    private int padDir = -1;   // 0 上 1 右 2 下 3 左
    private static final int[] PAD_KEYS = {
            android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
            android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
        if (Tune.isOpen()) return true;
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
        private static final int COLS = 24, ROWS = 14;
        private static final float W = 1600, H = 900;
        /** 棋盘（虚拟坐标）：每格 46，左上角 (BX, BY)。 */
        private static final float CELL = 52, BX = (W - COLS * CELL) / 2, BY = 122;
        private static final int READY = 0, RUNNING = 1, PAUSED = 2, OVER = 3;
        private static final int[][] DIRS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}; // 上 右 下 左
        private static final float CARD_IN = 0.38f, CARD_OUT = 0.22f;          // 卡片弹出 / 收起时长（秒）
        private static final float GULP_SPEED = 12f;                           // 吞下去的鼓包沿身体往后走的速度（格/秒）

        // 配色（软糖绘本）
        private static final int HEAD = 0xFF9EE06A;     // 蛇头
        private static final int NECK = 0xFF8AD65A;     // 脖子
        private static final int TAIL = 0xFF4FBF9A;     // 尾巴（偏薄荷绿）
        private static final int SPOT = 0xFFFFF3A6;     // 背上的小圆点
        private static final int BLUSH = 0x88FF8FA3;
        private static final int PUPIL = 0xFF3A2420;
        private static final int ACCENT = 0xFFFFCA28;
        private static final int OL = Toon.OUTLINE;
        private static final int SHADOW = 0xFFBDD6A4;   // 两种格子颜色压暗后的平均色

        // 水果
        private static final int APPLE = 0, BERRY = 1, BANANA = 2, GRAPE = 3, MELON = 4, FRUITS = 5;
        private static final int[] FRUIT_FX = {0xFFFF5B5B, 0xFFFF4D6A, 0xFFFFD54F, 0xFFA66BE0, 0xFF66BB6A};

        static final class Lost { float x, y, age; }   // 宝宝模式晕倒时掉下来的尾巴（age < 0 表示还没开始）

        // 宝宝模式
        private static final long DIZZY_MS = 1100;
        private final boolean baby = KidCare.baby();
        private boolean dizzy;
        private float dizzyAge = 9;
        private final ArrayList<Lost> lost = new ArrayList<>();

        private final LinkedList<int[]> snake = new LinkedList<>();
        private final ArrayDeque<Integer> pendingDirs = new ArrayDeque<>();
        private final Random random = new Random();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final SharedPreferences prefs;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui = new Ui();
        private final RectF rect = new RectF();
        private int best;

        private int dir = 1;
        private int foodX, foodY, foodKind;
        private int score;
        private int state = READY;
        private boolean newRecord;
        private boolean soundOn, musicOn;
        private Sfx sfx = new Sfx();
        private Music music = new Music();

        // 静态背景（草地、栅栏、棋盘、花草）画进一张位图，每帧只贴一次
        private Bitmap bg;
        private float bgScale = 1;
        private final Paint bgPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

        // ---- 动画 ----
        private boolean frameScheduled, hidden;
        private long lastFrame;
        private float clock;               // 秒，一直走（暂停时也走，卡片上的小蛇要动）
        // 平滑移动：每一步记下「上一步」和「这一步」每节的格子，两步之间按时间插值
        private int[][] fromPts = new int[0][], toPts = new int[0][];
        private long stepAt;
        private long stepDur = 200;
        private float frozenT = 1;
        private boolean tuneFrozen;   // 调参面板打开时蛇停在半步上
        private float shake, cardT, cardAge, outT = 1, scorePulse, bestPulse, shownScore;
        private float appearAge = 9, foodT = 1, overT;
        private float sq, sqV, headKick = -1, visAngle, mouth;
        private float eatenAge = 9, eatenDur = 0.2f;
        private int eatenX, eatenY, eatenKind, cardKind = READY;
        private int overScore;
        private boolean overRecord;
        private final ArrayList<float[]> gulps = new ArrayList<>();

        // HUD 文字缓存（数字变了才重新拼字符串）
        private int hudScoreN = -1, hudBestN = -1;
        private String hudScore = "", hudBest = "";
        private String hintMusic, hintSound;

        // 蛇身采样（格子坐标，已展开穿墙）：0 是蛇头
        private static final int MAXJ = COLS * ROWS + 4, MAXS = MAXJ * 8;
        private final float[] jx = new float[MAXJ], jy = new float[MAXJ];
        private final float[] cx = new float[MAXS], cy = new float[MAXS], cd = new float[MAXS];
        private int cm;
        // 画管子用的屏幕坐标缓冲
        private final float[] tx = new float[MAXS], ty = new float[MAXS], tr = new float[MAXS], tu = new float[MAXS];

        // 缓存的路径（100 单位的本地坐标）
        private final Path pApple = new Path(), pLeaf = new Path(), pBerry = new Path(), pCalyx = new Path();
        private final Path pBanana = new Path(), pBananaHi = new Path(), pMelon = new Path(), pMelonW = new Path(), pMelonR = new Path();
        private final Path pSpiral = new Path();
        private final Shader shadeFruit = Toon.shading(-90, -90, 90, 90);
        private static final float[] BERRY_SEEDS = {-40, -18, 0, -26, 40, -18, -52, 14, -16, 10, 20, 12, 52, 14, -30, 44, 4, 46, 32, 42, 0, 70};
        private static final float[] GRAPES = {-44, -30, 0, -34, 44, -30, -22, 12, 22, 12, 0, 52};
        private static final float[] MELON_SEEDS = {-34, 0, 0, 14, 34, 0, -16, 32, 18, 32};

        private final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (state != RUNNING || Tune.isOpen()) return;   // 面板打开时不走（关上后 doFrame 会重新排上）
                step();
                invalidate();
                if (state == RUNNING) handler.postDelayed(this, stepDur);
            }
        };

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("snake", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey(), 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            setFocusable(true);
            fill.setStyle(Paint.Style.FILL);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            buildPaths();
            updateHints();
            reset();
            appearAge = 0;      // 打开时蛇从头到尾弹出来
            cardKind = READY;
            cardT = 0;
        }

        // ---------------------------------------------------------------- 游戏逻辑

        private void reset() {
            snake.clear();
            int cy0 = ROWS - 4;   // 靠下起步，不和开始卡片重叠太多
            tuneAll();
            int len = tuneLen();
            for (int i = 0; i < len; i++) snake.add(new int[]{7 - i, cy0});
            dir = 1;
            pendingDirs.clear();
            score = 0;
            newRecord = false;
            placeFood();
            toPts = snake.toArray(new int[0][]);
            fromPts = toPts;
            frozenT = 1;
            foodT = 0;
            shownScore = 0;
            overT = 0;
            gulps.clear();
            ui.fx.clear();
            eatenAge = 9; headKick = -1; sq = sqV = 0; mouth = 0;
            visAngle = 0;
            dizzy = false; dizzyAge = 9; lost.clear();
        }

        /** 宝宝模式的最高分单独存。 */
        private String bestKey() { return baby ? "best_baby" : "best"; }

        // ---- 调参面板（家长菜单键打开）：在原数值上乘倍数，宝宝模式的放宽照样生效 ----
        private static float tuneSpeed() { return Tune.f("speed", "蛇的速度", 1f, 0.5f, 1.6f, 0.1f); }
        private static float tuneAccel() { return Tune.f("accel", "越吃越快", 1f, 0f, 2f, 0.1f); }
        private static int tuneLen() { return Tune.i("len", "开始时蛇长", 4, 3, 8); }
        private static void tuneAll() { tuneSpeed(); tuneAccel(); tuneLen(); }

        /** 越吃越快：从每步 200ms 慢慢降到 100ms；宝宝模式慢很多。再按家长调的倍数缩放。 */
        private long stepDelay() {
            float a = tuneAccel();
            float d = baby ? Math.max(170, 300 - score * 4 * a) : Math.max(100, 200 - score * 5 * a);
            return Math.round(d / tuneSpeed());
        }

        private boolean onSnake(int x, int y) {
            for (int[] p : snake) if (p[0] == x && p[1] == y) return true;
            return false;
        }

        private void placeFood() {
            for (int tries = 0; tries < 2000; tries++) {
                int x = random.nextInt(COLS), y = random.nextInt(ROWS);
                if (!onSnake(x, y)) {
                    foodX = x; foodY = y;
                    int k = random.nextInt(FRUITS - 1);
                    foodKind = k >= foodKind ? k + 1 : k;   // 换一种水果
                    return;
                }
            }
        }

        private void sound(int id) {
            if (soundOn && sfx != null) sfx.play(id);
        }

        private void step() {
            int[][] old = toPts;
            if (!pendingDirs.isEmpty()) dir = pendingDirs.poll();
            else if (dizzy) unblock();                          // 晕完了小朋友没拐弯：自动拐到能走的方向
            dizzy = false;
            int[] head = snake.getFirst();
            int nx = (head[0] + DIRS[dir][0] + COLS) % COLS;   // 边缘可以钻过去
            int ny = (head[1] + DIRS[dir][1] + ROWS) % ROWS;
            boolean eat = nx == foodX && ny == foodY;
            int[] tail = eat ? null : snake.removeLast();       // 先移走尾巴，追着尾巴走不算咬到
            if (onSnake(nx, ny)) {
                if (baby) { if (tail != null) snake.addLast(tail); bump(); }
                else { if (tail != null) snake.addLast(tail); gameOver(); }
                return;
            }
            snake.addFirst(new int[]{nx, ny});
            int kind = foodKind;
            if (eat) {
                score++;
                if (baby && score > best) {   // 宝宝模式不会结束，边吃边存纪录
                    if (!newRecord) { newRecord = true; bestPulse = 1; }
                    best = score;
                    prefs.edit().putInt(bestKey(), score).apply();
                }
                sound(Sfx.EAT);
                if (music != null) music.setSpeed(1f + Math.min(score, 30) * 0.01f);   // 越吃音乐越快
                placeFood();
            }

            // 记下这一步每节「从哪来、到哪去」，画的时候在两步之间平滑滑过去
            toPts = snake.toArray(new int[0][]);
            int n = toPts.length;
            int[][] from = new int[n][];
            for (int i = 0; i < n; i++) from[i] = old.length == 0 ? toPts[i] : old[Math.min(i, old.length - 1)];
            fromPts = from;
            stepAt = SystemClock.uptimeMillis();
            stepDur = stepDelay();
            if (eat) {
                // 蛇头要再滑一步才真正碰到水果，吃的特效都等这一下
                float arrive = stepDur / 1000f;
                eatenX = nx; eatenY = ny; eatenKind = kind; eatenAge = 0; eatenDur = arrive;
                foodT = -arrive / 0.4f;           // 新水果等旧的被吞掉再弹出来
                headKick = arrive;
                gulps.add(new float[]{-arrive});  // 鼓包沿身体往后传
            }
        }

        /** 宝宝模式咬到自己：原地晕一下，尾巴掉几节（最少留 3 节），不结束。 */
        private void bump() {
            dizzy = true;
            dizzyAge = 0;
            pendingDirs.clear();
            int drop = Math.min(3, snake.size() - 3);
            for (int i = 0; i < drop; i++) {
                int[] p = snake.removeLast();
                Lost l = new Lost();
                l.x = p[0]; l.y = p[1]; l.age = -i * 0.08f;     // 从尾巴尖开始一节节弹掉
                lost.add(l);
            }
            toPts = snake.toArray(new int[0][]);
            fromPts = toPts;
            stepAt = SystemClock.uptimeMillis();
            stepDur = DIZZY_MS;
            shake = 0.2f;
            sqV += 6;
            int[] h = snake.getFirst();
            ui.fx.text(BX + (h[0] + 0.5f) * CELL, BY + (h[1] - 0.3f) * CELL, "晕乎乎~", 0xFFFF8F00, 40);
            sound(Sfx.BUMP);
        }

        /** 晕完后如果前面还是身体，换一个能走的方向（优先左右拐）。 */
        private void unblock() {
            if (free(dir)) return;
            int a = (dir + 1) % 4, b = (dir + 3) % 4;
            if (random.nextBoolean()) { int t = a; a = b; b = t; }
            if (free(a)) dir = a;
            else if (free(b)) dir = b;
        }

        private boolean free(int d) {
            int[] head = snake.getFirst();
            int nx = (head[0] + DIRS[d][0] + COLS) % COLS, ny = (head[1] + DIRS[d][1] + ROWS) % ROWS;
            int[] last = snake.getLast();
            for (int[] p : snake) if (p != last && p[0] == nx && p[1] == ny) return false;   // 尾巴尖会让开
            return true;
        }

        private void gameOver() {
            state = OVER;
            if (score > best) {
                best = score;
                newRecord = true;
                prefs.edit().putInt(bestKey(), score).apply();
            }
            if (music != null) music.pause();
            sound(newRecord ? Sfx.RECORD : Sfx.OVER);
            // 停在上一步结束的位置，晕乎乎转一会儿星星，再弹出结算卡片
            frozenT = 1;
            fromPts = toPts;
            overScore = score;
            overRecord = newRecord;
            shake = 0.35f;
            sqV += 8;
            overT = 0;
            if (newRecord) bestPulse = 1;
            float delay = 1.3f;
            cardKind = OVER;
            cardT = -delay / CARD_IN;
            cardAge = -delay;
        }

        private void start() {
            long now = SystemClock.uptimeMillis();
            boolean fresh = state == OVER || state == READY;
            if (fresh) {
                boolean wasOver = state == OVER;
                reset();
                if (wasOver) appearAge = 0;
                sound(Sfx.START);
                if (musicOn && music != null) music.restart();
            } else {
                sound(Sfx.CLICK);
                if (musicOn && music != null) music.resume();
            }
            outT = 0;
            state = RUNNING;
            handler.removeCallbacks(tick);
            long delay = stepDelay();
            if (fresh) {
                stepAt = now;
                stepDur = delay;
            } else {
                stepAt = now - (long) (frozenT * stepDur);
                delay = Math.max(0, stepDur - (now - stepAt));
            }
            handler.postDelayed(tick, delay);
            invalidate();
        }

        void pauseIfRunning() {
            if (state == RUNNING) {
                frozenT = moveT();
                state = PAUSED;
                cardKind = PAUSED;
                cardT = 0;
                cardAge = 0;
                handler.removeCallbacks(tick);
                if (music != null) music.pause();
                invalidate();
            }
        }

        void onLeave() {
            hidden = true;
            pauseIfRunning();
        }

        void onReturn() {
            hidden = false;
            lastFrame = 0;
            kick();
        }

        private void updateHints() {
            hintMusic = "▲ 音乐 " + (musicOn ? "开" : "关");
            hintSound = "▼ 音效 " + (soundOn ? "开" : "关");
        }

        private void toggleSound() {
            soundOn = !soundOn;
            prefs.edit().putBoolean("sound", soundOn).apply();
            updateHints();
            sound(Sfx.CLICK);
        }

        private void toggleMusic() {
            musicOn = !musicOn;
            prefs.edit().putBoolean("music", musicOn).apply();
            updateHints();
            sound(Sfx.CLICK);
        }

        private void turn(int newDir) {
            // 以最后一个待执行方向为准，避免一帧内连按两次把蛇掉头
            int last = pendingDirs.isEmpty() ? dir : pendingDirs.peekLast();
            if (newDir == last || (newDir + 2) % 4 == last) return;
            if (pendingDirs.size() < 2) pendingDirs.add(newDir);
        }

        /** 需要忽略连发的按键（除了方向键，都是单次操作）。 */
        boolean isOneShot(int keyCode) {
            return keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT
                    && keyCode != KeyEvent.KEYCODE_DPAD_UP && keyCode != KeyEvent.KEYCODE_DPAD_DOWN
                    || state != RUNNING;
        }

        boolean handleKey(int keyCode) {
            boolean card = state != RUNNING;
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP:    if (!card) turn(0); else toggleMusic(); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:  if (!card) turn(2); else toggleSound(); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: if (!card) turn(1); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:  if (!card) turn(3); return true;
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_ESCAPE:
                case KeyEvent.KEYCODE_BUTTON_B:
                    if (state == RUNNING) { pauseIfRunning(); sound(Sfx.CLICK); return true; }
                    return false;   // 卡片上再按返回：交给系统退出
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_BUTTON_START:
                case KeyEvent.KEYCODE_SPACE:
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    if (state == RUNNING) { pauseIfRunning(); sound(Sfx.CLICK); }
                    else if (state == OVER && cardT < 0.15f) {
                        // 结算卡片还没弹出来：先跳过晕乎乎的动画，避免手快直接开了下一局
                        if (cardT < 0) { cardT = 0; cardAge = 0; }
                    } else start();
                    return true;
                default:
                    return false;
            }
        }

        // ---------------------------------------------------------------- 帧循环

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            kick();
        }

        @Override
        protected void onDetachedFromWindow() {
            handler.removeCallbacks(tick);
            Choreographer.getInstance().removeFrameCallback(this);
            frameScheduled = false;
            if (sfx != null) { sfx.release(); sfx = null; }
            if (music != null) { music.release(); music = null; }
            if (bg != null) { bg.recycle(); bg = null; }
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.033f, (nanos - lastFrame) / 1e9f);
            if (Tune.isOpen() != tuneFrozen) {   // 调参面板打开：蛇停住；关上：从停住的半步接着走
                long now = SystemClock.uptimeMillis();
                if (!tuneFrozen) {
                    if (state == RUNNING) { frozenT = moveT(); handler.removeCallbacks(tick); }
                    tuneFrozen = true;
                } else {
                    tuneFrozen = false;
                    if (state == RUNNING) {
                        stepAt = now - (long) (frozenT * stepDur);
                        handler.postDelayed(tick, Math.max(0, stepDur - (now - stepAt)));
                    }
                }
            }
            if (Tune.isOpen()) dt = 0;
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        /** 当前这一步的插值进度 0→1（线性：蛇匀速前进）。 */
        private float moveT() {
            if (state != RUNNING || tuneFrozen) return frozenT;
            return clamp01((SystemClock.uptimeMillis() - stepAt) / (float) Math.max(1, stepDur));
        }

        private int headDirIdx() {
            if (toPts.length == 0) return dir;
            float dx = wrapD(toPts[0][0] - fromPts[0][0], COLS), dy = wrapD(toPts[0][1] - fromPts[0][1], ROWS);
            if (dx > 0) return 1;
            if (dx < 0) return 3;
            if (dy > 0) return 2;
            if (dy < 0) return 0;
            return dir;
        }

        private void update(float dt) {
            clock += dt;
            if (state != PAUSED) {   // 暂停时场上的特效也停住
                ui.fx.update(dt);
                for (int i = lost.size() - 1; i >= 0; i--) { Lost l = lost.get(i); l.age += dt; if (l.age >= 0.6f) lost.remove(i); }
                if (dizzyAge < 9) dizzyAge += dt;
                float len = toPts.length + 3;
                for (int i = gulps.size() - 1; i >= 0; i--) {
                    float[] g = gulps.get(i);
                    g[0] += dt;
                    if (g[0] * GULP_SPEED > len) gulps.remove(i);
                }
                eatenAge += dt;
                foodT = Math.min(1, foodT + dt / 0.4f);
                if (headKick > 0) {
                    headKick -= dt;
                    if (headKick <= 0) {   // 蛇头碰到水果：鼓一下、冒星星、飘 +1
                        headKick = -1; sqV += 7; scorePulse = 1;
                        float fx = BX + (eatenX + 0.5f) * CELL, fy = BY + (eatenY + 0.5f) * CELL;
                        ui.fx.burst(fx, fy, FRUIT_FX[eatenKind], 9, Ui.Fx.STAR);
                        ui.fx.burst(fx, fy, ACCENT, 5, Ui.Fx.STAR);
                        ui.fx.text(fx, fy - CELL * 0.6f, "+1", 0xFFFF7043, 46);
                    }
                }
                if (state == OVER) overT += dt;
                // 嘴巴：水果就在前面时张开，吞下去后合上
                float want = 0;
                if (eatenAge < eatenDur) want = 1;
                else if (state == RUNNING && toPts.length > 0 && foodT > 0.5f) {
                    float t = moveT();
                    float hx = fromPts[0][0] + wrapD(toPts[0][0] - fromPts[0][0], COLS) * t;
                    float hy = fromPts[0][1] + wrapD(toPts[0][1] - fromPts[0][1], ROWS) * t;
                    float dx = wrapD(foodX - hx, COLS), dy = wrapD(foodY - hy, ROWS);
                    float d = (float) Math.sqrt(dx * dx + dy * dy);
                    int hd = headDirIdx();
                    float ahead = d < 0.01f ? 1 : (dx * DIRS[hd][0] + dy * DIRS[hd][1]) / d;
                    if (ahead > 0.7f && d < 2.3f) want = clamp01((2.3f - d) / 1.2f);
                }
                mouth = Ui.approach(mouth, want, want > mouth ? 14 : 10, dt);
            }
            // 弹簧：sq > 0 横向鼓起，< 0 拉长
            float acc = -260 * sq - 16 * sqV;
            sqV += acc * dt;
            sq += sqV * dt;
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            bestPulse = Math.max(0, bestPulse - dt * 2.5f);
            if (state != RUNNING) {
                cardT = Math.min(1, cardT + dt / CARD_IN);
                cardAge += dt;
            }
            outT = Math.min(1, outT + dt / CARD_OUT);
            if (appearAge < 9) appearAge += dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            // 转弯时头平滑转过去
            float target = (headDirIdx() - 1) * 90f;
            float diff = ((target - visAngle) % 360 + 540) % 360 - 180;
            visAngle += diff * Math.min(1, dt * 18);
        }

        // ---------------------------------------------------------------- 缓动和小工具

        private static float clamp01(float t) { return t < 0 ? 0 : (t > 1 ? 1 : t); }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        private static float wrapD(float d, int size) {
            if (d > size / 2f) return d - size;
            if (d < -size / 2f) return d + size;
            return d;
        }

        private static int withAlpha(int col, float a) {
            return (col & 0x00FFFFFF) | ((int) (Color.alpha(col) * clamp01(a)) << 24);
        }

        private static int blend(int a, int b, float t) {
            return Color.rgb(
                    (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        /** 晕的程度 0→1：结束时一直晕着；宝宝模式晕一会儿就好。 */
        private float dizzyLevel() {
            if (state == OVER) return Math.max(0, easeOutBack(clamp01(overT / 0.3f)));
            float d = DIZZY_MS / 1000f;
            if (dizzyAge >= d) return 0;
            if (dizzyAge < 0.25f) return Math.max(0, easeOutBack(dizzyAge / 0.25f));
            if (dizzyAge > d - 0.3f) return 1 - easeInCubic((dizzyAge - (d - 0.3f)) / 0.3f);
            return 1;
        }

        /** 吞下去的鼓包：经过离头 d 格的地方时那里变粗。 */
        private float bulge(float d, int n) {
            float f = 1;
            for (int i = 0; i < gulps.size(); i++) {
                float g = gulps.get(i)[0];
                if (g < 0) continue;
                float p = g * GULP_SPEED;
                float amp = 0.4f * (1 - 0.6f * Math.min(1, p / (n + 1)));
                float x = d - p;
                f += amp * (float) Math.exp(-x * x / 0.9f);
            }
            return f;
        }

        // ---------------------------------------------------------------- 路径（只建一次）

        private void buildPaths() {
            Path p = pApple;   // 苹果：上面两个圆肩，中间一个窝
            p.moveTo(0, -52);
            p.cubicTo(30, -82, 90, -70, 88, -8);
            p.cubicTo(86, 52, 46, 88, 14, 80);
            p.cubicTo(5, 77, -5, 77, -14, 80);
            p.cubicTo(-46, 88, -86, 52, -88, -8);
            p.cubicTo(-90, -70, -30, -82, 0, -52);
            p.close();
            pLeaf.moveTo(6, -74);
            pLeaf.quadTo(36, -116, 70, -86);
            pLeaf.quadTo(40, -58, 6, -74);
            pLeaf.close();

            p = pBerry;        // 草莓：圆润的倒三角
            p.moveTo(0, 90);
            p.cubicTo(-52, 74, -88, 20, -82, -22);
            p.cubicTo(-76, -62, -30, -64, 0, -56);
            p.cubicTo(30, -64, 76, -62, 82, -22);
            p.cubicTo(88, 20, 52, 74, 0, 90);
            p.close();
            float[] tips = {150, 205, 270, 335, 30};   // 叶子尖的方向（度）
            p = pCalyx;
            float ccx = 0, ccy = -58;
            for (int i = 0; i < tips.length; i++) {
                double a = Math.toRadians(tips[i]);
                float rl = tips[i] == 270 ? 34 : 50;
                double a0 = Math.toRadians(tips[i] - 24), a1 = Math.toRadians(tips[i] + 24);
                float x0 = ccx + (float) Math.cos(a0) * 12, y0 = ccy + (float) Math.sin(a0) * 12;
                if (i == 0) p.moveTo(x0, y0); else p.lineTo(x0, y0);
                p.quadTo(ccx + (float) Math.cos(a - 0.25) * rl * 0.8f, ccy + (float) Math.sin(a - 0.25) * rl * 0.8f,
                        ccx + (float) Math.cos(a) * rl, ccy + (float) Math.sin(a) * rl);
                p.quadTo(ccx + (float) Math.cos(a + 0.25) * rl * 0.8f, ccy + (float) Math.sin(a + 0.25) * rl * 0.8f,
                        ccx + (float) Math.cos(a1) * 12, ccy + (float) Math.sin(a1) * 12);
            }
            p.close();

            p = pBanana;       // 香蕉：弯弯的月牙
            p.moveTo(-74, -62);
            p.cubicTo(-74, 40, 40, 82, 90, 4);
            p.quadTo(92, -8, 80, -6);
            p.cubicTo(30, 36, -44, 20, -50, -64);
            p.close();
            pBananaHi.moveTo(-58, -26);
            pBananaHi.quadTo(-38, 34, 30, 40);

            pMelon.moveTo(-88, -26);   // 西瓜：一牙半圆
            pMelon.lineTo(88, -26);
            pMelon.arcTo(new RectF(-88, -114, 88, 62), 0, 180, false);
            pMelon.close();
            pMelonW.moveTo(-76, -26);
            pMelonW.lineTo(76, -26);
            pMelonW.arcTo(new RectF(-76, -102, 76, 50), 0, 180, false);
            pMelonW.close();
            pMelonR.moveTo(-66, -26);
            pMelonR.lineTo(66, -26);
            pMelonR.arcTo(new RectF(-66, -92, 66, 40), 0, 180, false);
            pMelonR.close();

            // 晕乎乎的蚊香眼：两圈半的螺旋
            pSpiral.moveTo(0, 0);
            for (int i = 1; i <= 60; i++) {
                double a = i / 60.0 * Math.PI * 5;
                float r = 100 * i / 60f;
                pSpiral.lineTo((float) Math.cos(a) * r, (float) Math.sin(a) * r);
            }
        }

        // ---------------------------------------------------------------- 绘制

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float s = Math.min(w / W, h / H);
            ui.frame(s, (w - W * s) / 2, (h - H * s) / 2, w, h);
            if (bg != null) { bg.recycle(); bg = null; }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bg == null && w > 0 && h > 0) buildBackground(w, h);

            int save = c.save();
            if (shake > 0) {   // 撞到时整个画面抖一下（衰减的正弦）
                float amp = CELL * 0.3f * ui.s * (shake / 0.35f);
                c.drawColor(0xFFA5D888);
                c.translate((float) Math.sin(shake * 90) * amp, (float) Math.cos(shake * 70) * amp * 0.5f);
            }
            if (bg != null) {
                if (bgScale >= 1) c.drawBitmap(bg, 0, 0, null);
                else { rect.set(0, 0, w, h); c.drawBitmap(bg, null, rect, bgPaint); }
            }

            float cellPx = CELL * ui.s;
            // 刚被吃掉的水果：蛇头滑过来时慢慢被吞掉
            if (eatenAge < eatenDur) {
                float k = 1 - easeInCubic(clamp01(eatenAge / eatenDur));
                drawFood(c, eatenKind, eatenX, eatenY, k, cellPx);
            }
            if (foodT > 0) drawFood(c, foodKind, foodX, foodY, easeOutBack(foodT), cellPx);
            drawLost(c, cellPx);

            c.save();
            c.clipRect(ui.X(BX - 6), ui.Y(BY - 6), ui.X(BX + COLS * CELL + 6), ui.Y(BY + ROWS * CELL + 6));
            drawSnake(c, cellPx);
            c.restore();
            c.restoreToCount(save);

            ui.fx.draw(c);
            drawHud(c);

            if (state != RUNNING) {
                if (cardT > 0) drawCard(c, w, h, cardKind, cardT, 0);
            } else if (outT < 1 && cardT > 0) {
                drawCard(c, w, h, cardKind, cardT, outT);
            }
            Tune.draw(c, w, h);
        }

        // ---- 背景：草地 + 木栅栏 + 浅浅的棋盘格 + 小花小草，只画一次 ----

        private void buildBackground(int w, int h) {
            // 4K 电视上按 1080p 画再放大，省内存
            bgScale = Math.min(1f, 1920f / w);
            bg = Bitmap.createBitmap(Math.max(1, Math.round(w * bgScale)), Math.max(1, Math.round(h * bgScale)), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bg);
            c.scale(bgScale, bgScale);
            ui.sky(c, 0xFFD4F0C4, 0xFF9FD583);
            Random r = new Random(7);
            float bw = COLS * CELL, bh = ROWS * CELL;
            float L = BX, T = BY, R = BX + bw, B = BY + bh;

            // 四角的圆灌木（一半在画面外）
            bush(c, -30, 900, 120, 0xFF7CC66A);
            bush(c, 1640, 880, 110, 0xFF7CC66A);
            bush(c, 1630, 60, 90, 0xFF86CC70);
            bush(c, -20, 40, 80, 0xFF86CC70);
            // 两边空地上的小草和小花
            for (int i = 0; i < 9; i++) {
                tuft(c, 20 + r.nextFloat() * 90, 140 + i * 85 + r.nextFloat() * 30, 18 + r.nextFloat() * 8);
                tuft(c, 1490 + r.nextFloat() * 90, 150 + i * 85 + r.nextFloat() * 30, 18 + r.nextFloat() * 8);
            }
            int[] petals = {0xFFFF9EB5, 0xFFFFF59D, 0xFFFFFFFF, 0xFFB39DDB, 0xFFFFB074};
            float[] fl = {64, 250, 100, 470, 54, 690, 1536, 300, 1508, 520, 1550, 740, 520, 54, 1090, 48};
            for (int i = 0; i < fl.length; i += 2)
                flower(c, fl[i], fl[i + 1], 15 + r.nextFloat() * 5, petals[(i / 2) % petals.length]);

            // 棋盘下面的影子
            fill.setColor(0x33305020);
            rect.set(ui.X(L - 22), ui.Y(T - 12), ui.X(R + 22), ui.Y(B + 36));
            c.drawRoundRect(rect, 40 * ui.s, 40 * ui.s, fill);
            // 木栅栏边框：描边 → 木色 → 上缘高光、下缘暗边
            float fw = 22;
            fill.setColor(OL);
            rect.set(ui.X(L - fw - 4), ui.Y(T - fw - 4), ui.X(R + fw + 4), ui.Y(B + fw + 4));
            c.drawRoundRect(rect, 38 * ui.s, 38 * ui.s, fill);
            fill.setColor(0xFFC98A4B);
            rect.set(ui.X(L - fw), ui.Y(T - fw), ui.X(R + fw), ui.Y(B + fw));
            c.drawRoundRect(rect, 34 * ui.s, 34 * ui.s, fill);
            fill.setColor(0xFFE2A866);
            rect.set(ui.X(L - fw), ui.Y(T - fw), ui.X(R + fw), ui.Y(B + fw - 5));
            c.drawRoundRect(rect, 34 * ui.s, 34 * ui.s, fill);
            // 木纹：沿着边框的细线
            line.setColor(0x40874E22);
            line.setStrokeWidth(2.2f * ui.s);
            for (float x = L + 30; x < R - 20; x += 62) {
                c.drawLine(ui.X(x), ui.Y(T - fw * 0.55f), ui.X(x + 26), ui.Y(T - fw * 0.55f), line);
                c.drawLine(ui.X(x + 20), ui.Y(B + fw * 0.5f), ui.X(x + 46), ui.Y(B + fw * 0.5f), line);
            }
            for (float y = T + 30; y < B - 20; y += 62) {
                c.drawLine(ui.X(L - fw * 0.5f), ui.Y(y), ui.X(L - fw * 0.5f), ui.Y(y + 26), line);
                c.drawLine(ui.X(R + fw * 0.5f), ui.Y(y + 20), ui.X(R + fw * 0.5f), ui.Y(y + 46), line);
            }
            // 棋盘：描边 → 两种很淡的绿交错
            fill.setColor(OL);
            rect.set(ui.X(L - 3), ui.Y(T - 3), ui.X(R + 3), ui.Y(B + 3));
            c.drawRoundRect(rect, 18 * ui.s, 18 * ui.s, fill);
            c.save();
            Path clip = new Path();
            rect.set(ui.X(L), ui.Y(T), ui.X(R), ui.Y(B));
            clip.addRoundRect(rect, 16 * ui.s, 16 * ui.s, Path.Direction.CW);
            c.clipPath(clip);
            fill.setColor(0xFFDDF1C4);
            c.drawRect(rect, fill);
            fill.setColor(0xFFD1EBB4);
            for (int y = 0; y < ROWS; y++)
                for (int x = 0; x < COLS; x++)
                    if (((x + y) & 1) == 1) c.drawRect(ui.X(L + x * CELL), ui.Y(T + y * CELL), ui.X(L + (x + 1) * CELL), ui.Y(T + (y + 1) * CELL), fill);
            // 草地上零星的小草芽和小白点
            line.setColor(0x3A5E9E3C);
            line.setStrokeWidth(2.4f * ui.s);
            for (int i = 0; i < 46; i++) {
                float gx = L + 10 + r.nextFloat() * (bw - 20), gy = T + 10 + r.nextFloat() * (bh - 20);
                c.drawLine(ui.X(gx), ui.Y(gy), ui.X(gx - 3), ui.Y(gy - 7), line);
                c.drawLine(ui.X(gx + 4), ui.Y(gy), ui.X(gx + 6), ui.Y(gy - 8), line);
            }
            fill.setColor(0x66FFFFFF);
            for (int i = 0; i < 30; i++)
                c.drawCircle(ui.X(L + r.nextFloat() * bw), ui.Y(T + r.nextFloat() * bh), 2.6f * ui.s, fill);
            // 上缘一道淡淡的内阴影，棋盘有点凹进去的感觉
            fill.setColor(Color.WHITE);
            fill.setShader(new LinearGradient(0, ui.Y(T), 0, ui.Y(T + 16), 0x30406020, 0x00406020, Shader.TileMode.CLAMP));
            c.drawRect(ui.X(L), ui.Y(T), ui.X(R), ui.Y(T + 16), fill);
            fill.setShader(null);
            c.restore();

            // 栅栏桩：每隔几格一个，四角大一点，顶上开一朵小花
            int nxp = Math.round(bw / (4 * CELL)), nyp = Math.round(bh / (4 * CELL));
            for (int i = 1; i < nxp; i++) {
                post(c, L + bw * i / nxp, T - fw / 2, 15);
                post(c, L + bw * i / nxp, B + fw / 2, 15);
            }
            for (int i = 1; i < nyp; i++) {
                post(c, L - fw / 2, T + bh * i / nyp, 15);
                post(c, R + fw / 2, T + bh * i / nyp, 15);
            }
            float[] cs = {L - fw / 2, T - fw / 2, R + fw / 2, T - fw / 2, L - fw / 2, B + fw / 2, R + fw / 2, B + fw / 2};
            for (int i = 0; i < 8; i += 2) {
                post(c, cs[i], cs[i + 1], 21);
                flower(c, cs[i], cs[i + 1] - 4, 15, petals[i / 2]);
                tuft(c, cs[i] + (i % 4 == 0 ? 26 : -26), cs[i + 1] + 16, 16);
            }
        }

        private void bush(Canvas c, float x, float y, float r, int col) {
            float[] o = {-0.55f, 0.1f, 0.62f, 0, -0.7f, 0.15f, 0, -0.3f, 0.75f, 0.6f, 0.2f, 0.62f};
            fill.setColor(OL);
            for (int i = 0; i < o.length; i += 3) c.drawCircle(ui.X(x + o[i] * r), ui.Y(y + o[i + 1] * r), (o[i + 2] * r + 4) * ui.s, fill);
            fill.setColor(col);
            for (int i = 0; i < o.length; i += 3) c.drawCircle(ui.X(x + o[i] * r), ui.Y(y + o[i + 1] * r), o[i + 2] * r * ui.s, fill);
            fill.setColor(0x40FFFFFF);
            c.drawCircle(ui.X(x - 0.2f * r), ui.Y(y - 0.55f * r), r * 0.18f * ui.s, fill);
        }

        private void tuft(Canvas c, float x, float y, float hgt) {
            for (int pass = 0; pass < 2; pass++) {
                line.setColor(pass == 0 ? OL : 0xFF6DBE4E);
                line.setStrokeWidth((pass == 0 ? 7.5f : 4f) * ui.s);
                c.drawLine(ui.X(x), ui.Y(y), ui.X(x - hgt * 0.45f), ui.Y(y - hgt * 0.8f), line);
                c.drawLine(ui.X(x), ui.Y(y), ui.X(x), ui.Y(y - hgt), line);
                c.drawLine(ui.X(x), ui.Y(y), ui.X(x + hgt * 0.45f), ui.Y(y - hgt * 0.75f), line);
            }
        }

        private void flower(Canvas c, float x, float y, float r, int petal) {
            float pr = r * 0.5f;
            fill.setColor(OL);
            for (int i = 0; i < 5; i++) {
                double a = i * Math.PI * 2 / 5 - Math.PI / 2;
                c.drawCircle(ui.X(x + (float) Math.cos(a) * r * 0.6f), ui.Y(y + (float) Math.sin(a) * r * 0.6f), (pr + 2.5f) * ui.s, fill);
            }
            fill.setColor(petal);
            for (int i = 0; i < 5; i++) {
                double a = i * Math.PI * 2 / 5 - Math.PI / 2;
                c.drawCircle(ui.X(x + (float) Math.cos(a) * r * 0.6f), ui.Y(y + (float) Math.sin(a) * r * 0.6f), pr * ui.s, fill);
            }
            fill.setColor(OL);
            c.drawCircle(ui.X(x), ui.Y(y), (r * 0.36f + 2.5f) * ui.s, fill);
            fill.setColor(0xFFFFC94A);
            c.drawCircle(ui.X(x), ui.Y(y), r * 0.36f * ui.s, fill);
            fill.setColor(0xAAFFFFFF);
            c.drawCircle(ui.X(x - r * 0.12f), ui.Y(y - r * 0.12f), r * 0.11f * ui.s, fill);
        }

        private void post(Canvas c, float x, float y, float r) {
            fill.setColor(OL);
            rect.set(ui.X(x - r - 3.5f), ui.Y(y - r - 3.5f), ui.X(x + r + 3.5f), ui.Y(y + r + 3.5f));
            c.drawRoundRect(rect, (r * 0.55f + 3) * ui.s, (r * 0.55f + 3) * ui.s, fill);
            fill.setColor(0xFFB8773C);
            rect.set(ui.X(x - r), ui.Y(y - r), ui.X(x + r), ui.Y(y + r));
            c.drawRoundRect(rect, r * 0.55f * ui.s, r * 0.55f * ui.s, fill);
            fill.setColor(0xFFD9995A);
            rect.set(ui.X(x - r), ui.Y(y - r), ui.X(x + r - 2), ui.Y(y + r - 4));
            c.drawRoundRect(rect, r * 0.55f * ui.s, r * 0.55f * ui.s, fill);
            line.setColor(0x55874E22);
            line.setStrokeWidth(2.2f * ui.s);
            c.drawCircle(ui.X(x - 1), ui.Y(y - 2), r * 0.42f * ui.s, line);
            fill.setColor(0x66FFFFFF);
            c.drawCircle(ui.X(x - r * 0.45f), ui.Y(y - r * 0.5f), r * 0.16f * ui.s, fill);
        }

        // ---- 水果 ----

        /** 水果在格子 (gx, gy)：弹出缩放 k，平时轻轻上下浮，地上一个小影子。 */
        private void drawFood(Canvas c, int kind, int gx, int gy, float k, float cellPx) {
            if (k <= 0.02f) return;
            float x = ui.X(BX + (gx + 0.5f) * CELL), y = ui.Y(BY + (gy + 0.5f) * CELL);
            float bob = (0.5f + 0.5f * (float) Math.sin(clock * 3.2f + gx));   // 0..1
            float lift = cellPx * (0.06f + 0.1f * bob);
            fill.setColor(withAlpha(0x40305020, k));
            float sw = cellPx * 0.36f * (1.05f - 0.25f * bob) * Math.min(1, k);
            rect.set(x - sw, y + cellPx * 0.26f, x + sw, y + cellPx * 0.42f);
            c.drawOval(rect, fill);
            drawFruit(c, kind, x, y - lift, cellPx * 1.0f * k, (float) Math.sin(clock * 2.1f + gy) * 6);
        }

        /** 画一个水果：size 是外接直径（像素），rot 轻轻摆动的角度。 */
        private void drawFruit(Canvas c, int kind, float x, float y, float size, float rot) {
            c.save();
            c.translate(x, y);
            c.rotate(rot);
            float sc = size / 190f;
            c.scale(sc, sc);
            line.setStrokeWidth(15);
            line.setColor(OL);
            switch (kind) {
                case APPLE:
                    stem(c, 0, -50, 8, -92);
                    shape(c, pLeaf, 0xFF7CCB4A, false);
                    shape(c, pApple, 0xFFFF5B5B, true);
                    hi(c, -62, -42, -34, -12);
                    break;
                case BERRY:
                    shape(c, pBerry, 0xFFFF4D6A, true);
                    fill.setColor(0xFFFFF0A8);
                    for (int i = 0; i < BERRY_SEEDS.length; i += 2) {
                        rect.set(BERRY_SEEDS[i] - 4, BERRY_SEEDS[i + 1] - 6, BERRY_SEEDS[i] + 4, BERRY_SEEDS[i + 1] + 6);
                        c.drawOval(rect, fill);
                    }
                    stem(c, 0, -60, 6, -92);
                    shape(c, pCalyx, 0xFF66BB4A, false);
                    hi(c, -58, -30, -34, -4);
                    break;
                case BANANA:
                    c.rotate(-10);
                    shape(c, pBanana, 0xFFFFD84D, true);
                    fill.setColor(0xFF8D6E3F);
                    c.drawCircle(-62, -64, 10, fill);
                    c.drawCircle(86, 0, 7, fill);
                    line.setColor(0x99FFFFFF);
                    line.setStrokeWidth(10);
                    c.drawPath(pBananaHi, line);
                    break;
                case GRAPE:
                    stem(c, 0, -50, 8, -88);
                    shape(c, pLeaf, 0xFF7CCB4A, false);
                    line.setColor(OL);
                    line.setStrokeWidth(15);
                    for (int i = 0; i < GRAPES.length; i += 2) c.drawCircle(GRAPES[i], GRAPES[i + 1], 29, line);
                    for (int i = 0; i < GRAPES.length; i += 2) {
                        fill.setColor(0xFFA66BE0);
                        c.drawCircle(GRAPES[i], GRAPES[i + 1], 29, fill);
                        fill.setColor(0xFF8E54CC);
                        c.drawCircle(GRAPES[i] + 4, GRAPES[i + 1] + 5, 22, fill);
                        fill.setColor(0xFFB585EA);
                        c.drawCircle(GRAPES[i] - 3, GRAPES[i + 1] - 3, 21, fill);
                        fill.setColor(0xCCFFFFFF);
                        c.drawCircle(GRAPES[i] - 11, GRAPES[i + 1] - 11, 7, fill);
                    }
                    break;
                default:   // MELON
                    c.rotate(-14);
                    c.translate(0, 16);
                    shape(c, pMelon, 0xFF5CBF5A, false);
                    fill.setColor(0xFFF3F9DC);
                    c.drawPath(pMelonW, fill);
                    fill.setColor(0xFFFF6B6B);
                    c.drawPath(pMelonR, fill);
                    fill.setColor(Color.WHITE);
                    fill.setShader(shadeFruit);
                    c.drawPath(pMelon, fill);
                    fill.setShader(null);
                    fill.setColor(OL);
                    for (int i = 0; i < MELON_SEEDS.length; i += 2) {
                        rect.set(MELON_SEEDS[i] - 5, MELON_SEEDS[i + 1] - 8, MELON_SEEDS[i] + 5, MELON_SEEDS[i + 1] + 8);
                        c.drawOval(rect, fill);
                    }
                    hi(c, -50, -18, -24, -6);
                    break;
            }
            c.restore();
        }

        /** 描边 + 填色（+ 左上光的明暗）。 */
        private void shape(Canvas c, Path p, int col, boolean shade) {
            line.setColor(OL);
            line.setStrokeWidth(15);
            c.drawPath(p, line);
            fill.setColor(col);
            c.drawPath(p, fill);
            if (shade) {
                fill.setColor(Color.WHITE);
                fill.setShader(shadeFruit);
                c.drawPath(p, fill);
                fill.setShader(null);
            }
        }

        private void stem(Canvas c, float x0, float y0, float x1, float y1) {
            line.setColor(OL);
            line.setStrokeWidth(22);
            c.drawLine(x0, y0, x1, y1, line);
            line.setColor(0xFF8D5A3B);
            line.setStrokeWidth(9);
            c.drawLine(x0, y0, x1, y1, line);
        }

        private void hi(Canvas c, float l, float t, float r, float b) {
            fill.setColor(0xDDFFFFFF);
            rect.set(l, t, r, b);
            c.drawOval(rect, fill);
        }

        // ---- 宝宝模式掉下来的尾巴：先鼓一下（easeOutBack），再缩小淡出，同时往下掉一点 ----

        private void drawLost(Canvas c, float cellPx) {
            for (int i = 0; i < lost.size(); i++) {
                Lost l = lost.get(i);
                if (l.age < 0) continue;
                float k, a = 1;
                if (l.age < 0.18f) k = 1 + 0.3f * easeOutBack(l.age / 0.18f);
                else { float t = clamp01((l.age - 0.18f) / 0.42f); k = 1.3f * (1 - easeInCubic(t)); a = 1 - easeInCubic(t); }
                float drop = 0.4f * easeInCubic(clamp01(l.age / 0.6f));
                float x = ui.X(BX + (l.x + 0.5f) * CELL), y = ui.Y(BY + (l.y + 0.5f + drop) * CELL);
                float r = cellPx * 0.22f * k;
                fill.setColor(withAlpha(OL, a));
                c.drawCircle(x, y, r + cellPx * 0.05f, fill);
                fill.setColor(withAlpha(Toon.dark(TAIL, 0.8f), a));
                c.drawCircle(x, y, r, fill);
                fill.setColor(withAlpha(TAIL, a));
                c.drawCircle(x - r * 0.06f, y - r * 0.14f, r * 0.8f, fill);
                fill.setColor(withAlpha(0xAAFFFFFF, a));
                c.drawCircle(x - r * 0.35f, y - r * 0.4f, r * 0.2f, fill);
            }
        }

        // ---- 蛇 ----

        /**
         * 把蛇的关节（格子坐标，已经按穿墙展开）连成一条圆滑的中心线：
         * 转弯处换成四分之一圆弧，沿线每隔一小段采一个点，cd 是离蛇头的距离（格）。
         */
        private void buildCurve(int jn) {
            // 去掉重合的关节
            int m = 1;
            for (int i = 1; i < jn; i++) {
                if (Math.abs(jx[i] - jx[m - 1]) + Math.abs(jy[i] - jy[m - 1]) < 1e-4f) continue;
                jx[m] = jx[i]; jy[m] = jy[i]; m++;
            }
            cm = 0;
            emit(jx[0], jy[0]);
            for (int i = 1; i < m; i++) {
                if (i < m - 1) {
                    float ax = jx[i] - jx[i - 1], ay = jy[i] - jy[i - 1];
                    float bx = jx[i + 1] - jx[i], by = jy[i + 1] - jy[i];
                    float lin = (float) Math.sqrt(ax * ax + ay * ay), lout = (float) Math.sqrt(bx * bx + by * by);
                    ax /= lin; ay /= lin; bx /= lout; by /= lout;
                    float rr = Math.min(0.5f, Math.min(lin, lout));
                    if (Math.abs(ax * by - ay * bx) > 0.5f && rr > 0.02f) {
                        lineTo(jx[i] - ax * rr, jy[i] - ay * rr);
                        float ccx = jx[i] - ax * rr + bx * rr, ccy = jy[i] - ay * rr + by * rr;
                        for (int k = 1; k <= 4; k++) {
                            double th = k * Math.PI / 8;
                            float co = (float) Math.cos(th), si = (float) Math.sin(th);
                            emit(ccx + rr * (-bx * co + ax * si), ccy + rr * (-by * co + ay * si));
                        }
                        continue;
                    }
                }
                lineTo(jx[i], jy[i]);
            }
        }

        private void emit(float x, float y) {
            if (cm >= MAXS) return;
            if (cm == 0) cd[0] = 0;
            else {
                float dx = x - cx[cm - 1], dy = y - cy[cm - 1];
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d < 1e-4f) return;
                cd[cm] = cd[cm - 1] + d;
            }
            cx[cm] = x; cy[cm] = y; cm++;
        }

        private void lineTo(float x, float y) {
            if (cm == 0) { emit(x, y); return; }
            float sx = cx[cm - 1], sy = cy[cm - 1];
            float len = (float) Math.sqrt((x - sx) * (x - sx) + (y - sy) * (y - sy));
            int steps = Math.max(1, (int) Math.ceil(len / 0.3f));
            for (int k = 1; k <= steps; k++) emit(sx + (x - sx) * k / steps, sy + (y - sy) * k / steps);
        }

        /** 身体半径（格）：脖子最粗，越往尾巴越细。 */
        private static float bodyR(float d, float total) {
            float q = total < 0.01f ? 0 : clamp01(d / total);
            float r = 0.43f - 0.17f * q;
            float end = total - d;
            if (end < 0.5f) r *= 0.8f + 0.2f * end / 0.5f;
            return r;
        }

        private void drawSnake(Canvas c, float cellPx) {
            int n = toPts.length;
            if (n == 0) return;
            float t = moveT();
            // 关节：0 = 蛇头（在上一格和这一格之间滑），1..n-1 = 各节格子中心，n = 尾巴末端（往前收）
            jx[0] = fromPts[0][0] + wrapD(toPts[0][0] - fromPts[0][0], COLS) * t;
            jy[0] = fromPts[0][1] + wrapD(toPts[0][1] - fromPts[0][1], ROWS) * t;
            float px = jx[0], py = jy[0];
            for (int i = 1; i < n; i++) {
                jx[i] = jx[i - 1] + wrapD(toPts[i][0] - px, COLS);
                jy[i] = jy[i - 1] + wrapD(toPts[i][1] - py, ROWS);
                px = toPts[i][0]; py = toPts[i][1];
            }
            jx[n] = jx[n - 1] + wrapD(fromPts[n - 1][0] - toPts[n - 1][0], COLS) * (1 - t);
            jy[n] = jy[n - 1] + wrapD(fromPts[n - 1][1] - toPts[n - 1][1], ROWS) * (1 - t);
            buildCurve(n + 1);
            if (cm < 2) return;
            float total = cd[cm - 1];

            float minX = 1e9f, maxX = -1e9f, minY = 1e9f, maxY = -1e9f;
            for (int i = 0; i < cm; i++) {
                if (cx[i] < minX) minX = cx[i];
                if (cx[i] > maxX) maxX = cx[i];
                if (cy[i] < minY) minY = cy[i];
                if (cy[i] > maxY) maxY = cy[i];
            }
            float dz = dizzyLevel();
            // 穿墙：伸出棋盘的部分在对面再画一次（多余的被裁掉）
            for (int oxi = -1; oxi <= 1; oxi++) {
                float offX = oxi * COLS;
                if (maxX + offX < -1.2f || minX + offX > COLS + 0.2f) continue;
                for (int oyi = -1; oyi <= 1; oyi++) {
                    float offY = oyi * ROWS;
                    if (maxY + offY < -1.2f || minY + offY > ROWS + 0.2f) continue;
                    for (int i = 0; i < cm; i++) {
                        float d = cd[i];
                        float k = appearAge < 3 ? Math.max(0, easeOutBack(clamp01((appearAge - d * 0.03f) / 0.32f))) : 1;
                        tx[i] = ui.X(BX + (cx[i] + offX + 0.5f) * CELL);
                        ty[i] = ui.Y(BY + (cy[i] + offY + 0.5f) * CELL);
                        tr[i] = bodyR(d, total) * cellPx * k * bulge(d, n);
                        tu[i] = total < 0.01f ? 0 : d / total;
                    }
                    drawTube(c, cm, cellPx * 0.055f, true);
                    // 节与节之间一道浅浅的缝，看得出一节一节
                    int sb = 1;
                    line.setStrokeWidth(cellPx * 0.05f);
                    for (int i = 1; i < cm && sb < n; i++) {
                        float b = sb + 0.5f;
                        if (cd[i] < b) continue;
                        float f = (b - cd[i - 1]) / (cd[i] - cd[i - 1]);
                        float sx = tx[i - 1] + (tx[i] - tx[i - 1]) * f, sy = ty[i - 1] + (ty[i] - ty[i - 1]) * f;
                        float ddx = tx[i] - tx[i - 1], ddy = ty[i] - ty[i - 1];
                        float dl = (float) Math.sqrt(ddx * ddx + ddy * ddy);
                        float r = tr[i] * 0.62f, nx = -ddy / dl * r, ny = ddx / dl * r;
                        line.setColor(Toon.dark(blend(NECK, TAIL, tu[i]), 0.86f));
                        c.drawLine(sx + nx - tr[i] * 0.05f, sy + ny - tr[i] * 0.1f, sx - nx - tr[i] * 0.05f, sy - ny - tr[i] * 0.1f, line);
                        sb++;
                        i--;
                    }
                    // 背上的小圆点：每节一个，跟着身体滑
                    int seg = 1;
                    for (int i = 1; i < cm && seg < n; i++) {
                        if (cd[i] < seg) continue;
                        float f = (seg - cd[i - 1]) / (cd[i] - cd[i - 1]);
                        float sx = tx[i - 1] + (tx[i] - tx[i - 1]) * f, sy = ty[i - 1] + (ty[i] - ty[i - 1]) * f;
                        float r = tr[i] * (seg % 2 == 0 ? 0.36f : 0.28f);
                        fill.setColor(withAlpha(SPOT, 0.85f));
                        c.drawCircle(sx - tr[i] * 0.05f, sy - tr[i] * 0.12f, r, fill);
                        seg++;
                        i--;   // 一段里可能有好几个点
                    }
                    // 蛇头
                    float hk = appearAge < 3 ? Math.max(0, easeOutBack(clamp01(appearAge / 0.32f))) : 1;
                    if (hk > 0.01f) {
                        float ang = visAngle + dz * 16 * (float) Math.sin(clock * 16);
                        float tongue = 0;
                        if (mouth < 0.05f && dz < 0.05f && state != OVER) {
                            float ph = clock % 2.6f;
                            if (ph < 0.4f) tongue = (float) Math.sin(Math.PI * ph / 0.4f);
                        }
                        drawHead(c, tx[0], ty[0], cellPx * 0.58f * hk, ang, dz > 0.05f ? EYE_DIZZY : EYE_OPEN,
                                mouth, tongue, cellPx * 0.055f, sq, dz);
                    }
                }
            }
        }

        /**
         * 画一条管子（蛇身）：tx/ty 屏幕坐标，tr 半径，tu 0（头）→1（尾）渐变。
         * 五遍：地上的影子 → 深色描边 → 下半边暗色 → 主色（往左上偏）→ 一条白色高光。从尾到头画。
         */
        private void drawTube(Canvas c, int m, float ow, boolean shadow) {
            Paint p = line;
            for (int pass = shadow ? 0 : 1; pass < 5; pass++) {
                for (int i = m - 2; i >= 0; i--) {
                    float r = (tr[i] + tr[i + 1]) * 0.5f;
                    if (r < 0.6f) continue;
                    float u = (tu[i] + tu[i + 1]) * 0.5f;
                    float dx = 0, dy = 0, wdt;
                    int col = blend(NECK, TAIL, u);
                    // 影子用不透明的「草地暗色」：半透明的线段在接缝处会叠出深一块浅一块
                    if (pass == 0) { p.setColor(SHADOW); wdt = 2 * r + 2 * ow; dx = r * 0.15f; dy = r * 0.5f; }
                    else if (pass == 1) { p.setColor(OL); wdt = 2 * r + 2 * ow; }
                    else if (pass == 2) { p.setColor(Toon.dark(col, 0.8f)); wdt = 2 * r; }
                    else if (pass == 3) { p.setColor(col); wdt = 2 * r * 0.78f; dx = -r * 0.05f; dy = -r * 0.16f; }
                    else {
                        if (u > 0.92f) continue;
                        p.setColor(blend(col, Color.WHITE, 0.72f - u * 0.4f));
                        wdt = r * 0.3f; dx = -r * 0.2f; dy = -r * 0.46f;
                    }
                    p.setStrokeWidth(wdt);
                    c.drawLine(tx[i + 1] + dx, ty[i + 1] + dy, tx[i] + dx, ty[i] + dy, p);
                }
            }
        }

        private static final int EYE_OPEN = 0, EYE_DIZZY = 1, EYE_SLEEP = 2, EYE_HAPPY = 3;

        /**
         * 蛇头（屏幕像素）：ang 前进方向（度），mouth 张嘴 0..1，tongue 吐舌头 0..1，sqz 弹簧（>0 横向鼓起），
         * dz 晕的程度（头上转小星星）。明暗、高光固定在左上，眼珠朝前看。
         */
        private void drawHead(Canvas c, float x, float y, float R, float ang, int eyes, float mouthOpen,
                              float tongue, float ow, float sqz, float dz) {
            drawHead(c, x, y, R, ang, eyes, mouthOpen, tongue, ow, sqz, dz, false);
        }

        private void drawHead(Canvas c, float x, float y, float R, float ang, int eyes, float mouthOpen,
                              float tongue, float ow, float sqz, float dz, boolean front) {
            double ra = Math.toRadians(ang);
            float fx = (float) Math.cos(ra), fy = (float) Math.sin(ra);
            float sxk = 1.06f * (1 - 0.4f * sqz), syk = 0.97f * (1 + sqz);
            if (front) { drawFrontHead(c, x, y, R, fx, fy, eyes, mouthOpen, tongue, ow); return; }
            // 舌头（先画，从头底下伸出来）
            if (tongue > 0.01f) {
                c.save();
                c.translate(x, y);
                c.rotate(ang);
                float L = R * (0.8f + 0.6f * tongue);
                for (int pass = 0; pass < 2; pass++) {
                    line.setColor(pass == 0 ? OL : 0xFFFF6F91);
                    line.setStrokeWidth(pass == 0 ? R * 0.2f : R * 0.09f);
                    c.drawLine(R * 0.6f, 0, L, 0, line);
                    c.drawLine(L, 0, L + R * 0.2f * tongue, -R * 0.13f * tongue, line);
                    c.drawLine(L, 0, L + R * 0.2f * tongue, R * 0.13f * tongue, line);
                }
                c.restore();
            }
            // 头：沿前进方向略长的圆，弹簧压扁
            c.save();
            c.translate(x, y);
            c.rotate(ang);
            c.scale(sxk, syk);
            c.rotate(-ang);
            headBase(c, 0, 0, R, ow);
            c.restore();

            // 腮红 + 嘴（跟着头转）
            c.save();
            c.translate(x, y);
            c.rotate(ang);
            c.scale(sxk, syk);
            fill.setColor(BLUSH);
            c.drawCircle(-R * 0.08f, -R * 0.66f, R * 0.17f, fill);
            c.drawCircle(-R * 0.08f, R * 0.66f, R * 0.17f, fill);
            if (mouthOpen > 0.03f) {
                float mx = R * 0.66f, rx = R * (0.08f + 0.2f * mouthOpen), ry = R * (0.1f + 0.3f * mouthOpen);
                fill.setColor(OL);
                rect.set(mx - rx - ow, -ry - ow, mx + rx + ow, ry + ow);
                c.drawOval(rect, fill);
                fill.setColor(0xFFB23A48);
                rect.set(mx - rx, -ry, mx + rx, ry);
                c.drawOval(rect, fill);
                fill.setColor(0xFFFF8FA3);
                rect.set(mx - rx * 0.7f, -ry * 0.1f, mx + rx * 0.5f, ry * 0.8f);
                c.drawOval(rect, fill);
            } else {
                line.setColor(OL);
                line.setStrokeWidth(R * 0.08f);
                rect.set(R * 0.28f, -R * 0.3f, R * 0.84f, R * 0.3f);
                c.drawArc(rect, -38, 76, false, line);
            }
            c.restore();

            // 眼睛（屏幕方向画：高光一直在左上）
            for (int side = -1; side <= 1; side += 2) {
                float lx = R * 0.2f * sxk, ly = R * 0.42f * side * syk;
                float ex = x + lx * fx - ly * fy, ey = y + lx * fy + ly * fx;
                float er = R * 0.3f;
                if (eyes == EYE_SLEEP || eyes == EYE_HAPPY) {
                    line.setColor(OL);
                    line.setStrokeWidth(R * 0.09f);
                    rect.set(ex - er * 0.75f, ey - er * 0.6f, ex + er * 0.75f, ey + er * 0.6f);
                    if (eyes == EYE_SLEEP) c.drawArc(rect, 20, 140, false, line);   // ︶ 闭着眼
                    else c.drawArc(rect, 200, 140, false, line);                    // ︵ 笑眯眯
                    continue;
                }
                fill.setColor(OL);
                c.drawCircle(ex, ey, er + ow * 0.8f, fill);
                fill.setColor(Color.WHITE);
                c.drawCircle(ex, ey, er, fill);
                if (eyes == EYE_DIZZY) {   // 蚊香眼，一直转
                    c.save();
                    c.translate(ex, ey);
                    c.rotate(clock * 360 * side);
                    float k = er * 0.85f / 100f;
                    c.scale(k, k);
                    line.setColor(PUPIL);
                    line.setStrokeWidth(R * 0.07f / k);
                    c.drawPath(pSpiral, line);
                    c.restore();
                } else {
                    float pxx = ex + fx * er * 0.32f, pyy = ey + fy * er * 0.32f;
                    fill.setColor(PUPIL);
                    c.drawCircle(pxx, pyy, er * 0.58f, fill);
                    fill.setColor(Color.WHITE);
                    c.drawCircle(pxx - er * 0.2f, pyy - er * 0.24f, er * 0.22f, fill);
                    c.drawCircle(pxx + er * 0.16f, pyy + er * 0.18f, er * 0.09f, fill);
                }
            }

            // 头上转圈的小星星
            if (dz > 0.01f) {
                for (int i = 0; i < 3; i++) {
                    double a = clock * 5 + i * Math.PI * 2 / 3;
                    float sx = x + (float) Math.cos(a) * R * 0.95f, sy = y - R * 1.1f + (float) Math.sin(a) * R * 0.3f;
                    float sr = R * 0.34f * dz;
                    line.setColor(OL);
                    line.setStrokeWidth(R * 0.1f);
                    ui.starRaw(c, sx, sy, sr, clock * 200, line);
                    fill.setColor(ACCENT);
                    ui.starRaw(c, sx, sy, sr, clock * 200, fill);
                }
            }
        }

        /** 头的底子：描边 → 下半暗色 → 主色（往左上偏）→ 白色高光。 */
        private void headBase(Canvas c, float x, float y, float R, float ow) {
            fill.setColor(OL);
            c.drawCircle(x, y, R + ow, fill);
            fill.setColor(Toon.dark(HEAD, 0.8f));
            c.drawCircle(x, y, R, fill);
            fill.setColor(HEAD);
            c.drawCircle(x - R * 0.05f, y - R * 0.1f, R * 0.85f, fill);
            fill.setColor(0xD8FFFFFF);
            rect.set(x - R * 0.62f, y - R * 0.66f, x - R * 0.2f, y - R * 0.4f);
            c.drawOval(rect, fill);
        }

        /** 正脸的蛇头（卡片上的小蛇抬起头看着小朋友）：(fx, fy) 是眼珠看的方向。 */
        private void drawFrontHead(Canvas c, float x, float y, float R, float fx, float fy, int eyes,
                                   float mouthOpen, float tongue, float ow) {
            float my = y + R * 0.4f;
            if (tongue > 0.01f) {   // 舌头从嘴里往下吐
                float L = my + R * (0.2f + 0.5f * tongue);
                for (int pass = 0; pass < 2; pass++) {
                    line.setColor(pass == 0 ? OL : 0xFFFF6F91);
                    line.setStrokeWidth(pass == 0 ? R * 0.2f : R * 0.09f);
                    c.drawLine(x, my, x, L, line);
                    c.drawLine(x, L, x - R * 0.13f * tongue, L + R * 0.18f * tongue, line);
                    c.drawLine(x, L, x + R * 0.13f * tongue, L + R * 0.18f * tongue, line);
                }
            }
            headBase(c, x, y, R, ow);
            fill.setColor(BLUSH);
            c.drawCircle(x - R * 0.6f, y + R * 0.24f, R * 0.17f, fill);
            c.drawCircle(x + R * 0.6f, y + R * 0.24f, R * 0.17f, fill);
            if (mouthOpen > 0.03f) {
                float rx = R * (0.12f + 0.12f * mouthOpen), ry = R * (0.08f + 0.16f * mouthOpen);
                fill.setColor(OL);
                rect.set(x - rx - ow, my - ry - ow, x + rx + ow, my + ry + ow);
                c.drawOval(rect, fill);
                fill.setColor(0xFFB23A48);
                rect.set(x - rx, my - ry, x + rx, my + ry);
                c.drawOval(rect, fill);
                fill.setColor(0xFFFF8FA3);
                rect.set(x - rx * 0.6f, my, x + rx * 0.6f, my + ry * 0.9f);
                c.drawOval(rect, fill);
            } else {
                line.setColor(OL);
                line.setStrokeWidth(R * 0.08f);
                rect.set(x - R * 0.2f, my - R * 0.26f, x + R * 0.2f, my + R * 0.06f);
                c.drawArc(rect, 25, 130, false, line);
            }
            for (int side = -1; side <= 1; side += 2) {
                float ex = x + side * R * 0.36f, ey = y - R * 0.1f, er = R * 0.3f;
                if (eyes == EYE_SLEEP || eyes == EYE_HAPPY) {
                    line.setColor(OL);
                    line.setStrokeWidth(R * 0.09f);
                    rect.set(ex - er * 0.75f, ey - er * 0.6f, ex + er * 0.75f, ey + er * 0.6f);
                    if (eyes == EYE_SLEEP) c.drawArc(rect, 20, 140, false, line);
                    else c.drawArc(rect, 200, 140, false, line);
                    continue;
                }
                fill.setColor(OL);
                c.drawCircle(ex, ey, er + ow * 0.8f, fill);
                fill.setColor(Color.WHITE);
                c.drawCircle(ex, ey, er, fill);
                float pxx = ex + fx * er * 0.3f, pyy = ey + fy * er * 0.3f;
                fill.setColor(PUPIL);
                c.drawCircle(pxx, pyy, er * 0.58f, fill);
                fill.setColor(Color.WHITE);
                c.drawCircle(pxx - er * 0.2f, pyy - er * 0.24f, er * 0.22f, fill);
                c.drawCircle(pxx + er * 0.16f, pyy + er * 0.18f, er * 0.09f, fill);
            }
        }

        /** 卡片上的小蛇（虚拟坐标）：身体轻轻扭，expr 表情。 */
        private void drawMascot(Canvas c, float mx, float my, float sc, int expr) {
            int m = 34;
            float wig = expr == EYE_SLEEP ? 0.35f : 1;
            for (int i = 0; i < m; i++) {
                float s = 1 - i / (float) (m - 1);   // 0 尾巴 → 1 头
                float vx = mx + (-190 + 330 * s) * sc;
                float vy = my + ((float) Math.sin(s * 5.6f - clock * 2.4f * wig) * 30 * (1.1f - 0.7f * s) - 40 * s * s + 20) * sc;
                tx[i] = ui.X(vx);
                ty[i] = ui.Y(vy);
                tr[i] = (11 + 17 * (float) Math.pow(s, 0.7f)) * sc * ui.s;
                tu[i] = 1 - s;
            }
            drawTube(c, m, 3.4f * sc * ui.s, false);
            for (int i = 3; i < m - 3; i += 4) {
                fill.setColor(withAlpha(SPOT, 0.85f));
                c.drawCircle(tx[i] - tr[i] * 0.05f, ty[i] - tr[i] * 0.12f, tr[i] * (i % 8 == 3 ? 0.36f : 0.28f), fill);
            }
            float ang = (float) Math.toDegrees(Math.atan2(ty[0] - ty[3], tx[0] - tx[3]));
            float tongue = 0, mo = 0;
            if (expr == EYE_OPEN) {
                float ph = clock % 2.2f;
                if (ph < 0.45f) tongue = (float) Math.sin(Math.PI * ph / 0.45f);
            } else if (expr == EYE_HAPPY) mo = 0.55f + 0.15f * (float) Math.sin(clock * 6);
            float bob = (float) Math.sin(clock * 2.4f * wig) * 4 * sc * ui.s;
            drawHead(c, tx[0], ty[0] - 6 * sc * ui.s + bob, 44 * sc * ui.s, ang, expr, mo, tongue, 3.4f * sc * ui.s, 0, 0, true);
            if (expr == EYE_SLEEP) {   // Zzz 慢慢飘上去
                for (int i = 0; i < 3; i++) {
                    float ph = (clock * 0.5f + i / 3f) % 1;
                    float a = ph < 0.2f ? ph / 0.2f : 1 - easeInCubic((ph - 0.2f) / 0.8f);
                    float zx = (tx[0] - ui.X(0)) / ui.s + 50 + ph * 60, zy = (ty[0] - ui.Y(0)) / ui.s - 30 - easeOutCubic(ph) * 50;
                    ui.label(c, "z", zx, zy, (26 + 14 * i) * (0.7f + 0.3f * ph), withAlpha(0xFF7E8CE0, a), withAlpha(Color.WHITE, a), Paint.Align.CENTER);
                }
            }
        }

        // ---- HUD ----

        private float pw(String longest) {
            ui.text.setTextSize(36);
            return ui.text.measureText(longest) + 64 + 4 + 30;
        }

        private void drawHud(Canvas c) {
            float y = 18;
            int sn = Math.round(shownScore);
            if (sn != hudScoreN) { hudScoreN = sn; hudScore = "得分 " + sn; }
            if (best != hudBestN) { hudBestN = best; hudBest = "最高 " + best; }
            float wa = pw("得分 8888"), wb = pw("最高 8888");
            ui.pill(c, 60, y, wa, "🍎", hudScore, 0xFFFF7043, scorePulse);
            ui.pill(c, 1540 - wb, y, wb, "🏆", hudBest, 0xFFFFB300, bestPulse);
            if (baby) ui.pill(c, 60 + wa + 14, y, pw("宝宝模式"), "👶", "宝宝模式", 0xFFFF7FAA, 0);
        }

        // ---- 卡片 ----

        private static final int CARD_INK = 0xFF6D5A63;

        /** t：弹出进度（ui 卡片自带淡入 + 升起 + 回弹）；out：收起进度（缩小下沉 + 淡出）。 */
        private void drawCard(Canvas c, int w, int h, int kind, float t, float out) {
            float o = easeInCubic(out);
            int save = c.save();
            if (out > 0) {
                c.saveLayerAlpha(0, 0, w, h, (int) (255 * (1 - o)));
                c.translate(0, o * h * 0.05f);
                c.scale(1 - 0.12f * o, 1 - 0.12f * o, w / 2f, h / 2f);
            }
            float cw = kind == PAUSED ? 760 : 880, ch = kind == PAUSED ? 500 : kind == OVER ? 560 : 600;
            ui.beginCard(c, Math.max(0, t) * CARD_IN, cw, ch, kind == OVER ? 0xFFFF9F43 : 0xFF8BC34A);
            float top = H / 2 - ch / 2, mid = W / 2;
            float hk = 1 + 0.03f * (float) Math.sin(cardAge * 4);
            if (kind == PAUSED) {
                ui.title(c, "休息一下", mid, top + 98, 72, 0xFF43A047);
                drawMascot(c, mid - 40, top + 228, 0.85f, EYE_SLEEP);
                c.save();
                c.scale(hk, hk, ui.X(mid), ui.Y(top + 352));
                ui.button(c, mid, top + 352, 340, 80, "按 OK 键继续", 0xFF4CAF50, 1);
                c.restore();
                ui.hints(c, top + ch - 48, "返回键 退出", hintMusic, hintSound);
            } else if (kind == READY) {
                ui.title(c, "贪吃蛇", mid, top + 104, 88, 0xFF43A047);
                drawMascot(c, mid - 70, top + 245, 1, EYE_OPEN);
                // 小蛇面前的苹果，轻轻跳
                float ab = Math.abs((float) Math.sin(clock * 3)) * 12;
                fill.setColor(0x30305020);
                rect.set(ui.X(mid + 205), ui.Y(top + 276), ui.X(mid + 265), ui.Y(top + 290));
                c.drawOval(rect, fill);
                drawFruit(c, APPLE, ui.X(mid + 235), ui.Y(top + 238 - ab), 78 * ui.s, (float) Math.sin(clock * 2) * 6);
                c.save();
                c.scale(hk, hk, ui.X(mid), ui.Y(top + 385));
                ui.button(c, mid, top + 385, 340, 80, "按 OK 键开始", 0xFF4CAF50, 1);
                c.restore();
                ui.center(c, baby ? "方向键转弯 · 吃水果，长长长！" : "方向键转弯 · 吃水果 · 别咬到自己", mid, top + 470, 30, CARD_INK);
                ui.hints(c, top + ch - 48, hintMusic, hintSound);
            } else {
                String head = overRecord ? "新纪录！太棒啦！" : overScore >= 15 ? "好厉害！" : "差一点点！";
                ui.center(c, head, mid, top + 88, 48, Toon.OUTLINE);
                ui.title(c, overScore + " 分", mid, top + 172, 84, 0xFFFF7043);
                if (overRecord) {   // 「新纪录」小牌子晚一点弹出来
                    float rk = easeOutBack(clamp01((cardAge - 0.3f) / 0.35f));
                    if (rk > 0.01f) {
                        float px = mid + 250, py = top + 160;
                        c.save();
                        c.rotate(-8 * rk, ui.X(px), ui.Y(py));
                        c.scale(rk, rk, ui.X(px), ui.Y(py));
                        ui.pill(c, px - 80, py - 32, 160, "🏆", "纪录", 0xFFFF5722, 0);
                        c.restore();
                    }
                }
                drawMascot(c, mid - 40, top + 275, 0.9f, EYE_HAPPY);
                c.save();
                c.scale(hk, hk, ui.X(mid), ui.Y(top + 405));
                ui.button(c, mid, top + 405, 460, 80, "按 OK 键再玩一次吧", 0xFF4CAF50, 1);
                c.restore();
                ui.hints(c, top + ch - 48, hintMusic, hintSound);
            }
            ui.endCard(c);
            c.restoreToCount(save);
        }
    }
}
