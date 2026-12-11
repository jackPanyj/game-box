package com.jack.tvmonster;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import java.util.ArrayList;

/** 标题背景、选第一个伙伴、伙伴页（换队伍）、图鉴、长大（进化）这几个画面。 */
final class Scenes {
    private final MonsterActivity.GameView gv;
    private final MonUi ui;
    int starterSel;

    // 伙伴页
    private int cur, picked = -1, boxRow;
    private boolean closing;
    private float closeT;
    // 图鉴
    private int bookSel;
    // 长大
    private Mon evoMon;
    private int evoFrom, evoTo;
    private boolean evoDone;

    private Shader sky;
    private int skyH = -1, skyTop, skyBottom;

    Scenes(MonsterActivity.GameView gv) { this.gv = gv; this.ui = gv.ui; }

    // ------------------------------------------------------------ 打开 / 关闭

    void openTeam(boolean fromBattle) {
        gv.mode = MonsterActivity.GameView.M_TEAM; gv.modeT = 0;
        cur = 0; picked = -1; boxRow = 0; closing = false;
    }

    void openBook() {
        gv.mode = MonsterActivity.GameView.M_BOOK; gv.modeT = 0;
        bookSel = 0; closing = false;
    }

    void close() {
        if (closing) return;
        closing = true; closeT = 0;
        gv.sound(Sfx.BACK);
    }

    void startEvolve(Mon m) {
        evoMon = m; evoFrom = m.sp; evoTo = Dex.EVO_TO[m.sp]; evoDone = false;
        gv.sound(Sfx.EVOLVE);
    }

    // ------------------------------------------------------------ 输入

    boolean key(int k, int d, int repeat) {
        boolean ok = MonsterActivity.GameView.isOk(k);
        switch (gv.mode) {
            case MonsterActivity.GameView.M_STARTER:
                if (repeat > 0) return true;
                if (d == 1 || d == 3) { starterSel = (starterSel + (d == 1 ? 1 : 2)) % 3; gv.sound(Sfx.MOVE); pickT = 0; }
                else if (ok && gv.modeT > 0.5f) gv.chooseStarter(Dex.STARTERS[starterSel]);
                return true;
            case MonsterActivity.GameView.M_TEAM:
                if (closing) return true;
                if (d >= 0) { teamMove(d); return true; }
                if (ok && repeat == 0) teamPick();
                return true;
            case MonsterActivity.GameView.M_BOOK:
                if (closing) return true;
                if (d >= 0) {
                    int r = bookSel / 8, c = bookSel % 8;
                    if (d == 0) r = Math.max(0, r - 1); else if (d == 2) r = Math.min(2, r + 1);
                    else if (d == 1) c = Math.min(7, c + 1); else c = Math.max(0, c - 1);
                    if (r * 8 + c != bookSel) { bookSel = r * 8 + c; gv.sound(Sfx.MOVE); pickT = 0; }
                }
                return true;
            case MonsterActivity.GameView.M_EVOLVE:
                if (ok && repeat == 0 && evoDone && gv.modeT > 3.4f) {
                    gv.sound(Sfx.OK);
                    gv.mode = MonsterActivity.GameView.M_WORLD;
                    gv.afterBattle();
                }
                return true;
        }
        return true;
    }

    private float pickT;

    /** 光标：0..3 是队伍，4 开始是朋友之家（一行 8 个）。 */
    private void teamMove(int d) {
        Save g = gv.g;
        int boxN = g.box.size();
        int old = cur;
        if (cur < 4) {
            if (d == 1) cur = Math.min(3, cur + 1);
            else if (d == 3) cur = Math.max(0, cur - 1);
            else if (d == 2 && boxN > 0) cur = 4 + boxRow * 8 + Math.min(cur * 2, Math.min(7, boxN - 1 - boxRow * 8));
        } else {
            int i = cur - 4, r = i / 8, c = i % 8;
            if (d == 1 && i + 1 < boxN && c < 7) cur++;
            else if (d == 3 && c > 0) cur--;
            else if (d == 0) { if (r == 0) cur = Math.min(3, c / 2); else cur = 4 + (r - 1) * 8 + c; }
            else if (d == 2 && (r + 1) * 8 < boxN) cur = 4 + Math.min(boxN - 1, (r + 1) * 8 + c);
        }
        if (cur >= 4) {   // 朋友之家只显示 2 行，跟着光标滚
            int r = (cur - 4) / 8;
            if (r < boxRow) boxRow = r;
            if (r > boxRow + 1) boxRow = r - 1;
        }
        if (cur != old) { gv.sound(Sfx.MOVE); pickT = 0; }
    }

