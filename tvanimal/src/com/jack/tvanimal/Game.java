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
 * 动物朋友：6 个小关。
 * 前 4 关「送回家」：用方向键带着小动物走，走到对的家（池塘 / 蓝天 / 森林 / 农场 / 草地 / 肉肉……）按 OK 放下。
 * 后 2 关「谁的影子」：黑黑的影子是谁？◀ ▶ 选一张图，OK 确定。
 * 放错了小动物会轻轻弹回来，连错两次对的家会亮起来。宝宝模式：每关 5 题，影子只有两个选项，只有 3 个关。
 */
final class Game extends Shell {
    private static final int ASK = 0, GOOD = 1, BACK = 2;
    private static final float HOME_X = 800, HOME_Y = 540;

    private final float[][] zone = new float[4][4];
    private final float[] zFocus = new float[4], zShake = new float[4], zBounce = new float[4];
    private final int[] list = new int[10], listZone = new int[10];
    private final int[] opt = new int[4];
    private final float[] oShake = new float[4], oFocus = new float[4];
    private int lv, nH, n, qIndex, phase, qWrong, mistakes, cur, ansZone, over = -1, hitZone, nOpt, sel, selOld;
    private int[] homes;
    private boolean shadow, hint;
    private float ax = HOME_X, ay = HOME_Y, vx, vy, face = 1, phaseT, popT = 9, cheerT = 9, hintK, sayT = 9, sayDur = 2, wob, scaleNow = 1, reveal, selShown;
    private String say = "";
    private Bitmap sil;
    private Canvas silCanvas;
    private final Paint silPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();

    Game(Context ctx) {
        super(ctx, "animal", KidCare.baby() ? 3 : 6);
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
        Beasts.draw(c, Data.LV_ICON[real(i)], ui.X(x), ui.Y(y), size * s, time);
    }

    // ------------------------------------------------------------ 流程

    @Override
    void startRound(int level) {
        lv = real(level);
        shadow = lv >= 4;
        n = baby ? 5 : 8;
        qIndex = 0; mistakes = 0;
        if (!shadow) {
            homes = Data.HOMES[lv];
            nH = homes.length;
            layoutZones();
            Data.pickZoned(lv, n, random, list, listZone);
        } else {
            nOpt = baby ? 2 : lv == 4 ? 3 : 4;
            if (sil == null) { sil = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888); silCanvas = new Canvas(sil); }
            Data.shadowList(n, random, list);
        }
        for (int i = 0; i < 4; i++) { zFocus[i] = zShake[i] = zBounce[i] = 0; oShake[i] = 0; oFocus[i] = 0; }
        beginQuestion();
        say(shadow ? "黑黑的影子，是谁呢？" : "送小动物回家！", 3f);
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
            ansZone = Data.options(cur, nOpt, random, opt);
            sel = nOpt / 2; selShown = sel;
            for (int i = 0; i < 4; i++) { oShake[i] = 0; }
            Beasts.pose(cur, Toon.IDLE);
            sil.eraseColor(0);
            Beasts.draw(silCanvas, cur, 150, 150, 270, 0);
        } else {
            ansZone = listZone[qIndex];
        }
    }

    private void say(String t, float d) { say = t; sayT = 0; sayDur = d; }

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
            say(shadow ? "看看它的样子～" : "试试这个家！", 2.4f);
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
            reveal = Math.min(1, phaseT / 0.5f);
        }
        if (phase == GOOD && phaseT > 1.5f) nextQuestion();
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
            say("是" + Beasts.CN[cur] + "！", 1.6f);
        } else {
            oShake[sel] = 1;
            qWrong++; mistakes++;
            sound(Sfx.OOPS);
            say("再看看～", 1.4f);
        }
    }

    // ------------------------------------------------------------ 绘制

    @Override
    void drawScene(Canvas c) {
        if (state == TITLE) { drawTitleScene(c); return; }
        boolean day = !shadow;
        ui.sky(c, day ? 0xFFB3E5FC : 0xFFD1C4E9, day ? 0xFFE8F5E9 : 0xFFF3E5F5);
        ui.cloud(c, 700 + (time * 10) % 1900 - 300, 130, 190, 150);
        if (shadow) { drawShadowScene(c); drawSay(c); return; }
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
        if (state == PLAY && qIndex == 0 && qWrong == 0 && phase == ASK) ui.hints(c, 880, "◀▶▲▼ 带它走", "OK 放下");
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

    private void drawTitleScene(Canvas c) {
        ui.sky(c, 0xFFB3E5FC, 0xFFE8F5E9);
        ui.cloud(c, 400 + (time * 10) % 1900 - 300, 160, 200, 170);
        paint.setColor(0xFFA5D6A7);
        rect.set(X(-100), Y(700), X(1700), Y(1100));
        c.drawOval(rect, paint);
        int[] ids = {Beasts.CAT, Beasts.ELEPHANT, Beasts.BIRD, Beasts.PIG, Beasts.FISH};
        for (int i = 0; i < ids.length; i++) {
            float x = 200 + i * 300, y = 760 - Math.abs((float) Math.sin(time * 2.2f + i)) * 24;
            Beasts.draw(c, ids[i], X(x), Y(y - 90), 190 * s, time);
        }
    }

    private void drawShadowScene(Canvas c) {
        paint.setColor(0xFFC5E1A5);
        rect.set(X(-100), Y(640), X(1700), Y(1100));
        c.drawOval(rect, paint);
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
            Beasts.draw(c, cur, X(cx), Y(cy), size * 0.9f * kk * s, time);
        } else {
            // 问号
            float b = (float) Math.sin(time * 4) * 6;
            ui.label(c, "?", cx + 150, cy - 130 + b, 90, 0xFFFFFFFF, 0xFF7E57C2, Paint.Align.CENTER);
        }
        // 选项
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
            Beasts.draw(c, opt[i], X(x), Y(745 - 6), 170 * s, time);
            c.restore();
        }
        if (phase == GOOD) ui.label(c, Beasts.EN[cur], 800, 630, 56, 0xFF6D4C41, Color.WHITE, Paint.Align.CENTER);
        if (state == PLAY && qIndex == 0 && qWrong == 0 && phase == ASK) ui.hints(c, 880, "◀ ▶ 选一个", "OK 确定");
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
