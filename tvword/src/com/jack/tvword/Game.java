package com.jack.tvword;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * 单词乐园：气球带着英语单词飘上来，用准星戳破和图片对得上的那一个；
 * 戳对了，字母一个个蹦出来「拼」给你看。戳错了气球只会晃一晃，连错两次会亮起来提示。
 * 六个章节：动物、水果、颜色、数字、身体、家里。宝宝模式：只有前三章、两个大气球、飘得更慢。
 */
final class Game extends Shell {
    private static final int[] BALLOON = {0xFFEF5350, 0xFF42A5F5, 0xFF66BB6A, 0xFFAB47BC, 0xFFFF9800};
    private static final String[] PRAISE = {"真棒！", "答对啦！", "好厉害！", "就是它！"};

    private static final int ASK = 0, SPELL = 1;
    private static final float TOP = 250, BOT = 1010;

    private final Critter pal = Critter.slime();
    private final int[] bw = new int[4];            // 每个气球上的词（在章节里的序号）
    private final float[] bOff = new float[4], bPh = new float[4], bShake = new float[4], bPop = new float[4], bX = new float[4], bY = new float[4], bK = new float[4];
    private final boolean[] bGone = new boolean[4];
    private final int[] bag = new int[16];
    private int ch, nBal, bagN, bagPos, qIndex, cur, phase, qWrong, mistakes, lastWord = -1, correctBal;
    private float rx = 800, ry = 600, vx, vy, pulse, phaseT, cheerT = 9, palT = 9, hintK, picBob, sayT = 9, sayDur = 2;
    private boolean hint;
    private String say = "";
    private String curWord = "";

    Game(Context ctx) {
        super(ctx, "word", KidCare.baby() ? 3 : 6);
        pal.lookFront = true;
    }

    private int chapterOf(int lv) { return lv; }

    @Override String gameTitle() { return "单词乐园"; }
    @Override String levelName(int i) { return Data.CH_NAME[chapterOf(i)]; }
    @Override int accent() { return 0xFF42A5F5; }
    @Override int titleColor() { return 0xFF1E88E5; }

    @Override
    void levelIcon(Canvas c, int i, float x, float y, float size, int a) {
        int k = chapterOf(i);
        float cx = ui.X(x), cy = ui.Y(y), sz = size * s;
        drawPic(c, k, k == 3 ? 4 : 0, cx, cy, sz, 0);
    }

    /** 画第 wi 个词的小图（屏幕像素）。 */
    private void drawPic(Canvas c, int k, int wi, float cx, float cy, float sz, float t) {
        int a = Data.ART[k][wi];
        switch (k) {
            case 0: Beasts.draw(c, a, cx, cy, sz, t); break;
            case 2: Things.drop(c, cx, cy, sz, a); break;
            case 3: Things.stars(c, cx, cy, sz, a, 0xFFFFCA28); break;
            default: Things.draw(c, a, cx, cy, sz); break;
        }
    }

    // ------------------------------------------------------------ 流程

    @Override
    void startRound(int lv) {
        ch = chapterOf(lv);
        nBal = baby ? 2 : (lv < 2 ? 3 : 4);
        int total = Math.min(Data.WORDS[ch].length, baby ? 6 : 10);
        int[] b = Data.bag(ch, lastWord, random);
        System.arraycopy(b, 0, bag, 0, b.length);
        bagN = total;
        qIndex = 0; mistakes = 0;
        nextWord();
        rx = 800; ry = 620; vx = vy = 0;
        say("戳破和图片一样的气球！", 3f);
    }

