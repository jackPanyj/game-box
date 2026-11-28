package com.jack.tvface;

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
 * 做鬼脸：左边一列是脸的各个部位（脸型、肤色、眼睛、眉毛、鼻子、嘴巴、耳朵、头发、帽子、眼镜、胡子）和三个按钮（🎲 随机、📷 拍照、🖼 相册）。
 * ▲ ▼ 选部位，◀ ▶ 换样子（下面的转盘跟着滑），OK 也是换下一个；选到按钮上按 OK。手柄 X / 菜单键随机，Y 拍照。
 * 脸是活的：眼睛会眨、会跟着光标看，换东西时嘴巴会说话、发出搞笑的声音。拍下来的脸存进相册（最多 12 张），在相册里按 OK 可以拿出来接着改。
 * 宝宝模式：只留 6 个最好玩的部位，按钮更大。
 */
public class FaceActivity extends Activity {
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

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, EDIT = 1, PAUSE = 2, ALBUM = 3;
        // 部位
        private static final int SHAPE = 0, SKIN = 1, EYES = 2, BROWS = 3, NOSE = 4, MOUTH = 5, EARS = 6, HAIR = 7, HAT = 8, GLASSES = 9, BEARD = 10, PARTS = 11;
        private static final int ACT_RANDOM = 100, ACT_PHOTO = 101, ACT_ALBUM = 102;
        private static final int[] COUNT = {6, 8, 7, 6, 6, 7, 6, 8, 7, 6, 6};
        private static final String[] ICON = {"🙂", "🎨", "👀", "🤨", "👃", "👄", "👂", "💇", "🎩", "👓", "🧔"};
        private static final String[] NAME = {"脸型", "肤色", "眼睛", "眉毛", "鼻子", "嘴巴", "耳朵", "头发", "帽子", "眼镜", "胡子"};
        private static final int[] SOUND = {Sfx.BOING, Sfx.BLIP, Sfx.POP, Sfx.WOBBLE, Sfx.HONK, Sfx.KAZOO, Sfx.BOING, Sfx.SLIDE, Sfx.POP, Sfx.BLIP, Sfx.WOBBLE};
        private static final int[] FULL_LIST = {SHAPE, SKIN, EYES, BROWS, NOSE, MOUTH, EARS, HAIR, HAT, GLASSES, BEARD, ACT_RANDOM, ACT_PHOTO, ACT_ALBUM};
        private static final int[] BABY_LIST = {SKIN, EYES, NOSE, MOUTH, HAIR, HAT, ACT_RANDOM, ACT_PHOTO, ACT_ALBUM};
        private static final int ALBUM_MAX = 12;

        // 脸型：上半宽、下半宽、半高、是否方脸
        private static final float[][] SHAPES = {
                {190, 190, 190, 0}, {160, 160, 214, 0}, {226, 226, 170, 0}, {192, 192, 192, 1}, {150, 214, 200, 0}, {214, 152, 204, 0}};
        private static final int[] SKINS = {
                Color.rgb(255, 214, 173), Color.rgb(238, 186, 136), Color.rgb(196, 132, 74), Color.rgb(132, 84, 46),
                Color.rgb(139, 206, 128), Color.rgb(129, 202, 250), Color.rgb(206, 160, 226), Color.rgb(255, 232, 92)};
        private static final float[] HAIR_H = {0, 46, 64, 12, 12, 56, 12, 26};
        private static final int[] HAIR_COL = {0, Color.rgb(255, 202, 40), Color.rgb(109, 76, 65), Color.rgb(48, 40, 40),
                Color.rgb(255, 138, 64), Color.rgb(240, 98, 146), Color.rgb(126, 87, 194), Color.rgb(48, 40, 40)};

        static final class Bit { boolean on; float x, y, vx, vy, life, max, size, rot, vr; int color; String s; }

        private final Bit[] bits = new Bit[120];
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;
        private final boolean baby = KidCare.baby();
        private final int[] list = baby ? BABY_LIST : FULL_LIST;

        private int state = TITLE, row, albumSel;
        private final int[] face = new int[PARTS], spinTo = new int[PARTS];
        private final int[][] album = new int[ALBUM_MAX][];
        private int albumN;
        private float time, cardT, albumT, rowY, carX, carTarget;
        private final float[] partK = new float[PARTS], rowK;
        // 脸上的动画
        private float lookX, lookY, lookTX, lookTY, lookHold, blinkT = 9, nextBlink = 2, talkT, browT = 9, bounceT = 9, spinT = 9;
        private boolean spinSwapped;
        private float flashT, flyT = 9, albumPulse;
        private int[] flyFace;
        private Shader bg;
        private int bgH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("face", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            rowK = new float[list.length];
            for (int i = 0; i < rowK.length; i++) rowK[i] = 1;
            for (int i = 0; i < PARTS; i++) partK[i] = 1;
            if (!decode(prefs.getString("cur", ""), face)) {
                int[] def = {0, 0, 1, 1, 0, 0, 1, 3, 0, 0, 0};
                System.arraycopy(def, 0, face, 0, PARTS);
            }
            String al = prefs.getString("album", "");
            if (al.length() > 0) for (String one : al.split(";")) {
                int[] f = new int[PARTS];
                if (albumN < ALBUM_MAX && decode(one, f)) album[albumN++] = f;
            }
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            for (int i = 0; i < bits.length; i++) bits[i] = new Bit();
            syncCarousel();
            rowY = row;
            setFocusable(true);
        }

        private static boolean decode(String s, int[] out) {
            if (s == null || s.length() == 0) return false;
            String[] p = s.split("\\.");
            if (p.length != PARTS) return false;
            try {
                for (int i = 0; i < PARTS; i++) out[i] = Math.max(0, Math.min(COUNT[i] - 1, Integer.parseInt(p[i])));
            } catch (NumberFormatException e) {
                return false;
            }
            return true;
        }

