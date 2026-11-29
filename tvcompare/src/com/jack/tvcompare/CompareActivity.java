package com.jack.tvcompare;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowManager;

/**
 * 比一比：左右两个小场景，用 ◀ ▶ 选“更大 / 更长 / 更多 / 更高 / 更重 / 更远……”的那一个，OK 确定。
 * 选完之后两边的东西会被“拉到同一条基线上”做对比：大小并排站好并画出顶线，数量一一配对，铅笔左端对齐，
 * 高矮站到同一个地面，轻重放到跷跷板上，远近画出从小熊到它们的路。
 * 数字比大小（章节 8）：小鳄鱼张着嘴朝向大的那个，◀ ▶ 选 < = >，鳄鱼会跟着转向，选对了它一口吃掉大的数。
 * 答错不扣分：先轻轻晃一下，再把对比演给你看；数字题则变灰让你再试，连续答错两次正确的符号会亮起来。
 * 宝宝模式：只有大小、多少、长短，两边差得很大，每题 6 道。
 */
public class CompareActivity extends Activity {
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
        private static final int ASK = 0, REVEAL = 1, RIGHT = 2;
        private static final float PW = 300, PTOP = 250, PBOT = 700;   // 左右面板：中心 ±PW，高度
        private static final float[] PX = {410, 1190};
        private static final int[] BUB = {
                Color.rgb(255, 112, 67), Color.rgb(66, 165, 245), Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};
        private static final int[] PAN = {0xFFFFF3E0, 0xFFE3F2FD};
        private static final int[] PENCIL = {0xFFEF5350, 0xFF42A5F5, 0xFFFFCA28, 0xFF66BB6A, 0xFFAB47BC, 0xFFFF8A3D};
        private static final String[] ICONS = {"🍉 🍒", "🐥🐥🐥", "✏ ✏", "🌲 🌱", "🐘 🐭", "🚗", "◀ ▶", "5>3", "🏆"};
        private static final String[] NAMES = {"大小", "多少", "长短", "高矮", "轻重", "远近", "前后左右", "数字大小", "大挑战"};
        private static final String[] B_ICONS = {"🍉 🍒", "🐥🐥🐥", "✏ ✏"};
        private static final String[] B_NAMES = {"大小", "多少", "长短"};
        private static final String[] SYM = {"<", "=", ">"};
        private static final String[] SIDE = {"左边", "右边"};

        private final Critter hero = Critter.bear();
        private final Critter[] zoo = {Critter.cat(), Critter.bear(), Critter.bunny(), Critter.dog(), Critter.fox(), Critter.mouse(), Critter.chick(), Critter.frog()};
        private final DashPathEffect dash = new DashPathEffect(new float[]{18, 12}, 0);

        // 当前题
        private int type, phase, sel, ansSide, chosen, nSym = 3;
        private boolean more, correct;
        private int lastSig = -1;
        private float qT, phaseT, selShown, happyT = 9, oopsT = 9, shakeT = 9, fShown = 1, mouth;
        private String prompt = "", verdict = "";
        // 各题型的数据
        private final float[] sc = new float[2], off = new float[2], len = new float[2], hgt = new float[2], dpy = new float[2], dpx = new float[2];
        private final int[] cnt = new int[2], kind = new int[2], col = new int[2];
        private int itemKind, tallKind, posSub, refIdx, frontSide;
        private final int[] who = new int[3];
        private final float[] homeX = new float[20], homeY = new float[20];
        private final boolean[] dis = new boolean[3];
        private final float[] symShake = new float[3];
        private float beam, beamV;
        private int ansSym;

        GameView(Context context) {
            super(context, "compare");
            setup("比一比", ICONS, NAMES, B_ICONS, B_NAMES, true, 8, 6);
            levelCol = 0xFF26A69A; accent = 0xFF4DB6AC; titleCol = 0xFF00897B;
            hudLevelIcon = "🔍"; hudLevelWord = "第 ";
            skyTop = Color.rgb(224, 247, 250); skyBottom = Color.rgb(255, 249, 225);
            hero.lookFront = true;
            for (Critter z : zoo) z.lookFront = true;
        }

        // ------------------------------------------------------------ 出题

        @Override
        void newRound() { lastSig = -1; hero.pose = Toon.IDLE; }

        @Override
        void newQuestion() {
            int guard = 0, sig;
            do {   // 不连着出同一道（同题型 + 同一组数据）
                type = CompareData.typeFor(random, level, baby);
                generate();
                sig = signature();
            } while (sig == lastSig && ++guard < 30);
            lastSig = sig;
            phase = ASK; qT = 0; phaseT = 0; chosen = -1; correct = false; shakeT = 9; mouth = 0;
            sel = type == CompareData.NUM ? 1 : random.nextBoolean() ? 0 : 1;
            selShown = sel;
            for (int i = 0; i < 3; i++) { dis[i] = false; symShake[i] = 9; }
            beam = 0; beamV = 0;
            say(type == CompareData.NUM ? "鳄鱼要吃大的！" : qIndex == 0 ? "◀ ▶ 选一选" : "看一看", 2.2f);
        }

        private int signature() {
            switch (type) {
                case CompareData.SIZE: return 1000 + itemKind * 10 + (ansSide);
                case CompareData.COUNT: return 2000 + cnt[0] * 20 + cnt[1] + (more ? 500 : 0);
                case CompareData.LEN: return 3000 + (int) (len[0] + len[1] * 2) + (more ? 7 : 0);
                case CompareData.HEIGHT: return 4000 + (int) (hgt[0] * 3 + hgt[1]) + tallKind;
                case CompareData.WEIGHT: return 5000 + kind[0] * 30 + kind[1] + (more ? 700 : 0);
                case CompareData.DIST: return 6000 + (int) (dpy[0] + dpy[1] * 2) + (more ? 9 : 0);
                case CompareData.POS: return 7000 + who[0] * 100 + who[1] * 10 + who[2] + posSub * 500 + (more ? 3 : 0);
                default: return 8000 + cnt[0] * 30 + cnt[1];
            }
        }

