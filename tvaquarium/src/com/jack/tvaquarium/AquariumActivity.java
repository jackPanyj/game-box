package com.jack.tvaquarium;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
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
import java.util.Iterator;
import java.util.Random;

/**
 * 梦幻水族箱：方向键移动小手，OK 在水里撒鱼食；小手碰到沙子上的贝壳 / 金币 / 珍珠就收起来。
 * 右边三个大泡泡按钮：🐠 买鱼、🌿 买装饰、🌙 屏保。鱼吃饱会长大，两条长大的同种鱼有时会生小宝宝。
 * 2.5D 景深：每条鱼有远近 z（0 近 1 远），远的小、往中间收、被一层层水雾盖得更蓝更淡，近的挡住远的；
 * 沙上有鱼影；装饰分后排（小、在鱼后面）和前排（在鱼前面）；小手左右移动时远景和前景反向微移（视差）。
 * 鱼缸住满（FISH_CAP）后还能买鱼：同种最多的那种鱼里送一条游回大海，腾出位置（装饰满了也是最早的让位）。
 * 没有失败，自动存档；离开一会儿回来还会捡到一点贝壳。
 * 宝宝模式（KidCare.baby()）：贝壳来得更快、小手吸东西的范围更大、生宝宝更容易，存档单独一份。
 */
public class AquariumActivity extends Activity {
    private GameView game;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        KidCare.init(this);
        FishPics.init(this);
        DecorPics.init(this);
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
        private static final float TOP = 150, BOTTOM = 735, LEFT = 90, RIGHT = 1400, SAND = 790;
        private static final int TITLE = 0, TANK = 1, SHOP = 2, PLACE = 3, SAVER = 4, PAUSE = 5;
        private static final int FISH_CAP = 30, DECOR_CAP = 14;

        // ---------------------------------------------------------------- 鱼的种类（全部代码画）
        private static final int SEAHORSE = 12, JELLY = 13, PUFFER = 9;
        private static final String[] SP_NAME = {"小橙鱼", "霓虹小鱼", "蓝条纹鱼", "月光鱼", "粉泡泡鱼", "柠檬鱼", "斑点鱼",
                "飘带鱼", "小灯笼鱼", "圆圆鲀", "彩虹鱼", "金冠鱼", "小海马", "梦幻水母"};
        private static final int[] SP_PRICE = {5, 6, 8, 10, 12, 15, 18, 25, 30, 35, 50, 70, 60, 90};
        private static final float[] SP_LEN = {80, 46, 84, 56, 70, 86, 92, 84, 88, 74, 96, 104, 70, 80};
        private static final float[] SP_BH = {0.58f, 0.42f, 0.55f, 0.48f, 0.78f, 0.95f, 0.56f, 0.5f, 0.6f, 1, 0.5f, 0.62f, 1, 1};
        private static final int[] SP_C1 = {
                Color.rgb(255, 138, 76), Color.rgb(66, 165, 245), Color.rgb(41, 121, 255), Color.rgb(224, 236, 245),
                Color.rgb(244, 143, 177), Color.rgb(255, 235, 59), Color.rgb(129, 199, 132), Color.rgb(171, 71, 188),
                Color.rgb(48, 63, 159), Color.rgb(255, 213, 79), Color.rgb(255, 255, 255), Color.rgb(255, 196, 0),
                Color.rgb(255, 167, 38), Color.argb(170, 206, 147, 216)};
        private static final int[] SP_C2 = {
                Color.rgb(255, 255, 255), Color.rgb(255, 82, 82), Color.rgb(255, 235, 59), Color.rgb(128, 222, 234),
                Color.rgb(255, 255, 255), Color.rgb(255, 160, 0), Color.rgb(56, 142, 60), Color.rgb(240, 98, 146),
                Color.rgb(255, 241, 118), Color.rgb(230, 160, 50), Color.rgb(255, 255, 255), Color.rgb(255, 87, 34),
                Color.rgb(255, 224, 130), Color.rgb(240, 98, 146)};
        // 花纹：0 无，1 竖条，2 斑点，3 霓虹横线，4 彩虹，5 渐变皇冠
        private static final int[] SP_PAT = {1, 3, 1, 0, 2, 0, 2, 0, 0, 2, 4, 5, 0, 0};
        // 尾巴：0 叉尾，1 圆扇，2 长飘带
        private static final int[] SP_TAIL = {0, 0, 0, 0, 1, 1, 0, 2, 1, 1, 2, 2, 0, 0};
        // 背鳍：0 小，1 高帆，2 长飘带
        private static final int[] SP_FIN = {0, 0, 0, 0, 0, 1, 0, 2, 0, 0, 1, 1, 0, 0};
        private static final boolean[] SP_SCHOOL = {false, true, false, true, false, false, false, false, false, false, false, false, false, false};
        private static final float[] SP_SPEED = {110, 150, 120, 140, 85, 80, 100, 70, 75, 60, 100, 85, 35, 30};

        // ---------------------------------------------------------------- 装饰
        private static final int SEAWEED = 0, CORAL = 1, KELP = 2, STONE = 3, PILE = 4, CASTLE = 5, BUBBLER = 6, CHEST = 7,
                CLAM = 8, MUSHROOM = 9, ARCH = 10, ANEMONE = 11;
        private static final String[] DEC_NAME = {"水草", "珊瑚", "海带", "圆石头", "石头堆", "小城堡", "气泡石", "宝箱", "珍珠蚌", "蘑菇屋", "石拱门", "海葵"};
        private static final int[] DEC_PRICE = {4, 8, 10, 5, 8, 40, 15, 30, 25, 35, 20, 12};
        private static final float[] DEC_W = {90, 110, 90, 110, 150, 200, 80, 130, 110, 150, 200, 100};

        static final class Fish {
            int sp; float x, y, vx, vy, tx, ty, face = 1, tilt, size, full, phase, retarget, cooldown, eat, born, leave, z, tz;
        }
        static final class Decor { int type; float x, t, open, born; }
        static final class Flake { float x, y, ph, life; boolean landed; int color; }
        static final class Item { int kind; float x, y, y0, y1, t, fx, fy, ft, rest; int state; }
        static final class Bubble { float x, y, r, vy, ph; }
        static final class FgBubble { float x, y, r, vy, a; }
        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final ArrayList<Fish> fish = new ArrayList<>();
        private final ArrayList<Fish> leaving = new ArrayList<>();   // 正在游回大海的鱼：已经不算在鱼缸里，也不存档
        private final ArrayList<Decor> decor = new ArrayList<>();
        private final ArrayList<Flake> flakes = new ArrayList<>();
        private final ArrayList<Item> items = new ArrayList<>();
        private final ArrayList<Bubble> bubbles = new ArrayList<>();
        private final ArrayList<Bubble> freeBubbles = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final ArrayList<FgBubble> fgBubbles = new ArrayList<>();
        private Fish[] order = new Fish[FISH_CAP + 8];   // 按远近排好的画序，每帧复用
        private float cam, fgT = 4;                       // cam：视差的镜头偏移（-1 左 … 1 右），跟着小手缓缓过去
        private Bitmap fgBmp;
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint olP = new Paint(Paint.ANTI_ALIAS_FLAG);   // 统一风格的深色描边
        private final Paint olS = new Paint(Paint.ANTI_ALIAS_FLAG);   // 线条状东西（水草、珊瑚）的描边
        private final Ui ui = new Ui();
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final Path clip = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled, dirty;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String saveKey = baby ? "tank_baby" : "tank";

        private int state = TITLE, shells, shopKind, sel, hoverBtn = -1, placeType, welcome;
        private boolean kUp, kDown, kLeft, kRight;
        private float handX = 700, handY = 450, hvx, hvy, handPress, time, cardT, uiA = 1, shownShells, shellPulse;
        private float shellT, saveT, idleT, saverFeedT, shopT, selX, selY, shopShake, babyT, placeX;
        private float[] btnHover = new float[3];
        private Shader water, sand;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("aquarium", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            text.setTypeface(KidCare.bold());
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            olP.setStyle(Paint.Style.FILL_AND_STROKE);
            olP.setStrokeJoin(Paint.Join.ROUND);
            olP.setStrokeCap(Paint.Cap.ROUND);
            olP.setColor(Toon.OUTLINE);
            olS.setStyle(Paint.Style.STROKE);
            olS.setStrokeCap(Paint.Cap.ROUND);
            olS.setStrokeJoin(Paint.Join.ROUND);
            load();
            shownShells = shells;
            for (int i = 0; i < 18; i++) { Bubble b = obtainBubble(); b.x = LEFT + random.nextFloat() * (RIGHT - LEFT); b.y = 150 + random.nextFloat() * 600; b.r = 3 + random.nextFloat() * 5; b.vy = 30 + random.nextFloat() * 30; }
            setFocusable(true);
        }

        // ------------------------------------------------------------ 存档

        private void load() {
            String s = prefs.getString(saveKey, null);
            fish.clear(); decor.clear();
            boolean ok = false;
            if (s != null) {
                try {
                    String[] parts = s.split("\\|", -1);
                    shells = Integer.parseInt(parts[0]);
                    long last = Long.parseLong(parts[1]);
                    if (parts[2].length() > 0) for (String f : parts[2].split(";")) {
                        String[] v = f.split(",");
                        Fish fi = addFish(Integer.parseInt(v[0]), Float.parseFloat(v[2]), Float.parseFloat(v[3]));
                        fi.size = Float.parseFloat(v[1]);
                        fi.full = 0.5f; fi.born = 9;
                    }
                    if (parts[3].length() > 0) for (String d : parts[3].split(";")) {
                        String[] v = d.split(",");
                        Decor de = new Decor(); de.type = Integer.parseInt(v[0]); de.x = Float.parseFloat(v[1]); de.born = 9;
                        de.t = random.nextFloat() * 20;
                        decor.add(de);
                    }
                    // 离开一会儿再回来：每 2 分钟捡到 1 个贝壳，最多 30 个
                    long mins = (System.currentTimeMillis() - last) / 60000;
                    if (mins >= 2) welcome = (int) Math.min(30, mins / 2) * (baby ? 2 : 1);
                    ok = true;
                } catch (Exception e) {
                    fish.clear(); decor.clear();
                }
            }
            if (!ok) {   // 新的鱼缸：两条小橙鱼、一丛水草、一块石头，15 个贝壳
                shells = 15;
                addFish(0, 500, 400).size = 0.75f;
                addFish(0, 800, 500).size = 0.75f;
                Decor d = new Decor(); d.type = SEAWEED; d.x = 300; d.born = 9; decor.add(d);
                d = new Decor(); d.type = STONE; d.x = 1100; d.born = 9; decor.add(d);
                for (Fish f : fish) { f.full = 0.4f; f.born = 9; }
            }
        }

        private void save() {
            StringBuilder b = new StringBuilder();
            b.append(shells).append('|').append(System.currentTimeMillis()).append('|');
            for (int i = 0; i < fish.size(); i++) {
                Fish f = fish.get(i);
                if (i > 0) b.append(';');
                b.append(f.sp).append(',').append(Math.round(f.size * 100) / 100f).append(',').append((int) f.x).append(',').append((int) f.y);
            }
            b.append('|');
            for (int i = 0; i < decor.size(); i++) {
                Decor d = decor.get(i);
                if (i > 0) b.append(';');
                b.append(d.type).append(',').append((int) d.x);
            }
            prefs.edit().putString(saveKey, b.toString()).apply();
            dirty = false;
        }

        private Fish addFish(int sp, float x, float y) {
            Fish f = new Fish();
            f.sp = sp; f.x = x; f.y = y; f.tx = x; f.ty = y; f.size = 0.6f; f.full = 0.5f;
            f.phase = random.nextFloat() * 10; f.cooldown = 40 + random.nextFloat() * 40;
            f.face = random.nextBoolean() ? 1 : -1;
            f.z = f.tz = random.nextFloat();
            fish.add(f);
            return f;
        }

