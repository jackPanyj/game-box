package com.jack.tvmirror;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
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

/**
 * 对称画画：方向键移动画笔（按住会越走越快，松开滑一下停住），按住 OK 画画，画出来的线会同时镜像出好几份。
 * 右边是工具栏：对称方式（左右 / 4 份 / 6 份 / 8 份）、笔刷（圆头 / 发光 / 彩虹 / 星星）、颜色、粗细、背景、撤销 / 清空 / 播放。
 * 把画笔移到工具上按 OK 就能换。画好的线条自动保存在 8 个画框里，首页就是小画册。
 * 「播放」会让整幅画自己从头再画一遍。返回键打开菜单。
 */
public class MirrorActivity extends Activity {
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
            if (game.analog()) {   // 画画时：摇杆直接控制画笔速度（模拟量）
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

    /** 一笔：对称方式、笔刷、颜色、粗细 + 点（画布坐标）。 */
    static final class Stroke {
        final int mode, brush, color, size;
        float[] p = new float[64];
        int n;
        Stroke(int mode, int brush, int color, int size) { this.mode = mode; this.brush = brush; this.color = color; this.size = size; }
        void add(float x, float y) {
            if (2 * n + 2 > p.length) p = java.util.Arrays.copyOf(p, p.length * 2);
            p[2 * n] = x; p[2 * n + 1] = y; n++;
        }
    }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final float AX = 40, AY = 40, AW = 1200, AH = 820, CX = AW / 2, CY = AH / 2;   // 画布
        private static final int GALLERY = 0, DRAW = 1, MENU = 2;
        private static final int SLOTS = 8, MAX_POINTS = 14000;
        private static final int ROUND = 0, GLOW = 1, RAINBOW = 2, SPARKLE = 3;
        private static final int[] COPIES = {2, 4, 6, 8};
        private static final int[] COLORS = {
                Color.rgb(255, 82, 82), Color.rgb(255, 171, 64), Color.rgb(255, 235, 59), Color.rgb(118, 255, 3), Color.rgb(29, 233, 182),
                Color.rgb(64, 196, 255), Color.rgb(83, 109, 254), Color.rgb(224, 64, 251), Color.rgb(255, 128, 171), Color.rgb(255, 255, 255)};
        private static final int[] BGS = {
                Color.rgb(22, 26, 52), Color.rgb(44, 22, 64), Color.rgb(250, 250, 252), Color.rgb(255, 236, 242), Color.rgb(224, 247, 238)};
        private static final float[] SIZES = {9, 18, 32}, SIZES_BABY = {16, 28, 44};
        // 工具种类
        private static final int T_MODE = 0, T_BRUSH = 1, T_COLOR = 2, T_SIZE = 3, T_BG = 4, T_ACT = 5;
        private static final int A_UNDO = 0, A_CLEAR = 1, A_PLAY = 2;
        private static final String AL = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz-_";

        private final boolean baby = KidCare.baby();
        private final float[] sizes = baby ? SIZES_BABY : SIZES;
        @SuppressWarnings("unchecked")
        private final ArrayList<Stroke>[] slots = new ArrayList[SLOTS];
        private final int[] slotBg = new int[SLOTS];
        private final Bitmap[] thumbs = new Bitmap[SLOTS];
        private final boolean[] thumbDirty = new boolean[SLOTS];
        private final float[] thumbK = new float[SLOTS];
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path(), star = new Path(), tri = new Path();
        private final float[] hsv = {0, 0.75f, 1};
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        // 工具栏
        private final float[] toolX = new float[40], toolY = new float[40], toolR = new float[40], toolK = new float[40];
        private final int[] toolType = new int[40], toolVal = new int[40];
        private int toolN;

        private int state = GALLERY, sel, menuSel, slot;
        private int mode = 2, brush = GLOW, color = 4, size = 1, bg = 0;
        private ArrayList<Stroke> strokes;
        private ArrayList<Stroke> cleared;          // 清空前的样子，撤销可以找回来
        private Stroke cur, flash;
        private Bitmap art;
        private Canvas artCanvas;
        private int totalPoints;
        private float time, galleryT, enterT, cardT, flashT = 9, penT = 9, clearT = 9, guideT = 1, pressT = 9, fullT = 9;
        private int bgFrom, guideFrom;
        private float bgT = 1;
        // 播放
        private boolean playing;
        private float playT, playDur;
        private int playIdx, playDone, playTotal;
        // 画笔
        private float cx = AX + CX, cy = AY + CY, vx, vy, stickX, stickY, holdT;
        private boolean left, right, up, down, okHeld, penDown;
        private Shader bgShader;
        private int bgH = -1;
        // 共享界面库 + 小画家吉祥物
        private final Ui ui = new Ui();
        private final Toon kid = new Toon();
        private final float[] menuFocus = new float[3];

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("mirror", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            sel = Math.max(0, Math.min(SLOTS - 1, prefs.getInt("sel", 0)));
            mode = clamp(prefs.getInt("mode", 2), 0, 3);
            brush = clamp(prefs.getInt("brush", GLOW), 0, 3);
            color = clamp(prefs.getInt("color", 4), 0, COLORS.length - 1);
            size = clamp(prefs.getInt("size", 1), 0, 2);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            for (int i = 0; i < SLOTS; i++) {
                slots[i] = new ArrayList<>();
                slotBg[i] = load(prefs.getString("a" + i, null), slots[i]);
                thumbDirty[i] = true;
                thumbK[i] = 1;
            }
            // 四角星（星星笔刷用）
            for (int i = 0; i < 8; i++) {
                double a = Math.PI / 4 * i - Math.PI / 2;
                float r = i % 2 == 0 ? 1f : 0.32f;
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
            tri.moveTo(-0.6f, -0.8f); tri.lineTo(0.9f, 0); tri.lineTo(-0.6f, 0.8f); tri.close();
            buildTools();
            // 小画家：戴毛线帽，手里拿一支和当前颜色一样的画笔
            kid.hairStyle = Toon.HAIR_BOB; kid.hat = Toon.HAT_BEANIE; kid.hatColor = 0xFF7E57C2;
            kid.shirt = 0xFFFFCA28; kid.pants = 0xFF5C6BC0; kid.shoes = 0xFFFF7043; kid.skirt = true;
            kid.rebuild();
            kid.holding = true; kid.aim = 35;
            kid.hand = new Toon.Hand() {
                @Override public void draw(Canvas c, Paint p) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Toon.OUTLINE);
                    c.drawRoundRect(-4, -9, 62, 9, 9, 9, p);
                    c.drawCircle(66, 0, 12, p);
                    p.setColor(0xFF7E57C2);
                    c.drawRoundRect(0, -5, 44, 5, 5, 5, p);
                    p.setColor(0xFFB0BEC5);
                    c.drawRect(42, -6, 52, 6, p);
                    p.setColor(COLORS[color] == Color.WHITE ? 0xFFFFF59D : COLORS[color]);
                    c.drawCircle(64, 0, 8, p);
                    p.setColor(Color.argb(120, 255, 255, 255));
                    c.drawCircle(61, -3, 3, p);
                }
            };
            setFocusable(true);
        }

