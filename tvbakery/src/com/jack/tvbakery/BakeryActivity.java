package com.jack.tvbakery;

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
import android.graphics.Region;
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
 * 蛋糕小屋：一步一步做蛋糕 / 饼干，最后给小动物客人吃，拍照放进相册。
 * ① 选形状（◀ ▶，OK）② 搅面糊（◀ ▶ 跟着节拍交替按，▲ ▼ 换口味）③ 烤（看着烤箱计时，叮一声后 OK 拿出来）
 * ④ 抹奶油（方向键移动裱花袋，走到哪抹到哪，OK 挤一大坨；右边点颜色、点 ✔ 下一步）
 * ⑤ 装饰（在下面的托盘里点一个贴纸，再到蛋糕上 OK 贴上去；↶ 撤回、✔ 完成）⑥ 客人试吃、拍照进相册。
 * 没有失败。宝宝模式（KidCare.baby()）：搅拌随便按都算、烤得更快、裱花袋更粗、客人永远给三颗星，做了几个单独记。
 */
public class BakeryActivity extends Activity {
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
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, SHAPE = 1, MIX = 2, BAKE = 3, FROST = 4, DECO = 5, SERVE = 6, ALBUM = 7, PAUSE = 8;
        private static final float R = 230, CAKE_X = 800, CAKE_Y = 440;
        private static final int GN = 22;
        private static final int ALBUM_CAP = 24;

        private static final String[] SHAPE_NAME = {"圆蛋糕", "爱心蛋糕", "方蛋糕", "星星饼干", "小花饼干", "小熊饼干"};
        private static final String[] FLAVOR_ICON = {"🍦", "🍫", "🍓", "🍵"};
        private static final int[] FLAVOR_TOP = {Color.rgb(255, 224, 160), Color.rgb(141, 94, 64), Color.rgb(248, 175, 195), Color.rgb(174, 213, 129)};
        private static final int[] FROST_COL = {0, Color.rgb(255, 253, 245), Color.rgb(248, 160, 190), Color.rgb(121, 85, 72),
                Color.rgb(165, 230, 200), Color.rgb(255, 238, 140), Color.rgb(150, 205, 250)};
        // 贴纸：emoji 或代码画（SPRINKLE、CANDLE）
        private static final int SPRINKLE = 8, CANDLE = 9;
        private static final String[] STICKER = {"🍓", "🍒", "🍊", "🍇", "⭐", "❤", "🌸", "🍫", "", "", "🍬", "🎀"};
        private static final int STICKER_CAP = 40;

        static final class Sticker { int type, seed; float x, y, rot, born = 9; }
        static final class Cake {
            int shape, flavor, customer, stars;
            byte[] frost = new byte[GN * GN];
            ArrayList<Sticker> st = new ArrayList<>();
        }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Cake> album = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Path[] shapePath = new Path[6];
        private final boolean[][] mask = new boolean[6][GN * GN];
        private final int[] maskCount = new int[6];
        private Bitmap[] thumbs = new Bitmap[ALBUM_CAP];
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String countKey = baby ? "cakes_baby" : "cakes";