    private Mon at(int i) {
        Save g = gv.g;
        if (i < 4) return g.team[i];
        int b = i - 4;
        return b < g.box.size() ? g.box.get(b) : null;
    }

    private void teamPick() {
        Save g = gv.g;
        if (picked < 0) {
            if (at(cur) == null) { gv.sound(Sfx.BUMP); return; }
            picked = cur; gv.sound(Sfx.OK);
            return;
        }
        if (picked == cur) { picked = -1; gv.sound(Sfx.BACK); return; }
        Mon a = at(picked), bm = at(cur);
        int pa = picked, pb = cur;
        picked = -1;
        if (pa < 4 && pb < 4) { g.team[pa] = bm; g.team[pb] = a; }
        else if (pa >= 4 && pb >= 4) { g.box.set(pa - 4, bm); g.box.set(pb - 4, a); }
        else {
            int ti = pa < 4 ? pa : pb, bi = (pa < 4 ? pb : pa) - 4;
            Mon tm = g.team[ti], boxm = g.box.get(bi);
            g.team[ti] = boxm;
            if (tm != null) g.box.set(bi, tm); else g.box.remove(bi);
        }
        // 队伍往前挤，不留空位
        Mon[] t = g.team;
        int w = 0;
        for (int i = 0; i < Save.TEAM; i++) if (t[i] != null) t[w++] = t[i];
        for (int i = w; i < Save.TEAM; i++) t[i] = null;
        if (cur >= 4 && cur - 4 >= g.box.size()) cur = g.box.isEmpty() ? 0 : 4 + g.box.size() - 1;
        gv.sound(Sfx.FRIEND);
        gv.save();
    }

    // ------------------------------------------------------------ 更新

    void update(float dt) {
        pickT += dt;
        if (closing) {
            closeT += dt;
            if (closeT > 0.3f) {
                closing = false;
                gv.mode = MonsterActivity.GameView.M_WORLD;
                gv.save();
            }
        }
        if (gv.mode == MonsterActivity.GameView.M_EVOLVE && !evoDone && gv.modeT > 2.4f) {
            evoDone = true;
            evoMon.evolve();
            gv.g.befriend(evoMon.sp);
            gv.sound(Sfx.FRIEND);
            gv.save();
        }
    }

    // ------------------------------------------------------------ 绘制

    void draw(Canvas c, int w, int h) {
        switch (gv.mode) {
            case MonsterActivity.GameView.M_STARTER: drawStarter(c, w, h); break;
            case MonsterActivity.GameView.M_TEAM: drawTeam(c, w, h); break;
            case MonsterActivity.GameView.M_BOOK: drawBook(c, w, h); break;
            case MonsterActivity.GameView.M_EVOLVE: drawEvolve(c, w, h); break;
        }
    }

    private void bg(Canvas c, int w, int h, int top, int bottom) {
        Paint p = ui.paint;
        if (sky == null || skyH != h || skyTop != top || skyBottom != bottom) {   // 只在换画面时新建渐变
            sky = new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP);
            skyH = h; skyTop = top; skyBottom = bottom;
        }
        p.setColor(0xFFFFFFFF);   // 先不透明白色再上渐变
        p.setShader(sky);
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    private Shader titleSky;
    private int titleH = -1;

