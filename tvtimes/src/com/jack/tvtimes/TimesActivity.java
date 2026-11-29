package com.jack.tvtimes;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowManager;

/**
 * 乘法口诀：松鼠“栗栗”在果树下分果子。
 * - 二～九的口诀章节：树上结了 A×B 个果子，按 OK 一堆一堆地分进 A 个果篮（每堆 B 个，篮子上数着 B、2B、3B……），
 *   分完再选“一共几个”。
 * - 混合章节：A、B 都是 2～9 随机。
 * - 口诀接龙章节：“三四（　）”，在口诀竹牌上补上缺的那一句，选中的答案会先虚虚地落在空格里，OK 确定。
 * 答错的选项轻轻摇一摇然后变灰，让孩子再试；连续答错两次，正确答案会亮起来。不扣分，不结束。
 * 宝宝模式：只有 2、3、5 的口诀，每堆只有 1～3 个，3 个选项。
 */
public class TimesActivity extends Activity {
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

    static class GameView extends LearnBase {
        private static final int FILL = 0, ASK = 1, RIGHT = 2;
        private static final int MIXED = 8, RHYME = 9;
        private static final int MAXF = 81;
        private static final int[] BABY_TABLE = {2, 3, 5};
        private static final int[] BUB = {
                Color.rgb(255, 112, 67), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};
        private static final int[] TRAY = {
                Color.rgb(255, 167, 38), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106), Color.rgb(236, 99, 140)};
        private static final String[] ICONS = {"2×", "3×", "4×", "5×", "6×", "7×", "8×", "9×", "×?", "三四"};
        private static final String[] NAMES = {"二的口诀", "三的口诀", "四的口诀", "五的口诀", "六的口诀", "七的口诀", "八的口诀", "九的口诀", "混合练习", "口诀接龙"};
        private static final String[] B_ICONS = {"2×", "3×", "5×"};
        private static final String[] B_NAMES = {"二的口诀", "三的口诀", "五的口诀"};

        private final Critter squirrel = Critter.fox();   // 松鼠“栗栗”
        // 一整轮的题目袋子：每个数是 a*10+b，用完再洗
        private final int[] bag = new int[80];
        private int bagN, bagPos, lastKey = -1;

        // 当前题
        private int A, B, prod, nOpt, ansIdx, sel, phase, filled;
        private boolean rhyme;
        private final int[] optV = new int[4];
        private final String[] optL = new String[4];
        private final boolean[] dis = new boolean[4];
        private final float[] shake = new float[4];
        private float qT, phaseT, selShown, happyT = 9, oopsT = 9, lastLaunch;
        private String eqLine = "";

        // 果子
        private int nF;
        private final float[] hx = new float[MAXF], hy = new float[MAXF], gx = new float[MAXF], gy = new float[MAXF];
        private final float[] grpStart = new float[9];
        private float fr, rb, cw;

        GameView(Context context) {
            super(context, "times");
            setup("乘法口诀", ICONS, NAMES, B_ICONS, B_NAMES, true, 8, 6);
            levelCol = 0xFF8BC34A; accent = 0xFF9CCC65; titleCol = 0xFF558B2F;
            hudLevelIcon = "🍎"; hudLevelWord = "第 ";
            skyTop = Color.rgb(225, 245, 254); skyBottom = Color.rgb(255, 249, 196);
            squirrel.body = Color.rgb(181, 101, 29); squirrel.belly = Color.rgb(255, 224, 178);
            squirrel.inner = Color.rgb(93, 64, 55); squirrel.rebuild();
            squirrel.lookFront = true;
            squirrel.face = -1;
        }

        // ------------------------------------------------------------ 出题

        private int table() { return baby ? BABY_TABLE[level] : level + 2; }

        @Override
        void newRound() {
            lastKey = -1;
            bagN = 0; bagPos = 0;
            squirrel.pose = Toon.IDLE;
        }

