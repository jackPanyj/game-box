package com.jack.tvballoon;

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
 * 打气球：游乐场飞镖摊。气球从柜台后面摇摇摆摆往上飘，方向键移动准星（按住加速、松开滑一下停住），OK 扔飞镖。
 * 普通气球 +10，金气球 +50，冰冻气球让所有气球定住 3 秒，彩虹气球把满屏气球一起扎破。
 * 每局 60 秒，中间有两段“只打某种颜色”的挑战：打对颜色双倍分，打错不得分。连续扎中有连击加成。
 * 双人：遥控器是 1P（红准星），手柄是 2P（蓝准星），同一面墙比谁扎得多。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：气球又大又慢、数量少，扔偏了不断连击，最高分单独记。
 */
public class BalloonActivity extends Activity {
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
        private static final float W = 1600, H = 900, GAME_TIME = 60, AWNING = 120;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int NORMAL = 0, GOLD = 1, FREEZE = 2, RAINBOW = 3;
        private static final int[] BCOL = {Color.rgb(239, 83, 80), Color.rgb(255, 213, 79), Color.rgb(66, 165, 245),
                Color.rgb(102, 187, 106), Color.rgb(171, 71, 188), Color.rgb(255, 152, 0)};
        private static final String[] BNAME = {"红色", "黄色", "蓝色", "绿色", "紫色", "橙色"};
        private static final int[] RAINBOW_COLS = {Color.rgb(239, 83, 80), Color.rgb(255, 152, 0), Color.rgb(255, 235, 59),
                Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
        private static final int[] PCOL = {Color.rgb(255, 82, 82), Color.rgb(68, 138, 255)};
        private static final float[][] TARGET_WINDOWS = {{15, 27}, {38, 50}};

        static final class Balloon { float x0, y, vy, r, ph, amp, freq, age, popT, chain; int kind, col, by; boolean alive, chained; }
        static final class Aim { float x, y, vx, vy, cd, pulse; final boolean[] held = new boolean[4]; int score, combo, bestCombo, hits, throwsN; float shown, scorePulse, comboPulse; }
        static final class Dart { float sx, sy, tx, ty, t, stuck; int who; boolean done, hit; float wob; }
        static final class Bit { float x, y, vx, vy, life, max, size, rot, vr; int color; int type; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Balloon> balloons = new ArrayList<>(), freeBalloons = new ArrayList<>();
        private final ArrayList<Dart> darts = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), freeBits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Aim[] aims = {new Aim(), new Aim()};
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, twoP;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, titleSel, best, lastTick, target = -1, targetIdx = -1;
        private float timeLeft = GAME_TIME, elapsed, spawnT, time, cardT, timePulse;
        private float freezeT, freezeAmt, bannerT = 9, flash;
        private String banner = "";
        private int bannerCol = Color.WHITE;
        private Shader wall, counter;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("balloon", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            emo.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            for (Balloon b : balloons) freeBalloons.add(b);
            balloons.clear(); darts.clear(); pops.clear();
            for (Bit b : bits) freeBits.add(b);
            bits.clear();
            for (int i = 0; i < 2; i++) {
                Aim a = aims[i];
                a.x = twoP ? (i == 0 ? 560 : 1040) : 800; a.y = 480; a.vx = a.vy = 0; a.cd = 0;
                a.score = 0; a.combo = 0; a.bestCombo = 0; a.hits = 0; a.throwsN = 0; a.shown = 0;
                for (int d = 0; d < 4; d++) a.held[d] = false;
            }
            timeLeft = GAME_TIME; elapsed = 0; spawnT = 0.3f; lastTick = 11; newRecord = false;
            target = -1; targetIdx = -1; freezeT = 0; freezeAmt = 0; bannerT = 9;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            // 开局先放几只，屏幕不空
            for (int i = 0; i < (baby ? 3 : 5); i++) { Balloon b = spawn(); if (b != null) { b.y = 520 + i * 90; b.age = 1; } }
        }

        private void gameOver() {
            state = OVER; cardT = -0.3f; freezeT = 0;
            for (int i = 0; i < 2; i++) for (int d = 0; d < 4; d++) aims[i].held[d] = false;
            if (!twoP && aims[0].score > best) { best = aims[0].score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            for (int i = 0; i < 2; i++) for (int d = 0; d < 4; d++) aims[i].held[d] = false;
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                for (int i = 0; i < 2; i++) for (int d = 0; d < 4; d++) aims[i].held[d] = false;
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

        private static int dirOf(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: return 3;
            }
            return -1;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PLAY) {
                int who = twoP && pad ? 1 : 0;
                int d = dirOf(k);
                if (d >= 0) { aims[who].held[d] = true; return true; }
                if (isOk(k)) { if (repeat == 0) throwDart(who); return true; }
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.3f)) { twoP = titleSel == 1; newGame(); }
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
                    if (state == TITLE || state == OVER) { titleSel = 1 - titleSel; sound(Sfx.CLICK); }
                    else if (state == PAUSE && k == KeyEvent.KEYCODE_DPAD_LEFT) newGame();
                    return true;
            }
            return false;
        }

        boolean keyUp(int k, boolean pad) {
            int d = dirOf(k);
            if (d < 0) return false;
            int who = twoP && pad ? 1 : 0;
            aims[who].held[d] = false;
            return true;
        }

        private float throwX(int who) { return twoP ? (who == 0 ? 560 : 1040) : 800; }

        private void throwDart(int who) {
            Aim a = aims[who];
            if (a.cd > 0) return;
            a.cd = 0.22f; a.pulse = 1; a.throwsN++;
            Dart d = new Dart();
            d.sx = throwX(who); d.sy = 960; d.tx = a.x; d.ty = a.y; d.t = 0; d.who = who;
            darts.add(d);
            sound(Sfx.THROW);
        }

        /** 飞镖到了：看准星底下有没有气球（挑离准星最近的那只）。 */
        private void land(Dart d) {
            Balloon hit = null;
            float bestD = 1.0f;
            float grace = baby ? 1.25f : 1.0f;
            for (Balloon b : balloons) {
                if (!b.alive || b.popT >= 0) continue;
                float bx = bx(b), k = easeOutBack(Math.min(1, b.age / 0.35f));
                float rx = b.r * k * grace, ry = b.r * 1.18f * k * grace;
                float dx = (d.tx - bx) / rx, dy = (d.ty - b.y) / ry;
                float dd = dx * dx + dy * dy;
                if (dd < bestD) { bestD = dd; hit = b; }
            }
            Aim a = aims[d.who];
            if (hit == null) {
                d.done = true; d.hit = false; d.stuck = 1.2f; d.wob = 1;
                if (!baby) a.combo = 0;
                sound(Sfx.MISS);
                return;
            }
            d.done = true; d.hit = true; d.stuck = 0;
            a.hits++;
            popBalloon(hit, d.who, false);
        }

        private void popBalloon(Balloon b, int who, boolean chain) {
            b.popT = 0; b.by = who;
            float x = bx(b);
            int col = b.kind == GOLD ? Color.rgb(255, 202, 40) : b.kind == FREEZE ? Color.rgb(179, 229, 252) : b.kind == RAINBOW ? RAINBOW_COLS[random.nextInt(6)] : BCOL[b.col];
            shreds(x, b.y, b.kind == RAINBOW ? -1 : col, chain ? 6 : 12);
            Aim a = aims[who];
            if (chain) {   // 彩虹炸开带走的气球：每只 10 分，不算连击
                a.score += 10; a.scorePulse = 1;
                pop(x, b.y - 30, "+10", Color.WHITE, 40);
                return;
            }
            int base;
            if (b.kind == GOLD) { base = 50; sound(Sfx.GOLD); sparkle(x, b.y, 16); }
            else if (b.kind == FREEZE) { base = 20; freezeT = 3.2f; sound(Sfx.FREEZE); showBanner("冻住啦！", Color.rgb(179, 229, 252)); }
            else if (b.kind == RAINBOW) {
                base = 20; sound(Sfx.RAINBOW); flash = 1;
                showBanner("彩虹大爆炸！", Color.rgb(255, 241, 118));
                for (Balloon o : balloons) {
                    if (o == b || !o.alive || o.popT >= 0 || o.chained) continue;
                    float dx = bx(o) - x, dy = o.y - b.y;
                    o.chained = true; o.chain = 0.08f + (float) Math.sqrt(dx * dx + dy * dy) / 1600f; o.by = who;
                }
            } else if (target >= 0 && b.col != target) {
                // 颜色挑战里打错颜色：不得分，宝宝模式也不断连击
                if (!baby) a.combo = 0;
                pop(x, b.y - 40, "要打" + BNAME[target] + "哦", Color.WHITE, 40);
                sound(Sfx.WRONG);
                return;
            } else { base = target >= 0 ? 20 : 10; sound(Sfx.POP); }
            a.combo++;
            a.bestCombo = Math.max(a.bestCombo, a.combo);
            int mult = a.combo >= 10 ? 3 : a.combo >= 5 ? 2 : 1;
            a.score += base * mult; a.scorePulse = 1;
            int pc = b.kind == GOLD ? Color.rgb(255, 213, 79) : twoP ? PCOL[who] : Color.rgb(178, 255, 89);
            pop(x, b.y - 40, "+" + base * mult + (mult > 1 ? " ×" + mult : ""), pc, b.kind == GOLD ? 60 : 50);
            if (a.combo % 5 == 0) {
                a.comboPulse = 1;
                pop(twoP ? (who == 0 ? 400 : 1200) : 800, 260, a.combo + " 连击！", Color.rgb(255, 167, 38), 66);
                sound(Sfx.COMBO);
            }
        }

        private void showBanner(String str, int col) { banner = str; bannerCol = col; bannerT = 0; }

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

        private float bx(Balloon b) {
            return b.x0 + (float) Math.sin(b.ph) * b.amp;
        }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.38f);
            timePulse = Math.max(0, timePulse - dt * 3);
            flash = Math.max(0, flash - dt * 2.5f);
            bannerT += dt;
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                b.vy += (b.type == 0 ? 900 : 200) * dt; b.vx *= (1 - dt * 2);
                if (b.life <= 0) { bits.remove(i); freeBits.add(b); }
            }
            for (int i = 0; i < 2; i++) {
                Aim a = aims[i];
                a.pulse = Math.max(0, a.pulse - dt * 4);
                a.scorePulse = Math.max(0, a.scorePulse - dt * 4);
                a.comboPulse = Math.max(0, a.comboPulse - dt * 3);
                a.shown += (a.score - a.shown) * Math.min(1, dt * 10);
                if (Math.abs(a.score - a.shown) < 0.5f) a.shown = a.score;
            }
            freezeAmt += ((freezeT > 0 && state != TITLE ? 1 : 0) - freezeAmt) * Math.min(1, dt * 6);
            if (state == TITLE) { titleBalloons(dt); return; }
            if (state != PLAY) return;

            // 准星：按住加速，松开滑一小段停下（速度缓动）
            float maxV = baby ? 680 : 900;
            for (int i = 0; i < (twoP ? 2 : 1); i++) {
                Aim a = aims[i];
                a.cd = Math.max(0, a.cd - dt);
                float ix = (a.held[1] ? 1 : 0) - (a.held[3] ? 1 : 0), iy = (a.held[2] ? 1 : 0) - (a.held[0] ? 1 : 0);
                if (ix != 0 && iy != 0) { ix *= 0.7071f; iy *= 0.7071f; }
                float kx = ix != 0 ? 7 : 9, ky = iy != 0 ? 7 : 9;
                a.vx += (ix * maxV - a.vx) * Math.min(1, dt * kx);
                a.vy += (iy * maxV - a.vy) * Math.min(1, dt * ky);
                a.x += a.vx * dt; a.y += a.vy * dt;
                if (a.x < 50) { a.x = 50; a.vx = 0; } if (a.x > W - 50) { a.x = W - 50; a.vx = 0; }
                if (a.y < AWNING + 40) { a.y = AWNING + 40; a.vy = 0; } if (a.y > 790) { a.y = 790; a.vy = 0; }
            }
            // 飞镖
            float flight = baby ? 0.24f : 0.2f;
            for (int i = darts.size() - 1; i >= 0; i--) {
                Dart d = darts.get(i);
                if (!d.done) {
                    d.t += dt;
                    if (d.t >= flight) { d.t = flight; land(d); }
                } else {
                    d.wob = Math.max(0, d.wob - dt * 3);
                    d.stuck -= dt;
                    if (d.stuck <= 0) darts.remove(i);
                }
            }

            elapsed += dt;
            timeLeft -= dt;
            int sec = (int) Math.ceil(timeLeft);
            if (sec <= 10 && sec < lastTick && sec > 0) { lastTick = sec; timePulse = 1; sound(Sfx.TICK); }
            if (sec > 10) lastTick = 11;
            if (timeLeft <= 0) { timeLeft = 0; gameOver(); return; }

            // 颜色挑战
            int win = -1;
            for (int i = 0; i < TARGET_WINDOWS.length; i++) if (elapsed >= TARGET_WINDOWS[i][0] && elapsed < TARGET_WINDOWS[i][1]) win = i;
            if (win != targetIdx) {
                targetIdx = win;
                if (win >= 0) {
                    target = random.nextInt(6);
                    showBanner("只打" + BNAME[target] + "！", BCOL[target]);
                    sound(Sfx.TARGET);
                } else if (target >= 0) {
                    target = -1;
                    showBanner("随便打！", Color.WHITE);
                }
            }

            // 冰冻：速度慢慢停下，再慢慢恢复
            freezeT = Math.max(0, freezeT - dt);
            float speedK = 1 - freezeAmt * 0.95f;
            for (int i = balloons.size() - 1; i >= 0; i--) {
                Balloon b = balloons.get(i);
                b.age += dt;
                if (b.popT >= 0) {
                    b.popT += dt;
                    if (b.popT > 0.22f) { balloons.remove(i); freeBalloons.add(b); }
                    continue;
                }
                if (b.chained) {
                    b.chain -= dt;
                    if (b.chain <= 0) { b.chained = false; popBalloon(b, b.by, true); if (soundOn) sound(Sfx.POP); continue; }
                }
                b.y -= b.vy * dt * speedK;
                b.ph += b.freq * dt * speedK;
                if (b.y + b.r * 1.2f < AWNING - 10) { balloons.remove(i); freeBalloons.add(b); }
            }
            spawnT -= dt;
            int alive = 0;
            for (Balloon b : balloons) if (b.popT < 0) alive++;
            int maxAlive = baby ? 7 : Math.min(15, 9 + (int) (elapsed / 10));
            if (spawnT <= 0 && alive < maxAlive) {
                spawnT = baby ? 0.95f + random.nextFloat() * 0.5f : Math.max(0.3f, 0.6f - elapsed * 0.005f) * (0.7f + random.nextFloat() * 0.6f);
                spawn();
            }
        }

        private void titleBalloons(float dt) {
            for (int i = balloons.size() - 1; i >= 0; i--) {
                Balloon b = balloons.get(i);
                b.age += dt; b.y -= b.vy * dt; b.ph += b.freq * dt;
                if (b.y + b.r * 1.2f < -20) { balloons.remove(i); freeBalloons.add(b); }
            }
            spawnT -= dt;
            if (spawnT <= 0 && balloons.size() < 12) { spawnT = 0.7f; Balloon b = spawn(); if (b != null) b.y = 960; }
        }

        private Balloon spawn() {
            Balloon b = freeBalloons.isEmpty() ? new Balloon() : freeBalloons.remove(freeBalloons.size() - 1);
            b.alive = true; b.popT = -1; b.age = 0; b.chained = false; b.chain = 0;
            b.r = baby ? 82 + random.nextFloat() * 10 : 50 + random.nextFloat() * 12;
            b.x0 = 120 + random.nextFloat() * (W - 240);
            b.y = 900 + b.r * 1.3f;
            b.vy = baby ? 46 + random.nextFloat() * 22 : 82 + random.nextFloat() * 50 + elapsed * 1.1f;
            b.amp = 18 + random.nextFloat() * 30;
            b.freq = 1.2f + random.nextFloat() * 1.2f;
            b.ph = random.nextFloat() * 6.28f;
            float r = random.nextFloat();
            b.kind = NORMAL;
            if (state == PLAY) {
                if (r < 0.06f) b.kind = GOLD;
                else if (r < 0.11f && freezeT <= 0 && elapsed > 6) b.kind = FREEZE;
                else if (r < 0.15f && elapsed > 10) b.kind = RAINBOW;
            }
            b.col = target >= 0 && random.nextFloat() < 0.45f ? target : random.nextInt(6);
            balloons.add(b);
            return b;
        }

        private Bit bit() {
            Bit b = freeBits.isEmpty() ? new Bit() : freeBits.remove(freeBits.size() - 1);
            bits.add(b);
            return b;
        }

        private void shreds(float x, float y, int color, int n) {
            for (int i = 0; i < n && bits.size() < 240; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 200 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 120;
                b.max = b.life = 0.45f + random.nextFloat() * 0.3f; b.size = 12 + random.nextFloat() * 10;
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 900; b.type = 0;
                b.color = color == -1 ? RAINBOW_COLS[random.nextInt(6)] : color;
            }
        }

        private void sparkle(float x, float y, int n) {
            for (int i = 0; i < n && bits.size() < 240; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 300;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.size = 26 + random.nextFloat() * 14;
                b.rot = 0; b.vr = 0; b.type = 1; b.color = Color.rgb(255, 235, 59);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 0.9f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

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
                wall = new LinearGradient(0, Y(AWNING), 0, Y(840), Color.rgb(255, 224, 178), Color.rgb(255, 183, 120), Shader.TileMode.CLAMP);
                counter = new LinearGradient(0, Y(830), 0, h, Color.rgb(161, 98, 60), Color.rgb(109, 62, 38), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(wall);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背板上的竖条纹和小星星
            paint.setColor(Color.argb(30, 255, 255, 255));
            for (int i = 0; i < 16; i += 2) c.drawRect(X(i * 100), Y(AWNING), X(i * 100 + 100), Y(840), paint);
            for (int i = 0; i < 14; i++) {
                float sx = (i * 389) % 1500 + 50, sy = 200 + (i * 211) % 560;
                text.setTextSize(30 * s);
                text.setColor(Color.argb(60, 255, 255, 255));
                c.drawText("★", X(sx), Y(sy), text);
            }
            // 气球（后面的先画）
            for (Balloon b : balloons) drawBalloon(c, b);
            // 扎在背板上的飞镖
            for (Dart d : darts) if (d.done && !d.hit) drawStuck(c, d);
            // 碎片和星星
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 2f));
                if (b.type == 1) {
                    text.setTextSize(b.size * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("✦", X(b.x), Y(b.y) + b.size * s * 0.35f, text);
                } else {
                    c.save();
                    c.rotate(b.rot, X(b.x), Y(b.y));
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    rect.set(X(b.x) - b.size * s / 2, Y(b.y) - b.size * s / 3, X(b.x) + b.size * s / 2, Y(b.y) + b.size * s / 3);
                    c.drawRoundRect(rect, 4 * s, 4 * s, paint);
                    c.restore();
                }
            }
            // 冰冻的霜
            if (freezeAmt > 0.01f) {
                paint.setColor(Color.argb((int) (70 * freezeAmt), 179, 229, 252));
                c.drawRect(0, 0, w, h, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(40 * s);
                paint.setColor(Color.argb((int) (120 * freezeAmt), 225, 245, 254));
                c.drawRect(0, 0, w, h, paint);
                paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 6; i++) {
                    emo.setAlpha((int) (200 * freezeAmt));
                    emo.setTextSize(50 * s);
                    float fx = 120 + i * 270, fy = 180 + (float) Math.sin(time * 2 + i) * 20;
                    c.drawText("❄", X(fx), Y(fy), emo);
                }
            }
            drawAwning(c, w);
            drawCounter(c, w, h);
            // 飞行中的飞镖
            float flight = baby ? 0.24f : 0.2f;
            for (Dart d : darts) if (!d.done) drawFlying(c, d, flight);
            if (state == PLAY || state == PAUSE) for (int i = 0; i < (twoP ? 2 : 1); i++) drawAim(c, i);
            for (Pop p : pops) {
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
            if (flash > 0) { paint.setColor(Color.argb((int) (150 * flash), 255, 255, 255)); c.drawRect(0, 0, w, h, paint); }
            if (state == PLAY && bannerT < 1.6f) {
                float k = easeOutBack(clamp01(bannerT / 0.35f));
                int a = (int) (255 * (bannerT < 1.2f ? 1 : 1 - (bannerT - 1.2f) / 0.4f));
                float y = 420 - 40 * easeOutCubic(clamp01((bannerT - 1.0f) / 0.6f));
                c.save();
                c.scale(k, k, X(800), Y(y));
                text.setTextSize(100 * s);
                text.setColor(Color.argb(a / 2, 0, 0, 0));
                c.drawText(banner, X(806), Y(y + 40), text);
                text.setColor((bannerCol & 0x00FFFFFF) | (a << 24));
                c.drawText(banner, X(800), Y(y + 34), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawAwning(Canvas c, int w) {
            // 红白条纹遮阳篷，下沿是波浪边，轻轻飘
            for (int i = 0; i < 17; i++) {
                paint.setColor(i % 2 == 0 ? Color.rgb(229, 57, 53) : Color.rgb(255, 250, 240));
                c.drawRect(X(i * 100), 0, X(i * 100 + 100), Y(AWNING - 20), paint);
                float sway = (float) Math.sin(time * 2 + i * 0.6f) * 4;
                rect.set(X(i * 100), Y(AWNING - 60 + sway), X(i * 100 + 100), Y(AWNING + 10 + sway));
                c.drawArc(rect, 0, 180, true, paint);
            }
            paint.setColor(Color.argb(40, 0, 0, 0));
            c.drawRect(0, Y(AWNING - 22), w, Y(AWNING - 18), paint);
        }

        private void drawCounter(Canvas c, int w, int h) {
            paint.setColor(Color.WHITE);
            paint.setShader(counter);
            c.drawRect(0, Y(830), w, h, paint);
            paint.setShader(null);
            paint.setColor(Color.rgb(255, 202, 40));
            c.drawRect(0, Y(830), w, Y(842), paint);
            paint.setColor(Color.argb(50, 0, 0, 0));
            for (int i = 0; i < 9; i++) c.drawRect(X(i * 200 + 96), Y(842), X(i * 200 + 100), h, paint);
            // 柜台上摆着待扔的飞镖
            if (state == PLAY || state == PAUSE) {
                for (int who = 0; who < (twoP ? 2 : 1); who++) {
                    float tx = throwX(who);
                    Aim a = aims[who];
                    float ready = 1 - clamp01(a.cd / 0.22f);
                    float lift = easeOutBack(ready) * 1;
                    drawDartShape(c, tx, 880 - 10 * lift, -90, 1.2f, twoP ? PCOL[who] : Color.rgb(255, 82, 82), (int) (255 * (0.4f + 0.6f * ready)));
                }
            }
        }

        private void drawBalloon(Canvas c, Balloon b) {
            float x = bx(b), y = b.y;
            float k = easeOutBack(Math.min(1, b.age / 0.35f));
            int alpha = 255;
            if (b.popT >= 0) {   // 扎破：先鼓一下再消失
                float t = b.popT / 0.22f;
                k *= 1 + 0.3f * easeOutCubic(t);
                alpha = (int) (255 * (1 - easeInCubic(t)));
                if (alpha <= 0) return;
            }
            float r = b.r * k, ry = r * 1.18f;
            float tilt = (float) Math.cos(b.ph) * 8;
            c.save();
            c.rotate(tilt, X(x), Y(y + ry));
            // 绳子
            if (b.popT < 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.5f * s);
                paint.setColor(Color.argb(160, 120, 90, 70));
                path.reset();
                path.moveTo(X(x), Y(y + ry + 8));
                float sw = (float) Math.sin(b.ph * 1.7f) * 14;
                path.quadTo(X(x + sw), Y(y + ry + 50), X(x - sw * 0.5f), Y(y + ry + 100));
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            int col;
            switch (b.kind) {
                case GOLD: col = Color.rgb(255, 202, 40); break;
                case FREEZE: col = Color.rgb(129, 212, 250); break;
                case RAINBOW: col = Color.WHITE; break;
                default: col = BCOL[b.col];
            }
            if (freezeAmt > 0.3f && b.popT < 0) {   // 冻住时外面一圈冰
                paint.setColor(Color.argb((int) (140 * freezeAmt), 225, 245, 254));
                rect.set(X(x - r - 8), Y(y - ry - 8), X(x + r + 8), Y(y + ry + 8));
                c.drawOval(rect, paint);
            }
            paint.setColor((col & 0x00FFFFFF) | (alpha << 24));
            rect.set(X(x - r), Y(y - ry), X(x + r), Y(y + ry));
            if (b.kind == RAINBOW) {
                c.save();
                path.reset();
                path.addOval(rect, Path.Direction.CW);
                c.clipPath(path);
                float band = ry * 2 / 6;
                for (int i = 0; i < 6; i++) {
                    paint.setColor((RAINBOW_COLS[i] & 0x00FFFFFF) | (alpha << 24));
                    c.drawRect(X(x - r), Y(y - ry + band * i), X(x + r), Y(y - ry + band * (i + 1)) + 1, paint);
                }
                c.restore();
            } else c.drawOval(rect, paint);
            // 气球嘴
            paint.setColor((col & 0x00FFFFFF) | (alpha << 24));
            if (b.kind == RAINBOW) paint.setColor((RAINBOW_COLS[5] & 0x00FFFFFF) | (alpha << 24));
            path.reset();
            path.moveTo(X(x), Y(y + ry - 4));
            path.lineTo(X(x - 10), Y(y + ry + 12));
            path.lineTo(X(x + 10), Y(y + ry + 12));
            path.close();
            c.drawPath(path, paint);
            // 高光
            paint.setColor(Color.argb((int) (alpha * 0.55f), 255, 255, 255));
            rect.set(X(x - r * 0.6f), Y(y - ry * 0.72f), X(x - r * 0.2f), Y(y - ry * 0.18f));
            c.drawOval(rect, paint);
            if (b.kind == GOLD) {
                float tw = 0.6f + 0.4f * (float) Math.sin(time * 8 + b.ph);
                text.setTextSize(r * 0.7f * s * tw);
                text.setColor(Color.argb(alpha, 255, 255, 255));
                c.drawText("✦", X(x + r * 0.35f), Y(y - ry * 0.25f), text);
                text.setTextSize(r * 0.5f * s);
                text.setColor(Color.argb(alpha, 230, 145, 0));
                c.drawText("50", X(x), Y(y + ry * 0.35f), text);
            } else if (b.kind == FREEZE) {
                emo.setTextSize(r * 0.9f * s);
                emo.setAlpha(alpha);
                c.drawText("❄", X(x), Y(y + r * 0.3f), emo);
            } else if (b.kind == RAINBOW) {
                emo.setTextSize(r * 0.8f * s);
                emo.setAlpha(alpha);
                c.drawText("⭐", X(x), Y(y + r * 0.28f), emo);
            } else if (target >= 0 && b.col == target && state == PLAY) {   // 挑战颜色的气球闪一闪
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setColor(Color.argb((int) (alpha * (0.5f + 0.5f * Math.sin(time * 8))), 255, 255, 255));
                rect.set(X(x - r - 6), Y(y - ry - 6), X(x + r + 6), Y(y + ry + 6));
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

        /** 飞镖：原点在镖尖，ang 是镖身朝向（度）。 */
        private void drawDartShape(Canvas c, float x, float y, float ang, float k, int feather, int alpha) {
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(ang);
            c.scale(s * k, s * k);
            paint.setColor(Color.argb(alpha, 189, 189, 189));   // 针
            c.drawRect(-2, -2, 18, 2, paint);
            paint.setColor(Color.argb(alpha, 255, 241, 118));   // 杆
            rect.set(-62, -5, 0, 5);
            c.drawRoundRect(rect, 4, 4, paint);
            paint.setColor((feather & 0x00FFFFFF) | (alpha << 24));   // 羽毛
            path.reset();
            path.moveTo(-50, 0); path.lineTo(-82, -18); path.lineTo(-74, 0); path.lineTo(-82, 18); path.close();
            c.drawPath(path, paint);
            c.restore();
            // 注意：针尖朝 +x，c.rotate 后朝 ang 方向
        }

        private void drawFlying(Canvas c, Dart d, float flight) {
            float p = d.t / flight;
            float e = easeOutCubic(p);
            float x = d.sx + (d.tx - d.sx) * e;
            float y = d.sy + (d.ty - d.sy) * e - 90 * (float) Math.sin(Math.PI * p);
            // 朝向沿着飞行方向
            float p2 = Math.min(1, p + 0.05f), e2 = easeOutCubic(p2);
            float x2 = d.sx + (d.tx - d.sx) * e2, y2 = d.sy + (d.ty - d.sy) * e2 - 90 * (float) Math.sin(Math.PI * p2);
            float ang = (float) Math.toDegrees(Math.atan2(y2 - y, x2 - x));
            if (p >= 0.98f) ang = -90;
            float k = 1.4f - 0.6f * e;   // 越飞越远越小
            drawDartShape(c, x, y, ang, k, twoP ? PCOL[d.who] : Color.rgb(255, 82, 82), 255);
        }

        private void drawStuck(Canvas c, Dart d) {
            int a = (int) (255 * clamp01(d.stuck / 0.4f));
            float wob = (float) Math.sin(time * 40) * 10 * d.wob;
            drawDartShape(c, d.tx, d.ty, -70 + wob, 0.8f, twoP ? PCOL[d.who] : Color.rgb(255, 82, 82), a);
        }

        private void drawAim(Canvas c, int who) {
            Aim a = aims[who];
            int col = twoP ? PCOL[who] : Color.rgb(255, 82, 82);
            float k = 1 + 0.25f * (float) Math.sin(a.pulse * Math.PI);
            float r = (baby ? 54 : 44) * k;
            float x = X(a.x), y = Y(a.y);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(9 * s);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawCircle(x, y, r * s, paint);
            paint.setStrokeWidth(5 * s);
            paint.setColor(col);
            c.drawCircle(x, y, r * s, paint);
            float g = r * 0.45f, e = r * 1.35f;
            c.drawLine(x - e * s, y, x - g * s, y, paint);
            c.drawLine(x + g * s, y, x + e * s, y, paint);
            c.drawLine(x, y - e * s, x, y - g * s, paint);
            c.drawLine(x, y + g * s, x, y + e * s, paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(x, y, 6 * s, paint);
            if (twoP) {
                text.setTextSize(28 * s);
                text.setColor(col);
                c.drawText(who == 0 ? "1P" : "2P", x + (r + 26) * s, y - (r + 6) * s, text);
            }
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.036f, cy = h * 0.165f, left = w * 0.03f, right = w * 0.97f;
            int sec = (int) Math.ceil(timeLeft);
            boolean hurry = sec <= 10 && state == PLAY;
            String ts = "⏱ " + sec + " 秒";
            float wt = Math.max(pw("⏱ 88 秒", size), pw(ts, size));
            if (twoP) {
                for (int i = 0; i < 2; i++) {
                    Aim a = aims[i];
                    String str = (i == 0 ? "1P " : "2P ") + Math.round(a.shown);
                    float wa = Math.max(pw("2P 88888", size), pw(str, size));
                    float cx = i == 0 ? left + wa / 2 : right - wa / 2;
                    pill(c, cx, cy, str, size, PCOL[i] | 0xFF000000, 1 + 0.08f * (float) Math.sin(a.scorePulse * Math.PI), wa);
                }
                pill(c, w / 2f, cy, ts, size, hurry ? Color.rgb(255, 138, 128) : Color.WHITE, 1 + 0.2f * (float) Math.sin(timePulse * Math.PI), wt);
            } else {
                Aim a = aims[0];
                String sa = "得分 " + Math.round(a.shown), sb = "最高 " + best;
                float wa = Math.max(pw("得分 88888", size), pw(sa, size)), wb = Math.max(pw("最高 88888", size), pw(sb, size));
                pill(c, left + wa / 2, cy, sa, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(a.scorePulse * Math.PI), wa);
                pill(c, left + wa + size * 0.6f + wb / 2, cy, sb, size, Color.rgb(255, 213, 79), 1, wb);
                if (a.combo >= 2) {
                    int mult = a.combo >= 10 ? 3 : a.combo >= 5 ? 2 : 1;
                    String cs = "连击 " + a.combo + (mult > 1 ? " ×" + mult : "");
                    pill(c, w / 2f, cy, cs, size, Color.rgb(255, 167, 38), 1 + 0.08f * (float) Math.sin(a.comboPulse * Math.PI), pw("连击 888 ×8", size));
                }
                pill(c, right - wt / 2, cy, ts, size, hurry ? Color.rgb(255, 138, 128) : Color.WHITE, 1 + 0.2f * (float) Math.sin(timePulse * Math.PI), wt);
            }
            float bw = w * 0.94f, bh = h * 0.012f, by = cy + size * 1.25f;
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(left, by, left + bw, by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            paint.setColor(hurry ? Color.rgb(255, 82, 82) : Color.rgb(255, 213, 79));
            rect.set(left, by, left + bw * Math.max(0, Math.min(1, timeLeft / GAME_TIME)), by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            float row2 = by + bh + size * 1.3f;
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, row2, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
            if (target >= 0 && state == PLAY) {   // 颜色挑战：中间一个固定宽度的胶囊，带色块
                String tsx = "只打 " + BNAME[target];
                float wtg = pw("只打 绿色 ●", size);
                pill(c, w / 2f, row2, tsx, size, Color.WHITE, 1, wtg);
                paint.setColor(BCOL[target]);
                c.drawCircle(w / 2f + wtg / 2 - size * 1.0f, row2, size * 0.45f, paint);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.56f, ch = h * 0.6f, cx = w / 2f, cy = h * 0.53f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 120, 30, 40));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(255, 235, 59);
            String mode = titleSel == 0 ? "◀　单人　▶" : "◀　双人：遥控器 vs 手柄　▶";
            if (state == TITLE) {
                title = "打气球"; sub = mode;
                l1 = "方向键移动准星，OK 扔飞镖　60 秒";
                l2 = "金气球 +50 · ❄ 冻住全部 · 彩虹气球一起爆";
                hint = "按 OK 开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = twoP ? aims[0].score + " : " + aims[1].score : "得分 " + aims[0].score + " · 还剩 " + (int) Math.ceil(timeLeft) + " 秒";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 继续";
            } else if (twoP) {
                int a = aims[0].score, b = aims[1].score;
                title = a == b ? "平手，都很棒！" : a > b ? "1P 赢啦！" : "2P 赢啦！";
                tc = a == b ? Color.WHITE : a > b ? PCOL[0] : PCOL[1];
                sub = a + " : " + b; l1 = "扎中 " + aims[0].hits + " 个 · " + aims[1].hits + " 个"; l2 = mode;
                hint = "按 OK 再玩一次";
            } else {
                Aim a = aims[0];
                title = "时间到，真棒！"; tc = Color.WHITE; sub = a.score + " 分" + (newRecord ? " · 新纪录！" : "");
                int acc = a.throwsN == 0 ? 0 : Math.round(a.hits * 100f / a.throwsN);
                l1 = "扎中 " + a.hits + " 个 · 命中率 " + acc + "% · 最多连击 " + a.bestCombo;
                l2 = mode;
                hint = "按 OK 再玩一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.088f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER ? 0.055f : 0.042f));
            c.drawText(sub, cx, y + ch * 0.36f, text);
            text.setTextSize(h * 0.031f);
            text.setColor(Color.argb(225, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.5f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.6f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.72f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.88f, text);
            c.restore();
        }
    }
}
