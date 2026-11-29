package com.jack.tvflag;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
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
 * 认识国旗：旗杆升旗。27 个常见国家的国旗全部用 Canvas 现画（颜色、图案按官方规格）。
 * - 找旗子：名牌上有国家名和小动物，◀ ▶ 选一面旗，OK 把它升上旗杆。
 * - 认国家：一面大旗缓缓升起，选对应的名牌。
 * - 第一关“我们的国旗”：永远找五星红旗。答错只晃一下，连错两次亮出正确答案。▲ 给提示。
 */
public class FlagActivity extends Activity {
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
        static final float W = 1600, H = 900;
        static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        static final String PREF = "flag", GAME_NAME = "认识国旗", HUD_ICON = "🚩";
        static final int ACCENT = 0xFFE53935, TITLE_COL = 0xFFD32F2F;
        static final int PER_ROUND = 6, PER_ROUND_BABY = 5;
        static final String[] LV_ICON = {"⭐", "🏁", "☪ ⭐", "🌍"};
        static final String[] LV_NAME = {"我们的国旗", "条纹国旗", "十字和星月", "世界旗大会"};
        static final String[] BABY_ICON = {"⭐", "🏁", "🌍"};
        static final String[] BABY_NAME = {"我们的国旗", "条纹国旗", "认识国旗"};


        final Ui ui = new Ui();
        final Critter bear = Critter.bear();
        final Random random = new Random();
        final SharedPreferences prefs;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF rect = new RectF();
        final Path path = new Path();
        Sfx sfx = new Sfx();
        Music music = new Music();
        boolean soundOn, musicOn, hidden, frameScheduled;
        long lastFrame;

        final boolean baby = KidCare.baby();
        final String suffix = baby ? "_baby" : "";
        final int levelCount = baby ? BABY_NAME.length : LV_NAME.length;
        final int perRound = baby ? PER_ROUND_BABY : PER_ROUND;

        int state = TITLE, level, selLevel, unlocked, totalStars, qIndex, mistakes, wrongRun, earned, starsSounded;
        final int[] lvStars = new int[12];
        boolean qSolved;
        float time, cardT, overT, lvShown, lvNudge, starPulse, shownStars;
        float happyT = 9, oopsT = 9, sayT = 9, sayDur = 2;
        String say = "";
        float bearX = 160, bearY = 815, bearSize = 300;
        boolean bearOn = true;
        float s = 1, ox, oy;

        float X(float x) { return ox + x * s; }
        float Y(float y) { return oy + y * s; }

        static final int FIND_FLAG = 0, FIND_NAME = 1;
        static final int ASK = 0, RIGHT = 1;
        static final int[] POOL_STRIPE = {Flags.JP, Flags.FR, Flags.DE, Flags.RU, Flags.IT, Flags.NL, Flags.IE, Flags.TH, Flags.PL};
        static final int[] POOL_CROSS = {Flags.UK, Flags.SE, Flags.CH, Flags.GR, Flags.NO, Flags.FI, Flags.TR, Flags.SG, Flags.VN, Flags.CL};
        static final int[] POOL_BABY_WORLD = {Flags.CN, Flags.US, Flags.JP, Flags.UK, Flags.FR, Flags.DE, Flags.BR, Flags.CA};
        static final int[] POOL_BABY_STRIPE = {Flags.JP, Flags.FR, Flags.DE, Flags.RU, Flags.IT, Flags.NL};
        static final float[] OPT_X3 = {520, 880, 1240}, OPT_X2 = {700, 1060};
        static final String[] PRAISE = {"真棒！", "找对啦！", "好眼力！", "太厉害了！", "就是它！"};

