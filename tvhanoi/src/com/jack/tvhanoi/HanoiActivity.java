package com.jack.tvhanoi;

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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

/**
 * 搬塔游戏：小熊的甜甜圈要从左边的糖果棒搬到右边有星星的糖果棒上。
 * ◀ ▶ 选棒子，OK 拿起最上面的甜甜圈，再选一根按 OK 放下。大的不能压在小的上面。
 * 暂停菜单里有「🎬 演示」：自动一步步搬给你看，上面一排小卡片就是递归的过程（搬 n 个 = 先搬 n-1 个让开，再搬最大的，再把 n-1 个搬回来）。
 * 演示时 ◀ ▶ 调速度，OK 暂停 / 继续，返回 结束演示。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：只有 3 个甜甜圈，拿着的时候放不下的棒子会变暗，停一会儿有箭头提示。
 */
public class HanoiActivity extends Activity {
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
        private static final float W = 1600, H = 900, BASE_Y = 790;
        private static final float[] PEG_X = {400, 800, 1200};
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, WIN = 3, DEMO = 4, DEMO_END = 5;
        private static final int GOAL = 2;
        private static final int[] FROST = {
                Color.rgb(244, 143, 177), Color.rgb(128, 222, 234), Color.rgb(255, 241, 118), Color.rgb(179, 157, 219),
                Color.rgb(165, 214, 167), Color.rgb(255, 183, 77), Color.rgb(141, 110, 99)};
        private static final int[] FROST_DARK = {
                Color.rgb(216, 27, 96), Color.rgb(0, 151, 167), Color.rgb(249, 168, 37), Color.rgb(94, 53, 177),
                Color.rgb(56, 142, 60), Color.rgb(239, 108, 0), Color.rgb(78, 52, 46)};
        private static final int[] PAD = {Color.rgb(248, 187, 208), Color.rgb(178, 235, 242), Color.rgb(255, 224, 130)};
        private static final int[] PAD_DARK = {Color.rgb(236, 64, 122), Color.rgb(0, 172, 193), Color.rgb(255, 179, 0)};
        private static final int[] SPRINKLE = {Color.WHITE, Color.rgb(239, 83, 80), Color.rgb(66, 165, 245), Color.rgb(255, 238, 88), Color.rgb(102, 187, 106)};
        private static final int PUSH = 0, MOVE = 1, POP = 2;
        private static final float[] SPEEDS = {0.5f, 1, 2, 4};

        static final class Fall { boolean on; int ring, peg, slot; float x0, y0, t; }
        static final class Frame { int k, from, to; float x, appear; boolean leaving; float leave; }
        static final class Bit { boolean on; float x, y, vx, vy, life, max, size; int color; boolean star; }

        private final boolean baby = KidCare.baby();
        private final String suf = baby ? "_baby" : "";
        private final int[] ringCounts = baby ? new int[]{3} : new int[]{3, 4, 5, 6, 7};
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Random random = new Random();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int n = 3, level, unlocked, moves, stars, menuSel, sel;
        private final int[][] peg = new int[3][8];   // 甜甜圈大小 0（最小）.. n-1（最大），从下往上
        private final int[] len = new int[3];
        private int held = -1, heldFrom;
        private float liftT, liftY0, heldX, glideX0, glideT = 9, heldShake, cursorX = -1;
        private final float[] pegShake = new float[3], pegDim = new float[3];
        private final Fall[] falls = new Fall[4];
        private final Bit[] bits = new Bit[200];
        private int state = TITLE;
        private float time, cardT, winDelay = -1, winAt, idleT, movesPulse, bearHop, levelSelX = -1, menuSelX = -1;
        private boolean newBest;

        // 演示
        private final ArrayList<int[]> events = new ArrayList<>();
        private final ArrayList<Frame> stack = new ArrayList<>(), leaving = new ArrayList<>();
        private int demoIdx, demoSub, speedIdx = 1;
        private float demoT;
        private boolean demoPaused;

        // 宝宝提示：每个局面到终点的最少步数
        private byte[] dist;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("hanoi", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(ringCounts.length - 1, prefs.getInt("unlocked" + suf, 0));
            level = Math.min(unlocked, prefs.getInt("level" + suf, 0));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < falls.length; i++) falls[i] = new Fall();
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 流程

        private int minMoves() { return (1 << n) - 1; }

        private void load(int lv) {
            n = ringCounts[lv];
            len[0] = n; len[1] = 0; len[2] = 0;
            for (int k = 0; k < n; k++) peg[0][k] = n - 1 - k;
            moves = 0; held = -1; sel = 0; winDelay = -1; idleT = 0; newBest = false;
            for (Fall f : falls) f.on = false;
            stack.clear(); leaving.clear();
            cursorX = -1;
            if (baby) buildDist();
        }

