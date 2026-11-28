package com.jack.tvbugs;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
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
 * 拍虫子：野餐布上，小瓢虫、小蚂蚁、小甲虫从四面八方爬向中间的点心。
 * 方向键移动软软的拍子（按住越走越快、松开滑一小段停下），OK 拍。被拍到的虫子头晕冒星星，晃晃悠悠爬出画面（不会被拍扁）。
 * 瓢虫 +10，蚂蚁 +15（排成一队来），甲虫要拍两下 +30，金色瓢虫 +50 还加 3 秒；蝴蝶是好朋友，别拍。
 * 连续拍中有连击加成，一下拍到好几只还有奖励。60 秒一局，虫子吃到点心会让食物条变少，吃光了这局就结束。
 * 双人：开始卡片上 ◀ ▶ 选「两个人」，遥控器是 1P，手柄是 2P（同 tvtank）。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：虫子爬得慢、同时来得少、没有甲虫，拍子更大，点心不会被吃光，最高分单独记。
 */
public class BugsActivity extends Activity {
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

    private static boolean fromPad(KeyEvent e) {
        int s = e.getSource();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (game.keyDown(keyCode, event.getRepeatCount(), fromPad(event))) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode, fromPad(event))) return true;
        return super.onKeyUp(keyCode, event);
    }

    // ---- 手柄十字键 / 左摇杆 → 方向（算作手柄输入）----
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
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir], true);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, GAME_TIME = 60;
        private static final float FOOD_X = 800, FOOD_Y = 500;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int LADY = 0, ANT = 1, BEETLE = 2, GOLDEN = 3, BUTTERFLY = 4;
        private static final int WALK = 0, EAT = 1, DIZZY = 2, LEAVE = 3, HAPPY = 4, FLY = 5, FLEE = 6;
        private static final int[] POINTS = {10, 15, 30, 50, 0};
        private static final float[] RADIUS = {34, 26, 40, 34, 46};
        private static final int MAXB = 28;
        private static final int P1_COLOR = 0xFF66BB6A, P2_COLOR = 0xFF42A5F5;

        static final class Bug {
            boolean on; int kind, st, owner, hits;
            float x, y, ang, speed, t, walk, wob, stT, sq = 9, tx, ty, eatDur, nibT, dir;
        }
        static final class Pl {
            float x, y, vx, vy, holdT, swatT = 9, cool, pulse, comboPulse, shownScore, sqT = 9;
            boolean up, down, left, right;
            int score, combo, bestCombo, bonks;
        }
        static final class Ring { float x, y, t, r; int color; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Bug[] bugs = new Bug[MAXB];
        private final Pl[] pls = {new Pl(), new Pl()};
        private final ArrayList<Ring> rings = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, twoP, foodGone, toldButterfly;
        private long lastFrame;

        // 宝宝模式：虫子慢、少、没有甲虫，拍子更大，点心不会被吃光，最高分单独记
        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";
        private final float swatR = baby ? 128 : 88;

        private int state = TITLE, best, lastTick, players = 1;
        private float timeLeft = GAME_TIME, elapsed, spawnT, butT, time, cardT, timePulse, food = 100, shownFood = 100, foodPulse;
        private Bitmap bg;
        private int bgW = -1, bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("bugs", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，分数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < MAXB; i++) bugs[i] = new Bug();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            for (Bug b : bugs) b.on = false;
            rings.clear(); bits.clear(); pops.clear();
            twoP = players == 2;
            for (int i = 0; i < 2; i++) {
                Pl p = pls[i];
                p.x = twoP ? (i == 0 ? 560 : 1040) : 800; p.y = 730;
                p.vx = p.vy = 0; p.holdT = 0; p.swatT = 9; p.cool = 0; p.sqT = 9;
                p.up = p.down = p.left = p.right = false;
                p.score = 0; p.combo = 0; p.bestCombo = 0; p.bonks = 0; p.shownScore = 0;
            }
            timeLeft = GAME_TIME; elapsed = 0; spawnT = 1.2f; butT = baby ? 12 : 9; lastTick = 11;
            food = 100; shownFood = 100; newRecord = false; foodGone = false; toldButterfly = false;
            state = PLAY;
            sound(Sfx.START);
            pop(W / 2, 300, "保护点心！拍晕小虫子", Color.WHITE, 54, 1.8f);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void gameOver(boolean gone) {
            state = OVER;
            cardT = -0.3f;
            foodGone = gone;
            for (Pl p : pls) p.up = p.down = p.left = p.right = false;
            if (!twoP && pls[0].score > best) { best = pls[0].score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            for (Pl p : pls) p.up = p.down = p.left = p.right = false;
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                for (Pl p : pls) p.up = p.down = p.left = p.right = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; food = 100; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PLAY) {
                Pl p = pls[twoP && pad ? 1 : 0];
                if (isOk(k)) { if (repeat == 0) swat(twoP && pad ? 1 : 0); return true; }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: p.up = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: p.down = true; return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT: p.left = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: p.right = true; return true;
                }
                return false;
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
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == PAUSE && k == KeyEvent.KEYCODE_DPAD_LEFT) newGame();
                    else if (state == TITLE || state == OVER) {
                        players = 3 - players; sound(players == 2 ? Sfx.JOIN : Sfx.MOVE);
                    }
                    return true;
            }
            return false;
        }

        boolean keyUp(int k, boolean pad) {
            Pl p = pls[twoP && pad ? 1 : 0];
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: p.up = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: p.down = false; return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: p.left = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: p.right = false; return true;
            }
            return false;
        }

        private void swat(int who) {
            Pl p = pls[who];
            if (p.cool > 0) return;
            p.cool = 0.2f;
            p.swatT = 0;
            p.sqT = 0;
            Ring rg = new Ring(); rg.x = p.x; rg.y = p.y; rg.r = swatR; rg.color = who == 0 ? P1_COLOR : P2_COLOR; rings.add(rg);
            int bonked = 0;
            boolean anyHit = false, gold = false;
            for (Bug b : bugs) {
                if (!b.on) continue;
                float dx = b.x - p.x, dy = b.y - p.y, rr = swatR + RADIUS[b.kind] * 0.6f;
                if (dx * dx + dy * dy > rr * rr) continue;
                if (b.kind == BUTTERFLY) {
                    if (b.st != FLY) continue;
                    b.st = FLEE; b.stT = 0;
                    anyHit = true;
                    p.combo = 0;
                    if (baby) pop(b.x, b.y - 70, "蝴蝶是好朋友哦", Color.rgb(248, 187, 208), 44, 1.1f);
                    else {
                        p.score = Math.max(0, p.score - 15); p.pulse = 1;
                        pop(b.x, b.y - 50, "-15", Color.rgb(255, 138, 128), 52, 0.9f);
                        pop(b.x, b.y - 110, "蝴蝶是好朋友！", Color.WHITE, 42, 1.1f);
                    }
                    sound(Sfx.FRIEND);
                    continue;
                }
                if (b.st == DIZZY || b.st == LEAVE) continue;
                anyHit = true;
                if (b.kind == BEETLE && b.hits == 0) {   // 甲虫第一下：硬壳弹一下
                    b.hits = 1; b.sq = 0;
                    sparks(b.x, b.y - 20, 8, Color.rgb(197, 202, 233), false);
                    pop(b.x, b.y - 70, "再拍一下！", Color.rgb(255, 213, 79), 40, 0.9f);
                    sound(Sfx.CLANG);
                    continue;
                }
                b.st = DIZZY; b.stT = 0; b.sq = 0; b.owner = who;
                bonked++;
                p.bonks++; p.combo++;
                p.bestCombo = Math.max(p.bestCombo, p.combo);
                int mult = p.combo >= 10 ? 3 : p.combo >= 5 ? 2 : 1;
                int pts = POINTS[b.kind] * mult;
                p.score += pts; p.pulse = 1;
                pop(b.x, b.y - 50, "+" + pts + (mult > 1 ? " ×" + mult : ""), b.kind == GOLDEN ? Color.rgb(255, 213, 79) : Color.rgb(178, 255, 89), 50, 0.9f);
                sparks(b.x, b.y - 10, b.kind == GOLDEN ? 18 : 9, b.kind == GOLDEN ? Color.rgb(255, 213, 79) : Color.rgb(255, 241, 118), true);
                if (b.kind == GOLDEN) {
                    gold = true;
                    timeLeft += 3;
                    pop(b.x, b.y - 110, "+3 秒", Color.rgb(129, 212, 250), 42, 1f);
                }
                if (p.combo % 5 == 0) {
                    p.comboPulse = 1;
                    pop(W / 2, 250, (twoP ? (who == 0 ? "1P " : "2P ") : "") + p.combo + " 连击！", Color.rgb(255, 167, 38), 66, 1f);
                    sound(Sfx.COMBO);
                }
            }
            if (bonked >= 2) {   // 一下拍到好几只
                int bonus = 10 * bonked;
                p.score += bonus;
                pop(p.x, p.y - swatR - 40, "一下 " + bonked + " 只！+" + bonus, Color.rgb(255, 213, 79), 50, 1.1f);
            }
            if (gold) sound(Sfx.GOLD);
            else if (bonked > 0) sound(Sfx.BONK);
            else if (!anyHit) sound(Sfx.SWAT);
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
            if (bg != null) { bg.recycle(); bg = null; bgW = -1; }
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
            cardT = Math.min(1, cardT + dt / 0.4f);
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 1200 * dt; if (b.life <= 0) it.remove();
            }
            for (Iterator<Ring> it = rings.iterator(); it.hasNext(); ) { Ring r = it.next(); r.t += dt; if (r.t >= 0.45f) it.remove(); }
            timePulse = Math.max(0, timePulse - dt * 3);
            foodPulse = Math.max(0, foodPulse - dt * 3);
            shownFood += (food - shownFood) * Math.min(1, dt * 6);
            for (Pl p : pls) {
                p.pulse = Math.max(0, p.pulse - dt * 4);
                p.comboPulse = Math.max(0, p.comboPulse - dt * 3);
                p.swatT += dt; p.sqT += dt;
                p.cool = Math.max(0, p.cool - dt);
                p.shownScore += (p.score - p.shownScore) * Math.min(1, dt * 10);
                if (Math.abs(p.score - p.shownScore) < 0.5f) p.shownScore = p.score;
            }
            if (state == PAUSE) return;

            // 拍子：按住越走越快，松开滑一小段停下
            if (state == PLAY) for (int i = 0; i < (twoP ? 2 : 1); i++) {
                Pl p = pls[i];
                boolean moving = p.up || p.down || p.left || p.right;
                p.holdT = moving ? p.holdT + dt : 0;
                float sp = (baby ? 470 : 540) + Math.min(1, p.holdT / 0.8f) * (baby ? 280 : 520);
                float tx = ((p.right ? 1 : 0) - (p.left ? 1 : 0)) * sp, ty = ((p.down ? 1 : 0) - (p.up ? 1 : 0)) * sp;
                p.vx += (tx - p.vx) * Math.min(1, dt * 9);
                p.vy += (ty - p.vy) * Math.min(1, dt * 9);
                p.x = Math.max(40, Math.min(W - 40, p.x + p.vx * dt));
                p.y = Math.max(90, Math.min(H - 30, p.y + p.vy * dt));
            }

            for (Bug b : bugs) if (b.on) updateBug(b, dt);

            if (state == TITLE) {   // 开始画面：小瓢虫随便爬爬
                spawnT -= dt;
                if (spawnT <= 0) { spawnT = 2.2f; spawnBug(random.nextInt(5) == 0 ? ANT : LADY, 60); }
                butT -= dt;
                if (butT <= 0) { butT = 7; spawnButterfly(); }
                return;
            }
            if (state != PLAY) return;

            elapsed += dt;
            timeLeft -= dt;
            int sec = (int) Math.ceil(timeLeft);
            if (sec <= 10 && sec < lastTick && sec > 0) { lastTick = sec; timePulse = 1; sound(Sfx.TICK); if (musicOn && music != null) music.setSpeed(1.1f); }
            if (sec > 10) { lastTick = 11; }
            if (timeLeft <= 0) { timeLeft = 0; gameOver(false); return; }
            if (food <= 0) { food = 0; gameOver(true); return; }

            int active = 0;
            for (Bug b : bugs) if (b.on && b.kind != BUTTERFLY && (b.st == WALK || b.st == EAT)) active++;
            float speed;
            int maxActive;
            float interval;
            if (baby) {
                speed = 46 + elapsed * 0.3f;
                maxActive = Math.min(4, 2 + (int) (elapsed / 25));
                interval = Math.max(1.3f, 2.1f - elapsed * 0.01f);
            } else {
                speed = 72 + elapsed * 1.3f;
                maxActive = Math.min(9, 3 + (int) (elapsed / 10));
                interval = Math.max(0.55f, 1.4f - elapsed * 0.015f);
            }
            if (twoP) { maxActive += 2; interval *= 0.75f; }
            spawnT -= dt;
            if (spawnT <= 0 && active < maxActive) {
                spawnT = interval * (0.7f + random.nextFloat() * 0.6f);
                float r = random.nextFloat();
                if (r < 0.07f) spawnBug(GOLDEN, speed * 1.5f);
                else if (!baby && r < 0.2f && elapsed > 8) spawnBug(BEETLE, speed * 0.7f);
                else if (r < 0.4f && elapsed > 5) spawnAnts(baby ? 2 : 3, speed * 1.3f);
                else spawnBug(LADY, speed);
            }
            butT -= dt;
            if (butT <= 0) {
                butT = baby ? 10 + random.nextFloat() * 6 : 6 + random.nextFloat() * 5;
                spawnButterfly();
                if (!toldButterfly) { toldButterfly = true; pop(W / 2, 250, "蝴蝶是好朋友，别拍哦", Color.rgb(248, 187, 208), 50, 2f); }
            }
        }

        private static float turn(float a, float target, float k) {
            float d = target - a;
            while (d > Math.PI) d -= 2 * Math.PI;
            while (d < -Math.PI) d += 2 * Math.PI;
            return a + d * Math.min(1, k);
        }

        private void updateBug(Bug b, float dt) {
            b.t += dt;
            b.stT += dt;
            b.sq += dt;
            switch (b.st) {
                case WALK: {
                    float dx = b.tx - b.x, dy = b.ty - b.y, dist = (float) Math.sqrt(dx * dx + dy * dy);
                    float want = (float) Math.atan2(dy, dx) + (float) Math.sin(b.t * b.wob) * (dist > 160 ? 0.5f : 0.15f);
                    b.ang = turn(b.ang, want, dt * 5);
                    float sp = b.speed * (b.kind == BEETLE && b.hits > 0 ? 1.2f : 1);
                    b.x += (float) Math.cos(b.ang) * sp * dt;
                    b.y += (float) Math.sin(b.ang) * sp * dt;
                    b.walk += sp * dt;
                    if (dist < 14) {   // 爬到点心边上：开始吃
                        b.st = EAT; b.stT = 0; b.nibT = 0;
                        b.ang = (float) Math.atan2(FOOD_Y - b.y, FOOD_X - b.x);
                        if (state == PLAY) {
                            for (Pl p : pls) p.combo = 0;   // 让虫子吃到了：连击断掉
                            foodPulse = 1;
                            sound(Sfx.NIBBLE);
                        }
                    }
                    break;
                }
                case EAT: {
                    if (state == PLAY) {
                        float rate = baby ? 0.8f : 2.8f;
                        food -= rate * dt;
                        if (baby && food < 20) food = 20;   // 宝宝模式：点心永远吃不完
                        b.nibT += dt;
                        if (b.nibT > 0.9f) { b.nibT = 0; sound(Sfx.NIBBLE); }
                    }
                    if (b.stT >= b.eatDur) {   // 吃饱了，开开心心离开
                        b.st = HAPPY; b.stT = 0;
                        exitTarget(b);
                    }
                    break;
                }
                case DIZZY:
                    if (b.stT >= 1.0f) { b.st = LEAVE; b.stT = 0; b.speed *= 1.25f; exitTarget(b); }
                    break;
                case LEAVE:
                case HAPPY: {
                    float want = (float) Math.atan2(b.ty - b.y, b.tx - b.x) + (b.st == LEAVE ? (float) Math.sin(b.t * 6) * 0.7f : 0);
                    b.ang = turn(b.ang, want, dt * 4);
                    b.x += (float) Math.cos(b.ang) * b.speed * dt;
                    b.y += (float) Math.sin(b.ang) * b.speed * dt;
                    b.walk += b.speed * dt;
                    if (b.x < -90 || b.x > W + 90 || b.y < -90 || b.y > H + 90) b.on = false;
                    break;
                }
                case FLY:
                    b.x += b.dir * b.speed * dt;
                    b.y = b.ty + (float) Math.sin(b.t * 1.4f) * 90 + (float) Math.sin(b.t * 3.1f) * 20;
                    if (b.x < -120 || b.x > W + 120) b.on = false;
                    break;
                case FLEE:   // 被拍到的蝴蝶：吓一跳，赶快往上飞走（没受伤）
                    b.x += b.dir * 220 * dt;
                    b.y -= 380 * dt * Math.min(1, b.stT * 3);
                    if (b.y < -120) b.on = false;
                    break;
            }
        }

        private void exitTarget(Bug b) {
            float ax = b.x - FOOD_X, ay = b.y - FOOD_Y;
            float len = (float) Math.sqrt(ax * ax + ay * ay);
            if (len < 1) { ax = 1; ay = 0; len = 1; }
            b.tx = b.x + ax / len * 1500;
            b.ty = b.y + ay / len * 1500;
        }

        private Bug freeBug() {
            for (Bug b : bugs) if (!b.on) return b;
            return null;
        }

        private void setupWalker(Bug b, int kind, float speed, float sx, float sy, float a) {
            b.on = true; b.kind = kind; b.st = WALK; b.hits = 0;
            b.x = sx; b.y = sy; b.speed = speed;
            b.t = random.nextFloat() * 6; b.walk = 0; b.wob = 1.5f + random.nextFloat() * 1.5f; b.stT = 0; b.sq = 9;
            b.tx = FOOD_X + (float) Math.cos(a) * 150;
            b.ty = FOOD_Y + (float) Math.sin(a) * 96;
            b.ang = (float) Math.atan2(b.ty - b.y, b.tx - b.x);
            b.eatDur = 2.4f + random.nextFloat() * 0.8f;
        }

        private float[] edge = new float[2];

        private void edgePoint() {
            switch (random.nextInt(4)) {
                case 0: edge[0] = 100 + random.nextFloat() * 1400; edge[1] = -50; break;
                case 1: edge[0] = 100 + random.nextFloat() * 1400; edge[1] = H + 50; break;
                case 2: edge[0] = -50; edge[1] = 120 + random.nextFloat() * 700; break;
                default: edge[0] = W + 50; edge[1] = 120 + random.nextFloat() * 700; break;
            }
        }

        private void spawnBug(int kind, float speed) {
            Bug b = freeBug();
            if (b == null) return;
            edgePoint();
            setupWalker(b, kind, speed, edge[0], edge[1], random.nextFloat() * 6.2832f);
        }

        /** 蚂蚁排成一队来。 */
        private void spawnAnts(int n, float speed) {
            edgePoint();
            float a = random.nextFloat() * 6.2832f;
            float dx = FOOD_X - edge[0], dy = FOOD_Y - edge[1], len = (float) Math.sqrt(dx * dx + dy * dy);
            for (int i = 0; i < n; i++) {
                Bug b = freeBug();
                if (b == null) return;
                setupWalker(b, ANT, speed, edge[0] - dx / len * 60 * i, edge[1] - dy / len * 60 * i, a + i * 0.35f);
                b.t = 0; b.wob = 2.2f;
            }
        }

        private void spawnButterfly() {
            Bug b = freeBug();
            if (b == null) return;
            b.on = true; b.kind = BUTTERFLY; b.st = FLY; b.hits = 0;
            b.dir = random.nextBoolean() ? 1 : -1;
            b.x = b.dir > 0 ? -80 : W + 80;
            b.ty = 220 + random.nextFloat() * 460;
            b.y = b.ty;
            b.speed = baby ? 110 : 140 + random.nextFloat() * 40;
            b.t = random.nextFloat() * 6; b.stT = 0; b.sq = 9;
            b.wob = random.nextInt(2);   // 两种花色
        }

        private void sparks(float x, float y, int n, int color, boolean star) {
            for (int i = 0; i < n && bits.size() < 160; i++) {
                Bit b = new Bit();
                double a = -Math.PI * random.nextFloat();
                float sp = 220 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.45f + random.nextFloat() * 0.3f; b.color = color; b.star = star && i % 3 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size, float life) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = life; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bg == null || bgW != w || bgH != h) buildBackground(w, h);
            if (bg != null) c.drawBitmap(bg, 0, 0, null);
            else { paint.setColor(Color.rgb(124, 179, 66)); c.drawRect(0, 0, w, h, paint); }

            drawFood(c);
            for (Ring r : rings) {   // 拍下去的一圈波纹
                float t = r.t / 0.45f;
                stroke.setStrokeWidth(8 * s * (1 - t));
                stroke.setColor((r.color & 0x00FFFFFF) | ((int) (200 * (1 - t)) << 24));
                float rr = r.r * (0.7f + 0.5f * easeOutCubic(t));
                rect.set(X(r.x - rr), Y(r.y - rr * 0.8f), X(r.x + rr), Y(r.y + rr * 0.8f));
                c.drawOval(rect, stroke);
            }
            // 虫子：先画地上的，再画飞着的蝴蝶
            for (Bug b : bugs) if (b.on && b.kind != BUTTERFLY) drawBug(c, b);
            for (Bug b : bugs) if (b.on && b.kind == BUTTERFLY) drawButterfly(c, b);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(30 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
                }
            }
            if (state == PLAY || state == PAUSE) {
                for (int i = 0; i < (twoP ? 2 : 1); i++) drawSwatter(c, i);
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 60 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.65f ? 1 : 1 - (t - 0.65f) / 0.35f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        /** 盘子里的四样点心：食物条每少 25，就有一样慢慢缩小消失。 */
        private void drawFood(Canvas c) {
            float[][] pos = {{-52, -24}, {52, -26}, {-50, 34}, {54, 32}};
            for (int i = 0; i < 4; i++) {
                float amt = Math.max(0, Math.min(1, (shownFood - i * 25) / 25f));
                if (amt <= 0.01f) continue;
                float k = easeOutBack(Math.min(1, amt * 1.2f)) * (1 + 0.04f * (float) Math.sin(foodPulse * Math.PI * 3));
                c.save();
                c.translate(X(FOOD_X + pos[i][0]), Y(FOOD_Y + pos[i][1]));
                c.scale(s * k, s * k);
                switch (i) {
                    case 0: drawWatermelon(c); break;
                    case 1: drawCake(c); break;
                    case 2: drawSandwich(c); break;
                    default: drawStrawberries(c); break;
                }
                c.restore();
            }
        }

        private void drawWatermelon(Canvas c) {
            paint.setColor(Color.rgb(67, 160, 71));
            rect.set(-44, -44, 44, 44);
            c.drawArc(rect, 0, 180, true, paint);
            paint.setColor(Color.rgb(200, 230, 201));
            rect.set(-38, -38, 38, 38);
            c.drawArc(rect, 0, 180, true, paint);
            paint.setColor(Color.rgb(239, 83, 80));
            rect.set(-34, -34, 34, 34);
            c.drawArc(rect, 0, 180, true, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            for (int i = 0; i < 5; i++) {
                float a = (float) Math.toRadians(25 + i * 32);
                rect.set((float) Math.cos(a) * 20 - 3, (float) Math.sin(a) * 20 - 4, (float) Math.cos(a) * 20 + 3, (float) Math.sin(a) * 20 + 4);
                c.drawOval(rect, paint);
            }
        }

        private void drawCake(Canvas c) {
            paint.setColor(Color.rgb(255, 224, 178));
            rect.set(-36, -14, 36, 24); c.drawRoundRect(rect, 6, 6, paint);
            paint.setColor(Color.rgb(248, 187, 208));
            rect.set(-36, -2, 36, 6); c.drawRect(rect, paint);
            paint.setColor(Color.WHITE);
            rect.set(-38, -26, 38, -10); c.drawRoundRect(rect, 8, 8, paint);
            for (int i = -2; i <= 2; i++) c.drawCircle(i * 15, -10, 6, paint);
            paint.setColor(Color.rgb(229, 57, 53));
            c.drawCircle(0, -32, 10, paint);
            paint.setColor(Color.rgb(102, 187, 106));
            rect.set(-3, -46, 3, -38); c.drawRect(rect, paint);
        }

        private void drawSandwich(Canvas c) {
            path.reset();
            path.moveTo(-40, 24); path.lineTo(40, 24); path.lineTo(0, -34); path.close();
            paint.setColor(Color.rgb(215, 168, 110));
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(139, 195, 74));
            rect.set(-36, 12, 36, 20); c.drawRoundRect(rect, 4, 4, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            rect.set(-30, 4, 30, 11); c.drawRect(rect, paint);
            paint.setColor(Color.rgb(255, 236, 179));
            path.reset();
            path.moveTo(-28, 2); path.lineTo(28, 2); path.lineTo(0, -24); path.close();
            c.drawPath(path, paint);
        }

        private void drawStrawberries(Canvas c) {
            for (int i = -1; i <= 1; i += 2) {
                float x = i * 17, y = i * 4;
                paint.setColor(Color.rgb(229, 57, 53));
                path.reset();
                path.moveTo(x - 17, y - 8);
                path.quadTo(x - 18, y + 14, x, y + 24);
                path.quadTo(x + 18, y + 14, x + 17, y - 8);
                path.quadTo(x, y - 16, x - 17, y - 8);
                c.drawPath(path, paint);
                paint.setColor(Color.rgb(255, 235, 59));
                c.drawCircle(x - 6, y, 1.8f, paint); c.drawCircle(x + 6, y + 2, 1.8f, paint); c.drawCircle(x, y + 10, 1.8f, paint);
                paint.setColor(Color.rgb(67, 160, 71));
                rect.set(x - 12, y - 16, x + 12, y - 6); c.drawOval(rect, paint);
            }
        }

        // ---- 虫子：本地坐标朝 +x 方向，原点在身体中间

        private void drawBug(Canvas c, Bug b) {
            float sx = 1, sy = 1;
            if (b.sq < 0.4f) {   // 被拍：压扁一下再弹回来（不会扁掉）
                float p = b.sq / 0.4f;
                float q = (float) Math.sin(p * Math.PI * 2.5f) * (1 - p) * 0.3f;
                sx = 1 + q; sy = 1 - q;
            }
            float k = b.kind == ANT ? 0.85f : b.kind == BEETLE ? 1.1f : 1f;
            float ang = (float) Math.toDegrees(b.ang);
            if (b.st == DIZZY) ang += (float) Math.sin(b.stT * 12) * 18;   // 晕得左右晃
            float bob = b.st == EAT ? (float) Math.sin(b.t * 16) * 3 : 0;   // 吃东西时一点一点
            // 影子
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(X(b.x - 34 * k), Y(b.y - 18 * k + 14), X(b.x + 34 * k), Y(b.y + 18 * k + 14));
            c.drawOval(rect, paint);
            c.save();
            c.translate(X(b.x), Y(b.y));
            c.scale(s * k * sx, s * k * sy);
            c.rotate(ang);
            c.translate(bob, 0);
            float phase = b.walk * 0.12f;
            boolean dizzy = b.st == DIZZY || b.st == LEAVE;
            if (b.kind == ANT) drawAnt(c, phase, dizzy);
            else if (b.kind == BEETLE) drawBeetle(c, phase, dizzy, b.hits > 0);
            else drawLadybug(c, phase, dizzy, b.kind == GOLDEN);
            if (b.st == HAPPY) {   // 吃饱的虫子扛着一小块点心
                paint.setColor(Color.rgb(255, 224, 178));
                rect.set(-12, -12, 12, 12);
                c.drawRoundRect(rect, 4, 4, paint);
                paint.setColor(Color.rgb(248, 187, 208));
                rect.set(-12, -12, 12, -5);
                c.drawRoundRect(rect, 3, 3, paint);
            }
            c.restore();
            if (b.st == DIZZY || (b.st == LEAVE && b.stT < 1.2f)) {   // 头上转圈的星星
                float fade = b.st == DIZZY ? 1 : 1 - b.stT / 1.2f;
                for (int i = 0; i < 3; i++) {
                    double a = time * 6 + i * Math.PI * 2 / 3;
                    float px = b.x + (float) Math.cos(a) * 34 * k, py = b.y - 38 * k + (float) Math.sin(a) * 10;
                    text.setTextSize(28 * s);
                    text.setColor(Color.argb((int) (255 * fade), 255, 235, 59));
                    c.drawText("★", X(px), Y(py) + 9 * s, text);
                }
            }
            if (b.kind == GOLDEN && b.st == WALK) {   // 金瓢虫闪闪发光
                float a = 0.5f + 0.5f * (float) Math.sin(time * 8 + b.t);
                text.setTextSize(22 * s);
                text.setColor(Color.argb((int) (230 * a), 255, 255, 255));
                c.drawText("✦", X(b.x + 30), Y(b.y - 28), text);
            }
        }

        private void legs(Canvas c, float phase, float[] baseX, float spread, float len, int color) {
            stroke.setStrokeWidth(4);
            stroke.setColor(color);
            for (int side = -1; side <= 1; side += 2)
                for (int i = 0; i < baseX.length; i++) {
                    float sw = (float) Math.sin(phase + i * 2.1f + (side > 0 ? Math.PI : 0)) * 7;
                    float bx = baseX[i], by = side * spread;
                    c.drawLine(bx, by, bx + sw + (i - 1) * 5, by + side * len, stroke);
                }
        }

        private void eyes(Canvas c, float ex, float ey, float r, boolean dizzy) {
            for (int sd = -1; sd <= 1; sd += 2) {
                float y = sd * ey;
                if (dizzy) {
                    stroke.setStrokeWidth(3);
                    stroke.setColor(Color.WHITE);
                    c.drawLine(ex - r * 0.7f, y - r * 0.7f, ex + r * 0.7f, y + r * 0.7f, stroke);
                    c.drawLine(ex + r * 0.7f, y - r * 0.7f, ex - r * 0.7f, y + r * 0.7f, stroke);
                } else {
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex, y, r, paint);
                    paint.setColor(Color.rgb(33, 33, 33));
                    c.drawCircle(ex + r * 0.35f, y, r * 0.55f, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex + r * 0.5f, y - r * 0.25f, r * 0.2f, paint);
                }
            }
        }

        private void antennae(Canvas c, float x, float len, int color) {
            stroke.setStrokeWidth(3);
            stroke.setColor(color);
            paint.setColor(color);
            for (int sd = -1; sd <= 1; sd += 2) {
                c.drawLine(x, sd * 6, x + len, sd * (8 + len * 0.6f), stroke);
                c.drawCircle(x + len, sd * (8 + len * 0.6f), 3.5f, paint);
            }
        }

        private static final float[] LADY_LEGS = {-12, 0, 12};

        private void drawLadybug(Canvas c, float phase, boolean dizzy, boolean golden) {
            legs(c, phase, LADY_LEGS, 18, 17, Color.rgb(38, 50, 56));
            antennae(c, 34, 12, Color.rgb(38, 50, 56));
            paint.setColor(Color.rgb(38, 50, 56));
            c.drawCircle(26, 0, 16, paint);
            eyes(c, 32, 7, 6, dizzy);
            paint.setColor(Color.rgb(255, 138, 128));   // 腮红
            c.drawCircle(27, -13, 3, paint);
            c.drawCircle(27, 13, 3, paint);
            paint.setColor(golden ? Color.rgb(255, 193, 7) : Color.rgb(229, 57, 53));
            rect.set(-30, -27, 24, 27);
            c.drawOval(rect, paint);
            paint.setColor(golden ? Color.rgb(255, 143, 0) : Color.rgb(183, 28, 28));
            rect.set(-30, -1.5f, 22, 1.5f);
            c.drawRect(rect, paint);
            paint.setColor(golden ? Color.rgb(255, 111, 0) : Color.rgb(38, 50, 56));
            c.drawCircle(-12, -13, 6, paint); c.drawCircle(-12, 13, 6, paint);
            c.drawCircle(5, -15, 5, paint); c.drawCircle(5, 15, 5, paint);
            c.drawCircle(-24, -6, 3.5f, paint); c.drawCircle(-24, 6, 3.5f, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(-16, -23, 4, -15);
            c.drawOval(rect, paint);
        }

        private static final float[] ANT_LEGS = {-6, 0, 6};

        private void drawAnt(Canvas c, float phase, boolean dizzy) {
            int dark = Color.rgb(93, 64, 55), mid = Color.rgb(121, 85, 72);
            legs(c, phase * 1.4f, ANT_LEGS, 5, 22, dark);
            antennae(c, 26, 14, dark);
            paint.setColor(mid);
            rect.set(-38, -15, -8, 15); c.drawOval(rect, paint);
            paint.setColor(dark);
            rect.set(-11, -8, 8, 8); c.drawOval(rect, paint);
            paint.setColor(mid);
            c.drawCircle(19, 0, 13, paint);
            eyes(c, 23, 6, 5, dizzy);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(-30, -11, -18, -5); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(255, 138, 128));
            c.drawCircle(18, -10, 2.5f, paint);
            c.drawCircle(18, 10, 2.5f, paint);
        }

        private static final float[] BEETLE_LEGS = {-16, 0, 14};

        private void drawBeetle(Canvas c, float phase, boolean dizzy, boolean bumped) {
            int shell = bumped ? Color.rgb(121, 134, 203) : Color.rgb(57, 73, 171);
            legs(c, phase, BEETLE_LEGS, 22, 18, Color.rgb(26, 35, 126));
            paint.setColor(Color.rgb(26, 35, 126));
            path.reset();   // 小犄角，圆圆的
            path.moveTo(38, -5); path.quadTo(56, -4, 54, -16); path.quadTo(50, 4, 38, 5); path.close();
            c.drawPath(path, paint);
            c.drawCircle(30, 0, 17, paint);
            eyes(c, 34, 8, 6, dizzy);
            paint.setColor(shell);
            rect.set(-38, -30, 26, 30); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(26, 35, 126));
            rect.set(-38, -1.5f, 24, 1.5f); c.drawRect(rect, paint);
            paint.setColor(Color.argb(120, 197, 202, 233));
            rect.set(-22, -25, 6, -14); c.drawOval(rect, paint);
            rect.set(-22, 14, 6, 25); c.drawOval(rect, paint);
            if (bumped) {   // 被拍过一下：冒一滴汗
                paint.setColor(Color.rgb(129, 212, 250));
                c.drawCircle(-2, -38, 5, paint);
            }
        }

        private void drawButterfly(Canvas c, Bug b) {
            float flap = 0.3f + 0.7f * Math.abs((float) Math.sin(b.t * (b.st == FLEE ? 22 : 9)));
            int wing = b.wob < 0.5f ? Color.rgb(244, 143, 177) : Color.rgb(255, 202, 40);
            int wing2 = b.wob < 0.5f ? Color.rgb(206, 147, 216) : Color.rgb(255, 167, 38);
            c.save();
            c.translate(X(b.x), Y(b.y));
            c.scale(s, s);
            c.rotate(b.dir * 8);
            for (int sd = -1; sd <= 1; sd += 2) {
                c.save();
                c.scale(flap, 1);
                paint.setColor(wing);
                rect.set(sd > 0 ? 2 : -46, -40, sd > 0 ? 46 : -2, 4); c.drawOval(rect, paint);
                paint.setColor(wing2);
                rect.set(sd > 0 ? 2 : -34, -2, sd > 0 ? 34 : -2, 30); c.drawOval(rect, paint);
                paint.setColor(Color.argb(200, 255, 255, 255));
                c.drawCircle(sd * 24, -20, 6, paint);
                c.drawCircle(sd * 16, 14, 4, paint);
                c.restore();
            }
            paint.setColor(Color.rgb(78, 52, 46));
            rect.set(-5, -22, 5, 26); c.drawRoundRect(rect, 5, 5, paint);
            c.drawCircle(0, -26, 8, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-3, -27, 2.5f, paint); c.drawCircle(3, -27, 2.5f, paint);
            stroke.setStrokeWidth(2.5f);
            stroke.setColor(Color.rgb(78, 52, 46));
            c.drawLine(-3, -32, -12, -46, stroke);
            c.drawLine(3, -32, 12, -46, stroke);
            c.restore();
        }

        /** 软软的网拍：带个笑脸；地上的圈是它会拍到的范围。 */
        private void drawSwatter(Canvas c, int who) {
            Pl p = pls[who];
            int col = who == 0 ? P1_COLOR : P2_COLOR;
            float k = baby ? 1.35f : 1f;
            // 地上的目标圈
            stroke.setStrokeWidth(4 * s);
            stroke.setColor((col & 0x00FFFFFF) | ((int) (110 + 40 * Math.sin(time * 5)) << 24));
            rect.set(X(p.x - swatR), Y(p.y - swatR * 0.8f), X(p.x + swatR), Y(p.y + swatR * 0.8f));
            c.drawOval(rect, stroke);
            // 拍子抬起的高度：拍下去越来越快，抬起来带一点回弹
            float lift;
            if (p.swatT < 0.07f) lift = 1 - easeInCubic(p.swatT / 0.07f);
            else if (p.swatT < 0.4f) lift = easeOutBack((p.swatT - 0.07f) / 0.33f);
            else lift = 1 + 0.06f * (float) Math.sin(time * 3 + who);
            float hx = p.x - 0 * lift, hy = p.y - 46 * lift;
            // 影子：抬得越高越小越淡
            paint.setColor(Color.argb((int) (80 - 35 * Math.min(1, lift)), 0, 0, 0));
            float sr = (70 - 14 * Math.min(1, lift)) * k;
            rect.set(X(p.x - sr), Y(p.y - sr * 0.55f), X(p.x + sr), Y(p.y + sr * 0.55f));
            c.drawOval(rect, paint);
            // 拍到地上那一下压扁再弹回
            float sq = 0;
            if (p.sqT >= 0.07f && p.sqT < 0.4f) { float q = (p.sqT - 0.07f) / 0.33f; sq = (float) Math.sin(q * Math.PI * 2.5f) * (1 - q) * 0.18f; }
            c.save();
            c.translate(X(hx), Y(hy));
            c.scale(s * k * (1 + sq), s * k * (1 - sq));
            c.rotate(-12 + 10 * (1 - Math.min(1, lift)));
            // 把手
            stroke.setStrokeWidth(16);
            stroke.setColor(Color.rgb(141, 110, 99));
            c.drawLine(40, 50, 140, 170, stroke);
            stroke.setStrokeWidth(10);
            stroke.setColor(Color.rgb(188, 170, 164));
            c.drawLine(44, 54, 136, 164, stroke);
            paint.setColor(col);
            c.drawCircle(144, 174, 14, paint);
            // 拍面
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-68, -62, 76, 76); c.drawRoundRect(rect, 40, 40, paint);
            paint.setColor(col);
            rect.set(-72, -72, 72, 72); c.drawRoundRect(rect, 40, 40, paint);
            paint.setColor(lighten(col));
            rect.set(-60, -60, 60, 60); c.drawRoundRect(rect, 32, 32, paint);
            stroke.setStrokeWidth(3);
            stroke.setColor(Color.argb(110, 255, 255, 255));
            for (int g = -40; g <= 40; g += 20) {
                c.drawLine(g, -56, g, 56, stroke);
                c.drawLine(-56, g, 56, g, stroke);
            }
            // 笑脸
            paint.setColor(Color.rgb(46, 46, 46));
            c.drawCircle(-18, -10, 6, paint);
            c.drawCircle(18, -10, 6, paint);
            paint.setColor(Color.rgb(255, 171, 145));
            c.drawCircle(-32, 6, 7, paint);
            c.drawCircle(32, 6, 7, paint);
            stroke.setStrokeWidth(5);
            stroke.setColor(Color.rgb(46, 46, 46));
            rect.set(-16, -2, 16, 22);
            c.drawArc(rect, 20, 140, false, stroke);
            c.restore();
            if (twoP) {   // 1P / 2P 小标签
                float ly = hy - 96 * k;
                text.setTextSize(30 * s);
                float tw = text.measureText(who == 0 ? "1P" : "2P") + 24 * s;
                paint.setColor(col);
                rect.set(X(hx) - tw / 2, Y(ly - 20), X(hx) + tw / 2, Y(ly + 20));
                c.drawRoundRect(rect, 20 * s, 20 * s, paint);
                text.setColor(Color.WHITE);
                c.drawText(who == 0 ? "1P" : "2P", X(hx), Y(ly + 10), text);
            }
        }

        private static int lighten(int c) {
            int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
            r += (255 - r) * 3 / 10; g += (255 - g) * 3 / 10; b += (255 - b) * 3 / 10;
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(100, 0, 0, 0));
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
            float size = h * 0.036f, cy = h * 0.06f, left = w * 0.025f, right = w * 0.975f, gap = size * 0.5f;
            // 左边：1P 分数（单人时另外显示最高分）
            Pl p1 = pls[0];
            String a = (twoP ? "1P " : "得分 ") + Math.round(p1.shownScore);
            float wa = Math.max(pw(twoP ? "1P 8888" : "得分 8888", size), pw(a, size));
            pill(c, left + wa / 2, cy, a, size, twoP ? Color.rgb(165, 214, 167) : Color.WHITE, 1 + 0.08f * (float) Math.sin(p1.pulse * Math.PI), wa);
            float x = left + wa + gap;
            if (!twoP) {
                String b = "最高 " + best;
                float wb = Math.max(pw("最高 8888", size), pw(b, size));
                pill(c, x + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            }
            comboPill(c, p1, left, cy + size * 1.9f, size * 0.85f);
            // 右边：倒计时，双人时 2P 分数在它左边
            int sec = (int) Math.ceil(timeLeft);
            boolean hurry = sec <= 10 && state == PLAY;
            String ts = "⏱ " + sec + " 秒";
            float wt = Math.max(pw("⏱ 88 秒", size), pw(ts, size));
            pill(c, right - wt / 2, cy, ts, size, hurry ? Color.rgb(255, 138, 128) : Color.WHITE, 1 + 0.2f * (float) Math.sin(timePulse * Math.PI), wt);
            if (twoP) {
                Pl p2 = pls[1];
                String b2 = "2P " + Math.round(p2.shownScore);
                float w2 = Math.max(pw("2P 8888", size), pw(b2, size));
                float x2 = right - wt - gap - w2 / 2;
                pill(c, x2, cy, b2, size, Color.rgb(144, 202, 249), 1 + 0.08f * (float) Math.sin(p2.pulse * Math.PI), w2);
                comboPill(c, p2, x2 - w2 / 2, cy + size * 1.9f, size * 0.85f);
            }
            // 中间：点心还剩多少（固定宽度）
            float fw = w * 0.24f, fh = size * 1.7f, fx = w / 2f - fw / 2, k = 1 + 0.06f * (float) Math.sin(foodPulse * Math.PI);
            c.save();
            c.scale(k, k, w / 2f, cy);
            paint.setColor(Color.argb(100, 0, 0, 0));
            rect.set(fx, cy - fh / 2, fx + fw, cy + fh / 2);
            c.drawRoundRect(rect, fh / 2, fh / 2, paint);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(Color.WHITE);
            c.drawText("🍉", fx + size * 0.5f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            float bx = fx + size * 2f, bw = fw - size * 2.6f, bh = fh * 0.38f;
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(bx, cy - bh / 2, bx + bw, cy + bh / 2);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            float f = Math.max(0, Math.min(1, shownFood / 100f));
            paint.setColor(f > 0.5f ? Color.rgb(156, 204, 101) : f > 0.25f ? Color.rgb(255, 202, 40) : Color.rgb(255, 112, 67));
            rect.set(bx, cy - bh / 2, bx + bw * f, cy + bh / 2);
            if (f > 0.01f) c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            c.restore();
            if (baby) {   // 宝宝模式标记：左下角，固定宽度
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, h - size * 1.4f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void comboPill(Canvas c, Pl p, float leftX, float cy, float size) {
            if (p.combo < 2) return;
            int mult = p.combo >= 10 ? 3 : p.combo >= 5 ? 2 : 1;
            String cs = "连击 " + p.combo + (mult > 1 ? " ×" + mult : "");
            float wc = Math.max(pw("连击 88 ×8", size), pw(cs, size));
            pill(c, leftX + wc / 2, cy, cs, size, Color.rgb(255, 167, 38), 1 + 0.2f * (float) Math.sin(p.comboPulse * Math.PI), wc);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.56f, ch = h * 0.6f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 40, 62, 30));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            if (state == TITLE || state == OVER) {
                String title, sub, l1;
                int tc;
                if (state == TITLE) {
                    title = "拍虫子"; tc = Color.rgb(178, 255, 89);
                    sub = "小虫子要偷吃点心啦！";
                    l1 = baby ? "方向键移动拍子，OK 拍　蝴蝶是好朋友，别拍哦"
                            : "瓢虫 +10 · 蚂蚁 +15 · 甲虫拍两下 +30 · 金瓢虫 +50 加 3 秒";
                } else if (twoP) {
                    int a = pls[0].score, b = pls[1].score;
                    title = a == b ? "平手，都很棒！" : (a > b ? "1P 赢啦！" : "2P 赢啦！");
                    tc = a == b ? Color.WHITE : (a > b ? Color.rgb(165, 214, 167) : Color.rgb(144, 202, 249));
                    sub = "1P " + a + " 分 · 2P " + b + " 分";
                    l1 = foodGone ? "点心被吃光啦，下次一起守住它！" : "拍晕 1P " + pls[0].bonks + " 只 · 2P " + pls[1].bonks + " 只";
                } else {
                    Pl p = pls[0];
                    title = foodGone ? "差一点点！" : "时间到，真棒！"; tc = Color.WHITE;
                    sub = p.score + " 分" + (newRecord ? " · 新纪录！" : "");
                    l1 = (foodGone ? "小虫子吃饱啦 · " : "") + "拍晕 " + p.bonks + " 只 · 最多连击 " + p.bestCombo;
                }
                text.setColor(tc);
                text.setTextSize(h * 0.085f);
                c.drawText(title, cx, y + ch * 0.18f, text);
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(h * (state == OVER ? 0.055f : 0.042f));
                c.drawText(sub, cx, y + ch * 0.32f, text);
                text.setTextSize(h * 0.03f);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText(l1, cx, y + ch * 0.43f, text);
                // 人数：◀ ▶ 选
                float my = y + ch * 0.57f;
                String[] ms = {"一个人", "两个人"};
                for (int i = 0; i < 2; i++) {
                    float mx = cx + (i == 0 ? -1 : 1) * cw * 0.17f;
                    boolean on = i == players - 1;
                    float pwm = cw * 0.28f, phm = h * 0.075f;
                    float kk = on ? 1 + 0.03f * (float) Math.sin(time * 5) : 0.9f;
                    c.save();
                    c.scale(kk, kk, mx, my);
                    paint.setColor(on ? Color.rgb(255, 213, 79) : Color.argb(60, 255, 255, 255));
                    rect.set(mx - pwm / 2, my - phm / 2, mx + pwm / 2, my + phm / 2);
                    c.drawRoundRect(rect, phm / 2, phm / 2, paint);
                    text.setTextSize(h * 0.038f);
                    text.setColor(on ? Color.rgb(50, 40, 10) : Color.argb(200, 255, 255, 255));
                    c.drawText(ms[i], mx, my + h * 0.013f, text);
                    c.restore();
                }
                text.setTextSize(h * 0.027f);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText(players == 2 ? "遥控器是 1P（绿拍子），手柄是 2P（蓝拍子）" : "◀ ▶ 选人数", cx, y + ch * 0.67f, text);
                c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.75f, text);
                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.045f);
                c.drawText(state == TITLE ? "按 OK 键开始" : "按 OK 键再玩一次", cx, y + ch * 0.9f, text);
            } else {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(h * 0.09f);
                c.drawText("暂停", cx, y + ch * 0.22f, text);
                text.setTextSize(h * 0.04f);
                c.drawText((twoP ? "1P " + pls[0].score + " · 2P " + pls[1].score : "得分 " + pls[0].score) + " · 还剩 " + (int) Math.ceil(timeLeft) + " 秒", cx, y + ch * 0.38f, text);
                text.setTextSize(h * 0.03f);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("◀ 重新开始　　再按 返回 退出", cx, y + ch * 0.52f, text);
                c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.64f, text);
                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.045f);
                c.drawText("按 OK 键继续", cx, y + ch * 0.85f, text);
            }
            c.restore();
        }

        // ------------------------------------------------------------ 背景（只画一次，存成位图）

        private void buildBackground(int w, int h) {
            if (bg != null) { bg.recycle(); bg = null; }
            bgW = w; bgH = h;
            try {
                bg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            } catch (OutOfMemoryError e) {
                bg = null;
                return;
            }
            Canvas c = new Canvas(bg);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            // 草地
            p.setColor(Color.WHITE);
            p.setShader(new LinearGradient(0, 0, 0, h, Color.rgb(174, 213, 129), Color.rgb(104, 159, 56), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            Random r = new Random(9);
            // 草叶
            Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
            st.setStyle(Paint.Style.STROKE);
            st.setStrokeCap(Paint.Cap.ROUND);
            st.setStrokeWidth(3 * s);
            st.setColor(Color.argb(90, 51, 105, 30));
            for (int i = 0; i < 160; i++) {
                float gx = r.nextFloat() * W, gy = r.nextFloat() * H;
                c.drawLine(X(gx), Y(gy), X(gx - 4), Y(gy - 14), st);
                c.drawLine(X(gx + 5), Y(gy), X(gx + 8), Y(gy - 12), st);
            }
            // 小花
            int[] cols = {Color.rgb(255, 245, 157), Color.WHITE, Color.rgb(248, 187, 208)};
            for (int i = 0; i < 34; i++) {
                float fx = r.nextFloat() * W, fy = r.nextFloat() * H;
                if (fx > 230 && fx < 1370 && fy > 140 && fy < 860) continue;   // 野餐布上没有花
                p.setColor(cols[i % 3]);
                for (int k = 0; k < 5; k++) {
                    double a = k * Math.PI * 2 / 5;
                    c.drawCircle(X(fx + (float) Math.cos(a) * 7), Y(fy + (float) Math.sin(a) * 7), 5.5f * s, p);
                }
                p.setColor(Color.rgb(255, 193, 7));
                c.drawCircle(X(fx), Y(fy), 4 * s, p);
            }
            // 野餐布：白底 + 两个方向的半透明红条 = 格子
            float bl = 270, bt = 160, br = 1330, bb = 850;
            p.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(bl + 10), Y(bt + 14), X(br + 10), Y(bb + 14));
            c.drawRoundRect(rect, 26 * s, 26 * s, p);
            p.setColor(Color.rgb(255, 253, 248));
            rect.set(X(bl), Y(bt), X(br), Y(bb));
            c.drawRoundRect(rect, 26 * s, 26 * s, p);
            c.save();
            c.clipRect(rect);
            p.setColor(Color.argb(85, 229, 57, 53));
            for (float gx = bl; gx < br; gx += 76) c.drawRect(X(gx), Y(bt), X(gx + 38), Y(bb), p);
            for (float gy = bt; gy < bb; gy += 76) c.drawRect(X(bl), Y(gy), X(br), Y(gy + 38), p);
            c.restore();
            // 盘子
            p.setColor(Color.argb(50, 0, 0, 0));
            rect.set(X(FOOD_X - 150), Y(FOOD_Y - 88), X(FOOD_X + 158), Y(FOOD_Y + 108));
            c.drawOval(rect, p);
            p.setColor(Color.rgb(236, 239, 241));
            rect.set(X(FOOD_X - 155), Y(FOOD_Y - 98), X(FOOD_X + 155), Y(FOOD_Y + 98));
            c.drawOval(rect, p);
            p.setColor(Color.WHITE);
            rect.set(X(FOOD_X - 128), Y(FOOD_Y - 78), X(FOOD_X + 128), Y(FOOD_Y + 78));
            c.drawOval(rect, p);
            // 野餐篮和果汁杯（装饰）
            float kx = 1190, ky = 250;
            p.setColor(Color.rgb(141, 110, 99));
            st.setStrokeWidth(10 * s);
            st.setColor(Color.rgb(141, 110, 99));
            rect.set(X(kx - 60), Y(ky - 80), X(kx + 60), Y(ky + 20));
            c.drawArc(rect, 180, 180, false, st);
            p.setColor(Color.rgb(188, 143, 98));
            rect.set(X(kx - 80), Y(ky - 30), X(kx + 80), Y(ky + 50));
            c.drawRoundRect(rect, 14 * s, 14 * s, p);
            st.setStrokeWidth(3 * s);
            st.setColor(Color.argb(120, 121, 85, 72));
            for (float gy = ky - 14; gy < ky + 48; gy += 14) c.drawLine(X(kx - 76), Y(gy), X(kx + 76), Y(gy), st);
            p.setColor(Color.rgb(255, 205, 210));
            rect.set(X(kx - 84), Y(ky - 36), X(kx + 84), Y(ky - 22));
            c.drawRoundRect(rect, 7 * s, 7 * s, p);
            float jx = 400, jy = 260;
            p.setColor(Color.argb(200, 255, 183, 77));
            rect.set(X(jx - 26), Y(jy - 40), X(jx + 26), Y(jy + 34));
            c.drawRoundRect(rect, 10 * s, 10 * s, p);
            p.setColor(Color.argb(140, 255, 255, 255));
            rect.set(X(jx - 18), Y(jy - 32), X(jx - 8), Y(jy + 20));
            c.drawRoundRect(rect, 5 * s, 5 * s, p);
            st.setStrokeWidth(5 * s);
            st.setColor(Color.rgb(239, 83, 80));
            c.drawLine(X(jx + 8), Y(jy - 40), X(jx + 20), Y(jy - 70), st);
        }
    }
}
