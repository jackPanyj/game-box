package com.jack.tvjigsaw;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Picture;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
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
 * 拼拼图：12 张代码画的图，切成 3×2 到 6×4 块真正的拼图形状（有凸起有凹口）。
 * 右边托盘里方向键选一块，OK 拿起来；方向键移动（按住加速、松开滑一下停住），OK 放下；放得离正确位置够近就会自己吸过去。
 * 拿着拼图时按返回，拼图回到托盘。托盘上面的 👻 按钮开关淡淡的底图。
 * 宝宝模式：2×2 / 3×2，底图一直开着，吸附范围更大。
 */
public class JigsawActivity extends Activity {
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
        private static final float BK = 1.05f, BX = 50, BY = 200, BW = Scenes.W * BK, BH = Scenes.H * BK;
        private static final float TX0 = 850, TY0 = 175, TX1 = 1570, TY1 = 875;
        private static final float GX = 1500, GY = 80, GR = 44;   // 👻 底图开关按钮
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, GHOST = -2;
        private static final int EASE_INOUT = 0, EASE_BACK = 1;
        /** 12 张图用到的场景。 */
        private static final int[] PICS = {0, 4, 2, 5, 11, 3, 13, 6, 9, 10, 8, 14};
        private static final int[][] GRID = {{3, 2}, {3, 2}, {4, 2}, {4, 3}, {4, 3}, {5, 3}, {5, 3}, {5, 4}, {6, 4}, {5, 4}, {6, 4}, {6, 4}};
        private static final int[][] GRID_BABY = {{2, 2}, {2, 2}, {2, 2}, {2, 2}, {3, 2}, {2, 2}, {3, 2}, {2, 2}, {3, 2}, {3, 2}, {3, 2}, {3, 2}};

        static final class Piece {
            int r, c; Path path; Bitmap bmp;
            float homeX, homeY, homeRot;
            float x, y, rot, sc = 1;
            float fx, fy, tx, ty, tt, td; int ease; boolean tween, placed;
            float wiggle = 9, pop = 9;
        }
        static final class Bit { float x, y, vx, vy, life, max, rot; int color; }

