package com.jack.tvnote;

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
 * 认识音符：小熊弹钢琴。八个白键 do re mi fa sol la si 高音do（C4 = 261.63Hz，按真实音高合成）。
 * - 认音：一颗音符“咚”地落在五线谱上，◀ ▶ 选琴键、OK 按下（会真的响）。
 * - 听音找琴键 / 高音低音 / 长音短音：先听两个音，再判断。
 * - 跟着唱：小曲子前几个音（小星星、欢乐颂等公版老调）先听一遍，再按键唱回去。
 * 答错只轻轻晃一下，连错两次亮出正确的键；▲ 再听一次，▼ 给提示。宝宝模式：键更少更大，题更短。
 */
public class NoteActivity extends Activity {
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
        static final String PREF = "note", GAME_NAME = "认识音符", HUD_ICON = "🎵";
        static final int ACCENT = 0xFF7E57C2, TITLE_COL = 0xFF5E35B1;
        static final int PER_ROUND = 6, PER_ROUND_BABY = 5;
        static final String[] LV_ICON = {"do re mi", "fa sol", "1 2 3 4 5", "👂 ♪", "▲ ▼", "▬ ▬▬▬", "♪ ♪ ♪"};
        static final String[] LV_NAME = {"do re mi", "fa sol la si", "七个音", "听音找琴键", "高音低音", "长音短音", "跟着唱"};
        static final String[] BABY_ICON = {"do re mi", "1 2 3 4 5", "▲ ▼", "♪ ♪ ♪"};
        static final String[] BABY_NAME = {"do re mi", "五个音", "高音低音", "跟着唱"};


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

        static final int NAME = 0, EAR = 1, HILO = 2, LONG = 3, SING = 4;
        static final int LISTEN = 0, ASK = 1, DONE = 2;
        static final String[] SYL = {"do", "re", "mi", "fa", "sol", "la", "si", "do"};
        static final String[] CAPTION = {"", "", "", "", "", "", "", "", "小星星", "欢乐颂", "小羊", "两只老虎", "小星星"};
        /** 白键 do re mi fa sol la si 高音do 的颜色（彩虹）。 */
        static final int[] KEYC = {0xFFEF5350, 0xFFFFA726, 0xFFFFCA28, 0xFF66BB6A, 0xFF26C6DA, 0xFF42A5F5, 0xFFAB47BC, 0xFFEC407A};
        /** 五线谱上的位置：0 = 最下面一条线，每加 1 往上走半格（线、间、线、间……）。do 在下加一线上。 */
        static final int[] STAFF_P = {-2, -1, 0, 1, 2, 3, 4, 5};
        static final float STAFF_BOTTOM = 470, HALF = 26, PIANO_TOP = 640, PIANO_BOT = 818, NOTE_X = 900;
        /** 简单的小曲子（用的都是公版的老调子，或者最简单的音阶）。数字是琴键编号，0 = do。 */
        static final int[][] SONGS = {
                {0, 1, 2}, {2, 1, 0}, {0, 2, 4}, {4, 2, 0},                       // 0..3：三个音
                {0, 0, 4, 4}, {2, 2, 3, 4}, {2, 1, 0, 1}, {0, 1, 2, 0},           // 4..7：四个音（小星星、欢乐颂、小羊、两只老虎的开头）
                {0, 0, 4, 4, 5, 5, 4}, {2, 2, 3, 4, 4, 3, 2, 1}, {2, 1, 0, 1, 2, 2, 2},
                {2, 3, 4, 2, 3, 4}, {3, 3, 2, 2, 1, 1, 0}};                        // 8..12：长一点的
        static final int MAXEV = 10;

        int qType, target, nk, phase, sel, hiloA, hiloB, longPi, melN, songPos, lastTarget = -1, lastKey = -1, lastSong = -1, usedMask;
        boolean showLabels, showTarget, secondHigher, firstLong;
        float selShown, qT, phaseT, hintT, wobbleT = 9, evT, evEnd, rightT;
        int wobbleIdx = -1, wrongKey = -1, songId;
        final float[] pressT = new float[8];
        final int[] melody = new int[10];
        final float[] shown = new float[10], doneT = new float[10];
        final float[] evTime = new float[MAXEV];
        final int[] evSfx = new int[MAXEV], evShow = new int[MAXEV];
        int evN, evI;
        boolean evActive;
        final Path clef = new Path();
        final Paint clefPaint = new Paint(Paint.ANTI_ALIAS_FLAG);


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

        static final float[] HILO_X = {760, 1040};
        final int[] hiloKs = new int[2];
        static final String[] PRAISE = {"真棒！", "听对啦！", "好耳朵！", "太厉害了！", "就是它！"};

        // ------------------------------------------------------------ 关卡内容

        int typeOf(int lv) {
            if (baby) { int[] t = {NAME, NAME, HILO, SING}; return t[Math.min(lv, 3)]; }
            int[] t = {NAME, NAME, NAME, EAR, HILO, LONG, SING};
            return t[Math.min(lv, 6)];
        }

