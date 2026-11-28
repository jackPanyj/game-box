package com.jack.tvflap;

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
 * 扑扑小鸟：按 OK（或 ▲）扑一下翅膀往上飞，松开就慢慢往下掉。从两棵大树之间的空当钻过去，每钻过一个得 1 分，
 * 分数够了拿铜牌、银牌、金牌、彩虹牌。
 * 宝宝模式（KidCare.baby()）：空当更大、飞得更慢、3 条命，撞到以后有一会儿不会再受伤，最高分单独记。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 */
public class FlapActivity extends Activity {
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
        private static final float W = 1600, H = 900, GROUND = 790, PLAY_X = 430, BR = 30, TW = 130;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final String[] MEDALS = {"铜牌", "银牌", "金牌", "彩虹牌"};
        private static final int[] MEDAL_COL = {Color.rgb(205, 127, 50), Color.rgb(207, 216, 220), Color.rgb(255, 202, 40), Color.rgb(186, 104, 200)};

        static final class Tree { float x, gapY, gap; boolean scored; int seed; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean feather; float rot; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Tree> trees = new ArrayList<>(), treePool = new ArrayList<>();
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
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, ready;
        private long lastFrame;

        // 宝宝模式：空当大、慢、3 条命，撞了有无敌时间，最高分单独记
        private final boolean baby = KidCare.baby();
        private final float grav = baby ? 1450 : 2050, flapV = baby ? 560 : 660, maxFall = baby ? 700 : 900;
        private final float speed0 = baby ? 210 : 290, speedMax = baby ? 250 : 380;
        private final float gap0 = baby ? 380 : 290, gapMin = baby ? 330 : 225, spacing = baby ? 560 : 470;
        private final int maxLives = baby ? 3 : 1;
        private final int[] tiers = baby ? new int[]{5, 15, 30, 60} : new int[]{10, 25, 50, 100};
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, score, best, lives = maxLives, medal = -1;
        private float time, dist, speed = speed0, cardT, shake, flash, scorePulse, heartPulse, shownScore, medalT = 9, fallT;
        private float bx = 230, by = 420, vy, rot, wingT = 9, sq, sqV, invuln, blinkT = 2, nextGapY = 420;
        private Shader sky;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("flap", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
        }

        private int medalFor(int sc) { int m = -1; for (int i = 0; i < tiers.length; i++) if (sc >= tiers[i]) m = i; return m; }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            treePool.addAll(trees); trees.clear(); bits.clear(); pops.clear();
            score = 0; shownScore = 0; lives = maxLives; medal = -1; newRecord = false;
            by = 420; vy = 0; rot = 0; invuln = 0; speed = speed0; fallT = 0; nextGapY = 430;
            ready = true;   // 先悬停，等第一次扑翅膀再开始
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void gameOver() {
            state = OVER; cardT = -0.9f; fallT = 0;
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP) { if (repeat == 0) flap(); return true; }   // 按住不连发，一下一下扑
                return k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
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

        private void flap() {
            if (ready) { ready = false; spawnTree(W + 200); }
            vy = -flapV;
            wingT = 0;
            sqV -= 2.0f;   // 扑一下：身体拉长一点
            for (int i = 0; i < 2; i++) puff(bx - 26, by + 10);
            sound(Sfx.FLAP);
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
            time += dt;
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vx * dt * 0.8f;
                b.vy += (b.feather ? 260 : 900) * dt; b.vx *= (1 - Math.min(1, dt * 1.5f));
                if (b.life <= 0) bitPool.add(bits.remove(i));
            }
            shake = Math.max(0, shake - dt);
            flash = Math.max(0, flash - dt * 3);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 2.5f);
            cardT = Math.min(1, cardT + dt / 0.4f);
            medalT += dt; wingT += dt;
            blinkT -= dt; if (blinkT < -0.15f) blinkT = 2 + random.nextFloat() * 3;
            float acc = -220 * sq - 14 * sqV;
            sqV += acc * dt; sq += sqV * dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;

