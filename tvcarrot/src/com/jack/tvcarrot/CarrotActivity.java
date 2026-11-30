package com.jack.tvcarrot;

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
 * 拔萝卜比赛：菜园里两个大萝卜，1P 小兔（蓝）和 2P 小熊（红）各拉一个。
 * 倒数「3、2、1、拔！」后狂按 OK（2P 按手柄 A），每按一下萝卜往上冒一点，按得越快冒得越多；
 * 萝卜偶尔「卡住」变红、头上出现 ✋：停手一小会儿才松开，卡住时按会往回滑一点。
 * 谁先把萝卜整个拔出来谁赢这一局（萝卜飞起来、角色摔个屁股墩笑），三局两胜。
 * 玩法：一个人（和电脑小熊比）/ 两个人 / 一起拔（两人合力拔一个超大萝卜，限时过关）。
 * 1P = 遥控器 / 键盘 / 第一台手机；2P = 实体手柄 / 第二台手机。返回 / 手柄 B 暂停。
 * 宝宝模式（KidCare.baby()）：电脑更慢、萝卜更好拔、只卡一次、停一下就松开，合作限时更长，记录单独存。
 */
public class CarrotActivity extends Activity {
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
        if (game.keyDown(keyCode, event.getRepeatCount(), fromPad(event))) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        return true;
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
        private static final float W = 1600, H = 900, GROUND = 640, LEN = 300, KID_H = 250;
        private static final int TITLE = 0, COUNT = 1, PLAY = 2, ROUND_END = 3, PAUSE = 4, OVER = 5, CO_END = 6;
        private static final int SOLO = 0, DUO = 1, COOP = 2;
        private static final String[] MODES = {"一个人 · 和电脑小熊比", "两个人 · 比一比谁快", "一起拔 · 合力拔大萝卜"};
        private static final int BLUE = 0xFF42A5F5, RED = 0xFFEF5350, BLUE_D = 0xFF1E88E5, RED_D = 0xFFE53935;
        private static final int COOP_LEVELS = 8;

        /** 一个萝卜坑：萝卜进度、叶子抖动、卡住闪红、拔出来后的飞行。 */
        static final class Plot {
            final Race.Puller u = new Race.Puller();
            float cx, k = 1, shown, leafA, leafV, flash, shakeT = 9, flyT = -1, landX, slipT = 9, freeT = 9;
            int dir;   // 拉的人在萝卜哪边：-1 左边，1 右边
        }

        /** 拉萝卜的小动物。 */
        static final class Kid {
            Critter look;
            float baseX, x, lean, effort, sitT = -1, laughT;
            int face, wins, id;
            Plot plot;
        }

        private final Ui ui = new Ui();
        private final Plot[] plots = {new Plot(), new Plot()};
        private final Plot big = new Plot();
        private final Kid[] kids = {new Kid(), new Kid()};
        private final Critter cardA, cardB;   // 卡片上的小兔和小熊（单独一份，不打乱场上的转身动画）
        private final Race.Bot bot = new Race.Bot();
        private final Race race;
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Path carrotPath = new Path(), leafPath = new Path();
        private final Shader carrotShade, leafShade;
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String bestSuffix = baby ? "_baby" : "";
        private int vsPresses() { return Math.max(8, Math.round((baby ? 20 : 26) * tVsPresses())); }

        /** 调参面板：家长可调的参数（都在原有数值上乘倍数 / 加减，宝宝模式照样生效）。 */
        private static float tBotSpeed() { return Tune.f("bot_speed", "电脑小熊速度", 1f, 0.5f, 1.5f, 0.1f); }
        private static float tVsPresses() { return Tune.f("vs_presses", "比赛萝卜要按几下", 1f, 0.5f, 1.5f, 0.1f); }
        private static float tCoopPresses() { return Tune.f("coop_presses", "大萝卜要按几下", 1f, 0.5f, 1.5f, 0.1f); }
        private static int tCoopTime() { return Math.round(Tune.f("coop_time", "合作多给时间（秒）", 0f, -10f, 30f, 5f)); }
        private static void tuneAll() { tBotSpeed(); tVsPresses(); tCoopPresses(); tCoopTime(); }

        private int state = TITLE, pausedFrom, mode, round, roundWinner, matchWinner, coopLv = 1, coopBest;
        private float time, cardT, countT, endT, coopTime, coopLimit, coopUsed, s = 1, ox, oy, titleSel = 1;
        private boolean coopOk, newBest;
        private Shader sky;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            race = new Race(baby, System.nanoTime());
            prefs = context.getSharedPreferences("carrot", Context.MODE_PRIVATE);
            tuneAll();   // 面板一打开就列全
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            mode = Math.max(0, Math.min(2, prefs.getInt("mode", SOLO)));
            coopBest = prefs.getInt("coop_best" + bestSuffix, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);

            // 1P 小兔：淡蓝色；2P 小熊：红棕色
            Critter b = Critter.bunny();
            b.body = 0xFFBFE3FF; b.belly = 0xFFF2FAFF; b.inner = 0xFFFFB6C8; b.rebuild();
            Critter r = Critter.bear();
            r.body = 0xFFE0735A; r.belly = 0xFFFFE0C2; r.inner = 0xFFFFC7A8; r.rebuild();
            kids[0].look = b; kids[1].look = r;
            cardA = Critter.bunny(); cardA.body = b.body; cardA.belly = b.belly; cardA.rebuild();
            cardB = Critter.bear(); cardB.body = r.body; cardB.belly = r.belly; cardB.inner = r.inner; cardB.rebuild();
            cardA.view = cardB.view = Critter.VIEW_FRONT; cardA.face = 1; cardB.face = -1;
            kids[0].id = 0; kids[1].id = 1;

