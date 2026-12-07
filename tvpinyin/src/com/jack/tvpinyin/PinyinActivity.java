package com.jack.tvpinyin;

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
 * 拼音拼读：小兔“跳跳”看着一列小火车。车头后面挂着声母（或韵母）车厢，空位等你挂上对的另一半。
 * ◀ ▶ 选下面铁轨上的车厢，OK 挂上去；拼对了，火车开动，露出整体认读音节、汉字和图片。
 * 拼不成的车厢会轻轻晃一下退回去、变灰；连错两次，对的那节车厢会亮起来（▲ 也能随时提示）。
 * 最后一关会反过来：车厢上是韵母，要挂对声母。
 * 宝宝模式：只有 2 节车厢可选，图片一开始就看得见，每关 6 题，进度单独存。
 */
public class PinyinActivity extends Activity {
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
            prefs = context.getSharedPreferences("pinyin", Context.MODE_PRIVATE);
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
                ui.title(c, "拼音拼读", 800, 210, 74, titleCol);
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

        private static final String[] LV_ICON = {"b p m f", "d t n l", "g k h", "j q x", "ai ei", "an ang", "🚂"};
        private static final String[] LV_NAME = {"声母 1", "声母 2", "声母 3", "声母 4", "复韵母", "鼻韵母", "大挑战"};
        private static final String[] BABY_ICON = {"b p m f", "d t n l", "g k h"};
        private static final String[] BABY_NAME = {"小火车 1", "小火车 2", "小火车 3"};
        private static final int NORMAL_ROUND = 8, BABY_ROUND = 6, STAR3 = 1, STAR2 = 4;
        private static final String HUD_ICON = "🚂";
        private static final int HUD_COL = 0xFF29B6F6, PICK_COL = 0xFF26A69A, ACCENT = 0xFF4FC3F7, TITLE_COL = 0xFF0288D1;

        private static final int ASK = 0, MOVE = 1, RIGHT = 2, WRONG = 3;
        private static final float TRAIN_Y = 330, OPT_Y = 690;
        private static final float ENGINE_X = 380, SLOT_A = 650, SLOT_B = 910, CARGO_X = 1170;
        private static final int INI_COL = 0xFFEF5350, RES_COL = 0xFF66BB6A, CARGO_COL = 0xFFFFA726;
        private static final int[] FIN_COL = {0xFF42A5F5, 0xFF26A69A, 0xFF7E57C2, 0xFF5C6BC0};
        private static final String[] PRAISE = {"拼对啦！", "真棒！", "火车开动！", "就是它！", "好厉害！"};

