package com.jack.tvdressup;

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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * 小熊换装：给小熊（还有小兔、小猫、小牛）穿衣打扮。
 * ▲▼ 换分类（朋友、帽子、上衣、裤裙、鞋子、眼镜、配饰、背景、拍照），◀ ▶ 挑东西，OK 穿上；
 * 对已经穿上的东西再按 OK 就换个颜色。穿上时会“啵”地弹一下、冒星星，小家伙还会挥手。
 * 「拍照」分类里：📷 拍照存进相册，📒 看相册（相册里按 OK 可以再穿上那一身），🎲 随便搭一身。
 * 返回键打开暂停卡片，卡片上再按返回退出。
 * 宝宝模式：◀ ▶ 挑到哪件就直接穿上哪件，不用再按 OK。
 */
public class DressUpActivity extends Activity {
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

    static final class Spark { float x, y, vx, vy, life, max, size, rot; int color; }

    static class GameView extends View implements Choreographer.FrameCallback {
        private static final float W = 1600, H = 900;
        private static final int FRIEND = 0, HAT = 1, TOP = 2, BOTTOM = 3, SHOES = 4, GLASSES = 5, ACC = 6, BG = 7, CAM = 8, NCAT = 9;
        private static final String[] CAT_ICONS = {"🐻", "👒", "👕", "👖", "👟", "👓", "🎀", "🏞️", "📷"};
        private static final String[] CAT_NAMES = {"朋友", "帽子", "上衣", "裤裙", "鞋子", "眼镜", "配饰", "背景", "拍照"};
        private static final int[] COUNTS = {4, 9, 8, 8, 7, 7, 9, 8, 3};
        private static final int DRESS = 0, MENU = 1, ALBUM = 2, VIEW = 3;
        private static final int MAXALBUM = 24;
        private static final int[] CLOTH = {
                Color.rgb(229, 57, 53), Color.rgb(253, 216, 53), Color.rgb(67, 160, 71),
                Color.rgb(30, 136, 229), Color.rgb(142, 36, 170), Color.rgb(236, 64, 122)};
        private static final int[][] FUR = {
                {Color.rgb(176, 122, 79), Color.rgb(217, 160, 102), Color.rgb(150, 144, 140)},     // 小熊：棕、蜂蜜、灰
                {Color.rgb(247, 242, 236), Color.rgb(201, 194, 188), Color.rgb(246, 201, 214)},    // 小兔：白、灰、粉
                {Color.rgb(243, 165, 90), Color.rgb(158, 158, 158), Color.rgb(84, 80, 84)},        // 小猫：橘、灰、黑
                {Color.rgb(250, 246, 240), Color.rgb(196, 136, 92), Color.rgb(241, 216, 164)}};  // 小牛：黑白奶牛、棕、奶油
        private static final int INK = Color.rgb(62, 39, 35);
        private static final int ACCENT = Color.rgb(173, 20, 87);

        private final boolean baby = KidCare.baby();
        private final int[] item = new int[NCAT], var = new int[NCAT];
        private final int[] sel = new int[NCAT];
        private final float[] carPos = new float[NCAT];
        private final ArrayList<int[]> album = new ArrayList<>();
        private final ArrayList<Spark> sparks = new ArrayList<>(), pool = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path p1 = new Path(), p2 = new Path();
        private final Path bodyPath = new Path(), topShort = new Path(), lowerBody = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private int state = DRESS, cat = HAT, menuSel, albumSel;
        private float time, cardT, enterT, viewT, viewDir, tabPos = HAT, tabPulse = 9, carPulse = 9;
        private float popT = 9, waveT = 9, happyT = 9, blinkT = 9, nextBlink = 2, browseT = 9, flashT = 9, flyT = 9, albumScroll;
        private float lookX, lookY;
        private int[] flyShot;
        private final int[] polIt = new int[NCAT], polV = new int[NCAT];
        private Shader bgShader;
        private int bgKey = -1;
        private final Ui ui = new Ui();
        private final float[] menuF = new float[3];
        // 统一画风（同共享角色库）：深色描边 + 上亮下暗 + 高光 + 共用的五官 Toon.Face
        private final PorterDuffColorFilter inkFilter = new PorterDuffColorFilter(Toon.OUTLINE, PorterDuff.Mode.SRC_IN);
        private final Paint olP = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint(Paint.ANTI_ALIAS_FLAG), faceP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF faceRect = new RectF();
        private Shader headShade, bodyShade;
        private boolean inkPass;
        private static final float OLW = 10;   // 角色描边粗细（角色本地单位，头半径 118）

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("dressup", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
            text.setFontFeatureSettings("tnum");
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            int[] saved = decode(prefs.getString("outfit", ""));
            if (saved != null) { System.arraycopy(saved, 0, item, 0, NCAT); System.arraycopy(saved, NCAT, var, 0, NCAT); }
            else { item[TOP] = 1; item[BOTTOM] = 1; item[SHOES] = 1; }
            for (int c = 0; c < NCAT; c++) { sel[c] = c == CAM ? 0 : item[c]; carPos[c] = sel[c]; }
            for (String e : prefs.getString("album", "").split(";")) {
                int[] o = decode(e);
                if (o != null) album.add(o);
            }
            // 身体、上衣、下半身的形状：先算好，画的时候直接用（边缘抗锯齿）
            bodyPath.addOval(new RectF(-92, -282, 92, -68), Path.Direction.CW);
            Path r = new Path();
            r.addRect(-120, -320, 120, -118, Path.Direction.CW);
            topShort.op(bodyPath, r, Path.Op.INTERSECT);
            Path r2 = new Path();
            r2.addRect(-120, -128, 120, -40, Path.Direction.CW);
            lowerBody.op(bodyPath, r2, Path.Op.INTERSECT);
            olP.setColor(Toon.OUTLINE);
            olP.setStyle(Paint.Style.FILL_AND_STROKE);
            olP.setStrokeJoin(Paint.Join.ROUND);
            olP.setStrokeWidth(OLW * 2);
            int[] g = {Color.argb(80, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 40, 20, 40), Color.argb(55, 40, 20, 40)};
            float[] gp = {0, 0.38f, 0.62f, 1};
            headShade = new LinearGradient(0, -488, 0, -252, g, gp, Shader.TileMode.CLAMP);
            bodyShade = new LinearGradient(0, -282, 0, -68, g, gp, Shader.TileMode.CLAMP);
            setFocusable(true);
        }

        // ------------------------------------------------------------ 数据

        /** 一身打扮存成 "朋友,颜色,帽子,颜色,…"：每个分类两个数字。 */
        private static String encode(int[] it, int[] v) {
            StringBuilder sb = new StringBuilder();
            for (int c = 0; c < NCAT; c++) { if (c > 0) sb.append(','); sb.append(it[c]).append(',').append(v[c]); }
            return sb.toString();
        }

        private static int[] decode(String str) {
            if (str == null || str.length() == 0) return null;
            String[] t = str.split(",");
            if (t.length < NCAT * 2) return null;
            int[] o = new int[NCAT * 2];
            try {
                for (int c = 0; c < NCAT; c++) {
                    o[c] = Math.max(0, Math.min(COUNTS[c] - 1, Integer.parseInt(t[c * 2])));
                    o[NCAT + c] = Math.max(0, Integer.parseInt(t[c * 2 + 1]));
                }
            } catch (NumberFormatException e) {
                return null;
            }
            o[CAM] = 0;
            return o;
        }

        private static int nvar(int c, int i) {
            switch (c) {
                case FRIEND: case BG: return 3;
                case CAM: return 1;
                case HAT: return i == 0 ? 1 : (i == 3 ? 3 : (i == 8 ? 1 : 6));
                case ACC: return i == 0 ? 1 : (i == 3 ? 3 : 6);
                default: return i == 0 ? 1 : 6;
            }
        }

        private static int cloth(int i, int v) { return CLOTH[(v + i * 2) % 6]; }

