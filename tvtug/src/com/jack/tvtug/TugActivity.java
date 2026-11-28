package com.jack.tvtug;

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
 * 拔河比赛：小熊队（左）对小猫队（右）。快快连按 OK 使劲拉；正好踩在节拍上按，力气更大（好 / 完美）。
 * 绳子中间的红绸带被拉过自己这边的白线就赢一局，三局两胜。
 * 模式：1P 对电脑（遥控器、手柄都算小熊队）；2P 对战（遥控器是小熊队，手柄是小猫队）。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：电脑拉得很温柔，眼看要赢时还会松一松手；小朋友每下力气更大，时间更长。
 */
public class TugActivity extends Activity {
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
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, BEAT = 0.5f, SPAN = 300, ROPE_Y = 585;
        private static final int TITLE = 0, COUNT = 1, PULL = 2, ROUNDEND = 3, PAUSE = 4, OVER = 5;
        private static final String[] MODES = {"1P 对 电脑", "2P 对战"};
        private static final String[] TEAM = {"小熊队", "小猫队"};
        private static final int[] TEAM_COL = {Color.rgb(239, 83, 80), Color.rgb(66, 165, 245)};

        private final Ui ui = new Ui();
        // 两队各 3 只：小熊（左）、小猫（右）；卡片上各站一只
        private final Critter[][] crew = new Critter[2][3];
        private final Critter cardBear = Critter.bear(), cardCat = Critter.cat();
        private float focus0, focus1;
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String key = baby ? "_baby" : "";
        private final float roundTime = baby ? 60 : 45;

        private int state = TITLE, pausedFrom = PULL, mode;
        private float time, cardT, stateT, beatClock, shake;
        // 绳子：pos < 0 往左（小熊队赢），pos > 0 往右
        private float pos, vel, shownPos, wobble, timeLeft;
        private final float[] force = new float[2], shownForce = new float[2], heave = new float[2], strain = new float[2];
        private final int[] wins = new int[2], taps = new int[2], perfects = new int[2];
        private final float[] winPulse = new float[2];
        private int round, roundWinner = -1, lastCount, totalWins;
        private float beatPulse, aiNext;
        private int lastBeat = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("tug", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.max(0, Math.min(1, prefs.getInt("mode", 0)));
            totalWins = prefs.getInt("wins" + key, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 2; i++) heave[i] = 9;
            for (int i = 0; i < 3; i++) {
                crew[0][i] = Critter.bear(); crew[0][i].face = 1;    // 面朝绳子中间
                crew[1][i] = Critter.cat(); crew[1][i].face = -1;
            }
            cardBear.face = 1; cardCat.face = -1;
            focus0 = mode == 0 ? 1 : 0; focus1 = 1 - focus0;
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void newGame() {
            wins[0] = wins[1] = 0; round = 0;
            ui.fx.clear();
            sound(Sfx.START);
            startRound();
        }

        private void startRound() {
            round++;
            pos = 0; vel = 0; timeLeft = roundTime; roundWinner = -1;
            for (int i = 0; i < 2; i++) { force[i] = 0; taps[i] = 0; perfects[i] = 0; strain[i] = 0; }
            state = COUNT; stateT = 0; lastCount = 4; beatClock = 0; lastBeat = -1;
            aiNext = 0.4f;
            if (musicOn && music != null) music.restart();   // 音乐和倒计时同时开始，节拍对齐
        }

        void onLeave() {
            hidden = true;
            if (state == COUNT || state == PULL || state == ROUNDEND) pause();
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void pause() {
            pausedFrom = state; state = PAUSE; cardT = 0;
            if (music != null) music.pause();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == COUNT || state == PULL || state == ROUNDEND) { pause(); sound(Sfx.CLICK); return false; }
            if (state == OVER) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            if (state == PULL || state == COUNT || state == ROUNDEND) {
                if (isOk(k)) {
                    if (repeat == 0 && state == PULL) {
                        int team = mode == 1 && pad ? 1 : 0;   // 2P：手柄是小猫队；1P：谁按都算小熊队
                        tap(team);
                    }
                    return true;
                }
                return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && cardT > 0.3f)) newGame();
                else if (state == PAUSE) {
                    state = pausedFrom; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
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
                    if (state == TITLE) {
                        mode = 1 - mode; prefs.edit().putInt("mode", mode).apply();
                        cardT = Math.min(cardT, 0.75f); sound(Sfx.CLICK);
                    } else if (state == PAUSE && k == KeyEvent.KEYCODE_DPAD_LEFT) newGame();
                    return true;
            }
            return false;
        }

