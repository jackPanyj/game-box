package com.jack.tvroll;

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
 * 滚滚球闯关：侧视的物理小谜题。◀ ▶ 让小圆球滚一格，球会掉落、推箱子、吃果冻、在冰上滑、被风吹、压开关、捡钥匙，
 * 碰到饼干就过关。OK 撤销一步（按住连续撤），▼ 提示下一步（会扣掉一颗星，宝宝模式不扣），返回打开菜单。
 * 宝宝模式（KidCare.baby()）：只有前 12 关、动画更慢、提示随便用，进度和星星单独存。
 */
public class RollActivity extends Activity {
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

        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final boolean baby = KidCare.baby();
        private final String sfxKey = baby ? "_baby" : "";
        private final int levelCount = baby ? BABY_LEVELS : RollLogic.LEVELS.length;
        private final int[] par = new int[RollLogic.LEVELS.length];

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Random random = new Random();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = TITLE, level, unlocked, menuSel, moves, winStars, queued;
        private boolean hintUsed, newBest;
        private RollLogic cur;                                       // 逻辑上的当前状态（动画播完后的样子）
        private final ArrayList<RollLogic> undo = new ArrayList<>();
        // 动画：从 animFrom 依次播到 frames 里的每个快照
        private final ArrayList<RollLogic> frames = new ArrayList<>();
        private final ArrayList<int[]> groups = new ArrayList<>();   // {开始帧, 结束帧(不含), 类型}
        private RollLogic animFrom;
        private int groupIdx;
        private float groupT;
        private boolean animating;
        // 显示用的连续坐标
        private float ballX, ballY, ballRot, squash, bumpT = 9, bumpDir, faceDir = 1, happyT = 9, winWait = -1;
        private float[] crateX = new float[0], crateY = new float[0];
        private float time, cardT, doorT = 1, keyPulse, movesPulse, hintT = 9, selX = -1;
        private int hintDir;
        private boolean lastDoors;
        private Shader sky;
        private int skyH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("roll", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(levelCount - 1, prefs.getInt("unlocked" + sfxKey, 0));
            level = Math.min(unlocked, prefs.getInt("level" + sfxKey, 0));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，步数变化时 HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < par.length; i++) {
                int[] sol = RollLogic.solve(new RollLogic(RollLogic.LEVELS[i]), 200000);
                par[i] = sol == null ? 99 : sol.length;
            }
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 流程

        private void load(int lv) {
            cur = new RollLogic(RollLogic.LEVELS[lv]);
            undo.clear();
            frames.clear(); groups.clear(); animating = false; queued = 0;
            moves = 0; hintUsed = false; newBest = false; winWait = -1;
            bits.clear(); pops.clear();
            snapToCur();
            lastDoors = cur.doorsOpen; doorT = 1;
            hintT = 9;
        }

        private void snapToCur() {
            ballX = cur.bx; ballY = cur.by;
            int n = cur.cx.length;
            if (crateX.length != n) { crateX = new float[n]; crateY = new float[n]; }
            for (int i = 0; i < n; i++) { crateX[i] = cur.cx[i]; crateY[i] = cur.cy[i]; }
        }

