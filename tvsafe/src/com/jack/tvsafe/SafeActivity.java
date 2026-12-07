package com.jack.tvsafe;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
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
 * 安全小卫士：小朋友“安安”学做安全的小卫士，全是正面引导，答错只会轻轻晃一下。
 * 七关（宝宝模式 3 关）：
 * - 红绿灯：按住 OK 过马路，红灯和黄灯要停下来等，绿灯亮了才能走（车子会等你走完）。
 * - 看左右：过马路前先按 ◀ 看左边、按 ▶ 看右边，路上没车了再按住 OK 走。
 * - 斑马线：选一个最安全的地方过马路（斑马线）；再认识红、黄、绿灯各是什么意思。
 * - 出行 / 陌生人 / 电火水：看图读一句话，做得对不对？用大号 ✓ ✗ 回答。
 * - 小卫士大挑战：三种题目混在一起。
 * 连错两次会高亮提示；答对后小人会把小提示讲给你听。
 */

public class SafeActivity extends Activity {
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
        private static final String PREFS = "safe", NAME = "安全小卫士", LV_PILL = "🚦";
        private static final int ACCENT = 0xFF66BB6A, TITLE_COL = 0xFF2E7D32;
        private static final String[] LV_ICON = {"🚦", "👀", "🚸", "🚗", "🙅", "🔥", "🌟"};
        private static final String[] LV_NAME = {"红绿灯", "看左右", "斑马线", "出行安全", "陌生人", "电火水", "大挑战"};
        private static final String[] BABY_ICON = {"🚦", "🚸", "🚗"};
        private static final String[] BABY_NAME = {"红绿灯", "斑马线", "对不对"};
        private static final String[] PRAISE = {"真棒！", "做得对！", "好厉害！", "安全小卫士！", "太聪明啦！"};

        private static final int ASK = 0, MOVE = 1, RIGHT = 2;
        private static final int Q_LIGHT = 0, Q_LOOK = 1, Q_SPOT = 2, Q_LAMP = 3, Q_JUDGE = 4;
        private static final float NEAR_Y = 735, FAR_Y = 338, HALF = 150;
        private static final int MAXCAR = 6;
        private static final int[] CARCOL = {0xFFEF5350, 0xFF42A5F5, 0xFFFFCA28, 0xFF66BB6A, 0xFFAB47BC, 0xFFFF8A3D};
        private static final int[] LAMPCOL = {0xFFEF5350, 0xFFFFCA28, 0xFF66BB6A};

        private final Toon kid = new Toon();
        Art art;
        /** 远车道的路面（手绘街道里中线在 445 附近，车要压在中线上面一点）。 */
        private static final float FAR_LANE = 436;
        private int qType, phase, wrongs, sel, ci, chosen, lastKey = -1, group = -1;
        private float phaseT, qT, shakeT = 9, happyT = 9, oopsT = 9, warnT = -9, lookT = 9, lookFace = 1;
        // 过马路
        private float p, pv, kidX = 800, crossCx = 800, lightT, lightDur, greenAge;
        private int dirSign = 1, lightPhase;
        private boolean started, held, lookL, lookR;
        // 车
        private final float[] carX = new float[MAXCAR], carV = new float[MAXCAR], carMax = new float[MAXCAR];
        private final int[] carLane = new int[MAXCAR], carCol = new int[MAXCAR];
        private final boolean[] carOn = new boolean[MAXCAR];
        private final float[] spawnT = new float[2];
        // 选地方 / 认灯
        private int nSlot, zebraSlot, spotPhase, lampAsk;
        private final int[] slotKind = new int[3], lampOf = new int[3];
        private final float[] slotX = new float[3];
        // 对不对
        private int item;
        private String qText = "", whyText = "";
        private final int[] deck = new int[48];
        private int deckN;

        private void initGame() {
            kid.skin = 0xFFFFDDC1; kid.hair = 0xFF3E2723; kid.shirt = 0xFF66BB6A; kid.pants = 0xFF5C6BC0; kid.shoes = 0xFFFF7043;
            kid.hairStyle = Toon.HAIR_SHORT; kid.hat = Toon.HAT_CAP; kid.hatColor = 0xFFFFCA28;
            kid.rebuild();
            kid.lookFront = true;
            kid.snapFace();
        }

        private int perRound() {
            if (baby) return level == 0 ? 2 : level == 1 ? 4 : 5;
            return level <= 1 ? 3 : level == 2 ? 6 : 8;
        }
        private boolean answered() { return phase == RIGHT; }

        // ------------------------------------------------------------ 出题

        private void beginLevel() {
            lastKey = -1; deckN = 0;
            for (int i = 0; i < MAXCAR; i++) carOn[i] = false;
            spawnT[0] = 1.2f; spawnT[1] = 0.6f;
            makeQuestion();
        }

        private void nextQuestion() {
            qIndex++;
            if (qIndex >= perRound()) { finishRound(); return; }
            makeQuestion();
        }

        private int typeFor() {
            if (baby) return level == 0 ? Q_LIGHT : level == 1 ? Q_SPOT : Q_JUDGE;
            if (level == 0) return Q_LIGHT;
            if (level == 1) return Q_LOOK;
            if (level == 2) return random.nextInt(100) < 65 ? Q_SPOT : Q_LAMP;
            return Q_JUDGE;
        }

        private float rndf(float a, float b) { return a + random.nextFloat() * (b - a); }

