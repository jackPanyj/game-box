package com.jack.tvstepdraw;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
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

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Random;

/**
 * 一步步画：选一张简笔画，按步骤一笔一笔画出来。
 * 每一步先演示新的一笔（虚线慢慢画出来），小朋友按住 OK 移动画笔描一遍；点一下 OK 就让画笔自己画。
 * 全部画完后用调色板涂颜色，按 ✔ 收进「我的画」。
 * 返回键打开暂停卡片（继续 / 重画 / 回家），卡片上再按返回退出。
 * 宝宝模式：描线允许偏得更远、描一半多就算过，演示更慢，画笔更稳。
 */
public class StepDrawActivity extends Activity {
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
            float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X), hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            float sx = e.getAxisValue(MotionEvent.AXIS_X), sy = e.getAxisValue(MotionEvent.AXIS_Y);
            if (game.analog()) {   // 画画时：摇杆和十字键直接控制画笔速度
                game.stick(Math.abs(hx) > 0.5f ? hx : sx, Math.abs(hy) > 0.5f ? hy : sy);
                return true;
            }
            float x = hx, y = hy;
            if (Math.abs(x) < 0.5f && Math.abs(y) < 0.5f) { x = sx; y = sy; }
            int dir = -1;
            if (Math.max(Math.abs(x), Math.abs(y)) >= 0.5f) dir = Math.abs(x) > Math.abs(y) ? (x > 0 ? 1 : 3) : (y > 0 ? 2 : 0);
            if (dir != padDir) { if (dir >= 0) game.keyDown(PAD_KEYS[dir], 0); padDir = dir; }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    /** 一笔：采样点（间距不超过 6）、累计长度、画实线用的 Path。坐标都是 600×600 画纸。 */
    static final class Stroke {
        float[] x, y, cum;
        int n;
        float len;
        Path path;
    }

    /** 小朋友自己描的一笔。 */
    static final class Ink {
        final Path path = new Path();
        float lx, ly;
    }

    static final class Spark { float x, y, vx, vy, life, max, size, rot; int color; boolean star; }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final float PX = 70, PY = 110, PS = 750;      // 画纸
        private static final float K = PS / 600f;                   // 画纸坐标 → 虚拟画布
        private static final int MW = 400;                          // 涂色分区用的位图大小
        private static final int HOME = 0, DRAW = 1, MENU = 2, GALLERY = 3, VIEW = 4;
        private static final int UNDO_BTN = 10, DONE_BTN = 11;
        private static final int LINE = Color.rgb(55, 48, 52);
        private static final int INK = Color.rgb(66, 133, 244);
        private static final int[] PALETTE = {
                Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 235, 59), Color.rgb(156, 204, 101), Color.rgb(67, 160, 71),
                Color.rgb(79, 195, 247), Color.rgb(30, 136, 229), Color.rgb(171, 71, 188), Color.rgb(240, 98, 146), Color.rgb(141, 110, 99)};
        private static final int ACCENT = Color.rgb(94, 53, 177);

        private final boolean baby = KidCare.baby();
        private final float tolerance = baby ? 50 : 32;            // 描线允许偏多远（画纸单位）
        private final float needCover = baby ? 0.6f : 0.8f;         // 描到多少就算这一步画好了
        private final float maxSpeed = baby ? 700 : 900, drawSpeed = baby ? 420 : 560;

        private final Stroke[][][] subjects = new Stroke[Subjects.NAMES.length][][];
        private final boolean[] doneSubj = new boolean[Subjects.NAMES.length];
        private final ArrayList<Ink> inks = new ArrayList<>();
        private final ArrayList<Spark> sparks = new ArrayList<>(), sparkPool = new ArrayList<>();
        private final ArrayList<String> arts = new ArrayList<>();
        private final HashMap<String, Bitmap> thumbs = new HashMap<>();
        private final ArrayList<int[]> undo = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Context ctx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final Rect dst = new Rect();
        private final float[] seg = new float[4096];
        private final Path tmpPath = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = HOME, sel, menuSel, subj, step, galSel, color;
        private float time, homeT, enterT, cardT, viewT, viewDir, pressT = 9;
        private final float[] tileK = new float[Subjects.NAMES.length + 1];
        private final float[] swatchK = new float[12];
        private float galScroll, galScrollTarget;
        // 画笔
        private float cx = PX + PS / 2, cy = PY + PS / 2, vx, vy, stickX, stickY;
        private boolean left, right, up, down, okHeld, newInk;
        private float okDownAt, inkAtDown, inkLen, inkSoundAcc;
        // 当前这一步
        private float guideT, autoT = -1, doneT = -1;
        private boolean[] covered;
        private int coveredN, sampleN;
        private float stepLen;
        private float stepPulse = 9, shownStep;
        // 涂色
        private boolean coloring;
        private float colorT, celebrateT = 9;
        private int[] label, start, pix, regColors, pixels;
        private int regions;
        private Bitmap fillBmp;
        private boolean bmpDirty, saved, pendingView;
        private String artName;
        private int fillRegion = -1, fillDone, fillN, fillArgb;
        private int[] fillOrder;
        private float fillT, fillDur, ringX, ringY, ringT = 9;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            ctx = context;
            prefs = context.getSharedPreferences("stepdraw", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            sel = Math.min(Subjects.NAMES.length, prefs.getInt("sel", 1));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
            text.setFontFeatureSettings("tnum");
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            for (int i = 0; i < subjects.length; i++) {
                subjects[i] = parse(Subjects.STEPS[i]);
                doneSubj[i] = prefs.getBoolean("done" + i, false);
            }
            java.util.Arrays.fill(tileK, 1);
            java.util.Arrays.fill(swatchK, 1);
            String list = prefs.getString("arts", "");
            for (String a : list.split(",")) if (a.length() > 0) arts.add(a);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 解析简笔画

        private static Stroke[][] parse(String[] steps) {
            Stroke[][] out = new Stroke[steps.length][];
            for (int i = 0; i < steps.length; i++) {
                String[] shapes = steps[i].split(";");
                out[i] = new Stroke[shapes.length];
                for (int j = 0; j < shapes.length; j++) out[i][j] = shape(shapes[j].trim());
            }
            return out;
        }

        private static Stroke shape(String spec) {
            String[] t = spec.split("\\s+");
            char kind = t[0].charAt(0);
            float[] v = new float[t.length - 1];
            for (int i = 1; i < t.length; i++) v[i - 1] = Float.parseFloat(t[i]);
            ArrayList<float[]> pts = new ArrayList<>();
            switch (kind) {
                case 'C': ellipse(pts, v[0], v[1], v[2], v[2], -90, 360); break;
                case 'E': ellipse(pts, v[0], v[1], v[2], v[3], -90, 360); break;
                case 'A': ellipse(pts, v[0], v[1], v[2], v[3], v[4], v[5]); break;
                case 'L': case 'Z':
                    for (int i = 0; i + 1 < v.length; i += 2) pts.add(new float[]{v[i], v[i + 1]});
                    if (kind == 'Z') pts.add(new float[]{v[0], v[1]});
                    break;
                case 'Q':
                    for (int i = 0; i <= 32; i++) {
                        float u = i / 32f, a = (1 - u) * (1 - u), b = 2 * (1 - u) * u, c = u * u;
                        pts.add(new float[]{a * v[0] + b * v[2] + c * v[4], a * v[1] + b * v[3] + c * v[5]});
                    }
                    break;
                case 'R':
                    pts.add(new float[]{v[0], v[1]}); pts.add(new float[]{v[2], v[1]}); pts.add(new float[]{v[2], v[3]});
                    pts.add(new float[]{v[0], v[3]}); pts.add(new float[]{v[0], v[1]});
                    break;
                case 'S': {
                    int n = (int) (v[3] * 90);
                    for (int i = 0; i <= n; i++) {
                        float u = i / (float) n, ang = (float) Math.toRadians(-90 + 360 * v[3] * u), r = v[2] * (1 - 0.9f * u);
                        pts.add(new float[]{v[0] + (float) Math.cos(ang) * r, v[1] + (float) Math.sin(ang) * r});
                    }
                    break;
                }
            }
            // 细分：相邻两点不超过 6 个单位，方便判断描得准不准、画虚线
            ArrayList<float[]> fine = new ArrayList<>();
            fine.add(pts.get(0));
            for (int i = 1; i < pts.size(); i++) {
                float[] a = pts.get(i - 1), b = pts.get(i);
                float d = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
                int k = Math.max(1, (int) Math.ceil(d / 6));
                for (int j = 1; j <= k; j++) fine.add(new float[]{a[0] + (b[0] - a[0]) * j / k, a[1] + (b[1] - a[1]) * j / k});
            }
            Stroke s = new Stroke();
            s.n = fine.size();
            s.x = new float[s.n]; s.y = new float[s.n]; s.cum = new float[s.n];
            s.path = new Path();
            for (int i = 0; i < s.n; i++) {
                s.x[i] = fine.get(i)[0]; s.y[i] = fine.get(i)[1];
                if (i > 0) s.cum[i] = s.cum[i - 1] + (float) Math.hypot(s.x[i] - s.x[i - 1], s.y[i] - s.y[i - 1]);
                if (i == 0) s.path.moveTo(s.x[i], s.y[i]); else s.path.lineTo(s.x[i], s.y[i]);
            }
            s.len = s.cum[s.n - 1];
            return s;
        }

        private static void ellipse(ArrayList<float[]> pts, float cx, float cy, float rx, float ry, float a0, float sweep) {
            int n = Math.max(16, (int) (Math.abs(sweep) / 360f * 2 * Math.PI * Math.max(rx, ry) / 5));
            for (int i = 0; i <= n; i++) {
                double a = Math.toRadians(a0 + sweep * i / n);
                pts.add(new float[]{cx + (float) Math.cos(a) * rx, cy + (float) Math.sin(a) * ry});
            }
        }

        // ------------------------------------------------------------ 流程

        private void openSubject(int i) {
            subj = i;
            prefs.edit().putInt("sel", i + 1).apply();
            state = DRAW;
            enterT = 0;
            coloring = false;
            saved = false;
            celebrateT = 9;
            cx = PX + PS / 2; cy = PY + PS / 2; vx = vy = 0;
            beginStep(0);
            sound(Sfx.OPEN);
        }

        private void beginStep(int k) {
            step = k;
            inks.clear();
            inkLen = 0;
            guideT = 0; autoT = -1; doneT = -1;
            Stroke[] st = subjects[subj][k];
            sampleN = 0; stepLen = 0;
            for (Stroke s : st) { sampleN += s.n; stepLen += s.len; }
            covered = new boolean[sampleN];
            coveredN = 0;
            stepPulse = 0;
            if (k > 0) sound(Sfx.STEP);
        }

        private float demoDur() { return (baby ? 1.5f : 1f) * Math.min(2.2f, 0.6f + stepLen / 700f); }
        private float autoDur() { return Math.min(1.6f, 0.5f + stepLen / 900f); }

        private void startAuto() {
            if (coloring || doneT >= 0 || autoT >= 0) return;
            autoT = 0;
            okHeld = false;
            sound(Sfx.AUTO);
        }

        private void completeStep() {
            doneT = 0;
            okHeld = false;
            for (Stroke s : subjects[subj][step]) {
                for (int i = 0; i < s.n; i += Math.max(1, s.n / 5)) spawnSpark(s.x[i], s.y[i], true);
            }
            sound(Sfx.DONE);
        }

        private void addInk(float px, float py) {
            if (newInk || inks.isEmpty()) {
                Ink ink = new Ink();
                ink.path.moveTo(px, py);
                ink.path.lineTo(px + 0.1f, py);
                ink.lx = px; ink.ly = py;
                inks.add(ink);
                newInk = false;
            } else {
                Ink ink = inks.get(inks.size() - 1);
                float d = (float) Math.hypot(px - ink.lx, py - ink.ly);
                if (d < 4) return;
                ink.path.lineTo(px, py);
                ink.lx = px; ink.ly = py;
                inkLen += d;
                inkSoundAcc += d;
                if (inkSoundAcc > 40) { inkSoundAcc = 0; sound(Sfx.DRAW); }
            }
            // 标记附近的引导点为“描过了”
            float r2 = tolerance * tolerance;
            int base = 0;
            for (Stroke s : subjects[subj][step]) {
                for (int i = 0; i < s.n; i++) {
                    if (covered[base + i]) continue;
                    float dx = s.x[i] - px, dy = s.y[i] - py;
                    if (dx * dx + dy * dy <= r2) { covered[base + i] = true; coveredN++; }
                }
                base += s.n;
            }
            if (coveredN >= sampleN * needCover) completeStep();
        }

        private void nextAfterDone() {
            if (step + 1 < subjects[subj].length) beginStep(step + 1);
            else startColoring();
        }

        private void goHome() {
            if (coloring) saveArt(false);
            state = HOME;
            homeT = 0;
            coloring = false;
            sparks.clear();
            sound(Sfx.CLICK);
        }

        void onLeave() {
            hidden = true;
            finishFill();
            if (coloring && state != HOME) saveArt(false);
            left = right = up = down = okHeld = false; stickX = stickY = 0;
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        boolean analog() { return state == DRAW; }

        void stick(float x, float y) {
            stickX = Math.abs(x) > 0.15f ? x : 0;
            stickY = Math.abs(y) > 0.15f ? y : 0;
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 涂色

        private void startColoring() {
            coloring = true;
            colorT = 0;
            color = prefs.getInt("color", 0) % PALETTE.length;
            undo.clear();
            artName = "art" + System.currentTimeMillis() + ".png";
            saved = false;
            // 不抗锯齿地把所有线画到小位图上，找出被线围起来的区域
            Bitmap b = Bitmap.createBitmap(MW, MW, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.scale(MW / 600f, MW / 600f);
            Paint p = new Paint();
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(8); p.setColor(Color.BLACK);
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            for (Stroke[] st : subjects[subj]) for (Stroke s : st) c.drawPath(s.path, p);
            int n = MW * MW;
            int[] px = new int[n];
            b.getPixels(px, 0, MW, 0, 0, MW, MW);
            b.recycle();
            int[] lab = new int[n];
            for (int i = 0; i < n; i++) lab[i] = (px[i] >>> 24) > 100 ? -1 : -2;
            int[] queue = new int[n];
            int[] sizes = new int[256];
            int count = 0;
            for (int i = 0; i < n; i++) {
                if (lab[i] != -2) continue;
                if (count == sizes.length) sizes = java.util.Arrays.copyOf(sizes, count * 2);
                int head = 0, tail = 0;
                queue[tail++] = i; lab[i] = count;
                while (head < tail) {
                    int q = queue[head++], x = q % MW, y = q / MW;
                    if (x > 0 && lab[q - 1] == -2) { lab[q - 1] = count; queue[tail++] = q - 1; }
                    if (x < MW - 1 && lab[q + 1] == -2) { lab[q + 1] = count; queue[tail++] = q + 1; }
                    if (y > 0 && lab[q - MW] == -2) { lab[q - MW] = count; queue[tail++] = q - MW; }
                    if (y < MW - 1 && lab[q + MW] == -2) { lab[q + MW] = count; queue[tail++] = q + MW; }
                }
                sizes[count++] = tail;
            }
            int[] remap = new int[count];
            int rc = 0;
            for (int r = 0; r < count; r++) remap[r] = sizes[r] >= 20 ? rc++ : -1;
            int[] st = new int[rc + 1];
            for (int i = 0; i < n; i++) {
                if (lab[i] >= 0) lab[i] = remap[lab[i]];
                if (lab[i] >= 0) st[lab[i] + 1]++;
            }
            for (int r = 0; r < rc; r++) st[r + 1] += st[r];
            int[] pos = java.util.Arrays.copyOf(st, rc);
            int[] pp = new int[st[rc]];
            for (int i = 0; i < n; i++) if (lab[i] >= 0) pp[pos[lab[i]]++] = i;
            label = lab; start = st; pix = pp; regions = rc;
            regColors = new int[rc];
            java.util.Arrays.fill(regColors, -1);
            pixels = new int[n];
            java.util.Arrays.fill(pixels, Color.WHITE);
            if (fillBmp == null) fillBmp = Bitmap.createBitmap(MW, MW, Bitmap.Config.ARGB_8888);
            bmpDirty = true;
            sound(Sfx.OPEN);
        }

        private void fillAt(float wx, float wy) {
            finishFill();
            int mx = (int) ((wx - PX) / PS * MW), my = (int) ((wy - PY) / PS * MW);
            mx = Math.max(0, Math.min(MW - 1, mx)); my = Math.max(0, Math.min(MW - 1, my));
            int region = label[my * MW + mx];
            if (region < 0) {
                int bestD = Integer.MAX_VALUE;
                for (int dy = -6; dy <= 6; dy++)
                    for (int dx = -6; dx <= 6; dx++) {
                        int x = mx + dx, y = my + dy;
                        if (x < 0 || y < 0 || x >= MW || y >= MW) continue;
                        int r = label[y * MW + x], d = dx * dx + dy * dy;
                        if (r >= 0 && d < bestD) { bestD = d; region = r; }
                    }
            }
            if (region < 0 || regColors[region] == color) { sound(Sfx.BUMP); return; }
            ringX = wx; ringY = wy; ringT = 0;
            undo.add(new int[]{region, regColors[region]});
            if (undo.size() > 200) undo.remove(0);
            regColors[region] = color;
            // 颜色从画笔尖像水一样漫开
            int a = start[region], b = start[region + 1], n = b - a, maxD = 0;
            int[] dist = new int[n];
            for (int k = 0; k < n; k++) {
                int q = pix[a + k], ddx = q % MW - mx, ddy = q / MW - my;
                dist[k] = (int) Math.sqrt(ddx * ddx + ddy * ddy);
                if (dist[k] > maxD) maxD = dist[k];
            }
            int[] cnt = new int[maxD + 2];
            for (int k = 0; k < n; k++) cnt[dist[k] + 1]++;
            for (int d = 0; d <= maxD; d++) cnt[d + 1] += cnt[d];
            int[] order = new int[n];
            for (int k = 0; k < n; k++) order[cnt[dist[k]]++] = pix[a + k];
            fillOrder = order; fillN = n; fillDone = 0; fillT = 0;
            fillDur = 0.22f + Math.min(0.5f, n / 50000f);
            fillArgb = PALETTE[color];
            fillRegion = region;
            saved = false;
            sound(Sfx.FILL);
        }

        private void stepFill(float dt) {
            if (fillRegion < 0) return;
            fillT += dt;
            int target = fillT >= fillDur ? fillN : (int) (fillN * easeOutCubic(fillT / fillDur));
            for (int k = fillDone; k < target; k++) pixels[fillOrder[k]] = fillArgb;
            fillDone = target;
            bmpDirty = true;
            if (fillDone >= fillN) { fillRegion = -1; fillOrder = null; }
        }

        private void finishFill() {
            if (fillRegion < 0 || pixels == null) return;
            for (int k = fillDone; k < fillN; k++) pixels[fillOrder[k]] = fillArgb;
            fillDone = fillN;
            fillRegion = -1; fillOrder = null;
            bmpDirty = true;
        }

        private void undoLast() {
            if (undo.isEmpty()) { sound(Sfx.BUMP); return; }
            finishFill();
            int[] u = undo.remove(undo.size() - 1);
            int r = u[0];
            regColors[r] = u[1];
            int argb = u[1] < 0 ? Color.WHITE : PALETTE[u[1]];
            for (int k = start[r]; k < start[r + 1]; k++) pixels[pix[k]] = argb;
            bmpDirty = true;
            saved = false;
            sound(Sfx.PICK);
        }

        /** 把涂好的画存成 PNG，收进「我的画」。同一张画反复保存会覆盖同一个文件。 */
        private void saveArt(boolean celebrate) {
            finishFill();
            if (artName == null || pixels == null) return;
            if (!saved) {
                Bitmap out = Bitmap.createBitmap(MW, MW, Bitmap.Config.ARGB_8888);
                out.setPixels(pixels, 0, MW, 0, 0, MW, MW);
                Canvas c = new Canvas(out);
                c.scale(MW / 600f, MW / 600f);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7); p.setColor(LINE);
                p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
                for (Stroke[] st : subjects[subj]) for (Stroke s : st) c.drawPath(s.path, p);
                FileOutputStream fo = null;
                try {
                    fo = ctx.openFileOutput(artName, Context.MODE_PRIVATE);
                    out.compress(Bitmap.CompressFormat.PNG, 100, fo);
                } catch (Exception ignored) {
                } finally {
                    if (fo != null) try { fo.close(); } catch (Exception ignored) { }
                }
                Bitmap old = thumbs.put(artName, out);
                if (old != null && old != out) old.recycle();
                arts.remove(artName);
                arts.add(0, artName);
                while (arts.size() > 40) {   // 最多留 40 张，最旧的删掉
                    String gone = arts.remove(arts.size() - 1);
                    ctx.deleteFile(gone);
                    Bitmap g = thumbs.remove(gone);
                    if (g != null) g.recycle();
                }
                StringBuilder sb = new StringBuilder();
                for (String a : arts) { if (sb.length() > 0) sb.append(','); sb.append(a); }
                doneSubj[subj] = true;
                prefs.edit().putString("arts", sb.toString()).putBoolean("done" + subj, true).apply();
                saved = true;
            }
            if (celebrate) {
                celebrateT = 0;
                pendingView = true;
                for (int i = 0; i < 80; i++) {
                    Spark sp = obtain();
                    sp.x = random.nextFloat() * W; sp.y = -20 - random.nextFloat() * 300;
                    sp.vx = (random.nextFloat() - 0.5f) * 160; sp.vy = 160 + random.nextFloat() * 240;
                    sp.rot = random.nextFloat() * 360; sp.size = 9; sp.star = false;
                    sp.life = sp.max = 3.2f; sp.color = PALETTE[random.nextInt(PALETTE.length)];
                    sparks.add(sp);
                }
                sound(Sfx.WIN);
            }
        }

        private Bitmap thumb(String name) {
            Bitmap b = thumbs.get(name);
            if (b == null && !thumbs.containsKey(name)) {
                FileInputStream fi = null;
                try {
                    fi = ctx.openFileInput(name);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    b = BitmapFactory.decodeStream(fi, null, o);
                } catch (Exception ignored) {
                } finally {
                    if (fi != null) try { fi.close(); } catch (Exception ignored) { }
                }
                thumbs.put(name, b);
            }
            return b;
        }

        // ------------------------------------------------------------ 粒子

        private Spark obtain() {
            return sparkPool.isEmpty() ? new Spark() : sparkPool.remove(sparkPool.size() - 1);
        }

        private void spawnSpark(float paperX, float paperY, boolean star) {
            Spark sp = obtain();
            sp.x = PX + paperX * K; sp.y = PY + paperY * K;
            float a = random.nextFloat() * 6.283f, v = 60 + random.nextFloat() * 120;
            sp.vx = (float) Math.cos(a) * v; sp.vy = (float) Math.sin(a) * v - 40;
            sp.life = sp.max = 0.7f + random.nextFloat() * 0.4f;
            sp.size = 10 + random.nextFloat() * 10;
            sp.rot = random.nextFloat() * 360;
            sp.star = star;
            sp.color = PALETTE[random.nextInt(PALETTE.length)];
            sparks.add(sp);
        }

        // ------------------------------------------------------------ 调色板位置

        private float swatchX(int i) { return i < 10 ? 985 + (i % 5) * 118 : (i == UNDO_BTN ? 1060 : 1360); }
        private float swatchY(int i) { return i < 10 ? 330 + (i / 5) * 118 : 590; }

        private int hitTool(float x, float y) {
            for (int i = 0; i < 10; i++) {
                float dx = x - swatchX(i), dy = y - swatchY(i);
                if (dx * dx + dy * dy < 54 * 54) return i;
            }
            if (Math.abs(x - swatchX(UNDO_BTN)) < 110 && Math.abs(y - swatchY(UNDO_BTN)) < 60) return UNDO_BTN;
            if (Math.abs(x - swatchX(DONE_BTN)) < 130 && Math.abs(y - swatchY(DONE_BTN)) < 70) return DONE_BTN;
            return -1;
        }

        private boolean onPaper(float x, float y) { return x >= PX && x < PX + PS && y >= PY && y < PY + PS; }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == DRAW) {
                state = MENU; menuSel = 0; cardT = 0; finishFill();
                left = right = up = down = okHeld = false;
                sound(Sfx.CLICK);
                return false;
            }
            if (state == MENU) return true;   // 卡片上再按返回：退出（onPause 会自动保存）
            if (state == VIEW) { state = GALLERY; sound(Sfx.CLICK); return false; }
            if (state == GALLERY) { state = HOME; homeT = 0; sound(Sfx.CLICK); return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            if (state == DRAW) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: left = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: right = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP: up = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: down = true; return true;
                    case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_BUTTON_X:
                        if (repeat == 0) {
                            if (coloring) { color = (color + 1) % PALETTE.length; swatchK[color] = 1.5f; sound(Sfx.PICK); }
                            else startAuto();
                        }
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_Y:
                        if (repeat == 0 && coloring) undoLast();
                        return true;
                }
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    pressT = 0;
                    if (coloring) {
                        if (celebrateT < 2.4f) return true;
                        if (onPaper(cx, cy)) fillAt(cx, cy);
                        else {
                            int t = hitTool(cx, cy);
                            if (t == UNDO_BTN) { swatchK[UNDO_BTN] = 1.3f; undoLast(); }
                            else if (t == DONE_BTN) { swatchK[DONE_BTN] = 1.3f; saveArt(true); }
                            else if (t >= 0) { color = t; swatchK[t] = 1.5f; prefs.edit().putInt("color", color).apply(); sound(Sfx.PICK); }
                            else sound(Sfx.BUMP);
                        }
                    } else {
                        okHeld = true;
                        newInk = true;
                        okDownAt = time;
                        inkAtDown = inkLen;
                    }
                    return true;
                }
                return false;
            }
            if (repeat > 0 && !(k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT)) return true;
            if (state == HOME) {
                int cols = 7, r = sel / cols, c = sel % cols, total = Subjects.NAMES.length + 1;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: if (sel > 0) sel--; break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: if (sel < total - 1) sel++; break;
                    case KeyEvent.KEYCODE_DPAD_UP: if (r > 0) sel -= cols; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (sel + cols < total) sel += cols; break;
                    default:
                        if (isOk(k)) {
                            if (sel == 0) { state = GALLERY; galSel = 0; galScroll = galScrollTarget = 0; homeT = 0; sound(Sfx.OPEN); }
                            else openSubject(sel - 1);
                            return true;
                        }
                        return false;
                }
                sound(Sfx.MOVE);
                return true;
            }
            if (state == GALLERY) {
                int n = arts.size();
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: if (galSel > 0) galSel--; break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: if (galSel < n - 1) galSel++; break;
                    case KeyEvent.KEYCODE_DPAD_UP: if (galSel >= 5) galSel -= 5; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (galSel + 5 < n) galSel += 5; else if (galSel / 5 < (n - 1) / 5) galSel = n - 1; break;
                    default:
                        if (isOk(k)) {
                            if (n > 0) { state = VIEW; viewT = 0; viewDir = 0; sound(Sfx.OPEN); }
                            else { state = HOME; homeT = 0; sound(Sfx.CLICK); }
                            return true;
                        }
                        return false;
                }
                sound(Sfx.MOVE);
                return true;
            }
            if (state == VIEW) {
                int n = arts.size();
                if (k == KeyEvent.KEYCODE_DPAD_LEFT && galSel > 0) { galSel--; viewT = 0; viewDir = -1; sound(Sfx.MOVE); }
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && galSel < n - 1) { galSel++; viewT = 0; viewDir = 1; sound(Sfx.MOVE); }
                else if (isOk(k)) { state = GALLERY; sound(Sfx.CLICK); }
                return true;
            }
            // MENU
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: menuSel = (menuSel + 2) % 3; sound(Sfx.MOVE); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: menuSel = (menuSel + 1) % 3; sound(Sfx.MOVE); return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply();
                    if (music != null) { if (musicOn) music.resume(); else music.pause(); }
                    sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
            }
            if (isOk(k)) {
                if (menuSel == 0) { state = DRAW; sound(Sfx.CLICK); }
                else if (menuSel == 1) { if (coloring) saveArt(false); openSubject(subj); }
                else goHome();
                return true;
            }
            return false;
        }

        boolean keyUp(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: left = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: right = false; return true;
                case KeyEvent.KEYCODE_DPAD_UP: up = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: down = false; return true;
            }
            if (isOk(k)) {
                if (state == DRAW && !coloring && okHeld) {
                    okHeld = false;
                    // 点一下（很快松开、几乎没画）＝ 让画笔自己画
                    if (time - okDownAt < 0.3f && inkLen - inkAtDown < 20) startAuto();
                }
                okHeld = false;
                return true;
            }
            return false;
        }

        // ------------------------------------------------------------ 更新

        private void kick() {
            if (!frameScheduled && !hidden) { frameScheduled = true; Choreographer.getInstance().postFrameCallback(this); }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (musicOn && music != null) music.restart();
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
        public void doFrame(long nanos) {
            frameScheduled = false;
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            update(dt);
            invalidate();
            kick();
        }

        private void update(float dt) {
            time += dt;
            homeT += dt; enterT = Math.min(1, enterT + dt / 0.45f); cardT = Math.min(1, cardT + dt / 0.38f);
            viewT = Math.min(1, viewT + dt / 0.4f);
            pressT += dt; ringT += dt; stepPulse += dt; celebrateT += dt;
            colorT = Math.min(1, colorT + dt / 0.5f);
            shownStep += (step - shownStep) * Math.min(1, dt * 8);
            int total = Subjects.NAMES.length + 1;
            for (int i = 0; i < total; i++) tileK[i] += ((state == HOME && i == sel ? 1.1f : 1f) - tileK[i]) * Math.min(1, dt * 12);
            int hover = state == DRAW && coloring ? hitTool(cx, cy) : -1;
            for (int i = 0; i < 12; i++) {
                float target = i == hover ? 1.2f : (i == color && i < 10 ? 1.1f : 1f);
                swatchK[i] += (target - swatchK[i]) * Math.min(1, dt * 12);
            }
            galScrollTarget = Math.max(0, galSel / 5 - 1);
            galScroll += (galScrollTarget - galScroll) * Math.min(1, dt * 9);
            for (Iterator<Spark> it = sparks.iterator(); it.hasNext(); ) {
                Spark p = it.next();
                p.life -= dt; p.x += p.vx * dt; p.y += p.vy * dt; p.rot += 200 * dt;
                if (p.star) { p.vx *= 1 - dt * 2; p.vy = p.vy * (1 - dt * 2) + 60 * dt; }
                else p.vx += (float) Math.sin(time * 3 + p.rot) * 40 * dt;
                if (p.life <= 0 || p.y > H + 40) { it.remove(); sparkPool.add(p); }
            }
            if (pendingView && celebrateT >= 2.4f) {   // 横幅消失后去「我的画」看看刚画好的这张
                pendingView = false;
                if (state == DRAW || state == MENU) {
                    coloring = false;
                    state = VIEW; galSel = 0; galScroll = galScrollTarget = 0; homeT = 0; viewT = 0; viewDir = 0;
                    sound(Sfx.OPEN);
                }
            }
            if (state == DRAW) {
                // 画笔：按住方向键加速，松开后滑一小段停下（缓入缓出）；描线的时候慢一点更好控制
                float sp = okHeld ? drawSpeed : maxSpeed;
                float tx = ((right ? 1 : 0) - (left ? 1 : 0) + stickX) * sp;
                float ty = ((down ? 1 : 0) - (up ? 1 : 0) + stickY) * sp;
                vx += (tx - vx) * Math.min(1, dt * 9);
                vy += (ty - vy) * Math.min(1, dt * 9);
                float minX = coloring ? 20 : PX, maxX = coloring ? W - 20 : PX + PS, minY = coloring ? 20 : PY, maxY = coloring ? H - 20 : PY + PS;
                cx = Math.max(minX, Math.min(maxX, cx + vx * dt));
                cy = Math.max(minY, Math.min(maxY, cy + vy * dt));
                if (!coloring) {
                    guideT += dt;
                    if (okHeld && autoT < 0 && doneT < 0) addInk((cx - PX) / K, (cy - PY) / K);
                    if (autoT >= 0 && doneT < 0) {
                        autoT += dt;
                        if (autoT >= autoDur()) completeStep();
                    }
                    if (doneT >= 0) {
                        doneT += dt;
                        if (doneT >= 1.0f) nextAfterDone();
                    }
                }
                stepFill(dt);
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : (t > 1 ? 1 : t); }
        private static float easeOutCubic(float t) { t = clamp01(t); float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { t = clamp01(t); return t * t * t; }
        private static float easeInOutCubic(float t) { t = clamp01(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { t = clamp01(t); float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgH != h) {
                bg = new LinearGradient(0, 0, w, h, new int[]{Color.rgb(255, 248, 225), Color.rgb(232, 245, 233), Color.rgb(225, 245, 254)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            for (int i = 0; i < 12; i++) {   // 背景里慢慢飘的淡彩色圆点
                float px = (i * 271 % 1600) + (float) Math.sin(time * 0.3 + i) * 25;
                float py = (i * 157 % 900) + (float) Math.cos(time * 0.25 + i * 2) * 20;
                paint.setColor((PALETTE[i % 10] & 0x00FFFFFF) | 0x1E000000);
                c.drawCircle(X(px), Y(py), (24 + i % 4 * 14) * s, paint);
            }
            if (bmpDirty && pixels != null && fillBmp != null) { fillBmp.setPixels(pixels, 0, MW, 0, 0, MW, MW); bmpDirty = false; }
            if (state == HOME) drawHome(c);
            else if (state == GALLERY || state == VIEW) { drawGallery(c); if (state == VIEW) drawView(c, w, h); }
            else {
                drawDraw(c);
                if (state == MENU) drawMenu(c, w, h);
            }
            drawSparks(c);
        }

        /** 把一张简笔画缩放画进 (l,t) 开始、边长 size 的方块。upto = 画到第几步（不含），-1 = 全部。 */
        private void drawSubject(Canvas c, int si, float l, float t, float size, int upto, int hiStep, float width) {
            Stroke[][] st = subjects[si];
            c.save();
            c.translate(X(l), Y(t));
            c.scale(size * s / 600f, size * s / 600f);
            line.setStrokeWidth(width);
            for (int k = 0; k < st.length; k++) {
                if (upto >= 0 && k >= upto && k != hiStep) {
                    line.setColor(Color.argb(55, 55, 48, 52));
                } else if (k == hiStep) {
                    line.setColor(Color.rgb(255, 143, 0));
                } else line.setColor(LINE);
                for (Stroke sk : st[k]) c.drawPath(sk.path, line);
            }
            c.restore();
        }

        private void drawHome(Canvas c) {
            float head = easeOutCubic(homeT / 0.5f);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(64 * s);
            text.setColor(Color.argb((int) (255 * head), 94, 53, 177));
            c.drawText("✏️ 一步步画", X(70), Y(100 - 30 * (1 - head)), text);
            text.setTextAlign(Paint.Align.CENTER);
            int total = Subjects.NAMES.length + 1;
            float tw = 190, th = 190, gap = 25;
            for (int i = 0; i < total; i++) {
                float a = clamp01((homeT - 0.03f * i) / 0.5f);
                if (a <= 0) continue;
                float e = easeOutBack(a);
                float l = 70 + (i % 7) * (tw + gap), t = 150 + (i / 7) * (th + 60) + (1 - e) * 90;
                boolean on = i == sel;
                c.save();
                c.scale(tileK[i], tileK[i], X(l + tw / 2), Y(t + th / 2));
                if (on) {
                    paint.setColor(Color.argb((int) (150 + 60 * Math.sin(time * 3)), 255, 179, 0));
                    rect.set(X(l - 10), Y(t - 10), X(l + tw + 10), Y(t + th + 10));
                    c.drawRoundRect(rect, 28 * s, 28 * s, paint);
                }
                paint.setColor(Color.argb(45, 0, 0, 0));
                rect.set(X(l + 5), Y(t + 8), X(l + tw + 5), Y(t + th + 8));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                paint.setColor(i == 0 ? Color.rgb(255, 236, 179) : Color.WHITE);
                rect.set(X(l), Y(t), X(l + tw), Y(t + th));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                if (i == 0) {
                    text.setTextSize(90 * s);
                    c.drawText("🖼️", X(l + tw / 2), Y(t + th / 2 + 30), text);
                    text.setTextSize(30 * s);
                    text.setColor(ACCENT);
                    c.drawText("我的画", X(l + tw / 2), Y(t + th + 42), text);
                } else {
                    int si = i - 1;
                    drawSubject(c, si, l + 15, t + 15, tw - 30, -1, -1, 12);
                    if (doneSubj[si]) {
                        text.setTextSize(36 * s);
                        c.drawText("⭐", X(l + tw - 24), Y(t + 40), text);
                    }
                    text.setTextSize((on ? 32 : 28) * s);
                    text.setColor(on ? ACCENT : Color.argb(200, 94, 53, 177));
                    c.drawText(Subjects.NAMES[si], X(l + tw / 2), Y(t + th + 42), text);
                }
                c.restore();
            }
            drawHud(c, false);
        }

        private void drawDraw(Canvas c) {
            float e = easeOutBack(enterT);
            float k = 0.85f + 0.15f * e;
            c.save();
            c.scale(k, k, X(PX + PS / 2), Y(PY + PS / 2));
            paint.setColor(Color.argb(45, 0, 0, 0));
            rect.set(X(PX + 8), Y(PY + 12), X(PX + PS + 8), Y(PY + PS + 12));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(PX), Y(PY), X(PX + PS), Y(PY + PS));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            c.save();
            c.clipRect(rect);
            if (coloring && fillBmp != null) {
                dst.set((int) X(PX), (int) Y(PY), (int) X(PX + PS), (int) Y(PY + PS));
                c.drawBitmap(fillBmp, null, dst, bmpPaint);
            }
            drawSteps(c);
            if (ringT < 0.55f) {
                float t = ringT / 0.55f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8 * s * (1 - t));
                paint.setColor((PALETTE[color] & 0x00FFFFFF) | ((int) (200 * (1 - t)) << 24));
                c.drawCircle(X(ringX), Y(ringY), (20 + 110 * easeOutCubic(t)) * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
            c.restore();

            // 右边：演示卡 / 调色板，从右边滑进来
            float slide = (1 - easeOutCubic(enterT)) * 700;
            c.save();
            c.translate(slide * s, 0);
            paint.setColor(Color.argb(205, 255, 255, 255));
            rect.set(X(880), Y(110), X(1545), Y(860));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(44 * s);
            text.setColor(ACCENT);
            c.drawText(Subjects.NAMES[subj], X(1212), Y(175), text);
            if (!coloring) drawGuidePanel(c);
            else drawPalette(c);
            c.restore();

            if (celebrateT < 2.4f) {
                float kk = easeOutBack(Math.min(1, celebrateT / 0.4f));
                int a = (int) (255 * (celebrateT < 1.9f ? 1 : 1 - (celebrateT - 1.9f) / 0.5f));
                float bx = PX + PS / 2, by = H * 0.47f;
                c.save();
                c.scale(kk, kk, X(bx), Y(by));
                paint.setColor((a * 230 / 255 << 24) | 0x7E57C2);
                rect.set(X(bx - 270), Y(by - 80), X(bx + 270), Y(by + 50));
                c.drawRoundRect(rect, 40 * s, 40 * s, paint);
                text.setTextSize(80 * s);
                text.setColor((a << 24) | 0xFFFFFF);
                c.drawText("画好啦！🎉", X(bx), Y(by + 12), text);
                c.restore();
            }
            drawHud(c, true);
            if (state == DRAW) drawBrush(c);
        }

        /** 画纸上的内容：画好的步骤（实线）、这一步的虚线引导、小朋友描的线、自动画的笔。 */
        private void drawSteps(Canvas c) {
            Stroke[][] st = subjects[subj];
            int last = coloring ? st.length : step;
            c.save();
            c.translate(X(PX), Y(PY));
            c.scale(K * s, K * s);
            line.setStrokeWidth(7);
            line.setColor(LINE);
            for (int k = 0; k < last; k++) for (Stroke sk : st[k]) c.drawPath(sk.path, line);
            if (coloring) { c.restore(); return; }

            Stroke[] cur = st[step];
            float doneA = doneT >= 0 ? easeOutCubic(doneT / 0.45f) : 0;
            // 引导虚线：先演示画出来，再一直轻轻流动
            float shown = autoT >= 0 || doneT >= 0 ? stepLen : stepLen * easeInOutCubic(guideT / demoDur());
            if (doneT < 0 || doneA < 1) {
                int alpha = (int) (255 * (1 - doneA));
                float phase = guideT > demoDur() ? (time * 28) % 28 : 0;
                float acc = 0;
                int base = 0;
                line.setStrokeWidth(6);
                for (Stroke sk : cur) {
                    int n = 0;
                    for (int i = 0; i + 1 < sk.n && acc + sk.cum[i] < shown; i++) {
                        if (covered[base + i] && covered[base + i + 1]) continue;
                        float m = (sk.cum[i] + sk.cum[i + 1]) / 2 + 1000 - phase;
                        if (((int) (m / 14)) % 2 != 0) continue;
                        seg[n++] = sk.x[i]; seg[n++] = sk.y[i]; seg[n++] = sk.x[i + 1]; seg[n++] = sk.y[i + 1];
                        if (n >= seg.length - 4) { line.setColor((alpha << 24) | 0xFF8F00); c.drawLines(seg, 0, n, line); n = 0; }
                    }
                    line.setColor((alpha << 24) | 0xFF8F00);
                    if (n > 0) c.drawLines(seg, 0, n, line);
                    // 已经描到的部分：淡淡的绿色实线
                    n = 0;
                    for (int i = 0; i + 1 < sk.n; i++) {
                        if (!(covered[base + i] && covered[base + i + 1])) continue;
                        seg[n++] = sk.x[i]; seg[n++] = sk.y[i]; seg[n++] = sk.x[i + 1]; seg[n++] = sk.y[i + 1];
                        if (n >= seg.length - 4) { line.setColor(((alpha * 160 / 255) << 24) | 0x66BB6A); c.drawLines(seg, 0, n, line); n = 0; }
                    }
                    line.setColor(((alpha * 160 / 255) << 24) | 0x66BB6A);
                    if (n > 0) c.drawLines(seg, 0, n, line);
                    acc += sk.len;
                    base += sk.n;
                }
                // 演示时笔尖上的亮点
                if (guideT < demoDur() && autoT < 0) {
                    float[] p = pointAt(cur, shown);
                    paint.setColor(Color.argb(200, 255, 143, 0));
                    c.drawCircle(p[0], p[1], 12, paint);
                } else if (autoT < 0 && doneT < 0) {
                    // 起点：一闪一闪的小圆点，告诉小朋友从哪儿开始
                    int b2 = 0;
                    for (Stroke sk : cur) {
                        int cnt = 0;
                        for (int i = 0; i < sk.n; i++) if (covered[b2 + i]) cnt++;
                        if (cnt < sk.n * needCover) {
                            float pulse = 1 + 0.25f * (float) Math.sin(time * 6);
                            paint.setColor(Color.argb(170, 102, 187, 106));
                            c.drawCircle(sk.x[0], sk.y[0], 16 * pulse, paint);
                            paint.setColor(Color.WHITE);
                            c.drawCircle(sk.x[0], sk.y[0], 6, paint);
                            break;
                        }
                        b2 += sk.n;
                    }
                }
            }
            // 小朋友描的线：这一步画好后慢慢淡出
            line.setStrokeWidth(9);
            line.setColor(((int) (230 * (1 - doneA)) << 24) | (INK & 0xFFFFFF));
            for (Ink ink : inks) c.drawPath(ink.path, line);
            // 自动画：实线跟着笔尖一点点出现
            if (autoT >= 0 && doneT < 0) {
                float upto = stepLen * easeInOutCubic(autoT / autoDur());
                line.setStrokeWidth(7);
                line.setColor(LINE);
                drawPartial(c, cur, upto);
            }
            // 画好了：干净的实线淡入
            if (doneT >= 0) {
                line.setStrokeWidth(7 + 3 * (1 - doneA));
                line.setColor(((int) (255 * Math.max(doneA, autoT >= 0 ? 1 : 0)) << 24) | (LINE & 0xFFFFFF));
                for (Stroke sk : cur) c.drawPath(sk.path, line);
            }
            c.restore();
            if (autoT >= 0 && doneT < 0) {   // 自己画的小铅笔
                float[] p = pointAt(cur, stepLen * easeInOutCubic(autoT / autoDur()));
                drawPencil(c, X(PX + p[0] * K), Y(PY + p[1] * K), Color.rgb(255, 143, 0), 0.8f);
            }
        }

        private final float[] pt = new float[2];

        private float[] pointAt(Stroke[] cur, float d) {
            for (Stroke sk : cur) {
                if (d <= sk.len) {
                    for (int i = 1; i < sk.n; i++) {
                        if (sk.cum[i] >= d) {
                            float f = (d - sk.cum[i - 1]) / Math.max(0.001f, sk.cum[i] - sk.cum[i - 1]);
                            pt[0] = sk.x[i - 1] + (sk.x[i] - sk.x[i - 1]) * f;
                            pt[1] = sk.y[i - 1] + (sk.y[i] - sk.y[i - 1]) * f;
                            return pt;
                        }
                    }
                }
                d -= sk.len;
            }
            Stroke lastS = cur[cur.length - 1];
            pt[0] = lastS.x[lastS.n - 1]; pt[1] = lastS.y[lastS.n - 1];
            return pt;
        }

        private void drawPartial(Canvas c, Stroke[] cur, float d) {
            for (Stroke sk : cur) {
                if (d <= 0) break;
                tmpPath.rewind();
                tmpPath.moveTo(sk.x[0], sk.y[0]);
                for (int i = 1; i < sk.n; i++) {
                    if (sk.cum[i] <= d) tmpPath.lineTo(sk.x[i], sk.y[i]);
                    else {
                        float f = (d - sk.cum[i - 1]) / Math.max(0.001f, sk.cum[i] - sk.cum[i - 1]);
                        tmpPath.lineTo(sk.x[i - 1] + (sk.x[i] - sk.x[i - 1]) * f, sk.y[i - 1] + (sk.y[i] - sk.y[i - 1]) * f);
                        break;
                    }
                }
                c.drawPath(tmpPath, line);
                d -= sk.len;
            }
        }

        private void drawGuidePanel(Canvas c) {
            // 小样：画好的步骤深色，这一步橙色，后面的步骤很淡
            float ps = 380, pl = 1212 - ps / 2, pt0 = 210;
            paint.setColor(Color.WHITE);
            rect.set(X(pl - 10), Y(pt0 - 10), X(pl + ps + 10), Y(pt0 + ps + 10));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            float pulse = stepPulse < 0.5f ? 1 + 0.06f * (float) Math.sin(easeOutCubic(stepPulse / 0.5f) * Math.PI) : 1;
            c.save();
            c.scale(pulse, pulse, X(1212), Y(pt0 + ps / 2));
            drawSubject(c, subj, pl, pt0, ps, step, step, 10);
            c.restore();
            // 步骤圆点：已完成的填满，当前的放大
            int n = subjects[subj].length;
            float dotGap = 52, dx0 = 1212 - (n - 1) * dotGap / 2;
            for (int i = 0; i < n; i++) {
                float d = Math.abs(i - shownStep);
                float r = 14 + 8 * Math.max(0, 1 - d);
                paint.setColor(i < step || (i == step && doneT >= 0) ? Color.rgb(102, 187, 106) : (i == step ? Color.rgb(255, 143, 0) : Color.argb(60, 94, 53, 177)));
                c.drawCircle(X(dx0 + i * dotGap), Y(650), r * s, paint);
            }
            // 两个小提示：按住 OK 自己描 / 点一下 OK 帮我画
            float hy = 745;
            boolean drawing = okHeld && doneT < 0 && autoT < 0;
            hintChip(c, 1050, hy, "✏️", "按住 OK", drawing);
            hintChip(c, 1375, hy, "✨", "点一下 OK", autoT >= 0 && doneT < 0);
        }

        private void hintChip(Canvas c, float x, float y, String icon, String label, boolean active) {
            float k = active ? 1.08f : 1f;
            c.save();
            c.scale(k, k, X(x), Y(y));
            paint.setColor(active ? ACCENT : Color.argb(36, 94, 53, 177));
            rect.set(X(x - 145), Y(y - 48), X(x + 145), Y(y + 48));
            c.drawRoundRect(rect, 48 * s, 48 * s, paint);
            text.setTextSize(48 * s);
            c.drawText(icon, X(x - 92), Y(y + 17), text);
            text.setTextSize(32 * s);
            text.setColor(active ? Color.WHITE : ACCENT);
            c.drawText(label, X(x + 30), Y(y + 12), text);
            c.restore();
        }

        private void drawPalette(Canvas c) {
            float e = easeOutBack(colorT);
            text.setTextSize(52 * s);
            c.drawText("🎨", X(1212), Y(255), text);
            for (int i = 0; i < 10; i++) {
                float sx = swatchX(i), sy = swatchY(i), kk = swatchK[i] * (0.4f + 0.6f * clamp01(e));
                if (i == color) {
                    paint.setColor(ACCENT);
                    c.drawCircle(X(sx), Y(sy), 52 * kk * s, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(X(sx), Y(sy), 46 * kk * s, paint);
                }
                paint.setColor(Color.argb(40, 0, 0, 0));
                c.drawCircle(X(sx + 3), Y(sy + 5), 40 * kk * s, paint);
                paint.setColor(PALETTE[i]);
                c.drawCircle(X(sx), Y(sy), 40 * kk * s, paint);
                paint.setColor(Color.argb(90, 255, 255, 255));
                c.drawCircle(X(sx - 12 * kk), Y(sy - 12 * kk), 10 * kk * s, paint);
            }
            bigButton(c, UNDO_BTN, "↶", Color.argb(45, 94, 53, 177), ACCENT, 100, 54);
            bigButton(c, DONE_BTN, "✔", Color.rgb(102, 187, 106), Color.WHITE, 120, 64);
            text.setTextSize(30 * s);
            text.setColor(Color.argb(170, 94, 53, 177));
            c.drawText("OK 涂颜色 · 画好了按 ✔", X(1212), Y(780), text);
        }

        private void bigButton(Canvas c, int id, String label, int bgc, int fg, float hw, float hh) {
            float bx = swatchX(id), by = swatchY(id), kk = swatchK[id];
            c.save();
            c.scale(kk, kk, X(bx), Y(by));
            paint.setColor(Color.argb(40, 0, 0, 0));
            rect.set(X(bx - hw + 4), Y(by - hh + 7), X(bx + hw + 4), Y(by + hh + 7));
            c.drawRoundRect(rect, hh * s, hh * s, paint);
            paint.setColor(bgc);
            rect.set(X(bx - hw), Y(by - hh), X(bx + hw), Y(by + hh));
            c.drawRoundRect(rect, hh * s, hh * s, paint);
            text.setTextSize(hh * 1.2f * s);
            text.setColor(fg);
            c.drawText(label, X(bx), Y(by + hh * 0.42f), text);
            c.restore();
        }

        private void drawGallery(Canvas c) {
            float head = easeOutCubic(homeT / 0.5f);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(60 * s);
            text.setColor(Color.argb((int) (255 * head), 94, 53, 177));
            c.drawText("🖼️ 我的画", X(80), Y(100 - 30 * (1 - head)), text);
            text.setTextAlign(Paint.Align.CENTER);
            int n = arts.size();
            if (n == 0) {
                float k = easeOutBack(homeT / 0.5f);
                c.save();
                c.scale(k, k, X(W / 2), Y(450));
                text.setTextSize(160 * s);
                c.drawText("🖍️", X(W / 2), Y(470), text);
                text.setTextSize(40 * s);
                text.setColor(ACCENT);
                c.drawText("还没有画，去画一张吧！", X(W / 2), Y(580), text);
                c.restore();
                return;
            }
            float tw = 250, gap = 42, l0 = (W - (5 * tw + 4 * gap)) / 2;
            c.save();
            rect.set(0, Y(130), getWidth(), Y(H - 20));
            c.clipRect(rect);
            for (int i = 0; i < n; i++) {
                int row = i / 5;
                float ry = row - galScroll;
                if (ry < -1.2f || ry > 2.4f) continue;
                float a = clamp01((homeT - 0.04f * Math.min(i, 10)) / 0.45f);
                float e = easeOutBack(a);
                float l = l0 + (i % 5) * (tw + gap), t = 160 + ry * (tw + 70) + (1 - e) * 80;
                boolean on = i == galSel;
                float k = on ? 1.08f + 0.02f * (float) Math.sin(time * 3) : 1f;
                c.save();
                c.scale(k, k, X(l + tw / 2), Y(t + tw / 2));
                if (on) {
                    paint.setColor(Color.argb(200, 255, 179, 0));
                    rect.set(X(l - 12), Y(t - 12), X(l + tw + 12), Y(t + tw + 12));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                }
                paint.setColor(Color.argb(45, 0, 0, 0));
                rect.set(X(l + 5), Y(t + 8), X(l + tw + 5), Y(t + tw + 8));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                paint.setColor(Color.WHITE);
                rect.set(X(l), Y(t), X(l + tw), Y(t + tw));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                Bitmap b = thumb(arts.get(i));
                if (b != null) {
                    dst.set((int) X(l + 10), (int) Y(t + 10), (int) X(l + tw - 10), (int) Y(t + tw - 10));
                    c.drawBitmap(b, null, dst, bmpPaint);
                }
                c.restore();
            }
            c.restore();
        }

        private void drawView(Canvas c, int w, int h) {
            float e = easeOutCubic(viewT);
            paint.setColor(Color.argb((int) (150 * e), 30, 20, 50));
            c.drawRect(0, 0, w, h, paint);
            float size = 700 * (0.5f + 0.5f * easeOutBack(viewT));
            float cxv = W / 2 + viewDir * 300 * (1 - e), cyv = 450;
            c.save();
            c.rotate(viewDir * 6 * (1 - e), X(cxv), Y(cyv));
            paint.setColor(Color.WHITE);
            rect.set(X(cxv - size / 2 - 18), Y(cyv - size / 2 - 18), X(cxv + size / 2 + 18), Y(cyv + size / 2 + 18));
            c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            if (galSel < arts.size()) {
                Bitmap b = thumb(arts.get(galSel));
                if (b != null) {
                    dst.set((int) X(cxv - size / 2), (int) Y(cyv - size / 2), (int) X(cxv + size / 2), (int) Y(cyv + size / 2));
                    c.drawBitmap(b, null, dst, bmpPaint);
                }
            }
            c.restore();
            text.setTextSize(56 * s);
            text.setColor(Color.argb((int) (220 * e), 255, 255, 255));
            if (galSel > 0) c.drawText("◀", X(cxv - size / 2 - 90), Y(cyv + 20), text);
            if (galSel < arts.size() - 1) c.drawText("▶", X(cxv + size / 2 + 90), Y(cyv + 20), text);
        }

        private void drawSparks(Canvas c) {
            for (Spark p : sparks) {
                float a = clamp01(p.life / (p.star ? p.max : 1f));
                c.save();
                c.translate(X(p.x), Y(p.y));
                c.rotate(p.rot);
                paint.setColor((p.color & 0x00FFFFFF) | ((int) (255 * a) << 24));
                if (p.star) {
                    float r = p.size * s * (0.5f + 0.5f * a);
                    tmpPath.rewind();
                    for (int i = 0; i < 10; i++) {
                        double ang = Math.PI / 5 * i - Math.PI / 2;
                        float rr = i % 2 == 0 ? r : r * 0.45f;
                        if (i == 0) tmpPath.moveTo((float) Math.cos(ang) * rr, (float) Math.sin(ang) * rr);
                        else tmpPath.lineTo((float) Math.cos(ang) * rr, (float) Math.sin(ang) * rr);
                    }
                    tmpPath.close();
                    c.drawPath(tmpPath, paint);
                } else c.drawRect(-9 * s, -5 * s, 9 * s, 5 * s, paint);
                c.restore();
            }
        }

        // ------------------------------------------------------------ HUD

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void pill(Canvas c, float lx, float cyy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float ph = size * 1.7f, ccx = lx + pwFixed / 2;
            c.save();
            c.scale(k, k, ccx, cyy);
            paint.setColor(Color.argb(150, 94, 53, 177));
            rect.set(lx, cyy - ph / 2, lx + pwFixed, cyy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变化时不左右晃
            c.drawText(str, lx + size * 0.7f, cyy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void drawHud(Canvas c, boolean drawing) {
            float size = 30 * s, cyy = Y(drawing ? 62 : 128), lx = X(drawing ? 70 : 1080);
            if (!drawing) { cyy = Y(80); lx = X(1100); }
            int stars = 0;
            for (boolean b : doneSubj) if (b) stars++;
            String a = "⭐ " + stars + "/" + Subjects.NAMES.length;
            float wa = pw("⭐ 88/88", size);
            if (drawing) {
                int n = subjects[subj].length;
                String st = coloring ? "🎨 涂颜色" : "步骤 " + Math.min(n, step + 1) + "/" + n;
                float ws = Math.max(pw("步骤 8/8", size), pw("🎨 涂颜色", size));
                float k = stepPulse < 0.4f ? 1 + 0.08f * (float) Math.sin(stepPulse / 0.4f * Math.PI) : 1;
                pill(c, lx, cyy, st, size, Color.WHITE, k, ws);
                lx += ws + size * 0.6f;
            } else {
                pill(c, lx, cyy, a, size, Color.rgb(255, 236, 179), 1, wa);
                lx += wa + size * 0.6f;
            }
            if (baby) {
                String bs = "👶 宝宝模式";
                pill(c, lx, cyy, bs, size, Color.rgb(255, 205, 210), 1, pw(bs, size));
            }
        }

        /** 画笔光标：笔尖就是画画的位置。 */
        private void drawBrush(Canvas c) {
            float k = 1;
            if (pressT < 0.3f) { float p = pressT / 0.3f; k = 1 - (float) Math.sin(p * Math.PI) * 0.18f * (1 - p); }
            float x = X(cx), y = Y(cy);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(160, 255, 255, 255));
            c.drawCircle(x, y, 16 * s, paint);
            paint.setStrokeWidth(2.5f * s);
            paint.setColor(Color.argb(200, 60, 50, 60));
            c.drawCircle(x, y, 16 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            drawPencil(c, x, y, coloring ? PALETTE[color] : INK, k * (okHeld ? 0.92f : 1f));
        }

        private void drawPencil(Canvas c, float x, float y, int col, float k) {
            c.save();
            c.translate(x, y);
            c.scale(s * k, s * k);
            c.rotate(-40);
            tmpPath.rewind();
            tmpPath.moveTo(0, 0); tmpPath.lineTo(30, -13); tmpPath.lineTo(30, 13); tmpPath.close();
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(32, -8, 140, 22); c.drawRoundRect(rect, 6, 6, paint);
            paint.setColor(Color.rgb(255, 224, 178));
            c.drawPath(tmpPath, paint);
            paint.setColor(col);
            c.drawCircle(4, 0, 5, paint);
            rect.set(30, -14, 118, 14); c.drawRect(rect, paint);
            paint.setColor(Color.argb(70, 255, 255, 255));
            rect.set(30, -11, 118, -5); c.drawRect(rect, paint);
            paint.setColor(Color.rgb(189, 189, 189));
            rect.set(118, -14, 128, 14); c.drawRect(rect, paint);
            paint.setColor(Color.rgb(244, 143, 177));
            rect.set(128, -14, 142, 14); c.drawRoundRect(rect, 6, 6, paint);
            c.restore();
        }

        private void drawMenu(Canvas c, int w, int h) {
            float t = cardT, e = easeOutBack(t);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float cw = w * 0.5f, ch = h * 0.48f, mx = w / 2f, my = h * 0.5f;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, mx, my);
            paint.setColor(Color.argb(245, 255, 255, 255));
            rect.set(mx - cw / 2, my - ch / 2, mx + cw / 2, my + ch / 2);
            c.drawRoundRect(rect, h * 0.04f, h * 0.04f, paint);
            float y = my - ch / 2;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(h * 0.075f);
            text.setColor(ACCENT);
            c.drawText("休息一下 ☕", mx, y + ch * 0.22f, text);
            String[] icons = {"▶", "🔄", "🏠"};
            String[] items = {"继续", "重画", "回家"};
            float iw = cw * 0.26f, ih = ch * 0.3f;
            for (int i = 0; i < 3; i++) {
                float ix = mx + (i - 1) * iw * 1.15f;
                boolean on = i == menuSel;
                float kk = on ? 1.06f : 1f;
                c.save();
                c.scale(kk, kk, ix, y + ch * 0.48f);
                paint.setColor(on ? Color.rgb(126, 87, 194) : Color.argb(40, 126, 87, 194));
                rect.set(ix - iw / 2, y + ch * 0.33f, ix + iw / 2, y + ch * 0.33f + ih);
                c.drawRoundRect(rect, ih * 0.3f, ih * 0.3f, paint);
                text.setTextSize(ih * 0.4f);
                text.setColor(on ? Color.WHITE : ACCENT);
                c.drawText(icons[i], ix, y + ch * 0.33f + ih * 0.5f, text);
                text.setTextSize(ih * 0.22f);
                c.drawText(items[i], ix, y + ch * 0.33f + ih * 0.85f, text);
                c.restore();
            }
            text.setTextSize(h * 0.03f);
            text.setColor(Color.argb(190, 94, 53, 177));
            c.drawText("▲ 🎵 " + (musicOn ? "开" : "关") + "　　▼ 🔔 " + (soundOn ? "开" : "关"), mx, y + ch * 0.78f, text);
            c.drawText("◀ ▶ 选择 · OK 确定 · 再按返回 退出", mx, y + ch * 0.9f, text);
            c.restore();
        }
    }
}
