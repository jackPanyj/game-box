package com.jack.tvwho;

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
 * 小动物住哪里：上面是一张张图标线索（🐱 ➜ 红房子、🐶 ↔ 🐰 是邻居、🦊 不住绿房子……），下面是一排彩色房子。
 * 方向键选房子里的空位，OK 打开小气泡挑小动物（后面的关卡还要挑爱吃的东西），全部住好按右边的 ✔ 检查。
 * 不对的线索会轻轻晃一晃、变橙色，对的线索打勾。谜题每次随机生成，都用求解器确认只有一个答案。
 * 宝宝模式：3 座房子、只放小动物、线索都是直接告诉你谁住哪座。
 */
public class WhoActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3;
        static final String[][] ITEMS = {{"🐱", "🐶", "🐰", "🐼", "🦊"}, {"🍎", "🥕", "🍌", "🍇", "🍓"}};
        private static final int[] ROOF = {0xFFE53935, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA};
        private static final int[] WALL = {0xFFFFCDD2, 0xFFFFF59D, 0xFFC8E6C9, 0xFFBBDEFB, 0xFFE1BEE7};
        private static final float CHECK_X = 1465, CHECK_Y = 660, CHECK_R = 82;

        static final class Fly { String s; float x, y, t; }
        static final class Bit { float x, y, vx, vy, life, max, rot; int color; }

        private final ArrayList<Fly> flies = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), pool = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newBest;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String suffix = baby ? "_baby" : "";

        private Puzzle pz;
        private int[][] place, pos;            // place[cat][house] = 物件，pos[cat][item] = 房子
        private float[][] slotPop, slotWarn;    // 放进去时弹一下；检查不对时那一格发橙光
        private int[] status;                   // 每条线索：0 没检查 1 对 2 不对
        private float[] statusT, wobble;
        private int state = TITLE, level, pick, unlocked, col, row, badChecks, stars;
        private boolean picker;
        private int pickSel, pickCount;
        private float pickT, time, cardT, levelPulse, emptyPulse = 9, winT = -1, checkPress = 9;
        private float curX, curY, curR = 70;
        private Shader bg;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("who", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.max(1, Math.min(Puzzle.LEVELS, prefs.getInt("unlocked" + suffix, 1)));
            pick = unlocked - 1;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            level = pick;
            newPuzzle();
            setFocusable(true);
        }

        private int starsOf(int lv) { return prefs.getInt("stars" + lv + suffix, 0); }

        // ------------------------------------------------------------ 布局

        private float hw() { return pz.n == 5 ? 215 : 240; }
        private float gap() { return pz.n == 5 ? 26 : 44; }
        private float houseX(int i) {
            float total = pz.n * hw() + (pz.n - 1) * gap();
            return 700 - total / 2 + i * (hw() + gap()) + hw() / 2;
        }
        private float slotY(int cat) { return cat == 0 ? (pz.cats == 2 ? 610 : 650) : 772; }
        private float slotR(int cat) { return cat == 0 ? 62 : 50; }

        // ------------------------------------------------------------ 流程

        private void newPuzzle() {
            pz = Puzzle.generate(level, baby, random);
            place = new int[pz.cats][pz.n];
            pos = new int[pz.cats][pz.n];
            slotPop = new float[pz.cats][pz.n];
            slotWarn = new float[pz.cats][pz.n];
            for (int c = 0; c < pz.cats; c++) for (int i = 0; i < pz.n; i++) { place[c][i] = -1; pos[c][i] = -1; slotPop[c][i] = 9; slotWarn[c][i] = 9; }
            status = new int[pz.clues.size()];
            statusT = new float[pz.clues.size()];
            wobble = new float[pz.clues.size()];
            for (int i = 0; i < wobble.length; i++) wobble[i] = 9;
            col = 0; row = 0; picker = false; winT = -1; badChecks = 0; emptyPulse = 9;
            flies.clear(); bits.clear();
            curX = houseX(0); curY = slotY(0);
        }

        private void startLevel(int lv) {
            level = lv;
            newPuzzle();
            state = PLAY;
            levelPulse = 1;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void levelClear() {
            state = CLEAR; cardT = -0.2f;
            stars = badChecks == 0 ? 3 : badChecks <= 2 ? 2 : 1;
            if (baby) stars = Math.max(2, stars);
            newBest = stars > starsOf(level);
            SharedPreferences.Editor ed = prefs.edit();
            if (newBest) ed.putInt("stars" + level + suffix, stars);
            if (level + 2 > unlocked && level + 1 < Puzzle.LEVELS) { unlocked = level + 2; ed.putInt("unlocked" + suffix, unlocked); }
            ed.apply();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY && picker) { picker = false; sound(Sfx.CLICK); return false; }
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == CLEAR) { state = TITLE; cardT = 0; pick = Math.min(unlocked - 1, level); level = pick; newPuzzle(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (winT >= 0) return true;
                if (picker) return pickerKey(k, repeat);
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    if (col >= pz.n) check();
                    else openPicker();
                    return true;
                }
                int oc = col, or = row;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: col = Math.max(0, col - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: col = Math.min(pz.n, col + 1); break;
                    case KeyEvent.KEYCODE_DPAD_UP: row = 0; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: row = Math.min(pz.cats - 1, row + 1); break;
                    default: return false;
                }
                if (oc != col || or != row) sound(Sfx.MOVE);
                return true;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startLevel(pick);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.35f) startLevel(level + 1 < unlocked ? level + 1 : level);
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == PAUSE || (state == CLEAR && cardT > 0.35f)) startLevel(level);
                    else if (state == TITLE && pick > 0) { pick--; levelPulse = 1; sound(Sfx.CLICK); level = pick; newPuzzle(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && pick < unlocked - 1) { pick++; levelPulse = 1; sound(Sfx.CLICK); level = pick; newPuzzle(); }
                    return true;
            }
            return false;
        }

        /** 选项：这一类的所有物件，格子里已经有东西时最后多一个 ✖（拿走）。 */
        private void openPicker() {
            picker = true; pickT = 0;
            int cur = place[row][col];
            pickCount = pz.n + (cur >= 0 ? 1 : 0);
            pickSel = cur;
            if (pickSel < 0) {   // 默认选第一个还没住进去的
                pickSel = 0;
                for (int i = 0; i < pz.n; i++) if (pos[row][i] < 0) { pickSel = i; break; }
            }
            sound(Sfx.OPEN);
        }

        private boolean pickerKey(int k, int repeat) {
            if (isOk(k)) {
                if (repeat > 0) return true;
                picker = false;
                if (pickSel >= pz.n) { remove(row, col, true); sound(Sfx.REMOVE); }
                else put(row, col, pickSel);
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: if (pickSel > 0) { pickSel--; sound(Sfx.MOVE); } return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: if (pickSel < pickCount - 1) { pickSel++; sound(Sfx.MOVE); } return true;
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (repeat == 0) { picker = false; sound(Sfx.CLICK); }
                    return true;
            }
            return false;
        }

        private void remove(int cat, int house, boolean fly) {
            int it = place[cat][house];
            if (it < 0) return;
            if (fly) {
                Fly f = new Fly(); f.s = ITEMS[cat][it]; f.x = houseX(house); f.y = slotY(cat); flies.add(f);
            }
            place[cat][house] = -1; pos[cat][it] = -1;
            clearMarks();
        }

        private void put(int cat, int house, int item) {
            if (place[cat][house] == item) return;
            int from = pos[cat][item];
            if (from >= 0) remove(cat, from, true);   // 这只小动物原来住在别处：先搬出来
            remove(cat, house, true);
            place[cat][house] = item; pos[cat][item] = house;
            slotPop[cat][house] = 0;
            clearMarks();
            sound(Sfx.PLACE);
        }

        private void clearMarks() { for (int i = 0; i < status.length; i++) status[i] = 0; }

        private void check() {
            checkPress = 0;
            boolean bad = false, full = true;
            for (int c = 0; c < pz.cats; c++) for (int h = 0; h < pz.n; h++) if (place[c][h] < 0) full = false;
            for (int i = 0; i < pz.clues.size(); i++) {
                int[] cl = pz.clues.get(i);
                int r = Puzzle.eval(cl, pos);
                status[i] = r == 1 ? 1 : r == 0 ? 2 : 0;
                statusT[i] = -i * 0.06f;
                if (r == 0) {
                    bad = true; wobble[i] = 0;
                    int a = pos[cl[1]][cl[2]];
                    if (a >= 0) slotWarn[cl[1]][a] = 0;
                    if (cl[3] >= 0) { int b = pos[cl[3]][cl[4]]; if (b >= 0) slotWarn[cl[3]][b] = 0; }
                }
            }
            if (bad) { badChecks++; sound(Sfx.CHECK_BAD); return; }
            if (!full) { emptyPulse = 0; sound(Sfx.CHECK_OK); return; }
            winT = 0;   // 全都住好、线索全对：答案唯一，所以就是正确答案
            sound(Sfx.CHECK_OK);
            for (int h = 0; h < pz.n; h++) sparks(houseX(h), slotY(0), 12);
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
            cardT = Math.min(1, cardT + dt / 0.4f);
            levelPulse = Math.max(0, levelPulse - dt * 3);
            pickT += dt; emptyPulse += dt; checkPress += dt;
            for (int c = 0; c < pz.cats; c++) for (int h = 0; h < pz.n; h++) { slotPop[c][h] += dt; slotWarn[c][h] += dt; }
            for (int i = 0; i < status.length; i++) { statusT[i] += dt; wobble[i] += dt; }
            for (Iterator<Fly> it = flies.iterator(); it.hasNext(); ) { Fly f = it.next(); f.t += dt; if (f.t > 0.45f) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next();
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vx *= 1 - dt * 1.5f; b.vy += 500 * dt; b.rot += dt * 220;
                if (b.life <= 0) { it.remove(); pool.add(b); }
            }
            // 选择框缓动跟过去
            float tx, ty, tr;
            if (col >= pz.n) { tx = CHECK_X; ty = CHECK_Y; tr = CHECK_R + 12; }
            else { tx = houseX(col); ty = slotY(row); tr = slotR(row) + 14; }
            float k = Math.min(1, dt * 14);
            curX += (tx - curX) * k; curY += (ty - curY) * k; curR += (tr - curR) * k;
            if (state != PLAY) return;
            if (winT >= 0) {
                float before = winT;
                winT += dt;
                if ((int) (before * 3) != (int) (winT * 3) && winT < 1.8f) sparks(200 + random.nextFloat() * 1100, 420 + random.nextFloat() * 120, 16);
                if (winT > 2.6f) levelClear();
            }
        }

        private void sparks(float x, float y, int n) {
            int[] cols = {0xFFFFEB3B, 0xFFFF80AB, 0xFF80DEEA, 0xFFB9F6CA, 0xFFFFAB40};
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = pool.isEmpty() ? new Bit() : pool.remove(pool.size() - 1);
                double a = -Math.PI * random.nextFloat();
                float sp = 200 + random.nextFloat() * 380;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.8f + random.nextFloat() * 0.5f; b.color = cols[i % cols.length]; b.rot = random.nextFloat() * 360;
                bits.add(b);
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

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
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(179, 229, 252), Color.rgb(232, 245, 233), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 云
            paint.setColor(Color.argb(150, 255, 255, 255));
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 450 + time * (10 + i * 4)) % 2000) - 200, cy = 420 + (i % 2) * 30;
                c.drawCircle(X(cx), Y(cy), 26 * s, paint); c.drawCircle(X(cx + 32), Y(cy - 12), 34 * s, paint); c.drawCircle(X(cx + 66), Y(cy), 26 * s, paint);
            }
            // 草地
            paint.setColor(Color.rgb(156, 204, 101));
            c.drawRect(0, Y(840), w, h, paint);
            paint.setColor(Color.rgb(124, 179, 66));
            c.drawRect(0, Y(840), w, Y(852), paint);

            drawClues(c);
            for (int i = 0; i < pz.n; i++) drawHouse(c, i);
            drawCheck(c);
            if (state == PLAY && winT < 0) drawCursor(c);
            for (Fly f : flies) {   // 被换下来的：缩小、往上飘、淡出
                float t = f.t / 0.45f, e = easeInCubic(t);
                emoji.setTextSize(70 * s * (1 - e * 0.7f));
                emoji.setAlpha((int) (255 * (1 - t)));
                c.drawText(f.s, X(f.x), Y(f.y - 60 * easeOutCubic(t)) + 24 * s, emoji);
            }
            emoji.setAlpha(255);
            if (picker && state == PLAY) drawPicker(c);
            for (Bit b : bits) {
                int a = (int) (255 * clamp01(b.life / b.max * 1.6f));
                c.save();
                c.translate(X(b.x), Y(b.y)); c.rotate(b.rot);
                paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.drawRect(-7 * s, -4 * s, 7 * s, 4 * s, paint);
                c.restore();
            }
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawHouse(Canvas c, int i) {
            float x = houseX(i), hw = hw(), ww = hw * 0.84f, roofY = 450, baseY = 845, wallTop = 520;
            int ci = pz.color[i];
            paint.setColor(Color.argb(40, 0, 0, 0));
            rect.set(X(x - ww / 2 + 8), Y(wallTop + 10), X(x + ww / 2 + 8), Y(baseY + 4));
            c.drawRect(rect, paint);
            paint.setColor(WALL[ci]);
            rect.set(X(x - ww / 2), Y(wallTop - 10), X(x + ww / 2), Y(baseY));
            c.drawRect(rect, paint);
            paint.setColor(ROOF[ci]);
            path.reset();
            path.moveTo(X(x - hw / 2 - 6), Y(wallTop + 4)); path.lineTo(X(x), Y(roofY)); path.lineTo(X(x + hw / 2 + 6), Y(wallTop + 4)); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            path.reset();
            path.moveTo(X(x - hw / 2 + 20), Y(wallTop - 6)); path.lineTo(X(x), Y(roofY + 16)); path.lineTo(X(x - 10), Y(roofY + 30)); path.lineTo(X(x - hw / 2 + 44), Y(wallTop - 6)); path.close();
            c.drawPath(path, paint);
            if (pz.cats == 1) {   // 只有一类时画个门
                paint.setColor(Color.argb(150, 121, 85, 72));
                rect.set(X(x - 28), Y(758), X(x + 28), Y(baseY));
                c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            }
            boolean win = winT >= 0;
            float jump = 0;
            if (win) {
                float ph = winT - i * 0.12f;
                if (ph > 0 && ph < 1.0f) jump = (float) Math.abs(Math.sin(ph / 0.5f * Math.PI)) * 46;
            }
            for (int cat = 0; cat < pz.cats; cat++) {
                float sy = slotY(cat), r = slotR(cat);
                float warn = slotWarn[cat][i];
                // 空位：一个白色的小窗（或者小盘子）
                paint.setColor(Color.argb(cat == 0 ? 230 : 210, 255, 255, 255));
                c.drawCircle(X(x), Y(sy), r * s, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setColor(cat == 0 ? Color.argb(120, 121, 85, 72) : Color.argb(120, 255, 152, 0));
                c.drawCircle(X(x), Y(sy), r * s, paint);
                if (warn < 2f) {   // 检查不对：橙色光圈呼吸两下
                    float a = (1 - warn / 2f) * (0.6f + 0.4f * (float) Math.sin(warn * 10));
                    paint.setStrokeWidth(9 * s);
                    paint.setColor(Color.argb((int) (220 * a), 255, 145, 0));
                    c.drawCircle(X(x), Y(sy), (r + 8) * s, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                int it = place[cat][i];
                if (it >= 0) {
                    float pop = easeOutBack(clamp01(slotPop[cat][i] / 0.35f));
                    float breathe = 1 + 0.03f * (float) Math.sin(time * 3 + i);
                    float sz = (cat == 0 ? 84 : 64) * pop * breathe * s;
                    emoji.setTextSize(Math.max(1, sz));
                    c.drawText(ITEMS[cat][it], X(x), Y(sy - (cat == 0 ? jump : jump * 0.5f)) + sz * 0.35f, emoji);
                } else if (state == PLAY && emptyPulse < 2f) {
                    float a = (1 - emptyPulse / 2f);
                    text.setTextSize(56 * s * (1 + 0.1f * (float) Math.sin(emptyPulse * 12)));
                    text.setColor(Color.argb((int) (200 * a), 255, 145, 0));
                    c.drawText("?", X(x), Y(sy) + 20 * s, text);
                }
            }
        }

        private void drawCheck(Canvas c) {
            float press = checkPress < 0.3f ? 1 - 0.12f * (float) Math.sin(clamp01(checkPress / 0.3f) * Math.PI) : 1;
            float r = CHECK_R * press * s;
            boolean full = true;
            for (int cc = 0; cc < pz.cats; cc++) for (int h = 0; h < pz.n; h++) if (place[cc][h] < 0) full = false;
            paint.setColor(Color.argb(60, 0, 0, 0));
            c.drawCircle(X(CHECK_X) + 4 * s, Y(CHECK_Y) + 6 * s, r, paint);
            paint.setColor(full ? Color.rgb(67, 160, 71) : Color.rgb(165, 214, 167));
            c.drawCircle(X(CHECK_X), Y(CHECK_Y), r, paint);
            paint.setColor(Color.argb(50, 255, 255, 255));
            c.drawCircle(X(CHECK_X) - r * 0.25f, Y(CHECK_Y) - r * 0.3f, r * 0.45f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(16 * s * press);
            paint.setColor(Color.WHITE);
            path.reset();
            path.moveTo(X(CHECK_X - 34 * press), Y(CHECK_Y + 2)); path.lineTo(X(CHECK_X - 8 * press), Y(CHECK_Y + 28 * press)); path.lineTo(X(CHECK_X + 38 * press), Y(CHECK_Y - 26 * press));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawCursor(Canvas c) {
            float br = 1 + 0.04f * (float) Math.sin(time * 6);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(9 * s);
            paint.setColor(Color.argb(90, 0, 0, 0));
            c.drawCircle(X(curX) + 2 * s, Y(curY) + 3 * s, curR * br * s, paint);
            paint.setStrokeWidth(8 * s);
            paint.setColor(Color.rgb(255, 152, 0));
            c.drawCircle(X(curX), Y(curY), curR * br * s, paint);
            paint.setStrokeWidth(3 * s);
            paint.setColor(Color.WHITE);
            c.drawCircle(X(curX), Y(curY), (curR * br - 5) * s, paint);
            paint.setStyle(Paint.Style.FILL);
            // 上面一个一跳一跳的小箭头
            float ay = curY - curR - 26 - 8 * (float) Math.abs(Math.sin(time * 4));
            paint.setColor(Color.rgb(255, 152, 0));
            path.reset();
            path.moveTo(X(curX - 18), Y(ay - 14)); path.lineTo(X(curX + 18), Y(ay - 14)); path.lineTo(X(curX), Y(ay + 6)); path.close();
            c.drawPath(path, paint);
        }

        private void drawPicker(Canvas c) {
            float e = easeOutBack(clamp01(pickT / 0.28f));
            float item = 116, bw = pickCount * item + 40, bh = 150;
            float sx = houseX(col), sy = slotY(row) - slotR(row) - 110;
            float bx = Math.max(bw / 2 + 20, Math.min(W - bw / 2 - 20, sx));
            c.save();
            c.scale(0.5f + 0.5f * e, 0.5f + 0.5f * e, X(sx), Y(sy + bh / 2));
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(bx - bw / 2 + 6), Y(sy - bh / 2 + 8), X(bx + bw / 2 + 6), Y(sy + bh / 2 + 8));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(bx - bw / 2), Y(sy - bh / 2), X(bx + bw / 2), Y(sy + bh / 2));
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
            path.reset();
            path.moveTo(X(sx - 22), Y(sy + bh / 2 - 2)); path.lineTo(X(sx + 22), Y(sy + bh / 2 - 2)); path.lineTo(X(sx), Y(sy + bh / 2 + 26)); path.close();
            c.drawPath(path, paint);
            for (int i = 0; i < pickCount; i++) {
                float ix = bx - bw / 2 + 20 + item * (i + 0.5f);
                boolean on = i == pickSel;
                float k = on ? 1.18f + 0.04f * (float) Math.sin(time * 7) : 1f;
                if (on) {
                    paint.setColor(Color.rgb(255, 224, 178));
                    c.drawCircle(X(ix), Y(sy), 54 * s * k, paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6 * s);
                    paint.setColor(Color.rgb(255, 152, 0));
                    c.drawCircle(X(ix), Y(sy), 54 * s * k, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                if (i >= pz.n) {   // ✖：拿走
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(12 * s * k); paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setColor(Color.rgb(239, 83, 80));
                    float d = 22 * k;
                    c.drawLine(X(ix - d), Y(sy - d), X(ix + d), Y(sy + d), paint);
                    c.drawLine(X(ix + d), Y(sy - d), X(ix - d), Y(sy + d), paint);
                    paint.setStyle(Paint.Style.FILL);
                    continue;
                }
                boolean usedElsewhere = pos[row][i] >= 0 && pos[row][i] != col;
                emoji.setTextSize(70 * s * k);
                emoji.setAlpha(usedElsewhere && !on ? 110 : 255);
                c.drawText(ITEMS[row][i], X(ix), Y(sy) + 25 * s * k, emoji);
                emoji.setAlpha(255);
                if (usedElsewhere) {   // 小圆点：它现在住在哪个颜色的房子
                    paint.setColor(ROOF[pz.color[pos[row][i]]]);
                    c.drawCircle(X(ix + 38), Y(sy + 40), 11 * s, paint);
                }
            }
            c.restore();
        }

        // ------------------------------------------------------------ 线索卡片

        private void drawClues(Canvas c) {
            int n = pz.clues.size();
            int perRow = n <= 4 ? n : (n + 1) / 2;
            int rows = (n + perRow - 1) / perRow;
            float cw = Math.min(370, (1520 - (perRow - 1) * 22) / (float) perRow), ch = 118;
            for (int i = 0; i < n; i++) {
                int r = i / perRow, k = i % perRow;
                int inRow = Math.min(perRow, n - r * perRow);
                float total = inRow * cw + (inRow - 1) * 22;
                float cx = W / 2 - total / 2 + k * (cw + 22) + cw / 2;
                float cy = rows == 1 ? 210 : 172 + r * 140;
                float wob = wobble[i] < 0.6f ? (float) Math.sin(wobble[i] * 28) * 5 * (1 - wobble[i] / 0.6f) : 0;
                c.save();
                c.rotate(wob, X(cx), Y(cy));
                int st = status[i];
                paint.setColor(Color.argb(40, 0, 0, 0));
                rect.set(X(cx - cw / 2 + 4), Y(cy - ch / 2 + 6), X(cx + cw / 2 + 4), Y(cy + ch / 2 + 6));
                c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                paint.setColor(st == 2 ? Color.rgb(255, 236, 214) : st == 1 ? Color.rgb(232, 245, 233) : Color.WHITE);
                rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
                c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                if (st == 2) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5 * s);
                    paint.setColor(Color.rgb(255, 167, 38));
                    c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                drawClue(c, pz.clues.get(i), cx, cy);
                if (st != 0) {   // 右上角的小徽章：✓ 或 !
                    float e = easeOutBack(clamp01(statusT[i] / 0.35f));
                    if (e > 0.01f) {
                        float bx = cx + cw / 2 - 10, by = cy - ch / 2 + 10;
                        paint.setColor(st == 1 ? Color.rgb(67, 160, 71) : Color.rgb(255, 145, 0));
                        c.drawCircle(X(bx), Y(by), 24 * s * e, paint);
                        text.setTextSize(32 * s * e);
                        text.setColor(Color.WHITE);
                        c.drawText(st == 1 ? "✓" : "!", X(bx), Y(by) + 11 * s * e, text);
                    }
                }
                c.restore();
            }
        }

        private void token(Canvas c, int cat, int item, float x, float y, float size) {
            paint.setColor(cat == 0 ? Color.rgb(255, 243, 224) : Color.rgb(255, 248, 225));
            c.drawCircle(X(x), Y(y), size * 0.62f * s, paint);
            emoji.setTextSize(size * s);
            c.drawText(ITEMS[cat][item], X(x), Y(y) + size * 0.35f * s, emoji);
        }

        private void miniHouse(Canvas c, float x, float y, float sz, int roof, int wall) {
            float hw = sz, top = y - sz * 0.62f, mid = y - sz * 0.12f, bot = y + sz * 0.55f;
            paint.setColor(wall);
            c.drawRect(X(x - hw * 0.42f), Y(mid - 4), X(x + hw * 0.42f), Y(bot), paint);
            paint.setColor(roof);
            path.reset();
            path.moveTo(X(x - hw * 0.55f), Y(mid + 2)); path.lineTo(X(x), Y(top)); path.lineTo(X(x + hw * 0.55f), Y(mid + 2)); path.close();
            c.drawPath(path, paint);
        }

        private void arrow(Canvas c, float x, float y, boolean both) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8 * s); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(Color.rgb(120, 144, 156));
            c.drawLine(X(x - 22), Y(y), X(x + 22), Y(y), paint);
            path.reset();
            path.moveTo(X(x + 10), Y(y - 12)); path.lineTo(X(x + 23), Y(y)); path.lineTo(X(x + 10), Y(y + 12));
            if (both) { path.moveTo(X(x - 10), Y(y - 12)); path.lineTo(X(x - 23), Y(y)); path.lineTo(X(x - 10), Y(y + 12)); }
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void heart(Canvas c, float x, float y, boolean broken) {
            float r = 20;
            path.reset();
            path.moveTo(X(x), Y(y + r * 0.9f));
            path.cubicTo(X(x - r * 1.5f), Y(y - r * 0.1f), X(x - r * 0.9f), Y(y - r * 1.3f), X(x), Y(y - r * 0.45f));
            path.cubicTo(X(x + r * 0.9f), Y(y - r * 1.3f), X(x + r * 1.5f), Y(y - r * 0.1f), X(x), Y(y + r * 0.9f));
            path.close();
            paint.setColor(broken ? Color.rgb(176, 190, 197) : Color.rgb(240, 98, 146));
            c.drawPath(path, paint);
            if (broken) noSign(c, x, y, 26);
        }

        private void noSign(Canvas c, float x, float y, float r) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(7 * s); paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Color.argb(230, 229, 57, 53));
            c.drawCircle(X(x), Y(y), r * s, paint);
            c.drawLine(X(x - r * 0.7f), Y(y + r * 0.7f), X(x + r * 0.7f), Y(y - r * 0.7f), paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** 一条线索画成一句图标：[A] 符号 [B]。 */
        private void drawClue(Canvas c, int[] cl, float cx, float cy) {
            int type = cl[0];
            if (type == Puzzle.LEFT) {   // 两座挨着的小房子：左边住 A，右边住 B
                float hw = 92;
                for (int k = 0; k < 2; k++) {
                    float hx = cx + (k == 0 ? -hw / 2 - 2 : hw / 2 + 2);
                    miniHouse(c, hx, cy + 6, hw, Color.rgb(161, 136, 127), Color.rgb(239, 235, 233));
                    if (k == 0) token(c, cl[1], cl[2], hx, cy + 18, 52);
                    else token(c, cl[3], cl[4], hx, cy + 18, 52);
                }
                return;
            }
            float l = cx - 100, m = cx, r = cx + 100;
            token(c, cl[1], cl[2], l, cy, 64);
            switch (type) {
                case Puzzle.IN:
                case Puzzle.NOT_IN: {
                    arrow(c, m, cy, false);
                    int ci = pz.color[cl[4]];
                    miniHouse(c, r, cy + 4, 84, ROOF[ci], WALL[ci]);
                    if (type == Puzzle.NOT_IN) noSign(c, r, cy + 4, 40);
                    break;
                }
                case Puzzle.NEXT: arrow(c, m, cy, true); token(c, cl[3], cl[4], r, cy, 64); break;
                case Puzzle.SAME: heart(c, m, cy, false); token(c, cl[3], cl[4], r, cy, 64); break;
                default: heart(c, m, cy, true); token(c, cl[3], cl[4], r, cy, 64); break;
            }
        }

        // ------------------------------------------------------------ HUD 和卡片

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(150, 46, 125, 50));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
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
            float size = 32 * s, cy = Y(58), left = X(36);
            String a = "🏠 第 " + (level + 1) + " 关";
            float wa = Math.max(pw("🏠 第 88 关", size), pw(a, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI), wa);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size);
                pill(c, X(1564) - wb / 2, cy, bs, size, Color.rgb(255, 205, 210), 1, wb);
            }
        }

        private void drawStars(Canvas c, float cx, float cy, float size, int n, float appear) {
            for (int i = 0; i < 3; i++) {
                float k = appear >= 9 ? 1 : easeOutBack(clamp01((appear - i * 0.18f) / 0.35f));
                float x = cx + (i - 1) * size * 1.15f;
                text.setTextSize(size * Math.max(0.01f, k));
                text.setColor(i < n ? Color.rgb(255, 202, 40) : Color.argb(70, 255, 255, 255));
                c.drawText("★", x, cy + size * 0.35f * k, text);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 860 * s, ch = 600 * s, mx = w / 2f, my = h / 2f, rad = 40 * s;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, mx, my);
            paint.setColor(Color.argb(245, 46, 125, 50));
            rect.set(mx - cw / 2, my - ch / 2, mx + cw / 2, my + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float top = my - ch / 2;
            String hint;
            if (state == TITLE) {
                text.setTextSize(68 * s); text.setColor(Color.rgb(255, 241, 118));
                c.drawText("小动物住哪里", mx, top + 95 * s, text);
                // 示范线索：🐱 ➜ 红房子
                float ox0 = (mx - ox) / s, oy0 = (top + 175 * s - oy) / s;
                paint.setColor(Color.WHITE);
                rect.set(X(ox0 - 170), Y(oy0 - 55), X(ox0 + 170), Y(oy0 + 55));
                c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                token(c, 0, 0, ox0 - 95, oy0, 60);
                arrow(c, ox0, oy0, false);
                miniHouse(c, ox0 + 95, oy0 + 4, 80, ROOF[0], WALL[0]);
                // 关卡：◀ 房子数 + 类别 ▶
                int[] cf = Puzzle.config(pick, baby);
                float k = 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI);
                c.save(); c.scale(k, k, mx, top + 300 * s);
                float hy = (top + 300 * s - oy) / s, hx0 = (mx - ox) / s - (cf[0] - 1) * 30;
                for (int i = 0; i < cf[0]; i++) miniHouse(c, hx0 + i * 60, hy, 52, ROOF[i], WALL[i]);
                c.restore();
                text.setTextSize(64 * s);
                text.setColor(pick > 0 ? Color.WHITE : Color.argb(60, 255, 255, 255));
                c.drawText("◀", mx - 270 * s, top + 322 * s, text);
                text.setColor(pick < unlocked - 1 ? Color.WHITE : Color.argb(60, 255, 255, 255));
                c.drawText("▶", mx + 270 * s, top + 322 * s, text);
                emoji.setTextSize(40 * s);
                c.drawText(cf[1] == 2 ? "🐱 🍎" : "🐱", mx + 150 * s, top + 314 * s, emoji);
                text.setTextSize(36 * s); text.setColor(Color.WHITE);
                c.drawText("第 " + (pick + 1) + " 关", mx, top + 380 * s, text);
                drawStars(c, mx, top + 425 * s, 34 * s, starsOf(pick), 9);
                hint = "按 OK 开始";
            } else if (state == PAUSE) {
                text.setTextSize(80 * s); text.setColor(Color.rgb(255, 241, 118));
                c.drawText("休息一下", mx, top + 130 * s, text);
                emoji.setTextSize(90 * s);
                c.drawText("🐱🐶🐰", mx, top + 260 * s, emoji);
                text.setTextSize(32 * s); text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("◀ 换一题　　再按 返回 退出", mx, top + 350 * s, text);
                hint = "按 OK 继续";
            } else {
                text.setTextSize(72 * s); text.setColor(Color.WHITE);
                c.drawText("都住好啦，真聪明！", mx, top + 115 * s, text);
                drawStars(c, mx, top + 240 * s, 90 * s, stars, t);
                text.setTextSize(36 * s); text.setColor(Color.rgb(255, 241, 118));
                c.drawText(newBest ? "新纪录！" : "第 " + (level + 1) + " 关", mx, top + 335 * s, text);
                text.setTextSize(30 * s); text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("◀ 再玩一题", mx, top + 385 * s, text);
                hint = level + 1 < unlocked ? "按 OK 下一关" : "按 OK 再来一题";
            }
            text.setTextSize(28 * s); text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), mx, top + 485 * s, text);
            text.setTextSize(44 * s); text.setColor(Color.WHITE);
            c.drawText(hint, mx, top + 560 * s, text);
            c.restore();
        }
    }
}
