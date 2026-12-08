package com.jack.tvseason;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.KeyEvent;

/**
 * 四季天气：一棵大树陪着认季节、认天气、学穿衣。
 * - 转季节：◀ ▶ 按住转动转盘，树会随着转盘长叶、开花、结果、落叶、积雪；
 * - 认天气：◀ ▶ 换天气，场景当场变成晴、云、雨、雪、风、雾，选出题目说的那个；
 * - 今天穿什么：看季节和天气，给小朋友挑衣服（雨伞、外套、短袖、帽子、围巾）。
 * 答错只轻轻晃一下并给提示，连错两次会亮出正确答案。
 */
public class SeasonGame extends Shell {
    private static final String[] LV_ICON = {"🌸 ☀", "🍂 ❄", "☀ 🌧", "⛅ 💨", "👕", "🧥 ☂", "🏆"};
    private static final String[] LV_NAME = {"转季节", "猜季节", "认天气", "猜天气", "穿什么", "穿搭大师", "大挑战"};
    private static final String[] B_ICON = {"🌸 ☀", "☀ 🌧", "👕"};
    private static final String[] B_NAME = {"转季节", "认天气", "穿什么"};
    private static final String[] PRAISE = {"真棒！", "答对啦！", "好厉害！", "没错！", "太聪明了！"};

    private static final int PH_ASK = 0, PH_OK = 1, PH_WRONG = 2;

    // 每个季节的外观
    private static final int[] SKY_TOP = {0xFF9BDCFF, 0xFF4FB5FF, 0xFFFFC98B, 0xFFB0BEC5};
    private static final int[] SKY_BOT = {0xFFEAF8FF, 0xFFD6F0FF, 0xFFFFEFD5, 0xFFECEFF1};
    private static final int[] HILL1 = {0xFFA5D6A7, 0xFF81C784, 0xFFE0B66A, 0xFFE3EAF0};
    private static final int[] HILL2 = {0xFF8BC34A, 0xFF66BB6A, 0xFFC99A4A, 0xFFF4F7FA};
    private static final int[] GROUND = {0xFF9CCC65, 0xFF66BB6A, 0xFFD4A44C, 0xFFF4F7FA};
    private static final int[] LEAF = {0xFF9CCC65, 0xFF2E9E3C, 0xFFF9A825, 0xFF8D6E63};
    private static final float[] LEAFAMT = {0.6f, 1f, 0.82f, 0f};
    private static final float[] BLOS = {1, 0, 0, 0};
    private static final float[] FRUIT = {0, 0.35f, 1, 0};
    private static final float[] SNOWW = {0, 0, 0, 1};
    private static final float[] FALLW = {0, 0.05f, 1, 0};
    private static final int[] SEG_COL = {0xFF9CCC65, 0xFFFF7043, 0xFFFFA726, 0xFF64B5F6};

    // 树冠上的叶团：dx, dy, 半径, 长叶的先后（越小越早有叶子）
    private static final float[][] BLOB = {
            {-175, 70, 78, 0.50f}, {-115, -5, 92, 0.20f}, {-35, -65, 102, 0.05f}, {55, -70, 100, 0.00f},
            {130, -5, 94, 0.30f}, {188, 72, 78, 0.55f}, {-60, 55, 100, 0.15f}, {60, 55, 100, 0.10f},
            {0, -5, 108, 0.00f}, {-130, 120, 62, 0.65f}, {135, 122, 62, 0.60f}};
    private static final float GY = 690;
    private static final int[] LEAF_COLS = {0xFFFFA726, 0xFFFF7043, 0xFFFFD54F, 0xFFE57373};
    private static final String[] SCH = {"春", "夏", "秋", "冬"};

    private final Quiz quiz = new Quiz(random);
    private Quiz.Q q;
    private final Toon kid = new Toon();
    private final Pics pics;
    private boolean painted;   // 这一帧用的是插画背景（树、花、雪人都画在背景里了）

    private int ph;
    private float phT, qT, lockT;
    private String prompt = "", sub = "";

    // 季节转盘
    private float sp = 0, spVel, spGoal;
    private boolean seek, heldL, heldR;
    private float seekRate = 5, dialShake = 9, dialKick;
    private int lastNearest = -1;

    // 天气
    private final float[] wW = new float[6];
    private int wGoal, wsel;
    private int[] wlist = Quiz.weathers(false);
    private final float[] wFocus = new float[6];
    private final float[] wShake = new float[6];

    // 穿衣服
    private int sel, worn, tempWear = -1;
    private float tempT;
    private final boolean[] out = new boolean[5], done = new boolean[5];
    private final float[] cardFocus = new float[5], cardShake = new float[5];
    private float hintT;

    // 环境（每帧由 sp 和天气算出）
    private float eLeaf, eBlossom, eFruit, eSnow, eFall, eGray;
    private int eLeafCol, eSkyTop, eSkyBot, eHill1, eHill2, eGround;

    // 粒子位置（固定的随机数，位置由时间算出，不用每帧分配）
    private final float[] rainX = new float[70], rainP = new float[70], rainS = new float[70];
    private final float[] snowX = new float[90], snowP = new float[90], snowS = new float[90];
    private final float[] leafX = new float[28], leafP = new float[28], leafS = new float[28];
    private final float[] windP = new float[16];
    private final float[] rainLines = new float[70 * 4];

