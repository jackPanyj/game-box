package com.jack.tvsolitaire;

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
import java.util.Iterator;
import java.util.Random;

/**
 * 纸牌接龙（每次翻一张）：把四种花色从 A 到 K 收到右上角就赢。
 * 下面七列：红黑交替、一张比一张小地往下接；空列只能放 K。
 * 方向键移动光标（在一列里按 ▲ ▼ 选拿几张），OK 拿起 / 放下；拿起后在原地再按 OK 会自动找地方放。
 * 左上「撤销」按钮（手柄 X），右上「收牌」按钮把能收的牌都收上去（手柄 Y 提示一步）。
 * 返回 / B / Start 暂停（拿着牌时先放回去），暂停时再按返回退出。
 * 宝宝模式（KidCare.baby()）：开局 A 和 2 都在显眼的地方，停一会儿就自动提示一步，撤销不限次数，胜场单独记。
 */
public class SolitaireActivity extends Activity {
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
        private static final int TITLE = 0, PLAY = 1, PAUSE = 2, OVER = 3;
        private static final float CW = 140, CH = 196, COL0 = 215, COLSTEP = 170, TOPY = 112, TABY = 336;
        private static final float OFF_DOWN = 26, OFF_UP = 50, TAB_BOTTOM = 888;
        private static final int SLOT_UNDO = 0, SLOT_STOCK = 1, SLOT_WASTE = 2, SLOT_FOUND = 3, SLOT_AUTO = 7;
        private static final int STOCK = Klondike.STOCK, WASTE = Klondike.WASTE, FOUND = Klondike.FOUND, TAB = Klondike.TAB;
        private static final int NORMAL_UNDOS = 5;

        static final class Bit { float x, y, vx, vy, life, max; int color; boolean star; }
        static final class Pop { float x, y, age, life, size; String s; int color; }

        private final Klondike k = new Klondike();
        // 每张牌的动画：位置补间 + 翻面
        private final float[] px = new float[52], py = new float[52], fx = new float[52], fy = new float[52], tx = new float[52], ty = new float[52], tw = new float[52], dur = new float[52];
        private final float[] goalX = new float[52], goalY = new float[52];
        private final boolean[] faceShown = new boolean[52], faceGoal = new boolean[52];
        private final float[] flipT = new float[52];
        private final int[] order = new int[52];
        // 赢了以后的弹跳牌
        private final float[] bx = new float[52], by = new float[52], bvx = new float[52], bvy = new float[52];
        private final float[][] trailX = new float[52][3], trailY = new float[52][3];
        private final boolean[] launched = new boolean[52];
        private final ArrayList<int[]> undoStack = new ArrayList<>();
        private final ArrayList<Bit> bits = new ArrayList<>();
        private final ArrayList<Pop> pops = new ArrayList<>();
        private final Random random = new Random();
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private Sfx sfx = new Sfx();
        private Music music = new Music();
        private boolean soundOn, musicOn, hidden, frameScheduled;
        private long lastFrame;

        private final boolean baby = KidCare.baby();
        private final String keySuffix = baby ? "_baby" : "";
        private int state = TITLE, wins, best, moves, undosLeft, menuSel, menuCount;
        private int curRow = 1, curCol = 0, curDepth = 1;
        private boolean holding, stuck, celebrating, autoRun, newBest;
        private int holdFrom, holdCount;
        private int[] hint;
        private float time, cardT, idleT, autoT, celebT, launchT, shakeT, hudPulse, btnPulseUndo, btnPulseAuto;
        private int launchIdx;
        private float selL, selT, selR, selB, selFL, selFT, selFR, selFB, selTw = 1;
        private Shader felt;
        private final Ui ui = new Ui();
        private final Toon dealer = makeDealer();
        private final float[] menuF = new float[3];

        /** 卡片上的小牌手：戴王冠的小朋友。 */
        private static Toon makeDealer() {
            Toon k = new Toon();
            k.hairStyle = Toon.HAIR_BOB; k.hair = 0xFF3E2723; k.hat = Toon.HAT_CROWN; k.hatColor = 0xFFFFCA28;
            k.shirt = 0xFFE53935; k.pants = 0xFF283593; k.shoes = 0xFF6D4C41;
            k.rebuild();
            return k;
        }
        private int shaderH = -1;

