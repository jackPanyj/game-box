package com.jack.tvspace;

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
 * 太阳系：小熊开火箭飞向太阳、八大行星和月亮。◀▶▲▼ 开火箭（按住加速、松开滑一小段），到了星球弹出名字和一两句常识。
 * - 认识太阳系：飞向被点名的星球。
 * - 谁离太阳近：不告诉你是谁，按“离太阳从近到远”的顺序依次飞过去，到了挂上号码牌。
 * - 谁最大：三颗行星里找最大（或最小）的。
 * - 白天黑夜：地球转着转着停下，小熊在白天还是黑夜？哪一边是白天？
 * 碰到别的星球只会轻轻弹开并冒出它的名字；连错两次亮出正确的星球。OK 给提示。
 */
public class SpaceActivity extends Activity {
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
        static final String PREF = "space", GAME_NAME = "太阳系", HUD_ICON = "🚀";
        static final int ACCENT = 0xFF5C6BC0, TITLE_COL = 0xFF3949AB;
        static final int PER_ROUND = 6, PER_ROUND_BABY = 5;
        static final String[] LV_ICON = {"☀ 🌍", "1 2 3", "● ○", "🌙 ☀"};
        static final String[] LV_NAME = {"认识太阳系", "谁离太阳近", "谁最大", "白天黑夜"};
        static final String[] BABY_ICON = {"☀ 🌍", "● ○", "🌙 ☀"};
        static final String[] BABY_NAME = {"认识太阳系", "谁最大", "白天黑夜"};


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

        static final int VISIT = 0, ORDER = 1, BIG = 2, DAY = 3;
        static final int FLY = 0, INFO = 1;
        static final int SUN = 0, MERCURY = 1, VENUS = 2, EARTH = 3, MARS = 4, JUPITER = 5, SATURN = 6, URANUS = 7, NEPTUNE = 8, MOON = 9;
        static final String[] BODY = {"太阳", "水星", "金星", "地球", "火星", "木星", "土星", "天王星", "海王星", "月亮"};
        /** 画出来的半径（只保证大小顺序和真的一样：木星 > 土星 > 天王星 > 海王星 > 地球 > 金星 > 火星 > 水星）。 */
        static final float[] RAD = {100, 26, 42, 44, 32, 96, 80, 58, 56, 18};
        /** 行星按大小排第几（1 = 最大）。 */
        static final int[] SIZE_RANK = {0, 8, 6, 5, 7, 1, 2, 3, 4, 0};
        static final int[] BASE = {0xFFFFC107, 0xFFB0A59B, 0xFFE8CD8C, 0xFF4A90E2, 0xFFD2603E, 0xFFD9A877, 0xFFE6CC96, 0xFF8FE0E4, 0xFF3D5FD6, 0xFFCFCFCF};
        static final String[] FACT1 = {"太阳是一颗会发光的大火球。", "水星离太阳最近。", "金星是夜空里最亮的行星。", "地球是我们的家。", "火星红红的，像个红苹果。",
                "木星是最大的行星。", "土星有漂亮的光环。", "天王星是蓝绿色的。", "海王星蓝蓝的，很冷很冷。", "月亮绕着地球转。"};
        static final String[] FACT2 = {"太阳给我们光和热。", "它是八大行星里最小的。", "它又热又闷，是最热的行星。", "这里有水、空气和小动物。", "它的邻居是地球。",
                "它有一个大红斑，像大眼睛。", "它像戴了一顶大草帽。", "它是躺着转圈圈的。", "它离太阳最远。", "月光是太阳照出来的。"};
        static final String[] PRAISE = {"真棒！", "到啦！", "好厉害！", "飞得真好！", "就是它！"};

        int qMode, ph, nB, targetSlot, earthSlot = -1, moonSlot = -1, bumps, lastTarget = -1, lastKey = -1, arriveSlot, orderNo;
        final int[] bid = new int[8];
        final float[] bx = new float[8], by = new float[8], bScale = new float[8], bBump = new float[8], bCool = new float[8];
        final boolean[] visited = new boolean[8];
        final int[] sorted = new int[8];
        boolean wantBig, mistaken;
        float lx0, ly0, launchT = 1, rx = 900, ry = 720, rvx, rvy, rTilt, infoT, flame, hintPulse, qT, idleT, moonAng, ax0, ay0, orbAng, bodyScale = 1;
        boolean kL, kR, kU, kD;
        // 白天黑夜
        int dayType, sel, dayAns;
        boolean sunLeft, markerDay;
        float mkx, mky, earthRot, spin, selShown, phaseT, wobT = 9;
        int wobIdx = -1;
        // 画图用
        final RadialGradient[] sph = new RadialGradient[10];
        final Path unit = new Path(), rocketBody = new Path(), rocketTip = new Path(), flamePath = new Path();
        final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float[] starX = new float[90], starY = new float[90], starS = new float[90], starP = new float[90];
        Shader nightL, nightR;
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

        // ------------------------------------------------------------ 初始化

