package com.jack.tvrps;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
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
 * 猜拳大作战：石头剪刀布。
 * 闯关赛：依次挑战 8 位各有小习惯的怪怪朋友（爱出石头、学你出拳、转圈出……），前 4 位先赢 2 局，后 4 位先赢 3 局。
 *   ◀ ▶ 选手势，OK 出拳；数字键 1/2/3 直接出。
 * 双人对战：遥控器是 1P、手柄是 2P，各自偷偷按 ◀ 石头 / ▲ 剪刀 / ▶ 布（OK 随便出），两人都出好才一起亮出来。先赢 3 局。
 * 两边都出好后，一起喊“石头、剪刀、布！”，拳头跟着节拍上下蹦，最后一下亮出手势。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：电脑头上的小气泡会提前告诉你它要出什么，能赢它的那个按钮会发光；每位都只要先赢 2 局，节拍更慢。
 */
public class RpsActivity extends Activity {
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
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, VS = 1, PLAY = 2, PAUSE = 3, END = 4;
        private static final int PICK = 0, SHAKE = 1, REVEAL = 2;
        private static final String[] HAND = {"✊", "✌", "✋"};
        private static final String[] HAND_NAME = {"石头", "剪刀", "布"};
        private static final String[] SHOUT = {"石头！", "剪刀！", "布！"};

        // 8 位对手：名字、颜色、身体形状、耳朵、头饰、介绍、出拳前说的话
        private static final String[] NAME = {"团团", "阿钳", "飘飘", "学学", "转转", "博博", "牛牛", "魔魔"};
        private static final int[] COLOR = {Color.rgb(176, 160, 150), Color.rgb(239, 108, 100), Color.rgb(129, 212, 250), Color.rgb(129, 199, 132),
                Color.rgb(255, 183, 77), Color.rgb(149, 117, 205), Color.rgb(161, 120, 100), Color.rgb(240, 98, 146)};
        private static final int[] SHAPE = {0, 1, 3, 2, 0, 1, 2, 3};
        private static final int[] EARS = {0, 3, 0, 1, 3, 2, 4, 1};
        private static final String[] HAT = {"", "🎀", "☁", "🌻", "🌀", "🎓", "🔔", "🎩"};
        private static final String[] TRAIT = {"最爱出石头 ✊", "最爱出剪刀 ✌", "最爱出布 ✋", "喜欢学你上一次出的", "按 ✊ ✌ ✋ 顺序转圈出",
                "专门克你上一次出的", "赢了不换，输了就换", "会偷偷记住你最爱出啥"};
        private static final String[] TALK = {"石头最硬啦！", "咔嚓咔嚓～", "轻飘飘～", "你出啥我出啥！", "转呀转～", "嗯……我算算", "我才不换呢！", "嘿嘿，猜猜看"};
        private static final int P1_COLOR = Color.rgb(100, 181, 246), P2_COLOR = Color.rgb(174, 213, 129);

        static final class Bit { float x, y, vx, vy, life, max, size, rot, vr; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }
        static final class Ring { float x, y, age, life, r0, r1; int color; }

        private final ArrayList<Bit> bits = new ArrayList<>(), freeBits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Ring> rings = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String ladderKey = baby ? "ladder_baby" : "ladder", champKey = baby ? "champ_baby" : "champ";
        private final float beat = baby ? 0.56f : 0.42f;