        private static int mix(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                    (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        private static int light(int col) { return mix(col, Color.WHITE, 0.45f); }
        private static int dark(int col) { return mix(col, Color.BLACK, 0.3f); }

        private void saveOutfit() { prefs.edit().putString("outfit", encode(item, var)).apply(); }

        // ------------------------------------------------------------ 换装

        private void equip(int c, int i, boolean viaOk) {
            if (c == CAM) {
                if (i == 0) takePhoto();
                else if (i == 1) openAlbum();
                else randomOutfit();
                return;
            }
            boolean same = item[c] == i;
            if (same && viaOk) {
                int n = nvar(c, i);
                if (n <= 1) { popT = 0; sound(Sfx.BUMP); return; }
                var[c] = (var[c] + 1) % n;
                sound(Sfx.COLOR);
            } else if (same) {
                return;
            } else {
                item[c] = i;
                var[c] = 0;
                sound(i == 0 && c != FRIEND && c != BG ? Sfx.WHOOSH : Sfx.POP);
            }
            popT = 0;
            if (i != 0 || c == FRIEND || c == BG) {
                waveT = 0; happyT = 0;
                sparkleAt(c);
                if (soundOn && sfx != null) postDelayed(new Runnable() { @Override public void run() { sound(Sfx.SPARKLE); } }, 120);
            }
            saveOutfit();
        }

        private void randomOutfit() {
            item[HAT] = random.nextInt(COUNTS[HAT]);
            item[TOP] = 1 + random.nextInt(COUNTS[TOP] - 1);
            item[BOTTOM] = 1 + random.nextInt(COUNTS[BOTTOM] - 1);
            item[SHOES] = 1 + random.nextInt(COUNTS[SHOES] - 1);
            item[GLASSES] = random.nextInt(3) == 0 ? 1 + random.nextInt(COUNTS[GLASSES] - 1) : 0;
            item[ACC] = random.nextInt(COUNTS[ACC]);
            item[BG] = random.nextInt(COUNTS[BG]);
            for (int c = HAT; c <= BG; c++) { var[c] = random.nextInt(nvar(c, item[c])); sel[c] = item[c]; }
            popT = 0; waveT = 0; happyT = 0;
            for (int c = HAT; c <= ACC; c++) sparkleAt(c);
            sound(Sfx.HAPPY);
            saveOutfit();
        }

        private void takePhoto() {
            flashT = 0;
            flyT = 0;
            int[] shot = new int[NCAT * 2];
            System.arraycopy(item, 0, shot, 0, NCAT);
            System.arraycopy(var, 0, shot, NCAT, NCAT);
            flyShot = shot;
            album.add(0, shot);
            while (album.size() > MAXALBUM) album.remove(album.size() - 1);   // 最多 24 张，最旧的挤掉
            StringBuilder sb = new StringBuilder();
            for (int[] o : album) {
                if (sb.length() > 0) sb.append(';');
                sb.append(encode(java.util.Arrays.copyOfRange(o, 0, NCAT), java.util.Arrays.copyOfRange(o, NCAT, NCAT * 2)));
            }
            prefs.edit().putString("album", sb.toString()).apply();
            waveT = 0; happyT = 0; popT = 0;
            sound(Sfx.SHUTTER);
        }

        private void openAlbum() {
            state = ALBUM;
            albumSel = 0;
            albumScroll = 0;
            enterT = 0;
            sound(Sfx.OPEN);
        }

        private void wear(int[] o) {
            System.arraycopy(o, 0, item, 0, NCAT);
            System.arraycopy(o, NCAT, var, 0, NCAT);
            item[CAM] = 0;
            for (int c = 0; c < NCAT; c++) if (c != CAM) sel[c] = item[c];
            state = DRESS;
            popT = 0; waveT = 0; happyT = 0;
            for (int c = HAT; c <= ACC; c++) if (item[c] != 0) sparkleAt(c);
            sound(Sfx.HAPPY);
            saveOutfit();
        }

        // ------------------------------------------------------------ 星星

        private static final float CHX = 820, CHY = 676, CHK = 0.93f;   // 舞台上角色的位置和大小

        private void sparkleAt(int c) {
            float lx = 0, ly;
            switch (c) {
                case HAT: ly = -520; break;
                case TOP: ly = -200; break;
                case BOTTOM: ly = -100; break;
                case SHOES: ly = -15; break;
                case GLASSES: ly = -380; break;
                case ACC: ly = -260; lx = item[ACC] == 4 || item[ACC] == 5 || item[ACC] == 8 ? 120 : 0; break;
                case BG: ly = -300; break;
                default: ly = -360;
            }
            int n = c == BG ? 26 : 14;
            float spread = c == BG ? 500 : 90;
            for (int i = 0; i < n; i++) {
                Spark p = pool.isEmpty() ? new Spark() : pool.remove(pool.size() - 1);
                p.x = CHX + (lx + (random.nextFloat() - 0.5f) * spread) * CHK;
                p.y = CHY + (ly + (random.nextFloat() - 0.5f) * spread * 0.6f) * CHK;
                float a = random.nextFloat() * 6.283f, v = 80 + random.nextFloat() * 160;
                p.vx = (float) Math.cos(a) * v; p.vy = (float) Math.sin(a) * v - 80;
                p.life = p.max = 0.7f + random.nextFloat() * 0.5f;
                p.size = 12 + random.nextFloat() * 12;
                p.rot = random.nextFloat() * 360;
                p.color = i % 3 == 0 ? Color.rgb(255, 213, 79) : (i % 3 == 1 ? Color.WHITE : CLOTH[random.nextInt(6)]);
                sparks.add(p);
            }
        }

        // ------------------------------------------------------------ 流程

        void onLeave() {
            hidden = true;
            saveOutfit();
            if (music != null) music.pause();
        }

        void onReturn() {
            hidden = false; lastFrame = 0;
            if (musicOn && music != null) music.resume();
            kick();
        }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        boolean back() {
            if (state == DRESS) { state = MENU; menuSel = 0; cardT = 0; menuF[0] = 1; menuF[1] = menuF[2] = 0; sound(Sfx.CLICK); return false; }
            if (state == VIEW) { state = ALBUM; sound(Sfx.CLICK); return false; }
            if (state == ALBUM) { state = DRESS; cat = CAM; sound(Sfx.CLICK); return false; }
            return true;   // 卡片上再按返回：退出
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        boolean keyDown(int k, int repeat) {
            boolean dir = k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT;
            if (repeat > 0 && !dir) return true;
            if (state == DRESS) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                        cat = (cat + NCAT - 1) % NCAT; tabPulse = 0; sound(Sfx.TAB); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        cat = (cat + 1) % NCAT; tabPulse = 0; sound(Sfx.TAB); return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                    case KeyEvent.KEYCODE_DPAD_RIGHT: {
                        int n = COUNTS[cat];
                        sel[cat] = (sel[cat] + (k == KeyEvent.KEYCODE_DPAD_LEFT ? n - 1 : 1)) % n;
                        carPulse = 0; browseT = 0;
                        sound(Sfx.MOVE);
                        if (baby && cat != CAM) equip(cat, sel[cat], false);   // 宝宝模式：挑到就穿上
                        return true;
                    }
                    case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_BUTTON_X:
                        takePhoto(); return true;
                    case KeyEvent.KEYCODE_BUTTON_Y:
                        randomOutfit(); return true;
                }
                if (isOk(k)) { carPulse = 0; equip(cat, sel[cat], true); return true; }
                return false;
            }
            if (state == ALBUM) {
                int n = album.size();
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: if (albumSel > 0) { albumSel--; sound(Sfx.MOVE); } return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: if (albumSel < n - 1) { albumSel++; sound(Sfx.MOVE); } return true;
                    case KeyEvent.KEYCODE_DPAD_UP: if (albumSel >= 4) { albumSel -= 4; sound(Sfx.MOVE); } return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        if (albumSel + 4 < n) { albumSel += 4; sound(Sfx.MOVE); }
                        else if (albumSel / 4 < (n - 1) / 4) { albumSel = n - 1; sound(Sfx.MOVE); }
                        return true;
                }
                if (isOk(k)) {
                    if (n == 0) { state = DRESS; sound(Sfx.CLICK); }
                    else { state = VIEW; viewT = 0; viewDir = 0; sound(Sfx.OPEN); }
                    return true;
                }
                return false;
            }
            if (state == VIEW) {
                int n = album.size();
                if (k == KeyEvent.KEYCODE_DPAD_LEFT && albumSel > 0) { albumSel--; viewT = 0; viewDir = -1; sound(Sfx.MOVE); }
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && albumSel < n - 1) { albumSel++; viewT = 0; viewDir = 1; sound(Sfx.MOVE); }
                else if (isOk(k) && albumSel < n) wear(album.get(albumSel));   // 再穿上这一身
                return true;
            }
            // MENU
            if (repeat > 0) return true;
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
                if (menuSel == 0) { state = DRESS; sound(Sfx.CLICK); }
                else if (menuSel == 1) {   // 全部脱下（朋友和背景不变）
                    for (int c = HAT; c <= ACC; c++) { item[c] = 0; var[c] = 0; sel[c] = 0; }
                    state = DRESS; popT = 0; sound(Sfx.WHOOSH); saveOutfit();
                } else openAlbum();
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
            cardT = Math.min(60, cardT + dt);
            for (int i = 0; i < 3; i++) menuF[i] = Ui.approach(menuF[i], i == menuSel ? 1 : 0, 14, dt);
            enterT = Math.min(1, enterT + dt / 0.45f); viewT = Math.min(1, viewT + dt / 0.4f);
            popT += dt; waveT += dt; happyT += dt; blinkT += dt; browseT += dt; flashT += dt; flyT += dt;
            tabPulse += dt; carPulse += dt;
            tabPos += (cat - tabPos) * Math.min(1, dt * 12);
            for (int c = 0; c < NCAT; c++) {
                // 走马灯：选中的格子缓缓滑到中间（首尾相接时走最近的方向）
                int n = COUNTS[c];
                float d = sel[c] - carPos[c];
                if (d > n / 2f) carPos[c] += n; else if (d < -n / 2f) carPos[c] -= n;
                carPos[c] += (sel[c] - carPos[c]) * Math.min(1, dt * 10);
            }
            if (blinkT > nextBlink) { blinkT = 0; nextBlink = 2 + random.nextFloat() * 3; }
            // 眼睛：刚挑东西时看看下面的走马灯，平时看着小朋友，偶尔左右瞟一下
            float tx = 0, ty = 0;
            if (browseT < 1.6f && state == DRESS) { tx = (float) Math.sin(time * 0.7) * 2; ty = 5; }
            else if ((int) (time / 3.3f) % 3 == 2) tx = (float) Math.sin(time * 1.3) * 5;
            lookX += (tx - lookX) * Math.min(1, dt * 6);
            lookY += (ty - lookY) * Math.min(1, dt * 6);
            if (state == ALBUM || state == VIEW) albumScroll += (Math.max(0, albumSel / 4 - 0.5f) - albumScroll) * Math.min(1, dt * 9);
            for (Iterator<Spark> it = sparks.iterator(); it.hasNext(); ) {
                Spark p = it.next();
                p.life -= dt; p.x += p.vx * dt; p.y += p.vy * dt; p.rot += 160 * dt;
                p.vx *= 1 - dt * 2; p.vy = p.vy * (1 - dt * 2) + 70 * dt;
                if (p.life <= 0) { it.remove(); pool.add(p); }
            }
        }

        // ------------------------------------------------------------ 缓动