        GameView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("solitaire", Context.MODE_PRIVATE);
            soundOn = prefs.getBoolean("sound", true);
            musicOn = prefs.getBoolean("music", true);
            wins = prefs.getInt("wins" + keySuffix, 0);
            best = prefs.getInt("best" + keySuffix, 0);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setFontFeatureSettings("tnum");
            text.setTextAlign(Paint.Align.CENTER);
            deal();
            setFocusable(true);
        }

        // ------------------------------------------------------------ 流程

        private void deal() {
            k.deal(random, baby);
            undoStack.clear(); bits.clear(); pops.clear();
            holding = false; stuck = false; celebrating = false; autoRun = false; hint = null; newBest = false;
            moves = 0; undosLeft = NORMAL_UNDOS; idleT = 0;
            curRow = 1; curCol = 0; curDepth = 1;
            java.util.Arrays.fill(launched, false);
            // 所有牌从牌库的位置飞出去，一张一张错开
            computeGoals();
            int dealt = 0;
            for (int p = TAB; p < TAB + 7; p++)
                for (int i = 0; i < k.n[p]; i++) {
                    int c = k.pile[p][i];
                    dealt++;
                    startTween(c, slotX(SLOT_STOCK), TOPY, goalX[c], goalY[c], 0.34f, 0.04f * dealt + 0.05f * (p - TAB));
                    faceShown[c] = false; flipT[c] = 1;
                }
            for (int i = 0; i < k.n[STOCK]; i++) {
                int c = k.pile[STOCK][i];
                px[c] = tx[c] = fx[c] = goalX[c]; py[c] = ty[c] = fy[c] = goalY[c]; tw[c] = 1;
                faceShown[c] = false; flipT[c] = 1;
            }
            snapSelection();
        }

        private void newGame() {
            deal();
            state = PLAY;
            sound(Sfx.START);
            if (musicOn && music != null) music.restart();
        }

        private void startTween(int c, float x0, float y0, float x1, float y1, float d, float delay) {
            fx[c] = x0; fy[c] = y0; tx[c] = x1; ty[c] = y1; dur[c] = d; tw[c] = -delay / d;
            px[c] = x0; py[c] = y0;
        }

        void onLeave() {
            hidden = true;
            if (state == PLAY && !celebrating) openPause();
            if (music != null) music.pause();
        }

        void onReturn() { hidden = false; lastFrame = 0; kick(); }

        private void sound(int id) { if (soundOn && sfx != null) sfx.play(id); }

        private void openPause() {
            if (holding) holding = false;
            state = PAUSE; cardT = 0; menuSel = 0;
            if (music != null) music.pause();
        }

        // ------------------------------------------------------------ 操作

        private void snapshot() {
            undoStack.add(k.save());
            if (undoStack.size() > 300) undoStack.remove(0);
        }

        private void doMove(int from, int count, int to) {
            snapshot();
            boolean wasFound = Klondike.isFound(to);
            k.move(from, count, to);
            moves++; hudPulse = 1; idleT = 0; hint = null;
            if (wasFound) {
                int c = k.top(to);
                sound(Sfx.FOUND);
                sparkle(slotX(SLOT_FOUND + to - FOUND) + CW / 2, TOPY + CH / 2, 10);
                if (Klondike.rank(c) == 13) pop(slotX(SLOT_FOUND + to - FOUND) + CW / 2, TOPY + CH + 30, "这一列满啦！", Color.rgb(255, 213, 79), 34);
            } else sound(Sfx.DROP);
            afterChange();
        }

        private void doDraw() {
            if (!k.canDraw()) { sound(Sfx.BAD); return; }
            snapshot();
            boolean recycle = k.n[STOCK] == 0;
            k.draw();
            moves++; hudPulse = 1; idleT = 0; hint = null;
            sound(recycle ? Sfx.RECYCLE : Sfx.DRAW);
            afterChange();
        }

        private void afterChange() {
            if (k.won()) { startCelebrate(); return; }
            if (k.allOpen() && !autoRun) {   // 都翻开了：自动收完
                autoRun = true; autoT = 0.35f;
                pop(W / 2, 330, "全都翻开啦，自动收牌！", Color.rgb(178, 255, 89), 44);
                return;
            }
            if (!autoRun && k.stuck()) {
                stuck = true;
                state = OVER; cardT = -0.5f; menuSel = 0;
                if (music != null) music.pause();
            }
        }

        private void undo() {
            if (undoStack.isEmpty()) { sound(Sfx.BAD); pop(slotX(SLOT_UNDO) + CW / 2, TOPY + 175, "还没走过哦", Color.WHITE, 30); return; }
            if (!baby && undosLeft <= 0) { sound(Sfx.BAD); pop(slotX(SLOT_UNDO) + CW / 2, TOPY + 175, "撤销用完啦", Color.WHITE, 30); return; }
            holding = false; autoRun = false; stuck = false; hint = null;
            k.load(undoStack.remove(undoStack.size() - 1));
            if (!baby) undosLeft--;
            moves++; idleT = 0; btnPulseUndo = 1;
            sound(Sfx.UNDO);
            clampCursor();
            if (state != PLAY) { state = PLAY; lastFrame = 0; if (musicOn && music != null) music.resume(); }
        }

        private void autoCollect() {
            if (k.autoFoundationFrom() < 0) {
                sound(Sfx.BAD);
                pop(slotX(SLOT_AUTO) + CW / 2, TOPY + 175, "现在没有能收的牌", Color.WHITE, 30);
                return;
            }
            holding = false; btnPulseAuto = 1;
            autoRun = true; autoT = 0;
        }

        private void startCelebrate() {
            celebrating = true; celebT = 0; launchT = 0; launchIdx = 0; autoRun = false;
            holding = false;
            wins++;
            newBest = best == 0 || moves < best;
            if (newBest) best = moves;
            prefs.edit().putInt("wins" + keySuffix, wins).putInt("best" + keySuffix, best).apply();
            if (music != null) music.pause();
            sound(Sfx.WIN);
        }

        /** 拿着牌时按 OK：放到光标指的地方；指回原处就自动找个能放的地方。 */
        private void drop() {
            int target = cursorPile();
            int c = k.pile[holdFrom][k.n[holdFrom] - holdCount];
            if (target == holdFrom || target < 0) {
                if (holdCount == 1 && k.canMove(holdFrom, 1, Klondike.foundFor(c))) { holding = false; doMove(holdFrom, 1, Klondike.foundFor(c)); return; }
                int bestTo = -1;
                for (int j = 0; j < 7; j++) {
                    int to = TAB + j;
                    if (to == holdFrom || !k.canMove(holdFrom, holdCount, to)) continue;
                    if (bestTo < 0 || (k.n[bestTo] == 0 && k.n[to] > 0)) bestTo = to;
                }
                holding = false;
                if (bestTo >= 0) { doMove(holdFrom, holdCount, bestTo); moveCursorTo(1, bestTo - TAB); }
                else sound(Sfx.DROP);
                return;
            }
            if (Klondike.isFound(target)) target = holdCount == 1 ? Klondike.foundFor(c) : target;
            holding = false;
            if (k.canMove(holdFrom, holdCount, target)) doMove(holdFrom, holdCount, target);
            else {
                sound(Sfx.BAD);
                shakeT = 0.35f;
                String why = Klondike.isTab(target) && k.n[target] == 0 ? "空的地方只能放 K" : Klondike.isFound(target) ? "要从 A 开始，同花色按顺序收" : "要红黑交替、小一号才能接";
                pop(W / 2, 330, why, Color.WHITE, 38);
            }
        }

        /** 光标现在指着哪一堆（按钮返回 -1）。 */
        private int cursorPile() {
            if (curRow == 1) return TAB + curCol;
            if (curCol == SLOT_STOCK) return STOCK;
            if (curCol == SLOT_WASTE) return WASTE;
            if (curCol >= SLOT_FOUND && curCol < SLOT_FOUND + 4) return FOUND + curCol - SLOT_FOUND;
            return -1;
        }

        private void pick() {
            if (curRow == 0) {
                if (curCol == SLOT_UNDO) { undo(); return; }
                if (curCol == SLOT_AUTO) { autoCollect(); return; }
                if (curCol == SLOT_STOCK) { doDraw(); return; }
                int p = cursorPile();
                if (k.n[p] > 0) { holding = true; holdFrom = p; holdCount = 1; sound(Sfx.PICK); idleT = 0; }
                else sound(Sfx.BAD);
                return;
            }
            int p = TAB + curCol;
            if (k.canPick(p, curDepth)) { holding = true; holdFrom = p; holdCount = curDepth; sound(Sfx.PICK); idleT = 0; }
            else sound(Sfx.BAD);
        }

        private void moveCursorTo(int row, int col) {
            curRow = row; curCol = col; curDepth = 1;
            sound(Sfx.MOVE);
            idleT = 0;
        }

        private void clampCursor() {
            if (curRow == 1) {
                int up = k.faceUp(TAB + curCol);
                curDepth = Math.max(1, Math.min(curDepth, Math.max(1, up)));
            }
        }

        private static final int[] TOP_FOR_COL = {SLOT_STOCK, SLOT_WASTE, SLOT_WASTE, SLOT_FOUND, SLOT_FOUND + 1, SLOT_FOUND + 2, SLOT_FOUND + 3};
        private static final int[] COL_FOR_TOP = {0, 0, 1, 3, 4, 5, 6, 6};

        // ------------------------------------------------------------ 输入

        boolean back() {
            if (state == PLAY) {
                if (celebrating) { finishCelebrate(); return false; }
                if (holding) { holding = false; sound(Sfx.DROP); return false; }
                openPause();
                sound(Sfx.CLICK);
                return false;
            }
            if (state == OVER) { state = TITLE; cardT = 0; return false; }
            return true;
        }

        private static boolean isOk(int k) {
            return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_SPACE;
        }

        private static boolean isUndo(int k) {
            return k == KeyEvent.KEYCODE_BUTTON_X || k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_DEL;
        }

        boolean keyDown(int key, int repeat) {
            if (state == PLAY) {
                if (celebrating) { if (repeat == 0 && isOk(key) && celebT > 1) finishCelebrate(); return true; }
                if (autoRun) return true;
                if (isUndo(key)) { if (repeat == 0) undo(); return true; }
                if (key == KeyEvent.KEYCODE_BUTTON_Y) { if (repeat == 0) { hint = k.hint(true); idleT = 99; sound(Sfx.HINT); } return true; }
                if (isOk(key)) {
                    if (repeat == 0) { if (holding) drop(); else pick(); }
                    return true;
                }
                switch (key) {
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                        if (curRow == 0) { if (curCol > 0) moveCursorTo(0, curCol - 1); }
                        else if (curCol > 0) moveCursorTo(1, curCol - 1);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        if (curRow == 0) { if (curCol < SLOT_AUTO) moveCursorTo(0, curCol + 1); }
                        else if (curCol < 6) moveCursorTo(1, curCol + 1);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_UP:
                        if (curRow == 1) {
                            int up = k.faceUp(TAB + curCol);
                            if (!holding && curDepth < up) { curDepth++; sound(Sfx.MOVE); idleT = 0; }
                            else moveCursorTo(0, TOP_FOR_COL[curCol]);
                        }
                        return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        if (curRow == 0) moveCursorTo(1, COL_FOR_TOP[curCol]);
                        else if (curDepth > 1) { curDepth--; sound(Sfx.MOVE); idleT = 0; }
                        return true;
                }
                return false;
            }
            if (repeat > 0) return true;
            if (state == OVER && cardT <= 0.2f) return true;
            menuCount = state == PAUSE ? 3 : state == OVER && stuck ? 2 : 1;
            if (isOk(key)) {
                sound(Sfx.CLICK);
                if (state == TITLE) newGame();
                else if (state == PAUSE) {
                    if (menuSel == 0) { state = PLAY; lastFrame = 0; if (musicOn && music != null) music.resume(); }
                    else if (menuSel == 1) undo();
                    else newGame();
                } else {
                    if (menuSel == 0) newGame(); else undo();
                }
                return true;
            }
            switch (key) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    musicOn = !musicOn; prefs.edit().putBoolean("music", musicOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    soundOn = !soundOn; prefs.edit().putBoolean("sound", soundOn).apply(); sound(Sfx.CLICK); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (menuSel > 0) { menuSel--; sound(Sfx.MOVE); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (menuSel < menuCount - 1) { menuSel++; sound(Sfx.MOVE); }
                    return true;
            }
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

        private static float slotX(int slot) {
            if (slot == SLOT_UNDO) return 40;
            if (slot == SLOT_AUTO) return 1420;
            int col = slot == SLOT_STOCK ? 0 : slot == SLOT_WASTE ? 1 : slot - SLOT_FOUND + 3;
            return COL0 + col * COLSTEP;
        }

        private static float colX(int col) { return COL0 + col * COLSTEP; }

        /** 第 p 列第 idx 张牌的 y（太长就把间距压紧）。 */
        private float tabY(int p, int idx) {
            int dn = k.down[p], n = Math.max(k.n[p], idx + 1);
            float need = dn * OFF_DOWN + Math.max(0, n - dn - 1) * OFF_UP;
            float avail = TAB_BOTTOM - TABY - CH;
            float f = need > avail ? avail / need : 1;
            return TABY + (Math.min(idx, dn) * OFF_DOWN + Math.max(0, idx - dn) * OFF_UP) * f;
        }

        /** 算出每张牌该在的位置和正反面。 */
        private void computeGoals() {
            for (int p = 0; p < Klondike.PILES; p++) {
                for (int i = 0; i < k.n[p]; i++) {
                    int c = k.pile[p][i];
                    float x, y;
                    boolean up;
                    if (p == STOCK) {
                        x = slotX(SLOT_STOCK) - Math.min(i, 24) / 8 * 2f; y = TOPY - Math.min(i, 24) / 8 * 2f; up = false;
                    } else if (p == WASTE) {
                        x = slotX(SLOT_WASTE); y = TOPY; up = true;
                    } else if (Klondike.isFound(p)) {
                        x = slotX(SLOT_FOUND + p - FOUND); y = TOPY; up = true;
                    } else {
                        x = colX(p - TAB); y = tabY(p, i); up = i >= k.down[p];
                    }
                    goalX[c] = x; goalY[c] = y; faceGoal[c] = up;
                }
            }
            if (holding) {   // 拿着的牌跟着光标走，稍微抬起来
                float lx, ly;
                if (curRow == 1) {
                    int p = TAB + curCol;
                    lx = colX(curCol);
                    if (p == holdFrom) ly = tabY(p, k.n[p] - holdCount);
                    else if (k.n[p] == 0) ly = TABY;
                    else ly = tabY(p, k.n[p] - 1) + OFF_UP;
                } else { lx = slotX(curCol); ly = TOPY; }
                float shake = shakeT > 0 ? (float) Math.sin(shakeT * 60) * 10 * shakeT / 0.35f : 0;
                for (int j = 0; j < holdCount; j++) {
                    int c = k.pile[holdFrom][k.n[holdFrom] - holdCount + j];
                    goalX[c] = lx + shake + 6; goalY[c] = Math.min(ly - 34 + j * OFF_UP, TAB_BOTTOM - CH);
                }
            }
        }

        private void update(float dt) {
            time += dt;
            for (Iterator<Pop> it = pops.iterator(); it.hasNext(); ) { Pop p = it.next(); p.age += dt; if (p.age >= p.life) it.remove(); }
            for (Iterator<Bit> it = bits.iterator(); it.hasNext(); ) {
                Bit b = it.next(); b.life -= dt; b.x += b.vx * dt; b.y += b.vy * dt; b.vy += 900 * dt; if (b.life <= 0) it.remove();
            }
            cardT = Math.min(10, cardT + dt);
            for (int i = 0; i < 3; i++) menuF[i] = Ui.approach(menuF[i], menuSel == i ? 1 : 0, 14, dt);
            dealer.pose = state == TITLE ? Toon.WAVE : state == PAUSE ? Toon.SIT : stuck ? Toon.SAD : Toon.HAPPY;
            dealer.update(dt);
            hudPulse = Math.max(0, hudPulse - dt * 4);
            btnPulseUndo = Math.max(0, btnPulseUndo - dt * 3);
            btnPulseAuto = Math.max(0, btnPulseAuto - dt * 3);
            shakeT = Math.max(0, shakeT - dt);

            // 牌的补间：目标变了就从当前位置重新缓动过去
            computeGoals();
            for (int c = 0; c < 52; c++) {
                if (Math.abs(goalX[c] - tx[c]) > 0.5f || Math.abs(goalY[c] - ty[c]) > 0.5f) {
                    boolean held = holding && isHeld(c);
                    if (tw[c] >= 0) startTween(c, px[c], py[c], goalX[c], goalY[c], held ? 0.14f : 0.26f, 0);
                    else { tx[c] = goalX[c]; ty[c] = goalY[c]; }   // 发牌还没轮到：只改终点
                }
                if (tw[c] < 1) {
                    tw[c] = Math.min(1, tw[c] + dt / dur[c]);
                    float e = easeOutCubic(Math.max(0, tw[c]));
                    px[c] = fx[c] + (tx[c] - fx[c]) * e;
                    py[c] = fy[c] + (ty[c] - fy[c]) * e;
                    if (tw[c] >= 0 && tw[c] - dt / dur[c] < 0 && state == PLAY) sound(Sfx.MOVE);
                }
                if (faceGoal[c] != faceShown[c] && tw[c] >= 0) {   // 翻面（发牌时等牌飞到再翻）
                    if (flipT[c] >= 1) { flipT[c] = 0; if (faceGoal[c] && state == PLAY && moves > 0) sound(Sfx.FLIP); }
                }
                if (flipT[c] < 1) {
                    flipT[c] = Math.min(1, flipT[c] + dt / 0.3f);
                    if (flipT[c] >= 1) faceShown[c] = faceGoal[c];
                }
            }
            // 光标框缓动
            float l, t, r, b;
            float[] box = selectionBox();
            l = box[0]; t = box[1]; r = box[2]; b = box[3];
            if (Math.abs(l - selL) > 0.5f || Math.abs(t - selT) > 0.5f || Math.abs(r - selR) > 0.5f || Math.abs(b - selB) > 0.5f) {
                float e = easeOutCubic(selTw);
                selFL = selFL + (selL - selFL) * e; selFT = selFT + (selT - selFT) * e; selFR = selFR + (selR - selFR) * e; selFB = selFB + (selB - selFB) * e;
                selL = l; selT = t; selR = r; selB = b; selTw = 0;
            }
            selTw = Math.min(1, selTw + dt / 0.16f);

            if (celebrating) { updateCelebrate(dt); return; }
            if (state != PLAY) return;
            idleT += dt;
            if (autoRun) {
                autoT -= dt;
                if (autoT <= 0) {
                    int f = k.autoFoundationFrom();
                    if (f < 0) { autoRun = false; afterChange(); }
                    else { doMove(f, 1, Klondike.foundFor(k.top(f))); autoT = 0.16f; }
                }
                return;
            }
            // 提示：宝宝模式停 3 秒，普通模式停 25 秒
            float wait = baby ? 3f : 25f;
            if (!holding && idleT > wait && hint == null) { hint = k.hint(true); if (hint != null) sound(Sfx.HINT); }
        }

        private boolean isHeld(int c) {
            for (int j = 0; j < holdCount; j++) if (k.pile[holdFrom][k.n[holdFrom] - holdCount + j] == c) return true;
            return false;
        }

        private void updateCelebrate(float dt) {
            celebT += dt;
            launchT -= dt;
            // 从四个收牌区轮流飞出一张，碰到底边弹起来
            while (launchT <= 0 && launchIdx < 52) {
                int f = FOUND + launchIdx % 4;
                int depth = 12 - launchIdx / 4;
                int c = k.pile[f][depth];
                launched[c] = true;
                bx[c] = slotX(SLOT_FOUND + launchIdx % 4); by[c] = TOPY;
                bvx[c] = (random.nextBoolean() ? 1 : -1) * (160 + random.nextFloat() * 260);
                if (launchIdx % 4 >= 2 && random.nextFloat() < 0.7f) bvx[c] = -Math.abs(bvx[c]);
                bvy[c] = -random.nextFloat() * 380;
                for (int j = 0; j < 3; j++) { trailX[c][j] = bx[c]; trailY[c][j] = by[c]; }
                launchIdx++;
                launchT += 0.16f;
            }
            boolean any = false;
            for (int c = 0; c < 52; c++) {
                if (!launched[c]) continue;
                if (bx[c] < -CW - 40 || bx[c] > W + 40) continue;
                any = true;
                // 残影：隔一小段记一次位置
                if ((int) (celebT * 30) != (int) ((celebT - dt) * 30)) {
                    trailX[c][2] = trailX[c][1]; trailY[c][2] = trailY[c][1];
                    trailX[c][1] = trailX[c][0]; trailY[c][1] = trailY[c][0];
                    trailX[c][0] = bx[c]; trailY[c][0] = by[c];
                }
                bvy[c] += 1500 * dt;
                bx[c] += bvx[c] * dt; by[c] += bvy[c] * dt;
                if (by[c] > H - CH) { by[c] = H - CH; bvy[c] = -bvy[c] * 0.72f; if (Math.abs(bvy[c]) > 200) sound(Sfx.BOUNCE); }
            }
            if ((launchIdx >= 52 && !any) || celebT > 14) finishCelebrate();
        }

        private void finishCelebrate() {
            celebrating = false;
            state = OVER; stuck = false; cardT = 0; menuSel = 0;
            for (int i = 0; i < 40; i++) sparkle(200 + random.nextFloat() * 1200, 200 + random.nextFloat() * 400, 1);
        }

        private void sparkle(float x, float y, int n) {
            int[] cols = {Color.rgb(255, 213, 79), Color.rgb(255, 138, 128), Color.rgb(129, 212, 250), Color.rgb(178, 255, 89)};
            for (int i = 0; i < n && bits.size() < 220; i++) {
                Bit b = new Bit();
                double a = random.nextFloat() * Math.PI * 2;
                float sp = 150 + random.nextFloat() * 320;
                b.x = x; b.y = y; b.vx = (float) Math.cos(a) * sp; b.vy = (float) Math.sin(a) * sp - 200;
                b.max = b.life = 0.6f + random.nextFloat() * 0.5f; b.color = cols[random.nextInt(4)]; b.star = random.nextBoolean();
                bits.add(b);
            }
        }

        private void pop(float x, float y, String s, int color, float size) {
            Pop p = new Pop(); p.x = x; p.y = y; p.s = s; p.color = color; p.size = size; p.life = 1.4f; pops.add(p);
        }

        // ------------------------------------------------------------ 缓动

        private static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }
        private static float easeInCubic(float t) { return t * t * t; }
        private static float easeInOutCubic(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
        private static float easeOutBack(float t) { float c1 = 1.70158f, c3 = c1 + 1, u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

        // ------------------------------------------------------------ 光标框

        private final float[] box = new float[4];

        private float[] selectionBox() {
            float pad = 10;
            if (curRow == 0) {
                if (curCol == SLOT_UNDO || curCol == SLOT_AUTO) {
                    float x = slotX(curCol);
                    box[0] = x - pad; box[1] = TOPY + 10 - pad; box[2] = x + CW + pad; box[3] = TOPY + 186 + pad;
                } else {
                    float x = slotX(curCol), y = TOPY;
                    if (holding) y -= 34;
                    box[0] = x - pad; box[1] = y - pad; box[2] = x + CW + pad; box[3] = y + CH + pad;
                }
                return box;
            }
            int p = TAB + curCol;
            float x = colX(curCol);
            if (holding) {
                int c0 = k.pile[holdFrom][k.n[holdFrom] - holdCount];
                float top = goalY[c0], bottom = goalY[k.pile[holdFrom][k.n[holdFrom] - 1]] + CH;
                box[0] = x - pad; box[1] = top - pad; box[2] = x + CW + pad; box[3] = bottom + pad;
                return box;
            }
            if (k.n[p] == 0) { box[0] = x - pad; box[1] = TABY - pad; box[2] = x + CW + pad; box[3] = TABY + CH + pad; return box; }
            int d = Math.max(1, Math.min(curDepth, k.faceUp(p)));
            box[0] = x - pad; box[1] = tabY(p, k.n[p] - d) - pad; box[2] = x + CW + pad; box[3] = tabY(p, k.n[p] - 1) + CH + pad;
            return box;
        }

        private void snapSelection() {
            float[] b = selectionBox();
            selL = selFL = b[0]; selT = selFT = b[1]; selR = selFR = b[2]; selB = selFB = b[3]; selTw = 1;
        }

        // ------------------------------------------------------------ 绘制

        private float s, ox, oy;
        private float X(float x) { return ox + x * s; }
        private float Y(float y) { return oy + y * s; }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            s = Math.min(w / W, h / H);
            ox = (w - W * s) / 2; oy = (h - H * s) / 2;
            ui.frame(s, ox, oy, w, h);
            if (shaderH != h) {
                felt = new LinearGradient(0, 0, 0, h, Color.rgb(46, 125, 50), Color.rgb(20, 83, 45), Shader.TileMode.CLAMP);
                shaderH = h;
            }
            paint.setColor(Color.WHITE);   // 先设白色再上渐变，免得残留的透明度让背景变暗
            paint.setShader(felt);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            // 牌桌上淡淡的花纹
            paint.setColor(Color.argb(16, 255, 255, 255));
            for (int i = 0; i < 9; i++) c.drawCircle(X(100 + i * 180), Y(870 - (i % 2) * 20), 70 * s, paint);

            drawSlots(c);
            drawButtons(c);
            drawHint(c, false);

            // 牌：静止的按顺序画，在动的（补间 / 翻面）画在上面，拿着的最上面
            int on = 0;
            for (int p = 0; p < Klondike.PILES; p++) {
                // 牌库 / 翻开的牌 / 收牌区叠在一起，静止的只画最上面几张
                int from = 0;
                if (p == STOCK || p == WASTE || (Klondike.isFound(p) && !celebrating)) from = Math.max(0, k.n[p] - 3);
                for (int i = 0; i < k.n[p]; i++) {
                    int card = k.pile[p][i];
                    if (celebrating && launched[card]) continue;
                    boolean moving = tw[card] < 1 || flipT[card] < 1 || (holding && isHeld(card));
                    if (moving) order[on++] = card;
                    else if (i >= from) drawCardAt(c, card, px[card], py[card], 255);
                }
            }
            // 在动的：先画没拿着的，再画拿着的
            for (int pass = 0; pass < 2; pass++)
                for (int i = 0; i < on; i++) {
                    int card = order[i];
                    boolean held = holding && isHeld(card);
                    if ((pass == 0) == held) continue;
                    if (held) {   // 拿起来的牌下面加一点影子
                        paint.setColor(Color.argb(70, 0, 0, 0));
                        rect.set(X(px[card] + 10), Y(py[card] + 16), X(px[card] + CW + 10), Y(py[card] + CH + 16));
                        c.drawRoundRect(rect, 14 * s, 14 * s, paint);
                    }
                    drawCardAt(c, card, px[card], py[card], 255);
                }
            drawHint(c, true);
            if (state == PLAY && !celebrating && !autoRun) drawSelection(c);
            if (celebrating) {
                for (int card = 0; card < 52; card++) {
                    if (!launched[card]) continue;
                    for (int j = 2; j >= 0; j--) drawCardAt(c, card, trailX[card][j], trailY[card][j], 60 + (2 - j) * 40);
                    drawCardAt(c, card, bx[card], by[card], 255);
                }
            }
            for (Bit b : bits) {
                int a = (int) (255 * Math.min(1, b.life / b.max * 1.5f));
                if (b.star) {
                    text.setTextSize(30 * s);
                    text.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawText("★", X(b.x), Y(b.y) + 10 * s, text);
                } else {
                    paint.setColor((b.color & 0x00FFFFFF) | (a << 24));
                    c.drawCircle(X(b.x), Y(b.y), 6 * s, paint);
                }
            }
            for (Pop p : pops) {
                float t = p.age / p.life, kk = easeOutBack(Math.min(1, p.age / 0.25f));
                float y = p.y - 50 * easeOutCubic(t);
                int a = (int) (255 * (t < 0.65f ? 1 : 1 - (t - 0.65f) / 0.35f));
                text.setTextSize(p.size * s);
                float tw2 = text.measureText(p.s);
                c.save();
                c.scale(kk, kk, X(p.x), Y(y));
                paint.setColor(Color.argb((int) (a * 0.55f), 0, 0, 0));
                rect.set(X(p.x) - tw2 / 2 - p.size * 0.5f * s, Y(y) - p.size * 0.95f * s, X(p.x) + tw2 / 2 + p.size * 0.5f * s, Y(y) + p.size * 0.4f * s);
                c.drawRoundRect(rect, p.size * 0.6f * s, p.size * 0.6f * s, paint);
                text.setColor((p.color & 0x00FFFFFF) | (a << 24));
                c.drawText(p.s, X(p.x), Y(y), text);
                c.restore();
            }
            drawHud(c, w, h);
            if (state != PLAY && cardT > 0) drawCard(c, w, h);
        }

        private void slotRect(float x, float y) { rect.set(X(x), Y(y), X(x + CW), Y(y + CH)); }

        private void drawSlots(Canvas c) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * s);
            paint.setColor(Color.argb(90, 255, 255, 255));
            slotRect(slotX(SLOT_STOCK), TOPY);
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            slotRect(slotX(SLOT_WASTE), TOPY);
            c.drawRoundRect(rect, 14 * s, 14 * s, paint);
            for (int f = 0; f < 4; f++) { slotRect(slotX(SLOT_FOUND + f), TOPY); c.drawRoundRect(rect, 14 * s, 14 * s, paint); }
            for (int i = 0; i < 7; i++) { slotRect(colX(i), TABY); c.drawRoundRect(rect, 14 * s, 14 * s, paint); }
            paint.setStyle(Paint.Style.FILL);
            // 收牌区：淡淡的花色 + A
            for (int f = 0; f < 4; f++) {
                float x = slotX(SLOT_FOUND + f) + CW / 2;
                drawSuit(c, f, X(x), Y(TOPY + CH / 2 - 8), 70 * s, Color.argb(60, 255, 255, 255));
                text.setTextSize(30 * s);
                text.setColor(Color.argb(80, 255, 255, 255));
                c.drawText("A", X(x), Y(TOPY + CH - 22), text);
            }
            // 空列：淡淡的 K
            for (int i = 0; i < 7; i++) if (k.n[TAB + i] == 0) {
                text.setTextSize(52 * s);
                text.setColor(Color.argb(60, 255, 255, 255));
                c.drawText("K", X(colX(i) + CW / 2), Y(TABY + CH / 2 + 18), text);
            }
            // 牌库空了：画一个转圈箭头，表示可以翻回去
            if (k.n[STOCK] == 0) {
                float cx = X(slotX(SLOT_STOCK) + CW / 2), cy = Y(TOPY + CH / 2);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8 * s);
                paint.setColor(Color.argb(k.n[WASTE] > 0 ? 150 : 50, 255, 255, 255));
                float r = 34 * s;
                rect.set(cx - r, cy - r, cx + r, cy + r);
                float spin = k.n[WASTE] > 0 ? time * 40 % 360 : 0;
                c.drawArc(rect, spin + 30, 280, false, paint);
                paint.setStyle(Paint.Style.FILL);
                double a = Math.toRadians(spin + 310);
                float ex = cx + (float) Math.cos(a) * r, ey = cy + (float) Math.sin(a) * r;
                path.reset();
                path.moveTo(ex + (float) Math.cos(a + Math.PI / 2) * 18 * s, ey + (float) Math.sin(a + Math.PI / 2) * 18 * s);
                path.lineTo(ex - (float) Math.cos(a) * 16 * s, ey - (float) Math.sin(a) * 16 * s);
                path.lineTo(ex + (float) Math.cos(a) * 16 * s, ey + (float) Math.sin(a) * 16 * s);
                path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawButtons(Canvas c) {
            for (int bi = 0; bi < 2; bi++) {
                int slot = bi == 0 ? SLOT_UNDO : SLOT_AUTO;
                float x = slotX(slot), y = TOPY + 10, pulse = bi == 0 ? btnPulseUndo : btnPulseAuto;
                float kk = 1 + 0.08f * (float) Math.sin(pulse * Math.PI);
                float cx = X(x + CW / 2), cy = Y(y + 70);
                c.save();
                c.scale(kk, kk, cx, cy);
                int bcol = bi == 0 ? 0xFF29B6F6 : 0xFFFFB300;
                ui.panel(c, x, y, x + CW, y + 176, 26, bcol);
                paint.setColor(Color.WHITE);
                if (bi == 0) {   // 撤销：往回绕的箭头
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(10 * s);
                    float r = 30 * s;
                    rect.set(cx - r, cy - r, cx + r, cy + r);
                    c.drawArc(rect, 200, 250, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    double a = Math.toRadians(200);
                    float ex = cx + (float) Math.cos(a) * r, ey = cy + (float) Math.sin(a) * r;
                    path.reset();
                    path.moveTo(ex - 20 * s, ey - 4 * s);
                    path.lineTo(ex + 14 * s, ey - 14 * s);
                    path.lineTo(ex + 6 * s, ey + 20 * s);
                    path.close();
                    c.drawPath(path, paint);
                } else {   // 收牌：一张小牌 + 向上的箭头
                    rect.set(cx - 26 * s, cy - 18 * s, cx + 26 * s, cy + 40 * s);
                    c.drawRoundRect(rect, 8 * s, 8 * s, paint);
                    path.reset();
                    path.moveTo(cx, cy - 46 * s);
                    path.lineTo(cx - 24 * s, cy - 16 * s);
                    path.lineTo(cx + 24 * s, cy - 16 * s);
                    path.close();
                    c.drawPath(path, paint);
                    paint.setColor(bcol);
                    rect.set(cx - 8 * s, cy - 18 * s, cx + 8 * s, cy + 22 * s);
                    c.drawRect(rect, paint);
                }
                String label = bi == 0 ? "撤销" : "收牌";
                ui.label(c, label, x + CW / 2, y + 140, 32, Color.WHITE, Toon.dark(bcol, 0.6f), Paint.Align.CENTER);
                if (bi == 0) ui.label(c, baby ? "不限次" : "还有 " + undosLeft + " 次", x + CW / 2, y + 167, 24, Color.WHITE, Toon.dark(bcol, 0.6f), Paint.Align.CENTER);
                c.restore();
            }
        }

        /** 提示：要动的牌和要放的地方一起发光。front = 画在牌上面的那层边框。 */
        private void drawHint(Canvas c, boolean front) {
            if (hint == null || holding || state != PLAY || celebrating || autoRun) return;
            float a = 0.55f + 0.45f * (float) Math.sin(time * 6);
            int col = Color.argb((int) (230 * a), 255, 235, 59);
            float pad = 8;
            float l, t, r, b;
            int from = hint[0], cnt = hint[1], to = hint[2];
            if (from == STOCK) { l = slotX(SLOT_STOCK); t = TOPY; r = l + CW; b = t + CH; }
            else if (from == WASTE) { l = slotX(SLOT_WASTE); t = TOPY; r = l + CW; b = t + CH; }
            else { l = colX(from - TAB); t = tabY(from, k.n[from] - cnt); r = l + CW; b = tabY(from, k.n[from] - 1) + CH; }
            if (!front) {
                paint.setColor(Color.argb((int) (90 * a), 255, 235, 59));
                rect.set(X(l - pad * 2), Y(t - pad * 2), X(r + pad * 2), Y(b + pad * 2));
                c.drawRoundRect(rect, 22 * s, 22 * s, paint);
                return;
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6 * s);
            paint.setColor(col);
            rect.set(X(l - pad), Y(t - pad), X(r + pad), Y(b + pad));
            c.drawRoundRect(rect, 18 * s, 18 * s, paint);
            if (from != STOCK) {
                float dl, dt2;
                if (Klondike.isFound(to)) { dl = slotX(SLOT_FOUND + to - FOUND); dt2 = TOPY; }
                else { dl = colX(to - TAB); dt2 = k.n[to] == 0 ? TABY : tabY(to, k.n[to] - 1); }
                float db = Klondike.isFound(to) || k.n[to] == 0 ? dt2 + CH : tabY(to, k.n[to] - 1) + CH;
                paint.setPathEffect(null);
                rect.set(X(dl - pad), Y(dt2 - pad), X(dl + CW + pad), Y(db + pad));
                c.drawRoundRect(rect, 18 * s, 18 * s, paint);
                paint.setStyle(Paint.Style.FILL);
                // 目标上方跳动的小箭头
                float bob = (float) Math.abs(Math.sin(time * 4)) * 14;
                float ax = X(dl + CW / 2), ay = Y(dt2 - 22 - bob);
                path.reset();
                path.moveTo(ax, ay + 20 * s);
                path.lineTo(ax - 18 * s, ay - 6 * s);
                path.lineTo(ax + 18 * s, ay - 6 * s);
                path.close();
                c.drawPath(path, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawSelection(Canvas c) {
            float e = easeOutCubic(selTw);
            float l = selFL + (selL - selFL) * e, t = selFT + (selT - selFT) * e, r = selFR + (selR - selFR) * e, b = selFB + (selB - selFB) * e;
            float pulse = 0.6f + 0.4f * (float) Math.sin(time * 6);
            int col;
            if (holding) {
                int tp = cursorPile();
                boolean ok;
                if (tp == holdFrom || tp < 0) ok = true;
                else {
                    int card = k.pile[holdFrom][k.n[holdFrom] - holdCount];
                    int to = Klondike.isFound(tp) && holdCount == 1 ? Klondike.foundFor(card) : tp;
                    ok = k.canMove(holdFrom, holdCount, to);
                }
                col = ok ? Color.argb((int) (255 * pulse), 105, 240, 174) : Color.argb((int) (200 * pulse), 255, 255, 255);
            } else col = Color.argb((int) (255 * pulse), 255, 213, 79);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7 * s);
            paint.setColor(col);
            rect.set(X(l), Y(t), X(r), Y(b));
            c.drawRoundRect(rect, 20 * s, 20 * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private static final String[] RANKS = {"A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"};

        /** 画一张牌（虚拟坐标，左上角）。翻面时横向压扁，过一半换面。 */
        private void drawCardAt(Canvas c, int card, float x, float y, int alpha) {
            float sx = 1;
            boolean up = faceShown[card];
            if (flipT[card] < 1) {
                float t = easeInOutCubic(flipT[card]);
                sx = Math.abs((float) Math.cos(t * Math.PI));
                up = t < 0.5f ? faceShown[card] : faceGoal[card];
                y -= 14 * (float) Math.sin(t * Math.PI);
            }
            float cx = X(x + CW / 2);
            c.save();
            if (sx < 0.999f) c.scale(Math.max(0.04f, sx), 1, cx, 0);
            float L = X(x), T = Y(y), R = X(x + CW), B = Y(y + CH), rad = 14 * s;
            paint.setColor(Color.argb(alpha * 60 / 255, 0, 0, 0));
            rect.set(L + 2 * s, T + 4 * s, R + 2 * s, B + 4 * s);
            c.drawRoundRect(rect, rad, rad, paint);
            float o = 3 * s;   // 深色描边
            paint.setColor((Toon.OUTLINE & 0x00FFFFFF) | (alpha << 24));
            rect.set(L - o, T - o, R + o, B + o);
            c.drawRoundRect(rect, rad + o, rad + o, paint);
            if (!up) {
                paint.setColor(Color.argb(alpha, 26, 35, 126));
                rect.set(L, T, R, B);
                c.drawRoundRect(rect, rad, rad, paint);
                paint.setColor(Color.argb(alpha, 57, 73, 171));
                rect.set(L + 9 * s, T + 9 * s, R - 9 * s, B - 9 * s);
                c.drawRoundRect(rect, rad * 0.6f, rad * 0.6f, paint);
                // 菱形格子花纹
                paint.setColor(Color.argb(alpha, 92, 107, 192));
                float dw = 24 * s, dh = 30 * s;
                for (int row = 0; row < 6; row++)
                    for (int col = 0; col < 4; col++) {
                        float ccx = L + 22 * s + col * (CW - 44) / 3 * s, ccy = T + 26 * s + row * (CH - 52) / 5 * s;
                        path.reset();
                        path.moveTo(ccx, ccy - dh / 2); path.lineTo(ccx + dw / 2, ccy); path.lineTo(ccx, ccy + dh / 2); path.lineTo(ccx - dw / 2, ccy); path.close();
                        c.drawPath(path, paint);
                    }
                paint.setColor(Color.argb(alpha, 255, 213, 79));
                drawStar(c, (L + R) / 2, (T + B) / 2, 18 * s);
                c.restore();
                return;
            }
            paint.setColor(Color.argb(alpha, 255, 255, 255));
            rect.set(L, T, R, B);
            c.drawRoundRect(rect, rad, rad, paint);
            paint.setColor(Color.argb(alpha * 22 / 255, 60, 40, 50));   // 下面一点点暗
            rect.set(L, B - 40 * s, R, B);
            c.save(); c.clipRect(rect);
            rect.set(L, T, R, B);
            c.drawRoundRect(rect, rad, rad, paint);
            c.restore();
            int suit = Klondike.suit(card), rank = Klondike.rank(card);
            int ink = Klondike.red(card) ? Color.argb(alpha, 229, 57, 53) : Color.argb(alpha, 33, 33, 33);
            // 左上角：点数 + 小花色（叠起来的时候也看得清）
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(40 * s);
            text.setColor(ink);
            c.drawText(RANKS[rank - 1], L + 10 * s, T + 40 * s, text);
            text.setTextAlign(Paint.Align.CENTER);
            drawSuit(c, suit, R - 26 * s, T + 26 * s, 30 * s, ink);
            float mx = (L + R) / 2, my = T + 118 * s;
            if (rank >= 11) drawFace(c, rank, suit, mx, my - 14 * s, ink, alpha);
            else drawSuit(c, suit, mx, my, (rank == 1 ? 84 : 66) * s, ink);
            c.restore();
        }

        /** J / Q / K：自己画的小图案。K 皇冠，Q 花环，J 小盾牌。 */
        private void drawFace(Canvas c, int rank, int suit, float mx, float my, int ink, int alpha) {
            int gold = Color.argb(alpha, 255, 193, 7);
            if (rank == 13) {
                paint.setColor(gold);
                path.reset();
                path.moveTo(mx - 40 * s, my + 20 * s);
                path.lineTo(mx - 44 * s, my - 26 * s);
                path.lineTo(mx - 20 * s, my - 4 * s);
                path.lineTo(mx, my - 36 * s);
                path.lineTo(mx + 20 * s, my - 4 * s);
                path.lineTo(mx + 44 * s, my - 26 * s);
                path.lineTo(mx + 40 * s, my + 20 * s);
                path.close();
                c.drawPath(path, paint);
                paint.setColor(ink);
                c.drawCircle(mx, my + 6 * s, 7 * s, paint);
                paint.setColor(Color.argb(alpha, 255, 241, 118));
                c.drawCircle(mx - 44 * s, my - 28 * s, 6 * s, paint);
                c.drawCircle(mx, my - 38 * s, 6 * s, paint);
                c.drawCircle(mx + 44 * s, my - 28 * s, 6 * s, paint);
            } else if (rank == 12) {
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3 + Math.PI / 6;
                    paint.setColor(i % 2 == 0 ? Color.argb(alpha, 244, 143, 177) : Color.argb(alpha, 186, 104, 200));
                    c.drawCircle(mx + (float) Math.cos(a) * 26 * s, my - 6 * s + (float) Math.sin(a) * 26 * s, 15 * s, paint);
                }
                paint.setColor(gold);
                c.drawCircle(mx, my - 6 * s, 14 * s, paint);
            } else {
                paint.setColor(Color.argb(alpha, 100, 181, 246));
                path.reset();
                path.moveTo(mx - 34 * s, my - 34 * s);
                path.lineTo(mx + 34 * s, my - 34 * s);
                path.lineTo(mx + 34 * s, my);
                path.quadTo(mx + 30 * s, my + 28 * s, mx, my + 40 * s);
                path.quadTo(mx - 30 * s, my + 28 * s, mx - 34 * s, my);
                path.close();
                c.drawPath(path, paint);
                paint.setColor(gold);
                drawStar(c, mx, my - 2 * s, 18 * s);
            }
            drawSuit(c, suit, mx, my + 62 * s, 32 * s, ink);
        }

        private void drawStar(Canvas c, float cx, float cy, float r) {
            path.reset();
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float rr = i % 2 == 0 ? r : r * 0.45f;
                float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            c.drawPath(path, paint);
        }

        /** 花色：自己用圆和三角拼出来。cx, cy 是屏幕坐标，size 是整体高度。 */
        private void drawSuit(Canvas c, int suit, float cx, float cy, float size, int color) {
            paint.setColor(color);
            float u = size;
            path.reset();
            if (suit == 1) {   // 红心
                c.drawCircle(cx - 0.24f * u, cy - 0.12f * u, 0.27f * u, paint);
                c.drawCircle(cx + 0.24f * u, cy - 0.12f * u, 0.27f * u, paint);
                path.moveTo(cx - 0.49f * u, cy - 0.04f * u);
                path.lineTo(cx + 0.49f * u, cy - 0.04f * u);
                path.lineTo(cx, cy + 0.46f * u);
                path.close();
                c.drawPath(path, paint);
            } else if (suit == 3) {   // 方块
                path.moveTo(cx, cy - 0.5f * u);
                path.lineTo(cx + 0.36f * u, cy);
                path.lineTo(cx, cy + 0.5f * u);
                path.lineTo(cx - 0.36f * u, cy);
                path.close();
                c.drawPath(path, paint);
            } else if (suit == 0) {   // 黑桃
                c.drawCircle(cx - 0.23f * u, cy + 0.08f * u, 0.25f * u, paint);
                c.drawCircle(cx + 0.23f * u, cy + 0.08f * u, 0.25f * u, paint);
                path.moveTo(cx - 0.46f * u, cy + 0.02f * u);
                path.lineTo(cx + 0.46f * u, cy + 0.02f * u);
                path.lineTo(cx, cy - 0.48f * u);
                path.close();
                path.moveTo(cx, cy + 0.08f * u);
                path.lineTo(cx + 0.16f * u, cy + 0.5f * u);
                path.lineTo(cx - 0.16f * u, cy + 0.5f * u);
                path.close();
                c.drawPath(path, paint);
            } else {   // 梅花
                c.drawCircle(cx, cy - 0.24f * u, 0.21f * u, paint);
                c.drawCircle(cx - 0.24f * u, cy + 0.08f * u, 0.21f * u, paint);
                c.drawCircle(cx + 0.24f * u, cy + 0.08f * u, 0.21f * u, paint);
                c.drawCircle(cx, cy, 0.12f * u, paint);
                path.moveTo(cx, cy + 0.02f * u);
                path.lineTo(cx + 0.15f * u, cy + 0.5f * u);
                path.lineTo(cx - 0.15f * u, cy + 0.5f * u);
                path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawHud(Canvas c, int w, int h) {
            if (state == TITLE) return;
            ui.pill(c, 215, 22, 250, "👣", "步数 " + moves, 0xFF29B6F6, hudPulse);
            ui.pill(c, 480, 22, 300, "🏆", "赢了 " + wins + " 局", 0xFFFFB300, 0);
            int done = 0;
            for (int f = 0; f < 4; f++) done += k.n[FOUND + f];
            ui.pill(c, 1075, 22, 300, "✅", "收好 " + done + " / 52", 0xFF66BB6A, 0);
            if (baby) ui.pill(c, 792, 22, 270, "👶", "宝宝模式", 0xFF7E8CE0, 0);
        }

        private void drawCard(Canvas c, int w, int h) {
            float t = Math.max(0, cardT);
            String title, sub, l1;
            String[] items;
            int tc = 0xFF2E7D32, accent = 0xFF43A047;
            if (state == TITLE) {
                title = "纸牌接龙"; sub = "把四种花色从 A 到 K 收到右上角";
                l1 = "红黑交替、一张比一张小往下接 · 空列放 K";
                items = new String[]{"开始"};
            } else if (state == PAUSE) {
                title = "休息一下"; tc = 0xFFFF8F00; accent = 0xFFFFB300; sub = "已经走了 " + moves + " 步";
                l1 = "再按 返回 退出";
                items = new String[]{"继续", "撤销", "新的一局"};
            } else if (stuck) {
                title = "差一点点！"; tc = 0xFFFF7043; accent = 0xFFFF7043; sub = "这副牌走不动了，换一副新牌吧";
                l1 = "也可以悔一步试试别的走法";
                items = new String[]{"新的一局", "悔一步"};
            } else {
                title = "你赢啦！"; tc = 0xFFE53935; accent = 0xFFFFCA28;
                sub = moves + " 步" + (newBest ? " · 新纪录！" : best > 0 ? " · 最少 " + best + " 步" : "");
                l1 = "已经赢了 " + wins + " 局，真棒！";
                items = new String[]{"再来一局"};
            }
            ui.beginCard(c, t, 1000, 600, accent);
            ui.title(c, title, 800, 252, 80, tc);
            ui.center(c, sub, 800, 330, 38, Ui.INK);
            int[] cols = {0xFF4CAF50, 0xFF42A5F5, 0xFFAB47BC};
            float bw = items.length == 3 ? 240 : 260, gap = bw + 30;
            for (int i = 0; i < items.length; i++)
                ui.button(c, 800 + (i - (items.length - 1) / 2f) * gap, 440, bw, 84, items[i], cols[i], menuF[i]);
            ui.center(c, items.length > 1 ? "◀ ▶ 选择" : "方向键移动 · OK 拿起 / 放下", 800, 530, 28, 0xFF8A7880);
            ui.center(c, l1, 800, 576, 28, 0xFF7A6870);
            ui.hints(c, 682, "▲ 音乐 " + (musicOn ? "开" : "关"), "▼ 音效 " + (soundOn ? "开" : "关"), "OK 确定");
            dealer.draw(c, ui.X(400), ui.Y(338), 150 * s);
            ui.endCard(c);
        }
    }
}