        private void generate() {
            more = random.nextBoolean();
            switch (type) {
                case CompareData.SIZE: {
                    itemKind = random.nextInt(CompareData.SIZE_ITEMS.length);
                    float small = baby ? 0.4f : 0.48f + 0.22f * random.nextFloat();
                    boolean leftBig = random.nextBoolean();
                    sc[0] = leftBig ? 1 : small; sc[1] = leftBig ? small : 1;
                    off[0] = (random.nextInt(4) - 2) * 22; off[1] = (random.nextInt(4) - 2) * 22;
                    ansSide = more == leftBig ? 0 : 1;
                    prompt = "哪个更" + CompareData.ADJ[0][more ? 0 : 1] + "？";
                    break;
                }
                case CompareData.COUNT: {
                    int hi = baby ? 6 : 10;
                    cnt[0] = CompareData.rnd(random, 1, hi);
                    do cnt[1] = CompareData.rnd(random, 1, hi); while (cnt[1] == cnt[0] || (baby && Math.abs(cnt[0] - cnt[1]) < 3));
                    kind[0] = random.nextInt(CompareData.COUNT_ITEMS.length);
                    do kind[1] = random.nextInt(CompareData.COUNT_ITEMS.length); while (kind[1] == kind[0]);
                    ansSide = (cnt[0] > cnt[1]) == more ? 0 : 1;
                    scatter(0, cnt[0]); scatter(10, cnt[1]);
                    prompt = "哪边更" + CompareData.ADJ[1][more ? 0 : 1] + "？";
                    break;
                }
                case CompareData.LEN: {
                    float a = 230 + random.nextInt(291), b;
                    float minRatio = baby ? 1.7f : 1.25f;
                    do b = 230 + random.nextInt(291); while (Math.max(a, b) / Math.min(a, b) < minRatio);
                    len[0] = a; len[1] = b;
                    col[0] = random.nextInt(PENCIL.length);
                    do col[1] = random.nextInt(PENCIL.length); while (col[1] == col[0]);
                    off[0] = (random.nextInt(5) - 2) * 40; off[1] = (random.nextInt(5) - 2) * 40;
                    dpx[0] = (random.nextInt(3) - 1) * 24; dpx[1] = (random.nextInt(3) - 1) * 24;
                    ansSide = (a > b) == more ? 0 : 1;
                    prompt = "哪个更" + CompareData.ADJ[2][more ? 0 : 1] + "？";
                    break;
                }
                case CompareData.HEIGHT: {
                    tallKind = baby ? 0 : random.nextInt(3);
                    float a = 150 + random.nextInt(170), b;
                    do b = 150 + random.nextInt(170); while (Math.abs(a - b) < 45);
                    hgt[0] = a; hgt[1] = b;
                    kind[0] = random.nextInt(zoo.length);
                    do kind[1] = random.nextInt(zoo.length); while (kind[1] == kind[0]);
                    ansSide = (a > b) == more ? 0 : 1;
                    prompt = "谁更" + CompareData.ADJ[3][more ? 0 : 1] + "？";
                    break;
                }
                case CompareData.WEIGHT: {
                    int[] p = CompareData.weightPair(random, 6);
                    kind[0] = p[0]; kind[1] = p[1];
                    ansSide = (CompareData.W_KG[p[0]] > CompareData.W_KG[p[1]]) == more ? 0 : 1;
                    prompt = "谁更" + CompareData.ADJ[4][more ? 0 : 1] + "？";
                    break;
                }
                case CompareData.DIST: {
                    itemKind = random.nextInt(CompareData.DIST_ITEMS.length);
                    float a = 520 + random.nextInt(240), b;
                    do b = 520 + random.nextInt(240); while (Math.abs(a - b) < (baby ? 140 : 90));
                    dpy[0] = a; dpy[1] = b;
                    dpx[0] = 360 + random.nextInt(160); dpx[1] = 1080 + random.nextInt(160);
                    // 画面里越靠上越远
                    ansSide = (a < b) == more ? 0 : 1;
                    prompt = "哪个离我们更" + CompareData.ADJ[5][more ? 0 : 1] + "？";
                    break;
                }
                case CompareData.POS: {
                    posSub = random.nextInt(3) == 0 ? 1 : 0;   // 1/3 的题问前后
                    int a = random.nextInt(8), b, c2;
                    do b = random.nextInt(8); while (b == a);
                    do c2 = random.nextInt(8); while (c2 == a || c2 == b);
                    who[0] = a; who[1] = b; who[2] = c2;
                    if (posSub == 0) {   // 谁在 B 的左边 / 右边
                        refIdx = 1;
                        ansSide = more ? 1 : 0;   // more = 问右边
                        prompt = "谁在" + CompareData.A_NAME[b] + "的" + (more ? "右" : "左") + "边？";
                    } else {             // 谁在前面 / 后面：who[0]、who[1] 两个，frontSide 是站在前面的那个
                        frontSide = random.nextInt(2);
                        ansSide = more ? frontSide : 1 - frontSide;
                        prompt = "谁站在" + (more ? "前" : "后") + "面？";
                    }
                    break;
                }
                default: {   // NUM
                    int[] p = CompareData.numPair(random, level == CompareData.MIXED || level == 7 ? (level == 7 ? 10 : 15) : 10);
                    cnt[0] = p[0]; cnt[1] = p[1];
                    ansSym = CompareData.symbol(p[0], p[1]);
                    prompt = "选一选 < = >";
                    fShown = 1;
                    break;
                }
            }
        }

        /** 一堆小东西在面板里随机散开（不太挤）。base 是 homeX/homeY 的起点下标。 */
        private void scatter(int base, int n) {
            for (int i = 0; i < n; i++) {
                float bx = 0, by = 0;
                for (int t = 0; t < 30; t++) {
                    bx = (random.nextFloat() - 0.5f) * 440;
                    by = 330 + random.nextFloat() * 300;
                    boolean ok = true;
                    for (int j = 0; j < i && ok; j++) {
                        float dx = homeX[base + j] - bx, dy = homeY[base + j] - by;
                        if (dx * dx + dy * dy < 95 * 95) ok = false;
                    }
                    if (ok) break;
                }
                homeX[base + i] = bx; homeY[base + i] = by;
            }
        }

        // ------------------------------------------------------------ 输入

        @Override
        boolean gameKey(int k) {
            if (phase != ASK) return true;
            if (type == CompareData.NUM) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { moveSym(-1); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { moveSym(1); return true; }
                if (isOk(k)) { if (!dis[sel]) answerNum(sel); return true; }
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT && sel != 0) { sel = 0; sound(Sfx.MOVE); return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT && sel != 1) { sel = 1; sound(Sfx.MOVE); return true; }
            if (isOk(k)) { answer(sel); return true; }
            return true;
        }