            // 萝卜（局部坐标：顶在 y=0，尖在 y=LEN，宽 130）
            carrotPath.moveTo(-64, 18);
            carrotPath.cubicTo(-62, 110, -26, 236, 0, LEN);
            carrotPath.cubicTo(26, 236, 62, 110, 64, 18);
            carrotPath.cubicTo(52, -10, -52, -10, -64, 18);
            carrotPath.close();
            carrotShade = new LinearGradient(-64, 0, 64, 0, new int[]{0xFFFFB067, 0xFFFF8A2A, 0xFFE8641A}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP);
            leafPath.moveTo(0, 0);
            leafPath.cubicTo(-30, -26, -28, -92, 0, -118);
            leafPath.cubicTo(28, -92, 30, -26, 0, 0);
            leafPath.close();
            leafShade = new LinearGradient(-26, 0, 26, 0, 0xFF81C784, 0xFF43A047, Shader.TileMode.CLAMP);
            setupScene();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 布局 / 回合

        private void setupScene() {
            if (mode == COOP) {
                big.cx = 800; big.k = 1.2f + 0.04f * Math.min(coopLv, 8); big.dir = 0;
                kids[0].baseX = 800 - 120 * big.k - 150; kids[0].face = 1; kids[0].plot = big;
                kids[1].baseX = 800 + 120 * big.k + 150; kids[1].face = -1; kids[1].plot = big;
                race.resetCoop(big.u, coopTarget(), coopLv);
                resetPlot(big);
            } else {
                plots[0].cx = 560; plots[0].dir = -1; plots[0].k = 1;
                plots[1].cx = 1040; plots[1].dir = 1; plots[1].k = 1;
                kids[0].baseX = 310; kids[0].face = 1; kids[0].plot = plots[0];
                kids[1].baseX = 1290; kids[1].face = -1; kids[1].plot = plots[1];
                for (Plot p : plots) { race.resetVs(p.u, vsPresses()); resetPlot(p); }
                race.resetBot(bot);
            }
            for (Kid k : kids) {
                k.x = k.baseX; k.lean = 0; k.effort = 0; k.sitT = -1; k.laughT = 0;
                k.look.pose = Toon.IDLE; k.look.mood = Toon.MOOD_AUTO; k.look.view = Critter.VIEW_SIDE; k.look.face = k.face;
            }
            ui.fx.clear();
        }

        private void resetPlot(Plot p) {
            p.shown = 0; p.leafA = 0; p.leafV = 0; p.flash = 0; p.shakeT = 9; p.flyT = -1; p.slipT = 9; p.freeT = 9;
        }

        private int coopTarget() { return Math.max(10, Math.round((baby ? 34 + 8 * (coopLv - 1) : 50 + 12 * (coopLv - 1)) * tCoopPresses())); }

        private void startMatch() {
            for (Kid k : kids) k.wins = 0;
            round = 0;
            prefs.edit().putInt("mode", mode).apply();
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
            sound(Sfx.START);
            startRound();
        }

        private void startRound() {
            round++;
            setupScene();
            tuneAll();
            if (mode == COOP) { coopLimit = (baby ? 30 : 20) + tCoopTime(); coopTime = coopLimit; }
            state = COUNT; countT = 0; cardT = 0;
        }

        private void toTitle() {
            state = TITLE; cardT = 0;
            setupScene();
            if (music != null) music.pause();
        }

        void onLeave() {
            hidden = true;
            pause();
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void pause() {
            if (state == COUNT || state == PLAY || state == ROUND_END) {
                pausedFrom = state; state = PAUSE; cardT = 0;
                if (music != null) music.pause();
            }
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == COUNT || state == PLAY || state == ROUND_END) { pause(); sound(Sfx.CLICK); return false; }
            if (state == OVER || state == CO_END) { toTitle(); sound(Sfx.CLICK); return false; }
            return true;   // 开始卡片、暂停卡片上再按返回：退出
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_BUTTON_X
                    || k == KeyEvent.KEYCODE_BUTTON_Y || k == KeyEvent.KEYCODE_BUTTON_R1 || k == KeyEvent.KEYCODE_BUTTON_L1;
        }

        boolean keyDown(int k, int repeat, boolean pad) {
            boolean ok = isOk(k);
            boolean dirKey = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (!ok && !dirKey) return false;
            if (repeat > 0) return true;   // 按住不算，要一下一下按
            int who = pad ? 1 : 0;
            if (state == PLAY) {
                if (ok) pull(who);
                return true;
            }
            if (state == COUNT || state == ROUND_END) return true;
            if (ok) {
                if (state == TITLE) {
                    if (pad && mode == SOLO) { mode = DUO; sound(Sfx.MOVE); }   // 2P 按 A：直接变成两个人
                    startMatch();
                } else if (state == PAUSE) {
                    state = pausedFrom; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == OVER && cardT > 1.5f) startMatch();
                else if (state == CO_END && cardT > 1.5f) {
                    if (coopOk) coopLv = coopLv >= COOP_LEVELS ? 1 : coopLv + 1;
                    round = 0;
                    if (musicOn && music != null) music.restart();
                    sound(Sfx.START);
                    startRound();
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
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == TITLE) {
                        mode = (mode + d + 3) % 3; titleSel = 0; coopLv = 1;
                        setupScene(); sound(Sfx.MOVE);
                    } else if (state == PAUSE && d < 0) {
                        if (mode == COOP) { round = 0; startRound(); } else startMatch();
                        if (musicOn && music != null) music.restart();
                    } else if ((state == OVER || state == CO_END) && cardT > 1.5f) { toTitle(); sound(Sfx.MOVE); }
                    return true;
            }
            return true;
        }

