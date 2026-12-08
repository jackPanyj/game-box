package com.jack.tvbody;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.KeyEvent;

/**
 * 认识身体：一个大大的小人，三种玩法
 * - 找一找：◀ ▶ ▲ ▼ 在小人身上移动，光圈停在哪儿就说出那个部位的名字；找到题目说的那个，按 OK。
 * - 连一连：左边是眼睛、耳朵这些器官，右边是用处，选一个器官再连到它的用处上。
 * - 爱护自己：选出对身体好的习惯（洗手、刷牙、早睡……），小人和健康条一起开心起来。
 * 答错只轻轻晃一下并给提示，连错两次会亮出正确答案。不涉及隐私部位。
 */
public class BodyGame extends Shell {
    private static final String[] LV_ICON = {"👀 👃", "👂 ✋", "👀 → 看", "👄 → 吃", "💦", "😁 💤", "🏆"};
    private static final String[] LV_NAME = {"点一点", "更多部位", "连一连", "连更多", "好习惯", "爱护自己", "大挑战"};
    private static final String[] B_ICON = {"👀 👃", "👂 → 听", "💦"};
    private static final String[] B_NAME = {"点一点", "有什么用", "好习惯"};

    private static final int PH_ASK = 0, PH_OK = 1, PH_WRONG = 2;
    private static final int[] CARD_COL = {0xFF4FC3F7, 0xFFFFB74D, 0xFF81C784, 0xFFBA68C8};

    private final Quiz quiz = new Quiz(random);
    private Quiz.Q q;
    private Quiz.Board board;
    private final Toon kid = new Toon();

    private int ph;
    private float phT, qT;
    private String prompt = "", sub = "";

    // 小人的位置（虚拟坐标）
    private float kidX = 800, kidFeet = 855, kidSize = 740;

    // 找一找
    private int spot, mask;
    private float ringShake = 9, hintT;

    // 选择题（用处 / 好习惯）
    private int sel;
    private final boolean[] out = new boolean[4];
    private final float[] cardFocus = new float[4], cardShake = new float[4];
    private float health, healthShown;

    // 连一连
    private int stage, lSel, rSel;
    private final boolean[] lDone = new boolean[6], rDone = new boolean[6];
    private float lineEnd, wrongLine = 9, lineFlash;
    private final float[] doneFlash = new float[6];
    private int lastLeft = -1, lastRight = -1;

    public BodyGame(Context context) {
        super(context, "body", "认识身体", 0xFFFF7BAC, 0xFFD81B60, LV_ICON, LV_NAME, B_ICON, B_NAME, 8, 5);
        kid.skin = 0xFFFFDDC1; kid.hair = 0xFF5D4037; kid.shirt = 0xFF64B5F6; kid.pants = 0xFF5C6BC0; kid.shoes = 0xFFFF8A65;
        kid.rebuild();
        kid.lookFront = true;
    }

    // ------------------------------------------------------------ 出题

    @Override
    int roundLen(int lv) { return Quiz.roundLen(lv, baby); }

    private int type() { return baby ? Quiz.B_TYPE[level] : Quiz.LV_TYPE[level]; }

    @Override
    void begin(int lv) {
        quiz.reset();
        health = 0; healthShown = 0;
        if (type() == Quiz.MATCH) {
            board = quiz.makeBoard(curRound, level == 2 ? Quiz.BASIC_U : Quiz.NU);
            for (int i = 0; i < 6; i++) { lDone[i] = false; rDone[i] = false; doneFlash[i] = 9; }
            newPair();
            q = null;
            say("先选左边，再连右边！", 2.6f);
            return;
        }
        board = null;
        newQuestion();
    }

    @Override
    void next() {
        if (board != null) newPair(); else newQuestion();
    }

