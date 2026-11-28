package com.jack.tvdino;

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
import java.util.Iterator;
import java.util.Random;

/**
 * 小恐龙快跑：OK（或 ▲）跳，空中再按一次二段跳，▼ 快速落地。跳过仙人掌和石头，吃水果加分，3 条命。
 * 宝宝模式（KidCare.baby()）：跑得慢、只有小仙人掌和石头、间隔更宽、5 条命、受伤后无敌更久、水果更多，最高分单独记。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 */
public class DinoActivity extends Activity {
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
        private static final float W = 1600, H = 900, GROUND = 720, DINO_X = 300;
        private static final float GRAVITY = 3300, JUMP_V = 1280, DJUMP_V = 1080;
        private static final float START_SPEED = 480, MAX_SPEED = 1100;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int CACTUS = 0, BIG = 1, ROCK = 2, TWIN = 3;
        private static final String[] FRUITS = {"🍓", "🍎", "🍌", "🍇", "🍒", "🍑"};

        static final class Ob { float x, w, h; int kind; }
        static final class Fruit { float x, y, phase; boolean star; String face; }
        static final class Fly { float x, y, t; String face; }                 // 吃到的水果飞向左上角分数
        static final class Puff { float x, y, vx, vy, r, life, max; }          // 脚下的尘土
        static final class Pop { float x, y, age, life; String s; int color; }
        static final class Cloud { float x, y, k, speed; }

        private final ArrayList<Ob> obs = new ArrayList<>();
        private final ArrayList<Fruit> fruits = new ArrayList<>();
        private final ArrayList<Fly> flies = new ArrayList<>();
        private final ArrayList<Puff> puffs = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Cloud> clouds = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;

