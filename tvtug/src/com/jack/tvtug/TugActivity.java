package com.jack.tvtug;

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
 * 拔河比赛：小熊队（左）对小猫队（右）。快快连按 OK 使劲拉；正好踩在节拍上按，力气更大（好 / 完美）。
 * 绳子中间的红绸带被拉过自己这边的白线就赢一局，三局两胜。
 * 模式：1P 对电脑（遥控器、手柄都算小熊队）；2P 对战（遥控器是小熊队，手柄是小猫队）。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：电脑拉得很温柔，眼看要赢时还会松一松手；小朋友每下力气更大，时间更长。
 */
public class TugActivity extends Activity {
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
        private static final float W = 1600, H = 900, BEAT = 0.5f, SPAN = 300, ROPE_Y = 585;
        private static final int TITLE = 0, COUNT = 1, PULL = 2, ROUNDEND = 3, PAUSE = 4, OVER = 5;
        private static final String[] MODES = {"1P 对 电脑", "2P 对战"};
        private static final String[] TEAM = {"小熊队", "小猫队"};
        private static final int[] TEAM_COL = {Color.rgb(239, 83, 80), Color.rgb(66, 165, 245)};

        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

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
        private final float roundTime = baby ? 60 : 45;

        private int state = TITLE, pausedFrom = PULL, mode;
        private float time, cardT, stateT, beatClock, shake;
        // 绳子：pos < 0 往左（小熊队赢），pos > 0 往右
        private float pos, vel, shownPos, wobble, timeLeft;
        private final float[] force = new float[2], shownForce = new float[2], heave = new float[2], strain = new float[2];
        private final int[] wins = new int[2], taps = new int[2], perfects = new int[2];
        private final float[] winPulse = new float[2];
        private int round, roundWinner = -1, lastCount, totalWins;
        private float beatPulse, aiNext;
        private int lastBeat = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("tug", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.max(0, Math.min(1, prefs.getInt("mode", 0)));
            totalWins = prefs.getInt("wins" + key, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 2; i++) heave[i] = 9;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            wins[0] = wins[1] = 0; round = 0;
            bits.clear(); pops.clear();
            sound(Sfx.START);
            startRound();
        }

        private void startRound() {
            round++;
            pos = 0; vel = 0; timeLeft = roundTime; roundWinner = -1;
            for (int i = 0; i < 2; i++) { force[i] = 0; taps[i] = 0; perfects[i] = 0; strain[i] = 0; }
            state = COUNT; stateT = 0; lastCount = 4; beatClock = 0; lastBeat = -1;
            aiNext = 0.4f;
            if (musicOn && music != null) music.restart();   // 音乐和倒计时同时开始，节拍对齐
        }