    public SeasonGame(Context context) {
        super(context, "season", "四季天气", 0xFF66BB6A, 0xFF2E7D32, LV_ICON, LV_NAME, B_ICON, B_NAME, 8, 5);
        pics = new Pics(context);
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < 70; i++) { rainX[i] = r.nextFloat() * 1900 - 150; rainP[i] = r.nextFloat(); rainS[i] = 1.1f + r.nextFloat() * 0.7f; }
        for (int i = 0; i < 90; i++) { snowX[i] = r.nextFloat() * 1650 - 25; snowP[i] = r.nextFloat(); snowS[i] = 0.1f + r.nextFloat() * 0.12f; }
        for (int i = 0; i < 28; i++) { leafX[i] = r.nextFloat(); leafP[i] = r.nextFloat(); leafS[i] = 0.12f + r.nextFloat() * 0.1f; }
        for (int i = 0; i < 16; i++) windP[i] = r.nextFloat();
        kid.skin = 0xFFFFDDC1; kid.hair = 0xFF5D4037; kid.rebuild(); kid.lookFront = true;
        outfitSeason(0);
        wW[0] = 1;
    }

    // ------------------------------------------------------------ 出题

    @Override
    int roundLen(int lv) { return Quiz.roundLen(lv, baby); }

    @Override
    void begin(int lv) {
        quiz.reset();
        sp = Math.round(sp) & 3;
        spVel = 0; seek = false;
        newQuestion();
    }

    @Override
    void next() { newQuestion(); }

    private int nearest() { return ((int) Math.floor(sp + 0.5f)) & 3; }

    private void newQuestion() {
        q = quiz.make(level, baby);
        ph = PH_ASK; phT = 0; qT = 0; hintT = 0; lockT = 0;
        worn = 0; tempWear = -1; sel = 0;
        for (int i = 0; i < 5; i++) { out[i] = false; done[i] = false; cardShake[i] = 9; cardFocus[i] = i == 0 ? 1 : 0; }
        kid.mood = Toon.MOOD_AUTO; kid.pose = Toon.IDLE;
        sub = "";
        if (q.type == Quiz.DIAL_S) {
            wGoal = Quiz.WSUN;
            if (q.clue) { prompt = Quiz.SEASON_CLUE[q.target][q.clueIdx]; sub = "是哪个季节？"; }
            else prompt = "转到 " + Quiz.SEASON[q.target] + " " + Quiz.SEASON_ICON[q.target];
            if (nearest() == q.target) {   // 先自己转开，别一上来就是答案
                spGoal = (q.target + 1 + random.nextInt(3)) & 3;
                seek = true; seekRate = 3.2f; lockT = 1.1f;
            }
            say(q.clue ? "想一想～" : "转一转转盘！", 2f);
        } else if (q.type == Quiz.DIAL_W) {
            wlist = Quiz.weathers(baby);
            int ws = random.nextInt(wlist.length);
            while (wlist[ws] == q.target) ws = random.nextInt(wlist.length);
            wsel = ws;
            wGoal = wlist[wsel];
            for (int i = 0; i < 6; i++) { wShake[i] = 9; wFocus[i] = 0; }
            if (q.clue) { prompt = Quiz.WEATHER_CLUE[q.target][q.clueIdx]; sub = "是什么天气？"; }
            else prompt = "找一找：" + Quiz.WEATHER[q.target];
            spGoal = random.nextInt(4); seek = true; seekRate = 3f;
            say("◀ ▶ 换天气", 2f);
        } else {
            int sc = q.target;
            prompt = Quiz.DTEXT[sc];
            sub = Integer.bitCount(Quiz.DNEED[sc]) > 1 ? "选两样" : "选一样";
            wGoal = Quiz.DW[sc];
            spGoal = Quiz.DS[sc]; seek = true; seekRate = 3f; lockT = 0.2f;
            applyWorn();
            say("今天穿什么呢？", 2.2f);
        }
    }

    // ------------------------------------------------------------ 输入

    @Override
    void releaseKeys() { heldL = heldR = false; }

    @Override
    void playKeyUp(int k) {
        if (k == KeyEvent.KEYCODE_DPAD_LEFT) heldL = false;
        else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) heldR = false;
    }

    @Override
    boolean playKey(int k, int repeat) {
        if (q == null) return true;
        boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT, right = k == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean up = k == KeyEvent.KEYCODE_DPAD_UP, down = k == KeyEvent.KEYCODE_DPAD_DOWN;
        if (q.type == Quiz.DIAL_S) {
            if (left || right) {
                if (ph != PH_ASK || lockT > 0) return true;
                if (repeat == 0) {   // 点一下转一格；按住不放就继续转
                    spGoal = (nearest() + (left ? 3 : 1)) & 3;
                    seek = true; seekRate = 6;
                    if (!baby) { heldL = left; heldR = right; }
                }
                return true;
            }
            if (isOk(k) && repeat == 0) {
                if (ph == PH_ASK && lockT <= 0 && qT > 0.4f) answerDial(nearest() == q.target, Quiz.SEASON[nearest()]);
                return true;
            }
            return up || down;
        }
        if (repeat > 0) return true;
        if (ph != PH_ASK) return true;
        if (q.type == Quiz.DIAL_W) {
            if (left || right) {
                int n = wsel + (left ? -1 : 1);
                if (n >= 0 && n < wlist.length) { wsel = n; wGoal = wlist[n]; note(n + 1); }
                return true;
            }
            if (isOk(k)) {
                if (qT > 0.4f) answerDial(wlist[wsel] == q.target, Quiz.WEATHER[wlist[wsel]]);
                return true;
            }
            return up || down;
        }
        // 穿衣服
        if (left || right) {
            int d = left ? -1 : 1, n = sel;
            for (int i = 0; i < q.nOpt; i++) {
                n += d;
                if (n < 0 || n >= q.nOpt) { n = sel; break; }
                if (!out[q.opt[n]] && !done[q.opt[n]]) break;
            }
            if (n != sel) { sel = n; note(3 + n); }
            return true;
        }
        if (isOk(k)) {
            if (qT > 0.5f && !out[q.opt[sel]] && !done[q.opt[sel]]) pickItem(q.opt[sel]);
            return true;
        }
        return up || down;
    }

    // ------------------------------------------------------------ 结果

    private void cheer(float x, float y, String fact) {
        sound(Sfx.RIGHT);
        kid.mood = Toon.JOY; kid.jump(1);
        ui.fx.burst(x, y, 0xFFFFEE58, 16);
        ui.fx.burst(x, y, 0, 14, Ui.Fx.CONFETTI);
        qBusy = true;
        ph = PH_OK; phT = 0;
        say(fact, 3f);
    }

    private void answerDial(boolean ok, String chosen) {
        if (ok) {
            if (q.type == Quiz.DIAL_S) cheer(1330, 520, Quiz.SEASON_FACT[q.target]);
            else cheer(800, 560, Quiz.WEATHER_FACT[q.target]);
        } else {
            oops();
            sound(Sfx.OOPS);
            kid.mood = Toon.HMM; kid.poke();
            ph = PH_WRONG; phT = 0;
            if (q.type == Quiz.DIAL_S) dialShake = 0; else wShake[wlist[wsel]] = 0;
            say("这是" + chosen + "，再想想～", 2f);
        }
    }

    private void pickItem(int item) {
        int bit = 1 << item;
        if ((q.need & bit) != 0) {
            q.need &= ~bit;
            worn |= bit;
            done[item] = true;
            applyWorn();
            kid.jump(0.7f);
            ui.fx.burst(330, 520, 0xFFFFEE58, 10);
            if (q.need == 0) {
                cheer(330, 500, Quiz.DHINT[q.target]);
            } else {
                sound(Sfx.STAR);
                say("好！还要一样～", 1.8f);
                // 光标移到下一个没选的
                for (int i = 0; i < q.nOpt; i++) if (!done[q.opt[i]] && !out[q.opt[i]]) { sel = i; break; }
            }
        } else {
            oops();
            out[item] = true;
            cardShake[item] = 0;
            tempWear = item; tempT = 0;
            applyWorn();
            kid.mood = Toon.HMM; kid.poke();
            sound(Sfx.OOPS);
            ph = PH_WRONG; phT = 0;
            say(Quiz.DHINT[q.target] + "哦", 2.4f);
        }
    }

    // ------------------------------------------------------------ 更新

    private static float wrap4(float v) { v %= 4; if (v < 0) v += 4; return v; }

    @Override
    void tick(float dt) {
        kid.update(dt);
        for (int i = 0; i < 6; i++) wW[i] = approach(wW[i], i == wGoal ? 1 : 0, 4, dt);
        if (dialShake < 5) dialShake += dt;
        if (hintT > 0) hintT += dt;
        if (lockT > 0) lockT -= dt;
        boolean play = state == PLAY;
        if (play) { qT += dt; phT += dt; }

        if (state == TITLE || q == null) {
            sp = wrap4(sp + dt * 0.22f);
            wGoal = 0;
        } else {
            boolean ownDial = q.type == Quiz.DIAL_S && !baby && lockT <= 0 && ph == PH_ASK && play;
            if (seek) {
                float diff = spGoal - sp;
                diff -= 4 * Math.round(diff / 4);
                sp = wrap4(sp + diff * (1 - (float) Math.exp(-seekRate * dt)));
                if (Math.abs(diff) < 0.015f) { sp = spGoal; seek = false; spVel = 0; }
            } else if (ownDial) {
                float dir = (heldR ? 1 : 0) - (heldL ? 1 : 0);
                spVel = approach(spVel, dir * 1.5f, 7, dt);
                sp = wrap4(sp + spVel * dt);
                if (dir == 0 && Math.abs(spVel) < 0.55f) {
                    spGoal = nearest(); seek = true; seekRate = 7;
                }
            } else {
                spVel = 0;
            }
            if (q.type == Quiz.DIAL_S && play) {   // 转到哪个季节，咔哒一声
                int n = nearest();
                if (n != lastNearest) { if (lastNearest >= 0) note(n * 2); lastNearest = n; }
            }
            if (tempWear >= 0) {
                tempT += dt;
                if (tempT > 1.0f) { tempWear = -1; applyWorn(); kid.mood = Toon.MOOD_AUTO; }
            }
        }
        for (int i = 0; i < 6; i++) { wFocus[i] = approach(wFocus[i], q != null && q.type == Quiz.DIAL_W && i == wsel && ph == PH_ASK ? 1 : 0, 14, dt); if (wShake[i] < 5) wShake[i] += dt; }
        for (int i = 0; i < 5; i++) { cardFocus[i] = approach(cardFocus[i], q != null && q.type == Quiz.DRESS && q.nOpt > sel && q.opt[sel] == i && ph == PH_ASK ? 1 : 0, 14, dt); if (cardShake[i] < 5) cardShake[i] += dt; }
        if (state != TITLE && q != null && q.type != Quiz.DRESS) {
            int n = nearest();
            if (q.type == Quiz.DIAL_S) outfitSeason(n);
        }
        computeEnv();

        if (!play || q == null) return;
        if (ph == PH_WRONG) {
            if (phT > 0.9f) {
                ph = PH_ASK; phT = 0;
                if (q.type != Quiz.DRESS) kid.mood = Toon.MOOD_AUTO;
                if (hinting()) { hintT = 0.001f; say("看看发光的那个！", 2.4f); }
                if (q.type == Quiz.DRESS) {
                    for (int i = 0; i < q.nOpt; i++) if (!done[q.opt[i]] && !out[q.opt[i]]) { sel = i; break; }
                }
            }
        } else if (ph == PH_OK && phT > 2.8f) qDone();
    }

    private static int mix(int a, int b, float t) {
        return Color.argb(255, (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private void computeEnv() {
        float fl = (float) Math.floor(sp);
        int a = ((int) fl) & 3, b = (a + 1) & 3;
        float f = sp - fl;
        f = f * f * (3 - 2 * f);
        eLeaf = LEAFAMT[a] + (LEAFAMT[b] - LEAFAMT[a]) * f;
        eBlossom = BLOS[a] + (BLOS[b] - BLOS[a]) * f;
        eFruit = FRUIT[a] + (FRUIT[b] - FRUIT[a]) * f;
        eSnow = SNOWW[a] + (SNOWW[b] - SNOWW[a]) * f;
        eFall = FALLW[a] + (FALLW[b] - FALLW[a]) * f;
        eLeafCol = mix(LEAF[a], LEAF[b], f);
        eGray = Math.min(1, wW[1] * 0.35f + wW[2] * 0.55f + wW[3] * 0.4f + wW[5] * 0.5f);
        eSkyTop = mix(mix(SKY_TOP[a], SKY_TOP[b], f), 0xFF8E9BA8, eGray);
        eSkyBot = mix(mix(SKY_BOT[a], SKY_BOT[b], f), 0xFFCFD8DC, eGray);
        eHill1 = mix(HILL1[a], HILL1[b], f);
        eHill2 = mix(HILL2[a], HILL2[b], f);
        eGround = mix(GROUND[a], GROUND[b], f);
    }

    private void outfitSeason(int n) {
        if (n == lastOutfit) return;
        lastOutfit = n;
        kid.holding = false; kid.hand = null;
        kid.hat = Toon.HAT_NONE; kid.shorts = false; kid.skirt = false; kid.hairStyle = Toon.HAIR_SHORT;
        switch (n) {
            case 0: kid.shirt = 0xFF81C784; kid.pants = 0xFF5C6BC0; kid.shoes = 0xFFFF8A65; break;
            case 1: kid.shirt = 0xFFFFD54F; kid.pants = 0xFF42A5F5; kid.shorts = true; kid.hat = Toon.HAT_CAP; kid.hatColor = 0xFFFFA726; kid.shoes = 0xFFFFFFFF; break;
            case 2: kid.shirt = 0xFFFF8A65; kid.pants = 0xFF8D6E63; kid.shoes = 0xFF5D4037; break;
            default: kid.shirt = 0xFF5C6BC0; kid.pants = 0xFF455A64; kid.hat = Toon.HAT_BEANIE; kid.hatColor = 0xFFE53935; kid.shoes = 0xFF37474F; break;
        }
        kid.rebuild();
    }
    private int lastOutfit = -1;

    /** 按 worn（和临时试穿的 tempWear）给小人换衣服。 */
    private void applyWorn() {
        lastOutfit = -1;
        int m = worn | (tempWear >= 0 ? 1 << tempWear : 0);
        kid.shirt = 0xFFECEFF1; kid.pants = 0xFF90A4AE; kid.shoes = 0xFF607D8B;
        kid.hat = Toon.HAT_NONE; kid.shorts = false; kid.holding = false; kid.hand = null;
        if ((m >> Quiz.TSHIRT & 1) != 0) { kid.shirt = 0xFFFFD54F; kid.pants = 0xFF42A5F5; kid.shorts = true; }
        if ((m >> Quiz.COAT & 1) != 0) { kid.shirt = 0xFF3F51B5; kid.pants = 0xFF455A64; }
        if ((m >> Quiz.SUNHAT & 1) != 0) { kid.hat = Toon.HAT_CAP; kid.hatColor = 0xFFFFCA28; }
        if ((m >> Quiz.SCARF & 1) != 0) { kid.hat = Toon.HAT_BEANIE; kid.hatColor = 0xFFE53935; }
        if ((m >> Quiz.UMBRELLA & 1) != 0) {
            kid.holding = true; kid.aim = 85;
            kid.hand = UMBRELLA_HAND;
        }
        kid.rebuild();
    }

    private final Toon.Hand UMBRELLA_HAND = new Toon.Hand() {
        @Override public void draw(Canvas c, Paint p) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(9);
            p.setColor(Toon.OUTLINE);
            c.drawLine(-8, 0, 50, 0, p);
            p.setStrokeWidth(4.5f);
            p.setColor(0xFF8D6E63);
            c.drawLine(-8, 0, 50, 0, p);
            p.setStyle(Paint.Style.FILL_AND_STROKE);
            p.setStrokeWidth(8);
            p.setColor(Toon.OUTLINE);
            rect.set(-44, -62, 140, 62);
            path.reset();
            path.arcTo(rect, -90, 180);
            path.close();
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFEF5350);
            c.drawPath(path, p);
            p.setColor(0xFFFFEE58);
            c.drawLine(48, 0, 138, 0, p);
            p.setColor(Color.argb(90, 255, 255, 255));
            rect.set(60, -48, 104, -30);
            c.drawOval(rect, p);
            p.setColor(Toon.OUTLINE);
        }
    };

    // ------------------------------------------------------------ 画面：场景

    private void sun(Canvas c) {
        float a = Math.min(1, wW[0] + wW[4] * 0.9f + wW[1] * 0.55f);
        if (a < 0.03f) return;
        float x = 1400, y = 165;
        if (painted) {   // 插画背景上画柔边的太阳，光晕随晴天强弱
            pics.sun(c, X(x), Y(y), 58 * s, (int) (255 * a), 0.4f + 0.6f * wW[0] + 0.15f * (float) Math.sin(time * 1.5f));
            return;
        }
        if (wW[0] > 0.02f) {
            c.save();
            c.rotate(time * 12, X(x), Y(y));
            paint.setColor(Color.argb((int) (90 * wW[0]), 255, 213, 79));
            for (int i = 0; i < 12; i++) {
                path.reset();
                path.moveTo(X(x - 14), Y(y - 70)); path.lineTo(X(x + 14), Y(y - 70)); path.lineTo(X(x), Y(y - 150));
                path.close();
                c.drawPath(path, paint);
                c.rotate(30, X(x), Y(y));
            }
            c.restore();
        }
        paint.setColor(Color.argb((int) (255 * a), 255, 213, 79));
        c.drawCircle(X(x), Y(y), 62 * s, paint);
        paint.setColor(Color.argb((int) (120 * a), 255, 255, 255));
        c.drawCircle(X(x - 20), Y(y - 22), 14 * s, paint);
    }

    /** 插画背景：当前季节和下一个季节两张图按转盘位置交叉淡入，再按天气蒙一层灰。 */
    private boolean paintedWorld(Canvas c) {
        if (!pics.hasWorld()) return false;
        float fl = (float) Math.floor(sp);
        int a = ((int) fl) & 3, b = (a + 1) & 3;
        float f = sp - fl;
        f = f * f * (3 - 2 * f);
        float l = X(0), t = Y(0), r = X(W), bt = Y(H);
        pics.world(c, Pics.BG[a], l, t, r, bt, getWidth(), getHeight(), 255);
        if (f > 0.004f) pics.world(c, Pics.BG[b], l, t, r, bt, getWidth(), getHeight(), (int) (255 * f));
        if (eGray > 0.01f) {   // 阴天、下雨、大雾：整个画面暗一点、灰一点
            paint.setColor(Color.argb((int) (120 * eGray), 92, 104, 120));
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
        }
        return true;
    }

    private void cloud(Canvas c, float x, float y, float w, int alpha) {
        if (painted) pics.cloud(c, X(x), Y(y), w * s, alpha);
        else ui.cloud(c, x, y, w, alpha);
    }

    private void drawWorld(Canvas c, float tx, float sc) {
        painted = paintedWorld(c);
        if (!painted) ui.sky(c, eSkyTop, eSkyBot);
        sun(c);
        float cl = 1 - eGray * 0.3f;
        cloud(c, 250 + 30 * (float) Math.sin(time * 0.2f), 200, 230, (int) (200 * cl));
        cloud(c, 1000 - 40 * (float) Math.sin(time * 0.16f), 160, 180, (int) (190 * cl));
        float heavy = Math.min(1, wW[1] * 0.9f + wW[2] + wW[3] * 0.8f);
        if (heavy > 0.02f) {
            int al = (int) (235 * heavy);
            cloud(c, 380 + 40 * (float) Math.sin(time * 0.3f), 250, 380, al);
            cloud(c, 900 - 60 * (float) Math.sin(time * 0.25f), 220, 420, al);
            cloud(c, 1350 + 30 * (float) Math.sin(time * 0.28f), 270, 360, al);
            if (painted) {   // 插画背景上用上深下浅的渐变，不要硬边
                pics.fade(c, 0, 0, getWidth(), Y(470), Color.argb((int) (80 * (wW[2] + wW[3] * 0.5f)), 60, 70, 90));
            } else {
                paint.setColor(Color.argb((int) (70 * (wW[2] + wW[3] * 0.5f)), 60, 70, 90));
                rect.set(0, 0, getWidth(), Y(420));
                c.drawRect(rect, paint);
            }
        }
        // 小山和地面
        if (!painted) {
            paint.setColor(eHill1);
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 25) path.lineTo(X(x), Y(630 - 55 * (float) Math.sin(x / 260 + 0.8f)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            paint.setColor(eHill2);
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 25) path.lineTo(X(x), Y(700 - 32 * (float) Math.sin(x / 190 + 2f)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            paint.setColor(eGround);
            rect.set(0, Y(GY + 14), getWidth(), getHeight());
            c.drawRect(rect, paint);
        }
        decor(c);
        if (!painted) tree(c, tx, GY + 10, sc);
        if (eFall > 0.02f) fallingLeaves(c);
        weatherOverlay(c);
    }

    private void decor(Canvas c) {
        // 春：地上的小花和蝴蝶
        float sp0 = eBlossom;
        if (sp0 > 0.03f) {
            for (int i = 0; i < 14 && !painted; i++) {
                float x = 60 + i * 112 + (i % 3) * 20, y = 770 + (i * 37 % 100);
                // 右下角那行"OK 确定"底下别长花（卡通版花会压在"定"字上）：
                // 认天气时字在 (1500, 840)，转季节时字在转盘下面 (1330, 811)
                if (q != null && q.type == Quiz.DIAL_W && Math.abs(x - 1500) < 80) continue;
                if (q != null && q.type == Quiz.DIAL_S && Math.abs(x - 1330) < 95) continue;
                float k = Math.min(1, Math.max(0, (sp0 - i * 0.04f) * 2.2f));
                if (k <= 0) continue;
                paint.setColor(0xFF558B2F);
                rect.set(X(x - 2), Y(y - 24 * k), X(x + 2), Y(y));
                c.drawRect(rect, paint);
                int col = i % 3 == 0 ? 0xFFFF80AB : i % 3 == 1 ? 0xFFFFF176 : 0xFFFFFFFF;
                paint.setColor(col);
                for (int j = 0; j < 5; j++) {
                    double an = j * 1.2566;
                    c.drawCircle(X(x + (float) Math.cos(an) * 9 * k), Y(y - 26 * k + (float) Math.sin(an) * 9 * k), 7 * k * s, paint);
                }
                paint.setColor(0xFFFFB300);
                c.drawCircle(X(x), Y(y - 26 * k), 5 * k * s, paint);
            }
            for (int i = 0; i < 2; i++) {
                float bx = 900 + i * 360 + 120 * (float) Math.sin(time * 0.8f + i * 2), by = 520 + 40 * (float) Math.sin(time * 1.3f + i);
                // 原来只有左右两个平涂椭圆，翅膀合上时只剩一道竖杠，在水彩背景上像两颗蓝点/一道橙杠。
                // 改成上大下小两对翅膀 + 深色身子，扇动时也不完全合上。
                float fl = 0.3f + 0.7f * Math.abs((float) Math.sin(time * 14 + i));
                int al = (int) (255 * sp0);
                paint.setColor(Color.argb(al, i == 0 ? 255 : 100, i == 0 ? 183 : 181, i == 0 ? 77 : 246));
                rect.set(X(bx - 24 * fl - 2), Y(by - 17), X(bx - 1), Y(by + 2));
                c.drawOval(rect, paint);
                rect.set(X(bx + 1), Y(by - 17), X(bx + 24 * fl + 2), Y(by + 2));
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(al, i == 0 ? 255 : 66, i == 0 ? 138 : 140, i == 0 ? 50 : 230));
                rect.set(X(bx - 15 * fl - 2), Y(by - 2), X(bx - 1), Y(by + 13));
                c.drawOval(rect, paint);
                rect.set(X(bx + 1), Y(by - 2), X(bx + 15 * fl + 2), Y(by + 13));
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(al, 93, 64, 55));
                rect.set(X(bx - 2.5f), Y(by - 13), X(bx + 2.5f), Y(by + 12));
                c.drawRoundRect(rect, 3 * s, 3 * s, paint);
            }
        }
        // 冬：雪人
        if (eSnow > 0.05f && !painted) {
            float k = eSnow;
            float x = 1030, y = GY + 40;
            c.save();
            c.scale(k, k, X(x), Y(y));
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(x), Y(y - 30), 44 * s, paint);
            c.drawCircle(X(x), Y(y - 92), 33 * s, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(X(x), Y(y - 30), 40 * s, paint);
            c.drawCircle(X(x), Y(y - 92), 29 * s, paint);
            paint.setColor(0xFF37474F);
            c.drawCircle(X(x - 10), Y(y - 98), 3.5f * s, paint);
            c.drawCircle(X(x + 10), Y(y - 98), 3.5f * s, paint);
            c.drawCircle(X(x), Y(y - 40), 3.5f * s, paint);
            c.drawCircle(X(x), Y(y - 24), 3.5f * s, paint);
            paint.setColor(0xFFFF7043);
            path.reset();
            path.moveTo(X(x), Y(y - 92)); path.lineTo(X(x + 24), Y(y - 87)); path.lineTo(X(x), Y(y - 84)); path.close();
            c.drawPath(path, paint);
            paint.setColor(0xFFE53935);
            rect.set(X(x - 32), Y(y - 70), X(x + 32), Y(y - 60));
            c.drawRoundRect(rect, 5 * s, 5 * s, paint);
            paint.setColor(0xFF37474F);
            rect.set(X(x - 24), Y(y - 130), X(x + 24), Y(y - 120));
            c.drawRect(rect, paint);
            rect.set(X(x - 16), Y(y - 156), X(x + 16), Y(y - 120));
            c.drawRect(rect, paint);
            c.restore();
        }
        // 秋：南飞的大雁
        if (eFall > 0.5f) {
            float k = (eFall - 0.5f) * 2;
            float lead = 1550 - ((time * 24) % 900);
            for (int i = 0; i < 5; i++) {
                int row = (i + 1) / 2, side = i % 2 == 0 ? -1 : 1;
                float bx = lead + row * 46, by = 240 + (i == 0 ? 0 : side * row * 22);
                float fl = (float) Math.sin(time * 5 + i) * 9;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(Color.argb((int) (230 * k), 80, 60, 50));
                c.drawLine(X(bx - 22), Y(by - fl), X(bx), Y(by), paint);
                c.drawLine(X(bx), Y(by), X(bx + 22), Y(by - fl), paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
    }

    private void tree(Canvas c, float tx, float base, float sc) {
        float sway = (float) Math.sin(time * 1.2f) * 0.6f + wW[4] * (float) Math.sin(time * 5.5f) * 3.2f;
        // 树干
        paint.setColor(Toon.OUTLINE);
        path.reset();
        path.moveTo(X(tx - 40 * sc - 4), Y(base + 4));
        path.lineTo(X(tx - 22 * sc - 3), Y(base - 280 * sc));
        path.lineTo(X(tx + 22 * sc + 3), Y(base - 280 * sc));
        path.lineTo(X(tx + 40 * sc + 4), Y(base + 4));
        path.close();
        c.drawPath(path, paint);
        paint.setColor(0xFF8D6E63);
        path.reset();
        path.moveTo(X(tx - 40 * sc), Y(base));
        path.lineTo(X(tx - 22 * sc), Y(base - 280 * sc));
        path.lineTo(X(tx + 22 * sc), Y(base - 280 * sc));
        path.lineTo(X(tx + 40 * sc), Y(base));
        path.close();
        c.drawPath(path, paint);
        paint.setColor(0xFF6D4C41);
        path.reset();
        path.moveTo(X(tx + 8 * sc), Y(base));
        path.lineTo(X(tx + 10 * sc), Y(base - 280 * sc));
        path.lineTo(X(tx + 22 * sc), Y(base - 280 * sc));
        path.lineTo(X(tx + 40 * sc), Y(base));
        path.close();
        c.drawPath(path, paint);
        float cx = tx, cy = base - 345 * sc;
        c.save();
        c.rotate(sway, X(tx), Y(base));
        // 树枝
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int pass = 0; pass < 2; pass++) {
            paint.setStrokeWidth((pass == 0 ? 24 : 15) * sc * s);
            paint.setColor(pass == 0 ? Toon.OUTLINE : 0xFF8D6E63);
            c.drawLine(X(tx), Y(base - 230 * sc), X(cx - 150 * sc), Y(cy + 30 * sc), paint);
            c.drawLine(X(tx), Y(base - 230 * sc), X(cx + 150 * sc), Y(cy + 20 * sc), paint);
            c.drawLine(X(tx), Y(base - 250 * sc), X(cx - 40 * sc), Y(cy - 80 * sc), paint);
            c.drawLine(X(tx), Y(base - 250 * sc), X(cx + 50 * sc), Y(cy - 90 * sc), paint);
        }
        if (eSnow > 0.05f) {   // 树枝上的雪
            paint.setStrokeWidth(8 * sc * s);
            paint.setColor(Color.argb((int) (255 * eSnow), 255, 255, 255));
            c.drawLine(X(tx), Y(base - 240 * sc), X(cx - 150 * sc), Y(cy + 22 * sc), paint);
            c.drawLine(X(tx), Y(base - 240 * sc), X(cx + 150 * sc), Y(cy + 12 * sc), paint);
        }
        paint.setStyle(Paint.Style.FILL);
        // 叶团
        for (int i = 0; i < BLOB.length; i++) {
            float[] b = BLOB[i];
            float v = (eLeaf - b[3]) / 0.3f;
            v = v < 0 ? 0 : v > 1 ? 1 : v;
            v = v * v * (3 - 2 * v);
            if (v < 0.03f) continue;
            float r = b[2] * sc * (0.5f + 0.5f * v);
            float bx = cx + b[0] * sc, by = cy + b[1] * sc;
            float shade = i % 3 == 0 ? 0.92f : i % 3 == 1 ? 1f : 1.08f;
            int col = shade < 1 ? Toon.dark(eLeafCol, shade) : Toon.light(eLeafCol, 0.06f);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(bx), Y(by), r * s + 4 * s, paint);
            paint.setColor(Toon.dark(col, 0.82f));
            c.drawCircle(X(bx), Y(by), r * s, paint);
            paint.setColor(col);
            c.drawCircle(X(bx), Y(by - r * 0.08f), r * 0.9f * s, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            c.drawCircle(X(bx - r * 0.3f), Y(by - r * 0.4f), r * 0.2f * s, paint);
            if (eSnow > 0.05f) {
                paint.setColor(Color.argb((int) (255 * eSnow * v), 255, 255, 255));
                rect.set(X(bx - r * 0.7f), Y(by - r * 0.98f), X(bx + r * 0.7f), Y(by - r * 0.45f));
                c.drawOval(rect, paint);
            }
        }
        // 花
        if (eBlossom > 0.03f) {
            for (int i = 0; i < BLOB.length; i++) {
                float[] b = BLOB[i];
                for (int k = 0; k < 4; k++) {
                    float th = (i * 4 + k) % 7 / 7f;
                    float kk = (eBlossom - th * 0.6f) * 2.5f;
                    if (kk <= 0) continue;
                    if (kk > 1) kk = 1;
                    double an = k * 1.7 + i * 0.9;
                    float fx = cx + (b[0] + (float) Math.cos(an) * b[2] * 0.62f) * sc, fy = cy + (b[1] + (float) Math.sin(an) * b[2] * 0.62f) * sc;
                    paint.setColor(0xFFFFB7D1);
                    c.drawCircle(X(fx), Y(fy), 11 * sc * kk * s, paint);
                    paint.setColor(0xFFFFFFFF);
                    c.drawCircle(X(fx), Y(fy), 5 * sc * kk * s, paint);
                }
            }
        }
        // 果子
        if (eFruit > 0.03f) {
            int fc = mix(0xFF9CCC65, 0xFFE53935, Math.max(0, Math.min(1, (eFruit - 0.35f) / 0.65f)));
            for (int i = 0; i < BLOB.length; i++) {
                float[] b = BLOB[i];
                for (int k = 0; k < 3; k++) {
                    double an = 0.6 + k * 2.1 + i * 1.3;
                    float fx = cx + (b[0] + (float) Math.cos(an) * b[2] * 0.55f) * sc, fy = cy + (b[1] + (float) Math.sin(an) * b[2] * 0.55f + 10) * sc;
                    float rr = 12 * sc * Math.min(1, eFruit * 1.4f);
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(fx), Y(fy), (rr + 2.5f) * s, paint);
                    paint.setColor(fc);
                    c.drawCircle(X(fx), Y(fy), rr * s, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    c.drawCircle(X(fx - rr * 0.3f), Y(fy - rr * 0.35f), rr * 0.25f * s, paint);
                }
            }
        }
        c.restore();
    }

    private void fallingLeaves(Canvas c) {
        int n = (int) (eFall * 28);
        for (int i = 0; i < n; i++) {
            float p = (leafP[i] + time * leafS[i]) % 1f;
            float x = 380 + leafX[i] * 520 + (float) Math.sin(time * 1.6f + i * 1.7f) * 60 + p * 60;
            float y = 250 + p * 520;
            float rot = (float) Math.sin(time * 2 + i) * 60 + i * 30;
            paint.setColor(LEAF_COLS[i & 3]);
            c.save();
            c.rotate(rot, X(x), Y(y));
            rect.set(X(x - 13), Y(y - 7), X(x + 13), Y(y + 7));
            c.drawOval(rect, paint);
            c.restore();
        }
    }

    private void weatherOverlay(Canvas c) {
        // 雨
        if (wW[2] > 0.02f) {
            int cnt = 0;
            float h = getHeight();
            for (int i = 0; i < 70; i++) {
                float p = (rainP[i] + time * rainS[i]) % 1f;
                float y = p * 1000 - 50;
                float x = rainX[i] - y * 0.2f;
                rainLines[cnt++] = X(x); rainLines[cnt++] = Y(y);
                rainLines[cnt++] = X(x - 8); rainLines[cnt++] = Y(y + 40);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(3.2f * s);
            paint.setColor(Color.argb((int) (190 * wW[2]), 170, 205, 245));
            c.drawLines(rainLines, paint);
            paint.setStyle(Paint.Style.FILL);
            // 地上的水花
            for (int i = 0; i < 6; i++) {
                float p = (time * 0.9f + i * 0.17f) % 1f;
                float x = 100 + i * 270 + (i * 53 % 60), y = 790 + (i * 29 % 70);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.5f * s);
                paint.setColor(Color.argb((int) (150 * wW[2] * (1 - p)), 255, 255, 255));
                rect.set(X(x - 30 * p), Y(y - 8 * p), X(x + 30 * p), Y(y + 8 * p));
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
        // 雪
        float sw = Math.max(wW[3], eSnow * 0.35f);
        if (sw > 0.02f) {
            int n = (int) (90 * Math.min(1, sw));
            for (int i = 0; i < n; i++) {
                float p = (snowP[i] + time * snowS[i]) % 1f;
                float y = p * 980 - 40;
                float x = snowX[i] + (float) Math.sin(time * 0.9f + i) * 24;
                paint.setColor(Color.argb((int) (235 * Math.min(1, sw * 1.3f)), 255, 255, 255));
                c.drawCircle(X(x), Y(y), (3 + (i % 4) * 1.6f) * s, paint);
            }
        }
        // 风：风线和飞舞的叶子
        if (wW[4] > 0.02f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(5 * s);
            for (int i = 0; i < 12; i++) {
                float p = (windP[i] + time * (0.35f + (i % 3) * 0.1f)) % 1f;
                float x = -300 + p * 2200, y = 250 + (i * 61 % 480);
                paint.setColor(Color.argb((int) (150 * wW[4] * (1 - Math.abs(p - 0.5f) * 1.6f)), 255, 255, 255));
                path.reset();
                path.moveTo(X(x), Y(y));
                path.quadTo(X(x + 60), Y(y - 24), X(x + 120), Y(y));
                path.quadTo(X(x + 160), Y(y + 14), X(x + 190), Y(y - 6));
                c.drawPath(path, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 12; i++) {
                float p = (windP[i] + 0.3f + time * 0.45f) % 1f;
                float x = -100 + p * 1800, y = 400 + (i * 47 % 330) + (float) Math.sin(time * 3 + i) * 40;
                paint.setColor(Color.argb((int) (230 * wW[4]), 124, 179, 66));
                c.save();
                c.rotate(time * 160 + i * 40, X(x), Y(y));
                rect.set(X(x - 12), Y(y - 6), X(x + 12), Y(y + 6));
                c.drawOval(rect, paint);
                c.restore();
            }
        }
        // 雾
        if (wW[5] > 0.02f && painted) {   // 插画背景：下浓上淡的白雾 + 几条柔边雾带慢慢飘
            pics.fade(c, 1, Y(300), getWidth(), Y(560), Color.argb((int) (165 * wW[5]), 240, 244, 247));
            paint.setColor(Color.argb((int) (165 * wW[5]), 240, 244, 247));
            c.drawRect(0, Y(560), getWidth(), getHeight(), paint);
            for (int i = 0; i < 5; i++) {
                float x = ((time * (12 + i * 5) + i * 430) % 2400) - 400;
                pics.mist(c, X(x + 450), Y(450 + i * 95), 520 * s, 70 * s, (int) (200 * wW[5]));
            }
            paint.setColor(Color.argb((int) (60 * wW[5]), 255, 255, 255));
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
        } else if (wW[5] > 0.02f) {
            paint.setColor(Color.argb((int) (150 * wW[5]), 240, 244, 247));
            rect.set(0, Y(380), getWidth(), getHeight());
            c.drawRect(rect, paint);
            for (int i = 0; i < 4; i++) {
                float x = ((time * (12 + i * 5) + i * 400) % 2200) - 300;
                paint.setColor(Color.argb((int) (120 * wW[5]), 255, 255, 255));
                rect.set(X(x), Y(430 + i * 110), X(x + 900), Y(520 + i * 110));
                c.drawRoundRect(rect, 45 * s, 45 * s, paint);
            }
            paint.setColor(Color.argb((int) (60 * wW[5]), 255, 255, 255));
            rect.set(0, 0, getWidth(), getHeight());
            c.drawRect(rect, paint);
        }
    }

    // ------------------------------------------------------------ 画面：玩法部分

    @Override
    void drawScene(Canvas c) {
        boolean dress = q != null && q.type == Quiz.DRESS && state != TITLE;
        drawWorld(c, dress ? 1230 : 640, dress ? 0.75f : 0.85f);
        if (state == TITLE || q == null) {
            drawKidAt(c, 190, 800, 330);
            return;
        }
        banner(c, dress ? 860 : 800);
        if (q.type == Quiz.DIAL_S) {
            drawDial(c, 1330, 570, 175);
            drawKidAt(c, 150, 800, 280);
            drawSay(c, 170, 520, 20);   // 尖角指到头顶上方（原来 560 时气泡下沿盖住头发/帽子）
        } else if (q.type == Quiz.DIAL_W) {
            drawWeatherPicker(c, 790);
            drawKidAt(c, 130, 700, 270);
            drawSay(c, 150, 430, 20);
        } else {
            drawKid(c);
            for (int i = 0; i < q.nOpt; i++) drawItemCard(c, i, 788);
            // 小人比原来低、小一点，气泡放在横幅下面、头顶（含雨伞/帽子）上面，不再盖住刚穿上的东西
            drawSay(c, 390, 352, 20);
        }
    }

    /** 标题页、转季节、认天气里的小朋友：有插画就画小米（同样的挤压回弹），没有就画代码小人。 */
    private void drawKidAt(Canvas c, float x, float feet, float size) {
        float breathe = 0.008f * (float) Math.sin(time * 2.4f);
        // 跟着季节换装（同 outfitSeason）：春 卫衣，夏 短袖短裤 + 太阳帽，秋 外套，冬 外套 + 毛线帽围巾
        int outfit = 0;
        if (pics.hasDress() && lastOutfit >= 0) outfit = SEASON_WEAR[lastOutfit & 3];
        if (!pics.kid(c, X(x), Y(feet), size * 1.04f * s, kid.squash(), breathe, outfit)) kid.draw(c, X(x), Y(feet), size * s);
    }

    private static final int[] SEASON_WEAR = {0, (1 << Quiz.TSHIRT) | (1 << Quiz.SUNHAT), 1 << Quiz.COAT,
            (1 << Quiz.COAT) | (1 << Quiz.SCARF)};

    private void banner(Canvas c, float cx) {
        float pk = easeOutBack(clamp01(qT / 0.4f));
        c.save();
        c.scale(pk, pk, X(cx), Y(190));
        float size = 66;
        text.setTextSize(size * s);
        float tw = text.measureText(prompt) / s + 90;
        if (tw > 1200) { size = 66 * 1200 / tw; tw = 1200; }
        boolean hasSub = sub.length() > 0;
        float top = hasSub ? 122 : 134, bot = hasSub ? 262 : 240;
        ui.panel(c, cx - tw / 2, top, cx + tw / 2, bot, 56, Color.WHITE);
        text.setTextSize(size * s);
        text.setColor(0xFF2E7D32);
        text.setTextAlign(Paint.Align.CENTER);
        Emo.text(c, prompt, X(cx) + ui.inkDx(text, prompt), Y(hasSub ? 192 : 207), text);   // 按墨迹居中
        if (hasSub) ui.center(c, sub, cx, 243, 36, 0xFF8D6E63);
        c.restore();
    }

    private void drawDial(Canvas c, float cx, float cy, float R) {
        float shake = dialShake < 0.6f ? (float) Math.sin(dialShake * 36) * 8 * (1 - dialShake / 0.6f) : 0;
        c.save();
        c.translate(shake * s, 0);
        ui.p.setColor(Color.argb(60, 30, 20, 40));
        c.drawCircle(X(cx), Y(cy + 14), (R + 22) * s, ui.p);
        paint.setColor(Toon.OUTLINE);
        c.drawCircle(X(cx), Y(cy), (R + 12) * s, paint);
        c.save();
        c.rotate(-sp * 90, X(cx), Y(cy));
        rect.set(X(cx - R), Y(cy - R), X(cx + R), Y(cy + R));
        for (int i = 0; i < 4; i++) {
            paint.setColor(SEG_COL[i]);
            c.drawArc(rect, -135 + i * 90, 90, true, paint);
        }
        c.restore();
        // 分隔线
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(5 * s);
        paint.setColor(Toon.OUTLINE);
        for (int i = 0; i < 4; i++) {
            double an = Math.toRadians(-135 + i * 90 - sp * 90);
            c.drawLine(X(cx + (float) Math.cos(an) * 60), Y(cy + (float) Math.sin(an) * 60), X(cx + (float) Math.cos(an) * R), Y(cy + (float) Math.sin(an) * R), paint);
        }
        paint.setStyle(Paint.Style.FILL);
        // 季节图标和名字（保持正立）
        boolean hint = hintT > 0 && ph == PH_ASK && q.type == Quiz.DIAL_S;
        for (int i = 0; i < 4; i++) {
            double an = Math.toRadians(-90 + i * 90 - sp * 90);
            float x = cx + (float) Math.cos(an) * R * 0.70f, y = cy + (float) Math.sin(an) * R * 0.70f;
            float near = Math.max(0, 1 - Math.abs(wrapDiff(i - sp)));
            float k = 1 + 0.3f * near;
            if (hint && i == q.target) {
                float g = 0.5f + 0.5f * (float) Math.sin(hintT * 8);
                ui.p.setColor(Color.argb((int) (150 + 100 * g), 255, 241, 118));
                c.drawCircle(X(x), Y(y), (50 + 8 * g) * s, ui.p);
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            text.setTextSize(52 * k * s);
            Emo.text(c, Quiz.SEASON_ICON[i], X(x), Y(y - 6 * k), text);
            ui.label(c, SCH[i], x, y + 40 * k, 36 * k, Color.WHITE, Toon.dark(SEG_COL[i], 0.5f), Paint.Align.CENTER);
        }
        // 中间的圆和当前季节
        paint.setColor(Toon.OUTLINE);
        c.drawCircle(X(cx), Y(cy), 58 * s, paint);
        paint.setColor(Color.WHITE);
        c.drawCircle(X(cx), Y(cy), 53 * s, paint);
        ui.center(c, Quiz.SEASON[nearest()], cx, cy + 15, 42, 0xFF37474F);
        // 上方的指针
        path.reset();
        path.moveTo(X(cx - 24), Y(cy - R - 40));
        path.lineTo(X(cx + 24), Y(cy - R - 40));
        path.lineTo(X(cx), Y(cy - R + 12));
        path.close();
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(7 * s);
        paint.setColor(Toon.OUTLINE);
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFEF5350);
        c.drawPath(path, paint);
        c.restore();
        // ◀ ▶ 提示
        if (q.type == Quiz.DIAL_S) {
            float bl = heldL ? 1 : 0, br = heldR ? 1 : 0;
            float pulse = 0.6f + 0.4f * (float) Math.sin(time * 4);
            ui.center(c, "◀", cx - R - 62 - 8 * bl, cy + 18, 60, Color.argb((int) (120 + 135 * (bl > 0 ? 1 : pulse)), 59, 42, 47));
            ui.center(c, "▶", cx + R + 62 + 8 * br, cy + 18, 60, Color.argb((int) (120 + 135 * (br > 0 ? 1 : pulse)), 59, 42, 47));
            ui.center(c, "OK 确定", cx, cy + R + 66, 36, 0xFF6D5A63);
        }
    }

    private static float wrapDiff(float d) { d %= 4; if (d > 2) d -= 4; if (d < -2) d += 4; return d; }

    private void drawWeatherPicker(Canvas c, float cy) {
        int n = wlist.length;
        float w = 150, gap = 22, total = n * w + (n - 1) * gap;
        for (int i = 0; i < n; i++) {
            int wi = wlist[i];
            float x = 800 - total / 2 + w / 2 + i * (w + gap);
            float f = wFocus[i];
            float k = 1 + 0.1f * easeOutBack(f);
            float rot = wShake[wi] < 0.6f ? (float) Math.sin(wShake[wi] * 34) * 6 * (1 - wShake[wi] / 0.6f) : 0;
            boolean hint = hintT > 0 && ph == PH_ASK && wi == q.target;
            boolean right = ph == PH_OK && wi == q.target;
            c.save();
            c.scale(k, k, X(x), Y(cy));
            c.rotate(rot, X(x), Y(cy));
            if (hint || right) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
                ui.p.setColor(Color.argb((int) (120 + 100 * g), 255, 241, 118));
                rect.set(X(x - w / 2 - 12), Y(cy - 78 - 12), X(x + w / 2 + 12), Y(cy + 78 + 12));
                c.drawRoundRect(rect, 50 * s, 50 * s, ui.p);
            }
            ui.panel(c, x - w / 2, cy - 78, x + w / 2, cy + 78, 40, right ? 0xFFFFE082 : f > 0.5f ? 0xFFFFF8E1 : 0xFFFFFFFF);
            if (f > 0.5f) {
                ui.p.setStyle(Paint.Style.STROKE);
                ui.p.setStrokeWidth(7 * s);
                ui.p.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 152, 0));
                rect.set(X(x - w / 2 - 3), Y(cy - 81), X(x + w / 2 + 3), Y(cy + 81));
                c.drawRoundRect(rect, 43 * s, 43 * s, ui.p);
                ui.p.setStyle(Paint.Style.FILL);
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            text.setTextSize(74 * s);
            Emo.text(c, Quiz.WEATHER_ICON[wi], X(x), Y(cy + 8), text);
            ui.center(c, Quiz.WEATHER[wi], x, cy + 56, 32, 0xFF6D4C41);
            c.restore();
        }
        ui.center(c, "OK 确定", 1500, 840, 30, 0xFF6D5A63);
    }

    // ---------- 今天穿什么

    private void drawKid(Canvas c) {
        float x = 330, feet = 760, size = 350;
        kid.face = 1;
        int m = worn | (tempWear >= 0 ? 1 << tempWear : 0);
        // 插画：小米按穿上的衣物换装（衣物图都在才用，否则整个退回代码小人）
        boolean paintedKid = pics.hasDress()
                && pics.kid(c, X(x), Y(feet), size * 1.04f * s, kid.squash(), 0.008f * (float) Math.sin(time * 2.4f), m);
        if (!paintedKid) kid.draw(c, X(x), Y(feet), size * s);
        float k = size / 200f;
        c.save();
        c.translate(X(x), Y(feet));
        c.scale(k * s, k * s);
        if ((m >> Quiz.COAT & 1) != 0 && !paintedKid) {
            paint.setColor(Toon.OUTLINE);
            rect.set(-3, -108, 3, -47);
            c.drawRect(rect, paint);
            paint.setColor(0xFFFFEB3B);
            c.drawCircle(0, -92, 3.6f, paint);
            c.drawCircle(0, -76, 3.6f, paint);
            c.drawCircle(0, -60, 3.6f, paint);
            paint.setColor(Toon.OUTLINE);
            rect.set(-25, -112, 25, -98);
            c.drawRoundRect(rect, 7, 7, paint);
            paint.setColor(0xFFFAFAFA);
            rect.set(-22, -110, 22, -100);
            c.drawRoundRect(rect, 5, 5, paint);
        }
        if ((m >> Quiz.SCARF & 1) != 0 && !paintedKid) {
            paint.setColor(Toon.OUTLINE);
            rect.set(-33, -116, 33, -96);
            c.drawRoundRect(rect, 9, 9, paint);
            rect.set(12, -102, 32, -64);
            c.drawRoundRect(rect, 7, 7, paint);
            paint.setColor(0xFFE53935);
            rect.set(-30, -114, 30, -98);
            c.drawRoundRect(rect, 7, 7, paint);
            rect.set(15, -100, 29, -67);
            c.drawRoundRect(rect, 5, 5, paint);
            paint.setColor(0xFFFFFFFF);
            for (int i = 0; i < 3; i++) { rect.set(-22 + i * 20, -114, -16 + i * 20, -98); c.drawRect(rect, paint); }
            rect.set(15, -86, 29, -81);
            c.drawRect(rect, paint);
        }
        if (tempWear >= 0 && tempT < 0.9f) {   // 不合适：头上冒汗滴 / 抖一抖
            float a = clamp01(1 - tempT / 0.9f);
            paint.setColor(Color.argb((int) (230 * a), 120, 200, 255));
            float dy = -tempT * 30;
            c.drawCircle(-52, -190 + dy, 6, paint);
            c.drawCircle(58, -176 + dy, 5, paint);
        }
        c.restore();
    }

    private void drawItemCard(Canvas c, int i, float cy) {
        int item = q.opt[i];
        float w = 220, gap = 28;
        float cx = 860 + (i - (q.nOpt - 1) / 2f) * (w + gap) + 120;
        float f = cardFocus[item];
        float in = easeOutBack(clamp01((qT - 0.08f - i * 0.07f) / 0.4f));
        if (in <= 0.01f) return;
        boolean isDone = done[item], isOut = out[item];
        boolean hint = hintT > 0 && ph == PH_ASK && (q.need >> item & 1) != 0;
        float k = (1 + 0.07f * easeOutBack(f)) * in;
        float rot = cardShake[item] < 0.6f ? (float) Math.sin(cardShake[item] * 34) * 6 * (1 - cardShake[item] / 0.6f) : 0;
        float hop = hint ? -Math.abs((float) Math.sin(hintT * 6)) * 14 : 0;
        c.save();
        c.translate(0, hop * s);
        c.scale(k, k, X(cx), Y(cy));
        c.rotate(rot, X(cx), Y(cy));
        if (hint) {
            float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
            ui.p.setColor(Color.argb((int) (110 + 90 * g), 255, 241, 118));
            rect.set(X(cx - w / 2 - 14), Y(cy - 95 - 14), X(cx + w / 2 + 14), Y(cy + 95 + 14));
            c.drawRoundRect(rect, 52 * s, 52 * s, ui.p);
        }
        ui.panel(c, cx - w / 2, cy - 95, cx + w / 2, cy + 95, 44, isDone ? 0xFFC8E6C9 : isOut ? 0xFFE0E0E0 : f > 0.5f ? 0xFFFFF8E1 : 0xFFFFFFFF);
        if (f > 0.5f && !isOut && !isDone) {
            ui.p.setStyle(Paint.Style.STROKE);
            ui.p.setStrokeWidth(8 * s);
            ui.p.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 152, 0));
            rect.set(X(cx - w / 2 - 4), Y(cy - 99), X(cx + w / 2 + 4), Y(cy + 99));
            c.drawRoundRect(rect, 48 * s, 48 * s, ui.p);
            ui.p.setStyle(Paint.Style.FILL);
        }
        drawItem(c, item, X(cx), Y(cy - 20), 104 * s);
        ui.center(c, Quiz.ITEM[item], cx, cy + 76, 34, isOut ? 0xFF9E9E9E : 0xFF6D4C41);
        if (isDone) ui.title(c, "✔", cx + 70, cy - 56, 60, 0xFF43A047);
        if (isOut) {
            ui.p.setColor(Color.argb(120, 235, 235, 235));
            rect.set(X(cx - w / 2), Y(cy - 95), X(cx + w / 2), Y(cy + 95));
            c.drawRoundRect(rect, 44 * s, 44 * s, ui.p);
        }
        c.restore();
    }

    /** 衣服图标：中心 (cx,cy) 屏幕像素，size 约等于宽度。统一的深色描边风格。 */
    private void drawItem(Canvas c, int item, float cx, float cy, float size) {
        if (pics.card(c, item, cx, cy, size * 1.2f)) return;   // 手绘衣物图标
        float k = size / 100f;
        c.save();
        c.translate(cx, cy);
        c.scale(k, k);
        paint.setStrokeJoin(Paint.Join.ROUND);
        switch (item) {
            case Quiz.UMBRELLA: {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(13);
                paint.setColor(Toon.OUTLINE);
                path.reset();
                path.moveTo(0, -8); path.lineTo(0, 38); path.quadTo(0, 52, -13, 48);
                c.drawPath(path, paint);
                paint.setStrokeWidth(6);
                paint.setColor(0xFF8D6E63);
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL_AND_STROKE);
                paint.setStrokeWidth(6);
                paint.setColor(Toon.OUTLINE);
                path.reset();
                path.moveTo(-46, 4); path.quadTo(-46, -44, 0, -46); path.quadTo(46, -44, 46, 4);
                path.quadTo(34, -8, 23, 4); path.quadTo(11, -8, 0, 4); path.quadTo(-11, -8, -23, 4); path.quadTo(-34, -8, -46, 4);
                path.close();
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFEF5350);
                c.drawPath(path, paint);
                paint.setColor(0xFFFFEE58);
                rect.set(-12, -46, 12, 4);
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(100, 255, 255, 255));
                rect.set(-34, -34, -20, -20);
                c.drawOval(rect, paint);
                break;
            }
            case Quiz.COAT: {
                outlineRect(c, -48, -26, -26, 28, 9, 0xFF3F51B5);
                outlineRect(c, 26, -26, 48, 28, 9, 0xFF3F51B5);
                outlineRect(c, -32, -38, 32, 44, 12, 0xFF3F51B5);
                paint.setColor(Toon.OUTLINE);
                rect.set(-2.5f, -30, 2.5f, 44);
                c.drawRect(rect, paint);
                paint.setColor(0xFFFFEB3B);
                c.drawCircle(0, -14, 3.5f, paint);
                c.drawCircle(0, 6, 3.5f, paint);
                c.drawCircle(0, 26, 3.5f, paint);
                outlineRect(c, -26, -46, 26, -28, 9, 0xFFFAFAFA);
                paint.setColor(0xFF5C6BC0);
                rect.set(-28, 24, -14, 34);
                c.drawRoundRect(rect, 4, 4, paint);
                break;
            }
            case Quiz.TSHIRT: {
                path.reset();
                path.moveTo(-30, -44); path.lineTo(-12, -48); path.quadTo(0, -36, 12, -48); path.lineTo(30, -44);
                path.lineTo(46, -22); path.lineTo(32, -12); path.lineTo(26, -20); path.lineTo(26, 14); path.lineTo(-26, 14);
                path.lineTo(-26, -20); path.lineTo(-32, -12); path.lineTo(-46, -22); path.close();
                fillOutline(c, 0xFFFFD54F);
                outlineRect(c, -26, 18, 26, 46, 7, 0xFF42A5F5);
                paint.setColor(Toon.OUTLINE);
                rect.set(-1.5f, 28, 1.5f, 46);
                c.drawRect(rect, paint);
                paint.setColor(Color.argb(110, 255, 255, 255));
                rect.set(-18, -36, -4, -30);
                c.drawRoundRect(rect, 3, 3, paint);
                break;
            }
            case Quiz.SUNHAT: {
                outlineOval(c, -50, 8, 50, 34, 0xFFFFB300);
                path.reset();
                path.moveTo(-28, 16); path.quadTo(-30, -34, 0, -36); path.quadTo(30, -34, 28, 16); path.close();
                fillOutline(c, 0xFFFFCA28);
                paint.setColor(0xFFE53935);
                rect.set(-29, -2, 29, 10);
                c.drawRect(rect, paint);
                paint.setColor(Color.argb(110, 255, 255, 255));
                rect.set(-16, -26, -4, -18);
                c.drawOval(rect, paint);
                break;
            }
            default: {   // 围巾 + 毛线帽
                path.reset();
                path.moveTo(-26, -6); path.quadTo(-28, -42, 0, -44); path.quadTo(28, -42, 26, -6); path.close();
                fillOutline(c, 0xFFE53935);
                outlineRect(c, -29, -12, 29, 2, 6, 0xFFEF9A9A);
                outlineOval(c, -9, -58, 9, -40, 0xFFFFFFFF);
                outlineRect(c, -40, 14, 40, 34, 10, 0xFF42A5F5);
                outlineRect(c, 14, 24, 36, 58, 7, 0xFF42A5F5);
                paint.setColor(0xFFFFFFFF);
                for (int i = 0; i < 3; i++) { rect.set(-30 + i * 22, 14, -24 + i * 22, 34); c.drawRect(rect, paint); }
                rect.set(14, 40, 36, 46);
                c.drawRect(rect, paint);
                break;
            }
        }
        c.restore();
    }

    private void fillOutline(Canvas c, int color) {
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(6.5f);
        paint.setColor(Toon.OUTLINE);
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawPath(path, paint);
    }

    private void outlineRect(Canvas c, float l, float t, float r, float b, float rad, int color) {
        rect.set(l, t, r, b);
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(6.5f);
        paint.setColor(Toon.OUTLINE);
        c.drawRoundRect(rect, rad, rad, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawRoundRect(rect, rad, rad, paint);
    }

    private void outlineOval(Canvas c, float l, float t, float r, float b, int color) {
        rect.set(l, t, r, b);
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(6.5f);
        paint.setColor(Toon.OUTLINE);
        c.drawOval(rect, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawOval(rect, paint);
    }
}
