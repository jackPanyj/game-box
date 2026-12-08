package com.jack.tvanimal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;

/**
 * 动物朋友：10 个小关。
 * 前 4 关「送回家」：用方向键带着小动物走，走到对的家（池塘 / 蓝天 / 森林 / 农场 / 草地 / 肉肉……）按 OK 放下。
 * 「谁的影子」「影子大挑战」：黑黑的影子是谁？◀ ▶ 选一张图，OK 确定。
 * 「水果蔬菜影子」「家里东西影子」：同样猜影子，换成水果蔬菜和家里的东西。
 * 「找影子」：反过来，中间是彩色的小动物，下面三个黑影子，选出它的影子。
 * 「躲猫猫」：小动物躲在草丛 / 大树后面只露出一点点，猜猜是谁，猜对了它会蹦出来。
 * 放错了小动物会轻轻弹回来，连错两次对的家会亮起来。宝宝模式：每关 5 题，选项只有两个，只有 5 个关。
 */
final class Game extends Shell {
    private static final int ASK = 0, GOOD = 1, BACK = 2;
    private static final float HOME_X = 800, HOME_Y = 540;

    private final float[][] zone = new float[4][4];
    private final float[] zFocus = new float[4], zShake = new float[4], zBounce = new float[4];
    private final int[] list = new int[10], listZone = new int[10];
    private final int[] opt = new int[4];
    private final float[] oShake = new float[4], oFocus = new float[4];
    private int kind, peekV;
    private int[] pool, shape;
    private final Bitmap[] optSil = new Bitmap[4];
    private final Canvas[] optSilCanvas = new Canvas[4];
    private int lv, nH, n, qIndex, phase, qWrong, mistakes, cur, ansZone, over = -1, hitZone, nOpt, sel, selOld;
    private int[] homes;
    private boolean shadow, items, hint;
    private float ax = HOME_X, ay = HOME_Y, vx, vy, face = 1, phaseT, popT = 9, cheerT = 9, hintK, sayT = 9, sayDur = 2, wob, scaleNow = 1, reveal, selShown;
    private String say = "";
    private Bitmap sil;
    private Canvas silCanvas;
    private final Paint silPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();

    Game(Context ctx) {
        super(ctx, "animal", KidCare.baby() ? Data.BABY_LEVELS.length : Data.LV_NAME.length);
        Pics.init(ctx);
        ColorMatrix cm = new ColorMatrix(new float[]{0, 0, 0, 0, 52, 0, 0, 0, 0, 40, 0, 0, 0, 0, 84, 0, 0, 0, 1, 0});
        silPaint.setColorFilter(new ColorMatrixColorFilter(cm));
        silPaint.setFilterBitmap(true);
    }

    private int real(int i) { return baby ? Data.BABY_LEVELS[i] : i; }

    @Override String gameTitle() { return "动物朋友"; }
    @Override String levelName(int i) { return Data.LV_NAME[real(i)]; }
    @Override int accent() { return 0xFF26A69A; }
    @Override int titleColor() { return 0xFF00897B; }

    @Override
    void levelIcon(Canvas c, int i, float x, float y, float size, int a) {
        int r = real(i);
        if (Data.LV_KIND[r] == Data.K_THING) Things.draw(c, Data.LV_ICON[r], ui.X(x), ui.Y(y), size * s);
        else Beasts.draw(c, Data.LV_ICON[r], ui.X(x), ui.Y(y), size * s, time);
    }

    // ------------------------------------------------------------ 流程