        final Flags flags = new Flags();
        final int[] opts = new int[3];
        final float[] liftT = new float[3], wob = new float[3];
        final int[] liftDir = new int[3];
        final float[] liftPeak = new float[3];
        int mode, nOpt, ansIdx, targetId, sel, phase, lastTarget = -1, lastKey = -1, lastAns = -1, sameAns;
        long usedMask;
        float selShown, qT, phaseT, heroT, hintPulse, mascotT = 9;
        boolean qReady;


        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(levelCount - 1, prefs.getInt("unlock" + suffix, 0));
            for (int i = 0; i < levelCount; i++) lvStars[i] = prefs.getInt("stars" + suffix + "_" + i, 0);
            countStars();
            selLevel = unlocked;
            lvShown = selLevel;
            shownStars = totalStars;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            bear.body = Color.rgb(161, 120, 88); bear.belly = Color.rgb(239, 214, 186); bear.inner = Color.rgb(239, 154, 154);
            bear.rebuild();
            bear.lookFront = true;
            gameInit();
        }

        void countStars() {
            totalStars = 0;
            for (int i = 0; i < levelCount; i++) totalStars += lvStars[i];
        }

        // ------------------------------------------------------------ 流程

        void startLevel(int lv) {
            level = lv;
            qIndex = 0; mistakes = 0; wrongRun = 0; qSolved = false;
            ui.fx.clear();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            onStartLevel();
            newQuestion();
        }

        int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

        /** 答对：小熊跳一下、冒星星、好听的音效。 */
        void cheer(float x, float y) {
            qSolved = true;
            happyT = 0;
            bear.jump(1);
            sound(Sfx.RIGHT);
            ui.fx.burst(x, y, Color.rgb(255, 235, 59), 18);
        }

        /** 答错：只轻轻晃一下，不扣分，只是星星可能少一颗。 */
        void nudgeWrong() {
            oopsT = 0;
            bear.poke();
            sound(Sfx.OOPS);
            mistakes++;
            wrongRun++;
        }

        /** 连续答错两次以上就给提示。 */
        boolean hint() { return wrongRun >= 2; }

        void advance() {
            qIndex++;
            wrongRun = 0; qSolved = false;
            if (qIndex >= perRound) { finishRound(); return; }
            newQuestion();
        }

        void finishRound() {
            earned = mistakes == 0 ? 3 : mistakes <= Math.max(2, perRound / 3) ? 2 : 1;
            SharedPreferences.Editor ed = prefs.edit();
            if (earned > lvStars[level]) { lvStars[level] = earned; ed.putInt("stars" + suffix + "_" + level, earned); }
            if (level + 1 > unlocked && level + 1 < levelCount) { unlocked = level + 1; ed.putInt("unlock" + suffix, unlocked); }
            ed.apply();
            countStars();
            selLevel = Math.min(unlocked, level + 1);
            state = OVER; cardT = 0; overT = 0; starsSounded = 0;
            if (music != null) music.pause();
            gameLeave();
            sound(Sfx.FANFARE);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
            gameLeave();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void say(String str, float dur) { say = str; sayT = 0; sayDur = dur; }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                gameLeave();
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        void keyUp(int k) { if (state == PLAY) playKeyUp(k); }

        boolean keyDown(int k, int repeat) {
            if (repeat > 0) return true;   // 全是单次操作，按住连发的忽略
            if (state == PLAY) { playKey(k); return true; }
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

        void kick() {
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

        static float approach(float cur, float target, float rate, float dt) {
            return cur + (target - cur) * (1 - (float) Math.exp(-rate * dt));
        }

        void update(float dt) {
            time += dt;
            ui.fx.update(dt);
            float hOld = happyT;
            cardT = Math.min(1, cardT + dt / 0.4f);
            overT += dt;
            happyT += dt; oopsT += dt; sayT += dt;
            if (hOld < 0.7f && happyT >= 0.7f) bear.land(1);
            bear.pose = state == OVER ? Toon.HAPPY : happyT < 1.0f ? Toon.HAPPY : oopsT < 1.6f ? Toon.SAD : bearPose();
            bear.update(dt);
            starPulse = Math.max(0, starPulse - dt * 3);
            lvNudge = approach(lvNudge, 0, 10, dt);
            lvShown = approach(lvShown, selLevel, 12, dt);
            float sOld = shownStars;
            shownStars = approach(shownStars, totalStars, 6, dt);
            if (Math.abs(totalStars - shownStars) < 0.05f) shownStars = totalStars;
            if ((int) sOld != (int) shownStars) starPulse = 1;
            if (state == OVER) {
                while (starsSounded < earned && overT > 0.55f + starsSounded * 0.18f) { starsSounded++; sound(Sfx.STAR); }
            }
            if (state == PLAY) updatePlay(dt);
            else updateIdle(dt);
        }

        // ------------------------------------------------------------ 缓动

        static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        static float easeOutCubic(float t) { float u = 1 - clamp01(t); return 1 - u * u * u; }
        static float easeInCubic(float t) { t = clamp01(t); return t * t * t; }
        static float easeInOutCubic(float t) { t = clamp01(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        static float easeOutBack(float t) { t = clamp01(t); float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        static float lerp(float a, float b, float t) { return a + (b - a) * t; }

        // ------------------------------------------------------------ 绘制

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
            onSized(w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            drawScene(c);
            ui.fx.draw(c);
            if (bearOn) drawBear(c, bearX, bearY);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        void drawBear(Canvas c, float x, float feet) {
            float jump = happyT < 0.7f ? (float) Math.sin(Math.PI * happyT / 0.7f) * 70 : 0;
            bear.draw(c, X(x), Y(feet - jump), bearSize * s);
            if (sayT < sayDur && say.length() > 0 && state == PLAY) {
                float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
                text.setTextSize(36 * s);
                float tw = text.measureText(say) / s + 50;
                float bx = Math.max(20 + tw / 2, x + 30), by = feet - bearSize * 1.27f - jump * 0.3f;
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
        }

        // ---------- HUD

        void drawHud(Canvas c) {
            float cy = 54, left = 40;
            if (state != TITLE) {
                ui.pill(c, left, 22, 240, HUD_ICON, "第 " + (level + 1) + " 关", ACCENT, 0);
                float dx = Math.min(40, 600f / perRound), start = 800 - (perRound - 1) * dx / 2;
                for (int i = 0; i < perRound; i++) {
                    boolean done = i < qIndex || (i == qIndex && qSolved);
                    boolean curr = i == qIndex && state == PLAY && !qSolved;
                    float r = curr ? 13 + 2 * (float) Math.sin(time * 6) : 10;
                    if (done || curr) {
                        paint.setColor(Toon.OUTLINE);
                        c.drawCircle(X(start + i * dx), Y(cy), (r + 3) * s, paint);
                    }
                    paint.setColor(done ? Color.rgb(255, 152, 0) : curr ? Color.rgb(255, 241, 118) : Color.argb(80, 255, 255, 255));
                    c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
                }
            }
            ui.pill(c, W - 40 - 190, 22, 190, "⭐", String.valueOf(Math.round(shownStars)), 0xFFFFB300, starPulse);
            if (baby) ui.pill(c, left, state != TITLE ? 98 : 22, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        // ---------- 卡片

        void drawStar(Canvas c, float cx, float cy, float r, int color) {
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

        void drawLevelPicker(Canvas c, float cy, float scale) {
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

        void drawCard(Canvas c) {
            final int titleCol = TITLE_COL, ink = Ui.INK, soft = 0xFF6D5A63;
            String mus = "▲ 音乐 " + (musicOn ? "开" : "关"), snd = "▼ 音效 " + (soundOn ? "开" : "关");
            text.setTextAlign(Paint.Align.CENTER);
            if (state == TITLE) {
                ui.beginCard(c, cardT * 0.4f, 1000, 680, ACCENT);
                ui.title(c, GAME_NAME, 800, 210, 74, titleCol);
                drawLevelPicker(c, 385, 1);
                ui.center(c, "⭐ " + totalStars + " / " + levelCount * 3, 800, 565, 40, ink);
                ui.button(c, 800, 655, 300, 74, "OK 开始", 0xFF4CAF50, 0.5f + 0.5f * (float) Math.sin(time * 4));
                ui.hints(c, 745, mus, snd);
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
                ui.stars(c, 800, 330, earned, 3, overT - 0.2f);
                drawLevelPicker(c, 580, 0.62f);
                ui.hints(c, 735, mus, snd, "OK ▶ 开始");
                ui.endCard(c);
            }
        }

        static final int[] ALL = new int[Flags.COUNT];
        static { for (int i = 0; i < Flags.COUNT; i++) ALL[i] = i; }

        // ------------------------------------------------------------ 关卡内容

        int[] poolOf() {
            if (baby) return level == 0 ? ALL : level == 1 ? POOL_BABY_STRIPE : POOL_BABY_WORLD;
            switch (level) {
                case 1: return POOL_STRIPE;
                case 2: return POOL_CROSS;
                default: return ALL;
            }
        }

        void gameInit() {
            bearX = 165;
            qReady = false;
        }

        void onSized(int w, int h) { }

        void onStartLevel() { lastTarget = -1; lastKey = -1; lastAns = -1; sameAns = 0; usedMask = 0; }

        void gameLeave() { }

        int bearPose() { return Toon.IDLE; }

        void updateIdle(float dt) { heroT = approach(heroT, 1, 3, dt); }

        float optX(int i) { return nOpt == 3 ? OPT_X3[i] : OPT_X2[i]; }

        float optXf(float f) {
            int i = Math.max(0, Math.min(nOpt - 1, (int) Math.floor(f)));
            int j = Math.min(nOpt - 1, i + 1);
            return lerp(optX(i), optX(j), Math.max(0, Math.min(1, f - i)));
        }

        // ------------------------------------------------------------ 出题

        /** 第一关：永远是“找中国国旗”；别的关：每个国家一轮里只出现一次。 */
        void pickTarget(int[] pool) {
            if (level == 0) { targetId = Flags.CN; return; }
            int g = 0, id;
            do {
                id = pool[random.nextInt(pool.length)];
                g++;
            } while ((id == lastTarget || (usedMask & (1L << id)) != 0) && g < 200);
            targetId = id;
        }

        void newQuestion() {
            nOpt = baby ? 2 : 3;
            int[] pool = poolOf();
            int key, tries = 0;
            do {
                mode = random.nextInt(10) < 6 ? FIND_FLAG : FIND_NAME;
                pickTarget(pool);
                // 把正确答案放在随机位置，连续三次同一位置就换
                ansIdx = random.nextInt(nOpt);
                if (ansIdx == lastAns && sameAns >= 1) ansIdx = (ansIdx + 1 + random.nextInt(nOpt - 1)) % nOpt;
                // 干扰项：同一个池子里的别的国家（第一关用大池子，但去掉长得像中国的越南、土耳其、新加坡）
                for (int i = 0; i < nOpt; i++) {
                    if (i == ansIdx) { opts[i] = targetId; continue; }
                    int id, g = 0;
                    do {
                        id = pool[random.nextInt(pool.length)];
                        g++;
                    } while (g < 300 && (id == targetId || used(id, i) || (level == 0 && (id == Flags.VN || id == Flags.TR || id == Flags.SG))));
                    opts[i] = id;
                }
                key = mode;
                for (int i = 0; i < nOpt; i++) key = key * 31 + opts[i];
            } while (key == lastKey && ++tries < 30);
            lastKey = key; lastTarget = targetId; usedMask |= 1L << targetId;
            sameAns = ansIdx == lastAns ? sameAns + 1 : 0;
            lastAns = ansIdx;
            phase = ASK; qT = 0; phaseT = 0; heroT = 0; mascotT = 9; qReady = true;
            for (int i = 0; i < 3; i++) { liftT[i] = 0; liftDir[i] = 0; wob[i] = 9; }
            sel = nOpt / 2; selShown = sel;
            if (qIndex == 0) say(mode == FIND_FLAG ? "选一面旗升上去！" : "这是哪个国家？", 2.4f);
        }

        boolean used(int id, int upTo) {
            for (int j = 0; j < upTo; j++) if (opts[j] == id) return true;
            return false;
        }

        // ------------------------------------------------------------ 输入

        void playKeyUp(int k) { }

        void playKey(int k) {
            if (phase == RIGHT) return;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < nOpt - 1) { sel++; sound(Sfx.MOVE); } return; }
            if (k == KeyEvent.KEYCODE_DPAD_UP) { hintPulse = 3.5f; sound(Sfx.CLICK); return; }
            if (isOk(k)) answer();
        }

        void answer() {
            if (sel == ansIdx) {
                phase = RIGHT; phaseT = 0; mascotT = 0;
                if (mode == FIND_FLAG) { liftDir[sel] = 1; liftPeak[sel] = 1; sound(Sfx.WHOOSH); }
                cheer(optX(sel), mode == FIND_FLAG ? 520 : 745);
                say(PRAISE[random.nextInt(PRAISE.length)], 1.6f);
                if (mode == FIND_NAME) ui.fx.text(1330, 250, Flags.NAME[targetId], 0xFFE53935, 64);
            } else {
                nudgeWrong();
                wob[sel] = 0;
                if (mode == FIND_FLAG) { liftDir[sel] = 1; liftPeak[sel] = 0.4f; sound(Sfx.WHOOSH); }
                say(wrongRun == 1 ? "再看看" : "看看亮亮的那个", 1.8f);
                if (hint()) hintPulse = 6;
            }
        }

        // ------------------------------------------------------------ 更新

        void updatePlay(float dt) {
            qT += dt; phaseT += dt; mascotT += dt;
            hintPulse = Math.max(0, hintPulse - dt);
            selShown = approach(selShown, sel, 16, dt);
            heroT = clamp01(qT / 1.1f);
            for (int i = 0; i < 3; i++) {
                wob[i] += dt;
                if (liftDir[i] != 0) {
                    liftT[i] += liftDir[i] * dt / 0.8f;
                    if (liftDir[i] > 0 && liftT[i] >= liftPeak[i]) {
                        liftT[i] = liftPeak[i];
                        if (liftPeak[i] < 1) liftDir[i] = -1; else liftDir[i] = 0;
                    } else if (liftDir[i] < 0 && liftT[i] <= 0) { liftT[i] = 0; liftDir[i] = 0; }
                }
            }
            if (phase == RIGHT && phaseT > 2.7f) advance();
        }

        // ------------------------------------------------------------ 绘制

        void drawScene(Canvas c) {
            ui.sky(c, 0xFF81D4FA, 0xFFE3F4FD);
            ui.cloud(c, 1300 + 25 * (float) Math.sin(time * 0.3), 170, 240, 200);
            ui.cloud(c, 1000 + 20 * (float) Math.cos(time * 0.2), 330, 170, 150);
            ui.cloud(c, 330 + 30 * (float) Math.sin(time * 0.25), 330, 200, 170);
            paint.setColor(0xFFAED581);
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(760 - 40 * (float) Math.sin(x / 260 + 0.8)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            paint.setColor(0xFF8BC34A);
            rect.set(X(-200), Y(800), X(1800), Y(1200));
            c.drawOval(rect, paint);
            if (state == TITLE || !qReady) {
                drawHero(c, Flags.CN, 1);
                return;
            }
            if (mode == FIND_FLAG) drawFindFlag(c); else drawFindName(c);
        }

        void drawPole(Canvas c, float x, float top, float base) {
            // 影子
            paint.setColor(alpha(0xFF000000, 40));
            rect.set(X(x - 40), Y(base - 8), X(x + 40), Y(base + 10));
            c.drawOval(rect, paint);
            paint.setColor(Toon.OUTLINE);
            rect.set(X(x - 9), Y(top - 3), X(x + 9), Y(base + 3));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            paint.setColor(0xFFB0BEC5);
            rect.set(X(x - 6), Y(top), X(x + 6), Y(base));
            c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            paint.setColor(0xFFECEFF1);
            rect.set(X(x - 6), Y(top), X(x - 1), Y(base));
            c.drawRoundRect(rect, 3 * s, 3 * s, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(x), Y(top - 8), 16 * s, paint);
            paint.setColor(0xFFFFCA28);
            c.drawCircle(X(x), Y(top - 8), 12.5f * s, paint);
            paint.setColor(alpha(Color.WHITE, 140));
            c.drawCircle(X(x - 4), Y(top - 12), 4 * s, paint);
        }

        static int alpha(int c, int a) { return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

        /** 迎风飘的旗：竖着切成几片，每片上下晃一点点，越靠旗尾晃得越多。 */
        void waveFlag(Canvas c, int id, float x, float y, float w, float h, float amp, int slices) {
            float sw = w / slices;
            for (int k = 0; k < slices; k++) {
                float t = k / (float) (slices - 1);
                float ph = time * 3.2f - k * 0.7f;
                float dy = amp * t * (float) Math.sin(ph);
                c.save();
                rect.set(X(x + k * sw) - (k > 0 ? 1 : 0), Y(y) - amp * 3 * s - 4, X(x + (k + 1) * sw) + (k < slices - 1 ? 1 : 0), Y(y + h) + amp * 3 * s + 4);
                c.clipRect(rect);
                c.translate(X(x), Y(y) + dy * s);
                flags.draw(c, id, w * s, h * s);
                float sh = (float) Math.cos(ph) * t;
                paint.setColor(sh > 0 ? alpha(Color.WHITE, (int) (26 * sh)) : alpha(0xFF000000, (int) (-26 * sh)));
                c.drawRect(k * sw * s, 0, (k + 1) * sw * s, h * s, paint);
                c.restore();
            }
            // 旗面边上一道细描边（只描上下和旗尾，不画在旗杆那边）
        }

        /** 第 1 种题的大旗：旗杆在左，旗从旗杆往右展开，开场时从下往上升。 */
        void drawHero(Canvas c, int id, float t) {
            float px = 640, top = 170, base = 660;
            float fw = Math.min(520, 330 * Flags.ASPECT[id]), fh = fw / Flags.ASPECT[id];
            drawPole(c, px, top, base);
            paint.setColor(0xFF7CB342);
            rect.set(X(px - 120), Y(base - 14), X(px + 120), Y(base + 34));
            c.drawOval(rect, paint);
            float e = easeInOutCubic(t);
            float fy = lerp(base - fh - 30, top + 22, e);
            waveFlag(c, id, px + 6, fy, fw, fh, 6 + 8 * (1 - e), 14);
        }

        void drawFindName(Canvas c) {
            drawHero(c, targetId, heroT);
            // 答对后：小代表跳出来 + 一句小知识
            if (phase == RIGHT) {
                float k = easeOutBack(clamp01(mascotT / 0.5f));
                float hop = Math.abs((float) Math.sin(mascotT * 5)) * 26 * (1 - clamp01(mascotT / 2.2f));
                c.save(); c.scale(k, k, X(1330), Y(380));
                text.setTextSize(190 * s); text.setColor(Color.WHITE);
                c.drawText(Flags.MASCOT[targetId], X(1330), Y(430 - hop), text);
                c.restore();
                float tk = easeOutBack(clamp01((mascotT - 0.25f) / 0.4f));
                c.save(); c.scale(tk, tk, X(1130), Y(560));
                ui.label(c, Flags.NAME[targetId], 1130, 540, 72, 0xFFE53935, Color.WHITE, Paint.Align.CENTER);
                ui.label(c, Flags.TIP[targetId], 1130, 600, 36, Ui.INK, Color.WHITE, Paint.Align.CENTER);
                c.restore();
            }
            // 三个名牌
            for (int i = 0; i < nOpt; i++) {
                float x = optX(i), y = 745;
                float in = easeOutBack(clamp01((qT - 0.5f - i * 0.1f) / 0.35f));
                if (in <= 0) continue;
                boolean focus = sel == i && phase == ASK;
                boolean isAns = i == ansIdx;
                boolean glow = isAns && ((phase == RIGHT) || (phase == ASK && (hint() || hintPulse > 0)));
                float k = in * (focus ? 1.08f : 1);
                float rot = wob[i] < 0.5f ? (float) Math.sin(wob[i] * 36) * 5 * (1 - wob[i] / 0.5f) : 0;
                boolean dim = phase == RIGHT && !isAns;
                c.save();
                c.translate(X(x), Y(y));
                c.rotate(rot);
                c.scale(k * s, k * s);
                if (glow) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(alpha(0xFFFFF176, (int) (130 + 100 * g)));
                    rect.set(-182, -90, 182, 90);
                    c.drawRoundRect(rect, 56, 56, paint);
                }
                paint.setColor(alpha(0xFF000000, 45));
                rect.set(-156, -66, 162, 78);
                c.drawRoundRect(rect, 44, 44, paint);
                paint.setColor(Toon.OUTLINE);
                rect.set(-164, -76, 164, 76);
                c.drawRoundRect(rect, 48, 48, paint);
                int base = isAns && phase == RIGHT ? 0xFFC8E6C9 : Color.WHITE;
                paint.setColor(Toon.dark(base, 0.88f));
                rect.set(-159, -71, 159, 71);
                c.drawRoundRect(rect, 44, 44, paint);
                paint.setColor(base);
                rect.set(-159, -71, 159, 58);
                c.drawRoundRect(rect, 44, 44, paint);
                if (focus) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8);
                    paint.setColor(alpha(0xFFFF9800, (int) (200 + 55 * Math.sin(time * 6))));
                    rect.set(-170, -82, 170, 82);
                    c.drawRoundRect(rect, 52, 52, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                String nm = Flags.NAME[opts[i]];
                text.setTextSize(64); text.setColor(Color.WHITE);
                c.drawText(Flags.MASCOT[opts[i]], -84, 22, text);
                ui.label(c, nm, 48, 22, nm.length() >= 4 ? 48 : 60, Ui.INK, 0, Paint.Align.CENTER);
                if (dim) {
                    paint.setColor(alpha(0xFFE3F4FD, 150));
                    rect.set(-164, -76, 164, 76);
                    c.drawRoundRect(rect, 48, 48, paint);
                }
                c.restore();
            }
            if (phase == ASK) drawSelArrow(c, optXf(selShown), 640);
        }

        void drawSelArrow(Canvas c, float x, float y) {
            float bob = (float) Math.sin(time * 5) * 6;
            paint.setColor(Toon.OUTLINE);
            path.reset();
            path.moveTo(X(x), Y(y + 6 + bob)); path.lineTo(X(x - 28), Y(y - 36 + bob)); path.lineTo(X(x + 28), Y(y - 36 + bob)); path.close();
            c.drawPath(path, paint);
            paint.setColor(0xFFFF9800);
            path.reset();
            path.moveTo(X(x), Y(y + bob)); path.lineTo(X(x - 21), Y(y - 31 + bob)); path.lineTo(X(x + 21), Y(y - 31 + bob)); path.close();
            c.drawPath(path, paint);
        }

        void drawFindFlag(Canvas c) {
            // 名牌：小动物 + 国家名
            float bk = easeOutBack(clamp01(qT / 0.4f));
            float pulse = phase == RIGHT ? 1 + 0.06f * (float) Math.sin(Math.min(1, mascotT / 0.5f) * Math.PI) : 1;
            c.save(); c.scale(bk * pulse, bk * pulse, X(880), Y(210));
            ui.panel(c, 590, 120, 1170, 305, 54, Color.WHITE);
            String nm = Flags.NAME[targetId];
            float hop = phase == RIGHT ? Math.abs((float) Math.sin(mascotT * 6)) * 22 * (1 - clamp01(mascotT / 2f)) : (float) Math.sin(time * 3) * 4;
            text.setTextSize(112 * s); text.setColor(Color.WHITE);
            c.drawText(Flags.MASCOT[targetId], X(710), Y(232 - hop), text);
            ui.label(c, nm, 960, 225, nm.length() >= 4 ? 70 : nm.length() == 3 ? 80 : 92, Ui.INK, 0, Paint.Align.CENTER);
            c.restore();
            if (phase == RIGHT) {
                float tk = easeOutBack(clamp01((mascotT - 0.3f) / 0.4f));
                c.save(); c.scale(tk, tk, X(880), Y(275));
                ui.label(c, Flags.TIP[targetId], 880, 284, 32, 0xFF6D4C41, 0, Paint.Align.CENTER);
                c.restore();
            } else if (level == 0) {
                ui.label(c, "哪面是我们的国旗？", 880, 284, 32, 0xFF6D4C41, 0, Paint.Align.CENTER);
            }
            // 每面旗一根旗杆
            for (int i = 0; i < nOpt; i++) {
                int id = opts[i];
                float asp = Flags.ASPECT[id];
                float fw = Math.min(320, 210 * asp), fh = fw / asp;
                float cx = optX(i);
                float in = easeOutBack(clamp01((qT - 0.25f - i * 0.12f) / 0.4f));
                if (in <= 0) continue;
                float px = cx - fw / 2 - 12;
                boolean focus = sel == i && phase == ASK;
                boolean isAns = i == ansIdx;
                boolean glow = isAns && ((phase == RIGHT) || (phase == ASK && (hint() || hintPulse > 0)));
                float lift = easeInOutCubic(liftT[i]);
                float top = lerp(575, 425, lift) - (focus ? 8 + 4 * (float) Math.sin(time * 5) : 0);
                top = lerp(800, top, in);
                float shake = wob[i] < 0.6f ? (float) Math.sin(wob[i] * 34) * 7 * (1 - wob[i] / 0.6f) : 0;
                drawPole(c, px, 395, 805);
                if (glow) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(alpha(0xFFFFF176, (int) (120 + 100 * g)));
                    rect.set(X(px + 6 - 18 + shake), Y(top - 18), X(px + 6 + fw + 18 + shake), Y(top + fh + 18));
                    c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                } else if (focus) {
                    paint.setColor(alpha(Color.WHITE, 150));
                    rect.set(X(px + 6 - 14 + shake), Y(top - 14), X(px + 6 + fw + 14 + shake), Y(top + fh + 14));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                }
                paint.setColor(Toon.OUTLINE);
                rect.set(X(px + 6 + shake) - 3 * s, Y(top) - 3 * s, X(px + 6 + fw + shake) + 3 * s, Y(top + fh) + 3 * s);
                c.drawRect(rect, paint);
                waveFlag(c, id, px + 6 + shake, top, fw, fh, focus ? 5 : 3, 12);
            }
            if (phase == ASK) drawSelArrow(c, optXf(selShown), 380);
        }

    }
}
