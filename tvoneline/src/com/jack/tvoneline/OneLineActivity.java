package com.jack.tvoneline;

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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * 一笔画：从一个点出发，沿着线走，每条线只能走一次，把所有的线都画上颜色就过关。
 * 40 关，从三角形、小房子慢慢变复杂；每关都验证过能一笔画完（有两个“单数点”的关必须从其中一个出发）。
 * 先用方向键选起点、按 OK；然后按方向键沿着线走。这个方向只有一条线就直接走；有两条（比如直线旁边还有斜线）就先亮出一条，再按同一个方向换一条，OK 确认。
 * 往回走（按刚画的那条线的方向）或手柄 X / 菜单键 = 撤销一步；手柄 Y = 提示。走不动了按 OK 重来。返回键打开暂停卡片。
 * 宝宝模式（KidCare.baby()）：只有前 20 关；会标出能出发的点、一直亮着下一条该走的线，按 OK 就自动画这一条。
 */
public class OneLineActivity extends Activity {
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
        private static final int GALLERY = 0, PLAY = 1, PAUSE = 2, DONE = 3;
        private static final int COUNT = Levels.V.length, COLS = 8;
        private static final int UNDO = -2, NONE = -1;
        private static final float ANIM_T = 0.3f, CARD_AT = 2.2f;
        private static final float AREA_CX = 720, AREA_CY = 500, AREA_W = 860, AREA_H = 600;
        private static final int HL = Color.rgb(255, 213, 79);
        private static final float[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};

        static final class Bit { float x, y, vx, vy, rot, vr, life, max; int color; boolean star; }

        private final boolean[] done = new boolean[COUNT];
        private final float[] thumbK = new float[COUNT];
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private DashPathEffect dash;
        private float dashS = -1;
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        // 宝宝模式：只有前 20 关、全部解锁、标出起点和下一条线，OK 自动画
        private final boolean baby = KidCare.baby();
        private final String key = baby ? "_baby" : "";
        private final int count = baby ? 20 : COUNT;

        private int state = GALLERY, sel, lv;
        private float time, galleryT, cardT, enterT, doneT, lockShakeT = 9;

