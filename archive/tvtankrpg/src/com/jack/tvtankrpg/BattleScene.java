package com.jack.tvtankrpg;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.Random;

/**
 * 战斗画面：怪物在左，坦克和伙伴在右。下面左边是说明文字（打字机效果），右边是命令菜单（光标缓动滑动）。
 * Battle.round() 结算完给出一串事件，这里按顺序播放：子弹 / 炮弹飞过去、命中闪白抖动、伤害数字弹出、
 * 被打败的怪转着圈飞上天变成星星。宝宝模式里发呆 6 秒就自动战斗。
 */
final class BattleScene {
    interface Host {
        void sound(int id);
        void battleOver(int outcome, Battle b);
    }

    private static final int INTRO = 0, CMD = 1, ITEM = 2, TARGET = 3, PLAY = 4, END = 5;
    private static final String[] CMD_NAME = {"攻击", "主炮", "道具", "逃跑"};
    private static final String[] CMD_ICON = {"🎯", "💥", "🎒", "🏃"};

    static final class Pop { float x, y, age, life, size; String s; int color; }
    static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }

    private final Art a;
    private final Host host;
    private final Random rnd = new Random();
    private final ArrayList<Pop> pops = new ArrayList<>(), popPool = new ArrayList<>();
    private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();

    Battle b;
    private GameState g;
    private boolean baby, auto;
    private int area, phase, cmdSel, itemSel, targetSel, pendingCmd;
    private float phaseT, idleT, shake, bigFlash, selX, selY, menuT;
    private ArrayList<Battle.Ev> queue;
    private int qi;
    private float evT, evDur, evImpact;
    private boolean impactDone;
    private String msg = "";
    private float msgChars;
    // 显示用的数值（命中那一刻才变，再缓动追过去）
    private float[] enVis, enShown, enShake, enKo, enLunge;
    private Critter[] enC;   // 每个敌人自己的一份角色（受伤闪白、动作各管各的）
    private float tankVis, heroVis, friendVis, dogVis, shellsVis;
    private float tankShown, heroShown, friendShown, dogShown;
    private final float[] pShake = new float[4], pLunge = new float[4];
    private float recoil, heroOut, victory;
    private Shader sky;
    private int skyKey = -1;

    BattleScene(Art a, Host host) { this.a = a; this.host = host; }

    void start(GameState g, int[] ids, int area, boolean baby) {
        this.g = g; this.baby = baby; this.area = area;
        b = new Battle(g, ids, baby, rnd);
        int n = ids.length;
        enVis = new float[n]; enShown = new float[n]; enShake = new float[n]; enKo = new float[n]; enLunge = new float[n];
        enC = new Critter[n];
        for (int i = 0; i < n; i++) { enVis[i] = enShown[i] = b.en[i].hp; enKo[i] = -1; enC[i] = Art.makeMonster(b.en[i].kind); }
        tankVis = tankShown = g.tankHp; heroVis = heroShown = g.heroHp; friendVis = friendShown = g.friendHp; dogVis = dogShown = g.dogHp;
        shellsVis = g.shells;
        heroOut = exposed() ? 1 : 0;
        phase = INTRO; phaseT = 0; cmdSel = 0; idleT = 0; auto = false; victory = 0;
        pops.clear(); bits.clear(); queue = null;
        StringBuilder sb = new StringBuilder();
        if (b.boss) sb.append(b.bossIdx == 5 ? "最终大战！" : "悬赏怪 ").append(b.en[0].name).append(" 出现了！");
        else {
            for (int i = 0; i < n; i++) { if (i > 0) sb.append("、"); sb.append(b.en[i].name); }
            sb.append(" 跳出来了！");
        }
        say(sb.toString());
        recoil = 0; shake = 0; bigFlash = 0;
        float[] p = cmdPos(0);
        selX = p[0]; selY = p[1];
    }

    private boolean exposed() { return !g.inTank || tankVis <= 0; }

    private void say(String s) { msg = s == null ? "" : s; msgChars = 0; }

    // ---------------------------------------------------------------- 输入
    /** 战斗里的返回键：子菜单里就退回命令菜单（返回 true）；否则交给外面打开暂停卡片。 */
    boolean back() {
        if (phase == ITEM || phase == TARGET) { phase = CMD; menuT = 0; host.sound(Sfx.CANCEL); return true; }
        return false;
    }

    void key(int k, boolean ok) {
        idleT = 0;
        if (auto && phase == CMD) auto = false;
        switch (phase) {
            case PLAY:
                if (ok) {   // 快进：没命中前跳到命中，命中后直接下一条
                    if (evT < evImpact) evT = evImpact; else evT = Math.max(evT, evDur - 0.05f);
                }
                return;
            case CMD: {
                if (ok) { choose(cmdSel); return; }
                int r = cmdSel / 2, c = cmdSel % 2;
                if (k == KeyEvent.KEYCODE_DPAD_UP) r = 0;
                else if (k == KeyEvent.KEYCODE_DPAD_DOWN) r = 1;
                else if (k == KeyEvent.KEYCODE_DPAD_LEFT) c = 0;
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) c = 1;
                else return;
                if (r * 2 + c != cmdSel) { cmdSel = r * 2 + c; host.sound(Sfx.MOVE); }
                return;
            }
            case ITEM:
                if (ok) {
                    if (g.items[itemSel] <= 0) { host.sound(Sfx.BUMP); return; }
                    host.sound(Sfx.OK);
                    run(Battle.C_ITEM, b.firstAlive(), itemSel);
                    return;
                }
                if (k == KeyEvent.KEYCODE_DPAD_UP) { itemSel = (itemSel + 3) % 4; host.sound(Sfx.MOVE); }
                else if (k == KeyEvent.KEYCODE_DPAD_DOWN) { itemSel = (itemSel + 1) % 4; host.sound(Sfx.MOVE); }
                return;
            case TARGET:
                if (ok) { host.sound(Sfx.OK); run(pendingCmd, targetSel, 0); return; }
                if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_UP) { targetSel = nextAlive(targetSel, -1); host.sound(Sfx.MOVE); }
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_DOWN) { targetSel = nextAlive(targetSel, 1); host.sound(Sfx.MOVE); }
                return;
            default:
        }
    }

    private int nextAlive(int from, int d) {
        int n = b.en.length;
        for (int k = 1; k <= n; k++) { int i = ((from + d * k) % n + n) % n; if (b.en[i].alive) return i; }
        return from;
    }

    private boolean cannonOk() { return g.inTank && g.tankHp > 0 && (g.shells > 0 || baby); }

    private void choose(int cmd) {
        if (cmd == Battle.C_CANNON && !cannonOk()) {
            host.sound(Sfx.BUMP);
            say(!g.inTank ? "下车了，用不了主炮。" : g.tankHp <= 0 ? "坦克坏了，先用修理包吧！" : "没有炮弹啦，用炮弹箱补一补！");
            return;
        }
        host.sound(Sfx.OK);
        if (cmd == Battle.C_ITEM) { phase = ITEM; menuT = 0; itemSel = firstItem(); return; }
        if (cmd == Battle.C_FLEE) { run(cmd, 0, 0); return; }
        if (b.aliveCount() > 1) { pendingCmd = cmd; targetSel = b.firstAlive(); phase = TARGET; menuT = 0; return; }
        run(cmd, b.firstAlive(), 0);
    }

    private int firstItem() { for (int i = 0; i < 4; i++) if (g.items[i] > 0) return i; return 0; }

    private void run(int cmd, int target, int item) {
        queue = b.round(cmd, target, item);
        qi = -1;
        phase = PLAY;
        nextEvent();
    }

    // ---------------------------------------------------------------- 播放事件
    private void nextEvent() {
        qi++;
        if (qi >= queue.size()) {
            syncVis();
            if (b.outcome != 0) { phase = END; phaseT = 0; }
            else { phase = CMD; menuT = 0; idleT = 0; say(auto ? "👶 自动战斗中……按任意键自己来" : "要怎么做呢？"); }
            return;
        }
        Battle.Ev e = queue.get(qi);
        evT = 0; impactDone = false;
        switch (e.type) {
            case Battle.EV_GUN: evDur = 0.8f; evImpact = 0.3f; host.sound(Sfx.GUN); break;
            case Battle.EV_CANNON: evDur = 1.0f; evImpact = 0.42f; recoil = 1; shake = Math.max(shake, 0.15f); host.sound(Sfx.CANNON); break;
            case Battle.EV_SPLASH: evDur = 0.35f; evImpact = 0.02f; break;
            case Battle.EV_MELEE: evDur = 0.8f; evImpact = 0.28f; break;
            case Battle.EV_ENEMY: evDur = 0.85f; evImpact = 0.32f; break;
            case Battle.EV_BIG: evDur = 1.2f; evImpact = 0.55f; host.sound(Sfx.ROAR); break;
            case Battle.EV_MISS: evDur = 0.75f; evImpact = 0.32f; break;
            case Battle.EV_KO: evDur = 0.8f; evImpact = 0.02f; break;
            case Battle.EV_HEAL: evDur = 0.9f; evImpact = 0.15f; break;
            case Battle.EV_SHELLS: evDur = 0.8f; evImpact = 0.15f; break;
            case Battle.EV_TANKDOWN: evDur = 1.1f; evImpact = 0.1f; break;
            case Battle.EV_FAINT: evDur = 0.9f; evImpact = 0.1f; break;
            case Battle.EV_FLEE: evDur = 1.0f; evImpact = 0.1f; host.sound(Sfx.FLEE); break;
            case Battle.EV_WIN: evDur = 1.6f; evImpact = 0.05f; host.sound(Sfx.WIN); break;
            case Battle.EV_LEVEL: evDur = 1.5f; evImpact = 0.05f; host.sound(Sfx.LEVEL); break;
            case Battle.EV_LOSE: evDur = 1.8f; evImpact = 0.05f; host.sound(Sfx.SOFT); break;
            default: evDur = 1.0f; evImpact = 0.05f;
        }
        if (e.msg != null) say(e.msg);
    }

    private void impact(Battle.Ev e) {
        int d = e.dst;
        switch (e.type) {
            case Battle.EV_GUN: case Battle.EV_CANNON: case Battle.EV_SPLASH: case Battle.EV_MELEE: {
                int i = d - Battle.ENEMY;
                if (i < 0 || i >= enVis.length) break;
                enVis[i] = Math.max(0, enVis[i] - e.val);
                enShake[i] = e.type == Battle.EV_CANNON ? 0.45f : 0.3f;
                enC[i].hurt();
                float[] p = enemyPos(i);
                pop(p[0], p[1] - 170 * p[2], String.valueOf(e.val), e.type == Battle.EV_CANNON ? Color.rgb(255, 213, 79) : Color.WHITE, e.type == Battle.EV_CANNON ? 72 : 58);
                burst(p[0], p[1] - 80 * p[2], e.type == Battle.EV_CANNON ? 22 : 8, e.type == Battle.EV_CANNON ? Color.rgb(255, 167, 38) : Color.rgb(255, 241, 118), e.type == Battle.EV_CANNON);
                if (e.type == Battle.EV_CANNON) shake = Math.max(shake, 0.35f);
                if (e.type != Battle.EV_CANNON) host.sound(Sfx.HIT);
                break;
            }
            case Battle.EV_ENEMY: case Battle.EV_BIG: {
                if (d == Battle.TANK) tankVis = Math.max(0, tankVis - e.val);
                else if (d == Battle.HERO) heroVis = Math.max(0, heroVis - e.val);
                else if (d == Battle.FRIEND) friendVis = Math.max(0, friendVis - e.val);
                else if (d == Battle.DOG) dogVis = Math.max(0, dogVis - e.val);
                if (d >= 0 && d < 4) pShake[d] = 0.35f;
                if (d == Battle.HERO) a.heroT.hurt();
                else if (d == Battle.FRIEND) a.npcToon(MapData.L_MEI).hurt();
                else if (d == Battle.DOG) a.dogC.hurt();
                float[] p = partyPos(d);
                pop(p[0], p[1] - (d == Battle.TANK ? 260 : 130), String.valueOf(e.val), Color.rgb(255, 138, 128), 58);
                burst(p[0], p[1] - (d == Battle.TANK ? 120 : 60), 6, Color.rgb(255, 255, 255), false);
                if (e.type == Battle.EV_BIG) { shake = 0.5f; bigFlash = 1; }
                else shake = Math.max(shake, 0.12f);
                host.sound(Sfx.OUCH);
                break;
            }
            case Battle.EV_MISS: {
                float[] p = partyPos(d);
                pop(p[0], p[1] - (d == Battle.TANK ? 260 : 130), "躲开了！", Color.rgb(129, 212, 250), 46);
                host.sound(Sfx.MOVE);
                break;
            }
            case Battle.EV_KO: {
                int i = d - Battle.ENEMY;
                if (i >= 0 && i < enKo.length) {
                    enKo[i] = 0;
                    float[] p = enemyPos(i);
                    burst(p[0], p[1] - 90 * p[2], 26, Color.rgb(255, 235, 59), true);
                }
                host.sound(Sfx.STAR);
                break;
            }
            case Battle.EV_HEAL: {
                if (d == Battle.TANK) tankVis = Math.min(g.tankMax(), tankVis + e.val);
                else { heroVis = g.heroHp; friendVis = g.friendHp; dogVis = g.dogHp; }
                float[] p = partyPos(d);
                pop(p[0], p[1] - (d == Battle.TANK ? 260 : 130), "+" + e.val, Color.rgb(178, 255, 89), 58);
                burst(p[0], p[1] - (d == Battle.TANK ? 140 : 70), 12, Color.rgb(178, 255, 89), true);
                host.sound(Sfx.HEAL);
                break;
            }
            case Battle.EV_SHELLS: {
                shellsVis = g.shells;
                float[] p = partyPos(Battle.TANK);
                pop(p[0], p[1] - 260, "炮弹 +10", Color.rgb(255, 213, 79), 50);
                host.sound(Sfx.COIN);
                break;
            }
            case Battle.EV_TANKDOWN: tankVis = 0; shake = 0.3f; host.sound(Sfx.BUMP); break;
            case Battle.EV_FAINT:
                if (d == Battle.HERO) heroVis = 0; else if (d == Battle.FRIEND) friendVis = 0; else if (d == Battle.DOG) dogVis = 0;
                break;
            case Battle.EV_WIN: syncVis(); break;
            case Battle.EV_LEVEL: {
                syncVis();
                float[] p = partyPos(Battle.HERO);
                pop(p[0], p[1] - 300, "Lv " + e.val + "！", Color.rgb(255, 213, 79), 76);
                burst(p[0], p[1] - 200, 30, Color.rgb(255, 213, 79), true);
                break;
            }
            default:
        }
        if (e.type == Battle.EV_CANNON && !baby) shellsVis = Math.max(0, shellsVis - 1);
    }

    private void syncVis() {
        tankVis = g.tankHp; heroVis = g.heroHp; friendVis = g.friendHp; dogVis = g.dogHp; shellsVis = g.shells;
    }

    // ---------------------------------------------------------------- 更新
    void update(float dt) {
        phaseT += dt;
        menuT = Math.min(1, menuT + dt / 0.3f);
        msgChars += dt * 40;
        shake = Math.max(0, shake - dt);
        bigFlash = Math.max(0, bigFlash - dt * 2.5f);
        recoil = Math.max(0, recoil - dt * 3);
        float k = Math.min(1, dt * 6);
        for (int i = 0; i < enVis.length; i++) {
            enShown[i] += (enVis[i] - enShown[i]) * k;
            enShake[i] = Math.max(0, enShake[i] - dt);
            if (enKo[i] >= 0) enKo[i] += dt;
            enLunge[i] = Math.max(0, enLunge[i] - dt);
            enC[i].pose = enKo[i] >= 0 ? Toon.HURT : enLunge[i] > 0 ? Toon.JUMP : Toon.IDLE;
            enC[i].update(dt);
        }
        for (int i = 0; i < 4; i++) { pShake[i] = Math.max(0, pShake[i] - dt); pLunge[i] = Math.max(0, pLunge[i] - dt); }
        tankShown += (tankVis - tankShown) * k; heroShown += (heroVis - heroShown) * k;
        friendShown += (friendVis - friendShown) * k; dogShown += (dogVis - dogShown) * k;
        heroOut += ((exposed() ? 1 : 0) - heroOut) * Math.min(1, dt * 4);
        if (b.outcome == 1 && phase == END || (phase == PLAY && qi >= 0 && qi < queue.size() && (queue.get(qi).type == Battle.EV_WIN || queue.get(qi).type == Battle.EV_LEVEL) && b.outcome == 1))
            victory += dt;
        // 光标缓动滑到当前命令
        float[] p = cmdPos(cmdSel);
        selX += (p[0] - selX) * Math.min(1, dt * 16);
        selY += (p[1] - selY) * Math.min(1, dt * 16);

        for (int i = pops.size() - 1; i >= 0; i--) { Pop o = pops.get(i); o.age += dt; if (o.age >= o.life) popPool.add(pops.remove(i)); }
        for (int i = bits.size() - 1; i >= 0; i--) {
            Bit o = bits.get(i);
            o.life -= dt; o.x += o.vx * dt; o.y += o.vy * dt; o.vy += 900 * dt; o.vx *= 1 - dt * 1.5f;
            if (o.life <= 0) bitPool.add(bits.remove(i));
        }

        switch (phase) {
            case INTRO:
                if (phaseT > 1.1f) { phase = CMD; menuT = 0; say("要怎么做呢？"); }
                break;
            case CMD:
                idleT += dt;
                if (baby && (idleT > 6f || (auto && idleT > 1.0f))) {
                    auto = true;
                    int[] c = b.ai();
                    run(c[0], c[1], c[2]);
                }
                break;
            case PLAY: {
                Battle.Ev e = queue.get(qi);
                float before = evT;
                evT += dt;
                if (e.type == Battle.EV_MELEE && before == 0 && e.src >= 0 && e.src < 4) pLunge[e.src] = 0.5f;
                if ((e.type == Battle.EV_ENEMY || e.type == Battle.EV_BIG || e.type == Battle.EV_MISS) && before == 0) {
                    int i = e.src - Battle.ENEMY;
                    if (i >= 0 && i < enLunge.length) enLunge[i] = e.type == Battle.EV_BIG ? 0.9f : 0.6f;
                }
                if (!impactDone && evT >= evImpact) { impactDone = true; impact(e); }
                if (evT >= evDur) nextEvent();
                break;
            }
            case END:
                if (phaseT > 0.7f) { phase = -1; host.battleOver(b.outcome, b); }
                break;
            default:
        }
    }

    private void pop(float x, float y, String s, int color, float size) {
        Pop p = popPool.isEmpty() ? new Pop() : popPool.remove(popPool.size() - 1);
        p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.age = 0; p.life = 1.0f;
        pops.add(p);
    }

    private void burst(float x, float y, int n, int color, boolean stars) {
        for (int i = 0; i < n && bits.size() < 160; i++) {
            Bit o = bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1);
            double ang = rnd.nextFloat() * Math.PI * 2;
            float sp = 200 + rnd.nextFloat() * 420;
            o.x = x; o.y = y; o.vx = (float) Math.cos(ang) * sp; o.vy = (float) Math.sin(ang) * sp - 260;
            o.max = o.life = 0.5f + rnd.nextFloat() * 0.5f; o.color = color; o.star = stars && i % 2 == 0; o.size = 6 + rnd.nextFloat() * 6;
            bits.add(o);
        }
    }

    // ---------------------------------------------------------------- 位置
    /** 怪物 i 的脚下位置和大小 {x, y, scale}（虚拟坐标）。 */
    private float[] enemyPos(int i) {
        int n = b.en.length;
        if (b.boss) return new float[]{480, 650, b.bossIdx == 5 ? 1.15f : 1.55f};
        if (n == 1) return new float[]{480, 640, 1.25f};
        if (n == 2) return new float[]{i == 0 ? 330 : 650, i == 0 ? 600 : 650, 1.05f};
        float[][] p = {{250, 560}, {500, 660}, {720, 540}};
        return new float[]{p[i][0], p[i][1], 0.95f};
    }

    /** 队伍成员的脚下位置 {x, y}。 */
    private float[] partyPos(int who) {
        float out = Art.clamp01(heroOut);
        switch (who) {
            case Battle.TANK: return new float[]{1260, 650};
            case Battle.HERO: {
                if (!g.inTank) return new float[]{1180, 650};
                float e = Art.easeOutCubic(out);
                return new float[]{1280 + (1050 - 1280) * e, 430 + (660 - 430) * e - (float) Math.sin(out * Math.PI) * 120};
            }
            case Battle.FRIEND: return g.inTank ? new float[]{1470, 600} : new float[]{1350, 620};
            default: return g.inTank ? new float[]{960, 670} : new float[]{1040, 670};
        }
    }

    private float[] cmdPos(int i) { return new float[]{1110 + (i % 2) * 230, 742 + (i / 2) * 82}; }

    // ---------------------------------------------------------------- 绘制
    void draw(Canvas c, int w, int h) {
        float sx = shake > 0 ? (rnd.nextFloat() - 0.5f) * 30 * shake * a.s : 0, sy = shake > 0 ? (rnd.nextFloat() - 0.5f) * 30 * shake * a.s : 0;
        float ox0 = a.ox, oy0 = a.oy;
        a.ox += sx; a.oy += sy;
        background(c, w, h);
        float intro = Art.easeOutBack(phaseT / 0.7f);
        boolean inIntro = phase == INTRO;
        // 怪物
        for (int i = 0; i < b.en.length; i++) drawEnemy(c, i, inIntro ? i * 0.12f : -1);
        // 队伍
        float slide = inIntro ? (1 - Art.easeOutCubic(phaseT / 0.8f)) * 700 : 0;
        c.save();
        c.translate(slide * a.s, 0);
        drawParty(c);
        c.restore();
        drawShots(c);
        // 粒子和飘字
        for (Bit o : bits) {
            float al = Math.min(1, o.life / o.max * 1.6f);
            if (o.star) {
                a.text.setTextSize(o.size * 4 * a.s);
                a.text.setColor(Art.alpha(o.color, al));
                c.drawText("★", a.X(o.x), a.Y(o.y) + o.size * 1.4f * a.s, a.text);
            } else {
                a.paint.setColor(Art.alpha(o.color, al));
                c.drawCircle(a.X(o.x), a.Y(o.y), o.size * a.s, a.paint);
            }
        }
        for (Pop p : pops) {
            float t = p.age / p.life, k = Art.easeOutBack(Math.min(1, p.age / 0.25f));
            float y = p.y - 80 * Art.easeOutCubic(t);
            float al = t < 0.65f ? 1 : 1 - (t - 0.65f) / 0.35f;
            a.text.setTextSize(p.size * a.s);
            c.save();
            c.scale(k, k, a.X(p.x), a.Y(y));
            a.text.setColor(Color.argb((int) (140 * al), 0, 0, 0));
            c.drawText(p.s, a.X(p.x) + 4 * a.s, a.Y(y) + 4 * a.s, a.text);
            a.text.setColor(Art.alpha(p.color, al));
            c.drawText(p.s, a.X(p.x), a.Y(y), a.text);
            c.restore();
        }
        a.ox = ox0; a.oy = oy0;
        if (bigFlash > 0) { a.paint.setColor(Color.argb((int) (150 * bigFlash), 255, 255, 255)); c.drawRect(0, 0, w, h, a.paint); }
        drawStatus(c);
        drawBottom(c, intro);
    }

    private void background(Canvas c, int w, int h) {
        int top, mid, ground, ground2;
        switch (area) {
            case 4: top = Color.rgb(255, 204, 128); mid = Color.rgb(255, 236, 179); ground = Color.rgb(240, 210, 140); ground2 = Color.rgb(222, 188, 112); break;
            case 6: top = Color.rgb(176, 190, 197); mid = Color.rgb(236, 239, 241); ground = Color.rgb(170, 154, 134); ground2 = Color.rgb(150, 134, 116); break;
            case 2: case 5: top = Color.rgb(49, 27, 46); mid = Color.rgb(94, 64, 90); ground = Color.rgb(120, 110, 130); ground2 = Color.rgb(96, 86, 106); break;
            case 7: top = Color.rgb(40, 20, 90); mid = Color.rgb(103, 58, 183); ground = Color.rgb(197, 202, 233); ground2 = Color.rgb(159, 168, 218); break;
            case 3: top = Color.rgb(100, 181, 246); mid = Color.rgb(200, 230, 201); ground = Color.rgb(102, 170, 80); ground2 = Color.rgb(85, 145, 66); break;
            default: top = Color.rgb(129, 212, 250); mid = Color.rgb(225, 245, 254); ground = Color.rgb(139, 195, 74); ground2 = Color.rgb(104, 159, 56);
        }
        int key = area * 100000 + h;
        if (key != skyKey) { sky = new LinearGradient(0, a.Y(0), 0, a.Y(470), top, mid, Shader.TileMode.CLAMP); skyKey = key; }
        a.paint.setStyle(Paint.Style.FILL);
        a.paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留透明度让背景变暗
        a.paint.setShader(sky);
        c.drawRect(0, 0, w, a.Y(480), a.paint);
        a.paint.setShader(null);
        // 远景
        a.paint.setColor(Art.dark(mid, 0.8f));
        a.path.reset();
        a.path.moveTo(0, a.Y(480));
        for (float x = -100; x <= Art.W + 100; x += 40) a.path.lineTo(a.X(x), a.Y(430 - 50 * (float) Math.abs(Math.sin((x + area * 90) / 210f))));
        a.path.lineTo(w, a.Y(480)); a.path.close();
        c.drawPath(a.path, a.paint);
        a.paint.setColor(ground);
        c.drawRect(0, a.Y(460), w, h, a.paint);
        a.paint.setColor(ground2);
        for (int i = 0; i < 16; i++) {
            float x = (i * 211) % 1600, y = 500 + (i * 97) % 150;
            c.drawCircle(a.X(x), a.Y(y), (8 + i % 3 * 4) * a.s, a.paint);
        }
        if (area == 2 || area == 5 || area == 7) {   // 洞里的小亮点
            for (int i = 0; i < 12; i++) {
                float x = (i * 137) % 1600, y = 40 + (i * 71) % 360;
                a.paint.setColor(Color.argb((int) (90 + 80 * Math.sin(a.time * 2 + i)), 255, 248, 200));
                c.drawCircle(a.X(x), a.Y(y), 4 * a.s, a.paint);
            }
        } else {
            a.paint.setColor(Color.argb(220, 255, 255, 255));
            for (int i = 0; i < 3; i++) {
                float cx = ((i * 520 + a.time * 12) % 1900) - 150, cy = 90 + i % 2 * 70;
                c.drawCircle(a.X(cx), a.Y(cy), 32 * a.s, a.paint);
                c.drawCircle(a.X(cx + 40), a.Y(cy - 14), 42 * a.s, a.paint);
                c.drawCircle(a.X(cx + 84), a.Y(cy), 30 * a.s, a.paint);
            }
        }
    }

    private void drawEnemy(Canvas c, int i, float delay) {
        Battle.Enemy e = b.en[i];
        float[] p = enemyPos(i);
        float x = p[0], y = p[1], k = p[2];
        float ko = enKo[i];
        if (ko > 1.0f) return;
        if (delay >= 0) {   // 入场：从左边弹进来
            float t = Art.easeOutBack((phaseT - delay) / 0.6f);
            x = -300 + (x + 300) * t;
        }
        if (enShake[i] > 0) x += (float) Math.sin(enShake[i] * 60) * 18 * enShake[i] / 0.3f;
        if (enLunge[i] > 0) {
            float d = enLunge[i] > 0.9f ? 0 : enLunge[i];
            float t = 1 - d / 0.6f;   // 0→1
            float push = t < 0.45f ? Art.easeOutBack(t / 0.45f) : 1 - Art.easeInOutCubic((t - 0.45f) / 0.55f);
            x += push * 120;
        }
        float rot = 0, sc = 1, alpha = 1;
        if (ko >= 0) {   // 被打败：转着圈飞上天，越来越小
            float t = Art.clamp01(ko / 0.9f);
            y -= 520 * Art.easeOutCubic(t);
            x += 160 * t;
            rot = 540 * t;
            sc = 1 - 0.8f * Art.easeInCubic(t);
            alpha = 1 - Art.easeInCubic(t);
        }
        // 落地挤压：被打时压扁再弹回
        float sq = enShake[i] > 0 ? (float) Math.sin(enShake[i] * 20) * 0.12f * enShake[i] / 0.3f : 0;
        c.save();
        c.translate(a.X(x), a.Y(y));
        c.scale(a.s * k * sc * (1 + sq), a.s * k * sc * (1 - sq));
        if (rot != 0) c.rotate(rot, 0, -80);
        if (alpha < 1) c.saveLayerAlpha(-260, -420, 260, 60, (int) (255 * alpha), Canvas.ALL_SAVE_FLAG);
        a.monster(c, enC[i], e.kind, e.id < Data.M_COLOR.length ? Data.M_COLOR[e.id] : Color.GRAY);
        if (ko >= 0) {   // 晕晕的星星眼
            for (int s = 0; s < 3; s++) {
                double an = a.time * 8 + s * Math.PI * 2 / 3;
                a.text.setTextSize(30);
                a.text.setColor(Color.rgb(255, 235, 59));
                c.drawText("★", (float) Math.cos(an) * 50, -150 + (float) Math.sin(an) * 12, a.text);
            }
        }
        if (alpha < 1) c.restore();
        c.restore();
        if (ko >= 0 || !e.alive && ko < 0 && enVis[i] <= 0) return;
        // 名字和血条
        float top = y - (e.kind == Data.K_GIANT ? 380 : e.kind == Data.K_BLIMP ? 220 : e.kind == Data.K_CRAB ? 220 : 170) * k - 30;
        a.text.setTextSize(26 * a.s);
        a.text.setColor(Color.argb(150, 0, 0, 0));
        c.drawText(e.name, a.X(x) + 2 * a.s, a.Y(top) + 2 * a.s, a.text);
        a.text.setColor(Color.WHITE);
        c.drawText(e.name, a.X(x), a.Y(top), a.text);
        a.bar(c, a.X(x - 70), a.Y(top + 10), 140 * a.s, 12 * a.s, enShown[i] / e.max, Color.rgb(255, 112, 67));
        if (phase == TARGET && i == targetSel) {   // 选目标：上下跳的箭头
            float by = top - 40 - Math.abs((float) Math.sin(a.time * 6)) * 16;
            a.text.setTextSize(52 * a.s);
            a.text.setColor(Color.rgb(255, 235, 59));
            c.drawText("▼", a.X(x), a.Y(by), a.text);
        }
    }

    private void drawParty(Canvas c) {
        boolean tankBroken = tankVis <= 0;
        float hop = victory > 0 ? Math.abs((float) Math.sin(victory * 7)) * 22 : 0;
        if (g.inTank) {
            float[] p = partyPos(Battle.TANK);
            float x = p[0] + (pShake[Battle.TANK] > 0 ? (float) Math.sin(pShake[Battle.TANK] * 70) * 16 : 0);
            c.save();
            c.translate(a.X(x), a.Y(p[1] - hop * 0.5f));
            c.scale(a.s, a.s);
            a.tankSide(c, g.cannon, g.armor, g.engine, recoil, a.time, heroOut < 0.5f, tankBroken);
            c.restore();
        }
        if (b.hasFriend()) drawHuman(c, Battle.FRIEND, friendVis <= 0, hop);
        if (b.hasDog()) {
            float[] p = partyPos(Battle.DOG);
            float x = p[0] - lungeOff(Battle.DOG) + (pShake[Battle.DOG] > 0 ? (float) Math.sin(pShake[Battle.DOG] * 70) * 12 : 0);
            c.save();
            c.translate(a.X(x), a.Y(p[1] - hop));
            c.scale(a.s * 1.1f, a.s * (dogVis <= 0 ? 0.6f : 1.1f));
            a.dog(c, dogVis <= 0 ? Toon.SLEEP : pLunge[Battle.DOG] > 0 ? Toon.RUN : victory > 0 ? Toon.HAPPY : Toon.IDLE);
            c.restore();
        }
        if (!g.inTank || heroOut > 0.5f) drawHuman(c, Battle.HERO, heroVis <= 0, hop);
    }

    private float lungeOff(int who) {
        if (pLunge[who] <= 0) return 0;
        float t = 1 - pLunge[who] / 0.5f;
        return (t < 0.5f ? Art.easeOutCubic(t / 0.5f) : 1 - Art.easeInOutCubic((t - 0.5f) / 0.5f)) * 160;
    }

    private void drawHuman(Canvas c, int who, boolean fainted, float hop) {
        float[] p = partyPos(who);
        float x = p[0] - lungeOff(who) + (pShake[who] > 0 ? (float) Math.sin(pShake[who] * 70) * 12 : 0);
        c.save();
        c.translate(a.X(x), a.Y(p[1] - (fainted ? 0 : hop)));
        c.scale(a.s * 1.25f, a.s * 1.25f);
        if (fainted) c.rotate(-80, 0, -10);
        a.person(c, who == Battle.FRIEND, fainted ? Toon.HURT : pLunge[who] > 0 ? Toon.RUN : hop > 0 ? Toon.HAPPY : Toon.IDLE);
        c.restore();
    }

    /** 子弹 / 炮弹 / 近身的特效。 */
    private void drawShots(Canvas c) {
        if (phase != PLAY || queue == null || qi < 0 || qi >= queue.size()) return;
        Battle.Ev e = queue.get(qi);
        if (e.type != Battle.EV_GUN && e.type != Battle.EV_CANNON) return;
        int i = e.dst - Battle.ENEMY;
        if (i < 0 || i >= b.en.length) return;
        float[] tp = enemyPos(i);
        float tx = tp[0], ty = tp[1] - 80 * tp[2];
        float fx, fy;
        if (e.type == Battle.EV_CANNON || (e.src == Battle.HERO && g.inTank)) {
            fx = 1260 - 30 - (120 + g.cannon * 12); fy = 650 - 158;
        } else {
            float[] pp = partyPos(e.src);
            fx = pp[0] - 30; fy = pp[1] - 70;
        }
        if (e.type == Battle.EV_CANNON) {
            float t = evT / evImpact;
            if (t <= 1) {
                float et = Art.easeInOutCubic(t);
                float x = fx + (tx - fx) * et, y = fy + (ty - fy) * et - (float) Math.sin(t * Math.PI) * 140;
                a.paint.setColor(Color.rgb(66, 66, 66));
                c.drawCircle(a.X(x), a.Y(y), 18 * a.s, a.paint);
                a.paint.setColor(Color.argb(160, 255, 255, 255));
                c.drawCircle(a.X(x - 5), a.Y(y - 5), 6 * a.s, a.paint);
                if (t < 0.25f) {   // 炮口火光
                    a.paint.setColor(Color.argb((int) (255 * (1 - t / 0.25f)), 255, 213, 79));
                    c.drawCircle(a.X(fx), a.Y(fy), (30 + 40 * t) * a.s, a.paint);
                }
            } else {
                float bt = Art.clamp01((evT - evImpact) / 0.4f), r = 60 + 120 * Art.easeOutCubic(bt);
                a.paint.setColor(Color.argb((int) (220 * (1 - bt)), 255, 183, 77));
                c.drawCircle(a.X(tx), a.Y(ty), r * a.s, a.paint);
                a.paint.setColor(Color.argb((int) (240 * (1 - bt)), 255, 245, 157));
                c.drawCircle(a.X(tx), a.Y(ty), r * 0.55f * a.s, a.paint);
            }
        } else {
            for (int k = 0; k < 3; k++) {
                float t = (evT - k * 0.06f) / (evImpact - 0.06f);
                if (t < 0 || t > 1) continue;
                float et = Art.easeInCubic(t) * 0.4f + t * 0.6f;
                float x = fx + (tx - fx) * et, y = fy + (ty - fy) * et;
                a.paint.setColor(Color.rgb(255, 235, 59));
                a.rect.set(a.X(x - 14), a.Y(y - 5), a.X(x + 14), a.Y(y + 5));
                c.drawRoundRect(a.rect, 5 * a.s, 5 * a.s, a.paint);
            }
        }
    }

    private void drawStatus(Canvas c) {
        int rows = 2 + (b.hasFriend() ? 1 : 0) + (b.hasDog() ? 1 : 0);
        float l = a.X(1010), t = a.Y(18), r = a.X(1582), rowH = 50 * a.s;
        a.panel(c, l, t, r, t + rowH * rows + 26 * a.s, Color.argb(215, 33, 43, 54));
        float y = t + 13 * a.s + rowH / 2;
        float size = 28 * a.s;
        a.text.setTextSize(size);
        a.text.setTextAlign(Paint.Align.LEFT);
        // 坦克
        a.text.setColor(g.inTank ? Color.WHITE : Color.argb(140, 255, 255, 255));
        c.drawText("🛡 圆圆号", l + 22 * a.s, y + size * 0.36f, a.text);
        a.bar(c, l + 170 * a.s, y - 9 * a.s, 190 * a.s, 18 * a.s, tankShown / g.tankMax(), tankVis <= 0 ? Color.rgb(158, 158, 158) : Color.rgb(102, 187, 106));
        a.text.setColor(Color.WHITE);
        c.drawText(Math.round(tankShown) + "/" + g.tankMax(), l + 372 * a.s, y + size * 0.36f, a.text);
        y += rowH;
        // 小星 + 炮弹
        humanRow(c, "小星", heroShown, g.heroMax(), l, y, size);
        a.text.setColor(Color.rgb(255, 213, 79));
        c.drawText(baby ? "💥 ∞" : "💥 " + Math.round(shellsVis), l + 470 * a.s, y - rowH + size * 0.36f, a.text);
        y += rowH;
        if (b.hasFriend()) { humanRow(c, "小美", friendShown, g.friendMax(), l, y, size); y += rowH; }
        if (b.hasDog()) humanRow(c, "豆豆", dogShown, g.dogMax(), l, y, size);
        a.text.setTextAlign(Paint.Align.CENTER);
    }

    private void humanRow(Canvas c, String name, float hp, int max, float l, float y, float size) {
        a.text.setColor(hp <= 0.5f ? Color.rgb(255, 138, 128) : Color.WHITE);
        c.drawText(name + (hp <= 0.5f ? " 💤" : ""), l + 22 * a.s, y + size * 0.36f, a.text);
        a.bar(c, l + 170 * a.s, y - 9 * a.s, 190 * a.s, 18 * a.s, hp / max, Color.rgb(255, 202, 40));
        a.text.setColor(Color.WHITE);
        c.drawText(Math.round(hp) + "/" + max, l + 372 * a.s, y + size * 0.36f, a.text);
    }

    private void drawBottom(Canvas c, float intro) {
        float up = phase == INTRO ? (1 - Art.easeOutCubic(phaseT / 0.6f)) * 260 : 0;
        // 说明文字
        float l = a.X(18), t = a.Y(690 + up), r = a.X(1010), bt = a.Y(882 + up);
        a.panel(c, l, t, r, bt, Color.argb(225, 33, 43, 54));
        a.text.setTextAlign(Paint.Align.LEFT);
        a.text.setTextSize(44 * a.s);
        a.text.setColor(Color.WHITE);
        int n = Math.min(msg.length(), (int) msgChars);
        String shown = msg.substring(0, n);
        if (a.text.measureText(shown) > r - l - 70 * a.s && shown.length() > 12) {   // 太长就分两行
            int cut = shown.length() / 2;
            c.drawText(shown.substring(0, cut), l + 36 * a.s, t + 80 * a.s, a.text);
            c.drawText(shown.substring(cut), l + 36 * a.s, t + 140 * a.s, a.text);
        } else c.drawText(shown, l + 36 * a.s, t + 110 * a.s, a.text);
        a.text.setTextAlign(Paint.Align.CENTER);
        if (phase == PLAY && n >= msg.length()) {
            a.text.setTextSize(30 * a.s);
            a.text.setColor(Color.argb((int) (150 + 100 * Math.sin(a.time * 6)), 255, 255, 255));
            c.drawText("▶", r - 40 * a.s, bt - 30 * a.s, a.text);
        }
        // 命令菜单
        float ml = a.X(1030), mt = a.Y(690 + up), mr = a.X(1582), mb = a.Y(882 + up);
        a.panel(c, ml, mt, mr, mb, Color.argb(225, 33, 43, 54));
        if (phase == ITEM) { drawItems(c); return; }
        boolean active = phase == CMD;
        if (active || phase == TARGET) {
            float k = Art.easeOutBack(menuT);
            a.paint.setColor(Color.argb(phase == TARGET ? 90 : 200, 255, 202, 40));
            float hw = 108 * k, hh = 34 * k;
            a.rect.set(a.X(selX - hw), a.Y(selY + up - hh), a.X(selX + hw), a.Y(selY + up + hh));
            c.drawRoundRect(a.rect, 20 * a.s, 20 * a.s, a.paint);
        }
        for (int i = 0; i < 4; i++) {
            float[] p = cmdPos(i);
            boolean dim = i == Battle.C_CANNON && !cannonOk() || i == Battle.C_FLEE && b.boss;
            a.text.setTextSize(40 * a.s);
            a.text.setColor(i == cmdSel && active ? Color.rgb(50, 40, 20) : dim ? Color.argb(110, 255, 255, 255) : Color.WHITE);
            String label = CMD_ICON[i] + " " + CMD_NAME[i];
            c.drawText(label, a.X(p[0]), a.Y(p[1] + up) + 14 * a.s, a.text);
        }
        if (phase == TARGET) {
            a.text.setTextSize(28 * a.s);
            a.text.setColor(Color.rgb(255, 235, 59));
            c.drawText("◀ ▶ 选目标，OK 确定", a.X(1306), a.Y(872 + up), a.text);
        } else if (baby && active) {
            String hint = auto ? "👶 自动战斗中" : "👶 不按键会自动战斗哦";
            a.text.setTextSize(24 * a.s);
            a.text.setColor(Color.argb(200, 255, 205, 210));
            c.drawText(hint, a.X(1306), a.Y(874 + up), a.text);
        }
    }

    private void drawItems(Canvas c) {
        float k = Art.easeOutCubic(menuT);
        a.text.setTextAlign(Paint.Align.LEFT);
        for (int i = 0; i < 4; i++) {
            float y = 718 + i * 42;
            boolean sel = i == itemSel;
            if (sel) {
                a.paint.setColor(Color.argb(200, 255, 202, 40));
                a.rect.set(a.X(1046), a.Y(y - 20), a.X(1046 + 520 * k), a.Y(y + 20));
                c.drawRoundRect(a.rect, 14 * a.s, 14 * a.s, a.paint);
            }
            a.text.setTextSize(30 * a.s);
            int cnt = g.items[i];
            a.text.setColor(sel ? Color.rgb(50, 40, 20) : cnt > 0 ? Color.WHITE : Color.argb(110, 255, 255, 255));
            c.drawText(Data.ITEM_ICON[i] + " " + Data.ITEM_NAME[i] + " ×" + cnt, a.X(1060), a.Y(y) + 11 * a.s, a.text);
            a.text.setTextSize(24 * a.s);
            c.drawText(Data.ITEM_DESC[i], a.X(1360), a.Y(y) + 9 * a.s, a.text);
        }
        a.text.setTextAlign(Paint.Align.CENTER);
    }
}