        int nkOf(int lv) {
            if (baby) { int[] t = {3, 5, 5, 5}; return t[Math.min(lv, 3)]; }
            int[] t = {3, 7, 8, 8, 8, 8, 8};
            return t[Math.min(lv, 6)];
        }

        boolean labelsOf(int lv) { return baby || lv != 2; }

        boolean listenOk() { return soundOn && sfx != null; }

        void gameInit() {
            qType = -1;
            bearX = 165;
            clefPaint.setStyle(Paint.Style.STROKE);
            clefPaint.setStrokeCap(Paint.Cap.ROUND);
            clefPaint.setStrokeJoin(Paint.Join.ROUND);
            clefPaint.setStrokeWidth(0.2f);
            clefPaint.setColor(Toon.OUTLINE);
            // 高音谱号：单位是线距，原点在 sol 那条线上（第二线）
            clef.moveTo(-0.62f, 1.55f);
            clef.cubicTo(-0.62f, 2.45f, 0.60f, 2.55f, 0.58f, 1.55f);
            clef.cubicTo(0.55f, 0.6f, 0.30f, -1.6f, 0.22f, -2.9f);
            clef.cubicTo(0.15f, -3.8f, 0.75f, -4.15f, 0.82f, -3.35f);
            clef.cubicTo(0.85f, -2.7f, -0.1f, -2.2f, -0.55f, -1.2f);
            clef.cubicTo(-1.05f, -0.1f, -0.55f, 1.0f, 0.35f, 0.95f);
            clef.cubicTo(1.15f, 0.9f, 1.15f, -0.45f, 0.35f, -0.65f);
            clef.cubicTo(-0.3f, -0.8f, -0.55f, -0.1f, -0.1f, 0.15f);
            clef.cubicTo(0.1f, 0.25f, 0.45f, 0.1f, 0.4f, -0.1f);
            for (int i = 0; i < 10; i++) { shown[i] = -1; doneT[i] = -1; }
            nk = 8; showLabels = true;
        }

        void onSized(int w, int h) { }

        void onStartLevel() {
            lastTarget = -1; lastKey = -1; lastSong = -1; usedMask = 0;
            if (music != null) music.volume(1f);
        }

        void gameLeave() {
            evActive = false;
            if (music != null) music.volume(1f);
        }

        int bearPose() { return evActive ? Toon.WAVE : Toon.IDLE; }

        void updateIdle(float dt) {
            for (int i = 0; i < 8; i++) pressT[i] = Math.max(0, pressT[i] - dt * 2.5f);
        }

        // ------------------------------------------------------------ 出题

        int pickKey() {
            int k, g = 0;
            do {
                if (baby) k = level == 0 ? rnd(0, 2) : rnd(0, 4);
                else if (level == 0) k = rnd(0, 2);
                else if (level == 1) k = random.nextInt(10) < 7 ? rnd(3, 6) : rnd(0, 2);
                else k = rnd(0, 7);
            } while (k == lastTarget && ++g < 30);
            lastTarget = k;
            return k;
        }

        void newQuestion() {
            qType = typeOf(level); nk = nkOf(level); showLabels = labelsOf(level);
            phase = ASK; qT = 0; phaseT = 0; hintT = 0; wobbleT = 9; wobbleIdx = -1; wrongKey = -1; songPos = 0;
            evActive = false; evN = 0;
            for (int i = 0; i < 10; i++) { shown[i] = -1; doneT[i] = -1; }
            if (music != null) music.volume(1f);
            sel = nk / 2; selFix();
            switch (qType) {
                case NAME:
                    target = pickKey(); showTarget = true;
                    say(qIndex == 0 ? "一起来认音符！" : "它叫什么？", 2.0f);
                    break;
                case EAR:
                    target = pickKey(); showTarget = !listenOk();
                    if (!showTarget) { melody[0] = target; sched(melody, 1, 0.9f, 0.8f, true); }
                    say("听一听！", 2f);
                    break;
                case HILO: {
                    int a, b, g = 0, minDiff = baby || qIndex < 2 ? 3 : 1;
                    do { a = rnd(0, 7); b = rnd(0, 7); }
                    while ((a == b || Math.abs(a - b) < minDiff || a * 10 + b == lastKey) && ++g < 80);
                    if (a == b) b = (a + 3) % 8;
                    lastKey = a * 10 + b;
                    hiloA = a; hiloB = b; secondHigher = b > a;
                    melody[0] = a; melody[1] = b;
                    sched(melody, 2, 1.0f, 0.8f, true);
                    sel = 1; selFix();
                    say("后面的音呢？", 2.2f);
                    break;
                }
                case LONG: {
                    int g = 0;
                    do { firstLong = random.nextBoolean(); longPi = rnd(0, 2); } while ((firstLong ? 1 : 0) * 3 + longPi == lastKey && ++g < 30);
                    lastKey = (firstLong ? 1 : 0) * 3 + longPi;
                    schedLong();
                    sel = 0; selFix();
                    say("哪个更长？", 2.2f);
                    break;
                }
                default: {   // SING
                    int lo = baby ? (qIndex < 2 ? 3 : 4) : (qIndex < 2 ? 3 : qIndex < 4 ? 4 : 5);
                    int hi = baby ? lo : (qIndex < 2 ? 3 : qIndex < 4 ? 4 : 9);
                    int id, g = 0;
                    do { id = random.nextInt(SONGS.length); g++; }
                    while ((SONGS[id].length < lo || SONGS[id].length > hi || id == lastSong || (usedMask & (1 << id)) != 0) && g < 200);
                    if (g >= 200) { id = 0; }
                    lastSong = id; usedMask |= 1 << id; songId = id;
                    melN = SONGS[id].length;
                    for (int i = 0; i < melN; i++) melody[i] = SONGS[id][i];
                    sched(melody, melN, 0.62f, 0.8f, true);
                    say("听，再唱给我听", 2.4f);
                    break;
                }
            }
        }

