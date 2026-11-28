package com.jack.tvcloud;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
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
import java.util.Random;

/**
 * 跳跳云：星仔自己会在云朵上弹跳，◀ ▶ 左右控制（从屏幕一边出去会从另一边回来），越跳越高。
 * 云朵有四种：白云、会飘的云、只能踩一次的薄云、带弹簧的云。收集星星和糖果加分。
 * 宝宝模式（KidCare.baby()）：云朵更宽、没有薄云、掉下去时有一次彩虹气垫接住，最高分单独记。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 */
public class CloudActivity extends Activity {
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
            if (dir != padDir) {   // 摇杆回中时也要“松开”方向
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, START_Y = 800;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int GROUND = 0, NORMAL = 1, MOVING = 2, THIN = 3, SPRING = 4;
        private static final float GRAV = 1900, BOUNCE_V = 1180, SPRING_V = 1900, HW = 30;
        private static final String[] TREATS = {"⭐", "🍬", "🍭", "⭐"};

        static final class Cloud { float x, y, w, x0, range, phase, speed, sq, goneT = -1, springT = 9; int type; }
        static final class Item { float x, y, phase, takenT = -1; int kind; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Cloud> clouds = new ArrayList<>(), cloudPool = new ArrayList<>();
        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, left, right, recordShown;

        // 宝宝模式：云更宽更密、没有薄云、有一次彩虹气垫，最高分单独记
        private final boolean baby = KidCare.baby();
        private final float runMax = baby ? 440 : 540;
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, score, best, heightM, treats, facing = 1, nextMilestone = 100;
        private long lastFrame;
        private float time, cardT, shake, scorePulse, treatPulse, shownScore, cushionT = 9, recordT = 9;
        private float px = W / 2, py = START_Y, vx, vy, sq, sqV, blinkT = 2, spin = 9;
        private float camY, camTarget, nextY, lastX = W / 2;
        private boolean cushion;
        private int skyKey = -999;
        private Shader sky;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("cloud", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            resetWorld();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 世界

        private void resetWorld() {
            cloudPool.addAll(clouds); clouds.clear(); items.clear();
            Cloud g = cloud(GROUND, 0, START_Y, W);   // 最下面一整条大云垫
            g.x0 = 0;
            px = W / 2; py = START_Y; vx = 0; vy = -BOUNCE_V; sq = 0; sqV = 0;
            camY = camTarget = 0; nextY = START_Y - 170; lastX = W / 2;
            heightM = 0; treats = 0; score = 0; shownScore = 0;
            fill();
        }

        private float hgt() { return Math.max(0, START_Y - camY); }

        private Cloud cloud(int type, float x, float y, float w) {
            Cloud c = cloudPool.isEmpty() ? new Cloud() : cloudPool.remove(cloudPool.size() - 1);
            c.type = type; c.x = c.x0 = x; c.y = y; c.w = w; c.sq = 0; c.goneT = -1; c.springT = 9;
            c.range = 0; c.phase = random.nextFloat() * 6.28f; c.speed = 0.8f + random.nextFloat() * 0.6f;
            clouds.add(c);
            return c;
        }

        /** 往上补云：主路线上的云一定够得着；薄云只当额外的“陷阱”。 */
        private void fill() {
            while (nextY > camY - 400) {
                float up = START_Y - nextY;
                float k = Math.min(1, up / 9000f);
                float cw = baby ? 290 - 30 * k : 230 - 60 * k;
                float stepMax = baby ? 150 + 50 * k : 160 + 120 * k;
                float x = lastX + (random.nextFloat() * 2 - 1) * (baby ? 380 : 480);
                x = Math.max(20, Math.min(W - cw - 20, x));
                float r = random.nextFloat();
                int type = NORMAL;
                if (up > 600 && r < 0.08f + 0.04f * k) type = SPRING;
                else if (up > 900 && r < 0.3f + 0.15f * k) type = MOVING;
                Cloud c = cloud(type, x, nextY, cw);
                if (type == MOVING) {
                    c.range = Math.min(240, 120 + 160 * k);
                    c.x0 = Math.max(20 + c.range, Math.min(W - cw - 20 - c.range, x));
                    c.speed *= baby ? 0.6f : 0.9f + k * 0.5f;
                }
                lastX = c.x0;
                // 收集物：放在云上方
                if (random.nextFloat() < 0.32f) {
                    Item it = new Item();
                    it.x = c.x0 + cw / 2; it.y = nextY - 140 - random.nextFloat() * 80; it.phase = random.nextFloat() * 6;
                    it.kind = random.nextInt(TREATS.length);
                    items.add(it);
                }
                float step = 110 + random.nextFloat() * (stepMax - 110);
                // 薄云（宝宝模式没有）：夹在两朵云中间，换个位置
                if (!baby && up > 1400 && random.nextFloat() < 0.25f + 0.2f * k) {
                    float tx = random.nextFloat() * (W - 220) + 20;
                    if (Math.abs(tx - c.x0) > 300) cloud(THIN, tx, nextY - step / 2, 200);
                }
                nextY -= step;
            }
            for (int i = clouds.size() - 1; i >= 0; i--) {
                Cloud c = clouds.get(i);
                if (c.y > camY + H + 250) cloudPool.add(clouds.remove(i));
            }
            for (int i = items.size() - 1; i >= 0; i--) if (items.get(i).y > camY + H + 250) items.remove(i);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            float keep = px;
            resetWorld();
            px = keep;
            bits.clear(); pops.clear();
            cushion = baby; cushionT = 9; newRecord = false; nextMilestone = 100; recordShown = false; recordT = 9;
            left = right = false;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void gameOver() {
            state = OVER; cardT = -0.4f;
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        void onLeave() {
            hidden = true;
            left = right = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                left = right = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; resetWorld(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { left = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { right = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { left = true; return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { right = true; return true; }
                return isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.3f)) newGame();
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == PAUSE) newGame();
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
            }
            return false;
        }

        // ------------------------------------------------------------ 更新

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() { super.onAttachedToWindow(); kick(); }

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
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 700 * dt;
                if (b.life <= 0) bitPool.add(bits.remove(i));
            }
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            treatPulse = Math.max(0, treatPulse - dt * 4);
            cardT = Math.min(1, cardT + dt / 0.4f);
            cushionT += dt; recordT += dt; spin += dt;
            blinkT -= dt; if (blinkT < -0.15f) blinkT = 2 + random.nextFloat() * 3;
            float acc = -210 * sq - 15 * sqV;   // 挤压回弹
            sqV += acc * dt; sq += sqV * dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            if (state == PAUSE) return;
            time += dt;   // 暂停时冻结，飘动的云不会跳位置

            for (Cloud c : clouds) {
                c.sq = Math.max(0, c.sq - dt * 3);
                c.springT += dt;
                if (c.goneT >= 0) c.goneT += dt;
                if (c.type == MOVING) c.x = c.x0 + (float) Math.sin(time * c.speed + c.phase) * c.range;   // 正弦往返，两头自然减速
            }
            for (int i = items.size() - 1; i >= 0; i--) {
                Item it = items.get(i);
                if (it.takenT >= 0) { it.takenT += dt; if (it.takenT > 0.5f) items.remove(i); }
            }

            if (state == TITLE) {   // 开始画面：星仔在大云垫上蹦，左右轻轻晃
                vx = 0;
                px += (230 - px) * Math.min(1, dt * 3);   // 站在左边，不被卡片挡住
                physics(dt);
                return;
            }
            if (state == OVER) return;

            int dir = (right ? 1 : 0) - (left ? 1 : 0);
            if (dir != 0) facing = dir;
            float target = dir * runMax;
            float a = dir != 0 ? 2300 : 1500;   // 速度缓动：按住加速，松开慢慢停
            if (vx < target) vx = Math.min(target, vx + a * dt); else if (vx > target) vx = Math.max(target, vx - a * dt);
            physics(dt);

            // 收集物
            for (Item it : items) {
                if (it.takenT >= 0) continue;
                float iy = it.y + (float) Math.sin(time * 3 + it.phase) * 8;
                float dx = Math.abs(px - it.x);
                dx = Math.min(dx, W - dx);
                if (dx < 60 && Math.abs(py - 40 - iy) < 70) {
                    it.takenT = 0; treats++; treatPulse = 1; scorePulse = 1;
                    sparks(it.x, iy, 10, Color.rgb(255, 238, 88));
                    pop(it.x, iy - 40, "+10", Color.rgb(255, 238, 88), 44);
                    sound(Sfx.STAR);
                }
            }

            // 镜头只往上走，平滑跟随
            camTarget = Math.min(camTarget, py - 430);
            camY += (camTarget - camY) * Math.min(1, dt * 4);
            fill();
            heightM = Math.max(heightM, (int) ((START_Y - py) / 20));
            score = heightM + treats * 10;
            if (heightM >= nextMilestone) {   // 每 100 米庆祝一下
                pop(W / 2, camY + 300, nextMilestone + " 米！", Color.rgb(178, 255, 89), 64);
                sound(Sfx.RECORD);
                nextMilestone += 100;
            }
            if (!recordShown && best > 0 && score > best) {
                recordShown = true; recordT = 0;
                pop(px, py - 160, "新纪录！", Color.rgb(255, 213, 79), 60);
                sound(Sfx.RECORD);
            }

            // 掉出屏幕底部
            if (py - camY > H - 40 && vy > 0) {
                if (cushion) {   // 宝宝模式：彩虹气垫接住一次
                    cushion = false; cushionT = 0;
                    py = camY + H - 40; vy = -SPRING_V * 1.05f; sqV += 3; shake = 0.2f;
                    pop(px, py - 120, "接住啦！", Color.rgb(255, 205, 210), 54);
                    sparks(px, py, 16, Color.rgb(255, 128, 171));
                    sound(Sfx.CUSHION);
                } else if (py - camY > H + 80) gameOver();
            }
        }

        private void physics(float dt) {
            float old = py;
            vy = Math.min(1300, vy + GRAV * dt);
            py += vy * dt;
            px += vx * dt;
            if (px < 0) px += W; else if (px >= W) px -= W;   // 左右穿屏
            if (vy <= 0) return;
            for (Cloud c : clouds) {
                if (c.goneT >= 0) continue;
                if (old > c.y + 1 || py < c.y) continue;
                if (!overX(c)) continue;
                land(c);
                return;
            }
        }

        private boolean overX(Cloud c) {
            if (c.type == GROUND) return true;
            float l = c.x - HW * 0.6f, r = c.x + c.w + HW * 0.6f;
            return (px >= l && px <= r) || (px + W >= l && px + W <= r) || (px - W >= l && px - W <= r);
        }

        private void land(Cloud c) {
            py = c.y;
            c.sq = 1;
            sqV += 2.6f;
            if (c.type == SPRING) {
                vy = -SPRING_V; c.springT = 0; spin = 0;
                sparks(px, c.y, 8, Color.rgb(255, 213, 79));
                sound(Sfx.SPRING);
            } else {
                vy = -BOUNCE_V;
                if (state == PLAY) sound(Sfx.BOUNCE);
            }
            if (c.type == THIN) {   // 薄云踩一下就散掉（还是会弹起来）
                c.goneT = 0;
                puffs(c.x + c.w / 2, c.y + 10);
                sound(Sfx.BREAK);
            }
        }

        private Bit bit() {
            Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
            bits.add(b);
            return b;
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 200; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 160 + random.nextFloat() * 300;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 100;
                b.max = b.life = 0.5f + random.nextFloat() * 0.35f; b.color = color; b.star = i % 2 == 0; b.size = 7;
            }
        }

        private void puffs(float x, float y) {
            for (int i = 0; i < 10 && bits.size() < 200; i++) {
                Bit b = bit();
                b.x = x + (random.nextFloat() - 0.5f) * 180; b.y = y + (random.nextFloat() - 0.5f) * 20;
                b.vx = (random.nextFloat() - 0.5f) * 160; b.vy = -40 - random.nextFloat() * 60;
                b.max = b.life = 0.5f + random.nextFloat() * 0.3f; b.color = Color.WHITE; b.star = false; b.size = 16;
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 0.95f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private float WY(float wy) { return oy + (wy - camY) * s; }

        private static int lerpColor(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        // 越高天色越深：白天 → 黄昏 → 紫色 → 星空
        private static final int[] SKY_TOP = {Color.rgb(100, 181, 246), Color.rgb(255, 138, 101), Color.rgb(126, 87, 194), Color.rgb(26, 35, 126)};
        private static final int[] SKY_BOT = {Color.rgb(225, 245, 254), Color.rgb(255, 224, 178), Color.rgb(248, 187, 208), Color.rgb(92, 107, 192)};

        private float night() { return clamp01((hgt() - 9000) / 6000f); }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            // 天空渐变按高度分段重建，颜色变化时才 new
            int key = (int) (hgt() / 150);
            if (key != skyKey || sky == null) {
                skyKey = key;
                float p = Math.min(2.999f, hgt() / 5000f);
                int i = (int) p; float f = easeInOutCubic(p - i);
                sky = new LinearGradient(0, 0, 0, h, lerpColor(SKY_TOP[i], SKY_TOP[i + 1], f), lerpColor(SKY_BOT[i], SKY_BOT[i + 1], f), Shader.TileMode.CLAMP);
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawBackdrop(c);
            for (Cloud cl : clouds) drawCloud(c, cl);
            for (Item it : items) drawItem(c, it);
            if (cushionT < 1.6f) drawCushion(c);
            drawStar(c, px);
            if (px < 70) drawStar(c, px + W);          // 穿屏时两边各画一半
            else if (px > W - 70) drawStar(c, px - W);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(b.size * 4 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), WY(b.y) + b.size * 1.3f * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | ((int) (a * 0.85f) << 24));
                    c.drawCircle(X(b.x), WY(b.y), b.size * s, paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), WY(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, WY(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), WY(y), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        /** 背景：远处的小星星（晚上才亮）和淡淡的云影，按 0.3 倍速度视差滚动。 */
        private void drawBackdrop(Canvas c) {
            float n = night();
            if (n > 0) {
                for (int i = 0; i < 40; i++) {
                    float sx = (i * 397) % W, sy = ((i * 211 - camY * 0.15f) % H + H) % H;
                    float tw = 0.6f + 0.4f * (float) Math.sin(time * 2 + i);
                    paint.setColor(Color.argb((int) (220 * n * tw), 255, 255, 255));
                    c.drawCircle(X(sx), Y(sy), (2 + i % 3) * s, paint);
                }
            }
            paint.setColor(Color.argb(70, 255, 255, 255));
            for (int i = 0; i < 6; i++) {
                float cx = (i * 293 + 80) % (W - 200), cy = ((i * 180 - camY * 0.3f) % 1080 + 1080) % 1080 - 90;
                float k = 0.8f + (i % 3) * 0.3f;
                c.drawCircle(X(cx), Y(cy), 40 * k * s, paint);
                c.drawCircle(X(cx + 50 * k), Y(cy - 16 * k), 52 * k * s, paint);
                c.drawCircle(X(cx + 104 * k), Y(cy), 38 * k * s, paint);
            }
        }

        private void drawCloud(Canvas c, Cloud cl) {
            float y = WY(cl.y);
            if (y < -100 * s || y > (H + 100) * s + oy) return;
            float alpha = 1, scale = 1;
            if (cl.goneT >= 0) {   // 薄云散掉：缩小 + 淡出
                float t = clamp01(cl.goneT / 0.35f);
                alpha = 1 - easeOutCubic(t); scale = 1 + 0.3f * easeOutCubic(t);
                if (alpha <= 0.01f) return;
            }
            float dip = 14 * easeOutBack(cl.sq) * cl.sq;   // 被踩：往下一沉再弹回
            float sqx = 1 + 0.06f * cl.sq, sqy = 1 - 0.18f * cl.sq;
            if (cl.type == GROUND) {   // 底下的大云垫
                paint.setColor(Color.rgb(236, 239, 241));
                c.drawRect(X(0), WY(cl.y + 20 + dip), X(W), WY(cl.y + 400), paint);
                paint.setColor(Color.WHITE);
                for (int i = 0; i < 18; i++) c.drawCircle(X(i * 95 + 20), WY(cl.y + 24 + dip + (i % 2) * 8), 55 * s, paint);
                return;
            }
            float cx = cl.x + cl.w / 2, cy = cl.y + 22 + dip;
            c.save();
            c.scale(sqx * scale, sqy * scale, X(cx), WY(cl.y + dip));
            int body, shade;
            switch (cl.type) {
                case MOVING: body = Color.rgb(225, 245, 254); shade = Color.rgb(129, 212, 250); break;
                case THIN: body = Color.argb(160, 255, 255, 255); shade = Color.argb(110, 207, 216, 220); break;
                case SPRING: body = Color.rgb(255, 249, 196); shade = Color.rgb(255, 213, 79); break;
                default: body = Color.WHITE; shade = Color.rgb(207, 216, 220); break;
            }
            int ab = (int) (Color.alpha(body) * alpha), as = (int) (Color.alpha(shade) * alpha);
            paint.setColor((shade & 0x00FFFFFF) | (as << 24));
            rect.set(X(cl.x), WY(cy - 6), X(cl.x + cl.w), WY(cy + 26));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            paint.setColor((body & 0x00FFFFFF) | (ab << 24));
            rect.set(X(cl.x), WY(cy - 16), X(cl.x + cl.w), WY(cy + 18));
            c.drawRoundRect(rect, 17 * s, 17 * s, paint);
            int bumps = Math.max(2, (int) (cl.w / 70));
            for (int i = 0; i < bumps; i++) {
                float bx = cl.x + cl.w * (i + 0.5f) / bumps;
                c.drawCircle(X(bx), WY(cy - 16), (26 + (i % 2) * 8) * s, paint);
            }
            if (cl.type == THIN) {   // 薄云：虚线一样的小裂缝
                paint.setColor(Color.argb((int) (120 * alpha), 144, 164, 174));
                for (int i = 1; i < 4; i++) c.drawRect(X(cl.x + cl.w * i / 4 - 3), WY(cy - 10), X(cl.x + cl.w * i / 4 + 3), WY(cy + 10), paint);
            }
            if (cl.type == MOVING) {   // 会飘的云：两边小箭头
                paint.setColor(Color.argb(150, 41, 182, 246));
                for (int sd = -1; sd <= 1; sd += 2) {
                    float ax = sd < 0 ? cl.x + 16 : cl.x + cl.w - 16;
                    path.reset();
                    path.moveTo(X(ax + sd * 10), WY(cy));
                    path.lineTo(X(ax - sd * 4), WY(cy - 9));
                    path.lineTo(X(ax - sd * 4), WY(cy + 9));
                    path.close();
                    c.drawPath(path, paint);
                }
            }
            c.restore();
            if (cl.type == SPRING) {   // 云上的小弹簧，被踩时压一下再弹起
                float comp = 0;
                if (cl.springT < 0.45f) { float p = cl.springT / 0.45f; comp = (float) Math.sin(p * Math.PI * 2.2f) * (1 - p); }
                float base = cl.y - 2 + dip, top = base - 34 * (1 - 0.5f * comp);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setColor(Color.rgb(120, 144, 156));
                path.reset();
                path.moveTo(X(cx), WY(base));
                for (int i = 1; i <= 4; i++) path.lineTo(X(cx + (i % 2 == 0 ? -14 : 14)), WY(base - (base - top - 8) * i / 4));
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(239, 83, 80));
                rect.set(X(cx - 26), WY(top - 4), X(cx + 26), WY(top + 8));
                c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            }
        }

        private void drawItem(Canvas c, Item it) {
            float iy = it.y + (float) Math.sin(time * 3 + it.phase) * 8;
            float k = 1, a = 1, rise = 0;
            if (it.takenT >= 0) {   // 被吃掉：放大上浮淡出
                float t = clamp01(it.takenT / 0.5f);
                k = 1 + 0.6f * easeOutCubic(t); a = 1 - t; rise = 60 * easeOutCubic(t);
            }
            float y = WY(iy - rise);
            if (y < -80 * s || y > (H + 80) * s + oy) return;
            paint.setColor(Color.argb((int) (70 * a), 255, 255, 200));   // 光晕
            c.drawCircle(X(it.x), y, 40 * s * k * (1 + 0.1f * (float) Math.sin(time * 5 + it.phase)), paint);
            text.setTextSize(50 * s * k);
            text.setColor(Color.argb((int) (255 * a), 0, 0, 0));
            c.drawText(TREATS[it.kind], X(it.x), y + 18 * s * k, text);
        }

        private void drawCushion(Canvas c) {
            float t = cushionT;
            float k = t < 0.35f ? easeOutBack(t / 0.35f) : 1;
            float a = t < 1.0f ? 1 : 1 - easeInCubic(clamp01((t - 1.0f) / 0.6f));
            int[] cs = {Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 238, 88), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
            float cy = H - 10, cx = Math.max(200, Math.min(W - 200, px));
            for (int i = 0; i < cs.length; i++) {
                paint.setColor((cs[i] & 0x00FFFFFF) | ((int) (230 * a) << 24));
                rect.set(X(cx - (190 - i * 16) * k), Y(cy - (70 - i * 10) * k), X(cx + (190 - i * 16) * k), Y(cy + (70 - i * 10) * k));
                c.drawOval(rect, paint);
            }
        }

        /** 星仔：圆角五角星身体，大眼睛，跳起来时轻轻转。 */
        private void drawStar(Canvas c, float x) {
            float sqv = Math.max(-0.45f, Math.min(0.45f, sq));
            float tilt = vx * 0.025f;
            if (spin < 0.7f) tilt += 360 * easeInOutCubic(spin / 0.7f);   // 踩到弹簧：翻一圈
            c.save();
            c.translate(X(x), WY(py - 40));
            c.rotate(tilt);
            c.scale(s * (1 + sqv * 0.25f), s * (1 - sqv * 0.25f));
            path.reset();
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? 44 : 22;
                float sx = (float) Math.cos(a) * r, sy = (float) Math.sin(a) * r + 4;
                if (i == 0) path.moveTo(sx, sy); else path.lineTo(sx, sy);
            }
            path.close();
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(12);
            paint.setColor(Color.rgb(255, 202, 40));
            c.drawPath(path, paint);
            paint.setStrokeWidth(0);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(120, 255, 255, 255));   // 高光
            rect.set(-22, -30, -10, -16);
            c.drawOval(rect, paint);
            float eye = blinkT < 0 ? 0.15f : 1;
            int f = facing;
            for (int i = -1; i <= 1; i += 2) {
                float ex = f * 4 + i * 11;
                paint.setColor(Color.WHITE);
                rect.set(ex - 7, -2 - 9 * eye, ex + 7, -2 + 9 * eye);
                c.drawOval(rect, paint);
                if (eye > 0.5f) {
                    paint.setColor(Color.rgb(62, 39, 35));
                    c.drawCircle(ex + f * 2, vy < 0 ? -4 : 0, 4.5f, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex + f * 3, -5, 1.6f, paint);
                }
            }
            paint.setColor(Color.argb(160, 255, 112, 67));
            c.drawCircle(f * 4 - 19, 10, 5, paint);
            c.drawCircle(f * 4 + 19, 10, 5, paint);
            paint.setColor(Color.rgb(62, 39, 35));
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f);
            rect.set(f * 4 - 6, 6, f * 4 + 6, 16);
            c.drawArc(rect, 10, 160, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        // ------------------------------------------------------------ HUD 和卡片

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

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f, gapw = size * 0.6f;
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best, d = "⭐ " + treats, e = "高度 " + heightM + " 米";
            float wa = Math.max(pw("得分 88888", size), pw(a, size));
            float wb = Math.max(pw("最高 88888", size), pw(b, size));
            float wd = Math.max(pw("⭐ 888", size), pw(d, size));
            float we = Math.max(pw("高度 88888 米", size), pw(e, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + gapw + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(clamp01(1 - recordT / 0.4f) * Math.PI), wb);
            pill(c, left + wa + wb + gapw * 2 + wd / 2, cy, d, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(treatPulse * Math.PI), wd);
            pill(c, right - we / 2, cy, e, size, Color.rgb(178, 255, 89), 1, we);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, cy + size * 2.1f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
                String cs = cushion ? "🌈 气垫 ×1" : "🌈 气垫 ×0";
                float wc = pw("🌈 气垫 ×8", size);
                pill(c, left + wbb + gapw + wc / 2, cy + size * 2.1f, cs, size, cushion ? Color.WHITE : Color.argb(120, 255, 255, 255), 1, wc);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.52f, ch = h * 0.56f, cx = w / 2f, cy = h * 0.45f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 49, 27, 146));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, hint;
            int tc = Color.rgb(255, 213, 79);
            if (state == TITLE) {
                title = "跳跳云"; sub = "踩着云朵一直往上跳";
                l1 = baby ? "◀ ▶ 左右移动 · 掉下去有彩虹气垫接住一次" : "◀ ▶ 左右移动 · 薄云踩一下就散 · 弹簧云跳得高";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "高度 " + heightM + " 米";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "差一点点！"; tc = Color.WHITE; sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "跳到 " + heightM + " 米高 · 收集了 " + treats + " 个宝贝"; hint = "真棒，按 OK 再跳一次吧！";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.21f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER ? 0.06f : 0.042f));
            c.drawText(sub, cx, y + ch * 0.38f, text);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.53f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.66f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.86f, text);
            c.restore();
        }
    }
}