    void drawTitleBg(Canvas c, int w, int h) {
        Paint p = ui.paint;
        if (titleSky == null || titleH != h) {
            titleSky = new LinearGradient(0, 0, 0, ui.Y(560), 0xFF81D4FA, 0xFFFFF9C4, Shader.TileMode.CLAMP);
            titleH = h;
        }
        p.setColor(0xFFFFFFFF);
        p.setShader(titleSky);
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        // 远山
        p.setColor(0xFFA5D6A7);
        for (int i = 0; i < 5; i++) c.drawCircle(ui.X(i * 400 - 100), ui.Y(620), 300 * ui.s, p);
        p.setColor(0xFF9CCC65);
        c.drawRect(0, ui.Y(620), w, h, p);
        // 云
        p.setColor(0xCCFFFFFF);
        for (int i = 0; i < 4; i++) {
            float cx = (i * 470 + gv.time * 20) % 1900 - 150, cy = 90 + i % 2 * 70;
            c.drawCircle(ui.X(cx), ui.Y(cy), 34 * ui.s, p);
            c.drawCircle(ui.X(cx + 40), ui.Y(cy - 16), 44 * ui.s, p);
            c.drawCircle(ui.X(cx + 84), ui.Y(cy), 34 * ui.s, p);
        }
        // 一排小怪物在草地上蹦蹦跳跳
        int[] show = {0, 9, 3, 23, 6, 17, 13};
        for (int i = 0; i < show.length; i++) {
            float x = 130 + i * 225, ph = gv.time * 2.4f + i * 0.9f;
            float hop = Math.abs((float) Math.sin(ph)) * 34;
            float sq = Math.max(0, (float) Math.cos(ph * 2)) * 0.06f;
            c.save();
            c.scale(1 + sq, 1 - sq, ui.X(x), ui.Y(860));
            ui.art.draw(c, show[i], ui.X(x), ui.Y(860 - hop), 130 * ui.s, i % 2 == 0, gv.time, Art.FACE_NORMAL, 255, false);
            c.restore();
        }
    }

    private void drawStarter(Canvas c, int w, int h) {
        bg(c, w, h, 0xFFB2EBF2, 0xFFDCEDC8);
        float in = MonUi.easeOutCubic(gv.modeT / 0.5f);
        ui.txtShadow(c, "选一个小伙伴吧！", MonUi.W / 2, 130 - (1 - in) * 60, 72, MonUi.alpha(0xFF33691E, in), 0);
        for (int i = 0; i < 3; i++) {
            int sp = Dex.STARTERS[i];
            float x = 380 + i * 420, y = 560;
            boolean on = i == starterSel;
            ui.paint.setColor(on ? 0xFFFFE082 : 0x55FFFFFF);
            ui.rect.set(ui.X(x - 150), ui.Y(y - 30), ui.X(x + 150), ui.Y(y + 40));
            c.drawOval(ui.rect, ui.paint);
            float k = on ? MonUi.easeOutBack(Math.min(1, pickT / 0.35f)) * 0.2f + 1f : 1f;
            float hop = on ? Math.abs((float) Math.sin(gv.time * 4)) * 26 : 0;
            float drop = (1 - MonUi.easeOutBounce(Math.min(1, (gv.modeT - i * 0.12f) / 0.7f))) * -500;
            c.save();
            c.scale(k, k, ui.X(x), ui.Y(y));
            ui.art.draw(c, sp, ui.X(x), ui.Y(y - hop + drop), 220 * ui.s, false, gv.time, on ? Art.FACE_HAPPY : Art.FACE_NORMAL, 255, false);
            c.restore();
            int e = Dex.ELEM[sp];
            ui.txt(c, Dex.NAME[sp], x, y + 110, 48, on ? 0xFF4E342E : 0x994E342E, 0);
            ui.panel(c, x - 40, y + 130, x + 40, y + 172, Dex.ELEM_COLOR[e], 21);
            ui.txt(c, Dex.ELEM_NAME[e], x, y + 162, 30, 0xFFFFFFFF, 0);
        }
        int sp = Dex.STARTERS[starterSel];
        ui.txt(c, Dex.DESC[sp], MonUi.W / 2, 240, 38, 0xFF5D4037, 0);
        ui.txt(c, "◀ ▶ 挑选　　OK 就是它了！", MonUi.W / 2, 860, 36, 0xFF5D4037, 0);
    }

