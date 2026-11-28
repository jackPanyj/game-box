package com.jack.tvhoop;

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
 * 投篮高手：力量表的指针在半圆上来回摆，指到绿色好球区时按 OK 出手。60 秒里投进够数就过关。
 * 空心入网多加分；连进 3 个「着火」，之后每球分数翻倍。后面几关篮筐会左右、上下移动。
 * 开始卡片上 ◀ ▶ 选已经解锁的关；返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：篮筐更大、指针摆得更慢、球快到篮筐时会轻轻往里吸、过关要求更低，记录单独存。
 */
public class HoopActivity extends Activity {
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
        private static final float W = 1600, H = 900, ROUND = 60;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int READY = 0, GO = 1, TIMEUP = 2;
        private static final float GX = 170, GY = 640, GR = 112;   // 力量表
        private static final int ZN = 48;

        static final class Shot { final Court.Ball b = new Court.Ball(); float t, acc, life; boolean resolved, fire; float swishFx; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean flame, star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Court court;
        private final ArrayList<Shot> shots = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final float[] hp = new float[2];
        private final int[] zone = new int[ZN];
        private final Court.Ball simBall = new Court.Ball();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, passed;

        private final boolean baby = KidCare.baby();
        private final String sfx_ = baby ? "_baby" : "";
        private final int[] targets;

        private int state = TITLE, sub, level, unlocked, score, baskets, shotsTaken, swishes, combo, bestCombo, starsGot;
        private long lastFrame;
        private float time, clock, cardT, readyT, timeLeft, needleT, zoneT, reloadT, handT = 1, shootT = 9;
        private float shownScore, scorePulse, basketPulse, comboPulse, timePulse, netT = 9, rimShake, boardShake, fireT;
        private int lastTick;
        private boolean hasBall = true, fire;
        private Shader sky, floor;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("hoop", Context.MODE_PRIVATE);
            court = new Court(baby);
            targets = baby ? new int[]{4, 4, 5, 5, 5} : new int[]{6, 7, 7, 8, 8};
            unlocked = Math.max(0, Math.min(Court.LEVELS - 1, prefs.getInt("unlocked" + sfx_, 0)));
            level = Math.min(unlocked, prefs.getInt("last" + sfx_, 0));
            court.level = level;
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            court.zone(0, zone, simBall);
            setFocusable(true);
        }

        private int best(int lv) { return prefs.getInt("best" + lv + sfx_, 0); }

        private int stars(int lv) { return prefs.getInt("stars" + lv + sfx_, 0); }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            court.level = level;
            prefs.edit().putInt("last" + sfx_, level).apply();
            shots.clear(); bits.clear(); pops.clear();
            score = 0; shownScore = 0; baskets = 0; shotsTaken = 0; swishes = 0; combo = 0; bestCombo = 0;
            fire = false; newRecord = false; passed = false;
            clock = 0; timeLeft = ROUND; lastTick = 11;
            hasBall = true; handT = 1; reloadT = 0; shootT = 9;
            needleT = random.nextFloat() * 2;
            court.zone(0, zone, simBall); zoneT = 0;
            state = PLAY; sub = READY; readyT = 0;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void endRound() {
            state = OVER;
            cardT = -0.2f;
            int tg = targets[level];
            passed = baskets >= tg;
            starsGot = !passed ? 0 : baskets >= tg + 6 ? 3 : baskets >= tg + 3 ? 2 : 1;
            SharedPreferences.Editor ed = prefs.edit();
            if (score > best(level)) { newRecord = true; ed.putInt("best" + level + sfx_, score); }
            if (starsGot > stars(level)) ed.putInt("stars" + level + sfx_, starsGot);
            if (passed && level + 1 > unlocked && level + 1 < Court.LEVELS) { unlocked = level + 1; ed.putInt("unlocked" + sfx_, unlocked); }
            ed.apply();
            if (music != null) music.pause();
            sound(passed ? Sfx.LEVEL : Sfx.OVER);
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
            if (state == OVER) { state = TITLE; cardT = 0; court.level = level; court.zone(0, zone, simBall); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isOk(k)) { if (repeat == 0) shoot(); return true; }
                return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                        || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) newGame();
                else if (state == OVER && cardT > 0.3f) {
                    if (passed && level + 1 < Court.LEVELS) level++;
                    newGame();
                } else if (state == PAUSE) {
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
                    if (state == PAUSE || (state == OVER && cardT > 0.3f)) newGame();   // 重来这一关
                    else if (state == TITLE && level > 0) { level--; selectLevel(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && level < unlocked) { level++; selectLevel(); }
                    return true;
            }
            return false;
        }