        private static float clamp01(float t) { return t < 0 ? 0 : (t > 1 ? 1 : t); }
        private static float easeOutCubic(float t) { t = clamp01(t); float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { t = clamp01(t); return t * t * t; }
        private static float easeInOutCubic(float t) { t = clamp01(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { t = clamp01(t); float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 绘制：总流程

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float k = Math.min(w / W, h / H);
            ui.frame(k, (w - W * k) / 2, (h - H * k) / 2, w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(252, 228, 236));
            c.drawRect(0, 0, w, h, paint);
            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            c.clipRect(0, 0, W, H);
            drawBackground(c, item[BG], var[BG], true, time);
            c.restore();
            if (state == ALBUM || state == VIEW) {
                drawAlbum(c, w, h);
                if (state == VIEW) drawView(c, w, h);
            } else {
                drawStage(c);
                if (state == MENU) drawMenu(c, w, h);
            }
            drawSparks(c);
            if (flashT < 0.5f) {   // 拍照的闪光：一下变白再慢慢退掉
                paint.setColor(Color.argb((int) (230 * (1 - easeOutCubic(flashT / 0.5f))), 255, 255, 255));
                c.drawRect(0, 0, w, h, paint);
            }
        }

        private void drawStage(Canvas c) {
            // 角色：落地挤压回弹 + 轻轻呼吸
            float pk = popT < 0.5f ? (float) Math.sin(popT / 0.5f * Math.PI) * (1 - popT / 0.5f) : 0;
            float jump = popT < 0.45f ? (float) Math.sin(popT / 0.45f * Math.PI) * 36 : 0;
            float breathe = (float) Math.sin(time * 2.2) * 0.012f;
            float sx = 1 + 0.1f * pk, sy = 1 - 0.1f * pk + breathe;
            // 影子
            paint.setColor(Color.argb((int) (55 - jump), 0, 0, 0));
            rect.set(X(CHX - 120 * (1 - jump / 150)), Y(CHY - 12), X(CHX + 120 * (1 - jump / 150)), Y(CHY + 14));
            c.drawOval(rect, paint);
            c.save();
            c.translate(X(CHX), Y(CHY - jump));
            c.scale(s * CHK * sx, s * CHK * sy);
            drawCharInked(c, item, var, true, OLW * 2);
            c.restore();

            drawTabs(c);
            drawCarousel(c);
            drawHud(c);
            if (flyT < 1.1f && flyShot != null) {   // 拍好的照片飞进相机分类
                float t = easeInOutCubic(clamp01((flyT - 0.25f) / 0.85f));
                float k0 = 0.62f, k1 = 0.12f, kk = k0 + (k1 - k0) * t;
                float fx = CHX + (85 - CHX) * t, fy = 450 + (tabY(CAM) - 450) * t;
                float pop = easeOutBack(clamp01(flyT / 0.25f));
                drawPolaroid(c, flyShot, fx, fy, kk * (0.7f + 0.3f * pop), -6 * (1 - t), false);
            }
        }

        private float tabY(int i) { return 92 + i * 78; }

        private void drawTabs(Canvas c) {
            float e = easeOutCubic(enterT);
            // 选中分类后面的高亮圆，缓缓滑过去
            float hy = 92 + tabPos * 78;
            float pulse = tabPulse < 0.35f ? 1 + 0.12f * (float) Math.sin(tabPulse / 0.35f * Math.PI) : 1;
            ui.panel(c, 28, 52, 142, tabY(NCAT - 1) + 40, 50, Color.WHITE);
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(85), Y(hy), (40 * pulse + 3.5f) * s, paint);
            paint.setColor(Color.rgb(255, 179, 0));
            c.drawCircle(X(85), Y(hy), 40 * pulse * s, paint);
            paint.setColor(Color.argb(90, 255, 255, 255));
            c.drawCircle(X(72), Y(hy - 16), 9 * pulse * s, paint);
            for (int i = 0; i < NCAT; i++) {
                boolean on = i == cat;
                text.setTextSize((on ? 46 : 38) * s * e);
                c.drawText(CAT_ICONS[i], X(85 - (1 - e) * 80), Y(tabY(i) + (on ? 16 : 13)), text);
            }
            // 选中分类的名字（小字）
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(30 * s);
            float lw = text.measureText(CAT_NAMES[cat]) + 30 * s;
            paint.setColor(Color.argb(200, 173, 20, 87));
            rect.set(X(152), Y(hy - 24), X(152) + lw, Y(hy + 24));
            c.drawRoundRect(rect, 24 * s, 24 * s, paint);
            text.setColor(Color.WHITE);
            c.drawText(CAT_NAMES[cat], X(152) + 15 * s, Y(hy + 11), text);
            text.setTextAlign(Paint.Align.CENTER);
        }

        private void drawCarousel(Canvas c) {
            int n = COUNTS[cat];
            float cy0 = 812, gap = 188;
            float rise = (1 - easeOutCubic(enterT)) * 200;
            for (int k = -4; k <= 4; k++) {
                // 首尾相接：在当前位置左右各画 4 个
                int base = Math.round(carPos[cat]);
                int idx = base + k;
                float d = idx - carPos[cat];
                if (Math.abs(d) > 3.6f) continue;
                int i = ((idx % n) + n) % n;
                if (n < 7 && Math.abs(d) > (n - 1) / 2f + 0.5f) continue;
                float fx = 860 + d * gap;
                float near = Math.max(0, 1 - Math.abs(d));
                float kk = 0.85f + 0.32f * near;
                if (Math.abs(d) < 0.5f && carPulse < 0.3f) kk *= 1 + 0.08f * (float) Math.sin(carPulse / 0.3f * Math.PI);
                int alpha = (int) (255 * clamp01(1.3f - Math.abs(d) / 3.6f * 1.3f + 0.3f));
                float half = 68;
                c.save();
                c.translate(X(fx), Y(cy0 + rise));
                c.scale(kk, kk);
                boolean worn = cat != CAM && item[cat] == i;
                paint.setColor(Color.argb(alpha * 50 / 255, 0, 0, 0));
                rect.set((-half + 4) * s, (-half + 8) * s, (half + 4) * s, (half + 8) * s);
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                float o = 3.5f * s;
                paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (alpha << 24));
                rect.set(-half * s - o, -half * s - o, half * s + o, half * s + o);
                c.drawRoundRect(rect, 30 * s + o, 30 * s + o, paint);
                paint.setColor(worn ? Color.argb(alpha, 255, 241, 118) : Color.argb(alpha, 255, 255, 255));
                rect.set(-half * s, -half * s, half * s, half * s);
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                if (Math.abs(d) < 0.5f) {
                    line.setStrokeWidth(6 * s);
                    line.setColor(Color.argb(alpha, 255, 143, 0));
                    c.drawRoundRect(rect, 30 * s, 30 * s, line);
                }
                c.save();
                c.clipRect(rect);
                drawIcon(c, cat, i, worn ? var[cat] : 0, half * 2 * s, alpha);
                c.restore();
                if (worn) {   // 已经穿上：右上角一个绿色小勾
                    paint.setColor(Color.argb(alpha, 102, 187, 106));
                    c.drawCircle((half - 8) * s, (-half + 8) * s, 18 * s, paint);
                    line.setStrokeWidth(5 * s);
                    line.setColor(Color.argb(alpha, 255, 255, 255));
                    c.drawLine((half - 17) * s, (-half + 8) * s, (half - 10) * s, (-half + 15) * s, line);
                    c.drawLine((half - 10) * s, (-half + 15) * s, (half + 2) * s, (-half + 1) * s, line);
                }
                c.restore();
            }
            // 中间那件的颜色小圆点（穿上后再按 OK 换颜色）
            int ci = sel[cat];
            int nv = nvar(cat, ci);
            if (nv > 1 && cat != CAM) {
                float dy = cy0 + rise - 104;
                int cur = item[cat] == ci ? var[cat] : -1;
                for (int v = 0; v < nv; v++) {
                    float dx = 860 + (v - (nv - 1) / 2f) * 30;
                    paint.setColor(Color.WHITE);
                    c.drawCircle(X(dx), Y(dy), (v == cur ? 13 : 10) * s, paint);
                    paint.setColor(swatch(cat, ci, v));
                    c.drawCircle(X(dx), Y(dy), (v == cur ? 10 : 7) * s, paint);
                }
            }
        }

        private int swatch(int c, int i, int v) {
            if (c == FRIEND) return FUR[i][v % 3];
            if (c == BG) return skyTop(i, v);
            if (c == HAT && i == 3) return CROWN[v % 3];
            if (c == ACC && i == 3) return BEADS[v % 3];
            return cloth(i, v);
        }

        private static final int[] CROWN = {Color.rgb(255, 202, 40), Color.rgb(207, 216, 220), Color.rgb(248, 165, 160)};
        private static final int[] BEADS = {Color.rgb(250, 250, 245), Color.rgb(255, 202, 40), Color.rgb(129, 212, 250)};

        /** 走马灯格子里的小图：画在 (0,0) 为中心、边长 size 像素的格子里。 */
        private void drawIcon(Canvas c, int ct, int i, int v, float size, int alpha) {
            if (ct == CAM) {
                String[] icons = {"📷", "📒", "🎲"};
                text.setTextSize(size * 0.55f);
                text.setColor(Color.argb(alpha, 0, 0, 0));
                c.drawText(icons[i], 0, size * 0.19f, text);
                return;
            }
            if (ct == BG) {
                c.save();
                float k = size / 900f;
                c.scale(k, k);
                c.translate(-800, -450);
                drawBackground(c, i, v, false, time);
                c.restore();
                return;
            }
            if (i == 0 && ct != FRIEND) {   // “不穿”：一个淡淡的禁止符号
                line.setStrokeWidth(size * 0.06f);
                line.setColor(Color.argb(alpha * 140 / 255, 120, 120, 120));
                c.drawCircle(0, 0, size * 0.28f, line);
                c.drawLine(-size * 0.2f, size * 0.2f, size * 0.2f, -size * 0.2f, line);
                return;
            }
            float fx = 0, fy, k;
            switch (ct) {
                case FRIEND: fy = -400; k = 0.33f; break;
                case HAT: fy = i == 2 ? -540 : (i == 5 ? -560 : -505); k = i == 2 || i == 5 ? 0.42f : 0.5f; break;
                case TOP: fy = i == 7 || i == 5 ? -170 : -195; k = i == 7 || i == 5 ? 0.42f : 0.48f; break;
                case BOTTOM: fy = -80; k = 0.55f; break;
                case SHOES: fy = -20; k = 0.75f; break;
                case GLASSES: fy = -385; k = 0.6f; break;
                default: {
                    k = 0.62f; fy = -236;
                    if (i == 4) { fx = 150; fy = -330; k = 0.3f; }
                    else if (i == 5) { fx = 125; fy = -200; k = 0.45f; }
                    else if (i == 6) { fy = -170; k = 0.36f; }
                    else if (i == 7) { fy = -230; k = 0.34f; }
                    else if (i == 8) { fx = 125; fy = -205; k = 0.5f; }
                    else if (i == 2) k = 0.9f;
                }
            }
            c.save();
            c.scale(size / 140f * k, size / 140f * k);
            c.translate(-fx, -fy);
            int saveA = paint.getAlpha();
            inkOn(2 * 2.6f * s / (size / 140f * k));   // 小图也描一圈深色边
            drawIconItem(c, ct, i, v);
            inkOff();
            drawIconItem(c, ct, i, v);
            paint.setAlpha(saveA);
            c.restore();
        }

        private void drawIconItem(Canvas c, int ct, int i, int v) {
            if (ct == FRIEND) drawHead(c, i, FUR[i][v % 3], false);
            else if (ct == HAT) drawHat(c, i, v);
            else if (ct == TOP) { drawTop(c, i, v); drawSleeve(c, i, v, -80, -235, 22); drawSleeve(c, i, v, 80, -235, -22); }
            else if (ct == BOTTOM) { drawBottom(c, i, v, true); drawBottomOverlay(c, i, v); }
            else if (ct == SHOES) drawShoes(c, i, v);
            else if (ct == GLASSES) drawGlasses(c, i, v);
            else drawAccIcon(c, i, v);
        }

        /** 描边模式：所有形状都画成深色并往外扩一圈；再正常画一遍盖上去，就只剩外面一圈描边。 */
        private void inkOn(float w) {
            inkPass = true;
            paint.setColorFilter(inkFilter);
            line.setColorFilter(inkFilter);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(w);
        }

        private void inkOff() {
            inkPass = false;
            paint.setColorFilter(null);
            line.setColorFilter(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeWidth(0);
        }

        private void drawCharInked(Canvas c, int[] it, int[] v, boolean live, float w) {
            inkOn(w);
            drawChar(c, it, v, live);
            inkOff();
            drawChar(c, it, v, live);
        }

        /** 正常画的时候给盖在身体上的部件（胳膊、头）也描一圈边。 */
        private void olRect(Canvas c, float rad) { if (!inkPass) c.drawRoundRect(rect, rad, rad, olP); }

        // ------------------------------------------------------------ 角色

        /**
         * 画整个角色。坐标：脚底中间是 (0,0)，往上是负数，头顶大约 -490。
         * live = 舞台上的（会眨眼、挥手），否则是相册里的静止样子。
         */
        private void drawChar(Canvas c, int[] it, int[] v, boolean live) {
            int sp = it[FRIEND], fur = FUR[sp][v[FRIEND] % 3];
            int acc = it[ACC];
            float wave = 0;
            if (live && waveT < 1.4f) {
                float in = easeOutCubic(waveT / 0.25f), out = 1 - easeInCubic((waveT - 1.1f) / 0.3f);
                wave = in * out;
            }
            float sway = live ? (float) Math.sin(time * 1.8) * 3 : 0;
            float la = 22 + sway;
            float ra = -22 - sway - wave * (128 + 20 * (float) Math.sin(waveT * 14));
            // 1. 后面的配饰：披风、翅膀
            if (acc == 6) drawCape(c, v[ACC]);
            if (acc == 7) drawWings(c, v[ACC], live);
            // 2. 腿、脚、鞋
            paint.setColor(fur);
            rect.set(-70, -118, -18, -12); c.drawRoundRect(rect, 24, 24, paint);
            rect.set(18, -118, 70, -12); c.drawRoundRect(rect, 24, 24, paint);
            rect.set(-90, -32, -6, 6); c.drawOval(rect, paint);
            rect.set(6, -32, 90, 6); c.drawOval(rect, paint);
            drawShoes(c, it[SHOES], v[SHOES]);
            // 3. 身体、肚皮
            paint.setColor(fur);
            c.drawPath(bodyPath, paint);
            paint.setColor(light(fur));
            rect.set(-58, -240, 58, -95); c.drawOval(rect, paint);
            // 4. 裤裙、上衣、背带、脖子上的配饰
            drawBottom(c, it[BOTTOM], v[BOTTOM], false);
            drawTop(c, it[TOP], v[TOP]);
            drawBottomOverlay(c, it[BOTTOM], v[BOTTOM]);
            if (!inkPass) { shade.setShader(bodyShade); c.drawPath(bodyPath, shade); }   // 身体（连衣服）上亮下暗
            if (acc == 1) drawScarf(c, v[ACC]);
            if (acc == 2) drawBowtie(c, v[ACC]);
            if (acc == 3) drawNecklace(c, v[ACC]);
            // 5. 胳膊（袖子跟着上衣），右手拿东西
            drawArm(c, -80, -235, la, fur, it[TOP], v[TOP]);
            drawArm(c, 80, -235, ra, fur, it[TOP], v[TOP]);
            double rr = Math.toRadians(ra);
            float hx = 80 - 100 * (float) Math.sin(rr), hy = -235 + 100 * (float) Math.cos(rr);
            if (acc == 4) drawBalloon(c, hx, hy, v[ACC], live);
            if (acc == 5) drawWand(c, hx, hy, ra, v[ACC]);
            if (acc == 8) drawLollipop(c, hx, hy, ra, v[ACC]);
            // 6. 头、眼镜、帽子
            drawHead(c, sp, fur, live);
            drawGlasses(c, it[GLASSES], v[GLASSES]);
            drawHat(c, it[HAT], v[HAT]);
        }

        private void drawArm(Canvas c, float sx, float sy, float deg, int fur, int top, int tv) {
            c.save();
            c.translate(sx, sy);
            c.rotate(deg);
            if (!inkPass) c.drawCircle(0, 104, 23, olP);
            paint.setColor(fur);
            rect.set(-21, -14, 21, 110); olRect(c, 21); c.drawRoundRect(rect, 21, 21, paint);
            int sl = sleeveLen(top);
            if (sl > 0) {
                int col = topColor(top, tv);
                paint.setColor(col);
                rect.set(-24, -18, 24, sl); olRect(c, 22); c.drawRoundRect(rect, 22, 22, paint);
                paint.setColor(dark(col));
                rect.set(-24, sl - 12, 24, sl); c.drawRoundRect(rect, 6, 6, paint);
            } else if (top == 7) {   // 连衣裙：泡泡袖
                paint.setColor(topColor(top, tv));
                if (!inkPass) c.drawCircle(0, 4, 30, olP);
                c.drawCircle(0, 4, 30, paint);
            }
            paint.setColor(light(fur));
            c.drawCircle(0, 104, 23, paint);
            c.restore();
        }

        /** 只画袖子（走马灯小图用）。 */
        private void drawSleeve(Canvas c, int top, int tv, float sx, float sy, float deg) {
            int sl = sleeveLen(top);
            c.save();
            c.translate(sx, sy);
            c.rotate(deg);
            paint.setColor(topColor(top, tv));
            if (sl > 0) { rect.set(-24, -18, 24, sl); c.drawRoundRect(rect, 22, 22, paint); }
            else if (top == 7) c.drawCircle(0, 4, 30, paint);
            c.restore();
        }

        private static int sleeveLen(int top) {
            switch (top) {
                case 1: case 2: case 6: return 46;
                case 3: case 4: case 5: return 92;
                default: return 0;
            }
        }

        private static int topColor(int top, int v) { return top == 5 ? CLOTH[(v + 1) % 6] : cloth(top, v); }

        private void drawHead(Canvas c, int sp, int fur, boolean live) {
            float hx = 0, hy = -370;
            int lt = light(fur), dk = dark(fur);
            // 耳朵
            if (sp == 0) {
                paint.setColor(fur);
                c.drawCircle(-82, -462, 38, paint); c.drawCircle(82, -462, 38, paint);
                paint.setColor(lt);
                c.drawCircle(-82, -462, 20, paint); c.drawCircle(82, -462, 20, paint);
            } else if (sp == 1) {
                for (int side = -1; side <= 1; side += 2) {
                    c.save();
                    c.rotate(side * 9, side * 44, -455);
                    paint.setColor(fur);
                    rect.set(side * 44 - 27, -612, side * 44 + 27, -430); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(248, 187, 208));
                    rect.set(side * 44 - 13, -590, side * 44 + 13, -460); c.drawOval(rect, paint);
                    c.restore();
                }
            } else if (sp == 3) {   // 小牛：先画牛角，再画往两边伸的耳朵
                for (int side = -1; side <= 1; side += 2) {
                    p1.rewind();
                    p1.moveTo(side * 30, -470);
                    p1.quadTo(side * 34, -526, side * 74, -538);
                    p1.quadTo(side * 64, -506, side * 70, -466);
                    p1.close();
                    paint.setColor(Color.rgb(246, 230, 194));
                    c.drawPath(p1, paint);
                    c.save();
                    c.rotate(side * 22, side * 124, -428);
                    paint.setColor(fur);
                    rect.set(side * 124 - 40, -448, side * 124 + 40, -408); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(248, 187, 208));
                    rect.set(side * 124 - 24, -438, side * 124 + 24, -418); c.drawOval(rect, paint);
                    c.restore();
                }
            } else {
                for (int side = -1; side <= 1; side += 2) {
                    p1.rewind();
                    p1.moveTo(side * 108, -420); p1.lineTo(side * 96, -530); p1.lineTo(side * 28, -478); p1.close();
                    paint.setColor(fur);
                    c.drawPath(p1, paint);
                    p1.rewind();
                    p1.moveTo(side * 96, -440); p1.lineTo(side * 90, -505); p1.lineTo(side * 50, -476); p1.close();
                    paint.setColor(Color.rgb(248, 187, 208));
                    c.drawPath(p1, paint);
                }
            }
            if (!inkPass) c.drawCircle(hx, hy, 118, olP);
            paint.setColor(fur);
            c.drawCircle(hx, hy, 118, paint);
            if (!inkPass) {   // 上亮下暗 + 一小块高光
                shade.setShader(headShade);
                c.drawCircle(hx, hy, 118, shade);
                paint.setColor(Color.argb(80, 255, 255, 255));
                rect.set(-74, -462, -30, -444); c.drawOval(rect, paint);
            }
            if (sp == 3) {   // 小牛脸上的花斑：浅色毛配深色斑，棕色毛配深棕斑
                paint.setColor(Color.red(fur) > 235 ? Color.rgb(74, 64, 62) : dk);
                rect.set(8, -430, 86, -356); c.drawOval(rect, paint);
                c.drawCircle(-74, -430, 19, paint);
                c.drawCircle(-50, -462, 11, paint);
            }
            if (sp == 2) {   // 小猫额头上的花纹
                line.setStrokeWidth(9);
                line.setColor(dk);
                c.drawLine(0, -478, 0, -446, line);
                c.drawLine(-28, -470, -22, -446, line);
                c.drawLine(28, -470, 22, -446, line);
            }
            float blink = 0;
            if (live && blinkT < 0.18f) blink = (float) Math.sin(blinkT / 0.18f * Math.PI);
            float lx = live ? lookX : 0, ly = live ? lookY : 0;
            // 嘴巴周围、鼻子、嘴
            boolean happy = live && happyT < 1.2f;
            if (sp == 0) {
                paint.setColor(lt);
                rect.set(-46, -366, 46, -298); c.drawOval(rect, paint);
                paint.setColor(INK);
                rect.set(-15, -360, 15, -340); c.drawOval(rect, paint);
            } else if (sp == 1) {
                paint.setColor(lt);
                c.drawCircle(-15, -332, 19, paint); c.drawCircle(15, -332, 19, paint);
                paint.setColor(Color.rgb(240, 98, 146));
                rect.set(-11, -356, 11, -340); c.drawOval(rect, paint);
                if (!happy) {
                    paint.setColor(Color.WHITE);
                    rect.set(-7, -324, 7, -310); c.drawRoundRect(rect, 3, 3, paint);
                }
            } else if (sp == 3) {   // 小牛：粉色大鼻头，两个鼻孔
                paint.setColor(Color.rgb(246, 196, 186));
                rect.set(-76, -352, 76, -282); c.drawOval(rect, paint);
                paint.setColor(Color.rgb(172, 104, 100));
                rect.set(-50, -328, -38, -312); c.drawOval(rect, paint);
                rect.set(38, -328, 50, -312); c.drawOval(rect, paint);
            } else {
                paint.setColor(lt);
                rect.set(-38, -360, 38, -308); c.drawOval(rect, paint);
                p1.rewind();
                p1.moveTo(-11, -354); p1.lineTo(11, -354); p1.lineTo(0, -341); p1.close();
                paint.setColor(Color.rgb(240, 98, 146));
                c.drawPath(p1, paint);
                line.setStrokeWidth(3.5f);
                line.setColor(Color.argb(150, 62, 39, 35));
                c.drawLine(-42, -338, -104, -350, line); c.drawLine(-42, -328, -104, -320, line);
                c.drawLine(42, -338, 104, -350, line); c.drawLine(42, -328, 104, -320, line);
            }
            // 眼睛、眉毛、嘴：和共享角色库用同一套五官（会眨眼、会看来看去）
            if (!inkPass) {
                int mood = !live ? Toon.CALM : flashT < 0.5f ? Toon.WOW : happy ? Toon.JOY : waveT < 1.4f ? Toon.EXCITED : Toon.CALM;
                Toon.Face.draw(c, faceP, faceRect, lx * 0.6f, -372.6f + ly * 0.6f, 100, mood, 1 - blink, 1, time, INK,
                        Math.max(-1, Math.min(1, lx / 5f)));
            }
        }

