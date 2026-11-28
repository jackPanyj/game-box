package com.jack.tvhshoot;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.Random;

/**
 * 云端飞行队：横版卷轴射击（原创角色、关卡和音乐）。
 * 方向键八方向飞（带加速和滑行），按住 OK 连续发射泡泡弹；遥控器连按两下 OK 放泡泡炸弹（菜单键 / 数字键也行）。
 * 手柄：A / X 发射，Y / R1 / L1 炸弹。谁按 OK 开始谁是 1P，另一个设备（遥控器或手柄）按发射键就能中途加入 2P。
 * 吃 ⚡ 火力升级（单发 → 双发 → 三向 → 五向），吃 ✈ 来一个小帮手（最多 2 个，缓动跟着飞机飞），吃 💣 炸弹 +1。
 * 4 关：晴空草原、夕阳海面、糖果山雷雨、星星太空，每关有一个中头目和一个大头目。敌人被打中会变成星星和小螺丝飞走。
 * 宝宝模式（KidCare.baby()）：自动发射、敌人子弹慢又少、头目血少、8 条命、会自己恢复的护盾，最高分单独记。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 */
public class HShootActivity extends Activity {
    private GameView game;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        KidCare.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        game = new GameView(this);
        setContentView(game);
    }

    @Override
    protected void onPause() {
        super.onPause();
        KidCare.pause();
        game.onLeave();
    }

    @Override
    protected void onResume() {
        super.onResume();
        KidCare.resume(this);
        game.onReturn();
    }

    private static boolean fromPad(KeyEvent e) {
        int s = e.getSource();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (game.keyDown(keyCode, event.getRepeatCount(), fromPad(event))) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode, fromPad(event))) return true;
        return super.onKeyUp(keyCode, event);
    }

    // ---- 手柄十字键 / 左摇杆 → 方向（算作手柄输入）。八方向：横竖分开记 ----
    private int padX = 0, padY = 0;

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) {
                x = e.getAxisValue(MotionEvent.AXIS_X);
                y = e.getAxisValue(MotionEvent.AXIS_Y);
            }
            int nx = x > 0.5f ? 1 : x < -0.5f ? -1 : 0, ny = y > 0.5f ? 1 : y < -0.5f ? -1 : 0;
            if (nx != padX) {
                if (padX != 0) game.keyUp(padX > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT, true);
                if (nx != 0) game.keyDown(nx > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT, 0, true);
                padX = nx;
            }
            if (ny != padY) {
                if (padY != 0) game.keyUp(padY > 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP, true);
                if (ny != 0) game.keyDown(ny > 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP, 0, true);
                padY = ny;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, GROUND = 820;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final int BIRD = 0, BALLOON = 1, GOO = 2, TURRET = 3, DIVER = 4, MID = 5, BOSS = 6;
        private static final int P_FAN = 0, P_RING = 1, P_AIM = 2, P_SPIRAL = 3, P_RAIN = 4, P_MINION = 5;
        private static final int IT_POWER = 0, IT_DRONE = 1, IT_BOMB = 2;
        private static final int STAGES = 4;
        private static final float MID_AT = 30, BOSS_AT = 62;
        private static final int HIST = 64;
        private static final String[] STAGE_NAMES = {"晴空草原", "夕阳海面", "糖果山雷雨", "星星太空"};
        private static final String[] BOSS_NAMES = {"大风车机器人", "螃蟹潜水艇", "棉花糖雷云", "月亮机甲"};
        private static final int[][] WAVES = {{0, 0, 1, 2, 4, 0}, {0, 1, 2, 4, 5, 3}, {0, 1, 3, 3, 4, 5, 2}, {0, 1, 2, 3, 4, 5, 5}};
        private static final int[][] BOSS_PATS = {{P_FAN, P_AIM, P_MINION}, {P_RING, P_FAN, P_AIM}, {P_RAIN, P_SPIRAL, P_FAN}, {P_SPIRAL, P_RING, P_AIM, P_MINION, P_RAIN}};
        private static final int[][] SKY = {
                {Color.rgb(79, 195, 247), Color.rgb(225, 245, 254)},
                {Color.rgb(255, 138, 101), Color.rgb(255, 224, 178)},
                {Color.rgb(126, 87, 194), Color.rgb(248, 187, 208)},
                {Color.rgb(13, 21, 56), Color.rgb(49, 27, 96)}};

        private static final int[] BOSS_MAIN = {Color.rgb(144, 164, 174), Color.rgb(239, 83, 80), Color.rgb(244, 143, 177), Color.rgb(255, 213, 79)};
        private static final int[] BOSS_MID = {Color.rgb(77, 182, 172), Color.rgb(255, 167, 38), Color.rgb(149, 117, 205), Color.rgb(129, 199, 132)};
        private static final int[] BALLOON_COLS = {Color.rgb(255, 138, 128), Color.rgb(179, 157, 219), Color.rgb(255, 213, 79)};
        private static final int[] ITEM_COLS = {Color.rgb(255, 202, 40), Color.rgb(79, 195, 247), Color.rgb(255, 112, 67)};
        private static final String[] ITEM_ICONS = {"⚡", "✈", "💣"};
        private static final int[] STAR_COLS = {Color.rgb(255, 235, 59), Color.rgb(255, 255, 255), Color.rgb(255, 183, 77), Color.rgb(129, 212, 250)};

        static final class Ctrl { boolean up, down, left, right, fire; }
        static final class Ship {
            boolean active, out;
            int lives, bombs, weapon, drones;
            float x, y, vx, vy, tilt, fireCd, invuln, respawnT, enterT = 1, shield, shieldT, sq, prop;
            final float[] hx = new float[HIST], hy = new float[HIST];
            int hi;
            final float[] dx = new float[2], dy = new float[2], dAppear = new float[2];
            int shotCount;
        }
        static final class Shot { boolean alive; float x, y, vx, vy, r, dmg; int owner; }
        static final class Foe {
            boolean alive, carrier;
            int type, phase, pat, patIdx, shots;
            float x, y, vx, vy, t, wait, baseY, hp, maxHp, fireT, hitT, appear, param, ang, r;
            float fromX, fromY, toX, toY, phaseT, phaseDur, shotT, spin;
        }
        static final class Item { boolean alive; int type; float x, y, t; }
        static final class Bit { boolean alive; int kind; float x, y, vx, vy, life, max, size, rot, vr; int color; }
        static final class Pop { boolean alive; float x, y, age, life, size; String s; int color; }
        static final class Ring { boolean alive; float x, y, age, life, r0, r1, width; int color; }

        private final Ship[] ships = {new Ship(), new Ship()};
        private final Ctrl[] ctrl = {new Ctrl(), new Ctrl()};
        private final Shot[] shots = new Shot[220];
        private final Shot[] eshots = new Shot[360];
        private final Foe[] foes = new Foe[60];
        private final Item[] items = new Item[12];
        private final Bit[] bits = new Bit[420];
        private final Pop[] pops = new Pop[40];
        private final Ring[] rings = new Ring[40];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";
        private final float bulletMul, fireMul;

        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord, p1Pad, midSpawned, bossSpawned, bossDead, pendingBig;
        private long lastFrame;
        private int state = TITLE, stage, sel, unlocked, score, best, kills, reached;
        private float time, cardT, scorePulse, shownScore, selPulse, shake, flash, scroll, prog, waveT, warnT, introT, clearT, overT;
        private float okTime = -9, shownBossHp, bossBarT;
        private Foe boss;
        private Shader skyShader;
        private int shaderKey = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("hshoot", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            unlocked = Math.max(1, Math.min(STAGES, prefs.getInt("unlocked", 1)));
            sel = Math.min(unlocked - 1, prefs.getInt("sel", 0));
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            bulletMul = baby ? 0.6f : 1f;
            fireMul = baby ? 0.45f : 1f;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < shots.length; i++) shots[i] = new Shot();
            for (int i = 0; i < eshots.length; i++) eshots[i] = new Shot();
            for (int i = 0; i < foes.length; i++) foes[i] = new Foe();
            for (int i = 0; i < items.length; i++) items[i] = new Item();
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            for (int i = 0; i < pops.length; i++) pops[i] = new Pop();
            for (int i = 0; i < rings.length; i++) rings[i] = new Ring();
            stage = sel;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private int startLives() { return baby ? 8 : 3; }
        private int startBombs() { return baby ? 5 : 3; }

        private void newGame(boolean pad) {
            p1Pad = pad;
            stage = sel;
            score = 0; shownScore = 0; newRecord = false;
            for (int i = 0; i < 2; i++) {
                Ship p = ships[i];
                p.active = i == 0; p.out = false;
                p.lives = startLives(); p.bombs = startBombs(); p.weapon = 0; p.drones = 0;
            }
            startStage();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void startStage() {
            for (Shot s : shots) s.alive = false;
            for (Shot s : eshots) s.alive = false;
            for (Foe f : foes) f.alive = false;
            for (Item it : items) it.alive = false;
            for (int i = 0; i < 2; i++) {
                Ship p = ships[i];
                if (!p.active || p.out) continue;
                placeShip(p, i);
                p.invuln = 2; p.enterT = 0;
                p.bombs = Math.max(p.bombs, startBombs());
            }
            prog = 0; waveT = 1.5f; warnT = 0; introT = 0; clearT = 0; overT = 0; kills = 0;
            midSpawned = bossSpawned = bossDead = false; boss = null; shownBossHp = 0; bossBarT = 0;
            shaderKey = -1;
            state = PLAY;
        }

        private void placeShip(Ship p, int i) {
            p.x = 260; p.y = i == 0 ? 380 : 540; p.vx = p.vy = 0; p.tilt = 0; p.respawnT = 0; p.fireCd = 0;
            p.shield = baby ? 1 : 0; p.shieldT = 0;
            for (int k = 0; k < HIST; k++) { p.hx[k] = p.x; p.hy[k] = p.y; }
            for (int d = 0; d < 2; d++) { p.dx[d] = p.x - 60; p.dy[d] = p.y; }
        }

        private void stageClear() {
            state = CLEAR; cardT = 0;
            if (stage + 2 > unlocked && stage + 1 < STAGES) { unlocked = stage + 2; prefs.edit().putInt("unlocked", unlocked).apply(); }
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
        }

        private void gameOver() {
            state = OVER; cardT = 0; reached = stage;
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        private void saveBest() {
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            releaseAll();
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void releaseAll() { for (Ctrl c : ctrl) { c.up = c.down = c.left = c.right = c.fire = false; } }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; releaseAll();
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER || state == CLEAR) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isFire(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_SPACE;
        }

        private static boolean isBomb(int k) {
            return k == KeyEvent.KEYCODE_BUTTON_Y || k == KeyEvent.KEYCODE_BUTTON_R1 || k == KeyEvent.KEYCODE_BUTTON_L1
                    || k == KeyEvent.KEYCODE_MENU || (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9);
        }

        private int who(boolean pad) { return pad == p1Pad ? 0 : 1; }

        boolean keyDown(int k, int repeat, boolean pad) {
            boolean fire = isFire(k), bomb = isBomb(k);
            boolean dir = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (!fire && !bomb && !dir) return false;
            kick();
            if (state == PLAY) {
                int w = who(pad);
                Ship p = ships[w];
                Ctrl c = ctrl[w];
                if (w == 1 && !p.active) {   // 另一个设备按发射：2P 加入
                    if ((fire || bomb) && repeat == 0) join();
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: c.up = true; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: c.down = true; break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: c.left = true; break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c.right = true; break;
                }
                if (fire) {
                    c.fire = true;
                    if (repeat == 0 && !pad) {   // 遥控器：连按两下 OK = 炸弹
                        if (time - okTime < 0.3f) { bomb(w); okTime = -9; } else okTime = time;
                    }
                }
                if (bomb && repeat == 0) bomb(w);
                return true;
            }
            if (repeat > 0) return true;
            if (fire || (bomb && k == KeyEvent.KEYCODE_BUTTON_Y)) {
                switch (state) {
                    case TITLE: newGame(pad); break;
                    case OVER: if (cardT > 0.3f) newGame(pad); break;
                    case PAUSE:
                        state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                        break;
                    case CLEAR:
                        if (cardT < 0.3f) break;
                        if (stage + 1 >= STAGES) { state = TITLE; cardT = 0; sound(Sfx.CLICK); break; }
                        stage++; sel = Math.min(stage, unlocked - 1); prefs.edit().putInt("sel", sel).apply();
                        startStage(); sound(Sfx.START);
                        if (musicOn && music != null) music.restart();
                        break;
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == PAUSE) { if (k == KeyEvent.KEYCODE_DPAD_LEFT) restartStage(); return true; }
                    if (state == TITLE || state == OVER) {
                        int ns = sel + (k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                        if (ns >= 0 && ns < unlocked && ns != sel) {
                            sel = ns; stage = sel; selPulse = 1; shaderKey = -1;
                            prefs.edit().putInt("sel", sel).apply(); sound(Sfx.CLICK);
                        }
                    }
                    return true;
            }
            return true;
        }

        boolean keyUp(int k, boolean pad) {
            int w = state == PLAY || state == PAUSE ? who(pad) : 0;
            Ctrl c = ctrl[w];
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: c.up = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: c.down = false; return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: c.left = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: c.right = false; return true;
            }
            if (isFire(k)) { c.fire = false; return true; }
            return false;
        }

        private void restartStage() {
            for (int i = 0; i < 2; i++) {
                Ship p = ships[i];
                if (!p.active) continue;
                p.out = false; p.lives = Math.max(p.lives, startLives());
            }
            startStage(); sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void join() {
            Ship p = ships[1];
            p.active = true; p.out = false;
            p.lives = startLives(); p.bombs = startBombs(); p.weapon = 0; p.drones = 0;
            placeShip(p, 1);
            p.x = -80; p.enterT = 0; p.invuln = 2.5f;
            pop(W / 2, 300, "2P 加入啦！", Color.rgb(129, 212, 250), 64);
            sound(Sfx.JOIN);
        }

        // ------------------------------------------------------------ 帧循环

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() { super.onAttachedToWindow(); kick(); }

        @Override
        protected void onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(this);
            frameScheduled = false;
            if (sfx != null) { sfx.release(); sfx = null; }
            if (music != null) { music.release(); music = null; }
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.033f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        // ------------------------------------------------------------ 更新

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            selPulse = Math.max(0, selPulse - dt * 3);
            shake = Math.max(0, shake - dt);
            flash = Math.max(0, flash - dt * 2);
            shownScore += (score - shownScore) * Math.min(1, dt * 8);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            updateFx(dt);
            if (state == PAUSE) return;
            float spd = state == PLAY ? 1 : 0.4f;
            scroll += 140 * dt * spd;
            if (state != PLAY) return;

            introT += dt;
            for (int i = 0; i < 2; i++) updateShip(i, dt);
            updateShots(dt);
            updateFoes(dt);
            updateItems(dt);
            collide();
            if (boss != null) {
                bossBarT = Math.min(1, bossBarT + dt / 0.8f);
                shownBossHp += (boss.hp / boss.maxHp - shownBossHp) * Math.min(1, dt * 6);
            }

            // 关卡进度：没有头目在场时才往前走
            boolean bossAlive = boss != null && boss.alive;
            if (!bossAlive && warnT <= 0 && !bossDead) prog += dt;
            if (warnT > 0) {
                warnT -= dt;
                if (warnT <= 0) spawnBoss(pendingBig);
            } else if (!bossAlive && !bossDead) {
                if (!midSpawned && prog >= MID_AT) { midSpawned = true; pendingBig = false; warnT = 1.4f; sound(Sfx.WARN); }
                else if (!bossSpawned && prog >= BOSS_AT) { bossSpawned = true; pendingBig = true; warnT = 2.6f; sound(Sfx.WARN); }
                else if (prog < BOSS_AT - 3) {
                    waveT -= dt;
                    if (waveT <= 0) {
                        spawnWave();
                        waveT = baby ? 3.4f : Math.max(1.9f, 2.9f - stage * 0.25f);
                    }
                }
            }
            if (bossDead) {
                clearT += dt;
                if (clearT > 2.4f) stageClear();
            }
            boolean anyAlive = false;
            for (Ship p : ships) if (p.active && !p.out) anyAlive = true;
            if (!anyAlive) { overT += dt; if (overT > 1.4f) gameOver(); }
        }

        private void updateShip(int i, float dt) {
            Ship p = ships[i];
            if (!p.active || p.out) return;
            Ctrl c = ctrl[i];
            p.prop += dt * 40;
            p.invuln = Math.max(0, p.invuln - dt);
            p.sq += (0 - p.sq) * Math.min(1, dt * 10);
            if (baby && p.shield <= 0) {   // 宝宝模式：护盾过一会儿自己长回来
                p.shieldT += dt;
                if (p.shieldT > 6) { p.shield = 1; p.shieldT = 0; ring(p.x, p.y, 40, 70, Color.rgb(128, 222, 234), 0.4f, 6); sound(Sfx.SHIELD); }
            }
            if (p.respawnT > 0) {
                p.respawnT -= dt;
                if (p.respawnT <= 0) { placeShip(p, i); p.x = -80; p.enterT = 0; p.invuln = 2.6f; clearBulletsNear(260, p.y, 420); }
                return;
            }
            if (p.enterT < 1) {   // 从左边滑进来
                p.enterT = Math.min(1, p.enterT + dt / 0.8f);
                p.x = -80 + 340 * easeOutCubic(p.enterT);
                recordHist(p);
                updateDrones(p, dt);
                return;
            }
            float ix = (c.right ? 1 : 0) - (c.left ? 1 : 0), iy = (c.down ? 1 : 0) - (c.up ? 1 : 0);
            float len = (float) Math.sqrt(ix * ix + iy * iy);
            if (len > 0) { ix /= len; iy /= len; }
            float max = 560, acc = len > 0 ? 9 : 7;   // 速度缓动：按住加速，松开滑一小段
            p.vx += (ix * max - p.vx) * Math.min(1, dt * acc);
            p.vy += (iy * max - p.vy) * Math.min(1, dt * acc);
            p.x += p.vx * dt; p.y += p.vy * dt;
            if (p.x < 60) { p.x = 60; p.vx = 0; }
            if (p.x > 1480) { p.x = 1480; p.vx = 0; }
            if (p.y < 110) { p.y = 110; p.vy = 0; }
            if (p.y > GROUND - 50) { p.y = GROUND - 50; p.vy = 0; }
            p.tilt += (p.vy * 0.025f - p.tilt) * Math.min(1, dt * 10);
            recordHist(p);
            updateDrones(p, dt);
            p.fireCd -= dt;
            if ((c.fire || baby) && p.fireCd <= 0) { fire(p, i); p.fireCd = 0.12f; }
        }

        private void recordHist(Ship p) {
            int last = (p.hi + HIST - 1) % HIST;
            float ddx = p.x - p.hx[last], ddy = p.y - p.hy[last];
            if (ddx * ddx + ddy * ddy < 16) return;
            p.hx[p.hi] = p.x; p.hy[p.hi] = p.y; p.hi = (p.hi + 1) % HIST;
        }

        private void updateDrones(Ship p, float dt) {
            for (int d = 0; d < 2; d++) {
                int idx = (p.hi + HIST - 1 - 14 * (d + 1)) % HIST;
                float tx = p.hx[idx] - 20, ty = p.hy[idx] + (d == 0 ? -10 : 10);
                p.dx[d] += (tx - p.dx[d]) * Math.min(1, dt * 10);   // 缓动跟随飞过的轨迹
                p.dy[d] += (ty - p.dy[d]) * Math.min(1, dt * 10);
                float target = d < p.drones ? 1 : 0;
                p.dAppear[d] += (target - p.dAppear[d]) * Math.min(1, dt * 6);
            }
        }

        private void fire(Ship p, int owner) {
            float x = p.x + 54, y = p.y + 4;
            switch (p.weapon) {
                case 0: shot(x, y, 0, owner, 9, 1); break;
                case 1: shot(x, y - 12, 0, owner, 9, 1); shot(x, y + 12, 0, owner, 9, 1); break;
                case 2: shot(x, y, 0, owner, 10, 1); shot(x, y, -0.18f, owner, 9, 1); shot(x, y, 0.18f, owner, 9, 1); break;
                default:
                    shot(x, y - 8, 0, owner, 11, 1); shot(x, y + 8, 0, owner, 11, 1);
                    shot(x, y, -0.16f, owner, 10, 1); shot(x, y, 0.16f, owner, 10, 1);
                    shot(x, y, -0.34f, owner, 9, 1); shot(x, y, 0.34f, owner, 9, 1);
                    break;
            }
            p.shotCount++;
            for (int d = 0; d < p.drones; d++) if (p.shotCount % 2 == 0) shot(p.dx[d] + 20, p.dy[d], 0, owner, 7, 0.7f);
            p.sq = 1;
            if (p.shotCount % 3 == 0) sound(Sfx.SHOOT);
        }

        private void shot(float x, float y, float ang, int owner, float r, float dmg) {
            for (Shot s : shots) {
                if (s.alive) continue;
                s.alive = true; s.x = x; s.y = y; s.r = r; s.dmg = dmg; s.owner = owner;
                s.vx = (float) Math.cos(ang) * 1150; s.vy = (float) Math.sin(ang) * 1150;
                return;
            }
        }

        private void eshot(float x, float y, float ang, float speed, float r) {
            for (Shot s : eshots) {
                if (s.alive) continue;
                s.alive = true; s.x = x; s.y = y; s.r = baby ? r * 1.1f : r;
                s.vx = (float) Math.cos(ang) * speed * bulletMul; s.vy = (float) Math.sin(ang) * speed * bulletMul;
                s.dmg = 0;
                return;
            }
        }

        private void updateShots(float dt) {
            for (Shot s : shots) {
                if (!s.alive) continue;
                s.x += s.vx * dt; s.y += s.vy * dt;
                if (s.x > W + 40 || s.y < -40 || s.y > H + 40) s.alive = false;
            }
            for (Shot s : eshots) {
                if (!s.alive) continue;
                s.x += s.vx * dt; s.y += s.vy * dt; s.dmg += dt;   // dmg 在这里当“年龄”用（出生时弹一下）
                if (s.x < -40 || s.x > W + 60 || s.y < -60 || s.y > H + 40) s.alive = false;
            }
        }

        private Ship target(float x, float y) {
            Ship bestP = null; float bd = 1e9f;
            for (Ship p : ships) {
                if (!p.active || p.out || p.respawnT > 0) continue;
                float d = (p.x - x) * (p.x - x) + (p.y - y) * (p.y - y);
                if (d < bd) { bd = d; bestP = p; }
            }
            return bestP;
        }

        private float aim(float x, float y) {
            Ship p = target(x, y);
            if (p == null) return (float) Math.PI;
            return (float) Math.atan2(p.y - y, p.x - x);
        }

        // ------------------------------------------------------------ 敌人

        private Foe newFoe(int type, float x, float y, float wait) {
            for (Foe f : foes) {
                if (f.alive) continue;
                f.alive = true; f.type = type; f.x = x; f.y = y; f.baseY = y; f.wait = wait;
                f.t = 0; f.vx = f.vy = 0; f.hitT = 0; f.appear = 0; f.param = random.nextFloat() * 6.28f;
                f.carrier = false; f.ang = (float) Math.PI; f.phase = 0; f.phaseT = 0; f.shotT = 0; f.spin = 0; f.shots = 0; f.patIdx = 0;
                int extra = baby ? 0 : stage / 2;
                switch (type) {
                    case BIRD: f.hp = 1; f.r = 34; f.fireT = 2 + random.nextFloat() * 2; break;
                    case DIVER: f.hp = 2 + extra; f.r = 34; f.fireT = 99; break;
                    case BALLOON: f.hp = 3 + extra; f.r = 44; f.fireT = 1 + random.nextFloat() * 1.5f; break;
                    case GOO: f.hp = 4 + extra; f.r = 40; f.fireT = 99; f.vx = -150; f.vy = random.nextBoolean() ? 160 : -160; break;
                    case TURRET: f.hp = 3 + extra; f.r = 36; f.fireT = 1.5f + random.nextFloat(); break;
                }
                f.maxHp = f.hp;
                return f;
            }
            return null;
        }

        private void spawnWave() {
            int[] pool = WAVES[stage];
            int w = prog < 4 ? 0 : pool[random.nextInt(pool.length)];
            int n;
            Foe last = null;
            switch (w) {
                case 0: {   // 一串机器鸟波浪飞
                    n = baby ? 4 : 5;
                    float y = 180 + random.nextFloat() * 420;
                    for (int i = 0; i < n; i++) last = newFoe(BIRD, W + 60, y, i * 0.28f);
                    break;
                }
                case 1: {   // V 字队形
                    n = baby ? 3 : 5;
                    float y = 250 + random.nextFloat() * 300;
                    for (int i = 0; i < n; i++) {
                        int k = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1);
                        Foe f = newFoe(BIRD, W + 60 + Math.abs(k) * 80, y + k * 70, 0);
                        if (f != null) { f.param = -99; last = f; }   // 直线飞，不摆
                    }
                    break;
                }
                case 2: {   // 气球机器人
                    n = baby ? 2 : 3;
                    for (int i = 0; i < n; i++) last = newFoe(BALLOON, W + 60 + i * 120, 180 + i * (420f / n) + random.nextFloat() * 60, i * 0.5f);
                    break;
                }
                case 3: {   // 果冻怪弹来弹去
                    n = baby ? 1 : 2;
                    for (int i = 0; i < n; i++) last = newFoe(GOO, W + 60, 200 + random.nextFloat() * 450, i * 0.9f);
                    break;
                }
                case 4: {   // 地上的炮台
                    n = baby ? 1 : 2;
                    for (int i = 0; i < n; i++) last = newFoe(TURRET, W + 60 + i * 380, GROUND, 0);
                    break;
                }
                default: {   // 俯冲鸟
                    n = baby ? 2 : 3;
                    for (int i = 0; i < n; i++) last = newFoe(DIVER, W + 60, 150 + random.nextFloat() * 550, i * 0.6f);
                    break;
                }
            }
            if (last != null && random.nextFloat() < (baby ? 0.7f : 0.45f)) last.carrier = true;
        }

        private void spawnBoss(boolean big) {
            Foe f = newFoe(BOSS, W + 300, 430, 0);
            if (f == null) return;
            f.type = big ? BOSS : MID;
            f.r = big ? 120 : 80;
            float hp = big ? 230 + stage * 80 : 70 + stage * 25;
            if (baby) hp *= 0.65f;
            f.hp = f.maxHp = hp;
            f.phase = 0; f.phaseT = 0; f.patIdx = random.nextInt(3);
            f.fromX = W + 300; f.fromY = 430; f.toX = big ? 1250 : 1290; f.toY = 430;
            boss = f; bossBarT = 0; shownBossHp = 0;
            if (big) introT = -99;   // 大头目出场时不再显示关卡名
        }

        private void updateFoes(float dt) {
            float rate = fireMul * (0.75f + stage * 0.1f);
            for (Foe f : foes) {
                if (!f.alive) continue;
                if (f.wait > 0) { f.wait -= dt; continue; }
                f.t += dt;
                f.appear = Math.min(1, f.appear + dt / 0.3f);
                f.hitT = Math.max(0, f.hitT - dt / 0.18f);
                switch (f.type) {
                    case BIRD:
                        f.x -= (240 + stage * 20) * dt * (baby ? 0.75f : 1);
                        if (f.param > -50) f.y = f.baseY + (float) Math.sin(f.t * 2.6f + f.param) * 90;
                        if (stage >= 1 || !baby) { f.fireT -= dt * rate * 0.6f; if (f.fireT <= 0 && f.x < 1450) { f.fireT = 3.5f; eshot(f.x - 20, f.y, aim(f.x, f.y), 250 + stage * 20, 11); } }
                        break;
                    case DIVER: {
                        f.x -= (280 + stage * 15) * dt * (baby ? 0.7f : 1);
                        Ship p = target(f.x, f.y);
                        if (p != null && f.x > p.x + 100) f.y += (p.y - f.y) * Math.min(1, dt * 1.1f);
                        break;
                    }
                    case BALLOON:
                        f.x -= 95 * dt;
                        f.y = f.baseY + (float) Math.sin(f.t * 1.5f + f.param) * 34;
                        f.fireT -= dt * rate;
                        if (f.fireT <= 0 && f.x < 1500) { f.fireT = 2.6f; eshot(f.x - 20, f.y + 30, aim(f.x, f.y), 240 + stage * 20, 12); }
                        break;
                    case GOO:
                        f.x += f.vx * dt * (baby ? 0.7f : 1); f.y += f.vy * dt * (baby ? 0.7f : 1);
                        if (f.y < 140) { f.y = 140; f.vy = Math.abs(f.vy); f.hitT = 0.7f; }
                        if (f.y > GROUND - 50) { f.y = GROUND - 50; f.vy = -Math.abs(f.vy); f.hitT = 0.7f; }
                        break;
                    case TURRET: {
                        f.x -= 140 * dt;
                        float want = aim(f.x, f.y - 40);
                        f.ang += angDiff(want, f.ang) * Math.min(1, dt * 4);   // 炮管缓动转向
                        f.fireT -= dt * rate;
                        if (f.fireT <= 0 && f.x < 1500 && f.x > 200) {
                            f.fireT = 2.3f;
                            eshot(f.x + (float) Math.cos(f.ang) * 50, f.y - 40 + (float) Math.sin(f.ang) * 50, f.ang, 260 + stage * 20, 11);
                            f.hitT = 0.6f;
                        }
                        break;
                    }
                    default: updateBoss(f, dt); break;
                }
                if (f.x < -160 && f.type != BOSS && f.type != MID) f.alive = false;
            }
        }

        private static float angDiff(float a, float b) {
            float d = a - b;
            while (d > Math.PI) d -= 2 * Math.PI;
            while (d < -Math.PI) d += 2 * Math.PI;
            return d;
        }

        private void updateBoss(Foe f, float dt) {
            boolean big = f.type == BOSS;
            f.phaseT += dt;
            switch (f.phase) {
                case 0: {   // 出场：从右边滑进来，easeOutBack
                    float k = Math.min(1, f.phaseT / 1.6f);
                    f.x = f.fromX + (f.toX - f.fromX) * easeOutBack(k);
                    if (k >= 1) nextMove(f);
                    break;
                }
                case 1: {   // 换位置：easeInOutCubic 滑过去
                    float k = Math.min(1, f.phaseT / f.phaseDur);
                    float e = easeInOutCubic(k);
                    f.x = f.fromX + (f.toX - f.fromX) * e; f.y = f.fromY + (f.toY - f.fromY) * e;
                    if (k >= 1) {
                        f.phase = 2; f.phaseT = 0;
                        int[] pats = BOSS_PATS[stage];
                        f.pat = big ? pats[f.patIdx % pats.length] : pats[f.patIdx % 2];
                        f.patIdx++;
                    }
                    break;
                }
                case 2:   // 预告：嘴边一圈光越来越大
                    if (f.phaseT >= (baby ? 1.0f : 0.7f)) { f.phase = 3; f.phaseT = 0; f.shotT = 0; f.shots = 0; f.spin = aim(f.x, f.y); }
                    break;
                case 3:
                    f.y = f.toY + (float) Math.sin(f.phaseT * 2) * 12;
                    if (bossFire(f, dt, big)) nextMove(f);
                    break;
            }
        }

        private void nextMove(Foe f) {
            f.phase = 1; f.phaseT = 0; f.phaseDur = baby ? 1.6f : 1.2f;
            f.fromX = f.x; f.fromY = f.y;
            f.toX = (f.type == BOSS ? 1180 : 1240) + random.nextFloat() * 160;
            f.toY = 220 + random.nextFloat() * 420;
        }

        /** 头目开火；打完一轮返回 true。 */
        private boolean bossFire(Foe f, float dt, boolean big) {
            f.shotT -= dt;
            float ex = f.x - f.r * 0.75f, ey = f.y + f.r * 0.15f;
            float sp = 280 + stage * 15;
            int lvl = big ? 1 : 0;
            switch (f.pat) {
                case P_FAN:
                    if (f.shotT <= 0) {
                        int n = baby ? 5 : 5 + lvl * 2 + stage / 2;
                        float a0 = aim(ex, ey), spread = 1.1f;
                        for (int i = 0; i < n; i++) eshot(ex, ey, a0 - spread / 2 + spread * i / (n - 1), sp, 13);
                        f.shots++; f.shotT = baby ? 0.9f : 0.6f; f.hitT = 0.6f;
                    }
                    return f.shots >= (big ? 3 : 2);
                case P_RING:
                    if (f.shotT <= 0) {
                        int n = baby ? 9 : 12 + lvl * 4;
                        float off = f.shots % 2 == 0 ? 0 : (float) Math.PI / n;
                        for (int i = 0; i < n; i++) eshot(f.x, f.y, off + i * 6.2832f / n, sp * 0.85f, 13);
                        f.shots++; f.shotT = baby ? 1.0f : 0.7f; f.hitT = 0.6f;
                    }
                    return f.shots >= (big ? 3 : 2);
                case P_AIM:
                    if (f.shotT <= 0) {
                        eshot(ex, ey, aim(ex, ey), sp * 1.2f, 12);
                        f.shots++; f.shotT = baby ? 0.32f : 0.16f;
                    }
                    return f.shots >= (baby ? 4 : 7);
                case P_SPIRAL:
                    if (f.shotT <= 0) {
                        int arms = baby ? 2 : 3;
                        for (int i = 0; i < arms; i++) eshot(f.x, f.y, f.spin + i * 6.2832f / arms, sp * 0.8f, 12);
                        f.shotT = baby ? 0.2f : 0.11f;
                    }
                    f.spin += dt * 2.6f;
                    return f.phaseT > 2.4f;
                case P_RAIN:
                    if (f.shotT <= 0) {
                        eshot(200 + random.nextFloat() * 1150, -20, 1.85f, sp * 0.75f, 12);
                        f.shotT = baby ? 0.3f : 0.13f;
                    }
                    return f.phaseT > 2.4f;
                default:   // 放小鸟
                    if (f.shots == 0) {
                        for (int i = 0; i < (baby ? 2 : 3); i++) {
                            Foe m = newFoe(BIRD, f.x - 40, f.y - 100 + i * 100, i * 0.2f);
                            if (m != null) { m.param = -99; m.appear = 0; }
                        }
                        f.shots = 1; f.hitT = 0.8f;
                    }
                    return f.phaseT > 1.2f;
            }
        }

        // ------------------------------------------------------------ 碰撞

        private void collide() {
            for (Shot s : shots) {
                if (!s.alive) continue;
                for (Foe f : foes) {
                    if (!f.alive || f.wait > 0 || f.x > W + 20) continue;
                    if (f.type == BOSS || f.type == MID) { if (f.phase == 0 && f.phaseT < 1.0f) continue; }
                    float rr = f.r + s.r, ddx = f.x - s.x, ddy = (f.type == TURRET ? f.y - 30 : f.y) - s.y;
                    if (ddx * ddx + ddy * ddy > rr * rr) continue;
                    s.alive = false;
                    damage(f, s.dmg);
                    if (random.nextFloat() < 0.4f) spark(s.x, s.y, 2, Color.rgb(255, 255, 255));
                    break;
                }
            }
            for (int i = 0; i < 2; i++) {
                Ship p = ships[i];
                if (!p.active || p.out || p.respawnT > 0) continue;
                for (Item it : items) {
                    if (!it.alive) continue;
                    float ddx = it.x - p.x, ddy = it.y - p.y;
                    if (ddx * ddx + ddy * ddy < 60 * 60) pickup(p, it);
                }
                if (p.invuln > 0 || p.enterT < 1) continue;
                float hr = 14;
                for (Shot s : eshots) {
                    if (!s.alive) continue;
                    float rr = hr + s.r * 0.8f, ddx = s.x - p.x, ddy = s.y - p.y;
                    if (ddx * ddx + ddy * ddy < rr * rr) { s.alive = false; hurt(i); break; }
                }
                if (p.invuln > 0 || p.respawnT > 0) continue;
                for (Foe f : foes) {
                    if (!f.alive || f.wait > 0) continue;
                    float fy = f.type == TURRET ? f.y - 30 : f.y;
                    float rr = f.r * 0.8f + 22, ddx = f.x - p.x, ddy = fy - p.y;
                    if (ddx * ddx + ddy * ddy < rr * rr) {
                        if (f.type != BOSS && f.type != MID) damage(f, 3);
                        hurt(i);
                        break;
                    }
                }
            }
        }

        private void damage(Foe f, float d) {
            f.hp -= d;
            f.hitT = 1;
            if (f.hp > 0) { if (f.type == BOSS || f.type == MID) { if (random.nextFloat() < 0.25f) sound(Sfx.THUNK); } return; }
            f.alive = false;
            float fy = f.type == TURRET ? f.y - 30 : f.y;
            int pts;
            switch (f.type) {
                case BIRD: pts = 100; break;
                case DIVER: case BALLOON: pts = 150; break;
                case GOO: case TURRET: pts = 200; break;
                case MID: pts = 2000; break;
                default: pts = 5000 + stage * 1000; break;
            }
            score += pts; scorePulse = 1;
            boolean bossKill = f.type == BOSS || f.type == MID;
            starBurst(f.x, fy, bossKill ? 40 : 10, bossKill ? 14 : 4, bossKill);
            ring(f.x, fy, f.r * 0.4f, f.r * (bossKill ? 3 : 1.8f), Color.rgb(255, 241, 118), bossKill ? 0.8f : 0.35f, bossKill ? 14 : 7);
            pop(f.x, fy - f.r - 10, "+" + pts, Color.rgb(255, 235, 59), bossKill ? 70 : 44);
            kills++;
            if (bossKill) {
                for (Shot s : eshots) if (s.alive) { s.alive = false; spark(s.x, s.y, 1, Color.rgb(255, 245, 157)); }
                shake = 0.5f; flash = 0.8f;
                sound(Sfx.BIG);
                dropItem(f.x, f.y, IT_POWER);
                if (f.type == BOSS) {
                    bossDead = true; clearT = 0;
                    for (Foe o : foes) if (o.alive) { o.alive = false; starBurst(o.x, o.y, 6, 2, false); }
                    pop(W / 2, 380, "打败" + BOSS_NAMES[stage] + "啦！", Color.WHITE, 66);
                } else pop(W / 2, 380, "真厉害！", Color.WHITE, 66);
                boss = null;
                return;
            }
            sound(Sfx.POP);
            if (f.carrier || kills % (baby ? 7 : 12) == 0) {
                Ship p = ships[0].active && !ships[0].out ? ships[0] : ships[1];
                int type;
                if (p.weapon < 3 && random.nextFloat() < 0.55f) type = IT_POWER;
                else if (p.drones < 2 && random.nextFloat() < 0.75f) type = IT_DRONE;
                else type = random.nextFloat() < 0.6f ? IT_BOMB : IT_POWER;
                dropItem(f.x, fy, type);
            }
        }

        private void hurt(int i) {
            Ship p = ships[i];
            if (p.shield > 0) {   // 宝宝模式的护盾挡一下
                p.shield = 0; p.shieldT = 0; p.invuln = 1.2f;
                ring(p.x, p.y, 50, 120, Color.rgb(128, 222, 234), 0.45f, 8);
                pop(p.x, p.y - 70, "护盾挡住啦！", Color.rgb(128, 222, 234), 40);
                sound(Sfx.SHIELD);
                return;
            }
            p.lives--;
            starBurst(p.x, p.y, 12, 6, false);
            ring(p.x, p.y, 20, 140, Color.WHITE, 0.5f, 8);
            pop(p.x, p.y - 60, "哎呀！", Color.WHITE, 46);
            shake = 0.3f;
            sound(Sfx.HURT);
            p.weapon = Math.max(0, p.weapon - 1);
            p.drones = Math.max(0, p.drones - 1);
            if (p.lives <= 0) { p.out = true; p.lives = 0; return; }
            p.respawnT = 1.2f; p.vx = p.vy = 0;
        }

        private void clearBulletsNear(float x, float y, float r) {
            for (Shot s : eshots) {
                if (!s.alive) continue;
                float ddx = s.x - x, ddy = s.y - y;
                if (ddx * ddx + ddy * ddy < r * r) { s.alive = false; spark(s.x, s.y, 1, Color.rgb(255, 245, 157)); }
            }
        }

        private void bomb(int i) {
            Ship p = ships[i];
            if (!p.active || p.out || p.respawnT > 0) return;
            if (p.bombs <= 0) { pop(p.x, p.y - 70, "炸弹用完啦", Color.argb(220, 255, 255, 255), 34); return; }
            p.bombs--;
            p.invuln = Math.max(p.invuln, 1.5f);
            ring(p.x, p.y, 30, 1400, Color.rgb(255, 224, 130), 0.9f, 30);
            ring(p.x, p.y, 10, 900, Color.WHITE, 0.7f, 16);
            flash = 0.6f; shake = 0.35f;
            int popped = 0;
            for (Shot s : eshots) {
                if (!s.alive) continue;
                s.alive = false; popped++;
                if (popped < 40) spark(s.x, s.y, 1, Color.rgb(255, 235, 59));
            }
            score += popped * 10;
            for (Foe f : foes) {
                if (!f.alive || f.wait > 0 || f.x > W + 20) continue;
                damage(f, f.type == BOSS || f.type == MID ? f.maxHp * 0.08f : 20);
            }
            pop(W / 2, 260, "泡泡炸弹！", Color.rgb(255, 213, 79), 64);
            sound(Sfx.BOMB);
        }

        // ------------------------------------------------------------ 道具

        private void dropItem(float x, float y, int type) {
            for (Item it : items) {
                if (it.alive) continue;
                it.alive = true; it.x = Math.min(x, W - 80); it.y = Math.max(140, Math.min(GROUND - 60, y)); it.t = 0; it.type = type;
                return;
            }
        }

        private void updateItems(float dt) {
            for (Item it : items) {
                if (!it.alive) continue;
                it.t += dt;
                it.x -= 80 * dt;
                it.y += (float) Math.sin(it.t * 3) * 30 * dt;
                if (it.x < -60) it.alive = false;
            }
        }

        private void pickup(Ship p, Item it) {
            it.alive = false;
            ring(it.x, it.y, 20, 90, Color.WHITE, 0.35f, 6);
            sound(Sfx.POWER);
            switch (it.type) {
                case IT_POWER:
                    if (p.weapon < 3) { p.weapon++; pop(p.x, p.y - 70, "火力升级！", Color.rgb(255, 213, 79), 44); }
                    else { score += 1000; scorePulse = 1; pop(p.x, p.y - 70, "+1000", Color.rgb(255, 213, 79), 44); }
                    break;
                case IT_DRONE:
                    if (p.drones < 2) { p.dx[p.drones] = it.x; p.dy[p.drones] = it.y; p.dAppear[p.drones] = 0; p.drones++; pop(p.x, p.y - 70, "小帮手来啦！", Color.rgb(255, 238, 88), 44); }
                    else { score += 1000; scorePulse = 1; pop(p.x, p.y - 70, "+1000", Color.rgb(255, 213, 79), 44); }
                    break;
                default:
                    p.bombs = Math.min(9, p.bombs + 1);
                    pop(p.x, p.y - 70, "炸弹 +1", Color.rgb(255, 171, 64), 44);
                    break;
            }
        }

        // ------------------------------------------------------------ 特效

        private void updateFx(float dt) {
            for (Bit b : bits) {
                if (!b.alive) continue;
                b.life -= dt;
                if (b.life <= 0) { b.alive = false; continue; }
                b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                b.vx *= (1 - dt * 1.5f); b.vy = b.vy * (1 - dt * 1.5f) + (b.kind == 2 ? 500 : 60) * dt;
            }
            for (Pop p : pops) { if (!p.alive) continue; p.age += dt; if (p.age >= p.life) p.alive = false; }
            for (Ring r : rings) { if (!r.alive) continue; r.age += dt; if (r.age >= r.life) r.alive = false; }
        }

        private Bit bit() {
            for (Bit b : bits) if (!b.alive) return b;
            return null;
        }

        /** 敌人被打败：星星 + 小螺丝四散，淡出。 */
        private void starBurst(float x, float y, int stars, int bolts, boolean big) {
            for (int i = 0; i < stars + bolts; i++) {
                Bit b = bit();
                if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = (big ? 300 : 180) + random.nextFloat() * (big ? 600 : 320);
                b.alive = true; b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.kind = i < stars ? 1 : 2;
                b.max = b.life = 0.6f + random.nextFloat() * (big ? 0.8f : 0.4f);
                b.size = b.kind == 1 ? 26 + random.nextFloat() * (big ? 30 : 16) : 12 + random.nextFloat() * 6;
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 720;
                b.color = b.kind == 1 ? STAR_COLS[i % 4] : Color.rgb(176, 190, 197);
            }
        }

        private void spark(float x, float y, int n, int color) {
            for (int i = 0; i < n; i++) {
                Bit b = bit();
                if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 80 + random.nextFloat() * 160;
                b.alive = true; b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.kind = i % 2 == 0 ? 1 : 0; b.max = b.life = 0.35f + random.nextFloat() * 0.25f; b.size = 18; b.color = color;
                b.rot = 0; b.vr = 0;
            }
        }

        private void ring(float x, float y, float r0, float r1, int color, float life, float width) {
            for (Ring r : rings) {
                if (r.alive) continue;
                r.alive = true; r.x = x; r.y = y; r.r0 = r0; r.r1 = r1; r.color = color; r.life = life; r.age = 0; r.width = width;
                return;
            }
        }

        private void pop(float x, float y, String str, int color, float size) {
            Pop oldest = null;
            for (Pop p : pops) {
                if (!p.alive) { oldest = p; break; }
                if (oldest == null || p.age > oldest.age) oldest = p;
            }
            if (oldest == null) return;
            oldest.alive = true; oldest.x = Math.max(160, Math.min(W - 160, x)); oldest.y = y; oldest.s = str; oldest.color = color;
            oldest.size = size; oldest.age = 0; oldest.life = 1.0f;
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 30 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            drawBackground(c, w, h);
            for (Item it : items) if (it.alive) drawItem(c, it);
            for (Foe f : foes) if (f.alive && f.wait <= 0) drawFoe(c, f);
            // 玩家泡泡弹
            for (Shot sh : shots) {
                if (!sh.alive) continue;
                paint.setColor(sh.owner == 0 ? Color.rgb(128, 222, 234) : Color.rgb(179, 157, 219));
                c.drawCircle(X(sh.x), Y(sh.y), sh.r * s, paint);
                paint.setColor(Color.argb(230, 255, 255, 255));
                c.drawCircle(X(sh.x + sh.r * 0.25f), Y(sh.y - sh.r * 0.3f), sh.r * 0.4f * s, paint);
            }
            for (int i = 0; i < 2; i++) drawShip(c, i);
            // 敌人的子弹：粉色小泡泡，出生时弹一下
            for (Shot sh : eshots) {
                if (!sh.alive) continue;
                float k = easeOutBack(Math.min(1, sh.dmg / 0.2f));
                float r = sh.r * k * s;
                paint.setColor(Color.rgb(255, 64, 129));
                c.drawCircle(X(sh.x), Y(sh.y), r * 1.15f, paint);
                paint.setColor(Color.rgb(255, 205, 210));
                c.drawCircle(X(sh.x), Y(sh.y), r * 0.8f, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(X(sh.x - sh.r * 0.25f), Y(sh.y - sh.r * 0.25f), r * 0.3f, paint);
            }
            drawFx(c);
            if (flash > 0) { paint.setColor(Color.argb((int) (120 * easeInCubic(flash)), 255, 255, 255)); c.drawRect(0, 0, w, h, paint); }
            if (state == PLAY || state == PAUSE) { drawBossBar(c, w, h); drawBanner(c, w, h); }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawBackground(Canvas c, int w, int h) {
            int key = stage * 100000 + h;
            if (key != shaderKey) {
                skyShader = new LinearGradient(0, Y(0), 0, Y(GROUND), SKY[stage][0], SKY[stage][1], Shader.TileMode.CLAMP);
                shaderKey = key;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(skyShader);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            switch (stage) {
                case 0: {
                    paint.setColor(Color.rgb(255, 245, 157));
                    c.drawCircle(X(1350), Y(130), 60 * s, paint);
                    drawHills(c, 0.15f, 560, 90, 300, Color.rgb(178, 223, 219));
                    drawClouds(c, 0.3f, 5, 120, 200, 0.8f, Color.argb(200, 255, 255, 255));
                    drawHills(c, 0.45f, 700, 60, 200, Color.rgb(165, 214, 167));
                    drawClouds(c, 0.8f, 3, 300, 400, 1.3f, Color.argb(150, 255, 255, 255));
                    drawGround(c, Color.rgb(124, 179, 66), Color.rgb(104, 159, 56));
                    break;
                }
                case 1: {
                    paint.setColor(Color.argb(230, 255, 241, 118));
                    c.drawCircle(X(800), Y(560), 150 * s, paint);
                    drawClouds(c, 0.2f, 4, 100, 180, 0.9f, Color.argb(170, 255, 204, 188));
                    drawHills(c, 0.3f, 640, 50, 260, Color.rgb(141, 110, 99));
                    paint.setColor(Color.rgb(41, 121, 255));
                    c.drawRect(0, Y(640), w, h, paint);
                    paint.setColor(Color.argb(120, 255, 241, 118));
                    for (int i = 0; i < 6; i++) {   // 太阳在海面的倒影
                        float yy = 660 + i * 26, ww = 150 - i * 18 + (float) Math.sin(time * 2 + i) * 14;
                        rect.set(X(800 - ww), Y(yy), X(800 + ww), Y(yy + 8)); c.drawRoundRect(rect, 4 * s, 4 * s, paint);
                    }
                    paint.setColor(Color.argb(140, 255, 255, 255));
                    for (int row = 0; row < 4; row++) {
                        float sp = 0.5f + row * 0.3f, yy = 670 + row * 45;
                        for (int i = 0; i < 7; i++) {
                            float xx = mod(i * 260 - scroll * sp + row * 90, 1820) - 110;
                            rect.set(X(xx), Y(yy), X(xx + 70), Y(yy + 6)); c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                        }
                    }
                    paint.setColor(Color.rgb(21, 101, 192));
                    c.drawRect(0, Y(GROUND), w, h, paint);
                    break;
                }
                case 2: {
                    drawCandy(c, 0.2f, 600, 220, Color.rgb(244, 143, 177), Color.rgb(252, 228, 236));
                    drawCandy(c, 0.45f, 720, 160, Color.rgb(128, 203, 196), Color.rgb(224, 242, 241));
                    drawClouds(c, 0.35f, 5, 90, 160, 1.1f, Color.argb(200, 179, 157, 219));
                    paint.setColor(Color.argb(110, 225, 245, 254));   // 小雨
                    paint.setStrokeWidth(3 * s);
                    for (int i = 0; i < 40; i++) {
                        float xx = mod(i * 97 - time * 260 - scroll * 0.6f, 1700) - 50, yy = mod(i * 131 + time * 560, 860);
                        c.drawLine(X(xx), Y(yy), X(xx - 10), Y(yy + 26), paint);
                    }
                    float lt = mod(time, 7f);   // 偶尔一道柔和的闪电光
                    if (lt < 0.3f) { paint.setColor(Color.argb((int) (70 * (1 - lt / 0.3f)), 255, 255, 255)); c.drawRect(0, 0, w, h, paint); }
                    drawGround(c, Color.rgb(255, 204, 128), Color.rgb(255, 183, 77));
                    break;
                }
                default: {
                    for (int layer = 0; layer < 3; layer++) {   // 三层星星
                        float sp = 0.1f + layer * 0.35f;
                        paint.setColor(Color.argb(120 + layer * 60, 255, 255, 255));
                        for (int i = 0; i < 26; i++) {
                            float xx = mod(i * 157 + layer * 53 - scroll * sp, 1660) - 30, yy = (i * 211 + layer * 97) % 800;
                            float r = (1.5f + layer) * (0.8f + 0.2f * (float) Math.sin(time * 3 + i));
                            c.drawCircle(X(xx), Y(yy), r * s, paint);
                        }
                    }
                    float px = mod(1300 - scroll * 0.05f, 2200) - 300;
                    paint.setColor(Color.rgb(255, 171, 145));
                    c.drawCircle(X(px), Y(260), 90 * s, paint);
                    paint.setColor(Color.rgb(255, 138, 101));
                    c.drawCircle(X(px - 20), Y(240), 30 * s, paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(12 * s);
                    paint.setColor(Color.argb(200, 255, 224, 178));
                    rect.set(X(px - 160), Y(240), X(px + 160), Y(280)); c.drawOval(rect, paint);
                    paint.setStyle(Paint.Style.FILL);
                    drawGround(c, Color.rgb(144, 164, 174), Color.rgb(120, 144, 156));
                    break;
                }
            }
        }

        private static float mod(float a, float m) { float r = a % m; return r < 0 ? r + m : r; }

        private void drawHills(Canvas c, float sp, float base, float amp, float period, int color) {
            paint.setColor(color);
            path.reset();
            path.moveTo(X(-10), Y(GROUND));
            float off = scroll * sp;
            for (float x = -10; x <= W + 20; x += 20) {
                float wx = x + off;
                path.lineTo(X(x), Y(base - amp * (0.5f + 0.5f * (float) Math.sin(wx / period)) - amp * 0.3f * (float) Math.sin(wx / (period * 0.37f))));
            }
            path.lineTo(X(W + 20), Y(GROUND)); path.close();
            c.drawPath(path, paint);
        }

        private void drawCandy(Canvas c, float sp, float base, float hgt, int col, int stripe) {
            float off = scroll * sp;
            for (int i = 0; i < 6; i++) {
                float cx = mod(i * 340 - off, 2040) - 220, hh = hgt * (0.7f + 0.3f * ((i * 7) % 3) / 2f);
                path.reset();
                path.moveTo(X(cx - 170), Y(GROUND)); path.lineTo(X(cx), Y(base - hh)); path.lineTo(X(cx + 170), Y(GROUND)); path.close();
                paint.setColor(col); c.drawPath(path, paint);
                paint.setColor(stripe);   // 山顶的奶油
                c.drawCircle(X(cx), Y(base - hh + 16), 22 * s, paint);
                c.drawCircle(X(cx - 22), Y(base - hh + 40), 16 * s, paint);
                c.drawCircle(X(cx + 20), Y(base - hh + 38), 18 * s, paint);
            }
        }

        private void drawClouds(Canvas c, float sp, int n, float y0, float yr, float size, int color) {
            paint.setColor(color);
            for (int i = 0; i < n; i++) {
                float cx = mod(i * (1900f / n) - scroll * sp, 1900) - 150, cy = y0 + (i * 137) % yr, k = size * (0.8f + 0.2f * (i % 3));
                c.drawCircle(X(cx), Y(cy), 34 * k * s, paint);
                c.drawCircle(X(cx + 40 * k), Y(cy - 16 * k), 44 * k * s, paint);
                c.drawCircle(X(cx + 86 * k), Y(cy), 34 * k * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 86 * k), Y(cy + 34 * k)); c.drawRect(rect, paint);
            }
        }

        private void drawGround(Canvas c, int top, int dark) {
            paint.setColor(top);
            c.drawRect(0, Y(GROUND), getWidth(), getHeight(), paint);
            paint.setColor(dark);
            for (int i = 0; i < 12; i++) {
                float xx = mod(i * 150 - scroll, 1800) - 100;
                rect.set(X(xx), Y(GROUND + 26), X(xx + 70), Y(GROUND + 40)); c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            }
            paint.setColor(Color.argb(60, 255, 255, 255));
            c.drawRect(0, Y(GROUND), getWidth(), Y(GROUND + 8), paint);
        }

        // ---- 玩家飞机 ----
        private void drawShip(Canvas c, int i) {
            Ship p = ships[i];
            if (!p.active || p.out || p.respawnT > 0) return;
            for (int d = 0; d < 2; d++) if (p.dAppear[d] > 0.02f) drawDrone(c, p.dx[d], p.dy[d], easeOutBack(Math.min(1, p.dAppear[d])));
            if (p.invuln > 0 && ((int) (p.invuln * 12)) % 2 == 0) return;   // 无敌时一闪一闪
            c.save();
            c.translate(X(p.x), Y(p.y));
            c.scale(s, s);
            c.rotate(p.tilt);
            float sq = p.sq * 0.06f;
            c.scale(1 - sq, 1 + sq);
            int body = i == 0 ? Color.rgb(239, 83, 80) : Color.rgb(66, 165, 245);
            int dark = i == 0 ? Color.rgb(198, 40, 40) : Color.rgb(21, 101, 192);
            paint.setColor(dark);   // 尾翼
            path.reset(); path.moveTo(-34, -6); path.lineTo(-56, -36); path.lineTo(-40, -36); path.lineTo(-14, -6); path.close();
            c.drawPath(path, paint);
            rect.set(-20, -26, 22, -16); c.drawRoundRect(rect, 5, 5, paint);   // 上翼
            paint.setColor(body);
            rect.set(-52, -20, 46, 22); c.drawRoundRect(rect, 22, 22, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(-40, -16, 30, -6); c.drawRoundRect(rect, 5, 5, paint);
            paint.setColor(dark);   // 下翼
            rect.set(-22, 6, 26, 18); c.drawRoundRect(rect, 6, 6, paint);
            paint.setColor(Color.rgb(179, 229, 252));   // 驾驶舱 + 小飞行员
            c.drawCircle(4, -16, 15, paint);
            paint.setColor(Color.rgb(255, 204, 128));
            c.drawCircle(4, -16, 9, paint);
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(-6, -27, 14, -19); c.drawRoundRect(rect, 4, 4, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(8, -16, 2, paint);
            paint.setColor(Color.rgb(255, 213, 79));   // 机头
            c.drawCircle(48, 1, 9, paint);
            paint.setColor(Color.argb(170, 66, 66, 66));   // 转动的螺旋桨
            float ph = Math.abs((float) Math.sin(p.prop)) * 26 + 4;
            rect.set(52, 1 - ph, 58, 1 + ph); c.drawRoundRect(rect, 3, 3, paint);
            c.restore();
            if (p.shield > 0) {   // 宝宝模式护盾
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setColor(Color.argb((int) (150 + 60 * Math.sin(time * 5)), 128, 222, 234));
                c.drawCircle(X(p.x), Y(p.y), 66 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setTextSize(22 * s);
            text.setColor(Color.argb(200, 255, 255, 255));
            c.drawText(i == 0 ? "1P" : "2P", X(p.x - 6), Y(p.y + 52), text);
        }

        private void drawDrone(Canvas c, float x, float y, float k) {
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k, s * k);
            paint.setColor(Color.rgb(255, 202, 40));
            c.drawCircle(0, 0, 18, paint);
            paint.setColor(Color.rgb(255, 160, 0));
            rect.set(-26, -4, 6, 6); c.drawRoundRect(rect, 5, 5, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(6, -4, 6, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(8, -4, 3, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3);
            paint.setColor(Color.argb(160, 255, 255, 255));
            rect.set(-28, -10, 28, 10);
            c.save(); c.rotate(time * 200 % 360); c.drawOval(rect, paint); c.restore();
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        // ---- 敌人 ----
        private void drawFoe(Canvas c, Foe f) {
            float k = f.type == BOSS || f.type == MID ? 1 : easeOutBack(f.appear);
            float e = f.hitT * f.hitT;
            c.save();
            c.translate(X(f.x), Y(f.y));
            c.scale(s * k * (1 + 0.14f * e), s * k * (1 - 0.14f * e));
            boolean white = f.hitT > 0.75f && (f.type == BOSS || f.type == MID);
            switch (f.type) {
                case BIRD: case DIVER: drawBird(c, f, white); break;
                case BALLOON: drawBalloon(c, f); break;
                case GOO: drawGoo(c, f); break;
                case TURRET: drawTurret(c, f); break;
                default: drawBoss(c, f, white); break;
            }
            c.restore();
        }

        private void eyes(Canvas c, float x, float y, float r, boolean angry) {
            paint.setColor(Color.WHITE);
            c.drawCircle(x, y, r, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(x - r * 0.25f, y + r * 0.1f, r * 0.55f, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(x - r * 0.4f, y - r * 0.15f, r * 0.2f, paint);
            if (angry) {
                paint.setColor(Color.rgb(33, 33, 33));
                paint.setStrokeWidth(r * 0.35f);
                c.drawLine(x - r * 1.1f, y - r * 1.3f, x + r * 0.9f, y - r * 0.8f, paint);
            }
        }

        private void drawBird(Canvas c, Foe f, boolean white) {
            boolean diver = f.type == DIVER;
            int body = diver ? Color.rgb(255, 112, 67) : Color.rgb(120, 144, 156);
            float flap = (float) Math.sin(f.t * 14) * 18;
            paint.setColor(diver ? Color.rgb(230, 74, 25) : Color.rgb(84, 110, 122));   // 后翅膀
            path.reset(); path.moveTo(4, -6); path.lineTo(26, -30 - flap); path.lineTo(34, -4); path.close(); c.drawPath(path, paint);
            paint.setColor(body);
            c.drawCircle(0, 0, 32, paint);
            paint.setColor(Color.argb(80, 255, 255, 255));
            c.drawCircle(-6, -12, 12, paint);
            paint.setColor(Color.rgb(255, 152, 0));   // 嘴
            path.reset(); path.moveTo(-28, -4); path.lineTo(-50, 4); path.lineTo(-28, 12); path.close(); c.drawPath(path, paint);
            eyes(c, -12, -6, 10, diver);
            paint.setColor(Color.rgb(176, 190, 197));   // 天线
            paint.setStrokeWidth(4);
            c.drawLine(4, -30, 10, -46, paint);
            paint.setColor(Color.rgb(255, 82, 82));
            c.drawCircle(10, -48, 6, paint);
            paint.setColor(diver ? Color.rgb(255, 171, 145) : Color.rgb(207, 216, 220));   // 前翅膀
            path.reset(); path.moveTo(-2, 4); path.lineTo(26, -8 + flap); path.lineTo(30, 14); path.close(); c.drawPath(path, paint);
        }

        private void drawBalloon(Canvas c, Foe f) {
            paint.setColor(Color.rgb(121, 85, 72));
            paint.setStrokeWidth(3);
            c.drawLine(-14, 30, -10, 54, paint); c.drawLine(14, 30, 10, 54, paint);
            paint.setColor(BALLOON_COLS[(int) (f.param * 10) % 3]);
            rect.set(-40, -50, 40, 34); c.drawOval(rect, paint);
            paint.setColor(Color.argb(100, 255, 255, 255));
            rect.set(-26, -40, -10, -10); c.drawOval(rect, paint);
            paint.setColor(Color.rgb(144, 164, 174));   // 吊篮小机器人
            rect.set(-20, 52, 20, 82); c.drawRoundRect(rect, 8, 8, paint);
            eyes(c, -7, 64, 6, false);
            eyes(c, 9, 64, 6, false);
        }

        private void drawGoo(Canvas c, Foe f) {
            float wob = (float) Math.sin(f.t * 6) * 4;
            paint.setColor(Color.rgb(102, 187, 106));
            path.reset();
            for (int i = 0; i <= 16; i++) {
                double a = i * Math.PI * 2 / 16;
                float r = 40 + (float) Math.sin(a * 3 + f.t * 5) * 5 + wob * (float) Math.cos(a * 2);
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r * 0.9f;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            c.drawCircle(-14, -18, 9, paint);
            eyes(c, -14, -2, 10, false);
            eyes(c, 12, -2, 10, false);
            paint.setColor(Color.rgb(46, 125, 50));
            rect.set(-10, 12, 10, 24); c.drawArc(rect, 0, 180, true, paint);
        }

        private void drawTurret(Canvas c, Foe f) {
            if (stage == 1) {   // 海上：小船底座
                paint.setColor(Color.rgb(161, 136, 127));
                path.reset(); path.moveTo(-56, -14); path.lineTo(56, -14); path.lineTo(38, 10); path.lineTo(-38, 10); path.close(); c.drawPath(path, paint);
            }
            c.save();
            c.translate(0, -40);
            c.rotate((float) Math.toDegrees(f.ang));
            paint.setColor(Color.rgb(84, 110, 122));
            rect.set(0, -9, 54 + 6 * f.hitT, 9); c.drawRoundRect(rect, 8, 8, paint);
            c.restore();
            paint.setColor(Color.rgb(255, 167, 38));
            rect.set(-36, -66, 36, -6); c.drawArc(rect, 180, 180, true, paint);
            paint.setColor(Color.rgb(239, 108, 0));
            rect.set(-44, -24, 44, 0); c.drawRoundRect(rect, 10, 10, paint);
            eyes(c, -12, -44, 8, false);
            eyes(c, 12, -44, 8, false);
        }

        private void drawBoss(Canvas c, Foe f, boolean white) {
            float sc = f.type == MID ? 0.66f : 1f;
            c.scale(sc, sc);
            int col = white ? Color.WHITE : f.type == MID ? BOSS_MID[stage] : BOSS_MAIN[stage];
            float bob = (float) Math.sin(time * 2.4f) * 6;
            switch (stage) {
                case 0: {   // 风车机器人：头顶转个大风车
                    c.save(); c.translate(10, -120 + bob); c.rotate(time * 240 % 360);
                    paint.setColor(Color.rgb(255, 241, 118));
                    for (int i = 0; i < 4; i++) { c.rotate(90); rect.set(-12, 0, 12, 80); c.drawRoundRect(rect, 12, 12, paint); }
                    c.restore();
                    paint.setColor(Color.rgb(96, 125, 139)); rect.set(2, -130, 18, -90); c.drawRect(rect, paint);
                    break;
                }
                case 1: {   // 螃蟹潜水艇：两只钳子 + 潜望镜
                    paint.setColor(white ? Color.WHITE : Color.rgb(198, 40, 40));
                    for (int sd = -1; sd <= 1; sd += 2) {
                        float cy = sd * 90 + (float) Math.sin(time * 3 + sd) * 10;
                        c.drawCircle(-120, cy, 34, paint);
                        paint.setColor(Color.argb(255, 255, 205, 210)); c.drawCircle(-140, cy - sd * 8, 12, paint);
                        paint.setColor(white ? Color.WHITE : Color.rgb(198, 40, 40));
                    }
                    paint.setColor(Color.rgb(84, 110, 122)); rect.set(20, -150, 36, -100); c.drawRect(rect, paint);
                    rect.set(4, -160, 36, -142); c.drawRoundRect(rect, 6, 6, paint);
                    break;
                }
                case 2: {   // 棉花糖雷云：一圈软软的云团 + 小闪电
                    paint.setColor(white ? Color.WHITE : Color.rgb(248, 187, 208));
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4 + time * 0.6f;
                        c.drawCircle((float) Math.cos(a) * 105, (float) Math.sin(a) * 85, 50, paint);
                    }
                    paint.setColor(Color.rgb(255, 235, 59));
                    path.reset(); path.moveTo(-20, 110); path.lineTo(6, 110); path.lineTo(-6, 140); path.lineTo(16, 140); path.lineTo(-24, 190); path.lineTo(-12, 150); path.lineTo(-30, 150); path.close();
                    c.drawPath(path, paint);
                    break;
                }
                default: {   // 月亮机甲：天线 + 两只小推进器
                    paint.setColor(Color.rgb(176, 190, 197));
                    paint.setStrokeWidth(8); c.drawLine(0, -110, 20, -170, paint);
                    paint.setColor(Color.rgb(255, 82, 82)); c.drawCircle(20, -176, 14 + (float) Math.sin(time * 8) * 3, paint);
                    paint.setColor(Color.rgb(128, 222, 234));
                    for (int sd = -1; sd <= 1; sd += 2) { rect.set(90, sd * 70 - 18, 150 + (float) Math.sin(time * 20) * 8, sd * 70 + 18); c.drawRoundRect(rect, 18, 18, paint); }
                    break;
                }
            }
            paint.setColor(col);
            c.drawCircle(0, bob * 0.5f, 120, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            c.drawCircle(-30, -50 + bob * 0.5f, 40, paint);
            if (stage == 3 && !white) {   // 月亮上的小坑
                paint.setColor(Color.argb(70, 255, 160, 0));
                c.drawCircle(50, 50, 22, paint); c.drawCircle(70, -30, 14, paint);
            }
            boolean angry = f.phase == 2 || f.phase == 3;
            eyes(c, -50, -20 + bob * 0.5f, 26, angry);
            eyes(c, 10, -20 + bob * 0.5f, 26, angry);
            // 嘴：预告时慢慢张大
            float open = f.phase == 2 ? easeOutCubic(Math.min(1, f.phaseT / 0.7f)) : f.phase == 3 ? 1 : 0.2f;
            paint.setColor(Color.rgb(93, 64, 55));
            rect.set(-110, 30 - 20 * open, -40, 30 + 26 * open); c.drawOval(rect, paint);
            if (f.phase == 2) {   // 预告光圈：easeOutCubic 变大，提醒小朋友准备躲
                float k = easeOutCubic(Math.min(1, f.phaseT / 0.7f));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(10);
                paint.setColor(Color.argb((int) (220 * (1 - k * 0.6f)), 255, 241, 118));
                c.drawCircle(-90, 30, 30 + 90 * k, paint);
                paint.setStyle(Paint.Style.FILL);
                text.setTextSize(70);
                text.setColor(Color.rgb(255, 241, 118));
                c.drawText("!", -90, -120 - 20 * easeOutBack(k), text);
            }
        }

        private void drawItem(Canvas c, Item it) {
            float k = easeOutBack(Math.min(1, it.t / 0.35f)) * (1 + 0.06f * (float) Math.sin(it.t * 6));
            c.save();
            c.translate(X(it.x), Y(it.y));
            c.scale(s * k, s * k);
            paint.setColor(Color.argb(90, 255, 255, 255));
            c.drawCircle(0, 0, 50 + 6 * (float) Math.sin(it.t * 5), paint);
            paint.setColor(ITEM_COLS[it.type]);
            rect.set(-40, -30, 40, 30); c.drawRoundRect(rect, 30, 30, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(-30, -24, 20, -12); c.drawRoundRect(rect, 6, 6, paint);
            text.setTextSize(38);
            text.setColor(Color.WHITE);
            c.drawText(ITEM_ICONS[it.type], 0, 14, text);
            c.restore();
        }

        private void drawFx(Canvas c) {
            for (Ring r : rings) {
                if (!r.alive) continue;
                float t = r.age / r.life, e = easeOutCubic(t);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(r.width * (1 - t) * s + 1);
                paint.setColor((r.color & 0x00FFFFFF) | ((int) (220 * (1 - t)) << 24));
                c.drawCircle(X(r.x), Y(r.y), (r.r0 + (r.r1 - r.r0) * e) * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            for (Bit b : bits) {
                if (!b.alive) continue;
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.6f));
                int col = (b.color & 0x00FFFFFF) | (a << 24);
                if (b.kind == 1) {
                    text.setTextSize(b.size * s);
                    text.setColor(col);
                    c.save(); c.rotate(b.rot, X(b.x), Y(b.y));
                    c.drawText("★", X(b.x), Y(b.y) + b.size * 0.35f * s, text);
                    c.restore();
                } else if (b.kind == 2) {   // 小螺丝
                    c.save(); c.translate(X(b.x), Y(b.y)); c.rotate(b.rot); c.scale(s, s);
                    paint.setColor(col);
                    rect.set(-b.size / 2, -b.size / 4, b.size / 2, b.size / 4); c.drawRoundRect(rect, 3, 3, paint);
                    rect.set(-b.size / 4, -b.size / 2, b.size / 4 - b.size * 0.15f, b.size / 2); c.drawRect(rect, paint);
                    c.restore();
                } else {
                    paint.setColor(col);
                    c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                if (!p.alive) continue;
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
        }

        private void drawBossBar(Canvas c, int w, int h) {
            if (boss == null || !boss.alive) return;
            float k = easeOutCubic(bossBarT);
            float bw = w * 0.4f, bh = h * 0.022f, cx = w / 2f, by = h * 0.14f - (1 - k) * h * 0.1f;
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb((int) (255 * k), 255, 255, 255));
            c.drawText((boss.type == MID ? "小头目 · " : "") + BOSS_NAMES[stage], cx, by - bh * 0.6f, text);
            paint.setColor(Color.argb((int) (110 * k), 0, 0, 0));
            rect.set(cx - bw / 2, by, cx + bw / 2, by + bh); c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            paint.setColor(Color.argb((int) (255 * k), 255, 112, 67));
            float fill = Math.max(0, Math.min(1, shownBossHp)) * k;
            rect.set(cx - bw / 2, by, cx - bw / 2 + bw * fill, by + bh); c.drawRoundRect(rect, bh / 2, bh / 2, paint);
        }

        /** 关卡名 / 头目预警横幅：easeOutBack 弹进来，easeInCubic 收走。 */
        private void drawBanner(Canvas c, int w, int h) {
            String str = null; float t = 0, life = 0; int col = Color.WHITE;
            if (introT >= 0 && introT < 2.4f) { str = "第 " + (stage + 1) + " 关 · " + STAGE_NAMES[stage]; t = introT; life = 2.4f; }
            if (warnT > 0) {
                float total = pendingBig ? 2.6f : 1.4f;
                str = total > 2 ? "大家伙来啦！小心躲开哦" : "小头目来啦！";
                t = total - warnT; life = total; col = Color.rgb(255, 213, 79);
            }
            if (str == null) return;
            float in = easeOutBack(Math.min(1, t / 0.4f)), out = t > life - 0.35f ? easeInCubic((t - (life - 0.35f)) / 0.35f) : 0;
            float k = in * (1 - out);
            if (k <= 0.01f) return;
            float cy = h * 0.32f;
            c.save();
            c.scale(k, k, w / 2f, cy);
            paint.setColor(Color.argb(140, 0, 0, 0));
            rect.set(w * 0.22f, cy - h * 0.06f, w * 0.78f, cy + h * 0.06f); c.drawRoundRect(rect, h * 0.06f, h * 0.06f, paint);
            text.setTextSize(h * 0.06f);
            text.setColor(col);
            c.drawText(str, w / 2f, cy + h * 0.021f, text);
            c.restore();
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：位数变化时不挪动
            c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.034f, cy = h * 0.055f, left = w * 0.025f, right = w * 0.975f, gap = size * 0.5f;
            String a = "得分 " + Math.round(shownScore), b = "最高 " + best;
            float wa = Math.max(pw("得分 8888888", size), pw(a, size)), wb = Math.max(pw("最高 8888888", size), pw(b, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wa);
            pill(c, left + wa + gap + wb / 2, cy, b, size, Color.rgb(255, 213, 79), 1, wb);
            String st = "第 " + (stage + 1) + " 关";
            float wst = pw("第 8 关", size);
            pill(c, left + wa + gap + wb + gap + wst / 2, cy, st, size, Color.rgb(178, 255, 89), 1, wst);
            float wp = pw("1P ❤8 💣8 ⚡8", size);
            for (int i = 0; i < 2; i++) {
                Ship p = ships[i];
                if (!p.active) continue;
                String ps = (i == 0 ? "1P " : "2P ") + "❤" + Math.min(9, p.lives) + " 💣" + p.bombs + " ⚡" + (p.weapon + 1);
                pill(c, right - wp / 2, cy + i * size * 1.95f, ps, size, p.out ? Color.argb(150, 255, 255, 255) : (i == 0 ? Color.rgb(255, 205, 210) : Color.rgb(187, 222, 251)), 1, wp);
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, size);
                pill(c, left + wbb / 2, cy + size * 1.95f, bs, size, Color.rgb(255, 205, 210), 1, wbb);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.6f, ch = h * 0.66f, cx = w / 2f, cy = h * 0.5f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 26, 44, 78));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1, l2 = null, l3 = null, hint;
            int tc = Color.rgb(128, 222, 234);
            boolean select = false;
            if (state == TITLE) {
                title = "云端飞行队"; select = true;
                sub = "第 " + (sel + 1) + " 关 · " + STAGE_NAMES[sel];
                l1 = baby ? "方向键飞 · 会自动发射 · 连按两下 OK 放炸弹" : "方向键飞 · 按住 OK 发射 · 连按两下 OK 放炸弹";
                l2 = "手柄：A / X 发射 · Y 或 R1 放炸弹";
                l3 = "两个人玩：另一个人（手柄或遥控器）按发射键就能加入 2P";
                hint = "按 OK 键起飞";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "得分 " + score + " · 第 " + (stage + 1) + " 关";
                l1 = "◀ 重新开始这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == CLEAR) {
                boolean last = stage + 1 >= STAGES;
                title = last ? "全部通关，太厉害了！" : "第 " + (stage + 1) + " 关 通过！"; tc = Color.rgb(178, 255, 89);
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = last ? "云端飞行队把机器人都变成星星啦" : "下一关：" + STAGE_NAMES[stage + 1];
                hint = last ? "按 OK 回到开始" : "按 OK 去下一关";
            } else {
                title = "差一点点！"; tc = Color.WHITE; select = true;
                sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l1 = "飞到了第 " + (reached + 1) + " 关 · 选关：第 " + (sel + 1) + " 关 " + STAGE_NAMES[sel];
                hint = "真棒！按 OK 再飞一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.08f);
            c.drawText(title, cx, y + ch * 0.17f, text);
            float pk = 1 + 0.08f * (float) Math.sin(selPulse * Math.PI);
            c.save();
            c.scale(pk, pk, cx, y + ch * 0.3f);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * (state == OVER || state == CLEAR ? 0.055f : 0.045f));
            c.drawText(sub, cx, y + ch * 0.3f, text);
            if (state == TITLE && unlocked > 1) {   // 选关箭头：轻轻左右晃
                float nud = (float) Math.sin(time * 4) * h * 0.006f;
                text.setColor(sel > 0 ? Color.WHITE : Color.argb(60, 255, 255, 255));
                c.drawText("◀", cx - cw * 0.36f - nud, y + ch * 0.3f, text);
                text.setColor(sel < unlocked - 1 ? Color.WHITE : Color.argb(60, 255, 255, 255));
                c.drawText("▶", cx + cw * 0.36f + nud, y + ch * 0.3f, text);
            }
            c.restore();
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(225, 255, 255, 255));
            c.drawText(l1, cx, y + ch * 0.43f, text);
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.51f, text);
            if (l3 != null) c.drawText(l3, cx, y + ch * 0.59f, text);
            if (state == TITLE) {   // 小飞机示范：上下飘，后面跟着小帮手
                float px = cx - cw * 0.05f, py = y + ch * 0.68f + (float) Math.sin(time * 2) * h * 0.01f;
                float so = s; s = so * 0.7f;
                float oxs = ox, oys = oy; ox = px; oy = py;
                drawDrone(c, -110, 10, 1);
                c.save(); c.translate(px, py); c.scale(s, s);
                paint.setColor(Color.rgb(239, 83, 80));
                rect.set(-52, -20, 46, 22); c.drawRoundRect(rect, 22, 22, paint);
                paint.setColor(Color.rgb(198, 40, 40));
                rect.set(-22, 6, 26, 18); c.drawRoundRect(rect, 6, 6, paint);
                path.reset(); path.moveTo(-34, -6); path.lineTo(-56, -36); path.lineTo(-40, -36); path.lineTo(-14, -6); path.close(); c.drawPath(path, paint);
                paint.setColor(Color.rgb(179, 229, 252)); c.drawCircle(4, -16, 15, paint);
                paint.setColor(Color.rgb(128, 222, 234));
                for (int i = 0; i < 3; i++) c.drawCircle(90 + mod(time * 300 + i * 80, 240), 2, 9, paint);
                c.restore();
                s = so; ox = oxs; oy = oys;
            }
            String sel2 = (state == TITLE || state == OVER) && unlocked > 1 ? "◀ ▶ 选关　　" : "";
            c.drawText(sel2 + "▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.8f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.92f, text);
            c.restore();
        }
    }
}
