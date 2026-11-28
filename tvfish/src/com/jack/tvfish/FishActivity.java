package com.jack.tvfish;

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
import java.util.Random;

/**
 * 快乐钓鱼：小船在湖面上，◀ ▶ 划船，OK 放下鱼线，鱼线在水里时 ▲ ▼ 调深浅。
 * 不同的鱼住在不同的深度。有鱼咬钩时（浮标往下一沉、出现「！」）按 OK，
 * 然后是收线小游戏：按住 OK 浮标往右，松开往左，让它待在绿色区域里，进度满了就钓上来。
 * 钓到的鱼记在图鉴里（存在本机）。没有失败，鱼跑了就再等下一条。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：鱼更爱咬钩、咬钩后自动开始收线，收线小游戏的绿色区域很宽、在外面也会慢慢涨，总数单独记。
 */
public class FishActivity extends Activity {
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
        if (game.keyUp(keyCode)) return true;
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
            if (dir != padDir) {   // 摇杆也要有「松开」，划船和调深浅靠按住
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, WATER = 270, BOTTOM = 850;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, BOOK = 3;
        private static final int READY = 0, DROP = 1, WAIT = 2, BITE = 3, REEL = 4, LIFT = 5, SHOW = 6, BACKUP = 7;
        private static final int SWIM = 0, APPROACH = 1, NIBBLE = 2, HOOKED = 3, FLEE = 4;
        private static final int ROUND = 0, STRIPE = 1, SPOT = 2, FIN = 3, PUFFER = 4, TURTLE = 5, RAINBOW = 6, LANTERN = 7, OCTO = 8, CAT = 9, CRAB = 10, KOI = 11;

        // 鱼的种类：名字、深度范围、长度、速度、出现权重、收线难度、主色、副色
        private static final String[] NAME = {"泡泡鱼", "橙条鱼", "蓝点鱼", "粉粉鱼", "胖河豚", "小乌龟", "彩虹鱼", "灯笼鱼", "小章鱼", "大胡子鲶鱼", "小螃蟹", "金色锦鲤"};
        private static final String[] NOTE = {"游在最浅的地方", "身上有白条纹", "浅水到中间", "尾巴像裙子", "一紧张就鼓起来", "慢慢悠悠", "很少见哦", "住在很深很暗的地方", "深水里的八条腿", "最深的湖底", "在湖底横着走", "最难遇到的宝贝"};
        private static final float[] DMIN = {300, 330, 380, 320, 460, 420, 430, 660, 650, 720, 822, 360};
        private static final float[] DMAX = {460, 520, 600, 560, 700, 700, 720, 830, 820, 830, 826, 660};
        private static final float[] LEN = {74, 92, 96, 88, 84, 104, 104, 100, 84, 150, 76, 124};
        private static final float[] SPEED = {120, 150, 130, 110, 80, 60, 170, 90, 70, 70, 60, 140};
        private static final float[] RARITY = {10, 10, 9, 8, 6, 5, 3, 4, 4, 5, 6, 1.2f};
        private static final float[] DIFF = {0.1f, 0.25f, 0.3f, 0.3f, 0.45f, 0.4f, 0.55f, 0.6f, 0.5f, 0.65f, 0.35f, 0.8f};
        private static final int[] C1 = {Color.rgb(255, 235, 59), Color.rgb(255, 152, 0), Color.rgb(66, 165, 245), Color.rgb(244, 143, 177), Color.rgb(255, 213, 79),
                Color.rgb(102, 187, 106), Color.rgb(77, 182, 172), Color.rgb(92, 107, 192), Color.rgb(239, 83, 80), Color.rgb(141, 110, 99), Color.rgb(255, 112, 67), Color.rgb(255, 193, 7)};
        private static final int[] C2 = {Color.rgb(255, 249, 196), Color.WHITE, Color.rgb(227, 242, 253), Color.rgb(236, 64, 122), Color.rgb(255, 160, 0),
                Color.rgb(46, 125, 50), Color.rgb(255, 255, 255), Color.rgb(255, 241, 118), Color.rgb(255, 205, 210), Color.rgb(215, 204, 200), Color.rgb(255, 204, 188), Color.rgb(255, 255, 255)};

        static final class Fish {
            int sp, mode, dir = 1; float x, y, baseY, x0, x1, t, dur, wait, face = 1, phase, puff, nibT;
        }
        static final class Bubble { float x, y, r, v; }
        static final class Bit { float x, y, vx, vy, life, max; int color; }

        private final ArrayList<Fish> fish = new ArrayList<>();
        private final ArrayList<Bubble> bubbles = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);   // 鱼的深色描边
        private final Ui ui = new Ui();
        private final Toon kid = new Toon();          // 船上钓鱼的小朋友
        private final Critter cat = Critter.cat();    // 卡片上的吉祥物：爱吃鱼的小猫
        private float sadT = 9;                       // 鱼溜走后小朋友难过一会儿
        private static final float AIM = 32;          // 拿钓竿的手臂角度
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        // 宝宝模式：更爱咬钩、自动开始收线、收线几乎不会退
        private final boolean baby = KidCare.baby();
        private final String totalKey = baby ? "total_baby" : "total";

