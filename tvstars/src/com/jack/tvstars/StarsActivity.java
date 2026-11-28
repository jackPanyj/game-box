package com.jack.tvstars;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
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
 * 点亮星星：夜空里有一格一格的星星，按 OK 点一颗，它和旁边的星星会一起变亮或变暗。把所有星星都点亮就过关。
 * 前面的关卡碰到的是上下左右（十字），后面有斜角（叉）、马步、一圈八格这几种碰法。
 * 每关都是从“全亮”随便按几下得来的，所以一定能解；HUD 上显示最少要几步。
 * 返回 / B / Start 暂停，暂停卡片上再按返回退出。
 * 宝宝模式（KidCare.baby()）：只有前 12 个简单关，停一会儿就会有小手指出下一步该点哪颗，进度单独记。
 */
public class StarsActivity extends Activity {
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
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    // ================================================================ 纯逻辑（不依赖安卓，桌面上也能跑测试）

    static final class Logic {
        static final int PLUS = 0, CROSS = 1, KNIGHT = 2, KING = 3;
        private static final int[][] OFF = {
                {0, -1, 1, 0, 0, 1, -1, 0},
                {-1, -1, 1, -1, 1, 1, -1, 1},
                {1, -2, 2, -1, 2, 1, 1, 2, -1, 2, -2, 1, -2, -1, -1, -2},
                {0, -1, 1, -1, 1, 0, 1, 1, 0, 1, -1, 1, -1, 0, -1, -1},
        };

        /** 按 (x, y) 会翻转哪些格子（含自己），按位存在 long 里，第 y*n+x 位。 */
        static long mask(int n, int pat, int x, int y) {
            long m = 1L << (y * n + x);
            int[] o = OFF[pat];
            for (int i = 0; i < o.length; i += 2) {
                int nx = x + o[i], ny = y + o[i + 1];
                if (nx >= 0 && ny >= 0 && nx < n && ny < n) m |= 1L << (ny * n + nx);
            }
            return m;
        }

        static long full(int n) { return n * n >= 64 ? -1L : (1L << (n * n)) - 1; }

        /** 从当前亮灭状态出发，最少按哪些格子能全部点亮（GF(2) 高斯消元 + 枚举零空间）。无解返回 -1。 */
        static long solve(int n, int pat, long lit) {
            int nn = n * n;
            long need = ~lit & full(n);
            long[] row = new long[nn];
            boolean[] rhs = new boolean[nn];
            for (int i = 0; i < nn; i++) {   // 这几种碰法都是对称的：第 i 行 = 能碰到 i 的格子 = 从 i 出发碰到的格子
                row[i] = mask(n, pat, i % n, i / n);
                rhs[i] = ((need >> i) & 1) != 0;
            }
            int[] pivCol = new int[nn];
            boolean[] isPiv = new boolean[nn];
            int r = 0;
            for (int col = 0; col < nn && r < nn; col++) {
                int p = -1;
                for (int i = r; i < nn; i++) if (((row[i] >> col) & 1) != 0) { p = i; break; }
                if (p < 0) continue;
                long tr = row[p]; row[p] = row[r]; row[r] = tr;
                boolean tb = rhs[p]; rhs[p] = rhs[r]; rhs[r] = tb;
                for (int i = 0; i < nn; i++)
                    if (i != r && ((row[i] >> col) & 1) != 0) { row[i] ^= row[r]; rhs[i] ^= rhs[r]; }
                pivCol[r] = col; isPiv[col] = true; r++;
            }
            for (int i = r; i < nn; i++) if (rhs[i]) return -1;
            long base = 0;
            for (int i = 0; i < r; i++) if (rhs[i]) base |= 1L << pivCol[i];
            int nf = 0;
            int[] free = new int[nn];
            for (int col = 0; col < nn; col++) if (!isPiv[col]) free[nf++] = col;
            long[] null_ = new long[nf];
            for (int k = 0; k < nf; k++) {
                long v = 1L << free[k];
                for (int i = 0; i < r; i++) if (((row[i] >> free[k]) & 1) != 0) v |= 1L << pivCol[i];
                null_[k] = v;
            }
            if (nf > 20) return base;
            long best = base;
            int bestN = Long.bitCount(base);
            // 格雷码枚举零空间
            long cur = base;
            for (int g = 1; g < (1 << nf); g++) {
                int bit = Integer.numberOfTrailingZeros(g);
                cur ^= null_[bit];
                int c = Long.bitCount(cur);
                if (c < bestN) { bestN = c; best = cur; }
            }
            return best;
        }
    }

