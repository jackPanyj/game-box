package com.jack.tvboxes;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayDeque;
import java.util.ArrayList;

/**
 * 推箱子：方向键走路、推箱子，OK 撤销一步（可以一直撤），把所有箱子推到圆点上就过关。
 * 返回 / B / Start 打开菜单（继续、重玩、选关），菜单里再按返回退出。
 */
public class BoxesActivity extends Activity {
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

    static class GameView extends View {
        private static final int TITLE = 0, PLAY = 1, MENU = 2, WIN = 3;
        private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
        private static final long STEP_MS = 120;

        // # 墙  . 目标  $ 箱子  * 箱子在目标上  @ 小熊  + 小熊站在目标上
        private static final String[] NAMES = {"第一步", "并排走", "拐个弯", "两兄弟", "窄走廊",
                "小仓库", "绕一圈", "十字路口", "大搬家", "四个角"};
        private static final int[] PAR = {1, 5, 13, 5, 10, 12, 14, 18, 35, 44};
        private static final String[][] MAPS = {
                {"#####", "#@$.#", "#####"},
                {"######", "#@   #", "# $$ #", "# .. #", "######"},
                {"#######", "#     #", "# #$# #", "# . @ #", "#######"},
                {"#######", "#. .  #", "# $$  #", "#  @  #", "#######"},
                {" ######", " #    #", "##$## #", "#  $. #", "# .#@ #", "#   ###", "#####"},
                {"  ######", "  #    #", "###$ $ #", "#  . . #", "#@  $. #", "########"},
                {"########", "#      #", "# #$## #", "# .  $@#", "###  # #", "  #.   #", "  ######"},
                {"#########", "#   #   #", "# $   $ #", "#  .@.  #", "#   $   #", "#  #.#  #", "#########"},
                {"##########", "#   ##   #", "# $ .. $ #", "#  #  #  #", "#@ $..$  #", "#   ##   #", "##########"},
                {"#########", "#.  #  .#", "# $   $ #", "## #@# ##", "# $   $ #", "#.  #  .#", "#########"},
        };

        private int w, h;                 // 地图尺寸
        private boolean[][] wall, goal, box, floor;
        private int px, py, moves, pushes;
        private final ArrayList<int[]> history = new ArrayList<>();   // {方向, 是否推了箱子}

        // 动画：上一步从哪里来
        private int fromX, fromY, boxFromX = -1, boxFromY, boxToX, boxToY, facing = 1;
        private boolean vertical;   // 最近一步是上下走：画正面
        private long animAt;

        private final SharedPreferences prefs;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;
        private int state = TITLE, level, unlocked, menuSel, lastWinStars;
        // 缓动：卡片出现的时刻、箱子推到目标上的弹跳、选中格子/菜单项的选框位置
        private int drawnState = -1, goalX = -1, goalY = -1;
        private long cardAt, goalAt;
        private float selX = -1, selY;
        private static float sec(long ms) { return (SystemClock.uptimeMillis() - ms) / 1000f; }
        private boolean newBest;

        private final Runnable winCheck = new Runnable() {
            @Override public void run() { if (state == PLAY && solved()) win(); }
        };

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("boxes", Context.MODE_PRIVATE);
            unlocked = Math.min(MAPS.length - 1, prefs.getInt("unlocked", 0));
            level = Math.min(unlocked, prefs.getInt("level", 0));
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 关卡

