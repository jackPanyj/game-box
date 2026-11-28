package com.jack.tvrobot;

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
 * 小机器人编程：用大图标积木给机器人编一串指令（前进、左转、右转、跳、拿，后面还有重复和函数），
 * 按 ▶ 运行，机器人一步一步照着做，收齐星星走到小旗就过关。
 * 遥控器：◀ ▶ 选积木，OK 放进程序，▲ ▼ 切换主程序 / 函数这一行，返回 菜单（运行中按返回或 OK 停下）。
 * 手柄：A 确定、X 运行、Y 提示。宝宝模式：只有前 12 关（没有重复和函数）、动作更慢、提示不扣星。
 */
public class RobotActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, MENU = 2, WIN = 3;
        private static final int BABY_LEVELS = 12;
        // 积木栏里的按钮：0~5 是指令，后面是特殊按钮
        private static final int P_RUN = 10, P_LOOP = 11, P_DEL = 12, P_HINT = 13;
        private static final String[] OP_NAME = {"前进", "左转", "右转", "跳", "拿", "函数"};
        private static final int[] OP_COLOR = {
                Color.rgb(66, 165, 245), Color.rgb(171, 71, 188), Color.rgb(236, 64, 122),
                Color.rgb(102, 187, 106), Color.rgb(255, 112, 67), Color.rgb(255, 193, 7)};
        // 运行状态
        private static final int EDIT = 0, RUN = 1, FAIL = 2, RESET = 3, CHEER = 4;

        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Fly { float x0, y0, x1, y1, t; String e; }

        private final boolean baby = KidCare.baby();
        private final String sk = baby ? "_baby" : "";
        private final int levelCount = baby ? BABY_LEVELS : RobotLogic.LEVELS.length;
        private final int[] par = new int[RobotLogic.LEVELS.length];

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Random random = new Random();
        private final Ui ui = new Ui();
        private final Toon kid = new Toon();          // 卡片上的吉祥物：小程序员
        private final Critter bot = Critter.slime();  // 和机器人作伴的小史莱姆
        private final float[] menuF = new float[3];   // 暂停菜单按钮的聚焦缓动
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Fly> flies = new ArrayList<>();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = TITLE, level, unlocked, menuSel, winStars, blocksUsed;
        private boolean hintUsed, newBest;
        private RobotLogic.Level L;
        private RobotLogic sim, before;
        private final ArrayList<int[]> main = new ArrayList<>(), func = new ArrayList<>();
        private int[] pal = new int[0];
        private int palSel, line;
        // 运行
        private int mode = EDIT, stepIdx, stepRes;
        private ArrayList<RobotLogic.Step> steps = new ArrayList<>();
        private float stepT, modeT;
        private float rx, ry, rang, jumpH, startAng, fromX, fromY, fromAng;
        // 动画计时
        private float time, cardT, selX = -1, selY, palX = -1, lineY = -1, addT = 9, loopT = 9, shakeT = 9, starPulse, hintT = 9, gateT = 9, winT;
        private int addLine, addIdx, gateX, gateY, hintPal = -1, hintLine, starsSounded;
        private int[] delGhost;   // {op, rep, line, idx}
        private float delT = 9;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("robot", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(levelCount - 1, prefs.getInt("unlocked" + sk, 0));
            level = Math.min(unlocked, prefs.getInt("level" + sk, 0));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            kid.hairStyle = Toon.HAIR_BOB; kid.hair = 0xFF4E342E; kid.shirt = 0xFF26C6DA; kid.pants = 0xFF37474F; kid.shoes = 0xFFFFCA28;
            kid.rebuild();
            bot.face = -1;
            for (int i = 0; i < par.length; i++) par[i] = RobotLogic.LEVELS[i].par();   // 参考答案已离线确认是最少积木数
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 流程

        private void load(int lv) {
            L = RobotLogic.LEVELS[lv];
            sim = new RobotLogic(L.map);
            main.clear(); func.clear();
            ArrayList<Integer> p = new ArrayList<>();
            p.add(P_RUN);
            for (int op = 0; op < 5; op++) if (L.ops.indexOf(RobotLogic.OPS.charAt(op)) >= 0) p.add(op);
            if (L.hasLoop()) p.add(P_LOOP);
            if (L.hasFunc()) p.add(RobotLogic.FUNC);
            p.add(P_DEL);
            p.add(P_HINT);
            pal = new int[p.size()];
            for (int i = 0; i < pal.length; i++) pal[i] = p.get(i);
            palSel = 1; palX = -1; line = 0; lineY = -1;
            mode = EDIT; hintUsed = false; newBest = false; hintT = 9;
            bits.clear(); flies.clear();
            resetRobot();
        }

        private void resetRobot() {
            sim = new RobotLogic(L.map);
            rx = sim.x; ry = sim.y; rang = sim.dir * 90; jumpH = 0;
        }

        private void start(int lv) {
            level = lv;
            load(lv);
            state = PLAY;
            prefs.edit().putInt("level" + sk, lv).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void showCard(int st) { state = st; cardT = 0; selX = -1; winT = 0; starsSounded = 0; kid.land(1); bot.land(1); }

        private int blocks() { return main.size() + func.size(); }

        private void win() {
            blocksUsed = blocks();
            int p = par[level];
            winStars = blocksUsed <= p ? 3 : blocksUsed <= p + 2 ? 2 : 1;
            if (hintUsed && !baby) winStars = Math.min(winStars, 2);
            SharedPreferences.Editor e = prefs.edit();
            int old = prefs.getInt("stars" + level + sk, 0);
            if (winStars > old) { e.putInt("stars" + level + sk, winStars); newBest = old > 0; }
            int best = prefs.getInt("best" + level + sk, 0);
            if (best == 0 || blocksUsed < best) e.putInt("best" + level + sk, blocksUsed);
            if (level + 1 > unlocked && level + 1 < levelCount) { unlocked = level + 1; e.putInt("unlocked" + sk, unlocked); }
            e.apply();
            if (music != null) music.pause();
            sound(Sfx.WIN);
            showCard(WIN);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { stopRun(); showCard(MENU); menuSel = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                if (mode == RUN || mode == FAIL) { stopRun(); sound(Sfx.CLICK); return false; }
                showCard(MENU); menuSel = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == WIN) { showCard(TITLE); load(level); return false; }
            return true;   // 菜单或选关卡片上再按返回：退出
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (mode == RUN || mode == FAIL) {
                    if (isOk(k) && repeat == 0) { stopRun(); sound(Sfx.CLICK); }
                    return true;
                }
                if (mode != EDIT) return true;
                if (isOk(k)) { if (repeat == 0 || (pal[palSel] == P_DEL && repeat % 4 == 0)) activate(pal[palSel]); return true; }
                switch (k) {
                    case KeyEvent.KEYCODE_BUTTON_X: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_MEDIA_PLAY:
                        if (repeat == 0) activate(P_RUN);
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_Y: case KeyEvent.KEYCODE_MENU:
                        if (repeat == 0) activate(P_HINT);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                        palSel = (palSel + pal.length - 1) % pal.length; sound(Sfx.TICK); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        palSel = (palSel + 1) % pal.length; sound(Sfx.TICK); return true;
                    case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                        if (repeat > 0) return true;
                        if (L.funcSlots > 0) { line = 1 - line; sound(Sfx.CLICK); }
                        else sound(Sfx.TICK);
                        return true;
                }
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) { ok(); return true; }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        int nl = Math.max(0, Math.min(unlocked, level + dx));
                        if (nl != level) { level = nl; load(level); sound(Sfx.CLICK); kid.poke(); bot.poke(); } else sound(Sfx.BUMP);
                    } else if (state == MENU) { menuSel = (menuSel + dx + 3) % 3; sound(Sfx.CLICK); }
                    return true;
                }
            }
            return false;
        }

        private void ok() {
            switch (state) {
                case TITLE: start(level); break;
                case MENU:
                    if (menuSel == 0) { state = PLAY; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }
                    else if (menuSel == 1) start(level);
                    else { showCard(TITLE); load(level); sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (cardT < 0.19f) return;
                    if (level + 1 < levelCount) start(level + 1);
                    else { showCard(TITLE); level = 0; load(0); sound(Sfx.CLICK); }
                    break;
            }
        }

        private ArrayList<int[]> curLine() { return line == 1 ? func : main; }
        private int curSlots() { return line == 1 ? L.funcSlots : L.mainSlots; }

        private void activate(int item) {
            if (item != P_HINT) hintT = 9;
            ArrayList<int[]> ln = curLine();
            switch (item) {
                case P_RUN:
                    if (main.isEmpty()) { shakeT = 0; line = 0; sound(Sfx.BUMP); return; }
                    startRun();
                    return;
                case P_LOOP: {
                    if (ln.isEmpty()) { shakeT = 0; sound(Sfx.BUMP); return; }
                    int[] b = ln.get(ln.size() - 1);
                    b[1] = b[1] >= 9 ? 2 : b[1] + 1;
                    loopT = 0; addLine = line; addIdx = ln.size() - 1;
                    sound(Sfx.LOOP);
                    return;
                }
                case P_DEL: {
                    if (ln.isEmpty()) { sound(Sfx.BUMP); return; }
                    int[] b = ln.remove(ln.size() - 1);
                    delGhost = new int[]{b[0], b[1], line, ln.size()};
                    delT = 0;
                    sound(Sfx.DEL);
                    return;
                }
                case P_HINT:
                    hint();
                    return;
                default:
                    if (item == RobotLogic.FUNC && line == 1) { shakeT = 0; sound(Sfx.BUMP); return; }   // 函数里不能再叫函数
                    if (ln.size() >= curSlots()) { shakeT = 0; sound(Sfx.BUMP); return; }
                    ln.add(new int[]{item, 1});
                    addT = 0; addLine = line; addIdx = ln.size() - 1;
                    sound(Sfx.ADD);
            }
        }

        // ------------------------------------------------------------ 提示

        private void hint() {
            int[] h = computeHint();
            hintPal = -1;
            for (int i = 0; i < pal.length; i++) if (pal[i] == h[0]) hintPal = i;
            hintLine = h[1];
            if (hintPal >= 0) palSel = hintPal;
            if (hintLine != line && h[0] != P_RUN) line = hintLine;
            hintT = 0;
            if (!baby) hintUsed = true;
            sound(Sfx.HINT);
        }

        /** 返回 {积木栏按钮, 要编辑的行}。 */
        private int[] computeHint() {
            RobotLogic s = new RobotLogic(L.map);
            int r = RobotLogic.run(s, main, func);
            if (r == 1) return new int[]{P_RUN, 0};
            if (!L.hasLoop() && !L.hasFunc()) {
                if (r == -1 || main.size() >= L.mainSlots) return new int[]{P_DEL, 0};
                int[] path = RobotLogic.bfs(s, L.ops);
                if (path == null || main.size() + path.length > L.mainSlots) return new int[]{P_DEL, 0};
                return path.length == 0 ? new int[]{P_RUN, 0} : new int[]{path[0], 0};
            }
            ArrayList<int[]>[] ref = RobotLogic.parse(L.ref);
            // 先把函数那一行做对，再做主程序
            for (int ln = 1; ln >= 0; ln--) {
                ArrayList<int[]> cur = ln == 1 ? func : main, rf = ref[ln];
                for (int i = 0; i < cur.size(); i++) {
                    int[] c = cur.get(i);
                    if (i >= rf.size() || c[0] != rf.get(i)[0]) return new int[]{P_DEL, ln};
                    if (c[1] != rf.get(i)[1]) {
                        if (i == cur.size() - 1 && c[1] < rf.get(i)[1]) return new int[]{P_LOOP, ln};
                        return new int[]{P_DEL, ln};
                    }
                }
                if (cur.size() < rf.size()) return new int[]{rf.get(cur.size())[0], ln};
            }
            return new int[]{P_RUN, 0};
        }

        // ------------------------------------------------------------ 运行

        private void startRun() {
            resetRobot();
            steps = RobotLogic.flatten(main, func, 300);
            stepIdx = -1;
            mode = RUN; modeT = 0;
            hintT = 9;
            sound(Sfx.RUN);
            nextStep();
        }

        private void stopRun() {
            if (mode == EDIT) return;
            mode = RESET; modeT = 0;
            fromX = rx; fromY = ry; fromAng = rang;
            resetTarget();
        }

        private float resetAng;
        private void resetTarget() {
            RobotLogic s0 = new RobotLogic(L.map);
            resetAng = s0.dir * 90;
            // 转最近的方向回去
            while (resetAng - fromAng > 180) resetAng -= 360;
            while (resetAng - fromAng < -180) resetAng += 360;
        }

        private float stepDur(int op, int res) {
            float k = baby ? 1.35f : 1f;
            if (res == RobotLogic.BUMP) return 0.55f * k;
            switch (op) {
                case RobotLogic.LEFT: case RobotLogic.RIGHT: return 0.36f * k;
                case RobotLogic.JUMP: return 0.6f * k;
                case RobotLogic.GRAB: return 0.5f * k;
                case RobotLogic.FUNC: return 0.2f * k;
                default: return 0.42f * k;
            }
        }

        private void nextStep() {
            stepIdx++;
            stepT = 0;
            if (stepIdx >= steps.size()) { fail(); return; }
            RobotLogic.Step st = steps.get(stepIdx);
            before = sim.copy();
            startAng = rang;
            int keysBefore = sim.keys;
            stepRes = st.op == RobotLogic.FUNC ? RobotLogic.OK : sim.step(st.op);
            if (stepRes == RobotLogic.BUMP) { sound(Sfx.BUMP); return; }
            switch (st.op) {
                case RobotLogic.FWD:
                    sound(Sfx.STEP);
                    if (sim.keys < keysBefore) { gateX = sim.x; gateY = sim.y; gateT = 0; sound(Sfx.GATE); }
                    break;
                case RobotLogic.LEFT: case RobotLogic.RIGHT: sound(Sfx.TURN); break;
                case RobotLogic.JUMP: sound(Sfx.JUMP); break;
                case RobotLogic.GRAB:
                    if (stepRes == RobotLogic.OK) {
                        boolean star = sim.stars > before.stars;
                        Fly f = new Fly();
                        f.x0 = sim.x + 0.5f; f.y0 = sim.y + 0.5f; f.e = star ? "⭐" : "🔑"; f.t = 0;
                        flies.add(f);
                        sound(star ? Sfx.STAR : Sfx.KEY);
                    } else sound(Sfx.TICK);
                    break;
            }
        }

        private void fail() {
            mode = FAIL; modeT = 0;
            sound(Sfx.OOPS);
        }

        private void updateRun(float dt) {
            modeT += dt;
            if (mode == RUN) {
                RobotLogic.Step st = steps.get(stepIdx);
                stepT += dt;
                float dur = stepDur(st.op, stepRes), p = Math.min(1, stepT / dur);
                if (stepRes == RobotLogic.BUMP) {
                    // 撞到了：往前顶一下再弹回来
                    float push = (float) Math.sin(Math.min(1, p * 1.6f) * Math.PI) * 0.22f;
                    rx = before.x + RobotLogic.DX[before.dir] * push;
                    ry = before.y + RobotLogic.DY[before.dir] * push;
                    if (p >= 1) { rx = before.x; ry = before.y; fail(); }
                    return;
                }
                switch (st.op) {
                    case RobotLogic.FWD: {
                        float e = easeInOutCubic(p);
                        rx = before.x + (sim.x - before.x) * e; ry = before.y + (sim.y - before.y) * e;
                        break;
                    }
                    case RobotLogic.JUMP: {
                        float e = easeInOutCubic(p);
                        rx = before.x + (sim.x - before.x) * e; ry = before.y + (sim.y - before.y) * e;
                        jumpH = (float) Math.sin(p * Math.PI) * 0.7f;
                        if (p >= 1) { jumpH = 0; squash = 1; }
                        break;
                    }
                    case RobotLogic.LEFT: case RobotLogic.RIGHT: {
                        float target = startAng + (st.op == RobotLogic.LEFT ? -90 : 90);
                        rang = startAng + (target - startAng) * easeOutBack(p);
                        break;
                    }
                }
                if (p >= 1) {
                    rx = sim.x; ry = sim.y; rang = Math.round(rang / 90f) * 90;
                    if (sim.won()) { mode = CHEER; modeT = 0; confetti(); sound(Sfx.YAY); return; }
                    nextStep();
                }
            } else if (mode == FAIL) {
                if (modeT > (baby ? 2.2f : 1.7f)) { mode = RESET; modeT = 0; fromX = rx; fromY = ry; fromAng = rang; resetTarget(); }
            } else if (mode == RESET) {
                float p = Math.min(1, modeT / 0.6f), e = easeInOutCubic(p);
                RobotLogic s0 = new RobotLogic(L.map);
                rx = fromX + (s0.x - fromX) * e; ry = fromY + (s0.y - fromY) * e;
                rang = fromAng + (resetAng - fromAng) * e;
                jumpH = 0;
                if (p >= 1) { resetRobot(); mode = EDIT; }
            } else if (mode == CHEER) {
                if (modeT > (baby ? 1.7f : 1.3f)) { mode = EDIT; win(); }
            }
        }

        private float squash;

        private void confetti() {
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(129, 212, 250), Color.rgb(244, 143, 177), Color.rgb(174, 213, 129)};
            for (int i = 0; i < 40; i++) {
                Bit b = new Bit();
                double a = -Math.PI / 2 + (random.nextFloat() - 0.5f) * 2.2f;
                float sp = 4 + random.nextFloat() * 6;
                b.x = rx + 0.5f; b.y = ry + 0.5f; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.9f + random.nextFloat() * 0.6f; b.color = cols[i % 4]; b.star = i % 3 == 0; b.size = 0.06f + random.nextFloat() * 0.05f;
                bits.add(b);
            }
        }

        // ------------------------------------------------------------ 帧循环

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
            cardT = Math.min(30, cardT + dt);   // 卡片出现后的秒数（Ui.beginCard 做缓动）
            for (int i = 0; i < 3; i++) menuF[i] = Ui.approach(menuF[i], i == menuSel ? 1 : 0, 14, dt);
            kid.pose = state == WIN ? Toon.HAPPY : state == MENU ? Toon.THINK : Toon.WAVE;
            bot.pose = state == WIN ? Toon.HAPPY : state == MENU ? Toon.SLEEP : Toon.IDLE;
            kid.update(dt); bot.update(dt);
            addT += dt; loopT += dt; shakeT += dt; hintT += dt; gateT += dt; delT += dt;
            starPulse = Math.max(0, starPulse - dt * 3);
            squash = Math.max(0, squash - dt * 3.5f);
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 9 * dt;
                if (b.life <= 0) bits.remove(i);
            }
            for (int i = flies.size() - 1; i >= 0; i--) {
                Fly f = flies.get(i); f.t += dt / 0.7f;
                if (f.t >= 1) { flies.remove(i); starPulse = 1; }
            }
            if (state == WIN) {
                float prev = winT;
                winT += dt;
                for (int i = starsSounded; i < winStars; i++) {
                    float at = 0.35f + i * 0.18f;   // 跟 ui.stars 的弹出节奏对齐
                    if (prev < at && winT >= at) { sound(Sfx.STAR); starsSounded = i + 1; }
                }
            }
            if (state == PLAY) updateRun(dt);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private float ts, mx0, my0;   // 地图格子大小、左上角（虚拟坐标）
        private float MX(float gx) { return X(mx0 + gx * ts); }
        private float MY(float gy) { return Y(my0 + gy * ts); }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(38, 50, 89), Color.rgb(48, 79, 120), Color.rgb(57, 106, 140)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景小网格点
            paint.setColor(Color.argb(28, 255, 255, 255));
            for (int gy = 0; gy < 10; gy++) for (int gx = 0; gx < 17; gx++) c.drawCircle(X(gx * 100 + 50), Y(gy * 100 + 20), 3 * s, paint);

            drawMap(c);
            drawProgram(c);
            drawPalette(c);
            drawHud(c);
            drawFx(c);
            if (state != PLAY) drawCard(c);
        }

        // ---- 地图

        private void drawMap(Canvas c) {
            float aw = 760, ah = 570;
            ts = Math.min(120, Math.min(aw / sim.w, ah / sim.h));
            mx0 = 40 + (aw - ts * sim.w) / 2; my0 = 120 + (ah - ts * sim.h) / 2;
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(MX(-0.15f), MY(-0.15f), MX(sim.w + 0.15f), MY(sim.h + 0.15f));
            c.drawRoundRect(rect, ts * s * 0.3f, ts * s * 0.3f, paint);
            float z = ts * s;
            for (int y = 0; y < sim.h; y++)
                for (int x = 0; x < sim.w; x++) {
                    float l = MX(x), tp = MY(y);
                    char t = sim.t[y][x];
                    if (t == '~') {
                        paint.setColor(Color.rgb(79, 195, 247));
                        c.drawRect(l, tp, l + z + 0.5f, tp + z + 0.5f, paint);
                        paint.setColor(Color.argb(150, 225, 245, 254));
                        paint.setStrokeWidth(z * 0.04f);
                        for (int k = 0; k < 2; k++) {
                            float wy = tp + z * (0.35f + k * 0.32f), off = (float) Math.sin(time * 2 + x + k) * z * 0.06f;
                            c.drawLine(l + z * 0.15f + off, wy, l + z * 0.45f + off, wy, paint);
                            c.drawLine(l + z * 0.55f - off, wy + z * 0.08f, l + z * 0.85f - off, wy + z * 0.08f, paint);
                        }
                        continue;
                    }
                    paint.setColor((x + y) % 2 == 0 ? Color.rgb(139, 195, 74) : Color.rgb(124, 179, 66));
                    c.drawRect(l, tp, l + z + 0.5f, tp + z + 0.5f, paint);
                    switch (t) {
                        case '#': drawTree(c, l, tp, z); break;
                        case 'r': drawRock(c, l, tp, z); break;
                        case '*': drawEmoji(c, "⭐", l + z / 2, tp + z / 2 + (float) Math.sin(time * 3 + x + y) * z * 0.05f, z * 0.6f); break;
                        case 'k': drawEmoji(c, "🔑", l + z / 2, tp + z / 2 + (float) Math.sin(time * 3 + x) * z * 0.05f, z * 0.56f); break;
                        case 'g': drawGate(c, l, tp, z, 1); break;
                        case 'F': drawFlag(c, l, tp, z); break;
                    }
                }
            if (gateT < 0.5f) drawGate(c, MX(gateX), MY(gateY), z, 1 - easeOutCubic(gateT / 0.5f));
            drawRobot(c, z);
        }

        private void drawTree(Canvas c, float l, float tp, float z) {
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(l + z * 0.18f, tp + z * 0.7f, l + z * 0.82f, tp + z * 0.92f);
            c.drawOval(rect, paint);
            float o = z * 0.03f;
            paint.setColor(Toon.OUTLINE);
            rect.set(l + z * 0.43f - o, tp + z * 0.5f, l + z * 0.57f + o, tp + z * 0.85f + o);
            c.drawRect(rect, paint);
            c.drawCircle(l + z * 0.5f, tp + z * 0.4f, z * 0.32f + o, paint);
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(l + z * 0.43f, tp + z * 0.5f, l + z * 0.57f, tp + z * 0.85f);
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(46, 125, 50));
            c.drawCircle(l + z * 0.5f, tp + z * 0.4f, z * 0.32f, paint);
            paint.setColor(Color.rgb(67, 160, 71));
            c.drawCircle(l + z * 0.45f, tp + z * 0.35f, z * 0.24f, paint);
            paint.setColor(Color.argb(130, 255, 255, 255));
            c.drawCircle(l + z * 0.38f, tp + z * 0.26f, z * 0.05f, paint);
        }

        private void drawRock(Canvas c, float l, float tp, float z) {
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(l + z * 0.14f, tp + z * 0.62f, l + z * 0.86f, tp + z * 0.86f);
            c.drawOval(rect, paint);
            float o = z * 0.03f;
            paint.setColor(Toon.OUTLINE);
            rect.set(l + z * 0.16f - o, tp + z * 0.3f - o, l + z * 0.84f + o, tp + z * 0.8f + o);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(120, 144, 156));
            rect.set(l + z * 0.16f, tp + z * 0.3f, l + z * 0.84f, tp + z * 0.8f);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(176, 190, 197));
            rect.set(l + z * 0.26f, tp + z * 0.34f, l + z * 0.56f, tp + z * 0.52f);
            c.drawOval(rect, paint);
        }

        private void drawGate(Canvas c, float l, float tp, float z, float k) {
            if (k <= 0.01f) return;
            int a = (int) (255 * k);
            paint.setColor(Color.argb(a, 141, 85, 36));
            rect.set(l + z * 0.08f, tp + z * 0.14f, l + z * 0.92f, tp + z * 0.86f);
            c.save();
            c.scale(k, 1, l + z / 2, tp + z / 2);
            int pc = paint.getColor();
            float o = z * 0.03f;
            paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (a << 24));
            rect.set(rect.left - o, rect.top - o, rect.right + o, rect.bottom + o);
            c.drawRoundRect(rect, z * 0.08f + o, z * 0.08f + o, paint);
            rect.set(rect.left + o, rect.top + o, rect.right - o, rect.bottom - o);
            paint.setColor(pc);
            c.drawRoundRect(rect, z * 0.08f, z * 0.08f, paint);
            paint.setColor(Color.argb(a, 188, 125, 60));
            for (int i = 0; i < 4; i++) {
                float bx = l + z * (0.12f + i * 0.2f);
                rect.set(bx, tp + z * 0.18f, bx + z * 0.16f, tp + z * 0.82f);
                c.drawRect(rect, paint);
            }
            c.restore();
            emoji.setAlpha(a);
            drawEmoji(c, "🔒", l + z / 2, tp + z / 2, z * 0.4f * k);
            emoji.setAlpha(255);
        }

        private void drawFlag(Canvas c, float l, float tp, float z) {
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(l + z * 0.25f, tp + z * 0.78f, l + z * 0.6f, tp + z * 0.9f);
            c.drawOval(rect, paint);
            float o = z * 0.025f;
            paint.setColor(Toon.OUTLINE);
            rect.set(l + z * 0.3f - o, tp + z * 0.12f - o, l + z * 0.36f + o, tp + z * 0.86f + o);
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(224, 224, 224));
            rect.set(l + z * 0.3f, tp + z * 0.12f, l + z * 0.36f, tp + z * 0.86f);
            c.drawRect(rect, paint);
            path.reset();
            float wave = (float) Math.sin(time * 5) * z * 0.04f;
            path.moveTo(l + z * 0.36f, tp + z * 0.14f);
            path.quadTo(l + z * 0.55f, tp + z * 0.14f + wave, l + z * 0.78f, tp + z * 0.26f);
            path.quadTo(l + z * 0.55f, tp + z * 0.38f - wave, l + z * 0.36f, tp + z * 0.44f);
            path.close();
            boolean ready = sim.stars == sim.totalStars;
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(o * 2);
            paint.setColor(Toon.OUTLINE);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ready ? Color.rgb(255, 82, 82) : Color.rgb(239, 154, 154));
            c.drawPath(path, paint);
        }

        private void drawRobot(Canvas c, float z) {
            float cx = MX(rx + 0.5f), cy = MY(ry + 0.5f) - jumpH * z;
            float bob = mode == EDIT ? (float) Math.sin(time * 3) * z * 0.02f : 0;
            float sc = 1 + jumpH * 0.25f;
            float sq = squash > 0 ? (float) Math.sin(squash * Math.PI) * 0.15f * squash : 0;
            if (mode == CHEER) { cy -= Math.abs((float) Math.sin(modeT * 9)) * z * 0.2f; }
            // 影子
            paint.setColor(Color.argb((int) (60 - 30 * jumpH), 0, 0, 0));
            float shr = z * 0.32f * (1 - jumpH * 0.3f);
            c.drawCircle(cx, MY(ry + 0.5f) + z * 0.08f, shr, paint);
            c.save();
            c.translate(cx, cy + bob);
            c.scale(sc * (1 + sq), sc * (1 - sq));
            float ang = rang + (mode == CHEER ? modeT * 360 : 0);
            if (mode == FAIL) ang += (float) Math.sin(modeT * 18) * 12 * Math.max(0, 1 - modeT);   // 摇摇头
            c.rotate(ang);
            float r = z * 0.34f, o = r * 0.08f;
            // 深色描边：轮子 + 身体
            paint.setColor(Toon.OUTLINE);
            rect.set(-r * 1.1f - o, -r * 0.7f - o, -r * 0.72f + o, r * 0.7f + o); c.drawRoundRect(rect, r * 0.15f + o, r * 0.15f + o, paint);
            rect.set(r * 0.72f - o, -r * 0.7f - o, r * 1.1f + o, r * 0.7f + o); c.drawRoundRect(rect, r * 0.15f + o, r * 0.15f + o, paint);
            rect.set(-r * 0.85f - o, -r * 0.9f - o, r * 0.85f + o, r * 0.9f + o); c.drawRoundRect(rect, r * 0.4f + o, r * 0.4f + o, paint);
            // 两边的轮子
            paint.setColor(Color.rgb(55, 71, 79));
            rect.set(-r * 1.1f, -r * 0.7f, -r * 0.72f, r * 0.7f); c.drawRoundRect(rect, r * 0.15f, r * 0.15f, paint);
            rect.set(r * 0.72f, -r * 0.7f, r * 1.1f, r * 0.7f); c.drawRoundRect(rect, r * 0.15f, r * 0.15f, paint);
            // 身体
            paint.setColor(Color.rgb(176, 190, 197));
            rect.set(-r * 0.85f, -r * 0.9f, r * 0.85f, r * 0.9f);
            c.drawRoundRect(rect, r * 0.4f, r * 0.4f, paint);
            paint.setColor(Color.rgb(236, 239, 241));
            rect.set(-r * 0.75f, -r * 0.82f, r * 0.75f, r * 0.75f);
            c.drawRoundRect(rect, r * 0.35f, r * 0.35f, paint);
            paint.setColor(Color.argb(40, 40, 20, 40));   // 后半边暗一点
            rect.set(-r * 0.75f, r * 0.3f, r * 0.75f, r * 0.75f);
            c.drawRoundRect(rect, r * 0.3f, r * 0.3f, paint);
            // 脸（朝前）：深色面罩 + 两只发光的眼睛
            paint.setColor(Color.rgb(38, 50, 56));
            rect.set(-r * 0.62f, -r * 0.78f, r * 0.62f, -r * 0.2f);
            c.drawRoundRect(rect, r * 0.2f, r * 0.2f, paint);
            boolean happy = mode == CHEER;
            paint.setColor(mode == FAIL ? Color.rgb(255, 183, 77) : Color.rgb(0, 229, 255));
            if (happy) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(r * 0.1f);
                rect.set(-r * 0.42f, -r * 0.6f, -r * 0.14f, -r * 0.34f); c.drawArc(rect, 180, 180, false, paint);
                rect.set(r * 0.14f, -r * 0.6f, r * 0.42f, -r * 0.34f); c.drawArc(rect, 180, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                float blink = (time % 3.6f) < 0.12f ? 0.25f : 1f;
                rect.set(-r * 0.4f, -r * 0.5f - r * 0.1f * blink, -r * 0.18f, -r * 0.5f + r * 0.1f * blink); c.drawOval(rect, paint);
                rect.set(r * 0.18f, -r * 0.5f - r * 0.1f * blink, r * 0.4f, -r * 0.5f + r * 0.1f * blink); c.drawOval(rect, paint);
            }
            // 头顶天线
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(0, r * 0.25f, r * 0.16f + o + (float) Math.sin(time * 6) * r * 0.02f, paint);
            paint.setColor(Color.rgb(255, 82, 82));
            c.drawCircle(0, r * 0.25f, r * 0.16f + (float) Math.sin(time * 6) * r * 0.02f, paint);
            paint.setColor(Color.argb(160, 255, 255, 255));
            c.drawCircle(-r * 0.05f, r * 0.2f, r * 0.05f, paint);
            // 拿东西：前面伸出小爪子
            if (mode == RUN && stepIdx >= 0 && stepIdx < steps.size() && steps.get(stepIdx).op == RobotLogic.GRAB) {
                float p = Math.min(1, stepT / stepDur(RobotLogic.GRAB, stepRes));
                float ext = (float) Math.sin(p * Math.PI) * r * 0.7f;
                paint.setColor(Color.rgb(255, 112, 67));
                rect.set(-r * 0.12f, -r * 0.9f - ext, r * 0.12f, -r * 0.8f);
                c.drawRect(rect, paint);
                c.drawCircle(-r * 0.18f, -r * 0.95f - ext, r * 0.12f, paint);
                c.drawCircle(r * 0.18f, -r * 0.95f - ext, r * 0.12f, paint);
            }
            c.restore();
            if (mode == FAIL) {   // 小气泡：鼓励的话
                float k = easeOutBack(Math.min(1, modeT / 0.3f));
                float bx = Math.max(X(150), Math.min(X(700), cx)), by = cy - z * 0.95f;
                c.save(); c.scale(k, k, bx, by);
                text.setTextSize(34 * s);
                String msg = stepRes == RobotLogic.BUMP ? "哎呀，过不去！" : "差一点点！";
                float tw = text.measureText(msg) + 50 * s;
                float bo = 3.5f * s;
                paint.setColor(Toon.OUTLINE);
                rect.set(bx - tw / 2 - bo, by - 36 * s - bo, bx + tw / 2 + bo, by + 26 * s + bo);
                c.drawRoundRect(rect, 28 * s + bo, 28 * s + bo, paint);
                paint.setColor(Color.WHITE);
                rect.set(bx - tw / 2, by - 36 * s, bx + tw / 2, by + 26 * s);
                c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                text.setColor(Color.rgb(38, 50, 89));
                c.drawText(msg, bx, by + 6 * s, text);
                c.restore();
            }
        }

        // ---- 程序区

        private static final float PX = 850, SLOT = 100, GAP = 14;

        private float slotX(int i) { return PX + 20 + (i % 6) * (SLOT + GAP); }
        private float mainTop() { return 175; }
        private float slotY(int ln, int i) {
            if (ln == 0) return mainTop() + (i / 6) * (SLOT + GAP);
            return funcTop() + 45;
        }
        private float funcTop() { return mainTop() + ((L.mainSlots + 5) / 6) * (SLOT + GAP) + 20; }

        private void drawProgram(Canvas c) {
            // 当前编辑的行：背后一块亮框，缓动滑过去
            float targetY = line == 0 ? mainTop() - 50 : funcTop() - 5;
            if (lineY < 0) lineY = targetY;
            lineY += (targetY - lineY) * 0.2f;
            float shake = shakeT < 0.35f ? (float) Math.sin(shakeT * 40) * (1 - shakeT / 0.35f) * 12 : 0;
            int mainRows = (L.mainSlots + 5) / 6;
            float lh = line == 0 ? 50 + mainRows * (SLOT + GAP) : 50 + SLOT + GAP;
            if (mode == EDIT) {
                paint.setColor(Color.argb(40, 255, 255, 255));
                rect.set(X(PX), Y(lineY), X(1580), Y(lineY + lh));
                c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            }
            drawLine(c, 0, main, L.mainSlots, line == 0 ? shake : 0);
            if (L.funcSlots > 0) drawLine(c, 1, func, L.funcSlots, line == 1 ? shake : 0);
        }

        private void drawLine(Canvas c, int ln, ArrayList<int[]> blocks, int slots, float shake) {
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(32 * s);
            text.setColor(ln == line && mode == EDIT ? Color.rgb(255, 241, 118) : Color.argb(200, 255, 255, 255));
            float ly = ln == 0 ? mainTop() - 14 : funcTop() + 32;
            c.drawText(ln == 0 ? "▶ 主程序" : "★ 函数", X(PX + 20), Y(ly), text);
            text.setTextAlign(Paint.Align.CENTER);
            RobotLogic.Step cur = (mode == RUN || mode == FAIL) && stepIdx >= 0 && stepIdx < steps.size() ? steps.get(stepIdx) : null;
            for (int i = 0; i < slots; i++) {
                float x = slotX(i) + shake, y = slotY(ln, i);
                if (i >= blocks.size()) {
                    boolean next = i == blocks.size() && ln == line && mode == EDIT;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(4 * s);
                    paint.setColor(next ? Color.argb((int) (140 + 100 * Math.sin(time * 5)), 255, 241, 118) : Color.argb(70, 255, 255, 255));
                    rect.set(X(x + 4), Y(y + 4), X(x + SLOT - 4), Y(y + SLOT - 4));
                    c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                    continue;
                }
                int[] b = blocks.get(i);
                float k = 1;
                if (addLine == ln && addIdx == i && addT < 0.35f) k = 0.3f + 0.7f * easeOutBack(addT / 0.35f);
                boolean running = cur != null && (ln == 0 ? cur.mi == i : cur.fi == i);
                if (running) k *= 1.06f + 0.04f * (float) Math.sin(time * 10);
                if (running) {
                    paint.setColor(Color.argb(200, 255, 241, 118));
                    rect.set(X(x - 6), Y(y - 6), X(x + SLOT + 6), Y(y + SLOT + 6));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                }
                drawBlock(c, b[0], X(x + SLOT / 2), Y(y + SLOT / 2), SLOT * s * k, 255);
                if (b[1] > 1) {
                    float lk = addLine == ln && addIdx == i && loopT < 0.35f ? easeOutBack(loopT / 0.35f) : 1;
                    String badge = "×" + b[1];
                    if (running) badge = ((ln == 0 ? cur.mIter : cur.fIter) + 1) + "/" + b[1];
                    drawLoopBadge(c, X(x + SLOT - 14), Y(y + 14), lk, badge);
                }
            }
            if (delGhost != null && delGhost[2] == ln && delT < 0.3f) {   // 删掉的积木：缩小淡出
                float k = 1 - easeOutCubic(delT / 0.3f);
                drawBlock(c, delGhost[0], X(slotX(delGhost[3]) + SLOT / 2), Y(slotY(ln, delGhost[3]) + SLOT / 2 - 30 * (1 - k)), SLOT * s * k, (int) (255 * k));
            }
        }

        private void drawLoopBadge(Canvas c, float x, float y, float k, String str) {
            c.save();
            c.scale(k, k, x, y);
            paint.setColor(Color.rgb(255, 160, 0));
            text.setTextSize(28 * s);
            float bw = Math.max(46 * s, text.measureText(str) + 20 * s);
            rect.set(x - bw / 2, y - 22 * s, x + bw / 2, y + 22 * s);
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3 * s); paint.setColor(Color.WHITE);
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            text.setColor(Color.WHITE);
            c.drawText(str, x, y + 10 * s, text);
            c.restore();
        }

        /** 画一块积木（圆角方块 + 图标），size 是屏幕像素。 */
        private void drawBlock(Canvas c, int op, float cx, float cy, float size, int alpha) {
            int col;
            if (op <= 5) col = OP_COLOR[op];
            else if (op == P_RUN) col = Color.rgb(67, 160, 71);
            else if (op == P_LOOP) col = Color.rgb(255, 160, 0);
            else if (op == P_DEL) col = Color.rgb(120, 144, 156);
            else col = Color.rgb(255, 213, 79);
            float hs = size / 2 * 0.92f;
            paint.setColor(Color.argb(alpha * 70 / 255, 0, 0, 0));
            rect.set(cx - hs, cy - hs + size * 0.05f, cx + hs, cy + hs + size * 0.05f);
            c.drawRoundRect(rect, size * 0.2f, size * 0.2f, paint);
            float bo = size * 0.03f;
            paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (alpha << 24));
            rect.set(cx - hs - bo, cy - hs - bo, cx + hs + bo, cy + hs + bo);
            c.drawRoundRect(rect, size * 0.2f + bo, size * 0.2f + bo, paint);
            paint.setColor((Toon.dark(col, 0.82f) & 0x00FFFFFF) | (alpha << 24));   // 下半暗
            rect.set(cx - hs, cy - hs, cx + hs, cy + hs);
            c.drawRoundRect(rect, size * 0.2f, size * 0.2f, paint);
            paint.setColor((col & 0x00FFFFFF) | (alpha << 24));
            rect.set(cx - hs, cy - hs, cx + hs, cy + hs * 0.8f);
            c.drawRoundRect(rect, size * 0.2f, size * 0.2f, paint);
            paint.setColor(Color.argb(alpha * 60 / 255, 255, 255, 255));
            rect.set(cx - hs * 0.85f, cy - hs * 0.9f, cx + hs * 0.85f, cy - hs * 0.35f);
            c.drawRoundRect(rect, size * 0.15f, size * 0.15f, paint);
            paint.setColor(Color.argb(alpha * 150 / 255, 255, 255, 255));
            c.drawCircle(cx - hs * 0.62f, cy - hs * 0.66f, size * 0.05f, paint);
            drawIcon(c, op, cx, cy, size * 0.62f, alpha);
        }

        private void drawIcon(Canvas c, int op, float cx, float cy, float z, int alpha) {
            int white = Color.argb(alpha, 255, 255, 255);
            paint.setColor(white);
            paint.setStrokeCap(Paint.Cap.ROUND);
            path.reset();
            float a = z / 2;
            switch (op) {
                case RobotLogic.FWD:
                    path.moveTo(cx, cy - a); path.lineTo(cx + a * 0.8f, cy); path.lineTo(cx + a * 0.32f, cy);
                    path.lineTo(cx + a * 0.32f, cy + a); path.lineTo(cx - a * 0.32f, cy + a); path.lineTo(cx - a * 0.32f, cy);
                    path.lineTo(cx - a * 0.8f, cy); path.close();
                    c.drawPath(path, paint);
                    break;
                case RobotLogic.LEFT: case RobotLogic.RIGHT: {
                    float sd = op == RobotLogic.LEFT ? -1 : 1;
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(z * 0.2f);
                    path.moveTo(cx - sd * a * 0.45f, cy + a * 0.9f);
                    path.lineTo(cx - sd * a * 0.45f, cy - a * 0.05f);
                    path.quadTo(cx - sd * a * 0.45f, cy - a * 0.5f, cx + sd * a * 0.05f, cy - a * 0.5f);
                    c.drawPath(path, paint);
                    paint.setStyle(Paint.Style.FILL);
                    path.reset();
                    path.moveTo(cx + sd * a * 0.85f, cy - a * 0.5f);
                    path.lineTo(cx + sd * a * 0.05f, cy - a * 1.0f);
                    path.lineTo(cx + sd * a * 0.05f, cy);
                    path.close();
                    c.drawPath(path, paint);
                    break;
                }
                case RobotLogic.JUMP:
                    paint.setColor(Color.argb(alpha, 207, 216, 220));
                    rect.set(cx - a * 0.3f, cy + a * 0.35f, cx + a * 0.3f, cy + a * 0.85f);
                    c.drawOval(rect, paint);
                    paint.setColor(white);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(z * 0.16f);
                    path.moveTo(cx - a * 0.85f, cy + a * 0.7f);
                    path.quadTo(cx, cy - a * 1.1f, cx + a * 0.6f, cy + a * 0.35f);
                    c.drawPath(path, paint);
                    paint.setStyle(Paint.Style.FILL);
                    path.reset();
                    path.moveTo(cx + a * 0.9f, cy + a * 0.75f);
                    path.lineTo(cx + a * 0.25f, cy + a * 0.45f);
                    path.lineTo(cx + a * 0.85f, cy + a * 0.05f);
                    path.close();
                    c.drawPath(path, paint);
                    break;
                case RobotLogic.GRAB:
                    // 小爪子夹着一颗星
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(z * 0.14f);
                    rect.set(cx - a * 0.85f, cy - a * 0.9f, cx + a * 0.05f, cy + a * 0.3f);
                    c.drawArc(rect, 120, 150, false, paint);
                    rect.set(cx - a * 0.05f, cy - a * 0.9f, cx + a * 0.85f, cy + a * 0.3f);
                    c.drawArc(rect, -90, 150, false, paint);
                    c.drawLine(cx, cy - a * 0.9f, cx, cy - a, paint);
                    paint.setStyle(Paint.Style.FILL);
                    emoji.setAlpha(alpha);
                    drawEmoji(c, "⭐", cx, cy + a * 0.45f, z * 0.5f);
                    emoji.setAlpha(255);
                    break;
                case RobotLogic.FUNC:
                    text.setColor(white);
                    text.setTextSize(z * 1.1f);
                    c.drawText("★", cx, cy + z * 0.38f, text);
                    break;
                case P_RUN:
                    path.moveTo(cx - a * 0.6f, cy - a * 0.8f); path.lineTo(cx + a * 0.85f, cy); path.lineTo(cx - a * 0.6f, cy + a * 0.8f); path.close();
                    c.drawPath(path, paint);
                    break;
                case P_LOOP:
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(z * 0.15f);
                    rect.set(cx - a * 0.75f, cy - a * 0.75f, cx + a * 0.75f, cy + a * 0.75f);
                    c.drawArc(rect, 200, 270, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    path.moveTo(cx - a * 1.0f, cy - a * 0.15f); path.lineTo(cx - a * 0.45f, cy - a * 0.15f); path.lineTo(cx - a * 0.72f, cy - a * 0.65f); path.close();
                    c.drawPath(path, paint);
                    text.setColor(white);
                    text.setTextSize(z * 0.48f);
                    c.drawText("×N", cx + a * 0.05f, cy + z * 0.17f, text);
                    break;
                case P_DEL:
                    path.moveTo(cx - a * 0.95f, cy); path.lineTo(cx - a * 0.4f, cy - a * 0.65f); path.lineTo(cx + a * 0.9f, cy - a * 0.65f);
                    path.lineTo(cx + a * 0.9f, cy + a * 0.65f); path.lineTo(cx - a * 0.4f, cy + a * 0.65f); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.argb(alpha, 120, 144, 156));
                    paint.setStrokeWidth(z * 0.12f);
                    c.drawLine(cx - a * 0.05f, cy - a * 0.3f, cx + a * 0.55f, cy + a * 0.3f, paint);
                    c.drawLine(cx + a * 0.55f, cy - a * 0.3f, cx - a * 0.05f, cy + a * 0.3f, paint);
                    break;
                case P_HINT:
                    emoji.setAlpha(alpha);
                    drawEmoji(c, "💡", cx, cy, z * 0.95f);
                    emoji.setAlpha(255);
                    break;
            }
        }

        // ---- 积木栏

        private static final float PAL_Y = 770, PAL_S = 100, PAL_G = 16;

        private float palItemX(int i) {
            float total = pal.length * PAL_S + (pal.length - 1) * PAL_G;
            return 800 - total / 2 + i * (PAL_S + PAL_G) + PAL_S / 2;
        }

        private void drawPalette(Canvas c) {
            if (state != PLAY && state != MENU) return;
            float target = palItemX(palSel);
            if (palX < 0) palX = target;
            palX += (target - palX) * 0.25f;   // 选框缓动滑过去
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(palItemX(0) - PAL_S / 2 - 24), Y(PAL_Y - 64), X(palItemX(pal.length - 1) + PAL_S / 2 + 24), Y(PAL_Y + 112));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            boolean edit = mode == EDIT;
            if (edit) {
                paint.setColor(Color.rgb(255, 241, 118));
                rect.set(X(palX - PAL_S / 2 - 9), Y(PAL_Y - 54), X(palX + PAL_S / 2 + 9), Y(PAL_Y + 54));
                c.drawRoundRect(rect, 26 * s, 26 * s, paint);
            }
            for (int i = 0; i < pal.length; i++) {
                int it = pal[i];
                boolean dim = !edit || (it == RobotLogic.FUNC && line == 1);
                float k = i == palSel && edit ? 1.06f : 1f;
                drawBlock(c, it, X(palItemX(i)), Y(PAL_Y), PAL_S * s * k, dim ? 110 : 255);
                String lb = it <= 5 ? OP_NAME[it] : it == P_RUN ? "运行" : it == P_LOOP ? "重复" : it == P_DEL ? "删除" : "提示";
                text.setTextSize(24 * s);
                text.setColor(i == palSel && edit ? Color.rgb(255, 241, 118) : Color.argb(210, 255, 255, 255));
                c.drawText(lb, X(palItemX(i)), Y(PAL_Y + 86), text);
            }
            // 提示：一只小手在按钮上点一点，再飞一块半透明积木到要放的位置
            if (hintT < 3f && hintPal >= 0 && edit) {
                float fade = hintT < 2.5f ? 1 : 1 - (hintT - 2.5f) / 0.5f;
                float hx = X(palItemX(hintPal)), hy = Y(PAL_Y - 96) - (float) Math.abs(Math.sin(hintT * 6)) * 18 * s;
                emoji.setAlpha((int) (255 * fade));
                drawEmoji(c, "👇", hx, hy, 64 * s);
                emoji.setAlpha(255);
                int it = pal[hintPal];
                if (it <= 5) {
                    ArrayList<int[]> ln = hintLine == 1 ? func : main;
                    int slots = hintLine == 1 ? L.funcSlots : L.mainSlots;
                    if (ln.size() < slots) {
                        float p = easeInOutCubic(Math.min(1, (hintT % 1.25f) / 0.9f));
                        float tx = slotX(ln.size()) + SLOT / 2, ty = slotY(hintLine, ln.size()) + SLOT / 2;
                        float fx = palItemX(hintPal) + (tx - palItemX(hintPal)) * p, fy = PAL_Y + (ty - PAL_Y) * p;
                        drawBlock(c, it, X(fx), Y(fy) - (float) Math.sin(p * Math.PI) * 60 * s, SLOT * s * 0.9f, (int) (130 * fade));
                    }
                }
            }
        }

        // ---- HUD、特效

        /** 胶囊宽度按最长的样子算（固定宽度，数字变化时不晃）。 */
        private float pillW(String longest, boolean icon) {
            ui.text.setTextSize(36 * s);
            return ui.text.measureText(longest) / s + (icon ? 68 : 22) + 30;
        }

        private float starPillX, starPillW;   // 屏幕像素（飞行的星星 / 钥匙要飞到这里）

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float y = 24, x = 40;
            float wa = pillW("第 88 关", false), wb = pillW("8/8", true), wc = pillW("88　🏆 88", true), wk = pillW("8", true);
            ui.pill(c, x, y, wa, null, "第 " + (level + 1) + " 关", 0xFF5C6BC0, 0);
            float sx = x + wa + 16;
            starPillX = X(sx); starPillW = wb * s;
            if (sim.totalStars > 0) ui.pill(c, sx, y, wb, "⭐", sim.stars + "/" + sim.totalStars, 0xFFFFA726, starPulse);
            float bx = sx + wb + 16;
            ui.pill(c, bx, y, wc, "🧩", blocks() + "　🏆 " + par[level], 0xFF26A69A, 0);
            if (sim.keys > 0) ui.pill(c, bx + wc + 16, y, wk, "🔑", String.valueOf(sim.keys), 0xFFFFB300, 0);
            if (baby) {
                float wbb = pillW("宝宝模式", true);
                ui.pill(c, 1560 - wbb, y, wbb, "👶", "宝宝模式", 0xFFEC407A, 0);
            }
        }

        private void drawFx(Canvas c) {
            float z = ts * s;
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(z * 0.3f);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", MX(b.x), MY(b.y) + z * 0.1f, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(MX(b.x), MY(b.y), b.size * z, paint);
                }
            }
            for (Fly f : flies) {   // 拿到的星星 / 钥匙飞到上面的计数胶囊
                float e = easeInOutCubic(f.t);
                float x0 = MX(f.x0), y0 = MY(f.y0), x1 = starPillX + 40 * s, y1 = Y(55);
                if (f.e.equals("🔑")) x1 = starPillX + starPillW + 400 * s;
                float x = x0 + (x1 - x0) * e, y = y0 + (y1 - y0) * e - (float) Math.sin(f.t * Math.PI) * 120 * s;
                float k = 1 + (float) Math.sin(f.t * Math.PI) * 0.6f;
                drawEmoji(c, f.e, x, y, z * 0.55f * k);
            }
        }

        private void drawEmoji(Canvas c, String e, float x, float y, float size) {
            emoji.setTextSize(size);
            c.drawText(e, x, y + size * 0.36f, emoji);
        }

        // ---- 卡片

        private void drawCard(Canvas c) {
            float cx = 800, ch = 660, top = H / 2 - ch / 2, bottom = top + ch;
            int accent = state == WIN ? 0xFF66BB6A : state == MENU ? 0xFF7E8CE0 : 0xFF00ACC1;
            ui.beginCard(c, cardT, 1200, ch, accent);
            kid.draw(c, X(290), Y(bottom - 28), 190 * s);
            bot.draw(c, X(1310), Y(bottom - 28), 120 * s);
            String hint;
            if (state == TITLE) {
                ui.title(c, "小机器人编程", cx, top + 100, 76, 0xFF00ACC1);
                drawLevelGrid(c, X(cx), Y(top + 150), 1200 * s, accent);
                ui.center(c, "第 " + (level + 1) + " 关 · " + L.name, cx, top + ch * 0.66f, 36, Ui.INK);
                // 这关能用的积木
                int n = 0;
                for (int it : pal) if (it <= 5 || it == P_LOOP) n++;
                float bx = cx - (n - 1) * 36;
                for (int it : pal) if (it <= 5 || it == P_LOOP) { drawBlock(c, it, X(bx), Y(top + ch * 0.75f), 60 * s, 255); bx += 72; }
                hint = "◀ ▶ 选关　　OK 开始";
            } else if (state == MENU) {
                ui.title(c, "休息一下", cx, top + 110, 76, 0xFF7E8CE0);
                String[] items = {"▶ 继续", "↺ 重玩", "☰ 选关"};
                for (int i = 0; i < 3; i++)
                    ui.button(c, cx + (i - 1) * 336, top + 255, 300, 104, items[i], i == 0 ? 0xFF4CAF50 : 0xFF42A5F5, menuF[i]);
                ui.center(c, "第 " + (level + 1) + " 关 · " + L.name, cx, top + ch * 0.62f, 34, 0xFF6D5A63);
                hint = "◀ ▶ 选择　OK 确定　再按返回 退出";
            } else {
                ui.title(c, level + 1 < levelCount ? "编程成功！" : "全部通关！🎉", cx, top + 110, 80, 0xFFFF7043);
                ui.stars(c, cx, top + 235, winStars, 3, winT);
                ui.center(c, "🧩 用了 " + blocksUsed + " 块　🏆 " + par[level] + " 块" + (newBest ? "　新纪录！" : ""), cx, top + 360, 38,
                        newBest ? 0xFFFF5722 : Ui.INK);
                if (winStars < 3)
                    ui.center(c, hintUsed && !baby ? "不看提示，就能拿三颗星" : (L.hasLoop() ? "试试「重复」和「函数」，积木再少一点" : "积木再少一点，就能拿三颗星"),
                            cx, top + 412, 30, 0xFF8D7B84);
                hint = level + 1 < levelCount ? "OK 下一关　　返回 选关" : "OK 回到第一关";
            }
            ui.hints(c, top + ch * 0.86f - 10, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            ui.label(c, hint, cx, top + ch * 0.955f, 40, 0xFF43A047, Color.WHITE, Paint.Align.CENTER);
            ui.endCard(c);
        }

        /** 选关格子（屏幕像素）。 */
        private void drawLevelGrid(Canvas c, float cx, float top, float cw, int accent) {
            int n = levelCount, cols = n <= 12 ? 6 : 14;
            float tw = (cw * 0.92f) / cols, th = Math.min(tw * 0.92f, 120 * s);
            float x0 = cx - tw * cols / 2;
            float stx = x0 + (level % cols) * tw, sty = top + (level / cols) * th * 1.1f;
            if (selX < 0) { selX = stx; selY = sty; }
            selX += (stx - selX) * 0.25f; selY += (sty - selY) * 0.25f;
            paint.setColor(Toon.OUTLINE);   // 选中框：深色描边缓动滑过去
            rect.set(selX + tw * 0.04f - 6 * s, selY - 6 * s, selX + tw * 0.96f + 6 * s, selY + th + 6 * s);
            c.drawRoundRect(rect, th * 0.24f, th * 0.24f, paint);
            for (int i = 0; i < n; i++) {
                float tx = x0 + (i % cols) * tw, ty = top + (i / cols) * th * 1.1f;
                boolean open = i <= unlocked, sel = i == level;
                paint.setColor(sel ? accent : open ? 0xFFF3ECE8 : 0xFFE4DCD8);
                rect.set(tx + tw * 0.04f, ty, tx + tw * 0.96f, ty + th);
                c.drawRoundRect(rect, th * 0.2f, th * 0.2f, paint);
                if (sel) {
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    rect.set(tx + tw * 0.12f, ty + th * 0.08f, tx + tw * 0.88f, ty + th * 0.2f);
                    c.drawRoundRect(rect, th * 0.06f, th * 0.06f, paint);
                }
                int st = prefs.getInt("stars" + i + sk, 0);
                if (open) {
                    text.setColor(sel ? Color.WHITE : Ui.INK);
                    text.setTextSize(th * 0.42f);
                    c.drawText(String.valueOf(i + 1), tx + tw / 2, ty + th * (st > 0 ? 0.5f : 0.64f), text);
                    if (st > 0) {
                        emoji.setTextSize(th * 0.2f);
                        c.drawText(starStr(st), tx + tw / 2, ty + th * 0.86f, emoji);
                    }
                } else drawEmoji(c, "🔒", tx + tw / 2, ty + th / 2, th * 0.38f);
            }
        }

        private static String starStr(int n) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 3; i++) sb.append(i < n ? "⭐" : "☆");
            return sb.toString();
        }
    }
}
