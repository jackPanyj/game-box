package com.jack.tvsprint;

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
 * 运动会：三个田径小项目，上下两条跑道同时比。
 *   100 米跑：◀ ▶ 左右交替连按，越快跑得越快（同一个键连按没用）。
 *   跨栏：同样左右交替跑，到栏架前按 OK 跳过去，碰倒栏架会慢下来。
 *   跳远：左右交替助跑，在白色起跳线前按 OK 起跳，再按一次 OK 定下起跳角度（45° 左右最远），踩线不算成绩。
 * 每项比完有颁奖台：第一名金牌、第二名银牌。「全能」模式三项连着比，最后看谁的金牌多。
 * 1 人：对电脑（遥控器、手柄都控制 1P）；2 人：遥控器是 1P，手柄是 2P（手柄的 L1 / R1 也能当左右键）。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：电脑跑得很慢，每下跑得更远，跨栏更好跳、碰栏不太减速，跳远到线自动起跳，最好成绩单独记。
 */
public class SprintActivity extends Activity {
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
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, PPM = 64, LANE_TOP = 112, LANE_H = 390, GROUND = 322, RUN_X = 470;
        private static final int TITLE = 0, PICK = 1, READY = 2, RUN = 3, FINISH = 4, CEREMONY = 5, PAUSE = 6, OVER = 7;
        private static final int DASH = 0, HURDLE = 1, LONG = 2, ALL = 3;
        private static final String[] EVENTS = {"100 米跑", "跨栏", "跳远", "全能（三项连比）"};
        private static final String[] PLAYERS = {"1 人：对电脑", "2 人：遥控器 vs 手柄"};
        private static final float RACE = 100, FOUL_LINE = 40, PIT_END = 54, JUMP_PEAK = 110, HURDLE_H = 56;
        private static final int[] JERSEY = {Color.rgb(239, 83, 80), Color.rgb(66, 165, 245)};
        private static final int CPU_JERSEY = Color.rgb(102, 187, 106);

        static final class Runner {
            float d, v, phase, jumpT = -1, jumpDur, stumbleT = 9, tapPulse, aiTarget, aiJumpAt, finishT, cam, h;
            int lastKey = -1, nextHurdle, ljPhase, wrongTaps;
            boolean finished, foul;
            float takeoffV, angleT, angle, airT, airVx, airVy, takeoffD, result, landT = -1;
            final boolean[] knocked = new boolean[8];
            final float[] knockT = new float[8];
        }

        static final class Bit { float x, y, vx, vy, life, max; int color, lane; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color, lane; }

        private final Runner[] rs = {new Runner(), new Runner()};
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String key = baby ? "_baby" : "";