        private int state = TITLE, titleSel, unlocked, champs;
        private boolean twoP, champion;
        private int opp, vsSel;
        private float vsCur, vsT;
        // 一场比赛
        private int phase = PICK, roundNo, target, result = -1, cursor = 1, lastBeat = -1;
        private final int[] pick = {-1, -1}, wins = new int[2], counts = new int[3];
        private final boolean[] locked = new boolean[2];
        private final float[] flipT = {9, 9}, jumpT = {9, 9}, pipT = {9, 9};
        private int playerLast = -1, oppLast = -1, cycle;
        private boolean oppWonLast, burstDone;
        private float phaseT, curX = 800, time, cardT, talkT, scorePulse;
        private final int[] moodTmp = new int[2];
        private final float[] jyTmp = new float[2];
        private static final int[] CONFETTI = {Color.rgb(239, 83, 80), Color.rgb(255, 213, 79), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
        private static final int[] FLAGS = {Color.rgb(255, 213, 79), Color.rgb(129, 212, 250), Color.rgb(165, 214, 167), Color.rgb(248, 187, 208)};
        private Shader bg, floor, spot;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("rps", Context.MODE_PRIVATE);
            unlocked = Math.min(8, prefs.getInt(ladderKey, 0));
            champs = prefs.getInt(champKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            emo.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void toVs(int sel) {
            state = VS; twoP = false;
            vsSel = Math.max(0, Math.min(sel, Math.min(unlocked, 7)));
            vsCur = vsSel; vsT = 0;
            sound(Sfx.VS);
        }

        private void startMatch() {
            wins[0] = wins[1] = 0; roundNo = 0;
            counts[0] = counts[1] = counts[2] = 0;
            playerLast = -1; oppLast = -1; oppWonLast = false; cycle = random.nextInt(3);
            target = twoP ? 3 : baby ? 2 : (opp >= 4 ? 3 : 2);
            pipT[0] = pipT[1] = 9;
            bits.clear(); pops.clear(); rings.clear();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            startRound();
        }

        private void startRound() {
            roundNo++;
            pick[0] = pick[1] = -1; locked[0] = locked[1] = false;
            flipT[0] = flipT[1] = 9; jumpT[0] = jumpT[1] = 9;
            phase = PICK; phaseT = 0; result = -1; lastBeat = -1; burstDone = false; talkT = 0;
            if (!twoP) { pick[1] = aiPick(); locked[1] = true; }
        }

        private int rnd3() { return random.nextInt(3); }
        private static int beatOf(int x) { return (x + 2) % 3; }   // 能赢 x 的手势

        /** 每位对手都有自己的小习惯，留心观察就能赢。 */
        private int aiPick() {
            float r = random.nextFloat();
            switch (opp) {
                case 0: return r < 0.75f ? 0 : rnd3();
                case 1: return r < 0.7f ? 1 : rnd3();
                case 2: return r < 0.7f ? 2 : rnd3();
                case 3: return playerLast >= 0 && r < 0.85f ? playerLast : rnd3();
                case 4: { int v = cycle % 3; cycle++; return r < 0.9f ? v : rnd3(); }
                case 5: return playerLast >= 0 && r < 0.8f ? beatOf(playerLast) : rnd3();
                case 6:
                    if (oppLast < 0) return rnd3();
                    if (r >= 0.9f) return rnd3();
                    return oppWonLast ? oppLast : (oppLast + 1) % 3;
                default: {
                    int total = counts[0] + counts[1] + counts[2];
                    if (total >= 2 && r < 0.6f) {
                        int fav = 0;
                        for (int i = 1; i < 3; i++) if (counts[i] > counts[fav]) fav = i;
                        return beatOf(fav);
                    }
                    return rnd3();
                }
            }
        }

        private void lock(int who, int v) {
            if (phase != PICK || locked[who]) return;
            pick[who] = v; locked[who] = true; flipT[who] = 0;
            sound(Sfx.LOCK);
            if (locked[0] && locked[1]) { phase = SHAKE; phaseT = 0; lastBeat = -1; }
        }

        private void reveal() {
            phase = REVEAL; phaseT = 0; burstDone = false;
            int d = (pick[1] - pick[0] + 3) % 3;
            result = d == 0 ? 2 : d == 1 ? 0 : 1;      // 0 = 左边赢，1 = 右边赢，2 = 平局
            if (result < 2) { wins[result]++; pipT[result] = 0; jumpT[result] = 0; scorePulse = 1; }
            playerLast = pick[0]; counts[pick[0]]++;
            oppLast = pick[1]; oppWonLast = result == 1;
            ring(800, 470, 40, 360, Color.WHITE, 0.45f);
            sound(Sfx.REVEAL);
        }

        private void endMatch() {
            state = END; cardT = -0.2f; champion = false;
            if (music != null) music.pause();
            if (!twoP && wins[0] > wins[1]) {
                if (opp == unlocked && unlocked < 8) { unlocked++; prefs.edit().putInt(ladderKey, unlocked).apply(); }
                if (opp == 7) { champion = true; champs++; prefs.edit().putInt(champKey, champs).apply(); }
                for (int i = 0; i < 60; i++) confetti(random.nextFloat() * W, -20 - random.nextFloat() * 200);
                sound(champion ? Sfx.CHAMP : Sfx.WIN);
            } else if (twoP) {
                for (int i = 0; i < 40; i++) confetti(random.nextFloat() * W, -20 - random.nextFloat() * 200);
                sound(Sfx.WIN);
            } else sound(Sfx.DRAW);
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
            if (state == VS || state == END) { state = TITLE; cardT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (repeat > 0) return true;   // 这个游戏里全是单次操作
            if (state == PLAY) {
                if (phase == PICK) {
                    if (k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_3) { lock(0, k - KeyEvent.KEYCODE_1); return true; }
                    if (twoP) {   // 双人：直接按方向出拳，屏幕上不露底
                        int who = pad ? 1 : 0;
                        if (k == KeyEvent.KEYCODE_DPAD_LEFT) lock(who, 0);
                        else if (k == KeyEvent.KEYCODE_DPAD_UP) lock(who, 1);
                        else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) lock(who, 2);
                        else if (isOk(k)) lock(who, rnd3());
                        else return k == KeyEvent.KEYCODE_DPAD_DOWN;
                        return true;
                    }
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (cursor > 0) { cursor--; sound(Sfx.MOVE); } return true; }
                    if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (cursor < 2) { cursor++; sound(Sfx.MOVE); } return true; }
                    if (isOk(k)) { lock(0, cursor); return true; }
                    return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
                }
                if (phase == REVEAL && phaseT > 0.8f && isOk(k)) { nextAfterReveal(); return true; }
                return true;
            }
            if (state == VS) {
                int max = Math.min(unlocked, 7);
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (vsSel > 0) { vsSel--; vsT = 0.25f; sound(Sfx.MOVE); } return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (vsSel < max) { vsSel++; vsT = 0.25f; sound(Sfx.MOVE); } return true; }
                if (isOk(k)) { opp = vsSel; startMatch(); return true; }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            // 卡片
            if (isOk(k)) {
                if (state == TITLE) {
                    if (titleSel == 0) toVs(unlocked); else { twoP = true; startMatch(); }
                } else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == END && cardT > 0.3f) {
                    if (twoP) startMatch();
                    else if (wins[0] > wins[1]) { if (champion) { state = TITLE; cardT = 0; } else toVs(opp + 1); }
                    else startMatch();   // 再挑战一次同一位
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
                    if (state == TITLE) { titleSel = 1 - titleSel; sound(Sfx.MOVE); }
                    else if (state == PAUSE && k == KeyEvent.KEYCODE_DPAD_LEFT) startMatch();
                    return true;
            }
            return false;
        }