        /** 某个人按了一下。 */
        private void pull(int who) {
            if (mode == SOLO && who == 1) return;   // 一个人玩时，2P 是电脑
            Kid kid = kids[who];
            Plot p = mode == COOP ? big : kid.plot;
            int r = race.press(p.u);
            if (r == Race.IGNORED) return;
            if (r == Race.SLID) {
                if (p.slipT > 0.7f) ui.fx.text(p.cx, GROUND - 40, "滑回去啦", 0xFFE53935, 44);
                p.slipT = 0; p.shakeT = 0;
                kid.effort = Math.max(0, kid.effort - 0.3f);
                sound(Sfx.SLIP);
                return;
            }
            kid.effort = Math.min(1, kid.effort + 0.34f);
            kid.look.poke();
            p.leafV += (random.nextFloat() - 0.5f) * 260 + (p.dir == 0 ? (who == 0 ? -1 : 1) : p.dir) * 120;
            p.shakeT = 0;
            // 泥土飞溅
            float side = random.nextBoolean() ? 1 : -1;
            ui.fx.burst(p.cx + side * (40 + random.nextFloat() * 40) * p.k, GROUND + 4, 0xFF8D5A3B, 2, Ui.Fx.DOT);
            ui.fx.burst(p.cx - side * 30 * p.k, GROUND + 2, 0xFF6D4C41, 1, Ui.Fx.DOT);
            sound(who == 0 ? Sfx.PULL1 : Sfx.PULL2);
            if (p.u.stuck) onStuck(p);
            if (p.u.done) onPulledOut(p, who);
        }

        private void onStuck(Plot p) {
            p.flash = 1;
            sound(Sfx.STUCK);
        }

        private void onPulledOut(Plot p, int who) {
            p.flyT = 0;
            sound(Sfx.POP);
            if (mode == COOP) {
                p.landX = 800;
                for (Kid k : kids) { k.sitT = 0; k.laughT = 0; }
                coopOk = true; coopUsed = coopLimit - coopTime;
                state = ROUND_END; endT = 0;
                ui.fx.burst(p.cx, topY(p), 0, 40, Ui.Fx.CONFETTI);
                newBest = coopLv > coopBest;
                if (newBest) { coopBest = coopLv; prefs.edit().putInt("coop_best" + bestSuffix, coopBest).apply(); }
                return;
            }
            Kid k = kids[who];
            p.landX = k.baseX - k.face * 105;
            k.sitT = 0; k.laughT = 0;
            ui.fx.burst(p.cx, topY(p), who == 0 ? BLUE : RED, 24, Ui.Fx.STAR);
            ui.fx.burst(p.cx, topY(p), 0, 20, Ui.Fx.CONFETTI);
            if (state == PLAY) {   // 同一帧两边都拔出来也各算一局
                roundWinner = who;
                k.wins++;
                state = ROUND_END; endT = 0;
            } else if (roundWinner != who) {
                roundWinner = 2;
                k.wins++;
            }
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
            if (Tune.isOpen()) dt = 0;   // 调参面板打开时暂停
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            cardT += dt;
            titleSel += dt;
            ui.fx.update(dt);
            if (state == PAUSE) return;
            if (state == COUNT) {
                float before = countT;
                countT += dt;
                for (int i = 0; i < 4; i++) {
                    float at = i * 0.75f;
                    if (before < at && countT >= at) sound(i < 3 ? Sfx.COUNT : Sfx.GO);
                }
                if (countT >= 2.25f) state = PLAY;
            } else if (state == PLAY) {
                if (mode == COOP) {
                    raceUpdate(big, dt);
                    coopTime -= dt;
                    if (coopTime <= 0) {
                        coopTime = 0; coopOk = false; coopUsed = coopLimit;
                        state = CO_END; cardT = -0.3f;
                        for (Kid k : kids) { k.look.view = Critter.VIEW_FRONT; k.look.pose = Toon.THINK; }
                        if (music != null) music.pause();
                        sound(Sfx.TRY);
                    }
                } else {
                    raceUpdate(plots[0], dt);
                    raceUpdate(plots[1], dt);
                    if (mode == SOLO && race.botTick(bot, plots[1].u, plots[0].u, dt * tBotSpeed())) pull2Bot();
                    if (race.catchUp(plots[0].u, plots[1].u)) onStuck(plots[0]);
                    if (race.catchUp(plots[1].u, plots[0].u)) onStuck(plots[1]);
                }
            } else if (state == ROUND_END) {
                endT += dt;
                if (endT > 2.8f) {
                    if (mode == COOP) {
                        state = CO_END; cardT = 0;
                        if (music != null) music.pause();
                        sound(Sfx.WIN);
                    } else if (Math.max(kids[0].wins, kids[1].wins) >= 2) {
                        matchWinner = kids[0].wins == kids[1].wins ? 2 : kids[0].wins > kids[1].wins ? 0 : 1;
                        state = OVER; cardT = 0;
                        if (music != null) music.pause();
                        sound(mode == SOLO && matchWinner == 1 ? Sfx.TRY : Sfx.WIN);
                    } else startRound();
                }
            }
            animate(dt);
        }

        private void pull2Bot() {
            Plot p = plots[1];
            int r = race.press(p.u);
            Kid kid = kids[1];
            if (r == Race.SLID) {
                if (p.slipT > 0.7f) ui.fx.text(p.cx, GROUND - 40, "滑回去啦", 0xFFE53935, 44);
                p.slipT = 0; p.shakeT = 0; sound(Sfx.SLIP);
                return;
            }
            if (r != Race.PULL) return;
            kid.effort = Math.min(1, kid.effort + 0.34f);
            kid.look.poke();
            p.leafV += (random.nextFloat() - 0.5f) * 260 + p.dir * 120;
            p.shakeT = 0;
            ui.fx.burst(p.cx + (random.nextBoolean() ? 1 : -1) * 60, GROUND + 4, 0xFF8D5A3B, 2, Ui.Fx.DOT);
            sound(Sfx.PULL2);
            if (p.u.stuck) onStuck(p);
            if (p.u.done) onPulledOut(p, 1);
        }