        static int alpha(int c, int a) { return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

        final float[] curX = new float[8], curY = new float[8];
        static final int[] JUP_BANDS = {0xFFB5835A, 0xFFEBD5B3, 0xFFC4906A, 0xFFF1E0C4, 0xFFB07C58, 0xFFE5CBA5, 0xFFBE8A62};
        static final float[][] CRATERS = {{-40, -30, 24}, {30, 10, 18}, {-10, 48, 16}, {48, -48, 12}, {-62, 30, 11}};
        static final float[][] CONT = {{0.2f, 0.5f, 0.5f}, {1.2f, -0.3f, 0.45f}, {2.3f, 0.2f, 0.55f}, {3.6f, 0.6f, 0.4f}, {4.6f, -0.5f, 0.5f}, {5.5f, 0.0f, 0.35f}};

        void gameInit() {
            bearX = 150;
            qReady = false;
            unit.addCircle(0, 0, 100, Path.Direction.CW);
            for (int i = 0; i < 10; i++) {
                int base = BASE[i];
                int[] cols = i == SUN ? new int[]{0xFFFFF9C4, 0xFFFFD54F, 0xFFFF9800} : new int[]{Toon.light(base, 0.5f), base, Toon.dark(base, 0.55f)};
                sph[i] = new RadialGradient(-35, -35, 160, cols, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP);
            }
            // 火箭：单位是像素，原点在中间，鼻尖朝上
            rocketBody.moveTo(0, -62); rocketBody.cubicTo(32, -40, 29, 20, 21, 46); rocketBody.lineTo(-21, 46); rocketBody.cubicTo(-29, 20, -32, -40, 0, -62); rocketBody.close();
            rocketTip.moveTo(0, -62); rocketTip.cubicTo(14, -53, 20, -42, 23, -30); rocketTip.lineTo(-23, -30); rocketTip.cubicTo(-20, -42, -14, -53, 0, -62); rocketTip.close();
            Random r = new Random(7);
            for (int i = 0; i < starX.length; i++) { starX[i] = r.nextFloat() * W; starY[i] = r.nextFloat() * H; starS[i] = 1.2f + r.nextFloat() * 2.6f; starP[i] = r.nextFloat() * 6.28f; }
            nightL = new LinearGradient(-30, 0, 30, 0, new int[]{0x96101040, 0x00101040}, new float[]{0, 1}, Shader.TileMode.CLAMP);
            nightR = new LinearGradient(-30, 0, 30, 0, new int[]{0x00101040, 0x96101040}, new float[]{0, 1}, Shader.TileMode.CLAMP);
        }

        void onSized(int w, int h) { }

        void onStartLevel() {
            lastTarget = -1; lastKey = -1;
            kL = kR = kU = kD = false;
        }

        void gameLeave() { kL = kR = kU = kD = false; }

        int bearPose() { return ph == INFO ? Toon.WAVE : Toon.IDLE; }

        void updateIdle(float dt) {
            idleT += dt; flame += dt;
            moonAng += dt * 0.9f;
        }

        int modeOf(int lv) {
            if (baby) { int[] t = {VISIT, BIG, DAY}; return t[Math.min(lv, 2)]; }
            int[] t = {VISIT, ORDER, BIG, DAY};
            return t[Math.min(lv, 3)];
        }

        // ------------------------------------------------------------ 出题

        float earthPad;

        float rr(int id, float scale) { return (id == SATURN ? RAD[id] * 1.55f : RAD[id]) * scale + (id == EARTH ? earthPad : 0); }

        /** 把 nB 个星球随机摆开，互相不重叠（试很多次）。 */
        boolean layout(float scale, float xMin, float gap) {
            for (int attempt = 0; attempt < 40; attempt++) {
                boolean all = true;
                for (int i = 0; i < nB && all; i++) {
                    float ri = rr(bid[i], scale), rv = RAD[bid[i]] * scale;
                    boolean ok = false;
                    for (int tries = 0; tries < 200 && !ok; tries++) {
                        float x = xMin + ri + random.nextFloat() * Math.max(10, 1545 - xMin - 2 * ri);
                        float y = 205 + rv + random.nextFloat() * Math.max(10, 520 - 2 * rv - 205);
                        ok = true;
                        for (int j = 0; j < i; j++) {
                            float dx = x - bx[j], dy = y - by[j], need = ri + rr(bid[j], scale) + gap;
                            if (dx * dx + dy * dy < need * need) { ok = false; break; }
                        }
                        if (ok) { bx[i] = x; by[i] = y; }
                    }
                    if (!ok) all = false;
                }
                if (all) return true;
            }
            return false;
        }

        void shuffleDistinct(int[] pool, int n, int first) {
            // 从 pool 里随机取 n 个不同的，放进 bid[]；first >= 0 时 bid[0] = first
            int cnt = 0;
            if (first >= 0) bid[cnt++] = first;
            int g = 0;
            while (cnt < n && g++ < 500) {
                int id = pool[random.nextInt(pool.length)];
                boolean dup = false;
                for (int i = 0; i < cnt; i++) if (bid[i] == id) dup = true;
                if (!dup) bid[cnt++] = id;
            }
        }

        void newQuestion() {
            qMode = modeOf(level);
            lx0 = rx; ly0 = ry; launchT = qIndex == 0 ? 1 : 0;
            ph = FLY; qT = 0; idleT = 0; bumps = 0; mistaken = false; hintPulse = 0; infoT = 0; phaseT = 0; wobT = 9;
            qReady = true; earthSlot = -1; moonSlot = -1; bodyScale = 1;
            for (int i = 0; i < 8; i++) { bBump[i] = 0; bCool[i] = 0; }
            switch (qMode) {
                case VISIT: {
                    int[] pool = baby ? new int[]{SUN, EARTH, MOON, JUPITER, SATURN, MARS} : new int[]{SUN, MERCURY, VENUS, EARTH, MARS, JUPITER, SATURN, URANUS, NEPTUNE, MOON};
                    nB = baby ? 3 : 4;
                    int t, key, tries = 0;
                    do {
                        t = pool[random.nextInt(pool.length)];
                    } while (t == lastTarget && ++tries < 50);
                    lastTarget = t;
                    shuffleDistinct(pool, nB, t);
                    // 太阳太大，只有它在的时候少摆一个，免得挤
                    for (int i = nB - 1; i > 0; i--) { int j = random.nextInt(i + 1); int tmp = bid[i]; bid[i] = bid[j]; bid[j] = tmp; }
                    for (int i = 0; i < nB; i++) { if (bid[i] == t) targetSlot = i; if (bid[i] == EARTH) earthSlot = i; if (bid[i] == MOON) moonSlot = i; }
                    layoutWithMoon(1f, 330, 70);
                    if (qIndex == 0) { rx = 900; ry = 735; rvx = rvy = 0; say("用遥控器开火箭！", 2.4f); }
                    break;
                }
                case ORDER: {
                    if (qIndex == 0) {
                        nB = 6; bodyScale = 0.85f;
                        int[] pool = {1, 2, 3, 4, 5, 6, 7, 8};
                        shuffleDistinct(pool, nB, -1);
                        // 排出“离太阳从近到远”的顺序
                        for (int i = 0; i < nB; i++) sorted[i] = bid[i];
                        java.util.Arrays.sort(sorted, 0, nB);
                        if (!layout(0.85f, 470, 52)) layout(0.7f, 470, 30);
                        for (int i = 0; i < nB; i++) bScale[i] = 0.85f;
                        for (int i = 0; i < nB; i++) visited[i] = false;
                        rx = 900; ry = 735; rvx = rvy = 0; launchT = 1;
                    }
                    bodyScale = 0.85f;
                    for (int i = 0; i < nB; i++) if (bid[i] == sorted[Math.min(qIndex, nB - 1)]) targetSlot = i;
                    break;
                }
                case BIG: {
                    wantBig = qIndex % 3 != 2;
                    int[] pool = {1, 2, 3, 4, 5, 6, 7, 8};
                    nB = baby ? 2 : 3;
                    int key, tries = 0;
                    do {
                        shuffleDistinct(pool, nB, -1);
                        key = 0;
                        for (int i = 0; i < nB; i++) key += 1 << bid[i];
                        // 最大（或最小）的那颗要比第二名明显大（小）一点
                        int best = 0;
                        for (int i = 1; i < nB; i++) if (wantBig ? RAD[bid[i]] > RAD[bid[best]] : RAD[bid[i]] < RAD[bid[best]]) best = i;
                        float second = wantBig ? 0 : 1e9f;
                        for (int i = 0; i < nB; i++) if (i != best) second = wantBig ? Math.max(second, RAD[bid[i]]) : Math.min(second, RAD[bid[i]]);
                        float ratio = wantBig ? RAD[bid[best]] / second : second / RAD[bid[best]];
                        targetSlot = best;
                        if (key == lastKey || ratio < 1.3f) key = -1;
                        if (baby && wantBig && ratio < 2f) key = -1;
                    } while (key < 0 && ++tries < 300);
                    lastKey = key;
                    layout(1f, 330, 80);
                    for (int i = 0; i < nB; i++) bScale[i] = 1;
                    if (qIndex == 0) { rx = 900; ry = 735; rvx = rvy = 0; }
                    break;
                }
                default: newDay(); break;
            }
            if (qMode == VISIT) for (int i = 0; i < nB; i++) bScale[i] = 1;
            for (int i = 0; i < nB; i++) { curX[i] = bx[i]; curY[i] = by[i]; }
            selShown = sel;
        }

        void layoutWithMoon(float scale, float xMin, float gap) {
            // 月亮绕着地球转：布局时把月亮先拿掉，地球的位置留大一点
            int saved = nB;
            if (moonSlot >= 0 && earthSlot >= 0) {
                int last = nB - 1;
                int idMoon = bid[moonSlot];
                bid[moonSlot] = bid[last]; bid[last] = idMoon;
                if (targetSlot == last) targetSlot = moonSlot; else if (targetSlot == moonSlot) targetSlot = last;
                if (earthSlot == last) earthSlot = moonSlot;
                moonSlot = last;
                nB = last;
                earthPad = 120;   // 给月亮绕圈留地方
                layout(scale, xMin, gap);
                earthPad = 0;
                nB = saved;
                bx[moonSlot] = bx[earthSlot]; by[moonSlot] = by[earthSlot];
            } else {
                layout(scale, xMin, gap);
            }
        }

        void newDay() {
            int key, g = 0;
            do {
                dayType = baby ? 1 : random.nextInt(2);
                sunLeft = random.nextBoolean();
                markerDay = random.nextBoolean();
                key = dayType * 100 + (sunLeft ? 10 : 0) + (markerDay ? 1 : 0);
                if (dayType == 1) key = 100 + (sunLeft ? 10 : 0);
            } while (key == lastKey && ++g < 40);
            lastKey = key;
            if (dayType == 0) {
                float sign = sunLeft ? -1 : 1;
                float side = markerDay ? sign : -sign;
                mkx = side * (50 + random.nextFloat() * 55);
                mky = -70 + random.nextFloat() * 130;
                dayAns = markerDay ? 0 : 1;
            } else {
                dayAns = sunLeft ? 0 : 1;
            }
            sel = random.nextBoolean() ? 0 : 1; selShown = sel;
            spin = 3.2f;
            if (qIndex == 0) say("地球一直在转圈圈", 2.6f);
            nB = 0;
        }

        // ------------------------------------------------------------ 输入

        void playKeyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) kL = false;
            else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) kR = false;
            else if (k == KeyEvent.KEYCODE_DPAD_UP) kU = false;
            else if (k == KeyEvent.KEYCODE_DPAD_DOWN) kD = false;
        }

        void playKey(int k) {
            if (qMode == DAY) { dayKey(k); return; }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) kL = true;
            else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) kR = true;
            else if (k == KeyEvent.KEYCODE_DPAD_UP) kU = true;
            else if (k == KeyEvent.KEYCODE_DPAD_DOWN) kD = true;
            else if (isOk(k)) {
                if (ph == INFO) { if (qMode == VISIT && infoT > 0.9f) advance(); }
                else { hintPulse = 3.5f; sound(Sfx.CLICK); }
            }
        }

        void dayKey(int k) {
            if (ph == INFO) return;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } }
            else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < 1) { sel++; sound(Sfx.MOVE); } }
            else if (k == KeyEvent.KEYCODE_DPAD_UP) { hintPulse = 3.5f; sound(Sfx.CLICK); }
            else if (isOk(k) && qT > 1.8f) {
                if (sel == dayAns) {
                    ph = INFO; phaseT = 0;
                    cheer(880, 410);
                    say(PRAISE[random.nextInt(PRAISE.length)], 1.5f);
                } else {
                    nudgeWrong();
                    wobIdx = sel; wobT = 0;
                    say(wrongRun == 1 ? "再看看太阳" : "看看亮亮的", 1.8f);
                    if (hint()) hintPulse = 6;
                }
            }
        }

        // ------------------------------------------------------------ 更新

        boolean guide() { return hintPulse > 0 || hint() || bumps >= 2 || idleT > 14; }

        void updatePositions(float dt) {
            for (int i = 0; i < nB; i++) {
                if (qMode == VISIT && i == moonSlot) {
                    if (earthSlot >= 0) {
                        float orb = RAD[EARTH] + RAD[MOON] + 56;
                        curX[i] = curX[earthSlot] + (float) Math.cos(moonAng) * orb * 1.25f;
                        curY[i] = curY[earthSlot] + (float) Math.sin(moonAng) * orb * 0.42f;
                    } else {
                        curX[i] = bx[i] + (float) Math.cos(moonAng * 0.7f) * 16;
                        curY[i] = by[i] + (float) Math.sin(moonAng * 0.7f) * 16;
                    }
                } else if (qMode == VISIT) {   // 平时轻轻漂一点点
                    curX[i] = bx[i] + (float) Math.sin(time * 0.6f + i * 2) * 6;
                    curY[i] = by[i] + (float) Math.cos(time * 0.5f + i * 3) * 6;
                } else { curX[i] = bx[i]; curY[i] = by[i] + (float) Math.sin(time * 0.7f + i * 2) * 5; }
            }
        }

        void updatePlay(float dt) {
            qT += dt; idleT += dt; flame += dt; moonAng += dt * 0.9f; phaseT += dt; wobT += dt;
            hintPulse = Math.max(0, hintPulse - dt);
            selShown = approach(selShown, sel, 16, dt);
            if (qMode == DAY) { updateDay(dt); return; }
            updatePositions(dt);
            for (int i = 0; i < nB; i++) { bBump[i] = Math.max(0, bBump[i] - dt * 2.2f); bCool[i] = Math.max(0, bCool[i] - dt); }
            if (ph == FLY) fly(dt); else info(dt);
        }

        void updateDay(float dt) {
            spin = 3.2f * (1 - easeOutCubic(qT / 1.8f));
            earthRot += spin * dt + dt * 0.15f;
            if (ph == INFO && phaseT > 3.0f) advance();
        }

        void fly(float dt) {
            if (launchT < 1) {   // 上一题到站以后，火箭自己慢慢飞回出发的位置
                launchT = Math.min(1, launchT + dt / 0.9f);
                float e = easeInOutCubic(launchT);
                rx = lerp(lx0, 900, e); ry = lerp(ly0, 735, e);
                rvx = rvy = 0;
                rTilt = approach(rTilt, 0, 6, dt);
                return;
            }
            float ax = (kR ? 1 : 0) - (kL ? 1 : 0), ay = (kD ? 1 : 0) - (kU ? 1 : 0);
            if (ax != 0 && ay != 0) { ax *= 0.7071f; ay *= 0.7071f; }
            float acc = baby ? 1100 : 1500, vmax = baby ? 340 : 470;
            rvx += ax * acc * dt; rvy += ay * acc * dt;
            float damp = ax == 0 && ay == 0 ? 2.4f : 0.5f;
            float k = (float) Math.exp(-damp * dt);
            rvx *= k; rvy *= k;
            float sp2 = (float) Math.sqrt(rvx * rvx + rvy * rvy);
            if (sp2 > vmax) { rvx *= vmax / sp2; rvy *= vmax / sp2; }
            rx += rvx * dt; ry += rvy * dt;
            if (rx < 70) { rx = 70; rvx = Math.abs(rvx) * 0.3f; }
            if (rx > W - 70) { rx = W - 70; rvx = -Math.abs(rvx) * 0.3f; }
            if (ry < 120) { ry = 120; rvy = Math.abs(rvy) * 0.3f; }
            if (ry > H - 70) { ry = H - 70; rvy = -Math.abs(rvy) * 0.3f; }
            rTilt = approach(rTilt, Math.max(-28, Math.min(28, rvx / 14f)), 8, dt);
            if (ax != 0 || ay != 0) idleT = Math.min(idleT, 10);
            // 先看有没有碰到“对的”那颗（月亮绕着地球转时，两颗挨得近，不能因为先碰到另一颗就算错）
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < nB; i++) {
                    if ((pass == 0) != isCorrect(i)) continue;
                    float dx = rx - curX[i], dy = ry - curY[i];
                    float rr2 = RAD[bid[i]] * bScale[i] + (baby ? 54 : 46);
                    if (bCool[i] <= 0 && dx * dx + dy * dy < rr2 * rr2) { hit(i, dx, dy, rr2); return; }
                }
            }
        }

        boolean isCorrect(int i) {
            if (qMode == ORDER) return !visited[i] && bid[i] == sorted[Math.min(qIndex, nB - 1)];
            return i == targetSlot;
        }

        void hit(int i, float dx, float dy, float rr2) {
            if (isCorrect(i)) { arrive(i); return; }
            float d = Math.max(1, (float) Math.sqrt(dx * dx + dy * dy)), nx = dx / d, ny = dy / d;
            rx = curX[i] + nx * (rr2 + 4); ry = curY[i] + ny * (rr2 + 4);
            rvx = nx * 380; rvy = ny * 380;
            bBump[i] = 1; bCool[i] = 0.9f;
            sound(Sfx.POP);
            ui.fx.text(curX[i], curY[i] - RAD[bid[i]] * bScale[i] - 24, BODY[bid[i]], 0xFFFFFFFF, 46);
            if (qMode == VISIT) {
                bumps++;
                if (bumps >= 3 && !mistaken) { mistaken = true; mistakes++; }
                say("这是" + BODY[bid[i]] + "，再往前飞", 1.6f);
            } else if (!(qMode == ORDER && visited[i])) {
                nudgeWrong();
                say(wrongRun == 1 ? "再想一想" : "看看闪闪的那颗", 1.8f);
                if (hint()) hintPulse = 6;
            }
        }

        void arrive(int i) {
            ph = INFO; infoT = 0; arriveSlot = i;
            ax0 = rx; ay0 = ry;
            orbAng = (float) Math.atan2(ry - curY[i], rx - curX[i]);
            rvx = rvy = 0;
            cheer(curX[i], curY[i]);
            ui.fx.burst(curX[i], curY[i], 0xFFFFFFFF, 10);
            if (qMode == ORDER) { visited[i] = true; orderNo = qIndex + 1; }
            say(PRAISE[random.nextInt(PRAISE.length)], 1.4f);
        }

        void info(float dt) {
            infoT += dt;
            int i = arriveSlot;
            orbAng += dt * 1.1f;
            float orb = RAD[bid[i]] * bScale[i] + 64;
            float tx = curX[i] + (float) Math.cos(orbAng) * orb, ty = curY[i] + (float) Math.sin(orbAng) * orb;
            float t = easeInOutCubic(infoT / 0.7f);
            rx = lerp(ax0, tx, t); ry = lerp(ay0, ty, t);
            rTilt = approach(rTilt, (float) Math.cos(orbAng) * 20, 6, dt);
            if (qMode != VISIT && infoT > 2.7f) advance();
            else if (infoT > 20) advance();
        }

        // ------------------------------------------------------------ 画面

        void drawScene(Canvas c) {
            ui.sky(c, 0xFF1B1A4B, 0xFF4527A0);
            paint.setColor(alpha(0xFF7E57C2, 60));
            rect.set(X(900), Y(60), X(1700), Y(560));
            c.drawOval(rect, paint);
            paint.setColor(alpha(0xFF26C6DA, 28));
            rect.set(X(-200), Y(420), X(800), Y(980));
            c.drawOval(rect, paint);
            for (int i = 0; i < starX.length; i++) {
                float a = 0.55f + 0.45f * (float) Math.sin(time * 1.8f + starP[i]);
                paint.setColor(alpha(Color.WHITE, (int) (200 * a)));
                c.drawCircle(X(starX[i]), Y(starY[i]), starS[i] * s * (0.8f + 0.3f * a), paint);
            }
            if (state == TITLE || !qReady) {
                drawBody(c, EARTH, 1200, 360, 1.8f, 0, time * 0.4f);
                drawBody(c, MOON, 1200 + (float) Math.cos(time * 0.9f) * 190, 360 + (float) Math.sin(time * 0.9f) * 100, 1.3f, 0, 0);
                drawBody(c, SATURN, 560, 640, 1.2f, 0, 0);
                drawRocket(c, 880 + (float) Math.cos(time * 0.8f) * 120, 250 + (float) Math.sin(time * 0.8f) * 40, 8 * (float) Math.cos(time * 0.8f), true);
                return;
            }
            if (qMode == DAY) drawDay(c); else drawFlight(c);
        }

        void drawPrompt(Canvas c, String str) {
            float k = easeOutBack(clamp01(qT / 0.4f));
            text.setTextSize(48 * s);
            float w = Math.max(360, text.measureText(str) / s + 90);
            c.save(); c.scale(k, k, X(880), Y(135));
            ui.panel(c, 880 - w / 2, 98, 880 + w / 2, 172, 37, Color.WHITE);
            ui.label(c, str, 880, 150, 46, 0xFF3949AB, 0, Paint.Align.CENTER);
            c.restore();
        }

        void drawFlight(Canvas c) {
            String prompt;
            if (qMode == VISIT) prompt = "🚀 飞向 " + BODY[bid[targetSlot]];
            else if (qMode == ORDER) prompt = qIndex == 0 ? "谁离太阳最近？" : "下一个，再远一点是谁？";
            else prompt = wantBig ? "找最大的行星！" : "找最小的行星！";
            drawPrompt(c, prompt);
            if (qMode == ORDER) {   // 太阳在最左边，让大家知道“离太阳”是从哪边量起
                drawBody(c, SUN, -30, 330, 1.35f, 0, 0);
                ui.label(c, "太阳", 150, 505, 40, Color.WHITE, 0xFF1B1A4B, Paint.Align.CENTER);
            }
            boolean showGuide = guide() && ph == FLY;
            for (int i = 0; i < nB; i++) {
                float k = easeOutBack(clamp01((qT - 0.1f - i * 0.12f) / 0.45f));
                if (k <= 0.01f) continue;
                int id = bid[i];
                float sq = 1 + 0.18f * (float) Math.sin(Math.PI * clamp01(1 - bBump[i])) * (bBump[i] > 0 ? 1 : 0);
                float scale = bScale[i] * k * (bBump[i] > 0 ? 1 + 0.12f * bBump[i] : 1);
                boolean glow = showGuide && ((qMode == ORDER ? !visited[i] && bid[i] == sorted[Math.min(qIndex, nB - 1)] : i == targetSlot));
                if (glow) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(alpha(0xFFFFF176, (int) (60 + 70 * g)));
                    c.drawCircle(X(curX[i]), Y(curY[i]), (RAD[id] * bScale[i] + 26 + 8 * g) * s, paint);
                }
                drawBody(c, id, curX[i], curY[i], scale, sq - 1, time * 0.3f);
                float lab = RAD[id] * bScale[i] * k + 46;
                ui.label(c, BODY[id], curX[i], curY[i] + lab, 40, Color.WHITE, 0xFF1B1A4B, Paint.Align.CENTER);
                if (qMode == ORDER && visited[i]) {   // 排好了的：头上挂个号码牌
                    int no = 0;
                    for (int j = 0; j < nB; j++) if (sorted[j] == id) no = j + 1;
                    float bk = easeOutBack(clamp01((ph == INFO && i == arriveSlot ? infoT : 1) / 0.4f));
                    float by2 = curY[i] - RAD[id] * bScale[i] - 34;
                    c.save(); c.scale(bk, bk, X(curX[i]), Y(by2));
                    paint.setColor(Toon.OUTLINE); c.drawCircle(X(curX[i]), Y(by2), 29 * s, paint);
                    paint.setColor(0xFFFF9800); c.drawCircle(X(curX[i]), Y(by2), 25 * s, paint);
                    ui.label(c, String.valueOf(no), curX[i], by2 + 14, 40, Color.WHITE, Toon.dark(0xFFFF9800, 0.6f), Paint.Align.CENTER);
                    c.restore();
                }
            }
            if (showGuide) drawGuide(c);
            drawRocket(c, rx, ry, rTilt, ph == FLY && (kL || kR || kU || kD));
            if (ph == INFO) drawBanner(c);
        }

        void drawGuide(Canvas c) {
            int slot = targetSlot;
            if (qMode == ORDER) for (int i = 0; i < nB; i++) if (!visited[i] && bid[i] == sorted[Math.min(qIndex, nB - 1)]) slot = i;
            float dx = curX[slot] - rx, dy = curY[slot] - ry, d = Math.max(1, (float) Math.sqrt(dx * dx + dy * dy));
            float nx = dx / d, ny = dy / d, off = 82 + 6 * (float) Math.sin(time * 6);
            float cx = rx + nx * off, cy = ry + ny * off;
            paint.setColor(Toon.OUTLINE);
            path.reset();
            path.moveTo(X(cx + nx * 30), Y(cy + ny * 30)); path.lineTo(X(cx - ny * 24 - nx * 14), Y(cy + nx * 24 - ny * 14)); path.lineTo(X(cx + ny * 24 - nx * 14), Y(cy - nx * 24 - ny * 14)); path.close();
            c.drawPath(path, paint);
            paint.setColor(0xFFFFEB3B);
            path.reset();
            path.moveTo(X(cx + nx * 24), Y(cy + ny * 24)); path.lineTo(X(cx - ny * 18 - nx * 12), Y(cy + nx * 18 - ny * 12)); path.lineTo(X(cx + ny * 18 - nx * 12), Y(cy - nx * 18 - ny * 12)); path.close();
            c.drawPath(path, paint);
        }

        void drawBanner(Canvas c) {
            int id = bid[arriveSlot];
            float k = easeOutBack(clamp01((infoT - 0.6f) / 0.45f));
            if (k <= 0.01f) return;
            c.save();
            c.translate(0, (1 - k) * 220 * s);
            ui.panel(c, 330, 610, 1550, 836, 44, Color.WHITE);
            String l1, l2, l3;
            if (qMode == ORDER) {
                l1 = "第 " + orderNo + " 近：" + BODY[id]; l2 = FACT1[id]; l3 = FACT2[id];
            } else if (qMode == BIG) {
                l1 = BODY[id] + (wantBig ? " 最大！" : " 最小！"); l2 = "八大行星里，它大小排第 " + SIZE_RANK[id] + "。"; l3 = FACT1[id];
            } else {
                l1 = BODY[id]; l2 = FACT1[id]; l3 = FACT2[id];
            }
            ui.label(c, l1, 940, 685, 62, BASE_TEXT(id), 0, Paint.Align.CENTER);
            ui.label(c, l2, 940, 745, 40, Ui.INK, 0, Paint.Align.CENTER);
            ui.label(c, l3, 940, 795, 36, 0xFF6D5A63, 0, Paint.Align.CENTER);
            if (qMode == VISIT && id >= MERCURY && id <= NEPTUNE) {
                ui.label(c, "离太阳第 " + id + " 近", 580, 685, 30, 0xFF3949AB, 0, Paint.Align.CENTER);
            }
            if (qMode == VISIT && infoT > 0.9f) {
                float a = 0.5f + 0.5f * (float) Math.sin(time * 5);
                ui.label(c, "OK 继续", 1430, 668, 30, alpha(0xFF3949AB, (int) (160 + 95 * a)), 0, Paint.Align.CENTER);
            }
            c.restore();
        }

        static int BASE_TEXT(int id) { return Toon.dark(id == SUN ? 0xFFFF9800 : id == MOON ? 0xFF90A4AE : BASE[id], 0.78f); }

        // ---------- 白天黑夜

        void drawDay(Canvas c) {
            float ex = 880, ey = 405, er = 165;
            drawPrompt(c, dayType == 0 ? "小熊那里，是白天还是黑夜？" : "哪一边是白天？");
            float sx = sunLeft ? -40 : 1640;
            drawBody(c, SUN, sx, ey, 1.5f, 0, 0);
            ui.label(c, "太阳", sunLeft ? 170 : 1430, 640, 40, Color.WHITE, 0xFF1B1A4B, Paint.Align.CENTER);
            // 太阳的光线（一根根箭头往地球射）
            for (int i = -1; i <= 1; i++) {
                float y = ey + i * 95;
                float x0 = sunLeft ? 230 : 1530, x1 = sunLeft ? 880 - er - 24 : 880 + er + 24;
                float flow = (time * 0.8f + i * 0.3f) % 1;
                paint.setColor(alpha(0xFFFFEE58, 110));
                for (int k = 0; k < 4; k++) {
                    float t = ((k + flow) / 4f);
                    float x = lerp(x0, x1, t);
                    path.reset();
                    float dir = sunLeft ? 1 : -1;
                    path.moveTo(X(x + dir * 22), Y(y)); path.lineTo(X(x - dir * 10), Y(y - 14)); path.lineTo(X(x - dir * 10), Y(y + 14)); path.close();
                    c.drawPath(path, paint);
                }
            }
            float pop = easeOutBack(clamp01(qT / 0.5f));
            drawBody(c, EARTH, ex, ey, er / RAD[EARTH] * pop, 0, earthRot);
            // 夜晚的一半：蒙上一层深蓝
            c.save();
            c.translate(X(ex), Y(ey));
            float kk = er * s / 100f * pop;
            c.scale(kk, kk);
            c.clipPath(unit);
            paint.setColor(Color.WHITE);
            paint.setShader(sunLeft ? nightR : nightL);
            rect.set(-30, -100, 30, 100);
            c.drawRect(rect, paint);
            paint.setShader(null);
            paint.setColor(0x96101040);
            if (sunLeft) rect.set(30, -100, 100, 100); else rect.set(-100, -100, -30, 100);
            c.drawRect(rect, paint);
            c.restore();
            if (dayType == 0 && pop > 0.9f) drawMarker(c, ex + mkx, ey + mky);
            // 两个答案
            String a0, a1;
            if (dayType == 0) { a0 = "☀ 白天"; a1 = "🌙 黑夜"; } else { a0 = "◀ 左边"; a1 = "右边 ▶"; }
            drawCard(c, 0, 640, 748, a0, dayType == 0 ? 0xFFFFA726 : 0xFF26A69A);
            drawCard(c, 1, 1120, 748, a1, dayType == 0 ? 0xFF5C6BC0 : 0xFF26A69A);
            if (ph == INFO) {
                float k = easeOutBack(clamp01(phaseT / 0.4f));
                c.save(); c.scale(k, k, X(880), Y(640));
                ui.label(c, dayType == 0 && !markerDay ? "背着太阳的一面是黑夜" : "朝着太阳的一面是白天", 880, 648, 42, Color.WHITE, 0xFF1B1A4B, Paint.Align.CENTER);
                c.restore();
            } else if (qT < 1.8f) {
                ui.label(c, "地球转呀转…", 880, 648, 40, Color.WHITE, 0xFF1B1A4B, Paint.Align.CENTER);
            }
        }

        void drawMarker(Canvas c, float x, float y) {
            float bob = (float) Math.sin(time * 4) * 4;
            boolean night = !markerDay;
            // 小熊头
            paint.setColor(Toon.OUTLINE); c.drawCircle(X(x), Y(y - 20 + bob), 31 * s, paint);
            c.drawCircle(X(x - 22), Y(y - 44 + bob), 14 * s, paint); c.drawCircle(X(x + 22), Y(y - 44 + bob), 14 * s, paint);
            paint.setColor(0xFFA17858); c.drawCircle(X(x), Y(y - 20 + bob), 27 * s, paint);
            c.drawCircle(X(x - 22), Y(y - 44 + bob), 10 * s, paint); c.drawCircle(X(x + 22), Y(y - 44 + bob), 10 * s, paint);
            paint.setColor(0xFFEFD6BA); rect.set(X(x - 13), Y(y - 18 + bob), X(x + 13), Y(y - 2 + bob)); c.drawOval(rect, paint);
            paint.setColor(Toon.OUTLINE);
            if (night) {   // 睡着了：闭眼 + z
                ui.stroke.setStrokeWidth(4 * s); ui.stroke.setColor(Toon.OUTLINE);
                c.drawLine(X(x - 15), Y(y - 26 + bob), X(x - 6), Y(y - 26 + bob), ui.stroke);
                c.drawLine(X(x + 6), Y(y - 26 + bob), X(x + 15), Y(y - 26 + bob), ui.stroke);
                ui.label(c, "z", x + 38, y - 50 + bob, 34, Color.WHITE, 0xFF1B1A4B, Paint.Align.CENTER);
            } else {
                c.drawCircle(X(x - 10), Y(y - 26 + bob), 3.6f * s, paint); c.drawCircle(X(x + 10), Y(y - 26 + bob), 3.6f * s, paint);
            }
            c.drawCircle(X(x), Y(y - 12 + bob), 4 * s, paint);
            if (hintPulse > 0 || hint()) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6 * s);
                paint.setColor(alpha(0xFFFFF176, (int) (150 + 100 * g)));
                c.drawCircle(X(x), Y(y - 24 + bob), (46 + 5 * g) * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        void drawCard(Canvas c, int idx, float cx, float cy, String label, int color) {
            boolean focus = sel == idx && ph != INFO;
            boolean right = idx == dayAns;
            boolean glow = (ph == INFO && right) || (ph == FLY && right && (hint() || hintPulse > 0));
            float k = 1 + 0.08f * (focus ? 1 : 0), rot = 0;
            if (wobIdx == idx && wobT < 0.5f) rot = (float) Math.sin(wobT * 36) * 5 * (1 - wobT / 0.5f);
            if (ph == INFO && !right) k *= 0.92f;
            c.save();
            c.translate(X(cx), Y(cy));
            c.rotate(rot);
            c.scale(k * s, k * s);
            if (glow) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setColor(alpha(0xFFFFF176, (int) (130 + 90 * g)));
                rect.set(-232, -88, 232, 88);
                c.drawRoundRect(rect, 56, 56, paint);
            }
            paint.setColor(alpha(0xFF000000, 60));
            rect.set(-206, -56, 210, 74);
            c.drawRoundRect(rect, 42, 42, paint);
            paint.setColor(Toon.OUTLINE);
            rect.set(-214, -68, 214, 68);
            c.drawRoundRect(rect, 46, 46, paint);
            paint.setColor(Toon.dark(color, 0.82f));
            rect.set(-209, -63, 209, 63);
            c.drawRoundRect(rect, 42, 42, paint);
            paint.setColor(focus ? color : Toon.light(color, 0.2f));
            rect.set(-209, -63, 209, 50);
            c.drawRoundRect(rect, 42, 42, paint);
            if (focus) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8);
                paint.setColor(alpha(Color.WHITE, (int) (200 + 55 * Math.sin(time * 6))));
                rect.set(-220, -74, 220, 74);
                c.drawRoundRect(rect, 50, 50, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            ui.label(c, label, 0, 24, 68, Color.WHITE, Toon.dark(color, 0.6f), Paint.Align.CENTER);
            c.restore();
        }

        // ---------- 星球和火箭

        /** 画一个球：深色描边、上亮下暗的明暗、一小块高光；各个星球再加自己的花纹。 */
        void drawBody(Canvas c, int id, float x, float y, float scale, float squash, float rot) {
            float R = RAD[id] * scale;
            if (R < 1) return;
            c.save();
            c.translate(X(x), Y(y));
            float k = R * s / 100f;
            c.scale(k * (1 - squash * 0.5f), k * (1 + squash));
            if (id == SUN) {   // 太阳：一圈慢慢转的光芒
                paint.setColor(alpha(0xFFFFD54F, 70));
                c.drawCircle(0, 0, 148 + 6 * (float) Math.sin(time * 2), paint);
                paint.setColor(alpha(0xFFFFB300, 110));
                for (int i = 0; i < 12; i++) {
                    float a = (float) (i * Math.PI / 6 + time * 0.25f);
                    float cs = (float) Math.cos(a), sn = (float) Math.sin(a), bs = i % 2 == 0 ? 1 : 0.7f;
                    path.reset();
                    path.moveTo(-sn * 22 * 1.0f + cs * 96, cs * 22 + sn * 96);
                    path.lineTo(cs * (128 + 24 * bs), sn * (128 + 24 * bs));
                    path.lineTo(sn * 22 + cs * 96, -cs * 22 + sn * 96);
                    path.close();
                    c.drawPath(path, paint);
                }
            }
            if (id == SATURN) drawRing(c, false);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(0, 0, 104, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(sph[id]);
            c.drawCircle(0, 0, 100, paint);
            paint.setShader(null);
            c.save();
            c.clipPath(unit);
            switch (id) {
                case EARTH: {
                    for (int i = 0; i < CONT.length; i++) {
                        float lon = CONT[i][0] + rot, lat = CONT[i][1];
                        float vis = (float) (Math.cos(lon) * Math.cos(lat));
                        if (vis <= 0.05f) continue;
                        float cx = (float) (100 * Math.cos(lat) * Math.sin(lon)), cy = (float) (-100 * Math.sin(lat));
                        paint.setColor(0xFF66BB6A);
                        rect.set(cx - CONT[i][2] * 80 * vis - 6, cy - CONT[i][2] * 56, cx + CONT[i][2] * 80 * vis + 6, cy + CONT[i][2] * 56);
                        c.drawOval(rect, paint);
                        paint.setColor(0xFF43A047);
                        rect.set(cx - CONT[i][2] * 50 * vis, cy - CONT[i][2] * 14, cx + CONT[i][2] * 50 * vis + 4, cy + CONT[i][2] * 40);
                        c.drawOval(rect, paint);
                    }
                    paint.setColor(alpha(Color.WHITE, 150));
                    for (int i = 0; i < 3; i++) {
                        float cx = ((rot * 130f * 1.3f + i * 90) % 300) - 150;
                        rect.set(cx - 40, -60 + i * 52, cx + 40, -44 + i * 52);
                        c.drawOval(rect, paint);
                    }
                    break;
                }
                case MARS: {
                    paint.setColor(alpha(0xFF8D3B24, 120));
                    rect.set(-60, -20, -10, 22); c.drawOval(rect, paint);
                    rect.set(10, 20, 62, 54); c.drawOval(rect, paint);
                    rect.set(-20, -62, 30, -36); c.drawOval(rect, paint);
                    paint.setColor(alpha(Color.WHITE, 200));
                    rect.set(-34, -104, 34, -80); c.drawOval(rect, paint);
                    break;
                }
                case JUPITER: {
                    for (int i = 0; i < JUP_BANDS.length; i++) {
                        paint.setColor(alpha(JUP_BANDS[i], 200));
                        c.drawRect(-100, -100 + i * 29 + (float) Math.sin(rot * 3 + i) * 2, 100, -100 + i * 29 + 17, paint);
                    }
                    paint.setColor(0xFFC0532B);
                    rect.set(8, 18, 62, 50); c.drawOval(rect, paint);
                    paint.setColor(alpha(0xFFE8A07A, 160));
                    rect.set(20, 25, 50, 42); c.drawOval(rect, paint);
                    break;
                }
                case SATURN: {
                    paint.setColor(alpha(0xFFB8975E, 130));
                    for (int i = 0; i < 4; i++) c.drawRect(-100, -66 + i * 40, 100, -52 + i * 40, paint);
                    break;
                }
                case VENUS: {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(9); paint.setColor(alpha(0xFFFFF3C4, 130));
                    for (int i = 0; i < 4; i++) { rect.set(-90 + i * 14, -64 + i * 34, 90 - i * 14, -22 + i * 34); c.drawArc(rect, 200, 140, false, paint); }
                    paint.setStyle(Paint.Style.FILL);
                    break;
                }
                case URANUS: {
                    paint.setColor(alpha(Color.WHITE, 70));
                    rect.set(-100, -66, 100, -40); c.drawOval(rect, paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5); paint.setColor(alpha(0xFFE0F7FA, 160));
                    rect.set(-30, -150, 30, 150); c.drawOval(rect, paint);
                    paint.setStyle(Paint.Style.FILL);
                    break;
                }
                case NEPTUNE: {
                    paint.setColor(alpha(0xFF1A237E, 150));
                    rect.set(-52, 8, 4, 42); c.drawOval(rect, paint);
                    paint.setColor(alpha(Color.WHITE, 140));
                    rect.set(22, -46, 80, -36); c.drawOval(rect, paint);
                    break;
                }
                case MERCURY:
                case MOON: {
                    paint.setColor(alpha(0xFF6D6D6D, 110));
                    for (float[] q : CRATERS) c.drawCircle(q[0], q[1], q[2], paint);
                    paint.setColor(alpha(Color.WHITE, 80));
                    for (float[] q : CRATERS) c.drawCircle(q[0] - q[2] * 0.25f, q[1] - q[2] * 0.3f, q[2] * 0.45f, paint);
                    break;
                }
                default: break;
            }
            c.restore();
            paint.setColor(alpha(Color.WHITE, 90));
            rect.set(-62, -74, -22, -50);
            c.save(); c.rotate(-30, -42, -62); c.drawOval(rect, paint); c.restore();
            if (id == SATURN) drawRing(c, true);
            c.restore();
        }

        void drawRing(Canvas c, boolean front) {
            c.save();
            c.rotate(-18);
            paint.setStyle(Paint.Style.STROKE);
            for (int k = 0; k < 2; k++) {
                float w = k == 0 ? 190 : 160, h = k == 0 ? 54 : 45;
                paint.setStrokeWidth(k == 0 ? 16 : 14);
                paint.setColor(k == 0 ? 0xFFD9B87A : 0xFFEFD9A6);
                rect.set(-w, -h, w, h);
                c.drawArc(rect, front ? 0 : 180, 180, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        void drawRocket(Canvas c, float x, float y, float tilt, boolean thrust) {
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(tilt);
            float k = 1.15f * s;
            c.scale(k, k);
            // 火焰
            float fl = 26 + (thrust ? 34 : 12) + 7 * (float) Math.sin(flame * 28);
            paint.setColor(0xFFFF7043);
            path.reset(); path.moveTo(-15, 44); path.quadTo(0, 44 + fl * 1.5f, 15, 44); path.close(); c.drawPath(path, paint);
            paint.setColor(0xFFFFEB3B);
            path.reset(); path.moveTo(-9, 44); path.quadTo(0, 44 + fl, 9, 44); path.close(); c.drawPath(path, paint);
            // 尾翼
            paint.setColor(Toon.OUTLINE);
            path.reset(); path.moveTo(-18, 6); path.lineTo(-47, 54); path.lineTo(-18, 42); path.close(); c.drawPath(path, paint);
            path.reset(); path.moveTo(18, 6); path.lineTo(47, 54); path.lineTo(18, 42); path.close(); c.drawPath(path, paint);
            paint.setColor(0xFFEF5350);
            path.reset(); path.moveTo(-19, 14); path.lineTo(-40, 48); path.lineTo(-19, 38); path.close(); c.drawPath(path, paint);
            path.reset(); path.moveTo(19, 14); path.lineTo(40, 48); path.lineTo(19, 38); path.close(); c.drawPath(path, paint);
            // 箭身：描边 + 白色 + 右边暗一点 + 红色鼻尖
            sp.setStyle(Paint.Style.FILL_AND_STROKE);
            sp.setStrokeWidth(8); sp.setColor(Toon.OUTLINE); sp.setStrokeJoin(Paint.Join.ROUND);
            c.drawPath(rocketBody, sp);
            paint.setColor(0xFFF5F5F5);
            c.drawPath(rocketBody, paint);
            paint.setColor(alpha(0xFF90A4AE, 110));
            rect.set(10, -44, 28, 46);
            c.save(); c.clipPath(rocketBody); c.drawRect(rect, paint); c.restore();
            paint.setColor(0xFFEF5350);
            c.drawPath(rocketTip, paint);
            paint.setColor(alpha(Color.WHITE, 120));
            rect.set(-17, -40, -10, 20); c.drawRoundRect(rect, 4, 4, paint);
            // 舷窗：里面是小熊
            paint.setColor(Toon.OUTLINE); c.drawCircle(0, -4, 17, paint);
            paint.setColor(0xFFB3E5FC); c.drawCircle(0, -4, 13, paint);
            paint.setColor(0xFFA17858); c.drawCircle(0, -3, 8, paint);
            c.drawCircle(-6.5f, -10, 3.4f, paint); c.drawCircle(6.5f, -10, 3.4f, paint);
            paint.setColor(Toon.OUTLINE); c.drawCircle(-3, -5, 1.3f, paint); c.drawCircle(3, -5, 1.3f, paint);
            paint.setColor(0xFF78909C); rect.set(-21, 36, 21, 46); c.drawRoundRect(rect, 4, 4, paint);
            c.restore();
        }

    }
}
