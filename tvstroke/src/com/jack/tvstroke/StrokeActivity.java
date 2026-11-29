package com.jack.tvstroke;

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
 * 笔画笔顺：小猫“墨墨”教你一笔一笔写字。田字格里浅灰色的字，所有笔画都在，要按笔顺一笔一笔选出来写。
 * ◀ ▶ 在还没写的笔画之间切换（被选中的笔画橙色闪动），OK 写这一笔：
 * 选对了，笔画像毛笔一样一点点描出来、冒出笔画序号；选错了，那一笔轻轻晃一下；连错两次，下一笔会绿光闪闪提示。
 * 全部写完，字变成彩色，右边的图片揭开，显示拼音和笔画名称。
 * 宝宝模式：只有一二笔和三笔的字，下一笔一直亮着提示，每关 4 个字，进度单独存。
 */
public class StrokeActivity extends Activity {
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
            prefs = context.getSharedPreferences("stroke", Context.MODE_PRIVATE);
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
                    c.drawText(ic, X(x), Y(cy - 14), text);
                    text.setTextSize(30 * s);
                    c.drawText(baby ? BABY_NAME[i] : LV_NAME[i], X(x), Y(cy + 38), text);
                    for (int st = 0; st < 3; st++)
                        drawStar(c, x - 44 + st * 44, cy + 70, 17, st < lvStars[i] ? Color.argb(a, 255, 241, 118) : Color.argb(a, 224, 214, 207));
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
                ui.title(c, "笔画笔顺", 800, 210, 74, titleCol);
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

        private static final String[] LV_ICON = {"一 二", "三 大", "日 水", "田 米", "📝"};
        private static final String[] LV_NAME = {"一二笔", "三笔字", "四笔字", "多笔画", "全部字"};
        private static final String[] BABY_ICON = {"一 二", "三 大"};
        private static final String[] BABY_NAME = {"一二笔", "三笔字"};
        private static final int NORMAL_ROUND = 6, BABY_ROUND = 4, STAR3 = 2, STAR2 = 6;
        private static final String HUD_ICON = "🖌";
        private static final int HUD_COL = 0xFFEF6C00, PICK_COL = 0xFFFF7043, ACCENT = 0xFFFFB74D, TITLE_COL = 0xFFD84315;

        private static final int ASK = 0, DRAW = 1, DONE = 2;
        private static final float GX = 320, GY = 200, GS = 5.4f;
        private static final int INK = 0xFF3B2A2F, GHOST = 0xFFD7DEE2;
        private static final int[] PAL = {0xFFEF5350, 0xFFFFA726, 0xFF66BB6A, 0xFF42A5F5, 0xFFAB47BC, 0xFFEC407A};
        private static final String[] PRAISE = {"写得真好！", "真棒！", "笔顺对啦！", "漂亮的字！", "好厉害！"};