        private void start(int lv) {
            level = lv;
            load(lv);
            state = PLAY;
            prefs.edit().putInt("level" + sfxKey, lv).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void showCard(int st) { state = st; cardT = 0; selX = -1; winT = 0; starsSounded = 0; }
        private float winT;
        private int starsSounded;

        private int starsFor(int m, int lv) {
            int p = par[lv];
            int s = m <= p ? 3 : m <= p + Math.max(2, p / 3) ? 2 : 1;
            if (hintUsed && !baby) s = Math.min(s, 2);
            return s;
        }

        private void win() {
            winStars = starsFor(moves, level);
            SharedPreferences.Editor e = prefs.edit();
            int old = prefs.getInt("stars" + level + sfxKey, 0);
            if (winStars > old) { e.putInt("stars" + level + sfxKey, winStars); newBest = old > 0; }
            int best = prefs.getInt("best" + level + sfxKey, 0);
            if (best == 0 || moves < best) e.putInt("best" + level + sfxKey, moves);
            if (level + 1 > unlocked && level + 1 < levelCount) { unlocked = level + 1; e.putInt("unlocked" + sfxKey, unlocked); }
            e.apply();
            if (music != null) music.pause();
            sound(Sfx.WIN);
            showCard(WIN);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { showCard(MENU); menuSel = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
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
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_BUTTON_X;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (isOk(k)) {
                    if (repeat == 0 || repeat % 4 == 0) doUndo();
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: tryMove(-1, repeat); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: tryMove(1, repeat); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_BUTTON_Y: case KeyEvent.KEYCODE_MENU:
                        if (repeat == 0) hint();
                        return true;
                    case KeyEvent.KEYCODE_DPAD_UP: return true;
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
                        if (nl != level) { level = nl; load(level); sound(Sfx.CLICK); } else sound(Sfx.BUMP);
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
                    if (cardT < 0.5f) return;
                    if (level + 1 < levelCount) start(level + 1);
                    else { showCard(TITLE); level = 0; load(0); sound(Sfx.CLICK); }
                    break;
            }
        }

        private void tryMove(int dir, int repeat) {
            if (cur.won) return;
            if (animating) {
                if (repeat == 0 || queued == 0) queued = dir;   // 动画没播完就先记下来
                return;
            }
            if (repeat > 0 && bumpT < 0.25f) return;
            doMove(dir);
        }

        private void doMove(int dir) {
            faceDir = dir;
            RollLogic before = cur.copy();
            ArrayList<RollLogic> fr = new ArrayList<>();
            RollLogic n = cur.copy();
            if (!n.move(dir, fr)) {
                bumpT = 0; bumpDir = dir;
                sound(Sfx.BUMP);
                return;
            }
            undo.add(before);
            moves++; movesPulse = 1;
            hintT = 9;
            boolean pushed = false;
            for (int i = 0; i < before.cx.length; i++) if (before.cx[i] != fr.get(0).cx[i]) pushed = true;
            sound(pushed ? Sfx.PUSH : Sfx.ROLL);
            cur = n;
            play(before, fr);
        }

        private void doUndo() {
            if (undo.isEmpty() || cur.won) { if (!cur.won) sound(Sfx.BUMP); return; }
            RollLogic prev = undo.remove(undo.size() - 1);
            RollLogic from = displayedState();
            moves--; movesPulse = 1;
            queued = 0;
            cur = prev;
            ArrayList<RollLogic> fr = new ArrayList<>();
            fr.add(prev.copy());
            play(from, fr);
            groups.clear();
            groups.add(new int[]{0, 1, 9});   // 倒带：一段缓入缓出
            lastDoors = prev.doorsOpen; doorT = 1;
            hintT = 9;
            sound(Sfx.UNDO);
        }

        /** 当前画面上的状态（动画中途撤销时，从当前位置倒回去）。 */
        private RollLogic displayedState() {
            RollLogic d = (animating && !frames.isEmpty() ? frames.get(frames.size() - 1) : cur).copy();
            d.bx = Math.round(ballX); d.by = Math.round(ballY);
            for (int i = 0; i < d.cx.length && i < crateX.length; i++) { d.cx[i] = Math.round(crateX[i]); d.cy[i] = Math.round(crateY[i]); }
            return d;
        }

        private void hint() {
            if (cur.won || animating) return;
            int[] sol = RollLogic.solve(cur, 150000);
            if (sol == null) { hintDir = 0; } else hintDir = sol.length > 0 ? sol[0] : 0;
            hintT = 0;
            if (!baby) hintUsed = true;
            sound(Sfx.HINT);
        }

        // ------------------------------------------------------------ 动画

        private void play(RollLogic from, ArrayList<RollLogic> fr) {
            animFrom = from;
            frames.clear();
            frames.addAll(fr);
            groups.clear();
            // 连续同方向的小步合成一段，整段一起缓动（掉落越来越快，滚动和滑行慢慢停）
            int i = 0;
            while (i < frames.size()) {
                RollLogic a = i == 0 ? from : frames.get(i - 1);
                int type = moveType(a, frames.get(i), i == 0);
                int j = i + 1;
                while (j < frames.size() && moveType(frames.get(j - 1), frames.get(j), false) == type && type != 0) j++;
                groups.add(new int[]{i, j, type});
                i = j;
            }
            groupIdx = 0; groupT = 0; applied = 0; tilesFrame = from;
            animating = true;
        }

        /** 1 横着滚（玩家）2 往下掉 3 被风往上托 4 冰上滑/被横风吹 0 只有箱子动。 */
        private static int moveType(RollLogic a, RollLogic b, boolean first) {
            if (b.by > a.by) return 2;
            if (b.by < a.by) return 3;
            if (b.bx != a.bx) return first ? 1 : 4;
            return 0;
        }

        private float groupDur(int[] g) {
            int n = g[1] - g[0];
            float slow = baby ? 1.3f : 1f;
            switch (g[2]) {
                case 1: return 0.2f * slow;
                case 2: return (0.1f + 0.075f * n) * slow;
                case 3: return (0.12f + 0.11f * n) * slow;
                case 4: return (0.1f + 0.085f * n) * slow;
                case 9: return 0.22f;
                default: return 0.12f * slow;
            }
        }

        private static float groupEase(int type, float t) {
            switch (type) {
                case 2: return t * t;                     // 掉落：越掉越快
                case 1: return easeInOutCubic(t);
                case 4: return easeOutCubic(t);           // 滑行：慢慢停下
                default: return easeInOutCubic(t);
            }
        }

        private int applied;
        private RollLogic tilesFrame;

        private void stepAnim(float dt) {
            if (!animating) return;
            int[] g = groups.get(groupIdx);
            groupT += dt;
            float dur = groupDur(g);
            float p = Math.min(1, groupT / dur);
            float u = groupEase(g[2], p) * (g[1] - g[0]);
            int fi = Math.min(g[1] - 1, g[0] + (int) u);
            float f = u - (fi - g[0]);
            if (fi >= g[1]) f = 1;
            RollLogic a = fi == 0 ? animFrom : frames.get(fi - 1), b = frames.get(fi);
            // 球走过半格才换格子（果冻在球碰到时才消失），并放这一小步的特效
            int reached = fi + (f >= 0.5f || p >= 1 ? 1 : 0);
            while (applied < reached) { effects(applied == 0 ? animFrom : frames.get(applied - 1), frames.get(applied)); applied++; }
            tilesFrame = applied == 0 ? animFrom : frames.get(applied - 1);
            float nbx = a.bx + (b.bx - a.bx) * f, nby = a.by + (b.by - a.by) * f;
            ballRot += (nbx - ballX) * 2.2f;
            if (nbx != ballX) faceDir = nbx > ballX ? 1 : -1;
            ballX = nbx; ballY = nby;
            int n = Math.min(a.cx.length, crateX.length);
            for (int i = 0; i < n; i++) {
                crateX[i] = a.cx[i] + (b.cx[i] - a.cx[i]) * f;
                crateY[i] = a.cy[i] + (b.cy[i] - a.cy[i]) * f;
            }
            if (p >= 1) {
                if (g[2] == 2) { squash = 1; sound(Sfx.LAND); }
                groupIdx++; groupT = 0;
                if (groupIdx >= groups.size()) {
                    animating = false;
                    snapToCur();
                    if (cur.won) { happyT = 0; winWait = baby ? 1.3f : 1.0f; return; }
                    if (queued != 0) { int q = queued; queued = 0; doMove(q); }
                } else {
                    int nt = groups.get(groupIdx)[2];
                    if (nt == 3) sound(Sfx.FAN);
                    if (nt == 4) sound(Sfx.ICE);
                }
            }
        }

        private void effects(RollLogic a, RollLogic b) {
            for (int y = 0; y < a.h; y++)
                for (int x = 0; x < a.w; x++) {
                    char ca = a.t[y][x], cb = b.t[y][x];
                    if (ca == cb) continue;
                    float px = x + 0.5f, py = y + 0.5f;
                    if (ca == RollLogic.JELLY) { splash(px, py, Color.rgb(240, 98, 146), 14); sound(Sfx.JELLY); }
                    else if (ca == RollLogic.KEY) { splash(px, py, Color.rgb(255, 213, 79), 10); pop(px, py - 0.4f, "+🔑", Color.rgb(255, 213, 79), 0.5f); keyPulse = 1; sound(Sfx.KEY); }
                    else if (ca == RollLogic.LOCK) { splash(px, py, Color.rgb(255, 213, 79), 18); sound(Sfx.LOCK); }
                }
            if (!a.doorsOpen && b.doorsOpen) { doorT = 0; sound(Sfx.SWITCH); }
            if (b.won && !a.won) {
                splash(b.bx + 0.5f, b.by + 0.5f, Color.rgb(188, 143, 98), 20);
                pop(b.bx + 0.5f, b.by - 0.3f, "好吃！", Color.WHITE, 0.6f);
            }
        }

        private void splash(float x, float y, int color, int n) {
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 2 + random.nextFloat() * 5;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 3;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 4 == 0;
                b.size = 0.07f + random.nextFloat() * 0.06f;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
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
            cardT = Math.min(1, cardT + dt / 0.38f);
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 14 * dt;
                if (b.life <= 0) bits.remove(i);
            }
            squash = Math.max(0, squash - dt * 3.5f);
            bumpT += dt; happyT += dt; hintT += dt;
            keyPulse = Math.max(0, keyPulse - dt * 3);
            movesPulse = Math.max(0, movesPulse - dt * 4);
            doorT = Math.min(1, doorT + dt / 0.45f);
            if (state == WIN) {
                float prevT = winT;
                winT += dt;
                for (int i = starsSounded; i < winStars; i++) {
                    float at = 0.3f + i * 0.25f;
                    if (prevT < at && winT >= at) { sound(Sfx.STAR); starsSounded = i + 1; }
                }
            }
            if (state == PLAY) {
                stepAnim(dt);
                if (winWait > 0) { winWait -= dt; if (winWait <= 0) win(); }
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        // 棋盘：格子大小和左上角（虚拟坐标）
        private float cs, gx, gy;
        private float CX(float gxv) { return X(gx + gxv * cs); }
        private float CY(float gyv) { return Y(gy + gyv * cs); }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (skyH != h) {
                sky = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(255, 224, 178), Color.rgb(255, 204, 188), Color.rgb(206, 147, 216)},
                        null, Shader.TileMode.CLAMP);
                skyH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景：飘着的泡泡
            for (int i = 0; i < 9; i++) {
                float bx = (i * 211 + time * (8 + i % 3 * 4)) % 1700 - 50, by = 120 + (i * 137 % 700) + (float) Math.sin(time * 0.6f + i) * 16;
                paint.setColor(Color.argb(40, 255, 255, 255));
                c.drawCircle(X(bx), Y(by), (24 + i % 4 * 12) * s, paint);
            }

            RollLogic d = animating && tilesFrame != null ? tilesFrame : cur;
            float areaW = 1500, areaH = 680;
            cs = Math.min(110, Math.min(areaW / d.w, areaH / d.h));
            gx = (W - cs * d.w) / 2; gy = 130 + (areaH - cs * d.h) / 2;

            drawWind(c, d);
            drawTiles(c, d);
            for (int i = 0; i < crateX.length; i++) drawCrate(c, crateX[i], crateY[i]);
            drawHint(c);
            drawBall(c);
            drawBits(c);
            drawHud(c, d);
            if (state != PLAY && cardT >= 0) drawCard(c, w, h);
        }

        private void drawTiles(Canvas c, RollLogic d) {
            for (int y = 0; y < d.h; y++)
                for (int x = 0; x < d.w; x++) {
                    char t = d.t[y][x];
                    float l = CX(x), tp = CY(y), z = cs * s;
                    switch (t) {
                        case RollLogic.WALL: drawWall(c, d, x, y, l, tp, z); break;
                        case RollLogic.JELLY: drawJelly(c, l, tp, z, x, y); break;
                        case RollLogic.ICE: drawIce(c, l, tp, z); break;
                        case RollLogic.FAN_UP: case RollLogic.FAN_R: case RollLogic.FAN_L: drawFan(c, l, tp, z, t); break;
                        case RollLogic.SWITCH: drawSwitch(c, l, tp, z, d.doorsOpen); break;
                        case RollLogic.DOOR: drawDoor(c, l, tp, z, d.doorsOpen); break;
                        case RollLogic.KEY: drawEmoji(c, "🔑", l + z / 2, tp + z / 2 + (float) Math.sin(time * 3 + x) * z * 0.06f, z * 0.62f); break;
                        case RollLogic.LOCK: drawLock(c, l, tp, z); break;
                        case RollLogic.COOKIE: drawCookie(c, l, tp, z, x); break;
                    }
                }
        }

        private void drawWall(Canvas c, RollLogic d, int x, int y, float l, float tp, float z) {
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(l, tp, l + z + 0.5f, tp + z + 0.5f);
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(141, 102, 84));
            rect.set(l + z * 0.08f, tp + z * 0.1f, l + z * 0.92f, tp + z * 0.9f);
            c.drawRoundRect(rect, z * 0.12f, z * 0.12f, paint);
            paint.setColor(Color.rgb(161, 120, 100));
            c.drawCircle(l + z * 0.3f, tp + z * 0.62f, z * 0.07f, paint);
            c.drawCircle(l + z * 0.68f, tp + z * 0.4f, z * 0.05f, paint);
            if (y > 0 && d.t[y - 1][x] != RollLogic.WALL) {   // 上面是空的：长一层草
                paint.setColor(Color.rgb(124, 179, 66));
                rect.set(l - z * 0.02f, tp, l + z * 1.02f, tp + z * 0.24f);
                c.drawRoundRect(rect, z * 0.1f, z * 0.1f, paint);
                paint.setColor(Color.rgb(156, 204, 101));
                rect.set(l, tp, l + z, tp + z * 0.12f);
                c.drawRoundRect(rect, z * 0.06f, z * 0.06f, paint);
            }
        }