    private void nextWord() {
        cur = bag[qIndex];
        lastWord = cur;
        curWord = Data.WORDS[ch][cur];
        phase = ASK; phaseT = 0; qWrong = 0; hint = false; hintK = 0;
        // 气球上的词：一个对的 + 几个别的，位置随机
        int[] pick = new int[nBal];
        Data.balloons(ch, cur, nBal, random, pick);
        for (int i = 0; i < nBal; i++) {
            bw[i] = pick[i];
            if (pick[i] == cur) correctBal = i;
            bGone[i] = false; bPop[i] = 0; bShake[i] = 0;
            bPh[i] = random.nextFloat() * 6.28f;
            // 错开高度，一开始就有气球在画面里
            bOff[i] = 120 + ((i * 0.37f + random.nextFloat() * 0.25f) % 1f) * (BOT - TOP - 160);
        }
        // 对的那个别刚好在最底下
        bOff[correctBal] = 260 + random.nextFloat() * 160;
    }

    private void say(String t, float dur) { say = t; sayT = 0; sayDur = dur; }

    @Override int roundTotal() { return bagN; }
    @Override int roundDone() { return qIndex + (phase == SPELL ? 1 : 0); }

    private float laneX(int i) {
        float span = nBal == 2 ? 520 : nBal == 3 ? 940 : 1100;
        return 800 + (i - (nBal - 1) / 2f) * (span / Math.max(1, nBal - 1));
    }

    private float speed() { return baby ? 26 : 44; }

    // ------------------------------------------------------------ 更新

    @Override
    void updateIdle(float dt) {
        Beasts.tick(dt);
        pal.update(dt);
        cheerT += dt; palT += dt; sayT += dt; pulse = Math.max(0, pulse - dt * 4);
        pal.pose = cheerT < 1.4f ? Toon.HAPPY : Toon.IDLE;
        if (cheerT < 0.05f) pal.land(1);
        if (ch == 0 && state != TITLE) Beasts.pose(Data.ART[0][cur], cheerT < 1.4f ? Toon.HAPPY : Toon.IDLE);
        // 气球的位置
        if (state == PLAY) {
            for (int i = 0; i < nBal; i++) {
                bShake[i] = Math.max(0, bShake[i] - dt * 1.6f);
                if (bGone[i]) bPop[i] += dt;
                float sp = speed() * (phase == SPELL ? 2.4f : 1);
                bOff[i] += sp * dt;
                float cyc = bOff[i] % (BOT - TOP);
                float y = BOT - cyc;
                if (hint && i == correctBal && phase == ASK) {
                    hintK = Math.min(1, hintK + dt * 0.8f);
                    y = Ui.lerp(y, 560, Ui.outCubic(hintK));
                }
                bY[i] = y;
                bX[i] = laneX(i) + (float) Math.sin(time * 0.9f + bPh[i]) * 24;
                bK[i] = Ui.clamp((BOT - y) / 140f) * Ui.clamp((y - TOP + 40) / 120f);
                if (phase == SPELL && !bGone[i]) bK[i] = Math.max(0, bK[i] - phaseT * 1.2f);
            }
        }
    }

    @Override
    void updateRound(float dt) {
        phaseT += dt;
        // 准星：按住方向键加速，松开滑一小段
        float tx = dirX() * 640, ty = dirY() * 640;
        vx = Ui.approach(vx, tx, tx == 0 ? 9 : 6, dt);
        vy = Ui.approach(vy, ty, ty == 0 ? 9 : 6, dt);
        rx = Math.max(70, Math.min(1530, rx + vx * dt));
        ry = Math.max(170, Math.min(860, ry + vy * dt));
        if (!hint && phase == ASK && qWrong >= 2) { hint = true; hintK = 0; say("看，是这一个！", 2.4f); }
        if (phase == SPELL) {
            float done = curWord.length() * 0.3f + 1.6f;
            if (phaseT > done) {
                qIndex++;
                if (qIndex >= bagN) {
                    int st = mistakes <= 1 ? 3 : mistakes <= 4 ? 2 : 1;
                    finishRound(st);
                } else nextWord();
            }
        }
    }

    private int spelled;

    @Override
    boolean roundKey(int k) {
        if (isOk(k) && phase == ASK) { fire(); return true; }
        return false;
    }