        private void refillBag() {
            bagN = 0;
            if (!baby && level == RHYME) {
                for (int a = 2; a <= 9; a++) for (int b = a; b <= 9; b++) bag[bagN++] = a * 10 + b;
            } else if (!baby && level == MIXED) {
                for (int a = 2; a <= 9; a++) for (int b = 2; b <= 9; b++) bag[bagN++] = a * 10 + b;
            } else {
                int k = table();
                for (int g = baby ? 1 : 2; g <= (baby ? 3 : 9); g++) bag[bagN++] = k * 10 + g;
            }
            for (int i = bagN - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = bag[i]; bag[i] = bag[j]; bag[j] = t; }
            if (bagN > 1 && bag[0] == lastKey) { int t = bag[0]; bag[0] = bag[bagN - 1]; bag[bagN - 1] = t; }
            bagPos = 0;
        }

        @Override
        void newQuestion() {
            if (bagPos >= bagN) refillBag();
            int key = bag[bagPos++];
            lastKey = key;
            A = key / 10; B = key % 10;
            prod = A * B;
            rhyme = !baby && level == RHYME;
            nOpt = baby ? 3 : 4;
            int[] v = TimesData.options(random, A, B, nOpt, rhyme);
            for (int i = 0; i < nOpt; i++) {
                optV[i] = v[i];
                optL[i] = rhyme ? TimesData.productWord(v[i]) : String.valueOf(v[i]);
                dis[i] = false; shake[i] = 9;
                if (v[i] == prod) ansIdx = i;
            }
            sel = nOpt / 2; selShown = sel;
            qT = 0; phaseT = 0; filled = 0; lastLaunch = -9;
            eqLine = A + " × " + B;
            if (rhyme) {
                phase = ASK;
                say("接上口诀！", 2.2f);
            } else {
                phase = FILL;
                layoutFruit();
                say(qIndex == 0 ? "按 OK 分一堆" : A + " 堆，每堆 " + B + " 个", 2.4f);
            }
        }

        /** 摆好果子：树上的位置（随机、不挤在一起）和进篮子后的位置。 */
        private void layoutFruit() {
            nF = A * B;
            fr = nF <= 12 ? 30 : nF <= 24 ? 25 : nF <= 48 ? 20 : 16;
            float md = fr * 2.1f;
            for (int i = 0; i < nF; i++) {
                float bx = 0, by = 0;
                for (int t = 0; t < 40; t++) {
                    double ang = random.nextDouble() * Math.PI * 2, rr = Math.sqrt(random.nextDouble());
                    bx = 820 + (float) (Math.cos(ang) * rr) * (400 - fr);
                    by = 215 + (float) (Math.sin(ang) * rr) * (140 - fr);
                    boolean ok = true;
                    for (int j = 0; j < i && ok; j++) {
                        float dx = hx[j] - bx, dy = hy[j] - by;
                        if (dx * dx + dy * dy < md * md) ok = false;
                    }
                    if (ok) break;
                }
                hx[i] = bx; hy[i] = by;
            }
            cw = Math.min(170, 1200f / A);
            int cols = B > 4 ? 2 : 1;
            float slotW = (cw - 16) / cols;
            rb = Math.min(22, slotW / 2 - 2);
            for (int g = 0; g < A; g++) {
                float cx = basketX(g);
                for (int j = 0; j < B; j++) {
                    int c = j % cols, r = j / cols;
                    gx[g * B + j] = cx + (c - (cols - 1) / 2f) * slotW;
                    gy[g * B + j] = 640 - rb - r * (2 * rb + 3);
                }
                grpStart[g] = -1;
            }
        }

        private float basketX(int g) { return 820 + (g - (A - 1) / 2f) * cw; }
        private float optX(int i) { return 780 + (i - (nOpt - 1) / 2f) * 250; }
        private static final float FLY = 0.6f, STAG = 0.05f;
        private float landTime(int g) { return grpStart[g] + (B - 1) * STAG + FLY; }

        // ------------------------------------------------------------ 输入