        private int state = TITLE, pausedFrom, titleSel, made, wishType, wishVal, curFrost = 1, holding = -1, hover = -1, albumSel;
        private Cake cake = new Cake();
        private boolean kUp, kDown, kLeft, kRight, perfect, newMade;
        private float time, cardT, stepT, shownMade, madePulse;
        private float handX = 800, handY = 450, hvx, hvy, handPress, lastHX, lastHY, squishT;
        // 选形状
        private float shapeSel, shapeDrop;
        // 搅拌
        private int lastSide = -1;
        private float mix, mixShown, spoonA, spoonTarget, beatT, beatPeriod, mixDoneT, flavorPulse;
        // 烤
        private float bakeT, bakeLen, doorShake, outT;
        private boolean baked, takingOut;
        // 客人
        private float custT, serveT, flash, albumScroll;
        private boolean saved;
        private Shader wall;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("bakery", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            made = prefs.getInt(countKey, 0);
            shownMade = made;
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            buildShapes();
            loadAlbum();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 形状

        private void buildShapes() {
            for (int i = 0; i < 6; i++) {
                Path p = new Path();
                switch (i) {
                    case 0: p.addCircle(0, 0, R, Path.Direction.CW); break;
                    case 1:
                        p.moveTo(0, R * 0.95f);
                        p.cubicTo(-R * 1.35f, R * 0.05f, -R * 0.8f, -R * 1.1f, 0, -R * 0.5f);
                        p.cubicTo(R * 0.8f, -R * 1.1f, R * 1.35f, R * 0.05f, 0, R * 0.95f);
                        p.close();
                        break;
                    case 2: p.addRoundRect(new RectF(-R * 0.88f, -R * 0.88f, R * 0.88f, R * 0.88f), 44, 44, Path.Direction.CW); break;
                    case 3:
                        for (int k = 0; k < 10; k++) {
                            double a = -Math.PI / 2 + k * Math.PI / 5;
                            float rr = k % 2 == 0 ? R : R * 0.5f;
                            float x = (float) Math.cos(a) * rr, y = (float) Math.sin(a) * rr + R * 0.08f;
                            if (k == 0) p.moveTo(x, y); else p.lineTo(x, y);
                        }
                        p.close();
                        break;
                    case 4:
                        for (int k = 0; k < 6; k++) {
                            double a = k * Math.PI / 3;
                            p.addCircle((float) Math.cos(a) * R * 0.56f, (float) Math.sin(a) * R * 0.56f, R * 0.44f, Path.Direction.CW);
                        }
                        p.addCircle(0, 0, R * 0.6f, Path.Direction.CW);
                        break;
                    default:
                        p.addCircle(0, R * 0.12f, R * 0.78f, Path.Direction.CW);
                        p.addCircle(-R * 0.62f, -R * 0.55f, R * 0.32f, Path.Direction.CW);
                        p.addCircle(R * 0.62f, -R * 0.55f, R * 0.32f, Path.Direction.CW);
                        break;
                }
                shapePath[i] = p;
                Region rg = new Region();
                rg.setPath(p, new Region(-400, -400, 400, 400));
                float cs = 2 * R / GN;
                for (int j = 0; j < GN * GN; j++) {
                    int cx = (int) (-R + (j % GN + 0.5f) * cs), cy = (int) (-R + (j / GN + 0.5f) * cs);
                    mask[i][j] = rg.contains(cx, cy);
                    if (mask[i][j]) maskCount[i]++;
                }
            }
        }

        private static boolean cookie(int shape) { return shape >= 3; }

        // ------------------------------------------------------------ 相册存档

        private void loadAlbum() {
            album.clear();
            String s = prefs.getString("album", "");
            if (s.length() == 0) return;
            for (String e : s.split("#")) {
                try {
                    String[] f = e.split("/", -1);
                    Cake k = new Cake();
                    k.shape = Integer.parseInt(f[0]); k.flavor = Integer.parseInt(f[1]);
                    for (int i = 0; i < GN * GN && i < f[2].length(); i++) k.frost[i] = (byte) (f[2].charAt(i) - '0');
                    k.customer = Integer.parseInt(f[3]); k.stars = Integer.parseInt(f[4]);
                    if (f[5].length() > 0) for (String st : f[5].split(";")) {
                        String[] v = st.split(",");
                        Sticker t = new Sticker();
                        t.type = Integer.parseInt(v[0]); t.x = Float.parseFloat(v[1]); t.y = Float.parseFloat(v[2]);
                        t.rot = Float.parseFloat(v[3]); t.seed = Integer.parseInt(v[4]);
                        k.st.add(t);
                    }
                    album.add(k);
                } catch (Exception ignored) {
                }
            }
        }

        private void saveAlbum() {
            StringBuilder b = new StringBuilder();
            for (int n = 0; n < album.size(); n++) {
                Cake k = album.get(n);
                if (n > 0) b.append('#');
                b.append(k.shape).append('/').append(k.flavor).append('/');
                for (int i = 0; i < GN * GN; i++) b.append((char) ('0' + k.frost[i]));
                b.append('/').append(k.customer).append('/').append(k.stars).append('/');
                for (int i = 0; i < k.st.size(); i++) {
                    Sticker t = k.st.get(i);
                    if (i > 0) b.append(';');
                    b.append(t.type).append(',').append((int) t.x).append(',').append((int) t.y).append(',').append((int) t.rot).append(',').append(t.seed);
                }
            }
            prefs.edit().putString("album", b.toString()).apply();
        }

        // ------------------------------------------------------------ 流程

        void onLeave() {
            hidden = true;
            if (state != TITLE && state != PAUSE && state != ALBUM) { pausedFrom = state; state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
            kUp = kDown = kLeft = kRight = false;
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void newCake() {
            cake = new Cake();
            cake.customer = random.nextInt(6);
            wishType = random.nextInt(3);
            wishVal = wishType == 0 ? random.nextInt(4) : wishType == 1 ? 1 + random.nextInt(6) : new int[]{0, 1, 4, 5, 9, 6}[random.nextInt(6)];
            custT = 0;
            perfect = false; saved = false; newMade = false;
            go(SHAPE);
            if (musicOn && music != null) music.restart();
        }

        private void go(int st) {
            state = st; stepT = 0;
            kUp = kDown = kLeft = kRight = false;
            switch (st) {
                case SHAPE: shapeDrop = 0; break;
                case MIX: mix = 0; mixShown = 0; lastSide = -1; beatT = 0; beatPeriod = baby ? 0.9f : 0.62f; mixDoneT = 0; break;
                case BAKE: bakeT = 0; bakeLen = baby ? 4.5f : 6f; baked = false; takingOut = false; outT = 0; break;
                case FROST: handX = CAKE_X; handY = CAKE_Y; lastHX = handX; lastHY = handY; holding = -1; break;
                case DECO: handX = CAKE_X; handY = CAKE_Y; holding = -1; break;
                case SERVE: serveT = 0; flash = 0; break;
            }
            if (st != SHAPE) sound(Sfx.STEP);
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == ALBUM) { state = TITLE; cardT = 0; freeThumbs(); sound(Sfx.CLICK); return false; }
            if (state == TITLE) return true;
            if (state == PAUSE) return true;
            pausedFrom = state; state = PAUSE; cardT = 0;
            if (music != null) music.pause();
            sound(Sfx.CLICK);
            return false;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        private void setHeld(int k, boolean v) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP: kUp = v; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: kDown = v; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: kLeft = v; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: kRight = v; break;
            }
        }

        boolean keyUp(int k) { setHeld(k, false); return k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT; }

        boolean keyDown(int k, int repeat) {
            boolean dir = k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT;
            if (state == FROST || state == DECO) {
                if (dir) { setHeld(k, true); return true; }
                if (isOk(k)) { if (repeat == 0) tapCursor(); return true; }
                return false;
            }
            if (repeat > 0) return dir || isOk(k);
            switch (state) {
                case SHAPE:
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT && cake.shape > 0) { cake.shape--; sound(Sfx.MOVE); }
                    else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && cake.shape < 5) { cake.shape++; sound(Sfx.MOVE); }
                    else if (isOk(k) && shapeDrop == 0 && stepT > 0.4f) { shapeDrop = 0.001f; sound(Sfx.SQUISH); }
                    return true;
                case MIX:
                    if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                        cake.flavor = (cake.flavor + (k == KeyEvent.KEYCODE_DPAD_UP ? 3 : 1)) % 4;
                        flavorPulse = 1; sound(Sfx.CLICK);
                    } else if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) stir(k == KeyEvent.KEYCODE_DPAD_LEFT ? 0 : 1);
                    return true;
                case BAKE:
                    if (isOk(k)) {
                        if (baked && !takingOut) {
                            takingOut = true; outT = 0;
                            if (bakeT - bakeLen < 2.5f) { perfect = true; pop(800, 230, "刚刚好！⭐", Color.rgb(255, 213, 79), 62, 1.4f); sound(Sfx.CHEER); }
                            else sound(Sfx.STEP);
                        } else if (!baked) { doorShake = 1; pop(800, 230, "还没好哦 ⏳", Color.WHITE, 50, 1.0f); sound(Sfx.NOPE); }
                    }
                    return true;
                case SERVE:
                    if (serveT > 3.2f) {
                        if (isOk(k)) { newCake(); return true; }
                        if (k == KeyEvent.KEYCODE_DPAD_DOWN) { openAlbum(); return true; }
                    }
                    return true;
                case ALBUM: {
                    int n = album.size(), old = albumSel;
                    if (n == 0) { if (isOk(k)) { state = TITLE; cardT = 0; } return true; }
                    switch (k) {
                        case KeyEvent.KEYCODE_DPAD_LEFT: albumSel = Math.max(0, albumSel - 1); break;
                        case KeyEvent.KEYCODE_DPAD_RIGHT: albumSel = Math.min(n - 1, albumSel + 1); break;
                        case KeyEvent.KEYCODE_DPAD_UP: if (albumSel >= 4) albumSel -= 4; break;
                        case KeyEvent.KEYCODE_DPAD_DOWN: albumSel = Math.min(n - 1, albumSel + 4); break;
                        default: if (isOk(k)) { state = TITLE; cardT = 0; freeThumbs(); sound(Sfx.CLICK); } return true;
                    }
                    if (old != albumSel) sound(Sfx.MOVE);
                    return true;
                }
            }
            // 卡片
            if (isOk(k)) {
                if (state == TITLE && cardT > 0.3f) { if (titleSel == 0) newCake(); else openAlbum(); }
                else if (state == PAUSE) { state = pausedFrom; lastFrame = 0; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == TITLE) { if (titleSel != 0) { titleSel = 0; sound(Sfx.MOVE); } }
                    else if (state == PAUSE) newCake();
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (state == TITLE && titleSel != 1) { titleSel = 1; sound(Sfx.MOVE); }
                    return true;
            }
            return false;
        }

        private void openAlbum() {
            freeThumbs();
            state = ALBUM; albumSel = Math.max(0, album.size() - 1); stepT = 0;
            albumScroll = albumSel / 4;
            sound(Sfx.STEP);
        }

        private void freeThumbs() {
            for (int i = 0; i < thumbs.length; i++) if (thumbs[i] != null) { thumbs[i].recycle(); thumbs[i] = null; }
        }

        private void stir(int side) {
            if (mix >= 1) return;
            // 离节拍点多近
            float ph = beatT % beatPeriod, off = Math.min(ph, beatPeriod - ph);
            boolean alt = side != lastSide || baby;
            boolean onBeat = off < (baby ? 0.25f : 0.14f);
            float add = alt ? (onBeat ? 0.11f : 0.07f) : 0.02f;
            if (baby) add *= 1.3f;
            mix = Math.min(1, mix + add);
            lastSide = side;
            spoonTarget += side == 0 ? -150 : 150;
            handPress = 1;
            if (onBeat && alt) {
                sound(Sfx.BEAT);
                pop(800 + (side == 0 ? -200 : 200), 330, "♪", Color.rgb(255, 128, 171), 70, 0.8f);
                sparkle(800, 480, 5, Color.rgb(255, 241, 118));
            } else sound(Sfx.STIR);
            if (mix >= 1) {
                mixDoneT = 0.001f;
                pop(800, 250, "真顺滑！", Color.rgb(255, 213, 79), 64, 1.3f);
                sound(Sfx.CHEER);
            }
        }

        private static final float PAL_X = 1420;
        private static final float BTN_OK_X = 1450, BTN_OK_Y = 760, BTN_UNDO_X = 1450, BTN_UNDO_Y = 600;
        private static final float TRAY_Y = 815, TRAY_X0 = 175, TRAY_DX = 100;

        private float palY(int i) { return 150 + i * 92; }

        /** 光标下面是哪个按钮：0~5 颜色 / 托盘 0~11 → 100+i，✔ = 50，↶ = 51，-1 = 没有。 */
        private int hotspot() {
            if (Math.hypot(handX - BTN_OK_X, handY - BTN_OK_Y) < 70) return 50;
            if (state == FROST) {
                for (int i = 0; i < 6; i++) if (Math.hypot(handX - PAL_X, handY - palY(i)) < 44) return i;
            } else if (state == DECO) {
                if (Math.hypot(handX - BTN_UNDO_X, handY - BTN_UNDO_Y) < 60) return 51;
                for (int i = 0; i < STICKER.length; i++) if (Math.abs(handX - (TRAY_X0 + i * TRAY_DX)) < 48 && Math.abs(handY - TRAY_Y) < 55) return 100 + i;
            }
            return -1;
        }

        private void tapCursor() {
            handPress = 1;
            int hs = hotspot();
            if (hs == 50) {
                sound(Sfx.CLICK);
                if (state == FROST) go(DECO); else go(SERVE);
                return;
            }
            if (state == FROST) {
                if (hs >= 0 && hs < 6) { curFrost = hs + 1; sound(Sfx.CLICK); return; }
                if (paint(70 * (baby ? 1.3f : 1))) sound(Sfx.SQUISH);
                return;
            }
            // 装饰
            if (hs == 51) {
                if (!cake.st.isEmpty()) { cake.st.remove(cake.st.size() - 1); sound(Sfx.STIR); }
                return;
            }
            if (hs >= 100) { holding = hs - 100; sound(Sfx.CLICK); return; }
            if (holding < 0) { pop(handX, handY - 80, "先点下面的 👇", Color.WHITE, 40, 1.2f); sound(Sfx.NOPE); return; }
            float lx = handX - CAKE_X, ly = handY - CAKE_Y;
            if (!onCake(lx, ly)) { pop(handX, handY - 80, "放在蛋糕上哦", Color.WHITE, 40, 1.2f); sound(Sfx.NOPE); return; }
            if (cake.st.size() >= STICKER_CAP) cake.st.remove(0);
            Sticker t = new Sticker();
            t.type = holding; t.x = lx; t.y = ly; t.rot = holding == CANDLE ? 0 : (random.nextFloat() - 0.5f) * 40; t.seed = random.nextInt(9999); t.born = 0;
            cake.st.add(t);
            sparkle(handX, handY, 6, Color.rgb(255, 241, 118));
            sound(Sfx.STICK);
        }

        private boolean onCake(float lx, float ly) {
            float cs = 2 * R / GN;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                int i = (int) ((lx + R) / cs) + dx, j = (int) ((ly + R) / cs) + dy;
                if (i >= 0 && j >= 0 && i < GN && j < GN && mask[cake.shape][j * GN + i]) return true;
            }
            return false;
        }

        /** 在光标位置抹奶油，返回有没有抹到新的地方。 */
        private boolean paint(float radius) {
            float lx = handX - CAKE_X, ly = handY - CAKE_Y;
            float cs = 2 * R / GN;
            boolean any = false;
            boolean[] m = mask[cake.shape];
            int i0 = Math.max(0, (int) ((lx - radius + R) / cs)), i1 = Math.min(GN - 1, (int) ((lx + radius + R) / cs));
            int j0 = Math.max(0, (int) ((ly - radius + R) / cs)), j1 = Math.min(GN - 1, (int) ((ly + radius + R) / cs));
            for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
                int idx = j * GN + i;
                if (!m[idx]) continue;
                float cx = -R + (i + 0.5f) * cs, cy = -R + (j + 0.5f) * cs;
                if ((cx - lx) * (cx - lx) + (cy - ly) * (cy - ly) > radius * radius) continue;
                if (cake.frost[idx] != curFrost) { cake.frost[idx] = (byte) curFrost; any = true; }
            }
            return any;
        }

        private float coverage() {
            int n = 0;
            for (int i = 0; i < GN * GN; i++) if (cake.frost[i] != 0 && mask[cake.shape][i]) n++;
            return maskCount[cake.shape] == 0 ? 0 : n / (float) maskCount[cake.shape];
        }

        private boolean wishMet() {
            if (wishType == 0) return cake.flavor == wishVal;
            if (wishType == 1) {
                int[] cnt = new int[7];
                for (int i = 0; i < GN * GN; i++) cnt[cake.frost[i]]++;
                int best = 1;
                for (int i = 2; i <= 6; i++) if (cnt[i] > cnt[best]) best = i;
                return cnt[best] > 0 && best == wishVal;
            }
            for (Sticker t : cake.st) if (t.type == wishVal) return true;
            return false;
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
            freeThumbs();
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
            madePulse = Math.max(0, madePulse - dt * 3);
            handPress = Math.max(0, handPress - dt * 4);
            doorShake = Math.max(0, doorShake - dt * 3);
            flavorPulse = Math.max(0, flavorPulse - dt * 3);
            flash = Math.max(0, flash - dt * 1.6f);
            shownMade += (made - shownMade) * Math.min(1, dt * 8);
            if (Math.abs(made - shownMade) < 0.5f) shownMade = made;
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 700 * dt; if (b.life <= 0) it.remove();
            }
            if (state == PAUSE || state == TITLE) return;
            stepT += dt;
            custT = Math.min(1, custT + dt / 0.9f);
            for (Sticker t : cake.st) t.born += dt;

            switch (state) {
                case SHAPE:
                    shapeSel += (cake.shape - shapeSel) * Math.min(1, dt * 10);
                    if (shapeDrop > 0) {
                        shapeDrop += dt / 0.7f;
                        if (shapeDrop >= 1) go(MIX);
                    }
                    break;
                case MIX:
                    beatT += dt;
                    mixShown += (mix - mixShown) * Math.min(1, dt * 6);
                    spoonA += (spoonTarget - spoonA) * Math.min(1, dt * 9);
                    if (mixDoneT > 0) { mixDoneT += dt; if (mixDoneT > 1.1f) go(BAKE); }
                    break;
                case BAKE:
                    if (!takingOut) {
                        bakeT += dt;
                        if (!baked && bakeT >= bakeLen + 0.8f) { baked = true; sound(Sfx.DING); sparkle(800, 400, 12, Color.rgb(255, 213, 79)); }
                        if (!baked && ((int) (bakeT * 1.5f)) != ((int) ((bakeT - dt) * 1.5f)) && bakeT > 0.8f) sound(Sfx.OVEN);
                    } else {
                        outT += dt / 0.8f;
                        if (outT >= 1.3f) go(FROST);
                    }
                    break;
                case FROST:
                case DECO:
                    moveHand(dt);
                    hover = hotspot();
                    if (state == FROST && hover < 0) {   // 走到哪抹到哪
                        float moved = (float) Math.hypot(handX - lastHX, handY - lastHY);
                        if (moved > 2) {
                            float r = baby ? 52 : 36;
                            int steps = Math.max(1, (int) (moved / 12));
                            float sx = handX, sy = handY;
                            boolean any = false;
                            for (int i = 1; i <= steps; i++) {   // 中间也补上，不会断成一个个点
                                handX = lastHX + (sx - lastHX) * i / steps; handY = lastHY + (sy - lastHY) * i / steps;
                                any |= paint(r);
                            }
                            handX = sx; handY = sy;
                            squishT -= dt;
                            if (any && squishT <= 0) { squishT = 0.14f; sound(Sfx.SQUISH); }
                        }
                    }
                    lastHX = handX; lastHY = handY;
                    break;
                case SERVE: {
                    float before = serveT;
                    serveT += dt;
                    if (before < 1.0f && serveT >= 1.0f) {
                        boolean met = wishMet();
                        cake.stars = baby ? 3 : Math.min(3, 1 + (met ? 1 : 0) + (perfect ? 1 : 0) + (coverage() > 0.5f || cake.st.size() >= 3 ? 1 : 0));
                        cake.stars = Math.max(2, cake.stars);
                        pop(470, 300, met ? "哇！就是想要这个！" : "哇！好好吃！", Color.rgb(255, 128, 171), 54, 2.2f);
                        sound(Sfx.CHEER);
                        for (int i = 0; i < 4; i++) pop(400 + i * 50, 380, "❤", Color.rgb(255, 82, 140), 46, 1.6f + i * 0.2f);
                    }
                    for (int i = 0; i < 3; i++) {
                        float at = 1.6f + i * 0.3f;
                        if (before < at && serveT >= at && i < cake.stars) sound(Sfx.BEAT);
                    }
                    if (before < 2.8f && serveT >= 2.8f && !saved) {
                        flash = 1; sound(Sfx.CAMERA);
                        saved = true;
                        album.add(cake);
                        while (album.size() > ALBUM_CAP) album.remove(0);
                        saveAlbum();
                        made++; madePulse = 1; newMade = true;
                        prefs.edit().putInt(countKey, made).apply();
                    }
                    break;
                }
                case ALBUM:
                    albumScroll += (albumSel / 4 - albumScroll) * Math.min(1, dt * 8);
                    break;
            }
        }

        private void moveHand(float dt) {
            float ax = (kRight ? 1 : 0) - (kLeft ? 1 : 0), ay = (kDown ? 1 : 0) - (kUp ? 1 : 0);
            float sp = 620;
            hvx += (ax * sp - hvx) * Math.min(1, dt * (ax != 0 ? 5 : 10));
            hvy += (ay * sp - hvy) * Math.min(1, dt * (ay != 0 ? 5 : 10));
            handX = Math.max(60, Math.min(W - 60, handX + hvx * dt));
            handY = Math.max(110, Math.min(H - 50, handY + hvy * dt));
        }

        private void sparkle(float x, float y, int n, int color) {
            for (int i = 0; i < n && bits.size() < 150; i++) {
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 120 + random.nextFloat() * 260;
                Bit b = new Bit(); b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
                b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.color = color; b.star = i % 2 == 0;
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size, float life) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = life; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { t = clamp(t); float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { t = clamp(t); return t * t * t; }
        private static float easeInOutCubic(float t) { t = clamp(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { t = clamp(t); float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            t = clamp(t);
            float n1 = 7.5625f, d1 = 2.75f;
            if (t < 1 / d1) return n1 * t * t;
            if (t < 2 / d1) { t -= 1.5f / d1; return n1 * t * t + 0.75f; }
            if (t < 2.5f / d1) { t -= 2.25f / d1; return n1 * t * t + 0.9375f; }
            t -= 2.625f / d1; return n1 * t * t + 0.984375f;
        }
        private static float clamp(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            if (shaderH != h) {
                wall = new LinearGradient(0, Y(0), 0, Y(640), Color.rgb(255, 236, 242), Color.rgb(255, 205, 220), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);
            paint.setShader(wall);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 墙纸竖条 + 柜台
            paint.setColor(Color.argb(40, 255, 255, 255));
            for (int i = 0; i < 9; i++) c.drawRect(X(i * 200), 0, X(i * 200 + 90), Y(640), paint);
            paint.setColor(Color.rgb(188, 140, 110));
            c.drawRect(0, Y(640), w, h, paint);
            paint.setColor(Color.rgb(215, 170, 135));
            c.drawRect(0, Y(640), w, Y(668), paint);
            // 挂着的小彩旗
            for (int i = 0; i < 16; i++) {
                float fx = 50 + i * 100, sw = (float) Math.sin(time * 1.5f + i) * 3;
                int[] fc = {Color.rgb(255, 138, 128), Color.rgb(255, 213, 79), Color.rgb(129, 212, 250), Color.rgb(165, 214, 167)};
                paint.setColor(fc[i % 4]);
                path.reset();
                path.moveTo(X(fx - 30), Y(18 + sw * 0.5f)); path.lineTo(X(fx + 30), Y(18 - sw * 0.5f)); path.lineTo(X(fx + sw), Y(70)); path.close();
                c.drawPath(path, paint);
            }

            if (state == TITLE || state == PAUSE) {
                drawTitleScene(c);
            } else if (state == ALBUM) {
                drawAlbum(c);
            } else {
                drawCustomer(c);
                drawSteps(c);
                switch (state) {
                    case SHAPE: drawShapeStep(c); break;
                    case MIX: drawMix(c); break;
                    case BAKE: drawBake(c); break;
                    case FROST: drawFrost(c); break;
                    case DECO: drawDeco(c); break;
                    case SERVE: drawServe(c); break;
                }
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(28 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 7 * s, paint);
                }
            }
            for (Pop p : pops) {
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                text.setTextSize(p.size * s);
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                text.setColor(Color.argb((int) (a * 0.4f), 80, 30, 40));
                c.drawText(p.s, X(p.x) + 3 * s, Y(y) + 3 * s, text);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            if (state != TITLE && state != PAUSE) drawHud(c);
            if (flash > 0) { paint.setColor(Color.argb((int) (255 * easeInCubic(flash)), 255, 255, 255)); c.drawRect(0, 0, w, h, paint); }
            if ((state == TITLE || state == PAUSE) && cardT > 0) drawCard(c, w, h);
        }

        // ---------------- 蛋糕本体（局部坐标：原点在蛋糕顶面中心，R = 230）

        private void drawCake(Canvas c, Cake k, boolean withStickers, float rise) {
            Path p = shapePath[k.shape];
            boolean ck = cookie(k.shape);
            float depth = (ck ? 24 : 72) * rise;
            int top = FLAVOR_TOP[k.flavor];
            if (ck) top = blend(top, Color.rgb(230, 170, 90), 0.45f);
            int side = darker(top, 0.78f);
            // 盘子
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(-R * 1.25f, R * 0.85f, R * 1.25f, R * 1.25f + depth);
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(250, 250, 250));
            rect.set(-R * 1.25f, R * 0.78f, R * 1.25f, R * 1.15f + depth);
            c.drawOval(rect, paint);
            // 侧面：同一个形状往下挤出一段
            paint.setColor(side);
            int steps = Math.max(1, (int) (depth / 8));
            for (int i = steps; i >= 1; i--) {
                c.save();
                c.translate(0, depth * i / steps);
                c.drawPath(p, paint);
                c.restore();
            }
            if (!ck) {   // 中间一层夹心
                c.save();
                c.translate(0, depth * 0.5f);
                paint.setColor(Color.argb(200, 255, 250, 240));
                c.drawPath(p, paint);
                c.restore();
                c.save();
                c.translate(0, depth * 0.42f);
                paint.setColor(side);
                c.drawPath(p, paint);
                c.restore();
            }
            paint.setColor(top);
            c.drawPath(p, paint);
            if (ck) {   // 饼干上的小孔
                paint.setColor(darker(top, 0.85f));
                for (int i = 0; i < 7; i++) c.drawCircle((float) Math.cos(i * 0.9f) * R * 0.45f * (i % 2 == 0 ? 1 : 0.5f), (float) Math.sin(i * 0.9f) * R * 0.45f * (i % 2 == 0 ? 1 : 0.5f), 6, paint);
            }
            // 奶油
            c.save();
            c.clipPath(p);
            float cs = 2 * R / GN;
            for (int j = 0; j < GN; j++) for (int i = 0; i < GN; i++) {
                int v = k.frost[j * GN + i];
                if (v == 0) continue;
                paint.setColor(FROST_COL[v]);
                float jig = ((i * 7 + j * 13) % 5) * 0.06f;
                c.drawCircle(-R + (i + 0.5f) * cs, -R + (j + 0.5f) * cs, cs * (0.82f + jig), paint);
            }
            paint.setColor(Color.argb(90, 255, 255, 255));
            for (int j = 0; j < GN; j += 2) for (int i = (j / 2) % 2; i < GN; i += 2) {
                if (k.frost[j * GN + i] == 0) continue;
                c.drawCircle(-R + (i + 0.35f) * cs, -R + (j + 0.3f) * cs, cs * 0.28f, paint);
            }
            c.restore();
            if (withStickers) for (Sticker t : k.st) drawSticker(c, t.type, t.x, t.y, t.rot, t.born < 0.35f ? stamp(t.born / 0.35f) : 1, t.seed, 255);
        }

        /** 贴上去的那一下：先大后压扁再弹回。 */
        private static float stamp(float t) { return t < 0.4f ? 1.6f - 0.75f * easeInCubic(t / 0.4f) : 0.85f + 0.15f * easeOutBack((t - 0.4f) / 0.6f); }

        private void drawSticker(Canvas c, int type, float x, float y, float rot, float k, int seed, int alpha) {
            c.save();
            c.translate(x, y);
            c.rotate(rot);
            c.scale(k, k);
            if (type == SPRINKLE) {
                int[] col = {Color.rgb(255, 82, 82), Color.rgb(255, 213, 79), Color.rgb(105, 240, 174), Color.rgb(64, 196, 255), Color.rgb(224, 64, 251), Color.WHITE};
                Random r = new Random(seed);
                for (int i = 0; i < 12; i++) {
                    float px = (r.nextFloat() - 0.5f) * 90, py = (r.nextFloat() - 0.5f) * 90;
                    c.save();
                    c.rotate(r.nextFloat() * 180, px, py);
                    paint.setColor((col[i % 6] & 0xFFFFFF) | (alpha << 24));
                    rect.set(px - 9, py - 3.5f, px + 9, py + 3.5f);
                    c.drawRoundRect(rect, 3.5f, 3.5f, paint);
                    c.restore();
                }
            } else if (type == CANDLE) {
                paint.setColor(Color.argb(alpha, 129, 212, 250));
                rect.set(-9, -70, 9, 0);
                c.drawRoundRect(rect, 4, 4, paint);
                paint.setColor(Color.argb(alpha, 255, 255, 255));
                for (int i = 0; i < 3; i++) {
                    path.reset();
                    path.moveTo(-9, -18 - i * 20); path.lineTo(9, -28 - i * 20); path.lineTo(9, -22 - i * 20); path.lineTo(-9, -12 - i * 20); path.close();
                    c.drawPath(path, paint);
                }
                float fl = (float) Math.sin(time * 14 + seed) * 0.12f;
                c.save();
                c.scale(1 - fl, 1 + fl, 0, -72);
                paint.setColor(Color.argb((int) (alpha * 0.35f), 255, 235, 59));
                c.drawCircle(0, -90, 24, paint);
                paint.setColor(Color.argb(alpha, 255, 167, 38));
                path.reset();
                path.moveTo(0, -112); path.quadTo(14, -86, 0, -74); path.quadTo(-14, -86, 0, -112); path.close();
                c.drawPath(path, paint);
                paint.setColor(Color.argb(alpha, 255, 241, 118));
                c.drawCircle(0, -82, 5, paint);
                c.restore();
            } else {
                text.setTextSize(type == 5 ? 70 : 64);
                text.setColor(type == 5 ? Color.argb(alpha, 240, 60, 100) : Color.argb(alpha, 255, 255, 255));
                c.drawText(STICKER[type], 0, 22, text);
            }
            c.restore();
        }

        private static int darker(int col, float f) {
            return Color.rgb((int) (Color.red(col) * f), (int) (Color.green(col) * f), (int) (Color.blue(col) * f));
        }

        private static int blend(int a, int b, float t) {
            return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                    (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
        }

        // ---------------- 小动物客人（原点在头中心）

        private static final int[][] ANIMAL = {
                {161, 120, 90}, {255, 183, 77}, {245, 245, 245}, {250, 250, 250}, {248, 187, 208}, {255, 138, 80}};

        private void drawAnimal(Canvas c, int kind, float x, float y, float k, int mood) {
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k, s * k);
            int[] a = ANIMAL[kind];
            int body = Color.rgb(a[0], a[1], a[2]);
            int dark = kind == 3 ? Color.rgb(50, 50, 50) : darker(body, 0.8f);
            // 身体（衣服）
            paint.setColor(Color.rgb(129, 199, 132 - kind * 10));
            rect.set(-80, 70, 80, 260);
            c.drawRoundRect(rect, 70, 70, paint);
            // 耳朵
            paint.setColor(kind == 3 ? dark : body);
            if (kind == 2) {   // 兔子
                rect.set(-55, -190, -15, -50); c.drawRoundRect(rect, 20, 20, paint);
                rect.set(15, -190, 55, -50); c.drawRoundRect(rect, 20, 20, paint);
                paint.setColor(Color.rgb(248, 187, 208));
                rect.set(-45, -175, -25, -70); c.drawRoundRect(rect, 10, 10, paint);
                rect.set(25, -175, 45, -70); c.drawRoundRect(rect, 10, 10, paint);
            } else if (kind == 1 || kind == 5) {   // 猫 / 狐狸：三角耳
                path.reset();
                path.moveTo(-90, -40); path.lineTo(-70, -130); path.lineTo(-20, -80); path.close();
                path.moveTo(90, -40); path.lineTo(70, -130); path.lineTo(20, -80); path.close();
                c.drawPath(path, paint);
            } else {
                c.drawCircle(-70, -70, 34, paint);
                c.drawCircle(70, -70, 34, paint);
                if (kind == 4) { paint.setColor(darker(body, 0.9f)); c.drawCircle(-70, -70, 18, paint); c.drawCircle(70, -70, 18, paint); }
            }
            paint.setColor(body);
            c.drawCircle(0, 0, 100, paint);
            if (kind == 3) {   // 熊猫眼圈
                paint.setColor(dark);
                rect.set(-62, -30, -18, 18); c.drawOval(rect, paint);
                rect.set(18, -30, 62, 18); c.drawOval(rect, paint);
            }
            if (kind == 5) { paint.setColor(Color.WHITE); rect.set(-60, 10, 60, 90); c.drawOval(rect, paint); }
            // 眼睛：0 期待、1 开心（弯弯眼 + 爱心）
            if (mood == 1) {
                text.setTextSize(44);
                text.setColor(Color.rgb(255, 64, 129));
                c.drawText("❤", -40, 8, text);
                c.drawText("❤", 40, 8, text);
            } else {
                paint.setColor(Color.rgb(33, 33, 33));
                float blink = ((time % 3.4f) < 0.12f) ? 0.15f : 1;
                rect.set(-48, -12 * blink - 4, -28, 12 * blink - 4); c.drawOval(rect, paint);
                rect.set(28, -12 * blink - 4, 48, 12 * blink - 4); c.drawOval(rect, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(-35, -8, 4, paint);
                c.drawCircle(41, -8, 4, paint);
            }
            paint.setColor(Color.argb(120, 255, 128, 171));
            c.drawCircle(-62, 30, 15, paint);
            c.drawCircle(62, 30, 15, paint);
            paint.setColor(kind == 4 ? Color.rgb(240, 98, 146) : Color.rgb(66, 40, 30));
            if (kind == 4) { rect.set(-24, 12, 24, 44); c.drawOval(rect, paint); paint.setColor(Color.rgb(150, 50, 80)); c.drawCircle(-9, 28, 5, paint); c.drawCircle(9, 28, 5, paint); }
            else { rect.set(-12, 16, 12, 32); c.drawOval(rect, paint); }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5);
            paint.setColor(Color.rgb(66, 40, 30));
            rect.set(-20, mood == 1 ? 30 : 36, 20, mood == 1 ? 70 : 56);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.restore();
        }

        private void drawCustomer(Canvas c) {
            if (state == SERVE) return;
            float e = easeOutCubic(custT);
            float x = -150 + 330 * e, y = 430 + (float) Math.sin(time * 2.2f) * 6;
            drawAnimal(c, cake.customer, x, y, 0.9f, 0);
            // 心愿泡泡
            float be = easeOutBack(Math.max(0, (custT - 0.5f) / 0.5f));
            if (be <= 0) return;
            float bx = x + 40, by = 200;
            c.save();
            c.scale(be, be, X(bx), Y(by + 60));
            paint.setColor(Color.WHITE);
            c.drawCircle(X(bx), Y(by), 78 * s, paint);
            c.drawCircle(X(bx - 30), Y(by + 95), 14 * s, paint);
            c.drawCircle(X(bx - 45), Y(by + 125), 8 * s, paint);
            c.save();
            c.translate(X(bx), Y(by));
            c.scale(s, s);
            if (wishType == 0) {
                text.setTextSize(80);
                text.setColor(Color.WHITE);
                c.drawText(FLAVOR_ICON[wishVal], 0, 28, text);
            } else if (wishType == 1) {   // 想要这个颜色的奶油
                paint.setColor(FROST_COL[wishVal]);
                c.drawCircle(-20, 18, 30, paint);
                c.drawCircle(20, 18, 30, paint);
                c.drawCircle(0, -14, 30, paint);
                c.drawCircle(4, -42, 16, paint);
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3); paint.setColor(Color.argb(60, 0, 0, 0));
                c.drawCircle(0, 0, 58, paint);
                paint.setStyle(Paint.Style.FILL);
            } else drawSticker(c, wishVal, 0, wishVal == CANDLE ? 50 : 0, 0, 1.1f, 7, 255);
            c.restore();
            c.restore();
        }

        private static final String[] STEP_ICON = {"🍰", "🥄", "🔥", "🖌", "🍓", "😋"};

        private void drawSteps(Canvas c) {
            int cur = state - SHAPE;
            float x0 = 560, dx = 96, y = 130;
            for (int i = 0; i < 6; i++) {
                float x = x0 + i * dx;
                if (i < 5) {
                    paint.setColor(i < cur ? Color.rgb(255, 128, 171) : Color.argb(80, 255, 255, 255));
                    c.drawRect(X(x + 30), Y(y - 4), X(x + dx - 30), Y(y + 4), paint);
                }
                boolean on = i == cur;
                float r = on ? 40 + 3 * (float) Math.sin(time * 4) : 30;
                paint.setColor(on ? Color.rgb(255, 128, 171) : i < cur ? Color.rgb(255, 205, 220) : Color.argb(120, 255, 255, 255));
                c.drawCircle(X(x), Y(y), r * s, paint);
                text.setTextSize(r * 1.0f * s);
                text.setColor(i <= cur ? Color.WHITE : Color.argb(140, 255, 255, 255));
                c.drawText(STEP_ICON[i], X(x), Y(y + r * 0.35f), text);
            }
        }

        private void drawShapeStep(Canvas c) {
            for (int i = 0; i < 6; i++) {
                float off = i - shapeSel;
                if (Math.abs(off) > 2.6f) continue;
                boolean on = i == cake.shape;
                float x = 860 + off * 330, k = 0.42f + 0.28f * Math.max(0, 1 - Math.abs(off));
                float y = 470 + Math.abs(off) * 30;
                if (on && shapeDrop > 0) {   // 选中：轻轻一跳落到盘子上
                    float t = shapeDrop;
                    y -= (float) Math.sin(t * Math.PI) * 120;
                    k *= 1 + 0.1f * (float) Math.sin(t * Math.PI);
                }
                c.save();
                c.translate(X(x), Y(y));
                c.scale(s * k, s * k);
                Cake tmp = on ? cake : null;
                if (tmp == null) { preview.shape = i; preview.flavor = 0; tmp = preview; }
                drawCake(c, tmp, false, 1);
                c.restore();
                if (on) {
                    text.setTextSize(40 * s);
                    text.setColor(Color.rgb(173, 20, 87));
                    c.drawText(SHAPE_NAME[i], X(x), Y(y + 280 * k + 40), text);
                }
            }
            text.setTextSize(64 * s);
            text.setColor(Color.argb((int) (150 + 100 * Math.sin(time * 4)), 173, 20, 87));
            c.drawText("◀", X(560), Y(860), text);
            c.drawText("▶", X(1160), Y(860), text);
            text.setTextSize(40 * s);
            c.drawText("OK", X(860), Y(855), text);
        }

        private final Cake preview = new Cake();

        private void drawMix(Canvas c) {
            float cx = 820, cy = 500;
            // 节拍圈：慢慢缩到碗边就是该按的时候
            float ph = (beatT % beatPeriod) / beatPeriod;
            float ring = 1 - ph;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8 * s);
            paint.setColor(Color.argb((int) (200 * (1 - ring * 0.6f)), 255, 128, 171));
            c.drawCircle(X(cx), Y(cy), (250 + 160 * easeInCubic(ring)) * s, paint);
            paint.setStyle(Paint.Style.FILL);
            // 碗
            paint.setColor(Color.argb(50, 0, 0, 0));
            rect.set(X(cx - 260), Y(cy + 150), X(cx + 260), Y(cy + 210));
            c.drawOval(rect, paint);
            paint.setColor(Color.rgb(144, 202, 249));
            rect.set(X(cx - 250), Y(cy - 120), X(cx + 250), Y(cy + 200));
            c.drawArc(rect, 0, 180, true, paint);
            paint.setColor(Color.rgb(100, 181, 246));
            rect.set(X(cx - 250), Y(cy - 60), X(cx + 250), Y(cy + 60));
            c.drawOval(rect, paint);
            // 面糊：从疙疙瘩瘩慢慢变顺滑
            int target = FLAVOR_TOP[cake.flavor];
            int batter = blend(Color.rgb(250, 240, 220), target, easeOutCubic(mixShown));
            paint.setColor(batter);
            rect.set(X(cx - 228), Y(cy - 48), X(cx + 228), Y(cy + 48));
            c.drawOval(rect, paint);
            c.save();
            c.clipRect(rect);
            int lumps = (int) (14 * (1 - mixShown));
            for (int i = 0; i < lumps; i++) {
                float a = i * 2.4f + spoonA * 0.01f;
                paint.setColor(i % 3 == 0 ? Color.rgb(255, 213, 79) : Color.rgb(255, 255, 255));
                c.drawCircle(X(cx + (float) Math.cos(a) * (60 + i * 11)), Y(cy + (float) Math.sin(a) * (14 + i * 2)), (14 - i * 0.4f) * s, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5 * s);
            paint.setColor(Color.argb(90, 255, 255, 255));
            for (int i = 0; i < 3; i++) {
                rect.set(X(cx - 60 - i * 55), Y(cy - 14 - i * 11), X(cx + 60 + i * 55), Y(cy + 14 + i * 11));
                c.drawArc(rect, spoonA + i * 70, 120, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            c.restore();
            // 勺子跟着转
            double ang = Math.toRadians(spoonA);
            float sx = cx + (float) Math.cos(ang) * 120, sy = cy + (float) Math.sin(ang) * 28;
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(20 * s);
            paint.setColor(Color.rgb(188, 143, 98));
            c.drawLine(X(sx), Y(sy), X(sx + 70), Y(sy - 260), paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setColor(Color.rgb(161, 120, 80));
            rect.set(X(sx - 34), Y(sy - 20), X(sx + 34), Y(sy + 20));
            c.drawOval(rect, paint);
            // 进度条
            float bw = 520, by = 760;
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(cx - bw / 2), Y(by), X(cx + bw / 2), Y(by + 30));
            c.drawRoundRect(rect, 15 * s, 15 * s, paint);
            paint.setColor(Color.rgb(255, 128, 171));
            rect.set(X(cx - bw / 2), Y(by), X(cx - bw / 2 + bw * mixShown), Y(by + 30));
            c.drawRoundRect(rect, 15 * s, 15 * s, paint);
            // 左右箭头：下一个该按的那边亮
            for (int side = 0; side < 2; side++) {
                boolean next = baby || lastSide != side;
                float ax = side == 0 ? cx - 380 : cx + 380;
                float pk = next ? 1 + 0.12f * (float) Math.pow(Math.max(0, 1 - ph * 3), 2) : 0.85f;
                c.save();
                c.scale(pk, pk, X(ax), Y(cy));
                paint.setColor(next ? Color.rgb(255, 128, 171) : Color.argb(90, 255, 255, 255));
                c.drawCircle(X(ax), Y(cy), 62 * s, paint);
                text.setTextSize(64 * s);
                text.setColor(Color.WHITE);
                c.drawText(side == 0 ? "◀" : "▶", X(ax), Y(cy + 22), text);
                c.restore();
            }
            // 口味：▲ ▼ 换
            float fx = 1400;
            for (int i = 0; i < 4; i++) {
                boolean on = i == cake.flavor;
                float fy = 330 + i * 110, k = on ? 1 + 0.15f * (float) Math.sin(flavorPulse * Math.PI) : 0.75f;
                paint.setColor(on ? Color.WHITE : Color.argb(90, 255, 255, 255));
                c.drawCircle(X(fx), Y(fy), 48 * s * k, paint);
                text.setTextSize(56 * s * k);
                text.setColor(on ? Color.WHITE : Color.argb(140, 255, 255, 255));
                c.drawText(FLAVOR_ICON[i], X(fx), Y(fy + 20 * k), text);
            }
            text.setTextSize(36 * s);
            text.setColor(Color.rgb(173, 20, 87));
            c.drawText("▲▼", X(fx), Y(270), text);
        }

        private void drawBake(Canvas c) {
            float cx = 820, cy = 450;
            float shk = (float) Math.sin(doorShake * 30) * 8 * doorShake;
            // 烤箱
            paint.setColor(Color.rgb(239, 83, 80));
            rect.set(X(cx - 300 + shk), Y(cy - 260), X(cx + 300 + shk), Y(cy + 230));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            paint.setColor(Color.rgb(211, 47, 47));
            rect.set(X(cx - 300 + shk), Y(cy - 260), X(cx + 300 + shk), Y(cy - 170));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            // 计时器表盘
            float p = Math.max(0, Math.min(1, (bakeT - 0.8f) / bakeLen));
            float dx = cx + 200 + shk, dy = cy - 215;
            paint.setColor(Color.WHITE);
            c.drawCircle(X(dx), Y(dy), 34 * s, paint);
            paint.setColor(Color.rgb(255, 205, 210));
            rect.set(X(dx - 30), Y(dy - 30), X(dx + 30), Y(dy + 30));
            c.drawArc(rect, -90, 360 * (1 - p), true, paint);
            paint.setColor(Color.rgb(66, 66, 66));
            paint.setStrokeWidth(5 * s);
            double ha = Math.toRadians(-90 + 360 * p);
            c.drawLine(X(dx), Y(dy), X(dx + (float) Math.cos(ha) * 26), Y(dy + (float) Math.sin(ha) * 26), paint);
            for (int i = 0; i < 3; i++) { paint.setColor(Color.rgb(255, 235, 238)); c.drawCircle(X(cx - 220 + i * 70 + shk), Y(dy), 16 * s, paint); }
            // 窗口：越烤越亮，烤好了一闪一闪
            float glow = baked ? 0.75f + 0.25f * (float) Math.sin(time * 6) : easeInOutCubic(p) * (0.85f + 0.15f * (float) Math.sin(time * 3));
            if (takingOut) glow *= Math.max(0, 1 - outT);
            int win = blend(Color.rgb(60, 40, 40), Color.rgb(255, 167, 38), glow);
            rect.set(X(cx - 230 + shk), Y(cy - 130), X(cx + 230 + shk), Y(cy + 170));
            paint.setColor(Color.rgb(97, 97, 97));
            c.drawRoundRect(rect, 30 * s, 30 * s, paint);
            rect.inset(14 * s, 14 * s);
            paint.setColor(win);
            c.drawRoundRect(rect, 22 * s, 22 * s, paint);
            if (glow > 0.05f) {   // 外面一圈暖光
                paint.setColor(Color.argb((int) (70 * glow), 255, 183, 77));
                c.drawCircle(X(cx + shk), Y(cy + 20), 330 * s, paint);
            }
            // 托盘滑进去 / 拿出来
            float slideIn = easeOutCubic(Math.min(1, bakeT / 0.8f));
            float tx = cx + shk, ty = cy + 90;
            float rise = 0.35f + 0.65f * easeOutBack(p);
            float k = 0.42f;
            if (takingOut) {
                float o = easeInOutCubic(Math.min(1, outT));
                ty += o * 240; k = 0.42f + o * 0.25f;
            } else if (slideIn < 1) ty += (1 - slideIn) * 340;
            c.save();
            if (!takingOut && slideIn >= 1) c.clipRect(rect);
            c.translate(X(tx), Y(ty - 60));
            c.scale(s * k, s * k * (takingOut ? 1 : 0.7f + 0.3f * rise));
            drawCake(c, cake, false, rise);
            c.restore();
            if (!takingOut && slideIn >= 1) {   // 玻璃反光
                paint.setColor(Color.argb(60, 255, 255, 255));
                path.reset();
                path.moveTo(rect.left + 30 * s, rect.top); path.lineTo(rect.left + 110 * s, rect.top);
                path.lineTo(rect.left + 30 * s, rect.bottom); path.lineTo(rect.left - 50 * s, rect.bottom); path.close();
                c.save(); c.clipRect(rect); c.drawPath(path, paint); c.restore();
            }
            if (baked && !takingOut) {
                float b = (float) Math.abs(Math.sin(time * 4));
                text.setTextSize(60 * s * (1 + 0.06f * b));
                text.setColor(Color.rgb(173, 20, 87));
                c.drawText("叮！OK 拿出来", X(cx), Y(cy + 310), text);
            }
        }

        private void drawFrost(Canvas c) {
            c.save();
            c.translate(X(CAKE_X), Y(CAKE_Y));
            c.scale(s, s);
            drawCake(c, cake, false, 1);
            c.restore();
            // 颜色
            for (int i = 0; i < 6; i++) {
                boolean on = curFrost == i + 1, hv = hover == i;
                float r = (on ? 40 : 32) * (hv ? 1.15f : 1);
                paint.setColor(Color.argb(60, 0, 0, 0));
                c.drawCircle(X(PAL_X + 4), Y(palY(i) + 5), r * s, paint);
                paint.setColor(FROST_COL[i + 1]);
                c.drawCircle(X(PAL_X), Y(palY(i)), r * s, paint);
                if (on) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6 * s); paint.setColor(Color.rgb(173, 20, 87));
                    c.drawCircle(X(PAL_X), Y(palY(i)), (r + 8) * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            float cov = coverage();
            drawOkButton(c, cov > 0.5f);
            // 覆盖进度
            float bw = 300, by = 820;
            paint.setColor(Color.argb(70, 0, 0, 0));
            rect.set(X(CAKE_X - bw / 2), Y(by), X(CAKE_X + bw / 2), Y(by + 24));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            paint.setColor(FROST_COL[curFrost] == FROST_COL[1] ? Color.rgb(255, 128, 171) : FROST_COL[curFrost]);
            rect.set(X(CAKE_X - bw / 2), Y(by), X(CAKE_X - bw / 2 + bw * cov), Y(by + 24));
            c.drawRoundRect(rect, 12 * s, 12 * s, paint);
            drawPipingBag(c);
        }

        private void drawOkButton(Canvas c, boolean ready) {
            boolean hv = hover == 50;
            float k = (hv ? 1.15f : 1) * (ready ? 1 + 0.06f * (float) Math.sin(time * 5) : 1);
            paint.setColor(ready ? Color.rgb(102, 187, 106) : Color.argb(150, 129, 199, 132));
            c.drawCircle(X(BTN_OK_X), Y(BTN_OK_Y), 62 * s * k, paint);
            text.setTextSize(64 * s * k);
            text.setColor(Color.WHITE);
            c.drawText("✔", X(BTN_OK_X), Y(BTN_OK_Y + 22 * k), text);
        }

        private void drawPipingBag(Canvas c) {
            float k = 1 - 0.15f * (float) Math.sin(handPress * Math.PI);
            c.save();
            c.translate(X(handX), Y(handY));
            c.scale(s * k, s * k);
            c.rotate(-25);
            int col = FROST_COL[curFrost];
            paint.setColor(Color.argb(60, 0, 0, 0));
            c.drawCircle(4, 6, 14, paint);
            paint.setColor(Color.rgb(176, 190, 197));   // 金属嘴
            path.reset(); path.moveTo(0, 0); path.lineTo(-12, -28); path.lineTo(12, -28); path.close();
            c.drawPath(path, paint);
            paint.setColor(Color.argb(235, 255, 255, 255));   // 袋子
            path.reset(); path.moveTo(-14, -26); path.lineTo(-46, -130); path.quadTo(0, -150, 46, -130); path.lineTo(14, -26); path.close();
            c.drawPath(path, paint);
            paint.setColor(col == FROST_COL[1] ? Color.rgb(255, 236, 200) : col);
            path.reset(); path.moveTo(-12, -30); path.lineTo(-36, -105); path.quadTo(0, -118, 36, -105); path.lineTo(12, -30); path.close();
            c.drawPath(path, paint);
            c.restore();
        }

        private void drawDeco(Canvas c) {
            c.save();
            c.translate(X(CAKE_X), Y(CAKE_Y));
            c.scale(s, s);
            drawCake(c, cake, true, 1);
            c.restore();
            // 托盘
            paint.setColor(Color.argb(200, 255, 255, 255));
            rect.set(X(TRAY_X0 - 60), Y(TRAY_Y - 60), X(TRAY_X0 + (STICKER.length - 1) * TRAY_DX + 60), Y(TRAY_Y + 60));
            c.drawRoundRect(rect, 40 * s, 40 * s, paint);
            for (int i = 0; i < STICKER.length; i++) {
                float x = TRAY_X0 + i * TRAY_DX;
                boolean hv = hover == 100 + i, on = holding == i;
                float k = 0.62f * (hv ? 1.25f : 1) * (on ? 1 + 0.06f * (float) Math.sin(time * 6) : 1);
                if (on) { paint.setColor(Color.rgb(255, 205, 220)); c.drawCircle(X(x), Y(TRAY_Y), 46 * s, paint); }
                c.save();
                c.translate(X(x), Y(TRAY_Y + (i == CANDLE ? 30 : 0)));
                c.scale(s, s);
                drawSticker(c, i, 0, 0, 0, k, 3, 255);
                c.restore();
            }
            // 撤回
            boolean hu = hover == 51;
            paint.setColor(Color.argb(cake.st.isEmpty() ? 90 : 200, 255, 167, 38));
            c.drawCircle(X(BTN_UNDO_X), Y(BTN_UNDO_Y), 52 * s * (hu ? 1.15f : 1), paint);
            text.setTextSize(56 * s);
            text.setColor(Color.WHITE);
            c.drawText("↶", X(BTN_UNDO_X), Y(BTN_UNDO_Y + 20), text);
            drawOkButton(c, cake.st.size() >= 3);
            // 光标：拿着贴纸，或者一只小手
            float k = 1 - 0.15f * (float) Math.sin(handPress * Math.PI);
            if (holding >= 0 && hover < 0) {
                c.save();
                c.translate(X(handX), Y(handY));
                c.scale(s, s);
                drawSticker(c, holding, 0, 0, 0, k, 3, 190);
                c.restore();
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3 * s);
                paint.setColor(Color.argb(150, 173, 20, 87));
                c.drawCircle(X(handX), Y(handY), 50 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                text.setTextSize(70 * s * k);
                text.setColor(Color.argb(80, 0, 0, 0));
                c.drawText("👆", X(handX) + 4 * s, Y(handY + 50) + 4 * s, text);
                text.setColor(Color.WHITE);
                c.drawText("👆", X(handX), Y(handY + 50), text);
            }
        }

        private void drawServe(Canvas c) {
            float e = easeOutCubic(Math.min(1, serveT / 0.9f));
            boolean happy = serveT > 1.0f;
            float hop = happy && serveT < 2.4f ? (float) Math.abs(Math.sin((serveT - 1) * 7)) * 30 * (1 - (serveT - 1) / 1.4f) : 0;
            drawAnimal(c, cake.customer, 180 + 290 * e, 470 - hop, 0.9f + 0.25f * e, happy ? 1 : 0);
            float ck = 1 - 0.3f * e;
            c.save();
            c.translate(X(800 + 260 * e), Y(CAKE_Y + 20 * e));
            c.scale(s * ck, s * ck);
            drawCake(c, cake, true, 1);
            c.restore();
            for (int i = 0; i < 3; i++) {
                float at = 1.6f + i * 0.3f;
                if (serveT < at) continue;
                float k = easeOutBack(Math.min(1, (serveT - at) / 0.35f));
                text.setTextSize(90 * s * k);
                text.setColor(i < cake.stars ? Color.rgb(255, 193, 7) : Color.argb(110, 255, 255, 255));
                c.drawText("★", X(690 + i * 110), Y(200), text);
            }
            if (saved && flash < 0.6f) {   // 拍好的照片，立在旁边
                float pk = easeOutBack(Math.min(1, (serveT - 2.9f) / 0.5f));
                if (pk > 0) {
                    c.save();
                    c.translate(X(1420), Y(380));
                    c.rotate(6);
                    c.scale(pk, pk);
                    paint.setColor(Color.WHITE);
                    rect.set(-110 * s, -120 * s, 110 * s, 140 * s);
                    c.drawRect(rect, paint);
                    paint.setColor(Color.rgb(255, 236, 242));
                    rect.set(-95 * s, -105 * s, 95 * s, 85 * s);
                    c.drawRect(rect, paint);
                    c.save();
                    c.translate(0, -15 * s);
                    c.scale(s * 0.3f, s * 0.3f);
                    drawCake(c, cake, true, 1);
                    c.restore();
                    text.setTextSize(30 * s);
                    text.setColor(Color.rgb(255, 193, 7));
                    String st = cake.stars == 3 ? "★★★" : cake.stars == 2 ? "★★" : "★";
                    c.drawText(st, 0, 125 * s, text);
                    c.restore();
                }
            }
            if (serveT > 3.2f) {
                float a = Math.min(1, (serveT - 3.2f) / 0.4f);
                text.setTextSize(46 * s);
                text.setColor(Color.argb((int) (255 * a), 173, 20, 87));
                c.drawText("OK 再做一个　　▼ 📖 相册", X(800), Y(850), text);
            }
        }

        private void drawAlbum(Canvas c) {
            text.setTextSize(64 * s);
            text.setColor(Color.rgb(173, 20, 87));
            c.drawText("📖", X(800), Y(120), text);
            int n = album.size();
            if (n == 0) {
                text.setTextSize(48 * s);
                c.drawText("还没有照片，先去做一个蛋糕吧！", X(800), Y(450), text);
                return;
            }
            float cw = 330, chh = 360, gx = 800 - 2 * cw;
            c.save();
            c.clipRect(0, Y(150), getWidth(), Y(840));
            for (int i = 0; i < n; i++) {
                float row = i / 4 - albumScroll;
                if (row < -1.2f || row > 2.2f) continue;
                float x = gx + (i % 4 + 0.5f) * cw, y = 340 + row * chh;
                boolean on = i == albumSel;
                float k = on ? 1.08f + 0.02f * (float) Math.sin(time * 4) : 0.95f;
                float rot = ((i * 37) % 9 - 4) * 1.2f;
                c.save();
                c.translate(X(x), Y(y));
                c.rotate(on ? 0 : rot);
                c.scale(k, k);
                paint.setColor(Color.argb(60, 0, 0, 0));
                rect.set(-130 * s + 8 * s, -150 * s + 10 * s, 130 * s + 8 * s, 160 * s + 10 * s);
                c.drawRect(rect, paint);
                paint.setColor(on ? Color.rgb(255, 249, 196) : Color.WHITE);
                rect.set(-130 * s, -150 * s, 130 * s, 160 * s);
                c.drawRect(rect, paint);
                paint.setColor(Color.rgb(255, 236, 242));
                rect.set(-114 * s, -134 * s, 114 * s, 100 * s);
                c.drawRect(rect, paint);
                Bitmap bm = thumb(i);
                if (bm != null) {
                    rect.set(-110 * s, -130 * s, 110 * s, 90 * s);
                    c.drawBitmap(bm, null, rect, paint);
                }
                Cake k2 = album.get(i);
                text.setTextSize(34 * s);
                text.setColor(Color.rgb(255, 193, 7));
                c.drawText(k2.stars >= 3 ? "★★★" : k2.stars == 2 ? "★★" : "★", 0, 142 * s, text);
                c.restore();
            }
            c.restore();
            text.setTextSize(30 * s);
            text.setColor(Color.argb(200, 173, 20, 87));
            c.drawText("方向键 看照片　·　返回", X(800), Y(880), text);
        }

        private Bitmap thumb(int i) {
            if (i >= thumbs.length) return null;
            if (thumbs[i] == null) {
                try {
                    Bitmap bm = Bitmap.createBitmap(220, 220, Bitmap.Config.ARGB_8888);
                    Canvas bc = new Canvas(bm);
                    bc.translate(110, 100);
                    bc.scale(110 / 330f, 110 / 330f);
                    drawCake(bc, album.get(i), true, 1);
                    thumbs[i] = bm;
                } catch (Throwable e) {
                    return null;
                }
            }
            return thumbs[i];
        }

        private void drawTitleScene(Canvas c) {
            // 开始画面：柜台上转着一个示范蛋糕
            preview.shape = ((int) (time / 2.5f)) % 6;
            preview.flavor = ((int) (time / 2.5f)) % 4;
            c.save();
            c.translate(X(800), Y(560 + (float) Math.sin(time * 2) * 8));
            c.scale(s * 0.55f, s * 0.55f);
            drawCake(c, preview, false, 1);
            c.restore();
        }

        private float pillW(String str, float size) { text.setTextSize(size * s); return text.measureText(str) / s + size * 1.4f; }

        private void pill(Canvas c, float left, float cy, float pw, String str, float size, int fg, float k) {
            float ph = size * 1.7f;
            c.save();
            c.scale(k, k, X(left + pw / 2), Y(cy));
            paint.setColor(Color.argb(90, 120, 30, 60));
            rect.set(X(left), Y(cy - ph / 2), X(left + pw), Y(cy + ph / 2));
            c.drawRoundRect(rect, ph / 2 * s, ph / 2 * s, paint);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(size * s);
            text.setColor(fg);
            c.drawText(str, X(left + size * 0.7f), Y(cy + size * 0.36f), text);
            text.setTextAlign(Paint.Align.CENTER);
            c.restore();
        }

        private void drawHud(Canvas c) {
            float size = 36;
            String a = "🎂 " + Math.round(shownMade);
            float wa = Math.max(pillW("🎂 8888", size), pillW(a, size));
            pill(c, 1560 - wa, 56, wa, a, size, Color.WHITE, 1 + 0.08f * (float) Math.sin(madePulse * Math.PI));
            if (baby) {
                String bs = "👶 宝宝模式";
                float wb = pillW(bs, size * 0.8f);
                pill(c, 40, 56, wb, bs, size * 0.8f, Color.rgb(255, 235, 238), 1);
            }
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            paint.setColor(Color.argb((int) (90 * Math.min(1, t * 1.5f)), 80, 20, 40));
            c.drawRect(0, 0, w, h, paint);
            float e = easeOutBack(t);
            float cw = 880, ch = 540, cx = W / 2, cy = H / 2 - 20;
            c.save();
            c.translate(0, (1 - e) * 110 * s);
            c.scale(0.6f + 0.4f * e, 0.6f + 0.4f * e, X(cx), Y(cy));
            paint.setColor(Color.argb(240, 255, 250, 252));
            rect.set(X(cx - cw / 2), Y(cy - ch / 2), X(cx + cw / 2), Y(cy + ch / 2));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(8 * s); paint.setColor(Color.rgb(255, 128, 171));
            c.drawRoundRect(rect, 44 * s, 44 * s, paint);
            paint.setStyle(Paint.Style.FILL);
            float y = cy - ch / 2;
            text.setColor(Color.rgb(216, 27, 96));
            text.setTextSize(80 * s);
            c.drawText(state == TITLE ? "蛋糕小屋" : "休息一下", X(cx), Y(y + 110), text);
            if (state == TITLE) {
                String[] ic = {"🎂", "📖"}, lb = {"做蛋糕", "相册"};
                for (int i = 0; i < 2; i++) {
                    boolean on = titleSel == i;
                    float bx = cx - 170 + i * 340, k = on ? 1.1f + 0.04f * (float) Math.sin(time * 5) : 0.9f;
                    paint.setColor(on ? Color.rgb(255, 128, 171) : Color.rgb(255, 205, 220));
                    c.drawCircle(X(bx), Y(y + 250), 82 * s * k, paint);
                    text.setTextSize(86 * s * k);
                    text.setColor(Color.WHITE);
                    c.drawText(ic[i], X(bx), Y(y + 280), text);
                    text.setTextSize(34 * s);
                    text.setColor(on ? Color.rgb(216, 27, 96) : Color.rgb(200, 120, 150));
                    c.drawText(lb[i], X(bx), Y(y + 380), text);
                }
                text.setTextSize(30 * s);
                text.setColor(Color.rgb(200, 120, 150));
                c.drawText("◀ ▶ 选", X(cx), Y(y + 260), text);
            } else {
                text.setTextSize(36 * s);
                text.setColor(Color.rgb(200, 100, 140));
                c.drawText("◀ 重新做一个　　再按 返回 退出", X(cx), Y(y + 240), text);
                text.setTextSize(30 * s);
                c.drawText("已经做了 " + made + " 个 🎂", X(cx), Y(y + 310), text);
            }
            text.setTextSize(28 * s);
            text.setColor(Color.rgb(200, 120, 150));
            c.drawText("▲ 音乐：" + (musicOn ? "开" : "关") + "　　▼ 音效：" + (soundOn ? "开" : "关"), X(cx), Y(y + 430), text);
            text.setColor(Color.rgb(216, 27, 96));
            text.setTextSize(44 * s * (1 + 0.04f * (float) Math.sin(time * 4)));
            c.drawText(state == TITLE ? "按 OK 开始" : "按 OK 继续", X(cx), Y(y + 505), text);
            c.restore();
        }
    }
}