        private void makeQuestion() {
            qType = typeFor();
            if (qType == Q_LAMP && lastKey == 500 && level == 2) qType = Q_SPOT;   // 两道认灯题不连着出
            wrongs = 0; phase = ASK; phaseT = 0; qT = 0; shakeT = 9; warnT = -9;
            started = false; p = 0; pv = 0; held = false; lookL = lookR = false; spotPhase = 0;
            dirSign = qIndex % 2 == 0 ? 1 : -1;
            crossCx = 800; kidX = 800;
            whyText = "";
            switch (qType) {
                case Q_LIGHT:
                    lightPhase = 0; lightT = 0; greenAge = 0;
                    lightDur = baby ? 3.2f : rndf(3.4f, 4.8f);
                    qText = "红灯停，绿灯行";
                    break;
                case Q_LOOK:
                    qText = "先看左，再看右";
                    spawnT[random.nextInt(2)] = rndf(0.5f, 1.4f);
                    break;
                case Q_SPOT: {
                    nSlot = baby ? 2 : 3;
                    float[] xs = nSlot == 3 ? new float[]{450, 800, 1150} : new float[]{560, 1040};
                    zebraSlot = random.nextInt(nSlot);
                    int other = random.nextBoolean() ? 1 : 2;
                    for (int i = 0; i < nSlot; i++) {
                        slotX[i] = xs[i];
                        if (i == zebraSlot) slotKind[i] = 0;
                        else { slotKind[i] = other; other = 3 - other; }
                    }
                    ci = zebraSlot;
                    sel = nSlot / 2;
                    qText = "哪里过马路最安全？";
                    break;
                }
                case Q_LAMP: {
                    lampAsk = random.nextInt(3);
                    int[] perm = {0, 1, 2};
                    shuffle(perm, 3);
                    for (int i = 0; i < 3; i++) { lampOf[i] = perm[i]; if (perm[i] == (lampAsk == 0 ? 0 : lampAsk == 1 ? 1 : 2)) ci = i; }
                    sel = 1;
                    nSlot = 3;
                    // 小人和提问气泡在左边（气泡右缘到 x≈460），三个灯箱整体右移，免得气泡盖住第一个灯箱
                    slotX[0] = 560; slotX[1] = 890; slotX[2] = 1220;
                    qText = SafeData.LAMP_ASK[lampAsk];
                    kidX = 170; dirSign = 1;
                    break;
                }
                default: {
                    pickItem();
                    sel = random.nextInt(2);
                    qText = "";
                    break;
                }
            }
            lastKey = qType == Q_LAMP ? 500 : -1;
        }

        private void pickItem() {
            if (deckN == 0) {
                for (int i = 0; i < SafeData.count(); i++) {
                    boolean inGroup = group(level) < 0 || SafeData.group(i) == group(level);
                    if (inGroup && (!baby || SafeData.baby(i))) deck[deckN++] = i;
                }
                shuffle(deck, deckN);
                if (deckN > 1 && deck[deckN - 1] == item) { int t = deck[0]; deck[0] = deck[deckN - 1]; deck[deckN - 1] = t; }
            }
            item = deck[--deckN];
        }

        private int group(int lv) {
            if (baby) return -1;
            return lv == 3 ? SafeData.TRAFFIC : lv == 4 ? SafeData.STRANGER : lv == 5 ? SafeData.DANGER : -1;
        }

        // ------------------------------------------------------------ 操作

        private static boolean isGo(int k) { return isOk(k) || k == KeyEvent.KEYCODE_DPAD_UP; }

        private void celebrate(float x, float y) {
            sound(Sfx.RIGHT);
            happyT = 0;
            kid.jump(1);
            ui.fx.burst(x, y, 0xFFFFEB3B, 18);
            ui.fx.burst(x, y, 0xFFFFFFFF, 8, Ui.Fx.DOT);
            ui.fx.text(Math.max(300, Math.min(1300, x)), Math.max(200, y - 90), PRAISE[random.nextInt(PRAISE.length)], 0xFF2E7D32, 64);
        }

        private void warn(String msg) {
            if (time - warnT < 1.2f) return;
            warnT = time;
            mistakes++; wrongs++;
            sound(Sfx.OOPS);
            oopsT = 0; shakeT = 0;
            kid.poke();
            say(wrongs >= 2 ? "再等一等，看灯！" : msg, 2.4f);
        }

        private boolean unsafe() {
            float l = crossCx - HALF, r = crossCx + HALF;
            for (int i = 0; i < MAXCAR; i++) {
                if (!carOn[i]) continue;
                float x = carX[i];
                if (carLane[i] == 1 ? (x > l - 700 && x < r + 60) : (x > l - 60 && x < r + 700)) return true;
            }
            return false;
        }

