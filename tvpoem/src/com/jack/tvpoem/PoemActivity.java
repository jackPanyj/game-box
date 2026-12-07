package com.jack.tvpoem;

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

import java.util.Random;
import java.util.TimeZone;

/**
 * 古诗填空：小狐狸“果果”举着小篮子，站在诗卷下面。诗卷慢慢展开，有几个字被云朵遮住了。
 * 云朵带着字从上面飘下来：◀ ▶ 移动小篮子（按住会越跑越快），把遮住的那个字接住，字就回到诗里。
 * 接错了，云朵轻轻弹开不扣分；连接错两次，对的字云会亮起来（▲ 也能随时提示）。
 * 全部补完，整首诗一个字一个字读一遍。每首诗都标了朝代和作者。
 * 宝宝模式：每首只遮 1～2 个字，云朵飘得慢、个头大，篮子也更宽，每关 2 首，进度单独存。
 */
public class PoemActivity extends Activity {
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
        game.keyUp(keyCode);
        return super.onKeyUp(keyCode, event);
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
            if (dir != padDir) {
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final String[] STICKERS = {"🐻", "🐱", "🐼", "🐨", "🐯", "🐰", "🐶", "🐸", "🐵", "🐧", "🐤", "🐙",
                "🐳", "🐬", "🐠", "🌸", "🌻", "🍓", "🍉", "🍦", "🎈", "🌈", "🚗", "⛵"};

        private final Ui ui = new Ui();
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
        private Critter mascot;

        // 宝宝模式：更简单，每关题少，进度单独存
        private final boolean baby = KidCare.baby();
        private final String suffix = baby ? "_baby" : "";
        private final int levelCount = baby ? BABY_ICON.length : LV_ICON.length;
        private final int perRound = baby ? BABY_ROUND : NORMAL_ROUND;

        private int state = TITLE, level, selLevel, unlocked, stickers, streak, totalStars;
        private final int[] lvStars = new int[12];
        private long lastDay;
        private int qIndex, mistakes, earned, starsSounded;
        private String earnedSticker;
        private boolean newDay;

        // 动画
        private float time, cardT, overT, lvShown, lvNudge, starPulse;
        private float happyT = 9, oopsT = 9, sayT = 9, sayDur = 2, shownStars;
        private String say = "";

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("poem", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(levelCount - 1, prefs.getInt("unlock" + suffix, 0));
            for (int i = 0; i < levelCount; i++) lvStars[i] = prefs.getInt("stars" + suffix + "_" + i, 0);
            stickers = prefs.getInt("stickers", 0);
            streak = prefs.getInt("streak", 0);
            lastDay = prefs.getLong("lastDay", 0);
            if (today() - lastDay > 1) streak = 0;
            countStars();
            selLevel = unlocked;
            lvShown = selLevel;
            shownStars = totalStars;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，数字变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            gameInit();
        }

        private static long today() {
            long now = System.currentTimeMillis();
            return (now + TimeZone.getDefault().getOffset(now)) / 86400000L;
        }

        private void countStars() {
            totalStars = 0;
            for (int i = 0; i < levelCount; i++) totalStars += lvStars[i];
        }

        // ------------------------------------------------------------ 流程

        private void startLevel(int lv) {
            level = lv;
            qIndex = 0; mistakes = 0;
            ui.fx.clear();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            onLevelStart();
            makeQuestion();
        }

        private int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

        /** 游戏里一题做完了：下一题，或者这一关结束。 */
        private void nextQuestion() {
            qIndex++;
            if (qIndex >= perRound) { finishRound(); return; }
            makeQuestion();
        }

        private void finishRound() {
            earned = mistakes <= STAR3 ? 3 : mistakes <= STAR2 ? 2 : 1;
            SharedPreferences.Editor ed = prefs.edit();
            if (earned > lvStars[level]) { lvStars[level] = earned; ed.putInt("stars" + suffix + "_" + level, earned); }
            if (level + 1 > unlocked && level + 1 < levelCount) { unlocked = level + 1; ed.putInt("unlock" + suffix, unlocked); }
            earnedSticker = STICKERS[stickers % STICKERS.length];
            stickers++;
            ed.putInt("stickers", stickers);
            long d = today();
            newDay = d != lastDay;
            if (newDay) {
                streak = d - lastDay == 1 ? streak + 1 : 1;
                lastDay = d;
                ed.putInt("streak", streak).putLong("lastDay", lastDay);
            }
            ed.apply();
            countStars();
            selLevel = Math.min(unlocked, level + 1);
            state = OVER; cardT = 0; overT = 0; starsSounded = 0;
            if (music != null) music.pause();
            sound(Sfx.FANFARE);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
            releaseKeys();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void say(String s, float dur) { say = s; sayT = 0; sayDur = dur; }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                releaseKeys();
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

        void keyUp(int k) { if (state == PLAY) playKeyUp(k); }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) return playKey(k, repeat);
            if (repeat > 0) return true;   // 卡片上全是单次操作，按住连发的忽略
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && overT > 0.6f)) startLevel(selLevel);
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
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == PAUSE) { if (d < 0) startLevel(level); return true; }
                    int nl = Math.max(0, Math.min(unlocked, selLevel + d));
                    if (nl != selLevel) { selLevel = nl; sound(Sfx.MOVE); }
                    else lvNudge = d;
                    return true;
                }
            }
            return false;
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

        private static float approach(float cur, float target, float rate, float dt) {
            return cur + (target - cur) * Math.min(1, dt * rate);   // 指数缓动：先快后慢地追上目标
        }

        private void update(float dt) {
            time += dt;
            ui.fx.update(dt);
            float hOld = happyT;
            cardT = Math.min(1, cardT + dt / 0.4f);
            overT += dt;
            happyT += dt; oopsT += dt; sayT += dt;
            if (hOld < 0.7f && happyT >= 0.7f) mascot.land(1);
            boolean oops = oopsT < 1.6f;
            mascot.pose = state == OVER ? Toon.HAPPY : happyT < 1.0f ? Toon.HAPPY : oops ? Toon.SAD : idlePose();
            mascot.update(dt);
            starPulse = Math.max(0, starPulse - dt * 3);
            lvNudge = approach(lvNudge, 0, 10, dt);
            lvShown = approach(lvShown, selLevel, 12, dt);
            float sOld = shownStars;
            shownStars = approach(shownStars, totalStars, 6, dt);
            if (Math.abs(totalStars - shownStars) < 0.05f) shownStars = totalStars;
            if ((int) sOld != (int) shownStars) starPulse = 1;
            if (state == OVER) {
                while (starsSounded < earned && overT > 0.55f + starsSounded * 0.18f) { starsSounded++; sound(Sfx.STAR); }
                float st = 0.6f + earned * 0.28f + 0.2f;
                if (earned > 0 && overT > st && overT - dt <= st) sound(Sfx.STICKER);
            }
            backdropUpdate(dt);
            if (state == PLAY) playUpdate(dt);
        }

        private void sparks(float x, float y, int n, int color) {
            ui.fx.burst(x, y, color, n);
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            drawBackdrop(c);
            if (state == PLAY) drawPlay(c);
            ui.fx.draw(c);
            drawMascot(c);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        /** 说话气泡：小伙伴头顶的话（by 是气泡中心的虚拟 y）。 */
        private void drawBubble(Canvas c, float x, float by) {
            if (sayT >= sayDur || say.length() == 0 || state != PLAY) return;
            float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(36 * s);
            float tw = text.measureText(say) / s + 50;
            float bx = Math.max(20 + tw / 2, x + 30);
            c.save();
            c.scale(k, k, X(x), Y(by + 40));
            path.reset(); path.moveTo(X(x - 10), Y(by + 30)); path.lineTo(X(x + 24), Y(by + 30)); path.lineTo(X(x), Y(by + 60)); path.close();
            ui.stroke.setStrokeWidth(7 * s);
            ui.stroke.setColor(Toon.OUTLINE);
            c.drawPath(path, ui.stroke);
            ui.panel(c, bx - tw / 2, by - 34, bx + tw / 2, by + 34, 34, Color.WHITE);
            paint.setColor(Color.WHITE);
            c.drawPath(path, paint);
            text.setColor(Color.rgb(121, 85, 72));
            c.drawText(say, X(bx), Y(by + 13), text);
            c.restore();
        }

        // ---------- HUD

        private void drawHud(Canvas c) {
            float cy = 54, left = 40;
            if (state != TITLE) {
                ui.pill(c, left, 22, 240, HUD_ICON, "第 " + (level + 1) + " 关", HUD_COL, 0);
                float dx = 40, start = 800 - (perRound - 1) * dx / 2;
                for (int i = 0; i < perRound; i++) {
                    boolean done = i < qIndex || (i == qIndex && questionDone());
                    boolean curr = i == qIndex && state == PLAY && !questionDone();
                    float r = curr ? 13 + 2 * (float) Math.sin(time * 6) : 10;
                    if (done || curr) {
                        paint.setColor(Toon.OUTLINE);
                        c.drawCircle(X(start + i * dx), Y(cy), (r + 3) * s, paint);
                    }
                    paint.setColor(done ? Color.rgb(255, 152, 0) : curr ? Color.rgb(255, 241, 118) : Color.argb(80, 121, 85, 72));
                    c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
                }
            }
            ui.pill(c, W - 40 - 190, 22, 190, "⭐", String.valueOf(Math.round(shownStars)), 0xFFFFB300, starPulse);
            if (baby) ui.pill(c, left, state != TITLE ? 98 : 22, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        // ---------- 卡片

        private void drawStar(Canvas c, float cx, float cy, float r, int color) {
            path.reset();
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float rr = i % 2 == 0 ? r : r * 0.45f;
                float px = X(cx) + (float) Math.cos(a) * rr * s, py = Y(cy) + (float) Math.sin(a) * rr * s;
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            ui.stroke.setStrokeWidth(Math.max(3, r * 0.18f) * s);
            ui.stroke.setColor((Toon.OUTLINE & 0x00FFFFFF) | (Color.alpha(color) << 24));
            c.drawPath(path, ui.stroke);
            paint.setColor(color);
            c.drawPath(path, paint);
        }

        private void drawLevelPicker(Canvas c, float cy, float scale) {
            float spacing = 270 * scale;
            c.save();
            rect.set(X(330), Y(cy - 140 * scale), X(1270), Y(cy + 140 * scale));
            c.clipRect(rect);
            for (int i = 0; i <= Math.min(levelCount - 1, unlocked + 1); i++) {
                float d = i - lvShown;
                if (Math.abs(d) > 2.2f) continue;
                float x = 800 + d * spacing + lvNudge * 18;
                float k = (1 - 0.28f * Math.min(1, Math.abs(d))) * scale;
                int a = (int) (255 * (1 - 0.55f * Math.min(1, Math.abs(d))));
                boolean locked = i > unlocked;
                c.save();
                c.scale(k, k, X(x), Y(cy));
                // 统一风格：深色描边 + 上亮下暗 + 高光
                float o = 4 * s;
                paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (a << 24));
                rect.set(X(x - 115) - o, Y(cy - 105) - o, X(x + 115) + o, Y(cy + 105) + o);
                c.drawRoundRect(rect, 30 * s + o, 30 * s + o, paint);
                int base = locked ? Color.rgb(161, 136, 127) : PICK_COL;
                paint.setColor((Toon.dark(base, 0.85f) & 0x00FFFFFF) | (a << 24));
                rect.set(X(x - 115), Y(cy - 105), X(x + 115), Y(cy + 105));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                paint.setColor((base & 0x00FFFFFF) | (a << 24));
                rect.set(X(x - 115), Y(cy - 105), X(x + 115), Y(cy + 92));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                paint.setColor(Color.argb(a * 70 / 255, 255, 255, 255));
                rect.set(X(x - 92), Y(cy - 96), X(x + 92), Y(cy - 80));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                if (Math.abs(d) < 0.5f && !locked) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6 * s);
                    paint.setColor(Color.argb(a, 255, 255, 255));
                    rect.set(X(x - 105), Y(cy - 95), X(x + 105), Y(cy + 83));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                text.setColor(Color.argb(a, 255, 255, 255));
                if (locked) {
                    text.setTextSize(70 * s);
                    c.drawText("🔒", X(x), Y(cy + 20), text);
                } else {
                    String ic = baby ? BABY_ICON[i] : LV_ICON[i];
                    text.setTextSize((ic.length() > 5 ? 44 : 54) * s);
                    c.drawText(ic, X(x), Y(cy - 24), text);
                    text.setTextSize(28 * s);
                    c.drawText(baby ? BABY_NAME[i] : LV_NAME[i], X(x), Y(cy + 30), text);
                    for (int st = 0; st < 3; st++)
                        drawStar(c, x - 44 + st * 44, cy + 60, 15, st < lvStars[i] ? Color.argb(a, 255, 241, 118) : Color.argb(a, 224, 214, 207));
                }
                c.restore();
            }
            c.restore();
            text.setTextSize(56 * scale * s);
            text.setColor(selLevel > 0 ? Ui.INK : Color.argb(50, 59, 42, 47));
            c.drawText("◀", X(360 - (lvNudge < 0 ? -lvNudge * 10 : 0)), Y(cy + 20), text);
            text.setColor(selLevel < unlocked ? Ui.INK : Color.argb(50, 59, 42, 47));
            c.drawText("▶", X(1240 + (lvNudge > 0 ? lvNudge * 10 : 0)), Y(cy + 20), text);
        }

        private void drawCard(Canvas c) {
            final int accent = ACCENT, titleCol = TITLE_COL, ink = Ui.INK, soft = 0xFF6D5A63;
            String mus = "▲ 音乐 " + (musicOn ? "开" : "关"), snd = "▼ 音效 " + (soundOn ? "开" : "关");
            text.setTextAlign(Paint.Align.CENTER);
            if (state == TITLE) {
                ui.beginCard(c, cardT * 0.4f, 1000, 680, accent);
                ui.title(c, "古诗填空", 800, 210, 74, titleCol);
                drawLevelPicker(c, 370, 1);
                ui.center(c, "⭐ " + totalStars + "　　🎁 " + stickers + "　　📅 " + streak + " 天", 800, 552, 36, ink);
                drawStickerStrip(c, 606);
                ui.button(c, 800, 685, 300, 74, "OK 开始", 0xFF4CAF50, 0.5f + 0.5f * (float) Math.sin(time * 4));
                ui.hints(c, 758, mus, snd);
                ui.endCard(c);
            } else if (state == PAUSE) {
                ui.beginCard(c, cardT * 0.4f, 1000, 560, accent);
                ui.title(c, "休息一下", 800, 285, 74, titleCol);
                ui.button(c, 800, 395, 320, 90, "OK 继续", 0xFF4CAF50, 1);
                ui.center(c, "◀ 🔄 重新来", 800, 505, 38, ink);
                ui.center(c, "返回 🚪 退出", 800, 565, 38, soft);
                ui.hints(c, 650, mus, snd);
                ui.endCard(c);
            } else {
                ui.beginCard(c, cardT * 0.4f, 1000, 680, accent);
                String title = earned == 3 ? "太棒啦！" : earned == 2 ? "真不错！" : "完成啦！";
                float tk = Math.max(0.01f, easeOutBack(clamp01(overT / 0.4f)));
                c.save(); c.scale(tk, tk, X(800), Y(190));
                ui.title(c, title, 800, 212, 70, titleCol);
                c.restore();
                ui.stars(c, 800, 305, earned, 3, overT - 0.2f);
                float sk = easeOutBack(clamp01((overT - 0.6f - earned * 0.28f - 0.2f) / 0.4f));
                if (sk > 0 && earnedSticker != null) {
                    float wig = (float) Math.sin(overT * 3) * 6;
                    c.save(); c.rotate(wig, X(800), Y(440)); c.scale(sk, sk, X(800), Y(440));
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(800), Y(440), 70 * s, paint);
                    paint.setColor(Color.rgb(255, 248, 225));
                    c.drawCircle(X(800), Y(440), 66 * s, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    c.drawCircle(X(778), Y(414), 14 * s, paint);
                    text.setTextSize(84 * s);
                    text.setColor(Color.WHITE);
                    c.drawText(earnedSticker, X(800), Y(470), text);
                    c.restore();
                    int al = (int) (255 * clamp01(sk));
                    ui.center(c, newDay && streak > 1 ? "🎁 新贴纸！　📅 连续 " + streak + " 天" : "🎁 新贴纸！", 800, 545,
                            30, (ink & 0x00FFFFFF) | (al << 24));
                }
                drawLevelPicker(c, 640, 0.62f);
                ui.hints(c, 760, mus, snd, "OK ▶ 开始");
                ui.endCard(c);
            }
        }

        private void drawStickerStrip(Canvas c, float cy) {
            int n = Math.min(stickers, 10);
            if (n == 0) {
                ui.center(c, "🎁 过关送贴纸", 800, cy + 10, 30, 0xFF6D5A63);
                return;
            }
            text.setTextSize(44 * s);
            for (int i = 0; i < n; i++) {
                int idx = (stickers - n + i) % STICKERS.length;
                float x = 800 + (i - (n - 1) / 2f) * 64;
                float bob = (float) Math.sin(time * 2 + i) * 3;
                text.setColor(Color.WHITE);
                c.drawText(STICKERS[idx], X(x), Y(cy + 16 + bob), text);
            }
        }

        // ============================================================ 游戏本体

        private static final String[] LV_ICON = {"🌙 🐦", "🌸 🍃", "📜"};
        private static final String[] LV_NAME = {"五言小诗", "七言和数字", "诗人挑战"};
        private static final String[] BABY_ICON = {"🌙 🐦", "🌸 🍃"};
        private static final String[] BABY_NAME = {"五言小诗", "七言和数字"};
        private static final int NORMAL_ROUND = 3, BABY_ROUND = 2, STAR3 = 3, STAR2 = 8;
        private static final String HUD_ICON = "📜";
        private static final int HUD_COL = 0xFF5C6BC0, PICK_COL = 0xFF7E57C2, ACCENT = 0xFF9FA8DA, TITLE_COL = 0xFF3949AB;

        private static final int MAXC = 6, MAXCELL = 80, FALL = 0, BOUNCE = 1, DROP = 2;
        private static final float BASKET_Y = 772;
        private static final int INK = 0xFF3B2A2F, RED = 0xFFD84315;
        private static final String[] PRAISE = {"接住啦！", "真棒！", "对啦！", "好厉害！", "就是它！"};
        private static final String ALL_CHARS = PoemData.allChars();

        // 当前这首诗
        private int poem, nCell, nChar, nBlank, filled, wrongStreak, lastPoem = -1;
        private final String[] cellCh = new String[MAXCELL];
        private final float[] cellX = new float[MAXCELL], cellY = new float[MAXCELL];
        private final int[] cellBlank = new int[MAXCELL], cellSeq = new int[MAXCELL];
        private final String[] bChar = new String[8];
        private final boolean[] bFilled = new boolean[8];
        private final float[] bFillT = new float[8];
        private final int[] bCell = new int[8];
        private float cellSize, scrollL, scrollR, scrollT, scrollB, titleY;
        private boolean donePhase;
        private float qT, doneT, doneTotal, readStep;
        private int readIdx;
        private final java.util.ArrayList<Integer> bag = new java.util.ArrayList<>();

        // 云朵
        private final boolean[] cAct = new boolean[MAXC];
        private final float[] cx = new float[MAXC], cy = new float[MAXC], cvx = new float[MAXC], cvy = new float[MAXC],
                cph = new float[MAXC], cage = new float[MAXC];
        private final int[] cState = new int[MAXC];
        private final String[] cCh = new String[MAXC];
        private float spawnT, hintT, bgT;

        // 小狐狸和篮子
        private float px = 800, pvx, bumpT = 9;
        private boolean leftHeld, rightHeld;

        private void gameInit() {
            mascot = Critter.fox();
            mascot.lookFront = true;
        }

        private int idlePose() { return Math.abs(pvx) > 120 ? Toon.RUN : Toon.IDLE; }

        private boolean questionDone() { return donePhase; }

        private void releaseKeys() { leftHeld = rightHeld = false; }

        private void backdropUpdate(float dt) { bgT += dt; }

        // ------------------------------------------------------------ 出题

        private void onLevelStart() {
            bag.clear();
            lastPoem = -1;
            px = 800; pvx = 0;
        }

        private int nextPoem() {
            if (bag.isEmpty()) {
                bag.addAll(PoemData.pool(level));
                java.util.Collections.shuffle(bag, random);
            }
            if (bag.size() > 1 && bag.get(bag.size() - 1) == lastPoem) {
                int t = bag.remove(bag.size() - 1);
                bag.add(0, t);
            }
            lastPoem = bag.remove(bag.size() - 1);
            return lastPoem;
        }

        private void makeQuestion() {
            poem = nextPoem();
            java.util.ArrayList<int[]> bl = PoemData.blanks(poem, PoemData.blankCount(level, poem, baby), random);
            nBlank = bl.size();
            layout(bl);
            for (int i = 0; i < MAXC; i++) cAct[i] = false;
            donePhase = false; filled = 0; wrongStreak = 0; qT = 0; spawnT = 0.3f; hintT = 0; readIdx = 0;
            if (qIndex == 0) say("接住藏起来的字！", 2.8f);
        }

        /** 摆好每个字的位置：两句一行，上句“，”下句“。”。 */
        private void layout(java.util.ArrayList<int[]> bl) {
            int lines = PoemData.lineCount(poem), rows = lines / 2, maxLen = 0;
            for (int i = 0; i < lines; i++) maxLen = Math.max(maxLen, PoemData.line(poem, i).length());
            cellSize = Math.min(rows > 2 ? 62f : 78f, 1040f / (2 * maxLen + 1.1f));
            float pw = cellSize * 0.5f, rowH = cellSize * (rows > 2 ? 1.2f : 1.32f);
            scrollT = baby ? 172 : 105;   // 宝宝模式左上角多一个胶囊，诗卷往下让一让
            float rowsTop = scrollT + 112;
            scrollB = rowsTop + rows * rowH + 30;
            titleY = scrollT + 62;
            nCell = 0; nChar = 0;
            float maxW = 0;
            for (int r = 0; r < rows; r++) {
                String a = PoemData.line(poem, 2 * r), b = PoemData.line(poem, 2 * r + 1);
                float width = (a.length() + b.length()) * cellSize + 2 * pw;
                maxW = Math.max(maxW, width);
                float x = 800 - width / 2, y = rowsTop + r * rowH + rowH / 2;
                for (int part = 0; part < 2; part++) {
                    String l = part == 0 ? a : b;
                    for (int k = 0; k < l.length(); k++) {
                        cellCh[nCell] = String.valueOf(l.charAt(k));
                        cellX[nCell] = x + cellSize / 2; cellY[nCell] = y;
                        cellBlank[nCell] = -1; cellSeq[nCell] = nChar++;
                        for (int q = 0; q < bl.size(); q++) {
                            int[] p = bl.get(q);
                            if (p[0] == 2 * r + part && p[1] == k) {
                                cellBlank[nCell] = q;
                                bChar[q] = cellCh[nCell]; bFilled[q] = false; bFillT[q] = 9; bCell[q] = nCell;
                            }
                        }
                        nCell++;
                        x += cellSize;
                    }
                    cellCh[nCell] = part == 0 ? "，" : "。";
                    cellX[nCell] = x + pw / 2; cellY[nCell] = y;
                    cellBlank[nCell] = -1; cellSeq[nCell] = -1;
                    nCell++;
                    x += pw;
                }
            }
            scrollL = 800 - maxW / 2 - 80; scrollR = 800 + maxW / 2 + 80;
        }

        // ------------------------------------------------------------ 云朵

        private boolean needed(String ch) {
            for (int b = 0; b < nBlank; b++) if (!bFilled[b] && bChar[b].equals(ch)) return true;
            return false;
        }

        private void spawnCloud() {
            int slot = -1, active = 0;
            boolean haveNeed = false;
            for (int i = 0; i < MAXC; i++) {
                if (!cAct[i]) { if (slot < 0) slot = i; }
                else if (cState[i] == FALL) { active++; if (needed(cCh[i])) haveNeed = true; }
            }
            if (slot < 0 || active >= (baby ? 3 : 4)) return;
            String chr = null;
            if (!haveNeed || random.nextFloat() < (baby ? 0.7f : 0.45f)) {
                int b = random.nextInt(nBlank);
                for (int t = 0; t < nBlank; t++) {   // 优先挑还没有云在带着的字
                    int cand = (b + t) % nBlank;
                    if (bFilled[cand]) continue;
                    boolean carried = false;
                    for (int i = 0; i < MAXC; i++) if (cAct[i] && cState[i] == FALL && cCh[i].equals(bChar[cand])) carried = true;
                    if (!carried) { b = cand; break; }
                    b = cand;
                }
                chr = bChar[b];
            } else {
                for (int tries = 0; tries < 60 && chr == null; tries++) {
                    String ch = String.valueOf(ALL_CHARS.charAt(random.nextInt(ALL_CHARS.length())));
                    if (PoemData.inPoem(poem, ch.charAt(0))) continue;
                    boolean dup = false;
                    for (int i = 0; i < MAXC; i++) if (cAct[i] && cCh[i].equals(ch)) dup = true;
                    if (!dup) chr = ch;
                }
                if (chr == null) return;
            }
            float x = 0;
            for (int tries = 0; tries < 10; tries++) {
                x = 230 + random.nextFloat() * 1140;
                boolean ok = true;
                for (int i = 0; i < MAXC; i++) if (cAct[i] && cState[i] == FALL && cy[i] < scrollB + 190 && Math.abs(cx[i] - x) < 230) ok = false;
                if (ok) break;
            }
            cAct[slot] = true; cState[slot] = FALL; cCh[slot] = chr;
            cx[slot] = x; cy[slot] = scrollB + 10; cvx[slot] = 0;
            cvy[slot] = ((baby ? 92 : 118) + level * 12 + random.nextFloat() * 22) * (scrollB > 520 ? 0.82f : 1f);
            cph[slot] = random.nextFloat() * 6; cage[slot] = 0;
        }

        private float cloudX(int i) { return cx[i] + (float) Math.sin(cage[i] * 1.5f + cph[i]) * 16; }

        private void catchCloud(int i) {
            String ch = cCh[i];
            int b = -1;
            for (int q = 0; q < nBlank; q++) if (!bFilled[q] && bChar[q].equals(ch)) { b = q; break; }
            bumpT = 0;
            if (b >= 0) {
                cAct[i] = false;
                bFilled[b] = true; bFillT[b] = 0; filled++; wrongStreak = 0; hintT = 0;
                int cell = bCell[b];
                sound(Sfx.POP);
                if (sfx != null && soundOn) sfx.count(Math.min(11, 2 + filled * 2));
                sparks(cellX[cell], cellY[cell], 12, Color.rgb(255, 202, 40));
                happyT = 0; mascot.jump(1);
                if (filled >= nBlank) finishPoem();
                else say(PRAISE[random.nextInt(PRAISE.length)], 1.3f);
            } else {
                cState[i] = BOUNCE; cage[i] = 0;
                cvx[i] = (cloudX(i) < px ? -1 : 1) * 260; cvy[i] = -300;
                cx[i] = cloudX(i);
                mistakes++; wrongStreak++;
                sound(Sfx.OOPS); oopsT = 0; mascot.poke();
                if (wrongStreak >= 2) { hintT = 8; say("接亮亮的字云！", 2.4f); }
                else say("这朵不是，再试试！", 1.8f);
            }
        }

        private void finishPoem() {
            donePhase = true; doneT = 0; readIdx = 0;
            readStep = Math.min(0.11f, 3.0f / nChar);
            doneTotal = 0.9f + nChar * readStep + 1.4f;
            sound(Sfx.RIGHT);
            happyT = 0;
            say(PoemData.P[poem][1] + "代 " + PoemData.P[poem][2] + " 的诗，真棒！", 3f);
            ui.fx.burst(800, (scrollT + scrollB) / 2, 0, 20, Ui.Fx.CONFETTI);
            for (int i = 0; i < MAXC; i++) if (cAct[i] && cState[i] == FALL) cState[i] = DROP;
        }

        // ------------------------------------------------------------ 输入

        private boolean playKey(int k, int repeat) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { leftHeld = true; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { rightHeld = true; return true; }
            if (repeat > 0) return true;
            if (donePhase) {
                if (isOk(k) && doneT > 1.5f && doneT < doneTotal - 0.4f) doneT = doneTotal - 0.4f;
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP) {
                hintT = 8; say("接亮亮的字云！", 2.2f); sound(Sfx.TICK);
                return true;
            }
            return isOk(k) || k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        private void playKeyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) leftHeld = false;
            else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) rightHeld = false;
        }

        // ------------------------------------------------------------ 更新

        private void playUpdate(float dt) {
            qT += dt; bumpT += dt;
            if (hintT > 0) hintT -= dt;
            // 小狐狸：按住加速，松开滑一小段停下
            float target = ((rightHeld ? 1 : 0) - (leftHeld ? 1 : 0)) * 760f;
            pvx = approach(pvx, target, target == 0 ? 11 : 7, dt);
            px += pvx * dt;
            if (px < 130) { px = 130; pvx = 0; }
            if (px > 1470) { px = 1470; pvx = 0; }
            if (Math.abs(pvx) > 40) mascot.face = pvx > 0 ? 1 : -1;
            mascot.lookFront = Math.abs(pvx) < 50;
            for (int b = 0; b < nBlank; b++) bFillT[b] += dt;
            // 云朵
            if (!donePhase && qT > 0.9f) {
                spawnT -= dt;
                if (spawnT <= 0) { spawnCloud(); spawnT = baby ? 1.9f : 1.45f; }
            }
            float half = baby ? 125 : 100;
            for (int i = 0; i < MAXC; i++) {
                if (!cAct[i]) continue;
                cage[i] += dt;
                if (cState[i] == FALL) {
                    cy[i] += cvy[i] * dt;
                    if (cage[i] > 0.4f && cy[i] >= BASKET_Y - 45 && cy[i] <= BASKET_Y + 25 && Math.abs(cloudX(i) - px) < half) catchCloud(i);
                    else if (cy[i] > BASKET_Y + 25) { cState[i] = DROP; cx[i] = cloudX(i); cage[i] = 0; }
                } else if (cState[i] == DROP) {
                    cy[i] += (cvy[i] + 60) * dt;
                    if (cy[i] > 960) cAct[i] = false;
                } else {
                    cx[i] += cvx[i] * dt; cy[i] += cvy[i] * dt; cvy[i] += 900 * dt;
                    if (cage[i] > 0.9f) cAct[i] = false;
                }
            }
            if (donePhase) {
                doneT += dt;
                while (readIdx < nChar && doneT >= 0.9f + readIdx * readStep) {
                    if (sfx != null && soundOn) sfx.count(readIdx % 12);
                    readIdx++;
                }
                if (doneT >= doneTotal) nextQuestion();
            }
        }

        // ------------------------------------------------------------ 绘制

        private void drawBackdrop(Canvas c) {
            ui.sky(c, Color.rgb(197, 202, 233), Color.rgb(255, 243, 224));
            // 月亮和远山
            paint.setColor(Color.argb(110, 255, 249, 196));
            c.drawCircle(X(1400), Y(150 + 4 * (float) Math.sin(bgT)), 74 * s, paint);
            paint.setColor(Color.rgb(255, 245, 157));
            c.drawCircle(X(1400), Y(150 + 4 * (float) Math.sin(bgT)), 54 * s, paint);
            for (int i = 0; i < 3; i++) ui.cloud(c, ((bgT * (6 + i * 3) + i * 700) % 2000) - 200, 520 + i * 40, 240, 120);
            paint.setColor(Color.rgb(159, 168, 218));
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(700 - 80 * (float) Math.abs(Math.sin(x / 300 + 1)) - 16 * (float) Math.sin(x / 80)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(129, 199, 132));
            rect.set(X(-300), Y(845), X(1900), Y(1400));
            c.drawOval(rect, paint);
        }

        private void drawPuff(Canvas c, float x, float y, float r, float k) {
            c.save();
            c.scale(k, k, X(x), Y(y));
            paint.setColor(0xFF64B5F6);
            c.drawCircle(X(x - 0.55f * r), Y(y + 0.12f * r), 0.84f * r * s, paint);
            c.drawCircle(X(x + 0.55f * r), Y(y + 0.12f * r), 0.84f * r * s, paint);
            c.drawCircle(X(x), Y(y - 0.22f * r), 1.0f * r * s, paint);
            paint.setColor(0xFFBBDEFB);
            c.drawCircle(X(x - 0.55f * r), Y(y + 0.12f * r), 0.78f * r * s, paint);
            c.drawCircle(X(x + 0.55f * r), Y(y + 0.12f * r), 0.78f * r * s, paint);
            c.drawCircle(X(x), Y(y - 0.22f * r), 0.94f * r * s, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(X(x - 0.2f * r), Y(y - 0.5f * r), 0.28f * r * s, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(r * 1.25f * s);
            text.setColor(Color.WHITE);
            c.drawText("？", X(x), Y(y + 0.38f * r), text);
            c.restore();
        }

        private void drawScroll(Canvas c) {
            float f = easeOutCubic(clamp01(qT / 0.8f));
            float half = (scrollR - scrollL) / 2 * f;
            if (half < 4) return;
            float l = 800 - half, r = 800 + half, t = scrollT, b = scrollB;
            c.save();
            rect.set(X(l - 6), Y(t - 20), X(r + 6), Y(b + 20));
            c.clipRect(rect);
            ui.panel(c, l, t, r, b, 18, 0xFFFFF8E1);
            // 纸上的细边
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * s);
            paint.setColor(0xFFE0C9A0);
            rect.set(X(l + 14), Y(t + 12), X(r - 14), Y(b - 12));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            if (f > 0.6f) {
                float a = clamp01((f - 0.6f) / 0.4f);
                int al = (int) (255 * a);
                String[] p = PoemData.P[poem];
                ui.label(c, p[0], 800 - 20, titleY, p[0].length() > 6 ? 42 : 50, (0x5D4037 & 0xFFFFFF) | (al << 24), 0, Paint.Align.CENTER);
                ui.label(c, "【" + p[1] + "】" + p[2], 800 - 20, titleY + 42, 30, (0x8D6E63 & 0xFFFFFF) | (al << 24), 0, Paint.Align.CENTER);
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(70 * s);
                text.setColor(Color.WHITE);
                c.drawText(p[3], X(r - 100), Y(titleY + 30), text);
                drawCells(c, al);
            }
            c.restore();
            // 两头的轴
            drawRod(c, l - 4, t, b);
            drawRod(c, r + 4, t, b);
        }

        private void drawRod(Canvas c, float x, float t, float b) {
            ui.panel(c, x - 14, t - 14, x + 14, b + 14, 14, 0xFFA1887F);
            paint.setColor(0xFF6D4C41);
            rect.set(X(x - 20), Y(t - 20), X(x + 20), Y(t - 4));
            c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            rect.set(X(x - 20), Y(b + 4), X(x + 20), Y(b + 20));
            c.drawRoundRect(rect, 7 * s, 7 * s, paint);
        }

        private void drawCells(Canvas c, int al) {
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < nCell; i++) {
                float x = cellX[i], y = cellY[i];
                int b = cellBlank[i];
                if (cellSeq[i] < 0) {   // 标点
                    text.setTextSize(cellSize * 0.8f * s);
                    text.setColor((INK & 0xFFFFFF) | (al << 24));
                    c.drawText(cellCh[i], X(x), Y(y + cellSize * 0.42f), text);
                    continue;
                }
                float scale = 1, lift = 0;
                int col = INK;
                if (b >= 0 && !bFilled[b]) {
                    float wob = 1 + 0.04f * (float) Math.sin(time * 3 + i);
                    drawPuff(c, x, y, cellSize * 0.5f, wob);
                    continue;
                }
                if (b >= 0) {   // 刚补上的字：弹出来，朱红色
                    float t = bFillT[b];
                    scale = Math.max(0.01f, easeOutBack(clamp01(t / 0.45f)));
                    col = RED;
                    if (t < 0.5f) {
                        paint.setColor(Color.argb((int) (140 * (1 - t / 0.5f)), 255, 241, 118));
                        c.drawCircle(X(x), Y(y), cellSize * (0.5f + t) * s, paint);
                    }
                }
                if (donePhase) {
                    float t = doneT - (0.9f + cellSeq[i] * readStep);
                    float bounce = (float) Math.sin(Math.PI * clamp01(t / 0.4f));
                    scale *= 1 + 0.28f * bounce;
                    lift = 12 * bounce;
                    col = mix(col, 0xFFFF6F00, bounce);
                }
                c.save();
                c.scale(scale, scale, X(x), Y(y - lift));
                text.setTextSize(cellSize * 0.9f * s);
                text.setColor(col);
                c.drawText(cellCh[i], X(x), Y(y - lift + cellSize * 0.32f), text);
                c.restore();
            }
        }

        private static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private void drawPlay(Canvas c) {
            drawScroll(c);
            float w = baby ? 280 : 240;
            for (int i = 0; i < MAXC; i++) {
                if (!cAct[i]) continue;
                float x = cState[i] == FALL ? cloudX(i) : cx[i], y = cy[i];
                float a = cState[i] == FALL ? clamp01(cage[i] / 0.4f)
                        : cState[i] == DROP ? clamp01(1 - (y - BASKET_Y) / 150f) : clamp01(1 - cage[i] / 0.9f);
                if (a <= 0) continue;
                boolean need = cState[i] == FALL && hintT > 0 && needed(cCh[i]);
                if (need) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 8);
                    paint.setColor(Color.argb((int) (a * (110 + 90 * g)), 255, 241, 118));
                    c.drawCircle(X(x), Y(y), (w * 0.52f + 8 * g) * s, paint);
                }
                float sq = cState[i] == BOUNCE ? 1 + 0.15f * (float) Math.sin(cage[i] * 30) : 1;
                c.save();
                c.scale(sq, 1 / sq, X(x), Y(y));
                ui.cloud(c, x, y, w, (int) (255 * a));
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(w * 0.42f * s);
                text.setColor(Color.argb((int) (255 * a), 55, 71, 79));
                c.drawText(cCh[i], X(x), Y(y + w * 0.15f), text);
                c.restore();
            }
            if (qIndex == 0 && filled == 0 && qT > 1.5f && qT < 14) {
                float a = 0.6f + 0.4f * (float) Math.sin(time * 3);
                ui.center(c, "◀ ▶ 移动篮子，接住字云", 800, 884, 32, Color.argb((int) (230 * a), 69, 39, 160));
            }
        }

        private void drawMascot(Canvas c) {
            float jump = happyT < 0.7f ? (float) Math.sin(Math.PI * happyT / 0.7f) * 50 : 0;
            if (state != PLAY) px = approach(px, 800, 6, 0.016f);
            mascot.draw(c, X(px), Y(852 - jump), 240 * s);
            // 篮子：被接住时压扁回弹
            float bk = bumpT < 0.4f ? 1 + 0.12f * (float) Math.sin(Math.PI * bumpT / 0.4f) : 1;
            float by = 800 - jump, hw = baby ? 112 : 94;
            c.save();
            c.scale(bk, 2 - bk, X(px), Y(by + 30));
            paint.setColor(Toon.OUTLINE);
            path.reset();
            path.moveTo(X(px - hw - 4), Y(by - 36)); path.lineTo(X(px + hw + 4), Y(by - 36));
            path.lineTo(X(px + hw * 0.72f + 4), Y(by + 34)); path.lineTo(X(px - hw * 0.72f - 4), Y(by + 34)); path.close();
            c.drawPath(path, paint);
            paint.setColor(0xFFA1887F);
            path.reset();
            path.moveTo(X(px - hw), Y(by - 32)); path.lineTo(X(px + hw), Y(by - 32));
            path.lineTo(X(px + hw * 0.72f), Y(by + 30)); path.lineTo(X(px - hw * 0.72f), Y(by + 30)); path.close();
            c.drawPath(path, paint);
            paint.setColor(0xFF8D6E63);
            for (int i = -2; i <= 2; i++) c.drawRect(X(px + i * hw * 0.38f - 3), Y(by - 30), X(px + i * hw * 0.38f + 3), Y(by + 28), paint);
            c.drawRect(X(px - hw * 0.9f), Y(by - 2), X(px + hw * 0.9f), Y(by + 5), paint);
            paint.setColor(Toon.OUTLINE);
            rect.set(X(px - hw - 10), Y(by - 46), X(px + hw + 10), Y(by - 26));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(0xFFBCAAA4);
            rect.set(X(px - hw - 6), Y(by - 43), X(px + hw + 6), Y(by - 29));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            c.restore();
            drawBubble(c, px, 852 - 330 - jump * 0.3f);
        }
    }
}
