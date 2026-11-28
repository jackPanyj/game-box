package com.jack.tvmemory;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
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
import java.util.Iterator;
import java.util.Random;

/**
 * 记忆翻牌：方向键移动选框，OK 翻牌，找出两张一样的。5 个难度逐级解锁。
 * 返回 / B / Start 打开菜单，菜单里再按返回退出。
 */
public class MemoryActivity extends Activity {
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

    // ---- 手柄十字键 / 左摇杆 → 方向键 ----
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
            if (dir != padDir) {
                if (dir >= 0) game.key(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final int TITLE = 0, PLAY = 1, MENU = 2, CLEAR = 3;
        private static final int[][] SIZES = {{3, 2}, {4, 3}, {4, 4}, {5, 4}, {6, 4}};   // 列 × 行
        private static final String[] THEME_NAMES = {"动物", "水果", "交通工具", "海洋"};
        private static final String[][] THEMES = {
                {"🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼", "🐨", "🐯", "🦁", "🐮", "🐷", "🐸", "🐵", "🐔", "🐧"},
                {"🍎", "🍊", "🍋", "🍌", "🍉", "🍇", "🍓", "🍒", "🍑", "🍍", "🥝", "🥥", "🍐", "🥕", "🌽"},
                {"🚗", "🚕", "🚌", "🚓", "🚑", "🚒", "🚜", "🚲", "🛵", "🚀", "✈️", "🚁", "⛵", "🚂"},
                {"🐳", "🐬", "🐟", "🐠", "🐡", "🦀", "🐙", "🦑", "🐚", "🦈", "🐢", "🦐"},
        };
        private static final long FLIP_MS = 380, MISS_WAIT = 1150, SHAKE_FROM = 600, SHAKE_MS = 320;

        static final class Card { String face; boolean up, matched; float flip; /* 0 背面 → 1 正面 */ float glow; }
        static final class Spark { float x, y, vx, vy, life; }

        private final ArrayList<Card> cards = new ArrayList<>();
        private final ArrayList<Spark> sparks = new ArrayList<>();
        private final ArrayList<Integer> open = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Camera camera = new Camera();
        private final Matrix matrix = new Matrix();

        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;

        private int state = TITLE;
        private int level, unlocked, theme;
        private int cols, rows, cursor, moves, pairsFound;
        private long startTime, endTime, missAt;
        private int stars;
        private boolean newBest;
        private boolean frameScheduled;
        private long lastFrame;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("memory", Context.MODE_PRIVATE);
            unlocked = prefs.getInt("unlocked", 0);
            level = Math.min(unlocked, SIZES.length - 1);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            emoji.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            deal();
        }

        // ------------------------------------------------------------ 规则

        private void deal() {
            cols = SIZES[level][0]; rows = SIZES[level][1];
            int pairs = cols * rows / 2;
            theme = random.nextInt(THEMES.length);
            ArrayList<String> pool = new ArrayList<>();
            Collections.addAll(pool, THEMES[theme]);
            Collections.shuffle(pool, random);
            cards.clear();
            for (int i = 0; i < pairs; i++) for (int k = 0; k < 2; k++) { Card c = new Card(); c.face = pool.get(i); cards.add(c); }
            Collections.shuffle(cards, random);
            open.clear(); sparks.clear();
            cursor = 0; moves = 0; pairsFound = 0; missAt = 0; newBest = false;
        }

        private void start() {
            deal();
            state = PLAY;
            startTime = SystemClock.uptimeMillis();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            kick();
        }

        private void flipCursor() {
            if (missAt != 0) return;                // 等待翻错的两张盖回去
            Card c = cards.get(cursor);
            if (c.up || c.matched) return;
            c.up = true;
            open.add(cursor);
            sound(Sfx.FLIP);
            if (open.size() == 2) {
                moves++;
                Card a = cards.get(open.get(0)), b = cards.get(open.get(1));
                if (a.face.equals(b.face)) {
                    a.matched = b.matched = true;
                    a.glow = b.glow = 1;
                    open.clear();
                    pairsFound++;
                    sound(Sfx.MATCH);
                    for (int idx : new int[]{indexOf(a), indexOf(b)}) sparkAt(idx);
                    if (pairsFound == cards.size() / 2) win();
                } else {
                    missAt = SystemClock.uptimeMillis();
                }
            }
            kick();
        }

        private int indexOf(Card c) { return cards.indexOf(c); }

        private void win() {
            endTime = SystemClock.uptimeMillis();
            int pairs = cards.size() / 2;
            stars = moves <= pairs + 2 ? 3 : moves <= pairs * 2 ? 2 : 1;
            int bestMoves = prefs.getInt("best" + level, 0);
            SharedPreferences.Editor e = prefs.edit();
            if (bestMoves == 0 || moves < bestMoves) { e.putInt("best" + level, moves); newBest = true; }
            if (level == unlocked && unlocked < SIZES.length - 1) { unlocked++; e.putInt("unlocked", unlocked); }
            e.apply();
            state = CLEAR;
            if (music != null) music.pause();
            sound(Sfx.WIN);
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            if (state == PLAY) state = MENU;
            if (music != null) music.pause();
        }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PLAY) {
                state = MENU;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                invalidate();
                return false;
            }
            if (state == CLEAR) { state = TITLE; invalidate(); return false; }
            return true;
        }

        boolean key(int keyCode, int repeat) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                    arrow(keyCode, repeat);
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_SPACE:
                    if (repeat == 0) ok();
                    return true;
                default:
                    return false;
            }
        }

        private void arrow(int keyCode, int repeat) {
            if (state == PLAY) {
                int r = cursor / cols, c = cursor % cols;
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) r = (r + rows - 1) % rows;
                else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) r = (r + 1) % rows;
                else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) c = (c + cols - 1) % cols;
                else c = (c + 1) % cols;
                cursor = r * cols + c;
                sound(Sfx.MOVE);
                invalidate();
                return;
            }
            if (repeat > 0) return;
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); }
            else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); }
            else if (state == TITLE) {
                int d = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                level = Math.max(0, Math.min(unlocked, level + d));
                deal();
                sound(Sfx.CLICK);
            } else if (state == MENU && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { state = TITLE; sound(Sfx.CLICK); }
            invalidate();
        }

        private void ok() {
            switch (state) {
                case TITLE: start(); break;
                case PLAY: flipCursor(); break;
                case MENU:
                    state = PLAY; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                    break;
                case CLEAR:
                    if (level < unlocked || level < SIZES.length - 1) level = Math.min(unlocked, level + 1);
                    start();
                    break;
            }
            invalidate();
        }

        // ------------------------------------------------------------ 动画

        private void kick() {
            if (!frameScheduled) { frameScheduled = true; lastFrame = 0; Choreographer.getInstance().postFrameCallback(this); }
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
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            boolean busy = false;
            float step = dt * 1000f / FLIP_MS;
            for (Card c : cards) {
                float target = (c.up || c.matched) ? 1 : 0;
                if (c.flip < target) { c.flip = Math.min(target, c.flip + step); busy = true; }
                else if (c.flip > target) { c.flip = Math.max(target, c.flip - step); busy = true; }
                if (c.glow > 0) { c.glow = Math.max(0, c.glow - dt * 1.2f); busy = true; }
            }
            for (Iterator<Spark> it = sparks.iterator(); it.hasNext(); ) {
                Spark s = it.next();
                s.life -= dt; s.x += s.vx * dt; s.y += s.vy * dt; s.vy += 0.8f * dt;
                if (s.life <= 0) it.remove();
            }
            if (!sparks.isEmpty()) busy = true;
            if (missAt != 0) {
                busy = true;
                if (SystemClock.uptimeMillis() - missAt >= MISS_WAIT) {
                    for (int i : open) cards.get(i).up = false;
                    open.clear();
                    missAt = 0;
                    sound(Sfx.MISS);
                }
            }
            if (state == PLAY) busy = true;   // 计时器每秒刷新
            invalidate();
            if (busy) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        private void sparkAt(int idx) {
            float cx = (idx % cols + 0.5f) / cols, cy = (idx / cols + 0.5f) / rows;   // 先存相对位置，绘制时换算
            for (int i = 0; i < 14; i++) {
                Spark s = new Spark();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 0.05f + random.nextFloat() * 0.18f;
                s.x = cx; s.y = cy; s.vx = (float) Math.cos(a) * sp; s.vy = (float) Math.sin(a) * sp - 0.1f;
                s.life = 0.6f + random.nextFloat() * 0.4f;
                sparks.add(s);
            }
        }

        // ------------------------------------------------------------ 绘制

        private float gx, gy, gw, gh;   // 牌桌区域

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

            float top = h * 0.13f;
            float gap = h * 0.025f;
            float cardH = Math.min((h - top - h * 0.05f - gap * (rows - 1)) / rows, (w * 0.9f - gap * (cols - 1)) / cols * 4f / 3f);
            float cardW = cardH * 0.75f;
            gw = cols * cardW + (cols - 1) * gap; gh = rows * cardH + (rows - 1) * gap;
            gx = (w - gw) / 2; gy = top + (h - top - h * 0.03f - gh) / 2;

            float shake = 0;   // 翻错：两张牌先摇一摇再盖回去
            if (missAt != 0) {
                long el = SystemClock.uptimeMillis() - missAt - SHAKE_FROM;
                if (el > 0 && el < SHAKE_MS) {
                    float p = el / (float) SHAKE_MS;
                    shake = (float) Math.sin(p * Math.PI * 6) * (1 - p) * cardW * 0.06f;
                }
            }
            for (int i = 0; i < cards.size(); i++) {
                float x = gx + (i % cols) * (cardW + gap), y = gy + (i / cols) * (cardH + gap);
                if (shake != 0 && open.contains(i)) x += shake;
                drawCard(c, cards.get(i), x, y, cardW, cardH, state == PLAY && i == cursor);
            }
            paint.setColor(Color.rgb(255, 235, 59));
            for (Spark s : sparks) {
                paint.setAlpha((int) (255 * Math.min(1, s.life)));
                c.drawCircle(gx + s.x * gw, gy + s.y * gh, h * 0.008f, paint);
            }
            paint.setAlpha(255);
            drawHud(c, w, h, top);
            if (state != PLAY) drawCard(c, w, h);
        }

        /** 缓入缓出（三次方）：起步慢、中间快、收尾慢。 */
        private static float ease(float t) {
            return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
        }

        private void drawCard(Canvas c, Card card, float x, float y, float cw, float ch, boolean selected) {
            float lift = selected ? ch * 0.04f : 0;
            float e = ease(card.flip);
            float angle = e * 180f;                                   // 0 背面朝上 → 180 正面朝上
            boolean front = angle > 90f;
            float arc = (float) Math.sin(e * Math.PI);                // 翻到一半时抬得最高
            float bounce = 0;                                         // 配对成功：弹一下
            if (card.glow > 0) {
                float p = 1 - card.glow;
                bounce = (float) Math.sin(p * Math.PI * 2.5f) * (1 - p) * 0.12f;
            }
            float scale = 1 + arc * 0.1f + bounce;
            float cx = x + cw / 2, cy = y + ch / 2 - lift - arc * ch * 0.06f, rad = cw * 0.1f;

            if (selected) {
                paint.setColor(Color.argb(150, 255, 213, 79));
                rect.set(x - cw * 0.06f, y - lift - cw * 0.06f, x + cw * 1.06f, y + ch - lift + cw * 0.06f);
                c.drawRoundRect(rect, rad * 1.3f, rad * 1.3f, paint);
            }
            // 影子：牌抬得越高，影子越淡、离得越远；侧立时变窄
            float sw = cw * scale * Math.max(0.2f, Math.abs((float) Math.cos(Math.toRadians(angle))));
            float sy = y + ch * 0.03f + arc * ch * 0.05f;
            paint.setColor(Color.argb((int) (90 - 45 * arc), 0, 0, 0));
            rect.set(cx - sw / 2, sy, cx + sw / 2, sy + ch * scale);
            c.drawRoundRect(rect, rad, rad, paint);

            c.save();
            camera.save();
            camera.setLocation(0, 0, -Math.max(8f, cw / 72f * 2.5f));   // 镜头距离，决定透视有多强
            camera.rotateY(front ? angle - 180f : angle);
            camera.getMatrix(matrix);
            camera.restore();
            matrix.preTranslate(-cx, -cy);
            matrix.postTranslate(cx, cy);
            c.concat(matrix);
            c.scale(scale, scale, cx, cy);
            float top = cy - ch / 2;
            rect.set(cx - cw / 2, top, cx + cw / 2, top + ch);
            if (!front) {
                paint.setColor(Color.rgb(92, 107, 192));
                c.drawRoundRect(rect, rad, rad, paint);
                paint.setColor(Color.argb(60, 255, 255, 255));
                for (int k = 0; k < 3; k++)
                    for (int m = 0; m < 4; m++)
                        c.drawCircle(cx + (k - 1) * cw * 0.28f, top + ch * (0.2f + m * 0.2f), cw * 0.06f, paint);
                paint.setColor(Color.argb(150, 255, 255, 255));
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(ch * 0.22f);
                c.drawText("?", cx, top + ch * 0.58f, text);
            } else {
                paint.setColor(card.matched ? Color.rgb(232, 245, 233) : Color.WHITE);
                c.drawRoundRect(rect, rad, rad, paint);
                if (card.glow > 0) {
                    paint.setColor(Color.argb((int) (180 * card.glow), 255, 235, 59));
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(cw * 0.06f);
                    c.drawRoundRect(rect, rad, rad, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                emoji.setTextSize(cw * 0.6f);
                emoji.setAlpha(card.matched ? 200 : 255);
                c.drawText(card.face, cx, top + ch * 0.5f + cw * 0.22f, emoji);
            }
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String s, float size, int fg) {
            text.setTextSize(size);
            float pw = text.measureText(s) + size * 1.4f, ph = size * 1.7f;
            paint.setColor(Color.argb(40, 255, 255, 255));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(s, cx, cy + size * 0.36f, text);
        }

        private float pw(String s, float size) { text.setTextSize(size); return text.measureText(s) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h, float top) {
            float size = top * 0.3f, cy = top * 0.5f;
            long ms = (state == CLEAR ? endTime : state == PLAY ? SystemClock.uptimeMillis() : startTime) - startTime;
            String a = "第 " + (level + 1) + " 关 · " + THEME_NAMES[theme];
            String b = "步数 " + moves + "　配对 " + pairsFound + "/" + cards.size() / 2;
            String d = "用时 " + (state == TITLE ? 0 : ms / 1000) + " 秒";
            float left = w * 0.04f;
            float wa = pw(a, size), wb = pw(b, size);
            pill(c, left + wa / 2, cy, a, size, Color.rgb(178, 255, 89));
            pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.WHITE);
            float wd = pw(d, size);
            pill(c, w * 0.96f - wd / 2, cy, d, size, Color.rgb(255, 213, 79));
        }

        private void drawCard(Canvas c, int w, int h) {
            paint.setColor(Color.argb(120, 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float cw = w * 0.46f, ch = h * 0.52f, cx = w / 2f, cy = h * 0.53f, rad = h * 0.04f;
            paint.setColor(Color.argb(240, 22, 38, 46));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            int pairs = SIZES[level][0] * SIZES[level][1] / 2;
            String title, sub = null, l1 = null, hint;
            int tc = Color.rgb(178, 255, 89);
            switch (state) {
                case TITLE: {
                    title = "记忆翻牌";
                    int bm = prefs.getInt("best" + level, 0);
                    sub = "◀  第 " + (level + 1) + " 关：" + pairs + " 对卡片  ▶";
                    l1 = (bm > 0 ? "最少 " + bm + " 步完成" : "还没完成过") + (level < unlocked ? "" : level == SIZES.length - 1 ? "" : "　过关解锁下一关");
                    hint = "按 OK 键开始";
                    break;
                }
                case MENU:
                    title = "暂停"; tc = Color.rgb(255, 213, 79); l1 = "◀ 回到选关　　再按 返回 退出"; hint = "按 OK 键继续"; break;
                default: {
                    StringBuilder st = new StringBuilder();
                    for (int i = 0; i < 3; i++) st.append(i < stars ? "★" : "☆");
                    title = "全部找到啦！"; sub = st.toString();
                    l1 = moves + " 步 · " + (endTime - startTime) / 1000 + " 秒" + (newBest ? " · 新纪录！" : "");
                    hint = level < SIZES.length - 1 ? "按 OK 键挑战第 " + (level + 2) + " 关" : "按 OK 键再来一局（换一套图案）";
                }
            }
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.22f, text);
            if (sub != null) {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(h * (state == CLEAR ? 0.08f : 0.045f));
                c.drawText(sub, cx, y + ch * (state == CLEAR ? 0.42f : 0.38f), text);
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(210, 255, 255, 255));
            if (l1 != null) c.drawText(l1, cx, y + ch * 0.53f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.65f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.85f, text);
        }
    }
}
