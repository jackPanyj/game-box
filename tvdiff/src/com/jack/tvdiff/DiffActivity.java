package com.jack.tvdiff;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Picture;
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
 * 找不同：左右两张代码画的图，右边那张有 5 处不一样（少了东西、换了颜色、变大变小、左右翻过来、多了东西）。
 * 方向键在右图上移动放大镜（按住加速、松开滑一下停住），OK 圈出来。一会儿没找到会有提示光圈。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式：只有 3 处不同、都是大东西、判定圈更大、提示来得更早更明显，不会出现“左右翻转”这种难的。
 */
public class DiffActivity extends Activity {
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
        private static final float LPX = 40, RPX = 840, PY = 165, PW = Scenes.W, PH = Scenes.H, CUR_R = 46;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3;
        private static final int MISSING = 0, COLOR = 1, SIZE = 2, MIRROR = 3, EXTRA = 4;
        private static final int[] RECOLOR = {0, 1, 2, 3, 4, 5, 6, 10, 11};

        static final class Obj {
            int type, col; float x, y, size; boolean flip, hidden;
            Obj copy() { Obj o = new Obj(); o.type = type; o.col = col; o.x = x; o.y = y; o.size = size; o.flip = flip; o.hidden = hidden; return o; }
        }
        static final class Diff { int kind; float x, y, r, t; boolean found; }

        private final ArrayList<Obj> left = new ArrayList<>(), right = new ArrayList<>();
        private final ArrayList<Diff> diffs = new ArrayList<>();
        private final Ui ui = new Ui();
        private final Critter mascot = Critter.cat();
        private float cardAge, cardPrev;
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Picture picL, picR;
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newBest;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String suffix = baby ? "_baby" : "";
        private final int need = baby ? 3 : 5;
        private final float hintDelay = baby ? 8f : 22f;

        private int state = TITLE, level, pick, unlocked, found, hints, misses, stars, hintIdx = -1;
        private boolean up, down, lft, rgt;
        private float cx = PW / 2, cy = PH / 2, vx, vy, time, cardT, idleT, hintT, pressT = 9, missT = 9, foundPulse, levelPulse, clearDelay = -1;
        private float shownFound;
        private Shader bg;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("diff", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.max(1, Math.min(Scenes.COUNT, prefs.getInt("unlocked" + suffix, 1)));
            pick = Math.min(unlocked, Scenes.COUNT) - 1;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            level = pick;
            buildLevel();
            setFocusable(true);
        }

        private int starsOf(int lv) { return prefs.getInt("stars" + lv + suffix, 0); }

        // ------------------------------------------------------------ 关卡生成

        private float rad(Obj o) { return o.size * 0.45f; }

        private boolean isolated(int i, float slack) {
            Obj a = left.get(i);
            for (int j = 0; j < left.size(); j++) {
                if (j == i) continue;
                Obj b = left.get(j);
                float d = (float) Math.hypot(a.x - b.x, a.y - b.y);
                if (d - (rad(a) + rad(b)) < -rad(a) * slack) return false;
            }
            return true;
        }

        private boolean farFromDiffs(float x, float y, float min) {
            for (Diff d : diffs) if (Math.hypot(d.x - x, d.y - y) < min) return false;
            return true;
        }

