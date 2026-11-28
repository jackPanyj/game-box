package com.jack.tvmonster;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import java.util.ArrayList;

/** 比赛画面：把 Battle 产生的事件一条条演出来，再显示菜单让小朋友选。 */
final class BattleScene {
    private static final int P_INTRO = 0, P_EVENTS = 1, P_MENU = 2, P_MOVES = 3, P_SWITCH = 4, P_DONE = 5;
    private static final float ME_X = 430, ME_Y = 650, FOE_X = 1170, FOE_Y = 400;

    private final MonsterActivity.GameView gv;
    private final Ui ui;
    private Battle b;
    private Mon[] foes;
    private boolean wild;
    private int trainer = -1;
    private Mon friend;

    private int phase, sel, moveSel, swSel;
    private float phaseT, evT, evDur, idleT;
    private final ArrayList<Battle.Ev> q = new ArrayList<>();
    private int qi;
    private String msg = "";
    private float msgT;

    // 显示用的状态（跟着事件走，不直接看模型）
    private int dMe, dFoe;
    private final float[] dHp = new float[2];
    private final int[] tHp = new int[2], dStatus = new int[2];
    private final float[] slide = new float[2], attackT = {9, 9}, hitT = {9, 9}, faintT = new float[2], wobbleT = {9, 9}, upT = {9, 9}, healT = {9, 9};
    private final boolean[] fainted = new boolean[2];
    private final int[] hitKind = new int[2];
    private int attackElem = -1;
    private float berryT = 9, friendT = 9, levelT = 9, endT;
    private boolean shownWinMusic;

    static final class Fx { float x, y, vx, vy, life, max, size, rot; int kind, color; }
    private final ArrayList<Fx> fx = new ArrayList<>();
    private final ArrayList<Fx> fxPool = new ArrayList<>();
    private Shader sky;
    private int skyH = -1, skyMap = -1;

    BattleScene(MonsterActivity.GameView gv) { this.gv = gv; this.ui = gv.ui; }

    void setup(Mon[] foes, boolean wild, int trainer) {
        this.foes = foes; this.wild = wild; this.trainer = trainer;
    }

    /** 转场到一半时调用：真正开始。 */
    void begin() {
        b = new Battle(gv.g.team, foes, wild, gv.baby, gv.random);
        friend = null;
        dMe = b.me; dFoe = 0;
        for (int s = 0; s < 2; s++) {
            Mon m = s == 0 ? b.mine() : b.theirs();
            dHp[s] = tHp[s] = m.hp; dStatus[s] = 0; fainted[s] = false; slide[s] = 0;
            attackT[s] = hitT[s] = wobbleT[s] = upT[s] = healT[s] = 9;
        }
        berryT = friendT = levelT = 9;
        fx.clear();
        q.clear(); qi = 0;
        phase = P_INTRO; phaseT = 0; sel = 0; moveSel = 0; idleT = 0; endT = 0;
        msg = wild ? "野生的 " + b.theirs().name() + " 跳了出来！" : gv.trainerNpc(trainer).name + " 派出了 " + b.theirs().name() + "！";
        msgT = 0;
        shownWinMusic = false;
        gv.playMusic(Music.BATTLE);
    }

    // ------------------------------------------------------------ 输入

    boolean back() {
        if (phase == P_MOVES || (phase == P_SWITCH && !b.needSwitch)) { phase = P_MENU; gv.sound(Sfx.BACK); return true; }
        return phase == P_SWITCH;   // 必须换人时不让退出菜单
    }

    boolean key(int k, int d, int repeat) {
        idleT = 0;
        if (repeat > 0) return true;
        boolean ok = MonsterActivity.GameView.isOk(k);
        switch (phase) {
            case P_EVENTS:
                if (ok && q.size() > qi && q.get(qi).type == Battle.EV_MSG && evT > 0.25f) nextEvent();
                return true;
            case P_INTRO:
                if (ok && phaseT > 0.9f) startPlayer();
                return true;
            case P_MENU:
                if (d >= 0) { sel = grid(sel, d); gv.sound(Sfx.MOVE); return true; }
                if (ok) menuPick(sel);
                return true;
            case P_MOVES:
                if (d >= 0) { moveSel = grid(moveSel, d); gv.sound(Sfx.MOVE); return true; }
                if (ok) { gv.sound(Sfx.OK); b.doMove(moveSel); play(); }
                return true;
            case P_SWITCH:
                if (d == 1 || d == 3) { swSel = (swSel + (d == 1 ? 1 : Save.TEAM - 1)) % Save.TEAM; gv.sound(Sfx.MOVE); return true; }
                if (ok) {
                    Mon m = gv.g.team[swSel];
                    if (m == null || !m.ready() || swSel == b.me) { gv.sound(Sfx.BUMP); return true; }
                    gv.sound(Sfx.OK);
                    b.doSwitch(swSel);
                    play();
                }
                return true;
        }
        return true;
    }

