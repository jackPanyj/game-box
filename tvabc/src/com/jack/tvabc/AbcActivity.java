package com.jack.tvabc;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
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
 * 字母乐园：认识英文字母 A～Z。开始卡片上 ◀ ▶ 选七种玩法：
 * 1. 认字母：◀ ▶ 翻字母卡（大写 + 小写 + 一样东西），OK 听这个字母的节奏小哔声，学会一个得一颗星。
 * 2. 大小写：气球上是大写字母，◀ ▶ 选下面对应的小写字母，OK 确定。
 * 3. 小火车：车厢按字母顺序排，缺了几节；◀ ▶ 选下面的车厢，OK 拿起，再 ◀ ▶ 选空位，OK 放下（▼ 放回去）。
 * 4. 戳泡泡：上面显示要找的字母，按住 ◀ ▶ 移动小刺猬，OK 往上射小星星戳破对的泡泡。
 * 5. 首字母：左边一样东西，右边它的英文单词（首字母淡淡的放在框里）和中文，◀ ▶ 选下面哪个是开头字母，答对首字母变色、变大。
 * 6. 字母影子：一个字母变成歪歪的黑影子，◀ ▶ 选下面哪个彩色字母是它的影子（干扰项挑形状差得远的），答对彩色字母弹出来站在影子前。
 * 7. 字母躲猫猫：字母藏在草丛 / 云朵后面只露出一部分，◀ ▶ 选是哪个字母，答对字母蹦出来。
 * 5～7 每轮 8 题，和大小写共用选项逻辑。
 * 答错不扣分，只是轻轻晃一下。一轮结束按第一次就答对的比例给 1～3 颗星。
 * 返回 / B / Start 暂停，暂停时再按返回退出。宝宝模式（KidCare.baby()）：只学 A～J、两个选项、泡泡更慢、火车只缺一节。
 */
