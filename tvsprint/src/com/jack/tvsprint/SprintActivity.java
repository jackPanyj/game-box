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
        private static final int[] SHIRTS = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188), Color.WHITE, Color.rgb(66, 165, 245)};

        static final class Runner {
            float d, v, phase, jumpT = -1, jumpDur, stumbleT = 9, tapPulse, aiTarget, aiJumpAt, finishT, cam, h;
            int lastKey = -1, nextHurdle, ljPhase, wrongTaps;
            boolean finished, foul;
            float takeoffV, angleT, angle, airT, airVx, airVy, takeoffD, result, landT = -1;
            final boolean[] knocked = new boolean[8];
            final float[] knockT = new float[8];
        }

        static final class Bit { float x, y, vx, vy, life, max; int color, lane; boolean star; }

        private final Runner[] rs = {new Runner(), new Runner()};
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final Ui ui = new Ui();
        private final Toon[] toons = {new Toon(), new Toon()};
        private final Toon mascot = new Toon();
        private final boolean[] wasAir = new boolean[2];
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
            for (Toon t : toons) {
                t.shorts = true; t.pants = Color.rgb(55, 71, 79); t.shoes = Color.WHITE; t.shadow = false;
                t.rebuild();
            }
            toons[1].hairStyle = Toon.HAIR_PIGTAIL;
            mascot.shirt = JERSEY[0]; mascot.shorts = true; mascot.pants = Color.rgb(55, 71, 79); mascot.shoes = Color.WHITE;
            mascot.hat = Toon.HAT_CAP; mascot.hatColor = Color.rgb(255, 202, 40);
            mascot.rebuild();
            mascot.lookFront = true;   // 卡片上原地跑，不画侧面
        }

        /** 让两位小运动员（Toon）的动作跟着比赛状态走。 */
        private void syncToon(int i, float dt) {
            Toon t = toons[i];
            Runner r = rs[i];
            int shirt = jersey(i), hair = i == 0 ? Color.rgb(93, 64, 55) : cpu(i) ? Color.rgb(255, 160, 0) : Color.rgb(33, 33, 33);
            if (t.shirt != shirt || t.hair != hair) { t.shirt = shirt; t.hair = hair; t.rebuild(); }
            t.face = 1;
            boolean podium = state == CEREMONY || state == OVER;
            boolean air = !podium && (r.jumpT >= 0 || (event == LONG && r.ljPhase == 2));
            t.lookFront = podium;
            t.walkSpeed = 1;
            if (podium) {
                boolean tie = state == OVER ? gold[0] == gold[1] : eventWinner < 0;
                int first = state == OVER ? (gold[0] >= gold[1] ? 0 : 1) : (eventWinner < 0 ? 0 : eventWinner);
                t.pose = tie || i == first ? Toon.HAPPY : Toon.WAVE;
            } else if (event == LONG && (r.ljPhase == 1 || r.ljPhase == 3)) t.pose = Toon.SIT;   // 蹲下定角度 / 坐在沙坑里
            else if (air) t.pose = event == LONG && r.airVy - 12.25f * r.airT < 0 ? Toon.FALL : Toon.JUMP;
            else if (r.stumbleT < 0.4f) t.pose = Toon.HURT;
            else if (r.finished && r.foul) t.pose = Toon.SAD;
            else if (r.finished && r.v < 2) t.pose = Toon.HAPPY;
            else if (r.v > 3) { t.pose = Toon.RUN; t.walkSpeed = Math.max(0.6f, r.v * 0.28f); }
            else if (r.v > 0.3f) { t.pose = Toon.WALK; t.walkSpeed = Math.max(0.5f, r.v * 0.5f); }
            else t.pose = Toon.IDLE;
            if (air && !wasAir[i]) t.jump(1);
            if (!air && wasAir[i]) t.land(1);
            wasAir[i] = air;
            t.update(dt);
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
            bits.clear(); ui.fx.clear();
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
            if (state == PICK) { state = TITLE; cardT = 0.2f; sound(Sfx.CLICK); return false; }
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
                if (state == TITLE) { state = PICK; cardT = 0.12f; sound(Sfx.CLICK); }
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
                    if (state == TITLE) { players = 1 - players; prefs.edit().putInt("players", players).apply(); cardT = Math.min(cardT, 0.3f); sound(Sfx.CLICK); }
                    else if (state == PICK) { pick = (pick + (left ? 3 : 1)) % 4; prefs.edit().putInt("pick", pick).apply(); cardT = Math.min(cardT, 0.3f); sound(Sfx.CLICK); }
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
            toons[i].poke();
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
            ui.fx.update(dt);
            for (int i = 0; i < 2; i++) syncToon(i, dt);
            mascot.update(dt);
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += (b.star ? 250 : 900) * dt;
                if (b.life <= 0) it.remove();
            }
            cardT = Math.min(60, cardT + dt);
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
                        toons[i].hurt();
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
            ui.fx.text(x, lane < 0 ? y : y + LANE_TOP + lane * (LANE_H + 6), s, color, size);
        }

        private static String fmt1(float v) { int t = Math.round(v * 10); return t / 10 + "." + t % 10; }
        private static String fmt2(float v) { int t = Math.round(v * 100); return t / 100 + "." + (t % 100 < 10 ? "0" : "") + t % 100; }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { return Ui.outCubic(t); }
        private static float easeInOutSine(float t) { return (float) (-(Math.cos(Math.PI * t) - 1) / 2); }
        private static float easeOutBack(float t) { return Ui.outBack(t); }
        private static float easeOutBounce(float t) { return Ui.outBounce(t); }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private Shader sky;
        private int shaderH = -1;

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float k = Math.min(w / W, h / H);
            ui.frame(k, (w - W * k) / 2, (h - H * k) / 2, w, h);
        }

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
            ui.fx.draw(c);
            drawHud(c);
            if ((state == TITLE || state == PICK || state == PAUSE || state == OVER) && cardT > 0) drawCard(c, w, h);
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
                    fan(c, hx, hy, b, 1, SHIRTS[seed % SHIRTS.length], seed % 3 == 0 ? Color.rgb(255, 204, 128) : Color.rgb(255, 224, 178),
                            cheer > 0.6f && seed % 4 == 1);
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
            // 跑道左上角：名字 + 成绩
            String info;
            if (event == LONG) info = r.ljPhase == 3 || (r.finished && r.foul) ? (r.foul ? "犯规" : fmt2(r.result) + " 米") : Math.max(0, Math.round(FOUL_LINE - r.d)) + " 米到线";
            else info = r.finished ? fmt1(Math.min(99.9f, r.finishT)) + " 秒" : Math.min(100, (int) r.d) + " 米";
            float wp = 360;
            ui.pill(c, 30, top + 8, wp, null, name(i) + "  " + info, Toon.dark(jersey(i), 0.92f), 0);
            // 速度条
            float vv = Math.min(1, r.v / 11.5f);
            paint.setColor(Toon.OUTLINE);
            rect.set(X(30) - 3 * s, Y(top + 82) - 3 * s, X(30 + wp) + 3 * s, Y(top + 96) + 3 * s);
            c.drawRoundRect(rect, 9 * s, 9 * s, paint);
            paint.setColor(Color.rgb(84, 110, 122));
            rect.set(X(30), Y(top + 82), X(30 + wp), Y(top + 96));
            c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            if (vv > 0.01f) {
                rect.set(X(30), Y(top + 82), X(30 + wp * vv), Y(top + 96)); c.drawRoundRect(rect, 7 * s, 7 * s, paint);
                paint.setColor(Color.argb(120, 255, 255, 255));
                rect.set(X(36), Y(top + 84), X(Math.max(36, 30 + wp * vv - 6)), Y(top + 88)); c.drawRoundRect(rect, 2 * s, 2 * s, paint);
            }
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
            paint.setColor(Toon.OUTLINE);
            c.drawRect(-16.5f, -HURDLE_H, -5.5f, 0, paint);
            c.drawRect(5.5f, -HURDLE_H, 16.5f, 0, paint);
            c.drawRect(-22.5f, -HURDLE_H - 14.5f, 22.5f, -HURDLE_H + 2.5f, paint);
            c.drawRect(-22.5f, -6.5f, 22.5f, 2.5f, paint);
            paint.setColor(Color.rgb(224, 224, 224));
            c.drawRect(-14, -HURDLE_H, -8, 0, paint);
            c.drawRect(8, -HURDLE_H, 14, 0, paint);
            for (int b = 0; b < 4; b++) {
                paint.setColor(b % 2 == 0 ? Color.WHITE : Color.rgb(229, 57, 53));
                c.drawRect(-20 + b * 10, -HURDLE_H - 12, -10 + b * 10, -HURDLE_H, paint);
            }
            paint.setColor(Color.argb(110, 255, 255, 255));
            c.drawRect(-18, -HURDLE_H - 11, 18, -HURDLE_H - 8, paint);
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

        /** 小运动员（共享角色库 Toon）。(x, y) 是脚底中心的虚拟坐标。 */
        private void drawRunner(Canvas c, int i, float x, float y, float k, boolean podium) {
            Runner r = rs[i];
            float hh = podium ? 0 : r.h, sh = 1 - Math.min(0.6f, hh / 200f);
            paint.setColor(Color.argb(60, 0, 0, 0));   // 影子留在地上（离地越高越小）
            rect.set(X(x - 34 * sh * k), Y(y + hh - 6 * k), X(x + 34 * sh * k), Y(y + hh + 8 * k));
            c.drawOval(rect, paint);
            toons[i].draw(c, X(x), Y(y), 165 * k * s);
        }

        /** 看台上的小观众：人太多，用简化画法，但同样是深色描边 + 明暗 + 高光。 */
        private void fan(Canvas c, float hx, float hy, float b, float k, int shirt, int skin, boolean hands) {
            float o = 2.5f * s;
            rect.set(X(hx - 15 * k), Y(hy - b + 4), X(hx + 15 * k), Y(hy + 28 * k));
            paint.setColor(Toon.OUTLINE);
            rect.inset(-o, -o);
            c.drawRoundRect(rect, 10 * s + o, 10 * s + o, paint);
            c.drawCircle(X(hx), Y(hy - b - 6), 11 * k * s + o, paint);
            if (hands) {
                c.drawCircle(X(hx - 16), Y(hy - b - 18), 5 * s + o, paint);
                c.drawCircle(X(hx + 16), Y(hy - b - 18), 5 * s + o, paint);
            }
            rect.inset(o, o);
            paint.setColor(Toon.dark(shirt, 0.8f));   // 下半身暗一点
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(shirt);
            rect.bottom = Y(hy + 17 * k);
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(skin);
            c.drawCircle(X(hx), Y(hy - b - 6), 11 * k * s, paint);
            if (hands) {
                c.drawCircle(X(hx - 16), Y(hy - b - 18), 5 * s, paint);
                c.drawCircle(X(hx + 16), Y(hy - b - 18), 5 * s, paint);
            }
            paint.setColor(Color.argb(150, 255, 255, 255));   // 小高光
            c.drawCircle(X(hx - 4 * k), Y(hy - b - 10), 3.2f * k * s, paint);
        }

        private void drawReady(Canvas c) {
            String str = readyStep <= 0 ? "各就位…" : readyStep == 1 ? "预备…" : "跑！";
            float t = readyStep <= 0 ? stateT : stateT - 0.9f;
            float k = easeOutBack(Math.min(1, t / 0.3f));
            c.save();
            c.scale(k, k, ui.X(800), ui.Y(500));
            ui.label(c, str, 800, 540, 110, Color.WHITE, Toon.OUTLINE, Paint.Align.CENTER);
            c.restore();
            String tip = event == DASH ? "◀ ▶ 左右交替连按，越快越好" : event == HURDLE ? "◀ ▶ 交替跑，栏架前按 OK 跳" : "◀ ▶ 助跑，白线前按 OK 起跳，再按 OK 定角度";
            ui.label(c, tip, 800, 630, 36, Color.WHITE, Toon.OUTLINE, Paint.Align.CENTER);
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
                fan(c, hx, hy, b, 0.93f, SHIRTS[seed % SHIRTS.length], Color.rgb(255, 224, 178), false);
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
                int pc = p == 0 || tie ? Color.rgb(255, 213, 79) : Color.rgb(207, 216, 220);
                float o = 3.5f * s;
                paint.setColor(Toon.OUTLINE);
                rect.set(X(px[p] - 120) - o, Y(top) - o, X(px[p] + 120) + o, Y(760) + o);
                c.drawRoundRect(rect, 14 * s + o, 14 * s + o, paint);
                paint.setColor(Toon.dark(pc, 0.86f));
                rect.set(X(px[p] - 120), Y(top), X(px[p] + 120), Y(760));
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                paint.setColor(pc);
                rect.set(X(px[p] - 120), Y(top), X(px[p] + 120), Y(Math.min(760, top + hgt * 0.55f)));
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                paint.setColor(Color.argb(100, 255, 255, 255));
                rect.set(X(px[p] - 100), Y(top + 8), X(px[p] + 100), Y(Math.min(760, top + 18)));
                c.drawRoundRect(rect, 5 * s, 5 * s, paint);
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
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(px[p]), Y(dropY + 14), 23 * s, paint);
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
            c.save();
            c.scale(k, k, ui.X(800), ui.Y(500));
            ui.label(c, title, 800, 510, 58, Color.WHITE, Toon.OUTLINE, Paint.Align.CENTER);
            c.restore();
            String res = name(0) + " " + result(0) + "　　" + name(1) + " " + result(1) + (newRecord ? "　新纪录！" : "");
            ui.label(c, res, 800, 570, 34, Color.rgb(255, 241, 118), Toon.OUTLINE, Paint.Align.CENTER);
            boolean lostToCpu = players == 0 && eventWinner == 1;
            String hint = pick == ALL && event < LONG ? "按 OK 去下一项：" + EVENTS[event + 1] : pick == ALL ? "按 OK 看总成绩" : "按 OK 继续";
            if (stateT > 1.2f) {
                float hk = (1 + 0.04f * (float) Math.sin(time * 4)) * easeOutBack(Math.min(1, (stateT - 1.2f) / 0.3f));
                c.save();
                c.scale(hk, hk, ui.X(800), ui.Y(840));
                ui.label(c, (lostToCpu ? "差一点点！" : "") + hint, 800, 852, 36, Color.WHITE, Toon.OUTLINE, Paint.Align.CENTER);
                c.restore();
            }
        }

        private String result(int i) {
            Runner r = rs[i];
            if (event == LONG) return r.foul ? "犯规" : fmt2(r.result) + " 米";
            return r.finishT >= 900 ? "没跑完" : fmt1(r.finishT) + " 秒";
        }

        /** 文字固定不变的胶囊：宽度按文字量一次（数字不在里面变，不会晃）。 */
        private float textW(String str, boolean icon) {
            ui.text.setTextSize(36 * ui.s);
            return ui.text.measureText(str) / ui.s + (icon ? 64 + 4 + 26 : 44);
        }

        private void drawHud(Canvas c) {
            if (state == TITLE || state == PICK) return;
            String ev = (pick == ALL ? "全能 " + (event + 1) + "/3 · " : "") + EVENTS[event];
            if (state == OVER) ev = "全能总成绩";
            float we = textW(ev, true);
            ui.pill(c, W / 2 - we / 2, 26, we, "🏃", ev, 0xFF5C6BC0, 0);
            if (state == RUN || state == FINISH || state == READY || state == PAUSE)
                ui.pill(c, W - 40 - 240, 26, 240, "⏱", fmt1(Math.min(99.9f, raceT)) + " 秒", 0xFF26A69A, 0);
            float bx = 40;
            if (pick == ALL && state != OVER) {
                ui.pill(c, 40, 26, 210, "🥇", gold[0] + " : " + gold[1], 0xFFFFA000, 0);
                bx = 40 + 210 + 16;
            }
            if (baby) ui.pill(c, bx, 26, 260, "👶", "宝宝模式", 0xFFF06292, 0);
        }

        private void drawCard(Canvas c, int w, int h) {
            String title, sub, l1, l2 = null, hint;
            int tc = 0xFFE53935, accent = 0xFFEF5350;
            boolean menu = false;
            float ts = 80;
            if (state == TITLE) {
                title = "运动会"; sub = PLAYERS[players]; menu = true;
                l1 = "100 米跑 · 跨栏 · 跳远，比完上颁奖台";
                l2 = players == 0 ? "遥控器或手柄都能玩" : "遥控器是 1P（红），手柄是 2P（蓝）";
                hint = "按 OK 键选项目";
                mascot.pose = Toon.RUN; mascot.walkSpeed = 1.4f;
            } else if (state == PICK) {
                title = "选项目"; sub = EVENTS[pick]; menu = true; accent = 0xFF42A5F5; tc = 0xFF1E88E5;
                if (pick == DASH) l1 = "◀ ▶ 左右交替连按，越快跑得越快";
                else if (pick == HURDLE) l1 = "左右交替跑，到栏架前按 OK 跳过去";
                else if (pick == LONG) l1 = "助跑后在白线前按 OK 起跳，再按 OK 定角度";
                else l1 = "三项连着比，看谁的金牌多";
                l2 = recordLine();
                hint = "按 OK 键开始";
                mascot.pose = Toon.WAVE;
            } else if (state == PAUSE) {
                title = "暂停"; sub = EVENTS[event]; accent = 0xFFFFA000; tc = 0xFFFF8F00;
                l1 = "◀ 这一项重新比　　再按 返回 退出"; hint = "按 OK 键继续";
                mascot.pose = Toon.THINK;
            } else {
                boolean tie = gold[0] == gold[1];
                int wnr = gold[0] > gold[1] ? 0 : 1;
                boolean lost = players == 0 && wnr == 1 && !tie;
                title = tie ? "金牌一样多，都是冠军！" : players == 0 && wnr == 1 ? "电脑拿了全能冠军" : name(wnr) + " 全能冠军！";
                ts = 60; accent = lost ? 0xFFFF7043 : 0xFFFFA000; tc = lost ? 0xFFFF7043 : 0xFFFF8F00;
                sub = name(0) + " 🥇" + gold[0] + " 🥈" + silver[0] + "　　" + name(1) + " 🥇" + gold[1] + " 🥈" + silver[1];
                l1 = lost ? "差一点点！真棒，按 OK 再来一次吧！" : "大家都好棒！";
                hint = "按 OK 键再比一次";
                mascot.pose = lost ? Toon.SAD : Toon.HAPPY;
            }
            if (mascot.pose != Toon.RUN) mascot.walkSpeed = 1;
            ui.beginCard(c, Math.max(0, cardT), 940, 580, accent);
            mascot.draw(c, ui.X(440), ui.Y(712), 170 * ui.s);
            ui.title(c, title, 800, 268, ts, tc);
            if (menu) ui.button(c, 800, 348, 600, 74, "◀  " + sub + "  ▶", accent, 1);
            else ui.center(c, sub, 800, 350, 40, 0xFFFFA000);
            ui.center(c, l1, 800, 446, 30, 0xFF6D5A63);
            if (l2 != null) ui.center(c, l2, 800, 494, 27, 0xFF8D7B83);
            ui.hints(c, 572, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            float k = 1 + 0.04f * (float) Math.sin(time * 4);
            c.save();
            c.scale(k, k, ui.X(800), ui.Y(652));
            ui.title(c, hint, 800, 666, 42, accent);
            c.restore();
            ui.endCard(c);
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
