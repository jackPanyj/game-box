package com.jack.tvcoin;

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

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Random;
import java.util.TimeZone;

/**
 * 认识钱币：小熊开了个小摊位，顾客一个接一个来。画面里的钱都是自己设计的抽象图案，不是真钱的样子。
 * 四种玩法（每关 8 题，宝宝模式 5 题）：
 * - 认钱：顾客递来一张钱，◀ ▶ 选一个钱盒，OK 把钱放进去（有时看图找字，有时看字找图）。
 * - 换一换：5 元能换几张 1 元？◀ ▶ 选数字，答对后钱会变成一堆小钱，一枚一枚数给你听。
 * - 凑钱：顾客要买东西，◀ ▶ 在钱包里选，OK 放到托盘上，▼ 拿回来，刚好够就成交。
 * - 找零：顾客给了大钱，用钱盒里的钱找回正确的零钱。
 * 放多了钱会轻轻弹回来，连错两次会闪出提示。宝宝模式：只认 2 个、凑钱只到 6 元。
 */

public class CoinActivity extends Activity {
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
        private static final String PREFS = "coin", NAME = "认识钱币", LV_PILL = "💰";
        private static final int ACCENT = 0xFFFFA726, TITLE_COL = 0xFFEF6C00;
        private static final String[] LV_ICON = {"1角", "5元", "50元", "💰", "🔄", "🍎7元", "🍌35元", "🍬6角", "找1元", "找30元"};
        private static final String[] LV_NAME = {"认硬币", "认纸币", "认大钞", "认全部", "换一换", "凑钱·元", "凑钱·大", "凑钱·角", "找零·小", "找零·大"};
        private static final String[] BABY_ICON = {"1角", "5元", "🍎5元"};
        private static final String[] BABY_NAME = {"认硬币", "认纸币", "凑钱"};
        private static final String[] PRAISE = {"真棒！", "答对啦！", "好厉害！", "就是它！", "太聪明啦！"};

        private static final int ASK = 0, MOVE = 1, RIGHT = 2;
        private static final int SORT = 0, EXCH = 1, BUILD = 2, CHANGE = 3;
        private static final float COUNTER_Y = 770, TRAY_Y = 470;
        private static final int[] OPT_COL = {0xFF42A5F5, 0xFFAB47BC, 0xFFFF7043};
        private static final int[][] WALLET = {{3, 4}, {3, 4, 5, 6}, {1, 2, 3}};

        private final Critter keeper = Critter.bear();
        private final Toon cust = new Toon();
        private static final int[] SHIRT = {0xFF42A5F5, 0xFFEF5350, 0xFF66BB6A, 0xFFAB47BC, 0xFFFFA726, 0xFF26C6DA};
        private static final int[] HAIRC = {0xFF5D4037, 0xFF212121, 0xFF8D6E63, 0xFFFFB300, 0xFF6D4C41};

        private int qType, phase, sel, wrongs, ci, chosen, lastKey = -1, lastKey2 = -1;
        private boolean moveOk, wrongSnd;
        private float phaseT, qT, selShown, shakeT = 9, happyT = 9, oopsT = 9, bounceT = 9, custX = 1950, custTarget = 1400;
        // 认钱
        private int itemD, mode, nDrawer;
        private final int[] dd = new int[4];
        // 换一换
        private int fromD, toD, count, nOpt, exIdx, pieceSounded;
        private final int[] opts = new int[4];
        // 凑钱 / 找零
        private int target, price, paid, goods, nWal, nTray, sum, bounceD;
        private float bounceX;
        private final int[] wal = new int[6];
        private final int[] tray = new int[28];
        private final float[] trayAge = new float[28], trayPx = new float[28], trayPy = new float[28];
        private final float[] trayTx = new float[28], trayTy = new float[28];
        private float traySc = 1;
        // 出题的牌堆：保证一轮里不重复
        private final int[] deck = new int[16];
        private int deckN;

