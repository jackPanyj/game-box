package com.jack.tvvehicle;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.KeyEvent;

/**
 * 交通工具：三种玩法
 * - 分一分：开着调度车（◀ ▶ 按住开，松开慢慢停），车上载着一辆交通工具，开到陆地 / 天空 / 水上，OK 放下。
 * - 找一找：看名字，在几张图里选出对的那辆。
 * - 谁来帮忙：遇到情况（着火了、有人生病了……），选对的车开过来帮忙。
 * 答错只轻轻摇一摇，连错两次会亮出提示；答对会说出它的用处。
 */
public class VehicleGame extends Shell {
    private static final String[] LV_ICON = {"🚌", "🚚", "🚒", "🚓 🔍", "✈ ⛵", "🚑 🆘", "🏆"};
    private static final String[] LV_NAME = {"找一找", "分一分", "谁来帮忙", "全找一找", "全分一分", "帮忙大全", "大挑战"};
    private static final String[] B_ICON = {"🚌", "🚚", "🚒"};
    private static final String[] B_NAME = {"找一找", "分一分", "谁来帮忙"};
    private static final String[] PRAISE = {"真棒！", "答对啦！", "好厉害！", "就是它！", "太聪明了！"};
    private static final String[] TRY = {"换一个试试～", "再想一想～", "差一点点！"};

    private static final int PH_ASK = 0, PH_MOVE = 1, PH_BACK = 2, PH_OK = 3;
    private static final float GROUND = 872, TRUCK_MIN = 195, TRUCK_MAX = 1405, TS = 1.2f;
    private static final float[] ZX = {267, 800, 1333};
    private static final float[] TX = {267, 800, 1333}, TY = {598, 345, 588};
    private static final int[] ZCOL = {0xFF66BB6A, 0xFF42A5F5, 0xFF26C6DA};
    private static final String[] ZLABEL = {"🚗 陆地", "✈ 天空", "⚓ 水上"};
    private static final float HELP_GY = 575, HELP_VX = 1110;

    private final Veh veh = new Veh();
    private final Quiz quiz = new Quiz(random);
    private final Toon driver = new Toon();
    private final Toon person = new Toon();
    private final Pics pics;
    // 插画模式下小司机 / 小姑娘是图片：自己做一个和 Toon 一样的挤压回弹弹簧
    private float dSq, dSqV, pSq, pSqV;
    private Quiz.Q q;

    private int ph;
    private float phT, qT;
    private String prompt = "", nameLabel = "";

    // 分一分
    private float truckX = 800, truckV, wheelT, face = 1;
    private boolean heldL, heldR;
    private int zoneSel = 1, dropZone;
    private float dropFromX, dropFromY;
    private final float[] zoneGlow = new float[3];
    private float hintT;

    // 找一找 / 谁来帮忙
    private int sel, pick;
    private final boolean[] out = new boolean[4];
    private final float[] cardFocus = new float[4], cardShake = new float[4];
    private float arriveSpin;
    private int arriveId = -1;
    private boolean solved;

    public VehicleGame(Context context) {
        super(context, "vehicle", "交通工具", 0xFFFF9800, 0xFFEF6C00, LV_ICON, LV_NAME, B_ICON, B_NAME, 8, 5);
        driver.skin = 0xFFFFDDC1; driver.hair = 0xFF5D4037; driver.shirt = 0xFFFFCA28; driver.pants = 0xFF3F51B5;
        driver.hat = Toon.HAT_CAP; driver.hatColor = 0xFFE53935; driver.rebuild(); driver.lookFront = true;
        person.skin = 0xFFFFE0CC; person.hair = 0xFF3E2723; person.shirt = 0xFFFF7FAA; person.pants = 0xFF8E6CEF;
        person.hairStyle = Toon.HAIR_PIGTAIL; person.skirt = true; person.rebuild(); person.lookFront = true;
        person.pose = Toon.WAVE;
        pics = new Pics(context);
        veh.pics = pics;
    }

    // ------------------------------------------------------------ 出题

    @Override
    void begin(int lv) {
        quiz.reset();
        truckX = 800 + 50 * TS; truckV = 0; zoneSel = 1; face = 1;
        say("开始啦！", 1.5f);
        newQuestion();
    }

    @Override
    void next() { newQuestion(); }

    private void newQuestion() {
        q = quiz.make(level, baby);
        ph = PH_ASK; phT = 0; qT = 0; hintT = 0;
        solved = false; arriveId = -1; sel = 0;
        for (int i = 0; i < 4; i++) { out[i] = false; cardShake[i] = 9; cardFocus[i] = i == 0 ? 1 : 0; }
        driver.pose = Toon.IDLE;
        person.pose = Toon.WAVE;
        if (q.type == Quiz.SORT) {
            nameLabel = Quiz.VNAME[q.id];
            say("送它去哪里？", 2f);
        } else if (q.type == Quiz.FIND) {
            prompt = "找一找：" + Quiz.VNAME[q.id];
            say("看看哪个是" + Quiz.VNAME[q.id], 2.2f);
        } else {
            prompt = Quiz.STEXT[q.id];
            say("谁来帮忙呢？", 2f);
        }
    }