        // ------------------------------------------------------------ 衣服

        private void drawTop(Canvas c, int i, int v) {
            if (i == 0) return;
            int col = topColor(i, v), dk = dark(col), lt = light(col);
            if (i == 4 || i == 5) {   // 毛衣、雨衣：长一点，盖住整个身体
                paint.setColor(col);
                c.drawPath(bodyPath, paint);
            } else if (i == 7) {   // 连衣裙：上身 + 往外张开的裙摆
                paint.setColor(col);
                c.drawPath(topShort, paint);
                p1.rewind();
                p1.moveTo(-82, -128); p1.lineTo(82, -128); p1.lineTo(132, -32);
                p1.quadTo(0, -6, -132, -32); p1.close();
                c.drawPath(p1, paint);
                paint.setColor(lt);
                for (int k = -2; k <= 2; k++) c.drawCircle(k * 48, -36 + Math.abs(k) * 3, 9, paint);
                paint.setColor(dk);
                rect.set(-84, -134, 84, -118); c.drawRoundRect(rect, 8, 8, paint);
                return;
            } else {
                paint.setColor(col);
                c.drawPath(topShort, paint);
            }
            // 细节
            c.save();
            c.clipPath(i == 4 || i == 5 ? bodyPath : topShort);
            switch (i) {
                case 2:   // 条纹衫
                    paint.setColor(Color.argb(220, 255, 255, 255));
                    for (float y = -270; y < -110; y += 34) { rect.set(-100, y, 100, y + 13); c.drawRect(rect, paint); }
                    break;
                case 3:   // 连帽衫：口袋 + 帽绳
                    paint.setColor(dk);
                    rect.set(-52, -178, 52, -128); c.drawRoundRect(rect, 14, 14, paint);
                    line.setStrokeWidth(5); line.setColor(Color.WHITE);
                    c.drawLine(-16, -270, -20, -215, line); c.drawLine(16, -270, 20, -215, line);
                    break;
                case 4:   // 毛衣：胸前一颗爱心 + 罗纹下摆
                    heart(c, 0, -190, 30, Color.WHITE);
                    paint.setColor(dk);
                    rect.set(-100, -92, 100, -60); c.drawRect(rect, paint);
                    break;
                case 5:   // 雨衣：扣子
                    paint.setColor(dk);
                    rect.set(-3, -270, 3, -70); c.drawRect(rect, paint);
                    paint.setColor(Color.WHITE);
                    for (int k = 0; k < 4; k++) c.drawCircle(16, -240 + k * 44, 8, paint);
                    break;
                case 6:   // 星星 T 恤
                    star(c, 0, -190, 34, Color.rgb(255, 235, 59));
                    break;
            }
            c.restore();
            // 领口
            paint.setColor(i == 5 ? dk : dk);
            if (i == 5) {   // 雨衣的翻领
                p1.rewind(); p1.moveTo(-50, -276); p1.lineTo(0, -246); p1.lineTo(-20, -226); p1.close(); c.drawPath(p1, paint);
                p1.rewind(); p1.moveTo(50, -276); p1.lineTo(0, -246); p1.lineTo(20, -226); p1.close(); c.drawPath(p1, paint);
            } else if (i == 3) {   // 帽子搭在脖子后面
                rect.set(-70, -296, 70, -250); c.drawRoundRect(rect, 24, 24, paint);
            } else {
                rect.set(-34, -292, 34, -262);
                c.drawArc(rect, 0, 180, true, paint);
            }
        }