    private static int grid(int s, int d) {
        int r = s / 2, c = s % 2;
        if (d == 0) r = 0; else if (d == 2) r = 1; else if (d == 1) c = 1; else c = 0;
        return r * 2 + c;
    }

    private void menuPick(int i) {
        switch (i) {
            case 0:
                if (!b.mine().ready()) { b.doWait(); play(); return; }
                gv.sound(Sfx.OK); phase = P_MOVES; return;
            case 1:
                if (!wild) { localMsg("比赛的时候不能喂果果哦～"); return; }
                if (gv.g.berries <= 0) { localMsg("果果吃完啦，回大树那里拿一些吧！"); return; }
                gv.g.berries--;
                gv.sound(Sfx.OK);
                b.doBerry();
                if (b.result == Battle.FRIEND) friend = b.theirs();
                play();
                return;
            case 2:
                if (gv.g.teamSize() < 2) { localMsg("队伍里只有一个伙伴哦。"); return; }
                gv.sound(Sfx.OK); phase = P_SWITCH; swSel = b.me; return;
            case 3:
                gv.sound(Sfx.OK);
                b.doRun();
                play();
        }
    }

    private void localMsg(String s) {
        gv.sound(Sfx.BUMP);
        q.clear(); qi = 0;
        q.add(new Battle.Ev(Battle.EV_MSG, 0, 0, 0, s));
        phase = P_EVENTS; beginEvent();
    }

    private void startPlayer() {
        q.clear(); qi = 0;
        q.add(new Battle.Ev(Battle.EV_SWITCH, 0, b.me, 0, null));
        q.add(new Battle.Ev(Battle.EV_MSG, 0, 0, 0, "上吧，" + b.mine().name() + "！"));
        phase = P_EVENTS;
        beginEvent();
    }

    private void play() {
        q.clear();
        q.addAll(b.evs);
        qi = 0;
        phase = P_EVENTS;
        if (q.isEmpty()) { afterEvents(); return; }
        beginEvent();
    }

    // ------------------------------------------------------------ 事件

    private void beginEvent() {
        evT = 0;
        Battle.Ev e = q.get(qi);
        int s = e.side;
        switch (e.type) {
            case Battle.EV_MSG:
                msg = e.text; msgT = 0; evDur = gv.baby ? 1.4f : 1.6f;
                if (qi > 0 && q.get(qi - 1).type == Battle.EV_BERRY) gv.sound(Sfx.BERRY);
                break;
            case Battle.EV_ATTACK:
                attackT[s] = 0; attackElem = Dex.MOVE_ELEM[e.a];
                evDur = Dex.MOVE_POW[e.a] > 0 ? 0.55f : 0.45f;
                gv.sound(Sfx.SWISH);
                if (Dex.MOVE_POW[e.a] == 0) burst(s, attackElem, 10);
                break;
            case Battle.EV_HIT:
                hitT[s] = 0; tHp[s] = e.a; hitKind[s] = e.b; evDur = 0.55f;
                gv.sound(e.b > 0 ? Sfx.SUPER : e.b < 0 ? Sfx.WEAK : Sfx.HIT);
                burst(s, attackElem, e.b > 0 ? 18 : 10);
                break;
            case Battle.EV_MISS: wobbleT[s] = 0; evDur = 0.45f; gv.sound(Sfx.BUMP); break;
            case Battle.EV_STATUS:
                dStatus[s] = e.a; evDur = e.a == 0 ? 0.2f : 0.45f;
                if (e.a == Mon.ST_SLEEPY) gv.sound(Sfx.SLEEP); else if (e.a == Mon.ST_DIZZY) gv.sound(Sfx.DIZZY);
                break;
            case Battle.EV_FAINT: fainted[s] = true; faintT[s] = 0; dStatus[s] = 0; evDur = 0.9f; gv.sound(Sfx.SLEEP); break;
            case Battle.EV_SWITCH: {
                if (s == 0) dMe = e.a; else dFoe = e.a;
                Mon m = s == 0 ? gv.g.team[e.a] : foes[e.a];
                dHp[s] = tHp[s] = m.hp;
                dStatus[s] = m.status;
                fainted[s] = false; slide[s] = 0;
                evDur = 0.6f;
                gv.sound(Sfx.WARP);
                break;
            }
            case Battle.EV_BERRY: berryT = 0; evDur = 0.95f; gv.sound(Sfx.SWISH); break;
            case Battle.EV_FRIEND: friendT = 0; evDur = 1.3f; gv.sound(Sfx.FRIEND); hearts(); break;
            case Battle.EV_LEVEL: levelT = 0; evDur = 0.5f; gv.sound(Sfx.LEVEL); if (e.a == dMe) tHp[0] = gv.g.team[e.a].hp; break;
            case Battle.EV_HEAL: tHp[s] = e.a; healT[s] = 0; evDur = 0.5f; gv.sound(Sfx.HEAL); break;
            case Battle.EV_WOBBLE: wobbleT[s] = 0; evDur = 0.6f; gv.sound(Sfx.DIZZY); break;
            case Battle.EV_SNOOZE: evDur = 0.5f; break;
            case Battle.EV_STATUP: upT[s] = 0; evDur = 0.5f; gv.sound(Sfx.LEVEL); break;
            default: evDur = 0.2f;
        }
    }