        // ------------------------------------------------------------ 流程

        void onLeave() {
            hidden = true;
            if (state == PLACE) shells += price(DEC_PRICE[placeType]);   // 还没放下的装饰：先退回贝壳
            if (state != TITLE && state != PAUSE) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
            kUp = kDown = kLeft = kRight = false;
            save();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void startTank() {
            state = TANK; idleT = 0;
            sound(Sfx.OPEN);
            if (musicOn && music != null) music.resume();
            if (welcome > 0) {
                shells += welcome; shellPulse = 1; dirty = true;
                pop(W / 2, 330, "欢迎回来 🐚 +" + welcome, Color.rgb(255, 241, 118), 64, 2.2f);
                sound(Sfx.PEARL);
                welcome = 0;
            }
        }

        // ------------------------------------------------------------ 输入

        boolean back() {
            idleT = 0;
            if (state == SAVER) { exitSaver(); return false; }
            if (state == SHOP) { state = TANK; sound(Sfx.CLICK); return false; }
            if (state == PLACE) { shells += price(DEC_PRICE[placeType]); state = TANK; sound(Sfx.CLICK); return false; }
            if (state == TANK) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                save();
                return false;
            }
            if (state == PAUSE || state == TITLE) { save(); return true; }
            return true;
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
            idleT = 0;
            if (state == SAVER) { if (repeat == 0) exitSaver(); return true; }
            boolean dir = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (state == TANK || state == PLACE) {
                if (dir) { setHeld(k, true); return true; }
                if (isOk(k)) { if (repeat == 0) { if (state == TANK) tapTank(); else placeDecor(); } return true; }
                return false;
            }
            if (state == SHOP) {
                if (repeat > 0 && !dir) return true;
                int n = shopKind == 0 ? SP_NAME.length : DEC_NAME.length, cols = 5;
                int r = sel / cols, cc = sel % cols, old = sel;
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: if (r > 0) sel -= cols; break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (sel + cols < n) sel += cols; break;
                    case KeyEvent.KEYCODE_DPAD_LEFT: if (cc > 0) sel--; break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: if (cc < cols - 1 && sel + 1 < n) sel++; break;
                    default:
                        if (isOk(k)) { buy(); return true; }
                        return false;
                }
                if (old != sel) sound(Sfx.MOVE);
                return true;
            }
            // 卡片
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE && cardT > 0.3f) startTank();
                else if (state == PAUSE) { state = TANK; lastFrame = 0; sound(Sfx.CLICK); if (musicOn && music != null) music.resume(); }
                return true;
            }
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (state == PAUSE) { enterSaver(); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
            }
            return false;
        }

        private static final float[] BTN_X = {1505, 1505, 1505}, BTN_Y = {270, 440, 610};
        private static final String[] BTN_ICON = {"🐠", "🌿", "🌙"};

        private void tapTank() {
            handPress = 1;
            if (hoverBtn >= 0) {
                if (hoverBtn == 2) { enterSaver(); return; }
                state = SHOP; shopKind = hoverBtn; sel = 0; shopT = 0;
                selX = 0; selY = 0;
                kUp = kDown = kLeft = kRight = false;
                sound(Sfx.OPEN);
                return;
            }
            if (handX > RIGHT + 40) return;
            // 撒一小撮鱼食
            int n = 4 + random.nextInt(2);
            for (int i = 0; i < n && flakes.size() < 50; i++) {
                Flake f = new Flake();
                f.x = handX + (random.nextFloat() - 0.5f) * 60;
                f.y = Math.max(110, handY - 20 + (random.nextFloat() - 0.5f) * 20);
                f.ph = random.nextFloat() * 6; f.life = 10;
                int[] fc = {Color.rgb(255, 183, 77), Color.rgb(239, 154, 154), Color.rgb(174, 213, 129)};
                f.color = fc[random.nextInt(3)];
                flakes.add(f);
            }
            sound(Sfx.FEED);
        }

        private void buy() {
            if (shopKind == 0) {
                int price = price(SP_PRICE[sel]);
                if (shells < price) { shopShake = 1; pop(W / 2, 800, "🐚 还不够哦", Color.WHITE, 46, 1.4f); sound(Sfx.NOPE); return; }
                shells -= price; shellPulse = 1; dirty = true;
                if (fish.size() >= FISH_CAP) releaseOne();
                Fish f = addFish(sel, 300 + random.nextFloat() * 900, 40);
                f.vy = 260; f.ty = 300 + random.nextFloat() * 200; f.retarget = 2.5f; f.full = 0.6f;
                f.z = 0.1f; f.tz = 0.2f;   // 新鱼从近处落下来，看得清楚
                splash(f.x, 105);
                pop(f.x, 230, "✨ " + SP_NAME[sel], Color.rgb(255, 241, 118), 46, 1.4f);
                state = TANK;
                sound(Sfx.SPLASH);
            } else {
                int price = price(DEC_PRICE[sel]);
                if (shells < price) { shopShake = 1; pop(W / 2, 800, "🐚 还不够哦", Color.WHITE, 46, 1.4f); sound(Sfx.NOPE); return; }
                shells -= price; shellPulse = 1;
                placeType = sel; placeX = handX = Math.max(LEFT + 40, Math.min(RIGHT - 40, handX));
                state = PLACE;
                sound(Sfx.CLICK);
            }
        }

        /** 住满时让哪种鱼走：数量最多的那种（一样多就挑前面的），这样鱼缸里的种类不会变少。 */
        private int crowdedSpecies() {
            int[] cnt = new int[SP_NAME.length];
            for (Fish f : fish) cnt[f.sp]++;
            int best = 0;
            for (int i = 1; i < cnt.length; i++) if (cnt[i] > cnt[best]) best = i;
            return best;
        }

        /** 送一条鱼游回大海：从鱼缸里拿出来，往水面游、淡出（updateLeaving）。 */
        private void releaseOne() {
            int sp = crowdedSpecies();
            Fish go = null;
            for (Fish f : fish) if (f.sp == sp && (go == null || f.size > go.size)) go = f;   // 最大的那条，长大了去大海
            if (go == null) return;
            fish.remove(go);
            go.leave = 0;
            go.vx = (go.x < W / 2 ? -1 : 1) * 60;
            leaving.add(go);
            pop(go.x, Math.max(200, go.y - 70), "👋 " + SP_NAME[sp] + "游回大海啦", Color.WHITE, 40, 2f);
        }

        private void updateLeaving(float dt) {
            for (int i = leaving.size() - 1; i >= 0; i--) {
                Fish f = leaving.get(i);
                f.leave += dt;
                f.vy += (-170 - f.vy) * Math.min(1, dt * 2);   // 慢慢加速往上游
                f.x += f.vx * dt; f.y += f.vy * dt;
                if (Math.abs(f.vx) > 10) f.face += ((f.vx > 0 ? 1 : -1) - f.face) * Math.min(1, dt * 5);
                f.tilt += (-18 - f.tilt) * Math.min(1, dt * 3);
                if (f.y < 105 && f.eat == 0) { f.eat = 0.001f; splash(f.x, 105); sound(Sfx.SPLASH); }   // eat 借来记"溅过水花了"
                if (f.y < -60 || f.leave > 8) leaving.remove(i);
            }
        }

        private int price(int p) { return baby ? Math.max(1, Math.round(p * 0.7f)) : p; }

        private void placeDecor() {
            if (decor.size() >= DECOR_CAP) decor.remove(0);   // 满了：最早放的那个让位
            Decor d = new Decor(); d.type = placeType; d.x = placeX; d.born = 0; d.t = 0;
            // 按 x 插进去，画的时候前后关系更自然
            int at = 0;
            while (at < decor.size() && decor.get(at).x < d.x) at++;
            decor.add(at, d);
            for (int i = 0; i < 10; i++) bit(d.x + (random.nextFloat() - 0.5f) * DEC_W[d.type], SAND + 10, (random.nextFloat() - 0.5f) * 300, -200 - random.nextFloat() * 200, Color.rgb(255, 224, 178), false);
            state = TANK; dirty = true;
            sound(Sfx.PLACE);
        }

        private void enterSaver() {
            state = SAVER; saverFeedT = 8;
            kUp = kDown = kLeft = kRight = false;
            if (musicOn && music != null) music.resume();
            save();
        }

        private void exitSaver() { state = TANK; idleT = 0; sound(Sfx.CLICK); }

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
            cardT = Math.min(1, cardT + dt / 0.4f);
            shopT = Math.min(1, shopT + dt / 0.35f);
            shellPulse = Math.max(0, shellPulse - dt * 3);
            shopShake = Math.max(0, shopShake - dt * 3);
            handPress = Math.max(0, handPress - dt * 4);
            uiA += ((state == SAVER ? 0 : 1) - uiA) * Math.min(1, dt * 3);
            shownShells += (shells - shownShells) * Math.min(1, dt * 8);
            if (Math.abs(shells - shownShells) < 0.5f) shownShells = shells;
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vx *= (1 - dt * 2); b.vy += 300 * dt; if (b.life <= 0) it.remove();
            }
            updateBubbles(dt);
            if (state == PAUSE) return;

            // 小手：按住加速、松开滑一小段停下
            if (state == TANK || state == PLACE) {
                float ax = (kRight ? 1 : 0) - (kLeft ? 1 : 0), ay = (kDown ? 1 : 0) - (kUp ? 1 : 0);
                float sp = 720;
                hvx += (ax * sp - hvx) * Math.min(1, dt * (ax != 0 ? 5 : 9));
                hvy += (ay * sp - hvy) * Math.min(1, dt * (ay != 0 ? 5 : 9));
                handX = Math.max(50, Math.min(W - 50, handX + hvx * dt));
                handY = Math.max(110, Math.min(H - 60, handY + hvy * dt));
                if (state == PLACE) {
                    placeX += (Math.max(LEFT + 30, Math.min(RIGHT - 30, handX)) - placeX) * Math.min(1, dt * 12);
                }
                hoverBtn = -1;
                if (state == TANK) for (int i = 0; i < 3; i++) if (Math.hypot(handX - BTN_X[i], handY - BTN_Y[i]) < 80) hoverBtn = i;
                idleT += dt;
                if (state == TANK && idleT > 150) enterSaver();   // 很久没人按：自动进屏保
            }
            for (int i = 0; i < 3; i++) btnHover[i] += ((hoverBtn == i ? 1 : 0) - btnHover[i]) * Math.min(1, dt * 10);
            if (state == SHOP) {
                int cols = 5;
                selX += ((sel % cols) - selX) * Math.min(1, dt * 14);
                selY += ((sel / cols) - selY) * Math.min(1, dt * 14);
            }
            if (state == SAVER) {   // 屏保：偶尔自己撒一点鱼食
                saverFeedT -= dt;
                if (saverFeedT <= 0) {
                    saverFeedT = 35 + random.nextFloat() * 20;
                    float fx = LEFT + 150 + random.nextFloat() * (RIGHT - LEFT - 300);
                    for (int i = 0; i < 4; i++) { Flake f = new Flake(); f.x = fx + (random.nextFloat() - 0.5f) * 80; f.y = 115; f.ph = random.nextFloat() * 6; f.life = 10; f.color = Color.rgb(255, 183, 77); flakes.add(f); }
                }
            }
            updateFlakes(dt);
            updateFish(dt);
            updateLeaving(dt);
            updateDecor(dt);
            updateDepth(dt);
            if (state == TITLE) return;
            updateItems(dt);

            // 沙子上慢慢冒出贝壳
            shellT += dt;
            float every = baby ? 12 : 20;
            if (shellT > every) {
                shellT = 0;
                int resting = 0;
                for (Item it : items) if (it.state == 1) resting++;
                if (resting < 6) dropItem(1, LEFT + 60 + random.nextFloat() * (RIGHT - LEFT - 120), SAND - 30, true);
            }
            // 生小鱼
            babyT += dt;
            if (babyT > 12) { babyT = 0; tryBabies(); }
            saveT += dt;
            if (saveT > 15) { saveT = 0; if (dirty) save(); }
        }

        private void updateBubbles(float dt) {
            for (Iterator<Bubble> it = bubbles.iterator(); it.hasNext(); ) {
                Bubble b = it.next();
                b.y -= b.vy * dt; b.ph += dt * 3;
                b.x += (float) Math.sin(b.ph) * 18 * dt;
                if (b.y < 100) { it.remove(); freeBubbles.add(b); }
            }
            if (bubbles.size() < 18 && random.nextFloat() < dt * 2) {
                Bubble b = obtainBubble(); b.x = LEFT + random.nextFloat() * (RIGHT - LEFT); b.y = SAND; b.r = 3 + random.nextFloat() * 5; b.vy = 30 + random.nextFloat() * 30;
            }
        }

        private Bubble obtainBubble() {
            Bubble b = freeBubbles.isEmpty() ? new Bubble() : freeBubbles.remove(freeBubbles.size() - 1);
            b.ph = random.nextFloat() * 6;
            bubbles.add(b);
            return b;
        }

        private void updateFlakes(float dt) {
            for (Iterator<Flake> it = flakes.iterator(); it.hasNext(); ) {
                Flake f = it.next();
                f.ph += dt * 2.5f;
                if (!f.landed) {
                    // 刚撒下去落得快一点，进水后越来越慢，再左右轻轻飘
                    float sink = f.y < 130 ? 160 : 55;
                    f.y += sink * dt;
                    f.x += (float) Math.sin(f.ph) * 22 * dt;
                    if (f.y >= SAND - 6) { f.y = SAND - 6; f.landed = true; }
                } else {
                    f.life -= dt;
                    if (f.life <= 0) it.remove();
                }
            }
        }

        private void updateFish(float dt) {
            for (int i = 0; i < fish.size(); i++) {
                Fish f = fish.get(i);
                f.born += dt;
                f.eat = Math.max(0, f.eat - dt * 3);
                f.full = Math.max(0, f.full - dt * 0.01f);
                f.cooldown -= dt;
                float L = SP_LEN[f.sp] * f.size;
                float speed = SP_SPEED[f.sp] * (0.75f + 0.25f * f.size) * (1 - 0.3f * f.z);   // 远处的鱼在屏幕上走得慢一点
                // 找吃的
                Flake food = null;
                if (f.full < 0.9f && !flakes.isEmpty()) {
                    float bestD = 1e9f;
                    for (Flake fl : flakes) {
                        float d = (fl.x - f.x) * (fl.x - f.x) + (fl.y - f.y) * (fl.y - f.y);
                        if (d < bestD) { bestD = d; food = fl; }
                    }
                }
                float tx, ty;
                if (food != null) {
                    tx = food.x - (f.sp == JELLY || f.sp == SEAHORSE ? 0 : L * 0.4f * Math.signum(f.face)); ty = food.y;
                    speed *= f.sp == JELLY || f.sp == SEAHORSE ? 2.2f : 1.7f;
                    f.tz = 0.12f;   // 抢吃的：游到前面来，和鱼食对得上
                    if (Math.hypot(food.x - f.x - L * 0.4f * f.face, food.y - f.y) < 20 + L * 0.3f || Math.hypot(food.x - f.x, food.y - f.y) < 24 + L * 0.25f) {
                        flakes.remove(food);
                        eat(f);
                    }
                } else {
                    f.retarget -= dt;
                    if (f.retarget <= 0 || Math.hypot(f.tx - f.x, f.ty - f.y) < 30) {
                        f.retarget = 3 + random.nextFloat() * 5;
                        if (random.nextFloat() < 0.6f) f.tz = random.nextFloat();   // 有时游远、有时游近
                        f.tx = LEFT + 40 + random.nextFloat() * (RIGHT - LEFT - 80);
                        if (f.sp == JELLY) f.ty = TOP + random.nextFloat() * 300;
                        else if (f.sp == SEAHORSE) f.ty = 450 + random.nextFloat() * (BOTTOM - 450);
                        else f.ty = TOP + 20 + random.nextFloat() * (BOTTOM - TOP - 40);
                    }
                    tx = f.tx; ty = f.ty;
                }
                float dx = tx - f.x, dy = ty - f.y, d = (float) Math.sqrt(dx * dx + dy * dy) + 0.001f;
                float arrive = Math.min(1, d / 120);   // 快到了就慢慢减速
                float dvx = dx / d * speed * arrive, dvy = dy / d * speed * arrive * 0.8f;
                if (SP_SCHOOL[f.sp] && food == null) {   // 成群：往同伴中间靠、方向跟大家一样、别挤在一起
                    float cx = 0, cy = 0, ax = 0, ay = 0; int n = 0;
                    for (Fish o : fish) {
                        if (o == f || o.sp != f.sp) continue;
                        float ddx = o.x - f.x, ddy = o.y - f.y, dd = (float) Math.sqrt(ddx * ddx + ddy * ddy) + 0.01f;
                        if (dd > 380) continue;
                        cx += o.x; cy += o.y; ax += o.vx; ay += o.vy; n++;
                        f.tz += (o.z - f.tz) * 0.05f;   // 成群的鱼远近也差不多
                        if (dd < 50) { dvx -= ddx / dd * 90; dvy -= ddy / dd * 90; }
                    }
                    if (n > 0) {
                        cx /= n; cy /= n; ax /= n; ay /= n;
                        dvx = dvx * 0.4f + (cx - f.x) * 0.5f + ax * 0.5f;
                        dvy = dvy * 0.4f + (cy - f.y) * 0.5f + ay * 0.5f;
                        float m = (float) Math.hypot(dvx, dvy), mx = speed * 1.1f;
                        if (m > mx) { dvx *= mx / m; dvy *= mx / m; }
                    }
                }
                if (f.sp == JELLY) {   // 水母：一缩一缩往上浮，平时慢慢往下沉
                    float pulse = (float) Math.max(0, Math.sin(time * 2.2f + f.phase));
                    dvy = dvy * 0.6f - pulse * 40 + 12;
                }
                float acc = food != null ? 3.2f : 1.6f;
                f.vx += (dvx - f.vx) * Math.min(1, dt * acc);
                f.vy += (dvy - f.vy) * Math.min(1, dt * acc);
                f.x += f.vx * dt; f.y += f.vy * dt;
                f.z += (f.tz - f.z) * Math.min(1, dt * (food != null ? 1.4f : 0.3f));   // 远近慢慢变，缓进缓出
                float minY = f.born < 3 ? -100 : TOP;
                if (f.x < LEFT) { f.x = LEFT; f.vx = Math.abs(f.vx) * 0.5f; }
                if (f.x > RIGHT) { f.x = RIGHT; f.vx = -Math.abs(f.vx) * 0.5f; }
                if (f.y < minY) { f.y = minY; f.vy = Math.abs(f.vy) * 0.5f; }
                if (f.y > BOTTOM + (f.sp == SEAHORSE ? 20 : 0)) { f.y = BOTTOM; f.vy = -Math.abs(f.vy) * 0.5f; }
                // 转身：缓缓翻过去
                if (f.sp != JELLY && Math.abs(f.vx) > 10) {
                    float want = f.vx > 0 ? 1 : -1;
                    f.face += (want - f.face) * Math.min(1, dt * 5);
                }
                float wantTilt = f.sp == JELLY || f.sp == SEAHORSE ? 0 : (float) Math.toDegrees(Math.atan2(f.vy, Math.abs(f.vx) + 30)) * 0.6f;
                wantTilt = Math.max(-22, Math.min(22, wantTilt));
                f.tilt += (wantTilt - f.tilt) * Math.min(1, dt * 4);
            }
        }

        private void eat(Fish f) {
            f.full = Math.min(1, f.full + 0.25f);
            float old = f.size;
            f.size = Math.min(1, f.size + 0.035f);
            f.eat = 1;
            dirty = true;
            sound(Sfx.NIBBLE);
            for (int i = 0; i < 3; i++) { Bubble b = obtainBubble(); b.x = f.x + f.face * SP_LEN[f.sp] * f.size * 0.45f; b.y = f.y - 6; b.r = 3 + random.nextFloat() * 3; b.vy = 60 + random.nextFloat() * 30; }
            if (old < 1 && f.size >= 1) {
                pop(f.x, f.y - 60, "长大啦 ⭐", Color.rgb(255, 241, 118), 44, 1.3f);
                sparkle(f.x, f.y, 10, Color.rgb(255, 241, 118));
            }
            // 吃饱了很开心：有时候吐出一枚金币
            if (f.full > 0.85f && random.nextFloat() < (baby ? 0.4f : 0.25f)) dropItem(5, f.x, f.y, false);
        }

        private void tryBabies() {
            if (fish.size() >= FISH_CAP) return;
            for (int sp = 0; sp < SP_NAME.length; sp++) {
                Fish a = null, b = null;
                for (Fish f : fish) {
                    if (f.sp != sp || f.size < 0.98f || f.full < 0.55f || f.cooldown > 0) continue;
                    if (a == null) a = f; else if (b == null) { b = f; break; }
                }
                if (b == null) continue;
                if (random.nextFloat() > (baby ? 0.6f : 0.35f)) continue;
                a.cooldown = 90; b.cooldown = 90;
                Fish k = addFish(sp, (a.x + b.x) / 2, (a.y + b.y) / 2);
                k.size = 0.4f; k.full = 0.6f; k.born = 9;
                k.z = k.tz = (a.z + b.z) / 2;
                for (int i = 0; i < 3; i++) pop(k.x + (i - 1) * 40, k.y - 40 - i * 10, "❤", Color.rgb(255, 128, 171), 40 + i * 4, 1.4f);
                pop(k.x, k.y - 110, "小宝宝！", Color.WHITE, 48, 1.6f);
                sparkle(k.x, k.y, 12, Color.rgb(255, 205, 210));
                sound(Sfx.BABY);
                dirty = true;
                return;   // 一次只生一窝
            }
        }

        private void updateDecor(float dt) {
            for (Decor d : decor) {
                d.born += dt;
                d.t += dt;
                if (d.type == BUBBLER) {
                    if (random.nextFloat() < dt * 6) { Bubble b = obtainBubble(); b.x = d.x + rowShift(d.type) + 10 + (random.nextFloat() - 0.5f) * 8; b.y = rowBase(d.type) - 72; b.r = 4 + random.nextFloat() * 6; b.vy = 90 + random.nextFloat() * 40; }
                } else if (d.type == CHEST) {
                    // 宝箱：每过一阵子掀开盖子吐一串泡泡，偶尔吐金币
                    float cyc = d.t % 14;
                    float o = cyc < 10 ? 0 : cyc < 10.6f ? easeOutBack((cyc - 10) / 0.6f) : cyc < 12.5f ? 1 : 1 - easeInOutCubic(Math.min(1, (cyc - 12.5f) / 0.8f));
                    if (d.open < 0.5f && o >= 0.5f) {
                        for (int i = 0; i < 8; i++) { Bubble b = obtainBubble(); b.x = d.x + rowShift(d.type) + (random.nextFloat() - 0.5f) * 60; b.y = rowBase(d.type) - 62; b.r = 5 + random.nextFloat() * 7; b.vy = 80 + random.nextFloat() * 60; }
                        if (random.nextFloat() < 0.35f) dropItem(5, d.x + rowShift(d.type), rowBase(d.type) - 82, false);
                    }
                    d.open = o;
                } else if (d.type == CLAM) {
                    float cyc = d.t % 40;
                    float o = cyc < 30 ? 0 : cyc < 31 ? easeOutCubic(cyc - 30) : cyc < 38 ? 1 : 1 - easeInOutCubic(Math.min(1, (cyc - 38) / 1.2f));
                    if (d.open < 0.9f && o >= 0.9f) dropItem(10, d.x + rowShift(d.type), SAND - 50, true);
                    d.open = o;
                }
            }
        }

        // ------------------------------------------------------------ 景深

        private static final float VX = 745, VY = 440;   // 往远处收的消失点（鱼缸中间）
        private static float depthK(float z) { return 1 - 0.38f * z; }
        private static float projX(float x, float z) { return VX + (x - VX) * (1 - 0.16f * z); }
        private static float projY(float y, float z) { return VY + (y - VY) * (1 - 0.2f * z); }

        /** 装饰分两排：高的（水草、珊瑚、城堡…）站后排，矮的（石头、宝箱、贝…）站前排挡在鱼前面。 */
        private static boolean frontRow(int type) {
            return type == STONE || type == PILE || type == BUBBLER || type == CHEST || type == CLAM || type == ANEMONE;
        }
        private static float rowBase(int type) { return frontRow(type) ? SAND + 40 : SAND + 4; }
        private static float rowK(int type) { return frontRow(type) ? 1 : 0.8f; }
        private float rowShift(int type) { return frontRow(type) ? -cam * 26 : cam * 18; }

        private void updateDepth(float dt) {
            float want = state == SAVER ? (float) Math.sin(time * 0.09f) * 0.7f
                    : state == TANK || state == PLACE ? Math.max(-1, Math.min(1, (handX - VX) / 700)) : cam;
            cam += (want - cam) * Math.min(1, dt * 1.8f);
            // 前景偶尔飘过一个离镜头很近的大泡泡（虚的、淡的）
            fgT -= dt;
            if (fgT <= 0 && fgBubbles.size() < 2) {
                fgT = 7 + random.nextFloat() * 9;
                FgBubble b = new FgBubble();
                b.r = 55 + random.nextFloat() * 55; b.x = 150 + random.nextFloat() * 1200; b.y = H + b.r;
                b.vy = 38 + random.nextFloat() * 22; b.a = 0;
                fgBubbles.add(b);
            }
            for (int i = fgBubbles.size() - 1; i >= 0; i--) {
                FgBubble b = fgBubbles.get(i);
                b.y -= b.vy * dt;
                b.x += (float) Math.sin(time * 0.8f + b.r) * 12 * dt;
                b.a = Math.min(1, b.a + dt / 1.5f);
                if (b.y < 60 - b.r) fgBubbles.remove(i);
            }
        }

        /** 一层水雾：颜色就是那个高度的水色，越往下到沙子越透明，所以只把后面的东西推远、不把沙子染蓝。 */
        private Shader fog;
        private void drawFog(Canvas c, int a) {
            paint.setShader(fog);
            paint.setColor(Color.argb(a, 255, 255, 255));
            c.drawRect(0, Y(80), getWidth(), Y(SAND + 40), paint);
            paint.setShader(null);
        }

        private void drawShadow(Canvas c, Fish f) {
            float k = depthK(f.z), len = SP_LEN[f.sp] * f.size * k;
            float h = Math.max(0, Math.min(1, (SAND - f.y) / (SAND - TOP)));   // 离沙子越近影子越深、越小
            int a = (int) (60 * (1 - 0.75f * h) * (1 - 0.4f * f.z));
            float w = len * (0.75f + 0.5f * h) * 0.5f, cy = SAND + 6 + 38 * (1 - f.z);
            paint.setColor(Color.argb(a, 90, 70, 40));
            float x = projX(f.x, f.z);
            rect.set(X(x - w), Y(cy - w * 0.16f), X(x + w), Y(cy + w * 0.16f));
            c.drawOval(rect, paint);
        }

        private void drawDepthFish(Canvas c, Fish f, float squash, float eat) {
            drawFish(c, f.sp, projX(f.x, f.z), projY(f.y, f.z), f.face, f.tilt, f.size * depthK(f.z), f.phase, squash, eat);
        }

        private void drawRowDecor(Canvas c, boolean front) {
            for (Decor d : decor) {
                if (frontRow(d.type) != front) continue;
                c.save();
                c.translate(rowShift(d.type) * s, 0);
                drawDecor(c, d.type, d.x, rowBase(d.type), rowK(d.type) * (d.born < 0.6f ? easeOutBack(d.born / 0.6f) : 1), d.t, d.open, 1);
                c.restore();
            }
        }

        /** 前景大泡泡的图：开局画一次，之后每帧只贴图（老电视上不卡）。 */
        private Bitmap fgBubbleBitmap() {
            if (fgBmp != null) return fgBmp;
            int n = 160;
            fgBmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            Canvas bc = new Canvas(fgBmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            float r = n / 2f;
            p.setShader(new RadialGradient(r, r, r, new int[]{Color.argb(18, 255, 255, 255), Color.argb(30, 225, 245, 254), Color.argb(130, 225, 245, 254), Color.argb(0, 225, 245, 254)},
                    new float[]{0, 0.7f, 0.9f, 1}, Shader.TileMode.CLAMP));
            bc.drawCircle(r, r, r, p);
            p.setShader(new RadialGradient(r * 0.62f, r * 0.58f, r * 0.3f, Color.argb(150, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP));
            bc.drawCircle(r * 0.62f, r * 0.58f, r * 0.3f, p);
            return fgBmp;
        }

        private void drawFgBubbles(Canvas c) {
            if (fgBubbles.isEmpty()) return;
            Bitmap bm = fgBubbleBitmap();
            paint.setColor(Color.WHITE);
            for (FgBubble b : fgBubbles) {
                float x = b.x - cam * 90;
                float fade = Math.min(b.a, Math.max(0, Math.min(1, (b.y - 60) / 200)));
                paint.setAlpha((int) (255 * fade));
                rect.set(X(x - b.r), Y(b.y - b.r), X(x + b.r), Y(b.y + b.r));
                c.drawBitmap(bm, null, rect, paint);
            }
            paint.setAlpha(255);
        }

        /** 掉一个可以捡的东西：1 贝壳、5 金币、10 珍珠。 */
        private void dropItem(int kind, float x, float y, boolean appear) {
            if (items.size() > 14) return;
            Item it = new Item();
            it.kind = kind; it.x = Math.max(LEFT + 30, Math.min(RIGHT - 30, x)); it.y0 = y; it.y = y;
            it.y1 = SAND - 8 + random.nextFloat() * 22; it.t = appear ? 0.99f : 0; it.state = 0;
            if (appear) { it.y0 = it.y1 - 1; it.t = 0; }
            items.add(it);
        }

        private void updateItems(float dt) {
            float r = baby ? 120 : 85;
            for (Iterator<Item> iter = items.iterator(); iter.hasNext(); ) {
                Item it = iter.next();
                if (it.state == 0) {   // 慢慢沉下去，落地轻轻弹两下
                    float dur = Math.max(0.6f, (it.y1 - it.y0) / 160);
                    it.t = Math.min(1, it.t + dt / dur);
                    it.y = it.y0 + (it.y1 - it.y0) * easeOutBounce(it.t);
                    if (it.t >= 1) it.state = 1;
                } else if (it.state == 1) {
                    it.rest += dt;
                }
                if (it.state < 2 && (state == TANK || state == PLACE) && Math.hypot(handX - it.x, handY - it.y) < r) {
                    it.state = 2; it.fx = it.x; it.fy = it.y; it.ft = 0;
                    sound(it.kind == 1 ? Sfx.SHELL : it.kind == 5 ? Sfx.COIN : Sfx.PEARL);
                    sparkle(it.x, it.y, 8, it.kind == 10 ? Color.WHITE : Color.rgb(255, 224, 130));
                }
                if (it.state == 2) {   // 飞到左上角的贝壳计数上
                    it.ft = Math.min(1, it.ft + dt / 0.7f);
                    float e = easeInOutCubic(it.ft);
                    it.x = it.fx + (90 - it.fx) * e;
                    it.y = it.fy + (60 - it.fy) * e - (float) Math.sin(it.ft * Math.PI) * 160;
                    if (it.ft >= 1) {
                        int v = it.kind * (baby ? 2 : 1);
                        shells = Math.min(99999, shells + v); shellPulse = 1; dirty = true;
                        iter.remove();
                    }
                }
            }
        }

        private void splash(float x, float y) {
            for (int i = 0; i < 14; i++) bit(x + (random.nextFloat() - 0.5f) * 40, y, (random.nextFloat() - 0.5f) * 400, -150 - random.nextFloat() * 250, Color.rgb(225, 245, 254), false);
        }

        private void sparkle(float x, float y, int n, int color) {
            for (int i = 0; i < n; i++) {
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 80 + random.nextFloat() * 200;
                bit(x, y, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp - 80, color, i % 2 == 0);
            }
        }

        private void bit(float x, float y, float vx, float vy, int color, boolean star) {
            if (bits.size() > 160) return;
            Bit b = new Bit(); b.x = x; b.y = y; b.vx = vx; b.vy = vy; b.max = b.life = 0.6f + random.nextFloat() * 0.4f; b.color = color; b.star = star;
            bits.add(b);
        }

        private void pop(float x, float y, String s, int color, float size, float life) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = life; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        private static float easeOutBounce(float t) {
            float n1 = 7.5625f, d1 = 2.75f;
            if (t < 1 / d1) return n1 * t * t;
            if (t < 2 / d1) { t -= 1.5f / d1; return n1 * t * t + 0.75f; }
            if (t < 2.5f / d1) { t -= 2.25f / d1; return n1 * t * t + 0.9375f; }
            t -= 2.625f / d1; return n1 * t * t + 0.984375f;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
            shaderH = -1;
        }

        /** 描边笔：线宽 sw（当前画布单位），透明度跟着 alpha。 */
        private Paint olLine(float sw, int alpha) {
            olS.setStrokeWidth(sw);
            olS.setColor((Toon.OUTLINE & 0x00FFFFFF) | (alpha << 24));
            return olS;
        }

        private Paint ol(float sw, int alpha) {
            olP.setStrokeWidth(sw);
            olP.setColor((Toon.OUTLINE & 0x00FFFFFF) | (alpha << 24));
            return olP;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (shaderH != h) {
                water = new LinearGradient(0, Y(0), 0, Y(SAND), Color.rgb(100, 210, 240), Color.rgb(13, 71, 161), Shader.TileMode.CLAMP);
                sand = new LinearGradient(0, Y(SAND - 30), 0, Y(H), Color.rgb(255, 236, 179), Color.rgb(215, 180, 120), Shader.TileMode.CLAMP);
                fog = new LinearGradient(0, Y(0), 0, Y(SAND + 40), new int[]{Color.rgb(100, 210, 240), Color.rgb(30, 100, 185), Color.argb(0, 40, 110, 190)},
                        new float[]{0, (SAND - 50) / (SAND + 40), 1}, Shader.TileMode.CLAMP);
                shaderH = h;
            }
            float dim = state == SAVER ? 1 - uiA : 0;   // 屏保：水稍微暗一点
            paint.setColor(Color.WHITE);
            paint.setShader(water);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawRays(c);
            // 远处的礁石剪影
            paint.setColor(Color.argb(70, 13, 50, 120));
            path.reset();
            float rs = cam * 45;   // 最远的礁石跟镜头走得最多
            path.moveTo(X(-80), Y(SAND));
            for (float x = -80; x <= W + 80; x += 40) path.lineTo(X(x + rs), Y(SAND - 90 - 60 * (float) Math.abs(Math.sin(x / 210)) - 30 * (float) Math.sin(x / 77)));
            path.lineTo(X(W + 80), Y(SAND)); path.close();
            c.drawPath(path, paint);
            // 水面
            paint.setColor(Color.argb(120, 255, 255, 255));
            path.reset();
            path.moveTo(X(0), Y(0));
            for (float x = 0; x <= W; x += 40) path.lineTo(X(x), Y(92 + 6 * (float) Math.sin(x / 90 + time * 1.5f)));
            path.lineTo(X(W), Y(0)); path.close();
            c.drawPath(path, paint);
            // 沙子
            paint.setColor(Color.WHITE);
            paint.setShader(sand);
            path.reset();
            path.moveTo(X(0), Y(H));
            for (float x = 0; x <= W; x += 40) path.lineTo(X(x), Y(SAND - 8 * (float) Math.sin(x / 160) - 5 * (float) Math.sin(x / 53)));
            path.lineTo(X(W), Y(H)); path.close();
            c.drawPath(path, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(60, 160, 120, 70));
            for (int i = 0; i < 30; i++) c.drawCircle(X((i * 373) % 1580 + 10), Y(SAND + 20 + (i * 97) % 90), 4 * s, paint);

            drawRowDecor(c, false);   // 后排装饰
            drawFog(c, 34);
            for (Fish f : fish) drawShadow(c, f);
            // 鱼从远到近画；中间隔两层水雾，越远被盖得越多
            int n = fish.size();
            if (order.length < n) order = new Fish[n + 8];
            for (int i = 0; i < n; i++) {
                Fish f = fish.get(i);
                int j = i - 1;
                while (j >= 0 && order[j].z < f.z) { order[j + 1] = order[j]; j--; }
                order[j + 1] = f;
            }
            int fogStep = 0;
            for (int i = 0; i <= n; i++) {
                float z = i < n ? order[i].z : -1;
                while (fogStep < 2 && z < (fogStep == 0 ? 0.66f : 0.33f)) {
                    drawFog(c, 26);
                    fogStep++;
                    if (fogStep == 2) drawFlakes(c);   // 鱼食在近处那一层
                }
                if (i < n) {
                    Fish f = order[i];
                    float sq = f.eat > 0 ? (float) Math.sin(f.eat * Math.PI) * 0.12f : 0;
                    drawDepthFish(c, f, sq, f.eat);
                }
            }
            for (int i = 0; i < n; i++) order[i] = null;
            for (Fish f : leaving) {   // 游回大海的鱼：出了水面就慢慢变淡
                int al = (int) (255 * Math.max(0, Math.min(1, (f.y + 60) / 160)));
                if (al <= 0) continue;
                float lx = projX(f.x, f.z), ly = projY(f.y, f.z);
                if (al < 255) c.saveLayerAlpha(X(lx - 160), Y(ly - 160), X(lx + 160), Y(ly + 160), al);   // 只开鱼周围一小块，老电视上不卡
                drawDepthFish(c, f, 0, 0);
                if (al < 255) c.restore();
            }
            drawRowDecor(c, true);    // 前排装饰挡在鱼前面
            for (Item it : items) if (it.state < 2) drawItem(c, it.kind, it.x, it.y, 1 + 0.08f * (float) Math.sin(time * 4 + it.x));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f * s);
            for (Bubble b : bubbles) {
                paint.setColor(Color.argb(150, 225, 245, 254));
                c.drawCircle(X(b.x), Y(b.y), b.r * s, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            for (Bubble b : bubbles) {
                paint.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(X(b.x - b.r * 0.35f), Y(b.y - b.r * 0.35f), b.r * 0.3f * s, paint);
            }
            drawFgBubbles(c);
            if (dim > 0.01f) { paint.setColor(Color.argb((int) (70 * dim), 0, 10, 40)); c.drawRect(0, 0, w, h, paint); }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(26 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    Emo.text(c, "★", X(b.x), Y(b.y) + 9 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
                }
            }
            for (Item it : items) if (it.state == 2) drawItem(c, it.kind, it.x, it.y, 1 + 0.3f * (float) Math.sin(it.ft * Math.PI));
            if (state == PLACE) {
                float ps = rowShift(placeType);
                c.save(); c.translate(ps * s, 0);
                drawDecor(c, placeType, placeX, rowBase(placeType), rowK(placeType) * (1 + 0.04f * (float) Math.sin(time * 6)), time, 0, 0.6f);
                c.restore();
                paint.setColor(Color.argb(120, 255, 255, 255));
                c.drawCircle(X(placeX + ps), Y(rowBase(placeType) + 28), 10 * s, paint);
            }
            for (Pop p : pops) {
                float t = p.age / p.life, k = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 70 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f));
                c.save();
                c.scale(k, k, X(p.x), Y(y));
                boolean light = Color.red(p.color) + Color.green(p.color) > 400;
                ui.label(c, p.s, p.x, y, p.size, (p.color & 0x00FFFFFF) | (a << 24),
                        light ? (Toon.OUTLINE & 0x00FFFFFF) | (a << 24) : Color.argb(a, 255, 255, 255), Paint.Align.CENTER);
                c.restore();
            }
            if (uiA > 0.01f && state != TITLE) drawHud(c);
            if (state == SHOP) drawShop(c);
            if ((state == TANK || state == PLACE) && uiA > 0.5f) drawHand(c);
            if (state == SAVER && uiA < 0.3f) {
                text.setTextSize(26 * s);
                text.setColor(Color.argb((int) (90 + 60 * Math.sin(time * 1.2f)), 255, 255, 255));
                Emo.text(c, "按任意键回来", X(W / 2), Y(H - 26), text);
            }
            if ((state == TITLE || state == PAUSE) && cardT > 0) drawCard(c);
        }

        private void drawFlakes(Canvas c) {
            for (Flake f : flakes) {
                int a = (int) (255 * Math.min(1, f.life / 1.5f));
                paint.setColor((f.color & 0xFFFFFF) | (a << 24));
                c.save();
                c.rotate((float) Math.sin(f.ph) * 40, X(f.x), Y(f.y));
                rect.set(X(f.x - 7), Y(f.y - 4), X(f.x + 7), Y(f.y + 4));
                c.drawRoundRect(rect, 3 * s, 3 * s, paint);
                c.restore();
            }
        }

        private void drawRays(Canvas c) {
            for (int i = 0; i < 5; i++) {
                float x = 150 + i * 330 + (float) Math.sin(time * 0.3f + i) * 60 + cam * 20;
                int a = (int) (26 + 14 * Math.sin(time * 0.7f + i * 1.7f));
                paint.setColor(Color.argb(a, 255, 255, 255));
                path.reset();
                path.moveTo(X(x - 40), Y(90));
                path.lineTo(X(x + 50), Y(90));
                path.lineTo(X(x - 120 + 150), Y(SAND));
                path.lineTo(X(x - 260 + 150), Y(SAND));
                path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawItem(Canvas c, int kind, float x, float y, float k) {
            c.save();
            c.translate(X(x), Y(y));
            c.scale(s * k, s * k);
            if (kind == 1) {   // 扇贝壳
                paint.setColor(Color.rgb(255, 171, 145));
                path.reset();
                path.moveTo(0, 14);
                path.lineTo(-24, -4);
                path.quadTo(0, -34, 24, -4);
                path.close();
                rect.set(-8, 10, 8, 18);
                c.drawRoundRect(rect, 3, 3, ol(6, 255));
                c.drawPath(path, olP);
                c.drawPath(path, paint);
                paint.setColor(Color.rgb(255, 204, 188));
                paint.setStrokeWidth(3);
                for (int i = -2; i <= 2; i++) c.drawLine(0, 12, i * 9, -16 + Math.abs(i) * 3, paint);
                paint.setColor(Color.rgb(255, 138, 101));
                rect.set(-8, 10, 8, 18);
                c.drawRoundRect(rect, 3, 3, paint);
            } else if (kind == 5) {   // 金币
                c.drawCircle(0, 0, 20, ol(6, 255));
                paint.setColor(Color.rgb(255, 160, 0));
                c.drawCircle(0, 0, 20, paint);
                paint.setColor(Color.rgb(255, 213, 79));
                c.drawCircle(0, -1, 17, paint);
                paint.setColor(Color.rgb(255, 160, 0));
                text.setTextSize(22);
                text.setColor(Color.rgb(230, 130, 0));
                Emo.text(c, "★", 0, 7, text);
                paint.setColor(Color.argb(170, 255, 255, 255));
                c.drawCircle(-7, -8, 4, paint);
            } else {   // 珍珠
                paint.setColor(Color.argb(90, 255, 255, 255));
                c.drawCircle(0, 0, 24, paint);
                c.drawCircle(0, 0, 16, ol(6, 255));
                paint.setColor(Color.rgb(250, 245, 255));
                c.drawCircle(0, 0, 16, paint);
                paint.setColor(Color.rgb(225, 215, 240));
                c.drawCircle(4, 4, 10, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(-5, -6, 5, paint);
            }
            c.restore();
        }

        /** 画一条鱼：原点在身体中间，face = 1 朝右、-1 朝左（中间值是正在翻身）。 */
        private void drawFish(Canvas c, int sp, float x, float y, float face, float tilt, float size, float phase, float squash, float eat) {
            float L = SP_LEN[sp];
            c.save();
            c.translate(X(x), Y(y));
            float fsx = Math.abs(face) < 0.12f ? (face < 0 ? -0.12f : 0.12f) : face;
            c.rotate(tilt * Math.signum(fsx));
            c.scale(s * size * fsx * (1 + squash), s * size * (1 - squash * 0.6f));
            int a1 = SP_C1[sp], a2 = SP_C2[sp];
            float tw = (float) Math.sin(time * (sp == JELLY ? 2.2f : 7) + phase);
            if (FishPics.draw(c, sp, L, tw, phase, eat, time, tw * 3, SP_TAIL[sp], L * SP_BH[sp])) { c.restore(); return; }
            if (sp == SEAHORSE) drawSeahorse(c, L, a1, a2, tw);
            else if (sp == JELLY) drawJelly(c, L, a1, a2, phase);
            else if (sp == PUFFER) {
                float r = L * 0.45f * (1 + 0.3f * eat);
                paint.setColor(a2);
                path.reset();
                path.moveTo(-r * 0.85f, 0); path.lineTo(-r * 1.45f, -r * 0.5f + tw * 6); path.lineTo(-r * 1.45f, r * 0.5f + tw * 6); path.close();
                c.drawPath(path, ol(L * 0.045f, 255));
                c.drawPath(path, paint);
                for (int i = 0; i < 12; i++) {
                    double ang = i * Math.PI * 2 / 12;
                    c.drawCircle((float) Math.cos(ang) * r * 1.04f, (float) Math.sin(ang) * r * 1.04f, r * 0.11f, paint);
                }
                c.drawCircle(0, 0, r, ol(L * 0.045f, 255));
                paint.setColor(a1);
                c.drawCircle(0, 0, r, paint);
                paint.setColor(Color.rgb(255, 248, 225));
                rect.set(-r * 0.7f, 0, r * 0.7f, r * 0.92f);
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(150, 255, 255, 255));   // 小高光
                c.drawCircle(-r * 0.3f, -r * 0.62f, r * 0.12f, paint);
                paint.setColor(Color.argb(140, 200, 120, 30));
                for (int i = 0; i < 5; i++) c.drawCircle(-r * 0.5f + i * r * 0.22f, -r * 0.45f + (i % 2) * r * 0.15f, r * 0.08f, paint);
                eye(c, r * 0.42f, -r * 0.22f, r * 0.24f);
                blush(c, r * 0.52f, r * 0.2f, r * 0.12f);
                paint.setColor(Color.rgb(240, 98, 146));
                c.drawCircle(r * 0.9f, r * 0.12f, r * 0.1f, paint);
            } else {
                float bh = L * SP_BH[sp];
                int tail = SP_TAIL[sp], fin = SP_FIN[sp];
                float tws = tw * L * 0.07f;
                // 尾巴
                paint.setColor(tail == 2 ? ((a2 & 0xFFFFFF) | 0xC8000000) : a1);
                if (sp == 10) paint.setColor(Color.argb(200, 179, 136, 255));
                path.reset();
                if (tail == 0) {
                    path.moveTo(-L * 0.38f, 0);
                    path.quadTo(-L * 0.6f, -bh * 0.1f + tws, -L * 0.72f, -bh * 0.5f + tws);
                    path.quadTo(-L * 0.6f, tws, -L * 0.72f, bh * 0.5f + tws);
                    path.quadTo(-L * 0.6f, bh * 0.1f + tws, -L * 0.38f, 0);
                } else if (tail == 1) {
                    path.moveTo(-L * 0.36f, 0);
                    path.quadTo(-L * 0.55f, -bh * 0.7f + tws, -L * 0.7f, -bh * 0.35f + tws);
                    path.quadTo(-L * 0.78f, tws, -L * 0.7f, bh * 0.35f + tws);
                    path.quadTo(-L * 0.55f, bh * 0.7f + tws, -L * 0.36f, 0);
                } else {   // 长长的飘带尾，一波一波地摆
                    float tw2 = (float) Math.sin(time * 5 + phase + 1.2f) * L * 0.1f;
                    path.moveTo(-L * 0.36f, 0);
                    path.cubicTo(-L * 0.6f, -bh * 0.9f + tws, -L * 0.85f, -bh * 0.7f + tw2, -L * 1.05f, -bh * 0.55f + tw2);
                    path.quadTo(-L * 0.85f, tws, -L * 1.05f, bh * 0.6f + tw2);
                    path.cubicTo(-L * 0.85f, bh * 0.75f + tw2, -L * 0.6f, bh * 0.9f + tws, -L * 0.36f, 0);
                }
                float osw = L * 0.045f;
                c.drawPath(path, ol(osw, 255));
                c.drawPath(path, paint);
                // 背鳍 / 腹鳍
                paint.setColor(fin == 2 ? ((a2 & 0xFFFFFF) | 0xC8000000) : sp == 11 ? a2 : darker(a1));
                path.reset();
                if (fin == 0) {
                    path.moveTo(-L * 0.15f, -bh * 0.42f);
                    path.quadTo(L * 0.0f, -bh * 0.78f, L * 0.14f, -bh * 0.4f);
                    path.close();
                } else if (fin == 1) {   // 高高的帆
                    path.moveTo(-L * 0.25f, -bh * 0.4f);
                    path.quadTo(-L * 0.15f, -bh * 1.15f + tws * 0.3f, L * 0.12f, -bh * 1.0f + tws * 0.3f);
                    path.lineTo(L * 0.18f, -bh * 0.38f);
                    path.close();
                    path.moveTo(-L * 0.18f, bh * 0.4f);
                    path.quadTo(-L * 0.1f, bh * 0.9f, L * 0.08f, bh * 0.4f);
                    path.close();
                } else {   // 飘带鳍
                    float tw2 = (float) Math.sin(time * 5 + phase) * L * 0.06f;
                    path.moveTo(-L * 0.25f, -bh * 0.38f);
                    path.cubicTo(-L * 0.25f, -bh * 1.3f, -L * 0.6f, -bh * 1.2f + tw2, -L * 0.75f, -bh * 0.9f + tw2);
                    path.quadTo(-L * 0.45f, -bh * 0.7f, L * 0.15f, -bh * 0.4f);
                    path.close();
                    path.moveTo(-L * 0.2f, bh * 0.38f);
                    path.cubicTo(-L * 0.2f, bh * 1.3f, -L * 0.55f, bh * 1.2f - tw2, -L * 0.7f, bh * 0.95f - tw2);
                    path.quadTo(-L * 0.4f, bh * 0.7f, L * 0.1f, bh * 0.4f);
                    path.close();
                }
                c.drawPath(path, ol(osw, 255));
                c.drawPath(path, paint);
                // 身体
                paint.setColor(a1);
                rect.set(-L / 2, -bh / 2, L / 2, bh / 2);
                c.drawOval(rect, ol(osw, 255));
                c.drawOval(rect, paint);
                c.save();
                clip.reset();
                clip.addOval(rect, Path.Direction.CW);
                c.clipPath(clip);
                int pat = SP_PAT[sp];
                if (pat == 1) {
                    paint.setColor(a2);
                    for (int i = -1; i <= 1; i++) c.drawRect(i * L * 0.24f - L * 0.05f + L * 0.06f, -bh, i * L * 0.24f + L * 0.05f + L * 0.06f, bh, paint);
                } else if (pat == 2) {
                    paint.setColor(a2);
                    for (int i = 0; i < 7; i++) c.drawCircle(-L * 0.32f + i * L * 0.1f, (i % 2 == 0 ? -1 : 1) * bh * 0.18f, L * 0.045f, paint);
                } else if (pat == 3) {   // 霓虹：一条亮蓝横线 + 红肚皮
                    paint.setColor(a2);
                    c.drawRect(-L / 2, bh * 0.05f, L * 0.1f, bh / 2, paint);
                    paint.setColor(Color.rgb(128, 255, 255));
                    c.drawRect(-L / 2, -bh * 0.12f, L * 0.4f, bh * 0.04f, paint);
                } else if (pat == 4) {
                    int[] rb = {Color.rgb(239, 83, 80), Color.rgb(255, 167, 38), Color.rgb(255, 238, 88), Color.rgb(102, 187, 106), Color.rgb(66, 165, 245), Color.rgb(171, 71, 188)};
                    for (int i = 0; i < 6; i++) { paint.setColor(rb[i]); c.drawRect(-L / 2 + i * L / 6f, -bh, -L / 2 + (i + 1) * L / 6f, bh, paint); }
                } else if (pat == 5) {
                    paint.setColor(a2);
                    c.drawRect(-L / 2, -bh / 2, -L * 0.15f, bh / 2, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    c.drawRect(-L * 0.15f, -bh / 2, -L * 0.08f, bh / 2, paint);
                }
                paint.setColor(Color.argb(45, 40, 20, 40));   // 下半身暗一点
                rect.set(-L * 0.6f, bh * 0.12f, L * 0.6f, bh * 0.9f);
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(70, 255, 255, 255));   // 肚皮高光
                rect.set(-L * 0.3f, -bh * 0.4f, L * 0.25f, -bh * 0.12f);
                c.drawOval(rect, paint);
                paint.setColor(Color.argb(150, 255, 255, 255));   // 小高光
                c.drawCircle(-L * 0.12f, -bh * 0.28f, Math.max(2.5f, L * 0.035f), paint);
                c.restore();
                if (sp == 3 || sp == 10 || sp == 11) {   // 月光鱼 / 彩虹鱼 / 金冠鱼：一闪一闪
                    float tl = (float) Math.sin(time * 3 + phase);
                    if (tl > 0.4f) {
                        text.setTextSize(L * 0.28f);
                        text.setColor(Color.argb((int) (255 * (tl - 0.4f) / 0.6f), 255, 255, 255));
                        Emo.text(c, "★", -L * 0.05f, -bh * 0.5f, text);
                    }
                }
                if (sp == 8) {   // 小灯笼鱼：头上一盏会呼吸的小灯
                    paint.setColor(Color.rgb(26, 35, 126));
                    paint.setStrokeWidth(3);
                    c.drawLine(L * 0.22f, -bh * 0.42f, L * 0.52f, -bh * 0.95f, paint);
                    float gl = 0.6f + 0.4f * (float) Math.sin(time * 2.5f + phase);
                    paint.setColor(Color.argb((int) (100 * gl), 255, 241, 118));
                    c.drawCircle(L * 0.52f, -bh * 0.95f, 22 * gl, paint);
                    paint.setColor(a2);
                    c.drawCircle(L * 0.52f, -bh * 0.95f, 7, paint);
                }
                eye(c, L * 0.28f, -bh * 0.1f, Math.max(6, L * 0.085f));
                blush(c, L * 0.3f, bh * 0.14f, L * 0.05f);
                paint.setColor(Color.argb(150, 0, 0, 0));
                c.drawCircle(L * 0.47f, bh * 0.06f, 2.5f + eat * 3, paint);
            }
            c.restore();
        }

        private static int darker(int col) {
            return Color.argb(Color.alpha(col), (int) (Color.red(col) * 0.8f), (int) (Color.green(col) * 0.8f), (int) (Color.blue(col) * 0.8f));
        }

        private void drawSeahorse(Canvas c, float L, int a1, int a2, float tw) {
            // 竖着的小海马：头在上、尾巴卷在下面，原点在肚子
            float bob = tw * 3;
            Paint o = ol(L * 0.05f, 255);
            for (int i = 0; i < 7; i++) {
                float t = i / 6f;
                c.drawCircle(-L * 0.05f - (float) Math.sin(t * 2.6f) * L * 0.12f, -L * 0.15f + t * L * 0.75f + bob, L * (0.2f - t * 0.13f), o);
            }
            c.drawCircle(L * 0.04f, -L * 0.42f + bob, L * 0.2f, o);
            rect.set(L * 0.1f, -L * 0.46f + bob, L * 0.42f, -L * 0.34f + bob);
            c.drawRoundRect(rect, L * 0.06f, L * 0.06f, o);
            paint.setColor(a1);
            for (int i = 0; i < 7; i++) {   // 身体一节一节往下变细，再往里卷
                float t = i / 6f;
                float bx = -L * 0.05f - (float) Math.sin(t * 2.6f) * L * 0.12f, by = -L * 0.15f + t * L * 0.75f + bob;
                c.drawCircle(bx, by, L * (0.2f - t * 0.13f), paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(L * 0.07f);
            rect.set(-L * 0.18f, L * 0.48f + bob, L * 0.04f, L * 0.7f + bob);
            c.drawArc(rect, -90, 270, false, paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(L * 0.04f, -L * 0.42f + bob, L * 0.2f, paint);   // 头
            rect.set(L * 0.1f, -L * 0.46f + bob, L * 0.42f, -L * 0.34f + bob);   // 小长嘴
            c.drawRoundRect(rect, L * 0.06f, L * 0.06f, paint);
            paint.setColor(a2);   // 肚皮
            rect.set(-L * 0.02f, -L * 0.22f + bob, L * 0.14f, L * 0.28f + bob);
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(200, 255, 224, 130));   // 背鳍呼扇呼扇
            path.reset();
            path.moveTo(-L * 0.22f, -L * 0.1f + bob);
            path.lineTo(-L * 0.42f - tw * L * 0.06f, 0 + bob);
            path.lineTo(-L * 0.24f, L * 0.16f + bob);
            path.close();
            c.drawPath(path, paint);
            paint.setColor(darker(a1));   // 头顶小冠
            path.reset();
            path.moveTo(-L * 0.08f, -L * 0.56f + bob);
            path.lineTo(-L * 0.02f, -L * 0.72f + bob);
            path.lineTo(L * 0.06f, -L * 0.6f + bob);
            path.lineTo(L * 0.12f, -L * 0.7f + bob);
            path.lineTo(L * 0.14f, -L * 0.52f + bob);
            path.close();
            c.drawPath(path, paint);
            eye(c, L * 0.08f, -L * 0.45f + bob, L * 0.08f);
            blush(c, L * 0.1f, -L * 0.33f + bob, L * 0.05f);
        }

        private void drawJelly(Canvas c, float L, int a1, int a2, float phase) {
            float p = (float) Math.max(0, Math.sin(time * 2.2f + phase));
            float wq = L * 0.55f * (1 - 0.12f * p), hq = L * 0.45f * (1 + 0.1f * p);
            // 触须：几条波浪线
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4);
            paint.setColor((a2 & 0xFFFFFF) | 0x99000000);
            for (int i = 0; i < 5; i++) {
                float bx = -wq * 0.7f + i * wq * 0.35f;
                path.reset();
                path.moveTo(bx, 0);
                for (int k = 1; k <= 6; k++) path.lineTo(bx + (float) Math.sin(time * 3 + k * 0.9f + i + phase) * 7, k * L * 0.13f);
                c.drawPath(path, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            // 发光的伞盖
            float gl = 0.5f + 0.5f * (float) Math.sin(time * 1.5f + phase);
            paint.setColor(Color.argb((int) (40 + 40 * gl), 255, 200, 255));
            rect.set(-wq * 1.3f, -hq * 1.4f, wq * 1.3f, hq * 0.5f);
            c.drawOval(rect, paint);
            rect.set(-wq, -hq, wq, hq);
            c.drawArc(rect, 180, 180, true, ol(L * 0.045f, 200));
            rect.set(-wq, -hq * 0.25f, wq, hq * 0.25f);
            c.drawOval(rect, olP);
            paint.setColor(a1);
            rect.set(-wq, -hq, wq, hq);
            c.drawArc(rect, 180, 180, true, paint);
            rect.set(-wq, -hq * 0.25f, wq, hq * 0.25f);
            c.drawOval(rect, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            rect.set(-wq * 0.6f, -hq * 0.85f, -wq * 0.1f, -hq * 0.45f);
            c.drawOval(rect, paint);
            eye(c, -wq * 0.3f, -hq * 0.25f, L * 0.06f);
            eye(c, wq * 0.3f, -hq * 0.25f, L * 0.06f);
            blush(c, -wq * 0.55f, -hq * 0.05f, L * 0.05f);
            blush(c, wq * 0.55f, -hq * 0.05f, L * 0.05f);
        }

        private void eye(Canvas c, float x, float y, float r) {
            paint.setColor(Color.WHITE);
            c.drawCircle(x, y, r, paint);
            paint.setColor(Color.rgb(33, 33, 33));
            c.drawCircle(x + r * 0.2f, y + r * 0.05f, r * 0.62f, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(x + r * 0.42f, y - r * 0.22f, r * 0.24f, paint);
        }

        private void blush(Canvas c, float x, float y, float r) {
            paint.setColor(Color.argb(110, 255, 128, 171));
            c.drawCircle(x, y, r, paint);
        }

        /** 装饰：原点在底部中间（沙子里）。 */
        private void drawDecor(Canvas c, int type, float x, float baseY, float k, float t, float open, float alpha) {
            c.save();
            c.translate(X(x), Y(baseY));
            c.scale(s * k, s * k);
            int al = (int) (255 * alpha);
            if (DecorPics.draw(c, type, time, x, open, al)) { c.restore(); return; }
            float sway = (float) Math.sin(time * 1.3f + x * 0.01f);
            switch (type) {
                case SEAWEED: {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    int[] g = {Color.rgb(67, 160, 71), Color.rgb(102, 187, 106), Color.rgb(46, 125, 50)};
                    for (int i = 0; i < 3; i++) {
                        paint.setColor((g[i] & 0xFFFFFF) | (al << 24));
                        paint.setStrokeWidth(16 - i * 2);
                        float bx = (i - 1) * 26, hh = 170 + i * 40 - (i == 2 ? 60 : 0);
                        path.reset();
                        path.moveTo(bx, 0);
                        path.cubicTo(bx - 30 + sway * 10, -hh * 0.33f, bx + 30 + sway * 20, -hh * 0.66f, bx + sway * 30, -hh);
                        c.drawPath(path, olLine(16 - i * 2 + 9, al));
                        c.drawPath(path, paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                    break;
                }
                case CORAL: {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(18);
                    paint.setColor(Color.argb(al, 255, 112, 112));
                    float sw = sway * 4;
                    Paint ln = olLine(27, al);
                    c.drawLine(0, 0, 0, -90, ln);
                    c.drawLine(0, -50, -45 + sw, -110, ln);
                    c.drawLine(0, -60, 45 + sw, -130, ln);
                    c.drawLine(0, -90, 8 + sw, -160, ln);
                    c.drawLine(-45 + sw, -110, -60 + sw, -150, ln);
                    Paint dot = ol(9, al);
                    c.drawCircle(-60 + sw, -150, 13, dot);
                    c.drawCircle(45 + sw, -130, 13, dot);
                    c.drawCircle(8 + sw, -160, 13, dot);
                    c.drawLine(0, 0, 0, -90, paint);
                    c.drawLine(0, -50, -45 + sw, -110, paint);
                    c.drawLine(0, -60, 45 + sw, -130, paint);
                    c.drawLine(0, -90, 8 + sw, -160, paint);
                    c.drawLine(-45 + sw, -110, -60 + sw, -150, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.argb(al, 255, 171, 145));
                    c.drawCircle(-60 + sw, -150, 13, paint);
                    c.drawCircle(45 + sw, -130, 13, paint);
                    c.drawCircle(8 + sw, -160, 13, paint);
                    c.drawCircle(-45 + sw, -110, 11, paint);
                    break;
                }
                case KELP: {
                    paint.setColor(Color.argb(al, 124, 179, 66));
                    for (int i = 0; i < 2; i++) {
                        float bx = (i - 0.5f) * 36, hh = 360 - i * 70;
                        path.reset();
                        path.moveTo(bx - 10, 0);
                        for (int j = 1; j <= 8; j++) {
                            float yy = -hh * j / 8f, off = (float) Math.sin(time * 1.2f + j * 0.7f + i) * 6 * j / 4f;
                            path.lineTo(bx - 14 + off + (j % 2) * 6, yy);
                        }
                        for (int j = 8; j >= 1; j--) {
                            float yy = -hh * j / 8f, off = (float) Math.sin(time * 1.2f + j * 0.7f + i) * 6 * j / 4f;
                            path.lineTo(bx + 14 + off - (j % 2) * 6, yy + 10);
                        }
                        path.lineTo(bx + 10, 0);
                        path.close();
                        c.drawPath(path, ol(9, al));
                        c.drawPath(path, paint);
                        paint.setColor(Color.argb(al, 85, 139, 47));
                    }
                    break;
                }
                case STONE: {
                    paint.setColor(Color.argb(al, 144, 164, 174));
                    rect.set(-55, -70, 55, 8);
                    c.drawOval(rect, ol(9, al));
                    c.drawOval(rect, paint);
                    paint.setColor(Color.argb(al, 176, 190, 197));
                    rect.set(-40, -62, 10, -30);
                    c.drawOval(rect, paint);
                    break;
                }
                case PILE: {
                    Paint o = ol(9, al);
                    rect.set(-75, -60, 15, 8); c.drawOval(rect, o);
                    rect.set(-5, -50, 75, 8); c.drawOval(rect, o);
                    rect.set(-40, -110, 30, -45); c.drawOval(rect, o);
                    paint.setColor(Color.argb(al, 120, 144, 156));
                    rect.set(-75, -60, 15, 8); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(al, 161, 136, 127));
                    rect.set(-5, -50, 75, 8); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(al, 176, 190, 197));
                    rect.set(-40, -110, 30, -45); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(al / 2, 255, 255, 255));
                    rect.set(-25, -102, 0, -85); c.drawOval(rect, paint);
                    break;
                }
                case CASTLE: {
                    int wall = Color.argb(al, 248, 187, 208), dark = Color.argb(al, 236, 64, 122), roof = Color.argb(al, 171, 71, 188);
                    Paint o = ol(9, al);
                    c.drawRect(-70, -150, 70, 0, o);
                    c.drawRect(-100, -200, -55, 0, o);
                    c.drawRect(55, -200, 100, 0, o);
                    for (int i = 0; i < 4; i++) c.drawRect(-70 + i * 40, -170, -50 + i * 40, -150, o);
                    path.reset();
                    path.moveTo(-108, -200); path.lineTo(-77, -265); path.lineTo(-47, -200); path.close();
                    path.moveTo(47, -200); path.lineTo(77, -265); path.lineTo(108, -200); path.close();
                    c.drawPath(path, o);
                    paint.setColor(wall);
                    c.drawRect(-70, -150, 70, 0, paint);
                    c.drawRect(-100, -200, -55, 0, paint);
                    c.drawRect(55, -200, 100, 0, paint);
                    for (int i = 0; i < 4; i++) c.drawRect(-70 + i * 40, -170, -50 + i * 40, -150, paint);
                    paint.setColor(roof);
                    path.reset();
                    path.moveTo(-108, -200); path.lineTo(-77, -265); path.lineTo(-47, -200); path.close();
                    path.moveTo(47, -200); path.lineTo(77, -265); path.lineTo(108, -200); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(dark);
                    rect.set(-26, -80, 26, 0);
                    c.drawRoundRect(rect, 26, 26, paint);
                    c.drawRect(-26, -40, 26, 0, paint);
                    paint.setColor(Color.argb(al, 255, 241, 118));
                    rect.set(-88, -170, -68, -140); c.drawRoundRect(rect, 10, 10, paint);
                    rect.set(67, -170, 87, -140); c.drawRoundRect(rect, 10, 10, paint);
                    paint.setColor(Color.argb(al, 255, 82, 82));   // 小旗子飘呀飘
                    path.reset();
                    path.moveTo(-77, -265); path.lineTo(-77 + 36, -258 + sway * 5); path.lineTo(-77, -248); path.close();
                    c.drawPath(path, paint);
                    paint.setColor(Color.argb(al, 120, 120, 120));
                    c.drawRect(-79, -285, -75, -250, paint);
                    break;
                }
                case BUBBLER: {
                    rect.set(2, -66, 18, -30); c.drawRoundRect(rect, 6, 6, ol(9, al));
                    rect.set(-40, -40, 40, 8); c.drawOval(rect, olP);
                    paint.setColor(Color.argb(al, 120, 144, 156));
                    rect.set(-40, -40, 40, 8); c.drawOval(rect, paint);
                    paint.setColor(Color.argb(al, 96, 125, 139));
                    rect.set(2, -66, 18, -30); c.drawRoundRect(rect, 6, 6, paint);
                    paint.setColor(Color.argb(al, 207, 216, 220));
                    rect.set(-26, -32, -6, -20); c.drawOval(rect, paint);
                    break;
                }
                case CHEST: {
                    c.drawRect(-60, -55, 60, 0, ol(9, al));
                    paint.setColor(Color.argb(al, 121, 85, 72));
                    c.drawRect(-60, -55, 60, 0, paint);
                    paint.setColor(Color.argb(al, 255, 193, 7));
                    c.drawRect(-60, -30, 60, -22, paint);
                    if (open > 0.05f) {   // 里面闪闪的金子
                        paint.setColor(Color.argb(al, 255, 213, 79));
                        rect.set(-50, -70, 50, -42);
                        c.drawOval(rect, paint);
                    }
                    c.save();
                    c.rotate(-55 * open, -60, -55);
                    paint.setColor(Color.argb(al, 141, 103, 82));
                    rect.set(-64, -90, 64, -50);
                    c.drawRoundRect(rect, 30, 20, ol(9, al));
                    c.drawRoundRect(rect, 30, 20, paint);
                    paint.setColor(Color.argb(al, 255, 193, 7));
                    c.drawRect(-8, -64, 8, -46, paint);
                    c.restore();
                    break;
                }
                case CLAM: {
                    rect.set(-55, -40, 55, 8);
                    c.drawArc(rect, 0, 180, true, ol(9, al));
                    paint.setColor(Color.argb(al, 186, 104, 200));
                    c.drawArc(rect, 0, 180, true, paint);
                    c.drawRect(-55, -16, 55, -14, paint);
                    if (open > 0.05f) {
                        paint.setColor(Color.argb(al, 250, 245, 255));
                        c.drawCircle(0, -24, 14, paint);
                        paint.setColor(Color.argb(al, 255, 255, 255));
                        c.drawCircle(-4, -28, 5, paint);
                    }
                    c.save();
                    c.rotate(-50 * open, -50, -16);
                    paint.setColor(Color.argb(al, 206, 147, 216));
                    rect.set(-55, -60, 55, -10);
                    c.drawArc(rect, 180, 180, true, ol(9, al));
                    c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.argb(al, 225, 190, 231));
                    paint.setStrokeWidth(3);
                    for (int i = -2; i <= 2; i++) c.drawLine(0, -16, i * 20, -52 + Math.abs(i) * 6, paint);
                    c.restore();
                    break;
                }
                case MUSHROOM: {
                    rect.set(-40, -110, 40, 0); c.drawRoundRect(rect, 16, 16, ol(9, al));
                    rect.set(-78, -190, 78, -70); c.drawArc(rect, 180, 180, true, olP);
                    paint.setColor(Color.argb(al, 255, 243, 224));
                    rect.set(-40, -110, 40, 0); c.drawRoundRect(rect, 16, 16, paint);
                    paint.setColor(Color.argb(al, 141, 110, 99));
                    rect.set(-16, -55, 16, 0); c.drawRoundRect(rect, 14, 14, paint);
                    float gl = 0.6f + 0.4f * (float) Math.sin(time * 2 + x);
                    paint.setColor(Color.argb((int) (al * gl), 255, 241, 118));
                    c.drawCircle(24, -78, 9, paint);
                    paint.setColor(Color.argb(al, 229, 57, 53));
                    rect.set(-78, -190, 78, -70);
                    c.drawArc(rect, 180, 180, true, paint);
                    paint.setColor(Color.argb(al, 255, 255, 255));
                    c.drawCircle(-38, -110, 12, paint);
                    c.drawCircle(10, -150, 14, paint);
                    c.drawCircle(46, -108, 10, paint);
                    break;
                }
                case ARCH: {
                    paint.setColor(Color.argb(al, 141, 110, 99));
                    path.reset();
                    path.moveTo(-100, 0);
                    path.quadTo(-110, -190, 0, -200);
                    path.quadTo(110, -190, 100, 0);
                    path.lineTo(55, 0);
                    path.quadTo(60, -130, 0, -135);
                    path.quadTo(-60, -130, -55, 0);
                    path.close();
                    c.drawPath(path, ol(9, al));
                    c.drawPath(path, paint);
                    paint.setColor(Color.argb(al, 102, 187, 106));
                    c.drawCircle(-70, -150, 14, paint);
                    c.drawCircle(-50, -175, 10, paint);
                    paint.setColor(Color.argb(al / 2, 255, 255, 255));
                    rect.set(-80, -180, -40, -150); c.drawOval(rect, paint);
                    break;
                }
                case ANEMONE: {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(10);
                    for (int i = 0; i < 9; i++) {
                        float a = -150 + i * 15 + sway * 6;
                        float lx = (float) Math.cos(Math.toRadians(a)) * 80, ly = (float) Math.sin(Math.toRadians(a)) * 80 - 30;
                        paint.setColor(Color.argb(al, 255, 128, 171));
                        path.reset();
                        path.moveTo(0, -30);
                        path.quadTo(lx * 0.5f + sway * 8, ly * 0.6f - 20, lx, ly);
                        c.drawPath(path, olLine(18, al));
                        c.drawPath(path, paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                    rect.set(-38, -44, 38, 6); c.drawOval(rect, ol(9, al));
                    paint.setColor(Color.argb(al, 236, 64, 122));
                    c.drawOval(rect, paint);
                    break;
                }
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            c.restore();
        }

        private void drawHand(Canvas c) {
            float k = 1 - 0.15f * (float) Math.sin(handPress * Math.PI);
            float x = handX, y = handY;
            if (state == PLACE) y = Math.min(handY, SAND - 60);
            // 小手底下一圈光，表示能吸东西的范围
            paint.setColor(Color.argb(40, 255, 255, 255));
            c.drawCircle(X(x), Y(y), (baby ? 70 : 52) * s, paint);
            text.setTextSize(78 * s * k);
            text.setColor(Color.argb(90, 0, 0, 0));
            Emo.text(c, state == PLACE ? "👇" : "✋", X(x) + 4 * s, Y(y + 26) + 4 * s, text);
            text.setColor(Color.WHITE);
            Emo.text(c, state == PLACE ? "👇" : "✋", X(x), Y(y + 26), text);
        }

        private void drawHud(Canvas c) {
            int al = (int) (255 * uiA);
            // 屏保时整排胶囊一起淡出
            boolean layer = al < 250;
            if (layer) c.saveLayerAlpha(0, 0, X(800), Y(110), al);
            ui.pill(c, 40, 28, 210, "🐚", String.valueOf(Math.round(shownShells)), 0xFFFF9F43, shellPulse);
            ui.pill(c, 266, 28, 210, "🐟", fish.size() + "/" + FISH_CAP, 0xFF29B6F6, 0);
            if (baby) ui.pill(c, 492, 28, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
            if (layer) c.restore();
            // 右边三个泡泡按钮
            for (int i = 0; i < 3; i++) {
                float hv = btnHover[i], bob = (float) Math.sin(time * 1.6f + i * 1.3f) * 6;
                float r = 62 * (1 + 0.18f * easeOutBack(Math.min(1, hv)));
                float bx = BTN_X[i], by = BTN_Y[i] + bob;
                paint.setColor(Color.argb((int) (al * (0.35f + 0.35f * hv)), 255, 255, 255));
                c.drawCircle(X(bx), Y(by), r * s, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth((3 + 3 * hv) * s);
                paint.setColor(Color.argb(al, 255, 255, 255));
                c.drawCircle(X(bx), Y(by), r * s, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb((int) (al * 0.8f), 255, 255, 255));
                c.drawCircle(X(bx - r * 0.45f), Y(by - r * 0.45f), r * 0.14f * s, paint);
                text.setTextSize(r * 0.95f * s);
                text.setColor(Color.argb(al, 255, 255, 255));
                if (!DecorPics.drawIcon(c, i, X(bx), Y(by), r * 1.3f * s, al)) Emo.text(c, BTN_ICON[i], X(bx), Y(by + r * 0.33f), text);
            }
            if (state == PLACE) ui.label(c, "◀ ▶  OK 放下", 700, 150, 40, Color.WHITE, Toon.OUTLINE, Paint.Align.CENTER);
        }

        private void drawShop(Canvas c) {
            final int accent = 0xFF0288D1;
            float pw = 1260, ph = 780, cx = W / 2, cy = H / 2, top = cy - ph / 2;
            ui.beginCard(c, shopT * 0.35f, pw, ph, accent);
            if (!DecorPics.drawIcon(c, shopKind, X(cx - 40), Y(top + 64), 66 * s, 255)) emojiAt(c, shopKind == 0 ? "🐠" : "🌿", cx - 40, top + 82, 52);
            ui.label(c, "🐚 " + shells, cx + 10, top + 80, 42, 0xFFFF8F00, 0, Paint.Align.LEFT);
            int n = shopKind == 0 ? SP_NAME.length : DEC_NAME.length, cols = 5;
            float cw = 228, chh = 200, gx = cx - cols * cw / 2, gy = top + 105;
            // 选中框缓动滑过去
            float shake = (float) Math.sin(shopShake * Math.PI * 6) * 14 * shopShake;
            float sx = gx + selX * cw + shake, sy = gy + selY * chh;
            ui.panel(c, sx + 8, sy + 6, sx + cw - 8, sy + chh + 2, 26, 0xFFB3E5FC);   // 价格那行的贝壳不压边框
            for (int i = 0; i < n; i++) {
                float x0 = gx + (i % cols) * cw, y0 = gy + (i / cols) * chh;
                int price = price(shopKind == 0 ? SP_PRICE[i] : DEC_PRICE[i]);
                boolean afford = shells >= price;
                boolean on = i == sel;
                float k = on ? 1.12f : 1;
                if (shopKind == 0) {
                    float bob = on ? (float) Math.sin(time * 3) * 5 : 0;
                    if (FishPics.bounds(i, SP_LEN[i], SP_TAIL[i], rect)) {   // 手绘的鱼：按图真实的范围放进格子，不出框、不压名字
                        float sc = Math.min(165 / rect.width(), 98 / rect.height()) * k;
                        drawFish(c, i, x0 + cw / 2 - rect.centerX() * sc, y0 + 74 - rect.centerY() * sc + bob, 1, 0, sc, i, 0, 0);
                    } else {
                        float sc = Math.min(1.3f, 110 / SP_LEN[i]) * k;
                        drawFish(c, i, x0 + cw / 2, y0 + 80 + bob, 1, 0, sc, i, 0, 0);
                    }
                } else {
                    float fit = DecorPics.fit(i, 110, 88);
                    float sc = (fit > 0 ? fit : Math.min(0.55f, 120 / Math.max(DEC_W[i], 150)) * (i == KELP ? 0.75f : 1)) * k;
                    drawDecor(c, i, x0 + cw / 2, y0 + (fit > 0 ? 130 : 140), sc, time, 0, 1);
                }
                ui.center(c, shopKind == 0 ? SP_NAME[i] : DEC_NAME[i], x0 + cw / 2, y0 + 160, 24, 0xFF6D5A63);
                ui.center(c, "🐚 " + price, x0 + cw / 2, y0 + 189, 30, afford ? 0xFFFF8F00 : 0xFFB0A4AA);
            }
            if (shopKind == 0 && fish.size() >= FISH_CAP)   // 住满了：先说好会送哪种鱼回大海
                ui.hints(c, top + ph - 34, "鱼缸满啦，会送一条" + SP_NAME[crowdedSpecies()] + "回大海", "OK 买", "返回 关上");
            else ui.hints(c, top + ph - 34, "OK 买", "返回 关上");
            ui.endCard(c);
        }

        private void emojiAt(Canvas c, String e, float x, float y, float size) {
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(size * s);
            text.setColor(Color.WHITE);
            Emo.text(c, e, X(x), Y(y), text);
        }

        private void drawCard(Canvas c) {
            final int accent = 0xFF0288D1;
            float cw = 900, ch = 560, cx = W / 2, top = H / 2 - ch / 2;
            ui.beginCard(c, cardT * 0.4f, cw, ch, accent);
            ui.title(c, state == TITLE ? "梦幻水族箱" : "休息一下", cx, top + 112, 76, 0xFF0277BD);
            if (state == TITLE) {
                // 图标示范：小手 → 撒鱼食 → 捡贝壳 → 买新鱼
                String[] ic = {"✋", "🍤", "🐚", "🐠"};
                String[] lb = {"方向键", "OK 喂鱼", "碰一碰", "买新鱼"};
                for (int i = 0; i < 4; i++) {
                    float ix = cx - 300 + i * 200, bob = (float) Math.sin(time * 2.4f + i) * 8;
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(ix), Y(top + 228), 63 * s, paint);
                    paint.setColor(0xFFE1F5FE);
                    c.drawCircle(X(ix), Y(top + 228), 59 * s, paint);
                    paint.setColor(Color.argb(30, 40, 20, 40));
                    c.drawCircle(X(ix), Y(top + 240), 50 * s, paint);
                    emojiAt(c, ic[i], ix, top + 250 + bob, 64);
                    ui.center(c, lb[i], ix, top + 330, 28, Ui.INK);
                }
            } else {
                ui.center(c, "◀ 🌙 看鱼屏保　　再按 返回 退出", cx, top + 240, 36, Ui.INK);
                ui.center(c, "鱼缸会自动保存 ✔", cx, top + 300, 36, 0xFF6D5A63);
            }
            ui.button(c, cx, top + 412, 300, 84, state == TITLE ? "OK 开始" : "OK 继续", 0xFF4CAF50, 0.5f + 0.5f * (float) Math.sin(time * 4));
            ui.hints(c, top + 505, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"));
            ui.endCard(c);
        }
    }
}