    @Override
    void startRound(int level) {
        lv = real(level);
        kind = Data.LV_KIND[lv];
        shadow = kind != Data.K_HOME;
        items = kind == Data.K_THING;
        n = baby ? 5 : 8;
        qIndex = 0; mistakes = 0;
        if (!shadow) {
            homes = Data.HOMES[lv];
            nH = homes.length;
            layoutZones();
            Data.pickZoned(lv, n, random, list, listZone);
        } else {
            nOpt = baby ? 2 : lv == 5 ? 4 : 3;
            pool = Data.pool(lv);
            shape = Data.shapes(lv);
            if (sil == null) { sil = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888); silCanvas = new Canvas(sil); }
            if (kind == Data.K_FIND && optSil[0] == null) {
                for (int i = 0; i < 4; i++) { optSil[i] = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888); optSilCanvas[i] = new Canvas(optSil[i]); }
            }
            Data.shadowList(pool, n, random, list);
        }
        for (int i = 0; i < 4; i++) { zFocus[i] = zShake[i] = zBounce[i] = 0; oShake[i] = 0; oFocus[i] = 0; }
        beginQuestion();
        if (kind == Data.K_HOME) say("送小动物回家！", 3f);
        else if (kind == Data.K_SHADOW) say("黑黑的影子，是谁呢？", 3f);
        else if (kind == Data.K_THING) say(lv == 6 ? "这是什么水果蔬菜的影子呀？" : "这是家里什么东西的影子呀？", 3f);
        // 找影子、躲猫猫每题都在 beginQuestion 里说
    }

    private void layoutZones() {
        if (nH == 2) {
            set(0, 60, 250, 560, 790); set(1, 1040, 250, 1540, 790);
        } else {
            set(0, 60, 180, 540, 440); set(1, 1060, 180, 1540, 440);
            set(2, 60, 560, 540, 830); set(3, 1060, 560, 1540, 830);
        }
    }

    private void set(int i, float l, float t, float r, float b) { zone[i][0] = l; zone[i][1] = t; zone[i][2] = r; zone[i][3] = b; }

    private void beginQuestion() {
        cur = list[qIndex];
        phase = ASK; phaseT = 0; qWrong = 0; hint = false; hintK = 0; popT = 0; reveal = 0;
        ax = HOME_X; ay = HOME_Y; vx = vy = 0; scaleNow = 1;
        over = -1;
        if (shadow) {
            ansZone = Data.options(cur, pool, shape, nOpt, random, opt);
            sel = nOpt / 2; selShown = sel;
            for (int i = 0; i < 4; i++) { oShake[i] = 0; }
            if (!items) Beasts.pose(cur, Toon.IDLE);
            sil.eraseColor(0);
            drawItem(silCanvas, cur, 150, 150, 270, 0);
            if (kind == Data.K_FIND) {
                for (int i = 0; i < nOpt; i++) {
                    Beasts.pose(opt[i], Toon.IDLE);
                    optSil[i].eraseColor(0);
                    Beasts.draw(optSilCanvas[i], opt[i], 150, 150, 270, 0);
                }
                say("哪个是" + Beasts.CN[cur] + "的影子？", 2.6f);
            } else if (kind == Data.K_PEEK) {
                peekV = Data.peekVariant(cur, baby, random);
                say(peekV == Data.P_TOP ? "谁躲在草丛里呀？" : "谁躲在大树后面呀？", 2.6f);
            } else if (qIndex > 0 && kind == Data.K_THING) {
                say("这是什么的影子呀？", 2f);
            } else if (qIndex > 0) {
                say("这是谁的影子呀？", 2f);
            }
        } else {
            ansZone = listZone[qIndex];
        }
    }

    private void say(String t, float d) { say = t; sayT = 0; sayDur = d; }

    /** 题目里的东西：物品关画 Things，其余画动物。cx,cy,size 是屏幕像素。 */
    private void drawItem(Canvas c, int id, float cx, float cy, float size, float t) {
        if (items) Things.draw(c, id, cx, cy, size);
        else Beasts.draw(c, id, cx, cy, size, t);
    }

    private String nameOf(int id) { return items ? Things.CN[id] : Beasts.CN[id]; }

    @Override int roundTotal() { return n; }
    @Override int roundDone() { return qIndex + (phase == GOOD ? 1 : 0); }

    // ------------------------------------------------------------ 更新

    @Override
    void updateIdle(float dt) {
        Beasts.tick(dt);
        popT += dt; cheerT += dt; sayT += dt; wob += dt;
        selShown = Ui.approach(selShown, sel, 16, dt);
        for (int i = 0; i < 4; i++) {
            zShake[i] = Math.max(0, zShake[i] - dt * 2f);
            zBounce[i] = Math.max(0, zBounce[i] - dt * 2.5f);
            oShake[i] = Math.max(0, oShake[i] - dt * 2f);
            zFocus[i] = Ui.approach(zFocus[i], (state == PLAY && phase == ASK && i == over) ? 1 : 0, 14, dt);
            oFocus[i] = Ui.approach(oFocus[i], (state == PLAY && phase == ASK && i == sel) ? 1 : 0, 14, dt);
        }
        if (state == PLAY && cur >= 0) {
            boolean moving = Math.abs(vx) + Math.abs(vy) > 80 && !shadow && phase == ASK;
            Beasts.pose(cur, cheerT < 1.3f ? Toon.HAPPY : moving ? Toon.WALK : Toon.IDLE);
        }
    }

    @Override
    void updateRound(float dt) {
        phaseT += dt;
        if (hint) hintK = Math.min(1, hintK + dt * 3);
        if (!hint && phase == ASK && qWrong >= (baby ? 1 : 2)) {
            hint = true; hintK = 0;
            say(!shadow ? "试试这个家！" : kind == Data.K_PEEK ? "它多露出来一点啦～" : kind == Data.K_FIND ? "比比耳朵和尾巴～" : "看看它的样子～", 2.4f);
        }
        if (!shadow) {
            if (phase == ASK) {
                float tx = dirX() * 760, ty = dirY() * 760;
                vx = Ui.approach(vx, tx, tx == 0 ? 9 : 6, dt);
                vy = Ui.approach(vy, ty, ty == 0 ? 9 : 6, dt);
                ax = Math.max(90, Math.min(1510, ax + vx * dt));
                ay = Math.max(250, Math.min(800, ay + vy * dt));
                float want = Math.abs(vx) > 40 ? Math.signum(vx) : face;
                face = Ui.approach(face, want, 12, dt);
                over = zoneAt(ax, ay);
            } else if (phase == GOOD) {
                float t = Ui.outCubic(phaseT / 0.5f);
                float cx = (zone[hitZone][0] + zone[hitZone][2]) / 2, cy = (zone[hitZone][1] + zone[hitZone][3]) / 2 + 20;
                ax = Ui.lerp(ax, cx, 1 - (float) Math.exp(-10 * dt));
                ay = Ui.lerp(ay, cy, 1 - (float) Math.exp(-10 * dt));
                scaleNow = Ui.lerp(1, 0.62f, t);
            } else {   // BACK
                float t = Math.min(1, phaseT / 0.55f);
                ax = Ui.lerp(bx0, HOME_X, Ui.inOutCubic(t));
                ay = Ui.lerp(by0, HOME_Y, Ui.inOutCubic(t)) - 120 * (float) Math.sin(Math.PI * t);
                scaleNow = Ui.lerp(0.85f, 1, t);
                if (t >= 1) { phase = ASK; phaseT = 0; vx = vy = 0; }
            }
        } else if (phase == GOOD) {
            reveal = Math.min(1, phaseT / (kind == Data.K_PEEK ? 0.65f : 0.5f));
        }
        if (phase == GOOD && phaseT > (kind == Data.K_PEEK ? 1.9f : 1.5f)) nextQuestion();
    }

    private float bx0, by0;

    private int zoneAt(float x, float y) {
        for (int i = 0; i < nH; i++) {
            if (x > zone[i][0] - 20 && x < zone[i][2] + 20 && y > zone[i][1] - 20 && y < zone[i][3] + 20) return i;
        }
        return -1;
    }

    private void nextQuestion() {
        qIndex++;
        if (qIndex >= n) finishRound(mistakes <= 1 ? 3 : mistakes <= 3 ? 2 : 1);
        else beginQuestion();
    }

    private void praise(String sentence) {
        say(sentence, 1.6f);
    }

    @Override
    boolean roundKey(int k) {
        boolean dir = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
        if (phase != ASK) return dir;
        if (shadow) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < nOpt - 1) { sel++; sound(Sfx.MOVE); } return true; }
            if (isOk(k)) { pickShadow(); return true; }
            return dir;
        }
        if (isOk(k)) { drop(); return true; }
        return dir;
    }

    private void drop() {
        if (over < 0) {
            popT = 0;
            say("放进一个家里哦～", 1.6f);
            sound(Sfx.TICK);
            return;
        }
        hitZone = over;
        if (hitZone == ansZone) {
            phase = GOOD; phaseT = 0; cheerT = 0;
            zBounce[hitZone] = 1;
            float cx = (zone[hitZone][0] + zone[hitZone][2]) / 2, cy = (zone[hitZone][1] + zone[hitZone][3]) / 2;
            ui.fx.burst(cx, cy, 0xFFFFCA28, 16);
            ui.fx.burst(cx, cy, 0xFFFFFFFF, 8, Ui.Fx.CONFETTI);
            sound(Sfx.RIGHT);
            praise(sentenceFor());
        } else {
            phase = BACK; phaseT = 0;
            bx0 = ax; by0 = ay;
            zShake[hitZone] = 1;
            qWrong++; mistakes++;
            sound(Sfx.OOPS);
            say("再想想～", 1.4f);
        }
    }

    private String sentenceFor() {
        int z = Data.HOMES[lv][ansZone];
        String nm = Beasts.CN[cur];
        if (z == Data.Z_SKY && lv == 2) return nm + "会飞！";
        if (z == Data.Z_GROUND) return nm + "不会飞";
        return nm + Data.ZONE_SENT[z];
    }

    private void pickShadow() {
        if (opt[sel] == cur) {
            phase = GOOD; phaseT = 0; cheerT = 0;
            ui.fx.burst(800, 400, 0xFFFFCA28, 18);
            ui.fx.burst(800, 400, 0xFFFFFFFF, 8, Ui.Fx.CONFETTI);
            sound(Sfx.RIGHT);
            if (kind == Data.K_FIND) say("对啦！是" + Beasts.CN[cur] + "的影子！", 1.6f);
            else if (kind == Data.K_PEEK) say("是" + Beasts.CN[cur] + "！找到你啦！", 1.8f);
            else say("是" + nameOf(cur) + "！", 1.6f);
        } else {
            oShake[sel] = 1;
            qWrong++; mistakes++;
            sound(Sfx.OOPS);
            say(kind == Data.K_PEEK ? "再猜猜～" : kind == Data.K_FIND ? "再比比看～" : "再看看～", 1.4f);
        }
    }

    // ------------------------------------------------------------ 绘制

    @Override
    void drawScene(Canvas c) {
        if (state == TITLE) { drawTitleScene(c); return; }
        boolean day = !shadow || kind == Data.K_PEEK;
        if (Pics.bg(c, X(0), Y(0), X(1600), Y(900))) {
            // 手绘草地背景；影子关蒙一层原来的淡紫 / 找影子蒙一层淡橙，和送回家关区分开
            if (!day) {
                paint.setColor(kind == Data.K_FIND ? Color.argb(85, 255, 224, 178) : Color.argb(100, 209, 196, 233));
                c.drawRect(X(0), Y(0), X(1600), Y(900), paint);
            }
        } else {
        ui.sky(c, day ? 0xFFB3E5FC : kind == Data.K_FIND ? 0xFFFFE0B2 : 0xFFD1C4E9, day ? 0xFFE8F5E9 : kind == Data.K_FIND ? 0xFFFFF8E1 : 0xFFF3E5F5);
        ui.cloud(c, 700 + (time * 10) % 1900 - 300, 130, 190, 150);
        }
        if (shadow) {
            if (kind == Data.K_FIND) drawFindScene(c);
            else if (kind == Data.K_PEEK) drawPeekScene(c);
            else drawShadowScene(c);
            drawSay(c);
            return;
        }
        for (int i = 0; i < nH; i++) drawZone(c, i);
        // 小动物
        if (cur >= 0) {
            float k = Ui.outBack(Ui.clamp(popT / 0.4f)) * scaleNow;
            float lift = phase == ASK ? 14 + 8 * (float) Math.sin(wob * 5) : 0;
            float size = 230 * k;
            // 影子
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(X(ax - 70 * k), Y(ay + 108 * k), X(ax + 70 * k), Y(ay + 126 * k));
            c.drawOval(rect, paint);
            c.save();
            c.scale(face < 0 ? -1 : 1, 1, X(ax), Y(ay));
            c.rotate(vx * 0.012f, X(ax), Y(ay + 100));
            Beasts.draw(c, cur, X(ax), Y(ay - lift), size * s, time);
            c.restore();
            // 名字
            if (phase != GOOD || phaseT < 0.9f) {
                ui.label(c, Beasts.CN[cur], ax, ay + 160 * k + 14, 46, Ui.INK, Color.WHITE, Paint.Align.CENTER);
            }
        }
        drawSay(c);
        if (state == PLAY && qIndex == 0 && qWrong == 0 && phase == ASK) ui.hints(c, 852, "◀▶▲▼ 带它走", "OK 放下");   // 880 时胶囊是 854~902，下沿出屏；家都在两边，中间这条是空的
    }

    private void drawSay(Canvas c) {
        if (sayT < sayDur) {
            float k = Ui.outBack(sayT / 0.25f) * (1 - Ui.inCubic(Ui.clamp((sayT - sayDur + 0.3f) / 0.3f)));
            if (k > 0.02f) {
                c.save();
                c.scale(k, k, X(800), Y(shadow ? 150 : 190));
                prompt(c, say, 800, shadow ? 172 : 212, 50, 0xFF00897B);
                c.restore();
            }
        }
    }

    /** 有手绘草地背景时，各场景就不再画代码的地面椭圆。 */
    private boolean painted() { return Pics.meadow() != null; }

    private void drawTitleScene(Canvas c) {
        if (!Pics.bg(c, X(0), Y(0), X(1600), Y(900))) {
        ui.sky(c, 0xFFB3E5FC, 0xFFE8F5E9);
        ui.cloud(c, 400 + (time * 10) % 1900 - 300, 160, 200, 170);
        paint.setColor(0xFFA5D6A7);
        rect.set(X(-100), Y(700), X(1700), Y(1100));
        c.drawOval(rect, paint);
        }
        int[] ids = {Beasts.CAT, Beasts.PANDA, Beasts.BIRD, Beasts.TIGER, Beasts.ELEPHANT};
        for (int i = 0; i < ids.length; i++) {
            float x = 200 + i * 300, y = 760 - Math.abs((float) Math.sin(time * 2.2f + i)) * 24;
            Beasts.draw(c, ids[i], X(x), Y(y - 90), 190 * s, time);
        }
    }

    private void drawShadowScene(Canvas c) {
        if (!painted()) {
        paint.setColor(0xFFC5E1A5);
        rect.set(X(-100), Y(640), X(1700), Y(1100));
        c.drawOval(rect, paint);
        }
        // 大圆台上的影子 / 小动物
        float cx = 800, cy = 380;
        paint.setColor(Color.argb(60, 0, 0, 0));
        rect.set(X(cx - 190), Y(cy + 170), X(cx + 190), Y(cy + 206));
        c.drawOval(rect, paint);
        float wobble = (float) Math.sin(time * 2.4f) * 5;
        float size = 340;
        float k = Ui.outBack(Ui.clamp(popT / 0.4f));
        if (reveal < 1) {
            silPaint.setAlpha((int) (255 * (1 - reveal)));
            c.save();
            c.rotate(wobble, X(cx), Y(cy + 150));
            float sz = size * k * s;
            dst.set(X(cx) - sz / 2, Y(cy) - sz / 2, X(cx) + sz / 2, Y(cy) + sz / 2);
            c.drawBitmap(sil, null, dst, silPaint);
            c.restore();
        }
        if (reveal > 0) {
            float kk = Ui.outBack(reveal);
            drawItem(c, cur, X(cx), Y(cy), size * 0.9f * kk * s, time);
        } else {
            // 问号
            float b = (float) Math.sin(time * 4) * 6;
            ui.label(c, "?", cx + 150, cy - 130 + b, 90, 0xFFFFFFFF, 0xFF7E57C2, Paint.Align.CENTER);
        }
        drawOptions(c);
        if (phase == GOOD) {
            if (items) ui.label(c, Things.CN[cur], 800, 630, 56, 0xFF6D4C41, Color.WHITE, Paint.Align.CENTER);
            else ui.label(c, Beasts.EN[cur], 800, 630, 56, 0xFF6D4C41, Color.WHITE, Paint.Align.CENTER);
        }
        if (state == PLAY && qIndex == 0 && qWrong == 0 && phase == ASK) optionHints(c, "◀ ▶ 选一个", "OK 确定");
    }

    /** 下面一排选项卡片（猜影子、物品影子、找影子、躲猫猫共用）。 */
    /**
     * 选卡片几关的操作提示。卡片排在最下面（645~845，聚焦放大到 855），原来提示胶囊横排在 880（854~902），
     * 会被聚焦的卡片压住、下沿还出屏。改成两颗胶囊竖着摆在卡片行右边的空地中间。
     */
    private void optionHints(Canvas c, String move, String ok) {
        float gap = nOpt == 2 ? 360 : nOpt == 3 ? 320 : 280;
        float right = 800 + (nOpt - 1) / 2f * gap + 112 * 1.1f;   // 聚焦放大后卡片行的右边
        c.save();
        c.translate(((right + W) / 2 - W / 2) * s, 0);           // ui.hints 总是以 W/2 为中心
        ui.hints(c, 716, move);
        ui.hints(c, 776, ok);
        c.restore();
    }

    private void drawOptions(Canvas c) {
        float gap = nOpt == 2 ? 360 : nOpt == 3 ? 320 : 280;
        for (int i = 0; i < nOpt; i++) {
            float x = 800 + (i - (nOpt - 1) / 2f) * gap;
            float f = oFocus[i];
            boolean glow = hint && opt[i] == cur && phase == ASK;
            float shake = (float) Math.sin(oShake[i] * 22) * 12 * oShake[i];
            c.save();
            float kk = 1 + 0.1f * Ui.outBack(f);
            c.scale(kk, kk, X(x), Y(745));
            c.translate(shake * s, 0);
            int col = f > 0.5f ? 0xFFFFFFFF : 0xFFF3ECE8;
            if (glow) {
                float g = 0.5f + 0.5f * (float) Math.sin(time * 6);
                paint.setColor(Color.argb((int) (120 + 100 * g), 255, 255, 140));
                rect.set(X(x - 130), Y(745 - 120), X(x + 130), Y(745 + 120));
                c.drawRoundRect(rect, 50 * s, 50 * s, paint);
            }
            ui.panel(c, x - 112, 745 - 100, x + 112, 745 + 100, 40, col);
            if (f > 0.3f) {
                ui.stroke.setStyle(Paint.Style.STROKE);
                ui.stroke.setStrokeWidth(8 * s);
                ui.stroke.setColor(0xFF7E57C2);
                rect.set(X(x - 112), Y(745 - 100), X(x + 112), Y(745 + 100));
                c.drawRoundRect(rect, 40 * s, 40 * s, ui.stroke);
            }
            if (kind == Data.K_FIND) {
                // 黑影子；答对时那张影子慢慢变成彩色的小动物
                boolean win = phase == GOOD && opt[i] == cur;
                float rv = win ? reveal : 0;
                if (rv < 1) {
                    silPaint.setAlpha((int) (255 * (1 - rv)));
                    float sz = 190 * s;
                    dst.set(X(x) - sz / 2, Y(745 - 6) - sz / 2, X(x) + sz / 2, Y(745 - 6) + sz / 2);
                    c.drawBitmap(optSil[i], null, dst, silPaint);
                }
                if (rv > 0) Beasts.draw(c, opt[i], X(x), Y(745 - 6), 170 * Ui.outBack(rv) * s, time);
            } else {
                drawItem(c, opt[i], X(x), Y(745 - 6), 170 * s, time);
            }
            c.restore();
        }
    }

    // ---------- 找影子：中间彩色小动物，下面三个黑影子

    private void drawFindScene(Canvas c) {
        if (!painted()) {
        paint.setColor(0xFFFFE082);
        rect.set(X(-100), Y(640), X(1700), Y(1100));
        c.drawOval(rect, paint);
        }
        float cx = 800, cy = 390;
        // 小台子
        paint.setColor(Color.argb(60, 0, 0, 0));
        rect.set(X(cx - 180), Y(cy + 160), X(cx + 180), Y(cy + 196));
        c.drawOval(rect, paint);
        float k = Ui.outBack(Ui.clamp(popT / 0.4f));
        // 答对：挤压回弹地跳一下
        float hop = 0, sx = 1, sy = 1;
        if (phase == GOOD) {
            float u = Ui.clamp(phaseT / 0.7f);
            hop = (float) Math.sin(Math.PI * u) * 70;
            float sq = (float) Math.sin(Math.PI * Ui.clamp(phaseT / 0.25f)) * (1 - u);
            sx = 1 + 0.12f * sq; sy = 1 - 0.12f * sq;
        }
        c.save();
        c.scale(sx * k, sy * k, X(cx), Y(cy + 160));
        c.rotate((float) Math.sin(time * 2.4f) * 3, X(cx), Y(cy + 160));
        Beasts.draw(c, cur, X(cx), Y(cy - hop), 320 * s, time);
        c.restore();
        ui.label(c, Beasts.CN[cur], cx, cy + 200 - (phase == GOOD ? 0 : 0), 50, Ui.INK, Color.WHITE, Paint.Align.CENTER);
        drawOptions(c);
        if (state == PLAY && qIndex == 0 && qWrong == 0 && phase == ASK) optionHints(c, "◀ ▶ 选影子", "OK 确定");
    }

    // ---------- 躲猫猫：草丛 / 大树后面只露出一点点

    private void drawPeekScene(Canvas c) {
        if (!painted()) {
        paint.setColor(0xFFA5D6A7);
        rect.set(X(-100), Y(600), X(1700), Y(1100));
        c.drawOval(rect, paint);
        }
        final float size = 360, base = 470;
        float in = Ui.outBack(Ui.clamp(popT / 0.55f));      // 刚出题：从藏好的地方探出来
        float ex = Ui.outCubic(hintK) * size * 0.14f;         // 提示：多露一点
        float wig = (float) Math.sin(time * 2.2f) * 6;        // 一探一探的
        float rv = phase == GOOD ? reveal : 0, jump = Ui.outBack(rv);
        float hop = phase == GOOD ? (float) Math.sin(Math.PI * Ui.clamp(phaseT / 0.65f)) * 90 : 0;
        float rustle = phase == GOOD ? (float) Math.sin(phaseT * 30) * 8 * (1 - Ui.clamp(phaseT / 0.8f)) : 0;
        float ax, ay;
        if (peekV == Data.P_TOP) {
            float top = 430;
            float y0 = base - 0.02f * size - ex + wig;
            ax = 800;
            ay = Ui.lerp(base + 0.55f * size, y0, in);
            if (phase == GOOD) {
                // 从草丛后面蹦到右边来
                ax = Ui.lerp(800, 1330, jump);
                ay = Ui.lerp(y0, base, Ui.outCubic(rv)) - hop * 1.6f;
            }
            c.save();
            if (phase != GOOD) { rect.set(X(470), Y(-100), X(1130), Y(top + 40)); c.clipRect(rect); }
            Beasts.draw(c, cur, X(ax), Y(ay), size * s, time);
            c.restore();
            drawBush(c, 460, top, 1140, 622, rustle);   // 下沿原来 660，选项卡片顶 645（聚焦 635）会压住草丛底边
            if (phase == ASK) qMark(c, 1090, top - 70);
        } else {
            boolean head = peekV == Data.P_HEAD;
            float tl = head ? 560 : 800, tr = head ? 800 : 1040;
            float x0 = head ? tr - 0.08f * size + ex + wig : tl + 0.08f * size - ex - wig;
            float hide = head ? tr - 0.55f * size : tl + 0.55f * size;
            ax = Ui.lerp(hide, x0, in);
            ay = base;
            if (phase == GOOD) {
                float out = head ? tr + 0.5f * size + 30 : tl - 0.5f * size - 30;
                ax = Ui.lerp(x0, out, jump);
                ay = base - hop;
            }
            c.save();
            if (phase != GOOD) {
                if (head) rect.set(X(tr - 40), Y(-100), X(1700), Y(1000));
                else rect.set(X(-100), Y(-100), X(tl + 40), Y(1000));
                c.clipRect(rect);
            }
            Beasts.draw(c, cur, X(ax), Y(ay), size * s, time);
            c.restore();
            drawTree(c, tl, tr, rustle);
            // 插画大树的树冠宽 ±206，问号放到树冠外面
            float qx = Pics.prop("tree.webp") != null ? (head ? treeX(tr) - 206 - 55 : treeX(tr) + 206 + 55) : (head ? tl - 70 : tr + 70);
            if (phase == ASK) qMark(c, qx, 300);
        }
        drawOptions(c);
        if (state == PLAY && qIndex == 0 && qWrong == 0 && phase == ASK) optionHints(c, "◀ ▶ 猜是谁", "OK 确定");
    }

    /** 插画大树的中心 x：探头（树在左，tr = 800）时树干右边贴 800，露尾巴时树干左边贴 800。 */
    private static float treeX(float tr) { return tr <= 800.5f ? 800 - 78 : 800 + 83; }

    private void qMark(Canvas c, float x, float y) {
        float b = (float) Math.sin(time * 4) * 6;
        ui.label(c, "?", x, y + b, 90, 0xFFFFFFFF, 0xFF43A047, Paint.Align.CENTER);
    }

    /** 带描边的圆（虚拟坐标）。 */
    private void ring(Canvas c, float x, float y, float r, int col) {
        paint.setColor(col);
        c.drawCircle(X(x), Y(y), r * s, paint);
    }

    private void drawBush(Canvas c, float l, float top, float r, float bottom, float shake) {
        c.save();
        c.translate(shake * s, 0);
        // 插画草丛：宽 660（比代码画的窄 20），宽高比约 3.4 → 上沿约 435：
        // 盖得住小动物被裁掉的那条边（top + 40 = 470），小老鼠这种矮的也多露出一点
        if (Pics.drawProp(c, "bush.webp", X((l + r) / 2), Y(bottom + 6), (r - l - 20) * s)) { c.restore(); return; }
        int nB = 7;
        float step = (r - l - 100) / (nB - 1);
        float o = 5;
        // 先画一圈描边，再填色，连成一整团
        for (int pass = 0; pass < 2; pass++) {
            int col = pass == 0 ? Toon.OUTLINE : 0xFF4CAF50;
            float g = pass == 0 ? o : 0;
            for (int i = 0; i < nB; i++) {
                float x = l + 50 + i * step, y = top + 34 + (i % 2) * 14;
                ring(c, x, y, 62 + g, i % 2 == 0 ? col : (pass == 0 ? col : 0xFF43A047));
            }
            paint.setColor(col);
            rect.set(X(l - g), Y(top + 40 - g), X(r + g), Y(bottom + g));
            c.drawRoundRect(rect, 50 * s, 50 * s, paint);
        }
        paint.setColor(Color.argb(60, 0, 40, 0));
        rect.set(X(l + 6), Y(bottom - 70), X(r - 6), Y(bottom - 4));
        c.drawRoundRect(rect, 40 * s, 40 * s, paint);
        for (int i = 0; i < nB; i += 2) {
            float x = l + 50 + i * step;
            paint.setColor(Color.argb(80, 255, 255, 255));
            rect.set(X(x - 34), Y(top + 4), X(x + 4), Y(top + 22));
            c.drawOval(rect, paint);
        }
        // 小花
        for (int i = 0; i < 4; i++) {
            float x = l + 110 + i * (r - l - 220) / 3, y = top + 110 + (i % 2) * 70;
            ring(c, x, y, 13, 0xFFFFFFFF);
            ring(c, x, y, 6, i % 2 == 0 ? 0xFFFFCA28 : 0xFFF06292);
        }
        c.restore();
    }

    private void drawTree(Canvas c, float tl, float tr, float shake) {
        float cx = (tl + tr) / 2;
        c.save();
        c.translate(shake * s, 0);
        // 插画大树（tree.webp 751×1000，按 0.55 缩放：宽 413、高 550，树根底在 632，树冠顶约 82，不压顶上的进度点）。
        // 小动物总在 x = 800 这条边探出来：探头时树干右边贴 800，露尾巴时树干左边贴 800。
        // 树干最窄处（树冠下面）离图中心：右 78、左 83（已按 0.55 换算）。
        if (painted()) {
            if (Pics.drawProp(c, "tree.webp", X(treeX(tr)), Y(632), 413 * s)) { c.restore(); return; }
        }
        // 树干
        float o = 5 * s;
        paint.setColor(Toon.OUTLINE);
        // 树干下沿原来 650：选项卡片顶 645（聚焦放大到 635）压在树根上，改到 622 留出一条地面
        float tb = 622;
        rect.set(X(tl) - o, Y(200) - o, X(tr) + o, Y(tb) + o);
        c.drawRoundRect(rect, 40 * s, 40 * s, paint);
        paint.setColor(0xFF8D6E63);
        rect.set(X(tl), Y(200), X(tr), Y(tb));
        c.drawRoundRect(rect, 40 * s, 40 * s, paint);
        paint.setColor(Color.argb(50, 0, 0, 0));
        rect.set(X(tr - 60), Y(210), X(tr - 8), Y(tb - 10));
        c.drawRoundRect(rect, 26 * s, 26 * s, paint);
        ui.stroke.setStyle(Paint.Style.STROKE);
        ui.stroke.setStrokeWidth(6 * s);
        ui.stroke.setColor(0xFF6D4C41);
        c.drawLine(X(cx - 50), Y(300), X(cx - 40), Y(380), ui.stroke);
        c.drawLine(X(cx + 30), Y(440), X(cx + 44), Y(530), ui.stroke);
        c.drawLine(X(cx - 20), Y(560), X(cx - 30), Y(610), ui.stroke);
        rect.set(X(cx - 34), Y(470), X(cx + 6), Y(520));
        c.drawOval(rect, ui.stroke);
        // 树冠（在小动物头顶上面，不挡它）
        float[] bx = {cx - 150, cx - 60, cx + 60, cx + 150, cx};
        float[] by = {150, 100, 100, 150, 60};
        float[] br = {90, 100, 100, 90, 100};
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < bx.length; i++) ring(c, bx[i], by[i], br[i] + (pass == 0 ? 5 : 0), pass == 0 ? Toon.OUTLINE : (i % 2 == 0 ? 0xFF43A047 : 0xFF4CAF50));
        }
        paint.setColor(Color.argb(80, 255, 255, 255));
        rect.set(X(cx - 90), Y(30), X(cx - 30), Y(56));
        c.drawOval(rect, paint);
        ring(c, cx + 110, 130, 12, 0xFFE53935);
        ring(c, cx - 120, 170, 12, 0xFFE53935);
        c.restore();
    }

    // ---------- 家

    private void drawZone(Canvas c, int i) {
        float l = zone[i][0], t = zone[i][1], r = zone[i][2], b = zone[i][3];
        float cx = (l + r) / 2, cy = (t + b) / 2;
        int kind = homes[i];
        boolean glow = hint && i == ansZone && phase == ASK;
        float f = zFocus[i];
        float shake = (float) Math.sin(zShake[i] * 22) * 10 * zShake[i];
        float bn = (float) Math.sin(Math.PI * Ui.clamp(zBounce[i])) * 0.06f;
        c.save();
        c.translate(shake * s, 0);
        c.scale(1 + bn + 0.03f * f, 1 + bn + 0.03f * f, X(cx), Y(cy));
        if (f > 0.02f || glow) {
            float g = glow ? 0.5f + 0.5f * (float) Math.sin(time * 6) : 0;
            paint.setColor(Color.argb((int) (110 * f + (glow ? 90 + 80 * g : 0)), 255, 255, 170));
            rect.set(X(l - 22), Y(t - 22), X(r + 22), Y(b + 22));
            c.drawRoundRect(rect, 70 * s, 70 * s, paint);
        }
        int base = kind == Data.Z_POND ? 0xFF81D4FA : kind == Data.Z_SKY ? 0xFFB3E5FC : kind == Data.Z_FOREST ? 0xFF81C784 : kind == Data.Z_FARM ? 0xFFFFE0B2
                : kind == Data.Z_GROUND ? 0xFFD7B98E : kind == Data.Z_GRASS ? 0xFFAED581 : 0xFFFFCDD2;
        ui.panel(c, l, t, r, b, 60, base);
        float w = r - l, h = b - t;
        // 手绘的家：铺满面板（圆角裁切）；没图时画原来的代码装饰
        if (!Pics.home(c, kind, X(l), Y(t), X(r), Y(b), 60 * s))
        switch (kind) {
            case Data.Z_POND: decoPond(c, cx, cy, w, h); break;
            case Data.Z_SKY: decoSky(c, cx, cy, w, h); break;
            case Data.Z_FOREST: decoForest(c, cx, cy, w, h); break;
            case Data.Z_FARM: decoFarm(c, cx, cy, w, h); break;
            case Data.Z_GROUND: decoGround(c, cx, cy, w, h); break;
            case Data.Z_GRASS: decoGrass(c, cx, cy, w, h); break;
            default: decoMeat(c, cx, cy, w, h); break;
        }
        String nm = (kind == Data.Z_SKY && lv == 2) ? "会飞" : Data.ZONE_NAME[kind];
        ui.label(c, nm, cx, t + 62, 52, Color.WHITE, Toon.dark(base, 0.45f), Paint.Align.CENTER);
        c.restore();
        if (glow) {
            float bob = (float) Math.sin(time * 6) * 8;
            ui.label(c, "▼", cx, t - 24 + bob, 50, 0xFFFF7043, Color.WHITE, Paint.Align.CENTER);
        }
    }

    private void blob(Canvas c, float x, float y, float rx, float ry, int col) {
        rect.set(X(x - rx), Y(y - ry), X(x + rx), Y(y + ry));
        paint.setColor(col);
        c.drawOval(rect, paint);
    }

    private void decoPond(Canvas c, float cx, float cy, float w, float h) {
        blob(c, cx, cy + h * 0.12f, w * 0.4f, h * 0.3f, 0xFF4FC3F7);
        blob(c, cx, cy + h * 0.14f, w * 0.34f, h * 0.24f, 0xFF29B6F6);
        float rip = (time * 0.6f) % 1;
        ui.stroke.setStyle(Paint.Style.STROKE);
        ui.stroke.setStrokeWidth(4 * s);
        ui.stroke.setColor(Color.argb((int) (160 * (1 - rip)), 255, 255, 255));
        rect.set(X(cx - w * 0.2f * (0.4f + rip)), Y(cy + h * 0.14f - h * 0.12f * (0.4f + rip)), X(cx + w * 0.2f * (0.4f + rip)), Y(cy + h * 0.14f + h * 0.12f * (0.4f + rip)));
        c.drawOval(rect, ui.stroke);
        blob(c, cx - w * 0.22f, cy + h * 0.2f, 40, 16, 0xFF66BB6A);
        blob(c, cx + w * 0.2f, cy + h * 0.1f, 34, 14, 0xFF81C784);
        blob(c, cx - w * 0.22f, cy + h * 0.18f, 9, 6, 0xFFF48FB1);
        for (int k = 0; k < 3; k++) {
            float x = cx + w * 0.4f + k * 0 + (k - 1) * 18;
            ui.stroke.setColor(0xFF558B2F);
            ui.stroke.setStrokeWidth(5 * s);
            c.drawLine(X(x), Y(cy + h * 0.34f), X(x + (k - 1) * 4), Y(cy + h * 0.06f - k * 8), ui.stroke);
            blob(c, x + (k - 1) * 4, cy + h * 0.06f - k * 8, 7, 14, 0xFF8D6E63);
        }
    }

    private void decoSky(Canvas c, float cx, float cy, float w, float h) {
        blob(c, cx + w * 0.3f, cy - h * 0.1f, 36, 36, 0xFFFFEE58);
        ui.cloud(c, cx - w * 0.2f, cy + h * 0.15f, 180, 230);
        ui.cloud(c, cx + w * 0.18f, cy + h * 0.28f, 130, 200);
        ui.cloud(c, cx - w * 0.3f, cy - h * 0.1f, 90, 180);
    }

    private void tree(Canvas c, float x, float y, float sz, int col) {
        paint.setColor(0xFF8D6E63);
        rect.set(X(x - sz * 0.08f), Y(y), X(x + sz * 0.08f), Y(y + sz * 0.4f));
        c.drawRect(rect, paint);
        paint.setColor(Toon.OUTLINE);
        blob(c, x, y - sz * 0.15f, sz * 0.4f + 3, sz * 0.4f + 3, Toon.OUTLINE);
        blob(c, x, y - sz * 0.15f, sz * 0.4f, sz * 0.4f, col);
        blob(c, x - sz * 0.14f, y - sz * 0.28f, sz * 0.1f, sz * 0.07f, Color.argb(80, 255, 255, 255));
    }

    private void decoForest(Canvas c, float cx, float cy, float w, float h) {
        tree(c, cx - w * 0.28f, cy + h * 0.1f, 150, 0xFF2E7D32);
        tree(c, cx + w * 0.02f, cy + h * 0.16f, 190, 0xFF388E3C);
        tree(c, cx + w * 0.3f, cy + h * 0.12f, 140, 0xFF43A047);
    }

    private void decoFarm(Canvas c, float cx, float cy, float w, float h) {
        float bx = cx - w * 0.12f, by = cy + h * 0.2f;
        paint.setColor(Toon.OUTLINE);
        rect.set(X(bx - 88), Y(by - 74), X(bx + 88), Y(by + 52));
        c.drawRect(rect, paint);
        paint.setColor(0xFFE53935);
        rect.set(X(bx - 84), Y(by - 70), X(bx + 84), Y(by + 48));
        c.drawRect(rect, paint);
        paint.setColor(0xFF8D4F1B);
        ui.path.reset();
        ui.path.moveTo(X(bx - 104), Y(by - 66)); ui.path.lineTo(X(bx), Y(by - 130)); ui.path.lineTo(X(bx + 104), Y(by - 66)); ui.path.close();
        c.drawPath(ui.path, paint);
        paint.setColor(Color.WHITE);
        rect.set(X(bx - 30), Y(by - 14), X(bx + 30), Y(by + 48));
        c.drawRect(rect, paint);
        ui.stroke.setStyle(Paint.Style.STROKE);
        ui.stroke.setStrokeWidth(5 * s);
        ui.stroke.setColor(0xFFE53935);
        c.drawLine(X(bx - 30), Y(by - 14), X(bx + 30), Y(by + 48), ui.stroke);
        c.drawLine(X(bx + 30), Y(by - 14), X(bx - 30), Y(by + 48), ui.stroke);
        // 草垛
        blob(c, cx + w * 0.3f, cy + h * 0.28f, 58, 40, 0xFFFFD54F);
        blob(c, cx + w * 0.3f, cy + h * 0.2f, 40, 28, 0xFFFFCA28);
        // 篱笆
        ui.stroke.setColor(0xFFA1887F);
        ui.stroke.setStrokeWidth(8 * s);
        for (int k = 0; k < 6; k++) c.drawLine(X(cx - w * 0.44f + k * 36), Y(cy + h * 0.34f), X(cx - w * 0.44f + k * 36), Y(cy + h * 0.44f), ui.stroke);
        c.drawLine(X(cx - w * 0.44f), Y(cy + h * 0.37f), X(cx - w * 0.44f + 5 * 36), Y(cy + h * 0.37f), ui.stroke);
    }

    private void decoGround(Canvas c, float cx, float cy, float w, float h) {
        for (int k = 0; k < 7; k++) {
            float x = cx - w * 0.36f + k * w * 0.12f, y = cy + h * (0.14f + (k % 3) * 0.1f);
            ui.stroke.setStyle(Paint.Style.STROKE);
            ui.stroke.setStrokeWidth(5 * s);
            ui.stroke.setColor(0xFF7CB342);
            c.drawLine(X(x), Y(y), X(x - 10), Y(y - 26), ui.stroke);
            c.drawLine(X(x), Y(y), X(x), Y(y - 32), ui.stroke);
            c.drawLine(X(x), Y(y), X(x + 10), Y(y - 26), ui.stroke);
        }
        blob(c, cx - w * 0.2f, cy + h * 0.32f, 12, 12, 0xFFF48FB1);
        blob(c, cx + w * 0.22f, cy + h * 0.3f, 12, 12, 0xFFFFF59D);
        blob(c, cx + w * 0.02f, cy + h * 0.36f, 40, 24, 0xFF9E9E9E);
    }

    private void decoGrass(Canvas c, float cx, float cy, float w, float h) {
        for (int k = 0; k < 9; k++) {
            float x = cx - w * 0.38f + k * w * 0.095f, y = cy + h * (0.16f + (k % 3) * 0.1f);
            ui.stroke.setStyle(Paint.Style.STROKE);
            ui.stroke.setStrokeWidth(7 * s);
            ui.stroke.setColor(k % 2 == 0 ? 0xFF558B2F : 0xFF689F38);
            float sw = (float) Math.sin(time * 2 + k) * 6;
            c.drawLine(X(x), Y(y + 30), X(x - 14 + sw), Y(y - 40), ui.stroke);
            c.drawLine(X(x), Y(y + 30), X(x + sw), Y(y - 52), ui.stroke);
            c.drawLine(X(x), Y(y + 30), X(x + 14 + sw), Y(y - 40), ui.stroke);
        }
    }

    private void decoMeat(Canvas c, float cx, float cy, float w, float h) {
        Things.draw(c, Things.DRUMSTICK, X(cx - 70), Y(cy + h * 0.2f), 150 * s);
        Things.draw(c, Things.STEAK, X(cx + 80), Y(cy + h * 0.24f), 130 * s);
    }
}