        private void drawJelly(Canvas c, float l, float tp, float z, int x, int y) {
            float wob = (float) Math.sin(time * 4 + x * 1.3f + y) * 0.04f;
            c.save();
            c.scale(1 + wob, 1 - wob, l + z / 2, tp + z);
            paint.setColor(Color.rgb(236, 64, 122));
            rect.set(l + z * 0.06f, tp + z * 0.1f, l + z * 0.94f, tp + z * 0.98f);
            c.drawRoundRect(rect, z * 0.24f, z * 0.24f, paint);
            paint.setColor(Color.rgb(244, 143, 177));
            rect.set(l + z * 0.1f, tp + z * 0.08f, l + z * 0.9f, tp + z * 0.86f);
            c.drawRoundRect(rect, z * 0.24f, z * 0.24f, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            rect.set(l + z * 0.2f, tp + z * 0.16f, l + z * 0.42f, tp + z * 0.3f);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(136, 14, 79));   // 小表情
            c.drawCircle(l + z * 0.38f, tp + z * 0.48f, z * 0.045f, paint);
            c.drawCircle(l + z * 0.62f, tp + z * 0.48f, z * 0.045f, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(z * 0.03f);
            rect.set(l + z * 0.42f, tp + z * 0.52f, l + z * 0.58f, tp + z * 0.64f);
            c.drawArc(rect, 0, 180, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawIce(Canvas c, float l, float tp, float z) {
            paint.setColor(Color.rgb(129, 212, 250));
            rect.set(l + z * 0.02f, tp + z * 0.02f, l + z * 0.98f, tp + z * 0.98f);
            c.drawRoundRect(rect, z * 0.1f, z * 0.1f, paint);
            paint.setColor(Color.rgb(179, 229, 252));
            rect.set(l + z * 0.08f, tp + z * 0.06f, l + z * 0.92f, tp + z * 0.5f);
            c.drawRoundRect(rect, z * 0.08f, z * 0.08f, paint);
            paint.setColor(Color.argb(200, 255, 255, 255));
            paint.setStrokeWidth(z * 0.05f);
            c.drawLine(l + z * 0.2f, tp + z * 0.7f, l + z * 0.4f, tp + z * 0.5f, paint);
            c.drawLine(l + z * 0.5f, tp + z * 0.78f, l + z * 0.62f, tp + z * 0.66f, paint);
        }

        private void drawFan(Canvas c, float l, float tp, float z, char t) {
            paint.setColor(Color.rgb(96, 125, 139));
            rect.set(l + z * 0.04f, tp + z * 0.04f, l + z * 0.96f, tp + z * 0.96f);
            c.drawRoundRect(rect, z * 0.16f, z * 0.16f, paint);
            paint.setColor(Color.rgb(176, 190, 197));
            float cxp = l + z / 2, cyp = tp + z / 2;
            c.drawCircle(cxp, cyp, z * 0.38f, paint);
            c.save();
            float ang = time * 720;
            // 扇叶：朝上吹的从侧面看是横着转，左右吹的是竖着转
            if (t == RollLogic.FAN_UP) c.scale(1, 0.5f, cxp, cyp); else c.scale(0.5f, 1, cxp, cyp);
            c.rotate(ang, cxp, cyp);
            paint.setColor(Color.rgb(77, 182, 172));
            for (int i = 0; i < 3; i++) {
                c.rotate(120, cxp, cyp);
                rect.set(cxp - z * 0.08f, cyp - z * 0.34f, cxp + z * 0.08f, cyp);
                c.drawOval(rect, paint);
            }
            c.restore();
            paint.setColor(Color.rgb(55, 71, 79));
            c.drawCircle(cxp, cyp, z * 0.07f, paint);
            // 小箭头告诉你往哪边吹
            paint.setColor(Color.WHITE);
            path.reset();
            float a = z * 0.12f;
            if (t == RollLogic.FAN_UP) { path.moveTo(cxp, tp + z * 0.02f); path.lineTo(cxp - a, tp + z * 0.16f); path.lineTo(cxp + a, tp + z * 0.16f); }
            else if (t == RollLogic.FAN_R) { path.moveTo(l + z * 0.98f, cyp); path.lineTo(l + z * 0.84f, cyp - a); path.lineTo(l + z * 0.84f, cyp + a); }
            else { path.moveTo(l + z * 0.02f, cyp); path.lineTo(l + z * 0.16f, cyp - a); path.lineTo(l + z * 0.16f, cyp + a); }
            path.close();
            c.drawPath(path, paint);
        }

        private void drawWind(Canvas c, RollLogic d) {
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int y = 0; y < d.h; y++)
                for (int x = 0; x < d.w; x++) {
                    char t = d.t[y][x];
                    if (t != RollLogic.FAN_UP && t != RollLogic.FAN_R && t != RollLogic.FAN_L) continue;
                    int dx = t == RollLogic.FAN_UP ? 0 : t == RollLogic.FAN_R ? 1 : -1, dy = t == RollLogic.FAN_UP ? -1 : 0;
                    int len = 0;
                    for (int k = 1; k < 20; k++) {
                        int xx = x + dx * k, yy = y + dy * k;
                        if (xx < 0 || yy < 0 || xx >= d.w || yy >= d.h || !d.windPass(xx, yy)) break;
                        len = k;
                    }
                    if (len == 0) continue;
                    // 淡淡的风道 + 往前飘的小风线
                    paint.setColor(Color.argb(36, 255, 255, 255));
                    if (dx == 0) rect.set(CX(x + 0.1f), CY(y - len), CX(x + 0.9f), CY(y));
                    else if (dx > 0) rect.set(CX(x + 1), CY(y + 0.1f), CX(x + 1 + len), CY(y + 0.9f));
                    else rect.set(CX(x - len), CY(y + 0.1f), CX(x), CY(y + 0.9f));
                    c.drawRoundRect(rect, cs * s * 0.3f, cs * s * 0.3f, paint);
                    paint.setStrokeWidth(cs * s * 0.05f);
                    for (int i = 0; i < len * 2; i++) {
                        float ph = (time * 2.2f + i * 0.37f + (i * 7 % 5) * 0.11f) % 1f;
                        float along = (i * 0.5f + ph * 1.2f) % len, side = 0.25f + (i * 37 % 50) / 100f;
                        int al = (int) (120 * Math.sin(ph * Math.PI));
                        paint.setColor(Color.argb(Math.max(0, al), 255, 255, 255));
                        if (dx == 0) { float yy = y - along; c.drawLine(CX(x + side), CY(yy), CX(x + side), CY(yy - 0.3f), paint); }
                        else { float xx = dx > 0 ? x + 1 + along : x - along; c.drawLine(CX(xx), CY(y + side), CX(xx + dx * 0.3f), CY(y + side), paint); }
                    }
                }
        }

        private void drawSwitch(Canvas c, float l, float tp, float z, boolean on) {
            paint.setColor(Color.rgb(84, 110, 122));
            rect.set(l + z * 0.08f, tp + z * 0.8f, l + z * 0.92f, tp + z);
            c.drawRoundRect(rect, z * 0.06f, z * 0.06f, paint);
            float hgt = on ? z * 0.06f : z * 0.18f;
            paint.setColor(on ? Color.rgb(102, 187, 106) : Color.rgb(239, 83, 80));
            rect.set(l + z * 0.2f, tp + z * 0.8f - hgt, l + z * 0.8f, tp + z * 0.84f);
            c.drawRoundRect(rect, z * 0.08f, z * 0.08f, paint);
        }

        private void drawDoor(Canvas c, float l, float tp, float z, boolean open) {
            float k = open ? 1 - easeOutCubic(doorT) : 1;   // 打开：栏杆缩上去
            paint.setColor(Color.rgb(69, 90, 100));
            rect.set(l, tp, l + z, tp + z * 0.12f);
            c.drawRect(rect, paint);
            if (k <= 0.01f) return;
            float bh = z * 0.88f * k;
            paint.setColor(Color.rgb(255, 167, 38));
            for (int i = 0; i < 4; i++) {
                float bxp = l + z * (0.14f + i * 0.22f);
                rect.set(bxp, tp + z * 0.1f, bxp + z * 0.12f, tp + z * 0.1f + bh);
                c.drawRoundRect(rect, z * 0.05f, z * 0.05f, paint);
            }
            paint.setColor(Color.rgb(239, 108, 0));
            rect.set(l + z * 0.08f, tp + z * 0.1f + bh * 0.45f, l + z * 0.92f, tp + z * 0.1f + bh * 0.45f + z * 0.08f);
            c.drawRoundRect(rect, z * 0.04f, z * 0.04f, paint);
        }

        private void drawLock(Canvas c, float l, float tp, float z) {
            paint.setColor(Color.rgb(255, 202, 40));
            rect.set(l + z * 0.04f, tp + z * 0.04f, l + z * 0.96f, tp + z * 0.96f);
            c.drawRoundRect(rect, z * 0.14f, z * 0.14f, paint);
            paint.setColor(Color.rgb(255, 160, 0));
            rect.set(l + z * 0.1f, tp + z * 0.1f, l + z * 0.9f, tp + z * 0.9f);
            c.drawRoundRect(rect, z * 0.1f, z * 0.1f, paint);
            drawEmoji(c, "🔒", l + z / 2, tp + z / 2, z * 0.6f);
        }

        private void drawCookie(Canvas c, float l, float tp, float z, int x) {
            float bob = (float) Math.sin(time * 2.5f + x) * z * 0.06f;
            float glow = 0.5f + 0.5f * (float) Math.sin(time * 3);
            paint.setColor(Color.argb((int) (60 + 50 * glow), 255, 241, 118));
            c.drawCircle(l + z / 2, tp + z / 2 + bob, z * 0.48f, paint);
            float cxp = l + z / 2, cyp = tp + z / 2 + bob, r = z * 0.36f;
            paint.setColor(Color.rgb(188, 125, 60));
            c.drawCircle(cxp, cyp, r, paint);
            paint.setColor(Color.rgb(215, 155, 85));
            c.drawCircle(cxp - r * 0.08f, cyp - r * 0.08f, r * 0.86f, paint);
            paint.setColor(Color.rgb(93, 64, 55));
            c.drawCircle(cxp - r * 0.4f, cyp - r * 0.3f, r * 0.12f, paint);
            c.drawCircle(cxp + r * 0.3f, cyp - r * 0.4f, r * 0.1f, paint);
            c.drawCircle(cxp + r * 0.1f, cyp + r * 0.2f, r * 0.13f, paint);
            c.drawCircle(cxp - r * 0.35f, cyp + r * 0.4f, r * 0.09f, paint);
            c.drawCircle(cxp + r * 0.5f, cyp + r * 0.25f, r * 0.08f, paint);
        }

        private void drawCrate(Canvas c, float x, float y) {
            float l = CX(x), tp = CY(y), z = cs * s;
            paint.setColor(Color.rgb(141, 85, 36));
            rect.set(l + z * 0.04f, tp + z * 0.04f, l + z * 0.96f, tp + z);
            c.drawRoundRect(rect, z * 0.1f, z * 0.1f, paint);
            paint.setColor(Color.rgb(205, 133, 63));
            rect.set(l + z * 0.04f, tp + z * 0.02f, l + z * 0.96f, tp + z * 0.92f);
            c.drawRoundRect(rect, z * 0.1f, z * 0.1f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(z * 0.07f);
            paint.setColor(Color.rgb(160, 100, 45));
            rect.set(l + z * 0.18f, tp + z * 0.16f, l + z * 0.82f, tp + z * 0.78f);
            c.drawRect(rect, paint);
            c.drawLine(l + z * 0.18f, tp + z * 0.16f, l + z * 0.82f, tp + z * 0.78f, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawBall(Canvas c) {
            float z = cs * s;
            float bump = 0;
            if (bumpT < 0.3f) bump = (float) Math.sin(bumpT / 0.3f * Math.PI) * 0.16f * bumpDir;
            float cxp = CX(ballX + 0.5f + bump), r = z * 0.4f;
            float bottom = CY(ballY + 1);
            float hop = 0;
            if (happyT < 1.2f) hop = Math.abs((float) Math.sin(happyT * Math.PI * 2.5f)) * (1 - happyT / 1.2f) * z * 0.5f;
            float sq = squash > 0 ? (float) Math.sin(squash * Math.PI) * 0.22f * squash : 0;
            float cyp = bottom - r - hop;
            // 影子
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(cxp - r * 0.8f, bottom - r * 0.16f, cxp + r * 0.8f, bottom + r * 0.04f);
            c.drawOval(rect, paint);
            c.save();
            c.scale(1 + sq, 1 - sq, cxp, bottom - hop);
            paint.setColor(Color.rgb(255, 143, 0));
            c.drawCircle(cxp, cyp, r, paint);
            paint.setColor(Color.rgb(255, 183, 77));
            c.drawCircle(cxp - r * 0.06f, cyp - r * 0.06f, r * 0.9f, paint);
            // 滚动时转动的小圆点花纹
            for (int i = 0; i < 3; i++) {
                double a = ballRot + i * Math.PI * 2 / 3;
                paint.setColor(Color.argb(110, 255, 224, 130));
                c.drawCircle(cxp + (float) Math.cos(a) * r * 0.62f, cyp + (float) Math.sin(a) * r * 0.62f, r * 0.13f, paint);
            }
            paint.setColor(Color.argb(170, 255, 255, 255));
            rect.set(cxp - r * 0.6f, cyp - r * 0.72f, cxp - r * 0.1f, cyp - r * 0.42f);
            c.drawOval(rect, paint);
            // 脸：眼睛朝着滚的方向
            float ex = faceDir * r * 0.16f;
            boolean happy = happyT < 1.4f;
            paint.setColor(Color.rgb(62, 39, 35));
            if (happy) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(r * 0.1f);
                rect.set(cxp + ex - r * 0.42f, cyp - r * 0.18f, cxp + ex - r * 0.14f, cyp + r * 0.08f);
                c.drawArc(rect, 180, 180, false, paint);
                rect.set(cxp + ex + r * 0.14f, cyp - r * 0.18f, cxp + ex + r * 0.42f, cyp + r * 0.08f);
                c.drawArc(rect, 180, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                float blink = (time % 3.2f) < 0.12f ? 0.2f : 1f;
                rect.set(cxp + ex - r * 0.36f, cyp - r * 0.14f * blink - r * 0.04f, cxp + ex - r * 0.16f, cyp + r * 0.14f * blink - r * 0.04f);
                c.drawOval(rect, paint);
                rect.set(cxp + ex + r * 0.16f, cyp - r * 0.14f * blink - r * 0.04f, cxp + ex + r * 0.36f, cyp + r * 0.14f * blink - r * 0.04f);
                c.drawOval(rect, paint);
            }
            paint.setColor(Color.rgb(255, 112, 67));
            c.drawCircle(cxp + ex - r * 0.48f, cyp + r * 0.2f, r * 0.1f, paint);
            c.drawCircle(cxp + ex + r * 0.48f, cyp + r * 0.2f, r * 0.1f, paint);
            paint.setColor(Color.rgb(62, 39, 35));
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(r * 0.08f);
            rect.set(cxp + ex - r * 0.16f, cyp + r * 0.08f, cxp + ex + r * 0.16f, cyp + r * (happy ? 0.4f : 0.3f));
            c.drawArc(rect, 10, 160, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawHint(Canvas c) {
            if (hintT > 2.6f || state != PLAY || animating) return;
            float z = cs * s;
            float fade = hintT < 2.2f ? 1 : 1 - (hintT - 2.2f) / 0.4f;
            float in = easeOutBack(Math.min(1, hintT / 0.35f));
            if (hintDir == 0) {   // 走不通了：提示撤销
                float cxp = CX(ballX + 0.5f), cyp = CY(ballY - 0.55f);
                c.save(); c.scale(in, in, cxp, cyp);
                paint.setColor(Color.argb((int) (220 * fade), 255, 255, 255));
                c.drawCircle(cxp, cyp, z * 0.36f, paint);
                emoji.setAlpha((int) (255 * fade));
                drawEmoji(c, "↩️", cxp, cyp, z * 0.46f);
                emoji.setAlpha(255);
                c.restore();
                return;
            }
            // 半透明的小球往那边滚过去 + 一跳一跳的大箭头
            float k = (hintT % 1.1f) / 1.1f;
            float gxp = CX(ballX + 0.5f + hintDir * easeInOutCubic(Math.min(1, k * 1.4f))), gyp = CY(ballY + 0.5f);
            paint.setColor(Color.argb((int) (90 * fade * (1 - k)), 255, 183, 77));
            c.drawCircle(gxp, gyp, z * 0.4f, paint);
            float ax = CX(ballX + 0.5f + hintDir * 0.95f) + hintDir * (float) Math.abs(Math.sin(hintT * 6)) * z * 0.12f, ay = CY(ballY - 0.25f);
            c.save(); c.scale(in, in, ax, ay);
            paint.setColor(Color.argb((int) (240 * fade), 255, 235, 59));
            path.reset();
            path.moveTo(ax + hintDir * z * 0.38f, ay);
            path.lineTo(ax, ay - z * 0.3f);
            path.lineTo(ax, ay - z * 0.12f);
            path.lineTo(ax - hintDir * z * 0.32f, ay - z * 0.12f);
            path.lineTo(ax - hintDir * z * 0.32f, ay + z * 0.12f);
            path.lineTo(ax, ay + z * 0.12f);
            path.lineTo(ax, ay + z * 0.3f);
            path.close();
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(z * 0.04f);
            paint.setColor(Color.argb((int) (200 * fade), 230, 81, 0));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawBits(Canvas c) {
            float z = cs * s;
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(z * 0.3f);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", CX(b.x), CY(b.y) + z * 0.1f, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(CX(b.x), CY(b.y), b.size * z, paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 0.7f * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * z);
                c.save();
                c.scale(k, k, CX(p.x), CY(y));
                text.setColor(Color.argb((int) (a * 0.4f), 0, 0, 0));
                c.drawText(p.s, CX(p.x) + 3 * s, CY(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, CX(p.x), CY(y), text);
                c.restore();
            }
        }

        private void drawEmoji(Canvas c, String e, float x, float y, float size) {
            emoji.setTextSize(size);
            c.drawText(e, x, y + size * 0.36f, emoji);
        }

        // ------------------------------------------------------------ HUD 和卡片

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        /** 固定宽度的胶囊，文字靠左，数字变化时不左右晃。 */
        private void pill(Canvas c, float left, float cy, String str, float size, int fg, float pwFixed, float k) {
            text.setTextSize(size);
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, left + pwFixed / 2, cy);
            paint.setColor(Color.argb(90, 60, 20, 60));
            rect.set(left, cy - ph / 2, left + pwFixed, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(str, left + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void drawHud(Canvas c, RollLogic d) {
            if (state == TITLE) return;
            float size = 40 * s, cy = Y(58), left = X(40);
            String a = "第 " + (level + 1) + " 关";
            float wa = pw("第 88 关", size);
            pill(c, left, cy, a, size, Color.rgb(255, 241, 118), wa, 1);
            String b = "👣 " + moves;
            float wb = pw("👣 888", size);
            pill(c, left + wa + 16 * s, cy, b, size, Color.WHITE, wb, 1 + 0.06f * (float) Math.sin(movesPulse * Math.PI));
            String st = "⭐ " + par[level];
            float wst = pw("⭐ 88", size);
            pill(c, left + wa + wb + 32 * s, cy, st, size, Color.rgb(255, 213, 79), wst, 1);
            float rx = X(1560);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, rx - wbb, cy, bs, size, Color.rgb(255, 205, 210), wbb, 1);
                rx -= wbb + 16 * s;
            }
            boolean hasKeys = d.keys > 0;
            for (int y = 0; y < d.h && !hasKeys; y++) for (int x = 0; x < d.w; x++) if (d.t[y][x] == RollLogic.KEY || d.t[y][x] == RollLogic.LOCK) hasKeys = true;
            if (hasKeys) {
                String ks = "🔑 " + d.keys;
                float wk = pw("🔑 8", size);
                pill(c, rx - wk, cy, ks, size, Color.rgb(255, 213, 79), wk, 1 + 0.12f * (float) Math.sin(keyPulse * Math.PI));
            }
            // 底部按键说明：图标为主
            text.setTextSize(30 * s);
            text.setColor(Color.argb(200, 74, 20, 80));
            c.drawText("◀ ▶ 滚动　　OK ↩ 撤销　　▼ 💡 提示" + (baby ? "" : "（少一颗星）") + "　　返回 ☰ 菜单", X(800), Y(872), text);
        }

        private void drawCard(Canvas c, int vw, int vh) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (120 * Math.min(1, t * 1.5f)), 30, 0, 40));
            c.drawRect(0, 0, vw, vh, paint);
            float e = easeOutBack(t);
            float cw = 1180 * s, ch = 640 * s, cx = X(800), cy = Y(470), rad = 40 * s;
            c.save();
            c.translate(0, (1 - e) * vh * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 74, 35, 90));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float top = cy - ch / 2;
            String hint;
            if (state == TITLE) {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(78 * s);
                c.drawText("滚滚球闯关", cx + 40 * s, top + 100 * s, text);
                drawMiniBall(c, cx - 250 * s, top + 74 * s, 38 * s);
                drawEmoji(c, "🍪", cx + 300 * s, top + 74 * s, 64 * s);
                drawLevelGrid(c, cx, top + 150 * s, cw);
                text.setTextSize(36 * s);
                text.setColor(Color.WHITE);
                c.drawText("第 " + (level + 1) + " 关 · " + RollLogic.NAMES[level], cx, top + ch * 0.74f, text);
                hint = "◀ ▶ 选关　　OK 开始";
            } else if (state == MENU) {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(78 * s);
                c.drawText("休息一下", cx, top + 110 * s, text);
                String[] items = {"▶ 继续", "↺ 重玩", "☰ 选关"};
                float iw = 300 * s, ih = 110 * s, iy = top + 200 * s;
                float target = cx + (menuSel - 1) * iw * 1.12f;
                if (selX < 0) selX = target;
                selX += (target - selX) * 0.25f;   // 高亮框缓动滑过去
                for (int i = 0; i < 3; i++) {
                    float ix = cx + (i - 1) * iw * 1.12f;
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(ix - iw / 2, iy, ix + iw / 2, iy + ih);
                    c.drawRoundRect(rect, ih / 2, ih / 2, paint);
                }
                paint.setColor(Color.rgb(255, 213, 79));
                rect.set(selX - iw / 2, iy, selX + iw / 2, iy + ih);
                c.drawRoundRect(rect, ih / 2, ih / 2, paint);
                for (int i = 0; i < 3; i++) {
                    float ix = cx + (i - 1) * iw * 1.12f;
                    text.setColor(i == menuSel ? Color.rgb(74, 35, 90) : Color.WHITE);
                    text.setTextSize(48 * s);
                    c.drawText(items[i], ix, iy + ih * 0.65f, text);
                }
                text.setTextSize(36 * s);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("第 " + (level + 1) + " 关 · 已滚 " + moves + " 步", cx, top + ch * 0.62f, text);
                hint = "◀ ▶ 选择　OK 确定　再按返回 退出";
            } else {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(82 * s);
                c.drawText(level + 1 < levelCount ? "吃到饼干啦！" : "全部通关！🎉", cx, top + 110 * s, text);
                for (int i = 0; i < 3; i++) {   // 星星一颗一颗弹出来
                    float sp = (winT - 0.3f - i * 0.25f) / 0.3f;
                    if (sp <= 0) continue;
                    float sk = easeOutBack(Math.min(1, sp));
                    float sx = cx + (i - 1) * 130 * s, sy = top + 250 * s;
                    c.save();
                    c.scale(sk, sk, sx, sy);
                    drawEmoji(c, i < winStars ? "⭐" : "☆", sx, sy, 100 * s);
                    c.restore();
                }
                text.setTextSize(40 * s);
                text.setColor(Color.WHITE);
                c.drawText("👣 " + moves + "　　⭐ " + par[level] + (newBest ? "　新纪录！" : ""), cx, top + 380 * s, text);
                if (winStars < 3) {
                    text.setTextSize(30 * s);
                    text.setColor(Color.argb(190, 255, 255, 255));
                    c.drawText(hintUsed && !baby ? "不看提示，就能拿三颗星" : "步数再少一点，就能拿三颗星", cx, top + 430 * s, text);
                }
                hint = level + 1 < levelCount ? "OK 下一关　　返回 选关" : "OK 回到第一关";
            }
            text.setTextSize(30 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, top + ch * 0.84f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(42 * s);
            c.drawText(hint, cx, top + ch * 0.95f, text);
            c.restore();
        }

        private void drawMiniBall(Canvas c, float x, float y, float r) {
            float b = (float) Math.abs(Math.sin(time * 3)) * r * 0.3f;
            paint.setColor(Color.rgb(255, 143, 0));
            c.drawCircle(x, y - b, r, paint);
            paint.setColor(Color.rgb(255, 183, 77));
            c.drawCircle(x - r * 0.06f, y - b - r * 0.06f, r * 0.9f, paint);
            paint.setColor(Color.rgb(62, 39, 35));
            c.drawCircle(x - r * 0.25f, y - b - r * 0.05f, r * 0.1f, paint);
            c.drawCircle(x + r * 0.25f, y - b - r * 0.05f, r * 0.1f, paint);
        }

        private void drawLevelGrid(Canvas c, float cx, float top, float cw) {
            int cols = 13, n = levelCount;
            if (n <= 12) cols = 6;
            float tw = (cw * 0.92f) / cols, th = Math.min(tw * 0.92f, 120 * s);
            float x0 = cx - tw * cols / 2;
            float stx = x0 + (level % cols) * tw, sty = top + (level / cols) * th * 1.1f;
            if (selX < 0) { selX = stx; selY = sty; }
            selX += (stx - selX) * 0.25f; selY += (sty - selY) * 0.25f;   // 选框缓动滑过去
            paint.setColor(Color.WHITE);
            rect.set(selX + tw * 0.04f - 5 * s, selY - 5 * s, selX + tw * 0.96f + 5 * s, selY + th + 5 * s);
            c.drawRoundRect(rect, th * 0.22f, th * 0.22f, paint);
            for (int i = 0; i < n; i++) {
                float tx = x0 + (i % cols) * tw, ty = top + (i / cols) * th * 1.1f;
                boolean open = i <= unlocked, sel = i == level;
                paint.setColor(sel ? Color.rgb(255, 213, 79) : open ? Color.argb(70, 255, 255, 255) : Color.argb(30, 255, 255, 255));
                rect.set(tx + tw * 0.04f, ty, tx + tw * 0.96f, ty + th);
                c.drawRoundRect(rect, th * 0.2f, th * 0.2f, paint);
                int st = prefs.getInt("stars" + i + sfxKey, 0);
                if (open) {
                    text.setColor(sel ? Color.rgb(74, 35, 90) : Color.WHITE);
                    text.setTextSize(th * 0.42f);
                    c.drawText(String.valueOf(i + 1), tx + tw / 2, ty + th * (st > 0 ? 0.5f : 0.64f), text);
                    if (st > 0) {
                        emoji.setTextSize(th * 0.2f);
                        c.drawText(starStr(st), tx + tw / 2, ty + th * 0.86f, emoji);
                    }
                } else drawEmoji(c, "🔒", tx + tw / 2, ty + th / 2, th * 0.38f);
            }
        }

        private float selY;

        private static String starStr(int n) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 3; i++) sb.append(i < n ? "⭐" : "☆");
            return sb.toString();
        }
    }
}