        private int phase, ent, nOpt, cIdx, sel, picked = -1, hint = -1, wrongStreak, lastEnt = -1;
        private boolean swap, revealed, exitSounded;
        private final String[] opt = new String[4];
        private final boolean[] gone = new boolean[4];
        private final java.util.ArrayList<Integer> bag = new java.util.ArrayList<>();
        private float qT, phaseT, selShown, wheel, cloudT, trainOff;
        private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);

        private void gameInit() {
            mascot = Critter.bunny();
            mascot.inner = Color.rgb(255, 171, 190);
            mascot.lookFront = true;
            dash.setStyle(Paint.Style.STROKE);
            dash.setPathEffect(new android.graphics.DashPathEffect(new float[]{22, 16}, 0));
            dash.setStrokeCap(Paint.Cap.ROUND);
        }

        private int idlePose() { return Toon.IDLE; }

        private boolean questionDone() { return phase == RIGHT; }

        private void releaseKeys() { }

        private void backdropUpdate(float dt) { cloudT += dt; }

        // ------------------------------------------------------------ 出题

        private void onLevelStart() {
            bag.clear();
            lastEnt = -1;
        }

        private int nextEnt() {
            if (bag.isEmpty()) {
                bag.addAll(PinyinData.pool(level));
                java.util.Collections.shuffle(bag, random);
            }
            if (bag.size() > 1 && bag.get(bag.size() - 1) == lastEnt) {
                int t = bag.remove(bag.size() - 1);
                bag.add(0, t);
            }
            lastEnt = bag.remove(bag.size() - 1);
            return lastEnt;
        }

        private void makeQuestion() {
            ent = nextEnt();
            int req = baby ? 2 : level < 3 ? 3 : 4;
            swap = !baby && level == PinyinData.SWAP_LEVEL && random.nextInt(100) < 45 && PinyinData.canSwap(ent, req);
            java.util.ArrayList<String> o = PinyinData.options(ent, swap, req, level, random);
            String correct = o.get(0);
            java.util.Collections.shuffle(o, random);
            nOpt = o.size();
            cIdx = o.indexOf(correct);
            for (int i = 0; i < nOpt; i++) { opt[i] = o.get(i); gone[i] = false; }
            revealed = false; picked = -1; hint = -1; wrongStreak = 0; exitSounded = false;
            sel = nOpt / 2; selShown = sel;
            phase = ASK; qT = 0; phaseT = 0;
            trainOff = -1700;
            sound(Sfx.WHOOSH);
            if (qIndex == 0) say(swap ? "挂上声母车厢！" : "挂上韵母车厢！", 2.6f);
            else if (swap) say("这次挂声母！", 2f);
        }

        private float holeX() { return swap ? SLOT_A : SLOT_B; }

        private float fixedX() { return swap ? SLOT_B : SLOT_A; }

        private float optX(int i) {
            float gap = nOpt <= 2 ? 330 : nOpt == 3 ? 300 : 250;
            return 800 + (i - (nOpt - 1) / 2f) * gap;
        }

        private void judge() {
            phaseT = 0;
            if (picked == cIdx) {
                phase = RIGHT;
                revealed = true;
                sound(Sfx.RIGHT);
                happyT = 0;
                mascot.jump(1);
                say(PRAISE[random.nextInt(PRAISE.length)], 1.6f);
                sparks(holeX(), TRAIN_Y, 18, Color.rgb(255, 235, 59));
                sparks(CARGO_X, TRAIN_Y - 30, 12, Color.rgb(255, 183, 77));
            } else {
                phase = WRONG;
                mistakes++; wrongStreak++;
                sound(Sfx.OOPS);
                oopsT = 0;
                mascot.poke();
                say("差一点点！再试试", 2f);
            }
        }

        private void backToAsk() {
            gone[picked] = true;
            int left = 0, only = -1;
            for (int i = 0; i < nOpt; i++) if (!gone[i]) { left++; only = i; }
            if (wrongStreak >= 2 || left == 1) { hint = cIdx; say("看，亮亮的车厢！", 2.2f); }
            sel = hint >= 0 ? hint : (left > 0 ? nearestFree(picked) : sel);
            picked = -1;
            phase = ASK; phaseT = 0;
        }

        private int nearestFree(int from) {
            for (int d = 1; d < nOpt; d++) {
                if (from + d < nOpt && !gone[from + d]) return from + d;
                if (from - d >= 0 && !gone[from - d]) return from - d;
            }
            return from;
        }

        // ------------------------------------------------------------ 输入

        private boolean playKey(int k, int repeat) {
            if (repeat > 0) return true;
            if (phase == RIGHT) {
                if (isOk(k) && phaseT > 1.2f && phaseT < 2.0f) phaseT = 2.0f;   // 想快点：直接开车
                return true;
            }
            if (phase != ASK || qT < 0.9f) return true;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                for (int i = sel + d; i >= 0 && i < nOpt; i += d) if (!gone[i]) { sel = i; sound(Sfx.MOVE); break; }
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP) {
                hint = cIdx; say("看，亮亮的车厢！", 2f); sound(Sfx.TICK);
                return true;
            }
            if (isOk(k)) {
                if (gone[sel]) return true;
                picked = sel; phase = MOVE; phaseT = 0;
                sound(Sfx.POP);
                return true;
            }
            return k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        private void playKeyUp(int k) { }

        // ------------------------------------------------------------ 更新

        private void playUpdate(float dt) {
            qT += dt; phaseT += dt;
            selShown = approach(selShown, sel, 14, dt);
            boolean moving = qT < 1.0f || (phase == RIGHT && phaseT > 2.0f);
            wheel += dt * (moving ? 520 : 0);
            trainOff = -1700 * (1 - easeOutCubic(clamp01(qT / 1.0f)));
            if (phase == RIGHT && phaseT > 2.0f) {
                if (!exitSounded) { exitSounded = true; sound(Sfx.WHOOSH); }
                trainOff += 1900 * easeInCubic(clamp01((phaseT - 2.0f) / 0.9f));
            }
            if (phase == MOVE && phaseT >= 0.55f) judge();
            else if (phase == WRONG && phaseT >= 1.15f) backToAsk();
            else if (phase == RIGHT && phaseT > 3.0f) nextQuestion();
        }

        // ------------------------------------------------------------ 绘制

        private void drawBackdrop(Canvas c) {
            ui.sky(c, Color.rgb(179, 229, 252), Color.rgb(255, 249, 225));
            for (int i = 0; i < 3; i++) {
                float x = ((cloudT * (8 + i * 4) + i * 600) % 2000) - 200;
                ui.cloud(c, x, 120 + i * 85, 220 + i * 40, 200);
            }
            paint.setColor(Color.rgb(165, 214, 167));
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(560 - 40 * (float) Math.sin(x / 260 + 1.2)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(129, 199, 132));
            rect.set(X(-300), Y(640), X(1900), Y(1300));
            c.drawOval(rect, paint);
        }

        private void drawRail(Canvas c, float y, float shift) {
            paint.setColor(Color.rgb(161, 136, 127));
            for (int t = -2; t < 42; t++) {
                float x = t * 42 + (shift % 42);
                c.drawRect(X(x), Y(y + 4), X(x + 24), Y(y + 18), paint);
            }
            paint.setColor(Color.rgb(109, 76, 65));
            c.drawRect(X(0), Y(y), X(W), Y(y + 8), paint);
        }

        private void drawPlay(Canvas c) {
            drawRail(c, TRAIN_Y + 98, 0);
            drawRail(c, OPT_Y + 96, 0);
            drawFormula(c);
            drawTrain(c);
            for (int i = 0; i < nOpt; i++) if (i != picked || phase == ASK) drawOption(c, i);
            if (picked >= 0 && phase != ASK && phase != RIGHT) drawOption(c, picked);
            if (revealed) {
                float k = easeOutBack(clamp01((phaseT - 0.35f) / 0.45f));
                if (k > 0) {
                    c.save();
                    c.scale(k, k, X(800), Y(520));
                    ui.title(c, PinyinData.E[ent][3] + "　" + PinyinData.E[ent][4], 800, 545, 70, 0xFFE65100);
                    c.restore();
                }
            }
            if (phase == ASK && qT > 0.9f) {
                float x = optX(0) + (optX(Math.max(0, nOpt - 1)) - optX(0)) * (nOpt > 1 ? selShown / (nOpt - 1) : 0);
                float bob = (float) Math.sin(time * 5) * 6;
                paint.setColor(Color.rgb(255, 152, 0));
                path.reset();
                path.moveTo(X(x), Y(OPT_Y - 92 + bob));
                path.lineTo(X(x - 22), Y(OPT_Y - 124 + bob));
                path.lineTo(X(x + 22), Y(OPT_Y - 124 + bob));
                path.close();
                c.drawPath(path, paint);
            }
            if (phase == ASK && qT > 1.5f && wrongStreak == 0 && qIndex == 0) {
                float a = 0.6f + 0.4f * (float) Math.sin(time * 3);
                ui.center(c, "◀ ▶ 选车厢　OK 挂上", 800, 868, 32, Color.argb((int) (230 * a), 121, 85, 72));
            }
        }

        private void drawChip(Canvas c, float cx, float cy, float w, int color, String str, float size, float k, float rot) {
            if (k <= 0) return;
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            c.rotate(rot, X(cx), Y(cy));
            ui.panel(c, cx - w / 2, cy - 55, cx + w / 2, cy + 55, 30, color);
            ui.label(c, str, cx, cy + size * 0.36f, size, Color.WHITE, Toon.dark(color, 0.6f), Paint.Align.CENTER);
            c.restore();
        }

        /** 顶上的算式：声母 + 韵母 = 音节。 */
        private void drawFormula(Canvas c) {
            String[] e = PinyinData.E[ent];
            boolean done = phase == RIGHT;
            float pop = easeOutBack(clamp01(qT / 0.5f));
            String pick = showPick();
            String iniStr = swap ? (done ? e[0] : pick) : e[0];
            String finStr = swap ? e[1] : (done ? e[1] : pick);
            ui.center(c, "+", 640, 190, 70, Ui.INK);
            ui.center(c, "=", 920, 190, 70, Ui.INK);
            drawChip(c, 500, 168, 150, INI_COL, iniStr, 78, pop, 0);
            drawChip(c, 780, 168, 150, FIN_COL[0], finStr, 78, pop, 0);
            float rk = done ? easeOutBack(clamp01(phaseT / 0.4f)) : pop;
            drawChip(c, 1100, 168, 270, done ? RES_COL : 0xFF90A4AE, done ? e[2] : "?", done ? 84 : 78, rk, 0);
        }

        /** 刚挂上去的那节车厢在算式里显示出来；还没挂就是问号。 */
        private String showPick() {
            if (picked >= 0 && (phase == MOVE || (phase == WRONG && phaseT < 0.6f))) return opt[picked];
            return "?";
        }

        private void drawTrain(Canvas c) {
            float off = trainOff;
            // 车头
            drawEngine(c, ENGINE_X + off, TRAIN_Y);
            // 挂钩
            paint.setColor(Color.rgb(93, 64, 55));
            for (float hx = ENGINE_X + 125; hx < CARGO_X - 100; hx += 260) {
                c.drawRect(X(hx + off), Y(TRAIN_Y + 50), X(hx + 56 + off), Y(TRAIN_Y + 60), paint);
            }
            // 固定的车厢
            String e0 = swap ? PinyinData.E[ent][1] : PinyinData.E[ent][0];
            drawCar(c, fixedX() + off, TRAIN_Y, 1f, 0, swap ? FIN_COL[0] : INI_COL, e0, 84);
            // 空位 / 已经挂上的车厢
            float hx = holeX() + off;
            if (phase == RIGHT) {
                float k = 1 + 0.12f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.35f));
                drawCar(c, hx, TRAIN_Y, k, 0, swap ? INI_COL : FIN_COL[0], opt[picked], 84);
            } else {
                float pulse = 0.5f + 0.5f * (float) Math.sin(time * 4);
                dash.setStrokeWidth(8 * s);
                dash.setColor(Color.argb((int) (150 + 100 * pulse), 255, 152, 0));
                rect.set(X(hx - 105), Y(TRAIN_Y - 70), X(hx + 105), Y(TRAIN_Y + 70));
                if (qT > 0.3f) c.drawRoundRect(rect, 26 * s, 26 * s, dash);
            }
            drawCargo(c, CARGO_X + off, TRAIN_Y);
        }

        private void drawCargo(Canvas c, float cx, float cy) {
            drawCar(c, cx, cy, 1f, 0, CARGO_COL, null, 0);
            float k = revealed ? easeOutBack(clamp01((phaseT - 0.3f) / 0.45f)) : 1;
            c.save();
            c.translate(X(cx), Y(cy));
            c.scale(s, s);
            paint.setColor(Color.WHITE);
            rect.set(-78, -56, 78, 44);
            c.drawRoundRect(rect, 20, 20, paint);
            text.setTextAlign(Paint.Align.CENTER);
            if (revealed || baby) {
                float kk = baby && !revealed ? 1 : k;
                float hop = revealed ? 12 * (float) Math.sin(Math.PI * clamp01((phaseT - 0.3f) / 0.5f)) : 0;
                c.scale(kk, kk, 0, -6);
                text.setTextSize(84);
                text.setColor(Color.WHITE);
                c.drawText(PinyinData.E[ent][5], 0, 22 - hop, text);
            } else {
                text.setTextSize(78);
                text.setColor(Color.argb((int) (170 + 85 * Math.sin(time * 4)), 255, 152, 0));
                c.drawText("?", 0, 26, text);
            }
            c.restore();
        }

        private void drawEngine(Canvas c, float cx, float cy) {
            c.save();
            c.translate(X(cx), Y(cy));
            c.scale(s, s);
            paint.setColor(Toon.OUTLINE);
            rect.set(-110, -45, 100, 76); c.drawRoundRect(rect, 24, 24, paint);
            rect.set(-96, -122, 14, -26); c.drawRoundRect(rect, 18, 18, paint);
            rect.set(30, -102, 72, -36); c.drawRect(rect, paint);
            paint.setColor(Color.rgb(57, 73, 171));
            rect.set(-105, -40, 95, 70); c.drawRoundRect(rect, 20, 20, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(-92, -32, 82, -16); c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.rgb(92, 107, 192));
            rect.set(-90, -117, 8, -31); c.drawRoundRect(rect, 14, 14, paint);
            paint.setColor(Color.rgb(187, 222, 251));
            rect.set(-72, -100, -10, -52); c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(Color.rgb(69, 90, 100));
            rect.set(36, -96, 66, -42); c.drawRect(rect, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(104, 20, 13, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));   // 冒烟
            for (int i = 0; i < 3; i++) {
                float p = (time * 0.8f + i / 3f) % 1;
                c.drawCircle(48 + p * 34, -112 - p * 100, 12 + p * 18, paint);
            }
            drawWheel(c, -60, 76, wheel);
            drawWheel(c, 30, 76, wheel);
            c.restore();
        }

        private void drawWheel(Canvas c, float x, float y, float rot) {
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(x, y, 25, paint);
            paint.setColor(Color.rgb(55, 71, 79));
            c.drawCircle(x, y, 22, paint);
            paint.setColor(Color.rgb(176, 190, 197));
            c.drawCircle(x, y, 9, paint);
            paint.setColor(Color.rgb(55, 71, 79));
            float a = rot * 0.05f;
            c.drawLine(x, y, x + (float) Math.cos(a) * 17, y + (float) Math.sin(a) * 17, paint);
        }

        /** 一节车厢（中心 cx, cy），str 是车身上的字。 */
        private void drawCar(Canvas c, float cx, float cy, float k, float rot, int color, String str, float size) {
            c.save();
            c.translate(X(cx), Y(cy));
            c.rotate(rot);
            c.scale(s * k, s * k);
            paint.setColor(Toon.OUTLINE);
            rect.set(-110, -75, 110, 83); c.drawRoundRect(rect, 28, 28, paint);
            paint.setColor(Toon.dark(color, 0.82f));
            rect.set(-105, -70, 105, 78); c.drawRoundRect(rect, 24, 24, paint);
            paint.setColor(color);
            rect.set(-105, -70, 105, 66); c.drawRoundRect(rect, 24, 24, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(-90, -62, 90, -46); c.drawRoundRect(rect, 8, 8, paint);
            drawWheel(c, -62, 80, wheel);
            drawWheel(c, 62, 80, wheel);
            if (str != null) {
                text.setTextAlign(Paint.Align.CENTER);
                float sz = str.length() >= 3 ? size * 0.82f : size;
                text.setTextSize(sz);
                text.setColor(Toon.dark(color, 0.55f));
                c.drawText(str, 0, sz * 0.34f + 4, text);
                text.setColor(Color.WHITE);
                c.drawText(str, 0, sz * 0.34f, text);
            }
            c.restore();
        }

        private void drawOption(Canvas c, int i) {
            float in = easeOutBack(clamp01((qT - 0.55f - i * 0.1f) / 0.4f));
            if (in <= 0) return;
            float bx = optX(i), by = OPT_Y;
            float p = i == picked ? pickProg() : 0;
            float x = bx + (holeX() + trainOff - bx) * p;
            float y = by + (TRAIN_Y - by) * p - (float) Math.sin(Math.PI * p) * 70;
            float near = Math.max(0, 1 - Math.abs(i - selShown));
            boolean isSel = phase == ASK && near > 0.5f && !gone[i];
            float k = (0.9f + 0.1f * p) * in * (isSel ? 1 + 0.08f * near : 1);
            float rot = 0;
            if (i == picked && phase == WRONG && phaseT < 0.6f) rot = (float) Math.sin(phaseT * 32) * 9 * (1 - phaseT / 0.6f);
            if (isSel) y -= 6 + 4 * (float) Math.sin(time * 6);
            boolean glow = i == hint && !gone[i] && phase == ASK;
            if (glow) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setColor(Color.argb((int) (110 + 90 * g), 255, 241, 118));
                rect.set(X(x - 128), Y(y - 92), X(x + 128), Y(y + 112));
                c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            } else if (isSel) {
                paint.setColor(Color.argb(110, 255, 255, 255));
                rect.set(X(x - 124), Y(y - 90), X(x + 124), Y(y + 110));
                c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            }
            int col = swap ? INI_COL : FIN_COL[i % FIN_COL.length];
            if (gone[i]) {
                drawCar(c, x, y, k * 0.86f, 0, Color.rgb(176, 190, 197), opt[i], 80);
                paint.setColor(Color.argb(120, 255, 255, 255));
                rect.set(X(x - 100), Y(y - 66), X(x + 100), Y(y + 90));
                c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            } else {
                drawCar(c, x, y, k, rot, col, opt[i], 84);
            }
        }

        private float pickProg() {
            if (phase == MOVE) return easeInOutCubic(clamp01(phaseT / 0.55f));
            if (phase == RIGHT) return 1;
            if (phase == WRONG) return phaseT < 0.6f ? 1 : 1 - easeInOutCubic(clamp01((phaseT - 0.6f) / 0.55f));
            return 0;
        }

        private void drawMascot(Canvas c) {
            float jump = happyT < 0.7f ? (float) Math.sin(Math.PI * happyT / 0.7f) * 60 : 0;
            mascot.draw(c, X(150), Y(835 - jump), 250 * s);
            drawBubble(c, 150, 835 - 330 - jump * 0.3f);
        }
    }
}