    private void fire() {
        pulse = 1;
        sound(Sfx.THROW);
        int best = -1;
        float bd = 1e9f;
        float rad = baby ? 1.25f : 1f;
        for (int i = 0; i < nBal; i++) {
            if (bGone[i] || bK[i] < 0.8f) continue;
            float dx = (rx - bX[i]) / (150 * rad), dy = (ry - (bY[i] - 20)) / (105 * rad);
            float d = dx * dx + dy * dy;
            if (d < 1 && d < bd) { bd = d; best = i; }
        }
        if (best < 0) { ui.fx.burst(rx, ry, 0xFFFFFFFF, 5, Ui.Fx.DOT); return; }
        if (best == correctBal) {
            bGone[best] = true; bPop[best] = 0;
            ui.fx.burst(bX[best], bY[best] - 20, BALLOON[best % BALLOON.length], 18);
            ui.fx.burst(bX[best], bY[best] - 20, 0xFFFFFFFF, 8, Ui.Fx.CONFETTI);
            sound(Sfx.POP);
            sound(Sfx.RIGHT);
            phase = SPELL; phaseT = 0; spelled = 0;
            cheerT = 0;
            say(PRAISE[random.nextInt(PRAISE.length)], 1.6f);
        } else {
            bShake[best] = 1;
            qWrong++; mistakes++;
            sound(Sfx.OOPS);
            pal.poke();
            say(qWrong >= 2 ? "看，是这一个！" : "再找找看～", 1.6f);
        }
    }

    // ------------------------------------------------------------ 绘制

    private final Path hill = new Path(), gp = new Path();

    private void drawBackdrop(Canvas c) {
        ui.sky(c, 0xFFB3E5FC, 0xFFE1F5FE);
        ui.cloud(c, 260 + (time * 14) % 1900 - 200, 190, 220, 200);
        ui.cloud(c, 1000 + (time * 9) % 1900 - 500, 120, 170, 170);
        ui.cloud(c, 1500 - (time * 6) % 1900 + 200, 300, 200, 150);
        paint.setColor(0xFFC5E1A5);
        hill.reset();
        hill.moveTo(X(0), Y(900));
        for (float x = 0; x <= W; x += 25) hill.lineTo(X(x), Y(760 - 46 * (float) Math.sin(x / 260 + 0.8f)));
        hill.lineTo(X(W), Y(900)); hill.close();
        c.drawPath(hill, paint);
        paint.setColor(0xFF9CCC65);
        rect.set(X(-200), Y(830), X(1800), Y(1200));
        c.drawOval(rect, paint);
    }

    @Override
    void drawScene(Canvas c) {
        drawBackdrop(c);
        // 小伙伴
        float bob = state == PLAY ? 0 : 0;
        pal.draw(c, X(170), Y(850) + bob, 200 * s);
        if (state == TITLE) {
            for (int i = 0; i < 4; i++) {
                float x = 320 + i * 320, y = 640 - ((time * 40 + i * 190) % 640) + 200;
                drawBalloon(c, x + (float) Math.sin(time + i) * 20, y, 1, i, "ABCD".substring(i, i + 1), 0, false);
            }
            return;
        }
        for (int i = 0; i < nBal; i++) {
            if (bK[i] <= 0.01f) continue;
            if (bGone[i] && bPop[i] > 0.01f) continue;
            boolean glow = hint && i == correctBal && phase == ASK;
            drawBalloon(c, bX[i], bY[i], bK[i], i, Data.WORDS[ch][bw[i]], bShake[i], glow);
        }
        // 图片卡
        float pk = 1;
        if (cheerT < 0.6f) pk = 1 + 0.18f * (float) Math.sin(Math.PI * Ui.clamp(cheerT / 0.45f));
        c.save();
        c.scale(pk, pk, X(800), Y(220));
        ui.panel(c, 630, 96, 970, 346, 44, Color.WHITE);
        Beasts.pose(ch == 0 ? Data.ART[0][cur] : 0, cheerT < 1.4f ? Toon.HAPPY : Toon.IDLE);
        drawPic(c, ch, cur, X(800), Y(214), 190 * s, time);
        if (ch == 3) ui.label(c, String.valueOf(Data.ART[3][cur]), 920, 320, 60, 0xFFFF7043, Color.WHITE, Paint.Align.CENTER);
        c.restore();
        if (state != PLAY) return;
        if (phase == SPELL) drawSpell(c);
        if (phase == ASK) drawReticle(c);
        // 小伙伴说话
        if (sayT < sayDur) {
            float k = Ui.outBack(sayT / 0.25f) * (1 - Ui.inCubic(Ui.clamp((sayT - sayDur + 0.3f) / 0.3f)));
            if (k > 0.02f) {
                c.save();
                float by = phase == SPELL ? 470 : 720, bxx = phase == SPELL ? 800 : 440;
                c.scale(k, k, X(bxx), Y(by));
                prompt(c, say, bxx, by, 44, 0xFF1E88E5);
                c.restore();
            }
        }
        if (state == PLAY && qIndex == 0 && phase == ASK && qWrong == 0) ui.hints(c, 872, "◀▶▲▼ 移动准星", "OK 戳破");
    }