        void onLeave() {
            hidden = true;
            if (state == COUNT || state == PULL || state == ROUNDEND) pause();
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
            if (state == COUNT || state == PULL || state == ROUNDEND) { pause(); sound(Sfx.CLICK); return false; }
            if (state == OVER) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PULL || state == COUNT || state == ROUNDEND) {
                if (isOk(k)) {
                    if (repeat == 0 && state == PULL) {
                        int team = mode == 1 && pad ? 1 : 0;   // 2P：手柄是小猫队；1P：谁按都算小熊队
                        tap(team);
                    }
                    return true;
                }
                return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.3f)) newGame();
                else if (state == PAUSE) {
                    state = pausedFrom; lastFrame = 0; sound(Sfx.CLICK);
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
                    if (state == TITLE) {
                        mode = 1 - mode; prefs.edit().putInt("mode", mode).apply();
                        cardT = Math.min(cardT, 0.75f); sound(Sfx.CLICK);
                    } else if (state == PAUSE && k == KeyEvent.KEYCODE_DPAD_LEFT) newGame();
                    return true;
            }
            return false;
        }

        /** 一下拉绳。离最近的节拍越近，力气越大。 */
        private void tap(int team) {
            float ph = beatClock % BEAT, off = Math.min(ph, BEAT - ph);
            float mult = 1;
            float x = team == 0 ? 360 : 1240;
            if (off <= 0.075f) {
                mult = 3f; perfects[team]++;
                pop(x, 300, "完美！", Color.rgb(255, 213, 79), 50);
                sparks(800, 205, 8, Color.rgb(255, 213, 79));
                sound(Sfx.PERFECT);
            } else if (off <= 0.14f) {
                mult = 1.8f;
                pop(x, 300, "好！", Color.rgb(178, 255, 89), 42);
                sound(Sfx.GOOD);
            } else sound(Sfx.TAP);
            if (baby && team == 0) mult *= 1.6f;
            if (baby && mode == 1) mult *= 1.3f;   // 宝宝模式两人对战：两边都更省力
            force[team] += mult;
            heave[team] = 0;
            taps[team]++;
            dust(team);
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
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += (b.star ? 300 : 900) * dt;
                if (b.life <= 0) it.remove();
            }
            cardT = Math.min(1, cardT + dt / 0.4f);
            shake = Math.max(0, shake - dt);
            beatPulse = Math.max(0, beatPulse - dt * 4);
            for (int i = 0; i < 2; i++) {
                heave[i] += dt;
                winPulse[i] = Math.max(0, winPulse[i] - dt * 2.5f);
                shownForce[i] += (force[i] - shownForce[i]) * Math.min(1, dt * 10);
                strain[i] += (Math.min(1, force[i] / 4f) - strain[i]) * Math.min(1, dt * 6);
            }
            // 绳子显示位置：弹簧跟随，带一点晃
            float spring = (pos - shownPos) * 60 - wobble * 9;
            wobble += spring * dt;
            shownPos += wobble * dt;
            if (state == PAUSE || state == TITLE || state == OVER) return;

            stateT += dt;
            beatClock += dt;
            int beat = (int) (beatClock / BEAT);
            if (beat != lastBeat) { lastBeat = beat; beatPulse = 1; }

            if (state == COUNT) {
                int n = 3 - (int) stateT;
                if (n != lastCount && n >= 1) { lastCount = n; sound(Sfx.COUNT); }
                if (stateT >= 3) { state = PULL; stateT = 0; sound(Sfx.GO); pop(800, 420, "拉！", Color.WHITE, 120); }
                return;
            }
            if (state == ROUNDEND) {
                if (stateT > 2.6f) {
                    if (wins[0] >= 2 || wins[1] >= 2) finish();
                    else { startRound(); sound(Sfx.ROUND); }
                }
                decay(dt);
                return;
            }
            // PULL
            if (mode == 0) updateAI(dt);
            decay(dt);
            vel += (force[1] - force[0]) * 0.5f * dt;   // 两队力气差推动绳子
            vel *= (float) Math.exp(-4 * dt);
            pos += vel * dt;
            timeLeft -= dt;
            if (pos <= -1 || pos >= 1 || timeLeft <= 0) {
                int w = pos < -0.02f ? 0 : pos > 0.02f ? 1 : 0;   // 时间到还平手：算小熊队（1P）赢
                if (timeLeft <= 0 && Math.abs(pos) <= 0.02f) w = 0;
                pos = Math.max(-1, Math.min(1, pos));
                endRound(w);
            }
        }

        private void decay(float dt) {
            float k = (float) Math.exp(-3 * dt);
            force[0] *= k; force[1] *= k;
        }

        private void updateAI(float dt) {
            aiNext -= dt;
            if (aiNext > 0) return;
            float rate, onBeat;
            if (baby) {
                rate = 2.6f; onBeat = 0.2f;
                if (pos > 0.2f) rate = 1.2f;          // 电脑快赢了：松一松手
                if (pos > 0.55f) rate = 0.5f;
            } else {
                rate = 4.6f + round * 0.5f; onBeat = 0.25f + round * 0.05f;
                if (pos < -0.6f) rate += 0.8f;        // 快输了再加把劲
            }
            float wait = (1f / rate) * (0.7f + random.nextFloat() * 0.6f);
            if (random.nextFloat() < onBeat) {        // 对准下一个节拍按
                float ph = (beatClock + wait) % BEAT;
                wait += ph < BEAT / 2 ? -ph : BEAT - ph;
                wait += (random.nextFloat() - 0.5f) * 0.06f;
                if (wait < 0.05f) wait += BEAT;
            }
            tap(1);
            aiNext = wait;
        }

        private void endRound(int w) {
            roundWinner = w; wins[w]++; winPulse[w] = 1;
            state = ROUNDEND; stateT = 0;
            shake = 0.25f;
            sound(Sfx.CHEER);
            boolean last = wins[w] >= 2;
            String msg = TEAM[w] + "赢了第 " + round + " 局！";
            pop(800, 380, msg, w == 0 ? Color.rgb(255, 205, 210) : Color.rgb(187, 222, 251), 60);
            confetti(w == 0 ? 330 : 1270, 360, 40);
            if (last) sound(Sfx.WIN);
        }

        private void finish() {
            state = OVER; cardT = -0.2f;
            if (music != null) music.pause();
            if (mode == 0 && wins[0] > wins[1]) { totalWins++; prefs.edit().putInt("wins" + key, totalWins).apply(); }
            if (mode == 0 && wins[1] > wins[0]) sound(Sfx.LOSE); else sound(Sfx.WIN);
            confetti(800, 300, 80);
        }

        // ------------------------------------------------------------ 特效

        private void dust(int team) {
            float base = 800 + shownPos * SPAN + (team == 0 ? -1 : 1) * (170 + 2 * 120);
            for (int i = 0; i < 3 && bits.size() < 220; i++) {
                Bit b = new Bit();
                b.x = base + (random.nextFloat() - 0.5f) * 260; b.y = 700;
                b.vx = (team == 0 ? 1 : -1) * (40 + random.nextFloat() * 90); b.vy = -80 - random.nextFloat() * 120;
                b.max = b.life = 0.35f + random.nextFloat() * 0.2f; b.color = Color.rgb(161, 136, 127);
                bits.add(b);
            }
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 250;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.4f + random.nextFloat() * 0.3f; b.color = color; b.star = true;
                bits.add(b);
            }
        }

        private void confetti(float x, float y, int n) {
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(239, 83, 80), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = new Bit();
                double a = -Math.PI * (0.15 + 0.7 * random.nextFloat());
                float sp = 300 + random.nextFloat() * 500;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 1.2f + random.nextFloat() * 0.8f; b.color = cols[i % cols.length]; b.star = i % 3 == 0;
                bits.add(b);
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
        private Shader sky, grass;
        private int shaderH = -1;

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, Y(420), Color.rgb(100, 181, 246), Color.rgb(227, 242, 253), Shader.TileMode.CLAMP);
                grass = new LinearGradient(0, Y(420), 0, h, Color.rgb(139, 195, 74), Color.rgb(85, 139, 47), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(440), paint);
            paint.setShader(null);
            // 太阳和云
            paint.setColor(Color.argb(80, 255, 241, 118));
            c.drawCircle(X(1420), Y(110), 80 * s, paint);
            paint.setColor(Color.rgb(255, 238, 88));
            c.drawCircle(X(1420), Y(110), 54 * s, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 470 + time * (12 + i * 4)) % 2000) - 200, cy = 70 + i % 2 * 70;
                c.drawCircle(X(cx), Y(cy), 28 * s, paint);
                c.drawCircle(X(cx + 34), Y(cy - 14), 38 * s, paint);
                c.drawCircle(X(cx + 74), Y(cy), 28 * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 74), Y(cy + 28));
                c.drawRect(rect, paint);
            }
            // 远处的观众席小旗
            for (int i = 0; i < 24; i++) {
                float fx = 30 + i * 68, fy = 400 + (float) Math.sin(time * 2 + i) * 3;
                paint.setColor(Color.rgb(121, 85, 72));
                c.drawRect(X(fx - 1.5f), Y(fy - 50), X(fx + 1.5f), Y(fy + 30), paint);
                paint.setColor(TEAM_COL[i % 2]);
                path.reset();
                path.moveTo(X(fx + 1.5f), Y(fy - 50)); path.lineTo(X(fx + 34), Y(fy - 40 + (float) Math.sin(time * 4 + i) * 4)); path.lineTo(X(fx + 1.5f), Y(fy - 28)); path.close();
                c.drawPath(path, paint);
            }
            paint.setColor(Color.WHITE);
            paint.setShader(grass);
            c.drawRect(0, Y(430), w, h, paint);
            paint.setShader(null);
            // 中间的小泥坑和三条白线
            paint.setColor(Color.rgb(141, 110, 99));
            rect.set(X(800 - 120), Y(690), X(800 + 120), Y(740));
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(X(800 - 90), Y(700), X(800 + 90), Y(732));
            c.drawOval(rect, paint);
            for (int i = -1; i <= 1; i++) {
                paint.setColor(i == 0 ? Color.argb(130, 255, 255, 255) : Color.argb(230, 255, 255, 255));
                float lx = 800 + i * SPAN;
                path.reset();
                path.moveTo(X(lx - 5), Y(470)); path.lineTo(X(lx + 5), Y(470)); path.lineTo(X(lx + 9), Y(860)); path.lineTo(X(lx - 9), Y(860)); path.close();
                c.drawPath(path, paint);
            }
            drawTeams(c);
            drawRhythm(c);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(28 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 8 * s, paint);
                }
            }
            for (Pop p : pops) {
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 60 * easeOutCubic(t);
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
            if (state == COUNT) drawCount(c);
            drawHud(c);
            if ((state == TITLE || state == PAUSE || state == OVER) && cardT > 0) drawCard(c, w, h);
        }

        private void drawTeams(Canvas c) {
            float rx = shownPos * SPAN;
            float lx = 800 + rx - 170 - 2 * 120 - 40, rxx = 800 + rx + 170 + 2 * 120 + 40;
            // 绳子：两端略高，中间随着晃动轻轻下垂
            float sag = 14 + wobble * 12 + (float) Math.sin(time * 6) * 2;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(13 * s);
            paint.setColor(Color.rgb(141, 110, 60));
            path.reset();
            path.moveTo(X(lx), Y(ROPE_Y - 6));
            path.quadTo(X(800 + rx), Y(ROPE_Y + sag), X(rxx), Y(ROPE_Y - 6));
            c.drawPath(path, paint);
            paint.setStrokeWidth(4 * s);
            paint.setColor(Color.rgb(205, 170, 110));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            // 中间的红绸带
            float mx = 800 + rx, my = ROPE_Y + sag * 0.5f;
            float flap = (float) Math.sin(time * 9) * 8;
            paint.setColor(Color.rgb(229, 57, 53));
            path.reset();
            path.moveTo(X(mx - 10), Y(my)); path.lineTo(X(mx + 10), Y(my));
            path.lineTo(X(mx + 18 + flap * 0.4f), Y(my + 64)); path.lineTo(X(mx + flap * 0.2f), Y(my + 48)); path.lineTo(X(mx - 18 + flap * 0.4f), Y(my + 64));
            path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(255, 205, 210));
            c.drawCircle(X(mx), Y(my), 9 * s, paint);
            // 两队，各 3 只
            for (int team = 0; team < 2; team++) {
                for (int i = 2; i >= 0; i--) {
                    float x = team == 0 ? 800 + rx - 170 - i * 120 : 800 + rx + 170 + i * 120;
                    drawAnimal(c, team, i, x);
                }
            }
        }

        private void drawAnimal(Canvas c, int team, int i, float x) {
            float he = heave[team] - i * 0.05f;
            float pull = he >= 0 && he < 0.35f ? (float) Math.sin(Math.min(1, he / 0.35f) * Math.PI) * (1 - he / 0.35f * 0.4f) : 0;
            float lean = 8 + strain[team] * 16 + pull * 10;
            float sy = 1, sx = 1, jump = 0;
            boolean happy = false, sit = false;
            if (state == ROUNDEND || state == OVER) {
                int w = state == OVER ? (wins[0] >= wins[1] ? 0 : 1) : roundWinner;
                float t = state == OVER ? time : stateT;
                if (team == w) {
                    happy = true; lean = 0;
                    jump = 40 * Math.abs((float) Math.sin((t * 5 + i * 0.7f)));
                } else {
                    sit = true; lean = -6;
                    float st = Math.min(1, stateT / 0.5f);
                    float b = state == OVER ? 1 : easeOutBounce(st);
                    sy = 1 - 0.18f * b; sx = 1 + 0.12f * b;
                }
            } else if (pull > 0) { sy = 1 - pull * 0.06f; sx = 1 + pull * 0.05f; }
            float baseY = 700 - jump;
            c.save();
            c.translate(X(x), Y(baseY));
            c.scale(s, s);
            // 影子
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-48, -8 + jump, 48, 10 + jump);
            c.drawOval(rect, paint);
            c.scale(sx, sy);
            if (team == 0) c.scale(-1, 1);   // 统一按小猫“往右倒”来画，小熊镜像过去
            c.rotate(lean);
            int body, belly, dark;
            if (team == 0) { body = Color.rgb(161, 110, 70); belly = Color.rgb(215, 180, 140); dark = Color.rgb(110, 72, 44); }
            else { body = Color.rgb(255, 167, 38); belly = Color.rgb(255, 224, 178); dark = Color.rgb(230, 120, 20); }
            // 腿
            paint.setColor(dark);
            if (sit) {
                rect.set(-40, -26, 0, -2); c.drawRoundRect(rect, 12, 12, paint);
                rect.set(0, -26, 40, -2); c.drawRoundRect(rect, 12, 12, paint);
            } else {
                float step = happy ? 0 : (float) Math.sin(time * 10 + i) * 4 * strain[team];
                rect.set(-34 + step, -60, -12 + step, 0); c.drawRoundRect(rect, 11, 11, paint);
                rect.set(10 - step, -60, 32 - step, 0); c.drawRoundRect(rect, 11, 11, paint);
            }
            // 身体
            paint.setColor(body);
            rect.set(-44, -150, 44, -40);
            c.drawRoundRect(rect, 42, 42, paint);
            paint.setColor(belly);
            rect.set(-28, -128, 28, -52);
            c.drawOval(rect, paint);
            // 队服背心
            paint.setColor(TEAM_COL[team]);
            rect.set(-44, -118, 44, -86);
            c.drawRect(rect, paint);
            // 头
            float hy = -185;
            paint.setColor(body);
            if (team == 0) {
                c.drawCircle(-30, hy - 30, 16, paint); c.drawCircle(30, hy - 30, 16, paint);
                paint.setColor(belly);
                c.drawCircle(-30, hy - 30, 8, paint); c.drawCircle(30, hy - 30, 8, paint);
            } else {
                path.reset(); path.moveTo(-40, hy - 14); path.lineTo(-30, hy - 58); path.lineTo(-8, hy - 32); path.close(); c.drawPath(path, paint);
                path.reset(); path.moveTo(40, hy - 14); path.lineTo(30, hy - 58); path.lineTo(8, hy - 32); path.close(); c.drawPath(path, paint);
            }
            paint.setColor(body);
            c.drawCircle(0, hy, 46, paint);
            if (team == 1) {   // 小猫额头的条纹
                paint.setColor(dark);
                rect.set(-5, hy - 46, 5, hy - 26); c.drawRoundRect(rect, 4, 4, paint);
                rect.set(-20, hy - 42, -12, hy - 28); c.drawRoundRect(rect, 4, 4, paint);
                rect.set(12, hy - 42, 20, hy - 28); c.drawRoundRect(rect, 4, 4, paint);
            }
            // 头带
            paint.setColor(TEAM_COL[team]);
            rect.set(-46, hy - 22, 46, hy - 10);
            c.drawRect(rect, paint);
            paint.setColor(belly);
            rect.set(-22, hy + 2, 22, hy + 34);
            c.drawOval(rect, paint);
            // 眼睛：使劲时眯成一条线，开心时弯弯
            paint.setColor(Color.rgb(40, 30, 30));
            boolean squint = !happy && !sit && strain[team] > 0.45f;
            if (happy || squint) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5); paint.setStrokeCap(Paint.Cap.ROUND);
                if (happy) {
                    rect.set(-24, hy - 8, -6, hy + 6); c.drawArc(rect, 200, 140, false, paint);
                    rect.set(6, hy - 8, 24, hy + 6); c.drawArc(rect, 200, 140, false, paint);
                } else {
                    c.drawLine(-24, hy - 4, -8, hy, paint); c.drawLine(24, hy - 4, 8, hy, paint);
                }
                paint.setStyle(Paint.Style.FILL);
            } else {
                c.drawCircle(-15, hy - 2, 7, paint); c.drawCircle(15, hy - 2, 7, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(-13, hy - 4, 2.5f, paint); c.drawCircle(17, hy - 4, 2.5f, paint);
            }
            paint.setColor(team == 0 ? Color.rgb(62, 39, 35) : Color.rgb(240, 98, 146));
            rect.set(-7, hy + 8, 7, hy + 17);
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(140, 255, 138, 128));
            c.drawCircle(-30, hy + 14, 7, paint); c.drawCircle(30, hy + 14, 7, paint);
            if (happy || sit) {   // 张嘴笑
                paint.setColor(Color.rgb(198, 40, 40));
                rect.set(-10, hy + 18, 10, hy + 32);
                c.drawArc(rect, 0, 180, true, paint);
            }
            // 手臂：伸向绳子（朝场地中间，也就是画布左边）
            paint.setColor(dark);
            if (happy) {
                c.save(); c.rotate(-150, -30, -130); rect.set(-40, -136, 20, -116); c.drawRoundRect(rect, 10, 10, paint); c.restore();
                c.save(); c.rotate(-30, 30, -130); rect.set(20, -136, 80, -116); c.drawRoundRect(rect, 10, 10, paint); c.restore();
            } else if (!sit) {
                c.save();
                c.rotate(-lean, 0, -120);
                rect.set(-84, -126, -10, -106); c.drawRoundRect(rect, 10, 10, paint);
                rect.set(-80, -112, -6, -92); c.drawRoundRect(rect, 10, 10, paint);
                c.restore();
            }
            c.restore();
        }

        private void drawRhythm(Canvas c) {
            if (state != PULL && state != COUNT) return;
            float cx = 800, cy = 205;
            float ph = (beatClock % BEAT) / BEAT;
            // 收缩的圈正好在节拍上碰到中间的圆
            float k = 1 + 1.4f * easeInCubic(1 - ph) + 0.0f;
            float r0 = 46;
            paint.setColor(Color.argb(110, 0, 0, 0));
            c.drawCircle(X(cx), Y(cy), (r0 + 70) * s, paint);
            float pulse = 1 + 0.18f * easeOutCubic(beatPulse);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(cx), Y(cy), r0 * pulse * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7 * s);
            paint.setColor(Color.argb((int) (90 + 160 * ph), 255, 255, 255));
            c.drawCircle(X(cx), Y(cy), r0 * k * s, paint);
            paint.setStyle(Paint.Style.FILL);
            text.setTextSize(34 * s * pulse);
            text.setColor(Color.rgb(93, 64, 55));
            c.drawText("OK", X(cx), Y(cy) + 12 * s * pulse, text);
            // 两边的力气条
            for (int team = 0; team < 2; team++) {
                float f = Math.min(1, shownForce[team] / 8f);
                float bx = team == 0 ? 600 : 1000, bw = 150;
                paint.setColor(Color.argb(110, 0, 0, 0));
                rect.set(X(bx - bw / 2), Y(cy - 12), X(bx + bw / 2), Y(cy + 12));
                c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                paint.setColor(TEAM_COL[team]);
                if (team == 0) rect.set(X(bx + bw / 2 - bw * f), Y(cy - 12), X(bx + bw / 2), Y(cy + 12));
                else rect.set(X(bx - bw / 2), Y(cy - 12), X(bx - bw / 2 + bw * f), Y(cy + 12));
                if (f > 0.02f) c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            }
        }

        private void drawCount(Canvas c) {
            int n = 3 - (int) stateT;
            if (n < 1) return;
            float t = stateT % 1f;
            float k = easeOutBack(Math.min(1, t / 0.35f)) * (t > 0.7f ? 1 - easeInCubic((t - 0.7f) / 0.3f) : 1);
            text.setTextSize(200 * s);
            c.save();
            c.scale(k, k, X(800), Y(430));
            text.setColor(Color.argb(110, 0, 0, 0));
            c.drawText(String.valueOf(n), X(800) + 6 * s, Y(500) + 6 * s, text);
            text.setColor(Color.WHITE);
            c.drawText(String.valueOf(n), X(800), Y(500), text);
            c.restore();
            text.setTextSize(42 * s);
            text.setColor(Color.argb(230, 255, 255, 255));
            c.drawText("第 " + round + " 局 · 跟着节拍按 OK 力气更大！", X(800), Y(320), text);
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, phh = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(cx - pw / 2, cy - phh / 2, cx + pw / 2, cy + phh / 2);
            c.drawRoundRect(rect, phh / 2, phh / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float size = 34 * s, cy = Y(60), left = X(40), right = X(W - 40);
            float wt = pw("电脑 小猫队 ●●", size);
            for (int team = 0; team < 2; team++) {
                String who = team == 0 ? "1P " : (mode == 0 ? "电脑 " : "2P ");
                String str = who + TEAM[team] + " " + (wins[team] >= 1 ? "●" : "○") + (wins[team] >= 2 ? "●" : "○");
                float k = 1 + 0.08f * (float) Math.sin(winPulse[team] * Math.PI);
                pill(c, team == 0 ? left + wt / 2 : right - wt / 2, cy, str, size, team == 0 ? Color.rgb(255, 205, 210) : Color.rgb(187, 222, 251), k, wt);
            }
            String rs = "第 " + Math.max(1, round) + " 局 · " + (int) Math.ceil(Math.max(0, timeLeft)) + " 秒";
            float wr = Math.max(pw("第 3 局 · 88 秒", size), pw(rs, size));
            pill(c, X(800), cy, rs, size, timeLeft < 10 && state == PULL ? Color.rgb(255, 138, 128) : Color.WHITE, 1, wr);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size * 0.8f);
                pill(c, left + wb / 2, cy + size * 1.9f, bs, size * 0.8f, Color.rgb(255, 205, 210), 1, wb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 860 * s, ch = 520 * s, cx = X(800), cy = Y(450), rad = 36 * s;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 40, 56, 90));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(255, 213, 79);
            if (state == TITLE) {
                title = "拔河比赛"; sub = "◀  " + MODES[mode] + "  ▶";
                l1 = "快快连按 OK 拉绳子，踩着节拍按力气更大";
                l2 = mode == 0 ? "红绸带拉过自己的白线就赢，三局两胜" + (totalWins > 0 ? " · 赢过 " + totalWins + " 次" : "")
                        : "遥控器是小熊队，手柄是小猫队";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; sub = TEAM[0] + " " + wins[0] + " : " + wins[1] + " " + TEAM[1];
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                int wnr = wins[0] > wins[1] ? 0 : 1;
                boolean cpuWon = mode == 0 && wnr == 1;
                title = cpuWon ? "小猫队赢啦" : (mode == 1 ? (wnr == 0 ? "1P " : "2P ") : "") + TEAM[wnr] + "赢啦！";
                tc = Color.WHITE;
                sub = wins[0] + " : " + wins[1];
                l1 = cpuWon ? "差一点点！真棒，按 OK 再来一次吧！" : "完美节拍 " + perfects[0] + " 次" + (mode == 1 ? " : " + perfects[1] + " 次" : "") + " · 好厉害！";
                hint = "按 OK 键再玩一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(82 * s);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize((state == OVER ? 58 : 42) * s);
            c.drawText(sub, cx, y + ch * 0.37f, text);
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
    }
}