    private void newQuestion() {
        q = quiz.make(level, baby);
        ph = PH_ASK; phT = 0; qT = 0; hintT = 0; sel = 0; ringShake = 9;
        for (int i = 0; i < 4; i++) { out[i] = false; cardShake[i] = 9; cardFocus[i] = i == 0 ? 1 : 0; }
        kid.pose = Toon.IDLE; kid.mood = Toon.MOOD_AUTO;
        sub = "";
        if (q.type == Quiz.FIND) {
            mask = q.easy ? Quiz.maskOf(Quiz.EASY) : (1 << Quiz.NP) - 1;
            int s;
            do s = rnd(0, Quiz.NS - 1); while ((mask >> Quiz.SPART[s] & 1) == 0 || Quiz.SPART[s] == q.part);
            spot = s;
            prompt = Quiz.PNAME[q.part];
            sub = "找一找";
            say("▲ ▼ ◀ ▶ 在身上找找看", 2.6f);
        } else if (q.type == Quiz.USEQ) {
            prompt = Quiz.UNAME[q.part] + "有什么用？";
            say("选一选！", 1.8f);
        } else {
            prompt = "哪个是好习惯？";
            sub = Quiz.H_CTX[q.ctx];
            say("想一想～", 1.8f);
        }
    }

    private void newPair() {
        stage = 0; phT = 0; qT = 0; hintT = 0; lineEnd = 0; ph = PH_ASK;
        kid.pose = Toon.IDLE; kid.mood = Toon.MOOD_AUTO;
        lSel = 0;
        while (lSel < board.n - 1 && lDone[lSel]) lSel++;
        rSel = 0;
        while (rSel < board.n - 1 && rDone[rSel]) rSel++;
    }

    // ------------------------------------------------------------ 输入

    @Override
    boolean playKey(int k, int repeat) {
        if (repeat > 0) return true;
        boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT, right = k == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean up = k == KeyEvent.KEYCODE_DPAD_UP, down = k == KeyEvent.KEYCODE_DPAD_DOWN;
        if (!(left || right || up || down || isOk(k))) return false;
        if (ph != PH_ASK) return true;
        if (board != null) return matchKey(k, left, right, up, down);
        if (q == null) return true;
        if (q.type == Quiz.FIND) {
            if (isOk(k)) { if (qT > 0.4f) pickSpot(); return true; }
            int dir = up ? 0 : right ? 1 : down ? 2 : 3;
            int n = Quiz.move(spot, dir, mask);
            if (n != spot) { spot = n; note(2 + (n % 6)); }
            return true;
        }
        // 选择题：▲▼ ◀▶ 都能换
        if (left || right || up || down) {
            int d = (left || up) ? -1 : 1, n = sel;
            for (int i = 0; i < q.nOpt; i++) {
                n += d;
                if (n < 0 || n >= q.nOpt) { n = sel; break; }
                if (!out[n]) break;
            }
            if (n != sel && !out[n]) { sel = n; note(3 + n); }
            return true;
        }
        if (qT > 0.5f && !out[sel]) pickOption(sel);
        return true;
    }

    private boolean matchKey(int k, boolean left, boolean right, boolean up, boolean down) {
        int n = board.n;
        if (stage == 0) {
            if (up || down) {
                int d = up ? -1 : 1, i = lSel;
                for (int t = 0; t < n; t++) {
                    i += d;
                    if (i < 0 || i >= n) { i = lSel; break; }
                    if (!lDone[i]) break;
                }
                if (i != lSel) { lSel = i; note(2 + i); }
                return true;
            }
            if (isOk(k) || right) {
                if (lDone[lSel] || qT < 0.35f) return true;
                stage = 1; lineEnd = 0; sound(Sfx.POP);
                return true;
            }
            return true;
        }
        if (up || down) {
            int d = up ? -1 : 1, i = rSel;
            for (int t = 0; t < n; t++) {
                i += d;
                if (i < 0 || i >= n) { i = rSel; break; }
                if (!rDone[i]) break;
            }
            if (i != rSel) { rSel = i; note(2 + i); }
            return true;
        }
        if (left) { stage = 0; sound(Sfx.CLICK); return true; }
        if (isOk(k) && !rDone[rSel]) {
            if (board.right[rSel] == board.left[lSel]) {
                rightMatch();
            } else {
                oops();
                sound(Sfx.OOPS);
                kid.mood = Toon.HMM; kid.poke();
                wrongLine = 0;
                ph = PH_WRONG; phT = 0;
                say("它不是" + Quiz.USE[board.right[rSel]] + "哦，再连连看～", 2.2f);
            }
        }
        return true;
    }

