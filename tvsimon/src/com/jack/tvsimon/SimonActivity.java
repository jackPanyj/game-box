package com.jack.tvsimon;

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
 * 跟我学：四只小动物围成一圈（▲ 小鸡、▶ 青蛙、▼ 小猪、◀ 小鲸鱼），每只唱自己的音。
 * 跟我学模式：猫头鹰老师先放一串，小朋友按方向键照着按一遍；按对了这串就再长一点。
 * 按错了不扣分不吓人，只是轻轻“咦～”一下再放一遍（一共 3 次机会）；按 OK 可以随时再听一遍。
 * 自由弹模式：想按哪个就按哪个，OK 听小动物合唱。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：放得更慢、两轮才长一个音、机会不限、按慢了会有小提示，最高分单独记。
 */
public class SimonActivity extends Activity {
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
        private static final float W = 1600, H = 900, CX = 800, CY = 500, PAD_R = 112;
        private static final float[] PX = {800, 1180, 800, 420}, PY = {262, 500, 738, 500};
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int READY = 0, SHOW = 1, INPUT = 2, GOOD = 3, OOPS = 4, FREE = 5;
        private static final int MAX_SEQ = 99;
        private static final int[] PAD_COL = {Color.rgb(255, 213, 79), Color.rgb(102, 187, 106), Color.rgb(244, 143, 177), Color.rgb(79, 195, 247)};
        private static final String[] ARROWS = {"▲", "▶", "▼", "◀"};
        // 自由弹里按 OK 放的原创小曲：{小动物, 拍数}
        private static final int[] SONG = {2, 1, 1, 1, 0, 1, 1, 2, 3, 1, 2, 1, 1, 2,
                0, 1, 1, 1, 3, 1, 1, 1, 2, 2,
                3, 1, 2, 1, 1, 1, 0, 1, 1, 1, 2, 1, 3, 2,
                1, 1, 0, 1, 1, 1, 2, 1, 2, 3};

        static final class Bit { float x, y, vx, vy, life, max, size, grav, rot; int color; String ch; }

        private final int[] seq = new int[MAX_SEQ];
        private final float[] litT = {9, 9, 9, 9}, litDur = {0.3f, 0.3f, 0.3f, 0.3f}, wob = new float[4], wobV = new float[4];
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private final Ui ui = new Ui();
        private final Critter[] pets = new Critter[4];
        private final Critter owl = makeOwl(), mascot = makeOwl();
        private int wrongPad = -1;
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, freeMode;

        // 宝宝模式：放得慢、两轮才长一个、机会不限、会给提示，最高分单独记
        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, phase = READY, len, inputIdx, shownIdx, chances, best, done, goodRounds, songIdx = -1, lastWrong = -1;
        private long lastFrame;
        private float time, cardT, phaseT, idleT, songT, scorePulse, heartPulse, menuPulse, owlLook = -1, owlLookX, owlLookY, owlHappy, owlTilt, bubbleT, musicVol = -1;
        private Shader padShade;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("simon", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            freeMode = prefs.getBoolean("free", false);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            pets[0] = Critter.chick();
            pets[1] = Critter.frog();
            Critter pig = new Critter();   // 小猪：粉色、三角耳朵、大鼻子
            pig.body = 0xFFF48FB1; pig.belly = 0xFFFCE4EC; pig.inner = 0xFFF06292;
            pig.ears = Critter.EAR_CAT; pig.tail = Critter.TAIL_CAT; pig.snout = true; pig.rebuild();
            pets[2] = pig;
            Critter whale = new Critter();   // 小鲸鱼：圆滚滚、白肚皮、没有脚
            whale.body = 0xFF4FC3F7; whale.belly = 0xFFE1F5FE; whale.shape = Critter.SHAPE_BLOB;
            whale.ears = Critter.EAR_NONE; whale.tail = Critter.TAIL_NONE; whale.legs = 0; whale.rebuild();
            pets[3] = whale;
            for (Critter k : pets) k.lookFront = true;
            owl.lookFront = true; owl.view = Toon.VIEW_FRONT;   // 猫头鹰原地蹦跳，不画侧面（看向按钮时只转眼睛）
            mascot.lookFront = true;
            padShade = new LinearGradient(0, -PAD_R, 0, PAD_R,
                    new int[]{Color.argb(90, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 40, 20, 40), Color.argb(60, 40, 20, 40)},
                    new float[]{0, 0.4f, 0.6f, 1}, Shader.TileMode.CLAMP);
        }

