package com.jack.tvcatch;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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
        static final class Sink { float x, y, rot, t, size; String face; }          // 接住的水果落进篮子
        static final class Land { float x, y, vy, rot, life, size; String face; }   // 漏接的掉在草地上弹一下再消失

        private final ArrayList<Drop> drops = new ArrayList<>();
        private final ArrayList<Sink> sinks = new ArrayList<>();
        private final ArrayList<Land> lands = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui = new Ui();
        private final Toon mascot = new Toon();
        private float fxT;   // 粒子/飘字还在播的剩余时间，用来决定要不要继续刷新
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
        private boolean frameScheduled, away;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("catch", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            emoji.setTextAlign(Paint.Align.CENTER);
            ol.setColor(Toon.OUTLINE);
            ol.setStyle(Paint.Style.FILL_AND_STROKE);
            ol.setStrokeJoin(Paint.Join.ROUND);
            mascot.shirt = 0xFF66BB6A; mascot.pants = 0xFF5D4037; mascot.hairStyle = Toon.HAIR_PIGTAIL; mascot.skirt = true;
            mascot.lookFront = true;
            mascot.rebuild();
            mascot.pose = Toon.WAVE;
            setFocusable(true);
            lives = startLives; level = 1;   // 开始画面顶部也显示正常的数值
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            score = 0; lives = startLives; level = 1; combo = 0; bestCombo = 0; caught = 0; newRecord = false;
            drops.clear(); ui.fx.clear(); fxT = 0; sinks.clear(); lands.clear();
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
            // 结算吉祥物：破纪录或接得不少就开心，接得很少就“差一点点”
            mascot.pose = newRecord || score >= 100 ? Toon.HAPPY : Toon.SAD;
            mascot.land(1);
            if (mascot.pose == Toon.HAPPY) { ui.fx.burst(W / 2, 260, 0, 30, Ui.Fx.CONFETTI); fxT = 1.5f; }
            sound(Sfx.OVER);
        }

        void onReturn() { away = false; kick(); }

        void onLeave() {
            away = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; mascot.pose = Toon.THINK; }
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
                mascot.pose = Toon.THINK;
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
            away = false;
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
            if (!away) kick();   // 卡片上的吉祥物也在动（呼吸、眨眼），在前台就一直刷新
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
            cardT = Math.min(5, cardT + dt);
            fxT = Math.max(0, fxT - dt);
            ui.fx.update(dt);
            mascot.update(dt);
            shownScore += (score - shownScore) * Math.min(1, dt * 8);   // 分数滚动上涨
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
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
            ui.fx.text(x, y, s, color, 46);
            fxT = Math.max(fxT, 1.1f);
        }

        private static float size(int kind) { return kind == MELON ? 96 : 76; }

        // 缓动函数，t 取 0~1
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        private void burst(float x, float y, int n, int color) {
            ui.fx.burst(x, y, color, n, n >= 18 ? Ui.Fx.STAR : Ui.Fx.DOT);
            fxT = Math.max(fxT, 1.2f);
        }

        // ------------------------------------------------------------ 绘制

        private float s = 1, ox, oy, ox0;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            s = Math.min(w / W, h / H);
            ox0 = (w - W * s) / 2; oy = (h - H * s) / 2; ox = ox0;
            ui.frame(s, ox0, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            ui.sky(c, 0xFF7CC8F5, 0xFFE3F5FF);
            ui.cloud(c, 300, 200, 240, 200);
            ui.cloud(c, 1200, 150, 200, 180);
            ui.cloud(c, 760, 300, 150, 130);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0;
            ox = ox0 + shx;

            // 草地：深色描边的坡顶 + 两层绿
            float gy = Y(BASKET_Y + 50);
            paint.setColor(Toon.OUTLINE);
            c.drawRect(0, gy - 4 * s, w, h, paint);
            paint.setColor(0xFF8BC34A);
            c.drawRect(0, gy, w, h, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            c.drawRect(0, gy, w, gy + 8 * s, paint);
            paint.setColor(0xFF7CB342);
            for (int i = 0; i < 40; i++) {
                float gx = X(i * 40 + 10);
                path.reset();
                path.moveTo(gx, Y(BASKET_Y + 80)); path.lineTo(gx + 10 * s, Y(BASKET_Y + 62)); path.lineTo(gx + 20 * s, Y(BASKET_Y + 80)); path.close();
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
            ui.fx.draw(c);
            if (flash > 0) {   // 炸弹：屏幕红闪
                paint.setColor(Color.argb((int) (110 * flash), 229, 57, 53));
                c.drawRect(0, 0, w, h, paint);
            }
            if (levelT < 1.6f) {   // 升级横幅：放大弹入，停一下，淡出
                float k = easeOutBack(Math.min(1, levelT / 0.35f));
                int a = (int) (255 * (levelT < 1.2f ? 1 : 1 - (levelT - 1.2f) / 0.4f));
                c.save();
                c.scale(k, k, ui.X(W / 2), ui.Y(H * 0.4f));
                ui.label(c, "升到第 " + level + " 级！", W / 2, H * 0.4f, 90, (a << 24) | 0x29B6F6, Color.argb(a, 255, 255, 255), Paint.Align.CENTER);
                c.restore();
            }
            drawHud(c);
            if (state != PLAY) drawCard(c);
        }

        private void drawBasket(Canvas c) {
            float p = Math.min(1, catchT / 0.45f);
            float sq = p < 1 ? (float) Math.sin(p * Math.PI * 3) * (1 - p) * (1 - p) * 0.14f : 0;   // 接到东西：压扁再弹回
            c.save();
            c.rotate(bv / 1150f * 5f, X(bx), Y(BASKET_Y + 50));   // 移动时朝前倾一点
            c.scale(1 + sq, 1 - sq, X(bx), Y(BASKET_Y + 50));
            float l = bx - BASKET_W / 2, r = bx + BASKET_W / 2, t = BASKET_Y - 20, bt = BASKET_Y + 50;
            // 影子
            paint.setColor(Color.argb(50, 30, 20, 40));
            rect.set(X(l + 10), Y(bt - 6), X(r - 10), Y(bt + 12));
            c.drawOval(rect, paint);
            path.reset();
            path.moveTo(X(l), Y(t)); path.lineTo(X(r), Y(t)); path.lineTo(X(r - 26), Y(bt)); path.lineTo(X(l + 26), Y(bt)); path.close();
            ol.setStrokeWidth(10 * s);
            c.drawPath(path, ol);
            paint.setColor(0xFFC8996B);
            c.drawPath(path, paint);
            c.save();
            c.clipPath(path);
            paint.setColor(0xFF9C6B43);   // 编织条纹
            for (int k = 1; k <= 3; k++) {
                float yy = t + (bt - t) * k / 4f;
                c.drawRect(X(l), Y(yy - 3), X(r), Y(yy + 3), paint);
            }
            for (int k = 1; k < 6; k++) {
                float xx = l + BASKET_W * k / 6f;
                c.drawRect(X(xx - 2.5f), Y(t), X(xx + 2.5f), Y(bt), paint);
            }
            paint.setColor(Color.argb(60, 40, 20, 40));   // 下半部暗一点
            c.drawRect(X(l), Y((t + bt) / 2 + 6), X(r), Y(bt), paint);
            c.restore();
            // 篮沿：描边 + 上亮 + 高光
            rect.set(X(l - 10), Y(t - 12), X(r + 10), Y(t + 8));
            c.drawRoundRect(rect, 10 * s, 10 * s, ol);
            paint.setColor(0xFF8D5A36);
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(X(l - 4), Y(t - 9), X(r + 4), Y(t - 2));
            c.drawRoundRect(rect, 4 * s, 4 * s, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(X(l + 12), Y(t - 5), 3.5f * s, paint);
            c.restore();
        }

        private void drawHud(Canvas c) {
            // 胶囊宽度全部固定（按“得分 88888”这种最长样子算），数字变化时绝不左右晃
            ui.pill(c, 30, 26, 300, "⭐", "得分 " + Math.round(shownScore), 0xFFFF9F43, scorePulse);
            ui.pill(c, 350, 26, 300, "🏆", "最高 " + best, 0xFF42A5F5, 0);
            boolean cmb = combo >= 3;
            ui.pill(c, 670, 26, 260, cmb ? "🔥" : "🍎", cmb ? "连击 " + combo : "第 " + level + " 级", cmb ? 0xFFFF7043 : 0xFF66BB6A, 0);
            ui.pill(c, W - 30 - 200, 26, 200, "❤", "× " + lives, 0xFFFF5C8A, heartPulse);
            if (baby) ui.pill(c, 30, 104, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c) {
            int accent = state == TITLE ? 0xFF66BB6A : state == PAUSE ? 0xFFFFB300 : 0xFFFF7043;
            ui.beginCard(c, cardT, 1000, 560, accent);
            mascot.draw(c, ui.X(420), ui.Y(610), 230 * s);
            float cx = 880;
            int ink = 0xFF6D5A63;
            String hm = "▲ 音乐 " + (musicOn ? "开" : "关"), hs = "▼ 音效 " + (soundOn ? "开" : "关");
            if (state == TITLE) {
                ui.title(c, "接水果", cx, 290, 84, Toon.dark(accent, 0.8f));
                ui.center(c, "左右移动篮子，接住水果，躲开炸弹 💣", cx, 370, 32, ink);
                ui.center(c, "🍎 +10　🍉 +30　⭐ +50　❤️ 加命", cx, 430, 32, ink);
                ui.button(c, cx, 530, 320, 86, "按 OK 开始", accent, 1);
                ui.hints(c, 670, hm, hs);
            } else if (state == PAUSE) {
                ui.title(c, "暂停", cx, 300, 84, Toon.dark(accent, 0.8f));
                ui.center(c, "休息一下，准备好了再继续", cx, 390, 32, ink);
                ui.button(c, cx, 500, 320, 86, "按 OK 继续", accent, 1);
                ui.hints(c, 670, "◀ 重新开始", hm, hs, "再按 返回 退出");
            } else {
                ui.title(c, "真棒！", cx, 285, 84, accent);
                ui.title(c, score + " 分", cx, 375, 64, 0xFFFFA000);
                ui.center(c, "接住 " + caught + " 个 · 最多连击 " + bestCombo + (newRecord ? " · 新纪录！" : ""), cx, 440, 30, ink);
                ui.button(c, cx, 530, 360, 86, "按 OK 再玩一次", accent, 1);
                ui.hints(c, 670, hm, hs);
            }
            ui.endCard(c);
        }
    }
}