    private void rightMatch() {
        int u = board.left[lSel];
        lDone[lSel] = true; rDone[rSel] = true;
        doneFlash[lSel] = 0;
        lastLeft = lSel; lastRight = rSel;
        sound(Sfx.RIGHT);
        kid.pose = Toon.HAPPY; kid.land(1);
        ui.fx.burst(rowX(true) + 200, rowY(lSel), 0xFFFFEE58, 12);
        ui.fx.burst(rowX(false) - 230, rowY(rSel), 0xFFFFEE58, 12);
        qBusy = true;
        ph = PH_OK; phT = 0;
        say(Quiz.UFACT[u], 2.6f);
    }

    private void pickSpot() {
        if (Quiz.SPART[spot] == q.part) {
            sound(Sfx.RIGHT);
            kid.mood = Toon.JOY; kid.jump(1);
            ui.fx.burst(kidX + Quiz.SX[spot] * kidSize / 200, kidFeet + Quiz.SY[spot] * kidSize / 200, 0xFFFFEE58, 16);
            ui.fx.burst(kidX, kidFeet - 300, 0, 14, Ui.Fx.CONFETTI);
            qBusy = true;
            ph = PH_OK; phT = 0;
            say(Quiz.PFACT[q.part], 3f);
        } else {
            oops();
            sound(Sfx.OOPS);
            kid.mood = Toon.HMM; kid.poke();
            ringShake = 0;
            ph = PH_WRONG; phT = 0;
            say("这是" + Quiz.PNAME[Quiz.SPART[spot]] + "，再找找～", 2f);
        }
    }

    private void pickOption(int i) {
        boolean ok = i == q.ans;
        if (ok) {
            sound(Sfx.RIGHT);
            kid.pose = q.type == Quiz.HABIT ? Toon.HAPPY : Toon.IDLE;
            kid.mood = Toon.JOY; kid.jump(1);
            ui.fx.burst(optX(i), 780, 0xFFFFEE58, 16);
            ui.fx.burst(kidX, kidFeet - 260, 0, 14, Ui.Fx.CONFETTI);
            if (q.type == Quiz.HABIT) { health++; ui.fx.burst(kidX, kidFeet - 300, 0xFFFF6E8A, 8, Ui.Fx.HEART); }
            qBusy = true;
            ph = PH_OK; phT = 0;
            say(q.type == Quiz.HABIT ? Quiz.H_FACT[q.ctx] : Quiz.UFACT[q.part], 3f);
        } else {
            oops();
            sound(Sfx.OOPS);
            kid.mood = Toon.HMM; kid.poke();
            out[i] = true;
            cardShake[i] = 0;
            ph = PH_WRONG; phT = 0;
            say(q.type == Quiz.HABIT ? "这样对身体不好，换一个～" : "再想一想～", 2f);
        }
    }

    // ------------------------------------------------------------ 更新