    private int zoneOf(float x) { return x < 533 ? 0 : x < 1067 ? 1 : 2; }

    private float bedX() { return truckX - face * 50 * TS; }
    private float bedY() { return GROUND - (66 + 62 * 0.95f) * TS; }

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
        if (q.type == Quiz.SORT) {
            if (left || right) {
                if (baby) {
                    if (repeat == 0 && ph == PH_ASK) {
                        int nz = Math.max(0, Math.min(2, zoneSel + (left ? -1 : 1)));
                        if (nz != zoneSel) { zoneSel = nz; note(2 + nz * 2); }
                    }
                } else if (left) { heldL = true; heldR = false; }
                else { heldR = true; heldL = false; }
                return true;
            }
            if (isOk(k)) {
                if (repeat == 0 && ph == PH_ASK && qT > 0.5f) dropNow();
                return true;
            }
            return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
        }
        if (repeat > 0) return true;
        if (ph != PH_ASK) return true;
        if (left || right) {
            int d = left ? -1 : 1, n = sel;
            for (int i = 0; i < q.nOpt; i++) {
                n += d;
                if (n < 0 || n >= q.nOpt) { n = sel; break; }
                if (!out[n]) break;
            }
            if (n != sel && !out[n]) { sel = n; note(3 + n); }
            return true;
        }
        if (isOk(k)) {
            if (qT > 0.5f && !out[sel]) choose(sel);
            return true;
        }
        return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
    }

    private void dropNow() {
        dropZone = zoneOf(bedX());
        dropFromX = bedX(); dropFromY = bedY();
        ph = PH_MOVE; phT = 0;
        sound(Sfx.WHOOSH);
    }

    private void choose(int i) {
        pick = i;
        if (q.type == Quiz.FIND) {
            if (i == q.ans) rightFind(); else wrongPick(i);
        } else {
            arriveId = q.opt[i];
            ph = PH_MOVE; phT = 0; arriveSpin = 0;
            sound(Sfx.WHOOSH);
        }
    }

    // ------------------------------------------------------------ 结果

    private void cheer(float x, float y) {
        sound(Sfx.RIGHT);
        driver.pose = Toon.HAPPY; driver.jump(1);
        person.pose = Toon.HAPPY;
        dSqV -= 7; pSqV -= 5;
        ui.fx.burst(x, y, 0xFFFFEE58, 16);
        ui.fx.burst(x, y, 0, 14, Ui.Fx.CONFETTI);
        qBusy = true;
        ph = PH_OK; phT = 0;
    }

    private void wrongSoft() {
        oops();
        sound(Sfx.OOPS);
        driver.pose = Toon.THINK; driver.poke();
        dSqV += 4;
    }

    private void rightFind() {
        cheer(cardX(sel), 560);
        say(Quiz.VUSE[q.id], 3f);
    }

    private void wrongPick(int i) {
        wrongSoft();
        out[i] = true;
        cardShake[i] = 0;
        ph = PH_BACK; phT = 0;
        say(TRY[random.nextInt(TRY.length)], 1.8f);
    }

    private void afterBack() {
        ph = PH_ASK; phT = 0;
        driver.pose = Toon.IDLE;
        if (q.type != Quiz.SORT) {
            int n = sel;
            for (int i = 0; i < q.nOpt; i++) if (!out[i]) { n = i; break; }
            for (int i = sel; i < q.nOpt; i++) if (!out[i]) { n = i; break; }
            sel = n;
        }
        if (hinting()) {
            hintT = 0.001f;
            if (q.type == Quiz.SORT) say("提示：它要去「" + Quiz.DOMNAME[q.ans] + "」", 2.6f);
            else say("看看发光的这个！", 2.6f);
        }
    }

    // ------------------------------------------------------------ 更新

    @Override
    void tick(float dt) {
        driver.update(dt);
        person.update(dt);
        float sdt = Math.min(dt, 0.05f);
        dSqV += (-380 * dSq - 15 * dSqV) * sdt; dSq += dSqV * sdt;
        pSqV += (-380 * pSq - 15 * pSqV) * sdt; pSq += pSqV * sdt;
        if (hintT > 0) hintT += dt;
        if (q == null) return;
        boolean play = state == PLAY;
        if (play) { qT += dt; phT += dt; }
        // 调度车：只有分一分里开
        if (q.type == Quiz.SORT) {
            float prev = truckX;
            if (baby) {
                float goal = ZX[zoneSel] + 50 * TS;   // 货物正好停在这一区的中间
                truckX = approach(truckX, goal, 4.5f, dt);
                if (Math.abs(truckX - goal) < 0.5f) truckX = goal;
                face = 1;
            } else if (play) {
                float tv = ph == PH_ASK ? ((heldR ? 1 : 0) - (heldL ? 1 : 0)) * 720 : 0;
                truckV = approach(truckV, tv, 6.5f, dt);
                if (Math.abs(truckV) < 2) truckV = 0;
                truckX += truckV * dt;
                if (truckX < TRUCK_MIN) { truckX = TRUCK_MIN; truckV = 0; }
                if (truckX > TRUCK_MAX) { truckX = TRUCK_MAX; truckV = 0; }
                if (truckV > 25) face = 1; else if (truckV < -25) face = -1;
            }
            wheelT += Math.abs(truckX - prev) / 192f;
            int z = zoneOf(bedX());
            for (int i = 0; i < 3; i++) zoneGlow[i] = approach(zoneGlow[i], i == z && ph == PH_ASK ? 1 : 0, 10, dt);
            if (play && qT < 0.5f && qT + dt >= 0.5f) sound(Sfx.POP);
        }
        for (int i = 0; i < 4; i++) {
            cardFocus[i] = approach(cardFocus[i], i == sel && ph == PH_ASK ? 1 : 0, 14, dt);
            if (cardShake[i] < 5) cardShake[i] += dt;
        }
        if (!play) return;
        if (ph == PH_MOVE) {
            if (q.type == Quiz.SORT) {
                if (phT >= 0.85f) {
                    float x = TX[dropZone], y = TY[dropZone];
                    if (dropZone == q.ans) {
                        cheer(x, y);
                        say(Quiz.VUSE[q.id], 3f);
                    } else {
                        wrongSoft();
                        ph = PH_BACK; phT = 0;
                        say(TRY[random.nextInt(TRY.length)], 1.8f);
                    }
                }
            } else if (phT >= 1.1f) {
                arriveSpin = 0;
                if (pick == q.ans) {
                    solved = true;
                    cheer(HELP_VX, HELP_GY - 90);
                    ui.fx.burst(640, 380, 0xFFFF8A80, 8, Ui.Fx.HEART);
                    say(Quiz.VUSE[q.opt[q.ans]], 3f);
                } else {
                    wrongSoft();
                    out[pick] = true;
                    cardShake[pick] = 0;
                    ph = PH_BACK; phT = 0;
                    say(TRY[random.nextInt(TRY.length)], 1.8f);
                }
            }
        } else if (ph == PH_BACK) {
            float dur = q.type == Quiz.SORT ? 1.3f : q.type == Quiz.HELP ? 1.3f : 0.65f;
            if (phT >= dur) afterBack();
        } else if (ph == PH_OK) {
            if (phT > (q.type == Quiz.FIND ? 2.5f : 2.7f)) qDone();
        }
    }

    // ------------------------------------------------------------ 画面

    private void landscape(Canvas c, int top, int bottom, int hill1, int hill2, int ground) {
        if (pics.fill(c, "meadow.jpg", X(0), Y(0), X(W), Y(H))) return;
        ui.sky(c, top, bottom);
        ui.cloud(c, 240 + 30 * (float) Math.sin(time * 0.2f), 190, 230, 210);
        ui.cloud(c, 1240 - 40 * (float) Math.sin(time * 0.16f), 150, 190, 190);
        ui.cloud(c, 760, 300, 150, 140);
        paint.setColor(hill1);
        path.reset();
        path.moveTo(X(0), Y(900));
        for (float x = 0; x <= W; x += 25) path.lineTo(X(x), Y(640 - 55 * (float) Math.sin(x / 260 + 0.8f)));
        path.lineTo(X(W), Y(900)); path.close();
        c.drawPath(path, paint);
        paint.setColor(hill2);
        path.reset();
        path.moveTo(X(0), Y(900));
        for (float x = 0; x <= W; x += 25) path.lineTo(X(x), Y(720 - 35 * (float) Math.sin(x / 190 + 2f)));
        path.lineTo(X(W), Y(900)); path.close();
        c.drawPath(path, paint);
        paint.setColor(ground);
        rect.set(X(-100), Y(HELP_GY), X(1700), Y(1000));
        c.drawRect(rect, paint);
    }

    @Override
    void drawScene(Canvas c) {
        if (q == null || state == TITLE) {
            landscape(c, 0xFF8ED8FF, 0xFFE4F6FF, 0xFFA5D6A7, 0xFF81C784, 0xFF9CCC65);
            float bx = 800 + (float) Math.sin(time * 0.7f) * 120;
            veh.draw(c, Quiz.BUS, X(bx), Y(500), 300 * s, time * 3);
            veh.draw(c, Quiz.PLANE, X(1180 - bx * 0.2f), Y(300 + (float) Math.sin(time) * 20), 200 * s, time);
            veh.draw(c, Quiz.SAILBOAT, X(300), Y(600 + (float) Math.sin(time * 1.6f) * 6), 220 * s, time);
            return;
        }
        if (q.type == Quiz.SORT) drawSort(c);
        else if (q.type == Quiz.FIND) drawFind(c);
        else drawHelp(c);
    }

    // ---------- 分一分

    private boolean sortPainted;   // 这一帧分一分用的是插画背景
    private boolean helpSeaPainted;   // 这一帧谁来帮忙用的是插画海边

    private void drawSort(Canvas c) {
        boolean painted = pics.fill(c, "sort.jpg", X(0), Y(0), X(W), Y(H));
        sortPainted = painted;
        if (!painted) sortScenery(c);
        drawZones(c);
        if (!painted) sortRoad(c);
        // 放下的车
        if (ph != PH_ASK) drawDropped(c);
        // 调度车
        drawTruck(c);
        drawCaption(c, 800, 300);
    }

    /** 代码画的分一分场景：天空、陆地小镇、机场、海和灯塔。 */
    private void sortScenery(Canvas c) {
        ui.sky(c, 0xFF7FD0FF, 0xFFE8F7FF);
        ui.cloud(c, 250 + 30 * (float) Math.sin(time * 0.2f), 250, 220, 200);
        ui.cloud(c, 800 + 50 * (float) Math.sin(time * 0.15f), 240, 190, 180);
        ui.cloud(c, 1300 - 40 * (float) Math.sin(time * 0.18f), 220, 200, 190);
        // 陆地：山、路、房子
        paint.setColor(0xFFA5D6A7);
        path.reset();
        path.moveTo(X(0), Y(780));
        for (float x = 0; x <= 540; x += 20) path.lineTo(X(x), Y(600 - 60 * (float) Math.sin(x / 150 + 0.5f)));
        path.lineTo(X(540), Y(780)); path.close();
        c.drawPath(path, paint);
        paint.setColor(0xFF81C784);
        rect.set(X(0), Y(640), X(533), Y(790));
        c.drawRect(rect, paint);
        paint.setColor(0xFF78909C);
        rect.set(X(0), Y(650), X(533), Y(712));
        c.drawRect(rect, paint);
        paint.setColor(0xFFECEFF1);
        for (int i = 0; i < 5; i++) { rect.set(X(20 + i * 108), Y(678), X(70 + i * 108), Y(686)); c.drawRect(rect, paint); }
        house(c, 70, 640, 0xFFFFAB91, 0xFFD84315);
        house(c, 215, 640, 0xFFFFF59D, 0xFFEF5350);
        house(c, 440, 640, 0xFFB39DDB, 0xFF5E35B1);
        tree(c, 335, 646);
        // 天空：太阳、机场
        paint.setColor(Color.argb(90, 255, 213, 79));
        c.drawCircle(X(800), Y(230), (86 + 6 * (float) Math.sin(time * 1.5f)) * s, paint);
        paint.setColor(0xFFFFD54F);
        c.drawCircle(X(800), Y(230), 60 * s, paint);
        paint.setColor(0xFF607D8B);
        rect.set(X(560), Y(690), X(1040), Y(722));
        c.drawRect(rect, paint);
        paint.setColor(0xFFFAFAFA);
        for (int i = 0; i < 6; i++) { rect.set(X(580 + i * 78), Y(703), X(620 + i * 78), Y(709)); c.drawRect(rect, paint); }
        paint.setColor(0xFFB0BEC5);
        rect.set(X(945), Y(596), X(985), Y(690));
        c.drawRect(rect, paint);
        paint.setColor(0xFF4FC3F7);
        rect.set(X(930), Y(570), X(1000), Y(605));
        c.drawRoundRect(rect, 10 * s, 10 * s, paint);
        // 水上：海
        paint.setColor(0xFF4FC3F7);
        rect.set(X(1067), Y(560), X(W + 60), Y(790));
        c.drawRect(rect, paint);
        paint.setColor(0xFF29B6F6);
        rect.set(X(1067), Y(640), X(W + 60), Y(790));
        c.drawRect(rect, paint);
        waves(c, 1067, 1600, 560, 0xFFE1F5FE, 0);
        waves(c, 1067, 1600, 640, 0xFFB3E5FC, 1.7f);
        // 灯塔
        paint.setColor(0xFF8D6E63);
        rect.set(X(1500), Y(560), X(1600), Y(640));
        c.drawRoundRect(rect, 30 * s, 30 * s, paint);
        paint.setColor(0xFFFAFAFA);
        path.reset();
        path.moveTo(X(1530), Y(570)); path.lineTo(X(1570), Y(570)); path.lineTo(X(1562), Y(470)); path.lineTo(X(1538), Y(470)); path.close();
        c.drawPath(path, paint);
        paint.setColor(0xFFEF5350);
        rect.set(X(1534), Y(498), X(1566), Y(520));
        c.drawRect(rect, paint);
        paint.setColor(0xFFFFEE58);
        c.drawCircle(X(1550), Y(455), 14 * s, paint);
    }

    /** 区域光、分隔虚线、提示闪光、区域名牌（两种画面风格都画）。 */
    private void drawZones(Canvas c) {
        // 区域光
        for (int i = 0; i < 3; i++) {
            float g = zoneGlow[i];
            if (g > 0.01f) {
                paint.setColor(Color.argb((int) (45 * g), 255, 255, 255));
                rect.set(X(i * 533.3f), Y(100), X((i + 1) * 533.3f), Y(790));
                c.drawRect(rect, paint);
            }
        }
        paint.setColor(Color.argb(110, 255, 255, 255));
        for (int i = 1; i < 3; i++) {
            for (int y = 180; y < 780; y += 44) { rect.set(X(i * 533.3f - 3), Y(y), X(i * 533.3f + 3), Y(y + 24)); c.drawRect(rect, paint); }
        }
        // 提示：正确的区域闪光
        if (hintT > 0 && ph == PH_ASK && q != null) {
            float a = 0.5f + 0.5f * (float) Math.sin(hintT * 7);
            ui.p.setStyle(Paint.Style.STROKE);
            ui.p.setStrokeWidth(10 * s);
            ui.p.setColor(Color.argb((int) (120 + 135 * a), 255, 235, 59));
            rect.set(X(q.ans * 533.3f + 12), Y(172), X((q.ans + 1) * 533.3f - 12), Y(782));
            c.drawRoundRect(rect, 36 * s, 36 * s, ui.p);
            ui.p.setStyle(Paint.Style.FILL);
            ui.center(c, "▼", ZX[q.ans], 255 + 10 * a, 70, 0xFFFFC107);
        }
        // 区域名牌
        for (int i = 0; i < 3; i++) {
            float k = 1 + 0.12f * zoneGlow[i];
            c.save();
            c.scale(k, k, X(ZX[i]), Y(134));
            ui.panel(c, ZX[i] - 140, 100, ZX[i] + 140, 168, 34, zoneGlow[i] > 0.5f ? ZCOL[i] : Toon.light(ZCOL[i], 0.25f));
            ui.label(c, ZLABEL[i], ZX[i], 150, 46, Color.WHITE, Toon.dark(ZCOL[i], 0.6f), Paint.Align.CENTER);
            c.restore();
        }
    }

    private void sortRoad(Canvas c) {
        // 路面
        paint.setColor(0xFF455A64);
        rect.set(0, Y(800), getWidth(), getHeight());
        c.drawRect(rect, paint);
        paint.setColor(0xFF607D8B);
        rect.set(0, Y(800), getWidth(), Y(812));
        c.drawRect(rect, paint);
        paint.setColor(0xFFFFEE58);
        float off = (truckX * 0.0f) % 120;
        for (int i = 0; i < 14; i++) { rect.set(X(i * 120 + off), Y(886), X(i * 120 + 60 + off), Y(894)); c.drawRect(rect, paint); }
    }

    private void waves(Canvas c, float x0, float x1, float y, int color, float ph0) {
        paint.setColor(color);
        path.reset();
        path.moveTo(X(x0), Y(y + 120));
        for (float x = x0; x <= x1 + 20; x += 20) path.lineTo(X(x), Y(y + 7 * (float) Math.sin(x / 40 + time * 2 + ph0)));
        path.lineTo(X(x1 + 20), Y(y + 120)); path.close();
        paint.setAlpha(150);
        c.drawPath(path, paint);
        paint.setAlpha(255);
    }

    private void house(Canvas c, float x, float base, int wall, int roof) {
        paint.setColor(Toon.OUTLINE);
        rect.set(X(x - 50) - 3 * s, Y(base - 70) - 3 * s, X(x + 50) + 3 * s, Y(base) + 3 * s);
        c.drawRect(rect, paint);
        paint.setColor(wall);
        rect.set(X(x - 50), Y(base - 70), X(x + 50), Y(base));
        c.drawRect(rect, paint);
        paint.setColor(Toon.OUTLINE);
        path.reset();
        path.moveTo(X(x - 62), Y(base - 66)); path.lineTo(X(x), Y(base - 120)); path.lineTo(X(x + 62), Y(base - 66)); path.close();
        c.drawPath(path, paint);
        paint.setColor(roof);
        path.reset();
        path.moveTo(X(x - 56), Y(base - 70)); path.lineTo(X(x), Y(base - 114)); path.lineTo(X(x + 56), Y(base - 70)); path.close();
        c.drawPath(path, paint);
        paint.setColor(0xFF81D4FA);
        rect.set(X(x - 32), Y(base - 54), X(x - 8), Y(base - 30));
        c.drawRect(rect, paint);
        rect.set(X(x + 8), Y(base - 54), X(x + 32), Y(base - 30));
        c.drawRect(rect, paint);
    }

    private void tree(Canvas c, float x, float base) {
        paint.setColor(0xFF8D6E63);
        rect.set(X(x - 7), Y(base - 50), X(x + 7), Y(base));
        c.drawRect(rect, paint);
        paint.setColor(Toon.OUTLINE);
        c.drawCircle(X(x), Y(base - 76), 41 * s, paint);
        paint.setColor(0xFF43A047);
        c.drawCircle(X(x), Y(base - 76), 37 * s, paint);
        paint.setColor(0xFF66BB6A);
        c.drawCircle(X(x - 10), Y(base - 86), 20 * s, paint);
    }

    private void drawTruck(Canvas c) {
        c.save();
        c.translate(X(truckX), Y(GROUND));
        c.scale(s * face * TS, s * TS);
        boolean paintedTruck = pics.has("tow.webp");
        veh.truckBody(c, wheelT, paintedTruck && truckV != 0 ? -Math.abs((float) Math.sin(wheelT * 9)) * 1.5f : 0);
        // 货物
        if (ph == PH_ASK) {
            float yOff = qT < 0.8f ? -(1 - Ui.outBounce(qT / 0.8f)) * 460 : 0;
            c.save();
            c.translate(-50, -66 - 62 * 0.95f + yOff + pics.bedSink(q.id) * 0.95f);
            c.scale(0.95f, 0.95f);
            veh.drawLocal(c, q.id);
            c.restore();
        }
        // 司机（插画的调度车驾驶室里已经画着小司机）
        if (!paintedTruck) {
            c.save();
            c.clipRect(Veh.WIN_L, Veh.WIN_T, Veh.WIN_R, Veh.WIN_B);
            driver.draw(c, 113, -26, 70);
            c.restore();
            ui.p.setColor(Color.argb(90, 255, 255, 255));
            ui.p.setStrokeWidth(5);
            ui.p.setStyle(Paint.Style.STROKE);
            c.drawLine(100, -64, 114, -90, ui.p);
            c.drawLine(116, -64, 122, -76, ui.p);
            ui.p.setStyle(Paint.Style.FILL);
        }
        c.restore();
        // 名字牌
        if (ph == PH_ASK) {
            float yOff = qT < 0.8f ? -(1 - Ui.outBounce(qT / 0.8f)) * 460 : 0;
            float lx = bedX(), ly = bedY() - 112 * TS + yOff * TS;
            float k = easeOutBack(clamp01((qT - 0.3f) / 0.35f));
            c.save();
            c.scale(k, k, X(lx), Y(ly));
            text.setTextSize(52 * s);
            float tw = text.measureText(nameLabel) / s + 56;
            ui.panel(c, lx - tw / 2, ly - 42, lx + tw / 2, ly + 42, 40, Color.WHITE);
            text.setColor(0xFFEF6C00);
            Emo.text(c, nameLabel, X(lx) + ui.inkDx(text, nameLabel), Y(ly + 18), text);
            c.restore();
        }
    }

    private void drawDropped(Canvas c) {
        float x, y, size;
        float sx = 1;
        if (ph == PH_MOVE) {
            float u = easeInOutCubic(phT / 0.85f);
            x = dropFromX + (TX[dropZone] - dropFromX) * u;
            y = dropFromY + (TY[dropZone] - dropFromY) * u - (float) Math.sin(Math.PI * u) * 130;
            size = 190 * TS + (245 - 190 * TS) * u;
        } else if (ph == PH_BACK) {
            float shake = Math.min(1, phT / 0.6f);
            float u = easeInOutCubic((phT - 0.6f) / 0.7f);
            float bx = bedX(), by = bedY();
            x = TX[dropZone] + (bx - TX[dropZone]) * u;
            y = TY[dropZone] + (by - TY[dropZone]) * u - (float) Math.sin(Math.PI * u) * 110;
            size = 245 - (245 - 190 * TS) * u;
            if (phT < 0.6f) x += (float) Math.sin(phT * 34) * 12 * (1 - shake);
            if (phT >= 1.3f) return;
        } else {
            x = TX[dropZone]; y = TY[dropZone]; size = 245;
            float hop = (float) Math.abs(Math.sin(phT * 6)) * 26 * (float) Math.exp(-phT * 1.4f);
            y -= hop;
            if (phT > 2.2f) size *= 1 - easeInCubic((phT - 2.2f) / 0.5f) * 0.4f;
        }
        int dom = Quiz.VDOM[q.id];
        if (ph != PH_MOVE) {
            if (dom == 1) y += (float) Math.sin(time * 3) * 8;
            else if (dom == 2) y += (float) Math.sin(time * 2.4f) * 5;
        }
        float vt = ph == PH_MOVE ? phT * 6 : time;
        veh.draw(c, q.id, X(x), Y(y), size * s, vt);
        // 船身前面那层半透明浪是给代码画的海准备的；插画背景里船本来就在水上，
        // 再叠一块 300×120 的直边蓝块会盖到沙滩上，所以插画时不画
        if (dom == 2 && dropZone == 2 && ph != PH_MOVE && !sortPainted) waves(c, x - 150, x + 150, y + 70, 0xFF4FC3F7, 0.5f);
        if (ph == PH_BACK && phT < 0.6f) {   // 头上冒个小问号
            float k = easeOutBack(clamp01(phT / 0.25f));
            c.save();
            c.scale(k, k, X(x), Y(y - 120));
            ui.title(c, "？", x, y - 100, 80, 0xFFFFA000);
            c.restore();
        }
    }

    // ---------- 找一找 / 谁来帮忙

    private float cardX(int i) {
        float w = q.nOpt >= 4 ? 270 : 300, gap = 40;
        return 850 + (i - (q.nOpt - 1) / 2f) * (w + gap);
    }

    private void drawCard(Canvas c, int i, float cy, float w, float h, boolean names) {
        float cx = cardX(i);
        float f = cardFocus[i];
        boolean isAns = i == q.ans;
        boolean right = ph == PH_OK && isAns;
        float k = 1 + 0.07f * easeOutBack(f);
        float in = easeOutBack(clamp01((qT - 0.08f - i * 0.07f) / 0.4f));
        if (in <= 0.01f) return;
        k *= in;
        float rot = 0;
        if (cardShake[i] < 0.6f) rot = (float) Math.sin(cardShake[i] * 34) * 6 * (1 - cardShake[i] / 0.6f);
        if (right) k *= 1 + 0.1f * (float) Math.sin(Math.PI * clamp01(phT / 0.4f));
        boolean hint = hintT > 0 && ph == PH_ASK && isAns;
        float hop = hint ? -Math.abs((float) Math.sin(hintT * 6)) * 14 : right ? -Math.abs((float) Math.sin(phT * 6)) * 20 * (float) Math.exp(-phT) : 0;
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
        int vid = q.opt[i];
        float vs = (names ? 190 : 215) * (right ? 1.05f : 1);
        veh.draw(c, vid, X(cx), Y(cy - (names ? 18 : 6)), vs * s, time * 2);
        if (names) {
            ui.center(c, Quiz.VNAME[vid], cx, cy + h / 2 - 22, 38, out[i] ? 0xFF9E9E9E : 0xFF6D4C41);
        }
        if (out[i]) {
            ui.p.setColor(Color.argb(150, 235, 235, 235));
            rect.set(X(cx - w / 2), Y(cy - h / 2), X(cx + w / 2), Y(cy + h / 2));
            c.drawRoundRect(rect, 44 * s, 44 * s, ui.p);
        }
        c.restore();
    }

    private void drawFind(Canvas c) {
        landscape(c, 0xFFA7DBFF, 0xFFF1FAFF, 0xFFA5D6A7, 0xFF81C784, 0xFF9CCC65);
        // 题目牌
        float pk = easeOutBack(clamp01(qT / 0.4f));
        c.save();
        c.scale(pk, pk, X(850), Y(215));
        text.setTextSize(86 * s);
        float tw = text.measureText(prompt) / s + 90;
        ui.panel(c, 850 - tw / 2, 150, 850 + tw / 2, 280, 60, Color.WHITE);
        text.setColor(0xFFEF6C00);
        Emo.text(c, prompt, X(850) + ui.inkDx(text, prompt), Y(243), text);   // 按墨迹居中
        c.restore();
        float cw = q.nOpt >= 4 ? 270 : 300, ch = 300;
        for (int i = 0; i < q.nOpt; i++) drawCard(c, i, 560, cw, ch, false);
        drawMascot(c, 140, 860);
        // 原来是小司机头顶的气泡 (160, 570)：卡片左边只剩 0~350 的空，"高铁：跑得又快又稳"这种长句
        // 会盖住第一张卡片 60px（4 选 1 时卡片更靠左，短句也会盖）。改成卡片下面的一行说明，和分一分、谁来帮忙一致。
        drawCaption(c, 850, 812);
    }

    private void drawMascot(Canvas c, float x, float feet) {
        String pn = driver.pose == Toon.HAPPY ? "driver_happy.webp" : driver.pose == Toon.THINK ? "driver_think.webp" : "driver_idle.webp";
        float breath = 1 + 0.012f * (float) Math.sin(time * 2.4f);
        if (pics.bottom(c, pn, X(x), Y(feet), 312 * s, 1 + dSq * 0.4f, (1 - dSq * 0.4f) * breath, false)) return;
        driver.face = 1;
        driver.draw(c, X(x), Y(feet), 270 * s);
    }

    private void drawHelp(Canvas c) {
        int env = Quiz.VDOM[Quiz.SANS[q.id]];
        // 插画：海边那张图左边草地、右边大海；没有图时照原来画
        boolean seaPainted = env == 2 && pics.fill(c, "seaside.jpg", X(0), Y(0), X(W), Y(H));
        helpSeaPainted = seaPainted;
        if (!seaPainted) {
            if (env == 1) landscape(c, 0xFF6CC4FF, 0xFFE0F4FF, 0xFFA5D6A7, 0xFF81C784, 0xFF9CCC65);
            else landscape(c, 0xFF8ED8FF, 0xFFE4F6FF, 0xFFA5D6A7, 0xFF81C784, 0xFF9CCC65);
            if (env == 2) {   // 右边是一片海
                paint.setColor(0xFF4FC3F7);
                rect.set(X(720), Y(HELP_GY - 30), X(W + 50), Y(760));
                c.drawRect(rect, paint);
                waves(c, 720, 1650, HELP_GY - 30, 0xFFE1F5FE, 0);
            }
        }
        // 题目横幅
        float pk = easeOutBack(clamp01(qT / 0.4f));
        c.save();
        c.scale(pk, pk, X(800), Y(215));
        ui.title(c, prompt, 800, 235, 92, 0xFFE65100);
        c.restore();
        // 等人帮忙的小朋友
        String gn = person.pose == Toon.HAPPY ? "girl_happy.webp" : "girl_wave.webp";
        float sway = person.pose == Toon.WAVE ? 1.2f * (float) Math.sin(time * 3) : 0;
        c.save();
        c.rotate(sway, X(330), Y(HELP_GY + 14));
        boolean pg = pics.bottom(c, gn, X(330), Y(HELP_GY + 14), 340 * s, 1 + pSq * 0.4f, 1 - pSq * 0.4f, false);
        c.restore();
        if (!pg) person.draw(c, X(330), Y(HELP_GY + 14), 300 * s);
        // 情况
        float ik = solved ? 1 - easeInCubic(clamp01(phT / 0.35f)) : easeOutBack(clamp01((qT - 0.2f) / 0.45f));
        if (ik > 0.01f) {
            float bob = (float) Math.sin(time * 4) * 8;
            c.save();
            c.scale(ik, ik, X(800), Y(400));
            // 插画（sit_<编号>.webp）；没有图或选了简笔卡通时画表情符号
            if (!pics.icon(c, "sit_" + q.id + ".webp", X(800), Y(372 + bob), 270 * s)) {
                text.setTextSize(210 * s);
                text.setColor(Color.WHITE);
                Emo.text(c, Quiz.SICON[q.id], X(800), Y(440 + bob), text);
            }
            c.restore();
        }
        if (solved) {
            float sk = easeOutBack(clamp01((phT - 0.2f) / 0.45f));
            if (sk > 0.01f) {
                c.save();
                c.scale(sk, sk, X(800), Y(400));
                if (!pics.icon(c, "sit_ok.webp", X(800), Y(372), 250 * s)) {
                    text.setTextSize(210 * s);
                    text.setColor(Color.WHITE);
                    Emo.text(c, "😀", X(800), Y(440), text);
                }
                c.restore();
            }
        }
        // 赶来的车
        if (arriveId >= 0 && (ph == PH_MOVE || ph == PH_BACK || ph == PH_OK)) drawArriving(c, env);
        // 选项
        float cw = 250, ch = q.nOpt >= 4 ? 210 : 214;
        for (int i = 0; i < q.nOpt; i++) drawCard(c, i, 760, cw, ch, true);
        // 原来在 (800, 614)：说明条下沿 648 和选项卡上沿（760-107，聚焦放大后 645）贴在一起。
        // 挪到地平线上、小女孩和赶来的车之间：最长一句 12 个字宽 540，左右是 440~980，
        // 不碰小女孩（右边到 ~400）也不碰停在 1110 的车（左边 ~985），离卡片 50 多
        drawCaption(c, 710, 560);
    }

    private void drawArriving(Canvas c, int env) {
        int dom = Quiz.VDOM[arriveId];
        float x, size = 250;
        float u;
        boolean leaving = ph == PH_BACK;
        if (ph == PH_MOVE) { u = easeOutCubic(phT / 1.1f); x = 1800 + (HELP_VX - 1800) * u; }
        else if (leaving) {
            float shake = phT < 0.6f ? 0 : easeInCubic((phT - 0.6f) / 0.7f);
            x = HELP_VX + shake * 800;
            if (phT < 0.6f) x += (float) Math.sin(phT * 34) * 10 * (1 - phT / 0.6f);
        } else x = HELP_VX;
        float y;
        if (dom == 1) y = 340 + (float) Math.sin(time * 3) * 10;
        else if (dom == 2 && env == 2) y = HELP_GY + 20 - 62 * size / 200f * 0.0f - 40 + (float) Math.sin(time * 2.4f) * 5;
        else y = HELP_GY - 62 * size / 200f + 6;
        if (ph == PH_OK) y -= (float) Math.abs(Math.sin(phT * 6)) * 24 * (float) Math.exp(-phT * 1.3f);
        float vt = ph == PH_MOVE ? phT * 8 : leaving ? phT * 8 : time;
        c.save();
        c.scale(-1, 1, X(x), Y(y));   // 从右边开过来：车头朝左
        veh.draw(c, arriveId, X(x), Y(y), size * s, vt);
        c.restore();
        // 和分一分一样：插画海边船本来就在水里，不再叠代码画的半透明浪块
        if (dom == 2 && env == 2 && !helpSeaPainted) waves(c, x - 170, x + 170, y + 56, 0xFF4FC3F7, 0.5f);
        if (leaving && phT < 0.6f) {
            float k = easeOutBack(clamp01(phT / 0.25f));
            c.save();
            c.scale(k, k, X(x), Y(y - 150));
            ui.title(c, "？", x, y - 130, 80, 0xFFFFA000);
            c.restore();
        }
    }
}
