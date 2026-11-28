package com.jack.tvmines;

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
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayDeque;
import java.util.Random;

/**
 * 扫雷：方向键移动，OK 翻开，按住 OK（或菜单键 / 手柄 X、Y）插旗；在数字上按 OK 自动翻开周围。
 * 第一下保证不踩雷。返回 / B / Start 打开菜单，菜单里再按返回退出。
 */
public class MinesActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, MENU = 2, WIN = 3, LOSE = 4;
        private static final int COVERED = 0, OPEN = 1, FLAG = 2;
        private static final int[][] LEVELS = {{12, 9, 12}, {18, 11, 30}, {24, 13, 60}};   // 列, 行, 雷
        private static final String[] LEVEL_NAMES = {"简单", "中等", "困难"};
        private static final int[] NUM_COLORS = {0, Color.rgb(30, 136, 229), Color.rgb(67, 160, 71), Color.rgb(229, 57, 53),
                Color.rgb(94, 53, 177), Color.rgb(141, 110, 99), Color.rgb(0, 137, 123), Color.rgb(33, 33, 33), Color.rgb(117, 117, 117)};
        private static final long LONG_PRESS = 450;

        private int cols, rows, mines;
        private boolean[][] mine;
        private int[][] adj, cell;
        private int cx, cy, flags, opened, boomX = -1, boomY = -1;
        private boolean placed;
        private long startAt, endAt;

        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;
        private int state = TITLE, level;
        private boolean newBest;

        // 按住 OK 插旗
        private boolean okHeld, okConsumed;
        private final Runnable longPress = new Runnable() {
            @Override public void run() {
                if (okHeld && !okConsumed && state == PLAY) { okConsumed = true; toggleFlag(); }
            }
        };
        private final Runnable tick = new Runnable() {
            @Override public void run() { if (state == PLAY) { invalidate(); handler.postDelayed(this, 1000); } }
        };
        private Shader bg;
        private int bgH = -1;
        // 动画：每格翻开 / 插旗 / 拔旗的时刻（秒），光标缓动位置，结算卡片，炸弹震动
        private float[][] openAt, flagAt, unflagAt;
        private float dispX, dispY, cardT, shakeUntil;
        private boolean frameScheduled, hidden;
        private long lastFrame;
        private static final float OPEN_T = 0.24f;

        private static float now() { return SystemClock.uptimeMillis() / 1000f; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("mines", Context.MODE_PRIVATE);
            level = prefs.getInt("level", 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，计时变化时顶部不晃
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            reset();
            dispX = cx; dispY = cy;
        }

        // ------------------------------------------------------------ 规则

        private void reset() {
            cols = LEVELS[level][0]; rows = LEVELS[level][1]; mines = LEVELS[level][2];
            mine = new boolean[rows][cols];
            adj = new int[rows][cols];
            cell = new int[rows][cols];
            openAt = new float[rows][cols]; flagAt = new float[rows][cols]; unflagAt = new float[rows][cols];
            cx = cols / 2; cy = rows / 2;
            dispX = cx; dispY = cy;
            flags = 0; opened = 0; placed = false; boomX = boomY = -1; newBest = false;
            startAt = endAt = 0;
        }

        private void start() {
            reset();
            state = PLAY;
            prefs.edit().putInt("level", level).apply();
            cardT = 0;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        /** 第一下才埋雷，并避开第一下周围 3×3，保证开局不踩雷、还能打开一片。 */
        private void placeMines(int sx, int sy) {
            int n = 0;
            while (n < mines) {
                int x = random.nextInt(cols), y = random.nextInt(rows);
                if (mine[y][x] || (Math.abs(x - sx) <= 1 && Math.abs(y - sy) <= 1)) continue;
                mine[y][x] = true;
                n++;
            }
            for (int y = 0; y < rows; y++)
                for (int x = 0; x < cols; x++) {
                    int k = 0;
                    for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx >= 0 && ny >= 0 && nx < cols && ny < rows && mine[ny][nx]) k++;
                    }
                    adj[y][x] = k;
                }
            placed = true;
            startAt = SystemClock.uptimeMillis();
            handler.removeCallbacks(tick);
            handler.postDelayed(tick, 1000);
        }

        private void reveal(int x, int y) {
            if (!placed) placeMines(x, y);
            if (cell[y][x] == OPEN) { chord(x, y); return; }
            if (cell[y][x] == FLAG) return;
            if (mine[y][x]) { lose(x, y); return; }
            int before = opened;
            float t0 = now();
            ArrayDeque<int[]> q = new ArrayDeque<>();
            q.add(new int[]{x, y, 0});
            cell[y][x] = OPEN; opened++; openAt[y][x] = t0;
            while (!q.isEmpty()) {
                int[] p = q.poll();
                if (adj[p[1]][p[0]] != 0) continue;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int nx = p[0] + dx, ny = p[1] + dy;
                    if (nx < 0 || ny < 0 || nx >= cols || ny >= rows || cell[ny][nx] != COVERED || mine[ny][nx]) continue;
                    cell[ny][nx] = OPEN; opened++;
                    openAt[ny][nx] = t0 + (p[2] + 1) * 0.03f;   // 一圈一圈往外翻
                    q.add(new int[]{nx, ny, p[2] + 1});
                }
            }
            sound(opened - before > 3 ? Sfx.FLOOD : Sfx.OPEN);
            checkWin();
        }

        /** 在数字上按 OK：周围旗子数等于数字时，翻开其余没插旗的格子。 */
        private void chord(int x, int y) {
            int n = adj[y][x], f = 0;
            if (n == 0) return;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx, ny = y + dy;
                if (nx >= 0 && ny >= 0 && nx < cols && ny < rows && cell[ny][nx] == FLAG) f++;
            }
            if (f != n) return;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx, ny = y + dy;
                if (nx >= 0 && ny >= 0 && nx < cols && ny < rows && cell[ny][nx] == COVERED) {
                    reveal(nx, ny);
                    if (state != PLAY) return;
                }
            }
        }

        private void toggleFlag() {
            if (cell[cy][cx] == OPEN) return;
            if (cell[cy][cx] == FLAG) { cell[cy][cx] = COVERED; flags--; unflagAt[cy][cx] = now(); sound(Sfx.UNFLAG); }
            else { cell[cy][cx] = FLAG; flags++; flagAt[cy][cx] = now(); sound(Sfx.FLAG); }
            invalidate();
        }

        private void checkWin() {
            if (opened == cols * rows - mines) {
                state = WIN;
                cardT = -0.7f;   // 先看旗子一个个插上，再弹出结算
                endAt = SystemClock.uptimeMillis();
                float t0 = now() + 0.25f;
                for (int y = 0; y < rows; y++)
                    for (int x = 0; x < cols; x++)
                        if (mine[y][x] && cell[y][x] != FLAG) { cell[y][x] = FLAG; flagAt[y][x] = t0 + (float) Math.hypot(x - cx, y - cy) * 0.035f; }
                flags = mines;
                long secs = (endAt - startAt) / 1000;
                int best = prefs.getInt("best" + level, 0);
                if (best == 0 || secs < best) { prefs.edit().putInt("best" + level, (int) secs).apply(); newBest = true; }
                if (music != null) music.pause();
                sound(Sfx.WIN);
            }
        }

        private void lose(int x, int y) {
            state = LOSE;
            cardT = -0.9f;   // 先看地雷从爆炸点一圈圈亮出来，再弹出结算
            endAt = SystemClock.uptimeMillis();
            boomX = x; boomY = y;
            float t0 = now();
            shakeUntil = t0 + 0.45f;
            for (int yy = 0; yy < rows; yy++)
                for (int xx = 0; xx < cols; xx++)
                    if (mine[yy][xx]) openAt[yy][xx] = t0 + (float) Math.hypot(xx - x, yy - y) * 0.045f;
            if (music != null) music.pause();
            sound(Sfx.BOOM);
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            if (state == PLAY) { state = MENU; cardT = 0; }
            hidden = true;
            okHeld = false;
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() { super.onAttachedToWindow(); kick(); }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            cardT = Math.min(1, cardT + dt / 0.38f);
            // 光标缓动跟随；从一边绕到另一边时直接跳过去
            if (Math.abs(cx - dispX) > 1.5f || Math.abs(cy - dispY) > 1.5f) { dispX = cx; dispY = cy; }
            dispX += (cx - dispX) * Math.min(1, dt * 20);
            dispY += (cy - dispY) * Math.min(1, dt * 20);
            invalidate();
            kick();
        }

        @Override
        protected void onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(this);
            frameScheduled = false;
            handler.removeCallbacksAndMessages(null);
            if (sfx != null) { sfx.release(); sfx = null; }
            if (music != null) { music.release(); music = null; }
            super.onDetachedFromWindow();
        }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PLAY) {
                state = MENU;
                cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                invalidate();
                return false;
            }
            if (state == WIN || state == LOSE) { state = TITLE; cardT = 0; invalidate(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        private static boolean isFlagKey(int k) {
            return k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y
                    || k == KeyEvent.KEYCODE_F || k == KeyEvent.KEYCODE_TAB;
        }

        boolean keyDown(int k, int repeat) {
            if (isOk(k)) {
                if (repeat > 0) {   // 遥控器按住会连发重复按键，第一次重复就算长按
                    if (state == PLAY && okHeld && !okConsumed) {
                        okConsumed = true;
                        handler.removeCallbacks(longPress);
                        toggleFlag();
                    }
                    return true;
                }
                if (state == PLAY) {
                    okHeld = true; okConsumed = false;
                    handler.postDelayed(longPress, LONG_PRESS);
                } else ok();
                return true;
            }
            if (isFlagKey(k)) {
                if (repeat == 0 && state == PLAY) toggleFlag();
                return true;
            }
            int dx = 0, dy = 0;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: dy = -1; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: dy = 1; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: dx = -1; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: dx = 1; break;
                default: return false;
            }
            if (state == PLAY) {
                cx = (cx + dx + cols) % cols;
                cy = (cy + dy + rows) % rows;
                sound(Sfx.MOVE);
            } else if (repeat == 0) {
                if (dy < 0) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); }
                else if (dy > 0) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); }
                else if (state == TITLE || state == WIN || state == LOSE) {
                    level = Math.max(0, Math.min(LEVELS.length - 1, level + dx));
                    reset();
                    state = TITLE;
                    sound(Sfx.CLICK);
                } else if (state == MENU && dx < 0) { state = TITLE; cardT = 0; reset(); sound(Sfx.CLICK); }
            }
            invalidate();
            return true;
        }

        boolean keyUp(int k) {
            if (isOk(k) && okHeld) {
                okHeld = false;
                handler.removeCallbacks(longPress);
                if (!okConsumed && state == PLAY) { reveal(cx, cy); invalidate(); }
                return true;
            }
            return false;
        }

        private void ok() {
            switch (state) {
                case TITLE: case WIN: case LOSE: if (cardT > 0.3f || state == TITLE) start(); break;
                case MENU:
                    state = PLAY; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                    if (placed) { handler.removeCallbacks(tick); handler.postDelayed(tick, 1000); }
                    break;
            }
            invalidate();
        }

        // ------------------------------------------------------------ 绘制

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(15, 32, 39), Color.rgb(32, 58, 67), Color.rgb(44, 83, 100)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            float top = h * 0.12f;
            float cs = Math.min(w * 0.94f / cols, (h - top - h * 0.04f) / rows);
            float gx = (w - cs * cols) / 2, gy = top + (h - top - cs * rows) / 2 - h * 0.01f;
            boolean showAll = state == LOSE;
            float tn = now();
            if (tn < shakeUntil) {   // 踩雷：棋盘震一下
                float k = (shakeUntil - tn) / 0.45f;
                gx += (float) Math.sin(tn * 70) * cs * 0.12f * k;
                gy += (float) Math.cos(tn * 53) * cs * 0.08f * k;
            }
            for (int y = 0; y < rows; y++)
                for (int x = 0; x < cols; x++) {
                    float l = gx + x * cs, t = gy + y * cs, p = cs * 0.05f, r = cs * 0.14f;
                    int st = cell[y][x];
                    boolean open = st == OPEN || (showAll && mine[y][x]);
                    float op = open ? (tn - openAt[y][x]) / OPEN_T : 1;   // 翻开进度：<0 还没轮到，0~1 正在翻
                    if (open && op > 0) {
                        float pk = easeOutBack(Math.min(1, op * 1.2f));
                        paint.setColor(x == boomX && y == boomY ? Color.rgb(229, 57, 53) : Color.rgb(207, 216, 220));
                        rect.set(l + p, t + p, l + cs - p, t + cs - p);
                        c.drawRoundRect(rect, r, r, paint);
                        c.save();
                        c.scale(pk, pk, l + cs / 2, t + cs / 2);   // 数字 / 地雷弹出来
                        if (mine[y][x]) {
                            emoji.setTextSize(cs * 0.62f);
                            c.drawText("💣", l + cs / 2, t + cs * 0.72f, emoji);
                        } else if (adj[y][x] > 0) {
                            text.setTextSize(cs * 0.6f);
                            text.setColor(NUM_COLORS[adj[y][x]]);
                            c.drawText(String.valueOf(adj[y][x]), l + cs / 2, t + cs * 0.72f, text);
                        }
                        c.restore();
                    }
                    if (!open || op < 1) {
                        // 盖着的格子；正在翻开时缩小、往上浮着消失
                        float k = !open || op <= 0 ? 1 : 1 - easeInCubic(op);
                        c.save();
                        c.scale(k, k, l + cs / 2, t + cs / 2);
                        if (open && op > 0) c.translate(0, -cs * 0.25f * easeOutCubic(op));
                        paint.setColor(Color.rgb(69, 90, 100));
                        rect.set(l + p, t + p + cs * 0.04f, l + cs - p, t + cs - p + cs * 0.04f);
                        c.drawRoundRect(rect, r, r, paint);
                        paint.setColor(Color.rgb(120, 144, 156));
                        rect.set(l + p, t + p, l + cs - p, t + cs - p);
                        c.drawRoundRect(rect, r, r, paint);
                        paint.setColor(Color.argb(50, 255, 255, 255));
                        rect.set(l + cs * 0.18f, t + cs * 0.14f, l + cs * 0.82f, t + cs * 0.3f);
                        c.drawRoundRect(rect, cs * 0.06f, cs * 0.06f, paint);
                        c.restore();
                        float fp = (tn - flagAt[y][x]) / 0.28f, up = (tn - unflagAt[y][x]) / 0.16f;
                        if (st == FLAG && !open && fp > 0) {   // 插旗：弹出来
                            float fk = easeOutBack(Math.min(1, fp));
                            c.save();
                            c.scale(fk, fk, l + cs / 2, t + cs * 0.85f);
                            emoji.setTextSize(cs * 0.58f);
                            c.drawText(showAll && !mine[y][x] ? "❌" : "🚩", l + cs / 2, t + cs * 0.7f, emoji);
                            c.restore();
                        } else if (st == COVERED && up >= 0 && up < 1) {   // 拔旗：缩小消失
                            float fk = 1 - easeInCubic(up);
                            c.save();
                            c.scale(fk, fk, l + cs / 2, t + cs * 0.85f);
                            emoji.setTextSize(cs * 0.58f);
                            c.drawText("🚩", l + cs / 2, t + cs * 0.7f, emoji);
                            c.restore();
                        }
                    }
                }
            if (state == PLAY || state == MENU) {   // 选框
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cs * 0.1f);
                paint.setColor(Color.rgb(255, 213, 79));
                rect.set(gx + dispX * cs + cs * 0.02f, gy + dispY * cs + cs * 0.02f, gx + (dispX + 1) * cs - cs * 0.02f, gy + (dispY + 1) * cs - cs * 0.02f);
                c.drawRoundRect(rect, cs * 0.16f, cs * 0.16f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawHud(c, w, h, top);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        /** template 决定胶囊宽度（按最长的样子算），数字变化时胶囊不伸缩、文字靠左不挪动。 */
        private float pill(Canvas c, float x, float cy, String s, String template, float size, int fg, boolean alignLeft) {
            text.setTextSize(size);
            float pw = Math.max(text.measureText(s), text.measureText(template)) + size * 1.4f, ph = size * 1.7f;
            float cx = alignLeft ? x + pw / 2 : x - pw / 2;
            paint.setColor(Color.argb(40, 255, 255, 255));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(s, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            return pw;
        }

        private void drawHud(Canvas c, int w, int h, float top) {
            float size = top * 0.3f, cy = top * 0.5f;
            long secs = !placed ? 0 : ((state == PLAY || state == MENU) ? SystemClock.uptimeMillis() : endAt) - startAt;
            secs /= 1000;
            if (state != PLAY && state != MENU && !placed) secs = 0;
            String a = LEVEL_NAMES[level] + " " + cols + "×" + rows;
            String b = "雷 " + (mines - flags);
            int best = prefs.getInt("best" + level, 0);
            String d = "用时 " + secs + " 秒" + (best > 0 ? "　最快 " + best + " 秒" : "");
            float wa = pill(c, w * 0.03f, cy, a, a, size, Color.rgb(178, 255, 89), true);
            pill(c, w * 0.03f + wa + size * 0.6f, cy, b, "雷 88", size, Color.rgb(255, 138, 128), true);
            pill(c, w * 0.97f, cy, d, "用时 888 秒" + (best > 0 ? "　最快 888 秒" : ""), size, Color.rgb(255, 213, 79), false);
            text.setTextSize(size * 0.72f);
            text.setColor(Color.argb(160, 255, 255, 255));
            c.drawText("OK 翻开 · 按住 OK 插旗 · 数字上按 OK 自动翻开周围", w / 2f, cy + size * 0.3f, text);
        }

        private void drawCard(Canvas c, int w, int h) {
            float ct = Math.max(0, cardT), e = easeOutBack(ct);
            paint.setColor(Color.argb((int) ((state == LOSE || state == WIN ? 80 : 120) * Math.min(1, ct * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float cw = w * 0.46f, ch = h * 0.5f, cx = w / 2f, cy = h * 0.54f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);   // 从下面带一点回弹地弹上来
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(235, 22, 38, 46));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub = null, l1 = null, hint;
            int tc = Color.rgb(178, 255, 89);
            switch (state) {
                case TITLE:
                    title = "扫雷"; sub = "◀  " + LEVEL_NAMES[level] + "：" + cols + "×" + rows + "，" + mines + " 颗雷  ▶";
                    l1 = "第一下保证不会踩雷"; hint = "按 OK 键开始"; break;
                case MENU:
                    title = "暂停"; tc = Color.rgb(255, 213, 79); l1 = "◀ 回到选难度　　再按 返回 退出"; hint = "按 OK 键继续"; break;
                case WIN:
                    title = "全部找出来啦！"; sub = (endAt - startAt) / 1000 + " 秒" + (newBest ? " · 新纪录！" : "");
                    l1 = "◀ ▶ 换难度"; hint = "按 OK 键再来一局"; break;
                default:
                    title = "哎呀，碰到地雷啦"; tc = Color.rgb(255, 183, 77); sub = "翻开了 " + opened + " 格，真棒！";
                    l1 = "◀ ▶ 换难度"; hint = "按 OK 再来一次吧！"; break;
            }
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.24f, text);
            if (sub != null) {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(h * 0.042f);
                c.drawText(sub, cx, y + ch * 0.4f, text);
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(210, 255, 255, 255));
            if (l1 != null) c.drawText(l1, cx, y + ch * 0.53f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.65f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.85f, text);
            c.restore();
        }
    }
}
