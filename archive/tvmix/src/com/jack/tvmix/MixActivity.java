package com.jack.tvmix;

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
 * 颜色魔法：小魔法师的调色盘。按颜料（不是光）混色：
 * - 调色：右边的目标卡写着「帮我调出橙色」，◀ ▶ 选颜料瓶、OK 倒进烧瓶，液体用渐变慢慢混成新颜色；
 *   倒够了颜料颜色不对，液体会流走再来一次（▲ 也能随时倒掉重来）。连错两次，对的颜料瓶会发光，并显示配方。
 * - 冷色暖色：一颗颜料球，◀ 扔进「暖色」桶、▶ 扔进「冷色」桶。
 * - 彩虹七色：把颜料桶按「红橙黄绿青蓝紫」的顺序抓进彩虹里。
 * 宝宝模式：只有三原色、橙绿紫、彩虹，要用的颜料瓶一直发光提示，配方也一直显示。
 */
public class MixActivity extends Activity {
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
            prefs = context.getSharedPreferences("tvmix", Context.MODE_PRIVATE);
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
            c.drawText(say, X(bx), Y(by + 13), text);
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
                    c.drawText(ic, X(x), Y(cy - 14), text);
                    String nm = baby ? BABY_NAME[i] : LV_NAME[i];
                    text.setTextSize((nm.length() > 5 ? 26 : 30) * s);
                    c.drawText(nm, X(x), Y(cy + 38), text);
                    for (int st = 0; st < 3; st++)
                        drawStar(c, x - 44 + st * 44, cy + 70, 17, st < lvStars[i] ? Color.argb(a, 255, 241, 118) : Color.argb(a, 224, 214, 207));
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

        private static final String GAME_NAME = "颜色魔法", HUD_ICON = "🎨";
        private static final int ACCENT = 0xFF9575CD, TITLE_COL = 0xFF6A1B9A, HUD_COL = 0xFF8E24AA;
        private static final String[] LV_ICON = {"红黄蓝", "橙绿紫", "加白", "灰棕", "🔥❄️", "🌈"};
        private static final String[] LV_NAME = {"三原色", "橙绿紫", "加白变浅", "灰和棕", "冷色暖色", "彩虹七色"};
        private static final String[] BABY_ICON = {"红黄蓝", "橙绿紫", "🌈"};
        private static final String[] BABY_NAME = {"三原色", "橙绿紫", "彩虹七色"};

        private static final int MIX = 0, WARM = 1, RAINBOW = 2;
        private static final int ASK = 0, CHECK = 1, OK = 2, DRAIN = 3;
        private static final float FX = 790, MOUTH_X = 875, MOUTH_Y = 206, BOTTOM_Y = 600, CAP_H = 420;
        private static final float SHELF_Y = 775;

        private final Toon wiz = new Toon();   // 小魔法师
        private int kind, lastTarget = -1;
        private float qT, levelT;

        // ---- 调色
        private final int[] seq = new int[10], botId = new int[5], drops = new int[3];
        private int nBot, tIdx, tMask, need, nDrops, curMask, bsel, pourBottle, mixPhase;
        private float bselShown, pourT = -1, dropT = -1, mixT = 9, levelShown, levelTarget, flaskShake = 9, phaseT, fxT;
        private boolean spawned;
        private int dropCol, prevCol, newCol;

        // ---- 冷暖色
        private final int[] wOrder = new int[8];
        private int wCur, wPhase, wDir;     // wPhase: 0 等着  1 飞出去  2 弹回来  3 进桶了
        private float wT, wBall, wShake = 9, wSq = 9;
        private boolean wWarmSide;

        // ---- 彩虹
        private final int[] potColor = new int[7];
        private final boolean[] potUsed = new boolean[7];
        private final float[] potFly = new float[7], potShake = new float[7], sweepT = new float[7];
        private int placed, rsel;
        private float rselShown, rbDone;

        private void gameInit() {
            wiz.shirt = 0xFF7E57C2; wiz.pants = 0xFF5E35B1; wiz.hat = Toon.HAT_BEANIE; wiz.hatColor = 0xFF7E57C2;
            wiz.hair = 0xFF6D4C41; wiz.rebuild();
        }

        private int kindNow() { return baby ? (level < 2 ? MIX : RAINBOW) : level < 4 ? MIX : level == 4 ? WARM : RAINBOW; }

        private void beginLevel() {
            kind = kindNow();
            levelT = 0; qT = 0;
            wiz.pose = Toon.IDLE;
            if (kind == MIX) beginMix(); else if (kind == WARM) beginWarm(); else beginRainbow();
        }

