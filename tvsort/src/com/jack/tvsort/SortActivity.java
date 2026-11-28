package com.jack.tvsort;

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
 * 颜色排排队：玻璃试管里装着彩色小球。◀ ▶ 选试管，OK 拿起最上面连在一起的同色球，再选一根试管按 OK 放下：
 * 只能放到空试管，或者最上面颜色一样、还有空位的试管。每根试管都只剩一种颜色就过关。
 * ▼ 到下面的工具栏：↶ 撤销一步、➕ 加一根空试管（每关一次）。手柄 X 撤销、Y 加试管。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：每管 3 个球、颜色少，放不下的试管变暗，停一会儿会有箭头提示下一步。
 */
public class SortActivity extends Activity {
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
        private static final float W = 1600, H = 900, BOTTOM = 772, TOOL_Y = 842;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, WIN = 3;
        private static final int LEVELS = 20;
        private static final int[] NORMAL_COLORS = {2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 8, 9, 9, 9, 10, 10, 10};
        private static final int[] BALL = {
                Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 235, 59), Color.rgb(102, 187, 106),
                Color.rgb(41, 182, 246), Color.rgb(57, 73, 171), Color.rgb(171, 71, 188), Color.rgb(240, 98, 146),
                Color.rgb(141, 110, 99), Color.rgb(236, 239, 241)};
        private static final int[] BALL_DARK = {
                Color.rgb(183, 28, 28), Color.rgb(230, 81, 0), Color.rgb(249, 168, 37), Color.rgb(46, 125, 50),
                Color.rgb(2, 119, 189), Color.rgb(26, 35, 126), Color.rgb(106, 27, 154), Color.rgb(173, 20, 87),
                Color.rgb(78, 52, 46), Color.rgb(144, 164, 174)};

        /** 一个在空中飞的小球：先往上抬，再横着飞（带弧线），最后落进试管里弹两下。 */
        static final class Flight {
            boolean on; int tube, slot, color; float x0, y0, t, delay, up, across, down;
        }
        static final class Bit { boolean on; float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { boolean on; float x, y, age, life, size; String s; int color; }

        private final boolean baby = KidCare.baby();
        private final String suf = baby ? "_baby" : "";
        private final int cap = baby ? 3 : 4;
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

        private SortLogic g;
        private int state = TITLE, level, unlocked, par, moves, stars, menuSel;
        private boolean usedExtra;
        private final ArrayList<int[]> undo = new ArrayList<>();   // {from, to, count}
        private int sel, row, tool;               // row 0 = 试管，1 = 工具栏
        private int heldFrom = -1, heldCount;
        private float liftT, hoverX;
        private final Flight[] flights = new Flight[24];
        private final Bit[] bits = new Bit[220];
        private final Pop[] pops = new Pop[16];
        private final float[] tubeX = new float[SortLogic.MAX_TUBES], tubeShake = new float[SortLogic.MAX_TUBES],
                tubeJoy = new float[SortLogic.MAX_TUBES], tubeDim = new float[SortLogic.MAX_TUBES],
                tubeAppear = new float[SortLogic.MAX_TUBES], celebrateAt = new float[SortLogic.MAX_TUBES];
        private float time, cardT, idleT, winDelay = -1, dCur = 80, selX = -1, toolSel, movesPulse, toolShake, levelSelX = -1, menuSelX = -1;
        private int[] hint;
        private String hintKey;
        private boolean stuck;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("sort", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(LEVELS - 1, prefs.getInt("unlocked" + suf, 0));
            level = Math.min(unlocked, prefs.getInt("level" + suf, 0));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < flights.length; i++) flights[i] = new Flight();
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            for (int i = 0; i < pops.length; i++) pops[i] = new Pop();
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 关卡

        private int colorsFor(int lv) { return baby ? Math.min(4, 2 + lv / 4) : NORMAL_COLORS[lv]; }

        private void load(int lv) {
            int colors = colorsFor(lv), empties = lv < 3 ? 1 : 2;
            int[] out = new int[1];
            g = SortLogic.generate(colors, empties, cap, lv * 1000003L + (baby ? 7 : 0), out);
            par = out[0];
            moves = 0; usedExtra = false; undo.clear();
            heldFrom = -1; heldCount = 0; sel = 0; row = 0; tool = 0;
            winDelay = -1; hint = null; hintKey = null; idleT = 0; stuck = false;
            for (Flight f : flights) f.on = false;
            for (int i = 0; i < SortLogic.MAX_TUBES; i++) {
                tubeShake[i] = 0; tubeJoy[i] = 0; tubeDim[i] = 0; tubeAppear[i] = 1; celebrateAt[i] = -1;
                tubeX[i] = targetX(i);
            }
            dCur = targetD();
            selX = -1;
        }

        private void start(int lv) {
            level = lv;
            load(lv);
            state = PLAY;
            prefs.edit().putInt("level" + suf, lv).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private float spacing() { return Math.min(180, 1480f / g.n); }
        private float targetX(int i) { return W / 2 + (i - (g.n - 1) / 2f) * spacing(); }
        private float targetD() { return Math.min(84, spacing() * 0.7f); }
        private float slotY(int k) { return BOTTOM - 14 - dCur / 2 - k * (dCur + 4); }
        private float tubeTop() { return BOTTOM - (cap * (dCur + 4) + 26); }
        private float hoverY(int m) { return tubeTop() - 36 - dCur / 2 - m * (dCur + 2); }

        // ------------------------------------------------------------ 操作

        private void pick() {
            if (g.len[sel] == 0 || g.complete(sel)) { tubeShake[sel] = 1; sound(Sfx.BUMP); return; }
            for (Flight f : flights) if (f.on && f.tube == sel) f.on = false;   // 还在落的球直接到位
            heldFrom = sel; heldCount = g.run(sel); liftT = 0; hoverX = tubeX[sel];
            sound(Sfx.LIFT);
        }

        private void drop() {
            if (sel == heldFrom) {   // 放回原来的试管
                for (int m = 0; m < heldCount; m++) fly(heldFrom, g.len[heldFrom] - heldCount + m, hoverX, hoverY(m), 0);
                heldFrom = -1; heldCount = 0;
                sound(Sfx.DROP);
                return;
            }
            if (!g.canMove(heldFrom, sel)) { tubeShake[sel] = 1; sound(Sfx.BUMP); return; }
            int from = heldFrom, to = sel, before = g.len[to], hc = heldCount;
            int k = g.move(from, to);
            // 最上面的 k 个球飞过去：最顶上那个先落、落在最底下
            float total = 0;
            for (int q = 0; q < k; q++) {
                int m = hc - 1 - q;
                total = Math.max(total, fly(to, before + q, hoverX, hoverY(m), q * 0.07f));
            }
            for (int m = 0; m < hc - k; m++) fly(from, g.len[from] - (hc - k) + m, hoverX, hoverY(m), 0.05f);   // 放不下的回去
            heldFrom = -1; heldCount = 0;
            undo.add(new int[]{from, to, k});
            moves++; movesPulse = 1;
            if (g.complete(to)) celebrateAt[to] = time + total;
            sound(Sfx.DROP);
            afterChange();
        }

        private void doUndo() {
            if (heldCount > 0) { int s0 = sel; sel = heldFrom; drop(); sel = s0; return; }
            if (undo.isEmpty()) { toolShake = 1; sound(Sfx.BUMP); return; }
            int[] u = undo.remove(undo.size() - 1);
            int from = u[0], to = u[1], k = u[2];
            int startLen = g.len[to];
            g.unmove(from, to, k);
            for (int q = 0; q < k; q++) {
                int srcSlot = startLen - 1 - q;
                for (Flight f : flights) if (f.on && f.tube == to && f.slot == srcSlot) f.on = false;
                fly(from, g.len[from] - k + q, tubeX[to], slotY(srcSlot), q * 0.07f);
            }
            celebrateAt[to] = -1;
            moves = Math.max(0, moves - 1); movesPulse = 1;
            sound(Sfx.UNDO);
            afterChange();
        }

        private void addTube() {
            if (heldCount > 0) { int s0 = sel; sel = heldFrom; drop(); sel = s0; }
            if (usedExtra || g.n >= SortLogic.MAX_TUBES) { toolShake = 1; sound(Sfx.BUMP); return; }
            usedExtra = true;
            g.len[g.n] = 0;
            g.n++;
            tubeAppear[g.n - 1] = 0;
            tubeX[g.n - 1] = targetX(g.n - 1);
            sound(Sfx.MAGIC);
            sparkle(targetX(g.n - 1), BOTTOM - 150, 18, Color.rgb(255, 241, 118));
            afterChange();
        }

        private void afterChange() {
            idleT = 0; hint = null; hintKey = null;
            stuck = !g.solved() && !g.anyMove();
        }

        /** 让一个球飞到 (tube, slot)，返回落地要多少秒。 */
        private float fly(int tube, int slot, float x0, float y0, float delay) {
            Flight f = null;
            for (Flight q : flights) if (!q.on) { f = q; break; }
            if (f == null) return 0;
            f.on = true; f.tube = tube; f.slot = slot; f.color = g.t[tube][slot];
            f.x0 = x0; f.y0 = y0; f.t = 0; f.delay = delay;
            float hy = hoverY(0);
            f.up = y0 > hy + 4 ? 0.16f : 0;
            f.across = Math.abs(targetX(tube) - x0) < 4 ? 0 : 0.18f + Math.min(0.2f, Math.abs(targetX(tube) - x0) / 4000f);
            f.down = 0.42f;
            return delay + f.up + f.across + f.down;
        }

        private void win() {
            state = WIN; cardT = 0; winAt = time;
            stars = 3;
            if (usedExtra) stars--;
            if (moves > par) stars--;
            stars = Math.max(1, stars);
            SharedPreferences.Editor e = prefs.edit();
            if (stars > prefs.getInt("stars" + suf + level, 0)) e.putInt("stars" + suf + level, stars);
            if (level + 1 > unlocked && level + 1 < LEVELS) { unlocked = level + 1; e.putInt("unlocked" + suf, unlocked); }
            e.apply();
            if (music != null) music.pause();
            sound(Sfx.WIN);
            for (int i = 0; i < 5; i++) sparkle(200 + i * 300, 300, 14, BALL[i * 2]);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; menuSel = 0; menuSelX = -1; }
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
            if (state == WIN) { state = TITLE; cardT = 0; levelSelX = -1; load(level); return false; }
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
                if (k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_DEL) { if (repeat == 0) doUndo(); return true; }
                if (k == KeyEvent.KEYCODE_BUTTON_Y) { if (repeat == 0) addTube(); return true; }
                if (isOk(k)) {
                    if (row == 1) { if (tool == 0) doUndo(); else addTube(); }
                    else if (heldCount > 0) drop();
                    else pick();
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                        if (row == 0) { if (sel > 0) { sel--; sound(Sfx.MOVE); } }
                        else if (tool > 0) { tool--; sound(Sfx.MOVE); }
                        return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        if (row == 0) { if (sel < g.n - 1) { sel++; sound(Sfx.MOVE); } }
                        else if (tool < 1) { tool++; sound(Sfx.MOVE); }
                        return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        if (repeat == 0 && row == 0) { row = 1; sound(Sfx.MOVE); }
                        return true;
                    case KeyEvent.KEYCODE_DPAD_UP:
                        if (repeat == 0 && row == 1) { row = 0; sound(Sfx.MOVE); }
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
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        int nl = Math.max(0, Math.min(unlocked, level + dx));
                        if (nl != level) { level = nl; load(level); sound(Sfx.MOVE); } else sound(Sfx.BUMP);
                    } else if (state == PAUSE) { menuSel = (menuSel + dx + 3) % 3; sound(Sfx.MOVE); }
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
                    else { state = TITLE; cardT = 0; levelSelX = -1; load(level); sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (level + 1 < LEVELS) start(level + 1);
                    else { state = TITLE; cardT = 0; levelSelX = -1; sound(Sfx.CLICK); }
                    break;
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
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt;
                if (b.life <= 0) b.on = false;
            }
            for (Pop p : pops) { if (p.on) { p.age += dt; if (p.age >= p.life) p.on = false; } }
            movesPulse = Math.max(0, movesPulse - dt * 4);
            toolShake = Math.max(0, toolShake - dt * 2.5f);
            toolSel += ((row == 1 ? 1 : 0) - toolSel) * Math.min(1, dt * 12);
            float td = targetD();
            dCur += (td - dCur) * Math.min(1, dt * 8);
            for (int i = 0; i < g.n; i++) {
                tubeX[i] += (targetX(i) - tubeX[i]) * Math.min(1, dt * 9);
                tubeShake[i] = Math.max(0, tubeShake[i] - dt * 2.5f);
                tubeJoy[i] = Math.max(0, tubeJoy[i] - dt * 1.2f);
                tubeAppear[i] = Math.min(1, tubeAppear[i] + dt / 0.45f);
                boolean dim = baby && heldCount > 0 && i != heldFrom && !g.canMove(heldFrom, i);
                tubeDim[i] += ((dim ? 1 : 0) - tubeDim[i]) * Math.min(1, dt * 10);
                if (celebrateAt[i] >= 0 && time >= celebrateAt[i]) {
                    celebrateAt[i] = -1;
                    if (g.complete(i)) {
                        tubeJoy[i] = 1;
                        int col = g.t[i][0];
                        sparkle(tubeX[i], tubeTop() + 20, 16, BALL[col]);
                        sparkle(tubeX[i], tubeTop() + 20, 8, Color.rgb(255, 241, 118));
                        pop(tubeX[i], tubeTop() - 30, "⭐", Color.WHITE, 60);
                        sound(Sfx.DONE);
                    }
                }
            }
            if (heldCount > 0) {
                liftT += dt;
                hoverX += (tubeX[sel] - hoverX) * Math.min(1, dt * 14);   // 拿着的球缓动跟到选中的试管上
            }
            boolean flying = false;
            for (Flight f : flights) {
                if (!f.on) continue;
                f.t += dt;
                if (f.t >= f.delay + f.up + f.across + f.down) f.on = false; else flying = true;
            }
            if (selX < 0) selX = tubeX[sel];
            selX += (tubeX[Math.min(sel, g.n - 1)] - selX) * Math.min(1, dt * 14);

            if (state == PLAY) {
                idleT += dt;
                if (!flying && heldCount == 0 && g.solved()) {
                    if (winDelay < 0) winDelay = 0.9f;
                    winDelay -= dt;
                    if (winDelay <= 0) { winDelay = -1; win(); }
                }
                // 宝宝模式：停 3 秒还没动，就算一下提示
                if (baby && idleT > 3 && hint == null && !g.solved()) {
                    String key = g.key();
                    if (!key.equals(hintKey)) {
                        hintKey = key;
                        ArrayList<int[]> p = SortLogic.solve(g, 6000);
                        hint = p != null && !p.isEmpty() ? p.get(0) : new int[]{-1, -1};
                    }
                }
            }
        }

        private void sparkle(float x, float y, int n, int color) {
            for (int i = 0; i < n; i++) {
                Bit b = null;
                for (Bit q : bits) if (!q.on) { b = q; break; }
                if (b == null) return;
                double a = -Math.PI * random.nextFloat();
                float sp = 200 + random.nextFloat() * 380;
                b.on = true; b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 2 == 0;
                b.size = 10 + random.nextFloat() * 10;
            }
        }

        private void pop(float x, float y, String str, int color, float size) {
            for (Pop p : pops) if (!p.on) { p.on = true; p.x = x; p.y = y; p.s = str; p.color = color; p.size = size; p.age = 0; p.life = 1f; return; }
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
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(64, 52, 120), Color.rgb(96, 74, 150), Color.rgb(140, 96, 160)}, null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 慢慢往上飘的泡泡
            for (int i = 0; i < 14; i++) {
                float bx = (i * 293 + 60) % 1600, by = 900 - ((time * (12 + i % 4 * 6) + i * 157) % 1000);
                paint.setColor(Color.argb(26, 255, 255, 255));
                c.drawCircle(X(bx + (float) Math.sin(time + i) * 14), Y(by), (14 + i % 5 * 8) * s, paint);
            }
            // 架子
            paint.setColor(Color.argb(70, 30, 20, 60));
            rect.set(X(40), Y(BOTTOM + 2), X(W - 40), Y(BOTTOM + 22));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);

            for (int i = 0; i < g.n; i++) drawTube(c, i);
            if (state == PLAY || state == PAUSE) drawCursor(c);
            for (Flight f : flights) if (f.on) drawFlight(c, f);
            if (heldCount > 0) drawHeld(c);
            drawHint(c);
            drawTools(c);
            for (Bit b : bits) {
                if (!b.on) continue;
                int a = (int) (255 * clamp(b.life / b.max * 1.6f));
                if (b.star) {
                    text.setTextSize(b.size * 2.2f * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * 0.8f * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), b.size * 0.6f * s, paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                if (!p.on) continue;
                float t = p.age / p.life, k = easeOutBack(clamp(p.age / 0.25f));
                float y = p.y - 80 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c);
            if (state != PLAY) drawCard(c);
        }

        private boolean slotHidden(int tube, int slot) {
            for (Flight f : flights) if (f.on && f.tube == tube && f.slot == slot) return true;
            return heldCount > 0 && tube == heldFrom && slot >= g.len[tube] - heldCount;
        }

        private void drawTube(Canvas c, int i) {
            float x = tubeX[i], top = tubeTop(), hw = dCur / 2 + 9;
            float shake = tubeShake[i] > 0 ? (float) Math.sin(tubeShake[i] * 26) * 12 * tubeShake[i] : 0;
            float ap = easeOutBack(tubeAppear[i]);
            float joy = tubeJoy[i] > 0 ? (float) Math.sin((1 - tubeJoy[i]) * Math.PI * 3) * tubeJoy[i] * 0.06f : 0;   // 装满：弹一弹
            c.save();
            c.translate(X(shake), 0);
            c.scale(ap * (1 + joy), ap * (1 - joy), X(x), Y(BOTTOM));
            int dimA = (int) (255 - 150 * tubeDim[i]);
            // 装满同色：后面一圈光
            if (g.complete(i) && celebrateAt[i] < 0) {
                int col = BALL[g.t[i][0]];
                float gl = 0.5f + 0.5f * (float) Math.sin(time * 3 + i);
                paint.setColor((col & 0x00FFFFFF) | ((int) (40 + 40 * gl) << 24));
                rect.set(X(x - hw - 16), Y(top - 16), X(x + hw + 16), Y(BOTTOM + 14));
                c.drawRoundRect(rect, (hw + 16) * s, (hw + 16) * s, paint);
            }
            // 玻璃（后面）
            tubePath(x, top, hw);
            paint.setColor(Color.argb(dimA * 46 / 255, 255, 255, 255));
            c.drawPath(path, paint);
            // 球
            for (int k = 0; k < g.len[i]; k++) {
                if (slotHidden(i, k)) continue;
                drawBall(c, x, slotY(k), dCur, g.t[i][k], dimA);
            }
            // 玻璃（前面）：边框 + 高光
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(dimA * 200 / 255, 255, 255, 255));
            c.drawPath(path, paint);
            paint.setStrokeWidth(7 * s);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Color.argb(dimA * 90 / 255, 255, 255, 255));
            c.drawLine(X(x - hw + 10), Y(top + 24), X(x - hw + 10), Y(BOTTOM - hw - 6), paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(dimA * 220 / 255, 255, 255, 255));   // 管口
            rect.set(X(x - hw - 9), Y(top - 6), X(x + hw + 9), Y(top + 8));
            c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            c.restore();
        }

        private void tubePath(float x, float top, float hw) {
            path.reset();
            path.moveTo(X(x - hw), Y(top));
            path.lineTo(X(x - hw), Y(BOTTOM - hw));
            rect.set(X(x - hw), Y(BOTTOM - hw * 2), X(x + hw), Y(BOTTOM));
            path.arcTo(rect, 180, -180);
            path.lineTo(X(x + hw), Y(top));
            path.close();
        }

        private void drawBall(Canvas c, float x, float y, float d, int col, int alpha) {
            float r = d / 2;
            paint.setColor((BALL_DARK[col] & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setColor((BALL[col] & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(X(x - r * 0.08f), Y(y - r * 0.1f), r * 0.86f * s, paint);
            paint.setColor(Color.argb(alpha * 170 / 255, 255, 255, 255));
            c.drawCircle(X(x - r * 0.34f), Y(y - r * 0.36f), r * 0.22f * s, paint);
            c.drawCircle(X(x - r * 0.08f), Y(y - r * 0.52f), r * 0.09f * s, paint);
        }

        private void drawFlight(Canvas c, Flight f) {
            float t = f.t - f.delay;
            float x1 = tubeX[f.tube], y1 = slotY(f.slot), hy = hoverY(0);
            float x, y;
            if (t <= 0) { x = f.x0; y = f.y0; }
            else if (t < f.up) { x = f.x0; y = f.y0 + (hy - f.y0) * easeOutCubic(t / f.up); }
            else if (t < f.up + f.across) {
                float p = easeInOutCubic((t - f.up) / f.across);
                float sy = f.up > 0 ? hy : f.y0;
                x = f.x0 + (x1 - f.x0) * p;
                y = sy + (hy - sy) * p - (float) Math.sin(p * Math.PI) * 50;   // 横着飞的时候带一点弧
            } else {
                float p = clamp((t - f.up - f.across) / f.down);
                float sy = f.up > 0 || f.across > 0 ? hy : f.y0;
                x = x1;
                y = sy + (y1 - sy) * easeOutBounce(p);   // 落进去弹两下
            }
            drawBall(c, x, y, dCur, f.color, 255);
        }

        private void drawHeld(Canvas c) {
            for (int m = 0; m < heldCount; m++) {
                int slot = g.len[heldFrom] - heldCount + m;
                float sx = tubeX[heldFrom], sy = slotY(slot);
                float p = clamp((liftT - (heldCount - 1 - m) * 0.04f) / 0.26f);   // 最上面的先抬
                float ey = hoverY(m) + (float) Math.sin(time * 4 + m * 0.6f) * 4;   // 拿着时轻轻浮动
                float x = sx + (hoverX - sx) * easeOutCubic(p);
                float y = sy + (ey - sy) * easeOutBack(p);
                drawBall(c, x, y, dCur, g.t[heldFrom][slot], 255);
            }
        }

        private void drawCursor(Canvas c) {
            float y = BOTTOM + 34, k = 1 - toolSel;
            if (k < 0.02f) return;
            float bob = (float) Math.sin(time * 5) * 5;
            paint.setColor(Color.argb((int) (255 * k), 255, 213, 79));
            path.reset();
            path.moveTo(X(selX), Y(y - 18 + bob));
            path.lineTo(X(selX - 22), Y(y + 10 + bob));
            path.lineTo(X(selX + 22), Y(y + 10 + bob));
            path.close();
            c.drawPath(path, paint);
            // 选中试管：一圈淡黄的光
            float hw = dCur / 2 + 9, top = tubeTop();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb((int) ((120 + 70 * Math.sin(time * 6)) * k), 255, 235, 59));
            rect.set(X(selX - hw - 14), Y(top - 18), X(selX + hw + 14), Y(BOTTOM + 12));
            c.drawRoundRect(rect, (hw + 14) * s, (hw + 14) * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawHint(Canvas c) {
            if (!baby || state != PLAY || hint == null || idleT <= 3) return;
            int target;
            if (hint[0] < 0) target = -1;
            else if (heldCount > 0) target = heldFrom == hint[0] ? hint[1] : heldFrom;
            else target = hint[0];
            if (target < 0 || target >= g.n) return;
            float a = clamp((idleT - 3) / 0.4f);
            float x = tubeX[target], y = (heldCount > 0 && target == sel ? hoverY(heldCount - 1) - dCur / 2 - 30 : tubeTop() - 40)
                    - Math.abs((float) Math.sin(time * 4)) * 26;
            paint.setColor(Color.argb((int) (230 * a), 255, 241, 118));
            path.reset();
            path.moveTo(X(x), Y(y + 30));
            path.lineTo(X(x - 30), Y(y - 4));
            path.lineTo(X(x - 12), Y(y - 4));
            path.lineTo(X(x - 12), Y(y - 40));
            path.lineTo(X(x + 12), Y(y - 40));
            path.lineTo(X(x + 12), Y(y - 4));
            path.lineTo(X(x + 30), Y(y - 4));
            path.close();
            c.drawPath(path, paint);
        }

        private void drawTools(Canvas c) {
            if (state == TITLE) return;
            float shake = toolShake > 0 ? (float) Math.sin(toolShake * 30) * 10 * toolShake : 0;
            for (int i = 0; i < 2; i++) {
                float x = W / 2 + (i == 0 ? -90 : 90), y = TOOL_Y;
                boolean on = row == 1 && tool == i;
                boolean disabled = i == 1 && usedExtra;
                boolean pulse = stuck && !disabled;   // 没路可走了：两个按钮一闪一闪
                float k = 1 + (on ? 0.18f * toolSel : 0) + (pulse ? 0.08f * (float) Math.sin(time * 7) : 0);
                if (on) shakeX = shake; else shakeX = 0;
                c.save();
                c.translate(X(shakeX), 0);
                c.scale(k, k, X(x), Y(y));
                paint.setColor(on ? Color.rgb(255, 213, 79) : Color.argb(disabled ? 50 : 90, 255, 255, 255));
                c.drawCircle(X(x), Y(y), 40 * s, paint);
                int ic = on ? Color.rgb(60, 40, 100) : Color.argb(disabled ? 90 : 240, 255, 255, 255);
                if (i == 0) drawUndoIcon(c, x, y, ic); else drawAddIcon(c, x, y, ic);
                c.restore();
            }
        }

        private float shakeX;

        private void drawUndoIcon(Canvas c, float x, float y, int col) {
            paint.setColor(col);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8 * s);
            paint.setStrokeCap(Paint.Cap.ROUND);
            rect.set(X(x - 18), Y(y - 16), X(x + 18), Y(y + 20));
            c.drawArc(rect, 200, 250, false, paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            path.reset();
            path.moveTo(X(x - 30), Y(y - 6));
            path.lineTo(X(x - 8), Y(y - 4));
            path.lineTo(X(x - 22), Y(y + 14));
            path.close();
            c.drawPath(path, paint);
        }

        private void drawAddIcon(Canvas c, float x, float y, int col) {
            paint.setColor(col);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            rect.set(X(x - 20), Y(y - 24), X(x - 2), Y(y + 24));
            c.drawRoundRect(rect, 9 * s, 9 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            rect.set(X(x + 4), Y(y - 4), X(x + 28), Y(y + 4));
            c.drawRect(rect, paint);
            rect.set(X(x + 12), Y(y - 12), X(x + 20), Y(y + 12));
            c.drawRect(rect, paint);
        }

        // ------------------------------------------------------------ HUD 和卡片

        private float pw(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s + size * 1.4f; }

        /** 固定宽度胶囊：左上角在 (x, cy - h/2)，文字靠左，数字变化时不晃。 */
        private void pill(Canvas c, float x, float cy, float width, String str, float size, int fg, float k) {
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, X(x + width / 2), Y(cy));
            paint.setColor(Color.argb(80, 0, 0, 0));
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
            String a = "🎯 " + (level + 1), b = "👣 " + moves;
            float wa = Math.max(pw("🎯 88", size), pw(a, size)), wb = Math.max(pw("👣 888", size), pw(b, size));
            pill(c, x, cy, wa, a, size, Color.rgb(255, 213, 79), 1);
            pill(c, x + wa + 20, cy, wb, b, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(movesPulse * Math.PI));
            float right = W - 40;
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, right - wbb, cy, wbb, bs, size, Color.rgb(255, 205, 210), 1);
            }
        }

        private void drawCard(Canvas c) {
            float t = clamp(cardT);
            paint.setColor(Color.argb((int) ((state == WIN ? 90 : 140) * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
            float e = easeOutBack(t);
            float cw = 860, ch = 540, cx = W / 2, cy = 470;
            c.save();
            c.translate(0, (1 - e) * 110 * s);   // 从下面带一点回弹地弹上来
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(240, 52, 38, 92));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            float y = cy - ch / 2;
            String title, hint;
            if (state == TITLE) { title = "颜色排排队"; hint = "◀ ▶ 选关　OK 开始"; }
            else if (state == PAUSE) { title = "休息一下"; hint = "◀ ▶ 选择　OK 确定　返回 退出"; }
            else { title = level + 1 < LEVELS ? "排好啦！" : "全部排好啦！"; hint = level + 1 < LEVELS ? "OK 下一关" : "OK 回到选关"; }
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(72 * s);
            c.drawText(title, X(cx), Y(y + 100), text);

            if (state == TITLE) {
                drawDemo(c, cx, y + 190);
                // 20 个关卡格子：两排
                float tw = 74, th = 74, gap = 6, gx0 = cx - (10 * tw + 9 * gap) / 2;
                float stx = gx0 + (level % 10) * (tw + gap), sty = y + 270 + (level / 10) * (th + gap);
                if (levelSelX < 0) { levelSelX = stx; levelSelY = sty; }
                levelSelX += (stx - levelSelX) * 0.25f; levelSelY += (sty - levelSelY) * 0.25f;   // 选框缓动滑过去
                paint.setColor(Color.WHITE);
                rect.set(X(levelSelX - 5), Y(levelSelY - 5), X(levelSelX + tw + 5), Y(levelSelY + th + 5));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                for (int i = 0; i < LEVELS; i++) {
                    float tx = gx0 + (i % 10) * (tw + gap), ty = y + 270 + (i / 10) * (th + gap);
                    boolean open = i <= unlocked, selc = i == level;
                    paint.setColor(selc ? Color.rgb(255, 213, 79) : open ? Color.argb(70, 255, 255, 255) : Color.argb(28, 255, 255, 255));
                    rect.set(X(tx), Y(ty), X(tx + tw), Y(ty + th));
                    c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                    if (open) {
                        int st = prefs.getInt("stars" + suf + i, 0);
                        text.setColor(selc ? Color.rgb(52, 38, 92) : Color.WHITE);
                        text.setTextSize(32 * s);
                        c.drawText(String.valueOf(i + 1), X(tx + tw / 2), Y(ty + (st > 0 ? 40 : 48)), text);
                        if (st > 0) {
                            text.setTextSize(15 * s);
                            text.setColor(selc ? Color.rgb(230, 81, 0) : Color.rgb(255, 213, 79));
                            c.drawText(st == 3 ? "★★★" : st == 2 ? "★★☆" : "★☆☆", X(tx + tw / 2), Y(ty + 64), text);
                        }
                    } else {
                        text.setTextSize(28 * s);
                        c.drawText("🔒", X(tx + tw / 2), Y(ty + 48), text);
                    }
                }
            } else if (state == PAUSE) {
                String[] items = {"▶ 继续", "↻ 重玩", "☰ 选关"};
                float iw = 230, ih = 84, iy = y + 200;
                float mtx = cx + (menuSel - 1) * (iw + 20);
                if (menuSelX < 0) menuSelX = mtx;
                menuSelX += (mtx - menuSelX) * 0.25f;   // 黄色高亮缓动滑过去
                for (int i = 0; i < 3; i++) {
                    float ix = cx + (i - 1) * (iw + 20);
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(X(ix - iw / 2), Y(iy), X(ix + iw / 2), Y(iy + ih));
                    c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                }
                paint.setColor(Color.rgb(255, 213, 79));
                rect.set(X(menuSelX - iw / 2), Y(iy), X(menuSelX + iw / 2), Y(iy + ih));
                c.drawRoundRect(rect, ih / 2 * s, ih / 2 * s, paint);
                for (int i = 0; i < 3; i++) {
                    float ix = cx + (i - 1) * (iw + 20);
                    text.setColor(i == menuSel ? Color.rgb(52, 38, 92) : Color.WHITE);
                    text.setTextSize(38 * s);
                    c.drawText(items[i], X(ix), Y(iy + ih * 0.64f), text);
                }
            } else {
                for (int i = 0; i < 3; i++) {   // 星星一颗一颗弹出来
                    float sp = (time - winAt - 0.3f - i * 0.2f) / 0.35f;
                    if (sp <= 0) continue;
                    float sk = easeOutBack(clamp(sp));
                    float sx = cx + (i - 1) * 120, sy = y + 270;
                    c.save();
                    c.scale(sk, sk, X(sx), Y(sy - 30));
                    text.setTextSize(110 * s);
                    text.setColor(i < stars ? Color.rgb(255, 213, 79) : Color.argb(90, 255, 255, 255));
                    c.drawText("★", X(sx), Y(sy + 10), text);
                    c.restore();
                }
                text.setColor(Color.argb(230, 255, 255, 255));
                text.setTextSize(40 * s);
                c.drawText("👣 " + moves, X(cx), Y(y + 360), text);
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐 " + (musicOn ? "开" : "关") + "　　▼ 音效 " + (soundOn ? "开" : "关"), X(cx), Y(y + 450), text);
            text.setColor(Color.WHITE);
            text.setTextSize(38 * s);
            c.drawText(hint, X(cx), Y(y + 508), text);
            c.restore();
        }

        private float levelSelY, winAt;

        /** 开始卡片上的小示范：一个球从左边的管子跳到右边同色的管子上，循环播放。 */
        private void drawDemo(Canvas c, float cx, float cy) {
            float p = (time % 2.4f) / 2.4f;
            float d = 34, lx = cx - 70, rx = cx + 70, bottom = cy + 40;
            for (int side = 0; side < 2; side++) {
                float x = side == 0 ? lx : rx;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 * s);
                paint.setColor(Color.argb(200, 255, 255, 255));
                rect.set(X(x - d / 2 - 5), Y(bottom - 3 * (d + 2) - 10), X(x + d / 2 + 5), Y(bottom));
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawBall(c, lx, bottom - 4 - d / 2, d, 4, 255);
            drawBall(c, rx, bottom - 4 - d / 2, d, 0, 255);
            float bx, by;
            float y0 = bottom - 4 - d / 2 - (d + 2), y1 = bottom - 4 - d / 2 - (d + 2), hy = bottom - 3 * (d + 2) - 40;
            if (p < 0.2f) { bx = lx; by = y0; }
            else if (p < 0.35f) { bx = lx; by = y0 + (hy - y0) * easeOutBack((p - 0.2f) / 0.15f); }
            else if (p < 0.55f) { float q = easeInOutCubic((p - 0.35f) / 0.2f); bx = lx + (rx - lx) * q; by = hy - (float) Math.sin(q * Math.PI) * 20; }
            else if (p < 0.75f) { bx = rx; by = hy + (y1 - hy) * easeOutBounce((p - 0.55f) / 0.2f); }
            else { bx = rx; by = y1; }
            drawBall(c, bx, by, d, 0, 255);
        }
    }
}
