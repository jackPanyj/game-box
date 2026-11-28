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

import java.util.ArrayList;
import java.util.Iterator;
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

        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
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
        private Shader sky;
        private int shaderH = -1;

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
            bits.clear(); pops.clear();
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
                say(PRAISE[random.nextInt(PRAISE.length)], 1.3f);
                sparks(CX, CY - 40, 18, Color.rgb(255, 235, 59));
                pop(CX, CY - R - 10, say(target), Color.rgb(255, 241, 118), 56);
            } else {
                phase = WRONG; wrongIdx = idx; mistakes++;
                sound(Sfx.OOPS);
                oopsT = 0;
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
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; if (b.life <= 0) it.remove();
            }
            cardT = Math.min(1, cardT + dt / 0.4f);
            overT += dt;
            happyT += dt; oopsT += dt; sayT += dt;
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
                while (starsSounded < earned && overT > 0.55f + starsSounded * 0.28f) { starsSounded++; sound(Sfx.STAR); }
                float st = 0.6f + earned * 0.28f + 0.2f;
                if (earned > 0 && overT > st && overT - dt <= st) sound(Sfx.STICKER);
            }
            if (state != PLAY) return;
            qT += dt; phaseT += dt;
            if (phase == WRONG && qType == SET && phaseT > 0.6f && phaseT - dt <= 0.6f) setMin = nearest(target, shownMin);   // 摇完再把指针拨到正确位置
            if (phase == RIGHT && phaseT > 1.3f) nextQuestion();
            else if (phase == WRONG && phaseT > 3.0f) nextQuestion();
        }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 200; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 200 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 2 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.2f; pops.add(p);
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

        private float choiceX(int i) { float gap = nOpt == 3 ? 290 : 265; return CX + 60 + (i - (nOpt - 1) / 2f) * gap; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, h, Color.rgb(129, 212, 250), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 云
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 450 + time * (12 + i * 4)) % 2000) - 200, cy = 120 + i % 2 * 70;
                c.drawCircle(X(cx), Y(cy), 30 * s, paint);
                c.drawCircle(X(cx + 36), Y(cy - 14), 40 * s, paint);
                c.drawCircle(X(cx + 78), Y(cy), 30 * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 78), Y(cy + 30));
                c.drawRect(rect, paint);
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
            for (Bit b : bits) {
                int a = (int) (255 * clamp01(b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(30 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 8 * s * (0.4f + 0.6f * b.life / b.max), paint);
                }
            }
            drawOwl(c, 165, 800);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(clamp01(p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb(a / 2, 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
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
            // 两个铃铛 + 小脚
            paint.setColor(Color.rgb(255, 202, 40));
            c.save(); c.rotate(-32); rect.set(-62, -R - 66, 62, -R + 20); c.drawArc(rect, 180, 180, true, paint); c.restore();
            c.save(); c.rotate(32); rect.set(-62, -R - 66, 62, -R + 20); c.drawArc(rect, 180, 180, true, paint); c.restore();
            paint.setColor(Color.rgb(255, 138, 101));
            c.save(); c.rotate(28); rect.set(-14, R - 10, 14, R + 46); c.drawRoundRect(rect, 12, 12, paint); c.restore();
            c.save(); c.rotate(-28); rect.set(-14, R - 10, 14, R + 46); c.drawRoundRect(rect, 12, 12, paint); c.restore();
            // 表盘
            paint.setColor(Color.argb(60, 0, 0, 0));
            c.drawCircle(6, 10, R + 26, paint);
            paint.setColor(Color.rgb(255, 138, 101));
            c.drawCircle(0, 0, R + 26, paint);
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
            paint.setColor(Color.rgb(57, 73, 171));
            rect.set(-13, -R * 0.52f, 13, 26); c.drawRoundRect(rect, 13, 13, paint);
            c.restore();
            c.save(); c.rotate(minAng); c.scale(hp, hp);
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(-7 + 5, -R * 0.8f + 6, 7 + 5, 32 + 6); c.drawRoundRect(rect, 7, 7, paint);
            paint.setColor(Color.rgb(229, 57, 53));
            rect.set(-8, -R * 0.8f, 8, 32); c.drawRoundRect(rect, 8, 8, paint);
            c.restore();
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
            paint.setColor(Color.WHITE);
            rect.set(-170, -230, 170, 230);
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
                rect.set(-114, -48, 122, 58);
                c.drawRoundRect(rect, 52, 52, paint);
                paint.setColor((BUBBLE[i % 4] & 0x00FFFFFF) | (al << 24));
                rect.set(-118, -54, 118, 54);
                c.drawRoundRect(rect, 54, 54, paint);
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
                paint.setColor(Color.WHITE);
                rect.set(-150, -150, 150, 150);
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

        // ---------- 吉祥物：猫头鹰“嘟嘟”

        private void drawOwl(Canvas c, float x, float feet) {
            float jump = 0, tilt = (float) Math.sin(time * 1.6f) * 3, sq = 1;
            if (happyT < 0.7f) {
                float t = happyT / 0.7f;
                jump = (float) Math.sin(Math.PI * t) * 70;
                sq = 1 + 0.08f * (float) Math.sin(Math.PI * 2 * t);
            }
            boolean oops = oopsT < 1.6f;
            if (oops) tilt = -14 * easeOutCubic(clamp01(oopsT / 0.3f)) * (1 - easeInOutCubic(clamp01((oopsT - 1.1f) / 0.5f)));
            float breathe = (float) Math.sin(time * 2.4f) * 0.02f;
            c.save();
            c.translate(X(x), Y(feet - jump));
            c.scale(s / sq * (1 - breathe), s * sq * (1 + breathe));
            paint.setColor(Color.argb((int) (70 - jump * 0.5f), 0, 0, 0));
            rect.set(-80 + jump * 0.3f, -12, 80 - jump * 0.3f, 14);
            c.drawOval(rect, paint);
            c.rotate(tilt, 0, -100);
            // 脚
            paint.setColor(Color.rgb(255, 167, 38));
            rect.set(-46, -16, -14, 4); c.drawRoundRect(rect, 10, 10, paint);
            rect.set(14, -16, 46, 4); c.drawRoundRect(rect, 10, 10, paint);
            // 身体
            paint.setColor(Color.rgb(141, 110, 99));
            rect.set(-86, -230, 86, -8); c.drawOval(rect, paint);
            // 耳朵
            path.reset(); path.moveTo(-76, -190); path.lineTo(-70, -262); path.lineTo(-30, -214); path.close(); c.drawPath(path, paint);
            path.reset(); path.moveTo(76, -190); path.lineTo(70, -262); path.lineTo(30, -214); path.close(); c.drawPath(path, paint);
            paint.setColor(Color.rgb(215, 204, 200));
            rect.set(-56, -130, 56, -16); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(188, 170, 164));
            for (int i = 0; i < 3; i++) { rect.set(-30 + i * 22, -96 + i % 2 * 18, -14 + i * 22, -84 + i % 2 * 18); c.drawArc(rect, 0, 180, true, paint); }
            // 翅膀（开心时扇一扇）
            float flap = happyT < 0.9f ? 40 * (float) Math.sin(Math.PI * 3 * clamp01(happyT / 0.9f)) : (float) Math.sin(time * 2) * 4;
            paint.setColor(Color.rgb(109, 76, 65));
            c.save(); c.rotate(flap, -76, -150); rect.set(-108, -160, -60, -50); c.drawOval(rect, paint); c.restore();
            c.save(); c.rotate(-flap, 76, -150); rect.set(60, -160, 108, -50); c.drawOval(rect, paint); c.restore();
            // 眼睛
            paint.setColor(Color.rgb(255, 224, 178));
            c.drawCircle(-36, -170, 38, paint);
            c.drawCircle(36, -170, 38, paint);
            boolean blink = (time % 4.2f) < 0.13f;
            if (happyT < 1.0f) {
                paint.setColor(Color.rgb(62, 39, 35));
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7); paint.setStrokeCap(Paint.Cap.ROUND);
                rect.set(-54, -182, -18, -156); c.drawArc(rect, 200, 140, false, paint);
                rect.set(18, -182, 54, -156); c.drawArc(rect, 200, 140, false, paint);
                paint.setStyle(Paint.Style.FILL); paint.setStrokeCap(Paint.Cap.BUTT);
            } else if (blink) {
                paint.setColor(Color.rgb(62, 39, 35));
                c.drawRect(-52, -172, -20, -166, paint);
                c.drawRect(20, -172, 52, -166, paint);
            } else {
                float look = oops ? -4 : (float) Math.sin(time * 0.8f) * 4;
                paint.setColor(Color.WHITE);
                c.drawCircle(-36, -170, 26, paint);
                c.drawCircle(36, -170, 26, paint);
                paint.setColor(Color.rgb(62, 39, 35));
                float pr = oops ? 11 : 15;
                c.drawCircle(-34 + look, -168, pr, paint);
                c.drawCircle(38 + look, -168, pr, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(-29 + look, -174, 5, paint);
                c.drawCircle(43 + look, -174, 5, paint);
            }
            // 嘴
            paint.setColor(Color.rgb(255, 167, 38));
            path.reset(); path.moveTo(-12, -142); path.lineTo(12, -142); path.lineTo(0, oops ? -116 : -122); path.close();
            c.drawPath(path, paint);
            c.restore();
            if (sayT < sayDur && say.length() > 0 && state == PLAY) {
                float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
                text.setTextSize(36 * s);
                float tw = text.measureText(say) / s + 50;
                float bx = Math.max(20 + tw / 2, x + 30), by = feet - 340 - jump * 0.3f;
                c.save();
                c.scale(k, k, X(x), Y(by + 40));
                paint.setColor(Color.argb(240, 255, 255, 255));
                rect.set(X(bx - tw / 2), Y(by - 34), X(bx + tw / 2), Y(by + 34));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                path.reset(); path.moveTo(X(x - 10), Y(by + 30)); path.lineTo(X(x + 24), Y(by + 30)); path.lineTo(X(x), Y(by + 60)); path.close();
                c.drawPath(path, paint);
                text.setColor(Color.rgb(93, 64, 55));
                c.drawText(say, X(bx), Y(by + 13), text);
                c.restore();
            }
        }

        // ---------- HUD

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float fixedW) {
            text.setTextSize(size * s);
            float pw = fixedW > 0 ? fixedW : text.measureText(str) / s + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            paint.setColor(Color.argb(110, 40, 53, 147));
            rect.set(X(cx - pw / 2), Y(cy - ph / 2), X(cx + pw / 2), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
            text.setColor(fg);
            if (fixedW > 0) {   // 固定宽度：文字靠左，位数变化时不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, X(cx - pw / 2 + size * 0.7f), Y(cy + size * 0.36f), text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, X(cx), Y(cy + size * 0.36f), text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s + size * 1.4f; }

        private void drawHud(Canvas c) {
            float size = 34, cy = 52, left = 40;
            if (state != TITLE) {
                String a = "⏰ 第 " + (level + 1) + " 关";
                float wa = pw("⏰ 第 88 关", size);
                pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1, wa);
                float dx = 44, start = 800 - (perRound - 1) * dx / 2;
                for (int i = 0; i < perRound; i++) {
                    boolean done = i < qIndex || (i == qIndex && phase != ASK);
                    boolean curr = i == qIndex && state == PLAY && phase == ASK;
                    float r = curr ? 13 + 2 * (float) Math.sin(time * 6) : 10;
                    paint.setColor(done ? Color.rgb(255, 179, 0) : curr ? Color.rgb(94, 53, 177) : Color.argb(90, 63, 81, 181));
                    c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
                }
            }
            String b = "⭐ " + Math.round(shownStars);
            float wb = pw("⭐ 888", size);
            pill(c, W - 40 - wb / 2, cy, b, size, Color.rgb(255, 224, 130), 1 + 0.08f * (float) Math.sin(starPulse * Math.PI), wb);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size * 0.85f);
                pill(c, left + wbb / 2, cy + 68, bs, size * 0.85f, Color.rgb(255, 205, 210), 1, wbb);
            }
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
                paint.setColor(locked ? Color.argb(a, 120, 144, 156) : Color.argb(a, 255, 138, 101));
                rect.set(X(x - 115), Y(cy - 105), X(x + 115), Y(cy + 105));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                if (Math.abs(d) < 0.5f && !locked) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6 * s);
                    paint.setColor(Color.argb(a, 255, 255, 255));
                    c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                text.setColor(Color.argb(a, 255, 255, 255));
                if (locked) {
                    text.setTextSize(70 * s);
                    c.drawText("🔒", X(x), Y(cy + 20), text);
                } else {
                    String ic = baby ? BABY_ICON[i] : LV_ICON[i];
                    text.setTextSize(58 * s);
                    c.drawText(ic, X(x), Y(cy - 14), text);
                    text.setTextSize(30 * s);
                    c.drawText(baby ? BABY_NAME[i] : LV_NAME[i], X(x), Y(cy + 38), text);
                    for (int st = 0; st < 3; st++)
                        drawStar(c, x - 44 + st * 44, cy + 78, 17, st < lvStars[i] ? Color.argb(a, 255, 241, 118) : Color.argb(a / 2, 255, 255, 255));
                }
                c.restore();
            }
            c.restore();
            text.setTextSize(56 * scale * s);
            text.setColor(selLevel > 0 ? Color.WHITE : Color.argb(60, 255, 255, 255));
            c.drawText("◀", X(360 - (lvNudge < 0 ? -lvNudge * 10 : 0)), Y(cy + 20), text);
            text.setColor(selLevel < unlocked ? Color.WHITE : Color.argb(60, 255, 255, 255));
            c.drawText("▶", X(1240 + (lvNudge > 0 ? lvNudge * 10 : 0)), Y(cy + 20), text);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            c.save();
            c.translate(0, (1 - e) * 110 * s);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(800), Y(450));
            paint.setColor(Color.argb(244, 48, 63, 159));
            rect.set(X(300), Y(110), X(1300), Y(790));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            text.setTextAlign(Paint.Align.CENTER);
            String toggles = "▲ " + (musicOn ? "🎵" : "🔇") + "　　▼ " + (soundOn ? "🔊" : "🔈");
            if (state == TITLE) {
                text.setColor(Color.rgb(255, 224, 130));
                text.setTextSize(74 * s);
                c.drawText("认识时钟", X(800), Y(205), text);
                drawLevelPicker(c, 370, 1);
                String info = "⭐ " + totalStars + "　　🎁 " + stickers + "　　📅 " + streak + " 天";
                text.setTextSize(36 * s);
                text.setColor(Color.WHITE);
                c.drawText(info, X(800), Y(552), text);
                drawStickerStrip(c, 615);
                text.setTextSize(30 * s);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText(toggles, X(800), Y(690), text);
                text.setTextSize(44 * s);
                text.setColor(Color.WHITE);
                float k = 1 + 0.05f * (float) Math.sin(time * 4);
                c.save(); c.scale(k, k, X(800), Y(745));
                c.drawText("OK ▶ 开始", X(800), Y(760), text);
                c.restore();
            } else if (state == PAUSE) {
                text.setColor(Color.rgb(255, 224, 130));
                text.setTextSize(74 * s);
                c.drawText("休息一下", X(800), Y(240), text);
                text.setTextSize(46 * s);
                text.setColor(Color.WHITE);
                c.drawText("OK ▶ 继续", X(800), Y(380), text);
                text.setTextSize(38 * s);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("◀ 🔄 重新来", X(800), Y(470), text);
                c.drawText("返回 🚪 退出", X(800), Y(545), text);
                text.setTextSize(30 * s);
                c.drawText(toggles, X(800), Y(690), text);
            } else {
                String title = earned == 3 ? "太棒啦！" : earned == 2 ? "真不错！" : "完成啦！";
                float tk = easeOutBack(clamp01(overT / 0.4f));
                c.save(); c.scale(tk, tk, X(800), Y(190));
                text.setColor(Color.rgb(255, 224, 130));
                text.setTextSize(70 * s);
                c.drawText(title, X(800), Y(210), text);
                c.restore();
                for (int i = 0; i < 3; i++) {
                    float sx = 800 + (i - 1) * 140, sy = 310 - (i == 1 ? 18 : 0);
                    drawStar(c, sx, sy, 58, Color.argb(70, 255, 255, 255));
                    float k = easeOutBack(clamp01((overT - 0.55f - i * 0.28f) / 0.35f));
                    if (i < earned && k > 0) {
                        c.save(); c.rotate((1 - k) * 90, X(sx), Y(sy)); c.scale(k, k, X(sx), Y(sy));
                        drawStar(c, sx, sy, 58, Color.rgb(255, 213, 79));
                        c.restore();
                    }
                }
                float sk = easeOutBack(clamp01((overT - 0.6f - earned * 0.28f - 0.2f) / 0.4f));
                if (sk > 0 && earnedSticker != null) {
                    float wig = (float) Math.sin(overT * 3) * 6;
                    c.save(); c.rotate(wig, X(800), Y(440)); c.scale(sk, sk, X(800), Y(440));
                    paint.setColor(Color.rgb(255, 248, 225));
                    c.drawCircle(X(800), Y(440), 66 * s, paint);
                    text.setTextSize(84 * s);
                    c.drawText(earnedSticker, X(800), Y(470), text);
                    c.restore();
                    text.setTextSize(30 * s);
                    text.setColor(Color.argb((int) (255 * clamp01(sk)), 255, 255, 255));
                    c.drawText(newDay && streak > 1 ? "🎁 新贴纸！　📅 连续 " + streak + " 天" : "🎁 新贴纸！", X(800), Y(540), text);
                }
                drawLevelPicker(c, 640, 0.62f);
                text.setTextSize(26 * s);
                text.setColor(Color.argb(190, 255, 255, 255));
                c.drawText(toggles, X(560), Y(765), text);
                text.setTextSize(36 * s);
                text.setColor(Color.WHITE);
                c.drawText("OK ▶ 开始", X(1060), Y(768), text);
            }
            c.restore();
        }

        private void drawStickerStrip(Canvas c, float cy) {
            int n = Math.min(stickers, 10);
            if (n == 0) {
                text.setTextSize(30 * s);
                text.setColor(Color.argb(160, 255, 255, 255));
                c.drawText("🎁 过关送贴纸", X(800), Y(cy + 10), text);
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
