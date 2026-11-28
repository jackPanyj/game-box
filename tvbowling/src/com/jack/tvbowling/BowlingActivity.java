package com.jack.tvbowling;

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

import java.util.Random;

/**
 * 保龄球：伪 3D 球道。
 * ◀ ▶ 挪站位，OK 确定；箭头左右摆，OK 定方向；旋转条摆动，OK 定旋转；力量条摆动，OK 出球。
 * 10 格，标准的全中 / 补中记分。1 个人玩，或者 2～4 人每格轮流传遥控器。
 * 宝宝模式：两边有挡板不会进沟、不用选旋转、力量条摆得慢、瓶更容易倒，最高分单独记。
 */
public class BowlingActivity extends Activity {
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
            if (dir != padDir) {
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);   // 摇杆回中：当作松键
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, TURN = 2, PAUSE = 3, OVER = 4;
        private static final int POS = 0, AIM = 1, SPIN = 2, POWER = 3, ROLL = 4, RESULT = 5, SWEEP = 6, RACK = 7;
        private static final int[] PCOL = {Color.rgb(239, 83, 80), Color.rgb(66, 165, 245), Color.rgb(255, 202, 40), Color.rgb(171, 71, 188)};
        private static final String[] NAME = {"小熊", "小兔", "熊猫", "小老虎"};
        // 透视：d = z - camZ + D0，屏幕 x = 800 + x·K/d，屏幕 y = HOR + CAM_H·K/d
        private static final float D0 = 8, K = 4226, HOR = 170, CAM_H = 1.268f;
        private static final float MAX_AIM = (float) Math.toRadians(2.2), BALL_Z0 = 0.95f, FOUL_Z = 0.8f;

        private final Random random = new Random();
        private final Lane lane = new Lane(random);
        private final Score[] scores = {new Score(), new Score(), new Score(), new Score()};
        private final Ui ui = new Ui();
        private final Critter[] crit = new Critter[4];   // 1P～4P 的小动物：小熊、小兔、熊猫、小老虎
        private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int resultMood = Toon.IDLE;
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path(), pinPath = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, resumeState = PLAY, phase = POS, players = 1, cur, best;
        private float time, cardT, phaseT, shake, pickPulse, scorePulse, shownTotal;
        private float posX, posV, aimA, spin, power, camZ, spinAng;
        private boolean left, right, gutterSaid, frameEnded, needRack;
        private float pinSoundT;
        private String resultBig = "", resultSmall = "";
        private boolean resultStrike;
        private final int[] order = new int[10];
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("bowling", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            players = Math.max(1, Math.min(4, prefs.getInt("players", 1)));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，分数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            lane.baby = baby; lane.bumpers = baby;
            buildPin();
            ol.setStyle(Paint.Style.FILL_AND_STROKE);
            ol.setStrokeJoin(Paint.Join.ROUND);
            ol.setColor(Toon.OUTLINE);
            crit[0] = Critter.bear();
            crit[1] = Critter.bunny();
            Critter panda = Critter.bear();
            panda.body = 0xFFF7F7F7; panda.belly = 0xFFFFFFFF; panda.inner = 0xFF37474F; panda.snout = false;
            panda.rebuild();
            crit[2] = panda;
            Critter tiger = Critter.cat();
            tiger.body = 0xFFFF9F2E; tiger.belly = 0xFFFFF3E0; tiger.whiskers = true;
            tiger.rebuild();
            crit[3] = tiger;
            setFocusable(true);
        }