        private boolean tryMake(int kind, int relax, boolean[] used) {
            float slack = relax == 0 ? 0.3f : relax == 1 ? 0.8f : 99f, far = relax == 0 ? 130 : relax == 1 ? 95 : 0;
            if (kind == EXTRA) {
                int[] ex = Scenes.EXTRAS[level];
                float size = baby ? 78 : 62, rr = size * 0.45f;
                for (int tries = 0; tries < 300; tries++) {
                    float x = 60 + random.nextFloat() * (PW - 120), y = 60 + random.nextFloat() * (PH - 110);
                    boolean ok = farFromDiffs(x, y, far);
                    for (int j = 0; j < left.size() && ok; j++) {
                        Obj b = left.get(j);
                        if (Math.hypot(b.x - x, b.y - y) < (rr + rad(b)) * (relax == 0 ? 1.05f : 0.75f)) ok = false;
                    }
                    if (!ok) continue;
                    Obj o = new Obj();
                    o.type = ex[random.nextInt(ex.length)]; o.col = random.nextInt(7); o.x = x; o.y = y; o.size = size;
                    right.add(o);
                    addDiff(kind, x, y, size);
                    return true;
                }
                return false;
            }
            ArrayList<Integer> cand = new ArrayList<>();
            for (int i = 0; i < left.size(); i++) {
                if (used[i]) continue;
                Obj o = left.get(i);
                if (kind == MIRROR && !Art.asym(o.type)) continue;
                if (baby && relax < 2 && o.size < 70) continue;
                if (!baby && relax == 0 && o.size < 50) continue;
                if (!isolated(i, slack) || !farFromDiffs(o.x, o.y, far)) continue;
                cand.add(i);
            }
            if (cand.isEmpty()) return false;
            int i = cand.get(random.nextInt(cand.size()));
            used[i] = true;
            Obj o = right.get(i);
            float sz = o.size;
            switch (kind) {
                case MISSING: o.hidden = true; break;
                case COLOR: {
                    int old = Art.PAL[o.col], pickC = o.col;
                    for (int t = 0; t < 40; t++) {
                        int c = RECOLOR[random.nextInt(RECOLOR.length)];
                        int nc = Art.PAL[c];
                        double d = Math.sqrt(sq(Color.red(nc) - Color.red(old)) + sq(Color.green(nc) - Color.green(old)) + sq(Color.blue(nc) - Color.blue(old)));
                        if (c != o.col && d > 190) { pickC = c; break; }
                    }
                    if (pickC == o.col) pickC = o.col == 0 ? 4 : 0;
                    o.col = pickC;
                    break;
                }
                case SIZE:
                    o.size = o.size >= 105 ? o.size * (baby ? 0.55f : 0.62f) : o.size * (baby ? 1.6f : 1.5f);
                    sz = Math.max(sz, o.size);
                    break;
                case MIRROR: o.flip = !o.flip; break;
            }
            addDiff(kind, o.x, o.y, sz);
            return true;
        }

        private static double sq(double v) { return v * v; }

        private void addDiff(int kind, float x, float y, float size) {
            Diff d = new Diff();
            d.kind = kind; d.x = x; d.y = y;
            d.r = Math.max(44, size * 0.52f) * (baby ? 1.25f : 1f);
            diffs.add(d);
        }

        private void buildLevel() {
            left.clear(); right.clear(); diffs.clear();
            for (int[] row : Scenes.OBJS[level]) {
                Obj o = new Obj();
                o.type = row[0]; o.x = row[1]; o.y = row[2]; o.size = row[3]; o.col = row[4];
                left.add(o); right.add(o.copy());
            }
            int[] kinds = baby ? new int[]{MISSING, COLOR, EXTRA, SIZE} : new int[]{MISSING, COLOR, SIZE, MIRROR, EXTRA};
            for (int i = kinds.length - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = kinds[i]; kinds[i] = kinds[j]; kinds[j] = t; }
            boolean[] used = new boolean[left.size()];
            for (int k = 0; k < kinds.length && diffs.size() < need; k++) {
                boolean ok = false;
                for (int relax = 0; relax < 3 && !ok; relax++) ok = tryMake(kinds[k], relax, used);
            }
            for (int relax = 0; diffs.size() < need && relax < 3; relax++)   // 兜底：换颜色总能做
                while (diffs.size() < need && tryMake(COLOR, relax, used)) { }
            picL = record(left);
            picR = record(right);
        }

        private Picture record(ArrayList<Obj> list) {
            Picture pic = new Picture();
            Canvas c = pic.beginRecording(Scenes.W, Scenes.H);
            Scenes.background(c, art, level);
            for (Obj o : list) if (!o.hidden) Scenes.obj(c, art, o.type, o.x, o.y, o.size, Art.PAL[o.col], o.flip);
            pic.endRecording();
            return pic;
        }

        // ------------------------------------------------------------ 流程

