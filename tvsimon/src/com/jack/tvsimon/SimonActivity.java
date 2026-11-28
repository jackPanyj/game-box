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
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final int[] seq = new int[MAX_SEQ];
        private final float[] litT = {9, 9, 9, 9}, litDur = {0.3f, 0.3f, 0.3f, 0.3f}, sq = new float[4], sqV = new float[4], wob = new float[4], wobV = new float[4];
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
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

        private int state = TITLE, phase = READY, len, inputIdx, shownIdx, chances, best, done, goodRounds, songIdx = -1, lastPad = -1, lastWrong = -1;
        private long lastFrame;
        private float time, cardT, phaseT, idleT, songT, scorePulse, heartPulse, menuPulse, owlLook = -1, owlLookX, owlLookY, owlHappy, owlTilt, bubbleT, musicVol = -1;
        private Shader bg;
        private int shaderH = -1;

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
        }

        // ------------------------------------------------------------ 流程

        private float stepTime() {
            if (baby) return Math.max(0.8f, 1.05f - len * 0.012f);
            return Math.max(0.42f, 0.78f - len * 0.03f);
        }

        private void newGame() {
            state = PLAY; cardT = 0; newRecord = false;
            bits.clear(); pops.clear();
            songIdx = -1; lastWrong = -1;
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
            sqV[p] -= 4.5f;
            lastPad = p;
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
                    if (phase == INPUT) { toPhase(READY); pop(CX, 120, "再听一遍～", Color.WHITE, 46); }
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
                    pop(CX, 150, cheer[random.nextInt(cheer.length)], Color.rgb(255, 213, 79), 64);
                    stars(CX, CY - 40, 18);
                    sound(Sfx.YAY);
                }
            } else {   // 按错了：轻轻提醒一下，再放一遍
                wobV[p] += 30;
                lastWrong = seq[inputIdx];
                if (!baby) { chances--; heartPulse = 1; }
                toPhase(OOPS);
                owlTilt = 1;
                pop(CX, 150, chances > 0 || baby ? "没关系，再听一遍～" : "已经很棒啦！", Color.WHITE, 52);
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
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += b.grav * dt;
                if (b.ch != null) b.x += (float) Math.sin(b.life * 6 + b.rot) * 40 * dt;   // 音符左右摇着往上飘
                if (b.life <= 0) bitPool.add(bits.remove(i));
            }
            for (int i = 0; i < 4; i++) {
                litT[i] += dt;
                float acc = -260 * sq[i] - 14 * sqV[i];   // 弹一下：弹簧回弹
                sqV[i] += acc * dt; sq[i] += sqV[i] * dt;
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
            // 背景音乐：小动物唱歌时压低
            float vol = state == PLAY ? (freeMode ? 0.18f : 0.22f) : 0.6f;
            if (vol != musicVol && music != null) { musicVol = vol; music.setVolume(vol); }

            if (state == TITLE) {   // 开始画面：小动物轮流哼一下（不出声）
                int k = (int) (time / 0.7f) % 4;
                if (litT[k] > 0.7f && ((int) ((time - dt) / 0.7f)) != ((int) (time / 0.7f))) { litT[k] = 0; litDur[k] = 0.35f; sqV[k] -= 3; }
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
                            pop(CX, 150, "多一个音！", Color.rgb(178, 255, 89), 50);
                        }
                        toPhase(READY);
                    }
                    break;
                case OOPS:
                    if (!baby && chances <= 0) { if (phaseT > 1.4f) gameOver(); }
                    else if (phaseT > 1.7f) { lastWrong = -1; toPhase(READY); }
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

        private void stars(float x, float y, int n) {
            for (int i = 0; i < n && bits.size() < 200; i++) {
                Bit b = bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 220 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 120;
                b.max = b.life = 0.7f + random.nextFloat() * 0.4f; b.color = PAD_COL[i % 4]; b.size = 34; b.grav = 700;
                b.ch = "★";
                bits.add(b);
            }
        }

        private void confetti() {
            Bit b = bit();
            b.x = random.nextFloat() * W; b.y = 90;
            b.vx = (random.nextFloat() - 0.5f) * 100; b.vy = 120 + random.nextFloat() * 100;
            b.max = b.life = 2.4f; b.color = PAD_COL[random.nextInt(4)]; b.size = 9; b.grav = 60;
            bits.add(b);
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.3f; pops.add(p);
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

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(255, 248, 225), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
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
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.6f));
                if (b.ch != null) {
                    text.setTextSize(b.size * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText(b.ch, X(b.x), Y(b.y), text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), b.size * s, paint);
                }
            }
            if (state == PLAY || state == PAUSE) { drawBubble(c); if (!freeMode) drawDots(c); }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 50 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.45f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawPad(Canvas c, int p) {
            float g = glow(p);
            boolean hint = state == PLAY && phase == INPUT && inputIdx < len && seq[inputIdx] == p && idleT > (baby ? 3 : 7);
            boolean wrongHint = state == PLAY && phase == OOPS && lastWrong == p;   // 按错时，提一下本来该按哪只
            float hg = hint ? 0.35f + 0.25f * (float) Math.sin(time * 5) : wrongHint ? 0.3f * (1 - clamp01(phaseT / 1.5f)) : 0;
            float glowAll = Math.max(g, hg);
            float jump = litT[p] < 0.4f ? (float) Math.sin(Math.PI * easeOutCubic(litT[p] / 0.4f)) * 26 : 0;   // 唱歌时跳一下
            float x = PX[p], y = PY[p] - jump;
            float sx = 1 - sq[p] * 0.08f, sy = 1 + sq[p] * 0.08f;
            // 发光的光晕
            if (glowAll > 0.01f) {
                paint.setColor(Color.argb((int) (110 * glowAll), Color.red(PAD_COL[p]), Color.green(PAD_COL[p]), Color.blue(PAD_COL[p])));
                c.drawCircle(X(x), Y(y), (PAD_R + 14 + 34 * glowAll) * s, paint);
                paint.setColor(Color.argb((int) (90 * glowAll), 255, 255, 255));
                c.drawCircle(X(x), Y(y), (PAD_R + 8 + 14 * glowAll) * s, paint);
            }
            // 影子
            paint.setColor(Color.argb(40, 0, 0, 0));
            rect.set(X(x - PAD_R * 0.8f), Y(PY[p] + PAD_R * 0.86f), X(x + PAD_R * 0.8f), Y(PY[p] + PAD_R * 1.04f));
            c.drawOval(rect, paint);
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(wob[p] * 0.6f);
            c.scale(sx * s, sy * s);
            int col = blend(PAD_COL[p], Color.WHITE, 0.3f * g);
            paint.setColor(darker(PAD_COL[p]));
            c.drawCircle(0, 6, PAD_R, paint);
            paint.setColor(col);
            c.drawCircle(0, 0, PAD_R, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(-PAD_R * 0.62f, -PAD_R * 0.85f, PAD_R * 0.1f, -PAD_R * 0.45f);
            c.drawOval(rect, paint);
            drawAnimal(c, p, g);
            c.restore();
            // 方向小箭头，告诉小朋友按哪个键
            float ax = CX + (PX[p] - CX) * 1.0f, ay = PY[p];
            if (p == 0) ay -= PAD_R + 30; else if (p == 2) ay += PAD_R + 52; else ax += (p == 1 ? 1 : -1) * (PAD_R + 40);
            text.setTextSize(40 * s);
            text.setColor(Color.argb(150 + (int) (100 * glowAll), Color.red(darker(PAD_COL[p])), Color.green(darker(PAD_COL[p])), Color.blue(darker(PAD_COL[p]))));
            c.drawText(ARROWS[p], X(ax), Y(ay + 14), text);
        }

        /** 小动物的脸，画在圆盘上（原点在圆心，半径约 112）。sing>0 时张嘴唱歌。 */
        private void drawAnimal(Canvas c, int p, float sing) {
            boolean open = sing > 0.3f;
            int ink = Color.rgb(55, 41, 36);
            switch (p) {
                case 0: {   // 小鸡：头顶三根小呆毛，橙色小尖嘴
                    paint.setColor(Color.rgb(255, 179, 0));
                    for (int i = -1; i <= 1; i++) { rect.set(i * 14 - 7, -PAD_R - 18, i * 14 + 7, -PAD_R + 16); c.drawOval(rect, paint); }
                    eyes(c, 32, -18, 11, ink);
                    paint.setColor(Color.rgb(255, 138, 101));
                    if (open) {
                        path.reset(); path.moveTo(-18, 8); path.lineTo(18, 8); path.lineTo(0, -4); path.close(); c.drawPath(path, paint);
                        path.reset(); path.moveTo(-16, 14); path.lineTo(16, 14); path.lineTo(0, 34); path.close(); c.drawPath(path, paint);
                    } else {
                        path.reset(); path.moveTo(-18, 6); path.lineTo(18, 6); path.lineTo(0, 26); path.close(); c.drawPath(path, paint);
                    }
                    cheeks(c, 54, 12);
                    break;
                }
                case 1: {   // 小青蛙：眼睛长在头顶两个鼓包上，大大的笑嘴
                    paint.setColor(PAD_COL[1]);
                    c.drawCircle(-46, -PAD_R + 18, 30, paint);
                    c.drawCircle(46, -PAD_R + 18, 30, paint);
                    eyes(c, 46, -PAD_R + 18, 15, ink);
                    paint.setColor(ink);
                    if (open) { rect.set(-40, 6, 40, 52); c.drawOval(rect, paint); paint.setColor(Color.rgb(239, 154, 154)); rect.set(-22, 28, 22, 50); c.drawOval(rect, paint); }
                    else { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6); rect.set(-52, -10, 52, 34); c.drawArc(rect, 20, 140, false, paint); paint.setStyle(Paint.Style.FILL); }
                    cheeks(c, 66, 18);
                    break;
                }
                case 2: {   // 小猪：两只三角耳朵，大鼻子两个鼻孔
                    paint.setColor(Color.rgb(240, 98, 146));
                    path.reset(); path.moveTo(-82, -60); path.lineTo(-40, -100); path.lineTo(-30, -52); path.close(); c.drawPath(path, paint);
                    path.reset(); path.moveTo(82, -60); path.lineTo(40, -100); path.lineTo(30, -52); path.close(); c.drawPath(path, paint);
                    eyes(c, 36, -26, 10, ink);
                    paint.setColor(Color.rgb(248, 187, 208));
                    rect.set(-34, -4, 34, 40); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(194, 24, 91));
                    rect.set(-18, 10, -6, 28); c.drawOval(rect, paint);
                    rect.set(6, 10, 18, 28); c.drawOval(rect, paint);
                    paint.setColor(ink);
                    if (open) { rect.set(-14, 50, 14, 76); c.drawOval(rect, paint); }
                    else { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5); rect.set(-16, 44, 16, 64); c.drawArc(rect, 20, 140, false, paint); paint.setStyle(Paint.Style.FILL); }
                    cheeks(c, 58, 22);
                    break;
                }
                default: {   // 小鲸鱼：头顶喷小水花，白白的肚皮
                    paint.setColor(Color.rgb(225, 245, 254));
                    c.save(); c.clipRect(-PAD_R, 20, PAD_R, PAD_R);
                    c.drawCircle(0, 0, PAD_R - 6, paint);
                    c.restore();
                    paint.setColor(Color.rgb(129, 212, 250));
                    float sp = sing > 0 ? 1 + sing * 0.5f : 1;
                    c.drawCircle(0, -PAD_R - 10 * sp, 8, paint);
                    c.drawCircle(-18 * sp, -PAD_R - 22 * sp, 7, paint);
                    c.drawCircle(18 * sp, -PAD_R - 22 * sp, 7, paint);
                    eyes(c, 40, -24, 11, ink);
                    paint.setColor(ink);
                    if (open) { rect.set(-22, 0, 22, 34); c.drawOval(rect, paint); }
                    else { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5); rect.set(-28, -6, 28, 22); c.drawArc(rect, 20, 140, false, paint); paint.setStyle(Paint.Style.FILL); }
                    cheeks(c, 62, 4);
                    break;
                }
            }
        }

        private void eyes(Canvas c, float dx, float y, float r, int ink) {
            for (int sd = -1; sd <= 1; sd += 2) {
                paint.setColor(Color.WHITE);
                c.drawCircle(sd * dx, y, r * 1.35f, paint);
                paint.setColor(ink);
                c.drawCircle(sd * dx, y + 1, r, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(sd * dx + r * 0.35f, y - r * 0.35f, r * 0.33f, paint);
            }
        }

        private void cheeks(Canvas c, float dx, float y) {
            paint.setColor(Color.argb(120, 255, 112, 67));
            c.drawCircle(-dx, y, 12, paint);
            c.drawCircle(dx, y, 12, paint);
        }

        /** 中间的猫头鹰老师：放的时候眼睛看着正在唱的小动物。 */
        private void drawOwl(Canvas c) {
            float bob = (float) Math.sin(time * 2.2f) * 4;
            float hop = owlHappy > 0.5f ? (float) Math.abs(Math.sin(owlHappy * 12)) * -14 : 0;
            c.save();
            c.translate(X(CX), Y(CY + bob + hop));
            c.rotate(-10 * (float) Math.sin(Math.PI * owlTilt) * easeInOutCubic(owlTilt));
            c.scale(s, s);
            int brown = Color.rgb(141, 110, 99), light = Color.rgb(215, 204, 200);
            paint.setColor(brown);
            path.reset(); path.moveTo(-64, -54); path.lineTo(-50, -96); path.lineTo(-24, -66); path.close(); c.drawPath(path, paint);   // 耳朵羽毛
            path.reset(); path.moveTo(64, -54); path.lineTo(50, -96); path.lineTo(24, -66); path.close(); c.drawPath(path, paint);
            rect.set(-78, -80, 78, 92); c.drawOval(rect, paint);
            // 翅膀：轮到小朋友时举起来招手
            boolean yourTurn = state == PLAY && phase == INPUT;
            float wave = yourTurn ? (float) Math.sin(time * 6) * 12 - 24 : 0;
            c.save(); c.rotate(wave, -68, 0);
            rect.set(-96, -10, -52, 70); c.drawOval(rect, paint);
            c.restore();
            c.save(); c.rotate(-wave, 68, 0);
            rect.set(52, -10, 96, 70); c.drawOval(rect, paint);
            c.restore();
            paint.setColor(light);
            rect.set(-46, 4, 46, 84); c.drawOval(rect, paint);
            // 大眼睛
            float lx = owlLook > 0 ? owlLookX * 9 * easeOutCubic(Math.min(1, owlLook * 2)) : 0;
            float ly = owlLook > 0 ? owlLookY * 7 * easeOutCubic(Math.min(1, owlLook * 2)) : 0;
            for (int sd = -1; sd <= 1; sd += 2) {
                paint.setColor(Color.rgb(255, 236, 179));
                c.drawCircle(sd * 32, -28, 30, paint);
                if (owlHappy > 0.2f) {   // 高兴：眯成弯弯
                    paint.setColor(Color.rgb(62, 39, 35)); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6);
                    rect.set(sd * 32 - 16, -38, sd * 32 + 16, -14); c.drawArc(rect, 200, 140, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else {
                    paint.setColor(Color.rgb(62, 39, 35));
                    c.drawCircle(sd * 32 + lx, -28 + ly, 15, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(sd * 32 + lx + 5, -33 + ly, 5, paint);
                }
            }
            paint.setColor(Color.rgb(255, 167, 38));   // 小尖嘴
            path.reset(); path.moveTo(-10, -6); path.lineTo(10, -6); path.lineTo(0, 12); path.close(); c.drawPath(path, paint);
            // 头顶的小指挥棒
            paint.setColor(Color.rgb(255, 255, 255));
            paint.setStrokeWidth(5);
            float baton = state == PLAY && (phase == SHOW || songIdx >= 0) ? (float) Math.sin(time * 9) * 20 : 0;
            c.save(); c.rotate(30 + baton, 70, 40);
            c.drawLine(70, 40, 120, 0, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(120, 0, 7, paint);
            c.restore();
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
            paint.setColor(Color.argb(235, 255, 255, 255));
            rect.set(X(bx - 170), Y(by - 70), X(bx + 170), Y(by + 70));
            c.drawRoundRect(rect, 50 * s, 50 * s, paint);
            path.reset(); path.moveTo(X(bx + 110), Y(by + 60)); path.lineTo(X(bx + 170), Y(by + 120)); path.lineTo(X(bx + 60), Y(by + 66)); path.close();
            c.drawPath(path, paint);
            text.setTextSize(64 * s);
            text.setColor(Color.BLACK);
            c.drawText(icon, X(bx - 100), Y(by + 22), text);
            text.setTextSize(52 * s);
            text.setColor(col);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(msg, X(bx - 50), Y(by + 18), text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
            if (!freeMode && phase == INPUT) {   // OK 再听一遍 的小提示
                text.setTextSize(28 * s);
                text.setColor(Color.argb(170, 69, 90, 100));
                c.drawText("按 OK 再听一遍", X(bx), Y(by + 120), text);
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
            paint.setColor(Color.argb(200, 255, 255, 255));
            rect.set(X(cx - maxW / 2 - 20), Y(cy - 70), X(cx + maxW / 2 + 20), Y(cy + 70));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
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
                paint.setColor(filled ? PAD_COL[seq[i]] : Color.argb(60, 96, 125, 139));
                c.drawCircle(X(x), Y(y), r * k * s, paint);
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

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 38, 50, 56));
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

        private void heart(Canvas c, float cx, float cy, float r, boolean full) {
            paint.setColor(full ? Color.rgb(239, 83, 80) : Color.argb(110, 255, 255, 255));
            c.drawCircle(cx - r * 0.5f, cy - r * 0.2f, r * 0.55f, paint);
            c.drawCircle(cx + r * 0.5f, cy - r * 0.2f, r * 0.55f, paint);
            path.reset();
            path.moveTo(cx - r * 1.02f, cy);
            path.lineTo(cx, cy + r * 1.05f);
            path.lineTo(cx + r * 1.02f, cy);
            path.lineTo(cx, cy - r * 0.2f);
            path.close();
            c.drawPath(path, paint);
        }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.036f, cy = h * 0.055f, left = w * 0.03f, right = w * 0.97f, gap = size * 0.6f;
            if (freeMode) {
                String a = "🎹 自由弹";
                pill(c, left + pw(a, size) / 2, cy, a, size, Color.WHITE, 1, 0);
                String b = "OK 听小动物合唱";
                float wb = pw(b, size);
                pill(c, right - wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            } else {
                String a = "🎵 " + len + " 个音", b = "最高 " + Math.max(best, done);
                float wa = Math.max(pw("🎵 88 个音", size), pw(a, size)), wb = Math.max(pw("最高 88", size), pw(b, size));
                pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
                pill(c, left + wa + gap + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
                if (!baby) {   // 三次机会：固定宽度的胶囊里画心
                    float hr = size * 0.42f, step = size * 1.15f, wh = 3 * step + size * 0.9f, ph = size * 1.7f;
                    float hcx = right - wh / 2, k = 1 + 0.08f * (float) Math.sin(heartPulse * Math.PI);
                    c.save();
                    c.scale(k, k, hcx, cy);
                    paint.setColor(Color.argb(90, 38, 50, 56));
                    rect.set(hcx - wh / 2, cy - ph / 2, hcx + wh / 2, cy + ph / 2);
                    c.drawRoundRect(rect, ph / 2, ph / 2, paint);
                    for (int i = 0; i < 3; i++) heart(c, right - wh + size * 0.45f + step * (i + 0.5f), cy - hr * 0.1f, hr, i < chances);
                    c.restore();
                }
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, right - wbb / 2, freeMode ? cy + size * 2.1f : cy, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.54f, ch = h * 0.58f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 69, 39, 160));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, hint;
            int tc = Color.rgb(255, 241, 118);
            if (state == TITLE) {
                title = "🎵 跟我学 🎵";
                sub = freeMode ? "◀  自由弹  ▶" : "◀  跟我学  ▶";
                l1 = freeMode ? "想按哪只就按哪只，OK 听小动物合唱" : "听猫头鹰老师放一串，再用 ▲ ▶ ▼ ◀ 照着按";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79);
                sub = freeMode ? "自由弹" : "现在 " + len + " 个音";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "真棒！"; tc = Color.WHITE;
                sub = "记住了 " + done + " 个音" + (newRecord ? " · 新纪录！" : "");
                l1 = "◀ ▶ 换成" + (freeMode ? "跟我学" : "自由弹");
                hint = "按 OK 再来一次吧！";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            float mk = 1 + 0.12f * (float) Math.sin(menuPulse * Math.PI);   // 切换模式时那一行弹一下
            c.save();
            c.scale(mk, mk, cx, y + ch * 0.36f);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.05f);
            c.drawText(sub, cx, y + ch * 0.38f, text);
            c.restore();
            text.setTextSize(h * 0.031f);
            text.setColor(Color.argb(225, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.53f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.68f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.047f);
            float hk = 1 + 0.04f * (float) Math.sin(time * 4);
            c.save();
            c.scale(hk, hk, cx, y + ch * 0.86f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
            c.restore();
        }
    }
}