        private static int clamp(int v, int a, int b) { return Math.max(a, Math.min(b, v)); }

        private void addTool(int type, int val, float x, float y, float r) {
            toolType[toolN] = type; toolVal[toolN] = val; toolX[toolN] = x; toolY[toolN] = y; toolR[toolN] = r; toolK[toolN] = 1; toolN++;
        }

        private void buildTools() {
            for (int i = 0; i < 4; i++) addTool(T_MODE, i, 1302 + i * 79, 112, 34);
            for (int i = 0; i < 4; i++) addTool(T_BRUSH, i, 1302 + i * 79, 222, 34);
            for (int i = 0; i < 10; i++) addTool(T_COLOR, i, 1297 + (i % 5) * 62, 322 + (i / 5) * 66, 26);
            for (int i = 0; i < 3; i++) addTool(T_SIZE, i, 1322 + i * 98, 498, 32);
            for (int i = 0; i < 5; i++) addTool(T_BG, i, 1297 + i * 62, 592, 24);
            for (int i = 0; i < 3; i++) addTool(T_ACT, i, 1316 + i * 106, 705, 42);
        }

        private int hitTool(float x, float y) {
            int best = -1;
            float bestD = Float.MAX_VALUE;
            for (int i = 0; i < toolN; i++) {
                float dx = x - toolX[i], dy = y - toolY[i], d = dx * dx + dy * dy, r = toolR[i] * (baby ? 1.5f : 1.25f) + 6;
                if (d < r * r && d < bestD) { bestD = d; best = i; }
            }
            return best;
        }

        // ------------------------------------------------------------ 保存（紧凑：每个坐标 2 个字符）

        private static void putNum(StringBuilder sb, int v) {
            v = Math.max(0, Math.min(4095, v));
            sb.append(AL.charAt(v >> 6)).append(AL.charAt(v & 63));
        }

        private void saveSlot() {
            StringBuilder sb = new StringBuilder(totalPoints * 4 + 64);
            sb.append(AL.charAt(bg));
            for (Stroke st : strokes) {
                sb.append('.');
                sb.append(AL.charAt(st.mode)).append(AL.charAt(st.brush)).append(AL.charAt(st.color)).append(AL.charAt(st.size));
                for (int i = 0; i < st.n; i++) { putNum(sb, Math.round(st.p[2 * i] * 3)); putNum(sb, Math.round(st.p[2 * i + 1] * 3)); }
            }
            slotBg[slot] = bg;
            thumbDirty[slot] = true;
            prefs.edit().putString("a" + slot, sb.toString()).apply();
        }

        /** 读出一个画框，返回背景序号。坏数据就当空白。 */
        private static int load(String s, ArrayList<Stroke> out) {
            if (s == null || s.length() == 0) return 0;
            try {
                int b = clamp(AL.indexOf(s.charAt(0)), 0, BGS.length - 1);
                String[] parts = s.split("\\.");
                for (int k = 1; k < parts.length; k++) {
                    String q = parts[k];
                    if (q.length() < 8) continue;
                    Stroke st = new Stroke(clamp(AL.indexOf(q.charAt(0)), 0, 3), clamp(AL.indexOf(q.charAt(1)), 0, 3),
                            clamp(AL.indexOf(q.charAt(2)), 0, COLORS.length - 1), clamp(AL.indexOf(q.charAt(3)), 0, 2));
                    for (int i = 4; i + 3 < q.length(); i += 4) {
                        int x = AL.indexOf(q.charAt(i)) * 64 + AL.indexOf(q.charAt(i + 1));
                        int y = AL.indexOf(q.charAt(i + 2)) * 64 + AL.indexOf(q.charAt(i + 3));
                        st.add(x / 3f, y / 3f);
                    }
                    if (st.n > 0) out.add(st);
                }
                return b;
            } catch (Exception e) {
                out.clear();
                return 0;
            }
        }

        // ------------------------------------------------------------ 画线条

        private void applyCopy(Canvas c, int m, int k) {
            if (k == 0) return;
            if (m == 0) c.scale(-1, 1, CX, CY);
            else c.rotate(360f / COPIES[m] * k, CX, CY);
        }

