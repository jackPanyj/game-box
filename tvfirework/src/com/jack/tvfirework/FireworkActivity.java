package com.jack.tvfirework;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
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
 * 放烟花：夜晚湖边的小城。◀ ▶ 推着发射筒在岸边走，▲ ▼ 换花样，OK 发射。
 * 花样：大花球、光环、爱心、星星、笑脸、金色垂柳、噼啪花、彩虹、惊喜；最后一项「烟花表演」会跟着一段原创曲子自动放一场烟花秀。
 * 烟花会倒映在湖面上。粒子用固定大小的对象池（最多 MAXP 个），老电视也跑得动。
 * 返回 / B / Start 暂停，暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：按任意键，就在随机的地方放一朵随机的漂亮烟花。
 */
public class FireworkActivity extends Activity {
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

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900, SHORE_Y = 648, WATER_Y = 672;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2;
        private static final int PEONY = 0, RING = 1, HEART = 2, STAR = 3, SMILEY = 4, WILLOW = 5, CRACKLE = 6, RAINBOW = 7, SURPRISE = 8, SHOW = 9;
        private static final int ITEMS = 10;
        private static final String[] NAMES = {"大花球", "光环", "爱心", "星星", "笑脸", "金色垂柳", "噼啪花", "彩虹", "惊喜", "烟花表演"};
        private static final int K_STREAK = 0, K_SPARK = 1, K_CRACK = 2, K_FLASH = 3, K_WILLOW = 4;
        /** 粒子上限：32 位老电视上也不卡。 */
        private static final int MAXP = 560, MAXR = 14, MAXG = 6;
        private static final float RISE = 1.1f;   // 表演里火箭升空用的时间（秒），到点正好绽开

        private static final int[] PALETTE = {
                0xFFFF5252, 0xFFFFAB40, 0xFFFFD740, 0xFF69F0AE, 0xFF40C4FF, 0xFF8C9EFF, 0xFFE040FB, 0xFFFF80AB, 0xFFF5F5FF};
        private static final int[] RAINBOW_C = {0xFFFF5252, 0xFFFFAB40, 0xFFFFEB3B, 0xFF69F0AE, 0xFF40C4FF, 0xFF7C8CFF, 0xFFE040FB};
        private static final int GOLD = 0xFFFFC94D, SILVER = 0xFFE8EAF6;
        private static final int[] ITEM_COLOR = {0xFFFF5252, 0xFF40C4FF, 0xFFFF80AB, 0xFFFFD740, 0xFFFFC107, GOLD, SILVER, 0xFF69F0AE, 0xFFE040FB, 0xFFFFFFFF};

        static final class P { float x, y, vx, vy, life, max, drag, grav, size; int color, kind; }
        static final class R { float x, y0, y, ty, t, dur, trailT, phase; int shape, color; }
        static final class G { float x, y, t = 9; int color; }
        static final class Ev { float t, x, y; int shape, color; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final P[] ps = new P[MAXP];
        private int np;
        private final R[] rockets = new R[MAXR];
        private int nr;
        private final G[] glows = new G[MAXG];
        private int glowNext;
        private final ArrayList<Ev> showEvs = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final float[][] icons = new float[ITEMS][];
        private final float[] starX = new float[34], starY = new float[34], starPh = new float[34];

        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();