        private int state = TITLE, menuSel, bookSel, line = READY, session, total;
        private final int[] caught = new int[NAME.length];
        private float time, cardT, menuK, sessionPulse, bookPulse;
        // 船
        private float boatX = 600, boatV;
        private boolean holdL, holdR, holdU, holdD, holdOk;
        // 鱼线
        private float hookX, hookY, depth = 420, depthV, lineT, fromX, fromY, biteT, biteDepth, bob;
        private Fish target;          // 正在靠近 / 咬钩 / 上钩的鱼
        private float interestT;
        // 收线小游戏
        private float marker, markerV, zone, zoneW, zFrom, zTo, zT, zDur, zWait, progress, reelTime, reelK;
        // 钓上来
        private int liftSp; private float liftT, liftX0, liftY0, showT; private boolean showNew; private int showCount;
        private Shader sky, water;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("fish", Context.MODE_PRIVATE);
            for (int i = 0; i < NAME.length; i++) caught[i] = prefs.getInt("caught_" + i, 0);
            total = prefs.getInt(totalKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            ol.setColor(Toon.OUTLINE);
            ol.setStyle(Paint.Style.FILL_AND_STROKE);
            ol.setStrokeJoin(Paint.Join.ROUND);
            ol.setStrokeCap(Paint.Cap.ROUND);
            ol.setStrokeWidth(7);
            kid.shirt = 0xFFEF5350; kid.pants = 0xFF1E88E5; kid.hat = Toon.HAT_CAP; kid.hatColor = 0xFFFFD54F;
            kid.rebuild();
            kid.shadow = false;
            kid.holding = true; kid.aim = AIM;
            kid.hand = new Toon.Hand() {   // 钓竿的手柄（竿身在世界坐标里接到竿尖）
                @Override public void draw(Canvas c, Paint p) {
                    p.setShader(null);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Toon.OUTLINE);
                    c.drawRoundRect(-30, -7.5f, 12, 7.5f, 7, 7, p);
                    p.setColor(0xFFC69C6D);
                    c.drawRoundRect(-26, -4, 8, 4, 4, 4, p);
                }
            };
            setFocusable(true);
            for (int i = 0; i < 7; i++) spawn(true);
            for (int i = 0; i < 14; i++) { Bubble b = new Bubble(); resetBubble(b); b.y = WATER + random.nextFloat() * (BOTTOM - WATER); bubbles.add(b); }
            hookX = tipX(); hookY = tipY() + 40;
        }

        private int found() { int n = 0; for (int c : caught) if (c > 0) n++; return n; }

        // ------------------------------------------------------------ 流程

        private void startFishing() {
            state = PLAY; line = READY; target = null; session = 0;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        void onLeave() {
            hidden = true;
            holdL = holdR = holdU = holdD = holdOk = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            holdOk = false;
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == BOOK) { state = TITLE; cardT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyUp(int k) {
            if (isOk(k)) { holdOk = false; return true; }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: holdL = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: holdR = false; return true;
                case KeyEvent.KEYCODE_DPAD_UP: holdU = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: holdD = false; return true;
            }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: holdL = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: holdR = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP: holdU = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: holdD = true; return true;
                }
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    holdOk = true;
                    okPressed();
                    return true;
                }
                return false;
            }
            if (repeat > 0) return true;
            if (state == BOOK) {
                int r = bookSel / 4, col = bookSel % 4;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: r = Math.max(0, r - 1); break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = Math.min(2, r + 1); break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: col = Math.max(0, col - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: col = Math.min(3, col + 1); break;
                    default:
                        if (isOk(k)) { state = TITLE; cardT = 0; sound(Sfx.CLICK); return true; }
                        return false;
                }
                if (r * 4 + col != bookSel) { bookSel = r * 4 + col; bookPulse = 1; sound(Sfx.TICK); }
                return true;
            }
            if (isOk(k)) {
                if (state == TITLE) {
                    if (menuSel == 0) startFishing();
                    else { state = BOOK; cardT = 0; bookPulse = 1; sound(Sfx.CLICK); }
                } else if (state == PAUSE) {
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
                    if (state == TITLE) {
                        int ns = k == KeyEvent.KEYCODE_DPAD_LEFT ? 0 : 1;
                        if (ns != menuSel) { menuSel = ns; sound(Sfx.TICK); }
                    }
                    return true;
            }
            return false;
        }

        private void okPressed() {
            switch (line) {
                case READY:
                    line = DROP; lineT = 0; fromX = hookX; fromY = hookY;
                    sound(Sfx.CAST);
                    break;
                case WAIT:
                case DROP:
                    if (target != null && (target.mode == APPROACH || target.mode == NIBBLE)) { flee(target); target = null; }
                    line = BACKUP; lineT = 0; fromX = hookX; fromY = hookY;
                    sound(Sfx.UP);
                    break;
                case BITE:
                    startReel();
                    break;
                case REEL:
                    markerV = Math.min(1.3f, markerV + 0.35f);   // 点一下也能往右推一点
                    break;
                case SHOW:
                    if (showT > 0.5f) { line = READY; hookX = tipX(); hookY = tipY() + 40; }
                    break;
            }
        }

        private void startReel() {
            if (target == null) { line = WAIT; return; }
            line = REEL;
            target.mode = HOOKED;
            biteDepth = hookY;
            sound(Sfx.HOOK);
            float d = DIFF[target.sp];
            marker = 0.3f; markerV = 0; progress = 0.12f; reelTime = 0; reelK = 0;
            zoneW = baby ? 0.6f : 0.34f - 0.16f * d;
            zone = 0.5f; zFrom = zone; zTo = zone; zT = 1; zWait = 0.6f; zDur = 1;
            pop(hookX, hookY - 80, "上钩啦！", Color.rgb(255, 241, 118), 52);
        }

        // ------------------------------------------------------------ 鱼

        private int pickSpecies() {
            float sum = 0;
            for (float r : RARITY) sum += r;
            float v = random.nextFloat() * sum;
            for (int i = 0; i < RARITY.length; i++) { v -= RARITY[i]; if (v <= 0) return i; }
            return 0;
        }

        private void spawn(boolean anywhere) {
            Fish f = new Fish();
            f.sp = pickSpecies();
            f.baseY = DMIN[f.sp] + random.nextFloat() * (DMAX[f.sp] - DMIN[f.sp]);
            f.y = f.baseY;
            f.phase = random.nextFloat() * 10;
            if (anywhere) f.x = 150 + random.nextFloat() * (W - 300);
            else f.x = random.nextBoolean() ? -LEN[f.sp] : W + LEN[f.sp];
            f.dir = f.x < W / 2 ? 1 : -1;
            f.face = f.dir;
            newLeg(f);
            fish.add(f);
        }

        /** 下一段游动：缓入缓出地游到新位置，偶尔游出画面离开。 */
        private void newLeg(Fish f) {
            f.x0 = f.x;
            float tx;
            if (random.nextFloat() < 0.12f) tx = f.x < W / 2 ? -200 : W + 200;
            else tx = Math.max(80, Math.min(W - 80, f.x + (random.nextBoolean() ? 1 : -1) * (150 + random.nextFloat() * 450)));
            if (f.x < 0) tx = 150 + random.nextFloat() * 500;
            if (f.x > W) tx = W - 150 - random.nextFloat() * 500;
            f.x1 = tx;
            f.dur = Math.max(1.2f, Math.abs(tx - f.x) / SPEED[f.sp]);
            f.t = 0;
            f.dir = tx >= f.x ? 1 : -1;
            f.wait = 0.2f + random.nextFloat() * 1.2f;
        }

        private void flee(Fish f) {
            f.mode = FLEE;
            f.dir = f.x < W / 2 ? -1 : 1;
            f.t = 0;
        }

        private float mouthX(Fish f) { return f.x + f.face * LEN[f.sp] * 0.5f; }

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

        private float boatY() { return WATER - 8 + (float) Math.sin(time * 1.8f) * 5; }
        private float tipX() { return boatX + 150; }
        private float tipY() { return boatY() - 150; }

        private void resetBubble(Bubble b) {
            b.x = 40 + random.nextFloat() * (W - 80); b.y = BOTTOM + random.nextFloat() * 60;
            b.r = 4 + random.nextFloat() * 8; b.v = 40 + random.nextFloat() * 50;
        }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(30, cardT + dt);   // 卡片出现后的秒数（Ui.beginCard 做缓动）
            ui.fx.update(dt);
            sadT += dt;
            // 手要一直握着钓竿，所以开心时只换表情，不做举手蹦跳的 HAPPY 动作
            kid.pose = sadT < 1.6f ? Toon.SAD : Toon.IDLE;
            kid.mood = line == LIFT || line == SHOW ? Toon.EXCITED : line == BITE ? Toon.WOW : line == REEL ? Toon.BRAVE : Toon.MOOD_AUTO;
            kid.update(dt);
            cat.pose = state == PAUSE ? Toon.SLEEP : state == BOOK ? Toon.HAPPY : Toon.IDLE;
            cat.update(dt);
            sessionPulse = Math.max(0, sessionPulse - dt * 3);
            bookPulse = Math.max(0, bookPulse - dt * 4);
            menuK += ((menuSel) - menuK) * Math.min(1, dt * 12);
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; if (b.life <= 0) bits.remove(i);
            }
            if (state == PAUSE) return;
            for (Bubble b : bubbles) {
                b.y -= b.v * dt; b.x += (float) Math.sin(time * 2 + b.r) * 12 * dt;
                if (b.y < WATER + 6) resetBubble(b);
            }

            // 鱼游来游去
            for (int i = fish.size() - 1; i >= 0; i--) {
                Fish f = fish.get(i);
                f.face += (f.dir - f.face) * Math.min(1, dt * 5);   // 掉头：缓缓翻过来
                f.puff = Math.max(0, f.puff - dt);
                switch (f.mode) {
                    case SWIM:
                        if (f.wait > 0) { f.wait -= dt; break; }
                        f.t += dt / f.dur;
                        if (f.t >= 1) {
                            f.x = f.x1;
                            if (f.x < -100 || f.x > W + 100) { fish.remove(i); continue; }
                            newLeg(f);
                        } else f.x = f.x0 + (f.x1 - f.x0) * easeInOutCubic(f.t);
                        f.y = f.baseY + (f.sp == CRAB ? 0 : (float) Math.sin(time * 1.3f + f.phase) * 14);
                        break;
                    case APPROACH: {
                        float tx = hookX - f.dir * LEN[f.sp] * 0.5f, ty = f.sp == CRAB ? f.baseY : hookY;
                        float k = Math.min(1, dt * (1.2f + SPEED[f.sp] / 160));
                        f.x += (tx - f.x) * k; f.y += (ty - f.y) * k;
                        if ((hookX - f.x) * f.dir < 0) f.dir = -f.dir;
                        if (Math.abs(tx - f.x) < 12 && Math.abs(ty - f.y) < 12) { f.mode = NIBBLE; f.nibT = 0; }
                        break;
                    }
                    case NIBBLE: {   // 轻轻啄两下再咬住
                        f.nibT += dt;
                        float tx = hookX - f.dir * LEN[f.sp] * 0.5f;
                        f.x = tx - f.dir * (float) Math.abs(Math.sin(f.nibT * 9)) * 14;
                        f.y += ((f.sp == CRAB ? f.baseY : hookY) - f.y) * Math.min(1, dt * 6);
                        if (f.nibT > (baby ? 0.5f : 0.9f) && line == WAIT) {
                            line = BITE; biteT = 0;
                            kid.poke();
                            sound(Sfx.BITE);
                            f.puff = f.sp == PUFFER ? 1.5f : 0;
                        }
                        break;
                    }
                    case HOOKED: {
                        f.x = hookX - f.face * LEN[f.sp] * 0.5f;
                        f.y = hookY;
                        break;
                    }
                    case FLEE: {
                        f.t += dt;
                        f.x += f.dir * (120 + 700 * easeInCubic(Math.min(1, f.t / 1.2f))) * dt;
                        if (f.x < -200 || f.x > W + 200) { fish.remove(i); continue; }
                        break;
                    }
                }
            }
            int want = baby ? 8 : 7;
            if (fish.size() < want && random.nextFloat() < dt * 0.8f) spawn(false);

            // 船：按住加速，松开慢慢滑停
            boolean canRow = state != PLAY || line == READY || line == WAIT || line == DROP || line == BACKUP;
            float acc = 0;
            if (state == PLAY && canRow) { if (holdL) acc -= 1; if (holdR) acc += 1; }
            float maxV = line == WAIT ? 240 : 420;
            if (acc != 0) boatV += acc * 1300 * dt;
            else boatV *= (float) Math.exp(-dt * 4);
            boatV = Math.max(-maxV, Math.min(maxV, boatV));
            boatX += boatV * dt;
            if (boatX < 160) { boatX = 160; boatV = 0; }
            if (boatX > W - 330) { boatX = W - 330; boatV = 0; }

            bob += ((line == BITE ? 1 : 0) - bob) * Math.min(1, dt * 10);
            updateLine(dt);
        }

        private void updateLine(float dt) {
            float tx = tipX(), ty = tipY();
            switch (line) {
                case READY:
                    hookX += (tx - hookX) * Math.min(1, dt * 8);
                    hookY += (ty + 40 - hookY) * Math.min(1, dt * 8);
                    break;
                case DROP: {
                    lineT += dt / 0.8f;
                    float e = easeOutCubic(Math.min(1, lineT));
                    float wasY = hookY;
                    hookX = fromX + (tx - fromX) * e;
                    hookY = fromY + (depth - fromY) * e;
                    if (wasY < WATER && hookY >= WATER) { sound(Sfx.PLOP); splash(hookX); }
                    if (lineT >= 1) { line = WAIT; interestT = baby ? 0.5f : 1.2f; }
                    break;
                }
                case WAIT: {
                    float dir = (holdD ? 1 : 0) - (holdU ? 1 : 0);
                    if (dir != 0) depthV += dir * 900 * dt; else depthV *= (float) Math.exp(-dt * 6);
                    depthV = Math.max(-300, Math.min(300, depthV));
                    depth += depthV * dt;
                    if (depth < WATER + 50) { depth = WATER + 50; depthV = 0; }
                    if (depth > BOTTOM - 20) { depth = BOTTOM - 20; depthV = 0; }
                    hookX += (tx - hookX) * Math.min(1, dt * 2.2f);   // 鱼钩慢慢跟上船
                    hookY += (depth - hookY) * Math.min(1, dt * 6);
                    lookForFish(dt);
                    break;
                }
                case BITE: {
                    biteT += dt;
                    hookY = depth + (float) Math.sin(time * 30) * 4;
                    if (baby && biteT > 0.45f) { startReel(); break; }
                    if (!baby && biteT > 1.6f) {   // 没按，鱼溜了
                        if (target != null) flee(target);
                        target = null; line = WAIT; interestT = 1.5f;
                        sadT = 0;
                        pop(hookX, hookY - 70, "鱼溜走啦，再等等～", Color.WHITE, 40);
                        sound(Sfx.AWAY);
                    }
                    break;
                }
                case REEL: updateReel(dt); break;
                case LIFT: {
                    liftT += dt / 0.75f;
                    if (liftT >= 1) {
                        liftT = 1; line = SHOW; showT = 0;
                        kid.land(1);
                        sound(showNew ? Sfx.NEWFISH : Sfx.CATCH);
                        sparkle(boatX + 40, boatY() - 120, 18);
                    }
                    break;
                }
                case SHOW:
                    showT += dt;
                    hookX = tx; hookY = ty + 40;
                    if (showT > 4.5f) line = READY;
                    break;
                case BACKUP: {
                    lineT += dt / 0.55f;
                    float e = easeInOutCubic(Math.min(1, lineT));
                    hookX = fromX + (tx - fromX) * e;
                    hookY = fromY + (ty + 40 - fromY) * e;
                    if (lineT >= 1) line = READY;
                    break;
                }
            }
        }

        private void lookForFish(float dt) {
            if (target != null) {
                if (target.mode != APPROACH && target.mode != NIBBLE) target = null;
                return;
            }
            interestT -= dt;
            if (interestT > 0) return;
            interestT = baby ? 0.3f : 0.5f;
            float band = baby ? 170 : 110, reach = baby ? 480 : 340;
            Fish best = null; float bestD = 1e9f;
            for (Fish f : fish) {
                if (f.mode != SWIM || f.x < 40 || f.x > W - 40) continue;
                float dy = Math.abs(f.baseY - hookY), dx = Math.abs(f.x - hookX);
                if (f.sp == CRAB) dy = Math.abs(BOTTOM - 20 - hookY) * 1.5f;
                if (dy > band || dx > reach) continue;
                float d = dx + dy * 2;
                if (d < bestD) { bestD = d; best = f; }
            }
            if (best == null) return;
            float chance = baby ? 0.85f : 0.55f - DIFF[best.sp] * 0.25f;
            if (random.nextFloat() > chance) return;
            target = best;
            best.mode = APPROACH;
            best.dir = hookX > best.x ? 1 : -1;
        }

        private void updateReel(float dt) {
            reelTime += dt;
            float d = target != null ? DIFF[target.sp] : 0.3f;
            // 绿色区域：缓入缓出地挪到新位置，停一停再挪
            if (zWait > 0) zWait -= dt;
            else {
                zT += dt / zDur;
                if (zT >= 1) {
                    zone = zTo;
                    zFrom = zone;
                    float range = baby ? 0.25f : 0.35f + 0.4f * d;
                    zTo = Math.max(zoneW / 2, Math.min(1 - zoneW / 2, zone + (random.nextFloat() * 2 - 1) * range));
                    zDur = baby ? 1.6f : 1.3f - 0.6f * d + random.nextFloat() * 0.4f;
                    zT = 0; zWait = baby ? 0.6f : random.nextFloat() * (0.5f - 0.35f * d);
                } else zone = zFrom + (zTo - zFrom) * easeInOutCubic(zT);
            }
            // 时间久了绿色慢慢变宽，保证一定能钓上来
            float zw = Math.min(0.8f, zoneW + Math.max(0, reelTime - 10) * 0.03f);
            // 浮标：按住往右加速，松开往左
            markerV += (holdOk ? 2.4f : -2.0f) * dt;
            markerV = Math.max(-1.2f, Math.min(1.2f, markerV));
            marker += markerV * dt;
            if (marker < 0) { marker = 0; markerV = Math.abs(markerV) * 0.25f; }
            if (marker > 1) { marker = 1; markerV = -Math.abs(markerV) * 0.25f; }
            boolean in = Math.abs(marker - zone) <= zw / 2;
            float fill = baby ? 0.42f : 0.3f - 0.08f * d;
            if (in) progress += fill * dt;
            else progress = baby ? progress + 0.2f * dt : Math.max(0.05f, progress - 0.1f * dt);
            reelK += ((in ? 1 : 0) - reelK) * Math.min(1, dt * 10);
            if (in && ((int) (reelTime * 6)) != ((int) ((reelTime - dt) * 6))) sound(Sfx.TICK);
            // 鱼钩跟着进度往上走
            float ty = biteDepth + (WATER + 40 - biteDepth) * easeOutCubic(Math.min(1, progress));
            hookY += (ty - hookY) * Math.min(1, dt * 4);
            hookX += (tipX() - hookX) * Math.min(1, dt * 1.5f);
            if (progress >= 1) caughtFish();
        }

        private void caughtFish() {
            Fish f = target;
            target = null;
            if (f == null) { line = READY; return; }
            fish.remove(f);
            liftSp = f.sp; liftX0 = f.x; liftY0 = f.y; liftT = 0;
            line = LIFT;
            kid.jump(1);
            showNew = caught[f.sp] == 0;
            caught[f.sp]++;
            showCount = caught[f.sp];
            session++; total++; sessionPulse = 1;
            prefs.edit().putInt("caught_" + f.sp, caught[f.sp]).putInt(totalKey, total).apply();
            splash(f.x);
            sound(Sfx.PLOP);
        }

        private void splash(float x) {
            for (int i = 0; i < 12 && bits.size() < 160; i++) {
                Bit b = new Bit();
                b.x = x + (random.nextFloat() - 0.5f) * 40; b.y = WATER;
                b.vx = (random.nextFloat() - 0.5f) * 320; b.vy = -200 - random.nextFloat() * 320;
                b.max = b.life = 0.5f + random.nextFloat() * 0.3f; b.color = Color.rgb(225, 245, 254);
                bits.add(b);
            }
        }

        private void sparkle(float x, float y, int n) { ui.fx.burst(x, y, Color.rgb(255, 241, 118), n); }

        private void pop(float x, float y, String str, int color, float size) {
            ui.fx.text(Math.max(260, Math.min(W - 260, x)), y, str, color, size);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, Y(WATER), Color.rgb(129, 212, 250), Color.rgb(232, 248, 255), Shader.TileMode.CLAMP);
                water = new LinearGradient(0, Y(WATER), 0, Y(BOTTOM), Color.rgb(79, 195, 247), Color.rgb(13, 71, 161), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(WATER), paint);
            paint.setShader(null);
            paint.setColor(Color.rgb(255, 241, 118));
            c.drawCircle(X(1360), Y(90), 50 * s, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 3; i++) {
                float cx = ((i * 600 + time * (10 + i * 5)) % 1900) - 200, cy = 70 + i % 2 * 50;
                c.drawCircle(X(cx), Y(cy), 26 * s, paint);
                c.drawCircle(X(cx + 32), Y(cy - 12), 34 * s, paint);
                c.drawCircle(X(cx + 66), Y(cy), 26 * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 66), Y(cy + 26));
                c.drawRect(rect, paint);
            }
            // 对岸的小山和树
            paint.setColor(Color.rgb(165, 214, 167));
            path.reset();
            path.moveTo(X(0), Y(WATER));
            for (float x = 0; x <= W; x += 25) path.lineTo(X(x), Y(WATER - 40 - 30 * (float) Math.abs(Math.sin(x / 300 + 1.2f))));
            path.lineTo(X(W), Y(WATER)); path.close();
            c.drawPath(path, paint);
            for (int i = 0; i < 7; i++) {
                float tx = 90 + i * 240 + (i % 2) * 40;
                paint.setColor(Color.rgb(121, 85, 72));
                c.drawRect(X(tx - 4), Y(WATER - 60), X(tx + 4), Y(WATER - 30), paint);
                paint.setColor(Color.rgb(102, 187, 106));
                c.drawCircle(X(tx), Y(WATER - 72), 22 * s, paint);
            }
            // 水
            paint.setColor(Color.WHITE);
            paint.setShader(water);
            c.drawRect(0, Y(WATER), w, h, paint);
            paint.setShader(null);
            // 水里的光束，轻轻晃
            for (int i = 0; i < 5; i++) {
                float bx = 150 + i * 330 + (float) Math.sin(time * 0.5f + i) * 40;
                paint.setColor(Color.argb(22, 255, 255, 255));
                path.reset();
                path.moveTo(X(bx - 30), Y(WATER)); path.lineTo(X(bx + 40), Y(WATER));
                path.lineTo(X(bx + 160), Y(BOTTOM)); path.lineTo(X(bx + 40), Y(BOTTOM)); path.close();
                c.drawPath(path, paint);
            }
            // 湖底：沙子、石头、水草
            paint.setColor(Color.rgb(255, 224, 130));
            path.reset();
            path.moveTo(X(0), Y(BOTTOM));
            for (float x = 0; x <= W; x += 40) path.lineTo(X(x), Y(BOTTOM - 10 * (float) Math.sin(x / 180)));
            path.lineTo(X(W), Y(H)); path.lineTo(X(0), Y(H)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(144, 164, 174));
            for (int i = 0; i < 6; i++) {
                float rx = 120 + i * 277;
                rect.set(X(rx - 30), Y(BOTTOM - 22), X(rx + 30), Y(BOTTOM + 14));
                c.drawOval(rect, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 10; i++) {
                float wx = 60 + i * 163, hh = 90 + (i * 37 % 80);
                paint.setStrokeWidth((10 + i % 3 * 3) * s);
                paint.setColor(i % 2 == 0 ? Color.rgb(67, 160, 71) : Color.rgb(46, 125, 50));
                path.reset();
                path.moveTo(X(wx), Y(BOTTOM));
                float sw = (float) Math.sin(time * 1.4f + i) * 18;
                path.quadTo(X(wx + sw), Y(BOTTOM - hh * 0.5f), X(wx + sw * 1.6f), Y(BOTTOM - hh));
                c.drawPath(path, paint);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            // 泡泡
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f * s);
            paint.setColor(Color.argb(140, 255, 255, 255));
            for (Bubble b : bubbles) c.drawCircle(X(b.x), Y(b.y), b.r * s, paint);
            paint.setStyle(Paint.Style.FILL);

            for (Fish f : fish) drawFishAt(c, f.sp, f.x, f.y, f.face, f.mode == HOOKED ? (float) Math.sin(time * 22) * 14 : 0, f.puff, 1, f.phase);
            // 水面的波纹
            paint.setColor(Color.argb(90, 255, 255, 255));
            path.reset();
            path.moveTo(X(0), Y(WATER + 6));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(WATER + 2 + 4 * (float) Math.sin(x / 60 + time * 2)));
            path.lineTo(X(W), Y(WATER + 12)); path.lineTo(X(0), Y(WATER + 12)); path.close();
            c.drawPath(path, paint);

            drawBoat(c);
            drawLine(c);
            if (line == LIFT) {   // 鱼被提出水面，弧线落进船里
                float t = liftT, e = easeOutCubic(t);
                float x = liftX0 + (boatX + 40 - liftX0) * e;
                float y = liftY0 + (boatY() - 70 - liftY0) * e - (float) Math.sin(t * Math.PI) * 160;
                float k = 1 + 0.3f * (float) Math.sin(t * Math.PI);
                drawFishAt(c, liftSp, x, y, 1, (float) Math.sin(time * 25) * 20, 0, k, 0);
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
            }
            ui.fx.draw(c);
            if (state == PLAY || state == PAUSE) {
                if (line == REEL) drawReel(c);
                drawHud(c);
                if (line == SHOW) drawShow(c);
            }
            if (state == BOOK) drawBook(c);
            else if (state != PLAY && cardT > 0) drawCard(c);
        }

        private void drawBoat(Canvas c) {
            float bx = boatX, by = boatY();
            float tilt = boatV / 420 * 3 + (float) Math.sin(time * 1.5f) * 1.5f;
            c.save();
            c.rotate(tilt, X(bx), Y(by));
            // 小朋友（Toon，腿被船身挡住）+ 钓竿
            float fx = bx + 30;
            final float ks = 0.9f;   // 小人 180 高：1 个本地单位 = 0.9 虚拟像素
            kid.draw(c, X(fx), Y(by + 10), 200 * ks * s);
            float bend = line == REEL ? 18 + (float) Math.sin(time * 18) * 6 : line == BITE ? 10 : 0;
            double ar = Math.toRadians(AIM);   // 手的位置：肩膀 (24,-100) 沿手臂伸出 43
            float hx = fx + (24 + 43 * (float) Math.cos(ar)) * ks, hy = by + 10 - (100 + 43 * (float) Math.sin(ar)) * ks;
            path.reset();
            path.moveTo(X(hx), Y(hy));
            path.quadTo(X((hx + tipX()) / 2 + 6), Y((hy + tipY()) / 2 - 8 + bend * 0.6f), X(tipX()), Y(tipY() + bend));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Toon.OUTLINE);
            paint.setStrokeWidth(10 * s);
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(141, 98, 80));
            paint.setStrokeWidth(5 * s);
            c.drawPath(path, paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            // 船身
            paint.setColor(Color.rgb(141, 110, 99));
            path.reset();
            path.moveTo(X(bx - 120), Y(by - 34));
            path.lineTo(X(bx + 140), Y(by - 34));
            path.quadTo(X(bx + 120), Y(by + 26), X(bx + 70), Y(by + 30));
            path.lineTo(X(bx - 70), Y(by + 30));
            path.quadTo(X(bx - 110), Y(by + 26), X(bx - 120), Y(by - 34));
            path.close();
            ol.setStrokeWidth(8 * s);
            c.drawPath(path, ol);
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(121, 92, 82));   // 下半暗一点
            c.save();
            c.clipPath(path);
            c.drawRect(X(bx - 130), Y(by + 4), X(bx + 150), Y(by + 40), paint);
            c.restore();
            rect.set(X(bx - 124), Y(by - 42), X(bx + 144), Y(by - 28));
            c.drawRoundRect(rect, 7 * s, 7 * s, ol);
            paint.setColor(Color.rgb(188, 143, 98));
            c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));   // 小高光
            rect.set(X(bx - 110), Y(by - 40), X(bx - 40), Y(by - 36));
            c.drawRoundRect(rect, 2 * s, 2 * s, paint);
            ol.setStrokeWidth(7);
            paint.setColor(Color.argb(60, 0, 0, 0));
            c.drawRect(X(bx - 100), Y(by - 6), X(bx + 110), Y(by), paint);
            c.restore();
        }

        private void drawLine(Canvas c) {
            float tx = tipX(), ty = tipY() + (line == REEL ? 18 : line == BITE ? 10 : 0);
            paint.setColor(Color.argb(220, 255, 255, 255));
            paint.setStrokeWidth(2.5f * s);
            c.drawLine(X(tx), Y(ty), X(hookX), Y(hookY), paint);
            // 浮标：在鱼线和水面交叉的地方，咬钩时往下沉
            if (hookY > WATER + 10 && line != READY && line != SHOW) {
                float k = (WATER - ty) / (hookY - ty);
                float fx = tx + (hookX - tx) * k;
                float fy = WATER - 4 + bob * 16 + (float) Math.sin(time * 3) * 3 + (line == BITE ? (float) Math.sin(time * 20) * 5 : 0);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(fx), Y(fy), 14 * s, paint);
                paint.setColor(Color.rgb(244, 67, 54));
                c.drawCircle(X(fx), Y(fy), 11 * s, paint);
                paint.setColor(Color.WHITE);
                rect.set(X(fx - 11), Y(fy), X(fx + 11), Y(fy + 11));
                c.drawArc(rect, 0, 180, true, paint);
                if (line == BITE) {   // 咬钩了：大大的感叹号
                    float k2 = easeOutBack(Math.min(1, biteT / 0.25f));
                    text.setTextSize(90 * s * k2);
                    text.setColor(Color.rgb(255, 235, 59));
                    c.drawText("！", X(fx), Y(fy - 50), text);
                }
            }
            // 鱼钩
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4 * s);
            paint.setColor(Color.rgb(207, 216, 220));
            rect.set(X(hookX - 10), Y(hookY - 4), X(hookX + 10), Y(hookY + 16));
            c.drawArc(rect, 0, 200, false, paint);
            paint.setStyle(Paint.Style.FILL);
            if (line == WAIT || line == DROP || line == BITE) {   // 鱼饵：小虫子
                paint.setColor(Color.rgb(240, 98, 146));
                c.drawCircle(X(hookX + 10), Y(hookY + 6), 6 * s, paint);
                c.drawCircle(X(hookX + 14), Y(hookY - 2), 5 * s, paint);
            }
        }

        /** 画一条鱼：原点在身体中间，face = 1 朝右、-1 朝左（中间值是正在翻身）。 */
        private void drawFishAt(Canvas c, int sp, float x, float y, float face, float wiggle, float puff, float scale, float phase) {
            float L = LEN[sp];
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(wiggle);
            float fsx = Math.abs(face) < 0.15f ? (face < 0 ? -0.15f : 0.15f) : face;
            c.scale(s * scale * fsx, s * scale);
            int a1 = C1[sp], a2 = C2[sp];
            float tailW = (float) Math.sin(time * 8 + phase) * 6;
            switch (sp) {
                case TURTLE: drawTurtle(c, L, a1, a2); break;
                case OCTO: drawOcto(c, L, a1, a2, phase); break;
                case CRAB: drawCrab(c, L, a1, a2, phase); break;
                case PUFFER: {
                    float r = L * 0.4f * (1 + 0.35f * Math.min(1, puff));
                    paint.setColor(a2);
                    path.reset();
                    path.moveTo(-r * 0.9f, 0); path.lineTo(-r * 1.5f, -r * 0.5f + tailW); path.lineTo(-r * 1.5f, r * 0.5f + tailW); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(230, 170, 60));
                    for (int i = 0; i < 12; i++) {   // 小刺（圆圆的，不扎手）
                        double ang = i * Math.PI * 2 / 12;
                        c.drawCircle((float) Math.cos(ang) * r * 1.05f, (float) Math.sin(ang) * r * 1.05f, r * 0.12f, paint);
                    }
                    c.drawCircle(0, 0, r, ol);
                    paint.setColor(a1);
                    c.drawCircle(0, 0, r, paint);
                    paint.setColor(Color.rgb(255, 248, 225));
                    rect.set(-r * 0.7f, 0, r * 0.7f, r * 0.9f);
                    c.drawOval(rect, paint);
                    paint.setColor(Color.argb(170, 255, 255, 255));
                    c.drawCircle(-r * 0.35f, -r * 0.5f, r * 0.14f, paint);
                    eye(c, r * 0.4f, -r * 0.25f, r * 0.24f);
                    paint.setColor(Color.rgb(240, 98, 146));
                    c.drawCircle(r * 0.88f, r * 0.15f, r * 0.12f, paint);
                    break;
                }
                default: {
                    float bh = sp == ROUND ? L * 0.72f : sp == CAT ? L * 0.42f : sp == KOI ? L * 0.48f : L * 0.56f;
                    // 尾巴
                    paint.setColor(sp == FIN ? a2 : a1);
                    path.reset();
                    path.moveTo(-L * 0.36f, 0);
                    float tl = sp == FIN ? L * 0.34f : L * 0.24f, th = sp == FIN ? bh * 0.75f : bh * 0.5f;
                    path.quadTo(-L * 0.5f - tl * 0.6f, -th * 0.3f + tailW, -L * 0.5f - tl, -th + tailW);
                    path.quadTo(-L * 0.5f - tl * 0.6f, tailW, -L * 0.5f - tl, th + tailW);
                    path.quadTo(-L * 0.5f - tl * 0.6f, th * 0.3f + tailW, -L * 0.36f, 0);
                    c.drawPath(path, ol);
                    c.drawPath(path, paint);
                    // 背鳍
                    paint.setColor(sp == LANTERN ? Color.rgb(57, 73, 171) : a2 == Color.WHITE ? a1 : a2);
                    path.reset();
                    path.moveTo(-L * 0.15f, -bh * 0.42f);
                    path.quadTo(L * 0.02f, -bh * (sp == FIN ? 1.0f : 0.8f), L * 0.15f, -bh * 0.4f);
                    path.close();
                    c.drawPath(path, ol);
                    c.drawPath(path, paint);
                    // 身体
                    paint.setColor(a1);
                    rect.set(-L / 2, -bh / 2, L / 2, bh / 2);
                    c.drawOval(rect, ol);
                    c.drawOval(rect, paint);
                    // 花纹
                    c.save();
                    path.reset();
                    path.addOval(rect, Path.Direction.CW);
                    c.clipPath(path);
                    if (sp == STRIPE) {
                        paint.setColor(a2);
                        for (int i = -1; i <= 1; i++) c.drawRect(i * L * 0.22f - L * 0.05f, -bh, i * L * 0.22f + L * 0.05f, bh, paint);
                    } else if (sp == SPOT) {
                        paint.setColor(a2);
                        for (int i = 0; i < 6; i++) c.drawCircle(-L * 0.3f + i * L * 0.11f, (i % 2 == 0 ? -1 : 1) * bh * 0.18f, L * 0.05f, paint);
                    } else if (sp == RAINBOW) {
                        int[] rb = {Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 238, 88), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
                        for (int i = 0; i < 6; i++) { paint.setColor(rb[i]); c.drawRect(-L / 2 + i * L / 6f, -bh, -L / 2 + (i + 1) * L / 6f, bh, paint); }
                    } else if (sp == KOI) {
                        paint.setColor(Color.rgb(255, 255, 255));
                        c.drawCircle(-L * 0.15f, -bh * 0.1f, bh * 0.28f, paint);
                        paint.setColor(Color.rgb(255, 112, 67));
                        c.drawCircle(L * 0.1f, bh * 0.05f, bh * 0.22f, paint);
                    } else if (sp == CAT) {
                        paint.setColor(a2);
                        rect.set(-L / 2, 0, L / 2, bh);
                        c.drawRect(rect, paint);
                    }
                    paint.setColor(Color.argb(45, 40, 20, 40));       // 下半暗
                    c.drawRect(-L, bh * 0.12f, L, bh, paint);
                    paint.setColor(Color.argb(90, 255, 255, 255));   // 上亮 + 小高光
                    rect.set(-L * 0.3f, -bh * 0.4f, L * 0.25f, -bh * 0.15f);
                    c.drawOval(rect, paint);
                    paint.setColor(Color.argb(170, 255, 255, 255));
                    c.drawCircle(-L * 0.2f, -bh * 0.28f, bh * 0.07f, paint);
                    c.restore();
                    if (sp == KOI || sp == RAINBOW) {   // 稀有：闪闪发光
                        float tw = (float) Math.sin(time * 4 + phase);
                        if (tw > 0.3f) {
                            text.setTextSize(L * 0.3f);
                            text.setColor(Color.argb((int) (255 * (tw - 0.3f) / 0.7f), 255, 255, 255));
                            c.drawText("★", -L * 0.1f, -bh * 0.55f, text);
                        }
                    }
                    eye(c, L * 0.27f, -bh * 0.1f, Math.max(7, L * 0.075f));
                    if (sp == CAT) {   // 长胡子
                        paint.setColor(Color.rgb(78, 52, 46));
                        paint.setStrokeWidth(3);
                        c.drawLine(L * 0.45f, bh * 0.1f, L * 0.7f, bh * 0.45f + tailW, paint);
                        c.drawLine(L * 0.42f, bh * 0.15f, L * 0.58f, bh * 0.6f - tailW, paint);
                    }
                    if (sp == LANTERN) {   // 头上的小灯
                        paint.setColor(Color.rgb(57, 73, 171));
                        paint.setStrokeWidth(3);
                        c.drawLine(L * 0.2f, -bh * 0.45f, L * 0.5f, -bh * 0.95f, paint);
                        float gl = 0.6f + 0.4f * (float) Math.sin(time * 3 + phase);
                        paint.setColor(Color.argb((int) (90 * gl), 255, 241, 118));
                        c.drawCircle(L * 0.5f, -bh * 0.95f, 20 * gl, paint);
                        paint.setColor(Color.rgb(255, 241, 118));
                        c.drawCircle(L * 0.5f, -bh * 0.95f, 7, paint);
                    }
                    paint.setColor(Color.argb(150, 0, 0, 0));   // 嘴
                    c.drawCircle(L * 0.47f, bh * 0.08f, 2.5f, paint);
                }
            }
            c.restore();
        }

        private void eye(Canvas c, float x, float y, float r) {
            paint.setColor(Color.WHITE);
            c.drawCircle(x, y, r, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(x + r * 0.2f, y, r * 0.6f, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(x + r * 0.4f, y - r * 0.25f, r * 0.22f, paint);
        }

        private void drawTurtle(Canvas c, float L, int a1, int a2) {
            float pad = (float) Math.sin(time * 4) * 8;
            paint.setColor(Color.rgb(165, 214, 167));
            c.drawCircle(L * 0.48f, -2, L * 0.15f, paint);   // 头
            rect.set(-L * 0.3f + pad, L * 0.1f, -L * 0.05f + pad, L * 0.3f); c.drawOval(rect, paint);
            rect.set(L * 0.1f - pad, L * 0.1f, L * 0.35f - pad, L * 0.3f); c.drawOval(rect, paint);
            paint.setColor(a2);
            rect.set(-L * 0.42f, -L * 0.3f, L * 0.36f, L * 0.22f);
            c.drawArc(rect, 180, 180, true, ol);
            c.drawArc(rect, 180, 180, true, paint);
            rect.set(-L * 0.42f, -L * 0.04f, L * 0.36f, L * 0.16f);
            c.drawOval(rect, paint);
            paint.setColor(a1);
            c.drawCircle(-L * 0.18f, -L * 0.12f, L * 0.08f, paint);
            c.drawCircle(L * 0.08f, -L * 0.13f, L * 0.08f, paint);
            eye(c, L * 0.52f, -L * 0.04f, 6);
        }

        private void drawOcto(Canvas c, float L, int a1, int a2, float phase) {
            paint.setColor(a1);
            paint.setStrokeWidth(L * 0.09f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 6; i++) {
                float bx = -L * 0.32f + i * L * 0.13f, sw = (float) Math.sin(time * 5 + i + phase) * L * 0.1f;
                c.drawLine(bx, L * 0.05f, bx + sw, L * 0.42f, paint);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            rect.set(-L * 0.42f, -L * 0.5f, L * 0.42f, L * 0.2f);
            c.drawOval(rect, ol);
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(-L * 0.22f, -L * 0.38f, L * 0.05f, paint);
            paint.setColor(a1);
            paint.setColor(a2);
            c.drawCircle(-L * 0.2f, -L * 0.3f, L * 0.06f, paint);
            c.drawCircle(L * 0.05f, -L * 0.36f, L * 0.05f, paint);
            eye(c, L * 0.16f, -L * 0.12f, L * 0.09f);
            eye(c, -L * 0.1f, -L * 0.12f, L * 0.09f);
        }

        private void drawCrab(Canvas c, float L, int a1, int a2, float phase) {
            paint.setColor(a1);
            paint.setStrokeWidth(5);
            float lg = (float) Math.sin(time * 12 + phase) * 6;
            for (int i = 0; i < 3; i++) {
                c.drawLine(-L * 0.2f, L * 0.05f, -L * 0.48f, L * 0.3f + (i % 2 == 0 ? lg : -lg) + i * 4, paint);
                c.drawLine(L * 0.2f, L * 0.05f, L * 0.48f, L * 0.3f + (i % 2 == 0 ? -lg : lg) + i * 4, paint);
            }
            for (int sd = -1; sd <= 1; sd += 2) {   // 两只大钳子
                c.drawLine(sd * L * 0.3f, -L * 0.05f, sd * L * 0.5f, -L * 0.3f, paint);
                c.drawCircle(sd * L * 0.52f, -L * 0.36f, L * 0.12f, paint);
                paint.setColor(a2);
                c.drawCircle(sd * L * 0.58f, -L * 0.42f, L * 0.05f, paint);
                paint.setColor(a1);
            }
            rect.set(-L * 0.36f, -L * 0.22f, L * 0.36f, L * 0.2f);
            c.drawOval(rect, ol);
            c.drawOval(rect, paint);
            paint.setStrokeWidth(3);
            c.drawLine(-L * 0.1f, -L * 0.18f, -L * 0.12f, -L * 0.34f, paint);
            c.drawLine(L * 0.1f, -L * 0.18f, L * 0.12f, -L * 0.34f, paint);
            eye(c, -L * 0.12f, -L * 0.36f, 6);
            eye(c, L * 0.12f, -L * 0.36f, 6);
            paint.setColor(a2);
            c.drawCircle(-L * 0.22f, 0, 5, paint);
            c.drawCircle(L * 0.22f, 0, 5, paint);
        }

        /** 胶囊宽度按最长的样子算（固定宽度，数字变化时不晃）。 */
        private float pillW(String longest, boolean icon) {
            ui.text.setTextSize(36 * s);
            return ui.text.measureText(longest) / s + (icon ? 68 : 22) + 30;
        }

        private void drawHud(Canvas c) {
            float wa = pillW("钓到 888", true), wb = pillW("图鉴 88/88", true);
            ui.pill(c, 40, 24, wa, "🐟", "钓到 " + session, 0xFF29B6F6, sessionPulse);
            ui.pill(c, 40 + wa + 18, 24, wb, "📖", "图鉴 " + found() + "/" + NAME.length, 0xFFFFA726, 0);
            if (baby) {
                float wbb = pillW("宝宝模式", true);
                ui.pill(c, W - 40 - wbb, 24, wbb, "👶", "宝宝模式", 0xFFEC407A, 0);
            }
            // 底部的操作提示（跟着状态换）
            String hint = null;
            switch (line) {
                case READY: hint = "◀ ▶ 划船　　OK 放鱼线"; break;
                case DROP: case WAIT: hint = "▲ ▼ 调深浅　　OK 收线"; break;
                case BITE: hint = baby ? "咬钩啦！" : "咬钩啦！快按 OK"; break;
            }
            if (hint != null && state == PLAY) {
                float hw = pillW(hint, false);
                float k = line == BITE ? 1 + 0.06f * (float) Math.sin(time * 12) : 1;
                c.save();
                c.scale(k, k, X(W / 2), Y(818));
                ui.pill(c, W / 2 - hw / 2, 786, hw, null, hint, line == BITE ? 0xFFFF7043 : 0xFF0277BD, 0);
                c.restore();
            }
        }

        private void drawReel(Canvas c) {
            float bw = W * 0.5f, bx = (W - bw) / 2, by = 740, bh = 46;
            // 底板
            paint.setColor(Color.argb(150, 0, 30, 60));
            rect.set(X(bx - 30), Y(by - 60), X(bx + bw + 30), Y(by + bh + 50));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            float o = 3.5f * s;
            paint.setColor(Toon.OUTLINE);
            rect.set(X(bx) - o, Y(by) - o, X(bx + bw) + o, Y(by + bh) + o);
            c.drawRoundRect(rect, bh / 2 * s + o, bh / 2 * s + o, paint);
            paint.setColor(Color.argb(235, 255, 255, 255));
            rect.set(X(bx), Y(by), X(bx + bw), Y(by + bh));
            c.drawRoundRect(rect, bh / 2 * s, bh / 2 * s, paint);
            float zw = Math.min(0.8f, zoneW + Math.max(0, reelTime - 10) * 0.03f);
            paint.setColor(reelK > 0.5f ? Color.rgb(102, 187, 106) : Color.rgb(129, 199, 132));
            float zl = Math.max(0, zone - zw / 2), zr = Math.min(1, zone + zw / 2);
            rect.set(X(bx + bw * zl), Y(by + 4), X(bx + bw * zr), Y(by + bh - 4));
            c.drawRoundRect(rect, (bh / 2 - 4) * s, (bh / 2 - 4) * s, paint);
            // 浮标标记
            float mx = bx + bw * marker;
            float k = 1 + 0.15f * reelK;
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(mx), Y(by + bh / 2), 24 * s * k, paint);
            paint.setColor(Color.rgb(244, 67, 54));
            c.drawCircle(X(mx), Y(by + bh / 2), 20 * s * k, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(mx - 20 * k), Y(by + bh / 2), X(mx + 20 * k), Y(by + bh / 2 + 20 * k));
            c.drawArc(rect, 0, 180, true, paint);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(X(mx - 7 * k), Y(by + bh / 2 - 9 * k), 4 * s * k, paint);
            // 进度条
            paint.setColor(Color.argb(120, 255, 255, 255));
            rect.set(X(bx), Y(by + bh + 18), X(bx + bw), Y(by + bh + 32));
            c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            rect.set(X(bx), Y(by + bh + 18), X(bx + bw * Math.min(1, progress)), Y(by + bh + 32));
            c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            ui.label(c, "按住 OK 往右，松开往左，待在绿色里", W / 2, by - 18, 30, Color.WHITE, Color.argb(160, 0, 40, 80), Paint.Align.CENTER);
        }

        private void drawShow(Canvas c) {
            float cx = W / 2, cy = H / 2, ch = 470, top = cy - ch / 2;
            ui.beginCard(c, showT, 680, ch, showNew ? 0xFF66BB6A : 0xFF29B6F6);
            // 转圈的光芒
            float ry = cy - 40;
            paint.setColor(Color.argb(90, 255, 213, 79));
            c.save();
            c.rotate(showT * 30, X(cx), Y(ry));
            for (int i = 0; i < 8; i++) {
                c.rotate(45, X(cx), Y(ry));
                path.reset();
                path.moveTo(X(cx), Y(ry));
                path.lineTo(X(cx - 30), Y(ry - 190));
                path.lineTo(X(cx + 30), Y(ry - 190));
                path.close();
                c.drawPath(path, paint);
            }
            c.restore();
            ui.title(c, "钓到啦！", cx, top + 90, 54, 0xFF0277BD);
            float bounce = 1 + 0.05f * (float) Math.sin(showT * 5);
            drawFishAt(c, liftSp, cx, ry, 1, (float) Math.sin(showT * 3) * 5, 0, 2.2f * bounce, 0);
            ui.title(c, NAME[liftSp], cx, top + 360, 56, 0xFFFFA000);
            ui.center(c, showNew ? "✨ 新发现！记进图鉴啦" : "第 " + showCount + " 次钓到", cx, top + 420, 30,
                    showNew ? 0xFF43A047 : 0xFF6D5A63);
            ui.endCard(c);
        }

        private void drawCard(Canvas c) {
            float cx = W / 2, ch = 520, top = H / 2 - ch / 2, bottom = top + ch;
            ui.beginCard(c, cardT, 960, ch, state == TITLE ? 0xFF29B6F6 : 0xFF7E8CE0);
            cat.draw(c, X(cx + 400), Y(bottom - 28), 130 * s);
            if (state == TITLE) {
                ui.title(c, "快乐钓鱼", cx, top + 115, 84, 0xFF0277BD);
                ui.center(c, "一共钓到 " + total + " 条 · 图鉴 " + found() + "/" + NAME.length, cx, top + 180, 30, 0xFF6D5A63);
                // 两个按钮：开始钓鱼 / 看图鉴（聚焦缓动跟着 menuK 走）
                float f1 = Math.max(0, Math.min(1, menuK));
                ui.button(c, cx - 160, top + 280, 280, 92, "🎣 去钓鱼", 0xFF4CAF50, 1 - f1);
                ui.button(c, cx + 160, top + 280, 280, 92, "📖 看图鉴", 0xFFFFA726, f1);
                ui.hints(c, top + 395, "◀ ▶ 选择", "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
                float pulse = 1 + 0.04f * (float) Math.sin(time * 4);
                c.save();
                c.scale(pulse, pulse, X(cx), Y(top + 462));
                ui.label(c, "按 OK 键确定", cx, top + 475, 38, 0xFF43A047, Color.WHITE, Paint.Align.CENTER);
                c.restore();
            } else {
                ui.title(c, "休息一下", cx, top + 115, 80, 0xFF7E8CE0);
                ui.center(c, "今天钓到 " + session + " 条", cx, top + 190, 40, 0xFFFFA000);
                ui.center(c, "再按 返回 退出", cx, top + 240, 30, 0xFF6D5A63);
                ui.button(c, cx, top + 330, 320, 84, "按 OK 键继续", 0xFF4CAF50, 1);
                ui.hints(c, top + 445, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            }
            ui.endCard(c);
        }

        private void drawBook(Canvas c) {
            float cw = 1380, ch = 780, cx = W / 2, cy = H / 2, top = cy - ch / 2;
            ui.beginCard(c, cardT, cw, ch, 0xFFFFA726);
            ui.title(c, "📖 鱼儿图鉴 " + found() + "/" + NAME.length, cx, top + 82, 46, 0xFF0277BD);
            float gw = cw * 0.92f, gh = ch * 0.74f, cellW = gw / 4, cellH = gh / 3;
            float gx = cx - gw / 2, gy = top + ch * 0.14f;
            for (int i = 0; i < NAME.length; i++) {
                int r = i / 4, col = i % 4;
                float x0 = gx + col * cellW, y0 = gy + r * cellH;
                float mx = x0 + cellW / 2, my = y0 + cellH / 2;
                boolean sel = i == bookSel;
                float k = sel ? 1.06f + 0.04f * (float) Math.sin(bookPulse * Math.PI) : 1;
                c.save();
                c.scale(k, k, X(mx), Y(my));
                if (sel) ui.panel(c, x0 + 8, y0 + 8, x0 + cellW - 8, y0 + cellH - 8, 20, Color.rgb(179, 229, 252));
                else {
                    paint.setColor(Color.rgb(225, 245, 254));
                    rect.set(X(x0 + 8), Y(y0 + 8), X(x0 + cellW - 8), Y(y0 + cellH - 8));
                    c.drawRoundRect(rect, 20 * s, 20 * s, paint);
                }
                if (caught[i] > 0) {
                    drawFishAt(c, i, mx, my - cellH * 0.1f, 1, sel ? (float) Math.sin(time * 4) * 6 : 0, 0, 1.15f, i);
                    ui.center(c, NAME[i], mx, y0 + cellH * 0.78f, 27, Color.rgb(1, 87, 155));
                    ui.center(c, sel ? NOTE[i] : "× " + caught[i], mx, y0 + cellH * 0.9f, 20, Color.rgb(84, 110, 122));
                } else {
                    ui.center(c, "？", mx, my + 9, 72, Color.rgb(144, 164, 174));
                    ui.center(c, sel ? NOTE[i] : "还没钓到", mx, y0 + cellH * 0.86f, 20, Color.rgb(144, 164, 174));
                }
                c.restore();
            }
            ui.center(c, "方向键看看　　按 OK 或 返回 回去", cx, top + ch * 0.955f, 27, Color.rgb(84, 110, 122));
            ui.endCard(c);
        }
    }
}