        private int phase, ch, nStr, next, sel, drawing = -1, hintS = -1, wrongStreak, shakeS = -1, lastCh = -1;
        private final boolean[] drawn = new boolean[6];
        private final float[][] px = new float[6][400], py = new float[6][400];
        private final int[] pn = new int[6], kindOf = new int[6], order = new int[6];
        private final float[] cxs = new float[6], cys = new float[6];
        private String[] names;
        private final java.util.ArrayList<Integer> bag = new java.util.ArrayList<>();
        private float qT, phaseT, shakeT = 9, drawDur, bgT;
        private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);

        private void gameInit() {
            mascot = Critter.cat();
            mascot.lookFront = true;
            dash.setStyle(Paint.Style.STROKE);
            dash.setPathEffect(new android.graphics.DashPathEffect(new float[]{18, 14}, 0));
            dash.setStrokeCap(Paint.Cap.ROUND);
        }

        private int idlePose() { return phase == ASK && phaseT > 8 ? Toon.THINK : Toon.IDLE; }

        private boolean questionDone() { return phase == DONE; }

        private void releaseKeys() { }

        private void backdropUpdate(float dt) { bgT += dt; }

        // ------------------------------------------------------------ 出题

        private void onLevelStart() {
            bag.clear();
            lastCh = -1;
        }

        private int nextCh() {
            if (bag.isEmpty()) {
                bag.addAll(StrokeData.pool(level));
                java.util.Collections.shuffle(bag, random);
            }
            if (bag.size() > 1 && bag.get(bag.size() - 1) == lastCh) {
                int t = bag.remove(bag.size() - 1);
                bag.add(0, t);
            }
            lastCh = bag.remove(bag.size() - 1);
            return lastCh;
        }

        private void makeQuestion() {
            ch = nextCh();
            names = StrokeData.names(ch);
            String[] ps = StrokeData.paths(ch);
            nStr = names.length;
            for (int k = 0; k < nStr; k++) {
                pn[k] = StrokeData.sample(ps[k], 2f, px[k], py[k]);
                kindOf[k] = StrokeData.kind(names[k]);
                float sx = 0, sy = 0;
                for (int i = 0; i < pn[k]; i++) { sx += px[k][i]; sy += py[k][i]; }
                cxs[k] = sx / pn[k]; cys[k] = sy / pn[k];
                drawn[k] = false;
                order[k] = k;
            }
            for (int i = 1; i < nStr; i++) {   // 按位置从左到右排，◀ ▶ 就是这个顺序
                int v = order[i], j = i - 1;
                while (j >= 0 && (cxs[order[j]] > cxs[v] + 4 || (Math.abs(cxs[order[j]] - cxs[v]) <= 4 && cys[order[j]] > cys[v]))) { order[j + 1] = order[j]; j--; }
                order[j + 1] = v;
            }
            next = 0; drawing = -1; wrongStreak = 0; shakeS = -1; shakeT = 9;
            hintS = baby ? 0 : -1;
            sel = order[nStr / 2];
            phase = ASK; qT = 0; phaseT = 0;
            if (qIndex == 0) say("先写哪一笔？", 2.6f);
        }

        private int posOf(int stroke) {
            for (int i = 0; i < nStr; i++) if (order[i] == stroke) return i;
            return 0;
        }

        private void moveSel(int d) {
            int pos = posOf(sel);
            for (int step = 1; step <= nStr; step++) {
                int p = ((pos + d * step) % nStr + nStr) % nStr;
                int k = order[p];
                if (!drawn[k]) {
                    if (k != sel) { sel = k; sound(Sfx.MOVE); }
                    return;
                }
            }
        }

        private void choose() {
            if (sel == next) {
                phase = DRAW; drawing = sel; phaseT = 0;
                drawDur = 0.4f + (pn[sel] - 1) * 2f / 170f;
                sound(Sfx.WHOOSH);
                hintS = -1;
            } else {
                mistakes++; wrongStreak++;
                shakeS = sel; shakeT = 0;
                sound(Sfx.OOPS);
                oopsT = 0;
                mascot.poke();
                if (wrongStreak >= 2) {
                    hintS = next; sel = next;
                    say("看亮亮的！", 2.4f);
                } else say("再想想～", 2.2f);
            }
        }

        private void finishStroke() {
            drawn[drawing] = true;
            int k = drawing;
            sound(Sfx.POP);
            if (sfx != null && soundOn) sfx.count(Math.min(11, next));
            sparks(GX + px[k][pn[k] - 1] * GS, GY + py[k][pn[k] - 1] * GS, 6, Color.rgb(255, 183, 77));
            next++;
            drawing = -1;
            wrongStreak = 0;
            if (next >= nStr) {
                phase = DONE; phaseT = 0;
                sound(Sfx.RIGHT);
                happyT = 0;
                mascot.jump(1);
                say(PRAISE[random.nextInt(PRAISE.length)], 2.2f);
                sparks(GX + 270, GY + 270, 24, Color.rgb(255, 235, 59));
                ui.fx.burst(GX + 270, GY + 270, 0, 18, Ui.Fx.CONFETTI);
            } else {
                phase = ASK; phaseT = 0;
                int pos = posOf(k);
                for (int step = 1; step <= nStr; step++) {
                    int c2 = order[(pos + step) % nStr];
                    if (!drawn[c2]) { sel = c2; break; }
                }
                hintS = baby ? next : -1;
            }
        }

        // ------------------------------------------------------------ 输入

        private boolean playKey(int k, int repeat) {
            if (repeat > 0) return true;
            if (phase == DONE) {
                if (isOk(k) && phaseT > 1.4f && phaseT < 3.4f) phaseT = 3.4f;
                return true;
            }
            if (phase != ASK || qT < 0.5f) return true;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { moveSel(-1); return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { moveSel(1); return true; }
            if (k == KeyEvent.KEYCODE_DPAD_UP) {
                hintS = next; say("看亮亮的！", 2.2f); sound(Sfx.TICK);
                return true;
            }
            if (isOk(k)) { choose(); return true; }
            return k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        private void playKeyUp(int k) { }

        // ------------------------------------------------------------ 更新

        private void playUpdate(float dt) {
            qT += dt; phaseT += dt; shakeT += dt;
            if (phase == DRAW && phaseT >= drawDur) finishStroke();
            else if (phase == DONE) {
                if (phaseT > 0.9f && phaseT - dt <= 0.9f) sound(Sfx.STAR);
                if (phaseT > 3.4f) nextQuestion();
            }
        }

        // ------------------------------------------------------------ 绘制

        private void drawBackdrop(Canvas c) {
            ui.sky(c, Color.rgb(255, 248, 225), Color.rgb(255, 224, 178));
            // 水墨远山
            paint.setColor(Color.rgb(239, 214, 190));
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(640 - 90 * (float) Math.abs(Math.sin(x / 330 + 0.5)) - 20 * (float) Math.sin(x / 90)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(224, 190, 160));
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(760 - 50 * (float) Math.abs(Math.sin(x / 240 + 2)) ));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            // 飘着的云
            for (int i = 0; i < 2; i++) ui.cloud(c, ((bgT * (7 + i * 4) + i * 900) % 2000) - 200, 130 + i * 60, 200, 150);
        }

        private float rad(int kind, float t) {
            float r = 3.4f;
            switch (kind) {
                case 1: return r * (1.1f - 0.8f * t);
                case 2: return r * (0.45f + 0.65f * Math.min(1, t * 1.1f));
                case 3: return r * (1.25f - 0.75f * t);
                default: { float e = Math.min(t, 1 - t) / 0.1f; return r * (0.72f + 0.28f * clamp01(e)); }
            }
        }

        private static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        /** 用一串圆点画出一笔（像毛笔），frac 是已经写出来的比例。 */
        private void brush(Canvas c, int k, float frac, int color, float mul, float dx) {
            int n = pn[k];
            int cnt = Math.max(1, Math.min(n, (int) Math.ceil(n * frac)));
            paint.setColor(color);
            for (int i = 0; i < cnt; i++) {
                float t = n > 1 ? i / (n - 1f) : 0;
                c.drawCircle(X(GX + px[k][i] * GS + dx), Y(GY + py[k][i] * GS), rad(kindOf[k], t) * mul * GS * s, paint);
            }
        }

        private void drawPlay(Canvas c) {
            float k = easeOutBack(clamp01(qT / 0.5f));
            float gcx = GX + 270, gcy = GY + 270;
            c.save();
            c.scale(k, k, X(gcx), Y(gcy));
            ui.panel(c, GX - 14, GY - 14, GX + 554, GY + 554, 30, Color.WHITE);
            // 田字格
            dash.setStrokeWidth(3 * s);
            dash.setColor(Color.rgb(239, 154, 154));
            c.drawLine(X(gcx), Y(GY + 6), X(gcx), Y(GY + 534), dash);
            c.drawLine(X(GX + 6), Y(gcy), X(GX + 534), Y(gcy), dash);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.rgb(229, 115, 115));
            rect.set(X(GX), Y(GY), X(GX + 540), Y(GY + 540));
            c.drawRect(rect, paint);
            paint.setStyle(Paint.Style.FILL);
            // 还没写的笔画：浅灰
            for (int i = 0; i < nStr; i++) if (!drawn[i] && i != drawing) brush(c, i, 1, GHOST, 0.88f, shakeOffset(i));
            // 提示（绿）和选中（橙）
            if (phase == ASK) {
                float pulse = 0.5f + 0.5f * (float) Math.sin(time * 7);
                if (hintS >= 0 && !drawn[hintS]) brush(c, hintS, 1, mix(0xFFA5D6A7, 0xFF43A047, pulse), 1.3f, shakeOffset(hintS));
                if (!drawn[sel]) {
                    brush(c, sel, 1, mix(0xFFFFB74D, 0xFFFF6D00, pulse), 1.08f, shakeOffset(sel));
                    // 起笔点
                    paint.setColor(Color.WHITE);
                    c.drawCircle(X(GX + px[sel][0] * GS + shakeOffset(sel)), Y(GY + py[sel][0] * GS), 7 * s, paint);
                    paint.setColor(Color.rgb(67, 160, 71));
                    c.drawCircle(X(GX + px[sel][0] * GS + shakeOffset(sel)), Y(GY + py[sel][0] * GS), 4.5f * s, paint);
                }
            }
            // 写好的笔画
            boolean done = phase == DONE;
            for (int i = 0; i < nStr; i++) {
                if (!drawn[i]) continue;
                float ct = done ? clamp01((phaseT - 0.15f - i * 0.12f) / 0.5f) : 0;
                float bounce = done ? 1 + 0.05f * (float) Math.sin(Math.PI * clamp01((phaseT - i * 0.1f) / 0.5f)) : 1;
                brush(c, i, 1, mix(INK, PAL[i % PAL.length], ct), bounce, 0);
            }
            if (phase == DRAW) {
                float p = easeInOutCubic(clamp01(phaseT / drawDur));
                brush(c, drawing, p, INK, 1, 0);
                int n = pn[drawing];
                int tip = Math.max(0, Math.min(n - 1, (int) (p * (n - 1))));
                paint.setColor(Color.rgb(255, 143, 0));
                c.drawCircle(X(GX + px[drawing][tip] * GS), Y(GY + py[drawing][tip] * GS), 9 * s, paint);
            }
            // 笔画序号小圆点
            if (!done) {
                for (int i = 0; i < nStr; i++) {
                    if (!drawn[i]) continue;
                    float bx = GX + px[i][0] * GS, by = GY + py[i][0] * GS;
                    float bk = easeOutBack(clamp01((i == next - 1 ? phaseT : 1) / 0.3f));
                    c.save();
                    c.scale(bk, bk, X(bx), Y(by));
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(bx), Y(by), 19 * s, paint);
                    paint.setColor(Color.rgb(255, 152, 0));
                    c.drawCircle(X(bx), Y(by), 16 * s, paint);
                    text.setTextAlign(Paint.Align.CENTER);
                    text.setTextSize(24 * s);
                    text.setColor(Color.WHITE);
                    c.drawText(String.valueOf(i + 1), X(bx), Y(by + 8.5f), text);
                    c.restore();
                }
            }
            c.restore();
            drawPanel(c);
            if (phase == ASK && qT > 1.4f && qIndex == 0 && wrongStreak == 0 && next == 0) {
                float a = 0.6f + 0.4f * (float) Math.sin(time * 3);
                ui.center(c, "◀ ▶ 选笔画　OK 写下去", 800, 868, 32, Color.argb((int) (230 * a), 121, 85, 72));
            }
        }

        private float shakeOffset(int stroke) {
            if (stroke != shakeS || shakeT > 0.5f) return 0;
            return (float) Math.sin(shakeT * 44) * 9f * (1 - shakeT / 0.5f);
        }

        /** 右边：图片卡、第几笔、笔画名。 */
        private void drawPanel(Canvas c) {
            String[] e = StrokeData.E[ch];
            float in = easeOutBack(clamp01((qT - 0.2f) / 0.5f));
            boolean done = phase == DONE;
            c.save();
            c.scale(in, in, X(1190), Y(330));
            ui.panel(c, 1040, 180, 1340, 480, 36, Color.WHITE);
            text.setTextAlign(Paint.Align.CENTER);
            if (done) {
                float k = easeOutBack(clamp01((phaseT - 0.6f) / 0.5f));
                float hop = 14 * (float) Math.sin(Math.PI * clamp01((phaseT - 0.6f) / 0.5f));
                c.save();
                c.scale(k, k, X(1190), Y(330));
                text.setTextSize(160 * s);
                text.setColor(Color.WHITE);
                c.drawText(e[2], X(1190), Y(375 - hop), text);
                c.restore();
            } else {
                text.setTextSize(150 * s);
                text.setColor(Color.argb((int) (150 + 100 * Math.sin(time * 4)), 255, 152, 0));
                c.drawText("?", X(1190), Y(380), text);
            }
            c.restore();
            if (done) {
                float k = easeOutBack(clamp01((phaseT - 0.5f) / 0.45f));
                c.save();
                c.scale(k, k, X(1190), Y(560));
                ui.title(c, e[0] + "　" + e[1], 1190, 585, 72, 0xFFD84315);
                c.restore();
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < nStr; i++) { if (i > 0) sb.append(" → "); sb.append(names[i]); }
                float k2 = clamp01((phaseT - 1.0f) / 0.4f);
                ui.center(c, sb.toString(), 1190, 665, nStr >= 5 ? 34 : 40, (0x00FFFFFF & 0x6D5A63) | ((int) (255 * k2) << 24));
                ui.center(c, "共 " + nStr + " 笔", 1190, 725, 36, (0x00FFFFFF & 0x6D5A63) | ((int) (255 * k2) << 24));
            } else {
                float k = easeOutBack(clamp01((qT - 0.5f) / 0.4f));
                c.save();
                c.scale(k, k, X(1190), Y(590));
                ui.pill(c, 1030, 560, 320, "✏", "第 " + Math.min(nStr, next + 1) + " 笔", 0xFFFF8A65, 0);
                c.restore();
                // 笔画进度点
                for (int i = 0; i < nStr; i++) {
                    float x = 1190 + (i - (nStr - 1) / 2f) * 46;
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(x), Y(660), 15 * s, paint);
                    paint.setColor(i < next ? Color.rgb(255, 152, 0) : i == next ? Color.rgb(255, 241, 118) : Color.rgb(236, 239, 241));
                    c.drawCircle(X(x), Y(660), 12 * s, paint);
                }
                if (phase == ASK && qT > 0.7f) {
                    // 选中那一笔叫什么
                    ui.panel(c, 1040, 700, 1340, 780, 40, Color.WHITE);
                    ui.center(c, "这一笔：" + names[sel], 1190, 755, 44, 0xFF6D4C41);
                }
            }
        }

        private void drawMascot(Canvas c) {
            float jump = happyT < 0.7f ? (float) Math.sin(Math.PI * happyT / 0.7f) * 60 : 0;
            mascot.draw(c, X(150), Y(835 - jump), 250 * s);
            drawBubble(c, 150, 835 - 330 - jump * 0.3f);
        }
    }
}