        private void drawBottom(Canvas c, int i, int v, boolean icon) {
            if (i == 0) return;
            int col = cloth(i, v), dk = dark(col), lt = light(col);
            paint.setColor(col);
            switch (i) {
                case 1:   // 短裤
                    c.drawPath(lowerBody, paint);
                    rect.set(-74, -122, -14, -66); c.drawRoundRect(rect, 12, 12, paint);
                    rect.set(14, -122, 74, -66); c.drawRoundRect(rect, 12, 12, paint);
                    break;
                case 2: case 7:   // 长裤、条纹长裤
                    c.drawPath(lowerBody, paint);
                    rect.set(-74, -122, -14, -24); c.drawRoundRect(rect, 14, 14, paint);
                    rect.set(14, -122, 74, -24); c.drawRoundRect(rect, 14, 14, paint);
                    paint.setColor(dk);
                    rect.set(-74, -38, -14, -24); c.drawRoundRect(rect, 6, 6, paint);
                    rect.set(14, -38, 74, -24); c.drawRoundRect(rect, 6, 6, paint);
                    if (i == 7) {
                        paint.setColor(Color.argb(200, 255, 255, 255));
                        for (float y = -110; y < -40; y += 26) {
                            rect.set(-74, y, -14, y + 9); c.drawRect(rect, paint);
                            rect.set(14, y, 74, y + 9); c.drawRect(rect, paint);
                        }
                    }
                    break;
                case 3: case 4: {   // 裙子、波点裙
                    c.drawPath(lowerBody, paint);
                    p1.rewind();
                    p1.moveTo(-88, -128); p1.lineTo(88, -128); p1.lineTo(122, -52);
                    p1.quadTo(0, -34, -122, -52); p1.close();
                    c.drawPath(p1, paint);
                    if (i == 4) {
                        paint.setColor(Color.WHITE);
                        for (int k = 0; k < 7; k++) c.drawCircle(-80 + k * 27, k % 2 == 0 ? -100 : -72, 8, paint);
                    } else {
                        line.setStrokeWidth(4); line.setColor(dk);
                        for (int k = -2; k <= 2; k++) c.drawLine(k * 22, -124, k * 38, -48, line);
                    }
                    break;
                }
                case 5:   // 背带裤（裤子部分，前面的背带在上衣后面再画）
                    c.drawPath(lowerBody, paint);
                    rect.set(-74, -122, -14, -24); c.drawRoundRect(rect, 14, 14, paint);
                    rect.set(14, -122, 74, -24); c.drawRoundRect(rect, 14, 14, paint);
                    paint.setColor(dk);
                    rect.set(-74, -40, -14, -24); c.drawRoundRect(rect, 6, 6, paint);
                    rect.set(14, -40, 74, -24); c.drawRoundRect(rect, 6, 6, paint);
                    break;
                case 6:   // 蓬蓬纱裙：一圈一圈的小波浪
                    for (int layer = 0; layer < 2; layer++) {
                        paint.setColor(layer == 0 ? lt : col);
                        float yy = layer == 0 ? -78 : -96, r = layer == 0 ? 24 : 22;
                        for (int k = -5; k <= 5; k++) c.drawCircle(k * 21, yy + (k % 2 == 0 ? 0 : 6), r, paint);
                    }
                    paint.setColor(dk);
                    rect.set(-92, -132, 92, -114); c.drawRoundRect(rect, 9, 9, paint);
                    break;
            }
        }

        private void drawBottomOverlay(Canvas c, int i, int v) {
            if (i != 5) return;
            int col = cloth(i, v), dk = dark(col);
            paint.setColor(col);
            rect.set(-46, -212, 46, -118); c.drawRoundRect(rect, 10, 10, paint);
            line.setStrokeWidth(13); line.setColor(col);
            c.drawLine(-40, -206, -64, -270, line);
            c.drawLine(40, -206, 64, -270, line);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(-36, -200, 8, paint); c.drawCircle(36, -200, 8, paint);
            paint.setColor(dk);
            rect.set(-22, -190, 22, -158); c.drawRoundRect(rect, 6, 6, paint);
        }

        private void drawShoes(Canvas c, int i, int v) {
            if (i == 0) return;
            int col = cloth(i, v), dk = dark(col), lt = light(col);
            for (int side = -1; side <= 1; side += 2) {
                float fx = side * 48;
                switch (i) {
                    case 1:   // 运动鞋
                        paint.setColor(col);
                        rect.set(fx - 46, -40, fx + 46, 4); c.drawRoundRect(rect, 22, 22, paint);
                        paint.setColor(Color.WHITE);
                        rect.set(fx - 46, -8, fx + 46, 6); c.drawRoundRect(rect, 7, 7, paint);
                        line.setStrokeWidth(4); line.setColor(Color.WHITE);
                        c.drawLine(fx - 12, -34, fx + 8, -24, line); c.drawLine(fx - 4, -38, fx + 16, -28, line);
                        break;
                    case 2:   // 小靴子
                        paint.setColor(col);
                        rect.set(fx - 30, -78, fx + 30, -10); c.drawRoundRect(rect, 12, 12, paint);
                        rect.set(fx - 44, -36, fx + 44, 4); c.drawRoundRect(rect, 20, 20, paint);
                        paint.setColor(lt);
                        rect.set(fx - 32, -84, fx + 32, -66); c.drawRoundRect(rect, 9, 9, paint);
                        break;
                    case 3:   // 雨靴：高高的，上面有个圆点
                        paint.setColor(col);
                        rect.set(fx - 32, -104, fx + 32, -10); c.drawRoundRect(rect, 14, 14, paint);
                        rect.set(fx - 44, -34, fx + 44, 4); c.drawRoundRect(rect, 18, 18, paint);
                        paint.setColor(Color.argb(170, 255, 255, 255));
                        c.drawCircle(fx + side * 10, -72, 9, paint);
                        break;
                    case 4:   // 凉鞋
                        paint.setColor(dk);
                        rect.set(fx - 46, -6, fx + 46, 6); c.drawRoundRect(rect, 6, 6, paint);
                        line.setStrokeWidth(9); line.setColor(col);
                        c.drawLine(fx - 30, -4, fx + 26, -26, line); c.drawLine(fx + 30, -4, fx - 26, -26, line);
                        break;
                    case 5:   // 平底鞋 + 蝴蝶结
                        paint.setColor(col);
                        rect.set(fx - 44, -26, fx + 44, 4); c.drawRoundRect(rect, 15, 15, paint);
                        p1.rewind();
                        p1.moveTo(fx, -22); p1.lineTo(fx - 18, -34); p1.lineTo(fx - 18, -10); p1.close();
                        p1.moveTo(fx, -22); p1.lineTo(fx + 18, -34); p1.lineTo(fx + 18, -10); p1.close();
                        paint.setColor(lt);
                        c.drawPath(p1, paint);
                        c.drawCircle(fx, -22, 6, paint);
                        break;
                    case 6:   // 毛绒拖鞋：圆滚滚的，带两只小耳朵
                        paint.setColor(lt);
                        c.drawCircle(fx - 18, -38, 12, paint); c.drawCircle(fx + 18, -38, 12, paint);
                        paint.setColor(col);
                        rect.set(fx - 48, -42, fx + 48, 6); c.drawOval(rect, paint);
                        paint.setColor(INK);
                        c.drawCircle(fx - 12, -22, 4, paint); c.drawCircle(fx + 12, -22, 4, paint);
                        break;
                }
            }
        }

        private void drawGlasses(Canvas c, int i, int v) {
            if (i == 0) return;
            int col = cloth(i, v);
            line.setColor(col);
            line.setStrokeWidth(7);
            float ey = -385;
            switch (i) {
                case 1:   // 圆眼镜
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    c.drawCircle(-44, ey, 30, paint); c.drawCircle(44, ey, 30, paint);
                    c.drawCircle(-44, ey, 30, line); c.drawCircle(44, ey, 30, line);
                    c.drawLine(-14, ey - 4, 14, ey - 4, line);
                    break;
                case 2:   // 方眼镜
                    paint.setColor(Color.argb(60, 255, 255, 255));
                    rect.set(-78, ey - 26, -12, ey + 24); c.drawRoundRect(rect, 10, 10, paint); c.drawRoundRect(rect, 10, 10, line);
                    rect.set(12, ey - 26, 78, ey + 24); c.drawRoundRect(rect, 10, 10, paint); c.drawRoundRect(rect, 10, 10, line);
                    c.drawLine(-12, ey - 6, 12, ey - 6, line);
                    break;
                case 3:   // 墨镜
                    paint.setColor(Color.rgb(38, 50, 56));
                    rect.set(-82, ey - 24, -10, ey + 26); c.drawRoundRect(rect, 22, 22, paint);
                    rect.set(10, ey - 24, 82, ey + 26); c.drawRoundRect(rect, 22, 22, paint);
                    line.setStrokeWidth(6);
                    rect.set(-82, ey - 24, -10, ey + 26); c.drawRoundRect(rect, 22, 22, line);
                    rect.set(10, ey - 24, 82, ey + 26); c.drawRoundRect(rect, 22, 22, line);
                    c.drawLine(-10, ey - 8, 10, ey - 8, line);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    rect.set(-68, ey - 16, -48, ey - 6); c.drawOval(rect, paint);
                    rect.set(24, ey - 16, 44, ey - 6); c.drawOval(rect, paint);
                    break;
                case 4:   // 爱心眼镜
                    heart(c, -44, ey + 4, 34, (col & 0x00FFFFFF) | 0xB4000000);
                    heart(c, 44, ey + 4, 34, (col & 0x00FFFFFF) | 0xB4000000);
                    c.drawLine(-14, ey - 8, 14, ey - 8, line);
                    break;
                case 5:   // 星星眼镜
                    star(c, -46, ey, 40, (col & 0x00FFFFFF) | 0xB4000000);
                    star(c, 46, ey, 40, (col & 0x00FFFFFF) | 0xB4000000);
                    c.drawLine(-12, ey - 4, 12, ey - 4, line);
                    break;
                case 6:   // 游泳镜：一根带子绕过头
                    paint.setColor(col);
                    rect.set(-120, ey - 12, 120, ey + 10); c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(Color.argb(150, 178, 235, 242));
                    c.drawCircle(-44, ey, 32, paint); c.drawCircle(44, ey, 32, paint);
                    line.setStrokeWidth(9);
                    c.drawCircle(-44, ey, 32, line); c.drawCircle(44, ey, 32, line);
                    break;
            }
        }