        /** 一下拉绳。离最近的节拍越近，力气越大。 */
        private void tap(int team) {
            float ph = beatClock % BEAT, off = Math.min(ph, BEAT - ph);
            float mult = 1;
            float x = team == 0 ? 360 : 1240;
            if (off <= 0.075f) {
                mult = 3f; perfects[team]++;
                pop(x, 300, "完美！", 0xFFFFA000, 50);
                sparks(800, 205, 8, Color.rgb(255, 213, 79));
                sound(Sfx.PERFECT);
            } else if (off <= 0.14f) {
                mult = 1.8f;
                pop(x, 300, "好！", 0xFF43A047, 42);
                sound(Sfx.GOOD);
            } else sound(Sfx.TAP);
            if (baby && team == 0) mult *= 1.6f;
            if (baby && mode == 1) mult *= 1.3f;   // 宝宝模式两人对战：两边都更省力
            force[team] += mult;
            heave[team] = 0;
            taps[team]++;
            for (int i = 0; i < 3; i++) crew[team][i].poke();
            dust(team);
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
            updateCrew(dt);
            cardT = Math.min(1, cardT + dt / 0.4f);
            shake = Math.max(0, shake - dt);
            beatPulse = Math.max(0, beatPulse - dt * 4);
            for (int i = 0; i < 2; i++) {
                heave[i] += dt;
                winPulse[i] = Math.max(0, winPulse[i] - dt * 2.5f);
                shownForce[i] += (force[i] - shownForce[i]) * Math.min(1, dt * 10);
                strain[i] += (Math.min(1, force[i] / 4f) - strain[i]) * Math.min(1, dt * 6);
            }
            // 绳子显示位置：弹簧跟随，带一点晃
            float spring = (pos - shownPos) * 60 - wobble * 9;
            wobble += spring * dt;
            shownPos += wobble * dt;
            if (state == PAUSE || state == TITLE || state == OVER) return;

            stateT += dt;
            beatClock += dt;
            int beat = (int) (beatClock / BEAT);
            if (beat != lastBeat) { lastBeat = beat; beatPulse = 1; }

            if (state == COUNT) {
                int n = 3 - (int) stateT;
                if (n != lastCount && n >= 1) { lastCount = n; sound(Sfx.COUNT); }
                if (stateT >= 3) { state = PULL; stateT = 0; sound(Sfx.GO); pop(800, 420, "拉！", 0xFFFF7043, 120); }
                return;
            }
            if (state == ROUNDEND) {
                if (stateT > 2.6f) {
                    if (wins[0] >= 2 || wins[1] >= 2) finish();
                    else { startRound(); sound(Sfx.ROUND); }
                }
                decay(dt);
                return;
            }
            // PULL
            if (mode == 0) updateAI(dt);
            decay(dt);
            vel += (force[1] - force[0]) * 0.5f * dt;   // 两队力气差推动绳子
            vel *= (float) Math.exp(-4 * dt);
            pos += vel * dt;
            timeLeft -= dt;
            if (pos <= -1 || pos >= 1 || timeLeft <= 0) {
                int w = pos < -0.02f ? 0 : pos > 0.02f ? 1 : 0;   // 时间到还平手：算小熊队（1P）赢
                if (timeLeft <= 0 && Math.abs(pos) <= 0.02f) w = 0;
                pos = Math.max(-1, Math.min(1, pos));
                endRound(w);
            }
        }

        private void decay(float dt) {
            float k = (float) Math.exp(-3 * dt);
            force[0] *= k; force[1] *= k;
        }

        private void updateAI(float dt) {
            aiNext -= dt;
            if (aiNext > 0) return;
            float rate, onBeat;
            if (baby) {
                rate = 2.6f; onBeat = 0.2f;
                if (pos > 0.2f) rate = 1.2f;          // 电脑快赢了：松一松手
                if (pos > 0.55f) rate = 0.5f;
            } else {
                rate = 4.6f + round * 0.5f; onBeat = 0.25f + round * 0.05f;
                if (pos < -0.6f) rate += 0.8f;        // 快输了再加把劲
            }
            float wait = (1f / rate) * (0.7f + random.nextFloat() * 0.6f);
            if (random.nextFloat() < onBeat) {        // 对准下一个节拍按
                float ph = (beatClock + wait) % BEAT;
                wait += ph < BEAT / 2 ? -ph : BEAT - ph;
                wait += (random.nextFloat() - 0.5f) * 0.06f;
                if (wait < 0.05f) wait += BEAT;
            }
            tap(1);
            aiNext = wait;
        }

