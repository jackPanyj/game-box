package com.jack.tvidiom;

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

/**
 * 成语小课堂：小猫老师陪着学成语。每道题一幅小图和一句话小故事（线索）：
 * - 拼成语：四个字被打乱成四块，◀ ▶ 选字块、OK 抓起来放进格子，要按顺序放。
 * - 缺一个字：成语里有一格空着，从几块字里抓出对的那块放进去。
 * 放对了字块会飞进格子、弹一下；拼完弹出释义。放错只轻轻晃一下，连错两次对的字块会发光。
 * 宝宝模式：前两个字已经放好，只拼后两个字；缺字只有两个选项；一局 6 题。
 */
public class IdiomActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final String[] STICKERS = {"🐻", "🐱", "🐼", "🐨", "🐯", "🐰", "🐶", "🐸", "🐵", "🐧", "🐤", "🐙",
                "🐳", "🐬", "🐠", "🌸", "🌻", "🍓", "🍉", "🍦", "🎈", "🌈", "🚗", "⛵"};
        private static final String[] PRAISE = {"真棒！", "答对啦！", "好厉害！", "太聪明了！", "就是它！"};

        private final Ui ui = new Ui();
        private Critter pal = Critter.bear();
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
        private final String suffix = baby ? "_baby" : "";
        private final int levelCount = baby ? BABY_NAME.length : LV_NAME.length;

        private int state = TITLE, level, selLevel, unlocked, stickers, totalStars;
        private final int[] lvStars = new int[12];
        // 一局的进度：perRound 道题（有的章节由 beginLevel 改），qIndex 已经完成几道
        private int perRound = 8, qIndex, mistakes, wrongStreak, earned, starsSounded;
        private String earnedSticker;

        private float time, cardT, overT, lvShown, lvNudge, starPulse, shownStars;
        private float happyT = 9, oopsT = 9, sayT = 9, sayDur = 2;
        private int idlePose = Toon.IDLE;
        private String say = "";
        private Shader sky;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("tvidiom", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(levelCount - 1, prefs.getInt("unlock" + suffix, 0));
            for (int i = 0; i < levelCount; i++) lvStars[i] = prefs.getInt("stars" + suffix + "_" + i, 0);
            stickers = prefs.getInt("stickers", 0);
            countStars();
            selLevel = unlocked;
            lvShown = selLevel;
            shownStars = totalStars;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            gameInit();
        }

        private void countStars() {
            totalStars = 0;
            for (int i = 0; i < levelCount; i++) totalStars += lvStars[i];
        }

        // ------------------------------------------------------------ 流程

        private void startLevel(int lv) {
            level = lv;
            qIndex = 0; mistakes = 0; wrongStreak = 0;
            ui.fx.clear();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            beginLevel();
        }

        private int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

        /** 答对：开心、星星、音效。x、y 是冒星星的位置（虚拟坐标）。 */
        private void cheer(float x, float y) {
            wrongStreak = 0;
            sound(Sfx.RIGHT);
            happyT = 0;
            say(PRAISE[random.nextInt(PRAISE.length)], 1.3f);
            ui.fx.burst(x, y, Color.rgb(255, 235, 59), 18);
            ui.fx.burst(x, y, Color.rgb(255, 138, 101), 8, Ui.Fx.DOT);
        }

        /** 答错：只轻轻晃一下，连续两次就该给提示了（wrongStreak >= 2）。 */
        private void oops() {
            wrongStreak++; mistakes++;
            sound(Sfx.OOPS);
            oopsT = 0;
        }

        private void endRound() {
            earned = mistakes == 0 ? 3 : mistakes <= 2 ? 2 : 1;
            SharedPreferences.Editor ed = prefs.edit();
            if (earned > lvStars[level]) { lvStars[level] = earned; ed.putInt("stars" + suffix + "_" + level, earned); }
            if (level + 1 > unlocked && level + 1 < levelCount) { unlocked = level + 1; ed.putInt("unlock" + suffix, unlocked); }
            earnedSticker = STICKERS[stickers % STICKERS.length];
            stickers++;
            ed.putInt("stickers", stickers);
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
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void say(String s, float dur) { say = s; sayT = 0; sayDur = dur; }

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
            if (repeat > 0) return true;   // 全是单次操作，按住连发的忽略
            if (state == PLAY) return gameKey(k);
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

        /** 吉祥物当前该做什么动作：开心 / 难过 / 平时的动作。 */
        private int palPose() {
            if (state == OVER) return Toon.HAPPY;
            if (happyT < 1.0f) return Toon.HAPPY;
            if (oopsT < 1.6f) return Toon.SAD;
            return idlePose;
        }

        private void update(float dt) {
            time += dt;
            ui.fx.update(dt);
            cardT = Math.min(1, cardT + dt / 0.4f);
            overT += dt;
            happyT += dt; oopsT += dt; sayT += dt;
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
            gameUpdate(dt, state == PLAY);
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
        private static int mixColor(int a, int b, float t) {
            t = clamp01(t);
            return Color.rgb((int) lerp(Color.red(a), Color.red(b), t), (int) lerp(Color.green(a), Color.green(b), t),
                    (int) lerp(Color.blue(a), Color.blue(b), t));
        }
        private static int alpha(int color, float a) {
            return (color & 0x00FFFFFF) | ((int) (255 * clamp01(a)) << 24);
        }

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

        /** 画渐变背景（先 setColor(WHITE) 再 setShader，防止上一帧残留的透明度把背景变暗）。 */
        private void drawSky(Canvas c, int top, int bottom) {
            int h = getHeight(), w = getWidth();
            if (shaderH != h || skyTop != top || skyBottom != bottom) {
                sky = new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP);
                shaderH = h; skyTop = top; skyBottom = bottom;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }
        private int skyTop, skyBottom;

        @Override
        protected void onDraw(Canvas c) {
            gameDraw(c);
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        /** 吉祥物说话的气泡，x 是吉祥物的屏幕位置（虚拟坐标），top 是气泡的 y。 */
        private void drawSay(Canvas c, float x, float top) {
            if (sayT >= sayDur || say.length() == 0 || state != PLAY) return;
            float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(36 * s);
            float tw = text.measureText(say) / s + 50;
            float bx = Math.max(20 + tw / 2, x + 30), by = top;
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
            c.drawText(say, X(bx) + ui.inkDx(text, say), Y(by + 13), text);   // 按墨迹居中
            c.restore();
        }

        // ---------- HUD

        private void drawHud(Canvas c) {
            float cy = 54, left = 40;
            if (state != TITLE) {
                ui.pill(c, left, 22, 330, HUD_ICON, LV_NAME_NOW(), HUD_COL, 0);
                float dx = Math.min(40, 440f / Math.max(1, perRound - 1)), start = 800 - (perRound - 1) * dx / 2;
                for (int i = 0; i < perRound; i++) {
                    boolean done = i < qIndex;
                    boolean curr = i == qIndex && state == PLAY;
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

        private String LV_NAME_NOW() { return baby ? BABY_NAME[level] : LV_NAME[level]; }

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
                float o = 4 * s;
                paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (a << 24));
                rect.set(X(x - 115) - o, Y(cy - 105) - o, X(x + 115) + o, Y(cy + 105) + o);
                c.drawRoundRect(rect, 30 * s + o, 30 * s + o, paint);
                int base = locked ? Color.rgb(161, 136, 127) : ACCENT;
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
                text.setTextAlign(Paint.Align.CENTER);
                if (locked) {
                    text.setTextSize(70 * s);
                    c.drawText("🔒", X(x), Y(cy + 20), text);
                } else {
                    String ic = baby ? BABY_ICON[i] : LV_ICON[i];
                    text.setTextSize((ic.length() > 5 ? 40 : ic.length() > 3 ? 46 : 54) * s);
                    c.drawText(ic, X(x), Y(cy - 24), text);
                    String nm = baby ? BABY_NAME[i] : LV_NAME[i];
                    text.setTextSize((nm.length() > 5 ? 24 : 28) * s);
                    c.drawText(nm, X(x), Y(cy + 30), text);
                    for (int st = 0; st < 3; st++)
                        drawStar(c, x - 44 + st * 44, cy + 60, 15, st < lvStars[i] ? Color.argb(a, 255, 241, 118) : Color.argb(a, 224, 214, 207));
                }
                c.restore();
            }
            c.restore();
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(56 * scale * s);
            text.setColor(selLevel > 0 ? Ui.INK : Color.argb(50, 59, 42, 47));
            c.drawText("◀", X(360 - (lvNudge < 0 ? -lvNudge * 10 : 0)), Y(cy + 20), text);
            text.setColor(selLevel < unlocked ? Ui.INK : Color.argb(50, 59, 42, 47));
            c.drawText("▶", X(1240 + (lvNudge > 0 ? lvNudge * 10 : 0)), Y(cy + 20), text);
        }

        private void drawCard(Canvas c) {
            final int titleCol = TITLE_COL, ink = Ui.INK, soft = 0xFF6D5A63;
            String mus = "▲ 音乐 " + (musicOn ? "开" : "关"), snd = "▼ 音效 " + (soundOn ? "开" : "关");
            text.setTextAlign(Paint.Align.CENTER);
            if (state == TITLE) {
                ui.beginCard(c, cardT * 0.4f, 1000, 680, ACCENT);
                ui.title(c, GAME_NAME, 800, 210, 74, titleCol);
                drawLevelPicker(c, 370, 1);
                ui.center(c, "⭐ " + totalStars + "　　🎁 " + stickers, 800, 552, 36, ink);
                drawStickerStrip(c, 606);
                ui.button(c, 800, 685, 300, 74, "OK 开始", 0xFF4CAF50, 0.5f + 0.5f * (float) Math.sin(time * 4));
                ui.hints(c, 758, mus, snd);
                ui.endCard(c);
            } else if (state == PAUSE) {
                ui.beginCard(c, cardT * 0.4f, 1000, 560, ACCENT);
                ui.title(c, "休息一下", 800, 285, 74, titleCol);
                ui.button(c, 800, 395, 320, 90, "OK 继续", 0xFF4CAF50, 1);
                ui.center(c, "◀ 🔄 重新来", 800, 505, 38, ink);
                ui.center(c, "返回 🚪 退出", 800, 565, 38, soft);
                ui.hints(c, 650, mus, snd);
                ui.endCard(c);
            } else {
                ui.beginCard(c, cardT * 0.4f, 1000, 680, ACCENT);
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
                    ui.center(c, "🎁 新贴纸！", 800, 545, 30, alpha(ink, sk));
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
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(44 * s);
            for (int i = 0; i < n; i++) {
                int idx = (stickers - n + i) % STICKERS.length;
                float x = 800 + (i - (n - 1) / 2f) * 64;
                float bob = (float) Math.sin(time * 2 + i) * 3;
                text.setColor(Color.WHITE);
                c.drawText(STICKERS[idx], X(x), Y(cy + 16 + bob), text);
            }
        }

        // ============================================================ 以下是这个游戏自己的部分

        private static final String GAME_NAME = "成语小课堂", HUD_ICON = "📖";
        private static final int ACCENT = 0xFFFF8A65, TITLE_COL = 0xFFD84315, HUD_COL = 0xFFFF7043;
        private static final String[] LV_ICON = {"🐯🐍", "📖", "❓", "🌟"};
        private static final String[] LV_NAME = {"动物成语", "故事成语", "缺一个字", "大挑战"};
        private static final String[] BABY_ICON = {"🐯", "❓"};
        private static final String[] BABY_NAME = {"拼成语", "缺一个字"};

        private static final int PUZZLE = 0, BLANK = 1;
        private static final int ASK = 0, SOLVED = 1;
        private static final int[] TILE_COLORS = {0xFFFF8A65, 0xFF4FC3F7, 0xFF81C784, 0xFFBA68C8};
        private static final float SLOT_Y = 545, TILE_Y = 770, SLOT_GAP = 150, TILE_SIZE = 136, SLOT_SIZE = 116;

        private final int[] roundList = new int[16];
        private int lastIdiom = -1, idiom, mode, phase, blank, need, placed, landed, sel, nTile, tileGap;
        private boolean qMistaken;
        private final char[] tCh = new char[4];
        private final boolean[] tUsed = new boolean[4];
        private final float[] tFly = new float[4], tShake = new float[4], tFrom = new float[4];
        private final int[] tSlot = new int[4];
        private final boolean[] slotShown = new boolean[4];
        private final float[] slotT = new float[4];
        private final char[] optBuf = new char[4];
        private float qT, phaseT, selShown;

        private void gameInit() {
            pal = Critter.cat();
            pal.lookFront = true;
        }

        private void beginLevel() {
            perRound = baby ? 6 : 8;
            // 抽一局的成语：按章节选池子，洗牌后取前 perRound 个，不重复，也不和上一局最后一个撞
            int[] pool = new int[IdiomData.N];
            int n = 0;
            for (int i = 0; i < IdiomData.N; i++) {
                boolean ok = baby ? (level == 0 ? IdiomData.GROUP[i] == 0 : true)
                        : (level == 0 ? IdiomData.GROUP[i] == 0 : level == 1 ? IdiomData.GROUP[i] == 1 : true);
                if (ok) pool[n++] = i;
            }
            for (int i = n - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = pool[i]; pool[i] = pool[j]; pool[j] = t; }
            if (pool[0] == lastIdiom && n > 1) { int t = pool[0]; pool[0] = pool[1]; pool[1] = t; }
            for (int i = 0; i < perRound; i++) roundList[i] = pool[i];
            lastIdiom = pool[perRound - 1];
            loadQuestion();
        }

        private void loadQuestion() {
            idiom = roundList[qIndex];
            String word = IdiomData.IDIOM[idiom];
            if (baby) mode = level == 0 ? PUZZLE : BLANK;
            else mode = level < 2 ? PUZZLE : level == 2 ? BLANK : (random.nextBoolean() ? PUZZLE : BLANK);
            for (int i = 0; i < 4; i++) { slotShown[i] = false; slotT[i] = 9; tUsed[i] = false; tFly[i] = -1; tShake[i] = 9; }
            placed = 0; landed = 0; qMistaken = false; wrongStreak = 0;
            if (mode == PUZZLE) {
                int pre = baby ? 2 : 0;
                for (int i = 0; i < pre; i++) slotShown[i] = true;
                placed = pre; landed = pre; need = 4;
                nTile = 4 - pre;
                char[] rest = new char[4];
                for (int i = 0; i < nTile; i++) rest[i] = word.charAt(pre + i);
                // 打乱，而且不能碰巧是对的顺序
                int guard = 0;
                do {
                    for (int i = nTile - 1; i > 0; i--) { int j = random.nextInt(i + 1); char t = rest[i]; rest[i] = rest[j]; rest[j] = t; }
                    boolean same = true;
                    for (int i = 0; i < nTile; i++) if (rest[i] != word.charAt(pre + i)) same = false;
                    if (!same) break;
                } while (++guard < 30);
                for (int i = 0; i < nTile; i++) tCh[i] = rest[i];
            } else {
                blank = random.nextInt(4);
                for (int i = 0; i < 4; i++) slotShown[i] = i != blank;
                placed = 3; landed = 3; need = 4;
                nTile = baby ? 2 : 3;
                IdiomData.options(idiom, blank, nTile, random, optBuf);
                for (int i = 0; i < nTile; i++) tCh[i] = optBuf[i];
            }
            tileGap = nTile == 4 ? 190 : nTile == 3 ? 220 : 260;
            sel = 0; selShown = 0;
            phase = ASK; qT = 0; phaseT = 0;
            say(mode == PUZZLE ? "按顺序拼成语" : "缺了哪个字？", 2.4f);
        }

        private float tileX(int i) { return 800 + (i - (nTile - 1) / 2f) * tileGap; }
        private float slotX(int i) { return 800 + (i - 1.5f) * SLOT_GAP; }

        /** 现在这个格子该放哪个字。 */
        private char target() { return mode == BLANK ? IdiomData.IDIOM[idiom].charAt(blank) : IdiomData.IDIOM[idiom].charAt(placed); }
        private int targetSlot() { return mode == BLANK ? blank : placed; }

        private int stepSel(int d) {
            int i = sel;
            for (int k = 0; k < nTile; k++) {
                i += d;
                if (i < 0 || i >= nTile) return sel;
                if (!tUsed[i]) return i;
            }
            return sel;
        }

        private boolean gameKey(int k) {
            if (phase == SOLVED) {
                if (isOk(k) && phaseT > 1.0f) nextQuestion();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { int n = stepSel(-1); if (n != sel) { sel = n; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { int n = stepSel(1); if (n != sel) { sel = n; sound(Sfx.MOVE); } return true; }
            if (isOk(k)) { pick(sel); return true; }
            return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        private void pick(int i) {
            if (tUsed[i] || placed >= need && mode == PUZZLE) return;
            if (mode == BLANK && placed >= 4) return;
            if (tCh[i] == target()) {
                int slot = targetSlot();
                tUsed[i] = true; tFly[i] = 0; tSlot[i] = slot; tFrom[i] = 0;
                placed++;
                wrongStreak = 0;
                sound(Sfx.WHOOSH);
                // 光标跳到下一块没用过的
                int nx = -1;
                for (int j = 0; j < nTile; j++) if (!tUsed[j] && (nx < 0 || Math.abs(j - i) < Math.abs(nx - i))) nx = j;
                if (nx >= 0) sel = nx;
            } else {
                boolean first = !qMistaken;
                qMistaken = true;
                oops();
                if (!first) mistakes--;
                tShake[i] = 0;
                pal.poke();
                say(wrongStreak >= 2 ? "看，亮的这块" : "再找找看", 1.8f);
            }
        }

        private void nextQuestion() {
            qIndex++;
            if (qIndex >= perRound) { endRound(); return; }
            loadQuestion();
        }

        private void gameUpdate(float dt, boolean playing) {
            pal.pose = palPose();
            pal.update(dt);
            selShown = approach(selShown, sel, 16, dt);
            if (!playing) return;
            qT += dt; phaseT += dt;
            for (int i = 0; i < 4; i++) {
                if (tShake[i] < 9) tShake[i] += dt;
                if (slotT[i] < 9) slotT[i] += dt;
                if (tFly[i] >= 0 && tFly[i] < 1) {
                    tFly[i] += dt / 0.45f;
                    if (tFly[i] >= 1) {
                        tFly[i] = 1;
                        int sl = tSlot[i];
                        slotShown[sl] = true; slotT[sl] = 0; landed++;
                        sound(Sfx.POP);
                        ui.fx.burst(slotX(sl), SLOT_Y, TILE_COLORS[sl % 4], 8, Ui.Fx.DOT);
                        pal.land(0.6f);
                    }
                }
            }
            if (phase == ASK && landed >= 4) {
                phase = SOLVED; phaseT = 0;
                cheer(800, SLOT_Y);
                pal.jump(1);
                for (int i = 0; i < 4; i++) slotT[i] = -0.08f * i;
            }
            if (phase == SOLVED && phaseT > 9f) nextQuestion();
        }

        // ------------------------------------------------------------ 绘制

        private void gameDraw(Canvas c) {
            drawSky(c, Color.rgb(255, 248, 225), Color.rgb(255, 224, 178));
            for (int i = 0; i < 3; i++) ui.cloud(c, ((time * (8 + i * 3) + i * 600) % 2000) - 200, 200 + i * 230, 180 + i * 30, 110);
            paint.setColor(Color.rgb(197, 225, 165));
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(760 - 40 * (float) Math.sin(x / 260 + 0.9)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            if (state == TITLE) return;
            drawPicture(c);
            drawStoryLine(c);
            drawSlots(c);
            drawTiles(c);
            if (phase == SOLVED) drawMeaning(c);
            float jump = happyT < 0.7f ? (float) Math.sin(Math.PI * happyT / 0.7f) * 60 : 0;
            pal.draw(c, X(190), Y(830 - jump), 280 * s);
            drawSay(c, 190, 480 - jump * 0.3f);
        }

        private void drawPicture(Canvas c) {
            float l = 520, r = 1080, t = 108, b = 388;
            float k = easeOutBack(clamp01(qT / 0.4f));
            c.save();
            c.scale(k, k, X(800), Y((t + b) / 2));
            ui.panel(c, l, t, r, b, 36, Color.rgb(179, 229, 252));
            paint.setColor(Color.rgb(197, 225, 165));
            rect.set(X(l + 6), Y(b - 70), X(r - 6), Y(b - 5));
            c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            c.drawCircle(X(l + 70), Y(t + 62), 26 * s, paint);
            float[] p = IdiomData.PIC[idiom];
            String[] ch = IdiomData.PIC_CH[idiom];
            text.setTextAlign(Paint.Align.CENTER);
            for (int j = 0; j < ch.length; j++) {
                float pk = easeOutBack(clamp01((qT - 0.12f - j * 0.1f) / 0.35f));
                if (pk <= 0) continue;
                float size = p[j * 3 + 2] * 0.92f;
                float x = l + 12 + p[j * 3] * (r - l - 24);
                float y = t + 12 + p[j * 3 + 1] * (b - t - 24);
                float bob = (float) Math.sin(time * 2.2f + j * 1.3f) * 5;
                if (phase == SOLVED) bob -= 14 * (float) Math.abs(Math.sin(Math.PI * clamp01((phaseT - j * 0.08f) / 0.5f)));
                paint.setColor(Color.argb((int) (36 * pk), 0, 0, 0));
                rect.set(X(x - size * 0.3f), Y(y + size * 0.4f), X(x + size * 0.3f), Y(y + size * 0.5f));
                c.drawOval(rect, paint);
                c.save();
                c.scale(pk, pk, X(x), Y(y));
                text.setTextSize(size * s);
                text.setColor(Color.WHITE);
                c.drawText(ch[j], X(x), Y(y + bob + size * 0.35f), text);
                c.restore();
            }
            c.restore();
        }

        private void drawStoryLine(Canvas c) {
            float a = easeOutCubic(clamp01((qT - 0.3f) / 0.4f));
            if (a <= 0) return;
            ui.center(c, IdiomData.STORY[idiom], 800, 436 + (1 - a) * 14, 38, alpha(0xFF6D4C41, a));
        }

        private void drawSlots(Canvas c) {
            String word = IdiomData.IDIOM[idiom];
            int ts = targetSlot();
            for (int i = 0; i < 4; i++) {
                float in = easeOutBack(clamp01((qT - 0.35f - i * 0.07f) / 0.35f));
                if (in <= 0) continue;
                float x = slotX(i);
                float sq = 1;
                if (slotT[i] >= 0 && slotT[i] < 0.4f) sq = 1 + 0.16f * (float) Math.sin(Math.PI * slotT[i] / 0.4f);
                float z = in * sq;
                boolean isBlank = !slotShown[i];
                boolean glow = isBlank && phase == ASK && i == ts && (wrongStreak >= 2 || mode == BLANK);
                c.save();
                c.translate(X(x), Y(SLOT_Y));
                c.scale(z * s, z * s);
                if (glow) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 6);
                    paint.setColor(Color.argb((int) (90 + 90 * g), 255, 241, 118));
                    rect.set(-SLOT_SIZE / 2 - 12 - 6 * g, -SLOT_SIZE / 2 - 12 - 6 * g, SLOT_SIZE / 2 + 12 + 6 * g, SLOT_SIZE / 2 + 12 + 6 * g);
                    c.drawRoundRect(rect, 34, 34, paint);
                }
                if (isBlank) {
                    paint.setColor(Color.argb(150, 255, 255, 255));
                    rect.set(-SLOT_SIZE / 2, -SLOT_SIZE / 2, SLOT_SIZE / 2, SLOT_SIZE / 2);
                    c.drawRoundRect(rect, 26, 26, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6);
                    paint.setColor(0xFF8D6E63);
                    c.drawRoundRect(rect, 26, 26, paint);
                    paint.setStyle(Paint.Style.FILL);
                    if (mode == BLANK) {
                        text.setTextSize(78);
                        text.setColor(alpha(0xFF8D6E63, 0.6f + 0.4f * (float) Math.sin(time * 4)));
                        text.setTextAlign(Paint.Align.CENTER);
                        c.drawText("？", 0, 27, text);
                    }
                } else {
                    drawBlock(c, SLOT_SIZE, mode == BLANK ? 0xFF90CAF9 : TILE_COLORS[i % 4], word.charAt(i), 1);
                }
                c.restore();
            }
        }

        /** 一块字块（以 (0,0) 为中心，size 是边长），统一风格：描边、上亮下暗、高光。 */
        private void drawBlock(Canvas c, float size, int color, char ch, float a) {
            float h = size / 2;
            paint.setColor(alpha(Toon.OUTLINE, a));
            rect.set(-h - 5, -h - 5, h + 5, h + 5);
            c.drawRoundRect(rect, 30, 30, paint);
            paint.setColor(alpha(Toon.dark(color, 0.82f), a));
            rect.set(-h, -h, h, h);
            c.drawRoundRect(rect, 26, 26, paint);
            paint.setColor(alpha(color, a));
            rect.set(-h, -h, h, h - 9);
            c.drawRoundRect(rect, 26, 26, paint);
            paint.setColor(Color.argb((int) (80 * a), 255, 255, 255));
            rect.set(-h + 14, -h + 8, h - 14, -h + 22);
            c.drawRoundRect(rect, 7, 7, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(size * 0.68f);
            ui.stroke.setTextSize(size * 0.68f);
            ui.stroke.setTextAlign(Paint.Align.CENTER);
            ui.stroke.setStrokeWidth(size * 0.07f);
            ui.stroke.setColor(alpha(Toon.dark(color, 0.55f), a));
            tmp[0] = ch;
            c.drawText(tmp, 0, 1, 0, size * 0.24f, ui.stroke);
            text.setColor(alpha(Color.WHITE, a));
            c.drawText(tmp, 0, 1, 0, size * 0.24f, text);
        }
        private final char[] tmp = new char[1];

        private void drawTiles(Canvas c) {
            int hint = -1;
            if (phase == ASK && wrongStreak >= 2) {
                char tg = target();
                for (int i = 0; i < nTile; i++) if (!tUsed[i] && tCh[i] == tg) { hint = i; break; }
            }
            for (int i = 0; i < nTile; i++) {
                float in = easeOutBack(clamp01((qT - 0.5f - i * 0.08f) / 0.35f));
                if (in <= 0) continue;
                float x = tileX(i), y = TILE_Y, z = in, rot = 0;
                if (tFly[i] >= 0) {
                    float e = easeInOutCubic(clamp01(tFly[i]));
                    float sx = slotX(tSlot[i]);
                    x = lerp(x, sx, e);
                    y = lerp(TILE_Y, SLOT_Y, e) - 90 * (float) Math.sin(Math.PI * e);
                    z = lerp(1, SLOT_SIZE / TILE_SIZE, e);
                    rot = (1 - e) * 0;
                    if (tFly[i] >= 1) continue;   // 落进格子里了，由格子来画
                } else {
                    float near = Math.max(0, 1 - Math.abs(i - selShown));
                    z *= 1 + 0.12f * near;
                    y -= near * 10 * (0.6f + 0.4f * (float) Math.sin(time * 5));
                    if (tShake[i] < 0.6f) rot = (float) Math.sin(tShake[i] * 30) * 12 * (1 - tShake[i] / 0.6f);
                }
                boolean cur = tFly[i] < 0 && Math.abs(i - selShown) < 0.5f && phase == ASK;
                c.save();
                c.translate(X(x), Y(y));
                c.rotate(rot);
                c.scale(z * s, z * s);
                if (i == hint) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(Color.argb((int) (110 + 90 * g), 255, 241, 118));
                    rect.set(-TILE_SIZE / 2 - 14 - 6 * g, -TILE_SIZE / 2 - 14 - 6 * g, TILE_SIZE / 2 + 14 + 6 * g, TILE_SIZE / 2 + 14 + 6 * g);
                    c.drawRoundRect(rect, 38, 38, paint);
                }
                paint.setColor(Color.argb(46, 0, 0, 0));
                rect.set(-TILE_SIZE / 2 + 4, -TILE_SIZE / 2 + 12, TILE_SIZE / 2 + 4, TILE_SIZE / 2 + 12);
                c.drawRoundRect(rect, 28, 28, paint);
                drawBlock(c, TILE_SIZE, TILE_COLORS[(mode == PUZZLE ? IdiomData.IDIOM[idiom].indexOf(tCh[i]) : i) & 3], tCh[i], 1);
                if (cur) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(8);
                    paint.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 255, 255));
                    rect.set(-TILE_SIZE / 2 - 10, -TILE_SIZE / 2 - 10, TILE_SIZE / 2 + 10, TILE_SIZE / 2 + 10);
                    c.drawRoundRect(rect, 36, 36, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                c.restore();
            }
        }

        private void drawMeaning(Canvas c) {
            float k = easeOutBack(clamp01((phaseT - 0.35f) / 0.4f));
            if (k <= 0) return;
            c.save();
            c.scale(k, k, X(800), Y(740));
            String m = IdiomData.MEAN[idiom];
            text.setTextSize(40 * s);
            float w = Math.min(1100, text.measureText(m) / s + 120);
            ui.panel(c, 800 - w / 2, 690, 800 + w / 2, 786, 40, Color.WHITE);
            ui.center(c, m, 800, 752, 40, 0xFF5D4037);
            c.restore();
            if (phaseT > 1.0f) {
                float a = 0.65f + 0.35f * (float) Math.sin(time * 5);
                ui.center(c, "OK 下一个", 800, 850, 36, alpha(0xFF6D4C41, a));
            }
        }
    }
}
