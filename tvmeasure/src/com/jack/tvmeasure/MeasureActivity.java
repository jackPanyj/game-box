package com.jack.tvmeasure;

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
 * 量词和反义词：小兔子老师陪着学。
 * - 接量词：一件东西撑着小降落伞飘在半空，题目是「一 ？ 猫」。◀ ▶ 选脚下的篮子（篮子上写着「只、条、辆…」），
 *   OK 松手，东西掉进选中的篮子。对了篮子弹一下、量词填进题目；错了东西弹回空中，连错两次对的篮子会发光。
 * - 翻牌找反义词：背面朝上的牌，◀ ▶ ▲ ▼ 选牌、OK 翻开，翻出一对反义词（大—小）就配成功；不是一对会翻回去。
 * 宝宝模式：只有两个篮子；翻牌只有 3 对最简单的，翻错后牌面停得更久。
 */
public class MeasureActivity extends Activity {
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
            prefs = context.getSharedPreferences("tvmeasure", Context.MODE_PRIVATE);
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

        private static final String GAME_NAME = "量词和反义词", HUD_ICON = "🐱";
        private static final int ACCENT = 0xFF4DB6AC, TITLE_COL = 0xFF00897B, HUD_COL = 0xFF26A69A;
        private static final String[] LV_ICON = {"🐱 只", "🚗 辆", "✈️ 架", "大↔小", "🔥↔❄️"};
        private static final String[] LV_NAME = {"接小动物", "接小物件", "量词挑战", "翻牌找朋友", "反义词赛"};
        private static final String[] BABY_ICON = {"🐱 只", "大↔小"};
        private static final String[] BABY_NAME = {"接小动物", "找朋友"};
        private static final int[] PAIR_COLORS = {0xFFFFAB91, 0xFF90CAF9, 0xFFA5D6A7, 0xFFCE93D8, 0xFFFFE082, 0xFF80DEEA};

        // 玩法一：接量词。东西慢慢飘下来，◀ ▶ 选篮子，OK 松手，掉进选中的篮子。
        private static final int HOVER = 0, DROP = 1, RIGHT = 2, BOUNCE = 3;
        private static final float MOUTH_Y = 640, BASKET_Y = 735, HOVER_Y = 390;
        private boolean memory;
        private final int[] order = new int[16];
        private int lastNoun = -1, cur, nBask, rightIdx, sel, dropSel, phase;
        private final char[] bch = new char[4];
        private final float[] bSq = new float[4], bShake = new float[4];
        private float itemX, itemY, dropV, phaseT, qT, selShown, slotPop = 9;

        // 玩法二：翻牌找反义词。
        private static final int DOWN = 0, UP = 1, DONE = 2;
        private int nCards, cols, rows, firstUp, secondUp, pairsLeft;
        private float cw, chh, pitchX, pitchY, cx0, cy0, resolveT, missCount;
        private boolean evaluated;
        private final int[] cardPair = new int[12], cardState = new int[12];
        private final String[] cardCh = new String[12], cardEm = new String[12];
        private final float[] flipP = new float[12], cShake = new float[12], cPop = new float[12];
        private int lastPairKey;
        private float curX, curY;

        private void gameInit() {
            pal = Critter.bunny();
            pal.lookFront = true;
        }

        private void beginLevel() {
            memory = baby ? level == 1 : level >= 3;
            if (memory) beginMemory(); else beginCatch();
        }

        // ------------------------------------------------------------ 接量词

        private void beginCatch() {
            perRound = baby ? 6 : 8;
            int ch = level > 2 ? 2 : level;
            int[] pool = new int[MeasureData.NC];
            int n = 0;
            for (int i = 0; i < MeasureData.NC; i++) if (Integer.parseInt(MeasureData.COUNT[i][4]) == ch) pool[n++] = i;
            for (int i = n - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = pool[i]; pool[i] = pool[j]; pool[j] = t; }
            if (pool[0] == lastNoun && n > 1) { int t = pool[0]; pool[0] = pool[1]; pool[1] = t; }
            for (int i = 0; i < perRound; i++) order[i] = pool[i];
            lastNoun = pool[perRound - 1];
            loadCatch();
        }