        void selFix() { selShown = sel; }

        /** 排一串琴声：第 j 个在 delay + j * gap 秒响起，同时在谱上冒出来。 */
        void sched(int[] ks, int n, float gap, float delay, boolean listen) {
            evN = n;
            for (int j = 0; j < n; j++) { evTime[j] = delay + j * gap; evSfx[j] = Sfx.NOTE + ks[j]; evShow[j] = j; }
            evEnd = delay + (n - 1) * gap + 0.8f;
            evT = 0; evI = 0; evActive = true;
            if (listen) phase = LISTEN;
            if (music != null) music.volume(0.3f);
        }

        float dur0, dur1;

        void schedLong() {
            dur0 = firstLong ? Sfx.LONG_SEC : Sfx.SHORT_SEC;
            dur1 = firstLong ? Sfx.SHORT_SEC : Sfx.LONG_SEC;
            evN = 2;
            evTime[0] = 0.8f; evTime[1] = 0.8f + dur0 + 0.8f;
            evSfx[0] = Sfx.longShort(longPi, firstLong); evSfx[1] = Sfx.longShort(longPi, !firstLong);
            evShow[0] = -1; evShow[1] = -1;
            evEnd = evTime[1] + dur1 + 0.5f;
            evT = 0; evI = 0; evActive = true; phase = LISTEN;
            if (music != null) music.volume(0.3f);
        }

        // ------------------------------------------------------------ 输入

        void playNote(int key) { if (soundOn && sfx != null) sfx.note(key); }

        void playKeyUp(int k) { }