        private void moveSym(int d) {
            int n = sel + d;
            while (n >= 0 && n < 3 && dis[n]) n += d;
            if (n >= 0 && n < 3) { sel = n; sound(Sfx.MOVE); }
        }

        private float optX(int i) { return 800 + (i - 1) * 250; }

        private void answer(int side) {
            chosen = side;
            correct = side == ansSide;
            phase = REVEAL; phaseT = 0;
            verdict = SIDE[ansSide] + "的更" + (type == CompareData.POS ? "" : CompareData.ADJ[typeIdx()][more ? 0 : 1]);
            if (type == CompareData.POS) verdict = SIDE[ansSide] + "的是它！";
            if (correct) {
                cheer(PX[side], 470, Color.rgb(255, 235, 59));
                happyT = 0; hero.jump(1);
                say(verdict, 2.4f);
            } else {
                oops();
                shakeT = 0; oopsT = 0; hero.poke();
                say("再看看！" + verdict, 2.6f);
            }
        }

        private int typeIdx() { return Math.min(type, 5); }

        private void answerNum(int sym) {
            if (sym == ansSym) {
                phase = RIGHT; phaseT = 0; chosen = sym; correct = true;
                cheer(800, 470, Color.rgb(255, 235, 59));
                happyT = 0;
                say(cnt[0] + " " + SYM[ansSym] + " " + cnt[1], 2.2f);
            } else {
                oops();
                dis[sym] = true; symShake[sym] = 0; oopsT = 0; shakeT = 0;
                say(wrongNow >= 2 ? "看这个亮亮的！" : "数一数点点～", 2f);
                if (dis[sel]) moveSym(1);
                if (dis[sel]) moveSym(-1);
            }
        }

        // ------------------------------------------------------------ 更新

        @Override
        void updateGame(float dt) {
            qT += dt; phaseT += dt; happyT += dt; oopsT += dt; shakeT += dt;
            for (int i = 0; i < 3; i++) symShake[i] += dt;
            selShown = approach(selShown, sel, 16, dt);
            if (type == CompareData.NUM) {
                // 鳄鱼跟着选中的符号转向：< 朝右，> 朝左，= 闭嘴微笑
                float target = sel == 2 ? -1 : sel == 0 ? 1 : fShown >= 0 ? 1 : -1;
                if (phase == RIGHT) target = ansSym == 2 ? -1 : 1;
                fShown = approach(fShown, target, 9, dt);
                float mt = sel == 1 && phase == ASK ? 0 : 0.55f + 0.35f * (float) Math.sin(time * 5);
                if (phase == RIGHT) mt = phaseT < 0.5f ? 1 : phaseT < 0.65f ? 1 - (phaseT - 0.5f) / 0.15f : ansSym == 1 ? 0 : 0.1f;
                mouth = approach(mouth, mt, 14, dt);
                if (phase == RIGHT && phaseT > 2.4f) nextQuestion();
            } else {
                // 跷跷板（轻重）：弹簧阻尼，沉下去晃两下
                float target = 0;
                if (type == CompareData.WEIGHT && phase != ASK) target = (CompareData.W_KG[kind[0]] > CompareData.W_KG[kind[1]] ? -1 : 1) * 0.3f * easeInOutCubic((phaseT - 0.5f) / 0.8f);
                beamV += ((target - beam) * 45 - beamV * 6) * dt;
                beam += beamV * dt;
                if (phase == REVEAL && phaseT > 3.2f) nextQuestion();
            }
            hero.pose = happyT < 1.2f ? Toon.HAPPY : oopsT < 1.2f ? Toon.SAD : Toon.IDLE;
            hero.update(dt);
            for (Critter z : zoo) { z.update(dt); }
        }

        private float rv() { return phase == ASK ? 0 : easeInOutCubic((phaseT - 0.45f) / 1.1f); }

        // ------------------------------------------------------------ 画面

        @Override
        void drawBackground(Canvas c) {
            ui.sky(c, skyTop, skyBottom);
            paint.setColor(Color.argb(90, 255, 213, 79));
            c.drawCircle(X(1480), Y(150), (70 + 6 * (float) Math.sin(time * 1.4)) * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(1480), Y(150), 52 * s, paint);
            ui.cloud(c, (300 + time * 12) % 1900 - 150, 130, 190, 210);
            meadow(c, 790);
        }

        @Override
        void drawGame(Canvas c) {
            if (type == CompareData.NUM) {
                drawNum(c);
            } else {
                ui.title(c, prompt, 800, 205, 72, 0xFF00796B);
                switch (type) {
                    case CompareData.SIZE: drawSize(c); break;
                    case CompareData.COUNT: drawCount(c); break;
                    case CompareData.LEN: drawLen(c); break;
                    case CompareData.HEIGHT: drawHeight(c); break;
                    case CompareData.WEIGHT: drawWeight(c); break;
                    case CompareData.DIST: drawDist(c); break;
                    default: drawPos(c); break;
                }
                if (phase == ASK) {
                    // 选中的那一边（远近题里是画面里的橙色圈）：上面一个跳动的小箭头
                    float px = type == CompareData.POS ? posX(sel) : lerp(PX[0], PX[1], selShown);
                    if (type != CompareData.DIST) pointer(c, px, type == CompareData.POS ? 330 : 262);
                    ui.center(c, "◀ ▶ 选　OK 确定", 800, 760, 34, 0xFF6D5A63);
                }
            }
            float hx = 1480, feet = 880;
            float hop = happyT < 0.7f ? (float) Math.sin(Math.PI * happyT / 0.7f) * 50 : 0;
            hero.draw(c, X(hx), Y(feet - hop), 190 * s);
            drawBubble(c, hx - 30, feet - 205);
        }

        /** 题面左右两个面板。selected 的那个有白色外框，发亮。 */
        private void panels(Canvas c, float fade) {
            for (int i = 0; i < 2; i++) {
                boolean on = phase == ASK && sel == i;
                float k = on ? 1.03f : 1;
                float shk = (phase == REVEAL && !correct && chosen == i && shakeT < 0.6f) ? (float) Math.sin(shakeT * 32) * 12 * (1 - shakeT / 0.6f) : 0;
                c.save();
                c.translate(X(shk), 0);
                c.scale(k, k, X(PX[i]), Y((PTOP + PBOT) / 2));
                if (on) ui.panel(c, PX[i] - PW - 10, PTOP - 10, PX[i] + PW + 10, PBOT + 10, 46, 0xFFFFFFFF);
                ui.panel(c, PX[i] - PW, PTOP, PX[i] + PW, PBOT, 40, PAN[i]);
                c.restore();
            }
        }

