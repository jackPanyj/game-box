package com.jack.tvpipe;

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
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Random;

/**
 * 接水管：方向键移动选框，OK 把那一节水管顺时针转 90 度。把左边水龙头和右边小花之间的水管接通，水就会流过去浇花。
 * 36 关，从 4×4 到 8×6；每关都是先生成一条一定能接通的路再打乱，所以一定有解。转的次数越少星星越多。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：12 关小棋盘（3×3、4×4），已经转对的水管会打上绿色小勾，进度和星星单独存。
 */
public class PipeActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, FLOW = 3, WIN = 4;
        private static final float SPIN_T = 0.26f;
        private static final int WATER = Color.rgb(41, 160, 246);
        private static final int[] CONFETTI = {Color.rgb(255, 213, 79), Color.rgb(129, 212, 250), Color.rgb(244, 143, 177),
                Color.rgb(165, 214, 167), Color.rgb(206, 147, 216), Color.rgb(255, 171, 145)};

        static final class Bit { float x, y, vx, vy, rot, vr, life, max, size; int color; boolean drop; }

        private final boolean baby = KidCare.baby();
        private final String modeKey = baby ? "_baby" : "";
        private final int levels = baby ? PipeGen.BABY_LEVELS : PipeGen.LEVELS;
        private final SharedPreferences prefs;
        private final Random random = new Random();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newBest;
        private long lastFrame, lastMoveAt;

        private int state = TITLE, level, unlocked, menuSel, cur, turnsUsed, lastStars, connected;
        private PipeGen g;
        private float[] ang, angFrom, spinT, wetA, okA;
        private int[] dist, entry;
        // 缓动：选框、卡片、放水、开花
        private float kx = -1, ky, cardT, winT, time, flowT, flowDur, flowLen, bloom, selX = -1, selY, menuX = -1, turnPulse, solveWait = -1;
        private boolean bloomed;
        private Shader sky, ground;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("pipe", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.max(0, Math.min(levels - 1, prefs.getInt("unlocked" + modeKey, 0)));
            level = Math.max(0, Math.min(unlocked, prefs.getInt("level" + modeKey, 0)));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，步数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 关卡

        private void load(int lv) {
            g = PipeGen.level(lv, baby);
            int cells = g.w * g.h;
            ang = new float[cells]; angFrom = new float[cells]; spinT = new float[cells]; wetA = new float[cells]; okA = new float[cells];
            entry = new int[cells];
            for (int i = 0; i < cells; i++) { ang[i] = angFrom[i] = g.turns[i] * 90f; spinT[i] = 9; }
            dist = g.flow(entry);
            connected = countWet();
            for (int i = 0; i < cells; i++) { wetA[i] = dist[i] >= 0 ? 1 : 0; okA[i] = g.correct(i) ? 1 : 0; }
            cur = g.sy * g.w;
            turnsUsed = 0; bloom = 0; bloomed = false; flowT = 0; solveWait = -1;
            kx = -1;
            newBest = false;
            bits.clear();
        }

        private int countWet() { int k = 0; for (int d : dist) if (d >= 0) k++; return k; }

        private void start(int lv) {
            level = lv;
            load(lv);
            state = PLAY;
            prefs.edit().putInt("level" + modeKey, lv).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void turn(int i) {
            angFrom[i] = displayAngle(i);
            g.turns[i]++;
            ang[i] = g.turns[i] * 90f;
            spinT[i] = 0;
            turnsUsed++;
            turnPulse = 1;
            dist = g.flow(entry);
            int wet = countWet();
            sound(wet > connected ? Sfx.CONNECT : Sfx.TURN);
            connected = wet;
            if (g.solved()) solveWait = SPIN_T + 0.05f;   // 等水管转完再放水
        }

        private float displayAngle(int i) {
            float t = spinT[i];
            if (t >= SPIN_T) return ang[i];
            return angFrom[i] + (ang[i] - angFrom[i]) * easeOutBack(t / SPIN_T);
        }

        private void startFlow() {
            state = FLOW;
            flowT = 0;
            dist = g.flow(entry);
            int end = g.ty * g.w + g.w - 1;
            flowLen = dist[end] + 3;   // 水龙头那一节 + 管子 + 小花那一节
            flowDur = 0.5f + flowLen * 0.14f;
            if (music != null) music.pause();
            sound(Sfx.WATER);
        }

        private int starsFor(int used) {
            int par = g.par;
            if (baby) return used <= par * 2 + 2 ? 3 : 2;
            return used <= par ? 3 : used <= par + Math.max(2, par / 2) ? 2 : 1;
        }

        private void win() {
            state = WIN;
            cardT = 0; winT = 0;
            lastStars = starsFor(turnsUsed);
            SharedPreferences.Editor e = prefs.edit();
            int oldStars = prefs.getInt("stars" + level + modeKey, 0);
            int best = prefs.getInt("best" + level + modeKey, 0);
            newBest = best > 0 && turnsUsed < best;
            if (best == 0 || turnsUsed < best) e.putInt("best" + level + modeKey, turnsUsed);
            if (lastStars > oldStars) e.putInt("stars" + level + modeKey, lastStars);
            if (level + 1 > unlocked && level + 1 < levels) { unlocked = level + 1; e.putInt("unlocked" + modeKey, unlocked); }
            e.apply();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; menuSel = 0; menuX = -1; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; menuSel = 0; menuX = -1;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == FLOW) return false;
            if (state == WIN) { state = TITLE; cardT = 0; selX = -1; load(level); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private static int dirOf(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: return 3;
                default: return -1;
            }
        }

        boolean keyDown(int k, int repeat) {
            int d = dirOf(k);
            if (state == PLAY) {
                if (isOk(k)) {
                    if (solveWait >= 0) return true;   // 已经接通了，等放水
                    if (repeat == 0 || repeat % 4 == 0) turn(cur);   // 按住 OK 会慢慢地一下一下转
                    return true;
                }
                if (d < 0) return false;
                long now = SystemClock.uptimeMillis();
                if (repeat > 0 && now - lastMoveAt < 120) return true;   // 按住方向键连续移动，但不太快
                lastMoveAt = now;
                int x = cur % g.w + PipeGen.DX[d], y = cur / g.w + PipeGen.DY[d];
                if (x < 0 || y < 0 || x >= g.w || y >= g.h) { sound(Sfx.BUMP); return true; }
                cur = y * g.w + x;
                sound(Sfx.MOVE);
                return true;
            }
            if (state == FLOW) return true;
            if (repeat > 0) return true;
            if (isOk(k)) { okCard(); return true; }
            if (d == 0) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true; }
            if (d == 2) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true; }
            if (d == 1 || d == 3) {
                int dx = d == 1 ? 1 : -1;
                if (state == TITLE) {
                    int nl = Math.max(0, Math.min(unlocked, level + dx));
                    if (nl != level) { level = nl; load(level); sound(Sfx.CLICK); } else sound(Sfx.BUMP);
                } else if (state == PAUSE) {
                    menuSel = (menuSel + dx + 3) % 3; sound(Sfx.CLICK);
                }
                return true;
            }
            return false;
        }

        private void okCard() {
            switch (state) {
                case TITLE: start(level); break;
                case PAUSE:
                    if (menuSel == 0) { state = PLAY; lastFrame = 0; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }
                    else if (menuSel == 1) start(level);
                    else { state = TITLE; cardT = 0; selX = -1; load(level); sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (cardT < 0.3f) break;
                    if (level + 1 < levels) start(level + 1);
                    else { state = TITLE; cardT = 0; selX = -1; level = 0; load(0); sound(Sfx.CLICK); }
                    break;
            }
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
            winT += dt;
            turnPulse = Math.max(0, turnPulse - dt * 4);
            int cells = g.w * g.h;
            for (int i = 0; i < cells; i++) {
                spinT[i] += dt;
                float wt = dist[i] >= 0 && spinT[i] > SPIN_T * 0.6f ? 1 : 0;
                wetA[i] += (wt - wetA[i]) * Math.min(1, dt * 8);
                float ot = g.correct(i) && spinT[i] > SPIN_T ? 1 : 0;
                okA[i] += (ot - okA[i]) * Math.min(1, dt * 10);
            }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += (b.drop ? 900 : 420) * dt; b.vx *= 1 - dt * 0.8f; b.rot += b.vr * dt;
                if (b.life <= 0) { bits.remove(i); bitPool.add(b); }
            }
            // 选框缓动滑到当前格
            float cs = cs(), tx = bx() + (cur % g.w) * cs, ty = by() + (cur / g.w) * cs;
            if (kx < 0) { kx = tx; ky = ty; }
            float f = Math.min(1, dt * 16);
            kx += (tx - kx) * f; ky += (ty - ky) * f;
            if (state == PLAY && solveWait >= 0) {
                solveWait -= dt;
                if (solveWait < 0) startFlow();
            }
            if (state == FLOW) {
                flowT += dt;
                if (flowT >= flowDur && !bloomed) {   // 水到了小花：开花！
                    bloomed = true;
                    sound(Sfx.BLOOM);
                    float fx = flowerX(), fy = rowY(g.ty) - 70;
                    for (int i = 0; i < 46; i++) {
                        Bit b = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
                        double a = random.nextFloat() * Math.PI * 2;
                        float sp = 180 + random.nextFloat() * 380;
                        b.x = fx; b.y = fy; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 260;
                        b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 600;
                        b.max = b.life = 1.2f + random.nextFloat() * 0.8f; b.size = 10 + random.nextFloat() * 8;
                        b.color = CONFETTI[i % CONFETTI.length]; b.drop = false;
                        bits.add(b);
                    }
                }
                if (bloomed) bloom = Math.min(1, bloom + dt / 0.7f);
                if (bloomed && flowT > flowDur + 1.3f) { win(); sound(Sfx.WIN); }
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private float cs() { return Math.min(Math.min(1120f / g.w, 700f / g.h), 170f); }
        private float bx() { return (W - cs() * g.w) / 2; }
        private float by() { return 128 + (720 - cs() * g.h) / 2; }
        private float rowY(int r) { return by() + (r + 0.5f) * cs(); }
        private float tapX() { return bx() - 120; }
        private float flowerX() { return bx() + cs() * g.w + 110; }

        /** 水流到了哪里：-1 → 水龙头那一节，0..n → 管子，最后一节到小花。 */
        private float flowPos() {
            if (state == WIN) return flowLen;
            if (state != FLOW) return -9;
            return -1 + flowLen * easeInOutCubic(clamp01(flowT / flowDur));
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, h, Color.rgb(178, 235, 242), Color.rgb(232, 245, 233), Shader.TileMode.CLAMP);
                ground = new LinearGradient(0, Y(760), 0, h, Color.rgb(139, 195, 74), Color.rgb(85, 139, 47), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(ground);
            c.drawRect(0, Y(790), w, h, paint);
            paint.setShader(null);
            for (int i = 0; i < 3; i++) {   // 慢慢飘的云
                float cx = ((i * 560 + time * (12 + i * 4)) % 2000) - 200, cy = 60 + i % 2 * 40;
                paint.setColor(Color.argb(200, 255, 255, 255));
                c.drawCircle(X(cx), Y(cy), 26 * s, paint);
                c.drawCircle(X(cx + 32), Y(cy - 12), 34 * s, paint);
                c.drawCircle(X(cx + 68), Y(cy), 26 * s, paint);
            }

            float cs = cs(), bx = bx(), by = by();
            // 底板
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(bx - 16), Y(by - 8), X(bx + cs * g.w + 16), Y(by + cs * g.h + 24));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            paint.setColor(Color.rgb(141, 110, 99));
            rect.set(X(bx - 16), Y(by - 16), X(bx + cs * g.w + 16), Y(by + cs * g.h + 16));
            c.drawRoundRect(rect, 26 * s, 26 * s, paint);

            drawTap(c);
            drawFlower(c);
            float fp = flowPos();
            for (int i = 0; i < g.w * g.h; i++) drawTile(c, i, bx + (i % g.w) * cs, by + (i / g.w) * cs, cs, fp);
            if (state == PLAY || state == PAUSE) drawCursor(c, cs);

            for (Bit b : bits) {
                int a = (int) (255 * clamp01(b.life / b.max * 2f));
                paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                if (b.drop) { c.drawCircle(X(b.x), Y(b.y), b.size / 2 * s, paint); continue; }
                c.save();
                c.translate(X(b.x), Y(b.y));
                c.rotate(b.rot);
                rect.set(-b.size * s / 2, -b.size * s / 3, b.size * s / 2, b.size * s / 3);
                c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                c.restore();
            }
            drawHud(c);
            if (state == TITLE || state == PAUSE || state == WIN) drawCard(c, w, h);
        }

        private void drawTile(Canvas c, int i, float l, float t, float cs, float fp) {
            float pad = cs * 0.04f;
            boolean light = ((i % g.w) + (i / g.w)) % 2 == 0;
            paint.setColor(light ? Color.rgb(239, 222, 186) : Color.rgb(230, 210, 170));
            rect.set(X(l + pad), Y(t + pad), X(l + cs - pad), Y(t + cs - pad));
            c.drawRoundRect(rect, cs * 0.12f * s, cs * 0.12f * s, paint);
            float cx = l + cs / 2, cy = t + cs / 2, half = cs / 2;
            // 宝宝模式：转对的水管底下一圈淡绿
            if (baby && okA[i] > 0.02f) {
                paint.setColor(Color.argb((int) (90 * okA[i]), 129, 199, 132));
                c.drawRoundRect(rect, cs * 0.12f * s, cs * 0.12f * s, paint);
            }
            float a = displayAngle(i);
            float sk = spinT[i] < SPIN_T ? 1 - 0.08f * (float) Math.sin(spinT[i] / SPIN_T * Math.PI) : 1;   // 转的时候稍微缩一下
            c.save();
            c.rotate(a, X(cx), Y(cy));
            c.scale(sk, sk, X(cx), Y(cy));
            int m = g.base[i];
            // 管子外壳
            line.setStrokeWidth(cs * 0.34f * s);
            line.setColor(Color.rgb(84, 110, 122));
            for (int d = 0; d < 4; d++) if ((m & PipeGen.BIT[d]) != 0) c.drawLine(X(cx), Y(cy), X(cx + PipeGen.DX[d] * half), Y(cy + PipeGen.DY[d] * half), line);
            // 管子里面：通到水龙头的变成浅蓝
            int inner = blend(Color.rgb(176, 190, 197), Color.rgb(179, 229, 252), wetA[i]);
            line.setStrokeWidth(cs * 0.22f * s);
            line.setColor(inner);
            line.setStrokeCap(Paint.Cap.BUTT);
            for (int d = 0; d < 4; d++) if ((m & PipeGen.BIT[d]) != 0) c.drawLine(X(cx), Y(cy), X(cx + PipeGen.DX[d] * half), Y(cy + PipeGen.DY[d] * half), line);
            line.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Color.rgb(84, 110, 122));
            c.drawCircle(X(cx), Y(cy), cs * 0.2f * s, paint);
            paint.setColor(inner);
            c.drawCircle(X(cx), Y(cy), cs * 0.12f * s, paint);
            // 管口的箍
            paint.setColor(Color.rgb(69, 90, 100));
            for (int d = 0; d < 4; d++) {
                if ((m & PipeGen.BIT[d]) == 0) continue;
                float ex = cx + PipeGen.DX[d] * (half - cs * 0.06f), ey = cy + PipeGen.DY[d] * (half - cs * 0.06f);
                float hw = PipeGen.DX[d] != 0 ? cs * 0.05f : cs * 0.2f, hh = PipeGen.DX[d] != 0 ? cs * 0.2f : cs * 0.05f;
                rect.set(X(ex - hw), Y(ey - hh), X(ex + hw), Y(ey + hh));
                c.drawRoundRect(rect, 4 * s, 4 * s, paint);
            }
            c.restore();
            // 放水：水从进口流到中间，再从中间流向其它出口（用世界方向画，这时水管都不转了）
            if (fp > -5 && dist[i] >= 0) {
                float f = clamp01(fp - dist[i]);
                if (f > 0) {
                    int mm = g.mask(i);
                    int en = entry[i];
                    line.setStrokeWidth(cs * 0.14f * s);
                    line.setColor(WATER);
                    float l1 = Math.min(1, f * 2) * half;
                    c.drawLine(X(cx + PipeGen.DX[en] * half), Y(cy + PipeGen.DY[en] * half),
                            X(cx + PipeGen.DX[en] * (half - l1)), Y(cy + PipeGen.DY[en] * (half - l1)), line);
                    float l2 = Math.max(0, f * 2 - 1) * half;
                    if (l2 > 0) for (int d = 0; d < 4; d++) {
                        if (d == en || (mm & PipeGen.BIT[d]) == 0) continue;
                        c.drawLine(X(cx), Y(cy), X(cx + PipeGen.DX[d] * l2), Y(cy + PipeGen.DY[d] * l2), line);
                    }
                    // 水面上一闪一闪的高光
                    paint.setColor(Color.argb((int) (120 + 80 * Math.sin(time * 8 + i)), 255, 255, 255));
                    c.drawCircle(X(cx), Y(cy), cs * 0.04f * s * f, paint);
                }
            }
            // 宝宝模式：转对了打一个绿色小勾
            if (baby && okA[i] > 0.02f) {
                float k = easeOutBack(okA[i]);
                float bx = l + cs * 0.8f, byy = t + cs * 0.2f, r = cs * 0.11f * k;
                paint.setColor(Color.rgb(67, 160, 71));
                c.drawCircle(X(bx), Y(byy), r * s, paint);
                line.setStrokeWidth(cs * 0.035f * s);
                line.setColor(Color.WHITE);
                path.reset();
                path.moveTo(X(bx - r * 0.5f), Y(byy));
                path.lineTo(X(bx - r * 0.1f), Y(byy + r * 0.4f));
                path.lineTo(X(bx + r * 0.55f), Y(byy - r * 0.4f));
                c.drawPath(path, line);
            }
        }

        private static int blend(int a, int b, float t) {
            t = clamp01(t);
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private void drawTap(Canvas c) {
            float y = rowY(g.sy), x = tapX(), bx = bx();
            // 连到棋盘的短管子
            line.setStrokeWidth(cs() * 0.34f * s);
            line.setColor(Color.rgb(84, 110, 122));
            c.drawLine(X(x + 40), Y(y), X(bx), Y(y), line);
            line.setStrokeWidth(cs() * 0.22f * s);
            line.setColor(Color.rgb(179, 229, 252));
            line.setStrokeCap(Paint.Cap.BUTT);
            c.drawLine(X(x + 40), Y(y), X(bx), Y(y), line);
            line.setStrokeCap(Paint.Cap.ROUND);
            float f = clamp01(flowPos() + 1);
            if (f > 0) {
                line.setStrokeWidth(cs() * 0.14f * s);
                line.setColor(WATER);
                c.drawLine(X(x + 40), Y(y), X(x + 40 + (bx - x - 40) * f), Y(y), line);
            }
            // 水箱
            paint.setColor(Color.rgb(2, 136, 209));
            rect.set(X(x - 64), Y(y - 70), X(x + 44), Y(y + 54));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setColor(Color.rgb(129, 212, 250));
            float wave = (float) Math.sin(time * 3) * 4;
            rect.set(X(x - 54), Y(y - 30 + wave), X(x + 34), Y(y + 44));
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            emoji.setTextSize(40 * s);
            c.drawText("💧", X(x - 10), Y(y - 26), emoji);
            // 龙头把手
            paint.setColor(Color.rgb(239, 83, 80));
            c.save();
            c.rotate(state == FLOW || state == WIN ? 90 * easeOutBack(clamp01(flowT / 0.4f)) : 0, X(x - 10), Y(y - 82));
            rect.set(X(x - 44), Y(y - 92), X(x + 24), Y(y - 72));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            c.restore();
            paint.setColor(Color.rgb(198, 40, 40));
            c.drawCircle(X(x - 10), Y(y - 82), 10 * s, paint);
        }

        private void drawFlower(Canvas c) {
            float y = rowY(g.ty), x = flowerX(), right = bx() + cs() * g.w;
            line.setStrokeWidth(cs() * 0.34f * s);
            line.setColor(Color.rgb(84, 110, 122));
            c.drawLine(X(right), Y(y), X(x - 30), Y(y), line);
            line.setStrokeWidth(cs() * 0.22f * s);
            line.setColor(Color.rgb(179, 229, 252));
            line.setStrokeCap(Paint.Cap.BUTT);
            c.drawLine(X(right), Y(y), X(x - 30), Y(y), line);
            line.setStrokeCap(Paint.Cap.ROUND);
            int end = g.ty * g.w + g.w - 1;
            float f = clamp01(flowPos() - dist[end] - 1);
            if (f > 0 && dist[end] >= 0) {
                line.setStrokeWidth(cs() * 0.14f * s);
                line.setColor(WATER);
                c.drawLine(X(right), Y(y), X(right + (x - 30 - right) * f), Y(y), line);
            }
            // 花盆
            paint.setColor(Color.rgb(216, 112, 72));
            path.reset();
            path.moveTo(X(x - 52), Y(y - 10)); path.lineTo(X(x + 52), Y(y - 10)); path.lineTo(X(x + 38), Y(y + 64)); path.lineTo(X(x - 38), Y(y + 64)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(191, 90, 54));
            rect.set(X(x - 58), Y(y - 22), X(x + 58), Y(y - 2));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            // 花茎：没水时弯着腰，浇到水慢慢直起来
            float droop = 1 - easeOutCubic(bloom);
            float sway = (float) Math.sin(time * 2) * 3 * (1 - droop);
            c.save();
            c.rotate(-28 * droop + sway, X(x), Y(y - 20));
            line.setStrokeWidth(8 * s);
            line.setColor(Color.rgb(67, 160, 71));
            c.drawLine(X(x), Y(y - 20), X(x), Y(y - 120), line);
            paint.setColor(Color.rgb(102, 187, 106));
            rect.set(X(x), Y(y - 78), X(x + 40), Y(y - 58));
            c.drawOval(rect, paint);
            rect.set(X(x - 40), Y(y - 62), X(x), Y(y - 42));
            c.drawOval(rect, paint);
            // 花朵
            float hx = x, hy = y - 136;
            float open = easeOutBack(bloom);
            float pr = 16 + 20 * open;
            int petal = blend(Color.rgb(206, 147, 216), Color.rgb(255, 128, 171), bloom);
            paint.setColor(petal);
            for (int k = 0; k < 6; k++) {
                double aa = k * Math.PI / 3 + time * 0.3 * bloom;
                float px = hx + (float) Math.cos(aa) * pr * 0.9f, py = hy + (float) Math.sin(aa) * pr * 0.9f;
                c.drawCircle(X(px), Y(py), (10 + 10 * open) * s, paint);
            }
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(hx), Y(hy), (14 + 6 * open) * s, paint);
            // 小脸：渴的时候眯着眼，开花了笑
            paint.setColor(Color.rgb(93, 64, 55));
            line.setStrokeWidth(3 * s);
            line.setColor(Color.rgb(93, 64, 55));
            if (bloom > 0.5f) {
                c.drawCircle(X(hx - 6), Y(hy - 3), 2.6f * s, paint);
                c.drawCircle(X(hx + 6), Y(hy - 3), 2.6f * s, paint);
                rect.set(X(hx - 7), Y(hy - 2), X(hx + 7), Y(hy + 8));
                c.drawArc(rect, 20, 140, false, line);
            } else {
                c.drawLine(X(hx - 9), Y(hy - 3), X(hx - 3), Y(hy - 3), line);
                c.drawLine(X(hx + 3), Y(hy - 3), X(hx + 9), Y(hy - 3), line);
                c.drawLine(X(hx - 4), Y(hy + 6), X(hx + 4), Y(hy + 6), line);
            }
            c.restore();
            if (bloom <= 0 && (state == PLAY || state == TITLE)) {   // 渴了：头上冒一个小水滴
                float bob = (float) Math.sin(time * 3) * 6;
                emoji.setTextSize(30 * s);
                c.drawText("💧", X(x + 44), Y(y - 160 + bob), emoji);
            }
        }

        private void drawCursor(Canvas c, float cs) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(time * 5);
            line.setStrokeWidth(7 * s);
            line.setColor(Color.argb((int) (170 + 85 * pulse), 255, 145, 0));
            line.setStrokeCap(Paint.Cap.ROUND);
            rect.set(X(kx + 4), Y(ky + 4), X(kx + cs - 4), Y(ky + cs - 4));
            c.drawRoundRect(rect, cs * 0.14f * s, cs * 0.14f * s, line);
        }

        private void pill(Canvas c, float lx, float cy, String str, float size, int fg, float pw, float k) {
            text.setTextSize(size * s);
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, X(lx + pw / 2), Y(cy));
            paint.setColor(Color.argb(110, 0, 0, 0));
            rect.set(X(lx), Y(cy - ph / 2), X(lx + pw), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变了也不左右晃
            c.drawText(str, X(lx + size * 0.7f), Y(cy + size * 0.36f), text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s + size * 1.4f; }

        private void drawHud(Canvas c) {
            float size = 32, cy = 50, x = 60;
            String a = "第 " + (level + 1) + " 关 · " + g.w + "×" + g.h;
            float wa = pw("第 88 关 · 8×8", size);
            pill(c, x, cy, a, size, Color.rgb(255, 224, 130), wa, 1);
            x += wa + 16;
            String t = "转了 " + turnsUsed + " 下";
            float wt = pw("转了 888 下", size);
            pill(c, x, cy, t, size, Color.WHITE, wt, 1 + 0.06f * (float) Math.sin(turnPulse * Math.PI));
            x += wt + 16;
            String p = "⭐ " + g.par + " 下以内";
            float wp = pw("⭐ 88 下以内", size);
            pill(c, x, cy, p, size, Color.rgb(255, 241, 118), wp, 1);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size);
                pill(c, W - 60 - wb, cy, bs, size, Color.rgb(255, 205, 210), wb, 1);
            }
            if (state == PLAY) {
                text.setTextSize(26 * s);
                text.setColor(Color.argb(200, 40, 70, 40));
                c.drawText("方向键 移动　OK 转水管　把水龙头和小花接起来", X(W / 2), Y(886), text);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = cardT;
            paint.setColor(Color.argb((int) ((state == WIN ? 80 : 130) * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 1040, ch = 600, cx = W / 2, cy = 480;
            c.save();
            c.translate(0, (1 - e) * 110 * s);   // 从下面带一点回弹地升上来
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(240, 33, 66, 60));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            float top = cy - ch / 2;
            String title, hint;
            switch (state) {
                case TITLE: title = "接水管"; hint = "◀ ▶ 选关　按 OK 开始"; break;
                case PAUSE: title = "休息一下"; hint = "◀ ▶ 选择　OK 确定　再按 返回 退出"; break;
                default: title = level + 1 < levels ? "浇到小花啦！🌸" : "全部通关！🎉";
                    hint = level + 1 < levels ? "按 OK 下一关　返回 选关" : "按 OK 回到第一关"; break;
            }
            text.setColor(Color.rgb(255, 224, 130));
            text.setTextSize(70 * s);
            c.drawText(title, X(cx), Y(top + 100), text);

            if (state == TITLE) {
                int perRow = baby ? 6 : 12, rows = (levels + perRow - 1) / perRow;
                float tw = baby ? 120 : 76, th = baby ? 96 : 72, gap = 8;
                float x0 = cx - (perRow * tw + (perRow - 1) * gap) / 2, y0 = top + 140;
                float stx = x0 + (level % perRow) * (tw + gap), sty = y0 + (level / perRow) * (th + gap);
                if (selX < 0) { selX = stx; selY = sty; }
                selX += (stx - selX) * 0.25f; selY += (sty - selY) * 0.25f;   // 白色选框缓动滑过去
                paint.setColor(Color.WHITE);
                rect.set(X(selX - 5), Y(selY - 5), X(selX + tw + 5), Y(selY + th + 5));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                for (int i = 0; i < levels; i++) {
                    float lx = x0 + (i % perRow) * (tw + gap), ly = y0 + (i / perRow) * (th + gap);
                    boolean open = i <= unlocked, sel = i == level;
                    if (!sel) {
                        paint.setColor(open ? Color.argb(70, 255, 255, 255) : Color.argb(28, 255, 255, 255));
                        rect.set(X(lx), Y(ly), X(lx + tw), Y(ly + th));
                        c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                    }
                    if (open) {
                        int st = prefs.getInt("stars" + i + modeKey, 0);
                        text.setTextSize(th * 0.4f * s);
                        text.setColor(sel ? Color.rgb(33, 66, 60) : Color.WHITE);
                        c.drawText(String.valueOf(i + 1), X(lx + tw / 2), Y(ly + th * (st > 0 ? 0.5f : 0.64f)), text);
                        if (st > 0) {
                            emoji.setTextSize(th * 0.2f * s);
                            c.drawText(starStr(st), X(lx + tw / 2), Y(ly + th * 0.85f), emoji);
                        }
                    } else {
                        emoji.setTextSize(th * 0.36f * s);
                        c.drawText("🔒", X(lx + tw / 2), Y(ly + th * 0.62f), emoji);
                    }
                }
                text.setTextSize(30 * s);
                text.setColor(Color.argb(230, 255, 255, 255));
                int best = prefs.getInt("best" + level + modeKey, 0);
                c.drawText("第 " + (level + 1) + " 关　" + g.w + "×" + g.h + "　转 " + g.par + " 下以内拿三颗星" + (best > 0 ? "　最好 " + best + " 下" : ""),
                        X(cx), Y(y0 + rows * (th + gap) + 44), text);
            } else if (state == PAUSE) {
                String[] items = {"继续", "重玩本关", "选关"};
                float iw = 230, ih = 80, gap = 20, total = 3 * iw + 2 * gap, x0 = cx - total / 2, y0 = top + 170;
                float tx = x0 + menuSel * (iw + gap);
                if (menuX < 0) menuX = tx;
                menuX += (tx - menuX) * 0.25f;   // 黄色高亮缓动滑过去
                for (int i = 0; i < 3; i++) {
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(X(x0 + i * (iw + gap)), Y(y0), X(x0 + i * (iw + gap) + iw), Y(y0 + ih));
                    c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                }
                paint.setColor(Color.rgb(255, 224, 130));
                rect.set(X(menuX), Y(y0), X(menuX + iw), Y(y0 + ih));
                c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                for (int i = 0; i < 3; i++) {
                    text.setTextSize(34 * s);
                    text.setColor(i == menuSel ? Color.rgb(33, 66, 60) : Color.WHITE);
                    c.drawText(items[i], X(x0 + i * (iw + gap) + iw / 2), Y(y0 + 52), text);
                }
                text.setTextSize(30 * s);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("已经转了 " + turnsUsed + " 下，三颗星要 " + g.par + " 下以内", X(cx), Y(top + 330), text);
            } else {
                for (int i = 0; i < 3; i++) {   // 星星一颗一颗弹出来
                    float sp = (winT - 0.3f - i * 0.2f) / 0.35f;
                    if (sp <= 0) continue;
                    float sk = easeOutBack(Math.min(1, sp));
                    float sx = cx + (i - 1) * 90, sy = top + 210;
                    c.save();
                    c.scale(sk, sk, X(sx), Y(sy - 24));
                    emoji.setTextSize(66 * s);
                    c.drawText(i < lastStars ? "⭐" : "☆", X(sx), Y(sy), emoji);
                    c.restore();
                }
                text.setTextSize(36 * s);
                text.setColor(Color.argb(235, 255, 255, 255));
                c.drawText("转了 " + turnsUsed + " 下，目标 " + g.par + " 下" + (newBest ? "　新纪录！" : ""), X(cx), Y(top + 300), text);
                if (lastStars < 3) {
                    text.setTextSize(28 * s);
                    text.setColor(Color.argb(170, 255, 255, 255));
                    c.drawText("少转几下，就能拿三颗星", X(cx), Y(top + 352), text);
                }
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), X(cx), Y(top + 480), text);
            text.setColor(Color.WHITE);
            text.setTextSize(38 * s);
            c.drawText(hint, X(cx), Y(top + 555), text);
            c.restore();
        }

        private static String starStr(int k) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 3; i++) sb.append(i < k ? "⭐" : "☆");
            return sb.toString();
        }
    }
}
