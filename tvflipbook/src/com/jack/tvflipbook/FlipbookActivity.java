package com.jack.tvflipbook;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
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

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * 小动画：画一本最多 12 页的小翻页书。
 * 方向键移动画笔，按住 OK 在纸上画；上一页会淡淡地透出来（洋葱皮），方便一点点改动。
 * 右边工具：颜色、粗细、橡皮（擦掉整笔）、撤销、洋葱皮开关、加一页、复制这页、删掉这页、播放。
 * 下面是页条，把画笔移过去按 OK 换页。播放时 ◀ ▶ 调速度，OK 暂停。
 * 开始页有 3 个示范动画（弹弹球、走路的小人、开花）可以拿来改；画好的动画自动保存。
 * 宝宝模式：笔更粗、画笔更稳、播放更慢、洋葱皮更清楚。
 */
public class FlipbookActivity extends Activity {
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

    /** 一笔：颜色序号、粗细、点（800×500 纸面坐标）、画出来用的 Path。画好后不再改。 */
    static final class Stroke {
        final int color;
        final float width;
        float[] pts = new float[64];
        int n;
        final Path path = new Path();
        float lx, ly;

        Stroke(int color, float width) { this.color = color; this.width = width; }

        void add(float x, float y) {
            if (n + 2 > pts.length) pts = java.util.Arrays.copyOf(pts, pts.length * 2);
            pts[n++] = x; pts[n++] = y;
            if (n == 2) { path.moveTo(x, y); path.lineTo(x + 0.1f, y); }
            else path.quadTo(lx, ly, (lx + x) / 2, (ly + y) / 2);   // 用中点做二次曲线，线更圆滑
            lx = x; ly = y;
        }

        void finish() { if (n >= 4) path.lineTo(lx, ly); }
    }

    static final class Frame {
        final ArrayList<Stroke> strokes = new ArrayList<>();
        Bitmap thumb;
        boolean dirty = true;
        float slotX = -1, popT = 1;
    }

    static final class Anim {
        final ArrayList<Frame> frames = new ArrayList<>();
        String file;
        int fps = 5;
    }

    /** 撤销记录。 */
    static final class Action {
        static final int ADD = 0, ERASE = 1, ADDFRAME = 2, DELFRAME = 3, CLEAR = 4;
        int type, index;
        Frame frame;
        Stroke stroke;
        ArrayList<Stroke> old;
    }

    static final class Bit { float x, y, vx, vy, life, max, size, rot; int color; boolean star; }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final float PW = 800, PH = 500;                         // 纸面坐标
        private static final float PX = 60, PY = 95, PK = 1.3f;                 // 编辑时纸在屏幕上的位置和缩放
        private static final int MAXF = 12, MAXSAVED = 11, TW = 160, TH = 100;
        private static final int HOME = 0, EDIT = 1, MENU = 2, PLAY = 3;
        private static final int[] PALETTE = {
                Color.rgb(55, 48, 52), Color.rgb(229, 57, 53), Color.rgb(251, 140, 0), Color.rgb(253, 200, 47),
                Color.rgb(67, 160, 71), Color.rgb(30, 136, 229), Color.rgb(142, 36, 170), Color.rgb(236, 64, 122)};
        private static final float[] SIZES = {6, 12, 22};
        private static final int[] FPS = {2, 3, 5, 8, 12};
        private static final int ACCENT = Color.rgb(57, 73, 171);
        // 工具按钮编号（0..7 是颜色）
        private static final int T_SIZE0 = 8, T_ERASER = 11, T_UNDO = 12, T_ONION = 13, T_ADD = 14, T_COPY = 15, T_DEL = 16, T_PLAY = 17, T_COUNT = 18;

        private final boolean baby = KidCare.baby();
        private final float maxSpeed = baby ? 720 : 920, drawSpeed = baby ? 440 : 580;