        private final ArrayList<Piece> pieces = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), pool = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Picture scene;
        private Bitmap full;
        private float bmpPs = -1;
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, ghostOn, newBest;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String suffix = baby ? "_baby" : "";

        private int state = TITLE, level, pick, unlocked, cols, rows, sel, carry = -1, placedCount, wrongs, stars;
        private float cw, ch, tab, traySc, curX = BX + BW / 2, curY = BY + BH / 2;
        private boolean up, down, lft, rgt;
        private float vx, vy, time, cardT, levelPulse, countPulse, ghostA, ghostPulse, finishT = -1, shownCount;
        private Shader bg;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("jigsaw", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            ghostOn = baby || prefs.getBoolean("ghost", true);
            ghostA = ghostOn ? 1 : 0;
            unlocked = Math.max(1, Math.min(PICS.length, prefs.getInt("unlocked" + suffix, 1)));
            pick = unlocked - 1;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            bmpPaint.setFilterBitmap(true);
            level = pick;
            buildLevel();
            setFocusable(true);
        }

        private int starsOf(int lv) { return prefs.getInt("stars" + lv + suffix, 0); }
        private int[] grid(int lv) { return (baby ? GRID_BABY : GRID)[lv]; }

        // ------------------------------------------------------------ 切拼图

        private void buildLevel() {
            int[] g = grid(level);
            cols = g[0]; rows = g[1];
            cw = BW / cols; ch = BH / rows;
            tab = 0.24f * Math.min(cw, ch);
            Picture pic = new Picture();
            Canvas pc = pic.beginRecording(Scenes.W, Scenes.H);
            Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG);
            int sc = PICS[level];
            Scenes.background(pc, ap, sc);
            for (int[] o : Scenes.OBJS[sc]) Scenes.obj(pc, ap, o[0], o[1], o[2], o[3], Art.PAL[o[4]], false);
            pic.endRecording();
            scene = pic;

            int[][] hv = new int[rows][cols], vv = new int[rows][cols];
            for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) { hv[r][c] = random.nextBoolean() ? 1 : -1; vv[r][c] = random.nextBoolean() ? 1 : -1; }
            for (Piece p : pieces) if (p.bmp != null) p.bmp.recycle();
            pieces.clear();
            for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
                Piece p = new Piece();
                p.r = r; p.c = c;
                int top = r == 0 ? 0 : -hv[r - 1][c], bottom = r == rows - 1 ? 0 : hv[r][c];
                int right = c == cols - 1 ? 0 : vv[r][c], left = c == 0 ? 0 : -vv[r][c - 1];
                Path pp = new Path();
                pp.moveTo(0, 0);
                edge(pp, 0, 0, cw, 0, top);
                edge(pp, cw, 0, cw, ch, right);
                edge(pp, cw, ch, 0, ch, bottom);
                edge(pp, 0, ch, 0, 0, left);
                pp.close();
                p.path = pp;
                pieces.add(p);
            }
            layoutTray();
            bmpPs = -1;
        }

        /** 一条边：sign = 1 往外凸，-1 往里凹，0 直边。 */
        private void edge(Path p, float x0, float y0, float x1, float y1, int sign) {
            if (sign == 0) { p.lineTo(x1, y1); return; }
            float dx = x1 - x0, dy = y1 - y0, len = (float) Math.hypot(dx, dy);
            float nx = dy / len * tab * sign, ny = -dx / len * tab * sign;
            float[] u = {0.37f, 0.43f, 0.27f, 0.5f, 0.73f, 0.57f, 0.63f};
            float[] v = {0f, 0.25f, 0.98f, 1.0f, 0.98f, 0.25f, 0f};
            float[] px = new float[7], py = new float[7];
            for (int i = 0; i < 7; i++) { px[i] = x0 + dx * u[i] + nx * v[i]; py[i] = y0 + dy * u[i] + ny * v[i]; }
            p.lineTo(px[0], py[0]);
            p.cubicTo(px[1], py[1], px[2], py[2], px[3], py[3]);
            p.cubicTo(px[4], py[4], px[5], py[5], px[6], py[6]);
            p.lineTo(x1, y1);
        }

        private void layoutTray() {
            int n = pieces.size();
            float aw = TX1 - TX0, ah = TY1 - TY0;
            int tc = (int) Math.ceil(Math.sqrt(n * aw / ah * (ch / cw)));
            tc = Math.max(1, Math.min(n, tc));
            int tr = (int) Math.ceil(n / (float) tc);
            float cellW = aw / tc, cellH = ah / tr;
            traySc = Math.min(1f, Math.min(cellW / (cw + tab * 1.6f), cellH / (ch + tab * 1.6f)));
            ArrayList<Integer> order = new ArrayList<>();
            for (int i = 0; i < n; i++) order.add(i);
            java.util.Collections.shuffle(order, random);
            for (int k = 0; k < n; k++) {
                Piece p = pieces.get(order.get(k));
                int col = k % tc, row = k / tc;
                p.homeX = TX0 + (col + 0.5f) * cellW + (random.nextFloat() - 0.5f) * cellW * 0.12f;
                p.homeY = TY0 + (row + 0.5f) * cellH + (random.nextFloat() - 0.5f) * cellH * 0.12f;
                p.homeRot = (random.nextFloat() - 0.5f) * 20;
                p.x = p.homeX; p.y = p.homeY; p.rot = p.homeRot; p.sc = traySc;
                p.placed = false; p.tween = false; p.wiggle = 9; p.pop = 9;
            }
        }

        private void buildBitmaps() {
            float ps = Math.min(1.35f, s);
            if (full != null) full.recycle();
            full = Bitmap.createBitmap((int) Math.ceil(BW * ps), (int) Math.ceil(BH * ps), Bitmap.Config.ARGB_8888);
            Canvas fc = new Canvas(full);
            fc.scale(BK * ps, BK * ps);
            fc.drawPicture(scene);
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(Color.WHITE);
            Paint srcIn = new Paint(Paint.FILTER_BITMAP_FLAG);
            srcIn.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
            Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeJoin(Paint.Join.ROUND);
            float m = tab + 4;
            for (Piece p : pieces) {
                if (p.bmp != null) p.bmp.recycle();
                Bitmap b = Bitmap.createBitmap((int) Math.ceil((cw + 2 * m) * ps), (int) Math.ceil((ch + 2 * m) * ps), Bitmap.Config.ARGB_8888);
                Canvas bc = new Canvas(b);
                bc.scale(ps, ps);
                bc.translate(m, m);
                bc.drawPath(p.path, fill);
                bc.save();
                bc.translate(-p.c * cw, -p.r * ch);
                bc.scale(1 / ps, 1 / ps);
                bc.drawBitmap(full, 0, 0, srcIn);
                bc.restore();
                rim.setStrokeWidth(3f);
                rim.setColor(Color.argb(150, 255, 255, 255));
                bc.drawPath(p.path, rim);
                rim.setStrokeWidth(1.2f);
                rim.setColor(Color.argb(90, 60, 40, 20));
                bc.drawPath(p.path, rim);
                p.bmp = b;
            }
            bmpPs = ps;
        }

        // ------------------------------------------------------------ 流程

        private void startLevel(int lv) {
            level = lv;
            buildLevel();
            placedCount = 0; wrongs = 0; carry = -1; finishT = -1; shownCount = 0;
            sel = nearestPiece(TX0, TY0);
            curX = BX + BW / 2; curY = BY + BH / 2; vx = vy = 0;
            bits.clear();
            state = PLAY;
            levelPulse = 1;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void levelClear() {
            state = CLEAR; cardT = -0.2f;
            int n = pieces.size();
            stars = baby ? 3 : wrongs <= n / 6 ? 3 : wrongs <= n / 2 ? 2 : 1;
            newBest = stars > starsOf(level);
            SharedPreferences.Editor ed = prefs.edit();
            if (newBest) ed.putInt("stars" + level + suffix, stars);
            if (level + 2 > unlocked && level + 1 < PICS.length) { unlocked = level + 2; ed.putInt("unlocked" + suffix, unlocked); }
            ed.apply();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
        }

        void onLeave() {
            hidden = true;
            up = down = lft = rgt = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY && carry >= 0) { returnHome(pieces.get(carry)); sel = carry; carry = -1; sound(Sfx.DROP); return false; }
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                up = down = lft = rgt = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == CLEAR) { state = TITLE; cardT = 0; pick = Math.min(unlocked - 1, level); level = pick; buildLevel(); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyUp(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: up = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: down = false; return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: lft = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: rgt = false; return true;
            }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (finishT >= 0) return true;
                int dx = 0, dy = 0;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: up = true; dy = -1; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: down = true; dy = 1; break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: lft = true; dx = -1; break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: rgt = true; dx = 1; break;
                    default:
                        if (isOk(k)) { if (repeat == 0) ok(); return true; }
                        return false;
                }
                if (carry < 0 && (repeat == 0 || repeat % 4 == 0)) navigate(dx, dy);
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
                    else if (state == TITLE && pick > 0) { pick--; levelPulse = 1; sound(Sfx.CLICK); level = pick; buildLevel(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && pick < unlocked - 1) { pick++; levelPulse = 1; sound(Sfx.CLICK); level = pick; buildLevel(); }
                    return true;
            }
            return false;
        }

        private int nearestPiece(float x, float y) {
            int best = -1; float bd = 1e9f;
            for (int i = 0; i < pieces.size(); i++) {
                Piece p = pieces.get(i);
                if (p.placed) continue;
                float d = (float) Math.hypot(p.homeX - x, p.homeY - y);
                if (d < bd) { bd = d; best = i; }
            }
            return best;
        }

        /** 方向键在托盘里挑拼图：找这个方向上最近的一块（👻 按钮也算一个）。 */
        private void navigate(int dx, int dy) {
            float px, py;
            if (sel == GHOST) { px = GX; py = GY; }
            else if (sel >= 0 && !pieces.get(sel).placed) { px = pieces.get(sel).homeX; py = pieces.get(sel).homeY; }
            else { sel = nearestPiece(TX0, TY0); sound(Sfx.MOVE); return; }
            int best = sel; float bs = 1e9f;
            for (int i = 0; i < pieces.size(); i++) {
                Piece p = pieces.get(i);
                if (p.placed || i == sel) continue;
                float ax = p.homeX - px, ay = p.homeY - py;
                float along = ax * dx + ay * dy;
                if (along <= 12) continue;
                float perp = Math.abs(ax * dy - ay * dx);
                float score = along + perp * 2.2f;
                if (score < bs) { bs = score; best = i; }
            }
            if (!baby && sel != GHOST) {
                float ax = GX - px, ay = GY - py, along = ax * dx + ay * dy;
                if (along > 12) { float score = along + Math.abs(ax * dy - ay * dx) * 2.2f; if (score < bs) { bs = score; best = GHOST; } }
            }
            if (best != sel) { sel = best; sound(Sfx.MOVE); }
        }

        private void ok() {
            if (carry >= 0) { drop(); return; }
            if (sel == GHOST) {
                ghostOn = !ghostOn; ghostPulse = 1;
                prefs.edit().putBoolean("ghost", ghostOn).apply();
                sound(Sfx.CLICK);
                return;
            }
            if (sel < 0 || pieces.get(sel).placed) { sel = nearestPiece(TX0, TY0); return; }
            carry = sel;
            Piece p = pieces.get(carry);
            tween(p, curX, curY, 0.38f, EASE_INOUT);
            vx = vy = 0;
            sound(Sfx.PICK);
        }

        private void tween(Piece p, float x, float y, float dur, int ease) {
            p.fx = p.x; p.fy = p.y; p.tx = x; p.ty = y; p.tt = 0; p.td = dur; p.ease = ease; p.tween = true;
        }

        private void returnHome(Piece p) { tween(p, p.homeX, p.homeY, 0.5f, EASE_INOUT); }

        private void drop() {
            Piece p = pieces.get(carry);
            if (p.tween) return;
            float tx = BX + (p.c + 0.5f) * cw, ty = BY + (p.r + 0.5f) * ch;
            float d = (float) Math.hypot(p.x - tx, p.y - ty);
            float snap = Math.min(cw, ch) * (baby ? 0.62f : 0.4f);
            curX = p.x; curY = p.y;
            if (d < snap) {
                tween(p, tx, ty, 0.32f, EASE_BACK);
                p.placed = true; p.pop = -0.32f;
                placedCount++; countPulse = 1;
                carry = -1;
                sound(Sfx.SNAP);
                sel = nearestPiece(p.homeX, p.homeY);
                if (placedCount >= pieces.size()) { finishT = 0; sel = -1; }
                return;
            }
            if (p.x > TX0 - 30) {   // 放回托盘里（就放在这儿）
                p.homeX = Math.max(TX0 + 40, Math.min(TX1 - 40, p.x));
                p.homeY = Math.max(TY0 + 40, Math.min(TY1 - 40, p.y));
                p.homeRot = (random.nextFloat() - 0.5f) * 20;
                tween(p, p.homeX, p.homeY, 0.25f, EASE_INOUT);
                sel = carry; carry = -1;
                sound(Sfx.DROP);
                return;
            }
            wrongs++;
            p.wiggle = 0;
            returnHome(p);
            sel = carry; carry = -1;
            sound(Sfx.NOPE);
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
            countPulse = Math.max(0, countPulse - dt * 3);
            ghostPulse = Math.max(0, ghostPulse - dt * 3);
            ghostA += ((ghostOn ? 1 : 0) - ghostA) * Math.min(1, dt * 6);
            shownCount += (placedCount - shownCount) * Math.min(1, dt * 8);
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next();
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vx *= 1 - dt * 2; b.vy = b.vy * (1 - dt * 2) + 200 * dt; b.rot += dt * 180;
                if (b.life <= 0) { it.remove(); pool.add(b); }
            }
            if (state != PLAY) return;

            for (int i = 0; i < pieces.size(); i++) {
                Piece p = pieces.get(i);
                p.wiggle += dt; p.pop += dt;
                if (p.tween) {
                    p.tt += dt;
                    float t = Math.min(1, p.tt / p.td);
                    float e = p.ease == EASE_BACK ? easeOutBack(t) : easeInOutCubic(t);
                    p.x = p.fx + (p.tx - p.fx) * e; p.y = p.fy + (p.ty - p.fy) * e;
                    if (t >= 1) {
                        p.tween = false;
                        if (p.placed) sparks(p.x, p.y, 10);
                    }
                }
                boolean lifted = i == carry, selected = i == sel && carry < 0;
                float tsc = p.placed || lifted ? 1 : selected ? traySc * 1.14f : traySc;
                float trot = p.placed || lifted ? 0 : p.homeRot;
                p.sc += (tsc - p.sc) * Math.min(1, dt * 10);
                p.rot += (trot - p.rot) * Math.min(1, dt * 10);
            }
            if (carry >= 0) {   // 拿着拼图移动：按住加速，松开滑一小段停下
                Piece p = pieces.get(carry);
                float tx = (rgt ? 1 : 0) - (lft ? 1 : 0), ty = (down ? 1 : 0) - (up ? 1 : 0);
                if (tx != 0 && ty != 0) { tx *= 0.7071f; ty *= 0.7071f; }
                float max = baby ? 560 : 680;
                vx += (tx * max - vx) * Math.min(1, dt * (tx != 0 ? 5 : 9));
                vy += (ty * max - vy) * Math.min(1, dt * (ty != 0 ? 5 : 9));
                if (!p.tween) {
                    p.x = Math.max(30, Math.min(W - 30, p.x + vx * dt));
                    p.y = Math.max(130, Math.min(H - 20, p.y + vy * dt));
                }
            }
            if (finishT >= 0) {
                boolean settling = false;
                for (Piece p : pieces) if (p.tween) settling = true;
                if (!settling) {
                    float before = finishT;
                    finishT += dt;
                    if ((int) (before * 4) != (int) (finishT * 4) && finishT < 1.6f)
                        sparks(BX + random.nextFloat() * BW, BY + random.nextFloat() * BH, 14);
                    if (before < 0.05f && finishT >= 0.05f) sound(Sfx.SPARKLE);
                    if (finishT > 2.3f) levelClear();
                }
            }
        }

        private void sparks(float x, float y, int n) {
            int[] cols = {0xFFFFEB3B, 0xFFFFFFFF, 0xFF80DEEA, 0xFFFF80AB, 0xFFB9F6CA};
            for (int i = 0; i < n && bits.size() < 200; i++) {
                Bit b = pool.isEmpty() ? new Bit() : pool.remove(pool.size() - 1);
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 120 + random.nextFloat() * 260;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 60;
                b.max = b.life = 0.6f + random.nextFloat() * 0.5f; b.color = cols[i % cols.length]; b.rot = random.nextFloat() * 360;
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
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(225, 245, 254), Color.rgb(179, 229, 252), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(28, 2, 136, 209));
            for (int i = 0; i < 16; i++) c.drawCircle(X((i * 233) % 1600), Y((i * 151) % 900), (16 + i % 4 * 9) * s, paint);

            boolean playing = state != TITLE;
            if (playing && (bmpPs != Math.min(1.35f, s) || full == null)) buildBitmaps();

            // 拼图板
            paint.setColor(Color.argb(45, 1, 87, 155));
            rect.set(X(BX - 6), Y(BY + 4), X(BX + BW + 12), Y(BY + BH + 16));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(BX - 14), Y(BY - 14), X(BX + BW + 14), Y(BY + BH + 14));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setColor(Color.rgb(236, 239, 241));
            c.drawRect(X(BX), Y(BY), X(BX + BW), Y(BY + BH), paint);
            if (!playing) {   // 开始画面：板上直接显示这张图
                c.save();
                c.translate(X(BX), Y(BY)); c.scale(s * BK, s * BK);
                c.drawPicture(scene);
                c.restore();
            } else {
                if (ghostA > 0.01f && full != null) {   // 淡淡的底图
                    bmpPaint.setAlpha((int) (75 * ghostA));
                    rect.set(X(BX), Y(BY), X(BX + BW), Y(BY + BH));
                    c.drawBitmap(full, null, rect, bmpPaint);
                    bmpPaint.setAlpha(255);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * s);
                paint.setColor(Color.argb(70, 96, 125, 139));
                for (Piece p : pieces) {
                    if (p.placed) continue;
                    c.save();
                    c.translate(X(BX + p.c * cw), Y(BY + p.r * ch)); c.scale(s, s);
                    c.drawPath(p.path, paint);
                    c.restore();
                }
                paint.setStyle(Paint.Style.FILL);
                // 宝宝模式：拿着的拼图靠近正确位置时，那个格子亮起来
                if (carry >= 0) {
                    Piece p = pieces.get(carry);
                    float tx = BX + (p.c + 0.5f) * cw, ty = BY + (p.r + 0.5f) * ch;
                    float d = (float) Math.hypot(p.x - tx, p.y - ty), snap = Math.min(cw, ch) * (baby ? 0.62f : 0.4f);
                    if (d < snap * 1.6f) {
                        float k = 1 - d / (snap * 1.6f);
                        paint.setColor(Color.argb((int) (120 * k * (0.7f + 0.3f * Math.sin(time * 8))), 255, 235, 59));
                        c.save();
                        c.translate(X(BX + p.c * cw), Y(BY + p.r * ch)); c.scale(s, s);
                        c.drawPath(p.path, paint);
                        c.restore();
                    }
                }
                for (Piece p : pieces) if (p.placed && !p.tween) drawPiece(c, p, false);
                if (finishT >= 0 && full != null) {   // 拼完：整张图淡入盖住缝，再轻轻弹一下
                    float a = easeInOutCubic(clamp01(finishT / 0.8f));
                    float k = 1 + 0.04f * (float) Math.sin(clamp01((finishT - 0.6f) / 0.6f) * Math.PI);
                    c.save();
                    c.scale(k, k, X(BX + BW / 2), Y(BY + BH / 2));
                    bmpPaint.setAlpha((int) (255 * a));
                    rect.set(X(BX), Y(BY), X(BX + BW), Y(BY + BH));
                    c.drawBitmap(full, null, rect, bmpPaint);
                    bmpPaint.setAlpha(255);
                    c.restore();
                }
            }

            // 托盘
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(X(TX0 - 10), Y(TY0 - 15), X(TX1 + 10), Y(TY1 + 10));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            if (playing) {
                for (int i = 0; i < pieces.size(); i++) {
                    Piece p = pieces.get(i);
                    if ((p.placed && !p.tween) || i == carry || i == sel) continue;
                    drawPiece(c, p, false);
                }
                for (Piece p : pieces) if (p.placed && p.tween) drawPiece(c, p, true);
                if (sel >= 0 && sel < pieces.size() && sel != carry && !pieces.get(sel).placed) drawPiece(c, pieces.get(sel), true);
                if (carry >= 0) drawPiece(c, pieces.get(carry), true);
                if (!baby) drawGhostButton(c);
            }
            for (Bit b : bits) {
                int a = (int) (255 * clamp01(b.life / b.max * 1.6f));
                c.save();
                c.translate(X(b.x), Y(b.y)); c.rotate(b.rot);
                text.setTextSize(30 * s);
                text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.drawText("★", 0, 10 * s, text);
                c.restore();
            }
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawPiece(Canvas c, Piece p, boolean lifted) {
            if (p.bmp == null) return;
            float m = tab + 4;
            float wig = p.wiggle < 0.5f ? (float) Math.sin(p.wiggle * 30) * 9 * (1 - p.wiggle / 0.5f) : 0;
            float pop = p.pop >= 0 && p.pop < 0.35f ? 1 + 0.08f * (float) Math.sin(p.pop / 0.35f * Math.PI) : 1;
            int idx = pieces.indexOf(p);
            boolean selected = idx == sel && carry < 0 && !p.placed;
            float bob = selected ? (float) Math.sin(time * 5) * 4 : 0;
            float sc = p.sc * pop;
            if (lifted || selected) {   // 拿起来时的影子
                float off = idx == carry ? 18 : 10;
                c.save();
                c.translate(X(p.x + off), Y(p.y + off + bob)); c.rotate(p.rot + wig); c.scale(s * sc, s * sc);
                c.translate(-cw / 2, -ch / 2);
                paint.setColor(Color.argb(60, 0, 40, 80));
                c.drawPath(p.path, paint);
                c.restore();
            }
            c.save();
            c.translate(X(p.x), Y(p.y + bob)); c.rotate(p.rot + wig);
            c.scale(s * sc / bmpPs, s * sc / bmpPs);
            c.drawBitmap(p.bmp, -(cw / 2 + m) * bmpPs, -(ch / 2 + m) * bmpPs, bmpPaint);
            c.restore();
            if (selected) {   // 选中的那块：一圈会呼吸的亮边
                c.save();
                c.translate(X(p.x), Y(p.y + bob)); c.rotate(p.rot); c.scale(s * sc, s * sc);
                c.translate(-cw / 2, -ch / 2);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(7 / sc);
                paint.setColor(Color.argb((int) (170 + 80 * Math.sin(time * 6)), 255, 152, 0));
                c.drawPath(p.path, paint);
                paint.setStyle(Paint.Style.FILL);
                c.restore();
            }
        }

        private void drawGhostButton(Canvas c) {
            boolean on = sel == GHOST && carry < 0;
            float k = (on ? 1.1f + 0.04f * (float) Math.sin(time * 6) : 1f) * (1 + 0.15f * (float) Math.sin(ghostPulse * Math.PI));
            float r = GR * k * s;
            paint.setColor(Color.argb(60, 0, 40, 80));
            c.drawCircle(X(GX) + 3 * s, Y(GY) + 4 * s, r, paint);
            paint.setColor(ghostOn ? Color.rgb(179, 157, 219) : Color.rgb(207, 216, 220));
            c.drawCircle(X(GX), Y(GY), r, paint);
            if (on) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6 * s);
                paint.setColor(Color.argb((int) (170 + 80 * Math.sin(time * 6)), 255, 152, 0));
                c.drawCircle(X(GX), Y(GY), r + 5 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setTextSize(48 * s * k);
            text.setColor(ghostOn ? Color.WHITE : Color.argb(110, 255, 255, 255));
            c.drawText("👻", X(GX), Y(GY) + 17 * s * k, text);
            if (!ghostOn) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6 * s); paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(Color.rgb(239, 83, 80));
                c.drawLine(X(GX) - r * 0.6f, Y(GY) - r * 0.6f, X(GX) + r * 0.6f, Y(GY) + r * 0.6f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(150, 1, 87, 155));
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
            float size = 34 * s, cy = Y(80), left = X(40);
            String a = Scenes.ICONS[PICS[level]] + " 第 " + (level + 1) + " 关";
            float wa = Math.max(pw(Scenes.ICONS[0] + " 第 88 关", size), pw(a, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI), wa);
            float x = left + wa + size * 0.6f;
            if (state != TITLE) {
                String b = "🧩 " + Math.round(shownCount) + " / " + pieces.size();
                float wb = Math.max(pw("🧩 88 / 88", size), pw(b, size));
                pill(c, x + wb / 2, cy, b, size, Color.rgb(255, 236, 130), 1 + 0.08f * (float) Math.sin(countPulse * Math.PI), wb);
                x += wb + size * 0.6f;
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, x + wbb / 2, cy, bs, size, Color.rgb(255, 205, 210), 1, wbb);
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
            boolean title = state == TITLE;
            paint.setColor(Color.argb((int) ((title ? 60 : 110) * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            // 开始卡片放在右边托盘的位置，左边留着看图
            float cw2 = (title ? 680 : 820) * s, ch2 = 600 * s, mx = title ? X((TX0 + TX1) / 2) : w / 2f, my = title ? Y(525) : h / 2f, rad = 40 * s;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, mx, my);
            paint.setColor(Color.argb(245, 2, 119, 189));
            rect.set(mx - cw2 / 2, my - ch2 / 2, mx + cw2 / 2, my + ch2 / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float top = my - ch2 / 2;
            String hint;
            if (title) {
                text.setTextSize(76 * s); text.setColor(Color.rgb(255, 236, 130));
                c.drawText("🧩 拼拼图", mx, top + 100 * s, text);
                text.setTextSize(64 * s);
                text.setColor(pick > 0 ? Color.WHITE : Color.argb(60, 255, 255, 255));
                c.drawText("◀", mx - 230 * s, top + 225 * s, text);
                text.setColor(pick < unlocked - 1 ? Color.WHITE : Color.argb(60, 255, 255, 255));
                c.drawText("▶", mx + 230 * s, top + 225 * s, text);
                // 小格子图标：一看就知道切成几块
                float k = 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI);
                int[] g = grid(pick);
                float gw = 150 * s * k, gh = gw * BH / BW, gx = mx - gw / 2, gy = top + 205 * s - gh / 2;
                paint.setColor(Color.rgb(255, 236, 130));
                rect.set(gx, gy, gx + gw, gy + gh);
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4 * s); paint.setColor(Color.rgb(2, 119, 189));
                for (int i = 1; i < g[0]; i++) c.drawLine(gx + gw * i / g[0], gy, gx + gw * i / g[0], gy + gh, paint);
                for (int i = 1; i < g[1]; i++) c.drawLine(gx, gy + gh * i / g[1], gx + gw, gy + gh * i / g[1], paint);
                paint.setStyle(Paint.Style.FILL);
                text.setTextSize(40 * s); text.setColor(Color.WHITE);
                c.drawText("第 " + (pick + 1) + " 关 · " + (g[0] * g[1]) + " 块", mx, top + 320 * s, text);
                drawStars(c, mx, top + 375 * s, 40 * s, starsOf(pick), 9);
                hint = "按 OK 开始";
            } else if (state == PAUSE) {
                text.setTextSize(80 * s); text.setColor(Color.rgb(255, 236, 130));
                c.drawText("休息一下", mx, top + 120 * s, text);
                text.setTextSize(60 * s); text.setColor(Color.WHITE);
                c.drawText("🧩 " + placedCount + " / " + pieces.size(), mx, top + 230 * s, text);
                text.setTextSize(32 * s); text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("◀ 重来　　再按 返回 退出", mx, top + 320 * s, text);
                hint = "按 OK 继续";
            } else {
                text.setTextSize(76 * s); text.setColor(Color.WHITE);
                c.drawText("拼好啦，真棒！", mx, top + 115 * s, text);
                drawStars(c, mx, top + 240 * s, 90 * s, stars, t);
                text.setTextSize(36 * s); text.setColor(Color.rgb(255, 236, 130));
                c.drawText(newBest ? "新纪录！" : Scenes.ICONS[PICS[level]] + " " + Scenes.NAMES[PICS[level]], mx, top + 335 * s, text);
                text.setTextSize(30 * s); text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("◀ 再拼一次", mx, top + 385 * s, text);
                hint = level + 1 < unlocked ? "按 OK 下一张" : "按 OK 再拼一次";
            }
            text.setTextSize(28 * s); text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), mx, top + 470 * s, text);
            text.setTextSize(44 * s); text.setColor(Color.WHITE);
            c.drawText(hint, mx, top + 550 * s, text);
            c.restore();
        }
    }
}