        /** 瓶子的轮廓（单位：厘米，原点在瓶底中间，往上是负）。宽度稍微夸张一点，远处也看得清。 */
        private void buildPin() {
            float[] prof = {2.8f, 0, 4.5f, -3, 5.8f, -8, 6.0f, -12, 5.2f, -17, 3.4f, -22, 2.4f, -26, 3.0f, -30, 3.3f, -33, 2.6f, -36.5f, 0, -38};
            pinPath.reset();
            pinPath.moveTo(-prof[0] * 1.35f, prof[1]);
            for (int i = 0; i < prof.length; i += 2) pinPath.lineTo(-prof[i] * 1.35f, prof[i + 1]);
            for (int i = prof.length - 2; i >= 0; i -= 2) pinPath.lineTo(prof[i] * 1.35f, prof[i + 1]);
            pinPath.close();
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            for (Score s : scores) s.reset();
            cur = 0; newRecord = false; shownTotal = 0;
            ui.fx.clear();
            resultMood = Toon.IDLE;
            state = PLAY;
            startThrow(true);
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void startThrow(boolean rack) {
            if (rack) { lane.rack(); phase = RACK; } else phase = POS;
            phaseT = 0;
            posX = 0; posV = 0; aimA = 0; spin = 0; power = 0;
            left = right = false;
            lane.rolling = false; lane.bz = BALL_Z0; lane.bx = 0; lane.gutter = false;
        }

        private void settle() {
            Score sc = scores[cur];
            int before = sc.standing;
            boolean fresh = before == 10;
            int k = Math.min(before, lane.knocked());
            frameEnded = sc.add(k);
            scorePulse = 1;
            resultStrike = false;
            if (fresh && k == 10) {
                resultBig = "全中！"; resultSmall = "10 个瓶全倒啦"; resultStrike = true;
                sound(Sfx.STRIKE); shake = 0.3f;
                confetti(800, 330, 90);
                resultMood = Toon.HAPPY;
            } else if (!fresh && k == before) {
                resultBig = "补中！"; resultSmall = "剩下的全打倒了";
                sound(Sfx.SPARE);
                confetti(800, 330, 45);
                resultMood = Toon.HAPPY;
            } else if (k == 0 && lane.gutter) {
                resultBig = "滑进沟里啦"; resultSmall = "没关系，下一球加油！"; sound(Sfx.AWW);
                resultMood = Toon.SAD;
            } else if (k == 0) {
                resultBig = "差一点点！"; resultSmall = "瞄准中间试试"; sound(Sfx.AWW);
                resultMood = Toon.SAD;
            } else {
                resultBig = k + " 个！"; resultSmall = k >= 7 ? "好厉害！" : "继续加油！"; sound(Sfx.GOOD);
                resultMood = k >= 7 ? Toon.HAPPY : Toon.WAVE;
            }
            if (resultMood == Toon.HAPPY) crit[cur].land(1); else crit[cur].poke();
            needRack = sc.freshRack();
            phase = RESULT; phaseT = 0;
        }

        private void afterSweep() {
            if (frameEnded) {
                // 下一个人（每格轮流）
                int next = cur;
                for (int i = 1; i <= players; i++) {
                    int p = (cur + i) % players;
                    if (!scores[p].over) { next = p; break; }
                }
                boolean allOver = true;
                for (int p = 0; p < players; p++) if (!scores[p].over) allOver = false;
                if (allOver) { gameOver(); return; }
                if (next != cur || players > 1) {
                    cur = next;
                    shownTotal = scores[cur].total();
                    if (players > 1) { state = TURN; cardT = 0; sound(Sfx.TURN); }
                }
                startThrow(true);
            } else {
                if (needRack) startThrow(true);
                else { lane.clearFallen(); startThrow(false); }
            }
        }

        private void gameOver() {
            state = OVER; cardT = -0.2f;
            for (Critter k : crit) k.land(1);
            int top = 0;
            for (int p = 0; p < players; p++) top = Math.max(top, scores[p].total());
            if (top > best) { best = top; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
            confetti(800, 300, 70);
        }

        void onLeave() {
            hidden = true;
            left = right = false;
            if (state == PLAY || state == TURN) { resumeState = state; state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY || state == TURN) {
                resumeState = state; state = PAUSE; cardT = 0;
                left = right = false;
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

        boolean keyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { left = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { right = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { left = true; return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { right = true; return true; }
                if (isOk(k)) {
                    if (repeat > 0 || phaseT < 0.2f) return true;
                    switch (phase) {
                        case POS: phase = AIM; phaseT = 0; sound(Sfx.CLICK); break;
                        case AIM: phase = baby ? POWER : SPIN; phaseT = 0; sound(Sfx.CLICK); break;
                        case SPIN: phase = POWER; phaseT = 0; sound(Sfx.CLICK); break;
                        case POWER: roll(); break;
                    }
                    return true;
                }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (cardT < 0.1f) return true;
                switch (state) {
                    case TITLE: newGame(); break;
                    case TURN: state = PLAY; sound(Sfx.CLICK); break;
                    case PAUSE:
                        state = resumeState; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                        break;
                    case OVER: state = TITLE; cardT = 0; sound(Sfx.CLICK); break;
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        players = Math.max(1, Math.min(4, players + d));
                        prefs.edit().putInt("players", players).apply();
                        pickPulse = 1; sound(Sfx.MOVE);
                        crit[players - 1].poke();
                    } else if (state == PAUSE && d < 0) newGame();
                    return true;
                }
            }
            return false;
        }

        private void roll() {
            float sp = baby ? 6f + 2f * power : 5.5f + 3.5f * power;
            lane.throwBall(posX, aimA, sp, baby ? 0 : spin);
            lane.bz = BALL_Z0;
            phase = ROLL; phaseT = 0;
            gutterSaid = false;
            sound(Sfx.ROLL);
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
            ui.fx.update(dt);
            updateCritters(dt);
            cardT = Math.min(5, cardT + dt);   // 秒；ui.beginCard 内部按 0.38 秒做淡入 + 升起 + 回弹
            shake = Math.max(0, shake - dt);
            pickPulse = Math.max(0, pickPulse - dt * 4);
            scorePulse = Math.max(0, scorePulse - dt * 3);
            pinSoundT = Math.max(0, pinSoundT - dt);
            int tot = scores[cur].total();
            shownTotal += (tot - shownTotal) * Math.min(1, dt * 8);
            if (Math.abs(tot - shownTotal) < 0.5f) shownTotal = tot;
            if (state == PAUSE || state == TITLE || state == OVER) { camZ += (0 - camZ) * Math.min(1, dt * 2); return; }
            if (state != PLAY) return;
            phaseT += dt;

            switch (phase) {
                case RACK:
                    if (phaseT > 0.75f) { phase = POS; phaseT = 0; }
                    break;
                case POS: {
                    int dir = (right ? 1 : 0) - (left ? 1 : 0);
                    if (dir != 0) posV += dir * 3.2f * dt; else posV *= (float) Math.exp(-10 * dt);   // 按住加速，松手滑一下停
                    posV = Math.max(-0.9f, Math.min(0.9f, posV));
                    posX += posV * dt;
                    if (Math.abs(posX) > 0.4f) { posX = Math.signum(posX) * 0.4f; posV = 0; }
                    lane.bx = posX;
                    break;
                }
                case AIM:
                    aimA = MAX_AIM * (float) Math.sin(phaseT * Math.PI * 2 / (baby ? 3.4f : 2.6f));
                    break;
                case SPIN:
                    spin = (float) Math.sin(phaseT * Math.PI * 2 / 2.2f);
                    break;
                case POWER:
                    power = 0.5f - 0.5f * (float) Math.cos(phaseT * Math.PI * 2 / (baby ? 2.6f : 1.8f));
                    break;
                case ROLL:
                    lane.step(dt);
                    spinAng += lane.spin * dt * 200;
                    if (lane.pinHit > 0.3f && pinSoundT <= 0) { sound(Sfx.PINS); pinSoundT = 0.12f; if (lane.pinHit > 2) shake = Math.max(shake, 0.12f); }
                    if (lane.bumperHit > 0.05f) sound(Sfx.BUMP);
                    if (lane.gutter && !gutterSaid) { gutterSaid = true; sound(Sfx.GUTTER); }
                    if (lane.settled() || phaseT > 14) settle();
                    break;
                case RESULT:
                    lane.step(dt);
                    if (phaseT > (resultStrike ? 1.8f : 1.3f)) { phase = SWEEP; phaseT = 0; sound(Sfx.SWEEP); }
                    break;
                case SWEEP:
                    if (phaseT > 1.3f) afterSweep();
                    break;
            }
            // 镜头：球滚出去时跟着往前推，等下一球时退回来
            float target = 0;
            if (phase == ROLL) target = Math.max(0, Math.min(8.5f, lane.bz - 3));
            else if (phase == RESULT || phase == SWEEP) target = camZ;
            camZ += (target - camZ) * Math.min(1, dt * (phase == ROLL ? 2.4f : 2.0f));
        }

        private void confetti(float x, float y, int n) {
            ui.fx.burst(x, y, 0, n * 3 / 4, Ui.Fx.CONFETTI);
            ui.fx.burst(x, y, 0xFFFFD54F, n / 4);
        }

        /** 小动物跟着出球的阶段换动作：挪位置走路、瞄准想一想、结果出来开心或难过。 */
        private void updateCritters(float dt) {
            for (int i = 0; i < 4; i++) {
                Critter k = crit[i];
                int pose = Toon.IDLE;
                k.face = 1;
                if (state == TITLE) pose = i < players ? Toon.WAVE : Toon.IDLE;
                else if (state == OVER) pose = Toon.HAPPY;
                else if (i == cur) {
                    if (state == TURN) pose = Toon.WAVE;
                    else if (state == PLAY) {
                        switch (phase) {
                            case POS:
                                if (Math.abs(posV) > 0.05f) { pose = Toon.WALK; k.face = posV > 0 ? 1 : -1; }
                                break;
                            case AIM: case SPIN: case POWER: pose = Toon.THINK; break;
                            case RESULT: pose = resultMood; break;
                            case SWEEP: pose = resultMood == Toon.SAD ? Toon.IDLE : resultMood; break;
                        }
                    }
                }
                k.pose = pose;
                k.update(dt);
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n = 7.5625f, d = 2.75f;
            if (t < 1 / d) return n * t * t;
            if (t < 2 / d) { t -= 1.5f / d; return n * t * t + 0.75f; }
            if (t < 2.5f / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
            t -= 2.625f / d; return n * t * t + 0.984375f;
        }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }

        // ------------------------------------------------------------ 透视

        private float dOf(float z) { return Math.max(0.6f, z - camZ + D0); }
        private float px(float x, float z) { return 800 + x * K / dOf(z); }
        private float py(float z) { return HOR + CAM_H * K / dOf(z); }
        private float kz(float z) { return K / dOf(z); }   // 1 米在这个深度是多少像素

        private float nearZ() { return camZ - 0.62f; }

        private void quad(Canvas c, float x1, float x2, float z1, float z2, int color) {
            z1 = Math.max(z1, nearZ());
            if (z2 <= z1) return;
            path.reset();
            path.moveTo(px(x1, z1), py(z1));
            path.lineTo(px(x2, z1), py(z1));
            path.lineTo(px(x2, z2), py(z2));
            path.lineTo(px(x1, z2), py(z2));
            path.close();
            paint.setColor(color);
            c.drawPath(path, paint);
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float s0 = Math.min(w / W, h / H);
            ui.frame(s0, (w - W * s0) / 2, (h - H * s0) / 2, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake * s : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 22 * shake * s : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(40, 22, 70), Color.rgb(18, 12, 34), Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            drawAlley(c);
            drawObjects(c);
            if (state == PLAY && (phase == POS || phase == AIM || phase == SPIN || phase == POWER)) drawGuide(c);
            if (state == PLAY && (phase == RESULT || phase == SWEEP && phaseT < 0.4f)) drawResult(c);
            if (state == PLAY || state == PAUSE || state == TURN) drawHud(c);
            c.restore();
            // 以下用 ui 的虚拟坐标（不跟着震屏）
            ui.fx.draw(c);
            if (state == PLAY || state == PAUSE || state == TURN) {
                drawPills(c);
                crit[cur].draw(c, ui.X(118), ui.Y(888), 190 * ui.s);   // 当前玩家的小动物站在左下角给自己加油
            }
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        private void drawAlley(Canvas c) {
            float farZ = Lane.PIT_Z + 0.35f;
            float wallY = py(farZ);
            // 后墙：深色，上面一排一闪一闪的小灯
            paint.setColor(Color.rgb(30, 20, 56));
            c.drawRect(-200, -100, W + 200, wallY, paint);
            float lw = (Lane.HALF + Lane.GUTTER) * kz(farZ);
            paint.setColor(Color.rgb(55, 36, 96));
            rect.set(800 - lw * 1.6f, wallY - 0.75f * kz(farZ), 800 + lw * 1.6f, wallY);
            c.drawRoundRect(rect, 16, 16, paint);
            for (int i = 0; i < 9; i++) {
                float x = 800 - lw * 1.4f + i * lw * 2.8f / 8;
                float on = 0.5f + 0.5f * (float) Math.sin(time * 3 + i * 0.8f);
                paint.setColor(Color.argb((int) (120 + 135 * on), 255, 213, 79));
                c.drawCircle(x, wallY - 0.62f * kz(farZ), 0.03f * kz(farZ) + 3, paint);
            }
            text.setTextSize(0.16f * kz(farZ));
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("★ 保龄球 ★", 800, wallY - 0.3f * kz(farZ), text);
            // 旁边的球道（暗一点）
            for (int sd = -1; sd <= 1; sd += 2) {
                float cx = sd * 2.05f;
                quad(c, cx - Lane.HALF, cx + Lane.HALF, -3, Lane.PIT_Z, Color.rgb(120, 86, 60));
                quad(c, cx - Lane.HALF - Lane.GUTTER, cx - Lane.HALF, -3, Lane.PIT_Z, Color.rgb(40, 34, 50));
                quad(c, cx + Lane.HALF, cx + Lane.HALF + Lane.GUTTER, -3, Lane.PIT_Z, Color.rgb(40, 34, 50));
            }
            // 分隔板（霓虹灯条）
            for (int sd = -1; sd <= 1; sd += 2) {
                float x0 = sd * (Lane.HALF + Lane.GUTTER), x1 = sd * (Lane.HALF + Lane.GUTTER + 0.36f);
                quad(c, Math.min(x0, x1), Math.max(x0, x1), -3, farZ, Color.rgb(48, 32, 84));
                float glow = 0.6f + 0.4f * (float) Math.sin(time * 2 + sd);
                paint.setStrokeWidth(5);
                paint.setColor(Color.argb((int) (200 * glow), sd < 0 ? 240 : 79, sd < 0 ? 98 : 195, sd < 0 ? 146 : 247));
                float z0 = nearZ();
                c.drawLine(px(x0 * 1.02f, z0), py(z0), px(x0 * 1.02f, farZ), py(farZ), paint);
            }
            // 坑
            quad(c, -Lane.HALF - Lane.GUTTER, Lane.HALF + Lane.GUTTER, Lane.PIT_Z, farZ, Color.rgb(20, 14, 30));
            // 沟
            quad(c, -Lane.HALF - Lane.GUTTER, -Lane.HALF, -3, Lane.PIT_Z, Color.rgb(60, 56, 72));
            quad(c, Lane.HALF, Lane.HALF + Lane.GUTTER, -3, Lane.PIT_Z, Color.rgb(60, 56, 72));
            quad(c, -Lane.HALF - Lane.GUTTER * 0.7f, -Lane.HALF - Lane.GUTTER * 0.3f, -3, Lane.PIT_Z, Color.rgb(44, 40, 56));
            quad(c, Lane.HALF + Lane.GUTTER * 0.3f, Lane.HALF + Lane.GUTTER * 0.7f, -3, Lane.PIT_Z, Color.rgb(44, 40, 56));
            // 助跑区 + 球道 + 瓶区
            quad(c, -Lane.HALF, Lane.HALF, -3, FOUL_Z, Color.rgb(222, 184, 135));
            quad(c, -Lane.HALF, Lane.HALF, FOUL_Z, Lane.HEAD_Z - 0.5f, Color.rgb(205, 156, 102));
            quad(c, -Lane.HALF, Lane.HALF, Lane.HEAD_Z - 0.5f, Lane.PIT_Z, Color.rgb(226, 182, 128));
            // 木板缝
            paint.setStrokeWidth(1.5f);
            paint.setColor(Color.argb(45, 90, 50, 20));
            float z0 = nearZ();
            for (int i = 1; i < 20; i++) {
                float x = -Lane.HALF + i * Lane.HALF * 2 / 20;
                c.drawLine(px(x, z0), py(z0), px(x, Lane.PIT_Z), py(Lane.PIT_Z), paint);
            }
            // 地板的反光
            quad(c, -Lane.HALF * 0.5f, -Lane.HALF * 0.2f, 1, Lane.HEAD_Z - 1, Color.argb(30, 255, 255, 255));
            // 犯规线
            quad(c, -Lane.HALF, Lane.HALF, FOUL_Z - 0.03f, FOUL_Z + 0.03f, Color.rgb(198, 40, 40));
            // 小圆点和箭头（瞄准用）
            for (int i = -3; i <= 3; i++) {
                float x = i * 0.135f;
                if (2.2f > nearZ()) {
                    paint.setColor(Color.rgb(90, 50, 30));
                    c.drawCircle(px(x, 2.2f), py(2.2f), 0.018f * kz(2.2f), paint);
                }
                float az = 4.6f + Math.abs(i) * 0.3f;
                if (az > nearZ()) {
                    path.reset();
                    path.moveTo(px(x, az + 0.25f), py(az + 0.25f));
                    path.lineTo(px(x - 0.03f, az), py(az));
                    path.lineTo(px(x + 0.03f, az), py(az));
                    path.close();
                    paint.setColor(Color.rgb(90, 50, 30));
                    c.drawPath(path, paint);
                }
            }
            // 宝宝模式的挡板
            if (baby) {
                for (int sd = -1; sd <= 1; sd += 2) {
                    float x = sd * (Lane.HALF + 0.015f);
                    float zA = Math.max(0.2f, nearZ()), zB = Lane.PIT_Z - 0.1f;
                    float hA = 0.06f * kz(zA), hB = 0.06f * kz(zB);
                    path.reset();
                    path.moveTo(px(x, zA), py(zA));
                    path.lineTo(px(x, zB), py(zB));
                    path.lineTo(px(x, zB), py(zB) - hB);
                    path.lineTo(px(x, zA), py(zA) - hA);
                    path.close();
                    paint.setColor(Color.rgb(255, 202, 40));
                    c.drawPath(path, paint);
                    paint.setStrokeWidth(3);
                    paint.setColor(Color.rgb(66, 165, 245));
                    c.drawLine(px(x, zA), py(zA) - hA, px(x, zB), py(zB) - hB, paint);
                }
            }
        }

        /** 瓶和球按远近排序后从远往近画。 */
        private void drawObjects(Canvas c) {
            for (int i = 0; i < 10; i++) order[i] = i;
            for (int i = 1; i < 10; i++) {   // 插入排序，z 大的（远的）先画
                int v = order[i], j = i - 1;
                while (j >= 0 && lane.pins[order[j]].z < lane.pins[v].z) { order[j + 1] = order[j]; j--; }
                order[j + 1] = v;
            }
            boolean showBall = state != TITLE && state != OVER && phase != RACK && phase != SWEEP && lane.bz < Lane.PIT_Z + 0.2f
                    && !(phase == RESULT && !lane.rolling);
            boolean ballDrawn = !showBall;
            // 扫瓶的横杆
            float sweepE = 0;
            if (state == PLAY && phase == SWEEP) {
                sweepE = phaseT < 0.4f ? easeOutCubic(phaseT / 0.4f) : phaseT < 0.95f ? 1 : 1 - easeInCubic(clamp01((phaseT - 0.95f) / 0.35f));
            }
            for (int oi = 0; oi < 10; oi++) {
                Lane.Pin p = lane.pins[order[oi]];
                if (!ballDrawn && lane.bz > p.z) { drawBall(c); ballDrawn = true; }
                if (p.removed || p.gone) continue;
                float zo = 0, alpha = 1, lift = 0;
                if (state == PLAY && phase == SWEEP && (p.down || needRack || frameEnded)) {
                    float u = easeInCubic(clamp01((phaseT - 0.4f) / 0.5f));   // 横杆把瓶推进坑里
                    zo = u * 1.6f; alpha = 1 - u;
                }
                if (state == PLAY && phase == RACK) lift = (1 - easeOutBounce(clamp01(phaseT / 0.7f))) * 0.9f;
                if (alpha <= 0.02f) continue;
                drawPin(c, p, zo, alpha, lift);
            }
            if (!ballDrawn) drawBall(c);
            if (sweepE > 0.01f) {
                float z = Lane.HEAD_Z - 0.45f + (phaseT > 0.4f && phaseT < 0.95f ? easeInOutCubic(clamp01((phaseT - 0.4f) / 0.5f)) * 1.3f : phaseT >= 0.95f ? 1.3f : 0);
                float hgt = (1 - sweepE) * 0.9f + 0.05f;
                float k = kz(z);
                rect.set(px(-Lane.HALF - 0.08f, z), py(z) - (hgt + 0.12f) * k, px(Lane.HALF + 0.08f, z), py(z) - hgt * k);
                paint.setColor(Color.rgb(176, 190, 197));
                c.drawRoundRect(rect, 6, 6, paint);
                paint.setColor(Color.rgb(120, 144, 156));
                rect.top = rect.bottom - 0.03f * k;
                c.drawRect(rect, paint);
            }
        }

        private void drawPin(Canvas c, Lane.Pin p, float zo, float alpha, float lift) {
            float z = p.z + zo;
            if (z < nearZ() + 0.3f) return;
            float k = kz(z), bx = px(p.x, z), by = py(z) - lift * k;
            int a = (int) (255 * alpha);
            // 影子
            paint.setColor(Color.argb((int) (60 * alpha), 0, 0, 0));
            rect.set(bx - 0.07f * k, by - 0.02f * k, bx + 0.07f * k, by + 0.02f * k);
            c.drawOval(rect, paint);
            float scale = k / 100f;
            c.save();
            c.translate(bx, by);
            if (p.down) {
                float t = clamp01(p.fallT / 0.45f);
                float e = t < 0.75f ? easeInCubic(t / 0.75f) : 1 - 0.07f * (float) Math.sin((t - 0.75f) / 0.25f * Math.PI);
                float side = (float) Math.sin(p.dir), fwd = (float) Math.cos(p.dir);
                c.rotate(e * 90 * side);
                c.scale(1, 1 - e * Math.abs(fwd) * 0.78f);
            } else if (p.wob > 0) {
                c.rotate((float) Math.sin(time * 28) * p.wob * 7);
            }
            c.scale(scale, scale);
            // 深色描边 → 白色瓶身 → 右侧和底部的暗面 → 红条 → 左上高光
            ol.setAlpha(a);
            ol.setStrokeWidth(Math.max(1.6f, 1.6f / scale));
            c.drawPath(pinPath, ol);
            paint.setColor(Color.argb(a, 250, 250, 250));
            c.drawPath(pinPath, paint);
            c.save();
            c.clipPath(pinPath);
            paint.setColor(Color.argb((int) (60 * alpha), 70, 50, 100));
            c.drawRect(3.2f, -40, 10, 2, paint);
            paint.setColor(Color.argb((int) (45 * alpha), 70, 50, 100));
            c.drawRect(-10, -6, 10, 2, paint);
            paint.setColor(Color.argb(a, 229, 57, 53));   // 脖子上的两道红条
            c.drawRect(-6, -26.5f, 6, -25.0f, paint);
            c.drawRect(-6, -24.3f, 6, -22.8f, paint);
            c.restore();
            paint.setColor(Color.argb((int) (200 * alpha), 255, 255, 255));
            rect.set(-5.4f, -17, -3.0f, -7);
            c.drawRoundRect(rect, 1.2f, 1.2f, paint);
            c.drawCircle(-2.4f, -33.4f, 1.1f, paint);
            c.restore();
        }

        private void drawBall(Canvas c) {
            float z = lane.bz;
            if (z < nearZ() + 0.15f) return;
            float k = kz(z), r = Lane.BALL_R * k;
            float x = px(lane.bx, z), y = py(z) - r;
            if (lane.gutter) y += r * 0.45f;
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(x - r, py(z) - r * 0.25f, x + r, py(z) + r * 0.25f);
            c.drawOval(rect, paint);
            int col = PCOL[cur];
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(x, y, r + Math.max(1.5f, r * 0.07f), paint);
            paint.setColor(Toon.dark(col, 0.72f));
            c.drawCircle(x, y, r, paint);
            paint.setColor(col);
            c.drawCircle(x - r * 0.08f, y - r * 0.1f, r * 0.86f, paint);
            paint.setColor(Toon.light(col, 0.25f));
            c.drawCircle(x - r * 0.2f, y - r * 0.26f, r * 0.5f, paint);
            // 指孔：往前滚的时候跟着转
            float rollA = lane.rollDist / Lane.BALL_R;
            c.save();
            c.rotate(spinAng, x, y);
            for (int i = 0; i < 3; i++) {
                double a = rollA + (i == 2 ? 0.5 : 0);
                float vis = (float) Math.cos(a);
                if (vis <= 0.1f) continue;
                float hx = x + (i == 0 ? -0.22f : i == 1 ? 0.22f : 0) * r;
                float hy = y - (float) Math.sin(a) * r * 0.55f + (i == 2 ? r * 0.25f : 0);
                paint.setColor(Color.argb((int) (200 * vis), 20, 20, 30));
                rect.set(hx - r * 0.1f, hy - r * 0.1f * vis, hx + r * 0.1f, hy + r * 0.1f * vis);
                c.drawOval(rect, paint);
            }
            c.restore();
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(x - r * 0.38f, y - r * 0.42f, r * 0.18f, paint);
        }

        /** 瞄准线：从球往前的一串点（宝宝模式一直画到瓶前）。 */
        private void drawGuide(Canvas c) {
            float a = phase == POS ? 0 : aimA;
            float sp = phase == SPIN || phase == POWER ? spin : 0;
            if (baby) sp = 0;
            float zEnd = baby ? Lane.HEAD_Z - 0.3f : 7.5f;
            float show = phase == POS ? 0.45f : easeOutCubic(clamp01(phaseT / 0.35f));
            float x = posX, vx = (float) Math.sin(a) * 7, vz = (float) Math.cos(a) * 7, z = BALL_Z0;
            float step = 0.02f;
            int idx = 0;
            float nextDot = BALL_Z0 + 0.6f;
            while (z < zEnd * show + BALL_Z0 * (1 - show) && idx < 2000) {
                float hook = Math.max(0, Math.min(1, (z - 5) / 7f));
                vx += sp * 0.24f * hook * step;
                x += vx * step; z += vz * step;
                idx++;
                if (z >= nextDot) {
                    nextDot += 0.55f;
                    float u = 1 - (z - BALL_Z0) / (zEnd + 1);
                    paint.setColor(Color.argb((int) (230 * u), 255, 235, 59));
                    c.drawCircle(px(x, z), py(z), Math.max(2.5f, 0.022f * kz(z)), paint);
                }
            }
            // 站位时左右的小箭头
            if (phase == POS) {
                float bx = px(posX, BALL_Z0), by = py(BALL_Z0) - Lane.BALL_R * kz(BALL_Z0);
                float bob = (float) Math.sin(time * 5) * 6;
                text.setTextSize(48);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("◀", bx - 110 - bob, by + 16, text);
                c.drawText("▶", bx + 110 + bob, by + 16, text);
            }
        }

        private void drawResult(Canvas c) {
            float t = phase == RESULT ? phaseT : 2;
            float k = easeOutBack(clamp01(t / 0.35f));
            float fade = phase == SWEEP ? 1 - clamp01(phaseT / 0.4f) : 1;
            float y = 360 - 20 * easeOutCubic(clamp01(t / 1.2f));
            c.save();
            c.scale(k, k, 800, y);
            float size = resultStrike ? 130 : 96;
            text.setTextSize(size);
            text.setColor(Color.argb((int) (130 * fade), 0, 0, 0));
            c.drawText(resultBig, 806, y + 6, text);
            int col = Color.WHITE;
            if (resultStrike) {
                float f = 0.5f + 0.5f * (float) Math.sin(time * 12);
                col = Color.rgb(255, (int) (213 + 42 * f), (int) (79 + 176 * f));
            }
            text.setColor((col & 0x00FFFFFF) | ((int) (255 * fade) << 24));
            c.drawText(resultBig, 800, y, text);
            text.setTextSize(42);
            text.setColor(Color.argb((int) (230 * fade), 255, 241, 118));
            c.drawText(resultSmall, 800, y + 70, text);
            c.restore();
        }

        // ------------------------------------------------------------ HUD

        /** 左上角的胶囊：玩家（带小动物头像）、第几格第几球、宝宝模式。宽度固定。 */
        private void drawPills(Canvas c) {
            Score sc = scores[cur];
            ui.pill(c, 24, 16, 200, "", (cur + 1) + "P " + NAME[cur].substring(NAME[cur].length() - 2), PCOL[cur], 0);
            crit[cur].shadow = false;
            crit[cur].draw(c, ui.X(24 + 32), ui.Y(16 + 58), 58 * ui.s);
            crit[cur].shadow = true;
            int f = Math.min(9, sc.frame);
            ui.pill(c, 24, 92, 330, null, "第 " + (f + 1) + " 格 · 第 " + (sc.ball + 1) + " 球", 0xFF5C6BC0, 0);
            if (baby) ui.pill(c, 24, 168, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawHud(Canvas c) {
            Score sc = scores[cur];
            drawSheet(c, sc, 380, 14, true);
            // 底部操作提示 / 摆动条
            if (state != PLAY) return;
            String hint = null;
            switch (phase) {
                case POS: hint = "◀ ▶ 挪位置　　OK 确定"; break;
                case AIM: hint = "箭头在摆动，OK 定方向"; drawSwing(c, aimA / MAX_AIM, "方向", false); break;
                case SPIN: hint = "OK 定旋转（往哪边拐）"; drawSwing(c, spin, "旋转", false); break;
                case POWER: hint = "OK 出球！"; drawSwing(c, power, "力气", true); break;
            }
            if (hint != null) {
                text.setTextSize(30);
                text.setColor(Color.argb(230, 255, 255, 255));
                c.drawText(hint, 800, phase == POS ? 870 : 814, text);
            }
        }

        /** 底部的摆动条：方向 / 旋转是从中间往两边摆，力气是从左往右涨。 */
        private void drawSwing(Canvas c, float v, String label, boolean fill) {
            float bw = 560, bx = 800 - bw / 2, by = 836, bh = 30;
            paint.setColor(Color.argb(130, 0, 0, 0));
            rect.set(bx - 8, by - 8, bx + bw + 8, by + bh + 8);
            c.drawRoundRect(rect, 23, 23, paint);
            if (fill) {
                for (int i = 0; i < 28; i++) {
                    float u = i / 28f;
                    int col = u < 0.5f ? Color.rgb((int) (102 + 153 * u * 2), (int) (187 + 48 * u * 2), (int) (106 - 47 * u * 2))
                            : Color.rgb(255, (int) (235 - 123 * (u - 0.5f) * 2), (int) (59 + 8 * (u - 0.5f) * 2));
                    paint.setColor(u <= v ? col : Color.argb(50, 255, 255, 255));
                    rect.set(bx + bw * u + 2, by, bx + bw * (u + 1 / 28f) - 2, by + bh);
                    c.drawRoundRect(rect, 6, 6, paint);
                }
            } else {
                paint.setColor(Color.argb(60, 255, 255, 255));
                rect.set(bx, by, bx + bw, by + bh);
                c.drawRoundRect(rect, 15, 15, paint);
                paint.setColor(Color.argb(140, 255, 255, 255));
                c.drawRect(800 - 2, by - 4, 800 + 2, by + bh + 4, paint);
                float mx = 800 + v * bw / 2;
                paint.setColor(Color.rgb(255, 235, 59));
                c.drawCircle(mx, by + bh / 2, 22, paint);
                paint.setColor(Color.rgb(255, 160, 0));
                c.drawCircle(mx, by + bh / 2, 12, paint);
            }
            text.setTextSize(30);
            text.setColor(Color.WHITE);
            text.setTextAlign(Paint.Align.RIGHT);
            c.drawText(label, bx - 26, by + 26, text);
            text.setTextAlign(Paint.Align.CENTER);
        }

        /** 记分表：10 格 + 总分。每格上面是每球的符号，下面是累计分。宽度全部固定。 */
        private void drawSheet(Canvas c, Score sc, float x0, float y0, boolean live) {
            float bw = 100, bw10 = 140, tw = 140, h = 100;
            int[] tot = sc.totals();
            float x = x0;
            for (int f = 0; f < 10; f++) {
                float w = f == 9 ? bw10 : bw;
                boolean curF = live && f == sc.frame && !sc.over;
                paint.setColor(curF ? Color.argb(230, 255, 248, 225) : Color.argb(215, 250, 250, 250));
                rect.set(x + 2, y0, x + w - 2, y0 + h);
                c.drawRoundRect(rect, 10, 10, paint);
                if (curF) {   // 当前格：一圈慢慢呼吸的金边
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5);
                    paint.setColor(Color.argb((int) (160 + 90 * Math.sin(time * 4)), 255, 179, 0));
                    c.drawRoundRect(rect, 10, 10, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                text.setTextSize(20);
                text.setColor(Color.rgb(120, 120, 140));
                c.drawText(String.valueOf(f + 1), x + 18, y0 + 22, text);
                int cells = f == 9 ? 3 : 2;
                float cw = 34;
                for (int r = 0; r < cells; r++) {
                    float cx = x + w - 2 - cw * (cells - r) + cw / 2 - 2;
                    paint.setColor(Color.rgb(224, 224, 232));
                    rect.set(cx - cw / 2 + 2, y0 + 4, cx + cw / 2 - 2, y0 + 40);
                    c.drawRoundRect(rect, 6, 6, paint);
                    String m = sc.mark(f, r);
                    text.setTextSize(26);
                    text.setColor(m.equals("X") ? Color.rgb(229, 57, 53) : m.equals("/") ? Color.rgb(30, 136, 229) : Color.rgb(50, 50, 60));
                    c.drawText(m, cx, y0 + 32, text);
                }
                text.setTextSize(34);
                text.setColor(Color.rgb(40, 40, 50));
                if (tot[f] >= 0) c.drawText(String.valueOf(tot[f]), x + w / 2, y0 + 84, text);
                x += w;
            }
            paint.setColor(Color.argb(230, 255, 213, 79));
            rect.set(x + 6, y0, x + tw, y0 + h);
            c.drawRoundRect(rect, 12, 12, paint);
            text.setTextSize(22);
            text.setColor(Color.rgb(110, 76, 0));
            c.drawText("总分", x + 6 + (tw - 6) / 2, y0 + 28, text);
            float k = live ? 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI) : 1;
            c.save();
            c.scale(k, k, x + 6 + (tw - 6) / 2, y0 + 72);
            text.setTextSize(46);
            text.setColor(Color.rgb(60, 40, 0));
            c.drawText(String.valueOf(live ? Math.round(shownTotal) : sc.total()), x + 6 + (tw - 6) / 2, y0 + 86, text);
            c.restore();
        }

        // ------------------------------------------------------------ 卡片

        private static final int SUB = 0xFF8D6E63, SMALL = 0xFF9E8E96;

        private void drawCard(Canvas c) {
            float t = Math.max(0, cardT);
            float cw = 900, ch = state == PAUSE ? 520 : state == TURN || state == OVER && players > 1 ? 740 : 660, cx = W / 2;
            int accent = state == PAUSE ? 0xFF7E8CE0 : state == TURN ? PCOL[cur] : 0xFFFF9F43;
            ui.beginCard(c, t, cw, ch, accent);
            float top = H / 2 - ch / 2;
            String hint = "";
            switch (state) {
                case TITLE: {
                    ui.title(c, "保龄球", cx, top + 118, 84, 0xFFFF7043);
                    ui.center(c, "把球滚过去，打倒 10 个瓶", cx, top + 178, 38, SUB);
                    float k = 1 + 0.08f * (float) Math.sin(pickPulse * Math.PI);
                    c.save(); c.scale(k, k, ui.X(cx), ui.Y(top + 290));
                    for (int i = 0; i < players; i++)
                        crit[i].draw(c, ui.X(cx + (i - (players - 1) / 2f) * 130), ui.Y(top + 330), 130 * ui.s);
                    c.restore();
                    float ab = (float) Math.sin(time * 5) * 6;
                    ui.label(c, "◀", cx - 330 - ab, top + 300, 56, accent, 0, Paint.Align.CENTER);
                    ui.label(c, "▶", cx + 330 + ab, top + 300, 56, accent, 0, Paint.Align.CENTER);
                    ui.center(c, players + " 人", cx, top + 385, 42, Ui.INK);
                    ui.center(c, baby ? "两边有挡板，球不会掉进沟里" : "挪位置 → 定方向 → 定旋转 → 定力气", cx, top + 432, 30, SMALL);
                    if (best > 0) ui.center(c, "最高分 " + best, cx, top + 470, 30, SMALL);
                    hint = "按 OK 开始";
                    break;
                }
                case TURN: {
                    crit[cur].draw(c, ui.X(cx), ui.Y(top + 200), 150 * ui.s);
                    ui.title(c, "轮到 " + (cur + 1) + "P 啦！", cx, top + 268, 72, Toon.dark(PCOL[cur], 0.85f));
                    ui.center(c, "把遥控器交给" + NAME[cur] + "，第 " + (scores[cur].frame + 1) + " 格", cx, top + 320, 36, SUB);
                    ranking(c, top + 368, false);
                    hint = "按 OK 开始";
                    break;
                }
                case OVER: {
                    int win = 0;
                    for (int p = 1; p < players; p++) if (scores[p].total() > scores[win].total()) win = p;
                    crit[win].draw(c, ui.X(cx - 330), ui.Y(top + 150), 120 * ui.s);
                    ui.title(c, players > 1 ? (win + 1) + "P 获胜！" : "打完 10 格啦！", cx, top + 112, 76, 0xFFFF7043);
                    ui.center(c, players > 1 ? "大家都很棒！" + (newRecord ? " · 新纪录！" : "") : scores[0].total() + " 分" + (newRecord ? " · 新纪录！" : ""), cx, top + 168, 38, SUB);
                    if (players == 1) {
                        int tot = scores[0].total();
                        ui.stars(c, cx, top + 250, tot >= 150 ? 3 : tot >= 90 ? 2 : 1, 3, t);
                    } else ranking(c, top + 222, true);
                    hint = "真棒！按 OK 再来一局";
                    break;
                }
                case PAUSE: {
                    ui.title(c, "暂停", cx, top + 118, 80, accent);
                    crit[cur].draw(c, ui.X(cx - 300), ui.Y(top + 140), 100 * ui.s);
                    ui.center(c, (cur + 1) + "P · 第 " + (Math.min(9, scores[cur].frame) + 1) + " 格 · " + scores[cur].total() + " 分", cx, top + 190, 38, SUB);
                    ui.center(c, "◀ 重新开始", cx, top + 250, 32, SMALL);
                    hint = "按 OK 继续";
                    break;
                }
            }
            float bw = state == OVER ? 480 : 320;
            float pulse = 0.85f + 0.15f * (float) Math.sin(time * 4);
            ui.button(c, cx, top + ch - 135, bw, 84, hint, 0xFF4CAF50, pulse);
            ui.hints(c, top + ch - 48, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), "返回 退出");
            ui.endCard(c);
        }

        /** 每个人的分数一行，按分数从高到低（结算时带奖牌）。 */
        private void ranking(Canvas c, float y, boolean medals) {
            int[] idx = {0, 1, 2, 3};
            for (int i = 0; i < players; i++)
                for (int j = i + 1; j < players; j++)
                    if (scores[idx[j]].total() > scores[idx[i]].total()) { int t = idx[i]; idx[i] = idx[j]; idx[j] = t; }
            String[] medal = {"🥇", "🥈", "🥉", "🎖"};
            for (int i = 0; i < players; i++) {
                int p = medals ? idx[i] : i;
                float ry = y + i * 50;
                paint.setColor(p == cur && !medals ? Toon.light(PCOL[p], 0.75f) : 0xFFF5EFEC);
                rect.set(ui.X(W / 2 - 300), ui.Y(ry - 21), ui.X(W / 2 + 300), ui.Y(ry + 23));
                c.drawRoundRect(rect, 16 * ui.s, 16 * ui.s, paint);
                float nx = W / 2 - 280;
                if (medals && players > 1) { ui.label(c, medal[i], nx, ry + 12, 32, Ui.INK, 0, Paint.Align.LEFT); nx += 50; }
                crit[p].shadow = false;
                crit[p].draw(c, ui.X(nx + 22), ui.Y(ry + 22), 52 * ui.s);
                crit[p].shadow = true;
                ui.label(c, (p + 1) + "P " + NAME[p], nx + 54, ry + 12, 32, Toon.dark(PCOL[p], 0.8f), 0, Paint.Align.LEFT);
                ui.label(c, scores[p].total() + " 分", W / 2 + 280, ry + 12, 32, Ui.INK, 0, Paint.Align.RIGHT);
            }
        }

    }
}