    @Override
    void tick(float dt) {
        kid.update(dt);
        if (ringShake < 5) ringShake += dt;
        if (wrongLine < 5) wrongLine += dt;
        if (hintT > 0) hintT += dt;
        healthShown = approach(healthShown, health, 6, dt);
        for (int i = 0; i < 4; i++) {
            cardFocus[i] = approach(cardFocus[i], i == sel && ph == PH_ASK && q != null && board == null ? 1 : 0, 14, dt);
            if (cardShake[i] < 5) cardShake[i] += dt;
        }
        for (int i = 0; i < 6; i++) if (doneFlash[i] < 5) doneFlash[i] += dt;
        lineEnd = approach(lineEnd, stage == 1 ? 1 : 0, 12, dt);
        if (state != PLAY) return;
        qT += dt; phT += dt;
        if (ph == PH_WRONG) {
            if (phT > (board != null ? 0.7f : 0.8f)) {
                ph = PH_ASK; phT = 0;
                kid.mood = Toon.MOOD_AUTO;
                if (board != null) stage = 1;
                if (hinting()) { hintT = 0.001f; say("看看发光的那个！", 2.4f); }
            }
        } else if (ph == PH_OK && phT > (board != null ? 1.9f : 2.7f)) qDone();
    }

    // ------------------------------------------------------------ 画面

    private float kk() { return kidSize / 200f; }
    private float spotX(int i) { return kidX + Quiz.SX[i] * kk(); }
    private float spotY(int i) { return kidFeet + Quiz.SY[i] * kk(); }

    private void layout() {
        if (state == TITLE || (q == null && board == null)) { kidX = 800; kidFeet = 855; kidSize = 740; return; }
        if (board != null) { kidX = 1420; kidFeet = 835; kidSize = 400; return; }
        switch (q.type) {
            case Quiz.FIND: kidX = 800; kidFeet = 855; kidSize = 740; break;
            case Quiz.USEQ: kidX = 480; kidFeet = 760; kidSize = 620; break;
            default: kidX = 330; kidFeet = 745; kidSize = 500; break;
        }
    }

    private void background(Canvas c) {
        ui.sky(c, 0xFFFFE3EF, 0xFFFFF8E8);
        for (int i = 0; i < 6; i++) {
            float x = 160 + i * 300 + 40 * (float) Math.sin(time * 0.3f + i);
            float y = 200 + (i % 3) * 230 + 20 * (float) Math.sin(time * 0.4f + i * 2);
            ui.p.setColor(Color.argb(40, 255, 255, 255));
            c.drawCircle(X(x), Y(y), (80 + (i % 2) * 40) * s, ui.p);
        }
        ui.p.setColor(Color.argb(36, 255, 112, 160));
        rect.set(X(kidX - kidSize * 0.42f), Y(kidFeet - 26), X(kidX + kidSize * 0.42f), Y(kidFeet + 28));
        c.drawOval(rect, ui.p);
    }

    private void drawKid(Canvas c) {
        float feet = kidFeet;
        kid.draw(c, X(kidX), Y(feet), kidSize * s);
        // 鼻子：小人没有画鼻子，这里补一个（位置按小人的比例）
        float k = kk() * s;
        float nx = X(kidX), ny = Y(feet) - 138.5f * k;
        paint.setColor(Toon.OUTLINE);
        c.drawCircle(nx, ny, 5.6f * k, paint);
        paint.setColor(0xFFF2A488);
        c.drawCircle(nx, ny, 4.1f * k, paint);
        paint.setColor(Color.argb(150, 255, 255, 255));
        c.drawCircle(nx - 1.3f * k, ny - 1.4f * k, 1.2f * k, paint);
    }

    @Override
    void drawScene(Canvas c) {
        layout();
        background(c);
        if (state == TITLE || (q == null && board == null)) {
            drawKid(c);
            return;
        }
        if (board != null) { drawMatch(c); return; }
        drawKid(c);
        switch (q.type) {
            case Quiz.FIND: drawFind(c); break;
            case Quiz.USEQ: drawUse(c); break;
            default: drawHabit(c); break;
        }
    }

    private void panelText(Canvas c, float l, float t, float r, float b, String top, String big, float bigSize) {
        float pk = easeOutBack(clamp01(qT / 0.4f));
        float cx = (l + r) / 2, cy = (t + b) / 2;
        c.save();
        c.scale(pk, pk, X(cx), Y(cy));
        ui.panel(c, l, t, r, b, 44, Color.WHITE);
        if (top != null && top.length() > 0) {
            ui.center(c, top, cx, t + 46, 36, 0xFF8D6E63);
            ui.center(c, big, cx, b - 32, bigSize, 0xFFD81B60);
        } else {
            ui.center(c, big, cx, cy + bigSize * 0.34f, bigSize, 0xFFD81B60);
        }
        c.restore();
    }