        private void endRound(int w) {
            roundWinner = w; wins[w]++; winPulse[w] = 1;
            state = ROUNDEND; stateT = 0;
            shake = 0.25f;
            sound(Sfx.CHEER);
            boolean last = wins[w] >= 2;
            String msg = TEAM[w] + "赢了第 " + round + " 局！";
            for (int i = 0; i < 3; i++) crew[1 - w][i].land(1);
            pop(800, 380, msg, TEAM_COL[w], 60);
            confetti(w == 0 ? 330 : 1270, 360, 40);
            if (last) sound(Sfx.WIN);
        }

        private void finish() {
            state = OVER; cardT = -0.2f;
            if (music != null) music.pause();
            if (mode == 0 && wins[0] > wins[1]) { totalWins++; prefs.edit().putInt("wins" + key, totalWins).apply(); }
            if (mode == 0 && wins[1] > wins[0]) sound(Sfx.LOSE); else sound(Sfx.WIN);
            confetti(800, 300, 80);
        }

        // ------------------------------------------------------------ 特效

        private void dust(int team) {
            float base = 800 + shownPos * SPAN + (team == 0 ? -1 : 1) * (170 + 2 * 120);
            ui.fx.burst(base + (random.nextFloat() - 0.5f) * 260, 700, Color.rgb(161, 136, 127), 3, Ui.Fx.DOT);
        }

        private void sparks(float x, float y, int n, int color) { ui.fx.burst(x, y, color, n); }

        private void confetti(float x, float y, int n) {
            ui.fx.burst(x, y, 0, n * 2 / 3, Ui.Fx.CONFETTI);
            ui.fx.burst(x, y, 0xFFFFD54F, n / 3);
        }

        private void pop(float x, float y, String str, int color, float size) { ui.fx.text(x, y, str, color, size); }