        /** 猫头鹰老师：棕色圆身子、耳朵羽毛、小尖嘴、两只翅膀。 */
        private static Critter makeOwl() {
            Critter o = new Critter();
            o.body = 0xFF8D6E63; o.belly = 0xFFD7CCC8; o.inner = 0xFFBCAAA4; o.accent = 0xFFFFA726;
            o.shape = Critter.SHAPE_BLOB; o.ears = Critter.EAR_CAT; o.tail = Critter.TAIL_NONE;
            o.beak = true; o.wings = true;
            o.rebuild();
            return o;
        }

        // ------------------------------------------------------------ 流程

        private float stepTime() {
            if (baby) return Math.max(0.8f, 1.05f - len * 0.012f);
            return Math.max(0.42f, 0.78f - len * 0.03f);
        }

        private void newGame() {
            state = PLAY; cardT = 0; newRecord = false;
            bits.clear(); ui.fx.clear();
            songIdx = -1; lastWrong = -1; wrongPad = -1;
            if (freeMode) {
                phase = FREE; phaseT = 0;
            } else {
                len = 1; done = 0; goodRounds = 0; chances = 3;
                for (int i = 0; i < MAX_SEQ; i++) seq[i] = random.nextInt(4);
                for (int i = 1; i < MAX_SEQ; i++) if (seq[i] == seq[i - 1] && random.nextFloat() < 0.6f) seq[i] = (seq[i] + 1 + random.nextInt(3)) % 4;   // 少一点连着同一只
                toPhase(READY);
            }
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void toPhase(int p) {
            phase = p; phaseT = 0; bubbleT = 0;
            if (p == SHOW) shownIdx = -1;
            if (p == INPUT) { inputIdx = 0; idleT = 0; }
            if (p == READY) sound(Sfx.LISTEN);
        }

        private void gameOver() {
            state = OVER; cardT = -0.3f;
            sound(Sfx.END);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; songIdx = -1; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        /** 让一只小动物亮起来唱一下：发光缓入缓出 + 弹一下。 */
        private void light(int p, float dur) {
            litT[p] = 0; litDur[p] = dur;
            pets[p].jump(0.9f);
            sound(Sfx.PAD + p);
            notes(p, freeMode ? 3 : 2);
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; songIdx = -1;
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

        private static int padOf(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_2: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_6: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_8: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_4: return 3;
                default: return -1;
            }
        }

        boolean keyDown(int k, int repeat) {
            int p = padOf(k);
            boolean ok = isOk(k);
            if (p < 0 && !ok) return false;
            if (repeat > 0) return true;   // 遥控器按住会连发，这里只认第一下
            if (state == PLAY) {
                if (phase == FREE) {
                    if (ok) { songIdx = 0; songT = 0; owlHappy = 1; }   // 小动物合唱
                    else { songIdx = -1; light(p, 0.32f); owlLookAt(p); }
                    return true;
                }
                if (ok) {   // 随时再听一遍，不扣机会
                    if (phase == INPUT) { toPhase(READY); ui.fx.text(CX, 120, "再听一遍～", 0xFF5C6BC0, 46); }
                    return true;
                }
                if (phase != INPUT) return true;   // 老师放的时候先听
                press(p);
                return true;
            }
            if (ok) {
                if (state == TITLE || (state == OVER && cardT > 0.3f)) newGame();
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                }
                return true;
            }
            switch (p) {
                case 0: musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); break;
                case 2: soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); break;
                default:
                    if (state == TITLE || state == OVER) {
                        freeMode = !freeMode; prefs.edit().putBoolean("free", freeMode).apply();
                        menuPulse = 1; sound(Sfx.MOVE);
                    } else if (state == PAUSE && p == 3) newGame();
            }
            return true;
        }

        private void press(int p) {
            idleT = 0;
            owlLookAt(p);
            if (p == seq[inputIdx]) {
                light(p, 0.28f);
                inputIdx++;
                if (inputIdx >= len) {
                    done = Math.max(done, len);
                    if (done > best) { best = done; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
                    scorePulse = 1;
                    goodRounds++;
                    toPhase(GOOD);
                    owlHappy = 1;
                    String[] cheer = {"真棒！", "好厉害！", "全对啦！", "记得真牢！"};
                    ui.fx.text(CX, 150, cheer[random.nextInt(cheer.length)], 0xFFFF9800, 64);
                    for (int i = 0; i < 4; i++) ui.fx.burst(CX, CY - 40, PAD_COL[i], 5);
                    for (Critter k : pets) k.land(0.8f);
                    sound(Sfx.YAY);
                }
            } else {   // 按错了：轻轻提醒一下，再放一遍
                wobV[p] += 30;
                pets[p].poke();
                wrongPad = p;
                lastWrong = seq[inputIdx];
                if (!baby) { chances--; heartPulse = 1; }
                toPhase(OOPS);
                owlTilt = 1;
                ui.fx.text(CX, 150, chances > 0 || baby ? "没关系，再听一遍～" : "已经很棒啦！", 0xFFEC407A, 52);
                sound(Sfx.OOPS);
            }
        }

        private void owlLookAt(int p) { owlLook = 1; owlLookX = (PX[p] - CX) / 380f; owlLookY = (PY[p] - CY) / 240f; }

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
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += b.grav * dt;
                if (b.ch != null) b.x += (float) Math.sin(b.life * 6 + b.rot) * 40 * dt;   // 音符左右摇着往上飘
                if (b.life <= 0) bitPool.add(bits.remove(i));
            }
            for (int i = 0; i < 4; i++) {
                litT[i] += dt;
                float wa = -300 * wob[i] - 9 * wobV[i];   // 按错时轻轻摇头
                wobV[i] += wa * dt; wob[i] += wobV[i] * dt;
            }
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 2.5f);
            menuPulse = Math.max(0, menuPulse - dt * 3);
            owlLook = Math.max(0, owlLook - dt * 1.2f);
            owlHappy = Math.max(0, owlHappy - dt * 0.8f);
            owlTilt = Math.max(0, owlTilt - dt * 0.8f);
            cardT = Math.min(1, cardT + dt / 0.4f);
            bubbleT += dt;
            updatePets(dt);
            // 背景音乐：小动物唱歌时压低
            float vol = state == PLAY ? (freeMode ? 0.18f : 0.22f) : 0.6f;
            if (vol != musicVol && music != null) { musicVol = vol; music.setVolume(vol); }

            if (state == TITLE) {   // 开始画面：小动物轮流哼一下（不出声）
                int k = (int) (time / 0.7f) % 4;
                if (litT[k] > 0.7f && ((int) ((time - dt) / 0.7f)) != ((int) (time / 0.7f))) { litT[k] = 0; litDur[k] = 0.35f; pets[k].jump(0.6f); }
                return;
            }
            if (state != PLAY) return;
            phaseT += dt;
            switch (phase) {
                case FREE:
                    if (songIdx >= 0) {
                        songT -= dt;
                        if (songT <= 0) {
                            if (songIdx >= SONG.length) { songIdx = -1; break; }
                            int p = SONG[songIdx], beats = SONG[songIdx + 1];
                            light(p, 0.22f * beats);
                            owlLookAt(p);
                            songT = 0.3f * beats;
                            songIdx += 2;
                        }
                    }
                    break;
                case READY:
                    if (phaseT > (baby ? 1.1f : 0.9f)) toPhase(SHOW);
                    break;
                case SHOW: {
                    float step = stepTime();
                    int idx = (int) (phaseT / step);
                    if (idx >= len) { toPhase(INPUT); break; }
                    if (idx != shownIdx) {
                        shownIdx = idx;
                        light(seq[idx], step * 0.6f);
                        owlLookAt(seq[idx]);
                    }
                    break;
                }
                case INPUT:
                    idleT += dt;
                    break;
                case GOOD:
                    if (random.nextFloat() < dt * 10) confetti();
                    if (phaseT > 1.5f) {
                        // 宝宝模式两轮才长一个音
                        if (!baby || goodRounds % 2 == 0) {
                            if (len < MAX_SEQ) len++;
                            ui.fx.text(CX, 150, "多一个音！", 0xFF43A047, 50);
                        }
                        toPhase(READY);
                    }
                    break;
                case OOPS:
                    if (!baby && chances <= 0) { if (phaseT > 1.4f) gameOver(); }
                    else if (phaseT > 1.7f) { lastWrong = -1; wrongPad = -1; toPhase(READY); }
                    break;
            }
        }

        // ------------------------------------------------------------ 粒子

        private Bit bit() { Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1); b.ch = null; return b; }

        private static final String[] NOTE_CH = {"♪", "♫"};

        private void notes(int p, int n) {
            for (int i = 0; i < n && bits.size() < 200; i++) {
                Bit b = bit();
                float a = (float) Math.atan2(PY[p] - CY, PX[p] - CX);
                b.x = PX[p] + (float) Math.cos(a) * PAD_R * 0.6f + (random.nextFloat() - 0.5f) * 80;
                b.y = PY[p] - PAD_R * 0.5f;
                b.vx = (random.nextFloat() - 0.5f) * 60; b.vy = -140 - random.nextFloat() * 90;
                b.max = b.life = 1.1f + random.nextFloat() * 0.4f; b.color = PAD_COL[p]; b.size = 40 + random.nextFloat() * 16;
                b.grav = 0; b.rot = random.nextFloat() * 6; b.ch = NOTE_CH[random.nextInt(2)];
                bits.add(b);
            }
        }

        private void confetti() {
            ui.fx.burst(random.nextFloat() * W, 90, 0, 1, Ui.Fx.CONFETTI);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

        /** 发光强度：快速缓入，保持，再缓出。 */
        private float glow(int p) {
            float t = litT[p], d = litDur[p];
            if (t < 0.08f) return easeOutCubic(t / 0.08f);
            if (t < d) return 1;
            return 1 - easeInCubic(clamp01((t - d) / 0.25f));
        }

        // ------------------------------------------------------------ 角色
        private final Critter chickMascot = Critter.chick();

        private void updatePets(float dt) {
            boolean cheer = (state == PLAY && phase == GOOD) || state == OVER;
            for (int i = 0; i < 4; i++) {
                Critter k = pets[i];
                float g = glow(i);
                k.shadow = false;
                if (cheer) { k.pose = Toon.HAPPY; k.mood = Toon.MOOD_AUTO; }
                else if (state == PLAY && phase == OOPS && wrongPad == i) { k.pose = Toon.THINK; k.mood = Toon.MOOD_AUTO; }
                else { k.pose = Toon.IDLE; k.mood = g > 0.3f ? Toon.EXCITED : Toon.MOOD_AUTO; }
                k.update(dt);
            }
            // 猫头鹰老师：高兴蹦跳、按错歪头想一想、轮到小朋友时扑扇翅膀
            if (owlHappy > 0.2f || cheer) owl.pose = Toon.HAPPY;
            else if (owlTilt > 0.2f) owl.pose = Toon.THINK;
            else if (state == PLAY && phase == INPUT) owl.pose = Toon.JUMP;
            else owl.pose = Toon.IDLE;
            if (owlLook > 0 && Math.abs(owlLookX) > 0.1f) { owl.lookFront = false; owl.face = owlLookX > 0 ? 1 : -1; }
            else owl.lookFront = true;
            owl.update(dt);
            // 卡片上的吉祥物
            int mp = state == OVER ? Toon.HAPPY : state == PAUSE ? Toon.SLEEP : Toon.IDLE;
            mascot.pose = mp; chickMascot.pose = mp;
            chickMascot.lookFront = true;
            mascot.update(dt); chickMascot.update(dt);
        }

        // ------------------------------------------------------------ 绘制

        private float s = 1, ox, oy;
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
            ui.sky(c, Color.rgb(255, 248, 225), Color.rgb(225, 245, 254));
            // 背景上的大圆点花纹，慢慢转
            for (int i = 0; i < 14; i++) {
                double a = i * Math.PI * 2 / 14 + time * 0.05;
                float r = 560 + (i % 2) * 90;
                paint.setColor(Color.argb(28, Color.red(PAD_COL[i % 4]), Color.green(PAD_COL[i % 4]), Color.blue(PAD_COL[i % 4])));
                c.drawCircle(X(CX + (float) Math.cos(a) * r), Y(CY + (float) Math.sin(a) * r * 0.62f), (60 + (i % 3) * 20) * s, paint);
            }
            // 中间的连线圈
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(10 * s);
            paint.setColor(Color.argb(40, 120, 144, 156));
            c.drawCircle(X(CX), Y(CY), 300 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 4; i++) drawPad(c, i);
            drawOwl(c);
            for (Bit b : bits) {   // 小音符
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.6f));
                text.setTextSize(b.size * s);
                text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.drawText(b.ch, X(b.x), Y(b.y), text);
            }
            if (state == PLAY || state == PAUSE) { drawBubble(c); if (!freeMode) drawDots(c); }
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        private void drawPad(Canvas c, int p) {
            float g = glow(p);
            boolean hint = state == PLAY && phase == INPUT && inputIdx < len && seq[inputIdx] == p && idleT > (baby ? 3 : 7);
            boolean wrongHint = state == PLAY && phase == OOPS && lastWrong == p;   // 按错时，提一下本来该按哪只
            float hg = hint ? 0.35f + 0.25f * (float) Math.sin(time * 5) : wrongHint ? 0.3f * (1 - clamp01(phaseT / 1.5f)) : 0;
            float glowAll = Math.max(g, hg);
            float jump = litT[p] < 0.4f ? (float) Math.sin(Math.PI * easeOutCubic(litT[p] / 0.4f)) * 26 : 0;   // 唱歌时跳一下
            float x = PX[p], y = PY[p];
            // 发光的光晕
            if (glowAll > 0.01f) {
                paint.setColor(Color.argb((int) (110 * glowAll), Color.red(PAD_COL[p]), Color.green(PAD_COL[p]), Color.blue(PAD_COL[p])));
                c.drawCircle(X(x), Y(y), (PAD_R + 14 + 34 * glowAll) * s, paint);
                paint.setColor(Color.argb((int) (90 * glowAll), 255, 255, 255));
                c.drawCircle(X(x), Y(y), (PAD_R + 8 + 14 * glowAll) * s, paint);
            }
            // 影子
            paint.setColor(Color.argb(40, 0, 0, 0));
            rect.set(X(x - PAD_R * 0.8f), Y(y + PAD_R * 0.86f), X(x + PAD_R * 0.8f), Y(y + PAD_R * 1.04f));
            c.drawOval(rect, paint);
            // 圆台：深色描边 + 上亮下暗 + 小高光；唱歌时亮成本色
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s, s);
            int base = blend(Color.WHITE, PAD_COL[p], 0.45f + 0.55f * g);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(0, 0, PAD_R + 4.5f, paint);
            paint.setColor(darker(base));
            c.drawCircle(0, 0, PAD_R, paint);
            paint.setColor(base);
            c.drawCircle(0, -7, PAD_R - 6, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(padShade);
            c.drawCircle(0, 0, PAD_R, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(120, 255, 255, 255));
            rect.set(-PAD_R * 0.62f, -PAD_R * 0.84f, -PAD_R * 0.08f, -PAD_R * 0.52f);
            c.drawOval(rect, paint);
            c.restore();
            // 小动物站在圆台上，唱歌时蹦一下，按错时摇一摇
            float foot = y + PAD_R * 0.55f;
            c.save();
            c.rotate(wob[p] * 0.6f, X(x), Y(foot));
            pets[p].draw(c, X(x), Y(foot - jump), 190 * s);
            c.restore();
            if (p == 3) spray(c, x, foot - jump - 148, g);
            // 方向小箭头，告诉小朋友按哪个键
            float ax = PX[p], ay = PY[p];
            if (p == 0) ay -= PAD_R + 30; else if (p == 2) ay += PAD_R + 52; else ax += (p == 1 ? 1 : -1) * (PAD_R + 40);
            int dk = darker(PAD_COL[p]);
            ui.label(c, ARROWS[p], ax, ay + 14, 40, Color.argb(170 + (int) (85 * glowAll), Color.red(dk), Color.green(dk), Color.blue(dk)), Color.WHITE, Paint.Align.CENTER);
        }

        /** 小鲸鱼头顶的小水花，唱歌时喷高一点。 */
        private void spray(Canvas c, float x, float y, float sing) {
            float sp = 1 + sing * 0.5f;
            for (int i = -1; i <= 1; i++) {
                float dx = i * 18 * sp, dy = (i == 0 ? -10 : -22) * sp, r = i == 0 ? 9 : 7.5f;
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(x + dx), Y(y + dy), (r + 3.5f) * s, paint);
                paint.setColor(0xFFB3E5FC);
                c.drawCircle(X(x + dx), Y(y + dy), r * s, paint);
                paint.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(X(x + dx - r * 0.3f), Y(y + dy - r * 0.3f), r * 0.35f * s, paint);
            }
        }

        /** 中间的猫头鹰老师：放的时候看着正在唱的小动物，手里拿着指挥棒。 */
        private void drawOwl(Canvas c) {
            float foot = CY + 92;
            c.save();
            c.rotate(-10 * (float) Math.sin(Math.PI * owlTilt) * easeInOutCubic(owlTilt), X(CX), Y(foot));
            owl.draw(c, X(CX), Y(foot), 250 * s);
            float baton = state == PLAY && (phase == SHOW || songIdx >= 0) ? (float) Math.sin(time * 9) * 20 : 0;
            c.translate(X(CX), Y(CY));
            c.scale(s, s);
            c.rotate(30 + baton, 74, 40);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(13);
            paint.setColor(Toon.OUTLINE);
            c.drawLine(74, 40, 122, 0, paint);
            paint.setStrokeWidth(5);
            paint.setColor(Color.WHITE);
            c.drawLine(74, 40, 122, 0, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(122, 0, 11.5f, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(122, 0, 7.5f, paint);
            c.restore();
        }

        /** 左上角的提示泡泡：听一听 / 轮到你 / 真棒 / 再听一遍。 */
        private void drawBubble(Canvas c) {
            String icon, msg;
            int col;
            if (freeMode) { icon = "🎹"; msg = songIdx >= 0 ? "一起唱！" : "随便按～"; col = Color.rgb(186, 104, 200); }
            else switch (phase) {
                case READY: case SHOW: icon = "👂"; msg = "听一听"; col = Color.rgb(66, 165, 245); break;
                case INPUT: icon = "👉"; msg = "轮到你啦"; col = Color.rgb(102, 187, 106); break;
                case GOOD: icon = "🎉"; msg = "真棒！"; col = Color.rgb(255, 167, 38); break;
                default: icon = "🤗"; msg = "再听一遍"; col = Color.rgb(240, 98, 146); break;
            }
            float k = easeOutBack(clamp01(bubbleT / 0.35f));
            float bx = 250, by = 230;
            c.save();
            c.scale(k, k, X(bx), Y(by));
            path.reset(); path.moveTo(X(bx + 104), Y(by + 50)); path.lineTo(X(bx + 170), Y(by + 120)); path.lineTo(X(bx + 54), Y(by + 56)); path.close();
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(7 * s);
            paint.setColor(Toon.OUTLINE);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            c.drawPath(path, paint);
            ui.panel(c, bx - 170, by - 70, bx + 170, by + 70, 50, Color.WHITE);
            text.setTextSize(64 * s);
            text.setColor(Color.BLACK);
            c.drawText(icon, X(bx - 100), Y(by + 22), text);
            ui.label(c, msg, bx - 50, by + 18, 52, col, 0, Paint.Align.LEFT);
            c.restore();
            if (!freeMode && phase == INPUT) {   // OK 再听一遍 的小提示
                ui.label(c, "按 OK 再听一遍", bx, by + 120, 28, Color.argb(200, 69, 90, 100), Color.WHITE, Paint.Align.CENTER);
            }
        }

        /** 右上角的进度小圆点：这一串有几个音，按到第几个了。 */
        private void drawDots(Canvas c) {
            int n = len;
            float cx = 1330, cy = 230, maxW = 420;
            int perRow = Math.min(n, 8);
            int rows = (n + 7) / 8;
            float r = Math.min(20, maxW / (perRow * 2.6f));
            float step = r * 2.6f;
            ui.panel(c, cx - maxW / 2 - 20, cy - 70, cx + maxW / 2 + 20, cy + 70, 40, Color.WHITE);
            for (int i = 0; i < n; i++) {
                int row = i / 8, colIdx = i % 8;
                int inRow = Math.min(8, n - row * 8);
                float x = cx + (colIdx - (inRow - 1) / 2f) * step;
                float y = cy + (row - (rows - 1) / 2f) * step * 0.95f;
                boolean filled;
                if (phase == SHOW) filled = i <= shownIdx;
                else if (phase == INPUT || phase == OOPS) filled = i < inputIdx;
                else filled = phase == GOOD;
                float k = 1;
                if (filled && phase == INPUT && i == inputIdx - 1) k = 1 + 0.3f * (1 - easeOutCubic(clamp01(litT[seq[i]] / 0.3f)));
                if (filled) {
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(x), Y(y), (r * k + 3.5f) * s, paint);
                    paint.setColor(PAD_COL[seq[i]]);
                    c.drawCircle(X(x), Y(y), r * k * s, paint);
                    paint.setColor(Color.argb(130, 255, 255, 255));
                    c.drawCircle(X(x - r * 0.3f), Y(y - r * 0.3f), r * 0.32f * s, paint);
                } else {
                    paint.setColor(Color.argb(60, 96, 125, 139));
                    c.drawCircle(X(x), Y(y), r * s, paint);
                }
            }
        }

        private static int darker(int col) {
            return Color.rgb((int) (Color.red(col) * 0.72f), (int) (Color.green(col) * 0.72f), (int) (Color.blue(col) * 0.72f));
        }

        private static int blend(int a, int b, float t) {
            t = clamp01(t);
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        // ------------------------------------------------------------ HUD 和卡片

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            if (freeMode) {
                ui.pill(c, 30, 26, 280, "🎹", "自由弹", 0xFFBA68C8, 0);
                ui.pill(c, W - 30 - 420, 26, 420, null, "OK 听小动物合唱", 0xFFFFA726, 0);
            } else {
                ui.pill(c, 30, 26, 280, "🎵", len + " 个音", 0xFF42A5F5, scorePulse);
                ui.pill(c, 330, 26, 280, "🏆", "最高 " + Math.max(best, done), 0xFFFFA726, 0);
                if (!baby) ui.pill(c, W - 30 - 260, 26, 260, "❤", "机会 " + chances, 0xFFFF5C8A, heartPulse);
            }
            if (baby) ui.pill(c, W - 30 - 290, freeMode ? 104 : 26, 290, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c) {
            String title, sub, l1, hint;
            int accent, tc;
            if (state == TITLE) {
                title = "🎵 跟我学 🎵"; accent = 0xFF7E57C2; tc = 0xFF7E57C2;
                sub = freeMode ? "◀  自由弹  ▶" : "◀  跟我学  ▶";
                l1 = freeMode ? "想按哪只就按哪只，OK 听小动物合唱" : "听猫头鹰老师放一串，再用 ▲ ▶ ▼ ◀ 照着按";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; accent = 0xFF42A5F5; tc = 0xFF1E88E5;
                sub = freeMode ? "自由弹" : "现在 " + len + " 个音";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "真棒！"; accent = 0xFFFF9800; tc = 0xFFFF7043;
                sub = "记住了 " + done + " 个音" + (newRecord ? " · 新纪录！" : "");
                l1 = "◀ ▶ 换成" + (freeMode ? "跟我学" : "自由弹");
                hint = "按 OK 再来一次吧！";
            }
            ui.beginCard(c, Math.max(0, cardT) * 0.4f, 1000, 600, accent);
            // 两边的吉祥物：猫头鹰老师和小鸡
            mascot.draw(c, X(400), Y(372), 170 * s);
            chickMascot.draw(c, X(1200), Y(372), 150 * s);
            ui.title(c, title, 800, 280, 80, tc);
            float mk = 1 + 0.12f * (float) Math.sin(menuPulse * Math.PI);   // 切换模式时那一行弹一下
            c.save();
            c.scale(mk, mk, X(800), Y(346));
            ui.center(c, sub, 800, 364, 48, 0xFFFF9800);
            c.restore();
            ui.center(c, l1, 800, 444, 32, 0xFF6D5A63);
            ui.button(c, 800, 540, 470, 88, hint, 0xFF4CAF50, 1);
            ui.hints(c, 660, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            ui.endCard(c);
        }
    }
}
