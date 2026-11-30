package com.jack.tvpenalty;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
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

/**
 * 点球大战：小熊队（我们）对企鹅队（电脑），轮流踢点球。
 * 我们踢：瞄准圈来回晃，按 OK 定方向；力量条一涨一落，再按 OK 定力量。力量太小容易被扑，太大会飞过横梁。
 * 我们守：看准企鹅要踢哪边，在球到之前按 ◀ ▶ 扑左右，▲ 原地跳起，OK / ▼ 站中间。
 * 每队 5 球，提前分出胜负就结束；5 球打平就一球一球地决胜。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：瞄准圈和力量条晃得慢、瞄准圈不会跑出球门、电脑门将更常扑错、电脑射门更常偏、我们扑救范围更大，战绩单独记。
 * 双人：开始卡片上 ◀ ▶ 选「两个人」，或者手柄（第二台手机）按 A 直接加入。1P 蓝熊（遥控器），2P 红狐（手柄），
 * 每轮一个踢一个守、下一脚交换。踢的人 ◀ OK ▶ 选方向、再按 OK 定力量；守的人 ◀ OK ▶ 选扑哪边。
 * 两个人都按好了才一起揭晓（画面上只显示「✓ 好了」，不露方向）。五轮比进球，平了一球一球决胜；宝宝模式五轮平了就算平局。
 */
public class PenaltyActivity extends Activity {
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

    /** 手柄 / 第二台手机发来的键算 2P（照抄 tvsnow）。 */
    private static boolean fromPad(KeyEvent e) {
        int s = e.getSource();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Tune.key(event)) { game.invalidate(); return true; }   // 调参面板打开时按键都给它
        return super.dispatchKeyEvent(event);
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
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final float GX = 800, GHW = 360, GTOP = 230, GBOT = 520, SPOT_X = 800, SPOT_Y = 790;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        // 一脚球的阶段
        private static final int INTRO = 0, AIM = 1, POWER = 2, RUN = 3, FLIGHT = 4, RESULT = 5;
        // 结果
        private static final int R_NONE = 0, R_GOAL = 1, R_SAVE = 2, R_WIDE = 3, R_OVER = 4, R_POST = 5, R_POST_IN = 6;
        private static final int MAXK = 40;

        static final class Bit { float x, y, vx, vy, rot, vr, life, max; int color; }   // 赢球时从天上飘下的彩纸

        private final ArrayList<Bit> bits = new ArrayList<>();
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
        private final String winsKey = baby ? "wins_baby" : "wins";
        private final String streakKey = baby ? "streak_baby" : "streak";

        private int state = TITLE, wins, streak, bestStreak;
        private final int[] pk = new int[MAXK], ck = new int[MAXK];   // 0 未踢 1 进 2 没进
        private int pTaken, cTaken, pGoals, cGoals;
        private boolean playerWon, decidedEarly;
        private float time, cardT, shake, scorePulseP, scorePulseC;

        // 当前这一脚
        private boolean playerShoots;
        private int phase, result, keeperDir, pressDir = -2;
        private float phaseT, aimT, powerT, lockU, lockV, power, targetU, targetV, flightTime, pressAt, kickAt;
        private float ballX = SPOT_X, ballY = SPOT_Y, ballR = 30, ballRot, afterT;
        private float bounceVx, bounceVy, keeperU, keeperDive, keeperDiveT, celebrate, crowdCheer, netT = 9, netU, netV;
        private float bannerT;
        private Shader sky, grass;
        private int shaderH = -1;
        private final Ui ui = new Ui();
        // 共享角色库：门将 / 射门的 / 卡片吉祥物，小熊和企鹅各一套
        // 双人时 bear* 换成 1P 蓝熊，peng* 换成 2P 红狐（bear 位 = 1P / 小熊队，peng 位 = 2P / 企鹅队）
        private final Critter[] solo = {Critter.bear(), penguin(), Critter.bear(), penguin(), Critter.bear(), penguin()};
        private final Critter[] duo = {blueBear(), redFox(), blueBear(), redFox(), blueBear(), redFox()};
        private Critter bearK, pengK, bearS, pengS, bearM, pengM;
        private Critter[] all;
        static final int BLUE = 0xFF1E88E5, RED = 0xFFE53935;   // 1P 蓝、2P 红（和手机手柄页面一致）

        // 双人
        private boolean two;
        private int winner;                       // 双人结算：0 = 1P 赢，1 = 2P 赢，-1 = 平局
        private int shootStep, shootDir, keepPick = -9;   // 踢的人：0 选方向 1 定力量 2 好了；守的人 -9 = 还没选
        private float shootDoneT, keepDoneT;      // 「✓ 好了」弹出来的计时
        // 观众：每种衣服颜色 × 肤色预先画成小贴图（同屏 180 个，逐个画太费老电视）
        private final Bitmap[] fans = new Bitmap[12];
        private float fanS = -1;

        private static Critter blueBear() {
            Critter k = Critter.bear();
            k.body = 0xFF64A6E8; k.belly = 0xFFE3F0FC; k.inner = 0xFFE3F0FC;
            k.rebuild();
            return k;
        }

        private static Critter redFox() {
            Critter k = Critter.fox();
            k.body = 0xFFE5533D;
            k.rebuild();
            return k;
        }

        private void useCast() {
            Critter[] a = two ? duo : solo;
            bearK = a[0]; pengK = a[1]; bearS = a[2]; pengS = a[3]; bearM = a[4]; pengM = a[5];
            all = a;
            bearK.lookFront = true; pengK.lookFront = true;
            bearK.shadow = pengK.shadow = false;   // 扑出去时影子留在地上，自己画
            pengM.face = -1;
        }