        private void loadCatch() {
            cur = order[qIndex];
            nBask = baby ? 2 : 3;
            rightIdx = MeasureData.baskets(cur, nBask, random, bch);
            for (int i = 0; i < 4; i++) { bSq[i] = 9; bShake[i] = 9; }
            sel = nBask / 2; selShown = sel;
            itemX = basketX(sel); itemY = 90; phase = HOVER; phaseT = 0; qT = 0; slotPop = 9;
            wrongStreak = 0;
            say("它是什么量词？", 2.4f);
        }

        private float basketX(int i) { return 800 + (i - (nBask - 1) / 2f) * 320; }

        private boolean catchKey(int k) {
            if (phase != HOVER) return true;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < nBask - 1) { sel++; sound(Sfx.MOVE); } return true; }
            if (isOk(k)) { dropSel = sel; phase = DROP; phaseT = 0; dropV = 260; sound(Sfx.WHOOSH); return true; }
            return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        private void catchUpdate(float dt) {
            qT += dt; phaseT += dt;
            for (int i = 0; i < 4; i++) { if (bSq[i] < 9) bSq[i] += dt; if (bShake[i] < 9) bShake[i] += dt; }
            if (slotPop < 9) slotPop += dt;
            selShown = approach(selShown, sel, 14, dt);
            switch (phase) {
                case HOVER:
                    itemX = approach(itemX, basketX(sel), 6, dt);
                    itemY = approach(itemY, HOVER_Y, 3.2f, dt);
                    break;
                case DROP:
                    dropV += 2600 * dt;
                    itemY += dropV * dt;
                    itemX = approach(itemX, basketX(dropSel), 14, dt);
                    if (itemY >= MOUTH_Y) {
                        itemY = MOUTH_Y;
                        phaseT = 0;
                        bSq[dropSel] = 0;
                        if (dropSel == rightIdx) {
                            phase = RIGHT;
                            slotPop = 0;
                            cheer(basketX(dropSel), MOUTH_Y - 60);
                            pal.jump(1);
                        } else {
                            phase = BOUNCE;
                            bShake[dropSel] = 0;
                            oops();
                            pal.poke();
                            say(wrongStreak >= 2 ? "看，亮亮的篮子" : "再试试看", 2f);
                        }
                    }
                    break;
                case RIGHT:
                    if (phaseT > 1.5f) nextCatch();
                    break;
                default:   // BOUNCE：弹回空中，再回到悬停
                    if (phaseT > 0.75f) { phase = HOVER; phaseT = 0; itemY = HOVER_Y; }
                    break;
            }
        }

        private void nextCatch() {
            qIndex++;
            if (qIndex >= perRound) { endRound(); return; }
            loadCatch();
        }

        // ------------------------------------------------------------ 翻牌

        private void beginMemory() {
            int pairs = baby ? 3 : level == 3 ? 4 : 6;
            perRound = pairs;
            nCards = pairs * 2;
            if (pairs == 3) { cols = 3; rows = 2; pitchX = 300; pitchY = 270; cw = 240; chh = 240; cx0 = 880; cy0 = 490; }
            else if (pairs == 4) { cols = 4; rows = 2; pitchX = 270; pitchY = 275; cw = 230; chh = 240; cx0 = 880; cy0 = 500; }
            else { cols = 4; rows = 3; pitchX = 270; pitchY = 215; cw = 230; chh = 190; cx0 = 880; cy0 = 510; }
            int minT = baby ? 0 : level == 3 ? 0 : 1, maxT = baby ? 0 : level == 3 ? 1 : 2;
            int[] pool = new int[MeasureData.NA];
            int n = 0;
            for (int i = 0; i < MeasureData.NA; i++) {
                int t = Integer.parseInt(MeasureData.ANTONYM[i][4]);
                if (t >= minT && t <= maxT) pool[n++] = i;
            }
            int[] pick = new int[6];
            int key;
            int guard = 0;
            do {
                for (int i = n - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = pool[i]; pool[i] = pool[j]; pool[j] = t; }
                key = 0;
                for (int i = 0; i < pairs; i++) { pick[i] = pool[i]; key += pool[i] * (i + 7); }
            } while (key == lastPairKey && ++guard < 10);
            lastPairKey = key;
            for (int i = 0; i < pairs; i++) {
                String[] p = MeasureData.ANTONYM[pick[i]];
                cardPair[i * 2] = pick[i]; cardCh[i * 2] = p[0]; cardEm[i * 2] = p[2];
                cardPair[i * 2 + 1] = pick[i]; cardCh[i * 2 + 1] = p[1]; cardEm[i * 2 + 1] = p[3];
            }
            for (int i = nCards - 1; i > 0; i--) {
                int j = random.nextInt(i + 1);
                int t = cardPair[i]; cardPair[i] = cardPair[j]; cardPair[j] = t;
                String a = cardCh[i]; cardCh[i] = cardCh[j]; cardCh[j] = a;
                String b = cardEm[i]; cardEm[i] = cardEm[j]; cardEm[j] = b;
            }
            for (int i = 0; i < 12; i++) { cardState[i] = DOWN; flipP[i] = 0; cShake[i] = 9; cPop[i] = 9; }
            firstUp = secondUp = -1; evaluated = false; resolveT = 0;
            sel = 0; selShown = 0; qT = 0; missCount = 0; wrongStreak = 0;
            curX = cardX(0); curY = cardY(0);
            say("找反义词朋友！", 2.4f);
        }

        private float cardX(int i) { return cx0 + (i % cols - (cols - 1) / 2f) * pitchX; }
        private float cardY(int i) { return cy0 + (i / cols - (rows - 1) / 2f) * pitchY; }

        private boolean memoryKey(int k) {
            int r = sel / cols, c = sel % cols;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (c > 0) { sel--; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (c < cols - 1) { sel++; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_UP) { if (r > 0) { sel -= cols; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) { if (r < rows - 1) { sel += cols; sound(Sfx.MOVE); } return true; }
            if (isOk(k)) {
                if (secondUp >= 0 || cardState[sel] != DOWN) return true;
                cardState[sel] = UP;
                sound(Sfx.TICK);
                if (firstUp < 0) firstUp = sel; else { secondUp = sel; resolveT = 0; evaluated = false; }
                return true;
            }
            return false;
        }

        private void memoryUpdate(float dt) {
            qT += dt;
            curX = approach(curX, cardX(sel), 18, dt);
            curY = approach(curY, cardY(sel), 18, dt);
            for (int i = 0; i < nCards; i++) {
                float target = cardState[i] == DOWN ? 0 : 1;
                if (flipP[i] < target) flipP[i] = Math.min(target, flipP[i] + dt / 0.3f);
                else if (flipP[i] > target) flipP[i] = Math.max(target, flipP[i] - dt / 0.3f);
                if (cShake[i] < 9) cShake[i] += dt;
                if (cPop[i] < 9) cPop[i] += dt;
            }
            if (secondUp >= 0) {
                resolveT += dt;
                if (!evaluated && resolveT > 0.75f) {
                    evaluated = true;
                    if (cardPair[firstUp] == cardPair[secondUp]) {
                        cardState[firstUp] = cardState[secondUp] = DONE;
                        cPop[firstUp] = cPop[secondUp] = 0;
                        qIndex++;
                        wrongStreak = 0;
                        String[] p = MeasureData.ANTONYM[cardPair[firstUp]];
                        cheer((cardX(firstUp) + cardX(secondUp)) / 2, (cardY(firstUp) + cardY(secondUp)) / 2);
                        ui.fx.burst(cardX(firstUp), cardY(firstUp), 0xFFFFF176, 10);
                        ui.fx.burst(cardX(secondUp), cardY(secondUp), 0xFFFFF176, 10);
                        say(p[0] + " 和 " + p[1] + "，是反义词！", 2.4f);
                        pal.jump(1);
                        firstUp = secondUp = -1;
                        if (qIndex >= perRound) resolveT = -1.2f;   // 全配好了：多等一会儿再结算
                    } else {
                        cShake[firstUp] = cShake[secondUp] = 0;
                        missCount++;
                        oops();
                        mistakes = (int) (missCount / 2);   // 翻牌要靠记忆，两次翻错才算一次
                        pal.poke();
                        say(wrongStreak >= 2 ? "看，亮的是它的朋友" : "不是一对，再找找", 2.2f);
                    }
                } else if (evaluated && firstUp >= 0 && resolveT > (baby ? 1.8f : 1.3f)) {
                    cardState[firstUp] = DOWN; cardState[secondUp] = DOWN;
                    firstUp = secondUp = -1;
                }
            } else if (qIndex >= perRound && resolveT < 0) {
                resolveT += dt;
                if (resolveT >= 0) { resolveT = 0; endRound(); }
            }
        }

        // ------------------------------------------------------------ 通用钩子

        private boolean gameKey(int k) { return memory ? memoryKey(k) : catchKey(k); }

        private void gameUpdate(float dt, boolean playing) {
            pal.pose = palPose();
            pal.update(dt);
            if (!playing || state == TITLE) return;
            if (memory) memoryUpdate(dt); else catchUpdate(dt);
        }

        // ------------------------------------------------------------ 绘制

        private void gameDraw(Canvas c) {
            boolean mem = memory && state != TITLE;
            if (mem) drawSky(c, Color.rgb(224, 242, 241), Color.rgb(178, 223, 219));
            else drawSky(c, Color.rgb(225, 245, 254), Color.rgb(179, 229, 252));
            for (int i = 0; i < 3; i++) ui.cloud(c, ((time * (9 + i * 4) + i * 700) % 2000) - 200, 170 + i * 260, 190 + i * 30, 120);
            paint.setColor(mem ? Color.rgb(128, 203, 196) : Color.rgb(165, 214, 167));
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(770 - 36 * (float) Math.sin(x / 280 + 0.5)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            if (state == TITLE) return;
            if (memory) drawMemory(c); else drawCatch(c);
            float jump = happyT < 0.7f ? (float) Math.sin(Math.PI * happyT / 0.7f) * 60 : 0;
            pal.draw(c, X(170), Y(830 - jump), 280 * s);
            drawSay(c, 170, 480 - jump * 0.3f);
        }

        // ---------- 接量词

        private void drawCatch(Canvas c) {
            String[] e = MeasureData.COUNT[cur];
            // 题目：一 ？ 名词
            float pk = easeOutBack(clamp01(qT / 0.4f));
            c.save();
            c.scale(pk, pk, X(800), Y(165));
            ui.panel(c, 520, 108, 1080, 222, 48, Color.WHITE);
            ui.title(c, "一", 640, 190, 84, 0xFF5D4037);
            float sp = slotPop < 0.45f ? 1 + 0.25f * (float) Math.sin(Math.PI * slotPop / 0.45f) : 1;
            c.save();
            c.scale(sp, sp, X(790), Y(165));
            paint.setColor(0xFFE0F2F1);
            rect.set(X(742), Y(124), X(838), Y(206));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(0xFF26A69A);
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            if (slotPop < 9) ui.title(c, e[2], 790, 190, 76, 0xFF00897B);
            else ui.center(c, "？", 790, 188, 70, alpha(0xFF26A69A, 0.55f + 0.45f * (float) Math.sin(time * 4)));
            c.restore();
            ui.title(c, e[0], 955 + (e[0].length() > 2 ? 22 : 0), 190, e[0].length() > 2 ? 70 : 84, 0xFF5D4037);
            c.restore();
            // 篮子（后半）+ 东西 + 篮子（前半）
            for (int i = 0; i < nBask; i++) drawBasket(c, i, true);
            drawItem(c, e[1]);
            for (int i = 0; i < nBask; i++) drawBasket(c, i, false);
            if (phase == HOVER) {
                float bob = (float) Math.sin(time * 5) * 6;
                float x = basketX(0) + (basketX(nBask - 1) - basketX(0)) * (nBask > 1 ? selShown / (nBask - 1) : 0);
                paint.setColor(Color.rgb(255, 152, 0));
                path.reset();
                path.moveTo(X(x), Y(BASKET_Y - 150 + bob));
                path.lineTo(X(x - 24), Y(BASKET_Y - 186 + bob));
                path.lineTo(X(x + 24), Y(BASKET_Y - 186 + bob));
                path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawItem(Canvas c, String emoji) {
            float x = itemX, y = itemY;
            float sc = 1, a = 1;
            if (phase == RIGHT) { float t = clamp01(phaseT / 0.35f); sc = 1 - 0.55f * easeInCubic(t); y += 40 * easeInCubic(t); }
            else if (phase == BOUNCE) {
                float t = clamp01(phaseT / 0.7f);
                y = lerp(MOUTH_Y, HOVER_Y, easeOutCubic(t)) - 90 * (float) Math.sin(Math.PI * t);
            }
            float bob = phase == HOVER ? (float) Math.sin(time * 2.4f) * 7 : 0;
            // 降落伞：悬停时撑着，松手后收起
            float para = phase == HOVER ? 1 : phase == BOUNCE ? clamp01((phaseT - 0.4f) / 0.3f) : 0;
            if (para > 0.01f) {
                float py = y + bob - 118;
                c.save();
                c.scale(para, para, X(x), Y(py + 70));
                ui.stroke.setStrokeWidth(4 * s);
                ui.stroke.setColor(0xFF8D6E63);
                c.drawLine(X(x - 62), Y(py), X(x - 14), Y(y + bob - 40), ui.stroke);
                c.drawLine(X(x + 62), Y(py), X(x + 14), Y(y + bob - 40), ui.stroke);
                for (int k = 0; k < 3; k++) {
                    paint.setColor(k == 1 ? 0xFFFFFFFF : 0xFFFF7043);
                    rect.set(X(x - 66 + k * 44), Y(py - 52), X(x - 22 + k * 44), Y(py + 8));
                    c.drawArc(rect, 180, 180, true, paint);
                }
                paint.setColor(Toon.OUTLINE);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4 * s);
                rect.set(X(x - 66), Y(py - 52), X(x + 66), Y(py + 8));
                c.drawArc(rect, 180, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
                c.restore();
            }
            // 影子
            if (phase != RIGHT) {
                paint.setColor(Color.argb(30, 0, 0, 0));
                float sh = 1 - clamp01((MOUTH_Y - y) / 600f) * 0.5f;
                rect.set(X(x - 60 * sh), Y(BASKET_Y + 50), X(x + 60 * sh), Y(BASKET_Y + 66));
                c.drawOval(rect, paint);
            }
            c.save();
            c.scale(sc, sc, X(x), Y(y + bob));
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(150 * s);
            text.setColor(Color.WHITE);
            c.drawText(emoji, X(x), Y(y + bob + 52), text);
            c.restore();
        }

        private void drawBasket(Canvas c, int i, boolean back) {
            float x = basketX(i), y = BASKET_Y;
            float in = easeOutBack(clamp01((qT - 0.2f - i * 0.08f) / 0.35f));
            if (in <= 0) return;
            float near = Math.max(0, 1 - Math.abs(i - selShown));
            float k = in * (1 + 0.1f * near);
            float sq = bSq[i] < 0.5f ? 1 + 0.12f * (float) Math.sin(Math.PI * bSq[i] / 0.5f) : 1;
            float rot = bShake[i] < 0.6f ? (float) Math.sin(bShake[i] * 30) * 6 * (1 - bShake[i] / 0.6f) : 0;
            boolean glow = i == rightIdx && wrongStreak >= 2 && phase != RIGHT;
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(rot);
            c.scale(k * s * (2 - sq), k * s * sq);
            if (back) {
                if (glow) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(Color.argb((int) (100 + 90 * g), 255, 241, 118));
                    rect.set(-150 - 8 * g, -120 - 8 * g, 150 + 8 * g, 80 + 8 * g);
                    c.drawRoundRect(rect, 60, 60, paint);
                }
                paint.setColor(Toon.OUTLINE);
                rect.set(-132, -78, 132, -42);
                c.drawOval(rect, paint);
                paint.setColor(0xFF6D4C41);
                rect.set(-127, -74, 127, -46);
                c.drawOval(rect, paint);
            } else {
                // 篮身：上宽下窄的梯形，描边 + 上亮下暗 + 高光
                path.reset();
                path.moveTo(-132, -60); path.lineTo(132, -60); path.lineTo(100, 70);
                path.quadTo(0, 90, -100, 70); path.close();
                ui.stroke.setStrokeWidth(10);
                ui.stroke.setColor(Toon.OUTLINE);
                ui.stroke.setStyle(Paint.Style.STROKE);
                c.drawPath(path, ui.stroke);
                paint.setColor(0xFFC8975A);
                c.drawPath(path, paint);
                c.save();
                c.clipPath(path);
                paint.setColor(0xFFDDB173);
                c.drawRect(-140, -62, 140, -4, paint);
                paint.setColor(Color.argb(60, 120, 70, 20));
                for (int r = 0; r < 4; r++) c.drawRect(-140, -20 + r * 26, 140, -12 + r * 26, paint);
                for (int cc = -3; cc <= 3; cc++) c.drawRect(cc * 40 - 3, -60, cc * 40 + 3, 90, paint);
                c.restore();
                paint.setColor(Color.argb(90, 255, 255, 255));
                rect.set(-110, -54, 60, -44);
                c.drawRoundRect(rect, 5, 5, paint);
                // 把量词写在篮子上
                ui.label(c, String.valueOf(bch[i]), 0, 38, 84, 0xFFFFFFFF, 0xFF6D4C41, Paint.Align.CENTER);
                if (near > 0.5f && phase == HOVER) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(8);
                    paint.setColor(Color.argb((int) (190 + 60 * Math.sin(time * 6)), 255, 255, 255));
                    rect.set(-146, -72, 146, 84);
                    c.drawRoundRect(rect, 40, 40, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            c.restore();
        }

        // ---------- 翻牌

        private void drawMemory(Canvas c) {
            float tk = easeOutBack(clamp01(qT / 0.4f));
            c.save();
            c.scale(tk, tk, X(880), Y(140));
            ui.title(c, "找一找：反义词朋友", 880, 150, 46, 0xFF00796B);
            c.restore();
            for (int i = 0; i < nCards; i++) drawFlipCard(c, i);
            // 光标（位置缓动跟随）
            if (secondUp < 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(9 * s);
                paint.setColor(Color.argb((int) (210 + 45 * Math.sin(time * 6)), 255, 152, 0));
                rect.set(X(curX - cw / 2 - 12), Y(curY - chh / 2 - 12), X(curX + cw / 2 + 12), Y(curY + chh / 2 + 12));
                c.drawRoundRect(rect, 40 * s, 40 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void drawFlipCard(Canvas c, int i) {
            float in = easeOutBack(clamp01((qT - 0.1f - i * 0.05f) / 0.35f));
            if (in <= 0) return;
            float x = cardX(i), y = cardY(i);
            float e = easeInOutCubic(flipP[i]);
            float sx = Math.abs((float) Math.cos(Math.PI * e));
            boolean face = e > 0.5f;
            float rot = cShake[i] < 0.6f && cardState[i] != DONE ? (float) Math.sin(cShake[i] * 30) * 7 * (1 - cShake[i] / 0.6f) : 0;
            float pop = cPop[i] < 0.5f ? 1 + 0.14f * (float) Math.sin(Math.PI * cPop[i] / 0.5f) : 1;
            float bob = cardState[i] == DONE ? (float) Math.sin(time * 3 + i) * 4 : 0;
            boolean hint = wrongStreak >= 2 && firstUp >= 0 && secondUp < 0 && i != firstUp && cardState[i] == DOWN
                    && cardPair[i] == cardPair[firstUp];
            float lift = cardState[i] == UP ? -10 * (float) Math.sin(Math.PI * Math.min(1, flipP[i])) : 0;
            c.save();
            c.translate(X(x), Y(y + bob + lift));
            c.rotate(rot);
            c.scale(in * pop * Math.max(0.02f, sx) * s, in * pop * s);
            float w = cw / 2, h = chh / 2;
            if (hint) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setColor(Color.argb((int) (110 + 90 * g), 255, 241, 118));
                rect.set(-w - 14 - 6 * g, -h - 14 - 6 * g, w + 14 + 6 * g, h + 14 + 6 * g);
                c.drawRoundRect(rect, 44, 44, paint);
            }
            paint.setColor(Color.argb(46, 0, 0, 0));
            rect.set(-w + 4, -h + 12, w + 4, h + 12);
            c.drawRoundRect(rect, 34, 34, paint);
            paint.setColor(Toon.OUTLINE);
            rect.set(-w - 5, -h - 5, w + 5, h + 5);
            c.drawRoundRect(rect, 38, 38, paint);
            if (!face) {
                paint.setColor(0xFF00897B);
                rect.set(-w, -h, w, h);
                c.drawRoundRect(rect, 33, 33, paint);
                paint.setColor(0xFF26A69A);
                rect.set(-w, -h, w, h - 10);
                c.drawRoundRect(rect, 33, 33, paint);
                paint.setColor(Color.argb(80, 255, 255, 255));
                rect.set(-w + 16, -h + 10, w - 16, -h + 26);
                c.drawRoundRect(rect, 8, 8, paint);
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(Math.min(w, h) * 1.1f);
                text.setColor(0x99FFFFFF);
                c.drawText("？", 0, Math.min(w, h) * 0.38f, text);
            } else {
                int col = cardState[i] == DONE ? PAIR_COLORS[cardPair[i] % 6] : 0xFFFFFDE7;
                paint.setColor(Toon.dark(col, 0.86f));
                rect.set(-w, -h, w, h);
                c.drawRoundRect(rect, 33, 33, paint);
                paint.setColor(col);
                rect.set(-w, -h, w, h - 10);
                c.drawRoundRect(rect, 33, 33, paint);
                paint.setColor(Color.argb(90, 255, 255, 255));
                rect.set(-w + 16, -h + 10, w - 16, -h + 26);
                c.drawRoundRect(rect, 8, 8, paint);
                boolean hasEm = cardEm[i].length() > 0;
                float charSize = Math.min(w, h) * (hasEm ? 0.95f : 1.25f);
                text.setTextAlign(Paint.Align.CENTER);
                if (hasEm) {
                    text.setTextSize(Math.min(w, h) * (cardEm[i].length() > 2 ? 0.42f : 0.62f));
                    text.setColor(Color.WHITE);
                    c.drawText(cardEm[i], 0, -h * 0.22f, text);
                }
                ui.title(c, cardCh[i], 0, hasEm ? h * 0.52f : h * 0.38f, charSize, 0xFF4E342E);
            }
            c.restore();
        }
    }
}