        private boolean gameKeyDown(int k, int repeat) {
            if (phase == RIGHT) {
                if (repeat == 0 && isOk(k) && phaseT > (qType == Q_JUDGE ? 1.2f : 0.9f)) nextQuestion();
                return true;
            }
            if (qType == Q_LIGHT || qType == Q_LOOK) {
                if (isGo(k)) {
                    held = true;
                    if (repeat == 0 && !started) tryStart();
                    return true;
                }
                if (qType == Q_LOOK && repeat == 0 && !started && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                    boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT;
                    lookFace = left ? -1 : 1; lookT = 0;
                    boolean had = left ? lookL : lookR;
                    if (left) lookL = true; else lookR = true;
                    sound(had ? Sfx.MOVE : Sfx.POP);
                    if (lookL && lookR && !had) say(unsafe() ? "有车来啦！等一等" : "没有车，可以走啦", 2.2f);
                }
                return true;
            }
            if (repeat > 0) return true;
            if (qType == Q_JUDGE) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT && sel != 0) { sel = 0; sound(Sfx.MOVE); }
                else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && sel != 1) { sel = 1; sound(Sfx.MOVE); }
                else if (isOk(k)) submitJudge();
                return true;
            }
            if (spotPhase != 0) return true;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (sel > 0) { sel--; sound(Sfx.MOVE); } return true; }
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (sel < nSlot - 1) { sel++; sound(Sfx.MOVE); } return true; }
            if (isOk(k)) {
                chosen = sel;
                if (qType == Q_LAMP) {
                    if (sel == ci) { phase = RIGHT; phaseT = 0; celebrate(slotX[sel], 420); say(lampAsk == 2 ? "绿灯行！" : lampAsk == 0 ? "红灯停！" : "黄灯等一等！", 2f); }
                    else { mistakes++; wrongs++; shakeT = 0; sound(Sfx.OOPS); oopsT = 0; kid.poke(); say("再看看灯的颜色～", 2.2f); }
                } else {
                    if (sel != zebraSlot) { mistakes++; wrongs++; }
                    spotPhase = 1;
                }
            }
            return true;
        }

        private void gameKeyUp(int k) { if (isGo(k)) held = false; }

        private void tryStart() {
            if (qType == Q_LIGHT) {
                if (lightPhase == 1) return;   // 绿灯：update 里会自己走
                warn(lightPhase == 0 ? "红灯停，等一等" : "黄灯也要等一等");
            } else {
                if (!(lookL && lookR)) warn("先看左，再看右");
                else if (unsafe()) warn("有车来啦，等一等");
            }
        }

        private void submitJudge() {
            chosen = sel;
            boolean ok = (sel == 0) == SafeData.good(item);
            if (ok) {
                phase = RIGHT; phaseT = 0;
                whyText = SafeData.why(item);
                celebrate(sel == 0 ? 700 : 1100, 620);
            } else {
                mistakes++; wrongs++; shakeT = 0;
                sound(Sfx.OOPS); oopsT = 0; kid.poke();
                say(wrongs >= 2 ? "看看另一个～" : "想一想，安全吗？", 2.4f);
            }
        }

        // ------------------------------------------------------------ 更新

        private boolean hold() { return (qType == Q_LIGHT && lightPhase != 0) || started || (qType == Q_SPOT && spotPhase == 2 && slotKind[sel] == 0); }

        private float kidFeetY() {
            float t = qType == Q_SPOT || qType == Q_LIGHT || qType == Q_LOOK ? p : 0;
            return dirSign > 0 ? lerp(NEAR_Y, FAR_Y, t) : lerp(FAR_Y, NEAR_Y, t);
        }

        private float kidSize() { return lerp(175, 270, clamp01((kidFeetY() - FAR_Y) / (NEAR_Y - FAR_Y))); }

        private void updateGame(float dt, boolean playing) {
            happyT += dt; oopsT += dt; shakeT += dt; lookT += dt;
            selSm = approach(selSm, sel, 14, dt);
            if (playing) updateCars(dt, hold());
            boolean walking = false;
            if (playing && (qType == Q_LIGHT || qType == Q_LOOK || qType == Q_SPOT)) {
                crossCx = qType == Q_SPOT ? slotX[Math.max(0, Math.min(nSlot - 1, sel))] : 800;
                if (qType == Q_SPOT && spotPhase == 0) crossCx = slotX[sel];
                float vmax = baby ? 0.26f : 0.30f;
                if (qType == Q_LIGHT) {
                    lightT += dt;
                    if (lightPhase == 1) greenAge += dt;
                    if (lightT >= lightDur) {
                        lightT = 0;
                        if (lightPhase == 0) { lightPhase = 1; greenAge = 0; lightDur = baby ? 12 : 9; sound(Sfx.STAR); if (!started) say("绿灯亮啦！按住 OK 走", 3f); }
                        else if (lightPhase == 1 && !baby) { lightPhase = 2; lightDur = 2.2f; }
                        else { lightPhase = 0; lightDur = baby ? 3.2f : rndf(3.4f, 4.8f); }
                    }
                }
                if (phase == ASK) {
                    boolean canGo = false;
                    if (qType == Q_LIGHT) canGo = started || (lightPhase == 1 && greenAge > 0.6f);
                    else if (qType == Q_LOOK) canGo = started || (lookL && lookR && !unsafe());
                    float target = 0;
                    if (qType == Q_SPOT) {
                        if (spotPhase == 1) {
                            kidX = approach(kidX, slotX[chosen], 5, dt);
                            walking = true;
                            if (Math.abs(kidX - slotX[chosen]) < 8) {
                                kidX = slotX[chosen];
                                if (chosen == zebraSlot) { spotPhase = 2; started = true; }
                                else { spotPhase = 3; sound(Sfx.OOPS); oopsT = 0; shakeT = 0; kid.poke(); say(wrongs >= 2 ? "去有斑马线的地方！" : "这里不安全，换个地方", 2.6f); }
                            }
                        } else if (spotPhase == 2) { target = vmax; }
                        else if (spotPhase == 3) {
                            kidX = approach(kidX, 800, 4, dt);
                            walking = Math.abs(kidX - 800) > 12;
                            if (Math.abs(kidX - 800) < 8) { kidX = 800; spotPhase = 0; }
                        }
                    } else if (held && canGo) target = vmax;
                    pv = approach(pv, target, 6, dt);
                    if (pv > 0.01f) {
                        p += pv * dt; started = true; walking = true;
                        if (p >= 1) {
                            p = 1; pv = 0; phase = RIGHT; phaseT = 0; started = false;
                            celebrate(kidX, kidFeetY() - 100);
                            say(qType == Q_LIGHT ? "看灯过马路，真安全！" : qType == Q_LOOK ? "看清楚再走，真棒！" : "走斑马线，真安全！", 2.2f);
                        }
                    }
                }
            }
            // 小人的动作
            if (qType == Q_JUDGE || qType == Q_LAMP) {
                kid.pose = happyT < 1.3f ? Toon.HAPPY : oopsT < 0.9f ? Toon.SAD : Toon.THINK;
                if (qType == Q_JUDGE && phase == ASK && oopsT > 0.9f) kid.pose = Toon.IDLE;
            } else {
                kid.pose = happyT < 1.3f ? Toon.HAPPY : oopsT < 0.9f ? Toon.SAD : walking ? Toon.WALK : Toon.IDLE;
            }
            kid.walkSpeed = 1.0f;
            kid.face = lookT < 1.2f && qType == Q_LOOK ? lookFace : 1;
            kid.lookFront = !(lookT < 1.2f && qType == Q_LOOK);
            kid.update(dt);
            if (!playing) return;
            qT += dt; phaseT += dt;
            if (phase == RIGHT) {
                float stay = qType == Q_JUDGE ? 2.8f : 1.9f;
                if (phaseT > stay) nextQuestion();
            }
        }

        private void updateCars(float dt, boolean hold) {
            float crossL = crossCx - HALF, crossR = crossCx + HALF;
            float vmaxBase = baby ? 300 : 420;
            for (int i = 0; i < MAXCAR; i++) {
                if (!carOn[i]) continue;
                int dir = carLane[i] == 1 ? 1 : -1;
                float pos = carX[i] * dir;
                float lineLim = dir > 0 ? crossL - 140 : -(crossR + 140);
                float limit = Float.MAX_VALUE;
                if (hold && pos <= lineLim + 4) limit = lineLim;
                for (int j = 0; j < MAXCAR; j++) {
                    if (j == i || !carOn[j] || carLane[j] != carLane[i]) continue;
                    float pj = carX[j] * dir;
                    if (pj > pos) limit = Math.min(limit, pj - 260);
                }
                float desired = limit == Float.MAX_VALUE ? carMax[i] : Math.max(0, Math.min(carMax[i], (limit - pos) * 2.4f));
                carV[i] = approach(carV[i], desired, 5, dt);
                pos += carV[i] * dt;
                carX[i] = pos * dir;
                if (carX[i] < -330 || carX[i] > 1930) carOn[i] = false;
            }
            if (hold || state != PLAY || qType == Q_JUDGE || qType == Q_LAMP) return;
            for (int lane = 0; lane < 2; lane++) {
                spawnT[lane] -= dt;
                if (spawnT[lane] > 0) continue;
                float sx = lane == 1 ? -230 : 1830;
                boolean clear = true;
                for (int j = 0; j < MAXCAR; j++) if (carOn[j] && carLane[j] == lane && Math.abs(carX[j] - sx) < 500) clear = false;
                int slot = -1;
                for (int j = 0; j < MAXCAR; j++) if (!carOn[j]) { slot = j; break; }
                if (!clear || slot < 0) { spawnT[lane] = 0.5f; continue; }
                carOn[slot] = true; carLane[slot] = lane; carX[slot] = sx;
                carMax[slot] = vmaxBase * rndf(0.85f, 1.15f); carV[slot] = carMax[slot];
                carCol[slot] = CARCOL[random.nextInt(CARCOL.length)];
                spawnT[lane] = baby ? rndf(3.2f, 6f) : rndf(2f, 4.2f);
            }
        }

        // ------------------------------------------------------------ 画面

        private float pulse() { return 0.5f + 0.5f * (float) Math.sin(time * 8); }

        private void drawGame(Canvas c) {
            if (qType == Q_JUDGE && state != TITLE) { drawJudge(c); return; }
            drawStreet(c);
        }

        private void drawStreet(Canvas c) {
            if (!art.fill(c, "street.jpg", X(0), Y(0), X(W), Y(H))) drawStreetPlain(c);
            if (state == TITLE) return;
            drawStreetTop(c);
        }

        /** 没有手绘素材时的老画法：天空、房子、人行道、马路。 */
        private void drawStreetPlain(Canvas c) {
            skyBg(c, 0xFFB3E5FC, 0xFFE1F5FE);
            ui.cloud(c, 380 + 18 * (float) Math.sin(time * 0.3f), 110, 160, 190);
            ui.cloud(c, 1250 - 20 * (float) Math.sin(time * 0.25f), 90, 130, 170);
            // 远处的房子
            int[] hc = {0xFFFFCCBC, 0xFFFFF59D, 0xFFC5E1A5, 0xFFB3E5FC, 0xFFE1BEE7, 0xFFFFE0B2, 0xFFB2DFDB};
            for (int i = 0; i < 9; i++) {
                float x = -30 + i * 190, h = 120 + (i * 37 % 5) * 24;
                blob(c, x, 300 - h, x + 170, 306, 14, hc[i % hc.length]);
                paint.setColor(0xFFFFFFFF);
                for (int w = 0; w < 3; w++) {
                    rect.set(X(x + 24 + w * 46), Y(300 - h + 24), X(x + 50 + w * 46), Y(300 - h + 54));
                    c.drawRect(rect, paint);
                }
            }
            // 远边人行道、马路、近边人行道
            paint.setColor(0xFFE0D5C3);
            rect.set(X(0), Y(298), X(W), Y(348));
            c.drawRect(rect, paint);
            paint.setColor(0xFFC9BCA6);
            rect.set(X(0), Y(338), X(W), Y(350));
            c.drawRect(rect, paint);
            paint.setColor(0xFF6B7B86);
            rect.set(X(0), Y(350), X(W), Y(646));
            c.drawRect(rect, paint);
            paint.setColor(0xFF5D6B75);
            rect.set(X(0), Y(350), X(W), Y(364));
            c.drawRect(rect, paint);
            paint.setColor(0xFFEFE6D5);
            rect.set(X(0), Y(646), X(W), Y(900));
            c.drawRect(rect, paint);
            paint.setColor(0xFFCFC3AE);
            rect.set(X(0), Y(646), X(W), Y(668));
            c.drawRect(rect, paint);
            paint.setColor(0xFFFFE082);
            for (int x = 20; x < 1600; x += 120) { rect.set(X(x), Y(494), X(x + 64), Y(502)); c.drawRect(rect, paint); }
        }

        /** 马路上会变的东西：斑马线、车、红绿灯、小人、提问。 */
        private void drawStreetTop(Canvas c) {
            // 斑马线
            if (qType == Q_SPOT) {
                for (int i = 0; i < nSlot; i++) drawSpot(c, i);
            } else drawZebra(c, 800);
            // 景深：远车道的车 → 远处的灯 → 小人（在后半段时）→ 近车道的车 → 小人（在前半段）→ 近处的灯
            for (int i = 0; i < MAXCAR; i++) if (carOn[i] && carLane[i] == 0) drawCar(c, carX[i], FAR_LANE, 0.8f, -1, carCol[i]);
            if (qType == Q_LIGHT) drawPole(c, 520, 345, 0.62f);
            boolean kidBack = kidFeetY() < 520 && qType != Q_LAMP;
            if (kidBack) drawKid(c);
            for (int i = 0; i < MAXCAR; i++) if (carOn[i] && carLane[i] == 1) drawCar(c, carX[i], 590, 1f, 1, carCol[i]);
            // 路边停的车（y=648）比站在人行道上的小人（脚底 735）靠里，要先画
            if (qType == Q_SPOT) for (int i = 0; i < nSlot; i++) drawParked(c, i);
            if (!kidBack) drawKid(c);
            if (qType == Q_LIGHT) drawPole(c, 1130, 700, 1f);
            if (qType == Q_SPOT) for (int i = 0; i < nSlot; i++) drawSpotFront(c, i);
            if (qType == Q_LAMP) drawLamps(c);
            drawQuestionUi(c);
        }

        /**
         * 斑马线：白条和马路平行（横着），从近到远一条条排开，过马路时一条条跨过去。
         * 带一点近大远小：远处的白条窄一些、薄一些、排得密一些。
         */
        private void drawZebra(Canvas c, float cx) {
            paint.setColor(art.has("street.jpg") ? 0xD9EEE9DD : 0xFFFFFFFF);
            final int n = 7;
            final float top = 366, bottom = 640;
            for (int i = 0; i < n; i++) {
                float t0 = (i + 0.18f) / n, t1 = (i + 0.72f) / n;
                // 远处压缩：t 越小（越远）间距越密
                float y0 = top + (bottom - top) * (float) Math.pow(t0, 1.18f);
                float y1 = top + (bottom - top) * (float) Math.pow(t1, 1.18f);
                float h0 = HALF * zebraScale(y0), h1 = HALF * zebraScale(y1);
                path.reset();
                path.moveTo(X(cx - h0), Y(y0));
                path.lineTo(X(cx + h0), Y(y0));
                path.lineTo(X(cx + h1), Y(y1));
                path.lineTo(X(cx - h1), Y(y1));
                path.close();
                c.drawPath(path, paint);
            }
        }

        /** 马路上某一处（y）的宽度比例：远边（350）0.84，近边（646）1。 */
        private float zebraScale(float y) { return 0.84f + 0.16f * clamp01((y - 350) / 296f); }

        private void drawSpot(Canvas c, int i) {
            float x = slotX[i];
            if (slotKind[i] == 0) drawZebra(c, x);
        }

        /**
         * 路边停着的两辆车，中间留一条窄缝（就是"不安全的地方"）。
         * 原来摆在 x±240、0.9 倍，旁边一格的车会停到斑马线上；两格只隔 350，斑马线半宽 150，所以车缩小、贴近格子中心。
         */
        private void drawParked(Canvas c, int i) {
            if (slotKind[i] != 1) return;
            float x = slotX[i];
            drawCar(c, x - 108, 648, 0.75f, 1, 0xFF90A4AE);
            drawCar(c, x + 108, 648, 0.75f, -1, 0xFF8D6E63);
        }

        /** 近处的东西：护栏、选中提示（停着的车在 drawParked）。 */
        private void drawSpotFront(Canvas c, int i) {
            float x = slotX[i];
            if (slotKind[i] == 2) {
                blob(c, x - 150, 356, x + 150, 372, 6, 0xFFFFFFFF);
                blob(c, x - 150, 390, x + 150, 406, 6, 0xFFFF7043);
                for (int k = 0; k < 4; k++) blob(c, x - 142 + k * 94, 350, x - 124 + k * 94, 420, 6, 0xFFFFFFFF);
            }
            // 选中的地方：路面上一块亮亮的区域和跳动的小箭头
            if (phase == ASK && spotPhase == 0) {
                float f = i == sel ? 1 : 0;
                if (f > 0) {
                    paint.setColor(Color.argb(70, 255, 255, 255));
                    rect.set(X(x - 150), Y(352), X(x + 150), Y(642));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                    // 小人站在远处人行道（从对面往回走的题）时，远处的 ▼ 会压在它腿上，改到近处人行道往上指
                    if (dirSign > 0) ui.center(c, "▼", x, 330 + 8 * (float) Math.sin(time * 6), 62, 0xFFEF6C00);
                    else ui.center(c, "▲", x, 712 - 8 * (float) Math.sin(time * 6), 62, 0xFFEF6C00);
                }
                if (wrongs >= 2 && i == zebraSlot) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(10 * s);
                    paint.setColor(Color.argb((int) (120 + 135 * pulse()), 255, 235, 59));
                    rect.set(X(x - 156), Y(352), X(x + 156), Y(644));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
        }

        private void drawKid(Canvas c) {
            float fy = kidFeetY(), sz = kidSize();
            float shake = shakeT < 0.6f ? wobble(shakeT / 0.6f) * 14 : 0;
            if (!drawKidArt(c, X(kidX + shake), Y(fy), sz * s)) kid.draw(c, X(kidX + shake), Y(fy), sz * s);
        }

        /**
         * 手绘的安安：按动作换图。走路时左右翻转同一张迈步图，看起来就是两只脚轮流迈；
         * 往远处走用背面图，往近处走用正面图。x/feetY/size 都是屏幕像素，size 和老画法的小人一样高。
         */
        private boolean drawKidArt(Canvas c, float x, float feetY, float size) {
            if (!art.has("kid_idle.webp")) return false;
            String n = "kid_idle.webp";
            boolean flip = false;
            float lift = 0, breathe = 1;
            if (!kid.lookFront) {
                n = "kid_side.webp";
                flip = kid.face < 0;
            } else if (kid.pose == Toon.HAPPY) {
                n = "kid_happy.webp";
                lift = Math.abs((float) Math.sin(time * 7)) * 0.13f;
            } else if (kid.pose == Toon.SAD) {
                n = "kid_sad.webp";
            } else if (kid.pose == Toon.THINK) {
                n = "kid_think.webp";
                breathe = 1 + 0.012f * (float) Math.sin(time * 2.5f);
            } else if (kid.pose == Toon.WALK) {
                n = dirSign > 0 ? "kid_walkb.webp" : "kid_walkf.webp";
                flip = ((int) (time * 3.6f)) % 2 == 1;
                lift = Math.abs((float) Math.sin(time * 3.6f * Math.PI)) * 0.02f;
            } else {
                breathe = 1 + 0.012f * (float) Math.sin(time * 2.5f);
            }
            float h = size * 1.06f * art.get(n).getHeight() / art.get("kid_idle.webp").getHeight();
            // 脚下的影子：跳起来时变小变淡
            float sh = 1 - Math.min(0.5f, lift * 3);
            paint.setColor(Color.argb((int) (60 * sh), 40, 50, 30));
            rect.set(x - size * 0.24f * sh, feetY - size * 0.03f, x + size * 0.24f * sh, feetY + size * 0.035f);
            c.drawOval(rect, paint);
            art.bottom(c, n, x, feetY - lift * size, h * breathe, flip, 255);
            return true;
        }

        private void drawCar(Canvas c, float cx, float gy, float k, int dir, int col) {
            if (cx < -300 || cx > 1900) return;
            String carArt = carArt(col);
            if (carArt != null) {
                c.save();
                c.scale(k * dir, k, X(cx), Y(gy));
                paint.setColor(Color.argb(55, 0, 0, 0));
                rect.set(X(cx - 118), Y(gy - 6), X(cx + 118), Y(gy + 16));
                c.drawOval(rect, paint);
                float w = 260 * s;
                art.bottom(c, carArt, X(cx), Y(gy + 12), w / art.aspect(carArt), false, 255);
                c.restore();
                return;
            }
            c.save();
            c.scale(k * dir, k, X(cx), Y(gy));
            paint.setColor(Color.argb(60, 0, 0, 0));
            rect.set(X(cx - 105), Y(gy - 8), X(cx + 105), Y(gy + 14));
            c.drawOval(rect, paint);
            // 轮子
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(cx - 60), Y(gy - 10), 25 * s, paint);
            c.drawCircle(X(cx + 60), Y(gy - 10), 25 * s, paint);
            paint.setColor(0xFFB0BEC5);
            c.drawCircle(X(cx - 60), Y(gy - 10), 12 * s, paint);
            c.drawCircle(X(cx + 60), Y(gy - 10), 12 * s, paint);
            blob(c, cx - 58, gy - 112, cx + 56, gy - 50, 24, Toon.light(col, 0.15f));
            blob(c, cx - 104, gy - 66, cx + 104, gy - 14, 22, col);
            paint.setColor(0xFFE1F5FE);
            rect.set(X(cx - 44), Y(gy - 102), X(cx - 4), Y(gy - 60));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            rect.set(X(cx + 4), Y(gy - 102), X(cx + 46), Y(gy - 60));
            c.drawRoundRect(rect, 10 * s, 10 * s, paint);
            paint.setColor(0xFFFFF59D);
            c.drawCircle(X(cx + 94), Y(gy - 42), 8 * s, paint);
            paint.setColor(0xFFE53935);
            c.drawCircle(X(cx - 96), Y(gy - 42), 6 * s, paint);
            c.restore();
        }

        /** 车的颜色对应哪张手绘小汽车；没有素材时返回 null。 */
        private String carArt(int col) {
            if (!art.has("car_red.webp")) return null;
            if (col == 0xFFEF5350 || col == 0xFFFF8A3D || col == 0xFF8D6E63) return "car_red.webp";
            if (col == 0xFFFFCA28 || col == 0xFF66BB6A) return "car_yellow.webp";
            return "car_blue.webp";
        }

        /** 点亮一盏手绘灯：外圈光晕 + 发亮的灯面 + 高光。cx/cy/r 是屏幕像素。 */
        private void litLamp(Canvas c, float cx, float cy, float r, int col) {
            paint.setColor(Color.argb((int) (80 + 50 * pulse()), Color.red(col), Color.green(col), Color.blue(col)));
            c.drawCircle(cx, cy, r * 1.9f, paint);
            paint.setColor(Color.argb(120, Color.red(col), Color.green(col), Color.blue(col)));
            c.drawCircle(cx, cy, r * 1.3f, paint);
            paint.setShader(new android.graphics.RadialGradient(cx - r * 0.25f, cy - r * 0.3f, r,
                    Toon.light(col, 0.55f), col, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.92f, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(cx - r * 0.32f, cy - r * 0.36f, r * 0.26f, paint);
        }

        /** 红绿灯杆：k 是大小，ground 是脚底。 */
        private void drawPole(Canvas c, float x, float ground, float k) {
            if (art.has("pole.webp")) {
                float ph = 400 * k, pw = ph * art.aspect("pole.webp");
                art.bottom(c, "pole.webp", X(x), Y(ground), ph * s, false, 255);
                float left = x - pw / 2, ptop = ground - ph;
                int lit = lightPhase == 1 ? 2 : lightPhase == 2 ? 1 : 0;
                litLamp(c, X(left + pw * Art.LAMP_X), Y(ptop + ph * Art.LAMP_Y[lit]), ph * Art.LAMP_R * s, LAMPCOL[lit]);
                if (wrongs >= 2 && k == 1f && phase == ASK && !started) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(8 * s);
                    paint.setColor(Color.argb((int) (120 + 135 * pulse()), 255, 235, 59));
                    rect.set(X(left - 14), Y(ptop + ph * Art.BOX_TOP - 10), X(left + pw + 14), Y(ptop + ph * Art.BOX_BOTTOM + 10));
                    c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                return;
            }
            float top = ground - 330 * k, w = 78 * k, h = 200 * k;
            blob(c, x - 7 * k, top + h - 10 * k, x + 7 * k, ground, 4, 0xFF78909C);
            blob(c, x - w / 2, top, x + w / 2, top + h, 18 * k, 0xFF455A64);
            // lightPhase 是过马路的阶段（0 红灯等、1 绿灯走、2 黄灯等），灯从上到下是红、黄、绿（LAMPCOL 的顺序）
            int litLamp = lightPhase == 1 ? 2 : lightPhase == 2 ? 1 : 0;
            for (int i = 0; i < 3; i++) {
                float ly = top + h * (0.2f + 0.3f * i);
                boolean lit = i == litLamp;
                int col = LAMPCOL[i];
                if (lit) {
                    paint.setColor(Color.argb((int) (90 + 40 * pulse()), Color.red(col), Color.green(col), Color.blue(col)));
                    c.drawCircle(X(x), Y(ly), 40 * k * s, paint);
                }
                paint.setColor(lit ? col : Toon.dark(col, 0.32f));
                c.drawCircle(X(x), Y(ly), 22 * k * s, paint);
                if (lit) { paint.setColor(Color.argb(150, 255, 255, 255)); c.drawCircle(X(x - 7 * k), Y(ly - 8 * k), 6 * k * s, paint); }
            }
            if (wrongs >= 2 && k == 1f && phase == ASK && !started) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8 * s);
                paint.setColor(Color.argb((int) (120 + 135 * pulse()), 255, 235, 59));
                rect.set(X(x - w / 2 - 12), Y(top - 12), X(x + w / 2 + 12), Y(top + h + 12));
                c.drawRoundRect(rect, 24 * s, 24 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        /** 认灯题的三个大灯箱：每个只亮一种灯。 */
        private void drawLamps(Canvas c) {
            for (int i = 0; i < 3; i++) {
                float x = slotX[i], f = clamp01(1 - Math.abs(curSel() - i));
                if (phase == RIGHT && i != chosen) f = 0;
                float sh = i == chosen ? wobble(shakeT / 0.6f) * 12 : 0;
                c.save();
                float k = 1 + 0.08f * easeOutBack(f);
                c.scale(k, k, X(x), Y(470));
                c.translate(sh * s, 0);
                if (art.has("lampbox.webp")) {
                    float bh = 370, bw = bh * art.aspect("lampbox.webp"), btop = 290;
                    art.bottom(c, "lampbox.webp", X(x), Y(btop + bh), bh * s, false, 255);
                    // 灯箱图是从整根灯杆的 BOX_TOP 裁到 BOX_BOTTOM，把灯的位置换算过来
                    float span = Art.BOX_BOTTOM - Art.BOX_TOP, ph = bh / span;
                    int j = lampOf[i];
                    litLamp(c, X(x - bw / 2 + bw * Art.LAMP_X), Y(btop + (Art.LAMP_Y[j] - Art.BOX_TOP) * ph), ph * Art.LAMP_R * s, LAMPCOL[j]);
                    c.restore();
                    drawLampHint(c, i, x);
                    continue;
                }
                blob(c, x - 80, 300, x + 80, 640, 36, 0xFF455A64);
                for (int j = 0; j < 3; j++) {
                    float ly = 380 + j * 100;
                    boolean lit = j == lampOf[i];
                    paint.setColor(lit ? LAMPCOL[j] : Toon.dark(LAMPCOL[j], 0.3f));
                    if (lit) {
                        paint.setColor(Color.argb((int) (90 + 40 * pulse()), Color.red(LAMPCOL[j]), Color.green(LAMPCOL[j]), Color.blue(LAMPCOL[j])));
                        c.drawCircle(X(x), Y(ly), 58 * s, paint);
                        paint.setColor(LAMPCOL[j]);
                    }
                    c.drawCircle(X(x), Y(ly), 40 * s, paint);
                    if (lit) { paint.setColor(Color.argb(150, 255, 255, 255)); c.drawCircle(X(x - 12), Y(ly - 14), 10 * s, paint); }
                }
                c.restore();
                drawLampHint(c, i, x);
            }
            if (phase == ASK) {
                float x = slotX[sel];
                ui.center(c, "▼", x, 270 + 8 * (float) Math.sin(time * 6), 62, 0xFFEF6C00);
            }
        }

        /** 连错两次：给正确的灯箱加一圈闪动的黄框。 */
        private void drawLampHint(Canvas c, int i, float x) {
            if (wrongs >= 2 && i == ci && phase == ASK) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(10 * s);
                paint.setColor(Color.argb((int) (120 + 135 * pulse()), 255, 235, 59));
                rect.set(X(x - 96), Y(290), X(x + 96), Y(670));
                c.drawRoundRect(rect, 36 * s, 36 * s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private float selSm;
        private float curSel() { return selSm; }

        /** 提问的气泡、看左右的小标记、按住 OK 的提示。 */
        private void drawQuestionUi(Canvas c) {
            float fy = kidFeetY(), sz = kidSize();
            if (phase == ASK) {
                float k = easeOutBack(clamp01((qT - 0.4f) / 0.35f));
                float by = Math.max(125, fy - sz - 48);
                if (qType == Q_LAMP) by = 420;
                boolean saying = sayT < sayDur && say.length() > 0;
                if (saying) drawSay(c, qType == Q_LAMP ? 170 : kidX, by);
                else bubble(c, qText, qType == Q_LAMP ? 170 : kidX, by, k);
                if (qType == Q_LOOK && !started) {
                    drawChip(c, kidX - 120, fy - sz * 0.5f, "◀", lookL);
                    drawChip(c, kidX + 120, fy - sz * 0.5f, "▶", lookR);
                    if (lookL && lookR && !unsafe()) pressHint(c, fy - sz - 100);
                } else if (qType == Q_LIGHT && !started && lightPhase == 1 && greenAge > 0.6f) pressHint(c, fy - sz - 100);
            }
        }

        private void drawChip(Canvas c, float x, float y, String arrow, boolean done) {
            blob(c, x - 52, y - 34, x + 52, y + 34, 34, done ? 0xFF66BB6A : 0xFFB0BEC5);
            ui.label(c, done ? "👀✓" : arrow + "👀", x, y + 13, 34, Color.WHITE, Toon.dark(done ? 0xFF66BB6A : 0xFFB0BEC5, 0.55f), Paint.Align.CENTER);
        }

        private void pressHint(Canvas c, float y) {
            float b = 0.5f + 0.5f * (float) Math.sin(time * 6);
            ui.button(c, kidX, y - 64, 300, 70, "按住 OK 走", 0xFF4CAF50, b);
        }

        // ---------- 对不对

        private void drawJudge(Canvas c) {
            skyBg(c, 0xFFFFF3E0, 0xFFFFE0B2);
            ui.cloud(c, 420 + 20 * (float) Math.sin(time * 0.3f), 140, 170, 200);
            ui.cloud(c, 1350 - 24 * (float) Math.sin(time * 0.25f), 120, 140, 170);
            paint.setColor(0xFFC5E1A5);
            path.reset();
            path.moveTo(X(0), Y(900));
            for (float x = 0; x <= W; x += 20) path.lineTo(X(x), Y(720 - 40 * (float) Math.sin(x / 260 + 1)));
            path.lineTo(X(W), Y(900)); path.close();
            c.drawPath(path, paint);
            paint.setColor(0xFF9CCC65);
            rect.set(X(-200), Y(820), X(1800), Y(1200));
            c.drawOval(rect, paint);
            if (!drawKidArt(c, X(170), Y(810), 320 * s)) kid.draw(c, X(170), Y(810), 320 * s);
            drawSay(c, 170, 400);
            // 题目卡
            float ek = easeOutBack(clamp01(qT / 0.4f));
            c.save();
            c.scale(ek, ek, X(900), Y(380));
            blob(c, 440, 130, 1380, 590, 44, Color.WHITE);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            text.setTextSize(124 * s);
            // 卡片白面是 130~544（下面一截是厚边），三行内容整体上移一点，解释文字不再贴着白面底边
            c.drawText(SafeData.scene(item), X(910), Y(290), text);
            String t = SafeData.text(item);
            float size = 62;
            text.setTextSize(size * s);
            float w = text.measureText(t) / s;
            if (w > 860) size *= 860 / w;
            ui.label(c, t, 910, 410, size, Ui.INK, 0, Paint.Align.CENTER);
            if (phase == RIGHT) {
                float a = easeOutBack(clamp01(phaseT / 0.4f));
                c.save();
                c.scale(a, a, X(910), Y(490));
                ui.label(c, whyText, 910, 500, 40, 0xFF2E7D32, 0, Paint.Align.CENTER);
                c.restore();
            }
            c.restore();
            // ✓ ✗
            // 按钮上移、光圈收小、字下移：原来"对/不对"压在选中光圈上，字底也快贴到画面下边
            drawMark(c, 700, 712, true, 0);
            drawMark(c, 1120, 712, false, 1);
        }

        private void drawMark(Canvas c, float cx, float cy, boolean yes, int idx) {
            float f = sel == idx ? 1 : 0;
            if (phase == RIGHT) f = chosen == idx ? 1 : 0;
            float k = 1 + 0.14f * easeOutBack(f);
            boolean hint = wrongs >= 2 && phase == ASK && ((idx == 0) == SafeData.good(item));
            float sh = idx == chosen && phase == ASK ? wobble(shakeT / 0.6f) * 16 : 0;
            c.save();
            c.translate(sh * s, 0);
            c.scale(k, k, X(cx), Y(cy));
            if (f > 0.01f || hint) {
                paint.setColor(Color.argb((int) (160 * Math.max(f, hint ? pulse() : 0)), 255, 255, 255));
                c.drawCircle(X(cx), Y(cy), 100 * s, paint);
            }
            int col = yes ? 0xFF4CAF50 : 0xFFFF7043;
            paint.setColor(Toon.OUTLINE);
            c.drawCircle(X(cx), Y(cy + 3), 88 * s, paint);
            paint.setColor(Toon.dark(col, 0.8f));
            c.drawCircle(X(cx), Y(cy), 84 * s, paint);
            paint.setColor(col);
            c.drawCircle(X(cx), Y(cy - 5), 80 * s, paint);
            paint.setColor(Color.argb(80, 255, 255, 255));
            c.drawCircle(X(cx - 28), Y(cy - 40), 18 * s, paint);
            ui.stroke.setStrokeWidth(22 * s);
            ui.stroke.setColor(Toon.dark(col, 0.5f));
            Paint st = ui.stroke;
            Paint fg = paint;
            for (int pass = 0; pass < 2; pass++) {
                Paint pp = pass == 0 ? st : fg;
                if (pass == 1) { fg.setStyle(Paint.Style.STROKE); fg.setStrokeWidth(13 * s); fg.setStrokeCap(Paint.Cap.ROUND); fg.setStrokeJoin(Paint.Join.ROUND); fg.setColor(Color.WHITE); }
                path.reset();
                if (yes) {
                    path.moveTo(X(cx - 36), Y(cy + 2)); path.lineTo(X(cx - 10), Y(cy + 30)); path.lineTo(X(cx + 38), Y(cy - 28));
                    c.drawPath(path, pp);
                } else {
                    path.moveTo(X(cx - 30), Y(cy - 30)); path.lineTo(X(cx + 30), Y(cy + 30));
                    path.moveTo(X(cx + 30), Y(cy - 30)); path.lineTo(X(cx - 30), Y(cy + 30));
                    c.drawPath(path, pp);
                }
            }
            fg.setStyle(Paint.Style.FILL);
            fg.setStrokeCap(Paint.Cap.BUTT);
            c.restore();
            ui.center(c, yes ? "对" : "不对", cx, cy + 156, 36, yes ? 0xFF2E7D32 : 0xFFD84315);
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
            art = new Art(context);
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
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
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
            c.drawText(str, X(bx) + ui.inkDx(text, str), Y(by + 14), text);   // 按墨迹居中（结尾的全角？！不算宽）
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
                if (Math.abs(d) > 1.9f) continue;   // 再远一张会被裁剪框切成一条边压在箭头上，不画（滑动时淡出）
                float x = 800 + d * spacing + lvNudge * 18;
                float k = (1 - 0.28f * Math.min(1, Math.abs(d))) * scale;
                int a = (int) (255 * (1 - 0.55f * Math.min(1, Math.abs(d))) * Math.min(1, (1.9f - Math.abs(d)) / 0.5f));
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
                    c.drawText("🔒", X(x), Y(cy + 20), text);
                } else {
                    String ic = baby ? BABY_ICON[i] : LV_ICON[i];
                    text.setTextSize((ic.length() > 5 ? 44 : 54) * s);
                    c.drawText(ic, X(x), Y(cy - 24), text);
                    text.setTextSize(28 * s);
                    c.drawText(baby ? BABY_NAME[i] : LV_NAME[i], X(x), Y(cy + 30), text);
                    for (int st = 0; st < 3; st++)
                        drawStar(c, x - 44 + st * 44, cy + 60, 15, st < lvStars[i] ? Color.argb(a, 255, 241, 118) : Color.argb(a, 224, 214, 207));
                }
                c.restore();
            }
            c.restore();
            text.setTextSize(56 * scale * s);
            text.setColor(selLevel > 0 ? Ui.INK : Color.argb(50, 59, 42, 47));
            c.drawText("◀", X(360 - (lvNudge < 0 ? -lvNudge * 10 : 0)), Y(cy + 20), text);
            text.setColor(selLevel < unlocked ? Ui.INK : Color.argb(50, 59, 42, 47));
            c.drawText("▶", X(1240 + (lvNudge > 0 ? lvNudge * 10 : 0)), Y(cy + 20), text);
        }

        void drawCard(Canvas c) {
            final int accent = ACCENT, titleCol = TITLE_COL, ink = Ui.INK, soft = 0xFF6D5A63;
            String mus = "▲ 音乐 " + (musicOn ? "开" : "关"), snd = "▼ 音效 " + (soundOn ? "开" : "关");
            text.setTextAlign(Paint.Align.CENTER);
            if (state == TITLE) {
                ui.beginCard(c, cardT * 0.4f, 1000, 700, accent);   // 680 时按钮呼吸放大会压到下面的提示胶囊
                ui.title(c, NAME, 800, 210, 74, titleCol);
                drawLevelPicker(c, 370, 1);
                ui.center(c, "⭐ " + totalStars + "　　🎁 " + stickers, 800, 552, 36, ink);
                drawStickerStrip(c, 606);
                ui.button(c, 800, 682, 300, 74, "OK 开始", 0xFF4CAF50, 0.5f + 0.5f * (float) Math.sin(time * 4));
                ui.hints(c, 768, mus, snd);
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
                    c.drawText(earnedSticker, X(800), Y(470), text);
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
                c.drawText(STICKERS[idx], X(x), Y(cy + 16 + bob), text);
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
