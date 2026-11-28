package com.jack.tvcatch;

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
 * 接水果：左右移动篮子接住水果，躲开炸弹。漏接不扣分，只有接到炸弹才掉命。
 * 左右键 / 手柄摇杆移动；OK 开始；返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：掉得慢、炸弹很少、爱心多、7 条命，最高分单独记。
 */
public class CatchActivity extends Activity {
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

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode)) return true;
        return super.onKeyUp(keyCode, event);
    }

    /** 手柄：十字键 / 左摇杆的横向分量直接控制篮子；纵向推到底当作上下键（菜单里开关声音）。 */
    private int padV = 0;

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X), sx = e.getAxisValue(MotionEvent.AXIS_X);
            float hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y), sy = e.getAxisValue(MotionEvent.AXIS_Y);
            game.stick(Math.abs(hx) > 0.5f ? Math.signum(hx) : (Math.abs(sx) < 0.25f ? 0 : sx));
            float y = Math.abs(hy) > 0.5f ? hy : sy;
            int v = y < -0.6f ? -1 : y > 0.6f ? 1 : 0;
            if (v != padV) {
                if (v != 0) game.keyDown(v < 0 ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_DOWN, 0);
                padV = v;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, BASKET_Y = 800, BASKET_W = 230, GROUND = 860, SINK_T = 0.22f;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final String[] FRUITS = {"🍎", "🍌", "🍇", "🍊", "🍓", "🍒", "🍑", "🍐", "🍋", "🥝"};
        private static final int FRUIT = 0, MELON = 1, STAR = 2, HEART = 3, BOMB = 4;

        static final class Drop { float x, y, vy, rot, vr, age; int kind; String face; }
        static final class Pop { float x, y, life, age; String s; int color; }
        static final class Sink { float x, y, rot, t, size; String face; }          // 接住的水果落进篮子
        static final class Land { float x, y, vy, rot, life, size; String face; }   // 漏接的掉在草地上弹一下再消失
        static final class Bit { float x, y, vx, vy, life; int color; }

        private final ArrayList<Drop> drops = new ArrayList<>();
        private final ArrayList<Pop> floats = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Sink> sinks = new ArrayList<>();
        private final ArrayList<Land> lands = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();

        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;

        // 宝宝模式：掉得慢、炸弹很少、爱心多、命多，最高分单独记
        private final boolean baby = KidCare.baby();
        private final int startLives = baby ? 7 : 5;
        private final String bestKey = baby ? "best_baby" : "best";

        private int state = TITLE;
        private int score, best, lives, level, combo, bestCombo, caught;
        private boolean newRecord;
        private float bx = W / 2, bv, spawnT, shake;
        // 动画计时：catchT 篮子弹性，flash 炸弹红闪，shownScore 分数滚动，cardT 弹窗，levelT 升级横幅
        private float catchT = 9, flash, shownScore, scorePulse, heartPulse, cardT, levelT = 9;
        private boolean leftHeld, rightHeld;
        private float stickX;
        private long lastFrame;
        private boolean frameScheduled;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("catch", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字：1 和 8 一样宽
            emoji.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            lives = startLives; level = 1;   // 开始画面顶部也显示正常的数值
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            score = 0; lives = startLives; level = 1; combo = 0; bestCombo = 0; caught = 0; newRecord = false;
            drops.clear(); floats.clear(); bits.clear(); sinks.clear(); lands.clear();
            bx = W / 2; bv = 0; spawnT = 0.8f; shownScore = 0; catchT = 9; levelT = 9; flash = 0;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            kick();
        }

        private void gameOver() {
            state = OVER;
            cardT = 0;
            if (music != null) music.pause();
            // best 在接水果时已经实时跟着涨了，所以要和存档里的旧纪录比
            if (score > prefs.getInt(bestKey, 0)) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            sound(Sfx.OVER);
        }

        void onLeave() {
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            leftHeld = rightHeld = false; stickX = 0; bv = 0;
            if (music != null) music.pause();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        void stick(float x) { stickX = x; kick(); }

        boolean back() {
            if (state == PLAY) {
                state = PAUSE;
                cardT = 0;
                leftHeld = rightHeld = false; bv = 0;
                if (music != null) music.pause();
                kick();
                sound(Sfx.CLICK);
                invalidate();
                return false;
            }
            return true;
        }

        boolean keyDown(int keyCode, int repeat) {
            boolean menu = state != PLAY;
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (!menu) leftHeld = true; else if (state == PAUSE && repeat == 0) newGame();
                    kick();
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (!menu) rightHeld = true;
                    kick();
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (menu && repeat == 0) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); invalidate(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (menu && repeat == 0) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); invalidate(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_SPACE:
                    if (repeat > 0) return true;
                    if (state == TITLE || state == OVER) newGame();
                    else if (state == PAUSE) {
                        state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                        kick();
                    }
                    invalidate();
                    return true;
                default:
                    return false;
            }
        }

        boolean keyUp(int keyCode) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { leftHeld = false; return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { rightHeld = false; return true; }
            return false;
        }

        // ------------------------------------------------------------ 更新

        private void kick() {
            if (!frameScheduled) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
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
            float dt = lastFrame == 0 ? 0 : Math.min(0.033f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            update(dt);
            invalidate();
            if (state == PLAY || !bits.isEmpty() || !floats.isEmpty() || shake > 0 || cardT < 1 || !sinks.isEmpty() || !lands.isEmpty()
                    || flash > 0 || scorePulse > 0 || heartPulse > 0 || levelT < 1.6f || shownScore != score) kick();
            else lastFrame = 0;
        }

        private float spawnInterval() { return baby ? Math.max(0.7f, 1.15f - (level - 1) * 0.04f) : Math.max(0.33f, 0.9f - (level - 1) * 0.07f); }
        private float fallSpeed() { return baby ? Math.min(300, 150 + (level - 1) * 15) : 230 + (level - 1) * 38; }

        private void spawn() {
            Drop d = new Drop();
            float r = random.nextFloat();
            float bombP = baby ? 0.04f : Math.min(0.26f, 0.10f + level * 0.015f);
            float heartP = baby ? 0.06f : 0.02f;   // 宝宝模式爱心多三倍
            if (r < bombP) { d.kind = BOMB; d.face = "💣"; }
            else if (r < bombP + 0.04f) { d.kind = STAR; d.face = "⭐"; }
            else if (r < bombP + 0.04f + heartP) { d.kind = HEART; d.face = "❤️"; }
            else if (r < bombP + 0.12f + heartP) { d.kind = MELON; d.face = "🍉"; }
            else { d.kind = FRUIT; d.face = FRUITS[random.nextInt(FRUITS.length)]; }
            d.x = 80 + random.nextFloat() * (W - 160);
            d.y = -60;
            d.vy = fallSpeed() * (0.85f + random.nextFloat() * 0.3f);
            d.vr = (random.nextFloat() - 0.5f) * 120;
            drops.add(d);
        }

        private void update(float dt) {
            for (Iterator<Pop> it = floats.iterator(); it.hasNext(); ) {
                Pop f = it.next(); f.age += dt; if (f.age >= f.life) it.remove();
            }
            for (Iterator<Sink> it = sinks.iterator(); it.hasNext(); ) {
                Sink k = it.next(); k.t += dt; if (k.t >= SINK_T) it.remove();
            }
            for (Iterator<Land> it = lands.iterator(); it.hasNext(); ) {
                Land l = it.next();
                l.vy += 1800 * dt; l.y += l.vy * dt;
                if (l.y > GROUND) { l.y = GROUND; l.vy = Math.abs(l.vy) < 80 ? 0 : -l.vy * 0.3f; }
                l.life -= dt;
                if (l.life <= 0) it.remove();
            }
            catchT += dt; levelT += dt;
            flash = Math.max(0, flash - dt * 2.5f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            heartPulse = Math.max(0, heartPulse - dt * 2.5f);
            cardT = Math.min(1, cardT + dt / 0.4f);
            shownScore += (score - shownScore) * Math.min(1, dt * 8);   // 分数滚动上涨
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; if (b.life <= 0) it.remove();
            }
            if (shake > 0) shake = Math.max(0, shake - dt);
            if (state != PLAY) return;

            float dir = (rightHeld ? 1 : 0) - (leftHeld ? 1 : 0) + stickX;
            dir = Math.max(-1, Math.min(1, dir));
            bv += (dir * 1150 - bv) * Math.min(1, dt * 14);   // 起步加速、松手滑一小段再停
            bx += bv * dt;
            if (bx < BASKET_W / 2) { bx = BASKET_W / 2; bv = 0; }
            else if (bx > W - BASKET_W / 2) { bx = W - BASKET_W / 2; bv = 0; }

            spawnT -= dt;
            if (spawnT <= 0) { spawnT = spawnInterval() * (0.75f + random.nextFloat() * 0.5f); spawn(); }

            for (Iterator<Drop> it = drops.iterator(); it.hasNext(); ) {
                Drop d = it.next();
                d.y += d.vy * dt;
                d.rot += d.vr * dt;
                d.age += dt;
                if (d.y > BASKET_Y - 30 && d.y < BASKET_Y + 40 && Math.abs(d.x - bx) < BASKET_W / 2 + 15) {
                    it.remove();
                    caught(d);
                    if (state != PLAY) return;
                } else if (d.y > GROUND) {
                    it.remove();
                    Land l = new Land();
                    l.x = d.x; l.y = GROUND; l.vy = -d.vy * 0.35f; l.rot = d.rot; l.life = 0.8f; l.face = d.face; l.size = size(d.kind);
                    lands.add(l);
                    if (d.kind != BOMB && d.kind != HEART) combo = 0;   // 漏接只断连击，不扣分
                }
            }
        }

        private void caught(Drop d) {
            if (d.kind == BOMB) {
                lives--;
                combo = 0;
                shake = 0.4f;
                flash = 1;
                heartPulse = 1;
                burst(d.x, d.y, 30, Color.rgb(255, 112, 67));
                floatText(d.x, d.y - 40, "-1 ❤", Color.rgb(255, 82, 82));
                sound(Sfx.BOMB);
                if (lives <= 0) gameOver();
                return;
            }
            catchT = 0;
            Sink k = new Sink();
            k.x = d.x; k.y = d.y; k.rot = d.rot; k.face = d.face; k.size = size(d.kind);
            sinks.add(k);
            if (d.kind == HEART) {
                lives = Math.min(9, lives + 1);
                heartPulse = 1;
                floatText(d.x, d.y - 40, "+1 ❤", Color.rgb(240, 98, 146));
                sound(Sfx.HEART);
                return;
            }
            combo++;
            caught++;
            bestCombo = Math.max(bestCombo, combo);
            int base = d.kind == STAR ? 50 : d.kind == MELON ? 30 : 10;
            int mult = Math.min(3, 1 + combo / 10);
            int pts = base * mult;
            int before = score / 200;
            score += pts;
            scorePulse = 1;
            if (score > best) best = score;
            floatText(d.x, d.y - 40, "+" + pts + (mult > 1 ? " ×" + mult : ""), d.kind == STAR ? Color.rgb(255, 213, 79) : Color.rgb(178, 255, 89));
            burst(d.x, d.y, d.kind == STAR ? 18 : 8, d.kind == STAR ? Color.rgb(255, 235, 59) : Color.rgb(174, 213, 129));
            sound(d.kind == STAR ? Sfx.STAR : d.kind == MELON ? Sfx.BIG : Sfx.CATCH);
            if (score / 200 > before) {
                level++;
                levelT = 0;
                sound(Sfx.LEVEL);
            }
        }

        private void floatText(float x, float y, String s, int color) {
            Pop f = new Pop(); f.x = x; f.y = y; f.s = s; f.color = color; f.life = 0.9f; f.age = 0; floats.add(f);
        }

        private static float size(int kind) { return kind == MELON ? 96 : 76; }

        // 缓动函数，t 取 0~1
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        private void burst(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 300; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 100 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 250;
                b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color;
                bits.add(b);
            }
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(15, 32, 39), Color.rgb(32, 58, 67), Color.rgb(44, 83, 100)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            s = Math.min(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2;

            // 草地
            paint.setColor(Color.rgb(46, 125, 50));
            rect.set(0, Y(BASKET_Y + 50), w, h); c.drawRect(rect, paint);
            paint.setColor(Color.rgb(67, 160, 71));
            for (int i = 0; i < 40; i++) {
                float gx = X(i * 40 + 10);
                path.reset();
                path.moveTo(gx, Y(BASKET_Y + 52)); path.lineTo(gx + 10 * s, Y(BASKET_Y + 30)); path.lineTo(gx + 20 * s, Y(BASKET_Y + 52)); path.close();
                c.drawPath(path, paint);
            }

            for (Drop d : drops) {
                float k = easeOutBack(Math.min(1, d.age / 0.3f));   // 出场：从小弹到正常大小
                c.save();
                c.rotate(d.rot, X(d.x), Y(d.y));
                c.scale(k, k, X(d.x), Y(d.y));
                emoji.setTextSize(size(d.kind) * s);
                c.drawText(d.face, X(d.x), Y(d.y + size(d.kind) * 0.355f), emoji);
                c.restore();
            }
            for (Land l : lands) {   // 漏接：落地弹一下，慢慢淡掉
                emoji.setAlpha((int) (255 * Math.min(1, l.life / 0.4f)));
                emoji.setTextSize(l.size * s);
                c.save();
                c.rotate(l.rot, X(l.x), Y(l.y));
                c.drawText(l.face, X(l.x), Y(l.y + l.size * 0.355f), emoji);
                c.restore();
            }
            emoji.setAlpha(255);
            for (Sink k : sinks) {   // 接住：缩小着滑进篮子，被篮子挡住
                float e = easeInOutCubic(k.t / SINK_T);
                float x = k.x + (bx - k.x) * e, y = k.y + (BASKET_Y + 20 - k.y) * e, sc = 1 - 0.45f * e;
                emoji.setTextSize(k.size * s);
                c.save();
                c.rotate(k.rot * (1 - e), X(x), Y(y));
                c.scale(sc, sc, X(x), Y(y));
                c.drawText(k.face, X(x), Y(y + k.size * 0.355f), emoji);
                c.restore();
            }
            drawBasket(c);
            for (Bit b : bits) {
                paint.setColor((b.color & 0x00FFFFFF) | ((int) (255 * Math.min(1, b.life * 2)) << 24));
                c.drawCircle(X(b.x), Y(b.y), 7 * s, paint);
            }
            text.setTextAlign(Paint.Align.CENTER);
            for (Pop f : floats) {   // 飘字：弹出 → 减速上浮 → 淡出
                float p = f.age / f.life, k = easeOutBack(Math.min(1, f.age / 0.25f));
                float y = f.y - 80 * easeOutCubic(p);
                int a = (int) (255 * (p < 0.6f ? 1 : 1 - (p - 0.6f) / 0.4f));
                text.setTextSize(44 * s);
                text.setColor((f.color & 0x00FFFFFF) | (a << 24));
                c.save();
                c.scale(k, k, X(f.x), Y(y));
                c.drawText(f.s, X(f.x), Y(y), text);
                c.restore();
            }
            if (flash > 0) {   // 炸弹：屏幕红闪
                paint.setColor(Color.argb((int) (110 * flash), 229, 57, 53));
                c.drawRect(0, 0, w, h, paint);
            }
            if (levelT < 1.6f) {   // 升级横幅：放大弹入，停一下，淡出
                float k = easeOutBack(Math.min(1, levelT / 0.35f));
                int a = (int) (255 * (levelT < 1.2f ? 1 : 1 - (levelT - 1.2f) / 0.4f));
                text.setTextSize(90 * s);
                text.setColor((a << 24) | 0x4FC3F7);
                c.save();
                c.scale(k, k, X(W / 2), Y(H * 0.4f));
                c.drawText("升到第 " + level + " 级！", X(W / 2), Y(H * 0.4f), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY) drawCard(c, w, h);
        }

        private void drawBasket(Canvas c) {
            float p = Math.min(1, catchT / 0.45f);
            float sq = p < 1 ? (float) Math.sin(p * Math.PI * 3) * (1 - p) * (1 - p) * 0.14f : 0;   // 接到东西：压扁再弹回
            c.save();
            c.rotate(bv / 1150f * 5f, X(bx), Y(BASKET_Y + 50));   // 移动时朝前倾一点
            c.scale(1 + sq, 1 - sq, X(bx), Y(BASKET_Y + 50));
            float l = bx - BASKET_W / 2, r = bx + BASKET_W / 2, t = BASKET_Y - 20, bt = BASKET_Y + 50;
            path.reset();
            path.moveTo(X(l), Y(t)); path.lineTo(X(r), Y(t)); path.lineTo(X(r - 26), Y(bt)); path.lineTo(X(l + 26), Y(bt)); path.close();
            paint.setColor(Color.rgb(161, 136, 127));
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(121, 85, 72));
            for (int k = 1; k <= 3; k++) {
                float yy = t + (bt - t) * k / 4f, inset = 26 * k / 4f;
                c.drawRect(X(l + inset + 6), Y(yy - 3), X(r - inset - 6), Y(yy + 3), paint);
            }
            for (int k = 1; k < 6; k++) {
                float xx = l + BASKET_W * k / 6f;
                c.drawRect(X(xx - 2.5f), Y(t + 6), X(xx + 2.5f), Y(bt - 4), paint);
            }
            paint.setColor(Color.rgb(93, 64, 55));
            rect.set(X(l - 10), Y(t - 12), X(r + 10), Y(t + 6));
            c.drawRoundRect(rect, 9 * s, 9 * s, paint);
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg) { pill(c, cx, cy, str, size, fg, 0); }

        /** pwFixed > 0 时用固定宽度，数字变化时胶囊不跟着伸缩。 */
        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            paint.setColor(Color.argb(40, 255, 255, 255));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {   // 固定宽度的胶囊：文字靠左，位数变化时也不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            } else {
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(str, cx, cy + size * 0.36f, text);
            }
            text.setTextAlign(Paint.Align.CENTER);
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f, right = w * 0.97f;
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best, cmb = combo >= 3 ? "连击 " + combo : "第 " + level + " 级";
            StringBuilder hearts = new StringBuilder();
            for (int i = 0; i < lives; i++) hearts.append("❤");
            // 宽度按“最多 5 位数”固定（数字用等宽字形），分数滚动时后面的胶囊不会左右晃
            float wa = Math.max(pw("得分 88888", size), pw(a, size)), wb = Math.max(pw("最高 88888", size), pw(b, size));
            c.save();
            float ks = 1 + 0.18f * (float) Math.sin(scorePulse * Math.PI);
            c.scale(ks, ks, left + wa / 2, cy);
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, wa);
            c.restore();
            pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.rgb(255, 213, 79), wb);
            pill(c, w / 2f, cy, cmb, size, combo >= 3 ? Color.rgb(255, 167, 38) : Color.rgb(178, 255, 89));
            String hs = hearts.length() > 0 ? hearts.toString() : "-";
            float hx = right - pw(hs, size) / 2, kh = 1 + 0.22f * (float) Math.sin(heartPulse * Math.PI);
            c.save();
            c.scale(kh, kh, hx, cy);
            pill(c, hx, cy, hs, size, Color.rgb(239, 83, 80));
            c.restore();
            if (baby) {   // 宝宝模式标记：第二行靠左，固定宽度
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, cy + size * 2.1f, bs, size, Color.rgb(255, 205, 210), wbb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            paint.setColor(Color.argb((int) (120 * Math.min(1, cardT * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float cw = w * 0.46f, ch = h * 0.52f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            float e = easeOutBack(cardT);   // 弹窗：从下方带一点回弹地弹出来
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 22, 38, 46));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            String title, sub = null, l1 = null, hint;
            int tc = Color.rgb(178, 255, 89);
            if (state == TITLE) {
                title = "接水果"; sub = "左右移动篮子，接住水果，躲开炸弹 💣";
                l1 = "🍎 +10　🍉 +30　⭐ +50　❤️ 加命"; hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = "真棒！"; tc = Color.WHITE; sub = score + " 分";
                l1 = "接住 " + caught + " 个 · 最多连击 " + bestCombo + (newRecord ? " · 新纪录！" : ""); hint = "按 OK 键再玩一次吧";
            }
            text.setColor(tc);
            text.setTextSize(h * 0.1f);
            c.drawText(title, cx, y + ch * 0.24f, text);
            if (sub != null) {
                text.setColor(state == TITLE ? Color.WHITE : Color.rgb(255, 213, 79));
                text.setTextSize(h * (state == TITLE ? 0.036f : 0.07f));
                c.drawText(sub, cx, y + ch * (state == TITLE ? 0.38f : 0.42f), text);
            }
            text.setTextSize(h * 0.032f);
            text.setColor(Color.argb(210, 255, 255, 255));
            if (l1 != null) c.drawText(l1, cx, y + ch * 0.53f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.65f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.85f, text);
            c.restore();
        }
    }
}