    private void drawTeam(Canvas c, int w, int h) {
        bg(c, w, h, 0xFFFFF3E0, 0xFFFFE0B2);
        float in = closing ? 1 - MonUi.easeInCubic(closeT / 0.3f) : MonUi.easeOutCubic(gv.modeT / 0.4f);
        c.save();
        c.translate(0, (1 - in) * 80 * ui.s);
        Save g = gv.g;
        ui.txt(c, "伙伴", 80, 90, 56, 0xFF6D4C41, -1);
        ui.txt(c, picked < 0 ? "OK 选一个，再 OK 另一个，就能换位置；排第一的会先上场" : "再选一个位置，和它换一换", 260, 86, 30, 0xFF8D6E63, -1);
        for (int i = 0; i < Save.TEAM; i++) slot(c, i, 80 + i * 370, 130, 350, 300, g.team[i], true);
        ui.txt(c, "朋友之家 （" + g.box.size() + "）", 80, 500, 40, 0xFF6D4C41, -1);
        if (g.box.isEmpty()) ui.txt(c, "交到更多朋友，它们会住在这里～", MonUi.W / 2, 620, 34, 0xFFA1887F, 0);
        for (int r = 0; r < 2; r++) for (int col = 0; col < 8; col++) {
            int bi = (boxRow + r) * 8 + col;
            if (bi >= g.box.size()) continue;
            slot(c, 4 + bi, 80 + col * 182, 520 + r * 150, 170, 140, g.box.get(bi), false);
        }
        if ((boxRow + 2) * 8 < g.box.size()) ui.txt(c, "▼", MonUi.W / 2, 830, 30, 0xFF8D6E63, 0);
        if (boxRow > 0) ui.txt(c, "▲", MonUi.W / 2, 512, 26, 0xFF8D6E63, 0);
        // 选中的那只：一行说明
        Mon m = at(cur);
        if (m != null) {
            int[] mv = Dex.moves(m.sp);
            StringBuilder sb = new StringBuilder(m.name()).append("（").append(Dex.ELEM_NAME[m.elem()]).append("）  招式：");
            for (int i = 0; i < 4; i++) { if (i > 0) sb.append("、"); sb.append(Dex.MOVE_NAME[mv[i]]); }
            ui.txt(c, sb.toString(), MonUi.W / 2, 875, 30, 0xFF5D4037, 0);
        }
        c.restore();
    }

    private void slot(Canvas c, int idx, float x, float y, float w, float h, Mon m, boolean big) {
        boolean on = idx == cur, pk = idx == picked;
        float k = on ? 1.03f + 0.015f * (float) Math.sin(gv.time * 5) : 1;
        c.save();
        c.scale(k, k, ui.X(x + w / 2), ui.Y(y + h / 2));
        ui.panel(c, x, y, x + w, y + h, pk ? 0xFFFFE082 : 0xFFFFFDF5, 24);
        if (on) ui.frame(c, x - 4, y - 4, x + w + 4, y + h + 4, 0xFFFF7043, 28, 6);
        if (m != null) {
            float f = m.hp / (float) m.maxHp();
            int face = m.hp <= 0 ? Art.FACE_SLEEP : on ? Art.FACE_HAPPY : Art.FACE_NORMAL;
            float hop = on ? Math.abs((float) Math.sin(gv.time * 4)) * 10 : 0;
            if (big) {
                ui.art.draw(c, m.sp, ui.X(x + w / 2), ui.Y(y + 190 - hop), 150 * ui.s, false, gv.time, face, 255, false);
                ui.txt(c, m.name(), x + 24, y + 238, 34, 0xFF4E342E, -1);
                ui.txt(c, "Lv " + m.lv, x + w - 24, y + 238, 30, 0xFF8D6E63, 1);
                ui.panel(c, x + w - 64, y + 16, x + w - 16, y + 56, Dex.ELEM_COLOR[m.elem()], 20);
                ui.txt(c, Dex.ELEM_NAME[m.elem()], x + w - 40, y + 46, 26, 0xFFFFFFFF, 0);
                ui.bar(c, x + 24, y + 256, w - 48, 14, f, MonUi.hpColor(f));
                ui.bar(c, x + 24, y + 278, w - 48, 8, m.exp / (float) Mon.need(m.lv), 0xFF42A5F5);
                if (m.hp <= 0) ui.txt(c, "Zzz", x + 40, y + 60, 30, 0xFF5C6BC0, -1);
            } else {
                ui.art.draw(c, m.sp, ui.X(x + w / 2), ui.Y(y + 96 - hop), 80 * ui.s, false, gv.time, face, 255, false);
                ui.txt(c, m.name() + " " + m.lv, x + w / 2, y + 128, 22, 0xFF4E342E, 0);
            }
        } else if (big) ui.txt(c, "空位", x + w / 2, y + h / 2 + 12, 34, 0x55795548, 0);
        c.restore();
    }