    private void nextEvent() {
        qi++;
        if (qi >= q.size()) { afterEvents(); return; }
        beginEvent();
    }

    private void afterEvents() {
        if (b.result != Battle.NONE) {
            phase = P_DONE; phaseT = 0; endT = 0;
            if ((b.result == Battle.WIN || b.result == Battle.FRIEND) && !shownWinMusic) { shownWinMusic = true; gv.playMusic(Music.WIN); }
            return;
        }
        if (b.needSwitch) { phase = P_SWITCH; swSel = b.firstReady(); return; }
        phase = P_MENU; idleT = 0;
        if (moveSel > 3) moveSel = 0;
    }

    // ------------------------------------------------------------ 更新

    void update(float dt) {
        phaseT += dt; msgT += dt; idleT += dt;
        for (int s = 0; s < 2; s++) {
            slide[s] = Math.min(1, slide[s] + dt / 0.6f);
            attackT[s] += dt; hitT[s] += dt; faintT[s] += dt; wobbleT[s] += dt; upT[s] += dt; healT[s] += dt;
            dHp[s] += (tHp[s] - dHp[s]) * Math.min(1, dt * 6);
            if (Math.abs(tHp[s] - dHp[s]) < 0.05f) dHp[s] = tHp[s];
        }
        berryT += dt; friendT += dt; levelT += dt;
        for (int i = fx.size() - 1; i >= 0; i--) {
            Fx f = fx.get(i);
            f.life -= dt; f.x += f.vx * dt; f.y += f.vy * dt; f.vy += (f.kind == 5 ? -60 : 300) * dt; f.rot += dt * 200;
            if (f.life <= 0) { fx.remove(i); fxPool.add(f); }
        }
        switch (phase) {
            case P_INTRO:
                slide[0] = 0;
                if (phaseT > 2.2f) startPlayer();
                break;
            case P_EVENTS: {
                evT += dt;
                if (evT >= evDur) nextEvent();
                break;
            }
            case P_MENU: case P_MOVES: case P_SWITCH:
                // 宝宝模式：没人按键就帮忙出招 / 换人
                if (gv.baby && idleT > 3f) {
                    idleT = 0;
                    if (phase == P_SWITCH) { int n = b.firstReady(); if (n >= 0 && n != b.me) { b.doSwitch(n); play(); } }
                    else if (!b.mine().ready()) { b.doWait(); play(); }
                    else { moveSel = b.autoMove(); b.doMove(moveSel); play(); }
                } else if (gv.baby && phase == P_MENU && !b.mine().ready() && idleT > 1f) { b.doWait(); play(); }
                break;
            case P_DONE:
                endT += dt;
                if (endT > (b.result == Battle.RUN ? 0.5f : 1.4f) && gv.transT < 0) {
                    phase = -1;
                    gv.battleDone(b.result, trainer, friend);
                }
                break;
        }
    }

    // ------------------------------------------------------------ 粒子

    private Fx fx() {
        Fx f = fxPool.isEmpty() ? new Fx() : fxPool.remove(fxPool.size() - 1);
        fx.add(f);
        return f;
    }

