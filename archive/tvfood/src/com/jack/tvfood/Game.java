package com.jack.tvfood;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/**
 * 健康小餐桌：传送带把食物一个个送到面前，用 ◀ ▶ 选一个篮子，按 OK 把食物扔进去。
 * 五类：水果、蔬菜、肉蛋奶、主食、零食（零食放进「少吃盒」）。有一关是「小熊吃什么」：好吃的健康食物喂小熊，零食放进少吃盒。
 * 扔错了食物会轻轻弹回传送带，连错两次对的篮子会亮起来。宝宝模式：只分两个篮子，每关 6 个。
 */
final class Game extends Shell {
    private static final int ASK = 0, FLY = 1, GOOD = 2, BACK = 3;
    private static final float PICK_X = 800, PICK_Y = 590, BASKET_Y = 320, SLOT = 330;

    private final Critter bear = Critter.bear(), pal = Critter.bunny();
    private final int[] list = new int[10];
    private int lv, nB, n, qIndex, phase, sel, foodCur, mistakes, qWrong, target;
    private int[] kinds;
    private float phaseT, selShown, shift, cheerT = 9, belt, hintK, sayT = 9, sayDur = 2, popT = 9;
    private final float[] bShake = new float[5], bSquash = new float[5], bFocus = new float[5];
    private float ax, ay, scaleNow;
    private boolean hint, ok;
    private String say = "";

    Game(Context ctx) {
        super(ctx, "food", KidCare.baby() ? 3 : 5);
        pal.lookFront = true;
        bear.lookFront = true;
        bear.body = Color.rgb(161, 120, 88); bear.belly = Color.rgb(239, 214, 186); bear.inner = Color.rgb(239, 154, 154);
        bear.rebuild();
        pal.shadow = true;
    }

    private int real(int i) { return baby ? Data.BABY_LEVELS[i] : i; }

    @Override String gameTitle() { return "健康小餐桌"; }
    @Override String levelName(int i) { return Data.LV_NAME[real(i)]; }
    @Override int accent() { return 0xFF66BB6A; }
    @Override int titleColor() { return 0xFF43A047; }

    @Override
    void levelIcon(Canvas c, int i, float x, float y, float size, int a) {
        Things.draw(c, Data.LV_ICON[real(i)], ui.X(x), ui.Y(y), size * s);
    }

    // ------------------------------------------------------------ 流程

    @Override
    void startRound(int level) {
        lv = real(level);
        kinds = Data.LV_BASKETS[lv];
        nB = kinds.length;
        n = baby ? 6 : 10;
        Data.pick(lv, n, random, list);
        qIndex = 0; mistakes = 0;
        sel = nB / 2; selShown = sel;
        for (int i = 0; i < 5; i++) { bShake[i] = 0; bSquash[i] = 0; bFocus[i] = 0; }
        shift = 1;
        beginFood();
        say("把食物放进对应的篮子！", 3f);
    }

    private void beginFood() {
        foodCur = list[qIndex];
        phase = ASK; phaseT = 0; qWrong = 0; hint = false; hintK = 0;
        int cat = Data.catOf(foodCur);
        target = -1;
        for (int i = 0; i < nB; i++) if (accepts(i, cat)) target = i;
    }

    private boolean accepts(int bi, int cat) { return Data.accepts(kinds[bi], cat); }

    private void say(String t, float d) { say = t; sayT = 0; sayDur = d; }

    @Override int roundTotal() { return n; }
    @Override int roundDone() { return qIndex + (phase == GOOD ? 1 : 0); }

    private float bx(int i) {
        float gap = nB == 2 ? 520 : nB == 4 ? 350 : 300;
        return 800 + (i - (nB - 1) / 2f) * gap;
    }

    // ------------------------------------------------------------ 更新

    @Override
    void updateIdle(float dt) {
        pal.update(dt); bear.update(dt);
        cheerT += dt; sayT += dt; popT += dt;
        belt += dt * (phase == ASK ? 18 : 40);
        pal.pose = cheerT < 1.3f ? Toon.HAPPY : Toon.IDLE;
        bear.mood = (state == PLAY && phase == ASK && kinds != null && sel < nB && kinds[Math.min(sel, nB - 1)] == Data.BEAR) ? Toon.WOW : Toon.MOOD_AUTO;
        bear.pose = cheerT < 1.0f ? Toon.HAPPY : Toon.IDLE;
        selShown = Ui.approach(selShown, sel, 16, dt);
        shift = Math.max(0, shift - dt * 2.2f);
        for (int i = 0; i < 5; i++) {
            bShake[i] = Math.max(0, bShake[i] - dt * 2f);
            bSquash[i] = Math.max(0, bSquash[i] - dt * 3f);
            float f = state == PLAY && phase != GOOD && i == sel ? 1 : 0;
            bFocus[i] = Ui.approach(bFocus[i], f, 14, dt);
        }
    }

