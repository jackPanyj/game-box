package com.jack.tvmath;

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
 * 口算小达人：小机器人“算算”陪着做口算。每关 10 题，答对一题小火箭往月亮爬一格。
 * 关卡：数点点 → 5 以内加法 → 10 以内加减 → 20 以内加减 → 乘法口诀 → 除法。
 * ◀ ▶ 选答案泡泡，OK 确定；后面的关用一排数字键盘（◀ ▶ 选键，OK 按下），遥控器上的数字键也能直接输入。
 * 答错了泡泡轻轻摇一摇，然后把正确答案亮出来，不扣分不结束；每关按错几次给 1～3 颗星，过关送一张贴纸，记录每天连续练习的天数。
 * 宝宝模式：只有数水果和 5 以内的水果加法，每关 6 题，一直带图。
 */
public class MathActivity extends Activity {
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
        private static final int ASK = 0, RIGHT = 1, WRONG = 2, FLY = 3;
        private static final int DOTS = 0, ADD = 1, SUB = 2, MUL = 3, DIV = 4;
        private static final float EXPR_X = 820, EXPR_Y = 200, CHOICE_Y = 715;
        private static final float ROCKET_X = 1465, ROCKET_BOTTOM = 770, ROCKET_TOP = 215;

        private static final String[] LV_ICON = {"●●●", "●●●●●", "1+2", "3+4", "5−2", "8+7", "15−6", "±", "2×5", "6×7", "12÷3", "×÷"};
        private static final String[] BABY_ICON = {"🍎", "🍎+🍎", "🍓+🍓"};
        private static final String[] FRUIT = {"🍎", "🍓", "🍊", "🍌", "🍇", "🍒", "🍉"};
        private static final String[] STICKERS = {"🐶", "🐱", "🐼", "🐨", "🐯", "🐰", "🐻", "🐸", "🐵", "🐧", "🐤", "🐙",
                "🐳", "🐬", "🐠", "🌸", "🌻", "🍓", "🍉", "🍦", "🎈", "🌈", "🚗", "⛵"};
        private static final String[] PRAISE = {"真棒！", "答对啦！", "好厉害！", "太聪明了！", "就是它！"};
        private static final String[] PAD = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "✓"};
        private static final int[] BUBBLE = {
                Color.rgb(255, 112, 67), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};
        private static final int DOT_A = Color.rgb(255, 138, 101), DOT_B = Color.rgb(100, 181, 246);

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

        // 宝宝模式：只有 3 关（数水果、3 以内加、5 以内加），每关 6 题，一直带水果图，进度单独存
        private final boolean baby = KidCare.baby();
        private final String suffix = baby ? "_baby" : "";
        private final int levelCount = baby ? BABY_ICON.length : LV_ICON.length;
        private final int perRound = baby ? 6 : 10;

        private int state = TITLE, level, selLevel, unlocked, stickers, streak, totalStars;
        private final int[] lvStars = new int[12];
        private long lastDay;

        // 当前题目
        private int qType, qa, qb, ans, nOpt, lastKey = -1;
        private final int[] opts = new int[4];
        private boolean pad, helper;
        private String fruit = FRUIT[0], typed = "", praise = "";
        private int phase, sel, padSel, qIndex, mistakes, correct, wrongIdx, earned, starsSounded;
        private String earnedSticker;
        private boolean newDay;

        // 动画
        private float time, qT, phaseT, cardT, overT, selShown, padShown, rocketShown, lvShown, lvNudge, starPulse;
        private float happyT = 9, oopsT = 9, sayT = 9, shownStars;
        private String say = "";
        private Shader sky;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("math", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(levelCount - 1, prefs.getInt("unlock" + suffix, 0));
            for (int i = 0; i < levelCount; i++) lvStars[i] = prefs.getInt("stars" + suffix + "_" + i, 0);
            stickers = prefs.getInt("stickers", 0);
            streak = prefs.getInt("streak", 0);
            lastDay = prefs.getLong("lastDay", 0);
            if (today() - lastDay > 1) streak = 0;   // 断了一天：连续天数从下次过关重新算
            countStars();
            selLevel = unlocked;
            lvShown = selLevel;
            shownStars = totalStars;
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

        // ------------------------------------------------------------ 流程

        private void startLevel(int lv) {
            level = lv;
            qIndex = 0; mistakes = 0; correct = 0; rocketShown = 0;
            bits.clear(); pops.clear();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            say(baby ? "一起数一数！" : "加油！", 2.2f);
            makeQuestion();
        }

        private void makeQuestion() {
            int key;
            int guard = 0;
            do {
                generate();
                key = qType * 10000 + qa * 100 + qb;
            } while (key == lastKey && ++guard < 20);
            lastKey = key;
            makeOptions();
            phase = ASK; qT = 0; phaseT = 0; typed = "";
            sel = nOpt / 2; selShown = sel;
            padSel = 1; padShown = padSel;
            fruit = FRUIT[random.nextInt(FRUIT.length)];
        }

        private int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

        private void generate() {
            pad = false; helper = true;
            if (baby) {
                switch (level) {
                    case 0: qType = DOTS; qa = rnd(1, 5); qb = 0; ans = qa; break;
                    case 1: qType = ADD; qa = rnd(1, 2); qb = rnd(1, 3 - qa); ans = qa + qb; break;
                    default: qType = ADD; qa = rnd(1, 4); qb = rnd(1, 5 - qa); ans = qa + qb; break;
                }
                nOpt = 3;
                return;
            }
            nOpt = 4;
            switch (level) {
                case 0: qType = DOTS; qa = rnd(1, 5); ans = qa; nOpt = 3; break;
                case 1: qType = DOTS; qa = rnd(4, 10); ans = qa; break;
                case 2: qType = ADD; qa = rnd(1, 4); qb = rnd(1, 5 - qa); ans = qa + qb; nOpt = 3; break;
                case 3: qType = ADD; qa = rnd(1, 9); qb = rnd(1, 10 - qa); ans = qa + qb; break;
                case 4: qType = SUB; qa = rnd(2, 10); qb = rnd(1, qa - 1); ans = qa - qb; break;
                case 5: qType = ADD; qa = rnd(3, 10); qb = rnd(Math.max(1, 11 - qa), 10); ans = qa + qb; break;
                case 6: qType = SUB; qa = rnd(11, 20); qb = rnd(2, 9); ans = qa - qb; break;
                case 7:
                    helper = false; pad = true;
                    if (random.nextBoolean()) { qType = ADD; qa = rnd(2, 15); qb = rnd(1, 20 - qa); ans = qa + qb; }
                    else { qType = SUB; qa = rnd(5, 20); qb = rnd(1, qa - 1); ans = qa - qb; }
                    break;
                case 8: {
                    int[] t = {2, 5, 10};
                    qType = MUL; qb = t[random.nextInt(3)]; qa = rnd(1, qb == 10 ? 3 : qb == 5 ? 6 : 10); ans = qa * qb;
                    if (random.nextInt(3) == 0) { qa = rnd(1, 9); ans = qa * qb; }
                    helper = qa * qb <= 30;
                    break;
                }
                case 9: qType = MUL; qa = rnd(2, 9); qb = rnd(2, 9); ans = qa * qb; helper = false; pad = true; break;
                case 10: {
                    qType = DIV; qb = rnd(2, 5); ans = rnd(1, Math.max(2, 30 / qb)); qa = ans * qb;
                    helper = qa <= 30;
                    break;
                }
                default:
                    helper = false; pad = true;
                    if (random.nextBoolean()) { qType = MUL; qa = rnd(2, 9); qb = rnd(2, 9); ans = qa * qb; }
                    else { qType = DIV; qb = rnd(2, 9); ans = rnd(2, 9); qa = ans * qb; }
                    break;
            }
        }

        private void makeOptions() {
            opts[0] = ans;
            int n = 1, guard = 0;
            while (n < nOpt && guard++ < 200) {
                int d;
                if (qType == MUL && random.nextBoolean()) d = (random.nextBoolean() ? 1 : -1) * Math.max(qa, qb);
                else d = (random.nextBoolean() ? 1 : -1) * (1 + random.nextInt(ans > 12 ? 4 : 2));
                int v = ans + d;
                if (v < (qType == DOTS ? 1 : 0)) continue;
                if (baby && v > 6) continue;
                boolean dup = false;
                for (int i = 0; i < n; i++) if (opts[i] == v) dup = true;
                if (!dup) opts[n++] = v;
            }
            while (n < nOpt) { int mx = 0; for (int i = 0; i < n; i++) mx = Math.max(mx, opts[i]); opts[n++] = mx + 1; }   // 兜底（基本走不到）
            // 从小到大排好：小朋友更容易找
            for (int i = 0; i < nOpt; i++) for (int j = i + 1; j < nOpt; j++) if (opts[j] < opts[i]) { int t = opts[i]; opts[i] = opts[j]; opts[j] = t; }
        }

        private void answer(int value, int idx) {
            phaseT = 0;
            if (value == ans) {
                phase = RIGHT; correct++;
                praise = PRAISE[random.nextInt(PRAISE.length)];
                sound(Sfx.RIGHT);
                happyT = 0;
                say(praise, 1.2f);
                float bx = pad ? EXPR_X : choiceX(idx);
                sparks(bx, pad ? EXPR_Y : CHOICE_Y, 16, Color.rgb(255, 235, 59));
                sparks(ROCKET_X, rocketY(correct) + 40, 8, Color.rgb(255, 183, 77));
            } else {
                phase = WRONG; wrongIdx = idx; mistakes++;
                sound(Sfx.OOPS);
                oopsT = 0;
                say("差一点点！看这里", 2.2f);
            }
        }

        private void nextQuestion() {
            qIndex++;
            if (qIndex >= perRound) {
                phase = FLY; phaseT = 0;
                sound(Sfx.WHOOSH);
                say("飞到月亮啦！", 2f);
                return;
            }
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
        private float sayDur = 2;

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

        private static int digitOf(int k) {
            if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) return k - KeyEvent.KEYCODE_0;
            if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) return k - KeyEvent.KEYCODE_NUMPAD_0;
            return -1;
        }

        boolean keyDown(int k, int repeat) {
            if (repeat > 0) return true;   // 这个游戏里全是单次操作，按住连发的忽略
            if (state == PLAY) {
                if (phase == WRONG) {   // 看过正确答案后，按 OK 可以直接下一题
                    if (isOk(k) && phaseT > 0.9f) nextQuestion();
                    return true;
                }
                if (phase != ASK) return true;
                int dg = digitOf(k);
                if (dg >= 0) { typeDigit(dg); return true; }
                if (k == KeyEvent.KEYCODE_DEL) { if (typed.length() > 0) { typed = typed.substring(0, typed.length() - 1); sound(Sfx.CLICK); } return true; }
                if (pad) {
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (padSel > 0) { padSel--; sound(Sfx.MOVE); } return true; }
                    if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (padSel < PAD.length - 1) { padSel++; sound(Sfx.MOVE); } return true; }
                    if (isOk(k)) { pressPad(padSel); return true; }
                } else {
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || isOk(k)) typed = "";   // 改用方向键了：清掉没按完的数字
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return true; }
                    if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < nOpt - 1) { sel++; sound(Sfx.MOVE); } return true; }
                    if (isOk(k)) { answer(opts[sel], sel); return true; }
                }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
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
                    else lvNudge = d;   // 到头了：轻轻顶一下
                    return true;
                }
            }
            return false;
        }

        private void typeDigit(int dg) {
            if (pad) {
                if (typed.length() >= 3) return;
                typed = typed.equals("0") ? String.valueOf(dg) : typed + dg;
                sound(Sfx.CLICK);
                if (typed.length() >= String.valueOf(ans).length()) answer(Integer.parseInt(typed), -1);
                return;
            }
            // 泡泡模式：按数字键直接选中写着这个数的泡泡
            String t = typed + dg;
            int match = -1, prefix = 0;
            for (int i = 0; i < nOpt; i++) {
                String o = String.valueOf(opts[i]);
                if (o.equals(t)) match = i;
                if (o.startsWith(t)) prefix++;
            }
            if (match >= 0 && prefix == 1) { typed = ""; sel = match; answer(opts[match], match); }
            else if (prefix > 0) typed = t;
            else {
                typed = "";
                for (int i = 0; i < nOpt; i++) if (opts[i] == dg) { sel = i; answer(dg, i); return; }
            }
        }

        private void pressPad(int i) {
            if (i <= 9) { typeDigit(i); return; }
            if (i == 10) { if (typed.length() > 0) { typed = typed.substring(0, typed.length() - 1); sound(Sfx.CLICK); } return; }
            if (typed.length() > 0) answer(Integer.parseInt(typed), -1);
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
            lvNudge = approach(lvNudge, 0, 10, dt);
            lvShown = approach(lvShown, selLevel, 12, dt);
            selShown = approach(selShown, sel, 16, dt);
            padShown = approach(padShown, padSel, 18, dt);
            float sOld = shownStars;
            shownStars = approach(shownStars, totalStars, 6, dt);
            if (Math.abs(totalStars - shownStars) < 0.05f) shownStars = totalStars;
            if ((int) sOld != (int) shownStars) starPulse = 1;

            if (state == OVER) {   // 结算卡片上的星星一颗颗蹦出来
                while (starsSounded < earned && overT > 0.55f + starsSounded * 0.28f) { starsSounded++; sound(Sfx.STAR); }
                if (starsSounded == earned && earned > 0 && overT > 0.6f + earned * 0.28f + 0.2f && overT - dt <= 0.6f + earned * 0.28f + 0.2f) sound(Sfx.STICKER);
            }
            if (state != PLAY) return;
            qT += dt; phaseT += dt;
            float target = phase == FLY ? perRound + 0.6f : correct;
            float before = rocketShown;
            rocketShown = approach(rocketShown, target, phase == FLY ? 2.6f : 4.5f, dt);
            if (rocketShown - before > dt * 0.4f && bits.size() < 160) trail();
            if (phase == RIGHT && phaseT > 1.15f) nextQuestion();
            else if (phase == WRONG && phaseT > 2.6f) nextQuestion();
            else if (phase == FLY && phaseT > 1.8f) finishRound();
        }

        private void trail() {
            Bit b = new Bit();
            b.x = ROCKET_X + (random.nextFloat() - 0.5f) * 20; b.y = rocketY(rocketShown) + 70;
            b.vx = (random.nextFloat() - 0.5f) * 60; b.vy = 80 + random.nextFloat() * 80;
            b.max = b.life = 0.4f + random.nextFloat() * 0.3f;
            b.color = random.nextBoolean() ? Color.rgb(255, 202, 40) : Color.rgb(255, 112, 67);
            bits.add(b);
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
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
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

        private float choiceX(int i) { float gap = nOpt == 3 ? 250 : 225; return EXPR_X + (i - (nOpt - 1) / 2f) * gap; }
        private float padX(float i) { return EXPR_X + (i - 5.5f) * 88; }
        private float rocketY(float step) { return ROCKET_BOTTOM - (ROCKET_BOTTOM - ROCKET_TOP) * Math.min(1.1f, step / perRound); }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, h, Color.rgb(26, 35, 96), Color.rgb(94, 53, 145), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 一闪一闪的小星星
            for (int i = 0; i < 46; i++) {
                float sx = (i * 397 % 1580) + 10, sy = (i * 233 % 640) + 20;
                int a = (int) (110 + 100 * Math.sin(time * (1.3 + i % 5 * 0.4) + i));
                paint.setColor(Color.argb(Math.max(30, a), 255, 255, 255));
                c.drawCircle(X(sx), Y(sy), (i % 3 == 0 ? 3.2f : 2f) * s, paint);
            }
            // 地面：一颗圆圆的小星球
            paint.setColor(Color.rgb(69, 39, 160));
            rect.set(X(-300), Y(800), X(1900), Y(1400));
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(81, 45, 168));
            c.drawCircle(X(300), Y(850), 26 * s, paint);
            c.drawCircle(X(1100), Y(870), 18 * s, paint);
            c.drawCircle(X(760), Y(835), 12 * s, paint);

            drawRocketTrack(c);
            if (state != TITLE) {
                drawQuestion(c);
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
            drawRocket(c);
            drawMascot(c, 175, 770);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(clamp01(p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        // ---------- 题目

        private void drawQuestion(Canvas c) {
            float in = easeOutBack(clamp01(qT / 0.4f));
            float fadeOut = phase == FLY ? 1 - easeInCubic(clamp01(phaseT / 0.4f)) : 1;
            if (fadeOut <= 0.01f) return;
            int alpha = (int) (255 * fadeOut);
            // 算式：从上面落下来
            c.save();
            c.translate(0, -(1 - in) * 60 * s);
            drawExpression(c, alpha);
            c.restore();
            if (helper || baby) drawHelper(c, alpha);
            if (pad) drawPad(c, alpha);
            else drawChoices(c, alpha);
        }

        private String tok(int i) {
            switch (qType) {
                case ADD: return i == 0 ? String.valueOf(qa) : i == 1 ? "+" : String.valueOf(qb);
                case SUB: return i == 0 ? String.valueOf(qa) : i == 1 ? "−" : String.valueOf(qb);
                case MUL: return i == 0 ? String.valueOf(qa) : i == 1 ? "×" : String.valueOf(qb);
                default: return i == 0 ? String.valueOf(qa) : i == 1 ? "÷" : String.valueOf(qb);
            }
        }

        private void drawExpression(Canvas c, int alpha) {
            float size = 104;
            text.setTextSize(size * s);
            float box = 190, gap = 34;
            float total = box;
            boolean dots = qType == DOTS;
            if (!dots) {
                for (int i = 0; i < 3; i++) total += text.measureText(tok(i)) / s + gap;
                total += text.measureText("=") / s + gap;
            }
            float x = EXPR_X - total / 2;
            text.setTextAlign(Paint.Align.LEFT);
            if (!dots) {
                for (int i = 0; i < 4; i++) {
                    String t = i < 3 ? tok(i) : "=";
                    text.setColor(Color.argb(alpha, 0, 0, 0));
                    c.drawText(t, X(x) + 4 * s, Y(EXPR_Y + 38) + 4 * s, text);
                    text.setColor(i == 1 || i == 3 ? Color.argb(alpha, 255, 213, 79) : Color.argb(alpha, 255, 255, 255));
                    c.drawText(t, X(x), Y(EXPR_Y + 38), text);
                    x += text.measureText(t) / s + gap;
                }
            }
            text.setTextAlign(Paint.Align.CENTER);
            // 答案框
            float bx = x + box / 2, by = EXPR_Y;
            float wob = 0, k = 1;
            String str = typed.length() > 0 ? typed : "?";
            int fill = Color.argb((int) (alpha * 0.9f), 255, 255, 255), fg = Color.argb(alpha, 94, 53, 177);
            if (phase == RIGHT) {
                str = String.valueOf(ans);
                k = 1 + 0.16f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.35f));
                fill = Color.argb(alpha, 129, 199, 132); fg = Color.argb(alpha, 255, 255, 255);
            } else if (phase == WRONG) {
                if (phaseT < 0.6f) {
                    wob = (float) Math.sin(phaseT * 30) * 16 * (1 - phaseT / 0.6f);
                    if (pad) str = typed.length() > 0 ? typed : "?";
                } else {
                    str = String.valueOf(ans);
                    k = easeOutBack(clamp01((phaseT - 0.6f) / 0.35f)) * (1 + 0.04f * (float) Math.sin(phaseT * 6));
                    fill = Color.argb(alpha, 255, 224, 130); fg = Color.argb(alpha, 93, 64, 55);
                }
            } else if (phase == FLY) {
                str = String.valueOf(ans);
            }
            if (phase == ASK && typed.length() == 0) k = 1 + 0.04f * (float) Math.sin(time * 4);
            c.save();
            c.translate(X(bx + wob), Y(by));
            c.scale(k, k);
            paint.setColor(fill);
            rect.set(-box / 2 * s, -70 * s, box / 2 * s, 70 * s);
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            text.setColor(fg);
            text.setTextSize((str.length() >= 3 ? 84 : 100) * s);
            c.drawText(str, 0, 36 * s, text);
            c.restore();
        }

        private void drawHelper(Canvas c, int alpha) {
            float cy = 430;
            if (baby) {   // 宝宝模式：水果图
                if (qType == DOTS) drawFruits(c, EXPR_X, cy, qa, 0, alpha);
                else {
                    float wa = qa * 104, wb = qb * 104, gap = 110;
                    float start = EXPR_X - (wa + wb + gap) / 2;
                    drawFruits(c, start + wa / 2, cy, qa, 0, alpha);
                    text.setTextSize(90 * s);
                    text.setColor(Color.argb(alpha, 255, 213, 79));
                    c.drawText("+", X(start + wa + gap / 2), Y(cy + 32), text);
                    drawFruits(c, start + wa + gap + wb / 2, cy, qb, qa, alpha);
                }
                return;
            }
            switch (qType) {
                case DOTS: drawFrames(c, EXPR_X, cy, qa, 0, DOT_A, 0, alpha); break;
                case ADD: {
                    float off = 205;
                    drawFrames(c, EXPR_X - off, cy, qa, 0, DOT_A, 0, alpha);
                    text.setTextSize(80 * s);
                    text.setColor(Color.argb(alpha, 255, 213, 79));
                    c.drawText("+", X(EXPR_X), Y(cy + 28), text);
                    drawFrames(c, EXPR_X + off, cy, qb, 0, DOT_B, qa, alpha);
                    break;
                }
                case SUB: drawFrames(c, EXPR_X, cy, qa, qb, DOT_A, 0, alpha); break;
                case MUL: drawGroups(c, qa, qb, alpha); break;
                default: drawGroups(c, ans, qb, alpha); break;
            }
        }

        /** 一排会轻轻跳的水果，每个依次弹出来。 */
        private void drawFruits(Canvas c, float cx, float cy, int n, int delayIdx, int alpha) {
            text.setTextSize(86 * s);
            for (int i = 0; i < n; i++) {
                float x = cx + (i - (n - 1) / 2f) * 104;
                float k = easeOutBack(clamp01((qT - 0.2f - (i + delayIdx) * 0.12f) / 0.35f));
                if (k <= 0) continue;
                float hop = (float) Math.max(0, Math.sin(time * 3.2 + i * 0.8)) * 10;
                if (phase == RIGHT) hop += 26 * (float) Math.sin(Math.PI * clamp01((phaseT - i * 0.06f) / 0.4f));
                c.save();
                c.scale(k, k, X(x), Y(cy));
                text.setColor(Color.argb(alpha, 255, 255, 255));
                c.drawText(fruit, X(x), Y(cy + 30 - hop), text);
                c.restore();
            }
        }

        /** 十格框：每框 5×2 个点；cross 个点（从后往前）被划掉；delay 让第二组晚一点出现。 */
        private void drawFrames(Canvas c, float cx, float cy, int n, int cross, int color, int delay, int alpha) {
            int frames = (n + 9) / 10;
            float fw = 330, fh = 140, gap = 40;
            float total = frames * fw + (frames - 1) * gap;
            for (int f = 0; f < frames; f++) {
                float fx = cx - total / 2 + f * (fw + gap);
                paint.setColor(Color.argb((int) (alpha * 0.22f), 255, 255, 255));
                rect.set(X(fx), Y(cy - fh / 2), X(fx + fw), Y(cy + fh / 2));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * s);
                paint.setColor(Color.argb((int) (alpha * 0.35f), 255, 255, 255));
                for (int col = 1; col < 5; col++) c.drawLine(X(fx + col * fw / 5), Y(cy - fh / 2 + 10), X(fx + col * fw / 5), Y(cy + fh / 2 - 10), paint);
                c.drawLine(X(fx + 10), Y(cy), X(fx + fw - 10), Y(cy), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            for (int i = 0; i < n; i++) {
                int f = i / 10, j = i % 10;
                float fx = cx - total / 2 + f * (fw + gap);
                float x = fx + (j % 5 + 0.5f) * fw / 5, y = cy - fh / 4 + (j / 5) * fh / 2;
                float k = easeOutBack(clamp01((qT - 0.25f - (i + delay) * 0.045f) / 0.3f));
                if (k <= 0) continue;
                boolean crossed = i >= n - cross;
                float ct = crossed ? easeOutCubic(clamp01((qT - 0.9f - (n - 1 - i) * 0.14f) / 0.35f)) : 0;
                if (phase == RIGHT && !crossed) k *= 1 + 0.25f * (float) Math.sin(Math.PI * clamp01((phaseT - i * 0.03f) / 0.35f));
                int a = (int) (alpha * (1 - 0.65f * ct));
                paint.setColor((color & 0x00FFFFFF) | (a << 24));
                c.drawCircle(X(x), Y(y), 26 * s * k, paint);
                paint.setColor(Color.argb((int) (a * 0.45f), 255, 255, 255));
                c.drawCircle(X(x - 8), Y(y - 8), 8 * s * k, paint);
                if (ct > 0) {   // 划掉：一笔斜线慢慢划过去
                    paint.setColor(Color.argb(alpha, 255, 255, 255));
                    paint.setStrokeWidth(6 * s);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    c.drawLine(X(x - 24), Y(y + 24), X(x - 24 + 48 * ct), Y(y + 24 - 48 * ct), paint);
                    paint.setStrokeCap(Paint.Cap.BUTT);
                }
            }
        }

        /** g 组，每组 per 个点，装在小圆角框里。 */
        private void drawGroups(Canvas c, int g, int per, int alpha) {
            int cols = Math.min(per, 5), rows = (per + 4) / 5;
            float r = 11, step = 28, bw = cols * step + 18, bh = rows * step + 18, gap = 16;
            float total = g * bw + (g - 1) * gap;
            float k0 = Math.min(1, 960 / total);
            float cy = 430;
            for (int gi = 0; gi < g; gi++) {
                float bx = EXPR_X - total * k0 / 2 + gi * (bw + gap) * k0;
                float k = easeOutBack(clamp01((qT - 0.25f - gi * 0.09f) / 0.35f));
                if (k <= 0) continue;
                float hop = phase == RIGHT ? 20 * (float) Math.sin(Math.PI * clamp01((phaseT - gi * 0.05f) / 0.4f)) : 0;
                c.save();
                c.translate(X(bx), Y(cy - bh * k0 / 2 - hop));
                c.scale(k0 * k * s, k0 * k * s);
                paint.setColor(Color.argb((int) (alpha * 0.22f), 255, 255, 255));
                rect.set(0, 0, bw, bh);
                c.drawRoundRect(rect, 16, 16, paint);
                paint.setColor((gi % 2 == 0 ? DOT_A : DOT_B) & 0x00FFFFFF | (alpha << 24));
                for (int i = 0; i < per; i++) c.drawCircle(9 + (i % 5 + 0.5f) * step, 9 + (i / 5 + 0.5f) * step, r, paint);
                c.restore();
            }
        }

        private void drawChoices(Canvas c, int alpha) {
            // 选中光标：在泡泡下面滑动的小三角
            for (int i = 0; i < nOpt; i++) {
                float x = choiceX(i);
                float in = easeOutBack(clamp01((qT - 0.3f - i * 0.08f) / 0.35f));
                if (in <= 0) continue;
                float near = Math.max(0, 1 - Math.abs(i - selShown));
                float k = in * (1 + 0.12f * near);
                float rot = 0, a = 1;
                boolean isAns = opts[i] == ans;
                if (phase == WRONG && i == wrongIdx && phaseT < 0.7f) rot = (float) Math.sin(phaseT * 28) * 14 * (1 - phaseT / 0.7f);
                if (phase == RIGHT) {
                    if (isAns) k *= 1 + 0.18f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f));
                    else a = 1 - easeInCubic(clamp01(phaseT / 0.4f)) * 0.7f;
                }
                if (phase == WRONG && phaseT > 0.6f && !isAns) a = 1 - 0.6f * easeOutCubic(clamp01((phaseT - 0.6f) / 0.4f));
                int al = (int) (alpha * a);
                c.save();
                c.translate(X(x), Y(CHOICE_Y));
                c.rotate(rot);
                c.scale(k, k);
                if ((phase == WRONG && phaseT > 0.6f && isAns) || (phase == RIGHT && isAns)) {   // 正确答案：一圈柔和的光
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(Color.argb((int) (al * (0.35f + 0.3f * g)), 255, 241, 118));
                    c.drawCircle(0, 0, (104 + 8 * g) * s, paint);
                }
                paint.setColor(Color.argb((int) (al * 0.35f), 0, 0, 0));
                c.drawCircle(4 * s, 8 * s, 88 * s, paint);
                paint.setColor((BUBBLE[i % 4] & 0x00FFFFFF) | (al << 24));
                c.drawCircle(0, 0, 88 * s, paint);
                paint.setColor(Color.argb((int) (al * 0.4f), 255, 255, 255));
                c.drawCircle(-30 * s, -32 * s, 20 * s, paint);
                if (near > 0.5f && phase == ASK) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(8 * s);
                    paint.setColor(Color.argb((int) (al * (0.7f + 0.3f * Math.sin(time * 6))), 255, 255, 255));
                    c.drawCircle(0, 0, 96 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                String str = String.valueOf(opts[i]);
                text.setTextSize((str.length() >= 3 ? 64 : 82) * s);
                text.setColor(Color.argb(al, 255, 255, 255));
                c.drawText(str, 0, 29 * s, text);
                c.restore();
            }
            if (phase == ASK) {
                float x = EXPR_X + (selShown - (nOpt - 1) / 2f) * (nOpt == 3 ? 250 : 225);
                float bob = (float) Math.sin(time * 5) * 6;
                paint.setColor(Color.argb(230, 255, 255, 255));
                path.reset();
                path.moveTo(X(x), Y(CHOICE_Y + 112 + bob));
                path.lineTo(X(x - 22), Y(CHOICE_Y + 146 + bob));
                path.lineTo(X(x + 22), Y(CHOICE_Y + 146 + bob));
                path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawPad(Canvas c, int alpha) {
            float y = CHOICE_Y + 10;
            for (int i = 0; i < PAD.length; i++) {
                float x = padX(i);
                float in = easeOutBack(clamp01((qT - 0.25f - i * 0.03f) / 0.3f));
                if (in <= 0) continue;
                float near = Math.max(0, 1 - Math.abs(i - padShown));
                float k = in * (1 + 0.14f * near);
                int col = i == 10 ? Color.rgb(255, 167, 38) : i == 11 ? Color.rgb(102, 187, 106) : Color.rgb(92, 107, 192);
                c.save();
                c.translate(X(x), Y(y));
                c.scale(k, k);
                paint.setColor(Color.argb((int) (alpha * 0.35f), 0, 0, 0));
                rect.set(-36 * s, -42 * s, 40 * s, 50 * s);
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                paint.setColor((col & 0x00FFFFFF) | (alpha << 24));
                rect.set(-38 * s, -46 * s, 38 * s, 46 * s);
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                if (near > 0.5f && phase == ASK) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6 * s);
                    paint.setColor(Color.argb(alpha, 255, 255, 255));
                    rect.set(-44 * s, -52 * s, 44 * s, 52 * s);
                    c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                text.setTextSize(54 * s);
                text.setColor(Color.argb(alpha, 255, 255, 255));
                c.drawText(PAD[i], 0, 19 * s, text);
                c.restore();
            }
        }

        // ---------- 火箭

        private void drawRocketTrack(Canvas c) {
            // 月亮
            float mk = 1 + 0.03f * (float) Math.sin(time * 1.5f);
            paint.setColor(Color.argb(50, 255, 245, 157));
            c.drawCircle(X(ROCKET_X), Y(ROCKET_TOP - 60), 92 * s * mk, paint);
            paint.setColor(Color.rgb(255, 241, 118));
            c.drawCircle(X(ROCKET_X), Y(ROCKET_TOP - 60), 64 * s, paint);
            paint.setColor(Color.rgb(253, 216, 53));
            c.drawCircle(X(ROCKET_X - 20), Y(ROCKET_TOP - 74), 12 * s, paint);
            c.drawCircle(X(ROCKET_X + 22), Y(ROCKET_TOP - 46), 9 * s, paint);
            c.drawCircle(X(ROCKET_X + 14), Y(ROCKET_TOP - 86), 6 * s, paint);
            // 每一格一个小圆点，爬过的会亮
            for (int i = 1; i <= perRound; i++) {
                float y = rocketY(i);
                boolean lit = rocketShown >= i - 0.3f && state != TITLE;
                paint.setColor(lit ? Color.rgb(255, 213, 79) : Color.argb(80, 255, 255, 255));
                c.drawCircle(X(ROCKET_X + 62), Y(y), (lit ? 9 : 6) * s, paint);
            }
            // 发射台
            paint.setColor(Color.rgb(120, 144, 156));
            rect.set(X(ROCKET_X - 70), Y(ROCKET_BOTTOM + 70), X(ROCKET_X + 70), Y(ROCKET_BOTTOM + 86));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
        }

        private void drawRocket(Canvas c) {
            float step = state == TITLE ? 0 : rocketShown;
            float y = rocketY(step) + (float) Math.sin(time * 3) * 4;
            float sway = (float) Math.sin(time * 2.2f) * 3;
            c.save();
            c.translate(X(ROCKET_X), Y(y));
            c.rotate(sway);
            c.scale(s, s);
            // 火焰
            float fl = 0.8f + 0.25f * (float) Math.sin(time * 30) + 0.1f * random.nextFloat();
            paint.setColor(Color.rgb(255, 112, 67));
            path.reset(); path.moveTo(-18, 62); path.lineTo(0, 62 + 52 * fl); path.lineTo(18, 62); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(255, 235, 59));
            path.reset(); path.moveTo(-9, 62); path.lineTo(0, 62 + 30 * fl); path.lineTo(9, 62); path.close();
            c.drawPath(path, paint);
            // 尾翼
            paint.setColor(Color.rgb(229, 57, 53));
            path.reset(); path.moveTo(-30, 20); path.lineTo(-52, 66); path.lineTo(-24, 58); path.close(); c.drawPath(path, paint);
            path.reset(); path.moveTo(30, 20); path.lineTo(52, 66); path.lineTo(24, 58); path.close(); c.drawPath(path, paint);
            // 机身
            paint.setColor(Color.rgb(245, 245, 245));
            rect.set(-30, -50, 30, 66);
            c.drawRoundRect(rect, 30, 30, paint);
            paint.setColor(Color.rgb(229, 57, 53));
            path.reset(); path.moveTo(-28, -30); path.quadTo(0, -96, 28, -30); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(144, 202, 249));
            c.drawCircle(0, 4, 15, paint);
            paint.setColor(Color.rgb(25, 118, 210));
            c.drawCircle(0, 4, 10, paint);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(-4, 0, 4, paint);
            c.restore();
        }

        // ---------- 吉祥物：小机器人“算算”

        private void drawMascot(Canvas c, float x, float feet) {
            float jump = 0, tilt = (float) Math.sin(time * 1.6f) * 3, sq = 1;
            if (happyT < 0.7f) {
                float t = happyT / 0.7f;
                jump = (float) Math.sin(Math.PI * t) * 70;
                sq = 1 + 0.08f * (float) Math.sin(Math.PI * 2 * t);
            }
            boolean oops = oopsT < 1.6f;
            if (oops) tilt = -12 * easeOutCubic(clamp01(oopsT / 0.3f)) * (1 - easeInOutCubic(clamp01((oopsT - 1.1f) / 0.5f)));
            float bob = (float) Math.sin(time * 2.4f) * 5;
            c.save();
            c.translate(X(x), Y(feet - jump));
            c.scale(s / sq, s * sq);
            c.rotate(tilt, 0, -80);
            // 影子
            paint.setColor(Color.argb((int) (70 - jump * 0.5f), 0, 0, 0));
            rect.set(-70 + jump * 0.3f, jump - 10, 70 - jump * 0.3f, jump + 14);
            c.drawOval(rect, paint);
            // 腿
            paint.setColor(Color.rgb(120, 144, 156));
            rect.set(-40, -40, -16, 0); c.drawRoundRect(rect, 10, 10, paint);
            rect.set(16, -40, 40, 0); c.drawRoundRect(rect, 10, 10, paint);
            // 身体
            paint.setColor(Color.rgb(77, 182, 172));
            rect.set(-62, -150 + bob, 62, -30); c.drawRoundRect(rect, 34, 34, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(0, -92 + bob / 2, 18, paint);
            text.setTextSize(24);
            text.setColor(Color.rgb(121, 85, 72));
            c.drawText("+", 0, -84 + bob / 2, text);
            // 手臂（开心时举起来）
            float arm = happyT < 0.9f ? -50 * (float) Math.sin(Math.PI * clamp01(happyT / 0.9f)) : (float) Math.sin(time * 2) * 6;
            paint.setColor(Color.rgb(77, 182, 172));
            c.save(); c.rotate(-arm - 10, -60, -120 + bob); rect.set(-90, -132 + bob, -54, -108 + bob); c.drawRoundRect(rect, 12, 12, paint); c.restore();
            c.save(); c.rotate(arm + 10, 60, -120 + bob); rect.set(54, -132 + bob, 90, -108 + bob); c.drawRoundRect(rect, 12, 12, paint); c.restore();
            // 头
            float hy = -160 + bob * 1.4f;
            paint.setColor(Color.rgb(176, 190, 197));
            c.drawRect(-3, hy - 130, 3, hy - 98, paint);
            paint.setColor(happyT < 1 ? Color.rgb(255, 235, 59) : Color.rgb(255, 138, 101));
            c.drawCircle(0, hy - 134, 12 + (float) Math.sin(time * 5) * 2, paint);
            paint.setColor(Color.rgb(128, 222, 234));
            rect.set(-84, hy - 104, 84, hy + 4); c.drawRoundRect(rect, 40, 40, paint);
            paint.setColor(Color.rgb(38, 50, 56));
            rect.set(-64, hy - 88, 64, hy - 10); c.drawRoundRect(rect, 28, 28, paint);
            // 脸（屏幕上的眼睛和嘴）
            paint.setColor(Color.rgb(128, 255, 219));
            boolean blink = (time % 3.6f) < 0.12f;
            if (happyT < 1.0f) {   // ^ ^
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7); paint.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(-38, hy - 46, -26, hy - 58, paint); c.drawLine(-26, hy - 58, -14, hy - 46, paint);
                c.drawLine(14, hy - 46, 26, hy - 58, paint); c.drawLine(26, hy - 58, 38, hy - 46, paint);
                rect.set(-18, hy - 44, 18, hy - 22); c.drawArc(rect, 0, 180, false, paint);
                paint.setStyle(Paint.Style.FILL); paint.setStrokeCap(Paint.Cap.BUTT);
            } else {
                float eh = blink ? 2 : oops ? 14 : 11;
                rect.set(-36, hy - 54 - eh, -18, hy - 54 + eh); c.drawOval(rect, paint);
                rect.set(18, hy - 54 - eh, 36, hy - 54 + eh); c.drawOval(rect, paint);
                if (oops) c.drawCircle(0, hy - 28, 7, paint);
                else {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6); paint.setStrokeCap(Paint.Cap.ROUND);
                    rect.set(-16, hy - 40, 16, hy - 24); c.drawArc(rect, 20, 140, false, paint);
                    paint.setStyle(Paint.Style.FILL); paint.setStrokeCap(Paint.Cap.BUTT);
                }
            }
            paint.setColor(Color.argb(120, 255, 138, 128));
            c.drawCircle(-56, hy - 30, 9, paint);
            c.drawCircle(56, hy - 30, 9, paint);
            c.restore();
            // 对话气泡
            if (sayT < sayDur && say.length() > 0 && state == PLAY) {
                float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
                text.setTextSize(36 * s);
                float tw = text.measureText(say) / s + 50;
                float bx = Math.max(20 + tw / 2, x + 30), by = feet - 360 - jump * 0.3f;
                c.save();
                c.scale(k, k, X(x), Y(by + 40));
                paint.setColor(Color.argb(240, 255, 255, 255));
                rect.set(X(bx - tw / 2), Y(by - 34), X(bx + tw / 2), Y(by + 34));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                path.reset(); path.moveTo(X(x - 10), Y(by + 30)); path.lineTo(X(x + 24), Y(by + 30)); path.lineTo(X(x), Y(by + 60)); path.close();
                c.drawPath(path, paint);
                text.setColor(Color.rgb(69, 39, 160));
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
            paint.setColor(Color.argb(90, 0, 0, 0));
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
                String a = "🚀 第 " + (level + 1) + " 关";
                float wa = pw("🚀 第 88 关", size);
                pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1, wa);
                // 进度：一排小圆点
                float dx = 40, start = EXPR_X - (perRound - 1) * dx / 2;
                for (int i = 0; i < perRound; i++) {
                    boolean done = i < qIndex || (i == qIndex && phase != ASK);
                    boolean curr = i == qIndex && state == PLAY && phase == ASK;
                    float r = curr ? 13 + 2 * (float) Math.sin(time * 6) : 10;
                    paint.setColor(done ? Color.rgb(255, 213, 79) : curr ? Color.WHITE : Color.argb(80, 255, 255, 255));
                    c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
                }
            }
            String b = "⭐ " + Math.round(shownStars);
            float wb = pw("⭐ 888", size);
            pill(c, W - 40 - wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(starPulse * Math.PI), wb);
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

        private String lvIcon(int i) { return baby ? BABY_ICON[i] : LV_ICON[i]; }

        /** ◀ 关卡卡片 ▶：左右滑动的小转盘。 */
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
                paint.setColor(locked ? Color.argb(a, 84, 110, 122) : Color.argb(a, 92, 107, 192));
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
                    String ic = lvIcon(i);
                    text.setTextSize((ic.length() > 4 ? 46 : 60) * s);
                    c.drawText(ic, X(x), Y(cy - 8), text);
                    text.setTextSize(28 * s);
                    text.setColor(Color.argb(a, 255, 224, 130));
                    c.drawText("第 " + (i + 1) + " 关", X(x), Y(cy + 42), text);
                    for (int st = 0; st < 3; st++)
                        drawStar(c, x - 44 + st * 44, cy + 78, 17, st < lvStars[i] ? Color.argb(a, 255, 213, 79) : Color.argb(a / 2, 255, 255, 255));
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
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            c.save();
            c.translate(0, (1 - e) * 110 * s);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(800), Y(450));
            paint.setColor(Color.argb(244, 40, 30, 90));
            rect.set(X(300), Y(110), X(1300), Y(790));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            text.setTextAlign(Paint.Align.CENTER);
            String toggles = "▲ " + (musicOn ? "🎵" : "🔇") + "　　▼ " + (soundOn ? "🔊" : "🔈");
            if (state == TITLE) {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(74 * s);
                c.drawText("口算小达人", X(800), Y(205), text);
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
                text.setColor(Color.rgb(255, 213, 79));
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
                text.setColor(Color.rgb(255, 213, 79));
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
                text.setColor(Color.argb(150, 255, 255, 255));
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
