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


        private final boolean baby = KidCare.baby();
        private final String sfxKey = baby ? "_baby" : "";
        private final int levelCount = baby ? BABY_LEVELS : RollLogic.LEVELS.length;
        private final int[] par = new int[RollLogic.LEVELS.length];

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui = new Ui();
        private final Toon mascot = new Toon();   // 卡片上的小吉祥物
        private final float[] menuK = new float[3];
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Random random = new Random();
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
            mascot.hairStyle = Toon.HAIR_PIGTAIL; mascot.hair = 0xFF4E342E; mascot.shirt = 0xFFFF8F00; mascot.pants = 0xFF8E6CEF;
            mascot.skirt = true; mascot.shoes = 0xFFFFFFFF;
            mascot.rebuild();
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
            ui.fx.clear();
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

        private void showCard(int st) { state = st; cardT = 0; selX = -1; winT = 0; starsSounded = 0; mascot.poke(); }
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
                    mascot.poke();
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
                    else if (ca == RollLogic.KEY) { splash(px, py, Color.rgb(255, 213, 79), 10); pop(px, py - 0.4f, "+🔑", 0xFFFFA000, 0.5f); keyPulse = 1; sound(Sfx.KEY); }
                    else if (ca == RollLogic.LOCK) { splash(px, py, Color.rgb(255, 213, 79), 18); sound(Sfx.LOCK); }
                }
            if (!a.doorsOpen && b.doorsOpen) { doorT = 0; sound(Sfx.SWITCH); }
            if (b.won && !a.won) {
                splash(b.bx + 0.5f, b.by + 0.5f, Color.rgb(188, 143, 98), 20);
                pop(b.bx + 0.5f, b.by - 0.3f, "好吃！", 0xFFFF8F00, 0.6f);
            }
        }

        /** 格子坐标 → 虚拟坐标，交给 ui.fx。 */
        private void splash(float x, float y, int color, int n) {
            float vx = gx + x * cs, vy = gy + y * cs;
            ui.fx.burst(vx, vy, color, n - n / 4, Ui.Fx.DOT);
            ui.fx.burst(vx, vy, color, n / 4, Ui.Fx.STAR);
        }

        private void pop(float x, float y, String s, int color, float size) {
            ui.fx.text(gx + x * cs, gy + y * cs, s, color, size * cs);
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
            cardT = Math.min(10, cardT + dt);
            ui.fx.update(dt);
            for (int i = 0; i < 3; i++) menuK[i] = Ui.approach(menuK[i], state == MENU && i == menuSel ? 1 : 0, 14, dt);
            mascot.pose = state == WIN ? Toon.HAPPY : state == MENU ? Toon.SIT : Toon.WAVE;
            mascot.update(dt);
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
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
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
            ui.fx.draw(c);
            drawHud(c, d);
            if (state != PLAY && cardT >= 0) drawCard(c);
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
            float o = z * 0.035f;
            paint.setColor(Toon.OUTLINE);
            rect.set(l + z * 0.1f - o, tp + z * 0.08f - o, l + z * 0.9f + o, tp + z * 0.98f + o);
            c.drawRoundRect(rect, z * 0.24f + o, z * 0.24f + o, paint);
            paint.setColor(Color.rgb(236, 64, 122));
            rect.set(l + z * 0.1f, tp + z * 0.1f, l + z * 0.9f, tp + z * 0.98f);
            c.drawRoundRect(rect, z * 0.24f, z * 0.24f, paint);
            paint.setColor(Color.rgb(244, 143, 177));
            rect.set(l + z * 0.1f, tp + z * 0.08f, l + z * 0.9f, tp + z * 0.86f);
            c.drawRoundRect(rect, z * 0.24f, z * 0.24f, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            rect.set(l + z * 0.2f, tp + z * 0.16f, l + z * 0.42f, tp + z * 0.3f);
            c.drawOval(rect, paint);
            paint.setColor(Toon.OUTLINE);   // 小表情
            c.drawCircle(l + z * 0.38f, tp + z * 0.48f, z * 0.045f, paint);
            c.drawCircle(l + z * 0.62f, tp + z * 0.48f, z * 0.045f, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(z * 0.03f);
            rect.set(l + z * 0.42f, tp + z * 0.52f, l + z * 0.58f, tp + z * 0.64f);
            c.drawArc(rect, 0, 180, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawIce(Canvas c, float l, float tp, float z) {
            paint.setColor(Toon.OUTLINE);
            rect.set(l, tp, l + z, tp + z);
            c.drawRoundRect(rect, z * 0.12f, z * 0.12f, paint);
            paint.setColor(Color.rgb(129, 212, 250));
            rect.set(l + z * 0.035f, tp + z * 0.035f, l + z * 0.965f, tp + z * 0.965f);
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
            paint.setColor(Toon.OUTLINE);
            rect.set(l + z * 0.01f, tp + z * 0.01f, l + z * 0.99f, tp + z * 0.99f);
            c.drawRoundRect(rect, z * 0.18f, z * 0.18f, paint);
            paint.setColor(Color.rgb(96, 125, 139));
            rect.set(l + z * 0.045f, tp + z * 0.045f, l + z * 0.955f, tp + z * 0.955f);
            c.drawRoundRect(rect, z * 0.16f, z * 0.16f, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(l + z * 0.12f, tp + z * 0.08f, l + z * 0.88f, tp + z * 0.16f);
            c.drawRoundRect(rect, z * 0.04f, z * 0.04f, paint);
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
            float o = z * 0.035f, hgt = on ? z * 0.06f : z * 0.18f;
            paint.setColor(Toon.OUTLINE);
            rect.set(l + z * 0.2f - o, tp + z * 0.8f - hgt - o, l + z * 0.8f + o, tp + z * 0.84f);
            c.drawRoundRect(rect, z * 0.08f + o, z * 0.08f + o, paint);
            rect.set(l + z * 0.08f - o, tp + z * 0.8f - o, l + z * 0.92f + o, tp + z);
            c.drawRoundRect(rect, z * 0.06f + o, z * 0.06f + o, paint);
            paint.setColor(on ? Color.rgb(102, 187, 106) : Color.rgb(239, 83, 80));
            rect.set(l + z * 0.2f, tp + z * 0.8f - hgt, l + z * 0.8f, tp + z * 0.84f);
            c.drawRoundRect(rect, z * 0.08f, z * 0.08f, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));
            rect.set(l + z * 0.27f, tp + z * 0.8f - hgt + z * 0.02f, l + z * 0.45f, tp + z * 0.8f - hgt + z * 0.05f);
            c.drawRoundRect(rect, z * 0.02f, z * 0.02f, paint);
            paint.setColor(Color.rgb(84, 110, 122));
            rect.set(l + z * 0.08f, tp + z * 0.8f, l + z * 0.92f, tp + z - o);
            c.drawRoundRect(rect, z * 0.06f, z * 0.06f, paint);
        }

        private void drawDoor(Canvas c, float l, float tp, float z, boolean open) {
            float k = open ? 1 - easeOutCubic(doorT) : 1;   // 打开：栏杆缩上去
            paint.setColor(Color.rgb(69, 90, 100));
            rect.set(l, tp, l + z, tp + z * 0.12f);
            c.drawRect(rect, paint);
            if (k <= 0.01f) return;
            float bh = z * 0.88f * k;
            float o = z * 0.03f;
            for (int i = 0; i < 4; i++) {
                float bxp = l + z * (0.14f + i * 0.22f);
                paint.setColor(Toon.OUTLINE);
                rect.set(bxp - o, tp + z * 0.1f, bxp + z * 0.12f + o, tp + z * 0.1f + bh + o);
                c.drawRoundRect(rect, z * 0.05f + o, z * 0.05f + o, paint);
                paint.setColor(Color.rgb(255, 167, 38));
                rect.set(bxp, tp + z * 0.1f, bxp + z * 0.12f, tp + z * 0.1f + bh);
                c.drawRoundRect(rect, z * 0.05f, z * 0.05f, paint);
                paint.setColor(Color.argb(110, 255, 255, 255));
                rect.set(bxp + z * 0.02f, tp + z * 0.14f, bxp + z * 0.05f, tp + z * 0.1f + bh * 0.8f);
                c.drawRoundRect(rect, z * 0.02f, z * 0.02f, paint);
            }
            paint.setColor(Toon.OUTLINE);
            rect.set(l + z * 0.08f - o, tp + z * 0.1f + bh * 0.45f - o, l + z * 0.92f + o, tp + z * 0.1f + bh * 0.45f + z * 0.08f + o);
            c.drawRoundRect(rect, z * 0.04f + o, z * 0.04f + o, paint);
            paint.setColor(Color.rgb(239, 108, 0));
            rect.set(l + z * 0.08f, tp + z * 0.1f + bh * 0.45f, l + z * 0.92f, tp + z * 0.1f + bh * 0.45f + z * 0.08f);
            c.drawRoundRect(rect, z * 0.04f, z * 0.04f, paint);
        }

        private void drawLock(Canvas c, float l, float tp, float z) {
            paint.setColor(Toon.OUTLINE);
            rect.set(l + z * 0.005f, tp + z * 0.005f, l + z * 0.995f, tp + z * 0.995f);
            c.drawRoundRect(rect, z * 0.17f, z * 0.17f, paint);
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
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(cxp, cyp, r + z * 0.035f, paint);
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
            paint.setColor(Color.argb(130, 255, 255, 255));
            rect.set(cxp - r * 0.62f, cyp - r * 0.7f, cxp - r * 0.18f, cyp - r * 0.46f);
            c.drawOval(rect, paint);
        }

        private void drawCrate(Canvas c, float x, float y) {
            float l = CX(x), tp = CY(y), z = cs * s;
            float o = z * 0.035f;
            paint.setColor(Toon.OUTLINE);
            rect.set(l + z * 0.04f - o, tp + z * 0.02f - o, l + z * 0.96f + o, tp + z);
            c.drawRoundRect(rect, z * 0.1f + o, z * 0.1f + o, paint);
            paint.setColor(Color.rgb(160, 96, 40));
            rect.set(l + z * 0.04f, tp + z * 0.04f, l + z * 0.96f, tp + z - o);
            c.drawRoundRect(rect, z * 0.1f, z * 0.1f, paint);
            paint.setColor(Color.rgb(205, 133, 63));
            rect.set(l + z * 0.04f, tp + z * 0.02f, l + z * 0.96f, tp + z * 0.88f);
            c.drawRoundRect(rect, z * 0.1f, z * 0.1f, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(l + z * 0.1f, tp + z * 0.06f, l + z * 0.9f, tp + z * 0.12f);
            c.drawRoundRect(rect, z * 0.03f, z * 0.03f, paint);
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
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(cxp, cyp, r + z * 0.035f, paint);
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
            paint.setColor(Toon.OUTLINE);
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
            paint.setColor(Toon.OUTLINE);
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

        private void drawEmoji(Canvas c, String e, float x, float y, float size) {
            emoji.setTextSize(size);
            Emo.text(c, e, x, y + size * 0.36f, emoji);
        }

        // ------------------------------------------------------------ HUD 和卡片

        private void drawHud(Canvas c, RollLogic d) {
            if (state == TITLE) return;
            ui.pill(c, 30, 24, 250, "🏁", "第 " + (level + 1) + " 关", 0xFFAB47BC, 0);
            ui.pill(c, 300, 24, 210, "👣", String.valueOf(moves), 0xFFFF9F43, movesPulse);
            ui.pill(c, 530, 24, 180, "⭐", String.valueOf(par[level]), 0xFFFFB300, 0);
            float rx = 1570;
            if (baby) { ui.pill(c, rx - 270, 24, 270, "👶", "宝宝模式", 0xFFFF8FB1, 0); rx -= 290; }
            boolean hasKeys = d.keys > 0;
            for (int y = 0; y < d.h && !hasKeys; y++) for (int x = 0; x < d.w; x++) if (d.t[y][x] == RollLogic.KEY || d.t[y][x] == RollLogic.LOCK) hasKeys = true;
            if (hasKeys) ui.pill(c, rx - 170, 24, 170, "🔑", String.valueOf(d.keys), 0xFFFFA000, keyPulse);
            // 底部按键说明：图标为主
            ui.center(c, "◀ ▶ 滚动　　OK ↩ 撤销　　▼ 💡 提示" + (baby ? "" : "（少一颗星）") + "　　返回 ☰ 菜单", 800, 872, 30, Color.argb(200, 74, 20, 80));
        }

        private static final int SOFT = 0xFF6D5A63, GO = 0xFF43A047;

        private void drawCard(Canvas c) {
            float t = Math.max(0, cardT);
            String sound = "▲ 音乐：" + (musicOn ? "开" : "关"), sfxS = "▼ 音效：" + (soundOn ? "开" : "关");
            if (state == TITLE) {
                ui.beginCard(c, t, 1180, 660, 0xFFFF8F00);
                ui.title(c, "滚滚球闯关", 830, 212, 76, 0xFFFF8F00);
                drawMiniBall(c, ui.X(520), ui.Y(186), 36 * s);
                drawEmoji(c, "🍪", ui.X(1130), ui.Y(186), 60 * s);
                drawLevelGrid(c, 800, 255, 1180);
                ui.center(c, "第 " + (level + 1) + " 关 · " + RollLogic.NAMES[level], 800, 590, 36, Ui.INK);
                ui.hints(c, 655, sound, sfxS);
                ui.title(c, "◀ ▶ 选关　　OK 开始", 800, 740, 42, GO);
                mascot.draw(c, ui.X(300), ui.Y(760), 150 * s);
            } else if (state == MENU) {
                ui.beginCard(c, t, 1000, 560, 0xFFAB47BC);
                ui.title(c, "休息一下", 800, 280, 78, 0xFFFF8F00);
                String[] items = {"▶ 继续", "↺ 重玩", "☰ 选关"};
                int[] cols = {0xFF66BB6A, 0xFFFFA726, 0xFF42A5F5};
                for (int i = 0; i < 3; i++) ui.button(c, 800 + (i - 1) * 315, 400, 280, 100, items[i], cols[i], menuK[i]);
                ui.center(c, "第 " + (level + 1) + " 关 · 已滚 " + moves + " 步", 800, 508, 34, Ui.INK);
                ui.hints(c, 585, sound, sfxS);
                ui.title(c, "◀ ▶ 选择　OK 确定　再按返回 退出", 810, 668, 34, GO);
                mascot.draw(c, ui.X(370), ui.Y(715), 140 * s);
            } else {
                ui.beginCard(c, t, 1000, 600, 0xFFFFB300);
                ui.title(c, level + 1 < levelCount ? "吃到饼干啦！" : "全部通关！🎉", 800, 255, 78, 0xFFFF8F00);
                ui.stars(c, 800, 350, winStars, 3, winT);
                ui.center(c, "👣 " + moves + "　　⭐ " + par[level] + (newBest ? "　新纪录！" : ""), 800, 462, 40, Ui.INK);
                if (winStars < 3)
                    ui.center(c, hintUsed && !baby ? "不看提示，就能拿三颗星" : "步数再少一点，就能拿三颗星", 800, 512, 30, SOFT);
                ui.hints(c, 592, sound, sfxS);
                ui.title(c, level + 1 < levelCount ? "OK 下一关　　返回 选关" : "OK 回到第一关", 800, 682, 42, GO);
                mascot.draw(c, ui.X(380), ui.Y(735), 150 * s);
            }
            ui.endCard(c);
        }

        private void drawMiniBall(Canvas c, float x, float y, float r) {
            float b = (float) Math.abs(Math.sin(time * 3)) * r * 0.3f;
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(x, y - b, r * 1.1f, paint);
            paint.setColor(Color.rgb(255, 143, 0));
            c.drawCircle(x, y - b, r, paint);
            paint.setColor(Color.rgb(255, 183, 77));
            c.drawCircle(x - r * 0.06f, y - b - r * 0.06f, r * 0.9f, paint);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(x - r * 0.4f, y - b - r * 0.45f, r * 0.16f, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(x - r * 0.25f, y - b - r * 0.05f, r * 0.1f, paint);
            c.drawCircle(x + r * 0.25f, y - b - r * 0.05f, r * 0.1f, paint);
        }

        /** 选关格子（虚拟坐标）：cx 中线，top 顶边，cw 卡片宽。 */
        private void drawLevelGrid(Canvas c, float cx, float top, float cw) {
            int cols = 13, n = levelCount;
            if (n <= 12) cols = 6;
            float tw = (cw * 0.92f) / cols, th = Math.min(tw * 0.92f, 120);
            float x0 = cx - tw * cols / 2;
            float stx = x0 + (level % cols) * tw, sty = top + (level / cols) * th * 1.1f;
            if (selX < 0) { selX = stx; selY = sty; }
            selX += (stx - selX) * 0.25f; selY += (sty - selY) * 0.25f;   // 选框缓动滑过去
            paint.setColor(Color.argb(150, 255, 143, 0));
            rect.set(ui.X(selX + tw * 0.04f - 9), ui.Y(selY - 9), ui.X(selX + tw * 0.96f + 9), ui.Y(selY + th + 9));
            c.drawRoundRect(rect, th * 0.28f * s, th * 0.28f * s, paint);
            for (int i = 0; i < n; i++) {
                float tx = x0 + (i % cols) * tw, ty = top + (i / cols) * th * 1.1f;
                boolean open = i <= unlocked, sel = i == level;
                ui.panel(c, tx + tw * 0.06f, ty, tx + tw * 0.94f, ty + th, th * 0.2f,
                        sel ? Color.rgb(255, 213, 79) : open ? Color.rgb(237, 231, 246) : Color.rgb(224, 224, 224));
                int st = prefs.getInt("stars" + i + sfxKey, 0);
                if (open) {
                    ui.center(c, String.valueOf(i + 1), tx + tw / 2, ty + th * (st > 0 ? 0.52f : 0.66f), th * 0.42f, sel ? Color.rgb(74, 35, 90) : Color.rgb(106, 27, 154));
                    if (st > 0) {
                        emoji.setTextSize(th * 0.2f * s);
                        Emo.text(c, starStr(st), ui.X(tx + tw / 2), ui.Y(ty + th * 0.86f), emoji);
                    }
                } else drawEmoji(c, "🔒", ui.X(tx + tw / 2), ui.Y(ty + th / 2), th * 0.38f * s);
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
