package com.jack.tvbeatup;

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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * 机器人大扫除：横版清版闯关（原创角色、关卡、画面和音乐）。小清洁员拿着软软的枕头，把捣蛋机器人和果冻怪敲成星星和螺丝。
 * 遥控器：方向键在地板上前后左右走；OK 挥枕头（连按三下是三连击，第三下把敌人弹飞）；按住 OK 跳；跳起来再按 OK 飞扑；▼ 连按两下放旋风（要用能量）。
 * 手柄：十字键 / 左摇杆走，X 挥枕头，A 跳，Y / R1 旋风。双人模式里遥控器是 1P，手柄是 2P。
 * 每关三波敌人 + 一个大机器人。一波打完出现「GO →」，往右走镜头才继续卷动。
 * 道具：水果回血，玩具大锤子一段时间里打得更远更痛。木箱子敲开有道具。
 * 宝宝模式（KidCare.baby()）：敌人血少、走得慢、出手少，水果回满血，命和心都更多，最高分单独记。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 */
public class BeatUpActivity extends Activity {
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

    // ---- 手柄十字键 / 左摇杆 → 四个方向各自按住（可以斜着走），算作手柄输入 ----
    private final boolean[] padHeld = new boolean[4];
    private static final int[] PAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) {
                x = e.getAxisValue(MotionEvent.AXIS_X);
                y = e.getAxisValue(MotionEvent.AXIS_Y);
            }
            boolean[] now = {y < -0.5f, x > 0.5f, y > 0.5f, x < -0.5f};
            for (int i = 0; i < 4; i++) {
                if (now[i] == padHeld[i]) continue;
                padHeld[i] = now[i];
                if (now[i]) game.keyDown(PAD_KEYS[i], 0, true);
                else game.keyUp(PAD_KEYS[i], true);
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, FT = 570, FB = 860;   // 地板：脚能站的 y 范围
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final int PH_WALK = 0, PH_FIGHT = 1, PH_BOSS = 2, PH_DONE = 3;
        private static final int WALKER = 0, ZIPPY = 1, BIG = 2, GOO = 3, BOSS = 4, CRATE = 5;
        // 玩家状态
        private static final int P_NORMAL = 0, P_ATTACK = 1, P_HURT = 2, P_DOWN = 3, P_SPIN = 4, P_GONE = 5;
        // 敌人状态
        private static final int E_MOVE = 0, E_WIND = 1, E_STRIKE = 2, E_RECOVER = 3, E_STUN = 4, E_POP = 5;
        private static final int B_ENTER = 10, B_IDLE = 11, B_CTELE = 12, B_CHARGE = 13, B_SUP = 14, B_SDOWN = 15, B_THROW = 16, B_REST = 17;
        private static final int ITEM_FRUIT = 0, ITEM_HAMMER = 1;
        private static final float GRAV = 2600, JUMP_V = 900, SPD_X = 420, SPD_Y = 250;
        private static final float[] ATK_DUR = {0.26f, 0.26f, 0.38f};
        private static final float[] LOCK = {900, 2500, 4100, 5700};   // 每一波开打时镜头左边的位置；最后一个是大机器人
        private static final float[] CRATE_X = {1500, 3150, 4750};
        private static final String[] STAGE_NAME = {"玩具工厂", "阳光公园", "大厨房", "黄昏屋顶"};
        private static final String[] BOSS_NAME = {"大扳手机器人", "果冻大王", "锅盖大厨", "霓虹大机甲"};
        private static final int[][] BOSS_MOVES = {{0, 1}, {1, 2}, {0, 2}, {0, 1, 2}};   // 0 冲撞 1 跳起来砸 2 扔东西
        private static final int[][][] WAVES = {
                {{WALKER, WALKER}, {WALKER, GOO, WALKER}, {ZIPPY, WALKER, GOO}},
                {{GOO, GOO, WALKER}, {ZIPPY, WALKER, ZIPPY}, {BIG, GOO, WALKER}},
                {{WALKER, ZIPPY, GOO, WALKER}, {BIG, WALKER, ZIPPY}, {GOO, GOO, BIG, ZIPPY}},
                {{ZIPPY, ZIPPY, WALKER, BIG}, {BIG, GOO, WALKER, ZIPPY}, {BIG, BIG, ZIPPY, WALKER, GOO}},
        };
        //                         WALKER ZIPPY BIG  GOO  BOSS CRATE
        private static final float[] SPEED = {110, 190, 75, 150, 120, 0};
        private static final float[] REACH = {105, 90, 130, 95, 150, 0};
        private static final float[] WIND = {0.55f, 0.5f, 0.8f, 0.55f, 0, 0};
        private static final float[] HALF_W = {42, 34, 62, 46, 95, 46};
        private static final int[] HP = {4, 3, 8, 4, 0, 2}, HP_BABY = {2, 2, 4, 2, 0, 1};
        private static final int[] SCORE = {100, 150, 300, 120, 2000, 30};
        private static final int[] BOSS_HP = {28, 34, 40, 48};
        private static final String[] HIT_WORD = {"啪！", "啪！", "砰！"};
        private static final String[] FRUITS = {"🍎", "🍌", "🍓", "🍇"};

        static final class Actor {
            boolean player; int who, type, id;
            float x, y, z, vx, vy, vz; int face = 1;
            int hp, maxHp, st; float t;
            // 玩家
            int step, lastStep, lives, spinId; boolean queued, hitDone, jumpAtk, out;
            float comboWin, invuln, hurtT, weaponT, jaT, walkPh, energy, kb, respawnDelay;
            // 敌人
            float cd, flash, sq, sqV, hopT, stunDur, ax, ay, bx, by, restDur, shotT; boolean token, entered, wave, angry;
            int lastSpin = -1, move, shots, moveIdx;
        }
        static final class Ctrl { final boolean[] held = new boolean[4]; boolean okHeld, okJumped; float okT, lastDown = -9; }
        static final class Item { float x, y, z, vz, t, life, sq; int type, fruit; }
        static final class Shot { float x0, y0, x1, y1, t, dur; }
        static final class Bit { float x, y, vx, vy, life, max, size, rot, vr; int color, kind; }   // kind 0 圆点 1 星星 2 螺丝
        static final class Pop { float x, y, age, life, size; String s; int color; }
        static final class Ring { float x, y, age, life, r; int color; }

        private final Actor[] players = new Actor[2];
        private final Ctrl[] ctrl = {new Ctrl(), new Ctrl()};
        private final ArrayList<Actor> foes = new ArrayList<>();
        private final ArrayList<Actor> drawList = new ArrayList<>();
        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Shot> shots = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<Ring> rings = new ArrayList<>();
        private final ArrayList<Integer> queue = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";

        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, twoPlayer, newRecord;
        private long lastFrame;

        private int state = TITLE, stage, phase, wave, score, best, unlocked, sel, nextId, spinCounter, livesLost, earnedStars;
        private float time, cam, cardT, shake, scorePulse, shownScore, goT = 9, bannerT = 9, bossBannerT = 9, spawnT, tokenT, doneT, overT, menuPulse, bossShownHp;
        private String banner = "";
        private Actor boss;
        private Shader bgShader;
        private int shaderH = -1, shaderStage = -1;
        private float flashMix;   // 画角色时被打中的白光比例

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("beatup", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.max(1, Math.min(4, prefs.getInt("unlock", 1)));
            sel = Math.max(0, Math.min(unlocked * 2 - 1, prefs.getInt("sel", 0)));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newRun() {
            stage = sel / 2;
            twoPlayer = sel % 2 == 1;
            score = 0; shownScore = 0; newRecord = false;
            for (int i = 0; i < 2; i++) {
                players[i] = null;
                if (i == 1 && !twoPlayer) continue;
                Actor p = new Actor();
                p.player = true; p.who = i;
                p.maxHp = baby ? 6 : 5;
                p.lives = baby ? 5 : 3;
                p.energy = 50;
                players[i] = p;
            }
            startStage();
        }

        private void startStage() {
            cam = 0; wave = 0; phase = PH_WALK; boss = null; livesLost = 0;
            foes.clear(); items.clear(); shots.clear(); bits.clear(); pops.clear(); rings.clear(); queue.clear();
            for (Ctrl c : ctrl) clearCtrl(c);
            for (int i = 0; i < 2; i++) {
                Actor p = players[i];
                if (p == null) continue;
                if (p.lives <= 0 && p.out) p.lives = 1;   // 新的一关：没命的小伙伴也回来
                p.out = false;
                p.hp = p.maxHp; p.st = P_NORMAL; p.t = 0;
                p.x = 260 + i * 60; p.y = i == 0 ? 680 : 800; p.z = 0; p.vx = p.vy = p.vz = 0; p.face = 1;
                p.invuln = 1.5f; p.weaponT = 0; p.jumpAtk = false; p.comboWin = 0; p.kb = 0;
            }
            for (int i = 0; i < CRATE_X.length; i++) {
                Actor c = makeFoe(CRATE);
                c.x = CRATE_X[i]; c.y = FT + 60 + random.nextFloat() * (FB - FT - 120);
                c.wave = false; c.entered = true;
                c.moveIdx = i;   // 第二个箱子里是锤子
                foes.add(c);
            }
            banner = "第 " + (stage + 1) + " 关 · " + STAGE_NAME[stage];
            bannerT = 0; goT = 9; bossBannerT = 9;
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        private void stageClear() {
            state = CLEAR; cardT = 0;
            earnedStars = livesLost == 0 ? 3 : livesLost <= 1 ? 2 : 1;
            String sk = "star" + stage + (baby ? "_baby" : "");
            if (earnedStars > prefs.getInt(sk, 0)) prefs.edit().putInt(sk, earnedStars).apply();
            if (stage + 2 > unlocked && stage < 3) {
                unlocked = stage + 2;
                prefs.edit().putInt("unlock", unlocked).apply();
            }
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
            for (int i = 0; i < 40; i++) confetti(cam + random.nextFloat() * W, -20);
        }

        private void gameOver() {
            state = OVER; cardT = 0;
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
            for (Ctrl c : ctrl) clearCtrl(c);
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private static void clearCtrl(Ctrl c) { java.util.Arrays.fill(c.held, false); c.okHeld = false; c.okJumped = true; }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                for (Ctrl c : ctrl) clearCtrl(c);
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER || state == CLEAR) { state = TITLE; cardT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static int dirOf(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: return 0;
                case KeyEvent.KEYCODE_DPAD_RIGHT: return 1;
                case KeyEvent.KEYCODE_DPAD_DOWN: return 2;
                case KeyEvent.KEYCODE_DPAD_LEFT: return 3;
                default: return -1;
            }
        }

        private static boolean isHit(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_SPACE;
        }

        private static boolean isJump(int k) { return k == KeyEvent.KEYCODE_BUTTON_A; }

        private static boolean isSpin(int k) {
            return k == KeyEvent.KEYCODE_BUTTON_Y || k == KeyEvent.KEYCODE_BUTTON_R1 || k == KeyEvent.KEYCODE_BUTTON_L1;
        }

        private int who(boolean pad) { return twoPlayer && pad ? 1 : 0; }

        boolean keyDown(int k, int repeat, boolean pad) {
            int d = dirOf(k);
            boolean hit = isHit(k), jump = isJump(k), spin = isSpin(k);
            if (d < 0 && !hit && !jump && !spin) return false;
            if (state == PLAY) {
                int w = who(pad);
                Ctrl c = ctrl[w];
                Actor p = players[w];
                if (d >= 0) {
                    c.held[d] = true;
                    if (d == 2 && repeat == 0) {   // ▼ 连按两下：旋风
                        if (time - c.lastDown < 0.32f) { trySpin(p); c.lastDown = -9; }
                        else c.lastDown = time;
                    }
                    return true;
                }
                if (repeat > 0) return true;
                if (hit) { c.okHeld = true; c.okT = 0; c.okJumped = false; tryAttack(p); }
                if (jump) tryJump(p);
                if (spin) trySpin(p);
                return true;
            }
            if (repeat > 0) return true;
            if (hit || jump || spin) {
                switch (state) {
                    case TITLE: newRun(); break;
                    case PAUSE:
                        state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                        break;
                    case CLEAR:
                        if (cardT < 0.35f) break;
                        if (stage < 3) { stage++; sel = Math.min(unlocked * 2 - 1, stage * 2 + (twoPlayer ? 1 : 0)); prefs.edit().putInt("sel", sel).apply(); startStage(); }
                        else { state = TITLE; cardT = 0; sound(Sfx.CLICK); }
                        break;
                    case OVER:
                        if (cardT < 0.35f) break;
                        sel = stage * 2 + (twoPlayer ? 1 : 0);
                        newRun();
                        break;
                }
                return true;
            }
            if (d == 0) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); if (state == PLAY && musicOn && music != null) music.resume(); }
            else if (d == 2) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); }
            else if (state == TITLE) {
                int n = unlocked * 2;
                sel = (sel + (d == 1 ? 1 : n - 1)) % n;
                prefs.edit().putInt("sel", sel).apply();
                menuPulse = 1;
                sound(Sfx.CLICK);
            } else if (state == PAUSE && d == 3) {
                sel = stage * 2 + (twoPlayer ? 1 : 0);
                newRun();
            }
            return true;
        }

        boolean keyUp(int k, boolean pad) {
            Ctrl c = ctrl[who(pad)];
            int d = dirOf(k);
            if (d >= 0) { c.held[d] = false; return true; }
            if (isHit(k)) { c.okHeld = false; return true; }
            return isJump(k) || isSpin(k);
        }

        private boolean canAct(Actor p) {
            return p != null && (p.st == P_NORMAL || p.st == P_ATTACK);
        }

        private void tryAttack(Actor p) {
            if (!canAct(p)) return;
            if (p.z > 0) {   // 空中：飞扑
                if (!p.jumpAtk) { p.jumpAtk = true; p.jaT = 0; p.hitDone = false; p.vz = Math.max(p.vz, 150); sound(Sfx.WOOSH); }
                return;
            }
            if (p.st == P_ATTACK) {
                if (p.step < 2 && p.t > 0.06f) p.queued = true;
                return;
            }
            startAttack(p, p.comboWin > 0 && p.lastStep < 2 ? p.lastStep + 1 : 0);
        }

        private void startAttack(Actor p, int step) {
            p.st = P_ATTACK; p.t = 0; p.step = step; p.hitDone = false; p.queued = false;
            if (step == 2) p.sqV -= 2;
            sound(Sfx.WOOSH);
        }

        private void tryJump(Actor p) {
            if (!canAct(p) || p.z > 0) return;
            p.st = P_NORMAL; p.vz = JUMP_V; p.z = 0.01f; p.jumpAtk = false;
            p.sqV -= 3;
            sound(Sfx.JUMP);
        }

        private void trySpin(Actor p) {
            if (!canAct(p)) return;
            float cost = baby ? 25 : 40;
            if (p.energy < cost) {
                pop(p.x, p.y - 230, "能量不够哦", Color.rgb(179, 229, 252), 34);
                sound(Sfx.CLICK);
                return;
            }
            p.energy -= cost;
            p.st = P_SPIN; p.t = 0; p.spinId = ++spinCounter; p.jumpAtk = false;
            sound(Sfx.SPIN);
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
            menuPulse = Math.max(0, menuPulse - dt * 4);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            shake = Math.max(0, shake - dt);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            updateFx(dt);
            if (state != PLAY) return;

            bannerT += dt; goT += dt; bossBannerT += dt;
            for (int i = 0; i < 2; i++) if (players[i] != null) updatePlayer(players[i], ctrl[i], dt);
            tokenT -= dt;
            if (tokenT <= 0) { tokenT = 0.4f; assignTokens(); }
            for (int i = foes.size() - 1; i >= 0; i--) {
                Actor e = foes.get(i);
                if (e.type == BOSS) updateBoss(e, dt); else updateFoe(e, dt);
                if (e.st == E_POP && e.t >= 0.3f) { burst(e); foes.remove(i); }
            }
            updateShots(dt);
            updateItems(dt);
            updateCamera(dt);
            updateFlow(dt);
            if (boss != null) bossShownHp += (boss.hp - bossShownHp) * Math.min(1, dt * 8);   // 血条平滑减少
        }

        private void updateFx(float dt) {
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Ring> it = rings.iterator(); it.hasNext(); ) { Ring r = it.next(); r.age += dt; if (r.age >= r.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next();
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += (b.kind == 3 ? 300 : 1300) * dt; b.rot += b.vr * dt;
                b.vx *= (float) Math.exp(-dt * 1.2f);
                if (b.life <= 0) it.remove();
            }
        }

        private void updatePlayer(Actor p, Ctrl c, float dt) {
            p.t += dt;
            p.invuln = Math.max(0, p.invuln - dt);
            p.weaponT = Math.max(0, p.weaponT - dt);
            p.comboWin = Math.max(0, p.comboWin - dt);
            p.flash = Math.max(0, p.flash - dt);
            spring(p, dt);
            if (p.st == P_GONE) return;
            if (p.st == P_DOWN) {   // 晕乎乎坐在地上，转几圈小星星
                p.x += p.kb * dt; p.kb *= (float) Math.exp(-dt * 6);
                physicsZ(p, dt);
                if (p.t > 1.5f) {
                    if (p.lives > 0) respawn(p);
                    else {
                        p.st = P_GONE; p.out = true;
                        pop(p.x, p.y - 200, "休息一下～", Color.WHITE, 40);
                    }
                }
                return;
            }
            // 按住 OK 一会儿 = 跳
            if (c.okHeld) {
                c.okT += dt;
                if (c.okT >= 0.28f && !c.okJumped) { c.okJumped = true; tryJump(p); }
            }
            int hx = (c.held[1] ? 1 : 0) - (c.held[3] ? 1 : 0);
            int hy = (c.held[2] ? 1 : 0) - (c.held[0] ? 1 : 0);
            float tvx = 0, tvy = 0;
            boolean air = p.z > 0;
            if (p.st == P_NORMAL || (p.st == P_ATTACK && air)) { tvx = hx * SPD_X; tvy = hy * SPD_Y; }
            else if (p.st == P_ATTACK) { tvx = hx * SPD_X * 0.12f; tvy = hy * SPD_Y * 0.12f; }
            else if (p.st == P_SPIN) { tvx = hx * SPD_X * 0.6f; tvy = hy * SPD_Y * 0.6f; }
            float acc = air ? 5 : 11;   // 速度缓动：按住加速，松开滑一小段
            p.vx += (tvx - p.vx) * Math.min(1, dt * acc);
            p.vy += (tvy - p.vy) * Math.min(1, dt * acc);
            if (hx != 0 && (p.st == P_NORMAL || air)) p.face = hx;
            p.x += (p.vx + p.kb) * dt; p.y += p.vy * dt;
            p.kb *= (float) Math.exp(-dt * 8);
            p.y = Math.max(FT, Math.min(FB, p.y));
            p.x = Math.max(cam + 50, Math.min(cam + W - 50, p.x));
            if (!air) p.walkPh += (Math.abs(p.vx) + Math.abs(p.vy)) * dt / 28;
            boolean wasAir = air;
            physicsZ(p, dt);
            if (wasAir && p.z == 0) { p.sqV += 3; p.jumpAtk = false; dust(p.x, p.y); }

            switch (p.st) {
                case P_ATTACK: {
                    float dur = ATK_DUR[p.step];
                    if (!p.hitDone && p.t >= 0.08f) {
                        p.hitDone = true;
                        int dmg = (p.step == 2 ? 2 : 1) + (p.weaponT > 0 ? 1 : 0);
                        strike(p, p.weaponT > 0 ? 175 : 120, dmg, p.step == 2, -1);
                    }
                    if (p.t >= dur) {
                        if (p.queued && p.step < 2) startAttack(p, p.step + 1);
                        else { p.st = P_NORMAL; p.lastStep = p.step; p.comboWin = p.step < 2 ? 0.3f : 0; }
                    }
                    break;
                }
                case P_HURT:
                    if (p.t >= p.hurtT) p.st = P_NORMAL;
                    break;
                case P_SPIN:
                    strike(p, 150, 2 + (p.weaponT > 0 ? 1 : 0), true, p.spinId);
                    if (p.t >= 0.6f) p.st = P_NORMAL;
                    break;
            }
            if (p.jumpAtk) {
                p.jaT += dt;
                if (!p.hitDone) {
                    if (strike(p, p.weaponT > 0 ? 170 : 125, 2 + (p.weaponT > 0 ? 1 : 0), true, -1)) p.hitDone = true;
                }
            }
            // 捡道具
            for (int i = items.size() - 1; i >= 0; i--) {
                Item it = items.get(i);
                if (it.z > 20 || Math.abs(it.x - p.x) > 70 || Math.abs(it.y - p.y) > 45 || p.z > 60) continue;
                items.remove(i);
                if (it.type == ITEM_FRUIT) {
                    int heal = baby ? p.maxHp : 2;
                    p.hp = Math.min(p.maxHp, p.hp + heal);
                    score += 50; scorePulse = 1;
                    pop(p.x, p.y - 220, "好吃！+❤", Color.rgb(255, 138, 128), 42);
                } else {
                    p.weaponT = baby ? 25 : 15;
                    pop(p.x, p.y - 220, "玩具大锤子！", Color.rgb(255, 213, 79), 42);
                }
                sparkle(it.x, it.y - 40, 10, Color.rgb(255, 241, 118));
                sound(Sfx.PICK);
            }
        }

        private void physicsZ(Actor a, float dt) {
            if (a.z > 0 || a.vz > 0) {
                float g = a.jumpAtk ? GRAV * 0.85f : GRAV;
                a.vz -= g * dt;
                a.z += a.vz * dt;
                if (a.z <= 0) { a.z = 0; a.vz = 0; }
            }
        }

        private void spring(Actor a, float dt) {
            a.sqV += (-260 * a.sq - 14 * a.sqV) * dt;
            a.sq += a.sqV * dt;
            a.sq = Math.max(-0.35f, Math.min(0.35f, a.sq));
        }

        private void respawn(Actor p) {
            p.lives--; livesLost++;
            Actor o = players[1 - p.who];
            p.x = o != null && o.st != P_GONE && o.st != P_DOWN ? o.x : cam + 300;
            p.x = Math.max(cam + 80, Math.min(cam + W - 80, p.x));
            p.y = (FT + FB) / 2; p.z = 520; p.vz = 0; p.vx = p.vy = 0; p.kb = 0;
            p.hp = p.maxHp; p.st = P_NORMAL; p.t = 0;
            p.invuln = baby ? 3.5f : 2.5f;
            p.energy = Math.max(p.energy, 50);
        }

        /** 玩家出手：打中了返回 true。spin >= 0 时是旋风（四周都打，每个敌人一次旋风只挨一下）。 */
        private boolean strike(Actor p, float reach, int dmg, boolean big, int spin) {
            boolean any = false;
            for (int i = 0; i < foes.size(); i++) {
                Actor e = foes.get(i);
                if (e.st == E_POP || e.st == B_ENTER || (e.type == BOSS && e.z > 150)) continue;
                if (spin >= 0) {
                    if (e.lastSpin == spin) continue;
                    if (Math.abs(e.x - p.x) > reach + HALF_W[e.type] || Math.abs(e.y - p.y) > 60 + (e.type == BOSS ? 30 : 0)) continue;
                    e.lastSpin = spin;
                } else {
                    float dx = (e.x - p.x) * p.face;
                    if (dx < -20 || dx > reach + HALF_W[e.type]) continue;
                    if (Math.abs(e.y - p.y) > 48 + (e.type == BOSS ? 30 : 0)) continue;
                    if (Math.abs(e.z - p.z) > 130) continue;
                }
                int dir = spin >= 0 ? (e.x >= p.x ? 1 : -1) : p.face;
                hitFoe(e, p, dir, dmg, big);
                any = true;
                if (spin < 0) {
                    sparkle((e.x + p.x) / 2 + p.face * 30, e.y - e.z - 120, 6, Color.rgb(255, 241, 118));
                    pop(e.x, e.y - e.z - 200, HIT_WORD[p.st == P_ATTACK ? p.step : 2], Color.WHITE, 40);
                }
            }
            if (any) {
                sound(big ? Sfx.HIT3 : Sfx.HIT);
                p.energy = Math.min(100, p.energy + 7);
                shake = Math.max(shake, big ? 0.14f : 0.07f);
            }
            return any;
        }

        private void hitFoe(Actor e, Actor p, int dir, int dmg, boolean big) {
            e.flash = 0.16f;
            e.sqV += big ? 6 : 3.5f;
            if (e.type == CRATE) {
                e.hp--;
                sound(Sfx.BOX);
                if (e.hp <= 0) popFoe(e, p);
                return;
            }
            e.hp -= dmg;
            if (e.type == BOSS) {
                e.kb = dir * 70;
                if (e.hp <= 0) popFoe(e, p);
                else if (!e.angry && e.hp <= e.maxHp / 2) {
                    e.angry = true;
                    pop(e.x, e.y - 420, "生气啦！", Color.rgb(255, 138, 101), 46);
                }
                return;
            }
            e.kb = dir * (big ? 900 : 180);
            e.face = -dir;
            e.st = E_STUN; e.t = 0; e.stunDur = big ? 0.75f : 0.38f;
            if (big) e.vz = 420;
            if (e.hp <= 0) popFoe(e, p);
        }

        private void popFoe(Actor e, Actor p) {
            e.st = E_POP; e.t = 0; e.token = false;
            int pts = SCORE[e.type];
            score += pts; scorePulse = 1;
            if (p != null) p.energy = Math.min(100, p.energy + 15);
            if (e.type != CRATE) pop(e.x, e.y - e.z - 260, "+" + pts, Color.rgb(255, 213, 79), e.type == BOSS ? 70 : 46);
            if (e.type == CRATE) {
                dropItem(e.x, e.y, e.moveIdx == 1 ? ITEM_HAMMER : ITEM_FRUIT);
            } else if (e.type == BOSS) {
                phase = PH_DONE; doneT = 0;
                for (Actor o : foes) if (o != e && o.st != E_POP && o.type != CRATE) { o.st = E_POP; o.t = 0; }
                shots.clear();
                shake = 0.5f;
                sound(Sfx.CLEAR);
                return;
            } else {
                float r = random.nextFloat();
                if (r < (baby ? 0.3f : 0.14f)) dropItem(e.x, e.y, ITEM_FRUIT);
                else if (r < (baby ? 0.36f : 0.19f)) dropItem(e.x, e.y, ITEM_HAMMER);
            }
        }

        private void burst(Actor e) {
            float k = e.type == BOSS ? 2.2f : 1;
            float cy = e.y - e.z - 100 * k;
            int n = e.type == BOSS ? 40 : 14;
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = new Bit();
                double a = -Math.PI * random.nextFloat();
                float sp = (260 + random.nextFloat() * 420) * (e.type == BOSS ? 1.4f : 1);
                b.x = e.x; b.y = cy; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.6f + random.nextFloat() * 0.5f;
                b.kind = e.type == CRATE ? (i % 2 == 0 ? 0 : 1) : (i % 3 == 0 ? 2 : 1);
                b.color = b.kind == 2 ? Color.rgb(176, 190, 197) : e.type == CRATE ? Color.rgb(188, 143, 98)
                        : i % 2 == 0 ? Color.rgb(255, 213, 79) : Color.rgb(255, 241, 118);
                if (e.type == GOO && b.kind == 1 && i % 2 == 1) b.color = Color.rgb(178, 255, 89);
                b.size = 26 + random.nextFloat() * 16;
                b.vr = (random.nextFloat() - 0.5f) * 900;
                bits.add(b);
            }
            sound(e.type == CRATE ? Sfx.BOX : Sfx.POP);
        }

        private void dropItem(float x, float y, int type) {
            Item it = new Item();
            it.x = x; it.y = y; it.z = 40; it.vz = 520; it.type = type; it.fruit = random.nextInt(FRUITS.length);
            it.life = baby ? 25 : 12;
            items.add(it);
        }

        private void updateItems(float dt) {
            for (int i = items.size() - 1; i >= 0; i--) {
                Item it = items.get(i);
                it.t += dt; it.life -= dt;
                if (it.z > 0 || it.vz > 0) {
                    it.vz -= GRAV * dt; it.z += it.vz * dt;
                    if (it.z <= 0) {
                        it.z = 0;
                        if (it.vz < -300) { it.vz = -it.vz * 0.35f; it.z = 0.01f; } else it.vz = 0;
                        it.sq = 0.3f;
                    }
                }
                it.sq = Math.max(0, it.sq - dt * 1.5f);
                if (it.life <= 0) items.remove(i);
            }
        }

        private Actor makeFoe(int type) {
            Actor e = new Actor();
            e.type = type; e.id = nextId++;
            e.hp = e.maxHp = baby ? HP_BABY[type] : HP[type];
            e.st = E_MOVE; e.wave = true;
            e.cd = 0.8f + random.nextFloat();
            return e;
        }

        private Actor nearestPlayer(Actor e) {
            Actor bestP = null; float bd = 1e9f;
            for (Actor p : players) {
                if (p == null || p.st == P_GONE || p.st == P_DOWN) continue;
                float d = Math.abs(p.x - e.x) + Math.abs(p.y - e.y) * 2;
                if (d < bd) { bd = d; bestP = p; }
            }
            return bestP;
        }

        /** 同一时间只让一两个敌人上前出手，其他的在远一点的地方转悠，小朋友不会被围着打。 */
        private void assignTokens() {
            int max = twoPlayer ? (baby ? 2 : 3) : (baby ? 1 : 2);
            for (Actor e : foes) e.token = false;
            for (int n = 0; n < max; n++) {
                Actor pick = null; float bd = 1e9f;
                for (Actor e : foes) {
                    if (e.token || e.type == CRATE || e.type == BOSS || e.st == E_POP) continue;
                    Actor p = nearestPlayer(e);
                    if (p == null) continue;
                    float d = Math.abs(p.x - e.x) + Math.abs(p.y - e.y);
                    if (d < bd) { bd = d; pick = e; }
                }
                if (pick == null) break;
                pick.token = true;
            }
        }

        private void updateFoe(Actor e, float dt) {
            e.t += dt;
            e.flash = Math.max(0, e.flash - dt);
            spring(e, dt);
            e.x += e.kb * dt;
            e.kb *= (float) Math.exp(-dt * (e.st == E_POP ? 3 : 5));   // 被打飞后缓缓滑停
            physicsZ(e, dt);
            if (e.type == CRATE || e.st == E_POP) return;
            float spd = SPEED[e.type] * (baby ? 0.6f : 1) * (1 + stage * 0.06f);
            float tvx = 0, tvy = 0;
            Actor p = nearestPlayer(e);
            switch (e.st) {
                case E_STUN:
                    if (e.t >= e.stunDur && e.z == 0) { e.st = E_MOVE; e.t = 0; e.cd = Math.max(e.cd, 0.6f); }
                    break;
                case E_MOVE: {
                    e.cd -= dt;
                    if (p == null) break;
                    int side = e.x < p.x ? -1 : 1;
                    float reach = REACH[e.type];
                    float gx = p.x + side * (e.token ? reach * 0.8f : 330 + (e.id % 3) * 45);
                    float gy = e.token ? p.y : Math.max(FT, Math.min(FB, p.y + (e.id % 2 == 0 ? -80 : 80)));
                    float dx = gx - e.x, dy = gy - e.y;
                    tvx = Math.max(-spd, Math.min(spd, dx * 3));
                    tvy = Math.max(-spd * 0.7f, Math.min(spd * 0.7f, dy * 3));
                    if (e.type == GOO) {   // 果冻一蹦一蹦地走
                        e.hopT += dt;
                        if (e.z == 0 && e.hopT > 0.55f && (Math.abs(dx) > 10 || Math.abs(dy) > 10)) { e.vz = 480; e.hopT = 0; e.sqV += 3; }
                        if (e.z == 0) { tvx = 0; tvy = 0; } else { tvx *= 1.6f; tvy *= 1.6f; }
                    }
                    e.face = p.x > e.x ? 1 : -1;
                    if (e.token && e.cd <= 0 && e.z == 0 && Math.abs(p.x - e.x) < reach + 25 && Math.abs(p.y - e.y) < 30) {
                        e.st = E_WIND; e.t = 0;
                    }
                    break;
                }
                case E_WIND:
                    if (e.t >= WIND[e.type] * (baby ? 1.6f : 1)) {
                        e.st = E_STRIKE; e.t = 0; e.hitDone = false;
                        if (e.type == ZIPPY) e.vx = e.face * 650;
                        if (e.type == GOO) { e.vz = 380; e.vx = e.face * 380; }
                        if (e.type == BIG) e.sqV -= 3;
                    }
                    break;
                case E_STRIKE:
                    if (!e.hitDone && e.t >= 0.05f) {
                        e.hitDone = true;
                        if (e.type == BIG) { ring(e.x + e.face * 90, e.y, 90, Color.argb(200, 255, 255, 255)); shake = Math.max(shake, 0.1f); }
                        for (Actor q : players) {
                            if (q == null) continue;
                            float dx = (q.x - e.x) * e.face;
                            if (dx > -20 && dx < REACH[e.type] + 40 && Math.abs(q.y - e.y) < 42 && q.z < 50) hurtPlayer(q, e.face);
                        }
                    }
                    if (e.type == ZIPPY || e.type == GOO) { tvx = e.vx; }
                    e.vx *= (float) Math.exp(-dt * 4);
                    if (e.t >= 0.28f) { e.st = E_RECOVER; e.t = 0; }
                    break;
                case E_RECOVER:
                    if (e.t >= 0.5f) { e.st = E_MOVE; e.t = 0; e.cd = (baby ? 2.6f : 1.4f) + random.nextFloat() * 0.9f; }
                    break;
            }
            if (e.st != E_STRIKE) e.vx += (tvx - e.vx) * Math.min(1, dt * 6);
            e.vy += (tvy - e.vy) * Math.min(1, dt * 6);
            e.x += e.vx * dt; e.y += e.vy * dt;
            e.y = Math.max(FT, Math.min(FB, e.y));
            if (!e.entered && e.x > cam + 40 && e.x < cam + W - 40) e.entered = true;
            if (e.entered) e.x = Math.max(cam + 30, Math.min(cam + W - 30, e.x));
        }

        private void hurtPlayer(Actor p, int dir) {
            if (p.invuln > 0 || p.st == P_DOWN || p.st == P_GONE || p.st == P_SPIN) return;
            p.hp--;
            p.flash = 0.2f;
            p.kb = dir * 320;
            p.sqV += 4;
            p.jumpAtk = false;
            shake = Math.max(shake, 0.18f);
            sound(Sfx.HURT);
            if (p.hp <= 0) {
                p.hp = 0; p.st = P_DOWN; p.t = 0; p.invuln = 99;
                pop(p.x, p.y - 230, "哎呀，晕乎乎～", Color.rgb(255, 205, 210), 40);
            } else {
                p.st = P_HURT; p.t = 0; p.hurtT = 0.35f;
                p.invuln = baby ? 1.6f : 1.1f;
            }
        }

        // ---- 大机器人 ----

        private void startBoss() {
            phase = PH_BOSS;
            Actor b = makeFoe(BOSS);
            int hp = BOSS_HP[stage];
            if (baby) hp = hp / 2;
            if (twoPlayer) hp = hp * 7 / 5;
            b.hp = b.maxHp = hp;
            b.x = cam + W - 330; b.y = (FT + FB) / 2; b.z = 760; b.face = -1;
            b.st = B_ENTER; b.wave = true; b.entered = true;
            bossShownHp = 0;
            boss = b;
            foes.add(b);
            banner = BOSS_NAME[stage] + " 来啦！";
            bossBannerT = 0;
            sound(Sfx.BOSS);
            if (music != null) music.setSpeed(1.06f);
        }

        private void updateBoss(Actor b, float dt) {
            b.t += dt;
            b.flash = Math.max(0, b.flash - dt);
            spring(b, dt);
            b.x += b.kb * dt; b.kb *= (float) Math.exp(-dt * 6);
            if (b.st == E_POP) return;
            float spdMul = (b.angry ? 1.25f : 1f) * (baby ? 0.7f : 1f) * (1 + stage * 0.05f);
            Actor p = nearestPlayer(b);
            switch (b.st) {
                case B_ENTER:
                    b.vz -= GRAV * dt; b.z += b.vz * dt;
                    if (b.z <= 0) {
                        b.z = 0; b.vz = 0; b.sqV += 6; shake = 0.4f; sound(Sfx.SLAM);
                        ring(b.x, b.y, 260, Color.argb(220, 255, 255, 255));
                        b.st = B_IDLE; b.t = 0;
                    }
                    break;
                case B_IDLE: {
                    if (p != null) {
                        int side = b.x < p.x ? -1 : 1;
                        float gx = p.x + side * 280, gy = p.y;
                        float sp = 120 * spdMul;
                        float tvx = Math.max(-sp, Math.min(sp, (gx - b.x) * 2)), tvy = Math.max(-sp * 0.6f, Math.min(sp * 0.6f, (gy - b.y) * 2));
                        b.vx += (tvx - b.vx) * Math.min(1, dt * 4); b.vy += (tvy - b.vy) * Math.min(1, dt * 4);
                        b.face = p.x > b.x ? 1 : -1;
                    }
                    b.x += b.vx * dt; b.y += b.vy * dt;
                    float idle = (baby ? 2.4f : 1.5f) / spdMul;
                    if (b.t >= idle && p != null) {
                        int[] moves = BOSS_MOVES[stage];
                        int m = moves[(b.moveIdx++ + (random.nextFloat() < 0.3f ? 1 : 0)) % moves.length];
                        b.vx = b.vy = 0; b.t = 0;
                        if (m == 0) { b.st = B_CTELE; b.y = b.y; }
                        else if (m == 1) { b.st = B_SUP; b.ax = b.x; b.ay = b.y; b.bx = p.x; b.by = p.y; sound(Sfx.JUMP); }
                        else { b.st = B_THROW; b.shots = 0; b.shotT = 0.35f; }
                    }
                    break;
                }
                case B_CTELE:   // 蹲下蓄力（会抖），地上亮出要冲的那一条线
                    if (p != null && b.t < 0.35f) {
                        b.y += (p.y - b.y) * Math.min(1, dt * 5);
                        b.face = p.x > b.x ? 1 : -1;
                    }
                    if (b.t >= (baby ? 1.2f : 0.85f) / spdMul) {
                        b.ax = b.x; b.ay = b.y;
                        b.bx = b.face > 0 ? cam + W - 170 : cam + 170;
                        b.st = B_CHARGE; b.t = 0; b.hitDone = false;
                        sound(Sfx.WOOSH);
                    }
                    break;
                case B_CHARGE: {
                    float dur = 1.0f / spdMul;
                    float u = Math.min(1, b.t / dur);
                    b.x = b.ax + (b.bx - b.ax) * easeInOutCubic(u);
                    for (Actor q : players) {
                        if (q != null && Math.abs(q.x - b.x) < 115 && Math.abs(q.y - b.y) < 55 && q.z < 70) hurtPlayer(q, b.face);
                    }
                    if (u >= 1) { b.st = B_REST; b.t = 0; b.restDur = baby ? 1.8f : 1.2f; b.sqV += 4; shake = 0.15f; sound(Sfx.SLAM); }
                    break;
                }
                case B_SUP: {   // 跳起来，在空中慢慢移到小朋友头顶（地上有影子提示）
                    float u = Math.min(1, b.t / 0.95f);
                    if (p != null && b.t < 0.6f) { b.bx = p.x; b.by = p.y; }
                    b.z = 430 * easeOutCubic(Math.min(1, b.t / 0.5f));
                    float m = easeInOutCubic(u);
                    b.x = b.ax + (b.bx - b.ax) * m; b.y = b.ay + (b.by - b.ay) * m;
                    float hang = baby ? 0.5f : 0.2f;
                    if (b.t >= 0.95f + hang) { b.st = B_SDOWN; b.t = 0; }
                    break;
                }
                case B_SDOWN: {
                    float u = Math.min(1, b.t / 0.28f);
                    b.z = 430 * (1 - easeInCubic(u));
                    if (u >= 1) {
                        b.z = 0; b.sqV += 7; shake = 0.4f; sound(Sfx.SLAM);
                        ring(b.x, b.y, 250, Color.argb(220, 255, 255, 255));
                        for (Actor q : players) {
                            if (q == null) continue;
                            float ex = (q.x - b.x) / 240f, ey = (q.y - b.y) / 95f;
                            if (ex * ex + ey * ey < 1 && q.z < 40) hurtPlayer(q, q.x >= b.x ? 1 : -1);
                        }
                        b.st = B_REST; b.t = 0; b.restDur = baby ? 1.6f : 1.0f;
                    }
                    break;
                }
                case B_THROW: {
                    int count = baby ? 2 : stage == 3 ? 4 : 3;
                    b.shotT -= dt;
                    if (b.shots < count && b.shotT <= 0 && p != null) {
                        Shot s = new Shot();
                        s.x0 = b.x + b.face * 60; s.y0 = b.y;
                        s.x1 = p.x + (random.nextFloat() - 0.5f) * 120; s.y1 = Math.max(FT, Math.min(FB, p.y + (random.nextFloat() - 0.5f) * 60));
                        s.dur = baby ? 1.5f : 1.1f;
                        shots.add(s);
                        b.shots++; b.shotT = 0.42f; b.sqV -= 2;
                        b.face = p.x > b.x ? 1 : -1;
                        sound(Sfx.TOSS);
                    }
                    if (b.shots >= count && b.shotT <= -0.4f) { b.st = B_IDLE; b.t = 0; }
                    break;
                }
                case B_REST:   // 冲完 / 砸完喘口气：这时候最好打
                    if (b.t >= b.restDur) { b.st = B_IDLE; b.t = 0; }
                    break;
            }
            b.y = Math.max(FT, Math.min(FB, b.y));
            b.x = Math.max(cam + 120, Math.min(cam + W - 120, b.x));
        }

        private void updateShots(float dt) {
            for (int i = shots.size() - 1; i >= 0; i--) {
                Shot s = shots.get(i);
                s.t += dt;
                if (s.t >= s.dur) {
                    shots.remove(i);
                    ring(s.x1, s.y1, 80, stage == 1 ? Color.argb(220, 178, 255, 89) : Color.argb(220, 255, 255, 255));
                    sparkle(s.x1, s.y1 - 20, 6, stage == 1 ? Color.rgb(178, 255, 89) : Color.rgb(207, 216, 220));
                    for (Actor q : players) {
                        if (q == null) continue;
                        float ex = (q.x - s.x1) / 80f, ey = (q.y - s.y1) / 40f;
                        if (ex * ex + ey * ey < 1 && q.z < 50) hurtPlayer(q, q.x >= s.x1 ? 1 : -1);
                    }
                }
            }
        }

        private void updateCamera(float dt) {
            float sum = 0, mn = 1e9f; int n = 0;
            for (Actor p : players) {
                if (p == null || p.st == P_GONE) continue;
                sum += p.x; n++; mn = Math.min(mn, p.x);
            }
            if (n == 0) return;
            float target = Math.min(sum / n - 700, mn - 80);
            target = Math.min(target, LOCK[Math.min(3, wave)]);
            if (phase != PH_WALK) target = cam;
            if (target > cam) cam += (target - cam) * Math.min(1, dt * 4);   // 镜头只往前，缓缓跟上
        }

        private void updateFlow(float dt) {
            if (phase == PH_WALK && cam >= LOCK[wave] - 3) {
                if (wave < 3) startWave(); else startBoss();
            }
            if (phase == PH_FIGHT) {
                spawnT -= dt;
                int alive = 0;
                for (Actor e : foes) if (e.wave && e.st != E_POP) alive++;
                int maxOn = (twoPlayer ? 4 : 3) - (baby ? 1 : 0);
                if (!queue.isEmpty() && spawnT <= 0 && alive < maxOn) {
                    Actor e = makeFoe(queue.remove(0));
                    boolean left = (e.id % 2 == 0) && cam > 100;
                    e.x = left ? cam - 90 : cam + W + 90;
                    e.y = FT + 30 + random.nextFloat() * (FB - FT - 60);
                    foes.add(e);
                    spawnT = baby ? 1.4f : 0.9f;
                    alive++;
                }
                if (queue.isEmpty() && alive == 0) {
                    wave++;
                    phase = PH_WALK; goT = 0;
                    sound(Sfx.GO);
                }
            }
            if (phase == PH_DONE) {
                doneT += dt;
                if (doneT > 0.4f && doneT - dt <= 0.4f) for (int i = 0; i < 30; i++) confetti(cam + random.nextFloat() * W, -20);
                if (doneT > 2.2f) stageClear();
            }
            // 全部小伙伴都没命了
            boolean anyAlive = false;
            for (Actor p : players) if (p != null && !(p.st == P_GONE && p.out)) anyAlive = true;
            if (!anyAlive) {
                overT += dt;
                if (overT > 0.8f) { overT = 0; gameOver(); }
            } else overT = 0;
        }

        private void startWave() {
            phase = PH_FIGHT;
            queue.clear();
            int[] list = WAVES[stage][wave];
            int n = list.length;
            if (baby && n > 2) n--;
            for (int i = 0; i < n; i++) queue.add(list[i]);
            if (twoPlayer) queue.add(WALKER);
            spawnT = 0.3f;
            goT = 9;
        }

        // ------------------------------------------------------------ 特效

        private void sparkle(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = new Bit();
                double a = Math.PI * 2 * random.nextFloat();
                float sp = 150 + random.nextFloat() * 300;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 150;
                b.max = b.life = 0.35f + random.nextFloat() * 0.3f; b.color = color; b.kind = i % 2; b.size = 14 + random.nextFloat() * 10;
                bits.add(b);
            }
        }

        private void dust(float x, float y) {
            for (int i = 0; i < 5 && bits.size() < 260; i++) {
                Bit b = new Bit();
                b.x = x + (random.nextFloat() - 0.5f) * 60; b.y = y;
                b.vx = (random.nextFloat() - 0.5f) * 220; b.vy = -60 - random.nextFloat() * 80;
                b.max = b.life = 0.3f + random.nextFloat() * 0.2f; b.color = Color.argb(160, 255, 255, 255); b.size = 10;
                bits.add(b);
            }
        }

        private void confetti(float x, float y) {
            if (bits.size() >= 260) return;
            Bit b = new Bit();
            b.x = x; b.y = y; b.vx = (random.nextFloat() - 0.5f) * 200; b.vy = 100 + random.nextFloat() * 200;
            b.max = b.life = 2.5f + random.nextFloat(); b.kind = 3; b.size = 12;
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(240, 98, 146), Color.rgb(129, 212, 250), Color.rgb(178, 255, 89)};
            b.color = cols[random.nextInt(cols.length)];
            b.vr = (random.nextFloat() - 0.5f) * 600;
            bits.add(b);
        }

        private void ring(float x, float y, float r, int color) {
            Ring g = new Ring(); g.x = x; g.y = y; g.r = r; g.color = color; g.life = 0.45f; rings.add(g);
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.0f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }
        private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private float WX(float wx) { return ox + (wx - cam) * s; }

        /** 被打中时把颜色往白色混一点。 */
        private int col(int c) {
            if (flashMix <= 0) return c;
            int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
            return Color.argb(Color.alpha(c), (int) (r + (255 - r) * flashMix), (int) (g + (255 - g) * flashMix), (int) (b + (255 - b) * flashMix));
        }

        private void fill(int c) { paint.setColor(col(c)); }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 26 * shake : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 26 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2 + shy;
            int st = state == TITLE ? sel / 2 : stage;
            if (state == TITLE) cam = time * 60 % 4000;   // 开始画面：背景慢慢卷动
            drawBg(c, w, h, st);
            if (state != TITLE) drawWorld(c);
            drawFx(c);
            if (state != TITLE) drawHud(c, w, h);
            if (state == PLAY) drawBanners(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawWorld(Canvas c) {
            // 地上的影子、冲击波、落点提示
            for (Ring g : rings) {
                float u = g.age / g.life, r = g.r * easeOutCubic(u);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(10 * s * (1 - u));
                paint.setColor((g.color & 0x00FFFFFF) | ((int) (Color.alpha(g.color) * (1 - u)) << 24));
                rect.set(WX(g.x - r), Y(g.y - r * 0.38f), WX(g.x + r), Y(g.y + r * 0.38f));
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            for (Shot sh : shots) {   // 落点：一圈越来越亮的提示
                float u = clamp01(sh.t / sh.dur);
                paint.setColor(Color.argb((int) (60 + 120 * u), 255, 82, 82));
                float r = 80 * (0.5f + 0.5f * easeOutCubic(u));
                rect.set(WX(sh.x1 - r), Y(sh.y1 - r * 0.45f), WX(sh.x1 + r), Y(sh.y1 + r * 0.45f));
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5 * s);
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            if (boss != null && boss.st == B_CTELE) {   // 冲撞前：那一条地面亮起来
                float u = clamp01(boss.t / 0.85f);
                paint.setColor(Color.argb((int) (40 + 60 * Math.abs(Math.sin(time * 10)) * u), 255, 82, 82));
                float x0 = boss.face > 0 ? boss.x : cam + 120, x1 = boss.face > 0 ? cam + W - 120 : boss.x;
                rect.set(WX(x0), Y(boss.y - 45), WX(x1), Y(boss.y + 45));
                c.drawRoundRect(rect, 45 * s, 45 * s, paint);
            }
            if (boss != null && (boss.st == B_SUP || boss.st == B_SDOWN)) {   // 要砸下来的地方：红圈慢慢变大
                float u = boss.st == B_SUP ? easeOutCubic(clamp01(boss.t / 0.95f)) : 1;
                paint.setColor(Color.argb((int) (50 + 70 * u), 255, 82, 82));
                rect.set(WX(boss.x - 240 * u), Y(boss.y - 95 * u), WX(boss.x + 240 * u), Y(boss.y + 95 * u));
                c.drawOval(rect, paint);
            }
            for (Item it : items) drawItem(c, it);
            drawList.clear();
            for (Actor p : players) if (p != null && p.st != P_GONE) drawList.add(p);
            drawList.addAll(foes);
            // 插入排序：脚越靠下（越近）越后画
            for (int i = 1; i < drawList.size(); i++) {
                Actor a = drawList.get(i); int j = i - 1;
                while (j >= 0 && drawList.get(j).y > a.y) { drawList.set(j + 1, drawList.get(j)); j--; }
                drawList.set(j + 1, a);
            }
            for (Actor a : drawList) shadow(c, a);
            for (Actor a : drawList) {
                if (a.player) drawPlayer(c, a); else drawFoe(c, a);
            }
            for (Shot sh : shots) drawShot(c, sh);
            if (phase == PH_WALK && wave > 0) drawGo(c);
        }

        private float depthK(float y) { return 0.9f + 0.16f * (y - FT) / (FB - FT); }

        private void shadow(Canvas c, Actor a) {
            float big = a.type == BOSS && !a.player ? 2.0f : a.type == BIG && !a.player ? 1.4f : 1;
            float k = depthK(a.y) * big * Math.max(0.4f, 1 - a.z / 900);
            paint.setColor(Color.argb(a.type == BOSS && a.z > 50 ? 110 : 70, 0, 0, 0));
            rect.set(WX(a.x - 55 * k), Y(a.y - 13 * k), WX(a.x + 55 * k), Y(a.y + 13 * k));
            c.drawOval(rect, paint);
        }

        // ---- 玩家：小清洁员 ----

        private float weaponAngle(Actor p) {
            if (p.st == P_SPIN) return p.t * 1500;
            if (p.jumpAtk) return -100 + 400 * easeOutCubic(clamp01(p.jaT / 0.35f));
            if (p.st == P_ATTACK) {
                float u = clamp01(p.t / ATK_DUR[p.step]);
                if (p.step == 1) {   // 反手往上挥
                    if (u < 0.25f) return lerp(40, 85, easeOutCubic(u / 0.25f));
                    if (u < 0.5f) return lerp(85, -70, easeInCubic((u - 0.25f) / 0.25f));
                    return lerp(-70, 40, easeOutCubic((u - 0.5f) / 0.5f));
                }
                float top = p.step == 2 ? -150 : -110, bottom = p.step == 2 ? 85 : 70;
                if (u < 0.25f) return lerp(40, top, easeOutCubic(u / 0.25f));
                if (u < 0.5f) return lerp(top, bottom, easeInCubic((u - 0.25f) / 0.25f));
                return lerp(bottom, 40, easeOutCubic((u - 0.5f) / 0.5f));
            }
            return 40 + (float) Math.sin(time * 3 + p.who) * 4;
        }

        private void drawPlayer(Canvas c, Actor p) {
            if (p.invuln > 0 && p.st != P_DOWN && ((int) (p.invuln * 10)) % 2 == 0) return;   // 无敌时一闪一闪
            flashMix = p.flash > 0 ? p.flash / 0.2f * 0.8f : 0;
            float k = depthK(p.y);
            c.save();
            c.translate(WX(p.x), Y(p.y - p.z));
            float sx = 1 + p.sq, sy = 1 - p.sq;
            c.scale(s * k * sx, s * k * sy);
            int face = p.face;
            if (p.st == P_SPIN) face = ((int) (p.t * 16)) % 2 == 0 ? 1 : -1;
            c.scale(face, 1);
            int suit = p.who == 0 ? Color.rgb(255, 152, 0) : Color.rgb(38, 198, 218);
            int cap = p.who == 0 ? Color.rgb(229, 57, 53) : Color.rgb(57, 73, 171);
            boolean down = p.st == P_DOWN;
            if (down) c.translate(0, 40);
            boolean moving = Math.abs(p.vx) + Math.abs(p.vy) > 40 && p.z == 0;
            float sw = moving ? (float) Math.sin(p.walkPh) * 16 : 0;
            // 腿
            fill(Color.rgb(93, 64, 55));
            if (p.z > 0) {
                rect.set(-24, -58, -6, -20); c.drawRoundRect(rect, 8, 8, paint);
                rect.set(6, -62, 24, -26); c.drawRoundRect(rect, 8, 8, paint);
            } else if (!down) {
                rect.set(-22 + sw, -50, -6 + sw, 0); c.drawRoundRect(rect, 8, 8, paint);
                rect.set(6 - sw, -50, 22 - sw, 0); c.drawRoundRect(rect, 8, 8, paint);
                fill(Color.rgb(66, 66, 66));
                rect.set(-26 + sw, -10, 0 + sw, 2); c.drawRoundRect(rect, 6, 6, paint);
                rect.set(2 - sw, -10, 28 - sw, 2); c.drawRoundRect(rect, 6, 6, paint);
            } else {
                rect.set(-40, -18, 30, 0); c.drawRoundRect(rect, 9, 9, paint);
            }
            // 身体
            float lean = p.st == P_ATTACK && p.step == 2 ? 8 : 0;
            c.save();
            c.rotate(lean, 0, -50);
            fill(suit);
            rect.set(-32, -122, 32, -44); c.drawRoundRect(rect, 22, 22, paint);
            fill(Color.WHITE);   // 小围裙
            rect.set(-18, -100, 18, -48); c.drawRoundRect(rect, 8, 8, paint);
            fill(suit);
            c.drawCircle(0, -86, 5, paint);
            // 头
            fill(Color.rgb(255, 224, 189));
            c.drawCircle(4, -160, 38, paint);
            fill(cap);
            rect.set(-34, -200, 42, -150); c.drawArc(rect, 180, 180, true, paint);
            rect.set(26, -168, 66, -158); c.drawRoundRect(rect, 5, 5, paint);
            fill(Color.WHITE);
            c.drawCircle(4, -196, 6, paint);
            // 脸
            if (down || p.st == P_HURT) {
                paint.setColor(Color.rgb(33, 33, 33)); paint.setStrokeWidth(4);
                if (down) {
                    c.drawLine(14, -164, 26, -152, paint); c.drawLine(26, -164, 14, -152, paint);
                } else {
                    c.drawLine(14, -166, 24, -160, paint); c.drawLine(14, -154, 24, -160, paint);
                }
                fill(Color.rgb(121, 85, 72));
                c.drawCircle(22, -138, 5, paint);
            } else {
                fill(Color.rgb(33, 33, 33));
                c.drawCircle(20, -160, 5.5f, paint);
                fill(Color.WHITE);
                c.drawCircle(22, -162, 1.8f, paint);
                fill(Color.rgb(255, 171, 145));
                c.drawCircle(30, -144, 6, paint);
                paint.setColor(Color.rgb(121, 85, 72)); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3.5f);
                rect.set(12, -150, 30, -136); c.drawArc(rect, 20, 140, false, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
            // 手臂 + 枕头 / 锤子
            if (!down) {
                float ang = weaponAngle(p);
                c.save();
                c.translate(6, -104);
                c.rotate(ang);
                fill(Color.rgb(255, 224, 189));
                rect.set(0, -8, 46, 8); c.drawRoundRect(rect, 8, 8, paint);
                if (p.weaponT > 0) drawToyHammer(c, 46, 0);
                else drawPillow(c, 46, 0);
                c.restore();
            }
            c.restore();
            if (p.st == P_SPIN) {   // 旋风圈
                float u = clamp01(p.t / 0.6f);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8 * s);
                paint.setColor(Color.argb((int) (200 * (1 - u)), 179, 229, 252));
                float r = 150 * easeOutCubic(u);
                rect.set(WX(p.x - r), Y(p.y - p.z - 90 - r * 0.5f), WX(p.x + r), Y(p.y - p.z - 90 + r * 0.5f));
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            if (p.st == P_DOWN) dizzyStars(c, p.x, p.y - 150, 1);
            flashMix = 0;
            // 头顶的 1P / 2P 小标
            if (twoPlayer) {
                text.setTextSize(26 * s);
                text.setColor(p.who == 0 ? Color.rgb(255, 183, 77) : Color.rgb(128, 222, 234));
                c.drawText(p.who == 0 ? "1P" : "2P", WX(p.x), Y(p.y - p.z - 222 * k), text);
            }
        }

        private void drawPillow(Canvas c, float x, float y) {
            fill(Color.rgb(248, 187, 208));
            rect.set(x - 4, y - 30, x + 62, y + 30); c.drawRoundRect(rect, 22, 22, paint);
            fill(Color.rgb(252, 228, 236));
            rect.set(x + 6, y - 22, x + 30, y - 6); c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(col(Color.rgb(236, 64, 122))); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f);
            rect.set(x + 2, y - 25, x + 56, y + 25); c.drawRoundRect(rect, 18, 18, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawToyHammer(Canvas c, float x, float y) {
            fill(Color.rgb(255, 202, 40));
            rect.set(x - 4, y - 7, x + 90, y + 7); c.drawRoundRect(rect, 7, 7, paint);
            fill(Color.rgb(229, 57, 53));
            rect.set(x + 70, y - 48, x + 128, y + 48); c.drawRoundRect(rect, 20, 20, paint);
            fill(Color.rgb(255, 205, 210));
            rect.set(x + 66, y - 52, x + 132, y - 36); c.drawRoundRect(rect, 8, 8, paint);
            rect.set(x + 66, y + 36, x + 132, y + 52); c.drawRoundRect(rect, 8, 8, paint);
            fill(Color.argb(140, 255, 255, 255));
            rect.set(x + 80, y - 30, x + 90, y + 24); c.drawRoundRect(rect, 5, 5, paint);
        }

        private void dizzyStars(Canvas c, float x, float y, float k) {
            text.setTextSize(30 * s * k);
            text.setColor(Color.rgb(255, 235, 59));
            for (int i = 0; i < 3; i++) {
                double a = time * 6 + i * Math.PI * 2 / 3;
                c.drawText("★", WX(x + (float) Math.cos(a) * 46 * k), Y(y + (float) Math.sin(a) * 12 * k) + 10 * s, text);
            }
        }

        // ---- 敌人 ----

        private void drawFoe(Canvas c, Actor e) {
            flashMix = e.flash > 0 ? Math.min(1, e.flash / 0.16f) * 0.85f : 0;
            float k = depthK(e.y);
            float popK = 1;
            if (e.st == E_POP) {
                popK = e.t < 0.12f ? 1 + 0.25f * easeOutCubic(e.t / 0.12f) : 1.25f * (1 - easeInCubic(clamp01((e.t - 0.12f) / 0.18f)));
                flashMix = Math.max(flashMix, clamp01(e.t / 0.2f) * 0.7f);
            }
            float big = e.type == BOSS ? 2.1f : 1;
            float sx = 1 + e.sq, sy = 1 - e.sq;
            if (e.type == BOSS && e.st == B_CTELE) {   // 蓄力：压低身子 + 抖
                float u = easeOutCubic(clamp01(e.t / 0.4f));
                sx += 0.12f * u; sy -= 0.12f * u;
            }
            if (e.type != BOSS && e.st == E_WIND) { float u = easeOutCubic(clamp01(e.t / 0.3f)); sx -= 0.06f * u; sy += 0.08f * u; }
            float jitter = e.type == BOSS && e.st == B_CTELE ? (random.nextFloat() - 0.5f) * 6 : 0;
            c.save();
            c.translate(WX(e.x) + jitter * s, Y(e.y - e.z));
            c.scale(s * k * sx * popK * big, s * k * sy * popK * big);
            c.scale(e.face, 1);
            switch (e.type) {
                case WALKER: drawWalker(c, e); break;
                case ZIPPY: drawZippy(c, e); break;
                case BIG: drawBigBot(c, e); break;
                case GOO: drawGoo(c, e, Color.rgb(129, 199, 132), Color.rgb(165, 214, 167)); break;
                case CRATE: drawCrate(c); break;
                case BOSS: drawBoss(c, e); break;
            }
            c.restore();
            flashMix = 0;
            float headY = e.type == BOSS ? 330 : e.type == BIG ? 200 : e.type == ZIPPY ? 120 : e.type == CRATE ? 100 : 170;
            if ((e.type != BOSS && e.st == E_WIND) || (e.type == BOSS && (e.st == B_CTELE || (e.st == B_THROW && e.shots == 0)))) {   // 头上的「！」提示
                float a = easeOutBack(clamp01(e.t / 0.22f));
                text.setTextSize(56 * s * a * k);
                text.setColor(Color.rgb(255, 82, 82));
                c.drawText("！", WX(e.x), Y(e.y - e.z - headY * k - 20), text);
            }
            if ((e.type == BOSS && e.st == B_REST) || (e.type != BOSS && e.st == E_STUN && e.stunDur > 0.5f && e.st != E_POP))
                dizzyStars(c, e.x, e.y - e.z - headY * k + 10, e.type == BOSS ? 1.8f : 1);
        }

        private void drawEye(Canvas c, float x, float y, float r, int iris) {
            fill(Color.WHITE); c.drawCircle(x, y, r, paint);
            fill(iris); c.drawCircle(x + r * 0.25f, y + r * 0.1f, r * 0.55f, paint);
            fill(Color.WHITE); c.drawCircle(x + r * 0.4f, y - r * 0.15f, r * 0.2f, paint);
        }

        private void drawWalker(Canvas c, Actor e) {
            boolean walk = Math.abs(e.vx) + Math.abs(e.vy) > 20 && e.z == 0;
            float sw = walk ? (float) Math.sin(time * 12 + e.id) * 10 : 0;
            fill(Color.rgb(84, 110, 122));
            rect.set(-26 + sw, -40, -8 + sw, 0); c.drawRoundRect(rect, 6, 6, paint);
            rect.set(8 - sw, -40, 26 - sw, 0); c.drawRoundRect(rect, 6, 6, paint);
            fill(Color.rgb(120, 144, 156));
            rect.set(-38, -110, 38, -36); c.drawRoundRect(rect, 14, 14, paint);
            fill(Color.rgb(255, 202, 40));
            c.drawCircle(0, -74, 9, paint);
            fill(Color.rgb(144, 164, 174));
            rect.set(-32, -162, 32, -112); c.drawRoundRect(rect, 12, 12, paint);
            fill(Color.rgb(38, 50, 56));
            rect.set(-6, -152, 30, -126); c.drawRoundRect(rect, 10, 10, paint);
            fill(Color.rgb(77, 208, 225));
            float blink = ((int) (time * 2 + e.id)) % 5 == 0 ? 0.3f : 1;
            rect.set(4, -146 + 6 * (1 - blink), 24, -132 - 6 * (1 - blink)); c.drawRoundRect(rect, 5, 5, paint);
            fill(Color.rgb(96, 125, 139));
            c.drawRect(-2, -182, 2, -162, paint);
            fill(((int) (time * 3 + e.id)) % 2 == 0 ? Color.rgb(255, 112, 67) : Color.rgb(255, 171, 145));
            c.drawCircle(0, -186, 8, paint);
            // 手臂：蓄力时往后举，出手时往前伸
            float arm = 0;
            if (e.st == E_WIND) arm = -70 * easeOutCubic(clamp01(e.t / 0.3f));
            else if (e.st == E_STRIKE) arm = lerp(-70, 20, easeOutCubic(clamp01(e.t / 0.1f)));
            c.save(); c.translate(20, -98); c.rotate(arm);
            fill(Color.rgb(96, 125, 139));
            rect.set(0, -8, 52, 8); c.drawRoundRect(rect, 8, 8, paint);
            fill(Color.rgb(255, 138, 101));
            c.drawCircle(56, 0, 13, paint);
            c.restore();
        }

        private void drawZippy(Canvas c, Actor e) {
            fill(Color.rgb(66, 66, 66));
            c.drawCircle(0, -22, 22, paint);
            fill(Color.rgb(158, 158, 158));
            float a = e.x / 22f;
            c.drawCircle((float) Math.cos(a) * 12, -22 + (float) Math.sin(a) * 12, 5, paint);
            fill(Color.rgb(255, 202, 40));
            c.drawCircle(0, -78, 40, paint);
            fill(Color.rgb(255, 160, 0));
            rect.set(-40, -82, 40, -62); c.drawArc(rect, 0, 180, true, paint);
            drawEye(c, 10, -86, 17, Color.rgb(33, 33, 33));
            // 头上的小螺旋桨
            fill(Color.rgb(120, 144, 156));
            c.drawRect(-2, -132, 2, -116, paint);
            float pw = 30 * (float) Math.abs(Math.cos(time * 20 + e.id));
            fill(Color.rgb(239, 83, 80));
            rect.set(-pw, -138, pw, -130); c.drawRoundRect(rect, 4, 4, paint);
        }

        private void drawBigBot(Canvas c, Actor e) {
            boolean walk = Math.abs(e.vx) + Math.abs(e.vy) > 20 && e.z == 0;
            float sw = walk ? (float) Math.sin(time * 8 + e.id) * 10 : 0;
            fill(Color.rgb(81, 45, 168));
            rect.set(-44 + sw, -50, -14 + sw, 0); c.drawRoundRect(rect, 8, 8, paint);
            rect.set(14 - sw, -50, 44 - sw, 0); c.drawRoundRect(rect, 8, 8, paint);
            fill(Color.rgb(126, 87, 194));
            rect.set(-64, -170, 64, -44); c.drawRoundRect(rect, 26, 26, paint);
            fill(Color.rgb(179, 157, 219));
            rect.set(-40, -140, 40, -80); c.drawRoundRect(rect, 14, 14, paint);
            drawEye(c, -6, -112, 13, Color.rgb(49, 27, 146));
            drawEye(c, 26, -112, 13, Color.rgb(49, 27, 146));
            fill(Color.rgb(81, 45, 168));
            rect.set(0, -92, 28, -86); c.drawRoundRect(rect, 3, 3, paint);
            float arm = 0;
            if (e.st == E_WIND) arm = -110 * easeOutCubic(clamp01(e.t / 0.5f));
            else if (e.st == E_STRIKE) arm = lerp(-110, 50, easeInCubic(clamp01(e.t / 0.1f)));
            c.save(); c.translate(40, -130); c.rotate(arm);
            fill(Color.rgb(94, 53, 177));
            rect.set(0, -12, 60, 12); c.drawRoundRect(rect, 12, 12, paint);
            fill(Color.rgb(255, 213, 79));
            c.drawCircle(76, 0, 26, paint);
            c.restore();
            fill(Color.rgb(255, 213, 79));
            c.drawCircle(-58, -128, 20, paint);
        }

        private void drawGoo(Canvas c, Actor e, int body, int light) {
            float wob = (float) Math.sin(time * 6 + e.id) * 4;
            fill(body);
            path.reset();
            path.moveTo(-58, 0);
            path.cubicTo(-62, -70 - wob, -34, -118, 0, -118);
            path.cubicTo(34, -118, 62, -70 + wob, 58, 0);
            path.close();
            c.drawPath(path, paint);
            fill(light);
            rect.set(-38, -96, -16, -64); c.drawOval(rect, paint);
            fill(Color.argb(200, 255, 255, 255));
            c.drawCircle(-26, -88, 6, paint);
            drawEye(c, 4, -66, 13, Color.rgb(27, 94, 32));
            drawEye(c, 34, -66, 13, Color.rgb(27, 94, 32));
            paint.setColor(col(Color.rgb(27, 94, 32))); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4);
            rect.set(10, -46, 34, -30); c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawCrate(Canvas c) {
            fill(Color.rgb(188, 143, 98));
            rect.set(-46, -92, 46, 0); c.drawRoundRect(rect, 8, 8, paint);
            fill(Color.rgb(161, 113, 72));
            c.drawRect(-46, -50, 46, -42, paint);
            c.drawRect(-4, -92, 4, 0, paint);
            fill(Color.rgb(255, 213, 79));
            star(c, 24, -70, 13);
        }

        private void star(Canvas c, float cx, float cy, float r) {
            path.reset();
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float rr = i % 2 == 0 ? r : r * 0.45f;
                float px = cx + (float) Math.cos(a) * rr, py = cy + (float) Math.sin(a) * rr;
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            c.drawPath(path, paint);
        }

        private void drawBoss(Canvas c, Actor e) {
            if (stage == 1) {   // 果冻大王：粉色大果冻 + 小王冠
                drawGoo(c, e, Color.rgb(240, 98, 146), Color.rgb(248, 187, 208));
                fill(Color.rgb(255, 202, 40));
                path.reset();
                path.moveTo(-26, -112); path.lineTo(-30, -150); path.lineTo(-14, -132); path.lineTo(0, -156);
                path.lineTo(14, -132); path.lineTo(30, -150); path.lineTo(26, -112); path.close();
                c.drawPath(path, paint);
                fill(Color.rgb(77, 208, 225));
                c.drawCircle(0, -128, 5, paint);
                return;
            }
            int body, dark, light;
            if (stage == 0) { body = Color.rgb(255, 167, 38); dark = Color.rgb(230, 81, 0); light = Color.rgb(255, 224, 178); }
            else if (stage == 2) { body = Color.rgb(236, 239, 241); dark = Color.rgb(144, 164, 174); light = Color.WHITE; }
            else { body = Color.rgb(69, 39, 160); dark = Color.rgb(26, 35, 126); light = Color.rgb(0, 229, 255); }
            boolean walk = Math.abs(e.vx) + Math.abs(e.vy) > 20 && e.z == 0;
            float sw = walk ? (float) Math.sin(time * 7) * 7 : 0;
            fill(dark);
            rect.set(-40 + sw, -36, -12 + sw, 0); c.drawRoundRect(rect, 8, 8, paint);
            rect.set(12 - sw, -36, 40 - sw, 0); c.drawRoundRect(rect, 8, 8, paint);
            fill(body);
            rect.set(-58, -120, 58, -30); c.drawRoundRect(rect, 22, 22, paint);
            rect.set(-44, -170, 44, -118); c.drawRoundRect(rect, 16, 16, paint);
            if (stage == 3) {   // 霓虹线条
                paint.setColor(col(light)); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3);
                rect.set(-50, -112, 50, -38); c.drawRoundRect(rect, 18, 18, paint);
                c.drawLine(-30, -76, 30, -76, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                fill(light);
                rect.set(-34, -104, 34, -50); c.drawRoundRect(rect, 12, 12, paint);
            }
            boolean rest = e.st == B_REST;
            if (rest) {
                paint.setColor(col(Color.rgb(33, 33, 33))); paint.setStrokeWidth(4);
                c.drawLine(-6, -152, 8, -138, paint); c.drawLine(8, -152, -6, -138, paint);
                c.drawLine(18, -152, 32, -138, paint); c.drawLine(32, -152, 18, -138, paint);
            } else {
                drawEye(c, 0, -145, 11, stage == 3 ? Color.rgb(0, 184, 212) : Color.rgb(33, 33, 33));
                drawEye(c, 26, -145, 11, stage == 3 ? Color.rgb(0, 184, 212) : Color.rgb(33, 33, 33));
                if (e.angry) {   // 生气的眉毛
                    paint.setColor(col(Color.rgb(33, 33, 33))); paint.setStrokeWidth(4);
                    c.drawLine(-10, -164, 8, -158, paint); c.drawLine(36, -164, 18, -158, paint);
                }
            }
            if (stage == 2) {   // 厨师帽 + 锅盖盾牌
                fill(Color.WHITE);
                c.drawCircle(-18, -188, 18, paint); c.drawCircle(6, -196, 22, paint); c.drawCircle(28, -186, 16, paint);
                rect.set(-34, -186, 42, -166); c.drawRect(rect, paint);
                fill(Color.rgb(176, 190, 197));
                rect.set(-90, -120, -40, -40); c.drawOval(rect, paint);
                fill(Color.rgb(96, 125, 139));
                c.drawCircle(-65, -80, 7, paint);
            } else if (stage == 3) {
                fill(light);
                c.drawRect(-2, -196, 2, -170, paint);
                c.drawCircle(0, -200, 6 + 2 * (float) Math.sin(time * 8), paint);
            } else {
                fill(dark);
                c.drawRect(-2, -190, 2, -170, paint);
                fill(Color.rgb(255, 235, 59));
                c.drawCircle(0, -194, 7, paint);
            }
            // 前手：扳手 / 锅铲 / 大拳头
            float arm = 30;
            if (e.st == B_THROW) arm = -60 + 90 * easeOutCubic(clamp01(e.shotT < 0 ? 1 : 1 - e.shotT / 0.42f));
            else if (e.st == B_CHARGE) arm = 0;
            c.save(); c.translate(40, -96); c.rotate(arm);
            fill(dark);
            rect.set(0, -10, 54, 10); c.drawRoundRect(rect, 10, 10, paint);
            if (stage == 0) {
                fill(Color.rgb(176, 190, 197));
                rect.set(50, -7, 100, 7); c.drawRoundRect(rect, 6, 6, paint);
                c.drawCircle(104, 0, 16, paint);
                fill(body); c.drawRect(104, -6, 122, 6, paint);
            } else if (stage == 2) {
                fill(Color.rgb(141, 110, 99));
                rect.set(50, -5, 86, 5); c.drawRect(rect, paint);
                fill(Color.rgb(176, 190, 197));
                rect.set(84, -18, 112, 18); c.drawRoundRect(rect, 6, 6, paint);
            } else {
                fill(light);
                c.drawCircle(64, 0, 18, paint);
            }
            c.restore();
        }

        private void drawItem(Canvas c, Item it) {
            if (it.life < 3 && ((int) (it.life * 8)) % 2 == 0) return;
            float k = depthK(it.y);
            float bob = it.z == 0 ? (float) Math.sin(time * 4 + it.x) * 4 : 0;
            float appear = easeOutBack(clamp01(it.t / 0.3f));
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(WX(it.x - 30 * k), Y(it.y - 8 * k), WX(it.x + 30 * k), Y(it.y + 8 * k));
            c.drawOval(rect, paint);
            c.save();
            c.translate(WX(it.x), Y(it.y - it.z - 6 - bob));
            c.scale(s * k * appear * (1 + it.sq), s * k * appear * (1 - it.sq));
            if (it.type == ITEM_FRUIT) {
                text.setTextSize(64);
                text.setColor(Color.WHITE);
                c.drawText(FRUITS[it.fruit], 0, -10, text);
            } else {
                c.rotate(-30, 0, -30);
                c.translate(-50, -40);
                drawToyHammer(c, 0, 0);
            }
            c.restore();
        }

        private void drawShot(Canvas c, Shot sh) {
            float u = clamp01(sh.t / sh.dur);
            float x = lerp(sh.x0, sh.x1, u), y = lerp(sh.y0, sh.y1, u);
            float z = 220 * (1 - u) + 320 * (float) Math.sin(Math.PI * u);
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(WX(x - 22), Y(y - 6), WX(x + 22), Y(y + 6));
            c.drawOval(rect, paint);
            c.save();
            c.translate(WX(x), Y(y - z));
            c.scale(s, s);
            c.rotate(sh.t * 400);
            if (stage == 1) {   // 小果冻球
                paint.setColor(Color.rgb(178, 255, 89)); c.drawCircle(0, 0, 22, paint);
                paint.setColor(Color.argb(200, 255, 255, 255)); c.drawCircle(-7, -7, 6, paint);
            } else if (stage == 2) {   // 软软的小面团
                paint.setColor(Color.rgb(255, 236, 179)); c.drawCircle(0, 0, 22, paint);
                paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(6, 4, 7, paint);
            } else {   // 大螺母
                paint.setColor(Color.rgb(176, 190, 197));
                hexagon(c, 0, 0, 24);
                paint.setColor(Color.rgb(84, 110, 122)); c.drawCircle(0, 0, 9, paint);
            }
            c.restore();
        }

        private void hexagon(Canvas c, float cx, float cy, float r) {
            path.reset();
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3;
                float px = cx + (float) Math.cos(a) * r, py = cy + (float) Math.sin(a) * r;
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            c.drawPath(path, paint);
        }

        private void drawGo(Canvas c) {
            float a = easeOutBack(clamp01(goT / 0.4f));
            float u = (time * 1.6f) % 1;
            float off = 34 * (u < 0.5f ? easeOutCubic(u * 2) : 1 - easeInCubic((u - 0.5f) * 2));
            float cx = X(W - 190 + off), cy = Y(380);
            c.save();
            c.scale(a, a, cx, cy);
            paint.setColor(Color.argb(200, 255, 213, 79));
            path.reset();
            path.moveTo(cx - 90 * s, cy - 34 * s); path.lineTo(cx + 30 * s, cy - 34 * s); path.lineTo(cx + 30 * s, cy - 70 * s);
            path.lineTo(cx + 110 * s, cy); path.lineTo(cx + 30 * s, cy + 70 * s); path.lineTo(cx + 30 * s, cy + 34 * s);
            path.lineTo(cx - 90 * s, cy + 34 * s); path.close();
            c.drawPath(path, paint);
            text.setTextSize(48 * s);
            text.setColor(Color.rgb(93, 64, 55));
            c.drawText("GO", cx - 22 * s, cy + 17 * s, text);
            c.restore();
        }

        private void drawFx(Canvas c) {
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                int colr = (b.color & 0x00FFFFFF) | ((int) (Color.alpha(b.color) * a / 255f) << 24);
                float x = WX(b.x), y = Y(b.y);
                if (b.kind == 1) {
                    text.setTextSize(b.size * s);
                    text.setColor(colr);
                    c.drawText("★", x, y + b.size * 0.35f * s, text);
                } else if (b.kind == 2) {   // 小螺丝
                    c.save(); c.translate(x, y); c.rotate(b.rot); c.scale(s, s);
                    paint.setColor(colr);
                    hexagon(c, 0, 0, 10);
                    paint.setColor((0x546E7A) | (a << 24));
                    c.drawCircle(0, 0, 4, paint);
                    c.restore();
                } else if (b.kind == 3) {   // 彩纸
                    c.save(); c.translate(x, y); c.rotate(b.rot);
                    paint.setColor(colr);
                    c.drawRect(-b.size * 0.5f * s, -b.size * 0.25f * s, b.size * 0.5f * s, b.size * 0.25f * s, paint);
                    c.restore();
                } else {
                    paint.setColor(colr);
                    c.drawCircle(x, y, b.size * 0.5f * s, paint);
                }
            }
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, WX(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.5f), 0, 0, 0));
                c.drawText(p.s, WX(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, WX(p.x), Y(y), text);
                c.restore();
            }
        }

        // ---- 背景（四关各不相同，分层视差） ----

        private void drawBg(Canvas c, int w, int h, int st) {
            if (shaderH != h || shaderStage != st) {
                int top, bot;
                switch (st) {
                    case 0: top = Color.rgb(209, 196, 233); bot = Color.rgb(237, 231, 246); break;
                    case 1: top = Color.rgb(129, 212, 250); bot = Color.rgb(225, 245, 254); break;
                    case 2: top = Color.rgb(255, 243, 224); bot = Color.rgb(255, 248, 225); break;
                    default: top = Color.rgb(94, 53, 177); bot = Color.rgb(255, 171, 64); break;
                }
                bgShader = new LinearGradient(0, Y(0), 0, Y(500), top, bot, Shader.TileMode.CLAMP);
                shaderH = h; shaderStage = st;
            }
            paint.setColor(Color.WHITE);   // 先设成不透明白色再上渐变，背景才不会发暗
            paint.setShader(bgShader);
            c.drawRect(0, 0, w, Y(510), paint);
            paint.setShader(null);
            switch (st) {
                case 0: bgFactory(c, w, h); break;
                case 1: bgPark(c, w, h); break;
                case 2: bgKitchen(c, w, h); break;
                default: bgRoof(c, w, h); break;
            }
        }

        private void floorLines(Canvas c, float spacing, int color) {
            paint.setColor(color);
            paint.setStrokeWidth(3 * s);
            float start = (float) Math.floor(cam / spacing) * spacing;
            for (float wx = start - spacing; wx < cam + W + spacing * 2; wx += spacing) {
                float sx = wx - cam;
                c.drawLine(X(sx), Y(500), X(sx + (sx - W / 2) * 0.35f), Y(900), paint);
            }
            for (int i = 1; i < 4; i++) {
                float yy = 500 + 400 * (i * i) / 16f;
                c.drawLine(0, Y(yy), getWidth(), Y(yy), paint);
            }
        }

        private void bgFactory(Canvas c, int w, int h) {
            // 远处：慢慢转的大齿轮
            float pc = cam * 0.3f;
            for (int i = (int) Math.floor(pc / 520) - 1; i <= (int) ((pc + W) / 520) + 1; i++) {
                float gx = i * 520 + 200 - pc, gy = 170 + (i & 1) * 70, r = 80 + (i & 1) * 30;
                paint.setColor(Color.rgb(179, 157, 219));
                c.save();
                c.translate(X(gx), Y(gy));
                c.rotate(time * ((i & 1) == 0 ? 20 : -26));
                for (int t = 0; t < 8; t++) { c.rotate(45); c.drawRect(-14 * s, -(r + 18) * s, 14 * s, -r * 0.6f * s, paint); }
                c.drawCircle(0, 0, r * s, paint);
                paint.setColor(Color.rgb(209, 196, 233));
                c.drawCircle(0, 0, r * 0.38f * s, paint);
                c.restore();
            }
            // 中间：传送带上的积木
            float pm = cam * 0.6f;
            paint.setColor(Color.rgb(97, 97, 97));
            c.drawRect(0, Y(390), w, Y(420), paint);
            paint.setColor(Color.rgb(66, 66, 66));
            for (int i = (int) Math.floor(pm / 80) - 1; i <= (int) ((pm + W) / 80) + 1; i++) c.drawCircle(X(i * 80 - pm), Y(420), 14 * s, paint);
            int[] cols = {Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245)};
            float belt = time * 60;
            for (int i = (int) Math.floor((pm - belt) / 230) - 1; i <= (int) ((pm - belt + W) / 230) + 1; i++) {
                float bx = i * 230 + belt - pm;
                paint.setColor(cols[((i % 4) + 4) % 4]);
                rect.set(X(bx), Y(330), X(bx + 60), Y(390));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
            }
            paint.setColor(Color.rgb(149, 117, 205));
            c.drawRect(0, Y(480), w, Y(510), paint);
            paint.setColor(Color.rgb(255, 236, 179));
            c.drawRect(0, Y(505), w, h, paint);
            floorLines(c, 200, Color.argb(50, 141, 110, 99));
        }

        private void bgPark(Canvas c, int w, int h) {
            paint.setColor(Color.rgb(255, 241, 118));
            c.drawCircle(X(1350), Y(110), 60 * s, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 5; i++) {
                float cx = ((i * 420 + time * 12 - cam * 0.1f) % 2100 + 2100) % 2100 - 250, cy = 80 + (i % 2) * 70;
                c.drawCircle(X(cx), Y(cy), 30 * s, paint);
                c.drawCircle(X(cx + 36), Y(cy - 14), 40 * s, paint);
                c.drawCircle(X(cx + 78), Y(cy), 30 * s, paint);
            }
            float ph = cam * 0.25f;
            paint.setColor(Color.rgb(174, 213, 129));
            path.reset();
            path.moveTo(0, Y(420));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(360 - 50 * (float) Math.abs(Math.sin((x + ph) / 300))));
            path.lineTo(w, Y(510)); path.lineTo(0, Y(510)); path.close();
            c.drawPath(path, paint);
            float pt = cam * 0.6f;
            for (int i = (int) Math.floor(pt / 360) - 1; i <= (int) ((pt + W) / 360) + 1; i++) {
                float tx = i * 360 + 100 - pt;
                paint.setColor(Color.rgb(121, 85, 72));
                c.drawRect(X(tx - 12), Y(360), X(tx + 12), Y(480), paint);
                paint.setColor((i & 1) == 0 ? Color.rgb(102, 187, 106) : Color.rgb(76, 175, 80));
                c.drawCircle(X(tx), Y(320), 70 * s, paint);
                c.drawCircle(X(tx - 50), Y(360), 50 * s, paint);
                c.drawCircle(X(tx + 50), Y(360), 50 * s, paint);
                if ((i % 3 + 3) % 3 == 1) {   // 长椅
                    paint.setColor(Color.rgb(161, 136, 127));
                    rect.set(X(tx + 110), Y(440), X(tx + 250), Y(456)); c.drawRect(rect, paint);
                    rect.set(X(tx + 110), Y(410), X(tx + 250), Y(424)); c.drawRect(rect, paint);
                    c.drawRect(X(tx + 120), Y(456), X(tx + 130), Y(490), paint);
                    c.drawRect(X(tx + 230), Y(456), X(tx + 240), Y(490), paint);
                }
            }
            paint.setColor(Color.rgb(139, 195, 74));
            c.drawRect(0, Y(470), w, Y(540), paint);
            paint.setColor(Color.rgb(239, 222, 186));
            c.drawRect(0, Y(535), w, h, paint);
            paint.setColor(Color.rgb(215, 194, 158));
            float start = (float) Math.floor(cam / 170) * 170;
            for (float wx = start - 170; wx < cam + W + 170; wx += 170) {
                float yy = 620 + ((int) (wx / 170) & 3) * 60;
                rect.set(X(wx - cam), Y(yy), X(wx - cam + 60), Y(yy + 22));
                c.drawOval(rect, paint);
            }
        }

        private void bgKitchen(Canvas c, int w, int h) {
            float pt = cam * 0.4f;
            paint.setColor(Color.argb(60, 79, 195, 247));
            paint.setStrokeWidth(3 * s);
            for (int i = (int) Math.floor(pt / 80); i <= (int) ((pt + W) / 80) + 1; i++) c.drawLine(X(i * 80 - pt), 0, X(i * 80 - pt), Y(300), paint);
            for (int j = 1; j < 4; j++) c.drawLine(0, Y(j * 80), w, Y(j * 80), paint);
            float pm = cam * 0.75f;
            for (int i = (int) Math.floor(pm / 900) - 1; i <= (int) ((pm + W) / 900) + 1; i++) {
                float bx = i * 900 - pm;
                // 台面和柜子
                paint.setColor(Color.rgb(188, 143, 98));
                c.drawRect(X(bx), Y(340), X(bx + 640), Y(500), paint);
                paint.setColor(Color.rgb(161, 113, 72));
                for (int d = 0; d < 4; d++) { rect.set(X(bx + 20 + d * 155), Y(370), X(bx + 155 + d * 155), Y(480)); c.drawRoundRect(rect, 8 * s, 8 * s, paint); }
                paint.setColor(Color.rgb(255, 224, 130));
                for (int d = 0; d < 4; d++) c.drawCircle(X(bx + 140 + d * 155), Y(425), 6 * s, paint);
                paint.setColor(Color.rgb(224, 224, 224));
                c.drawRect(X(bx - 10), Y(325), X(bx + 650), Y(342), paint);
                // 锅
                paint.setColor(Color.rgb(239, 83, 80));
                rect.set(X(bx + 120), Y(270), X(bx + 220), Y(325)); c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                // 冰箱
                paint.setColor(Color.rgb(207, 216, 220));
                rect.set(X(bx + 680), Y(120), X(bx + 850), Y(500)); c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                paint.setColor(Color.rgb(176, 190, 197));
                c.drawRect(X(bx + 680), Y(260), X(bx + 850), Y(268), paint);
                c.drawRect(X(bx + 820), Y(160), X(bx + 830), Y(230), paint);
                c.drawRect(X(bx + 820), Y(300), X(bx + 830), Y(380), paint);
            }
            // 红白格子地板
            float tile = 110;
            float start = (float) Math.floor(cam / tile) * tile;
            for (int row = 0; row < 4; row++) {
                float y0 = 500 + 400 * (row * row) / 16f, y1 = 500 + 400 * ((row + 1) * (row + 1)) / 16f;
                for (float wx = start - tile; wx < cam + W + tile; wx += tile) {
                    int ix = (int) Math.floor(wx / tile);
                    paint.setColor(((ix + row) & 1) == 0 ? Color.rgb(255, 255, 255) : Color.rgb(239, 154, 154));
                    c.drawRect(X(wx - cam), Y(y0), X(wx - cam + tile) + 1, Y(y1) + 1, paint);
                }
            }
        }

        private void bgRoof(Canvas c, int w, int h) {
            paint.setColor(Color.rgb(255, 224, 130));
            c.drawCircle(X(1100), Y(400), 120 * s, paint);
            float pf = cam * 0.2f;
            for (int i = (int) Math.floor(pf / 140) - 1; i <= (int) ((pf + W) / 140) + 1; i++) {
                int hh = 120 + ((i * 73) % 5 + 5) % 5 * 45;
                float bx = i * 140 - pf;
                paint.setColor(Color.rgb(74, 20, 140));
                c.drawRect(X(bx), Y(480 - hh), X(bx + 120), Y(500), paint);
                paint.setColor(Color.rgb(255, 213, 79));
                for (int r = 0; r < hh / 50; r++) for (int q = 0; q < 3; q++) {
                    if (((i * 7 + r * 3 + q) & 3) == 0) continue;
                    c.drawRect(X(bx + 16 + q * 34), Y(500 - hh + 20 + r * 50), X(bx + 36 + q * 34), Y(500 - hh + 40 + r * 50), paint);
                }
            }
            float pm = cam * 0.6f;
            for (int i = (int) Math.floor(pm / 700) - 1; i <= (int) ((pm + W) / 700) + 1; i++) {
                float bx = i * 700 - pm;
                paint.setColor(Color.rgb(109, 76, 65));   // 水塔
                rect.set(X(bx + 80), Y(300), X(bx + 220), Y(420)); c.drawRoundRect(rect, 20 * s, 20 * s, paint);
                c.drawRect(X(bx + 95), Y(420), X(bx + 108), Y(490), paint);
                c.drawRect(X(bx + 192), Y(420), X(bx + 205), Y(490), paint);
                paint.setColor(Color.rgb(84, 110, 122));   // 天线
                c.drawRect(X(bx + 480), Y(250), X(bx + 488), Y(490), paint);
                paint.setColor(((int) (time * 2 + i)) % 2 == 0 ? Color.rgb(255, 82, 82) : Color.rgb(255, 205, 210));
                c.drawCircle(X(bx + 484), Y(245), 8 * s, paint);
            }
            paint.setColor(Color.rgb(69, 90, 100));
            c.drawRect(0, Y(470), w, Y(478), paint);
            float start = (float) Math.floor(cam / 60) * 60;
            for (float wx = start - 60; wx < cam + W + 60; wx += 60) c.drawRect(X(wx - cam), Y(470), X(wx - cam + 6), Y(505), paint);
            paint.setColor(Color.rgb(144, 144, 164));
            c.drawRect(0, Y(505), w, h, paint);
            floorLines(c, 260, Color.argb(60, 255, 255, 255));
        }

        // ---- HUD ----

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左，数字变化时不晃
            c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void heart(Canvas c, float cx, float cy, float r, int color) {
            paint.setColor(color);
            c.drawCircle(cx - r * 0.5f, cy - r * 0.2f, r * 0.55f, paint);
            c.drawCircle(cx + r * 0.5f, cy - r * 0.2f, r * 0.55f, paint);
            path.reset();
            path.moveTo(cx - r * 1.02f, cy - r * 0.05f); path.lineTo(cx + r * 1.02f, cy - r * 0.05f); path.lineTo(cx, cy + r * 0.95f); path.close();
            c.drawPath(path, paint);
        }

        /** 玩家面板：固定宽度，心 + 命 + 能量条。 */
        private void playerPanel(Canvas c, Actor p, float x0, float cy, float size) {
            float r = size * 0.42f, gap = r * 2.5f;
            int maxH = p.maxHp;
            text.setTextSize(size);
            float labelW = text.measureText("1P ");
            float livesW = text.measureText("×8");
            float pw = size * 0.7f + labelW + gap * maxH + size * 0.3f + livesW + size * 0.7f, ph = size * 1.7f;
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(x0, cy - ph / 2, x0 + pw, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(p.who == 0 ? Color.rgb(255, 183, 77) : Color.rgb(128, 222, 234));
            float tx = x0 + size * 0.7f;
            c.drawText(p.who == 0 ? "1P" : "2P", tx, cy + size * 0.36f, text);
            tx += labelW;
            for (int i = 0; i < maxH; i++) {
                boolean on = i < p.hp;
                heart(c, tx + gap * i + r, cy, r, on ? Color.rgb(255, 82, 82) : Color.argb(90, 255, 255, 255));
            }
            tx += gap * maxH + size * 0.3f;
            text.setColor(Color.WHITE);
            c.drawText("×" + Math.max(0, p.lives), tx, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            // 能量条：够放旋风时发光
            float by = cy + ph / 2 + size * 0.35f, bh = size * 0.32f, bw = pw - size;
            float cost = baby ? 25 : 40;
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(x0 + size * 0.5f, by, x0 + size * 0.5f + bw, by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            boolean ready = p.energy >= cost;
            paint.setColor(ready ? Color.argb((int) (200 + 55 * Math.sin(time * 6)), 129, 212, 250) : Color.rgb(100, 181, 246));
            rect.set(x0 + size * 0.5f, by, x0 + size * 0.5f + bw * p.energy / 100f, by + bh);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            if (p.weaponT > 0) {
                paint.setColor(Color.rgb(255, 213, 79));
                rect.set(x0 + size * 0.5f, by + bh + size * 0.15f, x0 + size * 0.5f + bw * Math.min(1, p.weaponT / (baby ? 25 : 15)), by + bh * 1.6f + size * 0.15f);
                c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            }
        }

        private float panelWidth(Actor p, float size) {
            float r = size * 0.42f, gap = r * 2.5f;
            text.setTextSize(size);
            return size * 0.7f + text.measureText("1P ") + gap * p.maxHp + size * 0.3f + text.measureText("×8") + size * 0.7f;
        }

        private void drawHud(Canvas c, int w, int h) {
            float size = h * 0.036f, cy = h * 0.06f, left = w * 0.025f, right = w * 0.975f;
            if (players[0] != null) playerPanel(c, players[0], left, cy, size);
            if (players[1] != null) playerPanel(c, players[1], right - panelWidth(players[1], size), cy, size);
            String sc = "得分 " + Math.round(shownScore);
            float wsc = Math.max(pw("得分 888888", size), pw(sc, size));
            pill(c, w / 2f, cy, sc, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), wsc);
            String stg = "第 " + (stage + 1) + " 关  " + Math.min(wave + (phase == PH_FIGHT ? 1 : 0), 3) + "/3";
            if (phase >= PH_BOSS) stg = "第 " + (stage + 1) + " 关  大机器人";
            float sz2 = size * 0.8f;
            float wst = Math.max(pw("第 8 关  大机器人", sz2), pw(stg, sz2));
            pill(c, w / 2f, cy + size * 1.75f, stg, sz2, Color.rgb(255, 213, 79), 1, wst);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wbb = pw(bs, sz2);
                pill(c, left + wbb / 2, cy + size * 2.9f, bs, sz2, Color.rgb(255, 205, 210), 1, wbb);
            }
            if (boss != null && phase == PH_BOSS) {   // 大机器人的血条：平滑减少
                float bw = w * 0.5f, bh = h * 0.024f, bx = w / 2f - bw / 2, by = h * 0.93f;
                float appear = easeOutBack(clamp01(bossBannerT / 0.5f));
                c.save();
                c.scale(appear, appear, w / 2f, by);
                text.setTextSize(size * 0.85f);
                text.setColor(Color.WHITE);
                c.drawText(BOSS_NAME[stage], w / 2f, by - bh * 0.6f, text);
                paint.setColor(Color.argb(120, 0, 0, 0));
                rect.set(bx, by, bx + bw, by + bh);
                c.drawRoundRect(rect, bh / 2, bh / 2, paint);
                paint.setColor(boss.angry ? Color.rgb(255, 112, 67) : Color.rgb(255, 202, 40));
                rect.set(bx, by, bx + bw * clamp01(bossShownHp / boss.maxHp), by + bh);
                c.drawRoundRect(rect, bh / 2, bh / 2, paint);
                c.restore();
            }
        }

        private void drawBanners(Canvas c, int w, int h) {
            float t = Math.min(bannerT, bossBannerT);
            if (t > 2.4f) return;
            String str = bossBannerT < bannerT ? banner : "第 " + (stage + 1) + " 关 · " + STAGE_NAME[stage];
            float in = easeOutBack(clamp01(t / 0.45f));
            float out = t > 1.9f ? easeInCubic(clamp01((t - 1.9f) / 0.5f)) : 0;
            float cx = w / 2f + (1 - in) * -w * 0.6f + out * w * 0.7f, cy = h * 0.36f;
            text.setTextSize(h * 0.08f);
            float bw = text.measureText(str) + h * 0.12f, bh = h * 0.14f;
            paint.setColor(Color.argb(170, 0, 0, 0));
            rect.set(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2);
            c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            text.setColor(bossBannerT < bannerT ? Color.rgb(255, 138, 101) : Color.rgb(255, 241, 118));
            c.drawText(str, cx, cy + h * 0.028f, text);
        }

        // ---- 卡片 ----

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.62f, ch = h * 0.7f, cx = w / 2f, cy = h * 0.52f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 40, 36, 66));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            String title, sub, l1 = null, l2 = null, l3 = null, hint;
            int tc = Color.rgb(178, 255, 89);
            String stars = null;
            if (state == TITLE) {
                title = "机器人大扫除"; sub = "把捣蛋机器人敲成星星！";
                int st = sel / 2;
                int got = prefs.getInt("star" + st + (baby ? "_baby" : ""), 0);
                stars = "◀  第 " + (st + 1) + " 关 · " + STAGE_NAME[st] + " · " + (sel % 2 == 1 ? "双人" : "单人") + "  ▶";
                l1 = got > 0 ? starStr(got) : (sel % 2 == 1 ? "遥控器是 1P，手柄是 2P" : "一个人也能玩");
                l2 = "方向键走 · OK 挥枕头（连按三下）· 按住 OK 跳 · 跳起来按 OK 飞扑";
                l3 = "▼ 连按两下放旋风　手柄：X 打　A 跳　Y 旋风";
                hint = "按 OK 键开始";
            } else if (state == PAUSE) {
                title = "暂停"; tc = Color.rgb(255, 213, 79); sub = "得分 " + score;
                l2 = "◀ 重新开始这一关　　再按 返回 退出"; hint = "按 OK 键继续";
            } else if (state == CLEAR) {
                title = stage < 3 ? "打扫干净啦！" : "全部打扫干净！"; tc = Color.WHITE;
                sub = "第 " + (stage + 1) + " 关 · " + score + " 分" + (newRecord ? " · 新纪录！" : "");
                stars = starStr(earnedStars);
                l2 = stage < 3 ? "下一关：" + STAGE_NAME[stage + 1] : "你们是最棒的清洁小队！";
                hint = stage < 3 ? "按 OK 去下一关" : "按 OK 回到开始";
            } else {
                title = "差一点点！"; tc = Color.WHITE; sub = score + " 分" + (newRecord ? " · 新纪录！" : "");
                l2 = "机器人还在捣蛋，再来一次吧！"; hint = "真棒！按 OK 再试一次";
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(tc);
            text.setTextSize(h * 0.085f);
            c.drawText(title, cx, y + ch * 0.16f, text);
            text.setColor(Color.rgb(255, 213, 79));
            text.setTextSize(h * 0.042f);
            c.drawText(sub, cx, y + ch * 0.28f, text);
            if (stars != null) {
                float k = state == TITLE ? 1 + 0.06f * (float) Math.sin(menuPulse * Math.PI) : 1;
                c.save();
                c.scale(k, k, cx, y + ch * 0.4f);
                text.setTextSize(h * 0.045f);
                text.setColor(state == CLEAR ? Color.rgb(255, 213, 79) : Color.WHITE);
                c.drawText(stars, cx, y + ch * 0.41f, text);
                c.restore();
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(220, 255, 255, 255));
            if (l1 != null) { text.setColor(Color.rgb(255, 213, 79)); c.drawText(l1, cx, y + ch * 0.49f, text); text.setColor(Color.argb(220, 255, 255, 255)); }
            if (l2 != null) c.drawText(l2, cx, y + ch * 0.59f, text);
            if (l3 != null) c.drawText(l3, cx, y + ch * 0.66f, text);
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.76f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.9f, text);
            c.restore();
        }

        private static String starStr(int n) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 3; i++) b.append(i < n ? "★" : "☆");
            return b.toString();
        }
    }
}