        private void drawHat(Canvas c, int i, int v) {
            if (i == 0) return;
            int col = i == 3 ? CROWN[v % 3] : (i == 8 ? Color.WHITE : cloth(i, v));
            int dk = dark(col), lt = light(col);
            switch (i) {
                case 1:   // 棒球帽
                    paint.setColor(col);
                    rect.set(-112, -560, 112, -410); c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(dk);
                    rect.set(-30, -500, 170, -470); c.drawRoundRect(rect, 16, 16, paint);
                    paint.setColor(lt);
                    c.drawCircle(0, -556, 10, paint);
                    break;
                case 2: {   // 派对尖帽（歪一点）
                    c.save();
                    c.rotate(12, 0, -480);
                    p1.rewind(); p1.moveTo(-64, -470); p1.lineTo(64, -470); p1.lineTo(0, -650); p1.close();
                    paint.setColor(col);
                    c.drawPath(p1, paint);
                    c.save();
                    c.clipPath(p1);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(-20, -500, 10, paint); c.drawCircle(22, -530, 10, paint); c.drawCircle(-4, -580, 9, paint);
                    c.restore();
                    paint.setColor(Color.rgb(255, 213, 79));
                    c.drawCircle(0, -652, 18, paint);
                    paint.setColor(lt);
                    rect.set(-68, -482, 68, -462); c.drawRoundRect(rect, 10, 10, paint);
                    c.restore();
                    break;
                }
                case 3: {   // 皇冠
                    p1.rewind();
                    p1.moveTo(-82, -470); p1.lineTo(-92, -560); p1.lineTo(-46, -515); p1.lineTo(0, -580);
                    p1.lineTo(46, -515); p1.lineTo(92, -560); p1.lineTo(82, -470); p1.close();
                    paint.setColor(col);
                    c.drawPath(p1, paint);
                    paint.setColor(dk);
                    rect.set(-84, -486, 84, -466); c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(229, 57, 53)); c.drawCircle(0, -520, 12, paint);
                    paint.setColor(Color.rgb(30, 136, 229)); c.drawCircle(-50, -498, 9, paint);
                    paint.setColor(Color.rgb(67, 160, 71)); c.drawCircle(50, -498, 9, paint);
                    paint.setColor(lt);
                    c.drawCircle(-92, -562, 8, paint); c.drawCircle(0, -582, 8, paint); c.drawCircle(92, -562, 8, paint);
                    break;
                }
                case 4:   // 毛线帽 + 毛球
                    paint.setColor(col);
                    rect.set(-114, -575, 114, -405); c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(dk);
                    rect.set(-118, -500, 118, -462); c.drawRoundRect(rect, 18, 18, paint);
                    paint.setColor(Color.WHITE);
                    c.drawCircle(0, -578, 26, paint);
                    break;
                case 5:   // 高礼帽
                    paint.setColor(col);
                    rect.set(-120, -486, 120, -452); c.drawOval(rect, paint);
                    rect.set(-66, -620, 66, -466); c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(lt);
                    rect.set(-66, -510, 66, -486); c.drawRect(rect, paint);
                    break;
                case 6:   // 花环
                    for (int k = 0; k < 7; k++) {
                        double a = Math.toRadians(200 + k * 140 / 6.0);
                        float fx = (float) Math.cos(a) * 112, fy = -370 + (float) Math.sin(a) * 112;
                        paint.setColor(Color.rgb(102, 187, 106));
                        rect.set(fx - 18, fy - 6, fx + 18, fy + 10); c.drawOval(rect, paint);
                        int pc = k % 2 == 0 ? col : light(col);
                        for (int p = 0; p < 5; p++) {
                            double pa = p * Math.PI * 2 / 5;
                            paint.setColor(pc);
                            c.drawCircle(fx + (float) Math.cos(pa) * 12, fy + (float) Math.sin(pa) * 12, 10, paint);
                        }
                        paint.setColor(Color.rgb(255, 213, 79));
                        c.drawCircle(fx, fy, 7, paint);
                    }
                    break;
                case 7: {   // 大蝴蝶结（歪在一边）
                    float bx = 62, by = -470;
                    p1.rewind();
                    p1.moveTo(bx, by); p1.lineTo(bx - 58, by - 44); p1.lineTo(bx - 58, by + 38); p1.close();
                    p1.moveTo(bx, by); p1.lineTo(bx + 58, by - 44); p1.lineTo(bx + 58, by + 38); p1.close();
                    paint.setColor(col);
                    c.drawPath(p1, paint);
                    paint.setColor(dk);
                    c.drawCircle(bx, by, 16, paint);
                    break;
                }
                case 8:   // 厨师帽
                    paint.setColor(Color.WHITE);
                    c.drawCircle(-50, -560, 42, paint); c.drawCircle(0, -585, 48, paint); c.drawCircle(50, -560, 42, paint);
                    rect.set(-80, -560, 80, -470); c.drawRoundRect(rect, 12, 12, paint);
                    paint.setColor(Color.rgb(224, 224, 224));
                    rect.set(-82, -500, 82, -470); c.drawRoundRect(rect, 10, 10, paint);
                    break;
            }
        }

        // ------------------------------------------------------------ 配饰

        private void drawScarf(Canvas c, int v) {
            int col = cloth(1, v), dk = dark(col);
            paint.setColor(col);
            rect.set(-84, -266, 84, -226); c.drawRoundRect(rect, 20, 20, paint);
            c.save();
            c.rotate(-8, 40, -236);
            rect.set(26, -246, 66, -132); c.drawRoundRect(rect, 12, 12, paint);
            paint.setColor(dk);
            for (int k = 0; k < 3; k++) { rect.set(26, -210 + k * 26, 66, -200 + k * 26); c.drawRect(rect, paint); }
            c.restore();
            paint.setColor(dk);
            for (int k = -2; k <= 2; k++) { rect.set(k * 30 - 6, -264, k * 30 + 6, -228); c.drawRect(rect, paint); }
        }

        private void drawBowtie(Canvas c, int v) {
            int col = cloth(2, v);
            p1.rewind();
            p1.moveTo(0, -238); p1.lineTo(-44, -262); p1.lineTo(-44, -212); p1.close();
            p1.moveTo(0, -238); p1.lineTo(44, -262); p1.lineTo(44, -212); p1.close();
            paint.setColor(col);
            c.drawPath(p1, paint);
            paint.setColor(dark(col));
            c.drawCircle(0, -238, 12, paint);
        }

        private void drawNecklace(Canvas c, int v) {
            int col = BEADS[v % 3];
            for (int k = 0; k <= 10; k++) {
                double a = Math.toRadians(15 + k * 15);
                float bx = (float) Math.cos(a) * 66, by = -268 + (float) Math.sin(a) * 42;
                paint.setColor(v == 2 ? CLOTH[k % 6] : col);
                c.drawCircle(bx, by, 9, paint);
                paint.setColor(Color.argb(140, 255, 255, 255));
                c.drawCircle(bx - 3, by - 3, 3, paint);
            }
        }

        private void drawCape(Canvas c, int v) {
            int col = cloth(6, v);
            p1.rewind();
            p1.moveTo(-70, -282); p1.lineTo(70, -282); p1.lineTo(150, -30);
            p1.quadTo(0, 0, -150, -30); p1.close();
            paint.setColor(dark(col));
            c.drawPath(p1, paint);
            paint.setColor(col);
            p2.rewind();
            p2.moveTo(-70, -282); p2.lineTo(70, -282); p2.lineTo(120, -60);
            p2.quadTo(0, -36, -120, -60); p2.close();
            c.drawPath(p2, paint);
            paint.setColor(Color.rgb(255, 213, 79));
            c.drawCircle(-52, -276, 12, paint); c.drawCircle(52, -276, 12, paint);
        }

        private void drawWings(Canvas c, int v, boolean live) {
            int col = cloth(7, v);
            float flap = live ? (float) Math.sin(time * 5) * 6 : 0;
            for (int side = -1; side <= 1; side += 2) {
                c.save();
                c.rotate(side * (18 + flap), side * 40, -220);
                paint.setColor(col);
                rect.set(side > 0 ? 40 : -210, -340, side > 0 ? 210 : -40, -200); c.drawOval(rect, paint);
                paint.setColor(light(col));
                rect.set(side > 0 ? 40 : -170, -220, side > 0 ? 170 : -40, -120); c.drawOval(rect, paint);
                paint.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(side * 140, -275, 18, paint);
                c.restore();
            }
        }

        private void drawBalloon(Canvas c, float hx, float hy, int v, boolean live) {
            int col = cloth(4, v);
            float bob = live ? (float) Math.sin(time * 2) * 8 : 0;
            float bx = hx + 40, by = hy - 250 + bob;
            line.setStrokeWidth(3);
            line.setColor(Color.argb(200, 90, 90, 90));
            p1.rewind();
            p1.moveTo(hx, hy);
            p1.quadTo(hx + 40, hy - 120, bx, by + 60);
            c.drawPath(p1, line);
            paint.setColor(col);
            rect.set(bx - 50, by - 60, bx + 50, by + 60); c.drawOval(rect, paint);
            p1.rewind(); p1.moveTo(bx, by + 56); p1.lineTo(bx - 10, by + 72); p1.lineTo(bx + 10, by + 72); p1.close();
            c.drawPath(p1, paint);
            paint.setColor(Color.argb(120, 255, 255, 255));
            rect.set(bx - 30, by - 42, bx - 12, by - 14); c.drawOval(rect, paint);
        }

        private void drawWand(Canvas c, float hx, float hy, float deg, int v) {
            c.save();
            c.translate(hx, hy);
            c.rotate(deg + 222);
            paint.setColor(Color.rgb(121, 85, 72));
            rect.set(-6, 0, 6, 110); c.drawRoundRect(rect, 6, 6, paint);
            star(c, 0, 128, 34, cloth(5, v));
            paint.setColor(Color.argb(200, 255, 255, 255));
            c.drawCircle(-10, 120, 5, paint);
            c.restore();
        }

        private void drawLollipop(Canvas c, float hx, float hy, float deg, int v) {
            c.save();
            c.translate(hx, hy);
            c.rotate(deg + 222);
            paint.setColor(Color.WHITE);
            rect.set(-5, 0, 5, 100); c.drawRoundRect(rect, 5, 5, paint);
            int col = cloth(8, v);
            paint.setColor(col);
            c.drawCircle(0, 130, 40, paint);
            line.setStrokeWidth(7); line.setColor(Color.WHITE);
            rect.set(-26, 104, 26, 156); c.drawArc(rect, 0, 270, false, line);
            rect.set(-12, 118, 12, 142); c.drawArc(rect, 90, 270, false, line);
            c.restore();
        }

        private void drawAccIcon(Canvas c, int i, int v) {
            switch (i) {
                case 1: drawScarf(c, v); break;
                case 2: drawBowtie(c, v); break;
                case 3: drawNecklace(c, v); break;
                case 4: drawBalloon(c, 119, -138, v, false); break;
                case 5: drawWand(c, 119, -138, -22, v); break;
                case 6: drawCape(c, v); break;
                case 7: drawWings(c, v, false); break;
                case 8: drawLollipop(c, 119, -138, -22, v); break;
            }
        }

        private void star(Canvas c, float cx, float cy, float r, int col) {
            p2.rewind();
            for (int i = 0; i < 10; i++) {
                double a = Math.PI / 5 * i - Math.PI / 2;
                float rr = i % 2 == 0 ? r : r * 0.45f;
                float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
                if (i == 0) p2.moveTo(x, y); else p2.lineTo(x, y);
            }
            p2.close();
            paint.setColor(col);
            c.drawPath(p2, paint);
        }

        private void heart(Canvas c, float cx, float cy, float r, int col) {
            p2.rewind();
            p2.moveTo(cx, cy + r * 0.9f);
            p2.cubicTo(cx - r * 1.4f, cy - r * 0.1f, cx - r * 0.6f, cy - r * 1.1f, cx, cy - r * 0.35f);
            p2.cubicTo(cx + r * 0.6f, cy - r * 1.1f, cx + r * 1.4f, cy - r * 0.1f, cx, cy + r * 0.9f);
            p2.close();
            paint.setColor(col);
            c.drawPath(p2, paint);
        }

        // ------------------------------------------------------------ 背景（1600×900）

        private static final int[][] SKY = {
                {Color.rgb(129, 212, 250), Color.rgb(225, 245, 254)},      // 白天
                {Color.rgb(255, 171, 145), Color.rgb(255, 236, 179)},      // 傍晚
                {Color.rgb(149, 117, 205), Color.rgb(248, 187, 208)}};     // 黄昏

        private static final int[][] TOPS = {
                {Color.rgb(26, 35, 126), Color.rgb(49, 27, 146), Color.rgb(13, 71, 161)},
                {Color.rgb(2, 136, 209), Color.rgb(0, 150, 136), Color.rgb(57, 73, 171)},
                {Color.rgb(248, 187, 208), Color.rgb(209, 196, 233), Color.rgb(255, 224, 178)},
                {Color.rgb(255, 224, 178), Color.rgb(200, 230, 201), Color.rgb(187, 222, 251)}};
        private static final int[][] BOTTOMS = {
                {Color.rgb(57, 73, 171), Color.rgb(123, 31, 162), Color.rgb(25, 118, 210)},
                {Color.rgb(1, 87, 155), Color.rgb(0, 96, 100), Color.rgb(26, 35, 126)},
                {Color.rgb(252, 228, 236), Color.rgb(237, 231, 246), Color.rgb(255, 243, 224)},
                {Color.rgb(255, 243, 224), Color.rgb(232, 245, 233), Color.rgb(227, 242, 253)}};

        private static int bgRow(int bg) { return bg == 2 ? 0 : bg == 5 ? 1 : bg == 6 ? 2 : bg == 7 ? 3 : -1; }

        private int skyTop(int bg, int v) { int r = bgRow(bg); return r < 0 ? SKY[v % 3][0] : TOPS[r][v % 3]; }

        private int skyBottom(int bg, int v) { int r = bgRow(bg); return r < 0 ? SKY[v % 3][1] : BOTTOMS[r][v % 3]; }

        /** 背景：0 草地 1 海边 2 星空 3 雪地 4 彩虹 5 海底 6 糖果乐园 7 小房间。full = 舞台大图（带渐变和动画）。 */
        private void drawBackground(Canvas c, int bg, int v, boolean full, float t) {
            int top = skyTop(bg, v), bottom = skyBottom(bg, v);
            if (full) {
                int key = bg * 10 + v % 3;
                if (key != bgKey || bgShader == null) {
                    bgShader = new LinearGradient(0, 0, 0, 900, top, bottom, Shader.TileMode.CLAMP);
                    bgKey = key;
                }
                paint.setColor(Color.WHITE);   // 先设白色再上渐变，避免透明度残留让背景变暗
                paint.setShader(bgShader);
                c.drawRect(0, 0, W, H, paint);
                paint.setShader(null);
            } else {
                paint.setColor(top);
                c.drawRect(0, 0, W, 450, paint);
                paint.setColor(bottom);
                c.drawRect(0, 450, W, H, paint);
            }
            float tt = full ? t : 0;
            switch (bg) {
                case 0: {   // 草地：太阳、云、山坡、小花
                    paint.setColor(v == 1 ? Color.rgb(255, 138, 101) : Color.rgb(255, 235, 59));
                    c.drawCircle(1380, 150, 70, paint);
                    cloud(c, 300 + (tt * 12) % 1900 - 150, 150, 1);
                    cloud(c, 900 + (tt * 8) % 1900 - 600, 230, 0.8f);
                    paint.setColor(Color.rgb(139, 195, 74));
                    c.drawCircle(300, 1150, 650, paint);
                    paint.setColor(Color.rgb(124, 179, 66));
                    c.drawCircle(1350, 1200, 700, paint);
                    for (int k = 0; k < 9; k++) flower(c, 120 + k * 170, 680 + (k % 3) * 60, CLOTH[k % 6]);
                    break;
                }
                case 1: {   // 海边：大海、浪花、沙滩、遮阳伞
                    paint.setColor(v == 1 ? Color.rgb(255, 112, 67) : Color.rgb(255, 238, 88));
                    c.drawCircle(1250, 300, 80, paint);
                    paint.setColor(Color.rgb(41, 182, 246));
                    c.drawRect(0, 420, W, 640, paint);
                    paint.setColor(Color.argb(160, 255, 255, 255));
                    for (int k = 0; k < 9; k++) {
                        float wx = (k * 200 + tt * 30) % 1800 - 100;
                        rect.set(wx, 470 + (k % 3) * 50, wx + 90, 482 + (k % 3) * 50); c.drawRoundRect(rect, 6, 6, paint);
                    }
                    paint.setColor(Color.rgb(255, 224, 130));
                    c.drawRect(0, 620, W, H, paint);
                    paint.setColor(Color.rgb(141, 110, 99));
                    rect.set(1336, 330, 1348, 720); c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(239, 83, 80));
                    rect.set(1180, 260, 1500, 420); c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.WHITE);
                    rect.set(1290, 260, 1390, 420); c.drawArc(rect, 180, 180, true, paint);
                    break;
                }
                case 2: {   // 星空：月亮、一闪一闪的星星
                    paint.setColor(Color.rgb(255, 249, 196));
                    c.drawCircle(1320, 170, 70, paint);
                    paint.setColor(top);
                    c.drawCircle(1350, 150, 60, paint);
                    for (int k = 0; k < 28; k++) {
                        float sx = (k * 263) % 1600, sy = (k * 137) % 600 + 30;
                        float tw = 0.6f + 0.4f * (float) Math.sin(tt * 3 + k);
                        star(c, sx, sy, (8 + k % 3 * 5) * tw, Color.argb((int) (200 * tw + 40), 255, 245, 157));
                    }
                    paint.setColor(Color.rgb(40, 53, 147));
                    c.drawCircle(800, 1500, 860, paint);
                    break;
                }
                case 3: {   // 雪地：雪人小树、飘落的雪花
                    paint.setColor(Color.WHITE);
                    c.drawCircle(400, 1250, 700, paint);
                    c.drawCircle(1300, 1300, 750, paint);
                    paint.setColor(Color.rgb(46, 125, 50));
                    for (int k = 0; k < 3; k++) {
                        float tx = 1250 + k * 110, ty = 520 + k * 30;
                        p1.rewind(); p1.moveTo(tx, ty - 150); p1.lineTo(tx - 60, ty); p1.lineTo(tx + 60, ty); p1.close();
                        c.drawPath(p1, paint);
                    }
                    paint.setColor(Color.WHITE);
                    c.drawCircle(240, 600, 70, paint); c.drawCircle(240, 500, 48, paint);
                    paint.setColor(Color.rgb(255, 112, 67));
                    p1.rewind(); p1.moveTo(240, 500); p1.lineTo(285, 508); p1.lineTo(240, 515); p1.close(); c.drawPath(p1, paint);
                    paint.setColor(INK);
                    c.drawCircle(226, 488, 5, paint); c.drawCircle(254, 488, 5, paint);
                    paint.setColor(Color.argb(220, 255, 255, 255));
                    for (int k = 0; k < 40; k++) {
                        float fx = (k * 97 + (float) Math.sin(tt + k) * 30) % 1600;
                        float fy = ((k * 211) % 900 + tt * (30 + k % 5 * 10)) % 900;
                        c.drawCircle(fx, fy, 5 + k % 3 * 2, paint);
                    }
                    break;
                }
                case 4: {   // 彩虹
                    int[] rb = {Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 238, 88), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(126, 87, 194)};
                    for (int k = 0; k < 6; k++) {
                        paint.setColor(rb[k]);
                        float r = 760 - k * 50;
                        rect.set(800 - r, 820 - r, 800 + r, 820 + r);
                        c.drawArc(rect, 180, 180, true, paint);
                    }
                    paint.setColor(bottom);
                    rect.set(500, 520, 1100, 1120);
                    c.drawArc(rect, 180, 180, true, paint);
                    cloud(c, 120, 760, 1.6f);
                    cloud(c, 1480, 760, 1.6f);
                    paint.setColor(Color.rgb(174, 213, 129));
                    c.drawRect(0, 790, W, H, paint);
                    break;
                }
                case 5: {   // 海底：水草、泡泡、小鱼
                    paint.setColor(Color.rgb(255, 224, 178));
                    c.drawCircle(800, 1650, 900, paint);
                    for (int k = 0; k < 7; k++) {
                        float sx = 120 + k * 230, sway = (float) Math.sin(tt * 1.5 + k) * 18;
                        line.setStrokeWidth(18);
                        line.setColor(Color.rgb(67, 160, 71));
                        p1.rewind(); p1.moveTo(sx, 900); p1.quadTo(sx + sway * 2, 760, sx + sway, 620 + (k % 3) * 40);
                        c.drawPath(p1, line);
                    }
                    paint.setColor(Color.argb(110, 255, 255, 255));
                    for (int k = 0; k < 16; k++) {
                        float bx = (k * 151) % 1600 + (float) Math.sin(tt * 2 + k) * 12;
                        float by = 900 - ((k * 173 + tt * (40 + k % 4 * 15)) % 950);
                        c.drawCircle(bx, by, 8 + k % 4 * 4, paint);
                    }
                    for (int k = 0; k < 3; k++) {
                        float fx = (k * 600 + tt * (50 + k * 15)) % 1900 - 150, fy = 200 + k * 130;
                        paint.setColor(CLOTH[(k * 2 + 1) % 6]);
                        rect.set(fx - 40, fy - 22, fx + 40, fy + 22); c.drawOval(rect, paint);
                        p1.rewind(); p1.moveTo(fx - 34, fy); p1.lineTo(fx - 72, fy - 24); p1.lineTo(fx - 72, fy + 24); p1.close();
                        c.drawPath(p1, paint);
                        paint.setColor(INK);
                        c.drawCircle(fx + 20, fy - 6, 5, paint);
                    }
                    break;
                }
                case 6: {   // 糖果乐园：棒棒糖树、波点
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    for (int k = 0; k < 24; k++) c.drawCircle((k * 211) % 1600, (k * 97) % 600, 26, paint);
                    for (int k = 0; k < 5; k++) {
                        float lx = 140 + k * 330, ly = 470 + (k % 2) * 60;
                        paint.setColor(Color.WHITE);
                        rect.set(lx - 8, ly, lx + 8, 760); c.drawRect(rect, paint);
                        paint.setColor(CLOTH[(k + 5) % 6]);
                        c.drawCircle(lx, ly, 70, paint);
                        line.setStrokeWidth(12); line.setColor(Color.WHITE);
                        rect.set(lx - 44, ly - 44, lx + 44, ly + 44); c.drawArc(rect, tt * 40, 270, false, line);
                    }
                    paint.setColor(Color.rgb(240, 98, 146));
                    c.drawRect(0, 740, W, H, paint);
                    paint.setColor(Color.rgb(255, 255, 255));
                    for (int k = 0; k < 16; k++) c.drawCircle(k * 110 + 30, 740, 30, paint);
                    break;
                }
                case 7: {   // 小房间：条纹墙纸、窗户、地毯
                    paint.setColor(Color.argb(45, 255, 255, 255));
                    for (int k = 0; k < 16; k++) { rect.set(k * 110, 0, k * 110 + 50, 700); c.drawRect(rect, paint); }
                    paint.setColor(Color.WHITE);
                    rect.set(1180, 120, 1460, 400); c.drawRoundRect(rect, 16, 16, paint);
                    paint.setColor(Color.rgb(129, 212, 250));
                    rect.set(1198, 138, 1442, 382); c.drawRect(rect, paint);
                    paint.setColor(Color.WHITE);
                    rect.set(1314, 138, 1326, 382); c.drawRect(rect, paint);
                    rect.set(1198, 254, 1442, 266); c.drawRect(rect, paint);
                    cloud(c, 1260, 200, 0.5f);
                    paint.setColor(Color.rgb(188, 170, 164));
                    c.drawRect(0, 700, W, H, paint);
                    paint.setColor(CLOTH[(v + 5) % 6]);
                    rect.set(460, 700, 1180, 860); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(90, 255, 255, 255));
                    rect.set(530, 730, 1110, 830); c.drawOval(rect, paint);
                    paint.setColor(Color.rgb(255, 213, 79));
                    c.drawCircle(200, 260, 60, paint);
                    paint.setColor(Color.rgb(141, 110, 99));
                    rect.set(130, 300, 270, 320); c.drawRect(rect, paint);
                    break;
                }
            }
        }

        private void cloud(Canvas c, float x, float y, float k) {
            paint.setColor(Color.argb(230, 255, 255, 255));
            c.drawCircle(x, y, 50 * k, paint);
            c.drawCircle(x - 55 * k, y + 15 * k, 38 * k, paint);
            c.drawCircle(x + 55 * k, y + 15 * k, 40 * k, paint);
            rect.set(x - 90 * k, y + 10 * k, x + 95 * k, y + 52 * k); c.drawRoundRect(rect, 22 * k, 22 * k, paint);
        }

        private void flower(Canvas c, float x, float y, int col) {
            line.setStrokeWidth(5); line.setColor(Color.rgb(56, 142, 60));
            c.drawLine(x, y, x, y + 40, line);
            paint.setColor(col);
            for (int p = 0; p < 5; p++) {
                double a = p * Math.PI * 2 / 5;
                c.drawCircle(x + (float) Math.cos(a) * 11, y + (float) Math.sin(a) * 11, 9, paint);
            }
            paint.setColor(Color.rgb(255, 235, 59));
            c.drawCircle(x, y, 7, paint);
        }

        // ------------------------------------------------------------ 相册

        /** 拍立得照片：中心 (x,y)，k = 缩放（1 = 300×350）。 */
        private void drawPolaroid(Canvas c, int[] o, float x, float y, float k, float rot, boolean selected) {
            float pw = 300 * k, ph = 350 * k;
            c.save();
            c.rotate(rot, X(x), Y(y));
            if (selected) {
                paint.setColor(Color.rgb(255, 179, 0));
                rect.set(X(x - pw / 2 - 12 * k), Y(y - ph / 2 - 12 * k), X(x + pw / 2 + 12 * k), Y(y + ph / 2 + 12 * k));
                c.drawRoundRect(rect, 18 * k * s, 18 * k * s, paint);
            }
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(x - pw / 2 + 6 * k), Y(y - ph / 2 + 10 * k), X(x + pw / 2 + 6 * k), Y(y + ph / 2 + 10 * k));
            c.drawRect(rect, paint);
            paint.setColor(Color.WHITE);
            rect.set(X(x - pw / 2), Y(y - ph / 2), X(x + pw / 2), Y(y + ph / 2));
            c.drawRect(rect, paint);
            float il = x - pw / 2 + 16 * k, it = y - ph / 2 + 16 * k, iw = pw - 32 * k, ih = ph - 82 * k;
            c.save();
            rect.set(X(il), Y(it), X(il + iw), Y(it + ih));
            c.clipRect(rect);
            int[] iv = polIt, vv = polV;
            System.arraycopy(o, 0, iv, 0, NCAT);
            System.arraycopy(o, NCAT, vv, 0, NCAT);
            c.save();
            float bk = ih / 900f * 1.25f;
            c.translate(X(il + iw / 2), Y(it + ih / 2));
            c.scale(s * bk, s * bk);
            c.translate(-820, -450);
            drawBackground(c, iv[BG], vv[BG], false, 0);
            c.restore();
            c.save();
            c.translate(X(il + iw / 2), Y(it + ih * 0.97f));
            float ck = ih / 720f;
            c.scale(s * ck, s * ck);
            if (k > 1.2f) drawCharInked(c, iv, vv, false, OLW * 2);   // 大图（看照片、飞进相册）才描边，缩略图省一点
            else drawChar(c, iv, vv, false);
            c.restore();
            c.restore();
            c.restore();
        }

        private void drawAlbum(Canvas c, int w, int h) {
            paint.setColor(Color.argb(150, 255, 255, 255));
            c.drawRect(0, 0, w, h, paint);
            float head = easeOutCubic(enterT);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(60 * s);
            text.setColor(Color.argb((int) (255 * head), 173, 20, 87));
            c.drawText("📒 相册", X(80), Y(95 - 30 * (1 - head)), text);
            text.setTextAlign(Paint.Align.CENTER);
            int n = album.size();
            if (n == 0) {
                float k = easeOutBack(enterT);
                c.save();
                c.scale(k, k, X(W / 2), Y(450));
                text.setTextSize(150 * s);
                c.drawText("📷", X(W / 2), Y(470), text);
                text.setTextSize(40 * s);
                text.setColor(ACCENT);
                c.drawText("还没有照片，去拍一张吧！", X(W / 2), Y(580), text);
                c.restore();
                return;
            }
            c.save();
            rect.set(0, Y(120), w, h);
            c.clipRect(rect);
            for (int i = 0; i < n; i++) {
                float ry = i / 4 - albumScroll;
                if (ry < -1.2f || ry > 2.3f) continue;
                float a = clamp01((enterT * 0.45f - 0.03f * Math.min(i, 8)) / 0.3f + (enterT >= 1 ? 1 : 0));
                float e = easeOutBack(a);
                float x = 255 + (i % 4) * 365, y = 330 + ry * 400 + (1 - e) * 80;
                boolean on = i == albumSel;
                float k = (on ? 0.95f : 0.85f) + (on ? 0.02f * (float) Math.sin(time * 3) : 0);
                drawPolaroid(c, album.get(i), x, y, k, ((i * 37) % 9 - 4) * (on ? 0.2f : 1f), on);
            }
            c.restore();
        }

        private void drawView(Canvas c, int w, int h) {
            float e = easeOutCubic(viewT);
            paint.setColor(Color.argb((int) (150 * e), 40, 20, 40));
            c.drawRect(0, 0, w, h, paint);
            if (albumSel >= album.size()) return;
            float k = 1.7f * (0.55f + 0.45f * easeOutBack(viewT));
            float x = W / 2 + viewDir * 300 * (1 - e);
            drawPolaroid(c, album.get(albumSel), x, 420, k, viewDir * 6 * (1 - e), false);
            text.setTextSize(56 * s);
            text.setColor(Color.argb((int) (220 * e), 255, 255, 255));
            if (albumSel > 0) c.drawText("◀", X(x - 330), Y(440), text);
            if (albumSel < album.size() - 1) c.drawText("▶", X(x + 330), Y(440), text);
            // OK 再穿上
            float bk = 1 + 0.04f * (float) Math.sin(time * 4);
            c.save();
            c.scale(bk, bk, X(W / 2), Y(845));
            paint.setColor(Color.argb((int) (240 * e), 102, 187, 106));
            rect.set(X(W / 2 - 170), Y(810), X(W / 2 + 170), Y(880));
            c.drawRoundRect(rect, 35 * s, 35 * s, paint);
            text.setTextSize(34 * s);
            text.setColor(Color.argb((int) (255 * e), 255, 255, 255));
            c.drawText("OK 👗 穿上", X(W / 2), Y(858), text);
            c.restore();
        }

        private void drawSparks(Canvas c) {
            for (Spark p : sparks) {
                float a = clamp01(p.life / p.max);
                c.save();
                c.translate(X(p.x), Y(p.y));
                c.rotate(p.rot);
                c.scale(s, s);
                star(c, 0, 0, p.size * (0.5f + 0.5f * a), (p.color & 0x00FFFFFF) | ((int) (240 * a) << 24));
                c.restore();
            }
        }

        // ------------------------------------------------------------ HUD

        private void drawHud(Canvas c) {
            float k = flyT < 1.4f && flyT > 1.0f ? (flyT - 1.0f) / 0.4f : 0;
            ui.pill(c, 1560 - 190, 26, 190, "📒", String.valueOf(album.size()), 0xFFD81B60, k);
            if (baby) ui.pill(c, 1560 - 190 - 16 - 260, 26, 260, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawMenu(Canvas c, int w, int h) {
            ui.beginCard(c, cardT, 900, 520, 0xFFD81B60);
            ui.title(c, "休息一下 ☕", 800, 300, 72, ACCENT);
            String[] items = {"▶ 继续", "🧺 全脱下", "📒 相册"};
            int[] cols = {0xFF43A047, 0xFFFF8F00, 0xFFD81B60};
            for (int i = 0; i < 3; i++) ui.button(c, 800 + (i - 1) * 270, 430, 240, 90, items[i], cols[i], menuF[i]);
            ui.hints(c, 560, "▲ 🎵 " + (musicOn ? "开" : "关"), "▼ 🔔 " + (soundOn ? "开" : "关"));
            ui.center(c, "◀ ▶ 选择 · OK 确定 · 再按返回 退出", 800, 650, 30, 0xFF8D7B83);
            ui.endCard(c);
        }
    }
}
