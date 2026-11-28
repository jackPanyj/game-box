package com.jack.tvgolf;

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
 * 迷你高尔夫：俯视的小球场，18 个洞（墙、坡、沙坑、水塘、风车、移动挡板、传送水管）。
 * ◀ ▶ 转动箭头瞄准，OK 开始蓄力（力量条来回摆），再按 OK 击球。杆数越少越好。
 * 1 个人玩，或者 2～4 人轮流传遥控器：每个洞大家依次打完，再看记分卡。
 * 宝宝模式：洞口有磁力、进洞更容易、掉水里不罚杆、力量条摆得慢、每洞可以多打几杆。
 */
public class GolfActivity extends Activity {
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
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);   // 摇杆松开：当作松键，瞄准才会停下
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PICK = 1, PLAY = 2, TURN = 3, SCORE = 4, PAUSE = 5, OVER = 6;
        private static final int INTRO = 0, AIM = 1, POWER = 2, ROLL = 3, PIPE = 4, SPLASH = 5, SINK = 6, GIVEUP = 7;
        private static final int[] PCOL = {Color.rgb(239, 83, 80), Color.rgb(66, 165, 245), Color.rgb(255, 202, 40), Color.rgb(171, 71, 188)};
        private static final String[] AVATAR = {"🐻", "🐰", "🐼", "🐯"};
        private static final String[] COURSE_NAME = {"前 9 洞", "后 9 洞", "全部 18 洞"};
        private static final int[] COURSE_FROM = {0, 9, 0}, COURSE_LEN = {9, 9, 18};

        static final class Bit { float x, y, vx, vy, life, max, rot, vr, size; int color; int kind; }

        private final Course.Hole[] holes = Course.build();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui = new Ui();
        // 4 位选手的小动物（卡片上出场）；移动挡板是粉色小果冻怪
        private final Critter[] pets = new Critter[4];
        private Critter[] jellies = new Critter[0];
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String sfxKey = baby ? "_baby" : "";

        // 一场比赛
        private int state = TITLE, resumeState = PLAY, phase = INTRO;
        private int players = 1, course = 0, unlocked, hio;
        private final int[][] strokes = new int[4][18];
        private int holeNo, cur, shots;      // holeNo：这一场里的第几洞（0 起）；cur：当前玩家
        private Course.Hole hole;
        private final Course.Ball ball = new Course.Ball();
        private float restX, restY, holeT, rollT, animT, introT, time;
        private float aimA, aimV, aimShowT, powT, power, ballK = 1, shotPulse, shownShots;
        private boolean left, right, newRecord;
        private float pipeSX, pipeSY, cupSettleX, cupSettleY;
        private float[] postPulse = new float[0], moverPulse = new float[0];
        private Path[] outlinePaths = new Path[0], blockPaths = new Path[0];
        private final float[] trail = new float[48];
        private int trailN, trailHead;
        private float trailT;
        private float cardT, shake;
        private String celebrate = "";
        private Shader bg;
        private final float[] mp = new float[2];

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("golf", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = prefs.getInt("unlocked" + sfxKey, 0);
            hio = prefs.getInt("hio" + sfxKey, 0);
            players = Math.max(1, Math.min(4, prefs.getInt("players", 1)));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，杆数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            ol.setColor(Toon.OUTLINE);
            ol.setStyle(Paint.Style.FILL_AND_STROKE);
            ol.setStrokeJoin(Paint.Join.ROUND);
            ol.setStrokeCap(Paint.Cap.ROUND);
            // 🐻 🐰 🐼 🐯
            pets[0] = Critter.bear();
            pets[1] = Critter.bunny();
            pets[2] = Critter.bear(); pets[2].body = 0xFFFAFAFA; pets[2].belly = 0xFFFFFFFF; pets[2].inner = 0xFF424242; pets[2].rebuild();
            pets[3] = Critter.cat(); pets[3].body = 0xFFFF9800; pets[3].belly = 0xFFFFF3E0; pets[3].whiskers = true; pets[3].rebuild();
            for (Critter p : pets) { p.lookFront = true; p.pose = Toon.WAVE; }
            setFocusable(true);
            loadHole(0);
            ball.x = hole.teeX; ball.y = hole.teeY;
        }

        // ------------------------------------------------------------ 流程

        private boolean courseOpen(int c) { return c == 0 || (c == 1 && unlocked >= 1) || (c == 2 && unlocked >= 2); }

        private void newMatch() {
            for (int[] r : strokes) java.util.Arrays.fill(r, 0);
            holeNo = 0; cur = 0; newRecord = false;
            bits.clear(); ui.fx.clear();
            startHole();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void loadHole(int idx) {
            hole = holes[idx];
            outlinePaths = new Path[hole.outlines.length];
            for (int i = 0; i < hole.outlines.length; i++) outlinePaths[i] = poly(hole.outlines[i]);
            blockPaths = new Path[hole.blocks.length];
            for (int i = 0; i < hole.blocks.length; i++) blockPaths[i] = poly(hole.blocks[i]);
            postPulse = new float[hole.posts.length / 3];
            moverPulse = new float[hole.movers.length / 7];
            jellies = new Critter[moverPulse.length];
            for (int i = 0; i < jellies.length; i++) {
                Critter j = Critter.slime();
                j.body = Color.rgb(240, 98, 146); j.belly = Color.rgb(248, 187, 208);
                j.ears = Critter.EAR_NONE; j.legs = 0; j.shadow = false; j.lookFront = true;
                j.rebuild();
                jellies[i] = j;
            }
        }

        private static Path poly(float[] p) {
            Path q = new Path();
            q.moveTo(p[0], p[1]);
            for (int i = 2; i < p.length; i += 2) q.lineTo(p[i], p[i + 1]);
            q.close();
            return q;
        }

        private void startHole() {
            loadHole(COURSE_FROM[course] + holeNo);
            holeT = 0; cur = 0; introT = 0;
            startTurn();
            phase = INTRO;
            celebrate = "";
        }

        private void startTurn() {
            shots = 0; shownShots = 0;
            ball.x = restX = hole.teeX; ball.y = restY = hole.teeY;
            ball.vx = ball.vy = 0; ball.restT = 0; ball.pipe = -1;
            ballK = 0; animT = 0;
            aimA = (float) Math.atan2(hole.cupY - hole.teeY, hole.cupX - hole.teeX);
            aimV = 0; aimShowT = 0; trailN = 0;
            phase = AIM;
            celebrate = "";
        }

        private int cap() { return hole.par + (baby ? 5 : 4); }

        private void playerDone() {
            strokes[cur][holeNo] = shots;
            if (cur + 1 < players) {
                cur++;
                state = TURN; cardT = 0;
                pets[cur].pose = Toon.WAVE; pets[cur].land(1);
                sound(Sfx.TURN);
            } else {
                state = SCORE; cardT = 0;
                sound(Sfx.TURN);
            }
        }

        private void nextAfterScore() {
            if (holeNo + 1 < COURSE_LEN[course]) {
                holeNo++;
                startHole();
                state = PLAY;
            } else finishMatch();
        }

        private int total(int p) {
            int t = 0;
            for (int i = 0; i < COURSE_LEN[course]; i++) t += strokes[p][i];
            return t;
        }

        private int parTotal() {
            int t = 0;
            for (int i = 0; i < COURSE_LEN[course]; i++) t += holes[COURSE_FROM[course] + i].par;
            return t;
        }

        private String bestKey(int c) { return "best" + c + sfxKey; }

        private void finishMatch() {
            state = OVER; cardT = -0.08f;
            int best = 999;
            for (int p = 0; p < players; p++) best = Math.min(best, total(p));
            int old = prefs.getInt(bestKey(course), 0);
            SharedPreferences.Editor ed = prefs.edit();
            if (old == 0 || best < old) { ed.putInt(bestKey(course), best); newRecord = true; }
            if (course == 0 && unlocked < 1) unlocked = 1;
            if (course == 1 && unlocked < 2) unlocked = 2;
            ed.putInt("unlocked" + sfxKey, unlocked).apply();
            if (music != null) music.pause();
            sound(Sfx.OVER);
            confetti(W / 2, 300, 60);
            for (Critter p : pets) { p.pose = Toon.HAPPY; p.land(1); }
        }

        private int stars(int c) {
            int b = prefs.getInt(bestKey(c), 0);
            if (b == 0) return 0;
            int par = 0;
            for (int i = 0; i < COURSE_LEN[c]; i++) par += holes[COURSE_FROM[c] + i].par;
            if (b <= par) return 3;
            if (b <= par + COURSE_LEN[c]) return 2;
            return 1;
        }

        void onLeave() {
            hidden = true;
            left = right = false;
            if (state == PLAY || state == TURN || state == SCORE) { resumeState = state; state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY || state == TURN || state == SCORE) {
                resumeState = state; state = PAUSE; cardT = 0;
                left = right = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == PICK) { state = TITLE; cardT = 0; sound(Sfx.CLICK); return false; }
            if (state == OVER) { state = TITLE; cardT = 0; for (Critter p : pets) p.pose = Toon.WAVE; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { left = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { right = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { left = true; return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { right = true; return true; }
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    if (phase == AIM && aimShowT > 0.3f) {
                        phase = POWER; powT = 0; power = 0; left = right = false;
                        sound(Sfx.CLICK);
                    } else if (phase == POWER) putt();
                    else if (phase == INTRO && introT > 0.45f) { phase = AIM; aimShowT = 0; }
                    return true;
                }
                return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (cardT < 0.1f) return true;
                switch (state) {
                    case TITLE: state = PICK; cardT = 0; sound(Sfx.CLICK); break;
                    case PICK: if (courseOpen(course)) newMatch(); else sound(Sfx.LIP); break;
                    case TURN: state = PLAY; startTurn(); sound(Sfx.CLICK); break;
                    case SCORE: nextAfterScore(); sound(Sfx.CLICK); break;
                    case PAUSE:
                        state = resumeState; lastFrame = 0; sound(Sfx.CLICK);
                        if (musicOn && music != null) music.resume();
                        break;
                    case OVER: state = TITLE; cardT = 0; sound(Sfx.CLICK); for (Critter p : pets) p.pose = Toon.WAVE; break;
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK);
                    if (!musicOn && music != null) music.pause();
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        players = Math.max(1, Math.min(4, players + d));
                        prefs.edit().putInt("players", players).apply();
                        sound(Sfx.MOVE); pickPulse = 1;
                    } else if (state == PICK) {
                        course = (course + d + 3) % 3;
                        sound(Sfx.MOVE); pickPulse = 1;
                    } else if (state == PAUSE && d < 0) {
                        newMatch();
                    }
                    return true;
                }
            }
            return false;
        }

        private float pickPulse;

        private void putt() {
            float p = Math.max(0.05f, power);
            ball.vx = (float) Math.cos(aimA) * p * Course.MAX_SPEED;
            ball.vy = (float) Math.sin(aimA) * p * Course.MAX_SPEED;
            ball.restT = 0;
            restX = ball.x; restY = ball.y;
            shots++; shotPulse = 1;
            rollT = 0; trailN = 0;
            phase = ROLL;
            sound(Sfx.PUTT);
            puff(ball.x, ball.y, 6, Color.argb(200, 255, 255, 255));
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
            for (Critter p : pets) p.update(dt);
            for (Critter j : jellies) j.update(dt);
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.rot += b.vr * dt;
                if (b.kind != 0) { b.vy += 500 * dt; b.vx *= (1 - dt * 1.2f); } else { b.vx *= (1 - dt * 3); b.vy *= (1 - dt * 3); }
                if (b.life <= 0) it.remove();
            }
            cardT = Math.min(5, cardT + dt);
            shake = Math.max(0, shake - dt);
            shotPulse = Math.max(0, shotPulse - dt * 4);
            pickPulse = Math.max(0, pickPulse - dt * 4);
            for (int i = 0; i < postPulse.length; i++) postPulse[i] = Math.max(0, postPulse[i] - dt * 3);
            for (int i = 0; i < moverPulse.length; i++) moverPulse[i] = Math.max(0, moverPulse[i] - dt * 3);
            shownShots += (shots - shownShots) * Math.min(1, dt * 10);
            if (Math.abs(shots - shownShots) < 0.05f) shownShots = shots;

            if (state == PAUSE) return;
            holeT += dt;   // 风车、挡板一直在动
            if (state == TITLE || state == PICK) { ballK = 1; return; }
            if (state != PLAY) return;

            switch (phase) {
                case INTRO:
                    introT += dt;
                    if (introT > 1.6f) { phase = AIM; aimShowT = 0; }
                    break;
                case AIM: {
                    aimShowT = Math.min(1, aimShowT + dt / 0.35f);
                    ballK = Math.min(1, ballK + dt / 0.35f);
                    int dir = (right ? 1 : 0) - (left ? 1 : 0);
                    float maxV = baby ? 1.6f : 2.2f;
                    if (dir != 0) aimV += dir * 7f * dt;                    // 按住越转越快
                    else aimV *= (float) Math.exp(-12 * dt);                 // 松手滑一小段停下
                    aimV = Math.max(-maxV, Math.min(maxV, aimV));
                    aimA += aimV * dt;
                    break;
                }
                case POWER:
                    powT += dt;
                    float period = baby ? 2.8f : 1.9f;
                    power = 0.5f - 0.5f * (float) Math.cos(powT * Math.PI * 2 / period);   // 来回摆，两头慢中间快
                    break;
                case ROLL: rollStep(dt); break;
                case PIPE:
                    animT += dt;
                    if (animT >= 0.8f) {
                        Course.exitPipe(hole, ball);
                        phase = ROLL; ballK = 1;
                        sound(Sfx.PIPE);
                        puff(ball.x, ball.y, 8, Color.rgb(165, 214, 167));
                    }
                    break;
                case SPLASH:
                    animT += dt;
                    if (animT >= 1.1f) {
                        ball.x = restX; ball.y = restY; ball.vx = ball.vy = 0;
                        ballK = 0;
                        if (shots >= cap()) { phase = GIVEUP; animT = 0; }
                        else { phase = AIM; aimShowT = 0; aimA = (float) Math.atan2(hole.cupY - ball.y, hole.cupX - ball.x); }
                    }
                    break;
                case SINK:
                    animT += dt;
                    if (animT >= (shots == 1 ? 2.8f : 1.9f)) playerDone();
                    break;
                case GIVEUP:
                    animT += dt;
                    if (animT >= 1.6f) playerDone();
                    break;
            }
            // 拖尾
            if (phase == ROLL) {
                trailT += dt;
                if (trailT > 0.03f) {
                    trailT = 0;
                    trail[trailHead * 2] = ball.x; trail[trailHead * 2 + 1] = ball.y;
                    trailHead = (trailHead + 1) % (trail.length / 2);
                    trailN = Math.min(trailN + 1, trail.length / 2);
                }
            } else if (trailN > 0) {
                trailT += dt;
                if (trailT > 0.03f) { trailT = 0; trailN--; }
            }
        }

        private void rollStep(float dt) {
            rollT += dt;
            int r = Course.step(hole, ball, holeT - dt, dt, baby);
            if (ball.hitWall > 90) { sound(Sfx.WALL); if (ball.hitWall > 500) shake = 0.12f; }
            if (ball.hitBump > 60) {
                sound(Sfx.BOING);
                for (int i = 0; i < hole.posts.length; i += 3)
                    if (Math.hypot(hole.posts[i] - ball.x, hole.posts[i + 1] - ball.y) < hole.posts[i + 2] + 20) postPulse[i / 3] = 1;
                for (int i = 0; i < hole.movers.length; i += 7) {
                    Course.moverPos(hole.movers, i, holeT, mp);
                    if (Math.hypot(mp[0] - ball.x, mp[1] - ball.y) < hole.movers[i + 4] + 24) {
                        if (moverPulse[i / 7] < 0.5f) jellies[i / 7].poke();   // 被球撞到：小果冻抖一下
                        moverPulse[i / 7] = 1;
                    }
                }
            }
            if (ball.lip) { sound(Sfx.LIP); pop(hole.cupX, hole.cupY - 50, "太快啦！", Color.rgb(255, 224, 130), 34); }
            if (r == Course.ROLLING && rollT > 15) r = Course.STOPPED;
            switch (r) {
                case Course.STOPPED:
                    ball.vx = ball.vy = 0;
                    if (shots >= cap()) { phase = GIVEUP; animT = 0; sound(Sfx.LIP); }
                    else {
                        phase = AIM; aimShowT = 0; aimV = 0;
                        aimA = (float) Math.atan2(hole.cupY - ball.y, hole.cupX - ball.x);
                    }
                    break;
                case Course.SUNK:
                    phase = SINK; animT = 0;
                    cupSettleX = ball.x; cupSettleY = ball.y;
                    ball.vx = ball.vy = 0;
                    celebrate = label();
                    if (shots == 1) {
                        hio++; prefs.edit().putInt("hio" + sfxKey, hio).apply();
                        sound(Sfx.HIO);
                        confetti(hole.cupX, hole.cupY, 90);
                        shake = 0.25f;
                    } else {
                        sound(Sfx.CUP);
                        confetti(hole.cupX, hole.cupY, shots - hole.par <= 0 ? 40 : 18);
                    }
                    break;
                case Course.WATER:
                    phase = SPLASH; animT = 0;
                    ball.vx = ball.vy = 0;
                    sound(Sfx.SPLASH);
                    splash(ball.x, ball.y);
                    if (!baby) {
                        shots++; shotPulse = 1;
                        pop(ball.x, ball.y - 50, "扑通！+1 杆", Color.rgb(129, 212, 250), 38);
                    } else pop(ball.x, ball.y - 50, "扑通！再来一次", Color.rgb(129, 212, 250), 38);
                    break;
                case Course.PIPE:
                    phase = PIPE; animT = 0;
                    pipeSX = ball.x; pipeSY = ball.y;
                    sound(Sfx.PIPE);
                    break;
            }
        }

        private String label() {
            int d = shots - hole.par;
            if (shots == 1) return "一杆进洞！";
            if (d <= -2) return "老鹰球！";
            if (d == -1) return "小鸟球！";
            if (d == 0) return "标准杆，真棒！";
            if (d == 1) return "进啦！多 1 杆";
            return "进洞啦！";
        }

        private void confetti(float x, float y, int n) {
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(239, 83, 80), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(240, 98, 146), Color.WHITE};
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = new Bit();
                double a = -Math.PI / 2 + (random.nextFloat() - 0.5f) * 2.6f;
                float sp = 300 + random.nextFloat() * 520;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 1.2f + random.nextFloat() * 0.9f; b.color = cols[i % cols.length];
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 720; b.size = 7 + random.nextFloat() * 6;
                b.kind = i % 4 == 0 ? 11 : 1;   // 11 = 小星星，1 = 彩纸
                bits.add(b);
            }
        }

        private void puff(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 260; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 60 + random.nextFloat() * 120;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.4f + random.nextFloat() * 0.3f; b.color = color; b.size = 5 + random.nextFloat() * 4; b.kind = 0;
                bits.add(b);
            }
        }

        private void splash(float x, float y) {
            for (int i = 0; i < 14 && bits.size() < 260; i++) {
                Bit b = new Bit();
                double a = -Math.PI / 2 + (random.nextFloat() - 0.5f) * 2.2f;
                float sp = 160 + random.nextFloat() * 220;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.5f + random.nextFloat() * 0.3f; b.color = Color.rgb(179, 229, 252); b.size = 5 + random.nextFloat() * 4; b.kind = 1;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            ui.fx.text(x, y, s, color, size);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return Course.easeInOutCubic(t); }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }

        // ------------------------------------------------------------ 绘制

        private float s = 1, ox, oy, ox0, oy0;

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            s = Math.min(w / W, h / H);
            ox = ox0 = (w - W * s) / 2; oy = oy0 = (h - H * s) / 2;
            ui.frame(s, ox0, oy0, w, h);
            bg = new LinearGradient(0, 0, 0, h, Color.rgb(67, 160, 71), Color.rgb(46, 125, 50), Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bg == null) return;
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake * s : 0, shy = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake * s : 0;
            ox = ox0 + shx; oy = oy0 + shy;
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            drawScenery(c);
            // 新的一洞：球场从右边滑进来，带一点回弹
            float slide = 0;
            if (state == PLAY && phase == INTRO) slide = (1 - easeOutCubic(clamp01(introT / 0.6f))) * 900;
            c.save();
            c.translate(slide, 0);
            drawCourse(c);
            drawBallAndAim(c);
            c.restore();
            for (Bit b : bits) {
                float a = clamp01(b.life / b.max * 1.6f);
                int col = (b.color & 0x00FFFFFF) | ((int) (255 * a) << 24);
                paint.setColor(col);
                if (b.kind == 11) {
                    ui.starRaw(c, b.x, b.y, b.size * 1.4f, b.rot, paint);
                } else if (b.kind == 1) {
                    c.save();
                    c.rotate(b.rot, b.x, b.y);
                    c.drawRect(b.x - b.size, b.y - b.size * 0.5f, b.x + b.size, b.y + b.size * 0.5f, paint);
                    c.restore();
                } else {
                    c.drawCircle(b.x, b.y, b.size * (1.6f - a * 0.6f), paint);
                }
            }
            if (state == PLAY && phase == POWER) drawPowerBar(c);
            c.restore();
            // 界面层：用 Ui 按虚拟坐标画（不跟着屏幕抖）
            ui.fx.draw(c);
            if (state == PLAY || state == PAUSE) drawHud(c);
            if (state == PLAY) drawBanner(c);
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        /** 球场外面的小树丛和小花，固定位置：深色描边 + 亮面。 */
        private void drawScenery(Canvas c) {
            for (int i = 0; i < 22; i++) {
                float x = (i * 389 % 1560) + 20, y = 150 + (i * 241 % 740), r = 26 + i % 3 * 6;
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(x, y, r + 4, paint);
                paint.setColor(Color.rgb(56, 142, 60));
                c.drawCircle(x, y, r, paint);
                paint.setColor(Color.rgb(76, 175, 80));
                c.drawCircle(x - 8, y - 8, 16 + i % 3 * 4, paint);
                paint.setColor(Color.argb(90, 255, 255, 255));
                c.drawCircle(x - 13, y - 14, 5, paint);
                if (i % 3 == 0) {
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(x + 14, y + 6, 7.5f, paint);
                    paint.setColor(i % 2 == 0 ? Color.rgb(255, 245, 157) : Color.rgb(248, 187, 208));
                    c.drawCircle(x + 14, y + 6, 5, paint);
                }
            }
        }

        private void drawCourse(Canvas c) {
            // 草地 + 阴影 + 条纹
            for (int i = 0; i < outlinePaths.length; i++) {
                Path p = outlinePaths[i];
                c.save();
                c.translate(10, 12);
                paint.setColor(Color.argb(70, 0, 0, 0));
                c.drawPath(p, paint);
                c.restore();
                paint.setColor(Color.rgb(124, 203, 108));
                c.drawPath(p, paint);
                c.save();
                c.clipPath(p);
                paint.setColor(Color.rgb(139, 214, 120));
                for (int x = -900; x < 1700; x += 120) {
                    path.reset();
                    path.moveTo(x, 150); path.lineTo(x + 60, 150); path.lineTo(x + 60 + 700, 860); path.lineTo(x + 700, 860); path.close();
                    c.drawPath(path, paint);
                }
                c.restore();
            }
            // 坡：深一点的草 + 往下坡方向慢慢流动的箭头
            float[] sl = hole.slopes;
            for (int i = 0; i < sl.length; i += 6) {
                rect.set(sl[i], sl[i + 1], sl[i + 2], sl[i + 3]);
                paint.setColor(Color.argb(55, 27, 94, 32));
                c.drawRect(rect, paint);
                c.save();
                c.clipRect(rect);
                float ax = sl[i + 4], ay = sl[i + 5], al = (float) Math.hypot(ax, ay);
                float ux = ax / al, uy = ay / al;
                float flow = (time * 40) % 70;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6);
                paint.setStrokeCap(Paint.Cap.ROUND);
                for (float gx = sl[i] - 35; gx < sl[i + 2] + 70; gx += 70) {
                    for (float gy = sl[i + 1] - 35; gy < sl[i + 3] + 70; gy += 70) {
                        float cx = gx + ux * flow, cy = gy + uy * flow;
                        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 3 + gx * 0.02f + gy * 0.02f);
                        paint.setColor(Color.argb((int) (60 + 50 * pulse), 255, 255, 255));
                        path.reset();
                        path.moveTo(cx - uy * 14 - ux * 8, cy + ux * 14 - uy * 8);
                        path.lineTo(cx + ux * 6, cy + uy * 6);
                        path.lineTo(cx + uy * 14 - ux * 8, cy - ux * 14 - uy * 8);
                        c.drawPath(path, paint);
                    }
                }
                paint.setStyle(Paint.Style.FILL);
                c.restore();
            }
            // 沙坑
            float[] sd = hole.sand;
            for (int i = 0; i < sd.length; i += 4) {
                rect.set(sd[i], sd[i + 1], sd[i + 2], sd[i + 3]);
                paint.setColor(Color.rgb(230, 205, 140));
                c.drawRoundRect(rect, 40, 40, paint);
                paint.setColor(Color.rgb(245, 225, 170));
                rect.inset(10, 10);
                c.drawRoundRect(rect, 32, 32, paint);
                paint.setColor(Color.rgb(205, 175, 110));
                for (int q = 0; q < 30; q++) {
                    float x = sd[i] + 20 + (q * 53 % Math.max(1, (int) (sd[i + 2] - sd[i] - 40)));
                    float y = sd[i + 1] + 20 + (q * 37 % Math.max(1, (int) (sd[i + 3] - sd[i + 1] - 40)));
                    c.drawCircle(x, y, 3, paint);
                }
            }
            // 水塘：水面上的波纹慢慢晃
            float[] wa = hole.water;
            for (int i = 0; i < wa.length; i += 4) {
                rect.set(wa[i], wa[i + 1], wa[i + 2], wa[i + 3]);
                paint.setColor(Color.rgb(41, 121, 255));
                c.drawRoundRect(rect, 26, 26, paint);
                rect.inset(8, 8);
                paint.setColor(Color.rgb(79, 163, 255));
                c.drawRoundRect(rect, 20, 20, paint);
                c.save();
                c.clipRect(rect);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4);
                paint.setColor(Color.argb(120, 255, 255, 255));
                for (float y = wa[i + 1] + 40; y < wa[i + 3]; y += 60) {
                    for (float x = wa[i] + 20; x < wa[i + 2]; x += 110) {
                        float off = (float) Math.sin(time * 1.6f + x * 0.03f + y * 0.05f) * 12;
                        rect.set(x + off, y - 8, x + off + 50, y + 8);
                        c.drawArc(rect, 200, 140, false, paint);
                    }
                }
                paint.setStyle(Paint.Style.FILL);
                c.restore();
            }
            // 墙：木头边框
            for (Path p : outlinePaths) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(18);
                paint.setColor(Color.rgb(141, 103, 70));
                c.drawPath(p, paint);
                paint.setStrokeWidth(6);
                paint.setColor(Color.rgb(188, 143, 98));
                c.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            for (Path p : blockPaths) {
                c.save(); c.translate(6, 8);
                paint.setColor(Color.argb(70, 0, 0, 0));
                c.drawPath(p, paint);
                c.restore();
                paint.setColor(Color.rgb(161, 120, 82));
                c.drawPath(p, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6);
                paint.setColor(Color.rgb(121, 85, 58));
                c.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            // 水管：入口深色，出口亮色，中间一串慢慢流动的小点
            float[] pp = hole.pipes;
            for (int i = 0; i < pp.length; i += 4) {
                float dx = pp[i + 2] - pp[i], dy = pp[i + 3] - pp[i + 1], len = (float) Math.hypot(dx, dy);
                int n = (int) (len / 40);
                for (int q = 0; q < n; q++) {
                    float u = ((q + (time * 1.5f) % 1) / n);
                    float a = (float) Math.sin(u * Math.PI);
                    paint.setColor(Color.argb((int) (90 * a), 255, 255, 255));
                    c.drawCircle(pp[i] + dx * u, pp[i + 1] + dy * u - (float) Math.sin(u * Math.PI) * 60, 5, paint);
                }
                drawPipe(c, pp[i], pp[i + 1], true);
                drawPipe(c, pp[i + 2], pp[i + 3], false);
            }
            // 洞和小旗子
            drawCup(c);
            // 弹弹柱：描边 + 红白圈 + 高光
            float[] po = hole.posts;
            for (int i = 0; i < po.length; i += 3) {
                float k = 1 + 0.18f * (float) Math.sin(postPulse[i / 3] * Math.PI);
                float r = po[i + 2] * k;
                paint.setColor(Color.argb(70, 0, 0, 0));
                c.drawCircle(po[i] + 5, po[i + 1] + 7, po[i + 2], paint);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(po[i], po[i + 1], r + 4, paint);
                paint.setColor(Color.rgb(229, 57, 53));
                c.drawCircle(po[i], po[i + 1], r, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(po[i], po[i + 1], r * 0.7f, paint);
                paint.setColor(Color.rgb(229, 57, 53));
                c.drawCircle(po[i], po[i + 1], r * 0.42f, paint);
                paint.setColor(Color.argb(150, 255, 255, 255));
                c.drawCircle(po[i] - r * 0.35f, po[i + 1] - r * 0.35f, r * 0.18f, paint);
            }
            // 移动挡板：粉色小果冻怪（Critter），身体的圆正好是碰撞圆；撞到会压扁一下
            float[] mv = hole.movers;
            for (int i = 0; i < mv.length; i += 7) {
                Course.moverPos(mv, i, holeT, mp);
                float r = mv[i + 4];
                float sq = (float) Math.sin(moverPulse[i / 7] * Math.PI * 2) * moverPulse[i / 7] * 0.18f;
                // 轨道
                paint.setColor(Color.argb(50, 0, 0, 0));
                paint.setStrokeWidth(10);
                paint.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(mv[i], mv[i + 1], mv[i + 2], mv[i + 3], paint);
                c.save();
                c.scale(1 + sq, 1 - sq, mp[0], mp[1]);
                paint.setColor(Color.argb(70, 0, 0, 0));
                c.drawCircle(mp[0] + 5, mp[1] + 7, r, paint);
                Critter j = jellies[i / 7];
                j.pose = moverPulse[i / 7] > 0.3f ? Toon.HURT : Toon.IDLE;
                float size = r * 200 / 64f;   // Critter 圆身体半径 64（本地单位），中心在脚底上方 72
                j.draw(c, mp[0], mp[1] + r * 72 / 64f, size);
                c.restore();
            }
            // 风车：叶片和轴都加深色描边
            float[] ml = hole.mills;
            ol.setStrokeWidth(7);
            for (int i = 0; i < ml.length; i += 4) {
                float cx = ml[i], cy = ml[i + 1], len = ml[i + 2];
                float a0 = (float) Math.toDegrees(holeT * ml[i + 3]);
                for (int q = 0; q < 4; q++) {
                    c.save();
                    c.rotate(a0 + q * 90, cx, cy);
                    paint.setColor(Color.argb(60, 0, 0, 0));
                    rect.set(cx + 4, cy - Course.BLADE_R + 8, cx + len + 4, cy + Course.BLADE_R + 8);
                    c.drawRoundRect(rect, 8, 8, paint);
                    rect.set(cx, cy - Course.BLADE_R - 4, cx + len, cy + Course.BLADE_R + 4);
                    c.drawRoundRect(rect, 10, 10, ol);
                    paint.setColor(Color.rgb(250, 250, 250));
                    c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(q % 2 == 0 ? Color.rgb(239, 83, 80) : Color.rgb(66, 165, 245));
                    rect.set(cx + len * 0.35f, cy - Course.BLADE_R - 4, cx + len * 0.65f, cy + Course.BLADE_R + 4);
                    c.drawRect(rect, paint);
                    paint.setColor(Color.argb(40, 40, 20, 40));
                    rect.set(cx + 6, cy + 2, cx + len - 6, cy + Course.BLADE_R + 4);
                    c.drawRect(rect, paint);
                    c.restore();
                }
                c.drawCircle(cx, cy, Course.HUB_R + 6, ol);
                paint.setColor(Color.rgb(198, 40, 40));
                c.drawCircle(cx, cy, Course.HUB_R + 6, paint);
                paint.setColor(Color.rgb(255, 213, 79));
                c.drawCircle(cx, cy, Course.HUB_R * 0.6f, paint);
                paint.setColor(Color.argb(160, 255, 255, 255));
                c.drawCircle(cx - Course.HUB_R * 0.3f, cy - Course.HUB_R * 0.35f, Course.HUB_R * 0.18f, paint);
            }
        }

        private void drawPipe(Canvas c, float x, float y, boolean in) {
            float pulse = 1 + 0.06f * (float) Math.sin(time * 4 + (in ? 0 : 1.5f));
            paint.setColor(Color.argb(70, 0, 0, 0));
            c.drawCircle(x + 5, y + 7, Course.PIPE_R + 10, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(x, y, (Course.PIPE_R + 14) * pulse, paint);
            paint.setColor(Color.rgb(46, 125, 50));
            c.drawCircle(x, y, (Course.PIPE_R + 10) * pulse, paint);
            paint.setColor(Color.rgb(102, 187, 106));
            c.drawCircle(x, y, (Course.PIPE_R + 4) * pulse, paint);
            paint.setColor(in ? Color.rgb(20, 40, 20) : Color.rgb(200, 230, 201));
            c.drawCircle(x, y, Course.PIPE_R - 2, paint);
            if (!in) {
                text.setTextSize(26);
                text.setColor(Color.rgb(46, 125, 50));
                c.drawText("★", x, y + 9, text);
            }
        }

        private void drawCup(Canvas c) {
            float x = hole.cupX, y = hole.cupY;
            paint.setColor(Color.rgb(165, 214, 167));
            c.drawCircle(x, y, Course.CUP_R + 9, paint);
            if (baby) {   // 宝宝模式：洞口一圈淡淡的磁力光
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4);
                float u = (time * 0.8f) % 1;
                paint.setColor(Color.argb((int) (120 * (1 - u)), 255, 255, 255));
                c.drawCircle(x, y, 40 + 90 * easeOutCubic(u), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(x, y, Course.CUP_R, paint);
            paint.setColor(Color.rgb(66, 66, 66));
            c.drawCircle(x, y + 3, Course.CUP_R - 5, paint);
            // 旗杆和旗子（飘动）
            float poleTop = y - 110;
            paint.setColor(Color.argb(60, 0, 0, 0));
            paint.setStrokeWidth(5);
            c.drawLine(x, y, x + 40, y - 30, paint);
            paint.setColor(Color.rgb(250, 250, 250));
            c.drawLine(x, y, x, poleTop, paint);
            float wave = (float) Math.sin(time * 5) * 8, wave2 = (float) Math.sin(time * 5 + 1.2f) * 6;
            path.reset();
            path.moveTo(x, poleTop);
            path.quadTo(x + 36, poleTop + wave2, x + 72, poleTop + 20 + wave);
            path.quadTo(x + 36, poleTop + 34 + wave2, x, poleTop + 44);
            path.close();
            ol.setStrokeWidth(6);
            c.drawPath(path, ol);
            paint.setColor(PCOL[cur % 4]);
            c.drawPath(path, paint);
            text.setTextSize(22);
            text.setColor(Color.WHITE);
            c.drawText(String.valueOf(holeNo + 1), x + 26, poleTop + 28, text);
        }

        private void drawBallAndAim(Canvas c) {
            if (state != PLAY && state != PAUSE) {
                if (state == TITLE || state == PICK) drawBall(c, hole.teeX, hole.teeY, 1);
                return;
            }
            // 发球台
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(hole.teeX - 30, hole.teeY - 30, hole.teeX + 30, hole.teeY + 30);
            c.drawRoundRect(rect, 10, 10, paint);
            if (phase == INTRO) return;
            // 拖尾
            int cap = trail.length / 2;
            for (int i = 0; i < trailN; i++) {
                int idx = (trailHead - 1 - i + cap * 2) % cap;
                float a = 1 - i / (float) cap;
                paint.setColor(Color.argb((int) (110 * a * a), 255, 255, 255));
                c.drawCircle(trail[idx * 2], trail[idx * 2 + 1], Course.BALL_R * (0.3f + 0.6f * a), paint);
            }
            if (phase == AIM || phase == POWER) drawAim(c);
            float bx = ball.x, by = ball.y, k = 1;
            switch (phase) {
                case AIM: case POWER: k = easeOutBack(ballK); break;
                case PIPE:
                    if (animT < 0.3f) {   // 被吸进入口
                        float u = easeInCubic(animT / 0.3f);
                        int i = ball.pipe * 4;
                        bx = pipeSX + (hole.pipes[i] - pipeSX) * u; by = pipeSY + (hole.pipes[i + 1] - pipeSY) * u; k = 1 - u;
                    } else if (animT < 0.55f) {   // 在管子里跑：一个亮点沿着弧线飞过去
                        float u = easeInOutCubic((animT - 0.3f) / 0.25f);
                        int i = ball.pipe * 4;
                        float px = hole.pipes[i] + (hole.pipes[i + 2] - hole.pipes[i]) * u;
                        float py = hole.pipes[i + 1] + (hole.pipes[i + 3] - hole.pipes[i + 1]) * u - (float) Math.sin(u * Math.PI) * 60;
                        paint.setColor(Color.argb(200, 255, 255, 255));
                        c.drawCircle(px, py, 8, paint);
                        return;
                    } else {   // 从出口弹出来
                        int i = ball.pipe * 4;
                        bx = hole.pipes[i + 2]; by = hole.pipes[i + 3];
                        k = easeOutBack(clamp01((animT - 0.55f) / 0.25f));
                    }
                    break;
                case SPLASH: {
                    float u = clamp01(animT / 0.45f);
                    k = 1 - easeInCubic(u);
                    // 水波圈
                    for (int r = 0; r < 3; r++) {
                        float v = clamp01((animT - r * 0.15f) / 0.8f);
                        if (v <= 0 || v >= 1) continue;
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(4);
                        paint.setColor(Color.argb((int) (200 * (1 - v)), 255, 255, 255));
                        c.drawCircle(bx, by, 10 + 60 * easeOutCubic(v), paint);
                        paint.setStyle(Paint.Style.FILL);
                    }
                    if (animT > 0.8f) {   // 回到上一次停下的地方
                        k = easeOutBack(clamp01((animT - 0.8f) / 0.3f));
                        bx = restX; by = restY;
                    }
                    break;
                }
                case SINK: {
                    float u = easeInCubic(clamp01(animT / 0.35f));
                    bx = cupSettleX + (hole.cupX - cupSettleX) * u; by = cupSettleY + (hole.cupY - cupSettleY) * u;
                    k = 1 - 0.55f * u;
                    if (animT > 0.35f) k = 0;
                    break;
                }
            }
            if (k > 0.01f) drawBall(c, bx, by, k);
        }

        private void drawBall(Canvas c, float x, float y, float k) {
            float r = Course.BALL_R * k;
            paint.setColor(Color.argb(80, 0, 0, 0));
            c.drawCircle(x + 4, y + 5, r, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(x, y, r + 3 * k, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(x, y, r, paint);
            paint.setColor(Color.argb(40, 60, 40, 60));   // 下半暗
            rect.set(x - r, y - r, x + r, y + r);
            c.drawArc(rect, 10, 160, false, paint);
            paint.setColor(PCOL[cur % 4]);
            c.drawCircle(x, y, r * 0.42f, paint);
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawCircle(x - r * 0.35f, y - r * 0.4f, r * 0.22f, paint);
        }

        private void drawAim(Canvas c) {
            float e = easeOutBack(aimShowT);
            float ux = (float) Math.cos(aimA), uy = (float) Math.sin(aimA);
            float base = baby ? 260 : 170;
            float len = (phase == POWER ? 70 + 230 * power : base) * e;
            // 一串圆点（宝宝模式更长）
            int dots = (int) (len / 22);
            for (int i = 1; i <= dots; i++) {
                float d = 26 + i * 22;
                if (d > len + 20) break;
                float a = 1 - i / (float) (dots + 2);
                paint.setColor(Color.argb((int) (220 * a), 255, 255, 255));
                c.drawCircle(ball.x + ux * d, ball.y + uy * d, 5.5f, paint);
            }
            // 箭头
            float tipX = ball.x + ux * (len + 40), tipY = ball.y + uy * (len + 40);
            float bob = phase == AIM ? (float) Math.sin(time * 6) * 4 : 0;
            tipX += ux * bob; tipY += uy * bob;
            path.reset();
            path.moveTo(tipX + ux * 22, tipY + uy * 22);
            path.lineTo(tipX - uy * 18, tipY + ux * 18);
            path.lineTo(tipX + uy * 18, tipY - ux * 18);
            path.close();
            int col = phase == POWER ? powerColor(power) : Color.rgb(255, 235, 59);
            paint.setColor(Color.argb(90, 0, 0, 0));
            c.save(); c.translate(3, 4); c.drawPath(path, paint); c.restore();
            ol.setStrokeWidth(6);
            c.drawPath(path, ol);
            paint.setColor(col);
            c.drawPath(path, paint);
        }

        private static int powerColor(float p) {
            if (p < 0.5f) {
                float u = p / 0.5f;
                return Color.rgb((int) (102 + (255 - 102) * u), (int) (187 + (235 - 187) * u), (int) (106 + (59 - 106) * u));
            }
            float u = (p - 0.5f) / 0.5f;
            return Color.rgb(255, (int) (235 - (235 - 112) * u), (int) (59 - (59 - 67) * u));
        }

        // ------------------------------------------------------------ HUD

        /** 力量条（画在虚拟坐标的画布里）：描边槽 + 一格一格亮起来。 */
        private void drawPowerBar(Canvas c) {
            float bw = 520, bx = W / 2 - bw / 2, by = 852, bh = 30;
            rect.set(bx - 10, by - 10, bx + bw + 10, by + bh + 10);
            paint.setColor(Toon.OUTLINE);
            c.drawRoundRect(rect, 25, 25, paint);
            rect.set(bx - 6, by - 6, bx + bw + 6, by + bh + 6);
            paint.setColor(Color.rgb(250, 244, 240));
            c.drawRoundRect(rect, 21, 21, paint);
            for (int i = 0; i < 26; i++) {
                float u = i / 26f;
                paint.setColor(u <= power ? powerColor(u) : Color.argb(40, 59, 42, 47));
                rect.set(bx + bw * u + 2, by, bx + bw * (u + 1 / 26f) - 2, by + bh);
                c.drawRoundRect(rect, 6, 6, paint);
            }
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(bx + 4, by + 3, bx + bw * power - 4, by + 9);
            if (power > 0.02f) c.drawRoundRect(rect, 3, 3, paint);
        }

        private void drawHud(Canvas c) {
            // 胶囊宽度都固定（按最长的样子算），杆数变化时绝不左右晃
            ui.pill(c, 30, 26, 420, "⛳", "第 " + (holeNo + 1) + " 洞 · 标准杆 " + hole.par, 0xFF43A047, 0);
            ui.pill(c, 466, 26, 230, "⭐", "杆数 " + Math.round(shownShots), 0xFFFF9F43, shotPulse);
            // 右上：当前玩家 + 这一场的总杆数
            ui.pill(c, W - 30 - 250, 26, 250, "🏁", "总杆 " + (total(cur) + (strokes[cur][holeNo] == 0 ? shots : 0)), 0xFF26A69A, 0);
            ui.pill(c, W - 30 - 250 - 16 - 180, 26, 180, AVATAR[cur], (cur + 1) + "P", PCOL[cur], 0);
            // 第二行：宝宝模式 + 洞名
            if (baby) ui.pill(c, 30, 104, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            ui.text.setTextSize(30 * s);
            float wn = ui.text.measureText(hole.name) / s + 56;
            ui.panel(c, W / 2 - wn / 2, 108, W / 2 + wn / 2, 156, 24, 0xFF2E7D32);
            ui.label(c, hole.name, W / 2, 143, 30, 0xFFDCEDC8, Toon.OUTLINE, Paint.Align.CENTER);
            // 底部：操作提示 / 力量条两边的字
            if (state == PLAY && phase == AIM) {
                ui.label(c, "◀ ▶ 瞄准　　OK 准备击球", W / 2, 874, 30, Color.WHITE, Toon.OUTLINE, Paint.Align.CENTER);
            } else if (state == PLAY && phase == POWER) {
                float bw = 520, bx = W / 2 - bw / 2, by = 852;
                ui.label(c, "力气", bx - 28, by + 26, 30, Color.WHITE, Toon.OUTLINE, Paint.Align.RIGHT);
                ui.label(c, "OK 击球！", bx + bw + 28, by + 26, 30, Color.WHITE, Toon.OUTLINE, Paint.Align.LEFT);
            }
        }

        /** 新的一洞的大标题、进洞庆祝、这洞打完的提示。 */
        private void drawBanner(Canvas c) {
            String big = null, small = null;
            float t = 0, life = 1;
            if (phase == INTRO) {
                big = "第 " + (holeNo + 1) + " 洞"; small = hole.name + " · 标准杆 " + hole.par; t = introT; life = 1.6f;
                if (players > 1) small = AVATAR[cur] + " " + (cur + 1) + "P 先打 · " + small;
            } else if (phase == SINK && animT > 0.3f) {
                big = celebrate; small = shots + " 杆进洞"; t = animT - 0.3f; life = shots == 1 ? 2.5f : 1.6f;
            } else if (phase == GIVEUP) {
                big = "差一点点！"; small = "这洞先到这里，下一洞加油"; t = animT; life = 1.6f;
            }
            if (big == null) return;
            float k = easeOutBack(clamp01(t / 0.35f));
            float a = t > life - 0.3f ? clamp01((life - t) / 0.3f) : 1;
            float y = 430 - 30 * easeOutCubic(clamp01(t / life));
            boolean hioNow = phase == SINK && shots == 1;
            c.save();
            c.scale(k, k, ui.X(W / 2), ui.Y(y));
            float size = hioNow ? 120 : 92;
            int col = hioNow ? Color.rgb(255, 213, 79) : Color.WHITE;
            if (hioNow) {   // 一杆进洞：字在金色和白色之间闪
                float f = 0.5f + 0.5f * (float) Math.sin(time * 12);
                col = Color.rgb(255, (int) (213 + 42 * f), (int) (79 + 176 * f));
            }
            int ai = (int) (255 * a), olc = (Toon.OUTLINE & 0x00FFFFFF) | (ai << 24);
            ui.label(c, big, W / 2, y, size, (col & 0x00FFFFFF) | (ai << 24), olc, Paint.Align.CENTER);
            ui.label(c, small, W / 2, y + 66, 40, Color.argb(ai, 255, 241, 118), olc, Paint.Align.CENTER);
            c.restore();
        }

        // ------------------------------------------------------------ 卡片

        private static final int INK = 0xFF6D5A63;

        private void drawCard(Canvas c) {
            boolean wide = state == SCORE || state == OVER;
            int accent = state == PAUSE ? 0xFFFFB300 : state == TURN ? PCOL[cur] : 0xFF43A047;
            float cw = wide ? 1420 : 1000, ch = wide ? 700 : 600;
            ui.beginCard(c, cardT, cw, ch, accent);
            float top = H / 2 - ch / 2;
            float pk = 1 + 0.08f * (float) Math.sin(pickPulse * Math.PI);
            String hint;
            String hm = "▲ 音乐 " + (musicOn ? "开" : "关"), hs = "▼ 音效 " + (soundOn ? "开" : "关");
            switch (state) {
                case TITLE: {
                    ui.title(c, "迷你高尔夫", W / 2, top + 100, 80, 0xFF2E7D32);
                    ui.center(c, "把小球推进洞里，杆数越少越好", W / 2, top + 165, 34, 0xFFFF8F00);
                    // 选人数：◀ 2 人 ▶ + 小动物们
                    c.save();
                    c.scale(pk, pk, ui.X(W / 2), ui.Y(top + 225));
                    ui.title(c, "◀  " + players + " 人  ▶", W / 2, top + 242, 52, INK);
                    c.restore();
                    for (int i = 0; i < players; i++) {
                        float px = W / 2 + (i - (players - 1) / 2f) * 150;
                        pets[i].draw(c, ui.X(px), ui.Y(top + 400), 130 * s);
                    }
                    ui.center(c, players > 1 ? "大家轮流打，打完一个人就把遥控器传给下一个" : "一个人慢慢打，也可以叫上家人一起", W / 2, top + 445, 28, INK);
                    hint = "按 OK 选球场";
                    break;
                }
                case PICK: {
                    ui.title(c, "选球场", W / 2, top + 100, 80, 0xFF2E7D32);
                    boolean open = courseOpen(course);
                    c.save();
                    c.scale(pk, pk, ui.X(W / 2), ui.Y(top + 180));
                    ui.title(c, "◀  " + (open ? "" : "🔒 ") + COURSE_NAME[course] + "  ▶", W / 2, top + 200, 56, open ? INK : 0xFFB0A4AA);
                    c.restore();
                    if (open) {
                        int st = stars(course);
                        for (int i = 0; i < 3; i++) ui.star(c, W / 2 + (i - 1) * 100, top + 285, 38, i < st, 0);
                        int b = prefs.getInt(bestKey(course), 0);
                        ui.center(c, "标准杆 " + parTotalOf(course) + (b > 0 ? " · 最好成绩 " + b + " 杆" : " · 还没打过"), W / 2, top + 370, 30, INK);
                    } else {
                        ui.center(c, course == 1 ? "打完「前 9 洞」就能解锁" : "打完「后 9 洞」就能解锁", W / 2, top + 290, 30, INK);
                    }
                    if (hio > 0) ui.center(c, "一共打出 " + hio + " 次一杆进洞 ⛳", W / 2, top + 420, 30, 0xFFFFA000);
                    hint = open ? "按 OK 开始" : "先玩前面的球场吧";
                    break;
                }
                case TURN: {
                    pets[cur].draw(c, ui.X(W / 2), ui.Y(top + 280), 190 * s);
                    ui.title(c, "轮到 " + (cur + 1) + "P 啦！", W / 2, top + 355, 72, Toon.dark(PCOL[cur], 0.85f));
                    ui.center(c, "把遥控器交给 " + AVATAR[cur] + " 吧", W / 2, top + 420, 36, INK);
                    hint = "按 OK 开始打";
                    break;
                }
                case SCORE:
                case OVER: {
                    if (state == OVER) {
                        int win = 0;
                        for (int p = 1; p < players; p++) if (total(p) < total(win)) win = p;
                        pets[win].draw(c, ui.X(W / 2 - 520), ui.Y(top + 170), 140 * s);
                        if (players > 1) pets[(win + 1) % players].draw(c, ui.X(W / 2 + 520), ui.Y(top + 170), 120 * s);
                        ui.title(c, players > 1 ? AVATAR[win] + " " + (win + 1) + "P 获胜！" : "打完啦，真棒！", W / 2, top + 100, 72, 0xFFFFA000);
                        ui.center(c, players > 1 ? "大家都很棒！" + (newRecord ? " · 新纪录！" : "") : total(0) + " 杆" + (newRecord ? " · 新纪录！" : ""), W / 2, top + 155, 38, 0xFF43A047);
                        hint = "按 OK 回到开始";
                    } else {
                        ui.title(c, "记分卡", W / 2, top + 100, 72, 0xFF2E7D32);
                        ui.center(c, "第 " + (holeNo + 1) + " 洞打完了", W / 2, top + 155, 38, 0xFFFF8F00);
                        hint = holeNo + 1 < COURSE_LEN[course] ? "按 OK 去下一洞" : "按 OK 看成绩";
                    }
                    // 表格用虚拟坐标画：在卡片的变换里再套一层 X()/Y()
                    c.save();
                    c.translate(ox0, oy0);
                    c.scale(s, s);
                    drawScorecard(c, W / 2, top + 190, cw - 80);
                    c.restore();
                    break;
                }
                case PAUSE: {
                    ui.title(c, "暂停", W / 2, top + 130, 80, Toon.dark(accent, 0.8f));
                    ui.center(c, COURSE_NAME[course] + " · 第 " + (holeNo + 1) + " 洞", W / 2, top + 205, 38, INK);
                    hint = "按 OK 继续";
                    break;
                }
                default: hint = "";
            }
            float hk = 1 + 0.04f * (float) Math.sin(time * 4);
            float by = top + ch - (wide ? 100 : 120);
            c.save();
            c.scale(hk, hk, ui.X(W / 2), ui.Y(by));
            ui.button(c, W / 2, by, 400, wide ? 64 : 76, hint, accent, 1);
            c.restore();
            if (state == PAUSE) ui.hints(c, top + ch - 38, "◀ 重新开始这一场", hm, hs, "再按 返回 退出");
            else ui.hints(c, top + ch - 38, hm, hs);
            ui.endCard(c);
        }

        private int parTotalOf(int c) {
            int t = 0;
            for (int i = 0; i < COURSE_LEN[c]; i++) t += holes[COURSE_FROM[c] + i].par;
            return t;
        }


        /** 记分卡表格：每洞的标准杆、每个人的杆数、总杆和比标准杆多几杆。 */
        private void drawScorecard(Canvas c, float cx, float top, float width) {
            int n = COURSE_LEN[course];
            float nameW = 150, totW = 170;
            float cell = (width - nameW - totW) / n;
            float x0 = cx - width / 2, rowH = 58;
            float size = n > 9 ? 26 : 32;
            // 表头
            text.setTextSize(size);
            for (int r = 0; r < players + 2; r++) {
                float y = top + r * rowH;
                paint.setColor(r % 2 == 0 ? Color.argb(26, 59, 42, 47) : Color.argb(12, 59, 42, 47));
                rect.set(x0, y, x0 + width, y + rowH - 4);
                c.drawRoundRect(rect, 12, 12, paint);
                String name = r == 0 ? "洞" : r == 1 ? "标准杆" : AVATAR[r - 2] + " " + (r - 1) + "P";
                text.setColor(r >= 2 ? Toon.dark(PCOL[r - 2], 0.85f) : INK);
                c.drawText(name, x0 + nameW / 2, y + rowH * 0.62f, text);
                int sum = 0, parSum = 0;
                for (int i = 0; i < n; i++) {
                    Course.Hole hh = holes[COURSE_FROM[course] + i];
                    float x = x0 + nameW + cell * (i + 0.5f);
                    String v;
                    int col = INK;
                    boolean played = i < holeNo || (i == holeNo && (state == SCORE || state == OVER));
                    if (r == 0) { v = String.valueOf(i + 1); col = 0xFF9E8E95; }
                    else if (r == 1) { v = String.valueOf(hh.par); col = 0xFF43A047; }
                    else {
                        int st = strokes[r - 2][i];
                        if (played) {
                            v = String.valueOf(st); sum += st; parSum += hh.par;
                            col = st == 1 ? 0xFFFFA000 : st < hh.par ? 0xFF43A047 : st == hh.par ? INK : 0xFFFB8C00;
                            if (st == 1) {   // 一杆进洞的格子画个金圈
                                paint.setColor(Color.argb(90, 255, 213, 79));
                                c.drawCircle(x, y + rowH * 0.45f, Math.min(cell, rowH) * 0.42f, paint);
                            }
                        } else v = "·";
                    }
                    if (i == holeNo && state == SCORE) {
                        paint.setColor(Color.argb(50, 255, 202, 40));
                        rect.set(x - cell / 2, top, x + cell / 2, top + (players + 2) * rowH - 4);
                        if (r == 0) c.drawRoundRect(rect, 10, 10, paint);
                    }
                    text.setColor(col);
                    c.drawText(v, x, y + rowH * 0.62f, text);
                }
                String tot;
                if (r == 0) tot = "总杆";
                else if (r == 1) tot = String.valueOf(parTotal());
                else {
                    int d = sum - parSum;
                    tot = sum + (parSum == 0 ? "" : d == 0 ? " (±0)" : d > 0 ? " (+" + d + ")" : " (" + d + ")");
                }
                text.setColor(INK);
                c.drawText(tot, x0 + width - totW / 2, y + rowH * 0.62f, text);
            }
        }
    }
}