        private void buildPath(Stroke st, int m) {
            path.rewind();
            float[] p = st.p;
            path.moveTo(p[0], p[1]);
            for (int i = 1; i < m; i++) {
                float mx = (p[2 * i - 2] + p[2 * i]) / 2, my = (p[2 * i - 1] + p[2 * i + 1]) / 2;
                path.quadTo(p[2 * i - 2], p[2 * i - 1], mx, my);
            }
            if (m > 1) path.lineTo(p[2 * m - 2], p[2 * m - 1]);
            else path.lineTo(p[0] + 0.1f, p[1]);   // 只有一个点：画成圆点
        }

        private static int withAlpha(int col, int a) { return (col & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

        private static int lighten(int col, float k) {
            int r = Color.red(col), g = Color.green(col), b = Color.blue(col);
            return Color.rgb(r + (int) ((255 - r) * k), g + (int) ((255 - g) * k), b + (int) ((255 - b) * k));
        }

        /** 把一笔按它的对称方式画 COPIES 份；upto = 只画前几个点（播放用）。 */
        private void drawStroke(Canvas c, Stroke st, int upto) {
            int m = Math.min(upto, st.n);
            if (m <= 0) return;
            float w = sizes[st.size];
            int col = COLORS[st.color];
            if (st.brush == ROUND || st.brush == GLOW || st.brush == SPARKLE) buildPath(st, m);
            for (int k = 0; k < COPIES[st.mode]; k++) {
                c.save();
                applyCopy(c, st.mode, k);
                switch (st.brush) {
                    case ROUND:
                        strokePath(c, col, w);
                        break;
                    case GLOW:
                        strokePath(c, withAlpha(col, 46), w * 2.6f);
                        strokePath(c, withAlpha(col, 90), w * 1.7f);
                        strokePath(c, col, w);
                        strokePath(c, lighten(col, 0.7f), w * 0.4f);
                        break;
                    case RAINBOW: {
                        float[] p = st.p;
                        line.setStrokeWidth(w);
                        if (m == 1) { hsv[0] = st.color * 36; line.setColor(Color.HSVToColor(hsv)); c.drawPoint(p[0], p[1], line); }
                        for (int i = 1; i < m; i++) {
                            hsv[0] = (i * 9 + st.color * 36) % 360;
                            line.setColor(Color.HSVToColor(hsv));
                            c.drawLine(p[2 * i - 2], p[2 * i - 1], p[2 * i], p[2 * i + 1], line);
                        }
                        break;
                    }
                    default: {   // SPARKLE：细细的线 + 一路小星星
                        strokePath(c, withAlpha(col, 110), Math.max(3, w * 0.25f));
                        float[] p = st.p;
                        paint.setStyle(Paint.Style.FILL);
                        for (int i = 0; i < m; i += 2) {
                            int hsh = (i * 73 + 17) % 101;
                            float sz = w * (0.6f + hsh / 101f * 0.7f);
                            paint.setColor(hsh % 3 == 0 ? Color.rgb(255, 245, 157) : hsh % 3 == 1 ? lighten(col, 0.5f) : col);
                            c.save();
                            c.translate(p[2 * i], p[2 * i + 1]);
                            c.rotate(hsh * 3.6f);
                            c.scale(sz, sz);
                            c.drawPath(star, paint);
                            c.restore();
                        }
                    }
                }
                c.restore();
            }
        }

        private void strokePath(Canvas c, int col, float w) {
            line.setColor(col);
            line.setStrokeWidth(w);
            c.drawPath(path, line);
        }

        private void renderArt() {
            if (art == null) {
                art = Bitmap.createBitmap((int) AW, (int) AH, Bitmap.Config.ARGB_8888);
                artCanvas = new Canvas(art);
            }
            artCanvas.drawColor(0, PorterDuff.Mode.CLEAR);
            for (Stroke st : strokes) drawStroke(artCanvas, st, st.n);
        }

        private void renderThumb(int i) {
            if (thumbs[i] == null) thumbs[i] = Bitmap.createBitmap((int) (AW / 4), (int) (AH / 4), Bitmap.Config.ARGB_8888);
            Canvas tc = new Canvas(thumbs[i]);
            tc.drawColor(BGS[slotBg[i]]);
            tc.scale(0.25f, 0.25f);
            for (Stroke st : slots[i]) drawStroke(tc, st, st.n);
            thumbDirty[i] = false;
        }

        // ------------------------------------------------------------ 操作

        private void commit() {
            if (cur == null) return;
            strokes.add(cur);
            drawStroke(artCanvas, cur, cur.n);
            flash = cur; flashT = 0;
            cur = null;
            cleared = null;
            saveSlot();
        }

        private void undo() {
            if (cur != null) return;
            if (!strokes.isEmpty()) {
                Stroke st = strokes.remove(strokes.size() - 1);
                totalPoints -= st.n;
                renderArt();
                saveSlot();
                sound(Sfx.UNDO);
            } else if (cleared != null) {
                strokes.addAll(cleared);
                for (Stroke st : cleared) totalPoints += st.n;
                cleared = null;
                renderArt();
                saveSlot();
                sound(Sfx.UNDO);
            } else sound(Sfx.BUMP);
        }

        private void clearAll() {
            if (strokes.isEmpty()) { sound(Sfx.BUMP); return; }
            commit();
            cleared = new ArrayList<>(strokes);
            strokes.clear();
            totalPoints = 0;
            renderArt();
            saveSlot();
            clearT = 0;
            sound(Sfx.CLEAR);
        }

        private void startPlay() {
            commit();
            if (strokes.isEmpty()) { sound(Sfx.BUMP); return; }
            playing = true;
            playT = 0; playIdx = 0; playDone = 0; playTotal = 0;
            for (Stroke st : strokes) playTotal += st.n;
            playDur = Math.max(2.5f, Math.min(10f, playTotal / 110f));
            artCanvas.drawColor(0, PorterDuff.Mode.CLEAR);
            okHeld = penDown = false;
            sound(Sfx.PLAY);
        }

        private void stepPlay(float dt) {
            playT += dt;
            float pos = playTotal * easeInOutCubic(Math.min(1, playT / playDur));
            while (playIdx < strokes.size() && playDone + strokes.get(playIdx).n <= pos + 0.01f) {
                Stroke st = strokes.get(playIdx);
                drawStroke(artCanvas, st, st.n);
                playDone += st.n;
                playIdx++;
            }
            if (playIdx >= strokes.size()) {
                playing = false;
                flash = strokes.get(strokes.size() - 1); flashT = 0;
                sound(Sfx.DONE);
            }
        }

        private void stopPlay() {
            if (!playing) return;
            while (playIdx < strokes.size()) { Stroke st = strokes.get(playIdx++); drawStroke(artCanvas, st, st.n); }
            playing = false;
        }

        private void useTool(int t) {
            toolK[t] = 1.35f;
            int v = toolVal[t];
            switch (toolType[t]) {
                case T_MODE: if (mode != v) { guideFrom = mode; guideT = 0; } mode = v; prefs.edit().putInt("mode", v).apply(); sound(Sfx.PICK); break;
                case T_BRUSH: brush = v; prefs.edit().putInt("brush", v).apply(); sound(Sfx.PICK); break;
                case T_COLOR: color = v; prefs.edit().putInt("color", v).apply(); sound(Sfx.PICK); break;
                case T_SIZE: size = v; prefs.edit().putInt("size", v).apply(); sound(Sfx.PICK); break;
                case T_BG:
                    if (bg != v) { bgFrom = BGS[bg]; bgT = 0; bg = v; saveSlot(); }
                    sound(Sfx.PICK);
                    break;
                default:
                    if (v == A_UNDO) undo();
                    else if (v == A_CLEAR) clearAll();
                    else startPlay();
            }
        }

        private void openSlot(int i) {
            slot = i;
            strokes = slots[i];
            bg = slotBg[i];
            bgT = 1;
            totalPoints = 0;
            for (Stroke st : strokes) totalPoints += st.n;
            cleared = null; cur = null; flash = null; playing = false;
            renderArt();
            state = DRAW;
            enterT = 0;
            cx = AX + CX; cy = AY + CY; vx = vy = 0;
            prefs.edit().putInt("sel", i).apply();
            sound(Sfx.OPEN);
        }

        void onLeave() {
            hidden = true;
            if (state == DRAW || state == MENU) { commit(); stopPlay(); }
            left = right = up = down = okHeld = penDown = false; stickX = stickY = 0;
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        boolean analog() { return state == DRAW && !playing; }

        void stick(float x, float y) {
            stickX = Math.abs(x) > 0.15f ? x : 0;
            stickY = Math.abs(y) > 0.15f ? y : 0;
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        // ------------------------------------------------------------ 按键

        boolean back() {
            if (state == DRAW) {
                commit(); stopPlay();
                state = MENU; menuSel = 0; cardT = 0;
                left = right = up = down = okHeld = penDown = false; stickX = stickY = 0;
                sound(Sfx.CLICK);
                return false;
            }
            return true;   // 首页或菜单卡片上再按返回：退出
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            if (state == DRAW) {
                if (playing) {   // 播放时按任意键停下
                    if (repeat == 0 && (isOk(k) || (k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT))) { stopPlay(); sound(Sfx.CLICK); }
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: left = true; return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: right = true; return true;
                    case KeyEvent.KEYCODE_DPAD_UP: up = true; return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: down = true; return true;
                    case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_BUTTON_X:
                        if (repeat == 0) { color = (color + 1) % COLORS.length; prefs.edit().putInt("color", color).apply(); sound(Sfx.PICK); }
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_Y:
                        if (repeat == 0) undo();
                        return true;
                }
                if (isOk(k)) {
                    if (repeat > 0) return true;
                    okHeld = true;
                    pressT = 0;
                    if (inArt()) penDown = true;
                    else {
                        penDown = false;
                        int t = hitTool(cx, cy);
                        if (t >= 0) useTool(t); else sound(Sfx.BUMP);
                    }
                    return true;
                }
                return false;
            }
            if (repeat > 0 && !(k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT)) return true;
            if (state == GALLERY) {
                int r = sel / 4, c = sel % 4;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: c = Math.max(0, c - 1); break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: c = Math.min(3, c + 1); break;
                    case KeyEvent.KEYCODE_DPAD_UP: r = 0; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: r = 1; break;
                    default:
                        if (isOk(k)) { openSlot(sel); return true; }
                        return false;
                }
                int ns = r * 4 + c;
                if (ns != sel) { sel = ns; sound(Sfx.MOVE); }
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
                else if (menuSel == 1) { state = DRAW; startPlay(); }
                else { state = GALLERY; galleryT = 0; sel = slot; sound(Sfx.CLICK); }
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
            if (isOk(k)) { okHeld = false; penDown = false; return true; }
            return false;
        }

        private boolean inArt() { return cx >= AX && cx <= AX + AW && cy >= AY && cy <= AY + AH; }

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
            galleryT += dt; enterT = Math.min(1, enterT + dt / 0.45f); cardT += dt;
            flashT += dt; penT += dt; clearT += dt; pressT += dt; fullT += dt;
            guideT = Math.min(1, guideT + dt / 0.4f);
            bgT = Math.min(1, bgT + dt / 0.5f);
            for (int i = 0; i < SLOTS; i++) thumbK[i] += ((state == GALLERY && i == sel ? 1.08f : 1f) - thumbK[i]) * Math.min(1, dt * 12);
            if (state == GALLERY) {   // 缩略图一帧只画一张，不卡
                for (int i = 0; i < SLOTS; i++) if (thumbDirty[i]) { renderThumb(i); break; }
            }
            kid.update(dt);
            ui.fx.update(dt);
            for (int i = 0; i < 3; i++) menuFocus[i] = Ui.approach(menuFocus[i], i == menuSel ? 1 : 0, 14, dt);
            int hover = state == DRAW && !playing && !inArt() ? hitTool(cx, cy) : -1;
            for (int i = 0; i < toolN; i++) {
                boolean on = isActive(i);
                float target = i == hover ? 1.2f : (on ? 1.08f : 1f);
                toolK[i] += (target - toolK[i]) * Math.min(1, dt * 12);
            }
            if (state != DRAW) return;
            if (playing) { stepPlay(dt); return; }
            // 画笔：按住方向键越走越快，松开后滑一小段停下
            boolean moving = left || right || up || down;
            holdT = moving ? holdT + dt : 0;
            float sp = (baby ? 430 : 520) + Math.min(1, holdT / 0.9f) * (baby ? 330 : 560);
            if (penDown) sp *= 0.85f;
            float maxStick = baby ? 760 : 1050;
            float tx = ((right ? 1 : 0) - (left ? 1 : 0)) * sp + stickX * maxStick;
            float ty = ((down ? 1 : 0) - (up ? 1 : 0)) * sp + stickY * maxStick;
            vx += (tx - vx) * Math.min(1, dt * 8);
            vy += (ty - vy) * Math.min(1, dt * 8);
            cx = Math.max(20, Math.min(W - 20, cx + vx * dt));
            cy = Math.max(20, Math.min(H - 20, cy + vy * dt));
            // 落笔
            if (penDown && okHeld && inArt()) {
                float ax = cx - AX, ay = cy - AY;
                if (cur == null) {
                    if (totalPoints < MAX_POINTS) {
                        cur = new Stroke(mode, brush, color, size);
                        cur.add(ax, ay); totalPoints++;
                        penT = 0;
                        sound(Sfx.DRAW);
                    } else if (fullT > 2) { fullT = 0; sound(Sfx.BUMP); }
                } else {
                    float dx = ax - cur.p[2 * cur.n - 2], dy = ay - cur.p[2 * cur.n - 1];
                    if (dx * dx + dy * dy >= 25 && totalPoints < MAX_POINTS) { cur.add(ax, ay); totalPoints++; }
                }
            } else if (cur != null) commit();
        }

        private boolean isActive(int t) {
            int v = toolVal[t];
            switch (toolType[t]) {
                case T_MODE: return v == mode;
                case T_BRUSH: return v == brush;
                case T_COLOR: return v == color;
                case T_SIZE: return v == size;
                case T_BG: return v == bg;
                default: return false;
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }

        private static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgH != h) {
                bgShader = new LinearGradient(0, 0, w, h, new int[]{Color.rgb(237, 231, 246), Color.rgb(225, 245, 254), Color.rgb(252, 228, 236)},
                        null, Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(bgShader);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景上慢慢转的淡色小花
            for (int i = 0; i < 10; i++) {
                float px = (i * 337 % 1600) + (float) Math.sin(time * 0.3 + i) * 30;
                float py = (i * 211 % 900) + (float) Math.cos(time * 0.25 + i * 2) * 24;
                paint.setColor(withAlpha(COLORS[i], 26));
                c.save();
                c.translate(X(px), Y(py));
                c.rotate(time * 10 + i * 40);
                c.scale((30 + i % 3 * 14) * s, (30 + i % 3 * 14) * s);
                c.drawPath(star, paint);
                c.restore();
            }
            if (state == GALLERY) drawGallery(c);
            else {
                drawDraw(c);
                if (state == MENU) drawMenu(c, w, h);
            }
        }

        private void drawGallery(Canvas c) {
            float head = easeOutCubic(Math.min(1, galleryT / 0.5f));
            // 标题：转动的小万花筒 + 名字
            c.save();
            c.translate(X(118), Y(92 - 30 * (1 - head)));
            c.rotate(time * 30);
            for (int k = 0; k < 6; k++) {
                c.save(); c.rotate(60 * k);
                paint.setColor(withAlpha(COLORS[k * 1 + 2], (int) (255 * head)));
                c.translate(0, -24 * s);
                c.scale(18 * s, 18 * s);
                c.drawPath(star, paint);
                c.restore();
            }
            c.restore();
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(64 * s);
            text.setColor(withAlpha(Color.rgb(94, 53, 177), (int) (255 * head)));
            c.drawText("对称画画", X(170), Y(115 - 30 * (1 - head)), text);
            text.setTextAlign(Paint.Align.CENTER);
            // 右上角的小画家：选空画框时挥手，选到画好的画时开心
            kid.pose = slots[sel].isEmpty() ? Toon.WAVE : Toon.HAPPY;
            kid.face = -1;
            kid.alpha = head;
            kid.draw(c, X(1460), Y(182 - 30 * (1 - head)), 160 * s);
            kid.alpha = 1;
            float tw = 330, th = 226;
            for (int i = 0; i < SLOTS; i++) {
                float a = Math.max(0, Math.min(1, (galleryT - 0.06f * i) / 0.5f));
                if (a <= 0) continue;
                float e = easeOutBack(a);
                float l = 95 + (i % 4) * (tw + 40), t = 200 + (i / 4) * (th + 100) + (1 - e) * 100;
                boolean selected = i == sel;
                c.save();
                c.scale(thumbK[i], thumbK[i], X(l + tw / 2), Y(t + th / 2));
                if (selected) {
                    paint.setColor(Color.argb((int) (140 + 60 * Math.sin(time * 3)), 255, 179, 0));
                    rect.set(X(l - 12), Y(t - 12), X(l + tw + 12), Y(t + th + 12));
                    c.drawRoundRect(rect, 26 * s, 26 * s, paint);
                }
                paint.setColor(Color.argb(50, 0, 0, 0));
                rect.set(X(l + 6), Y(t + 10), X(l + tw + 6), Y(t + th + 10));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                paint.setColor(Toon.OUTLINE);   // 统一的深色描边
                rect.set(X(l) - 4 * s, Y(t) - 4 * s, X(l + tw) + 4 * s, Y(t + th) + 4 * s);
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                rect.set(X(l), Y(t), X(l + tw), Y(t + th));
                if (slots[i].isEmpty()) {
                    paint.setColor(Color.argb(200, 255, 255, 255));
                    c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                    paint.setColor(Color.argb(selected ? 220 : 120, 126, 87, 194));   // 大大的 +
                    float k = selected ? 1 + 0.06f * (float) Math.sin(time * 4) : 1;
                    rect.set(X(l + tw / 2 - 9 * k), Y(t + th / 2 - 46 * k), X(l + tw / 2 + 9 * k), Y(t + th / 2 + 46 * k));
                    c.drawRoundRect(rect, 9 * s, 9 * s, paint);
                    rect.set(X(l + tw / 2 - 46 * k), Y(t + th / 2 - 9 * k), X(l + tw / 2 + 46 * k), Y(t + th / 2 + 9 * k));
                    c.drawRoundRect(rect, 9 * s, 9 * s, paint);
                } else {
                    c.save();
                    c.clipRect(rect);
                    if (thumbs[i] != null && !thumbDirty[i]) c.drawBitmap(thumbs[i], null, rect, bmpPaint);
                    else { paint.setColor(BGS[slotBg[i]]); c.drawRect(rect, paint); }
                    c.restore();
                }
                c.restore();
            }
            ui.label(c, "◀ ▶ ▲ ▼ 选画框 · OK 开始画", W / 2, 860, 30, withAlpha(Color.rgb(94, 53, 177), (int) (220 * head)), withAlpha(Color.WHITE, (int) (200 * head)), Paint.Align.CENTER);
        }

        private void drawDraw(Canvas c) {
            float e = easeOutBack(enterT);
            float k = 0.88f + 0.12f * e;
            int bgCol = bgT < 1 ? mix(bgFrom, BGS[bg], easeOutCubic(bgT)) : BGS[bg];
            boolean dark = Color.red(bgCol) + Color.green(bgCol) + Color.blue(bgCol) < 380;
            c.save();
            c.scale(k, k, X(AX + CX), Y(AY + CY));
            paint.setColor(Color.argb(45, 0, 0, 0));
            rect.set(X(AX + 8), Y(AY + 12), X(AX + AW + 8), Y(AY + AH + 12));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            paint.setColor(bgCol);
            rect.set(X(AX), Y(AY), X(AX + AW), Y(AY + AH));
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            c.save();
            c.clipRect(rect);
            c.translate(X(AX), Y(AY));
            c.scale(s, s);
            // 对称参考线（换模式时淡入淡出）
            if (!playing) {
                if (guideT < 1) drawGuides(c, guideFrom, dark, 1 - easeOutCubic(guideT));
                drawGuides(c, mode, dark, easeOutCubic(guideT));
            }
            if (art != null) c.drawBitmap(art, 0, 0, bmpPaint);
            if (playing && playIdx < strokes.size()) {
                Stroke st = strokes.get(playIdx);
                float pos = playTotal * easeInOutCubic(Math.min(1, playT / playDur));
                drawStroke(c, st, (int) (pos - playDone) + 1);
            }
            if (cur != null) {
                // 正在画的这一笔：外面一圈呼吸的光
                buildPath(cur, cur.n);
                float w = sizes[cur.size];
                int col = cur.brush == RAINBOW ? Color.WHITE : COLORS[cur.color];
                float grow = easeOutBack(Math.min(1, penT / 0.35f));
                for (int kk = 0; kk < COPIES[cur.mode]; kk++) {
                    c.save();
                    applyCopy(c, cur.mode, kk);
                    strokePath(c, withAlpha(col, (int) (50 + 30 * Math.sin(time * 7))), w * (2.2f + 0.8f * grow));
                    c.restore();
                }
                drawStroke(c, cur, cur.n);
            }
            if (flash != null && flashT < 0.7f) {   // 刚画完的一笔亮一下再慢慢暗下去
                float t = easeOutCubic(flashT / 0.7f);
                buildPath(flash, flash.n);
                int col = flash.brush == RAINBOW ? Color.WHITE : lighten(COLORS[flash.color], 0.5f);
                for (int kk = 0; kk < COPIES[flash.mode]; kk++) {
                    c.save();
                    applyCopy(c, flash.mode, kk);
                    strokePath(c, withAlpha(col, (int) (130 * (1 - t))), sizes[flash.size] * (1.4f + 2f * t));
                    c.restore();
                }
            }
            if (clearT < 0.6f) {   // 清空：从中间扩散的一圈
                float t = easeOutCubic(clearT / 0.6f);
                line.setColor(withAlpha(dark ? Color.WHITE : Color.rgb(126, 87, 194), (int) (180 * (1 - t))));
                line.setStrokeWidth(40 * (1 - t) + 4);
                c.drawCircle(CX, CY, 30 + 760 * t, line);
            }
            c.restore();
            c.restore();

            // 右边工具栏从右边滑进来
            float slide = (1 - easeOutCubic(enterT)) * 420;
            c.save();
            c.translate(slide * s, 0);
            if (playing) {
                paint.setColor(Color.argb(120, 255, 255, 255));
                rect.set(X(1262), Y(40), X(1578), Y(860));
                c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            } else ui.panel(c, 1262, 40, 1578, 860, 28, Color.argb(235, 255, 255, 255));
            for (int i = 0; i < toolN; i++) drawTool(c, i);
            text.setTextSize(24 * s);
            text.setColor(Color.argb(170, 94, 53, 177));
            c.drawText("按住 OK 画画", X(1420), Y(800), text);
            c.drawText("返回 = 菜单", X(1420), Y(835), text);
            c.restore();

            if (baby) ui.pill(c, AX + 18, AY + 16, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            if (playing) {   // 播放中：画布上方一个跳动的 ▶
                float pk = 1 + 0.08f * (float) Math.sin(time * 6);
                c.save();
                c.translate(X(AX + AW - 60), Y(AY + 50));
                c.scale(26 * s * pk, 26 * s * pk);
                paint.setColor(Color.argb(200, 255, 213, 79));
                c.drawCircle(0, 0, 1.2f, paint);
                paint.setColor(Color.rgb(94, 53, 177));
                c.drawPath(tri, paint);
                c.restore();
            }
            if (state == DRAW && !playing) drawCursor(c, dark);
        }

        private void drawGuides(Canvas c, int m, boolean dark, float a) {
            if (a <= 0.01f) return;
            line.setColor(dark ? Color.argb((int) (40 * a), 255, 255, 255) : Color.argb((int) (40 * a), 94, 53, 177));
            line.setStrokeWidth(3);
            float len = 1000;
            if (m == 0) c.drawLine(CX, 0, CX, AH, line);
            else {
                int n = COPIES[m];
                for (int i = 0; i < n; i++) {
                    double ang = Math.PI * 2 * i / n - Math.PI / 2;
                    c.drawLine(CX, CY, CX + (float) Math.cos(ang) * len, CY + (float) Math.sin(ang) * len, line);
                }
                c.drawCircle(CX, CY, 8, line);
            }
        }

        private void drawTool(Canvas c, int i) {
            float x = toolX[i], y = toolY[i], r = toolR[i], k = toolK[i];
            boolean on = isActive(i);
            int purple = Color.rgb(94, 53, 177);
            c.save();
            c.translate(X(x), Y(y));
            c.scale(k * s, k * s);
            int type = toolType[i], v = toolVal[i];
            if (type == T_COLOR) {
                if (on) { paint.setColor(purple); c.drawCircle(0, 0, r + 8, paint); paint.setColor(Color.WHITE); c.drawCircle(0, 0, r + 4, paint); }
                paint.setColor(Color.argb(40, 0, 0, 0)); c.drawCircle(2, 4, r, paint);
                paint.setColor(COLORS[v]); c.drawCircle(0, 0, r, paint);
                if (v == 9) { line.setColor(Color.argb(60, 0, 0, 0)); line.setStrokeWidth(2); c.drawCircle(0, 0, r, line); }
                paint.setColor(Color.argb(90, 255, 255, 255)); c.drawCircle(-r * 0.3f, -r * 0.3f, r * 0.25f, paint);
            } else if (type == T_BG) {
                if (on) { paint.setColor(purple); rect.set(-r - 7, -r - 7, r + 7, r + 7); c.drawRoundRect(rect, 12, 12, paint); }
                paint.setColor(BGS[v]); rect.set(-r, -r, r, r); c.drawRoundRect(rect, 8, 8, paint);
                line.setColor(Color.argb(70, 0, 0, 0)); line.setStrokeWidth(2); c.drawRoundRect(rect, 8, 8, line);
            } else {
                paint.setColor(on ? purple : Color.argb(36, 94, 53, 177));
                c.drawCircle(0, 0, r, paint);
                int fg = on ? Color.WHITE : purple;
                if (type == T_MODE) {
                    line.setColor(fg); line.setStrokeWidth(3.5f);
                    paint.setColor(on ? COLORS[color] : fg);
                    if (v == 0) {
                        c.drawLine(0, -r * 0.7f, 0, r * 0.7f, line);
                        c.drawCircle(-r * 0.4f, -r * 0.1f, 6, paint); c.drawCircle(r * 0.4f, -r * 0.1f, 6, paint);
                        c.drawCircle(-r * 0.28f, r * 0.3f, 4, paint); c.drawCircle(r * 0.28f, r * 0.3f, 4, paint);
                    } else {
                        int n = COPIES[v];
                        for (int q = 0; q < n; q++) {
                            double a = Math.PI * 2 * q / n - Math.PI / 2 + time * 0.4 * (on ? 1 : 0);
                            float ex = (float) Math.cos(a) * r * 0.62f, ey = (float) Math.sin(a) * r * 0.62f;
                            c.drawLine(0, 0, ex, ey, line);
                            c.drawCircle(ex, ey, 4.5f, paint);
                        }
                    }
                } else if (type == T_BRUSH) {
                    int col = COLORS[color];
                    if (v == ROUND) { paint.setColor(col); c.drawCircle(0, 0, r * 0.42f, paint); }
                    else if (v == GLOW) {
                        float g = 0.5f + 0.5f * (float) Math.sin(time * 4);
                        paint.setColor(withAlpha(col, 60)); c.drawCircle(0, 0, r * (0.7f + 0.12f * g), paint);
                        paint.setColor(col); c.drawCircle(0, 0, r * 0.4f, paint);
                        paint.setColor(lighten(col, 0.7f)); c.drawCircle(0, 0, r * 0.18f, paint);
                    } else if (v == RAINBOW) {
                        line.setStrokeWidth(5);
                        for (int q = 0; q < 5; q++) {
                            hsv[0] = q * 60; line.setColor(Color.HSVToColor(hsv));
                            float rr = r * (0.7f - q * 0.11f);
                            rect.set(-rr, -rr + 8, rr, rr + 8);
                            c.drawArc(rect, 180, 180, false, line);
                        }
                    } else {
                        paint.setColor(Color.rgb(255, 213, 79));
                        c.save(); c.rotate(time * 40); c.scale(r * 0.55f, r * 0.55f); c.drawPath(star, paint); c.restore();
                        paint.setColor(col);
                        c.save(); c.translate(r * 0.45f, r * 0.4f); c.scale(r * 0.22f, r * 0.22f); c.drawPath(star, paint); c.restore();
                    }
                } else if (type == T_SIZE) {
                    paint.setColor(on ? Color.WHITE : COLORS[color] == Color.WHITE ? purple : COLORS[color]);
                    c.drawCircle(0, 0, Math.min(r * 0.8f, sizes[v] * 0.5f + 2), paint);
                } else {   // 撤销 / 清空 / 播放
                    if (v == A_UNDO) {
                        line.setColor(fg); line.setStrokeWidth(6);
                        rect.set(-r * 0.45f, -r * 0.4f, r * 0.45f, r * 0.5f);
                        c.drawArc(rect, 200, 250, false, line);
                        path.rewind();
                        path.moveTo(-r * 0.62f, -r * 0.18f); path.lineTo(-r * 0.42f, r * 0.12f); path.lineTo(-r * 0.15f, -r * 0.12f);
                        c.drawPath(path, line);
                    } else if (v == A_CLEAR) {
                        paint.setColor(fg);
                        rect.set(-r * 0.36f, -r * 0.25f, r * 0.36f, r * 0.5f); c.drawRoundRect(rect, 5, 5, paint);
                        rect.set(-r * 0.46f, -r * 0.42f, r * 0.46f, -r * 0.31f); c.drawRoundRect(rect, 3, 3, paint);
                        rect.set(-r * 0.14f, -r * 0.52f, r * 0.14f, -r * 0.38f); c.drawRoundRect(rect, 3, 3, paint);
                    } else {
                        paint.setColor(on || playing ? Color.WHITE : Color.rgb(67, 160, 71));
                        c.save(); c.translate(r * 0.06f, 0); c.scale(r * 0.42f, r * 0.42f); c.drawPath(tri, paint); c.restore();
                    }
                }
            }
            c.restore();
        }

        private void drawCursor(Canvas c, boolean dark) {
            float x = X(cx), y = Y(cy);
            boolean onArt = inArt();
            float w = sizes[size];
            float pk = 1;
            if (pressT < 0.3f) { float p = pressT / 0.3f; pk = 1 - (float) Math.sin(p * Math.PI) * 0.2f * (1 - p); }
            if (onArt && !penDown) {   // 对称的位置上画几个淡淡的小圈，提前看到线会出现在哪
                float ax = cx - AX, ay = cy - AY;
                line.setStrokeWidth(3 * s);
                line.setColor(dark ? Color.argb(90, 255, 255, 255) : Color.argb(90, 94, 53, 177));
                int n = COPIES[mode];
                for (int k = 1; k < n; k++) {
                    float gx, gy;
                    if (mode == 0) { gx = AW - ax; gy = ay; }
                    else {
                        double a = Math.PI * 2 * k / n, dx = ax - CX, dy = ay - CY;
                        gx = CX + (float) (dx * Math.cos(a) - dy * Math.sin(a));
                        gy = CY + (float) (dx * Math.sin(a) + dy * Math.cos(a));
                    }
                    c.drawCircle(X(AX + gx), Y(AY + gy), (w / 2 + 6) * s, line);
                }
            }
            int col = COLORS[color];
            // 笔尖：显示粗细和颜色
            line.setStrokeWidth(5 * s);
            line.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(x, y, (w / 2 + 8) * s * pk, line);
            line.setStrokeWidth(2.5f * s);
            line.setColor(Color.argb(210, 60, 50, 60));
            c.drawCircle(x, y, (w / 2 + 8) * s * pk, line);
            if (brush == RAINBOW) hsv[0] = (time * 120) % 360;
            paint.setColor(brush == RAINBOW ? Color.HSVToColor(hsv) : col);
            c.drawCircle(x, y, (w / 2) * s * pk, paint);
            // 画笔杆
            c.save();
            c.translate(x, y);
            c.scale(s * pk, s * pk);
            c.rotate(-40 + (penDown ? 8 : 0));
            float off = w / 2 + 14;
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(off + 4, -8, off + 124, 14); c.drawRoundRect(rect, 8, 8, paint);
            paint.setColor(col);                       // 笔毛
            path.rewind();
            path.moveTo(off, 0); path.quadTo(off + 10, -12, off + 30, -10); path.lineTo(off + 30, 10); path.quadTo(off + 10, 12, off, 0);
            c.drawPath(path, paint);
            paint.setColor(Color.rgb(176, 190, 197));   // 金属箍
            rect.set(off + 28, -11, off + 46, 11); c.drawRect(rect, paint);
            paint.setColor(Color.rgb(126, 87, 194));    // 笔杆
            rect.set(off + 44, -9, off + 120, 9); c.drawRoundRect(rect, 9, 9, paint);
            paint.setColor(Color.argb(80, 255, 255, 255));
            rect.set(off + 48, -7, off + 116, -3); c.drawRect(rect, paint);
            c.restore();
        }

        private void drawMenu(Canvas c, int w, int h) {
            ui.beginCard(c, cardT, 920, 540, 0xFF7E57C2);
            kid.pose = Toon.WAVE; kid.face = 1;
            kid.draw(c, X(540), Y(345), 130 * s);
            ui.title(c, "休息一下", 800, 312, 76, 0xFF5E35B1);
            String[] items = {"✏️ 继续画", "▶ 播放", "🖼 画册"};
            for (int i = 0; i < 3; i++) ui.button(c, 800 + (i - 1) * 280, 450, 250, 90, items[i], 0xFF7E57C2, menuFocus[i]);
            ui.hints(c, 568, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
            ui.center(c, "◀ ▶ 选择 · OK 确定 · 再按 返回 退出", 800, 645, 28, 0xFF8D7B83);
            ui.endCard(c);
        }
    }
}