        void playKey(int k) {
            if (phase == DONE && !isOk(k)) { return; }
            boolean pianoQ = qType == NAME || qType == EAR || qType == SING;
            int max = pianoQ ? nk - 1 : 1;
            if (k == KeyEvent.KEYCODE_DPAD_UP) { replay(); return; }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) { if (phase != DONE) { hintT = 3.2f; sound(Sfx.CLICK); } return; }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < max) { sel++; sound(Sfx.MOVE); } return; }
            if (isOk(k) && phase == ASK) answer();
        }

        void replay() {
            if (phase == DONE || evActive) return;
            switch (qType) {
                case NAME: playNote(target); break;
                case EAR: if (listenOk()) { melody[0] = target; sched(melody, 1, 0.9f, 0.3f, true); } break;
                case HILO: melody[0] = hiloA; melody[1] = hiloB; for (int i = 0; i < 2; i++) shown[i] = -1; sched(melody, 2, 1.0f, 0.3f, true); break;
                case LONG: schedLong(); break;
                default:
                    songPos = 0;
                    for (int i = 0; i < 10; i++) { shown[i] = -1; doneT[i] = -1; }
                    sched(melody, melN, 0.62f, 0.4f, true);
                    break;
            }
        }

        void answer() {
            switch (qType) {
                case NAME:
                case EAR: {
                    int key = sel;
                    pressT[key] = 1; playNote(key);
                    if (key == target) right(); else wrongKey(key);
                    break;
                }
                case SING: {
                    int key = sel;
                    pressT[key] = 1; playNote(key);
                    if (key == melody[songPos]) {
                        doneT[songPos] = 0; shown[songPos] = Math.max(shown[songPos], 0);
                        ui.fx.burst(noteXs(songPos), noteY(key), KEYC[key], 8);
                        wrongRun = 0;
                        songPos++;
                        if (songPos >= melN) {
                            phase = DONE; phaseT = 0;
                            cheer(900, 380);
                            ui.fx.text(900, 300, PRAISE[random.nextInt(PRAISE.length)], 0xFFFF7043, 64);
                            sched(melody, melN, 0.34f, 0.9f, false);
                        }
                    } else wrongKey(key);
                    break;
                }
                case HILO: {
                    boolean ok = (sel == 1) == secondHigher;
                    if (ok) right(); else { wobbleIdx = sel; wobbleT = 0; nudgeWrong(); say("再听一次", 1.6f); if (hint()) hintT = 4; replay(); }
                    break;
                }
                default: {
                    boolean ok = (sel == 0) == firstLong;
                    if (ok) right(); else { wobbleIdx = sel; wobbleT = 0; nudgeWrong(); say("再听一次", 1.6f); if (hint()) hintT = 4; replay(); }
                    break;
                }
            }
        }

        void wrongKey(int key) {
            wrongKey = key; wobbleIdx = key; wobbleT = 0;
            nudgeWrong();
            say(wrongRun == 1 ? "再试一试" : "看看亮着的键", 1.6f);
            if (hint()) hintT = 4;
        }

        void right() {
            phase = DONE; phaseT = 0;
            float x = 900, y = 400;
            if (qType == NAME || qType == EAR) {
                x = NOTE_X; y = noteY(target);
                if (qType == EAR) shown[0] = 0;
            } else {
                ui.fx.text(900, 300, PRAISE[random.nextInt(PRAISE.length)], 0xFFFF7043, 64);
            }
            cheer(x, y);
            say(PRAISE[random.nextInt(PRAISE.length)], 1.5f);
        }

        // ------------------------------------------------------------ 更新

        void updatePlay(float dt) {
            qT += dt; phaseT += dt; wobbleT += dt;
            hintT = Math.max(0, hintT - dt);
            selShown = approach(selShown, sel, 16, dt);
            for (int i = 0; i < 8; i++) pressT[i] = Math.max(0, pressT[i] - dt * 2.5f);
            for (int i = 0; i < 10; i++) {
                if (shown[i] >= 0) shown[i] = Math.min(9, shown[i] + dt);
                if (doneT[i] >= 0) doneT[i] = Math.min(9, doneT[i] + dt);
            }
            if (evActive) {
                evT += dt;
                while (evI < evN && evT >= evTime[evI]) {
                    if (soundOn && sfx != null) sfx.play(evSfx[evI]);
                    if (evShow[evI] >= 0) shown[evShow[evI]] = 0;
                    evI++;
                }
                if (evI >= evN && evT >= evEnd) {
                    evActive = false;
                    if (phase == LISTEN) phase = ASK;
                    if (music != null) music.volume(1f);
                }
            }
            if (phase == DONE && phaseT > (qType == SING ? 2.1f + melN * 0.34f : 1.8f)) advance();
        }

        // ------------------------------------------------------------ 绘制

        static int alpha(int c, int a) { return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

        static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        static float noteY(int key) { return STAFF_BOTTOM - STAFF_P[key] * HALF; }

        float noteXs(int i) {
            float sp = melN > 1 ? Math.min(150, 700f / (melN - 1)) : 0;
            return 900 - sp * (melN - 1) / 2 + i * sp;
        }

        void drawScene(Canvas c) {
            ui.sky(c, 0xFFEDE7F6, 0xFFD1C4E9);
            ui.cloud(c, 1380 + 20 * (float) Math.sin(time * 0.3), 150, 220, 150);
            ui.cloud(c, 260 + 20 * (float) Math.cos(time * 0.25), 330, 180, 120);
            for (int i = 0; i < 7; i++) {
                float x = 120 + i * 230 + 30 * (float) Math.sin(time * 0.6 + i);
                float y = 230 + (i * 97) % 300 + 18 * (float) Math.cos(time * 0.8 + i * 2);
                text.setTextSize(54 * s);
                text.setColor(alpha(Color.WHITE, 110));
                c.drawText(i % 2 == 0 ? "♪" : "♫", X(x), Y(y), text);
            }
            paint.setColor(0xFFB39DDB);
            c.drawRect(0, Y(840), getWidth(), getHeight(), paint);
            if (state == TITLE || qType < 0) {
                drawStaffPanel(c);
                drawPiano(c, false);
                return;
            }
            switch (qType) {
                case HILO: drawHilo(c); break;
                case LONG: drawLong(c); break;
                case SING: drawSing(c); break;
                default: drawNameEar(c); break;
            }
        }

        void drawStaffPanel(Canvas c) {
            ui.panel(c, 340, 170, 1500, 590, 40, Color.WHITE);
            ui.stroke.setStrokeWidth(4 * s);
            ui.stroke.setColor(0xFF5D4E55);
            for (int i = 0; i < 5; i++) {
                float y = Y(STAFF_BOTTOM - i * 2 * HALF);
                c.drawLine(X(380), y, X(1460), y, ui.stroke);
            }
            ui.stroke.setColor(0xFF5D4E55);
            c.drawLine(X(380), Y(STAFF_BOTTOM), X(380), Y(STAFF_BOTTOM - 8 * HALF), ui.stroke);
            c.save();
            c.translate(X(445), Y(STAFF_BOTTOM - 2 * HALF));
            c.scale(2 * HALF * s, 2 * HALF * s);
            c.drawPath(clef, clefPaint);
            c.restore();
        }

        /** 一个音符：彩色的符头（带描边）、符干。y 是符头中心。 */
        void drawNoteAt(Canvas c, float x, float y, int key, float sc, int al, boolean stem) {
            if (sc <= 0.01f) return;
            int p = STAFF_P[key];
            if (p <= -2) {   // do：下加一线
                ui.stroke.setStrokeWidth(5 * s * sc);
                ui.stroke.setColor(alpha(0xFF5D4E55, al));
                c.drawLine(X(x - 50 * sc), Y(y), X(x + 50 * sc), Y(y), ui.stroke);
            }
            c.save();
            c.translate(X(x), Y(y));
            c.scale(sc * s, sc * s);
            boolean up = p < 4;
            if (stem) {
                paint.setColor(alpha(Toon.OUTLINE, al));
                if (up) rect.set(24, -122, 32, 0); else rect.set(-32, 0, -24, 122);
                c.drawRect(rect, paint);
            }
            c.save();
            c.rotate(-20);
            paint.setColor(alpha(Toon.OUTLINE, al));
            rect.set(-36, -28, 36, 28);
            c.drawOval(rect, paint);
            paint.setColor(alpha(Toon.dark(KEYC[key], 0.82f), al));
            rect.set(-31, -23, 31, 23);
            c.drawOval(rect, paint);
            paint.setColor(alpha(KEYC[key], al));
            rect.set(-31, -23, 31, 17);
            c.drawOval(rect, paint);
            paint.setColor(alpha(Color.WHITE, al * 120 / 255));
            rect.set(-20, -17, 2, -8);
            c.drawOval(rect, paint);
            c.restore();
            c.restore();
        }

        void drawPrompt(Canvas c, String str) {
            ui.label(c, str, 900, 236, 46, 0xFF5E35B1, Color.WHITE, Paint.Align.CENTER);
        }

        void drawNameEar(Canvas c) {
            drawStaffPanel(c);
            boolean listening = phase == LISTEN;
            drawPrompt(c, qType == EAR ? (phase == DONE ? "是 " + SYL[target] + "！" : listening ? "听…" : "听到的是哪个键？") : "这是哪个音？");
            float dx = wobbleT < 0.5f && wrongKey >= 0 ? (float) Math.sin(wobbleT * 40) * 12 * (1 - wobbleT / 0.5f) : 0;
            if (showTarget) {
                float y = noteY(target), dy;
                float t = qT / 0.7f;
                if (t < 1) dy = -(1 - easeInCubic(t)) * 430;
                else { float b = clamp01((qT - 0.7f) / 0.45f); dy = -(float) Math.sin(Math.PI * b) * 24 * (1 - b); }
                float sq = 1;
                if (t >= 1 && qT < 0.9f) sq = 1 + 0.15f * (float) Math.sin(Math.PI * (qT - 0.7f) / 0.2f);
                float pop = qType == EAR ? easeOutBack(shown[0] < 0 ? 0 : shown[0] / 0.4f) : 1;
                drawNoteAt(c, NOTE_X + dx, y + dy, target, pop * (phase == DONE ? 1 + 0.1f * (float) Math.sin(Math.min(1, phaseT / 0.4f) * Math.PI) : sq), 255, true);
                if (phase == DONE) {
                    float lk = easeOutBack(clamp01(phaseT / 0.35f));
                    c.save(); c.scale(lk, lk, X(NOTE_X + 105), Y(noteY(target)));
                    ui.label(c, SYL[target], NOTE_X + 105, noteY(target) + 20, 58, KEYC[target], Color.WHITE, Paint.Align.CENTER);
                    c.restore();
                }
            } else {   // 听音找琴键：喇叭
                float pulse = evActive ? 1 + 0.08f * (float) Math.sin(time * 14) : 1;
                if (phase != DONE || shown[0] < 0) {
                    c.save(); c.scale(pulse, pulse, X(NOTE_X), Y(400));
                    text.setTextSize(150 * s); text.setColor(Color.WHITE);
                    c.drawText("🔊", X(NOTE_X), Y(440), text);
                    c.restore();
                    if (evActive) {
                        ui.stroke.setStrokeWidth(8 * s);
                        for (int i = 0; i < 3; i++) {
                            float ph = (time * 1.5f + i / 3f) % 1;
                            ui.stroke.setColor(alpha(0xFF7E57C2, (int) (200 * (1 - ph))));
                            rect.set(X(NOTE_X + 70 + ph * 150 - 40), Y(400 - 40 - ph * 80), X(NOTE_X + 70 + ph * 150 + 40), Y(400 + 40 + ph * 80));
                            c.drawArc(rect, -50, 100, false, ui.stroke);
                        }
                    } else if (phase == ASK) {
                        ui.center(c, "▲ 再听一次", NOTE_X, 540, 34, 0xFF7E57C2);
                    }
                }
                if (phase == DONE) {
                    float pop = easeOutBack(clamp01(shown[0] / 0.4f));
                    drawNoteAt(c, NOTE_X, noteY(target), target, pop, 255, true);
                    float lk = easeOutBack(clamp01(phaseT / 0.35f));
                    c.save(); c.scale(lk, lk, X(NOTE_X + 105), Y(noteY(target)));
                    ui.label(c, SYL[target], NOTE_X + 105, noteY(target) + 20, 58, KEYC[target], Color.WHITE, Paint.Align.CENTER);
                    c.restore();
                }
            }
            drawPiano(c, true);
        }

        void drawSing(Canvas c) {
            drawStaffPanel(c);
            drawPrompt(c, phase == LISTEN ? "听…" : phase == DONE ? CAPTION[songId].length() > 0 ? "♪ " + CAPTION[songId] + " ♪" : "唱得真好！" : "轮到你啦！");
            for (int i = 0; i < melN; i++) {
                float x = noteXs(i), y = noteY(melody[i]);
                boolean done = doneT[i] >= 0;
                if (shown[i] >= 0) {
                    float pop = easeOutBack(shown[i] / 0.35f);
                    float bob = done ? -14 * (float) Math.sin(Math.PI * clamp01(doneT[i] / 0.4f)) : 0;
                    int al = done || phase != ASK ? 255 : 150;
                    if (done) {
                        paint.setColor(alpha(0xFFFFF176, 130));
                        c.drawCircle(X(x), Y(y), 54 * s, paint);
                    }
                    drawNoteAt(c, x, y + bob, melody[i], pop, al, true);
                } else if (phase == ASK) {   // 还没唱到的地方：小圆圈
                    paint.setColor(alpha(0xFF9575CD, 70));
                    c.drawCircle(X(x), Y(y), 20 * s, paint);
                }
                if (done || (shown[i] >= 0 && phase != ASK)) {
                    ui.label(c, SYL[melody[i]], x, 580, 38, KEYC[melody[i]], Color.WHITE, Paint.Align.CENTER);
                }
            }
            if (phase == ASK && songPos < melN) {   // 现在轮到唱哪个：小箭头
                float bob = (float) Math.sin(time * 6) * 6, x = noteXs(songPos);
                paint.setColor(0xFFFF9800);
                path.reset();
                path.moveTo(X(x), Y(190 + bob + 28)); path.lineTo(X(x - 18), Y(190 + bob)); path.lineTo(X(x + 18), Y(190 + bob)); path.close();
                c.drawPath(path, paint);
            }
            drawPiano(c, true);
        }

        void drawHilo(Canvas c) {
            drawStaffPanel(c);
            drawPrompt(c, phase == LISTEN ? "听…" : phase == DONE ? (secondHigher ? "后面的音更高！" : "后面的音更低！") : "后面的音，更高还是更低？");
            int[] ks = hiloKs; hiloKs[0] = hiloA; hiloKs[1] = hiloB;
            float[] xs = HILO_X;
            for (int i = 0; i < 2; i++) {
                if (shown[i] < 0) continue;
                float pop = easeOutBack(shown[i] / 0.35f);
                drawNoteAt(c, xs[i], noteY(ks[i]), ks[i], pop, 255, true);
                float lk = pop;
                c.save(); c.scale(lk, lk, X(xs[i]), Y(566));
                paint.setColor(0xFFFFB74D);
                c.drawCircle(X(xs[i]), Y(566), 20 * s, paint);
                ui.label(c, String.valueOf(i + 1), xs[i], 577, 28, Color.WHITE, Toon.dark(0xFFFFB74D, 0.6f), Paint.Align.CENTER);
                c.restore();
            }
            if (phase == DONE && shown[1] >= 0) {   // 箭头：从第一个指到第二个
                float t = easeOutCubic(clamp01(phaseT / 0.5f));
                float x0 = 810, x1 = 810 + 170 * t, y0 = noteY(hiloA), y1 = lerp(noteY(hiloA), noteY(hiloB), t);
                ui.stroke.setStrokeWidth(8 * s);
                ui.stroke.setColor(0xFF66BB6A);
                c.drawLine(X(x0), Y(y0), X(x1), Y(y1), ui.stroke);
            }
            drawOption(c, 0, 640, 700, "更低", false);
            drawOption(c, 1, 1160, 700, "更高", true);
        }

        void drawOption(Canvas c, int idx, float cx, float cy, String label, boolean up) {
            boolean answerHere = (idx == 1) == secondHigher;
            boolean focus = sel == idx && phase != DONE;
            boolean glow = (phase == DONE && answerHere) || (phase == ASK && answerHere && (hint() || hintT > 0));
            float k = 1 + 0.08f * (focus ? 1 : 0), rot = 0;
            if (wobbleIdx == idx && wobbleT < 0.5f) rot = (float) Math.sin(wobbleT * 36) * 5 * (1 - wobbleT / 0.5f);
            if (phase == DONE && !answerHere) k *= 0.92f;
            c.save();
            c.translate(X(cx), Y(cy));
            c.rotate(rot);
            c.scale(k * s, k * s);
            if (glow) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setColor(alpha(0xFFFFF176, (int) (130 + 90 * g)));
                rect.set(-250, -108, 250, 108);
                c.drawRoundRect(rect, 60, 60, paint);
            }
            paint.setColor(alpha(0xFF000000, 50));
            rect.set(-222, -80, 226, 94);
            c.drawRoundRect(rect, 44, 44, paint);
            paint.setColor(Toon.OUTLINE);
            rect.set(-231, -92, 231, 92);
            c.drawRoundRect(rect, 48, 48, paint);
            int base = up ? 0xFFEF5350 : 0xFF42A5F5;
            paint.setColor(Toon.dark(base, 0.82f));
            rect.set(-226, -87, 226, 87);
            c.drawRoundRect(rect, 44, 44, paint);
            paint.setColor(focus ? base : Toon.light(base, 0.25f));
            rect.set(-226, -87, 226, 74);
            c.drawRoundRect(rect, 44, 44, paint);
            if (focus) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8);
                paint.setColor(alpha(Color.WHITE, (int) (200 + 55 * Math.sin(time * 6))));
                rect.set(-236, -97, 236, 97);
                c.drawRoundRect(rect, 52, 52, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            // 箭头：向上或向下
            paint.setColor(Color.WHITE);
            path.reset();
            if (up) { path.moveTo(-118, 28); path.lineTo(-76, -32); path.lineTo(-34, 28); path.close(); }
            else { path.moveTo(-118, -28); path.lineTo(-76, 32); path.lineTo(-34, -28); path.close(); }
            c.drawPath(path, paint);
            ui.label(c, label, 55, 22, 64, Color.WHITE, Toon.dark(base, 0.6f), Paint.Align.CENTER);
            c.restore();
        }

        void drawLong(Canvas c) {
            drawPrompt(c, phase == LISTEN ? "听…" : phase == DONE ? "这个更长！" : "哪个音更长？");
            for (int i = 0; i < 2; i++) {
                float cx = i == 0 ? 600 : 1080, cy = 470;
                float dur = i == 0 ? dur0 : dur1;
                boolean isLong = (i == 0) == firstLong;
                boolean focus = sel == i && phase != DONE;
                boolean glow = (phase == DONE && isLong) || (phase == ASK && isLong && (hint() || hintT > 0));
                float k = 1 + 0.06f * (focus ? 1 : 0), rot = 0;
                if (wobbleIdx == i && wobbleT < 0.5f) rot = (float) Math.sin(wobbleT * 36) * 4 * (1 - wobbleT / 0.5f);
                if (phase == DONE && !isLong) k *= 0.94f;
                float fill = evN >= 2 ? clamp01((evT - evTime[i]) / dur) : 0;
                boolean playingNow = evActive && evT >= evTime[i] && evT < evTime[i] + dur;
                c.save();
                c.translate(X(cx), Y(cy));
                c.rotate(rot);
                c.scale(k * s, k * s);
                if (glow) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(alpha(0xFFFFF176, (int) (130 + 90 * g)));
                    rect.set(-240, -196, 240, 196);
                    c.drawRoundRect(rect, 60, 60, paint);
                }
                paint.setColor(alpha(0xFF000000, 50));
                rect.set(-212, -160, 216, 180);
                c.drawRoundRect(rect, 44, 44, paint);
                paint.setColor(Toon.OUTLINE);
                rect.set(-221, -172, 221, 172);
                c.drawRoundRect(rect, 48, 48, paint);
                paint.setColor(Color.rgb(209, 196, 233));
                rect.set(-216, -167, 216, 167);
                c.drawRoundRect(rect, 44, 44, paint);
                paint.setColor(focus ? Color.WHITE : Color.rgb(243, 238, 250));
                rect.set(-216, -167, 216, 154);
                c.drawRoundRect(rect, 44, 44, paint);
                if (focus) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8);
                    paint.setColor(alpha(0xFFFF9800, (int) (200 + 55 * Math.sin(time * 6))));
                    rect.set(-226, -177, 226, 177);
                    c.drawRoundRect(rect, 52, 52, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                // 号码圆圈
                float bump = playingNow ? 1 + 0.12f * (float) Math.sin(time * 16) : 1;
                c.save(); c.scale(bump, bump, 0, -70);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(0, -70, 58, paint);
                paint.setColor(i == 0 ? 0xFFFF9800 : 0xFF26A69A);
                c.drawCircle(0, -70, 53, paint);
                ui.label(c, String.valueOf(i + 1), 0, -50, 70, Color.WHITE, Toon.dark(i == 0 ? 0xFFFF9800 : 0xFF26A69A, 0.6f), Paint.Align.CENTER);
                c.restore();
                // 声音条：播多久就长多长
                float full = Sfx.LONG_SEC * 330 / Sfx.LONG_SEC;
                paint.setColor(Color.rgb(224, 214, 240));
                rect.set(-165, 50, 165, 92);
                c.drawRoundRect(rect, 21, 21, paint);
                float bw = Math.max(0, dur / Sfx.LONG_SEC * full * fill);
                if (bw > 1) {
                    paint.setColor(Toon.OUTLINE);
                    rect.set(-168, 47, -165 + Math.max(bw, 42) + 3, 95);
                    c.drawRoundRect(rect, 24, 24, paint);
                    paint.setColor(i == 0 ? 0xFFFFB74D : 0xFF4DB6AC);
                    rect.set(-165, 50, -165 + Math.max(bw, 42), 92);
                    c.drawRoundRect(rect, 21, 21, paint);
                }
                if (phase == DONE) {
                    ui.label(c, isLong ? "长" : "短", 0, 148, 56, isLong ? 0xFFE65100 : 0xFF00796B, Color.WHITE, Paint.Align.CENTER);
                }
                c.restore();
            }
            ui.center(c, "◀ ▶ 选，OK 确定　▲ 再听一次", 800, 790, 30, 0xFF5E35B1);
        }

        void drawPiano(Canvas c, boolean active) {
            float kw = Math.min(240, 1080f / nk), x0 = 900 - kw * nk / 2;
            ui.panel(c, x0 - 28, PIANO_TOP - 36, x0 + kw * nk + 28, PIANO_BOT + 26, 30, 0xFF8D6E63);
            boolean pianoQ = active && (qType == NAME || qType == EAR || qType == SING);
            int hintKey = qType == SING && songPos < melN ? melody[songPos] : target;
            boolean showHint = pianoQ && phase == ASK && (hint() || hintT > 0);
            for (int i = 0; i < nk; i++) {
                float cx = x0 + kw * (i + 0.5f);
                float near = pianoQ && state == PLAY && phase != DONE ? Math.max(0, 1 - Math.abs(i - selShown)) : 0;
                float press = easeOutCubic(pressT[i]);
                float top = PIANO_TOP + press * 12 - near * 6;
                float dx = wobbleIdx == i && wobbleT < 0.5f && qType != HILO && qType != LONG ? (float) Math.sin(wobbleT * 40) * 8 * (1 - wobbleT / 0.5f) : 0;
                int col = mix(Color.WHITE, KEYC[i], 0.35f + 0.35f * near + 0.3f * press);
                float l = cx - kw / 2 + 3 + dx, r = cx + kw / 2 - 3 + dx;
                if (showHint && i == hintKey) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 8);
                    paint.setColor(alpha(0xFFFFF176, (int) (140 + 100 * g)));
                    rect.set(X(l - 14), Y(top - 14), X(r + 14), Y(PIANO_BOT + 14));
                    c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                }
                paint.setColor(Toon.OUTLINE);
                rect.set(X(l - 3.5f), Y(top - 3.5f), X(r + 3.5f), Y(PIANO_BOT + 3.5f));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                paint.setColor(Toon.dark(col, 0.82f));
                rect.set(X(l), Y(top), X(r), Y(PIANO_BOT));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                paint.setColor(col);
                rect.set(X(l), Y(top), X(r), Y(PIANO_BOT - 14));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                boolean lab = showLabels || state == TITLE || (pianoQ && (near > 0.5f || (showHint && i == hintKey))) || (phase == DONE && i == target);
                if (lab) {
                    ui.label(c, SYL[i], cx + dx, PIANO_BOT - 36, kw > 200 ? 62 : kw > 150 ? 46 : 40, Ui.INK, 0, Paint.Align.CENTER);
                }
            }
            // 黑键只是装饰
            for (int i = 0; i < nk - 1 && nk >= 7; i++) {
                if (i == 2 || i == 6) continue;
                float bx = x0 + kw * (i + 1);
                paint.setColor(Toon.OUTLINE);
                rect.set(X(bx - kw * 0.2f - 3), Y(PIANO_TOP - 4), X(bx + kw * 0.2f + 3), Y(PIANO_TOP + 126));
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                paint.setColor(0xFF455A64);
                rect.set(X(bx - kw * 0.2f), Y(PIANO_TOP - 1), X(bx + kw * 0.2f), Y(PIANO_TOP + 122));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                paint.setColor(alpha(Color.WHITE, 50));
                rect.set(X(bx - kw * 0.13f), Y(PIANO_TOP + 6), X(bx + kw * 0.13f), Y(PIANO_TOP + 24));
                c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            }
            if (pianoQ && state == PLAY && phase == ASK) {   // 选中的键上方有一个小箭头
                float x = x0 + kw * (selShown + 0.5f), bob = (float) Math.sin(time * 5) * 5;
                paint.setColor(0xFFFF9800);
                path.reset();
                path.moveTo(X(x), Y(PIANO_TOP - 40 + bob)); path.lineTo(X(x - 22), Y(PIANO_TOP - 76 + bob)); path.lineTo(X(x + 22), Y(PIANO_TOP - 76 + bob)); path.close();
                c.drawPath(path, paint);
            }
        }

    }
}