        private void start(int lv) {
            level = lv;
            load(lv);
            state = PLAY;
            prefs.edit().putInt("level" + suf, lv).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void startDemo() {
            load(level);
            events.clear();
            gen(n, 0, GOAL, 1);
            demoIdx = 0; demoSub = 0; demoT = 0; demoPaused = false;
            state = DEMO;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        /** 把递归过程展开成事件：进入一层、搬一个、退出一层。 */
        private void gen(int k, int from, int to, int via) {
            events.add(new int[]{PUSH, k, from, to});
            if (k == 1) events.add(new int[]{MOVE, 1, from, to});
            else {
                gen(k - 1, from, via, to);
                events.add(new int[]{MOVE, k, from, to});
                gen(k - 1, via, to, from);
            }
            events.add(new int[]{POP, k, from, to});
        }

        private float slotY(int k) { return BASE_Y - ringH() / 2 - k * ringH(); }
        private float ringH() { return Math.min(62, 360f / n); }
        private float pegTop() { return BASE_Y - n * ringH() - 60; }
        private float hoverY() { return pegTop() - 50 - ringH() / 2; }
        private float ringW(int r) { return n == 1 ? 200 : 120 + 220f * r / (n - 1); }
        private int top(int p) { return len[p] == 0 ? 99 : peg[p][len[p] - 1]; }
        private boolean canDrop(int p) { return held >= 0 && (p == heldFrom || top(p) > held); }

        private void pick() {
            if (len[sel] == 0) { pegShake[sel] = 1; sound(Sfx.BUMP); return; }
            for (Fall f : falls) if (f.on && f.peg == sel) f.on = false;
            held = peg[sel][--len[sel]];
            heldFrom = sel;
            liftT = 0; liftY0 = slotY(len[sel]); heldX = PEG_X[sel]; glideT = 9;
            sound(Sfx.LIFT);
        }

        private void drop() {
            if (!canDrop(sel)) {
                heldShake = 1; pegShake[sel] = 1;
                sound(Sfx.BUMP);
                return;
            }
            float x = heldX(), y = heldY();
            int slot = len[sel];
            peg[sel][len[sel]++] = held;
            for (Fall f : falls) if (!f.on) { f.on = true; f.ring = held; f.peg = sel; f.slot = slot; f.x0 = x; f.y0 = y; f.t = 0; break; }
            if (sel != heldFrom) { moves++; movesPulse = 1; bearHop = 1; }
            held = -1;
            idleT = 0;
            sound(Sfx.DROP);
        }

        private void selectPeg(int p) {
            if (p == sel) return;
            if (held >= 0) { glideX0 = heldX(); glideT = 0; }
            sel = p;
            sound(Sfx.MOVE);
        }

        private void win() {
            state = WIN; cardT = 0; winAt = time;
            int m = minMoves();
            stars = moves <= m ? 3 : moves <= m * 3 / 2 ? 2 : 1;
            int best = prefs.getInt("best" + suf + n, 0);
            SharedPreferences.Editor e = prefs.edit();
            if (best == 0 || moves < best) { e.putInt("best" + suf + n, moves); newBest = best != 0; }
            if (stars > prefs.getInt("stars" + suf + n, 0)) e.putInt("stars" + suf + n, stars);
            if (level + 1 > unlocked && level + 1 < ringCounts.length) { unlocked = level + 1; e.putInt("unlocked" + suf, unlocked); }
            e.apply();
            if (music != null) music.pause();
            sound(Sfx.WIN);
            for (int i = 0; i < 6; i++) sparkle(PEG_X[GOAL] + (i - 2.5f) * 50, pegTop() + 40, 10, FROST[i]);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; menuSel = 0; menuSelX = -1; }
            if (state == DEMO) demoPaused = true;
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; menuSel = 0; menuSelX = -1;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == DEMO || state == DEMO_END || state == WIN) {
                state = TITLE; cardT = 0; levelSelX = -1; load(level);
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (repeat > 0 && isOk(k)) return true;
                idleT = 0;
                if (isOk(k)) { if (held >= 0) drop(); else pick(); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (repeat == 0 && sel > 0) selectPeg(sel - 1); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (repeat == 0 && sel < 2) selectPeg(sel + 1); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) return true;
                return false;
            }
            if (repeat > 0) return true;
            if (state == DEMO) {
                if (isOk(k)) { demoPaused = !demoPaused; sound(Sfx.CLICK); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (speedIdx > 0) { speedIdx--; sound(Sfx.MOVE); } else sound(Sfx.BUMP); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (speedIdx < SPEEDS.length - 1) { speedIdx++; sound(Sfx.MOVE); } else sound(Sfx.BUMP); return true; }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (isOk(k)) { ok(); return true; }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        int nl = Math.max(0, Math.min(unlocked, level + dx));
                        if (nl != level) { level = nl; load(level); sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    } else if (state == PAUSE) { menuSel = (menuSel + dx + 4) % 4; sound(Sfx.MOVE); }
                    return true;
                }
            }
            return false;
        }

        private void ok() {
            if (cardT < 0.25f) return;
            switch (state) {
                case TITLE: start(level); break;
                case PAUSE:
                    if (menuSel == 0) {
                        state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                    } else if (menuSel == 1) start(level);
                    else if (menuSel == 2) startDemo();
                    else { state = TITLE; cardT = 0; levelSelX = -1; load(level); sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (level + 1 < ringCounts.length) start(level + 1);
                    else start(level);
                    break;
                case DEMO_END: start(level); break;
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
            // 演示时动画跟着演示速度一起快慢
            float adt = state == DEMO ? (demoPaused ? 0 : dt * SPEEDS[speedIdx]) : dt;
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt;
                if (b.life <= 0) b.on = false;
            }
            movesPulse = Math.max(0, movesPulse - dt * 4);
            heldShake = Math.max(0, heldShake - dt * 2.5f);
            bearHop = Math.max(0, bearHop - dt * 2.2f);
            for (int p = 0; p < 3; p++) {
                pegShake[p] = Math.max(0, pegShake[p] - dt * 2.5f);
                boolean dim = baby && held >= 0 && !canDrop(p);
                pegDim[p] += ((dim ? 1 : 0) - pegDim[p]) * Math.min(1, dt * 10);
            }
            if (held >= 0) { liftT += adt; glideT += adt; }
            if (cursorX < 0) cursorX = PEG_X[sel];
            cursorX += (PEG_X[sel] - cursorX) * Math.min(1, dt * 14);
            boolean falling = false;
            for (Fall f : falls) {
                if (!f.on) continue;
                f.t += adt;
                if (f.t >= 0.42f) { f.on = false; if (state == PLAY || state == DEMO) sparkleSmall(f); }
                else falling = true;
            }
            for (int i = stack.size() - 1; i >= 0; i--) {
                Frame fr = stack.get(i);
                fr.appear = Math.min(1, fr.appear + dt / 0.3f);
                fr.x += (frameX(i) - fr.x) * Math.min(1, dt * 10);
            }
            for (int i = leaving.size() - 1; i >= 0; i--) {
                Frame fr = leaving.get(i);
                fr.leave += dt / 0.25f;
                if (fr.leave >= 1) leaving.remove(i);
            }

            if (state == PLAY) {
                idleT += dt;
                if (!falling && held < 0 && len[GOAL] == n) {
                    if (winDelay < 0) winDelay = 0.5f;
                    winDelay -= dt;
                    if (winDelay <= 0) { winDelay = -1; win(); }
                }
            } else if (state == DEMO) {
                updateDemo(adt);
            }
        }

        private void sparkleSmall(Fall f) {
            for (int i = 0; i < 4; i++) {
                Bit b = freeBit();
                if (b == null) return;
                b.on = true; b.x = PEG_X[f.peg] + (i < 2 ? -1 : 1) * ringW(f.ring) / 2; b.y = slotY(f.slot) + ringH() / 2 - 4;
                b.vx = (i < 2 ? -1 : 1) * (60 + random.nextFloat() * 80); b.vy = -120 - random.nextFloat() * 80;
                b.max = b.life = 0.35f; b.color = Color.argb(200, 255, 255, 255); b.star = false; b.size = 8;
            }
        }

        private void updateDemo(float adt) {
            if (demoIdx >= events.size()) {
                for (Fall f : falls) if (f.on) return;
                state = DEMO_END; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.WIN);
                return;
            }
            int[] ev = events.get(demoIdx);
            demoT += adt;
            if (ev[0] == PUSH) {
                if (demoSub == 0) {
                    Frame fr = new Frame(); fr.k = ev[1]; fr.from = ev[2]; fr.to = ev[3]; fr.appear = 0;
                    stack.add(fr); fr.x = frameX(stack.size() - 1);
                    demoSub = 1;
                    sound(Sfx.TICK);
                }
                if (demoT >= 0.3f) nextEvent();
            } else if (ev[0] == POP) {
                if (demoSub == 0) {
                    if (!stack.isEmpty()) { Frame fr = stack.remove(stack.size() - 1); fr.leave = 0; leaving.add(fr); }
                    demoSub = 1;
                }
                if (demoT >= 0.2f) nextEvent();
            } else {
                if (demoSub == 0) { sel = ev[2]; cursorX = PEG_X[sel]; pick(); demoSub = 1; }
                if (demoSub == 1 && demoT >= 0.34f) { selectPeg(ev[3]); demoSub = 2; }
                if (demoSub == 2 && demoT >= 0.72f) { drop(); demoSub = 3; }
                if (demoT >= 1.12f) nextEvent();
            }
        }

        private void nextEvent() { demoIdx++; demoSub = 0; demoT = 0; }

        private float frameX(int i) {
            float cw = Math.min(170, 1300f / Math.max(1, n));
            return W / 2 + (i - (stack.size() - 1) / 2f) * cw;
        }

        private Bit freeBit() { for (Bit q : bits) if (!q.on) return q; return null; }

        private void sparkle(float x, float y, int cnt, int color) {
            for (int i = 0; i < cnt; i++) {
                Bit b = freeBit();
                if (b == null) return;
                double a = -Math.PI * random.nextFloat();
                float sp = 200 + random.nextFloat() * 380;
                b.on = true; b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 2 == 0;
                b.size = 10 + random.nextFloat() * 10;
            }
        }

        // ------------------------------------------------------------ 宝宝提示（每个局面到终点的最少步数，BFS 出来）

        private int code() {
            int c = 0;
            for (int p = 0; p < 3; p++) for (int k = 0; k < len[p]; k++) c += p * pow3(peg[p][k]);
            if (held >= 0) c += heldFrom * pow3(held);   // 拿着的算放回原处
            return c;
        }

        private static int pow3(int e) { int r = 1; while (e-- > 0) r *= 3; return r; }

        private void buildDist() {
            int total = pow3(n);
            dist = new byte[total];
            Arrays.fill(dist, (byte) -1);
            int goal = 0;
            for (int r = 0; r < n; r++) goal += GOAL * pow3(r);
            ArrayDeque<Integer> q = new ArrayDeque<>();
            dist[goal] = 0; q.add(goal);
            int[] pos = new int[n];
            while (!q.isEmpty()) {
                int cur = q.poll();
                decode(cur, pos);
                for (int a = 0; a < 3; a++) {
                    int ta = topOf(pos, a);
                    if (ta < 0) continue;
                    for (int b = 0; b < 3; b++) {
                        if (a == b) continue;
                        int tb = topOf(pos, b);
                        if (tb >= 0 && tb < ta) continue;
                        int nx = cur + (b - a) * pow3(ta);
                        if (dist[nx] < 0) { dist[nx] = (byte) (dist[cur] + 1); q.add(nx); }
                    }
                }
            }
        }

        private void decode(int c, int[] pos) { for (int r = 0; r < n; r++) { pos[r] = c % 3; c /= 3; } }
        private static int topOf(int[] pos, int p) { for (int r = 0; r < pos.length; r++) if (pos[r] == p) return r; return -1; }

        /** 提示箭头该指哪根棒子：没拿东西就指该拿的，拿着就指该放的（拿错了就指回原处）。 */
        private int hintPeg() {
            if (dist == null) return -1;
            int cur = code();
            int[] pos = new int[n];
            decode(cur, pos);
            for (int a = 0; a < 3; a++) {
                int ta = topOf(pos, a);
                if (ta < 0) continue;
                for (int b = 0; b < 3; b++) {
                    if (a == b) continue;
                    int tb = topOf(pos, b);
                    if (tb >= 0 && tb < ta) continue;
                    int nx = cur + (b - a) * pow3(ta);
                    if (dist[nx] >= 0 && dist[nx] < dist[cur]) {
                        if (held < 0) return a;
                        return held == ta && heldFrom == a ? b : heldFrom;
                    }
                }
            }
            return -1;
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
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

        private float heldX() {
            float shake = heldShake > 0 ? (float) Math.sin(heldShake * 28) * 16 * heldShake : 0;
            if (glideT >= 0.3f) return PEG_X[sel] + shake;
            return glideX0 + (PEG_X[sel] - glideX0) * easeInOutCubic(glideT / 0.3f) + shake;
        }

        private float heldY() {
            float p = clamp(liftT / 0.28f);
            float y = liftY0 + (hoverY() - liftY0) * easeOutBack(p);
            if (glideT < 0.3f) y -= (float) Math.sin(glideT / 0.3f * Math.PI) * 40;   // 换棒子时划一道弧
            return y + (p >= 1 ? (float) Math.sin(time * 4) * 5 : 0);
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(255, 204, 188), Color.rgb(248, 187, 208), Color.rgb(206, 147, 216)}, null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 棉花糖云
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 460 + time * (10 + i * 4)) % 2000) - 200, cy = 110 + (i % 2) * 70;
                paint.setColor(Color.argb(150, 255, 255, 255));
                c.drawCircle(X(cx), Y(cy), 34 * s, paint);
                c.drawCircle(X(cx + 40), Y(cy - 16), 44 * s, paint);
                c.drawCircle(X(cx + 86), Y(cy), 34 * s, paint);
            }
            // 桌子
            paint.setColor(Color.rgb(161, 105, 77));
            rect.set(X(60), Y(BASE_Y + 26), X(W - 60), Y(BASE_Y + 70));
            c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            paint.setColor(Color.rgb(188, 130, 98));
            rect.set(X(60), Y(BASE_Y + 22), X(W - 60), Y(BASE_Y + 50));
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);

            for (int p = 0; p < 3; p++) drawPeg(c, p);
            for (int p = 0; p < 3; p++) {
                int a = (int) (255 - 150 * pegDim[p]);
                for (int k = 0; k < len[p]; k++) {
                    if (fallHides(p, k)) continue;
                    float hop = 0;
                    if (state == WIN && p == GOAL) {   // 过关：甜甜圈从下往上一个个跳一下
                        float q = (time - winAt - k * 0.08f) / 0.5f;
                        if (q > 0 && q < 1) hop = (float) Math.sin(q * Math.PI) * 40;
                    }
                    drawRing(c, PEG_X[p] + shakeOf(p), slotY(k) - hop, peg[p][k], a);
                }
            }
            for (Fall f : falls) {
                if (!f.on) continue;
                float q = clamp(f.t / 0.42f);
                float x = f.x0 + (PEG_X[f.peg] - f.x0) * easeOutCubic(clamp(q * 3));
                drawRing(c, x, f.y0 + (slotY(f.slot) - f.y0) * easeOutBounce(q), f.ring, 255);
            }
            if (held >= 0) drawRing(c, heldX(), heldY(), held, 255);
            if (state == PLAY || state == PAUSE || state == DEMO) drawCursor(c);
            drawBear(c);
            if (state == DEMO || state == DEMO_END) drawStack(c);
            for (Bit b : bits) {
                if (!b.on) continue;
                int a = (int) (((b.color >>> 24) & 0xFF) * clamp(b.life / b.max * 1.6f));
                if (b.star) {
                    text.setTextSize(b.size * 2.2f * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * 0.8f * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), b.size * 0.6f * s, paint);
                }
            }
            drawHud(c);
            if (state != PLAY && state != DEMO) drawCard(c);
        }

        private float shakeOf(int p) { return pegShake[p] > 0 ? (float) Math.sin(pegShake[p] * 26) * 10 * pegShake[p] : 0; }

        private boolean fallHides(int p, int k) {
            for (Fall f : falls) if (f.on && f.peg == p && f.slot == k) return true;
            return false;
        }

        private void drawPeg(Canvas c, int p) {
            float x = PEG_X[p] + shakeOf(p), top = pegTop();
            int a = (int) (255 - 150 * pegDim[p]);
            // 底座（每根棒子一种颜色，终点那根有星星）
            paint.setColor((PAD_DARK[p] & 0xFFFFFF) | (a << 24));
            rect.set(X(x - 180), Y(BASE_Y - 6), X(x + 180), Y(BASE_Y + 30));
            c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            paint.setColor((PAD[p] & 0xFFFFFF) | (a << 24));
            rect.set(X(x - 180), Y(BASE_Y - 10), X(x + 180), Y(BASE_Y + 20));
            c.drawRoundRect(rect, 15 * s, 15 * s, paint);
            // 糖果棒：白底红斜条纹
            c.save();
            rect.set(X(x - 12), Y(top), X(x + 12), Y(BASE_Y));
            paint.setColor(Color.argb(a, 255, 255, 255));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            c.clipRect(rect);
            paint.setColor(Color.argb(a, 239, 83, 80));
            paint.setStrokeWidth(9 * s);
            for (float yy = top - 30; yy < BASE_Y + 30; yy += 34) c.drawLine(X(x - 16), Y(yy + 16), X(x + 16), Y(yy - 16), paint);
            c.restore();
            paint.setColor(Color.argb(a, 255, 255, 255));
            c.drawCircle(X(x), Y(top), 16 * s, paint);
            paint.setColor((PAD_DARK[p] & 0xFFFFFF) | (a << 24));
            c.drawCircle(X(x), Y(top), 9 * s, paint);
            if (p == GOAL) {
                text.setTextSize(44 * s);
                text.setColor(Color.argb(a, 255, 193, 7));
                float bob = (float) Math.sin(time * 3) * 4;
                c.drawText("★", X(x + 140), Y(BASE_Y + 14 + bob), text);
                c.drawText("★", X(x - 140), Y(BASE_Y + 14 - bob), text);
            }
        }

        /** 甜甜圈侧面：面团 + 糖霜（带滴落）+ 彩色糖针。 */
        private void drawRing(Canvas c, float x, float cy, int r, int alpha) {
            float rw = ringW(r), rh = ringH() - 6, l = x - rw / 2, t = cy - rh / 2;
            int col = r % FROST.length;
            paint.setColor(Color.argb(alpha * 50 / 255, 0, 0, 0));
            rect.set(X(l + 6), Y(t + 6), X(l + rw + 6), Y(t + rh + 6));
            c.drawRoundRect(rect, rh / 2 * s, rh / 2 * s, paint);
            paint.setColor(Color.argb(alpha, 205, 140, 75));
            rect.set(X(l), Y(t), X(l + rw), Y(t + rh));
            c.drawRoundRect(rect, rh / 2 * s, rh / 2 * s, paint);
            paint.setColor(Color.argb(alpha, 230, 172, 104));
            rect.set(X(l + 4), Y(t + rh * 0.35f), X(l + rw - 4), Y(t + rh - 5));
            c.drawRoundRect(rect, rh / 3 * s, rh / 3 * s, paint);
            // 糖霜
            paint.setColor((FROST_DARK[col] & 0xFFFFFF) | (alpha << 24));
            rect.set(X(l + 2), Y(t), X(l + rw - 2), Y(t + rh * 0.62f));
            c.drawRoundRect(rect, rh / 2.4f * s, rh / 2.4f * s, paint);
            paint.setColor((FROST[col] & 0xFFFFFF) | (alpha << 24));
            rect.set(X(l + 3), Y(t), X(l + rw - 3), Y(t + rh * 0.55f));
            c.drawRoundRect(rect, rh / 2.4f * s, rh / 2.4f * s, paint);
            int drips = (int) (rw / 46);
            for (int i = 0; i < drips; i++) {
                float dx = l + rh * 0.5f + (rw - rh) * (i + 0.5f) / drips;
                float dl = (i * 7 + r * 3) % 3 == 0 ? rh * 0.3f : rh * 0.16f;
                rect.set(X(dx - 7), Y(t + rh * 0.35f), X(dx + 7), Y(t + rh * 0.55f + dl));
                c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            }
            // 糖针
            paint.setStrokeWidth(4.5f * s);
            paint.setStrokeCap(Paint.Cap.ROUND);
            int cnt = (int) (rw / 22);
            for (int i = 0; i < cnt; i++) {
                int sd = i * 37 + r * 11;
                float sx = l + rh * 0.45f + (rw - rh * 0.9f) * ((sd % 97) / 97f);
                float sy = t + rh * (0.12f + 0.3f * ((sd % 13) / 13f));
                float ang = (sd % 5) * 0.7f;
                float dx = (float) Math.cos(ang) * 5, dy = (float) Math.sin(ang) * 5;
                int sc = SPRINKLE[sd % SPRINKLE.length];
                if (col == 2 && sc == SPRINKLE[3]) sc = SPRINKLE[1];
                paint.setColor((sc & 0xFFFFFF) | (alpha << 24));
                c.drawLine(X(sx - dx), Y(sy - dy), X(sx + dx), Y(sy + dy), paint);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setColor(Color.argb(alpha * 120 / 255, 255, 255, 255));   // 高光
            rect.set(X(l + rh * 0.4f), Y(t + 4), X(l + rh * 0.4f + rw * 0.3f), Y(t + 10));
            c.drawRoundRect(rect, 3 * s, 3 * s, paint);
        }

        private void drawCursor(Canvas c) {
            // 宝宝提示：停一会儿出现黄色大箭头
            if (baby && state == PLAY && idleT > 4) {
                int hp = hintPeg();
                if (hp >= 0) drawHintArrow(c, hp, clamp((idleT - 4) / 0.4f));
            }
            if (held >= 0) return;
            float bob = Math.abs((float) Math.sin(time * 4)) * 14;
            float y = pegTop() - 40 - bob, x = cursorX;
            paint.setColor(Color.rgb(255, 255, 255));
            path.reset();
            path.moveTo(X(x), Y(y + 26));
            path.lineTo(X(x - 26), Y(y - 4));
            path.lineTo(X(x + 26), Y(y - 4));
            path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(236, 64, 122));
            path.reset();
            path.moveTo(X(x), Y(y + 18));
            path.lineTo(X(x - 16), Y(y));
            path.lineTo(X(x + 16), Y(y));
            path.close();
            c.drawPath(path, paint);
        }

        private void drawHintArrow(Canvas c, int p, float a) {
            float x = PEG_X[p], y = pegTop() - 120 - Math.abs((float) Math.sin(time * 4)) * 24;
            paint.setColor(Color.argb((int) (240 * a), 255, 213, 79));
            path.reset();
            path.moveTo(X(x), Y(y + 36));
            path.lineTo(X(x - 34), Y(y));
            path.lineTo(X(x - 13), Y(y));
            path.lineTo(X(x - 13), Y(y - 40));
            path.lineTo(X(x + 13), Y(y - 40));
            path.lineTo(X(x + 13), Y(y));
            path.lineTo(X(x + 34), Y(y));
            path.close();
            c.drawPath(path, paint);
        }

        private void drawBear(Canvas c) {
            float hop = (float) Math.sin((1 - bearHop) * Math.PI) * 30 * (bearHop > 0 ? 1 : 0);
            if (state == WIN || state == DEMO_END) hop = Math.abs((float) Math.sin(time * 6)) * 30;
            text.setTextSize(110 * s);
            text.setColor(Color.WHITE);
            c.drawText("🐻", X(118), Y(BASE_Y + 10 - hop), text);
        }

        /** 演示时上面那一排小卡片：每张代表一层递归「把 k 个从这根搬到那根」。 */
        private void drawStack(Canvas c) {
            float y = 190;
            for (Frame fr : leaving) drawFrame(c, fr, y, 1 - easeInCubic(clamp(fr.leave)), false);
            for (int i = 0; i < stack.size(); i++) drawFrame(c, stack.get(i), y, easeOutBack(stack.get(i).appear), i == stack.size() - 1);
        }

        private void drawFrame(Canvas c, Frame fr, float y, float k, boolean current) {
            if (k <= 0.01f) return;
            float cw = Math.min(150, 1300f / Math.max(1, n) - 14), ch = 116;
            c.save();
            c.scale(k, k, X(fr.x), Y(y));
            paint.setColor(current ? Color.argb(235, 255, 255, 255) : Color.argb(150, 255, 255, 255));
            rect.set(X(fr.x - cw / 2), Y(y - ch / 2), X(fr.x + cw / 2), Y(y + ch / 2));
            c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            if (current) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setColor(Color.rgb(236, 64, 122));
                c.drawRoundRect(rect, 20 * s, 20 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            // 上半：k 个小甜甜圈叠起来
            float bh = Math.min(12, 54f / fr.k), maxw = cw * 0.7f;
            for (int r = fr.k - 1, row = 0; r >= 0; r--, row++) {
                float bw = maxw * (0.35f + 0.65f * (fr.k == 1 ? 0 : r / (float) (fr.k - 1)) * (fr.k / (float) n));
                bw = Math.max(bw, maxw * 0.3f);
                paint.setColor(FROST[r % FROST.length]);
                rect.set(X(fr.x - bw / 2), Y(y - 6 - (row + 1) * bh), X(fr.x + bw / 2), Y(y - 6 - row * bh - 1.5f));
                c.drawRoundRect(rect, bh / 2 * s, bh / 2 * s, paint);
            }
            // 下半：从哪根 → 到哪根（用底座的颜色表示）
            float dy = y + 30;
            paint.setColor(PAD_DARK[fr.from]);
            c.drawCircle(X(fr.x - cw * 0.28f), Y(dy), 13 * s, paint);
            paint.setColor(PAD_DARK[fr.to]);
            c.drawCircle(X(fr.x + cw * 0.28f), Y(dy), 13 * s, paint);
            paint.setColor(Color.rgb(90, 70, 110));
            paint.setStrokeWidth(5 * s);
            c.drawLine(X(fr.x - cw * 0.12f), Y(dy), X(fr.x + cw * 0.1f), Y(dy), paint);
            path.reset();
            path.moveTo(X(fr.x + cw * 0.16f), Y(dy));
            path.lineTo(X(fr.x + cw * 0.06f), Y(dy - 9));
            path.lineTo(X(fr.x + cw * 0.06f), Y(dy + 9));
            path.close();
            c.drawPath(path, paint);
            c.restore();
        }

        // ------------------------------------------------------------ HUD 和卡片

        private float pw(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s + size * 1.4f; }

        /** 固定宽度胶囊：从 x 开始，文字靠左，数字变化时不晃。 */
        private void pill(Canvas c, float x, float cy, float width, String str, float size, int fg, float k) {
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, X(x + width / 2), Y(cy));
            paint.setColor(Color.argb(90, 80, 30, 80));
            rect.set(X(x), Y(cy - ph / 2), X(x + width), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(size * s);
            text.setColor(fg);
            c.drawText(str, X(x + size * 0.7f), Y(cy + size * 0.36f), text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float size = 36, cy = 52, x = 40;
            String a = "👣 " + moves, b = "🎯 " + minMoves();
            float wa = Math.max(pw("👣 8888", size), pw(a, size)), wb = Math.max(pw("🎯 888", size), pw(b, size));
            pill(c, x, cy, wa, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(movesPulse * Math.PI));
            pill(c, x + wa + 20, cy, wb, b, size, Color.rgb(255, 241, 118), 1);
            float right = W - 40;
            if (state == DEMO) {
                float sp = SPEEDS[speedIdx];
                String ds = (demoPaused ? "⏸ " : "🎬 ") + "◀ " + (sp < 1 ? "½" : String.valueOf((int) sp)) + "× ▶";
                float wd = Math.max(pw("🎬 ◀ 8× ▶", size), pw(ds, size));
                pill(c, right - wd, cy, wd, ds, size, Color.WHITE, 1);
                right -= wd + 20;
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, right - wbb, cy, wbb, bs, size, Color.rgb(255, 235, 238), 1);
            }
        }

        private void drawCard(Canvas c) {
            float t = clamp(cardT);
            paint.setColor(Color.argb((int) ((state == WIN || state == DEMO_END ? 80 : 130) * Math.min(1, t * 1.5f)), 40, 0, 40));
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
            float e = easeOutBack(t);
            float cw = 900, ch = 520, cx = W / 2, cy = 450;
            c.save();
            c.translate(0, (1 - e) * 110 * s);   // 从下面带一点回弹地弹上来
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(242, 92, 48, 96));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            float y = cy - ch / 2;
            String title, hint;
            switch (state) {
                case TITLE: title = "搬塔游戏"; hint = baby ? "OK 开始" : "◀ ▶ 选几个甜甜圈　OK 开始"; break;
                case PAUSE: title = "休息一下"; hint = "◀ ▶ 选择　OK 确定　返回 退出"; break;
                case DEMO_END: title = "看懂了吗？"; hint = "OK 自己试试　返回 选关"; break;
                default: title = "搬完啦！"; hint = level + 1 < ringCounts.length ? "OK 下一关" : "OK 再来一次"; break;
            }
            text.setColor(Color.rgb(255, 241, 118));
            text.setTextSize(72 * s);
            c.drawText(title, X(cx), Y(y + 100), text);

            if (state == TITLE) {
                drawMiniRule(c, cx, y + 175);
                int cnt = ringCounts.length;
                float tw = 120, th = 120, gap = 20, gx0 = cx - (cnt * tw + (cnt - 1) * gap) / 2;
                float stx = gx0 + level * (tw + gap), ty = y + 250;
                if (levelSelX < 0) levelSelX = stx;
                levelSelX += (stx - levelSelX) * 0.25f;   // 选框缓动滑过去
                paint.setColor(Color.WHITE);
                rect.set(X(levelSelX - 6), Y(ty - 6), X(levelSelX + tw + 6), Y(ty + th + 6));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                for (int i = 0; i < cnt; i++) {
                    float tx = gx0 + i * (tw + gap);
                    boolean open = i <= unlocked, sl = i == level;
                    paint.setColor(sl ? Color.rgb(255, 241, 118) : open ? Color.argb(70, 255, 255, 255) : Color.argb(28, 255, 255, 255));
                    rect.set(X(tx), Y(ty), X(tx + tw), Y(ty + th));
                    c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                    if (open) {
                        int rc = ringCounts[i];
                        for (int r = 0; r < rc; r++) {   // 小塔：几层就是几个甜甜圈
                            float bw = 30 + 60f * (rc - 1 - r) / 6f, bh = 9;
                            paint.setColor(FROST[(rc - 1 - r) % FROST.length]);
                            rect.set(X(tx + tw / 2 - bw / 2), Y(ty + 78 - r * (bh + 1)), X(tx + tw / 2 + bw / 2), Y(ty + 78 - r * (bh + 1) + bh));
                            c.drawRoundRect(rect, 4 * s, 4 * s, paint);
                        }
                        int st = prefs.getInt("stars" + suf + rc, 0);
                        text.setTextSize(22 * s);
                        text.setColor(sl ? Color.rgb(173, 20, 87) : Color.rgb(255, 241, 118));
                        c.drawText(st == 3 ? "★★★" : st == 2 ? "★★☆" : st == 1 ? "★☆☆" : String.valueOf(rc), X(tx + tw / 2), Y(ty + 110), text);
                    } else {
                        text.setTextSize(44 * s);
                        c.drawText("🔒", X(tx + tw / 2), Y(ty + 76), text);
                    }
                }
            } else if (state == PAUSE) {
                String[] items = {"▶ 继续", "↻ 重来", "🎬 演示", "☰ 选关"};
                float iw = 190, ih = 84, iy = y + 190;
                float mtx = cx + (menuSel - 1.5f) * (iw + 16);
                if (menuSelX < 0) menuSelX = mtx;
                menuSelX += (mtx - menuSelX) * 0.25f;   // 高亮缓动滑过去
                for (int i = 0; i < 4; i++) {
                    float ix = cx + (i - 1.5f) * (iw + 16);
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(X(ix - iw / 2), Y(iy), X(ix + iw / 2), Y(iy + ih));
                    c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                }
                paint.setColor(Color.rgb(255, 241, 118));
                rect.set(X(menuSelX - iw / 2), Y(iy), X(menuSelX + iw / 2), Y(iy + ih));
                c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                for (int i = 0; i < 4; i++) {
                    float ix = cx + (i - 1.5f) * (iw + 16);
                    text.setColor(i == menuSel ? Color.rgb(92, 48, 96) : Color.WHITE);
                    text.setTextSize(34 * s);
                    c.drawText(items[i], X(ix), Y(iy + ih * 0.63f), text);
                }
                text.setTextSize(32 * s);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("👣 " + moves + "　🎯 " + minMoves(), X(cx), Y(y + 350), text);
            } else if (state == WIN) {
                for (int i = 0; i < 3; i++) {   // 星星一颗一颗弹出来
                    float sp = (time - winAt - 0.3f - i * 0.2f) / 0.35f;
                    if (sp <= 0) continue;
                    float sk = easeOutBack(clamp(sp));
                    float sx = cx + (i - 1) * 120, sy = y + 260;
                    c.save();
                    c.scale(sk, sk, X(sx), Y(sy - 30));
                    text.setTextSize(110 * s);
                    text.setColor(i < stars ? Color.rgb(255, 213, 79) : Color.argb(90, 255, 255, 255));
                    c.drawText("★", X(sx), Y(sy + 10), text);
                    c.restore();
                }
                text.setColor(Color.argb(230, 255, 255, 255));
                text.setTextSize(40 * s);
                c.drawText("👣 " + moves + "　🎯 " + minMoves() + (newBest ? "　新纪录！" : ""), X(cx), Y(y + 350), text);
            } else {
                text.setColor(Color.argb(230, 255, 255, 255));
                text.setTextSize(40 * s);
                c.drawText("🎬 " + minMoves() + " 步搬完", X(cx), Y(y + 260), text);
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐 " + (musicOn ? "开" : "关") + "　　▼ 音效 " + (soundOn ? "开" : "关"), X(cx), Y(y + 430), text);
            text.setColor(Color.WHITE);
            text.setTextSize(38 * s);
            c.drawText(hint, X(cx), Y(y + 488), text);
            c.restore();
        }

        /** 开始卡片上的规则图：小的可以放在大的上面 ✔，大的不能压小的 ✘。 */
        private void drawMiniRule(Canvas c, float cx, float y) {
            for (int side = 0; side < 2; side++) {
                float x = cx + (side == 0 ? -150 : 150);
                int lower = side == 0 ? 1 : 0, upper = side == 0 ? 0 : 1;
                float wl = lower == 1 ? 110 : 64, wu = upper == 1 ? 110 : 64;
                paint.setColor(FROST[lower == 1 ? 0 : 1]);
                rect.set(X(x - wl / 2), Y(y), X(x + wl / 2), Y(y + 22));
                c.drawRoundRect(rect, 11 * s, 11 * s, paint);
                float bob = side == 1 ? (float) Math.sin(time * 8) * 6 : 0;
                paint.setColor(FROST[upper == 1 ? 0 : 1]);
                rect.set(X(x - wu / 2 + bob), Y(y - 26), X(x + wu / 2 + bob), Y(y - 4));
                c.drawRoundRect(rect, 11 * s, 11 * s, paint);
                text.setTextSize(44 * s);
                text.setColor(side == 0 ? Color.rgb(165, 214, 167) : Color.rgb(239, 154, 154));
                c.drawText(side == 0 ? "✔" : "✘", X(x + 95), Y(y + 10), text);
            }
        }
    }
}
