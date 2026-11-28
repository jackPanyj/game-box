package com.jack.tvmole;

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
 * 打地鼠：方向键移动锤子，OK 敲。60 秒里尽量多得分。
 * 普通地鼠 +10，金地鼠 +50 还加 3 秒，戴头盔的要敲两下，小兔子别敲（-20）。连续敲中有连击加成。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：90 秒、地鼠露头更久、没有头盔地鼠、小兔子少且敲到不扣分，最高分单独记。
 */
public class MoleActivity extends Activity {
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
        private static final float W = 1600, H = 900, GAME_TIME = 60;
        private static final float[] HX = {520, 800, 1080}, HY = {350, 565, 785}, HS = {0.8f, 0.92f, 1.04f};
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int NONE = 0, MOLE = 1, HELMET = 2, GOLD = 3, BUNNY = 4;
        private static final int IDLE = 0, RISE = 1, UP = 2, FALL = 3, HIT = 4;
        private static final float RISE_T = 0.22f, FALL_T = 0.22f, HIT_T = 0.6f;

        static final class Hole { int kind, phase; float t, upTime; boolean helmet; }
        static final class Helmet { float x, y, vx, vy, rot, vr, life, k; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Hole[] holes = new Hole[9];
        private final ArrayList<Helmet> helmets = new ArrayList<>();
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
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        // 宝宝模式：90 秒、地鼠露头更久、没有头盔地鼠、小兔子少（敲到只提醒不扣分）、变快得慢，最高分单独记
        private final boolean baby = KidCare.baby();
        private final float gameTime = baby ? 90 : GAME_TIME;
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE, score, best, combo, bestCombo, hits, swings, cur = 4, lastTick;
        private float timeLeft = gameTime, elapsed, spawnT, time;
        private float hx = HX[1], hy = HY[1], swingT = 9;
        private float shake, cardT, scorePulse, timePulse, comboPulse, shownScore;
        private Shader sky, grass;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("mole", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，分数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 9; i++) holes[i] = new Hole();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            for (Hole o : holes) { o.kind = NONE; o.phase = IDLE; o.t = 0; }
            helmets.clear(); bits.clear(); pops.clear();
            score = 0; combo = 0; bestCombo = 0; hits = 0; swings = 0; shownScore = 0;
            timeLeft = gameTime; elapsed = 0; spawnT = 0.6f; lastTick = 11; newRecord = false;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void gameOver() {
            state = OVER;
            cardT = -0.3f;
            for (Hole o : holes) if (o.phase == RISE || o.phase == UP) { o.phase = FALL; o.t = 0; }
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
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
            if (state == OVER) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isOk(k)) { if (repeat == 0) whack(cur); return true; }
                if (k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_9) {   // 数字键直接敲对应的洞（手机键盘排列）
                    if (repeat == 0) { cur = k - KeyEvent.KEYCODE_1; whack(cur); }
                    return true;
                }
                int r = cur / 3, c = cur % 3;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: r = Math.max(0, r - 1); break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = Math.min(2, r + 1); break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(2, c + 1); break;
                    default: return false;
                }
                if (r * 3 + c != cur) { cur = r * 3 + c; sound(Sfx.MOVE); }
                return true;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.3f)) newGame();
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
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
                    if (state == PAUSE) newGame();
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
            }
            return false;
        }

        private float height(Hole o) {
            switch (o.phase) {
                case RISE: return easeOutBack(Math.min(1, o.t / RISE_T));
                case UP: return 1;
                case FALL: return 1 - easeInCubic(Math.min(1, o.t / FALL_T));
                case HIT: return o.t < 0.35f ? 1 : 1 - easeInCubic(Math.min(1, (o.t - 0.35f) / (HIT_T - 0.35f)));
                default: return 0;
            }
        }

        private void whack(int i) {
            swingT = 0; swings++;
            Hole o = holes[i];
            float k = HS[i / 3], x = HX[i % 3], y = HY[i / 3];
            boolean can = (o.phase == RISE || o.phase == UP || o.phase == FALL) && height(o) > 0.35f;
            if (!can) {
                sound(Sfx.MISS);
                dirt(x, y, k);
                return;
            }
            float topY = y - 135 * k;
            if (o.kind == BUNNY && baby) {   // 宝宝模式：敲到小兔子只轻轻提醒，不扣分、不断连击
                o.phase = HIT; o.t = 0;
                pop(x, topY - 60, "是小兔子哦 🐰", Color.rgb(248, 187, 208), 44);
                sound(Sfx.BUNNY);
                return;
            }
            if (o.kind == BUNNY) {
                o.phase = HIT; o.t = 0;
                score = Math.max(0, score - 20); combo = 0;
                shake = 0.2f;
                pop(x, topY - 40, "-20", Color.rgb(255, 82, 82), 54);
                pop(x, topY - 100, "别敲小兔子！", Color.WHITE, 40);
                sound(Sfx.BUNNY);
                return;
            }
            if (o.kind == HELMET && o.helmet) {   // 第一下：头盔飞走
                o.helmet = false;
                o.phase = UP; o.t = 0; o.upTime = 0.9f;
                Helmet hm = new Helmet();
                hm.x = x; hm.y = topY + 10 * k; hm.k = k;
                hm.vx = (random.nextBoolean() ? 1 : -1) * (260 + random.nextFloat() * 160); hm.vy = -900;
                hm.vr = hm.vx > 0 ? 540 : -540; hm.life = 1.2f;
                helmets.add(hm);
                sparks(x, topY, 10, Color.rgb(255, 241, 118));
                pop(x, topY - 60, "再敲一下！", Color.rgb(255, 213, 79), 40);
                shake = 0.12f;
                sound(Sfx.CLANG);
                return;
            }
            o.phase = HIT; o.t = 0;
            hits++; combo++;
            bestCombo = Math.max(bestCombo, combo);
            int mult = combo >= 10 ? 3 : combo >= 5 ? 2 : 1;
            int base = o.kind == GOLD ? 50 : o.kind == HELMET ? 20 : 10;
            score += base * mult;
            scorePulse = 1;
            shake = 0.15f;
            pop(x, topY - 40, "+" + base * mult + (mult > 1 ? " ×" + mult : ""), o.kind == GOLD ? Color.rgb(255, 213, 79) : Color.rgb(178, 255, 89), 54);
            sparks(x, topY, o.kind == GOLD ? 22 : 12, o.kind == GOLD ? Color.rgb(255, 213, 79) : Color.rgb(255, 241, 118));
            if (o.kind == GOLD) {
                timeLeft += 3;
                pop(x, topY - 105, "+3 秒", Color.rgb(129, 212, 250), 42);
                sound(Sfx.GOLD);
            } else sound(Sfx.HIT);
            if (combo % 5 == 0) {
                comboPulse = 1;
                pop(W / 2, 250, combo + " 连击！", Color.rgb(255, 167, 38), 70);
                sound(Sfx.COMBO);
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
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 1400 * dt; if (b.life <= 0) it.remove();
            }
            for (Iterator<Helmet> it = helmets.iterator(); it.hasNext(); ) {
                Helmet hm = it.next(); hm.life -= dt; hm.x += hm.vx * dt; hm.y += hm.vy * dt; hm.vy += 2200 * dt; hm.rot += hm.vr * dt;
                if (hm.life <= 0) it.remove();
            }
            shake = Math.max(0, shake - dt);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            timePulse = Math.max(0, timePulse - dt * 3);
            comboPulse = Math.max(0, comboPulse - dt * 3);
            cardT = Math.min(1, cardT + dt / 0.4f);
            swingT += dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            // 锤子缓动跟到当前的洞
            hx += (HX[cur % 3] - hx) * Math.min(1, dt * 18);
            hy += (HY[cur / 3] - hy) * Math.min(1, dt * 18);

            if (state == PAUSE) return;
            for (Hole o : holes) {
                if (o.phase == IDLE) continue;
                o.t += dt;
                switch (o.phase) {
                    case RISE: if (o.t >= RISE_T) { o.phase = UP; o.t = 0; } break;
                    case UP: if (o.t >= o.upTime) { o.phase = FALL; o.t = 0; } break;
                    case FALL:
                        if (o.t >= FALL_T) {
                            if (state == PLAY && o.kind != BUNNY && combo > 0) combo = 0;   // 让地鼠溜了：连击断掉
                            o.phase = IDLE; o.kind = NONE;
                        }
                        break;
                    case HIT: if (o.t >= HIT_T) { o.phase = IDLE; o.kind = NONE; } break;
                }
            }
            if (state == TITLE) {   // 开始画面：地鼠随便冒冒头
                spawnT -= dt;
                if (spawnT <= 0) { spawnT = 0.9f; spawn(1.0f); }
                return;
            }
            if (state != PLAY) return;

            elapsed += dt;
            timeLeft -= dt;
            int sec = (int) Math.ceil(timeLeft);
            if (sec <= 10 && sec < lastTick && sec > 0) { lastTick = sec; timePulse = 1; sound(Sfx.TICK); if (musicOn && music != null) music.setSpeed(1.12f); }
            if (sec > 10) lastTick = 11;
            if (timeLeft <= 0) { timeLeft = 0; gameOver(); return; }

            spawnT -= dt;
            int active = 0;
            for (Hole o : holes) if (o.phase != IDLE) active++;
            if (baby) {   // 宝宝模式：最多同时 2 只，间隔长、露头久，变快得很慢
                int maxActive = Math.min(2, 1 + (int) (elapsed / 30));
                if (spawnT <= 0 && active < maxActive) {
                    spawnT = Math.max(0.75f, 1.2f - elapsed * 0.004f) * (0.7f + random.nextFloat() * 0.6f);
                    spawn(Math.max(1.4f, 2.2f - elapsed * 0.006f));
                }
                return;
            }
            int maxActive = Math.min(3, 1 + (int) (elapsed / 16));
            if (spawnT <= 0 && active < maxActive) {
                spawnT = Math.max(0.4f, 0.95f - elapsed * 0.01f) * (0.7f + random.nextFloat() * 0.6f);
                spawn(Math.max(0.65f, 1.35f - elapsed * 0.011f));
            }
        }

        private void spawn(float upTime) {
            int free = 0;
            for (Hole o : holes) if (o.phase == IDLE) free++;
            if (free == 0) return;
            int pick = random.nextInt(free);
            for (Hole o : holes) {
                if (o.phase != IDLE) continue;
                if (pick-- > 0) continue;
                float r = random.nextFloat();
                boolean title = state == TITLE;
                if (baby) {   // 宝宝模式：没有头盔地鼠，小兔子只有 6%
                    o.kind = r < 0.1f ? GOLD : r < 0.16f && (title || elapsed > 4) ? BUNNY : MOLE;
                } else if (r < 0.08f) o.kind = GOLD;
                else if (r < 0.22f && (title || elapsed > 8)) o.kind = HELMET;
                else if (r < 0.34f && (title || elapsed > 4)) o.kind = BUNNY;
                else o.kind = MOLE;
                o.helmet = o.kind == HELMET;
                o.upTime = upTime * (o.kind == GOLD ? 0.6f : o.kind == BUNNY ? 1.15f : o.kind == HELMET ? 1.3f : 1f);
                o.phase = RISE; o.t = 0;
                if (!title) sound(Sfx.POP);
                return;
            }
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 200; i++) {
                Bit b = new Bit();
                double a = -Math.PI * random.nextFloat();
                float sp = 250 + random.nextFloat() * 450;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.45f + random.nextFloat() * 0.35f; b.color = color; b.star = i % 3 == 0;
                bits.add(b);
            }
        }

        private void dirt(float x, float y, float k) {
            for (int i = 0; i < 8 && bits.size() < 200; i++) {
                Bit b = new Bit();
                b.x = x + (random.nextFloat() - 0.5f) * 120 * k; b.y = y;
                b.vx = (random.nextFloat() - 0.5f) * 300; b.vy = -200 - random.nextFloat() * 300;
                b.max = b.life = 0.35f + random.nextFloat() * 0.2f; b.color = Color.rgb(141, 110, 99);
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 0.9f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 24 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 24 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, Y(240), Color.rgb(129, 212, 250), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                grass = new LinearGradient(0, Y(230), 0, h, Color.rgb(156, 204, 101), Color.rgb(85, 139, 47), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(260), paint);
            // 云
            paint.setShader(null);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 430 + time * (14 + i * 5)) % 2000) - 200, cy = 70 + i % 2 * 60;
                c.drawCircle(X(cx), Y(cy), 30 * s, paint);
                c.drawCircle(X(cx + 36), Y(cy - 14), 40 * s, paint);
                c.drawCircle(X(cx + 78), Y(cy), 30 * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 78), Y(cy + 30));
                c.drawRect(rect, paint);
            }
            // 远处小山
            paint.setColor(Color.rgb(174, 213, 129));
            path.reset();
            path.moveTo(X(0), Y(250));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(230 - 40 * (float) Math.abs(Math.sin(x / 260))));
            path.lineTo(X(W), Y(260)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(grass);
            c.drawRect(0, Y(240), w, h, paint);
            paint.setShader(null);
            // 草地上的小花（固定位置，避开洞）
            for (int i = 0; i < 26; i++) {
                float fx = (i * 487 % 1560) + 20, fy = 280 + (i * 173 % 600);
                boolean nearHole = false;
                for (int r = 0; r < 3; r++) for (int col = 0; col < 3; col++)
                    if (Math.abs(fx - HX[col]) < 170 && Math.abs(fy - HY[r]) < 90) nearHole = true;
                if (nearHole) continue;
                int[] cols = {Color.rgb(255, 245, 157), Color.WHITE, Color.rgb(248, 187, 208)};
                paint.setColor(cols[i % 3]);
                for (int p = 0; p < 5; p++) {
                    double a = p * Math.PI * 2 / 5;
                    c.drawCircle(X(fx + (float) Math.cos(a) * 7), Y(fy + (float) Math.sin(a) * 7), 5.5f * s, paint);
                }
                paint.setColor(Color.rgb(255, 193, 7));
                c.drawCircle(X(fx), Y(fy), 4 * s, paint);
            }

            for (int i = 0; i < 9; i++) drawHole(c, i, w);
            for (Helmet hm : helmets) {
                c.save();
                c.translate(X(hm.x), Y(hm.y));
                c.rotate(hm.rot);
                c.scale(s * hm.k, s * hm.k);
                drawHelmet(c, 0, 0);
                c.restore();
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(30 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 7 * s, paint);
                }
            }
            if (state == PLAY || state == PAUSE) drawHammer(c);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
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
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawHole(Canvas c, int i, int w) {
            Hole o = holes[i];
            float k = HS[i / 3], x = HX[i % 3], y = HY[i / 3];
            // 洞
            paint.setColor(Color.rgb(93, 64, 55));
            rect.set(X(x - 118 * k), Y(y - 44 * k), X(x + 118 * k), Y(y + 44 * k));
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(50, 33, 28));
            rect.set(X(x - 100 * k), Y(y - 34 * k), X(x + 100 * k), Y(y + 34 * k));
            c.drawOval(rect, paint);
            // 小动物（只露出洞口以上的部分）
            float hgt = height(o);
            if (o.phase != IDLE && hgt > 0.01f) {
                c.save();
                c.clipRect(0, 0, w, Y(y + 12 * k));
                drawCritter(c, o, x, y, k, hgt);
                c.restore();
            }
            // 洞口前沿的土堆，挡住身体下半截
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(X(x - 124 * k), Y(y - 22 * k), X(x + 124 * k), Y(y + 48 * k));
            c.drawArc(rect, 0, 180, true, paint);
            paint.setColor(Color.rgb(161, 136, 127));
            rect.set(X(x - 112 * k), Y(y + 4 * k), X(x + 112 * k), Y(y + 22 * k));
            c.drawArc(rect, 0, 180, false, paint);
            // 爪子扒着洞口
            if (o.phase != IDLE && hgt > 0.75f && o.kind != BUNNY && !(o.phase == HIT && o.t > 0.3f)) {
                paint.setColor(o.kind == GOLD ? Color.rgb(255, 213, 79) : Color.rgb(188, 143, 128));
                for (int sd = -1; sd <= 1; sd += 2) {
                    rect.set(X(x + sd * 48 * k - 18 * k), Y(y + 2 * k), X(x + sd * 48 * k + 18 * k), Y(y + 20 * k));
                    c.drawOval(rect, paint);
                }
            }
            // 当前选中的洞：地上一圈淡淡的光
            if ((state == PLAY || state == PAUSE) && i == cur) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * s);
                paint.setColor(Color.argb((int) (120 + 80 * Math.sin(time * 6)), 255, 235, 59));
                rect.set(X(x - 134 * k), Y(y - 54 * k), X(x + 134 * k), Y(y + 58 * k));
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void drawCritter(Canvas c, Hole o, float x, float y, float k, float hgt) {
            float baseY = y + 12 * k;
            float top = y - 135 * k * hgt;
            float sx = 1, sy = 1;
            if (o.phase == HIT && o.t < 0.35f) {   // 被敲：压扁再弹回
                float p = o.t / 0.35f;
                float sq = (float) Math.sin(p * Math.PI * 2.5f) * (1 - p) * 0.22f;
                sx = 1 + sq; sy = 1 - sq;
            } else if (o.phase == UP) {   // 站着时轻轻呼吸
                float br = (float) Math.sin(o.t * 9) * 0.025f;
                sx = 1 - br; sy = 1 + br;
            }
            c.save();
            c.scale(sx, sy, X(x), Y(baseY));
            c.translate(X(x), Y(top));
            c.scale(s * k, s * k);
            boolean dizzy = o.phase == HIT;
            if (o.kind == BUNNY) drawBunny(c, dizzy && !baby);   // 宝宝模式里被敲到的小兔子不哭
            else drawMole(c, o.kind == GOLD, dizzy);
            if (o.kind == HELMET && o.helmet) drawHelmet(c, 0, 6);
            if (dizzy && o.kind != BUNNY) {   // 头上转圈的小星星
                for (int i = 0; i < 3; i++) {
                    double a = time * 7 + i * Math.PI * 2 / 3;
                    float px = (float) Math.cos(a) * 52, py = -18 + (float) Math.sin(a) * 12;
                    text.setTextSize(30);
                    text.setColor(Color.rgb(255, 235, 59));
                    c.drawText("★", px, py + 10, text);
                }
            }
            c.restore();
        }

        /** 地鼠：原点在头顶中间，往下画。 */
        private void drawMole(Canvas c, boolean gold, boolean dizzy) {
            int body = gold ? Color.rgb(255, 202, 40) : Color.rgb(161, 136, 127);
            int dark = gold ? Color.rgb(255, 160, 0) : Color.rgb(121, 85, 72);
            int face = gold ? Color.rgb(255, 236, 179) : Color.rgb(215, 204, 200);
            paint.setColor(dark);   // 耳朵
            c.drawCircle(-46, 22, 15, paint);
            c.drawCircle(46, 22, 15, paint);
            paint.setColor(body);
            rect.set(-64, 0, 64, 240);
            c.drawRoundRect(rect, 64, 64, paint);
            paint.setColor(face);
            rect.set(-40, 34, 40, 160);
            c.drawRoundRect(rect, 40, 40, paint);
            if (gold) {   // 金地鼠的高光
                paint.setColor(Color.argb(150, 255, 255, 255));
                rect.set(-46, 12, -26, 70);
                c.drawRoundRect(rect, 10, 10, paint);
            }
            drawEyes(c, -22, 50, dizzy, Color.rgb(33, 33, 33));
            paint.setColor(Color.rgb(255, 171, 145));   // 腮红
            c.drawCircle(-38, 74, 8, paint);
            c.drawCircle(38, 74, 8, paint);
            paint.setColor(Color.rgb(240, 98, 146));   // 鼻子
            rect.set(-13, 62, 13, 80);
            c.drawOval(rect, paint);
            paint.setColor(Color.WHITE);   // 门牙
            rect.set(-9, 84, 9, 100);
            c.drawRoundRect(rect, 3, 3, paint);
            paint.setColor(Color.argb(90, 0, 0, 0));
            c.drawRect(-0.8f, 84, 0.8f, 100, paint);
            paint.setColor(Color.argb(120, 62, 39, 35));   // 胡子
            paint.setStrokeWidth(2.5f);
            for (int sd = -1; sd <= 1; sd += 2) {
                c.drawLine(sd * 18, 72, sd * 56, 64, paint);
                c.drawLine(sd * 18, 78, sd * 58, 80, paint);
            }
        }

        /** 小兔子：白色、长耳朵。原点在头顶中间（耳朵从上面伸出来）。 */
        private void drawBunny(Canvas c, boolean sad) {
            for (int sd = -1; sd <= 1; sd += 2) {
                c.save();
                c.rotate(sd * 10, sd * 26, 20);
                paint.setColor(Color.rgb(250, 250, 250));
                rect.set(sd * 26 - 16, -70, sd * 26 + 16, 40);
                c.drawRoundRect(rect, 16, 16, paint);
                paint.setColor(Color.rgb(248, 187, 208));
                rect.set(sd * 26 - 8, -56, sd * 26 + 8, 30);
                c.drawRoundRect(rect, 8, 8, paint);
                c.restore();
            }
            paint.setColor(Color.rgb(250, 250, 250));
            rect.set(-62, 10, 62, 250);
            c.drawRoundRect(rect, 62, 62, paint);
            paint.setColor(Color.rgb(236, 239, 241));
            rect.set(-36, 90, 36, 200);
            c.drawRoundRect(rect, 36, 36, paint);
            if (sad) {   // 被敲了：闭眼流泪
                paint.setColor(Color.rgb(66, 66, 66));
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4);
                rect.set(-32, 50, -12, 62); c.drawArc(rect, 180, 180, false, paint);
                rect.set(12, 50, 32, 62); c.drawArc(rect, 180, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(100, 181, 246));
                c.drawCircle(-24, 74, 5, paint);
                c.drawCircle(24, 74, 5, paint);
            } else drawEyes(c, -22, 56, false, Color.rgb(66, 165, 245));
            paint.setColor(Color.rgb(255, 205, 210));
            c.drawCircle(-38, 80, 9, paint);
            c.drawCircle(38, 80, 9, paint);
            paint.setColor(Color.rgb(240, 98, 146));
            path.reset(); path.moveTo(-8, 72); path.lineTo(8, 72); path.lineTo(0, 82); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(120, 120, 120));
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3);
            rect.set(-12, 78, 0, 90); c.drawArc(rect, 0, 180, false, paint);
            rect.set(0, 78, 12, 90); c.drawArc(rect, 0, 180, false, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawEyes(Canvas c, float lx, float ey, boolean dizzy, int color) {
            for (int sd = -1; sd <= 1; sd += 2) {
                float ex = sd * -lx;
                if (dizzy) {   // 晕了：X 眼睛
                    paint.setColor(Color.rgb(33, 33, 33));
                    paint.setStrokeWidth(4.5f);
                    c.drawLine(ex - 8, ey - 8, ex + 8, ey + 8, paint);
                    c.drawLine(ex + 8, ey - 8, ex - 8, ey + 8, paint);
                } else {
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex, ey, 12, paint);
                    paint.setColor(color);
                    c.drawCircle(ex + 1, ey + 2, 7.5f, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(ex + 3.5f, ey - 1, 2.6f, paint);
                }
            }
        }

        /** 黄色安全帽，原点在帽顶中间。 */
        private void drawHelmet(Canvas c, float x, float y) {
            paint.setColor(Color.rgb(255, 193, 7));
            rect.set(x - 56, y - 22, x + 56, y + 58);
            c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(Color.rgb(255, 160, 0));
            rect.set(x - 74, y + 12, x + 74, y + 30);
            c.drawRoundRect(rect, 9, 9, paint);
            paint.setColor(Color.rgb(255, 224, 130));
            rect.set(x - 8, y - 22, x + 8, y + 14);
            c.drawRect(rect, paint);
        }

        private void drawHammer(Canvas c) {
            float k = HS[0] + (hy - HY[0]) / (HY[2] - HY[0]) * (HS[2] - HS[0]);
            float a;
            // 手握在洞的右下方；平时锤头举在右上方（两个洞之间的空当里），敲的时候斜着砸到地鼠头顶
            if (swingT < 0.06f) a = 80 - 52 * easeInCubic(swingT / 0.06f);              // 敲下去：越来越快
            else if (swingT < 0.32f) a = 28 + 52 * easeOutCubic((swingT - 0.06f) / 0.26f);   // 抬起来：越来越慢
            else a = 80 + (float) Math.sin(time * 3) * 2.5f;                                 // 等着：轻轻晃
            float px = hx + 150 * k, py = hy - 60 * k;
            // 锤子在目标洞上投下的影子：举得越高越淡越小，一看就知道要敲哪个洞
            float lift = Math.max(0, Math.min(1, (a - 28) / 52f));
            paint.setColor(Color.argb((int) (90 - 45 * lift), 0, 0, 0));
            rect.set(X(hx - (52 - 18 * lift) * k), Y(hy - 20 * k), X(hx + (52 - 18 * lift) * k), Y(hy + 6 * k));
            c.drawOval(rect, paint);
            c.save();
            c.translate(X(px), Y(py));
            c.scale(s * k * 1.12f, s * k * 1.12f);
            c.rotate(a);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-150, -4, 4, 14);
            c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.rgb(188, 143, 98));   // 木柄
            rect.set(-150, -8, 6, 8);
            c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.rgb(141, 103, 70));
            rect.set(-30, -9, 6, 9);
            c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.rgb(198, 40, 40));   // 锤头
            rect.set(-196, -50, -126, 58);
            c.drawRoundRect(rect, 22, 22, paint);
            paint.setColor(Color.rgb(239, 83, 80));
            rect.set(-192, -50, -130, 50);
            c.drawRoundRect(rect, 22, 22, paint);
            paint.setColor(Color.rgb(255, 205, 210));   // 两头的软垫
            rect.set(-196, -56, -126, -38);
            c.drawRoundRect(rect, 9, 9, paint);
            rect.set(-196, 40, -126, 58);
            c.drawRoundRect(rect, 9, 9, paint);
            paint.setColor(Color.argb(140, 255, 255, 255));
            rect.set(-184, -30, -172, 26);
            c.drawRoundRect(rect, 6, 6, paint);
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(80, 0, 0, 0));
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

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f;
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best;
            float wa = Math.max(pw("得分 8888", size), pw(a, size)), wb = Math.max(pw("最高 8888", size), pw(b, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            if (combo >= 2) {
                int mult = combo >= 10 ? 3 : combo >= 5 ? 2 : 1;
                String cs = "连击 " + combo + (mult > 1 ? " ×" + mult : "");
                pill(c, w / 2f, cy, cs, size, Color.rgb(255, 167, 38), 1 + 0.2f * (float) Math.sin(comboPulse * Math.PI), Math.max(pw("连击 88 ×8", size), pw(cs, size)));
            }
            // 倒计时：胶囊 + 进度条，最后 10 秒变红并跳动
            int sec = (int) Math.ceil(timeLeft);
            boolean hurry = sec <= 10 && state == PLAY;
            String ts = "⏱ " + sec + " 秒";
            float wt = Math.max(pw("⏱ 88 秒", size), pw(ts, size));
            pill(c, right - wt / 2, cy, ts, size, hurry ? Color.rgb(255, 138, 128) : Color.WHITE, 1 + 0.2f * (float) Math.sin(timePulse * Math.PI), wt);
            float bw = w * 0.94f, bh = h * 0.012f, by = h * 0.115f;
            if (baby) {   // 宝宝模式标记：进度条下面靠左，固定宽度
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, by + bh + size * 1.25f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(w * 0.03f, by, w * 0.03f + bw, by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            paint.setColor(hurry ? Color.rgb(255, 82, 82) : Color.rgb(255, 213, 79));
            rect.set(w * 0.03f, by, w * 0.03f + bw * Math.max(0, Math.min(1, timeLeft / gameTime)), by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.52f, ch = h * 0.56f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 46, 34, 30));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(178, 255, 89);
            if (state == TITLE) {
                title = "打地鼠"; sub = (int) gameTime + " 秒，敲得越多分越高";
                l1 = baby ? "地鼠 +10 · 金地鼠 +50 还加 3 秒" : "地鼠 +10 · 金地鼠 +50 还加 3 秒 · 戴头盔的要敲两下";
                l2 = "小兔子是好朋友，别敲它！　方向键移动锤子，OK 敲";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "得分 " + score + " · 还剩 " + (int) Math.ceil(timeLeft) + " 秒";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "时间到，真棒！"; tc = Color.WHITE; sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                int acc = swings == 0 ? 0 : Math.round(hits * 100f / swings);
                l1 = "敲中 " + hits + " 下 · 命中率 " + acc + "% · 最多连击 " + bestCombo;
                hint = "按 OK 键再玩一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.09f);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER ? 0.06f : 0.04f));
            c.drawText(sub, cx, y + ch * 0.36f, text);
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.49f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.58f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.7f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.87f, text);
            c.restore();
        }
    }
}
