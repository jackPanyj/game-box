package com.jack.tvhanzi;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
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
import java.util.Random;

/**
 * 认字卡片：80 个简单汉字，分 8 关（每关 10 个字），宝宝模式只有前 2 关（20 个字）、每题 2 个选项。
 * 地图上 ◀ ▶ 选关，OK 进入；玩法卡片上 ◀ ▶ 选玩法：
 *   学一学（图慢慢变成字）、看图找字、看字找图、接泡泡（按住 ◀ ▶ 移动篮子，接住要找的字）。
 * 选错不扣分，只是轻轻晃一下；每轮结束按第一次就答对的比例给 1～3 颗星。上一关攒够 3 颗星就解锁下一关。
 * 返回 / B / Start：游戏中暂停，暂停时再按返回退出。卡片和地图上 ▲ 开关音乐、▼ 开关音效。
 */
public class HanziActivity extends Activity {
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
        private static final float W = 1600, H = 900;
        private static final int MAP = 0, MODE = 1, PLAY = 2, PAUSE = 3, RESULT = 4;
        private static final int LEARN = 0, P2C = 1, C2P = 2, BUBBLE = 3;
        private static final int ASK = 0, GOOD = 1;
        private static final float CATCH_Y = 805;
        private static final int INK = Color.rgb(62, 39, 35), CREAM = Color.rgb(255, 248, 231);
        private static final int[] GROUP_COL = {
                Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245),
                Color.rgb(171, 71, 188), Color.rgb(38, 166, 154), Color.rgb(236, 64, 122), Color.rgb(92, 107, 192)};
        private static final float[] NODE_X = {260, 620, 980, 1340, 1340, 980, 620, 260};
        private static final float[] NODE_Y = {370, 370, 370, 370, 680, 680, 680, 680};
        private static final float[] BABY_X = {560, 1040}, BABY_Y = {520, 520};

        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }
        static final class Bub { float x, y, vx, vy, ph, popT, noHit, appear; int ch; boolean bouncing, popping; }

        private final ArrayList<Bit> bits = new ArrayList<>(), freeBits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Bub> bubs = new ArrayList<>(), freeBubs = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint hz = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Pics pics = new Pics();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, musicStarted;
        private long lastFrame;

        // 宝宝模式：只有前 20 个字（2 关）、每题 2 个选项、泡泡更少更慢，星星单独存
        private final boolean baby = KidCare.baby();
        private final int groups = baby ? 2 : 8, nChoice = baby ? 2 : 3;
        private final String sfxKey = baby ? "_baby" : "";

        private int state = MAP, mode, group, modeSel, mapSel;
        private float time, cardT, shownStars, starPulse;
        private final int[] best = new int[32];
        private final boolean[] seen = new boolean[Pics.COUNT];
        private int totalStars, unlockedShown;
        private final float[] nodePop = new float[8];
        private float nodeShake;
        private int nodeShakeIdx = -1;

        // 地图上的小熊猫
        private float avFromX, avFromY, avT = 1;

        // 一轮
        private final int[] order = new int[10];
        private int qi, qCount, firstRight, wrongs;
        private boolean wrongThisQ;
        // 选择题
        private int answer, sel, phase, goodIdx;
        private final int[] choices = new int[3];
        private final float[] wobble = new float[3], tileK = new float[3];
        private final boolean[] dim = new boolean[3];
        private float selX = 800, phaseT, enterT, qShake, qSquash;
        private boolean mergedFx;
        // 学一学
        private int li, slideDir;
        private float slideT = 1, morph;
        private boolean toneDone;
        private final boolean[] seenRound = new boolean[10];
        // 接泡泡
        private float catcherX = 800, catcherV, spawnT, targetT, nextTargetT, catchSquash, hopT = 9, finishT, lastSpawnX;
        private boolean holdL, holdR, targetReady;
        private int target, caught, sinceTarget;
        // 结算
        private int resultStars, sticker;
        private boolean newBest;
        private float progPulse, resT;

        private Shader skyMap, skyPlay;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("hanzi", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            String sn = prefs.getString("seen", "");
            for (int i = 0; i < Pics.COUNT && i < sn.length(); i++) seen[i] = sn.charAt(i) == '1';
            for (int g = 0; g < 8; g++) for (int m = 0; m < 4; m++) best[g * 4 + m] = prefs.getInt("b" + g + "_" + m + sfxKey, 0);
            recount();
            shownStars = totalStars;
            unlockedShown = prefs.getInt("unl" + sfxKey, 1);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，数字变化时 HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            hz.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            hz.setTextAlign(Paint.Align.CENTER);
            grid.setStyle(Paint.Style.STROKE);
            grid.setColor(Color.argb(110, 229, 115, 115));
            grid.setStrokeWidth(3);
            grid.setPathEffect(new DashPathEffect(new float[]{16, 12}, 0));
            mapSel = Math.max(0, Math.min(groups - 1, prefs.getInt("last" + sfxKey, 0)));
            if (!unlocked(mapSel)) mapSel = 0;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 存档和解锁

        private void recount() {
            totalStars = 0;
            for (int g = 0; g < groups; g++) for (int m = 0; m < 4; m++) totalStars += best[g * 4 + m];
        }

        private int groupStars(int g) { int n = 0; for (int m = 0; m < 4; m++) n += best[g * 4 + m]; return n; }

        private boolean unlocked(int g) { return g == 0 || groupStars(g - 1) >= 3; }

        private int unlockedCount() { int n = 1; while (n < groups && unlocked(n)) n++; return n; }

        private void saveSeen() {
            StringBuilder sb = new StringBuilder(Pics.COUNT);
            for (boolean b : seen) sb.append(b ? '1' : '0');
            prefs.edit().putString("seen", sb.toString()).apply();
        }

        // ------------------------------------------------------------ 流程

        private void goMap() {
            state = MAP; cardT = 0;
            bubs.clear();
            int n = unlockedCount();
            if (n > unlockedShown) {   // 新解锁了一关：岛弹出来，小熊猫跳过去
                for (int g = unlockedShown; g < n; g++) nodePop[g] = 0.001f;
                unlockedShown = n;
                prefs.edit().putInt("unl" + sfxKey, n).apply();
                moveAvatar(n - 1);
                sound(Sfx.STAR);
            }
        }

        private void startRound(int m) {
            mode = m; state = PLAY; cardT = 0;
            bits.clear(); pops.clear(); bubs.clear();
            prefs.edit().putInt("last" + sfxKey, group).apply();
            for (int i = 0; i < 10; i++) order[i] = group * 10 + i;
            for (int i = 9; i > 0; i--) { int j = random.nextInt(i + 1); int t = order[i]; order[i] = order[j]; order[j] = t; }
            firstRight = 0; wrongs = 0; qi = -1;
            if (m == LEARN) {
                for (int i = 0; i < 10; i++) order[i] = group * 10 + i;   // 学一学按顺序来
                for (int i = 0; i < 10; i++) seenRound[i] = false;
                li = 0; slideT = 1; morph = -0.5f; toneDone = false; qCount = 10;
            } else if (m == BUBBLE) {
                qCount = baby ? 6 : 8; caught = 0; catcherX = 800; catcherV = 0; spawnT = 0.4f;
                sinceTarget = 9; finishT = 0; holdL = holdR = false; lastSpawnX = -999;
                target = order[0]; targetReady = true; targetT = 0; nextTargetT = 0;
            } else {
                qCount = 8;
                nextQuestion();
            }
            sound(Sfx.START);
        }

        private void nextQuestion() {
            qi++;
            if (qi >= qCount) {
                float r = firstRight / (float) qCount;
                finishRound(r >= 0.85f ? 3 : r >= 0.5f ? 2 : 1);
                return;
            }
            answer = order[qi % 10];
            choices[0] = answer;
            for (int i = 1; i < nChoice; i++) {
                int c;
                boolean dup;
                do {
                    c = group * 10 + random.nextInt(10);
                    dup = false;
                    for (int j = 0; j < i; j++) if (choices[j] == c) dup = true;
                } while (dup);
                choices[i] = c;
            }
            for (int i = nChoice - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = choices[i]; choices[i] = choices[j]; choices[j] = t; }
            for (int i = 0; i < 3; i++) { dim[i] = false; wobble[i] = 0; tileK[i] = 1; }
            sel = nChoice == 3 ? 1 : 0;
            selX = tileX(sel);
            phase = ASK; phaseT = 0; enterT = 0; wrongThisQ = false; mergedFx = false; qSquash = 0;
        }

        private void finishRound(int stars) {
            resultStars = stars;
            int idx = group * 4 + mode;
            newBest = stars > best[idx];
            if (newBest) {
                best[idx] = stars;
                prefs.edit().putInt("b" + group + "_" + mode + sfxKey, stars).apply();
                recount();
                starPulse = 1;
            }
            sticker = group * 10 + random.nextInt(10);
            state = RESULT; cardT = -0.25f; resT = 0;
            sound(Sfx.WIN);
        }

        void onLeave() {
            hidden = true;
            holdL = holdR = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (state != PAUSE) startMusic();
            kick();
        }

        private void startMusic() {
            if (!musicOn || music == null) return;
            if (!musicStarted) { music.restart(); musicStarted = true; } else music.resume();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void toneOf(int idx) {
            int t = Pics.TONE[idx];
            sound(t == 1 ? Sfx.T1 : t == 2 ? Sfx.T2 : t == 3 ? Sfx.T3 : Sfx.T4);
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            switch (state) {
                case PLAY:
                    state = PAUSE; cardT = 0; holdL = holdR = false;
                    if (music != null) music.pause();
                    sound(Sfx.CLICK);
                    return false;
                case MODE: case RESULT:
                    goMap(); sound(Sfx.CLICK);
                    return false;
                default:
                    return true;
            }
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private boolean toggles(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_UP) {
                musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply();
                if (musicOn && state != PAUSE) startMusic(); else if (music != null) music.pause();
                sound(Sfx.CLICK); return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
            }
            return false;
        }

        void keyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) holdL = false;
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) holdR = false;
        }

        boolean keyDown(int k, int repeat) {
            boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT, right = k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (state == PLAY) return playKey(k, repeat, left, right);
            if (repeat > 0) return true;
            if (toggles(k)) return true;
            switch (state) {
                case MAP:
                    if (left || right) moveMapSel(left ? -1 : 1);
                    else if (isOk(k)) {
                        group = mapSel; state = MODE; cardT = 0; sound(Sfx.CLICK);
                    } else return false;
                    return true;
                case MODE:
                    if (left || right) {
                        int n = Math.max(0, Math.min(3, modeSel + (left ? -1 : 1)));
                        if (n != modeSel) { modeSel = n; sound(Sfx.MOVE); }
                    } else if (isOk(k) && cardT > 0.3f) startRound(modeSel);
                    else return false;
                    return true;
                case PAUSE:
                    if (isOk(k)) { state = PLAY; lastFrame = 0; sound(Sfx.CLICK); startMusic(); }
                    else if (left) { goMap(); startMusic(); }
                    else return false;
                    return true;
                case RESULT:
                    if (isOk(k) && resT > 0.8f) { state = MODE; cardT = 0; sound(Sfx.CLICK); }
                    return true;
            }
            return false;
        }

        private boolean playKey(int k, int repeat, boolean left, boolean right) {
            boolean ok = isOk(k);
            if (mode == BUBBLE) {
                if (left) { holdL = true; return true; }
                if (right) { holdR = true; return true; }
                if (ok) { if (repeat == 0 && hopT > 0.4f) { hopT = 0; sound(Sfx.HOP); } return true; }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return left || right || ok;
            if (mode == LEARN) {
                if (left || right) learnGo(left ? -1 : 1);
                else if (ok) { morph = -0.15f; toneDone = false; sound(Sfx.WHOOSH); }
                else return false;
                return true;
            }
            // 选择题
            if (left || right) {
                if (phase != ASK) return true;
                int n = Math.max(0, Math.min(nChoice - 1, sel + (left ? -1 : 1)));
                if (n != sel) { sel = n; sound(Sfx.MOVE); }
                return true;
            }
            if (ok) {
                if (phase == ASK && enterT > 0.45f) pick(sel);
                return true;
            }
            return false;
        }

        private void moveMapSel(int d) {
            int n = mapSel + d;
            if (n < 0 || n >= groups) return;
            if (!unlocked(n)) { nodeShake = 1; nodeShakeIdx = n; sound(Sfx.LOCK); return; }
            moveAvatar(n);
            sound(Sfx.HOP);
        }

        private void moveAvatar(int n) {
            float t = avT >= 1 ? 1 : easeInOutCubic(avT);
            float cx = avFromX + (nodeX(mapSel) - avFromX) * t, cy = avFromY + (nodeY(mapSel) - avFromY) * t;
            avFromX = cx; avFromY = cy; avT = 0;
            mapSel = n;
        }

        private void learnGo(int d) {
            int n = li + d;
            if (n < 0) { sound(Sfx.LOCK); return; }
            if (n >= 10) {
                boolean all = true;
                for (boolean b : seenRound) all &= b;
                if (all) { finishRound(3); return; }
                n = 0;
                while (n < 9 && seenRound[n]) n++;
            }
            slideDir = n > li ? 1 : -1;
            li = n; slideT = 0; morph = -0.55f; toneDone = false;
            sound(Sfx.MOVE);
        }

        private void pick(int i) {
            if (choices[i] == answer) {
                phase = GOOD; phaseT = 0; goodIdx = i;
                if (!wrongThisQ) firstRight++;
                sound(Sfx.RIGHT);
            } else {
                if (!dim[i]) { dim[i] = true; wrongs++; }
                wobble[i] = 1; qShake = 1; wrongThisQ = true;
                sound(Sfx.SOFT);
            }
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

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.38f);
            resT += dt;
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; b.vx *= 1 - Math.min(1, dt * 1.5f);
                if (b.life <= 0) { bits.remove(i); freeBits.add(b); }
            }
            starPulse = Math.max(0, starPulse - dt * 3);
            progPulse = Math.max(0, progPulse - dt * 3);
            nodeShake = Math.max(0, nodeShake - dt * 2.5f);
            shownStars += (totalStars - shownStars) * Math.min(1, dt * 8);
            if (Math.abs(totalStars - shownStars) < 0.05f) shownStars = totalStars;
            avT = Math.min(1, avT + dt / 0.42f);
            for (int g = 0; g < 8; g++) if (nodePop[g] > 0) {
                float before = nodePop[g];
                nodePop[g] = Math.min(1, nodePop[g] + dt / 0.7f);
                if (before < 0.3f && nodePop[g] >= 0.3f) sparks(nodeX(g), nodeY(g), 20, GROUP_COL[g]);
                if (nodePop[g] >= 1) nodePop[g] = 0;
            }
            if (state != PLAY) return;

            if (mode == LEARN) updateLearn(dt);
            else if (mode == BUBBLE) updateBubbles(dt);
            else updateQuiz(dt);
        }

        private void updateLearn(float dt) {
            slideT = Math.min(1, slideT + dt / 0.45f);
            float before = morph;
            morph = Math.min(1, morph + dt / 1.0f);
            if (!toneDone && morph >= 0.45f) { toneDone = true; toneOf(order[li]); }
            if (before < 0.02f && morph >= 0.02f && morph < 0.5f) sound(Sfx.WHOOSH);
            if (morph >= 1 && !seenRound[li]) {
                seenRound[li] = true;
                int idx = order[li];
                if (!seen[idx]) { seen[idx] = true; saveSeen(); }
                sparks(800, 470, 16, Color.rgb(255, 213, 79));
                pop(800, 190, "★", Color.rgb(255, 213, 79), 70);
                progPulse = 1;
                sound(Sfx.STAR);
            }
        }

        private void updateQuiz(float dt) {
            enterT += dt;
            qShake = Math.max(0, qShake - dt * 2.5f);
            for (int i = 0; i < 3; i++) {
                wobble[i] = Math.max(0, wobble[i] - dt * 1.8f);
                float target = phase == ASK && i == sel ? 1.1f : 1f;
                tileK[i] += (target - tileK[i]) * Math.min(1, dt * 12);
            }
            selX += (tileX(sel) - selX) * Math.min(1, dt * 14);
            if (phase == GOOD) {
                phaseT += dt;
                if (!mergedFx && phaseT >= 0.45f) {
                    mergedFx = true; qSquash = 1;
                    sparks(800, 320, 22, Color.rgb(255, 213, 79));
                    pop(800, 110, "★", Color.rgb(255, 213, 79), 76);
                    progPulse = 1;
                    sound(Sfx.WHOOSH);
                }
                qSquash = Math.max(0, qSquash - dt * 2.2f);
                if (phaseT >= 2.0f) nextQuestion();
            }
        }

        private void updateBubbles(float dt) {
            float maxV = 900, acc = 3400;
            int dir = (holdR ? 1 : 0) - (holdL ? 1 : 0);
            if (dir != 0) catcherV = Math.max(-maxV, Math.min(maxV, catcherV + dir * acc * dt));
            else catcherV *= (float) Math.exp(-9 * dt);
            catcherX += catcherV * dt;
            if (catcherX < 130) { catcherX = 130; catcherV = 0; }
            if (catcherX > 1470) { catcherX = 1470; catcherV = 0; }
            catchSquash = Math.max(0, catchSquash - dt * 2.4f);
            hopT += dt;
            targetT += dt;

            if (finishT > 0) {
                finishT -= dt;
                if (finishT <= 0) {
                    finishRound(wrongs <= 1 ? 3 : wrongs <= 4 ? 2 : 1);
                    return;
                }
            }
            if (!targetReady && finishT <= 0) {
                nextTargetT -= dt;
                if (nextTargetT <= 0) {
                    target = order[caught % 10]; targetReady = true; targetT = 0;
                    sound(Sfx.CLICK);
                }
            }

            float fall = baby ? 72 : 88 + caught * 6;
            float hop = hopOffset();
            for (int i = bubs.size() - 1; i >= 0; i--) {
                Bub b = bubs.get(i);
                b.appear += dt; b.ph += dt; b.noHit -= dt;
                if (b.popping) {
                    b.popT += dt;
                    if (b.popT >= 0.35f) { bubs.remove(i); freeBubs.add(b); }
                    continue;
                }
                if (b.bouncing) {
                    b.vy += 900 * dt;
                    b.x += b.vx * dt;
                    b.vx *= (float) Math.exp(-2 * dt);
                    b.y += b.vy * dt;
                    if (b.vy >= fall) { b.vy = fall; b.bouncing = false; }
                } else {
                    b.vy += (fall - b.vy) * Math.min(1, dt * 2);
                    b.y += b.vy * dt;
                    b.x += (float) Math.sin(b.ph * 1.4f) * 22 * dt;
                }
                b.x = Math.max(90, Math.min(1510, b.x));
                float r = 68;
                if (b.noHit <= 0 && b.y + r > CATCH_Y - 40 + hop && b.y - r < CATCH_Y + 30 + hop && Math.abs(b.x - catcherX) < 125) {
                    if (targetReady && b.ch == target && finishT <= 0) {
                        b.popping = true; b.popT = 0;
                        caught++; catchSquash = 1; progPulse = 1;
                        sparks(b.x, b.y, 18, Color.rgb(129, 212, 250));
                        pop(b.x, b.y - 60, "★", Color.rgb(255, 213, 79), 70);
                        sound(Sfx.RIGHT);
                        targetReady = false;
                        if (caught >= qCount) finishT = 1.3f;
                        else nextTargetT = 0.9f;
                    } else {
                        b.bouncing = true; b.vy = -520; b.vx = (b.x < catcherX ? -1 : 1) * 320; b.noHit = 0.9f;
                        if (targetReady) wrongs++;
                        catchSquash = 0.6f;
                        sound(Sfx.SOFT);
                    }
                }
                if (b.y - r > H + 30) { bubs.remove(i); freeBubs.add(b); }
            }

            spawnT -= dt;
            int maxB = baby ? 3 : 5;
            if (spawnT <= 0 && bubs.size() < maxB && finishT <= 0) {
                spawnT = baby ? 2.1f : 1.5f;
                boolean hasTarget = false;
                for (Bub b : bubs) if (!b.popping && b.ch == target) hasTarget = true;
                int ch;
                if (targetReady && !hasTarget && (sinceTarget >= 1 || random.nextFloat() < 0.5f)) { ch = target; sinceTarget = 0; }
                else {
                    do { ch = group * 10 + random.nextInt(10); } while (ch == target);
                    sinceTarget++;
                }
                Bub b = freeBubs.isEmpty() ? new Bub() : freeBubs.remove(freeBubs.size() - 1);
                float x;
                int tries = 0;
                do { x = 150 + random.nextFloat() * 1300; } while (Math.abs(x - lastSpawnX) < 260 && ++tries < 10);
                lastSpawnX = x;
                b.x = x; b.y = -80; b.vx = 0; b.vy = fall; b.ph = random.nextFloat() * 6; b.ch = ch;
                b.bouncing = false; b.popping = false; b.popT = 0; b.noHit = 0; b.appear = 0;
                bubs.add(b);
            }
        }

        private float hopOffset() { return hopT < 0.4f ? -60 * (float) Math.sin(hopT / 0.4f * Math.PI) : 0; }

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = freeBits.isEmpty() ? new Bit() : freeBits.remove(freeBits.size() - 1);
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 220 + random.nextFloat() * 420;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 3 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 0.95f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n = 7.5625f, d = 2.75f;
            if (t < 1 / d) return n * t * t;
            if (t < 2 / d) { t -= 1.5f / d; return n * t * t + 0.75f; }
            if (t < 2.5 / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
            t -= 2.625f / d; return n * t * t + 0.984375f;
        }
        private static int alpha(int color, float a) { return (color & 0x00FFFFFF) | ((int) (255 * clamp01(a)) << 24); }

        // ------------------------------------------------------------ 坐标

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private float nodeX(int g) { return baby ? BABY_X[g] : NODE_X[g]; }
        private float nodeY(int g) { return baby ? BABY_Y[g] : NODE_Y[g]; }
        private float tileX(int i) { return nChoice == 3 ? 440 + i * 360 : 600 + i * 400; }

        // ------------------------------------------------------------ 绘制

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                skyMap = new LinearGradient(0, 0, 0, h, Color.rgb(178, 235, 242), Color.rgb(197, 225, 165), Shader.TileMode.CLAMP);
                skyPlay = new LinearGradient(0, 0, 0, h, Color.rgb(187, 222, 251), Color.rgb(255, 243, 224), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            boolean onMap = state == MAP || state == MODE || state == RESULT;
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(onMap ? skyMap : skyPlay);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawClouds(c);

            if (onMap) drawMap(c);
            else if (mode == LEARN) drawLearn(c);
            else if (mode == BUBBLE) drawBubbles(c);
            else drawQuiz(c);

            for (Bit b : bits) {
                float a = Math.min(1, b.life / b.max * 1.5f);
                if (b.star) {
                    hz.setTextSize(30 * s);
                    hz.setColor(alpha(b.color, a));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, hz);
                } else {
                    paint.setColor(alpha(b.color, a));
                    c.drawCircle(X(b.x), Y(b.y), 7 * s * (0.5f + 0.5f * a), paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 80 * easeOutCubic(t);
                float a = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
                hz.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                hz.setColor(alpha(Color.BLACK, a * 0.3f));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, hz);
                hz.setColor(alpha(p.color, a));
                c.drawText(p.s, X(p.x), Y(y), hz);
                c.restore();
            }
            drawHud(c, w, h);
            if (state == MODE || state == PAUSE || state == RESULT) {
                if (cardT > 0) drawCard(c, w, h);
            }
        }

        private void drawClouds(Canvas c) {
            paint.setColor(Color.argb(200, 255, 255, 255));
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 470 + time * (10 + i * 4)) % 2000) - 200, cy = 70 + (i % 2) * 70;
                c.drawCircle(X(cx), Y(cy), 28 * s, paint);
                c.drawCircle(X(cx + 34), Y(cy - 14), 38 * s, paint);
                c.drawCircle(X(cx + 72), Y(cy), 28 * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 72), Y(cy + 28));
                c.drawRect(rect, paint);
            }
        }

        /** 图慢慢变成字：m=0 是图，m=1 是字。坐标是虚拟画布的。 */
        private void drawMorph(Canvas c, int idx, float cx, float cy, float size, float m, float alpha) {
            float pm = clamp01(m);
            float pa = (1 - easeInCubic(clamp01(pm * 1.3f))) * alpha;
            float ps = 1 - 0.45f * easeInOutCubic(pm);
            float cm = clamp01((pm - 0.3f) / 0.7f);
            float ca = easeOutCubic(cm) * alpha;
            float cs = 0.5f + 0.5f * easeOutBack(cm);
            c.save();
            c.translate(X(cx), Y(cy));
            c.scale(s, s);
            if (pa > 0.01f) {
                float half = size * 0.6f;
                if (pa < 0.99f) c.saveLayerAlpha(-half, -half, half, half, (int) (255 * pa));
                else c.save();
                float k = size / 200f * ps;
                c.scale(k, k);
                pics.draw(c, idx, time);
                c.restore();
            }
            if (ca > 0.01f) {
                hz.setTextSize(size * 0.8f * cs);
                hz.setColor(alpha(INK, ca));
                c.drawText(Pics.ch(idx), 0, size * 0.29f * cs, hz);
            }
            float sp = (float) Math.sin(pm * Math.PI);
            if (sp > 0.05f && pm < 0.999f) {   // 变身时一圈转着的小亮点
                for (int k = 0; k < 8; k++) {
                    double a = k * Math.PI / 4 + time * 4;
                    float rr = size * (0.38f + 0.1f * sp);
                    paint.setColor(alpha(Color.rgb(255, 202, 40), sp * alpha));
                    c.drawCircle((float) Math.cos(a) * rr, (float) Math.sin(a) * rr, 8 * sp, paint);
                }
            }
            c.restore();
        }

        private void cardBox(Canvas c, float cx, float cy, float size, int fill, float rad) {
            paint.setColor(Color.argb(45, 0, 0, 0));
            rect.set(X(cx - size / 2 + 6), Y(cy - size / 2 + 10), X(cx + size / 2 + 6), Y(cy + size / 2 + 10));
            c.drawRoundRect(rect, rad * s, rad * s, paint);
            paint.setColor(fill);
            rect.set(X(cx - size / 2), Y(cy - size / 2), X(cx + size / 2), Y(cy + size / 2));
            c.drawRoundRect(rect, rad * s, rad * s, paint);
        }

        private void tianGrid(Canvas c, float cx, float cy, float size, float a) {
            if (a <= 0.01f) return;
            c.save();
            c.translate(X(cx), Y(cy));
            c.scale(s, s);
            float hs = size / 2;
            grid.setAlpha((int) (110 * a));
            c.drawLine(-hs, 0, hs, 0, grid);
            c.drawLine(0, -hs, 0, hs, grid);
            c.drawLine(-hs, -hs, hs, hs, grid);
            c.drawLine(-hs, hs, hs, -hs, grid);
            c.restore();
        }

        private void label(Canvas c, String str, float x, float y, float size, int color) {
            text.setTextSize(size * s);
            text.setColor(color);
            c.drawText(str, X(x), Y(y), text);
        }

        // ---------------------------------------------------- 地图

        private void drawMap(Canvas c) {
            // 小路
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(34 * s);
            paint.setColor(Color.rgb(255, 236, 179));
            path.reset();
            path.moveTo(X(nodeX(0)), Y(nodeY(0)));
            for (int g = 1; g < groups; g++) {
                float px = nodeX(g - 1), py = nodeY(g - 1), nx = nodeX(g), ny = nodeY(g);
                if (py != ny) {   // 拐弯：画个半圆弧
                    float bulge = px > 800 ? 170 : -170;
                    path.cubicTo(X(px + bulge), Y(py), X(nx + bulge), Y(ny), X(nx), Y(ny));
                } else path.lineTo(X(nx), Y(ny));
            }
            c.drawPath(path, paint);
            paint.setStrokeWidth(6 * s);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);

            // 小花草装饰
            for (int i = 0; i < 18; i++) {
                float fx = (i * 389 % 1520) + 40, fy = 250 + (i * 211 % 560);
                boolean near = false;
                for (int g = 0; g < groups; g++) if (Math.abs(fx - nodeX(g)) < 150 && Math.abs(fy - nodeY(g)) < 140) near = true;
                if (near) continue;
                paint.setColor(i % 3 == 0 ? Color.rgb(255, 245, 157) : i % 3 == 1 ? Color.WHITE : Color.rgb(248, 187, 208));
                for (int p = 0; p < 5; p++) {
                    double a = p * Math.PI * 2 / 5 + time * 0.3;
                    c.drawCircle(X(fx + (float) Math.cos(a) * 9), Y(fy + (float) Math.sin(a) * 9), 7 * s, paint);
                }
                paint.setColor(Color.rgb(255, 193, 7));
                c.drawCircle(X(fx), Y(fy), 5 * s, paint);
            }

            for (int g = 0; g < groups; g++) drawNode(c, g);
            drawAvatar(c);

            // 标题
            hz.setTextSize(78 * s);
            hz.setColor(Color.argb(60, 0, 0, 0));
            c.drawText("认字卡片", X(800) + 4 * s, Y(150) + 4 * s, hz);
            hz.setColor(Color.rgb(230, 81, 0));
            c.drawText("认字卡片", X(800), Y(150), hz);

            // 当前关的 10 个字：认识过的有颜色
            if (state == MAP) {
                float y0 = 846, step = 92, x0 = 800 - step * 4.5f;
                for (int i = 0; i < 10; i++) {
                    int idx = mapSel * 10 + i;
                    float x = x0 + i * step, k = easeOutBack(clamp01(cardT * 2 - i * 0.06f));
                    c.save();
                    c.scale(k, k, X(x), Y(y0));
                    paint.setColor(seen[idx] ? CREAM : Color.argb(150, 255, 255, 255));
                    rect.set(X(x - 38), Y(y0 - 38), X(x + 38), Y(y0 + 38));
                    c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                    hz.setTextSize(52 * s);
                    hz.setColor(seen[idx] ? GROUP_COL[mapSel] : Color.argb(120, 120, 120, 120));
                    c.drawText(Pics.ch(idx), X(x), Y(y0 + 18), hz);
                    c.restore();
                }
                // OK 提示
                float bob = (float) Math.sin(time * 4) * 6;
                paint.setColor(Color.argb(200, 46, 125, 50));
                c.drawCircle(X(nodeX(mapSel) + 92), Y(nodeY(mapSel) + 70 + bob), 34 * s, paint);
                label(c, "OK", nodeX(mapSel) + 92, nodeY(mapSel) + 80 + bob, 28, Color.WHITE);
            }
        }

        private void drawNode(Canvas c, int g) {
            float x = nodeX(g), y = nodeY(g);
            boolean open = unlocked(g) && (nodePop[g] == 0 || nodePop[g] > 0.3f);
            boolean selNode = g == mapSel;
            float k = selNode ? 1.08f + 0.03f * (float) Math.sin(time * 4) : 1f;
            if (nodePop[g] > 0) k *= nodePop[g] < 0.3f ? 1 - 0.3f * easeInCubic(nodePop[g] / 0.3f) : 0.7f + 0.3f * easeOutBack((nodePop[g] - 0.3f) / 0.7f);
            float sx = g == nodeShakeIdx ? (float) Math.sin(nodeShake * 30) * 14 * nodeShake : 0;
            c.save();
            c.translate(sx * s, 0);
            c.scale(k, k, X(x), Y(y));
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(X(x - 96), Y(y + 52), X(x + 96), Y(y + 96));
            c.drawOval(rect, paint);
            if (selNode) {
                paint.setColor(Color.argb((int) (90 + 60 * Math.sin(time * 5)), 255, 241, 118));
                c.drawCircle(X(x), Y(y), 104 * s, paint);
            }
            int col = open ? GROUP_COL[g] : Color.rgb(176, 190, 197);
            paint.setColor(col);
            c.drawCircle(X(x), Y(y), 86 * s, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            c.drawCircle(X(x - 22), Y(y - 26), 40 * s, paint);
            if (open) {
                hz.setTextSize(96 * s);
                hz.setColor(Color.WHITE);
                c.drawText(Pics.ch(g * 10), X(x), Y(y + 34), hz);
                // 这一关拿到的星星（最多 12 颗，用 4 个小星表示每种玩法的最好成绩）
                int gs = groupStars(g);
                String st = "★ " + gs;
                text.setTextSize(30 * s);
                float pw = text.measureText("★ 88") + 30 * s;
                paint.setColor(Color.argb(150, 0, 0, 0));
                rect.set(X(x) - pw / 2, Y(y + 64), X(x) + pw / 2, Y(y + 108));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(st, X(x) - pw / 2 + 15 * s, Y(y + 97), text);
                text.setTextAlign(Paint.Align.CENTER);
            } else {
                hz.setTextSize(70 * s);
                hz.setColor(Color.WHITE);
                c.drawText("🔒", X(x), Y(y + 24), hz);
            }
            c.restore();
        }

        private void drawAvatar(Canvas c) {
            float t = easeInOutCubic(avT);
            float tx = nodeX(mapSel), ty = nodeY(mapSel);
            float x = avFromX + (tx - avFromX) * t, y = avFromY + (ty - avFromY) * t;
            if (avFromX == 0 && avFromY == 0) { x = tx; y = ty; }
            float hop = avT < 1 ? -90 * (float) Math.sin(avT * Math.PI) : -6 * Math.abs((float) Math.sin(time * 3));
            float sq = avT < 1 ? 0 : 0.04f * (float) Math.sin(time * 6);
            drawPanda(c, x - 70, y - 110 + hop, 1, sq);
        }

        private void drawPanda(Canvas c, float x, float y, float k, float sq) {
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k * (1 + sq), s * k * (1 - sq));
            int black = Color.rgb(50, 50, 50);
            paint.setColor(black);
            c.drawCircle(-30, -30, 15, paint);
            c.drawCircle(30, -30, 15, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(0, 0, 42, paint);
            paint.setColor(black);
            rect.set(-28, -12, -8, 12); c.save(); c.rotate(-25, -18, 0); c.drawOval(rect, paint); c.restore();
            rect.set(8, -12, 28, 12); c.save(); c.rotate(25, 18, 0); c.drawOval(rect, paint); c.restore();
            paint.setColor(Color.WHITE);
            c.drawCircle(-16, -2, 4, paint);
            c.drawCircle(16, -2, 4, paint);
            paint.setColor(black);
            rect.set(-7, 10, 7, 19); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(255, 171, 145));
            c.drawCircle(-26, 16, 6, paint);
            c.drawCircle(26, 16, 6, paint);
            c.restore();
        }

        // ---------------------------------------------------- 学一学

        private void drawLearn(Canvas c) {
            float e = easeOutCubic(slideT);
            float off = slideDir * (1 - e) * 560;
            // 两边露出前后两张小卡片
            for (int d = -1; d <= 1; d += 2) {
                int j = li + d;
                if (j < 0 || j > 9) continue;
                float x = 800 + d * 560 + off;
                cardBox(c, x, 470, 260, Color.argb(170, 255, 248, 231), 30);
                drawMorph(c, order[j], x, 470, 200, seenRound[j] ? 1 : 0, 0.55f);
            }
            float x = 800 + off;
            cardBox(c, x, 470, 540, CREAM, 44);
            float m = clamp01(morph);
            tianGrid(c, x, 490, 440, easeOutCubic(clamp01((m - 0.4f) / 0.6f)));
            drawMorph(c, order[li], x, 490, 420, m, 1);
            // 拼音（小字）
            float pa = easeOutCubic(clamp01((m - 0.5f) / 0.5f));
            label(c, Pics.PY[order[li]], x, 262, 50, alpha(Color.rgb(0, 137, 123), pa));
            // 字出来后，左上角留一张小图，图和字对得上
            if (m > 0.8f) {
                float k = easeOutBack(clamp01((m - 0.8f) / 0.2f));
                c.save();
                c.scale(k, k, X(x - 200), Y(270));
                cardBox(c, x - 200, 270, 110, Color.WHITE, 22);
                drawMorph(c, order[li], x - 200, 270, 90, 0, 1);
                c.restore();
            }
            // ◀ ▶ 提示
            float bob = (float) Math.sin(time * 5) * 10;
            if (li > 0) arrowHint(c, 130 - bob, 470, -1);
            arrowHint(c, 1470 + bob, 470, 1);
            // OK 再看一次
            paint.setColor(Color.argb(200, 46, 125, 50));
            c.drawCircle(X(800), Y(812), 38 * s, paint);
            label(c, "OK", 800, 822, 30, Color.WHITE);
            hz.setTextSize(40 * s);
            hz.setColor(Color.WHITE);
            c.drawText("🔊", X(870), Y(826), hz);
        }

        private void arrowHint(Canvas c, float x, float y, int dir) {
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(X(x), Y(y), 52 * s, paint);
            paint.setColor(Color.rgb(255, 152, 0));
            path.reset();
            path.moveTo(X(x + dir * 26), Y(y));
            path.lineTo(X(x - dir * 16), Y(y - 28));
            path.lineTo(X(x - dir * 16), Y(y + 28));
            path.close();
            c.drawPath(path, paint);
        }

        // ---------------------------------------------------- 看图找字 / 看字找图

        private void drawQuiz(Canvas c) {
            float qk = easeOutBack(clamp01(enterT / 0.4f));
            float rot = (float) Math.sin(qShake * 22) * 7 * qShake;
            float sq = qSquash > 0 ? (float) Math.sin((1 - qSquash) * Math.PI * 3) * 0.12f * qSquash : 0;
            c.save();
            c.rotate(rot, X(800), Y(330));
            c.scale(qk * (1 + sq), qk * (1 - sq), X(800), Y(330));
            cardBox(c, 800, 330, 420, CREAM, 40);
            float mt = phase == GOOD ? easeInOutCubic(clamp01((phaseT - 0.45f) / 0.85f)) : 0;
            float m = mode == P2C ? mt : 1 - mt;
            tianGrid(c, 800, 340, 340, mode == P2C ? mt : 1 - mt);
            drawMorph(c, answer, 800, 340, 330, m, 1);
            if (mode == C2P || phase == GOOD) {   // 拼音：看字找图一直有；看图找字答对后才出来
                float pa = mode == C2P ? 1 - mt : mt;
                label(c, Pics.PY[answer], 800, 165, 40, alpha(Color.rgb(0, 137, 123), pa));
            }
            c.restore();

            // 选项
            for (int i = 0; i < nChoice; i++) {
                float e = easeOutBack(clamp01((enterT - 0.15f - i * 0.08f) / 0.4f));
                float x = tileX(i), y = 715 + (1 - e) * 320, k = tileK[i], a = 1;
                if (phase == GOOD) {
                    if (i == goodIdx) {
                        float t = easeInOutCubic(clamp01(phaseT / 0.45f));
                        x += (800 - x) * t; y += (340 - y) * t;
                        k = k + (0.6f - k) * t;
                        a = 1 - clamp01((phaseT - 0.3f) / 0.15f);
                    } else {
                        float t = clamp01(phaseT / 0.3f);
                        a = 1 - easeOutCubic(t);
                        y += 60 * easeInCubic(t);
                    }
                }
                if (a <= 0.01f) continue;
                if (dim[i]) a *= 0.45f;
                float wob = (float) Math.sin(wobble[i] * 26) * 10 * wobble[i];
                c.save();
                c.rotate(wob, X(x), Y(y + 130));
                c.scale(k, k, X(x), Y(y));
                if (a < 0.99f) c.saveLayerAlpha(X(x - 150), Y(y - 150), X(x + 150), Y(y + 150), (int) (255 * a));
                if (i == sel && phase == ASK) {
                    paint.setColor(Color.argb((int) (150 + 80 * Math.sin(time * 6)), 255, 213, 79));
                    rect.set(X(x - 142), Y(y - 142), X(x + 142), Y(y + 142));
                    c.drawRoundRect(rect, 40 * s, 40 * s, paint);
                }
                cardBox(c, x, y, 250, Color.WHITE, 34);
                if (mode == P2C) {
                    hz.setTextSize(170 * s);
                    hz.setColor(INK);
                    c.drawText(Pics.ch(choices[i]), X(x), Y(y + 60), hz);
                } else drawMorph(c, choices[i], x, y, 200, 0, 1);
                if (a < 0.99f) c.restore();
                c.restore();
            }
            // 选择指示：上下跳的小手指
            if (phase == ASK && enterT > 0.4f) {
                float bob = Math.abs((float) Math.sin(time * 5)) * 14;
                paint.setColor(Color.rgb(255, 112, 67));
                path.reset();
                path.moveTo(X(selX), Y(560 - bob));
                path.lineTo(X(selX - 24), Y(528 - bob));
                path.lineTo(X(selX + 24), Y(528 - bob));
                path.close();
                c.drawPath(path, paint);
            }
        }

        // ---------------------------------------------------- 接泡泡

        private void drawBubbles(Canvas c) {
            // 草地
            paint.setColor(Color.rgb(174, 213, 129));
            rect.set(0, Y(850), getWidth(), getHeight());
            c.drawRect(rect, paint);

            for (Bub b : bubs) drawBub(c, b);

            // 篮子
            float hop = hopOffset();
            float sq = catchSquash > 0 ? (float) Math.sin((1 - catchSquash) * Math.PI * 3) * 0.16f * catchSquash : 0;
            float tilt = catcherV / 900f * 8;
            paint.setColor(Color.argb(50, 0, 0, 0));
            float shw = 1 + hop / 200;
            rect.set(X(catcherX - 120 * shw), Y(856), X(catcherX + 120 * shw), Y(884));
            c.drawOval(rect, paint);
            c.save();
            c.translate(X(catcherX), Y(CATCH_Y + 50 + hop));
            c.rotate(tilt);
            c.scale(s * (1 + sq), s * (1 - sq));
            drawBasket(c);
            c.restore();

            // 要找的字：上面一张小卡片（图 + 拼音）
            if (targetReady || finishT > 0) {
                float k = targetReady ? easeOutBack(clamp01(targetT / 0.45f)) : 1;
                c.save();
                c.scale(k, k, X(800), Y(130));
                paint.setColor(Color.argb(45, 0, 0, 0));
                rect.set(X(800 - 210 + 6), Y(40 + 8), X(800 + 210 + 6), Y(220 + 8));
                c.drawRoundRect(rect, 36 * s, 36 * s, paint);
                paint.setColor(CREAM);
                rect.set(X(800 - 210), Y(40), X(800 + 210), Y(220));
                c.drawRoundRect(rect, 36 * s, 36 * s, paint);
                if (targetReady) {
                    drawMorph(c, target, 700, 130, 150, 0, 1);
                    label(c, Pics.PY[target], 900, 120, 50, Color.rgb(0, 137, 123));
                    hz.setTextSize(44 * s);
                    hz.setColor(INK);
                    c.drawText("🔍", X(900), Y(190), hz);
                } else {
                    hz.setTextSize(90 * s);
                    hz.setColor(Color.rgb(255, 179, 0));
                    c.drawText("★★★", X(800), Y(162), hz);
                }
                c.restore();
            }
        }

        private void drawBub(Canvas c, Bub b) {
            float r = 68, k = easeOutBack(clamp01(b.appear / 0.4f)), a = 1;
            if (b.popping) { float t = b.popT / 0.35f; k = 1 + 0.5f * easeOutCubic(t); a = 1 - t; }
            float wob = (float) Math.sin(b.ph * 3) * 0.04f;
            c.save();
            c.translate(X(b.x), Y(b.y));
            c.scale(s * k * (1 + wob), s * k * (1 - wob));
            paint.setColor(alpha(Color.rgb(129, 212, 250), 0.55f * a));
            c.drawCircle(0, 0, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5);
            paint.setColor(alpha(Color.WHITE, 0.9f * a));
            c.drawCircle(0, 0, r, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(alpha(Color.WHITE, 0.8f * a));
            rect.set(-r * 0.6f, -r * 0.7f, -r * 0.2f, -r * 0.4f);
            c.drawOval(rect, paint);
            if (!b.popping) {
                hz.setTextSize(86);
                hz.setColor(alpha(INK, a));
                c.drawText(Pics.ch(b.ch), 0, 30, hz);
            }
            c.restore();
        }

        private void drawBasket(Canvas c) {
            // 原点在篮子口中间
            paint.setColor(Color.rgb(161, 110, 60));
            path.reset();
            path.moveTo(-118, 0); path.lineTo(118, 0); path.lineTo(92, 92); path.lineTo(-92, 92); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(188, 136, 80));
            for (int i = 0; i < 4; i++) {
                rect.set(-110 + i * 6, 14 + i * 20, 110 - i * 6, 24 + i * 20);
                c.drawRoundRect(rect, 5, 5, paint);
            }
            paint.setColor(Color.rgb(121, 78, 40));
            rect.set(-128, -14, 128, 12);
            c.drawRoundRect(rect, 12, 12, paint);
            // 笑脸
            paint.setColor(Color.rgb(62, 39, 35));
            c.drawCircle(-30, 46, 7, paint);
            c.drawCircle(30, 46, 7, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5);
            rect.set(-18, 48, 18, 72);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(255, 171, 145));
            c.drawCircle(-52, 62, 8, paint);
            c.drawCircle(52, 62, 8, paint);
        }

        // ---------------------------------------------------- HUD

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {   // 固定宽度：文字靠左，位数变化时不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            float size = h * 0.038f, cy = h * 0.06f, left = w * 0.03f;
            String a = "★ " + Math.round(shownStars);
            float wa = Math.max(pw("★ 888", size), pw(a, size));
            pill(c, left + wa / 2, cy, a, size, Color.rgb(255, 213, 79), 1 + 0.08f * (float) Math.sin(starPulse * Math.PI), wa);
            float y2 = cy + size * 2.1f;
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, y2, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
            // 地图上：右上角显示音乐 / 音效开关
            if (state == MAP) {
                float right = w * 0.97f;
                String ms = "▲ " + (musicOn ? "🎵" : "🔇") + "   ▼ " + (soundOn ? "🔊" : "🔈");
                float wm = pw("▲ 🎵   ▼ 🔊", size);
                pill(c, right - wm / 2, cy, ms, size, Color.WHITE, 1, wm);
            }
            // 游戏中：右上角一排进度圆点
            if (state == PLAY || state == PAUSE) {
                int n = qCount, done = mode == LEARN ? countSeenRound() : mode == BUBBLE ? caught : Math.max(0, qi + (phase == GOOD && mergedFx ? 1 : 0));
                float r = h * 0.014f, gap = r * 3.2f, right = w * 0.97f;
                float x0 = right - gap * (n - 1) - r;
                paint.setColor(Color.argb(90, 0, 0, 0));
                rect.set(x0 - r * 2, cy - r * 2, right + r, cy + r * 2);
                c.drawRoundRect(rect, r * 2, r * 2, paint);
                for (int i = 0; i < n; i++) {
                    boolean on = mode == LEARN ? seenRound[i] : i < done;
                    float k = on && i == done - 1 ? 1 + 0.35f * (float) Math.sin(progPulse * Math.PI) : 1;
                    paint.setColor(on ? Color.rgb(255, 213, 79) : Color.argb(120, 255, 255, 255));
                    c.drawCircle(x0 + i * gap, cy, r * k, paint);
                }
            }
        }

        private int countSeenRound() { int n = 0; for (boolean b : seenRound) if (b) n++; return n; }

        // ---------------------------------------------------- 卡片

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = state == MODE ? 1300 : 860, ch = state == MODE ? 640 : 560;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(800), Y(450));
            paint.setColor(Color.argb(242, 46, 34, 30));
            rect.set(X(800 - cw / 2), Y(450 - ch / 2), X(800 + cw / 2), Y(450 + ch / 2));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            float top = 450 - ch / 2;
            if (state == MODE) drawModeCard(c, top);
            else if (state == PAUSE) {
                hz.setTextSize(80 * s); hz.setColor(Color.rgb(255, 213, 79));
                c.drawText("暂停", X(800), Y(top + 130), hz);
                label(c, "OK 继续", 800, top + 240, 46, Color.WHITE);
                label(c, "◀ 回地图　　返回 退出", 800, top + 320, 36, Color.argb(220, 255, 255, 255));
            } else drawResultCard(c, top);
            label(c, "▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), 800, top + ch - 40, 28, Color.argb(190, 255, 255, 255));
            c.restore();
        }

        private void drawModeCard(Canvas c, float top) {
            // 这一关的 10 个字
            float step = 96, x0 = 800 - step * 4.5f;
            for (int i = 0; i < 10; i++) {
                int idx = group * 10 + i;
                hz.setTextSize(64 * s);
                hz.setColor(seen[idx] ? GROUP_COL[group] : Color.argb(170, 255, 255, 255));
                c.drawText(Pics.ch(idx), X(x0 + i * step), Y(top + 100), hz);
            }
            int ic = group * 10 + ((int) (time / 2.2f) % 10);   // 图标上轮流换字
            for (int m = 0; m < 4; m++) {
                float x = 800 + (m - 1.5f) * 300, y = top + 300;
                boolean on = m == modeSel;
                float k = on ? 1.12f + 0.02f * (float) Math.sin(time * 5) : 0.95f;
                c.save();
                c.scale(k, k, X(x), Y(y));
                if (on) {
                    paint.setColor(Color.argb((int) (170 + 60 * Math.sin(time * 6)), 255, 213, 79));
                    rect.set(X(x - 128), Y(y - 128), X(x + 128), Y(y + 128));
                    c.drawRoundRect(rect, 36 * s, 36 * s, paint);
                }
                paint.setColor(CREAM);
                rect.set(X(x - 118), Y(y - 118), X(x + 118), Y(y + 118));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                float loop = (time % 2.2f) / 2.2f;
                if (m == LEARN) {
                    float mm = clamp01((loop - 0.2f) / 0.5f);
                    drawMorph(c, ic, x, y, 170, mm, 1);
                } else if (m == P2C || m == C2P) {
                    boolean picFirst = m == P2C;
                    drawMorph(c, ic, x - 58, y - 20, 90, picFirst ? 0 : 1, 1);
                    drawMorph(c, ic, x + 58, y + 30, 90, picFirst ? 1 : 0, 1);
                    paint.setColor(Color.rgb(255, 112, 67));
                    path.reset();
                    path.moveTo(X(x + 18), Y(y + 4)); path.lineTo(X(x - 6), Y(y - 20)); path.lineTo(X(x - 10), Y(y + 10)); path.close();
                    c.drawPath(path, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6 * s);
                    paint.setColor(Color.rgb(255, 112, 67));
                    c.drawLine(X(x - 30), Y(y - 26), X(x + 10), Y(y + 2), paint);
                    paint.setStyle(Paint.Style.FILL);
                } else {
                    for (int b = 0; b < 3; b++) {
                        float bx = x - 60 + b * 60, by = y - 50 + ((time * 50 + b * 40) % 100);
                        paint.setColor(Color.argb(150, 129, 212, 250));
                        c.drawCircle(X(bx), Y(by), 30 * s, paint);
                        hz.setTextSize(34 * s); hz.setColor(INK);
                        c.drawText(Pics.ch(group * 10 + b), X(bx), Y(by + 12), hz);
                    }
                    c.save();
                    c.translate(X(x), Y(y + 78));
                    c.scale(s * 0.42f, s * 0.42f);
                    drawBasket(c);
                    c.restore();
                }
                c.restore();
                // 这个玩法的最好成绩
                int bst = best[group * 4 + m];
                for (int i = 0; i < 3; i++) {
                    hz.setTextSize(44 * s);
                    hz.setColor(i < bst ? Color.rgb(255, 213, 79) : Color.argb(80, 255, 255, 255));
                    c.drawText("★", X(x - 46 + i * 46), Y(y + 180), hz);
                }
            }
            String[] names = {"学一学", "看图找字", "看字找图", "接泡泡"};
            label(c, names[modeSel], 800, top + 555, 40, Color.WHITE);
            float bob = (float) Math.sin(time * 4) * 4;
            label(c, "◀ ▶　OK", 800, top + 600 + bob * 0, 30, Color.argb(200, 178, 255, 89));
        }

        private void drawResultCard(Canvas c, float top) {
            String[] words = {"加油！", "很好！", "真棒！"};
            hz.setTextSize(84 * s);
            hz.setColor(Color.rgb(178, 255, 89));
            c.drawText(words[resultStars - 1], X(800), Y(top + 110), hz);
            for (int i = 0; i < 3; i++) {
                float st = clamp01((resT - 0.45f - i * 0.25f) / 0.35f);
                float k = i < resultStars ? easeOutBack(st) : 1;
                float x = 680 + i * 120, y = top + 250 - (i == 1 ? 24 : 0);
                hz.setTextSize(110 * s);
                hz.setColor(Color.argb(70, 255, 255, 255));
                c.drawText("★", X(x), Y(y + 38), hz);
                if (i < resultStars && k > 0.01f) {
                    c.save();
                    c.scale(k, k, X(x), Y(y));
                    hz.setColor(Color.rgb(255, 213, 79));
                    c.drawText("★", X(x), Y(y + 38), hz);
                    c.restore();
                }
            }
            // 贴纸：这一关里的一个字的小图
            float sk = easeOutBounce(clamp01((resT - 1.3f) / 0.6f));
            if (resT > 1.3f) {
                c.save();
                c.rotate(-8 + (float) Math.sin(time * 2) * 3, X(800), Y(top + 390));
                c.scale(sk, sk, X(800), Y(top + 390));
                paint.setColor(Color.WHITE);
                rect.set(X(800 - 82), Y(top + 390 - 82), X(800 + 82), Y(top + 390 + 82));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                drawMorph(c, sticker, 800, top + 390, 130, 0, 1);
                c.restore();
                if (newBest) label(c, "新纪录！", 1020, top + 400, 36, Color.rgb(255, 213, 79));
            }
            label(c, "OK", 800, top + 500, 40, Color.WHITE);
        }
    }
}