        // 宝宝模式：这几个数在构造时按模式定好，普通模式和原来完全一样
        private final boolean baby = KidCare.baby();
        private final float startSpeed = baby ? 340 : START_SPEED, maxSpeed = baby ? 600 : MAX_SPEED;
        private final int maxLives = baby ? 5 : 3;
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, lives = maxLives, eaten, best, speedTier;
        private boolean newRecord, hidden, frameScheduled;
        private long lastFrame;
        // 小恐龙
        private float dy = GROUND, vy, legT, flipT = 9, sq, sqV, invuln, fallT, blinkT = 3;
        private boolean onGround = true;
        private int jumps;
        // 世界
        private float speed = startSpeed, dist, runTime, nextOb, bonus;
        // 动画计时
        private float shake, flash, cardT, bannerT = 9, scorePulse, heartPulse, shownScore;
        private float skyKey = -1;
        private Shader sky;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("dino", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字：1 和 8 一样宽
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 6; i++) {
                Cloud cl = new Cloud();
                cl.x = random.nextFloat() * W; cl.y = 90 + random.nextFloat() * 260;
                cl.k = 0.6f + random.nextFloat() * 0.7f; cl.speed = 0.08f + random.nextFloat() * 0.1f;
                clouds.add(cl);
            }
            setFocusable(true);
        }

        private int score() { return (int) (dist / 40) + (int) bonus; }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            obs.clear(); fruits.clear(); flies.clear(); pops.clear();
            lives = maxLives; eaten = 0; bonus = 0; dist = 0; runTime = 0; speed = startSpeed; speedTier = 0;
            dy = GROUND; vy = 0; onGround = true; jumps = 0; invuln = 0; flipT = 9; fallT = 0;
            nextOb = 700; shownScore = 0; newRecord = false; bannerT = 9;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
            kick();
        }

        private void gameOver() {
            state = OVER;
            fallT = 0;
            cardT = -0.7f;   // 先看小恐龙摔倒，再弹出结算
            int sc = score();
            if (sc > best) { best = sc; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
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
            if (repeat > 0) return isOk(k) || (k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT);
            if (state == PLAY) {
                if (isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP) { jump(); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN) { if (!onGround) vy = Math.max(vy, 1700); return true; }
                return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            }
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

        private void jump() {
            if (onGround) {
                vy = -JUMP_V; onGround = false; jumps = 1;
                sqV -= 2.2f;                       // 起跳：身体拉长
                dust(DINO_X, GROUND, 6);
                sound(Sfx.JUMP);
            } else if (jumps < 2) {
                vy = -DJUMP_V; jumps = 2; flipT = 0;   // 二段跳：空中翻个跟头
                sqV -= 1.6f;
                sound(Sfx.DJUMP);
            }
        }

        private void land(float impact) {
            onGround = true; jumps = 0; flipT = 9;
            sqV += Math.min(3.2f, 1.2f + impact / 900f);   // 落地：压扁再弹回
            dust(DINO_X, GROUND, 8);
            if (impact > 700) sound(Sfx.LAND);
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
            kick();   // 开始画面也在动，一直刷新；切到后台时停
        }

        private void update(float dt) {
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Puff> it = puffs.iterator(); it.hasNext(); ) {
                Puff p = it.next(); p.life -= dt; p.x += p.vx * dt; p.y += p.vy * dt; p.vy -= 60 * dt; if (p.life <= 0) it.remove();
            }
            for (Iterator<Fly> it = flies.iterator(); it.hasNext(); ) {
                Fly f = it.next(); f.t += dt / 0.55f;
                if (f.t >= 1) { it.remove(); scorePulse = 1; }
            }
            // 弹簧：sq > 0 压扁，< 0 拉长
            float acc = -190 * sq - 15 * sqV;
            sqV += acc * dt; sq += sqV * dt;
            shake = Math.max(0, shake - dt);
            flash = Math.max(0, flash - dt * 2.5f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 2.5f);
            cardT = Math.min(1, cardT + dt / 0.4f);
            bannerT += dt; flipT += dt;
            blinkT -= dt; if (blinkT < -0.15f) blinkT = 2 + random.nextFloat() * 3;
            shownScore += (score() - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score() - shownScore) < 0.5f) shownScore = score();
            for (Cloud cl : clouds) {
                cl.x -= (state == PLAY ? speed : 150) * cl.speed * dt;
                if (cl.x < -250) { cl.x = W + 200; cl.y = 90 + random.nextFloat() * 260; }
            }

            if (state == TITLE) {   // 开始画面：慢慢跑
                dist += 150 * dt;
                legT += dt * 8;
                return;
            }
            if (state == OVER) { fallT += dt; return; }
            if (state != PLAY) return;

            runTime += dt;
            speed = Math.min(maxSpeed, startSpeed + runTime * (baby ? 4 : 9));   // 宝宝模式加速更慢
            int tier = (int) ((speed - startSpeed) / 120);
            if (tier > speedTier) { speedTier = tier; bannerT = 0; sound(Sfx.SPEED); }
            if (music != null && musicOn) music.setSpeed(1 + (speed - startSpeed) / 2400f);
            float move = speed * dt;
            dist += move;

            if (!onGround) {
                vy += GRAVITY * dt;
                dy += vy * dt;
                if (dy >= GROUND) { float impact = vy; dy = GROUND; vy = 0; land(impact); }
            } else {
                legT += dt * speed / 42f;
                if (random.nextFloat() < dt * 6) dust(DINO_X - 30, GROUND, 1);
            }

            for (Iterator<Ob> it = obs.iterator(); it.hasNext(); ) { Ob o = it.next(); o.x -= move; if (o.x + o.w < -100) it.remove(); }
            for (Iterator<Fruit> it = fruits.iterator(); it.hasNext(); ) { Fruit f = it.next(); f.x -= move; if (f.x < -100) it.remove(); }
            nextOb -= move;
            if (nextOb <= 0) spawn();

            if (invuln > 0) invuln -= dt;
            float l = DINO_X - 36, r = DINO_X + 44, t = dy - 108, b = dy - 6;
            if (invuln <= 0) {
                float pad = baby ? 18 : 10;   // 宝宝模式碰撞框再小一圈，擦边不算撞
                for (Ob o : obs) {
                    float ol = o.x + pad, or = o.x + o.w - pad, ot = GROUND - o.h + pad;
                    if (r > ol && l < or && b > ot) { hit(); break; }
                }
            }
            for (Iterator<Fruit> it = fruits.iterator(); it.hasNext(); ) {
                Fruit f = it.next();
                float fy = f.y + (float) Math.sin(runTime * 4 + f.phase) * 8;
                float ddx = f.x - DINO_X, ddy = fy - (dy - 60);
                if (ddx * ddx + ddy * ddy < 78 * 78) {
                    it.remove();
                    int pts = f.star ? 50 : 10;
                    bonus += pts; eaten++;
                    Fly fl = new Fly(); fl.x = f.x; fl.y = fy; fl.face = f.face; flies.add(fl);
                    pop(f.x, fy - 50, "+" + pts, f.star ? Color.rgb(255, 213, 79) : Color.rgb(178, 255, 89));
                    sound(f.star ? Sfx.STAR : Sfx.FRUIT);
                }
            }
        }

        private void spawn() {
            Ob o = new Ob();
            float r = random.nextFloat();
            boolean hard = speed > 680 && !baby;   // 宝宝模式没有大仙人掌和双仙人掌
            if (r < 0.34f) o.kind = CACTUS;
            else if (r < 0.58f) o.kind = ROCK;
            else if (r < 0.8f) o.kind = hard ? BIG : CACTUS;
            else o.kind = hard ? TWIN : ROCK;
            switch (o.kind) {
                case CACTUS: o.w = 56; o.h = 96; break;
                case BIG: o.w = 70; o.h = 130; break;
                case ROCK: o.w = 96; o.h = 56; break;
                default: o.w = 124; o.h = 92; break;
            }
            o.x = W + 60;
            obs.add(o);
            float gap = baby ? speed * (1.5f + random.nextFloat() * 0.9f) + 420   // 宝宝模式间隔宽得多
                    : speed * (0.9f + random.nextFloat() * 0.9f) + 260;
            nextOb = gap;
            // 水果：一半概率在障碍物上方摆一道弧线（跳过去顺便吃到），偶尔在半空放一颗星星（要二段跳）
            float cx = o.x + o.w / 2;
            float fr = random.nextFloat();
            if (baby) fr *= 0.85f;   // 宝宝模式几乎每段都有水果
            if (fr < 0.5f) {
                String face = FRUITS[random.nextInt(FRUITS.length)];
                for (int i = -1; i <= 1; i++) addFruit(cx + i * 95, GROUND - o.h - 80 - (i == 0 ? 45 : 0), face, false);
            } else if (fr < 0.75f && gap > 520) {
                String face = FRUITS[random.nextInt(FRUITS.length)];
                for (int i = 0; i < 3; i++) addFruit(cx + gap * 0.5f + (i - 1) * 80, GROUND - 60, face, false);
            } else if (fr < 0.87f) {
                addFruit(cx + gap * 0.45f, GROUND - 400, "⭐", true);
            }
        }

        private void addFruit(float x, float y, String face, boolean star) {
            Fruit f = new Fruit(); f.x = x; f.y = y; f.face = face; f.star = star; f.phase = random.nextFloat() * 6; fruits.add(f);
        }

        private void hit() {
            lives--;
            heartPulse = 1; invuln = baby ? 2.6f : 1.6f; shake = 0.4f; flash = 1;
            sqV += 3;
            pop(DINO_X, dy - 150, "-1 ❤", Color.rgb(255, 82, 82));
            sound(Sfx.HIT);
            if (lives <= 0) { gameOver(); return; }
            if (onGround) { vy = -650; onGround = false; jumps = 2; }   // 被撞得蹦一下
        }

        private void dust(float x, float y, int n) {
            for (int i = 0; i < n && puffs.size() < 80; i++) {
                Puff p = new Puff();
                p.x = x + (random.nextFloat() - 0.5f) * 50; p.y = y - 4;
                p.vx = -60 - random.nextFloat() * 160; p.vy = -20 - random.nextFloat() * 50;
                p.r = 8 + random.nextFloat() * 10; p.max = p.life = 0.35f + random.nextFloat() * 0.3f;
                puffs.add(p);
            }
        }

        private void pop(float x, float y, String s, int color) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.life = 0.9f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n = 7.5625f, d = 2.75f;
            if (t < 1 / d) return n * t * t;
            if (t < 2 / d) { t -= 1.5f / d; return n * t * t + 0.75f; }
            if (t < 2.5 / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
            t -= 2.625f / d; return n * t * t + 0.984375f;
        }
        private static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2;

            // 白天 ↔ 黄昏 ↔ 夜晚，慢慢过渡（约 80 秒一圈）
            float night = state == PLAY || state == PAUSE || state == OVER
                    ? (float) (0.5 - 0.5 * Math.cos(runTime / 80.0 * Math.PI * 2)) : 0;
            night = night * night * (3 - 2 * night);
            float key = Math.round(night * 60) / 60f;
            if (key != skyKey || sky == null) {
                skyKey = key;
                int top = mix(Color.rgb(100, 181, 246), Color.rgb(26, 35, 76), key);
                int bot = mix(Color.rgb(225, 245, 254), Color.rgb(94, 53, 117), key);
                sky = new LinearGradient(0, 0, 0, Y(GROUND), top, bot, Shader.TileMode.CLAMP);
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            // 星星 / 太阳 / 月亮
            if (night > 0.3f) {
                paint.setColor(Color.argb((int) (255 * (night - 0.3f) / 0.7f), 255, 255, 255));
                for (int i = 0; i < 40; i++) {
                    float sx = (i * 397 % 1600), sy = (i * 211 % 380) + 20;
                    float tw = 0.6f + 0.4f * (float) Math.sin(runTime * 2 + i);
                    c.drawCircle(X(sx), Y(sy), 2.4f * s * tw, paint);
                }
            }
            paint.setColor(mix(Color.rgb(255, 241, 118), Color.rgb(255, 255, 255), key));
            float sunY = 130 + 60 * (float) Math.sin(runTime * 0.05);
            c.drawCircle(X(1320), Y(sunY), 56 * s, paint);
            if (key > 0.5f) {   // 月牙
                paint.setColor(mix(Color.rgb(100, 181, 246), Color.rgb(26, 35, 76), key));
                c.drawCircle(X(1342), Y(sunY - 14), 48 * s, paint);
            }

            // 云
            paint.setColor(mix(Color.WHITE, Color.rgb(84, 96, 140), key));   // 不透明，叠在一起没有接缝
            for (Cloud cl : clouds) {
                float k = cl.k * s;
                c.drawCircle(X(cl.x), Y(cl.y), 38 * k, paint);
                c.drawCircle(X(cl.x) + 42 * k, Y(cl.y) - 14 * k, 48 * k, paint);
                c.drawCircle(X(cl.x) + 92 * k, Y(cl.y), 36 * k, paint);
                rect.set(X(cl.x), Y(cl.y) - 6 * k, X(cl.x) + 92 * k, Y(cl.y) + 36 * k);
                c.drawRect(rect, paint);
            }

            // 远山、近山（视差）
            hills(c, dist * 0.15f, 520, 110, 420, mix(Color.rgb(179, 157, 219), Color.rgb(57, 47, 102), key));
            hills(c, dist * 0.4f, 610, 80, 300, mix(Color.rgb(174, 213, 129), Color.rgb(46, 84, 72), key));

            // 地面
            paint.setColor(mix(Color.rgb(161, 136, 127), Color.rgb(78, 62, 58), key));
            c.drawRect(0, Y(GROUND), w, h, paint);
            paint.setColor(mix(Color.rgb(124, 179, 66), Color.rgb(51, 105, 30), key));
            c.drawRect(0, Y(GROUND - 6), w, Y(GROUND + 14), paint);
            paint.setColor(mix(Color.rgb(141, 110, 99), Color.rgb(62, 48, 44), key));
            float off = dist % 160;
            for (int i = -1; i < 12; i++) {
                float gx = i * 160 - off;
                rect.set(X(gx), Y(GROUND + 50), X(gx + 46), Y(GROUND + 60));
                c.drawRoundRect(rect, 5 * s, 5 * s, paint);
                rect.set(X(gx + 90), Y(GROUND + 110), X(gx + 112), Y(GROUND + 118));
                c.drawRoundRect(rect, 4 * s, 4 * s, paint);
            }

            for (Ob o : obs) drawOb(c, o);
            for (Fruit f : fruits) {
                float fy = f.y + (float) Math.sin(runTime * 4 + f.phase) * 8;
                float k = f.star ? 1 + 0.12f * (float) Math.sin(runTime * 8) : 1;
                emoji.setTextSize((f.star ? 74 : 64) * s * k);
                c.drawText(f.face, X(f.x), Y(fy) + 24 * s * k, emoji);
            }
            for (Puff p : puffs) {
                float t = 1 - p.life / p.max;
                paint.setColor(Color.argb((int) (150 * (1 - t)), 239, 235, 233));
                c.drawCircle(X(p.x), Y(p.y), p.r * s * (0.6f + 0.8f * easeOutCubic(t)), paint);
            }
            drawDino(c);
            text.setTextAlign(Paint.Align.CENTER);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(48 * s);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            for (Fly f : flies) {   // 吃到的水果沿弧线飞进分数
                float e = easeInOutCubic(Math.min(1, f.t));
                float tx = (w * 0.03f + h * 0.09f - ox) / s, ty = (h * 0.06f - oy) / s;
                float x = f.x + (tx - f.x) * e, y = f.y + (ty - f.y) * e - (float) Math.sin(e * Math.PI) * 120;
                float k = 1 - 0.55f * e;
                emoji.setTextSize(64 * s * k);
                c.drawText(f.face, X(x), Y(y) + 22 * s * k, emoji);
            }
            if (flash > 0) {
                paint.setColor(Color.argb((int) (100 * flash), 229, 57, 53));
                c.drawRect(0, 0, w, h, paint);
            }
            if (bannerT < 1.6f && state == PLAY) {   // 加速横幅
                float k = easeOutBack(Math.min(1, bannerT / 0.35f));
                int a = (int) (255 * (bannerT < 1.2f ? 1 : 1 - (bannerT - 1.2f) / 0.4f));
                text.setTextSize(h * 0.09f);
                text.setColor((a << 24) | 0xFFD54F);
                c.save();
                c.scale(k, k, w / 2f, h * 0.32f);
                c.drawText("跑得更快啦！", w / 2f, h * 0.32f, text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void hills(Canvas c, float offset, float base, float amp, float period, int color) {
            paint.setColor(color);
            path.reset();
            float off = offset % (period * 2);
            path.moveTo(X(-period * 2), Y(GROUND));
            for (float x = -period * 2; x <= W + period * 2; x += 20) {
                float wx = x - off;
                float y = base - amp * (0.5f + 0.5f * (float) Math.sin(x / period * Math.PI)) * (0.75f + 0.25f * (float) Math.sin(x / period * 0.37 * Math.PI));
                path.lineTo(X(wx), Y(y));
            }
            path.lineTo(X(W + period * 2), Y(GROUND));
            path.close();
            c.drawPath(path, paint);
        }

        private void drawOb(Canvas c, Ob o) {
            float l = o.x, b = GROUND + 4;
            if (o.kind == ROCK) {
                paint.setColor(Color.rgb(120, 144, 156));
                rect.set(X(l), Y(b - o.h), X(l + o.w), Y(b + 10));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                paint.setColor(Color.rgb(176, 190, 197));
                rect.set(X(l + 14), Y(b - o.h + 8), X(l + o.w * 0.55f), Y(b - o.h + 24));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                return;
            }
            if (o.kind == TWIN) {
                cactus(c, l, b, 52, 92, false);
                cactus(c, l + 66, b, 56, 72, true);
                return;
            }
            cactus(c, l, b, o.w, o.h, o.kind == BIG);
        }

        private void cactus(Canvas c, float l, float b, float w, float h, boolean flower) {
            float trunk = w * 0.42f, cx = l + w / 2;
            paint.setColor(Color.rgb(56, 142, 60));
            rect.set(X(cx - trunk / 2), Y(b - h), X(cx + trunk / 2), Y(b));
            c.drawRoundRect(rect, trunk / 2 * s, trunk / 2 * s, paint);
            float arm = trunk * 0.62f;
            rect.set(X(l), Y(b - h * 0.62f), X(l + arm), Y(b - h * 0.3f));
            c.drawRoundRect(rect, arm / 2 * s, arm / 2 * s, paint);
            rect.set(X(l), Y(b - h * 0.38f), X(cx), Y(b - h * 0.3f));
            c.drawRect(rect, paint);
            rect.set(X(l + w - arm), Y(b - h * 0.78f), X(l + w), Y(b - h * 0.45f));
            c.drawRoundRect(rect, arm / 2 * s, arm / 2 * s, paint);
            rect.set(X(cx), Y(b - h * 0.53f), X(l + w), Y(b - h * 0.45f));
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(102, 187, 106));   // 高光
            rect.set(X(cx - trunk * 0.25f), Y(b - h + 10), X(cx - trunk * 0.05f), Y(b - 12));
            c.drawRoundRect(rect, 4 * s, 4 * s, paint);
            if (flower) {
                paint.setColor(Color.rgb(244, 143, 177));
                for (int i = 0; i < 5; i++) {
                    double a = i * Math.PI * 2 / 5;
                    c.drawCircle(X(cx + (float) Math.cos(a) * 8), Y(b - h - 2 + (float) Math.sin(a) * 8), 7 * s, paint);
                }
                paint.setColor(Color.rgb(255, 235, 59));
                c.drawCircle(X(cx), Y(b - h - 2), 5 * s, paint);
            }
        }

        private void drawDino(Canvas c) {
            if (state == PLAY && invuln > 0 && ((int) (invuln * 10)) % 2 == 0) return;   // 受伤后闪烁
            float stretch = onGround ? 0 : Math.min(1, Math.abs(vy) / JUMP_V) * 0.08f;
            float sy = 1 - sq + stretch, sx = 1 + sq * 0.8f - stretch * 0.6f;
            float bob = onGround && state != OVER ? -Math.abs((float) Math.sin(legT)) * 5 : 0;
            float rot = 0;
            if (flipT < 0.45f) rot = -360 * easeOutCubic(flipT / 0.45f);
            if (state == OVER) rot = -85 * easeOutBounce(Math.min(1, fallT / 0.7f));

            // 影子（离地越高越小越淡）
            float hgt = Math.max(0, GROUND - dy);
            float sk = Math.max(0.35f, 1 - hgt / 500);
            paint.setColor(Color.argb((int) (70 * sk), 0, 0, 0));
            rect.set(X(DINO_X - 46 * sk), Y(GROUND - 6), X(DINO_X + 50 * sk), Y(GROUND + 8));
            c.drawOval(rect, paint);

            c.save();
            c.translate(X(DINO_X), Y(dy + bob));
            c.scale(s * sx, s * sy);
            if (rot != 0) c.rotate(rot, 0, state == OVER ? 0 : -60);

            int body = Color.rgb(102, 187, 106), dark = Color.rgb(67, 160, 71), belly = Color.rgb(197, 225, 165), spike = Color.rgb(255, 167, 38);
            boolean air = !onGround && state != OVER;
            float lift1 = air ? 10 : Math.max(0, (float) Math.sin(legT)) * 12;
            float lift2 = air ? 6 : Math.max(0, -(float) Math.sin(legT)) * 12;
            // 后腿
            paint.setColor(dark);
            rect.set(-24, -36 - lift2, -6, -lift2); c.drawRoundRect(rect, 7, 7, paint);
            // 尾巴
            path.reset(); path.moveTo(-30, -66); path.quadTo(-70, -60, -84, -34); path.quadTo(-58, -40, -30, -36); path.close();
            paint.setColor(body); c.drawPath(path, paint);
            // 背刺
            paint.setColor(spike);
            for (int i = 0; i < 4; i++) {
                float bx = -34 + i * 15;
                path.reset(); path.moveTo(bx, -82 - i * 2); path.lineTo(bx + 7, -98 - i * 3); path.lineTo(bx + 14, -84 - i * 2); path.close();
                c.drawPath(path, paint);
            }
            // 身体、肚子
            paint.setColor(body);
            rect.set(-42, -90, 34, -28); c.drawOval(rect, paint);
            paint.setColor(belly);
            rect.set(-16, -72, 28, -32); c.drawOval(rect, paint);
            // 前腿
            paint.setColor(body);
            rect.set(4, -36 - lift1, 22, -lift1); c.drawRoundRect(rect, 7, 7, paint);
            // 小手
            rect.set(18, -62, 36, -52); c.drawRoundRect(rect, 5, 5, paint);
            // 脖子 + 头
            rect.set(4, -112, 34, -70); c.drawRoundRect(rect, 12, 12, paint);
            rect.set(8, -134, 70, -94); c.drawRoundRect(rect, 20, 20, paint);
            paint.setColor(spike);
            path.reset(); path.moveTo(16, -132); path.lineTo(24, -146); path.lineTo(32, -133); path.close(); c.drawPath(path, paint);
            // 脸
            paint.setColor(Color.rgb(255, 171, 145));
            c.drawCircle(52, -104, 6, paint);
            if (state == OVER) {   // 晕了：X 眼睛
                paint.setColor(Color.rgb(33, 33, 33));
                paint.setStrokeWidth(4); paint.setStyle(Paint.Style.STROKE);
                c.drawLine(40, -124, 52, -112, paint); c.drawLine(52, -124, 40, -112, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                float eye = blinkT < 0 ? 0.15f : 1;
                paint.setColor(Color.WHITE);
                rect.set(37, -127 + 9 * (1 - eye), 55, -109 - 9 * (1 - eye)); c.drawOval(rect, paint);
                paint.setColor(Color.rgb(33, 33, 33));
                if (eye > 0.5f) c.drawCircle(49, -118, 5, paint);
                paint.setColor(Color.WHITE);
                if (eye > 0.5f) c.drawCircle(51, -120, 1.8f, paint);
            }
            paint.setColor(Color.rgb(46, 125, 50));
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3.5f); paint.setStrokeCap(Paint.Cap.ROUND);
            rect.set(52, -112, 66, -100);
            c.drawArc(rect, 20, 120, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        /** pwFixed > 0 时用固定宽度，数字变化时胶囊不跟着伸缩。 */
        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {   // 固定宽度的胶囊：文字靠左，位数变化时也不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            } else {
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(str, cx, cy + size * 0.36f, text);
            }
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f;
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best, f = "🍓 " + eaten;
            // 宽度按“最多 5 位数”固定（数字用等宽字形），分数滚动时后面的胶囊不会左右晃
            float wa = Math.max(pw("得分 88888", size), pw(a, size));
            float wb = Math.max(pw("最高 88888", size), pw(b, size));
            float wf = Math.max(pw("🍓 888", size), pw(f, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.18f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            pill(c, left + wa + wb + size * 1.2f + wf / 2, cy, f, size, Color.WHITE, 1, wf);
            StringBuilder hs = new StringBuilder();
            for (int i = 0; i < maxLives; i++) hs.append(i < lives ? "❤" : "🤍");
            String hstr = hs.toString();
            pill(c, right - pw(hstr, size) / 2, cy, hstr, size, Color.rgb(239, 83, 80), 1 + 0.22f * (float) Math.sin(heartPulse * Math.PI), 0);
            if (baby) {   // 宝宝模式标记：第二行靠左，固定宽度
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
            float cw = w * 0.5f, ch = h * 0.52f, cx = w / 2f, cy = h * 0.47f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 30, 42, 56));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, hint;
            int tc = Color.rgb(178, 255, 89);
            if (state == TITLE) {
                title = "小恐龙快跑"; sub = "跳过仙人掌和石头，吃水果加分";
                l1 = "OK 跳 · 空中再按 OK 二段跳 · ▼ 快速落地"; hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "得分 " + score();
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "差一点点！"; tc = Color.WHITE; sub = score() + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "跑了 " + (int) (dist / 100) + " 米 · 吃到 " + eaten + " 个水果"; hint = "真棒！按 OK 再跑一次";
            }
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.23f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER ? 0.06f : 0.04f));
            c.drawText(sub, cx, y + ch * 0.4f, text);
            text.setTextSize(h * 0.032f);
            text.setColor(Color.argb(215, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.54f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.66f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.86f, text);
            c.restore();
        }
    }
}