        // 当前关
        private int nv, ne;
        private float[] px, py;           // 点在虚拟画布上的位置
        private int[] ea, eb, deg, rainbow;
        private boolean[] used;
        private final int[] pathE = new int[64], pathV = new int[65];
        private int depth, cur = NONE, pick, startV = NONE, odd0 = NONE, odd1 = NONE;
        private float pickX, pickY, penSquash = 9, wrongT = 9, oddGlowT = 9, bumpT = 9, hintT = 9, stuckT;
        private int animE = NONE, animFrom, animTo, cand = NONE, queued = -1, hintE = NONE;
        private boolean animUndo, stuck;
        private float animT;
        private final int[] candList = new int[8];
        private final float[] candScore = new float[8];
        private int candN;
        private final float[] vPop = new float[32];

        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("oneline", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < COUNT; i++) { done[i] = prefs.getBoolean("d" + i + key, false); thumbK[i] = 1; }
            sel = Math.max(0, Math.min(count - 1, prefs.getInt("sel" + key, 0)));
            setFocusable(true);
        }

        private boolean unlocked(int i) { return baby || i < 3 || done[i] || done[i - 1]; }

        // ------------------------------------------------------------ 流程

        private void openLevel(int i) {
            lv = i;
            float[] v = Levels.V[i];
            int[] e = Levels.E[i];
            nv = v.length / 2; ne = e.length / 2;
            float minX = 1e9f, maxX = -1e9f, minY = 1e9f, maxY = -1e9f;
            for (int k = 0; k < nv; k++) {
                minX = Math.min(minX, v[2 * k]); maxX = Math.max(maxX, v[2 * k]);
                minY = Math.min(minY, v[2 * k + 1]); maxY = Math.max(maxY, v[2 * k + 1]);
            }
            float sp = Math.min(240, Math.min(AREA_W / Math.max(0.5f, maxX - minX), AREA_H / Math.max(0.5f, maxY - minY)));
            px = new float[nv]; py = new float[nv]; deg = new int[nv];
            for (int k = 0; k < nv; k++) {
                px[k] = AREA_CX + (v[2 * k] - (minX + maxX) / 2) * sp;
                py[k] = AREA_CY + (v[2 * k + 1] - (minY + maxY) / 2) * sp;
            }
            ea = new int[ne]; eb = new int[ne]; used = new boolean[ne]; rainbow = new int[ne];
            float[] hsv = {0, 0.62f, 0.95f};
            for (int k = 0; k < ne; k++) {
                ea[k] = e[2 * k]; eb[k] = e[2 * k + 1];
                deg[ea[k]]++; deg[eb[k]]++;
                hsv[0] = (k * 300f / Math.max(1, ne - 1) + 200) % 360;
                rainbow[k] = Color.HSVToColor(hsv);
            }
            odd0 = odd1 = NONE;
            for (int k = 0; k < nv; k++) if (deg[k] % 2 == 1) { if (odd0 == NONE) odd0 = k; else odd1 = k; }
            resetLevel();
            enterT = 0;
            bits.clear();
            state = PLAY;
            prefs.edit().putInt("sel" + key, i).apply();
            sound(Sfx.OPEN);
        }

        private void resetLevel() {
            java.util.Arrays.fill(used, false);
            depth = 0; cur = NONE; startV = NONE;
            animE = NONE; cand = NONE; queued = -1; stuck = false; hintE = NONE;
            pick = baby ? goodStart() : nearestCenter();
            pickX = px[pick]; pickY = py[pick];
            java.util.Arrays.fill(vPop, 9);
        }

        private int goodStart() { return odd0 != NONE ? odd0 : 0; }

        private int nearestCenter() {
            int best = 0; float bd = 1e9f;
            for (int k = 0; k < nv; k++) {
                float d = (px[k] - AREA_CX) * (px[k] - AREA_CX) + (py[k] - AREA_CY) * (py[k] - AREA_CY);
                if (d < bd) { bd = d; best = k; }
            }
            return best;
        }

        private int other(int e, int v) { return ea[e] == v ? eb[e] : ea[e]; }

        private void chooseStart(int v) {
            if (odd0 != NONE && deg[v] % 2 == 0) {   // 有单数点时，必须从单数点出发
                if (baby) { v = goodStart(); pick = v; }
                else {
                    wrongT = 0; oddGlowT = 0;
                    sound(Sfx.WRONG);
                    return;
                }
            }
            cur = v; startV = v; depth = 0; pathV[0] = v;
            penSquash = 0; vPop[v] = 0;
            sound(Sfx.START);
            afterMove();
        }

        /** 沿第 e 条线画过去。 */
        private void drawEdge(int e) {
            used[e] = true;
            pathE[depth] = e;
            pathV[depth + 1] = other(e, cur);
            depth++;
            animE = e; animFrom = cur; animTo = other(e, cur); animT = 0; animUndo = false;
            cand = NONE; hintT = 9;
            sound(Sfx.DRAW);
        }

        private void undo() {
            if (animE != NONE) return;
            if (depth == 0) {
                if (cur != NONE) {   // 还没画线：取消起点，重新选
                    pick = cur; pickX = px[pick]; pickY = py[pick];
                    cur = NONE; startV = NONE; cand = NONE; hintE = NONE; stuck = false;
                    sound(Sfx.UNDO);
                }
                return;
            }
            depth--;
            int e = pathE[depth];
            used[e] = false;
            animE = e; animFrom = cur; animTo = pathV[depth]; animT = 0; animUndo = true;
            cand = NONE; stuck = false;
            sound(Sfx.UNDO);
        }

        private void animDone() {
            cur = animTo;
            boolean wasUndo = animUndo;
            animE = NONE;
            penSquash = 0;
            if (!wasUndo) vPop[cur] = 0;
            if (depth == ne) { win(); return; }
            afterMove();
            if (queued >= 0) { int d = queued; queued = -1; dirKey(d); }
        }

        private void afterMove() {
            int free = 0;
            for (int k = 0; k < ne; k++) if (!used[k] && (ea[k] == cur || eb[k] == cur)) free++;
            boolean was = stuck;
            stuck = free == 0 && depth < ne;
            if (stuck && !was) { stuckT = 0; sound(Sfx.STUCK); }
            hintE = stuck ? NONE : hintEdge();
        }

        /** 下一条可以走的线（Fleury：能不走“桥”就不走桥），宝宝模式一直亮着，Y 键也能看。 */
        private int hintEdge() {
            if (cur == NONE) return NONE;
            int first = NONE;
            for (int k = 0; k < ne; k++) {
                if (used[k] || (ea[k] != cur && eb[k] != cur)) continue;
                if (first == NONE) first = k;
                if (!isBridge(k)) return k;
            }
            return first;
        }

        private final int[] stack = new int[64];
        private final boolean[] seen = new boolean[64];

        private boolean isBridge(int e) {
            int to = other(e, cur);
            java.util.Arrays.fill(seen, false);
            int sp = 0;
            stack[sp++] = to; seen[to] = true;
            while (sp > 0) {
                int u = stack[--sp];
                if (u == cur) return false;
                for (int k = 0; k < ne; k++) {
                    if (used[k] || k == e) continue;
                    int w;
                    if (ea[k] == u) w = eb[k]; else if (eb[k] == u) w = ea[k]; else continue;
                    if (!seen[w]) { seen[w] = true; stack[sp++] = w; }
                }
            }
            return true;
        }

        private void win() {
            state = DONE;
            doneT = 0;
            cand = NONE; hintE = NONE;
            if (!done[lv]) { done[lv] = true; prefs.edit().putBoolean("d" + lv + key, true).apply(); }
            for (int k = 0; k < nv; k++) sparks(px[k], py[k], 6, rainbow[k % ne]);
            sound(Sfx.WIN);
        }

        private void nextLevel() {
            sel = (lv + 1) % count;
            if (!unlocked(sel)) sel = lv;
            openLevel(sel);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void sparks(float x, float y, int cnt, int color) {
            for (int i = 0; i < cnt && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 120 + random.nextFloat() * 260;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f; b.color = color; b.star = true;
                bits.add(b);
            }
        }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == PLAY) { state = PAUSE; cardT = 0; sound(Sfx.CLICK); return false; }
            if (state == PAUSE || state == DONE) { state = GALLERY; galleryT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        private static int dirOf(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: return 3;
                default: return -1;
            }
        }

        boolean keyDown(int k, int repeat) {
            int d = dirOf(k);
            if (repeat > 0 && !(d >= 0 && state == GALLERY)) return true;
            if (state == PLAY) {
                if (d >= 0) { dirKey(d); return true; }
                if (isOk(k)) { okKey(); return true; }
                if (k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_DEL) { undo(); return true; }
                if (k == KeyEvent.KEYCODE_BUTTON_Y) {
                    if (cur != NONE && !stuck) { hintE = hintEdge(); hintT = 0; sound(Sfx.HINT); }
                    else if (cur == NONE) { oddGlowT = 0; sound(Sfx.HINT); }
                    return true;
                }
                return false;
            }
            if (state == GALLERY) {
                int r = sel / COLS, c = sel % COLS, rows = (count + COLS - 1) / COLS;
                switch (d) {
                    case 0: r = Math.max(0, r - 1); break;
                    case 1: c = Math.min(COLS - 1, c + 1); break;
                    case 2: r = Math.min(rows - 1, r + 1); break;
                    case 3: c = Math.max(0, c - 1); break;
                    default:
                        if (isOk(k)) {
                            if (unlocked(sel)) openLevel(sel);
                            else { lockShakeT = 0; sound(Sfx.WRONG); }
                            return true;
                        }
                        return false;
                }
                int ns = Math.min(count - 1, r * COLS + c);
                if (ns != sel) { sel = ns; sound(Sfx.MOVE); }
                return true;
            }
            if (state == DONE) {
                if (isOk(k) && doneT > CARD_AT + 0.2f) nextLevel();
                return true;
            }
            switch (k) {   // 暂停卡片
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply();
                    if (music != null) { if (musicOn) music.resume(); else music.pause(); }
                    sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    resetLevel(); state = PLAY; sound(Sfx.UNDO); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
            }
            if (isOk(k)) { state = PLAY; sound(Sfx.CLICK); return true; }
            return false;
        }

        private void okKey() {
            if (animE != NONE) return;
            if (cur == NONE) { chooseStart(pick); return; }
            if (stuck) { resetLevel(); sound(Sfx.UNDO); return; }   // 走不动了：重来
            if (cand == UNDO) { undo(); return; }
            if (cand >= 0) { drawEdge(cand); return; }
            if (baby && hintE != NONE) { drawEdge(hintE); return; }
            bumpT = 0;
        }

        private void dirKey(int d) {
            if (animE != NONE) { queued = d; return; }   // 正在画：记住这一下，画完接着走
            float ux = DX[d], uy = DY[d];
            if (cur == NONE) {   // 选起点：往这个方向找最近的点
                int best = NONE; float bc = 1e9f;
                for (int k = 0; k < nv; k++) {
                    if (k == pick) continue;
                    float dx = px[k] - px[pick], dy = py[k] - py[pick];
                    float along = dx * ux + dy * uy, perp = Math.abs(dx * uy - dy * ux);
                    if (along <= 1 || perp > along * 1.8f) continue;
                    float cost = along + perp * 2.2f;
                    if (cost < bc) { bc = cost; best = k; }
                }
                if (best != NONE) { pick = best; sound(Sfx.MOVE); }
                else bumpT = 0;
                return;
            }
            // 可以走的线（加上“往回走 = 撤销”），按方向接近程度排
            candN = 0;
            float[] score = candScore;
            for (int k = 0; k < ne; k++) {
                if (used[k] || (ea[k] != cur && eb[k] != cur)) continue;
                float sc = dirScore(other(k, cur), ux, uy);
                if (sc > 0.38f) addCand(k, sc, score);
            }
            if (depth > 0) {
                float sc = dirScore(pathV[depth - 1], ux, uy);
                if (sc > 0.38f) addCand(UNDO, sc, score);
            }
            if (candN == 0) { bumpT = 0; cand = NONE; sound(Sfx.WRONG); return; }
            if (candN == 1 || (score[0] >= 0.92f && score[1] < 0.6f)) {   // 这个方向只有一条线（或明显正对着）：直接走
                if (candList[0] == UNDO) undo(); else drawEdge(candList[0]);
                return;
            }
            // 这个方向有两条线：先亮出最近的一条，再按同一个方向换下一条，OK 确认
            int idx = -1;
            for (int i = 0; i < candN; i++) if (candList[i] == cand) idx = i;
            cand = candList[(idx + 1) % candN];
            sound(Sfx.MOVE);
        }

        private float dirScore(int to, float ux, float uy) {
            float dx = px[to] - px[cur], dy = py[to] - py[cur];
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            return len < 1 ? 0 : (dx * ux + dy * uy) / len;
        }

        private void addCand(int e, float sc, float[] score) {
            if (candN >= candList.length) return;
            int i = candN++;
            while (i > 0 && score[i - 1] < sc) { score[i] = score[i - 1]; candList[i] = candList[i - 1]; i--; }
            score[i] = sc; candList[i] = e;
        }

        // ------------------------------------------------------------ 更新

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (musicOn && music != null) music.restart();
            kick();
        }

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
            galleryT = Math.min(1, galleryT + dt / 0.4f);
            cardT = Math.min(1, cardT + dt / 0.4f);
            enterT = Math.min(1, enterT + dt / 0.45f);
            lockShakeT += dt; penSquash += dt; wrongT += dt; oddGlowT += dt; bumpT += dt; hintT += dt; stuckT += dt;
            for (int i = 0; i < vPop.length; i++) if (vPop[i] < 9) vPop[i] += dt;
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt;
                if (b.star) { b.vx *= 1 - dt * 2.5f; b.vy *= 1 - dt * 2.5f; } else b.vy += 60 * dt;
                b.rot += b.vr * dt;
                if (b.life <= 0 || b.y > H + 40) it.remove();
            }
            for (int i = 0; i < COUNT; i++)
                thumbK[i] += ((state == GALLERY && i == sel ? 1.12f : 1f) - thumbK[i]) * Math.min(1, dt * 12);
            if (px == null) return;
            if (cur == NONE) {   // 选点光圈缓动滑过去
                pickX += (px[pick] - pickX) * Math.min(1, dt * 16);
                pickY += (py[pick] - pickY) * Math.min(1, dt * 16);
            }
            if (state == DONE) {
                float before = doneT;
                doneT += dt;
                if (before < 0.8f && doneT >= 0.8f) confetti();
                if (before < CARD_AT && doneT >= CARD_AT) cardT = 0;
                return;
            }
            if (state != PLAY) return;
            if (animE != NONE) {
                animT += dt / ANIM_T;
                if (animT >= 1) { animT = 1; animDone(); }
            }
        }

        private void confetti() {
            for (int i = 0; i < 70; i++) {
                Bit b = new Bit();
                b.x = random.nextFloat() * W; b.y = -20 - random.nextFloat() * 260;
                b.vx = (random.nextFloat() - 0.5f) * 140; b.vy = 150 + random.nextFloat() * 220;
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 600;
                b.max = b.life = 3.5f; b.color = rainbow[random.nextInt(ne)]; b.star = false;
                bits.add(b);
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }

        private static int alpha(int color, float a) {
            return (color & 0x00FFFFFF) | ((int) (255 * clamp01(a) * (Color.alpha(color) / 255f)) << 24);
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
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(200, 230, 201), Color.rgb(187, 222, 251), Shader.TileMode.CLAMP);
                bgH = h;
            }
            if (dashS != s) { dash = new DashPathEffect(new float[]{16 * s, 14 * s}, 0); dashS = s; }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景：慢慢转的小星星
            text.setTextSize(30 * s);
            for (int i = 0; i < 12; i++) {
                float bx = (i * 331 + time * 10) % 1700 - 50, by = 60 + (i * 173) % 820;
                text.setColor(Color.argb(55, 255, 255, 255));
                c.save();
                c.rotate(time * 20 + i * 40, X(bx), Y(by));
                c.drawText("★", X(bx), Y(by) + 10 * s, text);
                c.restore();
            }
            if (state == GALLERY) drawGallery(c);
            else drawPlay(c);
            for (Bit b : bits) {
                float a = Math.min(1, b.life / b.max * 1.5f);
                if (b.star) {
                    text.setTextSize(30 * s);
                    text.setColor(alpha(b.color, a));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor(alpha(b.color, a));
                    c.save();
                    c.rotate(b.rot, X(b.x), Y(b.y));
                    rect.set(X(b.x - 9), Y(b.y - 5), X(b.x + 9), Y(b.y + 5));
                    c.drawRect(rect, paint);
                    c.restore();
                }
            }
            if (state == PAUSE) drawPauseCard(c);
            if (state == DONE && doneT >= CARD_AT) drawDoneCard(c);
        }

        // ---------------- 选关

        private void drawGallery(Canvas c) {
            float e = easeOutCubic(galleryT);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(64 * s);
            text.setColor(Color.argb(60, 0, 0, 0));
            c.drawText("一笔画", X(64 + 3), Y(96 + 3), text);
            text.setColor(Color.rgb(46, 125, 50));
            c.drawText("一笔画", X(64), Y(96), text);
            text.setTextAlign(Paint.Align.CENTER);
            // 标题旁边的小示范：三角形一笔画完
            float demo = (time * 0.7f) % 3.2f;
            float[] tx = {330, 380, 280}, ty = {40, 100, 100};
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(8 * s);
            for (int i = 0; i < 3; i++) {
                int a = i, b = (i + 1) % 3;
                paint.setColor(Color.argb(90, 255, 255, 255));
                c.drawLine(X(tx[a]), Y(ty[a]), X(tx[b]), Y(ty[b]), paint);
                float p = easeInOutCubic(clamp01((demo - i * 0.7f) / 0.6f));
                if (p > 0) {
                    paint.setColor(i == 0 ? Color.rgb(239, 83, 80) : i == 1 ? Color.rgb(255, 202, 40) : Color.rgb(66, 165, 245));
                    c.drawLine(X(tx[a]), Y(ty[a]), X(tx[a] + (tx[b] - tx[a]) * p), Y(ty[a] + (ty[b] - ty[a]) * p), paint);
                }
            }
            if (baby) pill(c, X(1440), Y(76), "👶 宝宝模式", 30 * s, Color.rgb(255, 205, 210), 1, 0);
            float tw = 150, th = 112, stepX = 182, stepY = 140, x0 = 800 - (COLS - 1) * stepX / 2, y0 = 220;
            for (int i = 0; i < count; i++) {
                int r = i / COLS, col = i % COLS;
                float x = x0 + col * stepX, y = y0 + r * stepY + (1 - e) * 60 * (r + 1);
                float sh = i == sel && lockShakeT < 0.4f ? (float) Math.sin(lockShakeT * 50) * 10 * (1 - lockShakeT / 0.4f) : 0;
                drawThumb(c, i, x + sh, y, tw, th, thumbK[i], i == sel, unlocked(i));
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb(200, 46, 125, 50));
            c.drawText("◀ ▶ ▲ ▼ 选关　　OK 开始", X(800), Y(880), text);
        }

        private void drawThumb(Canvas c, int i, float x, float y, float tw, float th, float k, boolean on, boolean open) {
            c.save();
            c.scale(k, k, X(x), Y(y));
            rect.set(X(x - tw / 2), Y(y - th / 2), X(x + tw / 2), Y(y + th / 2));
            paint.setColor(Color.argb(45, 0, 0, 0));
            c.save(); c.translate(0, 5 * s); c.drawRoundRect(rect, 16 * s, 16 * s, paint); c.restore();
            paint.setColor(open ? Color.WHITE : Color.rgb(207, 216, 220));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            if (open) {
                float[] v = Levels.V[i];
                int[] e = Levels.E[i];
                float mx = 0, my = 0;
                for (int q = 0; q < v.length / 2; q++) { mx = Math.max(mx, v[2 * q]); my = Math.max(my, v[2 * q + 1]); }
                float sc = Math.min((tw - 40) / Math.max(0.5f, mx), (th - 34) / Math.max(0.5f, my));
                float bx = x - mx * sc / 2, by = y - my * sc / 2 + 4;
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(4 * s);
                int m = e.length / 2;
                float[] hsv = {0, 0.62f, 0.95f};
                for (int q = 0; q < m; q++) {
                    if (done[i]) { hsv[0] = (q * 300f / Math.max(1, m - 1) + 200) % 360; paint.setColor(Color.HSVToColor(hsv)); }
                    else paint.setColor(Color.rgb(176, 190, 197));
                    int a = e[2 * q], b = e[2 * q + 1];
                    c.drawLine(X(bx + v[2 * a] * sc), Y(by + v[2 * a + 1] * sc), X(bx + v[2 * b] * sc), Y(by + v[2 * b + 1] * sc), paint);
                }
                paint.setColor(Color.rgb(84, 110, 122));
                for (int q = 0; q < v.length / 2; q++) c.drawCircle(X(bx + v[2 * q] * sc), Y(by + v[2 * q + 1] * sc), 3.5f * s, paint);
                if (done[i]) {
                    text.setTextSize(24 * s);
                    c.drawText("⭐", X(x + tw / 2 - 16), Y(y - th / 2 + 24), text);
                }
            } else {
                text.setTextSize(40 * s);
                text.setColor(Color.argb(170, 255, 255, 255));
                c.drawText("🔒", X(x), Y(y + 14), text);
            }
            // 关卡号
            String ns = String.valueOf(i + 1);
            text.setTextSize(22 * s);
            paint.setColor(Color.argb(open ? 220 : 120, 67, 160, 71));
            c.drawCircle(X(x - tw / 2 + 18), Y(y - th / 2 + 18), 15 * s, paint);
            text.setColor(Color.WHITE);
            c.drawText(ns, X(x - tw / 2 + 18), Y(y - th / 2 + 26), text);
            if (on) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6 * s);
                paint.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 193, 7));
                rect.set(X(x - tw / 2 - 6), Y(y - th / 2 - 6), X(x + tw / 2 + 6), Y(y + th / 2 + 6));
                c.drawRoundRect(rect, 20 * s, 20 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

        // ---------------- 画

        private void drawPlay(Canvas c) {
            float ent = easeOutBack(enterT);
            c.save();
            float sc = 0.85f + 0.15f * ent;
            if (state == DONE) {   // 完成：整张图轻轻弹一下再慢慢呼吸
                float t = doneT;
                sc *= 1 + 0.07f * (float) Math.sin(Math.min(1, t / 0.5f) * Math.PI) * (t < 0.5f ? 1 : 0) + 0.02f * (float) Math.sin(t * 3) * Math.min(1, t);
            }
            c.scale(sc, sc, X(AREA_CX), Y(AREA_CY));
            float lw = 15;
            paint.setStrokeCap(Paint.Cap.ROUND);
            // 还没画的线：灰色虚线
            paint.setPathEffect(dash);
            paint.setStrokeWidth(lw * s);
            paint.setColor(Color.argb(150, 255, 255, 255));
            for (int k = 0; k < ne; k++) {
                if (used[k] && k != animE) continue;
                c.drawLine(X(px[ea[k]]), Y(py[ea[k]]), X(px[eb[k]]), Y(py[eb[k]]), paint);
            }
            paint.setPathEffect(null);
            // 宝宝模式 / Y 键的提示线：一闪一闪 + 箭头往前跑
            boolean showHint = state == PLAY && hintE != NONE && animE == NONE && (baby || hintT < 2.5f);
            if (showHint) {
                int a = cur, b = other(hintE, cur);
                float glow = 0.45f + 0.35f * (float) Math.sin(time * 6);
                paint.setColor(alpha(Color.rgb(118, 255, 3), glow));
                paint.setStrokeWidth(lw * 1.9f * s);
                c.drawLine(X(px[a]), Y(py[a]), X(px[b]), Y(py[b]), paint);
                float f = (time * 0.9f) % 1f;
                drawArrow(c, px[a] + (px[b] - px[a]) * f, py[a] + (py[b] - py[a]) * f, px[b] - px[a], py[b] - py[a], Color.rgb(51, 105, 30), 1);
            }
            // 斜线候选：亮出来等 OK
            if (state == PLAY && cand != NONE && animE == NONE) {
                int to = cand == UNDO ? pathV[depth - 1] : other(cand, cur);
                float glow = 0.55f + 0.3f * (float) Math.sin(time * 8);
                paint.setColor(alpha(cand == UNDO ? Color.rgb(255, 138, 101) : Color.rgb(255, 193, 7), glow));
                paint.setStrokeWidth(lw * 2.1f * s);
                c.drawLine(X(px[cur]), Y(py[cur]), X(px[to]), Y(py[to]), paint);
                drawArrow(c, (px[cur] + px[to]) / 2, (py[cur] + py[to]) / 2, px[to] - px[cur], py[to] - py[cur], Color.rgb(230, 81, 0), 1.3f);
                if (candN > 1) {   // 还有别的斜线可以换：画小点点提示
                    for (int i = 0; i < candN; i++) {
                        if (candList[i] == cand) continue;
                        int t2 = candList[i] == UNDO ? pathV[depth - 1] : other(candList[i], cur);
                        paint.setColor(Color.argb(110, 255, 193, 7));
                        c.drawCircle(X(px[cur] + (px[t2] - px[cur]) * 0.3f), Y(py[cur] + (py[t2] - py[cur]) * 0.3f), 9 * s, paint);
                    }
                }
            }
            // 已经画好的线：彩虹色
            paint.setStrokeWidth(lw * s);
            for (int i = 0; i < depth; i++) {
                int k = pathE[i];
                if (k == animE && !animUndo) continue;
                int a = pathV[i], b = pathV[i + 1];
                int col = rainbow[i];
                if (state == DONE) {   // 完成：一条接一条亮一下
                    float g = clamp01(1 - Math.abs(doneT * 8 - i * 0.9f) / 2.5f);
                    paint.setStrokeWidth(lw * (1 + 0.5f * g) * s);
                    col = lerpColor(col, Color.WHITE, g * 0.6f);
                }
                paint.setColor(col);
                c.drawLine(X(px[a]), Y(py[a]), X(px[b]), Y(py[b]), paint);
            }
            paint.setStrokeWidth(lw * s);
            float penX, penY;
            if (cur == NONE) { penX = pickX; penY = pickY; }
            else { penX = px[cur]; penY = py[cur]; }
            if (animE != NONE) {   // 正在画（或撤销）的那一条
                float p = easeInOutCubic(clamp01(animT));
                float fx = px[animFrom], fy = py[animFrom], tx = px[animTo], ty = py[animTo];
                penX = fx + (tx - fx) * p; penY = fy + (ty - fy) * p;
                paint.setColor(rainbow[depth - (animUndo ? 0 : 1)]);
                if (animUndo) c.drawLine(X(tx), Y(ty), X(penX), Y(penY), paint);   // 线往回缩
                else c.drawLine(X(fx), Y(fy), X(penX), Y(penY), paint);
            }
            // 点
            for (int k = 0; k < nv; k++) drawVertex(c, k);
            // 选起点的光圈
            if (state == PLAY && cur == NONE) {
                float sh = wrongT < 0.4f ? (float) Math.sin(wrongT * 50) * 12 * (1 - wrongT / 0.4f) : 0;
                float pr = 34 + 5 * (float) Math.sin(time * 6);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7 * s);
                paint.setColor(wrongT < 0.6f ? Color.rgb(239, 83, 80) : Color.rgb(255, 112, 67));
                c.drawCircle(X(pickX + sh), Y(pickY), pr * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            if (cur != NONE || animE != NONE) drawPen(c, penX, penY);
            c.restore();
            drawHud(c);
            if (state == PLAY && stuck) drawStuck(c);
        }

        private static int lerpColor(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private void drawArrow(Canvas c, float x, float y, float dx, float dy, int color, float k) {
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 1) return;
            float ux = dx / len, uy = dy / len, sz = 18 * k;
            paint.setColor(color);
            path.reset();
            path.moveTo(X(x + ux * sz), Y(y + uy * sz));
            path.lineTo(X(x - ux * sz * 0.6f - uy * sz * 0.8f), Y(y - uy * sz * 0.6f + ux * sz * 0.8f));
            path.lineTo(X(x - ux * sz * 0.6f + uy * sz * 0.8f), Y(y - uy * sz * 0.6f - ux * sz * 0.8f));
            path.close();
            c.drawPath(path, paint);
        }

        private void drawVertex(Canvas c, int k) {
            float x = px[k], y = py[k];
            float r = 17;
            if (vPop[k] < 0.35f) r *= 1 + 0.35f * (float) Math.sin(vPop[k] / 0.35f * Math.PI);
            // 能出发的点：宝宝模式一直标着；选错起点 / 按 Y 时闪一会儿
            boolean glow = state == PLAY && cur == NONE && odd0 != NONE && (k == odd0 || k == odd1) && oddGlowT < 1.8f;
            boolean babyStart = state == PLAY && cur == NONE && baby && k == goodStart();
            if (glow || babyStart || (state == PLAY && cur == NONE && odd0 == NONE && oddGlowT < 1.8f && k == 0)) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                paint.setColor(Color.argb((int) (90 + 80 * g), 118, 255, 3));
                c.drawCircle(X(x), Y(y), (30 + 10 * g) * s, paint);
                if (babyStart) {
                    text.setTextSize(36 * s);
                    float bob = 6 * (float) Math.sin(time * 5);
                    c.drawText("👇", X(x), Y(y - 44 + bob), text);
                }
            }
            paint.setColor(Color.argb(60, 0, 0, 0));
            c.drawCircle(X(x), Y(y + 4), r * s, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(k == startV ? Color.rgb(255, 112, 67) : Color.rgb(84, 110, 122));
            c.drawCircle(X(x), Y(y), r * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** 小画笔：一个圆圆的黄色小家伙，走到一个点会压扁再弹回来。 */
        private void drawPen(Canvas c, float x, float y) {
            float sq = penSquash < 0.3f ? (float) Math.sin(penSquash / 0.3f * Math.PI * 2) * (1 - penSquash / 0.3f) * 0.22f : 0;
            float wig = bumpT < 0.35f ? (float) Math.sin(bumpT * 45) * 8 * (1 - bumpT / 0.35f) : 0;
            c.save();
            c.translate(X(x + wig), Y(y));
            c.scale(s * (1 + sq), s * (1 - sq));
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-24, 14, 24, 28);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(255, 202, 40));
            c.drawCircle(0, -6, 27, paint);
            paint.setColor(Color.rgb(255, 236, 179));
            c.drawCircle(-9, -16, 8, paint);
            paint.setColor(Color.rgb(55, 71, 79));
            float blink = (time % 3.4f) < 0.12f ? 0.2f : 1;
            rect.set(-12, -12 - 4 * blink, -4, -12 + 4 * blink); c.drawOval(rect, paint);
            rect.set(4, -12 - 4 * blink, 12, -12 + 4 * blink); c.drawOval(rect, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            rect.set(-8, -8, 8, 4);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(140, 244, 143, 177));
            c.drawCircle(-17, -2, 4.5f, paint);
            c.drawCircle(17, -2, 4.5f, paint);
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 27, 94, 32));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {   // 固定宽度：文字靠左，位数变化时不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c) {
            float size = 34 * s, cy0 = Y(60), left = X(40);
            String a = "第 " + (lv + 1) + " 关", b = "✏ " + depth + "/" + ne;
            float wa = Math.max(pw("第 88 关", size), pw(a, size)), wb = Math.max(pw("✏ 88/88", size), pw(b, size));
            pill(c, left + wa / 2, cy0, a, size, Color.WHITE, 1, wa);
            pill(c, left + wa + size * 0.6f + wb / 2, cy0, b, size, HL, 1, wb);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wa + wb + size * 1.2f + wbb / 2, cy0, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
            if (state != PLAY && state != PAUSE) return;
            // 右边：操作小图示
            float x = 1400, y = 300;
            text.setTextSize(30 * s);
            text.setColor(Color.argb(210, 27, 94, 32));
            if (cur == NONE) {
                c.drawText("◀ ▲ ▼ ▶  选起点", X(x), Y(y), text);
                c.drawText("OK  从这里开始", X(x), Y(y + 60), text);
                if (!baby) c.drawText("Y  哪里能开始？", X(x), Y(y + 120), text);
            } else {
                c.drawText("◀ ▲ ▼ ▶  沿线走", X(x), Y(y), text);
                c.drawText("两条线：再按一下换 · OK 走", X(x), Y(y + 60), text);
                c.drawText("↶  往回走 / X  退一步", X(x), Y(y + 120), text);
                if (!baby) c.drawText("Y  提示", X(x), Y(y + 180), text);
            }
        }

        private void drawStuck(Canvas c) {
            float t = easeOutBack(clamp01(stuckT / 0.4f));
            float cx = X(AREA_CX), cy = Y(842);
            c.save();
            c.scale(t, t, cx, cy);
            rect.set(cx - 360 * s, cy - 42 * s, cx + 360 * s, cy + 42 * s);
            paint.setColor(Color.argb(230, 255, 255, 255));
            c.drawRoundRect(rect, 42 * s, 42 * s, paint);
            text.setTextSize(36 * s);
            text.setColor(Color.rgb(230, 81, 0));
            c.drawText("差一点点！ OK 重来 · 往回走退一步", cx, cy + 13 * s, text);
            c.restore();
        }

        // ---------------- 卡片

        private void cardFrame(Canvas c, float cx, float cy, float cw, float ch, float t, boolean dim) {
            if (dim) {
                paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
                c.drawRect(0, 0, getWidth(), getHeight(), paint);
            }
            float e = easeOutBack(t);
            c.translate(0, (1 - e) * 110 * s);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(242, 27, 94, 32));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, 36 * s, 36 * s, paint);
        }

        private void drawPauseCard(Canvas c) {
            float t = Math.max(0, cardT);
            float cx = X(800), cy = Y(450), cw = 760 * s, ch = 480 * s;
            c.save();
            cardFrame(c, cx, cy, cw, ch, t, true);
            float top = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(HL);
            text.setTextSize(78 * s);
            c.drawText("⏸ 休息一下", cx, top + 110 * s, text);
            text.setTextSize(34 * s);
            text.setColor(Color.WHITE);
            c.drawText("OK  继续", cx, top + 200 * s, text);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText("◀  重新开始", cx, top + 260 * s, text);
            c.drawText("▲ 🎵 " + (musicOn ? "开" : "关") + "　　▼ 🔊 " + (soundOn ? "开" : "关"), cx, top + 330 * s, text);
            text.setTextSize(28 * s);
            text.setColor(Color.argb(170, 255, 255, 255));
            c.drawText("返回  选关", cx, top + 410 * s, text);
            c.restore();
        }

        private void drawDoneCard(Canvas c) {
            float t = Math.max(0, cardT);
            float cx = X(1400), cy = Y(560), cw = 300 * s, ch = 470 * s;
            c.save();
            cardFrame(c, cx, cy, cw, ch, t, false);
            float top = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            float bounce = 1 + 0.06f * (float) Math.sin(time * 4);
            c.save();
            c.scale(bounce, bounce, cx, top + 110 * s);
            text.setTextSize(100 * s);
            text.setColor(Color.WHITE);
            c.drawText("🌟", cx, top + 145 * s, text);
            c.restore();
            text.setTextSize(46 * s);
            text.setColor(HL);
            c.drawText("第 " + (lv + 1) + " 关", cx, top + 225 * s, text);
            text.setTextSize(40 * s);
            text.setColor(Color.WHITE);
            c.drawText("一笔画完！", cx, top + 290 * s, text);
            text.setTextSize(32 * s);
            c.drawText("OK  下一关 ▶", cx, top + 370 * s, text);
            text.setTextSize(26 * s);
            text.setColor(Color.argb(180, 255, 255, 255));
            c.drawText("返回  选关", cx, top + 430 * s, text);
            c.restore();
        }
    }
}