        private void raceUpdate(Plot p, float dt) {
            if (race.update(p.u, dt) == Race.EV_FREE) {
                p.freeT = 0; p.flash = 0;
                ui.fx.text(p.cx, topY(p) - 200 * p.k, "好啦！拔！", 0xFF43A047, 50);
                sound(Sfx.FREE);
            }
        }

        /** 每帧的缓动：萝卜冒出来、叶子弹簧、角色后仰、屁股墩。 */
        private void animate(float dt) {
            for (int pi = 0; pi < (mode == COOP ? 1 : 2); pi++) {
                Plot p = mode == COOP ? big : plots[pi];
                p.shown = Ui.approach(p.shown, p.u.p, 12, dt);
                // 叶子弹簧：被拉向拉的人一边，按一下抖一下
                float acc = -90 * p.leafA - 7 * p.leafV;
                p.leafV += acc * dt; p.leafA += p.leafV * dt;
                p.shakeT += dt; p.slipT += dt; p.freeT += dt;
                if (p.u.stuck) p.flash = 1; else p.flash = Math.max(0, p.flash - dt * 3);
                if (p.flyT >= 0) p.flyT += dt;
            }
            for (Kid k : kids) {
                Critter c = k.look;
                if (k.sitT >= 0) {
                    float before = k.sitT;
                    k.sitT += dt;
                    if (before < 0.35f && k.sitT >= 0.35f) { c.land(1.4f); sound(Sfx.THUD); }
                    if (k.sitT > 0.35f) {
                        c.view = Critter.VIEW_FRONT; c.pose = Toon.SIT; c.mood = Toon.JOY;
                        k.laughT += dt;
                        if (k.laughT > 0.7f) { k.laughT = 0; ui.fx.text(k.x + (random.nextFloat() - 0.5f) * 60, GROUND - 230, "哈哈", k.id == 0 ? BLUE_D : RED_D, 40); }
                    }
                    k.lean = Ui.approach(k.lean, 0, 6, dt);
                } else {
                    k.effort = Math.max(0, k.effort - dt * (state == PLAY ? 1.4f : 3));
                    boolean stuck = k.plot.u.stuck && state == PLAY;
                    float target = state == PLAY || state == ROUND_END ? 8 + 26 * Ui.outCubic(k.effort) : 0;
                    if (stuck) target = 4;
                    k.lean = Ui.approach(k.lean, target, 14, dt);
                    // 萝卜越冒越高，人也一步一步往后退
                    k.x = Ui.approach(k.x, k.baseX - k.face * k.plot.shown * 70, 8, dt);
                    if (state == OVER || state == CO_END) { c.view = Critter.VIEW_FRONT; }
                    else if (state == ROUND_END && mode != COOP) {   // 这一局没拔出来的：转过来给对方拍拍手
                        c.view = Critter.VIEW_FRONT; c.pose = Toon.WAVE; c.mood = Toon.MOOD_AUTO;
                    } else if (state == TITLE) { c.view = Critter.VIEW_SIDE; c.pose = Toon.IDLE; }
                    else { c.view = Critter.VIEW_SIDE; c.pose = Toon.IDLE; c.mood = stuck ? Toon.WOW : k.effort > 0.4f ? Toon.EXCITED : Toon.MOOD_AUTO; }
                }
                c.face = k.face;
                c.update(dt);
            }
            cardA.update(dt); cardB.update(dt);
        }