    @Override
    void updateRound(float dt) {
        phaseT += dt;
        if (phase == ASK && !hint && qWrong >= (baby ? 1 : 2)) { hint = true; hintK = 0; say(Data.CN[foodCur] + "是" + Data.CAT_NAME[Data.catOf(foodCur)] + "哦", 3f); }
        if (hint) hintK = Math.min(1, hintK + dt * 3);
        if (phase == FLY) {
            float t = Math.min(1, phaseT / 0.6f);
            float x1 = bx(sel), y1 = ok ? BASKET_Y + 20 : BASKET_Y - 80;
            ax = Ui.lerp(PICK_X, x1, Ui.inOutCubic(t));
            ay = Ui.lerp(PICK_Y, y1, t) - 230 * (float) Math.sin(Math.PI * t) * (1 - 0.3f * t);
            scaleNow = 1 - (ok ? 0.5f * Ui.outCubic((t - 0.6f) / 0.4f) : 0.15f * t);
            if (t >= 1) land();
        } else if (phase == BACK) {
            float t = Math.min(1, phaseT / 0.6f);
            float x0 = bx(sel);
            ax = Ui.lerp(x0, PICK_X, Ui.inOutCubic(t));
            ay = Ui.lerp(BASKET_Y - 80, PICK_Y, t) - 170 * (float) Math.sin(Math.PI * t);
            scaleNow = Ui.lerp(0.85f, 1, t);
            if (t >= 1) { phase = ASK; phaseT = 0; popT = 0; sound(Sfx.TICK); }
        } else if (phase == GOOD) {
            if (phaseT > 0.85f) {
                qIndex++;
                if (qIndex >= n) {
                    finishRound(mistakes <= 1 ? 3 : mistakes <= 4 ? 2 : 1);
                } else { beginFood(); shift = 1; }
            }
        }
    }

    private void land() {
        int i = sel;
        if (ok) {
            phase = GOOD; phaseT = 0;
            bSquash[i] = 1;
            cheerT = 0;
            bear.land(1);
            ui.fx.burst(bx(i), BASKET_Y, Data.CAT_COLOR[Math.min(4, catOfBasket(i))], 14);
            ui.fx.burst(bx(i), BASKET_Y, 0xFFFFFFFF, 8, Ui.Fx.CONFETTI);
            ui.fx.text(bx(i), BASKET_Y - 110, new String[]{"真棒！", "放对啦！", "好厉害！", "太棒了！"}[random.nextInt(4)], 0xFFFF7043);
            sound(Sfx.RIGHT);
        } else {
            phase = BACK; phaseT = 0;
            bShake[i] = 1;
            qWrong++; mistakes++;
            pal.poke();
            sound(Sfx.OOPS);
            say(qWrong >= (baby ? 1 : 2) ? say : "再试试看～", 1.6f);
        }
    }

    private int catOfBasket(int i) { return kinds[i] == Data.BEAR ? 0 : kinds[i]; }