        /** 揭晓时，把面板淡淡地盖一层，里面的东西被拉出来对比。 */
        private void fadePanels(Canvas c, float r) {
            if (r <= 0) return;
            paint.setColor(Color.argb((int) (190 * r), 255, 252, 240));
            rect.set(X(PX[0] - PW - 12), Y(PTOP - 12), X(PX[1] + PW + 12), Y(PBOT + 12));
            c.drawRoundRect(rect, 46 * s, 46 * s, paint);
        }

        private void emoji(Canvas c, String e, float x, float base, float size, float k) {
            text.setTextSize(size * k * s);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            c.drawText(e, X(x), Y(base - 0.12f * size * k), text);
        }

        /** 选对的那一边的小弹跳。 */
        private float win(int side) {
            if (phase == ASK) return 1;
            boolean isAns = side == ansSide;
            if (!isAns) return 1;
            float t = clamp01((phaseT - 1.5f) / 0.5f);
            return 1 + 0.14f * (float) Math.sin(Math.PI * t);
        }

        private void dashedLine(Canvas c, float x0, float x1, float y, int color) {
            ui.stroke.setStrokeWidth(5 * s);
            ui.stroke.setColor(color);
            ui.stroke.setPathEffect(dash);
            c.drawLine(X(x0), Y(y), X(x1), Y(y), ui.stroke);
            ui.stroke.setPathEffect(null);
        }

        private void crown(Canvas c, int side, float x, float y) {   // 答案那一边头顶的小皇冠/对勾，对比结束后出现
            if (phase == ASK || side != ansSide) return;
            float k = easeOutBack((phaseT - 1.7f) / 0.4f);
            if (k <= 0.01f) return;
            text.setTextSize(64 * k * s);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            c.drawText("✅", X(x), Y(y), text);
        }

        // ---------- 大小
        private void drawSize(Canvas c) {
            panels(c, 0);
            float r = rv();
            fadePanels(c, r);
            String e = CompareData.SIZE_ITEMS[itemKind];
            for (int i = 0; i < 2; i++) {
                float size = 250 * sc[i];
                float x = lerp(PX[i], i == 0 ? 640 : 960, r);
                float base = lerp(650 + off[i], 650, r);
                float hop = phase == ASK ? (sel == i ? (float) Math.abs(Math.sin(time * 4)) * 14 : 0) : 0;
                emoji(c, e, x, base - hop, size, win(i));
                crown(c, i, x, base - size - 20);
                if (r > 0.95f) dashedLine(c, 520, 1080, base - size * 1.05f, i == ansSide ? 0xFF00897B : 0xFFB0BEC5);
            }
            if (r > 0.4f) {   // 同一条地面线
                ui.stroke.setStrokeWidth(6 * s);
                ui.stroke.setColor(Color.argb((int) (255 * clamp01(r)), 141, 110, 99));
                c.drawLine(X(470), Y(652), X(1130), Y(652), ui.stroke);
            }
        }

