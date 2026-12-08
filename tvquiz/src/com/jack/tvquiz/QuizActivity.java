package com.jack.tvquiz;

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
 * 抢答小擂台：两个小朋友站在擂台两边，各有一盏抢答灯（1P 蓝、2P 红）。
 * 屏幕中间出题（看图识字、10 以内加减、英语单词、颜色形状），下面 3 个大选项（宝宝模式 2 个）。
 * 题目出来后谁先按 OK（1P 遥控器）/ A（2P 手柄）谁的灯亮、拿到答题权，再用 ◀ ▶ 选答案、OK / A 确定。
 * 答对得一颗星，答错不扣分，答题权让给对方；两个人都没答对就公布答案。10 题比星星。
 * 一个人玩：2P 换成电脑，电脑想一会儿才抢（宝宝模式想得更久），偶尔也会答错。
 * 开始卡片上 ◀ ▶ 选「一个人 / 两个人」，2P 按 A 直接两个人开始。返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：两个选项、算术只到 5、答题时间更长、电脑更慢更常答错。
 */
public class QuizActivity extends Activity {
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

    // ---- 手柄十字键 / 左摇杆 → 方向（算作手柄输入，也就是 2P）----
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
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0, true);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final int SHOW = 0, BUZZ = 1, ANSWER = 2, PASS = 3, REVEAL = 4;
        private static final int ROUNDS = 10;
        private static final int BLUE = 0xFF42A5F5, RED = 0xFFEF5350, INK = 0xFF3B2A2F;
        private static final float[] PX = {215, 1385};
        private static final float DESK_T = 650, OPT_Y = 700, OPT_H = 170;

        private final Ui ui = new Ui();
        private final Toon[] kids = {new Toon(), new Toon()};
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ol = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;
        private float s = 1, ox, oy;

        // 宝宝模式：两个选项、算术到 5、答题时间长、电脑更慢
        private final boolean baby = KidCare.baby();
        private final Bank bank = new Bank(random, baby);
        private final float answerMax = baby ? 20 : 12;

        private int state = TITLE, phase, modeSel, qIndex, owner = -1, passTo, cursor, revealWho = -1, lastTick;
        private boolean two;          // 两个人（否则 2P 是电脑）
        private ArrayList<Bank.Q> questions = new ArrayList<>();
        private Bank.Q q;
        private final boolean[] tried = new boolean[2];
        private boolean[] struck = new boolean[3];
        private final float[] optShake = new float[3];
        private final int[] score = new int[2];
        private final float[] shown = new float[2], pulse = new float[2], lampK = new float[2], lampPop = new float[2];
        private final float[] happyT = new float[2], hmmT = new float[2], cheerT = new float[2];
        private float time, cardT, phaseT, boardT, answerT, curX, curPop, modeK, cpuT, cpuMoveT, idleT;
        private int cpuTarget;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("quiz", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            modeSel = prefs.getInt("mode", 1);
            modeK = modeSel;
            two = modeSel == 1;
            emoji.setTextAlign(Paint.Align.CENTER);
            ol.setColor(Toon.OUTLINE);
            ol.setStyle(Paint.Style.FILL_AND_STROKE);
            ol.setStrokeJoin(Paint.Join.ROUND);
            // 1P：蓝衣服、蓝鸭舌帽的短发男孩；2P：红衣服、红裙子、黄发圈高马尾的女孩
            Toon a = kids[0];
            a.shirt = BLUE; a.pants = 0xFF283593; a.shoes = 0xFFFFFFFF; a.hat = Toon.HAT_CAP; a.hatColor = 0xFF1565C0;
            a.hairStyle = Toon.HAIR_SHORT; a.hair = 0xFF5D4037;
            Toon b = kids[1];
            b.shirt = RED; b.skirt = true; b.pants = 0xFFC62828; b.shoes = 0xFFC62828; b.hairStyle = Toon.HAIR_PONY;
            b.hair = 0xFF3E2723; b.tieColor = 0xFFFFEB3B;
            b.glasses = !two;
            for (int i = 0; i < 2; i++) {
                kids[i].lookFront = true; kids[i].face = i == 0 ? 1 : -1; kids[i].rebuild(); kids[i].snapFace();
            }
            setFocusable(true);
        }

        private String nameOf(int p) { return p == 0 ? "1P" : two ? "2P" : "电脑"; }
        private int colOf(int p) { return p == 0 ? BLUE : RED; }
        private boolean cpu(int p) { return p == 1 && !two; }
        private int nOpts() { return q == null ? 3 : q.opts.length; }

        // ------------------------------------------------------------ 流程

        /** 换人数：2P 是小朋友还是电脑（电脑戴一副圆眼镜，一看就知道）。 */
        private void applyMode(boolean twoPlayers) {
            two = twoPlayers;
            modeSel = two ? 1 : 0;
            if (kids[1].glasses == two) { kids[1].glasses = !two; kids[1].rebuild(); }
        }

        private void startMatch(boolean twoPlayers) {
            applyMode(twoPlayers);
            prefs.edit().putInt("mode", modeSel).apply();
            score[0] = score[1] = 0; shown[0] = shown[1] = 0;
            questions = bank.match(ROUNDS);
            qIndex = -1;
            ui.fx.clear();
            state = PLAY; cardT = 0;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            nextQuestion();
        }

        private void nextQuestion() {
            qIndex++;
            if (qIndex >= ROUNDS) { finishMatch(); return; }
            q = questions.get(qIndex);
            struck = new boolean[q.opts.length];
            for (int i = 0; i < 3; i++) optShake[i] = 0;
            tried[0] = tried[1] = false;
            owner = -1; revealWho = -1;
            phase = SHOW; phaseT = 0; boardT = 0; idleT = 0;
            cpuT = baby ? 4.5f + random.nextFloat() * 3.5f : 2.2f + random.nextFloat() * 2.3f;
            sound(Sfx.QUESTION);
        }

        private void buzz(int p) {
            if (phase != BUZZ || tried[p]) return;
            owner = p;
            lampPop[p] = 1;
            kids[p].jump(1);
            happyT[p] = 0; hmmT[p] = 0;
            sound(p == 0 ? Sfx.BUZZ1 : Sfx.BUZZ2);
            ui.fx.text(PX[p], 420, nameOf(p) + " 抢到啦！", colOf(p), 46);
            ui.fx.burst(PX[p], 735, Toon.light(colOf(p), 0.4f), 10);
            beginAnswer(p);
        }

        private void beginAnswer(int p) {
            owner = p; phase = ANSWER; phaseT = 0;
            answerT = answerMax; lastTick = 99;
            cursor = -1;
            int mid = (nOpts() - 1) / 2;   // 光标先放在中间（或最近的没划掉的）
            for (int d = 0; d < nOpts() && cursor < 0; d++) {
                if (mid + d < nOpts() && !struck[mid + d]) cursor = mid + d;
                else if (mid - d >= 0 && !struck[mid - d]) cursor = mid - d;
            }
            if (cursor < 0) cursor = 0;
            curX = optX(cursor); curPop = 1;
            if (cpu(p)) {
                int left = 0;
                for (boolean b : struck) if (!b) left++;
                float acc = baby ? 0.6f : 0.78f;
                if (left <= 1 || random.nextFloat() < acc) cpuTarget = q.answer;
                else {
                    do { cpuTarget = random.nextInt(nOpts()); } while (cpuTarget == q.answer || struck[cpuTarget]);
                }
                cpuMoveT = baby ? 1.4f : 1.0f;
            }
        }

        private void moveCursor(int d) {
            int c = cursor;
            for (int i = 0; i < nOpts(); i++) {
                c += d;
                if (c < 0 || c >= nOpts()) return;
                if (!struck[c]) { cursor = c; curPop = 1; sound(Sfx.MOVE); return; }
            }
        }

        private void confirm() {
            if (phase != ANSWER || owner < 0 || struck[cursor]) return;
            int p = owner;
            if (cursor == q.answer) {
                score[p]++; pulse[p] = 1;
                happyT[p] = 2.2f; cheerT[1 - p] = 2.2f;
                kids[p].jump(1);
                ui.fx.burst(optX(cursor), OPT_Y, 0xFFFFD54F, 16);
                ui.fx.burst(PX[p], 520, 0xFFFFD54F, 12);
                ui.fx.text(PX[p], 400, "答对啦！⭐+1", colOf(p), 50);
                sound(Sfx.RIGHT);
                reveal(p);
            } else {
                wrong(p, cursor);
            }
        }

        private void wrong(int p, int opt) {
            tried[p] = true;
            if (opt >= 0) { struck[opt] = true; optShake[opt] = 1; ui.fx.text(optX(opt), OPT_Y - 110, "差一点点！", 0xFFFF8A65, 40); }
            else ui.fx.text(PX[p], 420, "时间到啦～", 0xFFFFCC80, 42);
            hmmT[p] = 1.6f;
            sound(Sfx.WRONG);
            int other = 1 - p, left = 0;
            for (boolean b : struck) if (!b) left++;
            owner = -1;
            if (!tried[other] && left > 0) { phase = PASS; phaseT = 0; passTo = other; }
            else reveal(-1);
        }

        private void reveal(int who) {
            phase = REVEAL; phaseT = 0; revealWho = who;
            if (who < 0) { sound(Sfx.CHEER); ui.fx.burst(optX(q.answer), OPT_Y, 0xFFA5D6A7, 10); }
        }

        private void finishMatch() {
            state = OVER; cardT = -0.25f; owner = -1;
            int w = score[0] > score[1] ? 0 : score[1] > score[0] ? 1 : -1;
            for (int i = 0; i < 2; i++) { happyT[i] = w < 0 || w == i ? 99 : 0; cheerT[i] = w >= 0 && w != i ? 99 : 0; }
            if (music != null) music.pause();
            sound(Sfx.WIN);
            for (int i = 0; i < 4; i++) ui.fx.burst(300 + i * 333, 200, 0, 14, Ui.Fx.CONFETTI);
        }

        private void toTitle() {
            state = TITLE; cardT = 0; owner = -1; q = null;
            for (int i = 0; i < 2; i++) { happyT[i] = hmmT[i] = cheerT[i] = 0; }
            ui.fx.clear();
            if (music != null) music.pause();
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { toTitle(); sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_BUTTON_A;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            boolean ok = isOk(k);
            boolean dirKey = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (!ok && !dirKey) return false;
            if (repeat > 0) return true;   // 单次操作：忽略按住连发
            if (state == PLAY) {
                int who = pad && two ? 1 : 0;   // 一个人玩时手柄也算 1P
                if (phase == BUZZ && ok) { buzz(who); return true; }
                if (phase == ANSWER && owner == who && !cpu(who)) {
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT) moveCursor(-1);
                    else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) moveCursor(1);
                    else if (ok) confirm();
                }
                return true;
            }
            if (ok) {
                if (state == TITLE) startMatch(pad || modeSel == 1);   // 2P 按 A：直接两个人
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == OVER && cardT > 0.4f) startMatch(two);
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
                    if (state == TITLE) { if (modeSel != 0) { applyMode(false); sound(Sfx.MOVE); } }
                    else if (state == PAUSE || (state == OVER && cardT > 0.4f)) { toTitle(); sound(Sfx.CLICK); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && modeSel != 1) { applyMode(true); sound(Sfx.MOVE); }
                    return true;
            }
            return true;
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

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.4f);
            modeK = Ui.approach(modeK, modeSel, 12, dt);
            ui.fx.update(dt);
            for (int i = 0; i < 2; i++) {
                pulse[i] = Math.max(0, pulse[i] - dt * 3);
                lampPop[i] = Math.max(0, lampPop[i] - dt * 2.5f);
                shown[i] = Ui.approach(shown[i], score[i], 10, dt);
                lampK[i] = Ui.approach(lampK[i], owner == i || (phase == REVEAL && revealWho == i && state == PLAY) ? 1 : 0, 10, dt);
                if (state != PAUSE) {
                    happyT[i] -= dt; hmmT[i] -= dt; cheerT[i] -= dt;
                }
                Toon t = kids[i];
                int pose = Toon.IDLE, mood = Toon.MOOD_AUTO;
                if (happyT[i] > 0) pose = Toon.HAPPY;
                else if (cheerT[i] > 0) pose = Toon.WAVE;
                else if (hmmT[i] > 0) { pose = Toon.IDLE; mood = Toon.HMM; }
                else if (state == PLAY && phase == ANSWER && owner == i) pose = Toon.THINK;
                else if (state == PLAY && phase == BUZZ && !tried[i]) mood = Toon.BRAVE;
                t.pose = pose; t.mood = mood;
                t.update(dt);
            }
            for (int i = 0; i < 3; i++) optShake[i] = Math.max(0, optShake[i] - dt * 2.2f);
            curPop = Math.max(0, curPop - dt * 4);
            if (q != null && cursor < nOpts()) curX = Ui.approach(curX, optX(cursor), 16, dt);
            if (state == OVER && random.nextFloat() < dt * 3) ui.fx.burst(200 + random.nextFloat() * 1200, 150, 0, 8, Ui.Fx.CONFETTI);
            if (state != PLAY) return;

            phaseT += dt; boardT += dt;
            switch (phase) {
                case SHOW:
                    if (phaseT > 1.0f) { phase = BUZZ; phaseT = 0; sound(Sfx.OPEN); }
                    break;
                case BUZZ:
                    idleT += dt;
                    if (!two && !tried[1]) { cpuT -= dt; if (cpuT <= 0) buzz(1); }
                    break;
                case ANSWER:
                    if (cpu(owner)) {
                        cpuMoveT -= dt;
                        if (cpuMoveT <= 0) {
                            if (cursor != cpuTarget) { moveCursor(cpuTarget > cursor ? 1 : -1); cpuMoveT = baby ? 0.65f : 0.45f; }
                            else confirm();
                        }
                    } else {
                        answerT -= dt;
                        int sec = (int) Math.ceil(answerT);
                        if (sec <= 3 && sec != lastTick && sec > 0) { lastTick = sec; sound(Sfx.TICK); }
                        if (answerT <= 0) wrong(owner, -1);
                    }
                    break;
                case PASS:
                    if (phaseT > 0.9f) {
                        lampPop[passTo] = 1;
                        sound(Sfx.PASS);
                        ui.fx.text(PX[passTo], 420, "轮到" + nameOf(passTo) + "！", colOf(passTo), 46);
                        beginAnswer(passTo);
                    }
                    break;
                case REVEAL:
                    if (phaseT > 2.3f) nextQuestion();
                    break;
            }
        }

        // ------------------------------------------------------------ 画面

        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private float optW() { return nOpts() == 2 ? 290 : 240; }
        private float optX(int i) {
            int n = nOpts();
            float gap = n == 2 ? 70 : 36, w = optW();
            float total = n * w + (n - 1) * gap;
            return 800 - total / 2 + w / 2 + i * (w + gap);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
            if (bgH != h) { bg = new LinearGradient(0, Y(0), 0, Y(H), 0xFF3B2B86, 0xFFB050B0, Shader.TileMode.CLAMP); bgH = h; }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawStage(c, w, h);
            for (int i = 0; i < 2; i++) drawPlayer(c, i);
            if (q != null && (state == PLAY || state == PAUSE || state == OVER)) drawBoard(c);
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY) drawCard(c);
        }

        /** 舞台：聚光灯、小彩旗、亮晶晶的背景点点、木地板。 */
        private void drawStage(Canvas c, int w, int h) {
            for (int i = 0; i < 40; i++) {   // 背景上一闪一闪的小灯
                float x = (i * 397) % 1600, y = 120 + (i * 211) % 560;
                float tw = 0.5f + 0.5f * (float) Math.sin(time * 2 + i * 1.7f);
                paint.setColor(Color.argb((int) (40 + 90 * tw), 255, 240, 200));
                c.drawCircle(X(x), Y(y), (2.5f + (i % 3)) * s, paint);
            }
            for (int i = 0; i < 3; i++) {   // 慢慢摆动的聚光灯
                float sway = (float) Math.sin(time * 0.6f + i * 2.1f) * 120;
                float top = 300 + i * 500;
                path.reset();
                path.moveTo(X(top - 20), Y(0)); path.lineTo(X(top + 20), Y(0));
                path.lineTo(X(top + sway + 170), Y(820)); path.lineTo(X(top + sway - 170), Y(820)); path.close();
                paint.setColor(Color.argb(22, 255, 255, 230));
                c.drawPath(path, paint);
            }
            // 小彩旗：蓝红相间
            path.reset();
            for (int i = 0; i < 17; i++) {
                float x0 = i * 100, sag = 22 * (float) Math.sin(Math.PI * ((i % 4) + 0.5f) / 4f);
                float y0 = 96 + sag;
                path.reset();
                path.moveTo(X(x0 + 8), Y(y0)); path.lineTo(X(x0 + 92), Y(y0)); path.lineTo(X(x0 + 50), Y(y0 + 52)); path.close();
                paint.setColor(i % 2 == 0 ? 0xCC64B5F6 : 0xCCEF9A9A);
                if (i % 4 == 1) paint.setColor(0xCCFFE082);
                c.drawPath(path, paint);
            }
            paint.setColor(0x66FFFFFF);
            paint.setStrokeWidth(3 * s);
            c.drawLine(X(0), Y(100), X(1600), Y(100), paint);
            // 地板
            paint.setColor(0xFF8D5A3B);
            c.drawRect(0, Y(812), w, h, paint);
            paint.setColor(0xFFA86F48);
            c.drawRect(0, Y(812), w, Y(826), paint);
            paint.setColor(0x33000000);
            for (int i = 0; i < 9; i++) c.drawRect(X(i * 200 - 4), Y(826), X(i * 200), h, paint);
        }

        /** 一个小朋友：头上的聚光灯、人、前面的抢答台和灯。 */
        private void drawPlayer(Canvas c, int i) {
            float px = PX[i];
            int col = colOf(i);
            float k = lampK[i];
            if (k > 0.01f) {   // 拿到答题权：自己颜色的聚光灯照下来
                path.reset();
                path.moveTo(X(px - 40), Y(0)); path.lineTo(X(px + 40), Y(0));
                path.lineTo(X(px + 170), Y(812)); path.lineTo(X(px - 170), Y(812)); path.close();
                paint.setColor((col & 0x00FFFFFF) | ((int) (70 * k) << 24));
                c.drawPath(path, paint);
            }
            Toon t = kids[i];
            t.draw(c, X(px), Y(775), 370 * s);
            // 抢答台
            float l = px - 125, r = px + 125;
            ui.panel(c, l, DESK_T, r, 860, 26, Toon.dark(col, 0.72f));
            paint.setColor(Toon.light(col, 0.25f));
            rect.set(X(l), Y(DESK_T), X(r), Y(DESK_T + 22));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            ui.label(c, i == 0 ? "1P" : (two ? "2P" : "电脑"), px, 843, 40, Color.WHITE, Toon.dark(col, 0.45f), Paint.Align.CENTER);
            drawLamp(c, i, px, 742);
        }

        private void drawLamp(Canvas c, int i, float cx, float cy) {
            int col = colOf(i);
            float k = lampK[i];
            float pop = 1 + 0.25f * (float) Math.sin(Math.PI * Ui.clamp(1 - lampPop[i])) * lampPop[i];
            float r = 44 * pop;
            if (k > 0.01f) {   // 光晕 + 慢慢转的光芒
                paint.setColor((Toon.light(col, 0.5f) & 0x00FFFFFF) | ((int) (90 * k) << 24));
                c.drawCircle(X(cx), Y(cy), (r * 1.7f + 6 * (float) Math.sin(time * 6)) * s, paint);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(8 * s);
                paint.setColor((0xFFFFF59D & 0x00FFFFFF) | ((int) (200 * k) << 24));
                for (int a = 0; a < 10; a++) {
                    double ang = time * 0.8 + a * Math.PI / 5;
                    float r0 = r * 1.35f, r1 = r * (1.75f + 0.15f * (float) Math.sin(time * 5 + a));
                    c.drawLine(X(cx + (float) Math.cos(ang) * r0), Y(cy + (float) Math.sin(ang) * r0),
                            X(cx + (float) Math.cos(ang) * r1), Y(cy + (float) Math.sin(ang) * r1), paint);
                }
            }
            c.drawCircle(X(cx), Y(cy), (r + 9) * s, ol);
            paint.setColor(0xFFCFD8DC);
            c.drawCircle(X(cx), Y(cy), (r + 6) * s, paint);
            c.drawCircle(X(cx), Y(cy), (r + 1.5f) * s, ol);
            paint.setColor(blend(Toon.dark(col, 0.42f), Toon.light(col, 0.35f), k));
            c.drawCircle(X(cx), Y(cy), r * s, paint);
            paint.setColor(Color.argb((int) (90 + 120 * k), 255, 255, 255));
            c.drawCircle(X(cx - r * 0.32f), Y(cy - r * 0.34f), r * 0.24f * s, paint);
            // 答题倒计时：灯外面一圈慢慢变短
            if (state == PLAY && phase == ANSWER && owner == i && !cpu(i)) {
                float f = Ui.clamp(answerT / answerMax);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(9 * s);
                paint.setColor(answerT < 3.5f ? 0xFFFFB74D : 0xFFFFFFFF);
                rect.set(X(cx - r - 22), Y(cy - r - 22), X(cx + r + 22), Y(cy + r + 22));
                c.drawArc(rect, -90, 360 * f, false, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void drawBoard(Canvas c) {
            float k = Ui.outBack(boardT / 0.4f), fade = Ui.outCubic(boardT / 0.25f);
            float bl = 420, bt = 128, br = 1180, bb = 530;
            c.save();
            c.scale(0.7f + 0.3f * k, 0.7f + 0.3f * k, X(800), Y(330));
            ui.panel(c, bl, bt, br, bb, 44, 0xFFFFFBF3);
            // 题号小签 + 类别
            int catCol = CAT_COL[q.cat];
            ui.panel(c, 640, bt - 26, 960, bt + 34, 30, catCol);
            ui.label(c, Bank.CAT_ICON[q.cat] + " " + Bank.CAT_NAME[q.cat], 800, bt + 17, 34, Color.WHITE, Toon.dark(catCol, 0.6f), Paint.Align.CENTER);
            ui.center(c, q.ask, 800, 222, 38, 0xFF8D7A83);
            if (q.promptKind == Bank.P_EMOJI) {
                float bob = (float) Math.sin(time * 2.4f) * 6;
                float ek = Ui.outBack((boardT - 0.1f) / 0.45f);
                emoji.setTextSize(200 * s * Math.max(0.01f, ek));
                emoji.setColor(Color.argb((int) (255 * fade), 0, 0, 0));
                Emo.text(c, q.prompt, X(800), Y(440 + bob), emoji);
            } else if (q.promptKind == Bank.P_MATH) {
                ui.label(c, q.prompt, 800, 360, 112, INK, 0, Paint.Align.CENTER);
                drawDots(c);
            } else {
                ui.label(c, q.prompt, 800, 390, 88, INK, 0, Paint.Align.CENTER);
            }
            c.restore();
            // 状态提示
            String st = statusText();
            if (st != null) {
                float sk = 1 + 0.04f * (float) Math.sin(time * 5);
                c.save();
                c.scale(sk, sk, X(800), Y(570));
                int sc = phase == ANSWER || phase == PASS ? colOf(phase == PASS ? passTo : owner) : phase == REVEAL && revealWho >= 0 ? colOf(revealWho) : 0xFFFFE082;
                ui.label(c, st, 800, 586, 40, Color.WHITE, Toon.dark(sc, 0.55f), Paint.Align.CENTER);
                c.restore();
            }
            for (int i = 0; i < nOpts(); i++) drawOption(c, i);
            if (state == PLAY && phase == ANSWER && owner >= 0) drawCursor(c);
        }

        private static final int[] CAT_COL = {0xFFFF8A65, 0xFF4DB6AC, 0xFF7986CB, 0xFFBA68C8};

        private String statusText() {
            if (state != PLAY) return null;
            switch (phase) {
                case SHOW: return "准备……";
                case BUZZ: {
                    if (two) return idleT > 10 ? "谁知道？1P 按 OK · 2P 按 A" : "抢答！1P 按 OK · 2P 按 A";
                    return tried[0] ? "看电脑的～" : "抢答！快按 OK";
                }
                case ANSWER:
                    if (cpu(owner)) return "电脑想一想……";
                    return nameOf(owner) + " 来答：◀ ▶ 选，" + (owner == 1 ? "A" : "OK") + " 确定";
                case PASS: return "轮到" + nameOf(passTo) + "啦！";
                default:
                    return revealWho >= 0 ? nameOf(revealWho) + " 答对啦！真棒！" : "答案是：" + q.answerText();
            }
        }

        /** 算一算：下面摆小圆点帮忙数（加法：蓝点 + 橙点；减法：划掉的点变淡）。 */
        private void drawDots(Canvas c) {
            int total = q.minus ? q.a : q.a + q.b;
            float gap = Math.min(56, 600f / Math.max(1, total)), x0 = 800 - (total - 1) * gap / 2;
            for (int i = 0; i < total; i++) {
                float x = x0 + i * gap + (!q.minus && i >= q.a ? 12 : 0) - (!q.minus ? 6 : 0);
                float pk = Ui.outBack((boardT - 0.3f - i * 0.05f) / 0.3f);
                if (pk <= 0) continue;
                boolean gone = q.minus && i >= q.a - q.b;
                int col = !q.minus && i >= q.a ? 0xFFFFA726 : 0xFF42A5F5;
                float r = 19 * pk;
                c.drawCircle(X(x), Y(450), (r + 3.5f) * s, ol);
                paint.setColor(gone ? 0xFFE0E0E0 : col);
                c.drawCircle(X(x), Y(450), r * s, paint);
                if (gone) {
                    paint.setColor(0xFFE57373);
                    paint.setStrokeWidth(5 * s);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    c.drawLine(X(x - 14), Y(436), X(x + 14), Y(464), paint);
                } else {
                    paint.setColor(0x88FFFFFF);
                    c.drawCircle(X(x - 6), Y(444), 5 * s, paint);
                }
            }
        }

        private void drawOption(Canvas c, int i) {
            float in = Ui.outBack((boardT - 0.35f - i * 0.09f) / 0.35f);
            if (in <= 0.01f) return;
            float cx = optX(i) + (float) Math.sin(time * 45) * 14 * optShake[i], cy = OPT_Y;
            float w = optW(), h = OPT_H;
            boolean isRight = phase == REVEAL && i == q.answer && state == PLAY;
            float sc = in;
            if (isRight) sc *= 1 + 0.1f * (float) Math.sin(Math.PI * Ui.clamp(phaseT / 0.45f)) + 0.04f * (float) Math.sin(time * 6);
            c.save();
            c.scale(sc, sc, X(cx), Y(cy));
            int fill = struck[i] ? 0xFFD7CFCB : isRight ? 0xFFC8F2C2 : 0xFFFFFFFF;
            ui.panel(c, cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, 30, fill);
            if (q.optKind == Bank.O_TEXT) {
                String t = q.opts[i];
                float size = q.cat == Bank.HANZI ? 110 : q.cat == Bank.MATH ? 104 : 64;
                ui.text.setTextSize(size * s);
                float tw = ui.text.measureText(t) / s;
                if (tw > w - 34) size *= (w - 34) / tw;
                ui.label(c, t, cx, cy + size * 0.36f, size, struck[i] ? 0xFFA59A95 : INK, 0, Paint.Align.CENTER);
            } else if (q.optKind == Bank.O_COLOR) {
                int col = Bank.colorOf(q.opts[i]);
                if (struck[i]) col = blend(col, 0xFFD7CFCB, 0.6f);
                c.drawCircle(X(cx), Y(cy), 64 * s, ol);
                paint.setColor(col);
                c.drawCircle(X(cx), Y(cy), 59 * s, paint);
                paint.setColor(0x66FFFFFF);
                c.drawCircle(X(cx - 20), Y(cy - 22), 13 * s, paint);
            } else {
                drawShape(c, Bank.shapeOf(q.opts[i]), cx, cy, 60, struck[i] ? 0xFFC9BFBA : 0xFFFFA726);
            }
            if (isRight && revealWho < 0) ui.label(c, "✔", cx + w / 2 - 28, cy - h / 2 + 40, 40, 0xFF43A047, Color.WHITE, Paint.Align.CENTER);
            c.restore();
        }

        /** 形状：深色描边 + 填色 + 上亮下暗 + 小高光。r 是大约半径（虚拟坐标）。 */
        private void drawShape(Canvas c, int kind, float cx, float cy, float r, int col) {
            path.reset();
            float x = X(cx), y = Y(cy), u = r * s;
            switch (kind) {
                case 0: path.addCircle(x, y, u, Path.Direction.CW); break;
                case 1: rect.set(x - u * 0.85f, y - u * 0.85f, x + u * 0.85f, y + u * 0.85f); path.addRect(rect, Path.Direction.CW); break;
                case 2: path.moveTo(x, y - u); path.lineTo(x + u * 1.05f, y + u * 0.8f); path.lineTo(x - u * 1.05f, y + u * 0.8f); path.close(); break;
                case 3: rect.set(x - u * 1.35f, y - u * 0.62f, x + u * 1.35f, y + u * 0.62f); path.addRect(rect, Path.Direction.CW); break;
                case 4:
                    for (int i = 0; i < 10; i++) {
                        double a = Math.PI * i / 5 - Math.PI / 2;
                        float rr = i % 2 == 0 ? u * 1.08f : u * 0.46f;
                        float px = x + (float) Math.cos(a) * rr, py = y + 4 * s + (float) Math.sin(a) * rr;
                        if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
                    }
                    path.close();
                    break;
                case 5:
                    path.moveTo(x, y + u * 0.95f);
                    path.cubicTo(x - u * 1.5f, y - u * 0.1f, x - u * 0.8f, y - u * 1.2f, x, y - u * 0.45f);
                    path.cubicTo(x + u * 0.8f, y - u * 1.2f, x + u * 1.5f, y - u * 0.1f, x, y + u * 0.95f);
                    path.close();
                    break;
                case 6: rect.set(x - u * 1.3f, y - u * 0.72f, x + u * 1.3f, y + u * 0.72f); path.addOval(rect, Path.Direction.CW); break;
                default: path.moveTo(x, y - u * 1.05f); path.lineTo(x + u * 0.8f, y); path.lineTo(x, y + u * 1.05f); path.lineTo(x - u * 0.8f, y); path.close(); break;
            }
            ol.setStrokeWidth(8 * s);
            c.drawPath(path, ol);
            paint.setColor(col);
            c.drawPath(path, paint);
            path.computeBounds(rect, true);
            paint.setShader(Toon.shading(rect.left, rect.top, rect.right, rect.bottom));
            c.drawPath(path, paint);
            paint.setShader(null);
            paint.setColor(0x77FFFFFF);
            c.drawCircle(x - u * 0.35f, y - u * 0.3f, u * 0.14f, paint);
        }

        /** 答题光标：答题人颜色的框，顶上一个小箭头和 1P / 2P，左右滑动带缓动。 */
        private void drawCursor(Canvas c) {
            int col = colOf(owner);
            float w = optW() + 30, h = OPT_H + 30, cx = curX, cy = OPT_Y;
            float k = 1 + 0.08f * (float) Math.sin(Math.PI * Ui.clamp(1 - curPop)) * curPop;
            c.save();
            c.scale(k, k, X(cx), Y(cy));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(15 * s);
            paint.setColor(Toon.OUTLINE);
            rect.set(X(cx - w / 2), Y(cy - h / 2), X(cx + w / 2), Y(cy + h / 2));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            paint.setStrokeWidth(9 * s);
            paint.setColor(col);
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
            float bob = (float) Math.sin(time * 6) * 6;
            float ty = cy + h / 2 + 8 - bob;   // 框下面一个朝上的小箭头 + 1P / 2P
            path.reset();
            path.moveTo(X(cx - 22), Y(ty + 24)); path.lineTo(X(cx + 22), Y(ty + 24)); path.lineTo(X(cx), Y(ty)); path.close();
            ol.setStrokeWidth(6 * s);
            c.drawPath(path, ol);
            paint.setColor(col);
            c.drawPath(path, paint);
            ui.label(c, nameOf(owner), cx, ty + 62, 34, Color.WHITE, Toon.dark(col, 0.5f), Paint.Align.CENTER);
        }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            ui.pill(c, 36, 18, 250, "⭐", "1P  " + Math.round(shown[0]), BLUE, pulse[0]);
            ui.pill(c, 1314, 18, 250, "⭐", (two ? "2P  " : "电脑 ") + Math.round(shown[1]), RED, pulse[1]);
            int qn = Math.min(ROUNDS, qIndex + 1);
            ui.pill(c, 640, 18, 320, "🔔", "第 " + (qn < 10 ? " " : "") + qn + " / " + ROUNDS + " 题", 0xFF7E57C2, 0);
            if (baby) ui.pill(c, 36, 96, 250, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c) {
            ui.beginCard(c, cardT * 0.4f, 980, 580, 0xFF7E57C2);
            int tc = 0xFF5E35B1;
            if (state == TITLE) {
                ui.title(c, "🔔 抢答小擂台 🔔", 800, 262, 70, tc);
                float f0 = Ui.clamp(1 - modeK), f1 = Ui.clamp(modeK);
                ui.button(c, 650, 370, 270, 92, "👤 一个人", 0xFF42A5F5, f0);
                ui.button(c, 950, 370, 270, 92, "👥 两个人", 0xFFEF5350, f1);
                ui.center(c, modeSel == 0 ? "和电脑比一比：谁先按 OK 谁来答" : "1P 遥控器、2P 手柄：谁先按谁来答", 800, 470, 32, 0xFF6D5A63);
                ui.center(c, "◀ ▶ 选答案，OK 确定 · 答对得⭐ · 10 题比一比", 800, 516, 28, 0xFF8D7A83);
                ui.hints(c, 590, "◀ ▶ 选人数", "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
                float hk = 1 + 0.04f * (float) Math.sin(time * 4);
                c.save();
                c.scale(hk, hk, X(800), Y(668));
                ui.title(c, "按 OK 开始 · 2P 按 A 一起玩", 800, 684, 40, tc);
                c.restore();
            } else if (state == PAUSE) {
                ui.title(c, "暂停", 800, 290, 76, 0xFFFFA000);
                ui.center(c, "第 " + Math.min(ROUNDS, qIndex + 1) + " 题 · 1P " + score[0] + " ⭐ · " + nameOf(1) + " " + score[1] + " ⭐", 800, 380, 38, 0xFF6D5A63);
                ui.center(c, "◀ 回到开始　　再按 返回 退出", 800, 460, 30, 0xFF8D7A83);
                ui.hints(c, 560, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
                ui.title(c, "按 OK 继续", 800, 670, 44, tc);
            } else {
                int win = score[0] > score[1] ? 0 : score[1] > score[0] ? 1 : -1;
                String title = win == 0 ? "1P 赢了！" : win == 1 ? "2P 赢了！" : "平局！一样棒！";
                int col = win < 0 ? 0xFFFF7043 : colOf(win);
                float tk = Ui.outBack(Ui.clamp((cardT - 0.1f) / 0.5f));
                c.save();
                c.scale(tk, tk, X(800), Y(262));
                ui.title(c, title, 800, 286, 80, col);
                c.restore();
                ui.label(c, "1P", 640, 360, 38, BLUE, Color.WHITE, Paint.Align.CENTER);
                ui.label(c, two ? "2P" : "电脑", 960, 360, 38, RED, Color.WHITE, Paint.Align.CENTER);
                ui.label(c, score[0] + " ⭐", 640, 440, 72, INK, 0, Paint.Align.CENTER);
                ui.label(c, score[1] + " ⭐", 960, 440, 72, INK, 0, Paint.Align.CENTER);
                ui.center(c, ":", 800, 430, 64, 0xFFB0A4A9);
                String praise = win < 0 ? "两个人一样厉害！" : !two && win == 1 ? "电脑快了一点点，1P 也超棒！" : "两个人都很棒，答对了好多题！";
                ui.center(c, praise, 800, 522, 32, 0xFF6D5A63);
                ui.hints(c, 590, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
                ui.title(c, "按 OK 再来一局　◀ 回到开始", 800, 680, 40, tc);
                // 两个小朋友在卡片两边一起庆祝
                kids[0].draw(c, X(430), Y(560), 210 * s);
                kids[1].draw(c, X(1170), Y(560), 210 * s);
            }
            ui.endCard(c);
        }

        private static int blend(int a, int b, float t) {
            t = Ui.clamp(t);
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }
    }
}