        private void selectLevel() {
            court.level = level;
            court.zone(0, zone, simBall);
            cardT = 0.75f;   // 卡片轻轻弹一下
            sound(Sfx.CLICK);
        }

        private float needle() { return 0.5f + 0.5f * Court.pingPong(needleT / (baby ? 1.45f : 0.85f) - 0.5f); }

        private void shoot() {
            if (sub != GO || !hasBall) return;
            float n = needle();
            Shot sh = new Shot();
            court.launch(sh.b, court.speedFor(n, clock));
            sh.t = clock;
            sh.fire = fire;
            shots.add(sh);
            if (shots.size() > 4) shots.remove(0);
            shotsTaken++;
            hasBall = false; reloadT = 0.55f; shootT = 0;
            sound(Sfx.SHOOT);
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
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt;
                if (b.flame) { b.vy -= 200 * dt; b.vx *= (1 - dt * 3); } else b.vy += 900 * dt;
                if (b.life <= 0) it.remove();
            }
            cardT = Math.min(1, cardT + dt / 0.4f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            basketPulse = Math.max(0, basketPulse - dt * 3);
            comboPulse = Math.max(0, comboPulse - dt * 3);
            timePulse = Math.max(0, timePulse - dt * 3);
            rimShake = Math.max(0, rimShake - dt * 3);
            boardShake = Math.max(0, boardShake - dt * 3);
            netT += dt;
            shootT += dt;
            handT = Math.min(1, handT + dt / 0.35f);
            if (fire) fireT += dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            if (state == TITLE) { needleT += dt; return; }
            if (state != PLAY) return;

            if (sub == READY) {
                readyT += dt;
                needleT += dt;
                if (readyT >= 2.4f) { sub = GO; sound(Sfx.BUZZER); }
                return;
            }
            clock += dt;
            needleT += dt;
            if (sub == GO) {
                timeLeft -= dt;
                int sec = (int) Math.ceil(timeLeft);
                if (sec <= 10 && sec < lastTick && sec > 0) { lastTick = sec; timePulse = 1; sound(Sfx.TICK); }
                if (timeLeft <= 0) { timeLeft = 0; sub = TIMEUP; readyT = 0; hasBall = false; sound(Sfx.BUZZER); }
            } else {
                readyT += dt;
                boolean flying = false;
                for (Shot sh : shots) if (!sh.resolved) flying = true;
                if (readyT > 2.2f || (!flying && readyT > 0.8f)) { endRound(); return; }
            }
            // 好球区：篮筐在动就经常重算
            if (court.moving()) {
                zoneT -= dt;
                if (zoneT <= 0) { zoneT = 0.1f; court.zone(clock, zone, simBall); }
            }
            if (!hasBall && sub == GO) {
                reloadT -= dt;
                if (reloadT <= 0) { hasBall = true; handT = 0; }
            }
            for (Iterator<Shot> it = shots.iterator(); it.hasNext(); ) {
                Shot sh = it.next();
                sh.life += dt;
                sh.acc += dt;
                while (sh.acc >= Court.STEP) {
                    sh.acc -= Court.STEP;
                    int ev = court.step(sh.b, sh.t);
                    sh.t += Court.STEP;
                    if (ev != 0) shotEvent(sh, ev);
                }
                if (sh.fire && !sh.resolved && bits.size() < 220) flame(sh.b.x, sh.b.y);
                if (!sh.resolved && (sh.b.x > 1700 || sh.b.x < -100)) miss(sh);
                if (sh.life > 4 || sh.b.x > 1750) it.remove();
            }
        }