        private static String encode(int[] f) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < PARTS; i++) { if (i > 0) b.append('.'); b.append(f[i]); }
            return b.toString();
        }

        private void saveCur() { prefs.edit().putString("cur", encode(face)).apply(); }

        private void saveAlbum() {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < albumN; i++) { if (i > 0) b.append(';'); b.append(encode(album[i])); }
            prefs.edit().putString("album", b.toString()).apply();
        }

        // ------------------------------------------------------------ 流程

        void onLeave() {
            hidden = true;
            if (state == EDIT || state == ALBUM) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
            saveCur();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void startEdit() {
            state = EDIT;
            sound(Sfx.START);
            talkT = 0.8f;
            if (musicOn && music != null) music.restart();
        }

        private int cur() { return list[row]; }

        private void syncCarousel() {
            int c = cur();
            if (c < PARTS) carX = carTarget = face[c];
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == ALBUM) { state = EDIT; sound(Sfx.CLICK); return false; }
            if (state == EDIT) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                saveCur();
                return false;
            }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            if (state == EDIT) return editKey(k, repeat);
            if (state == ALBUM) return albumKey(k, repeat);
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (cardT < 0.25f) return true;
                if (state == TITLE) startEdit();
                else if (state == PAUSE) {
                    state = EDIT; lastFrame = 0; sound(Sfx.CLICK);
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
                    if (state == PAUSE) { state = EDIT; if (musicOn && music != null) music.resume(); randomize(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == PAUSE) { if (musicOn && music != null) music.resume(); openAlbum(); }
                    return true;
            }
            return false;
        }

        private boolean editKey(int k, int repeat) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN: {
                    int nr = Math.max(0, Math.min(list.length - 1, row + (k == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1)));
                    if (nr != row) { row = nr; rowK[row] = 0.7f; syncCarousel(); sound(Sfx.MOVE); lookAtList(); }
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (cur() < PARTS && spinT > 1) change(k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                    return true;
                case KeyEvent.KEYCODE_BUTTON_X:
                case KeyEvent.KEYCODE_MENU:
                    if (repeat == 0) randomize();
                    return true;
                case KeyEvent.KEYCODE_BUTTON_Y:
                    if (repeat == 0) photo();
                    return true;
            }
            if (isOk(k)) {
                if (repeat > 0) return true;
                int c = cur();
                if (c < PARTS) { if (spinT > 1) change(1); }
                else if (c == ACT_RANDOM) randomize();
                else if (c == ACT_PHOTO) photo();
                else openAlbum();
                return true;
            }
            return false;
        }

        private boolean albumKey(int k, int repeat) {
            if (isOk(k)) {
                if (repeat > 0) return true;
                if (albumSel < albumN) {
                    System.arraycopy(album[albumSel], 0, face, 0, PARTS);
                    for (int i = 0; i < PARTS; i++) partK[i] = 0.6f;
                    bounceT = 0; talkT = 0.8f;
                    state = EDIT; syncCarousel(); saveCur();
                    sound(Sfx.BOING);
                }
                return true;
            }
            int n = Math.max(1, albumN), r = albumSel / 4, c = albumSel % 4, ns = albumSel;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: if (c > 0) ns--; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: if (c < 3 && albumSel + 1 < n) ns++; break;
                case KeyEvent.KEYCODE_DPAD_UP: if (r > 0) ns -= 4; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: if (albumSel + 4 < n) ns += 4; break;
                default: return false;
            }
            if (ns != albumSel) { albumSel = ns; sound(Sfx.MOVE); }
            return true;
        }

        private void change(int dir) {
            int c = cur();
            carTarget += dir;
            int n = COUNT[c];
            face[c] = ((Math.round(carTarget) % n) + n) % n;
            partK[c] = 0.55f;
            bounceT = 0;
            talkT = 0.6f;
            if (c == BROWS) browT = 0;
            sound(SOUND[c]);
            lookTX = 0; lookTY = 1; lookHold = 1.2f;   // 看向下面的转盘
            puff(c);
            saveCur();
        }

        private void randomize() {
            if (spinT < 1) return;
            for (int i = 0; i < PARTS; i++) spinTo[i] = random.nextInt(COUNT[i]);
            if (baby) {   // 宝宝模式里没出现的部位保持简单
                spinTo[SHAPE] = 0; spinTo[BROWS] = 1; spinTo[EARS] = 1; spinTo[GLASSES] = random.nextInt(3) == 0 ? 1 + random.nextInt(4) : 0;
                spinTo[BEARD] = 0;
            }
            spinT = 0; spinSwapped = false;
            sound(Sfx.SPIN);
        }

        private void photo() {
            if (flyT < 0.7f) return;
            if (albumN >= ALBUM_MAX) {   // 满了：最早的那张让位
                System.arraycopy(album, 1, album, 0, ALBUM_MAX - 1);
                albumN = ALBUM_MAX - 1;
            }
            album[albumN++] = face.clone();
            flyFace = face.clone();
            saveAlbum();
            flashT = 1; flyT = 0;
            talkT = 0.5f;
            sound(Sfx.SNAP);
        }

        private void openAlbum() {
            state = ALBUM; albumT = 0;
            albumSel = Math.max(0, albumN - 1);
            sound(Sfx.CLICK);
        }

        private void lookAtList() {
            float ly = listY(row);
            lookTX = -1; lookTY = Math.max(-1, Math.min(1, (ly - 400) / 300f)); lookHold = 1.2f;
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
            albumT = Math.min(1, albumT + dt / 0.4f);
            rowY += (row - rowY) * Math.min(1, dt * 14);
            carX += (carTarget - carX) * Math.min(1, dt * 12);
            for (int i = 0; i < rowK.length; i++) rowK[i] += (1 - rowK[i]) * Math.min(1, dt * 10);
            for (int i = 0; i < PARTS; i++) partK[i] = Math.min(1, partK[i] + dt / 0.35f);
            blinkT += dt; browT += dt; bounceT += dt; flyT += dt;
            talkT = Math.max(0, talkT - dt);
            flashT = Math.max(0, flashT - dt * 2.5f);
            albumPulse = Math.max(0, albumPulse - dt * 3);
            if (flyT >= 0.7f && flyT - dt < 0.7f) albumPulse = 1;
            nextBlink -= dt;
            if (nextBlink <= 0) { blinkT = 0; nextBlink = 2 + random.nextFloat() * 3.5f; if (random.nextInt(4) == 0) nextBlink = 0.3f; }
            // 视线：先看光标，过一会儿自己随便瞄
            lookHold -= dt;
            if (lookHold <= 0) {
                lookHold = 1.5f + random.nextFloat() * 2;
                lookTX = (random.nextFloat() - 0.5f) * 1.4f; lookTY = (random.nextFloat() - 0.5f) * 1.0f;
                if (random.nextInt(3) == 0) { lookTX = 0; lookTY = 0; }
            }
            lookX += (lookTX - lookX) * Math.min(1, dt * 7);
            lookY += (lookTY - lookY) * Math.min(1, dt * 7);
            // 随机：转两圈，转到一半时换上新的脸
            if (spinT < 1) {
                spinT += dt / 1.0f;
                if (!spinSwapped && spinT >= 0.5f) {
                    spinSwapped = true;
                    System.arraycopy(spinTo, 0, face, 0, PARTS);
                    for (int i = 0; i < PARTS; i++) partK[i] = 0.5f;
                    syncCarousel(); saveCur();
                    sound(Sfx.BOING);
                }
                if (spinT >= 1) { spinT = 9; bounceT = 0; talkT = 0.7f; sound(Sfx.KAZOO); confetti(760, 420); }
            }
            for (Bit b : bits) {
                if (!b.on) continue;
                b.life -= dt;
                if (b.life <= 0) { b.on = false; continue; }
                b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 500 * dt; b.rot += b.vr * dt;
            }
        }

        private Bit bit() {
            for (Bit b : bits) if (!b.on) { b.on = true; return b; }
            return null;
        }

        private void puff(int part) {
            float[] py = {0, 0, -30, -90, 25, 100, 0, -200, -260, -30, 70};
            for (int i = 0; i < 8; i++) {
                Bit b = bit();
                if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 200 + random.nextFloat() * 200;
                b.x = 760 + (float) Math.cos(a) * 60; b.y = 430 + py[part] + (float) Math.sin(a) * 40;
                b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
                b.max = b.life = 0.6f + random.nextFloat() * 0.3f; b.size = 30; b.rot = 0; b.vr = 200;
                b.s = i % 2 == 0 ? "✦" : "★"; b.color = i % 3 == 0 ? Color.rgb(255, 241, 118) : Color.WHITE;
            }
        }

        private void confetti(float x, float y) {
            String[] ss = {"★", "♥", "✦", "●"};
            int[] cs = {Color.rgb(255, 213, 79), Color.rgb(240, 98, 146), Color.rgb(129, 212, 250), Color.rgb(174, 213, 129)};
            for (int i = 0; i < 26; i++) {
                Bit b = bit();
                if (b == null) return;
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 300 + random.nextFloat() * 350;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 250;
                b.max = b.life = 0.9f + random.nextFloat() * 0.5f; b.size = 28 + random.nextFloat() * 14;
                b.rot = random.nextFloat() * 360; b.vr = (random.nextFloat() - 0.5f) * 600;
                b.s = ss[i % 4]; b.color = cs[i % 4];
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float clamp01(float t) { return Math.max(0, Math.min(1, t)); }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        private float listY(float r) {
            float step = baby ? 84 : 58, top = baby ? 110 : 82;
            return top + r * step;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (bgH != h) {
                bg = new LinearGradient(0, 0, 0, h, Color.rgb(255, 236, 179), Color.rgb(255, 204, 128), Shader.TileMode.CLAMP);
                bgH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变
            paint.setShader(bg);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 背景里飘着的圆点
            for (int i = 0; i < 16; i++) {
                float bx = (i * 331 + time * (8 + i % 4 * 4)) % 1700 - 50, by = 80 + (i * 197) % 760;
                paint.setColor(Color.argb(40, 255, 255, 255));
                c.drawCircle(X(bx), Y(by), (20 + i % 5 * 9) * s, paint);
            }
            // 舞台圆台
            paint.setColor(Color.argb(50, 191, 54, 12));
            rect.set(X(500), Y(660), X(1020), Y(730));
            c.drawOval(rect, paint);

            drawLiveFace(c);
            if (state != TITLE) {
                drawList(c);
                drawCarousel(c);
                drawHud(c);
            }
            drawBits(c);
            if (flyT < 0.7f && flyFace != null) drawFly(c);
            if (flashT > 0) {
                paint.setColor(Color.argb((int) (230 * easeInCubic(flashT)), 255, 255, 255));
                c.drawRect(0, 0, w, h, paint);
            }
            if (state == ALBUM) drawAlbum(c, w, h);
            if ((state == TITLE || state == PAUSE) && cardT > 0) drawCard(c, w, h);
        }

        private void drawLiveFace(Canvas c) {
            float bt = bounceT < 0.45f ? bounceT / 0.45f : 1;
            float sq = bt < 1 ? (float) Math.sin(bt * Math.PI * 2.5f) * (1 - bt) * 0.1f : 0;   // 挤压回弹
            float breathe = (float) Math.sin(time * 2.2f) * 0.012f;
            float rot = 0, k = 1;
            if (spinT < 1) {
                float e = easeInOutCubic(spinT);
                rot = 720 * e;
                k = 1 - 0.25f * (float) Math.sin(spinT * Math.PI);
            }
            float tilt = (float) Math.sin(time * 1.3f) * 2.5f;
            c.save();
            c.translate(X(760), Y(430));
            c.rotate(rot + tilt);
            c.scale(s * k * (1 + sq - breathe), s * k * (1 - sq + breathe));
            drawFace(c, face, true);
            c.restore();
        }

        /** 画一张脸，原点在脸的中心，单位约等于虚拟画布像素。 */
        private void drawFace(Canvas c, int[] f, boolean live) {
            float[] sh = SHAPES[f[SHAPE]];
            float tr = sh[0], br = sh[1], ry = sh[2], side = (tr + br) / 2;
            int skin = SKINS[f[SKIN]], dark = shade(skin, 0.78f);
            float open = 1;
            if (live && blinkT < 0.2f) open = 1 - (float) Math.sin(blinkT / 0.2f * Math.PI);   // 眨眼：闭上再睁开
            float lx = live ? lookX : 0, ly = live ? lookY : 0;
            float talk = live && talkT > 0 ? Math.abs((float) Math.sin(talkT * 22)) * Math.min(1, talkT * 4) : 0;

            hairBack(c, f[HAIR], tr, ry, side);
            ears(c, f[EARS], side, ry, skin, dark, live ? pk(f, EARS, live) : 1);
            // 头
            headPath(sh);
            paint.setColor(skin);
            c.drawPath(path, paint);
            stroke.setColor(dark); stroke.setStrokeWidth(6);
            c.drawPath(path, stroke);
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(-tr * 0.65f, -ry * 0.85f, -tr * 0.15f, -ry * 0.45f);
            c.drawOval(rect, paint);
            // 腮红
            paint.setColor(Color.argb(80, 255, 82, 82));
            c.drawCircle(-side * 0.55f, 62, 24, paint);
            c.drawCircle(side * 0.55f, 62, 24, paint);

            if (f[BEARD] == 3) beard(c, side, ry, pk(f, BEARD, live));
            scaled(c, pk(f, EYES, live), 0, -30);
            eyes(c, f[EYES], open, lx, ly, skin);
            c.restore();
            float browLift = live && browT < 0.6f ? -16 * (float) Math.sin(browT / 0.6f * Math.PI) : 0;
            browLift -= talk * 5;
            scaled(c, pk(f, BROWS, live), 0, -90);
            brows(c, f[BROWS], browLift);
            c.restore();
            scaled(c, pk(f, MOUTH, live), 0, 100);
            mouth(c, f[MOUTH], talk);
            c.restore();
            if (f[BEARD] != 3) { scaled(c, pk(f, BEARD, live), 0, 64); mustache(c, f[BEARD]); c.restore(); }
            scaled(c, pk(f, NOSE, live), 0, 25);
            nose(c, f[NOSE], skin);
            c.restore();
            scaled(c, pk(f, HAIR, live), 0, -ry);
            hairFront(c, f[HAIR], tr, ry, side);
            c.restore();
            scaled(c, pk(f, GLASSES, live), 0, -30);
            glasses(c, f[GLASSES]);
            c.restore();
            float hatY = -ry - HAIR_H[f[HAIR]];
            scaled(c, pk(f, HAT, live), 0, hatY);
            hat(c, f[HAT], hatY, tr);
            c.restore();
        }

        private float pk(int[] f, int part, boolean live) { return live ? 0.6f + 0.4f * easeOutBack(partK[part]) : 1; }

        /** 把原点移到部位的锚点 (px,py)，并以它为中心缩放（部位换新时的弹出动画）。记得配对 restore。 */
        private void scaled(Canvas c, float k, float px, float py) {
            c.save();
            c.translate(px, py);
            if (k != 1) c.scale(k, k);
        }

        private void headPath(float[] sh) {
            float tr = sh[0], br = sh[1], ry = sh[2];
            path.reset();
            if (sh[3] > 0) { rect.set(-tr, -ry, tr, ry); path.addRoundRect(rect, 80, 80, Path.Direction.CW); return; }
            float m = (tr + br) / 2, k = 0.56f;
            path.moveTo(0, -ry);
            path.cubicTo(k * tr, -ry, tr, -0.45f * ry, m, 0);
            path.cubicTo(br, 0.45f * ry, k * br, ry, 0, ry);
            path.cubicTo(-k * br, ry, -br, 0.45f * ry, -m, 0);
            path.cubicTo(-tr, -0.45f * ry, -k * tr, -ry, 0, -ry);
            path.close();
        }

        private static int shade(int c, float f) {
            return Color.rgb((int) (Color.red(c) * f), (int) (Color.green(c) * f), (int) (Color.blue(c) * f));
        }

        private void ears(Canvas c, int e, float side, float ry, int skin, int dark, float k) {
            if (e == 0) return;
            float wig = (float) Math.sin(time * 3) * 3;
            for (int sd = -1; sd <= 1; sd += 2) {
                c.save();
                switch (e) {
                    case 1:
                        c.scale(k, k, sd * side, 0);
                        paint.setColor(skin); c.drawCircle(sd * side, 0, 40, paint);
                        paint.setColor(dark); c.drawCircle(sd * (side + 4), 0, 20, paint);
                        break;
                    case 2:   // 尖耳朵
                        c.rotate(sd * wig, sd * side, 0);
                        paint.setColor(skin);
                        path.reset();
                        path.moveTo(sd * (side - 20), -30); path.lineTo(sd * (side + 85), -80); path.lineTo(sd * (side - 10), 30); path.close();
                        c.drawPath(path, paint);
                        paint.setColor(dark);
                        path.reset();
                        path.moveTo(sd * side, -20); path.lineTo(sd * (side + 60), -62); path.lineTo(sd * side, 16); path.close();
                        c.drawPath(path, paint);
                        break;
                    case 3:   // 大猴子耳朵
                        paint.setColor(skin); c.drawCircle(sd * (side + 12), 0, 58, paint);
                        paint.setColor(Color.rgb(255, 205, 210)); c.drawCircle(sd * (side + 16), 0, 34, paint);
                        break;
                    case 4:   // 兔子耳朵
                        c.rotate(sd * (12 + wig * 2), sd * 70, -ry + 20);
                        paint.setColor(skin);
                        rect.set(sd * 70 - 36, -ry - 190, sd * 70 + 36, -ry + 40); c.drawOval(rect, paint);
                        paint.setColor(Color.rgb(255, 205, 210));
                        rect.set(sd * 70 - 18, -ry - 160, sd * 70 + 18, -ry + 10); c.drawOval(rect, paint);
                        break;
                    default:   // 小熊耳朵
                        paint.setColor(skin); c.drawCircle(sd * side * 0.7f, -ry * 0.82f, 46, paint);
                        paint.setColor(dark); c.drawCircle(sd * side * 0.7f, -ry * 0.82f, 24, paint);
                        break;
                }
                c.restore();
            }
        }

        private void eyes(Canvas c, int e, float open, float lx, float ly, int skin) {
            if (e == 6) { eye(c, 0, -10, 64, open, lx, ly, 6); return; }
            for (int sd = -1; sd <= 1; sd += 2) eye(c, sd * 70, 0, e == 2 ? 44 : 30, open, lx, ly, e);
            if (e == 3) {   // 困困眼：上眼皮
                paint.setColor(skin);
                for (int sd = -1; sd <= 1; sd += 2) { rect.set(sd * 70 - 34, -34, sd * 70 + 34, 2); c.drawRect(rect, paint); }
                stroke.setColor(Color.rgb(62, 39, 35)); stroke.setStrokeWidth(5);
                for (int sd = -1; sd <= 1; sd += 2) c.drawLine(sd * 70 - 30, 2, sd * 70 + 30, 2, stroke);
            }
        }

        private void eye(Canvas c, float x, float y, float r, float open, float lx, float ly, int kind) {
            if (open < 0.15f) {   // 闭眼：一道弯弯的线
                stroke.setColor(Color.rgb(62, 39, 35)); stroke.setStrokeWidth(6);
                rect.set(x - r * 0.8f, y - r * 0.4f, x + r * 0.8f, y + r * 0.4f);
                c.drawArc(rect, 20, 140, false, stroke);
                return;
            }
            c.save();
            c.scale(1, open, x, y);
            if (kind == 0) {   // 小黑豆
                paint.setColor(Color.rgb(40, 30, 30));
                rect.set(x - 13 + lx * 5, y - 17 + ly * 4, x + 13 + lx * 5, y + 17 + ly * 4); c.drawOval(rect, paint);
                paint.setColor(Color.WHITE); c.drawCircle(x - 4 + lx * 5, y - 6 + ly * 4, 4.5f, paint);
                c.restore();
                return;
            }
            paint.setColor(kind == 5 ? Color.rgb(174, 213, 129) : Color.WHITE);
            c.drawCircle(x, y, r, paint);
            stroke.setColor(Color.argb(90, 0, 0, 0)); stroke.setStrokeWidth(3);
            c.drawCircle(x, y, r, stroke);
            float m = r * 0.42f, px = x + lx * m, py = y + ly * m * 0.8f;
            switch (kind) {
                case 2:   // 大眼珠：小黑眼仁晃来晃去，有点往下坠
                    paint.setColor(Color.rgb(25, 25, 25));
                    c.drawCircle(x + lx * r * 0.5f + (float) Math.sin(time * 5) * 2, y + ly * r * 0.4f + 8, r * 0.36f, paint);
                    break;
                case 4:   // 星星眼
                    paint.setColor(Color.rgb(255, 179, 0));
                    star(c, px, py, r * 0.62f, r * 0.27f);
                    paint.setColor(Color.WHITE); c.drawCircle(px - 4, py - 6, 4, paint);
                    break;
                case 5:   // 猫眼：竖着的瞳孔
                    paint.setColor(Color.rgb(30, 30, 30));
                    rect.set(px - 6, py - r * 0.8f, px + 6, py + r * 0.8f); c.drawOval(rect, paint);
                    paint.setColor(Color.WHITE); c.drawCircle(px + 8, py - 10, 4, paint);
                    break;
                default: {
                    int iris = kind == 6 ? Color.rgb(66, 165, 245) : Color.rgb(121, 85, 72);
                    paint.setColor(iris); c.drawCircle(px, py, r * 0.55f, paint);
                    paint.setColor(Color.rgb(25, 25, 25)); c.drawCircle(px, py, r * 0.3f, paint);
                    paint.setColor(Color.WHITE); c.drawCircle(px + r * 0.18f, py - r * 0.2f, r * 0.13f, paint);
                }
            }
            c.restore();
        }

        private void brows(Canvas c, int b, float lift) {
            if (b == 0) return;
            stroke.setColor(Color.rgb(78, 52, 46));
            c.save();
            c.translate(0, lift);
            for (int sd = -1; sd <= 1; sd += 2) {
                switch (b) {
                    case 1:
                        stroke.setStrokeWidth(11);
                        rect.set(sd * 70 - 32, -12, sd * 70 + 32, 22); c.drawArc(rect, 200, 140, false, stroke); break;
                    case 2:   // 生气
                        stroke.setStrokeWidth(13); c.drawLine(sd * 105, -14, sd * 40, 10, stroke); break;
                    case 3:   // 担心
                        stroke.setStrokeWidth(11); c.drawLine(sd * 105, 6, sd * 42, -16, stroke); break;
                    case 5:   // 细细高挑
                        stroke.setStrokeWidth(5);
                        rect.set(sd * 70 - 30, -30, sd * 70 + 30, 0); c.drawArc(rect, 200, 140, false, stroke); break;
                }
            }
            if (b == 4) {   // 一字粗眉
                stroke.setStrokeWidth(20);
                path.reset();
                path.moveTo(-112, 4); path.quadTo(-56, -22, 0, 0); path.quadTo(56, -22, 112, 4);
                c.drawPath(path, stroke);
            }
            c.restore();
        }

        private void nose(Canvas c, int n, int skin) {
            switch (n) {
                case 0:
                    paint.setColor(shade(skin, 0.82f)); rect.set(-14, -2, 14, 18); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255)); c.drawCircle(-4, 3, 4, paint);
                    break;
                case 1:   // 小丑红鼻子
                    paint.setColor(Color.rgb(229, 57, 53)); c.drawCircle(0, 6, 30, paint);
                    paint.setColor(Color.argb(170, 255, 255, 255)); c.drawCircle(-10, -4, 9, paint);
                    break;
                case 2:   // 胡萝卜
                    paint.setColor(Color.rgb(255, 138, 50));
                    path.reset(); path.moveTo(-8, -10); path.lineTo(110, 18); path.lineTo(-8, 34); path.close();
                    c.drawPath(path, paint);
                    stroke.setColor(Color.rgb(230, 100, 20)); stroke.setStrokeWidth(3);
                    c.drawLine(24, -2, 30, 16, stroke); c.drawLine(52, 6, 58, 22, stroke);
                    break;
                case 3:   // 小猪鼻
                    paint.setColor(Color.rgb(248, 160, 180)); rect.set(-34, -12, 34, 32); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(173, 80, 100));
                    rect.set(-18, 0, -6, 20); c.drawOval(rect, paint);
                    rect.set(6, 0, 18, 20); c.drawOval(rect, paint);
                    break;
                case 4:
                    paint.setColor(shade(skin, 0.8f));
                    path.reset(); path.moveTo(0, -30); path.lineTo(20, 26); path.lineTo(-20, 26); path.close();
                    c.drawPath(path, paint);
                    break;
                default:   // 土豆大鼻子
                    paint.setColor(shade(skin, 0.85f));
                    c.drawCircle(0, 8, 34, paint); c.drawCircle(-24, 22, 20, paint); c.drawCircle(24, 22, 20, paint);
                    paint.setColor(Color.argb(80, 0, 0, 0)); c.drawCircle(-12, 26, 5, paint); c.drawCircle(12, 26, 5, paint);
                    break;
            }
        }

        private void mouth(Canvas c, int m, float talk) {
            int lip = Color.rgb(140, 30, 40);
            switch (m) {
                case 0: case 3: {   // 微笑 / 吐舌头
                    float hgt = 12 + 34 * talk + (m == 3 ? 10 : 0);
                    paint.setColor(lip);
                    path.reset(); path.moveTo(-58, -6); path.quadTo(0, 6, 58, -6); path.quadTo(0, hgt * 2, -58, -6); path.close();
                    c.drawPath(path, paint);
                    if (m == 3) {
                        c.save();
                        c.rotate((float) Math.sin(time * 6) * 10, 0, 10);
                        paint.setColor(Color.rgb(244, 114, 150));
                        rect.set(-24, 0, 24, 62 + talk * 10); c.drawRoundRect(rect, 24, 24, paint);
                        stroke.setColor(Color.rgb(216, 67, 109)); stroke.setStrokeWidth(3);
                        c.drawLine(0, 16, 0, 44, stroke);
                        c.restore();
                    }
                    break;
                }
                case 1: {   // 大笑露牙
                    float hgt = 46 + 18 * talk;
                    paint.setColor(lip);
                    path.reset(); path.moveTo(-76, -12); path.lineTo(76, -12); path.quadTo(70, hgt, 0, hgt); path.quadTo(-70, hgt, -76, -12); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.WHITE);
                    rect.set(-66, -12, 66, 6); c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(244, 114, 150));
                    rect.set(-30, hgt - 22, 30, hgt - 2); c.drawOval(rect, paint);
                    break;
                }
                case 2:   // 哦！
                    paint.setColor(lip);
                    rect.set(-22 - 6 * talk, -26 - 14 * talk, 22 + 6 * talk, 26 + 14 * talk); c.drawOval(rect, paint);
                    break;
                case 4: {   // 波浪嘴
                    stroke.setColor(lip); stroke.setStrokeWidth(8);
                    path.reset();
                    float amp = 9 + 10 * talk;
                    for (int i = 0; i <= 12; i++) {
                        float x = -66 + i * 11, y = (float) Math.sin(i * 1.3f + time * 6) * amp;
                        if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                    }
                    c.drawPath(path, stroke);
                    break;
                }
                case 5: {   // 大门牙
                    paint.setColor(lip);
                    rect.set(-46, -10, 46, 12 + 26 * talk); c.drawRoundRect(rect, 16, 16, paint);
                    paint.setColor(Color.WHITE);
                    rect.set(-17, -10, -1, 22); c.drawRoundRect(rect, 4, 4, paint);
                    rect.set(1, -10, 17, 22); c.drawRoundRect(rect, 4, 4, paint);
                    break;
                }
                default: {   // 嘟嘟嘴
                    float k = 1 + 0.25f * talk;
                    paint.setColor(Color.rgb(236, 64, 122));
                    c.drawCircle(-12 * k, -4, 14 * k, paint); c.drawCircle(12 * k, -4, 14 * k, paint);
                    path.reset(); path.moveTo(-25 * k, 0); path.lineTo(25 * k, 0); path.lineTo(0, 26 * k); path.close();
                    c.drawPath(path, paint);
                }
            }
        }

        private void mustache(Canvas c, int b) {
            int col = Color.rgb(78, 52, 46);
            paint.setColor(col);
            switch (b) {
                case 1: {   // 卷卷八字胡
                    for (int sd = -1; sd <= 1; sd += 2) {
                        path.reset();
                        path.moveTo(0, -6);
                        path.cubicTo(sd * 30, -22, sd * 70, -10, sd * 82, -34);
                        path.cubicTo(sd * 96, -10, sd * 60, 16, 0, 8);
                        path.close();
                        c.drawPath(path, paint);
                    }
                    break;
                }
                case 2:   // 刷子胡
                    rect.set(-64, -18, 64, 18); c.drawRoundRect(rect, 18, 18, paint);
                    stroke.setColor(shade(col, 0.7f)); stroke.setStrokeWidth(3);
                    for (int i = -5; i <= 5; i++) c.drawLine(i * 11, 4, i * 11 + 2, 18, stroke);
                    break;
                case 4:   // 小方胡
                    rect.set(-18, -10, 18, 8); c.drawRect(rect, paint);
                    break;
                case 5:   // 小山羊胡（在下巴上）
                    path.reset(); path.moveTo(-26, 78); path.lineTo(26, 78); path.lineTo(0, 128); path.close();
                    c.drawPath(path, paint);
                    break;
            }
        }

        private void beard(Canvas c, float side, float ry, float k) {
            c.save();
            c.scale(k, k, 0, ry * 0.5f);
            paint.setColor(Color.rgb(93, 64, 55));
            path.reset();
            path.moveTo(-side * 0.95f, 0);
            path.cubicTo(-side * 0.9f, ry * 1.25f, side * 0.9f, ry * 1.25f, side * 0.95f, 0);
            path.lineTo(side * 0.6f, 20);
            path.quadTo(0, 30, -side * 0.6f, 20);
            path.close();
            c.drawPath(path, paint);
            // 嘴巴周围留出空
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(-62, 76, 62, 140); c.drawOval(rect, paint);
            c.restore();
            c.save();
            c.translate(0, 64);
            mustache(c, 2);
            c.restore();
        }

        private void hairBack(Canvas c, int hair, float tr, float ry, float side) {
            int col = HAIR_COL[hair];
            if (hair == 6) {   // 长发：脸后面
                paint.setColor(col);
                rect.set(-side - 36, -ry - 14, side + 36, ry * 0.95f); c.drawRoundRect(rect, side, side, paint);
            } else if (hair == 4) {   // 两个小辫子
                paint.setColor(col);
                for (int sd = -1; sd <= 1; sd += 2) {
                    float sw = (float) Math.sin(time * 3 + sd) * 6;
                    c.drawCircle(sd * (side + 30), -ry * 0.25f + sw * 0.3f, 40, paint);
                    c.drawCircle(sd * (side + 52) + sw, ry * 0.15f, 34, paint);
                    c.drawCircle(sd * (side + 62) + sw * 1.5f, ry * 0.5f, 28, paint);
                    paint.setColor(Color.rgb(66, 165, 245));
                    c.drawCircle(sd * (side + 30), -ry * 0.25f, 12, paint);
                    paint.setColor(col);
                }
            }
        }

        /** 头发前面的部分，坐标原点在头顶。 */
        private void hairFront(Canvas c, int hair, float tr, float ry, float side) {
            if (hair == 0) {   // 光头：亮一下
                paint.setColor(Color.argb(90, 255, 255, 255));
                rect.set(-50, 20, 10, 46); c.drawOval(rect, paint);
                return;
            }
            int col = HAIR_COL[hair];
            paint.setColor(col);
            switch (hair) {
                case 1: {   // 刺刺头
                    path.reset();
                    path.moveTo(-tr - 6, ry * 0.7f);
                    int n = 7;
                    for (int i = 0; i <= n; i++) {
                        double a = Math.PI + Math.PI * i / n;
                        float bx = (float) Math.cos(a) * (tr + 6), by = ry + (float) Math.sin(a) * (ry + 6);
                        float tx = (float) Math.cos(a) * (tr + 50), ty = ry + (float) Math.sin(a) * (ry + 50);
                        if (i > 0) path.lineTo(tx, ty);
                        path.lineTo(bx, by);
                    }
                    path.lineTo(tr + 6, ry * 0.7f);
                    path.quadTo(0, ry * 0.3f, -tr - 6, ry * 0.7f);
                    path.close();
                    c.drawPath(path, paint);
                    break;
                }
                case 2: {   // 爆炸卷
                    for (int i = 0; i < 13; i++) {
                        double a = Math.PI * 0.95 + Math.PI * 1.1 * i / 12;
                        c.drawCircle((float) Math.cos(a) * (tr + 18), ry * 0.85f + (float) Math.sin(a) * (ry * 0.85f + 40), 52, paint);
                    }
                    rect.set(-tr, 0, tr, ry * 0.75f); c.drawRect(rect, paint);
                    break;
                }
                case 3: case 6: case 4: {   // 普通发型 / 长发刘海 / 辫子头顶
                    rect.set(-tr - 10, -12, tr + 10, ry * 1.6f);
                    c.save();
                    c.clipRect(-tr - 20, -20, tr + 20, ry * 0.58f);
                    c.drawOval(rect, paint);
                    c.restore();
                    paint.setColor(col);
                    path.reset();   // 斜刘海
                    path.moveTo(-tr * 0.9f, ry * 0.5f);
                    path.quadTo(-tr * 0.2f, ry * 0.95f, tr * 0.45f, ry * 0.42f);
                    path.lineTo(tr * 0.9f, ry * 0.5f);
                    path.lineTo(tr * 0.6f, ry * 0.2f);
                    path.lineTo(-tr * 0.6f, ry * 0.2f);
                    path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(-tr * 0.5f, 6, -tr * 0.1f, 22); c.drawOval(rect, paint);
                    break;
                }
                case 5: {   // 莫西干
                    for (int i = 0; i < 6; i++) {
                        float yy = -20 + i * 26, sw = (float) Math.sin(time * 4 + i) * 3;
                        path.reset();
                        path.moveTo(-22, yy + 30); path.lineTo(sw, yy - 50 + i * 4); path.lineTo(22, yy + 30); path.close();
                        c.drawPath(path, paint);
                    }
                    break;
                }
                case 7: {   // 一根卷毛
                    stroke.setColor(col); stroke.setStrokeWidth(9);
                    path.reset();
                    path.moveTo(0, 6);
                    path.cubicTo(0, -40, 50, -40, 40, -10);
                    path.cubicTo(32, 10, 10, 0, 18, -16);
                    c.drawPath(path, stroke);
                    break;
                }
            }
        }

        private void glasses(Canvas c, int g) {
            if (g == 0) return;
            switch (g) {
                case 1:   // 圆眼镜
                    stroke.setColor(Color.rgb(55, 55, 55)); stroke.setStrokeWidth(7);
                    c.drawCircle(-70, 0, 42, stroke); c.drawCircle(70, 0, 42, stroke);
                    c.drawLine(-28, -4, 28, -4, stroke);
                    break;
                case 2:   // 墨镜
                    paint.setColor(Color.rgb(33, 33, 33));
                    rect.set(-122, -26, -22, 30); c.drawRoundRect(rect, 22, 22, paint);
                    rect.set(22, -26, 122, 30); c.drawRoundRect(rect, 22, 22, paint);
                    rect.set(-24, -16, 24, -6); c.drawRect(rect, paint);
                    paint.setColor(Color.argb(110, 255, 255, 255));
                    rect.set(-108, -18, -80, -6); c.drawRoundRect(rect, 6, 6, paint);
                    rect.set(36, -18, 64, -6); c.drawRoundRect(rect, 6, 6, paint);
                    break;
                case 3:   // 爱心眼镜
                    for (int sd = -1; sd <= 1; sd += 2) {
                        heart(sd * 70, 4, 50);
                        paint.setColor(Color.argb(150, 240, 98, 146)); c.drawPath(path, paint);
                        stroke.setColor(Color.rgb(216, 27, 96)); stroke.setStrokeWidth(6); c.drawPath(path, stroke);
                    }
                    c.drawLine(-26, -8, 26, -8, stroke);
                    break;
                case 4:   // 星星眼镜
                    for (int sd = -1; sd <= 1; sd += 2) {
                        paint.setColor(Color.argb(160, 255, 213, 79));
                        star(c, sd * 70, 4, 58, 28);
                        stroke.setColor(Color.rgb(255, 143, 0)); stroke.setStrokeWidth(5); c.drawPath(path, stroke);
                    }
                    c.drawLine(-20, -4, 20, -4, stroke);
                    break;
                default:   // 方框红眼镜
                    stroke.setColor(Color.rgb(229, 57, 53)); stroke.setStrokeWidth(10);
                    rect.set(-120, -36, -24, 36); c.drawRoundRect(rect, 10, 10, stroke);
                    rect.set(24, -36, 120, 36); c.drawRoundRect(rect, 10, 10, stroke);
                    c.drawLine(-24, -8, 24, -8, stroke);
                    break;
            }
        }

        private void heart(float x, float y, float r) {
            path.reset();
            path.moveTo(x, y + r * 0.8f);
            path.cubicTo(x - r * 1.3f, y - r * 0.1f, x - r * 0.6f, y - r * 1.0f, x, y - r * 0.4f);
            path.cubicTo(x + r * 0.6f, y - r * 1.0f, x + r * 1.3f, y - r * 0.1f, x, y + r * 0.8f);
            path.close();
        }

        /** 帽子：坐标原点在帽子底边中间（hatY 只用来对齐缩放中心，这里已经平移好了）。 */
        private void hat(Canvas c, int h, float hatY, float tr) {
            if (h == 0) return;
            c.save();
            switch (h) {
                case 1: {   // 派对尖帽
                    c.rotate(-10, 0, 0);
                    paint.setColor(Color.rgb(171, 71, 188));
                    path.reset(); path.moveTo(-70, 16); path.lineTo(70, 16); path.lineTo(0, -160); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(255, 235, 59));
                    for (int i = 0; i < 3; i++) c.drawCircle(-20 + i * 22, -20 - i * 40, 9, paint);
                    paint.setColor(Color.rgb(255, 112, 67));
                    c.drawCircle(0, -164, 20 + (float) Math.sin(time * 5) * 2, paint);
                    break;
                }
                case 2: {   // 皇冠
                    paint.setColor(Color.rgb(255, 202, 40));
                    path.reset();
                    path.moveTo(-90, 20); path.lineTo(-90, -50); path.lineTo(-45, -10); path.lineTo(0, -70);
                    path.lineTo(45, -10); path.lineTo(90, -50); path.lineTo(90, 20); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.rgb(229, 57, 53)); c.drawCircle(0, -4, 12, paint);
                    paint.setColor(Color.rgb(30, 136, 229)); c.drawCircle(-52, 4, 9, paint); c.drawCircle(52, 4, 9, paint);
                    paint.setColor(Color.argb(160, 255, 255, 255));
                    float sp = (time * 1.5f) % 3f;
                    if (sp < 1) { text.setTextSize(30); text.setColor(Color.WHITE); c.drawText("✦", -70 + sp * 140, -30, text); }
                    break;
                }
                case 3: {   // 高礼帽
                    paint.setColor(Color.rgb(38, 38, 38));
                    rect.set(-125, 0, 125, 34); c.drawOval(rect, paint);
                    rect.set(-80, -150, 80, 16); c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(Color.rgb(229, 57, 53));
                    rect.set(-80, -24, 80, 0); c.drawRect(rect, paint);
                    break;
                }
                case 4: {   // 棒球帽
                    paint.setColor(Color.rgb(30, 136, 229));
                    rect.set(-tr * 0.92f, -96, tr * 0.92f, 60);
                    c.drawArc(rect, 180, 180, true, paint);
                    rect.set(-30, -16, tr * 1.2f, 18); c.drawOval(rect, paint);
                    paint.setColor(Color.WHITE); c.drawCircle(-10, -50, 16, paint);
                    paint.setColor(Color.rgb(13, 71, 161)); c.drawCircle(0, -96, 9, paint);
                    break;
                }
                case 5: {   // 一朵大花
                    float fx = tr * 0.55f, fy = 30, spin = time * 30;
                    c.save();
                    c.rotate(spin, fx, fy);
                    paint.setColor(Color.rgb(240, 98, 146));
                    for (int i = 0; i < 6; i++) {
                        double a = i * Math.PI / 3;
                        c.drawCircle(fx + (float) Math.cos(a) * 30, fy + (float) Math.sin(a) * 30, 24, paint);
                    }
                    c.restore();
                    paint.setColor(Color.rgb(255, 213, 79)); c.drawCircle(fx, fy, 20, paint);
                    break;
                }
                default: {   // 毛线帽 + 绒球
                    paint.setColor(Color.rgb(229, 57, 53));
                    rect.set(-tr * 0.95f, -120, tr * 0.95f, 80);
                    c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.rgb(250, 250, 250));
                    rect.set(-tr * 0.98f, -12, tr * 0.98f, 26); c.drawRoundRect(rect, 18, 18, paint);
                    c.drawCircle(0, -124 + (float) Math.sin(time * 4) * 3, 26, paint);
                    break;
                }
            }
            c.restore();
        }

        private void star(Canvas c, float x, float y, float ro, float ri) {
            path.reset();
            for (int j = 0; j < 10; j++) {
                double a = -Math.PI / 2 + j * Math.PI / 5;
                float rr = j % 2 == 0 ? ro : ri;
                float px = x + (float) Math.cos(a) * rr, py = y + (float) Math.sin(a) * rr;
                if (j == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            c.drawPath(path, paint);
        }

        // ------------------------------------------------------------ 界面

        private void drawList(Canvas c) {
            float bx = 92;
            // 光标：缓动滑到当前行
            float cy = listY(rowY), ib = baby ? 38 : 27;
            paint.setColor(Color.rgb(255, 112, 67));
            rect.set(X(bx - ib - 10), Y(cy - ib - 8), X(bx + ib + 10), Y(cy + ib + 8));
            c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            for (int i = 0; i < list.length; i++) {
                int it = list[i];
                float y = listY(i);
                boolean sel = i == row;
                float k = rowK[i] * (sel ? 1.12f : 1f);
                c.save();
                c.scale(k, k, X(bx), Y(y));
                if (!sel) {
                    paint.setColor(it >= ACT_RANDOM ? Color.argb(200, 255, 255, 255) : Color.argb(140, 255, 255, 255));
                    rect.set(X(bx - ib), Y(y - ib), X(bx + ib), Y(y + ib));
                    c.drawRoundRect(rect, 16 * s, 16 * s, paint);
                }
                text.setTextSize((baby ? 48 : 36) * s);
                text.setColor(Color.BLACK);
                c.drawText(itemIcon(it), X(bx), Y(y + (baby ? 17 : 13)), text);
                c.restore();
            }
            // 选中行旁边的名字小牌子
            int it = cur();
            String nm = it == ACT_RANDOM ? "随机" : it == ACT_PHOTO ? "拍照" : it == ACT_ALBUM ? "相册" : NAME[it];
            float k = easeOutBack(clamp01(rowK[row] < 1 ? (rowK[row] - 0.7f) / 0.3f : 1));
            text.setTextSize(34 * s);
            float tw = text.measureText(nm) / s + 40;
            c.save();
            c.scale(k, k, X(bx + ib + 20), Y(cy));
            paint.setColor(Color.argb(220, 255, 255, 255));
            rect.set(X(bx + ib + 20), Y(cy - 28), X(bx + ib + 20 + tw), Y(cy + 28));
            c.drawRoundRect(rect, 28 * s, 28 * s, paint);
            text.setColor(Color.rgb(191, 54, 12));
            c.drawText(nm, X(bx + ib + 20 + tw / 2), Y(cy + 12), text);
            c.restore();
        }

        private static String itemIcon(int it) {
            if (it == ACT_RANDOM) return "🎲";
            if (it == ACT_PHOTO) return "📷";
            if (it == ACT_ALBUM) return "🖼";
            return ICON[it];
        }

        private final int[] tmp = new int[PARTS];

        /** 下面的转盘：当前部位的每个样子都画成一张小脸，中间那个是现在选中的。 */
        private void drawCarousel(Canvas c) {
            int it = cur();
            float y = 805;
            paint.setColor(Color.argb(70, 191, 54, 12));
            rect.set(X(300), Y(y - 82), X(1220), Y(y + 82));
            c.drawRoundRect(rect, 50 * s, 50 * s, paint);
            if (it >= PARTS) {   // 按钮：画一个大大的提示
                float b = (float) Math.abs(Math.sin(time * 3));
                text.setTextSize((80 + 8 * b) * s);
                text.setColor(Color.BLACK);
                c.drawText(itemIcon(it), X(700), Y(y + 28), text);
                text.setTextSize(52 * s);
                text.setColor(Color.WHITE);
                c.drawText("OK", X(840), Y(y + 18), text);
                return;
            }
            int n = COUNT[it], base = Math.round(carX);
            c.save();
            c.clipRect(X(300), Y(y - 90), X(1220), Y(y + 90));
            for (int j = -3; j <= 3; j++) {
                int idx = ((base + j) % n + n) % n;
                float off = base + j - carX;
                float x = 760 + off * 150;
                float near = clamp01(1 - Math.abs(off));
                float k = 0.17f + 0.07f * easeOutCubic(near);
                paint.setColor(near > 0.5f ? Color.argb((int) (255 * near), 255, 255, 255) : Color.argb(90, 255, 255, 255));
                c.drawCircle(X(x), Y(y), (54 + 18 * near) * s, paint);
                System.arraycopy(face, 0, tmp, 0, PARTS);
                tmp[it] = idx;
                c.save();
                float fy = it == HAT ? y + 22 : it == BEARD ? y - 12 : y;
                c.translate(X(x), Y(fy));
                c.scale(s * k, s * k);
                drawFace(c, tmp, false);
                c.restore();
            }
            c.restore();
            text.setTextSize(48 * s);
            text.setColor(Color.argb(200, 191, 54, 12));
            c.drawText("◀", X(270), Y(y + 16), text);
            c.drawText("▶", X(1250), Y(y + 16), text);
        }

        private void pill(Canvas c, float x, float cy, String str, float size, int fg, float k, float pw) {
            text.setTextSize(size);
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, x + pw / 2, cy);
            paint.setColor(Color.argb(110, 120, 40, 0));
            rect.set(x, cy - ph / 2, x + pw, cy + ph / 2);
            c.drawRoundRect(rect, ph / 2, ph / 2, paint);
            text.setColor(fg);
            text.setTextAlign(Paint.Align.LEFT);   // 固定宽度 + 靠左：数字变化时不晃
            c.drawText(str, x + size * 0.7f, cy + size * 0.36f, text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private float pw(String str, float size) { text.setTextSize(size); return text.measureText(str) + size * 1.4f; }

        private void drawHud(Canvas c) {
            float size = 34 * s;
            String a = "🖼 " + albumN + "/" + ALBUM_MAX;
            float wa = pw("🖼 88/88", size);
            pill(c, X(1560) - wa, Y(60), a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(albumPulse * Math.PI), wa);
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pw(bs, size);
                pill(c, X(1560) - wb, Y(130), bs, size, Color.rgb(255, 235, 238), 1, wb);
            }
            // 右边：最近拍的三张照片叠在一起
            for (int i = Math.max(0, albumN - 3); i < albumN; i++) {
                int d = albumN - 1 - i;
                float px = 1410 - d * 26, py = 360 + d * 30;
                float rot = (d - 1) * 7;
                c.save();
                c.rotate(rot, X(px), Y(py));
                polaroid(c, px, py, 0.34f, album[i], false);
                c.restore();
            }
        }

        private void polaroid(Canvas c, float x, float y, float k, int[] f, boolean sel) {
            float wq = 1000 * k, hq = 1100 * k;
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(x - wq / 2 + 8), Y(y - hq / 2 + 10), X(x + wq / 2 + 8), Y(y + hq / 2 + 10));
            c.drawRect(rect, paint);
            paint.setColor(sel ? Color.rgb(255, 241, 118) : Color.WHITE);
            rect.set(X(x - wq / 2), Y(y - hq / 2), X(x + wq / 2), Y(y + hq / 2));
            c.drawRect(rect, paint);
            paint.setColor(Color.rgb(179, 229, 252));
            rect.set(X(x - wq / 2 + 40 * k), Y(y - hq / 2 + 40 * k), X(x + wq / 2 - 40 * k), Y(y + hq / 2 - 200 * k));
            c.drawRect(rect, paint);
            c.save();
            c.clipRect(rect);
            c.translate(X(x), Y(y - 60 * k));
            c.scale(s * k * 1.4f, s * k * 1.4f);
            drawFace(c, f, false);
            c.restore();
        }

        private void drawFly(Canvas c) {
            float t = easeInOutCubic(clamp01(flyT / 0.7f));
            float x = 760 + (1410 - 760) * t, y = 430 + (360 - 430) * t - 160 * (float) Math.sin(t * Math.PI);
            float k = 0.6f + (0.34f - 0.6f) * t;
            c.save();
            c.rotate(-20 * (float) Math.sin(t * Math.PI), X(x), Y(y));
            polaroid(c, x, y, k, flyFace, false);
            c.restore();
        }

        private void drawBits(Canvas c) {
            for (Bit b : bits) {
                if (!b.on) continue;
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.6f));
                text.setTextSize(b.size * s);
                text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                c.save();
                c.rotate(b.rot, X(b.x), Y(b.y));
                c.drawText(b.s, X(b.x), Y(b.y) + b.size * 0.35f * s, text);
                c.restore();
            }
        }

        private void drawAlbum(Canvas c, int w, int h) {
            float t = easeOutCubic(albumT);
            paint.setColor(Color.argb((int) (200 * t), 62, 39, 35));
            c.drawRect(0, 0, w, h, paint);
            text.setTextSize(64 * s);
            text.setColor(Color.argb((int) (255 * t), 255, 224, 130));
            c.drawText("🖼 相册", X(800), Y(95 - 30 * (1 - t)), text);
            for (int i = 0; i < ALBUM_MAX; i++) {
                int r = i / 4, col = i % 4;
                float x = 335 + col * 310, y = 265 + r * 245;
                float pt = clamp01((albumT - i * 0.03f) / 0.6f);   // 一张张弹出来
                float k = easeOutBack(pt);
                if (k <= 0.01f) continue;
                c.save();
                c.scale(k, k, X(x), Y(y));
                if (i < albumN) {
                    boolean sel = i == albumSel;
                    float sk = sel ? 1.08f + 0.02f * (float) Math.sin(time * 5) : 1;
                    c.scale(sk, sk, X(x), Y(y));
                    c.rotate(((i * 37) % 7 - 3) * 1.2f, X(x), Y(y));
                    polaroid(c, x, y, 0.2f, album[i], sel);
                } else {
                    stroke.setColor(Color.argb(110, 255, 255, 255)); stroke.setStrokeWidth(4 * s);
                    rect.set(X(x - 100), Y(y - 110), X(x + 100), Y(y + 110));
                    c.drawRoundRect(rect, 14 * s, 14 * s, stroke);
                }
                c.restore();
            }
            if (albumN == 0) {
                text.setTextSize(44 * s);
                text.setColor(Color.WHITE);
                c.drawText("📷 → 🖼", X(800), Y(500), text);
            }
            text.setTextSize(34 * s);
            text.setColor(Color.argb(220, 255, 255, 255));
            c.drawText(albumN > 0 ? "OK 拿出来接着玩　　返回 回去" : "返回 回去", X(800), Y(870), text);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = clamp01(cardT);
            paint.setColor(Color.argb((int) (110 * Math.min(1, t * 1.5f)), 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 880, ch = 560, cx = 800, cy = 460;
            c.save();
            c.translate(0, (1 - e) * h * 0.12f);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(244, 255, 248, 225));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            float top = cy - ch / 2;
            text.setTextSize(78 * s);
            text.setColor(Color.rgb(230, 81, 0));
            if (state == TITLE) {
                c.drawText("做鬼脸 😜", X(cx), Y(top + 105), text);
                text.setTextSize(40 * s);
                text.setColor(Color.rgb(121, 85, 72));
                c.drawText("👀 👃 👄 🎩 👓 🧔", X(cx), Y(top + 190), text);
                text.setTextSize(32 * s);
                c.drawText("▲ ▼ 选　◀ ▶ 换　🎲 随机　📷 拍照", X(cx), Y(top + 265), text);
                hints(c, top, ch, "按 OK 开始");
            } else {
                c.drawText("休息一下 ☕", X(cx), Y(top + 105), text);
                text.setTextSize(40 * s);
                text.setColor(Color.rgb(121, 85, 72));
                c.drawText("OK 继续", X(cx), Y(top + 200), text);
                text.setTextSize(34 * s);
                c.drawText("◀ 🎲 换张新脸　　▶ 🖼 相册", X(cx), Y(top + 270), text);
                c.drawText("再按 返回 退出", X(cx), Y(top + 325), text);
                hints(c, top, ch, null);
            }
            c.restore();
        }

        private void hints(Canvas c, float top, float ch, String main) {
            text.setTextSize(30 * s);
            text.setColor(Color.rgb(141, 110, 99));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), X(800), Y(top + ch - 110), text);
            if (main != null) {
                text.setTextSize(44 * s);
                text.setColor(Color.rgb(230, 81, 0));
                c.drawText(main, X(800), Y(top + ch - 45), text);
            }
        }
    }
}