        private static Critter penguin() {
            Critter k = Critter.chick();
            k.body = 0xFF37474F; k.belly = 0xFFFFFFFF; k.ears = Critter.EAR_NONE; k.accent = 0xFFFF9800;
            k.rebuild();
            return k;
        }

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("penalty", Context.MODE_PRIVATE);
            tuneAll();   // 面板一打开就列全
            wins = prefs.getInt(winsKey, 0);
            bestStreak = prefs.getInt(streakKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            useCast();
            cardMascots();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        /** 调参面板：家长可调的参数（都在原有数值上乘倍数 / 加减，宝宝模式照样生效）。 */
        private static float tAimSpeed() { return Tune.f("aim_speed", "瞄准圈晃动速度", 1f, 0.4f, 1.5f, 0.1f); }
        private static float tPowerSpeed() { return Tune.f("power_speed", "力量条晃动速度", 1f, 0.4f, 1.5f, 0.1f); }
        private static float tKeeper() { return Tune.f("keeper_skill", "电脑门将本领", 1f, 0f, 2f, 0.1f); }
        private static float tCpuMiss() { return Tune.f("cpu_miss", "电脑射偏机会", 1f, 0f, 3f, 0.1f); }
        private static float tSaveRange() { return Tune.f("save_range", "我们扑救范围加大", 0f, -0.1f, 0.3f, 0.05f); }
        private static void tuneAll() { tAimSpeed(); tPowerSpeed(); tKeeper(); tCpuMiss(); tSaveRange(); }

        private void newGame() {
            tuneAll();
            for (int i = 0; i < MAXK; i++) { pk[i] = 0; ck[i] = 0; }
            pTaken = cTaken = pGoals = cGoals = 0;
            decidedEarly = false;
            bits.clear(); ui.fx.clear();
            state = PLAY;
            startKick(true);
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void startKick(boolean player) {
            playerShoots = player;
            phase = INTRO; phaseT = 0; bannerT = 0;
            result = R_NONE;
            ballX = SPOT_X; ballY = SPOT_Y; ballR = 30; ballRot = 0;
            keeperU = 0; keeperDive = 0; keeperDiveT = 0; keeperDir = 0;
            pressDir = -2; celebrate = 0;
            shootStep = 0; keepPick = -9; shootDir = 0;
            aimT = random.nextFloat() * 2; powerT = 0;
            sound(Sfx.WHISTLE);
        }

        private void finishKick() {
            boolean goal = result == R_GOAL || result == R_POST_IN;
            if (playerShoots) { pk[pTaken++] = goal ? 1 : 2; if (goal) { pGoals++; scorePulseP = 1; } }
            else { ck[cTaken++] = goal ? 1 : 2; if (goal) { cGoals++; scorePulseC = 1; } }
            // 判断是否已经分出胜负
            int over = 0;
            if (pTaken <= 5 && cTaken <= 5) {   // 前 5 轮：对方剩下的全进也追不上就提前结束
                if (pGoals > cGoals + (5 - cTaken)) over = 1;
                else if (cGoals > pGoals + (5 - pTaken)) over = 2;
                if (over != 0 && (pTaken < 5 || cTaken < 5)) decidedEarly = true;
            }
            if (over == 0 && pTaken == cTaken && pTaken >= 5 && pGoals != cGoals) over = pGoals > cGoals ? 1 : 2;
            // 双人宝宝模式更宽松：五轮打平就算平局，不用一球一球决胜
            if (over == 0 && two && baby && pTaken == 5 && cTaken == 5) over = 3;
            if (pTaken >= MAXK - 1 && cTaken >= MAXK - 1 && over == 0) over = two && pGoals == cGoals ? 3 : pGoals >= cGoals ? 1 : 2;
            if (over != 0) {
                if (two) endDuo(over == 1 ? 0 : over == 2 ? 1 : -1); else endMatch(over == 1);
                return;
            }
            startKick(!playerShoots);
            if (pTaken == 5 && cTaken == 5 && playerShoots) pop(800, 360, "平局！一球决胜负", 0xFFFF9800, 60);
        }

        private void endMatch(boolean won) {
            playerWon = won;
            state = OVER;
            cardT = -0.4f;
            if (won) {
                wins++; streak++;
                bestStreak = Math.max(bestStreak, streak);
                prefs.edit().putInt(winsKey, wins).putInt(streakKey, bestStreak).apply();
                sound(Sfx.WIN);
                crowdCheer = 1.5f;
                confetti(140);
            } else {
                streak = 0;
                sound(Sfx.OVER);
            }
            if (music != null) music.pause();
            cardMascots();
        }

        /** 双人结算：不记战绩，两个人都夸。 */
        private void endDuo(int w) {
            winner = w;
            state = OVER;
            cardT = -0.4f;
            sound(Sfx.WIN);
            crowdCheer = 1.5f;
            confetti(140);
            if (music != null) music.pause();
            cardMascots();
        }

        private void setTwo(boolean on) {
            if (two == on) return;
            two = on;
            useCast();
            if (state == OVER) state = TITLE;
            cardT = 0.75f;   // 卡片轻轻弹一下
            cardMascots();
            if (on) { bearM.jump(1); pengM.jump(1); }
            sound(on ? Sfx.CHEER : Sfx.CLICK);
        }

        /** 卡片上的小熊和企鹅：开始开心，暂停睡觉，结算时赢的开心、输的难过（双人时两个都开心）。 */
        private void cardMascots() {
            if (state == PAUSE) { bearM.pose = Toon.SLEEP; pengM.pose = Toon.SLEEP; }
            else if (state == OVER && two) {
                bearM.pose = Toon.HAPPY; pengM.pose = Toon.HAPPY;
                if (winner != 1) bearM.jump(1);
                if (winner != 0) pengM.jump(1);
            } else if (state == OVER) {
                bearM.pose = playerWon ? Toon.HAPPY : Toon.SAD; pengM.pose = playerWon ? Toon.SAD : Toon.HAPPY;
                if (playerWon) bearM.jump(1); else pengM.jump(1);
            } else { bearM.pose = Toon.HAPPY; pengM.pose = Toon.HAPPY; }
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; cardMascots(); }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; cardMascots();
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; cardMascots(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        /** 双人时按键给谁：1P（遥控器）在小熊队踢的时候是踢球的人，否则是守门的人。 */
        private boolean duoKey(int k, boolean pad) {
            int d = -2;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) d = -1;
            else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) d = 1;
            else if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || isOk(k)) d = 0;
            if (d == -2) return false;
            if (phase != AIM) return true;
            boolean shooter = pad != playerShoots;   // playerShoots = 1P 踢；1P 不是手柄
            if (shooter) {
                if (shootStep == 0) {
                    shootDir = d; shootStep = 1; powerT = 0;
                    sound(Sfx.LOCK);
                } else if (shootStep == 1 && isOk(k)) {
                    power = powerNow(); shootStep = 2; shootDoneT = 0;
                    sound(Sfx.LOCK);
                }
            } else if (keepPick == -9) {
                keepPick = d; keepDoneT = 0;
                sound(Sfx.LOCK);
            }
            if (shootStep == 2 && keepPick != -9) { phase = RUN; phaseT = 0; }   // 两个人都好了：一起揭晓
            return true;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PLAY) {
                if (repeat > 0) return true;
                if (two) return duoKey(k, pad);
                if (playerShoots) {
                    if (!isOk(k)) return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                            || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
                    if (phase == AIM) {
                        lockU = aimU(); lockV = aimV();
                        phase = POWER; phaseT = 0; powerT = 0;
                        sound(Sfx.LOCK);
                    } else if (phase == POWER) {
                        power = powerNow();
                        phase = RUN; phaseT = 0;
                        sound(Sfx.LOCK);
                    }
                    return true;
                }
                // 守门：在球到之前选方向
                int d = -2;
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) d = -1;
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) d = 1;
                else if (k == KeyEvent.KEYCODE_DPAD_UP) d = 2;   // 原地跳
                else if (k == KeyEvent.KEYCODE_DPAD_DOWN || isOk(k)) d = 0;
                if (d == -2) return false;
                if (pressDir == -2 && (phase == RUN || phase == FLIGHT)) {
                    pressDir = d; pressAt = time;
                    keeperDir = d; keeperDiveT = 0.0001f;
                    sound(Sfx.DIVE);
                }
                return true;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                // 手柄（或第二台手机）在开始 / 结算卡片上按 A：2P 加入
                if (pad && !two && (state == TITLE || (state == OVER && cardT > 0.3f))) { setTwo(true); return true; }
                if (state == TITLE || (state == OVER && cardT > 0.3f)) newGame();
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
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == PAUSE) { if (k == KeyEvent.KEYCODE_DPAD_LEFT) newGame(); }
                    else if (state == TITLE) setTwo(!two);   // ◀ ▶ 选一个人 / 两个人（结算卡片上不响应，免得误按把结果翻掉）
                    return true;
            }
            return false;
        }

        // ------------------------------------------------------------ 瞄准 / 力量（来回晃，带缓动）

        private static float pingPong(float t) {
            float ph = ((t % 2f) + 2f) % 2f;
            return ph < 1 ? -1 + 2 * easeInOutCubic(ph) : 1 - 2 * easeInOutCubic(ph - 1);
        }

        private float aimU() { return pingPong(aimT / (baby ? 1.5f : 0.95f)) * (baby ? 0.92f : 1.12f); }

        private float aimV() {
            float p = pingPong(aimT / (baby ? 2.3f : 1.45f) + 0.5f);
            return baby ? 0.5f + 0.32f * p : 0.55f + 0.53f * p;
        }

        private float powerNow() { return 0.5f + 0.5f * pingPong(powerT / (baby ? 1.0f : 0.62f) - 0.5f); }

        private boolean powerGood(float p) { return p >= 0.4f && p <= (baby ? 0.95f : 0.86f); }

        private float goalX(float u) { return GX + u * GHW; }

        private float goalY(float v) { return GBOT - v * (GBOT - GTOP); }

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
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时暂停
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            ui.fx.update(dt);
            for (Critter k : all) k.update(dt);
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt;
                b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                b.vy += (180 - b.vy) * Math.min(1, dt * 2); b.vx *= (1 - dt * 0.8f);
                if (b.life <= 0) it.remove();
            }
            shake = Math.max(0, shake - dt);
            scorePulseP = Math.max(0, scorePulseP - dt * 3);
            scorePulseC = Math.max(0, scorePulseC - dt * 3);
            crowdCheer = Math.max(0, crowdCheer - dt * 0.6f);
            netT += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            bannerT += dt;
            if (state != PLAY) {
                if (state == TITLE) aimT += dt * tAimSpeed();   // 开始画面里瞄准圈也晃晃
                return;
            }
            phaseT += dt;
            shootDoneT += dt; keepDoneT += dt;
            if (keeperDiveT > 0) keeperDiveT += dt;
            switch (phase) {
                case INTRO:
                    if (phaseT > 1.3f) {
                        phaseT = 0;
                        if (two) { phase = AIM; shootStep = 0; keepPick = -9; }
                        else if (playerShoots) { phase = AIM; aimT = random.nextFloat() * 2; }
                        else cpuPrepare();
                    }
                    break;
                case AIM: aimT += dt * tAimSpeed(); if (two && shootStep == 1) powerT += dt * tPowerSpeed(); break;
                case POWER: powerT += dt * tPowerSpeed(); break;
                case RUN:
                    if (two) { if (phaseT >= 0.45f) duoKick(); }
                    else if (playerShoots && phaseT >= 0.45f) playerKick();
                    else if (!playerShoots && phaseT >= cpuRunTime()) cpuKick();
                    break;
                case FLIGHT: updateFlight(dt); break;
                case RESULT:
                    updateAfter(dt);
                    if (phaseT > 2.2f) finishKick();
                    break;
            }
        }

        private float cpuRunTime() { return baby ? 1.9f : 1.25f; }

        private void cpuPrepare() {
            // 电脑选一个方向；有时会踢偏（宝宝模式更常踢偏）
            targetU = (random.nextFloat() * 2 - 1) * 0.85f;
            targetV = 0.15f + random.nextFloat() * 0.7f;
            if (random.nextFloat() < (baby ? 0.25f : 0.1f) * tCpuMiss()) {
                if (random.nextBoolean()) targetU = Math.signum(targetU + 0.001f) * (1.1f + random.nextFloat() * 0.12f);
                else targetV = 1.1f + random.nextFloat() * 0.1f;
            }
            power = 0.65f;
            phase = RUN; phaseT = 0;
        }

        private void playerKick() {
            float u = lockU, v = lockV, p = power;
            float over = baby ? 0.95f : 0.86f;
            if (p > over) v += (p - over) * 4.5f;   // 太用力：往上飞
            if (p < 0.25f) v *= 0.6f;                // 太轻：贴地慢慢滚
            targetU = u; targetV = v;
            flightTime = 0.95f - 0.45f * p;
            // 电脑门将：猜对方向的概率（宝宝模式经常扑错）
            int zone = u < -0.33f ? -1 : u > 0.33f ? 1 : 0;
            float right = (baby ? 0.15f : 0.4f) * tKeeper();
            if (random.nextFloat() < right) keeperDir = zone;
            else { int[] other = new int[2]; int n = 0; for (int d = -1; d <= 1; d++) if (d != zone) other[n++] = d; keeperDir = other[random.nextInt(2)]; }
            keeperDiveT = 0.0001f;
            kickAt = time;
            phase = FLIGHT; phaseT = 0;
            shake = 0.08f;
            bearS.jump(1);
            sound(Sfx.KICK);
        }

        /** 双人：两个人都选好了，按踢球方向 + 力量算出球的落点，守门的人同时扑出去。 */
        private void duoKick() {
            float p = power, over = baby ? 0.95f : 0.86f;
            targetU = shootDir * 0.62f + (random.nextFloat() - 0.5f) * (shootDir == 0 ? 0.24f : 0.2f);
            targetV = 0.2f + 0.55f * p;
            if (p > over) targetV = 1.1f + (p - over) * 2;   // 太用力：飞过横梁
            if (p < 0.25f) targetV = 0.08f;                  // 太轻：贴地滚
            flightTime = 0.95f - 0.45f * p;
            keeperDir = keepPick; keeperDiveT = 0.0001f;
            kickAt = time;
            phase = FLIGHT; phaseT = 0;
            shake = 0.08f;
            (playerShoots ? bearS : pengS).jump(1);
            sound(Sfx.KICK);
            sound(Sfx.DIVE);
        }

        private void cpuKick() {
            flightTime = baby ? 1.05f : 0.75f;
            pengS.jump(1);
            kickAt = time;
            phase = FLIGHT; phaseT = 0;
            shake = 0.08f;
            sound(Sfx.KICK);
        }

        private void updateFlight(float dt) {
            float t = Math.min(1, phaseT / flightTime);
            float e = 0.35f * t + 0.65f * easeOutCubic(t);
            float tx = goalX(targetU), ty = goalY(targetV);
            float arc = (float) Math.sin(Math.PI * t) * (40 + 90 * Math.min(1, targetV));
            ballX = SPOT_X + (tx - SPOT_X) * e;
            ballY = SPOT_Y + (ty - SPOT_Y) * e - arc * (1 - e) * 0.6f;
            ballR = 30 + (14 - 30) * e;
            ballRot += dt * 900 * (1 - t * 0.5f);
            if (t >= 1) resolve();
        }

        /** 门将在球到的那一刻能扑到哪里。 */
        private boolean keeperReaches(float u, float v) {
            if (playerShoots) {   // 电脑门将
                float weak = power < 0.3f ? 0.3f : 0;
                if (keeperDir == 0) return Math.abs(u) < 0.38f + weak && v < 1.0f;
                float ku = keeperDir * 0.6f;
                return Math.abs(u - ku) < 0.42f + weak && v < 0.85f;
            }
            float extra = (baby ? 0.18f : 0) + tSaveRange();
            if (pressDir == -2) return Math.abs(u) < 0.28f + extra && v < 0.6f;
            float prog = Math.max(0, Math.min(1, (kickAt + flightTime - pressAt + 0.05f) / 0.3f));
            if (pressDir == 0) return Math.abs(u) < 0.36f + extra && v < 0.75f;
            if (pressDir == 2) return Math.abs(u) < 0.36f + extra && v < 1.02f && prog > 0.4f;
            float ku = pressDir * 0.6f * easeOutCubic(prog);
            return Math.abs(u - ku) < 0.42f + extra && v < 0.9f + extra * 0.3f;
        }

        private void resolve() {
            float u = targetU, v = targetV, au = Math.abs(u);
            phase = RESULT; phaseT = 0; afterT = 0;
            boolean postHit = (au >= 0.97f && au <= 1.05f && v <= 1.05f) || (v >= 0.97f && v <= 1.05f && au <= 1.05f);
            if (two) postHit = false;   // 双人：结果只看方向和力量，小朋友看得懂
            if (two && v > 1.05f) result = R_OVER;
            else if (two) result = keepPick == shootDir ? R_SAVE : R_GOAL;
            else if (au > 1.05f) result = R_WIDE;
            else if (v > 1.05f) result = R_OVER;
            else if (postHit) result = random.nextFloat() < 0.35f ? R_POST_IN : R_POST;
            else if (keeperReaches(u, v)) result = R_SAVE;
            else result = R_GOAL;
            boolean goodForUs = playerShoots == (result == R_GOAL || result == R_POST_IN);
            switch (result) {
                case R_GOAL: case R_POST_IN:
                    netT = 0; netU = u; netV = Math.min(0.95f, v);
                    if (result == R_POST_IN) { sound(Sfx.POST); pop(800, 200, "碰柱进啦！", 0xFFFF9800, 56); }
                    sound(Sfx.NET);
                    bounceVx = 0; bounceVy = 0;
                    break;
                case R_SAVE:
                    sound(Sfx.SAVE);
                    (playerShoots ? pengK : bearK).poke();
                    bounceVx = (u >= 0 ? 1 : -1) * (300 + random.nextFloat() * 200); bounceVy = -260;
                    break;
                case R_POST:
                    sound(Sfx.POST);
                    shake = 0.15f;
                    bounceVx = -Math.signum(u) * 200; bounceVy = 380;
                    if (v >= 0.97f && au <= 1.05f) { bounceVx = (random.nextFloat() - 0.5f) * 300; bounceVy = 400; }
                    break;
                default:
                    bounceVx = Math.signum(u) * 160; bounceVy = result == R_OVER ? -200 : 0;
                    break;
            }
            if (two) {   // 双人：谁表现好就夸谁，没进也是鼓励的话
                String sh = playerShoots ? "1P" : "2P", kp = playerShoots ? "2P" : "1P";
                int sc = playerShoots ? BLUE : RED, kc = playerShoots ? RED : BLUE;
                if (result == R_GOAL) {
                    crowdCheer = 1.2f; sound(Sfx.CHEER); celebrate = 0.0001f; confetti(60);
                    pop(800, 150, sh + " 进球啦！", sc, 84);
                } else if (result == R_SAVE) {
                    crowdCheer = 1.2f; sound(Sfx.CHEER);
                    pop(800, 150, kp + " 扑住啦！好厉害！", kc, 70);
                } else {
                    sound(Sfx.AWW);
                    pop(800, 150, "飞高啦，差一点点！", 0xFF5C6BC0, 60);
                }
                return;
            }
            if (goodForUs) {
                crowdCheer = 1.2f;
                sound(Sfx.CHEER);
                celebrate = 0.0001f;
                if (playerShoots) { confetti(60); pop(800, 150, result == R_POST_IN ? "进球！" : "进球啦！", 0xFF43A047, 84); }
                else pop(800, 150, result == R_SAVE ? "扑住啦！好厉害！" : (result == R_WIDE || result == R_OVER) ? "企鹅踢偏啦！" : "打在门柱上！", 0xFF43A047, 70);
            } else {
                sound(Sfx.AWW);
                String s;
                if (playerShoots) s = result == R_SAVE ? "被扑住了，差一点点！" : result == R_POST ? "打在门柱上啦！" : "哎呀，偏了一点点";
                else s = "企鹅进球了，下次扑住它！";
                pop(800, 150, s, 0xFF5C6BC0, 60);
            }
        }

        private void updateAfter(float dt) {
            afterT += dt;
            if (result == R_GOAL || result == R_POST_IN) {
                // 球钻进网里，往下落再弹两下
                float t = Math.min(1, afterT / 0.6f);
                float gy = goalY(netV), floor = GBOT - 18;
                ballY = gy + (floor - gy) * easeOutBounce(t);
                ballR = 14 - 2 * easeOutCubic(t);
                ballRot += dt * 200 * (1 - t);
            } else {
                ballX += bounceVx * dt; ballY += bounceVy * dt;
                bounceVy += 700 * dt;
                bounceVx *= (1 - dt * 0.8f);
                if (ballY > 620 && bounceVy > 0) { ballY = 620; bounceVy *= -0.45f; }
                ballRot += dt * bounceVx * 2;
            }
            if (celebrate > 0) celebrate += dt;
        }

        private void confetti(int n) {
            int[] cols = {Color.rgb(255, 82, 82), Color.rgb(255, 213, 79), Color.rgb(105, 240, 174), Color.rgb(64, 196, 255), Color.rgb(234, 128, 252)};
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = new Bit();
                b.x = random.nextFloat() * 1600; b.y = -20 - random.nextFloat() * 200;
                b.vx = (random.nextFloat() - 0.5f) * 200; b.vy = 100 + random.nextFloat() * 150;
                b.vr = (random.nextFloat() - 0.5f) * 720;
                b.max = b.life = 2.5f + random.nextFloat() * 1.5f; b.color = cols[i % cols.length];
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) { ui.fx.text(x, y, s, color, size); }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n = 7.5625f, d = 2.75f;
            if (t < 1 / d) return n * t * t;
            if (t < 2 / d) { t -= 1.5f / d; return n * t * t + 0.75f; }
            if (t < 2.5f / d) { t -= 2.25f / d; return n * t * t + 0.9375f; }
            t -= 2.625f / d; return n * t * t + 0.984375f;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2;
            ui.frame(s, ox - shx, oy, w, h);   // HUD / 卡片不跟着抖
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, Y(200), Color.rgb(25, 32, 72), Color.rgb(57, 73, 171), Shader.TileMode.CLAMP);
                grass = new LinearGradient(0, Y(450), 0, h, Color.rgb(102, 187, 106), Color.rgb(46, 125, 50), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(460), paint);
            paint.setShader(null);
            drawCrowd(c, w);
            // 广告牌
            paint.setColor(Color.rgb(21, 101, 192));
            c.drawRect(0, Y(410), w, Y(462), paint);
            text.setTextSize(30 * s);
            for (int i = 0; i < 6; i++) {
                text.setColor(i % 2 == 0 ? Color.rgb(255, 213, 79) : Color.WHITE);
                c.drawText(i % 2 == 0 ? "加油 ⚽" : two ? "蓝熊 vs 红狐" : "小熊 vs 企鹅", X(140 + i * 270), Y(446), text);
            }
            // 草地 + 条纹
            paint.setColor(Color.WHITE);
            paint.setShader(grass);
            c.drawRect(0, Y(460), w, h, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(28, 255, 255, 255));
            for (int i = -6; i <= 6; i += 2) {
                path.reset();
                path.moveTo(X(800 + i * 130), Y(460)); path.lineTo(X(800 + (i + 1) * 130), Y(460));
                path.lineTo(X(800 + (i + 1) * 330), Y(900)); path.lineTo(X(800 + i * 330), Y(900)); path.close();
                c.drawPath(path, paint);
            }
            // 禁区线
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(200, 255, 255, 255));
            path.reset();
            path.moveTo(X(330), Y(522)); path.lineTo(X(1270), Y(522));
            path.moveTo(X(330), Y(522)); path.lineTo(X(180), Y(700)); path.lineTo(X(1420), Y(700)); path.lineTo(X(1270), Y(522));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            rect.set(X(SPOT_X - 16), Y(SPOT_Y + 18), X(SPOT_X + 16), Y(SPOT_Y + 30));
            c.drawOval(rect, paint);

            boolean inNet = state == PLAY && phase == RESULT && (result == R_GOAL || result == R_POST_IN);
            drawNet(c);
            if (inNet) drawBall(c);
            drawKeeper(c);
            drawPosts(c);
            // 影子：守门时宝宝模式提前提示企鹅要踢的位置
            if (state == PLAY && !two && !playerShoots && phase == RUN) {
                float lead = baby ? 0.9f : 0.25f, left = cpuRunTime() - phaseT;
                if (left < lead) {
                    float a = 1 - left / lead;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6 * s);
                    paint.setColor(Color.argb((int) ((baby ? 200 : 90) * a), 255, 235, 59));
                    float tx = goalX(Math.max(-1.1f, Math.min(1.1f, targetU))), ty = goalY(Math.min(1.1f, targetV));
                    c.drawCircle(X(tx), Y(ty), (60 - 30 * easeOutCubic(a)) * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            if (state == PLAY || state == TITLE) drawShooter(c);
            if (!inNet) drawBall(c);
            if (state == PLAY && !two && playerShoots && (phase == AIM || phase == POWER || phase == RUN)) drawAim(c);
            if (state == TITLE) drawTitleAim(c);
            if (state == PLAY && !two && !playerShoots && (phase == RUN || phase == FLIGHT) && pressDir == -2) drawKeepHint(c);
            if (state == PLAY && two && (phase == AIM || phase == RUN)) drawDuo(c);

            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 2));
                paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.save();
                c.translate(X(b.x), Y(b.y));
                c.rotate(b.rot);
                c.scale(1, (float) Math.abs(Math.cos(b.rot * 0.05)) + 0.2f);
                c.drawRect(-7 * s, -4 * s, 7 * s, 4 * s, paint);
                c.restore();
            }
            ui.fx.draw(c);
            if (state == PLAY && phase == INTRO) drawBanner(c, w);
            if (state != TITLE) drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
            Tune.draw(c, w, h);
        }

        private static final int[] FAN_COLS = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(66, 165, 245), Color.rgb(255, 255, 255), Color.rgb(171, 71, 188), Color.rgb(255, 138, 101)};

        /** 观众贴图：深色描边 + 衣服下暗上亮 + 脑袋高光（统一画风），按缩放比例重画一次。 */
        private void buildFans() {
            fanS = s;
            int bw = (int) Math.ceil(52 * s), bh = (int) Math.ceil(72 * s);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            RectF r = new RectF();
            for (int i = 0; i < 12; i++) {
                if (fans[i] != null) fans[i].recycle();
                Bitmap bm = Bitmap.createBitmap(Math.max(1, bw), Math.max(1, bh), Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bm);
                c.scale(s, s);
                c.translate(26, 26);   // 原点 = 观众的 (x, ry)
                int col = FAN_COLS[i % 6], skin = i >= 6 ? Color.rgb(141, 110, 99) : Color.rgb(255, 224, 178);
                float o = 3;
                p.setColor(Toon.OUTLINE);
                r.set(-20 - o, 4 - o, 20 + o, 40 + o); c.drawRoundRect(r, 12 + o, 12 + o, p);
                c.drawCircle(0, -6, 14 + o, p);
                p.setColor(Toon.dark(col, 0.8f));
                r.set(-20, 4, 20, 40); c.drawRoundRect(r, 12, 12, p);
                p.setColor(col);
                r.set(-20, 4, 20, 33); c.drawRoundRect(r, 12, 12, p);
                p.setColor(skin);
                c.drawCircle(0, -6, 14, p);
                p.setColor(Toon.dark(skin, 0.86f));
                r.set(-14, -6, 14, 8); c.save(); c.clipRect(-15, 2, 15, 9); c.drawOval(r, p); c.restore();
                p.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(-5, -12, 4, p);
                r.set(-13, 8, -3, 12); c.drawRoundRect(r, 2, 2, p);
                fans[i] = bm;
            }
        }

        private void drawCrowd(Canvas c, int w) {
            if (fanS != s) buildFans();
            paint.setColor(Color.rgb(48, 40, 80));
            c.drawRect(0, Y(60), w, Y(412), paint);
            for (int row = 0; row < 6; row++) {
                float ry = 110 + row * 54;
                for (int i = 0; i < 30; i++) {
                    float x = (i * 56 + (row % 2) * 28) - 20;
                    int seed = row * 31 + i;
                    float jump = 0;
                    if (crowdCheer > 0) jump = Math.abs((float) Math.sin(time * (7 + seed % 4) + seed)) * 18 * Math.min(1, crowdCheer);
                    else jump = Math.abs((float) Math.sin(time * 2 + seed)) * 3;
                    if (crowdCheer > 0 && seed % 5 == 0) {   // 举起小旗子
                        paint.setColor(Toon.OUTLINE);
                        c.drawRect(X(x + 14), Y(ry - jump - 42), X(x + 21), Y(ry - jump), paint);
                        c.drawRect(X(x + 19), Y(ry - jump - 42), X(x + 46), Y(ry - jump - 22), paint);
                        paint.setColor(FAN_COLS[(seed + 2) % FAN_COLS.length]);
                        c.drawRect(X(x + 16), Y(ry - jump - 40), X(x + 19), Y(ry - jump), paint);
                        c.drawRect(X(x + 19), Y(ry - jump - 40), X(x + 44), Y(ry - jump - 24), paint);
                    }
                    c.drawBitmap(fans[seed % 6 + (seed % 3 == 0 ? 6 : 0)], X(x - 26), Y(ry - jump - 26), null);
                }
            }
        }

        private void drawNet(Canvas c) {
            float l = GX - GHW, r = GX + GHW, inset = 40, depthTop = 26;
            // 网后面的阴影
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(l + inset), Y(GTOP + depthTop), X(r - inset), Y(GBOT));
            c.drawRect(rect, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f * s);
            paint.setColor(Color.argb(170, 255, 255, 255));
            // 网格：进球时以落点为中心泛起涟漪
            int nx = 24, ny = 10;
            float ix = goalX(netU), iy = goalY(netV);
            for (int j = 0; j <= ny; j++) {
                path.reset();
                for (int i = 0; i <= nx; i++) {
                    float x = l + inset + (r - l - inset * 2) * i / nx, y = GTOP + depthTop + (GBOT - GTOP - depthTop) * j / ny;
                    float[] d = ripple(x, y, ix, iy);
                    if (i == 0) path.moveTo(X(x + d[0]), Y(y + d[1])); else path.lineTo(X(x + d[0]), Y(y + d[1]));
                }
                c.drawPath(path, paint);
            }
            for (int i = 0; i <= nx; i++) {
                path.reset();
                for (int j = 0; j <= ny; j++) {
                    float x = l + inset + (r - l - inset * 2) * i / nx, y = GTOP + depthTop + (GBOT - GTOP - depthTop) * j / ny;
                    float[] d = ripple(x, y, ix, iy);
                    if (j == 0) path.moveTo(X(x + d[0]), Y(y + d[1])); else path.lineTo(X(x + d[0]), Y(y + d[1]));
                }
                c.drawPath(path, paint);
            }
            // 侧网
            for (int sd = -1; sd <= 1; sd += 2) {
                float px = sd < 0 ? l : r, qx = sd < 0 ? l + inset : r - inset;
                for (int k = 0; k <= 4; k++) {
                    float f = k / 4f;
                    c.drawLine(X(px + (qx - px) * f), Y(GTOP + depthTop * f), X(px + (qx - px) * f), Y(GBOT), paint);
                }
                c.drawLine(X(px), Y(GTOP), X(qx), Y(GTOP + depthTop), paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        private final float[] rip = new float[2];

        private float[] ripple(float x, float y, float ix, float iy) {
            rip[0] = 0; rip[1] = 0;
            if (netT > 2.5f) return rip;
            float dx = x - ix, dy = y - iy, d = (float) Math.sqrt(dx * dx + dy * dy);
            // 衰减的波：离落点越近、时间越早，鼓得越厉害
            float amp = 22 * (float) Math.exp(-netT * 2.2f) * (float) Math.exp(-d / 260f);
            float wv = (float) Math.sin(d * 0.045f - netT * 14);
            float push = amp * (0.6f + 0.4f * wv);
            if (d > 1) { rip[0] = dx / d * push * 0.5f; rip[1] = dy / d * push * 0.5f - push * 0.3f; }
            return rip;
        }

        private void drawPosts(Canvas c) {
            float l = GX - GHW, r = GX + GHW, pw = 16, o = 3.5f;
            paint.setColor(Color.argb(70, 0, 0, 0));
            c.drawRect(X(l - pw / 2 + 6), Y(GTOP - pw / 2 + 6), X(r + pw / 2 + 6), Y(GTOP + pw / 2 + 6), paint);
            paint.setColor(Toon.OUTLINE);
            c.drawRect(X(l - pw / 2 - o), Y(GTOP - pw / 2 - o), X(l + pw / 2 + o), Y(GBOT + o), paint);
            c.drawRect(X(r - pw / 2 - o), Y(GTOP - pw / 2 - o), X(r + pw / 2 + o), Y(GBOT + o), paint);
            c.drawRect(X(l - pw / 2 - o), Y(GTOP - pw / 2 - o), X(r + pw / 2 + o), Y(GTOP + pw / 2 + o), paint);
            paint.setColor(Color.WHITE);
            c.drawRect(X(l - pw / 2), Y(GTOP - pw / 2), X(l + pw / 2), Y(GBOT), paint);
            c.drawRect(X(r - pw / 2), Y(GTOP - pw / 2), X(r + pw / 2), Y(GBOT), paint);
            c.drawRect(X(l - pw / 2), Y(GTOP - pw / 2), X(r + pw / 2), Y(GTOP + pw / 2), paint);
            paint.setColor(Color.rgb(207, 216, 220));
            c.drawRect(X(l + 2), Y(GTOP), X(l + pw / 2), Y(GBOT), paint);
            c.drawRect(X(r + 2), Y(GTOP), X(r + pw / 2), Y(GBOT), paint);
        }

        private void drawKeeper(Canvas c) {
            // 门将：我们踢时是企鹅，我们守时是小熊（共享角色库 Critter）
            boolean bear = state == PLAY && !playerShoots;
            float dive = 0, dir = keeperDir;
            boolean diving = state == PLAY && keeperDiveT > 0 && (phase == FLIGHT || phase == RESULT || phase == RUN);
            if (diving) dive = easeOutCubic(Math.min(1, keeperDiveT / 0.32f));
            float sway = state == PLAY && (phase == FLIGHT || phase == RESULT) && keeperDiveT > 0 ? 0 : (float) Math.sin(time * 3) * 0.06f;
            float ku, kyOff, rot;
            if (dir == 2) { ku = 0; kyOff = -110 * (float) Math.sin(Math.min(1, keeperDiveT / 0.6f) * Math.PI); rot = 0; }
            else {
                ku = sway + dir * 0.6f * dive;
                kyOff = -60 * (float) Math.sin(dive * Math.PI) * (dir == 0 ? 0 : 1) - (dir == 0 ? 20 * dive : 0);
                rot = dir * 72 * dive;
            }
            if (dir != 0 && dir != 2 && dive >= 1) kyOff = 30;   // 扑出去以后躺在地上
            float kx = goalX(ku), ky = GBOT - 4 + kyOff;
            paint.setColor(Color.argb(60, 0, 0, 0));
            float sk = 1 - Math.min(0.4f, Math.max(0, -kyOff) / 200f);
            rect.set(X(kx - 60 * sk), Y(GBOT - 14), X(kx + 60 * sk), Y(GBOT + 8));
            c.drawOval(rect, paint);
            Critter k = bear ? bearK : pengK;
            boolean conceded = result == R_GOAL || result == R_POST_IN;
            if (state == PLAY && phase == RESULT) k.pose = conceded ? Toon.SAD : Toon.HAPPY;
            else if (diving) k.pose = Toon.JUMP;
            else k.pose = Toon.IDLE;
            c.save();
            c.rotate(rot, X(kx), Y(ky - 90));
            k.draw(c, X(kx), Y(ky), 290 * s);
            c.restore();
        }

        /** 射门的球员（共享角色库 Critter，侧身朝球跑过去）。 */
        private void drawShooter(Canvas c) {
            boolean bear = state != PLAY || playerShoots;
            float run = 0;
            if (state == PLAY && phase == RUN) run = playerShoots ? Math.min(1, phaseT / 0.45f) : Math.min(1, phaseT / cpuRunTime());
            if (state == PLAY && (phase == FLIGHT || phase == RESULT)) run = 1;
            float runE = easeInCubic(run);
            float x0 = 610, y0 = 900, x1 = 735, y1 = 830;
            float x = x0 + (x1 - x0) * runE, y = y0 + (y1 - y0) * runE;
            Critter k = bear ? bearS : pengS;
            k.face = 1;
            if (state == PLAY && phase == RUN) k.pose = Toon.RUN;
            else if (state == PLAY && phase == FLIGHT) k.pose = Toon.JUMP;
            else if (state == PLAY && phase == RESULT) k.pose = (result == R_GOAL || result == R_POST_IN) ? Toon.HAPPY : Toon.SAD;
            else k.pose = Toon.IDLE;
            k.draw(c, X(x), Y(y), 330 * s);
        }

        private void drawBall(Canvas c) {
            float r = ballR;
            float shadowY = ballY + r * 0.9f;
            if (state == PLAY && phase == FLIGHT) {   // 飞在空中时影子贴着地面走
                float t = Math.min(1, phaseT / flightTime);
                shadowY = SPOT_Y + 28 + (GBOT - 4 - SPOT_Y - 28) * (0.35f * t + 0.65f * easeOutCubic(t));
            }
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(ballX - r), Y(shadowY - r * 0.25f), X(ballX + r), Y(shadowY + r * 0.25f));
            c.drawOval(rect, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(ballX), Y(ballY), (r + Math.max(2, r * 0.1f)) * s, paint);
            c.save();
            c.translate(X(ballX), Y(ballY));
            c.rotate(ballRot);
            paint.setColor(Color.rgb(224, 230, 234));
            c.drawCircle(0, 0, r * s, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-r * 0.1f * s, -r * 0.12f * s, r * 0.86f * s, paint);
            paint.setColor(Color.rgb(38, 50, 56));
            path.reset();
            for (int i = 0; i < 5; i++) {
                double a = -Math.PI / 2 + i * Math.PI * 2 / 5;
                float px = (float) Math.cos(a) * r * 0.38f * s, py = (float) Math.sin(a) * r * 0.38f * s;
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            c.drawPath(path, paint);
            for (int i = 0; i < 5; i++) {
                double a = -Math.PI / 2 + i * Math.PI * 2 / 5 + Math.PI / 5;
                c.drawCircle((float) Math.cos(a) * r * 0.85f * s, (float) Math.sin(a) * r * 0.85f * s, r * 0.2f * s, paint);
            }
            c.restore();
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawCircle(X(ballX - r * 0.4f), Y(ballY - r * 0.45f), r * 0.18f * s, paint);
        }

        private void drawAim(Canvas c) {
            float u = phase == AIM ? aimU() : lockU, v = phase == AIM ? aimV() : lockV;
            float x = goalX(u), y = goalY(v);
            boolean locked = phase != AIM;
            float pulse = locked ? 1 + 0.12f * (float) Math.sin(Math.min(1, phaseT * 4) * Math.PI) : 1;
            // 瞄准轨迹上淡淡的小点
            if (!locked) {
                for (int i = 1; i <= 5; i++) {
                    float t0 = aimT;
                    aimT -= i * 0.05f;
                    float px = goalX(aimU()), py = goalY(aimV());
                    aimT = t0;
                    paint.setColor(Color.argb(120 - i * 20, 255, 235, 59));
                    c.drawCircle(X(px), Y(py), (8 - i) * s, paint);
                }
            }
            float r = 42 * pulse;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7 * s);
            paint.setColor(locked ? Color.rgb(105, 240, 174) : Color.rgb(255, 235, 59));
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setStrokeWidth(4 * s);
            c.drawCircle(X(x), Y(y), r * 0.45f * s, paint);
            c.drawLine(X(x - r * 1.3f), Y(y), X(x - r * 0.6f), Y(y), paint);
            c.drawLine(X(x + r * 0.6f), Y(y), X(x + r * 1.3f), Y(y), paint);
            c.drawLine(X(x), Y(y - r * 1.3f), X(x), Y(y - r * 0.6f), paint);
            c.drawLine(X(x), Y(y + r * 0.6f), X(x), Y(y + r * 1.3f), paint);
            paint.setStyle(Paint.Style.FILL);
            // 力量条（球右边）
            if (phase == POWER || phase == RUN) drawPower(c, phase == POWER ? powerNow() : power, easeOutBack(Math.min(1, (phase == POWER ? phaseT : 1) / 0.3f)));
            // 提示
            String hint = phase == AIM ? "按 OK 定方向" : phase == POWER ? "再按 OK 定力量" : null;
            if (hint != null) {
                float k = easeOutBack(Math.min(1, phaseT / 0.3f));
                c.save();
                c.scale(k, k, X(800), Y(615));
                ui.label(c, hint, 800, 630, 44, Color.WHITE, Ui.INK, Paint.Align.CENTER);
                c.restore();
            }
        }

        /** 力量条（球右边）：绿色是好力量，太满变红会飞高。 */
        private void drawPower(Canvas c, float p, float appear) {
            {
                float bx = 900, top = 600, bot = 840, bw = 40;
                c.save();
                c.scale(appear, appear, X(bx + bw / 2), Y(bot));
                paint.setColor(Toon.OUTLINE);
                rect.set(X(bx - 9), Y(top - 9), X(bx + bw + 9), Y(bot + 9));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                paint.setColor(Color.rgb(84, 74, 96));
                rect.set(X(bx - 5), Y(top - 5), X(bx + bw + 5), Y(bot + 5));
                c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                // 绿色的好力量区
                float g0 = 0.4f, g1 = baby ? 0.95f : 0.86f;
                paint.setColor(Color.argb(110, 105, 240, 174));
                rect.set(X(bx), Y(bot - (bot - top) * g1), X(bx + bw), Y(bot - (bot - top) * g0));
                c.drawRect(rect, paint);
                paint.setColor(powerGood(p) ? Color.rgb(105, 240, 174) : p > g1 ? Color.rgb(255, 82, 82) : Color.rgb(255, 213, 79));
                rect.set(X(bx + 6), Y(bot - (bot - top) * p), X(bx + bw - 6), Y(bot));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                ui.label(c, "力量", bx + bw / 2, top - 22, 30, Color.WHITE, Ui.INK, Paint.Align.CENTER);
                c.restore();
            }
        }

        /**
         * 双人选择面板：左边是踢球的人，右边是守门的人，各自用自己的颜色。
         * 只显示该按什么、按好了打个勾，不显示选了哪边，免得对方偷看。
         */
        private void drawDuo(Canvas c) {
            boolean p1Shoots = playerShoots;
            String shName = p1Shoots ? "1P 踢球" : "2P 踢球", kpName = p1Shoots ? "2P 守门" : "1P 守门";
            String shOk = p1Shoots ? "OK" : "A", kpOk = p1Shoots ? "A" : "OK";
            int shCol = p1Shoots ? BLUE : RED, kpCol = p1Shoots ? RED : BLUE;
            float in = easeOutBack(Math.min(1, (phase == AIM ? phaseT : 1) / 0.35f));
            // 踢球的人（左下，靠着射门的球员）
            String l1, l2;
            boolean shDone = shootStep >= 2;
            if (shootStep == 0) { l1 = "选方向"; l2 = "◀  " + shOk + "  ▶"; }
            else if (shootStep == 1) { l1 = "再按 " + shOk; l2 = "定力量"; }
            else { l1 = "✓ 好了"; l2 = "等对方…"; }
            duoPanel(c, 250, shName, l1, l2, shCol, in, shDone, shootDoneT);
            boolean kpDone = keepPick != -9;
            duoPanel(c, 1350, kpName, kpDone ? "✓ 好了" : "扑哪边？", kpDone ? "等对方…" : "◀  " + kpOk + "  ▶", kpCol, in, kpDone, keepDoneT);
            if (shootStep >= 1) drawPower(c, shootStep == 1 ? powerNow() : power, easeOutBack(Math.min(1, (shootStep == 1 ? powerT : 1) / 0.3f)));
            if (phase == RUN) {   // 揭晓
                float k = easeOutBack(Math.min(1, phaseT / 0.3f));
                c.save();
                c.scale(k, k, X(800), Y(560));
                ui.label(c, "揭晓！", 800, 580, 70, 0xFFFFEB3B, Ui.INK, Paint.Align.CENTER);
                c.restore();
            }
        }

        private void duoPanel(Canvas c, float cx, String who, String l1, String l2, int col, float in, boolean done, float doneT) {
            float pop = done ? 1 + 0.12f * (float) Math.sin(Math.PI * Math.min(1, doneT / 0.3f)) : 1;
            c.save();
            c.scale(in * pop, in * pop, X(cx), Y(720));
            ui.panel(c, cx - 200, 590, cx + 200, 850, 34, done ? 0xFF43A047 : col);
            ui.label(c, who, cx, 650, 46, Color.WHITE, Toon.dark(col, 0.5f), Paint.Align.CENTER);
            ui.label(c, l1, cx, 730, 52, 0xFFFFF59D, Ui.INK, Paint.Align.CENTER);
            ui.label(c, l2, cx, 805, 46, Color.WHITE, Ui.INK, Paint.Align.CENTER);
            c.restore();
        }

        private void drawTitleAim(Canvas c) {
            float x = goalX(aimU()), y = goalY(aimV());
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * s);
            paint.setColor(Color.argb(160, 255, 235, 59));
            c.drawCircle(X(x), Y(y), 40 * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawKeepHint(Canvas c) {
            float k = easeOutBack(Math.min(1, phaseT / 0.3f));
            float y = 640;
            String[] keys = {"◀", "▲", "▶"};
            for (int i = 0; i < 3; i++) {
                float x = 650 + i * 150;
                float bob = (float) Math.sin(time * 6 + i) * 4;
                c.save();
                c.scale(k, k, X(x), Y(y));
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(x), Y(y + bob), 41 * s, paint);
                paint.setColor(Color.rgb(224, 230, 234));
                c.drawCircle(X(x), Y(y + bob), 36 * s, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(X(x - 2), Y(y + bob - 3), 32 * s, paint);
                text.setTextSize(40 * s);
                text.setColor(Color.rgb(55, 71, 79));
                c.drawText(keys[i], X(x), Y(y + bob + 14), text);
                c.restore();
            }
            c.save();
            c.scale(k, k, X(800), Y(555));
            ui.label(c, "看准了就扑！", 800, 570, 40, Color.WHITE, Ui.INK, Paint.Align.CENTER);
            c.restore();
        }

        private void drawBanner(Canvas c, int w) {
            float t = Math.min(1, bannerT / 0.45f), out = phaseT > 1.0f ? easeInCubic(Math.min(1, (phaseT - 1.0f) / 0.3f)) : 0;
            float e = easeOutBack(t);
            float bx = -900 + 1700 * e + 1700 * out;
            String main, sub;
            boolean sudden = pTaken >= 5 && cTaken >= 5;
            int rd = Math.max(pTaken, cTaken) + (pTaken == cTaken ? 1 : 0);
            if (two && playerShoots) { main = "1P 蓝熊踢，2P 红狐守"; sub = sudden ? "一球决胜负" : "第 " + rd + " 轮"; }
            else if (two) { main = "2P 红狐踢，1P 蓝熊守"; sub = sudden ? "一球决胜负" : "第 " + rd + " 轮"; }
            else if (playerShoots) { main = "🐻 轮到小熊踢球"; sub = sudden ? "一球决胜负" : "第 " + rd + " 轮"; }
            else { main = "🐧 企鹅来踢了，小熊守门"; sub = sudden ? "一球决胜负" : "第 " + rd + " 轮"; }
            int col = two ? (playerShoots ? BLUE : RED) : playerShoots ? 0xFFE53935 : 0xFF1E88E5;
            ui.panel(c, bx - 520, 560, bx + 520, 700, 40, col);
            ui.label(c, main, bx, 630, 56, Color.WHITE, Toon.dark(col, 0.55f), Paint.Align.CENTER);
            ui.label(c, sub, bx, 680, 34, 0xFFFFE082, Toon.dark(col, 0.55f), Paint.Align.CENTER);
        }

        private void drawHud(Canvas c, int w, int h) {
            if (two) {
                ui.pill(c, 520, 24, 265, "🐻", "1P 蓝熊 " + pGoals, BLUE, scorePulseP);
                ui.pill(c, 815, 24, 265, "🦊", "2P 红狐 " + cGoals, RED, scorePulseC);
            } else {
                ui.pill(c, 545, 24, 240, "🐻", "小熊 " + pGoals, 0xFFE53935, scorePulseP);
                ui.pill(c, 815, 24, 240, "🐧", "企鹅 " + cGoals, 0xFF1E88E5, scorePulseC);
            }
            ui.label(c, ":", 800, 70, 40, Color.WHITE, Ui.INK, Paint.Align.CENTER);
            // 每一脚的记录：绿 = 进，红 = 没进，浅色 = 还没踢
            int shown = Math.max(5, Math.max(pTaken, cTaken));
            int start = Math.max(0, shown - 7);
            float dr = 11, dy = 112;
            for (int team = 0; team < 2; team++) {
                int[] arr = team == 0 ? pk : ck;
                for (int i = start; i < shown; i++) {
                    int slot = i - start;
                    float x = team == 0 ? 785 - dr - slot * dr * 2.8f : 815 + dr + slot * dr * 2.8f;
                    int v = arr[i];
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(ui.X(x), ui.Y(dy), (dr + 3) * s, paint);
                    paint.setColor(v == 1 ? Color.rgb(102, 187, 106) : v == 2 ? Color.rgb(239, 83, 80) : Color.rgb(236, 230, 226));
                    c.drawCircle(ui.X(x), ui.Y(dy), dr * s, paint);
                    paint.setColor(Color.argb(160, 255, 255, 255));
                    c.drawCircle(ui.X(x - dr * 0.35f), ui.Y(dy - dr * 0.35f), dr * 0.3f * s, paint);
                }
            }
            if (two) ui.pill(c, 1290, 24, 280, "👫", "两个人比赛", 0xFF5C6BC0, 0);
            else ui.pill(c, 1290, 24, 280, "🏆", "赢了 " + wins + " 场", 0xFFFFB300, 0);
            int rd = Math.max(1, Math.max(pTaken, cTaken) + (pTaken == cTaken ? 1 : 0));
            boolean sudden = pTaken >= 5 && cTaken >= 5;
            ui.pill(c, 30, 24, 290, "⚽", sudden ? "决胜球" : "第 " + Math.min(5, rd) + " / 5 轮", 0xFF26A69A, 0);
            if (baby) ui.pill(c, 30, 102, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c, int w, int h) {
            String title, sub, l1, l2 = null, hint;
            int tc = 0xFF43A047;
            if (state == TITLE && two) {
                title = "点球大战"; tc = 0xFF5C6BC0; sub = null;
                l1 = "1P 遥控器（蓝熊） · 2P 手柄（红狐）";
                l2 = "轮流踢、轮流守，两个人都按好了才揭晓！";
                hint = "按 OK 键开始";
            } else if (state == TITLE) {
                title = "点球大战"; sub = null;
                l1 = "踢球：按 OK 定方向，再按 OK 定力量（绿色最好）";
                l2 = "守门：看准了按 ◀ ▶ 扑球，▲ 跳起来，OK 站中间";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = 0xFF42A5F5; sub = two ? "1P " + pGoals + " : " + cGoals + " 2P" : "小熊 " + pGoals + " : " + cGoals + " 企鹅";
                l1 = "◀ 重新开始　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (two) {
                if (winner == 0) { title = "🏆 1P 赢了！"; tc = BLUE; }
                else if (winner == 1) { title = "🏆 2P 赢了！"; tc = RED; }
                else { title = "平局！一样棒！"; tc = 0xFFFF9800; }
                sub = "1P " + pGoals + " : " + cGoals + " 2P";
                l1 = "两个人都踢得真棒，守得也好！"; hint = "按 OK 再踢一场";
            } else if (playerWon) {
                title = "🏆 小熊队赢啦！"; tc = 0xFFFF9800; sub = pGoals + " : " + cGoals + (decidedEarly ? " · 提前锁定胜局" : "");
                l1 = "一共赢了 " + wins + " 场 · 最多连赢 " + bestStreak + " 场"; hint = "按 OK 再踢一场";
            } else {
                title = "差一点点！"; tc = 0xFF7E57C2; sub = pGoals + " : " + cGoals;
                l1 = "企鹅队这次运气好，下次一定能赢！"; hint = "真棒，按 OK 再来一次吧！";
            }
            ui.beginCard(c, Math.max(0, cardT) * 0.4f, 940, 600, tc);
            ui.title(c, title, 800, 260, 80, tc);
            if (sub != null) ui.center(c, sub, 800, 335, state == OVER ? 52 : 40, 0xFFFF9F43);
            else drawModePick(c);
            ui.center(c, l1, 800, 410, 30, 0xFF6D5A63);
            if (l2 != null) ui.center(c, l2, 800, 455, 30, 0xFF6D5A63);
            ui.button(c, 800, 580, 560, 84, hint, 0xFF4CAF50, 1);
            if (state == PAUSE) ui.hints(c, 690, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
            else ui.hints(c, 690, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), state == OVER ? (two ? "返回 选人数" : "🎮 手柄按 A 加入") : two ? "◀ ▶ 选人数" : "🎮 手柄按 A 加入");
            if (two && state != PAUSE) {
                ui.label(c, "1P", 415, 360, 30, Color.WHITE, BLUE, Paint.Align.CENTER);
                ui.label(c, "2P", 1185, 360, 30, Color.WHITE, RED, Paint.Align.CENTER);
            }
            bearM.draw(c, ui.X(415), ui.Y(330), 140 * s);
            pengM.draw(c, ui.X(1185), ui.Y(330), 140 * s);
            ui.endCard(c);
        }

        /** 开始卡片上的人数选择：◀ 一个人 · 两个人 ▶，选中的那个是彩色的。 */
        private void drawModePick(Canvas c) {
            float y = 335;
            String[] names = {"🐻 一个人", "👫 两个人"};
            for (int i = 0; i < 2; i++) {
                boolean on = (i == 1) == two;
                float cx = 680 + i * 240;
                float k = on ? 1 + 0.06f * (float) Math.sin(Math.PI * Math.min(1, cardT)) : 0.92f;
                c.save();
                c.scale(k, k, ui.X(cx), ui.Y(y));
                ui.panel(c, cx - 110, y - 34, cx + 110, y + 34, 34, on ? (i == 1 ? 0xFF5C6BC0 : 0xFF43A047) : 0xFFCFC6C2);
                ui.label(c, names[i], cx, y + 12, 34, Color.WHITE, on ? Ui.INK : 0xFF9E9590, Paint.Align.CENTER);
                c.restore();
            }
            ui.label(c, "◀", 535, y + 12, 40, 0xFFFF9F43, Color.WHITE, Paint.Align.CENTER);
            ui.label(c, "▶", 1065, y + 12, 40, 0xFFFF9F43, Color.WHITE, Paint.Align.CENTER);
        }
    }
}
