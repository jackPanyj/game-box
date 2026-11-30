package com.jack.tvbubble;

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
 * 泡泡射击：◀ ▶ 转动底下的云朵发射器瞄准，OK 发射，▼ 和下一个泡泡交换。
 * 同色 3 个以上连在一起就破掉，和顶上断开的泡泡会掉下去（分数更多）。每打 N 发，顶板往下压一格。
 * 泡泡碰到底下的虚线就差一点点，重新来。打光所有泡泡过关，开始卡片上 ◀ ▶ 选已解锁的关。
 * 宝宝模式（KidCare.baby()）：只有 3 种颜色、瞄准线更长还能看到落点、顶板不下压、碰线时自动帮忙清掉最下面的泡泡。
 */
public class BubbleActivity extends Activity {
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
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Tune.key(event)) { game.invalidate(); return true; }   // 调参面板打开时按键都给它
        return super.dispatchKeyEvent(event);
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final int COLS = 12, ROWS = 15;
        private static final float R = 30, RH = R * 1.7320508f, FX = 440, FW = COLS * 2 * R, FY = 118, DEAD = 748;
        private static final float LX = 800, LY = 830, MOUTH = 62, SPEED = 1500;
        private static final float NX = 640, NY = 850;   // 下一个泡泡的位置
        private static final int[] BASE = {
                Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(66, 165, 245),
                Color.rgb(102, 187, 106), Color.rgb(171, 71, 188), Color.rgb(255, 138, 61)};
        private final int[] light = new int[6], dark = new int[6];

        static final class Fx { float x, y, vx, vy, t, delay, life; int color; int kind; }   // kind 0 破掉 1 掉落

        private final BubbleGrid grid = new BubbleGrid(COLS, ROWS);
        private final int[] buf = new int[COLS * ROWS], buf2 = new int[COLS * ROWS];
        private final float[] landT = new float[COLS * ROWS], wobX = new float[COLS * ROWS], wobY = new float[COLS * ROWS];
        private final ArrayList<Fx> fxs = new ArrayList<>(), fxPool = new ArrayList<>();
        private final Ui ui = new Ui();
        private final Toon kid = new Toon();   // 发射器旁边的小朋友，跟着打得好不好做表情
        private float kidJoy;
        private final float[] guide = new float[200];
        private int guideN;
        private float ghostX, ghostY;
        private boolean ghostOn;
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String sfxKey = baby ? "_baby" : "";

        private int state = TITLE, level, unlocked, score, levelStartScore, best, shots, startCount, shotsToDrop, dropEvery, stars;
        private int cur, next, ceilRows, rescues;
        private float time, cardT, scorePulse, levelPulse, shownScore, shake;
        private float aim, aimVel, holdT, recoilT = 9, loadT = 1, swapT = 1, dropPulse;
        private float ceilY, ceilFrom, ceilTo, ceilT = 1, clearDelay = -1, overDelay = -1, deadWarn;
        private boolean leftHeld, rightHeld;
        // 飞行中的泡泡
        private boolean shotOn;
        private float sx, sy, svx, svy;
        private int scol;
        private Shader bg;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("bubble", Context.MODE_PRIVATE);
            tuneAll();   // 面板一打开就列全
            best = prefs.getInt("best" + sfxKey, 0);
            unlocked = Math.max(1, Math.min(BubbleGrid.LEVELS, prefs.getInt("unlock" + sfxKey, 1)));
            level = unlocked - 1;
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            kid.hairStyle = Toon.HAIR_PIGTAIL; kid.hair = 0xFF3E2723; kid.shirt = 0xFFFF7FAA; kid.pants = 0xFF8E6CEF;
            kid.shoes = 0xFFFFFFFF; kid.skirt = true; kid.rebuild();
            kid.face = -1; kid.snapFace();
            for (int i = 0; i < 6; i++) {
                int c = BASE[i];
                light[i] = Color.rgb(mix(Color.red(c), 255, 0.55f), mix(Color.green(c), 255, 0.55f), mix(Color.blue(c), 255, 0.55f));
                dark[i] = Color.rgb(mix(Color.red(c), 0, 0.3f), mix(Color.green(c), 0, 0.3f), mix(Color.blue(c), 0, 0.3f));
            }
            loadLevel(level);
            setFocusable(true);
        }

        private static int mix(int a, int b, float t) { return (int) (a + (b - a) * t); }

        // ------------------------------------------------------------ 流程

        /** 摆好这一关的泡泡（开始卡片上切换关卡时也会调用，当作预览）。 */
        /** 调参面板：家长可调的参数（都在原有数值上乘倍数 / 加减，宝宝模式照样生效）。 */
        private static float tAimSpeed() { return Tune.f("aim_speed", "瞄准转动速度", 1f, 0.4f, 1.6f, 0.1f); }
        private static float tShotSpeed() { return Tune.f("shot_speed", "泡泡飞行速度", 1f, 0.5f, 1.5f, 0.1f); }
        private static float tGuide() { return Tune.f("guide_len", "瞄准线长度", 1f, 0.5f, 3f, 0.1f); }
        private static int tDropMore() { return Tune.i("drop_more", "顶板下压前多打几发", 0, -2, 5); }
        private static void tuneAll() { tAimSpeed(); tShotSpeed(); tGuide(); tDropMore(); }

        private void loadLevel(int lv) {
            tuneAll();
            level = lv;
            grid.fillLevel(lv, baby);
            for (int i = 0; i < landT.length; i++) { landT[i] = 9; wobX[i] = 0; wobY[i] = 0; }
            ceilRows = 0; ceilY = 0; ceilFrom = 0; ceilTo = 0; ceilT = 1;
            dropEvery = Math.max(2, BubbleGrid.dropEvery(lv) + tDropMore());
            shotsToDrop = dropEvery;
            startCount = grid.count();
            shots = 0; rescues = 0;
            shotOn = false;
            clearDelay = -1; overDelay = -1;
            fxs.clear(); ui.fx.clear();
            cur = pickColor(); next = pickColor();
            loadT = 1; swapT = 1;
        }

        private void startLevel(int lv, boolean keepScore) {
            if (!keepScore) { score = 0; shownScore = 0; }
            levelStartScore = score;
            newRecord = false;
            loadLevel(lv);
            aim = 0; aimVel = 0;
            state = PLAY;
            pop(W / 2, 470, "第 " + (lv + 1) + " 关", 0xFF42A5F5, 80);
            kid.pose = Toon.IDLE; kid.jump(1);
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void levelClear() {
            state = CLEAR;
            cardT = -0.08f;
            float par = (float) Math.ceil(startCount / 2.4f);
            stars = shots <= par ? 3 : shots <= par * 1.6f ? 2 : 1;
            String sk = "star" + level + sfxKey;
            if (stars > prefs.getInt(sk, 0)) prefs.edit().putInt(sk, stars).apply();
            if (level + 2 > unlocked && level + 1 < BubbleGrid.LEVELS) {
                unlocked = level + 2;
                prefs.edit().putInt("unlock" + sfxKey, unlocked).apply();
            }
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
        }

        private void levelLost() {
            state = OVER;
            cardT = -0.08f;
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        private void saveBest() {
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt("best" + sfxKey, best).apply(); }
        }

        void onLeave() {
            hidden = true;
            leftHeld = rightHeld = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private int pickColor() {
            int mask = grid.colorMask();
            if (mask == 0) mask = (1 << BubbleGrid.colors(level, baby)) - 1;
            int n = Integer.bitCount(mask), k = random.nextInt(n);
            for (int i = 0; i < 6; i++) if ((mask & (1 << i)) != 0 && k-- == 0) return i;
            return 0;
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                leftHeld = rightHeld = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER || state == CLEAR) { state = TITLE; cardT = 0; loadLevel(Math.min(level, unlocked - 1)); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_BUTTON_X;
        }

        boolean keyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { leftHeld = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { rightHeld = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (!leftHeld) holdT = 0; leftHeld = true; return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (!rightHeld) holdT = 0; rightHeld = true; return true; }
                if (repeat > 0) return true;
                if (isOk(k)) { fire(); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_BUTTON_Y) { swap(); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_UP) return true;
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startLevel(level, false);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.12f) {
                    if (level + 1 < BubbleGrid.LEVELS) startLevel(level + 1, true);
                    else { state = TITLE; cardT = 0; loadLevel(0); }
                } else if (state == OVER && cardT > 0.12f) {
                    score = levelStartScore; shownScore = score;
                    startLevel(level, true);
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        int nl = Math.max(0, Math.min(unlocked - 1, level + d));
                        if (nl != level) { loadLevel(nl); levelPulse = 1; sound(Sfx.MOVE); }
                    } else if (state == PAUSE && d < 0) {
                        score = levelStartScore; shownScore = score;
                        startLevel(level, true);
                    }
                    return true;
                }
            }
            return false;
        }

        private boolean busy() { return shotOn || ceilT < 1 || clearDelay >= 0 || overDelay >= 0 || loadT < 0.6f; }

        private void fire() {
            if (busy()) return;
            double a = Math.toRadians(aim);
            float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
            sx = LX + dx * MOUTH; sy = LY + dy * MOUTH;
            svx = dx * SPEED; svy = dy * SPEED;
            scol = cur;
            shotOn = true;
            cur = next; next = pickColor();
            loadT = 0;
            recoilT = 0;
            kid.poke();
            sound(Sfx.SHOOT);
        }

        private void swap() {
            if (busy()) return;
            int t = cur; cur = next; next = t;
            swapT = 0;
            sound(Sfx.SWAP);
        }

        // ------------------------------------------------------------ 坐标

        private float cellX(int r, int c) { return FX + R + grid.colX(r, c) * 2 * R; }

        private float cellY(int r) { return FY + ceilY + R + r * RH; }

        /** (x,y) 处的泡泡会不会碰到顶板或已有的泡泡。 */
        private boolean hits(float x, float y) {
            if (y - R <= FY + ceilY) return true;
            float top = FY + ceilY + R;
            int r0 = Math.max(0, (int) ((y - top) / RH) - 1), r1 = Math.min(ROWS - 1, r0 + 3);
            float lim = (2 * R * 0.82f) * (2 * R * 0.82f);
            for (int r = r0; r <= r1; r++) {
                float cy = cellY(r), ddy = cy - y;
                if (ddy * ddy > lim) continue;
                for (int c = 0; c < grid.width(r); c++) {
                    if (grid.get(r, c) == BubbleGrid.EMPTY) continue;
                    float ddx = cellX(r, c) - x;
                    if (ddx * ddx + ddy * ddy < lim) return true;
                }
            }
            return false;
        }

        /** 离 (x,y) 最近、能放泡泡的空格（第一行，或者挨着别的泡泡）。返回编号，没有就 -1。 */
        private int snapCell(float x, float y) {
            int bestId = -1;
            float bestD = Float.MAX_VALUE;
            for (int r = 0; r < ROWS; r++) {
                float cy = cellY(r), ddy = cy - y;
                if (ddy * ddy > 9 * R * R * 4) continue;
                for (int c = 0; c < grid.width(r); c++) {
                    if (grid.get(r, c) != BubbleGrid.EMPTY) continue;
                    if (r > 0 && !grid.hasNeighbor(r, c)) continue;
                    float ddx = cellX(r, c) - x, d = ddx * ddx + ddy * ddy;
                    if (d < bestD) { bestD = d; bestId = r * COLS + c; }
                }
            }
            return bestId;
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
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时暂停
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            ui.fx.update(dt);
            kidJoy = Math.max(0, kidJoy - dt);
            if (state == PLAY) kid.pose = kidJoy > 0 ? Toon.HAPPY : deadWarn > 0.5f ? Toon.THINK : Toon.IDLE;
            else if (state == TITLE) kid.pose = Toon.WAVE;
            else if (state == PAUSE) kid.pose = Toon.IDLE;
            else if (state == CLEAR) kid.pose = Toon.HAPPY;
            else kid.pose = Toon.SAD;
            kid.update(dt);
            for (int i = fxs.size() - 1; i >= 0; i--) {
                Fx f = fxs.get(i);
                if (f.delay > 0) { f.delay -= dt; continue; }
                f.t += dt;
                if (f.kind != 0) { f.x += f.vx * dt; f.y += f.vy * dt; f.vy += 2000 * dt; }
                if (f.t >= f.life || f.y > H + 80) { fxs.remove(i); fxPool.add(f); }
            }
            cardT += dt;   // 秒，卡片动画交给 ui.beginCard
            scorePulse = Math.max(0, scorePulse - dt * 4);
            levelPulse = Math.max(0, levelPulse - dt * 3);
            dropPulse = Math.max(0, dropPulse - dt * 2);
            shake = Math.max(0, shake - dt);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            for (int i = 0; i < landT.length; i++) {
                if (landT[i] < 9) landT[i] += dt;
                if (wobX[i] != 0 || wobY[i] != 0) {   // 被碰到的泡泡晃一下，再缓缓回位
                    float k = Math.min(1, dt * 9);
                    wobX[i] -= wobX[i] * k; wobY[i] -= wobY[i] * k;
                    if (Math.abs(wobX[i]) + Math.abs(wobY[i]) < 0.2f) { wobX[i] = 0; wobY[i] = 0; }
                }
            }
            if (state == PAUSE || state == TITLE) return;

            // 顶板下压：带回弹的缓动
            if (ceilT < 1) {
                ceilT = Math.min(1, ceilT + dt / 0.55f);
                ceilY = ceilFrom + (ceilTo - ceilFrom) * easeOutBounce(ceilT);
                if (ceilT >= 1 && state == PLAY) checkDead();
            }
            recoilT += dt;
            loadT = Math.min(1, loadT + dt / 0.28f);
            swapT = Math.min(1, swapT + dt / 0.25f);
            if (clearDelay >= 0) { clearDelay -= dt; if (clearDelay < 0) levelClear(); }
            if (overDelay >= 0) { overDelay -= dt; if (overDelay < 0) levelLost(); }
            if (state != PLAY) return;

            // 瞄准：按住加速，松开滑一小段停下
            float dir = (rightHeld ? 1 : 0) - (leftHeld ? 1 : 0);
            if (dir != 0) holdT += dt;
            float speed = (55 + 75 * Math.min(1, holdT / 0.9f)) * tAimSpeed();
            aimVel += (dir * speed - aimVel) * Math.min(1, dt * (dir != 0 ? 10 : 14));
            aim += aimVel * dt;
            if (aim > 78) { aim = 78; aimVel = 0; }
            if (aim < -78) { aim = -78; aimVel = 0; }

            if (shotOn) moveShot(dt);
            if (!shotOn) buildGuide();

            int low = grid.lowestRow();
            deadWarn = low >= 0 && cellY(low) + R > DEAD - RH * 1.2f ? Math.min(1, deadWarn + dt * 3) : Math.max(0, deadWarn - dt * 3);
        }

        private void moveShot(float dt) {
            dt *= tShotSpeed();
            float dist = SPEED * dt;
            int steps = Math.max(1, (int) Math.ceil(dist / 8));
            float st = dt / steps;
            for (int i = 0; i < steps; i++) {
                sx += svx * st; sy += svy * st;
                if (sx < FX + R) { sx = 2 * (FX + R) - sx; svx = -svx; sound(Sfx.BOUNCE); }
                if (sx > FX + FW - R) { sx = 2 * (FX + FW - R) - sx; svx = -svx; sound(Sfx.BOUNCE); }
                if (hits(sx, sy)) {
                    int id = snapCell(sx, sy);
                    shotOn = false;
                    if (id >= 0) land(id / COLS, id % COLS, scol, svx, svy);
                    return;
                }
            }
        }

        private void land(int r, int c, int color, float vx, float vy) {
            grid.set(r, c, color);
            int id = r * COLS + c;
            landT[id] = 0;
            shots++;
            // 周围的泡泡被轻轻推开一下
            int[] nb = new int[6];
            int n = grid.neighbors(r, c, nb);
            float x0 = cellX(r, c), y0 = cellY(r);
            for (int i = 0; i < n; i++) {
                int j = nb[i];
                if (grid.cell[j] == BubbleGrid.EMPTY) continue;
                float ddx = cellX(j / COLS, j % COLS) - x0, ddy = cellY(j / COLS) - y0, len = (float) Math.sqrt(ddx * ddx + ddy * ddy);
                wobX[j] = ddx / len * 9; wobY[j] = ddy / len * 9;
            }
            int m = grid.flood(r, c, buf);
            if (m >= 3) {
                for (int i = 0; i < m; i++) {
                    int k = buf[i], rr = k / COLS, cc = k % COLS;
                    addFx(0, cellX(rr, cc), cellY(rr), 0, 0, grid.cell[k], i * 0.04f, 0.4f);
                    grid.cell[k] = BubbleGrid.EMPTY;
                }
                int gain = m * 10;
                score += gain;
                pop(x0, y0 - 40, "+" + gain, 0xFFFF8A3D, 46);
                kidJoy = m >= 5 ? 1.2f : 0.7f;
                int f = grid.floating(buf2);
                if (f > 0) {
                    for (int i = 0; i < f; i++) {
                        int k = buf2[i], rr = k / COLS, cc = k % COLS;
                        addFx(1, cellX(rr, cc), cellY(rr), (random.nextFloat() - 0.5f) * 220, -120 - random.nextFloat() * 260, grid.cell[k], m * 0.04f + i * 0.015f, 2.2f);
                        grid.cell[k] = BubbleGrid.EMPTY;
                    }
                    int fg = f * 20;
                    score += fg;
                    pop(x0, y0 - 100, "掉下 " + f + " 个 +" + fg, 0xFFFFA000, 44);
                    kidJoy = 1.2f;
                }
                scorePulse = 1;
                shake = m + f >= 8 ? 0.18f : 0.08f;
                sound(f > 0 ? Sfx.FALL : Sfx.POP);
                if (m + f >= 8) { pop(W / 2, 400, "太棒了！", Color.rgb(255, 167, 38), 70); kid.jump(1); }
            } else sound(Sfx.LAND);

            if (grid.count() == 0) {
                score += 300;
                pop(W / 2, 470, "全部清空 +300", 0xFF43A047, 66);
                ui.fx.burst(W / 2, 470, 0, 30, Ui.Fx.CONFETTI);
                ui.fx.burst(W / 2, 470, 0xFFFFCA28, 16);
                kidJoy = 2; kid.jump(1);
                clearDelay = 1.1f;
                return;
            }
            // 盘面上没有的颜色就换掉
            int mask = grid.colorMask();
            if ((mask & (1 << cur)) == 0) { cur = pickColor(); swapT = 0; }
            if ((mask & (1 << next)) == 0) { next = pickColor(); swapT = 0; }

            if (!baby) {
                shotsToDrop--;
                if (shotsToDrop <= 0) {
                    shotsToDrop = dropEvery;
                    ceilRows++;
                    ceilFrom = ceilY; ceilTo = ceilRows * RH; ceilT = 0;
                    dropPulse = 1; shake = 0.15f;
                    sound(Sfx.DROP);
                    return;   // 落定后再检查有没有碰线
                }
            }
            checkDead();
        }

        private void checkDead() {
            int low = grid.lowestRow();
            if (low < 0 || cellY(low) + R <= DEAD) return;
            if (baby) {   // 宝宝模式：帮忙把碰线的几行泡泡变成星星飞走
                for (int r = ROWS - 1; r >= 0; r--) {
                    if (cellY(r) + R <= DEAD - RH * 1.5f) break;
                    for (int c = 0; c < grid.width(r); c++) {
                        int v = grid.get(r, c);
                        if (v == BubbleGrid.EMPTY) continue;
                        addFx(0, cellX(r, c), cellY(r), 0, 0, v, c * 0.03f, 0.4f);
                        ui.fx.burst(cellX(r, c), cellY(r), light[v], 2);
                        grid.set(r, c, BubbleGrid.EMPTY);
                    }
                }
                int f = grid.floating(buf2);
                for (int i = 0; i < f; i++) {
                    int k = buf2[i];
                    addFx(1, cellX(k / COLS, k % COLS), cellY(k / COLS), (random.nextFloat() - 0.5f) * 200, -150, grid.cell[k], 0.2f, 2.2f);
                    grid.cell[k] = BubbleGrid.EMPTY;
                }
                rescues++;
                pop(W / 2, 560, "没关系，继续加油！", 0xFFFF5C8A, 56);
                sound(Sfx.FALL);
                if (grid.count() == 0) clearDelay = 1.1f;
                return;
            }
            overDelay = 0.8f;
            shake = 0.25f;
            kid.hurt();
        }

        /** 瞄准线：按真实路线模拟，碰墙反弹，碰到泡泡停。宝宝模式更长，还画出落点。 */
        private void buildGuide() {
            double a = Math.toRadians(aim);
            float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
            float x = LX + dx * MOUTH, y = LY + dy * MOUTH;
            float maxLen = (baby ? 1600 : 470) * tGuide(), step = 6, gap = 34, len = 0;
            float phase = (time * 70) % gap;
            float nextDot = phase;
            guideN = 0;
            ghostOn = false;
            while (len < maxLen && guideN < guide.length / 2) {
                x += dx * step; y += dy * step; len += step;
                if (x < FX + R) { x = 2 * (FX + R) - x; dx = -dx; }
                if (x > FX + FW - R) { x = 2 * (FX + FW - R) - x; dx = -dx; }
                if (hits(x, y)) {
                    if (baby) {
                        int id = snapCell(x, y);
                        if (id >= 0) { ghostOn = true; ghostX = cellX(id / COLS, id % COLS); ghostY = cellY(id / COLS); }
                    }
                    break;
                }
                if (len >= nextDot) {
                    guide[guideN * 2] = x; guide[guideN * 2 + 1] = y;
                    guideN++;
                    nextDot += gap;
                }
            }
        }

        private void addFx(int kind, float x, float y, float vx, float vy, int color, float delay, float life) {
            Fx f = fxPool.isEmpty() ? new Fx() : fxPool.remove(fxPool.size() - 1);
            f.kind = kind; f.x = x; f.y = y; f.vx = vx; f.vy = vy; f.color = color; f.delay = delay; f.life = life; f.t = 0;
            if (fxs.size() < 300) fxs.add(f); else fxPool.add(f);
        }

        private void pop(float x, float y, String s, int color, float size) { ui.fx.text(x, y, s, color, size); }

        // ------------------------------------------------------------ 缓动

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
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            ui.frame(s, ox, oy, w, h);
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(40, 53, 147), Color.rgb(123, 31, 162), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 一闪一闪的小星星
            for (int i = 0; i < 40; i++) {
                float px = (i * 397) % 1600, py = (i * 211) % 880 + 10;
                if (px > FX - 30 && px < FX + FW + 30) continue;
                float tw = 0.5f + 0.5f * (float) Math.sin(time * (1.2f + i % 5 * 0.3f) + i);
                paint.setColor(Color.argb((int) (60 + 150 * tw), 255, 255, 255));
                c.drawCircle(X(px), Y(py), (2 + i % 3) * s, paint);
            }
            drawField(c);
            drawLauncher(c);
            for (Fx f : fxs) drawFx(c, f);
            float ka = state == PLAY ? 1 : 1 - Ui.clamp(Math.max(0, cardT) / 0.3f);
            if (ka > 0.01f) { kid.alpha = ka; kid.draw(c, X(1370), Y(860), 250 * s); kid.alpha = 1; }
            ui.fx.draw(c);
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c);
            Tune.draw(c, w, h);
        }

        private void drawField(Canvas c) {
            // 场地底板
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(X(FX - 14), Y(FY - 50), X(FX + FW + 14), Y(LY + 50));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            paint.setColor(Color.argb(120, 20, 20, 60));
            rect.set(X(FX), Y(FY - 40), X(FX + FW), Y(LY + 40));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            // 底线：快碰到时变红、跳动
            float wy = DEAD;
            int lc = deadWarn > 0 ? Color.argb((int) (140 + 110 * deadWarn * (0.5f + 0.5f * Math.sin(time * 10))), 255, 82, 82) : Color.argb(110, 255, 255, 255);
            paint.setColor(lc);
            for (float x = FX + 10; x < FX + FW - 10; x += 36) {
                rect.set(X(x), Y(wy - 3), X(x + 20), Y(wy + 3));
                c.drawRoundRect(rect, 3 * s, 3 * s, paint);
            }
            // 顶板（糖果条纹），下压时连着一截杆子
            float bottom = FY + ceilY;
            paint.setColor(Color.rgb(255, 224, 178));
            rect.set(X(FX), Y(FY - 40), X(FX + FW), Y(bottom));
            c.drawRect(rect, paint);
            c.save();
            c.clipRect(X(FX), Y(FY - 40), X(FX + FW), Y(bottom));
            paint.setColor(Color.rgb(255, 171, 145));
            for (float x = FX - 80; x < FX + FW + 80; x += 48) {
                path.reset();
                path.moveTo(X(x), Y(FY - 40)); path.lineTo(X(x + 24), Y(FY - 40));
                path.lineTo(X(x + 24 - (bottom - FY + 40) * 0.5f), Y(bottom)); path.lineTo(X(x - (bottom - FY + 40) * 0.5f), Y(bottom));
                path.close();
                c.drawPath(path, paint);
            }
            c.restore();
            paint.setColor(Color.rgb(230, 81, 0));
            rect.set(X(FX), Y(bottom - 8), X(FX + FW), Y(bottom));
            c.drawRect(rect, paint);
            // 还剩几发顶板就要往下压：一排小圆点
            if (!baby && (state == PLAY || state == PAUSE)) {
                float k = 1 + 0.25f * (float) Math.sin(dropPulse * Math.PI);
                for (int i = 0; i < dropEvery; i++) {
                    float dx = FX + FW / 2 + (i - (dropEvery - 1) / 2f) * 26;
                    paint.setColor(i < shotsToDrop ? Color.WHITE : Color.argb(90, 0, 0, 0));
                    c.drawCircle(X(dx), Y(FY - 20), 7 * s * k, paint);
                }
            }
            // 泡泡
            for (int r = 0; r < ROWS; r++) {
                float cy = cellY(r);
                for (int col = 0; col < grid.width(r); col++) {
                    int v = grid.get(r, col);
                    if (v == BubbleGrid.EMPTY) continue;
                    int id = r * COLS + col;
                    float sqx = 1, sqy = 1, lt = landT[id];
                    if (lt < 0.35f) {   // 刚粘上：压扁再弹回
                        float p = lt / 0.35f, sq = (float) Math.sin(p * Math.PI * 2) * (1 - p) * 0.18f;
                        sqx = 1 + sq; sqy = 1 - sq;
                    }
                    drawBubble(c, cellX(r, col) + wobX[id], cy + wobY[id], 1, v, 255, sqx, sqy, true);
                }
            }
            if (state == PLAY) {
                // 瞄准虚线：越远越淡
                for (int i = 0; i < guideN; i++) {
                    float fade = 1 - i / (float) Math.max(1, guideN + 2);
                    paint.setColor(Color.argb((int) (220 * fade), 255, 255, 255));
                    c.drawCircle(X(guide[i * 2]), Y(guide[i * 2 + 1]), 6 * s, paint);
                }
                if (ghostOn && !shotOn) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(4 * s);
                    paint.setColor((light[cur] & 0x00FFFFFF) | ((int) (150 + 80 * Math.sin(time * 6)) << 24));
                    c.drawCircle(X(ghostX), Y(ghostY), R * 0.9f * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            if (shotOn) drawBubble(c, sx, sy, 1, scol, 255, 1, 1, true);
        }

        private void drawLauncher(Canvas c) {
            float recoil = recoilT < 0.25f ? (float) Math.sin(recoilT / 0.25f * Math.PI) * (1 - recoilT / 0.25f) : 0;
            // 发射管
            c.save();
            c.translate(X(LX), Y(LY));
            c.rotate(aim);
            c.scale(s, s);
            paint.setColor(Toon.OUTLINE);
            rect.set(-29, -MOUTH - 9 + recoil * 14, 29, 5);
            c.drawRoundRect(rect, 22, 22, paint);
            paint.setColor(Color.rgb(144, 202, 249));
            rect.set(-24, -MOUTH - 4 + recoil * 14, 24, 0);
            c.drawRoundRect(rect, 18, 18, paint);
            paint.setColor(Color.rgb(100, 181, 246));
            for (int i = 0; i < 3; i++) {
                rect.set(-24, -MOUTH + 10 + i * 16 + recoil * 14, 24, -MOUTH + 16 + i * 16 + recoil * 14);
                c.drawRect(rect, paint);
            }
            paint.setColor(Color.argb(90, 255, 255, 255));   // 管子上的高光
            rect.set(-16, -MOUTH + recoil * 14, -8, -10);
            c.drawRoundRect(rect, 4, 4, paint);
            c.restore();
            // 云朵底座 + 笑脸：先描深色边，再填白，下半截压一点暗
            float bob = (float) Math.sin(time * 2.4f) * 3;
            for (int pass = 0; pass < 2; pass++) {
                float o = pass == 0 ? 5 : 0;
                paint.setColor(pass == 0 ? Toon.OUTLINE : Color.WHITE);
                c.drawCircle(X(LX - 52), Y(LY + 30 + bob), (34 + o) * s, paint);
                c.drawCircle(X(LX + 52), Y(LY + 30 + bob), (34 + o) * s, paint);
                c.drawCircle(X(LX), Y(LY + 14 + bob), (50 + o) * s, paint);
                rect.set(X(LX - 80 - o), Y(LY + 26 + bob - o), X(LX + 80 + o), Y(LY + 64 + bob + o));
                c.drawRoundRect(rect, (20 + o) * s, (20 + o) * s, paint);
            }
            paint.setColor(Color.rgb(227, 236, 250));
            rect.set(X(LX - 78), Y(LY + 50 + bob), X(LX + 78), Y(LY + 62 + bob));
            c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            paint.setColor(Color.rgb(55, 71, 79));
            float blink = (time % 4) < 0.12f ? 0.2f : 1;
            rect.set(X(LX - 24), Y(LY + 26 + bob - 6 * blink), X(LX - 14), Y(LY + 26 + bob + 6 * blink));
            c.drawOval(rect, paint);
            rect.set(X(LX + 14), Y(LY + 26 + bob - 6 * blink), X(LX + 24), Y(LY + 26 + bob + 6 * blink));
            c.drawOval(rect, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.5f * s);
            rect.set(X(LX - 10), Y(LY + 32 + bob), X(LX + 10), Y(LY + 46 + bob));
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(255, 205, 210));
            c.drawCircle(X(LX - 36), Y(LY + 40 + bob), 7 * s, paint);
            c.drawCircle(X(LX + 36), Y(LY + 40 + bob), 7 * s, paint);
            // 等着发射的泡泡：从“下一个”的位置滑进管口
            if (state == PLAY || state == PAUSE || state == TITLE) {
                double a = Math.toRadians(aim);
                float mx = LX + (float) Math.sin(a) * (MOUTH - 26), my = LY - (float) Math.cos(a) * (MOUTH - 26);
                float e = easeOutBack(loadT), es = easeInOutCubic(swapT);
                float bx = NX + (mx - NX) * e, by = NY + (my - NY) * e;
                if (swapT < 1) { bx = NX + (mx - NX) * es; by = NY + (my - NY) * es - (float) Math.sin(swapT * Math.PI) * 50; }
                if (!shotOn || loadT > 0) drawBubble(c, bx, by, 0.9f, cur, 255, 1, 1, true);
                // 下一个：小篮子里
                float nk = loadT < 1 ? easeOutBack(loadT) : 1;
                float nx = swapT < 1 ? mx + (NX - mx) * es : NX, ny = swapT < 1 ? my + (NY - my) * es + (float) Math.sin(swapT * Math.PI) * 30 : NY;
                paint.setColor(Toon.OUTLINE);
                rect.set(X(NX - 40), Y(NY), X(NX + 40), Y(NY + 38));
                c.drawRoundRect(rect, 15 * s, 15 * s, paint);
                paint.setColor(Color.rgb(161, 136, 127));
                rect.set(X(NX - 36), Y(NY + 4), X(NX + 36), Y(NY + 34));
                c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                drawBubble(c, nx, ny, 0.7f * nk, next, 255, 1, 1, false);
                paint.setColor(Color.rgb(121, 85, 72));
                rect.set(X(NX - 38), Y(NY + 10), X(NX + 38), Y(NY + 22));
                c.drawRoundRect(rect, 6 * s, 6 * s, paint);
            }
        }

        private void drawBubble(Canvas c, float x, float y, float k, int v, int alpha, float sqx, float sqy, boolean face) {
            float r = R * k * s, cx = X(x), cy = Y(y);
            c.save();
            c.scale(sqx, sqy, cx, cy);
            paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(cx, cy, r + Math.max(1.5f, r * 0.07f), paint);
            paint.setColor((dark[v] & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(cx, cy, r, paint);
            paint.setColor((BASE[v] & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(cx - r * 0.06f, cy - r * 0.08f, r * 0.88f, paint);
            paint.setColor((light[v] & 0x00FFFFFF) | ((alpha * 200 / 255) << 24));
            rect.set(cx - r * 0.62f, cy - r * 0.68f, cx - r * 0.12f, cy - r * 0.32f);
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(alpha * 230 / 255, 255, 255, 255));
            c.drawCircle(cx - r * 0.42f, cy - r * 0.5f, r * 0.12f, paint);
            if (face && k > 0.5f) {
                paint.setColor(Color.argb(alpha * 200 / 255, 40, 30, 40));
                c.drawCircle(cx - r * 0.26f, cy + r * 0.08f, r * 0.11f, paint);
                c.drawCircle(cx + r * 0.26f, cy + r * 0.08f, r * 0.11f, paint);
            }
            c.restore();
        }

        private void drawFx(Canvas c, Fx f) {
            if (f.delay > 0) {   // 还没轮到：先在原地画着（破掉前的那一刻）
                drawBubble(c, f.x, f.y, 1, f.color, 255, 1, 1, true);
                return;
            }
            float t = Math.min(1, f.t / f.life);
            if (f.kind == 0) {   // 破掉：先胀一下，再变成一圈淡出的光环和小水珠
                float e = easeOutCubic(t);
                if (t < 0.3f) drawBubble(c, f.x, f.y, 1 + 0.25f * easeOutBack(t / 0.3f), f.color, (int) (255 * (1 - t / 0.3f)), 1, 1, true);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s * (1 - e));
                paint.setColor((light[f.color] & 0x00FFFFFF) | ((int) (255 * (1 - e)) << 24));
                c.drawCircle(X(f.x), Y(f.y), R * s * (0.8f + 0.9f * e), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor((BASE[f.color] & 0x00FFFFFF) | ((int) (230 * (1 - e)) << 24));
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3 + f.x;
                    float d = R * (0.6f + 1.4f * e);
                    c.drawCircle(X(f.x + (float) Math.cos(a) * d), Y(f.y + (float) Math.sin(a) * d), 5 * s * (1 - e), paint);
                }
            } else {   // 掉下去：慢慢淡出
                int a = (int) (255 * (1 - easeInCubic(t)));
                drawBubble(c, f.x, f.y, 1, f.color, a, 1, 1, true);
            }
        }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            ui.pill(c, 30, 26, 300, "⭐", "得分 " + Math.round(shownScore), 0xFFFF9F43, scorePulse);
            ui.pill(c, 30, 104, 300, "🏆", "最高 " + best, 0xFF26A69A, 0);
            ui.pill(c, 1320, 26, 250, "🎯", "第 " + (level + 1) + " 关", 0xFF42A5F5, 0);
            if (baby) ui.pill(c, 30, 182, 300, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c) {
            float t = Math.max(0, cardT);
            int accent = state == CLEAR ? 0xFF66BB6A : state == OVER ? 0xFFFF7043 : state == PAUSE ? 0xFFFFB300 : 0xFF5C6BC0;
            ui.beginCard(c, t, 900, 600, accent);
            String title, l1, l2 = null, btn;
            if (state == TITLE) {
                title = "泡泡射击";
                int st = prefs.getInt("star" + level + sfxKey, 0);
                float k = 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI);
                c.save();
                c.scale(k, k, X(800), Y(325));
                ui.title(c, (level > 0 ? "◀  " : "     ") + "第 " + (level + 1) + " 关" + (level < unlocked - 1 ? "  ▶" : "     "), 800, 340, 50, 0xFF5C6BC0);
                c.restore();
                ui.stars(c, 800, 415, st, 3, t);
                l1 = "◀ ▶ 瞄准 · OK 发射 · ▼ 换一个";
                l2 = "三个一样的颜色碰在一起就会破！";
                btn = "开始";
            } else if (state == PAUSE) {
                title = "暂停";
                ui.title(c, "第 " + (level + 1) + " 关 · 得分 " + score, 800, 345, 46, 0xFF8D6E63);
                l1 = "◀ 重新开始这一关";
                btn = "继续";
            } else if (state == CLEAR) {
                title = "过关啦！";
                ui.stars(c, 800, 340, stars, 3, t);
                ui.title(c, score + " 分" + (newRecord ? " · 新纪录！" : ""), 800, 440, 46, 0xFFFF8A3D);
                l1 = "用了 " + shots + " 发泡泡";
                btn = level + 1 < BubbleGrid.LEVELS ? "下一关" : "全部通关！";
            } else {
                title = "差一点点！";
                ui.title(c, score + " 分" + (newRecord ? " · 新纪录！" : ""), 800, 350, 50, 0xFFFF8A3D);
                l1 = "泡泡碰到底下的线啦，再试一次吧";
                btn = "再来一次";
            }
            ui.title(c, title, 800, 262, 80, accent);
            ui.center(c, l1, 800, 505, 32, 0xFF6D5A63);
            if (l2 != null) ui.center(c, l2, 800, 548, 32, 0xFF6D5A63);
            ui.button(c, 800, 612, 300, 84, "OK " + btn, accent, 1);
            ui.hints(c, 700, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), "返回 退出");
            kid.draw(c, X(430), Y(705), 190 * s);
            ui.endCard(c);
        }
    }
}