        private void shotEvent(Shot sh, int ev) {
            court.hoopAt(sh.t, hp);
            if ((ev & Court.EV_RIM) != 0) { rimShake = 1; sound(Sfx.RIM); }
            if ((ev & Court.EV_BOARD) != 0) { boardShake = 1; sound(Sfx.BOARD); }
            if ((ev & Court.EV_SCORE) != 0 && !sh.resolved) {
                sh.resolved = true;
                boolean swish = sh.b.touched == 0;
                combo++;
                bestCombo = Math.max(bestCombo, combo);
                baskets++;
                if (swish) swishes++;
                boolean wasFire = fire;
                if (combo >= 3) fire = true;
                int pts = (2 + (swish ? 1 : 0)) * (fire ? 2 : 1);
                score += pts;
                scorePulse = 1; basketPulse = 1; netT = 0;
                sound(Sfx.SWISH);
                pop(hp[0], hp[1] - 90, "+" + pts, fire ? Color.rgb(255, 171, 64) : Color.rgb(178, 255, 89), 58);
                if (swish) pop(hp[0], hp[1] - 150, "空心！", Color.WHITE, 46);
                stars(hp[0], hp[1] + 30, swish ? 14 : 8);
                if (fire && !wasFire) {
                    fireT = 0; comboPulse = 1;
                    sound(Sfx.FIRE);
                    pop(800, 260, "🔥 着火啦！分数翻倍", Color.rgb(255, 171, 64), 64);
                } else if (combo >= 2) comboPulse = 1;
                if (baskets == targets[level]) { sound(Sfx.LEVEL); pop(800, 330, "够数啦！再多投几个拿星星", Color.rgb(255, 213, 79), 48); }
            }
            if ((ev & Court.EV_FLOOR) != 0) {
                if (sh.b.floorHits <= 2) sound(Sfx.BOUNCE);
                if (!sh.resolved) miss(sh);
            }
        }

        private void miss(Shot sh) {
            sh.resolved = true;
            if (combo >= 3) pop(800, 260, "火灭了，再来！", Color.WHITE, 44);
            combo = 0;
            fire = false;
            sound(Sfx.MISS);
            String[] cheer = {"差一点点！", "再试一次！", "加油！"};
            pop(Math.min(1450, Math.max(150, sh.b.x)), 700, cheer[random.nextInt(cheer.length)], Color.WHITE, 40);
        }

        private void flame(float x, float y) {
            Bit b = new Bit();
            b.x = x + (random.nextFloat() - 0.5f) * 20; b.y = y + (random.nextFloat() - 0.5f) * 20;
            b.vx = (random.nextFloat() - 0.5f) * 60; b.vy = (random.nextFloat() - 0.5f) * 60;
            b.max = b.life = 0.35f + random.nextFloat() * 0.25f; b.size = 14 + random.nextFloat() * 10;
            b.color = random.nextBoolean() ? Color.rgb(255, 145, 0) : Color.rgb(255, 214, 0); b.flame = true;
            bits.add(b);
        }