    private void drawBalloon(Canvas c, float x, float y, float k, int i, String word, float shake, boolean glow) {
        float rot = (float) Math.sin(time * 1.3f + i) * 3 + (float) Math.sin(shake * 18) * 10 * shake;
        float cx = X(x), cy = Y(y);
        c.save();
        c.translate(0, 0);
        c.scale(k, k, cx, cy);
        c.rotate(rot, cx, Y(y + 100));
        int col = BALLOON[i % BALLOON.length];
        if (glow) {
            float g = 0.5f + 0.5f * (float) Math.sin(time * 6);
            paint.setColor(Color.argb((int) (90 + 90 * g), 255, 255, 120));
            rect.set(cx - 180 * s, cy - 140 * s, cx + 180 * s, cy + 100 * s);
            c.drawOval(rect, paint);
        }
        // 绳子
        ui.stroke.setStrokeWidth(4 * s);
        ui.stroke.setColor(0xFF78909C);
        ui.stroke.setStyle(Paint.Style.STROKE);
        gp.reset();
        gp.moveTo(cx, cy + 96 * s);
        gp.quadTo(cx - 24 * s, cy + 140 * s, cx + 4 * s, cy + 176 * s);
        gp.quadTo(cx + 24 * s, cy + 206 * s, cx, cy + 236 * s);
        c.drawPath(gp, ui.stroke);
        // 球身
        float o = 4.5f * s;
        paint.setColor(Toon.OUTLINE);
        rect.set(cx - 150 * s - o, cy - 104 * s - o, cx + 150 * s + o, cy + 100 * s + o);
        c.drawOval(rect, paint);
        gp.reset();
        gp.moveTo(cx - 14 * s, cy + 112 * s); gp.lineTo(cx + 14 * s, cy + 112 * s); gp.lineTo(cx, cy + 92 * s); gp.close();
        paint.setColor(Toon.OUTLINE);
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(o * 1.6f);
        c.drawPath(gp, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Toon.dark(col, 0.85f));
        rect.set(cx - 150 * s, cy - 104 * s, cx + 150 * s, cy + 100 * s);
        c.drawOval(rect, paint);
        paint.setColor(col);
        rect.set(cx - 150 * s, cy - 104 * s, cx + 150 * s, cy + 76 * s);
        c.drawOval(rect, paint);
        c.drawPath(gp, paint);
        paint.setColor(Color.argb(110, 255, 255, 255));
        rect.set(cx - 112 * s, cy - 82 * s, cx - 52 * s, cy - 50 * s);
        c.drawOval(rect, paint);
        // 单词
        ui.text.setTextSize(68 * s);
        float w = ui.text.measureText(word) / s;
        float size = w > 240 ? 68 * 240 / w : 68;
        ui.label(c, word, x, y + size * 0.18f, size, Color.WHITE, Toon.dark(col, 0.55f), Paint.Align.CENTER);
        c.restore();
    }

