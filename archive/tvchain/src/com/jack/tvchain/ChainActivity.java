package com.jack.tvchain;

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
import java.util.Random;

/**
 * 珠子连连：一串彩色珠子沿着弯弯的小路滚向树洞，中间的小海龟转身发射珠子。
 * ◀ ▶ 转身（按住 ▲ 转得更快），OK 发射嘴里的珠子，▼ 和背上的下一颗交换。
 * 三颗以上同色挨在一起就消掉；断口两边颜色一样会被吸到一起，还能接着消（连锁）。
 * 珠子滚进树洞就差一点点。每关的小路形状都不一样，开始卡片上 ◀ ▶ 选已解锁的关。
 * 宝宝模式（KidCare.baby()）：只有 3 种颜色、珠子滚得更慢、瞄准线更长，有 3 颗心，滚进洞会被推回去。
 */
public class ChainActivity extends Activity {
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

    private int padDir = -1;
    private static final int[] PAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) { x = e.getAxisValue(MotionEvent.AXIS_X); y = e.getAxisValue(MotionEvent.AXIS_Y); }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f) dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) {
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback, Chain.Listener {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, CLEAR = 3, OVER = 4;
        private static final int LEVELS = 12;
        private static final float CX = Track.CX, CY = Track.CY, BR = Chain.D / 2, MOUTH = 116, SHOT_SPEED = 1400;
        private static final int[] BASE = {
                Color.rgb(239, 83, 80), Color.rgb(255, 202, 40), Color.rgb(66, 165, 245),
                Color.rgb(102, 187, 106), Color.rgb(171, 71, 188)};
        private final int[] light = new int[5], dark = new int[5];


        private final Chain chain = new Chain();
        private Track track = Track.build(0);
        private final float[] tmp = new float[4];
        private final float[] bx = new float[Chain.MAX], by = new float[Chain.MAX], bdx = new float[Chain.MAX], bdy = new float[Chain.MAX];
        private final float[] shx = new float[3], shy = new float[3], svx = new float[3], svy = new float[3];
        private final int[] shc = new int[3];
        private final boolean[] shOn = new boolean[3];
        private final float[] guide = new float[160];
        private int guideN, guideHit = -1;
        private final Ui ui = new Ui();
        private final Critter mascot = Critter.frog();   // 卡片上的小青蛙
        private final Paint olp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float cardAge;
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path(), trackPath = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newRecord;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String sfxKey = baby ? "_baby" : "";

        private int state = TITLE, level, unlocked, score, levelStartScore, best, shots, totalBalls, stars, lives, colors;
        private int cur, next, maxCombo, bonus;
        private float time, cardT, scorePulse, levelPulse, comboPulse, shownScore, shake, lifePulse;
        private float aim, aimVel, holdT, recoilT = 9, loadT = 1, swapT = 1, cooldown, warnT;
        private float baseSpeed, pbAmount, pbT = 1, loseSpeed, loseT, clearDelay = -1;
        private boolean leftHeld, rightHeld, upHeld, introDone, losing;
        private Shader bg;
        private int shaderH = -1, pathH = -1, pathW = -1, pathLevel = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("chain", Context.MODE_PRIVATE);
            best = prefs.getInt("best" + sfxKey, 0);
            unlocked = Math.max(1, Math.min(LEVELS, prefs.getInt("unlock" + sfxKey, 1)));
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，分数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 5; i++) {
                int c = BASE[i];
                light[i] = Color.rgb(mix(Color.red(c), 255, 0.55f), mix(Color.green(c), 255, 0.55f), mix(Color.blue(c), 255, 0.55f));
                dark[i] = Color.rgb(mix(Color.red(c), 0, 0.3f), mix(Color.green(c), 0, 0.3f), mix(Color.blue(c), 0, 0.3f));
            }
            olp.setColor(Toon.OUTLINE);
            olp.setStyle(Paint.Style.FILL_AND_STROKE);
            olp.setStrokeWidth(9);
            olp.setStrokeJoin(Paint.Join.ROUND);
            chain.listener = this;
            loadLevel(unlocked - 1);
            setFocusable(true);
        }

        private static int mix(int a, int b, float t) { return (int) (a + (b - a) * t); }

        // ------------------------------------------------------------ 流程

        /** 摆好这一关（开始卡片上切换关卡时也调用，当作预览）。 */
        private void loadLevel(int lv) {
            level = lv;
            track = Track.build(lv % Track.SHAPES);
            colors = baby ? 3 : lv < 3 ? 4 : 5;
            totalBalls = baby ? 22 + lv * 2 : 30 + lv * 4;
            baseSpeed = (baby ? 15 + lv * 0.8f : 28 + lv * 2.4f) * (float) Math.sqrt(track.len / 4000f);
            chain.clear();
            int prev = -1, run = 0;
            for (int i = 0; i < totalBalls; i++) {   // 同色最多两颗挨着，开局不会自己消
                int c;
                if (prev >= 0 && run < 2 && random.nextFloat() < 0.4f) c = prev;
                else { do c = random.nextInt(colors); while (c == prev); }
                run = c == prev ? run + 1 : 1;
                prev = c;
                chain.append(c, -i * Chain.D);
            }
            for (int i = 0; i < 3; i++) shOn[i] = false;
            ui.fx.clear();
            shots = 0; maxCombo = 0; bonus = 0;
            lives = baby ? 3 : 1;
            introDone = false; losing = false; loseSpeed = 0; loseT = 0;
            pbT = 1; pbAmount = 0; clearDelay = -1;
            cur = pick(); next = pick();
            loadT = 1; swapT = 1;
        }

        private void startLevel(int lv, boolean keepScore) {
            if (!keepScore) { score = 0; shownScore = 0; }
            levelStartScore = score;
            newRecord = false;
            loadLevel(lv);
            aim = 0; aimVel = 0;
            state = PLAY;
            pop(W / 2, CY - 160, "第 " + (lv + 1) + " 关", 0xFFFF7043, 76);
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void levelClear() {
            state = CLEAR;
            cardT = -0.2f;
            float par = (float) Math.ceil(totalBalls * 0.55f);
            stars = shots <= par ? 3 : shots <= totalBalls * 0.85f ? 2 : 1;
            String sk = "star" + level + sfxKey;
            if (stars > prefs.getInt(sk, 0)) prefs.edit().putInt(sk, stars).apply();
            if (level + 2 > unlocked && level + 1 < LEVELS) {
                unlocked = level + 2;
                prefs.edit().putInt("unlock" + sfxKey, unlocked).apply();
            }
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.CLEAR);
        }

        private void levelLost() {
            state = OVER;
            cardT = -0.2f;
            saveBest();
            if (music != null) music.pause();
            sound(Sfx.OVER);
        }

        private void saveBest() {
            if (score > best) { best = score; newRecord = true; prefs.edit().putInt("best" + sfxKey, best).apply(); }
        }

        void onLeave() {
            hidden = true;
            leftHeld = rightHeld = upHeld = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private int pick() {
            int mask = chain.colorMask();
            if (mask == 0) mask = (1 << colors) - 1;
            int n = Integer.bitCount(mask), k = random.nextInt(n);
            for (int i = 0; i < 5; i++) if ((mask & (1 << i)) != 0 && k-- == 0) return i;
            return 0;
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                leftHeld = rightHeld = upHeld = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER || state == CLEAR) { state = TITLE; cardT = 0; loadLevel(Math.min(level, unlocked - 1)); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_BUTTON_X;
        }

        boolean keyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { leftHeld = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { rightHeld = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_UP) { upHeld = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (!leftHeld) holdT = 0; leftHeld = true; return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (!rightHeld) holdT = 0; rightHeld = true; return true; }
                if (k == KeyEvent.KEYCODE_DPAD_UP) { upHeld = true; return true; }
                if (repeat > 0) return true;
                if (isOk(k)) { fire(); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_BUTTON_Y) { swap(); return true; }
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) startLevel(level, false);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == CLEAR && cardT > 0.3f) {
                    if (level + 1 < LEVELS) startLevel(level + 1, true);
                    else { state = TITLE; cardT = 0; loadLevel(0); }
                } else if (state == OVER && cardT > 0.3f) {
                    score = levelStartScore; shownScore = score;
                    startLevel(level, true);
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        int nl = Math.max(0, Math.min(unlocked - 1, level + d));
                        if (nl != level) { loadLevel(nl); levelPulse = 1; sound(Sfx.MOVE); }
                    } else if (state == PAUSE && d < 0) {
                        score = levelStartScore; shownScore = score;
                        startLevel(level, true);
                    }
                    return true;
                }
            }
            return false;
        }

        private void fire() {
            if (losing || clearDelay >= 0 || cooldown > 0 || loadT < 0.5f) return;
            int slot = -1;
            for (int i = 0; i < 3; i++) if (!shOn[i]) { slot = i; break; }
            if (slot < 0) return;
            double a = Math.toRadians(aim);
            float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
            shx[slot] = CX + dx * MOUTH; shy[slot] = CY + dy * MOUTH;
            svx[slot] = dx * SHOT_SPEED; svy[slot] = dy * SHOT_SPEED;
            shc[slot] = cur;
            shOn[slot] = true;
            cur = next; next = pick();
            loadT = 0; recoilT = 0; cooldown = 0.2f;
            sound(Sfx.SHOOT);
        }

        private void swap() {
            if (losing || swapT < 1 || loadT < 1) return;
            int t = cur; cur = next; next = t;
            swapT = 0;
            sound(Sfx.SWAP);
        }

        // ------------------------------------------------------------ Chain.Listener

        @Override
        public void popped(int first, int count, int combo) {
            int gain = count * 10 * combo;
            score += gain;
            scorePulse = 1;
            maxCombo = Math.max(maxCombo, combo);
            for (int j = first; j < first + count; j++) {
                track.at(chain.pos[j], tmp);
                burst(tmp[0], tmp[1], chain.color[j], 7);
            }
            track.at(chain.pos[first + count / 2], tmp);
            pop(tmp[0], tmp[1] - 40, "+" + gain, 0xFFFF7043, 46);
            if (combo >= 2) {
                comboPulse = 1;
                shake = 0.12f + 0.04f * combo;
                pop(tmp[0], tmp[1] - 100, "连锁 ×" + combo + "！", 0xFFAB47BC, 56);
                sound(Sfx.COMBO);
            } else sound(Sfx.POP);
        }

        @Override
        public void contact(int index) {
            sound(Sfx.HIT);
            if (index + 1 < chain.n) {
                track.at(chain.pos[index], tmp);
                burst(tmp[0], tmp[1], chain.color[index], 4);
            }
        }

        // ------------------------------------------------------------ 更新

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

        private void update(float dt) {
            time += dt;
            ui.fx.update(dt);
            if (cardT <= 0) cardAge = 0; else cardAge += dt;
            mascot.pose = state == CLEAR ? Toon.HAPPY : state == OVER ? Toon.SAD : state == PAUSE ? Toon.SLEEP : Toon.WAVE;
            mascot.update(dt);
            cardT = Math.min(1, cardT + dt / 0.4f);
            scorePulse = Math.max(0, scorePulse - dt * 4);
            levelPulse = Math.max(0, levelPulse - dt * 3);
            comboPulse = Math.max(0, comboPulse - dt * 3);
            lifePulse = Math.max(0, lifePulse - dt * 2);
            shake = Math.max(0, shake - dt);
            shownScore += (score - shownScore) * Math.min(1, dt * 10);
            if (Math.abs(score - shownScore) < 0.5f) shownScore = score;

            if (state == PAUSE) { layoutBalls(); return; }
            float frac = chain.n > 0 ? chain.pos[0] / track.len : 0;
            if (state == TITLE) {   // 预览：珠子滚进来一段就停住
                float push = frac < 0.22f ? Math.max(60, 520 * (1 - Ui.inCubic(frac / 0.22f))) : 0;
                chain.update(dt, push);
                layoutBalls();
                return;
            }
            recoilT += dt;
            loadT = Math.min(1, loadT + dt / 0.25f);
            swapT = Math.min(1, swapT + dt / 0.25f);
            cooldown -= dt;
            if (state != PLAY) { layoutBalls(); return; }

            // 转身：按住加速，松开滑一小段停下；按住 ▲ 更快
            float dir = (rightHeld ? 1 : 0) - (leftHeld ? 1 : 0);
            if (dir != 0) holdT += dt;
            float speed = (70 + 90 * Math.min(1, holdT / 0.8f)) * (upHeld ? 2.2f : 1);
            aimVel += (dir * speed - aimVel) * Math.min(1, dt * (dir != 0 ? 9 : 12));
            aim += aimVel * dt;
            if (aim > 180) aim -= 360;
            if (aim < -180) aim += 360;

            // 珠子往前推：开头快速滚进来（缓动减速），快到洞口时变慢
            float push;
            if (losing) {
                loseSpeed = Math.min(1100, loseSpeed + 900 * dt);
                push = loseSpeed;
                loseT += dt;
            } else if (pbT < 1) {   // 宝宝模式：被推回去
                float t0 = Ui.inOutCubic(pbT);
                pbT = Math.min(1, pbT + dt / 1.0f);
                float d = pbAmount * (Ui.inOutCubic(pbT) - t0);
                for (int i = 0; i < chain.n; i++) chain.pos[i] -= d;
                push = 0;
            } else if (!introDone) {
                if (frac >= 0.25f) introDone = true;
                push = Math.max(baseSpeed, 520 * (1 - Ui.inCubic(Math.min(1, frac / 0.25f))));
            } else {
                push = baseSpeed * (frac > 0.75f ? (baby ? 0.5f : 0.6f) : 1);
            }
            chain.update(dt, push);

            // 滚进树洞
            if (losing) {
                while (chain.n > 0 && chain.pos[0] >= track.len) {
                    burst(track.x[track.n - 1], track.y[track.n - 1], chain.color[0], 3);
                    chain.remove(0);
                }
                if (chain.n == 0 || loseT > 3f) { losing = false; levelLost(); }
            } else if (chain.n > 0 && pbT >= 1 && chain.pos[0] >= track.len - 1) {
                lives--;
                lifePulse = 1;
                shake = 0.25f;
                if (lives > 0) {
                    pbAmount = track.len * 0.33f; pbT = 0;
                    pop(W / 2, CY - 150, "没关系，加油！", 0xFFFF5C8A, 60);
                    sound(Sfx.WARN);
                } else {
                    losing = true; loseSpeed = baseSpeed; loseT = 0;
                    sound(Sfx.LOSE);
                }
            }
            // 快到洞口：提醒一下
            frac = chain.n > 0 ? chain.pos[0] / track.len : 0;
            warnT -= dt;
            if (!losing && frac > 0.8f && warnT <= 0) { warnT = 1.6f; sound(Sfx.WARN); }

            layoutBalls();
            for (int i = 0; i < 3; i++) if (shOn[i]) moveShot(i, dt);
            buildGuide();

            // 场上没有的颜色就换掉
            int mask = chain.colorMask();
            if (mask != 0) {
                if ((mask & (1 << cur)) == 0) { cur = pick(); swapT = 0; }
                if ((mask & (1 << next)) == 0) { next = pick(); }
            }
            // 全部消光：过关
            if (chain.n == 0 && !losing && clearDelay < 0) {
                bonus = 300;
                score += bonus;
                pop(W / 2, CY - 160, "全部消光 +" + bonus, 0xFF43A047, 66);
                for (int i = 0; i < 40; i++) burst(CX, CY, i % 5, 1);
                clearDelay = 1.2f;
                sound(Sfx.COMBO);
            }
            if (clearDelay >= 0) { clearDelay -= dt; if (clearDelay < 0) levelClear(); }
        }

        /** 算出每颗珠子在画面上的位置（新插进来的从飞来的地方滑过去）。 */
        private void layoutBalls() {
            for (int i = 0; i < chain.n; i++) {
                track.at(chain.pos[i], tmp);
                float x = tmp[0], y = tmp[1];
                if (chain.st[i] == Chain.INSERT) {
                    float e = Ui.outCubic(Math.max(0, chain.grow[i]));
                    x = chain.fromX[i] + (x - chain.fromX[i]) * e;
                    y = chain.fromY[i] + (y - chain.fromY[i]) * e;
                }
                bx[i] = x; by[i] = y; bdx[i] = tmp[2]; bdy[i] = tmp[3];
            }
        }

        private void moveShot(int k, float dt) {
            int steps = Math.max(1, (int) Math.ceil(SHOT_SPEED * dt / 10));
            float st = dt / steps, lim = (Chain.D * 0.92f) * (Chain.D * 0.92f);
            for (int s = 0; s < steps; s++) {
                shx[k] += svx[k] * st; shy[k] += svy[k] * st;
                if (shx[k] < -60 || shx[k] > W + 60 || shy[k] < -60 || shy[k] > H + 60) { shOn[k] = false; return; }
                for (int i = 0; i < chain.n; i++) {
                    if (chain.pos[i] < 0 || chain.st[i] == Chain.POP) continue;
                    float dx = shx[k] - bx[i], dy = shy[k] - by[i];
                    if (dx * dx + dy * dy < lim) {
                        // 打在这颗的前半边就插到它前面，否则插到后面
                        boolean after = dx * bdx[i] + dy * bdy[i] <= 0;
                        chain.insert(after ? i + 1 : i, shc[k], shx[k], shy[k], after);
                        shOn[k] = false;
                        shots++;
                        sound(Sfx.HIT);
                        layoutBalls();
                        return;
                    }
                }
            }
        }

        /** 瞄准虚线：一直画到碰上的那颗珠子。宝宝模式更长。 */
        private void buildGuide() {
            double a = Math.toRadians(aim);
            float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
            float x = CX + dx * MOUTH, y = CY + dy * MOUTH, maxLen = baby ? 1000 : 360, len = 0, gap = 30;
            float nextDot = (time * 60) % gap;
            float lim = (Chain.D * 0.9f) * (Chain.D * 0.9f);
            guideN = 0; guideHit = -1;
            while (len < maxLen && guideN < guide.length / 2) {
                x += dx * 8; y += dy * 8; len += 8;
                if (x < 0 || x > W || y < 0 || y > H) break;
                boolean hit = false;
                for (int i = 0; i < chain.n; i++) {
                    if (chain.pos[i] < 0 || chain.st[i] == Chain.POP) continue;
                    float ddx = x - bx[i], ddy = y - by[i];
                    if (ddx * ddx + ddy * ddy < lim) { hit = true; guideHit = i; break; }
                }
                if (hit) break;
                if (len >= nextDot) { guide[guideN * 2] = x; guide[guideN * 2 + 1] = y; guideN++; nextDot += gap; }
            }
        }

        private void burst(float x, float y, int color, int n) {
            ui.fx.burst(x, y, BASE[color], n, n >= 4 ? Ui.Fx.STAR : Ui.Fx.DOT);
        }

        private void pop(float x, float y, String str, int color, float size) { ui.fx.text(x, y, str, color, size); }


        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            float shx0 = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0, shy0 = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2 + shx0; oy = (h - H * s) / 2 + shy0;
            ui.frame(s, (w - W * s) / 2, (h - H * s) / 2, w, h);   // HUD 和卡片不跟着摇
            if (shaderH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(174, 213, 129), Color.rgb(104, 159, 56), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 草地上的小花和小草
            for (int i = 0; i < 34; i++) {
                float fx = (i * 467) % 1580 + 10, fy = (i * 229) % 780 + 110;
                if (i % 2 == 0) {
                    paint.setColor(i % 4 == 0 ? Color.rgb(255, 245, 157) : Color.rgb(248, 187, 208));
                    for (int p = 0; p < 5; p++) {
                        double a = p * Math.PI * 2 / 5 + i;
                        c.drawCircle(X(fx + (float) Math.cos(a) * 7), Y(fy + (float) Math.sin(a) * 7), 5 * s, paint);
                    }
                    paint.setColor(Color.rgb(255, 193, 7));
                    c.drawCircle(X(fx), Y(fy), 4 * s, paint);
                } else {
                    paint.setColor(Color.rgb(85, 139, 47));
                    paint.setStrokeWidth(3 * s);
                    c.drawLine(X(fx), Y(fy), X(fx - 6), Y(fy - 14), paint);
                    c.drawLine(X(fx), Y(fy), X(fx + 5), Y(fy - 16), paint);
                }
            }
            drawTrack(c, w, h);
            // 珠子（从后往前画，前面的压在上面）
            for (int i = chain.n - 1; i >= 0; i--) {
                if (chain.pos[i] < -BR) continue;
                float a = Math.min(1, (chain.pos[i] + BR) / 40f);
                boolean popping = chain.st[i] == Chain.POP;
                float k = chain.size[i];
                if (chain.st[i] == Chain.INSERT) k = 0.6f + 0.4f * Ui.outBack(Math.max(0, chain.grow[i]));
                drawBall(c, bx[i], by[i], k, chain.color[i], (int) (255 * a), chain.pos[i], bdx[i], bdy[i], popping);
            }
            // 瞄准虚线
            if (state == PLAY && !losing) {
                for (int i = 0; i < guideN; i++) {
                    float fade = 1 - i / (float) (guideN + 3);
                    paint.setColor((light[cur] & 0x00FFFFFF) | ((int) (230 * fade) << 24));
                    c.drawCircle(X(guide[i * 2]), Y(guide[i * 2 + 1]), 5.5f * s, paint);
                }
                if (baby && guideHit >= 0 && guideHit < chain.n) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(4 * s);
                    paint.setColor(Color.argb((int) (150 + 90 * Math.sin(time * 8)), 255, 255, 255));
                    c.drawCircle(X(bx[guideHit]), Y(by[guideHit]), (BR + 6) * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            for (int i = 0; i < 3; i++) if (shOn[i]) drawBall(c, shx[i], shy[i], 1, shc[i], 255, time * 900, (float) Math.sin(Math.toRadians(aim)), 0, false);
            drawTurtle(c);
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        private void drawTrack(Canvas c, int w, int h) {
            float bx0 = (w - W * s) / 2, by0 = (h - H * s) / 2;   // 不带摇晃的原点
            if (pathH != h || pathW != w || pathLevel != level || trackPath.isEmpty()) {
                trackPath.reset();
                trackPath.moveTo(bx0 + track.x[0] * s, by0 + track.y[0] * s);
                for (int i = 1; i < track.n; i++) trackPath.lineTo(bx0 + track.x[i] * s, by0 + track.y[i] * s);
                pathH = h; pathW = w; pathLevel = level;
            }
            // 摇晃时不重建路径，整体平移一下
            float sx0 = ox - bx0, sy0 = oy - by0;
            c.save();
            c.translate(sx0, sy0);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(72 * s);
            paint.setColor(Toon.OUTLINE);
            c.drawPath(trackPath, paint);
            paint.setStrokeWidth(64 * s);
            paint.setColor(Color.rgb(141, 110, 99));
            c.drawPath(trackPath, paint);
            paint.setStrokeWidth(52 * s);
            paint.setColor(Color.rgb(255, 236, 179));
            c.drawPath(trackPath, paint);
            paint.setStrokeWidth(4 * s);
            paint.setColor(Color.argb(60, 141, 110, 99));
            c.drawPath(trackPath, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
            // 终点的树洞：快到时变红跳动
            float hx = track.x[track.n - 1], hy = track.y[track.n - 1];
            float frac = chain.n > 0 ? chain.pos[0] / track.len : 0;
            float danger = Math.max(0, Math.min(1, (frac - 0.7f) / 0.2f));
            float pulse = 1 + danger * 0.08f * (float) Math.sin(time * 10);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(hx), Y(hy), 50 * s * pulse, paint);
            for (int p = 0; p < 8; p++) {
                double a = p * Math.PI / 4 + time * 0.3;
                c.drawCircle(X(hx + (float) Math.cos(a) * 46), Y(hy + (float) Math.sin(a) * 46), 17 * s * pulse, paint);
            }
            paint.setColor(Color.rgb(121, 85, 72));
            c.drawCircle(X(hx), Y(hy), 46 * s * pulse, paint);
            for (int p = 0; p < 8; p++) {   // 洞口一圈花瓣
                double a = p * Math.PI / 4 + time * 0.3;
                int pc = danger > 0 ? Color.rgb(255, mix(213, 120, danger), mix(79, 100, danger)) : Color.rgb(255, 213, 79);
                float px = X(hx + (float) Math.cos(a) * 46), py = Y(hy + (float) Math.sin(a) * 46);
                paint.setColor(Toon.dark(pc, 0.85f));
                c.drawCircle(px, py, 13 * s * pulse, paint);
                paint.setColor(pc);
                c.drawCircle(px - 1.5f * s, py - 2 * s, 10.5f * s * pulse, paint);
                paint.setColor(Color.argb(150, 255, 255, 255));
                c.drawCircle(px - 4 * s, py - 5 * s, 3 * s * pulse, paint);
            }
            paint.setColor(Color.rgb(62, 39, 35));
            c.drawCircle(X(hx), Y(hy), 34 * s * pulse, paint);
            // 洞里一双眼睛看着珠子
            float blink = (time % 3.5f) < 0.12f ? 0.15f : 1;
            paint.setColor(Color.WHITE);
            for (int sd = -1; sd <= 1; sd += 2) {
                rect.set(X(hx + sd * 12 - 6), Y(hy - 4 - 8 * blink), X(hx + sd * 12 + 6), Y(hy - 4 + 8 * blink));
                c.drawOval(rect, paint);
            }
        }

        private void drawBall(Canvas c, float x, float y, float k, int v, int alpha, float roll, float tx, float ty, boolean popping) {
            float r = BR * k * s, cx = X(x), cy = Y(y);
            if (r < 0.5f) return;
            paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(cx, cy, r + Math.max(1.5f * s, r * 0.09f), paint);
            paint.setColor((dark[v] & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(cx, cy, r, paint);
            paint.setColor((BASE[v] & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(cx - r * 0.05f, cy - r * 0.07f, r * 0.88f, paint);
            // 滚动的小花纹：沿着前进方向转
            float ang = roll / BR;
            float off = (float) Math.sin(ang) * r * 0.5f;
            if (Math.cos(ang) > -0.2f) {
                paint.setColor((light[v] & 0x00FFFFFF) | ((alpha * 160 / 255) << 24));
                c.drawCircle(cx + tx * off, cy + ty * off, r * 0.28f, paint);
            }
            paint.setColor(Color.argb(alpha * 220 / 255, 255, 255, 255));
            c.drawCircle(cx - r * 0.38f, cy - r * 0.42f, r * 0.17f, paint);
            if (popping) {
                paint.setColor(Color.argb(alpha * 150 / 255, 255, 255, 255));
                c.drawCircle(cx, cy, r, paint);
            }
        }

        /** 小海龟（俯视），头朝着瞄准的方向。 */
        private void drawTurtle(Canvas c) {
            float recoil = recoilT < 0.22f ? (float) Math.sin(recoilT / 0.22f * Math.PI) * (1 - recoilT / 0.22f) : 0;
            c.save();
            c.translate(X(CX), Y(CY));
            c.scale(s, s);
            // 影子（不跟着转）
            paint.setColor(Color.argb(50, 30, 20, 40));
            c.drawCircle(6, 12, 80, paint);
            c.rotate(aim);
            float paddle = (float) Math.sin(time * 4 + Math.abs(aimVel) * 0.02f) * 8;
            int limb = Color.rgb(174, 213, 129), limbD = Color.rgb(139, 186, 96);
            // 先画一遍深色描边，再上色
            for (int pass = 0; pass < 2; pass++) {
                Paint pp = pass == 0 ? olp : paint;
                if (pass == 1) paint.setColor(limb);
                for (int sd = -1; sd <= 1; sd += 2) {   // 四只小脚
                    c.save(); c.rotate(sd * (35 + paddle), sd * 50, -36);
                    rect.set(sd * 50 - 16, -60, sd * 50 + 16, -12); c.drawOval(rect, pp); c.restore();
                    c.save(); c.rotate(sd * (-30 - paddle), sd * 48, 40);
                    rect.set(sd * 48 - 13, 22, sd * 48 + 13, 62); c.drawOval(rect, pp); c.restore();
                }
                path.reset(); path.moveTo(-9, 56); path.lineTo(9, 56); path.lineTo(0, 76); path.close();
                c.drawPath(path, pp);
                c.drawCircle(0, -70 + recoil * 10, 25, pp);
                if (pass == 0) c.drawCircle(0, 0, 58, pp);
            }
            // 头
            float hy = -70 + recoil * 10;
            paint.setColor(limbD);
            c.drawCircle(0, hy + 6, 21, paint);
            paint.setColor(limb);
            c.drawCircle(0, hy - 2, 21, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawCircle(-8, hy - 14, 6, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-10, hy - 8, 7, paint);
            c.drawCircle(10, hy - 8, 7, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(-10, hy - 10, 4.5f, paint);
            c.drawCircle(10, hy - 10, 4.5f, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(-11.5f, hy - 11.5f, 1.6f, paint);
            c.drawCircle(8.5f, hy - 11.5f, 1.6f, paint);
            paint.setColor(Color.rgb(255, 171, 145));
            c.drawCircle(-15, hy + 4, 4, paint);
            c.drawCircle(15, hy + 4, 4, paint);
            // 龟壳：上亮下暗（光从屏幕上方来，所以壳的明暗不跟着转）
            c.rotate(-aim);
            paint.setColor(Color.rgb(56, 142, 60));
            c.drawCircle(0, 0, 58, paint);
            paint.setColor(Color.rgb(76, 175, 80));
            c.drawCircle(0, -4, 50, paint);
            c.rotate(aim);
            paint.setColor(Color.rgb(129, 199, 132));
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + Math.PI / 6;
                c.drawCircle((float) Math.cos(a) * 34, (float) Math.sin(a) * 34, 11, paint);
            }
            c.rotate(-aim);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(-30, -48, 8, -30);
            c.drawOval(rect, paint);
            c.restore();
            if (state == TITLE || state == PLAY || state == PAUSE) {
                // 嘴前面的珠子：从背上滑出来
                double a = Math.toRadians(aim);
                float sn = (float) Math.sin(a), cs = (float) -Math.cos(a);
                float e = Ui.outBack(loadT), es = Ui.inOutCubic(swapT);
                float mx = CX + sn * (MOUTH + recoil * 10), my = CY + cs * (MOUTH + recoil * 10);
                float px = CX + (mx - CX) * (swapT < 1 ? es : e), py = CY + (my - CY) * (swapT < 1 ? es : e);
                if (!losing) drawBall(c, px, py, 1, cur, 255, 0, sn, cs, false);
                // 背上的下一颗
                float nk = swapT < 1 ? 0.6f * (0.5f + 0.5f * es) : 0.6f * Ui.outBack(Math.min(1, loadT * 1.3f));
                paint.setColor(Color.argb(90, 255, 255, 255));
                c.drawCircle(X(CX), Y(CY), 18 * s, paint);
                if (!losing) drawBall(c, CX, CY, nk, next, 255, 0, 1, 0, false);
            }
        }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            ui.pill(c, 30, 22, 300, "⭐", "得分 " + Math.round(shownScore), 0xFFFF9F43, scorePulse);
            ui.pill(c, 350, 22, 300, "🏆", "最高 " + best, 0xFFFFB300, 0);
            ui.pill(c, 1350, 22, 220, null, "第 " + (level + 1) + " 关", 0xFF42A5F5, 0);
            if (baby) {
                ui.pill(c, 1060, 22, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
                ui.pill(c, 860, 22, 180, "❤", "× " + Math.max(0, lives), 0xFFFF5C8A, lifePulse);
            }
            ui.pill(c, 650, 100, 300, "🔵", "还剩 " + chain.alive() + " 颗", 0xFF66BB6A, comboPulse);
        }

        private void drawCard(Canvas c) {
            int accent = state == OVER ? 0xFF9575CD : state == PAUSE ? 0xFF42A5F5 : 0xFF66BB6A;
            ui.beginCard(c, Math.max(0, cardT) * 0.38f, 1000, 600, accent);
            mascot.draw(c, X0(370), Y0(350), 150 * s);
            String btn;
            if (state == TITLE) {
                ui.title(c, "珠子连连", 800, 262, 80, 0xFF43A047);
                int st = prefs.getInt("star" + level + sfxKey, 0);
                String sub = (level > 0 ? "◀  " : "     ") + "第 " + (level + 1) + " 关 " + Track.NAMES[level % Track.SHAPES] + (level < unlocked - 1 ? "  ▶" : "     ");
                float k = 1 + 0.08f * (float) Math.sin(levelPulse * Math.PI);
                c.save();
                c.scale(k, k, X0(800), Y0(335));
                ui.center(c, sub, 800, 350, 44, 0xFFFF7043);
                c.restore();
                for (int i = 0; i < 3; i++) ui.star(c, 740 + i * 60, 405, 24, i < st, 0);
                ui.center(c, "◀ ▶ 转身 · 按住 ▲ 转得快 · OK 发射 · ▼ 换珠子", 800, 470, 28, 0xFF8D6E63);
                ui.center(c, "三颗一样颜色挨在一起就会消掉，别让珠子滚进树洞！", 800, 512, 28, 0xFF8D6E63);
                btn = "开始";
            } else if (state == PAUSE) {
                ui.title(c, "暂停", 800, 270, 80, 0xFF42A5F5);
                ui.center(c, "第 " + (level + 1) + " 关 · 得分 " + score, 800, 350, 40, 0xFFFF7043);
                ui.center(c, "◀ 重新开始这一关　　再按 返回 退出", 800, 430, 30, 0xFF8D6E63);
                btn = "继续";
            } else if (state == CLEAR) {
                ui.title(c, "过关啦！", 800, 262, 80, 0xFF43A047);
                ui.stars(c, 800, 365, stars, 3, cardAge);
                ui.center(c, score + " 分" + (newRecord ? " · 新纪录！" : ""), 800, 458, 42, 0xFFFF7043);
                ui.center(c, (level + 1 < LEVELS ? "" : "全部通关，真厉害！ ") + "发射了 " + shots + " 颗 · 最多连锁 " + Math.max(1, maxCombo) + " 次", 800, 508, 28, 0xFF8D6E63);
                btn = level + 1 < LEVELS ? "下一关" : "回到开始";
            } else {
                ui.title(c, "差一点点！", 800, 270, 80, 0xFF7E57C2);
                ui.center(c, score + " 分" + (newRecord ? " · 新纪录！" : ""), 800, 360, 46, 0xFFFF7043);
                ui.center(c, "珠子滚进树洞啦，真棒！再试一次吧", 800, 430, 30, 0xFF8D6E63);
                btn = "再来一次";
            }
            ui.button(c, 800, 590, 280, 84, "OK " + btn, 0xFF4CAF50, 1);
            ui.hints(c, 690, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"), state == CLEAR || state == OVER ? "返回 选关" : "返回 退出");
            ui.endCard(c);
        }

        private float X0(float x) { return ui.X(x); }
        private float Y0(float y) { return ui.Y(y); }
    }
}