        @Override
        boolean gameKey(int k) {
            if (phase == FILL) {
                if (isOk(k) && filled < A) {
                    grpStart[filled] = qT;
                    sound(Sfx.POP);
                    if (sfx != null && soundOn) sfx.count(filled);
                    filled++;
                    lastLaunch = qT;
                    squirrel.poke();
                    if (filled == A) say(A + " 堆，每堆 " + B + " 个", 2f);
                }
                return true;
            }
            if (phase != ASK) return true;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { moveSel(-1); return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { moveSel(1); return true; }
            if (isOk(k)) { if (!dis[sel]) answer(sel); return true; }
            if (!rhyme && k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) {
                int dg = k - KeyEvent.KEYCODE_0;
                for (int i = 0; i < nOpt; i++) if (optV[i] == dg && !dis[i]) { sel = i; answer(i); return true; }
            }
            return true;
        }

        private void moveSel(int d) {
            int n = sel + d;
            while (n >= 0 && n < nOpt && dis[n]) n += d;
            if (n >= 0 && n < nOpt) { sel = n; sound(Sfx.MOVE); }
        }

        private void answer(int i) {
            if (optV[i] == prod) {
                phase = RIGHT; phaseT = 0; sel = i;
                cheer(optX(i), 790, Color.rgb(255, 235, 59));
                say(TimesData.kou(A, B), 2f);
                happyT = 0;
                squirrel.jump(1);
            } else {
                oops();
                dis[i] = true; shake[i] = 0;
                oopsT = 0;
                squirrel.poke();
                say(wrongNow >= 2 ? "看这个亮亮的！" : "再试试看～", 1.8f);
                if (dis[sel]) moveSel(1);
                if (dis[sel]) moveSel(-1);
            }
        }

        // ------------------------------------------------------------ 更新

        @Override
        void updateGame(float dt) {
            qT += dt; phaseT += dt; happyT += dt; oopsT += dt;
            for (int i = 0; i < nOpt; i++) shake[i] += dt;
            selShown = approach(selShown, sel, 16, dt);
            if (phase == FILL && filled == A && qT >= landTime(A - 1) + 0.5f) {
                phase = ASK; phaseT = 0; say("一共有几个？", 2f);
            }
            if (phase == RIGHT && phaseT > 2.2f) nextQuestion();
            squirrel.pose = happyT < 1.2f ? Toon.HAPPY : oopsT < 1.3f ? Toon.SAD : Toon.IDLE;
            squirrel.update(dt);
        }

        // ------------------------------------------------------------ 画面

        @Override
        void drawBackground(Canvas c) {
            ui.sky(c, skyTop, skyBottom);
            paint.setColor(Color.argb(90, 255, 213, 79));
            c.drawCircle(X(1480), Y(150), (70 + 6 * (float) Math.sin(time * 1.4)) * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(1480), Y(150), 52 * s, paint);
            ui.cloud(c, (200 + time * 12) % 1900 - 150, 130, 190, 210);
            ui.cloud(c, (1000 + time * 8) % 1900 - 150, 70, 150, 180);
            meadow(c, 700);
        }

        @Override
        void drawGame(Canvas c) {
            if (rhyme) drawRhyme(c); else drawFruit(c);
            drawOptions(c);
            float feet = 700, x = 1460;
            squirrel.draw(c, X(x), Y(feet), 270 * s);
            drawBubble(c, x - 20, feet - 285);
        }

        private void drawCrown(Canvas c) {
            // 树干
            paint.setColor(Toon.OUTLINE);
            rect.set(X(770), Y(300), X(870), Y(705));
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(141, 110, 99));
            rect.set(X(775), Y(300), X(865), Y(705));
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(X(830), Y(300), X(865), Y(705));
            c.drawRect(rect, paint);
            // 树冠：描边一层、绿色一层、亮面一层
            for (int pass = 0; pass < 3; pass++) {
                float grow = pass == 0 ? 7 : 0;
                paint.setColor(pass == 0 ? Toon.OUTLINE : pass == 1 ? Color.rgb(102, 187, 106) : Color.argb(120, 200, 230, 160));
                float sh = pass == 2 ? -26 : 0, k = pass == 2 ? 0.8f : 1;
                oval(c, 820 + sh, 215 + sh * 0.6f, 430 * k + grow, 150 * k + grow);
                oval(c, 470 + sh, 250 + sh * 0.6f, 150 * k + grow, 105 * k + grow);
                oval(c, 1170 + sh, 250 + sh * 0.6f, 150 * k + grow, 105 * k + grow);
                oval(c, 640 + sh, 120 + sh * 0.6f, 190 * k + grow, 90 * k + grow);
                oval(c, 1000 + sh, 120 + sh * 0.6f, 190 * k + grow, 90 * k + grow);
            }
        }