    private void drawBook(Canvas c, int w, int h) {
        bg(c, w, h, 0xFFE8F5E9, 0xFFC8E6C9);
        float in = closing ? 1 - MonUi.easeInCubic(closeT / 0.3f) : MonUi.easeOutCubic(gv.modeT / 0.4f);
        c.save();
        c.translate(0, (1 - in) * 80 * ui.s);
        Save g = gv.g;
        ui.txt(c, "图鉴", 80, 86, 56, 0xFF2E7D32, -1);
        String cnt = "好朋友 " + g.ownCount() + " / 24";
        float cw = ui.pw("好朋友 88 / 88", 32);
        ui.pill(c, 260 + cw / 2, 74, cnt, 32, 0xFFFFFFFF, 1, cw);
        drawChart(c, 1250, 92);
        for (int i = 0; i < Dex.N; i++) {
            float x = 80 + (i % 8) * 182, y = 160 + (i / 8) * 172;
            boolean on = i == bookSel;
            float k = on ? 1.05f + 0.02f * (float) Math.sin(gv.time * 5) : 1;
            c.save();
            c.scale(k, k, ui.X(x + 85), ui.Y(y + 80));
            ui.panel(c, x, y, x + 170, y + 160, on ? 0xFFFFF59D : 0xCCFFFFFF, 22);
            if (on) ui.frame(c, x - 3, y - 3, x + 173, y + 163, 0xFF66BB6A, 24, 5);
            boolean seen = g.seen(i), own = g.owned(i);
            if (seen) ui.art.draw(c, i, ui.X(x + 85), ui.Y(y + 118), 86 * ui.s, false, gv.time, Art.FACE_NORMAL, own ? 255 : 150, false);
            else ui.art.draw(c, i, ui.X(x + 85), ui.Y(y + 118), 86 * ui.s, false, 0, Art.FACE_NORMAL, 200, true);
            ui.txt(c, (i + 1) + "", x + 16, y + 34, 22, 0xFF8D6E63, -1);
            if (own) ui.txt(c, "♥", x + 150, y + 36, 28, 0xFFFF6F91, 0);
            ui.txt(c, seen ? Dex.NAME[i] : "？？？", x + 85, y + 150, 24, 0xFF4E342E, 0);
            c.restore();
        }
        // 下面：说明
        int i = bookSel;
        float l = 80, t = 690;
        ui.panel(c, l, t, MonUi.W - 80, 870, 0xFFFFFFFF, 26);
        if (g.seen(i)) {
            float pop = MonUi.easeOutBack(Math.min(1, pickT / 0.3f));
            c.save(); c.scale(pop, pop, ui.X(l + 110), ui.Y(t + 150));
            ui.art.draw(c, i, ui.X(l + 110), ui.Y(t + 160), 130 * ui.s, false, gv.time, Art.FACE_HAPPY, 255, false);
            c.restore();
            int e = Dex.ELEM[i];
            ui.txt(c, Dex.NAME[i], l + 220, t + 66, 46, 0xFF33691E, -1);
            float nw = ui.measure(Dex.NAME[i], 46);
            ui.panel(c, l + 236 + nw, t + 30, l + 300 + nw, t + 74, Dex.ELEM_COLOR[e], 22);
            ui.txt(c, Dex.ELEM_NAME[e], l + 268 + nw, t + 63, 30, 0xFFFFFFFF, 0);
            ui.txt(c, Dex.DESC[i], l + 220, t + 122, 34, 0xFF5D4037, -1);
            String extra = g.owned(i) ? "♥ 已经是好朋友啦" : "见过，还没交上朋友";
            if (Dex.EVO_TO[i] >= 0) extra += "　·　" + Dex.EVO_LV[i] + " 级会长大";
            ui.txt(c, extra, l + 220, t + 166, 28, 0xFF8D6E63, -1);
        } else {
            ui.txt(c, "还没见过它，去草丛里找一找吧！", MonUi.W / 2, t + 104, 38, 0xFF8D6E63, 0);
        }
        c.restore();
    }

