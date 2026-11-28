package com.jack.tvtangram;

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

import java.util.Random;

/**
 * 七巧板：把七块板拼进右边的剪影里。方向键每次挪半格，OK 转 45°，按住 OK 换下一块，
 * 平行四边形按住 ▼ 翻面（手柄 X 转、Y 翻面、L1/R1 换块、Select 提示）。靠得够近、方向对了，板会被"吸"进去。
 * 返回打开菜单（里面有 💡 提示）。宝宝模式：只有前 12 关、剪影里画出每一块的轮廓、板一开始就是对的方向、吸得更远，
 * 发呆一会儿会自己演示下一步。
 */
public class TangramActivity extends Activity {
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
            if (dir != padDir) {
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, MENU = 2, WIN = 3;
        private static final int BABY_LEVELS = 12;
        private static final int[] COLORS = {
                Color.rgb(239, 83, 80), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106), Color.rgb(255, 202, 40),
                Color.rgb(171, 71, 188), Color.rgb(255, 152, 0), Color.rgb(236, 64, 122)};

        /** 一块板：逻辑姿势 + 显示用的缓动值。 */
        static final class Piece {
            int idx, type, k, f, slot = -1;
            float cx, cy;          // 逻辑中心（半格对齐，吸进去以后是槽位中心）
            boolean placed;
            // 位置补间
            float x0, y0, x1, y1, pt = 1, pdur = 0.12f; int pease;
            // 角度、翻面补间
            float a0, a1, at = 1, s0 = 1, s1 = 1, st = 1;
            float lift, pop = 9;
            float dx() { return x0 + (x1 - x0) * ease(pease, Math.min(1, pt)); }
            float dy() { return y0 + (y1 - y0) * ease(pease, Math.min(1, pt)); }
            float da() { return a0 + (a1 - a0) * easeOutBack(Math.min(1, at)); }
            float ds() { return s0 + (s1 - s0) * easeInOutCubic(Math.min(1, st)); }
        }