    @Override
    boolean roundKey(int k) {
        if (phase != ASK) return k == android.view.KeyEvent.KEYCODE_DPAD_LEFT || k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                || k == android.view.KeyEvent.KEYCODE_DPAD_UP || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN;
        if (k == android.view.KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return true; }
        if (k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < nB - 1) { sel++; sound(Sfx.MOVE); } return true; }
        if (isOk(k)) { throwIt(); return true; }
        return false;
    }

    private void throwIt() {
        ok = accepts(sel, Data.catOf(foodCur));
        phase = FLY; phaseT = 0;
        ax = PICK_X; ay = PICK_Y; scaleNow = 1;
        sound(Sfx.THROW);
        pal.jump(1);
    }

    // ------------------------------------------------------------ 绘制

    private void drawBackdrop(Canvas c) {
        ui.sky(c, 0xFFFFF8E1, 0xFFFFECB3);
        // 墙上的圆点
        paint.setColor(Color.argb(40, 255, 193, 7));
        for (int r = 0; r < 3; r++) for (int k = 0; k < 9; k++) c.drawCircle(X(100 + k * 175 + (r % 2) * 80), Y(160 + r * 150), 26 * s, paint);
        // 地板
        paint.setColor(0xFFD7B98E);
        rect.set(X(-10), Y(800), X(1610), Y(910));
        c.drawRect(rect, paint);
        paint.setColor(0xFFC9A877);
        rect.set(X(-10), Y(800), X(1610), Y(812));
        c.drawRect(rect, paint);
    }

    private void drawBelt(Canvas c) {
        // 传送带：深灰底，亮边，移动的纹路
        ui.panel(c, 100, 660, 1500, 748, 36, 0xFF607D8B);
        c.save();
        rect.set(X(120), Y(668), X(1480), Y(740));
        c.clipRect(rect);
        paint.setColor(Color.argb(70, 0, 0, 0));
        float off = (belt * 3) % 64;
        for (float x = 100 + off - 64; x < 1500; x += 64) c.drawRect(X(x), Y(670), X(x + 20), Y(738), paint);
        c.restore();
        ui.panel(c, 70, 640, 130, 770, 28, 0xFF455A64);
        ui.panel(c, 1470, 640, 1530, 770, 28, 0xFF455A64);
    }

    @Override
    void drawScene(Canvas c) {
        drawBackdrop(c);
        if (state == TITLE) {
            drawBelt(c);
            for (int i = 0; i < 4; i++) {
                float x = 350 + i * 280 - shift * 0;
                Things.draw(c, new int[]{Things.APPLE, Things.BREAD, Things.CARROT, Things.CAKE}[i], X(x), Y(570 - 14 * Math.abs((float) Math.sin(time * 2 + i))), 170 * s);
            }
            pal.draw(c, X(1440), Y(860), 190 * s);
            return;
        }
        // 篮子
        for (int i = 0; i < nB; i++) drawBasket(c, i);
        drawBelt(c);
        // 传送带上的食物：下一个、下下个，还有正在等你的
        for (int k = 2; k >= 0; k--) {
            int qi = qIndex + k;
            if (qi >= n) continue;
            if (k == 0 && phase != ASK) continue;
            float sc = k == 0 ? 1 : k == 1 ? 0.72f : 0.55f;
            float x = PICK_X - k * SLOT - shift * SLOT;
            float bob = k == 0 && phase == ASK ? (float) Math.abs(Math.sin(time * 3)) * 10 : 0;
            float pop = k == 0 && popT < 0.4f ? 1 + 0.15f * (float) Math.sin(Math.PI * popT / 0.4f) : 1;
            sc *= pop;
            float size = 190 * sc;
            float footY = 705;
            drawFoodShadow(c, x, footY, size);
            Things.draw(c, list[qi], X(x), Y(footY - size / 2 - bob - 6), size * s);
        }
        // 飞出去的食物
        if (phase == FLY || phase == BACK) {
            float size = 190 * scaleNow;
            Things.draw(c, foodCur, X(ax), Y(ay), size * s);
        }
        // 名字
        if (phase == ASK || phase == FLY || phase == BACK) {
            ui.label(c, Data.CN[foodCur], 800, 802, 60, Ui.INK, Color.WHITE, Paint.Align.CENTER);
            ui.label(c, Data.EN[foodCur], 800, 846, 40, 0xFF6D5A63, Color.WHITE, Paint.Align.CENTER);
        } else if (phase == GOOD) {
            ui.label(c, Data.CN[foodCur], 800, 802, 60, 0xFF2E7D32, Color.WHITE, Paint.Align.CENTER);
            ui.label(c, Data.EN[foodCur], 800, 846, 40, 0xFF2E7D32, Color.WHITE, Paint.Align.CENTER);
        }
        pal.draw(c, X(1440), Y(860), 190 * s);
        if (sayT < sayDur) {
            float k = Ui.outBack(sayT / 0.25f) * (1 - Ui.inCubic(Ui.clamp((sayT - sayDur + 0.3f) / 0.3f)));
            if (k > 0.02f) {
                c.save();
                c.scale(k, k, X(1250), Y(560));
                prompt(c, say, 1250, 580, 42, 0xFF2E7D32);
                c.restore();
            }
        }
        if (state == PLAY && qIndex == 0 && qWrong == 0 && phase == ASK) ui.hints(c, 884, "◀ ▶ 选篮子", "OK 扔进去");
    }

    private void drawFoodShadow(Canvas c, float x, float y, float size) {
        paint.setColor(Color.argb(50, 0, 0, 0));
        rect.set(X(x - size * 0.34f), Y(y - 6), X(x + size * 0.34f), Y(y + 8));
        c.drawOval(rect, paint);
    }

    private void drawBasket(Canvas c, int i) {
        float x = bx(i), y = BASKET_Y;
        int kind = kinds[i];
        float focus = bFocus[i];
        boolean glow = hint && accepts(i, Data.catOf(foodCur)) && phase == ASK;
        float up = -26 * Ui.outBack(focus);
        float sq = (float) Math.sin(Math.PI * Ui.clamp(bSquash[i])) * 0.14f;
        float shake = (float) Math.sin(bShake[i] * 22) * 12 * bShake[i];
        float rot = shake * 0.5f;
        c.save();
        c.translate(X(x + shake), Y(y + up));
        c.rotate(rot, 0, Y(120) - Y(0));
        c.scale(1 + sq + 0.06f * focus, 1 - sq + 0.06f * focus, 0, Y(y + 110) - Y(y + up));
        // 聚焦的光圈
        if (focus > 0.02f || glow) {
            float g = glow ? 0.5f + 0.5f * (float) Math.sin(time * 6) : 0;
            paint.setColor(Color.argb((int) (110 * Math.max(focus, 0.001f) + (glow ? 90 + 80 * g : 0)), 255, 255, 190));
            rect.set(-190 * s, -140 * s, 190 * s, 150 * s);
            c.drawOval(rect, paint);
        }
        if (kind == Data.BEAR) {
            bear.draw(c, 0, 120 * s, 290 * s);
        } else if (kind == 4) {
            drawSnackBox(c);
        } else {
            drawWicker(c, kind);
        }
        c.restore();
        String label = kind == Data.BEAR ? "小熊吃" : kind == 4 ? "少吃盒" : Data.CAT_NAME[kind];
        ui.label(c, label, x, y + up + 158, 44, kind == Data.BEAR ? 0xFF8D6E63 : kind == 4 ? 0xFF8E24AA : Toon.dark(Data.CAT_COLOR[kind], 0.7f), Color.WHITE, Paint.Align.CENTER);
        // 选中的小箭头
        if (focus > 0.5f && phase == ASK) {
            float bob = (float) Math.sin(time * 6) * 8;
            ui.label(c, "▼", x, y - 150 + bob + up, 44, 0xFFFF7043, Color.WHITE, Paint.Align.CENTER);
        }
    }

    /** 竹篮：编织纹的梯形，前面贴一张本类食物的小图。坐标原点在篮子中心（已平移到屏幕像素）。 */
    private void drawWicker(Canvas c, int cat) {
        int col = Toon.light(Data.CAT_COLOR[cat], 0.2f);
        float k = s;
        Art.begin(c, 0, 20 * k, 270 * k);
        Art.oval(c, -84, -34, 84, 0, Toon.dark(col, 0.55f));
        Art.quad(c, -82, -12, 82, -12, 62, 72, -62, 72, col);
        for (int i = -3; i <= 3; i++) Art.thin(c, i * 22, -8, i * 17, 70, 3.5f, Toon.dark(col, 0.8f));
        for (int j = 0; j < 4; j++) Art.thin(c, -78 + j * 5, 6 + j * 17, 78 - j * 5, 6 + j * 17, 3.5f, Toon.dark(col, 0.8f));
        Art.rr(c, -90, -22, 90, -2, 9, Toon.dark(col, 0.85f));
        Art.end(c);
        Things.draw(c, Data.CAT_ICON[cat], 0, 30 * k, 96 * k);
    }

    private void drawSnackBox(Canvas c) {
        float k = s;
        Art.begin(c, 0, 20 * k, 270 * k);
        Art.oval(c, -84, -34, 84, 0, 0xFF6D4C41);
        Art.quad(c, -82, -12, 82, -12, 70, 72, -70, 72, 0xFFBCAAA4);
        Art.rr(c, -90, -22, 90, -2, 9, 0xFF8D6E63);
        Art.circ(c, 0, 34, 28, 0xFFE53935);
        Art.fr(c, -17, 29, 17, 39, 3, Color.WHITE);
        Art.end(c);
    }
}
