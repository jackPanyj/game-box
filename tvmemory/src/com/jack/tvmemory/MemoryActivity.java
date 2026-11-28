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
        game.onReturn();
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

        private final ArrayList<Card> cards = new ArrayList<>();
        private final ArrayList<Integer> open = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Camera camera = new Camera();
        private final Matrix matrix = new Matrix();
        private final Ui ui = new Ui();
        private final Toon kid = new Toon();          // 卡片上的吉祥物
        private final Critter pet = Critter.cat();
        private float s = 1, ox, oy, cardT;
        private boolean away;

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
            kid.hairStyle = Toon.HAIR_PIGTAIL; kid.skirt = true;
            kid.shirt = 0xFFFF7FAA; kid.pants = 0xFF8E6CEF; kid.shoes = 0xFFFFFFFF; kid.hair = 0xFF3E2723;
            kid.rebuild();
            pet.face = -1;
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
            open.clear(); ui.fx.clear();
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
            cardT = 0;
            kid.land(1); pet.land(1);
            if (music != null) music.pause();
            sound(Sfx.WIN);
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            if (state == PLAY) { state = MENU; cardT = 0; }
            away = true;
            if (music != null) music.pause();
        }

        void onReturn() { away = false; kick(); }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PLAY) {
                state = MENU;
                cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                kick();
                return false;
            }
            if (state == CLEAR) { state = TITLE; cardT = 0; kick(); return false; }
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
                kid.poke(); pet.poke();
            } else if (state == MENU && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { state = TITLE; cardT = 0; sound(Sfx.CLICK); }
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
            ui.fx.update(dt);
            cardT = Math.min(30, cardT + dt);
            kid.pose = state == CLEAR ? Toon.HAPPY : state == MENU ? Toon.THINK : Toon.WAVE;
            pet.pose = state == CLEAR ? Toon.HAPPY : state == MENU ? Toon.SIT : Toon.IDLE;
            kid.update(dt); pet.update(dt);
            if (state != PLAY && !away) busy = true;   // 卡片缓动 + 吉祥物动画
            if (missAt != 0) {
                busy = true;
                if (SystemClock.uptimeMillis() - missAt >= MISS_WAIT) {
                    for (int i : open) cards.get(i).up = false;
                    open.clear();
                    missAt = 0;
                    sound(Sfx.MISS);
                }
            }
            if (state == PLAY) busy = true;   // 计时器每秒刷新、粒子
            invalidate();
            if (busy) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        private void sparkAt(int idx) {
            // 牌桌布局是屏幕像素，换回 1600×900 虚拟坐标给 ui.fx
            float px = gx + (idx % cols) * (cardW + cardGap) + cardW / 2, py = gy + (idx / cols) * (cardH + cardGap) + cardH / 2;
            float vx = (px - ox) / s, vy = (py - oy) / s;
            ui.fx.burst(vx, vy, 0xFFFFEB3B, 12);
            ui.fx.burst(vx, vy, 0, 8, Ui.Fx.CONFETTI);
        }

        // ------------------------------------------------------------ 绘制

        private float gx, gy, gw, gh, cardW, cardH, cardGap;   // 牌桌区域（屏幕像素）

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.min(w / Ui.W, h / Ui.H);
            ox = (w - Ui.W * s) / 2; oy = (h - Ui.H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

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
            float gap = cardGap = h * 0.025f;
            cardH = Math.min((h - top - h * 0.05f - gap * (rows - 1)) / rows, (w * 0.9f - gap * (cols - 1)) / cols * 4f / 3f);
            cardW = cardH * 0.75f;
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
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY) drawPanel(c);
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
            float o = cw * 0.025f;                                    // 深色描边
            paint.setColor(Toon.OUTLINE);
            rect.set(cx - cw / 2 - o, top - o, cx + cw / 2 + o, top + ch + o);
            c.drawRoundRect(rect, rad + o, rad + o, paint);
            rect.set(cx - cw / 2, top, cx + cw / 2, top + ch);
            if (!front) {
                paint.setColor(Color.rgb(70, 82, 160));               // 下半暗、上半亮
                c.drawRoundRect(rect, rad, rad, paint);
                paint.setColor(Color.rgb(98, 113, 200));
                rect.set(cx - cw / 2, top, cx + cw / 2, top + ch * 0.9f);
                c.drawRoundRect(rect, rad, rad, paint);
                rect.set(cx - cw / 2, top, cx + cw / 2, top + ch);
                paint.setColor(Color.argb(60, 255, 255, 255));
                for (int k = 0; k < 3; k++)
                    for (int m = 0; m < 4; m++)
                        c.drawCircle(cx + (k - 1) * cw * 0.28f, top + ch * (0.2f + m * 0.2f), cw * 0.06f, paint);
                paint.setColor(Color.argb(150, 255, 255, 255));
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(ch * 0.22f);
                c.drawText("?", cx, top + ch * 0.58f, text);
                paint.setColor(Color.argb(110, 255, 255, 255));        // 小高光
                c.drawCircle(cx - cw * 0.3f, top + ch * 0.08f, cw * 0.05f, paint);
            } else {
                paint.setColor(card.matched ? Color.rgb(200, 228, 202) : Color.rgb(226, 220, 232));
                c.drawRoundRect(rect, rad, rad, paint);
                paint.setColor(card.matched ? Color.rgb(232, 245, 233) : Color.WHITE);
                rect.set(cx - cw / 2, top, cx + cw / 2, top + ch * 0.92f);
                c.drawRoundRect(rect, rad, rad, paint);
                rect.set(cx - cw / 2, top, cx + cw / 2, top + ch);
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

        /** 胶囊宽度按最长的样子算（固定宽度，数字变化时不晃）。 */
        private float pillW(String longest) {
            ui.text.setTextSize(36 * s);
            return ui.text.measureText(longest) / s + 64 + 34;
        }

        private void drawHud(Canvas c) {
            long ms = (state == CLEAR ? endTime : state == PLAY ? SystemClock.uptimeMillis() : startTime) - startTime;
            float wa = pillW("第 8 关 · 交通工具"), wb = pillW("步数 888　配对 12/12"), wd = pillW("用时 8888 秒");
            ui.pill(c, 40, 26, wa, "🃏", "第 " + (level + 1) + " 关 · " + THEME_NAMES[theme], 0xFF66BB6A, 0);
            ui.pill(c, 40 + wa + 20, 26, wb, "👣", "步数 " + moves + "　配对 " + pairsFound + "/" + cards.size() / 2, 0xFF42A5F5, 0);
            ui.pill(c, Ui.W - 40 - wd, 26, wd, "⏰", "用时 " + (state == TITLE ? 0 : ms / 1000) + " 秒", 0xFFFF9F43, 0);
        }

        private void drawPanel(Canvas c) {
            float top = Ui.H / 2 - 280, bottom = Ui.H / 2 + 280;
            int pairs = SIZES[level][0] * SIZES[level][1] / 2;
            int accent = state == CLEAR ? 0xFF66BB6A : state == MENU ? 0xFF7E8CE0 : 0xFF5C6BC0;
            ui.beginCard(c, cardT, 900, 560, accent);
            kid.draw(c, ui.X(450), ui.Y(bottom - 34), 210 * s);
            pet.draw(c, ui.X(1150), ui.Y(bottom - 34), 150 * s);
            String hint;
            switch (state) {
                case TITLE: {
                    int bm = prefs.getInt("best" + level, 0);
                    ui.title(c, "记忆翻牌", 800, top + 120, 84, 0xFF5C6BC0);
                    ui.title(c, "◀  第 " + (level + 1) + " 关：" + pairs + " 对卡片  ▶", 800, top + 200, 44, 0xFFFFA000);
                    ui.center(c, (bm > 0 ? "最少 " + bm + " 步完成" : "还没完成过") + (level < unlocked ? "" : level == SIZES.length - 1 ? "" : "　过关解锁下一关"),
                            800, top + 262, 30, 0xFF6D5A63);
                    hint = "按 OK 键开始";
                    break;
                }
                case MENU:
                    ui.title(c, "暂停", 800, top + 130, 84, 0xFF7E8CE0);
                    ui.center(c, "◀ 回到选关　　再按 返回 退出", 800, top + 230, 32, 0xFF6D5A63);
                    hint = "按 OK 键继续";
                    break;
                default:
                    ui.title(c, "全部找到啦！", 800, top + 115, 72, 0xFF43A047);
                    ui.stars(c, 800, top + 200, stars, 3, cardT);
                    ui.center(c, moves + " 步 · " + (endTime - startTime) / 1000 + " 秒" + (newBest ? " · 新纪录！" : ""),
                            800, top + 290, 32, newBest ? 0xFFFF5722 : 0xFF6D5A63);
                    hint = level < SIZES.length - 1 ? "按 OK 键挑战第 " + (level + 2) + " 关" : "按 OK 再来一局（换图案）";
            }
            ui.text.setTextSize(80 * 0.48f * s);
            ui.button(c, 800, top + 375, Math.max(300, ui.text.measureText(hint) / s + 90), 80, hint, 0xFF4CAF50, 1);
            ui.hints(c, top + 480, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            ui.endCard(c);
        }
    }
}