        private int state = TITLE, modeSel, sel, count, total, showIdx;
        private boolean showing, left, right;
        private float time, cardT, lx = W / 2, lvx, holdT, fireT = 9, nameT = 9, selK[] = new float[ITEMS];
        private float showClock, skyFlash, countPulse, demoT = 0.6f, crackSndT, babyT;
        private int skyFlashColor = Color.WHITE;
        private Bitmap bg;
        private int bgW = -1, bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("firework", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            total = prefs.getInt(baby ? "total_baby" : "total", 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，数字变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < MAXP; i++) ps[i] = new P();
            for (int i = 0; i < MAXR; i++) rockets[i] = new R();
            for (int i = 0; i < MAXG; i++) glows[i] = new G();
            for (int i = 0; i < ITEMS; i++) selK[i] = 1;
            Random r = new Random(3);
            for (int i = 0; i < starX.length; i++) { starX[i] = r.nextFloat() * W; starY[i] = 20 + r.nextFloat() * 380; starPh[i] = r.nextFloat() * 6.28f; }
            buildIcons();
            buildShow();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void start(boolean show) {
            state = PLAY;
            count = 0;
            showing = false;
            lx = W / 2; lvx = 0; left = right = false;
            sound(Sfx.START);
            if (musicOn && music != null) music.playLoop();
            if (show) startShow();
            else if (!baby) pop(W / 2, 330, "◀ ▶ 走  ▲ ▼ 换花样  OK 发射", Color.WHITE, 46, 2.6f);
            else pop(W / 2, 330, "按任意键放烟花 🎆", Color.WHITE, 56, 2.4f);
        }

        private void startShow() {
            showing = true;
            showClock = -0.3f;
            showIdx = 0;
            if (musicOn && music != null) music.playShowFrom(0);
            pop(W / 2, 360, "🎵 烟花表演开始啦", Color.rgb(255, 224, 130), 60, 2.2f);
        }

        private void endShow() {
            showing = false;
            pop(W / 2, 360, "谢谢观看！真好看 🎆", Color.rgb(255, 224, 130), 60, 2.6f);
            sound(Sfx.BRAVO);
            if (musicOn && music != null && state == PLAY) music.playLoop();
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            left = right = false;
            if (music != null) music.pause();
            saveTotal();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void saveTotal() { prefs.edit().putInt(baby ? "total_baby" : "total", total).apply(); }

        private void resumeMusic() {
            if (!musicOn || music == null) return;
            if (showing) music.playShowFrom(Math.max(0, showClock));
            else music.resumeLoop();
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                left = right = false;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                saveTotal();
                return false;
            }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private static boolean isDir(int k) {
            return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                    || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) {
                if (baby) {   // 宝宝模式：任意键都放一朵随机烟花
                    if (repeat == 0 && (isOk(k) || isDir(k) || (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9))) {
                        if (babyT > 0.12f) {
                            babyT = 0;
                            launch(200 + random.nextFloat() * 1200, random.nextInt(8), true);
                        }
                        return true;
                    }
                    return isDir(k) || isOk(k);
                }
                if (isOk(k)) {
                    if (repeat == 0) {
                        if (sel == SHOW && !showing) startShow();
                        else launch(lx, sel, true);
                    }
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: left = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: right = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP:
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        if (repeat > 0 && repeat % 3 != 0) return true;   // 按住时慢一点地翻
                        sel = (sel + (k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : ITEMS - 1)) % ITEMS;
                        nameT = 0;
                        sound(Sfx.SELECT);
                        return true;
                }
                return false;
            }
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE) start(modeSel == 1);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
                    resumeMusic();
                }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == PAUSE) { state = TITLE; cardT = 0; showing = false; sound(Sfx.CLICK); }
                    else { modeSel = 1 - modeSel; sound(Sfx.SELECT); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE) { modeSel = 1 - modeSel; sound(Sfx.SELECT); }
                    return true;
            }
            return false;
        }

        boolean keyUp(int k) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { left = false; return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { right = false; return true; }
            return false;
        }

        // ------------------------------------------------------------ 烟花

        private int randomColor() { return PALETTE[random.nextInt(PALETTE.length)]; }

        private int colorFor(int shape) {
            switch (shape) {
                case HEART: return random.nextBoolean() ? 0xFFFF80AB : 0xFFFF5252;
                case STAR: return random.nextBoolean() ? 0xFFFFD740 : 0xFF40C4FF;
                case SMILEY: return 0xFFFFD740;
                case WILLOW: return GOLD;
                case CRACKLE: return SILVER;
                default: return randomColor();
            }
        }

        /** 玩家（或宝宝模式）放一发。 */
        private void launch(float x, int shape, boolean counted) {
            if (nr >= MAXR) return;
            if (shape == SURPRISE || shape == SHOW) shape = random.nextInt(8);
            R r = rockets[nr++];
            r.x = x; r.y0 = SHORE_Y - 40; r.y = r.y0;
            r.ty = 150 + random.nextFloat() * 210;
            r.dur = 0.95f + (r.y0 - r.ty) / 500f * 0.35f;
            r.t = 0; r.trailT = 0; r.phase = random.nextFloat() * 6.28f;
            r.shape = shape; r.color = colorFor(shape);
            if (counted) {
                fireT = 0; count++; total++; countPulse = 1;
            }
            sound(Sfx.LAUNCH);
        }

        private void launchShow(Ev e, float late) {
            if (nr >= MAXR) return;
            R r = rockets[nr++];
            r.x = e.x; r.y0 = SHORE_Y - 20; r.y = r.y0; r.ty = e.y;
            r.dur = RISE; r.t = Math.max(0, Math.min(RISE - 0.05f, late)); r.trailT = 0; r.phase = random.nextFloat() * 6.28f;
            r.shape = e.shape; r.color = e.color >= 0 ? e.color : colorFor(e.shape);
            sound(Sfx.LAUNCH);
        }

        private P emit(float x, float y, float dx, float dy, float speed, int color, int kind, float life, float drag, float grav, float size) {
            if (np >= MAXP) return null;
            P p = ps[np++];
            p.x = x; p.y = y; p.vx = dx * speed; p.vy = dy * speed;
            p.color = color; p.kind = kind; p.life = p.max = life; p.drag = drag; p.grav = grav; p.size = size;
            return p;
        }

        /** 按剩余粒子数量缩减一朵烟花的粒子数（形状均匀取点，所以少了也还认得出来）。 */
        private int budget(int want) { return Math.max(0, Math.min(want, (int) ((MAXP - np) * 0.75f))); }

        private void burst(float x, float y, int shape, int color) {
            float sc = 0.9f + random.nextFloat() * 0.25f;
            float sp = 320 * sc;
            int n;
            switch (shape) {
                case RING: {
                    n = budget(44);
                    float sq = 0.35f + random.nextFloat() * 0.6f, rot = random.nextFloat() * 3.1416f;
                    float cr = (float) Math.cos(rot), sr = (float) Math.sin(rot);
                    int c2 = randomColor();
                    for (int i = 0; i < n; i++) {
                        double a = i * Math.PI * 2 / n;
                        float dx = (float) Math.cos(a), dy = (float) Math.sin(a) * sq;
                        emit(x, y, dx * cr - dy * sr, dx * sr + dy * cr, sp, color, K_STREAK, 1.5f + random.nextFloat() * 0.3f, 1.7f, 70, 4.5f);
                    }
                    int m = budget(14);
                    for (int i = 0; i < m; i++) {
                        double a = random.nextFloat() * Math.PI * 2;
                        float mg = 0.2f + random.nextFloat() * 0.15f;
                        emit(x, y, (float) Math.cos(a) * mg, (float) Math.sin(a) * mg, sp, c2, K_STREAK, 1.1f, 1.7f, 70, 4f);
                    }
                    break;
                }
                case HEART: {
                    n = budget(54);
                    for (int i = 0; i < n; i++) {
                        double t = i * Math.PI * 2 / n;
                        double st = Math.sin(t);
                        float hx = (float) (16 * st * st * st / 17);
                        float hy = (float) (-(13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t)) / 17) + 0.1f;
                        emit(x, y, hx, hy, sp * 0.95f, color, K_STREAK, 1.7f + random.nextFloat() * 0.2f, 1.6f, 45, 5f);
                    }
                    break;
                }
                case STAR: {
                    n = budget(60);
                    for (int i = 0; i < n; i++) {
                        float u = i * 10f / n;
                        int seg = (int) u;
                        float f = u - seg;
                        float ax = starVX(seg), ay = starVY(seg), bx = starVX(seg + 1), by = starVY(seg + 1);
                        emit(x, y, ax + (bx - ax) * f, ay + (by - ay) * f, sp, color, K_STREAK, 1.7f + random.nextFloat() * 0.2f, 1.6f, 45, 5f);
                    }
                    break;
                }
                case SMILEY: {
                    n = budget(56);
                    int face = n * 36 / 56, eyes = n * 8 / 56, mouth = n - face - eyes;
                    for (int i = 0; i < face; i++) {
                        double a = i * Math.PI * 2 / face;
                        emit(x, y, (float) Math.cos(a), (float) Math.sin(a), sp, color, K_STREAK, 1.8f, 1.6f, 45, 5f);
                    }
                    for (int i = 0; i < eyes; i++) {
                        double a = i * Math.PI * 4 / Math.max(1, eyes);
                        float ex = (i % 2 == 0 ? -0.36f : 0.36f) + (float) Math.cos(a) * 0.06f;
                        emit(x, y, ex, -0.3f + (float) Math.sin(a) * 0.06f, sp, 0xFF40C4FF, K_STREAK, 1.8f, 1.6f, 45, 5.5f);
                    }
                    for (int i = 0; i < mouth; i++) {
                        double a = Math.toRadians(25 + 130.0 * i / Math.max(1, mouth - 1));
                        emit(x, y, (float) Math.cos(a) * 0.56f, 0.02f + (float) Math.sin(a) * 0.56f, sp, 0xFFFF5252, K_STREAK, 1.8f, 1.6f, 45, 5f);
                    }
                    break;
                }
                case WILLOW: {
                    n = budget(46);
                    for (int i = 0; i < n; i++) {
                        double a = random.nextFloat() * Math.PI * 2;
                        float mg = 0.6f + random.nextFloat() * 0.4f;
                        emit(x, y, (float) Math.cos(a) * mg, (float) Math.sin(a) * mg - 0.15f, sp * 0.95f, color, K_WILLOW, 2.5f + random.nextFloat() * 0.8f, 2.3f, 115, 3.6f);
                    }
                    break;
                }
                case CRACKLE: {
                    n = budget(32);
                    for (int i = 0; i < n; i++) {
                        double a = random.nextFloat() * Math.PI * 2;
                        float mg = 0.6f + random.nextFloat() * 0.4f;
                        emit(x, y, (float) Math.cos(a) * mg, (float) Math.sin(a) * mg, sp, color, K_CRACK, 0.55f + random.nextFloat() * 0.4f, 1.8f, 120, 4f);
                    }
                    break;
                }
                case RAINBOW: {
                    n = budget(70);
                    for (int i = 0; i < n; i++) {
                        double a = i * Math.PI * 2 / n + random.nextFloat() * 0.05f;
                        float mg = 0.88f + random.nextFloat() * 0.12f;
                        emit(x, y, (float) Math.cos(a) * mg, (float) Math.sin(a) * mg, sp, RAINBOW_C[i * 7 / Math.max(1, n)], K_STREAK, 1.5f + random.nextFloat() * 0.4f, 1.7f, 110, 4.8f);
                    }
                    break;
                }
                default: {   // 大花球
                    n = budget(64);
                    int c2 = randomColor();
                    for (int i = 0; i < n; i++) {
                        double a = random.nextFloat() * Math.PI * 2;
                        float mg = 0.7f + random.nextFloat() * 0.3f;
                        emit(x, y, (float) Math.cos(a) * mg, (float) Math.sin(a) * mg, sp, i % 4 == 0 ? c2 : color, K_STREAK, 1.3f + random.nextFloat() * 0.5f, 1.7f, 150, 4.6f);
                    }
                    break;
                }
            }
            // 中心一下白光
            int m = budget(6);
            for (int i = 0; i < m; i++) {
                double a = random.nextFloat() * Math.PI * 2;
                emit(x, y, (float) Math.cos(a), (float) Math.sin(a), 60, Color.WHITE, K_FLASH, 0.25f, 3, 0, 9);
            }
            G g = glows[glowNext]; glowNext = (glowNext + 1) % MAXG;
            g.x = x; g.y = y; g.t = 0; g.color = shape == RAINBOW ? 0xFFFFFFFF : color;
            skyFlash = Math.min(1, skyFlash + 0.55f);
            skyFlashColor = g.color;
            sound(y < 230 ? Sfx.BOOM : Sfx.BOOM_HI);
        }

        private static float starVX(int k) { k %= 10; double a = -Math.PI / 2 + k * Math.PI / 5; return (float) Math.cos(a) * (k % 2 == 0 ? 1f : 0.42f); }
        private static float starVY(int k) { k %= 10; double a = -Math.PI / 2 + k * Math.PI / 5; return (float) Math.sin(a) * (k % 2 == 0 ? 1f : 0.42f); }

        /** 底部选择条上每种花样的小图标：用同样的形状取 18～24 个点。 */
        private void buildIcons() {
            for (int s = 0; s < ITEMS; s++) {
                int n = 20;
                float[] a = new float[n * 2];
                for (int i = 0; i < n; i++) {
                    double t = i * Math.PI * 2 / n;
                    float x, y;
                    switch (s) {
                        case RING: x = (float) Math.cos(t); y = (float) Math.sin(t) * 0.55f; break;
                        case HEART: {
                            double st = Math.sin(t);
                            x = (float) (16 * st * st * st / 17);
                            y = (float) (-(13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t)) / 17) + 0.1f;
                            break;
                        }
                        case STAR: {
                            float u = i * 10f / n; int seg = (int) u; float f = u - seg;
                            x = starVX(seg) + (starVX(seg + 1) - starVX(seg)) * f;
                            y = starVY(seg) + (starVY(seg + 1) - starVY(seg)) * f;
                            break;
                        }
                        case SMILEY:
                            if (i < 14) { double b = i * Math.PI * 2 / 14; x = (float) Math.cos(b); y = (float) Math.sin(b); }
                            else if (i < 16) { x = i == 14 ? -0.36f : 0.36f; y = -0.3f; }
                            else { double b = Math.toRadians(35 + 110.0 * (i - 16) / 3); x = (float) Math.cos(b) * 0.55f; y = (float) Math.sin(b) * 0.55f; }
                            break;
                        case WILLOW: {
                            double b = -Math.PI / 2 + (i % 10 - 4.5) * 0.32;
                            float r = i < 10 ? 0.55f : 1f;
                            x = (float) Math.cos(b) * r * 0.9f; y = (float) Math.sin(b) * r * 0.6f + (i < 10 ? 0.1f : 0.4f) + Math.abs(x) * 0.6f;
                            break;
                        }
                        default: {
                            float r = s == CRACKLE ? (i % 2 == 0 ? 0.9f : 0.5f) : s == PEONY ? (i % 2 == 0 ? 1f : 0.6f) : 1f;
                            x = (float) Math.cos(t) * r; y = (float) Math.sin(t) * r;
                        }
                    }
                    a[2 * i] = x; a[2 * i + 1] = y;
                }
                icons[s] = a;
            }
        }

        /** 表演的编排：每一发都对齐曲子的拍子（拍号从 0 开始，92 BPM）。 */
        private void buildShow() {
            // 第 1～4 小节：慢慢开场，一拍隔一拍
            ev(2, PEONY, 420, 280, 0); ev(4, PEONY, 1180, 260, 4); ev(6, RING, 800, 220, 2);
            ev(8, PEONY, 560, 300, 3); ev(10, PEONY, 1040, 300, 6);
            ev(12, RING, 400, 240, 7); ev(12, RING, 1200, 240, 7); ev(14, WILLOW, 800, 200, -1);
            // 第 5～8 小节：每拍一发，爱心、星星、笑脸轮流出场
            ev(16, HEART, 800, 240, -1);
            ev(17, PEONY, 380, 300, 1); ev(18, PEONY, 1220, 300, 5);
            ev(19, STAR, 560, 220, -1); ev(20, STAR, 1040, 220, -1);
            ev(21, SMILEY, 800, 230, -1);
            ev(22, PEONY, 300, 320, 3); ev(23, PEONY, 1300, 320, 6);
            ev(24, RAINBOW, 800, 220, -1);
            ev(25, RING, 500, 260, 4); ev(26, RING, 1100, 260, 0);
            ev(27, CRACKLE, 800, 300, -1);
            ev(28, HEART, 450, 250, -1); ev(28, HEART, 1150, 250, -1);
            ev(30, WILLOW, 600, 200, -1); ev(30, WILLOW, 1000, 200, -1);
            ev(31, CRACKLE, 800, 260, -1);
            // 第 9～12 小节：左右对称成对绽开
            int[] cyc = {RAINBOW, PEONY, RING, STAR};
            for (int b = 32; b < 48; b++) {
                int shape = cyc[b % 4];
                float dx = 170 + (b % 4) * 120, y = 230 + (b % 3) * 45;
                int col = PALETTE[b % PALETTE.length];
                ev(b, shape, 800 - dx, y, col == PALETTE[8] ? 0 : b % PALETTE.length);
                ev(b, shape, 800 + dx, y, col == PALETTE[8] ? 0 : b % PALETTE.length);
                if (b == 36) ev(b, SMILEY, 800, 200, -1);
                if (b == 40) ev(b, HEART, 800, 200, -1);
                if (b == 44) ev(b, STAR, 800, 200, -1);
            }
            // 第 13～15 小节：半拍一发，越来越热闹
            int[] cyc2 = {PEONY, CRACKLE, RING, RAINBOW, PEONY, STAR};
            for (int i = 0; i < 24; i++)
                ev(48 + i * 0.5f, cyc2[i % cyc2.length], 250 + (i * 373) % 1100, 190 + (i * 97) % 150, i % 8);
            // 第 16 小节：大结局
            ev(60, HEART, 800, 190, -1); ev(60, WILLOW, 300, 210, -1); ev(60, WILLOW, 1300, 210, -1);
            ev(61, RAINBOW, 500, 250, -1); ev(61, RAINBOW, 1100, 250, -1);
            ev(62, CRACKLE, 400, 280, -1); ev(62, CRACKLE, 1200, 280, -1); ev(62.5f, CRACKLE, 800, 300, -1);
            // 按时间排好
            java.util.Collections.sort(showEvs, new java.util.Comparator<Ev>() {
                @Override public int compare(Ev a, Ev b) { return Float.compare(a.t, b.t); }
            });
        }

        private void ev(float beat, int shape, float x, float y, int colorIdx) {
            Ev e = new Ev();
            e.t = (float) (beat * 60 / Music.SHOW_BPM);
            e.shape = shape; e.x = x; e.y = y;
            e.color = colorIdx >= 0 ? PALETTE[colorIdx % PALETTE.length] : -1;
            showEvs.add(e);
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
            if (bg != null) { bg.recycle(); bg = null; bgW = -1; }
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
            nameT += dt;
            fireT += dt;
            babyT += dt;
            crackSndT -= dt;
            countPulse = Math.max(0, countPulse - dt * 4);
            for (int i = 0; i < ITEMS; i++) {
                float target = i == sel ? 1.35f : 1f;
                selK[i] += (target - selK[i]) * Math.min(1, dt * 12);
            }
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            if (state == PAUSE) return;   // 暂停时烟花定格

            skyFlash = Math.max(0, skyFlash - dt * 2.2f);
            for (G g : glows) g.t += dt;

            // 发射筒：按住越走越快，松开滑一小段停下
            boolean moving = left != right;
            holdT = moving ? holdT + dt : 0;
            float sp = 380 + Math.min(1, holdT / 0.8f) * 520;
            float tx = ((right ? 1 : 0) - (left ? 1 : 0)) * sp;
            lvx += (tx - lvx) * Math.min(1, dt * 7);
            lx += lvx * dt;
            if (lx < 90) { lx = 90; lvx = 0; }
            if (lx > W - 90) { lx = W - 90; lvx = 0; }

            // 开始画面：偶尔自己放一朵当示范
            if (state == TITLE) {
                demoT -= dt;
                if (demoT <= 0) { demoT = 1.3f + random.nextFloat() * 0.8f; launch(250 + random.nextFloat() * 1100, random.nextInt(8), false); }
            }

            // 表演：跟着曲子的播放进度走
            if (showing && state == PLAY) {
                showClock += dt;
                float head = musicOn && music != null ? music.showTime() : -1;
                if (head >= 0) {
                    if (Math.abs(head - showClock) > 0.25f) showClock = head;
                    else showClock += (head - showClock) * Math.min(1, dt * 4);
                }
                while (showIdx < showEvs.size() && showEvs.get(showIdx).t - RISE <= showClock) {
                    Ev e = showEvs.get(showIdx++);
                    launchShow(e, showClock - (e.t - RISE));
                }
                if (showClock > Music.SHOW_LEN + 2.8f) endShow();
            }

            // 火箭
            for (int i = nr - 1; i >= 0; i--) {
                R r = rockets[i];
                r.t += dt;
                float p = Math.min(1, r.t / r.dur);
                r.y = r.y0 + (r.ty - r.y0) * easeOutCubic(p);   // 越升越慢，到顶绽开
                r.trailT -= dt;
                float rx = r.x + (float) Math.sin(r.t * 9 + r.phase) * 3;
                while (r.trailT <= 0 && p < 1) {
                    r.trailT += 0.028f;
                    emit(rx + (random.nextFloat() - 0.5f) * 4, r.y + 6, (random.nextFloat() - 0.5f) * 0.3f, 0.3f + random.nextFloat() * 0.3f,
                            120, 0xFFFFE0A0, K_SPARK, 0.3f + random.nextFloat() * 0.3f, 2f, 80, 3f);
                }
                if (p >= 1) {
                    burst(rx, r.y, r.shape, r.color);
                    R tmp = rockets[i]; rockets[i] = rockets[nr - 1]; rockets[nr - 1] = tmp; nr--;
                }
            }

            // 粒子
            for (int i = np - 1; i >= 0; i--) {
                P p = ps[i];
                p.life -= dt;
                if (p.life <= 0) {
                    if (p.kind == K_CRACK) {   // 噼啪花：每颗种子最后炸成几点小白光
                        float x = p.x, y = p.y;
                        removeP(i);
                        for (int k = 0; k < 3; k++) {
                            double a = random.nextFloat() * Math.PI * 2;
                            emit(x, y, (float) Math.cos(a), (float) Math.sin(a), 50 + random.nextFloat() * 40,
                                    random.nextInt(3) == 0 ? 0xFFFFE57F : Color.WHITE, K_FLASH, 0.16f + random.nextFloat() * 0.1f, 3, 0, 4);
                        }
                        if (crackSndT <= 0) { crackSndT = 0.35f; sound(Sfx.CRACKLE); }
                    } else removeP(i);
                    continue;
                }
                float d = 1 - p.drag * dt;
                p.vx *= d; p.vy *= d;
                p.vy += p.grav * dt;
                p.x += p.vx * dt; p.y += p.vy * dt;
            }
        }

        private void removeP(int i) {
            P tmp = ps[i]; ps[i] = ps[np - 1]; ps[np - 1] = tmp; np--;
        }

        private void pop(float x, float y, String s, int color, float size, float life) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = life; pops.add(p);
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

        private static int withAlpha(int color, float a) {
            int al = (int) (255 * Math.max(0, Math.min(1, a)));
            return (color & 0x00FFFFFF) | (al << 24);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bg == null || bgW != w || bgH != h) buildBackground(w, h);
            if (bg != null) c.drawBitmap(bg, 0, 0, null);

            // 天空被烟花照亮
            if (skyFlash > 0.01f) {
                paint.setColor(withAlpha(skyFlashColor, 0.13f * skyFlash));
                c.drawRect(0, 0, w, Y(SHORE_Y), paint);
            }
            // 闪烁的星星
            for (int i = 0; i < starX.length; i++) {
                float a = 0.35f + 0.35f * (float) Math.sin(time * 1.6f + starPh[i]);
                paint.setColor(withAlpha(Color.WHITE, a));
                c.drawCircle(X(starX[i]), Y(starY[i]), (i % 3 == 0 ? 2.6f : 1.8f) * s, paint);
            }
            // 塔顶的小红灯一闪一闪
            float blink = 0.5f + 0.5f * (float) Math.sin(time * 3);
            paint.setColor(withAlpha(0xFFFF5252, 0.3f + 0.7f * blink));
            c.drawCircle(X(TOWER_X), Y(TOWER_TOP - 6), 5 * s, paint);
            paint.setColor(withAlpha(0xFFFF5252, 0.15f * blink));
            c.drawCircle(X(TOWER_X), Y(TOWER_TOP - 6), 16 * s, paint);

            // 绽开处的光晕
            for (G g : glows) {
                if (g.t >= 0.9f) continue;
                float t = g.t / 0.9f;
                paint.setColor(withAlpha(g.color, 0.16f * (1 - easeOutCubic(t))));
                c.drawCircle(X(g.x), Y(g.y), (120 + 160 * easeOutCubic(t)) * s, paint);
            }

            drawParticles(c);
            drawRockets(c, false);

            // 湖面倒影（只画在湖里）
            c.save();
            c.clipRect(0, Y(WATER_Y), w, h);
            if (skyFlash > 0.01f) {
                paint.setColor(withAlpha(skyFlashColor, 0.08f * skyFlash));
                c.drawRect(0, Y(WATER_Y), w, h, paint);
            }
            for (G g : glows) {
                if (g.t >= 0.9f) continue;
                float t = g.t / 0.9f;
                float ry = WATER_Y + (WATER_Y - g.y) * 0.42f;
                paint.setColor(withAlpha(g.color, 0.1f * (1 - easeOutCubic(t))));
                rect.set(X(g.x - 200), Y(ry - 50), X(g.x + 200), Y(ry + 50));
                c.drawOval(rect, paint);
            }
            drawReflections(c);
            drawRockets(c, true);
            // 水波纹：几道淡淡的横线左右漂
            for (int i = 0; i < 16; i++) {
                float yy = WATER_Y + 18 + i * 14.5f;
                float xx = ((i * 263 + time * (16 + i % 4 * 7)) % 1800) - 100;
                float len = 60 + (i % 3) * 40;
                line.setStrokeWidth(2.2f * s);
                line.setColor(withAlpha(0xFF8C9EFF, 0.12f + 0.05f * (float) Math.sin(time * 2 + i)));
                c.drawLine(X(xx), Y(yy), X(xx + len), Y(yy), line);
            }
            // 月亮的倒影
            for (int i = 0; i < 7; i++) {
                float yy = WATER_Y + 22 + i * 26;
                float half = 34 - i * 3.5f + (float) Math.sin(time * 1.8f + i * 1.3f) * 6;
                line.setStrokeWidth(4 * s);
                line.setColor(withAlpha(0xFFFFF4D6, 0.32f - i * 0.035f));
                c.drawLine(X(MOON_X - half), Y(yy), X(MOON_X + half), Y(yy), line);
            }
            c.restore();

            if (!baby && (state == PLAY || state == PAUSE)) drawLauncher(c);
            drawPops(c);
            drawHud(c, w, h);
            if (!baby && (state == PLAY || state == PAUSE)) drawBar(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void drawParticles(Canvas c) {
            for (int i = 0; i < np; i++) {
                P p = ps[i];
                float t = p.life / p.max;
                float a = t > 0.3f ? 1 : easeOutCubic(t / 0.3f);
                if (p.kind == K_WILLOW || p.kind == K_CRACK) a *= ((i + (int) (time * 30)) & 3) == 0 ? 0.55f : 1;   // 闪闪的
                int col = p.color;
                float age = p.max - p.life;
                if (age < 0.12f && p.kind != K_SPARK) col = mixWhite(col, 1 - age / 0.12f);   // 刚炸开时偏白，更亮
                if (p.kind == K_SPARK || p.kind == K_FLASH) {
                    paint.setColor(withAlpha(col, a));
                    c.drawCircle(X(p.x), Y(p.y), p.size * s * (0.5f + 0.5f * t), paint);
                } else {
                    float k = p.kind == K_WILLOW ? 0.12f : 0.05f;
                    line.setStrokeWidth(p.size * s);
                    line.setColor(withAlpha(col, a));
                    c.drawLine(X(p.x - p.vx * k), Y(p.y - p.vy * k), X(p.x), Y(p.y), line);
                }
            }
        }

        private void drawReflections(Canvas c) {
            for (int i = 0; i < np; i += 2) {   // 倒影只画一半的粒子，省力
                P p = ps[i];
                if (p.y >= WATER_Y) continue;
                float ry = WATER_Y + (WATER_Y - p.y) * 0.42f;
                if (ry > H) continue;
                float rx = p.x + (float) Math.sin(ry * 0.07f + time * 2.4f) * 5;
                float t = p.life / p.max;
                float a = (t > 0.3f ? 1 : t / 0.3f) * 0.32f;
                line.setStrokeWidth(p.size * 0.9f * s);
                line.setColor(withAlpha(p.color, a));
                c.drawLine(X(rx), Y(ry), X(rx), Y(ry + p.size * 2.4f), line);
            }
        }

        private void drawRockets(Canvas c, boolean reflect) {
            for (int i = 0; i < nr; i++) {
                R r = rockets[i];
                float rx = r.x + (float) Math.sin(r.t * 9 + r.phase) * 3;
                float y = r.y;
                float a = 1;
                if (reflect) { y = WATER_Y + (WATER_Y - r.y) * 0.42f; a = 0.35f; rx += (float) Math.sin(y * 0.07f + time * 2.4f) * 5; }
                paint.setColor(withAlpha(mixWhite(r.color, 0.5f), 0.35f * a));
                c.drawCircle(X(rx), Y(y), 11 * s, paint);
                paint.setColor(withAlpha(Color.WHITE, a));
                c.drawCircle(X(rx), Y(y), 4.5f * s, paint);
            }
        }

        private static int mixWhite(int c, float k) {
            int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
            r += (int) ((255 - r) * k); g += (int) ((255 - g) * k); b += (int) ((255 - b) * k);
            return (c & 0xFF000000) | (r << 16) | (g << 8) | b;
        }

        private void drawLauncher(Canvas c) {
            int col = ITEM_COLOR[sel];
            float bx = lx, by = SHORE_Y + 10;
            // 地上的影子
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(X(bx - 52), Y(by - 6), X(bx + 52), Y(by + 8));
            c.drawOval(rect, paint);
            // 发射后压扁回弹
            float q = fireT / 0.4f, sq = q < 1 ? (float) Math.sin(q * Math.PI * 2.5f) * (1 - q) * 0.22f : 0;
            float tilt = Math.max(-1, Math.min(1, lvx / 900f)) * -8;   // 走动时轻轻往反方向歪
            c.save();
            c.translate(X(bx), Y(by));
            c.scale(s * (1 + sq), s * (1 - sq));
            c.rotate(tilt);
            // 小木车
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(-46, -26, 46, -4);
            c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(Color.rgb(161, 136, 127));
            rect.set(-46, -26, 46, -20);
            c.drawRoundRect(rect, 4, 4, paint);
            float wheelRot = lx * 0.02f;
            for (int sd = -1; sd <= 1; sd += 2) {
                paint.setColor(Color.rgb(62, 39, 35));
                c.drawCircle(sd * 28, -2, 12, paint);
                paint.setColor(Color.rgb(188, 170, 164));
                c.drawCircle(sd * 28, -2, 4, paint);
                line.setStrokeWidth(2.5f);
                line.setColor(Color.rgb(188, 170, 164));
                float wx = (float) Math.cos(wheelRot) * 9, wy = (float) Math.sin(wheelRot) * 9;
                c.drawLine(sd * 28 - wx, -2 - wy, sd * 28 + wx, -2 + wy, line);
            }
            // 发射筒（颜色跟着花样变）
            paint.setColor(col);
            rect.set(-20, -96, 20, -22);
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(-20, -78, 20, -70); c.drawRect(rect, paint);
            rect.set(-20, -50, 20, -42); c.drawRect(rect, paint);
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(8, -96, 20, -22);
            c.drawRoundRect(rect, 6, 6, paint);
            paint.setColor(Color.rgb(40, 40, 60));
            rect.set(-14, -102, 14, -90);
            c.drawOval(rect, paint);
            c.restore();
            // 头顶上下浮动的小箭头
            float ay = by - 136 + (float) Math.sin(time * 4) * 6;
            paint.setColor(withAlpha(col, 0.9f));
            path.reset();
            path.moveTo(X(bx - 13), Y(ay - 10)); path.lineTo(X(bx + 13), Y(ay - 10)); path.lineTo(X(bx), Y(ay + 6)); path.close();
            c.drawPath(path, paint);
        }

        private void drawPops(Canvas c) {
            for (Pop p : pops) {   // 飘字：弹出 → 慢慢上浮 → 淡出
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.3f));
                float y = p.y - 50 * easeOutCubic(t);
                float a = t < 0.7f ? 1 : 1 - (t - 0.7f) / 0.3f;
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 130), 0, 0, 0));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor(withAlpha(p.color, a));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
        }

        private void pill(Canvas c, float cx, float cy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float pw = pwFixed > 0 ? pwFixed : text.measureText(str) + size * 1.4f, ph = size * 1.7f;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(110, 0, 0, 20));
            rect.set(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            if (pwFixed > 0) {   // 固定宽度：文字靠左，位数变化时不挪动
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(str, cx - pw / 2 + size * 0.7f, cy + size * 0.36f, text);
                text.setTextAlign(Paint.Align.CENTER);
            } else c.drawText(str, cx, cy + size * 0.36f, text);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            float size = h * 0.036f, cy = h * 0.06f, left = w * 0.03f;
            String a = "🎆 " + count;
            float wa = Math.max(pw("🎆 88888", size), pw(a, size));
            pill(c, left + wa / 2, cy, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(countPulse * Math.PI), wa);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size);
                pill(c, left + wa + size * 0.6f + wb / 2, cy, bs, size, Color.rgb(255, 205, 210), 1, wb);
            }
            if (showing) {   // 表演进度
                String ss = "🎵 烟花表演";
                float wsx = pw(ss, size);
                float rx = w * 0.97f - wsx / 2;
                pill(c, rx, cy, ss, size, Color.rgb(255, 224, 130), 1, wsx);
                float bw = wsx, bh = h * 0.008f, by = cy + size * 1.15f;
                paint.setColor(Color.argb(90, 0, 0, 20));
                rect.set(rx - bw / 2, by, rx + bw / 2, by + bh);
                c.drawRoundRect(rect, bh / 2, bh / 2, paint);
                paint.setColor(Color.rgb(255, 224, 130));
                rect.set(rx - bw / 2, by, rx - bw / 2 + bw * Math.max(0, Math.min(1, showClock / Music.SHOW_LEN)), by + bh);
                c.drawRoundRect(rect, bh / 2, bh / 2, paint);
            }
        }

        /** 底部的花样选择条：▲ ▼ 换，选中的放大，名字弹出来。 */
        private void drawBar(Canvas c, int w, int h) {
            float step = 112, bw = step * ITEMS + 30, cy = 838;
            float x0 = W / 2 - step * (ITEMS - 1) / 2f;
            paint.setColor(Color.argb(140, 5, 6, 26));
            rect.set(X(W / 2 - bw / 2), Y(cy - 50), X(W / 2 + bw / 2), Y(cy + 50));
            c.drawRoundRect(rect, 50 * s, 50 * s, paint);
            for (int i = 0; i < ITEMS; i++) {
                float ix = x0 + i * step, k = selK[i];
                boolean on = i == sel;
                if (on) {
                    paint.setColor(withAlpha(ITEM_COLOR[i], 0.25f + 0.08f * (float) Math.sin(time * 5)));
                    c.drawCircle(X(ix), Y(cy), 46 * s * k / 1.35f * 1.05f, paint);
                }
                float r = 26 * k;
                if (i == SHOW) {
                    text.setTextSize(42 * s * k);
                    text.setColor(Color.WHITE);
                    c.drawText("🎵", X(ix), Y(cy + 15 * k), text);
                    continue;
                }
                if (i == SURPRISE) {
                    text.setTextSize(50 * s * k);
                    text.setColor(RAINBOW_C[(int) (time * 4) % RAINBOW_C.length]);
                    c.drawText("?", X(ix), Y(cy + 18 * k), text);
                    continue;
                }
                float[] pts = icons[i];
                for (int j = 0; j < pts.length / 2; j++) {
                    int col = i == RAINBOW ? RAINBOW_C[j * 7 / (pts.length / 2)] : i == SMILEY && j >= 14 ? (j < 16 ? 0xFF40C4FF : 0xFFFF5252) : ITEM_COLOR[i];
                    paint.setColor(withAlpha(col, on ? 1 : 0.7f));
                    c.drawCircle(X(ix + pts[2 * j] * r), Y(cy + pts[2 * j + 1] * r), 3.6f * s * (on ? 1.15f : 1), paint);
                }
            }
            // 当前花样的名字：换的时候弹一下
            float k = easeOutBack(Math.min(1, nameT / 0.3f));
            text.setTextSize(44 * s);
            c.save();
            c.scale(k, k, X(W / 2), Y(cy - 78));
            String nm = sel == SHOW ? (showing ? "表演中，OK 放惊喜" : "烟花表演 · 按 OK 开始") : NAMES[sel];
            text.setColor(Color.argb(140, 0, 0, 0));
            c.drawText(nm, X(W / 2) + 3 * s, Y(cy - 66) + 3 * s, text);
            text.setColor(ITEM_COLOR[sel]);
            c.drawText(nm, X(W / 2), Y(cy - 66), text);
            c.restore();
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (90 * Math.min(1, t * 1.5f)), 0, 0, 10));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = w * 0.54f, ch = h * 0.56f, cx = w / 2f, cy = h * 0.47f, rad = h * 0.04f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(235, 20, 22, 58));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, rad, rad, paint);
            float y = cy - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            if (state == TITLE) {
                text.setColor(Color.rgb(255, 224, 130));
                text.setTextSize(h * 0.09f);
                c.drawText("放烟花 🎆", cx, y + ch * 0.2f, text);
                // 模式：◀ ▶ 选
                float my = y + ch * 0.4f;
                String[] ms = {"自由放烟花", "烟花表演 🎵"};
                for (int i = 0; i < 2; i++) {
                    float mx = cx + (i == 0 ? -1 : 1) * cw * 0.22f;
                    boolean on = i == modeSel;
                    float pwm = cw * 0.4f, phm = h * 0.085f;
                    float k = on ? 1 + 0.03f * (float) Math.sin(time * 5) : 0.92f;
                    c.save();
                    c.scale(k, k, mx, my);
                    paint.setColor(on ? Color.rgb(255, 213, 79) : Color.argb(60, 255, 255, 255));
                    rect.set(mx - pwm / 2, my - phm / 2, mx + pwm / 2, my + phm / 2);
                    c.drawRoundRect(rect, phm / 2, phm / 2, paint);
                    text.setTextSize(h * 0.042f);
                    text.setColor(on ? Color.rgb(40, 30, 10) : Color.argb(200, 255, 255, 255));
                    c.drawText(ms[i], mx, my + h * 0.015f, text);
                    c.restore();
                }
                text.setTextSize(h * 0.03f);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText(baby ? "按任意键，天上就开出一朵烟花" : "◀ ▶ 推着发射筒走　▲ ▼ 换花样　OK 发射", cx, y + ch * 0.58f, text);
                c.drawText("◀ ▶ 选模式　　▲ 音乐：" + (musicOn ? "开" : "关") + "　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.68f, text);
                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.045f);
                c.drawText("按 OK 键开始", cx, y + ch * 0.87f, text);
            } else {
                text.setColor(Color.rgb(255, 213, 79));
                text.setTextSize(h * 0.09f);
                c.drawText("休息一下", cx, y + ch * 0.22f, text);
                text.setTextSize(h * 0.042f);
                text.setColor(Color.rgb(255, 224, 130));
                c.drawText("这次放了 " + count + " 朵 · 一共 " + total + " 朵", cx, y + ch * 0.39f, text);
                text.setTextSize(h * 0.03f);
                text.setColor(Color.argb(220, 255, 255, 255));
                c.drawText("◀ 回到开始　　再按 返回 退出", cx, y + ch * 0.54f, text);
                c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), cx, y + ch * 0.66f, text);
                text.setColor(Color.WHITE);
                text.setTextSize(h * 0.045f);
                c.drawText("按 OK 键继续", cx, y + ch * 0.86f, text);
            }
            c.restore();
        }

        // ------------------------------------------------------------ 背景（只画一次，存成位图）

        private static final float MOON_X = 1360, MOON_Y = 128, TOWER_X = 1010;
        private float TOWER_TOP = 300;

        private void buildBackground(int w, int h) {
            if (bg != null) { bg.recycle(); bg = null; }
            try {
                bg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            } catch (OutOfMemoryError e) {
                bg = null; bgW = w; bgH = h;
                return;
            }
            bgW = w; bgH = h;
            Canvas c = new Canvas(bg);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            // 夜空
            p.setColor(Color.WHITE);
            p.setShader(new LinearGradient(0, Y(0), 0, Y(SHORE_Y), new int[]{0xFF070A24, 0xFF161A4E, 0xFF35306E}, new float[]{0, 0.6f, 1}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, Y(SHORE_Y), p);
            p.setShader(null);
            // 月亮 + 光晕
            p.setColor(Color.argb(18, 255, 244, 214));
            c.drawCircle(X(MOON_X), Y(MOON_Y), 120 * s, p);
            p.setColor(Color.argb(30, 255, 244, 214));
            c.drawCircle(X(MOON_X), Y(MOON_Y), 76 * s, p);
            p.setColor(0xFFFFF4D6);
            c.drawCircle(X(MOON_X), Y(MOON_Y), 46 * s, p);
            p.setColor(0xFFEFE2BE);
            c.drawCircle(X(MOON_X - 14), Y(MOON_Y - 10), 9 * s, p);
            c.drawCircle(X(MOON_X + 16), Y(MOON_Y + 12), 6 * s, p);
            c.drawCircle(X(MOON_X + 6), Y(MOON_Y - 22), 4 * s, p);
            // 后排高楼
            Random r = new Random(7);
            p.setColor(0xFF1E2152);
            for (float x = -20; x < W + 20; ) {
                float bw = 60 + r.nextFloat() * 80, bh = 110 + r.nextFloat() * 170;
                c.drawRect(X(x), Y(SHORE_Y - bh), X(x + bw - 6), Y(SHORE_Y), p);
                x += bw;
            }
            // 电视塔
            p.setColor(0xFF161944);
            TOWER_TOP = SHORE_Y - 350;
            path.reset();
            path.moveTo(X(TOWER_X - 30), Y(SHORE_Y)); path.lineTo(X(TOWER_X - 8), Y(TOWER_TOP + 80));
            path.lineTo(X(TOWER_X + 8), Y(TOWER_TOP + 80)); path.lineTo(X(TOWER_X + 30), Y(SHORE_Y)); path.close();
            c.drawPath(path, p);
            rect.set(X(TOWER_X - 34), Y(TOWER_TOP + 70), X(TOWER_X + 34), Y(TOWER_TOP + 110));
            c.drawOval(rect, p);
            c.drawRect(X(TOWER_X - 3), Y(TOWER_TOP), X(TOWER_X + 3), Y(TOWER_TOP + 80), p);
            p.setColor(0x99FFD98A);
            for (int i = -2; i <= 2; i++) c.drawCircle(X(TOWER_X + i * 11), Y(TOWER_TOP + 90), 3 * s, p);
            // 前排矮楼，窗户亮着暖灯
            for (float x = -10; x < W + 10; ) {
                float bw = 70 + r.nextFloat() * 90, bh = 60 + r.nextFloat() * 140;
                if (Math.abs(x + bw / 2 - TOWER_X) < 80) bh = Math.min(bh, 90);
                p.setColor(0xFF11132F);
                float top = SHORE_Y - bh;
                if (r.nextInt(4) == 0) {   // 尖屋顶
                    path.reset();
                    path.moveTo(X(x), Y(top)); path.lineTo(X(x + (bw - 8) / 2), Y(top - 34)); path.lineTo(X(x + bw - 8), Y(top)); path.close();
                    c.drawPath(path, p);
                }
                c.drawRect(X(x), Y(top), X(x + bw - 8), Y(SHORE_Y), p);
                for (float wy = top + 16; wy < SHORE_Y - 18; wy += 24)
                    for (float wx = x + 12; wx < x + bw - 22; wx += 20) {
                        float q = r.nextFloat();
                        if (q < 0.33f) p.setColor(Color.argb(200, 255, 217, 138));
                        else if (q < 0.42f) p.setColor(Color.argb(150, 159, 211, 255));
                        else continue;
                        c.drawRect(X(wx), Y(wy), X(wx + 9), Y(wy + 12), p);
                    }
                x += bw;
            }
            // 岸边的树丛
            p.setColor(0xFF0B0D24);
            for (int i = 0; i < 22; i++) {
                float tx = i * 76 + r.nextFloat() * 30, tr = 16 + r.nextFloat() * 16;
                c.drawCircle(X(tx), Y(SHORE_Y - tr * 0.4f), tr * s, p);
            }
            // 岸
            p.setColor(0xFF0B0D24);
            c.drawRect(0, Y(SHORE_Y - 4), w, Y(WATER_Y), p);
            p.setColor(0xFF23285E);
            c.drawRect(0, Y(WATER_Y - 3), w, Y(WATER_Y), p);
            // 湖：城市灯光的倒影
            p.setShader(new LinearGradient(0, Y(WATER_Y), 0, Y(H), 0xFF1A1F52, 0xFF04061A, Shader.TileMode.CLAMP));
            p.setColor(Color.WHITE);
            c.drawRect(0, Y(WATER_Y), w, h, p);
            p.setShader(null);
            for (int i = 0; i < 70; i++) {
                float lx2 = r.nextFloat() * W, ly = WATER_Y + 6 + r.nextFloat() * 60;
                p.setColor(Color.argb(40 + r.nextInt(40), 255, 217, 138));
                c.drawRect(X(lx2), Y(ly), X(lx2 + 8 + r.nextFloat() * 14), Y(ly + 2.5f), p);
            }
        }
    }
}
