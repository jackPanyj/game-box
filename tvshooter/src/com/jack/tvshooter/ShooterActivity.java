package com.jack.tvshooter;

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
import android.os.SystemClock;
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
 * 星空战机：电视遥控器 / 手柄版竖版射击（原创）。
 * 自动开火；方向键移动（手柄摇杆可 360° 平滑移动）；OK / A 扔炸弹；返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：敌人和子弹更慢、开火更少，7 条命，开局带护盾和双发，被打后无敌更久。
 */
public class ShooterActivity extends Activity {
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
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Tune.key(event)) { game.invalidate(); return true; }   // 调参面板打开时按键都给它
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.getRepeatCount() == 0 && game.back()) finish();
            return true;
        }
        if (game.keyDown(keyCode, event.getRepeatCount())) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode)) return true;
        return super.onKeyUp(keyCode, event);
    }

    /** 手柄：十字键（HAT）当数字方向，左摇杆当模拟量，直接交给游戏。 */
    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X), hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            float sx = e.getAxisValue(MotionEvent.AXIS_X), sy = e.getAxisValue(MotionEvent.AXIS_Y);
            game.stick(Math.abs(hx) > 0.5f ? Math.signum(hx) : sx, Math.abs(hy) > 0.5f ? Math.signum(hy) : sy);
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 900, H = 1600;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final float LEVEL_LEN = 55;          // 每关打杂兵的秒数，之后出 Boss
        private static final float PLAYER_SPEED = 640, PLAYER_HIT_R = 12;
        private static final int START_LIVES = 5, START_BOMBS = 2;
        private static final float BOSS_ENTER = 3.2f;        // Boss 缓缓降下来的时长
        private static final float BOSS_DIE = 0.9f;          // Boss 被打爆后缩小消失的时长
        // 宝宝模式参数：速度倍率、开火间隔倍率、命数等
        private static final float BABY_ENEMY_SPEED = 0.6f, BABY_BULLET_SPEED = 0.6f, BABY_FIRE_GAP = 2f, BABY_SPAWN_GAP = 1.35f;
        private static final int BABY_LIVES = 7, BABY_BOMBS = 3;

        static final class Shot { float x, y, vx, vy, r; }
        static final class Enemy {
            int type; float x, y, vx, vy, baseX, t, fireT; int hp, maxHp; float flash;
            float kb, inT, swoop, lean, lastX, hpShown;     // 动画用：受击后退、入场时长、入场弧线偏移、倾斜、显示血量
        }
        static final class Item { float x, y, t; int type; }
        static final class Bit { float x, y, vx, vy, life, max, size; int color; }
        static final class Ring { float x, y, age, life, r0, r1, width; int color; boolean fill; }   // 冲击波 / 闪光

        private static final float[] ENEMY_R = {34, 32, 40, 62};
        private static final int[] ENEMY_SCORE = {100, 200, 300, 800};
        private static final String[] ITEM_LABEL = {"P", "S", "B", "♥"};
        private static final int[] ITEM_COLOR = {
                Color.rgb(255, 202, 40), Color.rgb(79, 195, 247), Color.rgb(239, 83, 80), Color.rgb(240, 98, 146)};

        private final ArrayList<Shot> shots = new ArrayList<>();
        private final ArrayList<Shot> enemyShots = new ArrayList<>();
        private final ArrayList<Enemy> enemies = new ArrayList<>();
        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final Ui ui = new Ui();          // 共享界面库：侧栏胶囊、卡片、飘字（用 1600×900 的整屏虚拟坐标）
        private final Toon pilot = new Toon();   // 卡片上的小飞行员（共享角色库）
        private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);   // 深色描边笔（机身、敌机、道具）
        private final ArrayList<Ring> rings = new ArrayList<>();
        private final float[][] stars = new float[90][3];   // x, y, 层（速度）
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";   // 宝宝模式单独记最高分

        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;

        private int state = TITLE;
        private int level = 1, score, best, lives, bombs, power;
        private boolean newRecord, shield;
        private float px, py, invuln, fireT, levelT, spawnT, bombFlash, hitSoundT;
        private float vx, vy;                               // 玩家速度：按住加速、松手滑一小段再停
        private boolean up, down, left, right;
        private float stickX, stickY;
        private float waveSwoop;

        // Boss：0 没有，1 警告中，2 战斗，3 被打爆（等待过关）
        private int bossState;
        private float bossX, bossY, bossT, bossAttackT, warnT, clearT;
        private int bossHp, bossMaxHp, bossPattern;
        private float bossFlash;
        private float bossEnterT, bossSwayT, bossHpShown, bossHpTrail, bossBarT, bossDieT, bossKb;

        // 动画计时
        private float cardT, shownScore, shake, bannerT = 9, shieldT = 9;
        private final float[] hudPulse = new float[5];      // 得分、生命、炸弹、火力、关卡
        private final int[] hudVal = new int[5];

        private long lastFrame;
        private boolean frameScheduled;
        private Shader bg, space;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("shooter", Context.MODE_PRIVATE);
            tuneAll();   // 面板一打开就列全
            best = prefs.getInt(bestKey, 0);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字：分数变化时侧栏不晃
            ol.setColor(Toon.OUTLINE);
            ol.setStyle(Paint.Style.FILL_AND_STROKE);
            ol.setStrokeJoin(Paint.Join.ROUND);
            ol.setStrokeWidth(6);
            pilot.hat = Toon.HAT_HELMET; pilot.hatColor = Color.rgb(41, 182, 246);
            pilot.shirt = Color.rgb(255, 167, 38); pilot.pants = Color.rgb(69, 90, 100); pilot.shoes = Color.rgb(38, 50, 56);
            pilot.rebuild();
            setFocusable(true);
            for (float[] s : stars) { s[0] = random.nextFloat() * W; s[1] = random.nextFloat() * H; s[2] = random.nextInt(3); }
            px = W / 2; py = H - 220;
            syncHud();
        }

        // ------------------------------------------------------------ 流程

        /** 调参面板：家长可调的参数（都在原有数值上乘倍数 / 加减，宝宝模式照样生效）。 */
        private static float tEnemySpeed() { return Tune.f("enemy_speed", "敌机速度", 1f, 0.5f, 1.6f, 0.1f); }
        private static float tBulletSpeed() { return Tune.f("bullet_speed", "敌人子弹速度", 1f, 0.5f, 1.6f, 0.1f); }
        private static float tFireGap() { return Tune.f("fire_gap", "敌人开火间隔", 1f, 0.5f, 2f, 0.1f); }
        private static float tSpawnGap() { return Tune.f("spawn_gap", "敌机出现间隔", 1f, 0.5f, 2f, 0.1f); }
        private static float tBossHp() { return Tune.f("boss_hp", "Boss 血量", 1f, 0.5f, 1.5f, 0.1f); }
        private static int tExtraLives() { return Tune.i("extra_lives", "多给几条命", 0, -3, 5); }
        private static void tuneAll() { tEnemySpeed(); tBulletSpeed(); tFireGap(); tSpawnGap(); tBossHp(); tExtraLives(); }

        private void newGame() {
            tuneAll();
            level = 1; score = 0;
            lives = (baby ? BABY_LIVES : START_LIVES) + tExtraLives();
            bombs = baby ? BABY_BOMBS : START_BOMBS;
            power = baby ? 2 : 1;          // 宝宝模式一开始就是双发
            newRecord = false; shield = false;
            shownScore = 0;
            ui.fx.clear(); rings.clear();
            startLevel();
            syncHud();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void startLevel() {
            shots.clear(); enemyShots.clear(); enemies.clear(); items.clear();
            px = W / 2; py = H - 220; vx = vy = 0;
            levelT = 0; spawnT = 1.5f; invuln = baby ? 2.5f : 1.5f; fireT = 0;
            if (baby && !shield) { shield = true; shieldT = 0; }   // 宝宝模式每关开局都送一个护盾
            bossState = 0;
            bannerT = 0;   // “第 N 关”横幅
            state = PLAY;
            lastFrame = 0;
            kick();
        }

        private void gameOver() {
            state = OVER;
            cardT = -0.4f;   // 先看飞机爆炸，再弹出结算
            shake = Math.max(shake, 0.5f);
            if (music != null) music.pause();
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt(bestKey, best).apply(); }
            sound(Sfx.OVER);
        }

        void onLeave() {
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            up = down = left = right = false; stickX = stickY = 0;
            if (music != null) music.pause();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        /** 记下侧栏数值，之后哪个变了哪个就弹一下。 */
        private void syncHud() {
            hudVal[0] = score; hudVal[1] = lives; hudVal[2] = bombs; hudVal[3] = power; hudVal[4] = level;
        }

        // ------------------------------------------------------------ 输入

        void stick(float x, float y) {
            stickX = Math.abs(x) < 0.25f ? 0 : x;
            stickY = Math.abs(y) < 0.25f ? 0 : y;
            kick();
        }

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                up = down = left = right = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                invalidate();
                return false;
            }
            return true;
        }

        boolean keyDown(int keyCode, int repeat) {
            boolean menu = state != PLAY;
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (menu) { if (repeat == 0) toggleMusic(); } else up = true;
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (menu) { if (repeat == 0) toggleSound(); } else down = true;
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (menu) { if (repeat == 0 && state == PAUSE) newGame(); } else left = true;
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (!menu) right = true;
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_BUTTON_X:
                case KeyEvent.KEYCODE_SPACE:
                    if (repeat > 0) return true;
                    switch (state) {
                        case PLAY: useBomb(); break;
                        case PAUSE:
                            state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                            if (musicOn && music != null) music.resume();
                            kick();
                            break;
                        case CLEAR:
                            pilot.jump(1);
                            level++; startLevel(); sound(Sfx.START);
                            if (musicOn && music != null) music.resume();
                            break;
                        case OVER:
                            if (cardT < 0.12f) break;   // 结算卡片还没弹出来，防止连按炸弹时误开新局
                            newGame(); break;
                        default: newGame();
                    }
                    invalidate();
                    return true;
                default:
                    return false;
            }
        }

        boolean keyUp(int keyCode) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP: up = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: down = false; return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: left = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: right = false; return true;
                default: return false;
            }
        }

        private void toggleMusic() {
            musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); invalidate();
        }

        private void toggleSound() {
            soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); invalidate();
        }

        private void useBomb() {
            if (bombs <= 0) return;
            bombs--;
            bombFlash = 0.5f;
            ring(px, py, 40, 1100, 0.6f, 26, Color.rgb(255, 241, 118), false, 0);   // 炸弹冲击波扫过全屏
            shake = Math.max(shake, 0.3f);
            for (Shot s : enemyShots) burst(s.x, s.y, 2, Color.rgb(255, 213, 79), 4);
            enemyShots.clear();
            for (Enemy e : enemies) { e.hp -= 8; e.flash = 0.12f; e.kb = 1; }
            if (bossState == 2) { bossHp -= Math.max(15, bossMaxHp / 12); bossFlash = 0.2f; bossKb = 1; }
            sound(Sfx.BOMB);
        }

        // ------------------------------------------------------------ 帧循环

        private void kick() {
            if (!frameScheduled) {
                frameScheduled = true;
                Choreographer.getInstance().postFrameCallback(this);
            }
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
        public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0 : Math.min(0.033f, (frameTimeNanos - lastFrame) / 1e9f);
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时暂停
            lastFrame = frameTimeNanos;
            update(dt);
            invalidate();
            // 菜单画面星空也在动，但只在窗口可见时继续（离开时 onDetached 停掉）
            kick();
        }

        private float dist2(float ax, float ay, float bx, float by) { float dx = ax - bx, dy = ay - by; return dx * dx + dy * dy; }

        private void update(float dt) {
            for (float[] s : stars) {
                s[1] += (40 + s[2] * 70) * dt * (state == PLAY ? 1 : 0.4f);
                if (s[1] > H) { s[1] = 0; s[0] = random.nextFloat() * W; }
            }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next();
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vx *= 0.97f; b.vy *= 0.97f;
                if (b.life <= 0) it.remove();
            }
            ui.fx.update(dt);
            for (Iterator<Ring> it = rings.iterator(); it.hasNext(); ) { Ring r = it.next(); r.age += dt; if (r.age >= r.life) it.remove(); }
            if (bombFlash > 0) bombFlash -= dt;
            // 动画计时（菜单里也要走，卡片才能弹出来）
            cardT += dt;
            pilot.pose = state == CLEAR ? Toon.HAPPY : state == OVER ? Toon.SAD : state == PAUSE ? Toon.SIT : Toon.WAVE;
            pilot.update(dt);
            shake = Math.max(0, shake - dt);
            bannerT += dt; shieldT += dt;
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            int[] now = {score, lives, bombs, power, level};
            for (int i = 0; i < 5; i++) {
                if (now[i] != hudVal[i]) { hudVal[i] = now[i]; hudPulse[i] = 1; }
                hudPulse[i] = Math.max(0, hudPulse[i] - dt * 4);
            }
            if (bossState == 3) bossDieT += dt;
            if (state != PLAY) return;

            levelT += dt;
            if (invuln > 0) invuln -= dt;
            if (hitSoundT > 0) hitSoundT -= dt;
            if (bossFlash > 0) bossFlash -= dt;
            bossKb = Math.max(0, bossKb - dt * 8);

            // 玩家移动：速度缓动逼近目标（约 50ms 跟上），起步不生硬、松手滑一点点
            float mx = (right ? 1 : 0) - (left ? 1 : 0) + stickX, my = (down ? 1 : 0) - (up ? 1 : 0) + stickY;
            float len = (float) Math.hypot(mx, my);
            if (len > 1) { mx /= len; my /= len; }
            float k = Math.min(1, dt * 20);
            vx += (mx * PLAYER_SPEED - vx) * k;
            vy += (my * PLAYER_SPEED - vy) * k;
            float nx = px + vx * dt, ny = py + vy * dt;
            if (nx < 40 || nx > W - 40) vx = 0;
            if (ny < 120 || ny > H - 60) vy = 0;
            px = Math.max(40, Math.min(W - 40, nx));
            py = Math.max(120, Math.min(H - 60, ny));

            // 自动开火
            fireT -= dt;
            if (fireT <= 0) {
                fireT = 0.14f;
                fire();
            }

            spawnLogic(dt);
            updateEnemies(dt);
            updateBoss(dt);

            for (Iterator<Shot> it = shots.iterator(); it.hasNext(); ) {
                Shot s = it.next();
                s.x += s.vx * dt; s.y += s.vy * dt;
                if (s.y < -40 || s.x < -40 || s.x > W + 40) it.remove();
            }
            for (Iterator<Shot> it = enemyShots.iterator(); it.hasNext(); ) {
                Shot s = it.next();
                s.x += s.vx * dt; s.y += s.vy * dt;
                if (s.y > H + 40 || s.y < -60 || s.x < -40 || s.x > W + 40) { it.remove(); continue; }
                if (invuln <= 0 && dist2(s.x, s.y, px, py) < (s.r + hitR()) * (s.r + hitR())) {
                    it.remove();
                    playerHit();
                }
            }
            for (Iterator<Item> it = items.iterator(); it.hasNext(); ) {
                Item i = it.next();
                i.t += dt; i.y += 150 * dt; i.x += (float) Math.sin(i.t * 3) * 40 * dt;
                if (i.y > H + 40) { it.remove(); continue; }
                if (dist2(i.x, i.y, px, py) < 60 * 60) { takeItem(i); it.remove(); }
            }

            if (bossState == 3) {
                clearT -= dt;
                if (clearT <= 0) {
                    state = CLEAR;
                    cardT = 0;
                    if (music != null) music.pause();
                    sound(Sfx.CLEAR);
                }
            }
        }

        private void fire() {
            float y = py - 46;
            switch (power) {
                case 1:                                   // 单发
                    addShot(px, y, 0);
                    break;
                case 2:                                   // 双发
                    addShot(px - 16, y + 8, 0); addShot(px + 16, y + 8, 0);
                    break;
                case 3:                                   // 三向
                    addShot(px, y, 0); addShot(px - 10, y + 10, -9); addShot(px + 10, y + 10, 9);
                    break;
                default:                                  // 五向散射
                    addShot(px, y, 0); addShot(px - 16, y + 8, 0); addShot(px + 16, y + 8, 0);
                    addShot(px - 20, y + 14, -15); addShot(px + 20, y + 14, 15);
            }
            if (soundOn && sfx != null && random.nextInt(3) == 0) sfx.play(Sfx.SHOOT);
        }

        private void addShot(float x, float y, float deg) {
            Shot s = new Shot();
            double a = Math.toRadians(deg);
            s.x = x; s.y = y; s.vx = (float) (Math.sin(a) * 1150); s.vy = (float) (-Math.cos(a) * 1150); s.r = 8;
            shots.add(s);
        }

        private void enemyShot(float x, float y, float vx, float vy, float r) {
            Shot s = new Shot();
            s.x = x; s.y = y; s.vx = vx; s.vy = vy; s.r = r;
            enemyShots.add(s);
        }

        private float bulletSpeed() { return (230 + level * 15) * (baby ? BABY_BULLET_SPEED : 1) * tBulletSpeed(); }

        /** 敌人开火间隔：宝宝模式拉长一倍，子弹少很多。 */
        private float fireGap(float t) { return (baby ? t * BABY_FIRE_GAP : t) * tFireGap(); }

        private float hitR() { return baby ? 9 : PLAYER_HIT_R; }   // 宝宝模式判定再小一点，更容易躲开

        private void aimShot(float x, float y, float spreadDeg) {
            double a = Math.atan2(px - x, py - y) + Math.toRadians(spreadDeg);
            float sp = bulletSpeed();
            enemyShot(x, y, (float) (Math.sin(a) * sp), (float) (Math.cos(a) * sp), 11);
        }

        private void spawnLogic(float dt) {
            if (bossState == 0) {
                if (levelT < LEVEL_LEN) {
                    spawnT -= dt;
                    if (spawnT <= 0) {
                        spawnT = Math.max(1.3f, 2.8f - level * 0.2f) * (0.8f + random.nextFloat() * 0.4f)
                                * (baby ? BABY_SPAWN_GAP : 1) * tSpawnGap();
                        spawnWave();
                    }
                } else if (enemies.isEmpty()) {
                    bossState = 1; warnT = 2.4f;
                    sound(Sfx.WARN);
                }
            } else if (bossState == 1) {
                warnT -= dt;
                if (warnT <= 0) {
                    bossState = 2;
                    bossMaxHp = bossHp = Math.max(20, Math.round((baby ? 90 + (level - 1) * 35 : 140 + (level - 1) * 70) * tBossHp()));
                    bossX = W / 2; bossY = -160; bossT = 0; bossAttackT = 2.5f; bossPattern = 0;
                    bossEnterT = 0; bossSwayT = 0; bossBarT = 0; bossDieT = 0; bossKb = 0;
                    bossHpShown = bossHpTrail = bossMaxHp;
                }
            }
        }

        private Enemy newEnemy(int type, float x, float y) {
            Enemy e = new Enemy();
            e.type = type; e.x = x; e.baseX = x; e.y = y; e.lastX = x;
            int[] hp = {1, 2, 4, 12};
            e.maxHp = e.hp = hp[type] + (type >= 2 ? (level - 1) * 2 : (level - 1) / 2);
            e.hpShown = e.maxHp;
            e.vy = type == 0 ? 250 + level * 15 : type == 1 ? 170 : type == 2 ? 95 : 60;
            if (baby) e.vy *= BABY_ENEMY_SPEED;
            e.fireT = 1.0f + random.nextFloat() * 1.2f;
            // 入场弧线：从外侧斜着滑进自己的航线（扭扭飞本身就在摆，不用）
            if (type != 1) {
                float side = x < W / 2 ? -1 : 1;
                float start = Math.max(40, Math.min(W - 40, x + side * waveSwoop));
                e.swoop = start - x;
                e.x = start;
            }
            enemies.add(e);
            return e;
        }

        private void spawnWave() {
            float r = random.nextFloat();
            float cx = 150 + random.nextFloat() * (W - 300);
            waveSwoop = 50 + random.nextFloat() * 80;
            if (r < 0.28f) {                                       // 一字长蛇
                for (int i = 0; i < 5; i++) newEnemy(0, cx, -60 - i * 90);
            } else if (r < 0.5f) {                                 // V 字队形
                for (int i = -2; i <= 2; i++) newEnemy(0, cx + i * 70, -60 - Math.abs(i) * 70);
            } else if (r < 0.7f) {                                 // 扭扭飞
                for (int i = 0; i < 3; i++) newEnemy(1, cx, -60 - i * 120);
            } else if (r < 0.88f || levelT < 18) {                 // 会开火的
                newEnemy(2, cx, -60);
                if (level >= 2 && random.nextBoolean()) newEnemy(2, W - cx, -140);
            } else {                                               // 大家伙
                newEnemy(3, cx, -90);
            }
        }

        private void updateEnemies(float dt) {
            for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); ) {
                Enemy e = it.next();
                e.t += dt;
                if (e.flash > 0) e.flash -= dt;
                e.kb = Math.max(0, e.kb - dt * 9);
                if (e.y > -ENEMY_R[e.type]) e.inT += dt;     // 露头以后才开始算入场动画
                // 慢吞吞的飞碟 / 大家伙：先快速冲进场，再缓缓减速到巡航速度
                float boost = e.type >= 2 ? 1 + 1.5f * (1 - easeOutCubic(Math.min(1, e.inT / 1.2f))) : 1;
                e.y += e.vy * dt * boost * tEnemySpeed();
                if (e.type == 1) e.x = e.baseX + (float) Math.sin(e.t * 3) * 130;
                else e.x = e.baseX + e.swoop * (1 - easeOutCubic(Math.min(1, e.inT / 0.9f)));
                if (dt > 0) e.lean += ((e.x - e.lastX) / dt - e.lean) * Math.min(1, dt * 10);
                e.lastX = e.x;
                e.hpShown += (e.hp - e.hpShown) * Math.min(1, dt * 12);
                if (e.type >= 2) {
                    e.fireT -= dt;
                    if (e.fireT <= 0 && e.y > 40 && e.y < H * 0.7f) {
                        if (e.type == 2) { aimShot(e.x, e.y + 30, 0); e.fireT = fireGap(1.9f); }
                        else if (baby) { aimShot(e.x, e.y + 50, 0); e.fireT = fireGap(2.3f); }   // 宝宝模式大家伙只打一发
                        else { for (int k = -1; k <= 1; k++) aimShot(e.x, e.y + 50, k * 18); e.fireT = fireGap(2.3f); }
                    }
                }
                if (e.hp <= 0) { killEnemy(e); it.remove(); continue; }
                if (e.y > H + 100) { it.remove(); continue; }
                // 撞到玩家
                float rr = ENEMY_R[e.type] * 0.7f + hitR();
                if (invuln <= 0 && dist2(e.x, e.y, px, py) < rr * rr) {
                    e.hp -= 3;
                    playerHit();
                    if (e.hp <= 0) { killEnemy(e); it.remove(); continue; }
                }
                // 被子弹打
                for (Iterator<Shot> si = shots.iterator(); si.hasNext(); ) {
                    Shot s = si.next();
                    float r2 = ENEMY_R[e.type] + s.r;
                    if (dist2(s.x, s.y, e.x, e.y) < r2 * r2) {
                        si.remove();
                        e.hp--; e.flash = 0.12f; e.kb = 1;
                        if (hitSoundT <= 0) { sound(Sfx.HIT); hitSoundT = 0.06f; }
                        if (e.hp <= 0) break;
                    }
                }
                if (e.hp <= 0) { killEnemy(e); it.remove(); }
            }
        }

        private void killEnemy(Enemy e) {
            int pts = ENEMY_SCORE[e.type] * level;
            score += pts;
            int[] colors = {Color.rgb(239, 83, 80), Color.rgb(171, 71, 188), Color.rgb(255, 167, 38), Color.rgb(102, 187, 106)};
            burst(e.x, e.y, e.type == 3 ? 40 : 18, colors[e.type], e.type == 3 ? 9 : 6);
            burst(e.x, e.y, 8, Color.rgb(255, 238, 88), 5);
            float r = ENEMY_R[e.type];
            ring(e.x, e.y, r * 0.2f, r * 1.3f, 0.22f, 0, Color.rgb(255, 249, 196), true, 0);    // 中心闪光
            ring(e.x, e.y, r * 0.4f, r * 2.4f, 0.45f, 9, colors[e.type], false, 0);             // 冲击波
            pop(e.x, e.y - r, "+" + pts, Color.rgb(255, 179, 0), e.type == 3 ? 50 : 38);
            sound(Sfx.BOOM);
            float[] dropChance = {0.06f, 0.10f, 0.20f, 0.65f};
            if (random.nextFloat() < dropChance[e.type]) dropItem(e.x, e.y);
        }

        private void dropItem(float x, float y) {
            Item i = new Item();
            i.x = x; i.y = y;
            float r = random.nextFloat();
            i.type = r < 0.45f ? 0 : r < 0.70f ? 1 : r < 0.92f ? 2 : 3;
            items.add(i);
        }

        private void takeItem(Item it) {
            int type = it.type;
            sound(Sfx.POWER);
            String label;
            switch (type) {
                case 0:
                    if (power < 4) { power++; label = "火力 +1"; } else { score += 1000; label = "+1000"; }
                    break;
                case 1: shield = true; shieldT = 0; label = "护盾"; break;
                case 2: bombs = Math.min(5, bombs + 1); label = "炸弹 +1"; break;
                default: lives = Math.min(9, lives + 1); label = "生命 +1";
            }
            ring(it.x, it.y, 20, 90, 0.35f, 8, ITEM_COLOR[type], false, 0);
            pop(it.x, it.y - 40, label, ITEM_COLOR[type], 40);
        }

        private void playerHit() {
            if (invuln > 0) return;
            if (shield) {
                shield = false;
                invuln = baby ? 2.2f : 1.2f;
                burst(px, py, 14, Color.rgb(79, 195, 247), 5);
                ring(px, py, 62, 140, 0.4f, 8, Color.rgb(129, 212, 250), false, 0);   // 护盾碎开
                shake = Math.max(shake, 0.2f);
                sound(Sfx.HIT);
                return;
            }
            lives--;
            power = Math.max(baby ? 2 : 1, power - 1);   // 宝宝模式火力不掉到单发
            invuln = baby ? 3.6f : 2.2f;
            burst(px, py, 30, Color.rgb(79, 195, 247), 7);
            ring(px, py, 20, 70, 0.25f, 0, Color.WHITE, true, 0);
            ring(px, py, 30, 170, 0.5f, 10, Color.rgb(79, 195, 247), false, 0);
            shake = Math.max(shake, 0.35f);
            sound(Sfx.HURT);
            // 清掉身边的子弹，给一点喘息
            for (Iterator<Shot> it = enemyShots.iterator(); it.hasNext(); ) {
                Shot s = it.next();
                if (dist2(s.x, s.y, px, py) < 260 * 260) it.remove();
            }
            if (lives <= 0) gameOver();
        }

        private void updateBoss(float dt) {
            if (bossState != 2) return;
            bossT += dt;
            bossBarT = Math.min(1, bossBarT + dt / 0.5f);
            if (bossEnterT < 1) {   // 缓缓降下：easeOutCubic，越接近位置越慢
                bossEnterT = Math.min(1, bossEnterT + dt / BOSS_ENTER);
                bossY = bossEnterT >= 1 ? 280 : -160 + 440 * easeOutCubic(bossEnterT);
            } else {                // 左右巡游：摆幅慢慢放大，不会一下子跳开
                bossSwayT += dt;
                float ramp = easeInOutCubic(Math.min(1, bossSwayT / 1.5f));
                bossX = W / 2 + (float) Math.sin(bossSwayT * 0.7) * 250 * ramp;
            }
            bossHpShown += (Math.max(0, bossHp) - bossHpShown) * Math.min(1, dt * 12);
            bossHpTrail += (bossHpShown - bossHpTrail) * Math.min(1, dt * 2.5f);

            bossAttackT -= dt;
            if (bossAttackT <= 0 && bossY >= 280) {
                float sp = bulletSpeed();
                switch (bossPattern % 3) {
                    case 0:   // 扇形（宝宝模式只有 5 发）
                        for (int k = baby ? -2 : -3; k <= (baby ? 2 : 3); k++) {
                            double a = Math.toRadians(k * 11);
                            enemyShot(bossX, bossY + 80, (float) (Math.sin(a) * sp), (float) (Math.cos(a) * sp), 12);
                        }
                        break;
                    case 1:   // 瞄准三连
                        for (int k = -1; k <= 1; k++) aimShot(bossX + k * 70, bossY + 70, 0);
                        break;
                    default:  // 一圈
                        int n = baby ? 8 + level : 12 + level * 2;
                        for (int k = 0; k < n; k++) {
                            double a = 2 * Math.PI * k / n + bossT;
                            enemyShot(bossX, bossY, (float) (Math.sin(a) * sp * 0.8f), (float) (Math.cos(a) * sp * 0.8f), 11);
                        }
                }
                bossPattern++;
                bossAttackT = fireGap(Math.max(1.1f, 2.0f - level * 0.1f));
            }

            // 子弹打 Boss（机身椭圆近似）
            for (Iterator<Shot> it = shots.iterator(); it.hasNext(); ) {
                Shot s = it.next();
                float dx = (s.x - bossX) / 150f, dy = (s.y - bossY) / 75f;
                if (dx * dx + dy * dy < 1) {
                    it.remove();
                    bossHp--; bossFlash = 0.08f; bossKb = Math.min(1, bossKb + 0.35f);
                    if (hitSoundT <= 0) { sound(Sfx.HIT); hitSoundT = 0.07f; }
                }
            }
            // Boss 撞玩家
            float dx = (px - bossX) / 140f, dy = (py - bossY) / 70f;
            if (invuln <= 0 && dx * dx + dy * dy < 1) playerHit();

            if (bossHp <= 0) {
                bossState = 3;
                clearT = 2.2f;
                bossDieT = 0;
                score += 5000 * level;
                enemyShots.clear();
                for (int k = 0; k < 6; k++)
                    burst(bossX + (random.nextFloat() - 0.5f) * 240, bossY + (random.nextFloat() - 0.5f) * 100, 30,
                            k % 2 == 0 ? Color.rgb(255, 167, 38) : Color.rgb(239, 83, 80), 10);
                // 一连串错开的爆炸圈，最后一个大白圈
                for (int k = 0; k < 6; k++)
                    ring(bossX + (random.nextFloat() - 0.5f) * 260, bossY + (random.nextFloat() - 0.5f) * 110, 20, 130 + random.nextFloat() * 60,
                            0.45f, 10, k % 2 == 0 ? Color.rgb(255, 167, 38) : Color.rgb(239, 83, 80), false, k * 0.12f);
                ring(bossX, bossY, 60, 520, 0.8f, 18, Color.WHITE, false, 0.55f);
                ring(bossX, bossY, 40, 260, 0.45f, 0, Color.rgb(255, 249, 196), true, 0.55f);
                pop(bossX, bossY - 90, "+" + (5000 * level), Color.rgb(255, 213, 79), 64);
                shake = Math.max(shake, 0.8f);
                sound(Sfx.BIG_BOOM);
            }
        }

        private void burst(float x, float y, int n, int color, float size) {
            for (int i = 0; i < n && bits.size() < 600; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 80 + random.nextFloat() * 420;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.35f + random.nextFloat() * 0.45f;
                b.size = size * (0.6f + random.nextFloat() * 0.8f);
                b.color = color;
                bits.add(b);
            }
        }

        /** 冲击波 / 闪光：半径 r0→r1（easeOutCubic），边走边淡出；delay 秒后才出现。 */
        private void ring(float x, float y, float r0, float r1, float life, float width, int color, boolean fill, float delay) {
            if (rings.size() > 80) return;
            Ring r = new Ring();
            r.x = x; r.y = y; r.r0 = r0; r.r1 = r1; r.life = life; r.width = width; r.color = color; r.fill = fill; r.age = -delay;
            rings.add(r);
        }

        /** 飘字交给共享界面库：场地坐标换算成整屏虚拟坐标。 */
        private void pop(float x, float y, String str, int color, float size) {
            ui.fx.text((X(x) - ui.ox) / ui.s, (Y(y) - ui.oy) / ui.s, str, color, size * s / ui.s);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }
        private static int alpha(int color, float a) {
            return (color & 0x00FFFFFF) | ((int) (255 * Math.max(0, Math.min(1, a))) << 24);
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;   // 缩放、场地左上角
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.min(h / H, w * 0.6f / W);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            float us = Math.min(w / Ui.W, h / Ui.H);   // 界面库用整屏的 1600×900 虚拟坐标
            ui.frame(us, (w - Ui.W * us) / 2, (h - Ui.H * us) / 2, w, h);
            bg = new LinearGradient(0, 0, 0, h,
                    new int[]{Color.rgb(15, 32, 39), Color.rgb(32, 58, 67), Color.rgb(44, 83, 100)}, null, Shader.TileMode.CLAMP);
            space = new LinearGradient(0, oy, 0, oy + H * s,
                    new int[]{Color.rgb(8, 14, 30), Color.rgb(20, 30, 58), Color.rgb(34, 24, 60)}, null, Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(space);
            rect.set(X(0), Y(0), X(W), Y(H));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            paint.setShader(null);

            c.save();
            c.clipRect(rect);
            // 屏幕震动只晃场地，侧栏不动
            if (shake > 0) {
                float k = Math.min(1, shake / 0.4f) * 18 * s;
                c.translate((random.nextFloat() - 0.5f) * k, (random.nextFloat() - 0.5f) * k);
            }
            for (float[] st : stars) {
                paint.setColor(Color.argb(90 + (int) st[2] * 60, 255, 255, 255));
                c.drawCircle(X(st[0]), Y(st[1]), (1.5f + st[2]) * s, paint);
            }
            for (Item i : items) drawItem(c, i);
            for (Enemy e : enemies) drawEnemy(c, e);
            if (bossState == 2 || (bossState == 3 && bossDieT < BOSS_DIE)) drawBoss(c);
            paint.setColor(Color.rgb(178, 255, 89));
            for (Shot sh : shots) {
                rect.set(X(sh.x - 4), Y(sh.y - 16), X(sh.x + 4), Y(sh.y + 16));
                c.drawRoundRect(rect, 4 * s, 4 * s, paint);
            }
            for (Shot sh : enemyShots) {
                paint.setColor(Color.argb(90, 255, 64, 129));
                c.drawCircle(X(sh.x), Y(sh.y), sh.r * 1.8f * s, paint);
                paint.setColor(Color.rgb(255, 128, 171));
                c.drawCircle(X(sh.x), Y(sh.y), sh.r * s, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(X(sh.x), Y(sh.y), sh.r * 0.45f * s, paint);
            }
            if (state != OVER) {
                if (invuln > 0) {   // 无敌时间：平滑地一明一暗（不再硬闪）
                    float a = 0.25f + 0.75f * (0.5f + 0.5f * (float) Math.cos(invuln * Math.PI * 10));
                    int sc = c.saveLayerAlpha(X(px - 90), Y(py - 110), X(px + 90), Y(py + 110), (int) (255 * a));
                    drawPlayer(c);
                    c.restoreToCount(sc);
                } else drawPlayer(c);
            }
            for (Bit b : bits) {   // 碎片：边飞边缩小、淡出
                float f = Math.max(0, b.life / b.max);
                paint.setColor(alpha(b.color, f));
                c.drawCircle(X(b.x), Y(b.y), b.size * s * (0.35f + 0.65f * easeOutCubic(f)), paint);
            }
            drawRings(c);
            if (bossState == 1) drawWarning(c);
            if (bossState == 3) banner(c, "击破！", Color.rgb(255, 213, 79), bossDieT - 0.3f, 1.5f, H * 0.42f, 96);
            if (state == PLAY && bannerT < 1.8f) banner(c, "第 " + level + " 关", Color.rgb(178, 255, 89), bannerT, 1.4f, H * 0.40f, 88);
            if (bombFlash > 0) {   // 炸弹白闪：一开始最亮，迅速淡出
                float a = bombFlash / 0.5f;
                paint.setColor(Color.argb((int) (200 * a * a), 255, 255, 255));
                rect.set(X(0), Y(0), X(W), Y(H));
                c.drawRect(rect, paint);
            }
            c.restore();

            ui.fx.draw(c);
            if (bossState == 2 || (bossState == 3 && bossDieT < 0.8f)) drawBossBar(c);
            drawSide(c);
            if (state != PLAY && cardT > 0) drawCard(c);
            Tune.draw(c, w, h);
        }

        private void drawRings(Canvas c) {
            for (Ring r : rings) {
                if (r.age < 0) continue;
                float t = r.age / r.life, e = easeOutCubic(t);
                float rad = (r.r0 + (r.r1 - r.r0) * e) * s;
                if (r.fill) {
                    paint.setColor(alpha(r.color, (1 - t) * (1 - t) * 0.85f));
                    c.drawCircle(X(r.x), Y(r.y), rad, paint);
                } else {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(Math.max(1, r.width * (1 - e * 0.8f) * s));
                    paint.setColor(alpha(r.color, 1 - easeInCubic(t)));
                    c.drawCircle(X(r.x), Y(r.y), rad, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
        }

        /** 横幅：easeOutBack 弹出，停一会儿，再淡出（age 是出现以来的秒数）。 */
        private void banner(Canvas c, String str, int color, float age, float hold, float y, float size) {
            if (age < 0) return;
            float k = easeOutBack(Math.min(1, age / 0.4f));
            float a = age < hold ? 1 : 1 - (age - hold) / 0.4f;
            if (a <= 0) return;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(size * s);
            c.save();
            c.scale(k, k, X(W / 2), Y(y));
            text.setColor(alpha(Color.BLACK, a * 0.45f));
            c.drawText(str, X(W / 2) + 4 * s, Y(y) + 5 * s, text);
            text.setColor(alpha(color, a));
            c.drawText(str, X(W / 2), Y(y), text);
            c.restore();
        }

        /** Boss 警告：红光一呼一吸，文字 easeOutBack 弹出，结束前淡出。 */
        private void drawWarning(Canvas c) {
            float age = 2.4f - warnT;
            float a = warnT < 0.35f ? warnT / 0.35f : 1;
            float breath = 0.5f + 0.5f * (float) Math.cos(age * Math.PI * 4);
            paint.setColor(Color.argb((int) (55 * breath * a), 255, 23, 68));
            rect.set(X(0), Y(0), X(W), Y(H));
            c.drawRect(rect, paint);
            // 上下两条警示带
            paint.setColor(Color.argb((int) (150 * a), 183, 28, 28));
            float bandK = easeOutCubic(Math.min(1, age / 0.35f));
            rect.set(X(0), Y(H * 0.40f - 140), X(W * bandK), Y(H * 0.40f - 124));
            c.drawRect(rect, paint);
            rect.set(X(W * (1 - bandK)), Y(H * 0.40f + 112), X(W), Y(H * 0.40f + 128));
            c.drawRect(rect, paint);
            float k = easeOutBack(Math.min(1, age / 0.45f)) * (1 + 0.04f * breath);
            text.setTextAlign(Paint.Align.CENTER);
            c.save();
            c.scale(k, k, X(W / 2), Y(H * 0.40f));
            text.setColor(alpha(Color.rgb(255, 82, 82), a * (0.7f + 0.3f * breath)));
            text.setTextSize(90 * s);
            c.drawText("警告！", X(W / 2), Y(H * 0.40f), text);
            text.setTextSize(52 * s);
            c.drawText("大魔王来袭", X(W / 2), Y(H * 0.40f + 80), text);
            c.restore();
        }

        /** Boss 血条：滑下来淡入，掉血时先快后慢地缩短，后面跟一条浅色“残血”慢慢追上。 */
        private void drawBossBar(Canvas c) {
            float bw = W * 0.8f;
            float in = easeOutCubic(bossBarT);
            float a = in;
            if (bossState == 3) a *= 1 - Math.min(1, bossDieT / 0.8f);
            float dy = -40 * (1 - in);
            paint.setColor(alpha(Color.BLACK, a * 0.47f));
            rect.set(X(W / 2 - bw / 2), Y(30 + dy), X(W / 2 + bw / 2), Y(56 + dy));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            float trail = bossState == 3 ? 0 : bossHpTrail, shown = bossState == 3 ? 0 : bossHpShown;
            paint.setColor(alpha(Color.rgb(255, 205, 210), a * 0.8f));
            rect.set(X(W / 2 - bw / 2), Y(30 + dy), X(W / 2 - bw / 2 + bw * Math.max(0, trail) / bossMaxHp), Y(56 + dy));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            paint.setColor(alpha(Color.rgb(239, 83, 80), a));
            rect.set(X(W / 2 - bw / 2), Y(30 + dy), X(W / 2 - bw / 2 + bw * Math.max(0, shown) / bossMaxHp), Y(56 + dy));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
        }

        private void drawPlayer(Canvas c) {
            float bank = Math.max(-1, Math.min(1, vx / PLAYER_SPEED));   // 左右移动时机身倾斜
            float climb = -vy / PLAYER_SPEED;                            // 往上飞尾焰拉长，往下飞变短
            c.save();
            c.translate(X(px), Y(py));
            c.scale(s, s);
            c.rotate(bank * 9);
            c.scale(1 - 0.2f * Math.abs(bank), 1);
            // 尾焰：两层（外焰半透明、内焰亮黄），长度带一点随机抖动
            float t = SystemClock.uptimeMillis() / 40f;
            float flicker = (float) Math.sin(t) * 5 + (float) Math.sin(t * 2.7f) * 3 + random.nextFloat() * 3;
            float flame = 16 + flicker + climb * 12;
            path.reset();
            path.moveTo(-12, 28); path.lineTo(0, 48 + flame * 1.25f); path.lineTo(12, 28); path.close();
            paint.setColor(Color.argb(130, 255, 112, 67));
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(-9, 30); path.lineTo(0, 44 + flame); path.lineTo(9, 30); path.close();
            paint.setColor(Color.rgb(255, 167, 38));
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(-4, 30); path.lineTo(0, 38 + flame * 0.6f); path.lineTo(4, 30); path.close();
            paint.setColor(Color.rgb(255, 245, 157));
            c.drawPath(path, paint);
            // 机身
            path.reset();
            path.moveTo(0, -52); path.lineTo(12, -12); path.lineTo(46, 20); path.lineTo(46, 32);
            path.lineTo(14, 24); path.lineTo(0, 34); path.lineTo(-14, 24); path.lineTo(-46, 32);
            path.lineTo(-46, 20); path.lineTo(-12, -12); path.close();
            c.drawPath(path, ol);
            paint.setColor(Color.rgb(79, 195, 247));
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(2, 136, 209));   // 机翼下半边暗一点
            rect.set(-46, 18, -38, 36); c.drawRect(rect, paint);
            rect.set(38, 18, 46, 36); c.drawRect(rect, paint);
            rect.set(-30, 20, 30, 26); c.drawRect(rect, paint);
            // 驾驶舱
            rect.set(-7, -26, 7, 4); c.drawOval(rect, ol);
            paint.setColor(Color.rgb(225, 245, 254));
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawCircle(-4, -38, 3, paint);
            c.restore();
            if (shield) {   // 护盾：拿到时 easeOutBack 弹开，平时轻轻呼吸
                float k = easeOutBack(Math.min(1, shieldT / 0.35f)) * (1 + 0.03f * (float) Math.sin(shieldT * 4));
                float r = 62 * k * s;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5 * s);
                paint.setColor(Color.argb(170, 79, 195, 247));
                c.drawCircle(X(px), Y(py), r, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(40, 79, 195, 247));
                c.drawCircle(X(px), Y(py), r, paint);
            }
        }

        private void drawEnemy(Canvas c, Enemy e) {
            float fl = Math.max(0, Math.min(1, e.flash / 0.12f));   // 受击白光，慢慢褪回原色
            c.save();
            c.translate(X(e.x), Y(e.y - e.kb * 10));                  // 受击时往后一顶（只是画面，判定不变）
            c.scale(s * (1 + 0.1f * e.kb), s * (1 - 0.08f * e.kb));
            c.rotate(Math.max(-18, Math.min(18, -e.lean * 0.04f)));   // 横着飞时倾斜
            path.reset();
            switch (e.type) {
                case 0:   // 红色飞镖
                    path.moveTo(0, 34); path.lineTo(28, -20); path.lineTo(0, -6); path.lineTo(-28, -20); path.close();
                    c.drawPath(path, ol);
                    paint.setColor(mix(Color.rgb(239, 83, 80), Color.WHITE, fl));
                    c.drawPath(path, paint);
                    paint.setColor(mix(Color.rgb(198, 40, 40), Color.WHITE, fl));
                    c.drawCircle(0, 18, 5, paint);
                    paint.setColor(Color.rgb(255, 205, 210));
                    c.drawCircle(0, 6, 6, paint);
                    paint.setColor(Color.argb(170, 255, 255, 255));
                    c.drawCircle(-14, -12, 3.5f, paint);
                    break;
                case 1:   // 紫色菱形
                    path.moveTo(0, -30); path.lineTo(32, 0); path.lineTo(0, 30); path.lineTo(-32, 0); path.close();
                    c.drawPath(path, ol);
                    paint.setColor(mix(Color.rgb(171, 71, 188), Color.WHITE, fl));
                    c.drawPath(path, paint);
                    path.reset();   // 下半边暗一点
                    path.moveTo(32, 0); path.lineTo(0, 30); path.lineTo(-32, 0); path.close();
                    paint.setColor(mix(Color.rgb(123, 31, 162), Color.WHITE, fl));
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(225, 190, 231));
                    c.drawCircle(0, 0, 9, paint);
                    paint.setColor(Color.argb(170, 255, 255, 255));
                    c.drawCircle(-8, -14, 4, paint);
                    break;
                case 2:   // 橙色飞碟
                    rect.set(-18, -30, 18, 2); c.drawOval(rect, ol);
                    rect.set(-42, -14, 42, 18); c.drawOval(rect, ol);
                    paint.setColor(mix(Color.rgb(255, 167, 38), Color.WHITE, fl));
                    c.drawOval(rect, paint);
                    paint.setColor(mix(Color.rgb(239, 108, 0), Color.WHITE, fl));
                    rect.set(-38, 4, 38, 18); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(255, 224, 178));
                    rect.set(-18, -30, 18, 2); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(190, 255, 255, 255));
                    c.drawCircle(-7, -20, 4, paint);
                    paint.setColor(Color.rgb(230, 81, 0));
                    for (int k = -2; k <= 2; k++) c.drawCircle(k * 15, 6, 4, paint);
                    break;
                default:  // 绿色大家伙
                    rect.set(-40, 10, -26, 46); c.drawRect(rect, ol);
                    rect.set(26, 10, 40, 46); c.drawRect(rect, ol);
                    path.moveTo(-62, -30); path.lineTo(62, -30); path.lineTo(48, 26); path.lineTo(0, 50); path.lineTo(-48, 26); path.close();
                    c.drawPath(path, ol);
                    paint.setColor(mix(Color.rgb(102, 187, 106), Color.WHITE, fl));
                    c.drawPath(path, paint);
                    paint.setColor(mix(Color.rgb(67, 160, 71), Color.WHITE, fl));
                    rect.set(-52, 14, 52, 30); c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(46, 125, 50));
                    rect.set(-40, 10, -26, 46); c.drawRect(rect, paint);
                    rect.set(26, 10, 40, 46); c.drawRect(rect, paint);
                    rect.set(-16, -18, 16, 10); c.drawOval(rect, ol);
                    paint.setColor(Color.rgb(200, 230, 201));
                    c.drawOval(rect, paint);
                    paint.setColor(Color.argb(170, 255, 255, 255));
                    rect.set(-46, -24, -10, -18); c.drawRoundRect(rect, 3, 3, paint);
            }
            c.restore();
            if (e.maxHp > 3 && e.hpShown < e.maxHp - 0.01f) {   // 血厚的敌人显示小血条（平滑缩短）
                float bw = ENEMY_R[e.type] * 1.6f;
                paint.setColor(Color.argb(120, 0, 0, 0));
                rect.set(X(e.x - bw / 2), Y(e.y - ENEMY_R[e.type] - 20), X(e.x + bw / 2), Y(e.y - ENEMY_R[e.type] - 12));
                c.drawRect(rect, paint);
                paint.setColor(Color.rgb(178, 255, 89));
                rect.set(X(e.x - bw / 2), Y(e.y - ENEMY_R[e.type] - 20), X(e.x - bw / 2 + bw * Math.max(0, e.hpShown) / e.maxHp), Y(e.y - ENEMY_R[e.type] - 12));
                c.drawRect(rect, paint);
            }
        }

        private void drawBoss(Canvas c) {
            float fl = Math.max(0, Math.min(1, bossFlash / 0.08f));
            float k = 1, a = 1, jx = 0, jy = 0;
            if (bossState == 3) {   // 被打爆：抖动、发白、缩小并淡出
                float t = Math.min(1, bossDieT / BOSS_DIE);
                k = 1 - 0.6f * easeInCubic(t);
                a = 1 - easeInCubic(t);
                fl = Math.max(fl, 0.5f + 0.5f * (float) Math.sin(bossDieT * 40));
                jx = (random.nextFloat() - 0.5f) * 16 * (1 - t);
                jy = (random.nextFloat() - 0.5f) * 16 * (1 - t);
            }
            int sc = a < 1 ? c.saveLayerAlpha(X(bossX - 200), Y(bossY - 120), X(bossX + 200), Y(bossY + 130), (int) (255 * a)) : c.save();
            c.translate(X(bossX + jx), Y(bossY + jy - bossKb * 8));
            c.scale(s * k * (1 + 0.03f * bossKb), s * k * (1 - 0.03f * bossKb));
            // 机翼
            path.reset();
            path.moveTo(-60, -20); path.lineTo(-170, 10); path.lineTo(-150, 50); path.lineTo(-50, 40); path.close();
            path.moveTo(60, -20); path.lineTo(170, 10); path.lineTo(150, 50); path.lineTo(50, 40); path.close();
            ol.setStrokeWidth(9);
            c.drawPath(path, ol);
            paint.setColor(mix(Color.rgb(94, 53, 177), Color.WHITE, fl));
            c.drawPath(path, paint);
            // 炮口
            rect.set(-60, 50, -40, 96); c.drawRect(rect, ol);
            rect.set(40, 50, 60, 96); c.drawRect(rect, ol);
            rect.set(-10, 60, 10, 104); c.drawRect(rect, ol);
            paint.setColor(Color.rgb(74, 20, 140));
            rect.set(-60, 50, -40, 96); c.drawRect(rect, paint);
            rect.set(40, 50, 60, 96); c.drawRect(rect, paint);
            rect.set(-10, 60, 10, 104); c.drawRect(rect, paint);
            // 机身：深色描边 + 下半边暗 + 高光
            path.reset();
            path.moveTo(-80, -60); path.lineTo(80, -60); path.lineTo(110, 10); path.lineTo(40, 80); path.lineTo(-40, 80); path.lineTo(-110, 10); path.close();
            c.drawPath(path, ol);
            ol.setStrokeWidth(6);
            paint.setColor(mix(Color.rgb(123, 31, 162), Color.WHITE, fl));
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(-104, 24); path.lineTo(104, 24); path.lineTo(40, 80); path.lineTo(-40, 80); path.close();
            paint.setColor(mix(Color.rgb(94, 25, 140), Color.WHITE, fl));
            c.drawPath(path, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));
            rect.set(-66, -52, 20, -42); c.drawRoundRect(rect, 5, 5, paint);
            // 眼睛
            float blink = (float) (0.6 + 0.4 * Math.sin(bossT * 6));
            paint.setColor(Color.argb((int) (255 * blink), 255, 82, 82));
            c.drawCircle(-34, -8, 14, paint);
            c.drawCircle(34, -8, 14, paint);
            paint.setColor(Color.rgb(255, 235, 238));
            c.drawCircle(-34, -8, 5, paint);
            c.drawCircle(34, -8, 5, paint);
            c.restoreToCount(sc);
        }

        private void drawItem(Canvas c, Item i) {
            // 掉落时 easeOutBack 弹出来，之后上下轻轻浮动、一胀一缩
            float pop = easeOutBack(Math.min(1, i.t / 0.35f));
            float pulse = pop * (1 + 0.08f * (float) Math.sin(i.t * 8));
            float bob = (float) Math.sin(i.t * 4) * 6;
            float x = X(i.x), y = Y(i.y + bob);
            paint.setColor(Color.argb(70, 255, 255, 255));
            c.drawCircle(x, y, 38 * pulse * s, paint);
            ui.p.setColor(Toon.OUTLINE);
            c.drawCircle(x, y, 31 * pulse * s, ui.p);
            paint.setColor(ITEM_COLOR[i.type]);
            c.drawCircle(x, y, 28 * pulse * s, paint);
            paint.setColor(Toon.dark(ITEM_COLOR[i.type], 0.8f));
            c.save();
            c.clipRect(x - 30 * pulse * s, y + 8 * pulse * s, x + 30 * pulse * s, y + 30 * pulse * s);
            c.drawCircle(x, y, 28 * pulse * s, paint);
            c.restore();
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(x - 10 * pulse * s, y - 12 * pulse * s, 5 * pulse * s, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(34 * s * pop);
            text.setColor(Color.WHITE);
            c.drawText(ITEM_LABEL[i.type], x, y + 12 * s * pop, text);
        }

        private float pb(int i) { return hudPulse[i]; }

        /** 侧栏：共享界面库的固定宽度胶囊（整屏虚拟坐标），数字变化不晃。 */
        private void drawSide(Canvas c) {
            float left = (ox - ui.ox) / ui.s, right = (ox + W * s - ui.ox) / ui.s;   // 场地左右边在界面坐标里的位置
            float pw = Math.min(330, Math.max(240, left - 40));
            float lx = left / 2 - pw / 2, rx = (right + Ui.W) / 2 - pw / 2;
            ui.pill(c, lx, 148, pw, "⭐", "得分 " + Math.round(shownScore), Color.rgb(255, 159, 67), pb(0));
            ui.pill(c, lx, 310, pw, "🏆", "最高 " + best, Color.rgb(255, 179, 0), 0);
            ui.pill(c, lx, 472, pw, "🚩", "第 " + level + " 关", Color.rgb(102, 187, 106), pb(4));
            ui.pill(c, rx, 148, pw, "❤", "生命 " + Math.max(0, lives), Color.rgb(255, 92, 138), pb(1));
            ui.pill(c, rx, 310, pw, "💣", "炸弹 " + bombs, Color.rgb(239, 83, 80), pb(2));
            String[] pwr = {"", "单发", "双发", "三向", "散射"};
            ui.pill(c, rx, 472, pw, shield ? "🛡" : "🔥", "火力 " + pwr[Math.max(1, Math.min(4, power))], Color.rgb(66, 165, 245), pb(3));
            if (baby) ui.pill(c, lx, 40, pw, "👶", "宝宝模式", Color.rgb(126, 140, 224), 0);
            int hc = Color.argb(170, 255, 255, 255);
            ui.center(c, "方向键移动 · 自动开火", lx + pw / 2, 640, 26, hc);
            ui.center(c, "OK 扔炸弹 · 返回 暂停", lx + pw / 2, 682, 26, hc);
            ui.center(c, "P 火力  S 护盾", rx + pw / 2, 640, 26, hc);
            ui.center(c, "B 炸弹  ♥ 生命", rx + pw / 2, 682, 26, hc);
        }

        /** 菜单 / 暂停 / 过关 / 结算卡片：共享界面库（遮罩淡入 + 升起 + 回弹放大），左下角站着小飞行员。 */
        private void drawCard(Canvas c) {
            String title, sub = null, l1 = null, hint;
            int tc = Color.rgb(30, 136, 229);
            switch (state) {
                case TITLE:
                    title = "星空战机"; sub = "躲开子弹，打败每一关的大魔王！";
                    l1 = "方向键移动 · 自动开火 · OK 扔炸弹"; hint = "按 OK 键起飞"; break;
                case PAUSE:
                    title = "暂停"; tc = Color.rgb(255, 143, 0);
                    l1 = "◀ 重新开始"; hint = "按 OK 键继续"; break;
                case CLEAR:
                    title = "打败大魔王！"; tc = Color.rgb(67, 160, 71); sub = "得分 " + score;
                    l1 = "下一关敌人会更多哦"; hint = "按 OK 键进入第 " + (level + 1) + " 关"; break;
                default:
                    title = "差一点点！"; tc = Color.rgb(255, 143, 0); sub = score + " 分 · 第 " + level + " 关";
                    l1 = newRecord ? "新纪录！" : null; hint = "真棒，按 OK 再来一次吧！"; break;
            }
            float cw = 840, ch = 540, y = Ui.H / 2 - ch / 2;
            ui.beginCard(c, cardT, cw, ch, tc);
            ui.title(c, title, 800, y + 125, state == TITLE ? 84 : 70, tc);
            if (sub != null) ui.center(c, sub, 800, y + 200, state == TITLE ? 34 : 42, state == TITLE ? Color.rgb(109, 90, 99) : Color.rgb(255, 143, 0));
            if (l1 != null) ui.center(c, l1, 800, y + 265, 30, state == OVER ? Color.rgb(255, 87, 34) : Color.rgb(141, 123, 131));
            ui.button(c, 840, y + 370, Math.max(360, hint.length() * 40 + 40), 80, hint, Color.rgb(76, 175, 80),
                    0.6f + 0.4f * (float) Math.sin(SystemClock.uptimeMillis() / 250.0));
            ui.hints(c, y + 478, "▲ " + (musicOn ? "🎵" : "🔇"), "▼ " + (soundOn ? "🔊" : "🔈"), "返回 退出");
            pilot.draw(c, ui.X(800 - cw / 2 + 85), ui.Y(y + ch - 105), 175 * ui.s);
            ui.endCard(c);
        }
    }
}