        /** 小动物的动作：使劲时迈步，赢了蹦跳，输了难过。 */
        private void updateCrew(float dt) {
            boolean end = state == ROUNDEND || state == OVER;
            int w = state == OVER ? (wins[0] >= wins[1] ? 0 : 1) : roundWinner;
            for (int team = 0; team < 2; team++) {
                for (int i = 0; i < 3; i++) {
                    Critter k = crew[team][i];
                    if (end) k.pose = team == w ? Toon.HAPPY : Toon.SAD;
                    else if (state == PULL && strain[team] > 0.15f) { k.pose = Toon.WALK; k.walkSpeed = 0.6f + strain[team] * 1.2f; }
                    else k.pose = Toon.IDLE;
                    k.update(dt);
                }
            }
            if (state == OVER) {
                int wnr = wins[0] > wins[1] ? 0 : 1;
                cardBear.pose = wnr == 0 ? Toon.HAPPY : Toon.SAD;
                cardCat.pose = wnr == 1 ? Toon.HAPPY : Toon.SAD;
            } else if (state == PAUSE) { cardBear.pose = Toon.SLEEP; cardCat.pose = Toon.SLEEP; }
            else { cardBear.pose = Toon.WAVE; cardCat.pose = Toon.WAVE; }
            cardBear.update(dt); cardCat.update(dt);
            focus0 = Ui.approach(focus0, mode == 0 ? 1 : 0, 14, dt);
            focus1 = Ui.approach(focus1, mode == 1 ? 1 : 0, 14, dt);
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }
        private Shader sky, grass;
        private int shaderH = -1;

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            float shx = shake > 0 ? (random.nextFloat() - 0.5f) * 20 * shake : 0;
            ox = (w - W * s) / 2 + shx; oy = (h - H * s) / 2;
            ui.frame(s, (w - W * s) / 2, oy, w, h);   // HUD 和卡片不跟着摇
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, Y(420), Color.rgb(100, 181, 246), Color.rgb(227, 242, 253), Shader.TileMode.CLAMP);
                grass = new LinearGradient(0, Y(420), 0, h, Color.rgb(139, 195, 74), Color.rgb(85, 139, 47), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(sky);
            c.drawRect(0, 0, w, Y(440), paint);
            paint.setShader(null);
            // 太阳和云
            paint.setColor(Color.argb(80, 255, 241, 118));
            c.drawCircle(X(1420), Y(110), 80 * s, paint);
            paint.setColor(Color.rgb(255, 238, 88));
            c.drawCircle(X(1420), Y(110), 54 * s, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 470 + time * (12 + i * 4)) % 2000) - 200, cy = 70 + i % 2 * 70;
                c.drawCircle(X(cx), Y(cy), 28 * s, paint);
                c.drawCircle(X(cx + 34), Y(cy - 14), 38 * s, paint);
                c.drawCircle(X(cx + 74), Y(cy), 28 * s, paint);
                rect.set(X(cx), Y(cy), X(cx + 74), Y(cy + 28));
                c.drawRect(rect, paint);
            }
            // 远处的观众席小旗
            for (int i = 0; i < 24; i++) {
                float fx = 30 + i * 68, fy = 400 + (float) Math.sin(time * 2 + i) * 3;
                paint.setColor(Color.rgb(121, 85, 72));
                c.drawRect(X(fx - 1.5f), Y(fy - 50), X(fx + 1.5f), Y(fy + 30), paint);
                paint.setColor(TEAM_COL[i % 2]);
                path.reset();
                path.moveTo(X(fx + 1.5f), Y(fy - 50)); path.lineTo(X(fx + 34), Y(fy - 40 + (float) Math.sin(time * 4 + i) * 4)); path.lineTo(X(fx + 1.5f), Y(fy - 28)); path.close();
                c.drawPath(path, paint);
            }
            paint.setColor(Color.WHITE);
            paint.setShader(grass);
            c.drawRect(0, Y(430), w, h, paint);
            paint.setShader(null);
            // 中间的小泥坑和三条白线
            paint.setColor(Color.rgb(141, 110, 99));
            rect.set(X(800 - 120), Y(690), X(800 + 120), Y(740));
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(X(800 - 90), Y(700), X(800 + 90), Y(732));
            c.drawOval(rect, paint);
            for (int i = -1; i <= 1; i++) {
                paint.setColor(i == 0 ? Color.argb(130, 255, 255, 255) : Color.argb(230, 255, 255, 255));
                float lx = 800 + i * SPAN;
                path.reset();
                path.moveTo(X(lx - 5), Y(470)); path.lineTo(X(lx + 5), Y(470)); path.lineTo(X(lx + 9), Y(860)); path.lineTo(X(lx - 9), Y(860)); path.close();
                c.drawPath(path, paint);
            }
            drawTeams(c);
            drawRhythm(c);
            ui.fx.draw(c);
            if (state == COUNT) drawCount(c);
            drawHud(c);
            if ((state == TITLE || state == PAUSE || state == OVER) && cardT > 0) drawCard(c);
        }

        private void drawTeams(Canvas c) {
            float rx = shownPos * SPAN;
            float lx = 800 + rx - 170 - 2 * 120 - 40, rxx = 800 + rx + 170 + 2 * 120 + 40;
            // 绳子：两端略高，中间随着晃动轻轻下垂
            float sag = 14 + wobble * 12 + (float) Math.sin(time * 6) * 2;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            path.reset();
            path.moveTo(X(lx), Y(ROPE_Y - 6));
            path.quadTo(X(800 + rx), Y(ROPE_Y + sag), X(rxx), Y(ROPE_Y - 6));
            paint.setStrokeWidth(19 * s);
            paint.setColor(Toon.OUTLINE);
            c.drawPath(path, paint);
            paint.setStrokeWidth(13 * s);
            paint.setColor(Color.rgb(141, 110, 60));
            c.drawPath(path, paint);
            paint.setStrokeWidth(4 * s);
            paint.setColor(Color.rgb(205, 170, 110));
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            // 中间的红绸带
            float mx = 800 + rx, my = ROPE_Y + sag * 0.5f;
            float flap = (float) Math.sin(time * 9) * 8;
            paint.setColor(Color.rgb(229, 57, 53));
            path.reset();
            path.moveTo(X(mx - 10), Y(my)); path.lineTo(X(mx + 10), Y(my));
            path.lineTo(X(mx + 18 + flap * 0.4f), Y(my + 64)); path.lineTo(X(mx + flap * 0.2f), Y(my + 48)); path.lineTo(X(mx - 18 + flap * 0.4f), Y(my + 64));
            path.close();
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(6 * s);
            paint.setColor(Toon.OUTLINE);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(229, 57, 53));
            c.drawPath(path, paint);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(mx), Y(my), 12 * s, paint);
            paint.setColor(Color.rgb(255, 205, 210));
            c.drawCircle(X(mx), Y(my), 9 * s, paint);
            // 两队，各 3 只
            for (int team = 0; team < 2; team++) {
                for (int i = 2; i >= 0; i--) {
                    float x = team == 0 ? 800 + rx - 170 - i * 120 : 800 + rx + 170 + i * 120;
                    drawMember(c, team, i, x, lx, rxx, sag);
                }
            }
        }

        /** 一只队员：身体往远离绳子中间的方向倒（使劲拉），两只小爪子抓在绳子上。 */
        private void drawMember(Canvas c, int team, int i, float x, float lx, float rxx, float sag) {
            Critter k = crew[team][i];
            float he = heave[team] - i * 0.05f;
            float pull = he >= 0 && he < 0.35f ? (float) Math.sin(Math.min(1, he / 0.35f) * Math.PI) * (1 - he / 0.35f * 0.4f) : 0;
            boolean end = state == ROUNDEND || state == OVER;
            float lean = end ? 0 : 5 + strain[team] * 10 + pull * 6;
            float dir = team == 0 ? -1 : 1;   // 往外倒
            float fx = X(x), fy = Y(700);
            c.save();
            c.rotate(dir * lean, fx, fy);
            k.draw(c, fx, fy, 200 * s);
            c.restore();
            if (end) return;
            // 小爪子：抓在绳子上，朝着中间那一侧
            for (int p = 0; p < 2; p++) {
                float px = x - dir * (34 + p * 26) + dir * lean * 2;
                float t = (px - lx) / (rxx - lx);
                float py = ROPE_Y - 6 + 2 * t * (1 - t) * (sag + 6);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(px), Y(py), 15 * s, paint);
                paint.setColor(k.body);
                c.drawCircle(X(px), Y(py), 11 * s, paint);
                paint.setColor(Color.argb(110, 255, 255, 255));
                c.drawCircle(X(px - 3), Y(py - 4), 4 * s, paint);
            }
        }

        private void drawRhythm(Canvas c) {
            if (state != PULL && state != COUNT) return;
            float cx = 800, cy = 205;
            float ph = (beatClock % BEAT) / BEAT;
            // 收缩的圈正好在节拍上碰到中间的圆
            float k = 1 + 1.4f * Ui.inCubic(1 - ph) + 0.0f;
            float r0 = 46;
            paint.setColor(Color.argb(110, 0, 0, 0));
            c.drawCircle(X(cx), Y(cy), (r0 + 70) * s, paint);
            float pulse = 1 + 0.18f * Ui.outCubic(beatPulse);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(cx), Y(cy), (r0 * pulse + 4) * s, paint);
            paint.setColor(Color.rgb(255, 179, 0));
            c.drawCircle(X(cx), Y(cy), r0 * pulse * s, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(X(cx), Y(cy - 3), r0 * pulse * 0.9f * s, paint);
            paint.setColor(Color.argb(140, 255, 255, 255));
            c.drawCircle(X(cx - 16), Y(cy - 20), 8 * pulse * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7 * s);
            paint.setColor(Color.argb((int) (90 + 160 * ph), 255, 255, 255));
            c.drawCircle(X(cx), Y(cy), r0 * k * s, paint);
            paint.setStyle(Paint.Style.FILL);
            text.setTextSize(34 * s * pulse);
            text.setColor(Color.rgb(93, 64, 55));
            c.drawText("OK", X(cx), Y(cy) + 12 * s * pulse, text);
            // 两边的力气条
            for (int team = 0; team < 2; team++) {
                float f = Math.min(1, shownForce[team] / 8f);
                float bx = team == 0 ? 600 : 1000, bw = 150;
                paint.setColor(Color.argb(110, 0, 0, 0));
                rect.set(X(bx - bw / 2), Y(cy - 12), X(bx + bw / 2), Y(cy + 12));
                c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                paint.setColor(TEAM_COL[team]);
                if (team == 0) rect.set(X(bx + bw / 2 - bw * f), Y(cy - 12), X(bx + bw / 2), Y(cy + 12));
                else rect.set(X(bx - bw / 2), Y(cy - 12), X(bx - bw / 2 + bw * f), Y(cy + 12));
                if (f > 0.02f) c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            }
        }

        private void drawCount(Canvas c) {
            int n = 3 - (int) stateT;
            if (n < 1) return;
            float t = stateT % 1f;
            float k = Ui.outBack(Math.min(1, t / 0.35f)) * (t > 0.7f ? 1 - Ui.inCubic((t - 0.7f) / 0.3f) : 1);
            c.save();
            c.scale(k, k, X(800), Y(430));
            ui.label(c, String.valueOf(n), 800, 500, 200, 0xFFFF7043, Color.WHITE, Paint.Align.CENTER);
            c.restore();
            ui.label(c, "第 " + round + " 局 · 跟着节拍按 OK 力气更大！", 800, 320, 42, Color.WHITE, Ui.INK, Paint.Align.CENTER);
        }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            for (int team = 0; team < 2; team++) {
                String who = team == 0 ? "1P " : (mode == 0 ? "电脑 " : "2P ");
                String str = who + (wins[team] >= 1 ? "●" : "○") + (wins[team] >= 2 ? "●" : "○");
                ui.pill(c, team == 0 ? 40 : 1300, 26, 260, team == 0 ? "🐻" : "🐱", str, TEAM_COL[team], winPulse[team]);
            }
            String rs = "第 " + Math.max(1, round) + " 局 · " + (int) Math.ceil(Math.max(0, timeLeft)) + " 秒";
            ui.pill(c, 620, 26, 360, "⏰", rs, timeLeft < 10 && state == PULL ? 0xFFFF5C8A : 0xFF66BB6A, 0);
            if (baby) ui.pill(c, 40, 106, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c) {
            int accent = state == PAUSE ? 0xFF42A5F5 : 0xFFFF9F43;
            boolean cpuWon = false;
            if (state == OVER) cpuWon = mode == 0 && wins[1] > wins[0];
            if (cpuWon) accent = 0xFF9575CD;
            ui.beginCard(c, Math.max(0, cardT) * 0.38f, 920, 560, accent);
            cardBear.draw(c, X0(440), Y0(370), 150 * s);
            cardCat.draw(c, X0(1160), Y0(370), 150 * s);
            String toggles0 = "▲ 音乐：" + (musicOn ? "开" : "关"), toggles1 = "▼ 音效：" + (soundOn ? "开" : "关");
            if (state == TITLE) {
                ui.title(c, "拔河比赛", 800, 275, 80, 0xFFFF7043);
                ui.button(c, 680, 380, 220, 76, MODES[0], 0xFFEF5350, focus0);
                ui.button(c, 920, 380, 220, 76, MODES[1], 0xFF42A5F5, focus1);
                ui.center(c, "快快连按 OK 拉绳子，踩着节拍按力气更大", 800, 470, 28, 0xFF8D6E63);
                ui.center(c, mode == 0 ? "红绸带拉过自己的白线就赢，三局两胜" + (totalWins > 0 ? " · 赢过 " + totalWins + " 次" : "")
                        : "遥控器是小熊队，手柄是小猫队", 800, 512, 28, 0xFF8D6E63);
                ui.hints(c, 650, "◀ ▶ 选模式", "OK 开始", toggles0, toggles1);
            } else if (state == PAUSE) {
                ui.title(c, "暂停", 800, 280, 80, 0xFF42A5F5);
                ui.center(c, TEAM[0] + " " + wins[0] + " : " + wins[1] + " " + TEAM[1], 800, 370, 44, 0xFFFF7043);
                ui.button(c, 800, 480, 260, 84, "OK 继续", 0xFF4CAF50, 1);
                ui.hints(c, 650, "◀ 重新开始", "返回 退出", toggles0, toggles1);
            } else {
                int wnr = wins[0] > wins[1] ? 0 : 1;
                String title = cpuWon ? "小猫队赢啦" : (mode == 1 ? (wnr == 0 ? "1P " : "2P ") : "") + TEAM[wnr] + "赢啦！";
                ui.title(c, title, 800, 275, 70, cpuWon ? 0xFF7E57C2 : 0xFFFF7043);
                ui.label(c, wins[0] + " : " + wins[1], 800, 375, 60, 0xFFFFA000, Ui.INK, Paint.Align.CENTER);
                ui.center(c, cpuWon ? "差一点点！真棒，按 OK 再来一次吧！" : "完美节拍 " + perfects[0] + " 次" + (mode == 1 ? " : " + perfects[1] + " 次" : "") + " · 好厉害！", 800, 445, 28, 0xFF8D6E63);
                ui.button(c, 800, 540, 300, 84, "OK 再玩一次", 0xFF4CAF50, 1);
                ui.hints(c, 655, "返回 换模式", toggles0, toggles1);
            }
            ui.endCard(c);
        }

        private float X0(float x) { return ui.X(x); }
        private float Y0(float y) { return ui.Y(y); }
    }
}