public class AbcActivity extends Activity {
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
                if (padDir >= 0) game.keyUp(PAD_KEYS[padDir]);   // 松开：戳泡泡里按住移动要知道什么时候停
                if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0);
                padDir = dir;
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, DONE = 3;
        private static final int LEARN = 0, MATCH = 1, TRAIN = 2, POP = 3, FIRST = 4, SHADOW = 5, PEEK = 6, NM = 7;
        private static final String[] MODE_NAME = {"认字母", "大小写", "小火车", "戳泡泡", "首字母", "字母影子", "字母躲猫猫"};
        /** 大写字母的形状大类：0 圆弧、1 直线、2 斜线、3 鼓包。影子和躲猫猫的干扰项挑不同大类的，形状差得远。 */
        private static final int[] SHAPE = {2, 3, 0, 0, 1, 1, 0, 1, 1, 0, 2, 1, 2, 2, 0, 3, 0, 3, 0, 1, 1, 2, 2, 2, 2, 2};
        private static final float BIG = 360;   // 影子 / 躲猫猫里大字母的字号
        private static final int[] PAL = {0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFB8C00, 0xFF8E24AA, 0xFF00ACC1, 0xFFD81B60, 0xFF7CB342};
        private static final String[] UP = new String[26], LO = new String[26], WL = new String[26], WF = new String[26], WR = new String[26];
        static {
            for (int i = 0; i < 26; i++) {
                UP[i] = String.valueOf((char) ('A' + i));
                LO[i] = String.valueOf((char) ('a' + i));
                WL[i] = Objs.WORDS[i] + "  " + Objs.CN[i];
                WF[i] = Objs.WORDS[i].substring(0, 1);
                WR[i] = Objs.WORDS[i].substring(1);
            }
        }

        static final class Bit { boolean on; float x, y, vx, vy, life, max, size, grav; int color; boolean star; }
        static final class Pop { boolean on; float x, y, age, life, size; String s; int color; }
        static final class Wagon {
            int letter, slot = -1; boolean held, used, landing;
            float x, y, sx, sy, tx, ty, t = 1, dur = 0.45f, wob, sq;
        }
        static final class Bubble { boolean on; int letter; float bx, x, y, vy, r, ph, age, wob, popT = -1; }

        private final Bit[] bits = new Bit[180];
        private final Pop[] pops = new Pop[14];
        private final Wagon[] wag = new Wagon[8];
        private final Bubble[] bub = new Bubble[12];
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
        private final int nL = baby ? 10 : 26;
        private final String suf = baby ? "_baby" : "";

        private int state = TITLE, mode = LEARN, sel = 0;
        private float time, cardT, starPulse, shownStars;
        private int stars, shownStarsInt = -1;
        private String starStr = "";
        private final float[] tileK = {1, 1, 1, 1, 1, 1, 1};
        private final int[] bestRating = new int[NM];

        // 一轮
        private int q, qTotal, firstOk, wrongTotal, rating, lastRating;
        private boolean newBest;
        private float nextT = -1, doneT;

        // 认字母
        private int idx, learned;
        private float pos, bounceT = 9, beatT = 9, dropT = 9, allT = 9;

        // 大小写
        private int mUp = -1, mN, mCur, mChosen = -1;
        private final int[] mCh = new int[3];
        private final boolean[] mOff = new boolean[3];
        private final float[] mWob = new float[3], mSel = {1, 1, 1};
        private float mCurX = W / 2, mInT, mFlyT;
        private boolean mWrong;

        // 首字母 / 字母影子 / 字母躲猫猫：和大小写共用上面的选项状态（mUp 是答案）
        private final android.graphics.Rect glyph = new android.graphics.Rect();
        private int pkVar;          // 躲猫猫藏在哪：0 草丛后（露出上面）、1 云朵在右（露出左边）、2 云朵在左（露出右边）

        // 小火车
        private static final float TRACK_Y = 455, LOOSE_Y = 770, HELD_Y = 262;
        private int tLen, tStart, tGaps, tFilled, nWag, tPhase, tCur, tSlot, tHeld = -1, trainAnim;
        private final boolean[] tGap = new boolean[6];
        private final boolean[] tSlotFull = new boolean[6];
        private float trainT, curPX = W / 2, curPY = 640;
        private boolean tWrong;

        // 戳泡泡
        private int pTarget;
        private float needleX = W / 2, needleV, spawnT, targetT = 9, dartX, dartY;
        private boolean holdL, holdR, dartOn;

        private Shader sky;
        private int shaderH = -1;

        // 共享角色库 / 界面库（整个场景已经缩放到 1600×900，所以 ui 用 1:1 的坐标）
        private final Ui ui = new Ui();
        private final Critter hog = makeHog(), catK = Critter.cat(), duckK = makeDuck(), pigK = makePig(), bunnyMascot = Critter.bunny();
        private final Toon queen = makeQueen(), driver = makeDriver(), kidMascot = new Toon();
        private final Paint olPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float hogHappyT = 9, hogOopsT = 9;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("abc", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            stars = prefs.getInt("stars" + suf, 0);
            shownStars = stars;
            learned = prefs.getInt("learned" + suf, 0);
            for (int m = 0; m < NM; m++) bestRating[m] = prefs.getInt("best" + m + suf, 0);
            text.setTypeface(KidCare.bold());
            text.setFontFeatureSettings("tnum");   // 等宽数字，星星数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            for (int i = 0; i < pops.length; i++) pops[i] = new Pop();
            for (int i = 0; i < wag.length; i++) wag[i] = new Wagon();
            for (int i = 0; i < bub.length; i++) bub[i] = new Bubble();
            setFocusable(true);
            ui.frame(1, 0, 0, (int) W, (int) H);
            olPaint.setColorFilter(new PorterDuffColorFilter(Toon.OUTLINE, PorterDuff.Mode.SRC_IN));
            kidMascot.hairStyle = Toon.HAIR_PIGTAIL; kidMascot.shirt = 0xFFFF7FAA; kidMascot.pants = 0xFF8E6CEF;
            kidMascot.skirt = true; kidMascot.shoes = 0xFFFFFFFF; kidMascot.rebuild();
            for (Critter k : new Critter[]{catK, duckK, pigK, bunnyMascot}) k.lookFront = true;
            queen.lookFront = true;
            kidMascot.lookFront = true;
        }

        /** 小刺猬：棕色圆身子、奶油色肚皮、小圆耳朵（背上的刺另外画）。 */
        private static Critter makeHog() {
            Critter k = new Critter();
            k.body = 0xFFA1887F; k.belly = 0xFFFFE0B2; k.inner = 0xFFFFCCBC;
            k.shape = Critter.SHAPE_BLOB; k.ears = Critter.EAR_BEAR; k.tail = Critter.TAIL_NONE; k.snout = true;
            k.rebuild();
            return k;
        }

        private static Critter makeDuck() {
            Critter k = Critter.chick();
            k.body = 0xFFFFEE58; k.belly = 0xFFFFFDE7; k.accent = 0xFFFF8F00;
            k.rebuild();
            return k;
        }

        private static Critter makePig() {
            Critter k = new Critter();
            k.body = 0xFFF8BBD0; k.belly = 0xFFFCE4EC; k.inner = 0xFFF06292;
            k.ears = Critter.EAR_CAT; k.tail = Critter.TAIL_CAT; k.snout = true;
            k.rebuild();
            return k;
        }

        /** Q 是女王：戴王冠、粉裙子。 */
        private static Toon makeQueen() {
            Toon t = new Toon();
            t.hairStyle = Toon.HAIR_BOB; t.hair = 0xFFFFB300; t.hat = Toon.HAT_CROWN;
            t.shirt = 0xFFEC407A; t.pants = 0xFFAB47BC; t.skirt = true; t.shoes = 0xFFFFCA28;
            t.rebuild();
            return t;
        }

        /** 小火车司机：蓝色鸭舌帽。 */
        private static Toon makeDriver() {
            Toon t = new Toon();
            t.hat = Toon.HAT_CAP; t.hatColor = 0xFF1E88E5; t.shirt = 0xFF1565C0;
            t.rebuild();
            t.lookFront = true;
            t.shadow = false;
            return t;
        }

        private void updateChars(float dt) {
            hogHappyT += dt; hogOopsT += dt;
            boolean moving = Math.abs(needleV) > 60;
            if (hogHappyT < 0.8f) hog.pose = Toon.HAPPY;
            else if (hogOopsT < 0.6f) hog.pose = Toon.THINK;
            else hog.pose = moving ? Toon.WALK : Toon.IDLE;
            hog.walkSpeed = Math.max(0.5f, Math.abs(needleV) / 500f);
            if (moving) hog.face = needleV > 0 ? 1 : -1;
            hog.lookFront = !moving;
            hog.update(dt);
            boolean hop = state == PLAY && mode == LEARN && bounceT < 0.7f;
            catK.pose = hop && idx == 2 ? Toon.HAPPY : Toon.IDLE;
            duckK.pose = hop && idx == 3 ? Toon.HAPPY : Toon.IDLE;
            pigK.pose = hop && idx == 15 ? Toon.HAPPY : Toon.IDLE;
            queen.pose = hop && idx == 16 ? Toon.HAPPY : Toon.WAVE;
            catK.update(dt); duckK.update(dt); pigK.update(dt); queen.update(dt);
            driver.mood = trainAnim == 2 ? Toon.JOY : Toon.MOOD_AUTO;
            driver.update(dt);
            kidMascot.pose = state == DONE ? (rating >= 2 ? Toon.HAPPY : Toon.SAD) : Toon.IDLE;
            bunnyMascot.pose = state == DONE ? (rating >= 2 ? Toon.HAPPY : Toon.IDLE) : Toon.IDLE;
            kidMascot.update(dt); bunnyMascot.update(dt);
        }

        /** 字母对应的小图：动物和人用角色库画，其余的小图描一圈深色边，风格统一。 */
        private void obj(Canvas c, int i, float cx, float cy, float size) {
            if (i == 2 || i == 3 || i == 15) {
                Critter k = i == 2 ? catK : i == 3 ? duckK : pigK;
                k.draw(c, cx, cy + size * 0.92f, size * 1.8f);
                return;
            }
            if (i == 16) { queen.draw(c, cx, cy + size * 0.98f, size * 1.9f); return; }
            float o = Math.max(2.5f, size * 0.05f);
            for (int d = 0; d < 6; d++) {
                double a = d * Math.PI / 3;
                Objs.draw(c, i, olPaint, cx + (float) Math.cos(a) * o, cy + (float) Math.sin(a) * o, size);
            }
            Objs.draw(c, i, paint, cx, cy, size);
        }

        /** 深色描边的圆角块 / 圆（统一风格）。 */
        private void orect(Canvas c, float l, float t, float r, float b, float rad, int color) {
            paint.setColor(Toon.OUTLINE);
            rect.set(l - 4, t - 4, r + 4, b + 4);
            c.drawRoundRect(rect, rad + 4, rad + 4, paint);
            paint.setColor(color);
            rect.set(l, t, r, b);
            c.drawRoundRect(rect, rad, rad, paint);
        }

        private void ocirc(Canvas c, float x, float y, float r, int color) {
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(x, y, r + 4, paint);
            paint.setColor(color);
            c.drawCircle(x, y, r, paint);
        }

        // ------------------------------------------------------------ 流程

        private void startMode(int m) {
            mode = m;
            state = PLAY;
            q = 0; firstOk = 0; wrongTotal = 0; nextT = -1;
            for (Bit b : bits) b.on = false;
            for (Pop p : pops) p.on = false;
            holdL = holdR = false;
            switch (m) {
                case LEARN:
                    idx = 0;
                    for (int i = 0; i < nL; i++) if ((learned & (1 << i)) == 0) { idx = i; break; }
                    pos = idx; dropT = 0; bounceT = 9; beatT = 9; qTotal = 0;
                    break;
                case TRAIN: qTotal = 6; newTrain(); break;
                case POP: qTotal = 8; initPop(); break;
                default: qTotal = 8; mUp = -1; newMatch(); break;   // 大小写、首字母、影子、躲猫猫
            }
            sound(Sfx.START);
            if (musicOn && music != null) { music.restart(); music.setSpeed(1f); }
        }

        /** 大小写和三种新玩法都是「从下面几个里选一个」。 */
        private static boolean isQuiz(int m) { return m == MATCH || m >= FIRST; }

        private void nextQuestion() {
            q++;
            if (q >= qTotal) { finishRound(); return; }
            if (isQuiz(mode)) newMatch();
            else if (mode == TRAIN) newTrain();
            else newTarget();
        }

        private void finishRound() {
            if (mode == POP) rating = wrongTotal <= 1 ? 3 : wrongTotal <= 4 ? 2 : 1;
            else if (isQuiz(mode)) rating = firstOk >= 7 ? 3 : firstOk >= 4 ? 2 : 1;
            else rating = firstOk >= 5 ? 3 : firstOk >= 3 ? 2 : 1;
            newBest = rating > bestRating[mode];
            if (newBest) { bestRating[mode] = rating; prefs.edit().putInt("best" + mode + suf, rating).apply(); }
            lastRating = rating;
            state = DONE; cardT = -0.25f; doneT = 0;
            sound(Sfx.WIN);
            for (int i = 0; i < 40; i++) burst(200 + random.nextFloat() * 1200, 100 + random.nextFloat() * 300, 1, PAL[i % 8], true);
        }

        private void toTitle() {
            state = TITLE; cardT = 0; sel = mode;
            if (music != null) music.pause();
        }

        void onLeave() {
            hidden = true;
            holdL = holdR = false;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }
        private void letterSound(int i) { if (soundOn && sfx != null) sfx.playLetter(i); }

        private void addStar() {
            stars++; starPulse = 1;
            prefs.edit().putInt("stars" + suf, stars).apply();
        }

        private int randLetter(int avoid) {
            int l;
            do { l = random.nextInt(nL); } while (l == avoid && nL > 1);
            return l;
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0; holdL = holdR = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == DONE) { toTitle(); sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { holdL = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { holdR = false; return true; }
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) return playKey(k, repeat);
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE && cardT > 0.2f) startMode(sel);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    if (musicOn && music != null) music.resume();
                } else if (state == DONE && cardT > 0.4f) startMode(mode);
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == TITLE) { sel = (sel + NM - 1) % NM; sound(Sfx.MOVE); }
                    else { toTitle(); sound(Sfx.CLICK); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE) { sel = (sel + 1) % NM; sound(Sfx.MOVE); }
                    return true;
            }
            return false;
        }

        private boolean playKey(int k, int repeat) {
            boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT, right = k == KeyEvent.KEYCODE_DPAD_RIGHT;
            boolean ok = isOk(k);
            if (!left && !right && !ok && k != KeyEvent.KEYCODE_DPAD_UP && k != KeyEvent.KEYCODE_DPAD_DOWN) return false;
            switch (mode) {
                case LEARN:
                    if (left || right) {
                        int ni = Math.max(0, Math.min(nL - 1, idx + (right ? 1 : -1)));
                        if (ni != idx) { idx = ni; dropT = 0; bounceT = 9; beatT = 9; sound(Sfx.MOVE); }
                    } else if (ok && repeat == 0) learnOk();
                    return true;
                case MATCH: case FIRST: case SHADOW: case PEEK:
                    if ((left || right) && mChosen < 0) {
                        int nc = Math.max(0, Math.min(mN - 1, mCur + (right ? 1 : -1)));
                        if (nc != mCur) { mCur = nc; sound(Sfx.MOVE); }
                    } else if (ok && repeat == 0) matchOk();
                    return true;
                case TRAIN:
                    if (trainAnim != 1) return true;
                    if (left || right) trainMove(right ? 1 : -1);
                    else if (ok && repeat == 0) trainOk();
                    else if (k == KeyEvent.KEYCODE_DPAD_DOWN && repeat == 0 && tPhase == 1) trainCancel();
                    return true;
                default:
                    if (left) { if (repeat == 0) holdL = true; }
                    else if (right) { if (repeat == 0) holdR = true; }
                    else if (ok && repeat == 0) fire();
                    return true;
            }
        }

        // ------------------------------------------------------------ 认字母

        private void learnOk() {
            letterSound(idx);
            bounceT = 0; beatT = 0;
            burst(800, 300, 8, PAL[idx % 8], true);
            if ((learned & (1 << idx)) == 0) {
                learned |= 1 << idx;
                prefs.edit().putInt("learned" + suf, learned).apply();
                addStar();
                pop(1050, 190, "+1 ⭐", Color.rgb(255, 213, 79), 50);
                int all = (1 << nL) - 1;
                if ((learned & all) == all) {
                    allT = 0;
                    sound(Sfx.WIN);
                    for (int i = 0; i < 40; i++) burst(200 + random.nextFloat() * 1200, 150 + random.nextFloat() * 300, 1, PAL[i % 8], true);
                }
            }
        }

        private int learnedCount() { int n = 0; for (int i = 0; i < nL; i++) if ((learned & (1 << i)) != 0) n++; return n; }

        // ------------------------------------------------------------ 大小写

        private void newMatch() {
            mN = baby ? 2 : 3;
            mUp = randLetter(mUp);
            int at = random.nextInt(mN);
            boolean byShape = mode == SHADOW || mode == PEEK;
            for (int i = 0; i < mN; i++) {
                if (i == at) { mCh[i] = mUp; continue; }
                int l, tries = 0;
                boolean dup;
                do {
                    l = randLetter(mUp);
                    dup = false;
                    for (int j = 0; j < i; j++) if (mCh[j] == l) dup = true;
                    if (byShape && !dup && tries < 80) {   // 和答案不同大类；尽量和别的干扰项也不同
                        if (SHAPE[l] == SHAPE[mUp]) dup = true;
                        else if (tries < 40) for (int j = 0; j < i; j++) if (SHAPE[mCh[j]] == SHAPE[l]) dup = true;
                    }
                    tries++;
                } while (dup);
                mCh[i] = l;
            }
            if (byShape) {   // 大字母的外框（相对基线、左对齐原点），每题量一次
                text.setTextSize(BIG);
                text.getTextBounds(UP[mUp], 0, 1, glyph);
                pkVar = random.nextInt(3);
            }
            for (int i = 0; i < 3; i++) { mOff[i] = false; mWob[i] = 0; }
            mCur = mN / 2; mChosen = -1; mInT = 0; mFlyT = 0; mWrong = false;
        }

        private float choiceX(int i) { float gap = mN == 2 ? 440 : 380; return W / 2 + (i - (mN - 1) / 2f) * gap; }

        private void matchOk() {
            if (mChosen >= 0 || mInT < 0.4f) return;
            if (mOff[mCur]) { mWob[mCur] = 0.6f; return; }
            if (mCh[mCur] == mUp) {
                mChosen = mCur; mFlyT = 0;
                if (!mWrong) firstOk++;
                addStar();
                sound(Sfx.GOOD);
                burst(choiceX(mCur), 680, 16, PAL[mUp % 8], true);
                nextT = mode == MATCH ? 1.5f : 1.9f;
            } else {
                mOff[mCur] = true; mWob[mCur] = 1; mWrong = true; wrongTotal++;
                sound(Sfx.TRY);
            }
        }

        // ------------------------------------------------------------ 小火车

        private float trainLeft() { return (W - (230 + tLen * 200)) / 2; }
        private float slotX(int i) { return trainLeft() + 230 + i * 200 + 100; }
        private float looseX(int i) { return W / 2 + (i - (nWag - 1) / 2f) * 240; }

        private void setTarget(Wagon w, float tx, float ty, float dur) {
            w.sx = w.x; w.sy = w.y; w.tx = tx; w.ty = ty; w.t = 0; w.dur = dur;
        }

        private void newTrain() {
            tLen = baby ? 3 : (q < 2 ? 4 : 5);
            tStart = random.nextInt(nL - tLen + 1);
            tGaps = baby ? 1 : (tLen == 4 && q == 0 ? 1 : 2);
            for (int i = 0; i < 6; i++) { tGap[i] = false; tSlotFull[i] = false; }
            int placed = 0;
            while (placed < tGaps) { int g = random.nextInt(tLen); if (!tGap[g]) { tGap[g] = true; placed++; } }
            nWag = 0;
            for (int i = 0; i < tLen; i++) if (tGap[i]) wag[nWag++].letter = tStart + i;
            if (!baby && q >= 2) {   // 后面几列多一节“捣蛋”车厢
                int l;
                do { l = random.nextInt(nL); } while (l >= tStart && l < tStart + tLen);
                wag[nWag++].letter = l;
            }
            for (int i = nWag - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = wag[i].letter; wag[i].letter = wag[j].letter; wag[j].letter = t; }
            for (int i = 0; i < nWag; i++) {
                Wagon w = wag[i];
                w.slot = -1; w.held = false; w.used = true; w.landing = false; w.wob = 0; w.sq = 0;
                w.x = looseX(i); w.y = LOOSE_Y + 320;
                setTarget(w, looseX(i), LOOSE_Y, 0.5f + i * 0.08f);
            }
            for (int i = nWag; i < wag.length; i++) wag[i].used = false;
            tFilled = 0; tPhase = 0; tCur = 0; tHeld = -1; tWrong = false;
            trainAnim = 0; trainT = 0;
        }

        private float trainOff() {
            if (trainAnim == 0) return -1500 * (1 - easeOutCubic(Math.min(1, trainT / 1.3f)));
            if (trainAnim == 2) return trainT < 0 ? 0 : 1900 * easeInCubic(Math.min(1, trainT / 1.6f));
            return 0;
        }

        private void trainMove(int d) {
            if (tPhase == 0) {
                int c = tCur;
                for (int step = 0; step < nWag; step++) {
                    c += d;
                    if (c < 0 || c >= nWag) return;
                    if (wag[c].slot < 0) { tCur = c; sound(Sfx.MOVE); return; }
                }
            } else {
                int c = tSlot;
                while (true) {
                    c += d;
                    if (c < 0 || c >= tLen) return;
                    if (tGap[c] && !tSlotFull[c]) { tSlot = c; sound(Sfx.MOVE); setTarget(wag[tHeld], slotX(tSlot), HELD_Y, 0.3f); return; }
                }
            }
        }

        private void trainOk() {
            if (tPhase == 0) {
                Wagon w = wag[tCur];
                if (w.slot >= 0 || w.t < 1) return;
                tHeld = tCur; w.held = true; tPhase = 1;
                tSlot = -1;
                for (int i = 0; i < tLen; i++) if (tGap[i] && !tSlotFull[i]) { tSlot = i; break; }
                setTarget(w, slotX(tSlot), HELD_Y, 0.4f);
                sound(Sfx.PICK);
                return;
            }
            Wagon w = wag[tHeld];
            if (w.letter == tStart + tSlot) {
                w.held = false; w.slot = tSlot; w.landing = true;
                setTarget(w, slotX(tSlot), TRACK_Y, 0.35f);
                tSlotFull[tSlot] = true; tFilled++;
                tHeld = -1; tPhase = 0;
                sound(Sfx.DROP);
                if (tFilled >= tGaps) {
                    if (!tWrong) firstOk++;
                    addStar();
                    trainAnim = 2; trainT = -0.7f;
                } else {
                    for (int i = 0; i < nWag; i++) if (wag[i].slot < 0) { tCur = i; break; }
                }
            } else {
                w.held = false; w.wob = 1;
                setTarget(w, looseX(tHeld), LOOSE_Y, 0.55f);
                tHeld = -1; tPhase = 0; tWrong = true; wrongTotal++;
                sound(Sfx.TRY);
            }
        }

        private void trainCancel() {
            Wagon w = wag[tHeld];
            w.held = false;
            setTarget(w, looseX(tHeld), LOOSE_Y, 0.45f);
            tHeld = -1; tPhase = 0;
            sound(Sfx.CLICK);
        }

        // ------------------------------------------------------------ 戳泡泡

        private void initPop() {
            for (Bubble b : bub) b.on = false;
            pTarget = -1;
            newTarget();
            needleX = W / 2; needleV = 0; dartOn = false; spawnT = 0.3f;
        }

        private void newTarget() {
            pTarget = randLetter(pTarget);
            targetT = 0;
            letterSound(pTarget);
        }

        private boolean targetAlive() {
            for (Bubble b : bub) if (b.on && b.popT < 0 && b.letter == pTarget && b.y > 320) return true;
            return false;
        }

        private void spawnBubble() {
            int alive = 0;
            Bubble free = null;
            for (Bubble b : bub) { if (b.on) alive++; else if (free == null) free = b; }
            if (free == null || alive >= (baby ? 7 : 9)) return;
            Bubble b = free;
            b.r = baby ? 82 : 72;
            float x = 0;
            for (int tries = 0; tries < 8; tries++) {
                x = 140 + random.nextFloat() * (W - 280);
                boolean clear = true;
                for (Bubble o : bub) if (o.on && o.y > 640 && Math.abs(o.bx - x) < b.r * 2.4f) clear = false;
                if (clear) break;
            }
            b.bx = x; b.x = x; b.y = H + b.r; b.age = 0; b.wob = 0; b.popT = -1;
            b.ph = random.nextFloat() * 6.28f;
            b.vy = -(baby ? 52 : 72 + q * 4);
            b.letter = (!targetAlive() || random.nextFloat() < 0.36f) ? pTarget : randLetter(pTarget);
            b.on = true;
        }

        private void fire() {
            if (dartOn || nextT > 0) return;
            dartOn = true; dartX = needleX; dartY = 760; hog.jump(0.6f);
            sound(Sfx.PICK);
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
            cardT = Math.min(1, cardT + dt / 0.38f);
            updateChars(dt);
            starPulse = Math.max(0, starPulse - dt * 3);
            shownStars += (stars - shownStars) * Math.min(1, dt * 8);
            if (Math.abs(stars - shownStars) < 0.5f) shownStars = stars;
            for (int i = 0; i < NM; i++) tileK[i] += ((state == TITLE && i == sel ? 1.12f : 1f) - tileK[i]) * Math.min(1, dt * 12);
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += b.grav * dt; b.vx *= 1 - dt * 1.5f;
                if (b.life <= 0) b.on = false;
            }
            for (Pop p : pops) { if (p.on) { p.age += dt; if (p.age >= p.life) p.on = false; } }
            if (state == DONE) doneT += dt;
            if (state != PLAY) return;
            if (nextT > 0) { nextT -= dt; if (nextT <= 0) { nextT = -1; nextQuestion(); if (state != PLAY) return; } }
            switch (mode) {
                case LEARN:
                    pos += (idx - pos) * Math.min(1, dt * 9);
                    if (Math.abs(idx - pos) < 0.001f) pos = idx;
                    bounceT += dt; beatT += dt; dropT += dt; allT += dt;
                    break;
                case TRAIN: updateTrain(dt); break;
                case POP: updatePop(dt); break;
                default: updateMatch(dt); break;
            }
        }

        private void updateMatch(float dt) {
            mInT += dt;
            if (mChosen >= 0) mFlyT += dt;
            for (int i = 0; i < mN; i++) {
                mWob[i] = Math.max(0, mWob[i] - dt * 1.6f);
                mSel[i] += ((i == mCur && mChosen < 0 ? 1.1f : 1f) - mSel[i]) * Math.min(1, dt * 14);
            }
            mCurX += (choiceX(mCur) - mCurX) * Math.min(1, dt * 14);
        }

        private void updateTrain(float dt) {
            trainT += dt;
            float off = trainOff();
            if (trainAnim == 0 && trainT >= 1.3f) { trainAnim = 1; trainT = 0; }
            if ((trainAnim == 0 || trainAnim == 2 && trainT > 0) && random.nextFloat() < dt * 9) smoke(trainLeft() + 60 + off, TRACK_Y - 130);
            if (trainAnim == 2 && trainT > -dt && trainT - dt <= 0) sound(Sfx.CHUG);
            if (trainAnim == 2 && trainT >= 1.6f) { nextQuestion(); return; }
            for (int i = 0; i < nWag; i++) {
                Wagon w = wag[i];
                w.wob = Math.max(0, w.wob - dt * 1.4f);
                w.sq = Math.max(0, w.sq - dt * 2.5f);
                if (w.t < 1) {
                    w.t = Math.min(1, w.t + dt / w.dur);
                    float e = w.held || w.landing ? easeInOutCubic(w.t) : easeOutBack(w.t);
                    w.x = w.sx + (w.tx - w.sx) * e;
                    w.y = w.sy + (w.ty - w.sy) * e;
                    if (w.t >= 1 && w.landing) {
                        w.landing = false; w.sq = 1;
                        burst(w.x, w.y + 40, 10, PAL[w.letter % 8], true);
                    }
                }
            }
            float tx, ty;
            if (tPhase == 1 && tHeld >= 0) { tx = slotX(tSlot); ty = HELD_Y - 120; }
            else { tx = looseX(tCur); ty = LOOSE_Y - 120; }
            curPX += (tx - curPX) * Math.min(1, dt * 12);
            curPY += (ty - curPY) * Math.min(1, dt * 12);
        }

        private void updatePop(float dt) {
            targetT += dt;
            float tv = ((holdR ? 1 : 0) - (holdL ? 1 : 0)) * (baby ? 720 : 860);
            needleV += (tv - needleV) * Math.min(1, dt * 7);
            needleX += needleV * dt;
            if (needleX < 90) { needleX = 90; needleV = 0; }
            if (needleX > W - 90) { needleX = W - 90; needleV = 0; }
            spawnT -= dt;
            if (spawnT <= 0) { spawnT = (baby ? 1.7f : 1.2f) * (targetAlive() ? 1 : 0.5f); spawnBubble(); }
            for (Bubble b : bub) {
                if (!b.on) continue;
                b.age += dt;
                if (b.popT >= 0) { b.popT += dt; if (b.popT > 0.4f) b.on = false; continue; }
                b.y += b.vy * dt;
                b.x = b.bx + (float) Math.sin(b.age * 1.3f + b.ph) * 22;
                b.wob = Math.max(0, b.wob - dt * 1.5f);
                if (b.y < 150) b.on = false;
            }
            if (dartOn) {
                dartY -= 1500 * dt;
                if (dartY < 160) dartOn = false;
                for (Bubble b : bub) {
                    if (!dartOn || !b.on || b.popT >= 0) continue;
                    float dx = b.x - dartX, dy = b.y - dartY;
                    if (dx * dx + dy * dy < (b.r + 12) * (b.r + 12)) {
                        dartOn = false;
                        if (b.letter == pTarget) {
                            b.popT = 0;
                            burst(b.x, b.y, 18, PAL[b.letter % 8], true);
                            addStar();
                            pop(b.x, b.y - b.r, "⭐", Color.rgb(255, 213, 79), 60);
                            sound(Sfx.POP);
                            hogHappyT = 0;
                            nextT = 0.7f;
                        } else {
                            b.wob = 1; wrongTotal++;
                            hogOopsT = 0; hog.poke();
                            sound(Sfx.TRY);
                        }
                    }
                }
            }
        }

        private Bit freeBit() { for (Bit b : bits) if (!b.on) return b; return null; }

        private void burst(float x, float y, int n, int color, boolean stars) {
            for (int i = 0; i < n; i++) {
                Bit b = freeBit();
                if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 180 + random.nextFloat() * 420;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 150;
                b.max = b.life = 0.6f + random.nextFloat() * 0.5f;
                b.color = i % 3 == 0 ? Color.rgb(255, 213, 79) : color;
                b.star = stars && i % 2 == 0; b.size = 10 + random.nextFloat() * 8; b.grav = 900; b.on = true;
            }
        }

        private void smoke(float x, float y) {
            Bit b = freeBit();
            if (b == null) return;
            b.x = x + (random.nextFloat() - 0.5f) * 16; b.y = y; b.vx = -60 - random.nextFloat() * 40; b.vy = -80 - random.nextFloat() * 40;
            b.max = b.life = 1.0f; b.color = Color.rgb(236, 239, 241); b.star = false; b.size = 18 + random.nextFloat() * 10; b.grav = -20; b.on = true;
        }

        private void pop(float x, float y, String s, int color, float size) {
            for (Pop p : pops) {
                if (p.on) continue;
                p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.age = 0; p.life = 1.0f; p.on = true;
                return;
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n1 = 7.5625f, d1 = 2.75f;
            if (t < 1 / d1) return n1 * t * t;
            if (t < 2 / d1) { t -= 1.5f / d1; return n1 * t * t + 0.75f; }
            if (t < 2.5 / d1) { t -= 2.25f / d1; return n1 * t * t + 0.9375f; }
            t -= 2.625f / d1; return n1 * t * t + 0.984375f;
        }
        /** 挤压回弹：t 从 0 到 1，返回在 0 附近衰减振荡的量（正 = 压扁）。 */
        private static float squash(float t) {
            if (t < 0 || t >= 1) return 0;
            return (float) Math.sin(t * Math.PI * 3) * (1 - t) * 0.22f;
        }

        // ------------------------------------------------------------ 绘制（整个场景画在 1600×900 的虚拟画布上）

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                sky = new LinearGradient(0, 0, 0, H, Color.rgb(179, 229, 252), Color.rgb(255, 249, 196), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            c.save();
            c.translate(X(0), Y(0));
            c.scale(s, s);
            drawBackground(c);
            if (state == TITLE) drawTitleDecor(c);
            else {
                switch (mode) {
                    case LEARN: drawLearn(c); break;
                    case MATCH: drawMatch(c); break;
                    case TRAIN: drawTrain(c); break;
                    case POP: drawPop(c); break;
                    case FIRST: drawFirst(c); break;
                    case SHADOW: drawShadow(c); break;
                    default: drawPeek(c); break;
                }
            }
            drawBits(c);
            drawPops(c);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
            c.restore();
        }

        private void drawBackground(Canvas c) {
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(-200, -200, W + 200, H + 200, paint);
            paint.setShader(null);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < 4; i++) {
                float cx = ((i * 450 + time * (12 + i * 4)) % 2000) - 200, cy = 110 + i % 2 * 70;
                c.drawCircle(cx, cy, 30, paint);
                c.drawCircle(cx + 36, cy - 14, 40, paint);
                c.drawCircle(cx + 78, cy, 30, paint);
                c.drawRect(cx, cy, cx + 78, cy + 30, paint);
            }
            paint.setColor(Color.rgb(197, 225, 165));
            path.reset();
            path.moveTo(-200, H + 200);
            for (float x = -200; x <= W + 200; x += 40) path.lineTo(x, 790 - 36 * (float) Math.abs(Math.sin(x / 300)));
            path.lineTo(W + 200, H + 200); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(174, 213, 129));
            c.drawRect(-200, 850, W + 200, H + 200, paint);
        }

        private void drawTitleDecor(Canvas c) {
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(110);
            for (int i = 0; i < 12; i++) {
                float x = ((i * 173 + time * 22 * (1 + i % 3)) % 1900) - 150;
                float y = 230 + (i * 97 % 520) + (float) Math.sin(time * 1.3f + i) * 22;
                text.setColor((PAL[i % 8] & 0x00FFFFFF) | 0x66000000);
                Emo.text(c, UP[(i * 7) % nL], x, y, text);
            }
        }

        // ---- 认字母

        private void drawLearn(Canvas c) {
            int lo = Math.max(0, (int) Math.floor(pos) - 2), hi = Math.min(nL - 1, (int) Math.ceil(pos) + 2);
            // 先画远的，再画近的
            for (int pass = 2; pass >= 0; pass--) {
                for (int i = lo; i <= hi; i++) {
                    float d = i - pos;
                    int ring = Math.round(Math.abs(d));
                    if (Math.min(ring, 2) != pass) continue;
                    float k = Math.max(0.55f, 1 - 0.25f * Math.abs(d));
                    drawLetterCard(c, i, W / 2 + d * 620, 440 + Math.abs(d) * 30, k, Math.abs(d) < 0.5f);
                }
            }
            // 底部进度条：每个字母一个小圆，学会的点亮
            float gap = Math.min(110, 1480f / nL), rad = Math.min(24, gap * 0.42f), x0 = W / 2 - gap * (nL - 1) / 2;
            text.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < nL; i++) {
                boolean on = (learned & (1 << i)) != 0;
                float x = x0 + i * gap, y = 835;
                float k = i == idx ? 1.25f + 0.06f * (float) Math.sin(time * 6) : 1;
                if (allT < 1.5f) k += 0.4f * squash(Math.max(0, allT * 1.2f - i * 0.03f));
                paint.setColor(on ? PAL[i % 8] : Color.argb(110, 255, 255, 255));
                c.drawCircle(x, y, rad * k, paint);
                if (i == idx) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(x, y, rad * k + 5, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                text.setTextSize(rad * 1.2f * k);
                text.setColor(on ? Color.WHITE : Color.rgb(120, 144, 156));
                Emo.text(c, UP[i], x, y + rad * 0.42f * k, text);
            }
            // 左右小箭头提示
            float bob = (float) Math.sin(time * 4) * 8;
            text.setTextSize(64);
            text.setColor(Color.argb(idx > 0 ? 200 : 50, 255, 255, 255));
            Emo.text(c, "◀", 90 - bob, 470, text);
            text.setColor(Color.argb(idx < nL - 1 ? 200 : 50, 255, 255, 255));
            Emo.text(c, "▶", W - 90 + bob, 470, text);
        }

        private void drawLetterCard(Canvas c, int i, float cx, float cy, float k, boolean front) {
            c.save();
            c.translate(cx, cy);
            c.scale(k, k);
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(-272, -292, 288, 312);
            c.drawRoundRect(rect, 44, 44, paint);
            orect(c, -280, -300, 280, 300, 44, Color.rgb(255, 253, 231));
            int col = PAL[i % 8];
            paint.setColor((col & 0x00FFFFFF) | 0x33000000);
            rect.set(-280, -300, 280, -20);
            c.drawRoundRect(rect, 44, 44, paint);
            // 大小写字母：按 OK 时先后跳一下，再挤压回弹
            float bt = front ? bounceT : 9;
            text.setTextAlign(Paint.Align.CENTER);
            for (int part = 0; part < 2; part++) {
                float t = (bt - part * 0.14f) / 0.6f;
                float sq = squash(t);
                float hop = t > 0 && t < 0.5f ? (float) Math.sin(t / 0.5f * Math.PI) * 40 : 0;
                float lx = part == 0 ? -95 : 105, base = -60;
                c.save();
                c.translate(0, -hop);
                c.scale(1 + sq, 1 - sq, lx, base);
                text.setTextSize(part == 0 ? 230 : 200);
                text.setColor(Color.argb(60, 0, 0, 0));
                Emo.text(c, part == 0 ? UP[i] : LO[i], lx + 6, base + 6, text);
                text.setColor(part == 0 ? col : darker(col));
                Emo.text(c, part == 0 ? UP[i] : LO[i], lx, base, text);
                c.restore();
            }
            // 节奏小圆点：跟着哔声一个个跳
            int n = Sfx.beats(i);
            for (int b = 0; b < n; b++) {
                float st = front ? beatT - Sfx.beatAt(i, b) : 9;
                float pk = st >= 0 && st < 0.3f ? (float) Math.sin(st / 0.3f * Math.PI) : 0;
                paint.setColor(pk > 0 ? col : Color.argb(90, 120, 144, 156));
                c.drawCircle((b - (n - 1) / 2f) * 46, -2, 11 + 9 * pk, paint);
            }
            // 物品：翻到时从上面掉下来弹几下，按 OK 时挤压回弹
            float dt = front ? dropT : 9;
            float fall = dt < 0.7f ? (1 - easeOutBounce(dt / 0.7f)) * -180 : 0;
            float osq = squash(bt / 0.6f);
            c.save();
            c.translate(0, fall);
            c.scale(1 + osq, 1 - osq, 0, 225);
            obj(c, i, 0, 120, 100);
            c.restore();
            text.setTextSize(42);
            text.setColor(Color.rgb(84, 110, 122));
            Emo.text(c, WL[i], 0, 272, text);
            if ((learned & (1 << i)) != 0) {
                text.setTextSize(52);
                text.setColor(Color.rgb(255, 193, 7));
                Emo.text(c, "★", 228, -236, text);
            }
            c.restore();
        }

        private static int darker(int col) {
            return Color.rgb((int) (Color.red(col) * 0.7f), (int) (Color.green(col) * 0.7f), (int) (Color.blue(col) * 0.7f));
        }

        // ---- 大小写

        private void drawMatch(Canvas c) {
            if (mUp < 0) return;
            float in = easeOutBack(Math.min(1, mInT / 0.45f));
            int col = PAL[mUp % 8];
            // 气球（大写）
            float bx = 560, by = 300 + (float) Math.sin(time * 2) * 10;
            c.save();
            c.scale(in, in, bx, by);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4); paint.setColor(Color.rgb(120, 144, 156));
            path.reset(); path.moveTo(bx, by + 150); path.quadTo(bx - 30, by + 220, bx + 10, by + 290);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            path.reset(); path.moveTo(bx - 16, by + 162); path.lineTo(bx + 16, by + 162); path.lineTo(bx, by + 144); path.close();
            paint.setColor(Toon.OUTLINE);
            rect.set(bx - 134, by - 154, bx + 134, by + 154);
            c.drawOval(rect, paint);
            paint.setStyle(Paint.Style.FILL_AND_STROKE); paint.setStrokeWidth(8); paint.setStrokeJoin(Paint.Join.ROUND);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(col);
            rect.set(bx - 130, by - 150, bx + 130, by + 150);
            c.drawOval(rect, paint);
            c.drawPath(path, paint);
            paint.setColor(Color.argb(45, 40, 20, 40));   // 下面暗一点
            rect.set(bx - 110, by + 40, bx + 110, by + 146);
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(bx - 90, by - 110, bx - 50, by - 40);
            c.drawOval(rect, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(210);
            text.setColor(Color.WHITE);
            Emo.text(c, UP[mUp], bx, by + 75, text);
            c.restore();
            // 提示图
            float ik = easeOutBack(Math.min(1, Math.max(0, mInT - 0.15f) / 0.45f));
            c.save();
            c.scale(ik, ik, 1150, 300);
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(1150, 300, 140, paint);
            obj(c, mUp, 1150, 300, 105);
            c.restore();
            drawChoices(c);
        }

        /** 下面的几个选项 + 选择箭头（大小写和三种新玩法共用）。 */
        private void drawChoices(Canvas c) {
            for (int i = 0; i < mN; i++) {
                float t = Math.max(0, Math.min(1, (mInT - 0.2f - i * 0.08f) / 0.45f));
                if (t <= 0) continue;
                float e = easeOutBack(t);
                float cx = choiceX(i), cy = 680 + (1 - e) * 300;
                float k = mSel[i];
                float rot = 0;
                if (mWob[i] > 0) rot = (float) Math.sin(mWob[i] * 22) * 10 * mWob[i];
                if (mChosen >= 0) {
                    if (i == mChosen && mode != MATCH) {   // 原地挤压回弹一下
                        float sq = squash(mFlyT / 0.6f);
                        c.save();
                        c.scale(1 + sq, 1 - sq, cx, cy + 125);
                        drawChoice(c, i, cx, cy, 1.1f, 0, true);
                        c.restore();
                        continue;
                    } else if (i == mChosen) {   // 飞到气球旁边，凑成 “Aa”
                        float f = easeInOutCubic(Math.min(1, mFlyT / 0.6f));
                        cx += (850 - cx) * f; cy += (300 - cy) * f;
                        float sq = squash((mFlyT - 0.6f) / 0.5f);
                        k = 1.1f - 0.1f * f;
                        c.save();
                        c.scale(1 + sq, 1 - sq, cx, cy + 125);
                        drawChoice(c, i, cx, cy, k, rot, true);
                        c.restore();
                        continue;
                    } else {
                        float f = easeInCubic(Math.min(1, mFlyT / 0.5f));
                        cy += 420 * f;
                    }
                }
                drawChoice(c, i, cx, cy, k, rot, false);
            }
            // 选择框跟着光标滑过去
            if (mChosen < 0 && mInT > 0.4f) {
                float bob = (float) Math.sin(time * 5) * 8;
                text.setTextSize(70);
                text.setColor(Color.rgb(255, 152, 0));
                Emo.text(c, "▲", mCurX, 880 - bob, text);
            }
        }

        // ---- 首字母

        private void drawFirst(Canvas c) {
            if (mUp < 0) return;
            int col = PAL[mUp % 8];
            // 左边：一样东西
            float ik = easeOutBack(Math.min(1, mInT / 0.45f));
            float ocx = 480, ocy = 300 + (float) Math.sin(time * 2) * 8;
            c.save();
            c.scale(ik, ik, ocx, ocy);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(ocx, ocy, 170, paint);
            obj(c, mUp, ocx, ocy, 120);
            c.restore();
            // 右边：英文单词 + 中文，首字母淡淡的放在框里，答对后变色、变大
            float wk = easeOutBack(Math.max(0, Math.min(1, (mInT - 0.12f) / 0.45f)));
            float size = 124;
            text.setTextSize(size);
            float fw = text.measureText(WF[mUp]), rw = text.measureText(WR[mUp]);
            float fit = Math.min(1, 700 / (fw + rw + 40));
            size *= fit; fw *= fit; rw *= fit;
            text.setTextSize(size);
            float wcx = 1090, base = 310, mid = base - size * 0.36f;
            float g = mChosen >= 0 ? easeOutBack(Math.min(1, mFlyT / 0.5f)) : 0;
            float gap = 18 + fw * 0.28f * g;
            float x0 = wcx - (fw + gap + rw) / 2, fcx = x0 + fw / 2;
            c.save();
            c.scale(wk, wk, wcx, mid);
            ui.panel(c, wcx - 390, base - size - 40, wcx + 390, base + 130, 40, Color.argb(235, 255, 255, 255));
            if (mChosen < 0) {   // 首字母的框：一闪一闪
                float pulse = (float) Math.sin(time * 5) * 0.5f + 0.5f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7);
                paint.setColor(Color.argb((int) (140 + 110 * pulse), 255, 152, 0));
                rect.set(fcx - fw / 2 - 16, base - size * 0.84f, fcx + fw / 2 + 16, base + size * 0.12f);
                c.drawRoundRect(rect, 22, 22, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {             // 答对：后面冒出一圈黄色光
                paint.setColor(Color.argb(160, 255, 224, 130));
                c.drawCircle(fcx, mid, size * 0.78f * g, paint);
            }
            float fk = 1 + 0.5f * g;
            c.save();
            c.scale(fk, fk, fcx, mid);
            text.setTextAlign(Paint.Align.CENTER);
            if (mChosen >= 0) {
                text.setColor(Color.argb(60, 0, 0, 0));
                Emo.text(c, WF[mUp], fcx + 4, base + 4, text);
            }
            text.setColor(mChosen >= 0 ? col : (col & 0x00FFFFFF) | 0x50000000);
            Emo.text(c, WF[mUp], fcx, base, text);
            c.restore();
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(Color.rgb(69, 90, 100));
            Emo.text(c, WR[mUp], x0 + fw + gap, base, text);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(64);
            text.setColor(Color.rgb(120, 144, 156));
            Emo.text(c, Objs.CN[mUp], wcx, base + 95, text);
            c.restore();
            drawChoices(c);
        }

        // ---- 字母影子

        private void drawShadow(Canvas c) {
            if (mUp < 0) return;
            int col = PAL[mUp % 8];
            float ik = easeOutBack(Math.min(1, mInT / 0.45f));
            float cx = W / 2, cy = 310;
            float base = cy - (glyph.top + glyph.bottom) / 2f, lx = cx - (glyph.left + glyph.right) / 2f;
            c.save();
            c.scale(ik, ik, cx, cy);
            ui.panel(c, cx - 340, 110, cx + 340, 520, 44, Color.rgb(255, 243, 205));
            paint.setColor(Color.argb(170, 255, 255, 255));   // 一圈亮光，影子投在里面
            c.drawCircle(cx, cy, 185, paint);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(BIG);
            // 黑影子：同一个字形，深色，往右歪一点
            float g = mChosen >= 0 ? Math.min(1, mFlyT / 0.5f) : 0;
            c.save();
            c.translate(lx + 16 - 0.1f * glyph.height(), base + 4);   // 歪过去以后整体还在中间
            c.skew(-0.2f, 0);
            text.setColor(Color.argb((int) (235 - 120 * easeOutCubic(g)), 55, 46, 66));
            Emo.text(c, UP[mUp], 0, 0, text);
            c.restore();
            if (mChosen < 0) {   // 一个小问号在旁边晃
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(90);
                text.setColor(Color.rgb(255, 152, 0));
                c.save();
                c.rotate((float) Math.sin(time * 3) * 12, cx + 260, 200);
                Emo.text(c, "?", cx + 260, 230, text);
                c.restore();
            } else {             // 答对：彩色字母弹出来站在影子前面
                float e = easeOutBack(g), sq = squash((mFlyT - 0.5f) / 0.5f);
                c.save();
                c.translate(lx - 14, base - 6);
                float gx = (glyph.left + glyph.right) / 2f;
                c.scale(e * (1 + sq), e * (1 - sq), gx, 0);
                text.setStyle(Paint.Style.STROKE);
                text.setStrokeWidth(14);
                text.setStrokeJoin(Paint.Join.ROUND);
                text.setColor(Toon.OUTLINE);
                Emo.text(c, UP[mUp], 0, 0, text);
                text.setStyle(Paint.Style.FILL);
                text.setColor(col);
                Emo.text(c, UP[mUp], 0, 0, text);
                c.restore();
            }
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
            drawChoices(c);
        }

        // ---- 字母躲猫猫

        private void drawPeek(Canvas c) {
            if (mUp < 0) return;
            int col = PAL[mUp % 8];
            float ik = easeOutBack(Math.min(1, mInT / 0.45f));
            float cx = W / 2, cy = 330;
            float gw = glyph.width(), gh = glyph.height(), gcx = (glyph.left + glyph.right) / 2f;
            float vis = (baby ? 0.1f : 0) + (pkVar == 0 ? 0.45f : 0.5f);   // 露出来的比例
            float lt = mChosen >= 0 ? Math.min(1, mFlyT / 0.55f) : 0;
            float e = mChosen >= 0 ? easeOutBack(lt) : 0;
            float sq = mChosen >= 0 ? squash((mFlyT - 0.55f) / 0.5f) : 0;
            float hop = (float) Math.sin(lt * Math.PI) * 50;
            float lx = cx - gcx, base, edge = 0;
            c.save();
            c.scale(ik, ik, cx, cy);
            c.save();
            if (pkVar == 0) {   // 草丛在下面：露出上半截，答对往上蹦出来
                float top = 370;
                // 鼓包最高处大约在 top - 40，露出来的部分从那里往上算
                base = top - 40 - vis * gh - glyph.top - (gh * (1 - vis) + 15) * e;
                rect.set(-200, -200, W + 200, top + 30);
            } else {            // 云朵挡住一边：露出另一边，答对往外蹦出来
                float dir = pkVar == 1 ? 1 : -1;
                base = cy - (glyph.top + glyph.bottom) / 2f - hop;
                edge = cx + dir * (vis - 0.5f) * gw;
                lx -= dir * (gw * (1 - vis) + 60) * e;
                if (dir > 0) rect.set(-200, -200, edge + 12, H + 200);
                else rect.set(edge - 12, -200, W + 200, H + 200);
            }
            c.clipRect(rect);
            c.translate(lx, base);
            c.scale(1 + sq, 1 - sq, gcx, 0);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(BIG);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(14);
            text.setStrokeJoin(Paint.Join.ROUND);
            text.setColor(Toon.OUTLINE);
            Emo.text(c, UP[mUp], 0, 0, text);
            text.setStyle(Paint.Style.FILL);
            text.setColor(col);
            Emo.text(c, UP[mUp], 0, 0, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
            if (pkVar == 0) drawBush(c, cx, 370, 1);
            else drawCloudCover(c, edge, cy, pkVar == 1 ? 1 : -1);
            c.restore();
            drawChoices(c);
        }

        /** 一丛圆滚滚的草丛：top 是上沿（鼓包中心那条线），k 缩放。 */
        private void drawBush(Canvas c, float cx, float top, float k) {
            c.save();
            c.translate(cx, top);
            c.scale(k, k);
            for (int pass = 0; pass < 2; pass++) {
                float o = pass == 0 ? 6 : 0;
                paint.setColor(pass == 0 ? Toon.OUTLINE : Color.rgb(102, 187, 106));
                rect.set(-330 - o, 20 - o, 330 + o, 190 + o);
                c.drawRoundRect(rect, 60 + o, 60 + o, paint);
                for (int i = 0; i < 8; i++) c.drawCircle(-280 + i * 80, 30 + (i % 2) * 6, (i % 2 == 0 ? 72 : 62) + o, paint);
            }
            paint.setColor(Color.rgb(67, 160, 71));   // 下面暗一点
            rect.set(-320, 120, 320, 186);
            c.drawRoundRect(rect, 40, 40, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));   // 高光
            for (int i = 0; i < 8; i += 2) c.drawCircle(-300 + i * 80, 4, 18, paint);
            paint.setColor(Color.rgb(255, 138, 128));   // 小花
            for (int i = 0; i < 4; i++) c.drawCircle(-220 + i * 150, 95 + (i % 2) * 30, 12, paint);
            paint.setColor(Color.rgb(255, 241, 118));
            for (int i = 0; i < 4; i++) c.drawCircle(-220 + i * 150, 95 + (i % 2) * 30, 5, paint);
            c.restore();
        }

        /** 一大朵云，从 edge 往 dir 方向铺开，挡住字母的一边。 */
        private void drawCloudCover(Canvas c, float edge, float cy, float dir) {
            float near = edge + dir * 40, far = edge + dir * 540;
            float l = Math.min(near, far), r = Math.max(near, far);
            for (int pass = 0; pass < 2; pass++) {
                float o = pass == 0 ? 6 : 0;
                paint.setColor(pass == 0 ? Toon.OUTLINE : Color.WHITE);
                rect.set(l - o, cy - 175 - o, r + o, cy + 175 + o);
                c.drawRoundRect(rect, 90 + o, 90 + o, paint);
                for (int i = 0; i < 5; i++) c.drawCircle(edge + dir * 52, cy - 150 + i * 75, (i % 2 == 0 ? 66 : 58) + o, paint);
                for (int i = 0; i < 4; i++) c.drawCircle(edge + dir * (150 + i * 110), cy - 175, (i % 2 == 0 ? 80 : 64) + o, paint);
            }
            paint.setColor(Color.rgb(227, 242, 253));   // 下面一点淡蓝
            rect.set(l + 30, cy + 110, r - 20, cy + 170);
            c.drawRoundRect(rect, 30, 30, paint);
            // 云朵的笑脸：眯眯眼 + 小腮红
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Toon.OUTLINE);
            for (int k = 0; k < 2; k++) {
                float ex = edge + dir * (220 + k * 130);
                rect.set(ex - 22, cy - 22, ex + 22, cy + 14);
                c.drawArc(rect, 200, 140, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(200, 255, 205, 210));
            c.drawCircle(edge + dir * 190, cy + 40, 22, paint);
            c.drawCircle(edge + dir * 380, cy + 40, 22, paint);
        }

        private void drawChoice(Canvas c, int i, float cx, float cy, float k, float rot, boolean good) {
            c.save();
            c.translate(cx, cy);
            c.rotate(rot);
            c.scale(k, k);
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(-118, -112, 132, 138);
            c.drawRoundRect(rect, 36, 36, paint);
            orect(c, -125, -125, 125, 125, 36, mOff[i] ? Color.rgb(236, 239, 241) : Color.WHITE);
            if ((i == mCur && mChosen < 0) || good) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(10);
                paint.setColor(good ? Color.rgb(102, 187, 106) : Color.rgb(255, 152, 0));
                c.drawRoundRect(rect, 36, 36, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(mode == MATCH ? 190 : 170);
            text.setColor(mOff[i] ? Color.rgb(176, 190, 197) : good || mode != MATCH ? PAL[mCh[i] % 8] : Color.rgb(55, 71, 79));
            Emo.text(c, mode == MATCH ? LO[mCh[i]] : UP[mCh[i]], 0, mode == MATCH ? 62 : 60, text);
            c.restore();
        }

        // ---- 小火车

        private void drawTrain(Canvas c) {
            float off = trainOff();
            // 铁轨
            paint.setColor(Color.rgb(141, 110, 99));
            for (float x = -40; x < W + 40; x += 60) c.drawRect(x, TRACK_Y + 70, x + 30, TRACK_Y + 84, paint);
            paint.setColor(Color.rgb(120, 144, 156));
            c.drawRect(-200, TRACK_Y + 66, W + 200, TRACK_Y + 72, paint);
            float bump = trainAnim != 1 ? (float) Math.abs(Math.sin(time * 14)) * 4 : 0;
            // 车头
            drawEngine(c, trainLeft() + off, TRACK_Y - bump);
            // 车厢 / 空位
            for (int i = 0; i < tLen; i++) {
                float cx = slotX(i) + off;
                // 车钩
                paint.setColor(Color.rgb(84, 110, 122));
                c.drawRect(cx - 110, TRACK_Y + 20, cx - 80, TRACK_Y + 30, paint);
                if (!tGap[i]) drawWagon(c, cx, TRACK_Y - bump, tStart + i, 0, 0, false);
                else if (!tSlotFull[i]) drawGap(c, cx, TRACK_Y, tPhase == 1 && i == tSlot);
            }
            // 放进去的、地上的、拿在手里的车厢
            for (int i = 0; i < nWag; i++) {
                Wagon w = wag[i];
                if (w.held) continue;
                float x = w.x, y = w.y;
                if (w.slot >= 0) { x += off; y -= bump; }
                else if (trainAnim == 2 && trainT > 0) y += 500 * easeInCubic(Math.min(1, trainT / 1.0f));   // 剩下的捣蛋车厢退场
                drawWagon(c, x, y, w.letter, w.wob, w.sq, false);
            }
            if (tHeld >= 0) {
                Wagon w = wag[tHeld];
                drawWagon(c, w.x, w.y + (float) Math.sin(time * 4) * 8, w.letter, w.wob, w.sq, true);
            }
            if (trainAnim == 1) {
                float bob = (float) Math.sin(time * 5) * 10;
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(70);
                text.setColor(Color.rgb(255, 152, 0));
                Emo.text(c, "▼", curPX, curPY + bob, text);
            }
        }

        private void drawEngine(Canvas c, float l, float y) {
            orect(c, l + 40, y - 130, l + 80, y - 50, 4, Color.rgb(84, 110, 122));
            orect(c, l + 30, y - 145, l + 90, y - 125, 8, Color.rgb(84, 110, 122));
            orect(c, l + 120, y - 150, l + 220, y - 40, 16, Color.rgb(198, 40, 40));
            orect(c, l + 10, y - 60, l + 220, y + 45, 20, Color.rgb(229, 57, 53));
            paint.setColor(Color.argb(90, 255, 255, 255));
            rect.set(l + 24, y - 52, l + 200, y - 42);
            c.drawRoundRect(rect, 5, 5, paint);
            paint.setColor(Color.argb(50, 40, 20, 40));
            rect.set(l + 10, y + 22, l + 220, y + 45);
            c.drawRoundRect(rect, 12, 12, paint);
            // 驾驶室窗户里的小司机
            orect(c, l + 140, y - 130, l + 200, y - 80, 10, Color.rgb(225, 245, 254));
            c.save();
            rect.set(l + 140, y - 130, l + 200, y - 80);
            c.clipRect(rect);
            driver.draw(c, l + 170, y - 18, 116);
            c.restore();
            ocirc(c, l + 18, y - 10, 12, Color.rgb(255, 235, 59));
            float spin = time * (trainAnim == 1 ? 0 : 600);
            for (int k = 0; k < 3; k++) {
                float wx = l + 50 + k * 65;
                ocirc(c, wx, y + 52, 24, Color.rgb(55, 71, 79));
                paint.setColor(Color.rgb(176, 190, 197));
                c.drawCircle(wx, y + 52, 9, paint);
                paint.setStrokeWidth(4);
                double a = Math.toRadians(spin + k * 40);
                c.drawLine(wx, y + 52, wx + (float) Math.cos(a) * 20, y + 52 + (float) Math.sin(a) * 20, paint);
                paint.setColor(Color.rgb(55, 71, 79));
            }
        }

        private void drawWagon(Canvas c, float cx, float cy, int letter, float wob, float sq, boolean held) {
            if (held) {   // 拿在手里：轨道上投一个淡淡的影子
                paint.setColor(Color.argb(40, 0, 0, 0));
                rect.set(cx - 70, TRACK_Y + 60, cx + 70, TRACK_Y + 80);
                c.drawOval(rect, paint);
            }
            int col = PAL[letter % 8];
            c.save();
            if (wob > 0) c.rotate((float) Math.sin(wob * 24) * 9 * wob, cx, cy + 50);
            float q2 = squash(1 - sq);
            if (sq > 0) c.scale(1 + q2, 1 - q2, cx, cy + 70);
            paint.setColor(Color.argb(45, 0, 0, 0));
            rect.set(cx - 76, cy - 48, cx + 88, cy + 52);
            c.drawRoundRect(rect, 18, 18, paint);
            orect(c, cx - 82, cy - 56, cx + 82, cy + 46, 18, col);
            paint.setColor(darker(col));
            rect.set(cx - 82, cy + 22, cx + 82, cy + 46);
            c.drawRoundRect(rect, 12, 12, paint);
            paint.setColor(Color.WHITE);
            rect.set(cx - 56, cy - 48, cx + 56, cy + 18);
            c.drawRoundRect(rect, 14, 14, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(80);
            text.setColor(col);
            Emo.text(c, UP[letter], cx, cy + 12, text);
            ocirc(c, cx - 46, cy + 54, 20, Color.rgb(55, 71, 79));
            ocirc(c, cx + 46, cy + 54, 20, Color.rgb(55, 71, 79));
            paint.setColor(Color.rgb(176, 190, 197));
            c.drawCircle(cx - 46, cy + 54, 7, paint);
            c.drawCircle(cx + 46, cy + 54, 7, paint);
            c.restore();
        }

        private void drawGap(Canvas c, float cx, float cy, boolean hot) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6);
            float pulse = hot ? (float) Math.sin(time * 6) * 0.5f + 0.5f : 0;
            paint.setColor(hot ? Color.argb((int) (160 + 90 * pulse), 255, 152, 0) : Color.argb(150, 255, 255, 255));
            rect.set(cx - 82, cy - 56, cx + 82, cy + 46);
            c.drawRoundRect(rect, 18, 18, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(hot ? 90 : 50, 255, 255, 255));
            c.drawRoundRect(rect, 18, 18, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(80);
            text.setColor(Color.argb(170, 255, 255, 255));
            Emo.text(c, "?", cx, cy + 22, text);
            paint.setColor(Color.argb(90, 55, 71, 79));
            c.drawCircle(cx - 46, cy + 54, 20, paint);
            c.drawCircle(cx + 46, cy + 54, 20, paint);
        }

        // ---- 戳泡泡

        private void drawPop(Canvas c) {
            // 泡泡
            text.setTextAlign(Paint.Align.CENTER);
            for (Bubble b : bub) {
                if (!b.on) continue;
                float fade = Math.max(0, Math.min(1, (b.y - 150) / 120));
                if (b.popT >= 0) {   // 破掉：一圈往外扩、淡出
                    float p = b.popT / 0.4f;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(8 * (1 - p));
                    paint.setColor((PAL[b.letter % 8] & 0x00FFFFFF) | ((int) (255 * (1 - p)) << 24));
                    c.drawCircle(b.x, b.y, b.r * (1 + 0.7f * easeOutCubic(p)), paint);
                    paint.setStyle(Paint.Style.FILL);
                    continue;
                }
                float k = easeOutBack(Math.min(1, b.age / 0.4f));
                float wx = 1 + (float) Math.sin(b.wob * 20) * 0.14f * b.wob, wy = 1 - (float) Math.sin(b.wob * 20) * 0.14f * b.wob;
                c.save();
                c.translate(b.x, b.y);
                c.scale(k * wx, k * wy);
                int a = (int) (170 * fade);
                paint.setColor((PAL[b.letter % 8] & 0x00FFFFFF) | (a << 24));
                c.drawCircle(0, 0, b.r, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5);
                paint.setColor(Color.argb((int) (220 * fade), 255, 255, 255));
                c.drawCircle(0, 0, b.r, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb((int) (150 * fade), 255, 255, 255));
                rect.set(-b.r * 0.6f, -b.r * 0.7f, -b.r * 0.2f, -b.r * 0.4f);
                c.drawOval(rect, paint);
                text.setTextSize(b.r * 1.15f);
                text.setColor(Color.argb((int) (255 * fade), 255, 255, 255));
                Emo.text(c, UP[b.letter], 0, b.r * 0.4f, text);
                c.restore();
            }
            // 小星星
            if (dartOn) {
                for (int k = 3; k >= 0; k--) {
                    text.setTextSize(50 - k * 8);
                    text.setColor(Color.argb(255 - k * 55, 255, 213, 79));
                    Emo.text(c, "★", dartX, dartY + k * 34 + 16, text);
                }
            }
            // 瞄准线
            paint.setColor(Color.argb(45, 255, 255, 255));
            for (float y = 740; y > 260; y -= 40) c.drawCircle(needleX, y, 5, paint);
            drawHog(c, needleX, 850);
            // 要找的字母
            float tk = easeOutBack(Math.min(1, targetT / 0.45f));
            c.save();
            c.scale(tk, tk, W / 2, 175);
            ui.panel(c, W / 2 - 210, 105, W / 2 + 210, 245, 40, Color.WHITE);
            int col = PAL[pTarget % 8];
            ocirc(c, W / 2 - 110, 175, 56, col);
            text.setTextSize(84);
            text.setColor(Color.WHITE);
            Emo.text(c, UP[pTarget], W / 2 - 110, 205, text);
            text.setTextSize(64);
            text.setColor(Color.rgb(120, 144, 156));
            Emo.text(c, "=", W / 2, 197, text);
            obj(c, pTarget, W / 2 + 110, 175, 56);
            c.restore();
        }

        private void drawHog(Canvas c, float x, float y) {
            float lean = Math.max(-1, Math.min(1, needleV / 860f));
            c.save();
            c.translate(x, y);
            c.rotate(lean * 8, 0, 60);
            // 头顶的针
            orect(c, -4, -156, 4, -80, 3, Color.rgb(176, 190, 197));
            ocirc(c, 0, -160, 10, Color.rgb(255, 213, 79));
            // 背上的刺
            path.reset();
            for (int k = 0; k <= 12; k++) {
                double a = Math.PI + k * Math.PI / 12;
                float r1 = k % 2 == 0 ? 100 : 80;
                float px = (float) Math.cos(a) * r1, py = (float) Math.sin(a) * r1 * 0.95f - 20;
                if (k == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(9);
            paint.setColor(Toon.OUTLINE);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(121, 85, 72));
            c.drawPath(path, paint);
            hog.draw(c, 0, 60, 215);
            c.restore();
        }

        // ---- 粒子、飘字

        private void drawBits(Canvas c) {
            text.setTextAlign(Paint.Align.CENTER);
            for (Bit b : bits) {
                if (!b.on) continue;
                float f = Math.min(1, b.life / b.max * 1.5f);
                int a = (int) (255 * f);
                if (b.star) {
                    text.setTextSize(b.size * 2.6f);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    Emo.text(c, "★", b.x, b.y + b.size, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | ((int) (a * 0.85f) << 24));
                    c.drawCircle(b.x, b.y, b.size * (b.grav < 0 ? 2 - f : 1), paint);
                }
            }
        }

        private void drawPops(Canvas c) {
            text.setTextAlign(Paint.Align.CENTER);
            for (Pop p : pops) {   // 飘字：弹出 → 减速上浮 → 淡出
                if (!p.on) continue;
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size);
                c.save();
                c.scale(k, k, p.x, y);
                text.setColor(Color.argb((int) (a * 0.4f), 0, 0, 0));
                Emo.text(c, p.s, p.x + 3, y + 3, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                Emo.text(c, p.s, p.x, y, text);
                c.restore();
            }
        }

        // ---- HUD

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            int si = Math.round(shownStars);
            if (si != shownStarsInt) { shownStarsInt = si; starStr = "星星 " + si; }
            ui.pill(c, 40, 22, 300, "⭐", starStr, 0xFFFF9F43, starPulse);
            if (baby) ui.pill(c, 40, 100, 290, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            if (mode == LEARN) {
                ui.pill(c, W - 40 - 260, 22, 260, "📖", learnedCount() + "/" + nL, 0xFF42A5F5, 0);
                return;
            }
            // 本轮进度：一排小圆点，位置固定
            float gap = 46, x0 = W - 60 - (qTotal - 1) * gap, cy = 54;
            ui.panel(c, x0 - 34, cy - 32, W - 26, cy + 32, 32, 0xFF5C6BC0);
            for (int i = 0; i < qTotal; i++) {
                float x = x0 + i * gap;
                boolean done = i < q || (i == q && nextT > 0) || (mode == TRAIN && i == q && trainAnim == 2);
                float k = i == q && !done ? 1 + 0.15f * (float) Math.sin(time * 6) : 1;
                if (done || i == q) ocirc(c, x, cy, 13 * k, done ? Color.rgb(255, 213, 79) : Color.WHITE);
                else { paint.setColor(Color.argb(110, 255, 255, 255)); c.drawCircle(x, cy, 13, paint); }
            }
        }

        // ---- 卡片

        private void drawCard(Canvas c) {
            float t = Math.max(0, cardT) * 0.38f;
            float cx = W / 2;
            if (state == TITLE) {
                ui.beginCard(c, t, 1540, 720, 0xFFFB8C00);
                drawTitleCard(c, cx, H / 2 - 360);
                ui.endCard(c);
            } else if (state == PAUSE) {
                float top = H / 2 - 280;
                ui.beginCard(c, t, 900, 560, 0xFF42A5F5);
                ui.title(c, "休息一下", cx, top + 130, 80, 0xFF1E88E5);
                tile(c, cx - 230, top + 300, 0.8f, false, mode);
                ui.button(c, cx + 130, top + 258, 300, 76, "OK ▶ 继续", 0xFF4CAF50, 1);
                ui.button(c, cx + 130, top + 352, 300, 76, "◀ 换个玩法", 0xFF42A5F5, 0);
                ui.hints(c, top + 480, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), "返回 退出");
                ui.endCard(c);
            } else {
                float top = H / 2 - 290;
                ui.beginCard(c, t, 1000, 580, 0xFF7CB342);
                kidMascot.draw(c, cx - 390, top + 410, 200);
                bunnyMascot.draw(c, cx + 390, top + 410, 150);
                ui.title(c, rating == 3 ? "真棒！" : rating == 2 ? "很好！" : "加油！", cx, top + 125, 90, 0xFFFF7043);
                c.save();
                c.scale(1.4f, 1.4f, cx, top + 250);
                ui.stars(c, cx, top + 250, rating, 3, doneT - 0.15f);   // 三颗大星星一颗颗弹出来
                c.restore();
                if (newBest) ui.center(c, "新纪录！", cx, top + 365, 36, 0xFFFF9800);
                ui.button(c, cx - 150, top + 445, 270, 80, "OK 再玩一次", 0xFF4CAF50, 1);
                ui.button(c, cx + 150, top + 445, 270, 80, "◀ 换个玩法", 0xFF42A5F5, 0);
                ui.hints(c, top + 535, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
                ui.endCard(c);
            }
        }

        private void drawTitleCard(Canvas c, float cx, float top) {
            // 彩色标题，每个字轻轻上下跳
            String tt = "字母乐园";
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(86);
            float tw = text.measureText(tt), x = cx - tw / 2;
            for (int i = 0; i < tt.length(); i++) {
                String one = tt.substring(i, i + 1);
                float cw = text.measureText(one);
                ui.label(c, one, x + cw / 2, top + 125 + (float) Math.sin(time * 3 + i * 0.8f) * 6, 86, PAL[(i * 3) % 8] | 0xFF000000, Color.WHITE, Paint.Align.CENTER);
                text.setTextSize(86);
                x += cw;
            }
            ui.label(c, "⭐ " + stars, cx + 710, top + 82, 36, 0xFFFF9800, 0, Paint.Align.RIGHT);
            // 7 种玩法排一行：图标块缩到 0.76，间距 214（总宽约 1475，卡片 1540 放得下）
            for (int i = 0; i < NM; i++) tile(c, cx + (i - 3) * 214, top + 350, tileK[i] * 0.76f, i == sel, i);
            ui.center(c, "◀ ▶ 选一个　　OK 开始", cx, top + 590, 34, 0xFF6D5A63);
            if (baby) ui.hints(c, top + 655, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), "👶 A～J");
            else ui.hints(c, top + 655, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
        }

        /** 玩法图标块。 */
        private void tile(Canvas c, float tx, float ty, float k, boolean on, int m) {
            float bob = on ? (float) Math.sin(time * 4) * 6 : 0;
            c.save();
            c.translate(tx, ty - bob);
            c.scale(k, k);
            if (on) {
                paint.setColor(Color.argb(110, 255, 152, 0));
                rect.set(-139, -164, 139, 164);
                c.drawRoundRect(rect, 48, 48, paint);
            }
            ui.panel(c, -125, -150, 125, 150, 36, on ? Color.rgb(255, 248, 225) : Color.rgb(236, 239, 241));
            text.setTextAlign(Paint.Align.CENTER);
            switch (m) {
                case LEARN:
                    text.setTextSize(110); text.setColor(PAL[0]);
                    Emo.text(c, "A", -40, -10, text);
                    text.setColor(PAL[1]); text.setTextSize(90);
                    Emo.text(c, "a", 42, -10, text);
                    obj(c, 0, 82, -100, 26);
                    break;
                case MATCH:
                    paint.setColor(Toon.OUTLINE);
                    rect.set(-99, -104, -11, -6); c.drawOval(rect, paint);
                    paint.setColor(PAL[4]);
                    rect.set(-95, -100, -15, -10); c.drawOval(rect, paint);
                    text.setTextSize(70); text.setColor(Color.WHITE);
                    Emo.text(c, "B", -55, -32, text);
                    orect(c, 15, -95, 95, -15, 16, Color.WHITE);
                    text.setColor(Color.rgb(55, 71, 79));
                    Emo.text(c, "b", 55, -32, text);
                    text.setTextSize(54); text.setColor(Color.rgb(255, 152, 0));
                    Emo.text(c, "↔", 0, 50, text);
                    break;
                case TRAIN:
                    c.save(); c.scale(0.42f, 0.42f);
                    orect(c, -180, -140, -110, -50, 12, Color.rgb(198, 40, 40));
                    orect(c, -260, -60, -110, 40, 16, Color.rgb(229, 57, 53));
                    drawMiniWagon(c, 0, 0, 0);
                    drawMiniWagon(c, 190, 0, 1);
                    c.restore();
                    break;
                case FIRST:
                    obj(c, 0, -52, -48, 40);
                    text.setTextSize(110); text.setColor(PAL[0]);
                    Emo.text(c, "A", 52, -8, text);
                    break;
                case SHADOW:
                    c.save(); c.translate(-38, -10); c.skew(-0.2f, 0);
                    text.setTextSize(120); text.setColor(Color.rgb(55, 46, 66));
                    Emo.text(c, "B", 0, 0, text);
                    c.restore();
                    text.setTextSize(84); text.setColor(PAL[4]);
                    Emo.text(c, "B", 60, -22, text);
                    break;
                case PEEK:
                    c.save();
                    rect.set(-120, -150, 120, -30);
                    c.clipRect(rect);
                    text.setTextSize(130); text.setColor(PAL[5]);
                    Emo.text(c, "C", 0, -2, text);
                    c.restore();
                    drawBush(c, 0, -26, 0.32f);
                    break;
                default:
                    for (int b = 0; b < 3; b++) {
                        float bx = -55 + b * 55, by = -30 + (b == 1 ? -35 : 10) + (float) Math.sin(time * 2 + b) * (on ? 6 : 0);
                        paint.setColor((PAL[b + 1] & 0x00FFFFFF) | 0xB0000000);
                        c.drawCircle(bx, by, 40, paint);
                        text.setTextSize(48); text.setColor(Color.WHITE);
                        Emo.text(c, UP[b], bx, by + 17, text);
                    }
                    break;
            }
            text.setTextSize(MODE_NAME[m].length() > 4 ? 38 : 42);
            text.setColor(Color.rgb(55, 71, 79));
            Emo.text(c, MODE_NAME[m], 0, 102, text);
            if (m != LEARN) {
                for (int i = 0; i < 3; i++) ui.star(c, (i - 1) * 36, 130, 15, i < bestRating[m], 0);
            } else {
                text.setTextSize(26);
                text.setColor(Color.rgb(120, 144, 156));
                Emo.text(c, learnedCount() + "/" + nL, 0, 138, text);
            }
            c.restore();
        }

        private void drawMiniWagon(Canvas c, float cx, float cy, int letter) {
            orect(c, cx - 82, cy - 56, cx + 82, cy + 46, 18, PAL[(letter + 1) % 8]);
            paint.setColor(Color.WHITE);
            rect.set(cx - 56, cy - 48, cx + 56, cy + 18);
            c.drawRoundRect(rect, 14, 14, paint);
            text.setTextSize(80);
            text.setColor(PAL[(letter + 1) % 8]);
            Emo.text(c, UP[letter], cx, cy + 12, text);
            ocirc(c, cx - 46, cy + 54, 20, Color.rgb(55, 71, 79));
            ocirc(c, cx + 46, cy + 54, 20, Color.rgb(55, 71, 79));
        }
    }
}