        private void initGame() {
            keeper.body = Color.rgb(161, 120, 88); keeper.belly = Color.rgb(239, 214, 186); keeper.inner = Color.rgb(239, 154, 154);
            keeper.rebuild();
            keeper.lookFront = true;
            cust.face = -1;   // 顾客左右走：走路画侧面，站着自动回正面
            cust.snapFace();
            if (ChrArt.dumping()) {   // 导出手绘角色用：8 套穿搭都画一遍
                android.graphics.Canvas tmp = new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888));
                for (int i = 0; i < 8; i++) { dress(i); cust.draw(tmp, 2, 2, 1); }
            }
            dressCustomer();
        }

        private int perRound() { return baby ? 5 : 8; }
        private boolean answered() { return phase == RIGHT; }

        private int kindOf(int lv) {
            if (baby) return lv < 2 ? SORT : BUILD;
            if (lv <= 3) return SORT;
            if (lv == 4) return EXCH;
            if (lv <= 7) return BUILD;
            return CHANGE;
        }

        // ------------------------------------------------------------ 出题

        private void beginLevel() {
            lastKey = lastKey2 = -1;
            deckN = 0;
            custX = 1950;
            makeQuestion();
        }

        /** 顾客从固定的 8 套穿搭里挑（每套都有手绘图）；同一套每次都一样。 */
        private void dressCustomer() { dress(random.nextInt(8)); }

        private void dress(int look) {
            java.util.Random r = new java.util.Random(7001 + look);
            cust.shirt = SHIRT[r.nextInt(SHIRT.length)];
            cust.hair = HAIRC[r.nextInt(HAIRC.length)];
            cust.hairStyle = r.nextInt(5);
            cust.skirt = r.nextInt(3) == 0;
            cust.pants = r.nextBoolean() ? 0xFF3F51B5 : 0xFF5D4037;
            cust.hat = r.nextInt(4) == 0 ? Toon.HAT_CAP : Toon.HAT_NONE;
            cust.hatColor = SHIRT[r.nextInt(SHIRT.length)];
            cust.rebuild();
        }

        private void makeQuestion() {
            qType = kindOf(level);
            wrongs = 0; phase = ASK; phaseT = 0; qT = 0;
            nTray = 0; sum = 0; bounceT = 9; pieceSounded = 0; shakeT = 9;
            dressCustomer();
            custX = 1950; custTarget = 1400; cust.face = -1;
            goods = random.nextInt(CoinData.GOODS.length);
            switch (qType) {
                case SORT: genSort(); break;
                case EXCH: genExch(); break;
                default: genBuild(); break;
            }
            selShown = sel;
        }

        /** 从牌堆里抽一个：抽空了就洗一遍，并且避免和上一个重复。 */
        private int draw(int[] pool, int n) {
            if (deckN == 0) {
                for (int i = 0; i < n; i++) deck[i] = pool[i];
                shuffle(deck, n);
                deckN = n;
                if (n > 1 && deck[deckN - 1] == lastKey) { int t = deck[0]; deck[0] = deck[deckN - 1]; deck[deckN - 1] = t; }
            }
            int v = deck[--deckN];
            lastKey = v;
            return v;
        }

        private void genSort() {
            int[] pool = baby ? CoinData.BABY_POOL[level] : CoinData.POOL[level];
            nDrawer = baby ? 2 : 3;
            itemD = draw(pool, pool.length);
            mode = (!baby && qIndex >= 2 && random.nextInt(100) < 45) ? 1 : 0;
            ci = random.nextInt(nDrawer);
            for (int i = 0; i < nDrawer; i++) {
                if (i == ci) { dd[i] = itemD; continue; }
                int v, guard = 0;
                do {
                    v = pool[random.nextInt(pool.length)];
                    boolean dup = v == itemD;
                    for (int j = 0; j < i; j++) if (j != ci && dd[j] == v) dup = true;
                    if (!dup) break;
                } while (++guard < 100);
                dd[i] = v;
            }
            sel = nDrawer / 2;
        }

        private void genExch() {
            int[] ids = new int[CoinData.EXF.length];
            for (int i = 0; i < ids.length; i++) ids[i] = i;
            exIdx = draw(ids, ids.length);
            fromD = CoinData.EXF[exIdx]; toD = CoinData.EXT[exIdx];
            count = CoinData.exCount(exIdx);
            int[] o = CoinData.exOptions(count, random);
            nOpt = 3;
            for (int i = 0; i < 3; i++) { opts[i] = o[i]; if (o[i] == count) ci = i; }
            sel = 1;
        }

        private void genBuild() {
            int key, guard = 0;
            do {
                paid = 0; price = 0;
                int lv = baby ? 10 : level;
                int[] w;
                switch (lv) {
                    case 10: w = WALLET[0]; target = rnd(1, 6) * 100; break;
                    case 5: w = WALLET[0]; target = rnd(2, 9) * 100; break;
                    case 6: w = WALLET[1]; target = rnd(11, 49) * 100; break;
                    case 7: w = WALLET[2]; target = rnd(2, 19) * 10; break;
                    case 8: {
                        w = WALLET[0];
                        price = rnd(1, 9);
                        paid = price < 5 && random.nextBoolean() ? 5 : 10;
                        target = (paid - price) * 100;
                        break;
                    }
                    default: {
                        w = WALLET[1];
                        int[] notes = {20, 50, 100};
                        paid = notes[random.nextInt(3)];
                        price = rnd(Math.max(1, paid - 39), paid - 1);
                        target = (paid - price) * 100;
                        break;
                    }
                }
                nWal = w.length;
                for (int i = 0; i < nWal; i++) wal[i] = w[i];
                key = target * 7 + paid;
            } while ((key == lastKey || key == lastKey2) && ++guard < 30);
            lastKey2 = lastKey; lastKey = key;
            sel = nWal / 2;
        }

        // ------------------------------------------------------------ 操作

        private void celebrate(float x, float y) {
            sound(Sfx.RIGHT);
            happyT = 0;
            keeper.jump(1); cust.jump(1);
            ui.fx.burst(x, y, 0xFFFFEB3B, 18);
            ui.fx.burst(x, y, 0xFFFFFFFF, 8, Ui.Fx.DOT);
            ui.fx.text(800, 330, PRAISE[random.nextInt(PRAISE.length)], 0xFFEF6C00, 64);
        }

        private void oops(String msg) {
            sound(Sfx.OOPS);
            oopsT = 0; shakeT = 0;
            keeper.poke();
            if (wrongs >= 2) say("看这里！", 2.4f); else say(msg, 2.2f);
        }

        private void nextQuestion() {
            qIndex++;
            if (qIndex >= perRound()) { finishRound(); return; }
            makeQuestion();
        }

        private int maxSel() { return qType == SORT ? nDrawer - 1 : qType == EXCH ? nOpt - 1 : nWal - 1; }

        private boolean gameKeyDown(int k, int repeat) {
            if (repeat > 0) return true;
            if (phase == RIGHT) {
                if (isOk(k) && phaseT > 0.8f) nextQuestion();
                return true;
            }
            if (phase == MOVE) return true;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < maxSel()) { sel++; sound(Sfx.MOVE); } return true; }
            if (qType >= BUILD && (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_UP)) {
                if (nTray > 0) {
                    nTray--; sum -= CoinData.DV[tray[nTray]];
                    ui.fx.burst(trayPx[nTray], trayPy[nTray], 0xFFFFFFFF, 6, Ui.Fx.DOT);
                    sound(Sfx.TICK);
                }
                return true;
            }
            if (isOk(k)) {
                if (qType == SORT) {
                    chosen = sel; phase = MOVE; phaseT = 0; moveOk = sel == ci; wrongSnd = false;
                    sound(Sfx.WHOOSH);
                    if (!moveOk) { mistakes++; wrongs++; }
                } else if (qType == EXCH) {
                    chosen = sel;
                    if (sel == ci) {
                        phase = RIGHT; phaseT = 0; pieceSounded = 0;
                        celebrate(800, 330);
                    } else {
                        mistakes++; wrongs++;
                        oops("数一数，再试试");
                    }
                } else {
                    buildAdd();
                }
                return true;
            }
            return true;
        }

        private void gameKeyUp(int k) { }

        private void buildAdd() {
            int d = wal[sel];
            if (sum + CoinData.DV[d] > target) {
                bounceT = 0; bounceD = d; bounceX = wx(sel);
                mistakes++; wrongs++;
                oops("多啦！换小一点的");
                return;
            }
            if (nTray >= tray.length) return;
            tray[nTray] = d; trayAge[nTray] = 0;
            trayPx[nTray] = wx(sel); trayPy[nTray] = 700;
            trayTx[nTray] = 800; trayTy[nTray] = TRAY_Y;
            nTray++; sum += CoinData.DV[d];
            sound(Sfx.POP);
            if (sum == target) {
                phase = RIGHT; phaseT = 0;
                celebrate(800, TRAY_Y);
            }
        }

        // ------------------------------------------------------------ 更新

        private float wx(int i) { return 800 + (i - (nWal - 1) / 2f) * 230; }
        private float drawerX(int i) { return 800 + (i - (nDrawer - 1) / 2f) * 340; }

        private void updateGame(float dt, boolean playing) {
            happyT += dt; oopsT += dt; shakeT += dt; bounceT += dt;
            custX = approach(custX, custTarget, 3.2f, dt);
            boolean walking = Math.abs(custX - custTarget) > 14;
            cust.pose = happyT < 1.3f ? Toon.HAPPY : walking ? Toon.WALK : Toon.IDLE;
            cust.walkSpeed = 1.2f;
            keeper.pose = happyT < 1.3f ? Toon.HAPPY : oopsT < 0.9f ? Toon.SAD : Toon.IDLE;
            keeper.update(dt);
            cust.update(dt);
            selShown = approach(selShown, sel, 16, dt);
            layoutTray(dt);
            if (!playing) return;
            qT += dt; phaseT += dt;
            if (phase == MOVE) {
                if (moveOk && phaseT >= 0.45f) {
                    phase = RIGHT; phaseT = 0;
                    celebrate(drawerX(chosen), 640);
                } else if (!moveOk) {
                    if (!wrongSnd && phaseT >= 0.3f) { wrongSnd = true; oops("再看看～"); }
                    if (phaseT >= 0.95f) phase = ASK;
                }
            } else if (phase == RIGHT) {
                if (qType == EXCH) {
                    while (pieceSounded < count && phaseT >= 0.3f + pieceSounded * 0.11f) {
                        if (sfx != null && soundOn) sfx.count(pieceSounded % 12);
                        pieceSounded++;
                    }
                }
                float stay = qType == EXCH ? 0.3f + count * 0.11f + 1.2f : 1.5f;
                if (phaseT > stay - 0.7f) { custTarget = 1950; cust.face = 1; }
                if (phaseT > stay) nextQuestion();
            }
        }

        /** 托盘里的钱按个数自动排版，位置用缓动追过去。 */
        private void layoutTray(float dt) {
            int n = nTray;
            boolean anyNote = false;
            for (int i = 0; i < n; i++) if (!CoinData.DCOIN[tray[i]]) anyNote = true;
            float sc = n <= 4 ? 1f : n <= 8 ? 0.75f : n <= 15 ? 0.55f : 0.42f;
            int cols = n <= 4 ? 4 : n <= 8 ? 5 : n <= 15 ? 7 : 9;
            float gap = (anyNote ? 175 : 112) * sc, rowGap = (anyNote ? 92 : 88) * sc + 14;
            int rows = (n + cols - 1) / cols;
            traySc = sc;
            for (int i = 0; i < n; i++) {
                int r = i / cols, col = i % cols, cnt = Math.min(cols, n - r * cols);
                trayTx[i] = 800 + (col - (cnt - 1) / 2f) * gap;
                trayTy[i] = TRAY_Y - 12 + (r - (rows - 1) / 2f) * rowGap;
                trayAge[i] += dt;
                trayPx[i] = approach(trayPx[i], trayTx[i], 11, dt);
                trayPy[i] = approach(trayPy[i], trayTy[i], 11, dt);
            }
        }

        // ------------------------------------------------------------ 画面

        private int hintTarget() {
            int rem = target - sum, best = 0;
            for (int i = 0; i < nWal; i++) if (CoinData.DV[wal[i]] <= rem) best = i;
            return best;
        }

        private float pulse() { return 0.5f + 0.5f * (float) Math.sin(time * 8); }

        private void drawGame(Canvas c) {
            skyBg(c, 0xFFBBDEFB, 0xFFE3F2FD);
            ui.cloud(c, 380 + 18 * (float) Math.sin(time * 0.3f), 140, 180, 190);
            ui.cloud(c, 1240 - 22 * (float) Math.sin(time * 0.25f), 120, 150, 160);
            // 小摊的后墙和货架
            paint.setColor(0xFFFFF3D6);
            rect.set(X(0), Y(175), X(W), Y(COUNTER_Y + 10));
            c.drawRect(rect, paint);
            paint.setColor(0xFFFFE6B0);
            rect.set(X(0), Y(640), X(W), Y(COUNTER_Y + 10));
            c.drawRect(rect, paint);
            drawShelf(c);
            drawAwning(c);
            // 角色
            keeper.draw(c, X(190), Y(COUNTER_Y + 8), 330 * s);
            cust.draw(c, X(custX), Y(COUNTER_Y + 8), 300 * s);
            drawCounter(c);
            if (state != TITLE) {
                switch (qType) {
                    case SORT: drawSort(c); break;
                    case EXCH: drawExch(c); break;
                    default: drawBuild(c); break;
                }
                drawRequest(c);
                drawSay(c, 190, 400);
            }
        }

        private void drawShelf(Canvas c) {
            blob(c, 60, 305, 470, 325, 8, 0xFFC8935A);
            int[] jar = {0xFFEF9A9A, 0xFF90CAF9, 0xFFA5D6A7, 0xFFFFE082, 0xFFCE93D8};
            for (int i = 0; i < 5; i++) {
                float x = 100 + i * 78;
                blob(c, x, 235, x + 56, 305, 16, jar[i]);
                blob(c, x + 8, 222, x + 48, 240, 6, 0xFFEFEBE9);
            }
            blob(c, 1130, 305, 1540, 325, 8, 0xFFC8935A);
            for (int i = 0; i < 4; i++) {
                float x = 1180 + i * 90;
                blob(c, x, 245, x + 66, 305, 14, jar[(i + 2) % 5]);
            }
        }

        private void drawAwning(Canvas c) {
            for (int i = 0; i < 16; i++) {
                float x0 = i * 100, x1 = x0 + 100;
                int col = i % 2 == 0 ? 0xFFEF5350 : 0xFFFFF8E1;
                paint.setColor(Toon.OUTLINE);
                rect.set(X(x0) - 3 * s, Y(92), X(x1) + 3 * s, Y(176));
                c.drawRect(rect, paint);
                paint.setColor(col);
                rect.set(X(x0), Y(95), X(x1), Y(150));
                c.drawRect(rect, paint);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(X(x0 + 50), Y(150), 53 * s, paint);
                paint.setColor(col);
                c.drawCircle(X(x0 + 50), Y(150), 49 * s, paint);
            }
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(0), Y(200), X(W), Y(214));
            c.drawRect(rect, paint);
        }

        private void drawCounter(Canvas c) {
            paint.setColor(Toon.OUTLINE);
            rect.set(X(-20), Y(COUNTER_Y - 4), X(W + 20), Y(950));
            c.drawRect(rect, paint);
            paint.setColor(0xFFDDA467);
            rect.set(X(-20), Y(COUNTER_Y), X(W + 20), Y(COUNTER_Y + 34));
            c.drawRect(rect, paint);
            paint.setColor(0xFFF0BE85);
            rect.set(X(-20), Y(COUNTER_Y), X(W + 20), Y(COUNTER_Y + 10));
            c.drawRect(rect, paint);
            paint.setColor(0xFFB8804A);
            rect.set(X(-20), Y(COUNTER_Y + 34), X(W + 20), Y(950));
            c.drawRect(rect, paint);
            paint.setColor(Color.argb(60, 60, 30, 0));
            for (int i = 1; i < 8; i++) {
                rect.set(X(i * 200 - 6), Y(COUNTER_Y + 40), X(i * 200 - 2), Y(950));
                c.drawRect(rect, paint);
            }
        }

        // ---------- 顾客的话

        private void drawRequest(Canvas c) {
            String t;
            switch (qType) {
                case SORT: t = mode == 0 ? "这是多少钱？" : "哪个是它？"; break;
                case EXCH: t = "帮我换零钱"; break;
                case BUILD: t = CoinData.GOODS[goods] + " " + CoinData.fmt(target); break;
                default: t = CoinData.GOODS[goods] + " " + CoinData.fmt(price * 100); break;
            }
            float k = easeOutBack(clamp01((qT - 0.6f) / 0.35f));
            if (phase == RIGHT) k *= 1 - easeInCubic(clamp01(phaseT / 0.25f));
            bubble(c, t, Math.min(custX - 30, 1360), 395, k);
        }

        // ---------- 钱

        /** 画一枚硬币或一张纸币。size：硬币是直径、纸币是宽度（高度是宽度的一半）。 */
        private void drawMoney(Canvas c, int d, float cx, float cy, float size, float rot) {
            if (size <= 1) return;
            int col = CoinData.DCOL[d];
            Paint st = ui.stroke, tx = ui.text;
            c.save();
            c.translate(X(cx), Y(cy));
            if (rot != 0) c.rotate(rot);
            tx.setTextAlign(Paint.Align.CENTER);
            st.setTextAlign(Paint.Align.CENTER);
            if (CoinData.DCOIN[d]) {
                float k = size * s / 200f;
                c.scale(k, k);
                paint.setColor(Toon.OUTLINE);
                c.drawCircle(0, 3, 104, paint);
                paint.setColor(Toon.dark(col, 0.78f));
                c.drawCircle(0, 0, 100, paint);
                paint.setColor(col);
                c.drawCircle(0, -5, 95, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7);
                paint.setColor(Toon.light(col, 0.4f));
                c.drawCircle(0, -2, 82, paint);
                paint.setStrokeWidth(3);
                paint.setColor(Toon.dark(col, 0.7f));
                c.drawCircle(0, -2, 70, paint);
                paint.setStyle(Paint.Style.FILL);
                String num = CoinData.DNUM[d];
                st.setTextSize(num.length() > 1 ? 78 : 104); st.setStrokeWidth(14); st.setColor(Toon.dark(col, 0.45f));
                tx.setTextSize(num.length() > 1 ? 78 : 104); tx.setColor(Color.WHITE);
                Emo.text(c, num, 0, 22, st); Emo.text(c, num, 0, 22, tx);
                st.setTextSize(42); st.setStrokeWidth(9); tx.setTextSize(42);
                Emo.text(c, CoinData.DUNIT[d], 0, 66, st); Emo.text(c, CoinData.DUNIT[d], 0, 66, tx);
                paint.setColor(Color.argb(110, 255, 255, 255));
                rect.set(-62, -78, -20, -66);
                c.save(); c.rotate(-35, -40, -70); c.drawRoundRect(rect, 6, 6, paint); c.restore();
            } else {
                float k = size * s / 300f;
                c.scale(k, k);
                paint.setColor(Toon.OUTLINE);
                rect.set(-154, -73, 154, 83);
                c.drawRoundRect(rect, 26, 26, paint);
                paint.setColor(Toon.dark(col, 0.78f));
                rect.set(-150, -75, 150, 75);
                c.drawRoundRect(rect, 22, 22, paint);
                paint.setColor(col);
                rect.set(-150, -75, 150, 66);
                c.drawRoundRect(rect, 22, 22, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(5);
                paint.setColor(Color.argb(170, 255, 255, 255));
                rect.set(-136, -61, 136, 52);
                c.drawRoundRect(rect, 14, 14, paint);
                // 两边的圆花纹
                paint.setColor(Color.argb(120, 255, 255, 255));
                paint.setStrokeWidth(6);
                c.drawCircle(-112, -4, 26, paint);
                c.drawCircle(112, -4, 26, paint);
                paint.setStrokeWidth(4);
                c.drawCircle(-112, -4, 14, paint);
                c.drawCircle(112, -4, 14, paint);
                // 上面一道波浪
                path.reset();
                for (int i = 0; i <= 12; i++) {
                    float x = -70 + i * 11.7f, y = -52 + (float) Math.sin(i * 0.9f) * 6;
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                paint.setStrokeWidth(5);
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                String num = CoinData.DNUM[d];
                float ts = num.length() > 2 ? 78 : 92;
                st.setTextSize(ts); st.setStrokeWidth(15); st.setColor(Toon.dark(col, 0.45f));
                tx.setTextSize(ts); tx.setColor(Color.WHITE);
                Emo.text(c, num, 0, 24, st); Emo.text(c, num, 0, 24, tx);
                st.setTextSize(34); st.setStrokeWidth(10); tx.setTextSize(34);
                Emo.text(c, "元", 0, 60, st); Emo.text(c, "元", 0, 60, tx);
                paint.setColor(Color.argb(70, 255, 255, 255));
                rect.set(-130, -68, 130, -56);
                c.drawRoundRect(rect, 6, 6, paint);
            }
            c.restore();
        }

        private float moneySize(int d, float coin, float note) { return CoinData.DCOIN[d] ? coin : note; }

        private void glow(Canvas c, float cx, float cy, float w, float h, float f) {
            if (f <= 0.01f) return;
            paint.setColor(Color.argb((int) (150 * Math.min(1, f)), 255, 255, 255));
            rect.set(X(cx - w / 2), Y(cy - h / 2), X(cx + w / 2), Y(cy + h / 2));
            c.drawRoundRect(rect, 34 * s, 34 * s, paint);
        }

        // ---------- 认钱

        private void drawSort(Canvas c) {
            float en = easeOutBack(clamp01(qT / 0.45f));
            // 要认的那张钱 / 那个字
            float ix = 800, iy = 360 + 8 * (float) Math.sin(time * 2.2f), sc = en;
            if (phase == MOVE || (phase == RIGHT)) {
                float tx = drawerX(chosen), ty = 636;
                if (phase == MOVE && moveOk) {
                    float m = easeInOutCubic(phaseT / 0.45f);
                    ix = lerp(800, tx, m); iy = lerp(360, ty, m); sc = lerp(1, 0.5f, m);
                } else if (phase == MOVE) {
                    float u = phaseT < 0.3f ? easeOutCubic(phaseT / 0.3f) * 0.6f : 0.6f * (1 - easeOutBack((phaseT - 0.3f) / 0.6f));
                    ix = lerp(800, tx, u); iy = lerp(360, ty, u); sc = lerp(1, 0.8f, u);
                } else {
                    float u = easeInCubic(phaseT / 0.35f);
                    ix = tx; iy = ty + 36 * u; sc = 0.5f * (1 - u);
                }
            }
            if (mode == 0) {
                drawMoney(c, itemD, ix, iy, moneySize(itemD, 230, 420) * sc, 0);
            } else if (sc > 0.02f) {
                float pw = 330 * sc, ph = 170 * sc;
                blob(c, ix - pw / 2, iy - ph / 2, ix + pw / 2, iy + ph / 2, 40 * sc, 0xFFFFFFFF);
                ui.center(c, CoinData.name(itemD), ix, iy + 40 * sc, 118 * sc, Toon.dark(CoinData.DCOL[itemD], 0.62f));
            }
            // 钱盒
            for (int i = 0; i < nDrawer; i++) {
                float cx = drawerX(i) + (phase == MOVE && !moveOk && i == chosen ? wobble((phaseT - 0.3f) / 0.65f) * 14 : 0);
                float f = clamp01(1 - Math.abs(selShown - i));
                if (phase == RIGHT && i != chosen) f = 0;
                float top = 604 - 14 * f;
                glow(c, cx, top + 80, 320, 190, f * 0.7f);
                if (wrongs >= 2 && i == ci && phase == ASK) glow(c, cx, top + 80, 330, 200, pulse());
                blob(c, cx - 140, top, cx + 140, 764, 26, 0xFFD9A066);
                paint.setColor(0xFF5D4037);
                rect.set(X(cx - 100), Y(top + 16), X(cx + 100), Y(top + 38));
                c.drawRoundRect(rect, 11 * s, 11 * s, paint);
                blob(c, cx - 112, top + 52, cx + 112, top + 142, 22, 0xFFFFF8E1);
                if (mode == 0) ui.center(c, CoinData.name(dd[i]), cx, top + 118, 62, Ui.INK);
                else drawMoney(c, dd[i], cx, top + 97, moneySize(dd[i], 74, 150), 0);
                if (f > 0.3f && phase == ASK) {
                    float bob = 6 * (float) Math.sin(time * 6);
                    ui.center(c, "▼", cx, top - 14 + bob, 44, 0xFFEF6C00);
                }
            }
        }

        // ---------- 换一换

        private void drawExch(Canvas c) {
            float en = easeOutBack(clamp01(qT / 0.45f));
            float fromSc = phase == RIGHT ? 1 - easeInCubic(phaseT / 0.3f) : en;
            drawMoney(c, fromD, 470, 330 + 6 * (float) Math.sin(time * 2.2f), moneySize(fromD, 190, 340) * fromSc, 0);
            ui.center(c, "＝", 690, 365, 100, Ui.INK);
            drawMoney(c, toD, 880, 330, moneySize(toD, 120, 220) * en, 0);
            String num = phase == RIGHT ? String.valueOf(count) : "?";
            ui.center(c, "×", 1020, 362, 84, Ui.INK);
            float nk = phase == RIGHT ? easeOutBack(clamp01(phaseT / 0.3f)) : 1;
            c.save();
            c.scale(nk, nk, X(1130), Y(340));
            ui.title(c, num, 1130, 365, 116, 0xFFEF6C00);
            c.restore();
            // 换出来的小钱
            if (phase == RIGHT) {
                int perRow = count > 5 ? (count + 1) / 2 : count;
                boolean note = !CoinData.DCOIN[toD];
                float gap = note ? 176 : 124, sz = note ? 160 : 92, rowGap = note ? 96 : 104;
                int rows = (count + perRow - 1) / perRow;
                for (int i = 0; i < count; i++) {
                    float a = easeOutBack(clamp01((phaseT - 0.3f - i * 0.11f) / 0.3f));
                    if (a <= 0) continue;
                    int r = i / perRow, col = i % perRow, cnt = Math.min(perRow, count - r * perRow);
                    float x = 800 + (col - (cnt - 1) / 2f) * gap, y = 545 + (r - (rows - 1) / 2f) * rowGap;
                    float hop = phaseT > 0.3f + count * 0.11f + 0.3f ? 14 * (float) Math.sin(Math.PI * clamp01((phaseT - 0.3f - count * 0.11f - 0.3f - i * 0.04f) / 0.4f)) : 0;
                    drawMoney(c, toD, x, y - hop, sz * a, 0);
                }
            }
            // 数字按钮
            if (phase != RIGHT) {
                for (int i = 0; i < nOpt; i++) {
                    float cx = 800 + (i - (nOpt - 1) / 2f) * 300;
                    float f = clamp01(1 - Math.abs(selShown - i));
                    if (wrongs >= 2 && i == ci) f = Math.max(f, pulse());
                    float sh = i == chosen ? wobble(shakeT / 0.6f) * 16 : 0;
                    ui.button(c, cx + sh, 668, 230, 110, opts[i] + " " + CoinData.unitWord(toD), OPT_COL[i], f);
                }
            }
        }

        // ---------- 凑钱 / 找零

        private void drawBuild(Canvas c) {
            boolean change = qType == CHANGE;
            float en = easeOutBack(clamp01(qT / 0.45f));
            // 价格牌
            c.save();
            c.scale(en, en, X(800), Y(285));
            if (!change) {
                blob(c, 560, 228, 1040, 342, 42, 0xFFFFF8E1);
                ui.center(c, CoinData.GOODS[goods], 650, 312, 78, Ui.INK);
                ui.center(c, "要付 ", 790, 305, 40, 0xFF8D6E63);
                ui.title(c, CoinData.fmt(target), 930, 318, 74, 0xFFEF6C00);
            } else {
                blob(c, 400, 228, 1200, 342, 42, 0xFFFFF8E1);
                ui.center(c, CoinData.GOODS[goods], 480, 312, 78, Ui.INK);
                ui.title(c, CoinData.fmt(price * 100), 640, 318, 66, 0xFFEF6C00);
                ui.center(c, "给了", 830, 305, 40, 0xFF8D6E63);
                drawMoney(c, paidD(), 1000, 288, moneySize(paidD(), 110, 220), 0);
                ui.title(c, "找多少？", 1130, 318, 40, 0xFF42A5F5);
            }
            c.restore();
            // 托盘
            blob(c, 420, 372, 1180, 600, 64, 0xFFB2DFDB);
            paint.setColor(0xFFE0F2F1);
            rect.set(X(450), Y(396), X(1150), Y(570));
            c.drawRoundRect(rect, 48 * s, 48 * s, paint);
            String cap = nTray == 0 ? (change ? "把零钱放到盘子里" : "把钱放到盘子里") : (change ? "找回 " : "") + CoinData.fmt(sum);
            if (phase == RIGHT) cap = "刚刚好！";
            ui.center(c, cap, 800, 592, 40, 0xFF00796B);
            for (int i = 0; i < nTray; i++) {
                float a = easeOutBack(clamp01(trayAge[i] / 0.35f));
                float hop = phase == RIGHT ? 16 * (float) Math.sin(Math.PI * clamp01((phaseT - i * 0.05f) / 0.4f)) : 0;
                drawMoney(c, tray[i], trayPx[i], trayPy[i] - hop, moneySize(tray[i], 92, 156) * traySc * Math.max(0.01f, a), 0);
            }
            // 放多了弹回来
            if (bounceT < 0.7f) {
                float u = (float) Math.sin(Math.PI * clamp01(bounceT / 0.7f));
                drawMoney(c, bounceD, lerp(bounceX, 800, u * 0.5f), lerp(700, 560, u), moneySize(bounceD, 92, 156) * (1 - 0.15f * u), wobble(bounceT / 0.7f) * 12);
            }
            // 钱包
            float half = nWal * 115 + 10;
            blob(c, 800 - half, 630, 800 + half, 766, 44, 0xFFF4B183);
            int hint = wrongs >= 2 && phase == ASK ? hintTarget() : -1;
            for (int i = 0; i < nWal; i++) {
                float f = clamp01(1 - Math.abs(selShown - i));
                if (phase == RIGHT) f = 0;
                float x = wx(i);
                glow(c, x, 698, 214, 120, f * 0.8f);
                if (i == hint) glow(c, x, 698, 220, 126, pulse());
                int d = wal[i];
                drawMoney(c, d, x, 698, moneySize(d, 96, 176) * (1 + 0.1f * easeOutBack(f)), 0);
            }
            if (phase == ASK) ui.hints(c, 858, "◀ ▶ 选", "OK 放进去", "▼ 拿回来");
        }

        private int paidD() {
            switch (paid) { case 5: return 4; case 10: return 5; case 20: return 6; case 50: return 7; default: return 8; }
        }

        // ================================================================== 公共部分（流程 / 卡片 / HUD / 输入框架）
        private static final float W = 1600, H = 900;
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final String[] STICKERS = {"🐻", "🐱", "🐼", "🐨", "🐯", "🐰", "🐶", "🐸", "🐵", "🐧", "🐤", "🐙",
                "🐳", "🐬", "🐠", "🌸", "🌻", "🍓", "🍉", "🍦", "🎈", "🌈", "🚗", "⛵"};

        final Ui ui = new Ui();
        final Random random = new Random();
        final SharedPreferences prefs;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF rect = new RectF();
        final Path path = new Path();
        Sfx sfx = new Sfx();
        Music music = new Music();
        boolean soundOn, musicOn, hidden, frameScheduled;
        long lastFrame;

        final boolean baby = KidCare.baby();
        final String suffix = baby ? "_baby" : "";
        int state = TITLE, level, selLevel, unlocked, stickers, totalStars;
        final int[] lvStars = new int[16];
        int qIndex, mistakes, earned, starsSounded;
        String earnedSticker;
        float time, cardT, overT, lvShown, lvNudge, starPulse, shownStars, sayT = 9, sayDur = 2;
        String say = "";
        float s, ox, oy;
        private Shader sky;
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            unlocked = Math.min(levelCount() - 1, prefs.getInt("unlock" + suffix, 0));
            for (int i = 0; i < levelCount(); i++) lvStars[i] = prefs.getInt("stars" + suffix + "_" + i, 0);
            stickers = prefs.getInt("stickers", 0);
            countStars();
            selLevel = unlocked;
            lvShown = selLevel;
            shownStars = totalStars;
            text.setTypeface(KidCare.bold());
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            setFocusable(true);
            initGame();
        }

        int levelCount() { return baby ? BABY_ICON.length : LV_ICON.length; }

        void countStars() {
            totalStars = 0;
            for (int i = 0; i < levelCount(); i++) totalStars += lvStars[i];
        }

        // ------------------------------------------------------------ 流程

        void startLevel(int lv) {
            level = lv;
            qIndex = 0; mistakes = 0;
            ui.fx.clear();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
            beginLevel();
        }

        /** 一关里所有题答完时调用。 */
        void finishRound() {
            earned = mistakes == 0 ? 3 : mistakes <= 2 ? 2 : 1;
            SharedPreferences.Editor ed = prefs.edit();
            if (earned > lvStars[level]) { lvStars[level] = earned; ed.putInt("stars" + suffix + "_" + level, earned); }
            if (level + 1 > unlocked && level + 1 < levelCount()) { unlocked = level + 1; ed.putInt("unlock" + suffix, unlocked); }
            earnedSticker = STICKERS[stickers % STICKERS.length];
            stickers++;
            ed.putInt("stickers", stickers);
            ed.apply();
            countStars();
            selLevel = Math.min(unlocked, level + 1);
            state = OVER; cardT = 0; overT = 0; starsSounded = 0;
            if (music != null) music.pause();
            sound(Sfx.FANFARE);
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY) { state = PAUSE; cardT = 0; }
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        void say(String str, float dur) { say = str; sayT = 0; sayDur = dur; }

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                state = PAUSE; cardT = 0;
                if (music != null) music.pause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE
                    || k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_BUTTON_Y;
        }

        boolean keyUp(int k) {
            if (state == PLAY) gameKeyUp(k);
            return false;
        }

        boolean keyDown(int k, int repeat) {
            if (state == PLAY) return gameKeyDown(k, repeat);
            if (repeat > 0) return true;
            if (isOk(k)) {
                if (state == TITLE || (state == OVER && overT > 0.6f)) startLevel(selLevel);
                else if (state == PAUSE) {
                    state = PLAY; lastFrame = 0; sound(Sfx.CLICK);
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
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    if (state == PAUSE) { if (d < 0) startLevel(level); return true; }
                    int nl = Math.max(0, Math.min(unlocked, selLevel + d));
                    if (nl != selLevel) { selLevel = nl; sound(Sfx.MOVE); }
                    else lvNudge = d;
                    return true;
                }
            }
            return false;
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
            tick(dt);
            invalidate();
            kick();
        }

        private void tick(float dt) {
            time += dt;
            ui.fx.update(dt);
            cardT = Math.min(1, cardT + dt / 0.4f);
            overT += dt;
            sayT += dt;
            starPulse = Math.max(0, starPulse - dt * 3);
            lvNudge = approach(lvNudge, 0, 10, dt);
            lvShown = approach(lvShown, selLevel, 12, dt);
            float sOld = shownStars;
            shownStars = approach(shownStars, totalStars, 6, dt);
            if (Math.abs(totalStars - shownStars) < 0.05f) shownStars = totalStars;
            if ((int) sOld != (int) shownStars) starPulse = 1;
            if (state == OVER) {
                while (starsSounded < earned && overT > 0.55f + starsSounded * 0.18f) { starsSounded++; sound(Sfx.STAR); }
                float st = 0.6f + earned * 0.28f + 0.2f;
                if (earned > 0 && overT > st && overT - dt <= st) sound(Sfx.STICKER);
            }
            updateGame(dt, state == PLAY);
        }

        // ------------------------------------------------------------ 缓动

        static float approach(float cur, float target, float rate, float dt) {
            return cur + (target - cur) * Math.min(1, dt * rate);
        }
        static float clamp01(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
        static float easeOutCubic(float t) { t = clamp01(t); float u = 1 - t; return 1 - u * u * u; }
        static float easeInCubic(float t) { t = clamp01(t); return t * t * t; }
        static float easeInOutCubic(float t) { t = clamp01(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        static float easeOutBack(float t) { t = clamp01(t); float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }
        static float lerp(float a, float b, float t) { return a + (b - a) * t; }
        /** 阻尼摇晃：t 从 0 到 1，幅度逐渐消失。 */
        static float wobble(float t) { t = clamp01(t); return (float) (Math.sin(t * 26) * (1 - t) * (1 - t)); }

        float X(float x) { return ox + x * s; }
        float Y(float y) { return oy + y * s; }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            s = Math.max(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
        }

        void skyBg(Canvas c, int top, int bottom) {
            int h = getHeight();
            if (shaderH != h || skyTop != top || skyBot != bottom) {
                sky = new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP);
                shaderH = h; skyTop = top; skyBot = bottom;
            }
            paint.setColor(Color.WHITE);   // 防止上一帧残留的半透明颜色让背景变暗
            paint.setShader(sky);
            c.drawRect(0, 0, getWidth(), h, paint);
            paint.setShader(null);
        }
        private int skyTop, skyBot;

        @Override
        protected void onDraw(Canvas c) {
            drawGame(c);
            ui.fx.draw(c);
            drawHud(c);
            if (state != PLAY && cardT > 0) drawCard(c);
        }

        // ------------------------------------------------------------ 说话气泡 / HUD

        /** 角色头顶的说话气泡，x 是尖角指向的位置，by 是气泡中心。 */
        void drawSay(Canvas c, float x, float by) {
            if (sayT >= sayDur || say.length() == 0 || state != PLAY) return;
            bubble(c, say, x, by, easeOutBack(clamp01(sayT / 0.3f)) * (1 - easeInCubic(clamp01((sayT - sayDur + 0.3f) / 0.3f))));
        }

        /** 通用气泡：k 是缩放（0..1.x），自己控制出现和消失。 */
        void bubble(Canvas c, String str, float x, float by, float k) {
            if (k <= 0.01f) return;
            text.setTextSize(38 * s);
            text.setTextAlign(Paint.Align.CENTER);
            float tw = text.measureText(str) / s + 56;
            float bx = Math.max(24 + tw / 2, Math.min(W - 24 - tw / 2, x));
            c.save();
            c.scale(k, k, X(x), Y(by + 40));
            path.reset(); path.moveTo(X(x - 14), Y(by + 30)); path.lineTo(X(x + 18), Y(by + 30)); path.lineTo(X(x), Y(by + 62)); path.close();
            ui.stroke.setStrokeWidth(7 * s);
            ui.stroke.setColor(Toon.OUTLINE);
            c.drawPath(path, ui.stroke);
            ui.panel(c, bx - tw / 2, by - 36, bx + tw / 2, by + 36, 36, Color.WHITE);
            paint.setColor(Color.WHITE);
            c.drawPath(path, paint);
            text.setColor(Color.rgb(121, 85, 72));
            Emo.text(c, str, X(bx) + ui.inkDx(text, str), Y(by + 14), text);   // 按墨迹居中
            c.restore();
        }

        void drawHud(Canvas c) {
            float cy = 54, left = 40;
            int per = perRound();
            if (state != TITLE) {
                ui.pill(c, left, 22, 250, LV_PILL, "第 " + (level + 1) + " 关", ACCENT, 0);
                float dx = per > 12 ? 30 : 40, start = 800 - (per - 1) * dx / 2;
                for (int i = 0; i < per; i++) {
                    boolean done = i < qIndex || (i == qIndex && answered());
                    boolean curr = i == qIndex && state == PLAY && !answered();
                    float r = curr ? 13 + 2 * (float) Math.sin(time * 6) : 10;
                    if (done || curr) {
                        paint.setColor(Toon.OUTLINE);
                        c.drawCircle(X(start + i * dx), Y(cy), (r + 3) * s, paint);
                    }
                    paint.setColor(done ? Color.rgb(255, 152, 0) : curr ? Color.rgb(255, 241, 118) : Color.argb(80, 121, 85, 72));
                    c.drawCircle(X(start + i * dx), Y(cy), r * s, paint);
                }
            }
            ui.pill(c, W - 40 - 190, 22, 190, "⭐", String.valueOf(Math.round(shownStars)), 0xFFFFB300, starPulse);
            if (baby) ui.pill(c, left, state != TITLE ? 98 : 22, 280, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        // ------------------------------------------------------------ 卡片

        void drawStar(Canvas c, float cx, float cy, float r, int color) {
            path.reset();
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float rr = i % 2 == 0 ? r : r * 0.45f;
                float px = X(cx) + (float) Math.cos(a) * rr * s, py = Y(cy) + (float) Math.sin(a) * rr * s;
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            ui.stroke.setStrokeWidth(Math.max(3, r * 0.18f) * s);
            ui.stroke.setColor((Toon.OUTLINE & 0x00FFFFFF) | (Color.alpha(color) << 24));
            c.drawPath(path, ui.stroke);
            paint.setColor(color);
            c.drawPath(path, paint);
        }

        void drawLevelPicker(Canvas c, float cy, float scale) {
            float spacing = 270 * scale;
            int lc = levelCount();
            c.save();
            rect.set(X(330), Y(cy - 140 * scale), X(1270), Y(cy + 140 * scale));
            c.clipRect(rect);
            for (int i = 0; i <= Math.min(lc - 1, unlocked + 1); i++) {
                float d = i - lvShown;
                if (Math.abs(d) > 2.2f) continue;
                float x = 800 + d * spacing + lvNudge * 18;
                float k = (1 - 0.28f * Math.min(1, Math.abs(d))) * scale;
                int a = (int) (255 * (1 - 0.55f * Math.min(1, Math.abs(d))));
                boolean locked = i > unlocked;
                c.save();
                c.scale(k, k, X(x), Y(cy));
                float o = 4 * s;
                paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (a << 24));
                rect.set(X(x - 115) - o, Y(cy - 105) - o, X(x + 115) + o, Y(cy + 105) + o);
                c.drawRoundRect(rect, 30 * s + o, 30 * s + o, paint);
                int base = locked ? Color.rgb(161, 136, 127) : ACCENT;
                paint.setColor((Toon.dark(base, 0.85f) & 0x00FFFFFF) | (a << 24));
                rect.set(X(x - 115), Y(cy - 105), X(x + 115), Y(cy + 105));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                paint.setColor((base & 0x00FFFFFF) | (a << 24));
                rect.set(X(x - 115), Y(cy - 105), X(x + 115), Y(cy + 92));
                c.drawRoundRect(rect, 30 * s, 30 * s, paint);
                paint.setColor(Color.argb(a * 70 / 255, 255, 255, 255));
                rect.set(X(x - 92), Y(cy - 96), X(x + 92), Y(cy - 80));
                c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                if (Math.abs(d) < 0.5f && !locked) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(6 * s);
                    paint.setColor(Color.argb(a, 255, 255, 255));
                    rect.set(X(x - 105), Y(cy - 95), X(x + 105), Y(cy + 83));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                text.setColor(Color.argb(a, 255, 255, 255));
                text.setTextAlign(Paint.Align.CENTER);
                if (locked) {
                    text.setTextSize(70 * s);
                    Emo.text(c, "🔒", X(x), Y(cy + 20), text);
                } else {
                    String ic = baby ? BABY_ICON[i] : LV_ICON[i];
                    text.setTextSize((ic.length() > 5 ? 44 : 54) * s);
                    Emo.text(c, ic, X(x), Y(cy - 24), text);
                    text.setTextSize(28 * s);
                    Emo.text(c, baby ? BABY_NAME[i] : LV_NAME[i], X(x), Y(cy + 30), text);
                    for (int st = 0; st < 3; st++)
                        drawStar(c, x - 44 + st * 44, cy + 60, 15, st < lvStars[i] ? Color.argb(a, 255, 241, 118) : Color.argb(a, 224, 214, 207));
                }
                c.restore();
            }
            c.restore();
            text.setTextSize(56 * scale * s);
            text.setColor(selLevel > 0 ? Ui.INK : Color.argb(50, 59, 42, 47));
            Emo.text(c, "◀", X(360 - (lvNudge < 0 ? -lvNudge * 10 : 0)), Y(cy + 20), text);
            text.setColor(selLevel < unlocked ? Ui.INK : Color.argb(50, 59, 42, 47));
            Emo.text(c, "▶", X(1240 + (lvNudge > 0 ? lvNudge * 10 : 0)), Y(cy + 20), text);
        }

        void drawCard(Canvas c) {
            final int accent = ACCENT, titleCol = TITLE_COL, ink = Ui.INK, soft = 0xFF6D5A63;
            String mus = "▲ 音乐 " + (musicOn ? "开" : "关"), snd = "▼ 音效 " + (soundOn ? "开" : "关");
            text.setTextAlign(Paint.Align.CENTER);
            if (state == TITLE) {
                ui.beginCard(c, cardT * 0.4f, 1000, 680, accent);
                ui.title(c, NAME, 800, 210, 74, titleCol);
                drawLevelPicker(c, 370, 1);
                ui.center(c, "⭐ " + totalStars + "　　🎁 " + stickers, 800, 552, 36, ink);
                drawStickerStrip(c, 606);
                ui.button(c, 800, 685, 300, 74, "OK 开始", 0xFF4CAF50, 0.5f + 0.5f * (float) Math.sin(time * 4));
                ui.hints(c, 758, mus, snd);
                ui.endCard(c);
            } else if (state == PAUSE) {
                ui.beginCard(c, cardT * 0.4f, 1000, 560, accent);
                ui.title(c, "休息一下", 800, 285, 74, titleCol);
                ui.button(c, 800, 395, 320, 90, "OK 继续", 0xFF4CAF50, 1);
                ui.center(c, "◀ 🔄 重新来", 800, 505, 38, ink);
                ui.center(c, "返回 🚪 退出", 800, 565, 38, soft);
                ui.hints(c, 650, mus, snd);
                ui.endCard(c);
            } else {
                ui.beginCard(c, cardT * 0.4f, 1000, 680, accent);
                String title = earned == 3 ? "太棒啦！" : earned == 2 ? "真不错！" : "完成啦！";
                float tk = Math.max(0.01f, easeOutBack(clamp01(overT / 0.4f)));
                c.save(); c.scale(tk, tk, X(800), Y(190));
                ui.title(c, title, 800, 212, 70, titleCol);
                c.restore();
                ui.stars(c, 800, 305, earned, 3, overT - 0.2f);
                float sk = easeOutBack(clamp01((overT - 0.6f - earned * 0.28f - 0.2f) / 0.4f));
                if (sk > 0 && earnedSticker != null) {
                    float wig = (float) Math.sin(overT * 3) * 6;
                    c.save(); c.rotate(wig, X(800), Y(440)); c.scale(sk, sk, X(800), Y(440));
                    paint.setColor(Toon.OUTLINE);
                    c.drawCircle(X(800), Y(440), 70 * s, paint);
                    paint.setColor(Color.rgb(255, 248, 225));
                    c.drawCircle(X(800), Y(440), 66 * s, paint);
                    paint.setColor(Color.argb(120, 255, 255, 255));
                    c.drawCircle(X(778), Y(414), 14 * s, paint);
                    text.setTextSize(84 * s);
                    text.setColor(Color.WHITE);
                    Emo.text(c, earnedSticker, X(800), Y(470), text);
                    c.restore();
                    int al = (int) (255 * clamp01(sk));
                    ui.center(c, "🎁 新贴纸！", 800, 545, 30, (ink & 0x00FFFFFF) | (al << 24));
                }
                drawLevelPicker(c, 640, 0.62f);
                ui.hints(c, 760, mus, snd, "OK ▶ 开始");
                ui.endCard(c);
            }
        }

        void drawStickerStrip(Canvas c, float cy) {
            int n = Math.min(stickers, 10);
            text.setTextAlign(Paint.Align.CENTER);
            if (n == 0) {
                ui.center(c, "🎁 过关送贴纸", 800, cy + 10, 30, 0xFF6D5A63);
                return;
            }
            text.setTextSize(44 * s);
            for (int i = 0; i < n; i++) {
                int idx = (stickers - n + i) % STICKERS.length;
                float x = 800 + (i - (n - 1) / 2f) * 64;
                float bob = (float) Math.sin(time * 2 + i) * 3;
                text.setColor(Color.WHITE);
                Emo.text(c, STICKERS[idx], X(x), Y(cy + 16 + bob), text);
            }
        }

        // ------------------------------------------------------------ 小工具

        int rnd(int lo, int hi) { return lo + random.nextInt(hi - lo + 1); }

        void shuffle(int[] a, int n) {
            for (int i = n - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = a[i]; a[i] = a[j]; a[j] = t; }
        }

        /** 带阴影的圆角块：深色描边 + 上亮下暗 + 高光。 */
        void blob(Canvas c, float l, float t, float r, float b, float rad, int color) {
            float o = 3.5f * s;
            paint.setColor(Toon.OUTLINE);
            rect.set(X(l) - o, Y(t) - o, X(r) + o, Y(b) + o);
            c.drawRoundRect(rect, rad * s + o, rad * s + o, paint);
            paint.setColor(Toon.dark(color, 0.82f));
            rect.set(X(l), Y(t), X(r), Y(b));
            c.drawRoundRect(rect, rad * s, rad * s, paint);
            paint.setColor(color);
            rect.set(X(l), Y(t), X(r), Y(b - (b - t) * 0.1f));
            c.drawRoundRect(rect, rad * s, rad * s, paint);
            paint.setColor(Color.argb(80, 255, 255, 255));
            rect.set(X(l + rad * 0.5f), Y(t + (b - t) * 0.08f), X(r - rad * 0.5f), Y(t + (b - t) * 0.08f + Math.min(14, (b - t) * 0.14f)));
            c.drawRoundRect(rect, 7 * s, 7 * s, paint);
        }
    }
}