        private final boolean baby = KidCare.baby();
        private final String sk = baby ? "_baby" : "";
        private final int levelCount = baby ? BABY_LEVELS : TangramLogic.SHAPES.length;
        private final float tol = baby ? 0.9f : 0.45f;

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Random random = new Random();
        private final Ui ui = new Ui();
        private final Toon kid = new Toon();   // 卡片上的小朋友：选关挥手、拼好开心、休息时想一想
        private final float[] menuF = new float[4];
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = TITLE, level, unlocked, menuSel, winStars, hints, sel;
        private TangramLogic.Shape shape;
        private final Piece[] pieces = new Piece[7];
        private final boolean[] filled = new boolean[7];
        private final float[][][] locals = new float[5][][];
        private float u, sx, sy, worldW, worldH;
        // 按键状态
        private boolean okDown, okLong, downHeld, downFlipped;
        private float okDownAt, downAt, idleT;
        // 动画
        private float time, cardT, selX = -1, selY, winT, hintT = 9, cheerT = -1, namePop = 9;
        private int hintPiece = -1, hintSlot = -1, hintPose, starsSounded;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("tangram", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(levelCount - 1, prefs.getInt("unlocked" + sk, 0));
            level = Math.min(unlocked, prefs.getInt("level" + sk, 0));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，HUD 不晃
            text.setTextAlign(Paint.Align.CENTER);
            emoji.setTextAlign(Paint.Align.CENTER);
            kid.hairStyle = Toon.HAIR_BUN; kid.hair = 0xFF8D6E63; kid.shirt = 0xFFFFCA28; kid.pants = 0xFF26A69A;
            kid.shoes = 0xFFFF7043; kid.skirt = true; kid.rebuild();
            kid.pose = Toon.WAVE;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            for (int t = 0; t < 5; t++) {
                double[][] l = TangramLogic.local(t);
                locals[t] = new float[l.length][2];
                for (int i = 0; i < l.length; i++) { locals[t][i][0] = (float) l[i][0]; locals[t][i][1] = (float) l[i][1]; }
            }
            for (int i = 0; i < 7; i++) { pieces[i] = new Piece(); pieces[i].idx = i; pieces[i].type = TangramLogic.PIECE_TYPE[i]; }
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 关卡

        private void load(int lv) {
            shape = TangramLogic.SHAPES[lv];
            float sw = (float) (shape.maxX - shape.minX), sh = (float) (shape.maxY - shape.minY);
            u = Math.min(66, Math.min(690f / (sh + 1.2f), 1540f / (10.5f + sw + 1.5f)));
            worldW = 1540 / u; worldH = 700 / u;
            float zoneL = 10.5f;
            sx = Math.round(zoneL + (worldW - zoneL) / 2 - (float) (shape.minX + shape.maxX) / 2);
            sy = Math.round(worldH / 2 - (float) (shape.minY + shape.maxY) / 2);
            for (int i = 0; i < 7; i++) filled[i] = false;
            int toPlace = TangramLogic.TO_PLACE[lv];
            // 事先摆好的块：按 EASY_ORDER 倒着来，放进同类的空槽位
            for (int n = 6; n >= toPlace; n--) {
                Piece p = pieces[TangramLogic.EASY_ORDER[n]];
                int slot = -1;
                for (int i = 0; i < 7 && slot < 0; i++) if (!filled[i] && shape.slots[i].type == p.type) slot = i;
                filled[slot] = true;
                TangramLogic.Slot s = shape.slots[slot];
                p.placed = true; p.slot = slot;
                int pose = TangramLogic.targetPose(s, 0, 0);
                p.k = pose & 7; p.f = pose >> 3;
                p.cx = (float) s.cx + sx; p.cy = (float) s.cy + sy;
                snapDisplay(p);
            }
            // 要拼的块：放在左边的托盘里，方向打乱（宝宝模式一开始就是对的方向）
            float[][] spots = {{2.6f, 0.2f}, {7.2f, 0.25f}, {2.6f, 0.5f}, {7.2f, 0.5f}, {2.6f, 0.78f}, {7.2f, 0.75f}, {4.9f, 0.92f}};
            Random r = new Random(lv * 7919L + 13);
            boolean[] claimed = filled.clone();
            for (int n = 0; n < toPlace; n++) {
                Piece p = pieces[TangramLogic.EASY_ORDER[n]];
                p.placed = false; p.slot = -1;
                p.cx = Math.round(spots[n][0] * 2) / 2f;
                p.cy = Math.max(1.5f, Math.min(worldH - 1.5f, Math.round(spots[n][1] * worldH * 2) / 2f));
                if (baby) {
                    int target = TangramLogic.nearestSlot(shape, claimed, p.type, p.cx - sx, p.cy - sy);
                    claimed[target] = true;
                    int pose = TangramLogic.targetPose(shape.slots[target], 0, 0);
                    p.k = pose & 7; p.f = pose >> 3;
                } else {
                    p.k = r.nextInt(8);
                    p.f = p.type == TangramLogic.PARA ? r.nextInt(2) : 0;
                    // 不要一开始就刚好是对的方向（太简单）——除非这一块怎么转都一样
                    if (lv >= 6 && p.type != TangramLogic.SQUARE) {
                        int t = TangramLogic.nearestSlot(shape, filled, p.type, p.cx - sx, p.cy - sy);
                        if (t >= 0 && shape.slots[t].fits[p.k + 8 * p.f]) p.k = (p.k + 1) % 8;
                    }
                }
                snapDisplay(p);
            }
            sel = TangramLogic.EASY_ORDER[0];
            hints = 0; hintT = 9; cheerT = -1; idleT = 0;
            ui.fx.clear();
            okDown = okLong = downHeld = false;
        }

        private void snapDisplay(Piece p) {
            p.x0 = p.x1 = p.cx; p.y0 = p.y1 = p.cy; p.pt = 1;
            p.a0 = p.a1 = p.k * 45; p.at = 1;
            p.s0 = p.s1 = p.f == 1 ? -1 : 1; p.st = 1;
        }

        private void start(int lv) {
            level = lv;
            load(lv);
            state = PLAY;
            prefs.edit().putInt("level" + sk, lv).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void showCard(int st) {
            state = st; cardT = 0; selX = -1; winT = 0; starsSounded = 0;
            kid.pose = st == WIN ? Toon.HAPPY : st == MENU ? Toon.THINK : Toon.WAVE;
            kid.jump(1);
        }

        private void win() {
            winStars = baby ? 3 : hints == 0 ? 3 : hints == 1 ? 2 : 1;
            SharedPreferences.Editor e = prefs.edit();
            int old = prefs.getInt("stars" + level + sk, 0);
            if (winStars > old) e.putInt("stars" + level + sk, winStars);
            if (level + 1 > unlocked && level + 1 < levelCount) { unlocked = level + 1; e.putInt("unlocked" + sk, unlocked); }
            e.apply();
            if (music != null) music.pause();
            sound(Sfx.WIN);
            showCard(WIN);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY && cheerT < 0) { showCard(MENU); menuSel = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                if (cheerT >= 0) return false;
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
                if (cheerT >= 0) return true;
                idleT = 0;
                if (isOk(k)) {
                    if (repeat == 0) { okDown = true; okLong = false; okDownAt = time; }
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_BUTTON_X: if (repeat == 0) rotate(); return true;
                    case KeyEvent.KEYCODE_BUTTON_Y: if (repeat == 0) flip(); return true;
                    case KeyEvent.KEYCODE_BUTTON_R1: if (repeat == 0) nextPiece(1); return true;
                    case KeyEvent.KEYCODE_BUTTON_L1: if (repeat == 0) nextPiece(-1); return true;
                    case KeyEvent.KEYCODE_BUTTON_SELECT: case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_INFO:
                        if (repeat == 0) hint();
                        return true;
                    case KeyEvent.KEYCODE_DPAD_UP: move(0, -0.5f); return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT: move(-0.5f, 0); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: move(0.5f, 0); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        // 平行四边形：按住 ▼ 是翻面，所以只走一格、不连发
                        if (pieces[sel].type == TangramLogic.PARA) {
                            if (repeat == 0) { move(0, 0.5f); downHeld = true; downFlipped = false; downAt = time; }
                        } else move(0, 0.5f);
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
                        if (nl != level) { level = nl; load(level); sound(Sfx.CLICK); } else sound(Sfx.BUMP);
                    } else if (state == MENU) { menuSel = (menuSel + dx + 4) % 4; sound(Sfx.CLICK); }
                    return true;
                }
            }
            return false;
        }