        // ------------------------------------------------------------ 调色

        private void beginMix() {
            int ch = level;
            perRound = baby ? 5 : MixData.CH_ROUND[ch];
            int[] qs = MixData.sequence(MixData.CH_TARGETS[ch], perRound, random, lastTarget);
            for (int i = 0; i < perRound; i++) seq[i] = qs[i];
            lastTarget = qs[perRound - 1];
            nBot = 0;
            for (int b = 0; b < 5; b++) if ((MixData.CH_BOTTLES[ch] & (1 << b)) != 0) botId[nBot++] = b;
            loadMix();
        }

        private void loadMix() {
            tIdx = seq[qIndex];
            tMask = MixData.T_MASK[tIdx];
            need = MixData.bits(tMask);
            resetFlask();
            qT = 0;
            levelShown = 0; levelTarget = 0;
            bsel = nBot / 2; bselShown = bsel;
            phaseT = 0; wrongStreak = 0;
            say("帮我调出" + MixData.T_NAME[tIdx] + "！", 2.6f);
        }

        private void resetFlask() {
            nDrops = 0; curMask = 0; pourT = -1; dropT = -1; mixT = 9; mixPhase = ASK; spawned = false;
            prevCol = newCol = dropCol = 0xFFB3E5FC;
        }

        private boolean needHint() { return baby || wrongStreak >= 2; }

        private boolean busy() { return pourT >= 0 || dropT >= 0 || mixT < 1 || mixPhase != ASK; }