        private void nextAfterReveal() {
            if (wins[0] >= target || wins[1] >= target) endMatch();
            else startRound();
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
            cardT = Math.min(1, cardT + dt / 0.38f);
            vsT += dt;
            vsCur += (vsSel - vsCur) * Math.min(1, dt * 10);
            scorePulse = Math.max(0, scorePulse - dt * 3);
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = rings.size() - 1; i >= 0; i--) { Ring r = rings.get(i); r.age += dt; if (r.age >= r.life) rings.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                if (b.star) { b.vy += 900 * dt; b.vx *= (1 - dt * 1.5f); }
                else { b.vy = Math.min(b.vy + 300 * dt, 260); b.vx += (float) Math.sin(time * 3 + i) * 40 * dt; }
                if (b.life <= 0) { bits.remove(i); freeBits.add(b); }
            }
            curX += (560 + cursor * 240 - curX) * Math.min(1, dt * 14);
            if (state != PLAY) return;
            for (int i = 0; i < 2; i++) { flipT[i] += dt; jumpT[i] += dt; pipT[i] += dt; }
            phaseT += dt; talkT += dt;
            if (phase == SHAKE) {
                int b = (int) (phaseT / beat);
                if (b != lastBeat && b < 3) { lastBeat = b; sound(Sfx.BEAT); }
                if (phaseT >= beat * 3) reveal();
            } else if (phase == REVEAL) {
                if (!burstDone && phaseT > 0.3f) {
                    burstDone = true;
                    if (result < 2) {
                        float hx = result == 0 ? 620 : 980;
                        for (int i = 0; i < 18; i++) star(hx, 470);
                        boolean good = twoP || result == 0;
                        sound(good ? Sfx.WIN : Sfx.LOSE);
                    } else sound(Sfx.DRAW);
                }
                if (phaseT > 2.2f) nextAfterReveal();
            }
        }

        private Bit bit() {
            Bit b = freeBits.isEmpty() ? new Bit() : freeBits.remove(freeBits.size() - 1);
            bits.add(b);
            return b;
        }

        private void star(float x, float y) {
            if (bits.size() > 220) return;
            Bit b = bit();
            double a = -Math.PI * random.nextFloat();
            float sp = 260 + random.nextFloat() * 420;
            b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
            b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.size = 26 + random.nextFloat() * 16;
            b.rot = 0; b.vr = (random.nextFloat() - 0.5f) * 400; b.star = true;
            b.color = random.nextBoolean() ? Color.rgb(255, 213, 79) : Color.rgb(255, 241, 118);
        }

        private void confetti(float x, float y) {
            if (bits.size() > 220) return;
            Bit b = bit();
            b.x = x; b.y = y; b.vx = (random.nextFloat() - 0.5f) * 120; b.vy = 80 + random.nextFloat() * 160;
            b.max = b.life = 2.5f + random.nextFloat() * 1.5f; b.size = 10 + random.nextFloat() * 8;
            b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 600; b.star = false;
            b.color = CONFETTI[random.nextInt(CONFETTI.length)];
        }

        private void ring(float x, float y, float r0, float r1, int color, float life) {
            Ring r = new Ring(); r.x = x; r.y = y; r.r0 = r0; r.r1 = r1; r.color = color; r.life = life; rings.add(r);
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
        private static float clamp01(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private void emoji(Canvas c, String e, float x, float y, float size, int alpha) {
            emo.setTextSize(size * s);
            emo.setAlpha(alpha);
            c.drawText(e, X(x), Y(y) + size * s * 0.36f, emo);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(94, 53, 177), Color.rgb(236, 64, 122), Shader.TileMode.CLAMP);
                floor = new LinearGradient(0, Y(620), 0, h, Color.rgb(255, 204, 128), Color.rgb(239, 154, 84), Shader.TileMode.CLAMP);
                spot = new RadialGradient(X(800), Y(430), 620 * s, Color.argb(90, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(spot);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 舞台上方的彩旗
            for (int i = 0; i < 17; i++) {
                float x0 = i * 100, sag = 18 * (float) Math.sin(i * 0.9f + time);
                paint.setColor(FLAGS[i % 4]);
                path.reset();
                path.moveTo(X(x0), Y(18));
                path.lineTo(X(x0 + 90), Y(18));
                path.lineTo(X(x0 + 45), Y(78 + sag * 0.2f));
                path.close();
                c.drawPath(path, paint);
            }
            paint.setColor(Color.WHITE);
            paint.setShader(floor);
            c.drawRect(0, Y(620), w, h, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(40, 120, 60, 20));
            for (int i = 0; i < 9; i++) c.drawRect(X(i * 200 - 10), Y(620), X(i * 200), h, paint);

            if (state == VS) drawVs(c);
            else if (state == PLAY || state == PAUSE || state == END) drawArena(c);
            else drawTitleScene(c);

            for (Ring r : rings) {
                float t = r.age / r.life, e = easeOutCubic(t);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth((14 * (1 - t) + 2) * s);
                paint.setColor((r.color & 0x00FFFFFF) | ((int) (200 * (1 - t)) << 24));
                c.drawCircle(X(r.x), Y(r.y), (r.r0 + (r.r1 - r.r0) * e) * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 2f));
                if (b.star) {
                    text.setTextSize(b.size * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * s * 0.35f, text);
                } else {
                    c.save();
                    c.rotate(b.rot, X(b.x), Y(b.y));
                    c.scale(1, (float) Math.abs(Math.cos(b.rot * 0.02f)) + 0.15f, X(b.x), Y(b.y));
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawRect(X(b.x) - b.size * s / 2, Y(b.y) - b.size * s / 4, X(b.x) + b.size * s / 2, Y(b.y) + b.size * s / 4, paint);
                    c.restore();
                }
            }
            for (Pop p : pops) {
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            if (state == PLAY || state == PAUSE) drawHud(c, w, h);
            if ((state == TITLE || state == PAUSE || state == END) && cardT > 0) drawCard(c, w, h);
        }

        /** 开始画面背后：两个小伙伴在比划。 */
        private void drawTitleScene(Canvas c) {
            float bob = (float) Math.sin(time * 3) * 10;
            drawBuddy(c, 330, 470 + bob, 1.0f, P1_COLOR, 0, 2, "", 1, false);
            int who = ((int) (time / 2.5f)) % 8;
            drawBuddy(c, 1270, 470 - bob, 1.0f, COLOR[who], SHAPE[who], EARS[who], HAT[who], 0, true);
            int hnd = ((int) (time / 0.8f)) % 3;
            emoji(c, HAND[hnd], 600, 480 + bob, 150, 255);
            emoji(c, HAND[(hnd + 1) % 3], 1000, 480 - bob, 150, 255);
        }

        // ---- VS 画面：挑战阶梯 ----
        private void drawVs(Canvas c) {
            float e = easeOutBack(clamp01(vsT / 0.45f));
            // 左边是你
            drawBuddy(c, 330, 400, 1.05f, P1_COLOR, 0, 2, "", 0, false);
            namePill(c, 330, 560, "你", P1_COLOR);
            // 右边是选中的对手，从右侧滑进来
            int o = vsSel;
            float slide = (1 - easeOutCubic(clamp01(vsT / 0.4f))) * 260;
            drawBuddy(c, 1270 + slide, 400, 1.05f, COLOR[o], SHAPE[o], EARS[o], HAT[o], 0, true);
            namePill(c, 1270 + slide, 560, (o + 1) + " 号 · " + NAME[o], COLOR[o]);
            // VS 大字
            c.save();
            c.scale(e, e, X(800), Y(330));
            text.setTextSize(150 * s);
            text.setColor(Color.argb(120, 0, 0, 0));
            c.drawText("VS", X(806), Y(386), text);
            text.setColor(Color.rgb(255, 235, 59));
            c.drawText("VS", X(800), Y(380), text);
            c.restore();
            // 对手的小习惯
            text.setTextSize(40 * s);
            text.setColor(Color.WHITE);
            c.drawText("小秘密：" + TRAIT[o], X(800), Y(500), text);
            text.setTextSize(30 * s);
            text.setColor(Color.argb(220, 255, 255, 255));
            int need = baby ? 2 : (o >= 4 ? 3 : 2);
            c.drawText("先赢 " + need + " 局就过关", X(800), Y(552), text);
            // 阶梯：8 位对手
            float x0 = 230, step = 163;
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(130), Y(650), X(1470), Y(850));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            for (int i = 0; i < 8; i++) {
                float cx = x0 + i * step, cy = 760 - i * 6;
                boolean open = i <= unlocked, beaten = i < unlocked;
                float k = i == vsSel ? 0.48f : 0.38f;
                if (open) drawBuddy(c, cx, cy - 20, k, COLOR[i], SHAPE[i], EARS[i], HAT[i], beaten ? 1 : 0, true);
                else {
                    paint.setColor(Color.argb(120, 40, 20, 60));
                    c.drawCircle(X(cx), Y(cy - 10), 44 * s, paint);
                    text.setTextSize(48 * s);
                    text.setColor(Color.argb(160, 255, 255, 255));
                    c.drawText("?", X(cx), Y(cy + 6), text);
                }
                if (beaten) emoji(c, "⭐", cx + 40, cy - 60, 34, 255);
            }
            // 选中的光圈（缓动滑过去）
            float sx = x0 + vsCur * step, sy = 760 - vsCur * 6;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * s);
            paint.setColor(Color.argb((int) (170 + 70 * Math.sin(time * 6)), 255, 235, 59));
            c.drawCircle(X(sx), Y(sy - 14), (70 + 4 * (float) Math.sin(time * 6)) * s, paint);
            paint.setStyle(Paint.Style.FILL);
            text.setTextSize(34 * s);
            text.setColor(Color.WHITE);
            c.drawText(unlocked > 0 ? "◀ ▶ 选对手　　按 OK 开始！" : "按 OK 开始！", X(800), Y(626), text);
            if (baby) babyPill(c, 40 * s);
        }

        private void namePill(Canvas c, float x, float y, String str, int color) {
            text.setTextSize(36 * s);
            float pw = text.measureText(str) + 50 * s, ph = 58 * s;
            paint.setColor(Color.argb(150, 0, 0, 0));
            rect.set(X(x) - pw / 2, Y(y) - ph / 2, X(x) + pw / 2, Y(y) + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            paint.setColor(color);
            c.drawCircle(X(x) - pw / 2 + 22 * s, Y(y), 9 * s, paint);
            text.setColor(Color.WHITE);
            c.drawText(str, X(x) + 8 * s, Y(y) + 13 * s, text);
        }

        // ---- 比赛场 ----
        private void drawArena(Canvas c) {
            int leftColor = P1_COLOR;
            int rc = twoP ? P2_COLOR : COLOR[opp];
            int[] mood = moodTmp;
            mood[0] = mood[1] = 0;
            if (phase == REVEAL && phaseT > 0.3f) {
                if (result == 2) { mood[0] = 4; mood[1] = 4; }
                else { mood[result] = 1; mood[1 - result] = 2; }
            } else if (phase == SHAKE) { mood[0] = 5; mood[1] = 5; }
            else if (!twoP) mood[1] = 3;
            float[] jy = jyTmp;
            for (int i = 0; i < 2; i++) {
                float t = jumpT[i] - 0.3f;
                jy[i] = 0;
                if (t > 0 && t < 0.9f) jy[i] = -90 * (1 - easeOutBounce(t / 0.9f));
            }
            float bob = (float) Math.sin(time * 2.6f) * 6;
            drawBuddy(c, 290, 420 + jy[0] + bob, 0.95f, leftColor, 0, 2, "", mood[0], false);
            if (twoP) drawBuddy(c, 1310, 420 + jy[1] - bob, 0.95f, rc, 0, 1, "", mood[1], true);
            else drawBuddy(c, 1310, 420 + jy[1] - bob, 0.95f, rc, SHAPE[opp], EARS[opp], HAT[opp], mood[1], true);
            namePill(c, 290, 585, twoP ? "1P 遥控器" : "你", leftColor);
            namePill(c, 1310, 585, twoP ? "2P 手柄" : NAME[opp], rc);
            drawPips(c, 290, 640, 0);
            drawPips(c, 1310, 640, 1);

            // 两只手
            for (int i = 0; i < 2; i++) drawHandSlot(c, i);

            // 中间的喊声 / 结果
            if (phase == SHAKE) {
                int b = Math.min(2, (int) (phaseT / beat));
                float p = (phaseT - b * beat) / beat;
                float k = easeOutBack(clamp01(p / 0.35f));
                bigWord(c, SHOUT[b], 800, 250, 110, Color.WHITE, k, 255);
            } else if (phase == REVEAL && phaseT > 0.3f) {
                float k = easeOutBack(clamp01((phaseT - 0.3f) / 0.35f));
                String str; int col;
                if (result == 2) { str = "一样！再来"; col = Color.rgb(255, 241, 118); }
                else if (twoP) { str = result == 0 ? "1P 赢！" : "2P 赢！"; col = result == 0 ? P1_COLOR : P2_COLOR; }
                else if (result == 0) { str = "你赢啦！"; col = Color.rgb(178, 255, 89); }
                else { str = "差一点点！"; col = Color.rgb(255, 204, 128); }
                bigWord(c, str, 800, 250, 100, col, k, 255);
                text.setTextSize(36 * s);
                text.setColor(Color.argb((int) (230 * clamp01((phaseT - 0.5f) * 3)), 255, 255, 255));
                String why = result == 2 ? HAND_NAME[pick[0]] + " 碰 " + HAND_NAME[pick[1]]
                        : HAND_NAME[pick[result]] + " 赢 " + HAND_NAME[pick[1 - result]];
                c.drawText(why, X(800), Y(330), text);
            } else if (phase == PICK) {
                float k = easeOutBack(clamp01(phaseT / 0.35f));
                bigWord(c, twoP ? "偷偷出拳！" : "出什么呢？", 800, 250, 70, Color.WHITE, k, 230);
            }

            // 底部：出拳按钮 / 双人提示
            if (phase == PICK) {
                float k = easeOutCubic(clamp01(phaseT / 0.3f));
                if (twoP) { drawPadPanel(c, 400, 0, k); drawPadPanel(c, 1200, 1, k); }
                else drawButtons(c, k);
            }
            // 对手说话 / 宝宝模式的提示气泡
            if (!twoP && phase == PICK) drawTalk(c);
        }

        private void bigWord(Canvas c, String str, float x, float y, float size, int col, float k, int a) {
            c.save();
            c.scale(k, k, X(x), Y(y));
            text.setTextSize(size * s);
            text.setColor(Color.argb(a / 2, 0, 0, 0));
            c.drawText(str, X(x + 5), Y(y + 5) + size * s * 0.35f, text);
            text.setColor((col & 0x00FFFFFF) | (a << 24));
            c.drawText(str, X(x), Y(y) + size * s * 0.35f, text);
            c.restore();
        }

        private void drawPips(Canvas c, float cx, float cy, int who) {
            float gap = 52;
            float x0 = cx - (target - 1) * gap / 2;
            for (int i = 0; i < target; i++) {
                float x = x0 + i * gap;
                paint.setColor(Color.argb(110, 0, 0, 0));
                c.drawCircle(X(x), Y(cy), 20 * s, paint);
                if (i < wins[who]) {
                    float k = i == wins[who] - 1 ? easeOutBack(clamp01(pipT[who] / 0.4f)) : 1;
                    c.save();
                    c.scale(k, k, X(x), Y(cy));
                    emoji(c, "⭐", x, cy, 36, 255);
                    c.restore();
                }
            }
        }

        private void drawHandSlot(Canvas c, int i) {
            float hx = i == 0 ? 620 : 980, hy = 470;
            float tilt = i == 0 ? 12 : -12;
            if (phase == PICK) {
                if (locked[i] && (twoP || i == 0)) {
                    // 已出好：一张扣着的卡片翻过来（不露底）
                    float t = clamp01(flipT[i] / 0.35f);
                    float sx = Math.abs((float) Math.cos(Math.PI * (1 - easeOutBack(t)) * 0.5f));
                    c.save();
                    c.scale(Math.max(0.05f, sx), 1, X(hx), Y(hy));
                    paint.setColor(i == 0 ? Color.rgb(25, 118, 210) : Color.rgb(85, 139, 47));
                    rect.set(X(hx - 90), Y(hy - 120), X(hx + 90), Y(hy + 120));
                    c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    rect.set(X(hx - 74), Y(hy - 104), X(hx + 74), Y(hy + 104));
                    c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                    text.setTextSize(110 * s);
                    text.setColor(Color.WHITE);
                    c.drawText("?", X(hx), Y(hy + 38), text);
                    c.restore();
                    text.setTextSize(34 * s);
                    text.setColor(Color.rgb(178, 255, 89));
                    c.drawText("✔ 出好啦", X(hx), Y(hy + 170), text);
                    return;
                }
                // 还在想：拳头轻轻晃
                float bob = (float) Math.sin(time * 5 + i * 2) * 10;
                c.save();
                c.rotate(tilt + (float) Math.sin(time * 3 + i) * 5, X(hx), Y(hy));
                emoji(c, "✊", hx, hy + bob, 170, 255);
                c.restore();
                if (twoP || i == 1) {
                    text.setTextSize(34 * s);
                    text.setColor(Color.argb(220, 255, 255, 255));
                    int dots = 1 + (int) (time * 3) % 3;
                    c.drawText(twoP ? "想一想" + "...".substring(0, dots) : "...", X(hx), Y(hy + 170), text);
                }
                return;
            }
            if (phase == SHAKE) {
                // 跟着节拍：抬起来越来越慢，砸下去越来越快，落地时压扁一下
                int b = Math.min(2, (int) (phaseT / beat));
                float p = (phaseT - b * beat) / beat;
                float up;
                if (p < 0.5f) up = easeOutCubic(p / 0.5f);
                else up = 1 - easeInCubic((p - 0.5f) / 0.5f);
                float sq = p < 0.18f ? (1 - p / 0.18f) * 0.18f : 0;
                c.save();
                c.scale(1 + sq, 1 - sq, X(hx), Y(hy + 80));
                c.rotate(tilt - up * 18 * (i == 0 ? 1 : -1), X(hx), Y(hy));
                emoji(c, "✊", hx, hy - up * 120, 170, 255);
                c.restore();
                return;
            }
            // REVEAL：亮出手势，弹出来；赢的变大，输的缩小歪一下
            float pop = easeOutBack(clamp01(phaseT / 0.3f));
            float k = 0.5f + 0.5f * pop, rot = tilt;
            if (phaseT > 0.3f && result < 2) {
                float e = easeOutCubic(clamp01((phaseT - 0.3f) / 0.4f));
                if (result == i) { k *= 1 + 0.25f * e; rot += (float) Math.sin(time * 10) * 6 * e; }
                else { k *= 1 - 0.2f * e; rot += (i == 0 ? -25 : 25) * e; }
            }
            c.save();
            c.scale(k, k, X(hx), Y(hy));
            c.rotate(rot, X(hx), Y(hy));
            emoji(c, HAND[pick[i]], hx, hy, 180, 255);
            c.restore();
        }

        private void drawButtons(Canvas c, float k) {
            float y = 780 + (1 - k) * 160;
            int hint = baby ? beatOf(pick[1]) : -1;
            // 光圈缓动滑到选中的按钮
            paint.setColor(Color.argb(200, 255, 235, 59));
            c.drawCircle(X(curX), Y(y), (92 + 4 * (float) Math.sin(time * 6)) * s, paint);
            for (int i = 0; i < 3; i++) {
                float x = 560 + i * 240;
                boolean sel = i == cursor;
                if (i == hint) {   // 宝宝模式：能赢的那个按钮一闪一闪
                    paint.setColor(Color.argb((int) (120 + 100 * Math.sin(time * 7)), 178, 255, 89));
                    c.drawCircle(X(x), Y(y), 104 * s, paint);
                }
                paint.setColor(sel ? Color.rgb(255, 248, 225) : Color.argb(220, 255, 255, 255));
                c.drawCircle(X(x), Y(y), 80 * s, paint);
                float bob = sel ? (float) Math.sin(time * 6) * 4 : 0;
                emoji(c, HAND[i], x, y - 14 + bob, 84, 255);
                text.setTextSize(26 * s);
                text.setColor(Color.rgb(93, 64, 55));
                c.drawText(HAND_NAME[i], X(x), Y(y + 60), text);
            }
        }

        private void drawPadPanel(Canvas c, float cx, int who, float k) {
            float y = 790 + (1 - k) * 160;
            paint.setColor(Color.argb(120, 0, 0, 0));
            rect.set(X(cx - 300), Y(y - 70), X(cx + 300), Y(y + 70));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            String[] key = {"◀", "▲", "▶"};
            for (int i = 0; i < 3; i++) {
                float x = cx - 170 + i * 170;
                text.setTextSize(32 * s);
                text.setColor(who == 0 ? P1_COLOR : P2_COLOR);
                c.drawText(key[i], X(x - 52), Y(y + 12), text);
                emoji(c, HAND[i], x + 14, y, 70, locked[who] ? 90 : 255);
            }
        }

        private void drawTalk(Canvas c) {
            float k = easeOutBack(clamp01(talkT / 0.35f));
            float bx = 1310, by = 160;
            c.save();
            c.scale(k, k, X(bx - 40), Y(by + 70));
            paint.setColor(Color.WHITE);
            if (baby) {   // 宝宝模式：泡泡里直接画出它要出的手势
                rect.set(X(bx - 150), Y(by - 70), X(bx + 150), Y(by + 70));
                c.drawRoundRect(rect, 60 * s, 60 * s, paint);
                c.drawCircle(X(bx - 60), Y(by + 90), 16 * s, paint);
                c.drawCircle(X(bx - 40), Y(by + 120), 9 * s, paint);
                text.setTextSize(32 * s);
                text.setColor(Color.rgb(93, 64, 55));
                c.drawText("我要出", X(bx - 60), Y(by + 12), text);
                float wob = (float) Math.sin(time * 6) * 8;
                c.save();
                c.rotate(wob, X(bx + 70), Y(by));
                emoji(c, HAND[pick[1]], bx + 70, by, 80, 255);
                c.restore();
            } else {
                String str = TALK[opp];
                text.setTextSize(34 * s);
                float tw = text.measureText(str) / s + 70;
                rect.set(X(bx - tw / 2), Y(by - 44), X(bx + tw / 2), Y(by + 44));
                c.drawRoundRect(rect, 44 * s, 44 * s, paint);
                path.reset();
                path.moveTo(X(bx - 30), Y(by + 40)); path.lineTo(X(bx + 10), Y(by + 40)); path.lineTo(X(bx - 40), Y(by + 84)); path.close();
                c.drawPath(path, paint);
                text.setColor(Color.rgb(93, 64, 55));
                c.drawText(str, X(bx), Y(by + 12), text);
            }
            c.restore();
        }

        /**
         * 一个圆滚滚的小伙伴。shape：0 圆 1 圆角方块 2 葫芦 3 高椭圆；ears：0 无 1 尖耳 2 圆耳 3 触角 4 小角。
         * mood：0 普通 1 开心 2 难过 3 偷看 4 惊讶 5 用力。
         */
        private void drawBuddy(Canvas c, float cx, float cy, float k, int color, int shape, int ears, String hat, int mood, boolean faceLeft) {
            c.save();
            c.translate(X(cx), Y(cy));
            c.scale(s * k, s * k);
            float breathe = 1 + (float) Math.sin(time * 3 + cx) * 0.02f;
            c.scale(1 / breathe, breathe, 0, 110);
            int dark = Color.rgb(Color.red(color) * 3 / 4, Color.green(color) * 3 / 4, Color.blue(color) * 3 / 4);
            // 影子
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-100, 100, 100, 130);
            c.drawOval(rect, paint);
            // 耳朵 / 角
            paint.setColor(dark);
            if (ears == 1) {
                for (int sd = -1; sd <= 1; sd += 2) {
                    path.reset(); path.moveTo(sd * 40, -86); path.lineTo(sd * 92, -140); path.lineTo(sd * 92, -60); path.close();
                    c.drawPath(path, paint);
                }
            } else if (ears == 2) {
                c.drawCircle(-70, -82, 30, paint); c.drawCircle(70, -82, 30, paint);
            } else if (ears == 3) {
                paint.setStrokeWidth(6);
                c.drawLine(-30, -96, -50, -150, paint); c.drawLine(30, -96, 50, -150, paint);
                c.drawCircle(-50, -152, 12, paint); c.drawCircle(50, -152, 12, paint);
            } else if (ears == 4) {
                paint.setColor(Color.rgb(255, 236, 179));
                for (int sd = -1; sd <= 1; sd += 2) {
                    path.reset(); path.moveTo(sd * 50, -84); path.lineTo(sd * 96, -120); path.lineTo(sd * 76, -70); path.close();
                    c.drawPath(path, paint);
                }
            }
            // 身体
            paint.setColor(color);
            switch (shape) {
                case 1: rect.set(-100, -100, 100, 110); c.drawRoundRect(rect, 60, 60, paint); break;
                case 2: c.drawCircle(0, 40, 92, paint); c.drawCircle(0, -48, 68, paint); break;
                case 3: rect.set(-82, -120, 82, 112); c.drawOval(rect, paint); break;
                default: c.drawCircle(0, 6, 104, paint);
            }
            // 肚皮
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(-56, 20, 56, 100);
            c.drawOval(rect, paint);
            // 脸
            float fx = faceLeft ? -12 : 12, ey = -24;
            if (mood == 1) {   // 开心：弯弯眼 + 张嘴笑
                paint.setColor(Color.rgb(33, 33, 33));
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7);
                rect.set(fx - 52, ey - 14, fx - 20, ey + 14); c.drawArc(rect, 200, 140, false, paint);
                rect.set(fx + 20, ey - 14, fx + 52, ey + 14); c.drawArc(rect, 200, 140, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(198, 40, 40));
                rect.set(fx - 28, 6, fx + 28, 52); c.drawArc(rect, 0, 180, true, paint);
            } else if (mood == 2) {   // 难过：垂眼 + 小眼泪
                paint.setColor(Color.rgb(33, 33, 33));
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6);
                rect.set(fx - 52, ey - 6, fx - 20, ey + 18); c.drawArc(rect, 20, 140, false, paint);
                rect.set(fx + 20, ey - 6, fx + 52, ey + 18); c.drawArc(rect, 20, 140, false, paint);
                rect.set(fx - 20, 26, fx + 20, 50); c.drawArc(rect, 200, 140, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(129, 212, 250));
                float ty = (time * 60) % 40;
                c.drawCircle(fx - 40, ey + 24 + ty, 7, paint);
            } else {
                float look = mood == 3 ? -6 : 0, size = mood == 4 ? 17 : 14;
                for (int sd = -1; sd <= 1; sd += 2) {
                    float ex = fx + sd * 36;
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex, ey, size + 6, paint);
                    paint.setColor(Color.rgb(33, 33, 33));
                    c.drawCircle(ex + (faceLeft ? -3 : 3), ey + look, size - 3, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex + (faceLeft ? -6 : 0) + 3, ey + look - 4, 3.5f, paint);
                }
                paint.setColor(Color.rgb(120, 40, 40));
                if (mood == 4) c.drawCircle(fx, 30, 14, paint);
                else if (mood == 5) { rect.set(fx - 22, 24, fx + 22, 34); c.drawRoundRect(rect, 5, 5, paint); }
                else {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6);
                    rect.set(fx - 22, 6, fx + 22, 36); c.drawArc(rect, 20, 140, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            paint.setColor(Color.argb(110, 255, 138, 128));   // 腮红
            c.drawCircle(fx - 62, 12, 13, paint);
            c.drawCircle(fx + 62, 12, 13, paint);
            if (hat.length() > 0) {
                emo.setTextSize(70);
                emo.setAlpha(255);
                float hy = shape == 2 ? -110 : shape == 3 ? -118 : -100;
                c.drawText(hat, 30, hy + 20, emo);
            }
            c.restore();
        }

        // ---- HUD ----
        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void babyPill(Canvas c, float size) {
            String bs = "👶 宝宝模式";
            float wbb = pw(bs, size);
            float left = getWidth() * 0.03f;
            pill(c, left + wbb / 2, getHeight() * 0.06f + size * 1.9f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
        }

        private void drawHud(Canvas c, int w, int h) {
            float size = h * 0.036f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f;
            String a = "第 " + roundNo + " 局";
            float wa = pw("第 88 局", size);
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1, wa);
            String b = wins[0] + " : " + wins[1];
            float wb = pw("88 : 88", size);
            pill(c, w / 2f, cy, b, size, Color.rgb(255, 235, 59), 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wb);
            String t = "先赢 " + target + " 局";
            float wt = pw("先赢 8 局", size);
            pill(c, right - wt / 2, cy, t, size, Color.WHITE, 1, wt);
            if (baby) babyPill(c, size);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.56f, ch = h * 0.6f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 49, 27, 82));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(255, 235, 59);
            if (state == TITLE) {
                title = "猜拳大作战";
                sub = titleSel == 0 ? "◀　闯关赛 · 挑战 8 位怪怪朋友　▶" : "◀　双人对战 · 遥控器 vs 手柄　▶";
                l1 = "✊ 赢 ✌　　✌ 赢 ✋　　✋ 赢 ✊";
                l2 = titleSel == 0 ? "◀ ▶ 选手势，OK 出拳" + (unlocked > 0 ? "　已打败 " + unlocked + " 位" : "")
                        : "◀ 石头　▲ 剪刀　▶ 布，偷偷按，对方看不到";
                hint = "按 OK 开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "比分 " + wins[0] + " : " + wins[1];
                l1 = "◀ 重新开始这一场　　再按 返回 退出"; hint = "按 OK 继续";
            } else if (twoP) {
                boolean p1 = wins[0] > wins[1];
                title = p1 ? "1P 赢啦！" : "2P 赢啦！"; tc = p1 ? P1_COLOR : P2_COLOR;
                sub = wins[0] + " : " + wins[1]; l1 = "两个人都很棒！"; hint = "按 OK 再比一场";
            } else if (wins[0] > wins[1]) {
                if (champion) { title = "🏆 猜拳冠军！"; sub = "8 位朋友全部打败啦"; l1 = "你是最会猜拳的小朋友！"; hint = "按 OK 回到开始"; }
                else { title = "赢了" + NAME[opp] + "！"; sub = wins[0] + " : " + wins[1]; l1 = "下一位：" + NAME[opp + 1] + " · " + TRAIT[opp + 1]; hint = "按 OK 挑战下一位"; }
                tc = Color.rgb(178, 255, 89);
            } else {
                title = "差一点点！"; tc = Color.rgb(255, 204, 128); sub = wins[0] + " : " + wins[1];
                l1 = "提示：" + NAME[opp] + TRAIT[opp]; hint = "按 OK 再试一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.042f);
            c.drawText(sub, cx, y + ch * 0.36f, text);
            text.setTextSize(h * 0.032f);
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