        private void startLevel(int lv) {
            level = lv;
            buildLevel();
            found = 0; hints = 0; misses = 0; hintIdx = -1; idleT = 0; shownFound = 0; clearDelay = -1;
            cx = PW / 2; cy = PH / 2; vx = vy = 0;
            ui.fx.clear();
            state = PLAY;
            levelPulse = 1;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void levelClear() {
            state = CLEAR; cardT = -0.2f;
            stars = 3 - Math.min(2, baby ? Math.max(0, hints - 1) : hints) - (misses > (baby ? 20 : 10) ? 1 : 0);
            stars = Math.max(1, stars);
            newBest = stars > starsOf(level);
            SharedPreferences.Editor ed = prefs.edit();
            if (newBest) ed.putInt("stars" + level + suffix, stars);
            if (level + 2 > unlocked && level + 1 < Scenes.COUNT) { unlocked = level + 2; ed.putInt("unlocked" + suffix, unlocked); }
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
                if (isOk(k)) { if (repeat == 0) check(); return true; }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: up = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: down = true; return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT: lft = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: rgt = true; return true;
                }
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startLevel(pick);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.35f) startLevel(Math.min(Scenes.COUNT - 1, level + 1 < unlocked ? level + 1 : level));
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == PAUSE) startLevel(level);
                    else if (state == CLEAR && cardT > 0.35f) startLevel(level);
                    else if (state == TITLE && pick > 0) { pick--; levelPulse = 1; sound(Sfx.CLICK); level = pick; buildLevel(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && pick < unlocked - 1) { pick++; levelPulse = 1; sound(Sfx.CLICK); level = pick; buildLevel(); }
                    return true;
            }
            return false;
        }

        private void check() {
            pressT = 0;
            Diff best = null;
            float bd = 1e9f;
            for (Diff d : diffs) {
                if (d.found) continue;
                float dist = (float) Math.hypot(d.x - cx, d.y - cy);
                if (dist < d.r + CUR_R * 0.55f && dist < bd) { bd = dist; best = d; }
            }
            if (best == null) {
                misses++; missT = 0;
                sound(Sfx.MISS);
                return;
            }
            best.found = true; best.t = 0;
            found++; foundPulse = 1; idleT = 0;
            if (hintIdx >= 0) hintIdx = -1;
            sparks(LPX + best.x, PY + best.y, 12);
            sparks(RPX + best.x, PY + best.y, 16);
            sound(Sfx.FOUND);
            if (found >= diffs.size()) clearDelay = 1.1f;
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
            if (cardT < cardPrev) cardAge = 0;   // 卡片刚出现（cardT 被清零）
            cardT = Math.min(1, cardT + dt / 0.4f);
            if (cardT > 0) cardAge += dt;
            cardPrev = cardT;
            levelPulse = Math.max(0, levelPulse - dt * 3);
            foundPulse = Math.max(0, foundPulse - dt * 3);
            pressT += dt; missT += dt;
            shownFound += (found - shownFound) * Math.min(1, dt * 8);
            ui.fx.update(dt);
            mascot.update(dt);
            for (Diff d : diffs) if (d.found) d.t += dt;
            if (state != PLAY) return;

            // 放大镜：按住方向键加速，松开滑一小段停下
            float tx = (rgt ? 1 : 0) - (lft ? 1 : 0), ty = (down ? 1 : 0) - (up ? 1 : 0);
            if (tx != 0 && ty != 0) { tx *= 0.7071f; ty *= 0.7071f; }
            float max = baby ? 470 : 560;
            vx += (tx * max - vx) * Math.min(1, dt * (tx != 0 ? 5 : 9));
            vy += (ty * max - vy) * Math.min(1, dt * (ty != 0 ? 5 : 9));
            cx += vx * dt; cy += vy * dt;
            if (cx < 0) { cx = 0; vx = 0; } if (cx > PW) { cx = PW; vx = 0; }
            if (cy < 0) { cy = 0; vy = 0; } if (cy > PH) { cy = PH; vy = 0; }

            if (clearDelay > 0) { clearDelay -= dt; if (clearDelay <= 0) levelClear(); return; }
            idleT += dt;
            if (hintIdx < 0 && idleT > hintDelay) {
                ArrayList<Integer> open = new ArrayList<>();
                for (int i = 0; i < diffs.size(); i++) if (!diffs.get(i).found) open.add(i);
                if (!open.isEmpty()) {
                    hintIdx = open.get(random.nextInt(open.size()));
                    hintT = 0; hints++;
                    sound(Sfx.HINT);
                }
            }
            if (hintIdx >= 0) hintT += dt;
        }

        private void sparks(float x, float y, int n) {
            ui.fx.burst(x, y, 0xFFFFEB3B, n / 2);
            ui.fx.burst(x, y, 0, n / 2, Ui.Fx.CONFETTI);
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
            ui.frame(s, ox, oy, w, h);
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(255, 243, 224), Color.rgb(255, 204, 188), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景上淡淡的圆点
            paint.setColor(Color.argb(30, 255, 138, 101));
            for (int i = 0; i < 18; i++) c.drawCircle(X((i * 211) % 1600), Y((i * 137) % 900), (18 + i % 4 * 8) * s, paint);

            float intro = state == TITLE ? 1 : 1;
            drawPanel(c, LPX, picL, false, intro);
            drawPanel(c, RPX, picR, true, intro);
            drawSlots(c);
            ui.fx.draw(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawPanel(Canvas c, float px, Picture pic, boolean isRight, float k) {
            float rr = 22 * s;
            paint.setColor(Color.argb(50, 120, 60, 30));
            rect.set(X(px - 4), Y(PY + 6), X(px + PW + 8), Y(PY + PH + 14));
            c.drawRoundRect(rect, rr, rr, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(px - 10), Y(PY - 10), X(px + PW + 10), Y(PY + PH + 10));
            c.drawRoundRect(rect, rr, rr, paint);
            c.save();
            rect.set(X(px), Y(PY), X(px + PW), Y(PY + PH));
            path.reset(); path.addRoundRect(rect, rr * 0.6f, rr * 0.6f, Path.Direction.CW);
            c.clipPath(path);
            c.translate(X(px), Y(PY));
            c.scale(s, s);
            if (pic != null) c.drawPicture(pic);
            c.restore();

            // 已经找到的：两边同时画一个弹出来的圈
            paint.setStyle(Paint.Style.STROKE);
            for (Diff d : diffs) {
                if (!d.found) continue;
                float e = easeOutBack(clamp01(d.t / 0.45f));
                float r = d.r * (0.3f + 0.7f * e) + 6;
                paint.setStrokeWidth(10 * s);
                paint.setColor(Color.argb(110, 0, 0, 0));
                c.drawCircle(X(px + d.x) + 2 * s, Y(PY + d.y) + 3 * s, r * s, paint);
                paint.setStrokeWidth(8 * s);
                paint.setColor(Color.rgb(255, 214, 0));
                c.drawCircle(X(px + d.x), Y(PY + d.y), r * s, paint);
                paint.setStrokeWidth(3 * s);
                paint.setColor(Color.WHITE);
                c.drawCircle(X(px + d.x), Y(PY + d.y), (r - 1) * s, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            if (state != PLAY && state != PAUSE) return;

            if (isRight && hintIdx >= 0 && hintIdx < diffs.size()) {   // 提示光圈：从大圈慢慢缩到不同的地方，然后一直轻轻跳
                Diff d = diffs.get(hintIdx);
                float e = easeOutCubic(clamp01(hintT / 1.3f));
                float pulse = 1 + (baby ? 0.12f : 0.07f) * (float) Math.sin(time * 6);
                float r = (260 + (d.r * 1.25f - 260) * e) * pulse;
                int a = (int) ((baby ? 200 : 150) * (0.55f + 0.45f * (float) Math.sin(time * 6)));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth((baby ? 10 : 7) * s);
                paint.setColor(Color.argb(a, 255, 255, 255));
                c.save();
                c.clipRect(X(px), Y(PY), X(px + PW), Y(PY + PH));
                c.drawCircle(X(px + d.x), Y(PY + d.y), r * s, paint);
                paint.setStrokeWidth(3 * s);
                paint.setColor(Color.argb(a, 255, 112, 67));
                c.drawCircle(X(px + d.x), Y(PY + d.y), (r + 7) * s, paint);
                c.restore();
                paint.setStyle(Paint.Style.FILL);
            }
            // 放大镜（右图），左图上是一个淡淡的影子圈，方便对照
            float shakeX = missT < 0.4f ? (float) Math.sin(missT * 40) * 10 * (1 - missT / 0.4f) : 0;
            float press = pressT < 0.3f ? 1 - 0.15f * (float) Math.sin(clamp01(pressT / 0.3f) * Math.PI) : 1;
            float mx = X(px + cx + shakeX), my = Y(PY + cy), r = CUR_R * press * s;
            paint.setStyle(Paint.Style.STROKE);
            if (!isRight) {
                paint.setStrokeWidth(4 * s);
                paint.setColor(Color.argb(110, 255, 255, 255));
                c.drawCircle(mx, my, r, paint);
                paint.setStyle(Paint.Style.FILL);
                return;
            }
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(16 * s);
            paint.setColor(Color.rgb(121, 85, 72));
            c.drawLine(mx + r * 0.72f, my + r * 0.72f, mx + r * 1.45f, my + r * 1.45f, paint);
            paint.setStrokeWidth(11 * s);
            paint.setColor(Color.argb(140, 0, 0, 0));
            c.drawCircle(mx + 2 * s, my + 3 * s, r, paint);
            paint.setStrokeWidth(9 * s);
            paint.setColor(missT < 0.4f ? Color.rgb(255, 171, 145) : Color.rgb(255, 112, 67));
            c.drawCircle(mx, my, r, paint);
            paint.setStrokeWidth(3 * s);
            paint.setColor(Color.WHITE);
            c.drawCircle(mx, my, r - 5 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(40, 255, 255, 255));
            c.drawCircle(mx, my, r - 6 * s, paint);
            paint.setColor(Color.argb(150, 255, 255, 255));
            rect.set(mx - r * 0.6f, my - r * 0.65f, mx - r * 0.1f, my - r * 0.35f);
            c.drawOval(rect, paint);
        }

        /** 下面一排小圆：找到一个就点亮一个。 */
        private void drawSlots(Canvas c) {
            int n = diffs.size();
            float gap = 120, y = 815, x0 = W / 2 - gap * (n - 1) / 2f;
            for (int i = 0; i < n; i++) {
                float x = x0 + i * gap;
                paint.setColor(Color.argb(60, 120, 60, 30));
                c.drawCircle(X(x), Y(y + 4), 40 * s, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(X(x), Y(y), 40 * s, paint);
                float on = clamp01(shownFound - i);
                if (on > 0.01f) {
                    float e = easeOutBack(on);
                    paint.setColor(Color.rgb(255, 202, 40));
                    c.drawCircle(X(x), Y(y), 34 * s * e, paint);
                    text.setTextSize(44 * s * e);
                    text.setColor(Color.WHITE);
                    c.drawText("★", X(x), Y(y) + 15 * s * e, text);
                } else {
                    text.setTextSize(36 * s);
                    text.setColor(Color.argb(90, 120, 60, 30));
                    c.drawText("?", X(x), Y(y) + 13 * s, text);
                }
            }
        }

        private void drawHud(Canvas c, int w, int h) {
            ui.pill(c, 40, 48, 290, Scenes.ICONS[level], "第 " + (level + 1) + " 关", 0xFFFF8A65, levelPulse);
            if (baby) ui.pill(c, 350, 48, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            ui.pill(c, 1300, 48, 260, "🔍", found + " / " + diffs.size(), 0xFFFFA726, foundPulse);
        }

        private void drawCard(Canvas c, int w, int h) {
            ui.beginCard(c, cardAge, 820, 560, 0xFFFF8A65);
            String hint;
            int mp;
            if (state == TITLE) {
                ui.title(c, "🔍 找不同", 800, 275, 76, 0xFFFF7043);
                float k = 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI);
                c.save(); c.scale(k, k, X(800), Y(360));
                ui.center(c, Scenes.ICONS[pick], 800, 395, 100, Color.WHITE);
                c.restore();
                ui.title(c, "◀", 590, 385, 60, pick > 0 ? 0xFFFF8A65 : 0x44FF8A65);
                ui.title(c, "▶", 1010, 385, 60, pick < unlocked - 1 ? 0xFFFF8A65 : 0x44FF8A65);
                ui.center(c, "第 " + (pick + 1) + " 关 · " + Scenes.NAMES[pick], 800, 465, 40, 0xFF8D6E63);
                ui.stars(c, 800, 528, starsOf(pick), 3, 9);
                hint = "按 OK 开始";
                mp = Toon.WAVE;
            } else if (state == PAUSE) {
                ui.title(c, "休息一下", 800, 290, 80, 0xFFFF7043);
                ui.title(c, "🔍 " + found + " / " + diffs.size(), 800, 400, 60, 0xFFFFA726);
                ui.center(c, "◀ 重来　　再按 返回 退出", 800, 480, 32, 0xFF8D6E63);
                hint = "按 OK 继续";
                mp = Toon.SLEEP;
            } else {
                ui.title(c, "全找到啦，真棒！", 800, 285, 70, 0xFFFF7043);
                ui.stars(c, 800, 385, stars, 3, cardAge);
                ui.center(c, newBest ? "新纪录！" : Scenes.ICONS[level] + " " + Scenes.NAMES[level], 800, 475, 36, 0xFF8D6E63);
                ui.center(c, "◀ 再玩一次", 800, 525, 30, 0xFF8D6E63);
                hint = level + 1 < unlocked ? "按 OK 下一关" : "按 OK 再找一次";
                mp = Toon.HAPPY;
            }
            ui.hints(c, 608, state == TITLE ? "◀ ▶ 选关" : "◀ 重来", "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            float pulse = 1 + 0.04f * (float) Math.sin(time * 4);
            c.save(); c.scale(pulse, pulse, X(800), Y(680));
            ui.title(c, hint, 800, 695, 44, 0xFFFF7043);
            c.restore();
            // 吉祥物小猫，站在卡片右上角
            mascot.pose = mp;
            mascot.face = -1;
            mascot.draw(c, X(1115), Y(350), 140 * s);
            ui.endCard(c);
        }
    }
}