        private void stars(float x, float y, int n) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = -Math.PI * random.nextFloat();
                float sp = 200 + random.nextFloat() * 300;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.size = 26; b.star = true;
                b.color = i % 2 == 0 ? Color.rgb(255, 241, 118) : Color.WHITE;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n = 7.5625f, d = 2.75f;
            if (t < 1 / d) return n * t * t;
            if (t < 2 / d) { t -= 1.5f / d; return n * t * t + 0.75f; }
            if (t < 2.5f / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
            t -= 2.625f / d; return n * t * t + 0.984375f;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, Y(700), Color.rgb(100, 181, 246), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                floor = new LinearGradient(0, Y(740), 0, h, Color.rgb(255, 183, 77), Color.rgb(230, 126, 34), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(745), paint);
            paint.setShader(null);
            if (fire) {   // 着火时天空泛一点暖色
                paint.setColor(Color.argb((int) (40 + 20 * Math.sin(time * 6)), 255, 112, 67));
                c.drawRect(0, 0, w, Y(745), paint);
            }
            // 太阳和云
            paint.setColor(Color.argb(200, 255, 241, 118));
            c.drawCircle(X(1450), Y(120), 60 * s, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 3; i++) {
                float cx = ((i * 560 + time * (12 + i * 4)) % 1900) - 150, cy = 90 + i * 55;
                c.drawCircle(X(cx), Y(cy), 28 * s, paint);
                c.drawCircle(X(cx + 34), Y(cy - 12), 38 * s, paint);
                c.drawCircle(X(cx + 72), Y(cy), 28 * s, paint);
                c.drawRect(X(cx), Y(cy), X(cx + 72), Y(cy + 28), paint);
            }
            // 远处的楼和树
            int[] bc = {Color.rgb(144, 202, 249), Color.rgb(129, 199, 132), Color.rgb(179, 157, 219)};
            for (int i = 0; i < 9; i++) {
                float bx = i * 190 - 30, bh = 140 + (i * 67 % 160);
                paint.setColor(bc[i % 3]);
                c.drawRect(X(bx), Y(745 - bh), X(bx + 150), Y(745), paint);
                paint.setColor(Color.argb(120, 255, 255, 255));
                for (int r = 0; r < bh / 50 - 1; r++)
                    for (int k = 0; k < 3; k++) c.drawRect(X(bx + 20 + k * 44), Y(745 - bh + 25 + r * 50), X(bx + 44 + k * 44), Y(745 - bh + 50 + r * 50), paint);
            }
            paint.setColor(Color.rgb(102, 187, 106));
            for (int i = 0; i < 12; i++) c.drawCircle(X(i * 150 + 40), Y(735), 50 * s, paint);
            // 球场地面
            paint.setColor(Color.WHITE);
            paint.setShader(floor);
            c.drawRect(0, Y(740), w, h, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawLine(0, Y(760), w, Y(760), paint);
            rect.set(X(700), Y(760), X(1900), Y(880));
            c.drawArc(rect, 90, 180, false, paint);
            paint.setStyle(Paint.Style.FILL);

            court.hoopAt(state == PLAY || state == PAUSE ? clock : (state == TITLE ? time : clock), hp);
            float hx = hp[0], hy = hp[1];
            if (state == TITLE && !court.moving()) court.hoopAt(0, hp);
            hx = hp[0]; hy = hp[1];
            drawStand(c, hx, hy);
            drawRim(c, hx, hy, true);
            // 地上的影子
            for (Shot sh : shots) {
                float k = Math.max(0.3f, 1 - (Court.FLOOR - sh.b.y) / 700f);
                paint.setColor(Color.argb((int) (70 * k), 0, 0, 0));
                rect.set(X(sh.b.x - 26 * k), Y(Court.FLOOR - 6), X(sh.b.x + 26 * k), Y(Court.FLOOR + 6));
                c.drawOval(rect, paint);
            }
            drawShooter(c);
            for (Bit b : bits) if (b.flame) {
                float k = b.life / b.max;
                paint.setColor((b.color & 0x00FFFFFF) | ((int) (220 * k) << 24));
                c.drawCircle(X(b.x), Y(b.y), b.size * (0.4f + 0.6f * k) * s, paint);
            }
            for (Shot sh : shots) {
                float fade = sh.life > 3.2f ? Math.max(0, 1 - (sh.life - 3.2f) / 0.8f) : 1;
                drawBall(c, sh.b.x, sh.b.y, sh.b.rot, fade, sh.fire);
            }
            drawRim(c, hx, hy, false);
            drawGauge(c);
            for (Bit b : bits) if (!b.flame) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                text.setTextSize(b.size * s);
                text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.drawText("★", X(b.x), Y(b.y) + 9 * s, text);
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 60 * easeOutCubic(t);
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
            if (state == PLAY && sub == READY) drawCountdown(c);
            if (state == PLAY && sub == TIMEUP) {
                float k = easeOutBack(Math.min(1, readyT / 0.35f));
                text.setTextSize(110 * s * k);
                text.setColor(Color.argb(120, 0, 0, 0));
                c.drawText("时间到！", X(805), Y(455), text);
                text.setColor(Color.rgb(255, 213, 79));
                c.drawText("时间到！", X(800), Y(450), text);
            }
            if (state != TITLE) drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawStand(Canvas c, float hx, float hy) {
            float bx = hx + court.rimW + 14;
            float shake = (float) Math.sin(boardShake * 30) * 4 * boardShake;
            // 立柱和底座（会动的关卡底座有轮子）
            float px = bx + 40;
            paint.setColor(Color.rgb(84, 110, 122));
            c.drawRect(X(px - 9), Y(hy - 40), X(px + 9), Y(Court.FLOOR - 20), paint);
            c.drawRect(X(bx), Y(hy - 50), X(px), Y(hy - 34), paint);
            rect.set(X(px - 70), Y(Court.FLOOR - 34), X(px + 70), Y(Court.FLOOR - 10));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            if (court.moving()) {
                paint.setColor(Color.rgb(55, 71, 79));
                float spin = hx * 0.05f;
                for (int sd = -1; sd <= 1; sd += 2) {
                    float wx = px + sd * 50, wy = Court.FLOOR - 8;
                    c.drawCircle(X(wx), Y(wy), 14 * s, paint);
                    paint.setColor(Color.rgb(176, 190, 197));
                    c.drawLine(X(wx), Y(wy), X(wx + (float) Math.cos(spin) * 10), Y(wy + (float) Math.sin(spin) * 10), paint);
                    paint.setColor(Color.rgb(55, 71, 79));
                }
            }
            // 篮板（正面画出来，小朋友好认）
            c.save();
            c.translate(X(shake), 0);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(hx - 70 + 8), Y(hy - 175 + 8), X(bx + 12 + 8), Y(hy + 30 + 8));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(hx - 70), Y(hy - 175), X(bx + 12), Y(hy + 30));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * s);
            paint.setColor(Color.rgb(239, 108, 0));
            rect.set(X(hx - 70 + 8), Y(hy - 175 + 8), X(bx + 4), Y(hy + 22));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            rect.set(X(hx - 34), Y(hy - 90), X(hx + 34), Y(hy - 10));
            c.drawRect(rect, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        /** 篮筐：先画后半圈（在球后面），再画前半圈和网（在球前面）。 */
        private void drawRim(Canvas c, float hx, float hy, boolean back) {
            float rw = court.rimW, rh = rw * 0.3f;
            float wob = (float) Math.sin(rimShake * 28) * 3 * rimShake;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8 * s);
            paint.setColor(back ? Color.rgb(191, 54, 12) : Color.rgb(255, 87, 34));
            rect.set(X(hx - rw), Y(hy - rh + wob), X(hx + rw), Y(hy + rh + wob));
            c.drawArc(rect, back ? 180 : 0, 180, false, paint);
            paint.setStyle(Paint.Style.FILL);
            if (back) return;
            // 网：进球时往下一甩，再弹回来
            float sw = netT < 1.5f ? (float) Math.exp(-netT * 3.5f) : 0;
            float stretch = 28 * sw * (float) Math.abs(Math.sin(netT * 9 + 0.6f));
            float squeeze = 1 - 0.25f * sw;
            float nh = 78 + stretch, bw = rw * 0.6f * squeeze;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * s);
            paint.setColor(Color.argb(230, 255, 255, 255));
            int n = 7;
            for (int i = 0; i <= n; i++) {
                float f = i / (float) n;
                float tx = hx - rw + 2 * rw * f, ty = hy + rh * (float) Math.sin(f * Math.PI) * 0.8f;
                float sway = (float) Math.sin(netT * 12 + i) * 6 * sw;
                float bx = hx - bw + 2 * bw * f + sway, by = hy + nh;
                c.drawLine(X(tx), Y(ty + wob), X(bx), Y(by), paint);
                if (i < n) {   // 斜着的网线
                    float f2 = (i + 1) / (float) n;
                    float bx2 = hx - bw + 2 * bw * f2 + sway;
                    float mx = (tx + bx2) / 2, my = (ty + by) / 2;
                    c.drawLine(X(tx), Y(ty + wob), X(mx), Y(my), paint);
                }
            }
            for (int r = 1; r <= 2; r++) {
                float f = r / 3f, yy = hy + nh * f, ww = rw + (bw - rw) * f;
                c.drawLine(X(hx - ww), Y(yy), X(hx + ww), Y(yy), paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawBall(Canvas c, float x, float y, float rot, float fade, boolean onFire) {
            float r = Court.BALL_R;
            int a = (int) (255 * fade);
            c.save();
            c.translate(X(x), Y(y));
            c.rotate((float) Math.toDegrees(rot) * 0.6f);
            paint.setColor(onFire ? Color.argb(a, 255, 112, 0) : Color.argb(a, 245, 124, 0));
            c.drawCircle(0, 0, r * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.6f * s);
            paint.setColor(Color.argb(a, 62, 39, 35));
            c.drawLine(-r * s, 0, r * s, 0, paint);
            c.drawLine(0, -r * s, 0, r * s, paint);
            rect.set(-r * 1.6f * s, -r * s, -r * 0.35f * s, r * s);
            c.drawArc(rect, -60, 120, false, paint);
            rect.set(r * 0.35f * s, -r * s, r * 1.6f * s, r * s);
            c.drawArc(rect, 120, 120, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
            paint.setColor(Color.argb((int) (90 * fade), 255, 255, 255));
            c.drawCircle(X(x - r * 0.35f), Y(y - r * 0.4f), r * 0.28f * s, paint);
        }

        /** 投篮的小狮子：举着球，出手时手臂往上一挥、身体轻轻一跳。 */
        private void drawShooter(Canvas c) {
            float x = 360, y = Court.FLOOR - 8;
            float jump = shootT < 0.45f ? (float) Math.sin(shootT / 0.45f * Math.PI) * 30 : 0;
            float idle = (float) Math.sin(time * 3) * 3;
            float arm = shootT < 0.15f ? easeOutBack(shootT / 0.15f) : shootT < 0.6f ? 1 - easeOutCubic((shootT - 0.15f) / 0.45f) * 0.6f : 0.4f;
            if (hasBall) arm = 0.4f;
            c.save();
            c.translate(X(x), Y(y - jump));
            c.scale(s, s);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-60, jump - 10, 60, jump + 10);
            c.drawOval(rect, paint);
            // 腿和鞋
            paint.setColor(Color.rgb(255, 193, 7));
            rect.set(-30, -70, -8, 0); c.drawRoundRect(rect, 9, 9, paint);
            rect.set(8, -70, 30, 0); c.drawRoundRect(rect, 9, 9, paint);
            paint.setColor(Color.rgb(66, 165, 245));
            rect.set(-40, -14, -4, 4); c.drawRoundRect(rect, 8, 8, paint);
            rect.set(4, -14, 40, 4); c.drawRoundRect(rect, 8, 8, paint);
            // 球衣
            paint.setColor(Color.rgb(142, 36, 170));
            rect.set(-48, -175 + idle, 48, -60); c.drawRoundRect(rect, 26, 26, paint);
            text.setTextSize(48);
            text.setColor(Color.WHITE);
            c.drawText("23", 0, -100 + idle, text);
            // 手臂：往右上举着
            float ang = -60 - 50 * arm;
            for (int sd = -1; sd <= 1; sd += 2) {
                float sx = sd * 30, sy = -160 + idle;
                float a = (float) Math.toRadians(ang + sd * 12);
                float ex = sx + (float) Math.cos(a) * 80 + 10, ey = sy + (float) Math.sin(a) * 80;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(20);
                paint.setColor(Color.rgb(255, 193, 7));
                c.drawLine(sx, sy, ex, ey, paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
                paint.setStyle(Paint.Style.FILL);
            }
            // 鬃毛 + 脸
            paint.setColor(Color.rgb(230, 81, 0));
            for (int i = 0; i < 10; i++) {
                double a = i * Math.PI * 2 / 10 + time * 0.5;
                c.drawCircle((float) Math.cos(a) * 46, -222 + idle + (float) Math.sin(a) * 46, 22, paint);
            }
            paint.setColor(Color.rgb(255, 202, 40));
            c.drawCircle(0, -222 + idle, 46, paint);
            c.drawCircle(-34, -258 + idle, 13, paint);
            c.drawCircle(34, -258 + idle, 13, paint);
            paint.setColor(Color.rgb(255, 236, 179));
            rect.set(-24, -218 + idle, 24, -188 + idle); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(62, 39, 35));
            rect.set(-8, -216 + idle, 8, -204 + idle); c.drawOval(rect, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-17, -236 + idle, 9, paint); c.drawCircle(17, -236 + idle, 9, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(-15, -238 + idle, 5, paint); c.drawCircle(19, -238 + idle, 5, paint);
            paint.setColor(Color.argb(140, 255, 138, 128));
            c.drawCircle(-32, -212 + idle, 7, paint); c.drawCircle(32, -212 + idle, 7, paint);
            c.restore();
            // 手里的球：新球弹进手里
            if (hasBall && state != OVER) {
                float k = easeOutBounce(handT);
                float bx = Court.REL_X + (1 - k) * -120, by = Court.REL_Y + (1 - k) * 240 + idle;
                drawBall(c, bx, by - jump, time * 0.5f, 1, fire);
            }
        }

        /** 半圆力量表：绿色是好球区（亮绿是空心），指针来回摆。 */
        private void drawGauge(Canvas c) {
            float n = needle();
            paint.setColor(Color.argb(140, 0, 0, 0));
            rect.set(X(GX - GR - 26), Y(GY - GR - 26), X(GX + GR + 26), Y(GY + 40));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            rect.set(X(GX - GR), Y(GY - GR), X(GX + GR), Y(GY + GR));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(26 * s);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawArc(rect, 180, 180, false, paint);
            float seg = 180f / ZN;
            for (int i = 0; i < ZN; i++) {
                if (zone[i] == 0) continue;
                paint.setColor(zone[i] == 2 ? Color.rgb(178, 255, 89) : Color.rgb(76, 175, 80));
                c.drawArc(rect, 180 + i * seg - 0.3f, seg + 0.6f, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            // 指针
            boolean ready = state == PLAY && sub == GO && hasBall;
            int zi = Math.max(0, Math.min(ZN - 1, (int) (n * ZN)));
            boolean good = zone[zi] > 0;
            double a = Math.PI + Math.PI * n;
            float tx = GX + (float) Math.cos(a) * (GR + 14), ty = GY + (float) Math.sin(a) * (GR + 14);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(9 * s);
            paint.setColor(!ready ? Color.argb(150, 255, 255, 255) : good ? Color.rgb(255, 235, 59) : Color.WHITE);
            c.drawLine(X(GX), Y(GY), X(tx), Y(ty), paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(255, 87, 34));
            c.drawCircle(X(GX), Y(GY), 14 * s, paint);
            text.setTextSize(28 * s);
            text.setColor(Color.WHITE);
            c.drawText(ready && good ? "就是现在！OK" : "力量", X(GX), Y(GY + 30), text);
        }

        private void drawCountdown(Canvas c) {
            int n = 3 - (int) (readyT / 0.6f);
            String sx = n > 0 ? String.valueOf(n) : "开始！";
            float local = (readyT % 0.6f) / 0.6f;
            if (n <= 0) local = Math.min(1, (readyT - 1.8f) / 0.6f);
            float k = easeOutBack(Math.min(1, local / 0.5f));
            int a = (int) (255 * (local < 0.7f ? 1 : 1 - (local - 0.7f) / 0.3f));
            text.setTextSize(150 * s * k);
            text.setColor(Color.argb(a / 2, 0, 0, 0));
            c.drawText(sx, X(806), Y(486), text);
            text.setColor((Color.rgb(255, 213, 79) & 0x00FFFFFF) | (a << 24));
            c.drawText(sx, X(800), Y(480), text);
            text.setTextSize(44 * s);
            text.setColor(Color.WHITE);
            c.drawText("第 " + (level + 1) + " 关 · 投进 " + targets[level] + " 个就过关", X(800), Y(580), text);
        }

        private void pill(Canvas c, float x, float cy, String str, float size, int fg, float k, float pw) {
            text.setTextSize(size);
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, x + pw / 2, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(x, cy - ph / 2, x + pw, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变化时不晃
            c.drawText(str, x + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f, gap = size * 0.6f;
            String a = "得分 " + Math.round(shownScore), b = "进球 " + baskets + " / " + targets[level];
            float wa = pw("得分 8888", size), wb = pw("进球 88 / 88", size);
            pill(c, left, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            boolean done = baskets >= targets[level];
            pill(c, left + wa + gap, cy, b, size, done ? Color.rgb(178, 255, 89) : Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(basketPulse * Math.PI), wb);
            if (combo >= 2) {
                String cs = fire ? "🔥 连进 " + combo + " ×2" : "连进 " + combo;
                float wc = pw("🔥 连进 88 ×2", size);
                pill(c, w / 2f - wc / 2, cy, cs, size, fire ? Color.rgb(255, 171, 64) : Color.WHITE, 1 + 0.08f * (float) Math.sin(comboPulse * Math.PI), wc);
            }
            int sec = (int) Math.ceil(timeLeft);
            boolean hurry = sec <= 10 && state == PLAY && sub == GO;
            String ts = "⏱ " + sec + " 秒";
            float wt = pw("⏱ 88 秒", size);
            pill(c, right - wt, cy, ts, size, hurry ? Color.rgb(255, 138, 128) : Color.WHITE, 1 + 0.08f * (float) Math.sin(timePulse * Math.PI), wt);
            float bw = w * 0.94f, bh = h * 0.012f, by = h * 0.115f;
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(left, by, left + bw, by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            paint.setColor(hurry ? Color.rgb(255, 82, 82) : Color.rgb(255, 213, 79));
            rect.set(left, by, left + bw * Math.max(0, Math.min(1, timeLeft / ROUND)), by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            String ls = "第 " + (level + 1) + " 关";
            pill(c, left, by + bh + size * 1.25f, ls, size, Color.WHITE, 1, pw("第 8 关", size));
            if (baby) pill(c, left + pw("第 8 关", size) + gap, by + bh + size * 1.25f, "👶 宝宝模式", size, Color.rgb(255, 205, 210), 1, pw("👶 宝宝模式", size));
        }

        private String starStr(int n) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 3; i++) sb.append(i < n ? "★" : "☆");
            return sb.toString();
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.54f, ch = h * 0.6f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 49, 27, 70));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub2, l1, l2 = null, hint;
            int tc = Color.rgb(255, 171, 64);
            if (state == TITLE) {
                title = "投篮高手";
                sub2 = (level > 0 ? "◀ " : "　 ") + "第 " + (level + 1) + " 关：" + Court.NAMES[level] + (level < unlocked ? " ▶" : " 　");
                l1 = starStr(stars(level)) + "　最高 " + best(level) + " 分　60 秒投进 " + targets[level] + " 个过关";
                l2 = "指针指到绿色时按 OK 投篮，连进 3 个会着火！";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub2 = "得分 " + score + " · 进球 " + baskets + " · 还剩 " + (int) Math.ceil(timeLeft) + " 秒";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (passed) {
                title = "过关啦！" + starStr(starsGot); tc = Color.rgb(255, 213, 79);
                sub2 = score + " 分 · 进了 " + baskets + " 个" + (newRecord ? " · 新纪录！" : "");
                l1 = "空心 " + swishes + " 个 · 最多连进 " + bestCombo + " 个 · 命中率 " + (shotsTaken == 0 ? 0 : Math.round(baskets * 100f / shotsTaken)) + "%";
                l2 = "◀ 再玩这一关";
                hint = level + 1 < Court.LEVELS ? "按 OK 去下一关" : "全部通关！按 OK 再来";
            } else {
                title = "时间到，真棒！"; tc = Color.WHITE;
                sub2 = "进了 " + baskets + " 个，还差 " + (targets[level] - baskets) + " 个就过关";
                l1 = "等指针指到绿色再按 OK 哦"; hint = "按 OK 再来一次吧！";
            }
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.042f);
            c.drawText(sub2, cx, y + ch * 0.35f, text);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.48f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.57f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.7f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