    // ================================================================ 画面

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, WIN = 3;
        private static final int BABY_N = 12;

        // 每关：边长, 碰法, 最少步数, 初始亮灭（十六进制位图，1 = 亮）。由 Logic 从“全亮”随机按几下生成，再求最少步数验证过。
        private static final String[] LEVELS = {
                "3,0,1,145",
                "3,0,1,1a6",
                "3,0,2,48",
                "3,0,2,71",
                "3,0,3,28",
                "4,0,2,d9ee",
                "4,0,3,e400",
                "4,0,3,77d5",
                "3,1,2,10d",
                "4,1,3,48df",
                "4,0,4,5121",
                "5,0,3,3bf37c",
                "5,0,4,1ea1f5a",
                "4,1,4,157",
                "5,1,4,123f775",
                "5,0,5,c1b905",
                "4,2,2,559b",
                "4,2,3,71fb",
                "5,2,3,d99bb7",
                "5,0,6,1d5bd4a",
                "6,0,5,cbec5b7e7",
                "5,1,6,1bada56",
                "5,2,4,181c65b",
                "6,0,6,3121cf1ac",
                "6,1,6,e9aa7aeff",
                "6,2,5,94e9fa45b",
                "7,0,6,1e3ff0d1ab8fd",
                "6,3,6,91c02471c",
                "7,1,7,1debedcfc7bbb",
                "7,2,7,e1954eeddf3f",
        };

        private final boolean baby = KidCare.baby();
        private final String sfx_ = baby ? "_baby" : "";
        private final int nLevels = baby ? BABY_N : LEVELS.length;

        // 当前关
        private int n, pat, par, moves;
        private long lit;
        private final float[] vis = new float[49], visFrom = new float[49], visAt = new float[49];
        private int curX, curY;
        private float cx_, cy_;            // 光标的显示位置（缓动追上去）
        private long hintSol = -2, hintFor = -1;
        private int hintCell = -1;

