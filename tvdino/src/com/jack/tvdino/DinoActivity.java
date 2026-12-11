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
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Tune.key(event)) return true;   // 调参面板：菜单键开关，打开时按键都给它
        return super.dispatchKeyEvent(event);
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
        if (Tune.isOpen()) return true;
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
        static final class Cloud { float x, y, k, speed; }

        private final ArrayList<Ob> obs = new ArrayList<>();
        private final ArrayList<Fruit> fruits = new ArrayList<>();
        private final ArrayList<Fly> flies = new ArrayList<>();
        private final ArrayList<Puff> puffs = new ArrayList<>();
        private final ArrayList<Cloud> clouds = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;
        private final Ui ui = new Ui();
        private final Critter dino = makeDino(), mascot = makeDino();
        // 插画风格：SVG 画的分层小恐龙（没有素材、或选了简笔卡通时用上面代码画的那只）
        private final Art art;
        private final Rig rig = new Rig(), mascotRig = new Rig();

        // 宝宝模式：这几个数在构造时按模式定好，普通模式和原来完全一样
        private final boolean baby = KidCare.baby();
        private final float startSpeed = baby ? 340 : START_SPEED, maxSpeed = baby ? 600 : MAX_SPEED;
        private int maxLives = tunedLives();   // 先把所有参数登记一遍，面板一打开就列全
        private int tunedLives() { tuneAll(); return Math.max(1, (baby ? 5 : 3) + tuneLives()); }
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, lives = maxLives, eaten, best, speedTier;
        private boolean newRecord, hidden, frameScheduled;
        private long lastFrame;
        // 小恐龙
        private float dy = GROUND, vy, flipT = 9, invuln, fallT;
        private boolean onGround = true;
        private int jumps;
        // 世界
        private float speed = startSpeed, dist, runTime, nextOb, bonus;
        // 动画计时
        private float shake, flash, cardT, bannerT = 9, scorePulse, heartPulse, shownScore, btnFocus;
        private float skyKey = -1;
        private Shader sky;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("dino", Context.MODE_PRIVATE);
            art = new Art(context);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            emoji.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 6; i++) {
                Cloud cl = new Cloud();
                cl.x = random.nextFloat() * W; cl.y = 90 + random.nextFloat() * 260;
                cl.k = 0.6f + random.nextFloat() * 0.7f; cl.speed = 0.08f + random.nextFloat() * 0.1f;
                clouds.add(cl);
            }
            setFocusable(true);
        }

        /** 小恐龙：用角色库的 Critter，绿身子、浅肚皮、一对小角、粗尾巴。 */
        private static Critter makeDino() {
            Critter k = Critter.dog();
            k.body = 0xFF66BB6A; k.belly = 0xFFDCEDC8; k.inner = 0xFF43A047; k.accent = 0xFFFFB74D;
            k.ears = Critter.EAR_HORNS; k.tail = Critter.TAIL_DOG; k.snout = true;
            k.rebuild();
            return k;
        }

        // ---- 调参面板（家长菜单键打开）：都是在原数值上乘倍数，宝宝模式的放宽照样生效 ----
        private static float tuneSpeed() { return Tune.f("speed", "跑步速度", 1f, 0.5f, 1.6f, 0.1f); }
        private static float tuneAccel() { return Tune.f("accel", "越跑越快", 1f, 0f, 2f, 0.1f); }
        private static float tuneGap() { return Tune.f("gap", "障碍间隔", 1f, 0.7f, 2f, 0.1f); }
        private static float tuneJump() { return Tune.f("jump", "跳跃高度", 1f, 0.8f, 1.3f, 0.05f); }
        private static int tuneLives() { return Tune.i("lives", "命数加减", 0, -2, 5); }
        private static void tuneAll() { tuneSpeed(); tuneAccel(); tuneGap(); tuneJump(); tuneLives(); }

        private int score() { return (int) (dist / 40) + (int) bonus; }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            obs.clear(); fruits.clear(); flies.clear(); ui.fx.clear();
            tuneAll();
            maxLives = tunedLives();
            lives = maxLives; eaten = 0; bonus = 0; dist = 0; runTime = 0; speed = startSpeed * tuneSpeed(); speedTier = 0;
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
            cardT = -0.7f;   // 先看小恐龙摔倒，再弹出结算（秒）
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
                vy = -JUMP_V * (float) Math.sqrt(tuneJump()); onGround = false; jumps = 1;
                dino.jump(1);                      // 起跳：身体拉长
                rig.jump(1);
                dust(DINO_X, GROUND, 6);
                sound(Sfx.JUMP);
            } else if (jumps < 2) {
                vy = -DJUMP_V * (float) Math.sqrt(tuneJump()); jumps = 2; flipT = 0;   // 二段跳：空中翻个跟头
                dino.jump(0.8f);
                rig.jump(0.8f);
                sound(Sfx.DJUMP);
            }
        }

        private void land(float impact) {
            onGround = true; jumps = 0; flipT = 9;
            dino.land(Math.min(1.4f, 0.5f + impact / 1800f));   // 落地：压扁再弹回
            rig.land(Math.min(1.4f, 0.5f + impact / 1800f));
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
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时游戏暂停
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();   // 开始画面也在动，一直刷新；切到后台时停
        }

        private void update(float dt) {
            ui.fx.update(dt);
            for (Iterator<Puff> it = puffs.iterator(); it.hasNext(); ) {
                Puff p = it.next(); p.life -= dt; p.x += p.vx * dt; p.y += p.vy * dt; p.vy -= 60 * dt; if (p.life <= 0) it.remove();
            }
            for (Iterator<Fly> it = flies.iterator(); it.hasNext(); ) {
                Fly f = it.next(); f.t += dt / 0.55f;
                if (f.t >= 1) { it.remove(); scorePulse = 1; }
            }
            shake = Math.max(0, shake - dt);
            flash = Math.max(0, flash - dt * 2.5f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 2.5f);
            cardT = Math.min(10, cardT + dt);
            btnFocus = Ui.approach(btnFocus, 1, 10, dt);
            bannerT += dt; flipT += dt;
            // 小恐龙的动作
            if (state == PLAY) {
                if (invuln > (baby ? 2.6f : 1.6f) - 0.35f) dino.pose = Toon.HURT;
                else dino.pose = onGround ? Toon.RUN : (vy < 0 ? Toon.JUMP : Toon.FALL);
                dino.walkSpeed = speed / 520f;
            } else if (state == TITLE) { dino.pose = Toon.WALK; dino.walkSpeed = 1; }
            else if (state == OVER) dino.pose = Toon.HURT;
            else dino.pose = Toon.IDLE;
            dino.lookFront = state == TITLE;   // 开始画面里原地踏步：保持正面（藏在卡片后面）
            dino.update(dt);
            rig.update(dt, state == TITLE ? Toon.RUN : dino.pose, state == TITLE ? 0.4f : dino.walkSpeed);
            mascot.pose = state == TITLE ? Toon.HAPPY : state == PAUSE ? Toon.SIT : newRecord ? Toon.HAPPY : Toon.SAD;
            mascot.update(dt);
            mascotRig.update(dt, mascot.pose, 0);
            shownScore += (score() - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score() - shownScore) < 0.5f) shownScore = score();
            for (Cloud cl : clouds) {
                cl.x -= (state == PLAY ? speed : 150) * cl.speed * dt;
                if (cl.x < -250) { cl.x = W + 200; cl.y = 90 + random.nextFloat() * 260; }
            }

            if (state == TITLE) {   // 开始画面：慢慢跑
                dist += 150 * dt;
                return;
            }
            if (state == OVER) { fallT += dt; return; }
            if (state != PLAY) return;

            runTime += dt;
            float base = Math.min(maxSpeed, startSpeed + runTime * (baby ? 4 : 9) * tuneAccel());   // 宝宝模式加速更慢
            speed = base * tuneSpeed();
            int tier = (int) ((base - startSpeed) / 120);
            if (tier > speedTier) { speedTier = tier; bannerT = 0; sound(Sfx.SPEED); }
            if (music != null && musicOn) music.setSpeed(1 + (base - startSpeed) / 2400f);
            float move = speed * dt;
            dist += move;

            if (!onGround) {
                vy += GRAVITY * dt;
                dy += vy * dt;
                if (dy >= GROUND) { float impact = vy; dy = GROUND; vy = 0; land(impact); }
            } else {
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
            boolean hard = speed / tuneSpeed() > 680 && !baby;   // 宝宝模式没有大仙人掌和双仙人掌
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
            gap *= tuneGap();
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
            dino.hurt();
            rig.hurt();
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

        private void pop(float x, float y, String s, int color) { ui.fx.text(x, y, s, color, 48); }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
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
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);   // HUD / 卡片不跟着抖
            ox += shx;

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
                Emo.text(c, f.face, X(f.x), Y(fy) + 24 * s * k, emoji);
            }
            for (Puff p : puffs) {
                float t = 1 - p.life / p.max;
                paint.setColor(Color.argb((int) (150 * (1 - t)), 239, 235, 233));
                c.drawCircle(X(p.x), Y(p.y), p.r * s * (0.6f + 0.8f * easeOutCubic(t)), paint);
            }
            drawDino(c);
            ui.fx.draw(c);
            for (Fly f : flies) {   // 吃到的水果沿弧线飞进分数
                float e = easeInOutCubic(Math.min(1, f.t));
                float tx = FRUIT_PILL_X + 32, ty = 58;   // 飞进 🍓 胶囊的图标
                float x = f.x + (tx - f.x) * e, y = f.y + (ty - f.y) * e - (float) Math.sin(e * Math.PI) * 120;
                float k = 1 - 0.55f * e;
                emoji.setTextSize(64 * s * k);
                Emo.text(c, f.face, X(x), Y(y) + 22 * s * k, emoji);
            }
            if (flash > 0) {
                paint.setColor(Color.argb((int) (100 * flash), 229, 57, 53));
                c.drawRect(0, 0, w, h, paint);
            }
            if (bannerT < 1.6f && state == PLAY) {   // 加速横幅
                float k = easeOutBack(Math.min(1, bannerT / 0.35f));
                int a = (int) (255 * (bannerT < 1.2f ? 1 : 1 - (bannerT - 1.2f) / 0.4f));
                c.save();
                c.scale(k, k, ui.X(800), ui.Y(288));
                ui.label(c, "跑得更快啦！", 800, 310, 80, (a << 24) | 0xFFB300, Color.argb(a, 255, 255, 255), Paint.Align.CENTER);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
            Tune.draw(c, w, h);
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

        // ---- 障碍物：统一画风（深色描边 + 上亮下暗 + 小高光）----

        private final Paint olPaint = makeOutline();

        private static Paint makeOutline() {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Toon.OUTLINE);
            p.setStyle(Paint.Style.FILL_AND_STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            return p;
        }

        private void drawOb(Canvas c, Ob o) {
            float l = o.x, b = GROUND + 4;
            if (o.kind == ROCK) {
                rect.set(X(l), Y(b - o.h), X(l + o.w), Y(b + 10));
                olPaint.setStrokeWidth(7 * s);
                c.drawRoundRect(rect, 30 * s, 30 * s, olPaint);
                paint.setColor(Color.rgb(120, 144, 156));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                c.save();
                c.clipRect(rect);
                paint.setColor(Color.rgb(84, 110, 122));   // 下半边暗一点
                rect.set(X(l), Y(b - o.h * 0.42f), X(l + o.w), Y(b + 10));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                c.restore();
                paint.setColor(Color.rgb(176, 190, 197));
                rect.set(X(l + 14), Y(b - o.h + 8), X(l + o.w * 0.55f), Y(b - o.h + 24));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                paint.setColor(Color.argb(200, 255, 255, 255));
                c.drawCircle(X(l + o.w * 0.66f), Y(b - o.h + 16), 5 * s, paint);
                return;
            }
            if (o.kind == TWIN) {
                cactus(c, l, b, 52, 92, false);
                cactus(c, l + 66, b, 56, 72, true);
                return;
            }
            cactus(c, l, b, o.w, o.h, o.kind == BIG);
        }

        private void cactusShape(Canvas c, float l, float b, float w, float h, Paint p) {
            float trunk = w * 0.42f, cx = l + w / 2, arm = trunk * 0.62f;
            rect.set(X(cx - trunk / 2), Y(b - h), X(cx + trunk / 2), Y(b));
            c.drawRoundRect(rect, trunk / 2 * s, trunk / 2 * s, p);
            rect.set(X(l), Y(b - h * 0.62f), X(l + arm), Y(b - h * 0.3f));
            c.drawRoundRect(rect, arm / 2 * s, arm / 2 * s, p);
            rect.set(X(l + arm / 2), Y(b - h * 0.38f), X(cx), Y(b - h * 0.3f));
            c.drawRect(rect, p);
            rect.set(X(l + w - arm), Y(b - h * 0.78f), X(l + w), Y(b - h * 0.45f));
            c.drawRoundRect(rect, arm / 2 * s, arm / 2 * s, p);
            rect.set(X(cx), Y(b - h * 0.53f), X(l + w - arm / 2), Y(b - h * 0.45f));
            c.drawRect(rect, p);
        }

        private void cactus(Canvas c, float l, float b, float w, float h, boolean flower) {
            float trunk = w * 0.42f, cx = l + w / 2;
            olPaint.setStrokeWidth(7 * s);
            cactusShape(c, l, b, w, h, olPaint);
            paint.setColor(Color.rgb(67, 160, 71));
            cactusShape(c, l, b, w, h, paint);
            paint.setColor(Color.rgb(46, 125, 50));   // 右半边暗面
            rect.set(X(cx + trunk * 0.08f), Y(b - h + trunk * 0.4f), X(cx + trunk / 2), Y(b));
            c.drawRoundRect(rect, trunk / 3 * s, trunk / 3 * s, paint);
            paint.setColor(Color.rgb(129, 199, 132));   // 高光
            rect.set(X(cx - trunk * 0.3f), Y(b - h + 12), X(cx - trunk * 0.08f), Y(b - 14));
            c.drawRoundRect(rect, 4 * s, 4 * s, paint);
            paint.setColor(Color.argb(210, 255, 255, 255));
            c.drawCircle(X(cx - trunk * 0.18f), Y(b - h + 10), 3.5f * s, paint);
            if (flower) {
                for (int pass = 0; pass < 2; pass++) {
                    paint.setColor(pass == 0 ? Toon.OUTLINE : Color.rgb(244, 143, 177));
                    float rr = pass == 0 ? 10 : 7;
                    for (int i = 0; i < 5; i++) {
                        double a = i * Math.PI * 2 / 5;
                        c.drawCircle(X(cx + (float) Math.cos(a) * 8), Y(b - h - 2 + (float) Math.sin(a) * 8), rr * s, paint);
                    }
                }
                paint.setColor(Color.rgb(255, 235, 59));
                c.drawCircle(X(cx), Y(b - h - 2), 5 * s, paint);
            }
        }

        private void drawDino(Canvas c) {
            if (state == PLAY && invuln > 0 && ((int) (invuln * 10)) % 2 == 0) return;   // 受伤后闪烁
            float rot = 0;
            if (flipT < 0.45f) rot = -360 * easeOutCubic(flipT / 0.45f);
            if (state == OVER) rot = -85 * Ui.outBounce(Math.min(1, fallT / 0.7f));

            // 影子（离地越高越小越淡）
            float hgt = Math.max(0, GROUND - dy);
            float sk = Math.max(0.35f, 1 - hgt / 500);
            paint.setColor(Color.argb((int) (70 * sk), 0, 0, 0));
            rect.set(X(DINO_X - 46 * sk), Y(GROUND - 6), X(DINO_X + 50 * sk), Y(GROUND + 8));
            c.drawOval(rect, paint);

            c.save();
            if (rot != 0) c.rotate(rot, X(DINO_X), Y(dy - (state == OVER ? 0 : 60)));
            if (!rig.draw(c, art, X(DINO_X), Y(dy), DINO_SIZE * s, 255, false)) {
                dino.shadow = false;
                dino.draw(c, X(DINO_X), Y(dy), DINO_SIZE * s);
            }
            c.restore();
        }

        // ---- HUD ----

        private static final float DINO_SIZE = 180, FRUIT_PILL_X = 660;

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            ui.pill(c, 30, 26, 300, "⭐", "得分 " + Math.round(shownScore), 0xFFFF9F43, scorePulse);
            ui.pill(c, 345, 26, 300, "🏆", "最高 " + best, 0xFF7E8CE0, 0);
            ui.pill(c, FRUIT_PILL_X, 26, 200, "🍓", String.valueOf(eaten), 0xFFFF5C8A, 0);
            // 命：固定宽度，丢掉的心变淡
            float hw = 44 + maxLives * 44, hx = 1570 - hw;
            float k = 1 + 0.08f * (float) Math.sin(Math.PI * Ui.clamp(heartPulse));
            c.save();
            c.scale(k, k, ui.X(hx + hw / 2), ui.Y(58));
            ui.pill(c, hx, 26, hw, null, "", 0xFFEF5350, 0);
            ui.text.setTextAlign(Paint.Align.CENTER);
            ui.text.setTextSize(34 * s);
            for (int i = 0; i < maxLives; i++) {
                ui.text.setColor(i < lives ? Color.WHITE : Color.argb(70, 255, 255, 255));
                Emo.text(c, "❤", ui.X(hx + 44 + i * 44), ui.Y(70), ui.text);
            }
            c.restore();
            if (baby) ui.pill(c, 30, 104, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        // ---- 卡片 ----

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            int accent = state == PAUSE ? 0xFFFFB300 : 0xFF66BB6A;
            ui.beginCard(c, t, 960, 560, accent);
            String title, sub, l1;
            int tc = 0xFF43A047;
            if (state == TITLE) {
                title = "小恐龙快跑"; sub = "跳过仙人掌和石头，吃水果加分";
                l1 = "OK 跳 · 空中再按 OK 二段跳 · ▼ 快速落地";
            } else if (state == PAUSE) {
                title = "暂停"; tc = 0xFFFF8F00; sub = "得分 " + score();
                l1 = "◀ 重新开始";
            } else {
                title = "差一点点！"; tc = 0xFFFF7043;
                sub = score() + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "跑了 " + (int) (dist / 100) + " 米 · 吃到 " + eaten + " 个水果";
            }
            ui.title(c, title, 800, 278, 78, tc);
            ui.center(c, sub, 800, 352, 40, Ui.INK);
            ui.center(c, l1, 800, 418, 30, 0xFF7A6870);
            String btn = state == TITLE ? "OK 开始" : state == PAUSE ? "OK 继续" : "OK 再跑一次";
            ui.button(c, 800, 520, 360, 86, btn, 0xFF4CAF50, btnFocus * (0.85f + 0.15f * (float) Math.sin(t * 4)));
            ui.hints(c, 650, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), state == TITLE ? "返回 退出" : state == PAUSE ? "再按 返回 退出" : "返回 回首页");
            if (!mascotRig.draw(c, art, ui.X(415), ui.Y(612), 150 * s, 255, true)) mascot.draw(c, ui.X(395), ui.Y(612), 150 * s);
            ui.endCard(c);
        }
    }
}