        // ------------------------------------------------------------ 画

        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        /** 萝卜顶部的 y（虚拟坐标）。p=0 只露一点肩膀，p=1 尖刚好离地。 */
        private float topY(Plot p) {
            float a = GROUND - 22 * p.k, b = GROUND - 8 - LEN * p.k;
            return a + (b - a) * p.shown;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
            shaderH = -1;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (shaderH != h) {
                sky = new LinearGradient(0, Y(0), 0, Y(GROUND), 0xFF7FD0FF, 0xFFE6F7FF, Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设不透明白色再上渐变，避免背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawScenery(c, w, h);
            if (mode == COOP) drawPlot(c, big);
            else { drawPlot(c, plots[0]); drawPlot(c, plots[1]); }
            for (Kid k : kids) drawKid(c, k);
            if (mode == COOP) drawFly(c, big);
            else { drawFly(c, plots[0]); drawFly(c, plots[1]); }
            ui.fx.draw(c);
            drawHud(c);
            if (state == COUNT) drawCount(c);
            if (state == ROUND_END) drawRoundBanner(c);
            if (state == TITLE || state == PAUSE || state == OVER || state == CO_END) { if (cardT > 0) drawCard(c); }
            Tune.draw(c, w, h);
        }

        private void drawScenery(Canvas c, int w, int h) {
            // 太阳
            paint.setColor(0x55FFF59D);
            c.drawCircle(X(1440), Y(130), 95 * s, paint);
            paint.setColor(0xFFFFE066);
            c.drawCircle(X(1440), Y(130), 62 * s, paint);
            float drift = (time * 12) % 1900;
            ui.cloud(c, (220 + drift) % 1900 - 150, 170, 220, 230);
            ui.cloud(c, (900 + drift * 0.7f) % 1900 - 150, 110, 170, 210);
            // 远山
            paint.setColor(0xFFA5D6A7);
            path.reset();
            path.moveTo(X(0), Y(GROUND - 60));
            path.quadTo(X(260), Y(GROUND - 200), X(560), Y(GROUND - 80));
            path.quadTo(X(900), Y(GROUND - 230), X(1220), Y(GROUND - 90));
            path.quadTo(X(1450), Y(GROUND - 170), X(1600), Y(GROUND - 90));
            path.lineTo(X(1600), Y(GROUND)); path.lineTo(X(0), Y(GROUND)); path.close();
            c.drawPath(path, paint);
            // 草地
            paint.setColor(0xFF8BC34A);
            c.drawRect(0, Y(GROUND - 70), w, Y(GROUND + 6), paint);
            // 篱笆
            paint.setColor(0xFFFFF3E0);
            stroke.setColor(Toon.OUTLINE); stroke.setStrokeWidth(3 * s);
            for (int i = 0; i < 17; i++) {
                float fx = 20 + i * 100;
                rect.set(X(fx), Y(GROUND - 120), X(fx + 26), Y(GROUND - 40));
                c.drawRoundRect(rect, 10 * s, 10 * s, paint);
                c.drawRoundRect(rect, 10 * s, 10 * s, stroke);
            }
            rect.set(0, Y(GROUND - 104), w, Y(GROUND - 92));
            c.drawRect(rect, paint);
            // 泥土地，一垄一垄
            paint.setColor(0xFFA1704D);
            c.drawRect(0, Y(GROUND), w, h, paint);
            paint.setColor(0xFF8D5A3B);
            for (int i = 0; i < 5; i++) {
                float y = GROUND + 40 + i * 52;
                rect.set(X(-20), Y(y), X(1620), Y(y + 14));
                c.drawRoundRect(rect, 7 * s, 7 * s, paint);
            }
            // 小苗
            for (int i = 0; i < 9; i++) {
                float sx = 90 + i * 180, sy = GROUND + 36 + (i % 3) * 104;
                if (Math.abs(sx - 560) < 120 || Math.abs(sx - 1040) < 120 || (mode == COOP && Math.abs(sx - 800) < 200)) continue;
                drawSprout(c, sx, sy, 0.8f + (i % 2) * 0.2f);
            }
            paint.setColor(0xFF6FA83A);
            c.drawRect(0, Y(GROUND - 4), w, Y(GROUND + 6), paint);
        }

        private void drawSprout(Canvas c, float x, float y, float k) {
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k * 0.45f, s * k * 0.45f);
            c.rotate((float) Math.sin(time * 1.6f + x) * 6);
            for (int i = -1; i <= 1; i += 2) {
                c.save();
                c.rotate(i * 35);
                stroke.setColor(Toon.OUTLINE); stroke.setStrokeWidth(5);
                paint.setShader(leafShade); paint.setColor(Color.WHITE);
                c.drawPath(leafPath, paint);
                paint.setShader(null);
                c.drawPath(leafPath, stroke);
                c.restore();
            }
            c.restore();
        }

        /** 萝卜坑：地下的影子、地上的萝卜 + 叶子 + 土堆。 */
        private void drawPlot(Canvas c, Plot p) {
            if (p.flyT >= 0) { drawMound(c, p, true); return; }
            float top = topY(p);
            float shake = 0;
            if (p.shakeT < 0.25f) shake = (float) Math.sin(p.shakeT * 70) * (1 - p.shakeT / 0.25f) * (p.slipT < 0.25f ? 8 : 3);
            if (p.u.stuck) shake += (float) Math.sin(time * 40) * 2;
            float cx = p.cx + shake;
            int sw = getWidth(), sh = getHeight();
            // 地下：还埋着的那一截，淡淡的影子
            c.save();
            c.clipRect(0, Y(GROUND + 4), sw, sh);
            c.save();
            c.translate(X(cx), Y(top));
            c.scale(s * p.k, s * p.k);
            paint.setColor(0x33000000);
            c.drawPath(carrotPath, paint);
            c.restore();
            c.restore();
            // 地上
            c.save();
            c.clipRect(0, 0, sw, Y(GROUND + 6));
            c.save();
            c.translate(X(cx), Y(top));
            c.scale(s * p.k, s * p.k);
            drawCarrot(c, p, true);
            c.restore();
            c.restore();
            drawMound(c, p, false);
            // 卡住：头上一个 ✋，旁边一圈「停一下」的进度
            if (p.u.stuck) {
                float age = p.u.stuckAge;
                float pop = Ui.outBack(Math.min(1, age / 0.3f));
                float hx = p.cx, hy = top - 175 * p.k;
                float ring = Math.min(1, p.u.quiet / race.quietNeed);
                paint.setColor(0xF0FFFFFF);
                c.drawCircle(X(hx), Y(hy), 52 * pop * s, paint);
                stroke.setColor(0xFFE53935); stroke.setStrokeWidth(8 * s);
                rect.set(X(hx - 52 * pop), Y(hy - 52 * pop), X(hx + 52 * pop), Y(hy + 52 * pop));
                c.drawArc(rect, -90, 360 * ring, false, stroke);
                text.setTextSize(58 * pop * s);
                text.setColor(Color.BLACK);
                c.drawText("✋", X(hx), Y(hy + 20 * pop), text);
                ui.label(c, "停一下", hx, hy - 66 * pop, 36 * pop, 0xFFE53935, Color.WHITE, Paint.Align.CENTER);
            }
        }

        private void drawMound(Canvas c, Plot p, boolean empty) {
            float rx = 108 * p.k, ry = 26 * p.k;
            stroke.setColor(Toon.OUTLINE); stroke.setStrokeWidth(4 * s);
            if (empty) {   // 拔走后剩一个小坑
                paint.setColor(0xFF5D3A24);
                rect.set(X(p.cx - rx * 0.6f), Y(GROUND - 6), X(p.cx + rx * 0.6f), Y(GROUND + 18));
                c.drawOval(rect, paint);
                c.drawOval(rect, stroke);
            }
            // 两边的小土堆
            for (int i = -1; i <= 1; i += 2) {
                float mx = p.cx + i * rx * (empty ? 0.9f : 0.62f);
                rect.set(X(mx - rx * 0.42f), Y(GROUND - ry), X(mx + rx * 0.42f), Y(GROUND + ry * 0.7f));
                paint.setColor(0xFF8D5A3B);
                c.drawOval(rect, paint);
                c.drawOval(rect, stroke);
                paint.setColor(0x40FFFFFF);
                rect.set(X(mx - rx * 0.25f), Y(GROUND - ry * 0.8f), X(mx + rx * 0.05f), Y(GROUND - ry * 0.3f));
                c.drawOval(rect, paint);
            }
        }

        /** 在萝卜局部坐标里画（顶 y=0，尖 y=LEN）。 */
        private void drawCarrot(Canvas c, Plot p, boolean leaves) {
            if (leaves) {
                // 叶子：被拉向拉的人那边，按一下抖一下
                float pullTilt = p.dir * 14 * Math.min(1, 0.4f + p.shown);
                for (int i = 0; i < 4; i++) {
                    float base = -36 + i * 24;
                    c.save();
                    c.rotate(base + pullTilt + p.leafA * (0.6f + i * 0.15f));
                    float lk = i == 1 || i == 2 ? 1.1f : 0.9f;
                    c.scale(lk, lk);
                    stroke.setColor(Toon.OUTLINE); stroke.setStrokeWidth(6);
                    paint.setShader(leafShade); paint.setColor(Color.WHITE);
                    c.drawPath(leafPath, paint);
                    paint.setShader(null);
                    c.drawPath(leafPath, stroke);
                    stroke.setColor(0x802E7D32); stroke.setStrokeWidth(3);
                    c.drawLine(0, -8, 0, -96, stroke);
                    c.restore();
                }
            }
            stroke.setColor(Toon.OUTLINE); stroke.setStrokeWidth(7);
            paint.setShader(carrotShade); paint.setColor(Color.WHITE);
            c.drawPath(carrotPath, paint);
            paint.setShader(null);
            if (p.flash > 0) {   // 卡住：红红地闪
                float a = p.u.stuck ? 0.6f + 0.3f * (float) Math.sin(time * 14) : p.flash * 0.6f;
                paint.setColor(Color.argb((int) (255 * Math.max(0, a)), 229, 57, 53));
                c.drawPath(carrotPath, paint);
            }
            c.drawPath(carrotPath, stroke);
            // 纹路
            stroke.setColor(0xA0B4501A); stroke.setStrokeWidth(4);
            for (int i = 0; i < 5; i++) {
                float y = 60 + i * 42, hw = 60 * (1 - y / LEN * 0.92f);
                float x0 = (i % 2 == 0) ? -hw * 0.85f : hw * 0.15f, x1 = (i % 2 == 0) ? -hw * 0.2f : hw * 0.8f;
                c.drawLine(x0, y, x1, y + 4, stroke);
            }
            // 高光
            stroke.setColor(0x70FFFFFF); stroke.setStrokeWidth(9);
            c.drawLine(-38, 34, -30, 120, stroke);
            paint.setColor(0xB0FFFFFF);
            c.drawCircle(-36, 22, 6, paint);
        }

        /** 拔出来的萝卜：转着圈飞起来，落在拉的人身后，弹两下。 */
        private void drawFly(Canvas c, Plot p) {
            if (p.flyT < 0) return;
            float t = Math.min(1, p.flyT / 1.0f);
            float startTop = GROUND - 8 - LEN * p.k;
            float x = p.cx + (p.landX - p.cx) * Ui.outCubic(t);
            float endTop = GROUND - 60 * p.k;
            float arc = (float) Math.sin(Math.PI * t) * (mode == COOP ? 340 : 280);
            float y = startTop + (endTop - startTop) * Ui.inOutCubic(t) - arc;
            int spinDir = p.landX < p.cx ? -1 : 1;
            float rot = spinDir * 450 * Ui.outCubic(t);
            float sq = 1;
            if (p.flyT > 1) sq = 1 - 0.18f * (float) Math.exp(-5 * (p.flyT - 1)) * (float) Math.cos((p.flyT - 1) * 18);
            c.save();
            c.translate(X(x), Y(y + LEN * 0.5f * p.k));
            c.rotate(rot);
            c.scale(s * p.k / sq, s * p.k * sq);
            c.translate(0, -LEN * 0.5f);
            drawCarrot(c, p, true);
            c.restore();
            if (p.flyT > 0.95f && p.flyT < 1.0f + 0.05f) ui.fx.burst(p.landX, GROUND, 0xFFFFE082, 6, Ui.Fx.STAR);
        }

        private void drawKid(Canvas c, Kid k) {
            float fx = k.x, fy = GROUND + 18;
            float hgt = KID_H * (mode == COOP ? 1f : 1f);
            float rot = -k.face * k.lean;
            boolean holding = k.sitT < 0 && k.plot.flyT < 0 && state != OVER && state != CO_END && !(state == ROUND_END && mode != COOP);
            // 摔屁股墩：往后倒，再弹回来坐稳
            float dropY = 0;
            if (k.sitT >= 0) {
                float t = Math.min(1, k.sitT / 0.35f);
                rot = -k.face * (k.lean + 30 * (float) Math.sin(Math.PI * t));
                dropY = -40 * (float) Math.sin(Math.PI * t) - (t < 1 ? 0 : 0);
                fx = k.x - k.face * 30 * Ui.outCubic(t);
            }
            // 拉着的萝卜缨子：从萝卜顶连到两只手
            float hx = 0, hy = 0;
            if (holding) {
                float lx = k.face * 0.30f * hgt, ly = -0.50f * hgt;
                double a = Math.toRadians(rot);
                hx = fx + (float) (lx * Math.cos(a) - ly * Math.sin(a));
                hy = fy + (float) (lx * Math.sin(a) + ly * Math.cos(a));
                Plot p = k.plot;
                float tx = p.cx + (mode == COOP ? (k.face > 0 ? -16 : 16) * p.k : 0), ty = topY(p) - 6;
                float mx = (tx + hx) / 2, my = Math.max(ty, hy) + 18 - 20 * Math.min(1, k.lean / 25);
                path.reset();
                path.moveTo(X(tx), Y(ty));
                path.quadTo(X(mx), Y(my), X(hx), Y(hy));
                stroke.setColor(Toon.OUTLINE); stroke.setStrokeWidth(17 * s);
                c.drawPath(path, stroke);
                stroke.setColor(0xFF4CAF50); stroke.setStrokeWidth(10 * s);
                c.drawPath(path, stroke);
                stroke.setColor(0xFF81C784); stroke.setStrokeWidth(3 * s);
                c.drawPath(path, stroke);
            }
            // 脚下的颜色圈：1P 蓝、2P 红
            paint.setColor(k.id == 0 ? 0x5542A5F5 : 0x55EF5350);
            rect.set(X(fx - 80), Y(fy - 14), X(fx + 80), Y(fy + 14));
            c.drawOval(rect, paint);
            c.save();
            c.translate(0, dropY * s);
            c.rotate(rot, X(fx), Y(fy));
            k.look.draw(c, X(fx), Y(fy), hgt * s);
            c.restore();
            if (holding) {   // 两只小爪子攥着缨子
                stroke.setColor(Toon.OUTLINE); stroke.setStrokeWidth(4 * s);
                paint.setColor(k.look.body);
                for (int i = 0; i < 2; i++) {
                    float px = hx - k.face * i * 16, py = hy + i * 6;
                    c.drawCircle(X(px), Y(py), 15 * s, paint);
                    c.drawCircle(X(px), Y(py), 15 * s, stroke);
                }
            }
            // 头上的小旗子：1P / 2P / 电脑
            if (state != TITLE) {
                String tag = k.id == 0 ? "1P" : (mode == SOLO ? "电脑" : "2P");
                float tx = fx, ty = GROUND - KID_H - 50 + dropY;
                float bob = (float) Math.sin(time * 3 + k.id) * 4;
                ui.label(c, tag, tx, ty + bob, 34, k.id == 0 ? BLUE_D : RED_D, Color.WHITE, Paint.Align.CENTER);
            }
        }

        private void drawCount(Canvas c) {
            int i = Math.min(3, (int) (countT / 0.75f));
            float lt = countT - i * 0.75f;
            String sTxt = i < 3 ? String.valueOf(3 - i) : "拔！";
            float k = Ui.outBack(Math.min(1, lt / 0.3f));
            float a = i < 3 ? 1 - Ui.inCubic(Math.max(0, (lt - 0.45f) / 0.3f)) : 1;
            c.save();
            c.scale(k, k, X(800), Y(330));
            ui.label(c, sTxt, 800, 380, i < 3 ? 190 : 170, Color.argb((int) (255 * a), 255, 112, 67), Color.argb((int) (255 * a), 255, 255, 255), Paint.Align.CENTER);
            c.restore();
            if (round > 0 && mode != COOP && lt < 0.75f && i == 0)
                ui.center(c, "第 " + round + " 局", 800, 170, 52, 0xFF5D4037);
            if (mode == COOP && i == 0) ui.center(c, "第 " + coopLv + " 个大萝卜 · 一起拔 " + coopTarget() + " 下", 800, 170, 46, 0xFF5D4037);
        }

        private void drawRoundBanner(Canvas c) {
            float k = Ui.outBack(Math.min(1, endT / 0.35f));
            String str;
            int col;
            if (mode == COOP) { str = "拔出来啦！"; col = 0xFFFF7043; }
            else if (roundWinner == 2) { str = "一起拔出来啦！"; col = 0xFFFF7043; }
            else { str = (roundWinner == 0 ? "1P" : mode == SOLO ? "电脑小熊" : "2P") + " 拔出来啦！"; col = roundWinner == 0 ? BLUE_D : RED_D; }
            c.save();
            c.scale(k, k, X(800), Y(250));
            ui.label(c, str, 800, 270, 84, col, Color.WHITE, Paint.Align.CENTER);
            c.restore();
        }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            if (mode == COOP) {
                ui.pill(c, 40, 16, 320, "🥕", "第 " + coopLv + " 个大萝卜", 0xFFFF8A3D, 0);
                float left = Math.max(0, coopTime);
                int col = left < 5 && state == PLAY ? 0xFFE53935 : 0xFF43A047;
                float bump = left < 5 && state == PLAY ? 0.5f + 0.5f * (float) Math.sin(time * 10) : 0;
                ui.pill(c, 1240, 16, 320, "⏱", "还剩 " + String.format("%2d", (int) Math.ceil(left)) + " 秒", col, bump);
                // 进度条
                float pr = big.shown;
                rect.set(X(500), Y(842), X(1100), Y(874));
                paint.setColor(0x66FFFFFF);
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                rect.set(X(500), Y(842), X(500 + 600 * pr), Y(874));
                paint.setColor(0xFFFF8A3D);
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            } else {
                String n1 = "1P 小兔 " + stars(kids[0].wins);
                String n2 = (mode == SOLO ? "电脑小熊 " : "2P 小熊 ") + stars(kids[1].wins);
                ui.pill(c, 40, 16, 330, "🐰", n1, BLUE, 0);
                ui.pill(c, 1230, 16, 330, "🐻", n2, RED, 0);
                ui.pill(c, 660, 16, 280, null, "第 " + Math.max(1, round) + " 局 · 三局两胜", 0xFF7CB342, 0);
                for (int i = 0; i < 2; i++) {
                    Plot p = plots[i];
                    float x0 = p.cx - 170;
                    rect.set(X(x0), Y(842), X(x0 + 340), Y(872));
                    paint.setColor(0x66FFFFFF);
                    c.drawRoundRect(rect, 15 * s, 15 * s, paint);
                    rect.set(X(x0), Y(842), X(x0 + 340 * p.shown), Y(872));
                    paint.setColor(i == 0 ? BLUE : RED);
                    c.drawRoundRect(rect, 15 * s, 15 * s, paint);
                }
            }
            if (baby) ui.pill(c, 40, 92, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private static String stars(int n) { return n >= 2 ? "★★" : n == 1 ? "★☆" : "☆☆"; }

        private void drawCard(Canvas c) {
            ui.beginCard(c, cardT, 980, 580, 0xFFFF8A3D);
            String title, sub, l1, l2 = null, hint;
            int tc = 0xFFFF7043;
            int poseA = Toon.WAVE, poseB = Toon.WAVE;
            if (state == TITLE) {
                title = "🥕 拔萝卜比赛 🥕";
                float sk = Ui.outBack(Math.min(1, titleSel / 0.3f));
                c.save();
                c.scale(0.85f + 0.15f * sk, 0.85f + 0.15f * sk, X(800), Y(350));
                ui.center(c, "◀  " + MODES[mode] + "  ▶", 800, 362, 42, 0xFFFFA000);
                c.restore();
                sub = null;
                l1 = mode == COOP ? "两个人一起狂按，限时把超大萝卜拔出来" : "狂按 OK 拔萝卜，谁先拔出来谁赢！";
                l2 = mode == SOLO ? "萝卜变红 ✋ 就停一下手 · 2P 按手柄 A 变成两个人"
                        : mode == DUO ? "萝卜变红 ✋ 就停一下手 · 1P 遥控器 OK · 2P 手柄 A"
                        : "萝卜变红 ✋ 就停一下手" + (coopBest > 0 ? " · 最远拔到第 " + coopBest + " 个" : "");
                hint = "按 OK 开始";
            } else if (state == PAUSE) {
                title = "暂停一下"; tc = 0xFFFFA000;
                sub = mode == COOP ? "第 " + coopLv + " 个大萝卜" : "比分 " + kids[0].wins + " : " + kids[1].wins;
                l1 = "◀ 重新开始　　再按 返回 退出";
                hint = "按 OK 继续";
                poseA = poseB = Toon.SIT;
            } else if (state == OVER) {
                if (matchWinner == 2) { title = "平局！一样棒！"; poseA = poseB = Toon.HAPPY; l1 = "两个人都拔得超用力！"; }
                else if (matchWinner == 0) {
                    title = "1P 赢了！"; tc = BLUE_D; poseA = Toon.HAPPY;
                    l1 = mode == SOLO ? "你比电脑小熊还快！" : "1P 好快！2P 也超用力！";
                } else if (mode == SOLO) {
                    title = "小熊这次快一点！"; tc = RED_D; poseB = Toon.HAPPY;
                    l1 = "你拔得超用力！差一点点就赢啦";
                } else {
                    title = "2P 赢了！"; tc = RED_D; poseB = Toon.HAPPY;
                    l1 = "2P 好快！1P 也超用力！";
                }
                sub = "比分 " + kids[0].wins + " : " + kids[1].wins;
                hint = mode == SOLO && matchWinner == 1 ? "按 OK 再来一次吧！" : "按 OK 再比一场";
                l2 = "◀ ▶ 换玩法";
            } else {   // 合作结算
                if (coopOk) {
                    title = coopLv >= COOP_LEVELS ? "最大的萝卜也拔出来啦！" : "拔出来啦！";
                    sub = "第 " + coopLv + " 个大萝卜 · 用了 " + Math.round(coopUsed) + " 秒" + (newBest ? " · 新纪录！" : "");
                    l1 = "两个人一起，力气真大！";
                    hint = coopLv >= COOP_LEVELS ? "太厉害了！按 OK 从头再拔" : "按 OK 拔下一个更大的";
                    poseA = poseB = Toon.HAPPY;
                } else {
                    title = "差一点点！"; tc = 0xFFFF7043;
                    int left = Math.max(1, Math.round((1 - big.u.p) * coopTarget()));
                    sub = "还差 " + left + " 下就拔出来了";
                    l1 = "萝卜变红的时候停一下，会更快哦";
                    hint = "真棒，按 OK 再来一次吧！";
                    poseA = poseB = Toon.THINK;
                }
                l2 = "◀ ▶ 换玩法";
            }
            ui.title(c, title, 800, 268, 70, tc);
            if (sub != null) ui.center(c, sub, 800, 352, 40, 0xFFFFA000);
            ui.center(c, l1, 800, 440, 32, 0xFF6D5A63);
            if (l2 != null) ui.center(c, l2, 800, 488, 26, 0xFF8D7A83);
            ui.hints(c, 560, "▲ 音乐：" + (musicOn ? "开" : "关"), "▼ 音效：" + (soundOn ? "开" : "关"));
            float hk = state == TITLE ? 1 + 0.04f * (float) Math.sin(time * 4) : 1;
            if (state == OVER || state == CO_END) hk = Ui.outBack(Ui.clamp((cardT - 1.5f) / 0.35f));   // 狂按的小手先歇一下，提示晚一点弹出来
            c.save();
            c.scale(hk, hk, X(800), Y(640));
            ui.title(c, hint, 800, 655, 44, tc);
            c.restore();
            // 卡片两边：小兔和小熊
            cardA.pose = poseA; cardB.pose = poseB;
            cardA.draw(c, X(400), Y(560), 150 * s);
            cardB.draw(c, X(1200), Y(560), 150 * s);
            ui.endCard(c);
        }
    }
}