    private void burst(int side, int elem, int n) {
        float x = side == 0 ? ME_X : FOE_X, y = side == 0 ? ME_Y - 90 : FOE_Y - 80;
        int[] cols = {0xFF8BC34A, 0xFF4FC3F7, 0xFFFF8A65, 0xFF80DEEA, 0xFFBCAAA4};
        for (int i = 0; i < n && fx.size() < 160; i++) {
            Fx f = fx();
            double a = gv.random.nextFloat() * Math.PI * 2;
            float sp = 150 + gv.random.nextFloat() * 300;
            f.x = x; f.y = y; f.vx = (float) Math.cos(a) * sp; f.vy = (float) Math.sin(a) * sp - 120;
            f.max = f.life = 0.5f + gv.random.nextFloat() * 0.4f;
            f.size = 10 + gv.random.nextFloat() * 12;
            f.kind = elem < 0 ? 4 : elem == Dex.FLOWER ? 0 : elem == Dex.WATER ? 1 : elem == Dex.FIRE ? 2 : elem == Dex.WIND ? 3 : 6;
            f.color = elem < 0 ? 0xFFFFF176 : cols[elem];
        }
    }

    private void hearts() {
        for (int i = 0; i < 12 && fx.size() < 160; i++) {
            Fx f = fx();
            f.x = FOE_X + (gv.random.nextFloat() - 0.5f) * 160; f.y = FOE_Y - 60 - gv.random.nextFloat() * 60;
            f.vx = (gv.random.nextFloat() - 0.5f) * 60; f.vy = -80 - gv.random.nextFloat() * 60;
            f.max = f.life = 1.2f + gv.random.nextFloat() * 0.5f; f.size = 34 + gv.random.nextFloat() * 14;
            f.kind = 5; f.color = 0xFFFF6F91;
        }
    }

    // ------------------------------------------------------------ 绘制

    void draw(Canvas c, int w, int h) {
        Paint p = ui.paint;
        int map = gv.g.map;
        if (sky == null || skyH != h || skyMap != map) {
            int top = map == World.LAKE ? 0xFF81D4FA : map == World.VALLEY ? 0xFFFFCC80 : map == World.FESTIVAL ? 0xFFF8BBD0 : 0xFF90CAF9;
            sky = new LinearGradient(0, 0, 0, ui.Y(520), top, 0xFFFFFDE7, Shader.TileMode.CLAMP);
            skyH = h; skyMap = map;
        }
        p.setColor(0xFFFFFFFF);   // 先设成不透明白色再上渐变，背景不会变暗
        p.setShader(sky);
        c.drawRect(0, 0, w, ui.Y(520), p);
        p.setShader(null);
        p.setColor(MonsterActivity.GameView.groundColor(map));
        c.drawRect(0, ui.Y(500), w, h, p);
        // 远处的小山、云
        p.setColor(0x33FFFFFF);
        for (int i = 0; i < 3; i++) {
            float cx = (i * 560 + gv.time * 16) % 1900 - 150;
            c.drawCircle(ui.X(cx), ui.Y(110 + i % 2 * 50), 40 * ui.s, p);
            c.drawCircle(ui.X(cx + 46), ui.Y(96 + i % 2 * 50), 52 * ui.s, p);
            c.drawCircle(ui.X(cx + 96), ui.Y(110 + i % 2 * 50), 40 * ui.s, p);
        }
        // 站台
        p.setColor(0x2A000000);
        ui.rect.set(ui.X(FOE_X - 210), ui.Y(FOE_Y - 30), ui.X(FOE_X + 210), ui.Y(FOE_Y + 40));
        c.drawOval(ui.rect, p);
        ui.rect.set(ui.X(ME_X - 250), ui.Y(ME_Y - 36), ui.X(ME_X + 250), ui.Y(ME_Y + 46));
        c.drawOval(ui.rect, p);

        if (phase != P_INTRO || phaseT > 0) drawMon(c, 1);
        if (phase != P_INTRO) drawMon(c, 0);
        drawBerry(c);
        for (Fx f : fx) drawFx(c, f);
        drawInfo(c, 1);
        if (phase != P_INTRO) drawInfo(c, 0);
        drawPanel(c);
    }