        private void load(int lv) {
            String[] m = MAPS[lv];
            h = m.length; w = 0;
            for (String r : m) w = Math.max(w, r.length());
            wall = new boolean[h][w]; goal = new boolean[h][w]; box = new boolean[h][w]; floor = new boolean[h][w];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    char ch = x < m[y].length() ? m[y].charAt(x) : ' ';
                    wall[y][x] = ch == '#';
                    goal[y][x] = ch == '.' || ch == '*' || ch == '+';
                    box[y][x] = ch == '$' || ch == '*';
                    if (ch == '@' || ch == '+') { px = x; py = y; }
                }
            // 从小熊出发连通的格子才算地板，墙外的空白不画
            ArrayDeque<int[]> q = new ArrayDeque<>();
            q.add(new int[]{px, py});
            floor[py][px] = true;
            while (!q.isEmpty()) {
                int[] p = q.poll();
                for (int d = 0; d < 4; d++) {
                    int nx = p[0] + DX[d], ny = p[1] + DY[d];
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h || wall[ny][nx] || floor[ny][nx]) continue;
                    floor[ny][nx] = true;
                    q.add(new int[]{nx, ny});
                }
            }
            moves = pushes = 0;
            history.clear();
            fromX = px; fromY = py; boxFromX = -1; facing = 1; vertical = false;
            animAt = 0;
            newBest = false;
        }

        private void start(int lv) {
            level = lv;
            load(lv);
            state = PLAY;
            prefs.edit().putInt("level", lv).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private boolean solved() {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (box[y][x] && !goal[y][x]) return false;
            return true;
        }

        private void move(int d) {
            int nx = px + DX[d], ny = py + DY[d];
            if (DX[d] != 0) facing = DX[d];
            vertical = DX[d] == 0;
            if (wall[ny][nx]) { sound(Sfx.BUMP); bear.poke(); return; }
            boolean pushed = false;
            if (box[ny][nx]) {
                int bx = nx + DX[d], by = ny + DY[d];
                if (wall[by][bx] || box[by][bx]) { sound(Sfx.BUMP); bear.poke(); return; }
                box[ny][nx] = false; box[by][bx] = true;
                boxFromX = nx; boxFromY = ny; boxToX = bx; boxToY = by;
                pushed = true;
                pushes++;
                if (goal[by][bx]) { goalX = bx; goalY = by; goalAt = SystemClock.uptimeMillis() + STEP_MS; }
                sound(goal[by][bx] ? Sfx.GOAL : Sfx.PUSH);
            } else {
                boxFromX = -1;
                sound(Sfx.STEP);
            }
            fromX = px; fromY = py;
            px = nx; py = ny;
            moves++;
            history.add(new int[]{d, pushed ? 1 : 0});
            animAt = SystemClock.uptimeMillis();
            if (pushed) { handler.removeCallbacks(winCheck); handler.postDelayed(winCheck, STEP_MS + 60); }
        }

        private void undo() {
            if (history.isEmpty()) { sound(Sfx.BUMP); return; }
            int[] last = history.remove(history.size() - 1);
            int d = last[0];
            int bx = px + DX[d], by = py + DY[d];
            fromX = px; fromY = py;
            px -= DX[d]; py -= DY[d];
            if (last[1] == 1) {
                box[by][bx] = false; box[fromY][fromX] = true;
                boxFromX = bx; boxFromY = by; boxToX = fromX; boxToY = fromY;
                pushes--;
            } else boxFromX = -1;
            moves--;
            animAt = SystemClock.uptimeMillis();
            sound(Sfx.UNDO);
        }

        private int starsFor(int m) { return m <= PAR[level] ? 3 : m <= PAR[level] * 3 / 2 ? 2 : 1; }

        private void win() {
            state = WIN;
            lastWinStars = starsFor(moves);
            int best = prefs.getInt("best" + level, 0);
            SharedPreferences.Editor e = prefs.edit();
            if (best == 0 || moves < best) { e.putInt("best" + level, moves); newBest = best != 0; }
            if (level + 1 > unlocked && level + 1 < MAPS.length) { unlocked = level + 1; e.putInt("unlocked", unlocked); }
            e.apply();
            if (music != null) music.pause();
            sound(Sfx.WIN);
            ui.fx.burst(800, 330, 0, 30, Ui.Fx.CONFETTI);
            invalidate();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            if (state == PLAY) { state = MENU; menuSel = 0; }
            if (music != null) music.pause();
        }

        @Override
        protected void onDetachedFromWindow() {
            handler.removeCallbacksAndMessages(null);
            if (sfx != null) { sfx.release(); sfx = null; }
            if (music != null) { music.release(); music = null; }
            super.onDetachedFromWindow();
        }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PLAY) {
                state = MENU; menuSel = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                invalidate();
                return false;
            }
            if (state == WIN) { state = TITLE; load(level); invalidate(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (isOk(k)) {
                if (state == PLAY) {
                    if (repeat == 0 || repeat % 3 == 0) undo();   // 按住 OK 连续撤销
                } else if (repeat == 0) ok();
                invalidate();
                return true;
            }
            int d;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: d = 0; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: d = 1; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: d = 2; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: d = 3; break;
                default: return false;
            }
            if (state == PLAY) {
                // 按住方向键会连续走，但不快过动画
                if (repeat > 0 && SystemClock.uptimeMillis() - animAt < STEP_MS) return true;
                move(d);
            } else if (repeat == 0) {
                if (d == 0) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); }
                else if (d == 2) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); }
                else {
                    int dx = DX[d];
                    if (state == TITLE) {
                        int nl = Math.max(0, Math.min(unlocked, level + dx));
                        if (nl != level) { level = nl; load(level); sound(Sfx.CLICK); } else sound(Sfx.BUMP);
                    } else if (state == MENU) {
                        menuSel = (menuSel + dx + 3) % 3;
                        sound(Sfx.CLICK);
                    }
                }
            }
            invalidate();
            return true;
        }

        private void ok() {
            switch (state) {
                case TITLE: start(level); break;
                case MENU:
                    if (menuSel == 0) {
                        state = PLAY; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                    } else if (menuSel == 1) start(level);
                    else { state = TITLE; load(level); sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (level + 1 < MAPS.length) start(level + 1);
                    else { state = TITLE; level = 0; load(0); sound(Sfx.CLICK); }
                    break;
            }
        }

        // ------------------------------------------------------------ 绘制

        private final Ui ui = new Ui();
        private final Critter bear = Critter.bear();
        private final Critter mascot = Critter.bear();
        private float s = 1, ox, oy;
        private long lastFrame;
        private int lastPose = -1;
        private final float[] menuF = new float[3];

        @Override
        protected void onSizeChanged(int nw, int nh, int ow, int oh) {
            s = Math.min(nw / Ui.W, nh / Ui.H);
            ox = (nw - Ui.W * s) / 2; oy = (nh - Ui.H * s) / 2;
            ui.frame(s, ox, oy, nw, nh);
        }

        @Override
        protected void onDraw(Canvas c) {
            int vw = getWidth(), vh = getHeight();
            long now = SystemClock.uptimeMillis();
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
            lastFrame = now;

            ui.sky(c, 0xFF3A2650, 0xFF6A4A88);

            float top = vh * 0.13f, bottom = vh * 0.07f;
            float cs = Math.min(vw * 0.86f / w, (vh - top - bottom) / h);
            cs = Math.min(cs, vh * 0.13f);
            float gx = (vw - cs * w) / 2, gy = top + (vh - top - bottom - cs * h) / 2;

            float t = animAt == 0 ? 1f : Math.min(1f, (now - animAt) / (float) STEP_MS);
            float e = 1 - (1 - t) * (1 - t);   // 缓出
            boolean animating = t < 1f;

            // 地板 + 墙
            float o = Math.max(1.5f, cs * 0.025f);
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    float l = gx + x * cs, tp = gy + y * cs;
                    if (floor[y][x]) {
                        paint.setColor((x + y) % 2 == 0 ? Color.rgb(236, 224, 200) : Color.rgb(226, 212, 186));
                        c.drawRect(l, tp, l + cs + 0.5f, tp + cs + 0.5f, paint);
                        if (goal[y][x]) {
                            paint.setColor(Toon.OUTLINE);
                            c.drawCircle(l + cs / 2, tp + cs / 2, cs * 0.2f + o, paint);
                            paint.setColor(Color.rgb(255, 112, 67));
                            c.drawCircle(l + cs / 2, tp + cs / 2, cs * 0.2f, paint);
                            paint.setColor(Color.rgb(255, 204, 188));
                            c.drawCircle(l + cs / 2 - cs * 0.04f, tp + cs / 2 - cs * 0.04f, cs * 0.07f, paint);
                        }
                    }
                }
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    if (!wall[y][x]) continue;
                    float l = gx + x * cs, tp = gy + y * cs;
                    paint.setColor(Toon.OUTLINE);
                    rect.set(l + cs * 0.03f - o, tp + cs * 0.01f - o, l + cs * 0.97f + o, tp + cs * 0.99f + o);
                    c.drawRoundRect(rect, cs * 0.16f, cs * 0.16f, paint);
                    paint.setColor(Color.rgb(121, 85, 72));
                    rect.set(l + cs * 0.03f, tp + cs * 0.01f, l + cs * 0.97f, tp + cs * 0.99f);
                    c.drawRoundRect(rect, cs * 0.14f, cs * 0.14f, paint);
                    paint.setColor(Color.rgb(161, 120, 100));
                    rect.set(l + cs * 0.03f, tp + cs * 0.01f, l + cs * 0.97f, tp + cs * 0.86f);
                    c.drawRoundRect(rect, cs * 0.14f, cs * 0.14f, paint);
                    paint.setColor(Color.rgb(141, 102, 84));   // 砖缝
                    c.drawRect(l + cs * 0.08f, tp + cs * 0.41f, l + cs * 0.92f, tp + cs * 0.46f, paint);
                    c.drawRect(l + cs * 0.47f, tp + cs * 0.06f, l + cs * 0.52f, tp + cs * 0.41f, paint);
                    c.drawRect(l + cs * 0.25f, tp + cs * 0.46f, l + cs * 0.30f, tp + cs * 0.82f, paint);
                    c.drawRect(l + cs * 0.70f, tp + cs * 0.46f, l + cs * 0.75f, tp + cs * 0.82f, paint);
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    rect.set(l + cs * 0.12f, tp + cs * 0.06f, l + cs * 0.42f, tp + cs * 0.14f);
                    c.drawRoundRect(rect, cs * 0.04f, cs * 0.04f, paint);
                }

            // 箱子（正在被推的那个画在插值位置）
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    if (!box[y][x]) continue;
                    float bx = x, by = y;
                    if (animating && boxFromX >= 0 && x == boxToX && y == boxToY) {
                        bx = boxFromX + (boxToX - boxFromX) * e;
                        by = boxFromY + (boxToY - boxFromY) * e;
                    }
                    float gp = x == goalX && y == goalY ? sec(goalAt) / 0.4f : 9;   // 推到目标上：弹一下
                    float bk = gp >= 0 && gp < 1 ? 1 + (float) Math.sin(gp * Math.PI * 2) * (1 - gp) * 0.16f : 1;
                    if (gp >= 0 && gp < 1) animating = true;
                    c.save();
                    c.scale(bk, 2 - bk, gx + bx * cs + cs / 2, gy + by * cs + cs);
                    drawBox(c, gx + bx * cs, gy + by * cs, cs, goal[y][x] && !(animating && x == boxToX && y == boxToY && boxFromX >= 0 && e < 0.7f));
                    c.restore();
                }

            // 小熊
            float ppx = px, ppy = py;
            if (animating) { ppx = fromX + (px - fromX) * e; ppy = fromY + (py - fromY) * e; }
            float hop = animating ? (float) Math.sin(t * Math.PI) * cs * 0.08f : 0;
            int pose = state == WIN ? Toon.HAPPY : animating ? Toon.WALK : Toon.IDLE;
            if (pose != lastPose) {
                if (pose == Toon.HAPPY) bear.land(1);
                lastPose = pose;
            }
            bear.pose = pose;
            bear.face = facing;
            bear.lookFront = vertical;
            bear.update(dt);
            bear.draw(c, gx + ppx * cs + cs / 2, gy + ppy * cs + cs * 0.9f - hop, cs * 0.92f);

            drawHud(c, vw, vh);
            if (state != drawnState) {
                drawnState = state; cardAt = SystemClock.uptimeMillis(); selX = -1;
                mascot.land(1);
            }
            if (state != PLAY) drawCard(c, dt);
            ui.fx.update(dt);
            ui.fx.draw(c);
            postInvalidateOnAnimation();   // 小熊一直在呼吸、眨眼
        }

        /** 箱子：深色描边 + 上亮下暗 + 小高光。 */
        private void drawBox(Canvas c, float l, float t, float cs, boolean onGoal) {
            float p = cs * 0.1f, r = cs * 0.12f, o = Math.max(1.5f, cs * 0.03f);
            int dark = onGoal ? Color.rgb(46, 125, 50) : Color.rgb(170, 98, 32);
            int main = onGoal ? Color.rgb(102, 187, 106) : Color.rgb(236, 150, 60);
            int line = onGoal ? Color.rgb(56, 142, 60) : Color.rgb(184, 108, 36);
            paint.setColor(Toon.OUTLINE);
            rect.set(l + p - o, t + p - o, l + cs - p + o, t + cs - p + o);
            c.drawRoundRect(rect, r + o, r + o, paint);
            paint.setColor(dark);
            rect.set(l + p, t + p, l + cs - p, t + cs - p);
            c.drawRoundRect(rect, r, r, paint);
            paint.setColor(main);
            rect.set(l + p, t + p, l + cs - p, t + cs - p - cs * 0.1f);
            c.drawRoundRect(rect, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(cs * 0.055f);
            paint.setColor(line);
            float q = cs * 0.22f;
            rect.set(l + q, t + q, l + cs - q, t + cs - q - cs * 0.06f);
            c.drawRect(rect, paint);
            c.drawLine(rect.left, rect.top, rect.right, rect.bottom, paint);
            c.drawLine(rect.right, rect.top, rect.left, rect.bottom, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(l + p + r * 0.6f, t + p + cs * 0.03f, l + cs - p - r * 0.6f, t + p + cs * 0.09f);
            c.drawRoundRect(rect, cs * 0.03f, cs * 0.03f, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(l + p + cs * 0.1f, t + p + cs * 0.15f, cs * 0.04f, paint);
            if (onGoal) {
                emoji.setTextSize(cs * 0.34f);
                c.drawText("⭐", l + cs / 2, t + cs * 0.6f, emoji);
            }
        }

        private void drawHud(Canvas c, int vw, int vh) {
            ui.pill(c, 30, 24, 470, "📦", "第 " + (level + 1) + " 关 · " + NAMES[level], 0xFFFF9F43, 0);
            int best = prefs.getInt("best" + level, 0);
            float x = 1570;
            if (best > 0) { x -= 250; ui.pill(c, x, 24, 250, "🏆", "最好 " + best, 0xFF7E8CE0, 0); x -= 16; }
            x -= 230; ui.pill(c, x, 24, 230, "🎯", "目标 " + PAR[level], 0xFFFF5C8A, 0);
            x -= 266; ui.pill(c, x, 24, 250, "👣", "步数 " + moves, 0xFF4CAF50, stepBump());
            ui.label(c, "方向键 走路推箱子 · OK 撤销一步（按住连续撤） · 返回 菜单", 800, 875, 28,
                    Color.argb(210, 255, 255, 255), 0, Paint.Align.CENTER);
        }

        private float stepBump() {
            if (animAt == 0) return 0;
            float k = sec(animAt) / 0.3f;
            return k < 1 ? k : 0;
        }

        private void drawCard(Canvas c, float dt) {
            float cardT = sec(cardAt);
            int accent = state == WIN ? 0xFF66BB6A : state == MENU ? 0xFF7E8CE0 : 0xFFFF9F43;
            ui.beginCard(c, cardT, 900, 600, accent);
            String title;
            switch (state) {
                case TITLE: title = "推箱子"; break;
                case MENU: title = "暂停"; break;
                default: title = level + 1 < MAPS.length ? "过关啦！" : "全部通关！🎉"; break;
            }
            ui.title(c, title, 800, 262, 72, Toon.dark(accent, 0.85f));
            if (state != MENU) {
                mascot.pose = state == WIN ? Toon.HAPPY : Toon.WAVE;
                mascot.update(dt);
                mascot.draw(c, ui.X(state == WIN ? 500 : 610), ui.Y(282), 120 * s);
            }
            String sound = "▲ 音乐 " + (musicOn ? "开" : "关"), sfxs = "▼ 音效 " + (soundOn ? "开" : "关");

            if (state == TITLE) {
                // 10 个关卡格子
                int n = MAPS.length;
                float tw = 150, th = 96;
                float stx = 800 + (level % 5 - 2) * 160, sty = 350 + (level / 5) * 108;
                if (selX < 0) { selX = stx; selY = sty; }
                selX = Ui.approach(selX, stx, 16, dt); selY = Ui.approach(selY, sty, 16, dt);   // 选框缓动滑过去
                ui.p.setColor(accent);
                ui.rf.set(ui.X(selX - tw / 2 - 8), ui.Y(selY - th / 2 - 8), ui.X(selX + tw / 2 + 8), ui.Y(selY + th / 2 + 8));
                c.drawRoundRect(ui.rf, 28 * s, 28 * s, ui.p);
                for (int i = 0; i < n; i++) {
                    float tx = 800 + (i % 5 - 2) * 160, ty = 350 + (i / 5) * 108;
                    boolean open = i <= unlocked;
                    int best = prefs.getInt("best" + i, 0);
                    ui.panel(c, tx - tw / 2, ty - th / 2, tx + tw / 2, ty + th / 2, 22, open ? 0xFFFFF3E0 : 0xFFE0D6CF);
                    if (open) {
                        ui.center(c, String.valueOf(i + 1), tx, ty + (best > 0 ? 2 : 14), 40, Ui.INK);
                        if (best > 0) {
                            int st = best <= PAR[i] ? 3 : best <= PAR[i] * 3 / 2 ? 2 : 1;
                            for (int k = 0; k < 3; k++) ui.star(c, tx + (k - 1) * 30, ty + 28, 12, k < st, 0);
                        }
                    } else {
                        ui.center(c, "🔒", tx, ty + 14, 38, Ui.INK);
                    }
                }
                ui.center(c, "第 " + (level + 1) + " 关「" + NAMES[level] + "」　目标 " + PAR[level] + " 步", 800, 548, 32, 0xFF6D5A63);
                ui.hints(c, 630, sound, sfxs);
                ui.hints(c, 692, "◀ ▶ 选关", "OK 开始");
            } else if (state == MENU) {
                String[] items = {"继续", "重玩本关", "选关"};
                int[] cols = {0xFF4CAF50, 0xFFFF9F43, 0xFF42A5F5};
                for (int i = 0; i < 3; i++) {
                    menuF[i] = Ui.approach(menuF[i], i == menuSel ? 1 : 0, 14, dt);
                    ui.button(c, 800 + (i - 1) * 270, 400, 240, 86, items[i], cols[i], menuF[i]);
                }
                ui.center(c, "已走 " + moves + " 步　目标 " + PAR[level] + " 步", 800, 525, 32, 0xFF6D5A63);
                ui.hints(c, 630, sound, sfxs);
                ui.hints(c, 692, "◀ ▶ 选择", "OK 确定", "返回 退出");
            } else {
                ui.stars(c, 800, 372, lastWinStars, 3, cardT);
                String line = "用了 " + moves + " 步，目标 " + PAR[level] + " 步" + (newBest ? " · 新纪录！" : "");
                ui.center(c, line, 800, 478, 36, Ui.INK);
                if (lastWinStars < 3) ui.center(c, "步数再少一点，就能拿三颗星", 800, 528, 28, 0xFF8D7A83);
                ui.hints(c, 630, sound, sfxs);
                if (level + 1 < MAPS.length) ui.hints(c, 692, "OK 下一关", "返回 选关");
                else ui.hints(c, 692, "OK 回到第一关");
            }
            ui.endCard(c);
        }
    }
}
