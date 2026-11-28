package com.jack.tvdrum;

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

import java.util.Random;

/**
 * 架子鼓：8 个大鼓垫。▼ 大鼓、◀ 军鼓、▲ 踩镲、▶ 嗵鼓、OK 大镲；数字键 1~8 对应全部 8 个（6 低嗵鼓、7 牛铃、8 拍手），
 * 手柄 X 拍手、Y / R1 牛铃、L1 低嗵鼓。
 * 三种玩法：自由打（有伴奏音乐）、跟着节奏（音符从右往左走，到线上会停下来等你，不着急）、录音回放（录两小节，跟伴奏一起循环播放）。
 * 宝宝模式：随便按哪个键，都会在合拍的时候打出合适的鼓（大鼓、军鼓、踩镲轮流），跟着节奏里按哪个键都算对。
 */
public class DrumActivity extends Activity {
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
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PATTERN = 1, PLAY = 2, PAUSE = 3, DONE = 4;
        private static final int FREE = 0, FOLLOW = 1, RECORD = 2;
        private static final int REC_READY = 0, REC_ON = 1, REC_PLAY = 2;
        private static final float SIXT = 0.15f;          // 100 BPM 的十六分音符
        private static final int LOOP = 32;               // 录音长度：两小节 = 32 个十六分
        private static final int K = Drums.KICK, S = Drums.SNARE, HH = Drums.HAT, T = Drums.TOM, L = Drums.TOM_LO,
                X = Drums.CRASH, B = Drums.COWBELL, C = Drums.CLAP;

        // 鼓垫位置（虚拟画布）
        private static final float[] PX = {800, 480, 800, 1120, 1430, 800, 1430, 1430};
        private static final float[] PY = {785, 555, 338, 555, 712, 555, 340, 526};
        private static final float[] PR = {108, 104, 96, 98, 78, 92, 78, 78};
        private static final int[] PCOL = {
                Color.rgb(229, 57, 53), Color.rgb(30, 136, 229), Color.rgb(255, 202, 40), Color.rgb(67, 160, 71),
                Color.rgb(142, 36, 170), Color.rgb(255, 179, 0), Color.rgb(158, 158, 158), Color.rgb(255, 112, 67)};
        private static final String[] PKEY = {"▼", "◀", "▲", "▶", "6", "OK", "7", "8"};

        private static final String[] MODE_NAME = {"自由打", "跟着节奏", "录音回放"};
        private static final String[] MODE_ICON = {"🥁", "🎵", "🎤"};
        private static final String[] PAT_NAME = {"咚 · 咚", "咚 · 嚓", "动次打次", "小鼓手", "拍拍手", "大镲来啦"};
        // 每个节奏两小节（16 个八分音符），成对写：位置, 鼓
        private static final int[][] PATS = {
                {0, K, 4, K, 8, K, 12, K},
                {0, K, 4, S, 8, K, 12, S},
                {0, K, 2, HH, 4, S, 6, HH, 8, K, 10, HH, 12, S, 14, HH},
                {0, K, 2, HH, 4, S, 6, HH, 8, K, 9, K, 12, S, 13, T, 14, T, 15, L},
                {0, K, 2, B, 4, C, 6, B, 8, K, 10, B, 12, C, 14, C},
                {0, X, 4, S, 8, K, 10, K, 12, S, 13, T, 14, L, 15, X},
        };
        // 录音伴奏的低音：十六分位置 → 低音编号
        private static final int[] BASS_AT = new int[LOOP];
        static {
            for (int i = 0; i < LOOP; i++) BASS_AT[i] = -1;
            BASS_AT[0] = 0; BASS_AT[6] = 0; BASS_AT[12] = 3; BASS_AT[16] = 1; BASS_AT[22] = 1; BASS_AT[28] = 2;
        }

        static final class Bit { boolean on; float x, y, vx, vy, life, max, size, rot, vr; int color; boolean note; }
        static final class Pop { boolean on; float x, y, age, life, size; String s; int color; }

        private final Bit[] bits = new Bit[180];
        private final Pop[] pops = new Pop[20];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private Drums drums = new Drums();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();