    private void drawMon(Canvas c, int side) {
        Mon m = side == 0 ? gv.g.team[dMe] : foes[dFoe];
        if (m == null) return;
        float bx = side == 0 ? ME_X : FOE_X, by = side == 0 ? ME_Y : FOE_Y;
        float size = (side == 0 ? 250 : 210) * (0.82f + 0.09f * Dex.STAGE[m.sp]);
        // 出场：从屏幕外滑进来
        float si = side == 1 && phase == P_INTRO ? Ui.easeOutCubic(phaseT / 0.8f) : Ui.easeOutBack(slide[side]);
        float x = bx + (1 - si) * (side == 0 ? -700 : 700), y = by;
        // 出招：往前冲一下再回来
        float at = attackT[side];
        if (at < 0.5f) {
            float k = at < 0.18f ? Ui.easeInCubic(at / 0.18f) : 1 - Ui.easeOutCubic((at - 0.18f) / 0.32f);
            x += (side == 0 ? 90 : -90) * k; y += (side == 0 ? -40 : 30) * k;
        }
        // 被打：左右晃 + 压扁回弹 + 闪一下
        float sx = 1, sy = 1;
        int alpha = 255;
        float ht = hitT[side];
        if (ht < 0.5f) {
            x += (float) Math.sin(ht * 50) * 14 * (1 - ht / 0.5f);
            float q = Ui.squash(ht / 0.5f);
            sx = 1 + q; sy = 1 - q;
            if (((int) (ht * 20)) % 2 == 0) alpha = 150;
        } else {
            float br = (float) Math.sin(gv.time * 3 + side) * 0.02f;   // 呼吸
            sx = 1 - br; sy = 1 + br;
        }
        float wt = wobbleT[side];
        float rot = wt < 0.6f ? (float) Math.sin(wt / 0.6f * Math.PI * 2) * 14 * (1 - wt / 0.6f) : 0;
        if (upT[side] < 0.5f) { float k = Ui.squash(upT[side] / 0.5f); sx = 1 - k; sy = 1 + k; }
        int face = Art.FACE_NORMAL;
        if (dStatus[side] == Mon.ST_SLEEPY) face = Art.FACE_SLEEP;
        else if (dStatus[side] == Mon.ST_DIZZY) face = Art.FACE_DIZZY;
        if (ht < 0.4f) face = Art.FACE_OUCH;
        if (side == 1 && friendT < 3) face = Art.FACE_HAPPY;
        if (fainted[side]) {   // 累得睡着了：闭眼、慢慢躺下、变淡
            face = Art.FACE_SLEEP;
            float k = Ui.easeInOutCubic(faintT[side] / 0.8f);
            sy *= 1 - 0.3f * k; sx *= 1 + 0.1f * k;
            alpha = (int) (255 * (1 - 0.65f * k));
        }
        if (side == 1 && friendT < 1.3f) y -= Math.abs((float) Math.sin(friendT * Math.PI * 3)) * 40 * (1 - friendT / 1.3f);
        c.save();
        c.scale(sx, sy, ui.X(x), ui.Y(y));
        c.rotate(rot, ui.X(x), ui.Y(y - 60));
        ui.art.draw(c, m.sp, ui.X(x), ui.Y(y), size * ui.s, side == 0, gv.time, face, alpha, false);
        c.restore();
        // 状态小图标 + 呼噜
        float topY = y - size * 1.05f;
        if (fainted[side] || dStatus[side] == Mon.ST_SLEEPY) {
            for (int i = 0; i < 3; i++) {
                float t = (gv.time * 0.7f + i / 3f) % 1;
                ui.txt(c, "Z", x + 50 + t * 60, topY + 40 - t * 70, 26 + t * 20, Ui.alpha(0xFF5C6BC0, 1 - t), 0);
            }
        }
        if (dStatus[side] == Mon.ST_DIZZY) {
            for (int i = 0; i < 3; i++) {
                double a = gv.time * 5 + i * Math.PI * 2 / 3;
                ui.txt(c, "★", x + (float) Math.cos(a) * 60, topY + 30 + (float) Math.sin(a) * 14, 28, 0xFFFFD54F, 0);
            }
        }
        if (healT[side] < 0.6f) {
            float t = healT[side] / 0.6f;
            ui.txt(c, "✚", x, topY + 20 - Ui.easeOutCubic(t) * 50, 44, Ui.alpha(0xFF66BB6A, 1 - t), 0);
        }
        if (upT[side] < 0.6f) {
            float t = upT[side] / 0.6f;
            ui.txt(c, "▲", x, topY + 20 - Ui.easeOutCubic(t) * 50, 44, Ui.alpha(0xFFFFCA28, 1 - t), 0);
        }
        if (side == 0 && levelT < 0.8f) {
            float t = levelT / 0.8f, k = Ui.easeOutBack(Math.min(1, t * 3));
            c.save(); c.scale(k, k, ui.X(x), ui.Y(topY));
            ui.txtShadow(c, "升级啦！", x, topY - Ui.easeOutCubic(t) * 40, 44, Ui.alpha(0xFFFFEB3B, 1 - Math.max(0, t - 0.6f) / 0.4f), 0);
            c.restore();
        }
        // 被打的那一下：超好 / 一般 的小字
        if (ht < 0.8f && hitKind[side] != 0) {
            float t = ht / 0.8f, k = Ui.easeOutBack(Math.min(1, t * 4));
            c.save(); c.scale(k, k, ui.X(x), ui.Y(topY - 10));
            ui.txtShadow(c, hitKind[side] > 0 ? "超好！" : "一般般", x, topY - 10 - Ui.easeOutCubic(t) * 40, 40, Ui.alpha(hitKind[side] > 0 ? 0xFFFF7043 : 0xFFB0BEC5, 1 - Math.max(0, t - 0.6f) / 0.4f), 0);
            c.restore();
        }
    }

