package com.jack.tvclock;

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
 * 认识时钟：猫头鹰“嘟嘟”陪着学看钟。每关 8 题，两种题轮流来：
 * - 拨一拨：右边写着要拨到几点（有时配一张作息小图，比如 ☀️ 起床 7:00），◀ ▶ 拨分针、▲ ▼ 拨时针，OK 确定；指针带缓动转过去。
 * - 认一认：钟上指着一个时间，◀ ▶ 从下面的答案里选，OK 确定。
 * 关卡：整点 → 半点 → 一刻 → 五分钟 → 一天的作息。答错了钟轻轻摇一摇，指针慢慢转到正确的位置，不扣分不结束。
 * 宝宝模式：只有整点，选项 3 个，拨钟只用转一整圈。
 */
public class ClockActivity extends Activity {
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
        private static final int ASK = 0, RIGHT = 1, WRONG = 2;
        private static final int SET = 0, READ = 1;
        private static final float CX = 760, CY = 415, R = 255, CHOICE_Y = 790, PANEL_X = 1340;

        private static final String[] LV_ICON = {"🕒", "🕞", "3:15", "3:25", "☀️🌙"};
        private static final String[] LV_NAME = {"整点", "半点", "一刻", "五分钟", "作息"};
        private static final int[] LV_STEP = {60, 30, 15, 5, 30};
        private static final String[] BABY_ICON = {"🕒", "👆🕒"};
        private static final String[] BABY_NAME = {"认整点", "拨整点"};
        // 一天的作息：图、名字、时间（12 小时制的分钟数）
        private static final String[] RT_ICON = {"☀️", "🍞", "🎒", "🍚", "😴", "🍪", "⚽", "🍲", "🛁", "🌙"};
        private static final String[] RT_NAME = {"起床", "吃早饭", "上学", "吃午饭", "午睡", "吃点心", "去玩耍", "吃晚饭", "洗澡", "睡觉"};
        private static final int[] RT_TIME = {7 * 60, 7 * 60 + 30, 8 * 60, 0, 60, 3 * 60 + 30, 4 * 60 + 30, 6 * 60, 8 * 60 + 30, 9 * 60};
        private static final String[] STICKERS = {"🦉", "🐱", "🐼", "🐨", "🐯", "🐰", "🐻", "🐸", "🐵", "🐧", "🐤", "🐙",
                "🐳", "🐬", "🐠", "🌸", "🌻", "🍓", "🍉", "🍦", "🎈", "🌈", "🚗", "⛵"};
        private static final String[] PRAISE = {"真棒！", "对啦！", "好厉害！", "你会看钟啦！", "就是这样！"};
        private static final int[] BUBBLE = {
                Color.rgb(255, 112, 67), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};