        private final ArrayList<Anim> saved = new ArrayList<>();
        private final Anim[] templates = new Anim[3];
        private final ArrayList<Action> undo = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>(), bitPool = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Context ctx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final Rect dst = new Rect();
        private final Path tmpPath = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = HOME, homeSel, menuSel;
        private float time, homeT, enterT, cardT, pressT = 9;
        private final float[] tileK = new float[4 + MAXSAVED];
        private final float[] toolK = new float[T_COUNT];
        // 编辑
        private Anim cur;
        private int fi, color, size = 1, prevFi;
        private boolean eraser, onion = true, dirty;
        private float flipT = 1, flipDir;
        private Stroke drawing;
        // 画笔
        private float cx = PX + PW * PK / 2, cy = PY + PH * PK / 2, vx, vy, stickX, stickY;
        private boolean left, right, up, down, okHeld;
        private float inkSoundAcc;
        // 播放
        private int playFrame, speed = 2;
        private float playClock, playT, speedPulse = 9;
        private boolean paused;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            ctx = context;
            prefs = context.getSharedPreferences("flipbook", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            color = prefs.getInt("color", 0) % PALETTE.length;
            size = baby ? 2 : 1;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
            text.setFontFeatureSettings("tnum");
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            java.util.Arrays.fill(tileK, 1);
            java.util.Arrays.fill(toolK, 1);
            for (int i = 0; i < 3; i++) templates[i] = makeTemplate(i);
            loadAll();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 示范动画

        private static Stroke shape(int color, float width, float cxx, float cyy, float rx, float ry, float a0, float sweep) {
            Stroke s = new Stroke(color, width);
            int n = Math.max(12, (int) (Math.abs(sweep) / 360f * 2 * Math.PI * Math.max(rx, ry) / 8));
            for (int i = 0; i <= n; i++) {
                double a = Math.toRadians(a0 + sweep * i / n);
                s.add(cxx + (float) Math.cos(a) * rx, cyy + (float) Math.sin(a) * ry);
            }
            s.finish();
            return s;
        }

        private static Stroke seg(int color, float width, float... xy) {
            Stroke s = new Stroke(color, width);
            for (int i = 0; i + 1 < xy.length; i += 2) {
                if (i > 0) {   // 长线段细分，曲线插值才不会把直线变弯
                    float x0 = xy[i - 2], y0 = xy[i - 1], d = (float) Math.hypot(xy[i] - x0, xy[i + 1] - y0);
                    int k = Math.max(1, (int) (d / 20));
                    for (int j = 1; j < k; j++) s.add(x0 + (xy[i] - x0) * j / k, y0 + (xy[i + 1] - y0) * j / k);
                }
                s.add(xy[i], xy[i + 1]);
            }
            s.finish();
            return s;
        }

        private Anim makeTemplate(int kind) {
            Anim a = new Anim();
            a.fps = baby ? 3 : 5;
            for (int i = 0; i < 8; i++) {
                Frame f = new Frame();
                float ph = i / 8f;
                if (kind == 0) {   // 弹弹球：落地压扁，弹起来拉长
                    float ground = 440, r = 50, hgt = 300 * 4 * ph * (1 - ph);
                    float sx = i == 0 ? 1.3f : (i == 1 || i == 7 ? 0.9f : 1f), sy = i == 0 ? 0.7f : (i == 1 || i == 7 ? 1.15f : 1f);
                    float bcy = ground - r * sy - hgt;
                    f.strokes.add(seg(0, 6, 120, ground + 4, 680, ground + 4));
                    float sh = 1 - hgt / 400;
                    f.strokes.add(shape(0, 4, 400, ground + 18, 60 * sh, 8 * sh, 0, 360));
                    f.strokes.add(shape(1, 12, 400, bcy, r * sx, r * sy, -90, 360));
                    f.strokes.add(shape(3, 8, 400, bcy, r * sx * 0.55f, r * sy * 0.55f, 200, 70));
                } else if (kind == 1) {   // 走路的小人：腿和胳膊前后摆，身体一上一下
                    double ang = Math.sin(ph * 2 * Math.PI);
                    float bob = -8 * (float) Math.abs(Math.cos(ph * 2 * Math.PI)) + 8;
                    float hipX = 400, hipY = 300 + bob, legA = (float) Math.toRadians(28 * ang), armA = -legA;
                    f.strokes.add(seg(0, 6, 100, 430, 700, 430));
                    for (int g = 0; g < 4; g++) {   // 地上往后跑的小草，看起来像在往前走
                        float gx = 120 + ((g * 150 - i * 19) % 600 + 600) % 600;
                        f.strokes.add(seg(4, 5, gx - 10, 430, gx, 412, gx + 10, 430));
                    }
                    f.strokes.add(shape(5, 9, 400, 168 + bob, 34, 34, -90, 360));
                    f.strokes.add(seg(5, 9, 400, 202 + bob, hipX, hipY));
                    f.strokes.add(seg(5, 9, hipX, hipY, hipX + 120 * (float) Math.sin(legA), hipY + 120 * (float) Math.cos(legA)));
                    f.strokes.add(seg(5, 9, hipX, hipY, hipX - 120 * (float) Math.sin(legA), hipY + 120 * (float) Math.cos(legA)));
                    f.strokes.add(seg(5, 9, 400, 232 + bob, 400 + 85 * (float) Math.sin(armA), 232 + bob + 85 * (float) Math.cos(armA)));
                    f.strokes.add(seg(5, 9, 400, 232 + bob, 400 - 85 * (float) Math.sin(armA), 232 + bob + 85 * (float) Math.cos(armA)));
                    f.strokes.add(shape(0, 5, 400, 176 + bob, 16, 10, 20, 140));
                } else {   // 开花：茎长高、长叶子、冒花苞、花瓣一点点张开
                    float ground = 450, stemH = Math.min(1, (i + 1) / 3f) * 220, top = ground - stemH;
                    f.strokes.add(seg(4, 5, 200, ground, 600, ground));
                    f.strokes.add(seg(4, 10, 400, ground, 404, ground - stemH * 0.5f, 400, top));
                    if (i >= 2) {
                        float lk = Math.min(1, (i - 1) / 2f);
                        f.strokes.add(seg(4, 8, 402, ground - 70, 402 + 40 * lk, ground - 100 * lk, 402 + 80 * lk, ground - 90 * lk, 402, ground - 70));
                        f.strokes.add(seg(4, 8, 401, ground - 110, 401 - 40 * lk, ground - 140 * lk, 401 - 80 * lk, ground - 130 * lk, 401, ground - 110));
                    }
                    if (i >= 3) {
                        float open = Math.max(0, (i - 3) / 4f);
                        float pr = 14 + 30 * open, dist = 18 + 34 * open;
                        if (i >= 4) {
                            for (int p = 0; p < 6; p++) {
                                double pa = Math.toRadians(p * 60 - 90);
                                f.strokes.add(shape(7, 8, 400 + (float) Math.cos(pa) * dist, top - 30 + (float) Math.sin(pa) * dist, pr, pr, -90, 360));
                            }
                        }
                        f.strokes.add(shape(3, 9, 400, top - 30, 16 + 10 * open, 16 + 10 * open, -90, 360));
                        if (i == 7) f.strokes.add(shape(0, 5, 400, top - 26, 12, 8, 20, 140));
                    }
                }
                a.frames.add(f);
            }
            return a;
        }

        private Anim copyOf(Anim src) {
            Anim a = new Anim();
            a.fps = src.fps;
            for (Frame f : src.frames) {
                Frame g = new Frame();
                g.strokes.addAll(f.strokes);   // 笔画画好就不再改，可以直接共用
                a.frames.add(g);
            }
            return a;
        }

        // ------------------------------------------------------------ 保存 / 读取

        private void loadAll() {
            String list = prefs.getString("anims", "");
            for (String name : list.split(",")) {
                if (name.length() == 0) continue;
                Anim a = load(name);
                if (a != null && !a.frames.isEmpty()) saved.add(a);
            }
        }

        private Anim load(String name) {
            BufferedReader r = null;
            try {
                r = new BufferedReader(new InputStreamReader(ctx.openFileInput(name), "UTF-8"));
                Anim a = new Anim();
                a.file = name;
                Frame f = null;
                String ln;
                while ((ln = r.readLine()) != null) {
                    if (ln.startsWith("fps ")) a.fps = Math.max(1, Math.min(12, Integer.parseInt(ln.substring(4).trim())));
                    else if (ln.equals("F")) { f = new Frame(); a.frames.add(f); }
                    else if (ln.startsWith("S ") && f != null) {
                        String[] t = ln.split(" ");
                        Stroke s = new Stroke(Math.max(0, Math.min(PALETTE.length - 1, Integer.parseInt(t[1]))), Float.parseFloat(t[2]));
                        for (int i = 3; i + 1 < t.length; i += 2) s.add(Integer.parseInt(t[i]), Integer.parseInt(t[i + 1]));
                        s.finish();
                        f.strokes.add(s);
                    }
                }
                while (a.frames.size() > MAXF) a.frames.remove(a.frames.size() - 1);
                return a;
            } catch (Exception e) {
                return null;
            } finally {
                if (r != null) try { r.close(); } catch (Exception ignored) { }
            }
        }

        private boolean hasInk(Anim a) {
            for (Frame f : a.frames) if (!f.strokes.isEmpty()) return true;
            return false;
        }

        /** 存当前动画：新的动画放到最前面，超过 11 个就把最旧的删掉。 */
        private void saveCur() {
            if (cur == null || !dirty || !hasInk(cur)) return;
            if (cur.file == null) cur.file = "anim" + System.currentTimeMillis() + ".txt";
            StringBuilder sb = new StringBuilder();
            sb.append("fps ").append(cur.fps).append('\n');
            for (Frame f : cur.frames) {
                sb.append("F\n");
                for (Stroke s : f.strokes) {
                    sb.append("S ").append(s.color).append(' ').append((int) s.width);
                    for (int i = 0; i < s.n; i++) sb.append(' ').append(Math.round(s.pts[i]));
                    sb.append('\n');
                }
            }
            OutputStreamWriter w = null;
            try {
                w = new OutputStreamWriter(ctx.openFileOutput(cur.file, Context.MODE_PRIVATE), "UTF-8");
                w.write(sb.toString());
            } catch (Exception ignored) {
            } finally {
                if (w != null) try { w.close(); } catch (Exception ignored) { }
            }
            saved.remove(cur);
            saved.add(0, cur);
            while (saved.size() > MAXSAVED) {
                Anim gone = saved.remove(saved.size() - 1);
                if (gone.file != null) ctx.deleteFile(gone.file);
            }
            StringBuilder names = new StringBuilder();
            for (Anim a : saved) { if (names.length() > 0) names.append(','); names.append(a.file); }
            prefs.edit().putString("anims", names.toString()).apply();
            dirty = false;
        }

        // ------------------------------------------------------------ 流程

        private int tileCount() { return 4 + saved.size(); }

        private Anim tileAnim(int i) {
            if (i >= 1 && i <= 3) return templates[i - 1];
            if (i >= 4 && i - 4 < saved.size()) return saved.get(i - 4);
            return null;
        }

        private void openTile(int i) {
            if (i == 0) {
                cur = new Anim();
                cur.fps = baby ? 3 : 5;
                cur.frames.add(new Frame());
            } else if (i <= 3) cur = copyOf(templates[i - 1]);   // 示范动画：复制一份来改，原来的不变
            else cur = saved.get(i - 4);
            for (Frame f : cur.frames) { f.slotX = -1; f.popT = 1; }
            fi = 0; prevFi = 0; flipT = 1;
            undo.clear();
            dirty = false;
            eraser = false;
            state = EDIT;
            enterT = 0;
            cx = PX + PW * PK / 2; cy = PY + PH * PK / 2; vx = vy = 0;
            speed = 2;
            for (int k = 0; k < FPS.length; k++) if (FPS[k] == cur.fps) speed = k;
            sound(Sfx.OPEN);
        }

        private void goHome() {
            endStroke();
            saveCur();
            state = HOME;
            homeT = 0;
            homeSel = Math.min(homeSel, tileCount() - 1);
            if (cur != null && saved.contains(cur)) homeSel = 4 + saved.indexOf(cur);
            sound(Sfx.CLICK);
        }

        private void startPlay() {
            endStroke();
            state = PLAY;
            playFrame = fi;
            playClock = 0;
            playT = 0;
            paused = false;
            enterT = 0;
            okHeld = false;
            sound(Sfx.PLAY);
        }

        private void selectFrame(int k) {
            k = Math.max(0, Math.min(cur.frames.size() - 1, k));
            if (k == fi) return;
            endStroke();
            flipDir = k > fi ? 1 : -1;
            prevFi = fi;
            fi = k;
            flipT = 0;
            sound(Sfx.FLIP);
        }

        private void addFrame(boolean copy) {
            if (cur.frames.size() >= MAXF) { sound(Sfx.BUMP); return; }
            endStroke();
            Frame f = new Frame();
            if (copy) f.strokes.addAll(cur.frames.get(fi).strokes);
            f.popT = 0;
            f.slotX = slotTarget(fi) + 60;
            cur.frames.add(fi + 1, f);
            Action a = new Action(); a.type = Action.ADDFRAME; a.frame = f; pushUndo(a);
            dirty = true;
            selectFrame(fi + 1);
            starBurst(slotTarget(fi) + TW * 0.34f, 815, 10);
            sound(Sfx.ADD);
        }

        private void deleteFrame() {
            endStroke();
            Frame f = cur.frames.get(fi);
            if (cur.frames.size() == 1) {
                if (f.strokes.isEmpty()) { sound(Sfx.BUMP); return; }
                Action a = new Action(); a.type = Action.CLEAR; a.frame = f; a.old = new ArrayList<>(f.strokes); pushUndo(a);
                f.strokes.clear();
                f.dirty = true;
            } else {
                Action a = new Action(); a.type = Action.DELFRAME; a.frame = f; a.index = fi; pushUndo(a);
                cur.frames.remove(fi);
                fi = Math.min(fi, cur.frames.size() - 1);
                prevFi = fi; flipT = 0; flipDir = -1;
            }
            puff(PX + PW * PK / 2, PY + PH * PK / 2, 18);
            dirty = true;
            sound(Sfx.DEL);
        }

        private void pushUndo(Action a) {
            undo.add(a);
            if (undo.size() > 120) undo.remove(0);
        }

        private void undoLast() {
            endStroke();
            if (undo.isEmpty()) { sound(Sfx.BUMP); return; }
            Action a = undo.remove(undo.size() - 1);
            switch (a.type) {
                case Action.ADD: a.frame.strokes.remove(a.stroke); a.frame.dirty = true; break;
                case Action.ERASE: a.frame.strokes.add(Math.min(a.index, a.frame.strokes.size()), a.stroke); a.frame.dirty = true; break;
                case Action.CLEAR: a.frame.strokes.addAll(a.old); a.frame.dirty = true; break;
                case Action.ADDFRAME:
                    if (cur.frames.size() > 1 && cur.frames.remove(a.frame)) fi = Math.min(fi, cur.frames.size() - 1);
                    break;
                case Action.DELFRAME:
                    if (cur.frames.size() < MAXF) {
                        int at = Math.min(a.index, cur.frames.size());
                        cur.frames.add(at, a.frame);
                        a.frame.popT = 0;
                        fi = at;
                    }
                    break;
            }
            int k = cur.frames.indexOf(a.frame);
            if (k >= 0 && k != fi && (a.type == Action.ADD || a.type == Action.ERASE || a.type == Action.CLEAR)) { prevFi = fi; fi = k; flipT = 0; }
            dirty = true;
            sound(Sfx.UNDO);
        }

        private void endStroke() {
            if (drawing != null) {
                drawing.finish();
                drawing = null;
            }
        }

        void onLeave() {
            hidden = true;
            endStroke();
            if (state != HOME) saveCur();
            left = right = up = down = okHeld = false; stickX = stickY = 0;
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        boolean analog() { return state == EDIT; }

        void stick(float x, float y) {
            stickX = Math.abs(x) > 0.15f ? x : 0;
            stickY = Math.abs(y) > 0.15f ? y : 0;
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 画画

        private boolean onPaper(float x, float y) { return x >= PX && x < PX + PW * PK && y >= PY && y < PY + PH * PK; }

        private void penAt(float sx, float sy) {
            Frame f = cur.frames.get(fi);
            float px = (sx - PX) / PK, py = (sy - PY) / PK;
            if (eraser) {   // 橡皮：碰到哪一笔就擦掉哪一笔
                for (int k = f.strokes.size() - 1; k >= 0; k--) {
                    Stroke s = f.strokes.get(k);
                    float r = 22 + s.width / 2, r2 = r * r;
                    for (int i = 0; i + 1 < s.n; i += 2) {
                        float dx = s.pts[i] - px, dy = s.pts[i + 1] - py;
                        if (dx * dx + dy * dy < r2) {
                            f.strokes.remove(k);
                            Action a = new Action(); a.type = Action.ERASE; a.frame = f; a.stroke = s; a.index = k; pushUndo(a);
                            f.dirty = true; dirty = true;
                            puff(sx, sy, 8);
                            sound(Sfx.DEL);
                            break;
                        }
                    }
                }
                return;
            }
            if (drawing == null) {
                drawing = new Stroke(color, SIZES[size]);
                drawing.add(px, py);
                f.strokes.add(drawing);
                Action a = new Action(); a.type = Action.ADD; a.frame = f; a.stroke = drawing; pushUndo(a);
                f.dirty = true; dirty = true;
            } else {
                float d = (float) Math.hypot(px - drawing.lx, py - drawing.ly);
                if (d < 3) return;
                drawing.add(px, py);
                f.dirty = true;
                inkSoundAcc += d;
                if (inkSoundAcc > 40) { inkSoundAcc = 0; sound(Sfx.DRAW); }
            }
        }

        // ------------------------------------------------------------ 工具位置

        private float toolX(int t) {
            if (t < 8) return 1200 + (t % 4) * 100;
            if (t < T_ERASER) return 1225 + (t - T_SIZE0) * 120;
            if (t <= T_ONION) return 1225 + (t - T_ERASER) * 120;
            if (t <= T_DEL) return 1225 + (t - T_ADD) * 120;
            return 1345;
        }

        private float toolY(int t) {
            if (t < 8) return 170 + (t / 4) * 96;
            if (t < T_ERASER) return 375;
            if (t <= T_ONION) return 478;
            if (t <= T_DEL) return 581;
            return 684;
        }

        private int hitTool(float x, float y) {
            for (int t = 0; t < T_COUNT; t++) {
                float hw = t == T_PLAY ? 170 : (t < 8 ? 44 : 52), hh = t < 8 ? 44 : 46;
                if (Math.abs(x - toolX(t)) < hw && Math.abs(y - toolY(t)) < hh) return t;
            }
            return -1;
        }

        private float slotTarget(int i) { return 60 + i * 122; }

        /** 页条上的第几格，-2 = 末尾的“加一页”格，-1 = 没点到。 */
        private int hitSlot(float x, float y) {
            if (y < 768 || y > 868) return -1;
            int n = cur.frames.size();
            for (int i = 0; i < n; i++) if (x >= slotTarget(i) - 6 && x < slotTarget(i) + 116) return i;
            if (n < MAXF && x >= slotTarget(n) - 6 && x < slotTarget(n) + 116) return -2;
            return -1;
        }

        private void useTool(int t) {
            toolK[t] = 1.3f;
            if (t < 8) { color = t; eraser = false; prefs.edit().putInt("color", t).apply(); sound(Sfx.PICK); }
            else if (t < T_ERASER) { size = t - T_SIZE0; eraser = false; sound(Sfx.PICK); }
            else if (t == T_ERASER) { eraser = !eraser; sound(Sfx.PICK); }
            else if (t == T_UNDO) undoLast();
            else if (t == T_ONION) { onion = !onion; sound(Sfx.CLICK); }
            else if (t == T_ADD) addFrame(false);
            else if (t == T_COPY) addFrame(true);
            else if (t == T_DEL) deleteFrame();
            else if (t == T_PLAY) startPlay();
        }

        // ------------------------------------------------------------ 粒子

        private Bit obtain() { return bitPool.isEmpty() ? new Bit() : bitPool.remove(bitPool.size() - 1); }

        private void starBurst(float x, float y, int n) {
            for (int i = 0; i < n; i++) {
                Bit b = obtain();
                float a = random.nextFloat() * 6.283f, v = 80 + random.nextFloat() * 140;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * v; b.vy = (float) Math.sin(a) * v - 60;
                b.life = b.max = 0.6f + random.nextFloat() * 0.4f; b.size = 10 + random.nextFloat() * 8;
                b.rot = random.nextFloat() * 360; b.star = true; b.color = PALETTE[1 + random.nextInt(PALETTE.length - 1)];
                bits.add(b);
            }
        }

        private void puff(float x, float y, int n) {
            for (int i = 0; i < n; i++) {
                Bit b = obtain();
                float a = random.nextFloat() * 6.283f, v = 40 + random.nextFloat() * 90;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * v; b.vy = (float) Math.sin(a) * v;
                b.life = b.max = 0.45f + random.nextFloat() * 0.3f; b.size = 10 + random.nextFloat() * 12;
                b.rot = 0; b.star = false; b.color = Color.rgb(200, 200, 210);
                bits.add(b);
            }
        }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == EDIT) {
                endStroke();
                state = MENU; menuSel = 0; cardT = 0;
                left = right = up = down = okHeld = false;
                sound(Sfx.CLICK);
                return false;
            }
            if (state == PLAY) { state = EDIT; enterT = 1; sound(Sfx.CLICK); return false; }
            return true;   // 开始页、卡片上按返回：退出（onPause 会自动保存）
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            if (state == EDIT) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: left = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: right = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP: up = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: down = true; return true;
                    case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_BUTTON_X:
                        if (repeat == 0) startPlay();
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_Y:
                        if (repeat == 0) undoLast();
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_PAGE_UP:
                        if (repeat == 0) selectFrame(fi - 1);
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_R1: case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_PAGE_DOWN:
                        if (repeat == 0) selectFrame(fi + 1);
                        return true;
                }
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    pressT = 0;
                    if (onPaper(cx, cy)) { okHeld = true; endStroke(); penAt(cx, cy); }
                    else {
                        int t = hitTool(cx, cy);
                        if (t >= 0) useTool(t);
                        else {
                            int sl = hitSlot(cx, cy);
                            if (sl >= 0) selectFrame(sl);
                            else if (sl == -2) { fi = cur.frames.size() - 1; addFrame(false); }
                            else sound(Sfx.BUMP);
                        }
                    }
                    return true;
                }
                return false;
            }
            if (repeat > 0 && !(k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT)) return true;
            if (state == HOME) {
                int n = tileCount(), cols = 5;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: if (homeSel > 0) homeSel--; break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: if (homeSel < n - 1) homeSel++; break;
                    case KeyEvent.KEYCODE_DPAD_UP: if (homeSel >= cols) homeSel -= cols; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (homeSel + cols < n) homeSel += cols; else if (homeSel / cols < (n - 1) / cols) homeSel = n - 1; break;
                    default:
                        if (isOk(k)) { openTile(homeSel); return true; }
                        return false;
                }
                sound(Sfx.MOVE);
                return true;
            }
            if (state == PLAY) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (speed > 0) { speed--; speedChanged(); } else sound(Sfx.BUMP); }
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (speed < FPS.length - 1) { speed++; speedChanged(); } else sound(Sfx.BUMP); }
                else if (isOk(k)) { paused = !paused; sound(Sfx.CLICK); }
                else if (k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_BUTTON_X) { state = EDIT; enterT = 1; sound(Sfx.CLICK); }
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
                if (menuSel == 0) { state = EDIT; sound(Sfx.CLICK); }
                else if (menuSel == 1) startPlay();
                else goHome();
                return true;
            }
            return false;
        }

        private void speedChanged() {
            cur.fps = FPS[speed];
            dirty = dirty || hasInk(cur);
            speedPulse = 0;
            sound(Sfx.PICK);
        }

        boolean keyUp(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: left = false; return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: right = false; return true;
                case KeyEvent.KEYCODE_DPAD_UP: up = false; return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: down = false; return true;
            }
            if (isOk(k)) {
                okHeld = false;
                endStroke();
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
            pressT += dt; flipT = Math.min(1, flipT + dt / 0.3f); speedPulse += dt;
            int n = tileCount();
            for (int i = 0; i < n && i < tileK.length; i++) tileK[i] += ((state == HOME && i == homeSel ? 1.08f : 1f) - tileK[i]) * Math.min(1, dt * 12);
            int hover = state == EDIT ? hitTool(cx, cy) : -1;
            for (int t = 0; t < T_COUNT; t++) {
                boolean active = (t < 8 && t == color && !eraser) || (t >= T_SIZE0 && t < T_ERASER && t - T_SIZE0 == size)
                        || (t == T_ERASER && eraser) || (t == T_ONION && onion);
                float target = t == hover ? 1.18f : (active ? 1.08f : 1f);
                toolK[t] += (target - toolK[t]) * Math.min(1, dt * 12);
            }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next();
                b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.rot += 180 * dt;
                b.vx *= 1 - dt * 2.5f; b.vy = b.vy * (1 - dt * 2.5f) + (b.star ? 80 : -20) * dt;
                if (b.life <= 0) { it.remove(); bitPool.add(b); }
            }
            if (cur != null) {
                for (int i = 0; i < cur.frames.size(); i++) {
                    Frame f = cur.frames.get(i);
                    float target = slotTarget(i);
                    if (f.slotX < 0) f.slotX = target;
                    f.slotX += (target - f.slotX) * Math.min(1, dt * 12);
                    f.popT = Math.min(1, f.popT + dt / 0.35f);
                }
            }
            if (state == EDIT) {
                // 画笔：按住方向键加速，松开后滑一小段停下；画画的时候慢一点更好控制
                float sp = okHeld ? drawSpeed : maxSpeed;
                float tx = ((right ? 1 : 0) - (left ? 1 : 0) + stickX) * sp;
                float ty = ((down ? 1 : 0) - (up ? 1 : 0) + stickY) * sp;
                vx += (tx - vx) * Math.min(1, dt * 9);
                vy += (ty - vy) * Math.min(1, dt * 9);
                float minX = okHeld ? PX : 20, maxX = okHeld ? PX + PW * PK - 1 : W - 20;
                float minY = okHeld ? PY : 20, maxY = okHeld ? PY + PH * PK - 1 : H - 20;
                cx = Math.max(minX, Math.min(maxX, cx + vx * dt));
                cy = Math.max(minY, Math.min(maxY, cy + vy * dt));
                if (okHeld && onPaper(cx, cy)) penAt(cx, cy);
            }
            if (state == PLAY && !paused && cur != null) {
                float interval = 1f / FPS[speed];
                playClock += dt;
                if (playClock >= interval) {
                    playClock -= interval;
                    if (playClock > interval) playClock = 0;
                    playFrame = (playFrame + 1) % cur.frames.size();
                    if (cur.frames.size() > 1) sound(Sfx.FLIP);
                }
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
                bg = new LinearGradient(0, 0, 0, h, new int[]{Color.rgb(227, 242, 253), Color.rgb(237, 231, 246), Color.rgb(255, 243, 224)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            for (int i = 0; i < 10; i++) {   // 背景里慢慢飘的小纸片
                float px = (i * 311 % 1600) + (float) Math.sin(time * 0.25 + i) * 30;
                float py = (i * 173 % 900) + (float) Math.cos(time * 0.2 + i * 2) * 24;
                c.save();
                c.rotate(i * 23 + time * 4 * (i % 2 == 0 ? 1 : -1), X(px), Y(py));
                paint.setColor((PALETTE[i % 8] & 0x00FFFFFF) | 0x1A000000);
                rect.set(X(px - 30), Y(py - 20), X(px + 30), Y(py + 20));
                c.drawRoundRect(rect, 6 * s, 6 * s, paint);
                c.restore();
            }
            if (state == HOME) drawHome(c);
            else if (state == PLAY) drawPlay(c, w, h);
            else {
                drawEdit(c);
                if (state == MENU) drawMenu(c, w, h);
            }
            drawBits(c);
        }

        /** 把一页的笔画画到 (l,t)，k = 纸面 → 虚拟画布的缩放。alpha < 255 时整页淡一些（洋葱皮）。 */
        private void drawFrame(Canvas c, Frame f, float l, float t, float k, int alpha, boolean tint) {
            c.save();
            c.translate(X(l), Y(t));
            c.scale(k * s, k * s);
            for (Stroke st : f.strokes) {
                line.setStrokeWidth(st.width);
                int col = tint ? Color.rgb(120, 144, 156) : PALETTE[st.color];
                line.setColor((col & 0x00FFFFFF) | (alpha << 24));
                c.drawPath(st.path, line);
            }
            c.restore();
        }

        private Bitmap thumbOf(Frame f) {
            if (f.thumb == null || f.dirty) {
                if (f.thumb == null) f.thumb = Bitmap.createBitmap(TW, TH, Bitmap.Config.ARGB_8888);
                Canvas tc = new Canvas(f.thumb);
                tc.drawColor(Color.WHITE);
                tc.scale(TW / PW, TH / PH);
                for (Stroke st : f.strokes) {
                    line.setStrokeWidth(Math.max(st.width, 7));
                    line.setColor(PALETTE[st.color]);
                    tc.drawPath(st.path, line);
                }
                f.dirty = false;
            }
            return f.thumb;
        }

        private void drawThumb(Canvas c, Frame f, float l, float t, float tw, float th) {
            dst.set((int) X(l), (int) Y(t), (int) X(l + tw), (int) Y(t + th));
            c.drawBitmap(thumbOf(f), null, dst, bmpPaint);
        }

        private void drawHome(Canvas c) {
            float head = easeOutCubic(homeT / 0.5f);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(62 * s);
            text.setColor(Color.argb((int) (255 * head), 57, 73, 171));
            c.drawText("🎞️ 小动画", X(70), Y(98 - 30 * (1 - head)), text);
            text.setTextAlign(Paint.Align.CENTER);
            if (baby) {
                float size = 30 * s;
                pill(c, X(1320), Y(78), "👶 宝宝模式", size, Color.rgb(255, 205, 210), 1, pw("👶 宝宝模式", size));
            }
            int n = tileCount();
            float tw = 270, th = 169, gap = 30;
            String[] tplNames = {"弹弹球", "走路的小人", "开花"};
            for (int i = 0; i < n; i++) {
                float a = clamp01((homeT - 0.04f * i) / 0.5f);
                if (a <= 0) continue;
                float e = easeOutBack(a);
                float l = 65 + (i % 5) * (tw + gap), t = 150 + (i / 5) * (th + 78) + (1 - e) * 90;
                boolean on = i == homeSel;
                c.save();
                c.scale(tileK[i], tileK[i], X(l + tw / 2), Y(t + th / 2));
                if (on) {
                    paint.setColor(Color.argb((int) (150 + 60 * Math.sin(time * 3)), 255, 179, 0));
                    rect.set(X(l - 10), Y(t - 10), X(l + tw + 10), Y(t + th + 10));
                    c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                }
                paint.setColor(Color.argb(45, 0, 0, 0));
                rect.set(X(l + 5), Y(t + 8), X(l + tw + 5), Y(t + th + 8));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                paint.setColor(i == 0 ? Color.rgb(232, 234, 246) : Color.WHITE);
                rect.set(X(l), Y(t), X(l + tw), Y(t + th));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                Anim an = tileAnim(i);
                if (i == 0) {
                    float pulse = on ? 1 + 0.08f * (float) Math.sin(time * 4) : 1;
                    text.setTextSize(96 * s * pulse);
                    text.setColor(ACCENT);
                    c.drawText("＋", X(l + tw / 2), Y(t + th / 2 + 34), text);
                } else if (an != null && !an.frames.isEmpty()) {
                    // 选中的那个会在格子里动起来
                    int fr = on ? (int) (time * an.fps) % an.frames.size() : 0;
                    drawThumb(c, an.frames.get(fr), l + 8, t + 8, tw - 16, th - 16);
                    if (i >= 4) {
                        text.setTextSize(24 * s);
                        text.setColor(Color.argb(150, 57, 73, 171));
                        c.drawText(an.frames.size() + " 页", X(l + tw - 40), Y(t + th - 14), text);
                    }
                }
                text.setTextSize((on ? 30 : 26) * s);
                text.setColor(on ? ACCENT : Color.argb(190, 57, 73, 171));
                String label = i == 0 ? "新的动画" : (i <= 3 ? "⭐ " + tplNames[i - 1] : "");
                if (label.length() > 0) c.drawText(label, X(l + tw / 2), Y(t + th + 42), text);
                c.restore();
            }
            text.setTextSize(28 * s);
            text.setColor(Color.argb((int) (170 * head), 57, 73, 171));
            c.drawText("方向键选择 · OK 打开", X(W / 2), Y(878), text);
        }

        private void drawEdit(Canvas c) {
            Frame f = cur.frames.get(fi);
            float e = easeOutBack(enterT);
            float k = 0.88f + 0.12f * e;
            float pw = PW * PK, ph = PH * PK;
            c.save();
            c.scale(k, k, X(PX + pw / 2), Y(PY + ph / 2));
            // 纸后面露出的几页（像一本小本子）
            for (int j = 2; j >= 1; j--) {
                paint.setColor(Color.rgb(250 - j * 6, 250 - j * 6, 252 - j * 4));
                rect.set(X(PX + j * 7), Y(PY + j * 7), X(PX + pw + j * 7), Y(PY + ph + j * 7));
                c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            }
            // 换页时纸轻轻滑一下
            float fe = easeOutCubic(flipT);
            float slide = flipDir * 70 * (1 - fe);
            c.save();
            c.translate(slide * s, 0);
            paint.setColor(Color.WHITE);
            rect.set(X(PX), Y(PY), X(PX + pw), Y(PY + ph));
            c.drawRoundRect(rect, 16 * s, 16 * s, paint);
            c.save();
            c.clipRect(rect);
            if (onion && fi > 0) drawFrame(c, cur.frames.get(fi - 1), PX, PY, PK, baby ? 95 : 70, true);
            if (flipT < 1 && prevFi < cur.frames.size() && prevFi != fi) drawFrame(c, cur.frames.get(prevFi), PX, PY, PK, (int) (255 * (1 - fe)), false);
            drawFrame(c, f, PX, PY, PK, (int) (255 * (flipT < 1 ? fe : 1)), false);
            c.restore();
            c.restore();
            c.restore();

            // 右边工具栏
            float slideIn = (1 - easeOutCubic(enterT)) * 500;
            c.save();
            c.translate(slideIn * s, 0);
            paint.setColor(Color.argb(205, 255, 255, 255));
            rect.set(X(1140), Y(95), X(1555), Y(745));
            c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            for (int t = 0; t < 8; t++) {
                float tx = toolX(t), ty = toolY(t), kk = toolK[t];
                if (t == color && !eraser) {
                    paint.setColor(ACCENT);
                    c.drawCircle(X(tx), Y(ty), 44 * kk * s, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(X(tx), Y(ty), 39 * kk * s, paint);
                }
                paint.setColor(PALETTE[t]);
                c.drawCircle(X(tx), Y(ty), 33 * kk * s, paint);
                paint.setColor(Color.argb(90, 255, 255, 255));
                c.drawCircle(X(tx - 10 * kk), Y(ty - 10 * kk), 8 * kk * s, paint);
            }
            for (int t = T_SIZE0; t < T_ERASER; t++) {
                boolean on = t - T_SIZE0 == size && !eraser;
                toolBox(c, t, on, 52, 44);
                paint.setColor(PALETTE[color]);
                c.drawCircle(X(toolX(t)), Y(toolY(t)), SIZES[t - T_SIZE0] * PK * 0.55f * toolK[t] * s + 2 * s, paint);
            }
            toolIcon(c, T_ERASER, eraser, "🧽");
            toolIcon(c, T_UNDO, false, "↶");
            toolIcon(c, T_ONION, onion, "👻");
            toolIcon(c, T_ADD, false, "➕");
            toolIcon(c, T_COPY, false, "📄");
            toolIcon(c, T_DEL, false, "🗑️");
            // 播放按钮
            float bx = toolX(T_PLAY), by = toolY(T_PLAY), kk = toolK[T_PLAY];
            c.save();
            c.scale(kk, kk, X(bx), Y(by));
            paint.setColor(Color.argb(40, 0, 0, 0));
            rect.set(X(bx - 166), Y(by - 40), X(bx + 174), Y(by + 52));
            c.drawRoundRect(rect, 46 * s, 46 * s, paint);
            paint.setColor(Color.rgb(102, 187, 106));
            rect.set(X(bx - 170), Y(by - 46), X(bx + 170), Y(by + 46));
            c.drawRoundRect(rect, 46 * s, 46 * s, paint);
            tmpPath.rewind();
            tmpPath.moveTo(X(bx - 22), Y(by - 26)); tmpPath.lineTo(X(bx + 28), Y(by)); tmpPath.lineTo(X(bx - 22), Y(by + 26)); tmpPath.close();
            paint.setColor(Color.WHITE);
            c.drawPath(tmpPath, paint);
            c.restore();
            c.restore();

            // 页条
            int n = cur.frames.size();
            for (int i = 0; i < n; i++) {
                Frame fr = cur.frames.get(i);
                float l = fr.slotX, t = 778;
                float pk = easeOutBack(fr.popT);
                boolean on = i == fi;
                float kk2 = pk * (on ? 1.1f : 1f);
                c.save();
                c.scale(kk2, kk2, X(l + 55), Y(t + 35));
                if (on) {
                    paint.setColor(Color.rgb(255, 179, 0));
                    rect.set(X(l - 7), Y(t - 7), X(l + 117), Y(t + 76));
                    c.drawRoundRect(rect, 12 * s, 12 * s, paint);
                }
                paint.setColor(Color.argb(40, 0, 0, 0));
                rect.set(X(l + 3), Y(t + 5), X(l + 113), Y(t + 74));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                drawThumb(c, fr, l, t, 110, 69);
                text.setTextSize(22 * s);
                text.setColor(on ? Color.rgb(230, 81, 0) : Color.argb(150, 57, 73, 171));
                c.drawText(String.valueOf(i + 1), X(l + 55), Y(t + 100), text);
                c.restore();
            }
            if (n < MAXF) {   // 末尾的“加一页”格
                float l = slotTarget(n), t = 778;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 * s);
                paint.setColor(Color.argb(110, 57, 73, 171));
                rect.set(X(l), Y(t), X(l + 110), Y(t + 69));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                paint.setStyle(Paint.Style.FILL);
                text.setTextSize(44 * s);
                text.setColor(Color.argb(140, 57, 73, 171));
                c.drawText("+", X(l + 55), Y(t + 50), text);
            }
            drawHud(c);
            if (state == EDIT) drawPencil(c);
        }

        private void toolBox(Canvas c, int t, boolean on, float hw, float hh) {
            float tx = toolX(t), ty = toolY(t), kk = toolK[t];
            c.save();
            c.scale(kk, kk, X(tx), Y(ty));
            paint.setColor(on ? Color.rgb(197, 202, 233) : Color.argb(30, 57, 73, 171));
            rect.set(X(tx - hw), Y(ty - hh), X(tx + hw), Y(ty + hh));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            if (on) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4 * s);
                paint.setColor(ACCENT);
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            c.restore();
        }

        private void toolIcon(Canvas c, int t, boolean on, String icon) {
            toolBox(c, t, on, 52, 44);
            float kk = toolK[t];
            text.setTextSize(48 * kk * s);
            text.setColor(ACCENT);
            c.drawText(icon, X(toolX(t)), Y(toolY(t) + 17 * kk), text);
        }

        private void drawPlay(Canvas c, int w, int h) {
            int n = cur.frames.size();
            float k = 1.6f, pw = PW * k, ph = PH * k, l = (W - pw) / 2, t = 40;
            float e = easeOutBack(enterT);
            c.save();
            float sc = 0.8f + 0.2f * e;
            c.scale(sc, sc, X(W / 2), Y(t + ph / 2));
            // 底下的小本子
            for (int j = 3; j >= 1; j--) {
                paint.setColor(Color.rgb(245 - j * 8, 245 - j * 8, 250 - j * 6));
                rect.set(X(l + j * 6), Y(t + j * 8), X(l + pw + j * 6), Y(t + ph + j * 8));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            }
            float interval = 1f / FPS[speed];
            float tr = Math.min(0.2f, interval * 0.45f);
            float p = paused || n < 2 ? 0 : clamp01((playClock - (interval - tr)) / tr);
            Frame now = cur.frames.get(playFrame % n), next = cur.frames.get((playFrame + 1) % n);
            rect.set(X(l), Y(t), X(l + pw), Y(t + ph));
            if (p > 0) {
                // 翻页：下一页在底下，这一页从右边往左翻起来（缓入缓出）
                paint.setColor(Color.WHITE);
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                c.save();
                c.clipRect(rect);
                drawFrame(c, next, l, t, k, 255, false);
                c.restore();
                float fp = easeInOutCubic(p);
                float sx = 1 - fp;
                c.save();
                c.scale(Math.max(0.001f, sx), 1, X(l), Y(t + ph / 2));
                paint.setColor(Color.WHITE);
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                c.save();
                c.clipRect(rect);
                drawFrame(c, now, l, t, k, 255, false);
                c.restore();
                paint.setColor(Color.argb((int) (90 * fp), 40, 40, 60));   // 翻起来的那页变暗一点
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                c.restore();
                paint.setColor(Color.argb((int) (60 * Math.sin(fp * Math.PI)), 0, 0, 0));   // 翻页的影子
                rect.set(X(l + pw * sx), Y(t), X(l + pw * sx + 40 * (1 - Math.abs(0.5f - fp) * 2)), Y(t + ph));
                c.drawRect(rect, paint);
            } else {
                paint.setColor(Color.WHITE);
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                c.save();
                c.clipRect(rect);
                drawFrame(c, now, l, t, k, 255, false);
                c.restore();
            }
            if (paused) {
                float pk = 1 + 0.05f * (float) Math.sin(time * 4);
                paint.setColor(Color.argb(120, 0, 0, 0));
                c.drawCircle(X(W / 2), Y(t + ph / 2), 70 * pk * s, paint);
                paint.setColor(Color.WHITE);
                rect.set(X(W / 2 - 26), Y(t + ph / 2 - 32), X(W / 2 - 8), Y(t + ph / 2 + 32)); c.drawRect(rect, paint);
                rect.set(X(W / 2 + 8), Y(t + ph / 2 - 32), X(W / 2 + 26), Y(t + ph / 2 + 32)); c.drawRect(rect, paint);
            }
            c.restore();

            // 底部：速度条（🐢 ●●●○○ 🐇）和页码
            float size = 32 * s, cyy = Y(860);
            String fs = "🎞 " + (playFrame % n + 1) + "/" + n;
            float wf = pw("🎞 88/88", size);
            pill(c, X(90), cyy, fs, size, Color.WHITE, 1, wf);
            float bx = W / 2, sk = speedPulse < 0.3f ? 1 + 0.08f * (float) Math.sin(speedPulse / 0.3f * Math.PI) : 1;
            c.save();
            c.scale(sk, sk, X(bx), cyy);
            paint.setColor(Color.argb(150, 57, 73, 171));
            rect.set(X(bx - 260), cyy - size * 0.85f, X(bx + 260), cyy + size * 0.85f);
            c.drawRoundRect(rect, size * 0.85f, size * 0.85f, paint);
            text.setTextSize(size);
            text.setColor(Color.WHITE);
            c.drawText("◀ 🐢", X(bx - 185), cyy + size * 0.36f, text);
            c.drawText("🐇 ▶", X(bx + 185), cyy + size * 0.36f, text);
            for (int i = 0; i < FPS.length; i++) {
                paint.setColor(i <= speed ? Color.rgb(255, 213, 79) : Color.argb(110, 255, 255, 255));
                c.drawCircle(X(bx - 80 + i * 40), cyy, (i == speed ? 13 : 10) * s, paint);
            }
            c.restore();
            if (baby) pill(c, X(1290), cyy, "👶 宝宝模式", size, Color.rgb(255, 205, 210), 1, pw("👶 宝宝模式", size));
        }

        private void drawBits(Canvas c) {
            for (Bit b : bits) {
                float a = clamp01(b.life / b.max);
                paint.setColor((b.color & 0x00FFFFFF) | ((int) (230 * a) << 24));
                if (b.star) {
                    float r = b.size * s * (0.5f + 0.5f * a);
                    c.save();
                    c.translate(X(b.x), Y(b.y));
                    c.rotate(b.rot);
                    tmpPath.rewind();
                    for (int i = 0; i < 10; i++) {
                        double ang = Math.PI / 5 * i - Math.PI / 2;
                        float rr = i % 2 == 0 ? r : r * 0.45f;
                        if (i == 0) tmpPath.moveTo((float) Math.cos(ang) * rr, (float) Math.sin(ang) * rr);
                        else tmpPath.lineTo((float) Math.cos(ang) * rr, (float) Math.sin(ang) * rr);
                    }
                    tmpPath.close();
                    c.drawPath(tmpPath, paint);
                    c.restore();
                } else {
                    c.drawCircle(X(b.x), Y(b.y), b.size * s * (1.4f - 0.4f * a), paint);
                }
            }
        }

        // ------------------------------------------------------------ HUD

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void pill(Canvas c, float lx, float cyy, String str, float size, int fg, float k, float pwFixed) {
            text.setTextSize(size);
            float ph = size * 1.7f, ccx = lx + pwFixed / 2;
            c.save();
            c.scale(k, k, ccx, cyy);
            paint.setColor(Color.argb(150, 57, 73, 171));
            rect.set(lx, cyy - ph / 2, lx + pwFixed, cyy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变化时不左右晃
            c.drawText(str, lx + size * 0.7f, cyy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void drawHud(Canvas c) {
            float size = 30 * s, cyy = Y(52), lx = X(60);
            String a = "🎞 " + (fi + 1) + "/" + cur.frames.size();
            float wa = pw("🎞 88/88", size);
            float k = flipT < 0.5f ? 1 + 0.08f * (float) Math.sin(flipT / 0.5f * Math.PI) : 1;
            pill(c, lx, cyy, a, size, Color.WHITE, k, wa);
            lx += wa + size * 0.6f;
            String o = onion ? "👻 开" : "👻 关";
            float wo = pw("👻 开", size);
            pill(c, lx, cyy, o, size, Color.WHITE, 1, wo);
            lx += wo + size * 0.6f;
            if (baby) pill(c, lx, cyy, "👶 宝宝模式", size, Color.rgb(255, 205, 210), 1, pw("👶 宝宝模式", size));
        }

        /** 画笔光标：笔尖就是画画的位置；拿着橡皮时画一块橡皮。 */
        private void drawPencil(Canvas c) {
            float k = 1;
            if (pressT < 0.3f) { float p = pressT / 0.3f; k = 1 - (float) Math.sin(p * Math.PI) * 0.18f * (1 - p); }
            float x = X(cx), y = Y(cy);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(160, 255, 255, 255));
            float rr = eraser ? 22 * PK : Math.max(14, SIZES[size] * PK / 2 + 4);
            c.drawCircle(x, y, rr * s, paint);
            paint.setStrokeWidth(2.5f * s);
            paint.setColor(Color.argb(200, 60, 50, 60));
            c.drawCircle(x, y, rr * s, paint);
            paint.setStyle(Paint.Style.FILL);
            c.save();
            c.translate(x, y);
            c.scale(s * k, s * k);
            c.rotate(-40);
            if (eraser) {
                paint.setColor(Color.argb(60, 0, 0, 0));
                rect.set(4, -18, 84, 22); c.drawRoundRect(rect, 8, 8, paint);
                paint.setColor(Color.rgb(248, 187, 208));
                rect.set(0, -20, 44, 20); c.drawRoundRect(rect, 8, 8, paint);
                paint.setColor(Color.rgb(144, 202, 249));
                rect.set(40, -20, 80, 20); c.drawRect(rect, paint);
            } else {
                int col = PALETTE[color];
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
            }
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
            String[] icons = {"✏️", "▶", "🏠"};
            String[] items = {"继续画", "播放", "回家"};
            float iw = cw * 0.26f, ih = ch * 0.3f;
            for (int i = 0; i < 3; i++) {
                float ix = mx + (i - 1) * iw * 1.15f;
                boolean on = i == menuSel;
                float kk = on ? 1.06f : 1f;
                c.save();
                c.scale(kk, kk, ix, y + ch * 0.48f);
                paint.setColor(on ? Color.rgb(92, 107, 192) : Color.argb(40, 92, 107, 192));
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
            text.setColor(Color.argb(190, 57, 73, 171));
            c.drawText("▲ 🎵 " + (musicOn ? "开" : "关") + "　　▼ 🔔 " + (soundOn ? "开" : "关"), mx, y + ch * 0.78f, text);
            c.drawText("◀ ▶ 选择 · OK 确定 · 再按返回 退出（会自动保存）", mx, y + ch * 0.9f, text);
            c.restore();
        }
    }
}
