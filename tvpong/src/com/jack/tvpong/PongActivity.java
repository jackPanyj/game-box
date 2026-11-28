package com.jack.tvpong;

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
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Random;

/**
 * 乒乓对打：▲ ▼ 移动球拍（按住加速、松开滑一小段停下），OK 发力扣球（球快到时按，球会变成火球）。
 * 移动着球拍去接球，球会带上旋转，飞出一道弧线。先得 7 分赢。
 * 模式：电脑·简单 / 普通 / 困难，或者双人对打（遥控器 = 左边 1P，手柄 = 右边 2P）。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：球拍特别长、球很慢、电脑经常接不到，赢的次数单独记。
 */
public class PongActivity extends Activity {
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
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) {
                x = e.getAxisValue(MotionEvent.AXIS_X);
                y = e.getAxisValue(MotionEvent.AXIS_Y);
            }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f)
                dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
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
        private static final float W = 1600, H = 900;
        private static final float TL = 110, TR = 1490, TT = 170, TB = 850;   // 球桌
        private static final float PAD_W = 28, LX = 160, RX = 1440;           // 球拍中心 x
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int WIN_SCORE = 7, TRAIL = 16;
        private static final String[] MODES = {"电脑 · 简单", "电脑 · 普通", "电脑 · 困难", "双人对打"};

        static final class Pad {
            float y, vy, h, sq, armT, cool, glow, nudge;
            boolean up, down;
            int score;
            int color, dark;
        }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }

        private final Pad[] pads = {new Pad(), new Pad()};
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Bit> pool = new ArrayList<>();
        private final Ui ui = new Ui();
        private final Toon mascot = new Toon();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String winsKey = baby ? "wins_baby" : "wins";

        private int state = TITLE, mode, wins, rally, longest, serveDir = 1;
        private float time, cardT, shake, menuPulse, serveT, endT, flashL, flashR;
        private final float[] scorePulse = new float[2];
        private boolean aiMiss, aiPowered;
        private float aiT, aiTarget, aiErr, demoT;

        // 球
        private float bx = W / 2, by = (TT + TB) / 2, bvx, bvy, spin, ballSq, ballSqA, speed;
        private boolean power;
        private final float[] tx = new float[TRAIL], ty = new float[TRAIL];
        private int trailN;
        private float ballR = 17;

        private Shader bg, table;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("pong", Context.MODE_PRIVATE);
            wins = prefs.getInt(winsKey, 0);
            mode = Math.max(0, Math.min(3, prefs.getInt("mode", 0)));
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            pads[0].color = Color.rgb(255, 202, 40); pads[0].dark = Color.rgb(255, 143, 0);
            pads[1].color = Color.rgb(77, 208, 225); pads[1].dark = Color.rgb(0, 151, 167);
            setupPads();
            serve(1, true);
            setFocusable(true);
            // 卡片上的吉祥物：拿着球拍的小朋友
            mascot.shirt = 0xFFFFCA28; mascot.pants = 0xFF3949AB; mascot.shoes = 0xFF26C6DA;
            mascot.hat = Toon.HAT_CAP; mascot.hatColor = 0xFF26C6DA; mascot.shorts = true;
            mascot.rebuild();
            mascot.holding = true; mascot.aim = 25;
            mascot.hand = new Toon.Hand() {
                @Override public void draw(Canvas c, Paint p) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Toon.OUTLINE);
                    c.drawRoundRect(-4, -9, 30, 9, 8, 8, p);
                    c.drawCircle(52, 0, 30, p);
                    p.setColor(0xFF8D6E63);
                    c.drawRoundRect(0, -5, 28, 5, 5, 5, p);
                    p.setColor(0xFFE53935);
                    c.drawCircle(52, 0, 25.5f, p);
                    p.setColor(Color.argb(90, 255, 255, 255));
                    c.drawCircle(44, -9, 8, p);
                }
            };
        }

        private boolean vsCpu() { return mode < 3; }

        private void setupPads() {
            for (int i = 0; i < 2; i++) {
                Pad p = pads[i];
                boolean human = i == 0 || !vsCpu();
                p.h = baby ? (human ? 270 : 160) : 150;
                if (state == TITLE) p.h = 150;
                p.y = (TT + TB) / 2; p.vy = 0; p.score = 0; p.armT = 0; p.cool = 0; p.up = p.down = false;
            }
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            state = PLAY;
            setupPads();
            bits.clear(); ui.fx.clear();
            rally = 0; longest = 0; endT = 0;
            serve(random.nextBoolean() ? 1 : -1, false);
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void serve(int dir, boolean quick) {
            serveDir = dir;
            bx = W / 2; by = (TT + TB) / 2 + (random.nextFloat() - 0.5f) * 160;
            bvx = 0; bvy = 0; spin = 0; power = false; trailN = 0;
            serveT = quick ? 0.6f : 1.2f;
            speed = baby ? 400 : 600;
            rally = 0;
            newRallyAi();
        }

        private void launch() {
            float a = (random.nextFloat() - 0.5f) * 0.7f;
            bvx = serveDir * (float) Math.cos(a) * speed;
            bvy = (float) Math.sin(a) * speed;
            sound(Sfx.SERVE);
        }

        private void matchOver() {
            state = OVER; cardT = -0.2f;
            boolean p1 = pads[0].score > pads[1].score;
            if (vsCpu() && p1) { wins++; prefs.edit().putInt(winsKey, wins).apply(); }
            if (music != null) music.pause();
            sound(vsCpu() && !p1 ? Sfx.CHEER : Sfx.WIN);
            for (int i = 0; i < 60; i++) confetti(W / 2 + (random.nextFloat() - 0.5f) * 900, TT - 20);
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
            if (state == OVER) { state = TITLE; cardT = 0; setupPads(); serve(1, true); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y
                    || k == KeyEvent.KEYCODE_BUTTON_R1 || k == KeyEvent.KEYCODE_BUTTON_L1;
        }

        private int who(boolean pad) { return !vsCpu() && pad ? 1 : 0; }

        boolean keyDown(int k, int repeat, boolean pad) {
            boolean ok = isOk(k);
            boolean dir = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                    || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (!ok && !dir) return false;
            if (state == PLAY) {
                Pad p = pads[who(pad)];
                if (k == KeyEvent.KEYCODE_DPAD_UP) p.up = true;
                else if (k == KeyEvent.KEYCODE_DPAD_DOWN) p.down = true;
                else if (ok && repeat == 0 && p.cool <= 0 && p.armT <= 0) { p.armT = 0.34f; sound(Sfx.ARM); }
                return true;
            }
            if (repeat > 0) return true;
            if (ok) {
                if (state == TITLE || (state == OVER && cardT > 0.35f)) newGame();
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
                    if (state == TITLE || state == OVER) {
                        mode = (mode + (k == KeyEvent.KEYCODE_DPAD_LEFT ? 3 : 1)) % 4;
                        prefs.edit().putInt("mode", mode).apply();
                        menuPulse = 1; sound(Sfx.CLICK);
                    } else if (state == PAUSE && k == KeyEvent.KEYCODE_DPAD_LEFT) newGame();
                    return true;
            }
            return true;
        }

        boolean keyUp(int k, boolean pad) {
            Pad p = pads[who(pad)];
            if (k == KeyEvent.KEYCODE_DPAD_UP) { p.up = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) { p.down = false; return true; }
            return false;
        }

        // ------------------------------------------------------------ 帧循环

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
            cardT = Math.min(60, cardT + dt);
            ui.fx.update(dt);
            mascot.update(dt);
            menuPulse = Math.max(0, menuPulse - dt * 4);
            shake = Math.max(0, shake - dt);
            flashL = Math.max(0, flashL - dt * 2); flashR = Math.max(0, flashR - dt * 2);
            for (int i = 0; i < 2; i++) scorePulse[i] = Math.max(0, scorePulse[i] - dt * 3.5f);
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += (b.star ? 500 : 900) * dt; b.vx *= (1 - dt * 1.5f);
                if (b.life <= 0) { bits.remove(i); pool.add(b); }
            }
            for (Pad p : pads) {
                p.sq = Math.max(0, p.sq - dt / 0.38f);
                p.glow = Math.max(0, p.glow - dt * 3);
                p.nudge += (0 - p.nudge) * Math.min(1, dt * 10);
            }
            if (state == PAUSE) return;
            if (state == OVER) { stepPads(dt, true); return; }

            boolean demo = state == TITLE;
            stepPads(dt, demo);
            if (demo && pads[0].score + pads[1].score > 6) { pads[0].score = 0; pads[1].score = 0; }   // 开始画面：两台电脑自己对打
            if (endT > 0) {
                endT -= dt;
                if (endT <= 0) matchOver();
                return;
            }
            if (serveT > 0) {
                serveT -= dt;
                if (serveT <= 0) launch();
                return;
            }
            stepBall(dt);
        }

        private void stepPads(float dt, boolean allCpu) {
            for (int i = 0; i < 2; i++) {
                Pad p = pads[i];
                p.armT = Math.max(0, p.armT - dt);
                p.cool = Math.max(0, p.cool - dt);
                boolean cpu = allCpu || (i == 1 && vsCpu());
                if (cpu) ai(p, i, dt, allCpu);
                else {
                    float maxV = baby ? 760 : 980;
                    float target = (p.down ? 1 : 0) - (p.up ? 1 : 0);
                    // 速度缓动：按住越来越快，松开滑一小段停下
                    p.vy += (target * maxV - p.vy) * Math.min(1, dt * (target != 0 ? 9 : 12));
                }
                p.y += p.vy * dt;
                float lo = TT + p.h / 2, hi = TB - p.h / 2;
                if (p.y < lo) { p.y = lo; p.vy = 0; }
                if (p.y > hi) { p.y = hi; p.vy = 0; }
            }
        }

        private void newRallyAi() {
            aiMiss = false; aiPowered = false; aiErr = 0;
        }

        /** 电脑：预测球到自己这边的位置，带反应延迟和误差；宝宝模式经常故意接不到。演示时两边都是电脑。 */
        private void ai(Pad p, int side, float dt, boolean demo) {
            float px = side == 0 ? LX : RX;
            boolean coming = side == 0 ? bvx < 0 : bvx > 0;
            float target, maxV;
            if (demo) {
                maxV = 640;
                target = coming && serveT <= 0 ? predict(px) + (float) Math.sin(time * 1.7f + side) * 40 : (TT + TB) / 2;
            } else {
                int lvl = mode;
                float react = lvl == 0 ? 0.28f : lvl == 1 ? 0.17f : 0.09f;
                maxV = lvl == 0 ? 420 : lvl == 1 ? 600 : 820;
                if (baby) { react = 0.32f; maxV = 330; }
                aiT -= dt;
                if (aiT <= 0) {
                    aiT = react;
                    if (coming && serveT <= 0) aiTarget = predict(px) + aiErr;
                    else aiTarget = (TT + TB) / 2 + (by - (TT + TB) / 2) * 0.3f;
                }
                target = aiTarget;
                if (lvl == 2 && coming && !aiPowered && Math.abs(bx - px) < 160 && p.cool <= 0) {
                    aiPowered = true;
                    if (random.nextFloat() < 0.35f) p.armT = 0.3f;
                }
            }
            float desired = Math.max(-maxV, Math.min(maxV, (target - p.y) * 7));
            p.vy += (desired - p.vy) * Math.min(1, dt * 9);
        }

        private float predict(float px) {
            if (bvx == 0) return by;
            float t = (px - bx) / bvx;
            if (t < 0) return by;
            float lo = TT + ballR, hi = TB - ballR, span = hi - lo;
            float y = by + bvy * t - lo;
            float m = y % (2 * span);
            if (m < 0) m += 2 * span;
            if (m > span) m = 2 * span - m;
            return lo + m;
        }

        private void stepBall(float dt) {
            float v = (float) Math.hypot(bvx, bvy);
            int steps = Math.max(1, (int) Math.ceil(v * dt / 8));
            float h = dt / steps;
            for (int st = 0; st < steps; st++) {
                bvy += spin * h;
                bx += bvx * h; by += bvy * h;
                if (by - ballR < TT) { by = TT + ballR; bvy = Math.abs(bvy); bounceWall(); }
                if (by + ballR > TB) { by = TB - ballR; bvy = -Math.abs(bvy); bounceWall(); }
                if (bvx < 0) checkPad(0, LX);
                else checkPad(1, RX);
                if (bx < TL - 50) { point(1); return; }
                if (bx > TR + 50) { point(0); return; }
            }
            spin *= (float) Math.exp(-1.3f * dt);
            ballSq = Math.max(0, ballSq - dt / 0.25f);
            // 拖尾
            if (trailN < TRAIL) trailN++;
            for (int i = trailN - 1; i > 0; i--) { tx[i] = tx[i - 1]; ty[i] = ty[i - 1]; }
            tx[0] = bx; ty[0] = by;
        }

        private void bounceWall() {
            spin *= -0.4f;
            ballSq = 1; ballSqA = 90;
            sound(Sfx.WALL);
            for (int i = 0; i < 5; i++) spark(bx, by, Color.argb(255, 200, 230, 255), 180);
        }

        private void checkPad(int i, float px) {
            Pad p = pads[i];
            float face = i == 0 ? px + PAD_W / 2 : px - PAD_W / 2;
            boolean reach = i == 0 ? (bx - ballR <= face && bx > px - PAD_W) : (bx + ballR >= face && bx < px + PAD_W);
            if (!reach || Math.abs(by - p.y) > p.h / 2 + ballR) return;
            float off = Math.max(-1, Math.min(1, (by - p.y) / (p.h / 2 + ballR)));
            float ang = off * 0.85f;
            float inc = baby ? 12 : 32, max = baby ? 620 : 1250;
            speed = Math.min(max, speed + inc);
            boolean pow = p.armT > 0;
            float mult = pow ? (baby ? 1.25f : 1.4f) : 1f;
            int dir = i == 0 ? 1 : -1;
            bvx = dir * (float) Math.cos(ang) * speed * mult;
            bvy = (float) Math.sin(ang) * speed * mult + p.vy * 0.22f;
            spin = Math.max(-1100, Math.min(1100, p.vy * 1.25f));   // 移动着接球：球会拐弯
            bx = face + dir * ballR;
            power = pow;
            p.sq = 1; p.nudge = -dir * 14; p.glow = pow ? 1 : 0.5f;
            ballSq = 1; ballSqA = 0;
            rally++; longest = Math.max(longest, rally);
            if (pow) {
                p.armT = 0; p.cool = 1.3f;
                shake = 0.22f;
                sound(Sfx.POWER);
                for (int k = 0; k < 18; k++) spark(bx, by, Color.rgb(255, 140 + random.nextInt(80), 40), 420);
                pop(bx + dir * 40, by - 60, "扣杀！", Color.rgb(255, 171, 64), 52);
            } else {
                sound(Sfx.PADDLE);
                for (int k = 0; k < 8; k++) spark(bx, by, p.color, 260);
            }
            if (Math.abs(spin) > 600) pop(bx + dir * 60, by + 60, "旋转球", Color.rgb(179, 229, 252), 36);
            if (rally > 0 && rally % 10 == 0) pop(W / 2, TT + 80, rally + " 个回合！", Color.WHITE, 54);
            // 电脑接下一个球之前重新决定误差
            if (i == 0) {
                newRallyAi();
                int lvl = mode;
                float err = lvl == 0 ? 70 : lvl == 1 ? 38 : 14;
                aiErr = (random.nextFloat() * 2 - 1) * err;
                if (baby && vsCpu() && random.nextFloat() < 0.45f) {   // 宝宝模式：电脑常常扑空
                    aiMiss = true;
                    aiErr = (random.nextBoolean() ? 1 : -1) * (pads[1].h / 2 + ballR + 40 + random.nextFloat() * 60);
                } else if (!baby && lvl == 0 && rally > 3 && random.nextFloat() < 0.18f) {
                    aiErr = (random.nextBoolean() ? 1 : -1) * (pads[1].h / 2 + ballR + 30);
                }
            }
        }

        private void point(int scorer) {
            Pad p = pads[scorer];
            p.score++;
            scorePulse[scorer] = 1;
            if (scorer == 0) flashR = 1; else flashL = 1;
            float cx = scorer == 0 ? TR - 160 : TL + 160;
            for (int i = 0; i < 26; i++) confetti(cx + (random.nextFloat() - 0.5f) * 200, by);
            boolean cpuScored = state == PLAY && vsCpu() && scorer == 1;
            if (state == PLAY) {
                pop(scorer == 0 ? W * 0.3f : W * 0.7f, (TT + TB) / 2 - 40, "+1", p.color, 90);
                if (cpuScored) pop(W * 0.3f, (TT + TB) / 2 + 50, baby ? "没关系！" : "差一点点！", Color.WHITE, 46);
                sound(cpuScored ? Sfx.MISS : Sfx.SCORE);
                int top = Math.max(pads[0].score, pads[1].score);
                if (top >= WIN_SCORE) { endT = 1.0f; bvx = bvy = 0; trailN = 0; bx = -999; return; }
                if (top == WIN_SCORE - 1 && musicOn && music != null) music.setSpeed(1.08f);
            }
            serve(scorer == 0 ? 1 : -1, state != PLAY);   // 发给丢分的一方
        }

        // ------------------------------------------------------------ 粒子

        private Bit bit() {
            Bit b = pool.isEmpty() ? new Bit() : pool.remove(pool.size() - 1);
            bits.add(b);
            return b;
        }

        private void spark(float x, float y, int color, float sp) {
            if (bits.size() > 220) return;
            Bit b = bit();
            double a = random.nextFloat() * Math.PI * 2;
            float v = sp * (0.4f + random.nextFloat() * 0.6f);
            b.x = x; b.y = y; b.vx = (float) Math.cos(a) * v; b.vy = (float) Math.sin(a) * v;
            b.max = b.life = 0.35f + random.nextFloat() * 0.3f; b.color = color; b.star = false; b.size = 6 + random.nextFloat() * 4;
        }

        private void confetti(float x, float y) {
            if (bits.size() > 220) return;
            Bit b = bit();
            b.x = x; b.y = y; b.vx = (random.nextFloat() - 0.5f) * 500; b.vy = -300 - random.nextFloat() * 500;
            b.max = b.life = 0.9f + random.nextFloat() * 0.6f;
            int[] cs = {Color.rgb(255, 213, 79), Color.rgb(129, 212, 250), Color.rgb(244, 143, 177), Color.rgb(174, 213, 129)};
            b.color = cs[random.nextInt(cs.length)]; b.star = random.nextInt(3) == 0; b.size = 8 + random.nextFloat() * 6;
        }

        private void pop(float x, float y, String s, int color, float size) {
            ui.fx.text(x, y, s, color, size);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutBack(float t) { return Ui.outBack(t); }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(40, 53, 147), Color.rgb(26, 35, 126), Shader.TileMode.CLAMP);
                table = new LinearGradient(0, Y(TT), 0, Y(TB), Color.rgb(0, 137, 123), Color.rgb(0, 105, 92), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景小圆点
            paint.setColor(Color.argb(30, 255, 255, 255));
            for (int i = 0; i < 18; i++) {
                float px = (i * 263) % 1600, py = 60 + (i * 157) % 820;
                c.drawCircle(X(px + (float) Math.sin(time * 0.5f + i) * 12), Y(py), (6 + i % 4 * 3) * s, paint);
            }
            drawTable(c);
            // 进球闪光
            if (flashL > 0) { paint.setColor(Color.argb((int) (110 * flashL), 255, 255, 255)); rect.set(X(TL), Y(TT), X(TL + 60), Y(TB)); c.drawRect(rect, paint); }
            if (flashR > 0) { paint.setColor(Color.argb((int) (110 * flashR), 255, 255, 255)); rect.set(X(TR - 60), Y(TT), X(TR), Y(TB)); c.drawRect(rect, paint); }
            drawPad(c, pads[0], LX);
            drawPad(c, pads[1], RX);
            drawBall(c);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(b.size * 3 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), b.size * s * (0.4f + 0.6f * b.life / b.max), paint);
                }
            }
            ui.fx.draw(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawTable(Canvas c) {
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(TL + 10), Y(TT + 14), X(TR + 10), Y(TB + 18));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(table);
            rect.set(X(TL), Y(TT), X(TR), Y(TB));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            paint.setShader(null);
            // 场地线
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * s);
            paint.setColor(Color.argb(200, 255, 255, 255));
            rect.set(X(TL + 14), Y(TT + 14), X(TR - 14), Y(TB - 14));
            c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            paint.setStrokeWidth(3 * s);
            paint.setColor(Color.argb(90, 255, 255, 255));
            c.drawLine(X(TL + 14), Y((TT + TB) / 2), X(TR - 14), Y((TT + TB) / 2), paint);
            paint.setStyle(Paint.Style.FILL);
            // 球网（中间一排小方块）
            for (float y = TT + 10; y < TB - 10; y += 34) {
                paint.setColor(Color.argb(220, 255, 255, 255));
                rect.set(X(W / 2 - 5), Y(y), X(W / 2 + 5), Y(y + 20));
                c.drawRoundRect(rect, 4 * s, 4 * s, paint);
            }
            // 桌面上的大比分（淡淡的）
            for (int i = 0; i < 2; i++) {
                float k = 1 + 0.25f * (float) Math.sin(scorePulse[i] * Math.PI);
                float cx = i == 0 ? W * 0.32f : W * 0.68f, cy = (TT + TB) / 2 + 80;
                text.setTextSize(240 * s);
                text.setColor(Color.argb(45 + (int) (80 * scorePulse[i]), 255, 255, 255));
                c.save();
                c.scale(k, k, X(cx), Y(cy - 80));
                c.drawText(String.valueOf(pads[i].score), X(cx), Y(cy), text);
                c.restore();
            }
        }

        private void drawPad(Canvas c, Pad p, float px) {
            // 挤压回弹：被球打到时横向鼓起、纵向压扁，再弹回
            float k = (float) Math.sin((1 - p.sq) * Math.PI * 2.5f) * p.sq * 0.4f;
            float sx = 1 + k, sy = 1 - k * 0.35f;
            float cx = px + p.nudge, cy = p.y;
            float hw = PAD_W / 2 * sx, hh = p.h / 2 * sy;
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(cx - hw + 8), Y(cy - hh + 10), X(cx + hw + 8), Y(cy + hh + 10));
            c.drawRoundRect(rect, hw * s, hw * s, paint);
            // 发力时的光圈
            if (p.armT > 0 || p.glow > 0) {
                float g = Math.max(p.armT / 0.34f, p.glow);
                paint.setColor(Color.argb((int) (150 * g), 255, 171, 64));
                rect.set(X(cx - hw - 14), Y(cy - hh - 14), X(cx + hw + 14), Y(cy + hh + 14));
                c.drawRoundRect(rect, (hw + 14) * s, (hw + 14) * s, paint);
            }
            // 统一风格：深色描边 + 上亮下暗 + 小高光
            float o = 3.5f * s;
            paint.setColor(Toon.OUTLINE);
            rect.set(X(cx - hw) - o, Y(cy - hh) - o, X(cx + hw) + o, Y(cy + hh) + o);
            c.drawRoundRect(rect, hw * s + o, hw * s + o, paint);
            paint.setColor(p.dark);
            rect.set(X(cx - hw), Y(cy - hh), X(cx + hw), Y(cy + hh));
            c.drawRoundRect(rect, hw * s, hw * s, paint);
            paint.setColor(p.color);
            rect.set(X(cx - hw), Y(cy - hh), X(cx + hw - 5), Y(cy + hh * 0.55f));
            c.drawRoundRect(rect, hw * s, hw * s, paint);
            paint.setColor(Toon.light(p.color, 0.35f));
            rect.set(X(cx - hw), Y(cy - hh), X(cx + hw - 5), Y(cy - hh * 0.55f));
            c.drawRoundRect(rect, hw * s, hw * s, paint);
            paint.setColor(Color.argb(170, 255, 255, 255));
            rect.set(X(cx - hw + 5), Y(cy - hh + 14), X(cx - hw + 11), Y(cy + hh * 0.3f));
            c.drawRoundRect(rect, 3 * s, 3 * s, paint);
            // 扣杀冷却：小圆点
            if (p.cool > 0) {
                paint.setColor(Color.argb(160, 255, 255, 255));
                float r = 7 * s * (1 - p.cool / 1.3f);
                c.drawCircle(X(cx), Y(cy - hh - 22), Math.max(1, r), paint);
            }
        }

        private void drawBall(Canvas c) {
            if (bx < -500) return;
            float appear = serveT > 0 ? easeOutBack(Math.max(0, Math.min(1, 1 - (serveT - 0.2f) / 0.5f))) : 1;
            if (serveT > 0 && serveT < 0.2f) appear = 1;
            // 拖尾
            for (int i = trailN - 1; i >= 1; i--) {
                float f = 1 - i / (float) TRAIL;
                int col = power ? Color.argb((int) (170 * f), 255, (int) (120 + 100 * f), 40) : Color.argb((int) (90 * f), 255, 255, 255);
                paint.setColor(col);
                c.drawCircle(X(tx[i]), Y(ty[i]), ballR * s * (0.35f + 0.65f * f), paint);
            }
            paint.setColor(Color.argb(70, 0, 0, 0));
            c.drawCircle(X(bx + 8), Y(by + 10), ballR * s * appear, paint);
            float sq = (float) Math.sin((1 - ballSq) * Math.PI * 2) * ballSq * 0.35f;
            float ang = ballSqA == 90 ? 90 : (float) Math.toDegrees(Math.atan2(bvy, bvx));
            c.save();
            c.translate(X(bx), Y(by));
            c.rotate(ang);
            c.scale((1 - sq) * appear, (1 + sq) * appear);
            if (power) {
                paint.setColor(Color.argb(120, 255, 112, 67));
                c.drawCircle(0, 0, ballR * 1.8f * s, paint);
            }
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(0, 0, (ballR + 3.5f) * s, paint);
            paint.setColor(power ? Color.rgb(255, 160, 0) : Color.rgb(224, 224, 230));
            c.drawCircle(0, 0, ballR * s, paint);
            c.restore();
            // 上亮下暗 + 高光（不跟着挤压旋转）
            float rr = ballR * appear;
            paint.setColor(power ? Color.rgb(255, 213, 79) : Color.WHITE);
            c.drawCircle(X(bx - rr * 0.12f), Y(by - rr * 0.14f), rr * 0.8f * s, paint);
            paint.setColor(power ? Color.rgb(255, 87, 34) : Color.rgb(255, 167, 38));
            c.drawCircle(X(bx), Y(by), rr * 0.4f * s, paint);
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawCircle(X(bx - rr * 0.38f), Y(by - rr * 0.4f), rr * 0.22f * s, paint);
            // 发球前的倒计时圈
            if (serveT > 0 && state == PLAY) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setColor(Color.argb(180, 255, 255, 255));
                rect.set(X(bx - 40), Y(by - 40), X(bx + 40), Y(by + 40));
                c.drawArc(rect, -90, 360 * Math.min(1, serveT / 1.2f), false, paint);
                paint.setStyle(Paint.Style.FILL);
                // 指向发球方向的小箭头
                float ax = bx + serveDir * (70 + 10 * (float) Math.sin(time * 8));
                text.setTextSize(44 * s);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText(serveDir > 0 ? "▶" : "◀", X(ax), Y(by + 15), text);
            }
        }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            String n0 = vsCpu() ? "你 " : "1P ", n1 = vsCpu() ? "电脑 " : "2P ";
            ui.pill(c, TL, 30, 250, null, n0 + pads[0].score, pads[0].dark, scorePulse[0]);
            ui.pill(c, TR - 250, 30, 250, null, n1 + pads[1].score, pads[1].dark, scorePulse[1]);
            ui.pill(c, W / 2 - 150, 30, 300, "🏓", "先得 " + WIN_SCORE + " 分赢", 0xFF5C6BC0, 0);
            if (baby) ui.pill(c, TL + 270, 30, 270, "👶", "宝宝模式", 0xFFF06292, 0);
        }

        private void drawCard(Canvas c, int w, int h) {
            String title, sub, l1 = null, hint;
            int tc = 0xFFFF7043, accent = 0xFF5C6BC0;
            boolean menu = false;
            if (state == TITLE) {
                title = "乒乓对打"; sub = "先得 " + WIN_SCORE + " 分就赢啦";
                l1 = "▲ ▼ 移动球拍 · 球快到时按 OK 扣杀";
                hint = "按 OK 键开始"; menu = true;
                mascot.pose = Toon.WAVE;
            } else if (state == PAUSE) {
                title = "暂停"; sub = pads[0].score + " : " + pads[1].score;
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
                mascot.pose = Toon.THINK;
            } else {
                boolean p1 = pads[0].score > pads[1].score;
                if (vsCpu()) { title = p1 ? "你赢啦！" : "差一点点！"; tc = p1 ? 0xFF43A047 : 0xFFFF7043; }
                else { title = p1 ? "1P 赢啦！" : "2P 赢啦！"; tc = p1 ? pads[0].dark : pads[1].dark; }
                accent = tc;
                sub = pads[0].score + " : " + pads[1].score + " · 最长 " + longest + " 个回合";
                hint = p1 || !vsCpu() ? "真棒！按 OK 再来一局" : "加油！按 OK 再来一局";
                menu = true;
                mascot.pose = p1 || !vsCpu() ? Toon.HAPPY : Toon.SAD;
            }
            mascot.face = 1;
            ui.beginCard(c, Math.max(0, cardT), 960, 620, accent);
            mascot.draw(c, ui.X(430), ui.Y(612), 180 * s);
            ui.title(c, title, 800, 268, 76, tc);
            ui.center(c, sub, 800, 330, 36, 0xFF8D6E63);
            if (menu) {
                float k = 1 + 0.1f * (float) Math.sin(menuPulse * Math.PI);
                c.save();
                c.scale(k, k, ui.X(800), ui.Y(410));
                ui.button(c, 800, 410, 500, 78, "◀  " + MODES[mode] + "  ▶", accent, 1);
                c.restore();
                String info = mode == 3 ? "遥控器 = 左边 1P · 手柄 = 右边 2P" : "已经赢了电脑 " + wins + " 次";
                ui.center(c, info, 800, 492, 28, 0xFF8D7B83);
            }
            if (l1 != null) ui.center(c, l1, 800, menu ? 546 : 440, 30, 0xFF6D5A63);
            ui.hints(c, 612, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            ui.title(c, hint, 800, 700, 42, accent);
            ui.endCard(c);
        }
    }
}