        private final Ui ui = new Ui();
        private final Critter owl;   // 吉祥物猫头鹰“嘟嘟”
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);   // 深色描边笔
        private final Shader rimShade = new LinearGradient(0, -R - 26, 0, R + 26,
                new int[]{Color.argb(70, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 40, 20, 40), Color.argb(60, 40, 20, 40)},
                new float[]{0, 0.4f, 0.6f, 1}, Shader.TileMode.CLAMP);
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        // 宝宝模式：只有整点（认 + 拨两关），选项 3 个，进度单独存
        private final boolean baby = KidCare.baby();
        private final String suffix = baby ? "_baby" : "";
        private final int levelCount = baby ? BABY_ICON.length : LV_ICON.length;
        private final int perRound = baby ? 6 : 8;

        private int state = TITLE, level, selLevel, unlocked, stickers, streak, totalStars;
        private final int[] lvStars = new int[8];
        private long lastDay;

        // 当前题目
        private int qType, target, routine, nOpt, lastTarget = -1, setMin;
        private final int[] opts = new int[4];
        private int phase, sel, qIndex, mistakes, wrongIdx, earned, starsSounded;
        private String earnedSticker;
        private boolean newDay;

        // 动画
        private float time, qT, phaseT, cardT, overT, selShown, lvShown, lvNudge, starPulse, shownMin, handPulse;
        private float happyT = 9, oopsT = 9, sayT = 9, sayDur = 2, shownStars;
        private String say = "";

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("clock", Context.MODE_PRIVATE);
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
            setMin = 10 * 60 + 10; shownMin = setMin;   // 开始画面：钟停在 10:10，像在笑
            owl = Critter.chick();
            owl.body = Color.rgb(141, 110, 99); owl.belly = Color.rgb(215, 204, 200); owl.inner = Color.rgb(188, 170, 164);
            owl.ears = Critter.EAR_CAT; owl.accent = Color.rgb(255, 167, 38);
            owl.rebuild();
            ol.setColor(Toon.OUTLINE);
            ol.setStyle(Paint.Style.FILL_AND_STROKE);
            ol.setStrokeWidth(10);
            ol.setStrokeJoin(Paint.Join.ROUND);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，数字变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
        }

        private static long today() {
            long now = System.currentTimeMillis();
            return (now + TimeZone.getDefault().getOffset(now)) / 86400000L;
        }

        private void countStars() {
            totalStars = 0;
            for (int i = 0; i < levelCount; i++) totalStars += lvStars[i];
        }

        private int step() { return baby ? 60 : LV_STEP[level]; }

        private static int mod720(int m) { return ((m % 720) + 720) % 720; }

        private static String fmt(int m) {
            m = mod720(m);
            int h = m / 60, mm = m % 60;
            if (h == 0) h = 12;
            return h + ":" + (mm < 10 ? "0" : "") + mm;
        }

        /** 中文读法：7 点、7 点半、7 点 15 分。 */
        private static String say(int m) {
            m = mod720(m);
            int h = m / 60, mm = m % 60;
            if (h == 0) h = 12;
            if (mm == 0) return h + " 点";
            if (mm == 30) return h + " 点半";
            return h + " 点 " + mm + " 分";
        }

        // ------------------------------------------------------------ 流程

        private void startLevel(int lv) {
            level = lv;
            qIndex = 0; mistakes = 0;
            ui.fx.clear();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            say(baby ? "一起看钟吧！" : "嘀嗒嘀嗒，加油！", 2.2f);
            makeQuestion();
        }

        private int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

        private int randomTime() {
            int h = rnd(1, 12) % 12;
            int st = step(), m;
            if (st == 60) m = 0;
            else if (st == 30) m = random.nextInt(10) < 7 ? 30 : 0;
            else if (st == 15) m = random.nextInt(10) < 7 ? (random.nextBoolean() ? 15 : 45) : (random.nextBoolean() ? 0 : 30);
            else { do m = random.nextInt(12) * 5; while ((m == 0 || m == 30 || m == 15 || m == 45) && random.nextInt(3) > 0); }
            return h * 60 + m;
        }

        private void makeQuestion() {
            if (baby) qType = level == 0 ? READ : SET;
            else qType = qIndex % 2 == 0 ? READ : SET;
            int guard = 0;
            do {
                routine = -1;
                boolean useRoutine = !baby && (level == 4 || random.nextInt(10) < 4) || baby && random.nextInt(10) < 4;
                if (useRoutine) {
                    int r = random.nextInt(RT_ICON.length);
                    if (RT_TIME[r] % step() == 0) routine = r;
                }
                target = routine >= 0 ? RT_TIME[routine] : randomTime();
            } while (target == lastTarget && ++guard < 30);
            lastTarget = target;
            phase = ASK; qT = 0; phaseT = 0;
            if (qType == SET) {
                // 指针从一个别的时间开始（转得最近的那一圈）
                int start;
                do start = (rnd(1, 12) % 12) * 60 + (step() >= 60 ? 0 : random.nextInt(60 / step()) * step()); while (start == target);
                setMin = nearest(start, shownMin);
            } else {
                setMin = nearest(target, shownMin);
                makeOptions();
                sel = nOpt / 2; selShown = sel;
            }
        }

        /** 和 ref 最近的、跟 m 指着同一个时间的分钟数（指针少转圈）。 */
        private static int nearest(int m, float ref) {
            int base = mod720(m);
            int k = Math.round((ref - base) / 720f);
            return base + k * 720;
        }

        private void makeOptions() {
            nOpt = baby ? 3 : 4;
            opts[0] = target;
            int n = 1, guard = 0;
            int h = target / 60, m = target % 60;
            while (n < nOpt && guard++ < 300) {
                int v;
                int r = random.nextInt(4);
                if (r == 0) v = target + (random.nextBoolean() ? 60 : -60);                 // 差一个小时
                else if (r == 1 && step() < 60) v = h * 60 + (m + (random.nextBoolean() ? 30 : 15)) % 60;   // 小时对、分钟不对
                else if (r == 2 && m % 5 == 0 && h > 0) v = ((m / 5) % 12) * 60 + h * 5 % 60;   // 把时针分针看反了
                else v = randomTime();
                v = mod720(v);
                if (v % step() != 0 && !baby) continue;
                if (baby && v % 60 != 0) continue;
                boolean dup = false;
                for (int i = 0; i < n; i++) if (opts[i] == v) dup = true;
                if (!dup) opts[n++] = v;
            }
            while (n < nOpt) { opts[n] = mod720(opts[n - 1] + 60); n++; }
            for (int i = nOpt - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = opts[i]; opts[i] = opts[j]; opts[j] = t; }
        }

        private void answer(boolean ok, int idx) {
            phaseT = 0;
            if (ok) {
                phase = RIGHT;
                sound(Sfx.RIGHT);
                happyT = 0;
                owl.jump(1);
                say(PRAISE[random.nextInt(PRAISE.length)], 1.3f);
                sparks(CX, CY - 40, 18, Color.rgb(255, 235, 59));
                pop(CX, CY - R - 10, say(target), Color.rgb(255, 112, 67), 56);
            } else {
                phase = WRONG; wrongIdx = idx; mistakes++;
                sound(Sfx.OOPS);
                oopsT = 0;
                owl.poke();
                say(qType == SET ? "差一点点！看我拨" : "差一点点！看这里", 2.4f);
            }
        }

        private void nextQuestion() {
            qIndex++;
            if (qIndex >= perRound) { finishRound(); return; }
            makeQuestion();
        }

        private void finishRound() {
            earned = mistakes == 0 ? 3 : mistakes <= 2 ? 2 : 1;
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
            setMin = nearest(10 * 60 + 10, shownMin);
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
            if (state == PLAY) {
                if (phase == WRONG) {   // 看过正确答案后，按 OK 可以直接下一题
                    if (repeat == 0 && isOk(k) && phaseT > 1.0f) nextQuestion();
                    return true;
                }
                if (phase != ASK) return true;
                if (qType == SET) {
                    // 拨指针：按住可以一直转（遥控器连发）
                    int d = 0;
                    if (k == KeyEvent.KEYCODE_DPAD_RIGHT) d = step();
                    else if (k == KeyEvent.KEYCODE_DPAD_LEFT) d = -step();
                    else if (k == KeyEvent.KEYCODE_DPAD_UP) d = 60;
                    else if (k == KeyEvent.KEYCODE_DPAD_DOWN) d = -60;
                    if (d != 0) { setMin += d; handPulse = 1; sound(Sfx.TICK); return true; }
                    if (isOk(k)) { if (repeat == 0) answer(mod720(setMin) == mod720(target), -1); return true; }
                    return false;
                }
                if (repeat > 0) return true;
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < nOpt - 1) { sel++; sound(Sfx.MOVE); } return true; }
                if (isOk(k)) { answer(opts[sel] == target, sel); return true; }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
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
            cardT += dt;
            overT += dt;
            happyT += dt; oopsT += dt; sayT += dt;
            // 嘟嘟的动作：答对开心跳，答错有点难过，结算时按星星高兴
            if (happyT < 1.1f) owl.pose = Toon.HAPPY;
            else if (oopsT < 1.6f) owl.pose = Toon.SAD;
            else if (state == OVER) owl.pose = earned >= 2 ? Toon.HAPPY : Toon.IDLE;
            else owl.pose = Toon.IDLE;
            owl.update(dt);
            starPulse = Math.max(0, starPulse - dt * 3);
            handPulse = Math.max(0, handPulse - dt * 5);
            lvNudge = approach(lvNudge, 0, 10, dt);
            lvShown = approach(lvShown, selLevel, 12, dt);
            selShown = approach(selShown, sel, 16, dt);
            // 指针：揭晓正确答案时慢慢转过去，平时跟手一点
            shownMin = approach(shownMin, setMin, phase == WRONG ? 3.2f : 9f, dt);
            if (Math.abs(shownMin - setMin) < 0.05f) shownMin = setMin;
            float sOld = shownStars;
            shownStars = approach(shownStars, totalStars, 6, dt);
            if (Math.abs(totalStars - shownStars) < 0.05f) shownStars = totalStars;
            if ((int) sOld != (int) shownStars) starPulse = 1;

            if (state == OVER) {
                while (starsSounded < earned && overT > 0.55f + starsSounded * 0.18f) { starsSounded++; sound(Sfx.STAR); }
                float st = 0.6f + earned * 0.28f + 0.2f;
                if (earned > 0 && overT > st && overT - dt <= st) sound(Sfx.STICKER);
            }
            if (state != PLAY) return;
            qT += dt; phaseT += dt;
            if (phase == WRONG && qType == SET && phaseT > 0.6f && phaseT - dt <= 0.6f) setMin = nearest(target, shownMin);   // 摇完再把指针拨到正确位置
            if (phase == RIGHT && phaseT > 1.3f) nextQuestion();
            else if (phase == WRONG && phaseT > 3.0f) nextQuestion();
        }

        private void sparks(float x, float y, int n, int color) { ui.fx.burst(x, y, color, n); }

        private void pop(float x, float y, String s, int color, float size) { ui.fx.text(x, y, s, color, size); }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private float choiceX(int i) { float gap = nOpt == 3 ? 290 : 265; return CX + 60 + (i - (nOpt - 1) / 2f) * gap; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            ui.sky(c, Color.rgb(129, 212, 250), Color.rgb(225, 245, 254));
            // 云
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 450 + time * (12 + i * 4)) % 2000) - 200, cy = 120 + i % 2 * 70;
                ui.cloud(c, cx + 40, cy, 150, 230);
            }
            // 草地
            paint.setColor(Color.rgb(174, 213, 129));
            rect.set(X(-200), Y(760), X(1800), Y(1200));
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(156, 204, 101));
            c.drawRect(0, Y(860), w, h, paint);

            drawClock(c);
            if (state == PLAY) {
                if (qType == SET) drawSetPanel(c);
                else drawChoices(c);
            }
            if (state == PLAY || cardT <= 0) drawOwl(c, 165, 800);
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY && cardT > 0) {
                drawCard(c);
                drawOwl(c, 165, 800);   // 卡片出现时嘟嘟站在卡片旁边陪着
            }
        }

        // ---------- 钟

        private void drawClock(Canvas c) {
            float k = 1, rot = 0;
            if (state == PLAY && phase == RIGHT) k = 1 + 0.08f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f));
            if (state == PLAY && phase == WRONG && phaseT < 0.6f) rot = (float) Math.sin(phaseT * 26) * 6 * (1 - phaseT / 0.6f);
            if (state == PLAY) k *= 0.9f + 0.1f * easeOutBack(clamp01(qT / 0.35f));
            c.save();
            c.translate(X(CX), Y(CY));
            c.rotate(rot);
            c.scale(k * s, k * s);
            // 两个铃铛 + 小脚（统一风格：深色描边 + 上亮下暗 + 小高光）
            for (int sd = -1; sd <= 1; sd += 2) {
                c.save(); c.rotate(32 * sd); rect.set(-62, -R - 66, 62, -R + 20);
                c.drawArc(rect, 180, 180, true, ol);
                paint.setColor(Color.rgb(255, 202, 40)); c.drawArc(rect, 180, 180, true, paint);
                paint.setColor(Color.argb(120, 255, 255, 255)); c.drawCircle(-22, -R - 34, 9, paint);
                c.restore();
                c.save(); c.rotate(-28 * sd); rect.set(-14, R - 10, 14, R + 46);
                c.drawRoundRect(rect, 12, 12, ol);
                paint.setColor(Color.rgb(255, 138, 101)); c.drawRoundRect(rect, 12, 12, paint);
                c.restore();
            }
            // 表盘
            paint.setColor(Color.argb(60, 30, 20, 40));
            c.drawCircle(6, 14, R + 30, paint);
            c.drawCircle(0, 0, R + 26, ol);
            paint.setColor(Color.rgb(255, 138, 101));
            c.drawCircle(0, 0, R + 26, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(rimShade);
            c.drawCircle(0, 0, R + 26, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(-R * 0.62f, -R - 20, -R * 0.12f, -R - 6);
            c.save(); c.rotate(-24); c.drawRoundRect(rect, 8, 8, paint); c.restore();
            c.drawCircle(0, 0, R + 2, ol);
            paint.setColor(Color.rgb(255, 253, 245));
            c.drawCircle(0, 0, R, paint);
            // 五分钟级别：外圈标上 5、10、15……帮忙数分钟
            boolean minuteNums = !baby && step() <= 15 && state != TITLE;
            for (int i = 0; i < 60; i++) {
                double a = i * Math.PI / 30;
                float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
                boolean big = i % 5 == 0;
                paint.setColor(big ? Color.rgb(93, 64, 55) : Color.rgb(188, 170, 164));
                float r0 = big ? R - 26 : R - 14;
                paint.setStrokeWidth(big ? 7 : 3);
                c.drawLine(sx * r0, sy * r0, sx * (R - 4), sy * (R - 4), paint);
            }
            text.setTextSize(58);
            for (int i = 1; i <= 12; i++) {
                double a = i * Math.PI / 6;
                float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
                text.setColor(i % 3 == 0 ? Color.rgb(229, 57, 53) : Color.rgb(69, 90, 100));
                c.drawText(String.valueOf(i), sx * (R - 66), sy * (R - 66) + 21, text);
                if (minuteNums) {
                    text.setTextSize(24);
                    text.setColor(Color.rgb(255, 255, 255));
                    c.drawText(String.valueOf(i * 5 % 60 == 0 ? 60 : i * 5), sx * (R + 13), sy * (R + 13) + 8, text);
                    text.setTextSize(58);
                }
            }
            // 指针：时针跟着分针一起走（真实联动）
            float hp = 1 + 0.1f * handPulse;
            float minAng = shownMin * 6, hourAng = shownMin * 0.5f;
            c.save(); c.rotate(hourAng);
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(-12 + 5, -R * 0.52f + 6, 12 + 5, 26 + 6); c.drawRoundRect(rect, 12, 12, paint);
            rect.set(-13, -R * 0.52f, 13, 26); c.drawRoundRect(rect, 13, 13, ol);
            paint.setColor(Color.rgb(57, 73, 171)); c.drawRoundRect(rect, 13, 13, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(-7, -R * 0.52f + 8, -1, 4); c.drawRoundRect(rect, 3, 3, paint);
            c.restore();
            c.save(); c.rotate(minAng); c.scale(hp, hp);
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(-7 + 5, -R * 0.8f + 6, 7 + 5, 32 + 6); c.drawRoundRect(rect, 7, 7, paint);
            rect.set(-8, -R * 0.8f, 8, 32); c.drawRoundRect(rect, 8, 8, ol);
            paint.setColor(Color.rgb(229, 57, 53)); c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(-4, -R * 0.8f + 8, 0, 4); c.drawRoundRect(rect, 2, 2, paint);
            c.restore();
            c.drawCircle(0, 0, 20, ol);
            paint.setColor(Color.rgb(255, 179, 0));
            c.drawCircle(0, 0, 20, paint);
            paint.setColor(Color.rgb(255, 236, 179));
            c.drawCircle(-5, -5, 7, paint);
            c.restore();
        }

        private void drawSetPanel(Canvas c) {
            float in = easeOutBack(clamp01((qT - 0.1f) / 0.4f));
            float x = PANEL_X, y = 400;
            c.save();
            c.translate(X(x + (1 - in) * 300), Y(y));
            c.scale(s, s);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-170 + 6, -230 + 10, 170 + 6, 230 + 10);
            c.drawRoundRect(rect, 40, 40, paint);
            rect.set(-170, -230, 170, 230);
            c.drawRoundRect(rect, 40, 40, ol);
            paint.setColor(Color.WHITE);
            c.drawRoundRect(rect, 40, 40, paint);
            float bob = (float) Math.sin(time * 3) * 6;
            if (routine >= 0) {
                text.setTextSize(120);
                text.setColor(Color.WHITE);
                c.drawText(RT_ICON[routine], 0, -90 + bob, text);
                text.setTextSize(44);
                text.setColor(Color.rgb(94, 53, 177));
                c.drawText(RT_NAME[routine], 0, -10, text);
            } else {
                text.setTextSize(110);
                c.drawText("⏰", 0, -70 + bob, text);
            }
            boolean show = phase != WRONG || phaseT < 0.6f;
            float k = phase == RIGHT ? 1 + 0.15f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f)) : 1;
            if (phase == WRONG && phaseT > 0.6f) k = 1 + 0.06f * (float) Math.sin(phaseT * 7);
            c.save(); c.scale(k, k, 0, 90);
            paint.setColor(phase == RIGHT ? Color.rgb(129, 199, 132) : phase == WRONG && !show ? Color.rgb(255, 224, 130) : Color.rgb(237, 231, 246));
            rect.set(-140, 34, 140, 150);
            c.drawRoundRect(rect, 28, 28, paint);
            text.setTextSize(96);
            text.setColor(phase == RIGHT ? Color.WHITE : Color.rgb(69, 39, 160));
            c.drawText(fmt(target), 0, 126, text);
            c.restore();
            text.setTextSize(34);
            text.setColor(Color.rgb(121, 134, 203));
            c.drawText(say(target), 0, 200, text);
            c.restore();
            // 操作提示（图标为主）
            if (phase == ASK) {
                float a = 0.65f + 0.35f * (float) Math.sin(time * 3);
                text.setTextSize(34 * s);
                text.setColor(Color.argb((int) (255 * a), 69, 39, 160));
                String hint = step() >= 60 ? "◀ ▶ 🕐　　OK ✓" : "◀ ▶ 分针　▲ ▼ 时针　OK ✓";
                c.drawText(hint, X(CX), Y(CHOICE_Y + 22), text);
            }
        }

        private void drawChoices(Canvas c) {
            for (int i = 0; i < nOpt; i++) {
                float x = choiceX(i);
                float in = easeOutBack(clamp01((qT - 0.3f - i * 0.08f) / 0.35f));
                if (in <= 0) continue;
                float near = Math.max(0, 1 - Math.abs(i - selShown));
                float k = in * (1 + 0.1f * near);
                float rot = 0, a = 1;
                boolean isAns = opts[i] == target;
                if (phase == WRONG && i == wrongIdx && phaseT < 0.7f) rot = (float) Math.sin(phaseT * 28) * 10 * (1 - phaseT / 0.7f);
                if (phase == RIGHT) {
                    if (isAns) k *= 1 + 0.15f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f));
                    else a = 1 - easeInCubic(clamp01(phaseT / 0.4f)) * 0.7f;
                }
                if (phase == WRONG && phaseT > 0.6f && !isAns) a = 1 - 0.6f * easeOutCubic(clamp01((phaseT - 0.6f) / 0.4f));
                int al = (int) (255 * a);
                c.save();
                c.translate(X(x), Y(CHOICE_Y));
                c.rotate(rot);
                c.scale(k * s, k * s);
                if ((phase == WRONG && phaseT > 0.6f || phase == RIGHT) && isAns) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(Color.argb((int) (al * (0.4f + 0.3f * g)), 255, 241, 118));
                    rect.set(-132 - 8 * g, -64 - 8 * g, 132 + 8 * g, 64 + 8 * g);
                    c.drawRoundRect(rect, 64, 64, paint);
                }
                paint.setColor(Color.argb((int) (al * 0.3f), 0, 0, 0));
                rect.set(-114, -44, 122, 64);
                c.drawRoundRect(rect, 52, 52, paint);
                rect.set(-118, -54, 118, 54);
                ol.setAlpha(al);
                c.drawRoundRect(rect, 54, 54, ol);
                ol.setAlpha(255);
                paint.setColor((BUBBLE[i % 4] & 0x00FFFFFF) | (al << 24));
                c.drawRoundRect(rect, 54, 54, paint);
                paint.setColor(Color.argb((int) (al * 0.22f), 40, 20, 40));
                rect.set(-118, 10, 118, 54);
                c.save(); c.clipRect(rect); rect.set(-118, -54, 118, 54); c.drawRoundRect(rect, 54, 54, paint); c.restore();
                paint.setColor(Color.argb((int) (al * 0.35f), 255, 255, 255));
                rect.set(-96, -42, -40, -24);
                c.drawRoundRect(rect, 9, 9, paint);
                if (near > 0.5f && phase == ASK) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(8);
                    paint.setColor(Color.argb((int) (al * (0.75f + 0.25f * Math.sin(time * 6))), 255, 255, 255));
                    rect.set(-126, -62, 126, 62);
                    c.drawRoundRect(rect, 62, 62, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                text.setTextSize(70);
                text.setColor(Color.argb(al, 255, 255, 255));
                c.drawText(fmt(opts[i]), 0, 25, text);
                c.restore();
            }
            // 作息小图：认一认题也配上
            if (routine >= 0) {
                float in = easeOutBack(clamp01((qT - 0.1f) / 0.4f));
                c.save();
                c.translate(X(PANEL_X), Y(380));
                c.scale(in * s, in * s);
                rect.set(-150, -150, 150, 150);
                c.drawRoundRect(rect, 40, 40, ol);
                paint.setColor(Color.WHITE);
                c.drawRoundRect(rect, 40, 40, paint);
                text.setTextSize(130);
                text.setColor(Color.WHITE);
                c.drawText(RT_ICON[routine], 0, 10 + (float) Math.sin(time * 3) * 6, text);
                text.setTextSize(46);
                text.setColor(Color.rgb(94, 53, 177));
                c.drawText(RT_NAME[routine], 0, 110, text);
                c.restore();
            }
            if (phase == ASK) {
                float x = CX + 60 + (selShown - (nOpt - 1) / 2f) * (nOpt == 3 ? 290 : 265);
                float bob = (float) Math.sin(time * 5) * 5;
                paint.setColor(Color.argb(230, 94, 53, 177));
                path.reset();
                path.moveTo(X(x), Y(CHOICE_Y - 78 - bob));
                path.lineTo(X(x - 20), Y(CHOICE_Y - 108 - bob));
                path.lineTo(X(x + 20), Y(CHOICE_Y - 108 - bob));
                path.close();
                c.drawPath(path, paint);
            }
        }

        // ---------- 吉祥物：猫头鹰“嘟嘟”（共享角色库 Critter）

        private void drawOwl(Canvas c, float x, float feet) {
            owl.draw(c, X(x), Y(feet), 250 * s);
            if (sayT < sayDur && say.length() > 0 && state == PLAY) {
                float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
                text.setTextSize(36 * s);
                float tw = text.measureText(say) / s + 50;
                float bx = Math.max(20 + tw / 2, x + 30), by = feet - 330;
                c.save();
                c.scale(k, k, X(x), Y(by + 40));
                rect.set(X(bx - tw / 2), Y(by - 34), X(bx + tw / 2), Y(by + 34));
                ui.p.setColor(Toon.OUTLINE);
                float o = 3.5f * s;
                RectF r2 = ui.rf;
                r2.set(rect.left - o, rect.top - o, rect.right + o, rect.bottom + o);
                c.drawRoundRect(r2, 30 * s + o, 30 * s + o, ui.p);
                path.reset(); path.moveTo(X(x - 10), Y(by + 30)); path.lineTo(X(x + 24), Y(by + 30)); path.lineTo(X(x), Y(by + 60)); path.close();
                ol.setStrokeWidth(7 * s);
                c.drawPath(path, ol);
                ol.setStrokeWidth(10);
                paint.setColor(Color.WHITE);
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                c.drawPath(path, paint);
                text.setColor(Color.rgb(93, 64, 55));
                c.drawText(say, X(bx), Y(by + 13), text);
                c.restore();
            }
        }

        // ---------- HUD（共享界面库：固定宽度胶囊，数字变化不晃）

        private void drawHud(Canvas c) {
            float cy = 52;
            if (state != TITLE) {
                ui.pill(c, 30, 20, 250, "⏰", "第 " + (level + 1) + " 关", Color.rgb(255, 138, 101), 0);
                float dx = 44, start = 800 - (perRound - 1) * dx / 2;
                for (int i = 0; i < perRound; i++) {
                    boolean done = i < qIndex || (i == qIndex && phase != ASK);
                    boolean curr = i == qIndex && state == PLAY && phase == ASK;
                    float r = curr ? 13 + 2 * (float) Math.sin(time * 6) : 10;
                    ui.p.setColor(Toon.OUTLINE);
                    c.drawCircle(X(start + i * dx), Y(cy), r * s + 3.5f * s, ui.p);
                    paint.setColor(done ? Color.rgb(255, 179, 0) : curr ? Color.rgb(94, 53, 177) : Color.rgb(197, 202, 233));
                    c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
                }
            }
            ui.pill(c, W - 30 - 200, 20, 200, "⭐", String.valueOf(Math.round(shownStars)), Color.rgb(255, 159, 67), starPulse);
            if (baby) ui.pill(c, 30, state != TITLE ? 98 : 20, 280, "👶", "宝宝模式", Color.rgb(126, 140, 224), 0);
        }

        // ---------- 卡片（共享界面库）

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
                ui.panel(c, x - 115, cy - 105, x + 115, cy + 105, 30, locked ? Color.rgb(144, 164, 174) : Color.rgb(255, 138, 101));
                if (Math.abs(d) < 0.5f && !locked) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6 * s);
                    paint.setColor(Color.WHITE);
                    rect.set(X(x - 105), Y(cy - 95), X(x + 105), Y(cy + 95));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                if (a < 255) {   // 两边的关卡淡一点
                    paint.setColor(Color.argb(255 - a, 255, 255, 255));
                    rect.set(X(x - 120), Y(cy - 110), X(x + 120), Y(cy + 110));
                    c.drawRoundRect(rect, 32 * s, 32 * s, paint);
                }
                text.setColor(Color.argb(a, 255, 255, 255));
                if (locked) {
                    text.setTextSize(70 * s);
                    c.drawText("🔒", X(x), Y(cy + 20), text);
                } else {
                    String ic = baby ? BABY_ICON[i] : LV_ICON[i];
                    ui.label(c, ic, x, cy - 14, 58, Color.argb(a, 255, 255, 255), Color.argb(a, 191, 54, 12), Paint.Align.CENTER);
                    ui.label(c, baby ? BABY_NAME[i] : LV_NAME[i], x, cy + 38, 30, Color.argb(a, 255, 255, 255), Color.argb(a, 191, 54, 12), Paint.Align.CENTER);
                    for (int st = 0; st < 3; st++) ui.star(c, x - 44 + st * 44, cy + 76, 17, st < lvStars[i], 0);
                }
                c.restore();
            }
            c.restore();
            text.setTextSize(56 * scale * s);
            text.setColor(selLevel > 0 ? Ui.INK : Color.argb(50, 59, 42, 47));
            c.drawText("◀", X(370 - (lvNudge < 0 ? -lvNudge * 10 : 0)), Y(cy + 20), text);
            text.setColor(selLevel < unlocked ? Ui.INK : Color.argb(50, 59, 42, 47));
            c.drawText("▶", X(1230 + (lvNudge > 0 ? lvNudge * 10 : 0)), Y(cy + 20), text);
        }

        private void drawCard(Canvas c) {
            String music = "▲ " + (musicOn ? "🎵" : "🔇"), sound = "▼ " + (soundOn ? "🔊" : "🔈");
            float pulse = 0.6f + 0.4f * (float) Math.sin(time * 4);
            if (state == TITLE) {
                ui.beginCard(c, cardT, 1000, 700, Color.rgb(255, 138, 101));
                ui.title(c, "认识时钟", 800, 205, 74, Color.rgb(255, 112, 67));
                drawLevelPicker(c, 365, 1);
                String info = "⭐ " + totalStars + "　　🎁 " + stickers + "　　📅 " + streak + " 天";
                ui.center(c, info, 800, 548, 36, Color.rgb(109, 90, 99));
                drawStickerStrip(c, 605);
                ui.button(c, 800, 690, 300, 76, "OK 开始", Color.rgb(76, 175, 80), pulse);
                ui.hints(c, 762, music, sound, "返回 退出");
                ui.endCard(c);
            } else if (state == PAUSE) {
                ui.beginCard(c, cardT, 900, 560, Color.rgb(66, 165, 245));
                ui.title(c, "休息一下", 800, 280, 74, Color.rgb(66, 165, 245));
                ui.button(c, 800, 400, 320, 86, "OK 继续", Color.rgb(76, 175, 80), pulse);
                ui.center(c, "◀ 🔄 重新来", 800, 510, 38, Color.rgb(109, 90, 99));
                ui.hints(c, 615, music, sound, "返回 退出");
                ui.endCard(c);
            } else {
                ui.beginCard(c, cardT, 1000, 700, Color.rgb(255, 159, 67));
                String title = earned == 3 ? "太棒啦！" : earned == 2 ? "真不错！" : "完成啦！";
                float tk = easeOutBack(clamp01(overT / 0.4f));
                c.save(); c.scale(tk, tk, X(800), Y(190));
                ui.title(c, title, 800, 205, 70, Color.rgb(255, 112, 67));
                c.restore();
                ui.stars(c, 800, 290, earned, 3, overT - 0.2f);
                float sk = easeOutBack(clamp01((overT - 0.6f - earned * 0.28f - 0.2f) / 0.4f));
                if (sk > 0 && earnedSticker != null) {
                    float wig = (float) Math.sin(overT * 3) * 6;
                    c.save(); c.rotate(wig, X(800), Y(415)); c.scale(sk, sk, X(800), Y(415));
                    ui.p.setColor(Toon.OUTLINE);
                    c.drawCircle(X(800), Y(415), 62 * s, ui.p);
                    paint.setColor(Color.rgb(255, 248, 225));
                    c.drawCircle(X(800), Y(415), 58 * s, paint);
                    text.setTextSize(80 * s);
                    text.setColor(Color.WHITE);
                    c.drawText(earnedSticker, X(800), Y(443), text);
                    c.restore();
                    int al = (int) (255 * clamp01(sk));
                    ui.center(c, newDay && streak > 1 ? "🎁 新贴纸！　📅 连续 " + streak + " 天" : "🎁 新贴纸！",
                            800, 512, 30, Color.argb(al, 109, 90, 99));
                }
                drawLevelPicker(c, 612, 0.6f);
                ui.button(c, 800, 710, 280, 66, "OK 开始", Color.rgb(76, 175, 80), pulse);
                ui.hints(c, 772, music, sound);
                ui.endCard(c);
            }
        }

        private void drawStickerStrip(Canvas c, float cy) {
            int n = Math.min(stickers, 10);
            if (n == 0) {
                ui.center(c, "🎁 过关送贴纸", 800, cy + 10, 30, Color.rgb(161, 136, 127));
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
    }
}