            // 开始画面小鸟在左边（不被卡片挡住），开局时缓动滑到飞行位置
            float bxTarget = state == TITLE ? 200 : PLAY_X;
            bx += (bxTarget - bx) * Math.min(1, dt * 5);
            if (state == TITLE || (state == PLAY && ready)) {   // 悬停：上下轻轻浮，翅膀慢慢扇
                dist += (state == TITLE ? 120 : speed0 * 0.6f) * dt;
                float target = 420 + (float) Math.sin(time * 3) * 16;
                by += (target - by) * Math.min(1, dt * 6);
                rot += (0 - rot) * Math.min(1, dt * 6);
                if (wingT > 0.35f) wingT = 0;
                return;
            }
            if (state == PAUSE) return;
            if (state == OVER) {   // 摔下去：落到地上弹一下
                fallT += dt;
                if (by < GROUND - BR) {
                    vy = Math.min(maxFall * 1.4f, vy + grav * dt);
                    by += vy * dt;
                    rot += (90 - rot) * Math.min(1, dt * 6);
                    if (by >= GROUND - BR) { by = GROUND - BR; vy = 0; sqV += 2.5f; sound(Sfx.BUMP); }
                }
                return;
            }

            // ---- 飞行中
            invuln = Math.max(0, invuln - dt);
            speed = Math.min(speedMax, speed0 + score * (baby ? 1.5f : 3f));
            float move = speed * dt;
            dist += move;
            vy = Math.min(maxFall, vy + grav * dt);
            by += vy * dt;
            // 旋转缓动：往上飞抬头，往下掉慢慢低头
            float target = vy < 0 ? -22 : Math.min(70, -22 + vy * 0.11f);
            rot += (target - rot) * Math.min(1, dt * (vy < 0 ? 14 : 4));
            if (by < BR + 10) { by = BR + 10; vy = Math.max(vy, 0); }   // 碰到天顶不算输，只是飞不上去

            for (int i = trees.size() - 1; i >= 0; i--) {
                Tree t = trees.get(i);
                t.x -= move;
                if (t.x < -TW - 60) { treePool.add(trees.remove(i)); continue; }
                if (!t.scored && t.x + TW < bx - BR) {
                    t.scored = true; score++; scorePulse = 1;
                    pop(bx + 40, by - 70, "+1", Color.rgb(178, 255, 89), 52);
                    sound(Sfx.SCORE);
                    int m = medalFor(score);
                    if (m > medal) {
                        medal = m; medalT = 0;
                        pop(W / 2, 260, "拿到" + MEDALS[m] + "！", MEDAL_COL[m], 70);
                        sparkle(W / 2, 260, 24, MEDAL_COL[m]);
                        sound(Sfx.MEDAL);
                    }
                }
            }
            Tree last = trees.isEmpty() ? null : trees.get(trees.size() - 1);
            if (last != null && last.x < W + 200 - spacing) spawnTree(last.x + spacing);

