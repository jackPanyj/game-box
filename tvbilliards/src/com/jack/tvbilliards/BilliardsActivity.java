package com.jack.tvbilliards;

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
import java.util.Iterator;
import java.util.Random;

/**
 * 桌球（俯视台球）：◀ ▶ 转动球杆瞄准（按住越转越快），▲ ▼ 微调；按住 OK 蓄力，松开出杆。
 * 瞄准线会画出白球第一个碰到的球的位置（虚影球）和被撞球的走向。
 * 模式：练习（把所有球打进袋，杆数越少越好）、8 号球对电脑、8 号球两人对战（遥控器 1P，手柄 2P）。
 * 8 号球规则（简化）：先进哪种球就归你（实心 1~7 / 花色 9~15），打进自己的球可以接着打，
 * 白球进袋或先碰到对方的球算犯规换人；自己的球都打完再打进 8 号球就赢。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：袋口更大、瞄准线更长（还会画出反弹线）、练习只有 6 颗球、
 * 电脑打得不准，8 号球只有白球进袋算犯规、8 号球提前进袋不会直接输。
 */
public class BilliardsActivity extends Activity {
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

    private static boolean fromPad(KeyEvent e) {
        int s = e.getSource();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (game.keyDown(keyCode, event.getRepeatCount(), fromPad(event))) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode, fromPad(event))) return true;
        return super.onKeyUp(keyCode, event);
    }

    // ---- 手柄十字键 / 左摇杆 → 方向（算作手柄输入）----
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
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir], true);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, AIM = 1, STRIKE = 2, ROLL = 3, PAUSE = 4, OVER = 5;
        private static final int PRACTICE = 0, VS_CPU = 1, VS_2P = 2;
        private static final String[] MODE_NAMES = {"练习：全部打进", "8 号球：对电脑", "8 号球：两人对战"};
        private static final float MINV = 120, MAXV = 2400, STRIKE_T = 0.12f, FINE = (float) Math.toRadians(0.35);
        private static final int[] BALL_COLORS = {Color.WHITE,
                Color.rgb(255, 202, 40), Color.rgb(30, 136, 229), Color.rgb(229, 57, 53), Color.rgb(142, 36, 170),
                Color.rgb(251, 140, 0), Color.rgb(67, 160, 71), Color.rgb(141, 51, 51), Color.rgb(33, 33, 33)};
        // 8 号球摆法：8 在第三排中间，最后一排两角一实一花
        private static final int[] RACK15 = {1, 9, 2, 10, 8, 3, 11, 4, 12, 5, 6, 13, 7, 14, 15};
        private static final int[] RACK6 = {1, 2, 3, 4, 5, 6};

        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Physics ph = new Physics();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, padSeen;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String sfxKey = baby ? "_baby" : "";

        private int state = TITLE, pausedFrom = AIM, mode = PRACTICE;
        private float time, cardT, shake;
        // 瞄准和蓄力
        private float aim = (float) Math.PI, shownAim = aim, aimVel, holdT;
        private boolean holdL, holdR, charging;
        private float chargeT, power, shownPower, strikeT, strikePower, cueFade;
        // 比赛
        private int turn, shots, best, winner = -1, cpuWins;
        private final int[] group = new int[2];   // 0 未分组，1 实心，2 花色
        private boolean breakShot;
        private final int[] potOrder = new int[16];
        private int potOrderN;
        private final float[] sinkT = new float[16], sinkX = new float[16], sinkY = new float[16];
        private final int[] tray = new int[16];
        private final float[] trayT = new float[16];
        private int trayN;
        private String overTitle = "", overSub = "";
        private float turnPulse, scorePulse;
        private float sfxGap;
        // 电脑
        private int aiPhase;
        private float aiT, aiFrom, aiTo, aiPower, aiHold;
        // 横幅提示
        private String banner;
        private int bannerColor;
        private float bannerT = 9;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("billiards", Context.MODE_PRIVATE);
            best = prefs.getInt("best" + sfxKey, 0);
            cpuWins = prefs.getInt("cpuwins" + sfxKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.max(0, Math.min(2, prefs.getInt("mode", 0)));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            dash.setStyle(Paint.Style.STROKE);
            dash.setStrokeCap(Paint.Cap.ROUND);
            dash.setPathEffect(new DashPathEffect(new float[]{14, 12}, 0));
            ph.setPockets(baby ? 46 : 34);
            rack();
            for (int i = 0; i < 16; i++) sinkT[i] = -1;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void rack() {
            for (int i = 0; i < Physics.MAX; i++) { ph.on[i] = false; ph.vx[i] = 0; ph.vy[i] = 0; sinkT[i] = -1; }
            float w = ph.right - ph.left, cy = (ph.top + ph.bottom) / 2;
            ph.place(0, ph.left + w * 0.25f, cy);
            int[] order = mode == PRACTICE && baby ? RACK6 : RACK15;
            float fx = ph.left + w * 0.72f, R = ph.R;
            int k = 0;
            for (int row = 0; k < order.length; row++)
                for (int j = 0; j <= row && k < order.length; j++)
                    ph.place(order[k++], fx + row * (2 * R * 0.866f + 0.6f), cy + (j - row / 2f) * (2 * R + 0.6f));
            trayN = 0;
            aim = (float) 0; shownAim = aim;
        }

        private void newGame() {
            rack();
            bits.clear(); pops.clear();
            turn = 0; group[0] = group[1] = 0; shots = 0; winner = -1; newRecord = false;
            breakShot = true;
            aimVel = 0; charging = false; power = 0; shownPower = 0; holdL = holdR = false;
            state = AIM;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            startTurn(false);
        }

        private boolean cpuTurn() { return mode == VS_CPU && turn == 1; }

        private String who(int p) { return p == 0 ? "1P" : mode == VS_CPU ? "电脑" : "2P"; }

        private void startTurn(boolean changed) {
            aimVel = 0; charging = false; power = 0; holdL = holdR = false;
            turnPulse = 1;
            if (mode != PRACTICE && changed) {
                showBanner(cpuTurn() ? "轮到电脑啦" : "轮到 " + who(turn) + " 啦", turn == 0 ? Color.rgb(255, 213, 79) : Color.rgb(129, 212, 250));
                sound(Sfx.TURN);
            }
            if (cpuTurn()) { aiPhase = 0; aiT = 0; }
        }

        private void showBanner(String s, int color) { banner = s; bannerColor = color; bannerT = 0; }

        void onLeave() {
            hidden = true;
            if (state == AIM || state == STRIKE || state == ROLL) pause();
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void pause() {
            pausedFrom = state == STRIKE ? AIM : state;
            if (state == STRIKE) { charging = false; power = 0; }
            state = PAUSE; cardT = 0;
            charging = false; holdL = holdR = false;
            if (music != null) music.pause();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == AIM || state == STRIKE || state == ROLL) { pause(); sound(Sfx.CLICK); return false; }
            if (state == OVER || state == PAUSE) {
                if (state == PAUSE) { /* 暂停卡片上再按返回：退出 */ return true; }
                state = TITLE; cardT = 0; rack(); return false;
            }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        /** 双人模式：遥控器给 1P、手柄给 2P；一直没见到手柄时，遥控器两边都能打。 */
        private boolean canControl(boolean pad) {
            if (cpuTurn()) return false;
            if (mode != VS_2P || !padSeen) return true;
            return turn == 0 ? !pad : pad;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (pad) padSeen = true;
            if (state == AIM) {
                if (!canControl(pad)) return isOk(k) || isDir(k);
                if (isOk(k)) {
                    if (repeat == 0 && !charging) { charging = true; chargeT = 0; power = 0; }
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: holdL = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: holdR = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP: aim -= FINE; tick(); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: aim += FINE; tick(); return true;
                }
                return false;
            }
            if (state == STRIKE || state == ROLL) return isOk(k) || isDir(k);
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.3f)) newGame();
                else if (state == PAUSE) {
                    state = pausedFrom; lastFrame = 0; sound(Sfx.CLICK);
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
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE) {
                        mode = (mode + (k == KeyEvent.KEYCODE_DPAD_LEFT ? 2 : 1)) % 3;
                        prefs.edit().putInt("mode", mode).apply();
                        rack(); cardT = Math.min(cardT, 0.75f); sound(Sfx.CLICK);
                    } else if (state == PAUSE && k == KeyEvent.KEYCODE_DPAD_LEFT) newGame();
                    return true;
            }
            return false;
        }

        private static boolean isDir(int k) {
            return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
        }

        boolean keyUp(int k, boolean pad) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { holdL = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { holdR = false; return true; }
            if (isOk(k)) {
                if (state == AIM && charging && canControl(pad)) {
                    if (power > 0.03f) shoot(); else { charging = false; power = 0; }
                }
                return true;
            }
            return false;
        }

        private void tick() {
            if (sfxGap <= 0) { sound(Sfx.MOVE); sfxGap = 0.05f; }
        }

        private void shoot() {
            charging = false;
            strikePower = power; strikeT = 0; state = STRIKE;
            ph.firstHit = -1; ph.potCount = 0; potOrderN = 0;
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
            sfxGap -= dt;
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vx *= 1 - dt * 2.5f; b.vy *= 1 - dt * 2.5f;
                if (b.life <= 0) it.remove();
            }
            for (int i = 0; i < 16; i++) if (sinkT[i] >= 0) { sinkT[i] += dt; if (sinkT[i] > 0.35f) sinkT[i] = -1; }
            for (int i = 0; i < trayN; i++) trayT[i] += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            bannerT += dt;
            shake = Math.max(0, shake - dt);
            turnPulse = Math.max(0, turnPulse - dt * 2.5f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            shownPower += (power - shownPower) * Math.min(1, dt * 18);
            shownAim += angleDiff(aim, shownAim) * Math.min(1, dt * 22);
            if (state != STRIKE) cueFade = state == AIM ? Math.min(1, cueFade + dt * 4) : Math.max(0, cueFade - dt * 3);

            if (state == AIM) {
                if (cpuTurn()) updateAI(dt);
                else {
                    int dir = (holdR ? 1 : 0) - (holdL ? 1 : 0);
                    holdT = dir != 0 ? holdT + dt : 0;
                    float maxV = baby ? 1.0f : 1.3f;   // 弧度/秒
                    float target = dir * maxV * (0.12f + 0.88f * easeInCubic(Math.min(1, holdT / 0.9f)));
                    aimVel += (target - aimVel) * Math.min(1, dt * 12);   // 松手后滑一小段停下
                    if (dir == 0 && Math.abs(aimVel) < 0.002f) aimVel = 0;
                    aim += aimVel * dt;
                    if (charging) {
                        chargeT += dt;
                        float period = baby ? 2.2f : 1.5f, p = (chargeT / period) % 2f;
                        power = p < 1 ? p : 2 - p;   // 一直按着会来回涨落，方便挑力度
                    }
                }
            } else if (state == STRIKE) {
                strikeT += dt;
                if (strikeT >= STRIKE_T) {
                    float sp = MINV + strikePower * (MAXV - MINV);
                    ph.vx[0] = (float) Math.cos(aim) * sp; ph.vy[0] = (float) Math.sin(aim) * sp;
                    state = ROLL; power = 0; shownPower = 0;
                    if (mode == PRACTICE) { shots++; scorePulse = 1; }
                    sound(Sfx.CUE);
                }
            } else if (state == ROLL) {
                ph.step(dt);
                if (ph.hits > 0 && sfxGap <= 0) { sound(ph.hitSpeed > 500 ? Sfx.CLACK : Sfx.SOFT); sfxGap = 0.045f; }
                else if (ph.cushions > 0 && ph.cushionSpeed > 200 && sfxGap <= 0) { sound(Sfx.CUSHION); sfxGap = 0.06f; }
                ph.hits = 0; ph.hitSpeed = 0; ph.cushions = 0; ph.cushionSpeed = 0;
                for (int q = 0; q < ph.potCount; q++) potted(ph.potQueue[q]);
                ph.potCount = 0;
                if (!ph.moving()) endShot();
            }
        }

        private void potted(int id) {
            sinkT[id] = 0; sinkX[id] = ph.x[id]; sinkY[id] = ph.y[id];
            if (potOrderN < 16) potOrder[potOrderN++] = id;
            int p = ph.pocketOf[id];
            sparks(ph.px[p], ph.py[p], 12, id == 0 ? Color.WHITE : BALL_COLORS[id > 8 ? id - 8 : id]);
            if (id != 0) {
                tray[trayN] = id; trayT[trayN] = 0; trayN++;
                pop(ph.px[p], ph.py[p] - 40, "进啦！", Color.rgb(255, 241, 118), 40);
            } else pop(ph.px[p], ph.py[p] - 40, "白球掉啦", Color.WHITE, 36);
            sound(Sfx.POT);
            shake = 0.1f;
        }

        private int ballsLeft() { int n = 0; for (int i = 1; i < 16; i++) if (ph.on[i]) n++; return n; }

        private int groupLeft(int g) {
            int n = 0;
            for (int i = 1; i < 16; i++) if (ph.on[i] && i != 8 && groupOf(i) == g) n++;
            return n;
        }

        private static int groupOf(int id) { return id == 8 || id == 0 ? 0 : id < 8 ? 1 : 2; }

        private void respawnCue() {
            float w = ph.right - ph.left, cx = ph.left + w * 0.25f, cy = (ph.top + ph.bottom) / 2;
            for (int ring = 0; ring < 30; ring++) {
                for (int a = 0; a < Math.max(1, ring * 6); a++) {
                    double ang = a * Math.PI * 2 / Math.max(1, ring * 6);
                    float x = cx + (float) Math.cos(ang) * ring * ph.R * 1.2f, y = cy + (float) Math.sin(ang) * ring * ph.R * 1.2f;
                    if (x < ph.left + ph.R * 2 || x > ph.right - ph.R * 2 || y < ph.top + ph.R * 2 || y > ph.bottom - ph.R * 2) continue;
                    boolean free = true;
                    for (int i = 1; i < 16; i++) if (ph.on[i] && Math.hypot(ph.x[i] - x, ph.y[i] - y) < ph.R * 2.4f) { free = false; break; }
                    if (free) { ph.place(0, x, y); sinkT[0] = -1; return; }
                }
            }
            ph.place(0, cx, cy);
        }

        private void respot8() {
            float w = ph.right - ph.left, cy = (ph.top + ph.bottom) / 2;
            float x = ph.left + w * 0.72f;
            for (int t = 0; t < 40; t++) {
                boolean free = true;
                for (int i = 0; i < 16; i++) if (i != 8 && ph.on[i] && Math.hypot(ph.x[i] - x, ph.y[i] - cy) < ph.R * 2.2f) { free = false; break; }
                if (free) break;
                x += ph.R;
            }
            ph.place(8, x, cy); sinkT[8] = -1;
            for (int i = 0; i < trayN; i++) if (tray[i] == 8) { for (int j = i; j < trayN - 1; j++) { tray[j] = tray[j + 1]; trayT[j] = trayT[j + 1]; } trayN--; break; }
        }

        private void endShot() {
            boolean scratch = !ph.on[0];
            if (mode == PRACTICE) {
                if (scratch) { respawnCue(); showBanner("白球放回来啦，接着打", Color.WHITE); }
                if (ballsLeft() == 0) { finishPractice(); return; }
                state = AIM; startTurn(false);
                return;
            }
            int me = turn, other = 1 - turn;
            boolean eight = false, ownIn = false, anyIn = false;
            int firstGroupIn = 0;
            for (int q = 0; q < potOrderN; q++) {
                int id = potOrder[q];
                if (id == 0) continue;
                if (id == 8) { eight = true; continue; }
                anyIn = true;
                if (firstGroupIn == 0) firstGroupIn = groupOf(id);
                if (group[me] != 0 && groupOf(id) == group[me]) ownIn = true;
            }
            if (eight) {
                if (breakShot) { respot8(); showBanner("8 号球放回去", Color.WHITE); }
                else if (group[me] != 0 && groupLeft(group[me]) == 0 && !scratch) { win(me, who(me) + " 打进 8 号球！"); return; }
                else if (baby) { respot8(); showBanner("8 号球要最后打哦", Color.WHITE); }
                else { win(other, "8 号球要最后打哦"); return; }
            }
            int fh = ph.firstHit;
            boolean foul = scratch;
            if (!baby && !breakShot) {
                if (fh < 0) foul = true;
                else if (group[me] != 0) {
                    boolean cleared = groupLeft(group[me]) == 0 && !ownIn;
                    if (fh == 8 ? !cleared && groupLeft(group[me]) > 0 : groupOf(fh) != group[me]) foul = true;
                } else if (fh == 8) foul = true;
            }
            if (group[me] == 0 && !foul && anyIn) {
                group[me] = firstGroupIn; group[other] = 3 - firstGroupIn;
                ownIn = true;
                showBanner(who(me) + " 打" + (group[me] == 1 ? "实心球" : "花色球") + "！", Color.rgb(178, 255, 89));
                sound(Sfx.NICE);
            }
            breakShot = false;
            if (scratch) respawnCue();
            if (foul) {
                showBanner(scratch ? "白球进袋，换人" : fh < 0 ? "没碰到球，换人" : "先碰到别人的球，换人", Color.rgb(255, 171, 145));
                sound(Sfx.FOUL);
            }
            boolean keep = !foul && (ownIn || (group[me] == 0 && anyIn));
            state = AIM;
            if (keep) {
                if (bannerT > 0.2f) showBanner("进球！" + who(me) + " 接着打", Color.rgb(255, 241, 118));
                startTurn(false);
            } else {
                turn = other;
                startTurn(!foul);
                if (foul && cpuTurn()) { aiPhase = 0; aiT = -0.6f; }
            }
        }

        private void finishPractice() {
            state = OVER; cardT = -0.3f;
            overTitle = "全部打进啦！";
            if (best == 0 || shots < best) { best = shots; newRecord = true; prefs.edit().putInt("best" + sfxKey, best).apply(); }
            overSub = "用了 " + shots + " 杆" + (newRecord ? " · 新纪录！" : "");
            celebrate();
        }

        private void win(int p, String why) {
            winner = p; state = OVER; cardT = -0.4f;
            if (mode == VS_CPU && p == 1) {
                overTitle = "电脑赢了这一局"; overSub = why + " · 差一点点！";
                if (music != null) music.pause();
                sound(Sfx.FOUL);
                return;
            }
            if (mode == VS_CPU) { cpuWins++; prefs.edit().putInt("cpuwins" + sfxKey, cpuWins).apply(); }
            overTitle = who(p) + " 赢啦！"; overSub = why;
            celebrate();
        }

        private void celebrate() {
            if (music != null) music.pause();
            sound(Sfx.WIN);
            for (int i = 0; i < 70; i++) {
                Bit b = new Bit();
                b.x = 300 + random.nextFloat() * 1000; b.y = 200 + random.nextFloat() * 300;
                double a = random.nextFloat() * Math.PI * 2; float sp = 200 + random.nextFloat() * 400;
                b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 1.2f + random.nextFloat() * 0.8f; b.color = BALL_COLORS[1 + random.nextInt(7)]; b.star = i % 2 == 0;
                bits.add(b);
            }
        }

        // ------------------------------------------------------------ 电脑

        private void updateAI(float dt) {
            aiT += dt;
            if (aiPhase == 0) {
                if (aiT < (baby ? 1.0f : 0.7f)) return;
                plan();
                aiFrom = aim; aiTo = aim + angleDiff(aiTo, aim);
                aiPhase = 1; aiT = 0;
            } else if (aiPhase == 1) {
                float dur = 0.45f + Math.abs(aiTo - aiFrom) * 0.35f;
                float t = Math.min(1, aiT / dur);
                aim = aiFrom + (aiTo - aiFrom) * easeInOutCubic(t);
                if (t >= 1) { aiPhase = 2; aiT = 0; charging = true; power = 0; aiHold = 0; }
            } else if (aiPhase == 2) {
                float period = baby ? 2.2f : 1.5f;
                power = Math.min(aiPower, aiT / period);
                if (power >= aiPower) { aiHold += dt; if (aiHold > 0.25f) shoot(); }
            }
        }

        /** 选一杆最好打的：对每颗能打的球、每个袋，算 ghost 球位置、切角和路线是否被挡。结果写进 aiTo / aiPower。 */
        private void plan() {
            int g = group[1];
            boolean onlyEight = g != 0 && groupLeft(g) == 0;
            float cx = ph.x[0], cy = ph.y[0], R = ph.R;
            float bestScore = -1, bestAng = aim, bestPow = 0.6f;
            for (int t = 1; t < 16; t++) {
                if (!ph.on[t]) continue;
                if (onlyEight ? t != 8 : (t == 8 || (g != 0 && groupOf(t) != g))) continue;
                for (int p = 0; p < 6; p++) {
                    float bx = ph.x[t], by = ph.y[t];
                    float ux = ph.px[p] - bx, uy = ph.py[p] - by, d2 = (float) Math.hypot(ux, uy);
                    ux /= d2; uy /= d2;
                    float gx = bx - ux * 2 * R, gy = by - uy * 2 * R;
                    if (gx < ph.left + R || gx > ph.right - R || gy < ph.top + R || gy > ph.bottom - R) continue;
                    float vx = gx - cx, vy = gy - cy, d1 = (float) Math.hypot(vx, vy);
                    if (d1 < 1) continue;
                    vx /= d1; vy /= d1;
                    float cut = vx * ux + vy * uy;
                    if (cut < 0.3f) continue;
                    if (!ph.clear(cx, cy, gx, gy, 0, t) || !ph.clear(bx, by, ph.px[p], ph.py[p], t, 0)) continue;
                    float score = cut * cut * 1000f / (d1 + d2 * 1.5f + 200);
                    if (score > bestScore) {
                        bestScore = score;
                        bestAng = (float) Math.atan2(vy, vx);
                        float f = ph.friction;
                        float vObj = (float) Math.sqrt(2 * f * (d2 + 60)) * 1.2f;
                        float vCue = vObj / cut;
                        float v0 = (float) Math.sqrt(vCue * vCue + 2 * f * d1) * 1.12f;
                        bestPow = (v0 - MINV) / (MAXV - MINV);
                    }
                }
            }
            if (bestScore < 0) {   // 没有好角度：对准最近的一颗能打的球推一下
                float bd = Float.MAX_VALUE;
                for (int t = 1; t < 16; t++) {
                    if (!ph.on[t]) continue;
                    if (onlyEight ? t != 8 : (t == 8 || (g != 0 && groupOf(t) != g))) continue;
                    float d = (float) Math.hypot(ph.x[t] - cx, ph.y[t] - cy);
                    if (d < bd) { bd = d; bestAng = (float) Math.atan2(ph.y[t] - cy, ph.x[t] - cx); }
                }
                bestPow = 0.5f;
            }
            if (breakShot) bestPow = 0.95f;
            float err = (float) Math.toRadians(baby ? 4.5f : 1.1f) * (random.nextFloat() * 2 - 1);
            aiTo = bestAng + err;
            aiPower = Math.max(0.18f, Math.min(1f, bestPow * (baby ? 0.85f + random.nextFloat() * 0.4f : 0.95f + random.nextFloat() * 0.1f)));
        }

        // ------------------------------------------------------------ 特效

        private void sparks(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 120 + random.nextFloat() * 260;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.4f + random.nextFloat() * 0.3f; b.color = color; b.star = i % 3 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n1 = 7.5625f, d1 = 2.75f;
            if (t < 1 / d1) return n1 * t * t;
            if (t < 2 / d1) { t -= 1.5f / d1; return n1 * t * t + 0.75f; }
            if (t < 2.5f / d1) { t -= 2.25f / d1; return n1 * t * t + 0.9375f; }
            t -= 2.625f / d1; return n1 * t * t + 0.984375f;
        }

        private static float angleDiff(float a, float b) {
            float d = a - b;
            while (d > Math.PI) d -= 2 * Math.PI;
            while (d < -Math.PI) d += 2 * Math.PI;
            return d;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private Shader bg, felt, wood;
        private int shaderH = -1;

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 14 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(40, 30, 66), Color.rgb(20, 16, 36), Shader.TileMode.CLAMP);
                felt = new LinearGradient(0, Y(ph.top), 0, Y(ph.bottom), Color.rgb(46, 160, 98), Color.rgb(24, 118, 70), Shader.TileMode.CLAMP);
                wood = new LinearGradient(0, Y(ph.top - 60), 0, Y(ph.bottom + 60), Color.rgb(161, 98, 54), Color.rgb(110, 62, 32), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 台灯光晕
            for (int i = 3; i >= 0; i--) {
                paint.setColor(Color.argb(10 + i * 2, 255, 236, 179));
                rect.set(X(300 - i * 70), Y(130 - i * 30), X(1300 + i * 70), Y(840 + i * 30));
                c.drawOval(rect, paint);
            }
            drawTable(c);
            for (int i = 1; i < 16; i++) if (sinkT[i] >= 0) drawSinking(c, i);
            if (sinkT[0] >= 0) drawSinking(c, 0);
            for (int i = 1; i < 16; i++) if (ph.on[i]) drawBall(c, ph.x[i], ph.y[i], i, 1);
            if (state == AIM && ph.on[0]) drawGuide(c);
            if (ph.on[0]) drawBall(c, ph.x[0], ph.y[0], 0, 1);
            if (ph.on[0] && (state == AIM || state == STRIKE || cueFade > 0) && state != TITLE && state != OVER) drawCue(c);
            drawTray(c);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(26 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 9 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
                }
            }
            for (Pop p : pops) {
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 60 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            if (state == AIM || state == STRIKE) drawPower(c);
            drawHud(c);
            drawBanner(c);
            if ((state == TITLE || state == PAUSE || state == OVER) && cardT > 0) drawCard(c, w, h);
        }

        private void drawTable(Canvas c) {
            float L = ph.left, T = ph.top, Rr = ph.right, B = ph.bottom;
            paint.setColor(Color.argb(90, 0, 0, 0));   // 投影
            rect.set(X(L - 50), Y(T - 40), X(Rr + 70), Y(B + 76));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(wood);
            rect.set(X(L - 58), Y(T - 58), X(Rr + 58), Y(B + 58));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(X(L - 52), Y(T - 52), X(Rr + 52), Y(T - 44));
            c.drawRoundRect(rect, 4 * s, 4 * s, paint);
            // 库边
            paint.setColor(Color.rgb(20, 104, 60));
            rect.set(X(L - 20), Y(T - 20), X(Rr + 20), Y(B + 20));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(felt);
            rect.set(X(L), Y(T), X(Rr), Y(B));
            c.drawRect(rect, paint);
            paint.setShader(null);
            // 开球线和置球点
            paint.setColor(Color.argb(40, 255, 255, 255));
            float hx = L + (Rr - L) * 0.25f;
            c.drawRect(X(hx - 1.5f), Y(T), X(hx + 1.5f), Y(B), paint);
            c.drawCircle(X(L + (Rr - L) * 0.72f), Y((T + B) / 2), 4 * s, paint);
            // 木框上的定位点
            paint.setColor(Color.rgb(255, 236, 179));
            for (int i = 1; i < 8; i++) {
                if (i == 4) continue;
                float x = L + (Rr - L) * i / 8f;
                c.drawCircle(X(x), Y(T - 40), 4.5f * s, paint);
                c.drawCircle(X(x), Y(B + 40), 4.5f * s, paint);
            }
            for (int i = 1; i < 4; i++) {
                float y = T + (B - T) * i / 4f;
                c.drawCircle(X(L - 40), Y(y), 4.5f * s, paint);
                c.drawCircle(X(Rr + 40), Y(y), 4.5f * s, paint);
            }
            // 袋口
            for (int p = 0; p < 6; p++) {
                paint.setColor(Color.rgb(66, 40, 22));
                c.drawCircle(X(ph.px[p]), Y(ph.py[p]), (ph.pr[p] + 7) * s, paint);
                paint.setColor(Color.rgb(12, 10, 10));
                c.drawCircle(X(ph.px[p]), Y(ph.py[p]), ph.pr[p] * s, paint);
            }
        }

        private void drawSinking(Canvas c, int i) {
            float t = Math.min(1, sinkT[i] / 0.35f), e = easeInCubic(t);
            int p = ph.pocketOf[i];
            if (p < 0) return;
            float x = sinkX[i] + (ph.px[p] - sinkX[i]) * easeOutCubic(t), y = sinkY[i] + (ph.py[p] - sinkY[i]) * easeOutCubic(t);
            drawBall(c, x, y, i, 1 - 0.75f * e);
        }

        private void drawBall(Canvas c, float bx, float by, int id, float k) {
            float R = ph.R;
            c.save();
            c.translate(X(bx), Y(by));
            c.scale(s * k, s * k);
            paint.setColor(Color.argb(70, 0, 0, 0));
            c.drawCircle(3, 4, R, paint);
            boolean stripe = id > 8;
            int col = id == 0 ? Color.rgb(250, 250, 245) : BALL_COLORS[stripe ? id - 8 : id];
            paint.setColor(stripe ? Color.rgb(250, 250, 245) : col);
            c.drawCircle(0, 0, R, paint);
            if (stripe) {
                c.save();
                c.clipRect(-R, -R * 0.55f, R, R * 0.55f);
                paint.setColor(col);
                c.drawCircle(0, 0, R, paint);
                c.restore();
            }
            if (id != 0) {
                paint.setColor(Color.WHITE);
                c.drawCircle(0, 0, R * 0.48f, paint);
                text.setTextSize(R * (id >= 10 ? 0.56f : 0.66f));
                text.setColor(Color.rgb(33, 33, 33));
                c.drawText(String.valueOf(id), 0, R * 0.23f, text);
            }
            paint.setColor(Color.argb(60, 0, 0, 0));   // 下半边阴影
            rect.set(-R, -R, R, R);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(-R * 0.36f, -R * 0.4f, R * 0.26f, paint);
            c.restore();
        }

        private void drawGuide(Canvas c) {
            float dx = (float) Math.cos(shownAim), dy = (float) Math.sin(shownAim);
            float cx = ph.x[0], cy = ph.y[0], R = ph.R;
            float t = ph.cast(dx, dy);
            int hit = ph.hitBall;
            float gx = cx + dx * t, gy = cy + dy * t;
            boolean legal = hit < 0 || isLegalTarget(hit);
            dash.setStrokeWidth(3.5f * s);
            dash.setColor(Color.argb(190, 255, 255, 255));
            c.drawLine(X(cx + dx * R), Y(cy + dy * R), X(gx), Y(gy), dash);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * s);
            paint.setColor(legal ? Color.argb(220, 255, 255, 255) : Color.argb(230, 255, 138, 128));
            c.drawCircle(X(gx), Y(gy), R * s, paint);
            paint.setStyle(Paint.Style.FILL);
            if (hit >= 0) {
                float nx = ph.x[hit] - gx, ny = ph.y[hit] - gy, nl = (float) Math.hypot(nx, ny);
                nx /= nl; ny /= nl;
                float len = baby ? 320 : 120;
                paint.setStrokeWidth(5 * s);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(Color.argb(210, 255, 241, 118));
                c.drawLine(X(ph.x[hit] + nx * R), Y(ph.y[hit] + ny * R), X(ph.x[hit] + nx * (R + len)), Y(ph.y[hit] + ny * (R + len)), paint);
                float dn = dx * nx + dy * ny, tx = dx - nx * dn, ty = dy - ny * dn, tl = (float) Math.hypot(tx, ty);
                if (tl > 0.08f) {
                    tx /= tl; ty /= tl;
                    float l2 = (baby ? 150 : 70) * Math.min(1, tl * 1.5f);
                    paint.setStrokeWidth(3 * s);
                    paint.setColor(Color.argb(110, 255, 255, 255));
                    c.drawLine(X(gx), Y(gy), X(gx + tx * l2), Y(gy + ty * l2), paint);
                }
            } else if (baby) {   // 宝宝模式：再画一段反弹线
                float rx = dx, ry = dy;
                if (gx <= ph.left + R + 0.5f || gx >= ph.right - R - 0.5f) rx = -rx;
                if (gy <= ph.top + R + 0.5f || gy >= ph.bottom - R - 0.5f) ry = -ry;
                float t2 = Math.min(280, ph.wallT(gx, gy, rx, ry));
                dash.setColor(Color.argb(120, 255, 255, 255));
                c.drawLine(X(gx), Y(gy), X(gx + rx * t2), Y(gy + ry * t2), dash);
            }
        }

        private boolean isLegalTarget(int id) {
            if (mode == PRACTICE || baby) return true;
            int g = group[turn];
            if (g == 0) return id != 8;
            if (id == 8) return groupLeft(g) == 0;
            return groupOf(id) == g;
        }

        private void drawCue(Canvas c) {
            float gap;
            float alpha = cueFade;
            if (state == STRIKE) gap = 8 + (10 + strikePower * 110) * (1 - easeInCubic(Math.min(1, strikeT / STRIKE_T)));
            else if (state == AIM) gap = 18 + shownPower * 110;
            else gap = 8;
            if (state == STRIKE) alpha = 1;
            int a = (int) (255 * alpha);
            if (a <= 2) return;
            float R = ph.R;
            c.save();
            c.translate(X(ph.x[0]), Y(ph.y[0]));
            c.rotate((float) Math.toDegrees(shownAim));
            c.scale(s, s);
            float x0 = -(R + gap), len = 560;
            paint.setColor(Color.argb(a * 60 / 255, 0, 0, 0));
            path.reset();
            path.moveTo(x0 + 6, 4); path.lineTo(x0 - len + 6, 13); path.lineTo(x0 - len + 6, -3); path.lineTo(x0 + 6, -2); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(a, 222, 184, 135));   // 枫木杆身
            path.reset();
            path.moveTo(x0, -4); path.lineTo(x0 - len, -9); path.lineTo(x0 - len, 9); path.lineTo(x0, 4); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(a, 93, 64, 55));   // 杆尾
            path.reset();
            path.moveTo(x0 - len * 0.62f, -7.1f); path.lineTo(x0 - len, -9); path.lineTo(x0 - len, 9); path.lineTo(x0 - len * 0.62f, 7.1f); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(a, 255, 213, 79));
            c.drawRect(x0 - len * 0.62f - 6, -7.3f, x0 - len * 0.62f, 7.3f, paint);
            paint.setColor(Color.argb(a, 250, 250, 250));   // 白色前箍
            c.drawRect(x0 - 16, -4.4f, x0 - 4, 4.4f, paint);
            paint.setColor(Color.argb(a, 79, 195, 247));    // 巧粉蓝杆头
            rect.set(x0 - 5, -4, x0 + 1, 4);
            c.drawRoundRect(rect, 2, 2, paint);
            c.restore();
        }

        private void drawPower(Canvas c) {
            float x = 120, top = 250, bot = 720, wd = 34;
            paint.setColor(Color.argb(120, 0, 0, 0));
            rect.set(X(x - wd / 2 - 6), Y(top - 6), X(x + wd / 2 + 6), Y(bot + 6));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            float p = Math.max(0, Math.min(1, shownPower));
            int col = Color.rgb((int) (102 + 153 * p), (int) (187 - 100 * p), (int) (106 - 40 * p));
            paint.setColor(col);
            rect.set(X(x - wd / 2), Y(bot - (bot - top) * p), X(x + wd / 2), Y(bot));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            text.setTextSize(30 * s);
            text.setColor(Color.WHITE);
            c.drawText("力", X(x), Y(bot + 50), text);
            if (!charging && !cpuTurn()) {   // 提示：按住 OK
                float k = 1 + 0.06f * (float) Math.sin(time * 5);
                text.setTextSize(24 * s * k);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText("按住 OK", X(x), Y(top - 26), text);
            }
        }

        private void drawTray(Canvas c) {
            if (trayN == 0) return;
            float r = 13, gap = 32, y0 = 862;
            float start = 800 - (trayN - 1) * gap / 2;
            for (int i = 0; i < trayN; i++) {
                float t = Math.min(1, trayT[i] / 0.5f);
                float y = y0 - 60 * (1 - easeOutBounce(t));   // 掉进下面的球槽：弹两下
                drawBall(c, start + i * gap, y, tray[i], r / ph.R);
            }
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed, int bgA) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, phh = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(bgA, 0, 0, 0));
            rect.set(cx - pw / 2, cy - phh / 2, cx + pw / 2, cy + phh / 2);
            c.drawRoundRect(rect, phh / 2, phh / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float size = 34 * s, cy = Y(64), left = X(40), right = X(W - 40);
            if (mode == PRACTICE) {
                String a = "杆数 " + shots, b = "还剩 " + ballsLeft() + " 球", bb = "最少 " + (best > 0 ? best + " 杆" : "--");
                float wa = Math.max(pw("杆数 888", size), pw(a, size)), wb = Math.max(pw("还剩 88 球", size), pw(b, size)), wc = Math.max(pw("最少 888 杆", size), pw(bb, size));
                pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa, 90);
                pill(c, left + wa + size * 0.6f + wb / 2, cy, b, size, Color.rgb(178, 255, 89), 1, wb, 90);
                pill(c, right - wc / 2, cy, bb, size, Color.rgb(255, 213, 79), 1, wc, 90);
            } else {
                float wp = pw("电脑 · 花色 剩 7", size);
                for (int p = 0; p < 2; p++) {
                    String g = group[p] == 0 ? "未分组" : (group[p] == 1 ? "实心" : "花色") + " 剩 " + groupLeft(group[p]);
                    String str = who(p) + " · " + g;
                    boolean mine = turn == p && state != OVER;
                    float k = mine ? 1 + 0.08f * (float) Math.sin(turnPulse * Math.PI) : 1;
                    int col = p == 0 ? Color.rgb(255, 213, 79) : Color.rgb(129, 212, 250);
                    float cx = p == 0 ? left + wp / 2 : right - wp / 2;
                    pill(c, cx, cy, str, size, mine ? col : Color.argb(150, 255, 255, 255), k, wp, mine ? 150 : 70);
                    if (mine) {   // 当前回合：胶囊下面一个小三角
                        float bob = (float) Math.sin(time * 5) * 4 * s;
                        paint.setColor(col);
                        path.reset();
                        path.moveTo(cx - 12 * s, cy + size * 1.15f + bob); path.lineTo(cx + 12 * s, cy + size * 1.15f + bob); path.lineTo(cx, cy + size * 0.9f + bob); path.close();
                        c.drawPath(path, paint);
                    }
                }
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size * 0.8f);
                pill(c, X(W / 2), cy, bs, size * 0.8f, Color.rgb(255, 205, 210), 1, wbb, 90);
            }
        }

        private void drawBanner(Canvas c) {
            if (banner == null || bannerT > 1.8f) return;
            float t = bannerT;
            float k = easeOutBack(Math.min(1, t / 0.3f));
            float a = t < 1.4f ? 1 : 1 - (t - 1.4f) / 0.4f;
            float y = 485 - 20 * easeOutCubic(Math.min(1, t / 0.3f));
            float size = 46 * s;
            text.setTextSize(size);
            float bw = text.measureText(banner) + size * 1.6f;
            c.save();
            c.scale(k, k, X(800), Y(y));
            paint.setColor(Color.argb((int) (150 * a), 0, 0, 0));
            rect.set(X(800) - bw / 2, Y(y) - size, X(800) + bw / 2, Y(y) + size * 0.7f);
            c.drawRoundRect(rect, size, size, paint);
            text.setColor((bannerColor & 0x00FFFFFF) | ((int) (255 * a) << 24));
            c.drawText(banner, X(800), Y(y) + size * 0.2f, text);
            c.restore();
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 860 * s, ch = 540 * s, cx = X(800), cy = Y(470), rad = 36 * s;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 30, 52, 40));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4 * s);
            paint.setColor(Color.argb(120, 255, 213, 79));
            c.drawRoundRect(rect, rad, rad, paint);
            paint.setStyle(Paint.Style.FILL);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, hint;
            int tc = Color.rgb(178, 255, 89);
            if (state == TITLE) {
                title = "桌球";
                sub = "◀  " + MODE_NAMES[mode] + "  ▶";
                if (mode == PRACTICE) { l1 = "把彩球都打进袋，杆数越少越棒"; l2 = best > 0 ? "最少 " + best + " 杆" : "◀ ▶ 瞄准　按住 OK 蓄力，松开出杆"; }
                else if (mode == VS_CPU) { l1 = "先进哪种球就归你，最后打进 8 号球就赢"; l2 = "◀ ▶ 瞄准　▲ ▼ 微调　按住 OK 蓄力" + (cpuWins > 0 ? "　赢过电脑 " + cpuWins + " 次" : ""); }
                else { l1 = "先进哪种球就归你，最后打进 8 号球就赢"; l2 = "遥控器是 1P，手柄是 2P，轮流打"; }
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = MODE_NAMES[mode];
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else {
                title = overTitle; tc = Color.WHITE; sub = overSub;
                l1 = winner == 1 && mode == VS_CPU ? "真棒，按 OK 再来一次吧！" : "好厉害！";
                hint = "按 OK 键再玩一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(82 * s);
            c.drawText(title, cx, y + ch * 0.2f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(44 * s);
            c.drawText(sub, cx, y + ch * 0.36f, text);
            text.setTextSize(28 * s);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.5f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.59f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.71f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(42 * s * (1 + 0.04f * (float) Math.sin(time * 4)));
            c.drawText(hint, cx, y + ch * 0.88f, text);
            c.restore();
        }
    }
}
