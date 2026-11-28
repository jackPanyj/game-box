package com.jack.tvsnake;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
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
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.Random;

/**
 * 电视遥控器版贪吃蛇。
 * 开始画面：左右键切换「经典 / 障碍」模式，确认键（OK / Enter / 手柄 A）开始。
 * 游戏中：方向键转弯，确认键暂停 / 继续；返回键退出。
 * 为小朋友放宽：场地边缘可以穿过去；咬到自己（障碍模式下还有撞到石墙）才结束。
 * 障碍模式：开局有四道石墙，每吃 5 个果子再多一块石头（不会刷在蛇头前方）。
 * 宝宝模式（KidCare.baby()）：走得慢；咬到自己 / 撞到石头不会结束，只是晕一下、掉几节尾巴，
 * 晕完自动拐开继续玩；障碍模式石墙更短、每 10 个果子才加一块石头。最高分单独记。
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
    public boolean onKeyDown(int keyCode, KeyEvent event) {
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
        private static final int COLS = 32, ROWS = 18;
        private static final int READY = 0, RUNNING = 1, PAUSED = 2, OVER = 3;
        private static final int CLASSIC = 0, OBSTACLE = 1;
        private static final String[] MODE_NAMES = {"经典模式", "障碍模式"};
        private static final int[][] DIRS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}; // 上 右 下 左
        private static final float CARD_IN = 0.38f, CARD_OUT = 0.22f;          // 卡片弹出 / 收起时长（秒）
        private static final float GULP_SPEED = 14f;                           // 吞下去的鼓包沿身体往后走的速度（节/秒）

        // 配色
        private static final int HEAD = Color.rgb(178, 255, 89);
        private static final int TAIL = Color.rgb(46, 125, 50);
        private static final int ACCENT = Color.rgb(255, 213, 79);
        private static final int TEXT_DIM = Color.argb(170, 255, 255, 255);

        static final class Pop { float x, y, age, life; String s; int color; }        // 飘字（格子坐标，age < 0 表示还没出现）
        static final class Spark { float x, y, vx, vy, age, life, r; int color; }   // 吃到苹果时的小火花
        static final class Ring { float x, y, age, life; int color; }               // 扩散的光圈
        static final class Lost { float x, y, age; }                                 // 宝宝模式撞到后掉下来的尾巴（age < 0 表示还没开始）

        // 宝宝模式
        private static final long DIZZY_MS = 1100;                                   // 撞到后晕多久
        private final boolean baby = KidCare.baby();
        private boolean dizzy;                                                       // 正在晕：下一步不走，先看能不能拐开
        private float dizzyAge = 9;
        private final ArrayList<Lost> lost = new ArrayList<>();

        private final LinkedList<int[]> snake = new LinkedList<>();
        private final ArrayDeque<Integer> pendingDirs = new ArrayDeque<>();
        private final boolean[][] wall = new boolean[COLS][ROWS];
        private final Random random = new Random();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int[] best = new int[2];
        private final Typeface bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);

        private int mode;
        private int dir = 1;
        private int foodX, foodY;
        private int score;
        private int state = READY;
        private boolean newRecord;
        private boolean soundOn;     // 音效
        private boolean musicOn;     // 背景音乐
        private Sfx sfx = new Sfx();
        private Music music = new Music();

        private Shader bgShader;
        private int shaderH = -1;

        // ---- 动画 ----
        private boolean frameScheduled, hidden;
        private long lastFrame;
        // 平滑移动：每一步记下「上一步」和「这一步」每节的格子，两步之间按时间插值
        private int[][] fromPts = new int[0][], toPts = new int[0][];
        private long stepAt;               // 这一步发生的时刻（uptimeMillis）
        private long stepDur = 200;        // 到下一步的间隔
        private float frozenT = 1;         // 暂停时停在的插值进度
        private final float[] jx = new float[COLS * ROWS + 2], jy = new float[COLS * ROWS + 2];
        // 各种计时
        private float shake, cardT, cardAge, outT = 1, scorePulse, bestPulse, shownScore;
        private float deathT, appearAge = 9, foodT = 1, modeT = 1, fadeT = 1, selAnim;
        private float sq, sqV, headKick = -1, visAngle;
        private float eatenAge = 9, eatenDur = 0.2f;
        private int eatenX, eatenY, cardKind = READY;
        private int overScore;             // 结算卡片上显示的分数（重开后卡片淡出时还显示这一局的）
        private boolean overRecord;
        private final float[][] rockAge = new float[COLS][ROWS];
        private final boolean[][] fadeWall = new boolean[COLS][ROWS];   // 换模式 / 重开时要淡出的旧石头
        private final ArrayList<float[]> gulps = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Spark> sparks = new ArrayList<>();
        private final ArrayList<Ring> rings = new ArrayList<>();

        private final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (state != RUNNING) return;
                step();
                invalidate();
                if (state == RUNNING) handler.postDelayed(this, stepDur);   // step() 里已经算好（正常 = stepDelay()，晕的时候更长）
            }
        };

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("snake", Context.MODE_PRIVATE);
            best[CLASSIC] = prefs.getInt(bestKey(CLASSIC), 0);
            best[OBSTACLE] = prefs.getInt(bestKey(OBSTACLE), 0);
            mode = CLASSIC;   // 每次打开都从经典模式开始
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            setFocusable(true);
            text.setTypeface(bold);
            text.setFontFeatureSettings("tnum");   // 等宽数字：分数变化时 HUD 不晃
            reset();
            appearAge = 0;      // 打开时蛇从头到尾弹出来
            selAnim = mode;
            cardKind = READY;
            cardT = 0;
        }

        // ---------------------------------------------------------------- 游戏逻辑

        private void reset() {
            for (int x = 0; x < COLS; x++) System.arraycopy(wall[x], 0, fadeWall[x], 0, ROWS);   // 记下旧石头
            snake.clear();
            int cy = ROWS - 4;   // 靠下起步，不和开始画面的卡片重叠太多
            for (int i = 0; i < 4; i++) snake.add(new int[]{8 - i, cy});
            dir = 1;
            pendingDirs.clear();
            score = 0;
            newRecord = false;
            for (boolean[] col : wall) Arrays.fill(col, false);
            if (mode == OBSTACLE) buildArena();
            placeFood();

            // 石头：新出现的从中间往外依次弹出来，消失的淡出，没变的保持不动
            for (int x = 0; x < COLS; x++)
                for (int y = 0; y < ROWS; y++) {
                    boolean was = fadeWall[x][y];
                    if (wall[x][y] && !was) rockAge[x][y] = -0.018f * (Math.abs(x - COLS / 2) + Math.abs(y - ROWS / 2));
                    fadeWall[x][y] = was && !wall[x][y];
                }
            fadeT = 0;
            toPts = snake.toArray(new int[0][]);
            fromPts = toPts;
            frozenT = 1;
            foodT = 0;
            shownScore = 0;
            deathT = 0;
            gulps.clear(); pops.clear(); sparks.clear();
            eatenAge = 9; headKick = -1; sq = sqV = 0;
            visAngle = 0;
            dizzy = false; dizzyAge = 9; lost.clear();
        }

        /** 宝宝模式的最高分单独存，不覆盖普通模式的纪录。 */
        private String bestKey(int m) {
            return (m == OBSTACLE ? "best_obstacle" : "best") + (baby ? "_baby" : "");
        }

        /** 障碍模式开局：上下两道横墙 + 左右两道竖墙，中间和四角留出通道。 */
        private void buildArena() {
            if (baby) {   // 宝宝模式：石墙短一半
                for (int x = 12; x <= 19; x++) { wall[x][4] = true; wall[x][12] = true; }
                for (int y = 7; y <= 9; y++) { wall[4][y] = true; wall[27][y] = true; }
                return;
            }
            for (int x = 9; x <= 22; x++) { wall[x][4] = true; wall[x][12] = true; }
            for (int y = 6; y <= 10; y++) { wall[4][y] = true; wall[27][y] = true; }
        }

        /** 越吃越快：从每步 200ms 降到最快 90ms；障碍模式稍慢一点，给小朋友反应时间。 */
        private long stepDelay() {
            if (baby) return Math.max(170, (mode == OBSTACLE ? 320 : 300) - score * 4);   // 宝宝模式：慢很多，最快也只到 170ms
            int base = mode == OBSTACLE ? 220 : 200;
            return Math.max(90, base - score * 6);
        }

        private boolean onSnake(int x, int y) {
            for (int[] p : snake) if (p[0] == x && p[1] == y) return true;
            return false;
        }

        private void placeFood() {
            for (int tries = 0; tries < 2000; tries++) {
                int x = random.nextInt(COLS), y = random.nextInt(ROWS);
                if (!wall[x][y] && !onSnake(x, y)) { foodX = x; foodY = y; return; }
            }
        }

        private void sound(int id) {
            if (soundOn && sfx != null) sfx.play(id);
        }

        /** 加一块新石头：不压蛇、不压果子，也不放在蛇头前方 4 格以内或紧挨蛇头的地方。 */
        private void addRandomRock() {
            int[] head = snake.getFirst();
            for (int tries = 0; tries < 500; tries++) {
                int x = random.nextInt(COLS), y = random.nextInt(ROWS);
                if (wall[x][y] || onSnake(x, y) || (x == foodX && y == foodY)) continue;
                if (Math.abs(x - head[0]) + Math.abs(y - head[1]) <= 2) continue;
                boolean ahead = false;
                for (int k = 1; k <= 4; k++) {
                    int ax = (head[0] + DIRS[dir][0] * k + COLS) % COLS;
                    int ay = (head[1] + DIRS[dir][1] * k + ROWS) % ROWS;
                    if (ax == x && ay == y) { ahead = true; break; }
                }
                if (ahead) continue;
                wall[x][y] = true;
                rockAge[x][y] = 0;                                   // 新石头弹出来 + 一圈灰尘
                addRing(x + 0.5f, y + 0.5f, 0, Color.rgb(190, 184, 200));
                sound(Sfx.ROCK);
                return;
            }
        }

        private void step() {
            int[][] old = toPts;
            if (!pendingDirs.isEmpty()) dir = pendingDirs.poll();
            else if (dizzy) unblock();                          // 晕完了小朋友没拐弯：自动拐到能走的方向
            dizzy = false;
            int[] head = snake.getFirst();
            int nx = (head[0] + DIRS[dir][0] + COLS) % COLS;   // 边缘可以穿过去
            int ny = (head[1] + DIRS[dir][1] + ROWS) % ROWS;
            if (wall[nx][ny]) { if (baby) bump(); else gameOver(); return; }
            boolean eat = nx == foodX && ny == foodY;
            int[] tail = eat ? null : snake.removeLast();       // 先移走尾巴，追着尾巴走不算咬到
            if (onSnake(nx, ny)) {
                if (baby) { if (tail != null) snake.addLast(tail); bump(); }
                else gameOver();
                return;
            }
            snake.addFirst(new int[]{nx, ny});
            if (eat) {
                score++;
                if (baby && score > best[mode]) {   // 宝宝模式不会结束，边吃边存纪录
                    if (!newRecord) { newRecord = true; bestPulse = 1; }
                    best[mode] = score;
                    prefs.edit().putInt(bestKey(mode), score).apply();
                }
                sound(Sfx.EAT);
                if (music != null) music.setSpeed(1f + Math.min(score, 30) * 0.01f);   // 越吃音乐越快
                if (mode == OBSTACLE && score % (baby ? 10 : 5) == 0) addRandomRock();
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
                // 蛇头要再滑一步才真正碰到苹果，吃的特效都等这一下
                float arrive = stepDur / 1000f;
                eatenX = nx; eatenY = ny; eatenAge = 0; eatenDur = arrive;
                foodT = -arrive / 0.4f;           // 新苹果等旧的被吞掉再弹出来
                headKick = arrive;                // 到时候蛇头鼓一下
                gulps.add(new float[]{-arrive});  // 鼓包沿身体往后传
                addRing(nx + 0.5f, ny + 0.5f, -arrive, Color.rgb(255, 213, 79));
                for (int i = 0; i < 8; i++) {
                    Spark s = new Spark();
                    double a = i * Math.PI / 4 + random.nextFloat() * 0.5;
                    float sp = 2.5f + random.nextFloat() * 2f;
                    s.x = nx + 0.5f; s.y = ny + 0.5f;
                    s.vx = (float) Math.cos(a) * sp; s.vy = (float) Math.sin(a) * sp;
                    s.age = -arrive; s.life = 0.45f + random.nextFloat() * 0.2f;
                    s.r = 0.09f + random.nextFloat() * 0.06f;
                    s.color = i % 2 == 0 ? Color.rgb(255, 138, 128) : Color.rgb(255, 224, 130);
                    sparks.add(s);
                }
                Pop p = new Pop();
                p.x = nx + 0.5f; p.y = ny - 0.1f; p.age = -arrive; p.life = 0.8f; p.s = "+1"; p.color = HEAD;
                pops.add(p);
            }
        }

        private void addRing(float x, float y, float age, int color) {
            Ring r = new Ring();
            r.x = x; r.y = y; r.age = age; r.life = 0.45f; r.color = color;
            rings.add(r);
        }

        /** 宝宝模式撞到了：原地晕一下，尾巴掉几节（最少留 3 节），不结束。 */
        private void bump() {
            dizzy = true;
            dizzyAge = 0;
            pendingDirs.clear();                                // 晕的时候按的方向才算数
            int drop = Math.min(3, snake.size() - 3);
            for (int i = 0; i < drop; i++) {
                int[] p = snake.removeLast();
                Lost l = new Lost();
                l.x = p[0]; l.y = p[1]; l.age = -i * 0.08f;     // 从尾巴尖开始一节节弹掉
                lost.add(l);
            }
            toPts = snake.toArray(new int[0][]);
            fromPts = toPts;                                    // 原地不动
            stepAt = SystemClock.uptimeMillis();
            stepDur = DIZZY_MS;
            shake = 0.2f;
            sqV += 6;                                           // 蛇头压扁一下
            int[] h = snake.getFirst();
            Pop p = new Pop();
            p.x = h[0] + 0.5f; p.y = h[1] - 0.1f; p.age = 0; p.life = 1.0f; p.s = "晕乎乎~"; p.color = ACCENT;
            pops.add(p);
            sound(Sfx.ROCK);
        }

        /** 晕完后如果前面还是石头或身体，换一个能走的方向（优先左右拐）。 */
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
            if (wall[nx][ny]) return false;
            int[] last = snake.getLast();
            for (int[] p : snake) if (p != last && p[0] == nx && p[1] == ny) return false;   // 尾巴尖会让开
            return true;
        }

        private void gameOver() {
            state = OVER;
            if (score > best[mode]) {
                best[mode] = score;
                newRecord = true;
                prefs.edit().putInt(bestKey(mode), score).apply();
            }
            if (music != null) music.pause();
            sound(newRecord ? Sfx.RECORD : Sfx.OVER);

            // 死亡动画：停在上一步结束的位置，抖一下，然后从头到尾一节节缩没，最后弹出结算卡片
            fromPts = toPts;
            overScore = score;
            overRecord = newRecord;
            shake = 0.35f;
            deathT = 0;
            if (newRecord) bestPulse = 1;
            int n = toPts.length;
            float delay = 0.3f + n * deathPer(n) + 0.25f;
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
                if (wasOver) appearAge = 0;   // 上一局的蛇已经缩没了，新蛇弹出来
                sound(Sfx.START);
                if (musicOn && music != null) music.restart();
            } else {
                sound(Sfx.CLICK);   // 暂停后继续
                if (musicOn && music != null) music.resume();
            }
            outT = 0;               // 卡片淡出收起
            state = RUNNING;
            handler.removeCallbacks(tick);
            long delay = stepDelay();
            if (fresh) {
                stepAt = now;
                stepDur = delay;
            } else {
                // 从暂停的位置接着滑，下一步只等剩下的那段时间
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

        private void toggleSound() {
            soundOn = !soundOn;
            prefs.edit().putBoolean("sound", soundOn).apply();
            sound(Sfx.CLICK);
            invalidate();
        }

        private void toggleMusic() {
            musicOn = !musicOn;
            prefs.edit().putBoolean("music", musicOn).apply();
            sound(Sfx.CLICK);
            invalidate();
        }

        private void switchMode() {
            sound(Sfx.CLICK);
            boolean wasOver = state == OVER;
            mode = 1 - mode;
            state = READY;
            reset();
            if (wasOver) appearAge = 0;
            cardKind = READY;
            if (cardT < 0) { cardT = 0; cardAge = 0; }   // 死亡动画还没播完就换模式：卡片直接弹出来
            modeT = 0;
            invalidate();
        }

        private void turn(int newDir) {
            // 以最后一个待执行方向为准，避免一帧内连按两次把蛇掉头
            int last = pendingDirs.isEmpty() ? dir : pendingDirs.peekLast();
            if (newDir == last || (newDir + 2) % 4 == last) return;
            if (pendingDirs.size() < 2) pendingDirs.add(newDir);
        }

        boolean handleKey(int keyCode) {
            boolean menu = state == READY || state == OVER;
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP:    if (state == RUNNING) turn(0); else if (menu) toggleMusic(); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:  if (state == RUNNING) turn(2); else if (menu) toggleSound(); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: if (state == RUNNING) turn(1); else if (menu) switchMode(); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:  if (state == RUNNING) turn(3); else if (menu) switchMode(); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_BUTTON_START:
                case KeyEvent.KEYCODE_SPACE:
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    if (state == RUNNING) { pauseIfRunning(); sound(Sfx.CLICK); }
                    else if (state == OVER && cardT < 0.15f) {
                        // 结算卡片还没弹出来：先跳过死亡动画，避免手快直接开了下一局
                        if (cardT < 0) { cardT = 0; cardAge = 0; deathT = 99; }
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
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.033f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();   // 苹果一直在轻轻跳、蛇在格子之间滑，按屏幕刷新率一直画；切到后台时停
        }

        /** 当前这一步的插值进度 0→1（线性：蛇匀速前进，不然每格都会一顿一顿的）。 */
        private float moveT() {
            if (state != RUNNING) return frozenT;
            return clamp01((SystemClock.uptimeMillis() - stepAt) / (float) Math.max(1, stepDur));
        }

        /** 蛇头现在朝哪个方向滑。 */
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
            if (state != PAUSED) {   // 暂停时场上的特效也停住
                for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
                for (Iterator<Spark> it = sparks.iterator(); it.hasNext(); ) {
                    Spark s = it.next();
                    s.age += dt;
                    if (s.age > 0) {
                        s.x += s.vx * dt; s.y += s.vy * dt;
                        float drag = Math.max(0, 1 - dt * 4);
                        s.vx *= drag; s.vy *= drag;
                    }
                    if (s.age >= s.life) it.remove();
                }
                for (Iterator<Ring> it = rings.iterator(); it.hasNext(); ) { Ring r = it.next(); r.age += dt; if (r.age >= r.life) it.remove(); }
                for (Iterator<Lost> it = lost.iterator(); it.hasNext(); ) { Lost l = it.next(); l.age += dt; if (l.age >= 0.55f) it.remove(); }
                if (dizzyAge < 9) dizzyAge += dt;
                int n = toPts.length;
                for (Iterator<float[]> it = gulps.iterator(); it.hasNext(); ) {
                    float[] g = it.next();
                    g[0] += dt;
                    if (g[0] * GULP_SPEED > n + 3) it.remove();
                }
                eatenAge += dt;
                foodT = Math.min(1, foodT + dt / 0.4f);
                if (headKick > 0) {
                    headKick -= dt;
                    if (headKick <= 0) { headKick = -1; sqV += 7; scorePulse = 1; }   // 蛇头碰到苹果：鼓一下
                }
                for (int x = 0; x < COLS; x++)
                    for (int y = 0; y < ROWS; y++)
                        if (rockAge[x][y] < 5) rockAge[x][y] += dt;
            }
            // 弹簧：sq > 0 横向鼓起，< 0 拉长
            float acc = -260 * sq - 16 * sqV;
            sqV += acc * dt;
            sq += sqV * dt;
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            bestPulse = Math.max(0, bestPulse - dt * 2.5f);
            if (state != RUNNING) {   // 收起时停在当时的弹出进度，只弹了一半的卡片不会突然变满
                cardT = Math.min(1, cardT + dt / CARD_IN);
                cardAge += dt;
            }
            outT = Math.min(1, outT + dt / CARD_OUT);
            if (appearAge < 9) appearAge += dt;
            modeT = Math.min(1, modeT + dt / 0.3f);
            fadeT = Math.min(1, fadeT + dt / 0.3f);
            selAnim += (mode - selAnim) * Math.min(1, dt * 14);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            if (state == OVER && deathT < 50) deathT += dt;
            // 转弯时眼睛平滑转过去
            float target = (headDirIdx() - 1) * 90f;
            float diff = ((target - visAngle) % 360 + 540) % 360 - 180;
            visAngle += diff * Math.min(1, dt * 20);
        }

        // ---------------------------------------------------------------- 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : (t > 1 ? 1 : t); }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        private static float wrapD(float d, int size) {
            if (d > size / 2f) return d - size;
            if (d < -size / 2f) return d + size;
            return d;
        }

        private static int withAlpha(int col, float a) {
            return (col & 0x00FFFFFF) | ((int) (Color.alpha(col) * clamp01(a)) << 24);
        }

        /** 带透明度的颜色混合。 */
        private static int mixArgb(int a, int b, float t) {
            return Color.argb(
                    (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                    (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private static float deathPer(int n) { return Math.min(0.06f, 0.7f / Math.max(1, n)); }

        /** 死亡动画里第 k 节的进度 0→1：先停 0.3 秒抖一下，再从头到尾依次缩没。 */
        private float deathLocal(int k, int n) {
            return clamp01((deathT - 0.3f - k * deathPer(n)) / 0.28f);
        }

        /** 第 k 节的缩放：出场时依次弹出来，死亡时先鼓一下再缩没。 */
        private float segScale(int k, int n) {
            float s = 1;
            if (appearAge < 3) s *= easeOutBack(clamp01((appearAge - k * 0.03f) / 0.32f));
            if (state == OVER) {
                float lt = deathLocal(k, n);
                s *= lt < 0.3f ? 1 + 0.25f * easeOutCubic(lt / 0.3f) : 1.25f * (1 - easeInCubic((lt - 0.3f) / 0.7f));
            }
            return s;
        }

        private float segAlpha(int k, int n) {
            if (state != OVER) return 1;
            float lt = deathLocal(k, n);
            return lt < 0.3f ? 1 : 1 - easeInCubic((lt - 0.3f) / 0.7f);
        }

        /** 吞下去的鼓包：经过第 k 节时这一节变粗。 */
        private float bulge(int k) {
            float f = 1;
            int n = toPts.length;
            for (float[] g : gulps) {
                if (g[0] < 0) continue;
                float p = g[0] * GULP_SPEED;
                float amp = 0.42f * (1 - 0.6f * Math.min(1, p / (n + 1)));
                float d = k - p;
                f += amp * (float) Math.exp(-d * d / 1.2f);
            }
            return f;
        }

        // ---------------------------------------------------------------- 绘制

        private static int blend(int a, int b, float t) {
            return Color.rgb(
                    (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            long now = SystemClock.uptimeMillis();

            // 背景：深青色竖向渐变
            if (shaderH != h) {
                bgShader = new LinearGradient(0, 0, 0, h,
                        new int[]{Color.rgb(15, 32, 39), Color.rgb(32, 58, 67), Color.rgb(44, 83, 100)},
                        null, Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bgShader);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            float top = h * 0.12f;
            float cell = Math.min((w * 0.94f) / COLS, (h - top - h * 0.03f) / ROWS);
            float bw = cell * COLS, bh = cell * ROWS;
            float bx = (w - bw) / 2f, by = top + (h - top - bh) / 2f - h * 0.005f;
            // 撞到时整块棋盘抖一下（衰减的正弦，比随机抖动顺眼）
            float ox = bx, oy = by;
            if (shake > 0) {
                float amp = cell * 0.4f * (shake / 0.35f);
                ox += (float) Math.sin(shake * 90) * amp;
                oy += (float) Math.cos(shake * 70) * amp * 0.5f;
            }

            // 棋盘：半透明圆角面板 + 细点阵
            float br = cell * 0.6f;
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(ox - cell * 0.15f, oy - cell * 0.05f, ox + bw + cell * 0.15f, oy + bh + cell * 0.3f);
            c.drawRoundRect(rect, br, br, paint);                       // 底部阴影
            paint.setColor(Color.argb(28, 255, 255, 255));
            rect.set(ox - cell * 0.15f, oy - cell * 0.15f, ox + bw + cell * 0.15f, oy + bh + cell * 0.15f);
            c.drawRoundRect(rect, br, br, paint);
            paint.setColor(Color.argb(22, 255, 255, 255));
            for (int y = 0; y < ROWS; y++)
                for (int x = 0; x < COLS; x++)
                    c.drawCircle(ox + (x + 0.5f) * cell, oy + (y + 0.5f) * cell, cell * 0.07f, paint);

            drawRocks(c, ox, oy, cell);
            // 刚被吃掉的苹果：蛇头滑过来时慢慢被吞掉
            if (eatenAge < eatenDur) {
                float k = 1 - easeInCubic(clamp01(eatenAge / eatenDur));
                drawApple(c, ox + (eatenX + 0.5f) * cell, oy + (eatenY + 0.5f) * cell, cell, now, k);
            }
            if (foodT > 0) drawApple(c, ox + (foodX + 0.5f) * cell, oy + (foodY + 0.5f) * cell, cell, now, easeOutBack(foodT));
            drawRings(c, ox, oy, cell);

            drawLost(c, ox, oy, cell);
            c.save();
            c.clipRect(ox - cell * 0.15f, oy - cell * 0.15f, ox + bw + cell * 0.15f, oy + bh + cell * 0.15f);
            drawSnake(c, ox, oy, cell);
            c.restore();

            drawSparks(c, ox, oy, cell);
            drawPops(c, ox, oy, cell);
            drawHud(c, w, top, bx, bw, cell);

            if (state != RUNNING) {
                if (cardT > 0) drawCard(c, w, h, cardKind, cardT, 0);
            } else if (outT < 1 && cardT > 0) {
                drawCard(c, w, h, cardKind, cardT, outT);
            }
        }

        private void drawRock(Canvas c, float cx, float cy, float cell, float k, float a) {
            float half = cell * 0.44f * k, r = cell * 0.28f * k;
            float l = cx - half, t = cy - half, rr = cx + half, b = cy + half;
            paint.setColor(withAlpha(Color.rgb(62, 58, 72), a));               // 底部暗边
            rect.set(l, t + cell * 0.06f * k, rr, b);
            c.drawRoundRect(rect, r, r, paint);
            paint.setColor(withAlpha(Color.rgb(120, 114, 132), a));            // 石头主体
            rect.set(l, t, rr, b - cell * 0.08f * k);
            c.drawRoundRect(rect, r, r, paint);
            paint.setColor(withAlpha(Color.argb(90, 255, 255, 255), a));       // 高光
            rect.set(l + cell * 0.14f * k, t + cell * 0.12f * k, l + cell * 0.48f * k, t + cell * 0.32f * k);
            c.drawRoundRect(rect, cell * 0.1f * k, cell * 0.1f * k, paint);
        }

        private void drawRocks(Canvas c, float ox, float oy, float cell) {
            // 被拿掉的旧石头：缩小淡出
            if (fadeT < 1) {
                float e = easeInCubic(fadeT), k = 1 - 0.6f * e;
                for (int x = 0; x < COLS; x++)
                    for (int y = 0; y < ROWS; y++)
                        if (fadeWall[x][y]) drawRock(c, ox + (x + 0.5f) * cell, oy + (y + 0.5f) * cell, cell, k, 1 - e);
            }
            for (int x = 0; x < COLS; x++)
                for (int y = 0; y < ROWS; y++) {
                    if (!wall[x][y]) continue;
                    float age = rockAge[x][y];
                    if (age <= 0) continue;
                    float k = age < 0.35f ? easeOutBack(age / 0.35f) : 1;   // 弹出来
                    drawRock(c, ox + (x + 0.5f) * cell, oy + (y + 0.5f) * cell, cell, k, 1);
                }
        }

        private void drawApple(Canvas c, float cx, float cy, float cell, long now, float k) {
            if (k <= 0.02f) return;
            float pulse = 1f + 0.07f * (float) Math.sin(now / 160.0);
            float rad = cell * 0.40f * pulse * k;
            cy += (float) Math.sin(now / 300.0) * cell * 0.05f;   // 轻轻上下浮动
            // 光晕
            paint.setColor(Color.argb(45, 255, 82, 82));
            c.drawCircle(cx, cy, rad * 1.55f, paint);
            // 果身：径向渐变（先把画笔透明度恢复成不透明，否则会沿用光晕的半透明）
            paint.setColor(Color.WHITE);
            paint.setShader(new RadialGradient(cx - rad * 0.3f, cy - rad * 0.3f, rad * 1.5f,
                    Color.rgb(255, 138, 128), Color.rgb(229, 57, 53), Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy + rad * 0.05f, rad, paint);
            paint.setShader(null);
            // 高光
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(cx - rad * 0.38f, cy - rad * 0.32f, rad * 0.18f, paint);
            // 果柄和叶子
            paint.setColor(Color.rgb(109, 76, 65));
            rect.set(cx - rad * 0.07f, cy - rad * 1.25f, cx + rad * 0.07f, cy - rad * 0.75f);
            c.drawRoundRect(rect, rad * 0.07f, rad * 0.07f, paint);
            paint.setColor(Color.rgb(124, 179, 66));
            rect.set(cx + rad * 0.02f, cy - rad * 1.3f, cx + rad * 0.7f, cy - rad * 0.9f);
            c.drawOval(rect, paint);
        }

        private void drawRings(Canvas c, float ox, float oy, float cell) {
            paint.setStyle(Paint.Style.STROKE);
            for (Ring r : rings) {
                if (r.age < 0) continue;
                float t = r.age / r.life;
                paint.setStrokeWidth(cell * 0.1f * (1 - t) + 1);
                paint.setColor(withAlpha(r.color, 0.85f * (1 - t)));
                c.drawCircle(ox + r.x * cell, oy + r.y * cell, cell * (0.3f + 0.75f * easeOutCubic(t)), paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        /** 掉下来的尾巴：先鼓一下（easeOutBack），再缩小淡出（easeInCubic），同时往下掉一点。 */
        private void drawLost(Canvas c, float ox, float oy, float cell) {
            for (Lost l : lost) {
                if (l.age < 0) continue;
                float k, a = 1;
                if (l.age < 0.18f) k = 1 + 0.3f * easeOutBack(l.age / 0.18f);
                else { float t = clamp01((l.age - 0.18f) / 0.37f); k = 1.3f * (1 - easeInCubic(t)); a = 1 - easeInCubic(t); }
                float drop = 0.35f * easeInCubic(clamp01(l.age / 0.55f));
                paint.setColor(withAlpha(TAIL, a));
                c.drawCircle(ox + (l.x + 0.5f) * cell, oy + (l.y + 0.5f + drop) * cell, cell * 0.3f * k, paint);
            }
        }

        private void drawSparks(Canvas c, float ox, float oy, float cell) {
            for (Spark s : sparks) {
                if (s.age < 0) continue;
                float t = s.age / s.life;
                paint.setColor(withAlpha(s.color, 1 - easeInCubic(t)));
                c.drawCircle(ox + s.x * cell, oy + s.y * cell, cell * s.r * (1 - 0.5f * t), paint);
            }
        }

        private void drawPops(Canvas c, float ox, float oy, float cell) {
            text.setTextAlign(Paint.Align.CENTER);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                if (p.age < 0) continue;
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float x = ox + p.x * cell, y = oy + (p.y - 1.0f * easeOutCubic(t)) * cell;
                float a = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
                text.setTextSize(cell * 0.75f);
                text.setColor(withAlpha(p.color, a));
                c.save();
                c.scale(k, k, x, y);
                c.drawText(p.s, x, y, text);
                c.restore();
            }
        }

        /** 画一段身体（格子坐标）；长度为 0 时画一个圆点当关节。 */
        private void seg(Canvas c, float ox, float oy, float cell, float x1, float y1, float x2, float y2) {
            float ax = ox + (x1 + 0.5f) * cell, ay = oy + (y1 + 0.5f) * cell;
            float bx = ox + (x2 + 0.5f) * cell, by = oy + (y2 + 0.5f) * cell;
            if (Math.abs(ax - bx) + Math.abs(ay - by) < 0.5f) {
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(ax, ay, paint.getStrokeWidth() / 2, paint);
                paint.setStyle(Paint.Style.STROKE);
            } else {
                c.drawLine(ax, ay, bx, by, paint);
            }
        }

        private void drawSnake(Canvas c, float ox, float oy, float cell) {
            int n = toPts.length;
            if (n == 0) return;
            float t = moveT();
            // 关节点：0 = 蛇头（在上一格和这一格之间滑），1..n-1 = 身体各节的格子中心，n = 尾巴末端（往前收）
            jx[0] = fromPts[0][0] + wrapD(toPts[0][0] - fromPts[0][0], COLS) * t;
            jy[0] = fromPts[0][1] + wrapD(toPts[0][1] - fromPts[0][1], ROWS) * t;
            for (int i = 1; i < n; i++) { jx[i] = toPts[i][0]; jy[i] = toPts[i][1]; }
            jx[n] = toPts[n - 1][0] + wrapD(fromPts[n - 1][0] - toPts[n - 1][0], COLS) * (1 - t);
            jy[n] = toPts[n - 1][1] + wrapD(fromPts[n - 1][1] - toPts[n - 1][1], ROWS) * (1 - t);

            float body = cell * 0.36f;           // 身体半径
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            // 从尾到头画，头压在最上面；颜色按连续位置渐变，滑动时不会一格一跳
            for (int k = n - 1; k >= 0; k--) {
                float u = Math.min(1, (k + t) / n);
                float s = segScale(k, n) * bulge(k);
                if (s <= 0.01f) continue;
                paint.setColor(withAlpha(blend(HEAD, TAIL, u), segAlpha(k, n)));
                paint.setStrokeWidth(2 * body * (1f - 0.25f * u) * s);   // 尾巴渐细
                float x1 = jx[k], y1 = jy[k], x2 = jx[k + 1], y2 = jy[k + 1];
                float dx = wrapD(x2 - x1, COLS), dy = wrapD(y2 - y1, ROWS);
                float ex = x1 + dx, ey = y1 + dy;
                seg(c, ox, oy, cell, x1, y1, ex, ey);
                // 穿墙的那一段：伸出棋盘的部分在另一边也画一截，看起来像从边上钻过去（多余的被裁掉）
                if (Math.min(x1, ex) < -0.001f) seg(c, ox, oy, cell, x1 + COLS, y1, ex + COLS, ey);
                if (Math.max(x1, ex) > COLS - 1 + 0.001f) seg(c, ox, oy, cell, x1 - COLS, y1, ex - COLS, ey);
                if (Math.min(y1, ey) < -0.001f) seg(c, ox, oy, cell, x1, y1 + ROWS, ex, ey + ROWS);
                if (Math.max(y1, ey) > ROWS - 1 + 0.001f) seg(c, ox, oy, cell, x1, y1 - ROWS, ex, ey - ROWS);
            }
            paint.setStyle(Paint.Style.FILL);

            // 蛇头 + 眼睛（穿墙时两边各画一个，被棋盘裁掉多余部分）
            float hs = segScale(0, n), ha = segAlpha(0, n);
            if (hs <= 0.01f) return;
            float hx = jx[0], hy = jy[0];
            drawHead(c, ox + (hx + 0.5f) * cell, oy + (hy + 0.5f) * cell, cell, hs, ha);
            if (hx < -0.001f) drawHead(c, ox + (hx + COLS + 0.5f) * cell, oy + (hy + 0.5f) * cell, cell, hs, ha);
            if (hx > COLS - 1 + 0.001f) drawHead(c, ox + (hx - COLS + 0.5f) * cell, oy + (hy + 0.5f) * cell, cell, hs, ha);
            if (hy < -0.001f) drawHead(c, ox + (hx + 0.5f) * cell, oy + (hy + ROWS + 0.5f) * cell, cell, hs, ha);
            if (hy > ROWS - 1 + 0.001f) drawHead(c, ox + (hx + 0.5f) * cell, oy + (hy - ROWS + 0.5f) * cell, cell, hs, ha);
        }

        private void drawHead(Canvas c, float hx, float hy, float cell, float s, float a) {
            c.save();
            c.translate(hx, hy);
            float dz = dizzyLevel();
            c.rotate(visAngle + dz * 14 * (float) Math.sin(dizzyAge * 18));   // 本地 +x 就是前进方向；晕的时候左右晃
            c.scale(s * (1 - 0.5f * sq), s * (1 + sq));      // 吃到东西：横向鼓起、纵向压扁
            paint.setColor(withAlpha(HEAD, a));
            c.drawCircle(0, 0, cell * 0.46f, paint);
            for (int side = -1; side <= 1; side += 2) {
                float ex = cell * 0.14f, ey = cell * 0.19f * side;
                if (state == OVER) {   // 撞晕了：X 眼睛
                    paint.setColor(withAlpha(Color.rgb(33, 33, 33), a));
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(cell * 0.06f);
                    float d = cell * 0.08f;
                    c.drawLine(ex - d, ey - d, ex + d, ey + d, paint);
                    c.drawLine(ex - d, ey + d, ex + d, ey - d, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else if (dz > 0.05f) {   // 晕乎乎：眼珠绕圈转
                    paint.setColor(withAlpha(Color.WHITE, a));
                    c.drawCircle(ex, ey, cell * 0.13f, paint);
                    double ang = dizzyAge * 14 * side;
                    paint.setColor(withAlpha(Color.rgb(33, 33, 33), a));
                    c.drawCircle(ex + (float) Math.cos(ang) * cell * 0.05f, ey + (float) Math.sin(ang) * cell * 0.05f, cell * 0.06f, paint);
                } else {
                    paint.setColor(withAlpha(Color.WHITE, a));
                    c.drawCircle(ex, ey, cell * 0.13f, paint);
                    paint.setColor(withAlpha(Color.rgb(33, 33, 33), a));
                    c.drawCircle(ex + cell * 0.04f, ey, cell * 0.07f, paint);
                }
            }
            c.restore();
            if (dz > 0.01f) {   // 头上转圈的小星星，弹出来再收回去
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(cell * 0.5f * dz);
                text.setColor(withAlpha(ACCENT, a * Math.min(1, dz * 1.5f)));
                for (int i = 0; i < 3; i++) {
                    double ang = dizzyAge * 6 + i * Math.PI * 2 / 3;
                    float px = hx + (float) Math.cos(ang) * cell * 0.6f, py = hy - cell * 0.55f + (float) Math.sin(ang) * cell * 0.18f;
                    c.drawText("★", px, py + cell * 0.17f * dz, text);
                }
            }
        }

        /** 晕的程度 0→1：开头 easeOutBack 弹出来，最后 0.3 秒 easeInCubic 收回去。 */
        private float dizzyLevel() {
            float d = DIZZY_MS / 1000f;
            if (dizzyAge >= d) return 0;
            if (dizzyAge < 0.25f) return Math.max(0, easeOutBack(dizzyAge / 0.25f));
            if (dizzyAge > d - 0.3f) return 1 - easeInCubic((dizzyAge - (d - 0.3f)) / 0.3f);
            return 1;
        }

        private float pw(String s, float size) {
            text.setTextSize(size);
            return text.measureText(s) + size * 1.4f;
        }

        private void drawPill(Canvas c, float cx, float cy, String s, float size, int fill, int fg) {
            pill(c, cx, cy, s, size, fill, fg, 1, 0);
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

        private void drawHud(Canvas c, int w, float top, float ox, float bw, float cell) {
            float size = top * 0.36f, cy = top * 0.52f;
            String sc = "得分 " + Math.round(shownScore), be = "最高 " + best[mode];
            // 宽度按「最多 5 位数」固定（数字用等宽字形），分数变化时胶囊不晃
            float wa = Math.max(pw("得分 88888", size), pw(sc, size));
            float wb = Math.max(pw("最高 88888", size), pw(be, size));
            int fill = Color.argb(40, 255, 255, 255);
            pill(c, ox + wa / 2, cy, sc, size, fill, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, ox + bw - wb / 2, cy, be, size, fill, ACCENT, 1 + 0.08f * (float) Math.sin(bestPulse * Math.PI), wb);
            if (baby) {   // 宝宝模式标记：紧跟在得分后面，固定宽度
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, ox + wa + size * 0.6f + wbb / 2, cy, bs, size, fill, Color.rgb(255, 205, 210), 1, wbb);
            }
            // 模式名：切换时弹一下
            float k = 0.7f + 0.3f * easeOutBack(modeT);
            text.setTextSize(size * 0.9f);
            text.setColor(withAlpha(TEXT_DIM, Math.min(1, modeT * 2)));
            text.setTextAlign(Paint.Align.CENTER);
            c.save();
            c.scale(k, k, w / 2f, cy);
            c.drawText(MODE_NAMES[mode], w / 2f, cy + size * 0.32f, text);
            c.restore();
        }

        /** t：弹出进度（easeOutBack，从下方带回弹弹上来）；out：收起进度（缩小下沉 + 淡出）。 */
        private void drawCard(Canvas c, int w, int h, int kind, float t, float out) {
            float o = easeInCubic(out);
            float vis = Math.min(1, Math.max(0, t) * 1.5f) * (1 - easeOutCubic(out));
            paint.setColor(Color.argb((int) (110 * vis), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);

            float e = easeOutBack(clamp01(t));
            float cw = w * 0.46f, ch = h * (kind == PAUSED ? 0.34f : 0.56f);
            float cx = w / 2f, cy = h * 0.52f;
            float rad = h * 0.04f;
            int save = c.save();
            c.translate(0, (1 - e) * h * 0.12f + o * h * 0.05f);
            float k = (0.6f + 0.4f * e) * (1 - 0.12f * o);
            c.scale(k, k, cx, cy);
            if (out > 0) c.saveLayerAlpha(cx - cw / 2 - 4, cy - ch / 2 - 4, cx + cw / 2 + 4, cy + ch / 2 + h * 0.02f,
                    (int) (255 * (1 - o)));
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(cx - cw / 2, cy - ch / 2 + h * 0.012f, cx + cw / 2, cy + ch / 2 + h * 0.012f);
            c.drawRoundRect(rect, rad, rad, paint);
            paint.setColor(Color.argb(238, 22, 38, 46));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);

            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            if (kind == PAUSED) {
                text.setColor(ACCENT);
                text.setTextSize(h * 0.09f);
                c.drawText("暂停", cx, y + ch * 0.48f, text);
                text.setColor(TEXT_DIM);
                text.setTextSize(h * 0.04f);
                c.drawText("按 OK 键继续", cx, y + ch * 0.78f, text);
            } else {
                if (kind == READY) {
                    text.setColor(HEAD);
                    text.setTextSize(h * 0.10f);
                    c.drawText("贪吃蛇", cx, y + ch * 0.24f, text);
                } else {
                    text.setColor(Color.WHITE);
                    text.setTextSize(h * 0.06f);
                    c.drawText("差一点点！", cx, y + ch * 0.17f, text);
                    text.setColor(ACCENT);
                    text.setTextSize(h * 0.09f);
                    c.drawText(overScore + " 分", cx, y + ch * 0.34f, text);
                    if (overRecord) {   // 「新纪录」晚一点弹出来
                        float rk = easeOutBack(clamp01((cardAge - 0.3f) / 0.35f));
                        if (rk > 0.01f) {
                            float px = cx + cw * 0.3f, py = y + ch * 0.13f;
                            c.save();
                            c.rotate(-8 * rk, px, py);
                            pill(c, px, py, "新纪录！", h * 0.028f, Color.rgb(255, 87, 34), Color.WHITE, rk, 0);
                            c.restore();
                        }
                    }
                }

                // 模式选择：两个胶囊按钮，高亮底色在两者之间平滑滑动
                float py = y + ch * 0.50f, gap = cw * 0.25f, ps = h * 0.038f, ph = ps * 1.7f;
                float w0 = pw(MODE_NAMES[0], ps), w1 = pw(MODE_NAMES[1], ps);
                for (int m = 0; m < 2; m++) {
                    float px = cx + (m == 0 ? -gap : gap), pww = m == 0 ? w0 : w1;
                    paint.setColor(Color.argb(35, 255, 255, 255));
                    rect.set(px - pww / 2, py - ph / 2, px + pww / 2, py + ph / 2);
                    c.drawRoundRect(rect, ph / 2, ph / 2, paint);
                }
                float sel = easeInOutCubic(clamp01(selAnim));
                float sx = cx - gap + 2 * gap * sel, sw = w0 + (w1 - w0) * sel;
                paint.setColor(Color.rgb(139, 195, 74));
                rect.set(sx - sw / 2, py - ph / 2, sx + sw / 2, py + ph / 2);
                c.drawRoundRect(rect, ph / 2, ph / 2, paint);
                text.setTextSize(ps);
                for (int m = 0; m < 2; m++) {
                    float px = cx + (m == 0 ? -gap : gap);
                    float near = clamp01(1 - Math.abs(sel - m));
                    text.setColor(mixArgb(TEXT_DIM, Color.rgb(20, 40, 20), near));
                    c.drawText(MODE_NAMES[m], px, py + ps * 0.36f, text);
                }
                text.setColor(TEXT_DIM);
                text.setTextSize(h * 0.026f);
                c.drawText("◀ ▶ 切换模式　　▲ 音乐：" + (musicOn ? "开" : "关")
                                + "　　▼ 音效：" + (soundOn ? "开" : "关"),
                        cx, py + h * 0.065f, text);

                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.042f);
                c.drawText(kind == READY ? "按 OK 键开始" : "按 OK 键再玩一次吧", cx, y + ch * 0.80f, text);
                text.setColor(TEXT_DIM);
                text.setTextSize(h * 0.028f);
                c.drawText(mode == OBSTACLE ? (baby ? "小心石头！每吃 10 个苹果会多一块石头" : "别撞石头！每吃 5 个苹果会多一块石头")
                                : baby ? "方向键转弯 · 撞到边会从另一边出来" : "方向键转弯 · 撞到边会从另一边出来 · 别咬到自己",
                        cx, y + ch * 0.91f, text);
            }
            c.restoreToCount(save);
        }
    }
}