        boolean keyUp(int k) {
            if (isOk(k)) {
                if (state == PLAY && okDown && !okLong && cheerT < 0) rotate();
                okDown = false;
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) { downHeld = false; return state == PLAY; }
            return false;
        }

        private void ok() {
            switch (state) {
                case TITLE: start(level); break;
                case MENU:
                    if (menuSel == 0) resume();
                    else if (menuSel == 1) { resume(); hint(); }
                    else if (menuSel == 2) start(level);
                    else { showCard(TITLE); load(level); sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (cardT < 0.19f) return;
                    if (level + 1 < levelCount) start(level + 1);
                    else { showCard(TITLE); level = 0; load(0); sound(Sfx.CLICK); }
                    break;
            }
        }

        private void resume() { state = PLAY; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }

        private void move(float dx, float dy) {
            Piece p = pieces[sel];
            if (p.placed) return;
            float nx = Math.max(0.5f, Math.min(worldW - 0.5f, p.cx + dx)), ny = Math.max(0.5f, Math.min(worldH - 0.5f, p.cy + dy));
            if (nx == p.cx && ny == p.cy) { sound(Sfx.BUMP); return; }
            p.x0 = p.dx(); p.y0 = p.dy(); p.cx = nx; p.cy = ny; p.x1 = nx; p.y1 = ny; p.pt = 0; p.pdur = 0.12f; p.pease = 0;
            sound(Sfx.MOVE);
            hintT = 9;
            trySnap(p);
        }

        private void rotate() {
            Piece p = pieces[sel];
            if (p.placed) return;
            p.a0 = p.da(); p.k = (p.k + 1) % 8; p.a1 = p.a1 + 45; p.at = 0;
            sound(Sfx.TURN);
            hintT = 9;
            trySnap(p);
        }

        private void flip() {
            Piece p = pieces[sel];
            if (p.placed) return;
            if (p.type != TangramLogic.PARA) { p.pop = 0; sound(Sfx.BUMP); return; }   // 其它块翻过来和转一转一样
            p.s0 = p.ds(); p.f = 1 - p.f; p.s1 = p.f == 1 ? -1 : 1; p.st = 0;
            sound(Sfx.FLIP);
            hintT = 9;
            trySnap(p);
        }

        private void nextPiece(int dir) {
            for (int n = 1; n <= 7; n++) {
                int i = ((sel + dir * n) % 7 + 7) % 7;
                if (!pieces[i].placed) {
                    if (i != sel) { sel = i; pieces[i].pop = 0; sound(Sfx.PICK); }
                    return;
                }
            }
        }

        private void trySnap(Piece p) {
            int m = TangramLogic.match(shape, filled, p.type, p.k, p.f, p.cx - sx, p.cy - sy, tol);
            if (m < 0) return;
            TangramLogic.Slot s = shape.slots[m];
            filled[m] = true;
            p.placed = true; p.slot = m;
            // 磁铁：缓动着吸到槽位中心（带一点回弹）
            p.x0 = p.dx(); p.y0 = p.dy();
            p.cx = (float) s.cx + sx; p.cy = (float) s.cy + sy;
            p.x1 = p.cx; p.y1 = p.cy; p.pt = 0; p.pdur = 0.34f; p.pease = 1;
            p.pop = 0;
            sparkle(p.cx, p.cy, COLORS[p.idx], 16);
            sound(Sfx.SNAP);
            hintT = 9;
            boolean all = true;
            for (boolean b : filled) all &= b;
            if (all) { cheerT = 0; namePop = 0; sound(Sfx.YAY); for (int i = 0; i < 3; i++) sparkle(sx + (float) (shape.minX + shape.maxX) / 2, sy + (float) (shape.minY + shape.maxY) / 2, COLORS[i * 2], 20); }
            else nextPiece(1);
        }

        private void hint() {
            Piece p = pieces[sel];
            if (p.placed) { nextPiece(1); p = pieces[sel]; }
            if (p.placed) return;
            hintPiece = sel;
            hintSlot = TangramLogic.nearestSlot(shape, filled, p.type, p.cx - sx, p.cy - sy);
            if (hintSlot < 0) return;
            hintPose = TangramLogic.targetPose(shape.slots[hintSlot], p.k, p.f);
            hintT = 0;
            hints++;
            sound(Sfx.HINT);
        }

        private void sparkle(float x, float y, int color, int n) {
            // 世界坐标（格）换成 1600×900 虚拟坐标再交给 ui.fx
            ui.fx.burst(BX + x * u, BY + y * u, color, n);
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
            cardT += dt;   // 秒，卡片动画交给 ui.beginCard
            ui.fx.update(dt);
            kid.update(dt);
            for (int i = 0; i < 4; i++) menuF[i] = Ui.approach(menuF[i], state == MENU && i == menuSel ? 1 : 0, 14, dt);
            hintT += dt; namePop += dt;
            for (Piece p : pieces) {
                p.pt += dt / p.pdur; p.at += dt / 0.22f; p.st += dt / 0.28f; p.pop += dt;
                float target = p.idx == sel && !p.placed && state == PLAY ? 1 : 0;
                p.lift += (target - p.lift) * Math.min(1, dt * 12);
            }
            if (state == WIN) {
                float prev = winT;
                winT += dt;
                for (int i = starsSounded; i < winStars; i++) {
                    float at = 0.35f + i * 0.18f;   // 跟 ui.stars 的弹出时间对齐
                    if (prev < at && winT >= at) { sound(Sfx.STAR); starsSounded = i + 1; }
                }
            }
            if (state != PLAY) return;
            if (cheerT >= 0) {
                cheerT += dt;
                if (cheerT > (baby ? 2.4f : 2.0f)) { cheerT = -1; win(); }
                return;
            }
            // 按住 OK：换下一块
            if (okDown && !okLong && time - okDownAt > 0.45f) { okLong = true; nextPiece(1); }
            // 平行四边形按住 ▼：翻面
            if (downHeld && !downFlipped && time - downAt > 0.6f) { downFlipped = true; flip(); }
            // 宝宝模式：发呆 10 秒自动演示下一步
            idleT += dt;
            if (baby && idleT > 10 && hintT > 3) { idleT = 0; hint(); hints = 0; }
        }

        // ------------------------------------------------------------ 缓动

        private static float ease(int type, float t) { return type == 1 ? easeOutBack(t) : easeOutCubic(t); }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private static final float BX = 30, BY = 115;
        private float SX(float wx) { return X(BX + wx * u); }
        private float SY(float wy) { return Y(BY + wy * u); }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(255, 243, 224), Color.rgb(255, 236, 210), Color.rgb(248, 220, 190)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            if (state == PLAY || state == MENU || state == WIN) {
                drawBoard(c);
                drawHud(c);
            } else {
                // 选关时背景上飘几块小板
                for (int i = 0; i < 7; i++) {
                    float px = (i * 233 + time * 20) % 1800 - 100, py = 140 + i * 100 + (float) Math.sin(time + i) * 20;
                    c.save();
                    c.translate(X(px), Y(py));
                    c.rotate(time * 20 + i * 50);
                    c.scale(38 * s, 38 * s);
                    fillPoly(c, locals[TangramLogic.PIECE_TYPE[i]], Color.argb(70, Color.red(COLORS[i]), Color.green(COLORS[i]), Color.blue(COLORS[i])));
                    c.restore();
                }
            }
            if (state != PLAY) drawCard(c);
        }

