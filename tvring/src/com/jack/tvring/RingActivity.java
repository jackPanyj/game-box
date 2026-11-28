package com.jack.tvring;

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
 * 套圈圈：游乐场套圈摊。桌上远近三排小木桩，每根桩上摆着一个玩具奖品（越远越稀有）。
 * 第一下 OK：定住左右来回摆的瞄准箭头；第二下 OK：定住前后来回跑的力度（落点），圈圈画着弧线飞出去。
 * 圈正好套住木桩就赢下奖品，奖品飞进上方的小架子，也存进本机的“奖品架”收藏（开始卡片上 ◀ ▶ 可以去看）。
 * 擦到边会在桩上晃一晃，运气好就转着圈掉进去；偏太多就弹开。每轮 8 个圈。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：圈更大、来回摆得更慢、每轮 12 个圈，最高纪录单独记。
 */
public class RingActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3, SHELF = 4;
        private static final int AIM = 0, POWER = 1, FLY = 2, LAND = 3, DONE = 4;
        private static final int RINGER = 0, LUCKY = 1, RIM = 2, MISS = 3;
        private static final float FLY_T = 0.85f, START_Z = -0.42f, START_H = 150, Z_DEPTH = 1.6f;

        // 18 种奖品：前排普通、中排少见、后排稀有
        private static final String[] PRIZE = {"🍭", "🎈", "🍩", "🍬", "⚽", "🐣", "🚗", "🐠", "🎨", "🌟", "🐳", "🎁", "🚀", "👑", "🦄", "🐬", "🎸", "🏆"};
        private static final String[] PRIZE_NAME = {"棒棒糖", "气球", "甜甜圈", "糖果", "足球", "小鸡", "小汽车", "小鱼", "调色板", "星星", "鲸鱼", "礼物",
                "火箭", "皇冠", "独角兽", "海豚", "吉他", "奖杯"};
        private static final float[][] ROWS = {{0.12f, -0.66f, -0.22f, 0.22f, 0.66f}, {0.5f, -0.72f, -0.24f, 0.24f, 0.72f}, {0.86f, -0.5f, 0f, 0.5f}};
        private static final int[] RING_COLS = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(66, 165, 245),
                Color.rgb(102, 187, 106), Color.rgb(171, 71, 188), Color.rgb(255, 138, 101)};

        static final class Peg { float x, z, hitT = 9, ringT = 9; int prize = -1, row, ringColor; boolean ringed; }
        static final class Flyer { int prize, slot; float x0, y0, t; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Peg> pegs = new ArrayList<>();
        private final Peg[] order = new Peg[11];
        private final ArrayList<Flyer> flyers = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), freeBits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Integer> won = new ArrayList<>();
        private final int[] collection = new int[PRIZE.length];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";
        private final float R = baby ? 0.22f : 0.16f;
        private final int ringsPerRound = baby ? 12 : 8;

        private int state = TITLE, titleSel, best, round = 1, ringsLeft, phase = AIM, outcome, ringColor, newKinds;
        private float time, cardT, shelfT, overT, phaseT, aimT, powT, aimX, powZ, lockPulse, gotPulse, ringsPulse;
        // 当前这只圈
        private float fx0, fz0, tx, tz, lx, lz, endH, dirX, dirZ;
        private Peg target;
        private boolean wonDone;
        private Shader sky, tent, felt;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("ring", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            for (int i = 0; i < PRIZE.length; i++) collection[i] = prefs.getInt("c" + i, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            emo.setTextAlign(Paint.Align.CENTER);
            setupPegs();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void setupPegs() {
            pegs.clear();
            for (int r = 0; r < ROWS.length; r++) {
                for (int i = 1; i < ROWS[r].length; i++) {
                    Peg p = new Peg();
                    p.z = ROWS[r][0]; p.x = ROWS[r][i]; p.row = r;
                    p.prize = r * 6 + random.nextInt(6);
                    p.ringT = 9; p.hitT = 9;
                    pegs.add(p);
                }
            }
            // 从后往前画
            for (int i = 0; i < pegs.size(); i++) order[i] = pegs.get(pegs.size() - 1 - i);
        }

        private float speedK() { return baby ? 0.6f : Math.min(1.5f, 1 + 0.08f * (round - 1)); }

        private void startRound() {
            setupPegs();
            flyers.clear(); won.clear(); pops.clear();
            for (Bit b : bits) freeBits.add(b);
            bits.clear();
            ringsLeft = ringsPerRound; newRecord = false; newKinds = 0;
            nextRing();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void nextRing() {
            phase = AIM; phaseT = 0;
            aimT = random.nextFloat() * 2; powT = 0;
            ringColor = RING_COLS[(ringsPerRound - ringsLeft) % RING_COLS.length];
        }

        private void endRound() {
            state = OVER; cardT = -0.2f; overT = 0;
            if (won.size() > best) { best = won.size(); newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            if (music != null) music.pause();
            sound(Sfx.OVER);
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
            if (state == OVER || state == SHELF) { state = TITLE; cardT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (repeat > 0) return true;   // 全是单次操作
            if (state == PLAY) {
                if (!isOk(k)) return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                        || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
                if (phase == AIM) { phase = POWER; phaseT = 0; powT = 0; lockPulse = 1; sound(Sfx.LOCK); }
                else if (phase == POWER) throwRing();
                return true;
            }
            if (state == SHELF) {
                if (isOk(k)) { state = TITLE; cardT = 0; sound(Sfx.CLICK); }
                return true;
            }
            if (isOk(k)) {
                if (state == TITLE) {
                    if (titleSel == 0) { round = 1; startRound(); }
                    else { state = SHELF; shelfT = 0; sound(Sfx.CLICK); }
                } else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == OVER && cardT > 0.3f) { round++; startRound(); }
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
                    else if (state == PAUSE && k == KeyEvent.KEYCODE_DPAD_LEFT) startRound();
                    return true;
            }
            return false;
        }

        private static float easeInOutSine(float t) { return (float) (-(Math.cos(Math.PI * t) - 1) / 2); }

        /** 来回摆：0 → 1 → 0，两头慢、中间快。 */
        private static float sweep(float t, float period) {
            float u = (t / period) % 1f;
            float p = u < 0.5f ? u * 2 : 2 - u * 2;
            return easeInOutSine(p);
        }

        private float aimNow() { return -0.9f + 1.8f * sweep(aimT, (baby ? 4.2f : 2.6f) / speedK()); }
        private float powNow() { return -0.02f + 1.0f * sweep(powT, (baby ? 3.6f : 2.2f) / speedK()); }

        private float dist(float x1, float z1, float x2, float z2) {
            float dx = x1 - x2, dz = (z1 - z2) * Z_DEPTH;
            return (float) Math.sqrt(dx * dx + dz * dz);
        }

        private void throwRing() {
            powZ = powNow();
            ringsLeft--; ringsPulse = 1;
            tx = aimX; tz = powZ;
            fx0 = aimX * 0.3f; fz0 = START_Z;
            // 落下去会发生什么：找最近的木桩
            target = null;
            float bestD = 99;
            for (Peg p : pegs) {
                float d = dist(tx, tz, p.x, p.z);
                if (d < bestD) { bestD = d; target = p; }
            }
            boolean free = target != null && target.prize >= 0 && !target.ringed;
            if (target != null && free && bestD < R * 0.75f) outcome = RINGER;
            else if (target != null && free && bestD < R * 0.95f) outcome = LUCKY;
            else if (target != null && bestD < R * 1.35f) outcome = RIM;
            else outcome = MISS;
            endH = outcome == RINGER || outcome == LUCKY ? 120 : outcome == RIM ? 70 : 0;
            if (outcome == RIM) {
                float dx = tx - target.x, dz = (tz - target.z) * Z_DEPTH, len = (float) Math.sqrt(dx * dx + dz * dz);
                if (len < 0.001f) { dx = 1; dz = 0; len = 1; }
                dirX = dx / len; dirZ = dz / len / Z_DEPTH;
            } else {
                float dx = tx - fx0, dz = tz - fz0, len = (float) Math.sqrt(dx * dx + dz * dz);
                dirX = dx / len; dirZ = dz / len;
            }
            phase = FLY; phaseT = 0; wonDone = false;
            sound(Sfx.THROW);
        }

        private void winPrize() {
            wonDone = true;
            Peg p = target;
            Flyer f = new Flyer();
            f.prize = p.prize; f.slot = won.size();
            f.x0 = sx(p.x, p.z); f.y0 = sy(p.z) - (80 + 44) * scale(p.z);
            flyers.add(f);
            won.add(p.prize);
            boolean fresh = collection[p.prize] == 0;
            collection[p.prize]++;
            prefs.edit().putInt("c" + p.prize, collection[p.prize]).apply();
            p.prize = -1; p.ringed = true; p.ringColor = ringColor; p.ringT = 0;
            gotPulse = 1;
            for (int i = 0; i < 16; i++) star(f.x0, f.y0);
            pop(f.x0, f.y0 - 60, outcome == LUCKY ? "好险！套中啦！" : "套中啦！", Color.rgb(255, 241, 118), 52);
            if (fresh) { newKinds++; pop(f.x0, f.y0 - 120, "新奖品：" + PRIZE_NAME[f.prize] + "！", Color.rgb(178, 255, 89), 40); sound(Sfx.NEW); }
            else sound(Sfx.WIN);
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

        private float landDur() { return outcome == LUCKY ? 1.5f : outcome == RINGER ? 1.1f : 1.1f; }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.38f);
            shelfT += dt;
            overT += dt;
            lockPulse = Math.max(0, lockPulse - dt * 3);
            gotPulse = Math.max(0, gotPulse - dt * 3);
            ringsPulse = Math.max(0, ringsPulse - dt * 3);
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 800 * dt;
                if (b.life <= 0) { bits.remove(i); freeBits.add(b); }
            }
            for (Peg p : pegs) { p.hitT += dt; p.ringT += dt; }
            for (int i = flyers.size() - 1; i >= 0; i--) { Flyer f = flyers.get(i); f.t += dt; }
            if (state != PLAY) return;
            phaseT += dt;
            switch (phase) {
                case AIM: aimT += dt; aimX = aimNow(); break;
                case POWER: powT += dt; powZ = powNow(); break;
                case FLY:
                    if (phaseT >= FLY_T) {
                        phase = LAND; phaseT = 0; lx = tx; lz = tz;
                        if (outcome == RINGER || outcome == LUCKY) sound(outcome == LUCKY ? Sfx.SPIN : Sfx.CLINK);
                        else if (outcome == RIM) { sound(Sfx.BOUNCE); target.hitT = 0; pop(sx(tx, tz), sy(tz) - 140 * scale(tz), "差一点点！", Color.WHITE, 40); }
                        else sound(Sfx.THUD);
                    }
                    break;
                case LAND:
                    if (!wonDone && (outcome == RINGER || outcome == LUCKY) && phaseT >= (outcome == LUCKY ? 1.0f : 0.55f)) winPrize();
                    if (phaseT >= landDur()) {
                        if (ringsLeft > 0) nextRing();
                        else { phase = DONE; phaseT = 0; }
                    }
                    break;
                case DONE:
                    if (phaseT > 0.9f) endRound();
                    break;
            }
        }

        private Bit bit() {
            Bit b = freeBits.isEmpty() ? new Bit() : freeBits.remove(freeBits.size() - 1);
            bits.add(b);
            return b;
        }

        private void star(float x, float y) {
            if (bits.size() > 200) return;
            Bit b = bit();
            double a = -Math.PI * random.nextFloat();
            float sp = 220 + random.nextFloat() * 380;
            b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
            b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.size = 24 + random.nextFloat() * 14;
            b.color = random.nextBoolean() ? Color.rgb(255, 213, 79) : Color.rgb(255, 255, 255);
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.1f; pops.add(p);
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

        // ------------------------------------------------------------ 伪 3D 投影（虚拟画布坐标）

        private static float scale(float z) { return 1.0f - 0.52f * z; }
        private static float sy(float z) { return 790 - z * 400; }
        private static float sx(float x, float z) { return 800 + x * 640 * scale(z); }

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
                sky = new LinearGradient(0, 0, 0, Y(300), Color.rgb(26, 35, 126), Color.rgb(92, 107, 192), Shader.TileMode.CLAMP);
                tent = new LinearGradient(0, Y(170), 0, Y(560), Color.rgb(123, 31, 162), Color.rgb(74, 20, 140), Shader.TileMode.CLAMP);
                felt = new LinearGradient(0, Y(sy(1.1f)), 0, Y(sy(-0.1f)), Color.rgb(46, 125, 50), Color.rgb(102, 187, 106), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 帐篷背景：紫黄竖条纹
            paint.setColor(Color.WHITE);
            paint.setShader(tent);
            c.drawRect(0, Y(170), w, h, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(70, 255, 213, 79));
            for (int i = 0; i < 16; i += 2) c.drawRect(X(i * 100), Y(170), X(i * 100 + 100), h, paint);
            // 一串彩灯
            for (int i = 0; i < 21; i++) {
                float lxp = i * 80, lyp = 170 + 18 * (float) Math.abs(Math.sin(i * Math.PI / 5));
                boolean on = ((int) (time * 3) + i) % 3 != 0;
                int col = RING_COLS[i % RING_COLS.length];
                paint.setColor(on ? col : Color.argb(120, Color.red(col), Color.green(col), Color.blue(col)));
                c.drawCircle(X(lxp), Y(lyp), (on ? 11 : 8) * s, paint);
                if (on) { paint.setColor(Color.argb(50, 255, 255, 255)); c.drawCircle(X(lxp), Y(lyp), 22 * s, paint); }
            }
            if (state == SHELF) { drawShelfScreen(c, w, h); return; }

            drawTable(c, w, h);
            // 木桩和奖品（从后往前），飞行中的圈按深度插进去
            boolean ringDrawn = !(state == PLAY || state == PAUSE) || phase == AIM || phase == POWER || phase == DONE;
            float rz = curRingZ();
            for (int i = 0; i < pegs.size(); i++) {
                Peg p = order[i];
                if (!ringDrawn && rz > p.z) { drawRing(c); ringDrawn = true; }
                drawPeg(c, p);
            }
            if (!ringDrawn) drawRing(c);
            if (state == PLAY || state == PAUSE) {
                if (phase == AIM || phase == POWER) drawAimGuide(c);
                drawWaitingRing(c);
            }
            drawShelfStrip(c);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 2f));
                text.setTextSize(b.size * s);
                text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.drawText("★", X(b.x), Y(b.y) + b.size * s * 0.35f, text);
            }
            for (Flyer f : flyers) drawFlyer(c, f);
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
            if (state == PLAY || state == PAUSE) drawHud(c, w, h);
            if ((state == TITLE || state == PAUSE || state == OVER) && cardT > 0) drawCard(c, w, h);
        }

        private void drawTable(Canvas c, int w, int h) {
            float zb = 1.1f, zf = -0.1f, xe = 1.1f;
            // 桌子正面（木头）
            paint.setColor(Color.rgb(141, 85, 52));
            path.reset();
            path.moveTo(X(sx(-xe, zf)), Y(sy(zf)));
            path.lineTo(X(sx(xe, zf)), Y(sy(zf)));
            path.lineTo(X(sx(xe, zf)), Y(sy(zf) + 70));
            path.lineTo(X(sx(-xe, zf)), Y(sy(zf) + 70));
            path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(255, 202, 40));
            c.drawRect(X(sx(-xe, zf)), Y(sy(zf) + 26), X(sx(xe, zf)), Y(sy(zf) + 36), paint);
            // 桌面（绿绒布）
            paint.setColor(Color.WHITE);
            paint.setShader(felt);
            path.reset();
            path.moveTo(X(sx(-xe, zb)), Y(sy(zb)));
            path.lineTo(X(sx(xe, zb)), Y(sy(zb)));
            path.lineTo(X(sx(xe, zf)), Y(sy(zf)));
            path.lineTo(X(sx(-xe, zf)), Y(sy(zf)));
            path.close();
            c.drawPath(path, paint);
            paint.setShader(null);
            // 木边框
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(14 * s);
            paint.setColor(Color.rgb(161, 98, 60));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            // 每排一条浅色线，看得出远近
            paint.setColor(Color.argb(40, 255, 255, 255));
            for (float[] row : ROWS) {
                float z = row[0];
                c.drawRect(X(sx(-1.05f, z)), Y(sy(z)) - 2 * s, X(sx(1.05f, z)), Y(sy(z)) + 2 * s, paint);
            }
        }

        private void drawPeg(Canvas c, Peg p) {
            float k = scale(p.z), bx = sx(p.x, p.z), by = sy(p.z);
            float ph = 80 * k;
            float wig = p.hitT < 0.8f ? (float) Math.sin(p.hitT * 30) * 10 * (1 - p.hitT / 0.8f) : 0;
            // 底座
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(bx - 30 * k), Y(by - 8 * k), X(bx + 30 * k), Y(by + 10 * k));
            c.drawOval(rect, paint);
            // 套住的圈：后半边先画
            if (p.ringed) drawRingOnPeg(c, p, true);
            c.save();
            c.rotate(wig, X(bx), Y(by));
            paint.setColor(Color.rgb(255, 248, 225));
            rect.set(X(bx - 7 * k), Y(by - ph), X(bx + 7 * k), Y(by));
            c.drawRoundRect(rect, 6 * k * s, 6 * k * s, paint);
            paint.setColor(Color.rgb(229, 57, 53));
            for (int i = 0; i < 3; i++) c.drawRect(X(bx - 7 * k), Y(by - ph + (10 + i * 24) * k), X(bx + 7 * k), Y(by - ph + (20 + i * 24) * k), paint);
            if (p.prize >= 0) {
                float bob = (float) Math.sin(time * 2.4f + p.x * 5) * 3 * k;
                emoji(c, PRIZE[p.prize], bx, by - ph - 40 * k + bob, 78 * k, 255);
                if (p.row == 2) {   // 稀有奖品闪光
                    float tw = 0.5f + 0.5f * (float) Math.sin(time * 5 + p.x * 9);
                    text.setTextSize(24 * k * s);
                    text.setColor(Color.argb((int) (220 * tw), 255, 255, 255));
                    c.drawText("✦", X(bx + 40 * k), Y(by - ph - 70 * k), text);
                }
            }
            c.restore();
            if (p.ringed) drawRingOnPeg(c, p, false);
        }

        private void drawRingOnPeg(Canvas c, Peg p, boolean back) {
            float k = scale(p.z);
            float rr = R * 640 * k, ry = rr * 0.38f;
            float cx = sx(p.x, p.z), cy = sy(p.z) - 8 * k;
            rect.set(X(cx - rr), Y(cy - ry), X(cx + rr), Y(cy + ry));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(13 * k * s);
            paint.setColor(p.ringColor);
            c.drawArc(rect, back ? 180 : 0, 180, false, paint);
            paint.setStrokeWidth(4 * k * s);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawArc(rect, back ? 200 : 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** 圈的当前位置（世界坐标）和高度，按阶段算。 */
        private float ringX, ringZ, ringH, ringTilt, ringFlat, ringAlpha;

        private float curRingZ() {
            computeRing();
            return ringZ;
        }

        private void computeRing() {
            ringAlpha = 1; ringTilt = 0; ringFlat = 0.38f;
            if (phase == FLY) {
                float t = clamp01(phaseT / FLY_T);
                ringX = fx0 + (tx - fx0) * t;
                ringZ = fz0 + (tz - fz0) * t;
                float apex = 260 + 120 * tz;
                ringH = START_H * (1 - t) + endH * t + apex * 4 * t * (1 - t);
                float spin = phaseT * 14;
                ringFlat = 0.38f + 0.32f * Math.abs((float) Math.sin(spin)) * (1 - easeInCubic(t));
                ringTilt = (float) Math.sin(spin * 0.5f) * 12 * (1 - t);
                return;
            }
            if (phase != LAND) { ringX = 0; ringZ = START_Z; ringH = START_H; return; }
            float t = phaseT;
            if (outcome == RINGER || outcome == LUCKY) {
                float px = target.x, pz = target.z;
                float settle = outcome == LUCKY ? 0.75f : 0.35f;
                float e = easeOutCubic(clamp01(t / settle));
                float offX = (lx - px) * (1 - e), offZ = (lz - pz) * (1 - e);
                if (outcome == LUCKY) {   // 在桩上转着圈晃，越转越小，最后掉进去
                    double ang = t * 13;
                    float r = (float) Math.sqrt(offX * offX + offZ * offZ * Z_DEPTH * Z_DEPTH);
                    offX = r * (float) Math.cos(ang); offZ = r * (float) Math.sin(ang) / Z_DEPTH;
                }
                ringX = px + offX; ringZ = pz + offZ;
                float dropStart = outcome == LUCKY ? 0.55f : 0.1f;
                float d = clamp01((t - dropStart) / 0.4f);
                ringH = endH * (1 - easeOutBounce(d));
                float amp = outcome == LUCKY ? 30 : 16;
                ringTilt = amp * (float) Math.exp(-4 * t) * (float) Math.sin(t * 20);
                if (wonDone) ringAlpha = 0;   // 已经画在木桩上了
                return;
            }
            if (outcome == RIM) {   // 撞到桩上弹开
                float e = easeOutCubic(clamp01(t / 0.55f));
                ringX = lx + dirX * 0.32f * e; ringZ = lz + dirZ * 0.32f * e;
                float bt = clamp01(t / 0.55f);
                ringH = endH * (1 - bt) + 110 * (float) Math.sin(Math.PI * bt);
                if (t > 0.55f) { float b2 = clamp01((t - 0.55f) / 0.25f); ringH = 30 * (float) Math.sin(Math.PI * b2); }
                ringTilt = 40 * (float) Math.sin(t * 16) * (1 - clamp01(t / 0.8f));
                ringAlpha = 1 - clamp01((t - 0.75f) / 0.35f);
                return;
            }
            // 没套中：落在桌上弹两下、往前滑一点、慢慢消失；扔太远就掉到桌子后面
            float e = easeOutCubic(clamp01(t / 0.6f));
            ringX = lx + dirX * 0.1f * e; ringZ = lz + dirZ * 0.1f * e;
            ringH = 50 * Math.abs((float) Math.sin(Math.PI * t / 0.3f)) * (float) Math.exp(-4 * t);
            if (lz > 1.08f) ringH = -160 * easeInCubic(clamp01(t / 0.5f));
            ringTilt = 10 * (float) Math.exp(-4 * t) * (float) Math.sin(t * 18);
            ringAlpha = 1 - clamp01((t - 0.6f) / 0.5f);
        }

        private void drawRing(Canvas c) {
            if (!(state == PLAY || state == PAUSE) || phase == AIM || phase == POWER || phase == DONE) return;
            computeRing();
            if (ringAlpha <= 0.01f) return;
            float k = scale(ringZ);
            float cx = sx(ringX, ringZ), base = sy(ringZ);
            // 影子：越高越淡
            if (ringZ < 1.1f && ringH > -1) {
                float sh = clamp01(1 - ringH / 400);
                float rr = R * 640 * k * (0.6f + 0.4f * sh);
                paint.setColor(Color.argb((int) (90 * sh * ringAlpha), 0, 0, 0));
                rect.set(X(cx - rr), Y(base - rr * 0.3f), X(cx + rr), Y(base + rr * 0.3f));
                c.drawOval(rect, paint);
            }
            drawRingShape(c, cx, base - ringH * k, k, ringFlat, ringTilt, ringColor, (int) (255 * ringAlpha));
        }

        private void drawRingShape(Canvas c, float cx, float cy, float k, float flat, float tilt, int col, int alpha) {
            float rr = R * 640 * k, ry = rr * flat;
            c.save();
            c.rotate(tilt, X(cx), Y(cy));
            rect.set(X(cx - rr), Y(cy - ry), X(cx + rr), Y(cy + ry));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(13 * k * s);
            paint.setColor((col & 0x00FFFFFF) | (alpha << 24));
            c.drawOval(rect, paint);
            paint.setStrokeWidth(4 * k * s);
            paint.setColor(Color.argb(alpha / 2, 255, 255, 255));
            c.drawArc(rect, 200, 120, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawWaitingRing(Canvas c) {
            // 还没扔的圈：在下面中间轻轻晃
            if (phase == AIM || phase == POWER) {
                float bob = (float) Math.sin(time * 3) * 8;
                float x = aimX * 0.3f;
                float k = scale(START_Z);
                float in = easeOutBack(clamp01(phaseT / 0.35f));
                if (phase == POWER) in = 1;
                drawRingShape(c, sx(x, START_Z), sy(START_Z) - START_H * k + bob + (1 - in) * 120, k * (0.7f + 0.3f * in), 0.5f, (float) Math.sin(time * 2) * 6, ringColor, 255);
            }
            // 剩下的圈叠在左下角
            int left = ringsLeft - (phase == AIM || phase == POWER ? 1 : 0);
            for (int i = 0; i < Math.max(0, left); i++) {
                int col = RING_COLS[(ringsPerRound - ringsLeft + 1 + i) % RING_COLS.length];
                float y = 850 - i * 14;
                rect.set(X(70), Y(y - 12), X(190), Y(y + 12));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(9 * s);
                paint.setColor(col);
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void drawAimGuide(Canvas c) {
            float x = aimX;
            float k = 1 + 0.25f * (float) Math.sin(lockPulse * Math.PI);
            // 虚线：从前往后
            paint.setColor(Color.argb(phase == AIM ? 110 : 170, 255, 255, 255));
            for (int i = 0; i < 12; i++) {
                float z0 = -0.08f + i * 0.1f, z1 = z0 + 0.05f;
                float sc = scale(z0);
                c.drawRect(X(sx(x, z0)) - 3 * sc * s, Y(sy(z1)), X(sx(x, z0)) + 3 * sc * s, Y(sy(z0)), paint);
            }
            // 前沿的箭头（定住后会弹一下）
            float ax = sx(x, -0.1f), ay = sy(-0.1f) + 40;
            c.save();
            c.scale(k, k, X(ax), Y(ay));
            paint.setColor(phase == AIM ? Color.rgb(255, 235, 59) : Color.rgb(178, 255, 89));
            path.reset();
            path.moveTo(X(ax), Y(ay - 34));
            path.lineTo(X(ax - 30), Y(ay + 10));
            path.lineTo(X(ax + 30), Y(ay + 10));
            path.close();
            c.drawPath(path, paint);
            c.restore();
            if (phase == POWER) {
                // 落点：一个虚影圈在桌面上前后跑
                float z = powZ, sc = scale(z);
                float rr = R * 640 * sc, ry = rr * 0.38f;
                float px = sx(x, z), py = sy(z);
                rect.set(X(px - rr), Y(py - ry), X(px + rr), Y(py + ry));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * sc * s);
                paint.setColor(Color.argb((int) (170 + 60 * Math.sin(time * 10)), 255, 255, 255));
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(60, 255, 255, 255));
                c.drawOval(rect, paint);
                // 右边的力度条
                float bx = 1490, top = 380, bot = 800;
                paint.setColor(Color.argb(120, 0, 0, 0));
                rect.set(X(bx - 26), Y(top - 10), X(bx + 26), Y(bot + 10));
                c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                float f = clamp01((z + 0.02f) / 1.0f);
                paint.setColor(Color.rgb(255, (int) (235 - 150 * f), 59));
                rect.set(X(bx - 16), Y(bot - (bot - top) * f), X(bx + 16), Y(bot));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                text.setTextSize(28 * s);
                text.setColor(Color.WHITE);
                c.drawText("远", X(bx), Y(top - 22), text);
                c.drawText("近", X(bx), Y(bot + 48), text);
            }
            // 提示字
            text.setTextSize(34 * s);
            text.setColor(Color.WHITE);
            String tip = phase == AIM ? "按 OK 定方向" : "按 OK 扔出去！";
            c.drawText(tip, X(800), Y(890), text);
        }

        private float slotX(int i) { return 1060 + i * 42; }

        private void drawShelfStrip(Canvas c) {
            if (state == TITLE) return;
            // 上方的小架子：这一轮赢到的奖品
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(X(1030), Y(100), X(1570), Y(170));
            c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            paint.setColor(Color.rgb(161, 98, 60));
            rect.set(X(1030), Y(160), X(1570), Y(174));
            c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            for (int i = 0; i < won.size(); i++) {
                boolean flying = false;
                for (Flyer f : flyers) if (f.slot == i && f.t < 0.9f) flying = true;
                if (flying) continue;
                emoji(c, PRIZE[won.get(i)], slotX(i), 132, 38, 255);
            }
        }

        private void drawFlyer(Canvas c, Flyer f) {
            if (f.t >= 0.9f) return;
            // 先弹起来，再飞到架子上
            float up = easeOutBack(clamp01(f.t / 0.3f));
            float mv = easeInOutCubic(clamp01((f.t - 0.3f) / 0.6f));
            float x = f.x0 + (slotX(f.slot) - f.x0) * mv;
            float y = f.y0 - 60 * up + (132 - (f.y0 - 60)) * mv;
            float size = 80 + 40 * up * (1 - mv) - 42 * mv;
            emoji(c, PRIZE[f.prize], x, y, size, 255);
        }

        // ---- 奖品架（收藏）----
        private void drawShelfScreen(Canvas c, int w, int h) {
            int total = 0, kinds = 0;
            for (int n : collection) { total += n; if (n > 0) kinds++; }
            float e = easeOutBack(clamp01(shelfT / 0.4f));
            c.save();
            c.scale(e, e, X(800), Y(110));
            text.setTextSize(70 * s);
            text.setColor(Color.rgb(255, 235, 59));
            c.drawText("我的奖品架", X(800), Y(130), text);
            c.restore();
            text.setTextSize(34 * s);
            text.setColor(Color.WHITE);
            c.drawText("已经收集 " + kinds + " / " + PRIZE.length + " 种，一共 " + total + " 个", X(800), Y(190), text);
            for (int r = 0; r < 3; r++) {
                float y = 330 + r * 190;
                paint.setColor(Color.rgb(161, 98, 60));
                rect.set(X(180), Y(y + 60), X(1420), Y(y + 84));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                paint.setColor(Color.argb(60, 0, 0, 0));
                c.drawRect(X(190), Y(y + 84), X(1410), Y(y + 96), paint);
                for (int i = 0; i < 6; i++) {
                    int idx = r * 6 + i;
                    float x = 290 + i * 204;
                    float k = easeOutBack(clamp01((shelfT - 0.15f - idx * 0.04f) / 0.35f));
                    if (k <= 0) continue;
                    c.save();
                    c.scale(k, k, X(x), Y(y + 60));
                    if (collection[idx] > 0) {
                        float bob = (float) Math.sin(time * 2 + idx) * 4;
                        emoji(c, PRIZE[idx], x, y + bob, 96, 255);
                        text.setTextSize(28 * s);
                        text.setColor(Color.rgb(255, 213, 79));
                        c.drawText(PRIZE_NAME[idx] + " ×" + collection[idx], X(x), Y(y + 128), text);
                    } else {
                        paint.setColor(Color.argb(90, 0, 0, 0));
                        c.drawCircle(X(x), Y(y), 46 * s, paint);
                        text.setTextSize(56 * s);
                        text.setColor(Color.argb(140, 255, 255, 255));
                        c.drawText("?", X(x), Y(y + 20), text);
                        text.setTextSize(24 * s);
                        c.drawText(r == 0 ? "前排" : r == 1 ? "中排" : "后排", X(x), Y(y + 128), text);
                    }
                    c.restore();
                }
            }
            text.setTextSize(34 * s);
            text.setColor(Color.WHITE);
            c.drawText("按 OK 或 返回 回去", X(800), Y(880), text);
        }

        // ---- HUD ----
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
            float size = h * 0.036f, cy = h * 0.06f, left = w * 0.03f, gap = size * 0.6f;
            String a = "第 " + round + " 轮", b = "套中 " + won.size(), d = "剩 " + ringsLeft + " 个圈", e = "最高 " + best;
            float wa = pw("第 88 轮", size), wb = pw("套中 88", size), wd = pw("剩 88 个圈", size), we = pw("最高 88", size);
            float x = left;
            pill(c, x + wa / 2, cy, a, size, Color.WHITE, 1, wa); x += wa + gap;
            pill(c, x + wb / 2, cy, b, size, Color.rgb(178, 255, 89), 1 + 0.08f * (float) Math.sin(gotPulse * Math.PI), wb); x += wb + gap;
            pill(c, x + wd / 2, cy, d, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(ringsPulse * Math.PI), wd); x += wd + gap;
            pill(c, x + we / 2, cy, e, size, Color.rgb(255, 213, 79), 1, we);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, cy + size * 2.0f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.56f, ch = h * 0.6f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 49, 27, 100));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(255, 235, 59);
            if (state == TITLE) {
                title = "套圈圈";
                sub = titleSel == 0 ? "◀　开始套圈　▶" : "◀　我的奖品架　▶";
                l1 = "第一下 OK 定方向，第二下 OK 定远近";
                l2 = "套住木桩就能赢走奖品，越远越稀有！";
                hint = titleSel == 0 ? "按 OK 开始" : "按 OK 去看看";
            } else if (state == PAUSE) {
                title = "暂停"; sub = "套中 " + won.size() + " 个 · 还剩 " + ringsLeft + " 个圈";
                l1 = "◀ 重新开始这一轮　　再按 返回 退出"; hint = "按 OK 继续";
            } else {
                int n = won.size();
                title = n == 0 ? "差一点点！" : "套中 " + n + " 个，真棒！";
                tc = n == 0 ? Color.rgb(255, 204, 128) : Color.rgb(178, 255, 89);
                sub = n == 0 ? "再来一轮吧" : (newRecord ? "新纪录！" : "最高 " + best + " 个");
                l1 = n == 0 ? "看准虚影圈罩住木桩再按 OK" : (newKinds > 0 ? "收集到 " + newKinds + " 种新奖品！" : "奖品都放进奖品架啦");
                hint = "按 OK 下一轮";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.042f);
            c.drawText(sub, cx, y + ch * 0.35f, text);
            if (state == OVER && !won.isEmpty()) {   // 这一轮的奖品排一排
                int n = won.size();
                float gapX = Math.min(70, 560f / n) * s;
                float x0 = cx - (n - 1) * gapX / 2;
                for (int i = 0; i < n; i++) {
                    float k = easeOutBack(clamp01((overT - 0.35f - i * 0.06f) / 0.3f));
                    emo.setTextSize(h * 0.06f * Math.max(0, k));
                    emo.setAlpha(255);
                    c.drawText(PRIZE[won.get(i)], x0 + i * gapX, y + ch * 0.47f, emo);
                }
            }
            text.setTextSize(h * 0.032f);
            text.setColor(Color.argb(225, 255, 255, 255));
            c.drawText(l1, cx, y + ch * (state == OVER ? 0.58f : 0.5f), text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.6f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.72f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.88f, text);
            c.restore();
        }
    }
}