    private void drawReticle(Canvas c) {
        float x = X(rx), y = Y(ry);
        float r = (baby ? 64 : 52) * s * (1 + 0.25f * Ui.outBack(pulse) * pulse);
        ui.stroke.setStyle(Paint.Style.STROKE);
        ui.stroke.setStrokeWidth(12 * s);
        ui.stroke.setColor(Toon.OUTLINE);
        c.drawCircle(x, y, r, ui.stroke);
        c.drawLine(x - r * 1.45f, y, x - r * 0.45f, y, ui.stroke);
        c.drawLine(x + r * 1.45f, y, x + r * 0.45f, y, ui.stroke);
        c.drawLine(x, y - r * 1.45f, x, y - r * 0.45f, ui.stroke);
        c.drawLine(x, y + r * 1.45f, x, y + r * 0.45f, ui.stroke);
        ui.stroke.setStrokeWidth(6 * s);
        ui.stroke.setColor(Color.WHITE);
        c.drawCircle(x, y, r, ui.stroke);
        c.drawLine(x - r * 1.45f, y, x - r * 0.45f, y, ui.stroke);
        c.drawLine(x + r * 1.45f, y, x + r * 0.45f, y, ui.stroke);
        c.drawLine(x, y - r * 1.45f, x, y - r * 0.45f, ui.stroke);
        c.drawLine(x, y + r * 1.45f, x, y + r * 0.45f, ui.stroke);
        paint.setColor(0xFFFF5252);
        c.drawCircle(x, y, 7 * s, paint);
        ui.stroke.setStyle(Paint.Style.STROKE);
    }

    /** 拼写：字母牌一个个蹦出来，大写在上、小写在下。 */
    private void drawSpell(Canvas c) {
        int n = curWord.length();
        float tw = Math.min(124, 1360f / n), th = 170;
        float y0 = 560;
        for (int i = 0; i < n; i++) {
            float t = (phaseT - 0.15f - i * 0.3f) / 0.4f;
            if (i >= spelled && t >= 0) {
                spelled = i + 1;
                if (sfx != null && soundOn) sfx.count(i);
                float lx = 800 + (i - (n - 1) / 2f) * tw;
                ui.fx.burst(lx, y0, BALLOON[i % BALLOON.length], 6);
            }
            if (t <= 0) continue;
            float k = Ui.outBack(t);
            float lift = (1 - Ui.outCubic(t)) * 160;
            float lx = 800 + (i - (n - 1) / 2f) * tw;
            int col = BALLOON[i % BALLOON.length];
            c.save();
            c.scale(k, k, X(lx), Y(y0 + th / 2));
            ui.panel(c, lx - tw * 0.44f, y0 - lift, lx + tw * 0.44f, y0 + th - lift, 24, Color.WHITE);
            String ch0 = curWord.substring(i, i + 1);
            ui.label(c, ch0.toUpperCase(), lx, y0 + 92 - lift, Math.min(96, tw * 0.8f), col, Toon.dark(col, 0.5f), Paint.Align.CENTER);
            ui.center(c, ch0, lx, y0 + 152 - lift, Math.min(56, tw * 0.5f), 0xFF6D5A63);
            c.restore();
        }
        // 全部拼完：整个词放大弹出
        float wt = (phaseT - 0.3f - n * 0.3f) / 0.45f;
        if (wt > 0) {
            float k = Ui.outBack(wt);
            c.save();
            c.scale(k, k, X(800), Y(800));
            String cap = curWord.substring(0, 1).toUpperCase() + curWord.substring(1);
            ui.label(c, cap, 800, 830, 100, 0xFFFF7043, Color.WHITE, Paint.Align.CENTER);
            c.restore();
        }
    }
}