        private int state = TITLE, mode = FREE, pat, doneMask, stars;
        private float time, cardT, clock, shownStars, starPulse;
        private final float[] modeK = {1, 1, 1}, patK = new float[6];
        private final float[] padHit = {9, 9, 9, 9, 9, 9, 9, 9}, padGlow = new float[8];
        private float armL = 9, armR = 9;
        // 节拍格子：从 slotT0 开始每个十六分触发一次 fireSlot
        private float slotT0;
        private int lastSlot = -1;
        private final int[] pendSlot = {-1, -1, -1, -1};
        // 跟着节奏
        private int[] noteStep = new int[64], noteDrum = new int[64];
        private final float[] noteHit = new float[64], noteHitX = new float[64];
        private int noteN, next;
        private float pos, waitT;
        // 录音
        private int recState = REC_READY, recN;
        private final int[] recSlot = new int[96], recDrum = new int[96];
        private float recFlash;
        private final int[] stack = new int[LOOP];
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("drum", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.max(0, Math.min(2, prefs.getInt("mode", 0)));
            pat = Math.max(0, Math.min(PATS.length - 1, prefs.getInt("pat", 0)));
            doneMask = prefs.getInt(baby ? "done_baby" : "done", 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            for (int i = 0; i < pops.length; i++) pops[i] = new Pop();
            for (int i = 0; i < 6; i++) patK[i] = 1;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void start() {
            state = PLAY;
            clock = 0; slotT0 = 0; lastSlot = -1;
            for (int i = 0; i < 4; i++) pendSlot[i] = -1;
            prefs.edit().putInt("mode", mode).putInt("pat", pat).apply();
            sound(Sfx.START);
            if (music != null) music.pause();
            if (mode == FREE) {
                if (musicOn && music != null) music.restart();
            } else if (mode == FOLLOW) {
                buildNotes();
            } else {
                recState = REC_READY; recN = 0;
            }
        }

        private void buildNotes() {
            int[] p = PATS[pat];
            int reps = baby ? 2 : 3;
            noteN = 0;
            for (int r = 0; r < reps; r++)
                for (int i = 0; i < p.length; i += 2) {
                    noteStep[noteN] = r * 16 + p[i] + 4;   // 前面空 4 拍，音符从右边走进来
                    noteDrum[noteN] = p[i + 1];
                    noteHit[noteN] = -1;
                    noteN++;
                }
            next = 0; pos = 0; stars = 0; shownStars = 0; waitT = 0;
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
            if (drums != null) drums.stopAll();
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
            if (state == PATTERN) { state = TITLE; cardT = 0; sound(Sfx.CLICK); return false; }
            if (state == DONE) { state = PATTERN; cardT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        /** 按键 → 鼓；-1 表示不是打鼓的键。 */
        private static int drumFor(int k) {
            if (k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_8) return NUM_DRUM[k - KeyEvent.KEYCODE_1];
            if (k >= KeyEvent.KEYCODE_NUMPAD_1 && k <= KeyEvent.KEYCODE_NUMPAD_8) return NUM_DRUM[k - KeyEvent.KEYCODE_NUMPAD_1];
            if (isOk(k)) return X;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_DOWN: return K;
                case KeyEvent.KEYCODE_DPAD_LEFT: return S;
                case KeyEvent.KEYCODE_DPAD_UP: return HH;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return T;
                case KeyEvent.KEYCODE_BUTTON_X: case KeyEvent.KEYCODE_MENU: return C;
                case KeyEvent.KEYCODE_BUTTON_Y: case KeyEvent.KEYCODE_BUTTON_R1: case KeyEvent.KEYCODE_CHANNEL_UP: return B;
                case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_CHANNEL_DOWN: return L;
                case KeyEvent.KEYCODE_BUTTON_L2: case KeyEvent.KEYCODE_BUTTON_R2: return X;
            }
            return -1;
        }

        private static final int[] NUM_DRUM = {K, S, HH, T, X, L, B, C};

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                int d = drumFor(k);
                if (d < 0) return false;
                if (repeat > 0) return true;   // 按住不连打
                press(d);
                return true;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (cardT < 0.25f) return true;
                if (state == TITLE) {
                    if (mode == FOLLOW) { state = PATTERN; cardT = 0; sound(Sfx.CLICK); } else start();
                } else if (state == PATTERN || state == DONE) {
                    start();
                } else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (mode == FREE && musicOn && music != null) music.resume();
                }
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
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int dir = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) { mode = (mode + dir + 3) % 3; modeK[mode] = 0.75f; sound(Sfx.MOVE); }
                    else if (state == PATTERN || state == DONE) {
                        pat = (pat + dir + PATS.length) % PATS.length; patK[pat] = 0.75f; sound(Sfx.MOVE);
                        if (state == DONE) { state = PATTERN; cardT = 1; }
                    } else if (state == PAUSE) {
                        if (dir < 0) start();                              // ◀ 重来
                        else { state = TITLE; cardT = 0; if (drums != null) drums.stopAll(); }   // ▶ 换玩法
                    }
                    return true;
                }
            }
            return false;
        }

        /** 小朋友按了鼓 d。 */
        private void press(int d) {
            if (drums == null || !drums.isReady()) return;
            if (baby) { babyPress(d); return; }
            hit(d, 1f);
            if (mode == FOLLOW) follow(d);
            else if (mode == RECORD) record(d);
        }

        private void babyPress(int d) {
            if (mode == FOLLOW) {   // 宝宝：按哪个都算对，打出下一个音符的鼓
                if (next < noteN && noteStep[next] - pos < 2.5f) { int want = noteDrum[next]; hit(want, 1f); follow(want); }
                else hit(next < noteN ? noteDrum[next] : K, 0.8f);
                return;
            }
            if (mode == RECORD && recState == REC_READY) {   // 第一下马上开始录
                beginRecord();
                int g = groove(0);
                hit(g, 1f);
                addRec(0, g);
                return;
            }
            // 自由打 / 录音中：排到下一个十六分音符上，按节拍选鼓
            float now = (clock - slotT0) / SIXT;
            int target = (int) Math.ceil(now - 0.05f);
            if (target <= lastSlot) target = lastSlot + 1;
            for (int i = 0; i < 4; i++) if (pendSlot[i] == target) return;   // 同一格已经有了
            for (int i = 0; i < 4; i++) if (pendSlot[i] < 0) { pendSlot[i] = target; return; }
        }

        /** 宝宝模式按节拍选鼓：强拍大鼓、二四拍军鼓，其他踩镲。 */
        private static int groove(int slot) {
            int b = slot % 16;
            if (slot % 64 == 0) return X;
            if (b == 0 || b == 8 || b == 10) return K;
            if (b == 4 || b == 12) return S;
            return HH;
        }

        private void follow(int d) {
            if (next >= noteN) return;
            if (noteDrum[next] == d && noteStep[next] - pos < 1.2f) {
                noteHit[next] = 0;
                noteHitX[next] = laneX(noteStep[next]);
                next++;
                stars++; starPulse = 1;
                sound(Sfx.STAR);
                sparkle(noteHitX[next - 1], 175, PCOL[d]);
                if (next >= noteN) finishFollow();
            }
        }

        private void finishFollow() {
            state = DONE; cardT = -0.4f;
            doneMask |= 1 << pat;
            prefs.edit().putInt(baby ? "done_baby" : "done", doneMask).apply();
            sound(Sfx.CHEER);
            confetti();
        }

        private void beginRecord() {
            recState = REC_ON; recN = 0;
            slotT0 = clock; lastSlot = 0;
            fireBacking(0);
            sound(Sfx.REC);
            recFlash = 1;
        }

        private void record(int d) {
            if (recState == REC_READY) { beginRecord(); addRec(0, d); return; }
            if (recState != REC_ON) return;
            int q = Math.round((clock - slotT0) / SIXT) % LOOP;
            addRec(q, d);
        }

        private void addRec(int q, int d) {
            for (int i = 0; i < recN; i++) if (recSlot[i] == q && recDrum[i] == d) return;
            if (recN >= recSlot.length) return;
            recSlot[recN] = q; recDrum[recN] = d; recN++;
        }

        /** 真正发出鼓声 + 动画。 */
        private void hit(int d, float vol) {
            if (drums != null) drums.play(d, vol);
            padHit[d] = 0;
            if (PX[d] < 800) armL = 0; else if (PX[d] > 800) armR = 0; else { armL = 0; armR = 0; }
            int n = d == X || d == HH ? 7 : 5;
            for (int i = 0; i < n; i++) {
                Bit b = bit();
                if (b == null) break;
                double a = -Math.PI / 2 + (random.nextFloat() - 0.5f) * 2.4f;
                float sp = 220 + random.nextFloat() * 260;
                b.x = PX[d] + (float) Math.cos(a) * PR[d] * 0.6f; b.y = PY[d] + (float) Math.sin(a) * PR[d] * 0.6f;
                b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.7f + random.nextFloat() * 0.3f; b.color = lighten(PCOL[d]); b.note = i % 2 == 0;
                b.size = 30 + random.nextFloat() * 14; b.rot = 0; b.vr = (random.nextFloat() - 0.5f) * 240;
            }
        }

        // ------------------------------------------------------------ 节拍

        private void fireSlot(int slot) {
            for (int i = 0; i < 4; i++) {
                if (pendSlot[i] != slot) continue;
                pendSlot[i] = -1;
                int g = groove(slot);
                hit(g, slot % 2 == 1 ? 0.65f : 1f);
                if (mode == RECORD && recState == REC_ON) addRec(slot % LOOP, g);
            }
            if (mode != RECORD || recState == REC_READY) return;
            fireBacking(slot);
            if (recState == REC_PLAY) {
                int q = slot % LOOP;
                for (int i = 0; i < recN; i++) if (recSlot[i] == q) hit(recDrum[i], 0.95f);
            }
        }

        private void fireBacking(int slot) {
            if (drums == null) return;
            int q = slot % LOOP;
            if (q % 2 == 0) drums.play(Drums.SHAKER, q % 8 == 0 ? 0.9f : 0.55f);
            if (musicOn && BASS_AT[q] >= 0) drums.play(Drums.BASS + BASS_AT[q], 0.9f);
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
            if (drums != null) { drums.release(); drums = null; }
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

        private float laneX(float step) { return 250 + (step - pos) * 74; }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.38f);
            for (int i = 0; i < 8; i++) padHit[i] += dt;
            armL += dt; armR += dt;
            for (int i = 0; i < 3; i++) modeK[i] += (1 - modeK[i]) * Math.min(1, dt * 10);
            for (int i = 0; i < 6; i++) patK[i] += (1 - patK[i]) * Math.min(1, dt * 10);
            starPulse = Math.max(0, starPulse - dt * 4);
            recFlash = Math.max(0, recFlash - dt * 2);
            shownStars += (stars - shownStars) * Math.min(1, dt * 10);
            if (Math.abs(stars - shownStars) < 0.5f) shownStars = stars;
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt;
                if (b.life <= 0) { b.on = false; continue; }
                b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                if (b.note) { b.vx *= 1 - dt * 2; b.vy = b.vy * (1 - dt * 2) - 30 * dt; } else b.vy += 900 * dt;
            }
            for (Pop p : pops) if (p.on) { p.age += dt; if (p.age >= p.life) p.on = false; }
            for (int i = 0; i < noteN; i++) if (noteHit[i] >= 0) noteHit[i] += dt;

            // 鼓垫的提示光：跟着节奏时提示下一个要打的鼓
            int want = -1;
            if (state == PLAY && mode == FOLLOW && next < noteN && noteStep[next] - pos < 3) want = noteDrum[next];
            for (int i = 0; i < 8; i++) padGlow[i] += ((i == want ? 1 : 0) - padGlow[i]) * Math.min(1, dt * 8);

            if (state != PLAY) return;
            clock += dt;
            // 录满两小节：转成循环播放（要在触发节拍之前判断，第二遍的第一拍才会响）
            if (mode == RECORD && recState == REC_ON && clock - slotT0 >= LOOP * SIXT - 0.0001f) {
                if (recN == 0) {
                    recState = REC_READY;
                    pop(W / 2, 300, "再试一次吧 🥁", Color.WHITE, 52);
                } else {
                    recState = REC_PLAY;
                    sound(Sfx.PICK);
                    pop(W / 2, 300, "听！🔁", Color.rgb(255, 213, 79), 60);
                }
            }
            int now = (int) Math.floor((clock - slotT0) / SIXT);
            boolean slots = mode == FREE || (mode == RECORD && recState != REC_READY);
            if (slots) while (lastSlot < now) fireSlot(++lastSlot);
            else lastSlot = now;

            if (mode == FOLLOW && next < noteN) {
                float speed = baby ? 1 / 0.55f : 1 / 0.42f;
                float gap = noteStep[next] - pos;
                float k = clamp01(gap / 0.4f);   // 快到线上还没打：慢慢减速停下来等
                float v = Math.max(speed * 0.04f, speed * k * k * (3 - 2 * k));
                pos = Math.min(noteStep[next], pos + v * dt);
                if (noteStep[next] - pos < 0.02f) waitT += dt; else waitT = 0;
            }
        }

        private Bit bit() {
            for (Bit b : bits) if (!b.on) { b.on = true; return b; }
            return null;
        }

        private void sparkle(float x, float y, int color) {
            for (int i = 0; i < 10; i++) {
                Bit b = bit();
                if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 250;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 150;
                b.max = b.life = 0.5f + random.nextFloat() * 0.3f; b.color = i % 2 == 0 ? Color.rgb(255, 235, 59) : lighten(color);
                b.note = false; b.size = 26; b.rot = 0; b.vr = 300;
            }
        }

        private void confetti() {
            for (int i = 0; i < 60; i++) {
                Bit b = bit();
                if (b == null) return;
                b.x = random.nextFloat() * W; b.y = -20 - random.nextFloat() * 200;
                b.vx = (random.nextFloat() - 0.5f) * 200; b.vy = 100 + random.nextFloat() * 200;
                b.max = b.life = 2.2f + random.nextFloat(); b.color = PCOL[i % 8]; b.note = false; b.size = 30;
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 500;
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            for (Pop p : pops) if (!p.on) {
                p.on = true; p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.age = 0; p.life = 1.3f;
                return;
            }
        }

        private static int lighten(int c) {
            return Color.rgb((Color.red(c) + 255) / 2, (Color.green(c) + 255) / 2, (Color.blue(c) + 255) / 2);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(49, 27, 146), Color.rgb(26, 35, 126), Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，避免残留透明度
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 舞台灯光：缓慢摇摆的柔光
            for (int i = 0; i < 3; i++) {
                float lx = 300 + i * 500 + (float) Math.sin(time * 0.5f + i * 2) * 120;
                paint.setColor(Color.argb(26, 255, 255, 255));
                path.reset();
                path.moveTo(X(lx - 30), Y(0)); path.lineTo(X(lx + 30), Y(0));
                path.lineTo(X(lx + 260), Y(900)); path.lineTo(X(lx - 260), Y(900)); path.close();
                c.drawPath(path, paint);
            }
            // 地板
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(-200), Y(800), X(1800), Y(1100));
            c.drawOval(rect, paint);
            // 闪烁的小星星
            text.setTextSize(22 * s);
            for (int i = 0; i < 14; i++) {
                float sx = (i * 397) % 1600, sy = 60 + (i * 211) % 300;
                int a = (int) (60 + 60 * Math.sin(time * 2 + i));
                text.setColor(Color.argb(a, 255, 255, 255));
                c.drawText("✦", X(sx), Y(sy), text);
            }

            drawDrummer(c);
            if (state == PLAY || state == PAUSE) {
                if (mode == FOLLOW) drawLane(c);
                else if (mode == RECORD) drawTimeline(c);
            }
            for (int i = 0; i < 8; i++) drawPad(c, i);
            drawBits(c);
            drawPops(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
            if (drums != null && !drums.isReady()) {
                text.setTextSize(30 * s); text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText("🥁 …", X(800), Y(880), text);
            }
        }

        private void drawPad(Canvas c, int i) {
            float t = padHit[i];
            float k;   // 被打：先快速压下去，再带回弹地弹回来
            if (t < 0.06f) k = 1 - 0.13f * easeOutCubic(t / 0.06f);
            else if (t < 0.4f) k = 0.87f + 0.13f * easeOutBack((t - 0.06f) / 0.34f);
            else k = 1;
            float glow = padGlow[i];
            float r = PR[i] * (1 + 0.06f * glow * (0.5f + 0.5f * (float) Math.sin(time * 8)));
            float cx = X(PX[i]), cy = Y(PY[i]);
            // 提示光圈
            if (glow > 0.02f) {
                paint.setColor(Color.argb((int) (150 * glow), 255, 255, 140));
                c.drawCircle(cx, cy, (r + 26) * s, paint);
            }
            // 打击波纹：放大并淡出
            if (t < 0.5f) {
                float e = easeOutCubic(t / 0.5f);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8 * s * (1 - e));
                paint.setColor((lighten(PCOL[i]) & 0x00FFFFFF) | ((int) (220 * (1 - e)) << 24));
                c.drawCircle(cx, cy, r * (1 + 0.45f * e) * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.save();
            c.translate(cx, cy);
            boolean cym = i == HH || i == X;
            if (cym) {   // 镲：晃一晃（上下压扁，慢慢衰减）
                float wob = t < 1.2f ? (float) Math.sin(t * 28) * (float) Math.exp(-t * 4) * 0.18f : 0;
                c.scale(k, k * (1 - Math.abs(wob)));
                c.rotate(wob * 30);
            } else c.scale(k, k);
            c.scale(s, s);
            // 影子
            paint.setColor(Color.argb(80, 0, 0, 0));
            c.drawCircle(6, 12, r, paint);
            if (cym) drawCymbal(c, r, i == HH);
            else if (i == B) drawCowbell(c, r);
            else if (i == C) drawClap(c, r);
            else drawDrumHead(c, r, PCOL[i], i == K);
            // 按键提示小气泡
            float bx = r * 0.72f, by = r * 0.72f, br = PKEY[i].length() > 1 ? 30 : 24;
            paint.setColor(Color.argb(230, 255, 255, 255));
            c.drawCircle(bx, by, br, paint);
            text.setColor(Color.rgb(49, 27, 146));
            text.setTextSize(PKEY[i].length() > 1 ? 24 : 28);
            c.drawText(PKEY[i], bx, by + 10, text);
            c.restore();
        }

        private void drawDrumHead(Canvas c, float r, int col, boolean kick) {
            paint.setColor(col);
            c.drawCircle(0, 0, r, paint);
            paint.setColor(Color.argb(70, 0, 0, 0));
            c.drawCircle(0, 0, r * 0.9f, paint);
            // 螺丝
            paint.setColor(Color.rgb(224, 224, 224));
            for (int j = 0; j < 8; j++) {
                double a = j * Math.PI / 4;
                c.drawCircle((float) Math.cos(a) * r * 0.95f, (float) Math.sin(a) * r * 0.95f, r * 0.06f, paint);
            }
            paint.setColor(Color.rgb(250, 248, 240));
            c.drawCircle(0, 0, r * 0.82f, paint);
            paint.setColor(Color.rgb(236, 232, 220));
            c.drawCircle(0, 0, r * 0.5f, paint);
            if (kick) {   // 大鼓前面画一颗星
                paint.setColor(col);
                star(c, 0, 0, r * 0.38f, r * 0.16f);
            } else {
                paint.setColor(Color.argb(60, 0, 0, 0));
                c.drawCircle(0, 0, r * 0.12f, paint);
            }
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(-r * 0.6f, -r * 0.7f, r * 0.1f, -r * 0.35f);
            c.drawOval(rect, paint);
        }

        private void drawCymbal(Canvas c, float r, boolean hat) {
            paint.setColor(Color.rgb(230, 170, 30));
            c.drawCircle(0, 0, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            paint.setColor(Color.argb(90, 120, 70, 0));
            for (float f = 0.3f; f < 1f; f += 0.12f) c.drawCircle(0, 0, r * f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(0, 0, r * 0.26f, paint);
            paint.setColor(hat ? Color.rgb(97, 97, 97) : Color.rgb(255, 236, 179));
            c.drawCircle(0, 0, r * 0.09f, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));
            rect.set(-r * 0.75f, -r * 0.55f, -r * 0.05f, -r * 0.3f);
            c.drawOval(rect, paint);
        }

        private void drawCowbell(Canvas c, float r) {
            paint.setColor(Color.rgb(84, 110, 122));
            c.drawCircle(0, 0, r, paint);
            paint.setColor(Color.rgb(207, 216, 220));
            path.reset();
            path.moveTo(-r * 0.28f, -r * 0.55f); path.lineTo(r * 0.28f, -r * 0.55f);
            path.lineTo(r * 0.5f, r * 0.5f); path.lineTo(-r * 0.5f, r * 0.5f); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(144, 164, 174));
            rect.set(-r * 0.5f, r * 0.38f, r * 0.5f, r * 0.55f);
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(96, 125, 139));
            rect.set(-r * 0.12f, -r * 0.78f, r * 0.12f, -r * 0.55f);
            c.drawRoundRect(rect, 6, 6, paint);
        }

        private void drawClap(Canvas c, float r) {
            paint.setColor(Color.rgb(255, 112, 67));
            c.drawCircle(0, 0, r, paint);
            paint.setColor(Color.rgb(255, 204, 188));
            c.drawCircle(0, 0, r * 0.82f, paint);
            text.setTextSize(r * 0.9f);
            text.setColor(Color.BLACK);
            c.drawText("👏", 0, r * 0.32f, text);
        }

        private void star(Canvas c, float x, float y, float ro, float ri) {
            path.reset();
            for (int j = 0; j < 10; j++) {
                double a = -Math.PI / 2 + j * Math.PI / 5;
                float rr = j % 2 == 0 ? ro : ri;
                float px = x + (float) Math.cos(a) * rr, py = y + (float) Math.sin(a) * rr;
                if (j == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            c.drawPath(path, paint);
        }

        /** 左边的小熊鼓手：跟着节拍点头，打左边的鼓挥左手，右边的挥右手。 */
        private void drawDrummer(Canvas c) {
            float bob = (state == PLAY && (mode == FREE || (mode == RECORD && recState != REC_READY)))
                    ? (float) Math.abs(Math.sin(clock * Math.PI / 0.6f)) * 10 : (float) Math.sin(time * 2) * 4;
            c.save();
            c.translate(X(175), Y(640));
            c.scale(s, s);
            int fur = Color.rgb(161, 110, 72), light = Color.rgb(215, 170, 130);
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(-110, 150, 110, 190); c.drawOval(rect, paint);
            paint.setColor(fur);
            rect.set(-80, 0, 80, 170); c.drawRoundRect(rect, 70, 70, paint);
            paint.setColor(light);
            rect.set(-48, 40, 48, 150); c.drawOval(rect, paint);
            // 头
            c.save();
            c.translate(0, -bob);
            paint.setColor(fur);
            c.drawCircle(-52, -78, 24, paint); c.drawCircle(52, -78, 24, paint);
            c.drawCircle(0, -40, 70, paint);
            paint.setColor(light);
            c.drawCircle(-52, -78, 12, paint); c.drawCircle(52, -78, 12, paint);
            rect.set(-32, -32, 32, 12); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(-24, -52, 7, paint); c.drawCircle(24, -52, 7, paint);
            rect.set(-10, -26, 10, -12); c.drawOval(rect, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-22, -54, 2.4f, paint); c.drawCircle(26, -54, 2.4f, paint);
            paint.setColor(Color.rgb(255, 138, 128));
            c.drawCircle(-44, -30, 9, paint); c.drawCircle(44, -30, 9, paint);
            c.restore();
            // 小鼓
            paint.setColor(Color.rgb(229, 57, 53));
            rect.set(-70, 110, 70, 175); c.drawRoundRect(rect, 14, 14, paint);
            paint.setColor(Color.rgb(250, 248, 240));
            rect.set(-74, 98, 74, 124); c.drawOval(rect, paint);
            // 手臂 + 鼓棒
            for (int sd = -1; sd <= 1; sd += 2) {
                float at = sd < 0 ? armL : armR;
                float sw = at < 0.05f ? easeOutCubic(at / 0.05f) : at < 0.35f ? 1 - easeInOutCubic((at - 0.05f) / 0.3f) : 0;
                float ang = sd * (-35 + 55 * sw);
                c.save();
                c.translate(sd * 62, 50);
                c.rotate(ang);
                paint.setColor(fur);
                rect.set(-16, -10, 16, 70); c.drawRoundRect(rect, 16, 16, paint);
                paint.setColor(Color.rgb(255, 224, 178));
                paint.setStrokeWidth(8);
                paint.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(0, 64, -sd * 70, 40, paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
                c.restore();
            }
            c.restore();
        }

        private void drawLane(Canvas c) {
            float y0 = 135, y1 = 215;
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(X(110), Y(y0), X(1490), Y(y1));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            // 节拍刻度
            paint.setColor(Color.argb(50, 255, 255, 255));
            for (int st = (int) Math.floor(pos) - 4; st < pos + 20; st++) {
                float x = laneX(st);
                if (x < 130 || x > 1470) continue;
                float hh = st % 8 == 4 ? 30 : 12;
                rect.set(X(x - 2), Y(175 - hh), X(x + 2), Y(175 + hh));
                c.drawRect(rect, paint);
            }
            // 判定线
            float pulse = waitT > 0 ? 0.5f + 0.5f * (float) Math.sin(time * 9) : 0;
            paint.setColor(Color.argb((int) (160 + 80 * pulse), 255, 255, 255));
            c.drawCircle(X(250), Y(175), (44 + 4 * pulse) * s, paint);
            paint.setColor(Color.rgb(40, 30, 110));
            c.drawCircle(X(250), Y(175), 38 * s, paint);
            c.save();
            c.clipRect(X(110), Y(y0 - 60), X(1490), Y(y1 + 60));
            for (int i = noteN - 1; i >= 0; i--) {
                int d = noteDrum[i];
                if (noteHit[i] >= 0) {   // 打中的音符：弹大、上浮、淡出
                    float t = noteHit[i] / 0.45f;
                    if (t >= 1) continue;
                    float k = 1 + 0.6f * easeOutCubic(t);
                    drawNote(c, noteHitX[i], 175 - 40 * easeOutCubic(t), k, d, (int) (255 * (1 - t)));
                    continue;
                }
                float x = laneX(noteStep[i]);
                if (x > 1530 || x < 80) continue;
                float k = 1;
                if (i == next && waitT > 0) k = 1 + 0.12f * (float) Math.sin(time * 9);   // 等着的那个音符轻轻跳
                float enter = clamp01((1500 - x) / 120);   // 从右边进来时放大
                drawNote(c, x, 175, k * (0.4f + 0.6f * easeOutBack(enter)), d, 255);
            }
            c.restore();
            // 等待时，在要打的鼓上方跳动的小箭头
            if (waitT > 0.2f && next < noteN) {
                int d = noteDrum[next];
                float by = PY[d] - PR[d] - 50 - 16 * Math.abs((float) Math.sin(time * 6));
                text.setTextSize(54 * s);
                text.setColor(Color.rgb(255, 241, 118));
                c.drawText("⬇", X(PX[d]), Y(by), text);
            }
        }

        private void drawNote(Canvas c, float x, float y, float k, int d, int alpha) {
            float r = 32 * k;
            paint.setColor((PCOL[d] & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setColor(Color.argb(alpha * 200 / 255, 255, 255, 255));
            c.drawCircle(X(x), Y(y), r * 0.72f * s, paint);
            text.setColor((Color.rgb(49, 27, 146) & 0x00FFFFFF) | (alpha << 24));
            text.setTextSize((PKEY[d].length() > 1 ? 22 : 30) * k * s);
            c.drawText(PKEY[d], X(x), Y(y) + 10 * k * s, text);
        }

        /** 录音：两小节 32 格的小时间条，录下的鼓点用彩色圆点表示，播放头跟着走。 */
        private void drawTimeline(Canvas c) {
            float x0 = 230, x1 = 1370, y = 175, step = (x1 - x0) / LOOP;
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(X(110), Y(130), X(1490), Y(220));
            c.drawRoundRect(rect, 45 * s, 45 * s, paint);
            for (int q = 0; q < LOOP; q++) {
                paint.setColor(Color.argb(q % 8 == 0 ? 110 : 45, 255, 255, 255));
                c.drawCircle(X(x0 + (q + 0.5f) * step), Y(y), (q % 4 == 0 ? 6 : 3.5f) * s, paint);
            }
            java.util.Arrays.fill(stack, 0);
            for (int i = 0; i < recN; i++) {
                int q = recSlot[i];
                float dy = (stack[q]++ % 3 - 1) * 22;
                paint.setColor(PCOL[recDrum[i]]);
                c.drawCircle(X(x0 + (q + 0.5f) * step), Y(y + dy), 11 * s, paint);
            }
            // 左边的录音按钮
            float rp = recState == REC_ON ? 0.5f + 0.5f * (float) Math.sin(time * 8) : 0;
            paint.setColor(recState == REC_ON ? Color.rgb(255, 82, 82) : recState == REC_READY ? Color.rgb(239, 154, 154) : Color.rgb(102, 187, 106));
            c.drawCircle(X(165), Y(y), (30 + 5 * rp + 16 * recFlash) * s, paint);
            text.setTextSize(32 * s);
            text.setColor(Color.WHITE);
            c.drawText(recState == REC_PLAY ? "▶" : "●", X(165), Y(y) + 11 * s, text);
            if (recState != REC_READY) {
                float ph = ((clock - slotT0) / SIXT) % LOOP;
                float px = x0 + ph * step;
                paint.setColor(Color.argb(220, 255, 241, 118));
                rect.set(X(px - 3), Y(y - 34), X(px + 3), Y(y + 34));
                c.drawRoundRect(rect, 3 * s, 3 * s, paint);
            } else {
                float b = (float) Math.abs(Math.sin(time * 3));
                text.setTextSize(34 * s);
                text.setColor(Color.argb((int) (150 + 100 * b), 255, 255, 255));
                c.drawText("🥁 → ●", X(800), Y(y) + 12 * s, text);
            }
        }

        private void drawBits(Canvas c) {
            for (Bit b : bits) {
                if (!b.on) continue;
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.6f));
                text.setTextSize(b.size * s);
                text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.save();
                c.rotate(b.rot, X(b.x), Y(b.y));
                c.drawText(b.note ? "♪" : "★", X(b.x), Y(b.y) + b.size * 0.35f * s, text);
                c.restore();
            }
        }

        private void drawPops(Canvas c) {
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                if (!p.on) continue;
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
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变化时不挪动
            c.drawText(str, x + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE || state == PATTERN) return;
            float size = 34 * s, cy = Y(60), x = X(40);
            String m = MODE_ICON[mode] + " " + MODE_NAME[mode];
            float wm = pw("🎤 跟着节奏", size);
            pill(c, x, cy, m, size, Color.WHITE, 1, wm);
            x += wm + size * 0.5f;
            if (mode == FOLLOW) {
                String st = "⭐ " + Math.round(shownStars);
                float ws = pw("⭐ 888", size);
                pill(c, x, cy, st, size, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(starPulse * Math.PI), ws);
            } else if (mode == RECORD) {
                String st = recState == REC_READY ? "● 打鼓就开始录" : recState == REC_ON ? "● 录音中" : "🔁 循环播放";
                float ws = pw("● 打鼓就开始录", size);
                pill(c, x, cy, st, size, recState == REC_ON ? Color.rgb(255, 138, 128) : Color.WHITE, 1, ws);
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size);
                pill(c, X(1560) - wb, cy, bs, size, Color.rgb(255, 205, 210), 1, wb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = clamp01(cardT);
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 980, ch = 600, cx = 800, cy = 470;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(242, 38, 30, 90));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            float top = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            if (state == TITLE) {
                title(c, "架子鼓 🥁", top + 105);
                for (int i = 0; i < 3; i++) {
                    float bx = cx + (i - 1) * 290, by = top + 285;
                    boolean sel = i == mode;
                    float k = modeK[i] * (sel ? 1.12f : 0.92f);
                    c.save();
                    c.scale(k, k, X(bx), Y(by));
                    paint.setColor(sel ? Color.rgb(255, 213, 79) : Color.argb(60, 255, 255, 255));
                    rect.set(X(bx - 120), Y(by - 110), X(bx + 120), Y(by + 110));
                    c.drawRoundRect(rect, 34 * s, 34 * s, paint);
                    text.setTextSize(96 * s);
                    text.setColor(Color.BLACK);
                    c.drawText(MODE_ICON[i], X(bx), Y(by + 18), text);
                    text.setTextSize(36 * s);
                    text.setColor(sel ? Color.rgb(49, 27, 146) : Color.WHITE);
                    c.drawText(MODE_NAME[i], X(bx), Y(by + 88), text);
                    c.restore();
                }
                hints(c, top, ch, "◀ ▶ 选　OK 开始");
            } else if (state == PATTERN || state == DONE) {
                title(c, state == DONE ? "真棒！⭐⭐⭐" : "跟着节奏 🎵", top + 105);
                for (int i = 0; i < PATS.length; i++) {
                    float bx = cx + (i - 2.5f) * 150, by = top + 250;
                    boolean sel = i == pat;
                    float k = patK[i] * (sel ? 1.15f : 0.9f);
                    c.save();
                    c.scale(k, k, X(bx), Y(by));
                    paint.setColor(sel ? Color.rgb(255, 213, 79) : Color.argb(60, 255, 255, 255));
                    c.drawCircle(X(bx), Y(by), 58 * s, paint);
                    text.setTextSize(48 * s);
                    text.setColor(sel ? Color.rgb(49, 27, 146) : Color.WHITE);
                    c.drawText(String.valueOf(i + 1), X(bx), Y(by + 17), text);
                    if ((doneMask & (1 << i)) != 0) {
                        text.setTextSize(34 * s);
                        text.setColor(Color.rgb(255, 241, 118));
                        c.drawText("⭐", X(bx + 44), Y(by - 34), text);
                    }
                    c.restore();
                }
                // 选中节奏的小预览：一排彩色圆点
                int[] p = PATS[pat];
                text.setTextSize(36 * s);
                text.setColor(Color.WHITE);
                c.drawText(PAT_NAME[pat], X(cx), Y(top + 360), text);
                float px0 = cx - 15 * 28 / 2f;
                for (int q = 0; q < 16; q++) {
                    paint.setColor(Color.argb(50, 255, 255, 255));
                    c.drawCircle(X(px0 + q * 28), Y(top + 405), 5 * s, paint);
                }
                for (int i = 0; i < p.length; i += 2) {
                    paint.setColor(PCOL[p[i + 1]]);
                    c.drawCircle(X(px0 + p[i] * 28), Y(top + 405), 12 * s, paint);
                }
                hints(c, top, ch, state == DONE ? "OK 再来一次　◀ ▶ 换一个" : "◀ ▶ 选　OK 开始");
            } else {   // PAUSE
                title(c, "休息一下 ☕", top + 110);
                text.setTextSize(40 * s);
                text.setColor(Color.WHITE);
                c.drawText("OK 继续", X(cx), Y(top + 230), text);
                text.setTextSize(34 * s);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText(mode == RECORD ? "◀ 重新录　　▶ 换玩法" : "◀ 重来　　▶ 换玩法", X(cx), Y(top + 310), text);
                c.drawText("再按 返回 退出", X(cx), Y(top + 370), text);
                hints(c, top, ch, null);
            }
            c.restore();
        }

        private void title(Canvas c, String t, float y) {
            text.setTextSize(78 * s);
            text.setColor(Color.rgb(255, 213, 79));
            c.drawText(t, X(800), Y(y), text);
        }

        private void hints(Canvas c, float top, float ch, String main) {
            text.setTextSize(30 * s);
            text.setColor(Color.argb(210, 255, 255, 255));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), X(800), Y(top + ch - 120), text);
            if (main != null) {
                text.setTextSize(42 * s);
                text.setColor(Color.WHITE);
                c.drawText(main, X(800), Y(top + ch - 50), text);
            }
        }
    }
}