            // 碰撞
            if (by + BR >= GROUND) {
                if (baby && lives > 1) {   // 宝宝模式：碰地弹起来
                    by = GROUND - BR; vy = -flapV * 1.2f;
                    hit();
                } else { by = GROUND - BR; crash(); }
                return;
            }
            if (invuln <= 0) {
                for (Tree t : trees) {
                    if (bx + BR < t.x || bx - BR > t.x + TW) continue;
                    float top = t.gapY - t.gap / 2, bot = t.gapY + t.gap / 2;
                    if (circleRect(bx, by, BR - 4, t.x, -100, t.x + TW, top) || circleRect(bx, by, BR - 4, t.x, bot, t.x + TW, GROUND)) {
                        if (baby && lives > 1) hit(); else crash();
                        return;
                    }
                }
            }
        }

        private static boolean circleRect(float cx, float cy, float r, float l, float t, float rr, float b) {
            float nx = Math.max(l, Math.min(cx, rr)), ny = Math.max(t, Math.min(cy, b));
            float dx = cx - nx, dy = cy - ny;
            return dx * dx + dy * dy < r * r;
        }

        private void hit() {   // 宝宝模式掉一条命，还能接着飞
            lives--; heartPulse = 1; invuln = 2.2f; shake = 0.3f; flash = 0.6f;
            feathers(8);
            sound(Sfx.HIT);
        }

        private void crash() {
            lives = 0; heartPulse = 1; shake = 0.45f; flash = 1;
            feathers(14);
            sound(Sfx.HIT);
            vy = -300;
            gameOver();
        }

        private void spawnTree(float x) {
            Tree t = treePool.isEmpty() ? new Tree() : treePool.remove(treePool.size() - 1);
            t.x = x; t.scored = false; t.seed = random.nextInt(1000);
            t.gap = Math.max(gapMin, gap0 - score * (baby ? 1.5f : 2.5f));
            // 新空当的高度离上一个不会差太远，前几个更平缓
            float maxStep = score < 5 ? 150 : 240;
            float lo = 150 + t.gap / 2, hi = GROUND - 90 - t.gap / 2;
            float y = nextGapY + (random.nextFloat() * 2 - 1) * maxStep;
            t.gapY = nextGapY = Math.max(lo, Math.min(hi, y));
            trees.add(t);
        }

        private Bit bit() {
            Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
            bits.add(b);
            return b;
        }

        private void puff(float x, float y) {
            if (bits.size() > 160) return;
            Bit b = bit();
            b.x = x; b.y = y; b.vx = -120 - random.nextFloat() * 80; b.vy = 40 + random.nextFloat() * 60;
            b.max = b.life = 0.35f; b.color = Color.WHITE; b.feather = false; b.size = 9;
        }

        private void feathers(int n) {
            for (int i = 0; i < n && bits.size() < 180; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 260;
                b.x = bx; b.y = by; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 120;
                b.max = b.life = 0.8f + random.nextFloat() * 0.5f; b.color = i % 2 == 0 ? Color.rgb(255, 213, 79) : Color.rgb(255, 167, 38);
                b.feather = true; b.size = 12; b.rot = random.nextFloat() * 360;
            }
        }

        private void sparkle(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 180; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 200 + random.nextFloat() * 300;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.color = color; b.feather = false; b.size = 8;
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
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

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 24 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 24 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            drawBackground(c, w, h);
            for (Tree t : trees) drawTree(c, t);
            drawGround(c, w, h);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                if (b.feather) {
                    c.save();
                    c.rotate(b.rot, X(b.x), Y(b.y));
                    rect.set(X(b.x - b.size), Y(b.y - b.size * 0.4f), X(b.x + b.size), Y(b.y + b.size * 0.4f));
                    c.drawOval(rect, paint);
                    c.restore();
                } else c.drawCircle(X(b.x), Y(b.y), b.size * s * (b.life / b.max * 0.6f + 0.4f), paint);
            }
            drawBird(c);
            if (state == PLAY && ready) drawReadyHint(c);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            if (flash > 0) { paint.setColor(Color.argb((int) (120 * flash), 255, 255, 255)); c.drawRect(0, 0, w, h, paint); }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawBackground(Canvas c, int w, int h) {
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, h, Color.rgb(255, 204, 188), Color.rgb(179, 229, 252), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 太阳（几乎不动）
            paint.setColor(Color.argb(60, 255, 255, 255));
            c.drawCircle(X(1200), Y(230), 120 * s, paint);
            paint.setColor(Color.rgb(255, 245, 157));
            c.drawCircle(X(1200), Y(230), 78 * s, paint);
            // 云：最慢的一层
            paint.setColor(Color.argb(220, 255, 255, 255));
            for (int i = 0; i < 6; i++) {
                float cx = wrap(i * 360 - dist * 0.08f, 2200) - 300, cy = 110 + (i * 97 % 220);
                float k = 0.7f + (i % 3) * 0.2f;
                c.drawCircle(X(cx), Y(cy), 30 * k * s, paint);
                c.drawCircle(X(cx + 38 * k), Y(cy - 16 * k), 40 * k * s, paint);
                c.drawCircle(X(cx + 80 * k), Y(cy), 28 * k * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 80 * k), Y(cy + 28 * k));
                c.drawRect(rect, paint);
            }
            // 远山
            ridge(c, 0.15f, 600, 170, 300, Color.rgb(179, 157, 219));
            // 近处的小树丛
            ridge(c, 0.4f, 700, 70, 120, Color.rgb(129, 199, 132));
            paint.setColor(Color.rgb(102, 187, 106));
            for (int i = 0; i < 12; i++) {
                float cx = wrap(i * 160 - dist * 0.4f, 1920) - 160;
                c.drawCircle(X(cx), Y(712 + (i % 3) * 10), (34 + (i * 7 % 18)) * s, paint);
            }
        }

        private static float wrap(float v, float m) { return ((v % m) + m) % m; }

        private void ridge(Canvas c, float par, float base, float amp, float wave, int color) {
            paint.setColor(color);
            path.reset();
            path.moveTo(X(0), Y(GROUND));
            float off = dist * par;
            for (float x = 0; x <= W + 20; x += 25) {
                float wx = x + off;
                float y = base - amp * (0.55f * (float) Math.abs(Math.sin(wx / wave)) + 0.45f * (float) Math.abs(Math.sin(wx / (wave * 0.61f) + 2.1f)));
                path.lineTo(X(x), Y(y));
            }
            path.lineTo(X(W + 20), Y(GROUND));
            path.close();
            c.drawPath(path, paint);
        }

        private void drawGround(Canvas c, int w, int h) {
            paint.setColor(Color.rgb(141, 110, 99));
            c.drawRect(0, Y(GROUND), w, h, paint);
            paint.setColor(Color.rgb(124, 179, 66));
            c.drawRect(0, Y(GROUND), w, Y(GROUND + 26), paint);
            paint.setColor(Color.rgb(156, 204, 101));   // 跟着速度滚动的草地条纹
            float off = wrap(dist, 80);
            for (float x = -off; x < W + 80; x += 80) {
                path.reset();
                path.moveTo(X(x), Y(GROUND + 26));
                path.lineTo(X(x + 30), Y(GROUND));
                path.lineTo(X(x + 60), Y(GROUND));
                path.lineTo(X(x + 30), Y(GROUND + 26));
                path.close();
                c.drawPath(path, paint);
            }
            paint.setColor(Color.rgb(121, 85, 72));
            for (float x = -wrap(dist, 140); x < W + 140; x += 140) c.drawCircle(X(x + 50), Y(GROUND + 70), 7 * s, paint);
        }

        /** 大树：下面一棵树干往上长，上面一根树干从树冠垂下来，空当两头各有一团树叶。 */
        private void drawTree(Canvas c, Tree t) {
            float top = t.gapY - t.gap / 2, bot = t.gapY + t.gap / 2;
            float l = t.x, r = t.x + TW;
            // 树干
            paint.setColor(Color.rgb(141, 103, 72));
            rect.set(X(l + 14), Y(-20), X(r - 14), Y(top - 20));
            c.drawRect(rect, paint);
            rect.set(X(l + 14), Y(bot + 20), X(r - 14), Y(GROUND + 2));
            c.drawRect(rect, paint);
            // 树皮纹
            paint.setColor(Color.rgb(109, 76, 65));
            for (int i = 0; i < 6; i++) {
                float yy = bot + 60 + i * 90 + (t.seed % 30);
                if (yy < GROUND - 20) { rect.set(X(l + 34), Y(yy), X(l + 46), Y(yy + 40)); c.drawRoundRect(rect, 6 * s, 6 * s, paint); }
                float yt = top - 70 - i * 90 - (t.seed % 25);
                if (yt > 0) { rect.set(X(r - 48), Y(yt - 40), X(r - 36), Y(yt)); c.drawRoundRect(rect, 6 * s, 6 * s, paint); }
            }
            // 树洞（下面那棵）
            if (GROUND - bot > 220) {
                paint.setColor(Color.rgb(78, 52, 46));
                rect.set(X(l + 46), Y(bot + 120), X(r - 46), Y(bot + 170));
                c.drawOval(rect, paint);
            }
            // 树叶团
            leaves(c, t.x + TW / 2, top - 14, true, t.seed);
            leaves(c, t.x + TW / 2, bot + 14, false, t.seed);
        }

        private void leaves(Canvas c, float cx, float cy, boolean hanging, int seed) {
            float sway = (float) Math.sin(time * 2 + seed) * 3;
            paint.setColor(Color.rgb(56, 142, 60));
            c.drawCircle(X(cx - 50 + sway), Y(cy), 36 * s, paint);
            c.drawCircle(X(cx + 50 + sway), Y(cy), 36 * s, paint);
            c.drawCircle(X(cx + sway), Y(cy + (hanging ? -10 : 10)), 46 * s, paint);
            paint.setColor(Color.rgb(102, 187, 106));
            c.drawCircle(X(cx - 30 + sway), Y(cy + (hanging ? 4 : -4)), 26 * s, paint);
            c.drawCircle(X(cx + 26 + sway), Y(cy + (hanging ? 8 : -8)), 22 * s, paint);
            if (seed % 3 == 0) {   // 有的树叶上挂着小红果
                paint.setColor(Color.rgb(239, 83, 80));
                c.drawCircle(X(cx + 10 + sway), Y(cy + (hanging ? 26 : -26)), 8 * s, paint);
            }
        }

        /** 扑扑：圆滚滚的黄色小鸟，橙色小嘴，头顶一撮呆毛。 */
        private void drawBird(Canvas c) {
            if (invuln > 0 && ((int) (invuln * 10)) % 2 == 0) return;   // 无敌时闪烁
            float sqv = Math.max(-0.4f, Math.min(0.4f, sq));
            c.save();
            c.translate(X(bx), Y(by));
            c.rotate(rot);
            c.scale(s * (1 + sqv * 0.22f), s * (1 - sqv * 0.22f));
            // 尾巴
            paint.setColor(Color.rgb(255, 160, 0));
            path.reset();
            path.moveTo(-26, -4); path.lineTo(-48, -16); path.lineTo(-44, 2); path.lineTo(-50, 14); path.lineTo(-24, 8); path.close();
            c.drawPath(path, paint);
            // 身体
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(0, 0, 34, paint);
            paint.setColor(Color.rgb(255, 236, 179));   // 肚子
            rect.set(-18, 2, 22, 30);
            c.drawOval(rect, paint);
            // 呆毛
            paint.setColor(Color.rgb(255, 179, 0));
            path.reset();
            path.moveTo(-4, -32); path.quadTo(-8, -50, 4, -50); path.quadTo(0, -40, 6, -33); path.close();
            c.drawPath(path, paint);
            // 眼睛
            float eye = blinkT < 0 || state == OVER ? 0.15f : 1;
            paint.setColor(Color.WHITE);
            rect.set(4, -20 - 10 * eye, 26, -20 + 10 * eye);
            c.drawOval(rect, paint);
            if (state == OVER) {   // 晕了：转圈圈眼
                paint.setColor(Color.rgb(55, 71, 79));
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3);
                c.drawCircle(15, -20, 6, paint);
                paint.setStyle(Paint.Style.FILL);
            } else if (eye > 0.5f) {
                paint.setColor(Color.rgb(55, 71, 79));
                c.drawCircle(18, -19, 5.5f, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(20, -21, 2, paint);
            }
            paint.setColor(Color.argb(150, 255, 138, 128));   // 腮红
            c.drawCircle(8, -2, 6, paint);
            // 嘴
            paint.setColor(Color.rgb(255, 112, 67));
            path.reset();
            path.moveTo(28, -10); path.lineTo(48, -4); path.lineTo(28, 4); path.close();
            c.drawPath(path, paint);
            // 翅膀：扑一下时快速向下扇，再慢慢收回
            float wa;
            if (wingT < 0.08f) wa = -40 + 90 * easeInCubic(wingT / 0.08f);
            else if (wingT < 0.35f) wa = 50 - 90 * easeOutCubic((wingT - 0.08f) / 0.27f);
            else wa = -40 + (float) Math.sin(time * 4) * 4;
            c.save();
            c.rotate(wa, -6, 0);
            paint.setColor(Color.rgb(255, 179, 0));
            rect.set(-30, -8, 6, 12);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(255, 202, 40));
            rect.set(-26, -6, 0, 6);
            c.drawOval(rect, paint);
            c.restore();
            c.restore();
        }

        private void drawReadyHint(Canvas c) {
            float k = 1 + 0.06f * (float) Math.sin(time * 6);
            float y = 560 + (float) Math.sin(time * 6) * 8;
            text.setTextSize(52 * s * k);
            text.setColor(Color.argb(90, 0, 0, 0));
            c.drawText("按 OK 扑扑翅膀", X(W / 2) + 3 * s, Y(y) + 3 * s, text);
            text.setColor(Color.WHITE);
            c.drawText("按 OK 扑扑翅膀", X(W / 2), Y(y), text);
            // 小箭头一跳一跳指向小鸟
            float ay = by - 110 - (float) Math.abs(Math.sin(time * 5)) * 18;
            paint.setColor(Color.WHITE);
            path.reset();
            path.moveTo(X(bx - 18), Y(ay)); path.lineTo(X(bx + 18), Y(ay)); path.lineTo(X(bx), Y(ay + 24)); path.close();
            c.drawPath(path, paint);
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

        private void heart(Canvas c, float cx, float cy, float r, boolean full) {
            paint.setColor(full ? Color.rgb(239, 83, 80) : Color.argb(110, 255, 255, 255));
            c.drawCircle(cx - r * 0.5f, cy - r * 0.2f, r * 0.55f, paint);
            c.drawCircle(cx + r * 0.5f, cy - r * 0.2f, r * 0.55f, paint);
            path.reset();
            path.moveTo(cx - r * 1.02f, cy); path.lineTo(cx, cy + r * 1.05f); path.lineTo(cx + r * 1.02f, cy); path.lineTo(cx, cy - r * 0.2f);
            path.close();
            c.drawPath(path, paint);
        }

        /** 奖牌：圆牌 + 两条绶带 + 中间一颗星。原点在牌子中心，r 是半径（屏幕像素）。 */
        private void drawMedal(Canvas c, float cx, float cy, float r, int m) {
            paint.setColor(Color.rgb(66, 165, 245));
            path.reset();
            path.moveTo(cx - r * 0.7f, cy - r * 2.1f); path.lineTo(cx - r * 0.1f, cy - r * 2.1f); path.lineTo(cx + r * 0.3f, cy - r * 0.6f); path.lineTo(cx - r * 0.3f, cy - r * 0.6f); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(239, 83, 80));
            path.reset();
            path.moveTo(cx + r * 0.7f, cy - r * 2.1f); path.lineTo(cx + r * 0.1f, cy - r * 2.1f); path.lineTo(cx - r * 0.3f, cy - r * 0.6f); path.lineTo(cx + r * 0.3f, cy - r * 0.6f); path.close();
            c.drawPath(path, paint);
            if (m == 3) {   // 彩虹牌：一圈圈彩色
                int[] cs = {Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 238, 88), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
                for (int i = 0; i < cs.length; i++) { paint.setColor(cs[i]); c.drawCircle(cx, cy, r * (1 - i * 0.12f), paint); }
            } else {
                paint.setColor(MEDAL_COL[m]);
                c.drawCircle(cx, cy, r, paint);
                paint.setColor(Color.argb(70, 0, 0, 0));
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(r * 0.1f);
                c.drawCircle(cx, cy, r * 0.82f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setTextSize(r * 1.1f);
            text.setColor(Color.WHITE);
            c.drawText("★", cx, cy + r * 0.38f, text);
        }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f, gapw = size * 0.6f;
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best;
            float wa = Math.max(pw("得分 888", size), pw(a, size)), wb = Math.max(pw("最高 888", size), pw(b, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + gapw + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            // 下一块奖牌：固定宽度胶囊
            if (medal < tiers.length - 1) {
                String ns = "下一块奖牌 " + Math.max(0, tiers[medal + 1] - score);
                float wn = Math.max(pw("下一块奖牌 888", size), pw(ns, size));
                pill(c, w / 2f, cy, ns, size, MEDAL_COL[medal + 1], 1, wn);
            }
            // 已拿到的奖牌：右上角弹出来
            if (medal >= 0) {
                float k = easeOutBack(clamp01(medalT / 0.5f));
                float mx = baby ? right - size * 6.6f : right - size * 1.1f;
                c.save();
                c.rotate((1 - k) * -90, mx, cy + size * 0.3f);
                drawMedal(c, mx, cy + size * 0.5f, size * 0.75f * Math.max(0.01f, k), medal);
                c.restore();
            }
            if (baby) {
                float hr = size * 0.42f, step = size * 1.15f, wh = maxLives * step + size * 0.9f, ph = size * 1.7f;
                float hcx = right - wh / 2, k = 1 + 0.08f * (float) Math.sin(heartPulse * Math.PI);
                c.save();
                c.scale(k, k, hcx, cy);
                paint.setColor(Color.argb(80, 0, 0, 0));
                rect.set(hcx - wh / 2, cy - ph / 2, hcx + wh / 2, cy + ph / 2);
                c.drawRoundRect(rect, ph / 2, ph / 2, paint);
                for (int i = 0; i < maxLives; i++) heart(c, right - wh + size * 0.45f + step * (i + 0.5f), cy - hr * 0.1f, hr, i < lives);
                c.restore();
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, cy + size * 2.1f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.5f, ch = h * 0.58f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 40, 53, 77));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, hint;
            int tc = Color.rgb(255, 213, 79);
            int m = medalFor(score);
            if (state == TITLE) {
                title = "扑扑小鸟"; sub = "从大树中间钻过去";
                l1 = "按 OK 扑一下翅膀 · 铜牌 " + tiers[0] + " · 银牌 " + tiers[1] + " · 金牌 " + tiers[2];
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "得分 " + score;
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = m >= 0 ? "飞得真棒！" : "差一点点！"; tc = Color.WHITE;
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = m >= 0 ? "拿到了" + MEDALS[m] + (m < tiers.length - 1 ? " · 再钻 " + (tiers[m + 1] - score) + " 个拿" + MEDALS[m + 1] : "")
                        : "再钻 " + (tiers[0] - score) + " 个就能拿铜牌";
                hint = "真棒，按 OK 再飞一次吧！";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.19f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER ? 0.06f : 0.042f));
            c.drawText(sub, cx, y + ch * 0.34f, text);
            if (state == OVER && m >= 0) {   // 奖牌转着弹进来
                float k = easeOutBack(clamp01((t - 0.3f) / 0.5f));
                float mx = cx + cw * 0.36f, my = y + ch * 0.3f;
                c.save();
                c.rotate((1 - k) * 180, mx, my);
                drawMedal(c, mx, my, h * 0.045f * Math.max(0.01f, k), m);
                c.restore();
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.5f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.66f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.86f, text);
            c.restore();
        }
    }
}