        private boolean mixKey(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (bsel > 0) { bsel--; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (bsel < nBot - 1) { bsel++; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_UP) {   // 倒掉重来（不算错）
                if (!busy() && nDrops > 0) { mixPhase = DRAIN; phaseT = 0; sound(Sfx.WHOOSH); say("倒掉，重新来", 1.6f); }
                return true;
            }
            if (isOk(k)) {
                if (!busy() && nDrops < need) { pourBottle = botId[bsel]; pourT = 0; spawned = false; sound(Sfx.WHOOSH); }
                return true;
            }
            return k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        private float surfaceY() { return BOTTOM_Y - levelShown * CAP_H; }

        private void mixUpdate(float dt) {
            phaseT += dt;
            bselShown = approach(bselShown, bsel, 16, dt);
            levelShown = approach(levelShown, levelTarget, 5, dt);
            if (flaskShake < 9) flaskShake += dt;
            if (pourT >= 0) {
                pourT += dt / 0.95f;
                if (!spawned && pourT >= 0.42f) { spawned = true; dropT = 0; dropCol = MixData.BOTTLE_COLOR[pourBottle]; }
                if (pourT >= 1) pourT = -1;
            }
            if (dropT >= 0) {
                dropT += dt / 0.42f;
                if (dropT >= 1) {
                    dropT = -1;
                    int b = pourBottle;
                    drops[nDrops] = b;
                    prevCol = nDrops == 0 ? dropCol : newCol;
                    nDrops++;
                    curMask |= 1 << b;
                    newCol = MixData.colorOf(curMask);
                    levelTarget = Math.min(0.86f, 0.3f * nDrops);
                    mixT = 0;
                    sound(Sfx.POP);
                    ui.fx.burst(FX, surfaceY(), dropCol, 7, Ui.Fx.DOT);
                    flaskShake = 0.3f;
                }
            }
            if (mixT < 9) {
                mixT += dt / 1.0f;
                if (mixT > 1.2f) mixT = 9;
            }
            if (mixPhase == ASK && mixT >= 1 && pourT < 0 && dropT < 0 && nDrops >= need && nDrops > 0) {
                mixPhase = CHECK; phaseT = 0;
                if (curMask == tMask) {
                    mixPhase = OK;
                    cheer(FX, 380);
                    wiz.jump(1);
                    say(MixData.T_NAME[tIdx] + "调好啦！", 2f);
                    fxT = 0;
                } else {
                    oops();
                    flaskShake = 0;
                    say(wrongStreak >= 2 ? "看，亮的颜料才对" : "变成别的颜色啦，再试试", 2.4f);
                }
            }
            if (mixPhase == OK) {
                fxT += dt;
                if (fxT > 0.35f) { fxT = 0; ui.fx.burst(FX + (random.nextFloat() - 0.5f) * 200, 330 + random.nextFloat() * 160, 0xFFFFF176, 5); }
                if (phaseT > 2.0f) nextMix();
            } else if (mixPhase == CHECK) {
                if (phaseT > 1.0f) { mixPhase = DRAIN; phaseT = 0; }
            } else if (mixPhase == DRAIN) {
                if (phaseT < 0.05f) levelTarget = 0;
                if (phaseT > 0.8f) { resetFlask(); levelTarget = 0; }
            }
        }

        private void nextMix() {
            qIndex++;
            if (qIndex >= perRound) { endRound(); return; }
            loadMix();
        }

        // ------------------------------------------------------------ 冷暖色

        private void beginWarm() {
            perRound = 8;
            for (int i = 0; i < 8; i++) wOrder[i] = i;
            for (int i = 7; i > 0; i--) { int j = random.nextInt(i + 1); int t = wOrder[i]; wOrder[i] = wOrder[j]; wOrder[j] = t; }
            if (wOrder[0] == lastTarget) { int t = wOrder[0]; wOrder[0] = wOrder[7]; wOrder[7] = t; }
            lastTarget = wOrder[7];
            loadWarm();
        }

        private void loadWarm() {
            wCur = wOrder[qIndex];
            wPhase = 0; wT = 0; wBall = 0; wShake = 9; wSq = 9; wrongStreak = 0;
            say("它是暖色还是冷色？", 2.6f);
        }

        private boolean warmKey(int k) {
            if (wPhase != 0) return true;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                wDir = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                wWarmSide = wDir < 0;
                wPhase = 1; wT = 0;
                sound(Sfx.WHOOSH);
                return true;
            }
            return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || isOk(k);
        }

        private float bucketX(boolean warm) { return warm ? 480 : 1250; }

        private void warmUpdate(float dt) {
            wT += dt;
            if (wShake < 9) wShake += dt;
            if (wSq < 9) wSq += dt;
            if (wPhase == 1 && wT >= 0.55f) {
                boolean ok = wWarmSide == MixData.WC_WARM[wCur];
                wT = 0;
                wSq = 0;
                if (ok) {
                    wPhase = 3;
                    cheer(bucketX(wWarmSide), 520);
                    say(MixData.WC_NAME[wCur] + (wWarmSide ? "是暖色，像太阳！" : "是冷色，像冰雪！"), 2.4f);
                } else {
                    wPhase = 2;
                    wShake = 0;
                    oops();
                    say(wrongStreak >= 2 ? "看，亮的那边" : "再想一想", 2f);
                }
            } else if (wPhase == 2 && wT >= 0.65f) { wPhase = 0; wT = 0; }
            else if (wPhase == 3 && wT >= 1.5f) { qIndex++; if (qIndex >= perRound) endRound(); else loadWarm(); }
        }

        // ------------------------------------------------------------ 彩虹

        private void beginRainbow() {
            perRound = 7;
            int guard = 0;
            boolean sorted;
            for (int i = 0; i < 7; i++) potColor[i] = i;
            do {
                for (int i = 6; i > 0; i--) { int j = random.nextInt(i + 1); int t = potColor[i]; potColor[i] = potColor[j]; potColor[j] = t; }
                sorted = true;
                for (int i = 0; i < 7; i++) if (potColor[i] != i) sorted = false;
            } while (sorted && ++guard < 20);
            for (int i = 0; i < 7; i++) { potUsed[i] = false; potFly[i] = -1; potShake[i] = 9; sweepT[i] = -1; }
            placed = 0; rsel = 3; rselShown = 3; rbDone = -1; wrongStreak = 0;
            say("彩虹有哪些颜色？", 2.6f);
        }

        private float potX(int slot) { return 835 + (slot - 3) * 165; }

        private int stepPot(int d) {
            int i = rsel;
            while (true) {
                i += d;
                if (i < 0 || i > 6) return rsel;
                if (!potUsed[i]) return i;
            }
        }

        private boolean rainbowKey(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { int n = stepPot(-1); if (n != rsel) { rsel = n; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { int n = stepPot(1); if (n != rsel) { rsel = n; sound(Sfx.MOVE); } return true; }
            if (isOk(k)) {
                if (potUsed[rsel] || placed >= 7) return true;
                if (potColor[rsel] == placed) {
                    potUsed[rsel] = true; potFly[rsel] = 0;
                    sound(Sfx.WHOOSH);
                    wrongStreak = 0;
                    int nx = -1;
                    for (int j = 0; j < 7; j++) if (!potUsed[j] && (nx < 0 || Math.abs(j - rsel) < Math.abs(nx - rsel))) nx = j;
                    if (nx >= 0) rsel = nx;
                } else {
                    potShake[rsel] = 0;
                    oops();
                    say(wrongStreak >= 2 ? "看，亮的那一桶" : "再想想，下一层是什么颜色？", 2.2f);
                }
                return true;
            }
            return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        private void rainbowUpdate(float dt) {
            rselShown = approach(rselShown, rsel, 16, dt);
            for (int i = 0; i < 7; i++) {
                if (potShake[i] < 9) potShake[i] += dt;
                if (potFly[i] >= 0 && potFly[i] < 1) {
                    potFly[i] += dt / 0.5f;
                    if (potFly[i] >= 1) {
                        potFly[i] = 1;
                        int band = potColor[i];
                        sweepT[band] = 0;
                        placed++;
                        qIndex++;
                        sound(Sfx.POP);
                        ui.fx.burst(800, 650 - (380 - 38 * band), MixData.RB_COLOR[band], 10);
                        if (placed >= 7) { rbDone = 0; cheer(800, 450); wiz.jump(1); say("红橙黄绿青蓝紫！", 3f); }
                    }
                }
                if (sweepT[i] >= 0 && sweepT[i] < 1) sweepT[i] = Math.min(1, sweepT[i] + dt / 0.8f);
            }
            if (rbDone >= 0) { rbDone += dt; if (rbDone > 2.2f) { rbDone = -1; endRound(); } }
        }

        // ------------------------------------------------------------ 通用钩子

        private boolean gameKey(int k) { return kind == MIX ? mixKey(k) : kind == WARM ? warmKey(k) : rainbowKey(k); }

        private void gameUpdate(float dt, boolean playing) {
            wiz.pose = palPose();
            wiz.update(dt);
            if (!playing || state == TITLE) return;
            qT += dt; levelT += dt;
            if (kind == MIX) mixUpdate(dt); else if (kind == WARM) warmUpdate(dt); else rainbowUpdate(dt);
        }

        // ------------------------------------------------------------ 绘制

        private void gameDraw(Canvas c) {
            drawSky(c, Color.rgb(237, 231, 246), Color.rgb(209, 196, 233));
            for (int i = 0; i < 3; i++) ui.cloud(c, ((time * (8 + i * 4) + i * 650) % 2000) - 200, 180 + i * 250, 190 + i * 30, 110);
            paint.setColor(Color.rgb(179, 157, 219));
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(800 - 34 * (float) Math.sin(x / 240 + 0.2)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            if (state == TITLE) return;
            if (kind == MIX) drawMix(c); else if (kind == WARM) drawWarm(c); else drawRainbow(c);
            float jump = happyT < 0.7f ? (float) Math.sin(Math.PI * happyT / 0.7f) * 60 : 0;
            wiz.draw(c, X(170), Y(850 - jump), 300 * s);
            drawSay(c, 170, 470 - jump * 0.3f);
        }

        // ---------- 调色盘

        private void drawMix(Canvas c) {
            drawTargetCard(c);
            drawFlask(c);
            // 架子
            paint.setColor(Toon.OUTLINE);
            rect.set(X(FX - 400), Y(SHELF_Y + 62), X(FX + 400), Y(SHELF_Y + 96));
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            paint.setColor(0xFF8D6E63);
            rect.set(X(FX - 396), Y(SHELF_Y + 65), X(FX + 396), Y(SHELF_Y + 90));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            for (int i = 0; i < nBot; i++) drawShelfBottle(c, i);
            // 光标
            if (!busy()) {
                float x = botX(0) + (botX(nBot - 1) - botX(0)) * (nBot > 1 ? bselShown / (nBot - 1) : 0);
                float bob = (float) Math.sin(time * 5) * 6;
                paint.setColor(Color.rgb(255, 152, 0));
                path.reset();
                path.moveTo(X(x), Y(SHELF_Y - 98 + bob));
                path.lineTo(X(x - 24), Y(SHELF_Y - 134 + bob));
                path.lineTo(X(x + 24), Y(SHELF_Y - 134 + bob));
                path.close();
                c.drawPath(path, paint);
                if (nDrops > 0) ui.center(c, "▲ 倒掉重来", FX, 888, 30, 0xFF5E35B1);
            }
            // 倒的那一瓶（悬在上面）
            if (pourT >= 0) drawPourBottle(c);
            // 水滴
            if (dropT >= 0) {
                float y = lerp(MOUTH_Y - 24, surfaceY(), easeInCubic(clamp01(dropT)));
                float x = lerp(FX + 4, FX, dropT);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(x), Y(y), 17 * s, paint);
                paint.setColor(dropCol);
                c.drawCircle(X(x), Y(y), 13 * s, paint);
                paint.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(X(x - 4), Y(y - 4), 4 * s, paint);
            }
        }

        private float botX(int i) { return FX + (i - (nBot - 1) / 2f) * 170; }

        private void drawFlask(Canvas c) {
            float sh = flaskShake < 0.6f && mixPhase != OK ? (float) Math.sin(flaskShake * 34) * 8 * (1 - flaskShake / 0.6f) : 0;
            float sq = flaskShake < 0.35f && mixPhase == ASK ? 1 + 0.03f * (float) Math.sin(Math.PI * flaskShake / 0.35f) : 1;
            float jump = mixPhase == OK ? -14 * (float) Math.abs(Math.sin(Math.min(1, phaseT / 0.5f) * Math.PI)) : 0;
            c.save();
            c.translate(X(FX + sh), Y(450 + jump));
            c.scale(s * (2 - sq), s * sq);
            // 瓶子轮廓（局部坐标，中心在 (0,0)；瓶身圆心就是 (0,0)，半径 150）
            flaskPath(path);
            // 玻璃
            paint.setColor(Color.argb(95, 255, 255, 255));
            c.drawPath(path, paint);
            // 液体：切成一条条横条，颜色一路渐变
            c.save();
            c.clipPath(path);
            float top = (surfaceY() - 450 - jump * 0) , bot = 160;
            if (levelShown > 0.01f) {
                float e = easeInOutCubic(clamp01(mixT));
                int topC = mixT >= 9 ? newCol : mixColor(dropCol, newCol, e);
                int botC = mixT >= 9 ? newCol : mixColor(prevCol, newCol, e);
                int n = 18;
                float h = (bot - top) / n;
                float calm = mixT >= 9 ? 0 : 1 - e;
                for (int i = 0; i < n; i++) {
                    float t = clamp01(i / (float) (n - 1) + 0.2f * calm * (float) Math.sin(time * 4.5f + i * 0.7f));
                    paint.setColor(mixColor(topC, botC, t));
                    c.drawRect(-200, top + i * h - 0.5f, 200, top + (i + 1) * h + 1, paint);
                }
                // 液面的亮边
                paint.setColor(Color.argb(110, 255, 255, 255));
                float half = top < -90 ? 34 : (float) Math.sqrt(Math.max(0, 150 * 150 - top * top));
                rect.set(-half * 0.8f, top - 5, half * 0.8f, top + 6);
                c.drawOval(rect, paint);
            }
            c.restore();
            // 描边和高光
            ui.stroke.setStrokeWidth(10);
            ui.stroke.setColor(Toon.OUTLINE);
            c.drawPath(path, ui.stroke);
            paint.setColor(Color.argb(150, 255, 255, 255));
            rect.set(-112, -40, -92, 80);
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            c.drawCircle(-100, 112, 7, paint);
            // 瓶口
            paint.setColor(Toon.OUTLINE);
            rect.set(-50, -270, 50, -250);
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(0xFFEDE7F6);
            rect.set(-45, -268, 45, -255);
            c.drawRoundRect(rect, 7, 7, paint);
            c.restore();
        }

        /** 烧瓶：圆肚子 + 细脖子（局部坐标，圆心 (0,0)）。 */
        private void flaskPath(Path p) {
            p.reset();
            p.addCircle(0, 0, 150, Path.Direction.CW);
            p.addRect(-34, -262, 34, -90, Path.Direction.CW);
        }

        private void drawTargetCard(Canvas c) {
            float k = easeOutBack(clamp01(qT / 0.4f + 0.3f));
            c.save();
            c.scale(k, k, X(1300), Y(290));
            ui.panel(c, 1100, 130, 1500, 460, 44, Color.WHITE);
            ui.center(c, "目标颜色", 1300, 190, 38, 0xFF6D5A63);
            int col = MixData.T_COLOR[tIdx];
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(1300), Y(288), 88 * s, paint);
            paint.setColor(Toon.dark(col, 0.82f));
            c.drawCircle(X(1300), Y(288), 83 * s, paint);
            paint.setColor(col);
            c.drawCircle(X(1300), Y(281), 78 * s, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawCircle(X(1270), Y(250), 17 * s, paint);
            ui.title(c, MixData.T_NAME[tIdx], 1300, 420, MixData.T_NAME[tIdx].length() > 2 ? 52 : 60, Toon.dark(col, 0.7f));
            c.restore();
            if (need > 1 && (needHint() || mixPhase == OK)) drawRecipe(c, 1300, 530);
        }

        /** 配方：颜料圆点 + 颜料圆点 = 结果。 */
        private void drawRecipe(Canvas c, float cx, float cy) {
            int n = need;
            int items = n * 2 + 1;
            float step = 58, x0 = cx - (items - 1) * step / 2;
            int idx = 0;
            for (int b = 0; b < 5; b++) {
                if ((tMask & (1 << b)) == 0) continue;
                float x = x0 + idx * 2 * step;
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(x), Y(cy), 27 * s, paint);
                paint.setColor(MixData.BOTTLE_COLOR[b]);
                c.drawCircle(X(x), Y(cy), 23 * s, paint);
                ui.center(c, idx < n - 1 ? "+" : "=", x + step, cy + 14, 44, 0xFF5E35B1);
                idx++;
            }
            float rx = x0 + (items - 1) * step;
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(rx), Y(cy), 30 * s, paint);
            paint.setColor(MixData.T_COLOR[tIdx]);
            c.drawCircle(X(rx), Y(cy), 26 * s, paint);
        }

        private boolean hintBottle(int b) {
            return needHint() && mixPhase == ASK && (tMask & (1 << b)) != 0 && (curMask & (1 << b)) == 0;
        }

        private void drawShelfBottle(Canvas c, int i) {
            float in = easeOutBack(clamp01((qT - 0.15f - i * 0.07f) / 0.35f));
            if (in <= 0) return;
            int b = botId[i];
            if (pourT >= 0 && pourBottle == b) {
                // 倒酒的那瓶离开了架子，原位留个影子
                paint.setColor(Color.argb(40, 0, 0, 0));
                rect.set(X(botX(i) - 46), Y(SHELF_Y + 52), X(botX(i) + 46), Y(SHELF_Y + 64));
                c.drawOval(rect, paint);
                return;
            }
            float near = Math.max(0, 1 - Math.abs(i - bselShown));
            float z = in * (1 + 0.12f * near);
            float y = SHELF_Y - near * 8 * (0.6f + 0.4f * (float) Math.sin(time * 5));
            boolean glow = hintBottle(b);
            c.save();
            c.translate(X(botX(i)), Y(y));
            c.scale(z * s, z * s);
            if (glow) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setColor(Color.argb((int) (110 + 90 * g), 255, 241, 118));
                rect.set(-76 - 6 * g, -108 - 6 * g, 76 + 6 * g, 82 + 6 * g);
                c.drawRoundRect(rect, 40, 40, paint);
            }
            drawBottle(c, MixData.BOTTLE_COLOR[b], MixData.BOTTLE_NAME[b], near > 0.5f && !busy());
            c.restore();
        }

        private void drawPourBottle(Canvas c) {
            int b = pourBottle;
            int idx = 0;
            for (int i = 0; i < nBot; i++) if (botId[i] == b) idx = i;
            float p = pourT;
            float e = easeInOutCubic(clamp01(Math.min(p / 0.3f, (1 - p) / 0.3f)));
            float x = lerp(botX(idx), MOUTH_X, e), y = lerp(SHELF_Y, MOUTH_Y, e);
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(-70 * e);
            c.scale(s, s);
            drawBottle(c, MixData.BOTTLE_COLOR[b], MixData.BOTTLE_NAME[b], false);
            c.restore();
        }

        /** 颜料瓶（局部坐标，中心 (0,0)，约 100 宽 160 高）：描边 + 上亮下暗 + 高光，肚子上写颜色。 */
        private void drawBottle(Canvas c, int color, String name, boolean focus) {
            // 瓶身
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-46, -36, 54, 78);
            c.drawRoundRect(rect, 34, 34, paint);
            paint.setColor(Toon.OUTLINE);
            rect.set(-53, -45, 53, 75);
            c.drawRoundRect(rect, 38, 38, paint);
            rect.set(-23, -80, 23, -30);
            c.drawRect(rect, paint);
            paint.setColor(0xFFE1F5FE);
            rect.set(-48, -40, 48, 70);
            c.drawRoundRect(rect, 34, 34, paint);
            rect.set(-18, -78, 18, -30);
            c.drawRect(rect, paint);
            // 颜料
            paint.setColor(Toon.dark(color, 0.85f));
            rect.set(-48, -14, 48, 70);
            c.drawRoundRect(rect, 34, 34, paint);
            paint.setColor(color);
            rect.set(-48, -14, 48, 60);
            c.drawRoundRect(rect, 34, 34, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(-34, -4, -22, 40);
            c.drawRoundRect(rect, 6, 6, paint);
            // 瓶盖
            paint.setColor(Toon.OUTLINE);
            rect.set(-30, -96, 30, -72);
            c.drawRoundRect(rect, 9, 9, paint);
            paint.setColor(0xFFBCAAA4);
            rect.set(-26, -93, 26, -76);
            c.drawRoundRect(rect, 7, 7, paint);
            // 字
            boolean light = color == MixData.BOTTLE_COLOR[3] || color == MixData.BOTTLE_COLOR[1];
            ui.label(c, name, 0, 36, 56, light ? 0xFF5D4037 : Color.WHITE, light ? 0xFFFFFFFF : Toon.dark(color, 0.55f), Paint.Align.CENTER);
            if (focus) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7);
                paint.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 255, 255));
                rect.set(-62, -104, 62, 84);
                c.drawRoundRect(rect, 40, 40, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        // ---------- 冷暖色

        private void drawBucket(Canvas c, boolean warm) {
            float x = bucketX(warm), y = 560;
            float sq = wSq < 0.5f && wWarmSide == warm && wPhase != 0 ? 1 + 0.12f * (float) Math.sin(Math.PI * wSq / 0.5f) : 1;
            float rot = wShake < 0.6f && wWarmSide == warm ? (float) Math.sin(wShake * 30) * 6 * (1 - wShake / 0.6f) : 0;
            boolean glow = wrongStreak >= 2 && wPhase == 0 && warm == MixData.WC_WARM[wCur];
            int col = warm ? 0xFFFF8A65 : 0xFF4FC3F7;
            float in = easeOutBack(clamp01(levelT / 0.4f));
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(rot);
            c.scale(in * s * (2 - sq), in * s * sq);
            if (glow) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setColor(Color.argb((int) (110 + 90 * g), 255, 241, 118));
                rect.set(-166 - 8 * g, -176 - 8 * g, 166 + 8 * g, 166 + 8 * g);
                c.drawRoundRect(rect, 60, 60, paint);
            }
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(-144, -150, 150, 164);
            c.drawRoundRect(rect, 52, 52, paint);
            paint.setColor(Toon.OUTLINE);
            rect.set(-156, -166, 156, 152);
            c.drawRoundRect(rect, 58, 58, paint);
            paint.setColor(Toon.dark(col, 0.82f));
            rect.set(-150, -160, 150, 146);
            c.drawRoundRect(rect, 54, 54, paint);
            paint.setColor(col);
            rect.set(-150, -160, 150, 132);
            c.drawRoundRect(rect, 54, 54, paint);
            paint.setColor(Color.argb(80, 255, 255, 255));
            rect.set(-110, -148, 110, -130);
            c.drawRoundRect(rect, 9, 9, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(120);
            text.setColor(Color.WHITE);
            c.drawText(warm ? "☀️" : "❄️", 0, -10, text);
            ui.title(c, warm ? "暖色" : "冷色", 0, 104, 60, Color.WHITE);
            c.restore();
        }

        private void drawWarm(Canvas c) {
            drawBucket(c, true);
            drawBucket(c, false);
            int col = MixData.WC_COLOR[wCur];
            float bx = 800, by = 410, sc = 1, a = 1;
            if (wPhase == 1) {
                float t = clamp01(wT / 0.55f);
                float e = easeInOutCubic(t);
                bx = lerp(800, bucketX(wWarmSide), e);
                by = lerp(410, 520, easeInCubic(t)) - 190 * (float) Math.sin(Math.PI * t);
                sc = 1 - 0.2f * t;
            } else if (wPhase == 2) {
                float t = clamp01(wT / 0.65f);
                bx = lerp(bucketX(wWarmSide), 800, easeOutCubic(t));
                by = lerp(520, 410, easeOutCubic(t)) - 100 * (float) Math.sin(Math.PI * t);
                sc = 0.8f + 0.2f * t;
            } else if (wPhase == 3) {
                float t = clamp01(wT / 0.4f);
                bx = bucketX(wWarmSide); by = 520 + 40 * easeInCubic(t); sc = 0.8f * (1 - easeInCubic(t));
            } else {
                by += (float) Math.sin(time * 2.6f) * 10;
                float in = easeOutBack(clamp01((wT) / 0.4f));
                sc = in;
            }
            if (sc > 0.01f) {
                paint.setColor(Color.argb(40, 0, 0, 0));
                rect.set(X(800 - 70), Y(640), X(800 + 70), Y(660));
                if (wPhase == 0) c.drawOval(rect, paint);
                c.save();
                c.translate(X(bx), Y(by));
                c.scale(sc * s, sc * s);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(0, 0, 98, paint);
                paint.setColor(Toon.dark(col, 0.8f));
                c.drawCircle(0, 0, 92, paint);
                paint.setColor(col);
                c.drawCircle(0, -7, 84, paint);
                paint.setColor(Color.argb(130, 255, 255, 255));
                c.drawCircle(-30, -42, 18, paint);
                c.restore();
            }
            if (wPhase == 0) {
                ui.title(c, MixData.WC_NAME[wCur], 800, 600, 60, Toon.dark(col, 0.7f));
                ui.center(c, "◀ 暖色　　冷色 ▶", 800, 850, 46, 0xFF5E35B1);
            }
        }

        // ---------- 彩虹

        private void drawRainbow(Canvas c) {
            float baseY = 650;
            ui.title(c, "彩虹，从外到里是什么颜色？", 800, 168, 40, 0xFF5E35B1);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.BUTT);
            for (int k = 0; k < 7; k++) {
                float r = 380 - 38 * k;
                rect.set(X(800 - r), Y(baseY - r), X(800 + r), Y(baseY + r));
                paint.setStrokeWidth(36 * s);
                paint.setColor(Color.argb(55, 94, 53, 177));
                c.drawArc(rect, 180, 180, false, paint);
                if (sweepT[k] >= 0) {
                    float sw = 180 * easeOutCubic(clamp01(sweepT[k]));
                    paint.setStrokeWidth(42 * s);
                    paint.setColor(Toon.OUTLINE);
                    c.drawArc(rect, 180, sw, false, paint);
                    paint.setStrokeWidth(35 * s);
                    paint.setColor(MixData.RB_COLOR[k]);
                    c.drawArc(rect, 180, sw, false, paint);
                }
            }
            paint.setStyle(Paint.Style.FILL);
            // 云朵托着彩虹两端
            ui.cloud(c, 440, 640, 200, 235);
            ui.cloud(c, 1160, 640, 200, 235);
            if (rbDone >= 0) {
                String s7 = "红 橙 黄 绿 青 蓝 紫";
                float k = easeOutBack(clamp01(rbDone / 0.5f));
                c.save();
                c.scale(k, k, X(800), Y(560));
                ui.title(c, s7, 800, 575, 52, 0xFF6A1B9A);
                c.restore();
            }
            // 颜料桶
            for (int i = 0; i < 7; i++) drawPot(c, i);
        }

        private void drawPot(Canvas c, int i) {
            if (potUsed[i] && potFly[i] >= 1) return;
            float in = easeOutBack(clamp01((levelT - 0.1f - i * 0.06f) / 0.35f));
            if (in <= 0) return;
            int band = potColor[i];
            float x = potX(i), y = 775, z = in, rot = 0;
            if (potFly[i] >= 0) {
                float e = easeInOutCubic(clamp01(potFly[i]));
                float tx = 800, ty = 650 - (380 - 38 * band);
                x = lerp(x, tx, e);
                y = lerp(775, ty, e) - 80 * (float) Math.sin(Math.PI * e);
                z = lerp(1, 0.5f, e);
            } else {
                float near = Math.max(0, 1 - Math.abs(i - rselShown));
                z *= 1 + 0.14f * near;
                y -= near * 10 * (0.6f + 0.4f * (float) Math.sin(time * 5));
                if (potShake[i] < 0.6f) rot = (float) Math.sin(potShake[i] * 30) * 12 * (1 - potShake[i] / 0.6f);
            }
            boolean glow = potFly[i] < 0 && placed < 7 && band == placed && (baby || wrongStreak >= 2);
            boolean cur = potFly[i] < 0 && Math.abs(i - rselShown) < 0.5f && placed < 7;
            int col = MixData.RB_COLOR[band];
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(rot);
            c.scale(z * s, z * s);
            if (glow) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setColor(Color.argb((int) (110 + 90 * g), 255, 241, 118));
                c.drawCircle(0, 0, 82 + 8 * g, paint);
            }
            paint.setColor(Color.argb(50, 0, 0, 0));
            c.drawCircle(4, 10, 66, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(0, 0, 68, paint);
            paint.setColor(Toon.dark(col, 0.8f));
            c.drawCircle(0, 0, 63, paint);
            paint.setColor(col);
            c.drawCircle(0, -6, 57, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawCircle(-22, -30, 12, paint);
            boolean light = band == 2;
            ui.label(c, MixData.RB_NAME[band], 0, 20, 56, light ? 0xFF5D4037 : Color.WHITE, light ? Color.WHITE : Toon.dark(col, 0.55f), Paint.Align.CENTER);
            if (cur) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8);
                paint.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 255, 255));
                c.drawCircle(0, 0, 80, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

    }
}
