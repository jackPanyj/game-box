package com.jack.tvboxes;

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
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private boolean newBest;
        private Shader bg;
        private int bgH = -1;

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
            fromX = px; fromY = py; boxFromX = -1; facing = 1;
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
            if (wall[ny][nx]) { sound(Sfx.BUMP); return; }
            boolean pushed = false;
            if (box[ny][nx]) {
                int bx = nx + DX[d], by = ny + DY[d];
                if (wall[by][bx] || box[by][bx]) { sound(Sfx.BUMP); return; }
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

        @Override
        protected void onDraw(Canvas c) {
            int vw = getWidth(), vh = getHeight();
            if (bgH != vh) {
                bg = new LinearGradient(0, 0, 0, vh, new int[]{Color.rgb(36, 22, 54), Color.rgb(58, 38, 80), Color.rgb(84, 58, 104)},
                        null, Shader.TileMode.CLAMP);
                bgH = vh;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, vw, vh, paint);
            paint.setShader(null);

            float top = vh * 0.13f, bottom = vh * 0.07f;
            float cs = Math.min(vw * 0.86f / w, (vh - top - bottom) / h);
            cs = Math.min(cs, vh * 0.13f);
            float gx = (vw - cs * w) / 2, gy = top + (vh - top - bottom - cs * h) / 2;

            long now = SystemClock.uptimeMillis();
            float t = animAt == 0 ? 1f : Math.min(1f, (now - animAt) / (float) STEP_MS);
            float e = 1 - (1 - t) * (1 - t);   // 缓出
            boolean animating = t < 1f;

            // 地板 + 墙
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    float l = gx + x * cs, tp = gy + y * cs;
                    if (wall[y][x]) {
                        paint.setColor(Color.rgb(121, 85, 72));
                        rect.set(l + cs * 0.03f, tp + cs * 0.06f, l + cs * 0.97f, tp + cs * 0.99f);
                        c.drawRoundRect(rect, cs * 0.14f, cs * 0.14f, paint);
                        paint.setColor(Color.rgb(161, 120, 100));
                        rect.set(l + cs * 0.03f, tp + cs * 0.01f, l + cs * 0.97f, tp + cs * 0.9f);
                        c.drawRoundRect(rect, cs * 0.14f, cs * 0.14f, paint);
                        paint.setColor(Color.rgb(141, 102, 84));   // 砖缝
                        c.drawRect(l + cs * 0.08f, tp + cs * 0.43f, l + cs * 0.92f, tp + cs * 0.48f, paint);
                        c.drawRect(l + cs * 0.47f, tp + cs * 0.06f, l + cs * 0.52f, tp + cs * 0.43f, paint);
                        c.drawRect(l + cs * 0.25f, tp + cs * 0.48f, l + cs * 0.30f, tp + cs * 0.86f, paint);
                        c.drawRect(l + cs * 0.70f, tp + cs * 0.48f, l + cs * 0.75f, tp + cs * 0.86f, paint);
                    } else if (floor[y][x]) {
                        paint.setColor((x + y) % 2 == 0 ? Color.rgb(236, 224, 200) : Color.rgb(226, 212, 186));
                        c.drawRect(l, tp, l + cs + 0.5f, tp + cs + 0.5f, paint);
                        if (goal[y][x]) {
                            paint.setColor(Color.rgb(255, 112, 67));
                            c.drawCircle(l + cs / 2, tp + cs / 2, cs * 0.2f, paint);
                            paint.setColor(Color.rgb(255, 204, 188));
                            c.drawCircle(l + cs / 2, tp + cs / 2, cs * 0.1f, paint);
                        }
                    }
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
            float pcx = gx + ppx * cs + cs / 2, pcy = gy + ppy * cs + cs / 2 - hop;
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(pcx - cs * 0.3f, gy + ppy * cs + cs * 0.78f, pcx + cs * 0.3f, gy + ppy * cs + cs * 0.92f);
            c.drawOval(rect, paint);
            emoji.setTextSize(cs * 0.72f);
            c.save();
            if (facing < 0) c.scale(-1, 1, pcx, pcy);
            c.drawText("🐻", pcx, pcy + cs * 0.25f, emoji);
            c.restore();

            drawHud(c, vw, vh, top, bottom);
            if (state != drawnState) { drawnState = state; cardAt = SystemClock.uptimeMillis(); selX = -1; }
            if (state != PLAY) {
                drawCard(c, vw, vh);
                animating = true;   // 卡片上有弹入、选框滑动、星星，一直刷新
            }
            if (animating) postInvalidateOnAnimation();
        }

        private void drawBox(Canvas c, float l, float t, float cs, boolean onGoal) {
            float p = cs * 0.1f, r = cs * 0.1f;
            int dark = onGoal ? Color.rgb(46, 125, 50) : Color.rgb(160, 92, 30);
            int main = onGoal ? Color.rgb(102, 187, 106) : Color.rgb(230, 145, 56);
            int line = onGoal ? Color.rgb(56, 142, 60) : Color.rgb(184, 108, 36);
            paint.setColor(dark);
            rect.set(l + p, t + p + cs * 0.05f, l + cs - p, t + cs - p + cs * 0.05f);
            c.drawRoundRect(rect, r, r, paint);
            paint.setColor(main);
            rect.set(l + p, t + p, l + cs - p, t + cs - p);
            c.drawRoundRect(rect, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(cs * 0.06f);
            paint.setColor(line);
            float q = cs * 0.2f;
            rect.set(l + q, t + q, l + cs - q, t + cs - q);
            c.drawRect(rect, paint);
            c.drawLine(l + q, t + q, l + cs - q, t + cs - q, paint);
            c.drawLine(l + cs - q, t + q, l + q, t + cs - q, paint);
            paint.setStyle(Paint.Style.FILL);
            if (onGoal) {
                emoji.setTextSize(cs * 0.34f);
                c.drawText("⭐", l + cs / 2, t + cs * 0.62f, emoji);
            }
        }

        private void pill(Canvas c, float x, float cy, String s, float size, int fg, int align) {
            text.setTextSize(size);
            // 右边那个胶囊按最长的样子定宽，步数变化时不伸缩
            float pw = Math.max(text.measureText(s), align > 0 ? text.measureText(s.replaceAll("[0-9]", "8").replaceFirst("步数 8+", "步数 888")) : 0) + size * 1.4f, ph = size * 1.7f;
            float cx = align < 0 ? x + pw / 2 : align > 0 ? x - pw / 2 : x;
            paint.setColor(Color.argb(40, 255, 255, 255));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            c.drawText(s, cx, cy + size * 0.36f, text);
        }

        private void drawHud(Canvas c, int vw, int vh, float top, float bottom) {
            float size = top * 0.28f, cy = top * 0.5f;
            pill(c, vw * 0.03f, cy, "第 " + (level + 1) + " 关 · " + NAMES[level], size, Color.rgb(255, 213, 79), -1);
            int best = prefs.getInt("best" + level, 0);
            pill(c, vw * 0.97f, cy, "步数 " + moves + "　目标 " + PAR[level] + (best > 0 ? "　最好 " + best : ""), size, Color.rgb(178, 255, 89), 1);
            text.setTextSize(bottom * 0.4f);
            text.setColor(Color.argb(170, 255, 255, 255));
            c.drawText("方向键 走路推箱子 · OK 撤销一步（按住连续撤） · 返回 菜单", vw / 2f, vh - bottom * 0.4f, text);
        }

        private void drawCard(Canvas c, int vw, int vh) {
            float ct = Math.min(1, sec(cardAt) / 0.38f), ce = easeOutBack(ct);
            paint.setColor(Color.argb((int) ((state == WIN ? 90 : 140) * Math.min(1, ct * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, vw, vh, paint);
            float cw = vw * 0.5f, ch = vh * 0.56f, cx = vw / 2f, cy = vh * 0.53f, rad = vh * 0.04f;
            c.save();
            c.translate(0, (1 - ce) * vh * 0.12f);   // 从下面带一点回弹地弹上来
            c.scale(0.6f + 0.4f * ce, 0.6f + 0.4f * ce, cx, cy);
            paint.setColor(Color.argb(238, 44, 28, 62));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, hint;
            switch (state) {
                case TITLE: title = "推箱子"; hint = "◀ ▶ 选关　按 OK 开始"; break;
                case MENU: title = "暂停"; hint = "◀ ▶ 选择　按 OK 确定　再按 返回 退出"; break;
                default: title = level + 1 < MAPS.length ? "过关啦！" : "全部通关！🎉";
                    hint = level + 1 < MAPS.length ? "按 OK 下一关　返回 选关" : "按 OK 回到第一关"; break;
            }
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(vh * 0.08f);
            c.drawText(title, cx, y + ch * 0.2f, text);

            if (state == TITLE) {
                // 10 个关卡格子
                int n = MAPS.length;
                float tw = cw * 0.84f / 5, th = ch * 0.15f;
                float stx = cx - cw * 0.42f + (level % 5) * tw, sty = y + ch * 0.27f + (level / 5) * (th * 1.12f);
                if (selX < 0) { selX = stx; selY = sty; }
                selX += (stx - selX) * 0.25f; selY += (sty - selY) * 0.25f;   // 白色选框缓动滑过去
                paint.setColor(Color.WHITE);
                rect.set(selX + tw * 0.06f - 6, selY - 6, selX + tw * 0.94f + 6, selY + th + 6);
                c.drawRoundRect(rect, th * 0.24f, th * 0.24f, paint);
                for (int i = 0; i < n; i++) {
                    float tx = cx - cw * 0.42f + (i % 5) * tw, ty = y + ch * 0.27f + (i / 5) * (th * 1.12f);
                    boolean open = i <= unlocked, sel = i == level;
                    paint.setColor(sel ? Color.argb(0, 0, 0, 0) : open ? Color.argb(70, 255, 255, 255) : Color.argb(30, 255, 255, 255));
                    rect.set(tx + tw * 0.06f, ty, tx + tw * 0.94f, ty + th);
                    c.drawRoundRect(rect, th * 0.2f, th * 0.2f, paint);
                    int best = prefs.getInt("best" + i, 0);
                    if (open) {
                        text.setColor(sel ? Color.rgb(44, 28, 62) : Color.WHITE);
                        text.setTextSize(th * 0.42f);
                        c.drawText(String.valueOf(i + 1), tx + tw / 2, ty + th * (best > 0 ? 0.5f : 0.66f), text);
                        if (best > 0) {
                            int s = best <= PAR[i] ? 3 : best <= PAR[i] * 3 / 2 ? 2 : 1;
                            emoji.setTextSize(th * 0.24f);
                            c.drawText(starStr(s), tx + tw / 2, ty + th * 0.86f, emoji);
                        }
                    } else {
                        emoji.setTextSize(th * 0.4f);
                        c.drawText("🔒", tx + tw / 2, ty + th * 0.64f, emoji);
                    }
                }
                text.setColor(Color.argb(220, 255, 255, 255));
                text.setTextSize(vh * 0.032f);
                c.drawText("第 " + (level + 1) + " 关「" + NAMES[level] + "」　目标 " + PAR[level] + " 步", cx, y + ch * 0.68f, text);
            } else if (state == MENU) {
                String[] items = {"继续", "重玩本关", "选关"};
                float iw = cw * 0.28f, ih = ch * 0.14f;
                float mtx = cx + (menuSel - 1) * iw * 1.08f;
                if (selX < 0) selX = mtx;
                selX += (mtx - selX) * 0.25f;   // 黄色高亮缓动滑过去
                for (int i = 0; i < 3; i++) {
                    float ix = cx + (i - 1) * iw * 1.08f;
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(ix - iw / 2, y + ch * 0.36f, ix + iw / 2, y + ch * 0.36f + ih);
                    c.drawRoundRect(rect, ih / 2, ih / 2, paint);
                }
                paint.setColor(Color.rgb(255, 213, 79));
                rect.set(selX - iw / 2, y + ch * 0.36f, selX + iw / 2, y + ch * 0.36f + ih);
                c.drawRoundRect(rect, ih / 2, ih / 2, paint);
                for (int i = 0; i < 3; i++) {
                    float ix = cx + (i - 1) * iw * 1.08f;
                    boolean sel = i == menuSel;
                    paint.setColor(Color.argb(0, 0, 0, 0));
                    rect.set(ix - iw / 2, y + ch * 0.36f, ix + iw / 2, y + ch * 0.36f + ih);
                    c.drawRoundRect(rect, ih / 2, ih / 2, paint);
                    text.setColor(sel ? Color.rgb(44, 28, 62) : Color.WHITE);
                    text.setTextSize(ih * 0.42f);
                    c.drawText(items[i], ix, y + ch * 0.36f + ih * 0.65f, text);
                }
                text.setColor(Color.argb(220, 255, 255, 255));
                text.setTextSize(vh * 0.032f);
                c.drawText("已走 " + moves + " 步　目标 " + PAR[level] + " 步", cx, y + ch * 0.66f, text);
            } else {
                for (int i = 0; i < 3; i++) {   // 星星一颗一颗弹出来
                    float sp = (sec(cardAt) - 0.3f - i * 0.2f) / 0.35f;
                    if (sp <= 0) continue;
                    float sk = easeOutBack(Math.min(1, sp));
                    float sx = cx + (i - 1) * vh * 0.085f, sy = y + ch * 0.4f;
                    c.save();
                    c.scale(sk, sk, sx, sy - vh * 0.025f);
                    emoji.setTextSize(vh * 0.07f);
                    c.drawText(i < lastWinStars ? "⭐" : "☆", sx, sy, emoji);
                    c.restore();
                }
                text.setColor(Color.argb(230, 255, 255, 255));
                text.setTextSize(vh * 0.038f);
                String line = "用了 " + moves + " 步，目标 " + PAR[level] + " 步" + (newBest ? " · 新纪录！" : "");
                c.drawText(line, cx, y + ch * 0.56f, text);
                if (lastWinStars < 3) {
                    text.setTextSize(vh * 0.028f);
                    text.setColor(Color.argb(170, 255, 255, 255));
                    c.drawText("步数再少一点，就能拿三颗星", cx, y + ch * 0.66f, text);
                }
            }
            text.setTextSize(vh * 0.028f);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.8f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(vh * 0.038f);
            c.drawText(hint, cx, y + ch * 0.93f, text);
            c.restore();
        }

        private static String starStr(int n) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 3; i++) sb.append(i < n ? "⭐" : "☆");
            return sb.toString();
        }
    }
}