        private void fillPoly(Canvas c, float[][] v, int color) {
            path.reset();
            path.moveTo(v[0][0], v[0][1]);
            for (int i = 1; i < v.length; i++) path.lineTo(v[i][0], v[i][1]);
            path.close();
            paint.setColor(color);
            c.drawPath(path, paint);
        }

        private void slotPath(TangramLogic.Slot sl) {
            path.reset();
            for (int i = 0; i < sl.poly.length; i++) {
                float x = SX((float) sl.poly[i][0] + sx), y = SY((float) sl.poly[i][1] + sy);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
        }

        private void drawBoard(Canvas c) {
            // 托盘
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(SX(0.1f), SY(0.1f), SX(10.2f), SY(worldH - 0.1f));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            // 淡淡的半格点阵，帮小朋友对位置
            paint.setColor(Color.argb(40, 120, 80, 40));
            for (float gy = 1; gy < worldH; gy += 1) for (float gx = 1; gx < worldW; gx += 1) c.drawCircle(SX(gx), SY(gy), 2.2f * s, paint);
            // 剪影：每个槽位涂同一个深色，再描一圈同色边盖住缝
            int sil = Color.rgb(84, 98, 112);
            stroke.setColor(sil);
            stroke.setStrokeWidth(2.5f * s);
            stroke.setPathEffect(null);
            for (TangramLogic.Slot sl : shape.slots) {
                slotPath(sl);
                paint.setColor(sil);
                c.drawPath(path, paint);
                c.drawPath(path, stroke);
            }
            // 宝宝模式：剪影里画出每一块的轮廓；提示时闪一闪目标槽位
            boolean showHint = hintT < 2.8f && hintSlot >= 0 && hintPiece >= 0 && !pieces[hintPiece].placed;
            for (int i = 0; i < 7; i++) {
                if (filled[i]) continue;
                boolean hl = showHint && i == hintSlot;
                if (!baby && !hl) continue;
                slotPath(shape.slots[i]);
                stroke.setPathEffect(new DashPathEffect(new float[]{14 * s, 9 * s}, time * 30 * s));
                stroke.setStrokeWidth((hl ? 5 : 3) * s);
                stroke.setColor(hl ? Color.argb((int) (160 + 90 * Math.sin(time * 8)), 255, 241, 118) : Color.argb(200, 255, 255, 255));
                c.drawPath(path, stroke);
                stroke.setPathEffect(null);
            }
            // 板：放好的在下面，没放好的在上面，选中的最上面
            for (int pass = 0; pass < 3; pass++)
                for (Piece p : pieces) {
                    int layer = p.placed ? 0 : p.idx == sel ? 2 : 1;
                    if (layer == pass) drawPiece(c, p);
                }
            if (showHint) drawHintGhost(c);
            ui.fx.draw(c);
            if (cheerT >= 0) {   // 拼好了：剪影的名字弹出来
                float k = easeOutBack(Math.min(1, namePop / 0.4f));
                float vcx = BX + (sx + (float) (shape.minX + shape.maxX) / 2) * u;
                float vcy = Math.max(150, BY + (sy + (float) shape.minY) * u - 50);
                String str = shape.emoji + " " + shape.name + "！";
                ui.text.setTextSize(64 * s);
                float tw = ui.text.measureText(str) / s + 70;
                c.save();
                c.scale(k, k, X(vcx), Y(vcy - 15));
                ui.panel(c, vcx - tw / 2, vcy - 62, vcx + tw / 2, vcy + 32, 46, Color.WHITE);
                ui.label(c, str, vcx, vcy + 8, 64, 0xFFE65100, 0, Paint.Align.CENTER);
                c.restore();
            }
        }

        private void drawPiece(Canvas c, Piece p) {
            float px = SX(p.dx()), py = SY(p.dy());
            float lift = p.lift;
            float popK = p.pop < 0.35f ? 1 + (float) Math.sin(p.pop / 0.35f * Math.PI) * 0.12f : 1;
            if (cheerT >= 0) {   // 拼好以后一块接一块跳一下
                float ph = cheerT * 6 - p.idx * 0.7f;
                if (ph > 0 && ph < Math.PI) py -= (float) Math.sin(ph) * 14 * s;
            }
            float[][] v = locals[p.type];
            float scale = u * s * (1 + lift * 0.05f) * popK;
            // 影子
            if (!p.placed) {
                c.save();
                c.translate(px + (4 + 8 * lift) * s, py + (6 + 10 * lift) * s);
                c.rotate(p.da());
                c.scale(p.ds() * scale, scale);
                fillPoly(c, v, Color.argb(50 + (int) (30 * lift), 60, 30, 0));
                c.restore();
            }
            c.save();
            c.translate(px, py - lift * 6 * s);
            c.rotate(p.da());
            c.scale(p.ds() * scale, scale);
            fillPoly(c, v, COLORS[p.idx]);
            if (p.idx == sel && !p.placed && state == PLAY) {   // 选中的块：一圈一闪一闪的金边（在深色描边外面）
                stroke.setStrokeWidth(12f / scale * s);
                stroke.setColor(Color.argb((int) (170 + 80 * Math.sin(time * 6)), 255, 213, 0));
                c.drawPath(path, stroke);
            }
            stroke.setStrokeWidth(Toon.OL / scale * s);   // 深色描边，跟角色库同一个颜色
            stroke.setColor(Toon.OUTLINE);
            c.drawPath(path, stroke);
            c.restore();
            // 明暗：整块不跟着转的“上亮下暗”——先在下半边盖一层暗，再在上面放一小块高光
            c.save();
            c.translate(px, py - lift * 6 * s);
            c.rotate(p.da());
            c.scale(p.ds() * scale, scale);
            c.clipPath(path);
            c.scale(1f / (p.ds() * scale), 1f / scale);
            c.rotate(-p.da());
            paint.setColor(Color.argb(45, 40, 20, 40));
            c.drawRect(-3 * u * s, 0.15f * u * s, 3 * u * s, 3 * u * s, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            c.drawRect(-3 * u * s, -3 * u * s, 3 * u * s, -0.35f * u * s, paint);
            c.restore();
            // 一小块白色高光，看起来像塑料板
            c.save();
            c.translate(px, py - lift * 6 * s);
            c.rotate(p.da());
            c.scale(p.ds() * scale, scale);
            c.scale(0.45f, 0.45f);
            fillPoly(c, v, Color.argb(55, 255, 255, 255));
            c.restore();
        }

        private void drawHintGhost(Canvas c) {
            Piece p = pieces[hintPiece];
            TangramLogic.Slot sl = shape.slots[hintSlot];
            float cyc = hintT % 1.4f, e = easeInOutCubic(Math.min(1, cyc / 1.0f));
            float fx = p.dx(), fy = p.dy(), tx = (float) sl.cx + sx, ty = (float) sl.cy + sy;
            int dk = (((hintPose & 7) - p.k) % 8 + 8) % 8;
            if (dk > 4) dk -= 8;
            float a = p.da() + dk * 45 * e;
            float sc = p.ds() + ((hintPose >> 3 == 1 ? -1 : 1) - p.ds()) * e;
            float fade = hintT < 2.4f ? 1 : 1 - (hintT - 2.4f) / 0.4f;
            c.save();
            c.translate(SX(fx + (tx - fx) * e), SY(fy + (ty - fy) * e));
            c.rotate(a);
            c.scale(sc * u * s, u * s);
            int col = COLORS[p.idx];
            fillPoly(c, locals[p.type], Color.argb((int) (120 * fade), Color.red(col), Color.green(col), Color.blue(col)));
            stroke.setStrokeWidth(3f / (u * s) * s);
            stroke.setColor(Color.argb((int) (230 * fade), 255, 255, 255));
            c.drawPath(path, stroke);
            c.restore();
            // 小手指着要动的那一块
            emoji.setAlpha((int) (255 * fade));
            drawEmoji(c, "👆", SX(fx), SY(fy) + u * s * 1.0f + (float) Math.abs(Math.sin(hintT * 6)) * 10 * s, 56 * s);
            emoji.setAlpha(255);
        }

        private void drawEmoji(Canvas c, String e, float x, float y, float size) {
            emoji.setTextSize(size);
            c.drawText(e, x, y + size * 0.36f, emoji);
        }

        // ------------------------------------------------------------ HUD 和卡片

        private void drawHud(Canvas c) {
            ui.pill(c, 40, 23, 220, null, "第 " + (level + 1) + " 关", 0xFFFFA726, 0);
            ui.pill(c, 276, 23, 330, shape.emoji, shape.name, 0xFF5C6BC0, 0);
            int left7 = 0;
            for (boolean b : filled) if (!b) left7++;
            ui.pill(c, 622, 23, 170, "🧩", "" + left7, 0xFF26A69A, 0);
            ui.pill(c, 808, 23, 170, "💡", "" + hints, 0xFFFFB300, 0);
            if (baby) ui.pill(c, 1270, 23, 290, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            String p = pieces[sel].type == TangramLogic.PARA && !pieces[sel].placed ? "　　按住▼ 翻面" : "";
            ui.center(c, "方向键 挪一挪　　OK ↻ 转一转　　按住OK 换一块" + p + "　　返回 菜单 · 💡", 800, 870, 28, 0xFF8D6E63);
        }

        private void drawCard(Canvas c) {
            float t = Math.max(0, cardT);
            int accent = state == WIN ? 0xFF66BB6A : state == MENU ? 0xFFFFB300 : 0xFFFF8A3D;
            ui.beginCard(c, t, 1220, 660, accent);
            String music = "▲ 音乐 " + (musicOn ? "开" : "关"), sfxs = "▼ 音效 " + (soundOn ? "开" : "关");
            if (state == TITLE) {
                ui.title(c, "七巧板", 800, 222, 76, accent);
                drawLevelGrid(c, X(800), Y(255), 1220 * s);
                // 选中的剪影预览
                drawPreview(c, X(650), Y(590), 130 * s, shape);
                ui.label(c, shape.emoji + " " + shape.name, 800, 575, 44, Ui.INK, 0, Paint.Align.LEFT);
                int tp = TangramLogic.TO_PLACE[level];
                ui.label(c, tp < 7 ? "拼 " + tp + " 块" : "七块都要拼", 800, 625, 30, 0xFF8D7B83, 0, Paint.Align.LEFT);
                ui.hints(c, 728, "◀ ▶ 选关", "OK 开始", music, sfxs);
                kid.draw(c, X(400), Y(690), 170 * s);
            } else if (state == MENU) {
                ui.title(c, "休息一下", 800, 232, 76, accent);
                String[] items = {"▶ 继续", "💡 提示", "↺ 重玩", "☰ 选关"};
                int[] cols = {0xFF66BB6A, 0xFFFFB300, 0xFF42A5F5, 0xFFAB47BC};
                for (int i = 0; i < 4; i++) ui.button(c, 800 + (i - 1.5f) * 275, 365, 240, 100, items[i], cols[i], menuF[i]);
                ui.center(c, baby ? "💡 会演示下一块放哪里" : "💡 会演示下一块放哪里（少一颗星）", 800, 500, 32, 0xFF6D5A63);
                ui.hints(c, 728, "◀ ▶ 选择", "OK 确定", music, sfxs, "返回 退出");
                kid.draw(c, X(330), Y(690), 150 * s);
            } else {
                ui.title(c, level + 1 < levelCount ? "拼好啦！" : "全部拼完！🎉", 800, 228, 82, accent);
                ui.stars(c, 800, 330, winStars, 3, winT);
                drawPreviewColored(c, X(800), Y(465), 110 * s);
                if (winStars < 3) ui.center(c, "不看提示，就能拿三颗星", 800, 572, 30, 0xFF8D7B83);
                ui.button(c, 800, 640, 320, 84, level + 1 < levelCount ? "OK 下一关" : "OK 回到第一关", accent, 1);
                if (level + 1 < levelCount) ui.hints(c, 732, "返回 选关", music, sfxs);
                else ui.hints(c, 732, music, sfxs);
                kid.draw(c, X(400), Y(700), 180 * s);
            }
            ui.endCard(c);
        }

        /** 剪影缩略图：中心 (cx, cy)，最长边 size 像素。 */
        private void drawPreview(Canvas c, float cx, float cy, float size, TangramLogic.Shape sh) {
            float sw = (float) (sh.maxX - sh.minX), shh = (float) (sh.maxY - sh.minY);
            float k = size / Math.max(sw, shh);
            float mx = (float) (sh.minX + sh.maxX) / 2, my = (float) (sh.minY + sh.maxY) / 2;
            stroke.setColor(Color.rgb(84, 98, 112));
            stroke.setStrokeWidth(1.5f * s);
            for (TangramLogic.Slot sl : sh.slots) {
                path.reset();
                for (int i = 0; i < sl.poly.length; i++) {
                    float x = cx + ((float) sl.poly[i][0] - mx) * k, y = cy + ((float) sl.poly[i][1] - my) * k;
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                path.close();
                paint.setColor(Color.rgb(84, 98, 112));
                c.drawPath(path, paint);
                c.drawPath(path, stroke);
            }
        }

        /** 过关卡片上：拼好的彩色图。 */
        private void drawPreviewColored(Canvas c, float cx, float cy, float size) {
            float sw = (float) (shape.maxX - shape.minX), shh = (float) (shape.maxY - shape.minY);
            float k = size / Math.max(sw, shh);
            float mx = (float) (shape.minX + shape.maxX) / 2, my = (float) (shape.minY + shape.maxY) / 2;
            stroke.setColor(Toon.OUTLINE);
            stroke.setStrokeWidth(3 * s);
            for (Piece p : pieces) {
                if (p.slot < 0) continue;
                TangramLogic.Slot sl = shape.slots[p.slot];
                path.reset();
                for (int i = 0; i < sl.poly.length; i++) {
                    float x = cx + ((float) sl.poly[i][0] - mx) * k, y = cy + ((float) sl.poly[i][1] - my) * k;
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                path.close();
                paint.setColor(COLORS[p.idx]);
                c.drawPath(path, paint);
                c.drawPath(path, stroke);
            }
        }

        private void drawLevelGrid(Canvas c, float cx, float top, float cw) {
            int n = levelCount, cols = n <= 12 ? 6 : 15;
            float tw = (cw * 0.92f) / cols, th = Math.min(tw * 0.9f, 110 * s);
            float x0 = cx - tw * cols / 2;
            float stx = x0 + (level % cols) * tw, sty = top + (level / cols) * th * 1.1f;
            if (selX < 0) { selX = stx; selY = sty; }
            selX += (stx - selX) * 0.25f; selY += (sty - selY) * 0.25f;
            paint.setColor(Toon.OUTLINE);   // 选中框：深色描边跟着缓动滑过去
            rect.set(selX + tw * 0.04f - 5 * s, selY - 5 * s, selX + tw * 0.96f + 5 * s, selY + th + 5 * s);
            c.drawRoundRect(rect, th * 0.22f, th * 0.22f, paint);
            for (int i = 0; i < n; i++) {
                float tx = x0 + (i % cols) * tw, ty = top + (i / cols) * th * 1.1f;
                boolean open = i <= unlocked, sel2 = i == level;
                paint.setColor(sel2 ? Color.rgb(255, 213, 79) : open ? 0xFFF3ECE8 : 0xFFF7F3F1);
                rect.set(tx + tw * 0.04f, ty, tx + tw * 0.96f, ty + th);
                c.drawRoundRect(rect, th * 0.2f, th * 0.2f, paint);
                int st = prefs.getInt("stars" + i + sk, 0);
                if (open) {
                    text.setColor(sel2 ? Ui.INK : 0xFF6D5A63);
                    text.setTextSize(th * 0.42f);
                    c.drawText(String.valueOf(i + 1), tx + tw / 2, ty + th * (st > 0 ? 0.5f : 0.64f), text);
                    if (st > 0) {
                        emoji.setTextSize(th * 0.2f);
                        c.drawText(starStr(st), tx + tw / 2, ty + th * 0.86f, emoji);
                    }
                } else {
                    emoji.setAlpha(110);
                    drawEmoji(c, "🔒", tx + tw / 2, ty + th / 2, th * 0.38f);
                    emoji.setAlpha(255);
                }
            }
        }

        private static String starStr(int n) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 3; i++) sb.append(i < n ? "⭐" : "☆");
            return sb.toString();
        }
    }
}