        static final class Bit { float x, y, vx, vy, life, max, size; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }
        private final ArrayList<Bit> bits = new ArrayList<>(), freeBits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final float[] skyX = new float[70], skyY = new float[70], skyP = new float[70];

        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path star = new Path(), path = new Path();
        private final RadialGradient glow;
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, newBest;
        private long lastFrame;
        private int state = TITLE, level, unlocked, menuSel, winStars;
        private float time, cardT, cardAge, idleT, winT = -1, movePulse, selX = -1, selY;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("stars", Context.MODE_PRIVATE);
            unlocked = Math.min(nLevels - 1, prefs.getInt("unlocked" + sfx_, 0));
            level = Math.min(unlocked, prefs.getInt("level" + sfx_, 0));
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");   // 等宽数字，步数变化时不晃
            text.setTextAlign(Paint.Align.CENTER);
            // 单位五角星
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? 1f : 0.45f;
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
            glow = new RadialGradient(0, 0, 1, new int[]{Color.argb(150, 255, 236, 140), Color.argb(50, 255, 214, 90), Color.argb(0, 255, 200, 60)},
                    new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP);
            Random r = new Random(7);
            for (int i = 0; i < skyX.length; i++) { skyX[i] = r.nextFloat() * W; skyY[i] = r.nextFloat() * H; skyP[i] = r.nextFloat() * 6.28f; }
            setFocusable(true);
            load(level);
        }

        // ------------------------------------------------------------ 关卡

        private void load(int lv) {
            String[] p = LEVELS[lv].split(",");
            n = Integer.parseInt(p[0]); pat = Integer.parseInt(p[1]); par = Integer.parseInt(p[2]);
            lit = Long.parseLong(p[3], 16);
            for (int i = 0; i < n * n; i++) { vis[i] = visFrom[i] = ((lit >> i) & 1) != 0 ? 1 : 0; visAt[i] = -9; }
            moves = 0;
            curX = curY = n / 2; cx_ = curX; cy_ = curY;
            hintFor = -1; hintCell = -1;
            winT = -1; newBest = false;
            bits.clear(); pops.clear();
        }

        private void setState(int s) { state = s; cardT = 0; cardAge = 0; selX = -1; }

        private void start(int lv) {
            level = lv;
            load(lv);
            setState(PLAY);
            idleT = 0;
            prefs.edit().putInt("level" + sfx_, lv).apply();
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void press(int x, int y) {
            long m = Logic.mask(n, pat, x, y);
            lit ^= m;
            moves++;
            movePulse = 1;
            for (int i = 0; i < n * n; i++) {
                if (((m >> i) & 1) == 0) continue;
                int ix = i % n, iy = i / n;
                visFrom[i] = vis[i];
                visAt[i] = time + 0.06f * (Math.abs(ix - x) + Math.abs(iy - y));   // 从按下的那颗一圈圈扩散出去
            }
            boolean on = ((lit >> (y * n + x)) & 1) != 0;
            sound(on ? Sfx.ON : Sfx.OFF);
            if (lit == Logic.full(n)) winT = 0;
        }

        private void win() {
            winStars = moves <= par ? 3 : moves <= par + 2 ? 2 : 1;
            int old = prefs.getInt("stars" + level + sfx_, 0);
            SharedPreferences.Editor e = prefs.edit();
            if (winStars > old) e.putInt("stars" + level + sfx_, winStars);
            int bm = prefs.getInt("best" + level + sfx_, 0);
            if (bm == 0 || moves < bm) { e.putInt("best" + level + sfx_, moves); newBest = bm != 0; }
            if (level + 1 > unlocked && level + 1 < nLevels) { unlocked = level + 1; e.putInt("unlocked" + sfx_, unlocked); }
            e.apply();
            setState(WIN);
            if (music != null) music.pause();
            sound(Sfx.WIN);
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { setState(PAUSE); menuSel = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                setState(PAUSE); menuSel = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == WIN) { setState(TITLE); load(level); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyDown(int k, int repeat) {
            idleT = 0;
            if (isOk(k)) {
                if (repeat > 0) return true;   // 单次操作，忽略按住连发
                if (state == PLAY) { if (winT < 0) press(curX, curY); }
                else ok();
                return true;
            }
            int d;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: d = 0; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: d = 1; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: d = 2; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: d = 3; break;
                default: return false;
            }
            if (state == PLAY) {
                if (repeat > 0 && repeat % 2 == 1) return true;   // 按住时慢一点连走
                int nx = curX + (d == 1 ? 1 : d == 3 ? -1 : 0), ny = curY + (d == 2 ? 1 : d == 0 ? -1 : 0);
                if (nx >= 0 && ny >= 0 && nx < n && ny < n) { curX = nx; curY = ny; sound(Sfx.MOVE); }
                else if (repeat == 0) sound(Sfx.BUMP);
                return true;
            }
            if (repeat > 0) return true;
            if (d == 0) { musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); }
            else if (d == 2) { soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); }
            else {
                int dx = d == 1 ? 1 : -1;
                if (state == TITLE) {
                    int nl = Math.max(0, Math.min(unlocked, level + dx));
                    if (nl != level) { level = nl; load(level); sound(Sfx.CLICK); } else sound(Sfx.BUMP);
                } else if (state == PAUSE) { menuSel = (menuSel + dx + 3) % 3; sound(Sfx.CLICK); }
            }
            return true;
        }

        private void ok() {
            switch (state) {
                case TITLE: start(level); break;
                case PAUSE:
                    if (menuSel == 0) { state = PLAY; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }
                    else if (menuSel == 1) start(level);
                    else { setState(TITLE); load(level); sound(Sfx.CLICK); }
                    break;
                case WIN:
                    if (level + 1 < nLevels) start(level + 1);
                    else { setState(TITLE); level = 0; load(0); sound(Sfx.CLICK); }
                    break;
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
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            cardT = Math.min(1, cardT + dt / 0.38f);
            cardAge += dt;
            movePulse = Math.max(0, movePulse - dt * 4);
            float k = 1 - (float) Math.exp(-dt * 16);   // 光标指数缓出
            cx_ += (curX - cx_) * k; cy_ += (curY - cy_) * k;
            if (state == PLAY) idleT += dt;
            for (int i = 0; i < n * n; i++) {
                float target = ((lit >> i) & 1) != 0 ? 1 : 0;
                float p = clamp01((time - visAt[i]) / 0.35f);
                vis[i] = visFrom[i] + (target - visFrom[i]) * easeOutCubic(p);
                if (p >= 1) visFrom[i] = target;
                if (p > 0 && p < 1 && target == 1 && visAt[i] > time - dt && visAt[i] <= time) sparkCell(i, 6);
            }
            if (state == PLAY && winT >= 0) {
                winT += dt;
                if (winT > 0.5f && winT - dt <= 0.5f) {
                    for (int i = 0; i < n * n; i++) sparkCell(i, 4);
                    pop(W / 2, 220, "全亮啦！", Color.rgb(255, 236, 140), 72);
                }
                if (winT > 1.4f) win();
            }
            for (int i = bits.size() - 1; i >= 0; i--) {
                Bit b = bits.get(i);
                b.life -= dt;
                if (b.life <= 0) { freeBits.add(bits.remove(i)); continue; }
                b.x += b.vx * dt; b.y += b.vy * dt;
                b.vx *= 1 - dt * 2.5f; b.vy = b.vy * (1 - dt * 2.5f) + 60 * dt;
            }
            for (int i = pops.size() - 1; i >= 0; i--) { Pop p = pops.get(i); p.age += dt; if (p.age >= p.life) pops.remove(i); }
        }

        private void sparkCell(int i, int cnt) {
            float cs = cellSize(), gx = gridX(cs), gy = gridY(cs);
            float x = gx + (i % n + 0.5f) * cs, y = gy + (i / n + 0.5f) * cs;
            for (int j = 0; j < cnt; j++) {
                Bit b = freeBits.isEmpty() ? new Bit() : freeBits.remove(freeBits.size() - 1);
                double a = random.nextDouble() * Math.PI * 2;
                float sp = 80 + random.nextFloat() * 160;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp;
                b.max = b.life = 0.5f + random.nextFloat() * 0.4f;
                b.size = 6 + random.nextFloat() * 8;
                b.color = random.nextInt(3) == 0 ? Color.WHITE : Color.rgb(255, 224, 110);
                b.star = random.nextBoolean();
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.2f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float cellSize() { return Math.min(Math.min(660f / n, 1100f / n), 150); }
        private float gridX(float cs) { return W / 2 - cs * n / 2; }
        private float gridY(float cs) { return 505 - cs * n / 2; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(10, 14, 44), Color.rgb(28, 30, 84), Color.rgb(58, 44, 110)}, null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留透明度把背景压暗
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            float s = Math.min(w / W, h / H);
            c.save();
            c.translate((w - W * s) / 2, (h - H * s) / 2);
            c.scale(s, s);

            // 背景里一闪一闪的小星星
            for (int i = 0; i < skyX.length; i++) {
                float a = 0.35f + 0.35f * (float) Math.sin(time * 1.3f + skyP[i]);
                paint.setColor(Color.argb((int) (255 * a), 255, 255, 230));
                c.drawCircle(skyX[i], skyY[i], 2 + (i % 3), paint);
            }
            drawBoard(c);
            drawFx(c);
            drawHud(c);
            if (state != PLAY) drawCard(c);
            c.restore();
        }

        private void drawStar(Canvas c, float x, float y, float r, int color) {
            paint.setColor(color);
            c.save();
            c.translate(x, y);
            c.scale(r, r);
            c.drawPath(star, paint);
            c.restore();
        }

        private void drawBoard(Canvas c) {
            float cs = cellSize(), gx = gridX(cs), gy = gridY(cs);
            // 底板
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(gx - 18, gy - 18, gx + cs * n + 18, gy + cs * n + 18);
            c.drawRoundRect(rect, 36, 36, paint);

            // 光标后面的碰撞范围预览（淡淡的圈）
            boolean showCursor = state == PLAY && winT < 0;
            long prev = showCursor ? Logic.mask(n, pat, curX, curY) : 0;

            for (int i = 0; i < n * n; i++) {
                int x = i % n, y = i / n;
                float px = gx + (x + 0.5f) * cs, py = gy + (y + 0.5f) * cs;
                paint.setColor(Color.argb(40, 0, 0, 30));
                rect.set(px - cs * 0.44f, py - cs * 0.44f, px + cs * 0.44f, py + cs * 0.44f);
                c.drawRoundRect(rect, cs * 0.18f, cs * 0.18f, paint);
                if (((prev >> i) & 1) != 0) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(cs * 0.04f);
                    paint.setColor(Color.argb(90 + (int) (50 * Math.sin(time * 5)), 180, 220, 255));
                    c.drawRoundRect(rect, cs * 0.18f, cs * 0.18f, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                float v = vis[i];
                float p = clamp01((time - visAt[i]) / 0.35f);
                boolean on = ((lit >> i) & 1) != 0;
                // 点亮时用 easeOutBack 鼓一下；熄灭时轻轻缩一下
                float k = p < 1 ? (on ? 0.75f + 0.25f * easeOutBack(p) : 1 - 0.15f * (float) Math.sin(p * Math.PI)) : 1;
                if (winT > 0.5f) k *= 1 + 0.08f * (float) Math.sin((winT - 0.5f) * 10 - (x + y) * 0.8f);
                float r = cs * 0.36f * k;
                if (v > 0.02f) {   // 光晕
                    paint.setShader(glow);
                    paint.setAlpha((int) (255 * v));
                    c.save();
                    c.translate(px, py);
                    float gr = cs * (0.7f + 0.05f * (float) Math.sin(time * 3 + i));
                    c.scale(gr, gr);
                    c.drawCircle(0, 0, 1, paint);
                    c.restore();
                    paint.setShader(null);
                    paint.setAlpha(255);
                }
                int dim = Color.rgb(70, 76, 120), br = Color.rgb(255, 222, 89);
                drawStar(c, px, py + cs * 0.02f, r, lerpColor(dim, br, v));
                if (v > 0.5f) drawStar(c, px - r * 0.12f, py - r * 0.1f, r * 0.42f, Color.argb((int) (200 * (v - 0.5f) * 2), 255, 250, 210));
                else {   // 暗着的星星：小眼睛闭着
                    paint.setColor(Color.argb(140, 30, 30, 60));
                    c.drawRect(px - r * 0.3f, py, px - r * 0.1f, py + r * 0.06f, paint);
                    c.drawRect(px + r * 0.1f, py, px + r * 0.3f, py + r * 0.06f, paint);
                }
                if (v > 0.5f) {   // 亮着的星星：笑眯眯
                    paint.setColor(Color.argb((int) (220 * v), 120, 70, 20));
                    c.drawCircle(px - r * 0.2f, py + r * 0.02f, r * 0.06f, paint);
                    c.drawCircle(px + r * 0.2f, py + r * 0.02f, r * 0.06f, paint);
                }
            }

            if (showCursor) {   // 光标：白色圆角框，指数缓动滑过去，呼吸一下
                float px = gx + (cx_ + 0.5f) * cs, py = gy + (cy_ + 0.5f) * cs;
                float br = 1 + 0.04f * (float) Math.sin(time * 6);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cs * 0.07f);
                paint.setColor(Color.WHITE);
                float hs = cs * 0.48f * br;
                rect.set(px - hs, py - hs, px + hs, py + hs);
                c.drawRoundRect(rect, cs * 0.2f, cs * 0.2f, paint);
                paint.setStyle(Paint.Style.FILL);
            }

            if (baby && state == PLAY && winT < 0) drawHint(c, cs, gx, gy);
        }

        /** 宝宝模式：停 2.5 秒后出现一只小手，上下点着下一颗该按的星星。 */
        private void drawHint(Canvas c, float cs, float gx, float gy) {
            if (hintFor != lit) {
                hintFor = lit;
                hintSol = Logic.solve(n, pat, lit);
                hintCell = -1;
                if (hintSol > 0) {   // 选离光标最近的那颗
                    int bd = 999;
                    for (int i = 0; i < n * n; i++)
                        if (((hintSol >> i) & 1) != 0) {
                            int d = Math.abs(i % n - curX) + Math.abs(i / n - curY);
                            if (d < bd) { bd = d; hintCell = i; }
                        }
                }
            }
            if (hintCell < 0 || idleT < 2.5f) return;
            float a = easeOutCubic(clamp01((idleT - 2.5f) / 0.5f));
            float px = gx + (hintCell % n + 0.5f) * cs, py = gy + (hintCell / n + 0.5f) * cs;
            float ph = (idleT * 1.6f) % 1f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(cs * 0.05f);
            paint.setColor(Color.argb((int) (230 * a * (1 - ph)), 255, 240, 160));
            c.drawCircle(px, py, cs * (0.3f + 0.35f * easeOutCubic(ph)), paint);
            paint.setStyle(Paint.Style.FILL);
            float bob = (float) Math.abs(Math.sin(idleT * Math.PI * 1.6f));
            text.setTextSize(cs * 0.55f);
            text.setColor(Color.argb((int) (255 * a), 255, 255, 255));
            c.drawText("👆", px + cs * 0.12f, py + cs * 0.62f + bob * cs * 0.12f, text);
        }

        private static int lerpColor(int a, int b, float t) {
            t = t < 0 ? 0 : t > 1 ? 1 : t;
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private void drawFx(Canvas c) {
            for (int i = 0; i < bits.size(); i++) {
                Bit b = bits.get(i);
                float a = b.life / b.max;
                int col = b.color;
                if (b.star) drawStar(c, b.x, b.y, b.size * (0.5f + 0.5f * a), Color.argb((int) (255 * a), Color.red(col), Color.green(col), Color.blue(col)));
                else { paint.setColor(Color.argb((int) (255 * a), Color.red(col), Color.green(col), Color.blue(col))); c.drawCircle(b.x, b.y, b.size * 0.4f * a + 1, paint); }
            }
            for (int i = 0; i < pops.size(); i++) {
                Pop p = pops.get(i);
                float t = p.age / p.life, k = easeOutBack(clamp01(p.age / 0.3f));
                float y = p.y - 60 * easeOutCubic(t);
                text.setTextSize(p.size * k);
                text.setColor(Color.argb((int) (255 * (t < 0.7f ? 1 : 1 - (t - 0.7f) / 0.3f)), Color.red(p.color), Color.green(p.color), Color.blue(p.color)));
                c.drawText(p.s, p.x, y, text);
            }
        }

        private void pill(Canvas c, float left, float cy, String str, float size, int fg, float k, float pw) {
            text.setTextSize(size);
            float ph = size * 1.7f, cx = left + pw / 2;
            c.save();
            c.scale(k, k, cx, cy);
            paint.setColor(Color.argb(90, 0, 0, 0));
            rect.set(left, cy - ph / 2, left + pw, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度、靠左：数字变了也不左右晃
            c.drawText(str, left + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c) {
            if (state == TITLE) return;
            float size = 38, cy = 62;
            String a = "第 " + (level + 1) + " 关";
            float wa = pw("第 88 关", size);
            pill(c, 40, cy, a, size, Color.rgb(255, 222, 89), 1, wa);
            String b = "步数 " + moves + "  最少 " + par;
            float wb = pw("步数 888  最少 88", size);
            pill(c, W - 40 - wb, cy, b, size, Color.WHITE, 1 + 0.06f * (float) Math.sin(movePulse * Math.PI), wb);
            if (baby) pill(c, 40, cy + 74, "👶 宝宝模式", 30, Color.rgb(255, 205, 210), 1, pw("👶 宝宝模式", 30));
            // 碰法示意：右下角一个小 5×5 图
            drawPatternIcon(c, W - 130, 800, 18, pat);
            text.setTextSize(28);
            text.setColor(Color.argb(160, 255, 255, 255));
            c.drawText("OK 点星星", W / 2, 880, text);
        }

        /** 小图：中间一格 + 会被一起翻转的格子。 */
        private void drawPatternIcon(Canvas c, float cx, float cy, float u, int p) {
            paint.setColor(Color.argb(80, 0, 0, 0));
            rect.set(cx - u * 2.8f, cy - u * 2.8f, cx + u * 2.8f, cy + u * 2.8f);
            c.drawRoundRect(rect, u, u, paint);
            long m = Logic.mask(5, p, 2, 2);
            for (int i = 0; i < 25; i++) {
                float x = cx + (i % 5 - 2) * u * 1.05f, y = cy + (i / 5 - 2) * u * 1.05f;
                boolean on = ((m >> i) & 1) != 0;
                if (i == 12) drawStar(c, x, y, u * 0.62f, Color.WHITE);
                else if (on) drawStar(c, x, y, u * 0.55f, Color.rgb(255, 222, 89));
                else { paint.setColor(Color.argb(50, 255, 255, 255)); c.drawCircle(x, y, u * 0.12f, paint); }
            }
        }

        // ------------------------------------------------------------ 卡片

        private void drawCard(Canvas c) {
            float t = cardT, e = easeOutBack(t);
            paint.setColor(Color.argb((int) ((state == WIN ? 100 : 150) * easeOutCubic(t)), 0, 0, 20));
            c.drawRect(-2000, -2000, W + 2000, H + 2000, paint);
            float cw = 1080, ch = 660, cx = W / 2, cy = 470;
            c.save();
            c.translate(0, (1 - e) * 110);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, cx, cy);
            paint.setColor(Color.argb(240, 30, 32, 80));
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2);
            c.drawRoundRect(rect, 44, 44, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4);
            paint.setColor(Color.argb(90, 255, 222, 89));
            c.drawRoundRect(rect, 44, 44, paint);
            paint.setStyle(Paint.Style.FILL);
            float top = cy - ch / 2;
            String hint;
            if (state == TITLE) {
                drawStar(c, cx - 230, top + 78, 34 + 3 * (float) Math.sin(time * 3), Color.rgb(255, 222, 89));
                drawStar(c, cx + 230, top + 78, 34 + 3 * (float) Math.sin(time * 3 + 1), Color.rgb(255, 222, 89));
                text.setColor(Color.rgb(255, 236, 140));
                text.setTextSize(76);
                c.drawText("点亮星星", cx, top + 104, text);
                drawLevelGrid(c, cx, top + 150, cw - 120);
                hint = "◀ ▶ 选关　OK 开始";
            } else if (state == PAUSE) {
                text.setColor(Color.rgb(255, 236, 140));
                text.setTextSize(72);
                c.drawText("休息一下", cx, top + 110, text);
                drawMenu(c, cx, top + 290);
                hint = "OK 确定　再按返回 退出";
            } else {
                text.setColor(Color.rgb(255, 236, 140));
                text.setTextSize(78);
                c.drawText(level + 1 < nLevels ? "真棒！" : "全部点亮啦！", cx, top + 110, text);
                for (int i = 0; i < 3; i++) {   // 星星一颗一颗弹出来
                    float sp = (cardAge - 0.3f - i * 0.2f) / 0.35f;
                    float sk = easeOutBack(clamp01(sp));
                    if (sk <= 0) continue;
                    boolean got = i < winStars;
                    drawStar(c, cx + (i - 1) * 150, top + 250 - (i == 1 ? 20 : 0), 62 * sk, got ? Color.rgb(255, 222, 89) : Color.argb(90, 255, 255, 255));
                }
                text.setColor(Color.WHITE);
                text.setTextSize(40);
                c.drawText("步数 " + moves + "　最少 " + par + (newBest ? "　新纪录！" : ""), cx, top + 390, text);
                hint = level + 1 < nLevels ? "OK 下一关" : "OK 回到第一关";
            }
            drawToggles(c, cx, top + 500);
            text.setColor(Color.WHITE);
            text.setTextSize(40);
            c.drawText(hint, cx, top + 610, text);
            c.restore();
        }

        /** ▲ 音乐 ▼ 音效：两个小图标，关掉时画一道斜杠。 */
        private void drawToggles(Canvas c, float cx, float cy) {
            String[] ic = {"🎵", "🔊"};
            boolean[] on = {musicOn, soundOn};
            String[] key = {"▲", "▼"};
            for (int i = 0; i < 2; i++) {
                float x = cx + (i == 0 ? -110 : 110);
                paint.setColor(Color.argb(on[i] ? 70 : 30, 255, 255, 255));
                rect.set(x - 90, cy - 38, x + 90, cy + 38);
                c.drawRoundRect(rect, 38, 38, paint);
                text.setTextSize(30);
                text.setColor(Color.argb(200, 255, 255, 255));
                c.drawText(key[i], x - 45, cy + 11, text);
                text.setTextSize(42);
                text.setColor(on[i] ? Color.WHITE : Color.argb(110, 255, 255, 255));
                c.drawText(ic[i], x + 30, cy + 15, text);
                if (!on[i]) {
                    paint.setStrokeWidth(6);
                    paint.setColor(Color.rgb(255, 120, 120));
                    c.drawLine(x + 5, cy + 26, x + 55, cy - 26, paint);
                }
            }
        }

        private void drawLevelGrid(Canvas c, float cx, float top, float width) {
            int cols = nLevels <= 12 ? 6 : nLevels <= 24 ? 8 : 10;
            int rows = (nLevels + cols - 1) / cols;
            float tw = Math.min(width / cols, 112), th = Math.min(tw * 0.95f, 270f / rows);
            float left = cx - tw * cols / 2;
            float sx = left + (level % cols) * tw, sy = top + (level / cols) * th;
            if (selX < 0) { selX = sx; selY = sy; }
            selX += (sx - selX) * 0.25f; selY += (sy - selY) * 0.25f;   // 选框缓动滑过去
            paint.setColor(Color.WHITE);
            rect.set(selX + 2, selY + 2, selX + tw - 2, selY + th - 2);
            c.drawRoundRect(rect, 22, 22, paint);
            for (int i = 0; i < nLevels; i++) {
                float x = left + (i % cols) * tw, y = top + (i / cols) * th;
                boolean open = i <= unlocked, sel = i == level;
                if (!sel) {
                    paint.setColor(open ? Color.argb(60, 255, 255, 255) : Color.argb(22, 255, 255, 255));
                    rect.set(x + 7, y + 7, x + tw - 7, y + th - 7);
                    c.drawRoundRect(rect, 18, 18, paint);
                }
                if (open) {
                    text.setColor(sel ? Color.rgb(30, 32, 80) : Color.WHITE);
                    text.setTextSize(th * 0.38f);
                    c.drawText(String.valueOf(i + 1), x + tw / 2, y + th * 0.52f, text);
                    int st = prefs.getInt("stars" + i + sfx_, 0);
                    for (int j = 0; j < 3; j++)
                        drawStar(c, x + tw / 2 + (j - 1) * th * 0.2f, y + th * 0.76f, th * 0.085f,
                                j < st ? Color.rgb(255, 200, 40) : (sel ? Color.argb(70, 30, 32, 80) : Color.argb(70, 255, 255, 255)));
                } else {
                    text.setTextSize(th * 0.34f);
                    text.setColor(Color.WHITE);
                    c.drawText("🔒", x + tw / 2, y + th * 0.62f, text);
                }
            }
        }

        /** 暂停菜单：继续 / 重玩 / 选关 三个大图标按钮，黄色高亮缓动滑动。 */
        private void drawMenu(Canvas c, float cx, float cy) {
            float iw = 220, gap = 260;
            float tx = cx + (menuSel - 1) * gap;
            if (selX < 0) selX = tx;
            selX += (tx - selX) * 0.25f;
            for (int i = 0; i < 3; i++) {
                float x = cx + (i - 1) * gap;
                paint.setColor(Color.argb(50, 255, 255, 255));
                rect.set(x - iw / 2, cy - 90, x + iw / 2, cy + 90);
                c.drawRoundRect(rect, 40, 40, paint);
            }
            paint.setColor(Color.rgb(255, 222, 89));
            rect.set(selX - iw / 2, cy - 90, selX + iw / 2, cy + 90);
            c.drawRoundRect(rect, 40, 40, paint);
            String[] lab = {"继续", "重玩", "选关"};
            for (int i = 0; i < 3; i++) {
                float x = cx + (i - 1) * gap;
                int col = i == menuSel ? Color.rgb(30, 32, 80) : Color.WHITE;
                drawIcon(c, i, x, cy - 22, 40, col);
                text.setColor(col);
                text.setTextSize(36);
                c.drawText(lab[i], x, cy + 66, text);
            }
        }

        private void drawIcon(Canvas c, int kind, float x, float y, float r, int col) {
            paint.setColor(col);
            if (kind == 0) {   // 播放三角
                path.reset();
                path.moveTo(x - r * 0.6f, y - r * 0.8f); path.lineTo(x + r * 0.85f, y); path.lineTo(x - r * 0.6f, y + r * 0.8f); path.close();
                c.drawPath(path, paint);
            } else if (kind == 1) {   // 转圈箭头
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(r * 0.28f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                rect.set(x - r * 0.75f, y - r * 0.75f, x + r * 0.75f, y + r * 0.75f);
                c.drawArc(rect, -60, 290, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setStrokeCap(Paint.Cap.BUTT);
                float ax = x + r * 0.75f * (float) Math.cos(Math.toRadians(-60)), ay = y + r * 0.75f * (float) Math.sin(Math.toRadians(-60));
                path.reset();
                path.moveTo(ax + r * 0.4f, ay - r * 0.05f); path.lineTo(ax - r * 0.25f, ay - r * 0.45f); path.lineTo(ax - r * 0.1f, ay + r * 0.35f); path.close();
                c.drawPath(path, paint);
            } else {   // 四个小方块
                float q = r * 0.42f;
                for (int i = 0; i < 4; i++) {
                    float ox = (i % 2 == 0 ? -1 : 1) * q * 1.15f, oy = (i < 2 ? -1 : 1) * q * 1.15f;
                    rect.set(x + ox - q, y + oy - q, x + ox + q, y + oy + q);
                    c.drawRoundRect(rect, q * 0.35f, q * 0.35f, paint);
                }
            }
        }
    }
}