    private void ring(Canvas c, int i, int color, float pulse, float shake) {
        float x = spotX(i) + shake, y = spotY(i), r = Quiz.SR[i] * kk() + 10 + pulse * 6;
        ui.p.setStyle(Paint.Style.STROKE);
        ui.p.setStrokeWidth(15 * s);
        ui.p.setColor(Color.argb(210, 255, 255, 255));
        c.drawCircle(X(x), Y(y), r * s, ui.p);
        ui.p.setStrokeWidth(8 * s);
        ui.p.setColor(color);
        c.drawCircle(X(x), Y(y), r * s, ui.p);
        ui.p.setStyle(Paint.Style.FILL);
    }

    // ---------- 找一找

    private void drawFind(Canvas c) {
        panelText(c, 1130, 100, 1560, 300, sub, prompt, prompt.length() > 2 ? 84 : 96);
        // 所有能选的位置：小圆点
        for (int i = 0; i < Quiz.NS; i++) {
            if ((mask >> Quiz.SPART[i] & 1) == 0 || i == spot) continue;
            ui.p.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(X(spotX(i)), Y(spotY(i)), 8 * s, ui.p);
            ui.p.setColor(Color.argb(120, 255, 112, 160));
            c.drawCircle(X(spotX(i)), Y(spotY(i)), 4.5f * s, ui.p);
        }
        boolean showHint = hintT > 0 && ph == PH_ASK;
        if (showHint) {
            float g = 0.5f + 0.5f * (float) Math.sin(hintT * 8);
            for (int i = 0; i < Quiz.NS; i++) if (Quiz.SPART[i] == q.part) ring(c, i, Color.argb((int) (120 + 135 * g), 255, 214, 0), g, 0);
        }
        boolean right = ph == PH_OK && Quiz.SPART[spot] == q.part;
        float shake = ringShake < 0.6f ? (float) Math.sin(ringShake * 36) * 9 * (1 - ringShake / 0.6f) : 0;
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 7);
        if (right) {
            for (int i = 0; i < Quiz.NS; i++) if (Quiz.SPART[i] == q.part) ring(c, i, 0xFF43A047, pulse, 0);
        } else {
            ring(c, spot, 0xFFFF9800, pulse, shake);
        }
        // 名字牌：圈在哪儿就说哪儿
        int shownPart = Quiz.SPART[spot];
        String name = Quiz.PNAME[shownPart];
        float sx = spotX(spot), sy = spotY(spot);
        boolean onLeft = Quiz.SX[spot] >= 0 ? false : true;
        float lx = sx + (onLeft ? -1 : 1) * (Quiz.SR[spot] * kk() + 140);
        if (Quiz.SX[spot] == 0) lx = sx + 250;
        lx = Math.max(130, Math.min(1470, lx));
        text.setTextSize(52 * s);
        float tw = text.measureText(name) / s + 70;
        ui.panel(c, lx - tw / 2, sy - 40, lx + tw / 2, sy + 40, 40, right ? 0xFFC8E6C9 : 0xFFFFF3E0);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(0xFF6D4C41);
        Emo.text(c, name, X(lx), Y(sy + 17), text);
        drawSay(c, 300, 720, 20);
        ui.center(c, "▲ ▼ ◀ ▶ 移动　OK 就是它", 800, 888, 30, 0xFF8D6E63);
    }

    // ---------- 它有什么用

    private float optX(int i) { return 1100; }
    private float optY(int i) { return q.nOpt == 2 ? 430 + i * 170 : 380 + i * 150; }

    private void drawUse(Canvas c) {
        panelText(c, 660, 112, 1560, 262, null, prompt, 76);
        // 圈出这个器官
        int part = Quiz.partOfUse(q.part);
        if (part < 0) part = Quiz.MOUTH;   // 牙齿、舌头都在嘴巴里
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 7);
        for (int i = 0; i < Quiz.NS; i++) if (Quiz.SPART[i] == part) ring(c, i, ph == PH_OK ? 0xFF43A047 : 0xFFFF9800, pulse, 0);
        for (int i = 0; i < q.nOpt; i++) drawOption(c, i, 1100, optY(i), 640, 120, false);
        drawCaption(c, 1100, 836);
        ui.center(c, "▲ ▼ 选　OK 确定", 1100, 888, 28, 0xFF8D6E63);
    }

    private void drawOption(Canvas c, int i, float cx, float cy, float w, float h, boolean habit) {
        float f = cardFocus[i];
        boolean right = ph == PH_OK && i == q.ans;
        boolean hint = hintT > 0 && ph == PH_ASK && i == q.ans;
        float in = easeOutBack(clamp01((qT - 0.08f - i * 0.08f) / 0.4f));
        if (in <= 0.01f) return;
        float k = (1 + 0.06f * easeOutBack(f)) * in;
        float rot = cardShake[i] < 0.6f ? (float) Math.sin(cardShake[i] * 34) * 5 * (1 - cardShake[i] / 0.6f) : 0;
        float hop = hint ? -Math.abs((float) Math.sin(hintT * 6)) * 12 : right ? -Math.abs((float) Math.sin(phT * 6)) * 18 * (float) Math.exp(-phT) : 0;
        c.save();
        c.translate(0, hop * s);
        c.scale(k, k, X(cx), Y(cy));
        c.rotate(rot, X(cx), Y(cy));
        if (right || hint) {
            float g = 0.5f + 0.5f * (float) Math.sin(time * 7);
            ui.p.setColor(Color.argb((int) (110 + 90 * g), 255, 241, 118));
            rect.set(X(cx - w / 2 - 14), Y(cy - h / 2 - 14), X(cx + w / 2 + 14), Y(cy + h / 2 + 14));
            c.drawRoundRect(rect, 52 * s, 52 * s, ui.p);
        }
        int col = right ? 0xFFFFE082 : out[i] ? 0xFFE0E0E0 : f > 0.5f ? 0xFFFFF8E1 : 0xFFFFFFFF;
        ui.panel(c, cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, 44, col);
        if (f > 0.5f && !out[i]) {
            ui.p.setStyle(Paint.Style.STROKE);
            ui.p.setStrokeWidth(8 * s);
            ui.p.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 152, 0));
            rect.set(X(cx - w / 2 - 4), Y(cy - h / 2 - 4), X(cx + w / 2 + 4), Y(cy + h / 2 + 4));
            c.drawRoundRect(rect, 48 * s, 48 * s, ui.p);
            ui.p.setStyle(Paint.Style.FILL);
        }
        int dim = out[i] ? 0xFF9E9E9E : 0xFF6D4C41;
        if (habit) {
            int v = q.opt[i], hh = v / 2;
            String emoji = (v & 1) == 0 ? Quiz.H_GOOD_EMOJI[hh] : Quiz.H_BAD_EMOJI[hh];
            String txt = (v & 1) == 0 ? Quiz.H_GOOD[hh] : Quiz.H_BAD[hh];
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            text.setTextSize(96 * s);
            Emo.text(c, emoji, X(cx), Y(cy - 14), text);
            ui.center(c, txt, cx, cy + h / 2 - 30, txt.length() > 5 ? 36 : 42, dim);
        } else {
            int u = q.opt[i];
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            text.setTextSize(64 * s);
            Emo.text(c, Quiz.UEMOJI[u], X(cx - w / 2 + 86), Y(cy + 22), text);
            ui.center(c, Quiz.USE[u], cx + 40, cy + 20, 56, dim);
        }
        if (out[i]) {
            ui.p.setColor(Color.argb(120, 235, 235, 235));
            rect.set(X(cx - w / 2), Y(cy - h / 2), X(cx + w / 2), Y(cy + h / 2));
            c.drawRoundRect(rect, 44 * s, 44 * s, ui.p);
        }
        c.restore();
    }

    // ---------- 好习惯

    private void drawHabit(Canvas c) {
        panelText(c, 640, 112, 1500, 282, sub, prompt, 80);
        // 健康条
        ui.panel(c, 40, 172, 400, 218, 23, Color.WHITE);
        float fill = curRound > 0 ? clamp01(healthShown / curRound) : 0;
        ui.p.setColor(0xFFFFCDD2);
        rect.set(X(100), Y(184), X(388), Y(206));
        c.drawRoundRect(rect, 11 * s, 11 * s, ui.p);
        if (fill > 0.01f) {
            ui.p.setColor(0xFFFF5C8A);
            rect.set(X(100), Y(184), X(100 + 288 * fill), Y(206));
            c.drawRoundRect(rect, 11 * s, 11 * s, ui.p);
        }
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(Color.WHITE);
        text.setTextSize(34 * s);
        Emo.text(c, "💗", X(70), Y(205), text);
        for (int i = 0; i < q.nOpt; i++) drawOption(c, i, 960 + (i - (q.nOpt - 1) / 2f) * 330, 780, 300, 200, true);
        drawCaption(c, 960, 636);
    }

    // ---------- 连一连

    private float rowX(boolean leftSide) { return leftSide ? 300 : 900; }

    private float rowY(int i) {
        int n = board.n;
        return n <= 3 ? 370 + i * 170 : 282 + i * 120;
    }

    private void drawMatch(Canvas c) {
        drawKid(c);
        panelText(c, 120, 98, 1080, 206, null, "连一连：它有什么用？", 60);
        int n = board.n;
        float h = n <= 3 ? 130 : 104;
        // 已经连好的线
        for (int i = 0; i < n; i++) {
            if (!lDone[i]) continue;
            int ri = -1;
            for (int j = 0; j < n; j++) if (board.right[j] == board.left[i]) ri = j;
            float fl = doneFlash[i] < 0.6f ? 1 + 0.4f * (float) Math.sin(Math.PI * doneFlash[i] / 0.6f) : 1;
            line(c, rowX(true) + 200, rowY(i), rowX(false) - 230, rowY(ri), 0xFF66BB6A, 12 * fl);
        }
        // 正在连的线
        if (ph != PH_OK && (stage == 1 || lineEnd > 0.02f)) {
            float x0 = rowX(true) + 200, y0 = rowY(lSel);
            float tx = rowX(false) - 230, ty = rowY(rSel);
            float wob = wrongLine < 0.6f ? (float) Math.sin(wrongLine * 38) * 14 * (1 - wrongLine / 0.6f) : 0;
            float ex = x0 + (tx - x0) * easeOutCubic(lineEnd), ey = y0 + (ty - y0) * easeOutCubic(lineEnd) + wob;
            line(c, x0, y0, ex, ey, 0xFFFF9800, 12);
        }
        boolean hint = hintT > 0 && ph == PH_ASK && stage == 1;
        for (int i = 0; i < n; i++) {
            matchCard(c, true, i, h);
            matchCard(c, false, i, h);
            if (hint && board.right[i] == board.left[lSel]) {
                float g = 0.5f + 0.5f * (float) Math.sin(hintT * 8);
                ui.p.setStyle(Paint.Style.STROKE);
                ui.p.setStrokeWidth(9 * s);
                ui.p.setColor(Color.argb((int) (140 + 115 * g), 255, 214, 0));
                rect.set(X(rowX(false) - 232), Y(rowY(i) - h / 2 - 8), X(rowX(false) + 232), Y(rowY(i) + h / 2 + 8));
                c.drawRoundRect(rect, 50 * s, 50 * s, ui.p);
                ui.p.setStyle(Paint.Style.FILL);
            }
        }
        drawCaption(c, 800, 852);
        ui.center(c, stage == 0 ? "▲ ▼ 选器官　OK 开始连" : "▲ ▼ 选用处　OK 连上　◀ 重选", 800, 896, 22, 0xFF8D6E63);
    }

    private void line(Canvas c, float x0, float y0, float x1, float y1, int color, float w) {
        ui.stroke.setStrokeWidth((w + 8) * s);
        ui.stroke.setColor(Toon.OUTLINE);
        c.drawLine(X(x0), Y(y0), X(x1), Y(y1), ui.stroke);
        ui.stroke.setStrokeWidth(w * s);
        ui.stroke.setColor(color);
        c.drawLine(X(x0), Y(y0), X(x1), Y(y1), ui.stroke);
        ui.p.setColor(Toon.OUTLINE);
        c.drawCircle(X(x0), Y(y0), (w * 0.9f + 4) * s, ui.p);
        c.drawCircle(X(x1), Y(y1), (w * 0.9f + 4) * s, ui.p);
        ui.p.setColor(color);
        c.drawCircle(X(x0), Y(y0), w * 0.8f * s, ui.p);
        c.drawCircle(X(x1), Y(y1), w * 0.8f * s, ui.p);
    }

    private void matchCard(Canvas c, boolean leftSide, int i, float h) {
        float cx = rowX(leftSide), cy = rowY(i);
        float w = leftSide ? 400 : 460;
        boolean done = leftSide ? lDone[i] : rDone[i];
        boolean focus = ph == PH_ASK || ph == PH_WRONG ? (leftSide ? (stage == 0 ? i == lSel : i == lSel) : (stage == 1 && i == rSel)) : false;
        boolean locked = leftSide && stage == 1 && i == lSel && !done;
        float in = easeOutBack(clamp01((qT - 0.05f - i * 0.07f - (leftSide ? 0 : 0.1f)) / 0.4f));
        if (board != null && in <= 0.01f && qIndex == 0) return;
        float k = 1 + (focus && !done ? 0.06f : 0);
        float shake = (!leftSide && wrongLine < 0.6f && i == rSel) ? (float) Math.sin(wrongLine * 38) * 8 * (1 - wrongLine / 0.6f) : 0;
        c.save();
        c.translate(shake * s, 0);
        c.scale(k, k, X(cx), Y(cy));
        int col = done ? 0xFFC8E6C9 : locked ? 0xFFFFE0B2 : focus ? 0xFFFFF8E1 : 0xFFFFFFFF;
        ui.panel(c, cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, 40, col);
        if (focus && !done) {
            ui.p.setStyle(Paint.Style.STROKE);
            ui.p.setStrokeWidth(8 * s);
            ui.p.setColor(Color.argb((int) (200 + 55 * Math.sin(time * 6)), 255, 152, 0));
            rect.set(X(cx - w / 2 - 4), Y(cy - h / 2 - 4), X(cx + w / 2 + 4), Y(cy + h / 2 + 4));
            c.drawRoundRect(rect, 44 * s, 44 * s, ui.p);
            ui.p.setStyle(Paint.Style.FILL);
        }
        text.setTextAlign(Paint.Align.CENTER);
        if (leftSide) {
            int u = board.left[i];
            text.setColor(Color.WHITE);
            text.setTextSize(62 * s);
            Emo.text(c, Quiz.UEMOJI[u], X(cx - w / 2 + 76), Y(cy + 22), text);
            ui.center(c, Quiz.UNAME[u], cx + 40, cy + 22, 60, 0xFF6D4C41);
        } else {
            ui.center(c, Quiz.USE[board.right[i]], cx, cy + 20, 58, 0xFF6D4C41);
        }
        if (done) ui.title(c, "✔", cx + w / 2 - 44, cy - h / 2 + 34, 54, 0xFF43A047);
        c.restore();
    }
}