        private void oval(Canvas c, float cx, float cy, float rx, float ry) {
            rect.set(X(cx - rx), Y(cy - ry), X(cx + rx), Y(cy + ry));
            c.drawOval(rect, paint);
        }

        private void drawFruit(Canvas c) {
            drawCrown(c);
            // 果篮：托盘 + 数着数的牌子
            for (int g = 0; g < A; g++) {
                float cx = basketX(g);
                int col = TRAY[g % 4];
                float in = easeOutBack((qT - 0.1f - g * 0.04f) / 0.35f);
                if (in <= 0.01f) continue;
                float l = cx - cw / 2 + 6, r = cx + cw / 2 - 6;
                c.save();
                c.scale(in, in, X(cx), Y(665));
                ui.panel(c, l, 645, r, 690, 16, col);
                boolean landed = grpStart[g] >= 0 && qT >= landTime(g);
                if (landed) {
                    float pop = 1 + 0.18f * (float) Math.sin(Math.PI * clamp01((qT - landTime(g)) / 0.4f));
                    c.save();
                    c.scale(pop, pop, X(cx), Y(668));
                    ui.label(c, String.valueOf((g + 1) * B), cx, 680, 38, Color.WHITE, Toon.dark(col, 0.6f), Paint.Align.CENTER);
                    c.restore();
                }
                c.restore();
            }
            // 果子
            for (int i = 0; i < nF; i++) {
                int g = i / B, j = i % B;
                float x, y, r;
                if (grpStart[g] < 0) {
                    float sway = (float) Math.sin(time * 2 + i) * 2.5f;
                    x = hx[i] + sway; y = hy[i] + (float) Math.cos(time * 1.7 + i * 1.3) * 2;
                    r = fr;
                    if (phase == FILL && g == filled) {   // 下一堆会晃一晃，提示是它们
                        float w = 1 + 0.1f * (float) Math.sin(time * 6);
                        r = fr * w;
                    }
                } else {
                    float t = (qT - grpStart[g] - j * STAG) / FLY;
                    float e = easeInOutCubic(t);
                    x = lerp(hx[i], gx[i], e); y = lerp(hy[i], gy[i], e) - (float) Math.sin(Math.PI * clamp01(t)) * 130;
                    r = lerp(fr, rb, e);
                    if (t > 1) r = rb * (1 + 0.15f * (float) Math.sin(Math.PI * clamp01((t - 1) / 0.5f)));
                    if (phase == RIGHT) r = rb * (1 + 0.12f * (float) Math.sin(Math.PI * clamp01((phaseT - g * 0.05f) / 0.4f)));
                }
                apple(c, x, y, r, 0xFFE53935);
            }
            drawEquation(c);
        }