        private int state = TITLE, pausedFrom = RUN, players, pick, event, readyStep;
        private float time, cardT, stateT, raceT, goAt, cheer, shake;
        private final int[] gold = new int[2], silver = new int[2];
        private int eventWinner = -1;   // -1 平手
        private boolean newRecord;
        private final float[] best = new float[3];

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("sprint", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            players = Math.max(0, Math.min(1, prefs.getInt("players", 0)));
            pick = Math.max(0, Math.min(3, prefs.getInt("pick", 3)));
            best[DASH] = prefs.getFloat("dash" + key, 0);
            best[HURDLE] = prefs.getFloat("hurdle" + key, 0);
            best[LONG] = prefs.getFloat("long" + key, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private boolean cpu(int i) { return players == 0 && i == 1; }

        private String name(int i) { return i == 0 ? "1P" : cpu(1) ? "电脑" : "2P"; }

        private int jersey(int i) { return cpu(i) ? CPU_JERSEY : JERSEY[i]; }

        private void startMeet() {
            gold[0] = gold[1] = silver[0] = silver[1] = 0;
            event = pick == ALL ? DASH : pick;
            if (musicOn && music != null) music.restart();
            startEvent();
        }

        private void startEvent() {
            for (Runner r : rs) {
                r.d = 0; r.v = 0; r.phase = 0; r.jumpT = -1; r.stumbleT = 9; r.lastKey = -1; r.nextHurdle = 0;
                r.finished = false; r.foul = false; r.ljPhase = 0; r.result = 0; r.landT = -1; r.h = 0; r.cam = -RUN_X; r.wrongTaps = 0;
                r.jumpDur = baby ? 0.66f : 0.52f;
                for (int k = 0; k < 8; k++) { r.knocked[k] = false; r.knockT[k] = 0; }
            }
            Runner a = rs[1];
            a.aiTarget = baby ? 4.0f + random.nextFloat() * 0.6f : 8.1f + random.nextFloat() * 0.8f;
            a.aiJumpAt = event == LONG ? FOUL_LINE - (baby ? 1.5f : 0.4f + random.nextFloat() * 1.4f) : 0;
            bits.clear(); pops.clear();
            state = READY; stateT = 0; readyStep = -1; raceT = 0; cheer = 0;
            goAt = 1.8f + random.nextFloat() * 0.5f;
        }

        void onLeave() {
            hidden = true;
            if (state == READY || state == RUN || state == FINISH) pause();
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void pause() {
            pausedFrom = state; state = PAUSE; cardT = 0;
            if (music != null) music.pause();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == READY || state == RUN || state == FINISH) { pause(); sound(Sfx.CLICK); return false; }
            if (state == PICK) { state = TITLE; cardT = 0.5f; sound(Sfx.CLICK); return false; }
            if (state == CEREMONY || state == OVER) { state = PICK; cardT = 0; if (music != null) music.pause(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == READY || state == RUN || state == FINISH) {
                if (repeat > 0) return true;
                int who = players == 1 && pad ? 1 : 0;
                if (state != RUN) return true;
                int side = -1;
                if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_BUTTON_L1) side = 0;
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_BUTTON_R1) side = 1;
                if (side >= 0) { step(who, side); return true; }
                if (isOk(k)) { action(who); return true; }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) { state = PICK; cardT = 0.3f; sound(Sfx.CLICK); }
                else if (state == PICK) { startMeet(); sound(Sfx.CLICK); }
                else if (state == PAUSE) {
                    state = pausedFrom; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CEREMONY && stateT > 1.2f) {
                    if (pick == ALL && event < LONG) { event++; startEvent(); sound(Sfx.CLICK); }
                    else if (pick == ALL) { state = OVER; cardT = -0.2f; sound(Sfx.MEDAL); }
                    else { state = PICK; cardT = 0; if (music != null) music.pause(); }
                } else if (state == OVER && cardT > 0.3f) { state = PICK; cardT = 0; if (music != null) music.pause(); }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK);
                    if (!musicOn && music != null) music.pause();
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT;
                    if (state == TITLE) { players = 1 - players; prefs.edit().putInt("players", players).apply(); cardT = Math.min(cardT, 0.75f); sound(Sfx.CLICK); }
                    else if (state == PICK) { pick = (pick + (left ? 3 : 1)) % 4; prefs.edit().putInt("pick", pick).apply(); cardT = Math.min(cardT, 0.75f); sound(Sfx.CLICK); }
                    else if (state == PAUSE && left) startEvent();
                    return true;
            }
            return false;
        }

        /** 左右交替按一下。 */
        private void step(int i, int side) {
            Runner r = rs[i];
            if (cpu(i) || r.finished || r.ljPhase > 0 || r.jumpT >= 0) return;
            if (side == r.lastKey) {   // 同一个键连按：不加速，偶尔提醒一下
                r.wrongTaps++;
                if (r.wrongTaps % 4 == 1) pop(i, RUN_X, GROUND - 190, "◀ ▶ 左右交替哦", Color.WHITE, 30);
                return;
            }
            r.lastKey = side;
            float gain = baby ? 1.05f : 0.85f;
            if (r.stumbleT < 0.4f) gain *= 0.4f;
            r.v = Math.min(11.5f, r.v + gain);
            r.tapPulse = 1;
            sound(Sfx.STEP);
        }

        private void action(int i) {
            Runner r = rs[i];
            if (cpu(i) || r.finished) return;
            if (event == HURDLE) jump(r, i);
            else if (event == LONG) {
                if (r.ljPhase == 0) takeoff(r, i);
                else if (r.ljPhase == 1) launch(r, i);
            }
        }

        private void jump(Runner r, int i) {
            if (r.jumpT >= 0 || r.finished) return;
            r.jumpT = 0;
            sound(Sfx.JUMP);
        }

        private void takeoff(Runner r, int i) {
            r.ljPhase = 1; r.angleT = 0; r.takeoffV = Math.max(r.v, 2.5f); r.takeoffD = Math.min(r.d, FOUL_LINE);
            r.d = r.takeoffD;
            sound(Sfx.READY);
        }

        private void launch(Runner r, int i) {
            r.ljPhase = 2; r.airT = 0;
            double a = Math.toRadians(r.angle);
            r.airVx = (float) Math.cos(a) * r.takeoffV; r.airVy = (float) Math.sin(a) * r.takeoffV;
            sound(Sfx.JUMP);
            float ad = Math.abs(r.angle - 44);
            if (ad < 5) pop(i, RUN_X, GROUND - 210, "好角度！", Color.rgb(255, 213, 79), 40);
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
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += (b.star ? 250 : 900) * dt;
                if (b.life <= 0) it.remove();
            }
            cardT = Math.min(1, cardT + dt / 0.4f);
            shake = Math.max(0, shake - dt);
            for (Runner r : rs) {
                r.tapPulse = Math.max(0, r.tapPulse - dt * 5);
                for (int k = 0; k < 8; k++) if (r.knocked[k]) r.knockT[k] = Math.min(1, r.knockT[k] + dt / 0.45f);
                if (r.landT >= 0) r.landT += dt;
            }
            if (state == PAUSE || state == TITLE || state == PICK || state == OVER) return;
            stateT += dt;
            if (state == CEREMONY) { cheer = Math.min(1, cheer + dt); return; }
            if (state == READY) {
                int stp = stateT < 0.9f ? 0 : stateT < goAt ? 1 : 2;
                if (stp != readyStep) {
                    readyStep = stp;
                    sound(stp == 2 ? Sfx.GO : Sfx.READY);
                    if (stp == 2) { state = RUN; stateT = 0; raceT = 0; pop(-1, 800, 540, "跑！", Color.WHITE, 120); }
                }
                camera(dt);
                return;
            }
            float slow = state == FINISH ? Math.max(0.25f, 1 - stateT * 0.6f) : 1;
            float sdt = dt * slow;
            raceT += sdt;
            for (int i = 0; i < 2; i++) updateRunner(i, sdt);
            camera(dt);
            cheer += ((rs[0].d > 80 || rs[1].d > 80 || state == FINISH ? 1 : 0.35f) - cheer) * Math.min(1, dt * 2);
            boolean done = rs[0].finished && rs[1].finished;
            if (state == RUN && done) { state = FINISH; stateT = 0; }
            if (state == RUN && (rs[0].finished || rs[1].finished) && raceT - firstFinish() > 25) {   // 有人一直不跑：25 秒后收尾
                for (int i = 0; i < 2; i++) if (!rs[i].finished) { rs[i].finished = true; rs[i].finishT = 999; rs[i].result = 0; rs[i].foul = event == LONG; }
            }
            if (state == FINISH && stateT > 1.6f) ceremony();
        }

        private float firstFinish() {
            float f = 1e9f;
            for (Runner r : rs) if (r.finished) f = Math.min(f, r.finishT);
            return f;
        }

        private void camera(float dt) {
            for (Runner r : rs) {
                float target = r.d * PPM - RUN_X;
                if (event == LONG && r.ljPhase >= 2) target = r.d * PPM - RUN_X - 120;
                r.cam += (target - r.cam) * Math.min(1, dt * 7);
            }
        }

        private void updateRunner(int i, float dt) {
            Runner r = rs[i];
            boolean ai = cpu(i);
            r.stumbleT += dt;
            if (event == LONG && r.ljPhase > 0) { updateLong(i, r, dt); return; }
            if (r.finished) {   // 冲线后慢慢减速
                r.v = Math.max(0, r.v - 6 * dt);
                r.d += r.v * dt; r.phase += r.v * dt * 1.25f;
                return;
            }
            if (ai) {
                float target = r.aiTarget;
                if (!baby && rs[0].d - r.d > 6) target += 0.6f;        // 落后太多：稍微追一追
                if (baby && r.d - rs[0].d > 3) target *= 0.7f;          // 宝宝模式：领先了就放慢
                if (r.stumbleT > 0.4f) r.v += (target - r.v) * Math.min(1, dt * 1.3f);
                if ((int) (r.phase * 2) != (int) ((r.phase + r.v * dt * 1.25f) * 2)) r.tapPulse = 1;
            } else {
                float drag = r.jumpT >= 0 ? 0.15f : 0.55f;
                r.v -= r.v * drag * dt;
                if (r.v < 0.05f) r.v = 0;
            }
            float prevD = r.d;
            r.d += r.v * dt;
            r.phase += r.v * dt * 1.25f;
            if (r.jumpT >= 0) {
                r.jumpT += dt;
                float t = r.jumpT / r.jumpDur;
                if (t >= 1) { r.jumpT = -1; r.h = 0; sound(Sfx.LAND); }
                else r.h = 4 * JUMP_PEAK * t * (1 - t);
            } else r.h = 0;
            if (event == HURDLE) {
                if (ai && r.jumpT < 0 && r.nextHurdle < 8) {
                    float hx = 15 + r.nextHurdle * 10;
                    float lead = r.v * r.jumpDur * 0.5f;
                    if (r.aiJumpAt == 0) r.aiJumpAt = baby ? 0 : (random.nextFloat() < 0.12f ? (random.nextBoolean() ? 1.6f : -1.9f) : (random.nextFloat() - 0.5f) * 0.5f);
                    if (hx - r.d <= lead + r.aiJumpAt) { jump(r, i); r.aiJumpAt = 0; }
                }
                while (r.nextHurdle < 8 && r.d >= 15 + r.nextHurdle * 10) {
                    int k = r.nextHurdle++;
                    if (r.h < HURDLE_H) {   // 没跳过去：栏架倒了，慢下来
                        r.knocked[k] = true; r.knockT[k] = 0;
                        r.v *= baby ? 0.75f : 0.45f; r.stumbleT = 0;
                        pop(i, RUN_X, GROUND - 200, "哎呀！", Color.rgb(255, 171, 145), 40);
                        sound(Sfx.KNOCK);
                        if (lane(i) == 0) shake = 0.12f;
                    } else {
                        float t = r.jumpT / r.jumpDur;
                        if (t > 0.38f && t < 0.62f) { r.v = Math.min(11.5f, r.v + 0.5f); pop(i, RUN_X, GROUND - 210, "漂亮！", Color.rgb(255, 213, 79), 38); }
                    }
                }
            }
            if (event == LONG) {
                if (ai && r.d >= r.aiJumpAt) { takeoff(r, i); r.angle = 0; return; }
                if (r.d >= FOUL_LINE) {
                    if (baby) { r.d = FOUL_LINE; takeoff(r, i); }   // 宝宝模式：到线自动起跳
                    else {
                        r.foul = true; r.finished = true; r.finishT = raceT; r.result = 0;
                        pop(i, RUN_X, GROUND - 200, "踩线啦，差一点点！", Color.rgb(255, 171, 145), 36);
                        sound(Sfx.FOUL);
                    }
                }
                return;
            }
            if (prevD < RACE && r.d >= RACE) {
                float frac = (RACE - prevD) / Math.max(1e-4f, r.d - prevD);
                r.finished = true; r.finishT = raceT - dt * (1 - frac); r.result = r.finishT;
                boolean first = !rs[1 - i].finished;
                pop(i, RUN_X, GROUND - 210, first ? "冲线！第一名！" : "冲线！", Color.rgb(255, 241, 118), 44);
                confetti(i, r.d * PPM, GROUND - 120, 26);
                sound(Sfx.FINISH);
            }
        }

        private void updateLong(int i, Runner r, float dt) {
            boolean ai = cpu(i);
            if (r.ljPhase == 1) {   // 定角度：指针在 10°~80° 之间来回摆
                r.angleT += dt;
                float period = baby ? 1.3f : 0.95f, p = (r.angleT / period) % 2f;
                float tri = p < 1 ? p : 2 - p;
                r.angle = 10 + 70 * easeInOutSine(tri);
                r.v = Math.max(0, r.v - 12 * dt);
                if (ai) {
                    if (r.aiJumpAt < 100) r.aiJumpAt = 100 + (baby ? 25 + random.nextFloat() * 30 : 38 + random.nextFloat() * 12);
                    if (Math.abs(r.angle - (r.aiJumpAt - 100)) < 2.5f && r.angleT > 0.3f) launch(r, i);
                }
                if (r.angleT > period * 3) launch(r, i);   // 一直没按：自动起跳
                return;
            }
            if (r.ljPhase == 2) {   // 空中
                float g = 12.25f;
                r.airT += dt;
                float x = r.airVx * r.airT, y = r.airVy * r.airT - 0.5f * g * r.airT * r.airT;
                r.d = r.takeoffD + x;
                r.h = Math.max(0, y) * PPM;
                r.phase += dt * 2;
                if (y <= 0 && r.airT > 0.05f) {
                    r.ljPhase = 3; r.h = 0; r.landT = 0;
                    r.result = Math.max(0, r.d - FOUL_LINE);
                    r.finished = true; r.finishT = raceT;
                    sound(Sfx.LAND);
                    for (int k = 0; k < 14 && bits.size() < 240; k++) {
                        Bit b = new Bit();
                        b.lane = lane(i); b.x = r.d * PPM; b.y = GROUND;
                        b.vx = (random.nextFloat() - 0.3f) * 300; b.vy = -150 - random.nextFloat() * 250;
                        b.max = b.life = 0.5f + random.nextFloat() * 0.3f; b.color = Color.rgb(255, 224, 130);
                        bits.add(b);
                    }
                    pop(i, RUN_X + 120, GROUND - 200, fmt2(r.result) + " 米！", Color.rgb(255, 241, 118), 46);
                }
            }
        }

        private int lane(int i) { return i; }

        private void ceremony() {
            state = CEREMONY; stateT = 0; cheer = 0;
            float a = rs[0].result, b = rs[1].result;
            boolean higher = event == LONG;
            boolean aValid = higher ? !rs[0].foul : rs[0].finishT < 900, bValid = higher ? !rs[1].foul : rs[1].finishT < 900;
            if (!aValid && !bValid) eventWinner = -1;
            else if (!bValid) eventWinner = 0;
            else if (!aValid) eventWinner = 1;
            else if (Math.abs(a - b) < 0.005f) eventWinner = -1;
            else eventWinner = (higher ? a > b : a < b) ? 0 : 1;
            if (eventWinner < 0) { gold[0]++; gold[1]++; }
            else { gold[eventWinner]++; silver[1 - eventWinner]++; }
            // 最好成绩：只记真人
            newRecord = false;
            for (int i = 0; i < 2; i++) {
                if (cpu(i)) continue;
                float r = rs[i].result;
                boolean valid = i == 0 ? aValid : bValid;
                if (!valid) continue;
                if (best[event] == 0 || (higher ? r > best[event] : r < best[event])) {
                    best[event] = r; newRecord = true;
                    prefs.edit().putFloat((event == DASH ? "dash" : event == HURDLE ? "hurdle" : "long") + key, r).apply();
                }
            }
            sound(Sfx.MEDAL);
            sound(Sfx.CHEER);
        }

        // ------------------------------------------------------------ 特效

        private void confetti(int lane, float x, float y, int n) {
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(239, 83, 80), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = new Bit();
                b.lane = lane;
                double a = -Math.PI * (0.15 + 0.7 * random.nextFloat());
                float sp = 250 + random.nextFloat() * 400;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 1f + random.nextFloat() * 0.7f; b.color = cols[i % cols.length]; b.star = i % 3 == 0;
                bits.add(b);
            }
        }

        /** 飘字。lane = -1 表示画在整个屏幕上，否则 (x, y) 是那条跑道里的屏幕坐标。 */
        private void pop(int lane, float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.lane = lane; p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.1f; pops.add(p);
        }

        private static String fmt1(float v) { int t = Math.round(v * 10); return t / 10 + "." + t % 10; }
        private static String fmt2(float v) { int t = Math.round(v * 100); return t / 100 + "." + (t % 100 < 10 ? "0" : "") + t % 100; }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutSine(float t) { return (float) (-(Math.cos(Math.PI * t) - 1) / 2); }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n1 = 7.5625f, d1 = 2.75f;
            if (t < 1 / d1) return n1 * t * t;
            if (t < 2 / d1) { t -= 1.5f / d1; return n1 * t * t + 0.75f; }
            if (t < 2.5f / d1) { t -= 2.25f / d1; return n1 * t * t + 0.9375f; }
            t -= 2.625f / d1; return n1 * t * t + 0.984375f;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private Shader sky;
        private int shaderH = -1;

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            float shy = shake > 0 ? (random.nextFloat() - 0.5f) * 14 * shake : 0;
            ox = (w - W * s) / 2; oy = (h - H * s) / 2 + shy;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, h, Color.rgb(79, 195, 247), Color.rgb(179, 229, 252), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            if (state == CEREMONY || state == OVER) drawPodium(c);
            else {
                for (int i = 0; i < 2; i++) drawLane(c, i);
                if (state == READY) drawReady(c);
            }
            for (Pop p : pops) if (p.lane < 0) drawPop(c, p, 0);
            drawHud(c);
            if ((state == TITLE || state == PICK || state == PAUSE || state == OVER) && cardT > 0) drawCard(c, w, h);
        }

        private void drawPop(Canvas c, Pop p, float dy) {
            float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
            float y = p.y + dy - 60 * easeOutCubic(t);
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

        private void drawLane(Canvas c, int i) {
            Runner r = rs[i];
            float top = LANE_TOP + i * (LANE_H + 6);
            float gy = top + GROUND;
            c.save();
            c.clipRect(X(0), Y(top), X(W), Y(top + LANE_H));
            // 观众席（视差：跟着镜头走一半）
            float par = r.cam * 0.5f;
            paint.setColor(Color.rgb(96, 125, 139));
            c.drawRect(X(0), Y(top), X(W), Y(top + 175), paint);
            paint.setColor(Color.rgb(120, 144, 156));
            for (int row = 0; row < 3; row++) c.drawRect(X(0), Y(top + 40 + row * 46), X(W), Y(top + 44 + row * 46), paint);
            float bounce = 3 + 9 * cheer;
            int start = (int) Math.floor(par / 44) - 1;
            for (int col = start; col < start + W / 44 + 3; col++) {
                for (int row = 0; row < 3; row++) {
                    int seed = (col * 7 + row * 13) & 1023;
                    if (seed % 5 == 0) continue;
                    float hx = col * 44 - par + (row % 2) * 22, hy = top + 32 + row * 46;
                    float b = (float) Math.abs(Math.sin(time * (6 + seed % 3) + seed)) * bounce;
                    int[] shirts = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188), Color.rgb(255, 255, 255), Color.rgb(66, 165, 245)};
                    paint.setColor(shirts[seed % shirts.length]);
                    rect.set(X(hx - 15), Y(hy - b + 4), X(hx + 15), Y(hy + 28));
                    c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                    paint.setColor(seed % 3 == 0 ? Color.rgb(255, 204, 128) : Color.rgb(255, 224, 178));
                    c.drawCircle(X(hx), Y(hy - b - 6), 11 * s, paint);
                    if (cheer > 0.6f && seed % 4 == 1) {   // 举起的小手
                        c.drawCircle(X(hx - 16), Y(hy - b - 18), 5 * s, paint);
                        c.drawCircle(X(hx + 16), Y(hy - b - 18), 5 * s, paint);
                    }
                }
            }
            // 广告牌一样的彩条
            paint.setColor(Color.rgb(255, 255, 255));
            c.drawRect(X(0), Y(top + 175), X(W), Y(top + 205), paint);
            for (int k = (int) Math.floor((r.cam * 0.9f) / 220) - 1; k < (int) Math.floor((r.cam * 0.9f) / 220) + 10; k++) {
                float bx = k * 220 - r.cam * 0.9f;
                paint.setColor(k % 3 == 0 ? Color.rgb(255, 202, 40) : k % 3 == 1 ? Color.rgb(239, 83, 80) : Color.rgb(66, 165, 245));
                c.drawRect(X(bx), Y(top + 179), X(bx + 200), Y(top + 201), paint);
            }
            // 草地 + 跑道
            paint.setColor(Color.rgb(124, 179, 66));
            c.drawRect(X(0), Y(top + 205), X(W), Y(top + 240), paint);
            paint.setColor(Color.rgb(211, 98, 72));
            c.drawRect(X(0), Y(top + 240), X(W), Y(top + LANE_H), paint);
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawRect(X(0), Y(top + 244), X(W), Y(top + 249), paint);
            c.drawRect(X(0), Y(top + LANE_H - 8), X(W), Y(top + LANE_H - 3), paint);
            // 距离标记（每 10 米）
            float maxD = event == LONG ? PIT_END + 6 : RACE + 14;
            for (int m = 0; m <= maxD; m += 10) {
                float sx = m * PPM - r.cam;
                if (sx < -80 || sx > W + 80) continue;
                paint.setColor(Color.argb(150, 255, 255, 255));
                c.drawRect(X(sx - 2), Y(top + 250), X(sx + 2), Y(top + LANE_H - 9), paint);
                if (event == LONG && m > FOUL_LINE) continue;
                text.setTextSize(24 * s);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText(m + "m", X(sx), Y(top + 276), text);
            }
            if (event == LONG) drawPit(c, r, top, gy);
            else {
                // 终点线（黑白格）+ 拱门
                float fx = RACE * PPM - r.cam;
                if (fx > -100 && fx < W + 100) {
                    for (int k = 0; k < 14; k++) {
                        paint.setColor(k % 2 == 0 ? Color.WHITE : Color.rgb(33, 33, 33));
                        c.drawRect(X(fx - 8), Y(top + 249 + k * 10), X(fx), Y(top + 259 + k * 10), paint);
                        paint.setColor(k % 2 == 1 ? Color.WHITE : Color.rgb(33, 33, 33));
                        c.drawRect(X(fx), Y(top + 249 + k * 10), X(fx + 8), Y(top + 259 + k * 10), paint);
                    }
                    paint.setColor(Color.rgb(255, 202, 40));
                    c.drawRect(X(fx - 70), Y(top + 70), X(fx - 58), Y(top + 245), paint);
                    c.drawRect(X(fx + 58), Y(top + 70), X(fx + 70), Y(top + 245), paint);
                    rect.set(X(fx - 80), Y(top + 52), X(fx + 80), Y(top + 92));
                    c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                    text.setTextSize(28 * s);
                    text.setColor(Color.rgb(183, 28, 28));
                    c.drawText("终点", X(fx), Y(top + 82), text);
                }
                if (event == HURDLE) for (int k = 0; k < 8; k++) drawHurdle(c, r, k, top, gy);
            }
            // 起跑线
            float sx0 = -r.cam;
            if (sx0 > -20 && sx0 < W) { paint.setColor(Color.WHITE); c.drawRect(X(sx0 - 3), Y(top + 249), X(sx0 + 3), Y(top + LANE_H - 9), paint); }
            drawRunner(c, i, r.d * PPM - r.cam, gy - r.h, 1, false);
            for (Bit b : bits) {
                if (b.lane != i) continue;
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                float sx = b.x - r.cam, sy = top + b.y;   // 跑道里的粒子：x 是世界坐标，y 相对跑道顶
                if (b.star) { text.setTextSize(26 * s); text.setColor((b.color & 0x00FFFFFF) | (a << 24)); c.drawText("★", X(sx), Y(sy), text); }
                else { paint.setColor((b.color & 0x00FFFFFF) | (a << 24)); c.drawCircle(X(sx), Y(sy), 6 * s, paint); }
            }
            for (Pop p : pops) if (p.lane == i) drawPop(c, p, top);
            // 跑道左上角：名字 + 成绩
            String info;
            if (event == LONG) info = r.ljPhase == 3 || (r.finished && r.foul) ? (r.foul ? "犯规" : fmt2(r.result) + " 米") : Math.max(0, Math.round(FOUL_LINE - r.d)) + " 米到线";
            else info = r.finished ? fmt1(Math.min(99.9f, r.finishT)) + " 秒" : Math.min(100, (int) r.d) + " 米";
            String str = name(i) + "  " + info;
            float size = 30 * s, wp = Math.max(pw("电脑  88 米到线", size), pw(str, size));
            pill(c, X(30) + wp / 2, Y(top + 30), str, size, Color.WHITE, 1, wp, jersey(i));
            // 速度条
            float vv = Math.min(1, r.v / 11.5f);
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(X(30), Y(top + 62), X(30) + wp, Y(top + 74));
            c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            if (vv > 0.01f) { rect.set(X(30), Y(top + 62), X(30) + wp * vv, Y(top + 74)); c.drawRoundRect(rect, 6 * s, 6 * s, paint); }
            // 跳远定角度：在人旁边画一个量角器
            if (event == LONG && r.ljPhase == 1) drawGauge(c, r.d * PPM - r.cam + 110, gy - 60, r.angle);
            c.restore();
        }

        private void drawPit(Canvas c, Runner r, float top, float gy) {
            float lx = FOUL_LINE * PPM - r.cam;
            paint.setColor(Color.WHITE);   // 起跳板
            c.drawRect(X(lx - 26), Y(gy - 4), X(lx), Y(gy + 14), paint);
            paint.setColor(Color.rgb(229, 57, 53));
            c.drawRect(X(lx - 3), Y(top + 249), X(lx + 3), Y(top + LANE_H - 9), paint);
            float px0 = (FOUL_LINE + 1) * PPM - r.cam, px1 = PIT_END * PPM - r.cam;
            paint.setColor(Color.rgb(255, 224, 130));
            rect.set(X(px0), Y(gy - 10), X(px1), Y(gy + 40));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            paint.setColor(Color.rgb(255, 236, 179));
            rect.set(X(px0 + 10), Y(gy - 6), X(px1 - 10), Y(gy + 8));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            for (int m = 2; m <= (int) (PIT_END - FOUL_LINE); m += 2) {   // 沙坑边的米数小牌
                float mx = (FOUL_LINE + m) * PPM - r.cam;
                if (mx < -40 || mx > W + 40) continue;
                text.setTextSize(22 * s);
                text.setColor(Color.argb(230, 255, 255, 255));
                c.drawText(m + "", X(mx), Y(gy + 66), text);
            }
            // 落点小旗
            for (int i = 0; i < 2; i++) {
                Runner q = rs[i];
                if (q.ljPhase != 3) continue;
                float fx = q.d * PPM - r.cam;
                float k = q.landT < 0 ? 1 : easeOutBack(Math.min(1, q.landT / 0.4f));
                paint.setColor(Color.rgb(97, 97, 97));
                c.drawRect(X(fx - 2), Y(gy - 70 * k), X(fx + 2), Y(gy), paint);
                paint.setColor(jersey(i));
                path.reset();
                path.moveTo(X(fx + 2), Y(gy - 70 * k)); path.lineTo(X(fx + 40 * k), Y(gy - 58 * k)); path.lineTo(X(fx + 2), Y(gy - 46 * k)); path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawHurdle(Canvas c, Runner r, int k, float top, float gy) {
            float hx = (15 + k * 10) * PPM - r.cam;
            if (hx < -80 || hx > W + 80) return;
            c.save();
            c.translate(X(hx), Y(gy));
            c.scale(s, s);
            if (r.knocked[k]) c.rotate(80 * easeOutBounce(r.knockT[k]), 10, 0);   // 被碰倒：往前倒下
            paint.setColor(Color.rgb(224, 224, 224));
            c.drawRect(-14, -HURDLE_H, -8, 0, paint);
            c.drawRect(8, -HURDLE_H, 14, 0, paint);
            for (int b = 0; b < 4; b++) {
                paint.setColor(b % 2 == 0 ? Color.WHITE : Color.rgb(229, 57, 53));
                c.drawRect(-20 + b * 10, -HURDLE_H - 12, -10 + b * 10, -HURDLE_H, paint);
            }
            paint.setColor(Color.rgb(97, 97, 97));
            c.drawRect(-20, -4, 20, 0, paint);
            c.restore();
        }

        private void drawGauge(Canvas c, float x, float y, float angle) {
            float R = 90;
            paint.setColor(Color.argb(150, 0, 0, 0));
            rect.set(X(x - R), Y(y - R), X(x + R), Y(y + R));
            c.drawArc(rect, 270, 90, true, paint);
            paint.setColor(Color.argb(200, 102, 187, 106));   // 最佳区间
            c.drawArc(rect, 360 - 49, 10, true, paint);
            paint.setStrokeWidth(6 * s);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Color.rgb(255, 213, 79));
            double a = Math.toRadians(angle);
            c.drawLine(X(x), Y(y), X(x + (float) Math.cos(a) * R), Y(y - (float) Math.sin(a) * R), paint);
            text.setTextSize(28 * s);
            text.setColor(Color.WHITE);
            c.drawText(Math.round(angle) + "°", X(x + 46), Y(y + 34), text);
            text.setTextSize(24 * s);
            c.drawText("按 OK 起跳！", X(x + 20), Y(y - R - 14), text);
        }

        /** 卡通小运动员。(x, y) 是脚底中心的虚拟坐标。 */
        private void drawRunner(Canvas c, int i, float x, float y, float k, boolean podium) {
            Runner r = rs[i];
            boolean air = !podium && (r.jumpT >= 0 || (event == LONG && r.ljPhase == 2));
            boolean crouch = !podium && event == LONG && r.ljPhase == 1;
            boolean sitSand = !podium && event == LONG && r.ljPhase == 3;
            boolean cheerPose = podium || (r.finished && r.v < 2 && !sitSand && !(r.foul));
            float sp = Math.min(1, r.v / 9f);
            float swing = podium ? 0 : (float) Math.sin(r.phase * Math.PI) * (20 + 30 * sp);
            float bob = podium || air ? 0 : Math.abs((float) Math.cos(r.phase * Math.PI)) * 6 * sp;
            float lean = podium ? 0 : 6 + 10 * sp;
            if (r.stumbleT < 0.4f && !podium) lean += 25 * (float) Math.sin(r.stumbleT / 0.4f * Math.PI);
            if (cheerPose) lean = 0;
            float squash = 1 + (podium ? 0 : 0.08f * r.tapPulse);
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k, s * k);
            paint.setColor(Color.argb(60, 0, 0, 0));   // 影子（离地越高越小）
            float hh = podium ? 0 : r.h, sh = 1 - Math.min(0.6f, hh / 200f);
            rect.set(-34 * sh, hh - 6, 34 * sh, hh + 8);
            c.drawOval(rect, paint);
            c.translate(0, -bob);
            float tp = squash - 1;   // 每按一下：轻轻压扁再弹回
            c.scale(1 + tp * 0.6f, 1 - tp * 0.6f);
            if (crouch) c.translate(0, 14);
            c.rotate(lean);
            int skin = Color.rgb(255, 213, 170), shirt = jersey(i), shorts = Color.rgb(55, 71, 79);
            // 后腿 / 后臂
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(15);
            if (sitSand) {
                paint.setColor(skin);
                c.drawLine(-6, -36, 34, -20, paint); c.drawLine(4, -36, 40, -26, paint);
            } else if (air) {
                paint.setColor(skin);
                c.drawLine(-4, -50, 26, -40, paint); c.drawLine(26, -40, 14, -14, paint);
                c.drawLine(4, -50, 36, -52, paint); c.drawLine(36, -52, 30, -24, paint);
            } else if (crouch) {
                paint.setColor(skin);
                c.drawLine(-4, -50, -24, -26, paint); c.drawLine(-24, -26, -10, 0, paint);
                c.drawLine(4, -50, 22, -24, paint); c.drawLine(22, -24, 18, 0, paint);
            } else {
                limb(c, 0, -50, 90 - swing, 30, 90 + Math.max(0, -swing) * 1.2f, 28, skin);
                limb(c, 0, -50, 90 + swing, 30, 90 + Math.max(0, swing) * 1.2f, 28, skin);
            }
            // 身体
            paint.setColor(shorts);
            rect.set(-17, -62, 17, -40);
            c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(shirt);
            rect.set(-20, -112, 20, -56);
            c.drawRoundRect(rect, 14, 14, paint);
            paint.setColor(Color.WHITE);   // 号码布
            rect.set(-12, -98, 12, -74);
            c.drawRoundRect(rect, 4, 4, paint);
            text.setTextSize(18);
            text.setColor(Color.rgb(33, 33, 33));
            c.drawText(cpu(i) ? "C" : String.valueOf(i + 1), 0, -80, text);
            // 手臂
            if (cheerPose) {
                paint.setColor(skin);
                c.drawLine(-14, -104, -34, -146, paint); c.drawLine(14, -104, 34, -146, paint);
            } else if (air || crouch) {
                paint.setColor(skin);
                c.drawLine(0, -104, crouch ? -30 : 30, crouch ? -80 : -136, paint);
                c.drawLine(0, -104, crouch ? -20 : 40, crouch ? -70 : -120, paint);
            } else {
                limb(c, 0, -104, 90 + swing, 24, 90 + swing - 70, 22, skin);
                limb(c, 0, -104, 90 - swing, 24, 90 - swing - 70, 22, skin);
            }
            // 头
            paint.setColor(skin);
            c.drawCircle(4, -136, 25, paint);
            paint.setColor(i == 0 ? Color.rgb(93, 64, 55) : cpu(i) ? Color.rgb(255, 160, 0) : Color.rgb(33, 33, 33));
            rect.set(-22, -164, 30, -136);
            c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(shirt);   // 头带
            c.drawRect(-21, -148, 29, -141, paint);
            paint.setColor(Color.rgb(40, 30, 30));
            if (cheerPose) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3.5f);
                rect.set(8, -136, 20, -128); c.drawArc(rect, 200, 140, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(198, 40, 40));
                rect.set(8, -126, 24, -116); c.drawArc(rect, 0, 180, true, paint);
            } else {
                c.drawCircle(15, -134, 4, paint);
                paint.setColor(Color.rgb(198, 40, 40));
                rect.set(14, -124, 24, -118); c.drawRoundRect(rect, 3, 3, paint);
            }
            paint.setColor(Color.argb(120, 255, 138, 128));
            c.drawCircle(4, -124, 5, paint);
            c.restore();
        }

        /** 两节的手脚：从 (x, y) 先朝 a1 度伸 l1，再朝 a2 度伸 l2（0° 朝右，90° 朝下）。 */
        private void limb(Canvas c, float x, float y, float a1, float l1, float a2, float l2, int color) {
            double r1 = Math.toRadians(a1), r2 = Math.toRadians(a2);
            float x1 = x + (float) Math.cos(r1) * l1, y1 = y + (float) Math.sin(r1) * l1;
            float x2 = x1 + (float) Math.cos(r2) * l2, y2 = y1 + (float) Math.sin(r2) * l2;
            paint.setColor(color);
            c.drawLine(x, y, x1, y1, paint);
            c.drawLine(x1, y1, x2, y2, paint);
        }

        private void drawReady(Canvas c) {
            String str = readyStep <= 0 ? "各就位…" : readyStep == 1 ? "预备…" : "跑！";
            float t = readyStep <= 0 ? stateT : stateT - 0.9f;
            float k = easeOutBack(Math.min(1, t / 0.3f));
            text.setTextSize(110 * s);
            c.save();
            c.scale(k, k, X(800), Y(500));
            text.setColor(Color.argb(120, 0, 0, 0));
            c.drawText(str, X(800) + 5 * s, Y(540) + 5 * s, text);
            text.setColor(Color.WHITE);
            c.drawText(str, X(800), Y(540), text);
            c.restore();
            text.setTextSize(36 * s);
            text.setColor(Color.argb(240, 255, 255, 255));
            String tip = event == DASH ? "◀ ▶ 左右交替连按，越快越好" : event == HURDLE ? "◀ ▶ 交替跑，栏架前按 OK 跳" : "◀ ▶ 助跑，白线前按 OK 起跳，再按 OK 定角度";
            c.drawText(tip, X(800), Y(630), text);
        }

        private void drawPodium(Canvas c) {
            // 场地
            paint.setColor(Color.rgb(124, 179, 66));
            c.drawRect(X(0), Y(620), X(W), Y(H), paint);
            paint.setColor(Color.rgb(96, 125, 139));
            c.drawRect(X(0), Y(150), X(W), Y(420), paint);
            for (int col = 0; col < 38; col++) for (int row = 0; row < 5; row++) {
                int seed = (col * 11 + row * 5) & 255;
                float b = (float) Math.abs(Math.sin(time * 7 + seed)) * 12;
                float hx = 20 + col * 42 + (row % 2) * 21, hy = 190 + row * 50;
                int[] shirts = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188), Color.WHITE, Color.rgb(66, 165, 245)};
                paint.setColor(shirts[seed % shirts.length]);
                rect.set(X(hx - 14), Y(hy - b + 4), X(hx + 14), Y(hy + 26));
                c.drawRoundRect(rect, 9 * s, 9 * s, paint);
                paint.setColor(Color.rgb(255, 224, 178));
                c.drawCircle(X(hx), Y(hy - b - 6), 10 * s, paint);
            }
            float rise = easeOutCubic(Math.min(1, (state == OVER ? 1 : stateT) / 0.6f));
            int first = eventWinner < 0 ? 0 : eventWinner, second = 1 - first;
            boolean tie = eventWinner < 0;
            if (state == OVER) {
                tie = gold[0] == gold[1];
                first = gold[0] >= gold[1] ? 0 : 1; second = 1 - first;
            }
            float[] px = {800, 1060}, ph = {230, 150};
            if (tie) { px[0] = 660; px[1] = 940; ph[1] = 230; }
            for (int p = 0; p < 2; p++) {
                float hgt = ph[p] * rise, top = 760 - hgt;
                paint.setColor(p == 0 || tie ? Color.rgb(255, 213, 79) : Color.rgb(207, 216, 220));
                rect.set(X(px[p] - 120), Y(top), X(px[p] + 120), Y(760));
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                text.setTextSize(80 * s);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText(p == 0 || tie ? "1" : "2", X(px[p]), Y(top + 90), text);
                int who = p == 0 ? first : second;
                float jump = (p == 0 || tie) ? Math.abs((float) Math.sin(time * 4 + p)) * 14 : 0;
                drawRunner(c, who, px[p], top - jump, 1.3f, true);
                // 奖牌：从上面掉下来挂到脖子上
                float mt = Math.min(1, Math.max(0, ((state == OVER ? 2 : stateT) - 0.5f - p * 0.35f) / 0.6f));
                if (mt > 0) {
                    float my = top - jump - 120 * 1.3f + 46;
                    float dropY = my - 260 * (1 - easeOutBounce(mt));
                    int mc = p == 0 || tie ? Color.rgb(255, 193, 7) : Color.rgb(176, 190, 197);
                    paint.setStrokeWidth(6 * s);
                    paint.setColor(jersey(who));
                    c.drawLine(X(px[p] - 18), Y(dropY - 50), X(px[p]), Y(dropY), paint);
                    c.drawLine(X(px[p] + 18), Y(dropY - 50), X(px[p]), Y(dropY), paint);
                    paint.setColor(mc);
                    c.drawCircle(X(px[p]), Y(dropY + 14), 20 * s, paint);
                    paint.setColor(Color.argb(140, 255, 255, 255));
                    c.drawCircle(X(px[p] - 6), Y(dropY + 8), 6 * s, paint);
                    text.setTextSize(20 * s);
                    text.setColor(Color.argb(200, 120, 80, 0));
                    c.drawText("★", X(px[p]), Y(dropY + 21), text);
                }
            }
            if (state == OVER) return;
            // 横幅文字
            String title = EVENTS[event] + (tie ? " · 一样快，都是冠军！" : " · " + name(first) + " 冠军！");
            float k = easeOutBack(Math.min(1, stateT / 0.4f));
            text.setTextSize(58 * s);
            c.save();
            c.scale(k, k, X(800), Y(500));
            text.setColor(Color.argb(120, 0, 0, 0));
            c.drawText(title, X(800) + 4 * s, Y(510) + 4 * s, text);
            text.setColor(Color.WHITE);
            c.drawText(title, X(800), Y(510), text);
            c.restore();
            text.setTextSize(34 * s);
            text.setColor(Color.rgb(255, 241, 118));
            String res = name(0) + " " + result(0) + "　　" + name(1) + " " + result(1) + (newRecord ? "　新纪录！" : "");
            c.drawText(res, X(800), Y(570), text);
            boolean lostToCpu = players == 0 && eventWinner == 1;
            text.setTextSize(36 * s * (1 + 0.04f * (float) Math.sin(time * 4)));
            text.setColor(Color.WHITE);
            String hint = pick == ALL && event < LONG ? "按 OK 去下一项：" + EVENTS[event + 1] : pick == ALL ? "按 OK 看总成绩" : "按 OK 继续";
            if (stateT > 1.2f) c.drawText((lostToCpu ? "差一点点！" : "") + hint, X(800), Y(850), text);
        }

        private String result(int i) {
            Runner r = rs[i];
            if (event == LONG) return r.foul ? "犯规" : fmt2(r.result) + " 米";
            return r.finishT >= 900 ? "没跑完" : fmt1(r.finishT) + " 秒";
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed, int dot) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, phh = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(cx - pw / 2, cy - phh / 2, cx + pw / 2, cy + phh / 2);
            c.drawRoundRect(rect, phh / 2, phh / 2, paint);
            float pad = size * 0.7f;
            if (dot != 0) {   // 左边一个队服颜色的小圆点
                paint.setColor(dot);
                c.drawCircle(cx - pw / 2 + size * 0.75f, cy, size * 0.32f, paint);
                pad = size * 1.4f;
            }
            text.setColor(fg);
            if (pwFixed > 0) {
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + pad, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 2.1f; }

        private void drawHud(Canvas c) {
            if (state == TITLE || state == PICK) return;
            float size = 34 * s, cy = Y(56);
            String ev = (pick == ALL ? "全能 " + (event + 1) + "/3 · " : "") + EVENTS[event];
            if (state == OVER) ev = "全能总成绩";
            pill(c, X(800), cy, ev, size, Color.rgb(255, 241, 118), 1, 0, 0);
            if (state == RUN || state == FINISH || state == READY || state == PAUSE) {
                String ts = "⏱ " + fmt1(Math.min(99.9f, raceT)) + " 秒";
                float wt = Math.max(pw("⏱ 88.8 秒", size), pw(ts, size));
                pill(c, X(W - 40) - wt / 2, cy, ts, size, Color.WHITE, 1, wt, 0);
            }
            if (pick == ALL && state != OVER) {
                String ms = "🥇 " + gold[0] + " : " + gold[1];
                float wm = Math.max(pw("🥇 8 : 8", size), pw(ms, size));
                pill(c, X(40) + wm / 2, cy, ms, size, Color.WHITE, 1, wm, 0);
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size * 0.8f);
                float bx = pick == ALL && state != OVER ? X(40) + pw("🥇 8 : 8", size) + size * 0.5f + wb / 2 : X(40) + wb / 2;
                pill(c, bx, cy, bs, size * 0.8f, Color.rgb(255, 205, 210), 1, wb, 0);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 900 * s, ch = 540 * s, cx = X(800), cy = Y(470), rad = 36 * s;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 30, 60, 100));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(255, 213, 79);
            if (state == TITLE) {
                title = "运动会"; sub = "◀  " + PLAYERS[players] + "  ▶";
                l1 = "100 米跑 · 跨栏 · 跳远，比完上颁奖台";
                l2 = players == 0 ? "遥控器或手柄都能玩" : "遥控器是 1P（红），手柄是 2P（蓝）";
                hint = "按 OK 键选项目";
            } else if (state == PICK) {
                title = "选项目"; sub = "◀  " + EVENTS[pick] + "  ▶";
                if (pick == DASH) l1 = "◀ ▶ 左右交替连按，越快跑得越快";
                else if (pick == HURDLE) l1 = "左右交替跑，到栏架前按 OK 跳过去";
                else if (pick == LONG) l1 = "助跑后在白线前按 OK 起跳，再按 OK 定角度";
                else l1 = "三项连着比，看谁的金牌多";
                l2 = recordLine();
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = EVENTS[event];
                l1 = "◀ 这一项重新比　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                boolean tie = gold[0] == gold[1];
                int wnr = gold[0] > gold[1] ? 0 : 1;
                title = tie ? "金牌一样多，都是冠军！" : players == 0 && wnr == 1 ? "电脑拿了全能冠军" : name(wnr) + " 全能冠军！";
                tc = Color.WHITE;
                sub = name(0) + " 🥇" + gold[0] + " 🥈" + silver[0] + "　　" + name(1) + " 🥇" + gold[1] + " 🥈" + silver[1];
                l1 = players == 0 && wnr == 1 && !tie ? "差一点点！真棒，按 OK 再来一次吧！" : "大家都好棒！";
                hint = "按 OK 键再比一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize((state == OVER ? 64 : 82) * s);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(42 * s);
            c.drawText(sub, cx, y + ch * 0.36f, text);
            text.setTextSize(28 * s);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.5f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.59f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.71f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(42 * s * (1 + 0.04f * (float) Math.sin(time * 4)));
            c.drawText(hint, cx, y + ch * 0.88f, text);
            c.restore();
        }

        private String recordLine() {
            String a = best[DASH] > 0 ? fmt1(best[DASH]) + " 秒" : "--", b = best[HURDLE] > 0 ? fmt1(best[HURDLE]) + " 秒" : "--", l = best[LONG] > 0 ? fmt2(best[LONG]) + " 米" : "--";
            if (pick == DASH) return "最好成绩 " + a;
            if (pick == HURDLE) return "最好成绩 " + b;
            if (pick == LONG) return "最好成绩 " + l;
            return "最好：跑 " + a + " · 跨栏 " + b + " · 跳远 " + l;
        }
    }
}