        // ---------- 多少
        private void drawCount(Canvas c) {
            panels(c, 0);
            float r = rv();
            fadePanels(c, r);
            for (int side = 0; side < 2; side++) {
                int n = cnt[side], base = side * 10;
                String e = CompareData.COUNT_ITEMS[kind[side]];
                for (int i = 0; i < n; i++) {
                    float st = clamp01(r * 1.6f - i * 0.05f);
                    float t = easeInOutCubic(st);
                    float tx = 385 + i * 84, ty = side == 0 ? 470 : 590;
                    float hx = PX[side] + homeX[base + i], hy = homeY[base + i];
                    float x = lerp(hx, tx, t), y = lerp(hy, ty, t) - (float) Math.sin(Math.PI * t) * 40;
                    float in = easeOutBack((qT - 0.1f - i * 0.04f) / 0.3f);
                    float k = win(side) * in;
                    if (k > 0.01f) emoji(c, e, x, y + 36, 74, k);
                }
            }
            if (r > 0.9f) {   // 一一对应：连线；多出来的圈起来
                int mn = Math.min(cnt[0], cnt[1]);
                ui.stroke.setStrokeWidth(4 * s);
                ui.stroke.setColor(Color.argb((int) (255 * clamp01((r - 0.9f) * 10)), 0, 150, 136));
                for (int i = 0; i < mn; i++) c.drawLine(X(385 + i * 84), Y(515), X(385 + i * 84), Y(552), ui.stroke);
                int mx = Math.max(cnt[0], cnt[1]);
                int big = cnt[0] > cnt[1] ? 0 : 1;
                float ty = big == 0 ? 470 : 590;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7 * s);
                paint.setColor(Color.argb((int) (160 + 90 * Math.sin(time * 6)), 255, 152, 0));
                float l0 = 385 + mn * 84 - 40, r0 = 385 + (mx - 1) * 84 + 40;
                rect.set(X(l0), Y(ty - 44), X(r0), Y(ty + 44));
                c.drawRoundRect(rect, 40 * s, 40 * s, paint);
                paint.setStyle(Paint.Style.FILL);
                ui.center(c, "多出来的", (l0 + r0) / 2, ty + 85 + (big == 0 ? 0 : 0), 30, 0xFFEF6C00);
            }
            if (r > 0.5f) {
                ui.center(c, String.valueOf(cnt[0]), 300, 485, 56, 0xFF00796B);
                ui.center(c, String.valueOf(cnt[1]), 300, 605, 56, 0xFF00796B);
            }
        }

        // ---------- 长短（铅笔）
        private void pencil(Canvas c, float x, float y, float length, int color, float k) {
            float h = 54 * k, tip = 52 * k;
            float l = x, r = x + length, top = y - h / 2, bot = y + h / 2;
            ui.stroke.setStrokeWidth(8 * s);
            ui.stroke.setColor(Toon.OUTLINE);
            // 描边
            path.reset();
            path.moveTo(X(l), Y(top)); path.lineTo(X(r - tip), Y(top)); path.lineTo(X(r), Y(y)); path.lineTo(X(r - tip), Y(bot)); path.lineTo(X(l), Y(bot)); path.close();
            c.drawPath(path, ui.stroke);
            paint.setColor(Toon.dark(color, 0.8f));
            c.drawPath(path, paint);
            paint.setColor(color);
            rect.set(X(l), Y(top), X(r - tip), Y(y + h * 0.1f));
            c.drawRect(rect, paint);
            // 笔尖
            paint.setColor(0xFFFFE0B2);
            path.reset();
            path.moveTo(X(r - tip), Y(top)); path.lineTo(X(r), Y(y)); path.lineTo(X(r - tip), Y(bot)); path.close();
            c.drawPath(path, paint);
            paint.setColor(0xFF3B2A2F);
            path.reset();
            path.moveTo(X(r - tip * 0.3f), Y(y - h * 0.15f)); path.lineTo(X(r), Y(y)); path.lineTo(X(r - tip * 0.3f), Y(y + h * 0.15f)); path.close();
            c.drawPath(path, paint);
            // 橡皮
            paint.setColor(0xFFF48FB1);
            rect.set(X(l), Y(top), X(l + 34 * k), Y(bot));
            c.drawRect(rect, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(X(l + 40 * k), Y(top + 6), X(r - tip - 8), Y(top + 16));
            c.drawRoundRect(rect, 4 * s, 4 * s, paint);
        }

        private void drawLen(Canvas c) {
            panels(c, 0);
            float r = rv();
            fadePanels(c, r);
            for (int i = 0; i < 2; i++) {
                float in = easeOutBack((qT - 0.1f - i * 0.1f) / 0.35f);
                if (in <= 0.01f) continue;
                float hx = PX[i] - 270 + 20 + dpx[i], hy = 480 + off[i];
                float tx = 500, ty = i == 0 ? 440 : 560;
                float t = r;
                float x = lerp(hx, tx, t), y = lerp(hy, ty, t);
                pencil(c, x, y, len[i], PENCIL[col[i]], in * win(i));
                crown(c, i, x + len[i] + 50, y + 22);
            }
            if (r > 0.6f) {
                float a = clamp01((r - 0.6f) * 2.5f);
                ui.stroke.setStrokeWidth(5 * s);
                ui.stroke.setColor(Color.argb((int) (230 * a), 0, 137, 123));
                c.drawLine(X(500), Y(380), X(500), Y(620), ui.stroke);
                ui.stroke.setPathEffect(dash);
                c.drawLine(X(500 + len[0]), Y(420), X(500 + len[0]), Y(480), ui.stroke);
                c.drawLine(X(500 + len[1]), Y(540), X(500 + len[1]), Y(600), ui.stroke);
                ui.stroke.setPathEffect(null);
            }
        }

        // ---------- 高矮
        private void drawTall(Canvas c, int i, float x, float ground, float h, float k) {
            c.save();
            c.scale(k, k, X(x), Y(ground));
            if (tallKind == 0) {
                zoo[kind[i]].draw(c, X(x), Y(ground), h * s);
            } else if (tallKind == 1) {   // 树：树干 + 圆圆的树冠
                float tw = h * 0.16f, ch = h * 0.62f;
                paint.setColor(Toon.OUTLINE);
                rect.set(X(x - tw / 2 - 4), Y(ground - h * 0.45f), X(x + tw / 2 + 4), Y(ground));
                c.drawRect(rect, paint);
                paint.setColor(0xFF8D6E63);
                rect.set(X(x - tw / 2), Y(ground - h * 0.45f), X(x + tw / 2), Y(ground));
                c.drawRect(rect, paint);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(x), Y(ground - h + ch / 2), (ch / 2 + 5) * s, paint);
                paint.setColor(0xFF388E3C);
                c.drawCircle(X(x), Y(ground - h + ch / 2), ch / 2 * s, paint);
                paint.setColor(0xFF66BB6A);
                c.drawCircle(X(x), Y(ground - h + ch / 2 - ch * 0.04f), ch * 0.46f * s, paint);
                paint.setColor(Color.argb(110, 255, 255, 255));
                c.drawCircle(X(x - ch * 0.2f), Y(ground - h + ch * 0.3f), ch * 0.1f * s, paint);
            } else {   // 楼房：方方的楼 + 窗户
                float bw = 130;
                ui.panel(c, x - bw / 2, ground - h, x + bw / 2, ground, 14, i == 0 ? 0xFF90CAF9 : 0xFFFFCC80);
                int rows = Math.max(2, (int) (h / 60));
                for (int rr = 0; rr < rows; rr++) for (int cc = 0; cc < 2; cc++) {
                    paint.setColor(0xFFFFF59D);
                    float wx = x - 30 + cc * 60, wy = ground - h + 30 + rr * ((h - 70) / rows);
                    rect.set(X(wx - 16), Y(wy), X(wx + 16), Y(wy + 30));
                    c.drawRoundRect(rect, 5 * s, 5 * s, paint);
                }
            }
            c.restore();
        }

        private void drawHeight(Canvas c) {
            panels(c, 0);
            float r = rv();
            fadePanels(c, r);
            for (int i = 0; i < 2; i++) {
                float hx = PX[i], tx = i == 0 ? 640 : 960;
                float x = lerp(hx, tx, r);
                float ground = 660;
                float in = easeOutBack((qT - 0.1f - i * 0.1f) / 0.35f);
                if (in <= 0.01f) continue;
                float hop = phase == ASK && sel == i ? (float) Math.abs(Math.sin(time * 4)) * 10 : 0;
                drawTall(c, i, x, ground - hop, hgt[i] * (tallKind == 0 ? 1 : 1.25f), in * win(i));
                crown(c, i, x, ground - hgt[i] * (tallKind == 0 ? 1 : 1.25f) - 20);
            }
            if (r > 0.6f) {   // 同一个地面 + 头顶线
                float a = clamp01((r - 0.6f) * 2.5f);
                ui.stroke.setStrokeWidth(6 * s);
                ui.stroke.setColor(Color.argb((int) (255 * a), 141, 110, 99));
                c.drawLine(X(470), Y(662), X(1130), Y(662), ui.stroke);
                float f = tallKind == 0 ? 1 : 1.25f;
                dashedLine(c, 480, 1120, 660 - hgt[0] * f, Color.argb((int) (230 * a), 0, 137, 123));
                dashedLine(c, 480, 1120, 660 - hgt[1] * f, Color.argb((int) (230 * a), 0, 137, 123));
            }
        }

        // ---------- 轻重（揭晓时放到跷跷板上）
        private void drawWeight(Canvas c) {
            panels(c, 0);
            float r = rv();
            float ca = (float) Math.cos(beam), sa = (float) Math.sin(beam);
            // 揭晓时先把面板盖淡，再画跷跷板
            fadePanels(c, r);
            if (r > 0.02f) {
                float pvx = 800, pvy = 560, half = 340;
                float k = clamp01(r * 2);
                path.reset();
                path.moveTo(X(pvx), Y(pvy)); path.lineTo(X(pvx - 70), Y(710)); path.lineTo(X(pvx + 70), Y(710)); path.close();
                ui.stroke.setStrokeWidth(8 * s); ui.stroke.setColor(Toon.OUTLINE);
                c.drawPath(path, ui.stroke);
                paint.setColor(0xFF8D6E63);
                c.drawPath(path, paint);
                c.save();
                c.rotate((float) Math.toDegrees(beam), X(pvx), Y(pvy));
                ui.panel(c, pvx - half - 20, pvy - 16, pvx + half + 20, pvy + 16, 16, 0xFFFFB74D);
                c.restore();
            }
            for (int i = 0; i < 2; i++) {
                float in = easeOutBack((qT - 0.1f - i * 0.1f) / 0.35f);
                if (in <= 0.01f) continue;
                float hx = PX[i], hy = 590;
                float ex = 800 + (i == 0 ? -1 : 1) * 300 * ca, ey = 560 + (i == 0 ? -1 : 1) * 300 * sa - 16;
                float t = r;
                float x = lerp(hx, ex, t), base = lerp(hy, ey, t);
                float size = 200 - 50 * t;
                float hop = phase == ASK && sel == i ? (float) Math.abs(Math.sin(time * 4)) * 14 : 0;
                emoji(c, CompareData.W_EMOJI[kind[i]], x, base - hop, size, in * win(i));
                if (r > 0.1f) ui.center(c, CompareData.W_NAME[kind[i]], x, lerp(670, base + 52, t), 34, 0xFF6D5A63);
                crown(c, i, x, base - size - 12);
            }
        }

        // ---------- 远近
        private float distScale(float y) { return 0.42f + 0.58f * (y - 470) / (800 - 470); }

        private void drawDist(Canvas c) {
            // 远处的地平线以下是草地，中间一条通向远方的小路
            paint.setColor(0xFFC5E1A5);
            rect.set(0, Y(470), getWidth(), getHeight());
            c.drawRect(rect, paint);
            path.reset();
            path.moveTo(X(760), Y(470)); path.lineTo(X(840), Y(470)); path.lineTo(X(1200), Y(800)); path.lineTo(X(400), Y(800)); path.close();
            paint.setColor(0xFFFFE0B2);
            c.drawPath(path, paint);
            float r = rv();
            String e = CompareData.DIST_ITEMS[itemKind];
            float vx = 800, vy = 830;
            for (int i = 0; i < 2; i++) {
                float in = easeOutBack((qT - 0.1f - i * 0.1f) / 0.35f);
                if (in <= 0.01f) continue;
                float y = dpy[i], x = dpx[i];
                float size = 330 * distScale(y);
                float hop = phase == ASK && sel == i ? (float) Math.abs(Math.sin(time * 4)) * 10 : 0;
                emoji(c, e, x, y - hop, size, in * win(i));
                if (phase == ASK && sel == i) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(8 * s);
                    paint.setColor(Color.argb((int) (170 + 80 * Math.sin(time * 6)), 255, 152, 0));
                    c.drawCircle(X(x), Y(y - size * 0.42f), (size * 0.62f) * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                if (r > 0) {   // 从“我们”走到它的路：虚线，越远越长，一路画过去
                    float dx = x - vx, dy = y - vy, len = (float) Math.sqrt(dx * dx + dy * dy);
                    float pr = clamp01(r * 1.2f);
                    ui.stroke.setStrokeWidth(8 * s);
                    ui.stroke.setColor(i == ansSide ? 0xFF00897B : 0xFF90A4AE);
                    ui.stroke.setPathEffect(dash);
                    c.drawLine(X(vx), Y(vy), X(vx + dx * pr), Y(vy + dy * pr), ui.stroke);
                    ui.stroke.setPathEffect(null);
                    if (pr > 0.95f) {
                        String lab = dpy[i] < dpy[1 - i] ? "远" : "近";
                        ui.title(c, lab, vx + dx * 0.5f + (i == 0 ? -40 : 40), vy + dy * 0.5f, 52, i == ansSide ? 0xFF00897B : 0xFF78909C);
                    }
                }
                crown(c, i, x, y - size - 10);
            }
            // “我们”：脚印
            ui.center(c, "👣", vx, vy + 30, 60, Color.WHITE);
            ui.center(c, "我们在这里", vx, vy + 60, 28, 0xFF6D5A63);
        }

        // ---------- 前后左右
        private float posX(int side) {
            if (posSub == 0) return side == 0 ? 420 : 1180;
            // 前后：谁在左边谁在右边
            return side == 0 ? 560 : 1040;
        }

        private void drawPos(Canvas c) {
            float r = rv();
            if (posSub == 0) {
                // 三只小动物排成一排
                float[] xs = {420, 800, 1180};
                for (int i = 0; i < 3; i++) {
                    float in = easeOutBack((qT - 0.1f - i * 0.1f) / 0.35f);
                    if (in <= 0.01f) continue;
                    Critter z = zoo[who[i]];
                    float hop = phase == ASK && (i != 1) && sel == (i == 0 ? 0 : 1) ? (float) Math.abs(Math.sin(time * 4)) * 14 : 0;
                    float k = i == 1 ? 1 : (i == 0 ? 0 : 1) == ansSide ? win(i == 0 ? 0 : 1) : 1;
                    z.draw(c, X(xs[i]), Y(700 - hop), 250 * in * k * s);
                    if (i == 1) {   // 被问的那一个：头上一颗星
                        ui.center(c, "⭐", xs[i], 395 - (float) Math.sin(time * 4) * 6, 62, Color.WHITE);
                    } else crown(c, i == 0 ? 0 : 1, xs[i], 430);
                }
                // 左右提示牌
                float a = easeOutBack((qT - 0.5f) / 0.4f);
                ui.title(c, "◀ 左", 640, 560, 46 * Math.max(0.01f, a), 0xFFEF6C00);
                ui.title(c, "右 ▶", 960, 560, 46 * Math.max(0.01f, a), 0xFF1E88E5);
                if (r > 0.3f) {   // 揭晓：从被问的那只指向答案
                    float ax = xs[ansSide == 0 ? 0 : 2];
                    float t = easeOutCubic((r - 0.3f) / 0.5f);
                    ui.stroke.setStrokeWidth(10 * s);
                    ui.stroke.setColor(0xFF00897B);
                    float y = 470;
                    c.drawLine(X(800), Y(y), X(lerp(800, ax, t)), Y(y), ui.stroke);
                }
            } else {
                // 前后：一前一后，前面的大而且靠下，后面的小而且靠上
                int front = frontSide, back = 1 - frontSide;   // frontSide 指站在前面的是左(0)还是右(1)
                float[] gx = {560, 1040};
                // 先画后面的
                for (int pass = 0; pass < 2; pass++) {
                    int side = pass == 0 ? back : front;
                    float in = easeOutBack((qT - 0.1f - pass * 0.1f) / 0.35f);
                    if (in <= 0.01f) continue;
                    Critter z = zoo[who[side]];
                    float ground = pass == 0 ? 600 : 735, size = pass == 0 ? 165 : 260;
                    float hop = phase == ASK && sel == side ? (float) Math.abs(Math.sin(time * 4)) * 12 : 0;
                    float k = side == ansSide ? win(side) : 1;
                    z.draw(c, X(gx[side]), Y(ground - hop), size * in * k * s);
                    if (r > 0.3f) {
                        float a = easeOutBack((r - 0.3f) / 0.4f);
                        ui.title(c, pass == 0 ? "后" : "前", gx[side], ground - size - 14, 54 * Math.max(0.01f, a), pass == 0 ? 0xFF78909C : 0xFFEF6C00);
                    }
                    crown(c, side, gx[side] + 100, ground - size * 0.7f);
                }
                // 一条通向前面的路标
                ui.center(c, "我们在这里 👣", 800, 790, 30, 0xFF6D5A63);
            }
        }

        // ---------- 数字比大小（小鳄鱼）
        private void numBox(Canvas c, int side, float cx, float cy, float k, float rot) {
            int n = cnt[side];
            int color = BUB[side == 0 ? 0 : 1];
            c.save();
            c.translate(X(cx), Y(cy));
            c.rotate(rot);
            c.scale(k, k);
            c.translate(-X(cx), -Y(cy));
            ui.panel(c, cx - 120, cy - 120, cx + 120, cy + 120, 44, color);
            ui.label(c, String.valueOf(n), cx, cy + 52, 150, Color.WHITE, Toon.dark(color, 0.6f), Paint.Align.CENTER);
            c.restore();
            // 圆点：10 个以内一行 5 个，超过 10 的两行
            float dr = n <= 10 ? 11 : 8, gap = dr * 2.6f;
            for (int i = 0; i < n; i++) {
                int row = n <= 10 ? i / 5 : i / 10, colI = n <= 10 ? i % 5 : i % 10;
                int inRow = n <= 10 ? Math.min(5, n - row * 5) : Math.min(10, n - row * 10);
                float x = cx + (colI - (inRow - 1) / 2f) * gap, y = cy + 160 + row * gap;
                float in = easeOutBack((qT - 0.3f - i * 0.03f) / 0.3f) * k;
                if (in <= 0.01f) continue;
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(x), Y(y), (dr + 2) * in * s, paint);
                paint.setColor(color);
                c.drawCircle(X(x), Y(y), dr * in * s, paint);
            }
        }

        private void drawCroc(Canvas c, float cx, float cy, float f, float open, float k, float rot) {
            // 朝右（+x）画一只侧面鳄鱼，再用 f 水平翻转（f 从 1 到 -1 的过程里鳄鱼会“转身”）
            c.save();
            c.translate(X(cx), Y(cy));
            c.rotate(rot);
            float fs = Math.abs(f) < 0.03f ? (f < 0 ? -0.03f : 0.03f) : f;
            c.scale(fs * k * s * 1.05f, k * s * 1.05f);
            float ol = 6;
            int body = 0xFF66BB6A, dark = 0xFF43A047, belly = 0xFFC5E1A5;
            // 尾巴
            path.reset();
            path.moveTo(-70, -30); path.lineTo(-210, 30 + 10 * (float) Math.sin(time * 4)); path.lineTo(-70, 45); path.close();
            ui.stroke.setStrokeWidth(ol * 2); ui.stroke.setColor(Toon.OUTLINE);
            c.drawPath(path, ui.stroke);
            paint.setColor(dark);
            c.drawPath(path, paint);
            // 脚
            for (int i = 0; i < 2; i++) {
                float lx = i == 0 ? -80 : 20;
                paint.setColor(Toon.OUTLINE);
                rect.set(lx - 22 - ol, 30, lx + 22 + ol, 76 + ol); c.drawRoundRect(rect, 16, 16, paint);
                paint.setColor(dark);
                rect.set(lx - 22, 30, lx + 22, 76); c.drawRoundRect(rect, 14, 14, paint);
            }
            // 身体
            paint.setColor(Toon.OUTLINE);
            rect.set(-120 - ol, -52 - ol, 100 + ol, 58 + ol); c.drawRoundRect(rect, 52, 52, paint);
            paint.setColor(dark);
            rect.set(-120, -52, 100, 58); c.drawRoundRect(rect, 48, 48, paint);
            paint.setColor(body);
            rect.set(-120, -52, 100, 40); c.drawRoundRect(rect, 48, 48, paint);
            paint.setColor(belly);
            rect.set(-70, 14, 70, 52); c.drawRoundRect(rect, 20, 20, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(-90, -44, 30, -30); c.drawRoundRect(rect, 7, 7, paint);
            // 背上的小刺
            paint.setColor(0xFF2E7D32);
            for (int i = 0; i < 4; i++) {
                float sx = -90 + i * 42;
                path.reset(); path.moveTo(sx - 12, -50); path.lineTo(sx, -72); path.lineTo(sx + 12, -50); path.close();
                c.drawPath(path, paint);
            }
            // 头：上颚固定，下颚绕嘴角转动
            float hx = 90, hy = -2;
            // 下颚
            c.save();
            c.rotate(open * 32, hx, hy);
            path.reset();
            path.moveTo(hx, hy); path.lineTo(hx + 170, hy + 4); path.quadTo(hx + 190, hy + 26, hx + 160, hy + 36); path.lineTo(hx, hy + 44); path.close();
            ui.stroke.setStrokeWidth(ol * 2); ui.stroke.setColor(Toon.OUTLINE);
            c.drawPath(path, ui.stroke);
            paint.setColor(0xFF81C784);
            c.drawPath(path, paint);
            paint.setColor(0xFFEF9A9A);   // 舌头
            rect.set(hx + 20, hy + 2, hx + 140, hy + 20); c.drawRoundRect(rect, 9, 9, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 3; i++) {
                float tx = hx + 50 + i * 40;
                path.reset(); path.moveTo(tx - 9, hy + 4); path.lineTo(tx, hy - 14); path.lineTo(tx + 9, hy + 4); path.close();
                c.drawPath(path, paint);
            }
            c.restore();
            // 上颚
            path.reset();
            path.moveTo(hx, hy); path.lineTo(hx, hy - 48); path.lineTo(hx + 150, hy - 42); path.quadTo(hx + 192, hy - 34, hx + 180, hy - 8); path.lineTo(hx + 170, hy); path.close();
            c.drawPath(path, ui.stroke);
            paint.setColor(body);
            c.drawPath(path, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 3; i++) {
                float tx = hx + 40 + i * 40;
                path.reset(); path.moveTo(tx - 9, hy - 2); path.lineTo(tx, hy + 14); path.lineTo(tx + 9, hy - 2); path.close();
                c.drawPath(path, paint);
            }
            paint.setColor(0xFF2E7D32);
            c.drawCircle(hx + 160, hy - 28, 6, paint);   // 鼻孔
            // 眼睛
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(hx + 34, hy - 56, 26 + 4, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(hx + 34, hy - 56, 26, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(hx + 42, hy - 54, 12, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(hx + 46, hy - 59, 4, paint);
            // 笑脸：嘴巴合上时画一条上翘的弧线
            if (open < 0.12f) {
                rect.set(hx + 80, hy - 22, hx + 160, hy + 10);
                ui.stroke.setStrokeWidth(5);
                c.drawArc(rect, 20, 120, false, ui.stroke);
            }
            c.restore();
        }

        private void drawNum(Canvas c) {
            ui.title(c, prompt, 800, 195, 66, 0xFF00796B);
            float r = phase == RIGHT ? clamp01((phaseT - 0.1f) / 0.4f) : 0;
            float lx = 330, rx = 1270, by = 470;
            // 数字牌：答对后大的那个飞进鳄鱼嘴里
            float eatT = phase == RIGHT ? clamp01((phaseT - 0.5f) / 0.45f) : 0;
            for (int side = 0; side < 2; side++) {
                float x = side == 0 ? lx : rx;
                float k = easeOutBack((qT - 0.05f - side * 0.08f) / 0.35f);
                if (k <= 0.01f) continue;
                float rot = 0;
                boolean eaten = phase == RIGHT && ansSym != 1 && ((ansSym == 2 && side == 0) || (ansSym == 0 && side == 1));
                float cx = x, cy = by;
                if (eaten) {
                    float e = easeInCubic(eatT);
                    cx = lerp(x, 800 + (side == 0 ? -1 : 1) * 150, e); cy = lerp(by, 470, e);
                    k *= 1 - 0.85f * e;
                    if (eatT >= 1) continue;
                } else if (phase == RIGHT && ansSym == 1) {   // 一样大：两个数字挨过来抱一抱
                    float e = easeOutBack((phaseT - 0.4f) / 0.5f);
                    cx = lerp(x, 800 + (side == 0 ? -140 : 140), clamp01(e) * 0.55f);
                    cy = by - 12 * (float) Math.abs(Math.sin(phaseT * 6));
                } else if (phase == ASK && shakeT < 0.5f) rot = (float) Math.sin(shakeT * 34) * 6 * (1 - shakeT / 0.5f);
                numBox(c, side, cx, cy, k, rot);
            }
            // 小鳄鱼
            float kin = easeOutBack((qT - 0.15f) / 0.45f);
            float shake = phase == ASK && shakeT < 0.5f ? (float) Math.sin(shakeT * 36) * 6 * (1 - shakeT / 0.5f) : 0;
            float squash = phase == RIGHT ? 1 + 0.06f * (float) Math.sin(Math.PI * clamp01((phaseT - 0.5f) / 0.3f)) : 1;
            drawCroc(c, 800 - 40 * fShown, 520 + (float) Math.sin(time * 2.6) * 4, fShown, mouth, Math.max(0.01f, kin) * squash, shake);
            // 选项：三个符号泡泡
            boolean hint = wrongNow >= 2 && phase == ASK;
            for (int i = 0; i < 3; i++) {
                float in = easeOutBack((qT - 0.55f - i * 0.07f) / 0.35f);
                if (in <= 0.01f) continue;
                float near = Math.max(0, 1 - Math.abs(i - selShown));
                float k = 0.8f * in * (1 + 0.14f * near);
                int al = 255;
                float rot = 0;
                if (dis[i]) { al = 90; k *= 0.9f; }
                if (symShake[i] < 0.6f) rot = (float) Math.sin(symShake[i] * 30) * 14 * (1 - symShake[i] / 0.6f);
                boolean isAns = i == ansSym;
                if (phase == RIGHT) {
                    if (isAns) k *= 1 + 0.2f * (float) Math.sin(Math.PI * clamp01(phaseT / 0.4f));
                    else al = (int) (255 * (1 - 0.7f * easeInCubic(phaseT / 0.4f)));
                }
                bubble(c, optX(i), 815, k, rot, al, BUB[i % 4], SYM[i], 110, near > 0.5f && phase == ASK && !dis[i], (hint || phase == RIGHT) && isAns);
            }
            if (phase == ASK) pointer(c, 800 + (selShown - 1) * 250, 725);
            if (phase == RIGHT && phaseT > 0.9f) {   // 算式
                float k = easeOutBack((phaseT - 0.9f) / 0.4f);
                String eq = cnt[0] + " " + SYM[ansSym] + " " + cnt[1];
                ui.title(c, eq, 800, 340, 84 * Math.max(0.01f, k), 0xFFE65100);
            }
        }
    }
}
