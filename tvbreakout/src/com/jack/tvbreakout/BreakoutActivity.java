package com.jack.tvbreakout;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * 电视遥控器版打砖块。
 * 左右键移动挡板（按住持续移动），OK 键发球 / 暂停 / 继续；菜单里 ◀▶ 无作用，▲ 开关音乐，▼ 开关音效。
 * 为小朋友调简单：挡板宽、球慢、5 条命；4 个关卡循环，每轮球速略快。
 * 道具：长（挡板变长）、多（多两个球）、慢（球变慢）、命（加一条命）。
 * 宝宝模式（KidCare.baby()）：球更慢、挡板更宽、8 条命，底部还有一张会发光的“护网”，每关能兜住 3 次掉下去的球。
 */
public class BreakoutActivity extends Activity {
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
        game.pauseIfPlaying();
    }

    @Override
    protected void onResume() {
        super.onResume();
        KidCare.resume(this);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (game.keyDown(keyCode, event.getRepeatCount())) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (game.keyUp(keyCode)) return true;
        return super.onKeyUp(keyCode, event);
    }

    // ---- 手柄：把十字键（HAT）和左摇杆转成方向键按下/抬起，保证不依赖系统的自动转换 ----
    private int padDir = -1;   // 0 上 1 右 2 下 3 左
    private static final int[] PAD_KEYS = {
            android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
            android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
        if ((e.getSource() & android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK
                && e.getAction() == android.view.MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(android.view.MotionEvent.AXIS_HAT_X);
            float y = e.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) {
                x = e.getAxisValue(android.view.MotionEvent.AXIS_X);
                y = e.getAxisValue(android.view.MotionEvent.AXIS_Y);
            }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f)
                dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) {
                if (padDir >= 0) onKeyUp(PAD_KEYS[padDir],
                        new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, PAD_KEYS[padDir]));
                if (dir >= 0) onKeyDown(PAD_KEYS[dir],
                        new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, PAD_KEYS[dir]));
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }


    static class GameView extends View implements Choreographer.FrameCallback {
        // 逻辑坐标：1600 × 900，绘制时按屏幕缩放
        private static final float W = 1600, H = 900, TOP = 110;
        private static final int COLS = 12;
        private static final float BX = 80, BY = 150, BW = 120, BH = 44, GAP = 8;
        private static final float PADDLE_Y = 830, PADDLE_H = 24, PADDLE_W = 250, PADDLE_W_LONG = 380;
        private static final float PADDLE_SPEED = 1150, BALL_R = 13;
        private static final int LIVES = 5;
        // 宝宝模式：挡板更宽、命更多、底部护网每关兜 3 次
        private static final float BABY_PADDLE_W = 340, BABY_PADDLE_W_LONG = 470;
        private static final int BABY_LIVES = 8, NET_USES = 3;
        private static final float NET_Y = 874;

        private static final int TITLE = 0, SERVE = 1, PLAY = 2, PAUSED = 3, CLEAR = 4, OVER = 5;

        private static final int[] ROW_COLORS = {
                Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 238, 88),
                Color.rgb(102, 187, 106), Color.rgb(38, 198, 218), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};

        /** 关卡布局：'.' 空，'1' 普通砖，'2' 硬砖（两下）。 */
        private static final String[][] LEVELS = {
                {"111111111111", "111111111111", "111111111111", "111111111111", "111111111111"},
                {".....11.....", "....1111....", "...111111...", "..11111111..", ".1111111111.", "222222222222"},
                {"1.1.1.1.1.1.", ".2.2.2.2.2.2", "1.1.1.1.1.1.", ".2.2.2.2.2.2", "1.1.1.1.1.1.", ".1.1.1.1.1.1"},
                {"..11....11..", ".1111..1111.", "111111111111", "112111111211", ".1111111111.", "..11111111..", "....1111...."},
        };
        private static final String[] LEVEL_NAMES = {"整整齐齐", "金字塔", "棋盘格", "大爱心"};

        /** hitT：上次反弹后的时间（压扁回弹用），nAng：反弹面法线方向（0 水平，90 竖直），born：出现后的时间。 */
        static final class Ball { float x, y, vx, vy, hitT = 9, nAng, born = 9; }
        static final class Power { float x, y, age; int type; }
        static final class Bit { float x, y, vx, vy, life; int color; }
        /** 打碎的砖块：缩小、旋转、往下掉并淡出。 */
        static final class Dead { float x, y, vx, vy, rot, vr, t; int color; boolean hard; }
        /** 飘字：弹出 → 减速上浮 → 淡出。 */
        static final class Pop { float x, y, age, life; String s; int color; }

        private static final String[] POWER_LABEL = {"长", "多", "慢", "命"};
        private static final String[] POWER_POP = {"挡板变长！", "多球！", "慢一点～", "+1 ♥"};
        private static final int[] POWER_COLOR = {
                Color.rgb(124, 179, 66), Color.rgb(171, 71, 188), Color.rgb(41, 182, 246), Color.rgb(239, 83, 80)};

        private final int[][] bricks = new int[7][COLS];   // 剩余血量，0 = 没有
        private final float[][] brickT = new float[7][COLS];   // 硬砖被打第一下后的时间（抖一下 + 闪白）
        private final ArrayList<Ball> balls = new ArrayList<>();
        private final ArrayList<Power> powers = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Dead> deads = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final boolean baby = KidCare.baby();
        private final String bestKey = baby ? "best_baby" : "best";   // 宝宝模式单独记最高分

        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn;

        private int state = TITLE;
        private int level;            // 从 0 开始，一直累加；布局 = level % 4
        private int lives, score, best;
        private boolean newRecord;
        private float paddleX = W / 2;
        private float pv;             // 挡板速度：按住加速，松手滑一小段再停
        private float wideTime, slowTime;
        private boolean leftHeld, rightHeld;
        private long lastFrame;
        private boolean frameScheduled;
        private Shader bg;
        private int bgH = -1;
        private Shader paddleShader;
        private float paddleShaderS = -1;

        // 动画计时
        private float cardT;                       // 弹窗出现进度 0→1（easeOutBack）
        private float shownScore, scorePulse;      // 分数滚动 + 小幅弹一下
        private float shownPW = PADDLE_W;          // 画出来的挡板宽度（变长 / 变短时平滑过渡）
        private float paddleHitT = 9;              // 球打到挡板后的时间（挡板压扁回弹）
        private float shake, flash;                // 丢命：挡板抖动 + 红闪
        private float introT = 9;                  // 新关卡砖块依次落下
        private float serveT = 9, serveFrom;       // 发球前挡板缓缓滑回中间
        private float hintT = 9;                   // 发球提示淡入
        private float heartC = LIVES, lostT = 9, gainT = 9;   // 红心：位置平滑、丢一颗缩小淡出、加一颗弹出
        private float wideK, slowK;                // 道具计时胶囊弹出 / 收起
        // 宝宝模式护网：剩余次数、出现进度（0→1）、被球撞到后的时间（波动 + 闪亮）
        private int netUses;
        private float netHitX = W / 2;
        private float netK, netHitT = 9, netUseT = 9;
        private Shader netShader;
        private float netShaderS = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("breakout", Context.MODE_PRIVATE);
            best = prefs.getInt(bestKey, 0);
            shownPW = basePW();
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字：1 和 8 一样宽，分数变化时 HUD 不抖
            setFocusable(true);
            newGame();
            state = TITLE;
            cardT = 0;
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            level = 0;
            lives = startLives();
            score = 0;
            shownScore = 0;
            newRecord = false;
            heartC = lives; lostT = 9; gainT = 9;
            pops.clear();
            loadLevel();
        }

        private void loadLevel() {
            String[] rows = LEVELS[level % LEVELS.length];
            for (int r = 0; r < 7; r++)
                for (int c = 0; c < COLS; c++) {
                    bricks[r][c] = r < rows.length ? (rows[r].charAt(c) == '.' ? 0 : rows[r].charAt(c) - '0') : 0;
                    brickT[r][c] = 9;
                }
            powers.clear();
            bits.clear();
            deads.clear();
            wideTime = slowTime = 0;
            netUses = baby ? NET_USES : 0;   // 每关重新补满护网
            netUseT = 9;
            introT = 0;   // 砖块从上方依次落下
            serve();
        }

        private void serve() {
            balls.clear();
            Ball b = new Ball();
            b.born = 0;
            balls.add(b);
            // 原来是直接把挡板放回中间；现在从当前位置缓缓滑回中间（玩家一按方向键就停止自动回中）
            serveFrom = paddleX;
            serveT = 0;
            pv = 0;
            hintT = 0;
            stickBall(b);
            state = SERVE;
        }

        private void stickBall(Ball b) {
            b.x = paddleX;
            b.y = PADDLE_Y - BALL_R - 1;
            b.vx = b.vy = 0;
        }

        /** 基础球速：每过一轮四关快 12%，每打掉一块砖略微加快，最多快到 1.5 倍。 */
        private float baseSpeed() {
            if (baby) {   // 宝宝模式：慢很多，每轮只快 6%，上限也低
                float s = 360f * (1f + 0.06f * (level / LEVELS.length));
                return Math.min(s, 460f);
            }
            float s = 520f * (1f + 0.12f * (level / LEVELS.length));
            return Math.min(s, 780f);
        }

        private int startLives() { return baby ? BABY_LIVES : LIVES; }
        private float basePW() { return baby ? BABY_PADDLE_W : PADDLE_W; }

        private void launch() {
            Ball b = balls.get(0);
            double a = Math.toRadians(-20 + random.nextInt(40));
            float s = baseSpeed();
            b.vx = (float) (Math.sin(a) * s);
            b.vy = (float) (-Math.cos(a) * s);
            b.hitT = 0; b.nAng = 90;   // 发球时也压扁弹一下
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.resume();
        }

        void pauseIfPlaying() {
            if (state == PLAY || state == SERVE) {
                resumeState = state;   // 记住暂停前是在发球还是在打
                state = PAUSED;
                cardT = 0;
                leftHeld = rightHeld = false;
                pv = 0;
                if (music != null) music.pause();
                invalidate();
            }
        }

        private int resumeState = SERVE;

        private void togglePause() {
            if (state == PLAY || state == SERVE) {
                pauseIfPlaying();
                sound(Sfx.CLICK);
            } else if (state == PAUSED) {
                state = resumeState;
                sound(Sfx.CLICK);
                if (musicOn && music != null && state == PLAY) music.resume();
                kick();
            }
        }

        private void loseLife() {
            lives--;
            lostT = 0; shake = 0.45f; flash = 1;
            pop(paddleX, PADDLE_Y - 70, "-1 ♥", Color.rgb(255, 82, 82));
            sound(Sfx.LOSE);
            if (lives <= 0) {
                state = OVER;
                cardT = -0.35f;   // 先看一下挡板抖动，再弹出结算
                if (music != null) music.pause();
                if (score > best) {
                    best = score;
                    newRecord = true;
                    prefs.edit().putInt(bestKey, best).apply();
                }
                sound(Sfx.OVER);
            } else {
                powers.clear();
                wideTime = slowTime = 0;
                serve();
            }
        }

        private void levelCleared() {
            state = CLEAR;
            cardT = -0.25f;   // 让最后一块砖碎完再弹出
            score += 100;   // 过关奖励
            scorePulse = 1;
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void pop(float x, float y, String s, int color) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.life = 0.9f; pops.add(p);
        }

        // ------------------------------------------------------------ 按键

        boolean keyDown(int keyCode, int repeat) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_LEFT: leftHeld = true; kick(); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: rightHeld = true; kick(); return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (repeat == 0 && isMenu()) {
                        musicOn = !musicOn;
                        prefs.edit().putBoolean("music", musicOn).apply();
                        sound(Sfx.CLICK);
                        invalidate();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (repeat == 0 && isMenu()) {
                        soundOn = !soundOn;
                        prefs.edit().putBoolean("sound", soundOn).apply();
                        sound(Sfx.CLICK);
                        invalidate();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_BUTTON_START:
                case KeyEvent.KEYCODE_SPACE:
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    if (repeat == 0) ok();
                    return true;
                default:
                    return false;
            }
        }

        boolean keyUp(int keyCode) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { leftHeld = false; return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { rightHeld = false; return true; }
            return false;
        }

        private boolean isMenu() { return state == TITLE || state == OVER || state == CLEAR; }

        private void ok() {
            switch (state) {
                case TITLE:
                case OVER:
                    newGame();
                    sound(Sfx.START);
                    if (musicOn && music != null) music.restart();
                    break;
                case CLEAR:
                    level++;
                    loadLevel();
                    sound(Sfx.START);
                    if (musicOn && music != null) music.resume();
                    break;
                case SERVE:
                    launch();
                    break;
                case PLAY:
                case PAUSED:
                    togglePause();
                    break;
            }
            kick();
            invalidate();
        }

        // ------------------------------------------------------------ 帧循环

        private void kick() {
            if (!frameScheduled) {
                frameScheduled = true;
                lastFrame = 0;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            kick();
        }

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
            lastFrame = frameTimeNanos;
            update(dt);
            invalidate();
            // 一直重画（小球、碎片、道具、缓动动画），离开界面时 onDetached 会停掉
            frameScheduled = true;
            Choreographer.getInstance().postFrameCallback(this);
        }

        private float paddleW() {
            if (baby) return wideTime > 0 ? BABY_PADDLE_W_LONG : BABY_PADDLE_W;
            return wideTime > 0 ? PADDLE_W_LONG : PADDLE_W;
        }

        /** 纯视觉的动画计时，任何状态下都继续走（用真实 dt）。 */
        private void animate(float dt) {
            // 碎片在任何状态都继续飞完
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit p = it.next();
                p.life -= dt;
                p.x += p.vx * dt;
                p.y += p.vy * dt;
                p.vy += 1400 * dt;
                if (p.life <= 0) it.remove();
            }
            for (Iterator<Dead> it = deads.iterator(); it.hasNext(); ) {
                Dead d = it.next();
                d.t += dt;
                d.x += d.vx * dt;
                d.y += d.vy * dt;
                d.vy += 1600 * dt;
                d.rot += d.vr * dt;
                if (d.t >= 0.6f) it.remove();
            }
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Ball b : balls) { b.hitT += dt; b.born += dt; }
            for (Power p : powers) p.age += dt;
            for (int r = 0; r < 7; r++) for (int c = 0; c < COLS; c++) if (brickT[r][c] < 9) brickT[r][c] += dt;
            paddleHitT += dt;
            shake = Math.max(0, shake - dt);
            flash = Math.max(0, flash - dt * 2.5f);
            cardT = Math.min(1, cardT + dt / 0.38f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            shownScore += (score - shownScore) * Math.min(1, dt * 8);   // 分数滚动上涨
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;
            introT += dt;
            hintT += dt;
            lostT += dt;
            gainT += dt;
            heartC += (lives - heartC) * Math.min(1, dt * 10);
            shownPW += (paddleW() - shownPW) * Math.min(1, dt * 12);
            wideK = approach(wideK, wideTime > 0 ? 1 : 0, dt / 0.3f);
            slowK = approach(slowK, slowTime > 0 ? 1 : 0, dt / 0.3f);
            // 护网：有次数时 0.5 秒展开，用完后 0.45 秒收起
            netK = approach(netK, netUses > 0 && state != TITLE && state != OVER ? 1 : 0, dt / (netUses > 0 ? 0.5f : 0.45f));
            netHitT += dt;
            netUseT += dt;
        }

        private static float approach(float v, float target, float step) {
            return v < target ? Math.min(target, v + step) : Math.max(target, v - step);
        }

        private void update(float dt) {
            animate(dt);
            if (state != PLAY && state != SERVE) return;

            // 挡板：速度缓动（按住时加速，松手后滑一小段再停）
            float dir = (rightHeld ? 1 : 0) - (leftHeld ? 1 : 0);
            float pw = paddleW();
            if (serveT < 1 && dir == 0) {   // 自动回中（发球后没碰方向键也继续滑完）
                serveT = Math.min(1, serveT + dt / 0.4f);
                paddleX = serveFrom + (W / 2 - serveFrom) * easeInOutCubic(serveT);
                pv = 0;
            } else {
                serveT = 9;
                pv += (dir * PADDLE_SPEED - pv) * Math.min(1, dt * 14);
                paddleX += pv * dt;
            }
            if (paddleX < pw / 2) { paddleX = pw / 2; pv = 0; }
            else if (paddleX > W - pw / 2) { paddleX = W - pw / 2; pv = 0; }
            if (state == SERVE) {
                stickBall(balls.get(0));
                return;
            }

            if (wideTime > 0) wideTime -= dt;
            if (slowTime > 0) slowTime -= dt;
            float speedMul = slowTime > 0 ? 0.6f : 1f;

            // 小球：分小步移动，防止高速穿过砖块
            for (Iterator<Ball> it = balls.iterator(); it.hasNext(); ) {
                Ball b = it.next();
                float dist = (float) Math.hypot(b.vx, b.vy) * speedMul * dt;
                int steps = Math.max(1, (int) Math.ceil(dist / 6f));
                float sdt = dt / steps;
                boolean lost = false;
                for (int s = 0; s < steps && !lost; s++) lost = moveBall(b, sdt * speedMul);
                if (lost) it.remove();
            }
            if (balls.isEmpty()) { loseLife(); return; }

            // 道具下落
            for (Iterator<Power> it = powers.iterator(); it.hasNext(); ) {
                Power p = it.next();
                p.y += 260 * dt;
                if (p.y > PADDLE_Y - 14 && p.y < PADDLE_Y + PADDLE_H + 14
                        && Math.abs(p.x - paddleX) < paddleW() / 2 + 30) {
                    applyPower(p.type);
                    pop(p.x, PADDLE_Y - 60, POWER_POP[p.type], POWER_COLOR[p.type]);
                    it.remove();
                } else if (p.y > H + 40) {
                    it.remove();
                }
            }

            if (bricksLeft() == 0) levelCleared();
        }

        /** 移动一小步，返回 true 表示球掉出底部。 */
        private boolean moveBall(Ball b, float sdt) {
            b.x += b.vx * sdt;
            b.y += b.vy * sdt;
            // 墙
            if (b.x < BALL_R) { b.x = BALL_R; b.vx = Math.abs(b.vx); bounced(b, 0); sound(Sfx.WALL); }
            if (b.x > W - BALL_R) { b.x = W - BALL_R; b.vx = -Math.abs(b.vx); bounced(b, 0); sound(Sfx.WALL); }
            if (b.y < TOP + BALL_R) { b.y = TOP + BALL_R; b.vy = Math.abs(b.vy); bounced(b, 90); sound(Sfx.WALL); }
            // 宝宝模式护网：球掉到底部时弹回去（每关 NET_USES 次）
            if (netUses > 0 && b.vy > 0 && b.y + BALL_R >= NET_Y) {
                b.y = NET_Y - BALL_R;
                b.vy = -Math.max(Math.abs(b.vy), baseSpeed() * 0.7f);
                bounced(b, 90);
                netUses--;
                netHitT = 0; netUseT = 0; netHitX = b.x;
                pop(b.x, NET_Y - 80, netUses > 0 ? "护网接住啦！" : "护网用完啦", Color.rgb(128, 222, 234));
                sound(Sfx.PADDLE);
                return false;
            }
            if (b.y > H + BALL_R * 2) return true;

            // 挡板：按击中位置决定反弹角度（中间直上，边缘最多 60°）
            float pw = paddleW();
            if (b.vy > 0 && b.y + BALL_R >= PADDLE_Y && b.y - BALL_R <= PADDLE_Y + PADDLE_H
                    && b.x >= paddleX - pw / 2 - BALL_R && b.x <= paddleX + pw / 2 + BALL_R) {
                float rel = Math.max(-1f, Math.min(1f, (b.x - paddleX) / (pw / 2)));
                double a = Math.toRadians(rel * 60);
                float sp = (float) Math.hypot(b.vx, b.vy);
                b.vx = (float) (Math.sin(a) * sp);
                b.vy = (float) (-Math.cos(a) * sp);
                b.y = PADDLE_Y - BALL_R - 1;
                bounced(b, 90);
                paddleHitT = 0;   // 挡板压扁一下再弹回
                sound(Sfx.PADDLE);
            }

            // 砖块：找到第一块碰到的，按穿入较浅的方向反弹
            int c0 = Math.max(0, (int) ((b.x - BALL_R - BX) / BW)), c1 = Math.min(COLS - 1, (int) ((b.x + BALL_R - BX) / BW));
            int r0 = Math.max(0, (int) ((b.y - BALL_R - BY) / BH)), r1 = Math.min(6, (int) ((b.y + BALL_R - BY) / BH));
            for (int r = r0; r <= r1; r++)
                for (int c = c0; c <= c1; c++) {
                    if (bricks[r][c] == 0) continue;
                    float l = BX + c * BW + GAP / 2, t = BY + r * BH + GAP / 2;
                    float rr = l + BW - GAP, bb = t + BH - GAP;
                    float cx = Math.max(l, Math.min(b.x, rr)), cy = Math.max(t, Math.min(b.y, bb));
                    float dx = b.x - cx, dy = b.y - cy;
                    if (dx * dx + dy * dy > BALL_R * BALL_R) continue;
                    float penX = Math.min(Math.abs(b.x - l + BALL_R), Math.abs(rr + BALL_R - b.x));
                    float penY = Math.min(Math.abs(b.y - t + BALL_R), Math.abs(bb + BALL_R - b.y));
                    if (penX < penY) { b.vx = -b.vx; b.x += b.vx > 0 ? penX : -penX; bounced(b, 0); }
                    else { b.vy = -b.vy; b.y += b.vy > 0 ? penY : -penY; bounced(b, 90); }
                    hitBrick(r, c);
                    return false;
                }
            return false;
        }

        /** 记录一次反弹，用来画小球的挤压回弹（不影响逻辑）。 */
        private static void bounced(Ball b, float normalDeg) { b.hitT = 0; b.nAng = normalDeg; }

        private void hitBrick(int r, int c) {
            bricks[r][c]--;
            if (bricks[r][c] > 0) {                     // 硬砖块第一下：只出裂纹
                score += 5;
                brickT[r][c] = 0;                       // 抖一下 + 闪白
                if (soundOn && sfx != null) sfx.metal();
                return;
            }
            score += 10;
            if (soundOn && sfx != null) sfx.brick(r);
            float cx = BX + (c + 0.5f) * BW, cy = BY + (r + 0.5f) * BH;
            for (int i = 0; i < 10; i++) {              // 碎片
                Bit p = new Bit();
                p.x = cx; p.y = cy;
                p.vx = (random.nextFloat() - 0.5f) * 500;
                p.vy = -random.nextFloat() * 400;
                p.life = 0.5f + random.nextFloat() * 0.3f;
                p.color = ROW_COLORS[r];
                bits.add(p);
            }
            // 砖块本身：缩小、转着往下掉、淡出（不再一下子消失）
            Dead d = new Dead();
            d.x = cx; d.y = cy;
            d.vx = (random.nextFloat() - 0.5f) * 240;
            d.vy = -80 - random.nextFloat() * 160;
            d.vr = (random.nextBoolean() ? 1 : -1) * (180 + random.nextFloat() * 220);
            d.color = ROW_COLORS[r];
            deads.add(d);
            // 球速随打掉的砖块慢慢加快
            for (Ball b : balls) {
                float sp = (float) Math.hypot(b.vx, b.vy);
                float target = Math.min(sp * 1.008f, baseSpeed() * (baby ? 1.25f : 1.5f));
                if (sp > 0) { b.vx *= target / sp; b.vy *= target / sp; }
            }
            if (random.nextFloat() < 0.16f) {           // 掉道具
                Power p = new Power();
                p.x = cx; p.y = cy;
                float roll = random.nextFloat();
                p.type = roll < 0.35f ? 0 : roll < 0.65f ? 1 : roll < 0.9f ? 2 : 3;
                powers.add(p);
            }
        }

        private int bricksLeft() {
            int n = 0;
            for (int[] row : bricks) for (int v : row) if (v > 0) n++;
            return n;
        }

        private void applyPower(int type) {
            sound(Sfx.POWER);
            paddleHitT = 0;
            switch (type) {
                case 0: wideTime = 12; break;
                case 1:
                    if (!balls.isEmpty() && balls.size() < 6) {
                        Ball src = balls.get(0);
                        float sp = Math.max(baseSpeed(), (float) Math.hypot(src.vx, src.vy));
                        for (int s = -1; s <= 1; s += 2) {
                            Ball n = new Ball();
                            n.x = src.x; n.y = src.y;
                            n.born = 0;
                            double a = Math.atan2(src.vx, -src.vy) + Math.toRadians(25 * s);
                            n.vx = (float) (Math.sin(a) * sp);
                            n.vy = (float) (-Math.abs(Math.cos(a)) * sp);
                            balls.add(n);
                        }
                    }
                    break;
                case 2: slowTime = 10; break;
                case 3:
                    if (lives < 9) gainT = 0;
                    lives = Math.min(lives + 1, 9);
                    break;
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static int withAlpha(int color, float a) { return (color & 0x00FFFFFF) | ((int) (255 * clamp01(a)) << 24); }
        private static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        // ------------------------------------------------------------ 绘制

        private float sx, ox, oy;   // 缩放和偏移

        private float X(float x) { return ox + x * sx; }
        private float Y(float y) { return oy + y * sx; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            sx = Math.min(w / W, h / H);
            ox = (w - W * sx) / 2;
            oy = (h - H * sx) / 2;

            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h,
                        new int[]{Color.rgb(15, 32, 39), Color.rgb(32, 58, 67), Color.rgb(44, 83, 100)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            // 场地面板
            paint.setColor(Color.argb(28, 255, 255, 255));
            rect.set(X(20), Y(TOP - 10), X(W - 20), Y(H - 10));
            c.drawRoundRect(rect, 28 * sx, 28 * sx, paint);

            drawBricks(c);
            drawDeads(c);
            drawPowers(c);
            drawBits(c);
            drawNet(c);
            drawPaddle(c);
            drawBalls(c);
            drawPops(c);
            if (flash > 0) {   // 丢命时的红闪，淡出
                paint.setColor(Color.argb((int) (90 * flash), 229, 57, 53));
                c.drawRect(0, 0, w, h, paint);
            }
            drawHud(c, w);
            if (state == SERVE) drawServeHint(c, w, h);
            else if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        /** 以 (0,0) 为中心画一块砖（调用前已 translate 到砖块中心）。 */
        private void brickShape(Canvas c, int base, boolean hard, float alpha) {
            float hw = (BW - GAP) / 2 * sx, hh = (BH - GAP) / 2 * sx;
            paint.setColor(Color.argb((int) (90 * alpha), 0, 0, 0));
            rect.set(-hw, -hh + 4 * sx, hw, hh + 4 * sx);
            c.drawRoundRect(rect, 10 * sx, 10 * sx, paint);
            paint.setColor(withAlpha(base, alpha));
            rect.set(-hw, -hh, hw, hh);
            c.drawRoundRect(rect, 10 * sx, 10 * sx, paint);
            paint.setColor(Color.argb((int) (80 * alpha), 255, 255, 255));
            rect.set(-hw + 8 * sx, -hh + 6 * sx, hw - 8 * sx, -hh + 14 * sx);
            c.drawRoundRect(rect, 4 * sx, 4 * sx, paint);
            if (hard) {                                   // 硬砖：白色描边
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4 * sx);
                paint.setColor(Color.argb((int) (220 * alpha), 255, 255, 255));
                rect.set(-hw + 3 * sx, -hh + 3 * sx, hw - 3 * sx, hh - 3 * sx);
                c.drawRoundRect(rect, 8 * sx, 8 * sx, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void drawBricks(Canvas c) {
            for (int r = 0; r < 7; r++)
                for (int col = 0; col < COLS; col++) {
                    int hp = bricks[r][col];
                    if (hp == 0) continue;
                    // 新关卡：一行行、一列列错开，从上方落下（easeOutBack 稍微越过再回弹）
                    float it = (introT - (r * 0.045f + col * 0.02f)) / 0.45f;
                    if (it <= 0) continue;
                    float drop = it >= 1 ? 0 : -(1 - easeOutBack(it)) * 160;
                    float alpha = clamp01(it * 3);
                    float cx = BX + col * BW + BW / 2, cy = BY + r * BH + BH / 2 + drop;
                    int base = ROW_COLORS[r];
                    float k = 1;
                    float ht = brickT[r][col];
                    if (ht < 0.35f) {                   // 硬砖被打第一下：弹一下 + 闪白再褪回
                        float p = ht / 0.35f;
                        k = 1 + 0.12f * (float) Math.sin(p * Math.PI) * (1 - p);
                        base = mix(Color.WHITE, base, easeOutCubic(p));
                    }
                    c.save();
                    c.translate(X(cx), Y(cy));
                    if (k != 1) c.scale(k, k);
                    brickShape(c, base, hp >= 2, alpha);
                    c.restore();
                }
        }

        private void drawDeads(Canvas c) {
            for (Dead d : deads) {
                float t = clamp01(d.t / 0.6f);
                // 先轻轻鼓一下，再缩小、旋转、淡出
                float k = (1 + 0.15f * (float) Math.sin(Math.min(1, t / 0.25f) * Math.PI)) * (1 - easeInCubic(t));
                if (k <= 0.01f) continue;
                c.save();
                c.translate(X(d.x), Y(d.y));
                c.rotate(d.rot);
                c.scale(k, k);
                brickShape(c, d.color, d.hard, 1 - easeInCubic(t));
                c.restore();
            }
        }

        private void drawPowers(Canvas c) {
            for (Power p : powers) {
                // 出现时 easeOutBack 弹出，下落时左右轻轻摇摆、一胀一缩
                float k = p.age < 0.35f ? easeOutBack(p.age / 0.35f) : 1;
                float wob = (float) Math.sin(p.age * 7);
                c.save();
                c.translate(X(p.x), Y(p.y));
                c.rotate(wob * 8);
                c.scale(k * (1 + 0.05f * wob), k * (1 - 0.05f * wob));
                paint.setColor(POWER_COLOR[p.type]);
                rect.set(-34 * sx, -16 * sx, 34 * sx, 16 * sx);
                c.drawRoundRect(rect, 16 * sx, 16 * sx, paint);
                text.setColor(Color.WHITE);
                text.setTextSize(24 * sx);
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(POWER_LABEL[p.type], 0, 9 * sx, text);
                c.restore();
            }
        }

        private void drawBits(Canvas c) {
            for (Bit p : bits) {
                int a = (int) (255 * Math.max(0, Math.min(1, p.life / 0.5f)));
                paint.setColor((p.color & 0x00FFFFFF) | (a << 24));
                rect.set(X(p.x - 6), Y(p.y - 6), X(p.x + 6), Y(p.y + 6));
                c.drawRect(rect, paint);
            }
        }

        /** 宝宝模式护网：从中间向两边展开（easeOutBack），被撞时波动 + 发亮，右端显示剩余次数。 */
        private void drawNet(Canvas c) {
            if (netK <= 0.01f) return;
            float open = netUses > 0 ? easeOutBack(netK) : easeOutCubic(netK);   // 出现带回弹，收起平滑
            float half = (W / 2 - 40) * open;
            float l = W / 2 - half, r = W / 2 + half;
            float hit = netHitT < 0.6f ? 1 - netHitT / 0.6f : 0;
            float glowA = (0.55f + 0.15f * (float) Math.sin(netHitT * 4) + 0.3f * hit) * clamp01(netK * 1.5f);
            // 外发光
            paint.setColor(Color.argb((int) (70 * clamp01(glowA)), 128, 222, 234));
            rect.set(X(l), Y(NET_Y - 12), X(r), Y(NET_Y + 12));
            c.drawRoundRect(rect, 12 * sx, 12 * sx, paint);
            // 网线：一条弯曲的折线，被撞处往下凹再弹回（衰减正弦）
            if (netShader == null || netShaderS != sx) {
                netShader = new LinearGradient(X(40), 0, X(W - 40), 0,
                        new int[]{Color.rgb(128, 222, 234), Color.rgb(179, 157, 219), Color.rgb(128, 222, 234)},
                        null, Shader.TileMode.CLAMP);
                netShaderS = sx;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(netShader);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((5 + 3 * hit) * sx);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setAlpha((int) (255 * clamp01(netK * 1.5f)));
            float wob = netHitT < 0.6f ? (float) Math.sin(netHitT * 28) * (1 - netHitT / 0.6f) * (1 - netHitT / 0.6f) * 14 : 0;
            float px = l, py = NET_Y;
            for (int i = 1; i <= 24; i++) {
                float x = l + (r - l) * i / 24f;
                float d = Math.abs(x - netHitX) / 260f;   // 离撞击点越远凹得越少
                float y = NET_Y + wob * Math.max(0, 1 - d * d) + (float) Math.sin(x * 0.03f + netHitT * 3) * 2;
                c.drawLine(X(px), Y(py), X(x), Y(y), paint);
                px = x; py = y;
            }
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setAlpha(255);
            // 剩余次数：网中间一排小圆点，刚用掉的那颗缩小淡出
            int shown = netUses + (netUseT < 0.4f ? 1 : 0);
            for (int i = 0; i < shown; i++) {
                float k = open, a = clamp01(netK * 1.5f);
                if (i == netUses && netUseT < 0.4f) { float p = netUseT / 0.4f; k *= 1 - easeInCubic(p); a *= 1 - p; }
                float dx = W / 2 + (i - (shown - 1) / 2f) * 34;
                paint.setColor(withAlpha(Color.WHITE, a));
                c.drawCircle(X(dx), Y(NET_Y), 9 * sx * k, paint);
                paint.setColor(withAlpha(Color.rgb(128, 222, 234), a));
                c.drawCircle(X(dx), Y(NET_Y), 6 * sx * k, paint);
            }
        }

        private void drawPaddle(Canvas c) {
            float pw = shownPW;
            // 球打到挡板：压扁再弹回（衰减的正弦）
            float p = paddleHitT / 0.4f;
            float sq = p < 1 ? (float) Math.sin(p * Math.PI * 3) * (1 - p) * (1 - p) * 0.32f : 0;
            // 丢命：左右抖动，幅度慢慢减小
            float shx = shake > 0 ? (float) Math.sin(shake * 70) * 16 * (shake / 0.45f) : 0;
            float hh = PADDLE_H / 2 * sx;
            if (paddleShader == null || paddleShaderS != sx) {
                paddleShader = new LinearGradient(0, -hh, 0, hh,
                        Color.rgb(204, 255, 144), Color.rgb(104, 159, 56), Shader.TileMode.CLAMP);
                paddleShaderS = sx;
            }
            c.save();
            c.translate(X(paddleX + shx), Y(PADDLE_Y + PADDLE_H / 2 + sq * 6));
            c.rotate(pv / PADDLE_SPEED * 2.5f);   // 移动时朝前倾一点
            c.scale(1 + sq * 0.25f, 1 - sq);
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(-pw / 2 * sx, -hh + 5 * sx, pw / 2 * sx, hh + 5 * sx);
            c.drawRoundRect(rect, hh, hh, paint);
            paint.setColor(Color.WHITE);
            paint.setShader(paddleShader);
            rect.set(-pw / 2 * sx, -hh, pw / 2 * sx, hh);
            c.drawRoundRect(rect, hh, hh, paint);
            paint.setShader(null);
            c.restore();
        }

        private void drawBalls(Canvas c) {
            for (Ball b : balls) {
                float a = b.born < 0.3f ? easeOutCubic(b.born / 0.3f) : 1;   // 新球淡入 + 弹出
                float kb = b.born < 0.35f ? easeOutBack(b.born / 0.35f) : 1;
                int glow = slowTime > 0 ? Color.argb(70, 41, 182, 246) : Color.argb(60, 255, 255, 255);
                paint.setColor((glow & 0x00FFFFFF) | ((int) (Color.alpha(glow) * a) << 24));
                c.drawCircle(X(b.x), Y(b.y), BALL_R * 2.1f * sx * kb, paint);
                c.save();
                c.translate(X(b.x), Y(b.y));
                float sp = (float) Math.hypot(b.vx, b.vy);
                if (b.hitT < 0.2f) {
                    // 刚反弹：沿反弹面法线压扁，再稍微拉长回来
                    float p = b.hitT / 0.2f;
                    float q = (float) Math.cos(p * Math.PI * 2) * (1 - p) * (1 - p) * 0.32f;
                    c.rotate(b.nAng);
                    c.scale(1 - q, 1 + q * 0.7f);
                } else if (sp > 1) {
                    // 飞行中：沿速度方向略微拉长
                    float st = Math.min(0.15f, sp / 5200f);
                    c.rotate((float) Math.toDegrees(Math.atan2(b.vy, b.vx)));
                    c.scale(1 + st, 1 - st * 0.6f);
                }
                paint.setColor(withAlpha(Color.WHITE, a));
                c.drawCircle(0, 0, BALL_R * sx * kb, paint);
                c.restore();
            }
        }

        private void drawPops(Canvas c) {
            text.setTextAlign(Paint.Align.CENTER);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                float a = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
                text.setTextSize(40 * sx);
                text.setColor(withAlpha(p.color, a));
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
        }

        private float pillW(String s, float size) { text.setTextSize(size); return text.measureText(s) + size * 1.4f; }

        /** k：缩放（弹一下用）；pwFixed > 0 时用固定宽度、文字靠左，位数变化时胶囊不伸缩、文字不挪动。 */
        private void pill(Canvas c, float cx, float cy, String s, float size, int fill, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(s) + size * 1.4f, ph = size * 1.7f;
            c.save();
            if (k != 1) c.scale(k, k, cx, cy);
            paint.setColor(fill);
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(s, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
            } else {
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(s, cx, cy + size * 0.36f, text);
            }
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void drawHud(Canvas c, int w) {
            float size = 34 * sx, cy = Y(55);
            String sc = "得分  " + Math.round(shownScore), be = "最高  " + best;
            // 宽度按“最多 5 位数”固定（数字用等宽字形），分数滚动时胶囊不伸缩、不晃
            float scw = Math.max(pillW("得分  88888", size), pillW(sc, size));
            float bew = Math.max(pillW("最高  88888", size), pillW(be, size));
            pill(c, X(20) + scw / 2, cy, sc, size, Color.argb(40, 255, 255, 255), Color.WHITE,
                    1 + 0.08f * (float) Math.sin(scorePulse * Math.PI), scw);
            pill(c, X(W - 20) - bew / 2, cy, be, size, Color.argb(40, 255, 255, 255), Color.rgb(255, 213, 79), 1, bew);
            if (baby) {   // 宝宝模式小胶囊：固定宽度，放在最高分左边
                float bs = size * 0.7f, bbw = pillW("👶 宝宝模式", bs);
                pill(c, X(W - 20) - bew - 16 * sx - bbw / 2, cy, "👶 宝宝模式", bs,
                        Color.argb(200, 236, 64, 122), Color.WHITE, 1, bbw);
            }
            text.setTextSize(size * 0.85f);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.argb(190, 255, 255, 255));
            c.drawText("第 " + (level + 1) + " 关 · " + LEVEL_NAMES[level % LEVELS.length], w / 2f, cy - size * 0.05f, text);

            // 红心逐个画：位置平滑靠拢，丢掉的那颗鼓一下后缩小淡出，新加的那颗弹出
            float hs = size * 0.8f, gap = hs * 1.1f, hy = cy + size * 0.95f;
            text.setTextSize(hs);
            text.setColor(Color.rgb(239, 83, 80));
            int n = lives + (lostT < 0.45f ? 1 : 0);
            for (int i = 0; i < n; i++) {
                float hx = w / 2f + (i - (heartC - 1) / 2f) * gap;
                float k = 1, a = 1;
                if (i == lives && lostT < 0.45f) {
                    float p = lostT / 0.45f;
                    k = (1 + 0.35f * (float) Math.sin(Math.min(1, p / 0.3f) * Math.PI)) * (1 - easeInCubic(p));
                    a = 1 - p;
                } else if (i == lives - 1 && gainT < 0.4f) {
                    k = easeOutBack(gainT / 0.4f);
                }
                if (k <= 0.01f) continue;
                text.setColor(withAlpha(Color.rgb(239, 83, 80), a));
                c.save();
                c.scale(k, k, hx, hy - hs * 0.35f);
                c.drawText("♥", hx, hy, text);
                c.restore();
            }

            // 道具剩余时间：弹出 / 收起，后面的胶囊平滑挪位
            float tx = X(20) + scw + 30 * sx;
            float ps = size * 0.7f;
            if (wideK > 0.01f) {
                String s = "长 " + Math.max(0, (int) Math.ceil(wideTime));
                pill(c, tx + 50 * sx, cy, s, ps, POWER_COLOR[0], Color.WHITE, easeOutBack(wideK),
                        Math.max(pillW("长 88", ps), pillW(s, ps)));
            }
            tx += 130 * sx * easeOutCubic(wideK);
            if (slowK > 0.01f) {
                String s = "慢 " + Math.max(0, (int) Math.ceil(slowTime));
                pill(c, tx + 50 * sx, cy, s, ps, POWER_COLOR[2], Color.WHITE, easeOutBack(slowK),
                        Math.max(pillW("慢 88", ps), pillW(s, ps)));
            }
        }

        /** 发球只给一行小提示，不挡画面；淡入并轻轻上浮。 */
        private void drawServeHint(Canvas c, int w, int h) {
            float t = easeOutCubic(clamp01(hintT / 0.4f));
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(withAlpha(Color.WHITE, t));
            text.setTextSize(h * 0.04f);
            c.drawText("◀ ▶ 移动挡板　　按 OK 键发球", w / 2f, Y(PADDLE_Y - 90 + (1 - t) * 24), text);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            // 遮罩淡入；卡片从下方升起，同时 0.6 → 1 easeOutBack 放大
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.46f, ch = h * (state == PAUSED ? 0.32f : 0.52f);
            float cx = w / 2f, cy = h * 0.53f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(238, 22, 38, 46));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);

            if (state == PAUSED) {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(h * 0.09f);
                c.drawText("暂停", cx, y + ch * 0.48f, text);
                text.setColor(Color.argb(190, 255, 255, 255));
                text.setTextSize(h * 0.04f);
                c.drawText("按 OK 键继续", cx, y + ch * 0.78f, text);
                c.restore();
                return;
            }

            String title, big = null, hint;
            int titleColor;
            if (state == TITLE) { title = "打砖块"; titleColor = Color.rgb(178, 255, 89); hint = "按 OK 键开始"; }
            else if (state == CLEAR) { title = "过关啦！"; titleColor = Color.rgb(178, 255, 89); big = "+100 分"; hint = "按 OK 键进入第 " + (level + 2) + " 关"; }
            else { title = "差一点点！"; titleColor = Color.rgb(255, 213, 79); big = score + " 分"; hint = "真棒，按 OK 再来一次吧！"; }

            text.setColor(titleColor);
            text.setTextSize(h * (state == TITLE ? 0.10f : 0.07f));
            c.drawText(title, cx, y + ch * (state == TITLE ? 0.26f : 0.20f), text);
            if (big != null) {
                // 大字比卡片晚一点弹出
                float kb = easeOutBack(clamp01((cardT - 0.25f) / 0.6f));
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(h * 0.08f);
                c.save();
                c.scale(kb, kb, cx, y + ch * 0.40f - h * 0.03f);
                c.drawText(big, cx, y + ch * 0.40f, text);
                c.restore();
            }
            if (state == OVER && newRecord) {
                float kr = easeOutBack(clamp01((cardT - 0.4f) / 0.6f));
                pill(c, cx + cw * 0.3f, y + ch * 0.12f, "新纪录！", h * 0.028f,
                        Color.rgb(255, 87, 34), Color.WHITE, kr, 0);
            }

            text.setColor(Color.argb(190, 255, 255, 255));
            text.setTextSize(h * 0.03f);
            if (state == TITLE) {
                c.drawText("◀ ▶ 移动挡板，接住小球打碎所有砖块", cx, y + ch * 0.44f, text);
                c.drawText("接住掉下来的胶囊：长 · 多 · 慢 · 命", cx, y + ch * 0.53f, text);
            }
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"),
                    cx, y + ch * 0.64f, text);
            text.setColor(Color.WHITE);
            text.setTextSize(h * 0.045f);
            c.drawText(hint, cx, y + ch * 0.84f, text);
            c.restore();
        }
    }
}