    /** 属性克制圈：水 → 火 → 花 → 石 → 风 → 水（箭头指向被克制的）。 */
    private void drawChart(Canvas c, float cx, float cy) {
        Paint p = ui.paint;
        float rad = 58;
        ui.panel(c, cx - 140, cy - 84, cx + 140, cy + 84, 0x99FFFFFF, 24);
        int[] order = {Dex.WATER, Dex.FIRE, Dex.FLOWER, Dex.STONE, Dex.WIND};
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 2 / 5, a2 = -Math.PI / 2 + (i + 1) * Math.PI * 2 / 5;
            float x1 = cx + (float) Math.cos(a) * rad, y1 = cy + 6 + (float) Math.sin(a) * rad * 0.75f;
            float x2 = cx + (float) Math.cos(a2) * rad, y2 = cy + 6 + (float) Math.sin(a2) * rad * 0.75f;
            p.setColor(0x88795548);
            p.setStrokeWidth(3 * ui.s);
            float mx = x1 + (x2 - x1) * 0.62f, my = y1 + (y2 - y1) * 0.62f;
            c.drawLine(ui.X(x1 + (x2 - x1) * 0.3f), ui.Y(y1 + (y2 - y1) * 0.3f), ui.X(mx), ui.Y(my), p);
            ui.txt(c, "›", mx, my + 8, 26, 0xFF795548, 0);
        }
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 2 / 5;
            float x = cx + (float) Math.cos(a) * rad, y = cy + 6 + (float) Math.sin(a) * rad * 0.75f;
            p.setColor(Dex.ELEM_COLOR[order[i]]);
            c.drawCircle(ui.X(x), ui.Y(y), 20 * ui.s, p);
            ui.txt(c, Dex.ELEM_NAME[order[i]], x, y + 9, 24, 0xFFFFFFFF, 0);
        }
    }

    private void drawEvolve(Canvas c, int w, int h) {
        bg(c, w, h, 0xFF311B92, 0xFF7E57C2);
        float t = gv.modeT;
        Paint p = ui.paint;
        // 一圈圈光
        for (int i = 0; i < 6; i++) {
            float r = ((t * 120 + i * 90) % 540);
            p.setColor(MonUi.alpha(0xFFFFF59D, 0.25f * (1 - r / 540)));
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(10 * ui.s);
            c.drawCircle(ui.X(800), ui.Y(470), r * ui.s, p);
            p.setStyle(Paint.Style.FILL);
        }
        float size = 300;
        if (!evoDone) {
            // 新旧样子越闪越快
            float freq = 2 + t * t * 3;
            boolean showNew = Math.sin(t * freq * Math.PI) > 0.4 && t > 0.8f;
            float pulse = 1 + 0.06f * (float) Math.sin(t * 10);
            c.save(); c.scale(pulse, pulse, ui.X(800), ui.Y(600));
            ui.art.draw(c, showNew ? evoTo : evoFrom, ui.X(800), ui.Y(620), size * ui.s, false, gv.time, Art.FACE_NORMAL, 255, t > 1.2f);
            c.restore();
            ui.txt(c, "咦？" + Dex.NAME[evoFrom] + " 好像有点不一样了……", 800, 820, 44, 0xFFFFFFFF, 0);
        } else {
            float k = t - 2.4f;
            float e = MonUi.easeOutBack(Math.min(1, k / 0.5f));
            p.setColor(MonUi.alpha(0xFFFFFFFF, 1 - MonUi.clamp01(k / 0.6f)));   // 闪一下白光
            c.drawRect(0, 0, w, h, p);
            c.save(); c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, ui.X(800), ui.Y(620));
            float hop = Math.abs((float) Math.sin(gv.time * 3)) * 20;
            ui.art.draw(c, evoTo, ui.X(800), ui.Y(620 - hop), size * ui.s, false, gv.time, Art.FACE_HAPPY, 255, false);
            c.restore();
            ui.txtShadow(c, Dex.NAME[evoFrom] + " 长大变成了 " + Dex.NAME[evoTo] + "！", 800, 790, 52, 0xFFFFEB3B, 0);
            if (t > 3.4f) ui.txt(c, "按 OK 继续", 800, 860, 34, MonUi.alpha(0xFFFFFFFF, 0.6f + 0.4f * (float) Math.sin(gv.time * 5)), 0);
        }
    }
}
