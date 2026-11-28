package com.jack.tvludo;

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

/**
 * 飞行棋：红黄蓝绿四个座位，每个座位可以选“你 / 电脑 / 不玩”，几个人轮流用同一个遥控器（手柄也行）。
 * 开始卡片上 ◀ ▶ 选座位，OK 换成 你 / 电脑 / 不玩，选到“开始”按 OK 开局。
 * 轮到自己：按 OK 掷骰子；有几架飞机能走时，方向键挑一架，OK 出发（只有一架能走就自动走）。
 * 掷到 6 才能起飞，掷到 6 再掷一次；停在自己颜色的格子往前跳一下，停在飞行格沿虚线飞过去；
 * 停的格子上有别人的飞机，就把它送回机库。返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：掷几都能起飞，不会被送回机库，到家不用正好，会提示走哪架，胜场单独记。
 */
public class LudoActivity extends Activity {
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
        private static final int WAIT = 0, ROLLING = 1, CHOOSE = 2, MOVING = 3, NOMOVE = 4;
        private static final int OFF = 0, HUMAN = 1, CPU = 2;
        // 棋盘：15 × 15 格，每格 54，左上角 (395, 45)
        private static final float CELL = 54, BX = 800 - CELL * 7.5f, BY = 45;
        private static final float ROLL_T = 0.9f;
        private static final int[] COLORS = {Color.rgb(239, 83, 80), Color.rgb(255, 193, 7), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106)};
        private static final int[] PASTEL = {Color.rgb(255, 205, 210), Color.rgb(255, 236, 179), Color.rgb(187, 222, 251), Color.rgb(200, 230, 201)};
        private static final int[] DARK = {Color.rgb(183, 28, 28), Color.rgb(230, 140, 0), Color.rgb(21, 101, 192), Color.rgb(46, 125, 50)};
        private static final String[] CNAME = {"红", "黄", "蓝", "绿"};
        // 红方那四分之一的外圈（从红色起点开始的 13 格），其它三方旋转 90° 得到
        private static final int[][] BASE = {{1, 6}, {2, 6}, {3, 6}, {4, 6}, {5, 6}, {6, 5}, {6, 4}, {6, 3}, {6, 2}, {6, 1}, {6, 0}, {7, 0}, {8, 0}};

        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }
        static final class Fly { int p, k; float fx, fy, tx, ty, t; }

        private Ludo g;
        private final int[] seats = new int[4];
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Fly> flies = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final float[] pt = new float[2];
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String key = baby ? "_baby" : "";
        private int menuSel, menuCount, wins;
        private int state = TITLE, phase = WAIT, roll = 1, winner = -1, round = 1;
        private final int[] faces = new int[6];
        private final int[] movable = new int[4];
        private int movableCount, choice;
        // 正在飞的那架
        private int mvP = -1, mvK = -1, seg;
        private Ludo.Plan plan;
        private float segT, segFromX, segFromY;
        private float time, cardT, menuT = 1, overDelay, turnT, rollT = 1, landT = 9, phaseT, hudPulse, badT = 9;
        private final float[][] landSquash = new float[4][4];
        private Shader bg;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("ludo", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            int[] def = {HUMAN, CPU, OFF, CPU};
            for (int p = 0; p < 4; p++) seats[p] = prefs.getInt("seat" + p, def[p]);
            wins = prefs.getInt("wins" + key, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            g = new Ludo(new boolean[]{true, true, true, true}, baby);   // 开始画面：四色飞机都在机库里
            menuSel = 4;
            for (int i = 0; i < 6; i++) faces[i] = 1 + i;
            for (float[] a : landSquash) java.util.Arrays.fill(a, 9);
            setFocusable(true);
        }

        private boolean human(int p) { return seats[p] == HUMAN; }
        private int count(int type) { int n = 0; for (int sv : seats) if (sv == type) n++; return n; }
        private String name(int p) {
            if (human(p)) return count(HUMAN) == 1 ? "你" : CNAME[p] + "色";
            return count(CPU) == 1 ? "电脑" : CNAME[p] + "色电脑";
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            boolean[] act = new boolean[4];
            for (int p = 0; p < 4; p++) act[p] = seats[p] != OFF;
            g = new Ludo(act, baby);
            bits.clear(); pops.clear(); flies.clear();
            for (float[] a : landSquash) java.util.Arrays.fill(a, 9);
            winner = -1; round = 1; mvP = -1;
            state = PLAY;
            for (int p = 0; p < 4; p++) prefs.edit().putInt("seat" + p, seats[p]).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            startTurn();
        }

        private void startTurn() {
            phase = WAIT; phaseT = 0; turnT = 0;
        }

        private void rollDice() {
            roll = 1 + random.nextInt(6);
            for (int i = 0; i < 5; i++) faces[i] = 1 + random.nextInt(6);
            faces[4] = roll;
            if (faces[3] == roll) faces[3] = roll % 6 + 1;
            rollT = 0; landT = 9;
            phase = ROLLING; phaseT = 0;
            sound(Sfx.ROLL);
        }

        private void diceLanded() {
            landT = 0;
            sound(roll == 6 ? Sfx.SIX : Sfx.DICE);
            int p = g.turn;
            movableCount = 0;
            for (int k = 0; k < 4; k++) if (g.canMove(p, k, roll)) movable[movableCount++] = k;
            phaseT = 0;
            if (movableCount == 0) {
                phase = NOMOVE;
                pop(800, 110, roll == 6 ? "没有能走的飞机" : "掷到 6 才能起飞哦", Color.WHITE, 42);
                return;
            }
            phase = CHOOSE;
            choice = 0;
            if (!human(p) || baby) {   // 电脑直接想好；宝宝模式先把光标放到好的那架上
                int best = g.choose(p, roll, baby && !human(p), random);
                for (int i = 0; i < movableCount; i++) if (movable[i] == best) choice = i;
            }
        }

        private void startMove(int k) {
            int p = g.turn;
            plan = g.plan(p, k, roll);
            mvP = p; mvK = k; seg = 0; segT = 0;
            planeXY(p, k, g.pos[p][k], pt);
            segFromX = pt[0]; segFromY = pt[1];
            phase = MOVING;
            hudPulse = 1;
            segSound(0);
        }

        private void segSound(int i) {
            switch (plan.kind[i]) {
                case Ludo.LAUNCH: sound(Sfx.LAUNCH); break;
                case Ludo.HOPJUMP: sound(Sfx.JUMP); break;
                case Ludo.FLIGHT: sound(Sfx.FLY); break;
                default: sound(Sfx.HOP);
            }
        }

        private float segDur(int i) {
            switch (plan.kind[i]) {
                case Ludo.LAUNCH: return 0.5f;
                case Ludo.HOPJUMP: return 0.45f;
                case Ludo.FLIGHT: return 0.8f;
                default: return 0.2f;
            }
        }

        /** 一段走完：落地，看要不要把别人送回机库，接着下一段或者结束。 */
        private void segLanded() {
            int at = seg;
            planeXY(mvP, mvK, plan.rel[at], pt);
            segFromX = pt[0]; segFromY = pt[1];
            for (int c = 0; c < plan.caps; c++) {
                if (plan.capAt[c] != at) continue;
                Fly f = new Fly();
                f.p = plan.capP[c]; f.k = plan.capK[c];
                planeXY(f.p, f.k, g.pos[f.p][f.k], pt);
                f.fx = pt[0]; f.fy = pt[1];
                hangarXY(f.p, f.k, pt);
                f.tx = pt[0]; f.ty = pt[1];
                flies.add(f);
                g.pos[f.p][f.k] = Ludo.HANGAR;   // 马上算回机库（plan 已经算好，不影响后面）
                sparks(f.fx, f.fy, 12, COLORS[f.p]);
                pop(f.fx, f.fy - 40, "回机库啦！", Color.WHITE, 36);
                sound(Sfx.CAPTURE);
            }
            if (plan.kind[at] == Ludo.HOPJUMP) pop(segFromX, segFromY - 40, "跳一下！", PASTEL[mvP], 34);
            if (plan.kind[at] == Ludo.FLIGHT) pop(segFromX, segFromY - 40, "飞过去！", PASTEL[mvP], 38);
            seg++; segT = 0;
            if (seg < plan.n) { segSound(seg); return; }
            // 走完了
            int p = mvP;
            g.apply(p, mvK, plan);
            landSquash[p][mvK] = 0;
            mvP = -1;
            if (plan.end == Ludo.FINISH) {
                sound(Sfx.HOME);
                sparks(segFromX, segFromY, 16, COLORS[p]);
                pop(segFromX, segFromY - 50, "到家 " + g.finished(p) + "/4", PASTEL[p], 40);
            }
            if (g.won(p)) { finish(p); return; }
            afterTurn();
        }

        private void afterTurn() {
            int p = g.turn;
            if (roll == 6) {
                pop(800, 110, name(p) + " 掷到 6，再掷一次！", Color.rgb(255, 213, 79), 40);
            } else {
                int before = g.turn;
                g.nextTurn();
                if (g.turn <= before) round++;
            }
            startTurn();
        }

        private void finish(int who) {
            winner = who;
            state = OVER;
            overDelay = 1.4f;
            cardT = 0; menuSel = 0; menuT = 1;
            boolean happy = human(who);
            if (happy && count(CPU) > 0 && count(HUMAN) == 1) {
                wins++;
                prefs.edit().putInt("wins" + key, wins).apply();
            }
            if (music != null) music.pause();
            sound(happy || count(HUMAN) == 0 ? Sfx.WIN : Sfx.HOME);
            for (int k = 0; k < 4; k++) { planeXY(who, k, Ludo.FINISH, pt); sparks(pt[0], pt[1], 10, COLORS[who]); }
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; menuSel = 0; menuT = 1; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; menuSel = 0; menuT = 1;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; menuT = 1; menuSel = 4; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                boolean mine = human(g.turn);
                if (isOk(k)) {
                    if (repeat > 0 || !mine) return true;
                    if (phase == WAIT) rollDice();
                    else if (phase == CHOOSE) startMove(movable[choice]);
                    return true;
                }
                int d = 0;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_LEFT: d = -1; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_RIGHT: d = 1; break;
                    default: return false;
                }
                if (mine && phase == CHOOSE && movableCount > 1) {
                    choice = (choice + d + movableCount) % movableCount;
                    phaseT = 0;
                    sound(Sfx.MOVE);
                }
                return true;
            }
            if (repeat > 0) return true;
            if (state == OVER && cardT <= 0) return true;
            menuCount = state == TITLE ? 5 : 2;
            if (isOk(k)) {
                if (state == TITLE) {
                    if (menuSel < 4) {
                        seats[menuSel] = (seats[menuSel] + 1) % 3;
                        menuT = 0;
                        sound(Sfx.CLICK);
                    } else if (count(OFF) == 4) {
                        badT = 0; sound(Sfx.BAD);
                    } else { sound(Sfx.CLICK); newGame(); }
                } else if (state == PAUSE) {
                    sound(Sfx.CLICK);
                    if (menuSel == 0) { state = PLAY; lastFrame = 0; if (musicOn && music != null) music.resume(); }
                    else newGame();
                } else {
                    sound(Sfx.CLICK);
                    if (menuSel == 0) newGame(); else { state = TITLE; cardT = 0; menuT = 1; menuSel = 4; }
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (menuSel > 0) { menuSel--; menuT = 0; sound(Sfx.MOVE); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (menuSel < menuCount - 1) { menuSel++; menuT = 0; sound(Sfx.MOVE); }
                    return true;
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

        private void update(float dt) {
            time += dt;
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; if (b.life <= 0) it.remove();
            }
            for (Iterator<Fly> it = flies.iterator(); it.hasNext(); ) { Fly f = it.next(); f.t += dt / 0.7f; if (f.t >= 1) it.remove(); }
            for (float[] a : landSquash) for (int k = 0; k < 4; k++) if (a[k] < 9) a[k] += dt;
            hudPulse = Math.max(0, hudPulse - dt * 4);
            menuT = Math.min(1, menuT + dt / 0.2f);
            turnT += dt; badT += dt;
            if (landT < 9) landT += dt;
            if (state == OVER) {
                if (overDelay > 0) overDelay -= dt;
                else cardT = Math.min(1, cardT + dt / 0.4f);
            } else cardT = Math.min(1, cardT + dt / 0.4f);
            if (state != PLAY) return;
            phaseT += dt;
            boolean cpu = !human(g.turn);
            switch (phase) {
                case WAIT:
                    if (cpu && phaseT > 0.55f) rollDice();
                    break;
                case ROLLING:
                    rollT = Math.min(1, rollT + dt / ROLL_T);
                    if (rollT >= 1) diceLanded();
                    break;
                case NOMOVE:
                    if (phaseT > 1.1f) afterTurnNoMove();
                    break;
                case CHOOSE:
                    if ((cpu && phaseT > 0.45f) || (!cpu && movableCount == 1 && phaseT > 0.5f)) startMove(movable[choice]);
                    break;
                case MOVING:
                    segT += dt / segDur(seg);
                    if (segT >= 1) segLanded();
                    break;
            }
        }

        private void afterTurnNoMove() {
            int before = g.turn;
            g.nextTurn();
            if (g.turn <= before) round++;
            startTurn();
        }

        private void sparks(float x, float y, int n, int color) {
            int[] cols = {color, Color.rgb(255, 213, 79), Color.WHITE};
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 320;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 220;
                b.max = b.life = 0.6f + random.nextFloat() * 0.5f; b.color = cols[i % 3]; b.star = i % 2 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.2f; pops.add(p);
        }

        // ------------------------------------------------------------ 坐标

        /** 连续的格子坐标绕棋盘中心转 90°（顺时针）。 */
        private static void rot(float[] uv, int times) {
            for (int i = 0; i < times; i++) { float u = uv[0], v = uv[1]; uv[0] = 15 - v; uv[1] = u; }
        }

        private static float vx(float u) { return BX + u * CELL; }
        private static float vy(float v) { return BY + v * CELL; }

        /** 外圈绝对格 → 格子中心（格子坐标）。 */
        private static void trackUV(int absSq, float[] out) {
            int q = absSq / 13, i = absSq % 13;
            out[0] = BASE[i][0] + 0.5f; out[1] = BASE[i][1] + 0.5f;
            rot(out, q);
        }

        private static void hangarXY(int p, int k, float[] out) {
            out[0] = k % 2 == 0 ? 1.9f : 4.1f; out[1] = k < 2 ? 1.9f : 4.1f;
            rot(out, p);
            out[0] = vx(out[0]); out[1] = vy(out[1]);
        }

        /** 某架飞机在某个位置时画在哪（虚拟坐标）。 */
        private void planeXY(int p, int k, int rel, float[] out) {
            if (rel == Ludo.HANGAR) { hangarXY(p, k, out); return; }
            if (rel <= Ludo.HOME_ENTRY) trackUV(Ludo.abs(p, rel), out);
            else if (rel < Ludo.FINISH) { out[0] = rel - 50 + 0.5f; out[1] = 7.5f; rot(out, p); }
            else {   // 到家：中间自己颜色的三角形里，四架排开
                out[0] = 6.55f; out[1] = 7.5f + (k - 1.5f) * 0.42f;
                rot(out, p);
            }
            out[0] = vx(out[0]); out[1] = vy(out[1]);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(129, 212, 250), Color.rgb(225, 245, 254), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留的透明度让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 慢慢飘的云
            paint.setColor(Color.argb(200, 255, 255, 255));
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 470 + time * (10 + i * 4)) % 2000) - 200, cy = 120 + i * 210;
                c.drawCircle(X(cx), Y(cy), 28 * s, paint);
                c.drawCircle(X(cx + 34), Y(cy - 14), 38 * s, paint);
                c.drawCircle(X(cx + 72), Y(cy), 28 * s, paint);
            }
            drawBoard(c);
            drawPlanes(c);
            drawDice(c);
            drawPanel(c);
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(28 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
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
                text.setColor(Color.argb((int) (a * 0.55f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void cellRect(float u, float v, float inset) {
            rect.set(X(vx(u - 0.5f) + inset), Y(vy(v - 0.5f) + inset), X(vx(u + 0.5f) - inset), Y(vy(v + 0.5f) - inset));
        }

        private void drawBoard(Canvas c) {
            // 底板
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(BX + 8), Y(BY + 12), X(BX + 15 * CELL + 8), Y(BY + 15 * CELL + 12));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            paint.setColor(Color.rgb(255, 253, 245));
            rect.set(X(BX), Y(BY), X(BX + 15 * CELL), Y(BY + 15 * CELL));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            // 四个角的机场
            for (int p = 0; p < 4; p++) {
                pt[0] = 0.25f; pt[1] = 0.25f; rot(pt, p);
                float ax = pt[0], ay = pt[1];
                pt[0] = 5.75f; pt[1] = 5.75f; rot(pt, p);
                float bx = pt[0], by = pt[1];
                rect.set(X(vx(Math.min(ax, bx))), Y(vy(Math.min(ay, by))), X(vx(Math.max(ax, bx))), Y(vy(Math.max(ay, by))));
                boolean on = state == TITLE || g.active[p];
                paint.setColor(on ? COLORS[p] : Color.rgb(207, 216, 220));
                c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                rect.inset(CELL * 0.55f * s, CELL * 0.55f * s);
                paint.setColor(Color.argb(on ? 235 : 160, 255, 255, 255));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                for (int k = 0; k < 4; k++) {
                    hangarXY(p, k, pt);
                    paint.setColor(on ? PASTEL[p] : Color.rgb(236, 239, 241));
                    c.drawCircle(X(pt[0]), Y(pt[1]), CELL * 0.48f * s, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(3 * s);
                    paint.setColor(on ? COLORS[p] : Color.rgb(176, 190, 197));
                    c.drawCircle(X(pt[0]), Y(pt[1]), CELL * 0.48f * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            // 外圈
            for (int i = 0; i < Ludo.TRACK; i++) {
                trackUV(i, pt);
                int col = Ludo.color(i);
                cellRect(pt[0], pt[1], 3);
                paint.setColor(PASTEL[col]);
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.5f * s);
                paint.setColor(COLORS[col]);
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                paint.setStyle(Paint.Style.FILL);
                if (i % 13 == 0) {   // 起点：一个小三角箭头
                    trackUV((i + 1) % Ludo.TRACK, pt2);
                    drawArrow(c, pt[0], pt[1], pt2[0] - pt[0], pt2[1] - pt[1], COLORS[col]);
                }
            }
            // 回家跑道
            for (int p = 0; p < 4; p++)
                for (int r = 51; r <= 55; r++) {
                    pt[0] = r - 50 + 0.5f; pt[1] = 7.5f; rot(pt, p);
                    cellRect(pt[0], pt[1], 3);
                    paint.setColor(COLORS[p]);
                    c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                    paint.setColor(Color.argb(90, 255, 255, 255));
                    c.drawCircle(X(vx(pt[0])), Y(vy(pt[1])), CELL * 0.16f * s, paint);
                }
            // 中间的家：四个三角形
            for (int p = 0; p < 4; p++) {
                path.reset();
                float[][] tri = {{6, 6}, {6, 9}, {7.5f, 7.5f}};
                for (int j = 0; j < 3; j++) {
                    pt[0] = tri[j][0]; pt[1] = tri[j][1]; rot(pt, p);
                    if (j == 0) path.moveTo(X(vx(pt[0])), Y(vy(pt[1]))); else path.lineTo(X(vx(pt[0])), Y(vy(pt[1])));
                }
                path.close();
                paint.setColor(COLORS[p]);
                c.drawPath(path, paint);
            }
            paint.setColor(Color.WHITE);
            text.setTextSize(30 * s);
            text.setColor(Color.WHITE);
            c.drawText("★", X(vx(7.5f)), Y(vy(7.5f) + 11), text);
            // 飞行航线：第 16 格到第 28 格的虚线弧
            for (int p = 0; p < 4; p++) {
                if (state != TITLE && !g.active[p]) continue;
                flightCurve(p, 0, pt);
                float x0 = pt[0], y0 = pt[1];
                paint.setColor((COLORS[p] & 0x00FFFFFF) | (150 << 24));
                for (int i = 1; i < 12; i++) {
                    flightCurve(p, i / 12f, pt);
                    if (i % 2 == 1) c.drawCircle(X(pt[0]), Y(pt[1]), 4 * s, paint);
                }
                flightCurve(p, 0.1f, pt);
                float ang = (float) Math.toDegrees(Math.atan2(pt[0] - x0, -(pt[1] - y0)));
                drawMiniPlane(c, x0, y0, COLORS[p], 0.55f, ang);
            }
        }

        private final float[] pt2 = new float[2];

        /** 飞行线上 t 处的位置（虚拟坐标）：二次曲线，往棋盘中心鼓一点。 */
        private void flightCurve(int p, float t, float[] out) {
            trackUV(Ludo.abs(p, Ludo.FLY_FROM), out);
            float ax = out[0], ay = out[1];
            trackUV(Ludo.abs(p, Ludo.FLY_TO), out);
            float bx = out[0], by = out[1];
            float mx = (ax + bx) / 2, my = (ay + by) / 2;
            mx += (7.5f - mx) * 0.55f; my += (7.5f - my) * 0.55f;
            float u = 1 - t;
            out[0] = vx(u * u * ax + 2 * u * t * mx + t * t * bx);
            out[1] = vy(u * u * ay + 2 * u * t * my + t * t * by);
        }

        private void drawArrow(Canvas c, float u, float v, float dx, float dy, int color) {
            float cx = vx(u), cy = vy(v), len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len == 0) return;
            dx /= len; dy /= len;
            path.reset();
            path.moveTo(X(cx + dx * 14), Y(cy + dy * 14));
            path.lineTo(X(cx - dx * 8 - dy * 11), Y(cy - dy * 8 + dx * 11));
            path.lineTo(X(cx - dx * 8 + dy * 11), Y(cy - dy * 8 - dx * 11));
            path.close();
            paint.setColor(color);
            c.drawPath(path, paint);
        }

        /** 小飞机图案（白色），机头朝上，angle 是顺时针转的角度。 */
        private void drawPlaneShape(Canvas c, float x, float y, float k, float angle, int color) {
            c.save();
            c.translate(X(x), Y(y));
            c.rotate(angle);
            c.scale(k * s, k * s);
            paint.setColor(color);
            rect.set(-4.5f, -17, 4.5f, 15);
            c.drawRoundRect(rect, 4.5f, 4.5f, paint);
            path.reset();
            path.moveTo(-3, -4); path.lineTo(-18, 4); path.lineTo(-18, 8); path.lineTo(-3, 4);
            path.lineTo(3, 4); path.lineTo(18, 8); path.lineTo(18, 4); path.lineTo(3, -4); path.close();
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(-2, 9); path.lineTo(-9, 15); path.lineTo(-9, 17); path.lineTo(9, 17); path.lineTo(9, 15); path.lineTo(2, 9); path.close();
            c.drawPath(path, paint);
            c.restore();
        }

        private void drawMiniPlane(Canvas c, float x, float y, int color, float k, float angle) {
            drawPlaneShape(c, x, y, k, angle, (color & 0x00FFFFFF) | (200 << 24));
        }

        /** 一架飞机棋子：彩色圆片 + 白色小飞机。 */
        private void drawToken(Canvas c, float x, float y, int p, float k, float angle, float lift, float sx, float sy) {
            float R = CELL * 0.4f * k;
            paint.setColor(Color.argb((int) Math.max(20, 80 - lift), 0, 0, 0));
            rect.set(X(x - R * 0.9f), Y(y + R * 0.45f + lift), X(x + R * 0.9f), Y(y + R * 1.05f + lift));
            c.drawOval(rect, paint);
            c.save();
            c.scale(sx, sy, X(x), Y(y + R));
            paint.setColor(DARK[p]);
            c.drawCircle(X(x), Y(y), R * s, paint);
            paint.setColor(COLORS[p]);
            c.drawCircle(X(x), Y(y - R * 0.08f), R * 0.88f * s, paint);
            drawPlaneShape(c, x, y - R * 0.06f, 0.82f * k, angle, Color.WHITE);
            c.restore();
        }

        /** 停着的飞机机头朝哪：外圈朝下一格，跑道朝中心，机库朝棋盘中心。 */
        private float heading(int p, int rel, float x, float y) {
            if (rel >= 0 && rel < Ludo.HOME_ENTRY) {
                trackUV(Ludo.abs(p, rel), pt2);
                float ax = pt2[0], ay = pt2[1];
                trackUV(Ludo.abs(p, rel + 1), pt2);
                return (float) Math.toDegrees(Math.atan2(pt2[0] - ax, -(pt2[1] - ay)));
            }
            float cx = vx(7.5f), cy = vy(7.5f);
            return (float) Math.toDegrees(Math.atan2(cx - x, -(cy - y)));
        }

        private boolean flying(int p, int k) {
            for (Fly f : flies) if (f.p == p && f.k == k) return true;
            return false;
        }

        private void drawPlanes(Canvas c) {
            int cp = g.turn;
            // 挑飞机时：选中那架的落点画一个半透明的影子，还有一串小点
            if (state == PLAY && phase == CHOOSE && movableCount > 0) {
                int k = movable[choice];
                Ludo.Plan pl = g.plan(cp, k, roll);
                float a = 0.55f + 0.45f * (float) Math.sin(time * 6);
                for (int i = 0; i < pl.n; i++) {
                    planeXY(cp, k, pl.rel[i], pt);
                    paint.setColor((COLORS[cp] & 0x00FFFFFF) | ((int) (150 * a) << 24));
                    c.drawCircle(X(pt[0]), Y(pt[1]), (i == pl.n - 1 ? 9 : 5) * s, paint);
                }
                planeXY(cp, k, pl.end, pt);
                float gk = easeOutBack(Math.min(1, phaseT / 0.3f));
                paint.setColor((COLORS[cp] & 0x00FFFFFF) | ((int) (90 * a) << 24));
                c.drawCircle(X(pt[0]), Y(pt[1]), CELL * 0.45f * gk * s, paint);
            }
            // 同一格的飞机错开一点
            for (int p = 0; p < 4; p++) {
                if (state != TITLE && !g.active[p]) continue;
                for (int k = 0; k < 4; k++) {
                    if (p == mvP && k == mvK) continue;
                    if (flying(p, k)) continue;
                    int rel = g.pos[p][k];
                    planeXY(p, k, rel, pt);
                    float x = pt[0], y = pt[1];
                    if (rel >= 0 && rel <= Ludo.HOME_ENTRY) {
                        int sq = Ludo.abs(p, rel), idx = 0, tot = 0;
                        for (int q = 0; q < 4; q++) for (int j = 0; j < 4; j++) {
                            if (!g.active[q] || (q == mvP && j == mvK) || flying(q, j)) continue;
                            int r2 = g.pos[q][j];
                            if (r2 < 0 || r2 > Ludo.HOME_ENTRY || Ludo.abs(q, r2) != sq) continue;
                            if (q < p || (q == p && j < k)) idx++;
                            tot++;
                        }
                        if (tot > 1) { x += (idx - (tot - 1) / 2f) * 9; y -= idx * 7; }
                    } else if (rel > Ludo.HOME_ENTRY && rel < Ludo.FINISH) {
                        int idx = 0, tot = 0;
                        for (int j = 0; j < 4; j++) if (g.pos[p][j] == rel && !(p == mvP && j == mvK)) { if (j < k) idx++; tot++; }
                        if (tot > 1) { x += (idx - (tot - 1) / 2f) * 9; y -= idx * 7; }
                    }
                    float kk = rel == Ludo.FINISH ? 0.6f : 1;
                    boolean sel = state == PLAY && phase == CHOOSE && p == cp && movableCount > 0 && movable[choice] == k;
                    boolean can = state == PLAY && phase == CHOOSE && p == cp && isMovable(k);
                    float lift = 0;
                    if (sel) {
                        lift = 10 * easeOutBack(Math.min(1, phaseT / 0.25f)) + 3 * (float) Math.sin(time * 6);
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(4 * s);
                        paint.setColor(Color.argb((int) (180 + 70 * Math.sin(time * 6)), 255, 255, 255));
                        c.drawCircle(X(x), Y(y), CELL * 0.55f * s, paint);
                        paint.setStyle(Paint.Style.FILL);
                        if (baby && human(cp) && movableCount > 1) {
                            text.setTextSize(30 * s);
                            text.setColor(Color.rgb(255, 235, 59));
                            c.drawText("★", X(x), Y(y - 34 - lift), text);
                        }
                    } else if (can) {
                        paint.setColor(Color.argb((int) (70 + 40 * Math.sin(time * 5 + k)), 255, 255, 255));
                        c.drawCircle(X(x), Y(y), CELL * 0.52f * s, paint);
                    }
                    float sx = 1, sy = 1;
                    float sq = landSquash[p][k];
                    if (sq < 0.3f) { float q = sq / 0.3f, d = (float) Math.sin(q * Math.PI * 2) * (1 - q) * 0.2f; sx = 1 + d; sy = 1 - d; }
                    drawToken(c, x, y - lift, p, kk, heading(p, rel, x, y), lift, sx, sy);
                }
            }
            // 被送回机库的飞机：沿弧线飞回去
            for (Fly f : flies) {
                float t = easeInOutCubic(Math.min(1, f.t));
                float x = f.fx + (f.tx - f.fx) * t, y = f.fy + (f.ty - f.fy) * t - (float) Math.sin(f.t * Math.PI) * 90;
                drawToken(c, x, y, f.p, 1 + 0.2f * (float) Math.sin(f.t * Math.PI), f.t * 360, 40, 1, 1);
            }
            // 正在走的飞机
            if (mvP >= 0 && plan != null && seg < plan.n) {
                planeXY(mvP, mvK, plan.rel[seg], pt);
                float tx = pt[0], ty = pt[1];
                int kind = plan.kind[seg];
                float t = Math.min(1, segT), e = easeInOutCubic(t), x, y, arc, k = 1;
                if (kind == Ludo.FLIGHT) {
                    flightCurve(mvP, e, pt);
                    x = pt[0]; y = pt[1];
                    arc = (float) Math.sin(t * Math.PI) * 30;
                    k = 1 + 0.45f * (float) Math.sin(t * Math.PI);
                } else {
                    x = segFromX + (tx - segFromX) * e; y = segFromY + (ty - segFromY) * e;
                    float hgt = kind == Ludo.STEP ? 18 : kind == Ludo.LAUNCH ? 60 : 70;
                    arc = (float) Math.sin(t * Math.PI) * hgt;
                    k = 1 + (kind == Ludo.STEP ? 0.06f : 0.18f) * (float) Math.sin(t * Math.PI);
                }
                float ang = (float) Math.toDegrees(Math.atan2(tx - segFromX, -(ty - segFromY)));
                if (kind == Ludo.FLIGHT) {
                    flightCurve(mvP, Math.min(1, e + 0.02f), pt2);
                    ang = (float) Math.toDegrees(Math.atan2(pt2[0] - x, -(pt2[1] - y)));
                }
                drawToken(c, x, y - arc, mvP, k, ang, arc, 1, 1);
            }
        }

        private boolean isMovable(int k) {
            for (int i = 0; i < movableCount; i++) if (movable[i] == k) return true;
            return false;
        }

        // 骰子：在右边，掷的时候跳起来、翻滚（正面变窄、侧面变宽），落地弹一下
        private void drawDice(Canvas c) {
            if (state == TITLE) return;
            float cx = 1400, cy = 360, size = 120;
            int p = g.turn;
            boolean rolling = phase == ROLLING && state == PLAY;
            float t = rolling ? rollT : 1;
            float hop = rolling ? Math.abs((float) Math.sin(t * Math.PI * 3)) * 70 * (1 - t) : 0;
            float pop = landT < 0.35f ? 1 + 0.12f * (float) Math.sin(landT / 0.35f * Math.PI) : 1;
            // 影子
            paint.setColor(Color.argb((int) (60 - hop * 0.4f), 0, 0, 0));
            float sw = size * (0.55f - hop * 0.002f);
            rect.set(X(cx - sw), Y(cy + size * 0.55f), X(cx + sw), Y(cy + size * 0.7f));
            c.drawOval(rect, paint);
            float turn = easeOutCubic(t) * 4;
            int q = Math.min(3, (int) turn);
            float f = rolling ? turn - q : 0;
            if (!rolling) q = 4;
            int front = faces[Math.min(4, q)], next = faces[Math.min(4, q + 1)];
            float a = f * (float) Math.PI / 2;
            float wf = (float) Math.cos(a) * size, ws = (float) Math.sin(a) * size;
            float left = cx - (wf + ws) / 2, top = cy - size / 2 - hop;
            c.save();
            c.scale(pop, pop, X(cx), Y(cy));
            if (wf > 1) drawFace(c, left, top, wf, size, front, 255 - (int) (60 * f), p);
            if (ws > 1) drawFace(c, left + wf, top, ws, size, next, 195 + (int) (60 * f), p);
            c.restore();
        }

        private void drawFace(Canvas c, float x, float y, float w, float h, int v, int light, int p) {
            rect.set(X(x), Y(y), X(x + w), Y(y + h));
            float r = Math.min(w, h) * 0.18f * s;
            paint.setColor(Color.rgb(light, light, Math.min(255, light + 5)));
            c.drawRoundRect(rect, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * s);
            paint.setColor(COLORS[p]);
            c.drawRoundRect(rect, r, r, paint);
            paint.setStyle(Paint.Style.FILL);
            int[][] pips = {{}, {4}, {0, 8}, {0, 4, 8}, {0, 2, 6, 8}, {0, 2, 4, 6, 8}, {0, 2, 3, 5, 6, 8}};
            paint.setColor(v == 1 || v == 4 ? Color.rgb(229, 57, 53) : Color.rgb(55, 71, 79));
            for (int pi : pips[v]) {
                float px = x + w * (0.25f + 0.25f * (pi % 3)), py = y + h * (0.25f + 0.25f * (pi / 3));
                rect.set(X(px - w * 0.085f), Y(py - h * 0.085f), X(px + w * 0.085f), Y(py + h * 0.085f));
                c.drawOval(rect, paint);
            }
        }

        /** 左边：每个玩家一行；右边骰子下面：轮到谁、该干什么。 */
        private void drawPanel(Canvas c) {
            if (state == TITLE) return;
            float x0 = 40, y = 230;
            for (int p = 0; p < 4; p++) {
                if (!g.active[p]) continue;
                boolean active = state == PLAY && g.turn == p;
                boolean won = state == OVER && winner == p;
                float bounce = active ? easeOutBack(Math.min(1, turnT / 0.35f)) : 0;
                float k = 1 + 0.05f * bounce + (won ? 0.05f * (float) Math.sin(time * 5) : 0);
                c.save();
                c.scale(k, k, X(x0 + 160), Y(y));
                paint.setColor(active || won ? Color.argb(240, 255, 255, 255) : Color.argb(150, 255, 255, 255));
                rect.set(X(x0), Y(y - 56), X(x0 + 320), Y(y + 56));
                c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                if (active || won) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5 * s);
                    paint.setColor(won ? Color.rgb(255, 193, 7) : (COLORS[p] & 0x00FFFFFF) | ((int) (170 + 80 * Math.sin(time * 5)) << 24));
                    c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                drawToken(c, x0 + 52, y - 2, p, 1.1f, 45, 0, 1, 1);
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(38 * s);
                text.setColor(DARK[p]);
                c.drawText(name(p), X(x0 + 100), Y(y - 6), text);
                text.setTextSize(28 * s);
                text.setColor(Color.rgb(96, 125, 139));
                c.drawText(won ? "赢啦！" : "到家 " + g.finished(p) + "/4", X(x0 + 100), Y(y + 32), text);
                text.setTextAlign(Paint.Align.CENTER);
                c.restore();
                y += 130;
            }
            if (state != PLAY) return;
            int p = g.turn;
            String l1 = name(p), l2;
            boolean mine = human(p);
            switch (phase) {
                case WAIT: l2 = mine ? "按 OK 掷骰子" : "掷骰子..."; break;
                case ROLLING: l2 = "骰子转呀转"; break;
                case CHOOSE: l2 = mine && movableCount > 1 ? "方向键挑飞机 · OK 出发" : "出发！"; break;
                case MOVING: l2 = "飞呀飞"; break;
                default: l2 = "下一个";
            }
            float k = 1 + 0.04f * (float) Math.sin(time * 4);
            text.setTextSize(44 * s);
            text.setColor(DARK[p]);
            c.drawText(l1, X(1400), Y(530), text);
            text.setTextSize(32 * s);
            text.setColor(Color.rgb(55, 71, 79));
            c.save();
            if (mine && (phase == WAIT || phase == CHOOSE)) c.scale(k, k, X(1400), Y(580));
            c.drawText(l2, X(1400), Y(590), text);
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(110, 0, 0, 0));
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
            if (state == TITLE) return;
            float size = h * 0.034f, cy = h * 0.05f, left = w * 0.02f, right = w * 0.98f;
            String a = "第 " + round + " 轮";
            float wa = pw("第 888 轮", size);
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.06f * (float) Math.sin(hudPulse * Math.PI), wa);
            if (count(CPU) > 0 && count(HUMAN) == 1) {
                String b = "赢了 " + wins + " 局";
                float wb = pw("赢了 8888 局", size);
                pill(c, right - wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, cy + size * 2.0f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.64f, ch = h * 0.62f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(244, 21, 67, 96));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l0;
            int tc = Color.rgb(255, 224, 130);
            String[] items;
            if (state == TITLE) {
                title = "飞行棋"; sub = baby ? "掷几都能起飞，先把 4 架飞机都送回家" : "掷到 6 起飞，先把 4 架飞机都送回家";
                items = new String[5];
                String[] lab = {"不玩", "你", "电脑"};
                for (int p = 0; p < 4; p++) items[p] = CNAME[p] + "·" + lab[seats[p]];
                items[4] = "开始！";
                l0 = "◀ ▶ 选座位 · OK 换成 你 / 电脑 / 不玩";
                l1 = "停在自己颜色上跳一格，停在飞机格上飞过去";
            } else if (state == PAUSE) {
                title = "休息一下"; tc = Color.rgb(255, 213, 79); sub = "第 " + round + " 轮";
                items = new String[]{"继续", "重新开始"};
                l0 = "◀ ▶ 选择"; l1 = "再按 返回 退出";
            } else {
                boolean happy = human(winner);
                if (count(HUMAN) == 1) { title = happy ? "你赢啦！" : "差一点点！"; sub = happy ? "4 架飞机全都到家，真棒！" : name(winner) + "先到家了，再来一局吧"; }
                else { title = name(winner) + "赢啦！"; sub = "大家都玩得很棒"; }
                tc = happy || count(HUMAN) != 1 ? Color.rgb(255, 224, 130) : Color.WHITE;
                items = new String[]{"再来一局", "换座位"};
                l0 = "◀ ▶ 选择"; l1 = "按 返回 回到开始";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.18f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.036f);
            c.drawText(sub, cx, y + ch * 0.3f, text);
            float isz = h * 0.034f, gap = isz * 0.6f, total = 0;
            float[] iw = new float[items.length];
            for (int i = 0; i < items.length; i++) { iw[i] = pw(items[i], isz) + isz * 0.3f; total += iw[i]; }
            total += gap * (items.length - 1);
            float ix = cx - total / 2, iy = y + ch * 0.47f;
            for (int i = 0; i < items.length; i++) {
                boolean on = i == menuSel;
                float k = on ? 0.9f + 0.18f * easeOutBack(menuT) : 0.92f;
                if (state == TITLE && i == 4 && badT < 0.3f) k += (float) Math.sin(badT * 50) * 0.04f;
                float mx = ix + iw[i] / 2;
                c.save();
                c.scale(k, k, mx, iy);
                int fill = on ? Color.rgb(255, 193, 7) : Color.argb(70, 255, 255, 255);
                if (state == TITLE && i < 4) fill = seats[i] == OFF ? Color.argb(on ? 200 : 70, 176, 190, 197) : (COLORS[i] & 0x00FFFFFF) | ((on ? 255 : 170) << 24);
                paint.setColor(fill);
                rect.set(ix, iy - isz * 0.95f, ix + iw[i], iy + isz * 0.95f);
                c.drawRoundRect(rect, isz, isz, paint);
                if (on && state == TITLE && i < 4) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(isz * 0.12f);
                    paint.setColor(Color.WHITE);
                    c.drawRoundRect(rect, isz, isz, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                text.setTextSize(isz);
                text.setColor(on && !(state == TITLE && i < 4) ? Color.rgb(21, 67, 96) : Color.WHITE);
                c.drawText(items[i], mx, iy + isz * 0.36f, text);
                c.restore();
                ix += iw[i] + gap;
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(l0, cx, y + ch * 0.62f, text);
            c.drawText(l1, cx, y + ch * 0.71f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.8f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.042f);
            c.drawText(state == TITLE ? "选到“开始！”按 OK" : "按 OK 键确定", cx, y + ch * 0.93f, text);
            c.restore();
        }
    }
}
