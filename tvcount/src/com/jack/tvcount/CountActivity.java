package com.jack.tvcount;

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
 * 数一数：小熊“团团”陪着数数。每关 10 题，四种题：
 * - 数一数：一群蹦蹦跳跳的小东西，有几个？
 * - 比多少：左右两堆，哪边多（少）？◀ ▶ 选一边。
 * - 排排队：数字小火车缺了一节，缺的是几？（也有 2 个 2 个、5 个 5 个跳着排的）
 * - 跳着数：2 个一组、5 个一组、10 个一组，接着数下去是几？
 * ◀ ▶ 选答案，OK 确定；▲ 让小熊带着一个一个数（被数到的会跳一下、头上冒出数字）。
 * 答错了轻轻摇一摇，然后一个一个数给你看，再亮出正确答案，不扣分不结束。
 * 宝宝模式：只数 1～5，比多少两边差得多，每关 6 题，进度单独存。
 */
public class CountActivity extends Activity {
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
        private static final int COUNT = 0, COMPARE = 1, ORDER = 2, SKIP = 3;
        private static final float MID_X = 820, CHOICE_Y = 755;
        private static final float LBOX_X = 560, RBOX_X = 1080, BOX_Y = 420;

        private static final String[] LV_ICON = {"🐤 5", "🐤 10", "🍎 🍎🍎", "🍓 ?", "1 2 _", "🐤 20", "_ 19 20", "2 4 6", "5 10 15", "🌟"};
        private static final String[] LV_NAME = {"数到 5", "数到 10", "比多少", "数和比", "排排队", "数到 20", "排到 20", "两个两个", "五个五个", "大挑战"};
        private static final String[] BABY_ICON = {"🐤 3", "🐤 5", "🍎 🍎🍎"};
        private static final String[] BABY_NAME = {"数到 3", "数到 5", "比多少"};
        private static final String[] OBJ = {"🐤", "🐞", "🍎", "⭐", "🎈", "🐟", "🌸", "🍓", "🐝", "🚗", "🐸", "🍊"};
        private static final String[] STICKERS = {"🐻", "🐱", "🐼", "🐨", "🐯", "🐰", "🐶", "🐸", "🐵", "🐧", "🐤", "🐙",
                "🐳", "🐬", "🐠", "🌸", "🌻", "🍓", "🍉", "🍦", "🎈", "🌈", "🚗", "⛵"};
        private static final String[] PRAISE = {"真棒！", "数对啦！", "好厉害！", "一个不差！", "就是它！"};
        private static final int[] BUBBLE = {
                Color.rgb(255, 112, 67), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};
        private static final int[] CAR = {
                Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 202, 40), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245)};
        private static final int MAXOBJ = 64;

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

        // 宝宝模式：只数 1～5，比多少两边差得多，每关 6 题，进度单独存
        private final boolean baby = KidCare.baby();
        private final String suffix = baby ? "_baby" : "";
        private final int levelCount = baby ? BABY_ICON.length : LV_ICON.length;
        private final int perRound = baby ? 6 : 10;

        private int state = TITLE, level, selLevel, unlocked, stickers, streak, totalStars;
        private final int[] lvStars = new int[12];
        private long lastDay;

        // 当前题目
        private int qType, ans, nOpt, n1, n2, step, groups, missing, lastKey = -1, kindA, kindB;
        private boolean askMore, descending;
        private final int[] opts = new int[4];
        private final int[] seqVal = new int[6];   // 排排队：每节车厢上的数
        private int phase, sel, qIndex, mistakes, wrongIdx, earned, starsSounded;
        private String earnedSticker;
        private boolean newDay;

        // 物体（数一数 / 比多少的小东西；跳着数的每一组；排排队的每节车厢）
        private int objN;
        private final float[] objX = new float[MAXOBJ], objY = new float[MAXOBJ];
        private final int[] objOrder = new int[MAXOBJ], objLabel = new int[MAXOBJ];
        private float objSize;
        // 一个一个数：counting 为 true 时，第 i 个（按 objOrder）在 countT = i * countStep 时被数到
        private boolean counting;
        private float countT, countStep = 0.5f;
        private int countSounded;

        // 动画
        private float time, qT, phaseT, cardT, overT, selShown, lvShown, lvNudge, starPulse, revealAt;
        private float happyT = 9, oopsT = 9, sayT = 9, sayDur = 2, shownStars;
        private String say = "";
        private Shader sky;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("count", Context.MODE_PRIVATE);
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
            bits.clear(); pops.clear();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            say("一起来数一数！", 2.2f);
            makeQuestion();
        }

        private int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

        private void makeQuestion() {
            int key, guard = 0;
            do {
                generate();
                key = qType * 100000 + n1 * 1000 + n2 * 10 + missing + step * 7;
            } while (key == lastKey && ++guard < 20);
            lastKey = key;
            kindA = random.nextInt(OBJ.length);
            do kindB = random.nextInt(OBJ.length); while (kindB == kindA);
            layout();
            makeOptions();
            phase = ASK; qT = 0; phaseT = 0;
            counting = false; countT = 0; countSounded = 0;
            sel = qType == COMPARE ? (random.nextBoolean() ? 0 : 1) : nOpt / 2;
            selShown = sel;
            if (qType == COMPARE) say(askMore ? "哪边多？" : "哪边少？", 2.4f);
            else if (qType == ORDER) say("缺了几？", 2f);
            else if (qType == SKIP) say(step + " 个 " + step + " 个数", 2.2f);
            else if (qIndex == 0) say("▲ 我陪你数", 2.4f);
        }

        private void generate() {
            n1 = n2 = step = groups = missing = 0; descending = false;
            int t;
            if (baby) {
                if (level == 2) t = COMPARE; else t = COUNT;
                qType = t;
                if (t == COUNT) { n1 = rnd(1, level == 0 ? 3 : 5); ans = n1; }
                else { n1 = rnd(1, 5); do n2 = rnd(1, 5); while (Math.abs(n1 - n2) < 2); askMore = true; ans = n1 > n2 ? 0 : 1; }
                return;
            }
            switch (level) {
                case 0: t = COUNT; break;
                case 1: t = COUNT; break;
                case 2: t = COMPARE; break;
                case 3: t = random.nextBoolean() ? COUNT : COMPARE; break;
                case 4: t = ORDER; break;
                case 5: t = COUNT; break;
                case 6: t = ORDER; break;
                case 7: t = random.nextInt(3) == 0 ? ORDER : SKIP; break;
                case 8: t = random.nextInt(3) == 0 ? ORDER : SKIP; break;
                default: { int[] all = {COUNT, COMPARE, ORDER, SKIP}; t = all[random.nextInt(4)]; break; }
            }
            qType = t;
            switch (t) {
                case COUNT:
                    if (level == 0) n1 = rnd(1, 5);
                    else if (level == 1 || level == 3) n1 = rnd(3, 10);
                    else n1 = rnd(level == 5 ? 11 : 5, 20);
                    ans = n1;
                    break;
                case COMPARE: {
                    int max = level == 2 ? 5 : 10;
                    n1 = rnd(1, max);
                    do n2 = rnd(1, max); while (n2 == n1 || (level == 2 && Math.abs(n1 - n2) > 3 && random.nextBoolean()));
                    askMore = random.nextBoolean();
                    ans = (n1 > n2) == askMore ? 0 : 1;
                    break;
                }
                case ORDER: {
                    int st = level == 7 ? 2 : level == 8 ? (random.nextBoolean() ? 5 : 10) : level == 9 ? (random.nextInt(3) == 0 ? 2 : 1) : 1;
                    step = st;
                    int maxV = st == 1 ? (level == 4 ? 10 : 20) : st * 10;
                    int start = st == 1 ? rnd(level == 4 ? 1 : 6, maxV - 4) : st * rnd(0, 5);
                    if (st > 1 && start == 0) start = st;
                    descending = st == 1 && level >= 6 && random.nextInt(10) < 3;
                    for (int i = 0; i < 5; i++) seqVal[i] = descending ? start + (4 - i) * st : start + i * st;
                    missing = rnd(1, 4);
                    if (level == 4 && random.nextInt(3) == 0) missing = 4;
                    ans = seqVal[missing];
                    break;
                }
                default: {   // SKIP：几组，每组 step 个
                    step = level == 7 ? 2 : level == 8 ? (random.nextInt(3) == 0 ? 10 : 5) : (random.nextBoolean() ? 2 : 5);
                    groups = step == 2 ? rnd(3, 6) : step == 5 ? rnd(3, 5) : rnd(3, 4);
                    ans = step * groups;
                    break;
                }
            }
        }

        /** 摆好物体的位置和“一个一个数”的顺序。 */
        private void layout() {
            objN = 0;
            switch (qType) {
                case COUNT: {
                    int n = n1;
                    if (n <= 5 && baby) {
                        objSize = 120;
                        for (int i = 0; i < n; i++) add(MID_X + (i - (n - 1) / 2f) * 175, 420, i + 1);
                    } else if (n <= 10) {
                        objSize = 104;
                        int rows = n > 5 ? 2 : 1;
                        for (int i = 0; i < n; i++) {
                            int r = i / 5, cnt = r == 0 ? Math.min(5, n) : n - 5;
                            float x = MID_X + (i % 5 - (cnt - 1) / 2f) * 155;
                            float y = rows == 1 ? 420 : 340 + r * 165;
                            add(x + (random.nextFloat() - 0.5f) * 30, y + (random.nextFloat() - 0.5f) * 26, i + 1);
                        }
                    } else {   // 11～20：两排，每排 10 个（5 个一小堆）
                        objSize = 74;
                        for (int i = 0; i < n; i++) {
                            int r = i / 10, col = i % 10;
                            float x = MID_X + (col - 4.5f) * 86 + (col >= 5 ? 26 : -26);
                            add(x, 345 + r * 150, i + 1);
                        }
                    }
                    break;
                }
                case COMPARE: {
                    objSize = baby ? 92 : 78;
                    placeInBox(LBOX_X, n1);
                    placeInBox(RBOX_X, n2);
                    break;
                }
                case ORDER: {
                    for (int i = 0; i < 5; i++) add(MID_X - 330 + i * 165 + 82, 430, seqVal[i]);
                    break;
                }
                default: {
                    float bw = groupW(), gap = 34;
                    float total = groups * bw + (groups - 1) * gap;
                    float k = Math.min(1, 1000 / total);
                    objSize = k;   // 跳着数时 objSize 当缩放用
                    for (int g = 0; g < groups; g++) add(MID_X - total * k / 2 + (g * (bw + gap) + bw / 2) * k, 400, (g + 1) * step);
                    break;
                }
            }
            for (int i = 0; i < objN; i++) objOrder[i] = i;
        }

        private void add(float x, float y, int label) {
            if (objN >= MAXOBJ) return;
            objX[objN] = x; objY[objN] = y; objLabel[objN] = label; objN++;
        }

        private void placeInBox(float cx, int n) {
            int cols = n <= 4 ? n : n <= 6 ? 3 : 4;
            int rows = (n + cols - 1) / cols;
            float dx = baby ? 110 : 98, dy = baby ? 115 : 100;
            for (int i = 0; i < n; i++) {
                int r = i / cols, inRow = r == rows - 1 ? n - r * cols : cols;
                add(cx + (i % cols - (inRow - 1) / 2f) * dx, BOX_Y + 10 + (r - (rows - 1) / 2f) * dy, i + 1);
            }
        }

        private float groupW() { return step == 2 ? 140 : 250; }

        private void makeOptions() {
            if (qType == COMPARE) { nOpt = 2; return; }
            nOpt = baby || (qType == COUNT && level == 0) ? 3 : 4;
            opts[0] = ans;
            int n = 1, guard = 0;
            while (n < nOpt && guard++ < 200) {
                int d;
                if ((qType == SKIP || qType == ORDER) && step > 1 && random.nextBoolean()) d = (random.nextBoolean() ? 1 : -1) * step;
                else d = (random.nextBoolean() ? 1 : -1) * (1 + random.nextInt(2));
                int v = ans + d;
                if (v < (qType == ORDER ? 0 : 1)) continue;
                boolean dup = false;
                for (int i = 0; i < n; i++) if (opts[i] == v) dup = true;
                if (!dup) opts[n++] = v;
            }
            while (n < nOpt) { int mx = 0; for (int i = 0; i < n; i++) mx = Math.max(mx, opts[i]); opts[n++] = mx + 1; }
            for (int i = 0; i < nOpt; i++) for (int j = i + 1; j < nOpt; j++) if (opts[j] < opts[i]) { int t = opts[i]; opts[i] = opts[j]; opts[j] = t; }
        }

        private void startCounting() {
            counting = true; countT = 0; countSounded = 0;
            int total = objN;
            countStep = baby ? 0.62f : total > 10 ? 0.36f : 0.5f;
        }

        private float countDuration() { return objN * countStep + 0.3f; }

        private void answer(int idx) {
            phaseT = 0;
            boolean ok = qType == COMPARE ? idx == ans : opts[idx] == ans;
            if (ok) {
                phase = RIGHT;
                sound(Sfx.RIGHT);
                happyT = 0;
                say(PRAISE[random.nextInt(PRAISE.length)], 1.3f);
                float x = qType == COMPARE ? (idx == 0 ? LBOX_X : RBOX_X) : choiceX(idx);
                sparks(x, qType == COMPARE ? BOX_Y : CHOICE_Y, 18, Color.rgb(255, 235, 59));
            } else {
                phase = WRONG; wrongIdx = idx; mistakes++;
                sound(Sfx.OOPS);
                oopsT = 0;
                say("差一点点！一起数", 2.2f);
                revealAt = 0.7f;
                counting = false;   // 就算刚才数过，也从头再数一遍给你看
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
            if (state == PLAY) {
                if (phase == WRONG) {
                    if (isOk(k) && phaseT > revealAt + countDuration() + 0.3f) nextQuestion();
                    return true;
                }
                if (phase != ASK) return true;
                if (k == KeyEvent.KEYCODE_DPAD_UP) {   // 小熊带着一个一个数
                    if (!counting || countT > countDuration()) { startCounting(); say("一起数！", 1.5f); }
                    return true;
                }
                int max = qType == COMPARE ? 1 : nOpt - 1;
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < max) { sel++; sound(Sfx.MOVE); } return true; }
                if (isOk(k)) { answer(sel); return true; }
                int dg = k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9 ? k - KeyEvent.KEYCODE_0 : -1;
                if (dg >= 0 && qType != COMPARE) {   // 遥控器数字键：直接选写着这个数的泡泡
                    for (int i = 0; i < nOpt; i++) if (opts[i] == dg) { sel = i; answer(i); return true; }
                }
                return k == KeyEvent.KEYCODE_DPAD_DOWN;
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
            lvNudge = approach(lvNudge, 0, 10, dt);
            lvShown = approach(lvShown, selLevel, 12, dt);
            selShown = approach(selShown, sel, 16, dt);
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
            if (phase == WRONG && !counting && phaseT >= revealAt) startCounting();   // 摇完：一个一个数给你看
            if (counting) {
                countT += dt;
                while (countSounded < objN && countT >= countSounded * countStep) {
                    if (sfx != null && soundOn) sfx.count(countSounded % 12);
                    countSounded++;
                }
            }
            if (phase == RIGHT && phaseT > 1.25f) nextQuestion();
            else if (phase == WRONG && phaseT > revealAt + countDuration() + 1.9f) nextQuestion();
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

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        /** 第 i 个物体被数到的那一下：0 → 1 → 0 的缓动鼓包；counted 表示已经数过了。 */
        private float bump(int i) {
            if (!counting) return 0;
            float t = countT - objOrder[i] * countStep;
            if (t < 0) return 0;
            float u = clamp01(t / 0.45f);
            return u < 0.35f ? easeOutBack(u / 0.35f) : 1 - easeInOutCubic((u - 0.35f) / 0.65f);
        }

        private boolean counted(int i) { return counting && countT >= objOrder[i] * countStep; }

        /** 物体整体的入场 / 答对时的一排小跳。 */
        private float enter(int i) { return easeOutBack(clamp01((qT - 0.15f - i * 0.05f) / 0.35f)); }

        private float cheerHop(int i) {
            return phase == RIGHT ? 30 * (float) Math.sin(Math.PI * clamp01((phaseT - i * 0.04f) / 0.4f)) : 0;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private float choiceX(int i) { float gap = nOpt == 3 ? 250 : 225; return MID_X + (i - (nOpt - 1) / 2f) * gap; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, h, Color.rgb(255, 243, 224), Color.rgb(255, 224, 178), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 远处的小山和太阳
            paint.setColor(Color.argb(90, 255, 213, 79));
            c.drawCircle(X(1470), Y(150), (70 + 6 * (float) Math.sin(time * 1.4)) * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(1470), Y(150), 52 * s, paint);
            paint.setColor(Color.rgb(197, 225, 165));
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(690 - 50 * (float) Math.sin(x / 300 + 0.6)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(156, 204, 101));
            rect.set(X(-200), Y(800), X(1800), Y(1200));
            c.drawOval(rect, paint);

            if (state == PLAY) {
                switch (qType) {
                    case COUNT: drawCount(c); break;
                    case COMPARE: drawCompare(c); break;
                    case ORDER: drawTrain(c); break;
                    default: drawSkip(c); break;
                }
                if (qType != COMPARE) drawChoices(c);
                if (phase == ASK && qType != ORDER) {   // ▲ 帮我数 的小提示
                    float a = 0.6f + 0.4f * (float) Math.sin(time * 3);
                    text.setTextSize(30 * s);
                    text.setColor(Color.argb((int) (220 * a), 121, 85, 72));
                    c.drawText("▲ 一起数", X(MID_X), Y(qType == COMPARE ? 700 : 868), text);
                }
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
            drawBear(c, 160, 815);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        // ---------- 题目

        private void drawObj(Canvas c, int i, String emoji, float size) {
            float k = enter(i);
            if (k <= 0) return;
            float b = bump(i);
            boolean done = counted(i);
            float idle = (float) Math.abs(Math.sin(time * 2.6f + i * 0.9f)) * 10;   // 平时轻轻蹦
            float x = objX[i], y = objY[i] - idle - cheerHop(i) - b * 26;
            float sc = k * (1 + 0.35f * b);
            // 影子
            paint.setColor(Color.argb((int) (40 * k), 0, 0, 0));
            rect.set(X(x - size * 0.32f), Y(objY[i] + size * 0.38f), X(x + size * 0.32f), Y(objY[i] + size * 0.48f));
            c.drawOval(rect, paint);
            if (done) {   // 数过的：脚下一圈淡淡的光
                paint.setColor(Color.argb(70 + (int) (100 * b), 255, 241, 118));
                c.drawCircle(X(x), Y(y), size * 0.56f * s * (1 + 0.2f * b), paint);
            }
            c.save();
            c.scale(sc, sc, X(x), Y(y));
            text.setTextSize(size * s);
            text.setColor(Color.WHITE);
            c.drawText(emoji, X(x), Y(y + size * 0.35f), text);
            c.restore();
            if (done) {   // 头上冒出数字：先弹出来，再停住
                float bk = easeOutBack(clamp01((countT - objOrder[i] * countStep) / 0.3f));
                float by = y - size * 0.62f - 10 * bk;
                c.save();
                c.scale(bk, bk, X(x), Y(by));
                paint.setColor(Color.rgb(255, 112, 67));
                c.drawCircle(X(x), Y(by), 25 * s, paint);
                text.setTextSize(30 * s);
                text.setColor(Color.WHITE);
                c.drawText(String.valueOf(objLabel[i]), X(x), Y(by + 11), text);
                c.restore();
            }
        }

        private void drawCount(Canvas c) {
            for (int i = 0; i < objN; i++) drawObj(c, i, OBJ[kindA], objSize);
        }

        private void drawCompare(Canvas c) {
            for (int side = 0; side < 2; side++) {
                float cx = side == 0 ? LBOX_X : RBOX_X;
                float in = easeOutBack(clamp01((qT - side * 0.1f) / 0.4f));
                float near = Math.max(0, 1 - Math.abs(side - selShown));
                float k = in * (1 + 0.05f * near), rot = 0;
                boolean isAns = side == ans;
                if (phase == WRONG && side == wrongIdx && phaseT < 0.7f) rot = (float) Math.sin(phaseT * 26) * 5 * (1 - phaseT / 0.7f);
                if (phase == RIGHT && isAns) k *= 1 + 0.08f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f));
                boolean glow = isAns && (phase == RIGHT || (phase == WRONG && phaseT > revealAt + countDuration()));
                c.save();
                c.translate(X(cx), Y(BOX_Y));
                c.rotate(rot);
                c.scale(k * s, k * s);
                if (glow) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(Color.argb((int) (120 + 80 * g), 255, 241, 118));
                    rect.set(-240 - 8 * g, -205 - 8 * g, 240 + 8 * g, 205 + 8 * g);
                    c.drawRoundRect(rect, 54, 54, paint);
                }
                paint.setColor(Color.argb(40, 0, 0, 0));
                rect.set(-222, -184, 230, 196);
                c.drawRoundRect(rect, 44, 44, paint);
                paint.setColor(side == 0 ? Color.rgb(255, 236, 239) : Color.rgb(227, 242, 253));
                rect.set(-226, -190, 226, 190);
                c.drawRoundRect(rect, 44, 44, paint);
                if (near > 0.5f && phase == ASK) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(9);
                    paint.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 152, 0));
                    rect.set(-234, -198, 234, 198);
                    c.drawRoundRect(rect, 50, 50, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                c.restore();
            }
            for (int i = 0; i < objN; i++) drawObj(c, i, OBJ[i < n1 ? kindA : kindB], objSize);
            // 题目：哪边多 / 哪边少
            float tk = easeOutBack(clamp01(qT / 0.4f));
            c.save();
            c.scale(tk, tk, X(MID_X), Y(165));
            text.setTextSize(60 * s);
            text.setColor(Color.rgb(121, 85, 72));
            c.drawText(askMore ? "👈 哪边多？ 👉" : "👈 哪边少？ 👉", X(MID_X), Y(185), text);
            c.restore();
            if (phase == ASK) {
                float x = LBOX_X + (RBOX_X - LBOX_X) * selShown;
                float bob = (float) Math.sin(time * 5) * 6;
                paint.setColor(Color.rgb(255, 152, 0));
                path.reset();
                path.moveTo(X(x), Y(632 + bob));
                path.lineTo(X(x - 26), Y(672 + bob));
                path.lineTo(X(x + 26), Y(672 + bob));
                path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawTrain(Canvas c) {
            // 小火车从右边开进来，带缓动停下
            float slide = (1 - easeOutCubic(clamp01(qT / 0.9f))) * 900;
            float y = 430;
            paint.setColor(Color.rgb(141, 110, 99));
            c.drawRect(X(0), Y(y + 92), X(W), Y(y + 100), paint);
            for (int t = 0; t < 40; t++) {
                paint.setColor(Color.rgb(161, 136, 127));
                c.drawRect(X(t * 42 - 10), Y(y + 98), X(t * 42 + 14), Y(y + 110), paint);
            }
            float wheelRot = (slide > 1 ? slide : 0) * 0.8f;
            // 车头
            float ex = MID_X - 330 - 90 + slide;
            c.save();
            c.translate(X(ex), Y(y));
            c.scale(s, s);
            paint.setColor(Color.rgb(57, 73, 171));
            rect.set(-80, -40, 70, 70); c.drawRoundRect(rect, 18, 18, paint);
            paint.setColor(Color.rgb(92, 107, 192));
            rect.set(-70, -110, 10, -30); c.drawRoundRect(rect, 12, 12, paint);
            paint.setColor(Color.rgb(187, 222, 251));
            rect.set(-56, -96, -6, -50); c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.rgb(69, 90, 100));
            rect.set(26, -86, 54, -40); c.drawRect(rect, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));   // 冒烟
            for (int i = 0; i < 3; i++) {
                float p = (time * 0.8f + i / 3f) % 1;
                c.drawCircle(40 + p * 30, -100 - p * 90, 12 + p * 18, paint);
            }
            drawWheel(c, -44, 74, wheelRot);
            drawWheel(c, 36, 74, wheelRot);
            c.restore();
            for (int i = 0; i < objN; i++) {
                float b = bump(i);
                float hop = b * 26 + cheerHop(i);
                float x = objX[i] + slide;
                c.save();
                c.translate(X(x), Y(y - hop));
                c.scale(s * (1 + 0.12f * b), s * (1 + 0.12f * b));
                paint.setColor(Color.rgb(93, 64, 55));
                c.drawRect(-90, 40, -60, 48, paint);   // 车厢之间的挂钩
                paint.setColor(CAR[i % CAR.length]);
                rect.set(-70, -60, 70, 74); c.drawRoundRect(rect, 20, 20, paint);
                drawWheel(c, -38, 78, wheelRot);
                drawWheel(c, 38, 78, wheelRot);
                boolean isMissing = i == missing;
                boolean showAns = phase == RIGHT || (phase == WRONG && phaseT > revealAt + countStep * missing);
                paint.setColor(Color.WHITE);
                rect.set(-54, -44, 54, 54); c.drawRoundRect(rect, 16, 16, paint);
                String str;
                int col = Color.rgb(69, 39, 160);
                if (isMissing && !showAns) {
                    str = "?";
                    float pulse = 0.5f + 0.5f * (float) Math.sin(time * 5);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6);
                    paint.setColor(Color.argb((int) (150 + 100 * pulse), 255, 152, 0));
                    c.drawRoundRect(rect, 16, 16, paint);
                    paint.setStyle(Paint.Style.FILL);
                    col = Color.rgb(255, 152, 0);
                } else {
                    str = String.valueOf(objLabel[i]);
                    if (isMissing) col = phase == RIGHT ? Color.rgb(67, 160, 71) : Color.rgb(239, 108, 0);
                }
                float k = isMissing && showAns ? easeOutBack(clamp01((phase == RIGHT ? phaseT : phaseT - revealAt - countStep * missing) / 0.35f)) : 1;
                c.save(); c.scale(k, k, 0, 5);
                text.setTextSize(str.length() >= 3 ? 50 : 64);
                text.setColor(col);
                c.drawText(str, 0, 28, text);
                c.restore();
                c.restore();
            }
        }

        private void drawWheel(Canvas c, float x, float y, float rot) {
            paint.setColor(Color.rgb(55, 71, 79));
            c.drawCircle(x, y, 20, paint);
            paint.setColor(Color.rgb(176, 190, 197));
            c.drawCircle(x, y, 8, paint);
            paint.setColor(Color.rgb(55, 71, 79));
            float a = rot * 0.05f;
            c.drawLine(x, y, x + (float) Math.cos(a) * 16, y + (float) Math.sin(a) * 16, paint);
        }

        private void drawSkip(Canvas c) {
            float k0 = objSize, bw = groupW(), bh = step == 10 ? 170 : step == 5 ? 110 : 110;
            String emo = OBJ[kindA];
            for (int g = 0; g < objN; g++) {
                float in = enter(g);
                if (in <= 0) continue;
                float b = bump(g);
                float x = objX[g], y = objY[g] - cheerHop(g) - b * 24 - (float) Math.abs(Math.sin(time * 2.4f + g)) * 6;
                c.save();
                c.translate(X(x), Y(y));
                float sc = k0 * in * (1 + 0.15f * b);
                c.scale(sc * s, sc * s);
                if (counted(g)) {
                    paint.setColor(Color.argb(90 + (int) (110 * b), 255, 241, 118));
                    rect.set(-bw / 2 - 12, -bh / 2 - 12, bw / 2 + 12, bh / 2 + 12);
                    c.drawRoundRect(rect, 34, 34, paint);
                }
                paint.setColor(Color.argb(200, 255, 255, 255));
                rect.set(-bw / 2, -bh / 2, bw / 2, bh / 2);
                c.drawRoundRect(rect, 26, 26, paint);
                text.setTextSize(step == 2 ? 58 : 44);
                text.setColor(Color.WHITE);
                int cols = step == 2 ? 2 : 5;
                float dx = step == 2 ? 62 : 46, dy = 56;
                int rows = (step + cols - 1) / cols;
                for (int i = 0; i < step; i++) {
                    float px = (i % cols - (cols - 1) / 2f) * dx, py = (i / cols - (rows - 1) / 2f) * dy;
                    c.drawText(emo, px, py + (step == 2 ? 20 : 16), text);
                }
                c.restore();
                // 下面的数：2、4、6……最后一组是“?”
                boolean last = g == objN - 1;
                boolean showAns = phase == RIGHT || (phase == WRONG && counted(g) && phaseT > revealAt);
                float ly = objY[g] + bh * k0 / 2 + 58;
                String str = last && !showAns ? "?" : String.valueOf(objLabel[g]);
                float lk = in;
                if (last && showAns) lk = easeOutBack(clamp01((phase == RIGHT ? phaseT : countT - g * countStep) / 0.35f));
                c.save();
                c.scale(lk, lk, X(x), Y(ly));
                paint.setColor(last ? (showAns ? Color.rgb(102, 187, 106) : Color.rgb(255, 152, 0)) : Color.rgb(255, 255, 255));
                rect.set(X(x - 54), Y(ly - 40), X(x + 54), Y(ly + 40));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                text.setTextSize(54 * s);
                text.setColor(last ? Color.WHITE : Color.rgb(121, 85, 72));
                c.drawText(str, X(x), Y(ly + 19), text);
                c.restore();
            }
        }

        private void drawChoices(Canvas c) {
            for (int i = 0; i < nOpt; i++) {
                float x = choiceX(i);
                float in = easeOutBack(clamp01((qT - 0.35f - i * 0.08f) / 0.35f));
                if (in <= 0) continue;
                float near = Math.max(0, 1 - Math.abs(i - selShown));
                float k = in * (1 + 0.12f * near);
                float rot = 0, a = 1;
                boolean isAns = opts[i] == ans;
                boolean revealed = phase == WRONG && phaseT > revealAt + countDuration();
                if (phase == WRONG && i == wrongIdx && phaseT < 0.7f) rot = (float) Math.sin(phaseT * 28) * 14 * (1 - phaseT / 0.7f);
                if (phase == RIGHT) {
                    if (isAns) k *= 1 + 0.18f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f));
                    else a = 1 - easeInCubic(clamp01(phaseT / 0.4f)) * 0.7f;
                }
                if (phase == WRONG && phaseT > 0.6f && !isAns) a = 1 - 0.6f * easeOutCubic(clamp01((phaseT - 0.6f) / 0.4f));
                int al = (int) (255 * a);
                c.save();
                c.translate(X(x), Y(CHOICE_Y));
                c.rotate(rot);
                c.scale(k * s, k * s);
                if ((revealed || phase == RIGHT) && isAns) {
                    float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                    paint.setColor(Color.argb((int) (al * (0.4f + 0.3f * g)), 255, 241, 118));
                    c.drawCircle(0, 0, 100 + 8 * g, paint);
                }
                paint.setColor(Color.argb((int) (al * 0.3f), 0, 0, 0));
                c.drawCircle(4, 8, 82, paint);
                paint.setColor((BUBBLE[i % 4] & 0x00FFFFFF) | (al << 24));
                c.drawCircle(0, 0, 82, paint);
                paint.setColor(Color.argb((int) (al * 0.4f), 255, 255, 255));
                c.drawCircle(-28, -30, 18, paint);
                if (near > 0.5f && phase == ASK) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(8);
                    paint.setColor(Color.argb((int) (al * (0.75f + 0.25f * Math.sin(time * 6))), 255, 255, 255));
                    c.drawCircle(0, 0, 90, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                String str = String.valueOf(opts[i]);
                text.setTextSize(str.length() >= 3 ? 60 : 78);
                text.setColor(Color.argb(al, 255, 255, 255));
                c.drawText(str, 0, 27, text);
                c.restore();
            }
            if (phase == ASK) {
                float x = MID_X + (selShown - (nOpt - 1) / 2f) * (nOpt == 3 ? 250 : 225);
                float bob = (float) Math.sin(time * 5) * 5;
                paint.setColor(Color.rgb(255, 152, 0));
                path.reset();
                path.moveTo(X(x), Y(CHOICE_Y - 98 - bob));
                path.lineTo(X(x - 20), Y(CHOICE_Y - 126 - bob));
                path.lineTo(X(x + 20), Y(CHOICE_Y - 126 - bob));
                path.close();
                c.drawPath(path, paint);
            }
        }

        // ---------- 吉祥物：小熊“团团”

        private void drawBear(Canvas c, float x, float feet) {
            float jump = 0, tilt = (float) Math.sin(time * 1.6f) * 3, sq = 1;
            if (happyT < 0.7f) {
                float t = happyT / 0.7f;
                jump = (float) Math.sin(Math.PI * t) * 70;
                sq = 1 + 0.08f * (float) Math.sin(Math.PI * 2 * t);
            }
            boolean oops = oopsT < 1.6f;
            if (oops) tilt = -12 * easeOutCubic(clamp01(oopsT / 0.3f)) * (1 - easeInOutCubic(clamp01((oopsT - 1.1f) / 0.5f)));
            // 一起数的时候：小熊跟着节拍点头
            if (counting && countT < countDuration()) tilt += 6 * (float) Math.sin(Math.PI * 2 * (countT / countStep));
            float breathe = (float) Math.sin(time * 2.4f) * 0.02f;
            c.save();
            c.translate(X(x), Y(feet - jump));
            c.scale(s / sq * (1 - breathe), s * sq * (1 + breathe));
            paint.setColor(Color.argb((int) (70 - jump * 0.5f), 0, 0, 0));
            rect.set(-80 + jump * 0.3f, -12, 80 - jump * 0.3f, 14);
            c.drawOval(rect, paint);
            c.rotate(tilt, 0, -100);
            int fur = Color.rgb(161, 120, 88), light = Color.rgb(239, 214, 186);
            // 身体和脚
            paint.setColor(fur);
            rect.set(-70, -150, 70, -4); c.drawOval(rect, paint);
            rect.set(-62, -30, -14, 4); c.drawOval(rect, paint);
            rect.set(14, -30, 62, 4); c.drawOval(rect, paint);
            paint.setColor(light);
            rect.set(-42, -116, 42, -22); c.drawOval(rect, paint);
            // 手（开心时举起来）
            float arm = happyT < 0.9f ? -60 * (float) Math.sin(Math.PI * clamp01(happyT / 0.9f)) : (float) Math.sin(time * 2) * 5;
            paint.setColor(fur);
            c.save(); c.rotate(-arm, -60, -120); rect.set(-96, -128, -48, -76); c.drawOval(rect, paint); c.restore();
            c.save(); c.rotate(arm, 60, -120); rect.set(48, -128, 96, -76); c.drawOval(rect, paint); c.restore();
            // 头
            float hy = -205;
            paint.setColor(fur);
            c.drawCircle(-58, hy - 58, 28, paint);
            c.drawCircle(58, hy - 58, 28, paint);
            paint.setColor(Color.rgb(239, 154, 154));
            c.drawCircle(-58, hy - 58, 14, paint);
            c.drawCircle(58, hy - 58, 14, paint);
            paint.setColor(fur);
            c.drawCircle(0, hy, 84, paint);
            paint.setColor(light);
            rect.set(-40, hy + 2, 40, hy + 58); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(62, 39, 35));
            rect.set(-14, hy + 8, 14, hy + 26); c.drawOval(rect, paint);
            boolean blink = (time % 3.9f) < 0.12f;
            if (happyT < 1.0f) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7); paint.setStrokeCap(Paint.Cap.ROUND);
                rect.set(-46, hy - 30, -18, hy - 10); c.drawArc(rect, 200, 140, false, paint);
                rect.set(18, hy - 30, 46, hy - 10); c.drawArc(rect, 200, 140, false, paint);
                rect.set(-16, hy + 20, 16, hy + 44); c.drawArc(rect, 20, 140, false, paint);
                paint.setStyle(Paint.Style.FILL); paint.setStrokeCap(Paint.Cap.BUTT);
            } else {
                float eh = blink ? 2 : oops ? 13 : 10;
                rect.set(-40, hy - 22 - eh, -24, hy - 22 + eh); c.drawOval(rect, paint);
                rect.set(24, hy - 22 - eh, 40, hy - 22 + eh); c.drawOval(rect, paint);
                paint.setColor(Color.WHITE);
                if (!blink) { c.drawCircle(-30, hy - 26, 3.5f, paint); c.drawCircle(34, hy - 26, 3.5f, paint); }
                paint.setColor(Color.rgb(62, 39, 35));
                if (oops) c.drawCircle(0, hy + 38, 6, paint);
                else {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5); paint.setStrokeCap(Paint.Cap.ROUND);
                    rect.set(-14, hy + 24, 0, hy + 40); c.drawArc(rect, 0, 180, false, paint);
                    rect.set(0, hy + 24, 14, hy + 40); c.drawArc(rect, 0, 180, false, paint);
                    paint.setStyle(Paint.Style.FILL); paint.setStrokeCap(Paint.Cap.BUTT);
                }
            }
            paint.setColor(Color.argb(110, 255, 138, 128));
            c.drawCircle(-56, hy + 14, 12, paint);
            c.drawCircle(56, hy + 14, 12, paint);
            c.restore();
            if (sayT < sayDur && say.length() > 0 && state == PLAY) {
                float k = easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f)));
                text.setTextSize(36 * s);
                float tw = text.measureText(say) / s + 50;
                float bx = Math.max(20 + tw / 2, x + 30), by = feet - 380 - jump * 0.3f;
                c.save();
                c.scale(k, k, X(x), Y(by + 40));
                paint.setColor(Color.argb(240, 255, 255, 255));
                rect.set(X(bx - tw / 2), Y(by - 34), X(bx + tw / 2), Y(by + 34));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                path.reset(); path.moveTo(X(x - 10), Y(by + 30)); path.lineTo(X(x + 24), Y(by + 30)); path.lineTo(X(x), Y(by + 60)); path.close();
                c.drawPath(path, paint);
                text.setColor(Color.rgb(121, 85, 72));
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
            paint.setColor(Color.argb(120, 121, 85, 72));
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
                String a = "🐤 第 " + (level + 1) + " 关";
                float wa = pw("🐤 第 88 关", size);
                pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1, wa);
                float dx = 40, start = MID_X - (perRound - 1) * dx / 2;
                for (int i = 0; i < perRound; i++) {
                    boolean done = i < qIndex || (i == qIndex && phase != ASK);
                    boolean curr = i == qIndex && state == PLAY && phase == ASK;
                    float r = curr ? 13 + 2 * (float) Math.sin(time * 6) : 10;
                    paint.setColor(done ? Color.rgb(255, 152, 0) : curr ? Color.rgb(121, 85, 72) : Color.argb(80, 121, 85, 72));
                    c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
                }
            }
            String b = "⭐ " + Math.round(shownStars);
            float wb = pw("⭐ 888", size);
            pill(c, W - 40 - wb / 2, cy, b, size, Color.rgb(255, 236, 179), 1 + 0.08f * (float) Math.sin(starPulse * Math.PI), wb);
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
                paint.setColor(locked ? Color.argb(a, 141, 110, 99) : Color.argb(a, 255, 152, 0));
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
                    text.setTextSize((ic.length() > 5 ? 44 : 54) * s);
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
            paint.setColor(Color.argb(244, 93, 64, 55));
            rect.set(X(300), Y(110), X(1300), Y(790));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            text.setTextAlign(Paint.Align.CENTER);
            String toggles = "▲ " + (musicOn ? "🎵" : "🔇") + "　　▼ " + (soundOn ? "🔊" : "🔈");
            if (state == TITLE) {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(74 * s);
                c.drawText("数一数", X(800), Y(205), text);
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