    private void drawBerry(Canvas c) {
        if (berryT >= 0.95f) return;
        float t = Math.min(1, berryT / 0.7f);
        float e = Ui.easeOutCubic(t);
        float x = ME_X + (FOE_X - ME_X) * e, y = ME_Y - 120 + (FOE_Y - 90 - (ME_Y - 120)) * e - (float) Math.sin(t * Math.PI) * 220;
        float k = berryT > 0.7f ? 1 - Ui.easeInCubic((berryT - 0.7f) / 0.25f) : 1;
        c.save();
        c.scale(k, k, ui.X(x), ui.Y(y));
        c.rotate(berryT * 400, ui.X(x), ui.Y(y));
        ui.txt(c, "🍓", x, y + 18, 56, 0xFFFFFFFF, 0);
        c.restore();
    }

    private void drawFx(Canvas c, Fx f) {
        float a = Math.min(1, f.life / f.max * 1.6f);
        Paint p = ui.paint;
        p.setColor(Ui.alpha(f.color, a));
        float x = ui.X(f.x), y = ui.Y(f.y), r = f.size * ui.s;
        switch (f.kind) {
            case 0:   // 叶子
                c.save(); c.rotate(f.rot, x, y);
                ui.rect.set(x - r, y - r * 0.45f, x + r, y + r * 0.45f); c.drawOval(ui.rect, p);
                c.restore(); break;
            case 1: c.drawCircle(x, y, r * 0.7f, p); break;   // 水滴
            case 2: c.drawCircle(x, y, r * 0.8f * a + 2, p); break;   // 火星
            case 3:   // 小旋风
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4 * ui.s);
                ui.rect.set(x - r, y - r, x + r, y + r); c.drawArc(ui.rect, f.rot, 240, false, p);
                p.setStyle(Paint.Style.FILL); break;
            case 5: ui.txt(c, "♥", f.x, f.y, f.size, Ui.alpha(f.color, a), 0); break;
            case 6:   // 小石子
                c.save(); c.rotate(f.rot, x, y);
                ui.rect.set(x - r * 0.6f, y - r * 0.6f, x + r * 0.6f, y + r * 0.6f); c.drawRoundRect(ui.rect, r * 0.3f, r * 0.3f, p);
                c.restore(); break;
            default: ui.txt(c, "★", f.x, f.y + f.size * 0.35f, f.size * 1.4f, Ui.alpha(f.color, a), 0);
        }
    }

    private void drawInfo(Canvas c, int side) {
        Mon m = side == 0 ? gv.g.team[dMe] : foes[dFoe];
        if (m == null) return;
        float si = side == 1 && phase == P_INTRO ? Ui.easeOutCubic(phaseT / 0.8f) : Ui.easeOutCubic(slide[side] * 1.3f);
        float l = side == 0 ? 1010 : 60, t = side == 0 ? 470 : 50, wdt = 520, hgt = side == 0 ? 150 : 130;
        l += (1 - si) * (side == 0 ? 600 : -600);
        ui.panel(c, l + 6, t + 8, l + wdt + 6, t + hgt + 8, 0x33000000, 26);
        ui.panel(c, l, t, l + wdt, t + hgt, 0xF2FFFDF5, 26);
        ui.txt(c, m.name(), l + 30, t + 50, 40, 0xFF4E342E, -1);
        // 属性小胶囊
        int e = m.elem();
        float nameW = ui.measure(m.name(), 40);
        ui.panel(c, l + 44 + nameW, t + 18, l + 100 + nameW, t + 60, Dex.ELEM_COLOR[e], 20);
        ui.txt(c, Dex.ELEM_NAME[e], l + 72 + nameW, t + 50, 28, 0xFFFFFFFF, 0);
        if (dStatus[side] != 0) {
            String st = dStatus[side] == Mon.ST_SLEEPY ? "💤" : "💫";
            ui.txt(c, st, l + 136 + nameW, t + 50, 32, 0xFFFFFFFF, 0);
        }
        ui.txt(c, "Lv " + m.lv, l + wdt - 30, t + 50, 34, 0xFF6D4C41, 1);
        float frac = dHp[side] / m.maxHp();
        ui.txt(c, "HP", l + 30, t + 98, 26, 0xFF8D6E63, -1);
        ui.bar(c, l + 80, t + 80, wdt - 110, 22, frac, Ui.hpColor(frac));
        if (side == 0) {
            String hs = Math.round(dHp[side]) + " / " + m.maxHp();
            ui.txt(c, hs, l + wdt - 30, t + 134, 26, 0xFF6D4C41, 1);
            ui.bar(c, l + 30, t + 118, 230, 10, m.lv >= Mon.MAX_LV ? 1 : m.exp / (float) Mon.need(m.lv), 0xFF42A5F5);
            ui.txt(c, "经验", l + 270, t + 130, 20, 0xFF90A4AE, -1);
        }
        if (side == 1 && !wild) {   // 对手还剩几只：小圆点
            for (int i = 0; i < foes.length; i++) {
                ui.paint.setColor(foes[i].hp > 0 ? 0xFFFF7043 : 0x33000000);
                gvCircle(c, l + 40 + i * 30, t + hgt + 22, 10);
            }
        }
    }

    private void gvCircle(Canvas c, float x, float y, float r) { c.drawCircle(ui.X(x), ui.Y(y), r * ui.s, ui.paint); }

    private void drawPanel(Canvas c) {
        float l = 40, t = 700, r = Ui.W - 40, bt = 880;
        ui.panel(c, l + 6, t + 8, r + 6, bt + 8, 0x33000000, 30);
        ui.panel(c, l, t, r, bt, 0xF2263238, 30);
        switch (phase) {
            case P_INTRO: case P_EVENTS: case P_DONE: {
                String s = msg;
                if (phase == P_DONE && b.result == Battle.WIN && endT > 0.2f) s = trainer >= 0 ? "赢啦！真棒！" : "赢啦！大家都很开心！";
                float a = Ui.easeOutCubic(msgT / 0.2f);
                ArrayList<String> ls = ui.wrap(s, 44, r - l - 120);
                for (int i = 0; i < ls.size() && i < 2; i++)
                    ui.txt(c, ls.get(i), l + 60, t + 78 + i * 60 - (1 - a) * 16, 44, Ui.alpha(0xFFFFFFFF, a), -1);
                break;
            }
            case P_MENU: {
                Mon m = b.mine();
                ui.txt(c, m.ready() ? "要怎么做呢？" : m.name() + " 在休息…", l + 60, t + 104, 44, 0xFFFFFFFF, -1);
                String[] items = {m.ready() ? "✨ 招式" : "⏳ 等一等", wild ? "🍓 果果 " + gv.g.berries : "🍓 果果", "🔄 换伙伴", wild ? "🏃 跑开" : "🏃 不能跑"};
                for (int i = 0; i < 4; i++) {
                    float bx = 760 + (i % 2) * 400, by = t + 22 + (i / 2) * 80;
                    boolean dim = (i == 1 && !wild) || (i == 3 && !wild);
                    button(c, bx, by, 380, 66, items[i], i == sel, dim ? 0x66FFFFFF : 0xFFFFFFFF, -1);
                }
                break;
            }
            case P_MOVES: {
                Mon m = b.mine();
                int[] mv = Dex.moves(m.sp);
                for (int i = 0; i < 4; i++) {
                    float bx = 70 + (i % 2) * 740, by = t + 22 + (i / 2) * 80;
                    int id = mv[i];
                    button(c, bx, by, 720, 66, Dex.MOVE_NAME[id], i == moveSel, 0xFFFFFFFF, Dex.MOVE_ELEM[id]);
                    // 右边：威力星星 / 效果
                    String info;
                    int pow = Dex.MOVE_POW[id];
                    if (pow > 0) {
                        int stars = pow >= 80 ? 3 : pow >= 55 ? 2 : 1;
                        info = stars == 3 ? "★★★" : stars == 2 ? "★★" : "★";
                    } else {
                        int f = Dex.MOVE_FX[id];
                        info = f == Dex.FX_SLEEPY ? "让对手困困" : f == Dex.FX_DIZZY ? "让对手晕晕" : f == Dex.FX_HEAL ? "恢复精神" : f == Dex.FX_GUARD ? "变结实" : "加力气";
                    }
                    ui.txt(c, info, bx + 500, by + 45, 28, i == moveSel ? 0xFF6D4C41 : 0xFFFFE082, 1);
                    if (pow > 0) {
                        float mm = Dex.mult(Dex.MOVE_ELEM[id], b.theirs().elem());
                        if (mm > 1) { ui.panel(c, bx + 540, by + 14, bx + 690, by + 52, 0xFF66BB6A, 19); ui.txt(c, "效果超好", bx + 615, by + 43, 26, 0xFFFFFFFF, 0); }
                        else if (mm < 1) { ui.panel(c, bx + 540, by + 14, bx + 690, by + 52, 0x55FFFFFF, 19); ui.txt(c, "效果一般", bx + 615, by + 43, 26, 0xFF37474F, 0); }
                    }
                }
                break;
            }
            case P_SWITCH: {
                ui.txt(c, b.needSwitch ? "换谁上场？" : "换谁？", l + 40, t + 44, 32, 0xFFFFE082, -1);
                for (int i = 0; i < Save.TEAM; i++) {
                    Mon m = gv.g.team[i];
                    float bx = 260 + i * 330, by = t + 14;
                    boolean on = i == swSel;
                    float k = on ? 1.04f + 0.02f * (float) Math.sin(gv.time * 5) : 1;
                    c.save(); c.scale(k, k, ui.X(bx + 150), ui.Y(by + 76));
                    ui.panel(c, bx, by, bx + 300, by + 152, on ? 0xFFFFCA28 : 0x22FFFFFF, 24);
                    if (m != null) {
                        boolean can = m.ready() && i != b.me;
                        ui.art.draw(c, m.sp, ui.X(bx + 62), ui.Y(by + 128), 90 * ui.s, true, gv.time, m.ready() ? Art.FACE_NORMAL : Art.FACE_SLEEP, can ? 255 : 120, false);
                        int fg = on ? 0xFF4E342E : 0xFFFFFFFF;
                        ui.txt(c, m.name(), bx + 120, by + 52, 32, fg, -1);
                        ui.txt(c, "Lv " + m.lv, bx + 120, by + 92, 26, fg, -1);
                        float f = m.hp / (float) m.maxHp();
                        ui.bar(c, bx + 120, by + 110, 160, 14, f, Ui.hpColor(f));
                        if (i == b.me) ui.txt(c, "场上", bx + 280, by + 92, 22, fg, 1);
                        else if (m.rest > 0) ui.txt(c, "休息中", bx + 280, by + 92, 22, fg, 1);
                    }
                    c.restore();
                }
                break;
            }
        }
        if (gv.baby && (phase == P_MENU || phase == P_MOVES)) ui.txt(c, "👶 不按键会自动出招", r - 30, t - 16, 26, 0xCCFFFFFF, 1);
    }

    private void button(Canvas c, float x, float y, float w, float h, String s, boolean on, int fg, int elem) {
        float k = on ? 1.03f + 0.015f * (float) Math.sin(gv.time * 5) : 1;
        c.save();
        c.scale(k, k, ui.X(x + w / 2), ui.Y(y + h / 2));
        ui.panel(c, x, y, x + w, y + h, on ? 0xFFFFCA28 : 0x22FFFFFF, h / 2);
        float tx = x + 30;
        if (elem >= 0) {   // 招式的属性小圆点
            ui.paint.setColor(Dex.ELEM_COLOR[elem]);
            c.drawCircle(ui.X(x + 40), ui.Y(y + h / 2), 20 * ui.s, ui.paint);
            ui.txt(c, Dex.ELEM_NAME[elem], x + 40, y + h / 2 + 9, 24, 0xFFFFFFFF, 0);
            tx = x + 76;
        }
        ui.txt(c, s, tx, y + h / 2 + 13, 36, on ? 0xFF4E342E : fg, -1);
        c.restore();
    }
}