        private void drawEquation(Canvas c) {
            ui.panel(c, 50, 175, 400, 435, 36, Color.WHITE);
            ui.center(c, eqLine, 225, 280, 84, 0xFF558B2F);
            boolean done = phase == RIGHT;
            float k = done ? 1 + 0.2f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.35f)) : 1;
            c.save();
            c.scale(k, k, X(225), Y(360));
            ui.center(c, done ? "= " + prod : "= ?", 225, 365, 84, done ? 0xFFE65100 : Ui.INK);
            c.restore();
            if (done) ui.center(c, TimesData.kou(A, B), 225, 415, 44, 0xFF6D5A63);
            else if (phase == FILL) ui.center(c, "OK 分一堆 " + filled + "/" + A, 225, 415, 34, 0xFF6D5A63);
        }

        private void drawRhyme(Canvas c) {
            // 竹牌：口诀里每个字一块小木牌，缺的那句是一块空牌
            boolean small = prod < 10;
            int lo = Math.min(A, B), hi = Math.max(A, B);
            String[] head = small ? new String[]{TimesData.cnNum(lo), TimesData.cnNum(hi), "得"}
                    : new String[]{TimesData.cnNum(lo), TimesData.cnNum(hi)};
            String word = TimesData.productWord(prod);
            float tw = 150, gap = 22, aw = word.length() * 118 + 32;
            float total = head.length * (tw + gap) + aw;
            float x = 800 - total / 2;
            float y = 245;
            ui.panel(c, x - 60, y - 70, x + total + 60, y + 230, 44, 0xFFFFF3D6);
            for (int i = 0; i < head.length; i++) {
                float in = easeOutBack((qT - 0.1f - i * 0.1f) / 0.35f);
                if (in <= 0.01f) { continue; }
                float cx = x + i * (tw + gap) + tw / 2;
                c.save();
                c.scale(in, in, X(cx), Y(y + 80));
                ui.panel(c, cx - tw / 2, y - 10, cx + tw / 2, y + 170, 26, 0xFFFFE0A3);
                ui.center(c, head[i], cx, y + 128, 120, Ui.INK);
                c.restore();
            }
            float ax = x + head.length * (tw + gap) + aw / 2;
            boolean done = phase == RIGHT;
            float in = easeOutBack((qT - 0.1f - head.length * 0.1f) / 0.35f);
            c.save();
            c.scale(Math.max(0.01f, in), Math.max(0.01f, in), X(ax), Y(y + 80));
            float pop = done ? 1 + 0.12f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f)) : 1;
            c.scale(pop, pop, X(ax), Y(y + 80));
            ui.panel(c, ax - aw / 2, y - 10, ax + aw / 2, y + 170, 26, done ? 0xFFC8E6C9 : 0xFFFFFFFF);
            if (done) {
                ui.center(c, word, ax, y + 128, 120, 0xFF2E7D32);
            } else if (phase == ASK) {
                String g = optL[sel];
                int a = 110 + (int) (40 * Math.sin(time * 5));
                ui.center(c, g, ax, y + 128, g.length() > 2 ? 100 : 120, Color.argb(a, 120, 144, 156));
            } else {
                ui.center(c, "？", ax, y + 128, 120, 0xFFB0BEC5);
            }
            c.restore();
            if (done) ui.center(c, eqLine + " = " + prod, 800, y + 300, 60, 0xFFE65100);
        }

        private void drawOptions(Canvas c) {
            if (phase == FILL) return;
            boolean hint = wrongNow >= 2 && phase == ASK;
            for (int i = 0; i < nOpt; i++) {
                float in = easeOutBack((phaseT - 0.05f - i * 0.07f) / 0.35f);
                if (rhyme) in = easeOutBack((qT - 0.55f - i * 0.07f) / 0.35f);
                if (in <= 0.01f) continue;
                float near = Math.max(0, 1 - Math.abs(i - selShown));
                boolean isAns = i == ansIdx;
                float k = 0.8f * in * (1 + 0.14f * near);
                int al = 255;
                float rot = 0;
                if (dis[i]) { al = 90; k *= 0.9f; }
                if (shake[i] < 0.6f) rot = (float) Math.sin(shake[i] * 30) * 14 * (1 - shake[i] / 0.6f);
                if (phase == RIGHT) {
                    if (isAns) k *= 1 + 0.2f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f));
                    else al = (int) (255 * (1 - 0.7f * easeInCubic(phaseT / 0.4f)));
                }
                String lab = optL[i];
                float size = lab.length() >= 3 ? 62 : lab.length() == 2 ? 78 : 92;
                bubble(c, optX(i), 790, k, rot, al, BUB[i % 4], lab, size, near > 0.5f && phase == ASK && !dis[i],
                        (hint || phase == RIGHT) && isAns);
            }
            if (phase == ASK) pointer(c, 780 + (selShown - (nOpt - 1) / 2f) * 250, 690);
        }
    }
}
